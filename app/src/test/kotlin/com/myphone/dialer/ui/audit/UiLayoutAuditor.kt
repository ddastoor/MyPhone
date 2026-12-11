package com.myphone.dialer.ui.audit

import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.ComposeTestRule
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.toSize

/**
 * Walks every on-screen element (main window, dialogs, popups) and reports layout defects:
 *
 * - TEXT_CUT: text that doesn't fit its box and is cut off instead of ending in "…".
 * - CLIPPED: a text or tappable element partly hidden by its container, with no scrolling
 *   container that could bring the rest into view.
 * - UNREACHABLE: an element (partly) outside its window with no scrolling container around it.
 * - SMALL_TARGET: a tappable element smaller than [minTouchTargetDp] in either direction.
 * - UNLABELED: a tappable element with no text and no content description (TalkBack reads nothing).
 */
object UiLayoutAuditor {

    enum class Kind { TEXT_CUT, CLIPPED, UNREACHABLE, SMALL_TARGET, UNLABELED }

    data class Issue(val kind: Kind, val element: String, val detail: String) {
        override fun toString(): String = "$kind  $element  ($detail)"
    }

    /** Number of text / tappable elements the last [audit] call checked. */
    @Volatile
    var lastCheckedCount: Int = 0
        private set

    /** Pixels of tolerance for rounding. */
    private const val SLACK_PX = 2f

    fun audit(
        rule: ComposeTestRule,
        minTouchTargetDp: Float = 40f,
    ): List<Issue> {
        rule.waitForIdle()
        val roots = rule.onAllNodes(isRoot(), useUnmergedTree = true)
            .fetchSemanticsNodes(atLeastOneRootRequired = true)
        val issues = LinkedHashSet<Issue>()
        lastCheckedCount = 0
        for (root in roots) {
            val density = root.layoutInfo.density.density
            val rootBounds = Rect(root.positionInRoot, root.size.toSize())
            visit(root, rootBounds, density, minTouchTargetDp, scrollAncestor = false, issues = issues)
        }
        return issues.toList()
    }

    private fun visit(
        node: SemanticsNode,
        rootBounds: Rect,
        density: Float,
        minTouchTargetDp: Float,
        scrollAncestor: Boolean,
        issues: MutableSet<Issue>,
    ) {
        val config = node.config
        val isScrollContainer = config.getOrNull(SemanticsProperties.VerticalScrollAxisRange) != null ||
            config.getOrNull(SemanticsProperties.HorizontalScrollAxisRange) != null ||
            config.getOrNull(SemanticsActions.ScrollBy) != null
        if (node.layoutInfo.isPlaced && !isInvisible(node)) {
            checkNode(node, rootBounds, density, minTouchTargetDp, scrollAncestor, issues)
        }
        val childScroll = scrollAncestor || isScrollContainer
        for (child in node.children) {
            visit(child, rootBounds, density, minTouchTargetDp, childScroll, issues)
        }
    }

    private fun isInvisible(node: SemanticsNode): Boolean =
        node.config.getOrNull(SemanticsProperties.InvisibleToUser) != null

    private fun checkNode(
        node: SemanticsNode,
        rootBounds: Rect,
        density: Float,
        minTouchTargetDp: Float,
        scrollAncestor: Boolean,
        issues: MutableSet<Issue>,
    ) {
        val config = node.config
        val text = config.getOrNull(SemanticsProperties.Text)?.joinToString(" ") { it.text }
        val isEditable = config.getOrNull(SemanticsProperties.EditableText) != null
        val isClickable = config.getOrNull(SemanticsActions.OnClick) != null
        if (text.isNullOrBlank() && !isClickable) return
        lastCheckedCount++

        val label = describe(node, text)
        val unclipped = Rect(node.positionInRoot, node.size.toSize())
        val visible = node.boundsInRoot

        // 0. Squashed to nothing: a parent without scrolling ran out of room (Compose shrinks the
        //    overflowing children instead of pushing them off-screen).
        if (node.size.width == 0 || node.size.height == 0) {
            if (!scrollAncestor) {
                issues += Issue(Kind.CLIPPED, label, "squashed to ${node.size.width}x${node.size.height}px: no room left and no scrolling")
            }
            return
        }

        // 1. Text that overflows its own box without an ellipsis.
        if (!text.isNullOrBlank() && !isEditable) {
            val layout = textLayout(node)
            if (layout != null) {
                // TextLayoutResult.didOverflowWidth/Height compare against the available width, not the
                // drawn text, so measure the laid-out lines against the element's real size instead.
                val lastLine = layout.lineCount - 1
                val ellipsized = (0..lastLine).any { layout.isLineEllipsized(it) }
                val widestLine = (0..lastLine).maxOfOrNull { layout.getLineRight(it) - layout.getLineLeft(it) } ?: 0f
                val textHeight = layout.multiParagraph.height
                val droppedLines = layout.multiParagraph.didExceedMaxLines
                if (!ellipsized && (textHeight > node.size.height + SLACK_PX || droppedLines)) {
                    issues += Issue(
                        Kind.TEXT_CUT,
                        label,
                        "text needs ${dp(textHeight, density)}dp height, box is ${dp(node.size.height.toFloat(), density)}dp" +
                            if (droppedLines) " (lines dropped without …)" else "",
                    )
                } else if (!ellipsized && widestLine > node.size.width + SLACK_PX) {
                    issues += Issue(
                        Kind.TEXT_CUT,
                        label,
                        "text needs ${dp(widestLine, density)}dp width, box is ${dp(node.size.width.toFloat(), density)}dp",
                    )
                }
            }
        }

        if (scrollAncestor) return // scrolling can reveal the rest

        // 2. Partly hidden by a parent that clips.
        val hiddenW = unclipped.width - visible.width
        val hiddenH = unclipped.height - visible.height
        if (visible.width > 0f && visible.height > 0f && (hiddenW > SLACK_PX || hiddenH > SLACK_PX)) {
            issues += Issue(
                Kind.CLIPPED,
                label,
                "only ${dp(visible.width, density)}x${dp(visible.height, density)}dp of " +
                    "${dp(unclipped.width, density)}x${dp(unclipped.height, density)}dp visible",
            )
        }

        // 3. Outside the window with no way to scroll to it.
        val outside = unclipped.left < rootBounds.left - SLACK_PX ||
            unclipped.top < rootBounds.top - SLACK_PX ||
            unclipped.right > rootBounds.right + SLACK_PX ||
            unclipped.bottom > rootBounds.bottom + SLACK_PX
        if (outside) {
            issues += Issue(
                Kind.UNREACHABLE,
                label,
                "spans ${dp(unclipped.left, density)}..${dp(unclipped.right, density)} x " +
                    "${dp(unclipped.top, density)}..${dp(unclipped.bottom, density)}dp in a " +
                    "${dp(rootBounds.width, density)}x${dp(rootBounds.height, density)}dp window",
            )
        }

        // 4. Screen-reader label for tappable elements.
        if (isClickable && !isEditable && text.isNullOrBlank() && !hasLabel(node)) {
            issues += Issue(Kind.UNLABELED, label, "tappable, but TalkBack has nothing to read")
        }

        // 5. Tap targets.
        if (isClickable && !isEditable) {
            val w = unclipped.width / density
            val h = unclipped.height / density
            if (w < minTouchTargetDp || h < minTouchTargetDp) {
                issues += Issue(Kind.SMALL_TARGET, label, "${w.toInt()}x${h.toInt()}dp")
            }
        }
    }

    private fun textLayout(node: SemanticsNode): TextLayoutResult? {
        val action = node.config.getOrNull(SemanticsActions.GetTextLayoutResult)?.action ?: return null
        val results = mutableListOf<TextLayoutResult>()
        return if (action(results)) results.firstOrNull() else null
    }

    /** Text or content description on the node or anything inside it. */
    private fun innerLabel(node: SemanticsNode): String? {
        node.config.getOrNull(SemanticsProperties.Text)?.joinToString(" ") { it.text }?.takeIf { it.isNotBlank() }
            ?.let { return it }
        node.config.getOrNull(SemanticsProperties.ContentDescription)?.joinToString()?.takeIf { it.isNotBlank() }
            ?.let { return it }
        for (child in node.children) innerLabel(child)?.let { return it }
        return null
    }

    private fun hasLabel(node: SemanticsNode): Boolean = innerLabel(node) != null

    private fun describe(node: SemanticsNode, text: String?): String {
        val tag = node.config.getOrNull(SemanticsProperties.TestTag)
        val shown = (text?.takeIf { it.isNotBlank() } ?: innerLabel(node))?.take(48) ?: "(no label)"
        return if (tag != null) "\"$shown\" [$tag]" else "\"$shown\""
    }

    private fun dp(px: Float, density: Float): Int = (px / density).toInt()
}
