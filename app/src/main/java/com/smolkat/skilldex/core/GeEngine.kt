package com.smolkat.skilldex.core

import kotlin.math.ceil
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.roundToLong

object GeEngine {

    const val COINS_ITEM_ID = 995
    const val NATURE_RUNE_ID = 561
    const val GE_TAX_RATE = 0.02
    const val GE_TAX_THRESHOLD = 50L
    const val GE_TAX_CAP = 5_000_000L
    const val ALCHS_PER_HOUR = 1200

    /**
     * Exact Old School RuneScape Grand Exchange tax:
     * 2% rounded down, capped at 5,000,000 gp per item, on items sold for >= 50 gp.
     * Coins and wiki tax-exempt items incur 0 gp tax.
     */
    fun geTaxPerItem(unitSellPrice: Long, itemId: Int, taxExempt: Boolean): Long {
        if (taxExempt || itemId == COINS_ITEM_ID || unitSellPrice < GE_TAX_THRESHOLD) return 0L
        val raw = (unitSellPrice * GE_TAX_RATE).toLong()
        return min(raw, GE_TAX_CAP)
    }

    fun resolveUnitPrice(
        itemId: Int,
        isOutput: Boolean,
        dataset: SkillDataset,
        latestPrices: Map<Int, PriceQuote>,
        avg1hPrices: Map<Int, PriceQuote>,
        mode: PriceMode
    ): Pair<Long, Boolean> {
        if (itemId == COINS_ITEM_ID) return 1L to true
        val quote = when (mode) {
            PriceMode.AVG_1H -> avg1hPrices[itemId] ?: latestPrices[itemId]
            else -> latestPrices[itemId]
        }
        if (quote != null && (quote.high > 0L || quote.low > 0L)) {
            val high = if (quote.high > 0L) quote.high else quote.low
            val low = if (quote.low > 0L) quote.low else quote.high
            val picked = when (mode) {
                PriceMode.INSTANT -> if (isOutput) low else high
                PriceMode.OPTIMISTIC -> if (isOutput) high else low
                PriceMode.MID, PriceMode.AVG_1H -> (high + low) / 2L
            }
            if (picked > 0L) return picked to true
        }
        val fallback = dataset.items[itemId]?.fallbackPrice ?: 0L
        return fallback.coerceAtLeast(0L) to false
    }

    /**
     * Linearly interpolates a method's level-scaled XP/hr curve at the given skill level.
     */
    fun xpPerHourAtLevel(method: TrainingMethod, level: Int): Double {
        if (method.curve.isEmpty()) return method.baseXpPerHour.toDouble().coerceAtLeast(1.0)
        val sorted = method.curve.sortedBy { it.first }
        if (level <= sorted.first().first) return sorted.first().second.toDouble().coerceAtLeast(1.0)
        if (level >= sorted.last().first) return sorted.last().second.toDouble().coerceAtLeast(1.0)
        for (i in 0 until sorted.size - 1) {
            val (l0, r0) = sorted[i]
            val (l1, r1) = sorted[i + 1]
            if (level in l0..l1) {
                val frac = if (l1 == l0) 0.0 else (level - l0).toDouble() / (l1 - l0).toDouble()
                return (r0 + (r1 - r0) * frac).coerceAtLeast(1.0)
            }
        }
        return method.baseXpPerHour.toDouble().coerceAtLeast(1.0)
    }

    fun computeMethod(
        method: TrainingMethod,
        currentLevel: Int,
        xpNeeded: Long,
        dataset: SkillDataset,
        latestPrices: Map<Int, PriceQuote>,
        avg1hPrices: Map<Int, PriceQuote>,
        settings: UserSettings
    ): ComputedMethod {
        val safeXpNeeded = xpNeeded.coerceAtLeast(0L)
        val effectiveLvl = currentLevel.coerceIn(1, 99)
        val unlocked = effectiveLvl >= method.minLevel
        val boostSol = BoostSolver.solve(method.skill, method.minLevel, emptySet())
        val boostableUnlock = !unlocked && method.boostable && effectiveLvl >= boostSol.minMaxBase

        // Outfit multiplier
        val hasOutfit = method.outfitKey.isNotEmpty() && settings.ownedOutfits.contains(method.outfitKey)
        val outfitXpMult = when {
            !hasOutfit -> 1.0
            method.outfitKey in setOf("mining", "woodcutting", "fishing", "firemaking", "construction", "farming") -> 1.025
            else -> 1.0
        }
        val runecraftBonusOutput = if (hasOutfit && method.outfitKey == "runecraft") 1.6 else 1.0
        val prayerZealotSave = if (hasOutfit && method.outfitKey == "prayer") 0.05 else 0.0

        // Altar multiplier (Prayer)
        var altarXpMult = 1.0
        var boneSaveRate = 0.0
        var altarLabel = ""
        if (method.altarKey == "bone") {
            val effectiveAltar = if (settings.f2pOnly && method.f2p) AltarType.BURY else settings.altarType
            altarXpMult = effectiveAltar.xpMult
            boneSaveRate = effectiveAltar.saveRate
            altarLabel = effectiveAltar.label
        } else if (method.altarKey == "shards") {
            altarXpMult = if (settings.sunfireWine) 1.2 else 1.0
            altarLabel = if (settings.sunfireWine) "Sunfire wine (6 XP/shard)" else "Standard wine (5 XP/shard)"
        }

        // Combine bone save (Chaos Altar 50%) and Zealot's outfit (5%) multiplicatively
        val combinedConsumeFactor = (1.0 - boneSaveRate) * (1.0 - prayerZealotSave)

        // Base XP/action & actions/hour scaled by level curve & user overrides
        val baseXphAtLevel = xpPerHourAtLevel(method, effectiveLvl)
        val curveRatio = if (method.baseXpPerHour > 0) baseXphAtLevel / method.baseXpPerHour.toDouble() else 1.0
        val exactAph = settings.methodExactAph[method.id]
        val rateMult = (settings.methodRateMults[method.id] ?: 1.0).coerceIn(0.75, 1.25)

        val baseAph = if (exactAph != null && exactAph > 0.0) {
            exactAph
        } else {
            (method.actionsPerHour * curveRatio * rateMult).coerceAtLeast(1.0)
        }

        val xpPerAction = if (method.curve.isNotEmpty() && method.actionsPerHour <= 1.01) {
            // Hourly curve-based method (e.g., Agility, Mining, Wintertodt)
            baseXphAtLevel * outfitXpMult * altarXpMult
        } else {
            method.xpPerAction * outfitXpMult * altarXpMult
        }

        val effXpPerAction = xpPerAction.coerceAtLeast(0.01)
        val effXpPerHour = if (method.curve.isNotEmpty() && method.actionsPerHour <= 1.01 && exactAph == null) {
            baseXphAtLevel * rateMult * outfitXpMult * altarXpMult
        } else {
            effXpPerAction * baseAph
        }

        // Actions needed accounts for Chaos Altar / Zealot save rate (you still offer bones until XP goal is hit,
        // so XP-actions = ceil(xpNeeded / effXpPerAction), while consumed inputs scale by combinedConsumeFactor)
        val actionsNeeded = if (safeXpNeeded <= 0L) 0L else ceil(safeXpNeeded.toDouble() / effXpPerAction).toLong()
        val hoursToGoal = if (effXpPerHour <= 0.0 || safeXpNeeded <= 0L) 0.0 else safeXpNeeded.toDouble() / effXpPerHour

        var totalItems = 0
        var liveItems = 0
        val lines = mutableListOf<ComputedItemLine>()
        var inputCostPerAction = 0.0
        var outputNetPerAction = 0.0
        var maxBatches = if (actionsNeeded > 0L) 1 else 0
        var limitingName = ""

        for (flow in method.inputs) {
            val info = dataset.items[flow.itemId]
            val name = info?.name ?: "Item #${flow.itemId}"
            val (unitPrice, isLive) = resolveUnitPrice(flow.itemId, false, dataset, latestPrices, avg1hPrices, settings.priceMode)
            if (flow.itemId != COINS_ITEM_ID) {
                totalItems++
                if (isLive) liveItems++
            }
            val qtyScaled = if (method.altarKey == "bone") flow.qty * combinedConsumeFactor else flow.qty
            val totalQty = qtyScaled * actionsNeeded
            val limit = info?.buyLimit ?: 0
            if (limit > 0 && totalQty > 0.0 && !settings.ironmanMode) {
                val batches = ceil(totalQty / limit.toDouble()).toInt()
                if (batches > maxBatches) {
                    maxBatches = batches
                    limitingName = name
                }
            }
            inputCostPerAction += qtyScaled * unitPrice
            lines.add(
                ComputedItemLine(
                    itemId = flow.itemId,
                    name = name,
                    qtyPerAction = qtyScaled,
                    totalQty = totalQty,
                    unitPrice = unitPrice,
                    unitTax = 0L,
                    isOutput = false,
                    taxExempt = dataset.taxExemptIds.contains(flow.itemId),
                    isLive = isLive,
                    buyLimit = limit
                )
            )
        }

        for (flow in method.outputs) {
            val info = dataset.items[flow.itemId]
            val name = info?.name ?: "Item #${flow.itemId}"
            val (unitPrice, isLive) = resolveUnitPrice(flow.itemId, true, dataset, latestPrices, avg1hPrices, settings.priceMode)
            if (flow.itemId != COINS_ITEM_ID) {
                totalItems++
                if (isLive) liveItems++
            }
            val taxExempt = dataset.taxExemptIds.contains(flow.itemId)
            val unitTax = if (settings.applyGeTax && !settings.ironmanMode) {
                geTaxPerItem(unitPrice, flow.itemId, taxExempt)
            } else {
                0L
            }
            val qtyScaled = flow.qty * (if (method.outfitKey == "runecraft") runecraftBonusOutput else 1.0)
            val totalQty = qtyScaled * actionsNeeded
            outputNetPerAction += qtyScaled * (unitPrice - unitTax)
            lines.add(
                ComputedItemLine(
                    itemId = flow.itemId,
                    name = name,
                    qtyPerAction = qtyScaled,
                    totalQty = totalQty,
                    unitPrice = unitPrice,
                    unitTax = unitTax,
                    isOutput = true,
                    taxExempt = taxExempt,
                    isLive = isLive,
                    buyLimit = info?.buyLimit ?: 0
                )
            )
        }

        val netGpPerAction = if (settings.ironmanMode) 0.0 else (outputNetPerAction - inputCostPerAction)
        val gpPerXp = if (settings.ironmanMode || effXpPerAction <= 0.0) 0.0 else (netGpPerAction / effXpPerAction)
        val gpPerHour = if (settings.ironmanMode) 0.0 else (netGpPerAction * baseAph)
        val totalCostOrProfit = if (settings.ironmanMode) 0L else (netGpPerAction * actionsNeeded).roundToLong()

        // Startup capital: cost to buy up to 1 full batch (or 1 hour worth, whichever is smaller for bulk processing)
        val startupUnits = if (actionsNeeded > 0L) min(actionsNeeded.toDouble(), baseAph * 0.5) else 0.0
        val startupCapital = if (settings.ironmanMode || inputCostPerAction <= 0.0) {
            0L
        } else {
            val fullInput = (inputCostPerAction * actionsNeeded).roundToLong()
            val halfHrInput = (inputCostPerAction * startupUnits).roundToLong()
            if (method.outputs.isEmpty()) fullInput else min(fullInput, halfHrInput.coerceAtLeast(inputCostPerAction.roundToLong()))
        }

        val liveCoverage = if (totalItems == 0) 100 else ((liveItems * 100.0) / totalItems).roundToInt()

        return ComputedMethod(
            method = method,
            unlocked = unlocked,
            boostableUnlock = boostableUnlock,
            effectiveLevel = effectiveLvl,
            effectiveXpPerAction = effXpPerAction,
            effectiveActionsPerHour = baseAph,
            effectiveXpPerHour = effXpPerHour,
            inputCostPerAction = inputCostPerAction,
            outputNetPerAction = outputNetPerAction,
            netGpPerAction = netGpPerAction,
            gpPerXp = gpPerXp,
            gpPerHour = gpPerHour,
            actionsNeeded = actionsNeeded,
            hoursToGoal = hoursToGoal,
            totalCostOrProfit = totalCostOrProfit,
            startupCapital = startupCapital,
            buyLimitBatches = if (method.inputs.isEmpty()) 0 else maxBatches,
            limitingItemName = limitingName,
            lines = lines,
            outfitApplied = hasOutfit,
            altarAppliedLabel = altarLabel,
            liveCoveragePct = liveCoverage
        )
    }

    /**
     * Live High Alch Finder: High Alchemy outputs raw coins (zero GE tax).
     * Profit = highAlch - buyPrice - natureRunePrice.
     */
    fun findHighAlchOpportunities(
        dataset: SkillDataset,
        latestPrices: Map<Int, PriceQuote>,
        avg1hPrices: Map<Int, PriceQuote>,
        mode: PriceMode,
        minBuyLimit: Int = 70,
        maxItemPrice: Long = 100_000L,
        minProfitPerAlch: Long = 0L,
        f2pOnly: Boolean = false
    ): List<AlchOpportunity> {
        val (natPrice, _) = resolveUnitPrice(NATURE_RUNE_ID, false, dataset, latestPrices, avg1hPrices, mode)
        val out = mutableListOf<AlchOpportunity>()
        for (itemId in dataset.alchIds) {
            val info = dataset.items[itemId] ?: continue
            if (f2pOnly && info.members) continue
            if (info.highAlch <= 0L || info.buyLimit < minBuyLimit) continue
            val (buyPrice, isLive) = resolveUnitPrice(itemId, false, dataset, latestPrices, avg1hPrices, mode)
            if (buyPrice <= 0L || (!isLive && info.fallbackPrice <= 0L)) continue
            if (maxItemPrice > 0L && buyPrice > maxItemPrice) continue
            val profit = info.highAlch - buyPrice - natPrice
            if (profit < minProfitPerAlch) continue
            val roi = if (buyPrice + natPrice > 0L) (profit * 100.0) / (buyPrice + natPrice) else 0.0
            out.add(
                AlchOpportunity(
                    itemId = itemId,
                    name = info.name,
                    buyPrice = buyPrice,
                    highAlchValue = info.highAlch,
                    natureRunePrice = natPrice,
                    profitPerAlch = profit,
                    profitPerHour = profit * ALCHS_PER_HOUR,
                    buyLimit = info.buyLimit,
                    maxProfitPerLimit = profit * info.buyLimit,
                    roiPct = roi,
                    members = info.members
                )
            )
        }
        return out.sortedByDescending { it.profitPerAlch }
    }
}
