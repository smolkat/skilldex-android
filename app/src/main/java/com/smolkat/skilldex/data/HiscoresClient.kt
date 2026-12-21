package com.smolkat.skilldex.data

import com.smolkat.skilldex.core.GameMode
import com.smolkat.skilldex.core.OsrsMath
import com.smolkat.skilldex.core.PlayerProfile
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

object HiscoresClient {

    private const val USER_AGENT = "SkillDex-OSRS-Companion/1.0 (https://github.com/smolkat/skilldex-android)"

    fun fetch(rsn: String, mode: GameMode): PlayerProfile {
        val clean = rsn.trim()
        require(clean.isNotEmpty() && clean.length <= 12) { "Enter a valid RuneScape Name (1–12 characters)." }
        val encoded = URLEncoder.encode(clean, "UTF-8").replace("+", "%20")
        val conn = (URL(mode.hiscoreUrl(encoded)).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 12_000
            readTimeout = 15_000
            setRequestProperty("User-Agent", USER_AGENT)
            setRequestProperty("Accept", "application/json")
        }
        val json = try {
            val code = conn.responseCode
            if (code == 404) {
                throw IllegalStateException("Player \"$clean\" not found on ${mode.label} Hiscores.")
            }
            if (code !in 200..299) {
                throw IllegalStateException("Hiscores returned HTTP $code")
            }
            conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
        } finally {
            conn.disconnect()
        }
        return parse(clean, mode, json, System.currentTimeMillis())
    }

    fun parse(rsn: String, mode: GameMode, jsonText: String, nowMs: Long): PlayerProfile {
        val root = JSONObject(jsonText)
        val skillsArr = root.optJSONArray("skills")
        val xpMap = LinkedHashMap<String, Long>()
        if (skillsArr != null) {
            for (i in 0 until skillsArr.length()) {
                val obj = skillsArr.optJSONObject(i) ?: continue
                val name = obj.optString("name", "").trim()
                if (name.isEmpty() || name.equals("Overall", ignoreCase = true)) continue
                val rawXp = obj.optLong("xp", -1L)
                val rawLvl = obj.optInt("level", -1)
                val xp = when {
                    rawXp >= 0L -> rawXp.coerceAtMost(OsrsMath.MAX_XP)
                    rawLvl > 0 -> OsrsMath.xpForLevel(rawLvl.coerceIn(1, 99))
                    name == "Hitpoints" -> OsrsMath.xpForLevel(10)
                    else -> 0L
                }
                xpMap[name] = xp
            }
        }
        // Ensure all 24 skills exist in profile
        for (sk in OsrsMath.ALL_SKILLS) {
            if (!xpMap.containsKey(sk)) {
                xpMap[sk] = if (sk == "Hitpoints") OsrsMath.xpForLevel(10) else 0L
            }
        }
        return PlayerProfile(
            rsn = rsn.trim(),
            mode = mode,
            xpMap = xpMap,
            lastImportedMs = nowMs
        )
    }
}
