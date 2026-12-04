package com.myphone.dialer.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance

// Google Phone Material You Blue tonal palette
val GoogleBluePrimaryLight = Color(0xFF0B57D0)
val GoogleBlueOnPrimaryLight = Color(0xFFFFFFFF)
val GoogleBluePrimaryContainerLight = Color(0xFFD3E3FD)
val GoogleBlueOnPrimaryContainerLight = Color(0xFF041E49)

val GoogleBlueSecondaryLight = Color(0xFF00639B)
val GoogleBlueSecondaryContainerLight = Color(0xFFC2E7FF)
val GoogleBlueOnSecondaryContainerLight = Color(0xFF001D35)

val GoogleBackgroundCanvasLight = Color(0xFFF6F8FC)
val GoogleSurfaceLight = Color(0xFFFFFFFF)
val GoogleSurfaceVariantLight = Color(0xFFF0F4F9)
val GoogleSurfaceContainerLowestLight = Color(0xFFFFFFFF)
val GoogleSurfaceContainerLowLight = Color(0xFFF8FAFD)
val GoogleSurfaceContainerHighLight = Color(0xFFE9EEF6)
val GoogleSurfaceContainerHighestLight = Color(0xFFE1E7F0)
val GoogleOnSurfaceLight = Color(0xFF1F1F1F)
val GoogleOnSurfaceVariantLight = Color(0xFF444746)
val GoogleOutlineLight = Color(0xFF747775)
val GoogleOutlineVariantLight = Color(0xFFC4C7C5)

val GoogleBluePrimaryDark = Color(0xFFA8C7FA)
val GoogleBlueOnPrimaryDark = Color(0xFF062E6F)
val GoogleBluePrimaryContainerDark = Color(0xFF0842A0)
val GoogleBlueOnPrimaryContainerDark = Color(0xFFD3E3FD)

val GoogleBlueSecondaryDark = Color(0xFF7FCFFF)
val GoogleBlueSecondaryContainerDark = Color(0xFF004A77)
val GoogleBlueOnSecondaryContainerDark = Color(0xFFC2E7FF)

val GoogleSurfaceDark = Color(0xFF131314)
val GoogleSurfaceVariantDark = Color(0xFF212327)
val GoogleSurfaceContainerLowestDark = Color(0xFF0E0E0F)
val GoogleSurfaceContainerLowDark = Color(0xFF1C1E22)
val GoogleSurfaceContainerHighDark = Color(0xFF282A2E)
val GoogleSurfaceContainerHighestDark = Color(0xFF333538)
val GoogleOnSurfaceDark = Color(0xFFE3E3E3)
val GoogleOnSurfaceVariantDark = Color(0xFFC4C7C5)
val GoogleOutlineDark = Color(0xFF8E918F)
val GoogleOutlineVariantDark = Color(0xFF444746)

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

// Pure white call screen surface & high-contrast foreground palette
val InCallBackgroundTop = Color(0xFFFFFFFF)
val InCallBackgroundMiddle = Color(0xFFFFFFFF)
val InCallBackgroundBottom = Color(0xFFFFFFFF)
val InCallOnBackground = GoogleOnSurfaceLight
val InCallOnBackgroundSecondary = GoogleOnSurfaceVariantLight
val InCallStatusAccent = GoogleBluePrimaryLight
val InCallBannerContainer = Color(0xFFE8EEF7)
val InCallButtonContainer = Color(0xFFE9EEF6)
val InCallButtonActiveContainer = GoogleBluePrimaryLight
val InCallButtonActiveContent = Color(0xFFFFFFFF)
val InCallButtonDisabledContainer = Color(0xFFF3F6FB)
val InCallButtonDisabledContent = Color(0x611F1F1F)
val InCallKeypadKeyContainer = Color(0xFFE9EEF6)
val InCallSwipeTrackContainer = Color(0xFFE5EAF2)
val InCallSwipeAnswerTrackTint = Color(0xFFC4EED0)
val InCallSwipeDeclineTrackTint = Color(0xFFFFDAD6)
val InCallSwipePuckContainer = Color(0xFFFFFFFF)
