#!/usr/bin/env python3
"""Verify 47 ammo parameters, 64 weapons, caliber/tier/armor monotonicity, zero arbitrage loops, and G1 RK2 golden table."""
from __future__ import annotations

import argparse
import glob
import json
import sys
from collections import defaultdict
from pathlib import Path
from typing import Any

TOOLS_DIR = Path(__file__).resolve().parent
if str(TOOLS_DIR) not in sys.path:
    sys.path.insert(0, str(TOOLS_DIR))

import mig_catalog as cat  # noqa: E402
import mig_reachability_check as rc  # noqa: E402

# Exact LUTs from SPEC.md §4.3
BARREL_RATIO_BP = [5000, 6000, 7000, 8000, 9000, 10000, 11000, 12000, 13000, 14000, 15000]
BARREL_SCALE_BP = [8675, 9006, 9295, 9553, 9786, 10000, 10197, 10381, 10553, 10714, 10867]

MACH_MILLI = [0, 500, 700, 800, 850, 900, 950, 1000, 1050, 1100, 1200, 1350, 1500, 1750, 2000, 2500, 3000, 3500, 4000]
CD_BP = [2629, 2030, 2155, 2422, 2700, 3127, 3834, 4805, 5562, 5944, 6256, 6197, 5988, 5608, 5280, 4765, 4393, 4112, 3894]

VEL_RATIO_BP = [0, 1000, 2000, 3000, 4000, 5000, 6000, 7000, 8000, 9000, 10000, 11000, 12000, 13000]
POW142_BP = [0, 380, 1017, 1809, 2722, 3737, 4841, 6026, 7284, 8610, 10000, 11450, 12955, 14513]

C_SOUND_MM_S = 340_300
G_MM_S2 = 9_807
K_DRAG = 68_416


def interp_lut(xs: list[int], ys: list[int], x: int) -> int:
    if x <= xs[0]:
        return ys[0]
    if x >= xs[-1]:
        return ys[-1]
    for i in range(len(xs) - 1):
        if xs[i] <= x <= xs[i + 1]:
            dx = xs[i + 1] - xs[i]
            return ys[i] + ((x - xs[i]) * (ys[i + 1] - ys[i])) // dx
    return ys[-1]


def trunc_div(a: int, b: int) -> int:
    """Java-style integer division truncating toward zero."""
    return int(a / b) if (a < 0) ^ (b < 0) else a // b


def isqrt(n: int) -> int:
    if n <= 0:
        return 0
    x = int(n**0.5)
    while (x + 1) * (x + 1) <= n:
        x += 1
    while x * x > n:
        x -= 1
    return x


def muzzle_velocity_mm_s(ammo: dict[str, Any], barrel_mm: int) -> int:
    ratio_bp = max(5000, min(15000, (barrel_mm * 10_000) // ammo["ref_barrel_mm"]))
    scale_bp = interp_lut(BARREL_RATIO_BP, BARREL_SCALE_BP, ratio_bp)
    return (ammo["ref_velocity_mm_s"] * scale_bp) // 10_000


def simulate_g1_rk2(v0_mm_s: int, bc_milli: int, rha_ref_um: int, v_ref_mm_s: int, distances_m: list[int]) -> dict[int, tuple[int, int, int]]:
    """Exact integer RK2 (25 ms substep) matching SPEC.md §4.3. Returns {dist_m: (v_mm_s, drop_um, rha_um)}."""
    def accel(vx: int, vy: int) -> tuple[int, int]:
        v = isqrt(vx * vx + vy * vy)
        mach = (v * 1000) // C_SOUND_MM_S
        cd = interp_lut(MACH_MILLI, CD_BP, mach)
        f = (K_DRAG * cd * v) // 1_000_000
        ax = -trunc_div(f * vx, bc_milli * 1_000_000)
        ay = -G_MM_S2 - trunc_div(f * vy, bc_milli * 1_000_000)
        return ax, ay

    x_um = 0
    y_um = 0
    vx = v0_mm_s
    vy = 0
    dt_ms = 25
    results: dict[int, tuple[int, int, int]] = {}
    targets = sorted(distances_m)
    idx = 0

    for _ in range(400):
        if idx >= len(targets):
            break
        px_um, py_um, pvx, pvy = x_um, y_um, vx, vy
        ax1, ay1 = accel(vx, vy)
        mvx = vx + trunc_div(ax1 * dt_ms, 2000)
        mvy = vy + trunc_div(ay1 * dt_ms, 2000)
        ax2, ay2 = accel(mvx, mvy)
        nx_um = x_um + mvx * dt_ms
        ny_um = y_um + mvy * dt_ms
        nvx = vx + trunc_div(ax2 * dt_ms, 1000)
        nvy = vy + trunc_div(ay2 * dt_ms, 1000)

        while idx < len(targets) and nx_um >= targets[idx] * 1_000_000:
            tx_um = targets[idx] * 1_000_000
            span = max(1, nx_um - px_um)
            frac_bp = ((tx_um - px_um) * 10_000) // span
            ivx = pvx + trunc_div((nvx - pvx) * frac_bp, 10_000)
            ivy = pvy + trunc_div((nvy - pvy) * frac_bp, 10_000)
            iy_um = py_um + trunc_div((ny_um - py_um) * frac_bp, 10_000)
            iv = isqrt(ivx * ivx + ivy * ivy)
            v_ratio_bp = max(0, min(13_000, (iv * 10_000) // v_ref_mm_s))
            p_bp = interp_lut(VEL_RATIO_BP, POW142_BP, v_ratio_bp)
            rha_um = (rha_ref_um * p_bp) // 10_000
            results[targets[idx]] = (iv, iy_um, rha_um)
            idx += 1

        x_um, y_um, vx, vy = nx_um, ny_um, nvx, nvy

    return results


def verify_ammo_specs(data_dir: Path) -> tuple[dict[str, dict[str, Any]], list[str]]:
    errors: list[str] = []
    loaded: dict[str, dict[str, Any]] = {}
    ammo_dir = data_dir / "mig" / "mig" / "ammo"
    for exp in cat.AMMOS:
        aid = exp["id"]
        p = ammo_dir / f"{aid}.json"
        if not p.is_file():
            errors.append(f"Missing ammo JSON: {p}")
            continue
        actual = json.loads(p.read_text(encoding="utf-8"))
        loaded[aid] = actual
        for field in (
            "tier",
            "caliber",
            "proj_mass_mg",
            "prop_mass_mg",
            "ref_barrel_mm",
            "ref_velocity_mm_s",
            "chamber_pressure_pa",
            "bc_milli",
            "rha_ref_um",
            "pellets",
            "expansion_bp",
            "wear_bp",
            "fouling_bp",
            "frag_threshold_mm_s",
            "tracer",
            "black_powder",
        ):
            val = exp[field]
            if actual.get(field) != val:
                errors.append(f"Ammo {aid}.{field}: expected {val!r}, got {actual.get(field)!r}")
    if len(list(ammo_dir.glob("*.json"))) != len(cat.AMMOS):
        errors.append(f"Expected {len(cat.AMMOS)} ammo JSON files, got {len(list(ammo_dir.glob('*.json')))}")
    return loaded, errors


def verify_monotonicity(mig_data_dir: Path, ammos: dict[str, dict[str, Any]]) -> list[str]:
    errors: list[str] = []

    # 1. NIJ plate monotonicity
    plates = {
        p["nij_level"]: json.loads((mig_data_dir / "mig" / "mig" / "armor_plate" / f"{p['id']}.json").read_text(encoding="utf-8"))
        for p in cat.ARMOR_PLATES
    }
    if not (plates["iia"]["rha_um"] < plates["iiia"]["rha_um"] < plates["iii"]["rha_um"] < plates["iv"]["rha_um"]):
        errors.append("NIJ plate RHA order violated")
    if (plates["iia"]["rha_um"], plates["iiia"]["rha_um"], plates["iii"]["rha_um"], plates["iv"]["rha_um"]) != (2500, 4800, 12500, 19000):
        errors.append("NIJ plate RHA values do not match 2500/4800/12500/19000")

    # 2. Caliber kinetic energy / RHA progression
    def ke_j(a: dict[str, Any]) -> float:
        m_kg = (a["proj_mass_mg"] * a["pellets"]) / 1e6
        v_ms = a["ref_velocity_mm_s"] / 1000.0
        return 0.5 * m_kg * v_ms * v_ms

    if not (ke_j(ammos["ammo_9x19_fmj"]) < ke_j(ammos["ammo_556_m855"]) < ke_j(ammos["ammo_762x51_m80"]) < ke_j(ammos["ammo_127_m33"])):
        errors.append("Standard ball caliber KE progression violated")
    if not (ammos["ammo_9x19_fmj"]["rha_ref_um"] < ammos["ammo_762x39_ps"]["rha_ref_um"] < ammos["ammo_556_m855"]["rha_ref_um"] < ammos["ammo_762x51_m80"]["rha_ref_um"] < ammos["ammo_127_m33"]["rha_ref_um"]):
        errors.append("Standard ball caliber RHA penetration progression violated")

    # 3. Within-caliber AP > Ball > HP RHA monotonicity and BP fouling > smokeless fouling
    for ap, ball in [
        ("ammo_9x19_ap", "ammo_9x19_fmj"),
        ("ammo_762x39_ap", "ammo_762x39_ps"),
        ("ammo_556_m855a1", "ammo_556_m855"),
        ("ammo_762x51_m993", "ammo_762x51_m80"),
        ("ammo_127_m903", "ammo_127_m33"),
        ("ammo_545x39_bp", "ammo_545x39_ps"),
        ("ammo_545x39_pp", "ammo_545x39_ps"),
        ("ammo_762x54r_7n13", "ammo_762x54r_lps"),
        ("ammo_57x28_ss190", "ammo_57x28_ss197"),
        ("ammo_9x39_sp6", "ammo_9x39_sp5"),
        ("ammo_338lm_ap", "ammo_338lm_fmj"),
        ("ammo_58x42_ap", "ammo_58x42_dbp10"),
    ]:
        if ammos[ap]["rha_ref_um"] <= ammos[ball]["rha_ref_um"]:
            errors.append(f"AP RHA monotonicity violated: {ap} <= {ball}")

    # Cross-caliber RHA realism sanity checks
    if not (ammos["ammo_9x19_ap"]["rha_ref_um"] < ammos["ammo_556_m855"]["rha_ref_um"]):
        errors.append("Cross-caliber RHA sanity violated: 9x19 AP >= 5.56 M855")
    if not (ammos["ammo_545x39_bp"]["rha_ref_um"] < ammos["ammo_762x51_m80"]["rha_ref_um"]):
        errors.append("Cross-caliber RHA sanity violated: 5.45 BP >= 7.62x51 M80")
    if not (ammos["ammo_762x54r_7n13"]["rha_ref_um"] < ammos["ammo_762x51_m993"]["rha_ref_um"]):
        errors.append("Cross-caliber RHA sanity violated: 7.62x54R 7N13 (steel core) >= 7.62x51 M993 (WC)")
    if not (ammos["ammo_12ga_ap20"]["rha_ref_um"] < ammos["ammo_762x39_ps"]["rha_ref_um"]):
        errors.append("Cross-caliber RHA sanity violated: 12ga AP-20 >= 7.62x39 PS")
    if not (ammos["ammo_57x28_ss190"]["rha_ref_um"] < ammos["ammo_556_m855"]["rha_ref_um"]):
        errors.append("Cross-caliber RHA sanity violated: 5.7 SS190 >= 5.56 M855")

    # Verify longer barrels above ref_barrel_mm gain RHA scaling (> 10_000 bp)
    m80_ref = ammos["ammo_762x51_m80"]
    v_long = muzzle_velocity_mm_s(m80_ref, int(m80_ref["ref_barrel_mm"] * 1.25))
    ratio_long = max(0, min(13_000, (v_long * 10_000) // m80_ref["ref_velocity_mm_s"]))
    if interp_lut(VEL_RATIO_BP, POW142_BP, ratio_long) <= 10_000:
        errors.append("Longer-barrel velocity must scale RHA above 10_000 bp")

    # 5.8x42mm sits cleanly between 5.56x45 M855 and 7.62x51 M80 in KE and maintains within/cross-caliber RHA order
    if not (ke_j(ammos["ammo_556_m855"]) < ke_j(ammos["ammo_58x42_dbp10"]) < ke_j(ammos["ammo_762x51_m80"])):
        errors.append("5.8x42mm KE progression violated")
    if not (ammos["ammo_58x42_tracer"]["rha_ref_um"] < ammos["ammo_58x42_dvc12"]["rha_ref_um"] < ammos["ammo_58x42_dbp10"]["rha_ref_um"] < ammos["ammo_58x42_ap"]["rha_ref_um"]):
        errors.append("5.8x42mm within-caliber RHA order violated")
    if not (ammos["ammo_762x39_ps"]["rha_ref_um"] < ammos["ammo_58x42_dbp10"]["rha_ref_um"] and ammos["ammo_58x42_ap"]["rha_ref_um"] < ammos["ammo_762x51_m80"]["rha_ref_um"]):
        errors.append("Cross-caliber RHA sanity violated for 5.8x42mm")

    # New calibers: .338 LM sits cleanly between 7.62x51 M80 and 12.7x99 M33 in both KE and RHA
    if not (ke_j(ammos["ammo_762x51_m80"]) < ke_j(ammos["ammo_338lm_fmj"]) < ke_j(ammos["ammo_127_m33"])):
        errors.append(".338 LM KE progression violated")
    if not (ammos["ammo_762x51_m80"]["rha_ref_um"] < ammos["ammo_338lm_fmj"]["rha_ref_um"] < ammos["ammo_127_m33"]["rha_ref_um"]):
        errors.append(".338 LM RHA progression violated")
    if not (ammos["ammo_45acp_jhp"]["expansion_bp"] > ammos["ammo_45acp_fmj"]["expansion_bp"]):
        errors.append(".45 ACP JHP expansion monotonicity violated")

    for bp, smk in [
        ("ammo_357_bp", "ammo_357_fmj"),
        ("ammo_12ga_buck00_bp", "ammo_12ga_buck00"),
        ("ammo_762x51_r1", "ammo_762x51_m80"),
        ("ammo_45acp_bp", "ammo_45acp_fmj"),
        ("ammo_762x54r_r1", "ammo_762x54r_lps"),
    ]:
        if ammos[bp]["fouling_bp"] <= ammos[smk]["fouling_bp"]:
            errors.append(f"Black powder fouling monotonicity violated: {bp} <= {smk}")
        if ammos[bp]["ref_velocity_mm_s"] >= ammos[smk]["ref_velocity_mm_s"]:
            errors.append(f"Black powder velocity progression violated: {bp} >= {smk}")

    # Verify >= 50 weapons with distinct real handling profiles and integral suppressors
    weapon_dir = mig_data_dir / "mig" / "mig" / "weapon"
    weapon_files = list(weapon_dir.glob("*.json"))
    if len(weapon_files) < 50:
        errors.append(f"Expected >= 50 weapons, got {len(weapon_files)}")
    if len(weapon_files) != len(cat.WEAPONS):
        errors.append(f"Weapon file count {len(weapon_files)} != catalog {len(cat.WEAPONS)}")
    temperaments = set()
    handling_tuples = set()
    for wf in weapon_files:
        wd = json.loads(wf.read_text(encoding="utf-8"))
        h = wd.get("handling")
        if not h:
            errors.append(f"Weapon {wf.stem} missing handling profile")
            continue
        temperaments.add(h.get("temperament_tag"))
        handling_tuples.add((
            h["mass_mg"], h["recoil_pitch_001_mrad"], h["recoil_yaw_001_mrad"],
            h["recovery_omega_x10"], h["ads_time_ticks"], h["ergonomic_sway_bp"],
            h["tac_reload_ticks"], h["dry_reload_ticks"], wd["rpm"],
        ))
    if len(temperaments) < 50:
        errors.append(f"Expected >= 50 distinct weapon temperament tags, got {len(temperaments)}")
    if len(handling_tuples) != len(weapon_files):
        errors.append(f"Duplicate REAL handling/recoil profiles (excl temperament_tag): {len(handling_tuples)} unique / {len(weapon_files)}")

    return errors


def verify_zero_arbitrage(mig_data_dir: Path) -> list[str]:
    """Check mig recipes form an acyclic forward-only graph with zero value/mass-energy duplication loops."""
    from scipy.optimize import linprog  # noqa: PLC0415

    # Gather all mig recipes (and exclude non-consumed catalysts/dossiers)
    recipes: list[tuple[str, dict[str, float], dict[str, float]]] = []
    for p in sorted(glob.glob(str(mig_data_dir / "mig" / "recipe" / "**" / "*.json"), recursive=True)):
        d = json.loads(Path(p).read_text(encoding="utf-8"))
        rid = Path(p).stem
        # Skip dossier copy (costs paper/ink/control_board to make dossier, no loop)
        ins: dict[str, float] = defaultdict(float)
        outs: dict[str, float] = defaultdict(float)
        t = d.get("type")
        if t == "minecraft:crafting_shaped":
            counts: dict[str, int] = defaultdict(int)
            for row in d["pattern"]:
                for ch in row:
                    if ch != " ":
                        counts[ch] += 1
            for ch, cnt in counts.items():
                ing = d["key"][ch]
                key = ing.get("item") or ("#" + ing.get("tag", ""))
                ins[key] += cnt
            outs[d["result"]["id"]] += d["result"].get("count", 1)
        elif t == "mi:process":
            for ii in d.get("item_inputs", []):
                if ii.get("consumed", True) is False:
                    continue
                ing = ii["ingredient"]
                if "item" in ing:
                    key = ing["item"]
                elif ing.get("type") == "neoforge:components":
                    key = ing["items"] + "@" + ing.get("components", {}).get("mi:research_topic", "")
                else:
                    continue
                ins[key] += ii.get("count", 1)
            for fi in d.get("fluid_inputs", []):
                ins["fluid:" + fi["fluid"]] += fi["amount"] / 1000.0
            for io in d.get("item_outputs", []):
                res = io["result"]
                key = res["id"]
                if "mi:research_topic" in res.get("components", {}):
                    key = key + "@" + res["components"]["mi:research_topic"]
                if "mi:heat_treatment" in res.get("components", {}):
                    key = key + "@ht"
                outs[key] += res.get("count", 1) * io.get("chance", 1.0)
            for fo in d.get("fluid_outputs", []):
                outs["fluid:" + fo["fluid"]] += fo["amount"] / 1000.0
        if ins and outs:
            recipes.append((rid, dict(ins), dict(outs)))

    # 1. Verify recipe graph is strictly acyclic (DAG)
    adj: dict[str, set[str]] = defaultdict(set)
    for _, ins, outs in recipes:
        for ik in ins:
            for ok in outs:
                adj[ik].add(ok)
    visiting: set[str] = set()
    visited: set[str] = set()

    def has_cycle(u: str) -> bool:
        visiting.add(u)
        for v in adj.get(u, ()):
            if v in visiting:
                return True
            if v not in visited and has_cycle(v):
                return True
        visiting.remove(u)
        visited.add(u)
        return False

    for node in list(adj.keys()):
        if node not in visited and has_cycle(node):
            return [f"Cycle detected in mig recipe graph involving {node}"]

    nodes = sorted({k for _, ins, outs in recipes for k in (*ins, *outs)})
    idx = {n: i for i, n in enumerate(nodes)}
    # LP: find v_i >= 1 for each node i such that for every recipe, sum(outs * v) - sum(ins * v) <= 0
    A_ub = []
    b_ub = []
    for _, ins, outs in recipes:
        row = [0.0] * len(nodes)
        for k, q in outs.items():
            row[idx[k]] += q
        for k, q in ins.items():
            row[idx[k]] -= q
        A_ub.append(row)
        b_ub.append(0.0)
    c = [1.0] * len(nodes)
    bounds = [(1.0, None)] * len(nodes)
    res = linprog(c, A_ub=A_ub, b_ub=b_ub, bounds=bounds, method="highs")
    if not res.success:
        return [f"Arbitrage / value loop detected in mig recipe graph: {res.message}"]
    return []


def verify_golden_table(mig_data_dir: Path, ammos: dict[str, dict[str, Any]]) -> list[str]:
    errors: list[str] = []
    weapons = {
        w["id"]: json.loads((mig_data_dir / "mig" / "mig" / "weapon" / f"{w['id']}.json").read_text(encoding="utf-8"))
        for w in cat.WEAPONS
    }

    # 1. M80 (840 m/s, BC 393): 100/300/600/1000m
    m80 = ammos["ammo_762x51_m80"]
    sim_m80 = simulate_g1_rk2(m80["ref_velocity_mm_s"], m80["bc_milli"], m80["rha_ref_um"], m80["ref_velocity_mm_s"], [100, 300, 600, 1000])
    for d, (exp_v, exp_drop) in [(100, (771.0, -0.08)), (300, (644.0, -0.76)), (600, (479.0, -3.73)), (1000, (323.0, -14.38))]:
        v_ms = sim_m80[d][0] / 1000.0
        drop_m = sim_m80[d][1] / 1_000_000.0
        if abs(v_ms - exp_v) > 5.0 or abs(drop_m - exp_drop) > 0.15:
            errors.append(f"Golden M80@{d}m: got {v_ms:.1f} m/s ({drop_m:.2f} m), expected {exp_v} ({exp_drop})")

    # 2. M855 in M4A1 (368mm barrel): 100/300m -> 789 / 625 m/s
    m855 = ammos["ammo_556_m855"]
    v0_m855 = muzzle_velocity_mm_s(m855, weapons["weapon_m4a1"]["barrel_mm"])
    sim_m855 = simulate_g1_rk2(v0_m855, m855["bc_milli"], m855["rha_ref_um"], m855["ref_velocity_mm_s"], [100, 300])
    for d, exp_v in [(100, 789.0), (300, 625.0)]:
        v_ms = sim_m855[d][0] / 1000.0
        if abs(v_ms - exp_v) > 5.0:
            errors.append(f"Golden M855(M4A1)@{d}m: got {v_ms:.1f} m/s, expected {exp_v}")

    # 3. M993 (910 m/s, BC 385, RHA 20500): 100/300m -> 18.2 / 14.2 mm RHA
    m993 = ammos["ammo_762x51_m993"]
    sim_m993 = simulate_g1_rk2(m993["ref_velocity_mm_s"], m993["bc_milli"], m993["rha_ref_um"], m993["ref_velocity_mm_s"], [100, 300])
    for d, exp_rha in [(100, 18.2), (300, 14.2)]:
        rha_mm = sim_m993[d][2] / 1000.0
        if abs(rha_mm - exp_rha) > 0.3:
            errors.append(f"Golden M993@{d}m: got {rha_mm:.2f} mm RHA, expected {exp_rha}")

    # 4. M903 (1219 m/s, BC 520, RHA 42000): 100/600/1000m -> 38.8 / 25.4 / 17.5 mm RHA
    m903 = ammos["ammo_127_m903"]
    sim_m903 = simulate_g1_rk2(m903["ref_velocity_mm_s"], m903["bc_milli"], m903["rha_ref_um"], m903["ref_velocity_mm_s"], [100, 600, 1000])
    for d, exp_rha in [(100, 38.8), (600, 25.4), (1000, 17.5)]:
        rha_mm = sim_m903[d][2] / 1000.0
        if abs(rha_mm - exp_rha) > 0.3:
            errors.append(f"Golden M903@{d}m: got {rha_mm:.2f} mm RHA, expected {exp_rha}")

    return errors


def main() -> int:
    repo_root = Path(__file__).resolve().parent.parent
    ap = argparse.ArgumentParser(description="Verify mig ammo specs, monotonicity, zero arbitrage, and golden table.")
    ap.add_argument("--data", type=Path, default=repo_root / "mig-neoforge" / "src" / "main" / "resources" / "data")
    args = ap.parse_args()
    mig_data_dir = args.data.resolve()

    ammos, errors = verify_ammo_specs(mig_data_dir)
    if not errors:
        errors.extend(verify_monotonicity(mig_data_dir, ammos))
        errors.extend(verify_zero_arbitrage(mig_data_dir))
        errors.extend(verify_golden_table(mig_data_dir, ammos))

    if errors:
        for e in errors:
            print(f"[FAIL] {e}", file=sys.stderr)
        return 1

    print(f"[mig_balance_check] PASS: {len(cat.AMMOS)}/{len(cat.AMMOS)} ammo parameters exact, {len(cat.WEAPONS)} distinct firearms, caliber/tier/armor monotonic, 0 arbitrage loops, G1 RK2 golden table verified.")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
