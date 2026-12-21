package com.smolkat.skilldex.data

import android.content.Context
import com.smolkat.skilldex.core.Effort
import com.smolkat.skilldex.core.GoalDef
import com.smolkat.skilldex.core.ItemFlow
import com.smolkat.skilldex.core.ItemInfo
import com.smolkat.skilldex.core.SkillDataset
import com.smolkat.skilldex.core.TrainingMethod
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

object SkillDataRepository {

    private const val ASSET_NAME = "skill_data.json"
    private const val OVERRIDE_FILE = "skill_data_override.json"
    private const val REMOTE_DATA_URL =
        "https://raw.githubusercontent.com/smolkat/skilldex-android/main/app/src/main/assets/skill_data.json"
    private const val USER_AGENT = "SkillDex-OSRS-Companion/1.0 (https://github.com/smolkat/skilldex-android)"

    fun load(context: Context): SkillDataset {
        val overrideFile = File(context.filesDir, OVERRIDE_FILE)
        val raw = if (overrideFile.exists() && overrideFile.length() > 1000L) {
            try {
                overrideFile.readText(Charsets.UTF_8)
            } catch (_: Exception) {
                readAsset(context)
            }
        } else {
            readAsset(context)
        }
        return try {
            parse(raw)
        } catch (_: Exception) {
            parse(readAsset(context))
        }
    }

    fun fetchAndSaveRemote(context: Context): SkillDataset {
        val conn = (URL(REMOTE_DATA_URL).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 12_000
            readTimeout = 20_000
            setRequestProperty("User-Agent", USER_AGENT)
            setRequestProperty("Accept", "application/json")
        }
        val raw = try {
            val code = conn.responseCode
            if (code !in 200..299) {
                throw IllegalStateException("GitHub data returned HTTP $code")
            }
            conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
        } finally {
            conn.disconnect()
        }
        val parsed = parse(raw)
        require(parsed.methods.size >= 50) { "Downloaded dataset looks incomplete (${parsed.methods.size} methods)." }
        File(context.filesDir, OVERRIDE_FILE).writeText(raw, Charsets.UTF_8)
        return parsed
    }

    private fun readAsset(context: Context): String =
        context.assets.open(ASSET_NAME).bufferedReader(Charsets.UTF_8).use { it.readText() }

    fun parse(rawJson: String): SkillDataset {
        val root = JSONObject(rawJson)
        val version = root.optInt("version", 1)
        val generatedAt = root.optString("generatedAt", "")

        val taxExemptIds = HashSet<Int>()
        root.optJSONArray("taxExemptIds")?.let { arr ->
            for (i in 0 until arr.length()) {
                taxExemptIds.add(arr.optInt(i))
            }
        }

        val items = HashMap<Int, ItemInfo>()
        root.optJSONObject("items")?.let { obj ->
            val keys = obj.keys()
            while (keys.hasNext()) {
                val k = keys.next()
                val id = k.toIntOrNull() ?: continue
                val row = obj.optJSONObject(k) ?: continue
                items[id] = ItemInfo(
                    id = id,
                    name = row.optString("n", "Item #$id"),
                    buyLimit = row.optInt("l", 0),
                    highAlch = row.optLong("ha", 0L),
                    fallbackPrice = row.optLong("p", 0L),
                    members = row.optInt("m", 1) != 0
                )
            }
        }

        val alchIds = ArrayList<Int>()
        root.optJSONArray("alchIds")?.let { arr ->
            for (i in 0 until arr.length()) {
                alchIds.add(arr.optInt(i))
            }
        }

        val methods = ArrayList<TrainingMethod>()
        root.optJSONArray("methods")?.let { arr ->
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                methods.add(
                    TrainingMethod(
                        id = o.optString("id"),
                        skill = o.optString("skill"),
                        name = o.optString("name"),
                        minLevel = o.optInt("minLevel", 1),
                        maxLevel = o.optInt("maxLevel", 99),
                        xpPerAction = o.optDouble("xp", 1.0),
                        actionsPerHour = o.optDouble("aph", 1.0),
                        baseXpPerHour = o.optInt("xph", 1000),
                        curve = parseCurve(o.optJSONArray("curve")),
                        inputs = parseFlows(o.optJSONArray("inputs")),
                        outputs = parseFlows(o.optJSONArray("outputs")),
                        effort = Effort.fromLabel(o.optString("effort", "Moderate")),
                        f2p = o.optBoolean("f2p", false),
                        ironmanViable = o.optBoolean("im", true),
                        boostable = o.optBoolean("boost", true),
                        questReqs = parseStringList(o.optJSONArray("quests")),
                        diaryReqs = parseStringList(o.optJSONArray("diaries")),
                        itemReqs = parseStringList(o.optJSONArray("items")),
                        outfitKey = o.optString("outfit", ""),
                        altarKey = o.optString("altar", ""),
                        category = o.optString("cat", "training"),
                        notes = o.optString("notes", ""),
                        wikiUrl = o.optString("wiki", "")
                    )
                )
            }
        }

        val goals = ArrayList<GoalDef>()
        root.optJSONArray("goals")?.let { arr ->
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val reqsMap = LinkedHashMap<String, Int>()
                o.optJSONObject("reqs")?.let { rObj ->
                    val rk = rObj.keys()
                    while (rk.hasNext()) {
                        val sk = rk.next()
                        reqsMap[sk] = rObj.optInt(sk, 1)
                    }
                }
                val nonBoost = parseStringList(o.optJSONArray("nonBoost")).toSet()
                goals.add(
                    GoalDef(
                        id = o.optString("id"),
                        name = o.optString("name"),
                        type = o.optString("type", "quest"),
                        tier = o.optString("tier", ""),
                        qp = o.optInt("qp", 0),
                        reqs = reqsMap,
                        nonBoostSkills = nonBoost,
                        rewards = parseStringList(o.optJSONArray("rewards")),
                        milestone = o.optString("milestone", ""),
                        wikiUrl = o.optString("wiki", "")
                    )
                )
            }
        }

        return SkillDataset(
            version = version,
            generatedAt = generatedAt,
            taxExemptIds = taxExemptIds,
            items = items,
            alchIds = alchIds,
            methods = methods,
            goals = goals
        )
    }

    private fun parseCurve(arr: JSONArray?): List<Pair<Int, Int>> {
        if (arr == null || arr.length() == 0) return emptyList()
        val out = ArrayList<Pair<Int, Int>>(arr.length())
        for (i in 0 until arr.length()) {
            val pair = arr.optJSONArray(i) ?: continue
            if (pair.length() >= 2) {
                out.add(pair.optInt(0) to pair.optInt(1))
            }
        }
        return out
    }

    private fun parseFlows(arr: JSONArray?): List<ItemFlow> {
        if (arr == null || arr.length() == 0) return emptyList()
        val out = ArrayList<ItemFlow>(arr.length())
        for (i in 0 until arr.length()) {
            val pair = arr.optJSONArray(i) ?: continue
            if (pair.length() >= 2) {
                val id = pair.optInt(0, -1)
                val qty = pair.optDouble(1, 0.0)
                if (id > 0 && qty > 0.0) {
                    out.add(ItemFlow(id, qty))
                }
            }
        }
        return out
    }

    private fun parseStringList(arr: JSONArray?): List<String> {
        if (arr == null || arr.length() == 0) return emptyList()
        val out = ArrayList<String>(arr.length())
        for (i in 0 until arr.length()) {
            val s = arr.optString(i, "").trim()
            if (s.isNotEmpty()) out.add(s)
        }
        return out
    }
}
