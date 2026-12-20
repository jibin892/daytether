package com.personalhealth

import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.window.ComposeUIViewController

fun MainViewController(session: AppSession, onAppearanceChange: (String) -> Unit) = ComposeUIViewController {
    val appearance = session.plan.prefs.appearance
    LaunchedEffect(appearance) { onAppearanceChange(appearance.name) }
    App(session)
}
