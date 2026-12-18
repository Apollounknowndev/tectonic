#!/usr/bin/env python3
"""Generate the grandeur biome clones, biome tags and surface-rule entries.

Each grandeur biome is a copy of a source biome: the pack's overridden JSON if
there is one, otherwise the vanilla one. The clone is then added everywhere its
source is named directly: vanilla, c: and pack biome tags, and the biome_is lists
of every overworld noise_settings surface rule. That keeps structures, spawns,
lakes and surface blocks working until each biome gets bespoke data.

Usage:
  scripts/gen_grandeur_biomes.py <dir with extracted vanilla + neoforge data/>

The directory must contain data/minecraft/... from the Minecraft 1.21.1 client jar
and data/c/... from the NeoForge universal jar. Re-running is safe: output is
regenerated, and existing grandeur entries are not duplicated.
"""
import json
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
PACK = ROOT / "common/src/main/resources/resourcepacks/tectonic"
DATA = PACK / "data"
NS = "grandeur"

# zone -> [flat, forest, elevated, weird, river_mesh], each (id, source)
ZONES = {
    "badlands": [("red_desert", "badlands"), ("wooded_badlands", "wooded_badlands"), ("mesa", "eroded_badlands"),
                 ("outbacks", "badlands"), ("canyon", "eroded_badlands")],
    "desert": [("desert", "desert"), ("oasis", "desert"), ("desert_hills", "desert"),
               ("dunes", "desert"), ("nile", "river")],
    "jungle": [("sparse_rainforest", "sparse_jungle"), ("tropical_rainforest", "jungle"), ("bamboo_grove", "bamboo_jungle"),
               ("jagged_jungle", "jungle"), ("tropical_mire", "mangrove_swamp")],
    "plains": [("grasslands", "plains"), ("oak_forest", "forest"), ("hills", "meadow"),
               ("pumpkin_pastures", "plains"), ("valley", "river")],
    "savanna": [("savanna", "savanna"), ("shrubland", "savanna"), ("plateaus", "savanna_plateau"),
                ("chaparrals", "windswept_savanna"), ("oxbow_savanna", "river")],
    "swamp": [("marsh", "swamp"), ("swamp", "swamp"), ("pocosin", "swamp"),
              ("mangrove_moors", "mangrove_swamp"), ("bog", "swamp")],
    "taiga": [("steppe", "windswept_hills"), ("boreal_forest", "taiga"), ("montane_forest", "windswept_forest"),
              ("redwood_forest", "old_growth_pine_taiga"), ("temperate_rainforest", "old_growth_spruce_taiga")],
    "tundra": [("tundra", "snowy_plains"), ("frozen_forest", "snowy_taiga"), ("alpine_slopes", "grove"),
               ("glacial_spires", "ice_spikes"), ("frozen_fjord", "frozen_river")],
}
MOUNTAINS = [("alpine_grove", "grove"), ("gravel_mountains", "windswept_gravelly_hills")]  # + montane_forest
ISLES = [("diorite_cliffs", "stony_shore"), ("gravel_beach", "beach"), ("archipelago", "beach")]

OCEANS = ["frozen_ocean", "deep_frozen_ocean", "cold_ocean", "deep_cold_ocean",
          "ocean", "deep_ocean", "lukewarm_ocean", "deep_lukewarm_ocean"]
PASSTHROUGH = ["dripstone_caves", "lush_caves", "deep_dark", "mushroom_fields",
               "beach", "snowy_beach", "stony_shore"]


def mc(b):
    return b if ":" in b else "minecraft:" + b


def write_json(path, obj):
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(json.dumps(obj, indent=2) + "\n")


def tag_entry_id(e):
    return e["id"] if isinstance(e, dict) else e


def main(vanilla):
    clones = {}  # grandeur id -> source id
    for zone, cols in ZONES.items():
        for b, src in cols:
            clones[f"{NS}:{b}"] = mc(src)
    for b, src in MOUNTAINS + ISLES:
        clones[f"{NS}:{b}"] = mc(src)
    by_source = {}
    for g, src in clones.items():
        by_source.setdefault(src, []).append(g)

    # 1. Biome JSONs
    for g, src in clones.items():
        name = src.split(":")[1]
        f = DATA / "minecraft/worldgen/biome" / f"{name}.json"
        if not f.exists():
            f = vanilla / "data/minecraft/worldgen/biome" / f"{name}.json"
        write_json(DATA / NS / "worldgen/biome" / f"{g.split(':')[1]}.json", json.loads(f.read_text()))

    # 2. grandeur tags
    tagdir = DATA / NS / "tags/worldgen/biome"
    for zone, cols in ZONES.items():
        write_json(tagdir / f"{zone}.json", {"values": [f"{NS}:{b}" for b, _ in cols]})
    write_json(tagdir / "mountains.json", {"values": [f"{NS}:{b}" for b, _ in MOUNTAINS] + [f"{NS}:montane_forest"]})
    write_json(tagdir / "isles.json", {"values": [f"{NS}:{b}" for b, _ in ISLES] + ["minecraft:beach", "minecraft:stony_shore"]})
    write_json(tagdir / "oceans.json", {"values": [mc(o) for o in OCEANS]})
    write_json(tagdir / "passthrough.json", {"values": [mc(b) for b in PASSTHROUGH]})
    write_json(tagdir / "land.json", {"values": [f"#{NS}:{z}" for z in ZONES] + [f"#{NS}:mountains", f"#{NS}:isles"]})

    # 3. Append clones to external tags (vanilla, c:) that name a source directly
    def additions(values):
        out = []
        ids = {tag_entry_id(e) for e in values}
        for e in values:
            for g in by_source.get(mc(tag_entry_id(e)) if not tag_entry_id(e).startswith("#") else "", []):
                if g not in ids and g not in out:
                    out.append(g)
        return out

    for ns in ("minecraft", "c"):
        base = vanilla / "data" / ns / "tags/worldgen/biome"
        for f in sorted(base.rglob("*.json")):
            rel = f.relative_to(base)
            add = additions(json.loads(f.read_text()).get("values", []))
            out = DATA / ns / "tags/worldgen/biome" / rel
            if add:
                write_json(out, {"replace": False, "values": add})
            elif out.exists():
                out.unlink()

    # 4. Pack-owned tags (arboria, tectonic) and roadweaver: edit in place
    owned = list((DATA).glob("*/tags/worldgen/biome/**/*.json"))
    owned += list((ROOT / "neoforge/src/main/resources/data").glob("*/tags/worldgen/biome/**/*.json"))
    for f in owned:
        if f.is_relative_to(DATA / NS) or f.is_relative_to(DATA / "minecraft") or f.is_relative_to(DATA / "c"):
            continue
        obj = json.loads(f.read_text())
        add = additions(obj.get("values", []))
        if add:
            obj["values"] += add
            write_json(f, obj)

    # 5. Surface rules: add clones next to their source in every biome_is list
    def patch(o):
        if isinstance(o, dict):
            if o.get("type") == "minecraft:biome":
                ids = o["biome_is"]
                for b in list(ids):
                    for g in by_source.get(mc(b), []):
                        if g not in ids:
                            ids.append(g)
            for v in o.values():
                patch(v)
        elif isinstance(o, list):
            for v in o:
                patch(v)

    for f in PACK.glob("**/minecraft/worldgen/noise_settings/*.json"):
        obj = json.loads(f.read_text())
        patch(obj.get("surface_rule"))
        write_json(f, obj)

    print(f"{len(clones)} biomes cloned")


if __name__ == "__main__":
    main(Path(sys.argv[1]))
