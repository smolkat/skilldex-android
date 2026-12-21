package com.smolkat.skilldex.data

import android.content.Context
import com.smolkat.skilldex.core.AccentPalette
import com.smolkat.skilldex.core.AltarType
import com.smolkat.skilldex.core.GameMode
import com.smolkat.skilldex.core.OsrsMath
import com.smolkat.skilldex.core.PlayerProfile
import com.smolkat.skilldex.core.PriceMode
import com.smolkat.skilldex.core.ThemeMode
import com.smolkat.skilldex.core.UserSettings
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

class AppStore(private val context: Context) {

    private val prefs = context.getSharedPreferences("skilldex_prefs", Context.MODE_PRIVATE)
    private val latestPriceFile = File(context.filesDir, "ge_latest.json")
    private val avg1hPriceFile = File(context.filesDir, "ge_1h.json")

    fun loadProfile(): PlayerProfile {
        val raw = prefs.getString(KEY_PROFILE, null) ?: return PlayerProfile()
        return try {
            val o = JSONObject(raw)
            val xpObj = o.optJSONObject("xp")
            val xpMap = LinkedHashMap<String, Long>()
            if (xpObj != null) {
                val keys = xpObj.keys()
                while (keys.hasNext()) {
                    val k = keys.next()
                    xpMap[k] = xpObj.optLong(k, 0L)
                }
            }
            for (sk in OsrsMath.ALL_SKILLS) {
                if (!xpMap.containsKey(sk)) {
                    xpMap[sk] = if (sk == "Hitpoints") OsrsMath.xpForLevel(10) else 0L
                }
            }
            val modeStr = o.optString("mode", GameMode.NORMAL.name)
            val mode = GameMode.entries.firstOrNull { it.name == modeStr } ?: GameMode.NORMAL
            PlayerProfile(
                rsn = o.optString("rsn", ""),
                mode = mode,
                xpMap = xpMap,
                lastImportedMs = o.optLong("lastImportedMs", 0L)
            )
        } catch (_: Exception) {
            PlayerProfile()
        }
    }

    fun saveProfile(profile: PlayerProfile) {
        val o = JSONObject()
        o.put("rsn", profile.rsn)
        o.put("mode", profile.mode.name)
        o.put("lastImportedMs", profile.lastImportedMs)
        val xpObj = JSONObject()
        for ((k, v) in profile.xpMap) xpObj.put(k, v)
        o.put("xp", xpObj)
        prefs.edit().putString(KEY_PROFILE, o.toString()).apply()
    }

    fun loadSettings(): UserSettings {
        val raw = prefs.getString(KEY_SETTINGS, null) ?: return UserSettings()
        return try {
            val o = JSONObject(raw)
            val priceMode = PriceMode.entries.firstOrNull { it.name == o.optString("priceMode") } ?: PriceMode.INSTANT
            val altar = AltarType.entries.firstOrNull { it.name == o.optString("altarType") } ?: AltarType.CHAOS_ALTAR
            val theme = ThemeMode.entries.firstOrNull { it.name == o.optString("themeMode") } ?: ThemeMode.DARK
            val accent = AccentPalette.entries.firstOrNull { it.name == o.optString("accentPalette") } ?: AccentPalette.EMERALD

            val outfits = HashSet<String>()
            o.optJSONArray("ownedOutfits")?.let { arr ->
                for (i in 0 until arr.length()) outfits.add(arr.optString(i))
            }

            val mults = HashMap<String, Double>()
            o.optJSONObject("methodRateMults")?.let { mo ->
                val ks = mo.keys()
                while (ks.hasNext()) {
                    val k = ks.next()
                    mults[k] = mo.optDouble(k, 1.0)
                }
            }

            val exactAph = HashMap<String, Double>()
            o.optJSONObject("methodExactAph")?.let { ao ->
                val ks = ao.keys()
                while (ks.hasNext()) {
                    val k = ks.next()
                    val v = ao.optDouble(k, 0.0)
                    if (v > 0.0) exactAph[k] = v
                }
            }

            UserSettings(
                priceMode = priceMode,
                applyGeTax = o.optBoolean("applyGeTax", true),
                ironmanMode = o.optBoolean("ironmanMode", false),
                f2pOnly = o.optBoolean("f2pOnly", false),
                timeValueGpPerHour = o.optLong("timeValueGpPerHour", 2_500_000L),
                altarType = altar,
                sunfireWine = o.optBoolean("sunfireWine", true),
                ownedOutfits = outfits,
                methodRateMults = mults,
                methodExactAph = exactAph,
                shoppingBuffer5Pct = o.optBoolean("shoppingBuffer5Pct", true),
                themeMode = theme,
                accentPalette = accent
            )
        } catch (_: Exception) {
            UserSettings()
        }
    }

    fun saveSettings(s: UserSettings) {
        val o = JSONObject()
        o.put("priceMode", s.priceMode.name)
        o.put("applyGeTax", s.applyGeTax)
        o.put("ironmanMode", s.ironmanMode)
        o.put("f2pOnly", s.f2pOnly)
        o.put("timeValueGpPerHour", s.timeValueGpPerHour)
        o.put("altarType", s.altarType.name)
        o.put("sunfireWine", s.sunfireWine)
        val outfitArr = JSONArray()
        s.ownedOutfits.sorted().forEach { outfitArr.put(it) }
        o.put("ownedOutfits", outfitArr)
        val multObj = JSONObject()
        for ((k, v) in s.methodRateMults) multObj.put(k, v)
        o.put("methodRateMults", multObj)
        val aphObj = JSONObject()
        for ((k, v) in s.methodExactAph) aphObj.put(k, v)
        o.put("methodExactAph", aphObj)
        o.put("shoppingBuffer5Pct", s.shoppingBuffer5Pct)
        o.put("themeMode", s.themeMode.name)
        o.put("accentPalette", s.accentPalette.name)
        prefs.edit().putString(KEY_SETTINGS, o.toString()).apply()
    }

    fun saveCachedPrices(rawLatest: String, rawAvg1h: String, updatedAtMs: Long) {
        try {
            if (rawLatest.isNotBlank()) latestPriceFile.writeText(rawLatest, Charsets.UTF_8)
            if (rawAvg1h.isNotBlank()) avg1hPriceFile.writeText(rawAvg1h, Charsets.UTF_8)
            prefs.edit().putLong(KEY_PRICES_UPDATED_MS, updatedAtMs).apply()
        } catch (_: Exception) {
        }
    }

    fun loadCachedLatestJson(): String =
        try {
            if (latestPriceFile.exists()) latestPriceFile.readText(Charsets.UTF_8) else ""
        } catch (_: Exception) {
            ""
        }

    fun loadCached1hJson(): String =
        try {
            if (avg1hPriceFile.exists()) avg1hPriceFile.readText(Charsets.UTF_8) else ""
        } catch (_: Exception) {
            ""
        }

    fun pricesUpdatedAtMs(): Long = prefs.getLong(KEY_PRICES_UPDATED_MS, 0L)

    companion object {
        private const val KEY_PROFILE = "profile_json"
        private const val KEY_SETTINGS = "settings_json"
        private const val KEY_PRICES_UPDATED_MS = "prices_updated_ms"
    }
}
