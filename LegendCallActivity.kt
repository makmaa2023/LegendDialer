package com.legend.dialer

import android.os.Bundle
import android.telecom.Call
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay

class LegendCallActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setShowWhenLocked(true)
        setTurnScreenOn(true)
        setContent {
            MaterialTheme(colorScheme = darkColorScheme(primary = Color(0xFFC4B5FD), background = Color(0xFF12082E), surface = Color(0xFF141B35))) {
                CallControls(onClose = { finish() })
            }
        }
    }
}

@Composable
private fun CallControls(onClose: () -> Unit) {
    val s by LegendInCallService.state.collectAsState()
    val ctx = androidx.compose.ui.platform.LocalContext.current
    var showKeypad by remember { mutableStateOf(false) }
    var recordMsg by remember { mutableStateOf("") }
    var seconds by remember { mutableLongStateOf(0L) }

    LaunchedEffect(s.callState, s.connectTime) {
        if (s.callState == Call.STATE_ACTIVE && s.connectTime > 0) {
            while (true) {
                seconds = (System.currentTimeMillis() - s.connectTime) / 1000
                delay(1000)
            }
        }
    }
    LaunchedEffect(s.callState) {
        if (s.callState == Call.STATE_DISCONNECTED) { delay(800); onClose() }
    }

    val status = when (s.callState) {
        Call.STATE_RINGING -> "ظ…ظƒط§ظ„ظ…ط© ظˆط§ط±ط¯ط©"
        Call.STATE_DIALING, Call.STATE_CONNECTING -> "ط¬ط§ط±ظٹ ط§ظ„ط§طھطµط§ظ„"
        Call.STATE_HOLDING -> "ط§ظ„ظ…ظƒط§ظ„ظ…ط© ظ‚ظٹط¯ ط§ظ„ط§ظ†طھط¸ط§ط±"
        Call.STATE_ACTIVE -> "%02d:%02d".format(seconds / 60, seconds % 60)
        else -> "ظ…ظƒط§ظ„ظ…ط© ط¬ط§ط±ظٹط©"
    }

    Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0xFF3B1470), Color(0xFF12082E)))), contentAlignment = Alignment.Center) {
        Column(Modifier.fillMaxWidth().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Text("LEGEND DIALER", color = Color(0xFFC4B5FD), fontSize = 13.sp, fontWeight = FontWeight.Bold, letterSpacing = 3.sp)
            Box(Modifier.size(112.dp).background(Brush.linearGradient(listOf(Color(0xFF314B7B), Color(0xFF6B55A6))), CircleShape), contentAlignment = Alignment.Center) {
                Text("L", color = Color.White, fontSize = 54.sp, fontWeight = FontWeight.Black)
            }
            Text(s.number.ifBlank { "ظ…ظƒط§ظ„ظ…ط© ظ‡ط§طھظپظٹط©" }, color = Color.White, fontSize = 23.sp, fontWeight = FontWeight.Bold)
            Text(status, color = Color(0xFFC4B5FD), fontSize = 15.sp)
            if (s.recording) Text("â—ڈ ط¬ط§ط±ظٹ ط§ظ„طھط³ط¬ظٹظ„", color = Color(0xFFFF5566), fontSize = 14.sp, fontWeight = FontWeight.Bold)
            if (recordMsg.isNotBlank()) Text(recordMsg, color = Color.LightGray, fontSize = 12.sp)

            if (s.callState == Call.STATE_RINGING) {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) { OutlinedButton(onClick={LegendInCallService.silenceRinging()}){Text("كتم الرنين")}; OutlinedButton(onClick={ctx.startActivity(android.content.Intent(android.content.Intent.ACTION_INSERT).apply{type=android.provider.ContactsContract.Contacts.CONTENT_TYPE;putExtra(android.provider.ContactsContract.Intents.Insert.PHONE,s.number)})}){Text("حفظ الرقم")} }
                Row(horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                    Button(onClick = { LegendInCallService.reject() }, colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFB8324B)), modifier = Modifier.height(56.dp)) { Text("ط±ظپط¶") }
                    Button(onClick = { LegendInCallService.answer() }, colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF168B68)), modifier = Modifier.height(56.dp)) { Text("ط±ط¯") }
                }
            } else {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    ControlButton(if (s.muted) "ط¥ظ„ط؛ط§ط، ط§ظ„ظƒطھظ…" else "ظƒطھظ…", s.muted, Modifier.weight(1f)) { LegendInCallService.setMuted(!s.muted) }
                    ControlButton("ط§ط³ط¨ظٹظƒط±", s.speaker, Modifier.weight(1f)) { LegendInCallService.setSpeaker(!s.speaker) }
                    ControlButton(if (s.callState == Call.STATE_HOLDING) "ط§ط³طھط¦ظ†ط§ظپ" else "ط§ظ†طھط¸ط§ط±", s.callState == Call.STATE_HOLDING, Modifier.weight(1f)) {
                        if (s.callState == Call.STATE_HOLDING) LegendInCallService.unhold() else LegendInCallService.hold()
                    }
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    ControlButton(if (s.recording) "ط¥ظٹظ‚ط§ظپ ط§ظ„طھط³ط¬ظٹظ„" else "طھط³ط¬ظٹظ„", s.recording, Modifier.weight(1f)) {
                        recordMsg = if (LegendInCallService.toggleRecording()) "" else "ط§ظ„طھط³ط¬ظٹظ„ ط؛ظٹط± ظ…طھط§ط­ ط¹ظ„ظ‰ ط§ظ„ط¬ظ‡ط§ط² ط¯ظ‡"
                    }
                    ControlButton("ظ„ظˆط­ط© ط£ط±ظ‚ط§ظ…", showKeypad, Modifier.weight(1f)) { showKeypad = !showKeypad }
                }
                if (showKeypad) {
                    listOf("123", "456", "789", "*0#").forEach { row ->
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            row.forEach { d ->
                                OutlinedButton(onClick = { LegendInCallService.dtmf(d) }, modifier = Modifier.size(64.dp), shape = CircleShape) { Text(d.toString(), fontSize = 20.sp) }
                            }
                        }
                    }
                }
                Button(onClick = { LegendInCallService.end() }, modifier = Modifier.fillMaxWidth().height(54.dp), colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFB8324B)), shape = RoundedCornerShape(18.dp)) { Text("ط¥ظ†ظ‡ط§ط، ط§ظ„ظ…ظƒط§ظ„ظ…ط©", fontWeight = FontWeight.Bold) }
            }
        }
    }
}

@Composable
private fun ControlButton(label: String, active: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    if (active) Button(onClick = onClick, modifier = modifier.height(52.dp)) { Text(label) }
    else OutlinedButton(onClick = onClick, modifier = modifier.height(52.dp)) { Text(label) }
}
