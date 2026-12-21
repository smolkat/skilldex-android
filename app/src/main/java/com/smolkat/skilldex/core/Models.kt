package com.smolkat.skilldex.core

enum class GameMode(val label: String, val shortLabel: String, val hiscorePath: String) {
    NORMAL("Normal", "Main", "hiscore_oldschool"),
    IRONMAN("Ironman", "IM", "hiscore_oldschool_ironman"),
    HARDCORE("Hardcore IM", "HCIM", "hiscore_oldschool_hardcore_ironman"),
    ULTIMATE("Ultimate IM", "UIM", "hiscore_oldschool_ultimate"),
    GROUP("Group IM", "GIM", "hiscore_oldschool_group_ironman");

    fun hiscoreUrl(encodedRsn: String): String =
        "https://secure.runescape.com/m=$hiscorePath/index_lite.json?player=$encodedRsn"
}

enum class PriceMode(val label: String, val shortLabel: String) {
    INSTANT("Instant (Hi/Lo)", "Instant"),
    MID("Midpoint", "Mid"),
    AVG_1H("1h Average", "1h Avg"),
    OPTIMISTIC("Optimistic (Lo/Hi)", "Optimistic")
}

enum class Effort(val label: String, val shortLabel: String, val rank: Int) {
    AFK("AFK", "AFK", 0),
    LOW("Low", "Low", 1),
    MODERATE("Moderate", "Mod", 2),
    HIGH("High / Tick-Manip", "High", 3);

    companion object {
        fun fromLabel(raw: String): Effort {
            val s = raw.trim().lowercase()
            return when {
                s.startsWith("afk") -> AFK
                s.startsWith("low") -> LOW
                s.startsWith("high") || s.contains("tick") -> HIGH
                else -> MODERATE
            }
        }
    }
}

enum class PathStrategy(val label: String, val shortLabel: String) {
    FASTEST("Fastest XP/hr", "Fastest"),
    CHEAPEST("Cheapest / Profit", "Cheapest"),
    BEST_AFK("Best AFK", "AFK"),
    BALANCED("Time-Valued", "Balanced")
}

enum class AltarType(
    val label: String,
    val xpMult: Double,
    val saveRate: Double
) {
    BURY("Standard / Bury (1×)", 1.0, 0.0),
    GILDED("Gilded Altar (3.5×)", 3.5, 0.0),
    ECTOFUNTUS("Ectofuntus (4×)", 4.0, 0.0),
    CHAOS_ALTAR("Chaos Altar (3.5×, 50% save)", 3.5, 0.50);

    val effectiveXpPerBoneMult: Double
        get() = xpMult / (1.0 - saveRate)
}

enum class ThemeMode(val label: String) {
    SYSTEM("System"),
    DARK("Dark"),
    AMOLED("AMOLED"),
    LIGHT("Light")
}

enum class AccentPalette(val label: String, val hex: Long) {
    GOLD("Gold", 0xFFF5B841),
    EMERALD("Emerald", 0xFF10B981),
    ARCANE("Arcane", 0xFF60A5FA),
    EMBER("Ember", 0xFFFB923C),
    ZAMORAK("Zamorak", 0xFFEF4444)
}

enum class AccountPreset(val label: String) {
    FRESH("Fresh"),
    MID_50S("Mid 50s"),
    QUEST_CAPE("Quest Reqs"),
    BASE_70S("Base 70s"),
    MAX_99S("Max 99s")
}

enum class ProfitSort(val label: String) {
    BEST_GP_HR("Best GP/hr"),
    BEST_XP_HR("Best XP/hr"),
    HYBRID("Hybrid Score")
}

data class ItemInfo(
    val id: Int,
    val name: String,
    val buyLimit: Int,
    val highAlch: Long,
    val fallbackPrice: Long,
    val members: Boolean
)

data class PriceQuote(
    val high: Long,
    val low: Long,
    val highTime: Long = 0L,
    val lowTime: Long = 0L
)

data class ItemFlow(
    val itemId: Int,
    val qty: Double
)

data class TrainingMethod(
    val id: String,
    val skill: String,
    val name: String,
    val minLevel: Int,
    val maxLevel: Int,
    val xpPerAction: Double,
    val actionsPerHour: Double,
    val baseXpPerHour: Int,
    val curve: List<Pair<Int, Int>>,
    val inputs: List<ItemFlow>,
    val outputs: List<ItemFlow>,
    val effort: Effort,
    val f2p: Boolean,
    val ironmanViable: Boolean,
    val boostable: Boolean,
    val questReqs: List<String>,
    val diaryReqs: List<String>,
    val itemReqs: List<String>,
    val outfitKey: String,
    val altarKey: String,
    val category: String,
    val notes: String,
    val wikiUrl: String
)

data class GoalDef(
    val id: String,
    val name: String,
    val type: String, // "quest" or "diary"
    val tier: String,
    val qp: Int,
    val reqs: Map<String, Int>,
    val nonBoostSkills: Set<String>,
    val rewards: List<String>,
    val milestone: String,
    val wikiUrl: String
) {
    val isQuest: Boolean get() = type.equals("quest", ignoreCase = true)
    val isDiary: Boolean get() = type.equals("diary", ignoreCase = true)
}

data class SkillDataset(
    val version: Int,
    val generatedAt: String,
    val taxExemptIds: Set<Int>,
    val items: Map<Int, ItemInfo>,
    val alchIds: List<Int>,
    val methods: List<TrainingMethod>,
    val goals: List<GoalDef>
)

data class PlayerProfile(
    val rsn: String = "",
    val mode: GameMode = GameMode.NORMAL,
    val xpMap: Map<String, Long> = emptyMap(),
    val lastImportedMs: Long = 0L
) {
    val isImported: Boolean get() = rsn.isNotBlank() && xpMap.isNotEmpty()

    fun xpOf(skill: String): Long =
        xpMap[skill] ?: if (skill == "Hitpoints") OsrsMath.xpForLevel(10) else 0L

    fun levelOf(skill: String, virtual: Boolean = false): Int =
        OsrsMath.levelForXp(xpOf(skill), virtual)

    val levelMap: Map<String, Int>
        get() = OsrsMath.ALL_SKILLS.associateWith { levelOf(it, virtual = false) }

    val totalLevel: Int
        get() = OsrsMath.ALL_SKILLS.sumOf { levelOf(it, virtual = false) }

    val combatLevel: Int
        get() = OsrsMath.combatLevel(levelMap)

    val totalXp: Long
        get() = OsrsMath.ALL_SKILLS.sumOf { xpOf(it) }
}

data class UserSettings(
    val priceMode: PriceMode = PriceMode.INSTANT,
    val applyGeTax: Boolean = true,
    val ironmanMode: Boolean = false,
    val f2pOnly: Boolean = false,
    val timeValueGpPerHour: Long = 2_500_000L,
    val altarType: AltarType = AltarType.CHAOS_ALTAR,
    val sunfireWine: Boolean = true,
    val ownedOutfits: Set<String> = emptySet(),
    val methodRateMults: Map<String, Double> = emptyMap(), // 0.75..1.25
    val methodExactAph: Map<String, Double> = emptyMap(),
    val shoppingBuffer5Pct: Boolean = true,
    val themeMode: ThemeMode = ThemeMode.DARK,
    val accentPalette: AccentPalette = AccentPalette.EMERALD
)

data class ComputedItemLine(
    val itemId: Int,
    val name: String,
    val qtyPerAction: Double,
    val totalQty: Double,
    val unitPrice: Long,
    val unitTax: Long,
    val isOutput: Boolean,
    val taxExempt: Boolean,
    val isLive: Boolean,
    val buyLimit: Int
) {
    val netUnitValue: Long get() = if (isOutput) unitPrice - unitTax else unitPrice
    val gpPerAction: Double get() = qtyPerAction * netUnitValue
}

data class ComputedMethod(
    val method: TrainingMethod,
    val unlocked: Boolean,
    val boostableUnlock: Boolean,
    val effectiveLevel: Int,
    val effectiveXpPerAction: Double,
    val effectiveActionsPerHour: Double,
    val effectiveXpPerHour: Double,
    val inputCostPerAction: Double,
    val outputNetPerAction: Double,
    val netGpPerAction: Double,
    val gpPerXp: Double,
    val gpPerHour: Double,
    val actionsNeeded: Long,
    val hoursToGoal: Double,
    val totalCostOrProfit: Long,
    val startupCapital: Long,
    val buyLimitBatches: Int,
    val limitingItemName: String,
    val lines: List<ComputedItemLine>,
    val outfitApplied: Boolean,
    val altarAppliedLabel: String,
    val liveCoveragePct: Int
) {
    val isProfitable: Boolean get() = netGpPerAction >= 0.0
}

data class RoadmapStep(
    val method: TrainingMethod,
    val fromLevel: Int,
    val toLevel: Int,
    val startXp: Long,
    val endXp: Long,
    val computed: ComputedMethod
)

data class ShoppingLine(
    val itemId: Int,
    val name: String,
    val rawQty: Long,
    val bufferedQty: Long,
    val unitPrice: Long,
    val totalCost: Long,
    val buyLimit: Int,
    val limitCycles: Int
)

data class OptimalRoadmap(
    val skill: String,
    val strategy: PathStrategy,
    val startXp: Long,
    val startLevel: Int,
    val targetLevel: Int,
    val targetXp: Long,
    val steps: List<RoadmapStep>,
    val totalHours: Double,
    val totalNetGp: Long,
    val totalActions: Long,
    val shoppingList: List<ShoppingLine>,
    val usedBuffer: Boolean
)

data class AlchOpportunity(
    val itemId: Int,
    val name: String,
    val buyPrice: Long,
    val highAlchValue: Long,
    val natureRunePrice: Long,
    val profitPerAlch: Long,
    val profitPerHour: Long,
    val buyLimit: Int,
    val maxProfitPerLimit: Long,
    val roiPct: Double,
    val members: Boolean
)

data class BoostOption(
    val name: String,
    val bonus: Int,
    val reliable: Boolean,
    val notes: String = ""
)

data class BoostSolution(
    val skill: String,
    val targetLevel: Int,
    val boostable: Boolean,
    val minReliableBase: Int,
    val minMaxBase: Int,
    val reliableBoost: BoostOption?,
    val maxBoost: BoostOption?
)

data class SkillGap(
    val skill: String,
    val currentLevel: Int,
    val requiredLevel: Int,
    val missingLevels: Int,
    val boostableNow: Boolean,
    val boostHint: String
)

data class GoalEvaluation(
    val goal: GoalDef,
    val gaps: List<SkillGap>,
    val unlockedHard: Boolean,
    val unlockedWithBoost: Boolean,
    val totalMissingLevels: Int,
    val totalMissingLevelsWithBoost: Int
)

data class GoalActionPlan(
    val goal: GoalDef,
    val skillRoadmaps: List<OptimalRoadmap>,
    val totalHours: Double,
    val totalNetGp: Long,
    val combinedShopping: List<ShoppingLine>
)
