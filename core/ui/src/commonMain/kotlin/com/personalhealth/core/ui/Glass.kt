package com.personalhealth.core.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.dropShadow
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.shadow.Shadow
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.toSize
import com.personalhealth.core.designsystem.DurationSlow
import com.personalhealth.core.designsystem.EaseOut

data class GlassPalette(val sky: Color, val floor: Color, val reflection: Color)

// The window owns the light field. Fixed chrome can sample its exact window coordinates.
private class BackdropPaint(val bounds: Size, sky: Color, floor: Color, reflection: Color) {
    private val span = bounds.minDimension
    private val base = Brush.linearGradient(
        listOf(sky, floor), start = Offset.Zero, end = Offset(bounds.width * .42f, bounds.height)
    )
    private val clear = reflection.copy(alpha = 0f)
    private val crest = lerp(reflection, Color.White, if (sky.luminance() < .4f) .11f else .62f)
    private val light = if (sky.luminance() >= .4f) Brush.radialGradient(
        0f to reflection.copy(alpha = .76f), .38f to reflection.copy(alpha = .62f),
        .68f to reflection.copy(alpha = .31f), .90f to reflection.copy(alpha = .075f), 1f to clear,
        center = Offset(bounds.width * .95f, span * .07f),
        radius = maxOf(span * 1.38f, bounds.height * .52f)
    ) else Brush.radialGradient(
        0f to reflection.copy(alpha = .07f),
        .36f to reflection.copy(alpha = .23f),
        .54f to reflection.copy(alpha = .53f),
        .66f to crest.copy(alpha = .67f),
        .76f to reflection.copy(alpha = .48f),
        .88f to reflection.copy(alpha = .12f),
        1f to clear,
        center = Offset(bounds.width * .85f + span * .51f, -span * .23f),
        radius = span * 1.54f
    )

    fun draw(scope: DrawScope) = with(scope) {
        drawRect(base, size = bounds)
        drawRect(light, size = bounds)
    }
}

private class Backdrop(val paint: State<BackdropPaint?>) {
    var origin by mutableStateOf(Offset.Zero)
}

private val LocalBackdrop = staticCompositionLocalOf<Backdrop?> { null }

@Composable fun GlassBackdrop(
    palette: GlassPalette,
    contentInsets: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit
) {
    var viewport by remember { mutableStateOf(IntSize.Zero) }
    val sky = animateColorAsState(palette.sky, tween(DurationSlow, easing = EaseOut))
    val floor = animateColorAsState(palette.floor, tween(DurationSlow, easing = EaseOut))
    val reflection = animateColorAsState(palette.reflection, tween(DurationSlow, easing = EaseOut))
    val backdrop = remember {
        Backdrop(derivedStateOf {
            if (viewport.width == 0 || viewport.height == 0) null
            else BackdropPaint(viewport.toSize(), sky.value, floor.value, reflection.value)
        })
    }
    CompositionLocalProvider(LocalBackdrop provides backdrop) {
        Box(Modifier.fillMaxSize().onSizeChanged { viewport = it }
            .onGloballyPositioned { backdrop.origin = it.positionInRoot() }
            .drawBehind { backdrop.paint.value?.draw(this) }) {
            Box(Modifier.fillMaxSize().then(contentInsets), content = content)
        }
    }
}

/** Repaint the window gradient at this exact position, including its current status transition. */
@Composable fun Modifier.backdropPatch(feather: Boolean = false): Modifier {
    val backdrop = LocalBackdrop.current ?: return this
    var origin by remember { mutableStateOf(Offset.Zero) }
    val maskLayer = if (feather) Modifier.graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen } else Modifier
    return this.onGloballyPositioned { origin = it.positionInRoot() }.then(maskLayer).drawWithCache {
        val mask = if (feather) Brush.verticalGradient(0f to Color.White, .22f to Color.White.copy(alpha = .93f),
            .70f to Color.White.copy(alpha = .29f), 1f to Color.Transparent) else null
        onDrawBehind {
            val source = origin - backdrop.origin
            clipRect { translate(-source.x, -source.y) { backdrop.paint.value?.draw(this) } }
            if (mask != null) drawRect(mask, blendMode = BlendMode.DstIn)
        }
    }
}

@Composable fun GlassSurface(
    modifier: Modifier = Modifier,
    accent: Boolean = false,
    content: @Composable () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    val dark = colors.surface.luminance() < .4f
    val radius = if (accent) 26.dp else 21.dp
    val shape = RoundedCornerShape(radius)
    if (com.personalhealth.core.designsystem.LocalOpaqueSurfaces.current || !accent) {
        Surface(modifier.fillMaxWidth(), shape = shape, color = colors.surfaceContainerLow,
            contentColor = colors.onSurface, content = content)
        return
    }
    // An elevation shadow can skip the center of its caster. That cutout shows through glass.
    // Paint the shadow separately and keep every shadow pixel outside the card face.
    Box(modifier.fillMaxWidth()) {
        if (accent) Box(Modifier.matchParentSize().drawWithCache {
            val outline = Path().apply {
                addRoundRect(RoundRect(0f, 0f, size.width, size.height, CornerRadius(radius.toPx())))
            }
            onDrawWithContent { clipPath(outline, ClipOp.Difference) { this@onDrawWithContent.drawContent() } }
        }.dropShadow(shape, Shadow(6.dp, Color.Black.copy(alpha = if (dark) .23f else .12f),
            offset = DpOffset(0.dp, 2.dp))))
        Surface(Modifier.fillMaxWidth(), shape = shape, color = Color.Transparent, contentColor = colors.onSurface) {
            Box(Modifier.fillMaxWidth().drawWithCache {
                val white = Color.White
                val ink = Color(0xFF344542)
                val tint = if (dark) Color(0xFFCADBD8).copy(alpha = if (accent) .055f else .065f)
                    else white.copy(alpha = if (accent) .23f else .36f)
                val face = Brush.linearGradient(
                    0f to white.copy(alpha = if (dark) .10f else .37f),
                    .42f to (if (dark) Color(0xFF10191D).copy(alpha = .12f) else white.copy(alpha = 0f)),
                    1f to white.copy(alpha = if (dark) .015f else .12f),
                    start = Offset.Zero, end = Offset(size.width * .73f, size.height)
                )
                val rim = Brush.linearGradient(
                    0f to white.copy(alpha = if (dark) .40f else .88f),
                    .23f to white.copy(alpha = if (dark) .23f else .87f),
                    .53f to (if (dark) white.copy(alpha = .055f) else ink.copy(alpha = .13f)),
                    .77f to (if (dark) white.copy(alpha = .11f) else ink.copy(alpha = .17f)),
                    1f to white.copy(alpha = if (dark) .30f else .68f),
                    start = Offset.Zero, end = Offset(size.width, size.height)
                )
                val bevel = Brush.verticalGradient(
                    0f to white.copy(alpha = if (dark) .11f else .32f),
                    .16f to white.copy(alpha = 0f),
                    .85f to white.copy(alpha = 0f),
                    1f to white.copy(alpha = if (dark) .11f else .44f)
                )
                val stroke = (if (accent) 1.2.dp else .8.dp).toPx()
                val bevelWidth = 2.dp.toPx()
                val curve = radius.toPx()
                fun DrawScope.edge(brush: Brush, width: Float) {
                    val half = width / 2
                    val edgeSize = Size(size.width - width, size.height - width)
                    if (edgeSize.minDimension > 0f) drawRoundRect(brush, Offset(half, half), edgeSize,
                        CornerRadius(curve - half), style = Stroke(width))
                }
                onDrawBehind {
                    drawRoundRect(tint, cornerRadius = CornerRadius(curve))
                    drawRoundRect(face, cornerRadius = CornerRadius(curve))
                    if (accent) edge(bevel, bevelWidth)
                    edge(rim, stroke)
                }
            }, propagateMinConstraints = true) { content() }
        }
    }
}
