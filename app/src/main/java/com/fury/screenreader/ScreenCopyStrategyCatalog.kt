package com.fury.screenreader

/** A screen-specific selection of independent clipboard items. */
data class ScreenCopySelection(
    val screenType: ScreenType,
    val textNodes: List<String>,
)

enum class ScreenType {
    BETTER_APP_MONEY_TRANSFER_CONFIRMATION,
    BETTER_APP_BUY_GOODS_CONFIRMATION,
    BETTER_APP_POCHI_CONFIRMATION,
    BETTER_APP_PAYBILL_CONFIRMATION,
}

/** Selects useful nodes from known screens using package, layout IDs, and row relationships. */
object ScreenCopyStrategyCatalog {
    const val BETTER_APP_PACKAGE = "com.lifestyle.betterApp"
    private const val LABEL_VIEW_ID = "$BETTER_APP_PACKAGE:id/2131364310"
    private const val VALUE_VIEW_ID = "$BETTER_APP_PACKAGE:id/2131364476"

    private data class PriorityField(val label: String)

    private data class ScreenRule(
        val screenType: ScreenType,
        val packageName: String,
        val titleMarkers: List<String>,
        val fieldsInPriorityOrder: List<PriorityField>,
    )

    private val rules = listOf(
        ScreenRule(
            screenType = ScreenType.BETTER_APP_MONEY_TRANSFER_CONFIRMATION,
            packageName = BETTER_APP_PACKAGE,
            titleMarkers = listOf("Confirm", "Send money to mobile number"),
            fieldsInPriorityOrder = listOf(
                PriorityField(label = "Send to"),
                PriorityField(label = "Amount"),
                PriorityField(label = "Transaction cost"),
            ),
        ),
        ScreenRule(
            screenType = ScreenType.BETTER_APP_BUY_GOODS_CONFIRMATION,
            packageName = BETTER_APP_PACKAGE,
            titleMarkers = listOf("Confirm", "Pay to Buy Goods"),
            fieldsInPriorityOrder = listOf(
                PriorityField(label = "Pay to"),
                PriorityField(label = "Till Number:"),
                PriorityField(label = "Amount"),
                PriorityField(label = "Transaction cost"),
            ),
        ),
        ScreenRule(
            screenType = ScreenType.BETTER_APP_POCHI_CONFIRMATION,
            packageName = BETTER_APP_PACKAGE,
            titleMarkers = listOf("Confirm", "Pay to Pochi La Biashara"),
            fieldsInPriorityOrder = listOf(
                PriorityField(label = "Send to"),
                PriorityField(label = "Amount"),
                PriorityField(label = "Transaction cost"),
            ),
        ),
        ScreenRule(
            screenType = ScreenType.BETTER_APP_PAYBILL_CONFIRMATION,
            packageName = BETTER_APP_PACKAGE,
            titleMarkers = listOf("Confirm", "Pay to Paybill"),
            fieldsInPriorityOrder = listOf(
                PriorityField(label = "Paybill number"),
                PriorityField(label = "Account number"),
                PriorityField(label = "Amount"),
                PriorityField(label = "Transaction cost"),
            ),
        ),
    )

    fun select(snapshot: AccessibilityScreenSnapshot): ScreenCopySelection? =
        rules.firstNotNullOfOrNull { rule -> apply(rule, snapshot) }

    private fun apply(
        rule: ScreenRule,
        snapshot: AccessibilityScreenSnapshot,
    ): ScreenCopySelection? {
        if (snapshot.packageName != rule.packageName) return null

        val screenText = snapshot.nodes.asSequence()
            .filter { it.packageName == rule.packageName }
            .map(AccessibilityNodeSnapshot::text)
            .toSet()
        if (!rule.titleMarkers.all(screenText::contains)) return null

        val selectedNodes = mutableListOf<String>()
        for (field in rule.fieldsInPriorityOrder) {
            val labelAndValue = snapshot.nodes.asSequence().filter { node ->
                node.packageName == rule.packageName &&
                    node.className == TEXT_VIEW_CLASS &&
                    node.resourceId == LABEL_VIEW_ID &&
                    node.text == field.label &&
                    node.parentIndex != null
            }.mapNotNull { label ->
                // Value text is read only after a static label identifies its row. The value
                // itself is never used as a selector, so it may change between transactions.
                val value = snapshot.nodes.firstOrNull { node ->
                    node.packageName == rule.packageName &&
                        node.parentIndex == label.parentIndex &&
                        node.className == TEXT_VIEW_CLASS &&
                        node.resourceId == VALUE_VIEW_ID &&
                        node.text.isNotBlank()
                }
                value?.let { label to it }
            }.firstOrNull() ?: return null

            selectedNodes += labelAndValue.first.text
            selectedNodes += labelAndValue.second.text
        }

        return ScreenCopySelection(
            screenType = rule.screenType,
            textNodes = selectedNodes,
        )
    }

    private const val TEXT_VIEW_CLASS = "android.widget.TextView"
}
