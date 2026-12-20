package com.personalhealth

import android.app.Activity
import android.app.KeyguardManager
import android.app.Notification
import android.app.NotificationManager
import android.os.Build
import android.os.SystemClock
import android.os.ParcelFileDescriptor
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test

class ReminderDeliveryTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val app get() = instrumentation.targetContext.applicationContext as HealthApplication
    private val notifications get() = app.getSystemService(NotificationManager::class.java)

    private fun keyEvent(name: String) {
        ParcelFileDescriptor.AutoCloseInputStream(instrumentation.uiAutomation.executeShellCommand("input keyevent $name")).use { it.readBytes() }
    }

    private fun queue(ring: Boolean) {
        assumeTrue("Notifications must be enabled on the test device", notifications.areNotificationsEnabled())
        instrumentation.runOnMainSync { assertEquals("", app.session.startReminderTest(ring)) }
    }

    private fun awaitNotification(title: String): Notification {
        val deadline = SystemClock.elapsedRealtime() + 35_000
        while (SystemClock.elapsedRealtime() < deadline) {
            notifications.activeNotifications.firstOrNull { it.notification.extras.getString(Notification.EXTRA_TITLE) == title }
                ?.let { return it.notification }
            SystemClock.sleep(200)
        }
        throw AssertionError("The device did not post $title")
    }

    @Test fun alarmDiagnosticsIncludeDndAndAudioReadiness() {
        val diagnostics = app.bridge.alarmDiagnostics()
        assertTrue("DND state should be reported", diagnostics.contains("Do Not Disturb:"))
        val expectedDndState = when (notifications.currentInterruptionFilter) {
            NotificationManager.INTERRUPTION_FILTER_ALL -> "Off; Android is not filtering interruptions."
            NotificationManager.INTERRUPTION_FILTER_ALARMS -> "Alarms only; alarm notifications are allowed"
            NotificationManager.INTERRUPTION_FILTER_PRIORITY -> "Priority only; your DND rules may silence alarms."
            NotificationManager.INTERRUPTION_FILTER_NONE -> "Total silence; DND may silence both the alarm sound and alert."
            else -> "Couldn’t read the current mode. Check your device’s DND settings."
        }
        assertTrue("Diagnostics should match the active DND filter: $expectedDndState", diagnostics.contains(expectedDndState))
        assertTrue("Alarm volume should be reported", diagnostics.contains("Alarm volume:"))
        assertTrue("Full-screen access should be reported", diagnostics.contains("Full-screen access:"))
    }

    @Test fun ordinaryNotificationArrivesAndDismisses() {
        queue(false)
        val notification = awaitNotification("Test notification")
        assertNull(notification.fullScreenIntent)
        notification.actions.single { it.title == "Dismiss test" }.actionIntent.send()
        val end = SystemClock.elapsedRealtime() + 5_000
        while (SystemClock.elapsedRealtime() < end && notifications.activeNotifications.any {
                it.notification.extras.getString(Notification.EXTRA_TITLE) == "Test notification" }) SystemClock.sleep(100)
        assertFalse(notifications.activeNotifications.any { it.notification.extras.getString(Notification.EXTRA_TITLE) == "Test notification" })
    }

    @Test fun lockedEmulatorShowsRingingAlarmAndStopAction() {
        assumeTrue("The lock-screen test runs on an emulator", Build.FINGERPRINT.contains("generic") || Build.HARDWARE in setOf("ranchu","goldfish"))
        assumeTrue("Full-screen alarm access is required", app.bridge.reminders.fullScreenAllowed())
        assumeTrue("The test keeps a secure device locked", !app.getSystemService(KeyguardManager::class.java).isDeviceSecure)
        val monitor = instrumentation.addMonitor(AlarmActivity::class.java.name, null, false)
        var activity: Activity? = null
        try {
            queue(true)
            keyEvent("KEYCODE_SLEEP")
            val notification = awaitNotification("Test alarm")
            assertEquals(Notification.CATEGORY_ALARM, notification.category)
            assertNotNull(notification.fullScreenIntent)
            activity = instrumentation.waitForMonitorWithTimeout(monitor, 8_000)
            val stop = notification.actions.single { it.title == "Stop test alarm" }
            stop.actionIntent.send()
            assertNotNull("Android must open the alarm Activity over the lock screen",activity)
        } finally {
            instrumentation.removeMonitor(monitor)
            activity?.let { instrumentation.runOnMainSync { it.finish() } }
            keyEvent("KEYCODE_WAKEUP")
            keyEvent("KEYCODE_MENU")
        }
    }
}
