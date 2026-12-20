package com.personalhealth

import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import com.personalhealth.core.domain.*
import com.personalhealth.core.model.*
import com.personalhealth.core.ui.*
import com.personalhealth.feature.tracking.ActivityHistory
import kotlin.math.roundToLong
import kotlin.coroutines.resume
import kotlinx.coroutines.suspendCancellableCoroutine

@Composable
internal fun WatchActivitySettings(session: AppSession, device: WatchActivityDevice) {
    var open by rememberSaveable { mutableStateOf(false) }
    MenuRow(Symbol.Steps, "Watch activity") { open = true }
    if (!open) return
    val plan = session.plan
    val active = plan.watchLinks.filter { it.disconnectedDay == null }
    var sourceId by rememberSaveable { mutableStateOf<String?>(null) }
    var personId by rememberSaveable { mutableStateOf<String?>(null) }
    var confirmed by rememberSaveable { mutableStateOf(false) }
    var refresh by remember { mutableIntStateOf(0) }
    var busy by remember { mutableStateOf(false) }
    var sources by remember { mutableStateOf(emptyList<WatchSource>()) }
    var message by remember { mutableStateOf("") }
    LaunchedEffect(refresh, session.foreground) {
        if (!session.foreground) return@LaunchedEffect
        busy = true
        val (result, info) = suspendCancellableCoroutine<Pair<List<WatchSource>, String>> { waiter ->
            device.discoverWatchSources { items, text -> if (waiter.isActive) waiter.resume(items to text) }
        }
        sources = result
        message = info
        busy = false
    }
    val source = sources.firstOrNull { it.packageName == sourceId }
    val selected = active.firstOrNull { it.source == sourceId }
    fun reset() { sourceId = null; personId = null; confirmed = false }
    PickerPanel(if (sourceId == null) "Watch activity" else selected?.label ?: source?.label ?: "Syncing app",
        { if (sourceId != null) reset() else open = false }, footer = {
        if (sourceId != null && selected == null && source != null) {
            FormActionRow("Link activity", confirmed && personId != null, ::reset) {
                val owner = personId ?: return@FormActionRow
                val latest = session.plan
                val next = latest.linkWatch(source, owner, today())
                if (next !== latest && session.update(next)) { device.refreshLinkedWatches(); reset() }
            }
        } else TextButton(onClick = { if (sourceId != null) reset() else open = false }) { Text(if (sourceId == null) "Done" else "Back") }
    }) {
        when {
            !device.supportsWatchActivity -> Caption("Watch activity requires Android 14 or later.")
            selected != null -> {
                Caption("Activity from this app is saved for ${plan.name(selected.person)} from ${dateLabel(selected.firstDay)}.")
                TextButton(onClick = {
                    val latest = session.plan
                    if (session.update(latest.disconnectWatch(selected, today()))) reset()
                }) { Text(com.personalhealth.core.ui.appText("Disconnect source")) }
                Caption("Disconnecting stops future reads for this person. Saved history stays on this device.")
            }
            source != null -> {
                Caption("Choose whose steps and active energy this app records. Health Connect shares totals by syncing app. If this app combines several people’s activity, leave it unlinked.")
                source.reportedDevices.takeIf { it.isNotBlank() }?.let { Caption("Reported wearable · $it") }
                val available = plan.people.filter { person -> active.none { it.person == person.id } }
                if (available.isEmpty()) Caption("Each person can have one linked source. Disconnect their current source to change it.")
                available.forEach { person ->
                    SettingLine(person.name, if (personId == person.id) "Selected" else "Choose", {
                        personId = person.id; confirmed = false
                    })
                }
                if (personId != null) {
                    Toggle("This syncing app contains activity for ${plan.name(personId!!)} only", confirmed) { confirmed = it }
                    if (plan.watchLinks.any { it.disconnectedDay == today() && (it.source == source.packageName || it.person == personId) })
                        Caption("The new link starts tomorrow so today’s totals stay with the previous wearer.")
                }
            }
            sourceId != null -> Caption(if (busy) "Looking for this syncing app…" else "This app has no recent activity available.")
            else -> {
                Caption("Pair the watch in its companion app and enable activity sharing with Health Connect. Then link that app to one person here.")
                if (active.isNotEmpty()) {
                    SectionTitle("Linked sources")
                    active.forEach { link ->
                        SettingLine(link.label, plan.name(link.person), { sourceId = link.source })
                    }
                }
                SectionTitle("Available syncing apps")
                Caption(if (busy) "Looking for shared activity…" else message)
                sources.filter { candidate -> active.none { it.source == candidate.packageName } }.forEach { item ->
                    SettingLine(item.label, item.reportedDevices.ifBlank { "Device unspecified" }, { sourceId = item.packageName })
                }
                Actions {
                    Action("Refresh", { refresh++ }, !busy)
                    Action("Allow access", session.device::connectHealth)
                    Action("Health Connect settings", device::openWatchSettings)
                }
            }
        }
    }
}

@Composable
internal fun MemberWatchActivity(plan: Plan, person: Person, day: String) {
    val link = plan.watchLinks.firstOrNull { it.person == person.id && it.disconnectedDay == null }
    val history = plan.memberActivity[person.id].orEmpty()
    if (link == null && history.isEmpty()) return
    var historyOpen by rememberSaveable(person.id) { mutableStateOf(false) }
    Panel {
        SectionTitle("Watch activity")
        link?.let { Caption(it.label) }
        val reading = history[day]
        val values = listOfNotNull(reading?.steps?.let { "$it steps" }, reading?.energy?.let { "${it.roundToLong()} active kcal" })
        Caption(when {
            values.isNotEmpty() -> values.joinToString(" · ")
            link != null && link.firstDay > day -> "Starts ${dateLabel(link.firstDay)}"
            link == null -> "Source disconnected"
            else -> "Waiting for today’s activity."
        })
        if (history.isNotEmpty()) TextButton(onClick = { historyOpen = true }) { Text(com.personalhealth.core.ui.appText("View activity history")) }
    }
    if (historyOpen) ActivityHistory(history, day) { historyOpen = false }
}
