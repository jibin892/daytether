package com.personalhealth.core.designsystem

import androidx.compose.foundation.Image
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.CompositionLocalProvider
import org.jetbrains.compose.resources.Font
import org.jetbrains.compose.resources.painterResource
import personalhealth.core.designsystem.generated.resources.*

val Graphite = Color(0xFF192526)
val Chalk = Color(0xFFF5F8F7)
val PrimaryActionStart = Color(0xFF006B58)
val PrimaryActionEnd = Color(0xFF007E68)

@Composable fun PrimaryActionButtonColors(): ButtonColors {
    val scheme = MaterialTheme.colorScheme
    return ButtonDefaults.buttonColors(
        containerColor = PrimaryActionEnd,
        contentColor = Color.White,
        disabledContainerColor = scheme.onSurface.copy(alpha = .12f),
        disabledContentColor = scheme.onSurface.copy(alpha = .38f)
    )
}

@Composable fun PrimaryActionGradientButtonColors(): ButtonColors {
    val scheme = MaterialTheme.colorScheme
    return ButtonDefaults.buttonColors(
        containerColor = Color.Transparent,
        contentColor = Color.White,
        disabledContainerColor = scheme.onSurface.copy(alpha = .12f),
        disabledContentColor = scheme.onSurface.copy(alpha = .38f)
    )
}

private val day = lightColorScheme(
    primary=Color(0xFF146653), onPrimary=Color.White, primaryContainer=Color(0xFFCBEFE1), onPrimaryContainer=Color(0xFF103F37),
    secondary=Color(0xFF265F59), onSecondary=Color.White, secondaryContainer=Color(0xFFDCEFE9), onSecondaryContainer=Color(0xFF1B4943),
    tertiary=Color(0xFF216C71), onTertiary=Color.White, background=Chalk, surface=Chalk, surfaceContainerLowest=Color.White,
    surfaceContainerLow=Color.White, surfaceContainer=Color(0xFFEAF1EE), surfaceContainerHigh=Color(0xFFDFE9E5),
    onSurface=Color(0xFF172724), onSurfaceVariant=Color(0xFF455C56), outline=Color(0xFF71847E), outlineVariant=Color(0xFFD5E0DB)
)
private val night = darkColorScheme(
    primary=Color(0xFF9EDFC4), onPrimary=Color(0xFF103A2D), primaryContainer=Color(0xFF26473D), onPrimaryContainer=Color(0xFFD2F1E3),
    secondary=Color(0xFFA2D7CA), onSecondary=Color(0xFF0B3931), secondaryContainer=Color(0xFF253D38), onSecondaryContainer=Color(0xFFC8EDE1),
    tertiary=Color(0xFFA2DFDE), onTertiary=Color(0xFF113A39), background=Color(0xFF121A19), surface=Color(0xFF121A19),
    surfaceContainerLow=Color(0xFF1D2825), surfaceContainer=Color(0xFF25322F), surfaceContainerHigh=Color(0xFF35443F),
    surfaceContainerLowest=Color(0xFF101715), onSurface=Color(0xFFEEF4EF), onSurfaceVariant=Color(0xFFB7C9C1),
    outline=Color(0xFF8EA39A), outlineVariant=Color(0xFF3A4B43)
)

private fun typography(family: FontFamily): Typography {
    fun style(size:Int, line:Int, weight:FontWeight, spacing:Float=0f) = TextStyle(
        fontFamily=family,fontWeight=weight,fontSize=size.sp,lineHeight=line.sp,letterSpacing=spacing.sp)
    val semibold=FontWeight.SemiBold; val bold=FontWeight.Bold; val medium=FontWeight.Medium; val normal=FontWeight.Normal
    return Typography(
        displayLarge=style(60,62,bold,-2.5f),displayMedium=style(51,54,bold,-2.1f),displaySmall=style(44,47,bold,-1.8f),
        headlineLarge=style(36,40,semibold,-1.25f),headlineMedium=style(29,33,semibold,-.9f),headlineSmall=style(25,29,bold,-.7f),
        titleLarge=style(21,26,semibold,-.40f),titleMedium=style(17,22,semibold,-.22f),titleSmall=style(15,20,semibold),
        bodyLarge=style(16,23,normal),bodyMedium=style(14,20,normal),bodySmall=style(12,17,normal),
        labelLarge=style(14,18,semibold),labelMedium=style(12,16,medium),labelSmall=style(11,15,semibold,.5f)
    )
}

data class DisplayPreferences(val reducedMotion: Boolean = false, val opaqueSurfaces: Boolean = false)
@Composable internal expect fun systemDisplayPreferences(): DisplayPreferences
val LocalOpaqueSurfaces = staticCompositionLocalOf { false }

@Composable fun PersonalHealthTheme(dark: Boolean = isSystemInDarkTheme(), content: @Composable () -> Unit) {
    val regular=Font(Res.font.google_sans_regular,FontWeight.Normal)
    val medium=Font(Res.font.google_sans_medium,FontWeight.Medium)
    val bold=Font(Res.font.google_sans_bold,FontWeight.Bold)
    val semibold=Font(Res.font.google_sans_semibold,FontWeight.SemiBold)
    val type=remember(regular,medium,semibold,bold){ typography(FontFamily(regular,medium,semibold,bold)) }
    
    val display = systemDisplayPreferences()
    CompositionLocalProvider(
        LocalReduceMotion provides (display.reducedMotion || LocalReduceMotion.current),
        LocalOpaqueSurfaces provides (display.opaqueSurfaces || LocalOpaqueSurfaces.current)
    ) {
        MaterialTheme(colorScheme=if(dark) night else day,typography=type,content=content)
    }
}

enum class Form { Water, Move, Meal, Sleep, Orbit, Wake, Sport, Care, Custom }

@Composable fun FormArt(form:Form, modifier:Modifier=Modifier) {
    val image=when(form){
        Form.Water->Res.drawable.form_water; Form.Move->Res.drawable.form_move; Form.Meal->Res.drawable.form_meal
        Form.Sleep->Res.drawable.form_sleep; Form.Orbit->Res.drawable.form_orbit; Form.Wake->Res.drawable.form_wake
        Form.Sport->Res.drawable.form_sport; Form.Care->Res.drawable.form_care; Form.Custom->Res.drawable.form_custom
    }
    Image(painterResource(image),contentDescription=null,modifier=modifier)
}
