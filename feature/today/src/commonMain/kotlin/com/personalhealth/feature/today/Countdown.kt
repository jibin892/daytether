package com.personalhealth.feature.today

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import com.personalhealth.core.domain.nowMs
import com.personalhealth.core.ui.LocalAppLanguage
import com.personalhealth.core.ui.appText
import kotlinx.coroutines.delay

// Align ticks to the deadline, so a late frame or a trip to the background cannot accumulate drift.
@Composable
internal fun rememberCountdownClock(start: Long, end: Long?, now: Long, running: Boolean): State<Long> {
    if (!running) return rememberUpdatedState(now)
    return key(start, end) {
        val initial = remember { nowMs() }
        produceState(initial) {
            while (true) {
                val current = nowMs()
                value = current
                val delayMs = when {
                    current < start -> (start - current - 1) % 1_000L + 1
                    end != null && current < end -> (end - current - 1) % 1_000L + 1
                    else -> 60_000L - (current - (end ?: start)) % 60_000L
                }
                delay(delayMs)
            }
        }
    }
}

@Composable
internal fun CountdownDigits(label: String, remainingMs: Long, compact: Boolean, showHours: Boolean = true) {
    val seconds = (remainingMs.coerceAtLeast(0L) + 999) / 1_000
    val days = seconds / 86_400
    val hours = seconds / 3_600 % 24
    val minutes = seconds / 60 % 60
    val rest = seconds % 60
    val language = LocalAppLanguage.current
    fun pair(n: Long) = n.toString().padStart(2, '0')
    val digits = (if (showHours || seconds >= 3_600) pair(hours) + ":" else "") + pair(minutes) + ":" + pair(rest)
    val description = buildList {
        add(com.personalhealth.core.model.localizedCopy(label, language))
        fun unit(value: Long, name: String) {
            val template = if (value == 1L) "%s $name" else "%s ${name}s"
            add(com.personalhealth.core.model.localizedCopy(template, language).replaceFirst("%s", value.toString()))
        }
        if (days > 0) unit(days, "day")
        if (hours > 0) unit(hours, "hour")
        if (minutes > 0) unit(minutes, "minute")
        if (rest > 0 || seconds == 0L) unit(rest, "second")
    }.joinToString(", ")
    val typography = MaterialTheme.typography
    val style = (if (compact) typography.titleMedium else typography.headlineMedium).copy(fontFeatureSettings = "tnum")
    val color = if (compact) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.onSurface
    val measurer = rememberTextMeasurer()
    val digitWidthPx = remember(measurer, style) { ('0'..'9').maxOf { measurer.measure(it.toString(), style).size.width } }
    val digitWidth = with(LocalDensity.current) { digitWidthPx.toDp() }

    FlowRow(Modifier.clearAndSetSemantics { contentDescription = description },
        horizontalArrangement = Arrangement.spacedBy(6.dp), itemVerticalAlignment = Alignment.CenterVertically) {
        if (compact) Text(appText(label), style = typography.labelLarge, color = color)
        if (days > 0) Text(appText("${days}d"), style = style, color = color)
        CompositionLocalProvider(androidx.compose.ui.platform.LocalLayoutDirection provides androidx.compose.ui.unit.LayoutDirection.Ltr) {
            if (com.personalhealth.core.designsystem.prefersReducedMotion()) {
                Text(digits, style = style, color = color, softWrap = false)
            } else {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    digits.forEach { digit ->
                        if (digit == ':') {
                            Text(":", style = style, color = color)
                        } else {
                            AnimatedContent(targetState = digit, modifier = Modifier.width(digitWidth).clipToBounds(),
                                contentAlignment = Alignment.Center, transitionSpec = {
                                    val roll = tween<androidx.compose.ui.unit.IntOffset>(220, easing = FastOutSlowInEasing)
                                    (slideInVertically(roll) { -it } togetherWith slideOutVertically(roll) { it }).using(null)
                                }, label = "Countdown digit") {
                                Text(it.toString(), softWrap = false, style = style, color = color)
                            }
                        }
                    }
                }
            }
        }
    }
}
