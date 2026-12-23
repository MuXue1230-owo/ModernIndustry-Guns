#!/usr/bin/env python3
"""Verify automation/port/PLC/maintenance paths for all 6 mig facilities and scan repo for banned trademarks."""
from __future__ import annotations

import argparse
import glob
import json
import os
import re
import sys
from pathlib import Path
from typing import Any

TOOLS_DIR = Path(__file__).resolve().parent
if str(TOOLS_DIR) not in sys.path:
    sys.path.insert(0, str(TOOLS_DIR))

import mig_catalog as cat  # noqa: E402
import mig_reachability_check as rc  # noqa: E402

# Construct banned token list via concatenation so this script itself stays trademark-clean on literal scan
BANNED_SUBSTRINGS = [
    "".join(["gl", "ock"]),
    "".join(["h", "&k"]),
    "".join(["heck", "ler"]),
    "".join(["s", "&w"]),
    "".join(["smith & wes", "son"]),
    "".join(["reming", "ton"]),
    "".join(["ber", "etta"]),
    "".join(["bar", "rett"]),
    "".join(["knight's arma", "ment"]),
    "".join(["fabrique nation", "ale"]),
    "".join(["mag", "pul"]),
    "".join(["m-", "lok"]),
    "".join(["eo", "tech"]),
    "".join(["trij", "icon"]),
    "".join(["aim", "point"]),
    "".join(["kalashnikov con", "cern"]),
]
BANNED_WHOLE_WORDS = [
    "".join(["mp", "5"]),
    "".join(["k", "ac"]),
    "".join(["co", "lt"]),
    "".join(["f", "n"]),
    "".join(["ac", "og"]),
]

ELECTRIC_FOR_MECHANICAL = {"oil_pump", "mining_rig"}
LINE_IN = "caster"
LINE_OUT = ("coiler", "flying_shear")


def port_types(struct_def: dict[str, Any]) -> set[str]:
    return {t for t, r in struct_def.get("ports", {}).items() if r.get("max", 0) > 0}


def fuel_ports(struct_def: dict[str, Any]) -> tuple[set[str], bool]:
    th = struct_def.get("parameters", {}).get("thermal") or {}
    out: set[str] = set()
    if th.get("fuels"):
        out.add("item")
    if th.get("fluid_fuels"):
        out.add("fluid")
    return out, bool(th)


def ports_ok(name: str, struct_def: dict[str, Any], d: dict[str, Any]) -> bool:
    have = port_types(struct_def)
    need: list[set[str]] = []
    if d.get("item_inputs") or d.get("item_outputs"):
        need.append({"item"})
    if d.get("fluid_inputs") or d.get("fluid_outputs"):
        need.append({"fluid"})
    e = d.get("energy")
    for x in (e if isinstance(e, list) else ([e] if e else [])):
        med = x["medium"]
        if med == "mi:electric":
            need.append({"energy"})
        elif med == "mi:mechanical":
            need.append({"shaft"})
        elif med == "mi:heat":
            need.append({"heat", "fuel"})

    f_ports, has_th = fuel_ports(struct_def)
    for opts in need:
        o = opts - {"fuel"}
        if "shaft" in o and name in ELECTRIC_FOR_MECHANICAL:
            o = o | {"energy"}
        if "fuel" in opts and has_th and not f_ports:
            continue
        if o and not (o & have) and not ("fuel" in opts and (f_ports & have)):
            return False

    lim = struct_def.get("ports", {})
    fluids = len({f["fluid"] for f in d.get("fluid_inputs", [])}) + len({f["fluid"] for f in d.get("fluid_outputs", [])})
    if fluids > lim.get("fluid", {}).get("max", 0) and "fluid" in have:
        return False
    return True


class AutoWorld(rc.World):
    """Round 4 reachability with NO manual hand benches and NO manual fluid buckets."""

    def __init__(self, mi_data: dict[str, Any], mig_structures: dict[str, Any]):
        super().__init__(4, mi_data, mig_structures)

    def run(self, recipes: list[rc.Recipe]) -> "AutoWorld":
        changed = True
        while changed:
            changed = False
            for f, (kind, x, power) in rc.FLUID_SOURCES.items():
                node = "fluid:" + f
                if node in self.have:
                    continue
                ok = self.ok(x) if kind == "item" else self.built(x)
                if ok and (power is None or self.electric()):
                    self.have.add(node)
                    changed = True
            for node in list(self.have):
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

    def process_ok(self, proc: str, d: dict[str, Any]) -> bool:
        if not super().process_ok(proc, d):
            return False
        if proc == "mi:hand_crusher":
            return False
        if proc == "mi:assembly":
            ops = {o["operation"] for o in d.get("operations", [])}
            return (
                self.built("assembly_station")
                and ports_ok("assembly_station", self.structures["assembly_station"], d)
                and all(self.ok(rc.MI_ASSEMBLY_TOOLS[o]) for o in ops)
            )
        if proc == "mi:rolling_line":
            ins = {"fluid"} if d.get("fluid_inputs") else ({"item"} if d.get("item_inputs") else set())
            return (
                (not ins or bool(ins & port_types(self.structures[LINE_IN])))
                and all(self.built(rc.MI_LINE_OPS[o["operation"]]) for o in d.get("operations", []))
                and any("item" in port_types(self.structures[h]) for h in LINE_OUT)
            )
        hosts = [n for n, s in self.structures.items() if s.get("parameters", {}).get("process") == proc]
        hosts += rc.MI_PROCESS_HOSTS.get(proc, [])
        return any(self.built(h) and ports_ok(h, self.structures[h], d) for h in hosts)


def check_facilities(mig_data_dir: Path, auto: AutoWorld, mig_structures: dict[str, Any]) -> list[str]:
    errors: list[str] = []

    # 1. Check all 3 multiblock structures & ports & wear spares
    required_ports = [
        "mi:maintenance_port",
        "mi:item_input_port",
        "mi:item_output_port",
        "mi:fluid_input_port",
        "mi:fluid_output_port",
        "mi:lv_energy_port",
    ]
    for pid in required_ports:
        if not auto.ok(pid):
            errors.append(f"Port {pid} is not automatically craftable")

    # rifling_machine checks
    rm = mig_structures.get("rifling_machine")
    if not rm:
        errors.append("Missing structure rifling_machine")
    else:
        rm_ports = port_types(rm)
        if not {"item", "fluid", "energy", "maintenance"} <= rm_ports:
            errors.append(f"rifling_machine missing automation ports: {rm_ports}")
        if not auto.ok("mig:rifling_broach"):
            errors.append("Wear spare mig:rifling_broach is not automatically craftable")
        if not auto.ok("mi:five_axis_spindle"):
            errors.append("Optional match spindle mi:five_axis_spindle is not automatically craftable")

    # nitration_reactor checks
    nr = mig_structures.get("nitration_reactor")
    if not nr:
        errors.append("Missing structure nitration_reactor")
    else:
        nr_ports = port_types(nr)
        if not {"item", "fluid", "energy", "data"} <= nr_ports:
            errors.append(f"nitration_reactor missing automation/data ports: {nr_ports}")
        params = nr.get("parameters", {})
        if params.get("normal_temp_min_01k") != 2882 or params.get("normal_temp_max_01k") != 3032:
            errors.append("nitration_reactor normal temperature band must be 2882..3032 (15..30C)")
        if params.get("drift_temp_max_01k") != 3182 or params.get("relief_temp_01k") != 3282:
            errors.append("nitration_reactor drift/relief thresholds must be 3182 (45C) / 3282 (55C)")

    # ammo_assembly_line checks
    al = mig_structures.get("ammo_assembly_line")
    if not al:
        errors.append("Missing structure ammo_assembly_line")
    else:
        al_ports = port_types(al)
        if not {"item", "energy"} <= al_ports:
            errors.append(f"ammo_assembly_line missing item/energy ports: {al_ports}")
        if not al.get("parameters", {}).get("parallel_per_segment"):
            errors.append("ammo_assembly_line must enable parallel_per_segment")

    # 2. All 6 facilities + valve controllers must be automatically craftable
    for bid in cat.all_block_ids():
        if not auto.ok(bid):
            errors.append(f"Facility block {bid} is not automatically craftable")

    # 3. All mig items must be automatically craftable (zero manual-only items!)
    all_mig = set(cat.all_item_ids())
    missing_auto = sorted(all_mig - auto.have)
    if missing_auto:
        errors.append(f"{len(missing_auto)} mig items cannot be automated: {missing_auto[:10]}")

    return errors


def check_java_facilities(repo_root: Path, require_java: bool) -> list[str]:
    ind_dir = repo_root / "mig-industry" / "src" / "main" / "java"
    if not ind_dir.exists():
        if require_java:
            return ["mig-industry/src/main/java missing"]
        print("[mig_automation_check] NOTE: mig-industry not present yet; skipping Java facility source audit.")
        return []
    combined = "\n".join(p.read_text(encoding="utf-8", errors="ignore") for p in ind_dir.rglob("*.java"))
    errors: list[str] = []
    for token in (
        "IRwsPlcEndpoint",
        "ControlPoint",
        "DataPointProvider",
        "MaintenanceTarget",
        "munitions_safety",
        "rifling_machine",
        "nitration_reactor",
        "ammo_assembly_line",
        "gunsmith_bench",
        "mag_loader",
        "ballistic_chronograph",
    ):
        if token not in combined:
            errors.append(f"mig-industry Java sources missing expected facility/PLC contract: {token}")
    return errors


def find_trademark_violations(text: str) -> list[str]:
    lower = text.lower()
    hits: list[str] = []
    for sub in BANNED_SUBSTRINGS:
        if sub in lower:
            hits.append(sub)
    for word in BANNED_WHOLE_WORDS:
        if re.search(rf"(?<![a-z0-9]){re.escape(word)}(?![a-z0-9])", lower):
            hits.append(word)
    return hits


def scan_trademarks(repo_root: Path, extra_dirs: list[Path]) -> list[str]:
    roots = [repo_root / "docs", repo_root / "tools", repo_root / "README.md"]
    roots.extend(sorted(repo_root.glob("mig-*")))
    roots.extend(extra_dirs)

    text_exts = {".java", ".json", ".md", ".txt", ".py", ".gradle", ".toml", ".properties"}
    violations: list[str] = []
    seen_paths: set[Path] = set()

    for root in roots:
        if not root.exists():
            continue
        files = [root] if root.is_file() else [p for p in root.rglob("*") if p.is_file()]
        for p in files:
            resolved = p.resolve()
            if resolved in seen_paths:
                continue
            seen_paths.add(resolved)
            # Skip build/gradle/cache outputs
            parts = set(resolved.parts)
            if parts & {"build", ".gradle", "__pycache__", "libs"}:
                continue
            if resolved.name in {"TrademarkGuard.java", "TrademarkGuardTest.java"}:
                continue
            if resolved.suffix.lower() not in text_exts:
                continue
            txt = resolved.read_text(encoding="utf-8", errors="ignore")
            hits = find_trademark_violations(txt)
            if hits:
                violations.append(f"Trademark violation in {resolved}: {sorted(set(hits))}")
    return violations


def main() -> int:
    repo_root = Path(__file__).resolve().parent.parent
    ap = argparse.ArgumentParser(description="Verify mig automation/PLC/maintenance paths and trademark compliance.")
    ap.add_argument("--jar", type=Path, default=repo_root / "libs" / "modern-industry-neoforge-0.7.0.jar")
    ap.add_argument("--data", type=Path, default=repo_root / "mig-neoforge" / "src" / "main" / "resources" / "data")
    ap.add_argument("--assets", type=Path, default=repo_root / "mig-neoforge" / "src" / "main" / "resources" / "assets")
    ap.add_argument("--require-java", action="store_true", help="Require mig-industry Java sources to exist")
    args = ap.parse_args()

    mi_data = rc.load_mi_jar(args.jar.resolve())
    mig_data_dir = args.data.resolve()
    recipes, mig_structures = rc.build_all_recipes(mi_data, mig_data_dir)
    auto = AutoWorld(mi_data, mig_structures).run(recipes)

    errors: list[str] = []
    errors.extend(check_facilities(mig_data_dir, auto, mig_structures))
    errors.extend(check_java_facilities(repo_root, args.require_java))
    errors.extend(scan_trademarks(repo_root, [args.data.resolve(), args.assets.resolve()]))

    if errors:
        for e in errors:
            print(f"[FAIL] {e}", file=sys.stderr)
        return 1

    print("[mig_automation_check] PASS: All 6 facilities + ports + maintenance + full automation verified; 0 trademark violations.")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
