package com.smolkat.skilldex.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SkillDexCoreTest {

    private fun sampleDataset(): SkillDataset {
        val items = mapOf(
            995 to ItemInfo(995, "Coins", 0, 0, 1, false),
            561 to ItemInfo(561, "Nature rune", 18000, 108, 120, false),
            536 to ItemInfo(536, "Dragon bones", 7500, 96, 3000, true),
            859 to ItemInfo(859, "Magic longbow", 18000, 1536, 1200, true),
            1001 to ItemInfo(1001, "Raw test", 10000, 10, 100, true),
            1002 to ItemInfo(1002, "Cooked test", 10000, 10, 150, true),
            1003 to ItemInfo(1003, "Exempt gem", 10000, 100, 1000, false),
            1004 to ItemInfo(1004, "Oak plank", 13000, 150, 500, true),
            1005 to ItemInfo(1005, "Mahogany plank", 13000, 900, 2200, true),
            1006 to ItemInfo(1006, "Pure essence", 30000, 2, 2, false),
            1007 to ItemInfo(1007, "Blood rune", 25000, 240, 220, true)
        )
        val methods = listOf(
            TrainingMethod(
                id = "pray_dbone",
                skill = "Prayer",
                name = "Dragon bones",
                minLevel = 1, maxLevel = 99,
                xpPerAction = 72.0, actionsPerHour = 1800.0, baseXpPerHour = 129600,
                curve = emptyList(),
                inputs = listOf(ItemFlow(536, 1.0)), outputs = emptyList(),
                effort = Effort.LOW, f2p = false, ironmanViable = true, boostable = false,
                questReqs = emptyList(), diaryReqs = emptyList(), itemReqs = emptyList(),
                outfitKey = "prayer", altarKey = "bone", category = "altar",
                notes = "", wikiUrl = ""
            ),
            TrainingMethod(
                id = "con_oak_early",
                skill = "Construction",
                name = "Oak chair",
                minLevel = 1, maxLevel = 51,
                xpPerAction = 120.0, actionsPerHour = 1000.0, baseXpPerHour = 120000,
                curve = emptyList(),
                inputs = listOf(ItemFlow(1004, 2.0)), outputs = emptyList(),
                effort = Effort.AFK, f2p = false, ironmanViable = true, boostable = true,
                questReqs = emptyList(), diaryReqs = emptyList(), itemReqs = emptyList(),
                outfitKey = "construction", altarKey = "", category = "construction",
                notes = "", wikiUrl = ""
            ),
            TrainingMethod(
                id = "con_oak_larder",
                skill = "Construction",
                name = "Oak larder",
                minLevel = 33, maxLevel = 99,
                xpPerAction = 480.0, actionsPerHour = 900.0, baseXpPerHour = 432000,
                curve = emptyList(),
                inputs = listOf(ItemFlow(1004, 8.0)), outputs = emptyList(),
                effort = Effort.MODERATE, f2p = false, ironmanViable = true, boostable = true,
                questReqs = emptyList(), diaryReqs = emptyList(), itemReqs = emptyList(),
                outfitKey = "construction", altarKey = "", category = "construction",
                notes = "", wikiUrl = ""
            ),
            TrainingMethod(
                id = "con_mahog_table",
                skill = "Construction",
                name = "Mahogany table",
                minLevel = 52, maxLevel = 99,
                xpPerAction = 840.0, actionsPerHour = 1000.0, baseXpPerHour = 840000,
                curve = emptyList(),
                inputs = listOf(ItemFlow(1005, 6.0)), outputs = emptyList(),
                effort = Effort.HIGH, f2p = false, ironmanViable = true, boostable = true,
                questReqs = emptyList(), diaryReqs = emptyList(), itemReqs = emptyList(),
                outfitKey = "construction", altarKey = "", category = "construction",
                notes = "", wikiUrl = ""
            ),
            TrainingMethod(
                id = "cook_test",
                skill = "Cooking",
                name = "Cook test",
                minLevel = 1, maxLevel = 99,
                xpPerAction = 100.0, actionsPerHour = 1000.0, baseXpPerHour = 100000,
                curve = emptyList(),
                inputs = listOf(ItemFlow(1001, 1.0)), outputs = listOf(ItemFlow(1002, 1.0)),
                effort = Effort.AFK, f2p = true, ironmanViable = true, boostable = false,
                questReqs = emptyList(), diaryReqs = emptyList(), itemReqs = emptyList(),
                outfitKey = "", altarKey = "", category = "processing",
                notes = "", wikiUrl = ""
            ),
            TrainingMethod(
                id = "rc_blood",
                skill = "Runecraft",
                name = "Blood runes",
                minLevel = 1, maxLevel = 99,
                xpPerAction = 10.0, actionsPerHour = 1000.0, baseXpPerHour = 10000,
                curve = emptyList(),
                inputs = listOf(ItemFlow(1006, 1.0)), outputs = listOf(ItemFlow(1007, 1.0)),
                effort = Effort.LOW, f2p = false, ironmanViable = true, boostable = false,
                questReqs = emptyList(), diaryReqs = emptyList(), itemReqs = emptyList(),
                outfitKey = "runecraft", altarKey = "", category = "profit",
                notes = "", wikiUrl = ""
            )
        )
        val goals = listOf(
            GoalDef(
                id = "q_boostable",
                name = "Boostable Quest",
                type = "quest",
                tier = "Experienced",
                qp = 2,
                reqs = mapOf("Herblore" to 57, "Construction" to 50),
                nonBoostSkills = emptySet(),
                rewards = listOf("Unlock"),
                milestone = "Test",
                wikiUrl = ""
            ),
            GoalDef(
                id = "q_locked",
                name = "Hard Locked Quest",
                type = "quest",
                tier = "Grandmaster",
                qp = 4,
                reqs = mapOf("Prayer" to 70, "Construction" to 70),
                nonBoostSkills = setOf("Prayer", "Construction"),
                rewards = listOf("Endgame"),
                milestone = "GM",
                wikiUrl = ""
            )
        )
        return SkillDataset(
            version = 1,
            generatedAt = "2026-01-01T00:00:00Z",
            taxExemptIds = setOf(995, 1003),
            items = items,
            alchIds = listOf(859, 536),
            methods = methods,
            goals = goals
        )
    }

    @Test
    fun osrsXpTableAndCombatLevelAreExact() {
        assertEquals(24, OsrsMath.ALL_SKILLS.size)
        assertTrue(OsrsMath.ALL_SKILLS.contains("Sailing"))
        assertEquals(0L, OsrsMath.xpForLevel(1))
        assertEquals(83L, OsrsMath.xpForLevel(2))
        assertEquals(1154L, OsrsMath.xpForLevel(10))
        assertEquals(737_627L, OsrsMath.xpForLevel(70))
        assertEquals(6_517_253L, OsrsMath.xpForLevel(92))
        assertEquals(13_034_431L, OsrsMath.xpForLevel(99))
        assertEquals(104_273_167L, OsrsMath.xpForLevel(120))

        assertEquals(1, OsrsMath.levelForXp(0L))
        assertEquals(1, OsrsMath.levelForXp(82L))
        assertEquals(2, OsrsMath.levelForXp(83L))
        assertEquals(99, OsrsMath.levelForXp(13_034_431L))
        assertEquals(99, OsrsMath.levelForXp(200_000_000L, virtual = false))
        assertEquals(126, OsrsMath.levelForXp(200_000_000L, virtual = true))
        assertEquals(13_034_431L - 737_627L, OsrsMath.xpRemaining(OsrsMath.xpForLevel(70), 99))

        val maxedCombat = mapOf(
            "Attack" to 99, "Defence" to 99, "Strength" to 99,
            "Hitpoints" to 99, "Ranged" to 99, "Prayer" to 99, "Magic" to 99
        )
        assertEquals(126, OsrsMath.combatLevel(maxedCombat))
        assertEquals(3, OsrsMath.combatLevel(mapOf("Hitpoints" to 10)))
    }

    @Test
    fun geTaxRespectsThresholdCapAndExemptions() {
        assertEquals(0L, GeEngine.geTaxPerItem(49L, 536, taxExempt = false))
        assertEquals(1L, GeEngine.geTaxPerItem(50L, 536, taxExempt = false))
        assertEquals(1L, GeEngine.geTaxPerItem(99L, 536, taxExempt = false))
        assertEquals(2L, GeEngine.geTaxPerItem(100L, 536, taxExempt = false))
        assertEquals(5_000_000L, GeEngine.geTaxPerItem(1_000_000_000L, 536, taxExempt = false))
        assertEquals(0L, GeEngine.geTaxPerItem(1_000_000L, 995, taxExempt = false))
        assertEquals(0L, GeEngine.geTaxPerItem(10_000L, 1003, taxExempt = true))
    }

    @Test
    fun priceModesResolveCorrectly() {
        val ds = sampleDataset()
        val latest = mapOf(1001 to PriceQuote(high = 120, low = 90), 1002 to PriceQuote(high = 200, low = 160))
        val avg1h = mapOf(1001 to PriceQuote(high = 110, low = 100), 1002 to PriceQuote(high = 180, low = 170))

        assertEquals(120L, GeEngine.resolveUnitPrice(1001, false, ds, latest, avg1h, PriceMode.INSTANT).first)
        assertEquals(160L, GeEngine.resolveUnitPrice(1002, true, ds, latest, avg1h, PriceMode.INSTANT).first)
        assertEquals(90L, GeEngine.resolveUnitPrice(1001, false, ds, latest, avg1h, PriceMode.OPTIMISTIC).first)
        assertEquals(200L, GeEngine.resolveUnitPrice(1002, true, ds, latest, avg1h, PriceMode.OPTIMISTIC).first)
        assertEquals(105L, GeEngine.resolveUnitPrice(1001, false, ds, latest, avg1h, PriceMode.MID).first)
        assertEquals(175L, GeEngine.resolveUnitPrice(1002, true, ds, latest, avg1h, PriceMode.AVG_1H).first)
    }

    @Test
    fun prayerAltarAndZealotMultipliersWork() {
        val ds = sampleDataset()
        val dBone = ds.methods.first { it.id == "pray_dbone" }
        val latest = mapOf(536 to PriceQuote(high = 3000, low = 2900))
        val needed = 50_400L

        val gilded = GeEngine.computeMethod(
            dBone, 1, needed, ds, latest, emptyMap(),
            UserSettings(altarType = AltarType.GILDED, applyGeTax = true)
        )
        assertEquals(252.0, gilded.effectiveXpPerAction, 0.01)
        assertEquals(200L, gilded.actionsNeeded)
        assertEquals(-600_000L, gilded.totalCostOrProfit)

        val chaos = GeEngine.computeMethod(
            dBone, 1, needed, ds, latest, emptyMap(),
            UserSettings(altarType = AltarType.CHAOS_ALTAR, ownedOutfits = setOf("prayer"))
        )
        // 50% Chaos save * 5% Zealot save = 0.475 bones consumed per action
        assertEquals(0.475, chaos.lines.first().qtyPerAction, 0.001)
        assertEquals(-285_000L, chaos.totalCostOrProfit)
    }

    @Test
    fun raimentsOutfitAndIronmanModeAndBuyLimits() {
        val ds = sampleDataset()
        val blood = ds.methods.first { it.id == "rc_blood" }
        val latest = mapOf(
            1006 to PriceQuote(2, 2),
            1007 to PriceQuote(220, 220)
        )
        val norm = GeEngine.computeMethod(
            blood, 77, 500_000L, ds, latest, emptyMap(),
            UserSettings(ownedOutfits = setOf("runecraft"), applyGeTax = true, ironmanMode = false)
        )
        assertEquals(1.6, norm.lines.first { it.isOutput }.qtyPerAction, 0.001)
        assertEquals(2, norm.buyLimitBatches) // 50,000 essence / 30,000 buy limit = 2 cycles
        assertTrue(norm.totalCostOrProfit > 0L)

        val im = GeEngine.computeMethod(
            blood, 77, 500_000L, ds, latest, emptyMap(),
            UserSettings(ownedOutfits = setOf("runecraft"), ironmanMode = true)
        )
        assertEquals(0L, im.totalCostOrProfit)
        assertEquals(0.0, im.gpPerHour, 0.001)
    }

    @Test
    fun highAlchFinderComputesZeroTaxProfit() {
        val ds = sampleDataset()
        val latest = mapOf(
            561 to PriceQuote(120, 115),
            859 to PriceQuote(1250, 1200),
            536 to PriceQuote(3000, 2900)
        )
        val opps = GeEngine.findHighAlchOpportunities(
            dataset = ds,
            latestPrices = latest,
            avg1hPrices = emptyMap(),
            mode = PriceMode.INSTANT,
            minBuyLimit = 1000,
            maxItemPrice = 5000L,
            minProfitPerAlch = 100L
        )
        assertEquals(1, opps.size)
        val bow = opps.first()
        assertEquals(859, bow.itemId)
        assertEquals(166L, bow.profitPerAlch) // 1536 - 1250 - 120
        assertEquals(166L * 1200L, bow.profitPerHour)
    }

    @Test
    fun boostSolverCoversReliableMaxAndNonBoostable() {
        val con = BoostSolver.solve("Construction", 70, emptySet())
        assertTrue(con.boostable)
        assertEquals(64, con.minReliableBase) // Saw + Tea (+6)
        assertEquals(62, con.minMaxBase) // Saw + Stew (+8)

        val herb = BoostSolver.solve("Herblore", 57, emptySet())
        assertEquals(53, herb.minReliableBase) // Botanical pie (+4)

        val locked = BoostSolver.solve("Herblore", 70, setOf("Herblore"))
        assertFalse(locked.boostable)
        assertEquals(70, locked.minReliableBase)

        val pray = BoostSolver.solve("Prayer", 70, emptySet())
        assertFalse(pray.boostable)
    }

    @Test
    fun optimalPathSplitsBracketsAndRespectsStrategyAndTimeValue() {
        val ds = sampleDataset()
        val latest = mapOf(
            1004 to PriceQuote(500, 500),
            1005 to PriceQuote(2500, 2500)
        )

        val fastest = PathOptimizer.buildRoadmap(
            "Construction", OsrsMath.xpForLevel(1), 70,
            PathStrategy.FASTEST, ds, latest, emptyMap(),
            UserSettings(shoppingBuffer5Pct = true)
        )
        assertEquals(3, fastest.steps.size) // 1->33 chair, 33->52 larder, 52->70 mahogany table
        assertEquals("con_oak_early", fastest.steps[0].method.id)
        assertEquals("con_oak_larder", fastest.steps[1].method.id)
        assertEquals("con_mahog_table", fastest.steps[2].method.id)
        assertTrue(fastest.shoppingList.first().bufferedQty > fastest.shoppingList.first().rawQty)

        val cheapest = PathOptimizer.buildRoadmap(
            "Construction", OsrsMath.xpForLevel(33), 70,
            PathStrategy.CHEAPEST, ds, latest, emptyMap(),
            UserSettings(shoppingBuffer5Pct = false)
        )
        assertEquals(1, cheapest.steps.size)
        assertEquals("con_oak_larder", cheapest.steps.first().method.id)

        // Low time value prefers cheaper oak larders; huge time value prefers mahogany tables
        val lowTv = PathOptimizer.buildRoadmap(
            "Construction", OsrsMath.xpForLevel(52), 70,
            PathStrategy.BALANCED, ds, latest, emptyMap(),
            UserSettings(timeValueGpPerHour = 100_000L)
        )
        val highTv = PathOptimizer.buildRoadmap(
            "Construction", OsrsMath.xpForLevel(52), 70,
            PathStrategy.BALANCED, ds, latest, emptyMap(),
            UserSettings(timeValueGpPerHour = 15_000_000L)
        )
        assertEquals("con_oak_larder", lowTv.steps.first().method.id)
        assertEquals("con_mahog_table", highTv.steps.first().method.id)
    }

    @Test
    fun goalAnalyzerFlagsBoostableNowAndBuildsMultiSkillPlan() {
        val ds = sampleDataset()
        val profile = PlayerProfile(
            rsn = "Tester",
            xpMap = mapOf(
                "Herblore" to OsrsMath.xpForLevel(53), // boostable to 57 w/ Botanical Pie!
                "Construction" to OsrsMath.xpForLevel(45), // boostable to 50 w/ Saw+Tea!
                "Prayer" to OsrsMath.xpForLevel(68)
            )
        )
        val closest = GoalAnalyzer.closestUnlocks(ds.goals, profile, maxMissingLevels = 3)
        assertTrue(closest.any { it.goal.id == "q_boostable" && it.unlockedWithBoost })
        assertFalse(closest.any { it.goal.id == "q_locked" })

        val plan = GoalAnalyzer.buildActionPlan(
            goal = ds.goals.first { it.id == "q_locked" },
            profile = profile,
            strategy = PathStrategy.FASTEST,
            dataset = ds,
            latestPrices = emptyMap(),
            avg1hPrices = emptyMap(),
            settings = UserSettings()
        )
        assertEquals(2, plan.skillRoadmaps.size)
        assertTrue(plan.totalHours > 0.0)
        assertTrue(plan.combinedShopping.isNotEmpty())
    }
}
