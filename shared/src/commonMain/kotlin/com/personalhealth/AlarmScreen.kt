package com.personalhealth

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.personalhealth.core.designsystem.*
import com.personalhealth.core.domain.*
import com.personalhealth.core.model.*
import com.personalhealth.core.ui.*

/** Shared by the Android lock-screen activity and the foreground app on both platforms. */
@Composable
fun RoutineAlarmScreen(session: AppSession, key: String, lockedScreen: Boolean, onAction: (String) -> Unit) {
    val language = session.plan.prefs.language
    CompositionLocalProvider(
        LocalAppLanguage provides language,
        androidx.compose.ui.platform.LocalLayoutDirection provides if (language == AppLanguage.ARABIC)
            androidx.compose.ui.unit.LayoutDirection.Rtl else androidx.compose.ui.unit.LayoutDirection.Ltr
    ) {
        AlarmContent(session, key, lockedScreen, onAction)
    }
}

@Composable
private fun AlarmContent(session: AppSession, key: String, lockedScreen: Boolean, onAction: (String) -> Unit) {
    val test = session.testFor(key)?.takeIf { it.ring }
    val work = session.workAlarm(key)
    val due = session.alarmOccurrence(key)
    val offsetAt = com.personalhealth.core.notifications.offsetOccurrence(key)?.let { key.substringAfterLast(':').toLongOrNull() }
    val examLead = due?.takeIf { it.key != key && it.examAlarmAt != null }
    LaunchedEffect(key, examLead?.millis) {
        if (examLead != null) {
            kotlinx.coroutines.delay((examLead.millis - nowMs()).coerceAtLeast(0))
            onAction("stop")
        }
    }
    if (test == null && work == null && due == null) return
    val hidden = lockedScreen && session.plan.prefs.privateAlerts
    val routine = due?.routine
    var manage by rememberSaveable(key) { mutableStateOf(false) }
    PersonalHealthTheme(session.effectiveDark(isSystemInDarkTheme())) {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            val now=nowMs()
            val day=today(now)
            val track=if(hidden) RoutineTrack.NEUTRAL else remember(session.plan,day) {session.plan.dailyTrack(day)}.at(now)
            TrackBackdrop(track, Modifier.safeDrawingPadding()) {
                BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    val short = maxHeight < 500.dp
                    Column(Modifier.widthIn(max = 480.dp).fillMaxWidth().verticalScroll(rememberScrollState())
                        .padding(horizontal = 24.dp, vertical = if (short) 12.dp else 28.dp),
                        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Kicker(when { test != null -> "Alarm preview"; work != null && !hidden -> "Work break"; examLead != null && !hidden -> "Upcoming exam"; else -> "Routine alarm" })
                        if (!short) FormArt(when { hidden -> Form.Orbit; test != null -> Form.Wake; work != null -> Form.Orbit; else -> routine!!.kind.art() }, Modifier.size(108.dp))
                        DisplayClock(clockText(minuteAt(test?.at ?: work?.whenMs ?: offsetAt ?: examLead?.examAlarmAt ?: due!!.millis)), MaterialTheme.typography.displayLarge)
                        Text(test?.let { appText(it.title) } ?: if (work != null) appText(session.plan.workBreak.prompt.label) else due!!.title, style = MaterialTheme.typography.headlineMedium,
                            textAlign = TextAlign.Center)
                        if (test != null) {
                            Caption("This is a test of your ringing reminder.")
                            Primary("Stop test alarm") { onAction("stop") }
                            return@Column
                        }
                        if (work != null) {
                            val finalBreak = work.category == "workEnd"
                            if (!hidden) Caption(if (finalBreak) "Your work session has ended." else session.plan.workBreak.prompt.instruction)
                            if (finalBreak) Primary("Stop alarm") { onAction("stop") }
                            else {
                                Primary("Took a break") { onAction("breakTaken") }
                                Action("Stop alarm", { onAction("stop") })
                            }
                            return@Column
                        }
                        if (routine == null) return@Column
                        if (offsetAt != null) {
                            if (!hidden) Caption("Scheduled for ${dateLabel(today(due.millis))} · ${clockText(minuteAt(due.millis))}")
                            Primary("Stop alarm") { onAction("stop") }
                            Actions {
                                Action("View reminder", { onAction("review") })
                                if (!routine.kind.clinical && !routine.kind.studentEvent)
                                    Action("Skip this reminder", { onAction("skip") })
                            }
                            return@Column
                        }
                        if (examLead != null) {
                            if (!hidden) Caption("Exam starts at ${clockText(minuteAt(examLead.millis))}")
                            Primary("Stop alarm") { onAction("stop") }
                            Action("View exam", { onAction("edit") })
                            return@Column
                        }
                        if (!hidden) {
                            Caption(session.plan.name(routine.person))
                            due.dietInstructions.takeIf { it.isNotBlank() }?.let { Caption(it) }
                        }
                        Spacer(Modifier.height(6.dp))
                        val review = routine.kind.clinical || routine.kind.studentEvent || routine.kind == Kind.SLEEP
                        val label = when { review -> "Review reminder"; !hidden && routine.kind == Kind.WATER -> "Drank water"; else -> "Done" }
                        Primary(label) { onAction(if (review) "review" else "done") }
                        Actions {
                            if (!routine.kind.clinical && !routine.kind.studentEvent) {
                                Action("Snooze 20 min", { onAction("later") })
                                Action("Skip this reminder", { onAction("skip") })
                            }
                            Action("Silence alarm", { onAction("stop") })
                        }
                        val contact = session.plan.people.firstOrNull {
                            it.id == routine.person && it.role != Role.SELF && it.whatsappNumber?.isNotBlank() == true
                        }
                        val contactMessage = localizedCopy("%s is due now", session.plan.prefs.language).replaceFirst("%s", due.title)
                        if (!hidden && contact != null) ReminderContactActions(contact) { action ->
                            when (action) {
                                ContactAction.WHATSAPP -> session.device.shareToWhatsApp(contact.whatsappNumber, contactMessage)
                                ContactAction.CALL -> session.device.openPhoneCall(contact.whatsappNumber.orEmpty())
                                ContactAction.MESSAGE -> session.device.sendTextMessage(contact.whatsappNumber.orEmpty(), contactMessage)
                            }
                        }
                        TextButton(onClick = { manage = !manage }) { Text(appText(if (manage) "Close options" else "Manage routines")) }
                        if (manage) Actions {
                            Action("Add routine", { onAction("add") })
                            Action("Edit routine", { onAction("edit") })
                            Action("Remove routine", { onAction("remove") })
                        }
                    }
                }
            }
        }
    }
}
