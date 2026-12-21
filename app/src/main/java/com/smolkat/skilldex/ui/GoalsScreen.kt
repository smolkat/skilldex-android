package com.smolkat.skilldex.ui

import android.content.Context
import android.text.Editable
import android.text.TextWatcher
import android.view.Gravity
import android.widget.EditText
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.ScrollView
import com.smolkat.skilldex.core.GoalAnalyzer
import com.smolkat.skilldex.core.GoalEvaluation
import com.smolkat.skilldex.core.OsrsMath
import com.smolkat.skilldex.data.AppController

class GoalsScreen(
    private val context: Context,
    private val controller: AppController
) {

    private var searchQuery: String = ""
    private var selectedMilestone: String = "All"
    private var lastPalette: Palette? = null

    private val milestones = listOf(
        "All", "Closest", "Barrows Gloves", "Fairy Rings", "Piety", "Thralls",
        "SotE", "DS2", "DT2", "MM2", "Hard Diaries", "Elite Diaries"
    )

    val root: LinearLayout = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
    }
    private val topControls = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(UiTheme.dp(context, 12f), UiTheme.dp(context, 12f), UiTheme.dp(context, 12f), UiTheme.dp(context, 6f))
    }
    private val scroll = ScrollView(context).apply { isVerticalScrollBarEnabled = false }
    private val listCol = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(UiTheme.dp(context, 12f), UiTheme.dp(context, 4f), UiTheme.dp(context, 12f), UiTheme.dp(context, 24f))
    }

    private val searchInput = EditText(context).apply {
        hint = "Search quests, diaries, rewards…"
        textSize = 13.5f
        setSingleLine(true)
        addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
            override fun afterTextChanged(s: Editable?) {
                val q = s?.toString()?.trim().orEmpty()
                if (q != searchQuery) {
                    searchQuery = q
                    lastPalette?.let { renderListOnly(it) }
                }
            }
        })
    }

    private val chipsScroll = HorizontalScrollView(context).apply { isHorizontalScrollBarEnabled = false }
    private val chipsRow = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL }

    init {
        topControls.addView(searchInput)
        topControls.addView(UiTheme.spacer(context, 8f))
        chipsScroll.addView(chipsRow)
        topControls.addView(chipsScroll)
        root.addView(topControls)
        scroll.addView(listCol)
        root.addView(scroll, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f))
    }

    fun render(palette: Palette) {
        lastPalette = palette
        root.setBackgroundColor(palette.bg)
        searchInput.setTextColor(palette.textPrimary)
        searchInput.setHintTextColor(palette.textMuted)
        searchInput.background = UiTheme.roundedBg(
            palette.surface,
            UiTheme.dp(context, 12f).toFloat(),
            palette.border,
            UiTheme.dp(context, 1f).coerceAtLeast(1)
        )
        searchInput.setPadding(UiTheme.dp(context, 12f), UiTheme.dp(context, 9f), UiTheme.dp(context, 12f), UiTheme.dp(context, 9f))

        chipsRow.removeAllViews()
        for (ms in milestones) {
            chipsRow.addView(UiTheme.chip(context, ms, selectedMilestone == ms, palette, sizeSp = 11f, padH = 10f, padV = 5f) {
                selectedMilestone = ms
                render(palette)
            })
            chipsRow.addView(UiTheme.hSpacer(context, 5f))
        }

        renderListOnly(palette)
    }

    private fun renderListOnly(palette: Palette) {
        listCol.removeAllViews()
        val prof = controller.profile
        val allEvals = controller.dataset.goals.map { GoalAnalyzer.evaluate(it, prof) }
        val closest = GoalAnalyzer.closestUnlocks(controller.dataset.goals, prof, maxMissingLevels = 3)

        val unlockedCount = allEvals.count { it.unlockedHard }
        val boostReadyCount = allEvals.count { !it.unlockedHard && it.unlockedWithBoost }

        val sumCard = UiTheme.card(context, palette, padDp = 11f, radiusDp = 14f)
        val sumRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        sumRow.addView(
            UiTheme.label(
                context,
                "$unlockedCount / ${allEvals.size} goals met  ·  $boostReadyCount boostable now",
                12.5f,
                palette.textPrimary,
                bold = true,
                tabular = true
            ),
            LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        )
        sumRow.addView(UiTheme.badge(context, "${closest.size} close", palette.accent, palette.accentSoft))
        sumCard.addView(sumRow)
        listCol.addView(sumCard)
        listCol.addView(UiTheme.spacer(context, 10f))

        // Show Closest Unlocks highlight block when on "All" and not searching
        if (selectedMilestone == "All" && searchQuery.isEmpty() && closest.isNotEmpty()) {
            listCol.addView(UiTheme.label(context, "Closest Unlocks (0–3 levels away)", 13f, palette.accent, bold = true))
            listCol.addView(UiTheme.spacer(context, 6f))
            for (ev in closest.take(6)) {
                listCol.addView(buildGoalCard(ev, palette))
                listCol.addView(UiTheme.spacer(context, 6f))
            }
            listCol.addView(UiTheme.spacer(context, 6f))
            listCol.addView(UiTheme.label(context, "All Quests & Diaries", 13f, palette.textSecondary, bold = true))
            listCol.addView(UiTheme.spacer(context, 6f))
        }

        val q = searchQuery.lowercase()
        val filtered = allEvals.filter { ev ->
            val g = ev.goal
            val msMatch = when (selectedMilestone) {
                "All" -> true
                "Closest" -> !ev.unlockedHard && (ev.unlockedWithBoost || ev.totalMissingLevels <= 3)
                else -> g.milestone.equals(selectedMilestone, ignoreCase = true) ||
                    g.name.contains(selectedMilestone, ignoreCase = true)
            }
            val qMatch = q.isEmpty() ||
                g.name.lowercase().contains(q) ||
                g.milestone.lowercase().contains(q) ||
                g.rewards.any { it.lowercase().contains(q) } ||
                g.reqs.keys.any { it.lowercase().contains(q) }
            msMatch && qMatch
        }.sortedWith(
            compareByDescending<GoalEvaluation> { it.unlockedWithBoost && !it.unlockedHard }
                .thenBy { if (it.unlockedHard) 1 else 0 }
                .thenBy { it.totalMissingLevelsWithBoost }
                .thenBy { it.goal.name }
        )

        if (filtered.isEmpty()) {
            val empty = UiTheme.card(context, palette)
            empty.addView(UiTheme.label(context, "No matching quests or diaries found.", 12.5f, palette.textSecondary))
            listCol.addView(empty)
            return
        }

        for (ev in filtered) {
            listCol.addView(buildGoalCard(ev, palette))
            listCol.addView(UiTheme.spacer(context, 6f))
        }
    }

    private fun buildGoalCard(ev: GoalEvaluation, palette: Palette): LinearLayout {
        val g = ev.goal
        val card = UiTheme.card(context, palette, padDp = 11f, radiusDp = 13f)
        card.setOnClickListener {
            Dialogs.showGoalActionPlan(context, controller, g, palette)
        }

        val top = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        top.addView(
            UiTheme.label(context, g.name, 13.5f, palette.textPrimary, bold = true, maxLines = 1),
            LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        )
        val statusBadge = when {
            ev.unlockedHard -> Triple("READY", palette.good, UiTheme.withAlpha(palette.good, 34))
            ev.unlockedWithBoost -> Triple("BOOSTABLE", palette.warn, UiTheme.withAlpha(palette.warn, 36))
            else -> Triple("-${ev.totalMissingLevels} lvl", palette.bad, UiTheme.withAlpha(palette.bad, 30))
        }
        top.addView(UiTheme.badge(context, statusBadge.first, statusBadge.second, statusBadge.third, 10f))
        card.addView(top)

        val meta = buildString {
            append(if (g.isQuest) "${g.tier} Quest" else "${g.tier} Diary")
            if (g.qp > 0) append(" · ${g.qp} QP")
            if (g.rewards.isNotEmpty()) append(" · ${g.rewards.take(2).joinToString(", ")}")
        }
        card.addView(UiTheme.label(context, meta, 11f, palette.textMuted, maxLines = 1))

        if (ev.gaps.isNotEmpty()) {
            card.addView(UiTheme.spacer(context, 5f))
            val gapText = ev.gaps.take(5).joinToString("  ·  ") { gap ->
                val mark = if (gap.boostableNow) "⚡" else ""
                "$mark${OsrsMath.shortSkill(gap.skill)} ${gap.currentLevel}/${gap.requiredLevel}"
            } + if (ev.gaps.size > 5) "  +${ev.gaps.size - 5} more" else ""
            card.addView(
                UiTheme.label(
                    context,
                    gapText,
                    11f,
                    if (ev.unlockedWithBoost) palette.warn else palette.textSecondary,
                    bold = ev.unlockedWithBoost,
                    tabular = true,
                    maxLines = 2
                )
            )
            // One-tap deep-link chip for the biggest gap or first missing skill
            val boostHints = ev.gaps.firstOrNull { it.boostableNow }?.boostHint
            if (!boostHints.isNullOrBlank()) {
                card.addView(UiTheme.label(context, boostHints, 10.5f, palette.good))
            }
        } else {
            card.addView(UiTheme.label(context, "All skill requirements met!", 10.5f, palette.good))
        }
        return card
    }
}
