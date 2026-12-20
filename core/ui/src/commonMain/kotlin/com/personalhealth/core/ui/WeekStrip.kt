package com.personalhealth.core.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.*
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.personalhealth.core.designsystem.*
import com.personalhealth.core.designsystem.DurationFast
import com.personalhealth.core.designsystem.DurationStandard
import com.personalhealth.core.designsystem.EaseFast
import com.personalhealth.core.designsystem.EaseOut
import com.personalhealth.core.designsystem.SpringQuick
import com.personalhealth.core.designsystem.SpringStandard
import com.personalhealth.core.domain.dateLabel
import com.personalhealth.core.domain.today
import com.personalhealth.core.domain.weekday
import com.personalhealth.core.model.localizedWeekdayShort
import com.personalhealth.core.model.localizedCopy

@Composable
fun PremiumWeekStrip(
    week: List<Pair<String, Int>>,
    selectedDate: String,
    onDayClick: (String) -> Unit,
    modifier: Modifier = Modifier,
    showRoutineIndicators: Boolean = true
) {
    val colors = MaterialTheme.colorScheme
    val language = LocalAppLanguage.current
    val scrollState = rememberScrollState()
    
    val reduced = prefersReducedMotion()
    GlassSurface(accent = true, modifier = modifier.fillMaxWidth().padding(vertical = 4.dp)) {
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val density = androidx.compose.ui.platform.LocalDensity.current
            val cellWidth = ((maxWidth - 40.dp) / 7).coerceAtLeast(48.dp * density.fontScale.coerceAtLeast(1f))
            val index = week.indexOfFirst { it.first == selectedDate }
            val center = with(density) { ((cellWidth + 4.dp) * index + 8.dp + cellWidth / 2 - maxWidth / 2).roundToPx() }
            LaunchedEffect(center, scrollState.maxValue) {
                if (index >= 0 && scrollState.maxValue != Int.MAX_VALUE) {
                    scrollState.scrollTo(center.coerceIn(0, scrollState.maxValue))
                }
            }
            
            Row(
                Modifier
                    .fillMaxWidth()
                    .horizontalScroll(scrollState)
                    .selectableGroup()
                    .padding(horizontal = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                week.forEach { (date, count) ->
                    val isSelected = date == selectedDate
                    val isToday = date == today()
                    val hasRoutines = count > 0
                    
                    // Press state
                    val interaction = remember { MutableInteractionSource() }
                    val pressed by interaction.collectIsPressedAsState()
                    val pressScale by animateFloatAsState(
                        targetValue = if (pressed && !reduced) 0.96f else 1f,
                        animationSpec = reducedSpec(SpringQuick, isPosition = true),
                        label = "Day press"
                    )
                    
                    val ink by animateColorAsState(
                        targetValue = if (isSelected) colors.onSecondaryContainer else colors.onSurfaceVariant,
                        animationSpec = tween(DurationFast, easing = EaseOut),
                        label = "Day text color"
                    )
                    
                    val bgColor by animateColorAsState(
                        targetValue = if (isSelected) colors.secondaryContainer else Color.Transparent,
                        animationSpec = tween(DurationFast, easing = EaseOut),
                        label = "Day background"
                    )
                    
                    val indicatorColor by animateColorAsState(
                        targetValue = if (isSelected) colors.onSecondaryContainer else colors.primary,
                        animationSpec = tween(DurationFast, easing = EaseOut),
                        label = "Indicator color"
                    )

                    val description = appTextFormat("%s, %s scheduled", localizedCopy(dateLabel(date), language), count) +
                        if (isToday) ", " + appText("Today") else ""
                    
                    Column(
                        Modifier
                            .width(cellWidth)
                            .clip(RoundedCornerShape(20.dp))
                            .background(bgColor)
                            .graphicsLayer {
                                scaleX = pressScale
                                scaleY = pressScale
                            }
                            .selectable(
                                selected = isSelected, role = Role.Tab,
                                interactionSource = interaction, indication = null,
                                onClick = { onDayClick(date) }
                            )
                            .semantics { contentDescription = description }
                            .heightIn(min = 72.dp)
                            .padding(vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterVertically),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        // Weekday label
                        Text(
                            localizedWeekdayShort(weekday(date) - 1, language),
                            style = MaterialTheme.typography.labelMedium.copy(
                                fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium
                            ),
                            color = ink
                        )
                        
                        // Day number
                        Text(
                            date.takeLast(2).toInt().toString(),
                            style = MaterialTheme.typography.titleMedium.copy(
                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.SemiBold
                            ),
                            color = ink
                        )
                        
                        // Today indicator (replaces dot for today)
                        if (isToday && !isSelected) {
                            Box(Modifier.size(6.dp).background(colors.primary, CircleShape))
                        }
                        // Routine indicator
                        else if (showRoutineIndicators && hasRoutines) {
                            // Animated dot with pulse when selected
                            Box(
                                Modifier
                                    .size(6.dp)
                                    .graphicsLayer {
                                        scaleX = if (isSelected) 1.2f else 1f
                                        scaleY = if (isSelected) 1.2f else 1f
                                    }
                                    .background(indicatorColor, CircleShape)
                            )
                        } else {
                            Spacer(Modifier.size(6.dp))
                        }
                    }
                }
            }
        }
    }
}

// Keep backward compatibility
@Composable
fun WeekStrip(week:List<Pair<String,Int>>, selectedDate:String, select:(String)->Unit) {
    PremiumWeekStrip(week, selectedDate, select)
}
