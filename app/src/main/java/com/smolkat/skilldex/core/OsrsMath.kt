package com.smolkat.skilldex.core

import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.round

object OsrsMath {

    const val MAX_XP = 200_000_000L
    const val MAX_REAL_LEVEL = 99
    const val MAX_VIRTUAL_LEVEL = 126

    val ALL_SKILLS: List<String> = listOf(
        "Attack", "Defence", "Strength", "Hitpoints", "Ranged", "Prayer", "Magic",
        "Cooking", "Woodcutting", "Fletching", "Fishing", "Firemaking", "Crafting",
        "Smithing", "Mining", "Herblore", "Agility", "Thieving", "Slayer", "Farming",
        "Runecraft", "Hunter", "Construction", "Sailing"
    )

    val SHORT_NAMES: Map<String, String> = mapOf(
        "Attack" to "ATK", "Defence" to "DEF", "Strength" to "STR",
        "Hitpoints" to "HP", "Ranged" to "RNG", "Prayer" to "PRY", "Magic" to "MAG",
        "Cooking" to "CKG", "Woodcutting" to "WC", "Fletching" to "FLT",
        "Fishing" to "FSH", "Firemaking" to "FM", "Crafting" to "CRF",
        "Smithing" to "SMH", "Mining" to "MIN", "Herblore" to "HRB",
        "Agility" to "AGI", "Thieving" to "THV", "Slayer" to "SLY",
        "Farming" to "FRM", "Runecraft" to "RC", "Hunter" to "HNT",
        "Construction" to "CON", "Sailing" to "SAI"
    )

    val OUTFIT_LABELS: Map<String, String> = mapOf(
        "mining" to "Prospector (+2.5%)",
        "woodcutting" to "Lumberjack (+2.5%)",
        "fishing" to "Angler (+2.5%)",
        "firemaking" to "Pyromancer (+2.5%)",
        "runecraft" to "Raiments (+60% runes)",
        "construction" to "Carpenter (+2.5%)",
        "farming" to "Farmer (+2.5%)",
        "thieving" to "Rogue's (2× loot)",
        "prayer" to "Zealot's (5% save)"
    )

    // Precomputed exact OSRS cumulative XP table for levels 1..126
    // Formula: floor(sum_{l=1..level-1} floor(l + 300 * 2^(l/7)) / 4)
    private val XP_TABLE: LongArray = LongArray(MAX_VIRTUAL_LEVEL + 1).also { table ->
        var points = 0.0
        table[1] = 0L
        for (lvl in 1 until MAX_VIRTUAL_LEVEL) {
            points += floor(lvl + 300.0 * 2.0.pow(lvl / 7.0))
            table[lvl + 1] = floor(points / 4.0).toLong()
        }
    }

    fun xpForLevel(level: Int): Long {
        val clamped = level.coerceIn(1, MAX_VIRTUAL_LEVEL)
        return XP_TABLE[clamped]
    }

    fun levelForXp(xp: Long, virtual: Boolean = false): Int {
        val safeXp = xp.coerceIn(0L, MAX_XP)
        val cap = if (virtual) MAX_VIRTUAL_LEVEL else MAX_REAL_LEVEL
        var level = 1
        for (l in 2..cap) {
            if (safeXp >= XP_TABLE[l]) {
                level = l
            } else {
                break
            }
        }
        return level
    }

    fun xpRemaining(currentXp: Long, targetLevel: Int): Long {
        val targetXp = xpForLevel(targetLevel.coerceIn(1, MAX_VIRTUAL_LEVEL))
        return (targetXp - currentXp.coerceAtLeast(0L)).coerceAtLeast(0L)
    }

    fun xpRemainingToTargetXp(currentXp: Long, targetXp: Long): Long =
        (targetXp.coerceIn(0L, MAX_XP) - currentXp.coerceAtLeast(0L)).coerceAtLeast(0L)

    /**
     * Progress fraction from current level to next level (0f..1f), or 1f at level 99/200M.
     */
    fun levelProgressFraction(xp: Long, targetLevel: Int? = null): Float {
        val safe = xp.coerceIn(0L, MAX_XP)
        if (targetLevel != null) {
            val tXp = xpForLevel(targetLevel.coerceIn(1, MAX_VIRTUAL_LEVEL))
            if (tXp <= 0L) return 1f
            return (safe.toDouble() / tXp.toDouble()).toFloat().coerceIn(0f, 1f)
        }
        val lvl = levelForXp(safe, virtual = false)
        if (lvl >= MAX_REAL_LEVEL) {
            return (safe.toDouble() / MAX_XP.toDouble()).toFloat().coerceIn(0f, 1f)
        }
        val curBase = xpForLevel(lvl)
        val nextBase = xpForLevel(lvl + 1)
        val span = (nextBase - curBase).coerceAtLeast(1L)
        return ((safe - curBase).toDouble() / span.toDouble()).toFloat().coerceIn(0f, 1f)
    }

    /**
     * Exact Old School RuneScape combat level formula.
     */
    fun combatLevel(levels: Map<String, Int>): Int {
        val att = (levels["Attack"] ?: 1).coerceIn(1, 99)
        val def = (levels["Defence"] ?: 1).coerceIn(1, 99)
        val str = (levels["Strength"] ?: 1).coerceIn(1, 99)
        val hp = (levels["Hitpoints"] ?: 10).coerceIn(10, 99)
        val rng = (levels["Ranged"] ?: 1).coerceIn(1, 99)
        val pry = (levels["Prayer"] ?: 1).coerceIn(1, 99)
        val mag = (levels["Magic"] ?: 1).coerceIn(1, 99)

        val base = 0.25 * (def + hp + floor(pry / 2.0))
        val melee = 0.325 * (att + str)
        val ranged = 0.325 * floor(1.5 * rng)
        val magic = 0.325 * floor(1.5 * mag)
        return floor(base + max(melee, max(ranged, magic))).toInt().coerceIn(3, 126)
    }

    fun shortSkill(skill: String): String = SHORT_NAMES[skill] ?: skill.take(3).uppercase()

    fun formatGp(amount: Long): String {
        val neg = amount < 0L
        val absVal = abs(amount)
        val prefix = if (neg) "-" else ""
        return when {
            absVal >= 1_000_000_000L -> "${prefix}${fmtDec(absVal / 1_000_000_000.0, if (absVal >= 10_000_000_000L) 1 else 2)}B"
            absVal >= 1_000_000L -> "${prefix}${fmtDec(absVal / 1_000_000.0, if (absVal >= 100_000_000L) 0 else 1)}M"
            absVal >= 1_000L -> "${prefix}${fmtDec(absVal / 1_000.0, if (absVal >= 100_000L) 0 else 1)}K"
            else -> "${prefix}$absVal gp"
        }
    }

    fun formatSignedGp(amount: Long): String =
        if (amount > 0L) "+${formatGp(amount)}" else formatGp(amount)

    fun formatGpPerXp(gpPerXp: Double): String {
        if (!gpPerXp.isFinite() || abs(gpPerXp) < 0.005) return "0 gp/xp"
        val sign = if (gpPerXp > 0.0) "+" else "-"
        val a = abs(gpPerXp)
        return if (a >= 100.0) "$sign${a.toLong()} gp/xp" else "$sign${fmtDec(a, 1)} gp/xp"
    }

    fun formatXp(xp: Long): String {
        val absVal = abs(xp)
        return when {
            absVal >= 1_000_000L -> "${fmtDec(absVal / 1_000_000.0, if (absVal >= 10_000_000L) 1 else 2)}M"
            absVal >= 1_000L -> "${fmtDec(absVal / 1_000.0, if (absVal >= 100_000L) 0 else 1)}K"
            else -> absVal.toString()
        }
    }

    fun formatHours(hours: Double): String {
        if (!hours.isFinite() || hours <= 0.0) return "0m"
        return when {
            hours < 1.0 -> "${round(hours * 60.0).toInt().coerceAtLeast(1)}m"
            hours < 100.0 -> "${fmtDec(hours, 1)}h"
            else -> "${round(hours).toInt()}h"
        }
    }

    fun formatInt(value: Long): String {
        val s = abs(value).toString()
        val sb = StringBuilder()
        if (value < 0L) sb.append('-')
        for (i in s.indices) {
            if (i > 0 && (s.length - i) % 3 == 0) sb.append(',')
            sb.append(s[i])
        }
        return sb.toString()
    }

    fun parseGp(raw: String): Long? {
        val cleaned = raw.trim().lowercase()
            .replace(",", "")
            .replace(" ", "")
            .removeSuffix("gp")
        if (cleaned.isEmpty()) return null
        val mult = when {
            cleaned.endsWith("b") -> 1_000_000_000.0
            cleaned.endsWith("m") -> 1_000_000.0
            cleaned.endsWith("k") -> 1_000.0
            else -> 1.0
        }
        val numPart = if (mult > 1.0) cleaned.dropLast(1) else cleaned
        val parsed = numPart.toDoubleOrNull() ?: return null
        if (parsed < 0.0) return null
        val result = parsed * mult
        return if (result > Long.MAX_VALUE / 2) 10_000_000_000L else result.toLong()
    }

    private fun fmtDec(v: Double, decimals: Int): String {
        return when (decimals) {
            0 -> round(v).toLong().toString()
            1 -> {
                val t = round(v * 10.0).toLong()
                val w = t / 10L
                val f = abs(t % 10L)
                if (f == 0L) "$w" else "$w.$f"
            }
            else -> {
                val h = round(v * 100.0).toLong()
                val w = h / 100L
                val f = abs(h % 100L)
                if (f == 0L) "$w" else "$w.${f.toString().padStart(2, '0')}"
            }
        }
    }
}
