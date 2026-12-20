package com.personalhealth

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import com.personalhealth.core.data.PlanBackupCodec
import com.personalhealth.core.designsystem.PersonalHealthTheme
import com.personalhealth.core.designsystem.PrimaryActionButtonColors
import com.personalhealth.core.domain.*
import com.personalhealth.core.model.*
import com.personalhealth.core.sharing.*
import com.personalhealth.core.ui.*
import com.personalhealth.feature.onboarding.*
import com.personalhealth.feature.today.*
import com.personalhealth.feature.planner.*
import com.personalhealth.feature.week.*
import com.personalhealth.feature.history.*
import com.personalhealth.feature.reminders.*
import com.personalhealth.feature.family.*
import com.personalhealth.feature.childcare.*
import com.personalhealth.feature.tracking.*
import com.personalhealth.feature.profile.*
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable fun App(session:AppSession, fold: WindowFold? = null, darkTheme: Boolean = isSystemInDarkTheme(),
    androidRoutineOptions: Boolean = false) {
    val modalBlurRequests = remember { mutableIntStateOf(0) }
    val requestModalBlur: (Boolean) -> Unit = remember {
        { visible -> modalBlurRequests.intValue = (modalBlurRequests.intValue + if (visible) 1 else -1).coerceAtLeast(0) }
    }
    CompositionLocalProvider(LocalAndroidRoutineOptions provides androidRoutineOptions,
        LocalModalBackdropBlurRequest provides requestModalBlur) {
        AppContent(session, fold, darkTheme, modalBlurRequests.intValue > 0)
    }
}

@Composable private fun AppContent(session:AppSession, fold:WindowFold?, darkTheme:Boolean, modalBackdropBlur:Boolean) {
    val language = session.plan.prefs.language
    val androidRoutineOptions = LocalAndroidRoutineOptions.current
    CompositionLocalProvider(
        LocalAppLanguage provides language,
        LocalLayoutDirection provides if (language == AppLanguage.ARABIC) LayoutDirection.Rtl else LayoutDirection.Ltr,
    ) {
      PersonalHealthTheme(session.effectiveDark(darkTheme)) {
        val p=session.plan
        var wizardBack by remember { mutableStateOf<(() -> Unit)?>(null) }
        var page by rememberSaveable { mutableStateOf(Page.TODAY) }
        var origin by rememberSaveable { mutableStateOf(Page.TODAY) }
        var personId by rememberSaveable { mutableStateOf("") }
        val person=p.people.firstOrNull{it.id==personId}?:p.people.firstOrNull()
        var editorId by rememberSaveable { mutableStateOf("") }
        var sharedIdeaId by rememberSaveable { mutableStateOf<String?>(null) }
        var starterTitle by rememberSaveable { mutableStateOf<String?>(null) }
        var initial by rememberSaveable { mutableStateOf(Kind.CUSTOM) }
        var importedDraft by remember { mutableStateOf<Routine?>(null) }
        var editPerson by rememberSaveable { mutableStateOf("") }
        var logKey by rememberSaveable { mutableStateOf("") }
        fun shareTask(due: Due, destination: ShareDestination) {
            val recipient = p.people.firstOrNull { it.id == due.routine.person && it.role != Role.SELF }
            session.shareFamily(p.shareOccurrence(due), recipient, destination)
        }
        fun contactPerson(due: Due, contact: Person, action: ContactAction) {
            val number = contact.whatsappNumber?.takeIf { it.isNotBlank() } ?: return
            val message = localizedCopy("%s is due now", session.plan.prefs.language).replaceFirst("%s", due.title)
            when (action) {
                ContactAction.WHATSAPP -> session.device.shareToWhatsApp(number, message)
                ContactAction.CALL -> session.device.openPhoneCall(number)
                ContactAction.MESSAGE -> session.device.sendTextMessage(number, message)
            }
        }
        var offeredAlertSettings by rememberSaveable { mutableStateOf(false) }
        var export by remember { mutableStateOf<String?>(null) }
        var backupExport by remember { mutableStateOf<String?>(null) }
        var backupImport by remember { mutableStateOf<Plan?>(null) }
        var weekDay by rememberSaveable { mutableStateOf(today()) }
        var now by remember { mutableLongStateOf(nowMs()) }
        fun openEditor(r:Routine?,kind:Kind=Kind.CUSTOM,who:String=p.people.first().id) {
            sharedIdeaId=null;starterTitle=null;importedDraft=null;origin=page;editorId=r?.id.orEmpty();initial=r?.kind?:kind;editPerson=who;page=Page.EDITOR
        }
        fun editSharedReminder(update: FamilyUpdate) {
            val existing = p.importedReminder(update)
            if (existing != null) openEditor(existing)
            else if (update.routineIdeaKind != null) {
                val self = p.people.firstOrNull { it.role == Role.SELF } ?: return
                openEditor(null, requireNotNull(update.routineIdeaKind), self.id)
                starterTitle = update.task
                sharedIdeaId = update.id
            } else {
                val draft = p.reminderFrom(update) ?: return
                openEditor(null, draft.kind, draft.person)
                importedDraft = draft
            }
        }
        fun openLog(d:Due) {origin=page;logKey=d.key;page=Page.LOG}
        fun closePreferences() { page=Page.ME }
        fun close() { page=if(origin in tabs || origin==Page.WEEK || origin==Page.UPDATES) origin else Page.TODAY }
        val back:(()->Unit)?=if(session.alarmKey!=null) session::dismissAlarm else if(p.people.isEmpty()) wizardBack else when(page) {
            Page.EDITOR -> wizardBack ?: { close() }
            Page.LOG -> { { close() } }
            Page.UPDATES-> { {page=Page.FAMILY} }
            Page.HISTORY-> { {page=origin.takeIf{it in tabs}?:Page.ME} }
            Page.REMINDERS-> { {page=Page.ME} }; Page.WEEK-> { {page=Page.PLAN} };else->null }
        SideEffect { session.goBack = if (session.earlyMark != null) session::cancelEarlyMark else back }
        DisposableEffect(session) { onDispose { session.goBack=null } }
        LaunchedEffect(session.foreground) {
            now = nowMs()
            while (session.foreground) {
                delay(60_000L - now % 60_000L)
                now = nowMs()
            }
        }
        LaunchedEffect(session.showWorkBreak) { if(session.showWorkBreak) page=Page.TODAY }
        LaunchedEffect(p.workBreak.anchor) { now=nowMs() }
        LaunchedEffect(now/60000) {session.refreshSchedule()}
        LaunchedEffect(session.toReview) { session.toReview?.let { openLog(it);session.toReview=null } }
        val ready=p.people.isNotEmpty() && !session.locked
        val allowUpdate = ready && page == Page.TODAY && session.foreground && session.alarmKey == null &&
            session.alarmRoute == null && session.toReview == null && session.earlyMark == null &&
            !session.showWorkBreak && !session.reminderHint && session.error == null
        DisposableEffect(session, allowUpdate) {
            if (allowUpdate) session.device.setStoreUpdateScreen(true)
            onDispose { if (allowUpdate) session.device.setStoreUpdateScreen(false) }
        }
        LaunchedEffect(page, session.foreground, person?.id) {
            if (page == Page.FAMILY && session.foreground) (session.device as? WatchActivityDevice)?.let { watch ->
                while (true) { watch.refreshLinkedWatches(); delay(300_000L) }
            }
        }
        val activityVisible = ready && session.foreground && session.alarmKey == null && (page == Page.TODAY || page == Page.ME)
        LaunchedEffect(session, activityVisible, page) {
            if (activityVisible) while (true) {
                session.device.refreshActivityReadings()
                delay(5 * 60_000L)
            }
        }
        val scope = rememberCoroutineScope()
        val tabScroll = tabs.associateWith { key(it) { rememberScrollState() } }
        val scroll = tabScroll[page]?.takeIf { ready } ?: key(page,ready) { rememberScrollState() }
        val section = when(page) {
            Page.UPDATES -> Page.FAMILY
            Page.WEEK -> Page.PLAN
            Page.REMINDERS -> Page.ME
            Page.LOG,Page.EDITOR,Page.HISTORY -> when(origin){Page.WEEK->Page.PLAN;Page.UPDATES->Page.FAMILY;else->origin}
            else -> page
        }
        var removeId by rememberSaveable { mutableStateOf("") }
        LaunchedEffect(session.alarmRoute) {
            session.alarmRoute?.let { (key,action) ->
                session.findOpenOccurrence(key)?.let { due ->
                    when (action) {
                        "add" -> openEditor(null, who=due.routine.person)
                        "edit" -> openEditor(due.routine, who=due.routine.person)
                        "remove" -> removeId=due.routine.id
                        "review" -> openLog(due)
                    }
                }
                session.alarmRoute=null
            }
        }
        session.earlyMark?.let { mark ->
            ModalBackdropBlur()
            val skipping = mark.outcome == Outcome.SKIPPED
            val due = mark.due
            val name = p.name(due.routine.person)
            val date = dateLabel(today(due.millis))
            val time = clockText(minuteAt(due.millis))
            AlertDialog(onDismissRequest = session::cancelEarlyMark,
                title = { Text(com.personalhealth.core.ui.appText(if (skipping) "Skip this reminder early?" else "Mark complete early?")) },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(com.personalhealth.core.ui.appTextFormat("%s · %s", due.title, name))
                        Text(com.personalhealth.core.ui.appTextFormat("%s at %s", com.personalhealth.core.ui.appText(date), com.personalhealth.core.ui.appText(time)))
                        Spacer(Modifier.height(8.dp))
                        Text(com.personalhealth.core.ui.appText(if (skipping) "Only this reminder will be skipped." else "The scheduled time hasn’t arrived. Have you already completed this?"))
                    }
                },
                confirmButton = { Button(onClick = {
                    if (session.confirmEarlyMark(mark) && page == Page.LOG && logKey == due.key) close()
                }, colors = PrimaryActionButtonColors()) { Text(com.personalhealth.core.ui.appText(if (skipping) "Skip this reminder" else "Mark complete")) } },
                dismissButton = { TextButton(onClick = session::cancelEarlyMark) { Text(com.personalhealth.core.ui.appText("Cancel")) } })
        }
        session.alarmKey?.let { key ->
            RoutineAlarmScreen(session,key,false) { session.handleAlarm(key,it) }
            return@PersonalHealthTheme
        }
        p.routines.firstOrNull { it.id==removeId && !it.archived }?.let { routine ->
            ModalBackdropBlur()
            AlertDialog(onDismissRequest={removeId=""},title={Text(com.personalhealth.core.ui.appTextFormat("Remove %s?", routine.title))},
                text={Text(com.personalhealth.core.ui.appText("Future reminders for this routine will stop. Its history stays in your plan."))},
                confirmButton={TextButton(onClick={if(session.save(routine.copy(archived=true))) removeId=""}){Text(com.personalhealth.core.ui.appText("Remove routine"))}},
                dismissButton={TextButton(onClick={removeId=""}){Text(com.personalhealth.core.ui.appText("Keep routine"))}})
        }
        val zone=kotlinx.datetime.TimeZone.currentSystemDefault()
        val localDate=localTime(now,zone).date.toString()
        val trackDay=remember(p,localDate,zone){p.dailyTrack(localDate,zone)}
        val track=if(ready) trackDay.at(now) else RoutineTrack.NEUTRAL
        val workBreaks: @Composable () -> Unit = {
            WorkBreakControl(p,now,session.showWorkBreak,{session.showWorkBreak=it},
                start={ draft ->
                    val at=nowMs()
                    if(session.update(session.plan.copy(workBreak=draft.startAt(at)))) {
                        now=at;session.showWorkBreak=false
                        if(draft.ring) session.device.requestAlarmAccess()
                        else if(!session.alerts) session.device.askNotifications()
                    }
                },
                takeBreak={val at=nowMs();session.update(session.plan.copy(workBreak=session.plan.takeWorkBreak(at)));now=at},
                end={if(session.update(session.plan.copy(workBreak=session.plan.endWorkSession(nowMs())))) session.showWorkBreak=false},
                disableHours={if(session.update(session.plan.copy(workBreak=session.plan.workBreak.end()))) session.showWorkBreak=false},
                alertsAllowed=session.alerts, alarmsAllowed=session.breakAlarmsAllowed, alarmStatus=session.alarmStatus,
                enableAlerts=session.device::askNotifications, enableAlarms=session.device::requestAlarmAccess, clockRunning=session.foreground,
                changePriority={ level -> session.update(session.plan.copy(workBreak=session.plan.workBreak.copy(priority=level))) },
                changeRing={ ring ->
                    val current = session.plan.workBreak
                    if (current.ring != ring && session.update(session.plan.copy(workBreak = current.copy(ring = ring)))) {
                        if (ring) session.device.requestAlarmAccess() else if (!session.alerts) session.device.askNotifications()
                    }
                },
                saveScheduledBreak={ routine ->
                    val saved = session.save(routine)
                    if (saved && routine.alert) {
                        if (routine.ring) session.device.requestAlarmAccess()
                        else if (!session.alerts && !offeredAlertSettings) {
                            offeredAlertSettings = true
                            session.reminderHint = true
                        }
                    }
                    saved
                },
                editScheduledBreak={ routine -> openEditor(routine) })
        }
        JournalShell(ready,page,section,fold,back,{page=it},scroll,showingWelcome=!ready && !session.locked && !p.introSeen,track=track,onAddRoutine={openEditor(null)},companion = {
            val day=today(now)
            val rows=remember(p,day,zone){dueForDay(p,day,zone)}
            val entries=remember(p.records){p.records.associateBy{it.key}}
            val pending=rows.filter{it.key !in entries}
            val future=remember(p,day,zone) {
                p.upcomingRoutines(timeOn(shiftDay(day,1),0,zone),1,zone,prioritizeTies=true).firstOrNull()
            }
            val notices=remember(p,day,zone){advanceNoticesForDay(p,day,zone)}
            val next=todayHighlight(pending,future,notices,now,usePriorities=true,zone=zone)
            if(page==Page.FAMILY && person!=null) Cover("Family",person.name,person.role.label)
            else if(page==Page.TODAY) {
                val window=remember(p,now) { p.workWindows(now, daysAhead=0).firstOrNull { it.contains(now) } }
                if (rememberWorkBreakHighlight(p,window,next,now)) workBreaks()
                else DailyFocus(p,now,rows,next,rows.count{entries[it.key]?.outcome==Outcome.DONE},
                rows.count{entries[it.key]?.outcome==Outcome.SKIPPED},{openEditor(null)},session::completeNow,
                {openEditor(it)}, session.foreground, ::shareTask, session::skip,
                recentSkip = session.recentSkip?.due?.takeIf { due ->
                    entries[due.key]?.outcome == Outcome.SKIPPED && rows.any { it.key == due.key }
                }, undoSkip = session::undoSkip, onContact = ::contactPerson)
            }
            else Cover(com.personalhealth.core.ui.appTextFormat("Today · %s", com.personalhealth.core.ui.appText(dateLabel(day))),next?.due?.title ?: "Daily plan",
                next?.let{"${clockText(minuteAt(it.at))} · ${p.name(it.due.routine.person)}"} ?: "${pending.size} remaining")
        }, backdropBlur = modalBackdropBlur, feedback = {
            if (ready && !session.locked) TaskCompletionNotice(session.completionNotice, session::dismissCompletionNotice)
        }) { focusInCompanion ->
            key(page,person?.id.takeIf{page==Page.HISTORY},editorId.takeIf{page==Page.EDITOR}) {
                if(session.locked) {
                    Heading("Your plan");Caption(session.error.orEmpty());Action("Try again",{session.reload()})
                } else if (!ready && !p.introSeen) Welcome(
                    language = p.prefs.language,
                    changeLanguage = { selected -> session.update(p.copy(prefs = p.prefs.copy(language = selected))) },
                    start = {
                        if (session.update(p.copy(introSeen=true))) scope.launch { scroll.scrollTo(0) }
                    },
                    skip = {
                        val self = Person(newId(), localizedCopy("Me", p.prefs.language), Role.SELF)
                        if (session.update(p.copy(people = listOf(self), introSeen = true))) {
                            page = Page.TODAY
                            scope.launch { scroll.scrollTo(0) }
                        }
                    }
                ) else if(!ready) Onboarding(onStepChange={ scope.launch { scroll.scrollTo(0) } },onBackChange={wizardBack=it},androidPlatform=androidRoutineOptions,
                    onOtherPlan={ self, kind, prefs ->
                        if (session.update(Plan(people = listOf(self), introSeen = true, prefs = prefs))) openEditor(null, kind, self.id)
                    }) { self,kid,routines,prefs->
                    val now=nowMs()
                    val plan=routines.fold(Plan(people=listOfNotNull(self,kid),prefs=prefs,introSeen=true)){acc,routine->acc.saveRoutine(routine,now)}
                    if(session.update(plan)) {
                        page=Page.TODAY
                        if(routines.any{it.alert && it.ring}) session.device.requestAlarmAccess() else if(routines.any{it.alert} && !session.alerts) session.device.askNotifications()
                        else if(prefs.liveCountdown && session.liveUpdatesSupported && !session.liveUpdatesAllowed)
                            session.offerLiveUpdatesPrompt(false)
                    }
                } else when(page) {
                    Page.TODAY->Today(p,now,::shareTask,::openLog,session::later,session::skip,{openEditor(it)},{openEditor(null)},
                        session::completeNow,
                        {id->val at=nowMs();session.update(p.copy(wakeTimes=p.wakeTimes+(id+"@"+today(at) to at)))},
                        {val day=today();session.update(p.copy(pausedDays=if(day in p.pausedDays) p.pausedDays-day else p.pausedDays+day))},showFocus=!focusInCompanion,clockRunning=session.foreground,track=track,recentSkip=session.recentSkip?.due,undoSkip=session::undoSkip,workBreaks=workBreaks,deviceActivity={ActivityReadings(session.readings,session.device::connectHealth,now,session.device::refreshActivityReadings,p.activityHistory,session.device is WatchActivityDevice && p.watchLinks.any { it.disconnectedDay == null })},
                        onContact=::contactPerson) { r,m->
                        if(m==null) session.update(p.copy(prefs=p.prefs.copy(dismissed=p.prefs.dismissed+r.id))) else session.save(r.copy(times=listOf(m)))
                    }
                    Page.PLAN->Planner(p,{openEditor(it)},{openEditor(null)},{weekDay=it;page=Page.WEEK},onSubmission=::openLog, onStarter={ idea ->
                        openEditor(null, idea.kind, p.people.first { it.role == Role.SELF }.id); starterTitle=idea.title
                    })
                    Page.WEEK->Week(p,weekDay,{weekDay=it},::openLog)
                    Page.EDITOR->RoutineEditor(p,p.routines.firstOrNull{it.id==editorId}?:importedDraft,initial,editPerson,
                        {routines->if(session.saveRoutines(sharedIdeaId?.let { id -> routines.map { it.copy(sourceUpdateId = id) } } ?: routines)){close();if(routines.any{it.alert && it.ring}) session.device.requestAlarmAccess() else if(routines.any{it.alert} && !session.alerts && !offeredAlertSettings) {offeredAlertSettings=true;session.reminderHint=true}}},
                        {if(session.save(it.copy(archived=true))) close()},::close, initialTitle=starterTitle,
                        onStepChange={ scope.launch { scroll.scrollTo(0) } }, onBackChange={ wizardBack=it })
                    Page.LOG->{ val d=session.findOpenOccurrence(logKey)
                        if(d!=null) RecordActivity(p,d,{at,actor,detail,qty,unit,bedtime->if(session.record(d,at,actor,detail,qty,unit,bedtime)) close()},{
                            val visitKey=d.key+"#visit"
                            val change=Change(visitKey,"Clinic visit recorded. Vaccine administration remains unconfirmed.",nowMs(),d.routine.person)
                            if(p.changes.any { it.key==visitKey } || session.update(p.copy(changes=p.changes+change))) close()
                        },::close)
                        else Action("Return to Today",{page=Page.TODAY}) }
                    Page.FAMILY->if(person!=null) {
                        FamilyMembers(plan=p, selected=person.id, pick={ personId = it },
                            history={ origin = Page.FAMILY; page = Page.HISTORY }, updates={ page = Page.UPDATES },
                            draftPhoto=session.draftPhoto, choosePhoto=session.device::choosePersonPhoto,
                            removePhoto={ session.setPersonPhoto(it, null) }, clearDraft=session::clearDraftPhoto,
                            updateMember={ updated -> session.update(session.plan.copy(people = session.plan.people.map {
                                if (it.id == updated.id) updated else it
                            })) }, onChoosePhoneContact=session.device::choosePhoneContact,
                            add={ member ->
                                session.update(session.plan.copy(people = session.plan.people + member)).also { if (it) personId = member.id }
                            })
                        val hasCare=person.role==Role.CHILD && p.routines.any{it.person==person.id && it.kind.clinical && !it.archived}
                        val dayContent: @Composable ()->Unit = { key(person.id) {
                            Column(Modifier.fillMaxWidth(),verticalArrangement=Arrangement.spacedBy(12.dp)) {
                                FamilyDay(p,person,now,::openLog,{openEditor(it)},{openEditor(null,Kind.CUSTOM,person.id)},
                                    archive = { session.save(it.copy(archived = true)) },
                                    shareRoutine = { routine, destination ->
                                        session.shareFamily(p.shareRoutinePlan(routine), person, destination)
                                    },
                                    sharePlan = { destination -> p.memberShareText(person, ideasOnly = false)?.let {
                                        session.shareTextWithPerson(it, person, destination)
                                    } })
                                if (person.role != Role.SELF) MemberRoutineIdeas(p, person,
                                    shareIdea = { idea, destination -> session.shareFamily(person.shareIdea(idea), person, destination) },
                                    shareAll = { destination -> p.memberShareText(person, ideasOnly = true)?.let {
                                        session.shareTextWithPerson(it, person, destination)
                                    } }, save = { updated ->
                                    val current = session.plan
                                    session.update(current.copy(people = current.people.map { member ->
                                        if (member.id != updated.id) member else member.copy(
                                            childStage = updated.childStage, lifestyle = updated.lifestyle, activity = updated.activity,
                                            whatsappNumber = updated.whatsappNumber, instagramHandle = updated.instagramHandle)
                                    }))
                                }, start = { idea ->
                                    openEditor(null, idea.kind, person.id)
                                    starterTitle = idea.title
                                }, onChoosePhoneContact=session.device::choosePhoneContact)
                                if (session.device is WatchActivityDevice) MemberWatchActivity(p, person, today(now))
                                SleepSummary(p,person.id)
                            } }
                        }
                        if (hasCare) Spread(first = { dayContent() }, second = { ChildCare(p,person,{openEditor(it)},::openLog) })
                        else Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
                            Box(Modifier.widthIn(max = 700.dp)) { dayContent() }
                        }
                    }
                    Page.UPDATES->if(person!=null) {
                        PageTitle("Family updates",person.name)
                        Spread(first={
                            ShareablePlans(p, person,
                                onShare={ update, destination -> session.shareFamily(update, person, destination) },
                                shareRoutine={ routine, destination -> session.shareFamily(p.shareRoutinePlan(routine), person, destination) })
                        }, second={
                            FamilyInbox(p,session::importUpdate) { u->
                                editSharedReminder(u)
                            }
                        })
                    }
                    Page.HISTORY->if(person!=null) History(p,person.id) { row,reason->
                        session.update(p.withoutRecord(row).copy(changes=p.changes+Change(row.key,
                            "Removed ${row.title} (${row.outcome.name.lowercase()}, ${today(row.at)} ${clockText(minuteAt(row.at))}, ${p.name(row.actor)}). $reason",nowMs(),row.person)))
                    }
                    Page.REMINDERS->ReminderSettings(p.prefs,session.alerts,session.device::askNotifications,session.alarmStatus,session.alarmDiagnostics,session.device::requestAlarmAccess,session.device::openDoNotDisturbSettings,session.device.canOpenDoNotDisturbSettings(),{openEditor(null,Kind.WAKE)},::closePreferences,p.alertTests,{ring -> session.startReminderTest(ring)},session::endTest,
                        session.liveUpdatesSupported,session.liveUpdatesAllowed,session.device::openLiveUpdatesSettings,androidPlatform=androidRoutineOptions) { if(session.update(p.copy(prefs=it))) page=Page.ME }
                    Page.ME->{
                        val tones = session.device as? AlarmToneSettings
                        PageTitle(p.people.first { it.role == Role.SELF }.name, "My profile", eyebrow = true)
                        Spread(first = {
                            Profile(p,{page=Page.REMINDERS},{
                                val self=p.people.first{it.role==Role.SELF}
                                export=buildString { appendLine("${self.name} · personal activity history")
                                    p.records.filter{it.person==self.id}.sortedBy{it.at}.forEach {
                                        appendLine("${today(it.at)} ${clockText(minuteAt(it.at))} · ${it.title} · ${it.outcome.name.lowercase()} ${it.amount?:""} ${it.unit} ${it.detail}") } }
                            },{if(session.update(Plan())){session.device.clearDeviceExtras();personId="";page=Page.TODAY}}, {session.update(p.copy(prefs=p.prefs.copy(suggestions=it)))},{session.update(p.copy(prefs=p.prefs.copy(appearance=it)))}, { lifestyle ->
                                session.update(p.copy(people=p.people.map { if(it.role==Role.SELF) it.copy(lifestyle=lifestyle) else it }))
                            }, { enabled -> session.update(p.copy(prefs = p.prefs.copy(noteBedtimeOpens = enabled))) },
                            saveRoutineDefaults = { defaults ->
                                val current = session.plan
                                session.update(current.copy(prefs = current.prefs.copy(routineDefaults = defaults)))
                            }, alarmToneName = tones?.alarmToneName, chooseAlarmTone = { tones?.chooseAlarmTone() },
                            exportBackup = {
                                backupExport = runCatching { PlanBackupCodec.encode(p) }.getOrElse {
                                    session.reminderNotice(it.message ?: "Could not prepare the backup file.")
                                    null
                                }
                            },
                            importBackup = {
                                session.device.importBackup { contents ->
                                    val restored = runCatching { PlanBackupCodec.decode(contents) }.getOrElse {
                                        session.reminderNotice(it.message ?: "This file could not be read as a Daytether backup.")
                                        null
                                    }
                                    if (restored != null) backupImport = restored
                                }
                            },
                            setLanguage = { selected ->
                                session.update(p.copy(prefs = p.prefs.copy(language = selected)))
                            })
                        }, second = {
                            MenuRow(Symbol.History,"My history",{personId=p.people.first{it.role==Role.SELF}.id;origin=Page.ME;page=Page.HISTORY})
                            ActivityReadings(session.readings,session.device::connectHealth,now,session.device::refreshActivityReadings,p.activityHistory,session.device is WatchActivityDevice && p.watchLinks.any { it.disconnectedDay == null })
                            (session.device as? WatchActivityDevice)?.let { WatchActivitySettings(session, it) }
                        })
                    }
                }
            }
            var setupForUpdate by rememberSaveable { mutableStateOf<String?>(null) }
            session.incomingUpdate?.takeIf { !session.locked && (ready || setupForUpdate != it.id) }?.let { update ->
                val own = p.isOwnUpdate(update)
                val original = if (own) p.originalOf(update)?.takeUnless { it.archived } else null
                val existing = p.importedReminder(update)
                val saved = p.inbox.any { it.id == update.id && it.sharedAt >= update.sharedAt }
                val dated = update.reminderDate != null && update.reminderMinute != null
                val time = update.reminderAt ?: if (dated) timeOn(update.reminderDate!!, update.reminderMinute!!) else null
                val schedule = update.activeSchedule()
                var repeatSchedule by rememberSaveable(update.id) { mutableStateOf(false) }
                val useSchedule = schedule != null && repeatSchedule
                val reviewTime = dated && !useSchedule && (time == null || time <= nowMs() || Kind.entries.any { it.label == update.kind && it.clinical })
                val action = when {
                    !ready -> "Continue setup"
                    own -> if (original != null) "View original routine" else "Done"
                    existing != null -> if (existing.archived) "Done" else "View my reminder"
                    update.routineIdeaKind != null -> "Set up this idea"
                    useSchedule -> "Add recurring routine"
                    reviewTime -> "Review reminder"
                    dated -> "Add to my reminders"
                    saved -> "Done"
                    else -> "Save to family updates"
                }
                PickerPanel(if (own) "You shared this update" else "Shared family update", { session.incomingUpdate=null }, footer = {
                    FormActionRow(action, true, { session.incomingUpdate=null }) {
                        if (!ready) { setupForUpdate = update.id; return@FormActionRow }
                        when {
                            own -> original?.let { openEditor(it) }
                            existing != null -> if (!existing.archived) openEditor(existing)
                            update.routineIdeaKind != null || reviewTime -> editSharedReminder(update)
                            dated -> {
                                val added = session.acceptReminder(update, useSchedule) ?: return@FormActionRow
                                page = Page.TODAY
                                if (added.alert && added.ring) session.device.requestAlarmAccess()
                                else if (added.alert && !session.alerts) session.device.askNotifications()
                            }
                            !saved -> if (!session.saveUpdate(update)) return@FormActionRow else page=Page.UPDATES
                        }
                        session.incomingUpdate=null
                    }
                }) {
                    Identity(Symbol.Share, update.task, update.person)
                    Caption(displaySharedTime(update.whenText))
                    Caption(update.status)
                    when {
                        own -> Caption(if (original != null) "The original routine is already in your plan." else "This is the copy you shared from this profile.")
                        !ready -> Caption("Finish setting up your profile to use this update.")
                        existing != null -> Caption(if (existing.archived) "You previously added and archived this reminder." else "You already added this reminder.")
                        update.routineIdeaKind != null -> Caption("Choose your own schedule before adding this idea to your plan.")
                        useSchedule -> Caption("The routine will follow these times on your device.")
                        reviewTime -> Caption("Check the date, time and details before saving your reminder.")
                        dated -> Caption("Add this time to your own plan as a one-time reminder.")
                        saved -> Caption("You already saved this update.")
                    }
                    if (ready && dated && !own && existing == null && schedule != null) {
                        Toggle("Use the recurring schedule", repeatSchedule) { repeatSchedule = it }
                        val weekdays = listOf("Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun")
                        val days = if (schedule.days.size == 7) "Every day" else schedule.days.sorted().joinToString { weekdays[it - 1] }
                        Caption(days + " · " + schedule.times.joinToString { clockText(it) } +
                            (schedule.end?.let { " · Ends " + dateLabel(it) } ?: ""))
                    }
                    if (ready && dated && !own && !saved && existing == null)
                        TextButton(onClick = { if (session.saveUpdate(update)) { session.incomingUpdate=null; page=Page.UPDATES } }) { Text(com.personalhealth.core.ui.appText("Save update only")) }
                }
            }
            backupExport?.let { value ->
                PickerPanel("Export a full backup?", { backupExport = null }, footer = {
                    FormActionRow("Save backup", true, { backupExport = null }, "Cancel") {
                        session.device.exportBackup("daytether-backup.json", value)
                        backupExport = null
                    }
                }) {
                    Caption("This includes every profile, routine, reminder, setting and recorded activity in your plan.")
                    Caption("The file contains personal and family information. Save it somewhere private.")
                }
            }
            backupImport?.let { restored ->
                ModalBackdropBlur()
                AlertDialog(onDismissRequest = { backupImport = null },
                    title = { Text(com.personalhealth.core.ui.appText("Restore this backup?")) },
                    text = {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(com.personalhealth.core.ui.appTextFormat("%s people · %s routines · %s records", restored.people.size, restored.routines.size, restored.records.size))
                            Text(com.personalhealth.core.ui.appText("This replaces the plan currently on this device, including its family profiles, reminders, settings and history."))
                            Text(com.personalhealth.core.ui.appText("Notification permissions and device alarm sound choices are managed by iOS or Android and may need to be set again."))
                        }
                    },
                    confirmButton = {
                        TextButton(colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error), onClick = {
                            if (session.restoreBackup(restored)) {
                                backupImport = null
                                personId = ""
                                origin = Page.TODAY
                                page = Page.TODAY
                                session.reminderNotice("Backup restored successfully.")
                            } else {
                                backupImport = null
                                session.reminderNotice("Could not restore the backup. Your current plan is unchanged.")
                            }
                        }) { Text(com.personalhealth.core.ui.appText("Replace current plan")) }
                    },
                    dismissButton = { TextButton(onClick = { backupImport = null }) { Text(com.personalhealth.core.ui.appText("Cancel")) } })
            }
            export?.let { value ->
                PickerPanel("Export personal history?", {export=null}, footer={
                    FormActionRow("Continue", true, {export=null}) { session.device.shareText(value);export=null }
                }) { Caption("This includes your recorded times, activities and notes. Choose the recipient on the next screen.") }
            }
            if (session.reminderHint) PickerPanel("Enable reminders?", {session.reminderHint=false}, footer={
                FormActionRow("Settings", true, {session.reminderHint=false}, "Later") {
                    session.reminderHint=false;session.device.askNotifications()
                }
            }) { Caption("Your plan is saved. Allow notifications to receive device reminders.") }
        }
        if(!session.locked) session.error?.let { message->
            ModalBackdropBlur()
            AlertDialog(onDismissRequest={session.error=null},title={Text(com.personalhealth.core.ui.appText("Daytether"))},
            text={Text(com.personalhealth.core.ui.appText(message))},confirmButton={TextButton(onClick={session.error=null}){Text(com.personalhealth.core.ui.appText("Close"))}}) }
        if (session.liveUpdatesPrompt) LiveUpdatesAccessSheet(
            dismiss = session::dismissLiveUpdatesPrompt,
            openSettings = session::openLiveUpdatesFromPrompt,
            androidPlatform = androidRoutineOptions,
        )
      }
    }
}
