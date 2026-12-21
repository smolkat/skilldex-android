package com.smolkat.skilldex.ui

import android.content.Context
import android.view.Gravity
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.ScrollView
import com.smolkat.skilldex.core.ComputedMethod
import com.smolkat.skilldex.core.Effort
import com.smolkat.skilldex.core.GeEngine
import com.smolkat.skilldex.core.OsrsMath
import com.smolkat.skilldex.core.ProfitSort
import com.smolkat.skilldex.data.AppController

class ProfitScreen(
    private val context: Context,
    private val controller: AppController
) {

    private var alchMode: Boolean = false
    private var sortMode: ProfitSort = ProfitSort.BEST_GP_HR
    private var afkOnly: Boolean = false
    private var unlockedOnly: Boolean = false
    private var maxStartupGp: Long = 0L // 0 = Any

    // High Alch filters
    private var minAlchLimit: Int = 70
    private var maxAlchPrice: Long = 100_000L
    private var minAlchProfit: Long = 0L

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

    fun render(palette: Palette) {
        root.setBackgroundColor(palette.bg)
        content.removeAllViews()

        val header = UiTheme.card(context, palette, padDp = 12f, radiusDp = 16f)
        val hdrRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val titleCol = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
        titleCol.addView(UiTheme.label(context, "Profit & Break-Even Finder", 16.5f, palette.textPrimary, bold = true))
        titleCol.addView(UiTheme.label(context, "Live GE · ${controller.settings.priceMode.label}${if (controller.settings.applyGeTax) " · 2% tax" else ""}", 11f, palette.textMuted))
        hdrRow.addView(titleCol, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        hdrRow.addView(UiTheme.pillButton(context, "↻ GE", palette, primary = false, sizeSp = 11f) {
            controller.refreshLivePrices()
        })
        header.addView(hdrRow)

        header.addView(UiTheme.spacer(context, 10f))
        val modeRow = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL }
        modeRow.addView(
            UiTheme.chip(context, "Profitable Skilling", !alchMode, palette, sizeSp = 12f) {
                alchMode = false
                render(palette)
            },
            LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = UiTheme.dp(context, 6f) }
        )
        modeRow.addView(
            UiTheme.chip(context, "High Alch Live", alchMode, palette, sizeSp = 12f) {
                alchMode = true
                render(palette)
            },
            LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        )
        header.addView(modeRow)
        content.addView(header)
        content.addView(UiTheme.spacer(context, 9f))

        if (alchMode) {
            renderAlchFinder(palette)
        } else {
            renderSkillingFinder(palette)
        }
    }

    private fun renderSkillingFinder(palette: Palette) {
        if (controller.settings.ironmanMode) {
            val warn = UiTheme.card(context, palette)
            warn.addView(UiTheme.label(context, "Ironman Mode is enabled", 13f, palette.warn, bold = true))
            warn.addView(UiTheme.label(context, "GE profit calculations are paused in Ironman Mode. Toggle it off in Profile to scan live GE margins.", 11.5f, palette.textSecondary))
            content.addView(warn)
            return
        }

        // Sort row
        val sortRow = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL }
        for ((idx, sm) in ProfitSort.entries.withIndex()) {
            sortRow.addView(
                UiTheme.chip(context, sm.label, sortMode == sm, palette, sizeSp = 11f, padH = 8f, padV = 5f) {
                    sortMode = sm
                    render(palette)
                },
                LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                    if (idx < 2) marginEnd = UiTheme.dp(context, 5f)
                }
            )
        }
        content.addView(sortRow)
        content.addView(UiTheme.spacer(context, 6f))

        // Filters scroll row
        val hs = HorizontalScrollView(context).apply { isHorizontalScrollBarEnabled = false }
        val fRow = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL }
        fRow.addView(UiTheme.chip(context, "AFK Only", afkOnly, palette, 11f, 9f, 5f) {
            afkOnly = !afkOnly; render(palette)
        })
        fRow.addView(UiTheme.hSpacer(context, 5f))
        fRow.addView(UiTheme.chip(context, "Unlocked", unlockedOnly, palette, 11f, 9f, 5f) {
            unlockedOnly = !unlockedOnly; render(palette)
        })
        fRow.addView(UiTheme.hSpacer(context, 5f))
        fRow.addView(UiTheme.chip(context, "F2P Only", controller.settings.f2pOnly, palette, 11f, 9f, 5f) {
            controller.updateSettings { it.copy(f2pOnly = !it.f2pOnly) }
        })
        fRow.addView(UiTheme.hSpacer(context, 5f))
        for ((cap, lbl) in listOf(0L to "Any GP", 500_000L to "≤500K", 5_000_000L to "≤5M", 25_000_000L to "≤25M")) {
            fRow.addView(UiTheme.chip(context, lbl, maxStartupGp == cap, palette, 11f, 8f, 5f) {
                maxStartupGp = cap; render(palette)
            })
            fRow.addView(UiTheme.hSpacer(context, 4f))
        }
        hs.addView(fRow)
        content.addView(hs)
        content.addView(UiTheme.spacer(context, 9f))

        val results = controller.dataset.methods
            .filter { !controller.settings.f2pOnly || it.f2p }
            .filter { !afkOnly || it.effort == Effort.AFK }
            .filter { it.inputs.isNotEmpty() || it.outputs.isNotEmpty() || it.category == "profit" }
            .map { meth ->
                val curLvl = controller.profile.levelOf(meth.skill)
                val targetXp = OsrsMath.xpForLevel((curLvl + 1).coerceAtMost(99))
                val rem = (targetXp - controller.profile.xpOf(meth.skill)).coerceAtLeast(meth.xpPerAction.toLong() * 100L)
                GeEngine.computeMethod(
                    method = meth,
                    currentLevel = curLvl,
                    xpNeeded = rem,
                    dataset = controller.dataset,
                    latestPrices = controller.latestPrices,
                    avg1hPrices = controller.avg1hPrices,
                    settings = controller.settings
                )
            }
            .filter { cm ->
                val nearUnlocked = if (unlockedOnly) cm.unlocked else cm.effectiveLevel >= cm.method.minLevel - 5
                val profitableOrEven = cm.gpPerHour >= -20_000.0 && (cm.method.outputs.isNotEmpty() || cm.method.category == "profit")
                val underCap = maxStartupGp <= 0L || cm.startupCapital <= maxStartupGp
                nearUnlocked && profitableOrEven && underCap
            }
            .sortedWith(
                when (sortMode) {
                    ProfitSort.BEST_GP_HR -> compareByDescending<ComputedMethod> { it.gpPerHour }
                    ProfitSort.BEST_XP_HR -> compareByDescending<ComputedMethod> { it.effectiveXpPerHour }
                    ProfitSort.HYBRID -> compareByDescending<ComputedMethod> {
                        it.gpPerHour + it.effectiveXpPerHour * 10.0
                    }
                }
            )
            .take(50)

        if (results.isEmpty()) {
            val empty = UiTheme.card(context, palette)
            empty.addView(UiTheme.label(context, "No profitable methods match filters right now. Try relaxing Unlocked/AFK/Startup GP or refresh GE prices.", 12.5f, palette.textSecondary))
            content.addView(empty)
            return
        }

        for (cm in results) {
            val m = cm.method
            val card = UiTheme.card(context, palette, padDp = 11f, radiusDp = 13f)
            card.setOnClickListener {
                controller.openSkillTarget(m.skill, (controller.profile.levelOf(m.skill) + 5).coerceAtMost(99))
            }
            val top = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }
            val skColor = UiTheme.skillColor(m.skill)
            top.addView(UiTheme.badge(context, OsrsMath.shortSkill(m.skill), skColor, UiTheme.withAlpha(skColor, 34), 10f))
            top.addView(UiTheme.hSpacer(context, 7f))
            top.addView(
                UiTheme.label(context, m.name, 13f, palette.textPrimary, bold = true, maxLines = 1),
                LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            )
            val gpColor = if (cm.gpPerHour >= 0.0) palette.good else palette.warn
            top.addView(UiTheme.label(context, "${OsrsMath.formatSignedGp(cm.gpPerHour.toLong())}/h", 13f, gpColor, bold = true, tabular = true))
            card.addView(top)

            card.addView(UiTheme.spacer(context, 5f))
            val bot = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }
            val statusTxt = if (cm.unlocked) "Lv ${m.minLevel}" else "Lv ${m.minLevel} (+${m.minLevel - cm.effectiveLevel})"
            bot.addView(
                UiTheme.label(
                    context,
                    "$statusTxt · ${OsrsMath.formatXp(cm.effectiveXpPerHour.toLong())} XP/hr · ${OsrsMath.formatGpPerXp(cm.gpPerXp)}",
                    11f,
                    palette.textSecondary,
                    tabular = true,
                    maxLines = 1
                ),
                LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            )
            bot.addView(UiTheme.badge(context, m.effort.shortLabel, palette.textSecondary, palette.surfaceAlt, 9.5f))
            card.addView(bot)

            if (cm.startupCapital > 0L) {
                card.addView(UiTheme.label(context, "Startup: ~${OsrsMath.formatGp(cm.startupCapital)}", 10.5f, palette.textMuted, tabular = true))
            }
            content.addView(card)
            content.addView(UiTheme.spacer(context, 6f))
        }
    }

    private fun renderAlchFinder(palette: Palette) {
        val natPrice = GeEngine.resolveUnitPrice(
            GeEngine.NATURE_RUNE_ID, false, controller.dataset,
            controller.latestPrices, controller.avg1hPrices, controller.settings.priceMode
        ).first
        val infoCard = UiTheme.card(context, palette, padDp = 10f, radiusDp = 12f)
        infoCard.addView(
            UiTheme.label(
                context,
                "Nature rune: ${OsrsMath.formatGp(natPrice)} · High Alch pays raw coins (0% GE tax) · 78K Magic XP/hr",
                11.5f,
                palette.accent,
                bold = true,
                tabular = true
            )
        )
        content.addView(infoCard)
        content.addView(UiTheme.spacer(context, 7f))

        // Filter row 1: min 4h buy limit
        val r1 = HorizontalScrollView(context).apply { isHorizontalScrollBarEnabled = false }
        val c1 = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL }
        c1.addView(UiTheme.label(context, "Limit: ", 11f, palette.textMuted).apply { setPadding(0, UiTheme.dp(context, 5f), 0, 0) })
        for ((lim, lbl) in listOf(70 to "70+", 500 to "500+", 2000 to "2K+", 10000 to "10K+")) {
            c1.addView(UiTheme.chip(context, lbl, minAlchLimit == lim, palette, 11f, 8f, 4.5f) {
                minAlchLimit = lim; render(palette)
            })
            c1.addView(UiTheme.hSpacer(context, 4f))
        }
        c1.addView(UiTheme.hSpacer(context, 6f))
        c1.addView(UiTheme.label(context, "Max: ", 11f, palette.textMuted).apply { setPadding(0, UiTheme.dp(context, 5f), 0, 0) })
        for ((cap, lbl) in listOf(5_000L to "5K", 25_000L to "25K", 100_000L to "100K", 0L to "Any")) {
            c1.addView(UiTheme.chip(context, lbl, maxAlchPrice == cap, palette, 11f, 8f, 4.5f) {
                maxAlchPrice = cap; render(palette)
            })
            c1.addView(UiTheme.hSpacer(context, 4f))
        }
        r1.addView(c1)
        content.addView(r1)
        content.addView(UiTheme.spacer(context, 5f))

        // Filter row 2: min profit + F2P
        val r2 = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL }
        for ((mp, lbl) in listOf(0L to "≥0 gp", 100L to "+100", 250L to "+250", -150L to "Near Even")) {
            r2.addView(
                UiTheme.chip(context, lbl, minAlchProfit == mp, palette, 11f, 7f, 4.5f) {
                    minAlchProfit = mp; render(palette)
                },
                LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = UiTheme.dp(context, 4f) }
            )
        }
        r2.addView(UiTheme.chip(context, "F2P", controller.settings.f2pOnly, palette, 11f, 9f, 4.5f) {
            controller.updateSettings { it.copy(f2pOnly = !it.f2pOnly) }
        })
        content.addView(r2)
        content.addView(UiTheme.spacer(context, 8f))

        val opps = GeEngine.findHighAlchOpportunities(
            dataset = controller.dataset,
            latestPrices = controller.latestPrices,
            avg1hPrices = controller.avg1hPrices,
            mode = controller.settings.priceMode,
            minBuyLimit = minAlchLimit,
            maxItemPrice = maxAlchPrice,
            minProfitPerAlch = minAlchProfit,
            f2pOnly = controller.settings.f2pOnly
        ).take(60)

        if (opps.isEmpty()) {
            val empty = UiTheme.card(context, palette)
            empty.addView(UiTheme.label(context, "No High Alch items match these filters. Try lowering Min Limit or Min Profit.", 12.5f, palette.textSecondary))
            content.addView(empty)
            return
        }

        for (op in opps) {
            val card = UiTheme.card(context, palette, padDp = 11f, radiusDp = 13f)
            val top = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }
            top.addView(
                UiTheme.label(context, op.name, 13.5f, palette.textPrimary, bold = true, maxLines = 1),
                LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            )
            val c = if (op.profitPerAlch >= 0L) palette.good else palette.bad
            top.addView(UiTheme.label(context, "${OsrsMath.formatSignedGp(op.profitPerAlch)}/alch", 13f, c, bold = true, tabular = true))
            card.addView(top)

            card.addView(UiTheme.spacer(context, 4f))
            val sub = "Buy ${OsrsMath.formatInt(op.buyPrice)} · Alch ${OsrsMath.formatInt(op.highAlchValue)} · ${OsrsMath.formatSignedGp(op.profitPerHour)}/hr"
            card.addView(UiTheme.label(context, sub, 11f, palette.textSecondary, tabular = true))

            val foot = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }
            foot.addView(
                UiTheme.label(
                    context,
                    "Limit ${OsrsMath.formatInt(op.buyLimit.toLong())}/4h (${OsrsMath.formatSignedGp(op.maxProfitPerLimit)}/cycle) · ROI ${String.format("%.1f", op.roiPct)}%",
                    10.5f,
                    palette.textMuted,
                    tabular = true
                ),
                LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            )
            foot.addView(UiTheme.badge(context, if (op.members) "P2P" else "F2P", palette.textSecondary, palette.surfaceAlt, 9.5f))
            card.addView(foot)
            content.addView(card)
            content.addView(UiTheme.spacer(context, 6f))
        }
    }
}
