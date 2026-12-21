package com.smolkat.skilldex.core

object GoalAnalyzer {

    fun evaluate(goal: GoalDef, profile: PlayerProfile): GoalEvaluation {
        val gaps = mutableListOf<SkillGap>()
        var missingHard = 0
        var missingWithBoost = 0
        for ((skill, reqLvl) in goal.reqs.entries.sortedBy { it.key }) {
            val cur = profile.levelOf(skill)
            if (cur < reqLvl) {
                val diff = reqLvl - cur
                val sol = BoostSolver.solve(skill, reqLvl, goal.nonBoostSkills)
                val boostNow = sol.boostable && cur >= sol.minMaxBase
                val hint = when {
                    boostNow && sol.reliableBoost != null && cur >= sol.minReliableBase ->
                        "Boost now w/ ${sol.reliableBoost.name} (+${sol.reliableBoost.bonus})"
                    boostNow && sol.maxBoost != null ->
                        "Boost now w/ ${sol.maxBoost.name} (+${sol.maxBoost.bonus})"
                    sol.boostable && sol.reliableBoost != null ->
                        "Boostable from ${sol.minReliableBase} (${sol.reliableBoost.name})"
                    sol.boostable && sol.maxBoost != null ->
                        "Boostable from ${sol.minMaxBase} (${sol.maxBoost.name})"
                    else -> "Non-boostable"
                }
                gaps.add(
                    SkillGap(
                        skill = skill,
                        currentLevel = cur,
                        requiredLevel = reqLvl,
                        missingLevels = diff,
                        boostableNow = boostNow,
                        boostHint = hint
                    )
                )
                missingHard += diff
                if (!boostNow) {
                    val targetWithBoost = if (sol.boostable) sol.minMaxBase else reqLvl
                    missingWithBoost += (targetWithBoost - cur).coerceAtLeast(0)
                }
            }
        }
        return GoalEvaluation(
            goal = goal,
            gaps = gaps,
            unlockedHard = gaps.isEmpty(),
            unlockedWithBoost = gaps.all { it.boostableNow },
            totalMissingLevels = missingHard,
            totalMissingLevelsWithBoost = missingWithBoost
        )
    }

    /**
     * Returns goals that are 0–3 skill levels away (including goals boostable RIGHT NOW!).
     */
    fun closestUnlocks(
        goals: List<GoalDef>,
        profile: PlayerProfile,
        maxMissingLevels: Int = 3
    ): List<GoalEvaluation> {
        return goals
            .map { evaluate(it, profile) }
            .filter { !it.unlockedHard && (it.unlockedWithBoost || it.totalMissingLevels <= maxMissingLevels) }
            .sortedWith(
                compareByDescending<GoalEvaluation> { it.unlockedWithBoost }
                    .thenBy { it.totalMissingLevelsWithBoost }
                    .thenBy { it.totalMissingLevels }
                    .thenBy { it.goal.name }
            )
    }

    /**
     * Generates a multi-skill action plan summing hours, net GP, and combined shopping list
     * for all missing skill requirements of a locked Quest or Achievement Diary.
     */
    fun buildActionPlan(
        goal: GoalDef,
        profile: PlayerProfile,
        strategy: PathStrategy,
        dataset: SkillDataset,
        latestPrices: Map<Int, PriceQuote>,
        avg1hPrices: Map<Int, PriceQuote>,
        settings: UserSettings,
        useReliableBoost: Boolean = false
    ): GoalActionPlan {
        val eval = evaluate(goal, profile)
        val roadmaps = mutableListOf<OptimalRoadmap>()
        val allComputed = mutableListOf<ComputedMethod>()

        for (gap in eval.gaps) {
            val sol = BoostSolver.solve(gap.skill, gap.requiredLevel, goal.nonBoostSkills)
            val target = if (useReliableBoost && sol.boostable) sol.minReliableBase else gap.requiredLevel
            if (gap.currentLevel >= target) continue
            val rm = PathOptimizer.buildRoadmap(
                skill = gap.skill,
                startXp = profile.xpOf(gap.skill),
                targetLevel = target,
                strategy = strategy,
                dataset = dataset,
                latestPrices = latestPrices,
                avg1hPrices = avg1hPrices,
                settings = settings
            )
            roadmaps.add(rm)
            allComputed.addAll(rm.steps.map { it.computed })
        }

        val combinedShopping = PathOptimizer.buildShoppingList(allComputed, settings.shoppingBuffer5Pct)
        return GoalActionPlan(
            goal = goal,
            skillRoadmaps = roadmaps,
            totalHours = roadmaps.sumOf { it.totalHours },
            totalNetGp = roadmaps.sumOf { it.totalNetGp },
            combinedShopping = combinedShopping
        )
    }
}
