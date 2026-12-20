package com.personalhealth

import android.Manifest
import android.app.Application
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.ContactsContract
import android.provider.Settings
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.SystemBarStyle
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.LaunchedEffect
import androidx.activity.result.contract.ActivityResultContracts
import java.io.ByteArrayOutputStream

import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.lifecycle.flowWithLifecycle
import androidx.window.layout.FoldingFeature
import androidx.window.layout.WindowInfoTracker
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

class HealthApplication : Application() {
    val bridge by lazy { AndroidDevice(this) }
    var currentSession:AppSession?=null
        private set
    var continueAlarmAfterLiveUpdatesPrompt=false
    var continueAlarmAfterLiveUpdatesSettings=false
    val session by lazy { AppSession(bridge).also{currentSession=it} }
}

class MainActivity : ComponentActivity() {
    internal lateinit var storeUpdates: PlayUpdates
        private set
    private val app get() = application as HealthApplication
    private var continueAlarmSetup=false
    private var waitingForExact=false
    private var waitingForAlarmChannel=false
    private var requestingNotifications=false
    private var photoPersonId: String? = null
    private var phoneNumberCallback: ((String) -> Unit)? = null
    private var backupWriteContents: String? = null
    private var backupReadCompletion: ((String) -> Unit)? = null
    private val backupExportPicker = registerForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        val contents = backupWriteContents
        backupWriteContents = null
        if (uri != null && contents != null) {
            val saved = runCatching {
                contentResolver.openOutputStream(uri, "w")?.use { it.write(contents.toByteArray(Charsets.UTF_8)) }
                    ?: error("Could not open the selected file.")
            }.isSuccess
            app.session.reminderNotice(if (saved) "Backup saved. Keep it somewhere private." else "Could not save the backup. Choose another location.")
        }
    }
    private val backupImportPicker = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        val completion = backupReadCompletion
        backupReadCompletion = null
        if (uri != null && completion != null) {
            val contents = runCatching { readBackupFile(uri) }.getOrElse {
                app.session.reminderNotice("Could not read that backup file. Choose a Daytether JSON backup.")
                null
            }
            if (contents != null) completion(contents)
        }
    }
    private val alarmTonePicker = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val data = result.data
        if (result.resultCode == RESULT_OK && data != null) {
            @Suppress("DEPRECATION")
            val uri = data.getParcelableExtra<android.net.Uri>(android.media.RingtoneManager.EXTRA_RINGTONE_PICKED_URI)
            if (uri != null && !app.bridge.alarmTone.select(uri, data.flags)) {
                app.session.reminderNotice("This tone is unavailable. Choose another alarm tone.")
            }
        }
    }

    fun chooseAlarmTone() {
        try {
            alarmTonePicker.launch(app.bridge.alarmTone.pickerIntent())
        } catch (_: android.content.ActivityNotFoundException) {
            app.session.reminderNotice("This device has no alarm tone picker. You can change the default alarm sound in device settings.")
        }
    }

    private val photoPicker = registerForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        val id = photoPersonId
        photoPersonId = null
        if (id != null && uri != null) {
            val application = app
            Thread {
                val photo = runCatching { profileThumbnail(application.contentResolver, uri) }.getOrNull()
                android.os.Handler(application.mainLooper).post {
                    if (photo != null) application.session.setPersonPhoto(id, photo)
                    else application.session.reminderNotice("Couldn’t open this photo. Try another image.")
                }
            }.start()
        }
    }
    private val phonePicker = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val callback = phoneNumberCallback
        phoneNumberCallback = null
        if (result.resultCode == RESULT_OK) {
            val uri = result.data?.data ?: return@registerForActivityResult
            val number = runCatching {
                contentResolver.query(uri, arrayOf(ContactsContract.CommonDataKinds.Phone.NUMBER), null, null, null)?.use { cursor ->
                    if (cursor.moveToFirst()) cursor.getString(0) else null
                }
            }.getOrNull()
            if (number.isNullOrBlank()) app.session.reminderNotice("That contact doesn’t have a phone number.")
            else callback?.invoke(number)
        }
    }
    fun choosePhoneContact(onSelected: (String) -> Unit) {
        phoneNumberCallback = onSelected
        try {
            phonePicker.launch(Intent(Intent.ACTION_PICK, ContactsContract.CommonDataKinds.Phone.CONTENT_URI))
        } catch (_: android.content.ActivityNotFoundException) {
            phoneNumberCallback = null
            app.session.reminderNotice("A contacts picker is unavailable on this device.")
        }
    }
    fun exportBackup(filename: String, contents: String) {
        backupWriteContents = contents
        runCatching { backupExportPicker.launch(filename) }.onFailure {
            backupWriteContents = null
            app.session.reminderNotice("Could not open the file saver. Try again.")
        }
    }
    fun importBackup(onSelected: (String) -> Unit) {
        backupReadCompletion = onSelected
        runCatching { backupImportPicker.launch(arrayOf("application/json", "text/plain", "application/octet-stream")) }
            .onFailure {
                backupReadCompletion = null
                app.session.reminderNotice("Could not open the file picker. Try again.")
            }
    }
    private fun readBackupFile(uri: Uri): String {
        val output = ByteArrayOutputStream()
        contentResolver.openInputStream(uri)?.use { input ->
            val buffer = ByteArray(8 * 1024)
            var total = 0
            while (true) {
                val read = input.read(buffer)
                if (read < 0) break
                total += read
                require(total <= 64 * 1024 * 1024) { "Backup file is too large." }
                output.write(buffer, 0, read)
            }
        } ?: error("Could not open the selected file.")
        return output.toByteArray().toString(Charsets.UTF_8)
    }
    fun choosePersonPhoto(id: String) {
        photoPersonId = id
        try { photoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }
        catch (_: android.content.ActivityNotFoundException) {
            photoPersonId = null
            app.session.reminderNotice("A photo picker is unavailable on this device.")
        }
    }
    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString("photoPersonId", photoPersonId)
    }
    private val request = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        val notificationRequest=requestingNotifications
        requestingNotifications=false
        app.session.refreshStatus()
        app.session.refreshSchedule(true)
        app.bridge.refreshActivityReadings()
        val continueAlarm=continueAlarmSetup
        continueAlarmSetup=false
        if(app.bridge.appNotificationsAllowed()) {
            if(notificationRequest && app.session.wantsLiveUpdates() && Build.VERSION.SDK_INT>=36 && !app.bridge.liveUpdatesAllowed()) {
                if(!offerLiveUpdatesAccess(continueAlarm) && continueAlarm) requestAlarmSetup()
            } else if(continueAlarm) requestAlarmSetup()
        }
    }
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        storeUpdates = PlayUpdates(this)
        photoPersonId = savedInstanceState?.getString("photoPersonId")
        enableEdgeToEdge()
        app.bridge.activity=this
        setContent {
            val folds = remember(this) {
                WindowInfoTracker.getOrCreate(this).windowLayoutInfo(this).map { layout ->
                    layout.displayFeatures.filterIsInstance<FoldingFeature>()
                        .firstOrNull { it.isSeparating || it.occlusionType == FoldingFeature.OcclusionType.FULL }
                        ?.let { feature ->
                            val bounds = feature.bounds
                            if (feature.orientation == FoldingFeature.Orientation.VERTICAL)
                                WindowFold(true, bounds.left, bounds.right)
                            else WindowFold(false, bounds.top, bounds.bottom)
                        }
                }.distinctUntilChanged().flowWithLifecycle(lifecycle)
            }
            val fold by folds.collectAsState(initial = null)
            val dark=app.session.effectiveDark(isSystemInDarkTheme())
            LaunchedEffect(dark) {
                val bar=if(dark) SystemBarStyle.dark(android.graphics.Color.TRANSPARENT) else SystemBarStyle.light(android.graphics.Color.TRANSPARENT,android.graphics.Color.TRANSPARENT)
                enableEdgeToEdge(statusBarStyle=bar,navigationBarStyle=bar)
                if(Build.VERSION.SDK_INT>=29) {
                    window.isStatusBarContrastEnforced=false
                    window.isNavigationBarContrastEnforced=false
                }
            }
            App(app.session,fold, androidRoutineOptions = true)
        }
        onBackPressedDispatcher.addCallback(this,object:OnBackPressedCallback(true){
            override fun handleOnBackPressed() {
                if(!app.session.back()) { isEnabled=false;onBackPressedDispatcher.onBackPressed();isEnabled=true }
            }
        })
        if(savedInstanceState==null || intent?.action in setOf(Intent.ACTION_VIEW, Intent.ACTION_SEND)) handleOpen(intent)
    }
    override fun onNewIntent(intent:Intent) { super.onNewIntent(intent);setIntent(intent);handleOpen(intent) }
    private fun handleOpen(intent:Intent?) {
        if (intent?.action == Intent.ACTION_SEND && intent.type == "text/plain") {
            val message = intent.getCharSequenceExtra(Intent.EXTRA_TEXT)
            app.session.previewSharedText(if (message != null && message.length <= 24000) message.toString() else "")
            setIntent(Intent(this, MainActivity::class.java))
            return
        }
        if (intent?.action == Intent.ACTION_VIEW) {
            val url = intent.data ?: return
            if (url.scheme == "personalhealth" && url.host == "update") app.session.openFamilyLink(url.toString())
            setIntent(Intent(this, MainActivity::class.java))
            return
        }
        intent?.getStringExtra("manageKey")?.let { key -> app.session.handleAlarm(key,intent.getStringExtra("manageAction").orEmpty());intent.removeExtra("manageKey") }
        intent?.getStringExtra("alarmKey")?.let { app.session.presentAlarm(it);intent.removeExtra("alarmKey") }
        intent?.getStringExtra("reviewKey")?.let { app.session.notificationAction(it,"review");intent.removeExtra("reviewKey") }
    }
    override fun onStart() {
        super.onStart()
        app.session.setAppVisible(true)
    }
    override fun onStop() {
        if (!isChangingConfigurations) app.session.setAppVisible(false)
        super.onStop()
    }
    override fun onResume() {
        super.onResume();app.bridge.activity=this;app.session.refreshStatus();app.session.refreshSchedule(true)
        app.session.setAppActive(true)
        if(app.continueAlarmAfterLiveUpdatesSettings) {
            app.continueAlarmAfterLiveUpdatesSettings=false
            requestAlarmSetup()
        } else if(waitingForAlarmChannel) {
            waitingForAlarmChannel=false
            if(app.bridge.ringingChannelNeedingSetup()==null) requestAlarmSetup()
        } else if(waitingForExact && app.bridge.reminders.exactAllowed()) {
            waitingForExact=false
            requestAlarmSetup()
        }
    }
    override fun onPause(){ storeUpdates.setVisible(false); if(app.bridge.activity===this) app.session.setAppActive(false);super.onPause() }
    override fun onDestroy(){ if(app.bridge.activity===this) app.bridge.activity=null;super.onDestroy() }
    fun requestAlarmSetup(){
        app.continueAlarmAfterLiveUpdatesPrompt=false
        if(!app.bridge.appNotificationsAllowed()) {continueAlarmSetup=true;askAlerts();return}
        app.bridge.ringingChannelNeedingSetup()?.let { channel ->
            waitingForAlarmChannel=true
            startActivity(Intent(Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE,packageName)
                .putExtra(Settings.EXTRA_CHANNEL_ID,channel))
            return
        }
        val action=when {
            Build.VERSION.SDK_INT>=31 && !app.bridge.reminders.exactAllowed()->Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM
            Build.VERSION.SDK_INT>=34 && !app.bridge.reminders.fullScreenAllowed()->Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT
            else->return
        }
        waitingForExact = action == Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM
        try {startActivity(Intent(action,android.net.Uri.parse("package:"+packageName)))} catch(_:android.content.ActivityNotFoundException){waitingForExact=false;app.session.reminderNotice("Check alarm access in your device settings.")}
    }
    fun askAlerts() {
        if(Build.VERSION.SDK_INT>=33 && !app.bridge.notificationsAllowed() &&
            (!getPreferences(0).getBoolean("askedAlerts",false) || shouldShowRequestPermissionRationale(Manifest.permission.POST_NOTIFICATIONS))) {
            getPreferences(0).edit().putBoolean("askedAlerts",true).apply()
            requestingNotifications=true
            request.launch(arrayOf(Manifest.permission.POST_NOTIFICATIONS))
        } else startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE,packageName).let {
            if(Build.VERSION.SDK_INT>=26) it else Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,android.net.Uri.parse("package:"+packageName))
        })
    }
    private fun offerLiveUpdatesAccess(continueAlarm: Boolean = false): Boolean {
        if(Build.VERSION.SDK_INT<36 || app.bridge.liveUpdatesAllowed() ||
            getPreferences(0).getBoolean("askedLiveUpdates",false)) return false
        getPreferences(0).edit().putBoolean("askedLiveUpdates",true).apply()
        app.continueAlarmAfterLiveUpdatesPrompt=continueAlarm
        app.session.offerLiveUpdatesPrompt(continueAlarm)
        return true
    }
    fun requestLiveUpdateAccess() {
        if(Build.VERSION.SDK_INT<36) return
        app.continueAlarmAfterLiveUpdatesSettings=app.continueAlarmAfterLiveUpdatesPrompt
        app.continueAlarmAfterLiveUpdatesPrompt=false
        val intent=Intent(Settings.ACTION_APP_NOTIFICATION_PROMOTION_SETTINGS)
            .putExtra(Settings.EXTRA_APP_PACKAGE,packageName)
        try { startActivity(intent) }
        catch (_:android.content.ActivityNotFoundException) {
            try { startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE,packageName)) }
            catch (_:android.content.ActivityNotFoundException) { startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,android.net.Uri.parse("package:$packageName"))) }
        }
    }
    fun askHealth(permissions:Array<String>) = request.launch(permissions)
}
