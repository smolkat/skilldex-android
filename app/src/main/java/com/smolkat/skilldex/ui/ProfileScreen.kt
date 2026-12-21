package com.smolkat.skilldex.ui

import android.app.AlertDialog
import android.content.Context
import android.text.InputType
import android.view.Gravity
import android.widget.EditText
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import com.smolkat.skilldex.core.AccentPalette
import com.smolkat.skilldex.core.AccountPreset
import com.smolkat.skilldex.core.AltarType
import com.smolkat.skilldex.core.GameMode
import com.smolkat.skilldex.core.OsrsMath
import com.smolkat.skilldex.core.PriceMode
import com.smolkat.skilldex.core.ThemeMode
import com.smolkat.skilldex.data.AppController

class ProfileScreen(
    private val context: Context,
    private val controller: AppController
) {

    private var selectedMode: GameMode = controller.profile.mode

    val root: ScrollView = ScrollView(context).apply {
        isVerticalScrollBarEnabled = false
    }
    private val content = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        val p = UiTheme.dp(context, 12f)
        setPadding(p, p, p, UiTheme.dp(context, 28f))
    }

    init {
        root.addView(content)
    }

    fun render(palette: Palette) {
        root.setBackgroundColor(palette.bg)
        content.removeAllViews()
        val prof = controller.profile
        val s = controller.settings

        // --- 1. Official OSRS Hiscores Import ---
        val hsCard = UiTheme.card(context, palette, padDp = 13f, radiusDp = 16f)
        hsCard.addView(UiTheme.label(context, "OSRS Hiscores Import", 15f, palette.textPrimary, bold = true))
        val profSub = if (prof.isImported) {
            "${prof.rsn} (${prof.mode.shortLabel}) · Total ${prof.totalLevel} · Cmb ${prof.combatLevel} · ${OsrsMath.formatXp(prof.totalXp)} XP"
        } else {
            "Fetch all 24 skill levels & exact XP from official OSRS Hiscores"
        }
        hsCard.addView(UiTheme.label(context, profSub, 11.5f, palette.textSecondary, tabular = true))
        hsCard.addView(UiTheme.spacer(context, 9f))

        val rsnInput = EditText(context).apply {
            hint = "RuneScape Name (RSN)"
            setText(prof.rsn)
            setTextColor(palette.textPrimary)
            setHintTextColor(palette.textMuted)
            setSingleLine(true)
            background = UiTheme.roundedBg(palette.surfaceAlt, UiTheme.dp(context, 10f).toFloat(), palette.border, UiTheme.dp(context, 1f).coerceAtLeast(1))
            setPadding(UiTheme.dp(context, 12f), UiTheme.dp(context, 9f), UiTheme.dp(context, 12f), UiTheme.dp(context, 9f))
        }
        val inputRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        inputRow.addView(rsnInput, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
            marginEnd = UiTheme.dp(context, 8f)
        })
        inputRow.addView(UiTheme.pillButton(context, if (controller.isBusy) "…" else "Import", palette, primary = true) {
            controller.importHiscores(rsnInput.text.toString(), selectedMode)
        })
        hsCard.addView(inputRow)
        hsCard.addView(UiTheme.spacer(context, 8f))

        // Game modes row
        val modeRow = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL }
        GameMode.entries.forEachIndexed { idx, gm ->
            modeRow.addView(
                UiTheme.chip(context, gm.shortLabel, selectedMode == gm, palette, sizeSp = 11f, padH = 6f, padV = 5f) {
                    selectedMode = gm
                    render(palette)
                },
                LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                    if (idx < GameMode.entries.lastIndex) marginEnd = UiTheme.dp(context, 4f)
                }
            )
        }
        hsCard.addView(modeRow)
        hsCard.addView(UiTheme.spacer(context, 10f))

        // Quick Presets
        hsCard.addView(UiTheme.label(context, "Quick Presets", 11.5f, palette.textMuted, bold = true))
        hsCard.addView(UiTheme.spacer(context, 5f))
        val presetScroll = HorizontalScrollView(context).apply { isHorizontalScrollBarEnabled = false }
        val presetRow = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL }
        for (preset in AccountPreset.entries) {
            presetRow.addView(UiTheme.chip(context, preset.label, false, palette, sizeSp = 11f, padH = 9f, padV = 5f) {
                controller.applyPreset(preset)
            })
            presetRow.addView(UiTheme.hSpacer(context, 5f))
        }
        presetRow.addView(UiTheme.chip(context, "Edit Skill…", false, palette, sizeSp = 11f, padH = 9f, padV = 5f) {
            showManualSkillEditor(palette)
        })
        presetScroll.addView(presetRow)
        hsCard.addView(presetScroll)
        content.addView(hsCard)
        content.addView(UiTheme.spacer(context, 10f))

        // --- 2. Account Setup & Multipliers ---
        val setupCard = UiTheme.card(context, palette, padDp = 13f, radiusDp = 16f)
        setupCard.addView(UiTheme.label(context, "Account Setup & Multipliers", 15f, palette.textPrimary, bold = true))
        setupCard.addView(UiTheme.spacer(context, 8f))

        // Toggle chips row
        val togRow = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL }
        togRow.addView(
            UiTheme.chip(context, "Ironman", s.ironmanMode, palette, 11.5f, 8f, 6f) {
                controller.updateSettings { it.copy(ironmanMode = !it.ironmanMode) }
            },
            LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = UiTheme.dp(context, 5f) }
        )
        togRow.addView(
            UiTheme.chip(context, "F2P Only", s.f2pOnly, palette, 11.5f, 8f, 6f) {
                controller.updateSettings { it.copy(f2pOnly = !it.f2pOnly) }
            },
            LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = UiTheme.dp(context, 5f) }
        )
        togRow.addView(
            UiTheme.chip(context, "+5% Buffer", s.shoppingBuffer5Pct, palette, 11.5f, 8f, 6f) {
                controller.updateSettings { it.copy(shoppingBuffer5Pct = !it.shoppingBuffer5Pct) }
            },
            LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        )
        setupCard.addView(togRow)
        setupCard.addView(UiTheme.spacer(context, 10f))

        // Time Value (GP/hr) Slider
        val tvLabel = UiTheme.label(
            context,
            "Time Value (Balanced Roadmap): ${OsrsMath.formatGp(s.timeValueGpPerHour)}/hr",
            12f,
            palette.textPrimary,
            bold = true,
            tabular = true
        )
        setupCard.addView(tvLabel)
        setupCard.addView(UiTheme.label(context, "Higher value favors faster/costlier methods over slow/cheap ones.", 10.5f, palette.textMuted))
        val tvSteps = listOf(
            250_000L, 500_000L, 1_000_000L, 1_500_000L, 2_000_000L,
            2_500_000L, 3_500_000L, 5_000_000L, 7_500_000L, 10_000_000L, 15_000_000L
        )
        val curIdx = tvSteps.indexOfFirst { it >= s.timeValueGpPerHour }.let { if (it < 0) 5 else it }
        val tvSeek = SeekBar(context).apply {
            max = tvSteps.lastIndex
            progress = curIdx
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(sb: SeekBar?, p: Int, fromUser: Boolean) {
                    val v = tvSteps[p.coerceIn(0, tvSteps.lastIndex)]
                    tvLabel.text = "Time Value (Balanced Roadmap): ${OsrsMath.formatGp(v)}/hr"
                }
                override fun onStartTrackingTouch(sb: SeekBar?) {}
                override fun onStopTrackingTouch(sb: SeekBar?) {
                    val v = tvSteps[(sb?.progress ?: curIdx).coerceIn(0, tvSteps.lastIndex)]
                    controller.updateSettings { it.copy(timeValueGpPerHour = v) }
                }
            })
        }
        setupCard.addView(tvSeek)
        setupCard.addView(UiTheme.spacer(context, 10f))

        // Prayer Altar selector
        setupCard.addView(UiTheme.label(context, "Prayer Altar Mode", 12f, palette.textMuted, bold = true))
        setupCard.addView(UiTheme.spacer(context, 5f))
        val altarScroll = HorizontalScrollView(context).apply { isHorizontalScrollBarEnabled = false }
        val altarRow = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL }
        for (a in AltarType.entries) {
            altarRow.addView(UiTheme.chip(context, a.label, s.altarType == a, palette, 11f, 9f, 5f) {
                controller.updateSettings { it.copy(altarType = a) }
            })
            altarRow.addView(UiTheme.hSpacer(context, 5f))
        }
        altarRow.addView(UiTheme.chip(context, "Sunfire Wine (6 XP/shard)", s.sunfireWine, palette, 11f, 9f, 5f) {
            controller.updateSettings { it.copy(sunfireWine = !it.sunfireWine) }
        })
        altarScroll.addView(altarRow)
        setupCard.addView(altarScroll)
        setupCard.addView(UiTheme.spacer(context, 10f))

        // Owned Skilling Outfits
        setupCard.addView(UiTheme.label(context, "Owned Skilling Outfits", 12f, palette.textMuted, bold = true))
        setupCard.addView(UiTheme.spacer(context, 5f))
        val outfitEntries = OsrsMath.OUTFIT_LABELS.entries.toList()
        var oi = 0
        while (oi < outfitEntries.size) {
            val row = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL }
            for (c in 0 until 2) {
                val idx = oi + c
                val lp = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                    if (c == 0) marginEnd = UiTheme.dp(context, 5f)
                }
                if (idx < outfitEntries.size) {
                    val (key, label) = outfitEntries[idx]
                    val owned = s.ownedOutfits.contains(key)
                    row.addView(UiTheme.chip(context, label, owned, palette, 10.5f, 8f, 5.5f) {
                        controller.updateSettings { cur ->
                            val set = HashSet(cur.ownedOutfits)
                            if (owned) set.remove(key) else set.add(key)
                            cur.copy(ownedOutfits = set)
                        }
                    }, lp)
                } else {
                    row.addView(LinearLayout(context), lp)
                }
            }
            setupCard.addView(row)
            setupCard.addView(UiTheme.spacer(context, 5f))
            oi += 2
        }
        content.addView(setupCard)
        content.addView(UiTheme.spacer(context, 10f))

        // --- 3. Data & Pricing ---
        val dataCard = UiTheme.card(context, palette, padDp = 13f, radiusDp = 16f)
        dataCard.addView(UiTheme.label(context, "GE Pricing & Data", 15f, palette.textPrimary, bold = true))
        dataCard.addView(UiTheme.spacer(context, 7f))

        val pmRow = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL }
        PriceMode.entries.forEachIndexed { idx, pm ->
            pmRow.addView(
                UiTheme.chip(context, pm.shortLabel, s.priceMode == pm, palette, 11f, 6f, 5f) {
                    controller.updateSettings { it.copy(priceMode = pm) }
                },
                LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                    if (idx < 3) marginEnd = UiTheme.dp(context, 4f)
                }
            )
        }
        dataCard.addView(pmRow)
        dataCard.addView(UiTheme.spacer(context, 7f))

        dataCard.addView(UiTheme.chip(context, "Apply 2% GE Tax (cap 5M, Wiki exempt list)", s.applyGeTax, palette, 11.5f, 10f, 6f) {
            controller.updateSettings { it.copy(applyGeTax = !it.applyGeTax) }
        })
        dataCard.addView(UiTheme.spacer(context, 9f))

        val updatedText = if (controller.pricesUpdatedAtMs > 0L) {
            val mins = ((System.currentTimeMillis() - controller.pricesUpdatedAtMs) / 60_000L).coerceAtLeast(0L)
            "GE Prices: ${controller.latestPrices.size} items · updated ${if (mins < 1L) "just now" else "${mins}m ago"}"
        } else {
            "GE Prices: Using bundled baseline (${controller.dataset.generatedAt.take(10)})"
        }
        dataCard.addView(UiTheme.label(context, updatedText, 11f, palette.textMuted, tabular = true))
        dataCard.addView(UiTheme.label(context, "Dataset: ${controller.dataset.methods.size} methods · ${controller.dataset.goals.size} goals · ${controller.dataset.taxExemptIds.size} tax-exempt IDs", 10.5f, palette.textMuted, tabular = true))
        dataCard.addView(UiTheme.spacer(context, 9f))

        val btnRow = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL }
        btnRow.addView(
            UiTheme.pillButton(context, "Update GE Prices", palette, primary = true, sizeSp = 12f) {
                controller.refreshLivePrices()
            },
            LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = UiTheme.dp(context, 6f) }
        )
        btnRow.addView(
            UiTheme.pillButton(context, "Update Skill Data", palette, primary = false, sizeSp = 12f) {
                controller.refreshSkillDataFromGitHub()
            },
            LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        )
        dataCard.addView(btnRow)
        content.addView(dataCard)
        content.addView(UiTheme.spacer(context, 10f))

        // --- 4. Theme & Accent ---
        val themeCard = UiTheme.card(context, palette, padDp = 13f, radiusDp = 16f)
        themeCard.addView(UiTheme.label(context, "Theme & Accent", 15f, palette.textPrimary, bold = true))
        themeCard.addView(UiTheme.spacer(context, 8f))

        val tRow = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL }
        ThemeMode.entries.forEachIndexed { idx, tm ->
            tRow.addView(
                UiTheme.chip(context, tm.label, s.themeMode == tm, palette, 12f, 6f, 6f) {
                    controller.updateSettings { it.copy(themeMode = tm) }
                },
                LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                    if (idx < 3) marginEnd = UiTheme.dp(context, 5f)
                }
            )
        }
        themeCard.addView(tRow)
        themeCard.addView(UiTheme.spacer(context, 8f))

        val aRow = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL }
        AccentPalette.entries.forEachIndexed { idx, ac ->
            aRow.addView(
                UiTheme.chip(context, ac.label, s.accentPalette == ac, palette, 11f, 4f, 6f) {
                    controller.updateSettings { it.copy(accentPalette = ac) }
                },
                LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                    if (idx < AccentPalette.entries.lastIndex) marginEnd = UiTheme.dp(context, 4f)
                }
            )
        }
        themeCard.addView(aRow)
        content.addView(themeCard)
    }

    private fun showManualSkillEditor(palette: Palette) {
        val skills = OsrsMath.ALL_SKILLS.toTypedArray()
        AlertDialog.Builder(context)
            .setTitle("Override Skill Level")
            .setItems(skills) { _, which ->
                val sk = skills[which]
                val cur = controller.profile.levelOf(sk)
                val input = EditText(context).apply {
                    setText(cur.toString())
                    inputType = InputType.TYPE_CLASS_NUMBER
                    setTextColor(palette.textPrimary)
                }
                AlertDialog.Builder(context)
                    .setTitle("Set $sk Level")
                    .setView(input)
                    .setPositiveButton("Save") { _, _ ->
                        val lvl = input.text.toString().trim().toIntOrNull() ?: return@setPositiveButton
                        controller.setSkillLevel(sk, lvl)
                    }
                    .setNegativeButton("Cancel", null)
                    .show()
            }
            .setNegativeButton("Cancel", null)
            .show()
    }
}
