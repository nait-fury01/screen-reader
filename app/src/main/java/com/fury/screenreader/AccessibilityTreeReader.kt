package com.fury.screenreader

import android.graphics.Rect
import android.os.Build
import android.view.accessibility.AccessibilityNodeInfo
import java.util.ArrayDeque

data class AccessibilityNodeSnapshot(
    val boundsInScreen: Rect,
    val accessibleText: String,
    val className: String,
    val resourceId: String?,
    val text: String,
    val parentIndex: Int?,
    val packageName: String?,
)

data class AccessibilityScreenSnapshot(
    val nodes: List<AccessibilityNodeSnapshot>,
    val packageName: String?,
)

/** Captures visible nodes in the active accessibility subtree in depth-first screen order. */
object AccessibilityTreeReader {
    fun capture(root: AccessibilityNodeInfo): AccessibilityScreenSnapshot {
        data class PendingNode(val node: AccessibilityNodeInfo, val parentIndex: Int?)

        val stack = ArrayDeque<PendingNode>()
        val nodes = mutableListOf<AccessibilityNodeSnapshot>()
        val rootPackageName = root.packageName?.toString()
        stack.addLast(PendingNode(root, null))

        while (stack.isNotEmpty()) {
            val (node, parentIndex) = stack.removeLast()
            var childParentIndex = parentIndex
            try {
                if (node.isVisibleToUser) {
                    val text = accessibleText(node)
                    val bounds = Rect().also(node::getBoundsInScreen)
                    val className = node.className?.toString().orEmpty()
                    val index = nodes.size
                    nodes += AccessibilityNodeSnapshot(
                        boundsInScreen = bounds,
                        accessibleText = text,
                        className = className,
                        resourceId = node.viewIdResourceName,
                        text = node.text?.toString()?.trim().orEmpty(),
                        parentIndex = parentIndex,
                        packageName = node.packageName?.toString(),
                    )
                    childParentIndex = index
                }

                // Keep walking children even when a container itself is not visible;
                // child visibility is reported independently by some app hierarchies.
                for (index in node.childCount - 1 downTo 0) {
                    node.getChild(index)?.let { child ->
                        stack.addLast(PendingNode(child, childParentIndex))
                    }
                }
            } finally {
                node.recycle()
            }
        }

        return AccessibilityScreenSnapshot(
            nodes = nodes,
            packageName = rootPackageName,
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
