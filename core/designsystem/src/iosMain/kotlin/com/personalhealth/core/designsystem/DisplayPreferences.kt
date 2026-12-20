package com.personalhealth.core.designsystem

import androidx.compose.runtime.*
import platform.Foundation.NSNotificationCenter
import platform.Foundation.NSOperationQueue
import platform.UIKit.*

@Composable
internal actual fun systemDisplayPreferences(): DisplayPreferences {
    fun read() = DisplayPreferences(
        UIAccessibilityIsReduceMotionEnabled(),
        UIAccessibilityIsReduceTransparencyEnabled() || UIAccessibilityDarkerSystemColorsEnabled()
    )
    var state by remember { mutableStateOf(read()) }
    DisposableEffect(Unit) {
        val center = NSNotificationCenter.defaultCenter
        val observers = listOf(
            UIAccessibilityReduceMotionStatusDidChangeNotification,
            UIAccessibilityReduceTransparencyStatusDidChangeNotification,
            UIAccessibilityDarkerSystemColorsStatusDidChangeNotification
        ).map { name ->
            center.addObserverForName(name, null, NSOperationQueue.mainQueue) { state = read() }
        }
        state = read()
        onDispose { observers.forEach { center.removeObserver(it) } }
    }
    return state
}
