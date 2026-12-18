package com.fury.screenreader

import android.graphics.Rect
import android.os.Build
import android.view.accessibility.AccessibilityNodeInfo
import java.util.ArrayDeque

data class AccessibilityNodeSnapshot(
    val boundsInScreen: Rect,
    val spokenText: String,
    val className: String,
    val resourceId: String?,
)

data class AccessibilityScreenSnapshot(
    val spokenText: String,
    val nodes: List<AccessibilityNodeSnapshot>,
)

/** Reads every node in the active accessibility subtree in depth-first screen order. */
object AccessibilityTreeReader {
    fun capture(root: AccessibilityNodeInfo): AccessibilityScreenSnapshot {
        val stack = ArrayDeque<AccessibilityNodeInfo>()
        val nodes = mutableListOf<AccessibilityNodeSnapshot>()
        val spokenParts = mutableListOf<String>()
        stack.addLast(root)

        while (stack.isNotEmpty()) {
            val node = stack.removeLast()
            try {
                if (node.isVisibleToUser) {
                    val text = accessibleText(node)
                    val bounds = Rect().also(node::getBoundsInScreen)
                    val className = node.className?.toString().orEmpty()
                    nodes += AccessibilityNodeSnapshot(
                        boundsInScreen = bounds,
                        spokenText = text,
                        className = className,
                        resourceId = node.viewIdResourceName,
                    )
                    if (text.isNotBlank()) spokenParts += text
                }

                // Keep walking children even when a container itself is not visible;
                // child visibility is reported independently by some app hierarchies.
                for (index in node.childCount - 1 downTo 0) {
                    node.getChild(index)?.let(stack::addLast)
                }
            } finally {
                node.recycle()
            }
        }

        return AccessibilityScreenSnapshot(
            spokenText = spokenParts.joinToString(separator = ". "),
            nodes = nodes,
        )
    }

    private fun accessibleText(node: AccessibilityNodeInfo): String {
        val values = linkedSetOf<String>()
        node.text?.toString()?.trim()?.takeIf(String::isNotEmpty)?.let(values::add)
        node.contentDescription?.toString()?.trim()?.takeIf(String::isNotEmpty)?.let(values::add)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            node.stateDescription?.toString()?.trim()?.takeIf(String::isNotEmpty)?.let(values::add)
        }
        if (node.isEditable && Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            node.hintText?.toString()?.trim()?.takeIf(String::isNotEmpty)?.let(values::add)
        }

        return values.joinToString(separator = ", ")
    }
}
