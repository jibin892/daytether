package com.personalhealth

import android.app.*
import android.content.*
import android.content.pm.ServiceInfo
import android.media.*
import android.os.*

/** Plays on the alarm stream only for an opted-in ringing occurrence. Stops after two minutes. */
class RoutineAlarmService : Service() {
    private val reminders get() = (application as HealthApplication).bridge.reminders
    private val prefs by lazy { getSharedPreferences("health-reminders",MODE_PRIVATE) }
    private var key: String? = null
    private var player: MediaPlayer? = null
    private var vibration: Vibrator? = null
    private val handler = Handler(Looper.getMainLooper())
    private val timeout = Runnable { key?.let(reminders::missed); stopSelf() }
    private val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, name ->
        if (name == "active:" + key && key?.let(reminders::active) == null) stopSelf()
    }
    override fun onCreate() { super.onCreate(); prefs.registerOnSharedPreferenceChangeListener(listener) }
    override fun onBind(intent: Intent?) = null
    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val id = intent?.getStringExtra("key")
        val stopAt = id?.let(reminders::active)?.optLong("ringUntil", Long.MAX_VALUE) ?: Long.MAX_VALUE
        if (stopAt <= System.currentTimeMillis()) {
            id?.let(reminders::clear)
            stopSelfResult(startId); return START_NOT_STICKY
        }
        val card = id?.let(reminders::ringingNotification)
        if(id == null || card == null || reminders.active(id)?.optLong("whenMs") != intent.getLongExtra("at",0)) {
            stopSelfResult(startId); return START_NOT_STICKY
        }
        val previous = key
        key = id
        if(previous != null && previous != id) reminders.missed(previous)
        releaseAudio()
        try {
            val number = 0x67000000 or (id.hashCode() and 0xffffff)
            if (Build.VERSION.SDK_INT >= 34) startForeground(number,card,ServiceInfo.FOREGROUND_SERVICE_TYPE_SHORT_SERVICE)
            else startForeground(number,card)
        } catch (_: RuntimeException) {
            reminders.postFallback(id); stopSelf(); return START_NOT_STICKY
        }
        if(Build.VERSION.SDK_INT>=26 && getSystemService(NotificationManager::class.java)
            .getNotificationChannel("routine-alarm-screen")?.importance == NotificationManager.IMPORTANCE_NONE) {
            reminders.clear(id); stopSelf(); return START_NOT_STICKY
        }
        val attributes = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build()
        val tones = (application as HealthApplication).bridge.alarmTone.playbackUris()
        playTone(tones.iterator(), attributes, stopAt)
        @Suppress("DEPRECATION")
        val vibrator = if(Build.VERSION.SDK_INT>=31) getSystemService(VibratorManager::class.java).defaultVibrator
            else getSystemService(Vibrator::class.java)
        vibration = vibrator
        val pattern=longArrayOf(0,400,1100)
        @Suppress("DEPRECATION")
        if(Build.VERSION.SDK_INT>=26) vibrator.vibrate(VibrationEffect.createWaveform(pattern,0),attributes)
        else vibrator.vibrate(pattern,0,attributes)
        handler.postDelayed(timeout,(stopAt - System.currentTimeMillis()).coerceIn(0,120000))
        return START_NOT_STICKY
    }
    private fun playTone(tones: Iterator<android.net.Uri>, attributes: AudioAttributes, stopAt: Long) {
        if (!tones.hasNext() || System.currentTimeMillis() >= stopAt) return
        val uri = tones.next()
        val media = MediaPlayer()
        player = media
        fun tryNext() {
            if (player !== media) return
            player = null
            media.release()
            playTone(tones, attributes, stopAt)
        }
        try {
            media.setWakeMode(this, PowerManager.PARTIAL_WAKE_LOCK)
            media.setAudioAttributes(attributes)
            media.setDataSource(this, uri)
            media.isLooping = true
            media.setOnPreparedListener {
                if (player === it && System.currentTimeMillis() < stopAt) {
                    try { it.start() } catch (_: IllegalStateException) { tryNext() }
                }
            }
            media.setOnErrorListener { _, _, _ -> tryNext(); true }
            media.prepareAsync()
        } catch (_: Exception) {
            tryNext()
        }
    }

    private fun releaseAudio() {
        handler.removeCallbacks(timeout)
        player?.release(); player=null
        vibration?.cancel(); vibration=null
    }
    override fun onTimeout(startId:Int) { timeout.run() }
    override fun onTimeout(startId:Int,fgsType:Int) { timeout.run() }
    override fun onDestroy() {
        releaseAudio()
        prefs.unregisterOnSharedPreferenceChangeListener(listener)
        stopForeground(STOP_FOREGROUND_REMOVE)
        super.onDestroy()
    }
    companion object {
        fun start(context:Context,key:String,at:Long):Boolean = try {
            val intent=Intent(context,RoutineAlarmService::class.java).putExtra("key",key).putExtra("at",at)
            if(Build.VERSION.SDK_INT>=26) context.startForegroundService(intent) else context.startService(intent)
            true
        } catch (_:RuntimeException) { false }
    }
}
