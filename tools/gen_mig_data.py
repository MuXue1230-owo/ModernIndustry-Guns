#!/usr/bin/env python3
"""Deterministically generate all ModernIndustry-Guns (mig) data/*.json files."""
from __future__ import annotations

import argparse
import json
import sys
from pathlib import Path
from typing import Any

TOOLS_DIR = Path(__file__).resolve().parent
if str(TOOLS_DIR) not in sys.path:
    sys.path.insert(0, str(TOOLS_DIR))

import mig_catalog as cat  # noqa: E402


def write_json(path: Path, payload: Any) -> None:
    path.parent.mkdir(parents=True, exist_ok=True)
    with open(path, "w", encoding="utf-8", newline="\n") as f:
        json.dump(payload, f, indent=2, ensure_ascii=False)
        f.write("\n")


def dossier_ing(topic: str, consumed: bool = False) -> dict[str, Any]:
    return {
        "ingredient": {
            "type": "neoforge:components",
            "items": "mi:technical_dossier",
            "components": {"mi:research_topic": f"mig:{topic}"},
        },
        "count": 1,
        "consumed": consumed,
    }


def item_in(item_id: str, count: int = 1, consumed: bool | None = None) -> dict[str, Any]:
    d: dict[str, Any] = {"ingredient": {"item": item_id}, "count": count}
    if consumed is not None:
        d["consumed"] = consumed
    return d


def fluid_in(fluid_id: str, amount: int) -> dict[str, Any]:
    return {"fluid": fluid_id, "amount": amount}


def item_out(item_id: str, count: int = 1, components: dict[str, Any] | None = None) -> dict[str, Any]:
    res: dict[str, Any] = {"id": item_id, "count": count}
    if components:
        res["components"] = components
    return {"result": res, "byproduct": False}


def process_recipe(
    proc: str,
    item_inputs: list[dict[str, Any]],
    item_outputs: list[dict[str, Any]],
    duration: int,
    power: int,
    medium: str = "mi:electric",
    fluid_inputs: list[dict[str, Any]] | None = None,
    fluid_outputs: list[dict[str, Any]] | None = None,
    conditions: dict[str, Any] | None = None,
    operations: list[dict[str, Any]] | None = None,
    priority: int | None = None,
) -> dict[str, Any]:
    doc: dict[str, Any] = {
        "type": "mi:process",
        "process": proc,
        "item_inputs": item_inputs,
        "item_outputs": item_outputs,
        "duration": duration,
        "energy": {"medium": medium, "power": power},
    }
    if fluid_inputs:
        doc["fluid_inputs"] = fluid_inputs
    if fluid_outputs:
        doc["fluid_outputs"] = fluid_outputs
    if conditions:
        doc["conditions"] = conditions
    if operations:
        doc["operations"] = operations
    if priority is not None:
        doc["priority"] = priority
    return doc


def shaped_recipe(pattern: list[str], key: dict[str, str], result_id: str, count: int = 1) -> dict[str, Any]:
    return {
        "type": "minecraft:crafting_shaped",
        "category": "misc",
        "pattern": pattern,
        "key": {k: {"item": v} for k, v in key.items()},
        "result": {"id": result_id, "count": count},
    }


def shapeless_recipe(ingredients: list[str], result_id: str, count: int = 1) -> dict[str, Any]:
    return {
        "type": "minecraft:crafting_shapeless",
        "category": "misc",
        "ingredients": [{"item": i} for i in ingredients],
        "result": {"id": result_id, "count": count},
    }


def generate_engineering(data_dir: Path) -> None:
    eng_dir = data_dir / "mig" / "mi" / "engineering"

    base_sheets: dict[str, dict[str, Any]] = {
        "heavy_steel": {
            "family": "METAL", "density": 7850, "solidus_c": 1450, "boiling_c": 2860,
            "specific_heat": 470, "hardness": 7, "conductivity": 35, "strength_mpa": 680,
            "toughness": 72, "thermal_w_mk": 42.0,
        },
        "workbench_steel": {
            "family": "METAL", "density": 7850, "solidus_c": 1425, "boiling_c": 2860,
            "specific_heat": 465, "hardness": 6, "conductivity": 38, "strength_mpa": 480,
            "toughness": 75, "thermal_w_mk": 48.0,
        },
        "stainless_chemical": {
            "family": "METAL", "density": 7950, "solidus_c": 1440, "boiling_c": 2850,
            "specific_heat": 500, "hardness": 7, "conductivity": 28, "strength_mpa": 620,
            "toughness": 78, "thermal_w_mk": 16.0,
        },
        "electronic_instrument": {
            "family": "ELECTRONIC", "density": 3400, "solidus_c": 960, "boiling_c": 2100,
            "specific_heat": 680, "hardness": 4, "conductivity": 65, "strength_mpa": 210,
            "toughness": 42, "thermal_w_mk": 24.0,
        },
        "barrel_std": {
            "family": "METAL", "density": 7850, "solidus_c": 1450, "boiling_c": 2860,
            "specific_heat": 470, "hardness": 7, "conductivity": 35, "strength_mpa": 740,
            "toughness": 70, "thermal_w_mk": 35.0,
        },
        "barrel_match": {
            "family": "METAL", "density": 7900, "solidus_c": 1465, "boiling_c": 2880,
            "specific_heat": 475, "hardness": 8, "conductivity": 32, "strength_mpa": 940,
            "toughness": 76, "thermal_w_mk": 38.5,
        },
        "barrel_heavy": {
            "family": "METAL", "density": 8350, "solidus_c": 1520, "boiling_c": 2950,
            "specific_heat": 445, "hardness": 9, "conductivity": 26, "strength_mpa": 1180,
            "toughness": 74, "thermal_w_mk": 21.0,
        },
        "tool_alloy": {
            "family": "METAL", "density": 7920, "solidus_c": 1470, "boiling_c": 2890,
            "specific_heat": 460, "hardness": 9, "conductivity": 30, "strength_mpa": 1050,
            "toughness": 68, "thermal_w_mk": 32.0,
        },
        "polymer_composite": {
            "family": "POLYMER", "density": 1180, "solidus_c": 165, "boiling_c": 380,
            "specific_heat": 1850, "hardness": 3, "conductivity": 1, "strength_mpa": 95,
            "toughness": 85, "thermal_w_mk": 0.42,
        },
        "energetic_powder": {
            "family": "ORGANIC", "density": 1620, "solidus_c": 170, "boiling_c": 260,
            "specific_heat": 1200, "hardness": 2, "conductivity": 1, "strength_mpa": 18,
            "toughness": 12, "thermal_w_mk": 0.28,
        },
        "brass_ammo": {
            "family": "METAL", "density": 8530, "solidus_c": 915, "boiling_c": 2300,
            "specific_heat": 380, "hardness": 4, "conductivity": 72, "strength_mpa": 360,
            "toughness": 78, "thermal_w_mk": 115.0,
        },
        "lead_proj": {
            "family": "METAL", "density": 11340, "solidus_c": 327, "boiling_c": 1749,
            "specific_heat": 129, "hardness": 2, "conductivity": 22, "strength_mpa": 35,
            "toughness": 90, "thermal_w_mk": 35.3,
        },
        "tungsten_carbide": {
            "family": "CERAMIC", "density": 15630, "solidus_c": 2870, "boiling_c": 6000,
            "specific_heat": 203, "hardness": 10, "conductivity": 45, "strength_mpa": 1550,
            "toughness": 38, "thermal_w_mk": 110.0,
        },
        "armor_aramid": {
            "family": "COMPOSITE", "density": 1440, "solidus_c": 450, "boiling_c": 700,
            "specific_heat": 1420, "hardness": 5, "conductivity": 2, "strength_mpa": 880,
            "toughness": 92, "thermal_w_mk": 0.65,
        },
        "armor_ceramic": {
            "family": "COMPOSITE", "density": 3850, "solidus_c": 2400, "boiling_c": 4500,
            "specific_heat": 740, "hardness": 10, "conductivity": 12, "strength_mpa": 1620,
            "toughness": 64, "thermal_w_mk": 34.0,
        },
        "optic_glass": {
            "family": "CERAMIC", "density": 2650, "solidus_c": 1580, "boiling_c": 2900,
            "specific_heat": 740, "hardness": 7, "conductivity": 4, "strength_mpa": 310,
            "toughness": 35, "thermal_w_mk": 1.4,
        },
    }

    buckets: dict[str, list[str]] = {k: [] for k in base_sheets}

    for b in cat.BLOCKS:
        buckets[b["material"]].append(b["id"])
    for w in cat.WEAPONS:
        if w["tier"] == "r4":
            buckets["barrel_heavy"].append(w["id"])
        elif w["tier"] == "r3":
            buckets["barrel_match"].append(w["id"])
        else:
            buckets["barrel_std"].append(w["id"])
    for a in cat.AMMOS:
        if a["id"] in ("ammo_762x51_m993", "ammo_127_m903", "ammo_127_m8_api"):
            buckets["tungsten_carbide"].append(a["id"])
        elif a["black_powder"]:
            buckets["lead_proj"].append(a["id"])
        else:
            buckets["brass_ammo"].append(a["id"])
    for o in cat.OPTICS:
        if o["thermal"]:
            buckets["electronic_instrument"].append(o["id"])
        else:
            buckets["optic_glass"].append(o["id"])
    for p in cat.PARTS:
        if p["slot"] == "underbarrel" and p["id"] == "part_tactical_light":
            buckets["electronic_instrument"].append(p["id"])
        elif p["tier"] in ("r3", "r4") and p["slot"] == "muzzle":
            buckets["barrel_heavy" if p["tier"] == "r4" else "barrel_match"].append(p["id"])
        elif p["slot"] == "magazine" and p["tier"] == "r3":
            buckets["polymer_composite"].append(p["id"])
        else:
            buckets["heavy_steel"].append(p["id"])
    for ap in cat.ARMOR_PLATES:
        if ap["nij_level"] in ("iia", "iiia", "iii"):
            buckets["armor_aramid"].append(ap["id"])
        else:
            buckets["armor_ceramic"].append(ap["id"])
    for m in cat.MATERIALS_AND_PARTS:
        buckets[m["mat"]].append(m["id"])

    files = {
        "facilities.json": ["heavy_steel", "workbench_steel", "stainless_chemical", "electronic_instrument"],
        "weapons.json": ["barrel_std", "barrel_match", "barrel_heavy", "tool_alloy", "polymer_composite"],
        "munitions.json": ["energetic_powder", "brass_ammo", "lead_proj", "tungsten_carbide"],
        "armor_optics.json": ["armor_aramid", "armor_ceramic", "optic_glass"],
    }
    for fname, keys in files.items():
        doc: dict[str, Any] = {}
        for k in keys:
            entry = dict(base_sheets[k])
            entry["items"] = sorted(buckets[k])
            doc[k] = entry
        write_json(eng_dir / fname, doc)


def generate_research(data_dir: Path) -> None:
    res_dir = data_dir / "mig" / "mi" / "research"
    dossiers = {
        "smokeless_nitration": {
            "field": "chemistry",
            "icon": "mig:smokeless_propellant",
            "unlocks": [
                "mig:smokeless_propellant",
                "mig:progressive_propellant",
                "mig:ammo_762x51_m80",
            ],
            "sample": "mig:black_powder",
            "trial": {
                "mig:black_powder": 4,
                "minecraft:comparator": 2,
                "mi:control_board": 1,
                "mi:brass_plate": 4,
            },
        },
        "match_rifling": {
            "field": "machining",
            "icon": "mig:barrel_rifle_match",
            "unlocks": [
                "mig:barrel_pistol_match",
                "mig:barrel_rifle_match",
                "mig:weapon_m4a1",
            ],
            "sample": "mig:barrel_rifle_std",
            "trial": {
                "mig:barrel_rifle_std": 1,
                "mi:carbide_tool": 2,
                "mi:silicon_wafer": 1,
                "mi:advanced_control_board": 1,
            },
        },
        "tungsten_penetrator": {
            "field": "metallurgy",
            "icon": "mig:proj_tungsten_core",
            "unlocks": [
                "mig:proj_tungsten_core",
                "mig:ammo_762x51_m993",
                "mig:ammo_127_m903",
                "mig:weapon_m107",
            ],
            "sample": "mig:proj_steel_penetrator",
            "trial": {
                "mig:proj_steel_penetrator": 4,
                "mi:tungsten_carbide_dust": 4,
                "mi:titanium_sponge": 2,
                "mi:precision_casting_controller": 1,
            },
        },
        "composite_armor_optics": {
            "field": "materials",
            "icon": "mig:plate_nij_iv",
            "unlocks": [
                "mig:plate_nij_iii",
                "mig:plate_nij_iv",
                "mig:optic_pas13",
            ],
            "sample": "mig:plate_nij_iiia",
            "trial": {
                "mig:plate_nij_iiia": 1,
                "mi:titanium_sponge": 2,
                "mi:tungsten_carbide_dust": 2,
                "mi:polyethylene": 4,
                "mi:quartz_lens": 2,
            },
        },
    }
    for name, body in dossiers.items():
        write_json(res_dir / f"{name}.json", body)


def generate_structures(data_dir: Path) -> None:
    st_dir = data_dir / "mig" / "mi" / "structure"

    rifling_machine = {
        "kind": "fixed",
        "controller": "mig:rifling_machine_controller",
        "keys": {
            "C": "mi:machine_casing",
            "G": {"any_of": ["mi:machine_casing", "mi:industrial_glass"]},
            "S": {"slot": "spindle"},
            "P": {
                "port": ["item", "fluid", "energy", "maintenance"],
                "else": "mi:machine_casing",
            },
        },
        "slots": {
            "spindle": {
                "modules": ["mi:milling_machine", "mi:five_axis_spindle"],
                "required": False,
            }
        },
        "layers": [
            {"rows": ["CCC", "CCC", "CCC", "CCC", "CCC"]},
            {"rows": ["P@P", "P.P", "PSP", "P.P", "PCP"]},
            {"rows": ["CCC", "CGC", "CGC", "CGC", "CCC"]},
        ],
        "ports": {
            "item": {"min": 4, "max": 4, "min_roles": {"input": 2, "output": 2}},
            "fluid": {"min": 1, "max": 1, "default_role": "input", "min_roles": {"input": 1}},
            "energy": {"min": 1, "max": 1},
            "maintenance": {"min": 1, "max": 1},
        },
        "logic": "mig:rifling_machine",
        "parameters": {
            "process": "mig:rifling",
            "cutting_fluid": "mi:cutting_fluid",
            "cutting_fluid_mb": 50,
            "power": 8000,
            "wear": [
                {
                    "part": "rifling_broach",
                    "life": 250,
                    "per": "batch",
                    "replace": {"item": "mig:rifling_broach", "count": 1},
                }
            ],
        },
    }
    write_json(st_dir / "rifling_machine.json", rifling_machine)

    nitration_reactor = {
        "kind": "fixed",
        "controller": "mig:nitration_reactor_controller",
        "keys": {
            "C": "mi:machine_casing",
            "W": {"any_of": ["mi:machine_casing", "mi:industrial_glass"]},
            "P": {
                "port": ["item", "fluid", "energy", "maintenance", "data"],
                "else": "mi:machine_casing",
            },
        },
        "layers": [
            {"rows": ["CCC", "CCC", "CCC"]},
            {"rows": ["P@P", "W.W", "CPC"]},
            {"rows": ["CWC", "P.P", "CWC"]},
            {"rows": ["CPC", "PWP", "CCC"]},
        ],
        "ports": {
            "item": {"min": 1, "max": 2},
            "fluid": {"min": 2, "max": 4, "min_roles": {"input": 1, "output": 1}},
            "energy": {"min": 1, "max": 1},
            "maintenance": {"min": 0, "max": 1},
            "data": {"min": 0, "max": 1},
        },
        "logic": "mig:nitration_reactor",
        "parameters": {
            "process": "mig:nitration",
            "power": 8000,
            "normal_temp_min_01k": 2882,
            "normal_temp_max_01k": 3032,
            "drift_temp_max_01k": 3182,
            "relief_temp_01k": 3282,
        },
    }
    write_json(st_dir / "nitration_reactor.json", nitration_reactor)

    ammo_assembly_line = {
        "kind": "modular",
        "controller": "mig:ammo_assembly_line_controller",
        "keys": {
            "C": "mi:machine_casing",
            "G": "mi:industrial_glass",
            "W": {"any_of": ["mi:machine_casing", "mi:steel_frame"]},
            "P": {
                "port": ["item", "fluid", "energy", "maintenance"],
                "else": "mi:machine_casing",
            },
        },
        "head": [
            ["CCC", "CCC"],
            ["P@P", "CPC"],
            ["CCC", "CPC"],
        ],
        "segments": [
            {
                "name": "press_station",
                "layers": [["CCC"], ["G.G"], ["CWC"]],
                "min": 1,
                "max": 8,
            }
        ],
        "tail": [
            ["CCC"],
            ["PPP"],
            ["CCC"],
        ],
        "ports": {
            "item": {"min": 1, "max": 4},
            "fluid": {"min": 0, "max": 2},
            "energy": {"min": 1, "max": 2},
            "maintenance": {"min": 0, "max": 1},
        },
        "logic": "mig:ammo_assembly_line",
        "parameters": {
            "process": "mig:ammo_assembly",
            "parallel_per_segment": True,
            "tick_interval": 10,
            "power": 12000,
        },
    }
    write_json(st_dir / "ammo_assembly_line.json", ammo_assembly_line)


def generate_mig_specs(data_dir: Path) -> None:
    mig_dir = data_dir / "mig" / "mig"

    for c in cat.CALIBERS:
        write_json(
            mig_dir / "caliber" / f"{c['id']}.json",
            {"id": f"mig:{c['id']}", "display_name": c["display_name"], "bore_um": c["bore_um"]},
        )

    for a in cat.AMMOS:
        write_json(
            mig_dir / "ammo" / f"{a['id']}.json",
            {
                "id": f"mig:{a['id']}",
                "tier": a["tier"],
                "caliber": a["caliber"],
                "proj_mass_mg": a["proj_mass_mg"],
                "prop_mass_mg": a["prop_mass_mg"],
                "ref_barrel_mm": a["ref_barrel_mm"],
                "ref_velocity_mm_s": a["ref_velocity_mm_s"],
                "chamber_pressure_pa": a["chamber_pressure_pa"],
                "bc_milli": a["bc_milli"],
                "rha_ref_um": a["rha_ref_um"],
                "pellets": a["pellets"],
                "expansion_bp": a["expansion_bp"],
                "wear_bp": a["wear_bp"],
                "fouling_bp": a["fouling_bp"],
                "frag_threshold_mm_s": a["frag_threshold_mm_s"],
                "tracer": a["tracer"],
                "black_powder": a["black_powder"],
            },
        )

    for o in cat.OPTICS:
        write_json(
            mig_dir / "part" / f"{o['id']}.json",
            {
                "id": f"mig:{o['id']}",
                "display_name": o["display_name"],
                "tier": o["tier"],
                "slot": o["slot"],
                "rail_standard": o["rail_standard"],
                "compatible_calibers": [],
                "dispersion_mod_bp": o["dispersion_mod_bp"],
                "recoil_mod_bp": o["recoil_mod_bp"],
                "velocity_mod_bp": o["velocity_mod_bp"],
                "sound_mod_bp": o["sound_mod_bp"],
                "capacity": 0,
                "magnification_steps_bp": o["magnification_steps_bp"],
                "eye_relief_um": o["eye_relief_um"],
                "thermal": o["thermal"],
                "zero_min_m": o["zero_min_m"],
                "zero_max_m": o["zero_max_m"],
                "zero_step_m": o["zero_step_m"],
            },
        )

    for p in cat.PARTS:
        write_json(
            mig_dir / "part" / f"{p['id']}.json",
            {
                "id": f"mig:{p['id']}",
                "display_name": p["display_name"],
                "tier": p["tier"],
                "slot": p["slot"],
                "rail_standard": p["rail_standard"],
                "compatible_calibers": p["compatible_calibers"],
                "dispersion_mod_bp": p["dispersion_mod_bp"],
                "recoil_mod_bp": p["recoil_mod_bp"],
                "velocity_mod_bp": p["velocity_mod_bp"],
                "sound_mod_bp": p["sound_mod_bp"],
                "capacity": p["capacity"],
            },
        )

    for w in cat.WEAPONS:
        write_json(
            mig_dir / "weapon" / f"{w['id']}.json",
            {
                "id": f"mig:{w['id']}",
                "display_name": w["display_name"],
                "tier": w["tier"],
                "caliber": w["caliber"],
                "barrel_mm": w["barrel_mm"],
                "feed_action": w["feed_action"],
                "open_bolt": w["open_bolt"],
                "fire_modes": w["fire_modes"],
                "rpm": w["rpm"],
                "rail_standards": w["rail_standards"],
                "capacity": w["capacity"],
                "base_faults_per_10k": w["base_faults_per_10k"],
                "slots": w["slots"],
                "base_dispersion_001_mrad": w["base_dispersion_001_mrad"],
                "thermal_mass_j_per_k": w["thermal_mass_j_per_k"],
            },
        )

    for ap in cat.ARMOR_PLATES:
        write_json(
            mig_dir / "armor_plate" / f"{ap['id']}.json",
            {
                "id": f"mig:{ap['id']}",
                "display_name": ap["display_name"],
                "tier": ap["tier"],
                "nij_level": ap["nij_level"],
                "rha_um": ap["rha_um"],
                "max_integrity_bp": ap["max_integrity_bp"],
                "mass_mg": ap["mass_mg"],
            },
        )

    for bb in cat.BLOCK_BALLISTICS:
        write_json(
            mig_dir / "block_ballistics" / f"{bb['file']}.json",
            {
                "target": bb["target"],
                "rha_um": bb["rha_um"],
                "ricochet_angle_deg": bb["ricochet_angle_deg"],
                "shatters": bb["shatters"],
                "spall_bp": bb["spall_bp"],
            },
        )


def generate_recipes(data_dir: Path) -> None:
    rec = data_dir / "mig" / "recipe"

    # ---- 1. Blocks & Facilities ----
    write_json(
        rec / "crafting" / "gunsmith_bench.json",
        shaped_recipe(
            ["SSS", "ICI", "I I"],
            {"S": "mi:steel_plate", "I": "minecraft:iron_ingot", "C": "minecraft:crafting_table"},
            "mig:gunsmith_bench",
        ),
    )
    write_json(
        rec / "crafting" / "nitration_control_valve.json",
        shaped_recipe(
            ["PCP", "VBV", "PSP"],
            {
                "P": "mi:steel_fluid_pipe",
                "C": "mi:control_board",
                "V": "mi:valve",
                "B": "minecraft:blaze_powder",
                "S": "mi:steel_plate",
            },
            "mig:nitration_control_valve",
        ),
    )
    write_json(
        rec / "crafting" / "rifling_machine_controller.json",
        shaped_recipe(
            ["MCM", "RQR", "MBM"],
            {
                "M": "mi:machine_casing",
                "C": "mi:control_board",
                "R": "mi:steel_rod",
                "Q": "minecraft:glowstone_dust",
                "B": "mi:electric_motor",
            },
            "mig:rifling_machine_controller",
        ),
    )
    write_json(
        rec / "crafting" / "nitration_reactor_controller.json",
        shaped_recipe(
            ["PCP", "KQK", "PMP"],
            {
                "P": "mi:steel_fluid_pipe",
                "C": "mi:control_board",
                "K": "mi:chemical_reactor_controller",
                "Q": "minecraft:blaze_powder",
                "M": "mi:machine_casing",
            },
            "mig:nitration_reactor_controller",
        ),
    )
    write_json(
        rec / "assembly" / "mag_loader.json",
        process_recipe(
            "mi:assembly",
            [
                item_in("mi:machine_casing", 1),
                item_in("mi:electric_motor", 1),
                item_in("mi:steel_plate", 2),
                item_in("minecraft:glowstone_dust", 1),
            ],
            [item_out("mig:mag_loader", 1)],
            80,
            4000,
            operations=[
                {"operation": "mi:fastening", "duration": 40, "part": item_in("mi:steel_plate", 2)},
                {"operation": "mi:soldering", "duration": 40, "part": item_in("minecraft:glowstone_dust", 1)},
            ],
        ),
    )
    write_json(
        rec / "assembly" / "ballistic_chronograph.json",
        process_recipe(
            "mi:assembly",
            [
                item_in("mi:steel_frame", 1),
                item_in("mi:control_board", 1),
                item_in("mi:copper_wire", 4),
                item_in("minecraft:glowstone_dust", 2),
            ],
            [item_out("mig:ballistic_chronograph", 1)],
            80,
            4000,
            operations=[
                {"operation": "mi:soldering", "duration": 40, "part": item_in("mi:copper_wire", 4)},
                {"operation": "mi:testing", "duration": 40},
            ],
        ),
    )
    write_json(
        rec / "assembly" / "ammo_assembly_line_controller.json",
        process_recipe(
            "mi:assembly",
            [
                item_in("mi:assembly_station_controller", 1),
                item_in("mi:carbide_tool", 2),
                item_in("mi:silicon_wafer", 2),
                item_in("mi:advanced_control_board", 2),
            ],
            [item_out("mig:ammo_assembly_line_controller", 1)],
            160,
            8000,
            operations=[
                {"operation": "mi:soldering", "duration": 80, "part": item_in("mi:advanced_control_board", 2)},
                {"operation": "mi:testing", "duration": 80},
            ],
        ),
    )

    # ---- 2. 4 Research Dossiers (Survival Authoring + Duplication) ----
    dossier_authoring = [
        (
            "smokeless_nitration",
            [
                item_in("minecraft:paper", 8),
                item_in("minecraft:ink_sac", 1),
                item_in("minecraft:blaze_powder", 2),
                item_in("mi:control_board", 1),
                item_in("mig:black_powder", 4),
            ],
        ),
        (
            "match_rifling",
            [
                item_in("minecraft:paper", 8),
                item_in("minecraft:ink_sac", 1),
                item_in("mi:carbide_tool", 1),
                item_in("mi:silicon_wafer", 1),
                item_in("mi:advanced_control_board", 1),
                item_in("mig:barrel_rifle_std", 1),
            ],
        ),
        (
            "tungsten_penetrator",
            [
                item_in("minecraft:paper", 8),
                item_in("minecraft:ink_sac", 1),
                item_in("mi:precision_casting_controller", 1),
                item_in("mi:tungsten_carbide_dust", 4),
                item_in("mi:titanium_sponge", 2),
                item_in("minecraft:ender_pearl", 1),
            ],
        ),
        (
            "composite_armor_optics",
            [
                item_in("minecraft:paper", 8),
                item_in("minecraft:ink_sac", 1),
                item_in("mi:titanium_sponge", 2),
                item_in("mi:tungsten_carbide_dust", 2),
                item_in("mi:polyethylene", 4),
                item_in("mi:quartz_lens", 2),
                item_in("mi:advanced_control_board", 1),
            ],
        ),
    ]
    for topic, inputs in dossier_authoring:
        comp = {"mi:research_topic": f"mig:{topic}"}
        write_json(
            rec / "assembly" / f"author_{topic}.json",
            process_recipe(
                "mi:assembly",
                inputs,
                [item_out("mi:technical_dossier", 1, comp)],
                120,
                4000,
                operations=[
                    {"operation": "mi:fastening", "duration": 40, "part": item_in("minecraft:ink_sac", 1)},
                    {"operation": "mi:soldering", "duration": 40},
                    {"operation": "mi:testing", "duration": 40},
                ],
            ),
        )
        write_json(
            rec / "assembly" / f"copy_{topic}.json",
            process_recipe(
                "mi:assembly",
                [
                    item_in("minecraft:paper", 8),
                    item_in("minecraft:ink_sac", 1),
                    item_in("mi:advanced_control_board", 1),
                    dossier_ing(topic, consumed=False),
                ],
                [item_out("mi:technical_dossier", 1, comp)],
                80,
                4000,
                priority=-10,
                operations=[
                    {"operation": "mi:fastening", "duration": 80, "part": item_in("minecraft:ink_sac", 1)},
                    {"operation": "mi:soldering", "duration": 80, "part": item_in("mi:advanced_control_board", 1)},
                    {"operation": "mi:testing", "duration": 80},
                ],
            ),
        )

    # ---- 3. Chemical & Propellant Intermediates ----
    write_json(
        rec / "chemical_reactor" / "black_powder.json",
        process_recipe(
            "mi:chemical_reactor",
            [item_in("mi:native_sulfur", 1), item_in("mi:rock_salt", 2), item_in("minecraft:charcoal", 2)],
            [item_out("mig:black_powder", 6)],
            100,
            4000,
            fluid_inputs=[fluid_in("minecraft:water", 100)],
        ),
    )
    write_json(
        rec / "chemical_reactor" / "primer_percussion.json",
        process_recipe(
            "mi:chemical_reactor",
            [item_in("mi:copper_plate", 1), item_in("mi:native_sulfur", 1), item_in("mi:lead_ingot", 1)],
            [item_out("mig:primer_percussion", 8)],
            80,
            4000,
            fluid_inputs=[fluid_in("minecraft:water", 100)],
        ),
    )
    write_json(
        rec / "chemical_reactor" / "primer_boxer.json",
        process_recipe(
            "mi:chemical_reactor",
            [item_in("mi:brass_plate", 1), item_in("mi:lead_ingot", 1), item_in("minecraft:blaze_powder", 1)],
            [item_out("mig:primer_boxer", 12)],
            100,
            6000,
            fluid_inputs=[fluid_in("mi:ammonia", 100), fluid_in("mi:sulfuric_acid", 100)],
            conditions={"capabilities": {"mi:operation/heating": 1}},
        ),
    )
    write_json(
        rec / "nitration" / "nitrocellulose.json",
        process_recipe(
            "mig:nitration",
            [item_in("minecraft:paper", 4), item_in("mi:catalyst_bed", 1, consumed=False)],
            [item_out("mig:nitrocellulose", 4)],
            120,
            8000,
            fluid_inputs=[
                fluid_in("mi:ammonia", 250),
                fluid_in("mi:sulfuric_acid", 250),
                fluid_in("minecraft:water", 500),
            ],
            fluid_outputs=[fluid_in("mi:low_pressure_steam", 250)],
        ),
    )
    write_json(
        rec / "nitration" / "smokeless_propellant.json",
        process_recipe(
            "mig:nitration",
            [
                item_in("mig:nitrocellulose", 4),
                item_in("minecraft:comparator", 1),
                dossier_ing("smokeless_nitration", consumed=False),
            ],
            [item_out("mig:smokeless_propellant", 8)],
            140,
            8000,
            fluid_inputs=[fluid_in("mi:caustic_soda", 150), fluid_in("minecraft:water", 400)],
            fluid_outputs=[fluid_in("mi:low_pressure_steam", 200)],
        ),
    )
    write_json(
        rec / "nitration" / "progressive_propellant.json",
        process_recipe(
            "mig:nitration",
            [
                item_in("mig:smokeless_propellant", 4),
                item_in("mi:platinum_wire", 2),
                item_in("mi:rhodium_dust", 1),
                dossier_ing("smokeless_nitration", consumed=False),
            ],
            [item_out("mig:progressive_propellant", 6)],
            160,
            8000,
            fluid_inputs=[fluid_in("mi:ammonia", 200), fluid_in("mi:sulfuric_acid", 200), fluid_in("minecraft:water", 500)],
            fluid_outputs=[fluid_in("mi:low_pressure_steam", 250)],
        ),
    )
    write_json(
        rec / "chemical_reactor" / "tracer_compound.json",
        process_recipe(
            "mi:chemical_reactor",
            [item_in("mi:native_sulfur", 2), item_in("mi:rhodium_dust", 1), item_in("minecraft:glowstone_dust", 2)],
            [item_out("mig:tracer_compound", 8)],
            80,
            6000,
            conditions={"capabilities": {"mi:operation/heating": 1}},
        ),
    )
    write_json(
        rec / "chemical_reactor" / "incendiary_compound.json",
        process_recipe(
            "mi:chemical_reactor",
            [
                item_in("mi:titanium_sponge", 1),
                item_in("mi:tungsten_carbide_dust", 1),
                item_in("mi:native_sulfur", 2),
                item_in("minecraft:blaze_powder", 2),
                item_in("minecraft:ender_pearl", 1),
            ],
            [item_out("mig:incendiary_compound", 8)],
            120,
            8000,
            conditions={"capabilities": {"mi:operation/heating": 1}},
        ),
    )
    write_json(
        rec / "chemical_reactor" / "polymer_furniture.json",
        process_recipe(
            "mi:chemical_reactor",
            [item_in("mi:polyethylene", 2), item_in("mi:polypropylene", 2), item_in("mi:synthetic_rubber", 1), item_in("mi:alloy_steel_rod", 1)],
            [item_out("mig:polymer_furniture", 2)],
            100,
            8000,
            conditions={"capabilities": {"mi:operation/heating": 1}},
        ),
    )
    write_json(
        rec / "assembly" / "ir_bolometer_core.json",
        process_recipe(
            "mi:assembly",
            [
                item_in("mi:silicon_wafer", 2),
                item_in("mi:platinum_wire", 2),
                item_in("mi:rhodium_dust", 1),
                item_in("mi:quartz_lens", 1),
                item_in("minecraft:ender_pearl", 1),
                dossier_ing("composite_armor_optics", consumed=False),
            ],
            [item_out("mig:ir_bolometer_core", 1)],
            160,
            8000,
            operations=[
                {"operation": "mi:soldering", "duration": 80, "part": item_in("mi:platinum_wire", 2)},
                {"operation": "mi:testing", "duration": 80},
            ],
        ),
    )

    # ---- 4. Casings & Projectiles (mi:forging NEVER has thermal conditions!) ----
    casings = [
        ("casing_357", [item_in("mi:brass_plate", 1)], 6),
        ("hull_12ga", [item_in("mi:brass_plate", 1), item_in("minecraft:paper", 2)], 4),
        ("casing_762x51", [item_in("mi:brass_plate", 1)], 4),
        ("casing_9x19", [item_in("mi:brass_plate", 1), item_in("minecraft:blaze_powder", 1)], 8),
        ("casing_762x39", [item_in("mi:brass_plate", 1), item_in("mi:steel_plate", 1), item_in("minecraft:blaze_powder", 1)], 8),
        ("casing_556x45", [item_in("mi:brass_plate", 1), item_in("mi:alloy_steel_rod", 1), item_in("mi:polyethylene", 1)], 8),
        ("casing_127x99", [item_in("mi:brass_plate", 2), item_in("minecraft:ender_pearl", 1)], 2),
    ]
    for cid, ins, cnt in casings:
        write_json(
            rec / "forging" / f"{cid}.json",
            process_recipe("mi:forging", ins, [item_out(f"mig:{cid}", cnt)], 80, 6000, medium="mi:mechanical"),
        )

    write_json(
        rec / "forging" / "proj_lead_core.json",
        process_recipe("mi:forging", [item_in("mi:lead_ingot", 1)], [item_out("mig:proj_lead_core", 8)], 60, 6000, medium="mi:mechanical"),
    )
    write_json(
        rec / "forging" / "proj_fmj_jacketed.json",
        process_recipe(
            "mi:forging",
            [item_in("mig:proj_lead_core", 4), item_in("mi:copper_plate", 1), item_in("minecraft:blaze_powder", 1)],
            [item_out("mig:proj_fmj_jacketed", 4)],
            80,
            6000,
            medium="mi:mechanical",
        ),
    )
    write_json(
        rec / "forging" / "proj_steel_penetrator.json",
        process_recipe(
            "mi:forging",
            [item_in("mi:alloy_steel_rod", 2), item_in("mig:proj_lead_core", 4)],
            [item_out("mig:proj_steel_penetrator", 4)],
            100,
            6000,
            medium="mi:mechanical",
        ),
    )
    write_json(
        rec / "forging" / "proj_tungsten_core.json",
        process_recipe(
            "mi:forging",
            [
                item_in("mi:tungsten_carbide_dust", 2),
                item_in("mi:titanium_sponge", 1),
                item_in("minecraft:ender_pearl", 1),
            ],
            [item_out("mig:proj_tungsten_core", 4)],
            120,
            6000,
            medium="mi:mechanical",
        ),
    )

    # ---- 5. Tooling, Barrels & Receivers ----
    write_json(
        rec / "assembly" / "rifling_broach.json",
        process_recipe(
            "mi:assembly",
            [item_in("mi:steel_rod", 2), item_in("mi:hss_tool", 1), item_in("minecraft:blaze_powder", 1)],
            [item_out("mig:rifling_broach", 1)],
            100,
            4000,
            operations=[
                {"operation": "mi:fastening", "duration": 50, "part": item_in("mi:steel_rod", 2)},
                {"operation": "mi:testing", "duration": 50},
            ],
        ),
    )
    write_json(
        rec / "heat_treatment" / "rifling_broach_temper.json",
        process_recipe(
            "mi:heat_treatment",
            [item_in("mig:rifling_broach", 1)],
            [item_out("mig:rifling_broach", 1, {"mi:heat_treatment": 1})],
            200,
            2000,
            conditions={"min_temperature": 780, "max_temperature": 900},
        ),
    )

    # R1 Barrels (Overworld, no rifling_machine required)
    for bid, ins in [
        ("barrel_revolver_r1", [item_in("mi:steel_pipe", 1), item_in("mi:steel_rod", 1)]),
        ("barrel_shotgun_r1", [item_in("mi:steel_pipe", 2)]),
        ("barrel_rifle_r1", [item_in("mi:steel_pipe", 2), item_in("mi:steel_rod", 1)]),
    ]:
        write_json(
            rec / "forging" / f"{bid}.json",
            process_recipe("mi:forging", ins, [item_out(f"mig:{bid}", 1)], 100, 6000, medium="mi:mechanical"),
        )

    # R2/R4 Barrel Blanks
    write_json(
        rec / "forging" / "barrel_blank_pistol.json",
        process_recipe(
            "mi:forging",
            [item_in("mi:steel_rod", 2), item_in("minecraft:glowstone_dust", 1)],
            [item_out("mig:barrel_blank_pistol", 1)],
            80,
            6000,
            medium="mi:mechanical",
        ),
    )
    write_json(
        rec / "forging" / "barrel_blank_rifle.json",
        process_recipe(
            "mi:forging",
            [item_in("mi:steel_pipe", 1), item_in("mi:steel_rod", 2), item_in("minecraft:glowstone_dust", 1)],
            [item_out("mig:barrel_blank_rifle", 1)],
            100,
            6000,
            medium="mi:mechanical",
        ),
    )
    write_json(
        rec / "forging" / "barrel_blank_heavy.json",
        process_recipe(
            "mi:forging",
            [item_in("mi:superalloy_plate", 2), item_in("mi:tungsten_carbide_dust", 2), item_in("minecraft:ender_pearl", 1)],
            [item_out("mig:barrel_blank_heavy", 1)],
            140,
            6000,
            medium="mi:mechanical",
        ),
    )

    # Rifling Machine Barrels (50 mB cutting_fluid!)
    write_json(
        rec / "rifling" / "barrel_pistol_std.json",
        process_recipe(
            "mig:rifling",
            [item_in("mig:barrel_blank_pistol", 1)],
            [item_out("mig:barrel_pistol_std", 1)],
            120,
            8000,
            fluid_inputs=[fluid_in("mi:cutting_fluid", 50)],
        ),
    )
    write_json(
        rec / "rifling" / "barrel_rifle_std.json",
        process_recipe(
            "mig:rifling",
            [item_in("mig:barrel_blank_rifle", 1)],
            [item_out("mig:barrel_rifle_std", 1)],
            160,
            8000,
            fluid_inputs=[fluid_in("mi:cutting_fluid", 50)],
        ),
    )
    write_json(
        rec / "rifling" / "barrel_pistol_match.json",
        process_recipe(
            "mig:rifling",
            [
                item_in("mig:barrel_blank_pistol", 1),
                item_in("mi:alloy_steel_rod", 1),
                dossier_ing("match_rifling", consumed=False),
            ],
            [item_out("mig:barrel_pistol_match", 1)],
            200,
            8000,
            fluid_inputs=[fluid_in("mi:cutting_fluid", 50)],
            conditions={"capabilities": {"mi:operation/milling": 1}},
        ),
    )
    write_json(
        rec / "rifling" / "barrel_rifle_match.json",
        process_recipe(
            "mig:rifling",
            [
                item_in("mig:barrel_blank_rifle", 1),
                item_in("mi:alloy_steel_rod", 2),
                dossier_ing("match_rifling", consumed=False),
            ],
            [item_out("mig:barrel_rifle_match", 1)],
            240,
            8000,
            fluid_inputs=[fluid_in("mi:cutting_fluid", 50)],
            conditions={"capabilities": {"mi:operation/milling": 1}},
        ),
    )
    write_json(
        rec / "rifling" / "barrel_heavy_match.json",
        process_recipe(
            "mig:rifling",
            [
                item_in("mig:barrel_blank_heavy", 1),
                dossier_ing("match_rifling", consumed=False),
                dossier_ing("tungsten_penetrator", consumed=False),
            ],
            [item_out("mig:barrel_heavy_match", 1)],
            300,
            8000,
            fluid_inputs=[fluid_in("mi:cutting_fluid", 50)],
            conditions={"capabilities": {"mi:operation/milling": 2}},
        ),
    )

    # Receivers, BCG & Trigger
    write_json(
        rec / "forging" / "trigger_assembly.json",
        process_recipe(
            "mi:forging",
            [item_in("mi:steel_plate", 1), item_in("mi:bolt", 2)],
            [item_out("mig:trigger_assembly", 2)],
            60,
            6000,
            medium="mi:mechanical",
        ),
    )
    for rid, ins in [
        ("receiver_revolver", [item_in("mi:steel_plate", 2), item_in("mi:brass_plate", 1)]),
        ("receiver_shotgun", [item_in("mi:steel_plate", 2), item_in("mi:steel_rod", 1)]),
        ("receiver_bolt_action", [item_in("mi:steel_plate", 2), item_in("mi:steel_rod", 2)]),
        ("receiver_pistol", [item_in("mi:steel_plate", 2), item_in("minecraft:blaze_powder", 1)]),
        ("receiver_stamped", [item_in("mi:steel_plate", 2), item_in("mi:bolt", 4), item_in("minecraft:blaze_powder", 1)]),
        ("bolt_carrier_group", [item_in("mi:steel_rod", 2), item_in("mi:bolt", 2), item_in("minecraft:blaze_powder", 1)]),
        ("receiver_precision", [item_in("mi:alloy_steel_plate", 2), item_in("mi:carbide_tool", 1)]),
        ("receiver_anti_materiel", [item_in("mi:superalloy_plate", 3), item_in("mi:titanium_sponge", 2), item_in("minecraft:ender_pearl", 1)]),
    ]:
        write_json(
            rec / "forging" / f"{rid}.json",
            process_recipe("mi:forging", ins, [item_out(f"mig:{rid}", 1)], 100, 6000, medium="mi:mechanical"),
        )
    write_json(
        rec / "heat_treatment" / "bolt_carrier_group_temper.json",
        process_recipe(
            "mi:heat_treatment",
            [item_in("mig:bolt_carrier_group", 1)],
            [item_out("mig:bolt_carrier_group", 1, {"mi:heat_treatment": 1})],
            200,
            2000,
            conditions={"min_temperature": 800, "max_temperature": 920},
        ),
    )

    # ---- 6. Parts, Optics & Armor Plates ----
    for pid, ins in [
        ("part_rail_mil_std_1913", [item_in("mi:steel_plate", 1), item_in("mi:bolt", 2), item_in("minecraft:glowstone_dust", 1)]),
        ("part_rail_slot_rail", [item_in("mi:steel_plate", 1), item_in("minecraft:glowstone_dust", 1)]),
        ("part_rail_dovetail", [item_in("mi:steel_plate", 1), item_in("mi:steel_rod", 1), item_in("minecraft:glowstone_dust", 1)]),
        ("part_muzzle_brake_762", [item_in("mi:steel_rod", 1), item_in("minecraft:blaze_powder", 1)]),
        ("part_folding_bipod", [item_in("mi:steel_rod", 2), item_in("mi:bolt", 2), item_in("minecraft:blaze_powder", 1)]),
        ("part_vertical_foregrip", [item_in("mi:steel_rod", 1), item_in("mi:synthetic_rubber", 1), item_in("minecraft:blaze_powder", 1)]),
        ("part_flash_hider_556", [item_in("mi:alloy_steel_rod", 1)]),
        ("part_suppressor_9mm", [item_in("mi:steel_pipe", 1), item_in("mi:polypropylene", 1), item_in("mi:alloy_steel_plate", 1)]),
        ("part_suppressor_rifle", [item_in("mi:alloy_steel_plate", 2), item_in("mi:polypropylene", 1)]),
        ("part_tactical_light", [item_in("mi:polyethylene", 1), item_in("mi:silicon_wafer", 1), item_in("mi:control_board", 1), item_in("mi:quartz_lens", 1)]),
        ("part_muzzle_brake_127", [item_in("mi:superalloy_plate", 2), item_in("mi:tungsten_carbide_dust", 1), item_in("minecraft:ender_pearl", 1)]),
        ("mag_m9_15", [item_in("mi:steel_plate", 1), item_in("mi:steel_rod", 1), item_in("minecraft:glowstone_dust", 1)]),
        ("mag_k54_9_30", [item_in("mi:steel_plate", 2), item_in("mi:steel_rod", 1), item_in("minecraft:glowstone_dust", 1)]),
        ("mag_akm_30", [item_in("mi:steel_plate", 2), item_in("mi:bolt", 2), item_in("minecraft:glowstone_dust", 1)]),
        ("mag_m17_17", [item_in("mig:polymer_furniture", 1), item_in("mi:steel_rod", 1)]),
        ("mag_m4a1_30", [item_in("mig:polymer_furniture", 1), item_in("mi:alloy_steel_plate", 1)]),
        ("mag_m110_20", [item_in("mi:alloy_steel_plate", 2), item_in("mi:steel_rod", 1)]),
        ("mag_m240b_100", [item_in("mi:alloy_steel_plate", 2), item_in("mi:steel_plate", 2), item_in("mig:polymer_furniture", 1)]),
        ("mag_m107_10", [item_in("mi:superalloy_plate", 2), item_in("mi:titanium_sponge", 1), item_in("minecraft:ender_pearl", 1)]),
    ]:
        write_json(
            rec / "assembly" / f"{pid}.json",
            process_recipe(
                "mi:assembly",
                ins,
                [item_out(f"mig:{pid}", 1)],
                60,
                4000,
                operations=[{"operation": "mi:fastening", "duration": 60}],
            ),
        )

    # Optics (6)
    optic_recipes = [
        ("optic_m68_cco", [item_in("mi:quartz_lens", 1), item_in("mi:alloy_steel_plate", 1), item_in("mi:polyethylene", 1), item_in("mi:control_board", 1), item_in("mig:part_rail_mil_std_1913", 1)]),
        ("optic_su231", [item_in("mi:quartz_lens", 2), item_in("mi:silicon_wafer", 1), item_in("mi:control_board", 1), item_in("mig:part_rail_mil_std_1913", 1)]),
        ("optic_prism_4x32", [item_in("mi:quartz_lens", 2), item_in("mi:alloy_steel_plate", 1), item_in("mig:part_rail_mil_std_1913", 1)]),
        ("optic_lpvo_1_8x24", [item_in("mi:quartz_lens", 3), item_in("mi:alloy_steel_plate", 2), item_in("mi:silicon_wafer", 1), item_in("mig:part_rail_mil_std_1913", 1)]),
        ("optic_sniper_10x42", [item_in("mi:quartz_lens", 4), item_in("mi:superalloy_plate", 1), item_in("minecraft:ender_pearl", 1), dossier_ing("composite_armor_optics", consumed=False)]),
        ("optic_pas13", [item_in("mig:ir_bolometer_core", 1), item_in("mi:polyethylene", 2), item_in("mi:advanced_control_board", 1), dossier_ing("composite_armor_optics", consumed=False)]),
    ]
    for oid, ins in optic_recipes:
        write_json(
            rec / "assembly" / f"{oid}.json",
            process_recipe(
                "mi:assembly",
                ins,
                [item_out(f"mig:{oid}", 1)],
                100,
                4000,
                operations=[
                    {"operation": "mi:soldering", "duration": 50},
                    {"operation": "mi:testing", "duration": 50},
                ],
            ),
        )

    # Armor Plates (4)
    plate_recipes = [
        ("plate_nij_iia", [item_in("mi:synthetic_rubber", 2), item_in("mi:steel_plate", 1), item_in("minecraft:blaze_powder", 1)]),
        ("plate_nij_iiia", [item_in("mi:synthetic_rubber", 4), item_in("mi:steel_plate", 2), item_in("minecraft:glowstone_dust", 1)]),
        ("plate_nij_iii", [item_in("mi:polyethylene", 6), item_in("mi:alloy_steel_plate", 2), dossier_ing("composite_armor_optics", consumed=False)]),
        ("plate_nij_iv", [item_in("mi:titanium_sponge", 2), item_in("mi:tungsten_carbide_dust", 4), item_in("mi:polyethylene", 4), item_in("minecraft:ender_pearl", 1), dossier_ing("composite_armor_optics", consumed=False)]),
    ]
    for apid, ins in plate_recipes:
        write_json(
            rec / "assembly" / f"{apid}.json",
            process_recipe(
                "mi:assembly",
                ins,
                [item_out(f"mig:{apid}", 1)],
                120,
                4000,
                operations=[
                    {"operation": "mi:fastening", "duration": 60},
                    {"operation": "mi:testing", "duration": 60},
                ],
            ),
        )

    # ---- 7. All 11 Firearms ----
    # R1 weapons: strictly mi:fastening + consumed: true so mi:hand_assembly_bench can build them!
    r1_weapons = [
        ("weapon_m357_service", [
            item_in("mig:barrel_revolver_r1", 1, True),
            item_in("mig:receiver_revolver", 1, True),
            item_in("mig:trigger_assembly", 1, True),
            item_in("minecraft:oak_planks", 1, True),
        ]),
        ("weapon_m870", [
            item_in("mig:barrel_shotgun_r1", 1, True),
            item_in("mig:receiver_shotgun", 1, True),
            item_in("mig:trigger_assembly", 1, True),
            item_in("minecraft:oak_planks", 2, True),
        ]),
        ("weapon_m24", [
            item_in("mig:barrel_rifle_r1", 1, True),
            item_in("mig:receiver_bolt_action", 1, True),
            item_in("mig:trigger_assembly", 1, True),
            item_in("mi:steel_rod", 1, True),
        ]),
    ]
    for wid, ins in r1_weapons:
        write_json(
            rec / "assembly" / f"{wid}.json",
            process_recipe(
                "mi:assembly",
                ins,
                [item_out(f"mig:{wid}", 1)],
                120,
                4000,
                medium="mi:electric",
                operations=[{"operation": "mi:fastening", "duration": 120}],
            ),
        )

    # R2–R4 weapons: mi:assembly_station
    r2_r4_weapons = [
        ("weapon_m9", [
            item_in("mig:barrel_pistol_std", 1),
            item_in("mig:receiver_pistol", 1),
            item_in("mig:trigger_assembly", 1),
            item_in("mig:mag_m9_15", 1),
        ]),
        ("weapon_k54_9", [
            item_in("mig:barrel_pistol_std", 1),
            item_in("mig:receiver_stamped", 1),
            item_in("mig:bolt_carrier_group", 1),
            item_in("mig:trigger_assembly", 1),
            item_in("mig:mag_k54_9_30", 1),
        ]),
        ("weapon_akm", [
            item_in("mig:barrel_rifle_std", 1),
            item_in("mig:receiver_stamped", 1),
            item_in("mig:bolt_carrier_group", 1),
            item_in("mig:trigger_assembly", 1),
            item_in("mig:mag_akm_30", 1),
        ]),
        ("weapon_m17", [
            item_in("mig:barrel_pistol_match", 1),
            item_in("mig:receiver_precision", 1),
            item_in("mig:polymer_furniture", 1),
            item_in("mig:trigger_assembly", 1),
            item_in("mig:mag_m17_17", 1),
        ]),
        ("weapon_m4a1", [
            item_in("mig:barrel_rifle_match", 1),
            item_in("mig:receiver_precision", 1),
            item_in("mig:bolt_carrier_group", 1),
            item_in("mig:polymer_furniture", 1),
            item_in("mig:mag_m4a1_30", 1),
            dossier_ing("match_rifling", consumed=False),
        ]),
        ("weapon_m110", [
            item_in("mig:barrel_rifle_match", 1),
            item_in("mig:receiver_precision", 1),
            item_in("mig:bolt_carrier_group", 1),
            item_in("mig:polymer_furniture", 1),
            item_in("mig:mag_m110_20", 1),
            dossier_ing("match_rifling", consumed=False),
        ]),
        ("weapon_m240b", [
            item_in("mig:barrel_rifle_match", 1),
            item_in("mig:receiver_precision", 2),
            item_in("mig:bolt_carrier_group", 1),
            item_in("mig:part_folding_bipod", 1),
            item_in("mig:mag_m240b_100", 1),
            dossier_ing("match_rifling", consumed=False),
        ]),
        ("weapon_m107", [
            item_in("mig:barrel_heavy_match", 1),
            item_in("mig:receiver_anti_materiel", 1),
            item_in("mig:bolt_carrier_group", 1),
            item_in("mig:part_muzzle_brake_127", 1),
            item_in("mig:mag_m107_10", 1),
            dossier_ing("tungsten_penetrator", consumed=False),
        ]),
    ]
    for wid, ins in r2_r4_weapons:
        write_json(
            rec / "assembly" / f"{wid}.json",
            process_recipe(
                "mi:assembly",
                ins,
                [item_out(f"mig:{wid}", 1)],
                160,
                4000,
                operations=[
                    {"operation": "mi:fastening", "duration": 80},
                    {"operation": "mi:testing", "duration": 80},
                ],
            ),
        )

    # ---- 8. All 27 Ammo Types ----
    # R1 ammo: mi:hand_assembly_bench (mi:assembly with consumed: true, mi:fastening)
    r1_ammos = [
        ("ammo_357_bp", [
            item_in("mig:casing_357", 4, True),
            item_in("mig:proj_lead_core", 4, True),
            item_in("mig:black_powder", 1, True),
            item_in("mig:primer_percussion", 4, True),
        ], 4),
        ("ammo_12ga_buck00_bp", [
            item_in("mig:hull_12ga", 4, True),
            item_in("mig:proj_lead_core", 4, True),
            item_in("mig:black_powder", 2, True),
            item_in("mig:primer_percussion", 4, True),
        ], 4),
        ("ammo_762x51_r1", [
            item_in("mig:casing_762x51", 4, True),
            item_in("mig:proj_lead_core", 4, True),
            item_in("mig:black_powder", 2, True),
            item_in("mig:primer_percussion", 4, True),
        ], 4),
    ]
    for aid, ins, cnt in r1_ammos:
        write_json(
            rec / "assembly" / f"{aid}.json",
            process_recipe(
                "mi:assembly",
                ins,
                [item_out(f"mig:{aid}", cnt)],
                60,
                4000,
                medium="mi:electric",
                operations=[{"operation": "mi:fastening", "duration": 60}],
            ),
        )

    # R2 ammo: mi:assembly_station (or ammo_assembly_line once R3 is unlocked!)
    r2_ammos = [
        ("ammo_357_fmj", [item_in("mig:casing_357", 4), item_in("mig:proj_fmj_jacketed", 4), item_in("mig:smokeless_propellant", 1), item_in("mig:primer_boxer", 4)], 4),
        ("ammo_12ga_buck00", [item_in("mig:hull_12ga", 4), item_in("mig:proj_lead_core", 4), item_in("mig:smokeless_propellant", 1), item_in("mig:primer_boxer", 4)], 4),
        ("ammo_12ga_slug", [item_in("mig:hull_12ga", 4), item_in("mig:proj_fmj_jacketed", 4), item_in("mig:smokeless_propellant", 1), item_in("mig:primer_boxer", 4)], 4),
        ("ammo_9x19_fmj", [item_in("mig:casing_9x19", 6), item_in("mig:proj_fmj_jacketed", 6), item_in("mig:smokeless_propellant", 1), item_in("mig:primer_boxer", 6)], 6),
        ("ammo_762x39_ps", [item_in("mig:casing_762x39", 4), item_in("mig:proj_fmj_jacketed", 4), item_in("mig:smokeless_propellant", 1), item_in("mig:primer_boxer", 4)], 4),
        ("ammo_762x51_m80", [item_in("mig:casing_762x51", 4), item_in("mig:proj_fmj_jacketed", 4), item_in("mig:smokeless_propellant", 2), item_in("mig:primer_boxer", 4), dossier_ing("smokeless_nitration", consumed=False)], 4),
    ]
    for aid, ins, cnt in r2_ammos:
        write_json(
            rec / "assembly" / f"{aid}.json",
            process_recipe(
                "mi:assembly",
                ins,
                [item_out(f"mig:{aid}", cnt)],
                60,
                4000,
                operations=[
                    {"operation": "mi:fastening", "duration": 30},
                    {"operation": "mi:testing", "duration": 30},
                ],
            ),
        )

    # R3 & R4 ammo: mig:ammo_assembly on mig:ammo_assembly_line (parallel per segment!)
    r3_r4_ammos = [
        # .357 R3
        ("ammo_357_jhp", [item_in("mig:casing_357", 4), item_in("mig:proj_fmj_jacketed", 4), item_in("mig:progressive_propellant", 1), item_in("mig:primer_boxer", 4)], 4),
        # 12ga R3
        ("ammo_12ga_ap20", [item_in("mig:hull_12ga", 4), item_in("mig:proj_steel_penetrator", 4), item_in("mig:progressive_propellant", 1), item_in("mig:primer_boxer", 4)], 4),
        # 9x19 R3
        ("ammo_9x19_jhp", [item_in("mig:casing_9x19", 6), item_in("mig:proj_fmj_jacketed", 6), item_in("mig:progressive_propellant", 1), item_in("mig:primer_boxer", 6)], 6),
        ("ammo_9x19_sub", [item_in("mig:casing_9x19", 6), item_in("mig:proj_lead_core", 6), item_in("mig:smokeless_propellant", 1), item_in("mig:primer_boxer", 6), item_in("mi:polyethylene", 1)], 6),
        ("ammo_9x19_ap", [item_in("mig:casing_9x19", 6), item_in("mig:proj_steel_penetrator", 6), item_in("mig:progressive_propellant", 1), item_in("mig:primer_boxer", 6)], 6),
        # 7.62x39 R3
        ("ammo_762x39_hp", [item_in("mig:casing_762x39", 4), item_in("mig:proj_fmj_jacketed", 4), item_in("mig:progressive_propellant", 1), item_in("mig:primer_boxer", 4)], 4),
        ("ammo_762x39_ap", [item_in("mig:casing_762x39", 4), item_in("mig:proj_steel_penetrator", 4), item_in("mig:progressive_propellant", 1), item_in("mig:primer_boxer", 4)], 4),
        ("ammo_762x39_us", [item_in("mig:casing_762x39", 4), item_in("mig:proj_lead_core", 4), item_in("mig:smokeless_propellant", 1), item_in("mig:primer_boxer", 4), item_in("mi:polyethylene", 1)], 4),
        # 5.56x45 R3
        ("ammo_556_m855", [item_in("mig:casing_556x45", 6), item_in("mig:proj_steel_penetrator", 6), item_in("mig:progressive_propellant", 2), item_in("mig:primer_boxer", 6)], 6),
        ("ammo_556_m855a1", [item_in("mig:casing_556x45", 6), item_in("mig:proj_steel_penetrator", 6), item_in("mig:progressive_propellant", 2), item_in("mig:primer_boxer", 6), item_in("mi:carbide_tool", 1)], 6),
        ("ammo_556_mk262", [item_in("mig:casing_556x45", 6), item_in("mig:proj_fmj_jacketed", 6), item_in("mig:progressive_propellant", 2), item_in("mig:primer_boxer", 6), dossier_ing("match_rifling", consumed=False)], 6),
        ("ammo_556_m856", [item_in("mig:casing_556x45", 6), item_in("mig:proj_fmj_jacketed", 6), item_in("mig:progressive_propellant", 2), item_in("mig:tracer_compound", 1), item_in("mig:primer_boxer", 6)], 6),
        # 7.62x51 R3 & R4
        ("ammo_762x51_m62", [item_in("mig:casing_762x51", 4), item_in("mig:proj_fmj_jacketed", 4), item_in("mig:progressive_propellant", 2), item_in("mig:tracer_compound", 1), item_in("mig:primer_boxer", 4)], 4),
        ("ammo_762x51_m118", [item_in("mig:casing_762x51", 4), item_in("mig:proj_fmj_jacketed", 4), item_in("mig:progressive_propellant", 2), item_in("mig:primer_boxer", 4), dossier_ing("match_rifling", consumed=False)], 4),
        ("ammo_762x51_m993", [item_in("mig:casing_762x51", 4), item_in("mig:proj_tungsten_core", 4), item_in("mig:progressive_propellant", 2), item_in("mig:primer_boxer", 4), dossier_ing("tungsten_penetrator", consumed=False)], 4),
        # 12.7x99 R4
        ("ammo_127_m33", [item_in("mig:casing_127x99", 2), item_in("mig:proj_steel_penetrator", 2), item_in("mig:progressive_propellant", 4), item_in("mig:primer_boxer", 2), item_in("minecraft:ender_pearl", 1)], 2),
        ("ammo_127_m8_api", [item_in("mig:casing_127x99", 2), item_in("mig:proj_steel_penetrator", 2), item_in("mig:incendiary_compound", 1), item_in("mig:progressive_propellant", 4), item_in("mig:primer_boxer", 2)], 2),
        ("ammo_127_m903", [item_in("mig:casing_127x99", 2), item_in("mig:proj_tungsten_core", 2), item_in("mi:polyethylene", 1), item_in("mig:progressive_propellant", 4), item_in("mig:primer_boxer", 2), dossier_ing("tungsten_penetrator", consumed=False)], 2),
    ]
    for aid, ins, cnt in r3_r4_ammos:
        write_json(
            rec / "ammo_assembly" / f"{aid}.json",
            process_recipe("mig:ammo_assembly", ins, [item_out(f"mig:{aid}", cnt)], 80, 12000),
        )


def generate_tags_and_loot(data_dir: Path) -> None:
    write_json(
        data_dir / "mig" / "tags" / "item" / "munitions_hazardous.json",
        {"replace": False, "values": sorted(cat.all_hazardous_item_ids())},
    )
    write_json(
        data_dir / "mig" / "tags" / "item" / "firearms.json",
        {"replace": False, "values": [f"mig:{w['id']}" for w in cat.WEAPONS]},
    )
    write_json(
        data_dir / "mig" / "tags" / "item" / "ammunition.json",
        {"replace": False, "values": [f"mig:{a['id']}" for a in cat.AMMOS]},
    )
    write_json(
        data_dir / "mig" / "tags" / "item" / "armor_plates.json",
        {"replace": False, "values": [f"mig:{ap['id']}" for ap in cat.ARMOR_PLATES]},
    )
    write_json(
        data_dir / "minecraft" / "tags" / "block" / "mineable" / "pickaxe.json",
        {"replace": False, "values": cat.all_block_ids()},
    )
    write_json(
        data_dir / "minecraft" / "tags" / "block" / "needs_iron_tool.json",
        {"replace": False, "values": cat.all_block_ids()},
    )
    for b in cat.BLOCKS:
        bid = b["id"]
        write_json(
            data_dir / "mig" / "loot_table" / "blocks" / f"{bid}.json",
            {
                "type": "minecraft:block",
                "pools": [
                    {
                        "rolls": 1,
                        "entries": [{"type": "minecraft:item", "name": f"mig:{bid}"}],
                        "conditions": [{"condition": "minecraft:survives_explosion"}],
                    }
                ],
            },
        )


def generate_all(out_resources: Path) -> dict[str, int]:
    data_dir = out_resources / "data"
    generate_engineering(data_dir)
    generate_research(data_dir)
    generate_structures(data_dir)
    generate_mig_specs(data_dir)
    generate_recipes(data_dir)
    generate_tags_and_loot(data_dir)
    return {
        "blocks": len(cat.BLOCKS),
        "items_total": len(cat.all_item_ids()),
        "weapons": len(cat.WEAPONS),
        "ammos": len(cat.AMMOS),
        "calibers": len(cat.CALIBERS),
        "optics": len(cat.OPTICS),
        "parts": len(cat.PARTS),
        "armor_plates": len(cat.ARMOR_PLATES),
        "block_ballistics": len(cat.BLOCK_BALLISTICS),
    }


def main() -> int:
    repo_root = Path(__file__).resolve().parent.parent
    parser = argparse.ArgumentParser(description="Generate all mig datapack & engineering JSONs.")
    parser.add_argument(
        "--out",
        type=Path,
        default=repo_root / "mig-neoforge" / "src" / "main" / "resources",
        help="Target resources root directory (containing data/)",
    )
    args = parser.parse_args()
    summary = generate_all(args.out.resolve())
    print(f"[gen_mig_data] Generated data into {args.out.resolve()}: {summary}")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
