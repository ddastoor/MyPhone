package com.myphone.dialer.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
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
import androidx.compose.ui.semantics.testTagsAsResourceId
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.myphone.dialer.ui.theme.isAppDarkSurface
import com.myphone.dialer.ui.theme.myPhoneSubtleBorder

data class ActionPopupQuickAction(
    val label: String,
    val icon: ImageVector,
    val onClick: () -> Unit,
    val testTag: String? = null,
    val dismissOnClick: Boolean = true,
)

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
    quickActions: List<ActionPopupQuickAction> = emptyList(),
    separateDestructiveFooter: Boolean = false,
    headerExtraContent: (@Composable ColumnScope.() -> Unit)? = null,
) {
    val mainItems = remember(items, separateDestructiveFooter) {
        val base = if (separateDestructiveFooter) items.filterNot { it.isDestructive } else items
        sortActionPopupItemsAlphabetically(base)
    }
    val footerDestructiveItems = remember(items, separateDestructiveFooter) {
        if (separateDestructiveFooter) {
            sortActionPopupItemsAlphabetically(items.filter { it.isDestructive })
        } else {
            emptyList()
        }
    }
    val scrollState = rememberScrollState()
    val dark = isAppDarkSurface()
    val screenHeightDp = LocalConfiguration.current.screenHeightDp
    val maxListHeight = (screenHeightDp * 0.48f).dp.coerceIn(200.dp, 420.dp)
    val trackColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.25f)
    val thumbColor = if (scrollState.isScrollInProgress) {
        MaterialTheme.colorScheme.primary.copy(alpha = 0.80f)
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.42f)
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
            shape = RoundedCornerShape(28.dp),
            color = if (dark) {
                MaterialTheme.colorScheme.surfaceContainerHigh
            } else {
                MaterialTheme.colorScheme.surfaceContainerLowest
            },
            tonalElevation = 2.dp,
            shadowElevation = 8.dp,
            border = myPhoneSubtleBorder(MaterialTheme.colorScheme.outlineVariant.copy(alpha = if (dark) 0.42f else 0.55f)),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 18.dp, bottom = 12.dp),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 20.dp, end = 12.dp, bottom = 10.dp),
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
                            Spacer(Modifier.height(2.dp))
                            Text(
                                text = subtitle,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                    Surface(
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = if (dark) 0.65f else 0.72f),
                        modifier = Modifier.size(34.dp),
                    ) {
                        IconButton(
                            onClick = onDismiss,
                            modifier = Modifier.testTag(closeTestTag),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = "Close",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }
                }

                if (quickActions.isNotEmpty()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 8.dp)
                            .testTag("action_popup_quick_actions_row"),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        quickActions.take(4).forEach { quick ->
                            val quickInteraction = remember { MutableInteractionSource() }
                            Surface(
                                shape = RoundedCornerShape(16.dp),
                                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = if (dark) 0.42f else 0.55f),
                                border = myPhoneSubtleBorder(MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)),
                                modifier = Modifier
                                    .weight(1f)
                                    .tactilePress(quickInteraction)
                                    .clip(RoundedCornerShape(16.dp))
                                    .clickable(
                                        interactionSource = quickInteraction,
                                        indication = androidx.compose.foundation.LocalIndication.current,
                                        role = Role.Button,
                                    ) {
                                        quick.onClick()
                                        if (quick.dismissOnClick) {
                                            onDismiss()
                                        }
                                    }
                                    .let { m -> if (quick.testTag != null) m.testTag(quick.testTag) else m },
                            ) {
                                Column(
                                    modifier = Modifier.padding(horizontal = 4.dp, vertical = 10.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(4.dp),
                                ) {
                                    Icon(
                                        imageVector = quick.icon,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                        modifier = Modifier.size(20.dp),
                                    )
                                    Text(
                                        text = quick.label,
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.SemiBold,
                                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        textAlign = TextAlign.Center,
                                    )
                                }
                            }
                        }
                    }
                }

                HorizontalDivider(
                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f),
                    thickness = 0.75.dp,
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
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.30f),
                        thickness = 0.75.dp,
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
                                val barWidth = 3.5.dp.toPx()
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
                        mainItems.forEach { item ->
                            ActionPopupRowItem(item = item, onDismiss = onDismiss)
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

                if (footerDestructiveItems.isNotEmpty()) {
                    HorizontalDivider(
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f),
                        thickness = 0.75.dp,
                    )
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 10.dp, vertical = 6.dp)
                            .testTag("action_popup_destructive_footer"),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        footerDestructiveItems.forEach { item ->
                            ActionPopupRowItem(item = item, onDismiss = onDismiss)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ActionPopupRowItem(
    item: ActionPopupItem,
    onDismiss: () -> Unit,
) {
    val iconContainerColor = when {
        item.isDestructive -> MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.65f)
        item.isActiveAccent -> MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.85f)
        else -> MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.55f)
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
        .padding(horizontal = 10.dp, vertical = 9.dp)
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
            fontWeight = if (item.isActiveAccent || item.isDestructive) FontWeight.SemiBold else FontWeight.Medium,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
    }
}
