package com.personalhealth.core.ui

import androidx.compose.material3.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.background
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import com.personalhealth.core.domain.*
import kotlinx.datetime.LocalDate

@OptIn(ExperimentalMaterial3Api::class)
@Composable fun DayField(label:String, value:String, onChange:(String)->Unit) {
    var open by rememberSaveable { mutableStateOf(false) }
    Field(label,value,onChange,trailing = {
        IconButton(onClick={open=true}) { Glyph(Symbol.Calendar, size=21.dp, description="Choose date") }
    })
    if(open) {
        ModalBackdropBlur()
        val day=if(validDay(value)) value else today()
        val picker=rememberDatePickerState(initialSelectedDateMillis=LocalDate.parse(day).toEpochDays()*86400000L)
        DatePickerDialog(onDismissRequest={open=false},confirmButton={
            TextButton(onClick={picker.selectedDateMillis?.let{onChange(LocalDate.fromEpochDays((it/86400000L).toInt()).toString())};open=false}){Text(com.personalhealth.core.ui.appText("Use date"))}
        },dismissButton={TextButton(onClick={open=false}){Text(com.personalhealth.core.ui.appText("Cancel"))}}) { DatePicker(picker,showModeToggle=true) }
    }
}

@Composable fun ClockField(label: String, value: String, onChange: (String) -> Unit) {
    var open by rememberSaveable { mutableStateOf(false) }
    val minute = parseTime(value)
    SettingLine(label, minute?.let(::clockText) ?: "Choose time", { open = true })
    if (open) ClockDialog(minute ?: 720, { onChange(clockText(it));open=false }, {open=false})
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable fun ClockDialog(initial: Int, choose: (Int)->Unit, dismiss: ()->Unit, excluded:Set<Int> = emptySet(), remove:(()->Unit)?=null, title: String = "Choose a time", confirmLabel: String = "Use time") {
    val clock=rememberTimePickerState(initialHour=initial/60,initialMinute=initial%60,is24Hour=false)
    var typing by rememberSaveable { mutableStateOf(false) }
    var hourText by rememberSaveable { mutableStateOf(((initial/60+11)%12+1).toString()) }
    var minuteText by rememberSaveable { mutableStateOf((initial%60).toString().padStart(2,'0')) }
    var pm by rememberSaveable { mutableStateOf(initial>=720) }
    fun startTyping() {
        hourText=((clock.hour+11)%12+1).toString();minuteText=clock.minute.toString().padStart(2,'0')
        pm=clock.hour>=12;typing=true
    }
    val hour=hourText.toIntOrNull()
    val minute=minuteText.toIntOrNull()
    val typed=if(hour!=null && hour in 1..12 && minute!=null && minute in 0..59) (hour%12 + if(pm) 12 else 0)*60+minute else null
    var dialFits by remember { mutableStateOf(true) }
    val selected=if(typing) typed else clock.hour*60+clock.minute
    PickerPanel(title,dismiss,headerAction={
        if(dialFits) IconButton(onClick={
            if(!typing) startTyping() else if(typed!=null) {clock.hour=typed/60;clock.minute=typed%60;typing=false}
        }, enabled=!typing || typed!=null) { Glyph(if(typing) Symbol.Clock else Symbol.Edit,
            description=if(typing) "Use clock face" else "Type time") }
    },footer={
        FormActionRow(confirmLabel,selected!=null && selected !in excluded,dismiss){selected?.let(choose)}
    }) {
        val colors=MaterialTheme.colorScheme
        BoxWithConstraints(Modifier.fillMaxWidth(),contentAlignment=Alignment.Center) {
            val compact=maxWidth<300.dp || LocalDensity.current.fontScale>1.45f
            // On cover displays, the numeric controls fit without clipping the clock face.
            SideEffect { dialFits=!compact }
            LaunchedEffect(compact,typing) { if(compact && !typing) startTyping() }
            if(typing) Column(verticalArrangement=Arrangement.spacedBy(10.dp)) {
                Row(horizontalArrangement=Arrangement.spacedBy(8.dp),verticalAlignment=Alignment.CenterVertically) {
                    val keys=KeyboardOptions(keyboardType=KeyboardType.Number,imeAction=ImeAction.Next)
                    Box(Modifier.weight(1f)) {Field("Hour",hourText,{if(it.length<=2 && it.all(Char::isDigit)) hourText=it},keyboard=keys)}
                    Text(":",style=MaterialTheme.typography.titleLarge)
                    Box(Modifier.weight(1f)) {Field("Minute",minuteText,{if(it.length<=2 && it.all(Char::isDigit)) minuteText=it},
                        keyboard=keys.copy(imeAction=ImeAction.Done))}
                }
                Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(colors.surfaceContainer).padding(3.dp)
                    .selectableGroup()) {
                    for(after in listOf(false,true)) {
                        val selectedPeriod=pm==after
                        Box(Modifier.weight(1f).clip(RoundedCornerShape(13.dp)).background(if(selectedPeriod) colors.primaryContainer else Color.Transparent)
                            .selectable(selectedPeriod,role=Role.RadioButton){pm=after}.heightIn(min=46.dp),contentAlignment=Alignment.Center) {
                            Text(appText(if(after) "PM" else "AM"),style=MaterialTheme.typography.titleSmall)
                        }
                    }
                }
            } else if(!compact) TimePicker(clock, layoutType=TimePickerLayoutType.Vertical,
                colors=TimePickerDefaults.colors(clockDialColor=colors.surfaceContainer,selectorColor=colors.primary,
                    timeSelectorSelectedContainerColor=colors.primaryContainer,timeSelectorUnselectedContainerColor=colors.surfaceContainer))
        }
        if(selected in excluded) Caption("A reminder already uses this time.")
        if(remove!=null) TextButton(onClick=remove){Text(com.personalhealth.core.ui.appText("Remove time"),color=MaterialTheme.colorScheme.error)}
    }
}
