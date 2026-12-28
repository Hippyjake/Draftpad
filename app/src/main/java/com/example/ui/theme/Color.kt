package com.example.ui.theme

import androidx.compose.ui.graphics.Color

// Light — Paper & Forest-Teal Ink
val PaperBackground = Color(0xFFF7F5F0)
val PaperSurface = Color(0xFFFFFFFF)
val PaperSurfaceVariant = Color(0xFFEDEAE2)
val PaperSurfaceContainerLow = Color(0xFFF2EFE9)
val PaperSurfaceContainer = Color(0xFFEBE7DE)
val PaperSurfaceContainerHigh = Color(0xFFE4DFD5)
val PaperSurfaceContainerHighest = Color(0xFFDDD7CB)

val InkPrimary = Color(0xFF1E5255)
val InkOnPrimary = Color(0xFFFFFFFF)
val InkPrimaryContainer = Color(0xFFCDE7E6)
val InkOnPrimaryContainer = Color(0xFF0A2E30)

val SlateSecondary = Color(0xFF4F5E64)
val SlateOnSecondary = Color(0xFFFFFFFF)
val SlateSecondaryContainer = Color(0xFFD7E3E7)
val SlateOnSecondaryContainer = Color(0xFF1A292E)

val TerracottaTertiary = Color(0xFFB55D3B)
val TerracottaOnTertiary = Color(0xFFFFFFFF)
val TerracottaTertiaryContainer = Color(0xFFF7DDD1)
val TerracottaOnTertiaryContainer = Color(0xFF3E180A)

val CharcoalText = Color(0xFF1C1F22)
val CharcoalSubtle = Color(0xFF51585F)
val PaperOutline = Color(0xFF797D78)
val PaperOutlineVariant = Color(0xFFD2CEC3)

// Dark — Slate Studio
val SlateBackground = Color(0xFF121417)
val SlateSurface = Color(0xFF171A1F)
val SlateSurfaceVariant = Color(0xFF282D36)
val SlateSurfaceContainerLow = Color(0xFF191C22)
val SlateSurfaceContainer = Color(0xFF1E2229)
val SlateSurfaceContainerHigh = Color(0xFF252A33)
val SlateSurfaceContainerHighest = Color(0xFF2E343F)

val SagePrimary = Color(0xFF80CBC8)
val SageOnPrimary = Color(0xFF003737)
val SagePrimaryContainer = Color(0xFF144B4E)
val SageOnPrimaryContainer = Color(0xFFBDEBE9)

val StoneSecondary = Color(0xFFB2C0C6)
val StoneOnSecondary = Color(0xFF202F35)
val StoneSecondaryContainer = Color(0xFF34434A)
val StoneOnSecondaryContainer = Color(0xFFD5E2E7)

val CoralTertiary = Color(0xFFE8A183)
val CoralOnTertiary = Color(0xFF451C0C)
val CoralTertiaryContainer = Color(0xFF60301C)
val CoralOnTertiaryContainer = Color(0xFFFFDCCE)

val StudioText = Color(0xFFE6E8EB)
val StudioSubtle = Color(0xFFABB2BA)
val SlateOutline = Color(0xFF858C94)
val SlateOutlineVariant = Color(0xFF383E48)

// Shared semantic error tones
val LightError = Color(0xFFBA1A1A)
val LightOnError = Color(0xFFFFFFFF)
val LightErrorContainer = Color(0xFFFFDAD6)
val LightOnErrorContainer = Color(0xFF410002)

val DarkError = Color(0xFFFFB4AB)
val DarkOnError = Color(0xFF690005)
val DarkErrorContainer = Color(0xFF93000A)
val DarkOnErrorContainer = Color(0xFFFFDAD6)

data class SyntaxColors(
    val keyword: Color,
    val string: Color,
    val comment: Color,
    val number: Color,
    val type: Color,
    val annotation: Color,
    val function: Color,
    val operator: Color,
    val codeBackground: Color,
    val codeHeaderBackground: Color,
    val codeBorder: Color,
    val punctuationDim: Color,
    val wikiLinkResolved: Color,
    val wikiLinkResolvedBg: Color,
    val wikiLinkUnresolved: Color,
    val wikiLinkUnresolvedBg: Color,
    val tagText: Color,
    val tagBg: Color,
    val calloutNote: Color,
    val calloutTip: Color,
    val calloutWarning: Color,
    val calloutImportant: Color,
    val collectionPalette: List<Color>,
)

val LightSyntaxColors = SyntaxColors(
    keyword = Color(0xFF7B3F8C),
    string = Color(0xFF286C4A),
    comment = Color(0xFF6C757D),
    number = Color(0xFFB5561E),
    type = Color(0xFF175B72),
    annotation = Color(0xFF9A6700),
    function = Color(0xFF2A589C),
    operator = Color(0xFF5C6370),
    codeBackground = Color(0xFFF0EDE6),
    codeHeaderBackground = Color(0xFFE6E1D7),
    codeBorder = Color(0xFFD5CFC3),
    punctuationDim = Color(0xFF8E8A80),
    wikiLinkResolved = Color(0xFF1B5558),
    wikiLinkResolvedBg = Color(0x1F1E5255),
    wikiLinkUnresolved = Color(0xFFB24C2B),
    wikiLinkUnresolvedBg = Color(0x1AB55D3B),
    tagText = Color(0xFF3E5A63),
    tagBg = Color(0x1A4F5E64),
    calloutNote = Color(0xFF2563EB),
    calloutTip = Color(0xFF1B7F5A),
    calloutWarning = Color(0xFFB45309),
    calloutImportant = Color(0xFF7C3AED),
    collectionPalette = listOf(
        Color(0xFF1E5255),
        Color(0xFFB55D3B),
        Color(0xFF3B6B8C),
        Color(0xFF6A5B8E),
        Color(0xFF3E7A56),
        Color(0xFF8C6A2E),
    ),
)

val DarkSyntaxColors = SyntaxColors(
    keyword = Color(0xFFD19EE3),
    string = Color(0xFF8BD1A3),
    comment = Color(0xFF8A94A2),
    number = Color(0xFFF0A775),
    type = Color(0xFF7AC7D8),
    annotation = Color(0xFFE6C875),
    function = Color(0xFF87B4FA),
    operator = Color(0xFFAAB4C0),
    codeBackground = Color(0xFF191D24),
    codeHeaderBackground = Color(0xFF212630),
    codeBorder = Color(0xFF313845),
    punctuationDim = Color(0xFF6E7784),
    wikiLinkResolved = Color(0xFF86D4D0),
    wikiLinkResolvedBg = Color(0x2880CBC8),
    wikiLinkUnresolved = Color(0xFFF0A487),
    wikiLinkUnresolvedBg = Color(0x26E8A183),
    tagText = Color(0xFFB4CED8),
    tagBg = Color(0x24829FA9),
    calloutNote = Color(0xFF75A8FF),
    calloutTip = Color(0xFF66D19E),
    calloutWarning = Color(0xFFF2B66D),
    calloutImportant = Color(0xFFC09CFF),
    collectionPalette = listOf(
        Color(0xFF80CBC8),
        Color(0xFFE8A183),
        Color(0xFF85B8E0),
        Color(0xFFBFA8E8),
        Color(0xFF88CFA2),
        Color(0xFFE2C07A),
    ),
)
