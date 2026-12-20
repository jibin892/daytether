package com.personalhealth.core.designsystem

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.SpringSpec
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.snap
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf

// ═══════════════════════════════════════════════════════════════
// EASING CURVES
// From Emil Kowalski's audit standards - never approximate these values
// ═══════════════════════════════════════════════════════════════

/** Strong ease-out for entrances - starts fast, feels responsive */
val EaseOut = CubicBezierEasing(0.23f, 1f, 0.32f, 1f)

/** Strong ease-in-out for on-screen movement/morphing */
val EaseInOut = CubicBezierEasing(0.77f, 0f, 0.175f, 1f)

/** iOS-like drawer curve */
val EaseDrawer = CubicBezierEasing(0.32f, 0.72f, 0f, 1f)

/** Material standard easing */
val EaseStandard = CubicBezierEasing(0.4f, 0f, 0.2f, 1f)

/** Fast deceleration for quick feedback */
val EaseFast = CubicBezierEasing(0.4f, 0f, 1f, 1f)

// ═══════════════════════════════════════════════════════════════
// SPRING CONFIGURATIONS
// ═══════════════════════════════════════════════════════════════

/** Standard spring for UI transitions (selection, expand) */
val SpringStandard: SpringSpec<Float> = spring(
    dampingRatio = Spring.DampingRatioNoBouncy,
    stiffness = Spring.StiffnessMedium
)

/** Quick spring for press feedback (high stiffness, no bounce) */
val SpringQuick: SpringSpec<Float> = spring(
    dampingRatio = Spring.DampingRatioNoBouncy,
    stiffness = Spring.StiffnessHigh
)

/** Gentle spring for playful moments (low stiffness, subtle bounce) */
val SpringGentle: SpringSpec<Float> = spring(
    dampingRatio = Spring.DampingRatioMediumBouncy,
    stiffness = Spring.StiffnessLow
)

// ═══════════════════════════════════════════════════════════════
// DURATION TOKENS (milliseconds)
// ═══════════════════════════════════════════════════════════════

/** Press feedback - button press, card press */
const val DurationPress = 120

/** Fast color/ink transitions - tab switches, selection changes */
const val DurationFast = 160

/** Standard expand/collapse, card transitions */
const val DurationStandard = 200

/** Page transitions, backdrop, modals (exception to 300ms rule) */
const val DurationSlow = 280

/** Per-item stagger delay for group entrances */
const val DurationStagger = 60

/** Modals, drawers, sheets - documented exception up to 500ms */
const val DurationModal = 400

/** Toasts - Sonner-style */
const val DurationToast = 400

// ═══════════════════════════════════════════════════════════════
// REDUCED MOTION SUPPORT
// ═══════════════════════════════════════════════════════════════

/** CompositionLocal for reduced motion preference - provided by PersonalHealthTheme */
val LocalReduceMotion = staticCompositionLocalOf { false }

/** Read reduced motion preference */
@Composable
fun prefersReducedMotion(): Boolean = LocalReduceMotion.current

/**
 * Returns duration adjusted for reduced motion.
 * Position/scale animations: 0 (instant) when reduced
 * Color/opacity animations: original duration (kept for comprehension)
 */
@Composable
fun reducedDuration(original: Int, isPosition: Boolean = false): Int {
    val reduced = prefersReducedMotion()
    return if (reduced && isPosition) 0 else original
}

/**
 * Returns animation spec adjusted for reduced motion.
 * Position/scale: snap() when reduced
 * Color/opacity: original spec (kept for comprehension)
 */
@Composable
fun <T : Any> reducedSpec(
    originalSpec: AnimationSpec<T>,
    isPosition: Boolean = false
): AnimationSpec<T> {
    val reduced = prefersReducedMotion()
    return if (reduced && isPosition) snap() else originalSpec
}

/**
 * Returns stagger delay adjusted for reduced motion.
 * Zero delay when reduced.
 */
@Composable
fun reducedStagger(baseDelay: Int, index: Int): Int {
    val reduced = prefersReducedMotion()
    return if (reduced) 0 else baseDelay + DurationStagger
}
