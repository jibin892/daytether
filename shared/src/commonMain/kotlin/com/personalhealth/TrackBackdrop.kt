package com.personalhealth

import androidx.compose.foundation.layout.BoxScope
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import com.personalhealth.core.domain.RoutineTrack
import com.personalhealth.core.ui.GlassBackdrop
import com.personalhealth.core.ui.GlassPalette

private val pearl = GlassPalette(Color(0xFFF5F5F1), Color(0xFFE5E9E6), Color(0xFFA6BFBE))
private val graphite = GlassPalette(Color(0xFF1A2228), Color(0xFF101619), Color(0xFF44575F))
private val celadon = GlassPalette(Color(0xFFEDF3EB), Color(0xFFDBE9E0), Color(0xFF93BFA7))
private val pine = GlassPalette(Color(0xFF162521), Color(0xFF101C19), Color(0xFF406754))
private val blush = GlassPalette(Color(0xFFF7F1ED), Color(0xFFEEDFDA), Color(0xFFCEA79F))
private val garnet = GlassPalette(Color(0xFF282024), Color(0xFF1C1519), Color(0xFF70505A))

@Composable internal fun TrackBackdrop(
    track: RoutineTrack,
    contentInsets: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit
) {
    val dark = MaterialTheme.colorScheme.background.luminance() < .4f
    val palette = when (track) {
        RoutineTrack.NEUTRAL -> if (dark) graphite else pearl
        RoutineTrack.ON_TRACK -> if (dark) pine else celadon
        RoutineTrack.LOW_EVENING_PROGRESS, RoutineTrack.RESTART -> if (dark) garnet else blush
    }
    GlassBackdrop(palette, contentInsets, content)
}
