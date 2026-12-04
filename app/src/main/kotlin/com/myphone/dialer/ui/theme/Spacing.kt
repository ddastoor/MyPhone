package com.myphone.dialer.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

@Immutable
data class MyPhoneSpacing(
    val xxs: Dp = 2.dp,
    val xs: Dp = 4.dp,
    val sm: Dp = 8.dp,
    val md: Dp = 12.dp,
    val lg: Dp = 16.dp,
    val xl: Dp = 20.dp,
    val xxl: Dp = 24.dp,
    val xxxl: Dp = 32.dp,
    val minTouchTarget: Dp = 48.dp,
    val screenHorizontal: Dp = 16.dp,
    val cardPadding: Dp = 16.dp,
    val listRowHorizontal: Dp = 16.dp,
    val listRowVertical: Dp = 12.dp,
    val bottomClearance: Dp = 96.dp,
)

val LocalSpacing = staticCompositionLocalOf { MyPhoneSpacing() }

val MaterialTheme.spacing: MyPhoneSpacing
    @Composable
    @ReadOnlyComposable
    get() = LocalSpacing.current
