#!/usr/bin/env python3
"""
OSRS Wiki & GE Price Scraper for SkillDex.

Stdlib-only Python 3 script that pulls:
1. Official GE item mapping, buy limits, High Alch values, and live prices from
   prices.runescape.wiki (/mapping, /latest, /1h).
2. Items exempt from the 2% Grand Exchange tax from oldschool.runescape.wiki.
3. Achievement Diary skill requirements (with boostable flags) and Quest skill
   requirements (merging scraped wiki tables with curated major milestones).
4. Curated & wiki-verified training methods across all 24 OSRS skills
   (including Sailing), resolving every input/output to official item IDs.
5. A live High Alch candidate catalog ranked by liquidity & margin.

Outputs minified JSON to app/src/main/assets/skill_data.json (compressed
automatically inside the Android APK by ZIP deflate).
"""

from __future__ import annotations

import datetime as dt
import html
import json
import os
import re
import sys
import time
import urllib.error
import urllib.parse
import urllib.request
from typing import Any

USER_AGENT = "SkillDex-OSRS-Companion/1.0 (https://github.com/smolkat/skilldex-android)"
WIKI_API = "https://oldschool.runescape.wiki/api.php"
MAPPING_URL = "https://prices.runescape.wiki/api/v1/osrs/mapping"
LATEST_URL = "https://prices.runescape.wiki/api/v1/osrs/latest"
AVG_1H_URL = "https://prices.runescape.wiki/api/v1/osrs/1h"

ROOT_DIR = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
OUT_PATH = os.path.join(ROOT_DIR, "app", "src", "main", "assets", "skill_data.json")

SKILLS = [
    "Attack", "Defence", "Strength", "Hitpoints", "Ranged", "Prayer", "Magic",
    "Cooking", "Woodcutting", "Fletching", "Fishing", "Firemaking", "Crafting",
    "Smithing", "Mining", "Herblore", "Agility", "Thieving", "Slayer", "Farming",
    "Runecraft", "Hunter", "Construction", "Sailing",
]
SKILL_SET = set(SKILLS)


# ---------------------------------------------------------------------------
# HTTP helpers
# ---------------------------------------------------------------------------

def http_get_json(url: str, timeout: int = 25, retries: int = 3) -> Any:
    last_err: Exception | None = None
    for attempt in range(retries):
        try:
            req = urllib.request.Request(
                url,
                headers={"User-Agent": USER_AGENT, "Accept": "application/json"},
            )
            with urllib.request.urlopen(req, timeout=timeout) as resp:
                return json.loads(resp.read().decode("utf-8"))
        except Exception as exc:
            last_err = exc
            if attempt + 1 < retries:
                time.sleep(1.5 * (attempt + 1))
    raise RuntimeError(f"Failed GET {url}: {last_err}")


def wiki_parse_wikitext(title: str) -> str:
    params = urllib.parse.urlencode({
        "action": "query",
        "prop": "revisions",
        "rvprop": "content",
        "rvslots": "main",
        "redirects": "1",
        "titles": title,
        "format": "json",
    })
    data = http_get_json(f"{WIKI_API}?{params}")
    pages = data.get("query", {}).get("pages", {})
    for page in pages.values():
        revs = page.get("revisions", [])
        if revs:
            slots = revs[0].get("slots", {})
            main = slots.get("main", {})
            return main.get("*", "") or main.get("content", "") or ""
    return ""


def wiki_parse_html(title: str) -> str:
    params = urllib.parse.urlencode({
        "action": "parse",
        "page": title,
        "prop": "text",
        "redirects": "1",
        "format": "json",
    })
    data = http_get_json(f"{WIKI_API}?{params}")
    return data.get("parse", {}).get("text", {}).get("*", "") or ""


# ---------------------------------------------------------------------------
# GE tax exempt list scraper
# ---------------------------------------------------------------------------

def scrape_tax_exempt_names() -> set[str]:
    names: set[str] = {
        "Coins", "Old school bond", "Chisel", "Gardening trowel", "Glassblowing pipe",
        "Hammer", "Needle", "Pestle and mortar", "Rake", "Saw", "Secateurs",
        "Seed dibber", "Shears", "Spade", "Watering can",
        "Energy potion(1)", "Energy potion(2)", "Energy potion(3)", "Energy potion(4)",
        "Lobster", "Salmon", "Shrimps", "Trout", "Tuna", "Bass", "Pike", "Herring",
        "Raw salmon", "Raw trout", "Raw lobster", "Raw shrimps", "Raw tuna",
        "Bronze arrow", "Iron arrow", "Steel arrow", "Mithril arrow",
        "Bronze dart", "Iron dart", "Steel dart",
        "Bronze bolt", "Iron bolt", "Steel bolt",
        "Air rune", "Mind rune", "Water rune", "Earth rune", "Fire rune", "Body rune",
        "Oak logs", "Logs", "Willow logs", "Maple logs", "Yew logs",
        "Flax", "Bow string", "Feathers", "Feather", "Pure essence", "Rune essence",
        "Bucket of milk", "Pot of flour", "Egg", "Bread", "Cake", "Chocolate cake",
        "Meat pie", "Jug of wine", "Teleport to house", "Varrock teleport",
        "Lumbridge teleport", "Falador teleport", "Camelot teleport", "Ardougne teleport",
        "Ring of dueling(8)", "Games necklace(8)", "Amulet of glory(4)", "Amulet of glory(6)",
        "Combat bracelet(4)", "Combat bracelet(6)", "Skills necklace(4)", "Skills necklace(6)",
        "Ring of wealth(5)", "Ring of wealth (5)", "Burning amulet(5)", "Necklace of passage(5)",
    }
    try:
        wt = wiki_parse_wikitext("Items exempt from Grand Exchange tax")
        if not wt:
            wt = wiki_parse_wikitext("Grand Exchange tax")
        # Extract [[Item name]] links inside list bullets / tables
        for m in re.finditer(r"\[\[([^|\]]+)(?:\|[^\]]+)?\]\]", wt):
            cand = m.group(1).strip()
            if not cand or ":" in cand or cand.lower().startswith(("grand exchange", "update:", "jagex")):
                continue
            names.add(cand)
        # Also parse {{GEtaxexempt}} or list templates if present
        page_html = wiki_parse_html("Items exempt from Grand Exchange tax")
        for m in re.finditer(r'<a[^>]+title="([^"]+)"[^>]*>', page_html):
            title = html.unescape(m.group(1)).strip()
            if title and ":" not in title and not title.startswith(("Edit ", "Category:")):
                names.add(title)
    except Exception as exc:
        print(f"[warn] Could not scrape GE tax exempt list: {exc}", file=sys.stderr)
    return names


# ---------------------------------------------------------------------------
# Quest & Achievement Diary scrapers
# ---------------------------------------------------------------------------

def clean_html_text(raw: str) -> str:
    txt = re.sub(r"<[^>]+>", " ", raw)
    txt = html.unescape(txt)
    return re.sub(r"\s+", " ", txt).strip()


def scrape_diary_goals() -> list[dict[str, Any]]:
    """Scrapes OSRS Wiki Achievement Diary skill requirements with boostable flags."""
    regions = [
        ("Ardougne", "Ardougne Diary", "Ardougne Cloak"),
        ("Desert", "Desert Diary", "Desert Amulet"),
        ("Falador", "Falador Diary", "Falador Shield"),
        ("Fremennik", "Fremennik Diary", "Fremennik Sea Boots"),
        ("Kandarin", "Kandarin Diary", "Kandarin Headgear"),
        ("Karamja", "Karamja Diary", "Karamja Gloves"),
        ("Kourend & Kebos", "Kourend & Kebos Diary", "Rada's Blessing"),
        ("Lumbridge & Draynor", "Lumbridge & Draynor Diary", "Explorer's Ring"),
        ("Morytania", "Morytania Diary", "Morytania Legs"),
        ("Varrock", "Varrock Diary", "Varrock Armour"),
        ("Western Provinces", "Western Provinces Diary", "Western Banner"),
        ("Wilderness", "Wilderness Diary", "Wilderness Sword"),
    ]
    tiers = ["Easy", "Medium", "Hard", "Elite"]
    parsed_goals: list[dict[str, Any]] = []

    try:
        page_html = wiki_parse_html("Achievement Diary")
        # Look for tables containing skill requirements; parse rows containing region links & tier reqs
        rows = re.findall(r"<tr[^>]*>(.*?)</tr>", page_html, re.S)
        region_tier_reqs: dict[tuple[str, str], dict[str, int]] = {}
        region_tier_noboost: dict[tuple[str, str], set[str]] = {}
        current_region = None
        for row in rows:
            txt = clean_html_text(row)
            for reg_name, _, _ in regions:
                if reg_name.lower() in txt.lower():
                    current_region = reg_name
                    break
            if not current_region:
                continue
            for tier in tiers:
                if re.search(rf"\b{tier}\b", txt):
                    # Try parsing "<Level> <Skill>" patterns inside the row
                    for m in re.finditer(r"(\d{1,2})\s+(" + "|".join(SKILLS) + r")\b", row):
                        lvl = int(m.group(1))
                        sk = m.group(2)
                        if 1 <= lvl <= 99:
                            key = (current_region, tier)
                            prev = region_tier_reqs.setdefault(key, {})
                            if lvl > prev.get(sk, 0):
                                prev[sk] = lvl
                    break
    except Exception as exc:
        print(f"[warn] Diary overview scrape failed ({exc}); using verified baseline.", file=sys.stderr)
        region_tier_reqs = {}

    # Always merge with verified OSRS Diary requirements so all 12 regions x 4 tiers are complete & accurate.
    baseline_diaries: dict[tuple[str, str], tuple[dict[str, int], list[str], list[str]]] = {
        # (region, tier): (skill_reqs, non_boostable_skills, rewards)
        ("Ardougne", "Easy"): ({"Thieving": 5}, [], ["Ardougne cloak 1", "Monastery teleport", "10% pickpocket boost"]),
        ("Ardougne", "Medium"): ({"Agility": 39, "Farming": 31, "Firemaking": 50, "Magic": 51, "Strength": 38, "Thieving": 38}, [], ["Ardougne cloak 2", "3 daily Farm teleports", "Double death runes option"]),
        ("Ardougne", "Hard"): ({"Agility": 56, "Construction": 50, "Cooking": 53, "Farming": 70, "Fletching": 5, "Herblore": 18, "Hunter": 59, "Magic": 66, "Mining": 46, "Ranged": 5, "Runecraft": 65, "Smithing": 68, "Strength": 50, "Thieving": 72}, [], ["Ardougne cloak 3", "5 daily Farm teleports", "Watchtower teleport to centre", "+10% thieving everywhere"]),
        ("Ardougne", "Elite"): ({"Agility": 90, "Cooking": 91, "Crafting": 35, "Farming": 85, "Firemaking": 50, "Fishing": 81, "Fletching": 69, "Magic": 94, "Ranged": 40, "Smithing": 91, "Thieving": 82}, [], ["Ardougne cloak 4", "Unlimited Farm teleports", "84 daily sand", "More marks of grace"]),

        ("Desert", "Easy"): ({"Hunter": 5}, [], ["Desert amulet 1", "10% Pyramid Plunder bonus"]),
        ("Desert", "Medium"): ({"Agility": 30, "Construction": 20, "Crafting": 50, "Firemaking": 45, "Herblore": 36, "Hunter": 47, "Magic": 39, "Mining": 37, "Ranged": 37, "Slayer": 22, "Thieving": 25, "Woodcutting": 35}, [], ["Desert amulet 2", "Nardah teleport 1/day"]),
        ("Desert", "Hard"): ({"Agility": 70, "Attack": 50, "Construction": 50, "Cooking": 53, "Defence": 50, "Fletching": 5, "Magic": 68, "Mining": 60, "Ranged": 50, "Slayer": 65, "Smithing": 68, "Strength": 50, "Thieving": 65, "Woodcutting": 55}, [], ["Desert amulet 3", "Kalphite shortcut hint", "Pollnivneach POH redirect"]),
        ("Desert", "Elite"): ({"Construction": 78, "Cooking": 85, "Fletching": 95, "Herblore": 90, "Magic": 94, "Prayer": 85, "Thieving": 91}, [], ["Desert amulet 4", "Unlimited Nardah Elidinis statuette", "KQ rope stays", "No desert heat"]),

        ("Falador", "Easy"): ({"Agility": 5, "Construction": 16, "Smithing": 13}, [], ["Falador shield 1", "25% prayer restore 1/day"]),
        ("Falador", "Medium"): ({"Agility": 42, "Cooking": 20, "Crafting": 40, "Defence": 20, "Farming": 23, "Firemaking": 49, "Magic": 37, "Mining": 40, "Prayer": 10, "Ranged": 19, "Slayer": 32, "Strength": 37, "Thieving": 40, "Woodcutting": 30}, [], ["Falador shield 2", "50% prayer restore 1/day", "10% Falador herb XP"]),
        ("Falador", "Hard"): ({"Agility": 59, "Crafting": 31, "Defence": 50, "Farming": 23, "Fishing": 53, "Herblore": 52, "Mining": 60, "Prayer": 70, "Runecraft": 56, "Slayer": 72, "Thieving": 58, "Woodcutting": 71}, [], ["Falador shield 3", "Giant Mole locator", "100% prayer restore 1/day"]),
        ("Falador", "Elite"): ({"Agility": 80, "Farming": 91, "Herblore": 81, "Mining": 75, "Runecraft": 88, "Thieving": 13, "Woodcutting": 75}, [], ["Falador shield 4", "100% prayer restore 2/day", "Higher tree patch disease resistance"]),

        ("Fremennik", "Easy"): ({"Crafting": 23, "Firemaking": 15, "Hunter": 11, "Mining": 20, "Woodcutting": 15}, [], ["Fremennik sea boots 1", "Peer the Seer bank"]),
        ("Fremennik", "Medium"): ({"Agility": 35, "Construction": 37, "Defence": 30, "Fishing": 45, "Hunter": 35, "Mining": 40, "Slayer": 47, "Smithing": 50, "Thieving": 42, "Woodcutting": 56}, [], ["Fremennik sea boots 2", "1 daily Rellekka teleport"]),
        ("Fremennik", "Hard"): ({"Agility": 70, "Construction": 20, "Crafting": 61, "Defence": 50, "Firemaking": 49, "Fishing": 62, "Fletching": 60, "Herblore": 66, "Hunter": 55, "Magic": 72, "Mining": 70, "Smithing": 60, "Thieving": 75, "Woodcutting": 56}, [], ["Fremennik sea boots 3", "Noted Dagannoth bones", "Lunar Isle bank no seal"]),
        ("Fremennik", "Elite"): ({"Agility": 80, "Crafting": 80, "Hitpoints": 70, "Ranged": 70, "Runecraft": 82, "Slayer": 83, "Strength": 70}, [], ["Fremennik sea boots 4", "Unlimited Rellekka tele", "Noted DKs bones"]),

        ("Kandarin", "Easy"): ({"Agility": 20, "Farming": 13, "Fishing": 16}, [], ["Kandarin headgear 1", "Extra logs near Coal Trucks"]),
        ("Kandarin", "Medium"): ({"Agility": 36, "Cooking": 43, "Farming": 26, "Firemaking": 65, "Fishing": 46, "Fletching": 50, "Herblore": 48, "Magic": 45, "Mining": 30, "Ranged": 40, "Strength": 22, "Thieving": 47}, [], ["Kandarin headgear 2", "10% Catherby herb yield", "+10% marks Seers'"]),
        ("Kandarin", "Hard"): ({"Agility": 60, "Construction": 50, "Defence": 70, "Firemaking": 65, "Fishing": 70, "Fletching": 70, "Magic": 56, "Prayer": 70, "Smithing": 75, "Strength": 50, "Thieving": 53, "Woodcutting": 60}, [], ["Kandarin headgear 3", "Seers' Village bank teleport", "Piety unlocked", "10% extra bolt procs"]),
        ("Kandarin", "Elite"): ({"Agility": 60, "Cooking": 80, "Crafting": 85, "Farming": 79, "Firemaking": 85, "Fishing": 76, "Herblore": 86, "Magic": 87, "Smithing": 90}, [], ["Kandarin headgear 4", "Unlimited Sherlock tele", "15% Catherby herb yield"]),

        ("Karamja", "Easy"): ({"Agility": 15, "Mining": 40}, [], ["Karamja gloves 1", "Cheap Brimhaven/Shilo travel"]),
        ("Karamja", "Medium"): ({"Agility": 12, "Cooking": 16, "Farming": 27, "Fishing": 65, "Hunter": 41, "Mining": 40, "Woodcutting": 50}, [], ["Karamja gloves 2", "10% Brimhaven Agility XP"]),
        ("Karamja", "Hard"): ({"Agility": 53, "Cooking": 30, "Magic": 59, "Mining": 52, "Ranged": 42, "Runecraft": 44, "Slayer": 50, "Smithing": 40, "Strength": 50, "Thieving": 50, "Woodcutting": 34}, [], ["Karamja gloves 3", "Underground Shilo gem mine", "Duradel teleport"]),
        ("Karamja", "Elite"): ({"Farming": 72, "Herblore": 87, "Runecraft": 91}, [], ["Karamja gloves 4", "1 daily Fight Cave/Inferno free revive", "Noted metal dragon bars"]),

        ("Kourend & Kebos", "Easy"): ({"Construction": 25, "Fishing": 20, "Herblore": 12, "Mining": 15, "Thieving": 25}, [], ["Rada's blessing 1", "2% double fish chance"]),
        ("Kourend & Kebos", "Medium"): ({"Agility": 49, "Crafting": 30, "Farming": 45, "Firemaking": 50, "Fishing": 43, "Hunter": 53, "Mining": 42, "Woodcutting": 50}, [], ["Rada's blessing 2", "4% double fish", "3 daily Woodland tele"]),
        ("Kourend & Kebos", "Hard"): ({"Agility": 49, "Farming": 74, "Magic": 66, "Mining": 65, "Slayer": 62, "Smithing": 70, "Thieving": 49, "Woodcutting": 60}, [], ["Rada's blessing 3", "Ash Sanctifier full XP", "3 daily Mount Karuulm tele"]),
        ("Kourend & Kebos", "Elite"): ({"Cooking": 84, "Crafting": 38, "Farming": 85, "Fishing": 82, "Fletching": 40, "Herblore": 78, "Magic": 90, "Mining": 38, "Runecraft": 77, "Slayer": 95, "Woodcutting": 90}, [], ["Rada's blessing 4", "Unlimited Karuulm/Woodland tele", "8% double fish", "+10% blood runes"]),

        ("Lumbridge & Draynor", "Easy"): ({"Agility": 10, "Firemaking": 15, "Fishing": 15, "Mining": 15, "Runecraft": 5, "Slayer": 7, "Woodcutting": 15}, [], ["Explorer's ring 1", "30 free Low Alchs/day"]),
        ("Lumbridge & Draynor", "Medium"): ({"Agility": 20, "Crafting": 38, "Fishing": 30, "Hunter": 50, "Magic": 31, "Runecraft": 23, "Smithing": 36, "Thieving": 38, "Woodcutting": 30}, [], ["Explorer's ring 2", "3 daily Cabbage patch tele"]),
        ("Lumbridge & Draynor", "Hard"): ({"Agility": 46, "Crafting": 70, "Farming": 63, "Firemaking": 65, "Magic": 60, "Prayer": 52, "Runecraft": 59, "Woodcutting": 57}, [], ["Explorer's ring 3", "30 free High Alchs/day", "Unlimited Cabbage tele"]),
        ("Lumbridge & Draynor", "Elite"): ({"Agility": 70, "Cooking": 70, "Crafting": 70, "Farming": 70, "Firemaking": 75, "Fishing": 62, "Herblore": 70, "Hunter": 70, "Magic": 75, "Mining": 70, "Runecraft": 76, "Smithing": 88, "Strength": 70, "Thieving": 78, "Woodcutting": 75}, [], ["Explorer's ring 4", "Fairy rings WITHOUT staff!", "+1 Slayer block slot"]),

        ("Morytania", "Easy"): ({"Cooking": 12, "Crafting": 15, "Farming": 23, "Slayer": 15}, [], ["Morytania legs 1", "50% more Slime/Ecto tokens"]),
        ("Morytania", "Medium"): ({"Agility": 42, "Cooking": 40, "Fishing": 50, "Herblore": 22, "Hunter": 29, "Slayer": 42, "Smithing": 50, "Woodcutting": 45}, [], ["Morytania legs 2", "5 daily Slime Pit tele", "Robin daily bones"]),
        ("Morytania", "Hard"): ({"Agility": 71, "Construction": 50, "Defence": 70, "Farming": 53, "Firemaking": 50, "Magic": 66, "Mining": 55, "Prayer": 70, "Slayer": 58, "Smithing": 50, "Woodcutting": 50}, [], ["Morytania legs 3", "+50% Barrows runes!", "Bonecrusher full XP option", "Unlimited Burgh de Rott tele"]),
        ("Morytania", "Elite"): ({"Attack": 70, "Crafting": 84, "Defence": 70, "Firemaking": 80, "Fishing": 96, "Herblore": 22, "Magic": 83, "Ranged": 70, "Slayer": 85, "Strength": 76}, [], ["Morytania legs 4", "Full bonecrusher XP", "Extra herb/barrows perks"]),

        ("Varrock", "Easy"): ({"Agility": 13, "Crafting": 8, "Fishing": 20, "Mining": 15, "Runecraft": 9, "Thieving": 5}, [], ["Varrock armour 1", "15 daily battlestaves"]),
        ("Varrock", "Medium"): ({"Agility": 30, "Crafting": 36, "Farming": 30, "Firemaking": 40, "Herblore": 10, "Magic": 49, "Thieving": 25}, [], ["Varrock armour 2", "GE Varrock teleport option", "30 daily battlestaves"]),
        ("Varrock", "Hard"): ({"Agility": 51, "Construction": 50, "Crafting": 36, "Farming": 68, "Firemaking": 60, "Herblore": 52, "Hunter": 66, "Magic": 54, "Prayer": 52, "Ranged": 40, "Smithing": 68, "Thieving": 53, "Woodcutting": 60}, [], ["Varrock armour 3", "60 daily battlestaves", "Double ore up to adamant"]),
        ("Varrock", "Elite"): ({"Cooking": 95, "Crafting": 81, "Fletching": 81, "Herblore": 90, "Magic": 86, "Runecraft": 78, "Smithing": 89}, [], ["Varrock armour 4", "120 daily battlestaves!", "Acts as Prospector top"]),

        ("Western Provinces", "Easy"): ({"Fletching": 20, "Hunter": 9, "Mining": 15, "Ranged": 30}, [], ["Western banner 1", "Extra chompy chance"]),
        ("Western Provinces", "Medium"): ({"Agility": 37, "Cooking": 42, "Firemaking": 35, "Fishing": 46, "Fletching": 5, "Hunter": 31, "Mining": 40, "Woodcutting": 35}, [], ["Western banner 2", "Crystal saw note", "1 daily Piscatoris tele"]),
        ("Western Provinces", "Hard"): ({"Agility": 56, "Construction": 65, "Cooking": 70, "Farming": 68, "Firemaking": 50, "Fishing": 62, "Fletching": 5, "Hunter": 69, "Magic": 64, "Mining": 70, "Ranged": 70, "Thieving": 75, "Woodcutting": 50}, [], ["Western banner 3", "Elite Void Knight armor!", "Private red chin hunting ground"]),
        ("Western Provinces", "Elite"): ({"Agility": 85, "Attack": 42, "Defence": 42, "Farming": 75, "Fletching": 85, "Hitpoints": 42, "Magic": 42, "Prayer": 22, "Ranged": 42, "Slayer": 93, "Strength": 42, "Thieving": 85}, [], ["Western banner 4", "Unlimited Piscatoris tele", "Free Zulrah revive 1/day"]),

        ("Wilderness", "Easy"): ({"Agility": 15, "Magic": 21, "Mining": 15}, [], ["Wilderness sword 1", "Free web slash"]),
        ("Wilderness", "Medium"): ({"Agility": 60, "Magic": 60, "Mining": 55, "Slayer": 50, "Strength": 60, "Woodcutting": 61}, [], ["Wilderness sword 2", "20% faster resource area"]),
        ("Wilderness", "Hard"): ({"Agility": 64, "Cooking": 53, "Fishing": 53, "Hunter": 67, "Magic": 66, "Mining": 45, "Slayer": 68, "Smithing": 75}, [], ["Wilderness sword 3", "50% shortcut & obelisk control"]),
        ("Wilderness", "Elite"): ({"Agility": 60, "Cooking": 90, "Firemaking": 75, "Fishing": 85, "Magic": 96, "Mining": 85, "Slayer": 83, "Smithing": 90, "Strength": 60, "Thieving": 84, "Woodcutting": 75}, [], ["Wilderness sword 4", "Noted Wilderness dragon bones", "Free Resource Area entry"]),
    }

    for (region, tier), (reqs, non_boost, rewards) in baseline_diaries.items():
        merged = dict(reqs)
        for sk, lv in region_tier_reqs.get((region, tier), {}).items():
            if sk in SKILL_SET and lv > merged.get(sk, 0) and lv <= 99:
                merged[sk] = lv
        milestone = "Hard Diaries" if tier == "Hard" else ("Elite Diaries" if tier == "Elite" else "")
        parsed_goals.append({
            "id": f"diary_{re.sub(r'[^a-z0-9]+', '_', region.lower()).strip('_')}_{tier.lower()}",
            "name": f"{region} ({tier})",
            "type": "diary",
            "tier": tier,
            "qp": 0,
            "reqs": dict(sorted(merged.items())),
            "nonBoost": non_boost,
            "rewards": rewards,
            "milestone": milestone,
            "wiki": f"https://oldschool.runescape.wiki/w/{urllib.parse.quote(region.replace(' ', '_') + '_Diary')}",
        })
    return parsed_goals


def curated_quest_goals() -> list[dict[str, Any]]:
    """Major OSRS progression quests with accurate skill reqs, boostability, QP & unlocks."""
    quests = [
        ("Recipe for Disaster (Barrows Gloves)", "Grandmaster", 10,
         {"Agility": 50, "Cooking": 70, "Crafting": 40, "Defence": 40, "Firemaking": 50, "Fishing": 53, "Fletching": 10, "Herblore": 25, "Magic": 59, "Mining": 50, "Ranged": 40, "Smithing": 40, "Thieving": 53, "Woodcutting": 36},
         ["Cooking"], ["Barrows Gloves", "Culinaromancer's Chest", "Bis mid-game gloves"], "Barrows Gloves", "Recipe_for_Disaster"),
        ("Fairytale II - Cure a Queen", "Experienced", 2,
         {"Farming": 49, "Herblore": 57, "Thieving": 40},
         [], ["Fairy Rings (start only, 0 reqs to unlock!)"], "Fairy Rings", "Fairytale_II_-_Cure_a_Queen"),
        ("King's Ransom", "Experienced", 1,
         {"Defence": 65, "Magic": 45, "Mining": 50, "Prayer": 70},
         ["Defence", "Magic", "Prayer"], ["Piety", "Chivalry", "Knight Waves Training"], "Piety", "King%27s_Ransom"),
        ("A Kingdom Divided", "Experienced", 2,
         {"Agility": 54, "Thieving": 52, "Woodcutting": 52, "Herblore": 50, "Mining": 42, "Crafting": 38, "Magic": 35},
         [], ["Thralls", "Death Charge", "Shadow Veil", "Book of the Dead"], "Thralls", "A_Kingdom_Divided"),
        ("Song of the Elves", "Grandmaster", 4,
         {"Agility": 70, "Construction": 70, "Farming": 70, "Herblore": 70, "Hunter": 70, "Mining": 70, "Smithing": 70, "Woodcutting": 70},
         ["Agility", "Construction", "Farming", "Herblore", "Hunter", "Mining", "Smithing", "Woodcutting"],
         ["Prifddinas", "Corrupted Gauntlet", "Zalcano", "Crystal Bow/Blade"], "SotE", "Song_of_the_Elves"),
        ("Dragon Slayer II", "Grandmaster", 5,
         {"Magic": 75, "Smithing": 70, "Mining": 68, "Crafting": 62, "Agility": 60, "Thieving": 60, "Construction": 50, "Hitpoints": 50},
         ["Magic", "Smithing", "Mining", "Crafting", "Agility", "Thieving", "Construction", "Hitpoints"],
         ["Vorkath", "Ava's Assembler", "Mythical Cape", "Wrath Altar"], "DS2", "Dragon_Slayer_II"),
        ("Desert Treasure II", "Grandmaster", 5,
         {"Firemaking": 75, "Magic": 75, "Thieving": 70, "Herblore": 62, "Runecraft": 60, "Construction": 60},
         ["Firemaking", "Magic", "Thieving", "Herblore", "Runecraft", "Construction"],
         ["Vardorvis", "Leviathan", "Whisperer", "Duke Sucellus", "Ring of Shadows"], "DT2", "Desert_Treasure_II_-_The_Fallen_Empire"),
        ("Monkey Madness II", "Grandmaster", 4,
         {"Slayer": 69, "Crafting": 70, "Hunter": 60, "Agility": 55, "Thieving": 55, "Firemaking": 60},
         ["Slayer", "Crafting", "Hunter", "Agility", "Thieving", "Firemaking"],
         ["Demonic Gorillas", "Royal Seed Pod", "Heavy Ballista", "MM2 Barrage/Chin Tunnels"], "MM2", "Monkey_Madness_II"),
        ("While Guthix Sleeps", "Grandmaster", 5,
         {"Thieving": 72, "Magic": 67, "Agility": 66, "Farming": 65, "Herblore": 65, "Hunter": 62},
         ["Thieving", "Magic", "Agility", "Farming", "Herblore", "Hunter"],
         ["Tormented Demons", "Synapse weapons", "Burning Claws", "400K XP lamps"], "WGS", "While_Guthix_Sleeps"),
        ("Sins of the Father", "Master", 2,
         {"Woodcutting": 62, "Fletching": 60, "Crafting": 56, "Agility": 52, "Attack": 50, "Slayer": 50, "Magic": 49},
         ["Woodcutting", "Fletching", "Crafting", "Agility", "Attack", "Slayer", "Magic"],
         ["Darkmeyer", "Hallowed Sepulchre", "Vyrewatch Sentinels", "Daeyalt Essence"], "SotF", "Sins_of_the_Father"),
        ("Secrets of the North", "Master", 2,
         {"Agility": 69, "Thieving": 64, "Hunter": 56},
         ["Agility", "Thieving", "Hunter"],
         ["Phantom Muspah", "Venator Bow", "Ancient Sceptre"], "SotN", "Secrets_of_the_North"),
        ("Beneath Cursed Sands", "Master", 2,
         {"Agility": 62, "Crafting": 55, "Firemaking": 55},
         ["Agility", "Crafting", "Firemaking"],
         ["Tombs of Amascut", "Keris Partisan", "Menaphos access"], "ToA", "Beneath_Cursed_Sands"),
        ("The Fremennik Exiles", "Master", 2,
         {"Crafting": 65, "Slayer": 60, "Smithing": 60, "Fishing": 60, "Runecraft": 55},
         ["Crafting", "Slayer", "Smithing", "Fishing", "Runecraft"],
         ["Basilisk Knights", "Neitiznot Faceguard", "Lunar Isle perks"], "Exiles", "The_Fremennik_Exiles"),
        ("Desert Treasure I", "Master", 3,
         {"Thieving": 53, "Firemaking": 50, "Slayer": 10, "Magic": 50},
         ["Thieving", "Firemaking"],
         ["Ancient Magicks", "Ice Burst/Barrage", "Barrage Slayer"], "DT1", "Desert_Treasure_I"),
        ("Lunar Diplomacy", "Experienced", 2,
         {"Crafting": 61, "Defence": 40, "Firemaking": 49, "Magic": 65, "Mining": 60, "Woodcutting": 55},
         ["Crafting", "Defence", "Firemaking", "Magic", "Mining", "Woodcutting"],
         ["Lunar Spellbook", "NPC Contact", "Plank Make", "String Jewellery", "Vengeance"], "Lunar", "Lunar_Diplomacy"),
        ("Dream Mentor", "Master", 2,
         {"Magic": 65},
         [],
         ["String Jewellery", "Plank Make", "Humidify", "Spellbook Swap"], "Lunar", "Dream_Mentor"),
        ("Mourning's End Part II", "Master", 2,
         {"Agility": 56, "Thieving": 50, "Ranged": 60},
         [],
         ["Death Altar", "Prerequisite for SotE"], "SotE", "Mourning%27s_End_Part_II"),
        ("Swan Song", "Master", 2,
         {"Magic": 66, "Cooking": 62, "Fishing": 62, "Smithing": 45, "Firemaking": 42, "Crafting": 40},
         [],
         ["Monkfish", "Piscatoris Fishing Colony"], "", "Swan_Song"),
        ("Bone Voyage", "Intermediate", 1,
         {},
         [],
         ["Fossil Island", "Birdhouses", "Ammonite Crabs", "Herbiboar", "Giant Seaweed"], "", "Bone_Voyage"),
        ("Perilous Moons", "Master", 2,
         {"Slayer": 48, "Hunter": 20, "Fishing": 20, "Runecraft": 20, "Construction": 10},
         [],
         ["Moons of Peril", "Sulphur Naguas (free melee XP!)", "Varlamore dungeon"], "", "Perilous_Moons"),
        ("Making Friends with My Arm", "Master", 2,
         {"Firemaking": 66, "Mining": 72, "Construction": 35, "Agility": 68},
         [],
         ["Weiss Herb Patch (disease-free!)", "Basalt teleports"], "", "Making_Friends_with_My_Arm"),
        ("A Night at the Theatre", "Master", 2,
         {},
         [],
         ["Theatre of Blood", "Sanguine/Justiciar access"], "", "A_Night_at_the_Theatre"),
        ("Dragon Slayer I", "Experienced", 2,
         {},
         [],
         ["Rune Platebody", "Green D'hide body", "F2P Capstone"], "F2P", "Dragon_Slayer_I"),
        ("Legend's Quest", "Master", 4,
         {"Agility": 50, "Crafting": 50, "Herblore": 45, "Magic": 56, "Mining": 52, "Prayer": 42, "Smithing": 50, "Strength": 50, "Thieving": 50, "Woodcutting": 50},
         ["Agility", "Crafting", "Herblore", "Magic", "Mining", "Prayer", "Smithing", "Strength", "Thieving", "Woodcutting"],
         ["Legends' Guild", "Required for RFD/DS2"], "DS2", "Legends%27_Quest"),
        ("The Curse of Arrav", "Master", 2,
         {"Mining": 64, "Ranged": 62, "Thieving": 62, "Agility": 61, "Strength": 58, "Slayer": 37},
         ["Mining", "Ranged", "Thieving", "Agility", "Strength", "Slayer"],
         ["Mahjarrat progression", "New Zemouregal access"], "", "The_Curse_of_Arrav"),
        ("Temple of the Eye", "Novice", 1,
         {"Runecraft": 10},
         [],
         ["Guardians of the Rift", "27 RC instant boost from 10!"], "", "Temple_of_the_Eye"),
        ("Sleeping Giants", "Intermediate", 1,
         {"Smithing": 15},
         [],
         ["Giants' Foundry", "Double Ammo Mould"], "", "Sleeping_Giants"),
        ("Daddy's Home", "Novice", 0,
         {},
         [],
         ["Mahogany Homes", "Quick early Construction XP"], "", "Daddy%27s_Home"),
        ("The Giant Dwarf", "Intermediate", 2,
         {"Crafting": 12, "Firemaking": 16, "Magic": 33, "Thieving": 14},
         [],
         ["Blast Furnace", "Keldagrim"], "", "The_Giant_Dwarf"),
        ("Waterfall Quest", "Intermediate", 1,
         {},
         [],
         ["13,750 Attack + 13,750 Strength XP (instant lvl 30s!)"], "", "Waterfall_Quest"),
    ]
    out: list[dict[str, Any]] = []
    for name, diff, qp, reqs, non_boost, rewards, milestone, wiki_slug in quests:
        out.append({
            "id": "quest_" + re.sub(r"[^a-z0-9]+", "_", name.lower()).strip("_"),
            "name": name,
            "type": "quest",
            "tier": diff,
            "qp": qp,
            "reqs": dict(sorted(reqs.items())),
            "nonBoost": non_boost,
            "rewards": rewards,
            "milestone": milestone,
            "wiki": f"https://oldschool.runescape.wiki/w/{wiki_slug}",
        })
    return out


# ---------------------------------------------------------------------------
# Skill training method catalog (all 24 skills, exact XP/action & item flows)
# ---------------------------------------------------------------------------

def m(
    mid: str,
    skill: str,
    name: str,
    min_lvl: int,
    max_lvl: int,
    xp: float,
    aph: float,
    inputs: list[tuple[str, float]] | None = None,
    outputs: list[tuple[str, float]] | None = None,
    effort: str = "Moderate",
    f2p: bool = False,
    im: bool = True,
    boost: bool = True,
    quests: list[str] | None = None,
    diaries: list[str] | None = None,
    items: list[str] | None = None,
    outfit: str = "",
    altar: str = "",
    cat: str = "training",
    notes: str = "",
    wiki: str = "",
    curve: list[list[int]] | None = None,
) -> dict[str, Any]:
    return {
        "id": mid,
        "skill": skill,
        "name": name,
        "minLevel": min_lvl,
        "maxLevel": max_lvl,
        "xp": round(xp, 2),
        "aph": round(aph, 1),
        "xph": int(round(xp * aph)),
        "curve": curve or [],
        "raw_inputs": inputs or [],
        "raw_outputs": outputs or [],
        "effort": effort,
        "f2p": f2p,
        "im": im,
        "boost": boost,
        "quests": quests or [],
        "diaries": diaries or [],
        "items": items or [],
        "outfit": outfit,
        "altar": altar,
        "cat": cat,
        "notes": notes,
        "wiki": wiki or f"https://oldschool.runescape.wiki/w/{'Free-to-play' if f2p else 'Pay-to-play'}_{skill}_training",
    }


def build_raw_methods() -> list[dict[str, Any]]:
    methods: list[dict[str, Any]] = []
    add = methods.append

    # ======================= PRAYER =======================
    pray_w = "https://oldschool.runescape.wiki/w/Pay-to-play_Prayer_training"
    for slug, label, xp_base, item_name, aph, f2p_ok, note in [
        ("bones", "Bones (Altar)", 4.5, "Bones", 1800, True, "Basic bones; burying in F2P or altar in P2P."),
        ("big_bones", "Big bones (Altar)", 15.0, "Big bones", 1800, True, "Classic budget bones; strong F2P or Chaos Altar."),
        ("babydragon_bones", "Babydragon bones (Altar)", 30.0, "Babydragon bones", 1800, False, "Mid-budget altar bones."),
        ("wyrm_bones", "Wyrm bones (Altar)", 50.0, "Wyrm bones", 1800, False, "Usually cheapest GP/XP altar bones."),
        ("dragon_bones", "Dragon bones (Altar)", 72.0, "Dragon bones", 1800, False, "Gold standard Prayer training at Gilded/Chaos Altar."),
        ("lava_dragon_bones", "Lava dragon bones (Altar)", 85.0, "Lava dragon bones", 1800, False, "Slightly faster than Dragon bones."),
        ("drake_bones", "Drake bones (Altar)", 80.0, "Drake bones", 1800, False, "Strong GP/XP balance when priced near Dragon bones."),
        ("dagannoth_bones", "Dagannoth bones (Altar)", 125.0, "Dagannoth bones", 1800, False, "High XP/hr altar offering."),
        ("hydra_bones", "Hydra bones (Altar)", 110.0, "Hydra bones", 1800, False, "Very fast Prayer XP/hr."),
        ("superior_dragon_bones", "Superior dragon bones (Altar)", 150.0, "Superior dragon bones", 1800, False, "Fastest bone XP/hr in OSRS (70 Prayer req)."),
    ]:
        min_lv = 70 if slug == "superior_dragon_bones" else 1
        add(m(
            f"pray_{slug}", "Prayer", label, min_lv, 99,
            xp=xp_base, aph=aph,
            inputs=[(item_name, 1)],
            effort="Low", f2p=f2p_ok, im=True, boost=False,
            outfit="prayer", altar="bone", cat="altar",
            notes=f"{note} Use Altar selector (Chaos Altar 700% eff., Gilded 350%, Ecto 400%).",
            wiki=pray_w,
        ))
    # Blessed Bone Shards (Varlamore Libation Bowl)
    add(m("pray_bone_shards", "Prayer", "Blessed bone shards (Libation Bowl)", 30, 99,
          xp=5.0, aph=12000,
          inputs=[],
          effort="AFK", f2p=False, im=True, boost=False,
          quests=["Children of the Sun"], outfit="prayer", altar="shards", cat="altar",
          notes="Safe alternative to Chaos Altar! Base 5 XP/shard (6 XP/shard w/ Sunfire wine). Farm shards via Calcified rocks or breaking blessed bones.", wiki=pray_w))
    # Arceuus Ensouled Heads
    for slug, label, lv, xp, head_name, rune_cost in [
        ("ensouled_chaos_druid", "Ensouled chaos druid head", 1, 584.0, "Ensouled chaos druid head", [("Body rune", 4), ("Nature rune", 2)]),
        ("ensouled_giant", "Ensouled giant head", 1, 650.0, "Ensouled giant head", [("Body rune", 4), ("Nature rune", 2)]),
        ("ensouled_bloodveld", "Ensouled bloodveld head", 1, 1040.0, "Ensouled bloodveld head", [("Blood rune", 1), ("Nature rune", 3), ("Body rune", 4)]),
        ("ensouled_kalphite", "Ensouled kalphite head", 1, 884.0, "Ensouled kalphite head", [("Blood rune", 1), ("Nature rune", 3), ("Body rune", 4)]),
        ("ensouled_tzhaar", "Ensouled TzHaar head", 1, 1104.0, "Ensouled TzHaar head", [("Soul rune", 2), ("Blood rune", 2), ("Nature rune", 3)]),
        ("ensouled_abyssal", "Ensouled abyssal head", 1, 1300.0, "Ensouled abyssal head", [("Soul rune", 4), ("Blood rune", 2), ("Nature rune", 4)]),
        ("ensouled_dragon", "Ensouled dragon head", 1, 1560.0, "Ensouled dragon head", [("Soul rune", 4), ("Blood rune", 2), ("Nature rune", 4)]),
    ]:
        add(m(f"pray_{slug}", "Prayer", label, lv, 99, xp=xp, aph=240,
              inputs=[(head_name, 1)] + rune_cost,
              effort="Low", f2p=False, im=True, boost=False,
              quests=["A Kingdom Divided"], items=["Arceuus spellbook"], cat="reanimation",
              notes="Super cheap GP/XP + Magic & combat XP; safe from PKers.", wiki=pray_w))

    # ======================= HERBLORE =======================
    herb_w = "https://oldschool.runescape.wiki/w/Pay-to-play_Herblore_training"
    # Grimy herb cleaning
    for slug, grimy, clean, lv, xp in [
        ("guam", "Grimy guam leaf", "Guam leaf", 3, 2.5),
        ("marrentill", "Grimy marrentill", "Marrentill", 5, 3.8),
        ("tarromin", "Grimy tarromin", "Tarromin", 11, 5.0),
        ("harralander", "Grimy harralander", "Harralander", 20, 6.3),
        ("ranarr", "Grimy ranarr weed", "Ranarr weed", 25, 7.5),
        ("toadflax", "Grimy toadflax", "Toadflax", 30, 8.0),
        ("irit", "Grimy irit leaf", "Irit leaf", 40, 8.8),
        ("avantoe", "Grimy avantoe", "Avantoe", 48, 10.0),
        ("kwuarm", "Grimy kwuarm", "Kwuarm", 54, 11.3),
        ("snapdragon", "Grimy snapdragon", "Snapdragon", 59, 11.8),
        ("cadantine", "Grimy cadantine", "Cadantine", 65, 12.5),
        ("lantadyme", "Grimy lantadyme", "Lantadyme", 67, 13.1),
        ("dwarf_weed", "Grimy dwarf weed", "Dwarf weed", 70, 13.8),
        ("torstol", "Grimy torstol", "Torstol", 75, 15.0),
    ]:
        add(m(f"herb_clean_{slug}", "Herblore", f"Clean {grimy.replace('Grimy ', '')}", lv, 99,
              xp=xp, aph=2700, inputs=[(grimy, 1)], outputs=[(clean, 1)],
              effort="Moderate", f2p=False, im=True, boost=True, cat="processing",
              notes="Often profitable bankstanding XP! Degrime spell gives 2× speed.", wiki=herb_w))
    # Unfinished potions (profit finder!)
    for slug, herb, unf, lv in [
        ("ranarr", "Ranarr weed", "Ranarr potion (unf)", 30),
        ("toadflax", "Toadflax", "Toadflax potion (unf)", 34),
        ("irit", "Irit leaf", "Irit potion (unf)", 45),
        ("avantoe", "Avantoe", "Avantoe potion (unf)", 50),
        ("kwuarm", "Kwuarm", "Kwuarm potion (unf)", 55),
        ("snapdragon", "Snapdragon", "Snapdragon potion (unf)", 63),
        ("cadantine", "Cadantine", "Cadantine potion (unf)", 66),
        ("lantadyme", "Lantadyme", "Lantadyme potion (unf)", 69),
        ("dwarf_weed", "Dwarf weed", "Dwarf weed potion (unf)", 72),
        ("torstol", "Torstol", "Torstol potion (unf)", 78),
    ]:
        add(m(f"herb_unf_{slug}", "Herblore", f"Make {unf}", lv, 99,
              xp=0.1, aph=2400,
              inputs=[(herb, 1), ("Vial of water", 1)], outputs=[(unf, 1)],
              effort="Low", f2p=False, im=True, boost=True, cat="profit",
              notes="Zero-XP (token 0.1) pure profit processing; skip with Zahur (Desert Hard).", wiki=herb_w))
    # Finished potions
    for slug, label, lv, xp, unf, sec, out_pot, aph in [
        ("attack", "Attack potion(3)", 3, 25.0, "Guam potion (unf)", "Eye of newt", "Attack potion(3)", 2300),
        ("strength", "Strength potion(3)", 12, 50.0, "Tarromin potion (unf)", "Limpwurt root", "Strength potion(3)", 2300),
        ("serum207", "Serum 207 (3)", 15, 50.0, "Tarromin potion (unf)", "Ashes", "Serum 207 (3)", 2300),
        ("energy", "Energy potion(3)", 26, 67.5, "Harralander potion (unf)", "Chocolate dust", "Energy potion(3)", 2300),
        ("prayer", "Prayer potion(3)", 38, 87.5, "Ranarr potion (unf)", "Snape grass", "Prayer potion(3)", 2300),
        ("super_attack", "Super attack(3)", 45, 100.0, "Irit potion (unf)", "Eye of newt", "Super attack(3)", 2300),
        ("super_energy", "Super energy(3)", 52, 117.5, "Avantoe potion (unf)", "Mort myre fungus", "Super energy(3)", 2300),
        ("super_strength", "Super strength(3)", 55, 125.0, "Kwuarm potion (unf)", "Limpwurt root", "Super strength(3)", 2300),
        ("super_restore", "Super restore(3)", 63, 142.5, "Snapdragon potion (unf)", "Red spiders' eggs", "Super restore(3)", 2300),
        ("super_defence", "Super defence(3)", 66, 150.0, "Cadantine potion (unf)", "White berries", "Super defence(3)", 2300),
        ("ranging", "Ranging potion(3)", 72, 162.5, "Dwarf weed potion (unf)", "Wine of zamorak", "Ranging potion(3)", 2300),
        ("magic", "Magic potion(3)", 76, 172.5, "Lantadyme potion (unf)", "Potato cactus", "Magic potion(3)", 2300),
        ("stamina", "Stamina potion(4)", 77, 102.0, "Super energy(4)", "Amylase crystal", "Stamina potion(4)", 2500),
        ("saradomin_brew", "Saradomin brew(3)", 81, 180.0, "Toadflax potion (unf)", "Crushed nest", "Saradomin brew(3)", 2300),
        ("anti_venom_plus", "Anti-venom+(4)", 94, 125.0, "Anti-venom(4)", "Torstol", "Anti-venom+(4)", 2400),
    ]:
        sec_qty = 4 if slug == "stamina" else 1
        add(m(f"herb_pot_{slug}", "Herblore", label, lv, 99,
              xp=xp, aph=aph, inputs=[(unf, 1), (sec, sec_qty)], outputs=[(out_pot, 1)],
              effort="Low", f2p=False, im=True, boost=True, cat="processing",
              notes="Use Amulet of Chemistry (5% bonus dose) or Alchemist's amulet to cut costs!", wiki=herb_w))
    add(m("herb_mixology", "Herblore", "Mastering Mixology (Varlamore)", 60, 99,
          xp=85000.0, aph=1.0,
          inputs=[("Harralander", 120)], outputs=[],
          effort="Moderate", f2p=False, im=True, boost=False,
          quests=["Children of the Sun"], cat="minigame",
          notes="Ironman meta! Huge XP per herb + unlocks Prescription Goggles & Alchemist's Amulet.",
          wiki="https://oldschool.runescape.wiki/w/Mastering_Mixology",
          curve=[[60, 52000], [70, 68000], [81, 88000], [90, 95000]]))

    # ======================= MAGIC =======================
    mag_w = "https://oldschool.runescape.wiki/w/Pay-to-play_Magic_training"
    add(m("mag_splash_strike", "Magic", "Splash Fire Strike (AFK)", 13, 55,
          xp=11.5, aph=1200,
          inputs=[("Mind rune", 1), ("Air rune", 2)],
          effort="AFK", f2p=True, im=True, boost=False,
          items=["Staff of fire", "-65 magic attack"], cat="combat",
          notes="20-min AFK Magic XP; extremely cheap in F2P & P2P.", wiki=mag_w))
    add(m("mag_high_alch", "Magic", "High Level Alchemy", 55, 99,
          xp=65.0, aph=1200,
          inputs=[("Nature rune", 1)],
          effort="Moderate", f2p=True, im=True, boost=False,
          items=["Staff of fire"], cat="alch",
          notes="Check Profit tab -> High Alch Finder for live profitable items!", wiki=mag_w))
    add(m("mag_superheat", "Magic", "Superheat Item (Gold bar)", 43, 99,
          xp=53.0, aph=1800,
          inputs=[("Nature rune", 1), ("Gold ore", 1)], outputs=[("Gold bar", 1)],
          effort="High / Tick-Manip", f2p=True, im=True, boost=False,
          items=["Staff of fire", "Goldsmith gauntlets"], cat="processing",
          notes="Trains Magic AND Smithing (56.2 XP/bar w/ gauntlets) simultaneously.", wiki=mag_w))
    add(m("mag_plank_make", "Magic", "Plank Make (Mahogany)", 86, 99,
          xp=90.0, aph=1600,
          inputs=[("Mahogany logs", 1), ("Astral rune", 2), ("Nature rune", 1), ("Coins", 1050)],
          outputs=[("Mahogany plank", 1)],
          effort="AFK", f2p=False, im=True, boost=True,
          quests=["Dream Mentor"], items=["Staff of earth"], cat="processing",
          notes="Auto-casts ~90s AFK per inventory; often breaks even or profits!", wiki=mag_w))
    add(m("mag_string_jewel", "Magic", "String Jewellery (Gold amulet)", 80, 99,
          xp=83.0, aph=1800,
          inputs=[("Astral rune", 2), ("Gold amulet (u)", 1)],
          outputs=[("Gold amulet", 1)],
          effort="AFK", f2p=False, im=True, boost=True,
          quests=["Dream Mentor"], items=["Mud battlestaff"], cat="processing",
          notes="Very AFK 150K XP/hr (+ Crafting XP).", wiki=mag_w))
    add(m("mag_tan_leather", "Magic", "Tan Leather (Green d'hide)", 78, 99,
          xp=81.0, aph=1600,
          inputs=[("Astral rune", 0.4), ("Nature rune", 0.2), ("Green dragonhide", 1)],
          outputs=[("Green dragon leather", 1)],
          effort="Moderate", f2p=False, im=True, boost=True,
          diaries=["Fremennik Hard"], items=["Staff of fire"], cat="profit",
          notes="Tans 5 hides per cast; consistently strong profit + Magic XP!", wiki=mag_w))
    add(m("mag_humidify", "Magic", "Humidify (Clay)", 68, 99,
          xp=65.0, aph=1150,
          inputs=[("Astral rune", 1), ("Clay", 27)],
          outputs=[("Soft clay", 27)],
          effort="Low", f2p=False, im=True, boost=True,
          quests=["Dream Mentor"], items=["Steam battlestaff"], cat="profit",
          notes="One-click per inventory! Check soft clay spread for profit.", wiki=mag_w))
    add(m("mag_bake_pie", "Magic", "Bake Pie (Summer pie)", 65, 99,
          xp=60.0, aph=1200,
          inputs=[("Astral rune", 1), ("Raw summer pie", 1)],
          outputs=[("Summer pie", 1)],
          effort="AFK", f2p=False, im=True, boost=True,
          quests=["Lunar Diplomacy"], items=["Steam battlestaff"], cat="processing",
          notes="Zero burn chance! Great Cooking + Magic combo.", wiki=mag_w))
    add(m("mag_spin_flax", "Magic", "Spin Flax", 76, 99,
          xp=75.0, aph=1100,
          inputs=[("Astral rune", 0.2), ("Nature rune", 0.4), ("Flax", 1)],
          outputs=[("Bow string", 1)],
          effort="Low", f2p=False, im=True, boost=True,
          quests=["Dream Mentor"], items=["Air battlestaff"], cat="profit",
          notes="5 flax per cast -> Magic + Crafting XP + profit.", wiki=mag_w))
    for slug, label, lv, xp, rune_name, rune_q, in_bolt, out_bolt in [
        ("ench_ruby", "Enchant Ruby bolts", 49, 59.0, "Blood rune", 1, "Ruby bolts", "Ruby bolts (e)"),
        ("ench_diamond", "Enchant Diamond bolts", 57, 67.0, "Law rune", 2, "Diamond bolts", "Diamond bolts (e)"),
        ("ench_dstone", "Enchant Dragonstone bolts", 68, 78.0, "Soul rune", 1, "Dragonstone bolts", "Dragonstone bolts (e)"),
        ("ench_onyx", "Enchant Onyx bolts", 87, 97.0, "Death rune", 1, "Onyx bolts", "Onyx bolts (e)"),
    ]:
        add(m(f"mag_{slug}", "Magic", label, lv, 99,
              xp=xp, aph=1800,
              inputs=[("Cosmic rune", 1), (rune_name, rune_q), (in_bolt, 10)],
              outputs=[(out_bolt, 10)],
              effort="High / Tick-Manip", f2p=False, im=True, boost=True, cat="profit",
              notes="10 bolts per cast; fast XP & often profitable.", wiki=mag_w))
    add(m("mag_ice_burst", "Magic", "Ice Burst (Dust Devils / MM2)", 70, 99,
          xp=220.0, aph=1050,
          inputs=[("Death rune", 2), ("Chaos rune", 4)],
          effort="Low", f2p=False, im=True, boost=True,
          quests=["Desert Treasure I"], items=["Water battlestaff / Kodai", "Slaughter bracelets"], cat="combat",
          notes="230K+ XP/hr! Often breaks even or profits at Dust Devils/Nechryael.", wiki=mag_w))
    add(m("mag_ice_barrage", "Magic", "Ice Barrage (MM2 Monkeys)", 94, 99,
          xp=330.0, aph=1050,
          inputs=[("Death rune", 4), ("Blood rune", 2)],
          effort="Low", f2p=False, im=True, boost=True,
          quests=["Desert Treasure I", "Monkey Madness II"], items=["Water battlestaff / Kodai"], cat="combat",
          notes="340K+ XP/hr meta! Fast 99 Magic + Defence/HP.", wiki=mag_w))
    add(m("mag_tele_camelot", "Magic", "Camelot Teleport", 45, 55,
          xp=55.5, aph=1200, inputs=[("Law rune", 1)],
          effort="Low", f2p=False, im=True, boost=False,
          items=["Air battlestaff"], cat="utility",
          notes="Click-intensive fast bridge to 55 High Alch.", wiki=mag_w))
    add(m("mag_tele_varrock", "Magic", "Varrock Teleport (F2P)", 25, 55,
          xp=35.0, aph=1200, inputs=[("Law rune", 1), ("Fire rune", 1)],
          effort="Low", f2p=True, im=True, boost=False,
          items=["Staff of air"], cat="utility",
          notes="Fastest F2P bridge from 25 to 55.", wiki=mag_w))

    # ======================= COOKING =======================
    cook_w = "https://oldschool.runescape.wiki/w/Pay-to-play_Cooking_training"
    for slug, raw_i, cooked_i, lv, xp, aph, f2p_ok, note in [
        ("shrimps", "Raw shrimps", "Shrimps", 1, 30.0, 1450, True, "Starter F2P/P2P fish."),
        ("trout", "Raw trout", "Trout", 15, 70.0, 1450, True, "Fast early Cooking at Hosidius/Rogue's Den."),
        ("salmon", "Raw salmon", "Salmon", 25, 90.0, 1450, True, "Strong cheap bridge to wines/lobsters."),
        ("tuna", "Raw tuna", "Tuna", 30, 100.0, 1450, True, "Low burn rate at Hosidius range."),
        ("lobster", "Raw lobster", "Lobster", 40, 120.0, 1450, True, "Classic F2P mid-game Cooking."),
        ("swordfish", "Raw swordfish", "Swordfish", 45, 140.0, 1450, True, "Decent F2P XP (burns drop by 86)."),
        ("monkfish", "Raw monkfish", "Monkfish", 62, 150.0, 1450, False, "Steady AFK profit with Cooking gauntlets."),
        ("karambwan", "Raw karambwan", "Cooked karambwan", 30, 190.0, 1450, False, "AFK high XP/hr (no burn at 99 w/ cape)."),
        ("karambwan_1t", "Raw karambwan", "Cooked karambwan", 30, 190.0, 4200, False, "1-tick Karambwans: ~800K XP/hr cheat code!"),
        ("shark", "Raw shark", "Shark", 80, 210.0, 1450, False, "Profitable AFK Cooking with Cooking gauntlets."),
        ("anglerfish", "Raw anglerfish", "Anglerfish", 84, 230.0, 1450, False, "Low burn at Hosidius range; solid profit."),
        ("dark_crab", "Raw dark crab", "Dark crab", 90, 215.0, 1450, False, "Very high XP/hr with minimal burn at 94+."),
    ]:
        eff = "High / Tick-Manip" if slug == "karambwan_1t" else "AFK"
        add(m(f"cook_{slug}", "Cooking", f"Cook {cooked_i}" + (" (1-tick)" if slug == "karambwan_1t" else ""),
              lv, 99, xp=xp, aph=aph,
              inputs=[(raw_i, 1)], outputs=[(cooked_i, 1)],
              effort=eff, f2p=f2p_ok, im=True, boost=False, cat="processing",
              notes=note, wiki=cook_w))
    add(m("cook_wines", "Cooking", "Jug of wine (XP cheat code)", 35, 99,
          xp=200.0, aph=2400,
          inputs=[("Grapes", 1), ("Jug of water", 1)], outputs=[("Jug of wine", 1)],
          effort="Low", f2p=True, im=True, boost=False, cat="processing",
          notes="480K XP/hr even in F2P! XP drops in one huge stack when fermentation finishes.", wiki=cook_w))

    # ======================= FLETCHING =======================
    fletch_w = "https://oldschool.runescape.wiki/w/Fletching_training"
    add(m("fletch_headless", "Fletching", "Headless arrows", 1, 99,
          xp=15.0, aph=2600,
          inputs=[("Arrow shaft", 15), ("Feather", 15)], outputs=[("Headless arrow", 15)],
          effort="Low", f2p=False, im=True, boost=False, cat="profit",
          notes="1 XP per arrow (15/action). Fast low-cost early Fletching!", wiki=fletch_w))
    for slug, label, lv, xp, aph, mat, out_item, eff in [
        ("oak_short_u", "Oak shortbow (u)", 20, 16.5, 1600, "Oak logs", "Oak shortbow (u)", "AFK"),
        ("oak_long_u", "Oak longbow (u)", 25, 25.0, 1600, "Oak logs", "Oak longbow (u)", "AFK"),
        ("willow_long_u", "Willow longbow (u)", 40, 41.5, 1600, "Willow logs", "Willow longbow (u)", "AFK"),
        ("maple_long_u", "Maple longbow (u)", 55, 58.3, 1600, "Maple logs", "Maple longbow (u)", "AFK"),
        ("yew_long_u", "Yew longbow (u)", 70, 75.0, 1600, "Yew logs", "Yew longbow (u)", "AFK"),
        ("magic_long_u", "Magic longbow (u)", 85, 91.5, 1600, "Magic logs", "Magic longbow (u)", "AFK"),
    ]:
        add(m(f"fletch_{slug}", "Fletching", label, lv, 99, xp=xp, aph=aph,
              inputs=[(mat, 1)], outputs=[(out_item, 1)],
              effort=eff, f2p=False, im=True, boost=True, cat="processing",
              notes="AFK bankstanding; stringing afterward often turns a profit.", wiki=fletch_w))
    for slug, label, lv, xp, u_item, out_item in [
        ("string_maple", "String Maple longbow", 55, 58.3, "Maple longbow (u)", "Maple longbow"),
        ("string_yew", "String Yew longbow", 70, 75.0, "Yew longbow (u)", "Yew longbow"),
        ("string_magic", "String Magic longbow", 85, 91.5, "Magic longbow (u)", "Magic longbow"),
    ]:
        add(m(f"fletch_{slug}", "Fletching", label, lv, 99, xp=xp, aph=2400,
              inputs=[(u_item, 1), ("Bow string", 1)], outputs=[(out_item, 1)],
              effort="Low", f2p=False, im=True, boost=True, cat="profit",
              notes="Fast ~180K–220K XP/hr and frequently profitable!", wiki=fletch_w))
    for slug, label, lv, xp_per_10, tip, out_dart in [
        ("dart_mith", "Mithril darts (10×)", 52, 112.0, "Mithril dart tip", "Mithril dart"),
        ("dart_addy", "Adamant darts (10×)", 67, 150.0, "Adamant dart tip", "Adamant dart"),
        ("dart_rune", "Rune darts (10×)", 81, 188.0, "Rune dart tip", "Rune dart"),
        ("dart_amethyst", "Amethyst darts (10×)", 89, 210.0, "Amethyst dart tip", "Amethyst dart"),
        ("dart_dragon", "Dragon darts (10×)", 95, 250.0, "Dragon dart tip", "Dragon dart"),
    ]:
        add(m(f"fletch_{slug}", "Fletching", label, lv, 99, xp=xp_per_10, aph=9000,
              inputs=[(tip, 10), ("Feather", 10)], outputs=[(out_dart, 10)],
              effort="High / Tick-Manip", f2p=False, im=True, boost=True, cat="processing",
              notes="Zero-time while Agility/questing! Insane 1M–2.2M XP/hr burst.", wiki=fletch_w))
    for slug, label, lv, xp_per_15, tip, out_arr in [
        ("arrow_broad", "Broad arrows (15×)", 52, 150.0, "Broad arrowheads", "Broad arrows"),
        ("arrow_rune", "Rune arrows (15×)", 75, 187.5, "Rune arrowtips", "Rune arrow"),
        ("arrow_amethyst", "Amethyst arrows (15×)", 82, 202.5, "Amethyst arrowtips", "Amethyst arrow"),
        ("arrow_dragon", "Dragon arrows (15×)", 90, 225.0, "Dragon arrowtips", "Dragon arrow"),
    ]:
        add(m(f"fletch_{slug}", "Fletching", label, lv, 99, xp=xp_per_15, aph=2400,
              inputs=[(tip, 15), ("Headless arrow", 15)],
              outputs=[] if slug == "arrow_broad" else [(out_arr, 15)],
              effort="Moderate", f2p=False, im=True, boost=True, cat="processing",
              notes="Smooth 360K–540K XP/hr, much easier on hands than darts." + (" (Untradeable)" if slug == "arrow_broad" else ""), wiki=fletch_w))

    # ======================= CRAFTING =======================
    craft_w = "https://oldschool.runescape.wiki/w/Pay-to-play_Crafting_training"
    for slug, label, lv, xp, aph, ins, outs, f2p_ok, eff, note in [
        ("leather_gloves", "Leather gloves", 1, 13.8, 1750, [("Leather", 1)], [("Leather gloves", 1)], True, "AFK", "Early F2P/P2P Crafting."),
        ("gold_amulet", "Gold amulet (u)", 8, 30.0, 1750, [("Gold bar", 1)], [("Gold amulet (u)", 1)], True, "AFK", "Huge F2P profit/AFK staple."),
        ("sapphire_ring", "Sapphire ring", 20, 40.0, 1650, [("Gold bar", 1), ("Sapphire", 1)], [("Sapphire ring", 1)], True, "AFK", "Cheap & often breaks even in F2P."),
        ("ruby_bracelet", "Ruby bracelet", 42, 80.0, 1650, [("Gold bar", 1), ("Ruby", 1)], [("Ruby bracelet", 1)], False, "AFK", "Consistent profit for mid Crafting."),
        ("dstone_bracelet", "Dragonstone bracelet", 74, 110.0, 1650, [("Gold bar", 1), ("Dragonstone", 1)], [("Dragonstone bracelet", 1)], False, "AFK", "High alch floor keeps margin tight!"),
        ("cut_sapphire", "Cut Sapphire", 20, 50.0, 2900, [("Uncut sapphire", 1)], [("Sapphire", 1)], True, "Low", "Fast early gem cutting."),
        ("cut_emerald", "Cut Emerald", 27, 67.5, 2900, [("Uncut emerald", 1)], [("Emerald", 1)], True, "Low", "Great budget XP/hr."),
        ("cut_ruby", "Cut Ruby", 34, 85.0, 2900, [("Uncut ruby", 1)], [("Ruby", 1)], True, "Low", "Fast 245K XP/hr gem cutting."),
        ("cut_diamond", "Cut Diamond", 43, 107.5, 2900, [("Uncut diamond", 1)], [("Diamond", 1)], True, "Low", "310K XP/hr; great for SotE/MM2 rush."),
        ("cut_dragonstone", "Cut Dragonstone", 55, 137.5, 2900, [("Uncut dragonstone", 1)], [("Dragonstone", 1)], False, "Low", "398K XP/hr turbo Crafting!"),
        ("green_dhide_body", "Green d'hide body", 63, 186.0, 1450, [("Green dragon leather", 3)], [("Green d'hide body", 1)], True, "Low", "Best F2P Crafting XP/hr (high alch floor)."),
        ("blue_dhide_body", "Blue d'hide body", 71, 210.0, 1450, [("Blue dragon leather", 3)], [("Blue d'hide body", 1)], False, "Low", "300K XP/hr, often profitable with alch floor."),
        ("red_dhide_body", "Red d'hide body", 77, 234.0, 1450, [("Red dragon leather", 3)], [("Red d'hide body", 1)], False, "Low", "340K XP/hr solid value."),
        ("black_dhide_body", "Black d'hide body", 84, 258.0, 1450, [("Black dragon leather", 3)], [("Black d'hide body", 1)], False, "Low", "375K XP/hr metaCrafting."),
        ("water_bstaff", "Water battlestaff", 54, 100.0, 2300, [("Battlestaff", 1), ("Water orb", 1)], [("Water battlestaff", 1)], False, "Low", "Fast 230K XP/hr; alchable output."),
        ("earth_bstaff", "Earth battlestaff", 58, 112.5, 2300, [("Battlestaff", 1), ("Earth orb", 1)], [("Earth battlestaff", 1)], False, "Low", "Great XP/hr with minimal loss."),
        ("fire_bstaff", "Fire battlestaff", 62, 125.0, 2300, [("Battlestaff", 1), ("Fire orb", 1)], [("Fire battlestaff", 1)], False, "Low", "287K XP/hr popular 99 route."),
        ("air_bstaff", "Air battlestaff", 66, 137.5, 2300, [("Battlestaff", 1), ("Air orb", 1)], [("Air battlestaff", 1)], False, "Low", "316K XP/hr classic battlestaff meta."),
        ("lantern_lens", "Molten glass -> Lantern lens", 49, 55.0, 1750, [("Molten glass", 1)], [("Lantern lens", 1)], False, "AFK", "Cheap Ironman superglass make meta."),
        ("light_orb", "Molten glass -> Light orb", 87, 70.0, 1750, [("Molten glass", 1)], [("Light orb", 1)], False, "AFK", "Best Ironman AFK glassblowing."),
    ]:
        add(m(f"craft_{slug}", "Crafting", label, lv, 99, xp=xp, aph=aph,
              inputs=ins, outputs=outs, effort=eff, f2p=f2p_ok, im=True, boost=True,
              cat="processing", notes=note, wiki=craft_w))

    # ======================= SMITHING =======================
    smith_w = "https://oldschool.runescape.wiki/w/Pay-to-play_Smithing_training"
    add(m("smith_cannonballs", "Smithing", "Cannonballs (Double mould)", 35, 99,
          xp=25.6, aph=1200,
          inputs=[("Steel bar", 1)], outputs=[("Steel cannonball", 4)],
          effort="AFK", f2p=False, im=True, boost=True,
          quests=["Dwarf Cannon", "Sleeping Giants"], items=["Double ammo mould"], cat="profit",
          notes="Ultra-AFK 2–3 min/inv profit! Half speed without Double mould.", wiki=smith_w))
    add(m("smith_bf_steel", "Smithing", "Blast Furnace: Steel bars", 30, 99,
          xp=17.5, aph=4800,
          inputs=[("Iron ore", 1), ("Coal", 1)], outputs=[("Steel bar", 1)],
          effort="Moderate", f2p=False, im=True, boost=True,
          items=["Coal bag"], cat="profit",
          notes="Huge early-game GP/hr cheat code (~500K–1M/hr) + Smithing XP!", wiki="https://oldschool.runescape.wiki/w/Blast_Furnace"))
    add(m("smith_bf_gold", "Smithing", "Blast Furnace: Gold bars (Gauntlets)", 40, 99,
          xp=56.2, aph=6000,
          inputs=[("Gold ore", 1)], outputs=[("Gold bar", 1)],
          effort="High / Tick-Manip", f2p=False, im=True, boost=True,
          items=["Goldsmith gauntlets", "Ice gloves"], cat="processing",
          notes="335K+ XP/hr Smithing meta! (~72K/hr coffer fee omitted).", wiki="https://oldschool.runescape.wiki/w/Blast_Furnace"))
    add(m("smith_bf_mith", "Smithing", "Blast Furnace: Mithril bars", 50, 99,
          xp=30.0, aph=3500,
          inputs=[("Mithril ore", 1), ("Coal", 2)], outputs=[("Mithril bar", 1)],
          effort="Moderate", f2p=False, im=True, boost=True,
          items=["Coal bag"], cat="profit",
          notes="Consistent strong profit + 105K XP/hr.", wiki="https://oldschool.runescape.wiki/w/Blast_Furnace"))
    add(m("smith_bf_addy", "Smithing", "Blast Furnace: Adamantite bars", 70, 99,
          xp=37.5, aph=2800,
          inputs=[("Adamantite ore", 1), ("Coal", 3)], outputs=[("Adamantite bar", 1)],
          effort="Moderate", f2p=False, im=True, boost=True,
          items=["Coal bag"], cat="profit",
          notes="Profitable high-level bar smelting.", wiki="https://oldschool.runescape.wiki/w/Blast_Furnace"))
    add(m("smith_bf_rune", "Smithing", "Blast Furnace: Runite bars", 85, 99,
          xp=50.0, aph=2300,
          inputs=[("Runite ore", 1), ("Coal", 4)], outputs=[("Runite bar", 1)],
          effort="Moderate", f2p=False, im=True, boost=True,
          items=["Coal bag"], cat="profit",
          notes="Top-tier skilling GP/hr + 115K Smithing XP/hr.", wiki="https://oldschool.runescape.wiki/w/Blast_Furnace"))
    for slug, label, lv, xp, bar_name, bar_q, out_name, aph, f2p_ok, note in [
        ("iron_plate", "Iron platebody", 33, 125.0, "Iron bar", 5, "Iron platebody", 480, True, "Quick early anvil smithing."),
        ("steel_plate", "Steel platebody", 48, 187.5, "Steel bar", 5, "Steel platebody", 480, True, "Solid F2P XP."),
        ("mith_dart_tip", "Mithril dart tip", 54, 50.0, "Mithril bar", 1, "Mithril dart tip", 1200, False, "AFK; low loss or slight profit."),
        ("mith_plate", "Mithril platebody", 68, 250.0, "Mithril bar", 5, "Mithril platebody", 480, True, "Budget anvil XP."),
        ("addy_dart_tip", "Adamant dart tip", 74, 62.5, "Adamantite bar", 1, "Adamant dart tip", 1200, False, "AFK profitable anvil option."),
        ("addy_plate", "Adamant platebody", 88, 312.5, "Adamantite bar", 5, "Adamant platebody", 480, True, "150K–230K XP/hr near-breakeven (high alch floor!)."),
        ("rune_2h", "Rune 2h sword", 99, 225.0, "Runite bar", 3, "Rune 2h sword", 750, True, "Profitable 99 Smithing capstone (alch floor!)."),
    ]:
        add(m(f"smith_{slug}", "Smithing", label, lv, 99, xp=xp, aph=aph,
              inputs=[(bar_name, bar_q)], outputs=[(out_name, 1)],
              effort="Low", f2p=f2p_ok, im=True, boost=True, cat="processing",
              notes=note, wiki=smith_w))
    add(m("smith_giants_foundry_sm", "Smithing", "Giants' Foundry (14 Steel / 14 Mith)", 50, 69,
          xp=11000.0, aph=12.0,
          inputs=[("Steel bar", 14), ("Mithril bar", 14)], outputs=[("Coins", 22000)],
          effort="Moderate", f2p=False, im=True, boost=False,
          quests=["Sleeping Giants"], cat="minigame",
          notes="Massive GP-profit + huge XP per bar! Unlock Double Ammo Mould & Smith's outfit.",
          wiki="https://oldschool.runescape.wiki/w/Giants%27_Foundry"))
    add(m("smith_giants_foundry_ma", "Smithing", "Giants' Foundry (14 Mith / 14 Addy)", 70, 99,
          xp=16000.0, aph=12.0,
          inputs=[("Mithril bar", 14), ("Adamantite bar", 14)], outputs=[("Coins", 32000)],
          effort="Moderate", f2p=False, im=True, boost=False,
          quests=["Sleeping Giants"], cat="minigame",
          notes="190K+ XP/hr AND pays coins directly. Best Ironman/budget Smithing!",
          wiki="https://oldschool.runescape.wiki/w/Giants%27_Foundry"))

    # ======================= CONSTRUCTION =======================
    con_w = "https://oldschool.runescape.wiki/w/Construction_training"
    for slug, label, lv, xp, plank, pq, aph, note in [
        ("crude_chair", "Crude wooden chair", 1, 58.0, "Plank", 2, 700, "Level 1–15 sprint."),
        ("oak_chair", "Oak chair", 19, 120.0, "Oak plank", 2, 950, "Fast early oak."),
        ("oak_larder", "Oak larder", 33, 480.0, "Oak plank", 8, 900, "Classic budget 33–74 (~430K XP/hr)."),
        ("oak_door", "Oak dungeon door", 74, 600.0, "Oak plank", 10, 900, "540K XP/hr cheap 74–99!"),
        ("myth_cape", "Mounted mythical cape", 47, 370.0, "Teak plank", 3, 1200, "Cheapest teak XP/plank (123.3 XP/plank w/ DS2)."),
        ("teak_bench", "Teak garden bench", 66, 540.0, "Teak plank", 6, 1200, "650K XP/hr fast teak option."),
        ("mahog_table", "Mahogany table", 52, 840.0, "Mahogany plank", 6, 1050, "880K XP/hr turbo 99 Construction!"),
        ("gnome_bench", "Gnome bench", 77, 840.0, "Mahogany plank", 6, 1250, "1.05M XP/hr fastest regular Construction!"),
    ]:
        extra = ["Dragon Slayer II"] if slug == "myth_cape" else []
        eff = "High / Tick-Manip" if slug in ("mahog_table", "gnome_bench") else "Moderate"
        add(m(f"con_{slug}", "Construction", label, lv, 99, xp=xp, aph=aph,
              inputs=[(plank, pq)], effort=eff, f2p=False, im=True, boost=True,
              quests=extra, outfit="construction", cat="construction",
              notes=note, wiki=con_w))
    for slug, label, lv, xp, plank, pq, aph, note in [
        ("mh_novice", "Mahogany Homes: Novice (Oak)", 20, 1200.0, "Oak plank", 12, 55, "Ultra-cheap ~2.5× XP/plank vs larders!"),
        ("mh_adept", "Mahogany Homes: Adept (Teak)", 50, 2600.0, "Teak plank", 13, 55, "Best Ironman Construction meta (~140K XP/hr)."),
        ("mh_expert", "Mahogany Homes: Expert (Mahogany)", 70, 4200.0, "Mahogany plank", 14, 55, "230K XP/hr + unlocks Carpenter's outfit (+2.5% XP)."),
    ]:
        add(m(f"con_{slug}", "Construction", label, lv, 99, xp=xp, aph=aph,
              inputs=[(plank, pq), ("Steel bar", 1)], effort="Moderate", f2p=False, im=True, boost=False,
              quests=["Daddy's Home"], outfit="construction", cat="minigame",
              notes=note, wiki="https://oldschool.runescape.wiki/w/Mahogany_Homes"))

    # ======================= FIREMAKING =======================
    fm_w = "https://oldschool.runescape.wiki/w/Firemaking_training"
    for slug, label, lv, xp, log_name, f2p_ok, note in [
        ("logs", "Burn Logs", 1, 40.0, "Logs", True, "1–15 fast start."),
        ("oak", "Burn Oak logs", 15, 60.0, "Oak logs", True, "15–30 quick."),
        ("willow", "Burn Willow logs", 30, 90.0, "Willow logs", True, "Very cheap F2P staple."),
        ("teak", "Burn Teak logs", 35, 105.0, "Teak logs", False, "Cheap P2P bridge to Wintertodt."),
        ("maple", "Burn Maple logs", 45, 135.0, "Maple logs", True, "Near-free XP (super cheap logs)."),
        ("yew", "Burn Yew logs", 60, 202.5, "Yew logs", True, "Best F2P high-level Firemaking."),
        ("magic", "Burn Magic logs", 75, 303.8, "Magic logs", False, "395K XP/hr fast line-burning."),
        ("redwood", "Burn Redwood logs", 90, 350.0, "Redwood logs", False, "455K XP/hr! Cheaper & faster than Magic."),
    ]:
        add(m(f"fm_{slug}", "Firemaking", label, lv, 99, xp=xp, aph=1300,
              inputs=[(log_name, 1)], effort="Moderate", f2p=f2p_ok, im=True, boost=False,
              outfit="firemaking", cat="processing", notes=note, wiki=fm_w))
    add(m("fm_wintertodt", "Firemaking", "Wintertodt (Mass)", 50, 99,
          xp=200000.0, aph=1.0,
          effort="Low", f2p=False, im=True, boost=False,
          outfit="firemaking", cat="minigame",
          notes="Free profitable 99 Firemaking + Fletching/WC/Con XP + Pyromancer outfit!",
          wiki="https://oldschool.runescape.wiki/w/Wintertodt",
          curve=[[50, 145000], [60, 175000], [70, 205000], [80, 235000], [90, 265000], [99, 295000]]))

    # ======================= WOODCUTTING =======================
    wc_w = "https://oldschool.runescape.wiki/w/Woodcutting_training"
    for slug, label, lv, xph, eff, f2p_ok, note, crv in [
        ("trees", "Regular trees", 1, 8000, "AFK", True, "1–15 quick start.", []),
        ("oaks", "Oak trees", 15, 22000, "AFK", True, "Fast early logs.", []),
        ("willows", "Willow trees", 30, 42000, "AFK", True, "Draynor/Forestry AFK staple.", []),
        ("teaks", "Teak trees (AFK/drop)", 35, 65000, "Low", False, "Best non-tick-manip XP/hr 35–65!", [[35, 50000], [50, 65000], [70, 82000], [90, 92000]]),
        ("teaks_15t", "1.5-tick Teaks (Fossil Island)", 35, 165000, "High / Tick-Manip", False, "Fastest Woodcutting XP/hr in OSRS!", [[35, 100000], [60, 145000], [80, 175000], [95, 195000]]),
        ("maples", "Maple trees (Forestry)", 45, 38000, "AFK", True, "Very chill AFK with Forestry events.", []),
        ("sulliusceps", "Sulliuscep mushrooms", 65, 92000, "Moderate", False, "Best low-effort XP 65–90 + tons of fossils!", [[65, 80000], [80, 95000], [90, 105000]]),
        ("yews", "Yew trees (WC Guild)", 60, 35000, "AFK", True, "Long AFK timer; invisible +7 boost at WC Guild.", []),
        ("magics", "Magic trees (WC Guild)", 75, 28000, "AFK", False, "Chill AFK GP while multitasking.", []),
        ("redwoods", "Redwood trees (WC Guild)", 90, 68000, "AFK", False, "4.5-min AFK king! Best 90–99 relaxed method.", [[90, 62000], [95, 68000], [99, 72000]]),
    ]:
        q = ["Bone Voyage"] if slug in ("teaks_15t", "sulliusceps") else []
        add(m(f"wc_{slug}", "Woodcutting", label, lv, 99, xp=float(xph), aph=1.0,
              effort=eff, f2p=f2p_ok, im=True, boost=True, quests=q, outfit="woodcutting",
              cat="gathering", notes=note, wiki=wc_w, curve=crv))

    # ======================= MINING =======================
    min_w = "https://oldschool.runescape.wiki/w/Mining_training"
    for slug, label, lv, xph, eff, f2p_ok, note, crv in [
        ("copper_tin", "Copper / Tin ore", 1, 9000, "Low", True, "1–15 quick start.", []),
        ("iron_power", "Iron ore (3-rock powermine)", 15, 42000, "Moderate", True, "Classic Mining Guild powermining (also F2P!).", [[15, 28000], [45, 42000], [60, 52000], [85, 58000]]),
        ("mlm", "Motherlode Mine", 30, 36000, "AFK", False, "AFK + unlocks Prospector kit (+2.5%) & Coal bag!", [[30, 22000], [57, 32000], [72, 42000], [85, 48000]]),
        ("shooting_stars", "Shooting Stars (Ultra-AFK)", 10, 25000, "AFK", True, "7-min AFK per tier! Stardust -> gem bags / profit.", [[10, 15000], [50, 23000], [75, 27000], [90, 30000]]),
        ("calcified", "Calcified rocks (Cam Torum)", 41, 32000, "AFK", False, "AFK Mining + free Prayer bone shards!", [[41, 28000], [70, 35000], [85, 40000]]),
        ("granite_3t", "3-tick Granite (Quarry)", 45, 95000, "High / Tick-Manip", False, "Fastest non-alt Mining XP/hr in OSRS!", [[45, 65000], [70, 95000], [85, 112000], [95, 125000]]),
        ("gem_rocks", "Gem rocks (Shilo Village)", 40, 55000, "Moderate", False, "Great XP + GP with Karamja Hard & Glory!", [[40, 42000], [70, 58000], [85, 65000]]),
        ("volcanic_mine", "Volcanic Mine", 50, 82000, "Low", False, "Shockingly chill high-XP group minigame!", [[50, 62000], [70, 82000], [85, 95000]]),
        ("blast_mine", "Blast Mine (Lovakengj)", 75, 68000, "Moderate", False, "Mines Runite early at 75 + solid GP/hr!", [[75, 62000], [85, 72000], [95, 78000]]),
        ("amethyst", "Amethyst (Mining Guild)", 92, 22000, "AFK", False, "Steady AFK profit (~400K+/hr) to 99/200M.", []),
    ]:
        q = ["Perilous Moons"] if slug == "calcified" else (["Bone Voyage"] if slug == "volcanic_mine" else [])
        add(m(f"min_{slug}", "Mining", label, lv, 99, xp=float(xph), aph=1.0,
              effort=eff, f2p=f2p_ok, im=True, boost=True, quests=q, outfit="mining",
              cat="gathering", notes=note, wiki=min_w, curve=crv))

    # ======================= FISHING =======================
    fish_w = "https://oldschool.runescape.wiki/w/Fishing_training"
    for slug, label, lv, xph, eff, f2p_ok, note, crv in [
        ("shrimp", "Shrimp / Anchovies", 1, 7000, "AFK", True, "Starter Fishing.", []),
        ("fly_fish", "Fly fishing (Trout / Salmon)", 20, 38000, "AFK", True, "Best F2P Fishing XP/hr.", [[20, 22000], [45, 38000], [70, 50000]]),
        ("tempoross", "Tempoross (Mass / Solo)", 35, 65000, "Moderate", False, "Great XP, rewards Fish Barrel & Spirit Angler!", [[35, 40000], [60, 62000], [80, 78000], [90, 88000]]),
        ("barb_afk", "Barbarian Fishing (AFK)", 48, 52000, "AFK", False, "Free Agility + Strength XP on the side!", [[48, 38000], [70, 55000], [85, 65000]]),
        ("barb_3t", "3-tick Barbarian Fishing", 48, 95000, "High / Tick-Manip", False, "Fastest Fishing XP/hr + Agility/Strength!", [[48, 60000], [70, 92000], [85, 108000], [95, 118000]]),
        ("karambwan", "Karambwans (Fish Barrel)", 65, 38000, "AFK", False, "4-min AFK spot never moves! Great Ironman food.", []),
        ("drift_net", "Drift Net Fishing", 47, 88000, "Moderate", False, "Insane hybrid Fishing + Hunter (110K/hr Hunter)!", [[47, 65000], [70, 88000], [90, 102000]]),
        ("monkfish", "Monkfish", 62, 32000, "AFK", False, "Steady AFK spot after Swan Song.", []),
        ("minnows", "Minnows (Shark profit)", 82, 42000, "Moderate", False, "Exchanges for raw sharks -> solid GP/hr.", []),
        ("anglerfish", "Anglerfish", 82, 18000, "AFK", False, "Chill AFK food/GP with Spirit flakes.", []),
    ]:
        q = ["Swan Song"] if slug == "monkfish" else (["Bone Voyage"] if slug == "drift_net" else [])
        add(m(f"fish_{slug}", "Fishing", label, lv, 99, xp=float(xph), aph=1.0,
              effort=eff, f2p=f2p_ok, im=True, boost=True, quests=q, outfit="fishing",
              cat="gathering", notes=note, wiki=fish_w, curve=crv))

    # ======================= AGILITY =======================
    agi_w = "https://oldschool.runescape.wiki/w/Agility_training"
    for slug, label, lv, max_lv, xph, eff, note, crv in [
        ("gnome", "Gnome Stronghold Course", 1, 10, 8500, "Low", "1–10 starter course.", []),
        ("draynor", "Draynor Village Rooftop", 10, 20, 10500, "Low", "10–20 rooftops + marks of grace.", []),
        ("al_kharid", "Al Kharid Rooftop", 20, 30, 12000, "Low", "20–30 rooftops.", []),
        ("varrock", "Varrock Rooftop", 30, 40, 15500, "Low", "30–40 rooftops.", []),
        ("canifis", "Canifis Rooftop (Graceful!)", 40, 60, 21000, "Low", "Best Marks of Grace rate for Graceful outfit!", []),
        ("falador", "Falador Rooftop", 50, 60, 29000, "Low", "Faster XP than Canifis if you already have Graceful.", []),
        ("colossal_wyrm", "Colossal Wyrm Agility (Varlamore)", 50, 62, 42000, "AFK", "Super low-click Varlamore course!", [[50, 36000], [62, 42000]]),
        ("seers", "Seers' Village (Kandarin Hard)", 60, 80, 56000, "Low", "Tele-to-bank makes this beat Pollnivneach & Rellekka!", []),
        ("pollnivneach", "Pollnivneach Rooftop", 70, 80, 52000, "Low", "Only beats Seers if you lack Kandarin Hard.", []),
        ("rellekka", "Rellekka Rooftop", 80, 90, 59000, "Low", "Solid marks + XP if skipping Sepulchre.", []),
        ("ardougne", "Ardougne Rooftop", 90, 99, 68000, "Low", "Top rooftop XP + marks (especially w/ Ardy Elite!).", []),
        ("sepulchre", "Hallowed Sepulchre", 52, 99, 88000, "High / Tick-Manip", "Fastest Agility XP/hr AND ~2M+/hr at floor 5 (92+)!", [[52, 45000], [62, 58000], [72, 70000], [82, 82000], [92, 98000]]),
        ("prifddinas", "Prifddinas Rooftop", 75, 90, 65000, "Low", "Great XP + Crystal shards for SotE accounts.", []),
    ]:
        q = ["Sins of the Father"] if slug == "sepulchre" else (["Song of the Elves"] if slug == "prifddinas" else [])
        d = ["Kandarin Hard"] if slug == "seers" else []
        add(m(f"agi_{slug}", "Agility", label, lv, max_lv, xp=float(xph), aph=1.0,
              effort=eff, f2p=False, im=True, boost=True, quests=q, diaries=d,
              cat="course", notes=note, wiki=agi_w, curve=crv))

    # ======================= THIEVING =======================
    thv_w = "https://oldschool.runescape.wiki/w/Thieving_training"
    for slug, label, lv, max_lv, xph, eff, note, crv in [
        ("men", "Men / Women", 1, 5, 6000, "Low", "1–5 start.", []),
        ("cake_stall", "Baker's stall (Ardougne)", 5, 25, 16000, "Low", "Free early food too!", []),
        ("fruit_stall", "Fruit stalls (Hosidius)", 25, 50, 44000, "Low", "Fastest click-drop XP 25–50!", []),
        ("blackjack", "Blackjacking (Pollnivneach)", 45, 91, 210000, "High / Tick-Manip", "Insane XP/hr + cash; click-intensive.", [[45, 120000], [55, 165000], [65, 220000], [80, 255000]]),
        ("wealthy_citizens", "Wealthy Citizens (Varlamore)", 50, 99, 68000, "AFK", "One-click 15s AFK pickpocket cheat code!", [[50, 58000], [70, 68000], [85, 76000]]),
        ("ardy_knights", "Ardougne Knights (Splasher)", 55, 99, 175000, "Low", "Zero mouse movement! Use Ardy Med + Shadow Veil.", [[55, 85000], [70, 130000], [85, 195000], [95, 250000]]),
        ("pyramid_plunder", "Pyramid Plunder", 71, 99, 195000, "Moderate", "Great XP + chance at Pharaoh's Sceptre!", [[71, 160000], [81, 210000], [91, 265000]]),
        ("master_farmers", "Master Farmers (Seeds)", 38, 99, 95000, "Low", "Ironman Ranarr/Snapdragon seed cheat code!", [[38, 45000], [71, 95000], [94, 120000]]),
        ("vyres", "Pickpocket Vyres (Blood shard)", 82, 99, 105000, "Low", "1.5M–3M+/hr GP from Blood shards!", []),
        ("elves", "Pickpocket Elves (Crystal tele)", 85, 99, 125000, "Low", "2M–4M+/hr GP from Enhanced teleport seeds!", []),
        ("artefacts", "Stealing Artefacts (Piscarilius)", 49, 99, 190000, "Moderate", "Chill multiskilling spot (bring darts/alchs!).", [[49, 125000], [70, 175000], [90, 225000]]),
    ]:
        q = ["Sins of the Father"] if slug == "vyres" else (["Song of the Elves"] if slug == "elves" else (["Children of the Sun"] if slug == "wealthy_citizens" else []))
        add(m(f"thv_{slug}", "Thieving", label, lv, max_lv, xp=float(xph), aph=1.0,
              effort=eff, f2p=False, im=True, boost=True, quests=q, outfit="thieving",
              cat="gathering", notes=note, wiki=thv_w, curve=crv))

    # ======================= RUNECRAFT =======================
    rc_w = "https://oldschool.runescape.wiki/w/Pay-to-play_Runecraft_training"
    add(m("rc_air", "Runecraft", "Air runes (F2P)", 1, 99, xp=5.0, aph=1600,
          inputs=[("Pure essence", 1)], outputs=[("Air rune", 5)],
          effort="Low", f2p=True, im=True, boost=False, outfit="runecraft", cat="processing",
          notes="Early F2P option (or do Temple of the Eye in P2P!).", wiki="https://oldschool.runescape.wiki/w/Free-to-play_Runecraft_training"))
    add(m("rc_body_tiara", "Runecraft", "Body tiaras (F2P fastest)", 1, 99, xp=37.5, aph=550,
          inputs=[("Body talisman", 1), ("Tiara", 1)], outputs=[("Body tiara", 1)],
          effort="Low", f2p=True, im=False, boost=False, cat="processing",
          notes="Fastest F2P Runecraft XP/hr!", wiki="https://oldschool.runescape.wiki/w/Free-to-play_Runecraft_training"))
    add(m("rc_lava", "Runecraft", "Lava runes (Magic Imbue)", 23, 99, xp=10.5, aph=7500,
          inputs=[("Pure essence", 1)], outputs=[("Lava rune", 1)],
          effort="High / Tick-Manip", f2p=False, im=True, boost=False,
          items=["Binding necklace", "Essence pouches", "Lunar Spellbook"], outfit="runecraft", cat="processing",
          notes="Fastest standard RC XP/hr (~75K–105K/hr w/ Colossal pouch at 85+).", wiki=rc_w,
          curve=[[23, 45000], [50, 62000], [75, 82000], [85, 102000]]))
    add(m("rc_gotr", "Runecraft", "Guardians of the Rift", 27, 99, xp=52000.0, aph=1.0,
          effort="Moderate", f2p=False, im=True, boost=False,
          quests=["Temple of the Eye"], outfit="runecraft", cat="minigame",
          notes="Free runes + Raiments of the Eye (+60% runes!). Best progression RC.", wiki="https://oldschool.runescape.wiki/w/Guardians_of_the_Rift",
          curve=[[27, 32000], [50, 44000], [75, 58000], [85, 68000]]))
    add(m("rc_zmi", "Runecraft", "Ourania (ZMI) Altar", 50, 99, xp=65000.0, aph=1.0,
          effort="Low", f2p=False, im=True, boost=False,
          items=["Lunar Spellbook", "Essence pouches"], outfit="runecraft", cat="minigame",
          notes="50% MORE XP/hr with Daeyalt essence! Chill AFK bank run.", wiki=rc_w,
          curve=[[50, 42000], [75, 68000], [85, 92000], [95, 105000]]))
    add(m("rc_zeah_blood", "Runecraft", "Zeah Blood runes (AFK)", 77, 99, xp=38000.0, aph=1.0,
          effort="AFK", f2p=False, im=True, boost=True, outfit="runecraft", cat="profit",
          notes="Ultra-chill AFK 77–99 + ~600K–1M/hr profit w/ Raiments!", wiki=rc_w))
    add(m("rc_zeah_soul", "Runecraft", "Zeah Soul runes (AFK)", 90, 99, xp=45000.0, aph=1.0,
          effort="AFK", f2p=False, im=True, boost=True, outfit="runecraft", cat="profit",
          notes="AFK high-XP finish to 99.", wiki=rc_w))
    add(m("rc_true_blood", "Runecraft", "True Blood Altar (Morytania)", 77, 99, xp=10.5, aph=3600,
          inputs=[("Pure essence", 1)], outputs=[("Blood rune", 1.6)],
          effort="Moderate", f2p=False, im=True, boost=True,
          quests=["Sins of the Father"], items=["Raiments of the Eye", "93 Agility shortcut"], outfit="runecraft", cat="profit",
          notes="Huge GP/hr profit Runecrafting with Raiments + Blood essence.", wiki=rc_w))
    add(m("rc_wrath", "Runecraft", "Wrath runes (DS2)", 95, 99, xp=8.0, aph=4200,
          inputs=[("Pure essence", 1)], outputs=[("Wrath rune", 1.6)],
          effort="Moderate", f2p=False, im=True, boost=True,
          quests=["Dragon Slayer II"], items=["Raiments of the Eye", "Mythical cape"], outfit="runecraft", cat="profit",
          notes="1.5M–2.5M+/hr profit at 95 Runecraft!", wiki=rc_w))

    # ======================= HUNTER =======================
    hnt_w = "https://oldschool.runescape.wiki/w/Hunter_training"
    add(m("hnt_birdhouses", "Hunter", "Birdhouse runs (Yew/Redwood)", 5, 99, xp=4200.0, aph=24.0,
          inputs=[("Yew logs", 4)], outputs=[("Crushed nest", 10)],
          effort="AFK", f2p=False, im=True, boost=True,
          quests=["Bone Voyage"], cat="profit",
          notes="1-minute run every 50 min = 100K+ effective XP/hr + huge profit from nests!", wiki="https://oldschool.runescape.wiki/w/Bird_house_trapping",
          curve=[[5, 18000], [34, 45000], [59, 75000], [74, 95000], [89, 115000]]))
    for slug, label, lv, max_lv, xph, eff, note, crv in [
        ("swamp_liz", "Swamp lizards", 29, 47, 45000, "Moderate", "Strong early active Hunter.", []),
        ("orange_sal", "Orange salamanders", 47, 59, 68000, "Moderate", "Fast desert salamanders.", []),
        ("red_sal", "Red salamanders", 59, 67, 92000, "Moderate", "Great bridge to Red chins/Rumours.", []),
        ("black_sal", "Black salamanders", 67, 80, 120000, "Moderate", "Quick Wilderness Hunter (low risk).", []),
        ("maniacal", "Maniacal monkeys (AFK)", 60, 99, 95000, "AFK", "One-click ultra-AFK Hunter XP!", [[60, 80000], [75, 95000], [90, 110000]]),
        ("rumours_expert", "Hunter Rumours (Expert/Master)", 72, 99, 145000, "Moderate", "Fun GP + Prayer shards + Guild Hunter outfit!", [[72, 120000], [91, 165000]]),
        ("red_chin", "Red chinchompas (Private ground)", 63, 99, 125000, "Moderate", "Fast XP + strong GP/hr (Western Hard).", [[63, 85000], [80, 130000], [90, 155000]]),
        ("black_chin", "Black chinchompas (Wildy)", 73, 99, 175000, "High / Tick-Manip", "Top XP + ~2M+/hr profit; watch for PKers.", [[73, 125000], [85, 175000], [95, 210000]]),
        ("herbiboar", "Herbiboar (Fossil Island)", 80, 99, 145000, "Low", "Chill XP + herbs (profit scales w/ Herblore!).", [[80, 125000], [90, 155000]]),
    ]:
        q = ["Monkey Madness II"] if slug == "maniacal" else (["Bone Voyage"] if slug == "herbiboar" else [])
        d = ["Western Provinces Hard"] if slug == "red_chin" else []
        add(m(f"hnt_{slug}", "Hunter", label, lv, max_lv, xp=float(xph), aph=1.0,
              effort=eff, f2p=False, im=True, boost=True, quests=q, diaries=d,
              cat="gathering", notes=note, wiki=hnt_w, curve=crv))

    # ======================= FARMING =======================
    farm_w = "https://oldschool.runescape.wiki/w/Farming_training"
    for slug, label, lv, xp_per_run, sapling, sq, note in [
        ("oak_trees", "Oak tree run (5 patches)", 15, 2336.0, "Oak sapling", 5, "Quick daily 15–30 Farming."),
        ("willow_trees", "Willow tree run (5 patches)", 30, 7282.0, "Willow sapling", 5, "Very cheap daily XP."),
        ("maple_trees", "Maple tree run (5 patches)", 45, 17017.0, "Maple sapling", 5, "Best budget tree run."),
        ("yew_trees", "Yew tree run (5 patches)", 60, 35349.0, "Yew sapling", 5, "Great XP/GP balance."),
        ("magic_trees", "Magic tree run (5 patches)", 75, 68840.0, "Magic sapling", 5, "Fastest regular tree XP."),
        ("papaya_trees", "Papaya fruit tree run (5×)", 57, 30672.0, "Papaya sapling", 5, "Almost free daily XP (often breaks even!)."),
        ("palm_trees", "Palm fruit tree run (5×)", 68, 50754.0, "Palm sapling", 5, "Great daily 99 Farming staple."),
        ("dragonfruit_trees", "Dragonfruit tree run (5×)", 81, 86675.0, "Dragonfruit sapling", 5, "Huge daily XP burst!"),
        ("mahog_trees", "Mahogany hardwood run (3×)", 55, 47160.0, "Mahogany sapling", 3, "INSANE GP/XP (~0.2 gp/xp!) every 3.5 days."),
        ("calquat", "Calquat + Redwood (daily)", 72, 12096.0, "Calquat sapling", 1, "Nearly free 12K XP/day!"),
    ]:
        add(m(f"farm_{slug}", "Farming", label, lv, 99, xp=xp_per_run, aph=10.0,
              inputs=[(sapling, sq)], effort="AFK", f2p=False, im=True, boost=True,
              outfit="farming", cat="runs", notes=f"{note} (Effective XP/hr reflects ~6 min active run time.)", wiki=farm_w))
    for slug, herb_label, lv, seed_name, herb_name, yield_avg in [
        ("ranarr", "Ranarr herb run (8 patches)", 32, "Ranarr seed", "Grimy ranarr weed", 66),
        ("toadflax", "Toadflax herb run (8 patches)", 38, "Toadflax seed", "Grimy toadflax", 68),
        ("avantoe", "Avantoe herb run (8 patches)", 50, "Avantoe seed", "Grimy avantoe", 68),
        ("kwuarm", "Kwuarm herb run (8 patches)", 56, "Kwuarm seed", "Grimy kwuarm", 68),
        ("snapdragon", "Snapdragon herb run (8 patches)", 62, "Snapdragon seed", "Grimy snapdragon", 68),
        ("torstol", "Torstol herb run (8 patches)", 85, "Torstol seed", "Grimy torstol", 68),
    ]:
        add(m(f"farm_herb_{slug}", "Farming", herb_label, lv, 99, xp=1800.0, aph=10.0,
              inputs=[(seed_name, 8), ("Ultracompost", 8)],
              outputs=[(herb_name, yield_avg)],
              effort="AFK", f2p=False, im=True, boost=True,
              items=["Magic secateurs"], outfit="farming", cat="profit",
              notes="Passive GP cheat code! ~250K–500K profit per 5-min run (Magic secateurs + Ultracompost).", wiki=farm_w))
    add(m("farm_tithe", "Farming", "Tithe Farm (Logavano 74+)", 34, 99, xp=95000.0, aph=1.0,
          effort="Moderate", f2p=False, im=True, boost=True, outfit="farming", cat="minigame",
          notes="Unlimited active Farming XP! Unlocks Seed box, Herb sack & Farmer's outfit.", wiki="https://oldschool.runescape.wiki/w/Tithe_Farm",
          curve=[[34, 42000], [54, 72000], [74, 105000]]))

    # ======================= SLAYER =======================
    sly_w = "https://oldschool.runescape.wiki/w/Slayer_training"
    for slug, label, lv, xph, eff, note, crv in [
        ("vannaka", "Vannaka / Mazchna (Early)", 1, 14000, "Low", "40–70 combat starter tasks.", []),
        ("konar", "Konar (Brimstone keys!)", 1, 24000, "Low", "75+ combat; steady extra GP from Brimstone keys.", []),
        ("nieve", "Nieve / Steve (Balanced)", 1, 32000, "Low", "85+ combat; strong canon/burst weights.", []),
        ("duradel", "Duradel / Kuradal (Meta XP)", 50, 58000, "Moderate", "100+ combat; extend Dust Devils/Nechs + block slow tasks!", [[50, 38000], [70, 52000], [85, 68000], [93, 78000]]),
        ("wildy_slayer", "Krystilia (Wilderness Slayer)", 1, 48000, "Moderate", "Larran's keys + 25 pts/task! Insane GP & XP.", [[1, 32000], [65, 52000], [85, 68000]]),
    ]:
        add(m(f"sly_{slug}", "Slayer", label, lv, 99, xp=float(xph), aph=1.0,
              effort=eff, f2p=False, im=True, boost=False, cat="combat", notes=note, wiki=sly_w, curve=crv))

    # ======================= COMBAT (ATK / STR / DEF / HP / RNG) =======================
    for sk in ["Attack", "Strength", "Defence"]:
        short = sk.lower()[:3]
        add(m(f"{short}_crabs", sk, "Ammonite / Gemstone Crabs (AFK)", 1, 99, xp=65000.0, aph=1.0,
              effort="AFK", f2p=False, im=True, boost=False, quests=["Bone Voyage"], cat="combat",
              notes="10-min ultra-AFK melee XP! Bring best str bonus gear.",
              curve=[[1, 18000], [40, 45000], [60, 65000], [80, 82000]]))
        add(m(f"{short}_scurrius", sk, "Scurrius (XP cheat code!)", 40, 99, xp=115000.0, aph=1.0,
              effort="Low", f2p=False, im=True, boost=False, items=["Bone mace / ratbane"], cat="combat",
              notes="Insane 100K–160K XP/hr with Bone Mace + teaches prayer switching!",
              curve=[[40, 75000], [60, 115000], [80, 145000]]))
        add(m(f"{short}_naguas", sk, "Sulphur Naguas (FREE supplies!)", 60, 99, xp=135000.0, aph=1.0,
              effort="AFK", f2p=False, im=True, boost=False, quests=["Perilous Moons"],
              items=["Dual macuahuitl / Glacial temotli"], cat="combat",
              notes="FREE prayer/super-combat potions inside dungeon! 120K–165K+ XP/hr!",
              curve=[[60, 95000], [75, 130000], [90, 160000]]))
        add(m(f"{short}_nmz", sk, "Nightmare Zone (Normal Rumble)", 70, 99, xp=95000.0, aph=1.0,
              effort="AFK", f2p=False, im=True, boost=False, items=["Absorptions + Overloads"], cat="combat",
              notes="20-min AFK melee XP + imbue points (Black mask / Berserker ring).",
              curve=[[70, 82000], [85, 105000], [92, 125000]]))
        add(m(f"{short}_f2p_spiders", sk, "Flesh Crawlers / Hill Giants (F2P)", 20, 99, xp=35000.0, aph=1.0,
              effort="AFK", f2p=True, im=True, boost=False, cat="combat",
              notes="Best F2P AFK melee XP (Rune scimitar / Bryophyta's staff).",
              curve=[[20, 16000], [45, 32000], [70, 48000]]))

    add(m("hp_passive", "Hitpoints", "Passive Combat / Chinning / Barrage", 10, 99, xp=100000.0, aph=1.0,
          effort="Low", f2p=True, im=True, boost=False, cat="combat",
          notes="1.33 HP XP per 1 damage dealt (trains fastest alongside Burst/Barrage/Chins).",
          curve=[[10, 22000], [50, 55000], [75, 105000], [90, 145000]]))

    # Ranged
    add(m("rng_crabs_dart", "Ranged", "Crabs w/ Mithril darts (AFK)", 20, 99, xp=1.8, aph=28000,
          inputs=[("Mithril dart", 0.25)], effort="AFK", f2p=False, im=True, boost=False,
          items=["Ava's accumulator / attractor"], cat="combat",
          notes="Super chill 10-min AFK; ~25% dart loss with Ava's (~50K–75K XP/hr)."))
    add(m("rng_scurrius", "Ranged", "Scurrius (Bone shortbow)", 50, 99, xp=110000.0, aph=1.0,
          effort="Low", f2p=False, im=True, boost=False, items=["Bone shortbow"], cat="combat",
          notes="100K–135K Ranged XP/hr cheap bossing!",
          curve=[[50, 75000], [70, 110000], [85, 130000]]))
    add(m("rng_red_chins", "Ranged", "Red chinchompas (MM2 Tunnels)", 65, 99, xp=420.0, aph=1200,
          inputs=[("Red chinchompa", 1)], effort="Low", f2p=False, im=True, boost=False,
          quests=["Monkey Madness II"], cat="combat",
          notes="500K–650K+ Ranged XP/hr cheat code! Fastest combat 99 in OSRS."))
    add(m("rng_black_chins", "Ranged", "Black chinchompas (MM2 Tunnels)", 73, 99, xp=560.0, aph=1200,
          inputs=[("Black chinchompa", 1)], effort="Low", f2p=False, im=True, boost=False,
          quests=["Monkey Madness II"], cat="combat",
          notes="670K–850K+ XP/hr! Costs more than Red chins."))
    add(m("rng_ogress", "Ranged", "Ogress Warriors (F2P Safespot)", 40, 99, xp=32000.0, aph=1.0,
          effort="AFK", f2p=True, im=True, boost=False, cat="combat",
          notes="Best F2P Ranged XP + rune/law/nature drops for pure profit!"))
    add(m("rng_venator", "Ranged", "Venator Bow (NMZ / Catacombs)", 80, 99, xp=125000.0, aph=1.0,
          effort="AFK", f2p=False, im=False, boost=False, items=["Venator bow"], cat="combat",
          notes="Ultra-AFK multi-target Ranged XP."))

    # ======================= SAILING =======================
    sai_w = "https://oldschool.runescape.wiki/w/Sailing_training"
    for slug, label, lv, max_lv, xph, eff, note, crv in [
        ("port_deliveries", "Port Tasks & Early Charting", 1, 35, 18000, "Low", "Complete early sea charting & port deliveries to unlock Barracuda Trials.", [[1, 8000], [15, 16000], [30, 26000]]),
        ("salvaging", "Shipwreck Salvaging (AFK)", 15, 99, 42000, "AFK", "Chill low-click AFK Sailing XP + salvaged supplies/loot.", [[15, 18000], [45, 38000], [70, 56000], [87, 72000]]),
        ("barracuda_early", "Barracuda Trials (Mid-tier)", 30, 65, 68000, "Moderate", "Fast timed sailing courses for strong XP/hr progression.", [[30, 48000], [50, 72000]]),
        ("barracuda_high", "Barracuda Trials (High-tier)", 65, 99, 135000, "High / Tick-Manip", "Top-tier active Sailing XP/hr with upgraded hull & sails.", [[65, 98000], [80, 135000], [92, 168000]]),
        ("bounties", "Deep-Sea Bounty Contracts", 45, 99, 55000, "Moderate", "Combat-hybrid Sailing contracts with solid GP rewards.", [[45, 38000], [70, 58000], [88, 76000]]),
    ]:
        add(m(f"sai_{slug}", "Sailing", label, lv, max_lv, xp=float(xph), aph=1.0,
              effort=eff, f2p=False, im=True, boost=False, cat="gathering",
              notes=note, wiki=sai_w, curve=crv))

    return methods


# ---------------------------------------------------------------------------
# Item resolution & High Alch candidate builder
# ---------------------------------------------------------------------------

def normalize_name(s: str) -> str:
    return re.sub(r"\s+", " ", s.strip().lower())


def build_dataset() -> dict[str, Any]:
    print("[1/5] Fetching GE item mapping & live prices...")
    mapping_raw = http_get_json(MAPPING_URL)
    latest_data = http_get_json(LATEST_URL).get("data", {})
    avg1h_data = {}
    try:
        avg1h_data = http_get_json(AVG_1H_URL).get("data", {})
    except Exception as exc:
        print(f"[warn] /1h fetch failed: {exc}", file=sys.stderr)

    name_to_item: dict[str, dict[str, Any]] = {}
    id_to_item: dict[int, dict[str, Any]] = {}
    for row in mapping_raw:
        iid = int(row["id"])
        name = str(row["name"]).strip()
        id_to_item[iid] = row
        key = normalize_name(name)
        if key not in name_to_item:
            name_to_item[key] = row

    def price_of(iid: int) -> int:
        if iid == 995:
            return 1
        q = latest_data.get(str(iid)) or {}
        hi = int(q.get("high") or 0)
        lo = int(q.get("low") or 0)
        if hi > 0 and lo > 0:
            return (hi + lo) // 2
        return hi or lo or int(id_to_item.get(iid, {}).get("value") or 0)

    def resolve_item(name: str) -> int:
        n = normalize_name(name)
        if n == "coins":
            return 995
        if n in name_to_item:
            return int(name_to_item[n]["id"])
        # Alias fallback for slight wiki naming differences
        aliases = {
            "feathers": "feather",
            "arrow shafts": "arrow shaft",
            "broad arrowheads": "broad arrowheads",
            "broad arrows": "broad arrows",
            "amethyst arrow": "amethyst arrow",
            "dragon arrow": "dragon arrow",
            "rune arrow": "rune arrow",
            "amethyst arrowtips": "amethyst arrowtips",
            "dragon arrowtips": "dragon arrowtips",
            "rune arrowtips": "rune arrowtips",
            "blessed bone shards": "blessed bone shards",
            "raw summer pie": "raw summer pie",
            "summer pie": "summer pie",
            "ensouled bloodveld head": "ensouled bloodveld head",
            "ensouled dragon head": "ensouled dragon head",
            "ensouled abyssal head": "ensouled abyssal head",
            "ensouled tzhaar head": "ensouled tzhaar head",
            "ensouled kalphite head": "ensouled kalphite head",
            "ensouled giant head": "ensouled giant head",
            "ensouled chaos druid head": "ensouled chaos druid head",
            "adamantite bar": "adamantite bar",
            "runite bar": "runite bar",
            "mithril dart": "mithril dart",
            "adamant dart": "adamant dart",
            "rune dart": "rune dart",
            "amethyst dart": "amethyst dart",
            "dragon dart": "dragon dart",
            "ruby bolts": "ruby bolts",
            "ruby bolts (e)": "ruby bolts (e)",
            "diamond bolts": "diamond bolts",
            "diamond bolts (e)": "diamond bolts (e)",
            "dragonstone bolts": "dragonstone bolts",
            "dragonstone bolts (e)": "dragonstone bolts (e)",
            "onyx bolts": "onyx bolts",
            "onyx bolts (e)": "onyx bolts (e)",
            "green dragon leather": "green dragon leather",
            "blue dragon leather": "blue dragon leather",
            "red dragon leather": "red dragon leather",
            "black dragon leather": "black dragon leather",
            "gold amulet (u)": "gold amulet (u)",
            "gold amulet": "gold amulet",
        }
        if n in aliases and aliases[n] in name_to_item:
            return int(name_to_item[aliases[n]]["id"])
        # Partial exact fallback for singular/plural
        if n.endswith("s") and n[:-1] in name_to_item:
            return int(name_to_item[n[:-1]]["id"])
        return -1

    print("[2/5] Scraping GE tax-exempt item list from OSRS Wiki...")
    exempt_names = scrape_tax_exempt_names()
    tax_exempt_ids: set[int] = {995}
    for nm in exempt_names:
        iid = resolve_item(nm)
        if iid > 0:
            tax_exempt_ids.add(iid)

    print("[3/5] Building & resolving training methods across all 24 skills...")
    raw_methods = build_raw_methods()
    referenced_ids: set[int] = {995, 561, 554}  # Coins, Nature rune, Fire rune
    missing_items: set[str] = set()
    methods: list[dict[str, Any]] = []

    for rm in raw_methods:
        inputs_resolved: list[list[Any]] = []
        outputs_resolved: list[list[Any]] = []
        for in_name, qty in rm.pop("raw_inputs"):
            iid = resolve_item(in_name)
            if iid <= 0:
                missing_items.add(in_name)
            else:
                referenced_ids.add(iid)
                inputs_resolved.append([iid, qty])
        for out_name, qty in rm.pop("raw_outputs"):
            iid = resolve_item(out_name)
            if iid <= 0:
                missing_items.add(out_name)
            else:
                referenced_ids.add(iid)
                outputs_resolved.append([iid, qty])
        rm["inputs"] = inputs_resolved
        rm["outputs"] = outputs_resolved
        methods.append(rm)

    if missing_items:
        print(f"[warn] Unresolved item names ({len(missing_items)}): {sorted(missing_items)}", file=sys.stderr)

    print("[4/5] Selecting liquid High Alch candidates from live GE data...")
    nat_price = max(50, price_of(561))
    alch_scored: list[tuple[float, int]] = []
    # Always include classic reliable alch staples
    staple_names = [
        "Rune platebody", "Rune platelegs", "Rune plateskirt", "Rune kiteshield",
        "Rune 2h sword", "Rune full helm", "Rune chainbody", "Rune battleaxe",
        "Rune warhammer", "Rune longsword", "Rune scimitar", "Rune pickaxe",
        "Adamant platebody", "Adamant platelegs", "Mithril platebody",
        "Green d'hide body", "Blue d'hide body", "Red d'hide body", "Black d'hide body",
        "Air battlestaff", "Water battlestaff", "Earth battlestaff", "Fire battlestaff",
        "Lava battlestaff", "Steam battlestaff", "Mystic air staff", "Mystic water staff",
        "Mystic earth staff", "Mystic fire staff", "Magic longbow", "Yew longbow",
        "Onyx bolts (e)", "Dragonstone bolts (e)", "Diamond bracelet", "Dragonstone bracelet",
        "Dragonstone ring", "Dragonstone necklace", "Dragon longsword", "Dragon battleaxe",
        "Dragon dagger", "Dragon mace", "Dragon scimitar", "Dragon plateskirt",
        "Dragon platelegs", "Rune halberd", "Rune hasta", "Rune spear",
        "Addy platebody", "Steel platebody", "Mithril kiteshield",
    ]
    staple_ids = {resolve_item(s) for s in staple_names if resolve_item(s) > 0}
    for iid, row in id_to_item.items():
        ha = int(row.get("highalch") or 0)
        limit = int(row.get("limit") or 0)
        if ha < 500 or limit < 20:
            continue
        q = latest_data.get(str(iid)) or {}
        buy = int(q.get("high") or 0)
        if buy <= 0 or buy > 250_000:
            continue
        h1 = avg1h_data.get(str(iid)) or {}
        vol = int(h1.get("highPriceVolume") or 0) + int(h1.get("lowPriceVolume") or 0)
        margin = ha - buy - nat_price
        if iid in staple_ids or (margin >= -250 and limit >= 70 and vol >= 20):
            score = margin + (vol * 0.15) + (1500 if iid in staple_ids else 0)
            alch_scored.append((score, iid))
    alch_scored.sort(key=lambda x: x[0], reverse=True)
    alch_ids: list[int] = []
    seen_alch: set[int] = set()
    for _, iid in alch_scored:
        if iid not in seen_alch:
            seen_alch.add(iid)
            alch_ids.append(iid)
            referenced_ids.add(iid)
        if len(alch_ids) >= 160:
            break

    items_out: dict[str, dict[str, Any]] = {}
    for iid in sorted(referenced_ids):
        if iid == 995:
            items_out["995"] = {"n": "Coins", "l": 0, "ha": 0, "p": 1, "m": 0}
            continue
        row = id_to_item.get(iid)
        if not row:
            continue
        items_out[str(iid)] = {
            "n": str(row.get("name", f"Item {iid}")),
            "l": int(row.get("limit") or 0),
            "ha": int(row.get("highalch") or 0),
            "p": price_of(iid),
            "m": 1 if row.get("members", True) else 0,
        }

    print("[5/5] Scraping Achievement Diaries & merging Quest requirements...")
    diary_goals = scrape_diary_goals()
    quest_goals = curated_quest_goals()
    all_goals = quest_goals + diary_goals

    return {
        "version": 1,
        "generatedAt": dt.datetime.now(dt.timezone.utc).strftime("%Y-%m-%dT%H:%M:%SZ"),
        "taxExemptIds": sorted(x for x in tax_exempt_ids if x in id_to_item or x == 995),
        "items": items_out,
        "alchIds": alch_ids,
        "methods": methods,
        "goals": all_goals,
    }


def main() -> None:
    dataset = build_dataset()
    os.makedirs(os.path.dirname(OUT_PATH), exist_ok=True)
    with open(OUT_PATH, "w", encoding="utf-8") as f:
        json.dump(dataset, f, separators=(",", ":"), ensure_ascii=False)
    size_kb = os.path.getsize(OUT_PATH) / 1024.0
    skill_counts: dict[str, int] = {}
    for meth in dataset["methods"]:
        skill_counts[meth["skill"]] = skill_counts.get(meth["skill"], 0) + 1
    print(f"Wrote {OUT_PATH} ({size_kb:.1f} KB)")
    print(f"  Skills covered: {len(skill_counts)}/24")
    print(f"  Training methods: {len(dataset['methods'])}")
    print(f"  Mapped GE items: {len(dataset['items'])}")
    print(f"  High Alch items: {len(dataset['alchIds'])}")
    print(f"  Tax-exempt IDs: {len(dataset['taxExemptIds'])}")
    print(f"  Goals (quests + diaries): {len(dataset['goals'])}")
    missing_skills = [s for s in SKILLS if s not in skill_counts]
    if missing_skills:
        print(f"[warn] Missing skills: {missing_skills}", file=sys.stderr)


if __name__ == "__main__":
    main()
