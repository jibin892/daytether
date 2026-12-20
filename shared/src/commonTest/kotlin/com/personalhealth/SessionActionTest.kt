package com.personalhealth

import com.personalhealth.core.sharing.*

import com.personalhealth.core.model.*
import com.personalhealth.core.domain.*
import kotlin.test.*

class SessionActionTest {
    private val self=Person("self","Asha",Role.SELF)
    private val child=Person("child","Mia",Role.CHILD)
    private val past=shiftDay(today(),-1)
    private fun routine(kind:Kind) = Routine("id",kind.defaultTitle,kind,
        if(kind==Kind.DOSE) child.id else self.id,self.id,past,listOf(720),note="Instructions on file")

    @Test fun offsetDeliveryUsesCurrentSavedRulesAndClosesWithItsOccurrence() {
        val device = PreviewDevice()
        val session = AppSession(device)
        val r = routine(Kind.WATER).copy(start = shiftDay(today(),1), days = (1..7).toSet(), ring = true,
            reminderTiming = ReminderTiming(false, listOf(ReminderOffset(true,30), ReminderOffset(false,15))))
        session.update(Plan(people = listOf(self), routines = listOf(r)))
        val due = dueForDay(session.plan, r.start).single()
        val alerts = com.personalhealth.core.notifications.upcomingAlerts(session.plan, nowMs())
        val first = alerts.first { it.whenMs == due.millis - 30 * 60_000L }
        val follow = alerts.first { it.whenMs == due.millis + 15 * 60_000L }
        val reopened = AppSession(device)
        assertTrue(reopened.isCurrentAlarm(first.key, first.whenMs))
        reopened.notificationAction(first.key, "review")
        assertEquals(due, reopened.toReview)
        reopened.save(r.copy(reminderTiming = ReminderTiming(false, listOf(ReminderOffset(false,15)))))
        assertFalse(reopened.waitingForDelivery(first.key, first.whenMs))
        assertTrue(reopened.matchesOccurrence(follow.key, follow.whenMs))
        reopened.update(reopened.plan.record(due, Outcome.SKIPPED, nowMs(), nowMs(), self.id))
        assertTrue(follow.key in device.cleared)
        assertFalse(reopened.waitingForDelivery(follow.key, follow.whenMs))
        assertFalse(reopened.isCurrentAlarm(follow.key, follow.whenMs))
        assertTrue(com.personalhealth.core.notifications.upcomingAlerts(reopened.plan, nowMs()).any { it.key.startsWith("${r.id}@${shiftDay(r.start,1)}@") })
    }

    @Test fun quickCompletionUsesTheDeviceClockAndRequiresConfirmationOnlyBeforeTheSlot() {
        val session = AppSession(PreviewDevice())
        val bed = routine(Kind.SLEEP)
        val tomorrow = routine(Kind.DOSE).copy(id = "dose", start = shiftDay(today(), 1))
        session.update(Plan(people = listOf(self, child), routines = listOf(bed, tomorrow)))
        val dueBed = dueForDay(session.plan, past).single()
        val before = nowMs()
        session.completeNow(dueBed)
        assertTrue(session.plan.records.single().at in before..nowMs())
        assertTrue(session.plan.records.single().bedtimeLogged)
        val future = dueForDay(session.plan, tomorrow.start).single()
        session.completeNow(future)
        session.cancelEarlyMark()
        assertEquals(1, session.plan.records.size)
        session.completeNow(future)
        val pending = assertNotNull(session.earlyMark)
        assertTrue(session.confirmEarlyMark(pending))
        assertEquals(self.id, session.plan.records.last().actor)
        assertEquals(child.id, session.plan.records.last().person)
        assertEquals(session.plan.records.last().saved, session.plan.records.last().at)
        session.completeNow(future)
        assertEquals(2, session.plan.records.size)
    }

    @Test fun photosPersistForTheChosenPersonAndAreAbsentFromReminderPayloads() {
        val device = PreviewDevice()
        val session = AppSession(device)
        session.update(Plan(people = listOf(self, child), routines = listOf(routine(Kind.WATER))))
        val schedule = device.scheduled
        session.setPersonPhoto(child.id, "aW1hZ2U=")
        assertNull(session.plan.people.first().photo)
        assertEquals("aW1hZ2U=", AppSession(device).plan.people.last().photo)
        assertEquals(schedule, device.scheduled)
        session.setPersonPhoto("draft", "cGhvdG8=")
        assertEquals(2, session.plan.people.size)
        session.clearDraftPhoto()
        assertNull(session.draftPhoto)
        session.setPersonPhoto(child.id, null)
        assertNull(AppSession(device).plan.people.last().photo)
    }

    @Test fun activityHistorySurvivesRelaunchAndClearsWithLocalData() {
        val device=PreviewDevice()
        val session=AppSession(device)
        session.update(Plan(people=listOf(self)))
        session.receiveActivityHistory("""{"2026-11-25":{"steps":35,"energy":1.2},"invalid":{"steps":20}}""")
        val restored=AppSession(device)
        assertEquals(mapOf("2026-11-25" to ActivityDay(35,1.2)), restored.plan.activityHistory)
        restored.update(Plan())
        assertTrue(AppSession(device).plan.activityHistory.isEmpty())
    }

    @Test fun senderOpensOriginalAndRecipientAcceptsTheExactSlotOnce() {
        val device = PreviewDevice()
        val sender = AppSession(device)
        val date = shiftDay(today(), 1)
        val water = routine(Kind.WATER).copy(person = child.id, start = date, times = listOf(480, 605))
        sender.update(Plan(people = listOf(self, child), routines = listOf(water)))
        val due = dueForDay(sender.plan,date).last()
        val legacy = com.personalhealth.core.model.FamilyUpdate(id = water.id, person = child.name, task = water.title,
            kind = "Water", whenText = "10:05 AM", status = "Plan", sharedAt = 1)
        assertTrue(sender.plan.isOwnUpdate(legacy))
        val shared = sender.plan.shareOccurrence(due).copy(senderId = self.id)
        assertEquals(water, sender.plan.originalOf(shared))
        assertNull(sender.acceptReminder(shared))
        assertTrue(sender.saveUpdate(shared))
        assertTrue(sender.plan.inbox.isEmpty())
        val receiver = AppSession(PreviewDevice())
        val other = self.copy(id = "recipient")
        receiver.update(Plan(people = listOf(other)))
        assertFalse(receiver.plan.isOwnUpdate(shared))
        val copy = assertNotNull(receiver.acceptReminder(shared))
        assertEquals(listOf(605), copy.times)
        assertEquals(date, copy.start)
        assertEquals(other.id, copy.person)
        assertEquals(Kind.WATER, copy.kind)
        assertTrue(copy.days.isEmpty())
        assertEquals(copy, receiver.acceptReminder(shared))
        assertEquals(1, receiver.plan.routines.size)
        assertEquals(1, receiver.plan.inbox.size)
        sender.update(sender.plan.copy(routines = emptyList()))
        assertNull(sender.acceptReminder(shared))
        assertTrue(sender.plan.isOwnUpdate(shared))
    }

    @Test fun memberSharesIncludeOnlyTheirActivePlansAndUnscheduledIdeas() {
        val member = child.copy(lifestyle = Lifestyle(setOf(DailyRole.STUDENT)), childStage = ChildStage.SCHOOL)
        val active = routine(Kind.WATER).copy(person = member.id, days = (1..7).toSet(), start = today())
        val plan = Plan(people = listOf(self, member), routines = listOf(active,
            active.copy(id = "other", person = self.id, title = "Other person’s plan"),
            active.copy(id = "archived", title = "Archived routine", archived = true)))
        fun links(message: String) = message.lines().filter { it.startsWith("https://") }.map { assertNotNull(readFamilyLink(it)) }
        val full = assertNotNull(plan.memberShareText(member, ideasOnly = false))
        val updates = links(full)
        val ideas = links(assertNotNull(plan.memberShareText(member, ideasOnly = true)))
        assertEquals(plan.remainingIdeasFor(member).map { it.title }, ideas.map { it.task })
        assertTrue(ideas.all { it.routineIdeaKind != null && it.reminderDate == null && it.reminderAt == null })
        assertEquals(listOf(active.title) + ideas.map { it.task }, updates.map { it.task })
        assertEquals(active.shareableSchedule(), updates.first().schedule)
        assertTrue(updates.all { it.person == member.name && plan.isOwnUpdate(it) })
        assertNull(readUpdate(full))
        assertNull(plan.memberShareText(self, ideasOnly = false))
        assertFalse(full.contains("Instructions on file"))
    }

    @Test fun recurringShareKeepsWeekdaysAndTimesAndRecognizesAnotherOccurrence() {
        val day = shiftDay(today(), 1)
        val source = routine(Kind.WATER).copy(start = day, days = setOf(weekday(day)),
            times = listOf(480, 900), end = shiftDay(day, 21))
        val plan = Plan(people = listOf(self), routines = listOf(source))
        val occurrences = dueForDay(plan, day)
        val first = plan.shareOccurrence(occurrences.first()).copy(senderId = self.id)
        val parsed = assertNotNull(readFamilyLink(familyUpdateLink(first)))
        val receiver = AppSession(PreviewDevice())
        receiver.update(Plan(people = listOf(self.copy(id = "other-profile"))))
        val imported = assertNotNull(receiver.acceptReminder(parsed, repeatSchedule = true))
        assertEquals(source.days, imported.days)
        assertEquals(source.times, imported.times)
        assertEquals(source.end, imported.end)
        val second = plan.shareOccurrence(occurrences.last()).copy(senderId = self.id)
        assertEquals(imported, receiver.acceptReminder(second))
        assertEquals(1, receiver.plan.routines.size)
        val invalid = first.copy(schedule = first.schedule!!.copy(days = setOf(9)))
        assertNull(readFamilyLink(familyUpdateLink(invalid)))
    }

    @Test fun linkedUpdatesRequireExplicitSaveAndReopeningDoesNotDuplicate() {
        val session=AppSession(PreviewDevice())
        val update=FamilyUpdate(id="event",person="Jibin",task="Water",kind="Water",whenText="9:00 AM",status="Plan only",sharedAt=1)
        val link=com.personalhealth.core.sharing.familyUpdateLink(update)
        session.openFamilyLink(link)
        assertTrue(session.plan.inbox.isEmpty())
        assertEquals(update,session.incomingUpdate)
        session.update(Plan(people=listOf(self)))
        assertTrue(session.saveUpdate(update))
        assertTrue(session.saveUpdate(update))
        assertEquals(listOf(update),session.plan.inbox)
        assertTrue(session.plan.routines.isEmpty())
    }

    @Test fun preExamAlarmExpiresAtTheStartAndCannotReopenAfterCompletion() {
        val session = AppSession(PreviewDevice())
        val start = timeOn(today(), minuteAt(nowMs())) + 10 * 60_000
        fun exam(at: Long) = routine(Kind.EXAM).copy(start = today(at), times = listOf(minuteAt(at)),
            days = emptySet(), ring = true, studyReminders = StudyReminders(0, minutesBefore = 10))
        val planned = exam(start)
        session.update(Plan(people = listOf(self), routines = listOf(planned)))
        val due = dueForDay(session.plan, planned.start).single()
        val before = due.advanceNotices(kotlinx.datetime.TimeZone.currentSystemDefault()).single()
        assertTrue(session.delivery(before.key, before.at)!!.ring)
        assertTrue(session.isCurrentAlarm(before.key, before.at))
        session.presentAlarm(before.key)
        assertEquals(before.key, session.alarmKey)
        session.handleAlarm(before.key, "edit")
        assertEquals(due.key to "edit", session.alarmRoute)
        session.record(due, nowMs(), self.id, "", null, "")
        session.earlyMark?.let(session::confirmEarlyMark)
        assertNull(session.delivery(before.key, before.at))
        val inProgress = exam(start - 15 * 60_000)
        session.update(Plan(people = listOf(self), routines = listOf(inProgress)))
        val current = dueForDay(session.plan, inProgress.start).single()
        val late = current.advanceNotices(kotlinx.datetime.TimeZone.currentSystemDefault()).single()
        assertNull(session.delivery(late.key, late.at))
        assertFalse(session.isCurrentAlarm(late.key, late.at))
        assertFalse(session.isCurrentAlarm(current.key, current.millis))
        assertTrue(session.delivery(current.key, current.millis)!!.silent)
    }

    @Test fun advanceNotificationOpensTheMatchingEventAndRejectsReplacedAlerts() {
        val device = PreviewDevice()
        val session = AppSession(device)
        val exam = routine(Kind.EXAM).copy(start = shiftDay(today(), 3), days = emptySet(), studyReminders = StudyReminders())
        session.update(Plan(people = listOf(self), routines = listOf(exam)))
        val lead = com.personalhealth.core.notifications.upcomingAlerts(session.plan, nowMs()).first()
        assertTrue(session.matchesOccurrence(lead.key, lead.whenMs))
        session.notificationAction(lead.key, "done")
        assertTrue(session.plan.records.isEmpty())
        session.notificationAction(lead.key, "review")
        assertEquals(occurrenceKey(exam.id, exam.start, 720) to "edit", session.alarmRoute)
        session.alarmRoute = null
        session.save(exam.copy(studyReminders = StudyReminders(1, 1140)))
        session.notificationAction(lead.key, "review")
        assertNull(session.alarmRoute)
        assertFalse(session.matchesOccurrence(lead.key, lead.whenMs))
        val restored = AppSession(device)
        assertEquals(1140, restored.plan.routines.single().studyReminders?.advanceMinute)
        assertFalse(restored.waitingForDelivery(lead.key, lead.whenMs))
    }

    @Test fun earlyMarksRequireAnExplicitConfirmationAndPreserveTheForm() {
        val s = AppSession(PreviewDevice())
        val tomorrow = shiftDay(today(), 1)
        val water = routine(Kind.WATER).copy(start = tomorrow, times = listOf(600, 720))
        s.update(Plan(people = listOf(self), routines = listOf(water)))
        val first = dueForDay(s.plan, tomorrow).first()
        val now = nowMs()
        assertFalse(s.record(first, now, self.id, "With lunch", 180.0, "mL"))
        s.cancelEarlyMark()
        assertNull(s.earlyMark)
        assertTrue(s.plan.records.isEmpty())
        assertFalse(s.record(first, now, self.id, "With lunch", 180.0, "mL"))
        val mark = assertNotNull(s.earlyMark)
        assertTrue(s.confirmEarlyMark(mark))
        assertFalse(s.confirmEarlyMark(mark))
        assertEquals(first.key, s.plan.records.single().key)
        assertEquals("With lunch", s.plan.records.single().detail)
        assertEquals(180.0, s.plan.records.single().amount)
        assertEquals(now, s.plan.records.single().at)
    }

    @Test fun skipAffectsOneSlotAndUndoRestoresItsSnooze() {
        val s = AppSession(PreviewDevice())
        val tomorrow = shiftDay(today(), 1)
        val water = routine(Kind.WATER).copy(start = tomorrow, times = listOf(600, 720))
        s.update(Plan(people = listOf(self), routines = listOf(water)))
        val (first, second) = dueForDay(s.plan, tomorrow)
        s.later(first)
        val snoozed = assertNotNull(s.findOpenOccurrence(first.key))
        s.skip(snoozed)
        val mark = assertNotNull(s.earlyMark)
        assertTrue(s.plan.records.isEmpty())
        assertTrue(s.confirmEarlyMark(mark))
        assertEquals(Outcome.SKIPPED,s.plan.records.single().outcome)
        assertNotNull(s.findOpenOccurrence(second.key))
        s.undoSkip()
        assertTrue(s.plan.records.isEmpty())
        assertEquals(snoozed.millis,s.findOpenOccurrence(first.key)?.millis)
        s.skip(snoozed)
        val stale = assertNotNull(s.earlyMark)
        s.save(water.copy(title = "Renamed"))
        assertFalse(s.confirmEarlyMark(stale))
        assertTrue(s.plan.records.isEmpty())
        val overdue = routine(Kind.ACTIVITY).copy(id="past")
        s.save(overdue)
        s.skip(dueForDay(s.plan,past).single())
        assertNull(s.earlyMark)
        assertEquals(Outcome.SKIPPED,s.plan.records.single().outcome)
    }

    @Test fun testAlertsUseNativeScheduleSurviveRestartAndNeverCreateRecords() {
        val phone = PreviewDevice()
        val s = AppSession(phone)
        val real = routine(Kind.WATER)
        val before = Plan(people = listOf(self), routines = listOf(real))
        s.update(before)
        assertTrue(s.startReminderTest(false).contains("Enable notifications"))
        assertTrue(s.startReminderTest(true).contains("Enable ringing"))
        assertEquals(2, phone.accessRequests)
        assertTrue(s.plan.alertTests.isEmpty())
        phone.alertsAllowed = true
        val now = nowMs()
        assertEquals("", s.startReminderTest(false,now))
        val banner = s.plan.alertTests.single()
        s.startReminderTest(true,now)
        val first = s.plan.alertTests.single { it.ring }
        assertTrue(banner.key in phone.scheduled && first.key in phone.scheduled)
        s.startReminderTest(true,now)
        val replacement = s.plan.alertTests.single { it.ring }
        assertNotEquals(first.key,replacement.key)
        assertFalse(s.matchesOccurrence(first.key,first.at))
        assertTrue(first.key in phone.cleared)
        val reopened = AppSession(phone)
        assertTrue(reopened.waitingForDelivery(replacement.key,replacement.at))
        assertTrue(reopened.isCurrentAlarm(replacement.key,replacement.at))
        reopened.presentAlarm(replacement.key)
        assertEquals(replacement.key,reopened.alarmKey)
        reopened.handleAlarm(replacement.key,"stop")
        reopened.notificationAction(banner.key,"dismissTest")
        reopened.notificationAction(first.key,"done")
        assertNull(reopened.alarmKey)
        assertEquals(before,reopened.plan)
        assertTrue(replacement.key in phone.cleared && banner.key in phone.cleared)
    }

    @Test fun everyRoutineTypePersistsAndOnlyCareUsesClinicalRules() {
        val phone = PreviewDevice()
        val plan = Plan(people = listOf(self), routines = Kind.entries.map { routine(it).copy(id=it.name,person=self.id) })
        assertTrue(AppSession(phone).update(plan))
        assertEquals(plan,AppSession(phone).plan)
        assertEquals(setOf(Kind.VISIT, Kind.VACCINE, Kind.DOSE),Kind.entries.filter { it.clinical }.toSet())
        phone.value = """{"version":1,"routines":[{"id":"old","title":"Walk","kind":"ACTIVITY","person":"self","owner":"self","start":"2026-01-01","times":[480]}]}"""
        assertEquals(Kind.ACTIVITY,AppSession(phone).plan.routines.single().kind)
        assertTrue(AppSession(phone).plan.alertTests.isEmpty())
    }

    @Test fun ringingBreaksCanBeStoppedTakenAndSwitchedWithoutMovingTheSessionEnd() {
        val phone = PreviewDevice()
        val session = AppSession(phone)
        val now = nowMs()
        val work = WorkBreak(everyMinutes=20, lengthHours=2, ring=true).startAt(now - 1_201_000L)
        session.update(Plan(people=listOf(self), workBreak=work, prefs=Prefs(quiet=false)))
        val at = work.times().first()
        val key = work.keyAt(at)
        assertTrue(session.plan.workAlerts(now).all { it.ring })
        assertEquals(work, AppSession(phone).plan.workBreak)
        session.presentAlarm(key)
        assertEquals(key, session.alarmKey)
        session.handleAlarm(key, "stop")
        assertNull(session.alarmKey)
        assertEquals(work, session.plan.workBreak)
        session.presentAlarm(key)
        session.update(session.plan.copy(workBreak=work.copy(ring=false)))
        assertNull(session.alarmKey)
        assertFalse(session.waitingForDelivery(key, at))
        session.handleAlarm(key, "endWork")
        assertEquals(work.anchor, session.plan.workBreak.anchor)
        session.update(session.plan.copy(workBreak=work))
        session.presentAlarm(key)
        session.handleAlarm(key, "breakTaken")
        assertNull(session.alarmKey)
        assertTrue(session.plan.workBreak.anchor >= now)
        assertEquals(work.endsAt, session.plan.workBreak.endsAt)
        assertTrue(session.plan.records.isEmpty())
        assertFalse(session.isCurrentAlarm(key, at))
    }

    @Test fun finalBreakRingsAfterTheSessionEndsAndOldSessionsCannotRing() {
        val session = AppSession(PreviewDevice())
        val work = WorkBreak(lengthHours=2, ring=true).startAt(nowMs() - 7_201_000)
        session.update(Plan(workBreak=work, prefs=Prefs(quiet=false)))
        val key = work.keyAt(work.endsAt)
        assertEquals("workEnd", session.workAlarm(key)?.category)
        session.presentAlarm(key)
        assertEquals(key, session.alarmKey)
        session.handleAlarm(key, "stop")
        assertNull(session.alarmKey)
        val expired = work.startAt(work.anchor - 240_000)
        session.update(session.plan.copy(workBreak=expired))
        assertFalse(session.waitingForDelivery(expired.keyAt(expired.endsAt), expired.endsAt))
        session.presentAlarm(key)
        assertNull(session.alarmKey)
    }

    @Test fun workSessionSurvivesRestartAndIgnoresOldNotificationActions() {
        val phone=PreviewDevice()
        val now=nowMs()
        val work=WorkBreak(everyMinutes=60).startAt(now-3_700_000L)
        val session=AppSession(phone)
        session.update(Plan(people=listOf(self),workBreak=work,prefs=Prefs(quiet=false)))
        val restored=AppSession(phone)
        assertEquals(work,restored.plan.workBreak)
        val first=work.times().first()
        val key=work.keyAt(first)
        assertTrue(restored.waitingForDelivery(key,first))
        restored.notificationAction(key,"review")
        assertTrue(restored.showWorkBreak)
        restored.notificationAction(key,"breakTaken")
        val next=restored.plan.workBreak
        assertTrue(next.anchor>=now)
        assertEquals(work.endsAt,next.endsAt)
        restored.notificationAction(key,"endWork")
        assertEquals(next,restored.plan.workBreak)
        assertFalse(restored.matchesOccurrence(key,first))
        assertTrue(key in phone.cleared)
        session.reload()
        assertEquals(next,session.plan.workBreak)
        val another=work.startAt(work.anchor-1000)
        session.update(session.plan.copy(workBreak=another))
        session.notificationAction(another.keyAt(another.times().first()),"endWork")
        assertFalse(session.plan.workBreak.activeAt(nowMs()))
        assertEquals("[]",phone.scheduled)
    }

    @Test fun falseAlarmAndSnoozeKeepTomorrowAndNeverMarkWaterDrunk() {
        val phone=PreviewDevice()
        val session=AppSession(phone)
        val water=routine(Kind.WATER).copy(ring=true, days=(1..7).toSet())
        session.update(Plan(people=listOf(self),routines=listOf(water)))
        val key=occurrenceKey(water.id,past,720)
        session.presentAlarm(key)
        assertEquals(key,session.alarmKey)
        session.handleAlarm(key,"stop")
        assertNull(session.alarmKey)
        assertTrue(key in phone.cleared)
        assertTrue(session.plan.records.isEmpty())
        assertEquals(listOf(water),session.plan.routines)
        session.presentAlarm(key)
        session.handleAlarm(key,"later")
        assertNull(session.alarmKey)
        assertTrue((session.plan.snoozes[key] ?: 0L) > nowMs())
        assertEquals(listOf(water),session.plan.routines)
        assertFalse(session.isCurrentAlarm(key,timeOn(past,720)))
    }

    @Test fun refreshingAtDeliveryTimePreservesOnlyAnEligibleAlarm() {
        val phone=PreviewDevice()
        val session=AppSession(phone)
        val routine=routine(Kind.WATER).copy(ring=true)
        session.update(Plan(people=listOf(self),routines=listOf(routine)))
        val key=occurrenceKey(routine.id,past,720)
        val at=timeOn(past,720)
        assertTrue(session.waitingForDelivery(key,at))
        assertFalse(session.waitingForDelivery(key,at+60000))
        session.update(session.plan.copy(pausedDays=setOf(past)))
        assertFalse(session.waitingForDelivery(key,at))
    }

    @Test fun removingARingingRoutinePreservesItsHistoryAndBlocksStaleActions() {
        val phone=PreviewDevice()
        val session=AppSession(phone)
        val routine=routine(Kind.MEAL).copy(ring=true,days=(1..7).toSet(),start=shiftDay(past,-1))
        session.update(Plan(people=listOf(self),routines=listOf(routine)))
        session.notificationAction(occurrenceKey(routine.id,routine.start,720),"done")
        val key=occurrenceKey(routine.id,past,720)
        session.handleAlarm(key,"remove")
        assertEquals(key to "remove",session.alarmRoute)
        assertFalse(session.plan.routines.single().archived)
        session.save(routine.copy(archived=true))
        session.presentAlarm(key)
        session.notificationAction(key,"done")
        assertNull(session.alarmKey)
        assertEquals(1,session.plan.records.size)
        assertEquals("[]",phone.scheduled)
    }
    @Test fun duplicateNotificationActionPersistsOnlyOneLogAcrossProcessRestart() {
        val phone=PreviewDevice()
        val r=routine(Kind.MEAL)
        val first=AppSession(phone)
        first.update(Plan(people=listOf(self,child),routines=listOf(r)))
        val key=occurrenceKey(r.id,past,720)
        first.notificationAction(key,"done")
        val relaunched=AppSession(phone)
        relaunched.notificationAction(key,"done")
        assertEquals(1,relaunched.plan.records.size)
        assertEquals(Outcome.DONE,relaunched.plan.records.single().outcome)
        assertFalse(relaunched.alerts)
    }
    @Test fun clinicalNotificationRequiresForegroundConfirmation() {
        val phone=PreviewDevice()
        val session=AppSession(phone)
        val r=routine(Kind.DOSE)
        session.update(Plan(people=listOf(self,child),routines=listOf(r)))
        session.notificationAction(occurrenceKey(r.id,past,720),"done")
        assertTrue(session.plan.records.isEmpty())
        assertEquals(child.id,session.toReview?.routine?.person)
    }
    @Test fun persistenceFailureKeepsTheLastSavedState() {
        val phone=PreviewDevice()
        val session=AppSession(phone)
        val before=Plan(people=listOf(self))
        assertTrue(session.update(before))
        val disk=phone.value
        phone.writable=false
        assertFalse(session.update(Plan()))
        assertEquals(disk,phone.value)
        assertEquals(before,session.plan)
    }
    @Test fun staleDeliveryAfterArchivingIsIgnored() {
        val s=AppSession(PreviewDevice())
        val r=routine(Kind.MEAL)
        s.update(Plan(people=listOf(self),routines=listOf(r.copy(archived=true))))
        s.notificationAction(occurrenceKey(r.id,past,720),"done")
        assertTrue(s.plan.records.isEmpty())
    }
}
