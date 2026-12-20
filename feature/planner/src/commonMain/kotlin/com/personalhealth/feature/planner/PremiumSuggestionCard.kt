package com.personalhealth.feature.planner

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.TextButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.personalhealth.core.model.RoutineStarter
import com.personalhealth.core.domain.clockText
import com.personalhealth.core.ui.RoutineListRow
import com.personalhealth.core.ui.SectionTitle
import com.personalhealth.core.ui.appText
import com.personalhealth.core.ui.symbol

@Composable
fun PremiumSuggestionsSection(
    ideas: List<RoutineStarter>,
    onChoose: (RoutineStarter) -> Unit,
    modifier: Modifier = Modifier
) {
    if (ideas.isEmpty()) return
    var showAll by rememberSaveable { mutableStateOf(false) }
    val visible = if (showAll) ideas else ideas.take(3)

    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            SectionTitle("Suggested for you")
            Spacer(Modifier.weight(1f))
            if (ideas.size > 3) TextButton(onClick = { showAll = !showAll }) {
                Text(appText(if (showAll) "Show fewer" else "See all"))
            }
        }
        visible.forEach { idea ->
            RoutineListRow(
                symbol = idea.kind.symbol(),
                title = idea.title,
                detail = "${appText(idea.kind.label)} · ${clockText(idea.kind.minute)}",
                onClick = { onChoose(idea) }
            )
        }
    }
}
