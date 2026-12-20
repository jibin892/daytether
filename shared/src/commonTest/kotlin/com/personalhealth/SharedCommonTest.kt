package com.personalhealth

import com.personalhealth.core.model.*
import com.personalhealth.core.domain.*
import com.personalhealth.core.data.*
import com.personalhealth.core.notifications.*
import com.personalhealth.core.sharing.*
import kotlinx.datetime.TimeZone
import kotlin.test.*

class SharedCommonTest {
    private val zone = TimeZone.UTC
    private val monday = "2026-11-23"
    private val tuesday = shiftDay(monday,1)
    private val me = Person("me","Asha",Role.SELF)
    private val dad = Person("dad","Dev",Role.ADULT)
    private val child = Person("child","Mia",Role.CHILD)
    private val sibling = Person("other","Noah",Role.CHILD)
    private val lunch = Routine("lunch","Lunch",Kind.MEAL,me.id,me.id,monday,listOf(780),(1..7).toSet())
    private fun plan(r:Routine=lunch) = Plan(people=listOf(me,dad,child,sibling),routines=listOf(r))
    private fun at(day:String,minute:Int) = timeOn(day,minute,zone)

    @Test fun scheduledBreakTimesStayIndependentWhenOneIsSkipped() {
        val breaks = lunch.copy(id = "eyes", kind = Kind.EYE_BREAK, title = "Eye break",
            times = listOf(600, 660), days = (1..5).toSet(), workBreakSlot = true)
        val p = plan(breaks)
        val rows = dueForDay(p, monday, zone)
        assertEquals(listOf(at(monday, 600), at(monday, 660)), rows.map { it.millis })
        val first = rows.first()
        val changed = p.record(first, Outcome.SKIPPED, first.millis, first.millis, me.id)
        assertEquals(rows.last().key, changed.upcomingRoutines(at(monday, 580), zone = zone).first().key)
        assertEquals(2, dueForDay(changed, tuesday, zone).size)
        assertTrue(dueForDay(changed, shiftDay(monday, 5), zone).isEmpty())
    }

    @Test fun setupBreakAndActionLabelsHaveLocalCopyAndKeepPlaceholders() {
        val keys = listOf("A day with Daytether", "Check in with Mum", "Open %s", "Skip",
            "More options for %s", "First break at %s", "All breaks fall in quiet hours.",
            "When should we remind you?", "At set times", "During work", "Add another time",
            "Choose a date", "Check this reminder", "Nice work — %s is done.")
        for (language in AppLanguage.entries) for (key in keys) {
            val result = localizedCopy(key, language)
            if (language == AppLanguage.ENGLISH) assertEquals(key, result)
            else assertNotEquals(key, result, "$language: $key")
            assertEquals(key.split("%s").size, result.split("%s").size)
        }
    }

    @Test fun beforeAndAfterAlertsBelongToOneOccurrenceAcrossMidnight() {
        val routine = lunch.copy(times = listOf(1430), days = emptySet(), ring = true,
            reminderTiming = ReminderTiming(false, listOf(ReminderOffset(true, 15), ReminderOffset(false, 30),
                ReminderOffset(true, 1, true, 1080), ReminderOffset(false, 2, true, 540))))
        val p = plan(routine).copy(prefs = Prefs(quiet = false))
        val due = dueForDay(p, monday, zone).single()
        val alerts = upcomingAlerts(p, at(shiftDay(monday,-1), 500), zone = zone)
        assertEquals(listOf(at(shiftDay(monday,-1),1080), at(monday,1415), at(tuesday,20), at(shiftDay(tuesday,1),540)), alerts.map { it.whenMs })
        assertTrue(alerts.all { it.ring && offsetOccurrence(it.key) == due.key })
        assertEquals(alerts[2].key, advanceNoticesForDay(p, tuesday, zone).single().key)
        assertEquals(alerts.takeLast(2), upcomingAlerts(p, at(tuesday,0), zone = zone))
        for (result in Outcome.entries) {
            val recorded = p.record(due, result, due.millis, due.millis, me.id)
            assertTrue(upcomingAlerts(recorded, due.millis, zone = zone).isEmpty())
            assertTrue(advanceNoticesForDay(recorded, tuesday, zone).isEmpty())
        }
        assertFalse(upcomingAlerts(p.copy(prefs = Prefs()), due.millis, zone = zone).any { it.key == alerts[2].key })
        assertFalse(upcomingAlerts(p.copy(pausedDays = setOf(tuesday)), due.millis, zone = zone).any { it.key == alerts[2].key })
    }

    @Test fun privateModeKeepsReminderNamesOnRingingAlerts() {
        val routine = lunch.copy(title = "Take my vitamin", ring = true, days = emptySet())
        val privatePlan = plan(routine).copy(prefs = Prefs(privateAlerts = true))
        val dueAt = at(monday, 780)
        val ringing = upcomingAlerts(privatePlan, at(monday, 700), zone = zone).first { it.whenMs == dueAt }
        assertEquals("Take my vitamin", ringing.title)
        assertEquals("Open your plan to see this reminder.", ringing.body)

        val notification = upcomingAlerts(privatePlan.copy(routines = listOf(routine.copy(ring = false))),
            at(monday, 700), zone = zone).first { it.whenMs == dueAt }
        assertEquals("Daytether", notification.title)
    }

    @Test fun privateModeKeepsWorkBreakNameOnRingingAlarm() {
        val start = at(monday, 540)
        val work = WorkBreak(BreakPrompt.EYES, everyMinutes = 120, lengthHours = 4, ring = true).startAt(start)
        val p = Plan(people = listOf(me), workBreak = work, prefs = Prefs(privateAlerts = true))
        val ringing = upcomingAlerts(p, start, zone = zone).first()
        assertEquals(work.prompt.label, ringing.title)
        assertEquals("Time for a work break.", ringing.body)
    }

    @Test fun calendarRemindersKeepLocalClockAcrossDaylightSavingAndDeduplicate() {
        val tz = TimeZone.of("America/New_York")
        val date = "2026-03-08"
        val r = lunch.copy(start = date, times = listOf(600), days = emptySet(), zone = tz.id,
            reminderTiming = ReminderTiming(offsets = listOf(ReminderOffset(true, 1, true), ReminderOffset(true, 1, true, 600),
                ReminderOffset(true, 1440), ReminderOffset(false, 0, true, 645))))
        val p = plan(r).copy(prefs = Prefs(quiet = false))
        val dayBefore = shiftDay(date,-1)
        val alerts = upcomingAlerts(p, timeOn(dayBefore,0,tz), zone = zone)
        assertEquals(listOf(timeOn(dayBefore,540,tz), timeOn(dayBefore,600,tz), timeOn(date,600,tz), timeOn(date,645,tz)), alerts.map { it.whenMs })
    }

    @Test fun examExtraRemindersRespectQuietExamDeliveryAndLegacyLeads() {
        val r = lunch.copy(kind = Kind.EXAM, days = emptySet(), ring = true, studyReminders = StudyReminders(1,1080,15,true),
            reminderTiming = ReminderTiming(offsets = listOf(ReminderOffset(true,15), ReminderOffset(true,1,true,1080), ReminderOffset(false,15))))
        val alerts = upcomingAlerts(plan(r), at(shiftDay(monday,-1), 500), zone = zone)
        assertEquals(4, alerts.size)
        assertEquals(at(monday,765), alerts.single { it.ring }.whenMs)
        assertTrue(alerts.takeLast(2).all { it.silent && !it.ring })
    }

    @Test fun priorityChangesOnlyTheHomeHighlightWithinTimeGroups() {
        fun due(id:String, minute:Int, priority:RoutinePriority, end:Int?=null):Due {
            val routine = lunch.copy(id=id, times=listOf(minute), priority=priority, windowEnd=end,
                timing=if(end==null) Timing.FIXED else Timing.WINDOW)
            return Due(routine,monday,minute,at(monday,minute))
        }
        val now=at(monday,600)
        val usual=due("water",650,RoutinePriority.NORMAL)
        val high=due("exam",720,RoutinePriority.HIGH)
        val openWindow=due("window",590,RoutinePriority.LOW,610)
        val imminent=due("departure",605,RoutinePriority.NORMAL)
        fun pick(vararg values:Due) = todayHighlight(values.sortedBy { it.millis },null,emptyList(),now,true,zone)?.due
        assertEquals(high,pick(usual,high))
        assertEquals(imminent,pick(usual,imminent,high))
        assertEquals(openWindow,pick(openWindow,imminent,high))
        assertEquals(usual,todayHighlight(listOf(usual,high),null,emptyList(),now,false,zone)?.due)
        assertTrue(workBreakLeadsToday(RoutinePriority.HIGH, at(monday,660), TodayHighlight(usual), now,zone))
        assertFalse(workBreakLeadsToday(RoutinePriority.HIGH, at(monday,660), TodayHighlight(imminent), now,zone))
        assertFalse(workBreakLeadsToday(RoutinePriority.HIGH, null, TodayHighlight(usual), now,zone))
        val notice=AdvanceNotice(usual,at(monday,601),"notice")
        assertEquals(notice,todayHighlight(listOf(high),null,listOf(notice),now,true,zone)?.notice)
        assertEquals(high,todayHighlight(listOf(high),null,listOf(notice.copy(at=at(monday,640))),now,true,zone)?.due)
    }

    @Test fun priorityOverridesRoundTripAndOlderPlansUseNormalPriority() {
        var raw:String? = """{"routines":[{"id":"lunch","title":"Lunch","kind":"MEAL","person":"me","owner":"me","start":"2026-11-23","times":[480,780]}]}"""
        val store=PlanStorage(object:LocalStorage {
            override fun load()=raw
            override fun save(value:String){raw=value}
        })
        val old=store.read().routines.single()
        assertEquals(RoutinePriority.NORMAL,old.priority)
        assertTrue(old.reminderPriorities.isEmpty())
        val edited=old.copy(priority=RoutinePriority.LOW,reminderPriorities=mapOf(780 to RoutinePriority.HIGH))
        store.write(plan(edited))
        val stored=store.read()
        val dues=dueForDay(stored,monday,zone)
        assertEquals(listOf(RoutinePriority.LOW,RoutinePriority.HIGH),dues.map { it.priority })
        assertEquals(dues.last(),todayHighlight(dues,null,emptyList(),at(monday,451),true,zone)?.due)
        val other=edited.copy(id="other",priority=RoutinePriority.NORMAL,reminderPriorities=emptyMap())
        val tied=stored.copy(routines=listOf(other,edited))
        assertEquals(edited.id,tied.upcomingRoutines(at(monday,779),1,zone,prioritizeTies=true).single().routine.id)
    }

    @Test fun routineDefaultsRoundTripWithoutChangingExistingRoutines() {
        var json = """{"prefs":{"quietStart":1260}}"""
        val store = PlanStorage(object : LocalStorage {
            override fun load() = json
            override fun save(value: String) { json = value }
        })
        val previous = store.read()
        assertEquals(RoutineDefaults(), previous.prefs.routineDefaults)
        assertTrue(DefaultAlert.BY_ROUTINE.rings(Kind.WAKE))
        assertFalse(DefaultAlert.BY_ROUTINE.rings(Kind.EXAM))
        val defaults = RoutineDefaults(DefaultAlert.OFF, DefaultRepeat.WEEKENDS, RoutinePriority.HIGH,
            mapOf(RoutineTimeSlot.BREAKFAST to 585, RoutineTimeSlot.WATER to 655, RoutineTimeSlot.BED to -20))
        store.write(previous.copy(routines = listOf(lunch), prefs = previous.prefs.copy(routineDefaults = defaults)))
        val saved = store.read()
        assertEquals(defaults, saved.prefs.routineDefaults)
        assertEquals(lunch, saved.routines.single())
        assertEquals(585, defaults.mealMinute(MealOccasion.BREAKFAST))
        assertEquals(655, defaults.mealMinute(MealOccasion.DRINK))
        assertEquals(655, defaults.minute(Kind.WATER))
        assertEquals(Kind.SLEEP.minute, defaults.minute(Kind.SLEEP))
        assertEquals(Kind.EXAM.minute, defaults.minute(Kind.EXAM))
        assertNull(defaults.mealMinute(MealOccasion.AFTER_TRAINING))
    }

    @Test fun familyProfilesRoundTripAndOldMembersCanAddDetailsLater() {
        var saved = """{"people":[{"id":"child","name":"Mia","role":"CHILD"}]}"""
        val store = PlanStorage(object : LocalStorage {
            override fun load() = saved
            override fun save(value: String) { saved = value }
        })
        val old = store.read()
        assertEquals(child, old.people.single())
        assertTrue(child.routineIdeas().isEmpty())
        val mia = child.copy(childStage = ChildStage.SCHOOL, activity = "Violin practice",
            lifestyle = Lifestyle(setOf(DailyRole.STUDENT, DailyRole.TRAINING), StudyLevel.CLASS_10))
        val baby = sibling.copy(childStage = ChildStage.BABY)
        store.write(old.copy(people = listOf(mia, baby)))
        assertEquals(listOf(mia, baby), store.read().people)
        assertEquals("School-age · Class 10 · Training · Violin practice", mia.dailyDetails())
        val ideas = mia.routineIdeas()
        assertTrue(RoutineStarter(Kind.HOBBY, "Violin practice") in ideas)
        assertTrue(RoutineStarter(Kind.EXAM, "Board exam") in ideas)
        assertTrue(RoutineStarter(Kind.SPORT, "Sports practice") in ideas)
        assertFalse(ideas.any { it.kind == Kind.DIET })
        assertEquals(listOf("Feeding time", "Nap time", "Playtime"), baby.routineIdeas().map { it.title })
        assertTrue(baby.copy(childStage = ChildStage.PRESCHOOL).routineIdeas().any { it.title == "Story time" })
        assertEquals(dad.routineIdeas(), emptyList())
        assertTrue(dad.copy(lifestyle = Lifestyle(setOf(DailyRole.WORK), work = WorkPattern.SHIFT))
            .routineIdeas().any { it.title == "Pack a shift meal" })
    }

    @Test fun homeFindsFutureWindowsDistantEventsAndSnoozesWithoutDependingOnAlerts() {
        val day = shiftDay(monday, 50)
        val walk = lunch.copy(id = "walk", start = tuesday, days = emptySet(), timing = Timing.WINDOW,
            times = listOf(540), windowEnd = 600, alert = false, zone = "UTC")
        val trip = walk.copy(id = "trip", start = day, timing = Timing.FIXED, windowEnd = null)
        val water = lunch.copy(id = "water", days = emptySet(), zone = "UTC")
        val base = plan().copy(routines = listOf(trip, water, walk))
        val original = dueForDay(base, monday, zone).single()
        val moved = base.snooze(original, at(tuesday, 550), at(monday, 700))
        val future = moved.upcomingRoutines(at(tuesday, 0), zone = zone)
        assertEquals(listOf("walk", "water", "trip"), future.map { it.routine.id })
        assertEquals(at(tuesday, 600), future.first().windowClosesAt(zone))
        val recorded = moved.record(future.first(), Outcome.DONE, at(monday, 701), at(monday, 701), me.id)
        assertEquals(future.drop(1), recorded.upcomingRoutines(at(tuesday, 0), zone = zone))
    }

    @Test fun appReopensStayWithMyBedtimeAcrossMidnightUntilWakeUp() {
        val bed = lunch.copy(id = "bed", kind = Kind.SLEEP, times = listOf(1320), zone = "UTC")
        val wake = lunch.copy(id = "wake", kind = Kind.WAKE, times = listOf(420), zone = "UTC")
        val personal = plan().copy(routines = listOf(bed, wake, bed.copy(id = "child-bed", person = child.id)))
        assertSame(personal, personal.noteBedtimeOpen(at(monday, 1300), zone))
        val first = personal.noteBedtimeOpen(at(monday, 1360), zone)
        val active = first.noteBedtimeOpen(at(tuesday, 15), zone)
        assertSame(active, active.noteBedtimeOpen(at(tuesday, 15) + 1200, zone))
        assertSame(active, active.noteBedtimeOpen(at(tuesday, 420), zone))
        assertEquals(at(tuesday, 15), active.bedtimeActivity.values.single().lastOpen)
        assertTrue(active.sleepPeriods(child.id).isEmpty())
        val morning = dueForDay(active, tuesday, zone).first { it.routine.id == "wake" }
        val awake = active.record(morning, Outcome.DONE, at(tuesday, 350), at(tuesday, 350), me.id)
        assertSame(awake, awake.noteBedtimeOpen(at(tuesday, 355), zone))
        val observed = awake.sleepPeriods(me.id).single()
        assertNull(observed.bedtime)
        assertEquals(at(tuesday, 350), observed.wake)
        val night = dueForDay(active, monday, zone).single { it.routine.id == "bed" }
        val logged = awake.record(night, Outcome.DONE, at(monday, 1325), at(tuesday, 420), me.id, bedtimeLogged = true)
        assertEquals(at(monday, 1325), logged.sleepPeriods(me.id).single().bedtime)
        assertEquals(at(tuesday, 15), logged.sleepPeriods(me.id).single().activity?.lastOpen)
        val disabled = personal.copy(prefs = personal.prefs.copy(noteBedtimeOpens = false))
        assertSame(disabled, disabled.noteBedtimeOpen(at(monday, 1360), zone))
        val skipped = personal.record(night, Outcome.SKIPPED, at(monday, 1300), at(monday, 1300), me.id)
        assertSame(skipped, skipped.noteBedtimeOpen(at(monday, 1360), zone))
    }

    @Test fun studentDeadlinesHaveIndependentAdvanceAndEventDeliveries() {
        val exam = lunch.copy(kind = Kind.EXAM, title = "Algebra final", start = tuesday, times = listOf(15),
            days = emptySet(), zone = "UTC", ring = true, studyReminders = StudyReminders(1, 1080, 30))
        val saved = plan().copy(routines = emptyList(), pausedDays = setOf(monday, tuesday),
            prefs = Prefs(privateAlerts = true)).saveRoutine(exam, 0)
        val notices = upcomingAlerts(saved, at(monday, 1), zone = zone)
        assertEquals(listOf(at(monday, 1080), at(monday, 1425), at(tuesday, 15)), notices.map { it.whenMs })
        assertEquals(listOf(false, true, false), notices.map { it.ring })
        assertEquals(listOf(false, false, true), notices.map { it.silent })
        assertEquals(notices.last().whenMs, notices[1].ringUntil)
        assertEquals(3, notices.distinctBy { it.key }.size)
        assertTrue(notices.all { it.category == "review" && !it.body.contains("Algebra") })
        assertEquals("Algebra final", notices.single { it.ring }.title)
        assertTrue(notices.filterNot { it.ring }.all { !it.title.contains("Algebra") })
        val noEvent = exam.copy(studyReminders = StudyReminders(1, 1425, 30, false))
        assertEquals(1, upcomingAlerts(plan(noEvent), at(monday, 1), zone = zone).size)
        assertTrue(upcomingAlerts(plan(noEvent), at(monday, 1425), zone = zone).isEmpty())
        assertTrue(upcomingAlerts(plan(exam.copy(alert = false)), at(monday, 1), zone = zone).isEmpty())
        val due = dueForDay(saved, tuesday, zone).single()
        val submitted = saved.record(due, Outcome.DONE, at(monday, 5), at(monday, 5), me.id)
        assertTrue(upcomingAlerts(submitted, at(monday, 5), zone = zone).isEmpty())
        val legacyAlarm = exam.copy(studyReminders = StudyReminders(daysBefore = 0))
        val migrated = upcomingAlerts(plan(legacyAlarm), at(monday, 1), zone = zone)
        assertEquals(listOf(at(monday, 1425), at(tuesday, 15)), migrated.map { it.whenMs })
        assertEquals(listOf(true, false), migrated.map { it.ring })
        assertTrue(upcomingAlerts(plan(legacyAlarm), at(tuesday, 10), zone = zone).single().silent)
        val assignment = upcomingAlerts(plan(exam.copy(kind = Kind.ASSIGNMENT)), at(monday, 1), zone = zone)
        assertEquals(listOf(false, false, true), assignment.map { it.ring })
    }

    @Test fun schoolTimesUseTheEventZoneAcrossDaylightSavingAndReserveDistantDates() {
        val originalZone = TimeZone.of("America/New_York")
        val exam = lunch.copy(kind = Kind.ASSIGNMENT, start = "2027-03-14", days = emptySet(), times = listOf(540),
            zone = originalZone.id, studyReminders = StudyReminders(1, 540))
        val notices = upcomingAlerts(plan(exam), at(monday, 0), zone = zone)
        assertEquals(2, notices.size)
        assertEquals(timeOn("2027-03-13", 540, originalZone), notices.first().whenMs)
        assertEquals(23 * 3600_000L, notices.last().whenMs - notices.first().whenMs)
        val busy = plan(exam).copy(routines = listOf(exam, lunch.copy(id = "water", kind = Kind.WATER,
            times = listOf(480,540,600,660,720,780,840,900,960,1020,1080,1140))))
        val queue = upcomingAlerts(busy, at(monday, 0), zone = zone)
        assertEquals(60, queue.size)
        assertTrue(queue.containsAll(notices))
        assertEquals(12, queue.count { it.whenMs < at(tuesday, 0) })
    }

    @Test fun studentEventsRemainInThePlanWithSilentOrExpiredReminders() {
        for (kind in listOf(Kind.EXAM, Kind.ASSIGNMENT)) {
            val deadline = lunch.copy(kind = kind, days = emptySet(), start = tuesday, zone = "UTC",
                alert = false, studyReminders = StudyReminders(daysBefore = 0, atEvent = false))
            val now = at(monday, 700)
            val silent = plan().saveRoutine(deadline, now)
            assertEquals(listOf(deadline), dueForDay(silent, tuesday, zone).map { it.routine })
            assertTrue(upcomingAlerts(silent, now, zone = zone).isEmpty())
            val expired = deadline.copy(alert = true, studyReminders = StudyReminders(daysBefore = 7, atEvent = false))
            val saved = silent.saveRoutine(expired, now)
            assertEquals(expired, saved.routines.single())
            assertTrue(upcomingAlerts(saved, now, zone = zone).isEmpty())
            val normal = saved.saveRoutine(deadline.copy(alert = true, studyReminders = StudyReminders(daysBefore = 0)), now)
            val alert = upcomingAlerts(normal, now, zone = zone).single()
            assertEquals(at(tuesday, 780), alert.whenMs)
            assertFalse(alert.ring)
        }
    }

    @Test fun dietMealsKeepTheirOwnNamesNotesTimesAndHistory() {
        val meals = listOf(DietMeal("Breakfast", 480, "Plan note A"), DietMeal("Training snack", 960, "Plan note B"))
        val diet = lunch.copy(kind = Kind.DIET, title = "Training days", times = meals.map { it.minute }, days = setOf(1,3,5), dietMeals = meals)
        val saved = plan().copy(routines = emptyList(), prefs = Prefs(privateAlerts = false)).saveRoutine(diet, 0)
        val items = dueForDay(saved, monday, zone)
        assertEquals(meals.map { it.name }, items.map { it.title })
        assertTrue(dueForDay(saved, tuesday, zone).isEmpty())
        val notices = upcomingAlerts(saved, at(monday, 1), zone = zone).take(2)
        assertEquals(meals.map { it.name }, notices.map { it.title })
        assertTrue(notices.last().body.contains("Plan note B"))
        val hidden = upcomingAlerts(saved.copy(prefs = Prefs(privateAlerts = true)), at(monday, 1), zone = zone).take(2)
        assertTrue(hidden.all { !it.body.contains("Plan note") && it.title == "Daytether" })
        val completed = saved.record(items.last(), Outcome.DONE, at(monday, 960), at(monday, 961), me.id)
        val changed = completed.saveRoutine(diet.copy(dietMeals = listOf(meals.first().copy(instructions = "New note")),
            times = listOf(480)), at(monday, 990))
        assertEquals("Training snack", changed.records.single().title)
        assertEquals("Plan note B", changed.records.single().instructions)
        assertTrue(upcomingAlerts(changed, at(monday, 990), zone = zone).none { it.title == "Training snack" })
        assertFailsWith<IllegalArgumentException> { saved.saveRoutine(diet.copy(times = listOf(1)), 0) }
    }

    @Test fun localAdvanceRowsUseScheduledTimesAndKeepPreparationOutOfProgress() {
        val event = lunch.copy(kind = Kind.EXAM, days = emptySet(), start = tuesday, zone = "UTC",
            times = listOf(15), studyReminders = StudyReminders(1, 1080, 30, false))
        val visit = lunch.copy(id = "clinic", kind = Kind.VACCINE, prepareDayBefore = true, days = setOf(2))
        val p = plan().copy(routines = listOf(event, visit))
        val rows = advanceNoticesForDay(p, monday, zone)
        assertEquals(3, rows.size)
        assertEquals(rows.map { it.key }.toSet(), upcomingAlerts(p, at(monday, 0), zone = zone)
            .filter { it.whenMs < at(tuesday, 0) }.map { it.key }.toSet())
        assertEquals(rows.map { it.at }.sorted(), rows.map { it.at })
        assertTrue(dueForDay(p, monday, zone).isEmpty())
        val done = p.record(rows.first { it.due.routine.kind == Kind.EXAM }.due, Outcome.DONE, at(monday, 2), at(monday, 2), me.id)
        assertEquals(listOf(Kind.VACCINE), advanceNoticesForDay(done, monday, zone).map { it.due.routine.kind })
        assertTrue(advanceNoticesForDay(plan(event.copy(alert=false)), monday, zone).isEmpty())
        assertTrue(advanceNoticesForDay(plan(visit.copy(archived=true)), monday, zone).isEmpty())
    }

    @Test fun mealSubstitutesSurviveRelaunchAndDoNotAddExtraReminders() {
        val meal = DietMeal("Rice", 780, "One bowl", MealOccasion.LUNCH, listOf("Millet", "Roti"))
        val drink = DietMeal("Water", 780, occasion = MealOccasion.DRINK)
        val diet = lunch.copy(kind = Kind.DIET, dietMeals = listOf(meal, drink))
        val planned = plan().copy(prefs = Prefs(privateAlerts = true)).saveRoutine(diet, 0)
        val before = at(monday, 700)
        val due = dueForDay(planned, monday, zone).single()
        val public = upcomingAlerts(planned.copy(prefs = Prefs(privateAlerts = false)), before, zone = zone).first()
        assertEquals(due.millis, public.whenMs)
        assertTrue(public.body.contains("Millet or Roti"))
        val privateAlerts = upcomingAlerts(planned, before, zone = zone)
        assertEquals(1, privateAlerts.count { it.whenMs == due.millis })
        assertFalse(encodeAlerts(privateAlerts).contains("Millet"))

        val changed = planned.record(due, Outcome.DONE, due.millis, due.millis, me.id, "Had Roti instead of Rice.")
            .saveRoutine(diet.copy(dietMeals = listOf(meal.copy(substitutes = emptyList()), drink)), due.millis)
        var json: String? = null
        val store = PlanStorage(object : LocalStorage {
            override fun load() = json
            override fun save(value: String) { json = value }
        })
        store.write(planned)
        assertEquals(listOf("Millet", "Roti"), store.read().routines.single().dietMeals.first().substitutes)
        store.write(changed)
        assertEquals("Had Roti instead of Rice.", store.read().records.single().detail)
        assertTrue(store.read().records.single().instructions.contains("Millet or Roti"))
        json = json!!.replace(",\"substitutes\":[]", "")
        assertEquals(changed, store.read())
    }

    @Test fun foodAndDrinksAtTheSameTimeProduceOneOccurrenceWithBothInstructions() {
        val items = listOf(DietMeal("Biriyani", 780, "Packed lunch", MealOccasion.LUNCH),
            DietMeal("Juice", 780, "One glass", MealOccasion.DRINK), DietMeal("Juice", 1170, "", MealOccasion.DRINK))
        val diet = lunch.copy(kind=Kind.DIET, dietMeals=items, times=listOf(780,1170), ring=true)
        val p = plan().copy(routines=emptyList(), prefs=Prefs(privateAlerts=false)).saveRoutine(diet, 0)
        val rows = dueForDay(p,monday,zone)
        assertEquals(listOf("Biriyani + Juice","Juice"), rows.map { it.title })
        val alerts = upcomingAlerts(p, at(monday, 0), zone=zone).take(2)
        assertEquals(rows.map { it.millis }, alerts.map { it.whenMs })
        assertTrue(alerts.all { it.ring })
        assertTrue(alerts.first().body.contains("One glass"))
        val log = p.record(rows.first(), Outcome.DONE, at(monday,781), at(monday,781), me.id).records.single()
        assertTrue(log.instructions.contains("Packed lunch"))
        assertTrue(log.instructions.contains("One glass"))
    }

    @Test fun eveningTintCountsOnlyDuePersonalRoutinesInTheLocalZone() {
        val local = TimeZone.of("Asia/Kolkata")
        val meals = lunch.copy(times = listOf(480, 600, 690, 780, 900, 1380))
        val subject = plan(meals)
        val due = dueForDay(subject, monday, local)
        fun state(p: Plan, minute: Int) = p.dailyTrack(monday, local).at(timeOn(monday, minute, local))
        val first = subject.record(due.first(), Outcome.DONE, due.first().millis, due.first().millis, me.id)
        assertEquals(RoutineTrack.NEUTRAL, state(first, 1199))
        assertEquals(RoutineTrack.LOW_EVENING_PROGRESS, state(first, 1200))
        val beforeLast = first.record(due.last(), Outcome.DONE, due[1].millis, due[1].millis, me.id)
        assertEquals(RoutineTrack.LOW_EVENING_PROGRESS, state(beforeLast, 1200))
        val recovered = first.record(due[1], Outcome.DONE, due[1].millis, due[1].millis, me.id)
        assertEquals(RoutineTrack.NEUTRAL, state(recovered, 1200))
        assertEquals(RoutineTrack.NEUTRAL, state(first.copy(pausedDays=setOf(monday)), 1200))
        assertEquals(RoutineTrack.NEUTRAL, state(plan(meals.copy(times=listOf(1380))), 1200))
        assertEquals(RoutineTrack.NEUTRAL, state(first.copy(routines=listOf(meals.copy(times=meals.times.take(4)))), 1200))
    }

    @Test fun sleepPairsActualTimesAcrossMidnightForTheSamePersonAndReflectsCorrections() {
        val bed = lunch.copy(id="bed",kind=Kind.SLEEP,times=listOf(1320))
        val wake = lunch.copy(id="wake",kind=Kind.WAKE,times=listOf(420))
        val p = plan().copy(routines=listOf(bed,wake))
        val night = dueForDay(p,monday,zone).last()
        val morning = dueForDay(p,tuesday,zone).first()
        val start = at(monday,1350)
        val end = at(tuesday,400)
        val asleep = p.record(night,Outcome.DONE,start,start,me.id,bedtimeLogged=true)
        assertEquals(SleepPeriod(start,null),asleep.sleepPeriods(me.id).single())
        val otherWake = asleep.copy(wakeTimes=mapOf(child.id+"@"+tuesday to end))
        assertNull(otherWake.sleepPeriods(me.id).single().minutes)
        assertEquals(SleepPeriod(null,end),otherWake.sleepPeriods(child.id).single())
        val both = asleep.record(morning,Outcome.DONE,end,end,me.id)
        assertEquals(490L,both.sleepPeriods(me.id).single().minutes)
        assertNull(both.withoutRecord(both.records.last()).sleepPeriods(me.id).single().wake)
        assertTrue(p.record(night,Outcome.DONE,start,start,me.id).sleepPeriods(me.id).isEmpty())
        assertTrue(p.record(night,Outcome.SKIPPED,start,start,me.id,bedtimeLogged=true).sleepPeriods(me.id).isEmpty())
        val late = at(shiftDay(tuesday,2),400)
        assertTrue(asleep.copy(wakeTimes=mapOf(me.id+"@"+today(late) to late)).sleepPeriods(me.id).all { it.minutes==null })
    }

    @Test fun mealRemindersKeepTheirNamesAndIndependentHistory() {
        val routines = listOf("Breakfast" to 480,"Lunch" to 780,"Dinner" to 1140).map { (name,minute) ->
            lunch.copy(id=name,title=name,times=listOf(minute),days=setOf(1,3,5))
        }
        val p = plan().copy(routines=routines,prefs=Prefs(privateAlerts=false))
        val due = dueForDay(p,monday,zone)
        assertEquals(routines.map { it.title },due.map { it.routine.title })
        assertTrue(dueForDay(p,tuesday,zone).isEmpty())
        val recorded = p.record(due.first(),Outcome.DONE,due.first().millis,due.first().millis,me.id,amount=320.0,unit="kcal")
        val alerts = upcomingAlerts(recorded,due.first().millis,zone=zone).filter { it.whenMs <= at(monday,1439) }
        assertEquals(listOf("Lunch","Dinner"),alerts.map { it.title })
        assertEquals("Breakfast",recorded.records.single().title)
    }

    @Test fun quietHoursOverrideIsLocalToWorkSessionAndPausedDaysStillWin() {
        val start = at(monday, 21 * 60)
        val work = WorkBreak(everyMinutes=60, lengthHours=2, ring=true).startAt(start)
        val p = Plan(people=listOf(me), workBreak=work, prefs=Prefs(quiet=true))
        assertTrue(p.workAlerts(start, zone).isEmpty())
        val night = p.copy(workBreak=work.copy(duringQuietHours=true))
        assertEquals(listOf("workBreak","workEnd"), night.workAlerts(start,zone).map { it.category })
        assertTrue(night.workAlerts(start,zone).all { it.ring })
        assertTrue(night.copy(pausedDays=setOf(monday)).workAlerts(start,zone).isEmpty())
    }

    @Test fun usualWorkHoursWaitForMyWakeAndRestartTheIntervalEachWorkday() {
        val bed = lunch.copy(id = "bed", kind = Kind.SLEEP, times = listOf(1320), alert = false)
        val wake = lunch.copy(id = "wake", kind = Kind.WAKE, times = listOf(630))
        val kidWake = wake.copy(id = "school", person = child.id, times = listOf(420))
        val work = WorkBreak(everyMinutes = 60, hours = WorkHours(540, 780, setOf(2, 4)),
            duringQuietHours = true, ring = true).startAt(at(monday, 1000))
        val p = plan().copy(routines = listOf(bed, wake, kidWake), workBreak = work)
        val slots = p.workWindows(at(monday, 1350), zone)
        assertEquals(at(tuesday, 630), slots.first().start)
        assertEquals(at(shiftDay(tuesday, 2), 630), slots[1].start)
        assertEquals(listOf(690, 750).map { at(tuesday, it) },
            p.workAlerts(at(tuesday, 0), zone, daysAhead = 0).map { it.whenMs })
        val actual = p.record(dueForDay(p, tuesday, zone).single { it.routine.id == "wake" }, Outcome.DONE,
            at(tuesday, 555), at(tuesday, 555), me.id)
        assertEquals(at(tuesday, 615), actual.workAlerts(at(tuesday, 555), zone).first().whenMs)
        assertEquals(at(tuesday, 600), p.copy(workBreak = work.copy(followSleep = false)).workAlerts(at(tuesday, 0), zone).first().whenMs)
    }

    @Test fun overnightWorkHonorsBedtimeAndFallbackWakeEvenWithQuietHoursOverridden() {
        val bed = lunch.copy(id = "bed", kind = Kind.SLEEP, times = listOf(1320))
        val work = WorkBreak(everyMinutes = 60, hours = WorkHours(1200, 420, setOf(1)), fallbackWake = 300,
            ring = true, duringQuietHours = true).startAt(at(monday, 1080))
        val p = plan(bed).copy(workBreak = work)
        val times = p.workAlerts(at(monday, 1100), zone, daysAhead = 0)
        assertEquals(listOf(at(monday, 1260), at(tuesday, 360), at(tuesday, 420)), times.map { it.whenMs })
        assertEquals(at(monday, 1320), times.first().ringUntil)
        assertEquals("workEnd", times.last().category)
        assertEquals(emptyList(), p.copy(workBreak = work.copy(skippedShift = monday)).workAlerts(at(tuesday, 0), zone, daysAhead = 0))
        assertEquals(listOf(at(monday, 1260)), p.copy(pausedDays = setOf(tuesday)).workAlerts(at(monday, 1100), zone, daysAhead = 0).map { it.whenMs })
        val manual = p.copy(workBreak = work.copy(hours = null, lengthHours = 12).startAt(at(monday, 1200)))
        assertEquals(times.map { it.whenMs } + at(tuesday, 480), manual.workAlerts(at(monday, 1200), zone).map { it.whenMs })
        val onlyWake = p.copy(routines = listOf(bed.copy(id = "wake", kind = Kind.WAKE, times = listOf(360))))
        assertEquals(at(tuesday, 420), onlyWake.workAlerts(at(tuesday, 0), zone).first().whenMs)
    }

    @Test fun finishingOneShiftKeepsNextWorkdayAndStaleBreaksCannotFireDuringSleep() {
        val local = TimeZone.currentSystemDefault()
        fun localAt(day: String, minute: Int) = timeOn(day, minute, local)
        val work = WorkBreak(everyMinutes = 30, hours = WorkHours(540, 1020, setOf(1, 2)),
            ring = true, duringQuietHours = true).startAt(localAt(monday, 500))
        val bed = lunch.copy(id = "bed", kind = Kind.SLEEP, times = listOf(660))
        val p = plan(bed).copy(workBreak = work)
        val tenThirty = localAt(monday, 630)
        assertNotNull(p.workDelivery(work.keyAt(tenThirty), tenThirty, tenThirty))
        assertNull(p.workDelivery(work.keyAt(tenThirty), tenThirty, localAt(monday, 660)))
        val tenForty = localAt(monday, 640)
        val reanchored = p.copy(workBreak = p.takeWorkBreak(tenForty))
        assertNull(reanchored.workDelivery(work.keyAt(tenThirty), tenThirty))
        val ended = p.copy(workBreak = p.endWorkSession(tenForty))
        assertEquals(tuesday, ended.workWindows(tenForty).first().shiftDay)
        assertEquals(localAt(tuesday, 570), ended.workAlerts(tenForty).first().whenMs)
        val disabled = ended.copy(workBreak = ended.workBreak.end())
        assertTrue(disabled.workAlerts(tenForty).isEmpty())
        assertEquals(work.hours, disabled.workBreak.savedHours)
    }

    @Test fun workBreaksUseElapsedTimeAndStopAtTheEndOfTheSession() {
        val start=at(monday,540)
        val work=WorkBreak().startAt(start)
        val p=Plan(people=listOf(me), workBreak=work, prefs=Prefs(quiet=false,privateAlerts=false))
        val alerts=upcomingAlerts(p,start,zone=zone)
        assertEquals(listOf(660,780,900,1020).map{at(monday,it)},alerts.map{it.whenMs})
        assertEquals(listOf("workBreak","workBreak","workBreak","workEnd"),alerts.map{it.category})
        assertTrue(alerts.first().body.contains("screen"))
        assertTrue(alerts.all{!it.ring})
        val after=p.copy(workBreak=work.tookBreak(at(monday,600)))
        assertEquals(listOf(720,840,960).map{at(monday,it)},upcomingAlerts(after,at(monday,600),zone=zone).map{it.whenMs})
        assertEquals(work.endsAt,after.workBreak.endsAt)
        assertTrue(alerts.none { it.key in after.workBreak.times().map(after.workBreak::keyAt) })
        assertTrue(upcomingAlerts(p,work.endsAt,zone=zone).isEmpty())
        assertTrue(upcomingAlerts(p.copy(workBreak=work.end()),start,zone=zone).isEmpty())
        assertEquals(RoutineTrack.NEUTRAL,p.dailyTrack(monday,zone).at(start))
    }

    @Test fun sessionWithOneIntervalStillPromptsTheSelectedBreakAtTheEnd() {
        val start = at(monday, 540)
        val work = WorkBreak(BreakPrompt.EYES, everyMinutes = 120, lengthHours = 2).startAt(start)
        val p = Plan(people = listOf(me), workBreak = work, prefs = Prefs(quiet = false, privateAlerts = false))
        val last = upcomingAlerts(p, start, zone = zone).single()
        assertEquals("workEnd", last.category)
        assertEquals(at(monday, 660), last.whenMs)
        assertTrue(last.body.contains(work.prompt.instruction))
        val hidden = upcomingAlerts(p.copy(prefs = p.prefs.copy(privateAlerts = true)), start, zone = zone).single()
        assertFalse(hidden.body.contains(work.prompt.instruction))
        assertTrue(hidden.body.contains("break"))
    }

    @Test fun nightShiftsRespectQuietHoursPausesAndPrivateAlerts() {
        val start=at(monday,1320)
        val p=Plan(people=listOf(me),workBreak=WorkBreak(BreakPrompt.REST,60,4).startAt(start),
            prefs=Prefs(quiet=false,privateAlerts=true))
        assertEquals(4,upcomingAlerts(p,start,zone=zone).size)
        assertEquals(listOf("Daytether"),upcomingAlerts(p,start,zone=zone).map{it.title}.distinct())
        assertFalse(encodeAlerts(upcomingAlerts(p,start,zone=zone)).contains("seat"))
        assertEquals(1,upcomingAlerts(p.copy(pausedDays=setOf(tuesday)),start,zone=zone).size)
        assertTrue(upcomingAlerts(p.copy(prefs=Prefs()),start,zone=zone).isEmpty())
        assertEquals(1,upcomingAlerts(p,start,limit=1,zone=zone).size)
    }

    @Test fun trackUsesOnlyElapsedPersonalRoutines() {
        val water=lunch.copy(times=listOf(600,780))
        val subject=plan(water).copy(routines=listOf(water,lunch.copy(id="child",person=child.id),lunch.copy(id="visit",kind=Kind.VISIT)))
        val early=subject.dailyTrack(monday,zone)
        assertEquals(RoutineTrack.NEUTRAL,early.at(at(monday,599)))
        val first=dueForDay(subject,monday,zone).first{it.routine.id==water.id}
        val partial=subject.record(first,Outcome.DONE,first.millis,first.millis,me.id)
        assertEquals(RoutineTrack.ON_TRACK,partial.dailyTrack(monday,zone).at(at(monday,700)))
        assertEquals(RoutineTrack.NEUTRAL,partial.dailyTrack(monday,zone).at(at(monday,781)))
        val second=dueForDay(subject,monday,zone).last{it.routine.id==water.id}
        val caughtUp=partial.record(second,Outcome.DONE,second.millis,second.millis,me.id)
        assertEquals(RoutineTrack.ON_TRACK,caughtUp.dailyTrack(monday,zone).at(at(monday,781)))
    }

    @Test fun trackNeedsTwoFinishedDaysAndRecoversToday() {
        val subject=plan()
        val wed=shiftDay(monday,2)
        fun status(p:Plan, day:String, minute:Int)=p.dailyTrack(day,zone).at(at(day,minute))
        assertEquals(RoutineTrack.LOW_EVENING_PROGRESS,status(subject,tuesday,1439))
        assertEquals(RoutineTrack.RESTART,status(subject,wed,0))
        for(paused in listOf(monday,tuesday,wed)) assertEquals(RoutineTrack.NEUTRAL,status(subject.copy(pausedDays=setOf(paused)),wed,840))
        val w=dueForDay(subject,wed,zone).single()
        val done=subject.record(w,Outcome.DONE,w.millis,w.millis,me.id)
        assertEquals(RoutineTrack.ON_TRACK,status(done,wed,840))
        val early=subject.record(w,Outcome.DONE,at(wed,600),at(wed,600),me.id)
        assertEquals(RoutineTrack.ON_TRACK,status(early,wed,601))
        val skipped=subject.record(w,Outcome.SKIPPED,w.millis,w.millis,me.id)
        assertEquals(RoutineTrack.RESTART,status(skipped,wed,840))
        for(r in listOf(lunch.copy(person=child.id),lunch.copy(kind=Kind.DOSE),lunch.copy(archived=true),lunch.copy(days=setOf(1)))) {
            assertEquals(RoutineTrack.NEUTRAL,status(plan(r),wed,1439))
        }
    }

    @Test fun trackRespectsSnoozesWindowsAndScheduleEdits() {
        val window=lunch.copy(id="walk",times=listOf(900),timing=Timing.WINDOW,windowEnd=1020)
        val subject=plan().copy(routines=listOf(lunch,window))
        val meal=dueForDay(subject,monday,zone).first()
        val done=subject.record(meal,Outcome.DONE,meal.millis,meal.millis,me.id)
        fun status(p:Plan,minute:Int)=p.dailyTrack(monday,zone).at(at(monday,minute))
        assertEquals(RoutineTrack.ON_TRACK,status(done,960))
        assertEquals(RoutineTrack.NEUTRAL,status(done,1021))
        val late=done.snooze(dueForDay(done,monday,zone).last(),at(monday,1100),at(monday,1010))
        assertEquals(RoutineTrack.ON_TRACK,status(late,1050))
        assertEquals(RoutineTrack.NEUTRAL,status(late,1101))
        val wed=shiftDay(monday,2)
        val edited=plan().saveRoutine(lunch.copy(times=listOf(850)),at(wed,600))
        assertEquals(RoutineTrack.NEUTRAL,edited.dailyTrack(wed,zone).at(at(wed,620)))
    }

    @Test fun evenlySpacedWaterCreatesIndependentDailyReminders() {
        val times=evenlySpacedTimes(480,1080,6)
        assertEquals(listOf(480,600,720,840,960,1080),times)
        val routine=lunch.copy(kind=Kind.WATER,times=times,days=setOf(1,2),end=tuesday)
        val plan=plan(routine)
        val alerts=upcomingAlerts(plan,at(monday,0),zone=zone)
        assertEquals(12,alerts.size)
        assertEquals(12,alerts.distinctBy{it.key}.size)
        val first=dueForDay(plan,monday,zone).first()
        val done=plan.record(first,Outcome.DONE,first.millis,first.millis,me.id)
        assertEquals(alerts.drop(1),upcomingAlerts(done,at(monday,0),zone=zone))
        val quiet=plan.copy(prefs=Prefs(quiet=true,quietStart=1020,quietEnd=540),pausedDays=setOf(tuesday))
        assertEquals(times.subList(1,5).map{at(monday,it)},upcomingAlerts(quiet,at(monday,0),zone=zone).map{it.whenMs})
    }

    @Test fun spacingHonorsBothBoundariesAndRejectsImpossibleWindows() {
        val times=evenlySpacedTimes(509,1013,12)
        assertEquals(12,times.distinct().size)
        assertEquals(509,times.first());assertEquals(1013,times.last())
        val gaps=times.zipWithNext{a,b->b-a}
        assertTrue(gaps.max()-gaps.min()<=1)
        assertEquals(listOf(0,1),evenlySpacedTimes(0,1,2))
        for((first,last,count) in listOf(Triple(30,33,6),Triple(600,400,6),Triple(0,1439,13),Triple(-1,10,2)))
            assertTrue(evenlySpacedTimes(first,last,count).isEmpty())
    }

    @Test fun activityReadingsDistinguishMissingMetricsFromZeroAndPreserveLastSuccess() {
        fun read(json:String)=com.personalhealth.core.health.parseReadings(json)
        assertEquals(0L,read("""{"steps":0,"at":100}""").steps)
        assertNull(read("""{"steps":0,"at":100}""").energy)
        val last=read("""{"message":"No readings","at":200,"lastSuccessAt":100}""")
        assertNull(last.steps);assertNull(last.energy);assertEquals(100L,last.lastSuccessAt)
        assertEquals(Readings(),read("invalid"))
    }

    @Test fun twelveHourClockRoundTripsWithoutRescheduling() {
        assertEquals(listOf("12:00 AM","12:01 AM","11:59 AM","12:00 PM","12:01 PM","11:59 PM"),
            listOf(0,1,719,720,721,1439).map(::clockText))
        for (minute in 0 until 1440) assertEquals(minute,parseTime(clockText(minute)))
        assertEquals(1230,parseTime("8:30pm"))
        assertEquals(1230,parseTime("20:30"))
        assertNull(parseTime("13:00 AM"));assertNull(parseTime("0:30 PM"));assertNull(parseTime("12:60 AM"))
        assertEquals("2026-11-23 · 5:30 PM",displaySharedTime("2026-11-23 · 17:30"))
    }
    @Test fun alarmStyleAndCountdownFollowEachScheduledDayAndEndDate() {
        val end=shiftDay(monday,8)
        val water=lunch.copy(kind=Kind.WATER,title="Drink water",days=setOf(1,3),end=end,ring=true)
        val p=plan(water).copy(prefs=Prefs(liveCountdown=true,privateAlerts=true))
        val result=upcomingAlerts(p,at(monday,750),zone=zone)
        assertEquals(listOf(monday,shiftDay(monday,2),shiftDay(monday,7)),result.map{it.key.split('@')[1]})
        assertTrue(result.all{it.ring})
        assertEquals(listOf(true,false,false),result.map{it.live})
        assertTrue(result.all{it.title=="Drink water"})
        assertTrue(upcomingAlerts(p.copy(pausedDays=setOf(monday)),at(monday,750),zone=zone).none{it.key==result.first().key})
    }

    @Test fun existingPlansKeepNormalNotificationsAndSystemAppearance() {
        val old="""{"people":[],"routines":[{"id":"r","title":"Water","kind":"WATER","person":"p","owner":"p","start":"2026-11-23","times":[480]}],"prefs":{}}"""
        val store=PlanStorage(object:LocalStorage{override fun load()=old;override fun save(value:String)=Unit})
        val previous=store.read()
        assertTrue(previous.routines.single().alert)
        assertFalse(previous.routines.single().ring)
        assertFalse(previous.prefs.liveCountdown)
        assertEquals(Appearance.SYSTEM,previous.prefs.appearance)
    }
    @Test fun offlineRoundTripAndUnrecognizedVersion() {
        var stored:String?=null
        val local=object:LocalStorage { override fun load()=stored;override fun save(value:String){stored=value} }
        val store=PlanStorage(local)
        assertEquals(Plan(),store.read())
        store.write(plan());assertEquals(plan(),store.read())
        stored="""{"version":3}""";assertFails{store.read()};assertEquals("""{"version":3}""",stored)
    }
    @Test fun snoozeDoesNotChangeTheSeriesAndSurvivesMidnight() {
        val d=dueForDay(plan(),monday,zone).single()
        val snoozed=plan().snooze(d,at(tuesday,5),at(monday,780))
        assertTrue(dueForDay(snoozed,monday,zone).isEmpty())
        val tomorrow=dueForDay(snoozed,tuesday,zone)
        assertEquals(listOf(at(tuesday,5),at(tuesday,780)),tomorrow.map{it.millis})
        assertEquals(d.key,tomorrow.first().key)
    }
    @Test fun aDismissedDoseIsUnconfirmedAndDuplicateActionsKeepOneRecord() {
        val medicine=lunch.copy(id="vitamin",kind=Kind.DOSE,person=child.id,owner=dad.id,note="As instructed",days=emptySet())
        val p=plan(medicine);val d=dueForDay(p,monday,zone).single();val given=at(monday,785);val saved=given+60000
        upcomingAlerts(p,at(monday,1),zone=zone);assertTrue(p.records.isEmpty())
        assertEquals(p,p.snooze(d,given,saved))
        val done=p.record(d,Outcome.DONE,given,saved,dad.id)
        assertEquals(done,done.record(d,Outcome.DONE,given,saved+1,me.id))
        val row=done.records.single();assertEquals(child.id,row.person);assertEquals(dad.id,row.actor);assertEquals(me.id,row.recorder)
        assertEquals(given,row.at);assertEquals(saved,row.saved)
        assertTrue(upcomingAlerts(done,at(monday,1),zone=zone).isEmpty())
    }
    @Test fun clinicDateReplacesOldReminderAndLeavesAnAuditEntry() {
        val vaccine=lunch.copy(kind=Kind.VACCINE,person=child.id,days=emptySet(),prepareDayBefore=true)
        val changed=plan(vaccine).saveRoutine(vaccine.copy(start=tuesday),at(monday,30))
        val alerts=upcomingAlerts(changed,at(monday,30),zone=zone)
        assertEquals(2,alerts.size)
        assertTrue(alerts.any{it.key.endsWith("#prep")});assertTrue(alerts.all { it.key.contains(tuesday) })
        assertTrue(changed.changes.single().text.contains(monday))
        assertTrue(changed.records.isEmpty())
    }
    @Test fun quietHoursMuteFlexibleItemsButKeepACareVisit() {
        val p=plan(lunch.copy(times=listOf(30))).copy(prefs=Prefs(quiet=true,quietStart=1320,quietEnd=420))
        assertTrue(upcomingAlerts(p,at(monday,0),zone=zone).isEmpty())
        val clinical=p.copy(routines=listOf(p.routines.single().copy(kind=Kind.VISIT,days=emptySet())))
        assertEquals(at(monday,30),upcomingAlerts(clinical,at(monday,0),zone=zone).single().whenMs)
    }
    @Test fun wakingAnchorsOnlyTheSelectedPersonsRoutine() {
        val r=lunch.copy(timing=Timing.AFTER_WAKE,times=listOf(0),wakeDelay=30)
        val p=plan(r).copy(routines=listOf(r,r.copy(id="other-lunch",person=sibling.id)))
        assertTrue(dueForDay(p,monday,zone).isEmpty())
        val awake=p.copy(wakeTimes=mapOf("me@$monday" to at(monday,1420)))
        val d=dueForDay(awake,tuesday,zone).single()
        assertEquals("me",d.routine.person);assertEquals(at(tuesday,10),d.millis)
    }
    @Test fun scheduleIsLocalToTheClinicEvenWhenThePhoneTravels() {
        val r=lunch.copy(kind=Kind.VISIT,zone="Asia/Kolkata",times=listOf(60),days=emptySet(),start=tuesday)
        assertEquals(at(monday,1170),dueForDay(plan(r),monday,zone).single().millis)
    }
    @Test fun pausedDayKeepsAVisiblePlanButSuppressesItsAlerts() {
        val p=plan().copy(pausedDays=setOf(monday))
        assertEquals(1,dueForDay(p,monday,zone).size)
        assertEquals(at(tuesday,780),upcomingAlerts(p,at(monday,0),zone=zone).first().whenMs)
    }
    @Test fun suggestionsFollowStudyLevelAndIncludeEverySelectedRole() {
        val workingStudent=Lifestyle(setOf(DailyRole.STUDENT, DailyRole.WORK, DailyRole.TRAINING), StudyLevel.PHD, work=WorkPattern.SHIFT)
        assertEquals(listOf("Thesis milestone","Pack a shift meal","Training-day meals"),workingStudent.starters().take(3).map { it.title })
        assertTrue(workingStudent.copy(level=StudyLevel.CLASS_12).starters().any { it.title=="Class 12 revision" && it.kind==Kind.STUDY })
        assertTrue(workingStudent.copy(level=StudyLevel.ENGINEERING).starters().any { it.title=="Lab submission" && it.kind==Kind.ASSIGNMENT })
        val mealPlanner = Lifestyle(setOf(DailyRole.STUDENT, DailyRole.MEAL_PLAN), StudyLevel.UNDERGRAD, "B.Com.")
        assertTrue(RoutineStarter(Kind.ASSIGNMENT, "B.Com. assignment") in mealPlanner.starters())
        assertTrue(RoutineStarter(Kind.DIET, "My meal plan") in mealPlanner.starters().take(3))
        assertTrue(RoutineStarter(Kind.ASSIGNMENT, "Workshop record") in mealPlanner.copy(level = StudyLevel.DIPLOMA).starters())
        assertTrue(Lifestyle().starters().isEmpty())
    }

    @Test fun sharedLinksRoundTripUnicodeAndOlderCopiedMessages() {
        val update = FamilyUpdate(id="water",person="Jibin",task="വെള്ളം & water?",kind="Water",whenText="9:00 AM",
            status="Plan",sharedAt=1,reminderDate=monday,reminderMinute=540,reminderAt=at(monday,540))
        val link = familyUpdateLink(update)
        assertEquals("https://jibin892.github.io/daytether-support/update.html", link.substringBefore('#'))
        val legacy = "personalhealth://update/v1/" + link.substringAfter("#/v1/")
        assertEquals(update,readFamilyLink(legacy))
        assertEquals(update,readUpdate("Open in Personal Health\n$legacy"))
        assertNull(readFamilyLink("prefix $link"))
        assertNull(readFamilyLink(link.replace("jibin892.github.io","example.org")))
        assertEquals(update,readUpdate(link))
        assertEquals(update,readUpdate("Open this update: <$link>"))
        assertEquals(update,readUpdate(shareUpdate(update)))
        assertEquals("Water",readUpdate("Personal Health update v1\n" + """{"id":"water","person":"Jibin","task":"Water","kind":"Water","whenText":"9:00 AM","status":"Plan","sharedAt":1}""")?.task)
        assertNull(readUpdate(link+"?more"))
        assertNull(readUpdate("personalhealth://update/v1/".padEnd(25000,'a')))
        assertNull(readUpdate(link.replace("/v1/", "/v2/")))
    }
    @Test fun activityHistoryKeepsZeroSeparateFromMissingAndUsesCorrectedTotals() {
        val original = mapOf(monday to ActivityDay(120,9.5))
        val merged = com.personalhealth.core.health.mergeActivityDays(original,
            mapOf(monday to ActivityDay(null,7.0),tuesday to ActivityDay(0,null),"2026-11-25" to ActivityDay(null,null)))
        assertEquals(mapOf(monday to ActivityDay(120,7.0),tuesday to ActivityDay(0,null)),merged)
        assertEquals(merged,com.personalhealth.core.health.mergeActivityDays(merged,mapOf(tuesday to ActivityDay(-1,Double.NaN))))
    }
    @Test fun sharingASnapshotDoesNotCreateADoseOrLeakOtherPeople() {
        val u=FamilyUpdate(id="abc",person=child.name,task="Clinic",kind="Appointment",whenText=tuesday,status="Plan only",sharedAt=1)
        val encoded=shareUpdate(u)
        assertEquals(u,readUpdate(encoded));assertFalse(encoded.contains(sibling.name))
        assertNull(readUpdate("broken"));assertTrue(plan().copy(inbox=listOf(u)).records.isEmpty())
    }
    @Test fun privateRemindersHaveStableKeysAndNoPrivateContent() {
        val p=plan().copy(prefs=Prefs(privateAlerts=true));val alerts=upcomingAlerts(p,at(monday,0),zone=zone)
        assertEquals(alerts,upcomingAlerts(p,at(monday,0),zone=zone))
        assertEquals(alerts.size,alerts.distinctBy{it.key}.size);assertFalse(encodeAlerts(alerts).contains("Asha"))
    }
}
