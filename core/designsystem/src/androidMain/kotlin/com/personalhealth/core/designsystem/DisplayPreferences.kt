package com.personalhealth.core.designsystem

import androidx.compose.runtime.*
import android.database.ContentObserver
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import androidx.compose.ui.platform.LocalContext

@Composable
internal actual fun systemDisplayPreferences(): DisplayPreferences {
    val resolver = LocalContext.current.contentResolver
    fun read() = DisplayPreferences(reducedMotion =
        Settings.Global.getFloat(resolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f)
    var state by remember(resolver) { mutableStateOf(read()) }
    DisposableEffect(resolver) {
        val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean) { state = read() }
        }
        resolver.registerContentObserver(Settings.Global.getUriFor(Settings.Global.ANIMATOR_DURATION_SCALE), false, observer)
        state = read()
        onDispose { resolver.unregisterContentObserver(observer) }
    }
    return state
}
