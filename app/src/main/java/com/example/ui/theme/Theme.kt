package com.example.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp

enum class ThemeMode(val label: String) {
    SYSTEM("System"),
    LIGHT("Light"),
    DARK("Dark"),
}

private val LightColorScheme = lightColorScheme(
    primary = InkPrimary,
    onPrimary = InkOnPrimary,
    primaryContainer = InkPrimaryContainer,
    onPrimaryContainer = InkOnPrimaryContainer,
    secondary = SlateSecondary,
    onSecondary = SlateOnSecondary,
    secondaryContainer = SlateSecondaryContainer,
    onSecondaryContainer = SlateOnSecondaryContainer,
    tertiary = TerracottaTertiary,
    onTertiary = TerracottaOnTertiary,
    tertiaryContainer = TerracottaTertiaryContainer,
    onTertiaryContainer = TerracottaOnTertiaryContainer,
    background = PaperBackground,
    onBackground = CharcoalText,
    surface = PaperSurface,
    onSurface = CharcoalText,
    surfaceVariant = PaperSurfaceVariant,
    onSurfaceVariant = CharcoalSubtle,
    surfaceContainerLowest = PaperSurface,
    surfaceContainerLow = PaperSurfaceContainerLow,
    surfaceContainer = PaperSurfaceContainer,
    surfaceContainerHigh = PaperSurfaceContainerHigh,
    surfaceContainerHighest = PaperSurfaceContainerHighest,
    outline = PaperOutline,
    outlineVariant = PaperOutlineVariant,
    error = LightError,
    onError = LightOnError,
    errorContainer = LightErrorContainer,
    onErrorContainer = LightOnErrorContainer,
)

private val DarkColorScheme = darkColorScheme(
    primary = SagePrimary,
    onPrimary = SageOnPrimary,
    primaryContainer = SagePrimaryContainer,
    onPrimaryContainer = SageOnPrimaryContainer,
    secondary = StoneSecondary,
    onSecondary = StoneOnSecondary,
    secondaryContainer = StoneSecondaryContainer,
    onSecondaryContainer = StoneOnSecondaryContainer,
    tertiary = CoralTertiary,
    onTertiary = CoralOnTertiary,
    tertiaryContainer = CoralTertiaryContainer,
    onTertiaryContainer = CoralOnTertiaryContainer,
    background = SlateBackground,
    onBackground = StudioText,
    surface = SlateSurface,
    onSurface = StudioText,
    surfaceVariant = SlateSurfaceVariant,
    onSurfaceVariant = StudioSubtle,
    surfaceContainerLowest = SlateBackground,
    surfaceContainerLow = SlateSurfaceContainerLow,
    surfaceContainer = SlateSurfaceContainer,
    surfaceContainerHigh = SlateSurfaceContainerHigh,
    surfaceContainerHighest = SlateSurfaceContainerHighest,
    outline = SlateOutline,
    outlineVariant = SlateOutlineVariant,
    error = DarkError,
    onError = DarkOnError,
    errorContainer = DarkErrorContainer,
    onErrorContainer = DarkOnErrorContainer,
)

val DraftpadShapes = Shapes(
    extraSmall = RoundedCornerShape(6.dp),
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(14.dp),
    large = RoundedCornerShape(20.dp),
    extraLarge = RoundedCornerShape(28.dp),
)

val LocalSyntaxColors = staticCompositionLocalOf { LightSyntaxColors }

@Composable
fun DraftpadTheme(
    themeMode: ThemeMode = ThemeMode.SYSTEM,
    dynamicColor: Boolean = true,
    content: @Composable () -> Unit,
) {
    val isDark = when (themeMode) {
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
    }

    val colorScheme = when {
        dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            val context = LocalContext.current
            if (isDark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        }
        isDark -> DarkColorScheme
        else -> LightColorScheme
    }

    val baseSyntax = if (isDark) DarkSyntaxColors else LightSyntaxColors
    val syntaxColors = if (dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        baseSyntax.copy(
            wikiLinkResolved = colorScheme.primary,
            wikiLinkResolvedBg = colorScheme.primary.copy(alpha = if (isDark) 0.18f else 0.12f),
            wikiLinkUnresolved = colorScheme.tertiary,
            wikiLinkUnresolvedBg = colorScheme.tertiary.copy(alpha = if (isDark) 0.18f else 0.12f),
            tagText = colorScheme.secondary,
            tagBg = colorScheme.secondary.copy(alpha = if (isDark) 0.18f else 0.12f),
            codeBackground = colorScheme.surfaceContainerLow,
            codeHeaderBackground = colorScheme.surfaceContainer,
            codeBorder = colorScheme.outlineVariant,
        )
    } else {
        baseSyntax
    }

    val animSpec = androidx.compose.animation.core.tween<androidx.compose.ui.graphics.Color>(durationMillis = 220)
    val animatedScheme = colorScheme.copy(
        primary = androidx.compose.animation.animateColorAsState(colorScheme.primary, animSpec, label = "primary").value,
        onPrimary = androidx.compose.animation.animateColorAsState(colorScheme.onPrimary, animSpec, label = "onPrimary").value,
        primaryContainer = androidx.compose.animation.animateColorAsState(colorScheme.primaryContainer, animSpec, label = "primaryContainer").value,
        background = androidx.compose.animation.animateColorAsState(colorScheme.background, animSpec, label = "background").value,
        onBackground = androidx.compose.animation.animateColorAsState(colorScheme.onBackground, animSpec, label = "onBackground").value,
        surface = androidx.compose.animation.animateColorAsState(colorScheme.surface, animSpec, label = "surface").value,
        onSurface = androidx.compose.animation.animateColorAsState(colorScheme.onSurface, animSpec, label = "onSurface").value,
        surfaceContainerLow = androidx.compose.animation.animateColorAsState(colorScheme.surfaceContainerLow, animSpec, label = "surfaceContainerLow").value,
        surfaceContainer = androidx.compose.animation.animateColorAsState(colorScheme.surfaceContainer, animSpec, label = "surfaceContainer").value,
    )

    CompositionLocalProvider(LocalSyntaxColors provides syntaxColors) {
        MaterialTheme(
            colorScheme = animatedScheme,
            typography = DraftpadTypography,
            shapes = DraftpadShapes,
            content = content,
        )
    }
}
