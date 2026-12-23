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
    "".join(["f", "n", " her", "stal"]),
    "".join(["mag", "pul"]),
    "".join(["m-", "lok"]),
    "".join(["eo", "tech"]),
    "".join(["trij", "icon"]),
    "".join(["aim", "point"]),
    "".join(["kalashnikov con", "cern"]),
    "".join(["vu", "du"]),
    "".join(["kr", "iss"]),
    "".join(["smg_vec", "tor"]),
    "".join(["vector_f", "lat"]),
    "".join(["kr", "ink"]),
    "".join(["sig sau", "er"]),
    "".join(["moss", "berg"]),
    "".join(["ben", "elli"]),
    "".join(["st", "eyr"]),
    "".join(["izhm", "ash"]),
    "".join(["cz-u", "sa"]),
    "".join(["mau", "ser"]),
    "".join(["wal", "ther"]),
    "".join(["brown", "ing"]),
    "".join(["sau", "er"]),
    "".join(["desert te", "ch"]),
    "".join(["accuracy internat", "ional"]),
]
BANNED_WHOLE_WORDS = [
    "".join(["mp", "5"]),
    "".join(["k", "ac"]),
    "".join(["co", "lt"]),
    "".join(["f", "n"]),
    "".join(["ac", "og"]),
    "".join(["r", "mr"]),
    "".join(["u", "sp"]),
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


def _parse_java_const_map(java_src: str) -> dict[str, str]:
    consts: dict[str, str] = {}
    for m in re.finditer(r'private\s+static\s+final\s+ResourceLocation\s+(\w+)\s*=\s*mig\("([^"]+)"\);', java_src):
        consts[m.group(1)] = f"mig:{m.group(2)}"
    for m in re.finditer(r'(?:public|private)\s+static\s+final\s+ResourceLocation\s+(\w+)\s*=\s*ResourceLocation\.fromNamespaceAndPath\((?:MigConstants\.MOD_ID|"([^"]+)"),\s*"([^"]+)"\);', java_src):
        ns = m.group(2) or "mig"
        consts[m.group(1)] = f"{ns}:{m.group(3)}"
    return consts


def _extract_block(src: str, marker: str) -> str:
    idx = src.find(marker)
    if idx < 0:
        return ""
    start = src.find("(", idx)
    depth = 0
    for i in range(start, len(src)):
        if src[i] == "(":
            depth += 1
        elif src[i] == ")":
            depth -= 1
            if depth == 0:
                return src[start + 1 : i]
    return ""


def _resolve_rl_expr(expr: str, consts: dict[str, str]) -> str:
    expr = expr.strip()
    m = re.fullmatch(r'mig\("([^"]+)"\)', expr)
    if m:
        return f"mig:{m.group(1)}"
    m = re.fullmatch(r'ResourceLocation\.fromNamespaceAndPath\((?:MigConstants\.MOD_ID|"([^"]+)"),\s*"([^"]+)"\)', expr)
    if m:
        ns = m.group(1) or "mig"
        return f"{ns}:{m.group(2)}"
    if expr in consts:
        return consts[expr]
    return expr


def _parse_json_recipe_spec(path: Path) -> tuple[str, int, dict[str, int], set[str], int, int]:
    d = json.loads(path.read_text(encoding="utf-8"))
    out = d["item_outputs"][0]["result"]
    out_id = out["id"]
    out_cnt = int(out.get("count", 1))
    inputs: dict[str, int] = {}
    dossiers: set[str] = set()
    for ii in d.get("item_inputs", []):
        ing = ii["ingredient"]
        if ing.get("type") == "neoforge:components" and "mi:research_topic" in ing.get("components", {}):
            dossiers.add(ing["components"]["mi:research_topic"])
        elif "item" in ing:
            inputs[ing["item"]] = inputs.get(ing["item"], 0) + int(ii.get("count", 1))
    milling = int(d.get("conditions", {}).get("capabilities", {}).get("mi:operation/milling", 0))
    duration = int(d.get("duration", 0))
    return out_id, out_cnt, inputs, dossiers, milling, duration


def check_java_recipe_parity(repo_root: Path, mig_data_dir: Path) -> list[str]:
    errors: list[str] = []
    logic_dir = repo_root / "mig-industry" / "src" / "main" / "java" / "io" / "github" / "muxue1230" / "mig" / "industry" / "logic"
    if not logic_dir.exists():
        return []

    # 1. RiflingMachineLogic parity & superset ordering
    rm_path = logic_dir / "RiflingMachineLogic.java"
    if rm_path.is_file():
        rm_src = rm_path.read_text(encoding="utf-8")
        consts = _parse_java_const_map(rm_src)
        block = _extract_block(rm_src, "public static final List<RiflingRecipe> RECIPES = List.of")
        java_rifling: list[tuple[str, dict[str, int], set[str], int, int]] = []
        pos = 0
        while True:
            idx = block.find("new RiflingRecipe(", pos)
            if idx < 0:
                break
            entry = _extract_block(block, block[idx : idx + 20]) if False else ""
            # Proper paren match starting at idx
            pstart = block.find("(", idx)
            depth = 0
            pend = pstart
            for i in range(pstart, len(block)):
                if block[i] == "(":
                    depth += 1
                elif block[i] == ")":
                    depth -= 1
                    if depth == 0:
                        pend = i
                        break
            body = block[pstart + 1 : pend]
            pos = pend + 1
            out_m = re.search(r'ResourceLocation\.fromNamespaceAndPath\(MigConstants\.MOD_ID,\s*"([^"]+)"\)', body)
            if not out_m:
                errors.append(f"Could not parse RiflingRecipe output in: {body[:80]}")
                continue
            out_id = f"mig:{out_m.group(1)}"
            inputs: dict[str, int] = {}
            for im in re.finditer(r'new\s+ItemReq\(((?:[^)(]+|\([^)(]*\))*),\s*(\d+)\)', body):
                inputs[_resolve_rl_expr(im.group(1), consts)] = int(im.group(2))
            dossiers: set[str] = set()
            dos_idx = body.find("List.of(", body.find("List.of(") + 8)
            if dos_idx >= 0:
                dp_start = body.find("(", dos_idx)
                dp_end = body.find(")", dp_start)
                dos_body = body[dp_start + 1 : dp_end].strip()
                if dos_body:
                    for tok in dos_body.split(","):
                        dossiers.add(_resolve_rl_expr(tok, consts))
            tail = re.findall(r',\s*(\d+)\s*,\s*(\d+)\s*,\s*(\d+)\s*$', body.strip())
            milling, duration = (int(tail[0][0]), int(tail[0][1])) if tail else (0, 0)
            java_rifling.append((out_id, inputs, dossiers, milling, duration))

        json_rifling = {}
        for jp in sorted((mig_data_dir / "mig" / "recipe" / "rifling").glob("*.json")):
            oid, _ocnt, jins, jdos, jmill, jdur = _parse_json_recipe_spec(jp)
            json_rifling[oid] = (jins, jdos, jmill, jdur)
        java_map = {oid: (ins, dos, mill, dur) for oid, ins, dos, mill, dur in java_rifling}
        for oid in sorted(set(json_rifling) | set(java_map)):
            if oid not in java_map:
                errors.append(f"RiflingMachineLogic missing Java recipe for JSON {oid}")
            elif oid not in json_rifling:
                errors.append(f"RiflingMachineLogic has extra Java recipe with no JSON: {oid}")
            elif java_map[oid] != json_rifling[oid]:
                errors.append(f"RiflingMachineLogic parity mismatch for {oid}: java={java_map[oid]} vs json={json_rifling[oid]}")
        # Superset shadowing check: if earlier recipe's inputs+dossiers are a subset of later recipe's, earlier shadows later
        for i in range(len(java_rifling)):
            oi, ii, di, _mi, _ti = java_rifling[i]
            for j in range(i + 1, len(java_rifling)):
                oj, ij, dj, _mj, _tj = java_rifling[j]
                if all(ij.get(k, 0) >= v for k, v in ii.items()) and di <= dj:
                    errors.append(f"RiflingMachineLogic superset shadowing: {oi} (idx {i}) shadows {oj} (idx {j})")

    # 2. AmmoAssemblyLineLogic parity & superset ordering
    al_path = logic_dir / "AmmoAssemblyLineLogic.java"
    if al_path.is_file():
        al_src = al_path.read_text(encoding="utf-8")
        consts = _parse_java_const_map(al_src)
        block = _extract_block(al_src, "public static final List<AmmoRecipe> RECIPES = List.of")
        java_ammo: list[tuple[str, int, dict[str, int], set[str], int]] = []
        pos = 0
        while True:
            idx = block.find("new AmmoRecipe(", pos)
            if idx < 0:
                break
            pstart = block.find("(", idx)
            depth = 0
            pend = pstart
            for i in range(pstart, len(block)):
                if block[i] == "(":
                    depth += 1
                elif block[i] == ")":
                    depth -= 1
                    if depth == 0:
                        pend = i
                        break
            body = block[pstart + 1 : pend]
            pos = pend + 1
            head_m = re.match(r'\s*mig\("([^"]+)"\)\s*,\s*(\d+)\s*,', body)
            if not head_m:
                errors.append(f"Could not parse AmmoRecipe header in: {body[:80]}")
                continue
            out_id = f"mig:{head_m.group(1)}"
            out_cnt = int(head_m.group(2))
            inputs: dict[str, int] = {}
            for im in re.finditer(r'req\(((?:[^)(]+|\([^)(]*\))*),\s*(\d+)\)', body):
                inputs[_resolve_rl_expr(im.group(1), consts)] = int(im.group(2))
            list_start = body.find("List.of(")
            list_open = body.find("(", list_start)
            ldepth = 0
            list_close = list_open
            for i in range(list_open, len(body)):
                if body[i] == "(":
                    ldepth += 1
                elif body[i] == ")":
                    ldepth -= 1
                    if ldepth == 0:
                        list_close = i
                        break
            after_list = body[list_close + 1 :].lstrip()
            if after_list.startswith(","):
                after_list = after_list[1:].strip()
            parts = [p.strip() for p in after_list.split(",")]
            dos_expr = parts[0] if parts else "null"
            dossiers = set() if dos_expr == "null" else {_resolve_rl_expr(dos_expr, consts)}
            duration = 80
            if len(parts) >= 2:
                dur_tok = parts[1].strip()
                if dur_tok == "DURATION_TICKS":
                    dm = re.search(r'public\s+static\s+final\s+int\s+DURATION_TICKS\s*=\s*(\d+);', al_src)
                    duration = int(dm.group(1)) if dm else 80
                elif dur_tok.isdigit():
                    duration = int(dur_tok)
            java_ammo.append((out_id, out_cnt, inputs, dossiers, duration))

        json_ammo = {}
        for jp in sorted((mig_data_dir / "mig" / "recipe" / "ammo_assembly").glob("*.json")):
            oid, ocnt, jins, jdos, _jmill, jdur = _parse_json_recipe_spec(jp)
            json_ammo[oid] = (ocnt, jins, jdos, jdur)
        java_map_a = {oid: (ocnt, ins, dos, dur) for oid, ocnt, ins, dos, dur in java_ammo}
        for oid in sorted(set(json_ammo) | set(java_map_a)):
            if oid not in java_map_a:
                errors.append(f"AmmoAssemblyLineLogic missing Java recipe for JSON {oid}")
            elif oid not in json_ammo:
                errors.append(f"AmmoAssemblyLineLogic has extra Java recipe with no JSON: {oid}")
            elif java_map_a[oid] != json_ammo[oid]:
                errors.append(f"AmmoAssemblyLineLogic parity mismatch for {oid}: java={java_map_a[oid]} vs json={json_ammo[oid]}")
        for i in range(len(java_ammo)):
            oi, _ci, ii, di, _ti = java_ammo[i]
            for j in range(i + 1, len(java_ammo)):
                oj, _cj, ij, dj, _tj = java_ammo[j]
                if all(ij.get(k, 0) >= v for k, v in ii.items()) and di <= dj:
                    errors.append(f"AmmoAssemblyLineLogic superset shadowing: {oi} (idx {i}) shadows {oj} (idx {j})")

    # 3. NitrationReactorLogic parity & superset ordering
    nr_path = logic_dir / "NitrationReactorLogic.java"
    if nr_path.is_file():
        nr_src = nr_path.read_text(encoding="utf-8")
        consts = _parse_java_const_map(nr_src)
        block = _extract_block(nr_src, "public static final List<NitrationRecipe> RECIPES = List.of")
        java_nit: list[tuple[str, int, dict[str, tuple[int, bool]], dict[str, int], int, set[str], int]] = []
        pos = 0
        while True:
            idx = block.find("new NitrationRecipe(", pos)
            if idx < 0:
                break
            pstart = block.find("(", idx)
            depth = 0
            pend = pstart
            for i in range(pstart, len(block)):
                if block[i] == "(":
                    depth += 1
                elif block[i] == ")":
                    depth -= 1
                    if depth == 0:
                        pend = i
                        break
            body = block[pstart + 1 : pend]
            pos = pend + 1
            out_m = re.search(r'ResourceLocation\.fromNamespaceAndPath\(MigConstants\.MOD_ID,\s*"([^"]+)"\)', body)
            if not out_m:
                errors.append(f"Could not parse NitrationRecipe output in: {body[:80]}")
                continue
            out_id = f"mig:{out_m.group(1)}"
            after_out = body[out_m.end() :].lstrip()
            cnt_m = re.match(r',\s*(\d+)\s*,', after_out)
            out_cnt = int(cnt_m.group(1)) if cnt_m else 0

            # Extract the two List.of(...) blocks: items and fluids
            lists: list[str] = []
            lpos = 0
            while len(lists) < 2:
                li = body.find("List.of(", lpos)
                if li < 0:
                    break
                lo = body.find("(", li)
                ldepth = 0
                lc = lo
                for i in range(lo, len(body)):
                    if body[i] == "(":
                        ldepth += 1
                    elif body[i] == ")":
                        ldepth -= 1
                        if ldepth == 0:
                            lc = i
                            break
                lists.append(body[lo + 1 : lc])
                lpos = lc + 1
            item_ins: dict[str, tuple[int, bool]] = {}
            if len(lists) >= 1:
                for im in re.finditer(r'new\s+ItemReq\(((?:[^)(]+|\([^)(]*\))*),\s*(\d+),\s*(true|false)\)', lists[0]):
                    item_ins[_resolve_rl_expr(im.group(1), consts)] = (int(im.group(2)), im.group(3) == "true")
            fluid_ins: dict[str, int] = {}
            if len(lists) >= 2:
                for fm in re.finditer(r'new\s+FluidReq\(((?:[^)(]+|\([^)(]*\))*),\s*(\d+)L?\)', lists[1]):
                    fluid_ins[_resolve_rl_expr(fm.group(1), consts)] = int(fm.group(2))
            after_fluids = body[lpos:].lstrip()
            if after_fluids.startswith(","):
                after_fluids = after_fluids[1:].strip()
            tail_parts = [p.strip() for p in after_fluids.split(",")]
            steam_mb = int(tail_parts[0].rstrip("L")) if tail_parts and tail_parts[0].rstrip("L").isdigit() else 0
            dos_expr = tail_parts[1] if len(tail_parts) >= 2 else "null"
            dossiers = set() if dos_expr == "null" else {_resolve_rl_expr(dos_expr, consts)}
            duration = int(tail_parts[2]) if len(tail_parts) >= 3 and tail_parts[2].isdigit() else 0
            java_nit.append((out_id, out_cnt, item_ins, fluid_ins, steam_mb, dossiers, duration))

        json_nit = {}
        for jp in sorted((mig_data_dir / "mig" / "recipe" / "nitration").glob("*.json")):
            d = json.loads(jp.read_text(encoding="utf-8"))
            out = d["item_outputs"][0]["result"]
            oid = out["id"]
            ocnt = int(out.get("count", 1))
            j_items: dict[str, tuple[int, bool]] = {}
            j_dos: set[str] = set()
            for ii in d.get("item_inputs", []):
                ing = ii["ingredient"]
                if ing.get("type") == "neoforge:components" and "mi:research_topic" in ing.get("components", {}):
                    j_dos.add(ing["components"]["mi:research_topic"])
                elif "item" in ing:
                    j_items[ing["item"]] = (int(ii.get("count", 1)), bool(ii.get("consumed", True)))
            j_fluids: dict[str, int] = {}
            for fi in d.get("fluid_inputs", []):
                fid = fi["fluid"]
                if fid != "minecraft:water":
                    j_fluids[fid] = int(fi["amount"])
            j_steam = sum(int(fo["amount"]) for fo in d.get("fluid_outputs", []) if fo.get("fluid") == "mi:low_pressure_steam")
            jdur = int(d.get("duration", 0))
            json_nit[oid] = (ocnt, j_items, j_fluids, j_steam, j_dos, jdur)
        java_map_n = {oid: (ocnt, iin, fin, stm, dos, dur) for oid, ocnt, iin, fin, stm, dos, dur in java_nit}
        for oid in sorted(set(json_nit) | set(java_map_n)):
            if oid not in java_map_n:
                errors.append(f"NitrationReactorLogic missing Java recipe for JSON {oid}")
            elif oid not in json_nit:
                errors.append(f"NitrationReactorLogic has extra Java recipe with no JSON: {oid}")
            elif java_map_n[oid] != json_nit[oid]:
                errors.append(f"NitrationReactorLogic parity mismatch for {oid}: java={java_map_n[oid]} vs json={json_nit[oid]}")
        for i in range(len(java_nit)):
            oi, _ci, ii, fi, _si, di, _ti = java_nit[i]
            for j in range(i + 1, len(java_nit)):
                oj, _cj, ij, fj, _sj, dj, _tj = java_nit[j]
                if (all(ij.get(k, (0, False))[0] >= v[0] for k, v in ii.items())
                        and all(fj.get(k, 0) >= v for k, v in fi.items())
                        and di <= dj):
                    errors.append(f"NitrationReactorLogic superset shadowing: {oi} (idx {i}) shadows {oj} (idx {j})")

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
            # Scan ALL filenames (including binary .png/.ogg assets) for banned trademarks
            name_hits = find_trademark_violations(resolved.name)
            if name_hits:
                violations.append(f"Trademark violation in filename {resolved}: {sorted(set(name_hits))}")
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
    errors.extend(check_java_recipe_parity(repo_root, mig_data_dir))
    errors.extend(scan_trademarks(repo_root, [args.data.resolve(), args.assets.resolve()]))

    if errors:
        for e in errors:
            print(f"[FAIL] {e}", file=sys.stderr)
        return 1

    print("[mig_automation_check] PASS: All 6 facilities + ports + maintenance + full automation verified; 0 trademark violations.")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
