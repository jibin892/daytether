package com.personalhealth.feature.onboarding

import androidx.compose.animation.core.Animatable
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.personalhealth.core.model.AppLanguage
import com.personalhealth.core.designsystem.*
import com.personalhealth.core.ui.*

@Composable
fun Welcome(language: AppLanguage, changeLanguage: (AppLanguage) -> Unit, start: () -> Unit, skip: () -> Unit) {
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val book = LocalBookColumns.current
        val sideBySide = book != null || maxWidth >= 660.dp && LocalDensity.current.fontScale < 1.65f
        val languagePicker: @Composable () -> Unit = {
            SettingMenu("Language", language.nativeName, AppLanguage.entries.map { it.nativeName }) { selected ->
                AppLanguage.entries.firstOrNull { it.nativeName == selected }?.let(changeLanguage)
            }
        }
        val actions: @Composable () -> Unit = {
            FormSubmit("Get started", true, cancel = skip, cancelLabel = "Skip intro") {
                start()
            }
        }
        val introduction: @Composable () -> Unit = {
            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(if (sideBySide) 18.dp else 12.dp)) {
                Text(
                    appText("Everyday care, made easier."),
                    style = if (sideBySide) MaterialTheme.typography.displayMedium else MaterialTheme.typography.headlineLarge,
                    modifier = Modifier.semantics { heading() }
                )
                Text(
                    appText("Plan your day and check in on someone you love. Choose what to remember and when."),
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (sideBySide) actions()
            }
        }
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(18.dp)) {
            if (sideBySide) Box(Modifier.widthIn(max = 340.dp).align(Alignment.End)) { languagePicker() }
            else languagePicker()
            if (sideBySide) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(book?.gap ?: 36.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    Box(if (book == null) Modifier.weight(1f) else Modifier.width(book.firstWidth)) { introduction() }
                    Box(Modifier.weight(1f)) { WelcomeStory() }
                }
            } else {
                introduction()
                WelcomeStory()
                actions()
            }
        }
    }
}

@Composable
private fun WelcomeStory() {
    val reduced = prefersReducedMotion()
    val reveal = remember { Animatable(if (reduced) 1f else 0f) }
    LaunchedEffect(reduced) {
        if (reduced) reveal.snapTo(1f) else reveal.animateTo(1f, tween(DurationSlow, easing=EaseOut))
    }
    Column(verticalArrangement=Arrangement.spacedBy(12.dp)) {
        GlassSurface(Modifier.graphicsLayer {
            alpha = reveal.value
            translationY = (1f - reveal.value) * 12.dp.toPx()
        }, accent = true) {
            Column(Modifier.fillMaxWidth().padding(18.dp), verticalArrangement=Arrangement.spacedBy(14.dp)) {
                Kicker("A day with Daytether")
                ExampleReminder(Form.Water, "Drink water", "Me", "8:00 AM")
                HorizontalDivider(color=MaterialTheme.colorScheme.outlineVariant)
                ExampleReminder(Form.Care, "Check in with Mum", "Family", "1:30 PM")
                HorizontalDivider(color=MaterialTheme.colorScheme.outlineVariant)
                ExampleReminder(Form.Move, "Take a walk", "Me", "6:00 PM")
            }
        }
        Caption("Add family members later from the Family tab. Your plan stays on this device unless you choose to share.")
    }
}

@Composable
private fun ExampleReminder(art: Form, title: String, person: String, time: String) {
    Row(verticalAlignment=Alignment.CenterVertically, horizontalArrangement=Arrangement.spacedBy(12.dp)) {
        FormArt(art, Modifier.size(44.dp))
        Column(Modifier.weight(1f)) {
            Text(appText(title), style=MaterialTheme.typography.titleMedium)
            Caption(appText(time) + " · " + appText(person))
        }
    }
}
