package com.myphone.dialer.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTagsAsResourceId
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.myphone.dialer.ui.theme.isAppDarkSurface
import com.myphone.dialer.ui.theme.myPhoneSubtleBorder

data class ActionPopupItem(
    val label: String,
    val icon: ImageVector,
    val onClick: () -> Unit,
    val sortKey: String = label,
    val testTag: String? = null,
    val isDestructive: Boolean = false,
    val isActiveAccent: Boolean = false,
    val dismissOnClick: Boolean = true,
)

fun sortActionPopupItemsAlphabetically(items: List<ActionPopupItem>): List<ActionPopupItem> =
    items.sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.sortKey })

@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun ActionPopupCardDialog(
    title: String,
    items: List<ActionPopupItem>,
    onDismiss: () -> Unit,
    subtitle: String? = null,
    cardTestTag: String = "action_popup_modal_card",
    closeTestTag: String = "action_popup_modal_close",
    listTestTag: String = "action_popup_modal_list",
    scrollbarTestTag: String = "action_popup_modal_scrollbar",
    headerExtraContent: (@Composable ColumnScope.() -> Unit)? = null,
) {
    val sortedItems = remember(items) { sortActionPopupItemsAlphabetically(items) }
    val scrollState = rememberScrollState()
    val dark = isAppDarkSurface()
    val screenHeightDp = LocalConfiguration.current.screenHeightDp
    val maxListHeight = (screenHeightDp * 0.54f).dp.coerceIn(220.dp, 460.dp)
    val trackColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.30f)
    val thumbColor = if (scrollState.isScrollInProgress) {
        MaterialTheme.colorScheme.primary.copy(alpha = 0.78f)
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.50f)
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(
            modifier = Modifier
                .semantics { testTagsAsResourceId = true }
                .fillMaxWidth(0.92f)
                .widthIn(max = 420.dp)
                .testTag(cardTestTag),
            shape = RoundedCornerShape(24.dp),
            color = if (dark) {
                MaterialTheme.colorScheme.surfaceContainerHigh
            } else {
                MaterialTheme.colorScheme.surfaceContainerLowest
            },
            tonalElevation = 3.dp,
            shadowElevation = 6.dp,
            border = myPhoneSubtleBorder(MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 16.dp, bottom = 12.dp),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 20.dp, end = 10.dp, bottom = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = title,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        if (!subtitle.isNullOrBlank()) {
                            Text(
                                text = subtitle,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier.testTag(closeTestTag),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = "Close",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }

                HorizontalDivider(
                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f),
                )

                if (headerExtraContent != null) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                        content = headerExtraContent,
                    )
                    HorizontalDivider(
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f),
                    )
                }

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = maxListHeight)
                        .drawWithContent {
                            drawContent()
                            val maxScroll = scrollState.maxValue
                            if (maxScroll > 0 && size.height > 0f) {
                                val barWidth = 4.dp.toPx()
                                val endPadding = 5.dp.toPx()
                                val verticalPadding = 8.dp.toPx()
                                val trackHeight = (size.height - verticalPadding * 2f).coerceAtLeast(1f)
                                val totalContentHeight = size.height + maxScroll.toFloat()
                                val rawThumbHeight = trackHeight * (size.height / totalContentHeight)
                                val thumbHeight = rawThumbHeight
                                    .coerceAtLeast(32.dp.toPx())
                                    .coerceAtMost(trackHeight)
                                val fraction = scrollState.value.toFloat() / maxScroll.toFloat()
                                val thumbTop = verticalPadding + fraction * (trackHeight - thumbHeight)
                                val x = size.width - barWidth - endPadding
                                val radius = CornerRadius(barWidth / 2f, barWidth / 2f)

                                drawRoundRect(
                                    color = trackColor,
                                    topLeft = Offset(x, verticalPadding),
                                    size = Size(barWidth, trackHeight),
                                    cornerRadius = radius,
                                )
                                drawRoundRect(
                                    color = thumbColor,
                                    topLeft = Offset(x, thumbTop),
                                    size = Size(barWidth, thumbHeight),
                                    cornerRadius = radius,
                                )
                            }
                        },
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .verticalScroll(scrollState)
                            .padding(
                                start = 10.dp,
                                end = if (scrollState.maxValue > 0) 18.dp else 10.dp,
                                top = 6.dp,
                                bottom = 6.dp,
                            )
                            .testTag(listTestTag),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        sortedItems.forEach { item ->
                            val iconContainerColor = when {
                                item.isDestructive -> MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.65f)
                                item.isActiveAccent -> MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.85f)
                                else -> MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.65f)
                            }
                            val iconTint = when {
                                item.isDestructive -> MaterialTheme.colorScheme.error
                                item.isActiveAccent -> MaterialTheme.colorScheme.error
                                else -> MaterialTheme.colorScheme.onSecondaryContainer
                            }
                            val labelColor = when {
                                item.isDestructive -> MaterialTheme.colorScheme.error
                                item.isActiveAccent -> MaterialTheme.colorScheme.error
                                else -> MaterialTheme.colorScheme.onSurface
                            }
                            val rowModifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .clickable(role = Role.Button) {
                                    item.onClick()
                                    if (item.dismissOnClick) {
                                        onDismiss()
                                    }
                                }
                                .padding(horizontal = 10.dp, vertical = 10.dp)
                                .semantics(mergeDescendants = true) {}
                                .let { base ->
                                    if (item.testTag != null) base.testTag(item.testTag) else base
                                }

                            Row(
                                modifier = rowModifier,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(34.dp)
                                        .clip(CircleShape)
                                        .background(iconContainerColor),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Icon(
                                        imageVector = item.icon,
                                        contentDescription = null,
                                        tint = iconTint,
                                        modifier = Modifier.size(18.dp),
                                    )
                                }
                                Spacer(Modifier.width(14.dp))
                                Text(
                                    text = item.label,
                                    style = MaterialTheme.typography.bodyLarge,
                                    color = labelColor,
                                    fontWeight = if (item.isActiveAccent) FontWeight.SemiBold else FontWeight.Medium,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f),
                                )
                            }
                        }
                    }

                    if (scrollState.maxValue > 0) {
                        Box(
                            modifier = Modifier
                                .align(Alignment.CenterEnd)
                                .size(width = 10.dp, height = 32.dp)
                                .testTag(scrollbarTestTag),
                        )
                    }
                }
            }
        }
    }
}
