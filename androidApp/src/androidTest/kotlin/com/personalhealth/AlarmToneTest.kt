package com.personalhealth

import android.content.Context
import android.content.ContextWrapper
import android.media.RingtoneManager
import android.net.Uri
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.After
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test

class AlarmToneTest {
    private val base = InstrumentationRegistry.getInstrumentation().targetContext
    private val testPreferences = "alarm-tone-instrumentation"
    private val context = object : ContextWrapper(base) {
        override fun getSharedPreferences(name: String, mode: Int) = base.getSharedPreferences(testPreferences, mode)
    }
    private val defaultUri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)

    @After fun cleanUp() { base.deleteSharedPreferences(testPreferences) }

    @Test fun pickerFollowsDeviceDefaultAndOffersOnlyAlarmTones() {
        val store = AndroidAlarmTone(context)
        store.reset()
        val intent = store.pickerIntent()
        assertEquals(RingtoneManager.ACTION_RINGTONE_PICKER, intent.action)
        assertEquals(RingtoneManager.TYPE_ALARM, intent.getIntExtra(RingtoneManager.EXTRA_RINGTONE_TYPE, -1))
        assertTrue(intent.getBooleanExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_DEFAULT, false))
        assertFalse(intent.getBooleanExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_SILENT, true))
        assertEquals(listOf(defaultUri), store.playbackUris())
        assertEquals("Device default", store.name)
    }

    @Test fun installedToneSurvivesRestartRetainsFallbackAndCanBeReset() {
        val systemTone = RingtoneManager.getActualDefaultRingtoneUri(context, RingtoneManager.TYPE_ALARM)
        assumeTrue("Device needs an installed default alarm sound", systemTone != null && !RingtoneManager.isDefault(systemTone))
        val tone = requireNotNull(systemTone)
        val store = AndroidAlarmTone(context)
        assertTrue(store.select(tone, 0))
        val restored = AndroidAlarmTone(context)
        assertEquals(store.name, restored.name)
        assertEquals(listOf(tone, defaultUri), restored.playbackUris())
        @Suppress("DEPRECATION")
        assertEquals(tone, restored.pickerIntent().getParcelableExtra<Uri>(RingtoneManager.EXTRA_RINGTONE_EXISTING_URI))
        assertFalse(restored.select(Uri.parse("content://media/internal/audio/media/2147483647"), 0))
        assertEquals(listOf(tone, defaultUri), restored.playbackUris())
        assertTrue(restored.select(defaultUri, 0))
        assertEquals("Device default", AndroidAlarmTone(context).name)
        assertEquals(listOf(defaultUri), AndroidAlarmTone(context).playbackUris())
    }
}
