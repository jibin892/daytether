package com.personalhealth.feature.family

import androidx.compose.runtime.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.Dp
import org.jetbrains.compose.resources.decodeToImageBitmap
import kotlin.io.encoding.Base64
import com.personalhealth.core.designsystem.*
import androidx.compose.ui.semantics.Role as UiRole
import androidx.compose.runtime.saveable.rememberSaveable
import com.personalhealth.core.model.*
import com.personalhealth.core.domain.*
import com.personalhealth.core.ui.*

@Composable fun FamilyMembers(plan:Plan,selected:String,pick:(String)->Unit,history:()->Unit,updates:()->Unit,
    draftPhoto: Pair<String, String>?, choosePhoto: (String)->Unit, removePhoto: (String)->Unit,
    clearDraft: ()->Unit, updateMember: (Person)->Boolean,
    onChoosePhoneContact: (((String) -> Unit) -> Unit)?, add: (Person)->Boolean) {
    var adding by rememberSaveable { mutableStateOf(false) }
    var editingContact by rememberSaveable { mutableStateOf(false) }
    var draftId by rememberSaveable { mutableStateOf("") }
    var photoFor by rememberSaveable { mutableStateOf<String?>(null) }
    var menu by remember { mutableStateOf(false) }
    val surfaces=listOf(Color(0xFFC3DFFF),Color(0xFFDBCAFF),Color(0xFFFFDCB5),Color(0xFFBDEDDC))
    PageTitle("Family", "${plan.people.size} ${if(plan.people.size==1) "person" else "people"} on this device") {
        Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(4.dp)) {
            FlowButton(onClick = { clearDraft(); draftId = newId(); adding = true }) {
                Glyph(Symbol.Plus, size = 17.dp)
                Spacer(Modifier.width(6.dp))
                Text(appText("Add member"))
            }
            RoundAction(Symbol.More,"Family options"){menu=true}
            if (menu) PickerPanel("Family options", {menu=false}) {
                MenuRow(Symbol.Person, "Profile photo for ${plan.name(selected)}") { menu=false;photoFor=selected }
                MenuRow(Symbol.Person, "Contact and sharing for ${plan.name(selected)}") { menu=false;editingContact=true }
                MenuRow(Symbol.History, "History for ${plan.name(selected)}") {menu=false;history()}
                MenuRow(Symbol.Share, "Family updates") {menu=false;updates()}
            }
        }
    }
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).selectableGroup(),
        horizontalArrangement=Arrangement.spacedBy(8.dp)) {
        for ((index,person) in plan.people.withIndex()) {
            val active=person.id==selected
            val shape=RoundedCornerShape(22.dp)
            val colors=MaterialTheme.colorScheme
            Row(Modifier.clip(shape).background(if(active) colors.secondaryContainer else colors.surfaceContainerLow)
                .border(1.dp,if(active) colors.secondary else colors.outlineVariant,shape)
                .selectable(active,role=UiRole.RadioButton){pick(person.id)}.padding(9.dp),
                horizontalArrangement=Arrangement.spacedBy(8.dp),verticalAlignment=Alignment.CenterVertically) {
                ProfileAvatar(person.name, person.photo, surfaces[index % surfaces.size], 44.dp,
                    { pick(person.id); photoFor=person.id })
                Column(Modifier.widthIn(max = 210.dp).padding(end=6.dp)) {
                    Text(person.name,style=MaterialTheme.typography.titleMedium, maxLines=2, overflow=androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                    Text(com.personalhealth.core.ui.appText(person.role.label),style=MaterialTheme.typography.labelMedium,color=colors.onSurfaceVariant)
                }
            }
        }

    }
    plan.people.firstOrNull { it.id == photoFor }?.let { member ->
        PickerPanel("${member.name}’s photo", { photoFor = null }) {
            ProfileAvatar(member.name, member.photo, surfaces[plan.people.indexOf(member) % surfaces.size], 76.dp)
            MenuRow(Symbol.Person, if (member.photo == null) "Choose photo" else "Replace photo") {
                photoFor = null; choosePhoto(member.id)
            }
            if (member.photo != null) MenuRow(Symbol.Trash, "Remove photo") { removePhoto(member.id); photoFor = null }
        }
    }
    if(adding) key(draftId) {
        val photo = draftPhoto?.takeIf { it.first == draftId }?.second
        fun dismiss(){ clearDraft(); adding=false }
        MemberDetailsSheet(Person(draftId, "", Role.CHILD, photo), plan.people, ::dismiss, add, photoRow = { name ->
            Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(12.dp)) {
                ProfileAvatar(name, photo, surfaces[plan.people.size % surfaces.size], 48.dp, { choosePhoto(draftId) })
                TextButton(onClick={ choosePhoto(draftId) }) { Text(appText(if(photo == null) "Add photo" else "Replace photo")) }
                if(photo != null) TextButton(onClick=clearDraft) { Text(com.personalhealth.core.ui.appText("Remove")) }
            }
        }, onChoosePhoneContact = onChoosePhoneContact)
    }
    if (editingContact) plan.people.firstOrNull { it.id == selected }?.let { member ->
        MemberDetailsSheet(member, plan.people, { editingContact=false }, updateMember,
            onChoosePhoneContact = onChoosePhoneContact)
    }
}

@Composable private fun ProfileAvatar(name: String, photo: String?, color: Color, size: Dp, edit: (() -> Unit)? = null) {
    val bitmap = remember(photo) { photo?.let { runCatching { Base64.decode(it).decodeToImageBitmap() }.getOrNull() } }
    val action = if (edit == null) Modifier else Modifier.clickable(role=UiRole.Button,
        onClickLabel=appText(if (photo == null) "Add profile photo" else "Change profile photo"), onClick=edit)
    Box(Modifier.size(size).clip(CircleShape).background(color).then(action),contentAlignment=Alignment.Center) {
        if (bitmap != null) Image(bitmap, "${name.ifBlank { "Member" }}’s photo", Modifier.fillMaxSize(), contentScale=ContentScale.Crop)
        else if (name.isBlank()) Glyph(Symbol.Person, tint=Graphite)
        else Text(name.trim().take(1).uppercase(),style=MaterialTheme.typography.titleMedium,color=Graphite)
    }
}

@Composable fun FamilyDay(plan:Plan, person:Person, now:Long, review:(Due)->Unit, edit:(Routine)->Unit, add:()->Unit,
    archive:(Routine)->Boolean, shareRoutine:(Routine, ShareDestination)->Unit,
    sharePlan:(ShareDestination)->Unit) {
    var showRoutines by rememberSaveable(person.id) { mutableStateOf(false) }
    var archiveId by rememberSaveable(person.id) { mutableStateOf("") }
    val canShare = person.role != Role.SELF
    val day=today(now)
    val personal=remember(plan,person.id){plan.copy(routines=plan.routinesFor(person))}
    if(personal.routines.isEmpty()) {
        val title=if(person.role==Role.SELF) "Your first routine" else "${person.name}’s first routine"
        FirstRoutineCard(title,"Choose a daily habit or a one-time reminder.","Add a routine",add)
        return
    }
    val records=remember(plan.records){plan.records.associateBy{it.key}}
    val agenda=remember(personal,day){dueForDay(personal,day)}
    val pending=agenda.filter{it.key !in records}
    val next=pending.firstOrNull{it.millis>=now} ?: pending.lastOrNull()
    // A dated clinic appointment may be months away. Include each routine’s first scheduled week.
    val future=remember(personal,day){
        if(pending.isNotEmpty()) null else {
            val starts=setOf(day)+personal.routines.map{it.start}.filter{it>day}
            val candidates=starts.flatMap{start->(-1..7).map{shiftDay(start,it)}}.filter{it>day}.distinct().sorted()
            candidates.firstNotNullOfOrNull { date->dueForDay(personal,date).firstOrNull{it.key !in records} }
        }
    }
    val item=next ?: future
    val title=if(person.role==Role.SELF) "Your day" else "${person.name}’s day"
    val recorded=agenda.count{records[it.key]?.outcome==Outcome.DONE}
    val skipped=agenda.count{records[it.key]?.outcome==Outcome.SKIPPED}
    val summary=if(agenda.isEmpty()) "No routines scheduled today" else
        listOfNotNull("${pending.size} remaining","$recorded recorded",if(skipped>0) "$skipped skipped" else null).joinToString(" · ")
    GlassSurface(accent=true) {
        Column(Modifier.padding(18.dp),verticalArrangement=Arrangement.spacedBy(10.dp)) {
            Text(appText(title),style=MaterialTheme.typography.headlineSmall)
            Caption(summary)
            if(item!=null) {
                val routine=item.routine
                val timing=if(next!=null) "Today" else dateLabel(today(item.millis))
                MemberShareRow(item.title, if (canShare) ({ destination -> shareRoutine(routine, destination) }) else null,
                    instagramAvailable = person.instagramHandle != null) {
                    RoutineListRow(routine.kind.symbol(),item.title,
                        "$timing · ${clockText(minuteAt(item.millis))} · ${plan.name(routine.owner)}",
                        {if(next!=null) review(item) else edit(routine)})
                }
                HorizontalDivider(color=MaterialTheme.colorScheme.outlineVariant)
            }
            Actions {
                AddRoutineButton(add)
                TextButton(onClick = { showRoutines = true }) { Text(appTextFormat("Saved routines (%s)", personal.routines.size)) }
                if (canShare) ShareShortcut("${person.name}’s plan", person.instagramHandle != null,
                    onShare = sharePlan, label = "Share plan")
            }
        }
    }
    if (showRoutines) PickerPanel("${person.name}’s routines", { showRoutines = false }) {
        personal.routines.forEach { routine ->
            MemberShareRow(routine.title, if (canShare) ({ destination -> shareRoutine(routine, destination) }) else null,
                instagramAvailable = person.instagramHandle != null,
                content = {
                    RoutineListRow(routine.kind.symbol(), routine.title, routine.kind.label,
                        { showRoutines = false; edit(routine) })
                },
                archive = { archiveId = routine.id })
        }
    }
    plan.routines.firstOrNull { it.id == archiveId && !it.archived }?.let { routine ->
        ModalBackdropBlur()
        AlertDialog(onDismissRequest = { archiveId = "" },
            title = { Text(appTextFormat("Archive %s?", routine.title)) },
            text = { Text(appTextFormat("Future reminders for %s will stop. Past activity stays in the family history.", person.name)) },
            confirmButton = { TextButton(onClick = { if (archive(routine)) { archiveId = ""; showRoutines = false } }) { Text(com.personalhealth.core.ui.appText("Archive")) } },
            dismissButton = { TextButton(onClick = { archiveId = "" }) { Text(com.personalhealth.core.ui.appText("Cancel")) } })
    }
}

@Composable
internal fun MemberShareRow(title: String, share: ((ShareDestination) -> Unit)?, instagramAvailable: Boolean = false,
    archive: (() -> Unit)? = null, content: @Composable () -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.weight(1f)) { content() }
        if (share != null || archive != null) {
            var open by remember(title) { mutableStateOf(false) }
            Box {
                IconButton(onClick = { open = true }, modifier = Modifier.size(48.dp)) {
                    Glyph(Symbol.More, description = appTextFormat("More options for %s", title))
                }
                DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
                    if (share != null) {
                        DropdownMenuItem(text = { Text(appText("Share via WhatsApp")) },
                            onClick = { open = false; share(ShareDestination.WHATSAPP) })
                        if (instagramAvailable) DropdownMenuItem(text = { Text(appText("Open Instagram chat")) },
                            onClick = { open = false; share(ShareDestination.INSTAGRAM) })
                        DropdownMenuItem(text = { Text(appText("More apps")) },
                            onClick = { open = false; share(ShareDestination.OTHER_APPS) })
                    }
                    if (archive != null) {
                        if (share != null) HorizontalDivider()
                        DropdownMenuItem(text = { Text(appText("Archive"), color = MaterialTheme.colorScheme.error) },
                            onClick = { open = false; archive() })
                    }
                }
            }
        }
    }
}

@Composable fun ShareablePlans(plan:Plan,person:Person,onShare:(FamilyUpdate, ShareDestination)->Unit,
    shareRoutine:(Routine, ShareDestination)->Unit) {
    val routines=plan.routinesFor(person)
    if(routines.isEmpty()) Caption("Add a plan for ${person.name} to share it.")
    for(r in routines) Panel {
        SectionTitle(r.title)
        val latest=plan.records.filter{it.routineId==r.id && it.outcome==Outcome.DONE}.maxByOrNull{it.at}
        Actions {
            ShareShortcut("${person.name}’s ${r.title}", person.instagramHandle != null,
                onShare = { shareRoutine(r, it) }, label = "Share plan")
            if(latest!=null) ShareShortcut("${person.name}’s last record", person.instagramHandle != null,
                onShare = { destination -> onShare(FamilyUpdate(id=latest.key,person=person.name,task=latest.title,kind=latest.kind.label,
                    whenText="${today(latest.at)} ${clockText(minuteAt(latest.at))}",
                    status="Recorded by ${plan.name(latest.recorder)} · completed by ${plan.name(latest.actor)}",sharedAt=nowMs()), destination) },
                label = "Share last record")
        }
    }
}

@Composable fun FamilyInbox(plan:Plan,receive:(String)->Boolean, makeReminder:(FamilyUpdate)->Unit) {
    SectionTitle("Received updates")
    var adding by rememberSaveable { mutableStateOf(false) }
    var text by rememberSaveable { mutableStateOf("") }
    var invalid by remember { mutableStateOf(false) }
    if(adding) Panel {
        Field("Paste the full shared update",text,{text=it.take(24000);invalid=false},false)
        if(invalid) Caption("This update could not be read. Paste one complete update link.")
        FormActionRow("Import",text.isNotBlank(),{adding=false;text="";invalid=false}) {if(receive(text)){adding=false;text=""}else invalid=true}
    } else Action("Paste an update",{adding=true})
    for(u in plan.inbox.sortedByDescending{it.sharedAt}.take(30)) Panel {
        SectionTitle("${u.person} · ${u.task}"); Caption("${displaySharedTime(u.whenText)} · ${u.status}")
        if(u.routineIdeaKind != null) Action("Set up this idea", { makeReminder(u) })
        else if(u.reminderDate!=null && u.reminderMinute!=null) Action("Make my own reminder",{makeReminder(u)})
        Caption("Shared ${today(u.sharedAt)} at ${clockText(minuteAt(u.sharedAt))}. Confirm newer changes with the caregiver.")
    }
}
