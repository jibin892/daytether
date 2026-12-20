package com.personalhealth

import android.app.KeyguardManager
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge

class AlarmActivity : ComponentActivity() {
    private val app get() = application as HealthApplication
    private var key: String? = null
    private val preferences by lazy { getSharedPreferences("health-reminders", MODE_PRIVATE) }
    private val cleared = android.content.SharedPreferences.OnSharedPreferenceChangeListener { _, setting ->
        if (setting == "active:" + key && key?.let(app.bridge.reminders::active) == null) finish()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (Build.VERSION.SDK_INT >= 27) {
            setShowWhenLocked(true)
            setTurnScreenOn(true)
        } else {
            @Suppress("DEPRECATION")
            window.addFlags(WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON)
        }
        preferences.registerOnSharedPreferenceChangeListener(cleared)
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() { key?.let { app.session.handleAlarm(it,"stop") }; finish() }
        })
        display(intent)
    }
    override fun onNewIntent(intent: Intent) { super.onNewIntent(intent); setIntent(intent); display(intent) }
    private fun display(source: Intent) {
        val id = source.getStringExtra("alarmKey") ?: return finish()
        val alert = app.bridge.reminders.active(id) ?: return finish()
        if (!app.session.isCurrentAlarm(id,alert.getLong("whenMs"))) return finish()
        key = id
        setContent {
            val locked = getSystemService(KeyguardManager::class.java).isKeyguardLocked
            RoutineAlarmScreen(app.session, id, locked) { action ->
                if (action in setOf("review","edit","add","remove")) {
                    app.bridge.reminders.clear(id)
                    startActivity(Intent(this,MainActivity::class.java).putExtra("manageKey",id)
                        .putExtra("manageAction",action).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP))
                } else app.session.handleAlarm(id,action)
                finish()
            }
        }
    }
    override fun onDestroy() { preferences.unregisterOnSharedPreferenceChangeListener(cleared); super.onDestroy() }
}
