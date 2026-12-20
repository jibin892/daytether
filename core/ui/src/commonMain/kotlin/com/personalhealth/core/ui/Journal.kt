package com.personalhealth.core.ui

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.EaseIn
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.tween
import androidx.compose.foundation.*
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.text.*
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import com.personalhealth.core.designsystem.*
import com.personalhealth.core.designsystem.DurationFast
import com.personalhealth.core.designsystem.DurationStandard
 import com.personalhealth.core.designsystem.EaseOut
import com.personalhealth.core.designsystem.SpringQuick
import com.personalhealth.core.designsystem.SpringStandard
import com.personalhealth.core.designsystem.prefersReducedMotion
import com.personalhealth.core.designsystem.reducedSpec
import com.personalhealth.core.model.ShareDestination
import com.personalhealth.core.model.AppLanguage
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.unit.IntOffset
import kotlin.math.roundToInt

@Composable fun DisplayClock(time:String, style:TextStyle) {
    val suffix=time.substringAfterLast(' ',"")
    val text=buildAnnotatedString {
        if(suffix=="AM" || suffix=="PM") {
            append(time.substringBeforeLast(' '))
            withStyle(SpanStyle(fontSize=(style.fontSize.value * .42f).coerceAtLeast(15f).sp,fontWeight=FontWeight.Medium,letterSpacing=0.sp)) { append(" ${appText(suffix)}") }
        } else append(time)
    }
    Text(text,style=style,textAlign=TextAlign.Start)
}

@Composable fun BrandMark(modifier: Modifier = Modifier, tint: Color = MaterialTheme.colorScheme.tertiary) {
    Canvas(modifier.size(31.dp,23.dp)) {
        val w=size.width; val h=size.height
        for(i in 0..2) {
            val x=.09f+i*.295f
            drawLine(tint, Offset(w*x,h*.8f),Offset(w*(x+.22f),h*.2f),w*.14f,StrokeCap.Round)
        }
    }
}
@Composable fun Brand(tint:Color = MaterialTheme.colorScheme.tertiary) {
    Row(horizontalArrangement=Arrangement.spacedBy(7.dp),verticalAlignment=Alignment.CenterVertically) {
        BrandMark(tint=tint)
        Text(appText("Daytether"),style=MaterialTheme.typography.titleMedium,fontWeight=FontWeight.Bold)
    }
}

val LocalPageBack = staticCompositionLocalOf<(() -> Unit)?> { null }
val LocalPageTitleBounds = staticCompositionLocalOf<((String, LayoutCoordinates) -> Unit)?> { null }

@Composable fun PageTitle(title: String, subtitle: String? = null, eyebrow:Boolean=false, action: (@Composable () -> Unit)? = null) {
    val report = LocalPageTitleBounds.current
    val bounds = if (report == null) Modifier else Modifier.onGloballyPositioned { report(title, it) }
    val titleBlock: @Composable (Modifier) -> Unit = { modifier ->
        Column(modifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
            if (eyebrow && subtitle != null) Text(appText(subtitle),style=MaterialTheme.typography.labelLarge,color=MaterialTheme.colorScheme.onSurfaceVariant)
            Heading(title, Modifier.fillMaxWidth())
            if (!eyebrow && subtitle != null) Caption(subtitle)
        }
    }
    val back = LocalPageBack.current
    if (action == null && back != null) {
        Row(Modifier.fillMaxWidth().then(bounds), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            IconButton(onClick = back, modifier = Modifier.size(48.dp)) { Glyph(Symbol.Back, description = "Back") }
            titleBlock(Modifier.weight(1f))
        }
    } else if (action == null) titleBlock(bounds) else BoxWithConstraints(Modifier.fillMaxWidth().then(bounds)) {
        if (maxWidth < 315.dp || LocalDensity.current.fontScale > 1.25f || (maxWidth < 480.dp && LocalAppLanguage.current != AppLanguage.ENGLISH)) {
            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                titleBlock(Modifier.fillMaxWidth())
                action()
            }
        } else Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Box(Modifier.weight(1f)) { titleBlock(Modifier) }
            action()
        }
    }
}

@Composable fun AddRoutineButton(click: () -> Unit) {
    FlowButton(onClick = click) {
        Glyph(Symbol.Plus, size = 17.dp)
        Spacer(Modifier.width(6.dp))
        Text(appText("Add a routine"))
    }
}

@Composable fun RoundAction(symbol: Symbol, description: String, click: () -> Unit) {
    FilledTonalIconButton(onClick = click, modifier = Modifier.size(48.dp)) { Glyph(symbol, description = description) }
}

@Composable fun Identity(symbol: Symbol, title: String, detail: String, modifier: Modifier = Modifier,
                         translateTitle: Boolean = false) {
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
        IconTile(symbol)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            if (translateTitle) SectionTitle(title)
            else Text(title, Modifier.semantics { heading() }, style = MaterialTheme.typography.titleMedium)
            Caption(detail)
        }
    }
}

@Composable fun RoutineListRow(symbol:Symbol, title:String, detail:String, onClick:()->Unit, modifier:Modifier=Modifier,
                               expanded:Boolean?=null, translateTitle:Boolean=false) {
    val colors=MaterialTheme.colorScheme
    val shape=RoundedCornerShape(16.dp)
    val interaction=remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val background by animateColorAsState(
        targetValue = if (pressed) colors.surfaceContainerHigh else colors.surfaceContainer.copy(alpha = .34f),
        animationSpec = tween(DurationFast, easing = EaseFast),
        label = "Routine row")
    val displayTitle = if (translateTitle) appText(title) else title
    Row(modifier.fillMaxWidth().clip(shape).background(background)
        .clickable(interactionSource=interaction,role=Role.Button,onClickLabel=appTextFormat(when(expanded) { true -> "Hide %s details"; false -> "Show %s details"; null -> "Open %s" }, displayTitle),onClick=onClick)
        .heightIn(min=58.dp).padding(horizontal=9.dp,vertical=6.dp),
        horizontalArrangement=Arrangement.spacedBy(12.dp),verticalAlignment=Alignment.CenterVertically) {
        IconTile(symbol,36.dp)
        Column(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(2.dp)) {
            Text(displayTitle,style=MaterialTheme.typography.titleMedium, maxLines = if (expanded == true || LocalDensity.current.fontScale > 1.2f) Int.MAX_VALUE else 2,
                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
            Text(appText(detail), style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        ActionAffordance(expanded)
    }
}

@Composable fun MenuRow(symbol: Symbol, label: String, onClick: () -> Unit) {
    val colors=MaterialTheme.colorScheme
    val shape=RoundedCornerShape(15.dp)
    val interaction=remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val background by animateColorAsState(
        targetValue = if (pressed) colors.surfaceContainerHigh else colors.surfaceContainer.copy(alpha = .34f),
        animationSpec = tween(DurationFast, easing = EaseFast),
        label = "Menu row")
    Row(Modifier.fillMaxWidth().clip(shape).background(background)
        .clickable(interactionSource=interaction,role=Role.Button,onClickLabel=appText(label),onClick=onClick)
        .padding(vertical = 5.dp, horizontal = 8.dp).heightIn(min = 46.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        IconTile(symbol, 34.dp)
        Text(appText(label), Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
        ActionAffordance()
    }
}

@Composable fun Cover(label:String, title:String, detail:String, button:String?=null, click:()->Unit={}) {
    FocusCard(label,appText(title),null,detail,button,click)
}

@Composable fun FocusCard(label:String,title:String,time:String?,detail:String,button:String?,click:()->Unit,form:Form=Form.Orbit,
                          status: (@Composable () -> Unit)? = null, onShare: ((ShareDestination) -> Unit)? = null,
                          onSkip: (() -> Unit)? = null, skipAvailable: Boolean = true,
                          skipLabel: String = "Skip", instagramAvailable: Boolean = false,
                          contactActions: (@Composable () -> Unit)? = null) {
    val colors=MaterialTheme.colorScheme
    GlassSurface(accent = true) {
        BoxWithConstraints(Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 15.dp)) {
            val large = LocalDensity.current.fontScale > 1.25f
            val artSize = (maxWidth * .24f).coerceAtMost(92.dp)
            val showArt = maxWidth >= 268.dp && !large
            val compact = maxWidth < 305.dp || large
            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
                    itemVerticalAlignment = Alignment.CenterVertically) {
                    if (status != null) status() else Kicker(label)
                    if (onShare != null) ShareShortcut(title, instagramAvailable, onShare)
                }
                Row(Modifier.fillMaxWidth(), verticalAlignment=Alignment.CenterVertically,
                    horizontalArrangement=Arrangement.spacedBy(12.dp)) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(title, style=MaterialTheme.typography.headlineMedium,
                            modifier=Modifier.semantics { heading() })
                        if (time != null) Row(verticalAlignment=Alignment.CenterVertically,
                            horizontalArrangement=Arrangement.spacedBy(6.dp)) {
                            Glyph(Symbol.Clock, size=18.dp, tint=colors.onSurfaceVariant)
                            DisplayClock(time,MaterialTheme.typography.titleLarge)
                        }
                        if (detail.isNotBlank()) Caption(detail)
                    }
                    if (showArt) FormArt(form, Modifier.size(artSize))
                }
                if (button != null) {
                    val completion: @Composable (Modifier) -> Unit = { width ->
                        if (onSkip != null && !large && !prefersReducedMotion()) {
                            key(title, time, detail) { SlideToComplete(title, click, width) }
                        } else FlowButton(click, width) { Text(appText(button)) }
                    }
                    val skip: @Composable () -> Unit = {
                        if (onSkip != null && skipAvailable) TextButton(onClick=onSkip,
                            modifier=Modifier.heightIn(min=48.dp),
                            colors=ButtonDefaults.textButtonColors(contentColor=colors.error)) {
                            Glyph(Symbol.Skip, size=17.dp)
                            Spacer(Modifier.width(5.dp))
                            Text(appText(skipLabel), style=MaterialTheme.typography.labelLarge)
                        }
                    }
                    if (compact || appText(skipLabel).length > 12 || LocalAppLanguage.current != AppLanguage.ENGLISH) {
                        completion(Modifier.fillMaxWidth())
                        if (onSkip != null && skipAvailable) Box(Modifier.align(Alignment.CenterHorizontally)) { skip() }
                    } else Row(Modifier.fillMaxWidth(), verticalAlignment=Alignment.CenterVertically,
                        horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                        completion(Modifier.weight(1f))
                        skip()
                    }
                }
                if (contactActions != null) {
                    HorizontalDivider(color=colors.outlineVariant)
                    contactActions()
                }
            }
        }
    }
}

@Composable
private fun SlideToComplete(title: String, complete: () -> Unit, modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    var dragOffset by remember { mutableFloatStateOf(0f) }
    var dragging by remember { mutableStateOf(false) }
    var finishAfterSettle by remember { mutableStateOf(false) }
    var trackMax by remember { mutableFloatStateOf(0f) }
    val slideDescription = appTextFormat("Slide or tap to complete %s", title)
    val currentComplete by rememberUpdatedState(complete)
    val latestTrackMax by rememberUpdatedState(trackMax)
    val thumbSize = 46.dp
    val thumb by animateFloatAsState(
        targetValue = dragOffset,
        animationSpec = if (dragging) snap() else SpringStandard,
        finishedListener = { value ->
            if (finishAfterSettle && value >= latestTrackMax * .72f) {
                finishAfterSettle = false
                currentComplete()
                dragOffset = 0f
            }
        },
        label = "Complete reminder",
    )
    BoxWithConstraints(
        modifier.fillMaxWidth().heightIn(min = 54.dp).clip(RoundedCornerShape(50))
            .background(colors.primaryContainer.copy(alpha = .78f))
            .clickable(role = Role.Button, onClick = { if (!finishAfterSettle) currentComplete() })
            .semantics { contentDescription = slideDescription },
        contentAlignment = Alignment.CenterStart,
    ) {
        val density = LocalDensity.current
        val maxDrag = with(density) { (maxWidth - thumbSize - 8.dp).toPx().coerceAtLeast(0f) }
        val latestMaxDrag by rememberUpdatedState(maxDrag)
        SideEffect { trackMax = maxDrag }
        val latestComplete by rememberUpdatedState(complete)
        val startInset = with(density) { 4.dp.roundToPx() }
        val dragState = rememberDraggableState { delta ->
            dragOffset = (dragOffset + delta).coerceIn(0f, latestMaxDrag)
        }
        val ready = maxDrag > 0f && thumb >= maxDrag * .72f
        val fillColor by animateColorAsState(
            if (ready) colors.primary.copy(alpha = .20f) else colors.primary.copy(alpha = .11f),
            label = "Completion progress",
        )
        val thumbColor by animateColorAsState(
            if (ready) colors.secondary else colors.primary,
            label = "Completion thumb",
        )
        val fillWidth = with(density) {
            (startInset + thumb + thumbSize.toPx()).coerceAtMost(maxWidth.toPx()).toDp()
        }
        Box(Modifier.align(Alignment.CenterStart).width(fillWidth).heightIn(min = 54.dp)
            .clip(RoundedCornerShape(50)).background(fillColor))
        AnimatedContent(
            targetState = ready,
            modifier = Modifier.align(Alignment.Center).padding(start = 52.dp, end = 8.dp),
            transitionSpec = {
                (fadeIn(tween(DurationFast, easing = EaseOut)) + slideInVertically(tween(DurationStandard, easing = EaseOut)) { it / 4 }) togetherWith
                    (fadeOut(tween(DurationFast, easing = EaseIn)) + slideOutVertically(tween(DurationFast, easing = EaseIn)) { -it / 4 })
            },
            label = "Completion instruction",
        ) { armed ->
            Text(
                appText(if (armed) "Release to complete" else "Slide to complete"),
                style = MaterialTheme.typography.labelLarge,
                color = colors.onPrimaryContainer,
                textAlign = TextAlign.Center,
            )
        }
        Box(
            Modifier.align(Alignment.CenterStart)
                .offset { IntOffset(startInset + thumb.roundToInt(), 0) }
                .size(thumbSize).clip(CircleShape).background(thumbColor)
                .draggable(
                    state = dragState,
                    orientation = Orientation.Horizontal,
                    reverseDirection = androidx.compose.ui.platform.LocalLayoutDirection.current == LayoutDirection.Rtl,
                    onDragStarted = { _ -> dragging = true },
                    onDragStopped = { _ ->
                        val completed = latestMaxDrag > 0f && dragOffset >= latestMaxDrag * .72f
                        dragging = false
                        if (completed && latestMaxDrag - dragOffset > 1f) {
                            finishAfterSettle = true
                            dragOffset = latestMaxDrag
                        } else {
                            finishAfterSettle = false
                            dragOffset = 0f
                            if (completed) latestComplete()
                        }
                    },
                ),
            contentAlignment = Alignment.Center,
        ) { Glyph(Symbol.Check, size = 21.dp, tint = colors.onPrimary) }
    }
}

/** Content widths in the safe area on either side of a separating book hinge. */
data class BookColumns(val firstWidth: Dp, val gap: Dp)
val LocalBookColumns = staticCompositionLocalOf<BookColumns?> { null }

/** Keep both slots composed when crossing the breakpoint so editable drafts survive resizing. */
@Composable fun Spread(first: @Composable ColumnScope.() -> Unit, second: @Composable ColumnScope.() -> Unit,
    forceSingleColumn: Boolean = false) {
    val book = LocalBookColumns.current
    Layout(content = {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp), content = first)
        Column(verticalArrangement = Arrangement.spacedBy(10.dp), content = second)
    }, modifier = Modifier.fillMaxWidth()) { children, constraints ->
        val width = constraints.maxWidth
        val wide = book != null || (!forceSingleColumn && width >= 660.dp.roundToPx() && fontScale < 1.65f)
        val gap = (book?.gap ?: if (wide) 22.dp else 10.dp).roundToPx().coerceAtMost(width)
        val firstWidth = book?.firstWidth?.roundToPx()?.coerceIn(0, width-gap)
            ?: if (wide) ((width-gap)*.45f).toInt() else width
        val secondWidth = if (wide) width-firstWidth-gap else width
        val a = children[0].measure(Constraints.fixedWidth(firstWidth))
        val b = children[1].measure(Constraints.fixedWidth(secondWidth))
        val verticalGap=if(a.height>0 && b.height>0) gap else 0
        layout(width, if (wide) maxOf(a.height,b.height) else a.height+verticalGap+b.height) {
            a.placeRelative(0,0); b.placeRelative(if(wide) firstWidth+gap else 0, if(wide) 0 else a.height+verticalGap)
        }
    }
}

@Composable fun FirstRoutineCard(title:String,detail:String,action:String,onAdd:()->Unit) {
    GlassSurface(accent=true) {
        Column(Modifier.padding(20.dp),verticalArrangement=Arrangement.spacedBy(8.dp)) {
            IconTile(Symbol.Plan,40.dp)
            Text(title,style=MaterialTheme.typography.headlineSmall)
            Caption(detail)
            FlowButton(onClick=onAdd) { Text(appText(action)) }
        }
    }
}
