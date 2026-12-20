package com.personalhealth.feature.profile

import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalUriHandler
import com.personalhealth.core.model.*
import com.personalhealth.core.ui.*

@Composable fun Profile(plan:Plan, reminders:()->Unit, export:()->Unit, clear:()->Unit, suggest:(Boolean)->Unit, appearance:(Appearance)->Unit, saveLifestyle:(Lifestyle)->Boolean, noteBedtimeOpens:(Boolean)->Unit, saveRoutineDefaults: ((RoutineDefaults) -> Boolean)? = null,
    alarmToneName: String? = null, chooseAlarmTone: () -> Unit = {}, exportBackup: () -> Unit = {}, importBackup: () -> Unit = {},
    setLanguage: (AppLanguage) -> Unit = {}) {
    val self=plan.people.first{it.role==Role.SELF}
    val uriHandler = LocalUriHandler.current
    var editingLifestyle by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }
    var confirm by remember { mutableStateOf(false) }
    SectionTitle("Preferences")
    if (editingLifestyle) {
        var draft by rememberLifestyle(self.lifestyle)
        PickerPanel("Personalize my plan", {editingLifestyle=false}, footer={
            FormActionRow("Save preferences",true,{editingLifestyle=false}) { if(saveLifestyle(draft)) editingLifestyle=false }
        }) { LifestyleFields(draft) { draft=it } }
    }
    Panel {
        SettingLine("My day", self.lifestyle.roles.joinToString { it.label }.ifBlank { "Personalize my plan" },{editingLifestyle=true})
        HorizontalDivider(color=MaterialTheme.colorScheme.outlineVariant)
        SettingMenu("Language", plan.prefs.language.nativeName, AppLanguage.entries.map { it.nativeName }) { selected ->
            AppLanguage.entries.firstOrNull { it.nativeName == selected }?.let(setLanguage)
        }
        Caption("Choose the language for Daytether.")
        HorizontalDivider(color=MaterialTheme.colorScheme.outlineVariant)
        if (saveRoutineDefaults != null) {
            RoutineDefaultsSetting(plan.prefs.routineDefaults, saveRoutineDefaults)
            HorizontalDivider(color=MaterialTheme.colorScheme.outlineVariant)
        }
        SettingMenu("Appearance",plan.prefs.appearance.name.lowercase().replaceFirstChar{it.uppercase()},listOf("System","Light","Dark")) {
            appearance(Appearance.valueOf(it.uppercase()))
        }
        HorizontalDivider(color=MaterialTheme.colorScheme.outlineVariant)
        MenuRow(Symbol.Bell,"Reminder settings",reminders)
        if (alarmToneName != null) {
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            SettingLine("Alarm tone", alarmToneName, chooseAlarmTone)
        }
        HorizontalDivider(color=MaterialTheme.colorScheme.outlineVariant)
        Toggle("Suggest times from my activity logs",plan.prefs.suggestions,suggest)
        if (plan.bedtimeActivity.isNotEmpty() || plan.routines.any { !it.archived && it.person == self.id && it.kind == Kind.SLEEP }) {
            HorizontalDivider(color=MaterialTheme.colorScheme.outlineVariant)
            Toggle("Note when I open this app after bedtime", plan.prefs.noteBedtimeOpens, noteBedtimeOpens)
        }
    }
    var dataOpen by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }
    Panel {
        SettingLine("Manage data","Back up or restore",{dataOpen=!dataOpen},dataOpen)
        if(dataOpen) {
            MenuRow(Symbol.Share,"Export full backup",exportBackup)
            MenuRow(Symbol.Import,"Import backup",importBackup)
            Caption("Backups include people, routines, reminders, settings and recorded history. Keep the file private.")
            MenuRow(Symbol.History,"Share recorded history",export)
            MenuRow(Symbol.Trash,"Erase local plan",{confirm=true})
        }
        HorizontalDivider(color=MaterialTheme.colorScheme.outlineVariant)
        MenuRow(Symbol.Lock, "Privacy policy", {
            uriHandler.openUri("https://jibin892.github.io/daytether-support/privacy.html")
        })
    }
    if(confirm) {
        ModalBackdropBlur()
        AlertDialog(onDismissRequest={confirm=false},title={Text(com.personalhealth.core.ui.appText("Erase this device’s plan?"))},
            text={Text(com.personalhealth.core.ui.appText("This removes every person, routine, record and pending reminder on this phone."))},
            confirmButton={TextButton(onClick={confirm=false;clear()}){Text(com.personalhealth.core.ui.appText("Erase plan"))}},
            dismissButton={TextButton(onClick={confirm=false}){Text(com.personalhealth.core.ui.appText("Cancel"))}})
    }
}
