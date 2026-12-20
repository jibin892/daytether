package com.personalhealth

import androidx.compose.runtime.*
import com.personalhealth.core.model.*
import com.personalhealth.core.domain.*
import com.personalhealth.core.data.*
import com.personalhealth.core.health.parseReadings
import com.personalhealth.core.health.mergeActivityDays
import com.personalhealth.core.health.parseActivityHistory
import com.personalhealth.core.notifications.*
import com.personalhealth.core.sharing.*

/** All calls, including platform callbacks, run on the main thread. */
interface AlarmToneSettings {
    val alarmToneName: String
    fun chooseAlarmTone()
}

interface DeviceBridge {
    fun readPlan(): String?
    fun writePlan(value:String): Boolean
    fun schedule(payload:String)
    fun notificationsAllowed(): Boolean
    fun askNotifications()
    fun alarmAccess():String
    fun alarmDiagnostics(): String = alarmAccess()
    fun canOpenDoNotDisturbSettings(): Boolean = false
    fun openDoNotDisturbSettings() {}
    fun canTestAlarm(): Boolean = notificationsAllowed()
    fun breakAlarmsAllowed(): Boolean = canTestAlarm()
    fun liveUpdatesSupported(): Boolean = false
    fun liveUpdatesAllowed(): Boolean = false
    fun openLiveUpdatesSettings() {}
    fun requestAlarmAccess()
    fun clearAlert(key:String)
    fun clearDeviceExtras()
    fun exportBackup(filename: String, contents: String) {}
    fun importBackup(onSelected: (String) -> Unit) {}
    fun choosePersonPhoto(personId: String) {}
    fun choosePhoneContact(onSelected: (String) -> Unit) {}
    fun shareText(text:String)
    fun shareToWhatsApp(phoneNumber: String?, text: String) { shareText(text) }
    fun openPhoneCall(number: String) {}
    fun sendTextMessage(number: String, message: String) { shareText(message) }
    fun openInstagramChat(handle: String) { shareText("https://ig.me/m/${handle.removePrefix("@").trim()}") }
    fun shareFamilyUpdate(caption: String, link: String) = shareText("$caption\n$link")
    fun setStoreUpdateScreen(visible: Boolean) {}
    fun connectHealth()
    fun refreshActivityReadings() {}
    fun healthReadings(): String
}

internal data class PendingMark(
    val due: Due, val outcome: Outcome, val at: Long, val actor: String,
    val detail: String = "", val amount: Double? = null, val unit: String = "", val bedtimeLogged: Boolean = false,
    val useCurrentTime: Boolean = false
)
internal data class RecentSkip(val due: Due, val entry: Entry, val snooze: Long?)

class AppSession(val device: DeviceBridge) {
    internal var earlyMark by mutableStateOf<PendingMark?>(null)
        private set
    internal var recentSkip by mutableStateOf<RecentSkip?>(null)
        private set
    private var completionSequence = 0
    internal var completionNotice by mutableStateOf<CompletionEvent?>(null)
        private set
    private val store=PlanStorage(object: LocalStorage {
        override fun load()=device.readPlan()
        override fun save(value:String) { check(device.writePlan(value)) }
    })
    internal var error by mutableStateOf<String?>(null)
    internal var locked by mutableStateOf(false)
    internal var plan by mutableStateOf(Plan())
        private set
    internal var draftPhoto by mutableStateOf<Pair<String, String>?>(null)
        private set
    internal fun clearDraftPhoto() { draftPhoto = null }
    fun setPersonPhoto(personId: String, photo: String?) {
        if (locked || plan.people.isEmpty() || photo != null && photo.length !in 1..131072) return
        if (plan.people.any { it.id == personId }) {
            update(plan.copy(people = plan.people.map { if (it.id == personId) it.copy(photo = photo) else it }))
        } else draftPhoto = photo?.let { personId to it }
    }
    internal var alarmKey by mutableStateOf<String?>(null)
        private set
    internal var alarmRoute by mutableStateOf<Pair<String,String>?>(null)
    internal var alarmStatus by mutableStateOf("")
    internal var alarmDiagnostics by mutableStateOf("")
    internal var alerts by mutableStateOf(false)
    internal var breakAlarmsAllowed by mutableStateOf(false)
    internal var liveUpdatesSupported by mutableStateOf(false)
    internal var liveUpdatesAllowed by mutableStateOf(false)
    internal var liveUpdatesPrompt by mutableStateOf(false)
        private set
    private var continueAlarmAfterLiveUpdatesPrompt = false
    internal var foreground by mutableStateOf(false)
        private set
    private var visible = false
    fun setAppVisible(value: Boolean) {
        if (visible == value) return
        visible = value
        if (!value || locked) return
        val next = plan.noteBedtimeOpen(nowMs())
        if (next !== plan) update(next)
    }
    fun setAppActive(active: Boolean) { foreground = active }
    fun wantsLiveUpdates() = plan.prefs.liveCountdown
    fun offerLiveUpdatesPrompt(continueAlarm: Boolean) {
        continueAlarmAfterLiveUpdatesPrompt = continueAlarm
        liveUpdatesPrompt = true
    }
    internal fun openLiveUpdatesFromPrompt() {
        liveUpdatesPrompt = false
        continueAlarmAfterLiveUpdatesPrompt = false
        device.openLiveUpdatesSettings()
    }
    internal fun dismissLiveUpdatesPrompt() {
        val continueAlarm = continueAlarmAfterLiveUpdatesPrompt
        liveUpdatesPrompt = false
        continueAlarmAfterLiveUpdatesPrompt = false
        if (continueAlarm) device.requestAlarmAccess()
    }
    internal var readings by mutableStateOf(Readings())
    internal var toReview by mutableStateOf<Due?>(null)
    internal var showWorkBreak by mutableStateOf(false)
    internal var reminderHint by mutableStateOf(false)
    internal var goBack: (()->Unit)? = null
    private var lastSchedule: String? = null
    init { reload() }
    fun reload() {
        try { plan=store.read(); locked=false;error=null;refreshStatus(); refreshSchedule() }
        catch (_:Exception) { locked=true;error="Your saved plan could not be opened. It has been kept on this device." }
    }
    fun effectiveDark(systemDark:Boolean):Boolean = when(plan.prefs.appearance){Appearance.SYSTEM->systemDark;Appearance.DARK->true;Appearance.LIGHT->false}
    fun refreshStatus() {
        alarmStatus=device.alarmAccess();alarmDiagnostics=device.alarmDiagnostics();alerts=device.notificationsAllowed();breakAlarmsAllowed=device.breakAlarmsAllowed()
        liveUpdatesSupported=device.liveUpdatesSupported();liveUpdatesAllowed=device.liveUpdatesAllowed()
        val current=parseReadings(device.healthReadings())
        if (readings == current) return
        readings=current
        current.at?.let { at ->
            if (current.steps != null || current.energy != null) saveActivityDays(mapOf(today(at) to ActivityDay(current.steps, current.energy)))
        }
    }
    fun activeWatchLinks(): List<WatchLink> = if (locked) emptyList() else plan.watchLinks.filter { link ->
        link.disconnectedDay == null && link.source.isNotBlank() && validDay(link.firstDay) && plan.people.any { it.id == link.person }
    }
    fun receiveWatchDays(linkId: String, days: Map<String, ActivityDay>): Boolean {
        if (locked) return false
        val next = plan.withWatchDays(linkId, days, today())
        if (next === plan) return true
        return try { store.write(next); plan = next; true }
        catch (_: Exception) { error = "Could not save watch activity on this device."; false }
    }
    fun receiveActivityHistory(json: String) {
        val days = parseActivityHistory(json)
        saveActivityDays(days.filterKeys(::validDay))
    }
    private fun saveActivityDays(days: Map<String,ActivityDay>) {
        if (locked || plan.people.isEmpty()) return
        val history = mergeActivityDays(plan.activityHistory, days)
        if (history == plan.activityHistory) return
        val next = plan.copy(activityHistory=history)
        try { store.write(next); plan=next }
        catch (_:Exception) { error="Could not save activity history on this device." }
    }
    fun refreshSchedule(force:Boolean=false) {
        if(locked) return
        try {
            val now = nowMs()
            val tests = plan.alertTests.filter { it.at > now }.map { it.spec(plan.prefs.language) }
            val payload=encodeAlerts((upcomingAlerts(plan,now) + tests).sortedBy { it.whenMs })
            if(force || payload!=lastSchedule) { device.schedule(payload);lastSchedule=payload }
        } catch (_:Exception) { lastSchedule=null;error="The plan is saved. Reminder scheduling needs another try." }
    }
    internal fun update(next:Plan): Boolean {
        if(locked) return false
        try { store.write(next) } catch (_:Exception) { error="Could not save on this device. Your previous plan is still available.";return false }
        val old=plan
        plan=next
        earlyMark?.let { if (findOpenOccurrence(it.due.key) != it.due) earlyMark = null }
        recentSkip?.let { if (it.entry !in next.records || it.due.routine !in next.routines) recentSkip = null }
        if (old.workBreak.anchor != next.workBreak.anchor || old.workBreak.ring != next.workBreak.ring) {
            val now = nowMs()
            old.workAlerts(now - 86_400_000L, daysAhead = 1).filter { it.whenMs <= now }.forEach { device.clearAlert(it.key) }
        }
        if(next.records !== old.records) {
            val previous = old.records.mapTo(hashSetOf()) { it.key }
            next.records.filterNot { it.key in previous }.forEach { entry ->
                device.clearAlert(entry.key)
                old.openOccurrence(entry.key)?.offsetNotices(kotlinx.datetime.TimeZone.currentSystemDefault())
                    ?.forEach { device.clearAlert(it.key) }
            }
        }
        if(next.snoozes !== old.snoozes) next.snoozes.forEach { (key, at) ->
            if(old.snoozes[key] != at) device.clearAlert(key)
        }
        old.alertTests.filter { it !in next.alertTests }.forEach { device.clearAlert(it.key); stopIfShowing(it.key) }
        alarmKey?.takeUnless { testFor(it) != null }?.let { key ->
            if (key.startsWith("work-break:")) {
                if (workAlarm(key) == null) dismissAlarm()
            } else {
                val due = alarmOccurrence(key)
                val at = if (offsetOccurrence(key) != null) key.substringAfterLast(':').toLongOrNull() else if (studyNoticeOccurrence(key) != null) due?.examAlarmAt else due?.millis
                if(at == null || !isCurrentAlarm(key,at) || old.snoozes[key]!=next.snoozes[key]) dismissAlarm()
            }
        }
        refreshSchedule();return true
    }
    internal fun restoreBackup(restored: Plan): Boolean {
        if (!update(restored)) return false
        dismissAlarm()
        earlyMark = null
        recentSkip = null
        toReview = null
        incomingUpdate = null
        return true
    }
    internal fun saveRoutines(routines:List<Routine>):Boolean {
        val now=nowMs()
        return update(routines.fold(plan) { saved,routine -> saved.saveRoutine(routine,now) })
    }
    internal fun save(r:Routine) = update(plan.saveRoutine(r,nowMs()))
    internal fun record(d:Due, at:Long, actor:String, detail:String, qty:Double?,unit:String,bedtimeLogged:Boolean=false) =
        requestMark(PendingMark(d, Outcome.DONE, at, actor, detail, qty, unit, bedtimeLogged))

    internal fun completeNow(due: Due) {
        val actor = if (due.routine.kind.clinical) plan.people.first { it.role == Role.SELF }.id else due.routine.person
        requestMark(PendingMark(due, Outcome.DONE, nowMs(), actor,
            bedtimeLogged = due.routine.kind == Kind.SLEEP, useCurrentTime = true))
    }

    internal fun skip(d:Due) {
        if (!d.routine.kind.clinical) requestMark(PendingMark(d, Outcome.SKIPPED, nowMs(), d.routine.owner))
    }

    private fun requestMark(mark: PendingMark): Boolean {
        if (findOpenOccurrence(mark.due.key) != mark.due) return false
        if (mark.due.millis > nowMs()) {
            earlyMark = mark
            return false
        }
        return commitMark(mark)
    }

    internal fun cancelEarlyMark() { earlyMark = null }

    internal fun confirmEarlyMark(mark: PendingMark): Boolean {
        if (earlyMark != mark) return false
        earlyMark = null
        if (findOpenOccurrence(mark.due.key) != mark.due) return false
        return commitMark(mark)
    }

    private fun commitMark(mark: PendingMark): Boolean {
        val previousSnooze = plan.snoozes[mark.due.key]
        val saved = nowMs()
        val next = plan.record(mark.due, mark.outcome, if (mark.useCurrentTime) saved else mark.at, saved, mark.actor, mark.detail, mark.amount, mark.unit, mark.bedtimeLogged)
        if (!update(next)) return false
        if (mark.outcome == Outcome.DONE) {
            completionSequence += 1
            completionNotice = CompletionEvent(completionSequence, mark.due.title)
        }
        if (mark.outcome == Outcome.SKIPPED) recentSkip = RecentSkip(mark.due, next.records.last(), previousSnooze)
        return true
    }

    internal fun dismissCompletionNotice(event: CompletionEvent) {
        if (completionNotice?.id == event.id) completionNotice = null
    }

    internal fun undoSkip() {
        val last = recentSkip ?: return
        if (last.entry !in plan.records || last.due.routine !in plan.routines) { recentSkip = null; return }
        val snoozes = last.snooze?.let { plan.snoozes + (last.due.key to it) } ?: plan.snoozes
        if (update(plan.copy(records = plan.records - last.entry, snoozes = snoozes))) recentSkip = null
    }
    internal fun later(d:Due, until:Long=d.snoozeTime(nowMs())) { update(plan.snooze(d,until,nowMs())) }
    internal var incomingUpdate by mutableStateOf<FamilyUpdate?>(null)
    fun openFamilyLink(link: String) {
        incomingUpdate = readFamilyLink(link)
        if (incomingUpdate == null) reminderNotice("This update link could not be read. Ask the sender for a new copy.")
    }
    fun previewSharedText(text: String) {
        incomingUpdate = readUpdate(text)
        if (incomingUpdate == null) reminderNotice("This message doesn’t contain a complete family update.")
    }
    internal fun importUpdate(raw: String): Boolean {
        val shared = readUpdate(raw) ?: return false
        if (!plan.isOwnUpdate(shared)) return saveUpdate(shared)
        incomingUpdate = shared
        return true
    }
    internal fun shareFamily(u: FamilyUpdate, recipient: Person? = null, destination: ShareDestination = ShareDestination.OTHER_APPS) {
        val sender = plan.people.firstOrNull { it.role == Role.SELF } ?: return
        val outgoing = u.copy(senderId = sender.id, schedule = u.schedule ?: plan.originalOf(u)?.takeIf { u.reminderDate != null }?.shareableSchedule())
        shareToPerson("${familyShareCaption(outgoing)}\n${familyUpdateLink(outgoing)}", recipient, destination)
    }

    internal fun shareTextWithPerson(text: String, recipient: Person, destination: ShareDestination) {
        shareToPerson(text, recipient, destination)
    }

    private fun shareToPerson(text: String, recipient: Person?, destination: ShareDestination) {
        when (destination) {
            ShareDestination.WHATSAPP -> device.shareToWhatsApp(recipient?.whatsappNumber, text)
            ShareDestination.INSTAGRAM -> recipient?.instagramHandle?.let(device::openInstagramChat) ?: device.shareText(text)
            ShareDestination.OTHER_APPS -> device.shareText(text)
        }
    }

    internal fun acceptReminder(u: FamilyUpdate, repeatSchedule: Boolean = false): Routine? {
        if (locked || plan.isOwnUpdate(u)) return null
        plan.importedReminder(u)?.let { return it }
        val routine = plan.reminderFrom(u, repeatSchedule) ?: return null
        val withRoutine = plan.saveRoutine(routine, nowMs())
        val saved = withRoutine.inbox.firstOrNull { it.id == u.id }
        val next = if (saved == null || saved.sharedAt < u.sharedAt)
            withRoutine.copy(inbox = withRoutine.inbox.filterNot { it.id == u.id } + u) else withRoutine
        return routine.takeIf { update(next) }
    }

    internal fun saveUpdate(u: FamilyUpdate): Boolean {
        if (plan.isOwnUpdate(u)) return true
        if(plan.inbox.any{it.id==u.id && it.sharedAt>=u.sharedAt}) return true
        return update(plan.copy(inbox=plan.inbox.filterNot{it.id==u.id}+u))
    }
    private fun Plan.openOccurrence(key: String): Due? {
        val parts = key.split('@')
        if (parts.size !in 3..4 || !validDay(parts[1]) || records.any { it.key == key }) return null
        val routine = routines.firstOrNull { it.id == parts[0] && !it.archived } ?: return null
        val minute = parts[2].toIntOrNull()?.takeIf { it in routine.times } ?: return null
        val sessionId = parts.getOrNull(3) ?: routine.studySessions.singleOrNull {
            it.id.startsWith("legacy-") && it.date == parts[1] && it.minute == minute
        }?.id
        if (routine.studySessions.isNotEmpty() && sessionId == null) return null
        if (sessionId != null && routine.studySessions.none { it.id == sessionId }) return null
        return occurrence(routine, parts[1], minute, sessionId = sessionId)
    }

    internal fun findOpenOccurrence(key: String) = plan.openOccurrence(key)

    internal fun testFor(key: String) = plan.alertTests.firstOrNull { it.key == key }
    internal fun alarmOccurrence(key: String) = findOpenOccurrence(offsetOccurrence(key) ?: studyNoticeOccurrence(key) ?: key)

    fun startReminderTest(ring: Boolean, now: Long = nowMs()): String {
        if (ring && !device.canTestAlarm()) {
            device.requestAlarmAccess()
            return "Enable ringing reminders, then tap Test alarm again."
        }
        if (!ring && !device.notificationsAllowed()) {
            device.askNotifications()
            return "Enable notifications, then tap Test notification again."
        }
        val test = AlertTest(newId(), (now / 1000 + 11) * 1000, ring)
        val kept = plan.alertTests.filter { it.ring != ring && it.at >= now - 120_000 }
        return if (update(plan.copy(alertTests = kept + test)) && lastSchedule != null)
            ""
        else "Couldn’t schedule the test. Try again."
    }

    internal fun endTest(key: String) {
        if (testFor(key) != null) update(plan.copy(alertTests = plan.alertTests.filterNot { it.key == key }))
    }

    /** Actions from old or already-recorded notifications must be harmless. */
    fun notificationAction(key: String, action: String) {
        if (locked) return
        if (testFor(key) != null) { endTest(key); return }
        if (key.startsWith("work-break:")) {
            val at = key.substringAfterLast(':').toLongOrNull() ?: return
            if (plan.workDelivery(key, at) == null) return
            val now = nowMs()
            if (at > now) return
            if (plan.workWindows(at - 1, daysAhead = 0).none { it.contains(at - 1) && it.contains(now) }) {
                if (action == "review") reminderNotice("Your work session has ended.")
                return
            }
            when (action) {
                "review" -> showWorkBreak = true
                "breakTaken" -> update(plan.copy(workBreak = plan.takeWorkBreak(now)))
                "endWork" -> update(plan.copy(workBreak = plan.endWorkSession(now)))
            }
            return
        }
        offsetOccurrence(key)?.let { occurrence ->
            val due = findOpenOccurrence(occurrence) ?: return
            if (offsetAlert(key) == null) return
            when (action) {
                "review" -> toReview = due
                "skip" -> if (!due.routine.kind.clinical && !due.routine.kind.studentEvent) skip(due)
            }
            return
        }
        studyNoticeOccurrence(key)?.let { occurrence ->
            val due = findOpenOccurrence(occurrence) ?: return
            val at = key.substringAfterLast(':').toLongOrNull() ?: return
            if (action == "review" && due.matchesStudyNotice(key, at)) alarmRoute = due.key to "edit"
            return
        }
        if (key.endsWith("#prep")) {
            val visit = findOpenOccurrence(key.removeSuffix("#prep")) ?: return
            if (visit.advanceNotices(kotlinx.datetime.TimeZone.currentSystemDefault()).none { it.key == key }) return
            reminderNotice("${visit.routine.title} · ${plan.name(visit.routine.person)} · ${visit.day}. Prepare the card and clinic details.")
            return
        }
        val due = findOpenOccurrence(key) ?: return
        val routine = due.routine
        if(action=="review" || routine.kind.clinical || (action=="done" && routine.kind==Kind.SLEEP)) { toReview=due;return }
        if(due.millis>nowMs()+60000) return
        when(action) {
            "done"->record(due,nowMs(),routine.person,"",null,"")
            "later"->later(due)
            "skip"->skip(due)
        }
    }
    /** A platform dispatcher can deliver slightly late while the foreground plan is being refreshed. */
    internal fun workAlarm(key: String): AlertSpec? {
        val work = plan.workBreak
        if (locked || !work.ring || !key.startsWith("work-break:")) return null
        val at = key.substringAfterLast(':').toLongOrNull() ?: return null
        return plan.workDelivery(key, at, nowMs())
    }

    private fun offsetAlert(key: String): AlertSpec? {
        val due = offsetOccurrence(key)?.let(::findOpenOccurrence) ?: return null
        return due.offsetAlerts(plan.prefs, plan.pausedDays).firstOrNull { it.key == key }
    }

    fun delivery(key: String, at: Long): AlertSpec? {
        if (locked || at <= 0) return null
        val now = nowMs()
        testFor(key)?.let { return it.spec(plan.prefs.language).takeIf { spec -> spec.whenMs == at && now - at <= 120_000L } }
        if (key.startsWith("work-break:")) return plan.workDelivery(key, at, now)
        if (offsetOccurrence(key) != null) return offsetAlert(key)?.takeIf { it.whenMs == at }
        if (studyNoticeOccurrence(key) != null) {
            val event = alarmOccurrence(key) ?: return null
            if (event.routine.kind == Kind.EXAM && now >= event.millis) return null
        }
        return upcomingAlerts(plan, at - 1).firstOrNull { it.key == key && it.whenMs == at }
    }
    fun waitingForDelivery(key:String, at:Long) = delivery(key, at) != null

    fun matchesOccurrence(key:String, at:Long):Boolean = if (testFor(key)?.at == at) true else if (key.startsWith("work-break:"))
        plan.workDelivery(key, at) != null
    else if (offsetOccurrence(key) != null) offsetAlert(key)?.whenMs == at
    else if (key.endsWith("#prep")) findOpenOccurrence(key.removeSuffix("#prep"))?.advanceNotices(kotlinx.datetime.TimeZone.currentSystemDefault())
        ?.any { it.key == key && it.at == at } == true
    else studyNoticeOccurrence(key)?.let { findOpenOccurrence(it)?.matchesStudyNotice(key, at) == true }
        ?: (findOpenOccurrence(key)?.millis == at)
    fun isCurrentAlarm(key:String, at:Long):Boolean = if (key.startsWith("work-break:")) workAlarm(key)?.whenMs == at
    else if (offsetOccurrence(key) != null) offsetAlert(key)?.let { it.ring && it.whenMs == at } == true
    else if (studyNoticeOccurrence(key) != null) alarmOccurrence(key)?.let {
        it.examAlarmAt == at && it.matchesStudyNotice(key, at) && nowMs() < it.millis
    } == true
    else testFor(key)?.let { it.ring && it.at == at && nowMs() - at in -60_000L..120_000L } ?: (findOpenOccurrence(key)?.let {
        it.millis == at && it.routine.reminderTiming.atTime && it.routine.kind != Kind.EXAM && it.routine.ring && it.routine.alert &&
            (it.day !in plan.pausedDays || !it.routine.kind.flexibleAlerts) && it.routine.studyReminders?.atEvent != false
    } == true)
    fun handleAlarm(key:String, action:String) {
        if (testFor(key) != null) { endTest(key); return }
        if (key.startsWith("work-break:")) {
            if (action == "stop") { device.clearAlert(key); stopIfShowing(key) }
            else if (workAlarm(key) != null && action in setOf("breakTaken", "endWork")) notificationAction(key, action)
            return
        }
        val due = alarmOccurrence(key) ?: return
        when(action) {
            "stop" -> { device.clearAlert(key); stopIfShowing(key) }
            "review", "edit", "add", "remove" -> {
                device.clearAlert(key); stopIfShowing(key)
                alarmRoute = due.key to (if (action == "review" && studyNoticeOccurrence(key) != null) "edit" else action)
            }
            "done", "later", "skip" -> notificationAction(key,action)
        }
    }
    fun stopIfShowing(key:String){if(alarmKey==key) alarmKey=null}
    fun presentAlarm(key:String) {
        testFor(key)?.let { if (isCurrentAlarm(key,it.at)) alarmKey = key; return }
        if (key.startsWith("work-break:")) {
            workAlarm(key)?.let { if (it.whenMs <= nowMs() + 1_000L) alarmKey = key }
            return
        }
        val due=alarmOccurrence(key) ?: return
        if (offsetOccurrence(key) != null) {
            offsetAlert(key)?.takeIf { it.ring && it.whenMs <= nowMs() + 1_000L }?.let { alarmKey = key }
            return
        }
        if (studyNoticeOccurrence(key) != null) {
            val at = due.examAlarmAt ?: return
            if (at <= nowMs() + 1_000L && isCurrentAlarm(key, at)) alarmKey = key
            return
        }
        if(due.millis>nowMs()+60000) { toReview=due;return }
        if (isCurrentAlarm(key,due.millis)) alarmKey=key
    }
    fun dismissAlarm() {
        alarmKey?.let { if (testFor(it) != null) endTest(it) else device.clearAlert(it) }
        alarmKey = null
    }
    fun reminderNotice(message:String) { error=message }
    fun back():Boolean = goBack?.let { it();true } ?: false
}
