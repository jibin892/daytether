package com.personalhealth.core.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import com.personalhealth.core.model.AppLanguage
import com.personalhealth.core.model.localizedCopy

val LocalAppLanguage = staticCompositionLocalOf { AppLanguage.ENGLISH }

@Composable
fun appText(english: String): String = localizedCopy(english, LocalAppLanguage.current)

@Composable
fun appTextFormat(template: String, vararg values: Any?): String {
    var result = appText(template)
    values.forEach { value -> result = result.replaceFirst("%s", value?.toString().orEmpty()) }
    return result
}
