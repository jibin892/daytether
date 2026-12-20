package com.personalhealth.core.ui

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.*
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.rememberTextMeasurer
import com.personalhealth.core.model.RoutineGroup
import com.personalhealth.core.model.Kind
import com.personalhealth.core.model.localizedCopy

/** Insets of the usable side of a separating hinge, in the physical window's coordinates. */
val LocalPickerPane = staticCompositionLocalOf { PaddingValues(0.dp) }
val LocalModalBackdropBlurRequest = staticCompositionLocalOf<((Boolean) -> Unit)?> { null }

@Composable fun ModalBackdropBlur() {
    val request = LocalModalBackdropBlurRequest.current
    DisposableEffect(request) {
        request?.invoke(true)
        onDispose { request?.invoke(false) }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable fun PickerPanel(
    title: String, dismiss: () -> Unit, headerAction: (@Composable () -> Unit)? = null,
    footer: (@Composable () -> Unit)? = null, body: @Composable ColumnScope.() -> Unit,
) {
    ModalBackdropBlur()
    val colors = MaterialTheme.colorScheme
    val visibleTitle = appText(title)
    val state = rememberBottomSheetState(
        initialValue = SheetValue.Hidden,
        enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
    )
    ModalBottomSheet(
        onDismissRequest = dismiss,
        sheetState = state,
        modifier = Modifier.padding(LocalPickerPane.current)
            .windowInsetsPadding(WindowInsets.statusBars.only(WindowInsetsSides.Top)).padding(top = 8.dp),
        sheetMaxWidth = 600.dp,
        shape = RoundedCornerShape(topStart = 26.dp, topEnd = 26.dp),
        containerColor = colors.surfaceContainerLow, contentColor = colors.onSurface,
        contentWindowInsets = {
            WindowInsets.safeDrawing.union(WindowInsets.ime).only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom)
        },
        dragHandle = {
            Box(Modifier.padding(vertical = 10.dp).size(36.dp, 4.dp)
                .background(colors.outline.copy(alpha = .48f), CircleShape))
        },
    ) {
        Column(Modifier.fillMaxWidth().semantics { paneTitle = visibleTitle }
            .padding(start = 20.dp, end = 20.dp, bottom = 8.dp)) {
            Row(Modifier.fillMaxWidth().heightIn(min = 44.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(visibleTitle, Modifier.weight(1f).semantics { heading() }, style = MaterialTheme.typography.titleLarge)
                headerAction?.invoke()
            }
            Column(Modifier.weight(1f, fill = false).fillMaxWidth().verticalScroll(key(title) { rememberScrollState() }),
                verticalArrangement = Arrangement.spacedBy(6.dp), content = body)
            Spacer(Modifier.height(8.dp))
            HorizontalDivider(color = colors.outlineVariant)
            Spacer(Modifier.height(4.dp))
            if (footer != null) footer()
            else TextButton(onClick = dismiss, modifier = Modifier.heightIn(min = 48.dp)) { Text(appText("Cancel")) }
        }
    }
}

@Composable fun PickerOption(
    label: String, selected: Boolean, select: () -> Unit, modifier: Modifier = Modifier,
    symbol: Symbol? = null, detail: String? = null, compact: Boolean = false,
) {
    val colors = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(15.dp)
    Row(modifier.clip(shape).background(if (selected) colors.primaryContainer else colors.surfaceContainer)
        .selectable(selected, role = Role.RadioButton, onClick = select)
        .heightIn(min = if (compact) 54.dp else 52.dp).padding(horizontal = 10.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
        if (compact && selected) Box(Modifier.size(29.dp).background(colors.primary, CircleShape), contentAlignment = Alignment.Center) {
            Glyph(Symbol.Check, size = 15.dp, tint = colors.onPrimary)
        } else if (symbol != null) IconTile(symbol, if (compact) 29.dp else 34.dp)
        Column(Modifier.weight(1f)) {
            Text(appText(label), style = MaterialTheme.typography.titleSmall)
            if (detail != null) Caption(detail)
        }
        if (selected && !compact) Box(Modifier.size(18.dp).background(colors.primary, CircleShape), contentAlignment = Alignment.Center) {
            Glyph(Symbol.Check, size = 12.dp, tint = colors.onPrimary)
        }
    }
}

@Composable fun SettingMenu(label: String, value: String, options: List<String>,
    symbol: ((String) -> Symbol)? = null, detail: ((String) -> String)? = null, change: (String) -> Unit) {
    var open by rememberSaveable { mutableStateOf(false) }
    SettingLine(label, value, { open = true })
    if (open) PickerPanel(label, { open = false }) {
        Column(Modifier.selectableGroup(), verticalArrangement = Arrangement.spacedBy(5.dp)) {
            options.forEach { item ->
                PickerOption(item, item == value, { open = false; change(item) }, Modifier.fillMaxWidth(), symbol?.invoke(item), detail?.invoke(item))
            }
        }
    }
}

@Composable fun RoutineTypePicker(kind: Kind, careFirst: Boolean, recommended: List<Kind> = emptyList(),
    recommendationLabel: String = "For your day", hasStarter: Boolean = false, onCustomName: (String) -> Unit, change: (Kind) -> Unit) {
    var open by rememberSaveable { mutableStateOf(false) }
    var chosen by rememberSaveable { mutableStateOf(kind != Kind.CUSTOM || hasStarter) }
    val colors = MaterialTheme.colorScheme
    val expandedLabel = appText("Expanded")
    val collapsedLabel = appText("Collapsed")
    val shape = RoundedCornerShape(15.dp)
    Row(Modifier.fillMaxWidth().clip(shape).background(colors.primaryContainer.copy(alpha = .55f))
        .border(1.dp, colors.primary.copy(alpha = .48f), shape).clickable(role = Role.Button) { open = true }
        .heightIn(min = 58.dp).padding(horizontal = 13.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
        Glyph(if (chosen) kind.symbol() else Symbol.Plan, tint = colors.primary)
        Column(Modifier.weight(1f)) {
            Text(appText("Routine type"), style = MaterialTheme.typography.labelMedium, color = colors.onSurfaceVariant)
            Text(appText(if (chosen) kind.label else "Choose a type"), style = MaterialTheme.typography.titleMedium)
        }
        Glyph(Symbol.Down, size = 18.dp, tint = colors.primary)
    }
    if (open) {
        val groups = remember(careFirst) {
            if (careFirst) listOf(RoutineGroup.CARE, RoutineGroup.FAMILY) + RoutineGroup.entries.filter {
                it != RoutineGroup.CARE && it != RoutineGroup.FAMILY
            } else RoutineGroup.entries.toList()
        }
        var expanded by rememberSaveable { mutableStateOf<RoutineGroup?>(if (chosen) kind.group else groups.first()) }
        var search by rememberSaveable { mutableStateOf("") }
        val query = search.trim()
        val language = LocalAppLanguage.current
        val matches = remember(query, language) {
            fun matchesTerm(term: String) = term.contains(query, true) || localizedCopy(term, language).contains(query, true)
            Kind.entries.filter {
                matchesTerm(it.label) || matchesTerm(it.defaultTitle) || matchesTerm(it.group.label) ||
                when (it) {
                    Kind.MEAL -> listOf("Breakfast", "Dinner", "Food")
                    Kind.EXAM -> listOf("Student", "Test", "School", "University")
                    Kind.ASSIGNMENT -> listOf("Student", "Submission", "Homework", "Project due", "School")
                    Kind.DIET -> listOf("Nutrition", "Meal plan", "Bodybuilding", "Food schedule")
                    else -> emptyList()
                }.any(::matchesTerm)
        } }
        val choose: (Kind) -> Unit = { item -> chosen = true; open = false; change(item) }
        PickerPanel("Routine type", { open = false }) {
            val focus = LocalFocusManager.current
            OutlinedTextField(value = search, onValueChange = { search = it.take(100) }, modifier = Modifier.fillMaxWidth(),
                singleLine = true, placeholder = { Text(com.personalhealth.core.ui.appText("Search routine types")) }, leadingIcon = { Glyph(Symbol.Search, size = 18.dp) },
                shape = shape, keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { focus.clearFocus() }))
            if (query.isEmpty() && recommended.isNotEmpty()) {
                SectionTitle(recommendationLabel)
                RoutineChoices(recommended.take(4),kind.takeIf { chosen },choose)
            }
            for (group in groups) {
                val items = matches.filter { it.group == group }
                if (items.isEmpty()) continue
                val show = query.isNotEmpty() || expanded == group
                if (query.isEmpty()) {
                    Row(Modifier.fillMaxWidth().clip(shape).clickable(role = Role.Button) { expanded = if (show) null else group }
                        .semantics { stateDescription = if (show) expandedLabel else collapsedLabel }
                        .heightIn(min = 48.dp).padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(appText(group.label), Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
                        Glyph(if (show) Symbol.Up else Symbol.Down, size = 16.dp, tint = colors.onSurfaceVariant)
                    }
                } else Kicker(group.label)
                if (show) RoutineChoices(items, kind.takeIf { chosen }, choose)
            }
            if (query.isNotEmpty() && matches.isEmpty()) {
                Caption("No matching routine type")
                OutlinedButton(onClick = { choose(Kind.CUSTOM); onCustomName(query) }, modifier = Modifier.fillMaxWidth()) {
                    Text(appTextFormat("Use “%s” as a custom routine", query))
                }
            }
        }
    }
}

@Composable private fun RoutineChoices(items: List<Kind>, selected: Kind?, choose: (Kind) -> Unit) {
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val density = LocalDensity.current
        val measure = rememberTextMeasurer()
        val style = MaterialTheme.typography.titleSmall
        // Icon, padding and gap are the same width whether or not the item is selected.
        val textWidth = with(density) { ((maxWidth - 6.dp) / 2 - 57.dp).roundToPx() }
        val language = LocalAppLanguage.current
        val rows = remember(items, textWidth, measure, style, density, language) {
            val result = mutableListOf<List<Kind>>()
            var i = 0
            fun fits(item: Kind) = measure.measure(localizedCopy(item.label, language), style, softWrap = false).size.width <= textWidth
            while (i < items.size) {
                val pair = i + 1 < items.size && fits(items[i]) && fits(items[i + 1])
                val end = i + if (pair) 2 else 1
                result += items.subList(i, end)
                i = end
            }
            result
        }
        Column(Modifier.fillMaxWidth().selectableGroup(), verticalArrangement = Arrangement.spacedBy(5.dp)) {
            for (row in rows) Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                row.forEach { item -> PickerOption(item.label, selected == item, { choose(item) },
                    Modifier.weight(1f), item.symbol(), compact = true) }
            }
        }
    }
}
