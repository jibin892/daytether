package com.personalhealth

import com.personalhealth.core.designsystem.LocalOpaqueSurfaces
import com.personalhealth.core.designsystem.prefersReducedMotion

import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.scrollable
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import kotlin.math.roundToInt
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import com.personalhealth.core.domain.RoutineTrack
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.dropShadow
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.shadow.Shadow
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.*
import com.personalhealth.core.ui.*
import com.personalhealth.core.designsystem.*
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.shape.CircleShape

/** A separating or occluding feature, in physical window pixels. */
data class WindowFold(val vertical: Boolean, val start: Int, val end: Int)

internal enum class Page(val title:String, val symbol: Symbol) {
    TODAY("Today",Symbol.Sun), PLAN("Plan",Symbol.Plan), FAMILY("Family",Symbol.People), ME("Me",Symbol.Person),
    WEEK("Week",Symbol.Calendar), HISTORY("History",Symbol.History), REMINDERS("Reminders",Symbol.Bell),
    UPDATES("Family updates",Symbol.Share), EDITOR("Edit",Symbol.Edit), LOG("Record",Symbol.Check)
}
internal val tabs = listOf(Page.TODAY, Page.PLAN, Page.FAMILY, Page.ME)

@Composable private fun Destination(page: Page, active: Boolean, horizontal: Boolean, action: () -> Unit, modifier: Modifier = Modifier) {
    val scheme=MaterialTheme.colorScheme
    val ink by animateColorAsState(if(active) scheme.primary else scheme.onSurfaceVariant, tween(160))
    val fill by animateColorAsState(if(active) scheme.surfaceContainerLow.copy(alpha=.92f) else Color.Transparent, tween(160))
    val lift by animateFloatAsState(if(active && !prefersReducedMotion()) 1.07f else 1f, tween(160))
    val touch=modifier.clip(RoundedCornerShape(16.dp)).selectable(active,role=Role.Tab,onClick=action)
    if(horizontal) {
        Row(touch.fillMaxWidth().background(fill).heightIn(min=48.dp).padding(horizontal=12.dp,vertical=8.dp),
            horizontalArrangement=Arrangement.spacedBy(10.dp),verticalAlignment=Alignment.CenterVertically) {
            Glyph(page.symbol,tint=ink); Text(appText(page.title),color=ink,style=MaterialTheme.typography.labelLarge)
        }
    } else {
        Column(touch.heightIn(min=56.dp), horizontalAlignment=Alignment.CenterHorizontally,
            verticalArrangement=Arrangement.spacedBy(3.dp,Alignment.CenterVertically)) {
            Box(Modifier.size(48.dp,27.dp).background(fill,CircleShape),contentAlignment=Alignment.Center) {
                Glyph(page.symbol,Modifier.graphicsLayer { scaleX=lift;scaleY=lift },size=20.dp,tint=ink)
            }
            Text(appText(page.title),color=ink,style=MaterialTheme.typography.labelMedium)
        }
    }
}

private val dockVerticalMargin = 10.dp

@Composable private fun FloatingDock(
    selected: Page, navigate: (Page) -> Unit, height: Dp, contentLayer: GraphicsLayer?, sourceOrigin: () -> Offset,
    frost: BlurEffect, modifier: Modifier = Modifier
) {
    val colors = MaterialTheme.colorScheme
    val dark = colors.background.luminance() < .4f
    val capsule = CircleShape
    val tint = if (LocalOpaqueSurfaces.current) colors.surfaceContainerLow else if (dark) Color(0xFF172422).copy(alpha = .69f) else Color(0xFFFAFCF9).copy(alpha = .66f)
    val rim = Brush.linearGradient(listOf(Color.White.copy(alpha = if (dark) .43f else .96f),
        colors.outline.copy(alpha = .19f), Color.White.copy(alpha = if (dark) .27f else .79f)))
    val thumb = Brush.verticalGradient(listOf(
        if (dark) Color(0xFF526360) else Color(0xFFFCFFFD),
        if (dark) Color(0xFF334844) else Color(0xFFE0EEE8)))
    var dockOrigin by remember { mutableStateOf(Offset.Zero) }
    BoxWithConstraints(modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = dockVerticalMargin)
        .height(height).dropShadow(capsule, Shadow(13.dp, Color.Black.copy(alpha = if (dark) .30f else .13f),
            offset = DpOffset(0.dp, 4.dp), spread = (-3).dp))
        .dropShadow(capsule, Shadow(2.dp, Color.Black.copy(alpha = .10f), offset = DpOffset(0.dp, 1.dp)))
        .clip(capsule).onGloballyPositioned { dockOrigin = it.positionInRoot() }.backdropPatch()) {
        if (contentLayer != null) Spacer(Modifier.matchParentSize().graphicsLayer { renderEffect = frost }.drawBehind {
            val delta = sourceOrigin() - dockOrigin
            translate(delta.x, delta.y) { drawLayer(contentLayer) }
        })
        BoxWithConstraints(Modifier.fillMaxSize().background(tint).border(1.dp, rim, capsule).padding(6.dp)) {
            val width = maxWidth / tabs.size
            val offset by animateDpAsState(width * tabs.indexOf(selected).coerceAtLeast(0),
                if (prefersReducedMotion()) androidx.compose.animation.core.snap() else spring(dampingRatio=Spring.DampingRatioNoBouncy,stiffness=Spring.StiffnessMedium),label="Selected tab")
            Box(Modifier.offset { IntOffset(offset.roundToPx(), 0) }.width(width).fillMaxHeight()
                .dropShadow(capsule, Shadow(4.dp, Color.Black.copy(alpha = if (dark) .23f else .13f), offset = DpOffset(0.dp, 2.dp)))
                .background(thumb, capsule).border(1.dp, rim, capsule))
            Row(Modifier.fillMaxSize().selectableGroup()) {
                for (tab in tabs) {
                    val active = tab == selected
                    val ink by animateColorAsState(if (active) colors.primary else colors.onSurfaceVariant, tween(160))
                    Column(Modifier.weight(1f).fillMaxHeight().clip(capsule).selectable(active, role=Role.Tab, onClick={navigate(tab)}),
                        horizontalAlignment=Alignment.CenterHorizontally, verticalArrangement=Arrangement.spacedBy(2.dp,Alignment.CenterVertically)) {
                        Glyph(tab.symbol, size=21.dp, tint=ink)
                        Text(appText(tab.title), color=ink, style=if(active) MaterialTheme.typography.labelLarge else MaterialTheme.typography.labelMedium)
                    }
                }
            }
        }
    }
}

@Composable private fun ScrollEdge(scroll: ScrollState, modifier: Modifier = Modifier) {
    Spacer(modifier.fillMaxWidth().height(24.dp).graphicsLayer {
        alpha = (scroll.value / 14.dp.toPx()).coerceIn(0f, 1f)
    }.backdropPatch(feather = true))
}

private class ScrollTitle {
    var content: LayoutCoordinates? = null
    var text by mutableStateOf("")
        private set
    var bottom by mutableIntStateOf(Int.MAX_VALUE)
        private set

    fun measure(label: String, title: LayoutCoordinates) {
        val page = content?.takeIf { it.isAttached && title.isAttached } ?: return
        text = label
        bottom = page.localPositionOf(title, Offset(0f, title.size.height.toFloat())).y.roundToInt()
    }
}

@Composable private fun CompactHeader(title: String, scroll: ScrollState, width: Dp, gutter: Dp,
    back: (() -> Unit)?, add: (() -> Unit)?) {
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.fillMaxWidth().backdropPatch().scrollable(scroll, Orientation.Vertical, reverseDirection = true),
            contentAlignment = Alignment.Center) {
            Row(Modifier.widthIn(max = width).fillMaxWidth().heightIn(min = 50.dp)
                .padding(horizontal = gutter),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                if (back != null) IconButton(onClick = back, modifier = Modifier.size(48.dp)) { Glyph(Symbol.Back, description = "Back") }
                Text(title, Modifier.weight(1f).semantics { heading() }, style = MaterialTheme.typography.titleMedium)
                if (add != null) IconButton(onClick = add) {
                    Glyph(Symbol.Plus, description = "Add a routine", tint = MaterialTheme.colorScheme.primary)
                }
            }
        }
        Spacer(Modifier.fillMaxWidth().height(14.dp).backdropPatch(feather = true))
    }
}

@Composable internal fun JournalShell(
    ready: Boolean, page: Page, section: Page, fold: WindowFold?, back: (() -> Unit)?,
    navigate: (Page)->Unit, scroll: ScrollState, companion: @Composable ()->Unit, track: RoutineTrack = RoutineTrack.NEUTRAL,
    safeInsets: WindowInsets = WindowInsets.safeDrawing, onAddRoutine: (() -> Unit)? = null,
    showingWelcome: Boolean = false, backdropBlur: Boolean = false, feedback: @Composable () -> Unit = {},
    content: @Composable ColumnScope.(Boolean)->Unit
) {
    val colors=MaterialTheme.colorScheme
    val opaque = LocalOpaqueSurfaces.current
    val blurDensity = LocalDensity.current
    val modalFrost = remember(blurDensity) { with(blurDensity) { BlurEffect(10.dp.toPx(), 10.dp.toPx(), TileMode.Clamp) } }
    Surface(Modifier.fillMaxSize(),color=colors.background) {
        val hasStatusBar = safeInsets.getTop(LocalDensity.current) > 0
        TrackBackdrop(track, Modifier.windowInsetsPadding(safeInsets.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal)).imePadding()) {
            var windowOrigin by remember { mutableStateOf(Offset.Zero) }
            BoxWithConstraints(Modifier.fillMaxSize().graphicsLayer {
                renderEffect = if (!opaque && backdropBlur && modalFrost.isSupported()) modalFrost else null
            }.onGloballyPositioned { windowOrigin=it.positionInWindow() }) {
                val density=LocalDensity.current
                // Leave the scroll viewport edge-to-edge. Interactive controls stay above the bottom safe area.
                val safeBottom=safeInsets.exclude(WindowInsets.ime).asPaddingValues().calculateBottomPadding().coerceAtMost(maxHeight)
                val width=maxWidth; val height=maxHeight-safeBottom
                val extent=if(fold?.vertical==true) width else height
                val offset=if(fold?.vertical==true) windowOrigin.x else windowOrigin.y
                val before=with(density){((fold?.start ?: 0)-offset).toDp()}.coerceIn(0.dp,extent)
                val after=with(density){((fold?.end ?: 0)-offset).toDp()}.coerceIn(0.dp,extent)
                val split=fold!=null && before>0.dp && after<extent
                val book=split && fold.vertical
                val twoPages=book && before>=224.dp && width-after>=260.dp
                val bookSetup = twoPages && !ready && before >= 300.dp && width-after >= 320.dp && density.fontScale < 1.65f
                val tabletop=split && !book
                val useLower=tabletop && (height-after>=230.dp || height-after>=before)
                val top=if(useLower) after else 0.dp
                val bottom=if(tabletop && !useLower) height-before else 0.dp
                val useRight=book && !twoPages && width-after>before
                val left=if(useRight || (twoPages && !bookSetup)) after else 0.dp
                val right=if(book && !twoPages && !useRight) width-before else 0.dp
                val contentWidth=width-left-right
                val paneHeight=height-top-bottom
                val standardRail=ready && !twoPages && contentWidth>=640.dp && paneHeight>=310.dp
                val railWidth=if(standardRail) { if(contentWidth>=1200.dp) 176.dp else 80.dp } else 0.dp
                val sideFocus=twoPages && paneHeight>=480.dp && ready
                val upperFocus=tabletop && useLower && before>=190.dp && ready
                val phoneTabs=ready && page in tabs && !standardRail && !twoPages
                val dockHeight=if(density.fontScale>1.45f) 78.dp else 68.dp
                val dockInset=if(phoneTabs && bottom==0.dp) safeBottom else 0.dp
                val dockClearance=if(phoneTabs) dockHeight + dockVerticalMargin*2 + dockInset else 0.dp
                val editing=page==Page.EDITOR || page==Page.LOG || page==Page.REMINDERS
                val actions=remember(page,ready){FormActionHost()}
                val available = contentWidth - railWidth
                val wideForm = available >= 600.dp
                val portraitWindow = paneHeight + WindowInsets.ime.asPaddingValues().calculateBottomPadding() >= width
                val centeredWelcome = showingWelcome && wideForm
                val tabletSetup = !ready && wideForm && !split
                val portraitSetup = tabletSetup && !showingWelcome && portraitWindow
                val portraitReader = ready && standardRail && !split && portraitWindow
                val tabletDetail = ready && back != null && (standardRail || twoPages)
                val centerForm = centeredWelcome || (tabletSetup && paneHeight >= 540.dp)
                val actionsBelowSetup = tabletSetup && centerForm && !showingWelcome
                val dockActions = (editing || !ready) && !centerForm && paneHeight>=280.dp
                val full=page in tabs || page == Page.UPDATES || !ready
                val gutter=when {bookSetup -> 16.dp; available<350.dp -> 14.dp; available<620.dp -> 20.dp;else -> 32.dp}
                val pageWidth = when {
                    bookSetup -> available
                    showingWelcome -> 960.dp
                    portraitSetup -> 640.dp
                    tabletSetup -> 1000.dp
                    portraitReader -> 704.dp
                    full -> 1170.dp
                    tabletDetail -> 704.dp
                    else -> 650.dp
                }
                // Keep one composition position for the page at every size and posture.
                Column(Modifier.fillMaxSize().absolutePadding(left=left+railWidth,right=right,top=top,bottom=bottom + safeBottom - dockInset),
                    verticalArrangement = if (tabletDetail && editing && dockActions) Arrangement.Center else Arrangement.Top) {
                    Box(Modifier.weight(1f, fill = !(wideForm && dockActions)).fillMaxWidth(),contentAlignment=Alignment.TopCenter) {
                        val firstPaneWidth = if (LocalLayoutDirection.current == LayoutDirection.Ltr) before else width - after
                        val bookColumns = if (bookSetup) BookColumns(firstPaneWidth - gutter - 12.dp, after - before + 24.dp) else null
                        val verticalGutter=if(paneHeight<420.dp) 10.dp else 16.dp
                        val title = remember(page, scroll, ready) { ScrollTitle() }
                        val showHeader by remember(title, scroll) { derivedStateOf { scroll.value > 0 && scroll.value >= title.bottom } }
                        val reportTitle = remember(title) { title::measure }
                        val formPlacement = if (centerForm)
                            Modifier.heightIn(min = paneHeight).wrapContentHeight(Alignment.CenterVertically)
                        else Modifier
                        val frost = remember(density) { with(density) { BlurEffect(10.dp.toPx(), 10.dp.toPx(), TileMode.Clamp) } }
                        val layer = if (!opaque && phoneTabs && frost.isSupported()) rememberGraphicsLayer() else null
                        var scrollOrigin by remember { mutableStateOf(Offset.Zero) }
                        val capture = if (layer == null) Modifier else Modifier.onGloballyPositioned { scrollOrigin = it.positionInRoot() }
                            .drawWithContent {
                                layer.record { this@drawWithContent.drawContent() }
                                drawLayer(layer)
                            }
                        Column(Modifier.widthIn(max=pageWidth).fillMaxWidth().then(capture).verticalScroll(scroll).then(formPlacement)
                            .onPlaced { title.content = it }
                            .padding(start=gutter,end=gutter,top=verticalGutter,bottom=verticalGutter + dockClearance),
                            verticalArrangement=Arrangement.spacedBy(10.dp)) {
                            if((back!=null && !editing && !tabletDetail) || (!ready && (!twoPages || bookSetup))) {
                                Row(Modifier.fillMaxWidth().heightIn(min=34.dp),verticalAlignment=Alignment.CenterVertically,
                                    horizontalArrangement=Arrangement.SpaceBetween) {
                                    if(ready && back!=null) TextButton(onClick=back) {
                                        Glyph(Symbol.Back,size=17.dp); Spacer(Modifier.width(7.dp));Text(com.personalhealth.core.ui.appText("Back"))
                                    } else Brand()
                                }
                            }
                            CompositionLocalProvider(LocalPageTitleBounds provides if (ready) reportTitle else null,
                                LocalBookColumns provides bookColumns,
                                LocalPageBack provides back.takeIf { tabletDetail },
                                LocalFormActionHost provides if(dockActions || actionsBelowSetup) actions else null,
                                LocalPickerPane provides PaddingValues.Absolute(left=if (bookSetup) after else left,top=top,right=right,bottom=bottom)) {
                                content(sideFocus || upperFocus)
                            }
                            if (actionsBelowSetup) actions.content?.let { draw ->
                                Box(Modifier.fillMaxWidth().padding(top = 8.dp), contentAlignment = Alignment.Center) {
                                    Box(Modifier.widthIn(max = 560.dp).fillMaxWidth()) { draw() }
                                }
                            }
                            Spacer(Modifier.height(4.dp))
                        }
                        if(hasStatusBar && !useLower) ScrollEdge(scroll, Modifier.align(Alignment.TopCenter))
                        androidx.compose.animation.AnimatedVisibility(ready && showHeader, Modifier.align(Alignment.TopCenter),
                            enter = fadeIn(tween(120)), exit = fadeOut(tween(90))) {
                            CompactHeader(title.text, scroll, pageWidth, gutter, back,
                                onAddRoutine.takeIf { page == Page.TODAY || page == Page.PLAN })
                        }
                        Box(Modifier.align(Alignment.BottomCenter).padding(horizontal=16.dp)
                            .padding(bottom=dockClearance + 8.dp)) { feedback() }
                        if(phoneTabs) FloatingDock(section,navigate,dockHeight,layer,{ scrollOrigin },frost,Modifier.align(Alignment.BottomCenter).padding(bottom=dockInset))
                    }
                    if(dockActions) actions.content?.let { draw ->
                        Box(Modifier.fillMaxWidth().absolutePadding(left = if (bookSetup) after else 0.dp),contentAlignment=Alignment.Center) {
                            Column(Modifier.widthIn(max = if (tabletDetail) pageWidth else 650.dp).fillMaxWidth()
                                .padding(horizontal = if (tabletDetail) gutter else 20.dp)) {
                                HorizontalDivider(color=colors.outlineVariant)
                                Spacer(Modifier.height(8.dp)); draw(); Spacer(Modifier.height(8.dp))
                            }
                        }
                    }
                }
                if(standardRail || (twoPages && !bookSetup)) {
                    val sidebar=if(twoPages) before else railWidth
                    val labels=sidebar>=145.dp
                    val sideLeft=if(twoPages) 0.dp else left
                    Box(Modifier.align(androidx.compose.ui.AbsoluteAlignment.TopLeft).absoluteOffset(x=sideLeft,y=top).width(sidebar).height(paneHeight)) {
                        val railScroll = rememberScrollState()
                        Column(Modifier.fillMaxSize().verticalScroll(railScroll).padding(if(labels) 18.dp else 6.dp),
                            verticalArrangement=Arrangement.spacedBy(8.dp),horizontalAlignment=if(labels) Alignment.Start else Alignment.CenterHorizontally) {
                            if(labels) Brand(colors.primary) else BrandMark(tint=colors.primary)
                            Spacer(Modifier.height(if(paneHeight<420.dp) 0.dp else 12.dp))
                            if(ready) Column(Modifier.fillMaxWidth().selectableGroup(),verticalArrangement=Arrangement.spacedBy(3.dp)) {
                                tabs.forEach { Destination(it,it==section,labels,{navigate(it)},Modifier.fillMaxWidth()) }
                            }
                            if(sideFocus) {
                                HorizontalDivider(color=colors.outlineVariant)
                                companion()
                            } else if(twoPages && !ready) {
                                FormArt(Form.Orbit,Modifier.fillMaxWidth().height(118.dp))
                            }
                        }
                        if (hasStatusBar && !useLower) ScrollEdge(railScroll, Modifier.align(Alignment.TopCenter))
                        VerticalDivider(Modifier.align(Alignment.CenterEnd),color=colors.outlineVariant)
                    }
                }
                if(upperFocus) {
                    Box(Modifier.fillMaxWidth().height(before).verticalScroll(rememberScrollState()).padding(14.dp),
                        contentAlignment=Alignment.TopCenter) { Box(Modifier.widthIn(max=560.dp)){ companion() } }
                } else if(tabletop && useLower && before>=100.dp) {
                    FormArt(Form.Orbit,Modifier.fillMaxWidth().height(before).padding(12.dp))
                }
            }
        }
    }
}
