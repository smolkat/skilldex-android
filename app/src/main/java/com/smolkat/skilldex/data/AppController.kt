package com.smolkat.skilldex.data

import android.content.Context
import android.os.Handler
import android.os.Looper
import com.smolkat.skilldex.core.AccountPreset
import com.smolkat.skilldex.core.GameMode
import com.smolkat.skilldex.core.OsrsMath
import com.smolkat.skilldex.core.PlayerProfile
import com.smolkat.skilldex.core.PriceQuote
import com.smolkat.skilldex.core.SkillDataset
import com.smolkat.skilldex.core.UserSettings
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.Executors

class AppController(private val context: Context) {

    interface Listener {
        fun onStateChanged()
        fun onToast(message: String)
        fun onNavigateToSkill(skill: String, targetLevel: Int, goalLabel: String?)
    }

    private val store = AppStore(context)
    private val mainHandler = Handler(Looper.getMainLooper())
    private val ioExecutor = Executors.newSingleThreadExecutor()
    private val listeners = CopyOnWriteArrayList<Listener>()

    @Volatile
    var dataset: SkillDataset = SkillDataRepository.load(context)
        private set

    @Volatile
    var profile: PlayerProfile = store.loadProfile()
        private set

    @Volatile
    var settings: UserSettings = store.loadSettings()
        private set

    @Volatile
    var latestPrices: Map<Int, PriceQuote> = emptyMap()
        private set

    @Volatile
    var avg1hPrices: Map<Int, PriceQuote> = emptyMap()
        private set

    @Volatile
    var pricesUpdatedAtMs: Long = store.pricesUpdatedAtMs()
        private set

    @Volatile
    var isBusy: Boolean = false
        private set

    @Volatile
    var busyLabel: String = ""
        private set

    init {
        // Hydrate cached GE prices asynchronously on startup
        ioExecutor.execute {
            val rawLatest = store.loadCachedLatestJson()
            val raw1h = store.loadCached1hJson()
            if (rawLatest.isNotEmpty()) {
                val latest = try { LivePriceClient.parseLatest(rawLatest) } catch (_: Exception) { emptyMap() }
                val avg1h = if (raw1h.isNotEmpty()) {
                    try { LivePriceClient.parseAvg1h(raw1h) } catch (_: Exception) { emptyMap() }
                } else emptyMap()
                if (latest.isNotEmpty()) {
                    latestPrices = latest
                    avg1hPrices = avg1h
                    notifyChanged()
                }
            }
        }
    }

    fun addListener(l: Listener) {
        listeners.add(l)
    }

    fun removeListener(l: Listener) {
        listeners.remove(l)
    }

    private fun notifyChanged() {
        mainHandler.post { listeners.forEach { it.onStateChanged() } }
    }

    private fun notifyToast(msg: String) {
        mainHandler.post { listeners.forEach { it.onToast(msg) } }
    }

    fun openSkillTarget(skill: String, targetLevel: Int, goalLabel: String? = null) {
        mainHandler.post {
            listeners.forEach { it.onNavigateToSkill(skill, targetLevel.coerceIn(1, 99), goalLabel) }
        }
    }

    fun updateSettings(transform: (UserSettings) -> UserSettings) {
        settings = transform(settings)
        store.saveSettings(settings)
        notifyChanged()
    }

    fun setSkillLevel(skill: String, level: Int) {
        val clamped = level.coerceIn(if (skill == "Hitpoints") 10 else 1, 99)
        val newXp = LinkedHashMap(profile.xpMap)
        newXp[skill] = OsrsMath.xpForLevel(clamped)
        profile = profile.copy(xpMap = newXp)
        store.saveProfile(profile)
        notifyChanged()
    }

    fun applyPreset(preset: AccountPreset) {
        val xpMap = LinkedHashMap<String, Long>()
        val questReqs = mapOf(
            "Agility" to 70, "Attack" to 50, "Construction" to 70, "Cooking" to 70,
            "Crafting" to 70, "Defence" to 70, "Farming" to 70, "Firemaking" to 75,
            "Fishing" to 62, "Fletching" to 60, "Herblore" to 70, "Hitpoints" to 70,
            "Hunter" to 70, "Magic" to 75, "Mining" to 72, "Prayer" to 70,
            "Ranged" to 70, "Runecraft" to 60, "Sailing" to 50, "Slayer" to 69,
            "Smithing" to 70, "Strength" to 70, "Thieving" to 72, "Woodcutting" to 71
        )
        for (sk in OsrsMath.ALL_SKILLS) {
            val lvl = when (preset) {
                AccountPreset.FRESH -> if (sk == "Hitpoints") 10 else 1
                AccountPreset.MID_50S -> 50
                AccountPreset.QUEST_CAPE -> questReqs[sk] ?: 60
                AccountPreset.BASE_70S -> 70
                AccountPreset.MAX_99S -> 99
            }
            xpMap[sk] = OsrsMath.xpForLevel(lvl)
        }
        profile = profile.copy(
            rsn = if (profile.rsn.isBlank()) preset.label else profile.rsn,
            xpMap = xpMap,
            lastImportedMs = System.currentTimeMillis()
        )
        store.saveProfile(profile)
        notifyChanged()
        notifyToast("Applied preset: ${preset.label}")
    }

    fun importHiscores(rsn: String, mode: GameMode) {
        if (isBusy) return
        setBusy(true, "Fetching Hiscores…")
        ioExecutor.execute {
            try {
                val fetched = HiscoresClient.fetch(rsn, mode)
                profile = fetched
                store.saveProfile(fetched)
                if (mode != GameMode.NORMAL && !settings.ironmanMode) {
                    settings = settings.copy(ironmanMode = true)
                    store.saveSettings(settings)
                }
                notifyToast("Imported ${fetched.rsn} (Total ${fetched.totalLevel}, Cmb ${fetched.combatLevel})")
            } catch (e: Exception) {
                notifyToast(e.message ?: "Failed to fetch Hiscores")
            } finally {
                setBusy(false, "")
            }
        }
    }

    fun refreshLivePrices() {
        if (isBusy) return
        setBusy(true, "Updating GE prices…")
        ioExecutor.execute {
            try {
                val snap = LivePriceClient.fetchLive()
                latestPrices = snap.latest
                avg1hPrices = snap.avg1h
                pricesUpdatedAtMs = snap.fetchedAtMs
                store.saveCachedPrices(snap.rawLatestJson, snap.rawAvg1hJson, snap.fetchedAtMs)
                notifyToast("Updated ${snap.latest.size} live GE prices")
            } catch (e: Exception) {
                notifyToast(e.message ?: "Failed to update GE prices")
            } finally {
                setBusy(false, "")
            }
        }
    }

    fun refreshSkillDataFromGitHub() {
        if (isBusy) return
        setBusy(true, "Updating skill data…")
        ioExecutor.execute {
            try {
                val updated = SkillDataRepository.fetchAndSaveRemote(context)
                dataset = updated
                notifyToast("Updated skill data (${updated.methods.size} methods, ${updated.goals.size} goals)")
            } catch (e: Exception) {
                notifyToast(e.message ?: "Could not fetch skill data from GitHub")
            } finally {
                setBusy(false, "")
            }
        }
    }

    private fun setBusy(busy: Boolean, label: String) {
        isBusy = busy
        busyLabel = label
        notifyChanged()
    }

    fun shutdown() {
        ioExecutor.shutdownNow()
    }
}
