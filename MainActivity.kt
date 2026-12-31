package com.legend.dialer

import android.app.role.RoleManager
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.net.Uri
import android.Manifest
import android.content.pm.PackageManager
import android.provider.CallLog
import android.provider.ContactsContract
import android.telecom.TelecomManager
import android.telecom.PhoneAccountHandle
import android.telephony.SubscriptionManager
import java.text.DateFormat
import java.util.Date
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.Contacts
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.compose.ui.platform.LocalLifecycleOwner

private val Night = Color(0xFF080B1C)
private val Panel = Color(0xFF141B35)
private val Cyan = Color(0xFF6FE7FF)
private val Violet = Color(0xFF9B7BFF)

private data class LegendModule(val key: String, val name: String, val description: String)

private val legendModules = listOf(
    LegendModule("ai", "Legend AI", "المساعد الذكي والتنبيهات والاقتراحات"),
    LegendModule("memory", "Legend Memory", "ملف لكل جهة اتصال وملاحظات ومتابعات"),
    LegendModule("shield", "Legend Shield", "الحظر والتنبيهات وفحص الأرقام المشبوهة"),
    LegendModule("life", "Legend Life", "أوضاع العمل والمنزل والنوم والاجتماعات"),
    LegendModule("secretary", "Legend Secretary", "مساعد المتابعة والردود المقترحة"),
    LegendModule("queue", "Legend Queue & Conference", "إدارة الانتظار وإعادة الاتصال والمؤتمرات"),
    LegendModule("gestures", "Legend Gestures", "الإيماءات والاختصارات"),
    LegendModule("voice", "Legend Voice", "الأوامر والتنبيهات والملاحظات الصوتية"),
    LegendModule("notifications", "Legend Notifications", "تنبيهات المكالمات والمتابعات"),
    LegendModule("analytics", "Legend Analytics", "إحصائيات المكالمات"),
    LegendModule("search", "Legend Search", "البحث الموحد داخل بيانات التطبيق"),
    LegendModule("backup", "Legend Backup & Restore", "النسخ الاحتياطي والاستعادة"),
    LegendModule("profiles", "Legend Profiles & Privacy", "الملفات الشخصية والخصوصية"),
    LegendModule("updates", "Legend Updates", "إدارة تحديثات التطبيق"),
    LegendModule("extensions", "Legend Extensions", "إضافات مستقبلية مستقلة"),
    LegendModule("customizer", "Legend Call Customizer", "تخصيص واجهة المكالمة"),
    LegendModule("importexport", "Legend Import & Export", "استيراد وترتيب ونقل البيانات"),
    LegendModule("future", "Legend Future", "وظائف مستقبلية مشروطة بدعم الجهاز")
)

class MainActivity : ComponentActivity() {
    private val roleLauncher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { }
    private val dataPermissionLauncher = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { }
    private var pendingDialNumber: String? = null
    private val callPermissionLauncher = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        val number = pendingDialNumber
        pendingDialNumber = null
        if (granted && !number.isNullOrBlank()) placeCall(number)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            val lockPrefs = remember { getSharedPreferences("legend_app_lock", MODE_PRIVATE) }
            var unlocked by remember { mutableStateOf(!LegendPinLock.isEnabled(lockPrefs)) }
            MaterialTheme(colorScheme = darkColorScheme(
                primary = Cyan, secondary = Violet, background = Night,
                surface = Panel, onPrimary = Night, onBackground = Color.White,
                onSurface = Color.White
            )) {
                if (!unlocked && LegendPinLock.isEnabled(lockPrefs)) {
                    LegendUnlockScreen(lockPrefs) { unlocked = true }
                } else LegendHome(
                    onSetDefault = { requestDialerRole() },
                    onRequestPhoneData = { requestPhoneDataPermissions() },
                    initialNumber = intent?.data?.schemeSpecificPart.orEmpty(),
                    onDial = { number -> dialNumber(number) }
                )
            }
        }
    }

    private fun dialNumber(number: String) {
        if (checkSelfPermission(Manifest.permission.CALL_PHONE) == PackageManager.PERMISSION_GRANTED) {
            placeCall(number)
        } else {
            pendingDialNumber = number
            callPermissionLauncher.launch(Manifest.permission.CALL_PHONE)
        }
    }

    private fun placeCall(number: String) {
        val store = LegendLocalStore(applicationContext)
        val accountId = store.preferredSim(number) ?: store.preferredSim("")
        val telecom = getSystemService(Context.TELECOM_SERVICE) as TelecomManager
        val selectedAccount = accountId?.let { id -> telecom.callCapablePhoneAccounts.firstOrNull { it.id == id } }
        val intent = Intent(Intent.ACTION_CALL).apply {
            data = Uri.parse("tel:${Uri.encode(number)}")
            if (selectedAccount != null) putExtra(TelecomManager.EXTRA_PHONE_ACCOUNT_HANDLE, selectedAccount)
        }
        runCatching { startActivity(intent) }
    }

    private fun requestPhoneDataPermissions() {
        dataPermissionLauncher.launch(arrayOf(Manifest.permission.READ_CONTACTS, Manifest.permission.READ_CALL_LOG, Manifest.permission.READ_PHONE_STATE, Manifest.permission.RECORD_AUDIO, Manifest.permission.ANSWER_PHONE_CALLS, Manifest.permission.POST_NOTIFICATIONS))
    }

    private fun requestDialerRole() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val manager = getSystemService(Context.ROLE_SERVICE) as RoleManager
            if (manager.isRoleAvailable(RoleManager.ROLE_DIALER) &&
                !manager.isRoleHeld(RoleManager.ROLE_DIALER)) {
                roleLauncher.launch(manager.createRequestRoleIntent(RoleManager.ROLE_DIALER))
            }
        }
    }
}

@Composable
private fun LegendHome(initialNumber: String, onSetDefault: () -> Unit, onDial: (String) -> Unit, onRequestPhoneData: () -> Unit) {
    var number by remember(initialNumber) { mutableStateOf(initialNumber) }
    var selected by remember { mutableStateOf("الرئيسية") }
    val context = androidx.compose.ui.platform.LocalContext.current
    val prefs = remember { context.getSharedPreferences("legend_modules", Context.MODE_PRIVATE) }
    val localStore = remember { LegendLocalStore(context.applicationContext) }

    Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Night, Color(0xFF111A38), Night)))) {
        Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().padding(horizontal = 18.dp, vertical = 14.dp)) {
            Header()
            Spacer(Modifier.height(20.dp))
            when (selected) {
                "الأنظمة" -> ModulesControlScreen(prefs)
                "السجل" -> PhoneDataScreen(showContacts = false, onRequestPermission = onRequestPhoneData, onDial = onDial)
                "جهات الاتصال" -> PhoneDataScreen(showContacts = true, onRequestPermission = onRequestPhoneData, onDial = onDial)
                "الذاكرة" -> LegendMemoryScreen(localStore)
                "بحث" -> LegendSearchScreen(localStore)
                "المزيد" -> LegendWorkspaceScreen(localStore, onRequestPhoneData, onSetDefault)
                "الإعدادات" -> SettingsScreen(onSetDefault = onSetDefault)
                else -> {
                    Text("اتصالك... بأسلوب جديد", color = Color.White, fontSize = 23.sp, fontWeight = FontWeight.Bold)
                    Text("مركز الاتصال الرئيسي", color = Color.LightGray, fontSize = 13.sp)
                    Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
                        Box(Modifier.size(250.dp).background(Brush.radialGradient(listOf(Color(0x553DDBFF), Color(0x223E4D9C), Color.Transparent)), CircleShape), contentAlignment = Alignment.Center) {
                            Box(Modifier.size(174.dp).background(Brush.linearGradient(listOf(Color(0xFF263B68), Color(0xFF171B3A))), CircleShape), contentAlignment = Alignment.Center) {
                                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                    Icon(Icons.Default.Call, contentDescription = null, tint = Cyan, modifier = Modifier.size(44.dp))
                                    Spacer(Modifier.height(8.dp))
                                    Text("LEGEND CORE", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                    Text("النواة الأساسية", color = Cyan, fontSize = 11.sp)
                                }
                            }
                        }
                    }
                    OutlinedTextField(
                        value = number, onValueChange = { number = it }, modifier = Modifier.fillMaxWidth(),
                        label = { Text("أدخل رقم الهاتف") }, singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                        shape = RoundedCornerShape(18.dp), colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = Cyan, unfocusedBorderColor = Color(0xFF566080),
                            focusedTextColor = Color.White, unfocusedTextColor = Color.White,
                            focusedLabelColor = Cyan, unfocusedLabelColor = Color.LightGray
                        )
                    )
                    Spacer(Modifier.height(12.dp))
                    Button(onClick = { if (number.isNotBlank()) onDial(number) }, modifier = Modifier.fillMaxWidth().height(54.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = Cyan, contentColor = Night), shape = RoundedCornerShape(18.dp)) {
                        Icon(Icons.Default.Call, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text("فتح الاتصال", fontWeight = FontWeight.Bold)
                    }
                    Spacer(Modifier.height(10.dp))
                    OutlinedButton(onClick = onSetDefault, modifier = Modifier.fillMaxWidth().height(50.dp), shape = RoundedCornerShape(18.dp)) {
                        Text("تعيين Legend Dialer كتطبيق الاتصال الرئيسي")
                    }
                }
            }
            Spacer(Modifier.height(10.dp))
            NavigationBar(selected) { selected = it }
        }
    }
}

@Composable
private fun Header() {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(44.dp).background(Brush.linearGradient(listOf(Cyan, Violet)), CircleShape), contentAlignment = Alignment.Center) {
            Text("L", color = Night, fontSize = 26.sp, fontWeight = FontWeight.Black)
        }
        Spacer(Modifier.width(11.dp))
        Column {
            Text("LEGEND", color = Color.White, fontWeight = FontWeight.Black, fontSize = 19.sp, letterSpacing = 3.sp)
            Text("D I A L E R", color = Cyan, fontSize = 10.sp, letterSpacing = 4.sp)
        }
        Spacer(Modifier.weight(1f))
        Text("SIM • CORE", color = Cyan, fontSize = 11.sp)
    }
}

@Composable
private fun NavigationBar(selected: String, onSelect: (String) -> Unit) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
        NavTile("الرئيسية", Icons.Default.Call, selected == "الرئيسية") { onSelect("الرئيسية") }
        NavTile("الأنظمة", Icons.Default.Settings, selected == "الأنظمة") { onSelect("الأنظمة") }
        NavTile("السجل", Icons.Default.History, selected == "السجل") { onSelect("السجل") }
        NavTile("جهات الاتصال", Icons.Default.Contacts, selected == "جهات الاتصال") { onSelect("جهات الاتصال") }
        NavTile("الذاكرة", Icons.Default.History, selected == "الذاكرة") { onSelect("الذاكرة") }
        NavTile("بحث", Icons.Default.Search, selected == "بحث") { onSelect("بحث") }
        NavTile("المزيد", Icons.Default.Settings, selected == "المزيد") { onSelect("المزيد") }
    }
}

@Composable
private fun ModulesControlScreen(prefs: android.content.SharedPreferences) {
    var refresh by remember { mutableIntStateOf(0) }
    val refreshRead = refresh
    Column(Modifier.fillMaxSize()) {
        Text("مركز التحكم بالأنظمة", color = Color.White, fontSize = 21.sp, fontWeight = FontWeight.Bold)
        Text("كل نظام مستقل ويمكن تشغيله أو إيقافه دون تعطيل النواة الأساسية.", color = Color.LightGray, fontSize = 12.sp)
        Spacer(Modifier.height(8.dp))
        Row(Modifier.fillMaxWidth().background(Panel, RoundedCornerShape(14.dp)).padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Legend Core", color = Cyan, fontWeight = FontWeight.Bold)
                Text("نواة الاتصال الأساسية — تعمل دائمًا", color = Color.LightGray, fontSize = 11.sp)
            }
            Switch(checked = true, onCheckedChange = {}, enabled = false)
        }
        Spacer(Modifier.height(8.dp))
        LazyColumn(verticalArrangement = Arrangement.spacedBy(7.dp), modifier = Modifier.weight(1f)) {
            items(legendModules, key = { it.key }) { module ->
                val enabled = prefs.getBoolean(module.key, false)
                Row(
                    Modifier.fillMaxWidth().background(Panel, RoundedCornerShape(14.dp)).padding(horizontal = 12.dp, vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(module.name, color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                        Text(module.description, color = Color.LightGray, fontSize = 10.sp)
                    }
                    Switch(
                        checked = enabled,
                        onCheckedChange = { prefs.edit().putBoolean(module.key, it).apply(); refresh++ }
                    )
                }
            }
        }
        Text("التفعيل هنا يحفظ اختيارك محليًا؛ وظائف كل نظام تُستكمل وتُربط في مراحلها التالية.", color = Color(0xFFFFD27D), fontSize = 10.sp)
    }
}

@Composable
private fun PhoneDataScreen(showContacts: Boolean, onRequestPermission: () -> Unit, onDial: (String) -> Unit) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val permission = if (showContacts) Manifest.permission.READ_CONTACTS else Manifest.permission.READ_CALL_LOG
    val granted = context.checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED
    var refresh by remember { mutableIntStateOf(0) }
    var search by remember { mutableStateOf("") }
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) { val o = LifecycleEventObserver { _, e -> if (e == Lifecycle.Event.ON_RESUME) refresh++ }; lifecycleOwner.lifecycle.addObserver(o); onDispose { lifecycleOwner.lifecycle.removeObserver(o) } }
    val rows = remember(granted, showContacts, refresh) {
        if (!granted) emptyList() else runCatching {
            val result = mutableListOf<Triple<String, String, String>>()
            if (showContacts) {
                val projection = arrayOf(ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME, ContactsContract.CommonDataKinds.Phone.NUMBER)
                context.contentResolver.query(ContactsContract.CommonDataKinds.Phone.CONTENT_URI, projection, null, null,
                    "${ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME} COLLATE LOCALIZED ASC")?.use { cursor ->
                    val nameCol = cursor.getColumnIndexOrThrow(ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME)
                    val numberCol = cursor.getColumnIndexOrThrow(ContactsContract.CommonDataKinds.Phone.NUMBER)
                    while (cursor.moveToNext()) result.add(Triple(cursor.getString(nameCol).orEmpty(), cursor.getString(numberCol).orEmpty(), cursor.getString(numberCol).orEmpty()))
                }
            } else {
                val projection = arrayOf(CallLog.Calls.CACHED_NAME, CallLog.Calls.NUMBER, CallLog.Calls.TYPE, CallLog.Calls.DATE, CallLog.Calls.DURATION)
                context.contentResolver.query(CallLog.Calls.CONTENT_URI, projection, null, null, "${CallLog.Calls.DATE} DESC LIMIT 300")?.use { cursor ->
                    val nameCol = cursor.getColumnIndexOrThrow(CallLog.Calls.CACHED_NAME)
                    val numberCol = cursor.getColumnIndexOrThrow(CallLog.Calls.NUMBER)
                    val typeCol = cursor.getColumnIndexOrThrow(CallLog.Calls.TYPE)
                    val dateCol = cursor.getColumnIndexOrThrow(CallLog.Calls.DATE)
                    val durationCol = cursor.getColumnIndexOrThrow(CallLog.Calls.DURATION)
                    while (cursor.moveToNext()) {
                        val type = when (cursor.getInt(typeCol)) {
                            CallLog.Calls.INCOMING_TYPE -> "واردة"
                            CallLog.Calls.OUTGOING_TYPE -> "صادرة"
                            CallLog.Calls.MISSED_TYPE -> "فائتة"
                            CallLog.Calls.REJECTED_TYPE -> "مرفوضة"
                            else -> "مكالمة"
                        }
                        val date = DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(Date(cursor.getLong(dateCol)))
                        val duration = cursor.getLong(durationCol)
                        result.add(Triple("${cursor.getString(nameCol)?.takeIf { it.isNotBlank() } ?: cursor.getString(numberCol)}", "$type • $date • ${duration} ثانية", cursor.getString(numberCol).orEmpty()))
                    }
                }
            }
            result
        }.getOrElse { emptyList() }
    }
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(if (showContacts) "جهات الاتصال" else "سجل المكالمات", color = Color.White, fontSize = 21.sp, fontWeight = FontWeight.Bold)
        if (!granted) {
            Text("يلزم إذن قراءة ${if (showContacts) "جهات الاتصال" else "سجل المكالمات"} لعرض البيانات الموجودة على الهاتف. لن تُقرأ البيانات قبل موافقتك.", color = Color.LightGray, fontSize = 13.sp)
            Button(onClick = onRequestPermission) { Text("منح الإذن") }
        } else {
            OutlinedTextField(value = search, onValueChange = { search = it }, modifier = Modifier.fillMaxWidth(),
                label = { Text("بحث") }, singleLine = true)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("${rows.size} سجل معروض", color = Cyan, fontSize = 12.sp, modifier = Modifier.weight(1f))
                TextButton(onClick = { refresh++ }) { Text("تحديث") }
            }
            if (rows.isEmpty()) Text("لا توجد بيانات متاحة للعرض.", color = Color.LightGray)
            LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                items(rows.filter { (a, b, c) -> a.contains(search, true) || b.contains(search, true) || c.contains(search, true) }) { item ->
                    Column(Modifier.fillMaxWidth().background(Panel, RoundedCornerShape(13.dp)).clickable { if (item.third.isNotBlank()) onDial(item.third) }.padding(12.dp)) {
                        Text(item.first, color = Color.White, fontWeight = FontWeight.SemiBold)
                        Text(item.second, color = Color.LightGray, fontSize = 11.sp)
                    }
                }
            }
        }
    }
}

@Composable
private fun LegendMemoryScreen(store: LegendLocalStore) {
    var refresh by remember { mutableIntStateOf(0) }
    var search by remember { mutableStateOf("") }
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) { val o = LifecycleEventObserver { _, e -> if (e == Lifecycle.Event.ON_RESUME) refresh++ }; lifecycleOwner.lifecycle.addObserver(o); onDispose { lifecycleOwner.lifecycle.removeObserver(o) } }
    var editing by remember { mutableStateOf<LegendLocalStore.MemoryItem?>(null) }
    var showEditor by remember { mutableStateOf(false) }
    val items = remember(refresh, search) { store.memories(search) }
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(9.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Legend Memory", color = Color.White, fontSize = 21.sp, fontWeight = FontWeight.Bold)
                Text("ملاحظات واتفاقات ومتابعات محفوظة محليًا على الهاتف", color = Color.LightGray, fontSize = 11.sp)
            }
            Button(onClick = { editing = null; showEditor = true }) { Text("إضافة") }
        }
        OutlinedTextField(search, { search = it }, Modifier.fillMaxWidth(), label = { Text("ابحث بالاسم أو الرقم أو الملاحظة") }, singleLine = true)
        if (items.isEmpty()) Text("لا توجد ملاحظات محفوظة حتى الآن.", color = Color.LightGray)
        LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(items, key = { it.id }) { item ->
                Column(Modifier.fillMaxWidth().background(Panel, RoundedCornerShape(14.dp)).padding(12.dp)) {
                    Text(item.contact, color = Color.White, fontWeight = FontWeight.Bold)
                    if (item.phone.isNotBlank()) Text(item.phone, color = Cyan, fontSize = 12.sp)
                    if (item.note.isNotBlank()) Text(item.note, color = Color.White, fontSize = 13.sp)
                    if (item.followUp.isNotBlank()) Text("المتابعة: ${item.followUp}", color = Color(0xFFFFD27D), fontSize = 12.sp)
                    Row(horizontalArrangement = Arrangement.End, modifier = Modifier.fillMaxWidth()) {
                        TextButton(onClick = { editing = item; showEditor = true }) { Text("تعديل") }
                        TextButton(onClick = { store.deleteMemory(item.id); refresh++ }) { Text("حذف", color = Color(0xFFFF8293)) }
                    }
                }
            }
        }
    }
    if (showEditor) {
        var contact by remember(editing?.id) { mutableStateOf(editing?.contact.orEmpty()) }
        var phone by remember(editing?.id) { mutableStateOf(editing?.phone.orEmpty()) }
        var note by remember(editing?.id) { mutableStateOf(editing?.note.orEmpty()) }
        var follow by remember(editing?.id) { mutableStateOf(editing?.followUp.orEmpty()) }
        AlertDialog(onDismissRequest = { showEditor = false }, title = { Text(if (editing == null) "إضافة ذاكرة" else "تعديل الذاكرة") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
                    OutlinedTextField(contact, { contact = it }, label = { Text("اسم الشخص") }, singleLine = true)
                    OutlinedTextField(phone, { phone = it }, label = { Text("رقم الهاتف (اختياري)") }, singleLine = true)
                    OutlinedTextField(note, { note = it }, label = { Text("ملاحظة أو اتفاق") }, minLines = 2)
                    OutlinedTextField(follow, { follow = it }, label = { Text("متابعة أو موعد") }, minLines = 2)
                }
            }, confirmButton = { TextButton(onClick = {
                if (contact.isNotBlank()) { store.saveMemory(editing?.id, contact, phone, note, follow); refresh++; showEditor = false }
            }) { Text("حفظ") } }, dismissButton = { TextButton(onClick = { showEditor = false }) { Text("إلغاء") } })
    }
}

@Composable
private fun LegendWorkspaceScreen(store: LegendLocalStore, requestPermissions: () -> Unit, onSetDefault: () -> Unit) {
    var section by remember { mutableStateOf("الحماية") }
    val sections = listOf("الشرائح", "الحماية", "الإحصائيات", "النسخ", "الأوضاع", "الملفات", "الإعدادات")
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text("مركز Legend الإضافي", color = Color.White, fontSize = 21.sp, fontWeight = FontWeight.Bold)
        Row(Modifier.fillMaxWidth().horizontalScroll(androidx.compose.foundation.rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
            sections.forEach { label ->
                FilterChip(selected = section == label, onClick = { section = label }, label = { Text(label, fontSize = 11.sp) })
            }
        }
        when (section) {
            "الشرائح" -> LegendSimScreen(store)
            "الحماية" -> LegendShieldScreen(store)
            "الإحصائيات" -> LegendAnalyticsScreen(requestPermissions)
            "النسخ" -> LegendBackupScreen(store)
            "الأوضاع" -> LegendLifeScreen()
            "الملفات" -> LegendProfilesScreen()
            "الإعدادات" -> SettingsScreen(onSetDefault)
        }
    }
}

@Composable
private fun LegendSearchScreen(store: LegendLocalStore) {
    var query by remember { mutableStateOf("") }
    val memories = remember(query) { if (query.isBlank()) emptyList() else store.memories(query) }
    val shield = remember(query) { if (query.isBlank()) emptyList() else store.shieldEntries().filter { it.phone.contains(query, true) || it.label.contains(query, true) } }
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(9.dp)) {
        Text("البحث داخل بيانات Legend", color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold)
        OutlinedTextField(query, { query = it }, Modifier.fillMaxWidth(), label = { Text("اسم أو رقم أو ملاحظة أو متابعة") }, singleLine = true)
        if (query.isBlank()) Text("اكتب كلمة للبحث في الذاكرة وقائمة المراجعة المحلية.", color = Color.LightGray, fontSize = 12.sp)
        LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(7.dp)) {
            items(memories, key = { "m${it.id}" }) { item ->
                Column(Modifier.fillMaxWidth().background(Panel, RoundedCornerShape(12.dp)).padding(11.dp)) {
                    Text("ذاكرة • ${item.contact}", color = Cyan, fontWeight = FontWeight.Bold)
                    if (item.phone.isNotBlank()) Text(item.phone, color = Color.LightGray, fontSize = 11.sp)
                    if (item.note.isNotBlank()) Text(item.note, color = Color.White, fontSize = 12.sp)
                    if (item.followUp.isNotBlank()) Text("متابعة: ${item.followUp}", color = Color(0xFFFFD27D), fontSize = 11.sp)
                }
            }
            items(shield, key = { "s${it.id}" }) { item ->
                Column(Modifier.fillMaxWidth().background(Panel, RoundedCornerShape(12.dp)).padding(11.dp)) {
                    Text("مراجعة حماية • ${item.phone}", color = Color(0xFFFFD27D), fontWeight = FontWeight.Bold)
                    if (item.label.isNotBlank()) Text(item.label, color = Color.LightGray, fontSize = 11.sp)
                }
            }
        }
        Text("نتائج الذاكرة: ${memories.size} • نتائج قائمة المراجعة: ${shield.size}", color = Cyan, fontSize = 11.sp)
    }
}

@Composable
private fun LegendLifeScreen() {
    val context = androidx.compose.ui.platform.LocalContext.current
    val prefs = remember { context.getSharedPreferences("legend_life", Context.MODE_PRIVATE) }
    val modes = listOf("عادي", "العمل", "المنزل", "النوم", "اجتماع", "القيادة", "عدم الإزعاج")
    var selected by remember { mutableStateOf(prefs.getString("mode", "عادي") ?: "عادي") }
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(9.dp)) {
        Text("Legend Life • أوضاع الاستخدام", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 18.sp)
        Text("اختر وضعًا لتسجيل تفضيلك الحالي. لا يغيّر هذا الوضع إعدادات النظام أو يمنع المكالمات تلقائيًا في هذه النسخة.", color = Color.LightGray, fontSize = 12.sp)
        modes.forEach { mode ->
            Row(Modifier.fillMaxWidth().background(Panel, RoundedCornerShape(12.dp)).padding(horizontal = 12.dp, vertical = 7.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(mode, color = Color.White, modifier = Modifier.weight(1f))
                RadioButton(selected == mode, onClick = { selected = mode; prefs.edit().putString("mode", mode).apply() })
            }
        }
        Text("الوضع الحالي: $selected", color = Cyan, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun LegendProfilesScreen() {
    val context = androidx.compose.ui.platform.LocalContext.current
    val prefs = remember { context.getSharedPreferences("legend_profiles", Context.MODE_PRIVATE) }
    val profiles = listOf("أساسي", "عمل", "شخصي", "إضافي")
    var active by remember { mutableStateOf(prefs.getString("active", "أساسي") ?: "أساسي") }
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(9.dp)) {
        Text("Legend Profiles • الملفات الشخصية", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 18.sp)
        Text("اختيار ملف يحفظ تفضيلك الحالي داخل التطبيق. لا يوفر عزلًا أمنيًا مستقلًا عن حساب Android ولا يخفي البيانات عن التطبيقات الأخرى.", color = Color.LightGray, fontSize = 12.sp)
        profiles.forEach { profile ->
            Row(Modifier.fillMaxWidth().background(Panel, RoundedCornerShape(12.dp)).padding(horizontal = 12.dp, vertical = 7.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(profile, color = Color.White, modifier = Modifier.weight(1f))
                RadioButton(active == profile, onClick = { active = profile; prefs.edit().putString("active", profile).apply() })
            }
        }
        Text("الملف النشط: $active", color = Cyan, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun LegendSimScreen(store: LegendLocalStore) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val telecom = remember { context.getSystemService(Context.TELECOM_SERVICE) as TelecomManager }
    val accounts = remember { runCatching { telecom.callCapablePhoneAccounts }.getOrDefault(emptyList()) }
    val subscriptionManager = remember { context.getSystemService(Context.TELEPHONY_SUBSCRIPTION_SERVICE) as SubscriptionManager }
    val labels = remember {
        val subs = runCatching { subscriptionManager.activeSubscriptionInfoList.orEmpty() }.getOrDefault(emptyList())
        accounts.mapIndexed { index, account ->
            val sub = subs.firstOrNull { it.subscriptionId.toString() == account.id }
            account.id to (sub?.displayName?.toString()?.takeIf { it.isNotBlank() } ?: "الشريحة ${index + 1}")
        }
    }
    var refresh by remember { mutableIntStateOf(0) }
    var phone by remember { mutableStateOf("") }
    var selectedId by remember { mutableStateOf(store.preferredSim("") ?: "") }
    val prefs = remember(refresh) { store.simPreferences() }
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(9.dp)) {
        Text("Legend SIM • إدارة الشرائح", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold)
        Text("اختر الشريحة الافتراضية للمكالمات، أو اربط شريحة برقم محدد. يعتمد الاختيار على حسابات الاتصال التي يتيحها Android والجهاز.", color = Color.LightGray, fontSize = 12.sp)
        if (labels.isEmpty()) {
            Text("لم يتم العثور على حسابات اتصال متاحة. عيّن Legend Dialer كتطبيق الاتصال الرئيسي وتحقق من وجود شريحة فعالة.", color = Color(0xFFFFD27D), fontSize = 12.sp)
        } else {
            Text("الشريحة الافتراضية", color = Cyan, fontWeight = FontWeight.Bold)
            Row(Modifier.fillMaxWidth().background(Panel, RoundedCornerShape(12.dp)).padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("استخدام اختيار الهاتف الافتراضي", color = Color.White, modifier = Modifier.weight(1f), fontSize = 12.sp)
                RadioButton(selectedId.isBlank(), onClick = { selectedId = "" })
            }
            labels.forEach { (id, label) ->
                Row(Modifier.fillMaxWidth().background(Panel, RoundedCornerShape(12.dp)).padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) { Text(label, color = Color.White); Text("معرّف حساب الاتصال: $id", color = Color.LightGray, fontSize = 10.sp) }
                    RadioButton(selectedId == id, onClick = { selectedId = id })
                }
            }
            Button(onClick = { store.savePreferredSim("", selectedId); refresh++ }, modifier = Modifier.fillMaxWidth()) { Text("حفظ الشريحة الافتراضية") }
            Divider(color = Color(0xFF35405F))
            Text("تخصيص شريحة لرقم", color = Cyan, fontWeight = FontWeight.Bold)
            OutlinedTextField(phone, { phone = it }, Modifier.fillMaxWidth(), label = { Text("رقم الهاتف") }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone))
            var contactSim by remember { mutableStateOf(labels.firstOrNull()?.first ?: "") }
            labels.forEach { (id, label) ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(label, color = Color.White, modifier = Modifier.weight(1f))
                    RadioButton(contactSim == id, onClick = { contactSim = id })
                }
            }
            Button(onClick = { if (phone.isNotBlank() && contactSim.isNotBlank()) { store.savePreferredSim(phone, contactSim); phone = ""; refresh++ } }, modifier = Modifier.fillMaxWidth(), enabled = phone.isNotBlank() && contactSim.isNotBlank()) { Text("حفظ اختيار الرقم") }
        }
        Text("التفضيلات المحفوظة: ${prefs.size}", color = Cyan, fontSize = 11.sp)
        LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
            items(prefs, key = { it.first }) { (number, id) ->
                val label = labels.firstOrNull { it.first == id }?.second ?: "حساب غير متاح حاليًا"
                Text("${if (number.isBlank()) "الافتراضي" else number}  ←  $label", color = Color.White, modifier = Modifier.fillMaxWidth().background(Panel, RoundedCornerShape(9.dp)).padding(10.dp), fontSize = 12.sp)
            }
        }
    }
}

@Composable
private fun LegendShieldScreen(store: LegendLocalStore) {
    var refresh by remember { mutableIntStateOf(0) }
    var phone by remember { mutableStateOf("") }
    var label by remember { mutableStateOf("") }
    val entries = remember(refresh) { store.shieldEntries() }
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("قائمة الأرقام التي وضعتها تحت المراجعة", color = Color.LightGray, fontSize = 12.sp)
        OutlinedTextField(phone, { phone = it }, Modifier.fillMaxWidth(), label = { Text("رقم الهاتف") }, singleLine = true)
        OutlinedTextField(label, { label = it }, Modifier.fillMaxWidth(), label = { Text("سبب التنبيه (اختياري)") }, singleLine = true)
        Button(onClick = { if (phone.isNotBlank()) { store.addShield(phone, label); phone = ""; label = ""; refresh++ } }, modifier = Modifier.fillMaxWidth()) { Text("إضافة للقائمة") }
        Text("هذه قائمة تنبيه محلية فقط؛ لا تحظر المكالمات تلقائيًا ولا تثبت أن الرقم احتيالي.", color = Color(0xFFFFD27D), fontSize = 11.sp)
        LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(7.dp)) {
            items(entries, key = { it.id }) { entry ->
                Row(Modifier.fillMaxWidth().background(Panel, RoundedCornerShape(12.dp)).padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) { Text(entry.phone, color = Color.White, fontWeight = FontWeight.SemiBold); if (entry.label.isNotBlank()) Text(entry.label, color = Color.LightGray, fontSize = 11.sp) }
                    TextButton(onClick = { store.deleteShield(entry.id); refresh++ }) { Text("حذف") }
                }
            }
        }
    }
}

@Composable
private fun LegendAnalyticsScreen(requestPermissions: () -> Unit) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val allowed = context.checkSelfPermission(Manifest.permission.READ_CALL_LOG) == PackageManager.PERMISSION_GRANTED
    var refresh by remember { mutableIntStateOf(0) }
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) { val o = LifecycleEventObserver { _, e -> if (e == Lifecycle.Event.ON_RESUME) refresh++ }; lifecycleOwner.lifecycle.addObserver(o); onDispose { lifecycleOwner.lifecycle.removeObserver(o) } }
    val stats = remember(allowed, refresh) {
        if (!allowed) null else runCatching {
            var incoming = 0; var outgoing = 0; var missed = 0; var seconds = 0L; var total = 0
            context.contentResolver.query(CallLog.Calls.CONTENT_URI, arrayOf(CallLog.Calls.TYPE, CallLog.Calls.DURATION), null, null, null)?.use { c ->
                val typeCol = c.getColumnIndexOrThrow(CallLog.Calls.TYPE); val durationCol = c.getColumnIndexOrThrow(CallLog.Calls.DURATION)
                while (c.moveToNext()) { total++; seconds += c.getLong(durationCol); when (c.getInt(typeCol)) { CallLog.Calls.INCOMING_TYPE -> incoming++; CallLog.Calls.OUTGOING_TYPE -> outgoing++; CallLog.Calls.MISSED_TYPE -> missed++ } }
            }
            listOf(total.toLong(), incoming.toLong(), outgoing.toLong(), missed.toLong(), seconds)
        }.getOrNull()
    }
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text("إحصائيات سجل الهاتف", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold)
        if (!allowed) {
            Text("اعرض إحصائيات السجل بعد منح إذن قراءة سجل المكالمات.", color = Color.LightGray, fontSize = 12.sp)
            Button(onClick = requestPermissions) { Text("طلب الإذن") }
        } else if (stats == null) Text("تعذر قراءة السجل حاليًا.", color = Color.LightGray)
        else {
            StatLine("إجمالي المكالمات", stats[0].toString())
            StatLine("الواردة", stats[1].toString())
            StatLine("الصادرة", stats[2].toString())
            StatLine("الفائتة", stats[3].toString())
            StatLine("إجمالي مدة المكالمات", "${stats[4] / 3600} ساعة و${(stats[4] % 3600) / 60} دقيقة")
            Text("الإحصائيات محسوبة من السجل الذي يسمح Android للتطبيق بقراءته على هذا الهاتف.", color = Color.LightGray, fontSize = 10.sp)
            TextButton(onClick = { refresh++ }) { Text("تحديث البيانات") }
        }
    }
}

@Composable
private fun StatLine(label: String, value: String) {
    Row(Modifier.fillMaxWidth().background(Panel, RoundedCornerShape(12.dp)).padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, color = Color.LightGray, modifier = Modifier.weight(1f), fontSize = 13.sp)
        Text(value, color = Cyan, fontWeight = FontWeight.Bold, fontSize = 15.sp)
    }
}

@Composable
private fun LegendBackupScreen(store: LegendLocalStore) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val memories = store.memories()
    val shield = store.shieldEntries()
    var password by remember { mutableStateOf("") }
    var restoreMessage by remember { mutableStateOf("") }
    val saveLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) {
            val saved = runCatching {
                val encrypted = LegendBackupCrypto.encrypt(store.exportBackup(), password.toCharArray())
                context.contentResolver.openOutputStream(uri)?.bufferedWriter(Charsets.UTF_8)?.use { it.write(encrypted) }
                    ?: error("تعذر إنشاء ملف النسخة")
            }
            restoreMessage = saved.fold({ "تم حفظ نسخة احتياطية مشفرة بنجاح." }, { "تعذر حفظ النسخة: ${it.message ?: "خطأ غير معروف"}" })
        }
    }
    val restoreLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            val result = runCatching {
                val content = context.contentResolver.openInputStream(uri)?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }
                    ?: error("تعذر فتح الملف")
                val plain = LegendBackupCrypto.decrypt(content, password.toCharArray())
                store.restoreBackup(plain)
            }
            restoreMessage = result.fold({ "تم استيراد ${it.first} ذاكرة و${it.second} عنصر حماية/شريحة. لم يتم حذف البيانات الموجودة." }, { "فشل فك التشفير أو الاستيراد: ${it.message ?: "كلمة المرور غير صحيحة أو الملف تالف"}" })
        }
    }
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text("النسخ الاحتياطي والاستعادة", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold)
        Text("النسخة تشمل بيانات Legend التي أنشأتها داخل التطبيق فقط؛ ولا تشمل سجل الهاتف أو جهات الاتصال.", color = Color.LightGray, fontSize = 12.sp)
        Text("الملاحظات: ${memories.size} • قائمة المراجعة: ${shield.size}", color = Cyan)
        OutlinedTextField(password, { password = it }, Modifier.fillMaxWidth(), label = { Text("كلمة مرور التشفير (8 أحرف على الأقل)") }, singleLine = true)
        Button(onClick = { saveLauncher.launch("LegendDialerBackup_Encrypted.json") }, modifier = Modifier.fillMaxWidth(), enabled = password.length >= 8) { Text("حفظ نسخة احتياطية مشفرة") }
        OutlinedButton(onClick = { restoreLauncher.launch(arrayOf("application/json", "text/*", "application/octet-stream")) }, modifier = Modifier.fillMaxWidth(), enabled = password.isNotEmpty()) { Text("فك التشفير واستعادة نسخة") }
        if (restoreMessage.isNotBlank()) Text(restoreMessage, color = Cyan, fontSize = 12.sp)
        Text("يستخدم التشفير AES-256-GCM ومفتاحًا مشتقًا من كلمة المرور. لا يمكن استعادة الملف دون كلمة المرور نفسها؛ احتفظ بها في مكان آمن. الاستعادة تضيف البيانات ولا تحذف الموجودة.", color = Color(0xFFFFD27D), fontSize = 11.sp)
    }
}

@Composable
private fun LegendUnlockScreen(prefs: android.content.SharedPreferences, onUnlocked: () -> Unit) {
    var pin by remember { mutableStateOf("") }
    var error by remember { mutableStateOf("") }
    Column(Modifier.fillMaxSize().background(Night).padding(24.dp), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
        Text("LEGEND DIALER", color = Cyan, fontSize = 22.sp, fontWeight = FontWeight.Black)
        Spacer(Modifier.height(12.dp))
        Text("أدخل الرقم السري لفتح التطبيق", color = Color.White, fontSize = 16.sp)
        Spacer(Modifier.height(14.dp))
        OutlinedTextField(pin, { if (it.length <= 12 && it.all { ch -> ch.isDigit() }) pin = it }, label = { Text("الرقم السري") }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword))
        if (error.isNotBlank()) Text(error, color = Color(0xFFFF8293), fontSize = 12.sp)
        Spacer(Modifier.height(10.dp))
        Button(onClick = {
            val ok = LegendPinLock.verify(prefs, pin.toCharArray())
            pin = ""
            if (ok) onUnlocked() else error = "الرقم السري غير صحيح"
        }, enabled = pin.length in 6..12) { Text("فتح التطبيق") }
    }
}

@Composable
private fun SettingsScreen(onSetDefault: () -> Unit) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val lockPrefs = remember { context.getSharedPreferences("legend_app_lock", Context.MODE_PRIVATE) }
    var pin by remember { mutableStateOf("") }
    var confirm by remember { mutableStateOf("") }
    var message by remember { mutableStateOf("") }
    var enabled by remember { mutableStateOf(LegendPinLock.isEnabled(lockPrefs)) }
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("إعدادات Legend Dialer", color = Color.White, fontSize = 21.sp, fontWeight = FontWeight.Bold)
        Text("إدارة الصفة الافتراضية للتطبيق والصلاحيات من إعدادات Android.", color = Color.LightGray, fontSize = 13.sp)
        OutlinedButton(onClick = onSetDefault, modifier = Modifier.fillMaxWidth()) { Text("تعيين كتطبيق الاتصال الافتراضي") }
        Divider(color = Color(0xFF35405F))
        val vibPrefs = remember { context.getSharedPreferences("legend", Context.MODE_PRIVATE) }
        var vib by remember { mutableStateOf(vibPrefs.getBoolean("vibration", false)) }
        OutlinedButton(onClick = { vib = !vib; vibPrefs.edit().putBoolean("vibration", vib).apply() }, modifier = Modifier.fillMaxWidth()) { Text(if (vib) "الاهتزاز شغال دوس للالغاء" else "الاهتزاز ملغي دوس للتشغيل") }
        Text("قفل التطبيق برقم سري", color = Cyan, fontWeight = FontWeight.Bold)
        Text(if (enabled) "القفل مفعّل. سيُطلب الرقم السري عند فتح التطبيق." else "القفل غير مفعّل.", color = Color.LightGray, fontSize = 12.sp)
        if (!enabled) {
            OutlinedTextField(pin, { if (it.length <= 12 && it.all { ch -> ch.isDigit() }) pin = it }, Modifier.fillMaxWidth(), label = { Text("رقم سري من 6 إلى 12 رقمًا") }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword))
            OutlinedTextField(confirm, { if (it.length <= 12 && it.all { ch -> ch.isDigit() }) confirm = it }, Modifier.fillMaxWidth(), label = { Text("تأكيد الرقم السري") }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword))
            Button(onClick = {
                if (pin.length < 6) message = "اختر رقمًا سريًا من 6 أرقام على الأقل"
                else if (pin != confirm) message = "الرقمان غير متطابقين"
                else {
                    runCatching { LegendPinLock.setPin(lockPrefs, pin.toCharArray()) }
                        .onSuccess { enabled = true; message = "تم تفعيل قفل التطبيق" }
                        .onFailure { message = it.message ?: "تعذر تفعيل القفل" }
                    pin = ""; confirm = ""
                }
            }, modifier = Modifier.fillMaxWidth(), enabled = pin.length >= 6 && confirm.length >= 6) { Text("تفعيل القفل") }
        } else {
            OutlinedButton(onClick = { LegendPinLock.disable(lockPrefs); enabled = false; message = "تم إيقاف القفل" }, modifier = Modifier.fillMaxWidth()) { Text("إيقاف القفل") }
        }
        if (message.isNotBlank()) Text(message, color = Cyan, fontSize = 12.sp)
        Text("يُخزّن التطبيق بصمة تحقق مشتقة من الرقم السري مع ملح عشوائي، ولا يخزّن الرقم نفسه. هذا قفل داخل التطبيق وليس بديلًا عن قفل الهاتف أو تشفير بيانات Android.", color = Color(0xFFFFD27D), fontSize = 11.sp)
        Text("الخصوصية: لا يتم عرض سجل المكالمات أو جهات الاتصال إلا بعد منح الإذن من المستخدم.", color = Cyan, fontSize = 12.sp)
        Text("ملاحظة: اختيار تشغيل الأنظمة في مركز التحكم يحفظ تفضيلاتك محليًا؛ ولا يعني أن وظائف النظام غير المكتملة أصبحت نشطة.", color = Color(0xFFFFD27D), fontSize = 11.sp)
    }
}

@Composable
private fun NavTile(label: String, icon: androidx.compose.ui.graphics.vector.ImageVector, active: Boolean, onClick: () -> Unit) {
    TextButton(onClick = onClick) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(icon, contentDescription = label, tint = if (active) Cyan else Color.LightGray)
            Text(label, color = if (active) Cyan else Color.LightGray, fontSize = 9.sp)
        }
    }
}


