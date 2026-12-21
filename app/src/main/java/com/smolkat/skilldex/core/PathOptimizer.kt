package com.smolkat.skilldex.core

import kotlin.math.ceil

object PathOptimizer {

    /**
     * Automatically splits [startLevel .. targetLevel] into optimal level brackets and returns
     * a merged step-by-step roadmap plus combined shopping list.
     */
    fun buildRoadmap(
        skill: String,
        startXp: Long,
        targetLevel: Int,
        strategy: PathStrategy,
        dataset: SkillDataset,
        latestPrices: Map<Int, PriceQuote>,
        avg1hPrices: Map<Int, PriceQuote>,
        settings: UserSettings
    ): OptimalRoadmap {
        val safeStartXp = startXp.coerceIn(0L, OsrsMath.MAX_XP)
        val startLvl = OsrsMath.levelForXp(safeStartXp, virtual = false)
        val safeTargetLvl = targetLevel.coerceIn(startLvl, OsrsMath.MAX_REAL_LEVEL)
        val targetXp = OsrsMath.xpForLevel(safeTargetLvl)

        if (targetXp <= safeStartXp) {
            return OptimalRoadmap(
                skill = skill,
                strategy = strategy,
                startXp = safeStartXp,
                startLevel = startLvl,
                targetLevel = safeTargetLvl,
                targetXp = targetXp,
                steps = emptyList(),
                totalHours = 0.0,
                totalNetGp = 0L,
                totalActions = 0L,
                shoppingList = emptyList(),
                usedBuffer = settings.shoppingBuffer5Pct
            )
        }

        val candidates = dataset.methods.filter { meth ->
            meth.skill.equals(skill, ignoreCase = true) &&
                (!settings.f2pOnly || meth.f2p) &&
                (!settings.ironmanMode || meth.ironmanViable) &&
                meth.minLevel <= safeTargetLvl
        }

        if (candidates.isEmpty()) {
            return OptimalRoadmap(
                skill = skill,
                strategy = strategy,
                startXp = safeStartXp,
                startLevel = startLvl,
                targetLevel = safeTargetLvl,
                targetXp = targetXp,
                steps = emptyList(),
                totalHours = 0.0,
                totalNetGp = 0L,
                totalActions = 0L,
                shoppingList = emptyList(),
                usedBuffer = settings.shoppingBuffer5Pct
            )
        }

        // Split points at start level, target level, and every candidate method minLevel inside range
        val boundaries = sortedSetOf<Int>()
        boundaries.add(startLvl)
        boundaries.add(safeTargetLvl)
        for (c in candidates) {
            if (c.minLevel in (startLvl + 1) until safeTargetLvl) {
                boundaries.add(c.minLevel)
            }
        }
        val pts = boundaries.toList()
        val rawSteps = mutableListOf<RoadmapStep>()

        for (i in 0 until pts.size - 1) {
            val segStartLvl = pts[i]
            val segEndLvl = pts[i + 1]
            val segStartXp = if (i == 0) safeStartXp else OsrsMath.xpForLevel(segStartLvl)
            val segEndXp = OsrsMath.xpForLevel(segEndLvl)
            val segXp = (segEndXp - segStartXp).coerceAtLeast(0L)
            if (segXp <= 0L) continue

            val available = candidates.filter { it.minLevel <= segStartLvl && it.maxLevel >= segStartLvl }
                .ifEmpty { candidates.filter { it.minLevel <= segStartLvl } }
                .ifEmpty { listOf(candidates.minBy { it.minLevel }) }

            val evaluated = available.map { meth ->
                GeEngine.computeMethod(
                    method = meth,
                    currentLevel = segStartLvl,
                    xpNeeded = segXp,
                    dataset = dataset,
                    latestPrices = latestPrices,
                    avg1hPrices = avg1hPrices,
                    settings = settings
                )
            }

            val winner = pickWinner(evaluated, strategy, settings)
            // Merge consecutive steps that use the exact same training method
            val prev = rawSteps.lastOrNull()
            if (prev != null && prev.method.id == winner.method.id) {
                val mergedXp = prev.endXp.coerceAtLeast(segEndXp) - prev.startXp
                val mergedComputed = GeEngine.computeMethod(
                    method = winner.method,
                    currentLevel = prev.fromLevel,
                    xpNeeded = mergedXp,
                    dataset = dataset,
                    latestPrices = latestPrices,
                    avg1hPrices = avg1hPrices,
                    settings = settings
                )
                rawSteps[rawSteps.lastIndex] = prev.copy(
                    toLevel = segEndLvl,
                    endXp = segEndXp,
                    computed = mergedComputed
                )
            } else {
                rawSteps.add(
                    RoadmapStep(
                        method = winner.method,
                        fromLevel = segStartLvl,
                        toLevel = segEndLvl,
                        startXp = segStartXp,
                        endXp = segEndXp,
                        computed = winner
                    )
                )
            }
        }

        val totalHours = rawSteps.sumOf { it.computed.hoursToGoal }
        val totalNetGp = rawSteps.sumOf { it.computed.totalCostOrProfit }
        val totalActions = rawSteps.sumOf { it.computed.actionsNeeded }
        val shopping = buildShoppingList(rawSteps.map { it.computed }, settings.shoppingBuffer5Pct)

        return OptimalRoadmap(
            skill = skill,
            strategy = strategy,
            startXp = safeStartXp,
            startLevel = startLvl,
            targetLevel = safeTargetLvl,
            targetXp = targetXp,
            steps = rawSteps,
            totalHours = totalHours,
            totalNetGp = totalNetGp,
            totalActions = totalActions,
            shoppingList = shopping,
            usedBuffer = settings.shoppingBuffer5Pct
        )
    }

    private fun pickWinner(
        options: List<ComputedMethod>,
        strategy: PathStrategy,
        settings: UserSettings
    ): ComputedMethod {
        if (options.size == 1) return options.first()
        // Exclude 0.1 XP/action pure-profit processing from XP roadmaps unless it's the only choice
        val realXpOptions = options.filter { it.effectiveXpPerAction >= 1.0 && it.effectiveXpPerHour >= 100.0 }
            .ifEmpty { options }

        return when (strategy) {
            PathStrategy.FASTEST -> realXpOptions.maxBy { it.effectiveXpPerHour }

            PathStrategy.CHEAPEST -> {
                if (settings.ironmanMode) {
                    realXpOptions.maxBy { it.effectiveXpPerHour }
                } else {
                    realXpOptions.maxWith(
                        compareBy<ComputedMethod> { it.gpPerXp }.thenBy { it.effectiveXpPerHour }
                    )
                }
            }

            PathStrategy.BEST_AFK -> {
                val afkPool = realXpOptions.filter { it.method.effort == Effort.AFK }
                    .ifEmpty { realXpOptions.filter { it.method.effort == Effort.LOW } }
                    .ifEmpty { realXpOptions }
                if (settings.ironmanMode) {
                    afkPool.maxBy { it.effectiveXpPerHour }
                } else {
                    val tv = settings.timeValueGpPerHour.coerceAtLeast(100_000L).toDouble()
                    afkPool.minBy { it.hoursToGoal + (-it.totalCostOrProfit.toDouble() / tv) }
                }
            }

            PathStrategy.BALANCED -> {
                val tv = settings.timeValueGpPerHour.coerceAtLeast(100_000L).toDouble()
                realXpOptions.minBy { cm ->
                    val gpPenalty = if (settings.ironmanMode) 0.0 else (-cm.totalCostOrProfit.toDouble() / tv)
                    cm.hoursToGoal + gpPenalty
                }
            }
        }
    }

    fun buildShoppingList(
        computedMethods: List<ComputedMethod>,
        add5PctBuffer: Boolean
    ): List<ShoppingLine> {
        val qtyById = linkedMapOf<Int, Double>()
        val metaById = hashMapOf<Int, ComputedItemLine>()
        for (cm in computedMethods) {
            for (line in cm.lines) {
                if (line.isOutput) continue
                qtyById[line.itemId] = (qtyById[line.itemId] ?: 0.0) + line.totalQty
                metaById[line.itemId] = line
            }
        }
        return qtyById.entries.mapNotNull { (itemId, rawD) ->
            val meta = metaById[itemId] ?: return@mapNotNull null
            val rawQty = ceil(rawD).toLong().coerceAtLeast(0L)
            if (rawQty <= 0L) return@mapNotNull null
            val buffered = if (add5PctBuffer && itemId != GeEngine.COINS_ITEM_ID) {
                ceil(rawQty * 1.05).toLong()
            } else {
                rawQty
            }
            val cycles = if (meta.buyLimit > 0 && itemId != GeEngine.COINS_ITEM_ID) {
                ceil(buffered.toDouble() / meta.buyLimit.toDouble()).toInt()
            } else {
                0
            }
            ShoppingLine(
                itemId = itemId,
                name = meta.name,
                rawQty = rawQty,
                bufferedQty = buffered,
                unitPrice = meta.unitPrice,
                totalCost = buffered * meta.unitPrice,
                buyLimit = meta.buyLimit,
                limitCycles = cycles
            )
        }.sortedByDescending { it.totalCost }
    }
}
