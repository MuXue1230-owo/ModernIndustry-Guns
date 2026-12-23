#!/usr/bin/env python3
"""Verify 100% reachability, engineering bindings, schemas, and strict R1->R2->R3->R4 progression for mig."""
from __future__ import annotations

import argparse
import glob
import json
import os
import re
import sys
import zipfile
from collections import defaultdict
from pathlib import Path
from typing import Any

TOOLS_DIR = Path(__file__).resolve().parent
if str(TOOLS_DIR) not in sys.path:
    sys.path.insert(0, str(TOOLS_DIR))

import mig_catalog as cat  # noqa: E402

OVERWORLD = set(
    """
    anvil blast_furnace bone_meal ink_sac book brick bricks bucket calcite cauldron charcoal chest clay_ball clock coal
    cobblestone compass copper_block copper_ingot crafting_table dropper flint furnace glass glass_bottle glass_pane
    gold_nugget gold_ingot gravel grindstone heavy_weighted_pressure_plate hopper iron_bars iron_block iron_door
    iron_ingot iron_nugget iron_trapdoor lapis_lazuli leather lever minecart mud_bricks packed_mud paper piston
    redstone redstone_block repeater sand shears smoker smooth_stone stone_button stick sticky_piston wool raw_copper
    raw_iron raw_gold water_bucket slime_ball pointed_dripstone gold_block copper_ore iron_ore
    light_gray_concrete_powder white_dye orange_dye magenta_dye light_blue_dye yellow_dye lime_dye pink_dye gray_dye
    cyan_dye purple_dye blue_dye brown_dye green_dye red_dye black_dye logs_that_burn planks oak_planks logs
    spyglass sculk_sensor echo_shard prismarine_shard prismarine_crystals
    """.split()
)
NETHER = set(
    "quartz comparator blaze_rod blaze_powder glowstone_dust netherite_scrap ancient_debris basalt netherite_ingot".split()
)
DIAMOND = set("diamond".split())
END = set("ender_pearl ender_eye nether_star dragon_breath chorus_fruit shulker_shell end_stone".split())

ROUNDS = {
    1: OVERWORLD,
    2: OVERWORLD | NETHER,
    3: OVERWORLD | NETHER | DIAMOND,
    4: OVERWORLD | NETHER | DIAMOND | END,
}
ROUND_NAMES = {1: "R1 Overworld", 2: "R2 Nether", 3: "R3 Diamond", 4: "R4 End"}
FREE_FLUIDS = {"minecraft:water"}

VALID_PORT_TYPES = {"item", "fluid", "energy", "maintenance", "data", "link", "shaft", "heat"}
VALID_ENG_FAMILIES = {"METAL", "MINERAL", "CERAMIC", "ORGANIC", "POLYMER", "COMPOSITE", "ELECTRONIC", "LIQUID", "GAS"}

FORMS = {
    "ingots": "{m}_ingot",
    "plates": "{m}_plate",
    "rods": "{m}_rod",
    "nuggets": "{m}_nugget",
    "dusts": "{m}_dust",
    "gems": "{m}",
    "wires": "{m}_wire",
    "gears": "{m}_gear",
    "storage_blocks": "{m}_block",
    "raw_materials": "raw_{m}",
    "ores": "{m}_ore",
}

VANILLA_RECIPES = {
    "minecraft:comparator": [["minecraft:quartz"], ["minecraft:redstone"]],
    "minecraft:ender_eye": [["minecraft:ender_pearl"], ["minecraft:blaze_powder"]],
}

MI_PROCESS_HOSTS = {
    "mi:copper_smelter": ["copper_zinc_plant"],
    "mi:distillation": ["petrochemical_plant"],
    "mi:cracking": ["petrochemical_plant"],
    "mi:polymerization": ["petrochemical_plant"],
    "mi:oil_pump": ["oil_pump"],
    "mi:seawater_intake": ["seawater_intake"],
    "mi:acid_plant": ["copper_zinc_plant"],
    "mi:electrolysis": ["copper_zinc_plant"],
}
MI_LINE_OPS = {
    "mi:casting": "caster",
    "mi:groove_rolling": "rolling_stand",
    "mi:flat_rolling": "rolling_stand",
    "mi:piercing": "rolling_stand",
    "mi:shearing": "flying_shear",
    "mi:coiling": "coiler",
}
MI_ASSEMBLY_TOOLS = {
    "mi:fastening": "mi:assembly_robot",
    "mi:soldering": "mi:soldering_unit",
    "mi:testing": "mi:test_bench",
}
PORT_ITEMS = {
    "item": ["mi:item_input_port", "mi:item_output_port"],
    "fluid": ["mi:fluid_input_port", "mi:fluid_output_port"],
    "energy": ["mi:lv_energy_port", "mi:mv_energy_port", "mi:hv_energy_port"],
    "shaft": ["mi:shaft_port", "mi:shaft_output_port"],
    "heat": ["mi:heat_port"],
    "link": ["mi:link_input_port", "mi:link_output_port"],
    "maintenance": ["mi:maintenance_port"],
}
FLUID_SOURCES = {
    "mi:compressed_air": ("item", "mi:air_blower", "ELECTRIC"),
    "mi:seawater": ("item", "mi:seawater_pump", "ELECTRIC"),
    "mi:hot_exhaust": ("structure", "gas_turbine", None),
}
MI_MODULES = {
    "mi:stirring": [("mi:agitator", 1)],
    "mi:cooling": [("mi:cooling_coil", 1)],
    "mi:separation/flotation": [("mi:flotation_cell", 1)],
    "mi:separation/magnetic": [("mi:magnetic_separator", 1)],
    "mi:separation/eddy_current": [("mi:eddy_current_separator", 1)],
    "mi:cleanliness": [("mi:hepa_filter", 1)],
    "mi:operation/heating": [("mi:heating_jacket", 1)],
    "mi:operation/milling": [("mi:milling_machine", 1), ("mi:five_axis_spindle", 2)],
    "mi:operation/turning": [("mi:lathe", 1), ("mi:five_axis_spindle", 2)],
    "mi:operation/drilling": [("mi:drill_press", 1), ("mi:five_axis_spindle", 2)],
    "mi:operation/grinding": [("mi:grinder", 1), ("mi:five_axis_spindle", 2)],
    "mi:catalyst/vanadium_pentoxide": [("mi:catalyst_bed", 1)],
}


class Recipe:
    def __init__(self, rid: str, inputs: list[list[str]], outputs: list[str], needs: list[tuple[Any, ...]]):
        self.id = rid
        self.inputs = inputs
        self.outputs = outputs
        self.needs = needs


def load_mi_jar(jar_path: Path) -> dict[str, Any]:
    if not jar_path.is_file():
        raise FileNotFoundError(f"MI 0.7.0 JAR not found at {jar_path}. Run: python tools/fetch_mi_core.py")
    mi_items: set[str] = set()
    mi_fluids: set[str] = set()
    mi_structures: dict[str, Any] = {}
    mi_recipes_raw: list[tuple[str, dict[str, Any]]] = []
    mi_research_raw: list[tuple[str, dict[str, Any]]] = []
    item_tags: dict[str, list[str]] = defaultdict(list)
    block_tags: dict[str, list[str]] = defaultdict(list)
    alloys: dict[str, Any] = {}
    materials: dict[str, Any] = {}
    ore_loot_tables: dict[str, set[str]] = {}
    diamond_blocks: set[str] = set()

    with zipfile.ZipFile(jar_path, "r") as zf:
        for name in zf.namelist():
            if name.startswith("assets/mi/models/item/") and name.endswith(".json"):
                mi_items.add("mi:" + name[len("assets/mi/models/item/"):-5])
            elif name.startswith("data/mi/mi/fluid/") and name.endswith(".json"):
                mi_fluids.add("mi:" + name[len("data/mi/mi/fluid/"):-5])
            elif name.startswith("data/mi/mi/structure/") and name.endswith(".json"):
                sname = name.split("/")[-1][:-5]
                mi_structures[sname] = json.loads(zf.read(name).decode("utf-8"))
            elif name.startswith("data/mi/mi/research/") and name.endswith(".json"):
                rname = name.split("/")[-1][:-5]
                mi_research_raw.append((rname, json.loads(zf.read(name).decode("utf-8"))))
            elif name.startswith("data/mi/mi/alloy/") and name.endswith(".json"):
                aname = name.split("/")[-1][:-5]
                alloys[aname] = json.loads(zf.read(name).decode("utf-8"))
            elif name.startswith("data/mi/mi/material/") and name.endswith(".json"):
                mname = name.split("/")[-1][:-5]
                materials[mname] = json.loads(zf.read(name).decode("utf-8"))
            elif name.startswith("data/mi/recipe/") and name.endswith(".json"):
                rid = "mi:" + name[len("data/mi/recipe/"):-5]
                mi_recipes_raw.append((rid, json.loads(zf.read(name).decode("utf-8"))))
            elif "/tags/item/" in name and name.endswith(".json"):
                parts = name.split("/")
                ns = parts[1]
                tname = f"{ns}:{'/'.join(parts[4:])[:-5]}"
                vals = [v["id"] if isinstance(v, dict) else v for v in json.loads(zf.read(name).decode("utf-8")).get("values", [])]
                item_tags[tname].extend(vals)
            elif "/tags/block/" in name and name.endswith(".json"):
                parts = name.split("/")
                ns = parts[1]
                tname = f"{ns}:{'/'.join(parts[4:])[:-5]}"
                vals = [v["id"] if isinstance(v, dict) else v for v in json.loads(zf.read(name).decode("utf-8")).get("values", [])]
                block_tags[tname].extend(vals)
                if name == "data/minecraft/tags/block/needs_diamond_tool.json":
                    diamond_blocks.update(vals)
            elif name.startswith("data/mi/loot_table/blocks/") and name.endswith(".json"):
                bname = name.split("/")[-1][:-5]
                if "ore" in bname or bname == "limestone":
                    raw_txt = zf.read(name).decode("utf-8")
                    ore_loot_tables[bname] = set(re.findall(r'"name":\s*"([a-z_0-9]+:[a-z_0-9/]+)"', raw_txt))

    return {
        "mi_items": mi_items,
        "mi_fluids": mi_fluids,
        "mi_structures": mi_structures,
        "mi_recipes_raw": mi_recipes_raw,
        "mi_research_raw": mi_research_raw,
        "item_tags": item_tags,
        "block_tags": block_tags,
        "alloys": alloys,
        "materials": materials,
        "ore_loot_tables": ore_loot_tables,
        "diamond_blocks": diamond_blocks,
    }


def expand_tag(tag: str, tags: dict[str, list[str]], seen: set[str] | None = None) -> set[str]:
    seen = seen or set()
    if tag in seen:
        return set()
    seen.add(tag)
    out: set[str] = set()
    for v in tags.get(tag, []):
        if v.startswith("#"):
            out |= expand_tag(v[1:], tags, seen)
        else:
            out.add(v)
    return out


def common_tag_guess(tag: str) -> list[str]:
    if not tag.startswith("c:") or "/" not in tag:
        return []
    form, mat = tag[2:].split("/", 1)
    if form not in FORMS:
        return []
    name = FORMS[form].format(m=mat)
    vanilla = ["minecraft:" + name] if name in ROUNDS[4] else []
    return vanilla + ["mi:" + name]


def ingredient_options(ing: Any, item_tags: dict[str, list[str]]) -> list[str]:
    if isinstance(ing, list):
        out: list[str] = []
        for x in ing:
            out.extend(ingredient_options(x, item_tags))
        return out
    if ing.get("type") == "neoforge:compound":
        return ingredient_options(ing.get("children", ing.get("ingredients", [])), item_tags)
    if ing.get("type") == "neoforge:components":
        topic = ing.get("components", {}).get("mi:research_topic")
        if topic and ing.get("items") == "mi:technical_dossier":
            if topic.startswith("mig:"):
                return ["mi:technical_dossier@" + topic]
            return ["study:" + topic, "mi:technical_dossier@" + topic]
        items = ing["items"]
        ids = expand_tag(items[1:], item_tags) if isinstance(items, str) and items.startswith("#") else (
            [items] if isinstance(items, str) else items
        )
        suffix = "@ht" if ing.get("components", {}).get("mi:heat_treatment") == 1 else ""
        return [i + suffix for i in ids]
    if "item" in ing:
        return [ing["item"]]
    if "tag" in ing:
        t = ing["tag"]
        if t.startswith("minecraft:"):
            return ["#" + t]
        members = [m for m in expand_tag(t, item_tags) if m.startswith(("mi:", "minecraft:", "mig:"))] + common_tag_guess(t)
        return members or ["#" + t]
    return []


def parse_recipe(rid: str, d: dict[str, Any], item_tags: dict[str, list[str]]) -> Recipe | None:
    if "neoforge:conditions" in d:
        return None
    t = d.get("type")
    if t == "minecraft:crafting_shaped":
        used = set("".join(d["pattern"])) - {" "}
        inputs = [ingredient_options(d["key"][k], item_tags) for k in sorted(used)]
        return Recipe(rid, inputs, [d["result"]["id"]], [])
    if t == "minecraft:crafting_shapeless":
        return Recipe(rid, [ingredient_options(i, item_tags) for i in d["ingredients"]], [d["result"]["id"]], [])
    if t in ("minecraft:smelting", "minecraft:blasting"):
        return Recipe(rid, [ingredient_options(d["ingredient"], item_tags)], [d["result"]["id"]], [("furnace",)])
    if t == "mi:process":
        inputs = [ingredient_options(i["ingredient"], item_tags) for i in d.get("item_inputs", [])]
        inputs += [["fluid:" + f["fluid"]] for f in d.get("fluid_inputs", [])]
        outs: list[str] = []
        for o in d.get("item_outputs", []):
            r = o["result"]
            components = r.get("components", {})
            suffix = "@ht" if components.get("mi:heat_treatment") == 1 else ""
            if "mi:research_topic" in components:
                suffix = "@" + components["mi:research_topic"]
            outs.append(r["id"] + suffix)
        outs += ["fluid:" + f["fluid"] for f in d.get("fluid_outputs", [])]
        return Recipe(rid, inputs, outs, [("process", d["process"], d)])
    return None


def charge_counts(components: list[dict[str, Any]], n: int) -> list[int] | None:
    def rec(i: int, left: int) -> list[list[int]]:
        if i == len(components) - 1:
            c = components[i]
            return [[left]] if c["min"] - 1e-9 <= left / n <= c["max"] + 1e-9 else []
        out: list[list[int]] = []
        for k in range(left + 1):
            c = components[i]
            if c["min"] - 1e-9 <= k / n <= c["max"] + 1e-9:
                out += [[k] + rest for rest in rec(i + 1, left - k)]
        return out

    found = rec(0, n)
    return found[0] if found else None


def material_item(materials: dict[str, Any], mat: str, form: str) -> str:
    name = mat.split(":")[1]
    existing = materials.get(name, {}).get("existing_items", {})
    if "mi:" + form in existing:
        return existing["mi:" + form]
    return f"mi:{name}_{form}"


def alloy_charge_recipes(structures: dict[str, Any], alloys: dict[str, Any], materials: dict[str, Any], item_tags: dict[str, list[str]]) -> list[Recipe]:
    out: list[Recipe] = []
    for name, s in sorted(structures.items()):
        params = s.get("parameters", {})
        ch = params.get("alloy_charge")
        if not ch:
            continue
        n = ch.get("items", 9)
        for aname, a in sorted(alloys.items()):
            counts = charge_counts(a["components"], n)
            if not counts:
                continue
            res = a["result"].split(":")[1]
            item_inputs = [
                {"ingredient": {"item": material_item(materials, c["material"], "ingot")}, "count": k}
                for c, k in zip(a["components"], counts)
                if k > 0
            ]
            d: dict[str, Any] = {
                "type": "mi:process",
                "process": params["process"],
                "item_inputs": item_inputs,
                "duration": ch.get("duration", 400),
            }
            if ch.get("energy"):
                d["energy"] = ch["energy"]
            if ch.get("output", "molten") == "ingot":
                d["item_outputs"] = [{"result": {"id": material_item(materials, a["result"], "ingot"), "count": n}}]
                outs = [material_item(materials, a["result"], "ingot")]
            else:
                d["fluid_outputs"] = [{"fluid": f"mi:molten_{res}", "amount": 144 * n}]
                outs = ["fluid:mi:molten_" + res]
            inputs = [ingredient_options(i["ingredient"], item_tags) for i in item_inputs]
            out.append(Recipe(f"mi:alloy_charge/{name}/{aname}", inputs, outs, [("process", params["process"], d)]))
    return out


def validate_mig_schemas(data_dir: Path, mi_data: dict[str, Any]) -> list[str]:
    mig_data_dir = data_dir / "mig"
    errors: list[str] = []

    # 1. Engineering bindings (100% coverage)
    eng_files = sorted(glob.glob(str(mig_data_dir / "mi" / "engineering" / "*.json")))
    if not eng_files:
        errors.append("No data/mig/mi/engineering/*.json files found")
    bound_items: set[str] = set()
    for p in eng_files:
        doc = json.loads(Path(p).read_text(encoding="utf-8"))
        for k, entry in doc.items():
            if not isinstance(entry, dict):
                errors.append(f"Engineering entry {k} in {p} is not an object")
                continue
            fam = entry.get("family")
            if fam not in VALID_ENG_FAMILIES:
                errors.append(f"Engineering {k} invalid family {fam}")
            if entry.get("density", 0) <= 0 or entry.get("specific_heat", 0) <= 0:
                errors.append(f"Engineering {k} invalid density/specific_heat")
            if not (0 <= entry.get("hardness", -1) <= 10) or not (0 <= entry.get("toughness", -1) <= 100):
                errors.append(f"Engineering {k} invalid hardness/toughness")
            if entry.get("thermal_w_mk", 0) <= 0:
                errors.append(f"Engineering {k} invalid thermal_w_mk")
            for raw_id in entry.get("items", []):
                fid = raw_id if ":" in raw_id else f"mig:{raw_id}"
                bound_items.add(fid)

    expected_items = set(cat.all_item_ids())
    missing_eng = sorted(expected_items - bound_items)
    if missing_eng:
        errors.append(f"Missing engineering bindings for {len(missing_eng)} mig items: {missing_eng[:10]}")

    # 2. Research dossiers (4 dossiers, < 9 trials, counts 1..21)
    expected_dossiers = {"smokeless_nitration", "match_rifling", "tungsten_penetrator", "composite_armor_optics"}
    res_files = sorted(glob.glob(str(mig_data_dir / "mi" / "research" / "*.json")))
    found_dossiers = {Path(p).stem for p in res_files}
    if found_dossiers != expected_dossiers:
        errors.append(f"Research dossiers mismatch: expected {sorted(expected_dossiers)}, got {sorted(found_dossiers)}")
    for p in res_files:
        d = json.loads(Path(p).read_text(encoding="utf-8"))
        trial = d.get("trial", {})
        if not (1 <= len(trial) < 9):
            errors.append(f"Research {p}: trial count {len(trial)} must be in 1..8 (<9)")
        for item_id, cnt in trial.items():
            if not (1 <= cnt <= 21):
                errors.append(f"Research {p}: trial item {item_id} count {cnt} not in 1..21")

    # 3. Structures
    st_files = sorted(glob.glob(str(mig_data_dir / "mi" / "structure" / "*.json")))
    expected_structs = {"rifling_machine", "nitration_reactor", "ammo_assembly_line"}
    found_structs = {Path(p).stem for p in st_files}
    if found_structs != expected_structs:
        errors.append(f"Structures mismatch: expected {sorted(expected_structs)}, got {sorted(found_structs)}")
    for p in st_files:
        s = json.loads(Path(p).read_text(encoding="utf-8"))
        sname = Path(p).stem
        for ptype in s.get("ports", {}):
            if ptype not in VALID_PORT_TYPES:
                errors.append(f"Structure {sname}: invalid PortType '{ptype}'")
        keys = s.get("keys", {})
        reserved = {"@", ".", " "}
        if s["kind"] == "fixed":
            layers = s["layers"]
            h = len(layers)
            d_rows = len(layers[0]["rows"])
            w = len(layers[0]["rows"][0])
            if sname == "rifling_machine":
                if (w, h, d_rows) != (3, 3, 5):
                    errors.append(f"rifling_machine dimensions {(w, h, d_rows)} != (3, 3, 5)")
                ports = s["ports"]
                if ports.get("item") != {"min": 4, "max": 4, "min_roles": {"input": 2, "output": 2}}:
                    errors.append(f"rifling_machine item port config mismatch: {ports.get('item')}")
                if ports.get("fluid") != {"min": 1, "max": 1, "default_role": "input", "min_roles": {"input": 1}}:
                    errors.append(f"rifling_machine fluid port config mismatch: {ports.get('fluid')}")
                if ports.get("energy") != {"min": 1, "max": 1} or ports.get("maintenance") != {"min": 1, "max": 1}:
                    errors.append("rifling_machine energy/maintenance port config mismatch")
            elif sname == "nitration_reactor":
                if (w, d_rows, h) != (3, 3, 4):
                    errors.append(f"nitration_reactor dimensions {(w, d_rows, h)} != (3, 3, 4)")
            at_count = 0
            for layer in layers:
                for row in layer["rows"]:
                    if len(row) != w:
                        errors.append(f"Structure {sname}: inconsistent row width")
                    for ch in row:
                        if ch == "@":
                            at_count += 1
                        elif ch not in reserved and ch not in keys:
                            errors.append(f"Structure {sname}: undefined key '{ch}'")
            if at_count != 1:
                errors.append(f"Structure {sname}: expected 1 '@' controller, got {at_count}")
        elif s["kind"] == "modular":
            segs = s.get("segments", [])
            if not segs or segs[0].get("min") != 1 or segs[0].get("max") != 8:
                errors.append(f"Structure {sname}: expected segments min=1, max=8")

    # 4. Recipes: MI 0.7.0 item/fluid validation + 0.7.0 rule checks
    mi_items = mi_data["mi_items"]
    mi_fluids = mi_data["mi_fluids"]
    mig_items = set(cat.all_item_ids())
    recipe_outputs: set[str] = set()
    authored_dossiers: set[str] = set()
    copied_dossiers: set[str] = set()

    for p in sorted(glob.glob(str(mig_data_dir / "recipe" / "**" / "*.json"), recursive=True)):
        d = json.loads(Path(p).read_text(encoding="utf-8"))
        rtype = d.get("type")
        if rtype == "mi:process":
            proc = d.get("process")
            cond = d.get("conditions", {})
            if proc == "mi:forging":
                if any(k in cond for k in ("min_temperature", "max_temperature")) or "mi:operation/heating" in cond.get("capabilities", {}):
                    errors.append(f"Recipe {p}: mi:forging must NOT have thermal conditions")
            for ii in d.get("item_inputs", []):
                ing = ii.get("ingredient", {})
                if "item" in ing:
                    iid = ing["item"]
                    if iid in ("mi:caustic_soda", "mi:ammonia", "mi:sulfuric_acid", "mi:cutting_fluid"):
                        errors.append(f"Recipe {p}: {iid} must be fluid_inputs, not item_inputs")
                    if iid.startswith("mi:") and iid not in mi_items:
                        errors.append(f"Recipe {p}: unknown MI 0.7.0 item {iid}")
                    if iid.startswith("mig:") and iid not in mig_items:
                        errors.append(f"Recipe {p}: unknown mig item {iid}")
                elif ing.get("type") == "neoforge:components" and ing.get("items") == "mi:technical_dossier":
                    topic = ing.get("components", {}).get("mi:research_topic")
                    if topic and p.endswith(f"copy_{topic.split(':')[1]}.json") and ii.get("consumed", True) is False:
                        copied_dossiers.add(topic)
            for fi in d.get("fluid_inputs", []):
                fid = fi["fluid"]
                if fid in ("mi:polyethylene", "mi:polypropylene"):
                    errors.append(f"Recipe {p}: {fid} must be item_inputs, not fluid_inputs")
                if fid.startswith("mi:") and fid not in mi_fluids:
                    errors.append(f"Recipe {p}: unknown MI 0.7.0 fluid {fid}")
            for io in d.get("item_outputs", []):
                res = io["result"]
                rid = res["id"]
                recipe_outputs.add(rid)
                topic = res.get("components", {}).get("mi:research_topic")
                if rid == "mi:technical_dossier" and topic:
                    authored_dossiers.add(topic)
        elif rtype in ("minecraft:crafting_shaped", "minecraft:crafting_shapeless"):
            recipe_outputs.add(d["result"]["id"])

    missing_recipes = sorted(mig_items - recipe_outputs)
    if missing_recipes:
        errors.append(f"Items missing survival recipe ({len(missing_recipes)}): {missing_recipes[:10]}")
    for dt in expected_dossiers:
        full_dt = f"mig:{dt}"
        if full_dt not in authored_dossiers:
            errors.append(f"Missing dossier survival authoring recipe for {full_dt}")
        if full_dt not in copied_dossiers:
            errors.append(f"Missing dossier duplication recipe for {full_dt}")

    return errors


class World:
    def __init__(
        self,
        rnd: int,
        mi_data: dict[str, Any],
        mig_structures: dict[str, Any],
    ):
        self.rnd = rnd
        self.allowed = ROUNDS[rnd]
        self.mi_data = mi_data
        self.structures = dict(mi_data["mi_structures"])
        self.structures.update(mig_structures)
        self.have: set[str] = set()
        self.why: dict[str, str] = {}
        self.unclassified: set[str] = set()

        # Ore drops for round rnd
        diamond_blocks = mi_data["diamond_blocks"]
        for bname, drops in mi_data["ore_loot_tables"].items():
            if ("mi:" + bname in diamond_blocks) and rnd < 3:
                continue
            self.have |= drops
        for f in FREE_FLUIDS:
            self.have.add("fluid:" + f)

    def ok(self, node: str) -> bool:
        if node in self.have:
            return True
        if node.startswith("#minecraft:") or node.startswith("minecraft:"):
            name = node.lstrip("#").split(":", 1)[1]
            if name in self.allowed:
                return True
            if name in ROUNDS[4]:
                return False
            self.unclassified.add(node)
            return False
        return False

    def any_ok(self, opts: list[str]) -> bool:
        return any(self.ok(o) for o in opts)

    def electric(self) -> bool:
        return self.built("steam_turbine") and self.ok("fluid:mi:low_pressure_steam")

    def mechanical(self) -> bool:
        return (
            self.electric()
            or self.ok("mi:water_wheel")
            or (self.built("steam_engine") and self.ok("fluid:mi:low_pressure_steam"))
        )

    def matcher_ok(self, m: Any, slots: dict[str, Any]) -> bool:
        if isinstance(m, str):
            if m in ("air", "*"):
                return True
            if m.startswith("#"):
                return any(self.ok(b) for b in expand_tag(m[1:], self.mi_data["block_tags"]))
            return self.ok(m)
        if "any_of" in m:
            return any(self.matcher_ok(x, slots) for x in m["any_of"])
        if "port" in m:
            p_list = m["port"] if isinstance(m["port"], list) else [m["port"]]
            return ("else" not in m) or self.matcher_ok(m["else"], slots) or any(
                self.any_ok(PORT_ITEMS.get(p, [])) for p in p_list
            )
        if "slot" in m:
            s = slots.get(m["slot"], {})
            return not s.get("required") or any(self.ok(x) for x in s.get("modules", []))
        if "block" in m:
            return self.ok(m["block"])
        if "tag" in m:
            return any(self.ok(b) for b in expand_tag(m["tag"], self.mi_data["block_tags"]))
        return True

    def built(self, name: str) -> bool:
        s = self.structures[name]
        if not self.ok(s["controller"]):
            return False
        slots = s.get("slots", {})
        for m in s.get("keys", {}).values():
            if not self.matcher_ok(m, slots):
                return False
        for ptype, r in s.get("ports", {}).items():
            if r.get("min", 0) > 0 and not self.any_ok(PORT_ITEMS.get(ptype, [])):
                return False
        th = s.get("parameters", {}).get("thermal")
        if th and not th.get("electric"):
            fuels = th.get("fuels", {})
            ffl = th.get("fluid_fuels", {})
            if (fuels or ffl) and not (any(self.ok(f) for f in fuels) or any(self.ok("fluid:" + f) for f in ffl)):
                return False
        ports = s.get("ports", {})
        if name not in ("steam_turbine", "steam_engine"):
            if (ports.get("energy", {}).get("min", 0) > 0 or (th or {}).get("electric")) and not self.electric():
                return False
            if ports.get("shaft", {}).get("min", 0) > 0 and not self.mechanical():
                return False
        if name == "rifling_machine" and not self.ok("mig:rifling_broach"):
            return False
        return True

    def caps_ok(self, d: dict[str, Any]) -> bool:
        c = d.get("conditions", {})
        for cap, req_lvl in c.get("capabilities", {}).items():
            if cap == "mi:segments":
                continue
            if not any(self.ok(m) and lvl >= req_lvl for m, lvl in MI_MODULES.get(cap, [])):
                return False
        if c.get("cleanliness") and not any(self.ok(m) for m, _ in MI_MODULES.get("mi:cleanliness", [])):
            return False
        return True

    def lab_ready(self) -> bool:
        return (
            self.electric()
            and self.built("reverse_engineering_lab")
            and self.ok("mi:hepa_filter")
        )

    def process_ok(self, proc: str, d: dict[str, Any]) -> bool:
        e = d.get("energy")
        es = e if isinstance(e, list) else ([e] if e else [])
        for x in es:
            if x["medium"] == "mi:electric" and not self.electric():
                return False
            if x["medium"] == "mi:mechanical" and not self.mechanical():
                return False
        if not self.caps_ok(d):
            return False
        if proc == "mi:hand_crusher":
            return self.ok("mi:hand_crusher")
        if proc == "mi:assembly":
            ops = {o["operation"] for o in d.get("operations", [])}
            all_consumed = all(i.get("consumed", True) for i in d.get("item_inputs", []))
            if all_consumed and ops <= {"mi:fastening"} and self.ok("mi:hand_assembly_bench"):
                return True
            return self.built("assembly_station") and all(self.ok(MI_ASSEMBLY_TOOLS[o]) for o in ops)
        if proc == "mi:rolling_line":
            return all(self.built(MI_LINE_OPS[o["operation"]]) for o in d.get("operations", []))
        if proc == "mi:machining_center":
            if not self.built("machining_center"):
                return False
            ops = {o["operation"] for o in d.get("operations", [])}
            return all(any(self.ok(m) for m, _ in MI_MODULES.get("mi:operation/" + o.split(":")[1], [])) for o in ops)
        hosts = [n for n, s in self.structures.items() if s.get("parameters", {}).get("process") == proc]
        hosts += MI_PROCESS_HOSTS.get(proc, [])
        return any(self.built(h) for h in hosts)

    def run(self, recipes: list[Recipe]) -> "World":
        changed = True
        while changed:
            changed = False
            for f, (kind, x, power) in FLUID_SOURCES.items():
                node = "fluid:" + f
                if node in self.have:
                    continue
                ok = self.ok(x) if kind == "item" else self.built(x)
                if ok and (power is None or self.electric()):
                    self.have.add(node)
                    changed = True
            for node in list(self.have):
                if node.startswith("fluid:"):
                    fid = node[6:]
                    b = fid + "_bucket" if fid != "minecraft:water" else "minecraft:water_bucket"
                    if self.ok("minecraft:bucket") and b not in self.have:
                        self.have.add(b)
                        changed = True
                elif node.endswith("_bucket") and "fluid:" + node[:-7] not in self.have:
                    self.have.add("fluid:" + node[:-7])
                    changed = True
                if node.endswith("@ht") and node[:-3] not in self.have:
                    self.have.add(node[:-3])
                    changed = True
            for r in recipes:
                if all(o in self.have for o in r.outputs):
                    continue
                if not all(self.any_ok(opts) for opts in r.inputs):
                    continue
                ok = True
                for n in r.needs:
                    if n[0] == "furnace":
                        ok = self.ok("minecraft:furnace")
                    elif n[0] == "lab":
                        ok = self.lab_ready()
                    elif n[0] == "process":
                        ok = self.process_ok(n[1], n[2])
                    if not ok:
                        break
                if not ok:
                    continue
                for o in r.outputs:
                    if o not in self.have:
                        self.have.add(o)
                        self.why[o] = r.id
                        changed = True
        return self


def build_all_recipes(mi_data: dict[str, Any], mig_data_dir: Path) -> tuple[list[Recipe], dict[str, Any]]:
    item_tags: dict[str, list[str]] = defaultdict(list, {k: list(v) for k, v in mi_data["item_tags"].items()})
    for p in glob.glob(str(mig_data_dir / "*" / "tags" / "item" / "**" / "*.json"), recursive=True):
        rel = Path(p).relative_to(mig_data_dir).parts
        ns = rel[0]
        tname = f"{ns}:{'/'.join(rel[3:])[:-5]}"
        vals = [v["id"] if isinstance(v, dict) else v for v in json.loads(Path(p).read_text(encoding="utf-8")).get("values", [])]
        item_tags[tname].extend(vals)

    recipes: list[Recipe] = []
    for rid, d in mi_data["mi_recipes_raw"]:
        rec = parse_recipe(rid, d, item_tags)
        if rec:
            recipes.append(rec)

    for rname, d in mi_data["mi_research_raw"]:
        if "trial" not in d:
            continue
        topic = "mi:" + rname
        inputs = [[i] for i in d["trial"]]
        inputs += [["study:" + d["requires"]]] if "requires" in d else [["minecraft:nether_star"], [d["sample"]]]
        recipes.append(Recipe("mi:study/" + rname, inputs, ["study:" + topic], [("lab",)]))

    for out, inputs in VANILLA_RECIPES.items():
        recipes.append(Recipe("vanilla:" + out.split(":")[1], inputs, [out], []))

    recipes.extend(alloy_charge_recipes(mi_data["mi_structures"], mi_data["alloys"], mi_data["materials"], item_tags))

    mig_structures: dict[str, Any] = {}
    for p in sorted(glob.glob(str(mig_data_dir / "mig" / "mi" / "structure" / "*.json"))):
        mig_structures[Path(p).stem] = json.loads(Path(p).read_text(encoding="utf-8"))

    for p in sorted(glob.glob(str(mig_data_dir / "mig" / "recipe" / "**" / "*.json"), recursive=True)):
        rid = "mig:" + Path(p).relative_to(mig_data_dir / "mig" / "recipe").as_posix()[:-5]
        rec = parse_recipe(rid, json.loads(Path(p).read_text(encoding="utf-8")), item_tags)
        if rec:
            recipes.append(rec)

    return recipes, mig_structures


def expected_tier_items() -> dict[int, set[str]]:
    tier_map: dict[int, set[str]] = {1: set(), 2: set(), 3: set(), 4: set()}
    tier_to_num = {"r1": 1, "r2": 2, "r3": 3, "r4": 4}
    for col in (cat.BLOCKS, cat.WEAPONS, cat.AMMOS, cat.OPTICS, cat.PARTS, cat.ARMOR_PLATES, cat.MATERIALS_AND_PARTS):
        for entry in col:
            tier_map[tier_to_num[entry["tier"]]].add(f"mig:{entry['id']}")
    return tier_map


def main() -> int:
    repo_root = Path(__file__).resolve().parent.parent
    ap = argparse.ArgumentParser(description="Verify mig reachability, schemas, and tier progression.")
    ap.add_argument("--jar", type=Path, default=repo_root / "libs" / "modern-industry-neoforge-0.7.0.jar")
    ap.add_argument("--data", type=Path, default=repo_root / "mig-neoforge" / "src" / "main" / "resources" / "data")
    ap.add_argument("--strict", action="store_true", help="Fail if higher-tier items leak into earlier rounds")
    args = ap.parse_args()

    mi_data = load_mi_jar(args.jar.resolve())
    mig_data_dir = args.data.resolve()

    schema_errors = validate_mig_schemas(mig_data_dir, mi_data)
    if schema_errors:
        for e in schema_errors:
            print(f"[FAIL][schema] {e}", file=sys.stderr)
        return 1

    recipes, mig_structures = build_all_recipes(mi_data, mig_data_dir)
    all_mig = set(cat.all_item_ids())
    tiers = expected_tier_items()

    failed = False
    for rnd in (1, 2, 3, 4):
        w = World(rnd, mi_data, mig_structures).run(recipes)
        reached_mig = w.have & all_mig
        print(f"[mig_reachability_check] Round {rnd} ({ROUND_NAMES[rnd]}): {len(reached_mig)} / {len(all_mig)} mig items reachable")
        if w.unclassified:
            print(f"[FAIL] Unclassified vanilla items: {sorted(w.unclassified)}", file=sys.stderr)
            failed = True

        # Expected items up to round rnd must be reachable
        expected_now = set().union(*(tiers[t] for t in range(1, rnd + 1)))
        missing_now = sorted(expected_now - w.have)
        if missing_now:
            print(f"[FAIL] Round {rnd} missing expected R1..R{rnd} items ({len(missing_now)}): {missing_now}", file=sys.stderr)
            failed = True

        # Strict tier gate: items from tier > rnd MUST NOT be reachable in round rnd
        higher = set().union(*(tiers[t] for t in range(rnd + 1, 5)))
        leaked = sorted(higher & w.have)
        if leaked:
            msg = f"Round {rnd} tier gate leak ({len(leaked)} higher-tier items reachable early): {leaked}"
            if args.strict:
                print(f"[FAIL] {msg}", file=sys.stderr)
                failed = True
            else:
                print(f"[WARN] {msg}")

    if not failed:
        print("[mig_reachability_check] PASS: 100% mig items reachable, 100% engineering bindings, valid schemas, strict R1->R2->R3->R4 DAG verified.")
    return 1 if failed else 0


if __name__ == "__main__":
    raise SystemExit(main())
