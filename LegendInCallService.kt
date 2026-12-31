package com.legend.dialer

import android.content.Context
import android.content.Intent
import android.media.MediaRecorder
import android.media.Ringtone
import android.media.RingtoneManager
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.telecom.Call
import android.telecom.CallAudioState
import android.telecom.InCallService
import android.telecom.VideoProfile
import java.io.File
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

class LegendInCallService : InCallService() {
    private var ringtone: Ringtone? = null
    private var recorder: MediaRecorder? = null
    private var recordFile: File? = null

    override fun onCreate() { super.onCreate(); serviceInstance = this }

    override fun onDestroy() {
        stopRinging(); stopRecording()
        if (serviceInstance === this) serviceInstance = null
        super.onDestroy()
    }

    override fun onCallAdded(call: Call) {
        super.onCallAdded(call)
        activeCall = call
        call.registerCallback(callCallback)
        publish(call)
        if (call.state == Call.STATE_RINGING) startRinging()
        runCatching {
            startActivity(Intent(this, LegendCallActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            })
        }
    }

    override fun onCallRemoved(call: Call) {
        call.unregisterCallback(callCallback)
        stopRinging(); stopRecording()
        if (activeCall === call) activeCall = null
        _state.value = CallState()
        super.onCallRemoved(call)
    }

    override fun onCallAudioStateChanged(audioState: CallAudioState) {
        super.onCallAudioStateChanged(audioState)
        _state.value = _state.value.copy(
            muted = audioState.isMuted,
            speaker = audioState.route == CallAudioState.ROUTE_SPEAKER
        )
    }

    private val callCallback = object : Call.Callback() {
        override fun onStateChanged(call: Call, state: Int) {
            activeCall = call
            publish(call)
            if (state == Call.STATE_RINGING) startRinging() else stopRinging()
            if (state == Call.STATE_DISCONNECTED) stopRecording()
        }
    }

    private fun publish(call: Call) {
        _state.value = _state.value.copy(
            callState = call.state,
            number = call.details?.handle?.schemeSpecificPart.orEmpty(),
            connectTime = call.details?.connectTimeMillis ?: 0L
        )
    }

    private fun startRinging() {
        if (ringtone?.isPlaying == true) return
        runCatching {
            val uri = RingtoneManager.getActualDefaultRingtoneUri(this, RingtoneManager.TYPE_RINGTONE)
            ringtone = RingtoneManager.getRingtone(this, uri)?.apply {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) isLooping = true
                play()
            }
        }
        runCatching {
            val vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S)
                (getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as VibratorManager).defaultVibrator
            else @Suppress("DEPRECATION") getSystemService(Context.VIBRATOR_SERVICE) as Vibrator
            if(getSharedPreferences("legend",MODE_PRIVATE).getBoolean("vibration",false)) vibrator.vibrate(VibrationEffect.createWaveform(longArrayOf(0, 600, 400), 0))
        }
    }

    private fun stopRinging() {
        runCatching { ringtone?.stop() }; ringtone = null
        runCatching {
            val vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S)
                (getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as VibratorManager).defaultVibrator
            else @Suppress("DEPRECATION") getSystemService(Context.VIBRATOR_SERVICE) as Vibrator
            vibrator.cancel()
        }
    }

    private fun startRecording(): Boolean {
        if (recorder != null) return true
        return runCatching {
            val dir = File(getExternalFilesDir(null), "recordings").apply { mkdirs() }
            recordFile = File(dir, "call_${System.currentTimeMillis()}.m4a")
            recorder = (if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) MediaRecorder(this)
                        else @Suppress("DEPRECATION") MediaRecorder()).apply {
                setAudioSource(MediaRecorder.AudioSource.VOICE_COMMUNICATION)
                setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
                setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
                setAudioSamplingRate(44100)
                setOutputFile(recordFile!!.absolutePath)
                prepare(); start()
            }
            _state.value = _state.value.copy(recording = true)
            true
        }.getOrElse { recorder = null; false }
    }

    private fun stopRecording() {
        runCatching { recorder?.stop() }
        runCatching { recorder?.release() }
        recorder = null
        if (_state.value.recording) _state.value = _state.value.copy(recording = false)
    }

    data class CallState(
        val callState: Int = Call.STATE_DISCONNECTED,
        val number: String = "",
        val connectTime: Long = 0L,
        val muted: Boolean = false,
        val speaker: Boolean = false,
        val recording: Boolean = false
    )

    companion object {
        @Volatile var activeCall: Call? = null
            private set
        @Volatile private var serviceInstance: LegendInCallService? = null
        private val _state = MutableStateFlow(CallState())
        val state: StateFlow<CallState> = _state

        fun silenceRinging() { serviceInstance?.stopRinging() }
        fun answer() { serviceInstance?.stopRinging(); activeCall?.answer(VideoProfile.STATE_AUDIO_ONLY) }
        fun reject() { serviceInstance?.stopRinging(); activeCall?.reject(false, null) }
        fun end() { activeCall?.disconnect() }
        fun hold() { activeCall?.hold() }
        fun unhold() { activeCall?.unhold() }
        fun setMuted(muted: Boolean) { serviceInstance?.setMuted(muted) }
        fun setSpeaker(on: Boolean) {
            serviceInstance?.setAudioRoute(
                if (on) CallAudioState.ROUTE_SPEAKER else CallAudioState.ROUTE_EARPIECE
            )
        }
        fun toggleRecording(): Boolean {
            val s = serviceInstance ?: return false
            return if (s.recorder != null) { s.stopRecording(); true } else s.startRecording()
        }
        fun dtmf(digit: Char) { activeCall?.playDtmfTone(digit); activeCall?.stopDtmfTone() }
    }
}
