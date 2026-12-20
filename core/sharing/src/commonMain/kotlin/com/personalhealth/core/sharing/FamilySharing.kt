package com.personalhealth.core.sharing

import com.personalhealth.core.model.*
import kotlinx.serialization.json.Json
import com.personalhealth.core.domain.*

private const val marker = "Personal Health update v1\n"
private val codec = Json { encodeDefaults = true; ignoreUnknownKeys = true }
private const val webPrefix = "https://jibin892.github.io/daytether-support/update.html#/v1/"
private const val appPrefix = "personalhealth://update/v1/"
private val linkPattern = "(?:${Regex.escape(webPrefix)}|${Regex.escape(appPrefix)})([A-Za-z0-9_-]+)"
private val standaloneLink = Regex(linkPattern)
private val embeddedLink = Regex("(?:^|[\\s<(])$linkPattern(?=$|[\\s>)])")
private val base64 = kotlin.io.encoding.Base64.UrlSafe.withPadding(kotlin.io.encoding.Base64.PaddingOption.ABSENT)

fun familyUpdateLink(update: FamilyUpdate) = webPrefix + base64.encode(codec.encodeToString(update).encodeToByteArray())

fun familyShareCaption(update: FamilyUpdate): String =
    "${update.person} · ${update.task}\n${com.personalhealth.core.domain.displaySharedTime(update.whenText)} · ${update.status}\n\n" +
        "Open in Daytether"

fun shareUpdate(update: FamilyUpdate): String = familyShareCaption(update) + "\n" + familyUpdateLink(update)

fun readFamilyLink(link: String): FamilyUpdate? =
    if (link.length <= 24000 && standaloneLink.matches(link)) readUpdate(link) else null

fun readUpdate(text: String): FamilyUpdate? = runCatching {
    require(text.length <= 24000)
    val links = embeddedLink.findAll(text).take(2).toList()
    require(links.size <= 1)
    val token = links.firstOrNull()?.groupValues?.get(1)
    val payload = if (token != null) {
        base64.decode(token).decodeToString(throwOnInvalidSequence = true)
    } else {
        require(marker in text)
        text.substringAfter(marker).trim()
    }
    codec.decodeFromString<FamilyUpdate>(payload).also {
        require((it.senderId == null || it.senderId.orEmpty().length in 1..150) && it.version == 1 && it.id.length in 1..150 && it.person.length in 1..80 && it.task.isNotBlank() && it.task.length <= 200 &&
            (it.reminderDate == null || com.personalhealth.core.domain.validDay(it.reminderDate.orEmpty())) &&
            (it.reminderMinute == null || it.reminderMinute in 0..1439) && it.status.length <= 500 && it.whenText.length <= 150 && it.kind.length <= 80 && it.sharedAt in 1..7258118399999L && (it.reminderAt == null || (it.reminderAt ?: 0L) in 1..7258118399999L))
        it.schedule?.let { schedule ->
            require(validDay(schedule.start) && (schedule.end == null || (validDay(schedule.end.orEmpty()) && schedule.end.orEmpty() >= schedule.start)))
            require(schedule.days.isNotEmpty() && schedule.days.all { day -> day in 1..7 })
            require(schedule.times.size in 1..MAX_DAILY_TIMES && schedule.times.all { minute -> minute in 0..1439 } &&
                schedule.times.distinct().size == schedule.times.size)
        }
    }
}.getOrNull()


fun Plan.shareOccurrence(due: Due, at: Long = nowMs()): FamilyUpdate {
    val day = today(due.millis)
    val minute = minuteAt(due.millis)
    return FamilyUpdate(id = "slot:${due.key}", person = name(due.routine.person), task = due.title,
        kind = due.routine.kind.label, whenText = "$day · ${clockText(minute)}",
        status = "Plan only · assigned to ${name(due.routine.owner)}", sharedAt = at,
        reminderDate = day, reminderMinute = minute, reminderAt = due.millis, schedule = due.routine.shareableSchedule())
}

fun Plan.shareRoutinePlan(routine: Routine, at: Long = nowMs()): FamilyUpdate {
    val first = maxOf(routine.start, today(at))
    val single = copy(routines = listOf(routine))
    val recorded = records.asSequence().filter { it.routineId == routine.id }.map { it.key }.toSet()
    val next = (-1..7).asSequence()
        .flatMap { dueForDay(single, shiftDay(first, it)).asSequence() }
        .firstOrNull { it.millis >= at && it.key !in recorded }
    if (next != null) return shareOccurrence(next, at).copy(id = routine.id, task = routine.title)
    val whenText = when (routine.timing) {
        Timing.AFTER_WAKE -> "${routine.wakeDelay} min after waking"
        Timing.WINDOW -> "${routine.start} · ${clockText(routine.times.first())}–${clockText(requireNotNull(routine.windowEnd))}"
        Timing.FIXED -> "${routine.start} · ${clockText(routine.times.first())}"
    }
    return FamilyUpdate(id = routine.id, person = name(routine.person), task = routine.title, kind = routine.kind.label,
        whenText = whenText, status = "Plan only · assigned to ${name(routine.owner)}", sharedAt = at,
        schedule = routine.shareableSchedule())
}

fun Person.shareIdea(idea: RoutineStarter, at: Long = nowMs()) = FamilyUpdate(
    id = "idea:$id:${idea.kind.name}:${idea.title.hashCode()}", person = name, task = idea.title,
    kind = idea.kind.label, whenText = "Choose your own time", status = "Routine idea", sharedAt = at
)

fun Plan.memberShareText(person: Person, ideasOnly: Boolean, at: Long = nowMs()): String? {
    if (person.role == Role.SELF || person !in people) return null
    val sender = people.firstOrNull { it.role == Role.SELF } ?: return null
    val saved = if (ideasOnly) emptyList() else routinesFor(person)
    val ideas = remainingIdeasFor(person)
    if (saved.isEmpty() && ideas.isEmpty()) return null
    return buildString {
        append(if (ideasOnly) "Routine ideas for ${person.name}" else "${person.name}’s routine plan")
        append("\nTap a link to open that item in Daytether.")
        fun item(update: FamilyUpdate, detail: String = "") {
            append("\n\n").append(update.task)
            if (detail.isNotBlank()) append(" · ").append(detail)
            appendLine()
            append(familyUpdateLink(update.copy(senderId = sender.id)))
        }
        if (saved.isNotEmpty()) {
            append("\n\nScheduled routines")
            for (routine in saved) {
                val repeat = when {
                    routine.days.isEmpty() -> routine.start
                    routine.days.size == 7 -> "Every day"
                    else -> routine.days.sorted().joinToString(", ") { listOf("Mon","Tue","Wed","Thu","Fri","Sat","Sun")[it - 1] }
                }
                val times = when (routine.timing) {
                    Timing.AFTER_WAKE -> "${routine.wakeDelay} min after waking"
                    Timing.WINDOW -> "${clockText(routine.times.first())}–${clockText(requireNotNull(routine.windowEnd))}"
                    Timing.FIXED -> routine.times.sorted().joinToString(", ", transform = ::clockText)
                }
                item(shareRoutinePlan(routine, at), "$repeat · $times")
            }
        }
        if (ideas.isNotEmpty()) {
            append("\n\nIdeas to try")
            ideas.forEach { item(person.shareIdea(it, at)) }
        }
    }
}

// Older plan links used the routine UUID. Record and occurrence links also carry its day and time.
fun Plan.originalOf(update: FamilyUpdate): Routine? {
    val id = update.id.removePrefix("slot:").substringBefore('@')
    return routines.firstOrNull { it.id == id }
}

fun Plan.isOwnUpdate(update: FamilyUpdate): Boolean = if (update.senderId != null)
    people.any { it.role == Role.SELF && it.id == update.senderId }
else originalOf(update) != null || records.any { it.key == update.id }

fun Routine.shareableSchedule(): SharedSchedule? =
    if (days.isNotEmpty() && timing == Timing.FIXED && !kind.clinical && !kind.studentEvent && kind != Kind.DIET)
        SharedSchedule(start, days, times.sorted(), end) else null

private val FamilyUpdate.seriesId get() = "series:" + id.removePrefix("slot:").substringBefore('@')

fun FamilyUpdate.activeSchedule(day: String = today()): SharedSchedule? = schedule?.takeIf {
    (it.end == null || it.end.orEmpty() >= day) && Kind.entries.any { k -> k.label == kind && !k.clinical && !k.studentEvent && k != Kind.DIET }
}

fun Plan.importedReminder(update: FamilyUpdate): Routine? = routines.firstOrNull {
    it.sourceUpdateId == update.id || (update.schedule != null && it.sourceUpdateId == update.seriesId)
}

fun Plan.reminderFrom(update: FamilyUpdate, repeatSchedule: Boolean = false): Routine? {
    if (isOwnUpdate(update)) return null
    val self = people.firstOrNull { it.role == Role.SELF } ?: return null
    val day = update.reminderAt?.let(::today) ?: update.reminderDate ?: return null
    val minute = update.reminderAt?.let(::minuteAt) ?: update.reminderMinute ?: return null
    val kind = Kind.entries.firstOrNull { it.label == update.kind && !it.clinical && !it.studentEvent && it != Kind.DIET } ?: Kind.CUSTOM
    val defaults = prefs.routineDefaults
    val schedule = if (repeatSchedule) update.activeSchedule() ?: return null else null
    return Routine(newId(), if (update.kind == Kind.DOSE.label) "Check dose status with the caregiver" else update.task,
        kind, self.id, self.id, schedule?.let { maxOf(today(), it.start) } ?: day, schedule?.times ?: listOf(minute),
        days = schedule?.days.orEmpty(), end = schedule?.end, sourceUpdateId = if (schedule != null) update.seriesId else update.id,
        alert = defaults.alert != DefaultAlert.OFF, ring = defaults.alert.rings(kind), priority = defaults.priority)
}
