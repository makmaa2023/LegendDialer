package com.legend.dialer

import android.Manifest
import android.app.*
import android.content.*
import android.content.pm.PackageManager
import android.database.Cursor
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.media.MediaPlayer
import android.media.MediaRecorder
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.CallLog
import android.provider.ContactsContract
import android.telecom.TelecomManager
import android.view.Gravity
import android.view.View
import android.widget.*
import java.io.File
import java.text.SimpleDateFormat
import java.util.*

class MainActivity : Activity() {
    private lateinit var root: LinearLayout
    private lateinit var content: LinearLayout
    private lateinit var prefs: SharedPreferences
    private var recorder: MediaRecorder? = null
    private var recordingFile: File? = null
    private var player: MediaPlayer? = null
    private var unlocked = false

    data class Item(val name: String, val number: String, val info: String)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefs = getSharedPreferences("legend", MODE_PRIVATE)
        requestPermissions(arrayOf(Manifest.permission.READ_CALL_LOG, Manifest.permission.READ_CONTACTS,
            Manifest.permission.CALL_PHONE, Manifest.permission.RECORD_AUDIO,
            Manifest.permission.READ_PHONE_STATE, Manifest.permission.ANSWER_PHONE_CALLS,
            Manifest.permission.READ_PHONE_NUMBERS), 1)
        buildUi()
        val pin = prefs.getString("pin", "") ?: ""
        if (pin.isNotEmpty()) askPin(pin) else { unlocked = true; showDialer() }
    }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
    private fun tv(t: String, size: Float = 20f, bold: Boolean = false) = TextView(this).apply {
        text = t; textSize = size; setTextColor(Color.WHITE); setPadding(dp(8), dp(8), dp(8), dp(8))
        if (bold) setTypeface(typeface, android.graphics.Typeface.BOLD)
    }
    private fun card(color:Int,radius:Float=28f)=GradientDrawable().apply{
        setColor(color);cornerRadius=radius
    }
    private fun btn(t: String, click: () -> Unit) = Button(this).apply {
        text = t; textSize = 19f; setTextColor(Color.WHITE); isAllCaps=false
        setPadding(dp(6),dp(14),dp(6),dp(14))
        background=card(Color.rgb(43,52,82),24f)
        setOnClickListener { click() }
        layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply{
            setMargins(dp(4),dp(4),dp(4),dp(4))
        }
    }
    private fun row(vararg views: View) = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL; views.forEach { addView(it) }
    }

    private fun buildUi() {
        root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(14),dp(18),dp(14),dp(10))
            background = GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                intArrayOf(Color.rgb(10,14,28),Color.rgb(24,20,48),Color.rgb(8,10,18))
            )
        }
        root.addView(tv("👑 LegendDialer",32f,true).apply{gravity=Gravity.CENTER})
        root.addView(tv("مدير مكالماتك اللي فاكر كل حاجة",18f).apply{
            gravity=Gravity.CENTER;setTextColor(Color.rgb(180,190,215))
        })
        val scroll = ScrollView(this)
        content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(4),dp(10),dp(4),dp(16))
        }
        scroll.addView(content)
        root.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))
        val tabs = row(btn("📞\nاتصال"){showDialer()}, btn("🕘\nالسجل"){showLog()}, btn("👥\nالاسماء"){showContacts()},
            btn("🧠\nالانظمة"){showSystems()}, btn("•••\nالمزيد"){showMore()}).apply{
            setPadding(dp(6),dp(8),dp(6),dp(8))
            background=card(Color.rgb(28,34,58),32f)
        }
        root.addView(tabs)
        setContentView(root)
    }

    private fun clear(title: String) { content.removeAllViews(); content.addView(tv(title, 24f, true)) }
    private fun has(p: String) = checkSelfPermission(p) == PackageManager.PERMISSION_GRANTED

    private fun addItem(item: Item) {
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(6),dp(6),dp(6),dp(6)) }
        val shownName = if(item.name=="بدون اسم"||item.name.isBlank()) lookupName(item.number) else item.name
        box.addView(tv("$shownName\n${item.number}\n${item.info}", 20f).apply {
            setOnClickListener { showDetail(shownName, item.number) }
            setOnLongClickListener { showServices(shownName,item.number); true }
        })
        box.addView(row(btn("فتح"){showDetail(shownName,item.number)},
            btn("اتصال"){call(item.number)}))
        content.addView(box)
    }

    private fun lookupName(number:String):String{
        try{
            val uri=Uri.withAppendedPath(ContactsContract.PhoneLookup.CONTENT_FILTER_URI,Uri.encode(number))
            contentResolver.query(uri,arrayOf(ContactsContract.PhoneLookup.DISPLAY_NAME),null,null,null)?.use{
                if(it.moveToFirst()) return it.getString(0) ?: number
            }
        }catch(e:Exception){}
        return number
    }
    private fun allContacts():List<Item>{
        val out=mutableListOf<Item>(); if(!has(Manifest.permission.READ_CONTACTS)) return out
        val seen=HashSet<String>()
        contentResolver.query(ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
            arrayOf(ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,ContactsContract.CommonDataKinds.Phone.NUMBER),null,null,null)?.use{
            while(it.moveToNext()){val n=it.getString(0)?:"";val num=it.getString(1)?:"";if(seen.add(num))out.add(Item(n,num,""))}
        }; return out
    }
    private fun showDialer(){
        clear("الاتصال")
        val input=EditText(this).apply{hint="اكتب الرقم او الاسم";setTextColor(Color.WHITE);setHintTextColor(Color.GRAY);textSize=26f;inputType=android.text.InputType.TYPE_CLASS_PHONE}
        content.addView(input)
        val results=LinearLayout(this).apply{orientation=LinearLayout.VERTICAL}
        fun refresh(){
            results.removeAllViews(); val q=input.text.toString().trim(); if(q.isEmpty())return
            val digits=q.filter{it.isDigit()}
            allContacts().filter{ (digits.isNotEmpty() && it.number.filter{c->c.isDigit()}.contains(digits)) || it.name.contains(q,true) }
                .take(30).forEach{ item->
                    val b=LinearLayout(this).apply{orientation=LinearLayout.VERTICAL}
                    b.addView(tv("${item.name}\n${item.number}",20f).apply{
                        setOnClickListener{showDetail(item.name,item.number)}
                        setOnLongClickListener{showServices(item.name,item.number);true}})
                    b.addView(row(btn("اتصال"){call(item.number)},btn("فتح"){showDetail(item.name,item.number)}))
                    results.addView(b)
                }
        }
        input.addTextChangedListener(object:android.text.TextWatcher{
            override fun afterTextChanged(e:android.text.Editable?){refresh()}
            override fun beforeTextChanged(s:CharSequence?,a:Int,b:Int,c:Int){}
            override fun onTextChanged(s:CharSequence?,a:Int,b:Int,c:Int){}
        })
        content.addView(row(btn("اتصال بالرقم المكتوب"){val n=input.text.toString().trim();if(n.isNotEmpty())call(n)},
            btn("مسح"){input.setText("")}))
        content.addView(results)
        content.addView(tv("المقترحات والمفضلة",20f,true))
        prefs.all.keys.filter{it.startsWith("fav_")}.take(10).forEach{
            val num=it.removePrefix("fav_"); addItem(Item(prefs.getString("name_"+num,num)?:"",num,"مفضلة"))}
    }
    private fun showServices(name:String,number:String){
        val items=arrayOf("اتصال","اتصال شريحة 1","اتصال شريحة 2","فتح ملف الرقم","التسجيلات والملاحظات والمتابعة","مفضلة","حظر او الغاء حظر","الشريحة المفضلة","نسخ الرقم")
        AlertDialog.Builder(this).setTitle("$name\n$number").setItems(items){_,w->
            when(w){0->call(number);1->call(number,0);2->call(number,1);3,4,7->showDetail(name,number)
                5->{toggle("fav",number);toast("اتعدلت المفضلة")}
                6->{toggle("block",number);toast("اتعدل الحظر")}
                8->{val cm=getSystemService(CLIPBOARD_SERVICE) as ClipboardManager;cm.setPrimaryClip(ClipData.newPlainText("number",number));toast("اتنسخ الرقم")}}
        }.show()
    }
    private val systems=listOf("المساعد الذكي والتنبيهات والاقتراحات","ملف لكل جهة اتصال وملاحظات ومتابعات","الحظر والتنبيهات","اوضاع العمل والمنزل والنوم والاجتماعات","مساعد المتابعة والردود المقترحة","ادارة الانتظار واعادة الاتصال","الايماءات والاختصارات","الاوامر والتنبيهات","تنبيهات المكالمات والمتابعات","احصائيات المكالمات","البحث الموحد داخل التطبيق","تخصيص واجهة المكالمة")
    private fun showSystems(){
        clear("الانظمة")
        systems.forEachIndexed{i,name->
            val on=prefs.getBoolean("sys_$i",true)
            content.addView(tv(name,20f).apply{setOnClickListener{openSystem(i,name)}})
            content.addView(row(btn("فتح النظام"){openSystem(i,name)},
                btn(if(on)"مفتوح - اقفل" else "مقفول - افتح"){prefs.edit().putBoolean("sys_$i",!on).apply();showSystems()}))
        }
        content.addView(tv("وظائف مستقبلية\nسكرتير صوتي ونسخ صوت وتحويل مكالمة لنص وكشف رقم غريب من بره",20f))
    }
    private fun openSystem(i:Int,name:String){
        when(i){
            0->showSuggestions();1->showContacts();2->showFiltered("block","المحظورون")
            3->showModes();4->showFiltered("follow","المتابعات والردود المقترحة")
            5->showRetry();6->showGestures();7->showCommands();8->showAlerts()
            9->showStats();10->showUnifiedSearch();11->showCustomize();else->showSystems()
        }
    }
    private fun showMore(){
        clear("المزيد")
        listOf("المفضلة" to {showFiltered("fav","المفضلة")},"المتابعات" to {showFiltered("follow","المتابعات")},
        "المحظورون" to {showFiltered("block","المحظورون")},"الاحصائيات" to {showStats()},
        "البحث الموحد" to {showUnifiedSearch()},"الاعدادات والقفل" to {showSettings()}).forEach{(t,a)->
            content.addView(btn(t){a()})}
    }
    private fun showSuggestions(){
        clear("المساعد الذكي والاقتراحات")
        content.addView(tv("متابعات مفتوحة",20f,true))
        prefs.all.keys.filter{it.startsWith("follow_")&&prefs.getBoolean(it,false)}.forEach{
            val num=it.removePrefix("follow_");addItem(Item(prefs.getString("name_"+num,num)?:"",num,prefs.getString("followtext_"+num,"")?:""))}
        content.addView(tv("اكتر ناس كلمتهم من السجل يظهروا في الاحصائيات",20f))
        content.addView(btn("افتح الاحصائيات"){showStats()})
    }
    private fun showModes(){
        clear("اوضاع العمل والمنزل والنوم والاجتماعات")
        listOf("عادي","عمل","منزل","نوم","اجتماعات","قيادة").forEach{m->
            content.addView(btn(m+(if(prefs.getString("mode","عادي")==m)" - الحالي" else "")){
                prefs.edit().putString("mode",m).apply();toast("الوضع بقى $m");showModes()})}
        content.addView(tv("الوضع بيتحفظ ويظهر في التنبيهات والمقترحات",20f))
    }
    private fun showRetry(){clear("ادارة الانتظار واعادة الاتصال");content.addView(tv("من السجل ضغطة طويلة على اي رقم واختار اتصال او افتح ملفه وحط متابعة بميعاد المعاودة",20f));content.addView(btn("افتح السجل"){showLog()})}
    private fun showGestures(){clear("الايماءات والاختصارات");content.addView(tv("ضغطة على الاسم تفتح ملفه\nضغطة طويلة تطلع كل الخدمات\nزر الاتصال يتصل على طول",20f))}
    private fun showCommands(){
        clear("الاوامر والتنبيهات")
        val e=EditText(this).apply{hint="اكتب امر او تنبيه لنفسك";setText(prefs.getString("command",""));setTextColor(Color.WHITE);setHintTextColor(Color.GRAY);textSize=20f}
        content.addView(e);content.addView(btn("حفظ"){prefs.edit().putString("command",e.text.toString()).apply();toast("اتحفظ")})
    }
    private fun showAlerts(){clear("تنبيهات المكالمات والمتابعات");content.addView(tv("الوضع الحالي "+(prefs.getString("mode","عادي")?:""),20f));showSuggestions()}
    private fun showStats(){
        clear("احصائيات المكالمات")
        if(!has(Manifest.permission.READ_CALL_LOG)){content.addView(tv("اسمح باذن السجل"));return}
        val counts=HashMap<String,Int>();var total=0L;var calls=0
        contentResolver.query(CallLog.Calls.CONTENT_URI,arrayOf(CallLog.Calls.NUMBER,CallLog.Calls.DURATION),null,null,null)?.use{
            while(it.moveToNext()){val n=it.getString(0)?:"";counts[n]=(counts[n]?:0)+1;total+=it.getLong(1);calls++}}
        content.addView(tv("عدد المكالمات $calls\nاجمالي المدة ${total/60} دقيقة",20f))
        counts.entries.sortedByDescending{it.value}.take(20).forEach{addItem(Item(lookupName(it.key),it.key,"عدد المكالمات ${it.value}"))}
    }
    private fun showUnifiedSearch(){
        clear("البحث الموحد")
        val e=EditText(this).apply{hint="اسم او رقم او كلمة من ملاحظة";setTextColor(Color.WHITE);setHintTextColor(Color.GRAY);textSize=20f}
        content.addView(e);val box=LinearLayout(this).apply{orientation=LinearLayout.VERTICAL};content.addView(box)
        content.addView(btn("بحث"){box.removeAllViews();val q=e.text.toString().trim()
            allContacts().filter{it.name.contains(q,true)||it.number.contains(q)||(prefs.getString(key("note",it.number),"")?:"").contains(q,true)}
            .take(30).forEach{item->val b=LinearLayout(this).apply{orientation=LinearLayout.VERTICAL}
                b.addView(tv("${item.name}\n${item.number}",20f).apply{setOnClickListener{showDetail(item.name,item.number)};setOnLongClickListener{showServices(item.name,item.number);true}})
                b.addView(row(btn("اتصال"){call(item.number)},btn("فتح"){showDetail(item.name,item.number)}));box.addView(b)}})
    }
    private fun showCustomize(){
        clear("تخصيص واجهة المكالمة")
        content.addView(tv("حجم الخط والوضع الحالي يتحفظوا في التطبيق",20f))
        listOf("خط عادي","خط كبير","خط كبير جدا").forEachIndexed{i,t->
            content.addView(btn(t){prefs.edit().putInt("font",i).apply();toast("اتحفظ $t")})}
    }

    private fun showLog() {
        if (!unlocked) return
        clear("سجل المكالمات")
        if (!has(Manifest.permission.READ_CALL_LOG)) { content.addView(tv("اسمح باذن سجل المكالمات")); return }
        val c: Cursor? = contentResolver.query(CallLog.Calls.CONTENT_URI,
            arrayOf(CallLog.Calls.CACHED_NAME, CallLog.Calls.NUMBER, CallLog.Calls.TYPE, CallLog.Calls.DATE, CallLog.Calls.DURATION),
            null, null, CallLog.Calls.DATE + " DESC")
        var n = 0
        c?.use {
            while (it.moveToNext() && n < 200) {
                val name = it.getString(0) ?: "بدون اسم"; val num = it.getString(1) ?: continue
                val type = when(it.getInt(2)){1->"واردة";2->"صادرة";3->"فائتة";else->"مكالمة"}
                val date = SimpleDateFormat("dd/MM HH:mm", Locale.getDefault()).format(Date(it.getLong(3)))
                addItem(Item(name, num, "$type  $date  المدة ${it.getLong(4)} ثانية")); n++
            }
        }
        if (n==0) content.addView(tv("لا توجد مكالمات"))
    }

    private fun showContacts() {
        clear("جهات الاتصال")
        val search = EditText(this).apply { hint = "ابحث بالاسم او الرقم"; setTextColor(Color.WHITE); setHintTextColor(Color.GRAY); textSize=20f }
        content.addView(search)
        val listBox = LinearLayout(this).apply{orientation=LinearLayout.VERTICAL}
        content.addView(btn("بحث"){
            listBox.removeAllViews()
            val q = search.text.toString().trim()
            if (!has(Manifest.permission.READ_CONTACTS)) { listBox.addView(tv("اسمح باذن جهات الاتصال")); return@btn }
            val c = contentResolver.query(ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                arrayOf(ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME, ContactsContract.CommonDataKinds.Phone.NUMBER),
                null,null,ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME+" ASC")
            var n=0; val seen=HashSet<String>()
            c?.use{ while(it.moveToNext() && n<300){
                val name=it.getString(0)?:""; val num=it.getString(1)?:""
                if(q.isNotEmpty() && !name.contains(q,true) && !num.contains(q)) continue
                if(!seen.add(num)) continue
                val old=content
                val b=LinearLayout(this).apply{orientation=LinearLayout.VERTICAL}
                b.addView(tv("$name\n$num",20f).apply{setOnClickListener{showDetail(name,num)}})
                b.addView(row(btn("فتح"){showDetail(name,num)},btn("اتصال"){call(num)}))
                listBox.addView(b); n++
            }}
            if(n==0) listBox.addView(tv("لا توجد نتائج"))
        })
        content.addView(listBox)
    }

    private fun key(kind:String, number:String) = kind+"_"+number.filter{it.isDigit()||it=='+'}
    private fun isOn(kind:String, number:String) = prefs.getBoolean(key(kind,number), false)
    private fun toggle(kind:String, number:String){ prefs.edit().putBoolean(key(kind,number), !isOn(kind,number)).apply() }

    private fun showFiltered(kind:String, title:String){
        clear(title)
        val all = prefs.all.keys.filter{it.startsWith(kind+"_")}
        if(all.isEmpty()){content.addView(tv("فاضي لسه افتح اي رقم وضيفه من صفحته"));return}
        all.forEach{
            val num=it.removePrefix(kind+"_")
            val name=prefs.getString("name_"+num,num)?:""
            val extra=if(kind=="follow") prefs.getString("followtext_"+num,"")?:"" else ""
            addItem(Item(name,num,extra))
        }
    }

    private fun showDetail(name:String, number:String){
        prefs.edit().putString("name_"+number.filter{it.isDigit()||it=='+'},name).apply()
        clear(name)
        content.addView(tv(number,22f))
        content.addView(row(btn("اتصال"){call(number)}, btn("اتصال شريحة 1"){call(number,0)}, btn("اتصال شريحة 2"){call(number,1)}))
        content.addView(row(
            btn(if(isOn("fav",number))"ازالة من المفضلة" else "اضافة للمفضلة"){toggle("fav",number);showDetail(name,number)},
            btn(if(isOn("block",number))"الغاء الحظر" else "حظر"){toggle("block",number);toast(if(isOn("block",number))"اتحظر في التطبيق" else "اتلغى الحظر");showDetail(name,number)}
        ))
        content.addView(tv("الشريحة المفضلة لهذا الرقم",20f,true))
        val sim=prefs.getInt(key("sim",number),-1)
        content.addView(tv(when(sim){0->"الحالية شريحة 1";1->"الحالية شريحة 2";else->"الحالية اسأل كل مرة"}))
        content.addView(row(btn("اسأل كل مرة"){prefs.edit().putInt(key("sim",number),-1).apply();showDetail(name,number)},
            btn("شريحة 1"){prefs.edit().putInt(key("sim",number),0).apply();showDetail(name,number)},
            btn("شريحة 2"){prefs.edit().putInt(key("sim",number),1).apply();showDetail(name,number)}))

        content.addView(tv("ملاحظة مكتوبة",20f,true))
        val note=EditText(this).apply{setText(prefs.getString(key("note",number),""));setTextColor(Color.WHITE);textSize=20f;hint="اكتب اتفقتوا على ايه";setHintTextColor(Color.GRAY)}
        content.addView(note)
        content.addView(btn("حفظ الملاحظة"){prefs.edit().putString(key("note",number),note.text.toString()).apply();toast("اتحفظت")})

        content.addView(tv("متابعة",20f,true))
        val follow=EditText(this).apply{setText(prefs.getString("followtext_"+number.filter{it.isDigit()||it=='+'},""));setTextColor(Color.WHITE);textSize=20f;hint="مثال اكلمه بكره الساعة 5";setHintTextColor(Color.GRAY)}
        content.addView(follow)
        content.addView(row(btn("حفظ المتابعة"){
            prefs.edit().putBoolean(key("follow",number),true).putString("followtext_"+number.filter{it.isDigit()||it=='+'},follow.text.toString()).apply();toast("اتحفظت المتابعة")
        },btn("انهاء المتابعة"){prefs.edit().putBoolean(key("follow",number),false).apply();toast("خلصت")}))

        content.addView(tv("تسجيل ملاحظة بصوتك",20f,true))
        content.addView(row(btn("تسجيل"){startRecording(number)},btn("ايقاف وحفظ"){stopRecording();showDetail(name,number)}))
        val dir=File(filesDir,"voice_"+number.filter{it.isDigit()})
        val files=dir.listFiles()?.sortedByDescending{it.lastModified()}?:emptyList()
        if(files.isEmpty()) content.addView(tv("لا توجد تسجيلات عند الرقم ده"))
        files.forEach{f->
            content.addView(tv(f.name,18f))
            content.addView(row(btn("تشغيل"){play(f)},btn("ايقاف"){player?.stop();player?.release();player=null},
                btn("حذف"){f.delete();showDetail(name,number)}))
        }
        content.addView(btn("رجوع للسجل"){showLog()})
    }

    private fun startRecording(number:String){
        if(!has(Manifest.permission.RECORD_AUDIO)){toast("اسمح باذن الميكروفون");return}
        val dir=File(filesDir,"voice_"+number.filter{it.isDigit()}); dir.mkdirs()
        recordingFile=File(dir,SimpleDateFormat("yyyyMMdd_HHmmss",Locale.US).format(Date())+".m4a")
        recorder=if(Build.VERSION.SDK_INT>=31) MediaRecorder(this) else MediaRecorder()
        recorder?.apply{
            setAudioSource(MediaRecorder.AudioSource.MIC)
            setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
            setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
            setOutputFile(recordingFile!!.absolutePath); prepare(); start()
        }
        toast("بيسجل دلوقتي اتكلم وبعدين دوس ايقاف وحفظ")
    }
    private fun stopRecording(){ try{recorder?.stop()}catch(e:Exception){}; recorder?.release(); recorder=null; toast("اتحفظ التسجيل") }
    private fun play(f:File){ player?.release(); player=MediaPlayer().apply{setDataSource(f.absolutePath);prepare();start()} }

    private fun call(number:String, forcedSim:Int=-2){
        if(isOn("block",number)){toast("الرقم ده محظور في التطبيق");return}
        val sim=if(forcedSim==-2) prefs.getInt(key("sim",number),-1) else forcedSim
        val intent=Intent(Intent.ACTION_CALL,Uri.parse("tel:"+Uri.encode(number)))
        if(sim>=0){
            intent.putExtra("com.android.phone.extra.slot",sim)
            intent.putExtra("slot",sim); intent.putExtra("simSlot",sim)
            try{
                val tm=getSystemService(TelecomManager::class.java)
                val accounts=tm.callCapablePhoneAccounts
                if(sim<accounts.size) intent.putExtra(TelecomManager.EXTRA_PHONE_ACCOUNT_HANDLE,accounts[sim])
            }catch(e:Exception){}
        }
        try{startActivity(intent)}catch(e:Exception){
            startActivity(Intent(Intent.ACTION_DIAL,Uri.parse("tel:"+Uri.encode(number))))
        }
    }

    private fun showSettings(){
        clear("الاعدادات")
        content.addView(tv("القفل برقم سري",20f,true))
        val pin=EditText(this).apply{hint="اكتب رقم سري جديد او سيبه فاضي للالغاء";inputType=android.text.InputType.TYPE_CLASS_NUMBER or android.text.InputType.TYPE_NUMBER_VARIATION_PASSWORD;setTextColor(Color.WHITE);setHintTextColor(Color.GRAY);textSize=20f}
        content.addView(pin)
        content.addView(btn("حفظ الرقم السري"){prefs.edit().putString("pin",pin.text.toString()).apply();toast("اتحفظ")})
        content.addView(tv("الانظمة شغالة كده\nالسجل وجهات الاتصال للوصول للرقم\nالضغطة على الاسم تفتح صفحة الرقم\nمن صفحة الرقم الاتصال والمفضلة والحظر والشريحة المفضلة والملاحظة والمتابعة والتسجيل الصوتي\nالمفضلة والمتابعات من فوق تجمع اللي ضفتهم",20f))
    }

    private fun askPin(pin:String){
        clear("ادخل الرقم السري")
        val input=EditText(this).apply{inputType=android.text.InputType.TYPE_CLASS_NUMBER or android.text.InputType.TYPE_NUMBER_VARIATION_PASSWORD;setTextColor(Color.WHITE);textSize=24f}
        content.addView(input)
        content.addView(btn("فتح"){ if(input.text.toString()==pin){unlocked=true;showDialer()} else toast("الرقم غلط") })
    }
    private fun toast(s:String)=Toast.makeText(this,s,Toast.LENGTH_LONG).show()
    override fun onDestroy(){ player?.release(); recorder?.release(); super.onDestroy() }
}
