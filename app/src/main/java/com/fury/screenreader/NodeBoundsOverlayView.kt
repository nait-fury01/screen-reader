package com.fury.screenreader

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.view.View
import kotlin.math.max
import kotlin.math.min

class NodeBoundsOverlayView(context: Context) : View(context) {
    private var nodes: List<AccessibilityNodeSnapshot> = emptyList()
    private val density = resources.displayMetrics.density
    private val outlinePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFF00D7FF.toInt()
        style = Paint.Style.STROKE
        strokeWidth = 2f * density
    }
    private val labelBackgroundPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xCC101820.toInt()
        style = Paint.Style.FILL
    }
    private val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFFFFFFFF.toInt()
        textSize = 11f * density
        style = Paint.Style.FILL
    }

    init {
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
    }

    fun showNodes(updatedNodes: List<AccessibilityNodeSnapshot>) {
        nodes = updatedNodes
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        nodes.forEachIndexed { index, node ->
            val bounds = node.boundsInScreen
            if (bounds.isEmpty) return@forEachIndexed

            val left = max(0f, bounds.left.toFloat())
            val top = max(0f, bounds.top.toFloat())
            val right = min(width.toFloat(), bounds.right.toFloat())
            val bottom = min(height.toFloat(), bounds.bottom.toFloat())
            if (right <= left || bottom <= top) return@forEachIndexed

            canvas.drawRect(RectF(left, top, right, bottom), outlinePaint)

            val description = node.accessibleText.ifBlank {
                node.resourceId?.substringAfterLast('/') ?: node.className.substringAfterLast('.')
            }.take(36)
            val label = "${index + 1}: $description"
            val labelHeight = 16f * density
            val labelWidth = labelPaint.measureText(label) + 8f * density
            val labelLeft = left.coerceAtMost(max(0f, width - labelWidth))
            val labelTop = (top - labelHeight).coerceAtLeast(0f)
            canvas.drawRoundRect(
                labelLeft,
                labelTop,
                labelLeft + labelWidth,
                labelTop + labelHeight,
                3f * density,
                3f * density,
                labelBackgroundPaint,
            )
            canvas.drawText(
                label,
                labelLeft + 4f * density,
                labelTop + 12f * density,
                labelPaint,
            )
        }
    }
}
