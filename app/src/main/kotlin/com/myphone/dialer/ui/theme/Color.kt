package com.myphone.dialer.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance

// Refined Material 3 Expressive Google Phone tonal palette
val GoogleBluePrimaryLight = Color(0xFF0B57D0)
val GoogleBlueOnPrimaryLight = Color(0xFFFFFFFF)
val GoogleBluePrimaryContainerLight = Color(0xFFD8E7FF)
val GoogleBlueOnPrimaryContainerLight = Color(0xFF041E49)

val GoogleBlueSecondaryLight = Color(0xFF00639B)
val GoogleBlueSecondaryContainerLight = Color(0xFFCDE9FF)
val GoogleBlueOnSecondaryContainerLight = Color(0xFF001D35)

val GoogleBackgroundCanvasLight = Color(0xFFF5F7FB)
val GoogleSurfaceLight = Color(0xFFFFFFFF)
val GoogleSurfaceVariantLight = Color(0xFFEEF2F8)
val GoogleSurfaceContainerLowestLight = Color(0xFFFFFFFF)
val GoogleSurfaceContainerLowLight = Color(0xFFF9FBFE)
val GoogleSurfaceContainerHighLight = Color(0xFFE7EDF6)
val GoogleSurfaceContainerHighestLight = Color(0xFFDDE5F0)
val GoogleOnSurfaceLight = Color(0xFF191C20)
val GoogleOnSurfaceVariantLight = Color(0xFF4A5058)
val GoogleOutlineLight = Color(0xFF747B84)
val GoogleOutlineVariantLight = Color(0xFFD5DCE6)

val GoogleBluePrimaryDark = Color(0xFFA8C7FA)
val GoogleBlueOnPrimaryDark = Color(0xFF062E6F)
val GoogleBluePrimaryContainerDark = Color(0xFF13428C)
val GoogleBlueOnPrimaryContainerDark = Color(0xFFD8E7FF)

val GoogleBlueSecondaryDark = Color(0xFF82CFFF)
val GoogleBlueSecondaryContainerDark = Color(0xFF0C3E61)
val GoogleBlueOnSecondaryContainerDark = Color(0xFFCDE9FF)

val GoogleSurfaceDark = Color(0xFF0F1115)
val GoogleSurfaceVariantDark = Color(0xFF1C2028)
val GoogleSurfaceContainerLowestDark = Color(0xFF0B0D10)
val GoogleSurfaceContainerLowDark = Color(0xFF161920)
val GoogleSurfaceContainerHighDark = Color(0xFF222731)
val GoogleSurfaceContainerHighestDark = Color(0xFF2C323E)
val GoogleOnSurfaceDark = Color(0xFFE8ECF2)
val GoogleOnSurfaceVariantDark = Color(0xFFB5BDC8)
val GoogleOutlineDark = Color(0xFF838C98)
val GoogleOutlineVariantDark = Color(0xFF343B47)

val CallAnswerGreen = Color(0xFF1E8E3E)
val CallEndRed = Color(0xFFD93025)
val MissedCallRed = Color(0xFFB3261E)
val BlockedAmber = Color(0xFFB06000)

val CallIncomingGreenLight = Color(0xFF146C2E)
val CallIncomingGreenDark = Color(0xFF6DD58C)
val CallOutgoingBlueLight = Color(0xFF0B57D0)
val CallOutgoingBlueDark = Color(0xFFA8C7FA)
val MissedCallRedDark = Color(0xFFF2B8B5)
val BlockedAmberDark = Color(0xFFFFB74D)

val SpamHighContainer = Color(0xFFFFDAD6)
val SpamHighOnContainer = Color(0xFF410002)
val SpamWarningContainer = Color(0xFFFEEFC3)
val SpamWarningOnContainer = Color(0xFF3E2800)

val SpamHighContainerDark = Color(0xFF690005)
val SpamHighOnContainerDark = Color(0xFFFFDAD6)
val SpamWarningContainerDark = Color(0xFF4D3400)
val SpamWarningOnContainerDark = Color(0xFFFEEFC3)

@Composable
fun isAppDarkSurface(): Boolean = MaterialTheme.colorScheme.background.luminance() < 0.5f

@Composable
fun callIncomingColor(): Color = if (isAppDarkSurface()) CallIncomingGreenDark else CallIncomingGreenLight

@Composable
fun callOutgoingColor(): Color = if (isAppDarkSurface()) CallOutgoingBlueDark else CallOutgoingBlueLight

@Composable
fun callMissedColor(): Color = if (isAppDarkSurface()) MissedCallRedDark else MissedCallRed

@Composable
fun callBlockedColor(): Color = if (isAppDarkSurface()) BlockedAmberDark else BlockedAmber

@Composable
fun spamBadgeColors(highRisk: Boolean): Pair<Color, Color> = when {
    isAppDarkSurface() && highRisk -> SpamHighContainerDark to SpamHighOnContainerDark
    isAppDarkSurface() -> SpamWarningContainerDark to SpamWarningOnContainerDark
    highRisk -> SpamHighContainer to SpamHighOnContainer
    else -> SpamWarningContainer to SpamWarningOnContainer
}

// Pastel Google Contacts monogram avatar palette
val AvatarPalette = listOf(
    Color(0xFFD3E3FD) to Color(0xFF041E49),
    Color(0xFFC4EED0) to Color(0xFF072711),
    Color(0xFFFFD8E4) to Color(0xFF31111D),
    Color(0xFFFEEFC3) to Color(0xFF3E2800),
    Color(0xFFEADDFF) to Color(0xFF21005D),
    Color(0xFFC2E7FF) to Color(0xFF001D35),
    Color(0xFFFFDAD6) to Color(0xFF410002),
    Color(0xFFD0F2EC) to Color(0xFF002923),
    Color(0xFFDCE1FF) to Color(0xFF0F1B4C),
)

/** The same hues as [AvatarPalette] for dark mode: deep discs with light letters, not glowing pastels. */
val AvatarPaletteDark = listOf(
    Color(0xFF0842A0) to Color(0xFFD3E3FD),
    Color(0xFF0F5223) to Color(0xFFC4EED0),
    Color(0xFF633B48) to Color(0xFFFFD8E4),
    Color(0xFF5C4300) to Color(0xFFFEEFC3),
    Color(0xFF4F378B) to Color(0xFFEADDFF),
    Color(0xFF004A77) to Color(0xFFC2E7FF),
    Color(0xFF8C1D18) to Color(0xFFFFDAD6),
    Color(0xFF005047) to Color(0xFFD0F2EC),
    Color(0xFF2B3A80) to Color(0xFFDCE1FF),
)

// Tertiary (Google green): calm "good news" accents instead of Material's default mauve.
val GoogleGreenTertiaryLight = Color(0xFF146C2E)
val GoogleGreenOnTertiaryLight = Color(0xFFFFFFFF)
val GoogleGreenTertiaryContainerLight = Color(0xFFC4EED0)
val GoogleGreenOnTertiaryContainerLight = Color(0xFF072711)
val GoogleGreenTertiaryDark = Color(0xFF6DD58C)
val GoogleGreenOnTertiaryDark = Color(0xFF0A3818)
val GoogleGreenTertiaryContainerDark = Color(0xFF0F5223)
val GoogleGreenOnTertiaryContainerDark = Color(0xFFC4EED0)

// Pure white call screen surface & refined high-contrast foreground palette
val InCallBackgroundTop = Color(0xFFFFFFFF)
val InCallBackgroundMiddle = Color(0xFFFFFFFF)
val InCallBackgroundBottom = Color(0xFFFFFFFF)
val InCallOnBackground = GoogleOnSurfaceLight
val InCallOnBackgroundSecondary = GoogleOnSurfaceVariantLight
val InCallStatusAccent = GoogleBluePrimaryLight
val InCallBannerContainer = Color(0xFFF1F5FC)
val InCallButtonContainer = Color(0xFFEFF3FA)
val InCallButtonActiveContainer = GoogleBluePrimaryLight
val InCallButtonActiveContent = Color(0xFFFFFFFF)
val InCallButtonDisabledContainer = Color(0xFFF6F8FC)
val InCallButtonDisabledContent = Color(0x61191C20)
val InCallKeypadKeyContainer = Color(0xFFF0F4FA)
val InCallSwipeTrackContainer = Color(0xFFEBF0F7)
val InCallSwipeAnswerTrackTint = Color(0xFFC8F0D4)
val InCallSwipeDeclineTrackTint = Color(0xFFFFDDD9)
val InCallSwipePuckContainer = Color(0xFFFFFFFF)
