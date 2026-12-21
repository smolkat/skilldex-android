package com.smolkat.skilldex.ui

import android.app.AlertDialog
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.view.Gravity
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Toast
import com.smolkat.skilldex.core.GoalActionPlan
import com.smolkat.skilldex.core.GoalAnalyzer
import com.smolkat.skilldex.core.GoalDef
import com.smolkat.skilldex.core.OsrsMath
import com.smolkat.skilldex.core.PathStrategy
import com.smolkat.skilldex.core.ShoppingLine
import com.smolkat.skilldex.data.AppController

object Dialogs {

    fun openWiki(context: Context, url: String) {
        if (url.isBlank()) return
        try {
            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
        } catch (_: Exception) {
            Toast.makeText(context, "Could not open browser", Toast.LENGTH_SHORT).show()
        }
    }

    fun showShoppingList(
        context: Context,
        title: String,
        lines: List<ShoppingLine>,
        buffered: Boolean,
        palette: Palette
    ) {
        val root = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(palette.bg)
            val p = UiTheme.dp(context, 16f)
            setPadding(p, p, p, p)
        }
        root.addView(UiTheme.label(context, title, 16f, palette.textPrimary, bold = true))
        val sub = if (buffered) "Quantities include +5% buffer for mistakes/margins" else "Exact quantities (no buffer)"
        root.addView(UiTheme.label(context, sub, 11.5f, palette.textMuted))
        root.addView(UiTheme.spacer(context, 10f))

        if (lines.isEmpty()) {
            root.addView(UiTheme.label(context, "No GE materials needed for this plan!", 13f, palette.good, bold = true))
        } else {
            val totalCost = lines.sumOf { it.totalCost }
            val scroll = ScrollView(context)
            val listCol = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
            for (line in lines) {
                val card = UiTheme.card(context, palette, padDp = 10f, radiusDp = 10f)
                val row = LinearLayout(context).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                }
                val qtyStr = "${OsrsMath.formatInt(line.bufferedQty)}×"
                val left = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
                left.addView(UiTheme.label(context, "$qtyStr  ${line.name}", 13f, palette.textPrimary, bold = true, tabular = true))
                val limitNote = if (line.buyLimit > 0) {
                    "Limit ${OsrsMath.formatInt(line.buyLimit.toLong())}/4h · ${line.limitCycles} cycle${if (line.limitCycles == 1) "" else "s"}"
                } else {
                    "Coins / No GE limit"
                }
                left.addView(UiTheme.label(context, "${OsrsMath.formatGp(line.unitPrice)} ea · $limitNote", 11f, palette.textMuted, tabular = true))
                row.addView(left, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
                row.addView(UiTheme.label(context, OsrsMath.formatGp(line.totalCost), 13f, palette.accent, bold = true, tabular = true))
                card.addView(row)
                listCol.addView(card)
                listCol.addView(UiTheme.spacer(context, 6f))
            }
            scroll.addView(listCol)
            root.addView(scroll, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, UiTheme.dp(context, 320f)))
            root.addView(UiTheme.spacer(context, 8f))
            root.addView(UiTheme.divider(context, palette))
            root.addView(UiTheme.spacer(context, 8f))
            val totRow = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }
            totRow.addView(
                UiTheme.label(context, "Total Materials", 13.5f, palette.textPrimary, bold = true),
                LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            )
            totRow.addView(UiTheme.label(context, OsrsMath.formatGp(totalCost), 14.5f, palette.accent, bold = true, tabular = true))
            root.addView(totRow)
        }

        val dialog = AlertDialog.Builder(context)
            .setView(root)
            .setPositiveButton("Close", null)
            .setNeutralButton("Copy List") { _, _ ->
                val text = buildString {
                    appendLine("$title (${if (buffered) "+5%" else "exact"})")
                    for (l in lines) {
                        appendLine("- ${OsrsMath.formatInt(l.bufferedQty)}x ${l.name} (${OsrsMath.formatGp(l.totalCost)})")
                    }
                }
                val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                cm.setPrimaryClip(ClipData.newPlainText("SkillDex Shopping List", text))
                Toast.makeText(context, "Copied shopping list", Toast.LENGTH_SHORT).show()
            }
            .create()
        dialog.show()
    }

    fun showGoalActionPlan(
        context: Context,
        controller: AppController,
        goal: GoalDef,
        palette: Palette
    ) {
        var useBoost = false
        var strategy = PathStrategy.BALANCED
        var dialogRef: AlertDialog? = null

        val container = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(palette.bg)
            val p = UiTheme.dp(context, 15f)
            setPadding(p, p, p, p)
        }

        fun rebuild() {
            container.removeAllViews()
            val plan: GoalActionPlan = GoalAnalyzer.buildActionPlan(
                goal = goal,
                profile = controller.profile,
                strategy = strategy,
                dataset = controller.dataset,
                latestPrices = controller.latestPrices,
                avg1hPrices = controller.avg1hPrices,
                settings = controller.settings,
                useReliableBoost = useBoost
            )

            container.addView(UiTheme.label(context, goal.name, 16f, palette.textPrimary, bold = true))
            val sub = buildString {
                append(if (goal.isQuest) "${goal.tier} Quest" else "${goal.tier} Diary")
                if (goal.qp > 0) append(" · ${goal.qp} QP")
                if (goal.rewards.isNotEmpty()) append(" · ${goal.rewards.take(2).joinToString(", ")}")
            }
            container.addView(UiTheme.label(context, sub, 11.5f, palette.textMuted))
            container.addView(UiTheme.spacer(context, 10f))

            // Strategy + boost toggles
            val chipRow = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL }
            for (st in listOf(PathStrategy.FASTEST, PathStrategy.BALANCED, PathStrategy.CHEAPEST)) {
                chipRow.addView(
                    UiTheme.chip(context, st.shortLabel, strategy == st, palette, sizeSp = 11f, padH = 9f, padV = 5f) {
                        strategy = st
                        rebuild()
                    },
                    LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                        marginEnd = UiTheme.dp(context, 5f)
                    }
                )
            }
            chipRow.addView(
                UiTheme.chip(context, if (useBoost) "Boost ✓" else "No Boost", useBoost, palette, sizeSp = 11f, padH = 8f, padV = 5f) {
                    useBoost = !useBoost
                    rebuild()
                }
            )
            container.addView(chipRow)
            container.addView(UiTheme.spacer(context, 10f))

            val sumCard = UiTheme.card(context, palette, padDp = 10f, radiusDp = 12f)
            val sumRow = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }
            sumRow.addView(
                UiTheme.label(context, "Total: ${OsrsMath.formatHours(plan.totalHours)}", 14f, palette.textPrimary, bold = true, tabular = true),
                LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            )
            val gpColor = if (plan.totalNetGp >= 0L) palette.good else palette.bad
            sumRow.addView(
                UiTheme.label(
                    context,
                    if (controller.settings.ironmanMode) "IM Mode" else OsrsMath.formatSignedGp(plan.totalNetGp),
                    14f,
                    if (controller.settings.ironmanMode) palette.info else gpColor,
                    bold = true,
                    tabular = true
                )
            )
            sumCard.addView(sumRow)
            container.addView(sumCard)
            container.addView(UiTheme.spacer(context, 8f))

            val scroll = ScrollView(context)
            val listCol = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
            if (plan.skillRoadmaps.isEmpty()) {
                listCol.addView(UiTheme.label(context, "All required skill levels met${if (useBoost) " (with reliable boosts!)" else "!"}", 13f, palette.good, bold = true))
            } else {
                for (rm in plan.skillRoadmaps) {
                    val rowCard = UiTheme.card(context, palette, padDp = 10f, radiusDp = 10f)
                    val top = LinearLayout(context).apply {
                        orientation = LinearLayout.HORIZONTAL
                        gravity = Gravity.CENTER_VERTICAL
                    }
                    top.addView(
                        UiTheme.label(context, "${rm.skill} ${rm.startLevel} → ${rm.targetLevel}", 13.5f, palette.textPrimary, bold = true, tabular = true),
                        LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                    )
                    top.addView(UiTheme.label(context, OsrsMath.formatHours(rm.totalHours), 12.5f, palette.accent, bold = true, tabular = true))
                    rowCard.addView(top)

                    val stepNames = rm.steps.joinToString(" → ") { it.method.name }
                    rowCard.addView(UiTheme.label(context, stepNames, 11f, palette.textSecondary, maxLines = 2))
                    rowCard.addView(UiTheme.spacer(context, 6f))
                    val bot = LinearLayout(context).apply {
                        orientation = LinearLayout.HORIZONTAL
                        gravity = Gravity.CENTER_VERTICAL
                    }
                    val c = if (rm.totalNetGp >= 0L) palette.good else palette.bad
                    bot.addView(
                        UiTheme.label(
                            context,
                            if (controller.settings.ironmanMode) "${OsrsMath.formatInt(rm.totalActions)} actions" else OsrsMath.formatSignedGp(rm.totalNetGp),
                            11.5f,
                            if (controller.settings.ironmanMode) palette.textMuted else c,
                            bold = true,
                            tabular = true
                        ),
                        LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                    )
                    bot.addView(UiTheme.pillButton(context, "Open Planner →", palette, primary = false, sizeSp = 11f) {
                        dialogRef?.dismiss()
                        controller.openSkillTarget(rm.skill, rm.targetLevel, goal.name)
                    })
                    rowCard.addView(bot)
                    listCol.addView(rowCard)
                    listCol.addView(UiTheme.spacer(context, 6f))
                }
            }
            scroll.addView(listCol)
            container.addView(scroll, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, UiTheme.dp(context, 280f)))

            if (plan.combinedShopping.isNotEmpty() && !controller.settings.ironmanMode) {
                container.addView(UiTheme.spacer(context, 8f))
                container.addView(UiTheme.pillButton(context, "Combined Shopping List (${plan.combinedShopping.size} items)", palette, primary = true) {
                    showShoppingList(context, "${goal.name} Shopping", plan.combinedShopping, controller.settings.shoppingBuffer5Pct, palette)
                })
            }
        }

        rebuild()
        dialogRef = AlertDialog.Builder(context)
            .setView(container)
            .setPositiveButton("Close", null)
            .setNeutralButton("OSRS Wiki") { _, _ -> openWiki(context, goal.wikiUrl) }
            .create()
        dialogRef.show()
    }
}
