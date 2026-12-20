package com.personalhealth.feature.reminders

import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import com.personalhealth.core.model.*
import com.personalhealth.core.domain.*
import com.personalhealth.core.ui.*

@Composable fun LiveUpdatesAccessSheet(dismiss: () -> Unit, openSettings: () -> Unit, androidPlatform: Boolean = false) {
    PickerPanel("Keep your next reminder in view?", dismiss, footer = {
        FormActionRow("Open settings", true, dismiss, "Not now", openSettings)
    }) {
        Caption(appText(if (androidPlatform)
            "Daytether shows a reminder countdown as a notification. On supported Android versions, Live updates can also keep it visible in the status bar."
        else "Live Activities show your next reminder on the Lock Screen and, on supported iPhones, in Dynamic Island."))
        Caption(appText(if (androidPlatform)
            "Allow notifications first. Live updates are a separate setting. Your scheduled reminder still arrives even if the countdown is off."
        else "Turn on Live Activities for Daytether in Settings. This is separate from notifications; your scheduled reminder still arrives if it’s off."))
    }
}

@Composable fun ReminderSettings(p:Prefs, enabled:Boolean,request:()->Unit,alarmStatus:String,alarmDiagnostics:String,alarmAccess:()->Unit,openDoNotDisturbSettings:()->Unit,canOpenDoNotDisturbSettings:Boolean,addWake:()->Unit,cancel:()->Unit,tests:List<AlertTest>,test:(Boolean)->String,cancelTest:(String)->Unit,
    liveUpdatesSupported:Boolean,liveUpdatesAllowed:Boolean,openLiveUpdatesSettings:()->Unit,androidPlatform:Boolean=false,save:(Prefs)->Unit) {
    PageTitle("Reminders")
    var alarmOpen by rememberSaveable { mutableStateOf(false) }
    var explainLiveUpdates by rememberSaveable { mutableStateOf(false) }
    Panel {
        SettingLine("Notifications",if(enabled) "Enabled" else "Off",request)
        SettingLine("Ringing reminders","Alarm access",{alarmOpen=!alarmOpen},alarmOpen)
        if(alarmOpen) {
            SectionTitle("Device checks")
            for(check in (alarmDiagnostics.ifBlank { alarmStatus }).lineSequence()) Caption(check)
            Actions {
                Action("Alarm access",alarmAccess)
                if(canOpenDoNotDisturbSettings) Action("Do Not Disturb settings",openDoNotDisturbSettings)
                Action("Create wake routine",addWake)
            }
        }
    }
    var feedback by rememberSaveable { mutableStateOf("") }
    var testClock by remember { mutableLongStateOf(nowMs()) }
    LaunchedEffect(tests) {
        testClock = nowMs()
        for (at in tests.map { it.at }.distinct().sorted().filter { it > testClock }) {
            kotlinx.coroutines.delay((at - nowMs()).coerceAtLeast(1))
            testClock = nowMs()
        }
    }
    Panel {
        SectionTitle("Try a reminder")
        val pending = tests.filter { it.at > testClock }
        Caption(if (pending.isEmpty()) "Send a one-time test to this device in about 10 seconds."
            else "Test queued. Lock the screen now to see it there.")
        Actions {
            for (ring in listOf(false, true)) {
                val queued = pending.firstOrNull { it.ring == ring }
                val name = if (ring) "alarm" else "notification"
                Action(if (queued == null) "Test $name" else "Cancel test $name", {
                    feedback = if (queued == null) test(ring) else { cancelTest(queued.key); "" }
                })
            }
        }
        if (feedback.isNotEmpty()) Caption(feedback)
    }
    var live by rememberSaveable(p) { mutableStateOf(p.liveCountdown) }
    var quiet by rememberSaveable(p) { mutableStateOf(p.quiet) }
    var start by rememberSaveable(p) { mutableStateOf(clockText(p.quietStart)) }
    var end by rememberSaveable(p) { mutableStateOf(clockText(p.quietEnd)) }
    var privateText by rememberSaveable(p) { mutableStateOf(p.privateAlerts) }
    var quietOpen by rememberSaveable { mutableStateOf(false) }
    Panel {
        SettingLine("Quiet hours",if(quiet) "$start–$end" else "Off",{quietOpen=!quietOpen},quietOpen)
        if(quietOpen) {
            Toggle("Mute flexible routines",quiet,{quiet=it})
            if(quiet) {
                ClockField("From",start,{start=it})
                ClockField("Until",end,{end=it})
                Caption("Care, wake-up and student deadline reminders keep their selected times.")
            }
        }
        Toggle("Show a live countdown",live){ enabled ->
            live=enabled
            if(enabled && liveUpdatesSupported && !liveUpdatesAllowed) explainLiveUpdates=true
        }
        if(live && liveUpdatesSupported && !liveUpdatesAllowed) {
            Caption("Live updates are off for Daytether in device settings.")
            Actions { Action("Enable live updates",{explainLiveUpdates=true}) }
        } else if(live) Caption(appText("The countdown starts about 2 minutes before your reminder. Your scheduled alert still arrives at its usual time."))
        Toggle("Hide task names in notifications",privateText,{privateText=it})
        Caption(if(privateText) "Notifications use a general label. Full-screen alarms show the reminder name."
            else "Alarms and notifications will show the task, such as “Drink water.”")
    }
    FormSubmit("Save preferences",parseTime(start)!=null && parseTime(end)!=null,cancel) {
        save(p.copy(quiet=quiet,quietStart=parseTime(start)!!,quietEnd=parseTime(end)!!,privateAlerts=privateText,liveCountdown=live))
    }
    if(explainLiveUpdates) {
        LiveUpdatesAccessSheet(
            dismiss = { explainLiveUpdates = false },
            openSettings = { explainLiveUpdates = false; openLiveUpdatesSettings() },
            androidPlatform = androidPlatform,
        )
    }
}
