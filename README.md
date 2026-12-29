> [!WARNING]
> **DEPRECATED & MOVED:** This repository has been merged into **[osrs-companion-android](https://github.com/smolkat/osrs-companion-android)** (merged in v1.0.0).
> It is archived and read-only. Please follow active development and downloads in the new repository.

# SkillDex

Ultra-lightweight, zero-runtime-dependency native Kotlin Android companion app for Old School RuneScape (`com.smolkat.skilldex`), focused on fast, cheap, and optimal skill progression across all **24 skills (including Sailing)**.

Part of the `com.smolkat.*` OSRS companion suite alongside `GE Flipper`, `OSRS MoneyMaker`, `BossDex`, and `OSRS Worlds`.

## Highlights

- **Pure Kotlin + Android SDK only**: `minSdk 26`, `targetSdk 35`, `android.useAndroidX=false`. Zero third-party runtime dependencies (no Compose, AndroidX, Retrofit, OkHttp, Gson, or Room).
- **Exact OSRS Math & Live GE Engine**:
  - Levels `1–99` (and virtual `100–126` / `200M` XP) table and exact combat level formula.
  - Live `prices.runescape.wiki/api/v1/osrs/latest` and `/1h` integration with 4 price modes (`Instant`, `Midpoint`, `1h Avg`, `Optimistic`).
  - Exact **2% GE tax** (rounded down, capped at `5,000,000 gp` on items `>= 50 gp`), respecting the Wiki's tax-exempt item list.
  - Skilling outfit bonuses (`+2.5%` XP sets, Raiments `+60%` runes, Zealot's `5%` save), Prayer altar multipliers (`Chaos Altar 50% save`, `Gilded 3.5×`, `Ectofuntus 4×`, `Sunfire wine`), Ironman mode, and per-method speed multipliers (`-25%` to `+25%`).
- **4-Tab Interface**:
  1. **Skills**: 24-skill OSRS grid with custom `Canvas` progress rings, target picker (including one-tap Quest/Diary targets), **Auto Optimal Roadmap** (`Fastest`, `Cheapest`, `Best AFK`, `Time-Valued`), expandable method cards, and copyable **Shopping Lists** (optional `+5%` buffer & 4h GE buy-limit batch counts).
  2. **Profit**: Cross-skill profitable/break-even skilling scanner + dedicated **High Alch Live Finder** (0% GE tax, filtered by buy limit, max price, and min profit/alch).
  3. **Goals**: Synced Quest & Achievement Diary unlock cheat-sheet with **Closest Unlocks (0–3 levels away & boostable now)**, milestone filters, and multi-skill action plans that deep-link straight into the Skills Planner.
  4. **Profile**: Official OSRS Hiscores import (`Normal`, `IM`, `HCIM`, `UIM`, `GIM`), quick presets, owned outfits/altar config, `Time Value (GP/hr)` slider, live GE & GitHub dataset refreshers, dynamic themes (`System`, `Dark`, `AMOLED`, `Light`), and 5 accent palettes (`Gold`, `Emerald`, `Arcane`, `Ember`, `Zamorak`).

## Data Pipeline

Refresh the bundled dataset (`app/src/main/assets/skill_data.json`, stdlib-only Python 3):

```bash
python3 tools/scrape_osrs_wiki.py
```

Current bundled snapshot:
- **24/24 skills** (including Sailing)
- **284 training methods**
- **401 mapped GE items**
- **160 High Alch candidates**
- **150 GE tax-exempt IDs**
- **78 progression goals** (30 major quests + 48 Achievement Diaries)
- **183.2 KB** raw JSON (~**29 KB** deflate-compressed inside APK)

## Build & CI

```bash
./gradlew testDebugUnitTest
./gradlew assembleDebug assembleRelease
```

GitHub Actions workflows included:
- `.github/workflows/build.yml` — runs unit tests, builds debug & R8-shrunk release APKs, prints signing cert fingerprint & SHA-256 checksums, uploads artifacts, updates rolling `latest` pre-release.
- `.github/workflows/release.yml` — builds and publishes versioned releases on `v*` tags.
- `.github/workflows/update-data.yml` — weekly & manual refresh of `app/src/main/assets/skill_data.json`.

Configure these optional repository secrets for consistent in-place signed updates:
- `RELEASE_KEYSTORE_BASE64`
- `RELEASE_KEYSTORE_PASSWORD`
- `RELEASE_KEY_ALIAS`
- `RELEASE_KEY_PASSWORD`
