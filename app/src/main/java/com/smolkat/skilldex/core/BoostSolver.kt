package com.smolkat.skilldex.core

object BoostSolver {

    private val RELIABLE_BOOSTS: Map<String, BoostOption> = mapOf(
        "Construction" to BoostOption("Crystal saw + Tea", 6, true, "+3 invisible saw + +3 POH tea"),
        "Herblore" to BoostOption("Botanical pie", 4, true, "Guaranteed +4"),
        "Farming" to BoostOption("Garden pie", 3, true, "Guaranteed +3"),
        "Agility" to BoostOption("Summer pie", 5, true, "Guaranteed +5"),
        "Fishing" to BoostOption("Admiral pie", 5, true, "Guaranteed +5"),
        "Cooking" to BoostOption("Chef's delight(m)", 5, true, "Up to +5 (scales with level)"),
        "Mining" to BoostOption("Dragon/Crystal pickaxe", 3, true, "Guaranteed +3 spec"),
        "Woodcutting" to BoostOption("Dragon/Crystal axe", 3, true, "Guaranteed +3 spec"),
        "Crafting" to BoostOption("Mushroom pie", 4, true, "Guaranteed +4"),
        "Smithing" to BoostOption("Kovac's grog", 4, true, "Guaranteed +4"),
        "Slayer" to BoostOption("Wild pie", 5, true, "Guaranteed +5"),
        "Hunter" to BoostOption("Hunter potion", 3, true, "Guaranteed +3"),
        "Thieving" to BoostOption("Autumn sq'irkjuice", 3, true, "Guaranteed +3 (or +2)") ,
        "Magic" to BoostOption("Wizard's mind bomb", 3, true, "+2 to +3 (+6+ w/ Forgotten brew)"),
        "Ranged" to BoostOption("Ranging potion", 5, true, "Guaranteed +5+"),
        "Attack" to BoostOption("Super attack", 5, true, "Guaranteed +5+"),
        "Strength" to BoostOption("Super strength", 5, true, "Guaranteed +5+"),
        "Defence" to BoostOption("Super defence", 5, true, "Guaranteed +5+"),
        "Runecraft" to BoostOption("Spicy stew (orange)", 5, false, "No guaranteed +3; stew up to +5"),
        "Fletching" to BoostOption("Dragonfruit pie", 4, true, "Guaranteed +4"),
        "Firemaking" to BoostOption("Spicy stew (orange)", 5, false, "Orange stew up to +5")
    )

    private val MAX_BOOSTS: Map<String, BoostOption> = mapOf(
        "Construction" to BoostOption("Crystal saw + Orange stew", 8, false, "+3 saw + +5 lucky stew"),
        "Magic" to BoostOption("Forgotten brew", 8, true, "Scales +6 to +10 with Magic level"),
        "Ranged" to BoostOption("Bastion / Ranging potion", 8, true, "Scales with level"),
        "Attack" to BoostOption("Super combat potion", 8, true, "Scales with level"),
        "Strength" to BoostOption("Super combat potion", 8, true, "Scales with level"),
        "Defence" to BoostOption("Super combat potion", 8, true, "Scales with level"),
        "Hitpoints" to BoostOption("Anglerfish", 0, true, "Cannot boost base requirement"),
        "Prayer" to BoostOption("None", 0, true, "Prayer reqs are not boostable"),
        "Sailing" to BoostOption("None", 0, true, "No standard boost")
    )

    fun solve(skill: String, targetLevel: Int, nonBoostableSkills: Set<String>): BoostSolution {
        val safeTarget = targetLevel.coerceIn(1, 99)
        if (nonBoostableSkills.contains(skill) || skill == "Prayer" || skill == "Hitpoints" || skill == "Sailing") {
            return BoostSolution(
                skill = skill,
                targetLevel = safeTarget,
                boostable = false,
                minReliableBase = safeTarget,
                minMaxBase = safeTarget,
                reliableBoost = null,
                maxBoost = null
            )
        }
        val reliable = RELIABLE_BOOSTS[skill]
        val maxOpt = MAX_BOOSTS[skill] ?: BoostOption("Spicy stew", 5, false, "Up to +5 boost (random)")
        val reliableBonus = if (reliable?.reliable == true) reliable.bonus else 0
        val maxBonus = maxOf(reliableBonus, maxOpt.bonus)
        return BoostSolution(
            skill = skill,
            targetLevel = safeTarget,
            boostable = maxBonus > 0,
            minReliableBase = (safeTarget - reliableBonus).coerceAtLeast(1),
            minMaxBase = (safeTarget - maxBonus).coerceAtLeast(1),
            reliableBoost = reliable,
            maxBoost = maxOpt
        )
    }

    fun isBoostableNow(skill: String, currentLevel: Int, targetLevel: Int, nonBoostableSkills: Set<String>): Boolean {
        if (currentLevel >= targetLevel) return false
        val sol = solve(skill, targetLevel, nonBoostableSkills)
        return sol.boostable && currentLevel >= sol.minMaxBase
    }
}
