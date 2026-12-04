package com.myphone.dialer.ui.theme

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

val MyPhoneShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(18.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(28.dp),
)

@Composable
fun myPhoneCardBorder(
    color: Color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f),
    width: Dp = 1.dp,
): BorderStroke = BorderStroke(width, color)

@Composable
fun myPhoneSubtleBorder(
    color: Color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.22f),
    width: Dp = 0.75.dp,
): BorderStroke = BorderStroke(width, color)
