package com.smolkat.skilldex.ui

import android.app.AlertDialog
import android.content.Context
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.widget.EditText
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.TextView
import com.smolkat.skilldex.core.AltarType
import com.smolkat.skilldex.core.ComputedMethod
import com.smolkat.skilldex.core.GeEngine
import com.smolkat.skilldex.core.OsrsMath
import com.smolkat.skilldex.core.PathOptimizer
import com.smolkat.skilldex.core.PathStrategy
import com.smolkat.skilldex.data.AppController

class SkillsScreen(
    private val context: Context,
    private val controller: AppController
) {

    private var selectedSkill: String? = null
    private var targetLevel: Int = 99
    private var targetLabel: String? = null
    private var plannerModeRoadmap: Boolean = true
    private var strategy: PathStrategy = PathStrategy.BALANCED
    private var expandedMethodId: String? = null
    private var sortMethodsBy: Int = 0 // 0=XP/hr, 1=GP/XP, 2=Hours

    val root: ScrollView = ScrollView(context).apply {
        isVerticalScrollBarEnabled = false
    }
    private val content = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        val p = UiTheme.dp(context, 12f)
        setPadding(p, p, p, UiTheme.dp(context, 24f))
    }

    init {
        root.addView(content)
    }

    fun isInPlanner(): Boolean = selectedSkill != null

    fun closePlanner(): Boolean {
        if (selectedSkill != null) {
            selectedSkill = null
            targetLabel = null
            expandedMethodId = null
            return true
        }
        return false
    }

    fun openSkill(skill: String, targetLvl: Int, goalLabel: String? = null) {
        selectedSkill = skill
        val cur = controller.profile.levelOf(skill)
        targetLevel = targetLvl.coerceIn(cur.coerceAtLeast(1), 99)
        targetLabel = goalLabel
        expandedMethodId = null
    }

    fun render(palette: Palette) {
        root.setBackgroundColor(palette.bg)
        content.removeAllViews()
        val skill = selectedSkill
        if (skill == null) {
            renderGrid(palette)
        } else {
            renderPlanner(skill, palette)
        }
    }

    private fun renderGrid(palette: Palette) {
        val prof = controller.profile
        val liveCount = controller.latestPrices.size

        // Summary header card
        val header = UiTheme.card(context, palette, padDp = 12f, radiusDp = 16f)
        val topRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val titleCol = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
        val playerTitle = if (prof.rsn.isNotBlank()) prof.rsn else "SkillDex Planner"
        titleCol.addView(UiTheme.label(context, playerTitle, 17f, palette.textPrimary, bold = true, maxLines = 1))
        val sub = "Total ${OsrsMath.formatInt(prof.totalLevel.toLong())} · Combat ${prof.combatLevel} · ${OsrsMath.formatXp(prof.totalXp)} XP"
        titleCol.addView(UiTheme.label(context, sub, 11.5f, palette.textSecondary, tabular = true))
        topRow.addView(titleCol, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))

        val priceBadgeText = if (liveCount > 0) "LIVE GE" else "CACHED"
        val priceFg = if (liveCount > 0) palette.good else palette.warn
        topRow.addView(UiTheme.badge(context, priceBadgeText, priceFg, UiTheme.withAlpha(priceFg, 32)))
        topRow.addView(UiTheme.hSpacer(context, 6f))
        topRow.addView(UiTheme.pillButton(context, "GE ↻", palette, primary = false, sizeSp = 11f) {
            controller.refreshLivePrices()
        })
        header.addView(topRow)

        val flags = mutableListOf<String>()
        if (controller.settings.ironmanMode) flags.add("Ironman")
        if (controller.settings.f2pOnly) flags.add("F2P")
        flags.add(controller.settings.priceMode.shortLabel)
        if (controller.settings.applyGeTax && !controller.settings.ironmanMode) flags.add("2% Tax")
        flags.add("TV ${OsrsMath.formatGp(controller.settings.timeValueGpPerHour)}/h")
        header.addView(UiTheme.spacer(context, 6f))
        header.addView(UiTheme.label(context, flags.joinToString(" · "), 11f, palette.textMuted, tabular = true))
        content.addView(header)
        content.addView(UiTheme.spacer(context, 10f))

        // 3-column OSRS-style skill grid (24 skills including Sailing)
        val skills = OsrsMath.ALL_SKILLS
        var rowIdx = 0
        while (rowIdx < skills.size) {
            val row = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL }
            for (c in 0 until 3) {
                val i = rowIdx + c
                val lp = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                    if (c < 2) marginEnd = UiTheme.dp(context, 7f)
                }
                if (i < skills.size) {
                    row.addView(buildSkillTile(skills[i], palette), lp)
                } else {
                    row.addView(View(context), lp)
                }
            }
            content.addView(row)
            content.addView(UiTheme.spacer(context, 7f))
            rowIdx += 3
        }
    }

    private fun buildSkillTile(skill: String, palette: Palette): View {
        val xp = controller.profile.xpOf(skill)
        val lvl = OsrsMath.levelForXp(xp, virtual = false)
        val frac = OsrsMath.levelProgressFraction(xp)
        val remNext = if (lvl >= 99) (OsrsMath.MAX_XP - xp).coerceAtLeast(0L) else OsrsMath.xpRemaining(xp, lvl + 1)
        val skColor = UiTheme.skillColor(skill)

        val tile = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            background = UiTheme.rippleBg(
                fillColor = palette.surface,
                rippleColor = UiTheme.withAlpha(skColor, 48),
                radiusPx = UiTheme.dp(context, 14f).toFloat(),
                strokeColor = if (lvl >= 99) UiTheme.withAlpha(skColor, 140) else palette.border,
                strokePx = UiTheme.dp(context, if (lvl >= 99) 1.5f else 1f).coerceAtLeast(1)
            )
            val p = UiTheme.dp(context, 8f)
            setPadding(p, UiTheme.dp(context, 9f), p, UiTheme.dp(context, 8f))
            UiTheme.attachPressScale(this)
            setOnClickListener {
                openSkill(skill, 99)
                render(palette)
            }
        }

        val ring = SkillRingView(context).apply {
            progress = frac
            trackColor = palette.surfaceAlt
            arcColor = skColor
            textColor = if (lvl >= 99) skColor else palette.textPrimary
            centerText = lvl.toString()
            strokeDp = 3.2f
        }
        tile.addView(ring, LinearLayout.LayoutParams(UiTheme.dp(context, 46f), UiTheme.dp(context, 46f)))
        tile.addView(UiTheme.spacer(context, 4f))
        tile.addView(
            UiTheme.label(context, if (skill == "Construction") "Construc." else skill, 11.5f, palette.textPrimary, bold = true, maxLines = 1).apply {
                gravity = Gravity.CENTER
            }
        )
        val remText = if (lvl >= 99) "MAX" else "${OsrsMath.formatXp(remNext)} to ${lvl + 1}"
        tile.addView(
            UiTheme.label(context, remText, 9.5f, if (lvl >= 99) palette.good else palette.textMuted, tabular = true, maxLines = 1).apply {
                gravity = Gravity.CENTER
            }
        )
        return tile
    }

    private fun renderPlanner(skill: String, palette: Palette) {
        val prof = controller.profile
        val curXp = prof.xpOf(skill)
        val curLvl = OsrsMath.levelForXp(curXp, virtual = false)
        val safeTarget = targetLevel.coerceIn(curLvl, 99)
        targetLevel = safeTarget
        val xpNeeded = OsrsMath.xpRemaining(curXp, safeTarget)
        val skColor = UiTheme.skillColor(skill)

        // Header bar with Back + Skill Ring + Target summary
        val topCard = UiTheme.card(context, palette, padDp = 12f, radiusDp = 16f)
        val hdrRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        hdrRow.addView(UiTheme.pillButton(context, "← Skills", palette, primary = false, sizeSp = 11.5f) {
            closePlanner()
            render(palette)
        })
        hdrRow.addView(UiTheme.hSpacer(context, 10f))
        val ring = SkillRingView(context).apply {
            progress = OsrsMath.levelProgressFraction(curXp, safeTarget)
            trackColor = palette.surfaceAlt
            arcColor = skColor
            textColor = palette.textPrimary
            centerText = "$curLvl"
            strokeDp = 3.5f
        }
        hdrRow.addView(ring, LinearLayout.LayoutParams(UiTheme.dp(context, 44f), UiTheme.dp(context, 44f)))
        hdrRow.addView(UiTheme.hSpacer(context, 10f))
        val titleCol = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
        titleCol.addView(UiTheme.label(context, "$skill  ($curLvl → $safeTarget)", 16f, palette.textPrimary, bold = true, tabular = true))
        val goalSub = buildString {
            append("${OsrsMath.formatInt(xpNeeded)} XP remaining")
            if (!targetLabel.isNullOrBlank()) append(" · $targetLabel")
        }
        titleCol.addView(UiTheme.label(context, goalSub, 11.5f, palette.textSecondary, tabular = true, maxLines = 1))
        hdrRow.addView(titleCol, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        topCard.addView(hdrRow)

        topCard.addView(UiTheme.spacer(context, 10f))

        // Target picker row
        val tgtRow = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL }
        val nextLvl = (curLvl + 1).coerceAtMost(99)
        tgtRow.addView(
            UiTheme.chip(context, "Next ($nextLvl)", safeTarget == nextLvl && targetLabel == null, palette, sizeSp = 11.5f, padH = 10f) {
                targetLevel = nextLvl
                targetLabel = null
                render(palette)
            },
            LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = UiTheme.dp(context, 5f) }
        )
        tgtRow.addView(
            UiTheme.chip(context, "Lv 99", safeTarget == 99 && targetLabel == null, palette, sizeSp = 11.5f, padH = 10f) {
                targetLevel = 99
                targetLabel = null
                render(palette)
            },
            LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = UiTheme.dp(context, 5f) }
        )
        tgtRow.addView(
            UiTheme.chip(context, "Custom…", targetLabel == null && safeTarget != nextLvl && safeTarget != 99, palette, sizeSp = 11.5f, padH = 10f) {
                promptCustomTarget(skill, curLvl, palette)
            },
            LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        )
        topCard.addView(tgtRow)

        // One-tap Quest / Diary target chips for this skill
        val goalTargets = controller.dataset.goals
            .filter { (it.reqs[skill] ?: 0) > curLvl }
            .sortedBy { it.reqs[skill] ?: 99 }
            .distinctBy { it.reqs[skill] }
            .take(5)
        if (goalTargets.isNotEmpty()) {
            topCard.addView(UiTheme.spacer(context, 7f))
            val hs = HorizontalScrollView(context).apply { isHorizontalScrollBarEnabled = false }
            val chipRow = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL }
            for (g in goalTargets) {
                val lv = g.reqs[skill] ?: continue
                val shortG = g.milestone.ifBlank { g.name.take(14) }
                chipRow.addView(
                    UiTheme.chip(
                        context,
                        "$lv — $shortG",
                        safeTarget == lv && targetLabel == shortG,
                        palette,
                        sizeSp = 10.5f,
                        padH = 9f,
                        padV = 4.5f
                    ) {
                        targetLevel = lv
                        targetLabel = shortG
                        render(palette)
                    }
                )
                chipRow.addView(UiTheme.hSpacer(context, 5f))
            }
            hs.addView(chipRow)
            topCard.addView(hs)
        }
        content.addView(topCard)
        content.addView(UiTheme.spacer(context, 8f))

        // Prayer Altar quick toggle right inside Prayer planner!
        if (skill == "Prayer") {
            val altarRow = HorizontalScrollView(context).apply { isHorizontalScrollBarEnabled = false }
            val aCol = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL }
            for (a in AltarType.entries) {
                val label = when (a) {
                    AltarType.CHAOS_ALTAR -> "Chaos (50% save)"
                    AltarType.GILDED -> "Gilded 3.5×"
                    AltarType.ECTOFUNTUS -> "Ecto 4×"
                    AltarType.BURY -> "Bury 1×"
                }
                aCol.addView(UiTheme.chip(context, label, controller.settings.altarType == a, palette, sizeSp = 11f, padH = 9f, padV = 5f) {
                    controller.updateSettings { it.copy(altarType = a) }
                })
                aCol.addView(UiTheme.hSpacer(context, 5f))
            }
            altarRow.addView(aCol)
            content.addView(altarRow)
            content.addView(UiTheme.spacer(context, 8f))
        }

        // Mode toggle: Auto Roadmap vs All Methods
        val modeRow = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL }
        modeRow.addView(
            UiTheme.chip(context, "Auto Roadmap", plannerModeRoadmap, palette, sizeSp = 12f) {
                plannerModeRoadmap = true
                render(palette)
            },
            LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = UiTheme.dp(context, 6f) }
        )
        modeRow.addView(
            UiTheme.chip(context, "All Methods", !plannerModeRoadmap, palette, sizeSp = 12f) {
                plannerModeRoadmap = false
                render(palette)
            },
            LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        )
        content.addView(modeRow)
        content.addView(UiTheme.spacer(context, 8f))

        if (plannerModeRoadmap) {
            renderRoadmapView(skill, curXp, safeTarget, palette)
        } else {
            renderMethodExplorer(skill, curLvl, xpNeeded, palette)
        }
    }

    private fun renderRoadmapView(skill: String, curXp: Long, targetLvl: Int, palette: Palette) {
        // Strategy selector (4 chips)
        val stratRow = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL }
        for ((idx, st) in PathStrategy.entries.withIndex()) {
            stratRow.addView(
                UiTheme.chip(context, st.shortLabel, strategy == st, palette, sizeSp = 11f, padH = 6f, padV = 5.5f) {
                    strategy = st
                    render(palette)
                },
                LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                    if (idx < 3) marginEnd = UiTheme.dp(context, 4f)
                }
            )
        }
        content.addView(stratRow)
        content.addView(UiTheme.spacer(context, 8f))

        val rm = PathOptimizer.buildRoadmap(
            skill = skill,
            startXp = curXp,
            targetLevel = targetLvl,
            strategy = strategy,
            dataset = controller.dataset,
            latestPrices = controller.latestPrices,
            avg1hPrices = controller.avg1hPrices,
            settings = controller.settings
        )

        if (rm.steps.isEmpty()) {
            val emptyCard = UiTheme.card(context, palette)
            val msg = if (curXp >= OsrsMath.xpForLevel(targetLvl)) {
                "Target already reached! Pick a higher level."
            } else {
                "No methods match current filters (try disabling F2P/IM filter)."
            }
            emptyCard.addView(UiTheme.label(context, msg, 13f, palette.textSecondary))
            content.addView(emptyCard)
            return
        }

        // Roadmap summary card with stacked bracket bar
        val sumCard = UiTheme.card(context, palette, padDp = 13f, radiusDp = 15f)
        val topRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val kpiCol = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
        kpiCol.addView(UiTheme.label(context, "${strategy.label} Roadmap", 12f, palette.textMuted, bold = true))
        kpiCol.addView(UiTheme.label(context, OsrsMath.formatHours(rm.totalHours), 22f, palette.textPrimary, bold = true, tabular = true))
        topRow.addView(kpiCol, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))

        val gpCol = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.END
        }
        if (controller.settings.ironmanMode) {
            gpCol.addView(UiTheme.label(context, "Ironman", 11f, palette.info, bold = true))
            gpCol.addView(UiTheme.label(context, "${OsrsMath.formatInt(rm.totalActions)} acts", 14f, palette.textPrimary, bold = true, tabular = true))
        } else {
            val gpColor = if (rm.totalNetGp >= 0L) palette.good else palette.bad
            gpCol.addView(UiTheme.label(context, if (rm.totalNetGp >= 0L) "Net Profit" else "Net Cost", 11f, palette.textMuted, bold = true))
            gpCol.addView(UiTheme.label(context, OsrsMath.formatSignedGp(rm.totalNetGp), 18f, gpColor, bold = true, tabular = true))
        }
        topRow.addView(gpCol)
        sumCard.addView(topRow)

        sumCard.addView(UiTheme.spacer(context, 9f))
        val barColors = listOf(palette.accent, palette.info, palette.warn, palette.good, 0xFFC084FC.toInt())
        val bar = StackedBarView(context).apply {
            trackColor = palette.surfaceAlt
            segments = rm.steps.mapIndexed { i, s ->
                StackedBarView.Segment(s.computed.hoursToGoal.toFloat().coerceAtLeast(0.05f), barColors[i % barColors.size])
            }
        }
        sumCard.addView(bar, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, UiTheme.dp(context, 8f)))

        if (!controller.settings.ironmanMode && rm.shoppingList.isNotEmpty()) {
            sumCard.addView(UiTheme.spacer(context, 10f))
            sumCard.addView(UiTheme.pillButton(context, "Shopping List (${rm.shoppingList.size} items${if (rm.usedBuffer) ", +5%" else ""})", palette, primary = true) {
                Dialogs.showShoppingList(context, "$skill ${rm.startLevel}→${rm.targetLevel}", rm.shoppingList, rm.usedBuffer, palette)
            })
        }
        content.addView(sumCard)
        content.addView(UiTheme.spacer(context, 8f))

        // Step cards
        rm.steps.forEachIndexed { idx, step ->
            val segColor = barColors[idx % barColors.size]
            val card = buildMethodCard(
                cm = step.computed,
                palette = palette,
                headerPrefix = "Lv ${step.fromLevel}→${step.toLevel}",
                accentBarColor = segColor
            )
            content.addView(card)
            content.addView(UiTheme.spacer(context, 7f))
        }
    }

    private fun renderMethodExplorer(skill: String, curLvl: Int, xpNeeded: Long, palette: Palette) {
        val sortRow = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL }
        listOf("XP/hr", "GP/XP", "Fastest Hrs").forEachIndexed { idx, lbl ->
            sortRow.addView(
                UiTheme.chip(context, lbl, sortMethodsBy == idx, palette, sizeSp = 11.5f, padH = 9f, padV = 5f) {
                    sortMethodsBy = idx
                    render(palette)
                },
                LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                    if (idx < 2) marginEnd = UiTheme.dp(context, 5f)
                }
            )
        }
        content.addView(sortRow)
        content.addView(UiTheme.spacer(context, 8f))

        val evaluated = controller.dataset.methods
            .filter { it.skill.equals(skill, ignoreCase = true) }
            .filter { !controller.settings.f2pOnly || it.f2p }
            .map { meth ->
                GeEngine.computeMethod(
                    method = meth,
                    currentLevel = curLvl,
                    xpNeeded = xpNeeded,
                    dataset = controller.dataset,
                    latestPrices = controller.latestPrices,
                    avg1hPrices = controller.avg1hPrices,
                    settings = controller.settings
                )
            }
            .sortedWith(
                when (sortMethodsBy) {
                    1 -> compareByDescending<ComputedMethod> { it.unlocked }.thenByDescending { it.gpPerXp }.thenByDescending { it.effectiveXpPerHour }
                    2 -> compareByDescending<ComputedMethod> { it.unlocked }.thenBy { it.hoursToGoal }
                    else -> compareByDescending<ComputedMethod> { it.unlocked }.thenByDescending { it.effectiveXpPerHour }
                }
            )

        for (cm in evaluated) {
            content.addView(buildMethodCard(cm, palette, headerPrefix = "Lv ${cm.method.minLevel}+", accentBarColor = null))
            content.addView(UiTheme.spacer(context, 7f))
        }
    }

    private fun buildMethodCard(
        cm: ComputedMethod,
        palette: Palette,
        headerPrefix: String,
        accentBarColor: Int?
    ): View {
        val m = cm.method
        val expanded = expandedMethodId == m.id
        val card = UiTheme.card(context, palette, padDp = 12f, radiusDp = 14f)
        card.setOnClickListener {
            expandedMethodId = if (expanded) null else m.id
            render(palette)
        }

        // Top row: badge prefix + method name + locked/boost status
        val top = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val tagColor = accentBarColor ?: if (cm.unlocked) palette.accent else palette.textMuted
        top.addView(UiTheme.badge(context, headerPrefix, tagColor, UiTheme.withAlpha(tagColor, 32)))
        top.addView(UiTheme.hSpacer(context, 7f))
        top.addView(
            UiTheme.label(context, m.name, 13.5f, if (cm.unlocked || accentBarColor != null) palette.textPrimary else palette.textMuted, bold = true, maxLines = 1),
            LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        )
        if (!cm.unlocked && accentBarColor == null) {
            val statusTxt = if (cm.boostableUnlock) "BOOST" else "LOCKED"
            val stColor = if (cm.boostableUnlock) palette.warn else palette.bad
            top.addView(UiTheme.badge(context, statusTxt, stColor, UiTheme.withAlpha(stColor, 32)))
        }
        card.addView(top)
        card.addView(UiTheme.spacer(context, 7f))

        // KPI Row: XP/hr | GP/XP | Hours | Total GP
        val kpi = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL }
        fun addKpi(lbl: String, value: String, vColor: Int) {
            val col = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
            col.addView(UiTheme.label(context, lbl, 9.5f, palette.textMuted))
            col.addView(UiTheme.label(context, value, 12.5f, vColor, bold = true, tabular = true, maxLines = 1))
            kpi.addView(col, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        }
        addKpi("XP/HR", "${OsrsMath.formatXp(cm.effectiveXpPerHour.toLong())}", palette.textPrimary)
        if (controller.settings.ironmanMode) {
            addKpi("ACTIONS", OsrsMath.formatInt(cm.actionsNeeded), palette.textSecondary)
        } else {
            val gpXpColor = if (cm.gpPerXp > 0.01) palette.good else if (cm.gpPerXp < -0.01) palette.bad else palette.textSecondary
            addKpi("GP/XP", OsrsMath.formatGpPerXp(cm.gpPerXp), gpXpColor)
        }
        addKpi("TIME", OsrsMath.formatHours(cm.hoursToGoal), palette.info)
        if (!controller.settings.ironmanMode) {
            val totColor = if (cm.totalCostOrProfit >= 0L) palette.good else palette.bad
            addKpi("TOTAL", OsrsMath.formatSignedGp(cm.totalCostOrProfit), totColor)
        }
        card.addView(kpi)

        // Chips row
        card.addView(UiTheme.spacer(context, 6f))
        val chips = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val effColor = when (m.effort.rank) {
            0 -> palette.good
            1 -> palette.info
            2 -> palette.warn
            else -> palette.bad
        }
        chips.addView(UiTheme.badge(context, m.effort.shortLabel, effColor, UiTheme.withAlpha(effColor, 30), 10f))
        chips.addView(UiTheme.hSpacer(context, 4f))
        chips.addView(UiTheme.badge(context, if (m.f2p) "F2P" else "P2P", palette.textSecondary, palette.surfaceAlt, 10f))
        if (m.ironmanViable) {
            chips.addView(UiTheme.hSpacer(context, 4f))
            chips.addView(UiTheme.badge(context, "IM", palette.info, UiTheme.withAlpha(palette.info, 28), 10f))
        }
        if (cm.outfitApplied) {
            chips.addView(UiTheme.hSpacer(context, 4f))
            chips.addView(UiTheme.badge(context, "OUTFIT", palette.good, UiTheme.withAlpha(palette.good, 28), 10f))
        }
        if (cm.buyLimitBatches > 1 && !controller.settings.ironmanMode) {
            chips.addView(UiTheme.hSpacer(context, 4f))
            chips.addView(UiTheme.badge(context, "${cm.buyLimitBatches}× 4h limit", palette.warn, UiTheme.withAlpha(palette.warn, 28), 10f))
        }
        card.addView(chips)

        // Expandable detail section
        if (expanded) {
            card.addView(UiTheme.spacer(context, 9f))
            card.addView(UiTheme.divider(context, palette))
            card.addView(UiTheme.spacer(context, 8f))

            if (m.notes.isNotBlank()) {
                card.addView(UiTheme.label(context, m.notes, 11.5f, palette.textSecondary))
                card.addView(UiTheme.spacer(context, 6f))
            }

            if (cm.altarAppliedLabel.isNotBlank()) {
                card.addView(UiTheme.label(context, "Altar: ${cm.altarAppliedLabel}", 11f, palette.accent, bold = true))
                card.addView(UiTheme.spacer(context, 4f))
            }

            if (m.questReqs.isNotEmpty() || m.diaryReqs.isNotEmpty() || m.itemReqs.isNotEmpty()) {
                val reqTxt = (m.questReqs.map { "Quest: $it" } + m.diaryReqs.map { "Diary: $it" } + m.itemReqs).joinToString(" · ")
                card.addView(UiTheme.label(context, reqTxt, 11f, palette.warn))
                card.addView(UiTheme.spacer(context, 6f))
            }

            // Inputs / Outputs live breakdown
            if (cm.lines.isNotEmpty()) {
                card.addView(UiTheme.label(context, "Per Action Breakdown (${OsrsMath.formatInt(cm.actionsNeeded)} actions)", 11.5f, palette.textPrimary, bold = true))
                card.addView(UiTheme.spacer(context, 4f))
                for (ln in cm.lines) {
                    val r = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL }
                    val prefix = if (ln.isOutput) "OUT +" else "IN  −"
                    val qtyTxt = if (ln.qtyPerAction % 1.0 == 0.0) ln.qtyPerAction.toInt().toString() else String.format("%.2f", ln.qtyPerAction)
                    r.addView(
                        UiTheme.label(context, "$prefix$qtyTxt ${ln.name}", 11.5f, if (ln.isOutput) palette.good else palette.textSecondary, tabular = true),
                        LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                    )
                    val taxNote = if (ln.unitTax > 0L) " (-${ln.unitTax} tax)" else ""
                    r.addView(UiTheme.label(context, "${OsrsMath.formatGp(ln.unitPrice)}$taxNote", 11f, palette.textMuted, tabular = true))
                    card.addView(r)
                }
                if (cm.limitingItemName.isNotBlank() && cm.buyLimitBatches > 1) {
                    card.addView(UiTheme.label(context, "GE limit bottleneck: ${cm.limitingItemName} (${cm.buyLimitBatches} × 4h cycles)", 10.5f, palette.warn))
                }
                card.addView(UiTheme.spacer(context, 8f))
            }

            // Custom rate multiplier slider (-25% to +25%)
            val currentMult = controller.settings.methodRateMults[m.id] ?: 1.0
            val pctLabel = UiTheme.label(
                context,
                "Custom speed multiplier: ${((currentMult - 1.0) * 100).toInt().let { if (it >= 0) "+$it%" else "$it%" }}  (${OsrsMath.formatXp(cm.effectiveXpPerHour.toLong())} XP/hr)",
                11f,
                palette.textPrimary,
                bold = true,
                tabular = true
            )
            card.addView(pctLabel)
            val seek = SeekBar(context).apply {
                max = 50 // 0 -> 0.75, 25 -> 1.00, 50 -> 1.25
                progress = ((currentMult - 0.75) * 100.0).toInt().coerceIn(0, 50)
                setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                    override fun onProgressChanged(sb: SeekBar?, p: Int, fromUser: Boolean) {
                        val mult = 0.75 + (p / 100.0)
                        val pct = ((mult - 1.0) * 100).toInt()
                        pctLabel.text = "Custom speed multiplier: ${if (pct >= 0) "+$pct%" else "$pct%"}"
                    }
                    override fun onStartTrackingTouch(sb: SeekBar?) {}
                    override fun onStopTrackingTouch(sb: SeekBar?) {
                        val mult = 0.75 + ((sb?.progress ?: 25) / 100.0)
                        controller.updateSettings { s ->
                            val map = HashMap(s.methodRateMults)
                            if (kotlin.math.abs(mult - 1.0) < 0.005) map.remove(m.id) else map[m.id] = mult
                            s.copy(methodRateMults = map)
                        }
                    }
                })
            }
            card.addView(seek)
            card.addView(UiTheme.spacer(context, 6f))

            // Actions row
            val actRow = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL }
            if (m.inputs.isNotEmpty() && !controller.settings.ironmanMode) {
                val shop = PathOptimizer.buildShoppingList(listOf(cm), controller.settings.shoppingBuffer5Pct)
                actRow.addView(UiTheme.pillButton(context, "Shopping List", palette, primary = false, sizeSp = 11f) {
                    Dialogs.showShoppingList(context, m.name, shop, controller.settings.shoppingBuffer5Pct, palette)
                })
                actRow.addView(UiTheme.hSpacer(context, 8f))
            }
            actRow.addView(UiTheme.pillButton(context, "OSRS Wiki ↗", palette, primary = false, sizeSp = 11f) {
                Dialogs.openWiki(context, m.wikiUrl)
            })
            card.addView(actRow)
        }
        return card
    }

    private fun promptCustomTarget(skill: String, curLvl: Int, palette: Palette) {
        val input = EditText(context).apply {
            hint = "Level ($curLvl–99) or XP (e.g. 13034431)"
            inputType = InputType.TYPE_CLASS_NUMBER
            setTextColor(palette.textPrimary)
            setHintTextColor(palette.textMuted)
        }
        AlertDialog.Builder(context)
            .setTitle("Custom $skill Target")
            .setView(input)
            .setPositiveButton("Set") { _, _ ->
                val raw = input.text.toString().trim().toLongOrNull() ?: return@setPositiveButton
                val lvl = if (raw <= 99L) raw.toInt() else OsrsMath.levelForXp(raw, virtual = false)
                targetLevel = lvl.coerceIn(curLvl, 99)
                targetLabel = null
                render(palette)
            }
            .setNegativeButton("Cancel", null)
            .show()
    }
}
