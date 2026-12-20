package com.personalhealth

import com.personalhealth.core.notifications.AndroidReminders
import com.personalhealth.core.health.HealthReader
import android.app.NotificationManager
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.util.AtomicFile
import java.io.File
import org.json.JSONObject

class AndroidDevice(private val app:HealthApplication): DeviceBridge, AlarmToneSettings, WatchActivityDevice {
    internal val alarmTone = AndroidAlarmTone(app)
    override val alarmToneName: String get() = alarmTone.name
    override fun chooseAlarmTone() { activity?.chooseAlarmTone() }
    var activity:MainActivity?=null
    private val file=AtomicFile(File(app.noBackupFilesDir,"personal-plan.json"))
    internal val reminders=AndroidReminders(app,ReminderReceiver::class.java,MainActivity::class.java,AlarmActivity::class.java)
    private val options=app.getSharedPreferences("health-options",0)
    private var lastSuccessAt=options.getLong("activityLastSuccess",0).takeIf{it>0}
    private var readings=JSONObject().put("message","Connect Health Connect to read today’s steps and active energy.").put("lastSuccessAt",lastSuccessAt).toString()
    private var reading=false
    private val linkedReads = mutableSetOf<String>()
    private val backfilled = mutableMapOf<String, String>()
    private var readingHistory=false
    private var historyKey: String? = null
    override fun readPlan():String? = try { file.openRead().bufferedReader().use{it.readText()} } catch(e:java.io.FileNotFoundException) {
        if(file.baseFile.exists()) throw e else null
    }
    override fun writePlan(value:String):Boolean {
        val out=try { file.startWrite() } catch(_:Exception) {return false}
        return try {out.write(value.toByteArray(Charsets.UTF_8));file.finishWrite(out);true}
            catch(_:Exception){file.failWrite(out);false}
    }
    override fun schedule(payload:String) {
        reminders.replace(payload) { key, at -> app.currentSession?.waitingForDelivery(key,at) ?: true }
        for(key in reminders.activeKeys()){
            val data=reminders.active(key) ?: continue
            val plan=app.currentSession ?: continue
            if(!plan.isCurrentAlarm(key,data.optLong("whenMs")) || System.currentTimeMillis()-data.optLong("whenMs")>120000) reminders.clear(key)
        }
    }
    override fun notificationsAllowed():Boolean {
        val manager=app.getSystemService(NotificationManager::class.java)
        return manager.areNotificationsEnabled() && (Build.VERSION.SDK_INT<26 || manager.getNotificationChannel("personal-routines")?.importance != NotificationManager.IMPORTANCE_NONE)
    }
    override fun liveUpdatesSupported() = Build.VERSION.SDK_INT >= 36
    override fun liveUpdatesAllowed() = !liveUpdatesSupported() ||
        app.getSystemService(NotificationManager::class.java).canPostPromotedNotifications()
    override fun openLiveUpdatesSettings() { activity?.requestLiveUpdateAccess() }
    fun ringingChannelNeedingSetup(): String? {
        if (Build.VERSION.SDK_INT < 26) return null
        val manager = app.getSystemService(NotificationManager::class.java)
        return listOf("routine-alarm-screen", "routine-alarms").firstOrNull { id ->
            manager.getNotificationChannel(id)?.let { it.importance < NotificationManager.IMPORTANCE_HIGH } == true
        }
    }
    fun appNotificationsAllowed()=app.getSystemService(NotificationManager::class.java).areNotificationsEnabled()
    override fun alarmDiagnostics(): String {
        val manager = app.getSystemService(NotificationManager::class.java)
        val audio = app.getSystemService(AudioManager::class.java)
        val lines = mutableListOf<String>()
        lines += "Notifications: ${if (appNotificationsAllowed()) "Allowed" else "Off — turn on notifications for Daytether in Settings."}"
        lines += "Regular reminders: ${if (notificationsAllowed()) "Enabled." else "Off or disabled in the Routine reminders channel."}"
        if (Build.VERSION.SDK_INT >= 26) {
            listOf("routine-alarm-screen" to "Full-screen alarm channel", "routine-alarms" to "Ringing alarm channel")
                .forEach { (id, label) ->
                    val channel = manager.getNotificationChannel(id)
                    val state = when {
                        channel == null -> "created when the first alarm is shown"
                        channel.importance == NotificationManager.IMPORTANCE_NONE -> "off — enable it in notification settings"
                        channel.importance < NotificationManager.IMPORTANCE_HIGH -> "below High — set it to High in notification settings"
                        else -> "High importance"
                    }
                    lines += "$label: $state."
                }
        }
        lines += "Exact timing: ${if (Build.VERSION.SDK_INT < 31) "Not required on this Android version." else if (reminders.exactAllowed()) "Allowed." else "Off — allow alarms and reminders in Settings."}"
        lines += "Full-screen access: ${if (Build.VERSION.SDK_INT < 34) "Available on this Android version." else if (reminders.fullScreenAllowed()) "Allowed." else "Off — allow full-screen alarms in Settings."}"
        val dndFilter = if (Build.VERSION.SDK_INT >= 23) runCatching { manager.currentInterruptionFilter }.getOrDefault(NotificationManager.INTERRUPTION_FILTER_UNKNOWN)
            else NotificationManager.INTERRUPTION_FILTER_UNKNOWN
        lines += "Do Not Disturb: " + when (dndFilter) {
            NotificationManager.INTERRUPTION_FILTER_ALL -> "Off; Android is not filtering interruptions."
            NotificationManager.INTERRUPTION_FILTER_ALARMS -> "Alarms only; alarm notifications are allowed, but alarm volume still applies."
            NotificationManager.INTERRUPTION_FILTER_PRIORITY -> "Priority only; your DND rules may silence alarms. Check allowed interruptions."
            NotificationManager.INTERRUPTION_FILTER_NONE -> "Total silence; DND may silence both the alarm sound and alert."
            else -> "Couldn’t read the current mode. Check your device’s DND settings."
        }
        val level = audio.getStreamVolume(AudioManager.STREAM_ALARM)
        val max = audio.getStreamMaxVolume(AudioManager.STREAM_ALARM)
        lines += "Alarm volume: ${if (max <= 0) "Unavailable." else if (level == 0) "Muted — raise the alarm volume on your device." else "$level of $max."}"
        lines += "When unlocked, Android normally shows an expanded alert instead of opening the full-screen alarm."
        return lines.joinToString("\n")
    }
    override fun canOpenDoNotDisturbSettings() = true
    override fun openDoNotDisturbSettings() {
        val host = activity ?: return
        try { host.startActivity(Intent(Settings.ACTION_ZEN_MODE_PRIORITY_SETTINGS)) }
        catch (_: android.content.ActivityNotFoundException) {
            try { host.startActivity(Intent(Settings.ACTION_SOUND_SETTINGS)) }
            catch (_: android.content.ActivityNotFoundException) { host.startActivity(Intent(Settings.ACTION_SETTINGS)) }
        }
    }
    override fun setStoreUpdateScreen(visible: Boolean) { activity?.storeUpdates?.setVisible(visible) }
    override fun askNotifications(){activity?.askAlerts()}
    override fun choosePersonPhoto(personId: String) { activity?.choosePersonPhoto(personId) }
    override fun choosePhoneContact(onSelected: (String) -> Unit) { activity?.choosePhoneContact(onSelected) }
    override fun shareText(text:String) {
        activity?.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT,text),null))
    }
    override fun exportBackup(filename: String, contents: String) {
        val host = activity
        if (host == null) app.currentSession?.reminderNotice("Open Daytether again to save your backup.")
        else host.exportBackup(filename, contents)
    }
    override fun importBackup(onSelected: (String) -> Unit) {
        val host = activity
        if (host == null) app.currentSession?.reminderNotice("Open Daytether again to import a backup.")
        else host.importBackup(onSelected)
    }
    override fun shareToWhatsApp(phoneNumber: String?, text: String) {
        val host = activity ?: return
        val digits = phoneNumber.orEmpty().filter { it in '0'..'9' }.takeIf { it.length in 7..15 }
        val uri = Uri.parse(if (digits == null) "https://wa.me/?text=${Uri.encode(text)}"
            else "https://wa.me/$digits?text=${Uri.encode(text)}")
        for (packageName in listOf("com.whatsapp", "com.whatsapp.w4b")) {
            try {
                host.startActivity(Intent(Intent.ACTION_VIEW, uri).setPackage(packageName))
                return
            } catch (_: android.content.ActivityNotFoundException) { }
        }
        shareText(text)
    }
    override fun openPhoneCall(number: String) {
        val host = activity ?: return
        val safeNumber = number.filter { it in '0'..'9' || it == '+' }
        if (safeNumber.isBlank()) return
        try { host.startActivity(Intent(Intent.ACTION_DIAL, Uri.parse("tel:${Uri.encode(safeNumber)}"))) }
        catch (_: android.content.ActivityNotFoundException) { }
    }
    override fun sendTextMessage(number: String, message: String) {
        val host = activity ?: return
        val safeNumber = number.filter { it in '0'..'9' || it == '+' }
        if (safeNumber.isBlank()) return
        val intent = Intent(Intent.ACTION_SENDTO, Uri.fromParts("smsto", safeNumber, null))
            .putExtra("sms_body", message)
        try { host.startActivity(intent) }
        catch (_: android.content.ActivityNotFoundException) { shareText(message) }
    }
    override fun openInstagramChat(handle: String) {
        val username = handle.trim().removePrefix("@").filter { it.isLetterOrDigit() || it == '.' || it == '_' }
        if (username.isBlank()) return
        val host = activity ?: return
        val uri = Uri.parse("https://ig.me/m/$username")
        try { host.startActivity(Intent(Intent.ACTION_VIEW, uri).setPackage("com.instagram.android")) }
        catch (_: android.content.ActivityNotFoundException) {
            try { host.startActivity(Intent(Intent.ACTION_VIEW, uri)) }
            catch (_: android.content.ActivityNotFoundException) { shareText(uri.toString()) }
        }
    }
    override fun alarmAccess():String = when {
        !appNotificationsAllowed()->"Allow notifications to hear ringing reminders."
        ringingChannelNeedingSetup()!=null->"Set the alarm notification channel to High so Android can show it over the lock screen."
        !reminders.exactAllowed()->"Allow alarms and reminders for precise delivery. Other reminders may arrive later."
        !reminders.fullScreenAllowed()->"Ringing is available. Allow full-screen alarms to show them over the lock screen."
        else->"Alarms can open over the lock screen. While you’re using your phone, Android shows an expanded alert instead. Volume and notification settings apply."
    }
    override fun canTestAlarm() = appNotificationsAllowed() && ringingChannelNeedingSetup() == null
    override fun requestAlarmAccess(){activity?.requestAlarmSetup()}
    override fun clearAlert(key:String){reminders.clear(key)}
    override fun clearDeviceExtras() {
        alarmTone.reset()
        reminders.activeKeys().forEach(reminders::clear)
        options.edit().remove("activityEnabled").remove("activityLastSuccess").apply()
        app.getSystemService(NotificationManager::class.java).cancelAll()
        backfilled.clear()
        historyKey=null
        lastSuccessAt=null
        setReadings("Connect Health Connect to read device activity.")
    }
    override fun healthReadings()=readings
    override fun connectHealth() {
        if(Build.VERSION.SDK_INT<34) {setReadings("Device readings require Android 14 or later. You can still log activities manually.");return}
        options.edit().putBoolean("activityEnabled",true).apply()
        val perms=arrayOf("android.permission.health.READ_STEPS","android.permission.health.READ_ACTIVE_CALORIES_BURNED")
        val missing=perms.filter{app.checkSelfPermission(it)!=PackageManager.PERMISSION_GRANTED}
        if(missing.isNotEmpty()) activity?.askHealth(missing.toTypedArray()) else refreshActivityReadings()
    }
    private fun setReadings(message:String,steps:Long?=null,energy:Double?=null,automatic:Boolean=false) {
        val at=System.currentTimeMillis()
        if(steps!=null || energy!=null) {
            lastSuccessAt=at
            options.edit().putLong("activityLastSuccess",at).apply()
        }
        readings=JSONObject().put("message",message).put("steps",steps).put("energy",energy)
            .put("at",at).put("lastSuccessAt",lastSuccessAt).put("automatic",automatic).toString()
        app.session.refreshStatus()
    }
    override val supportsWatchActivity: Boolean get() = Build.VERSION.SDK_INT >= 34

    override fun discoverWatchSources(done: (List<com.personalhealth.core.model.WatchSource>, String) -> Unit) {
        if (Build.VERSION.SDK_INT < 34) { done(emptyList(), "Watch activity requires Android 14 or later."); return }
        val steps = hasHealthAccess("READ_STEPS")
        val energy = hasHealthAccess("READ_ACTIVE_CALORIES_BURNED")
        if (!steps && !energy) { done(emptyList(), "Allow access to steps or active energy to find syncing apps."); return }
        com.personalhealth.core.health.discoverActivitySources(app, steps, energy, done)
    }

    private fun hasHealthAccess(permission: String) =
        app.checkSelfPermission("android.permission.health.$permission") == PackageManager.PERMISSION_GRANTED

    override fun openWatchSettings() {
        val host = activity ?: return
        val settings = Intent("android.health.connect.action.HEALTH_HOME_SETTINGS")
        try { host.startActivity(settings) }
        catch (_: android.content.ActivityNotFoundException) { host.startActivity(Intent(android.provider.Settings.ACTION_SETTINGS)) }
    }

    override fun refreshLinkedWatches() {
        if (Build.VERSION.SDK_INT < 34) return
        val session = app.currentSession ?: return
        val day = java.time.LocalDate.now()
        val steps = hasHealthAccess("READ_STEPS")
        val energy = hasHealthAccess("READ_ACTIVE_CALORIES_BURNED")
        if (!steps && !energy) return
        val links = session.activeWatchLinks()
        for (link in links) {
            if (day.toString() < link.firstDay || !linkedReads.add(link.id)) continue
            val historyToken = "$day:$steps:$energy"
            fun current() {
                HealthReader.read(app, steps, energy, link.source) { count, kcal ->
                    linkedReads.remove(link.id)
                    if (java.time.LocalDate.now() == day) session.receiveWatchDays(link.id, mapOf(
                        day.toString() to com.personalhealth.core.model.ActivityDay(count, kcal)))
                }
            }
            if (backfilled[link.id] == historyToken) current()
            else HealthReader.history(app, steps, energy, link.source, java.time.LocalDate.parse(link.firstDay)) { counts, kcals, success ->
                val days = (counts.keys + kcals.keys).associateWith { com.personalhealth.core.model.ActivityDay(counts[it], kcals[it]) }
                if (session.receiveWatchDays(link.id, days) && success) backfilled[link.id] = historyToken
                current()
            }
        }
    }

    override fun refreshActivityReadings() {
        refreshLinkedWatches()
        if(Build.VERSION.SDK_INT<34 || reading || !options.getBoolean("activityEnabled",false)) return
        val steps=app.checkSelfPermission("android.permission.health.READ_STEPS")==PackageManager.PERMISSION_GRANTED
        val energy=app.checkSelfPermission("android.permission.health.READ_ACTIVE_CALORIES_BURNED")==PackageManager.PERMISSION_GRANTED
        if(!steps && !energy) {setReadings("No readings available. Connect Health Connect or log manually.");return}
        val key = "${java.time.LocalDate.now()}:$steps:$energy"
        if (!readingHistory && historyKey != key) {
            readingHistory = true
            HealthReader.history(app, steps, energy) { count, kcal, success ->
                readingHistory = false
                if (options.getBoolean("activityEnabled",false)) {
                    if (success) historyKey = key
                    val days = JSONObject()
                    for (date in count.keys + kcal.keys) days.put(date, JSONObject().put("steps",count[date]).put("energy",kcal[date]))
                    app.session.receiveActivityHistory(days.toString())
                }
            }
        }
        reading=true
        HealthReader.read(app,steps,energy) { count,kcal->
            reading=false;if(!options.getBoolean("activityEnabled",false)) return@read
            setReadings(if(count==null && kcal==null) "No readings available for today." else "Health Connect · today",count,kcal,automatic=true)
        }
    }
}
