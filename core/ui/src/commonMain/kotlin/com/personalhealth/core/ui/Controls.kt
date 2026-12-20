package com.personalhealth.core.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.border
import androidx.compose.foundation.background
import androidx.compose.foundation.BorderStroke
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.foundation.clickable
import androidx.compose.runtime.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.personalhealth.core.designsystem.*

@Composable fun Heading(text: String, modifier: Modifier = Modifier) {
    Text(appText(text), modifier.semantics { heading() }, style = MaterialTheme.typography.headlineLarge)
}
@Composable fun Caption(text: String) {
    Text(appText(text), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
}
@Composable fun SectionTitle(text: String) {
    Text(appText(text), Modifier.semantics { heading() }, style = MaterialTheme.typography.titleMedium)
}
@Composable fun Kicker(text: String) {
    Text(appText(text), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
}
@Composable fun Panel(modifier:Modifier=Modifier, content: @Composable ColumnScope.() -> Unit) {
    GlassSurface(modifier) {
        Column(Modifier.padding(horizontal=14.dp, vertical=8.dp), verticalArrangement=Arrangement.spacedBy(5.dp), content=content)
    }
}

@Composable fun SettingLine(label:String, value:String, onClick:()->Unit, expanded:Boolean?=null,
                           valueColor:Color?=null, valueBackground:Color?=null) {
    val colors=MaterialTheme.colorScheme
    val shape=RoundedCornerShape(16.dp)
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val title = appText(label)
    val choice = appText(value)
    val description = appTextFormat(if (expanded == true) "Hide %s options" else "Change %s", title)
    val state = appText(if (expanded == true) "Expanded" else "Collapsed")
    val color by animateColorAsState(when {
        pressed -> colors.surfaceContainerHigh
        expanded == true -> colors.primaryContainer.copy(alpha = .50f)
        else -> colors.surfaceContainer.copy(alpha = .60f)
    }, tween(DurationFast), label = "Field selection")
    val arrow by animateFloatAsState(if (expanded == true) 180f else 0f,
        reducedSpec(tween(DurationStandard, easing = EaseInOut), true), label = "Field disclosure")
    val textStyle = MaterialTheme.typography
    val measure = androidx.compose.ui.text.rememberTextMeasurer()
    Row(Modifier.fillMaxWidth().clip(shape).background(color)
        .clickable(interactionSource=interaction, role=Role.Button, onClickLabel=description, onClick=onClick)
        .semantics { if (expanded != null) stateDescription = state }
        .heightIn(min=56.dp).padding(horizontal=13.dp, vertical=10.dp),
        verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(8.dp)) {
        BoxWithConstraints(Modifier.weight(1f)) {
            val required = measure.measure(title, textStyle.titleSmall, softWrap=false).size.width +
                measure.measure(choice, textStyle.bodyLarge, softWrap=false).size.width
            val valueText: @Composable () -> Unit = {
                Text(choice, if (valueBackground == null) Modifier else Modifier.clip(RoundedCornerShape(9.dp))
                    .background(valueBackground).padding(horizontal=7.dp, vertical=2.dp),
                    color=valueColor ?: colors.primary, style=textStyle.bodyLarge)
            }
            if (required + with(LocalDensity.current) { 30.dp.roundToPx() } > constraints.maxWidth) {
                Column(verticalArrangement=Arrangement.spacedBy(3.dp)) {
                    Text(title,style=textStyle.titleSmall)
                    valueText()
                }
            } else Row(Modifier.fillMaxWidth(), verticalAlignment=Alignment.CenterVertically,
                horizontalArrangement=Arrangement.SpaceBetween) {
                Text(title, style=textStyle.titleSmall)
                valueText()
            }
        }
        Glyph(if (expanded == null) Symbol.Chevron else Symbol.Down,
            Modifier.graphicsLayer { rotationZ = arrow }, size=17.dp, tint=colors.primary)
    }
}

@Composable fun ActionAffordance(expanded:Boolean?=null) {
    val colors=MaterialTheme.colorScheme
    val rotation by animateFloatAsState(
        targetValue = if (expanded == true) 180f else 0f,
        animationSpec = reducedSpec(tween(DurationStandard, easing = EaseInOut), isPosition = true),
        label = "Disclosure arrow",
    )
    Box(Modifier.size(26.dp),
        contentAlignment=Alignment.Center) {
        Glyph(if(expanded==null) Symbol.Chevron else Symbol.Down,
            Modifier.graphicsLayer { rotationZ = rotation },
            size=17.dp,tint=colors.primary)
    }
}

@Composable fun Field(label: String, value: String, change: (String)->Unit, single: Boolean = true,
                      trailing: (@Composable () -> Unit)? = null, placeholder: String? = null,
                      keyboard: KeyboardOptions = KeyboardOptions(imeAction = if(single) ImeAction.Done else ImeAction.Default)) {
    val colors=MaterialTheme.colorScheme
    val interaction=remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val shape=RoundedCornerShape(15.dp)
    val visibleLabel=appText(label)
    BasicTextField(value,change,modifier=Modifier.fillMaxWidth().semantics { contentDescription=visibleLabel },
        singleLine=single,interactionSource=interaction,keyboardOptions=keyboard,
        textStyle=MaterialTheme.typography.bodyLarge.copy(color=colors.onSurface),cursorBrush=SolidColor(colors.primary),
        decorationBox={editor ->
            Row(Modifier.fillMaxWidth().clip(shape).background(colors.surfaceContainer)
                .border(1.dp,if(focused) colors.primary else colors.outlineVariant.copy(alpha=.45f),shape)
                .heightIn(min=58.dp).padding(start=12.dp,end=if(trailing==null) 12.dp else 4.dp,top=7.dp,bottom=7.dp),
                verticalAlignment=Alignment.CenterVertically) {
                Column(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(2.dp)) {
                    Text(appText(label),style=MaterialTheme.typography.labelMedium,color=if(focused) colors.primary else colors.onSurfaceVariant)
                    Box {
                        if(value.isEmpty() && placeholder!=null) Text(appText(placeholder),color=colors.onSurfaceVariant,style=MaterialTheme.typography.bodyLarge)
                        editor()
                    }
                }
                trailing?.invoke()
            }
        })
}
@Composable fun Choices(options: List<String>, selected: Set<String>, pick: (String)->Unit) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        options.forEach { label ->
            FilterChip(selected = label in selected, onClick = { pick(label) }, label = { Text(appText(label)) },
                shape = RoundedCornerShape(13.dp),
                leadingIcon = if (label in selected) {{ Glyph(Symbol.Check, size = 15.dp) }} else null)
        }
    }
}
@Composable fun Actions(content: @Composable FlowRowScope.() -> Unit) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(3.dp), content = content)
}
@Composable fun Action(text: String, onClick: ()->Unit, enabled: Boolean = true) {
    OutlinedButton(onClick = onClick, enabled = enabled, shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)) { Text(appText(text)) }
}
@Composable fun FlowButton(onClick:()->Unit, modifier:Modifier=Modifier, enabled:Boolean=true, content:@Composable RowScope.()->Unit) {
    val source=remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed && enabled) .98f else 1f,
        reducedSpec(spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessHigh), isPosition = true), label = "Button press")
    val shape=RoundedCornerShape(50)
    val fill = if (enabled) Modifier.background(Brush.horizontalGradient(listOf(PrimaryActionStart, PrimaryActionEnd))) else Modifier
    Button(onClick=onClick,enabled=enabled,shape=shape,interactionSource=source,colors=PrimaryActionGradientButtonColors(),
        modifier=modifier.heightIn(min=50.dp).graphicsLayer { scaleX=scale; scaleY=scale }.clip(shape).then(fill),content=content)
}

@Composable fun Primary(text: String, enabled: Boolean = true, onClick: ()->Unit) {
    FlowButton(onClick = onClick, enabled = enabled, modifier = Modifier.fillMaxWidth().heightIn(min = 50.dp)) { Text(appText(text), fontWeight = FontWeight.Bold) }
}
@Composable fun Toggle(text: String, checked: Boolean, change: (Boolean)->Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = 52.dp).toggleable(checked, role = Role.Switch, onValueChange = change),
        horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(appText(text), Modifier.weight(1f)); Switch(checked = checked, onCheckedChange = null)
    }
}

@Composable fun ReminderStyle(alert:Boolean, ringing:Boolean, change:(Boolean,Boolean)->Unit) {
    val language = LocalAppLanguage.current
    val modes=listOf("Off","Notification","Ringing alarm")
    SettingMenu("Alert",alertLabel(alert,ringing),modes,
        symbol={when(it){"Off"->Symbol.Plan;"Notification"->Symbol.Bell;else->Symbol.Clock}},
        detail={com.personalhealth.core.model.localizedCopy(when(it){"Off"->"Keep it in your plan";"Notification"->"Show a device notification";else->"Play an alarm at the scheduled time"}, language)}){change(it!="Off",it=="Ringing alarm")}
}

fun alertLabel(enabled:Boolean,ringing:Boolean)=when { !enabled->"Off";ringing->"Ringing alarm";else->"Notification" }
