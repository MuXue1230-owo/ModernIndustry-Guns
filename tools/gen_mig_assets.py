#!/usr/bin/env python3
"""Procedurally generate all Modern Industry: Guns (mig) models, PNGs, OGG SFX, lang, and pose JSONs."""
from __future__ import annotations

import argparse
import hashlib
import io
import json
import math
import random
import struct
import sys
import zlib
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


# ---------------- Pure-Python PNG Encoder (RGBA8) ----------------
def _png_chunk(tag: bytes, data: bytes) -> bytes:
    crc = zlib.crc32(tag + data) & 0xFFFFFFFF
    return struct.pack(">I", len(data)) + tag + data + struct.pack(">I", crc)


def write_png(path: Path, width: int, height: int, pixels: list[tuple[int, int, int, int]]) -> None:
    assert len(pixels) == width * height
    raw = bytearray()
    for y in range(height):
        raw.append(0)  # filter type 0
        row_start = y * width
        for x in range(width):
            r, g, b, a = pixels[row_start + x]
            raw.extend((r & 255, g & 255, b & 255, a & 255))
    ihdr = struct.pack(">IIBBBBB", width, height, 8, 6, 0, 0, 0)
    idat = zlib.compress(bytes(raw), level=9)
    png = b"\x89PNG\r\n\x1a\n" + _png_chunk(b"IHDR", ihdr) + _png_chunk(b"IDAT", idat) + _png_chunk(b"IEND", b"")
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_bytes(png)


def make_canvas(w: int, h: int, fill: tuple[int, int, int, int] = (0, 0, 0, 0)) -> list[tuple[int, int, int, int]]:
    return [fill] * (w * h)


def put_px(buf: list[tuple[int, int, int, int]], w: int, h: int, x: int, y: int, col: tuple[int, int, int, int]) -> None:
    if 0 <= x < w and 0 <= y < h:
        buf[y * w + x] = col


def fill_rect(
    buf: list[tuple[int, int, int, int]],
    w: int,
    h: int,
    x0: int,
    y0: int,
    x1: int,
    y1: int,
    col: tuple[int, int, int, int],
) -> None:
    for y in range(y0, y1 + 1):
        for x in range(x0, x1 + 1):
            put_px(buf, w, h, x, y, col)


def seed_rng(name: str) -> random.Random:
    digest = hashlib.sha256(name.encode("utf-8")).digest()
    return random.Random(int.from_bytes(digest[:8], "little"))


def jitter(col: tuple[int, int, int], rng: random.Random, amp: int = 8) -> tuple[int, int, int, int]:
    return (
        max(0, min(255, col[0] + rng.randint(-amp, amp))),
        max(0, min(255, col[1] + rng.randint(-amp, amp))),
        max(0, min(255, col[2] + rng.randint(-amp, amp))),
        255,
    )


def gen_block_textures(tex_dir: Path) -> None:
    palettes = {
        "rifling_machine_controller": ((92, 98, 108), (220, 140, 40)),
        "nitration_reactor_controller": ((110, 118, 126), (70, 200, 130)),
        "ammo_assembly_line_controller": ((84, 92, 104), (80, 180, 235)),
        "gunsmith_bench": ((120, 88, 58), (160, 168, 178)),
        "mag_loader": ((98, 104, 112), (210, 185, 65)),
        "ballistic_chronograph": ((72, 78, 86), (95, 230, 140)),
        "nitration_control_valve": ((104, 112, 120), (225, 75, 65)),
    }
    for b in cat.BLOCKS:
        bid = b["id"]
        base, accent = palettes[bid]
        rng = seed_rng("block:" + bid)
        # Side & top
        for face in ("side", "top"):
            px = make_canvas(16, 16, (*base, 255))
            for y in range(16):
                for x in range(16):
                    border = x in (0, 15) or y in (0, 15)
                    c = tuple(max(0, ch - 28) for ch in base) if border else base
                    put_px(px, 16, 16, x, y, jitter(c, rng, 6))
            if face == "top":
                fill_rect(px, 16, 16, 4, 4, 11, 11, (*accent, 255))
                fill_rect(px, 16, 16, 5, 5, 10, 10, (32, 36, 40, 255))
            write_png(tex_dir / "block" / f"{bid}_{face}.png", 16, 16, px)

        # Front with industrial CRT/gauge panel
        front = make_canvas(16, 16, (*base, 255))
        for y in range(16):
            for x in range(16):
                border = x in (0, 15) or y in (0, 15)
                c = tuple(max(0, ch - 28) for ch in base) if border else base
                put_px(front, 16, 16, x, y, jitter(c, rng, 5))
        fill_rect(front, 16, 16, 3, 3, 12, 9, (24, 30, 34, 255))
        for x in range(4, 12):
            put_px(front, 16, 16, x, 6, (*accent, 255))
        put_px(front, 16, 16, 4, 12, (215, 65, 55, 255))
        put_px(front, 16, 16, 7, 12, (225, 190, 55, 255))
        put_px(front, 16, 16, 10, 12, (75, 215, 95, 255))
        write_png(tex_dir / "block" / f"{bid}_front.png", 16, 16, front)


def _finish_palette(finish: str) -> tuple[tuple[int, int, int], tuple[int, int, int], tuple[int, int, int]]:
    """Return (receiver, barrel_metal, furniture_trim) RGB palette."""
    table = {
        "blued": ((66, 72, 82), (46, 52, 62), (96, 66, 44)),
        "blued_wood": ((64, 70, 80), (44, 50, 58), (138, 86, 48)),
        "blued_bakelite": ((62, 68, 78), (44, 50, 58), (146, 76, 44)),
        "parkerized": ((88, 94, 92), (62, 68, 66), (72, 76, 74)),
        "parkerized_wood": ((86, 92, 90), (60, 66, 64), (126, 84, 50)),
        "matte_steel": ((76, 82, 90), (50, 56, 64), (58, 62, 68)),
        "matte_polymer": ((58, 62, 68), (44, 48, 54), (48, 52, 58)),
        "fde_polymer": ((156, 134, 96), (52, 56, 62), (138, 116, 82)),
        "fde_steel": ((142, 122, 88), (62, 66, 72), (124, 106, 76)),
        "od_polymer": ((84, 96, 72), (48, 52, 58), (72, 84, 62)),
        "od_parkerized": ((82, 94, 74), (56, 62, 64), (66, 78, 58)),
        "stainless": ((166, 174, 182), (138, 146, 156), (92, 66, 46)),
        "nitride_black": ((52, 56, 64), (38, 42, 48), (66, 70, 78)),
    }
    return table.get(finish, ((78, 84, 92), (50, 56, 64), (72, 76, 82)))


def gen_weapon_textures(tex_dir: Path) -> None:
    for w in cat.WEAPONS:
        wid = w["id"]
        arch = w.get("archetype", "ar_rifle")
        rec_col, brl_col, trim_col = _finish_palette(w.get("finish", "matte_steel"))
        mag_col = (54, 58, 64) if "wood" not in w.get("finish", "") else (86, 72, 58)
        rng = seed_rng("weapon:" + wid)

        rec = make_canvas(32, 32)
        brl = make_canvas(32, 32)
        comp = make_canvas(32, 32)

        if arch in ("revolver", "revolver_long"):
            # Classic cylinder revolver silhouette
            fill_rect(rec, 32, 32, 7, 16, 11, 24, (*trim_col, 255))  # curved grip
            fill_rect(rec, 32, 32, 9, 13, 18, 17, (*rec_col, 255))  # frame
            fill_rect(rec, 32, 32, 12, 12, 16, 16, (*brl_col, 255))  # cylinder
            fill_rect(rec, 32, 32, 12, 17, 14, 19, (*brl_col, 255))  # trigger guard
            brl_end = 28 if arch == "revolver_long" else 24
            fill_rect(brl, 32, 32, 18, 12, brl_end, 14, (*brl_col, 255))  # barrel
            fill_rect(brl, 32, 32, 18, 14, brl_end - 2, 15, (*rec_col, 255))  # underlug
            put_px(brl, 32, 32, brl_end, 11, (205, 190, 95, 255))  # front sight
        elif arch in ("pistol", "compact_pistol", "pistol_comp"):
            x0 = 9 if arch == "compact_pistol" else 7
            slide_end = 21 if arch == "compact_pistol" else 24 if arch == "pistol_comp" else 22
            fill_rect(rec, 32, 32, x0 + 1, 16, x0 + 4, 24, (*trim_col, 255))  # grip
            fill_rect(rec, 32, 32, x0, 12, slide_end - 3, 15, (*rec_col, 255))  # slide
            fill_rect(rec, 32, 32, x0 + 1, 15, slide_end - 3, 16, (*trim_col, 255))  # frame
            fill_rect(rec, 32, 32, x0 + 4, 16, x0 + 7, 19, (*brl_col, 255))  # trigger guard
            fill_rect(brl, 32, 32, slide_end - 3, 12, slide_end, 14, (*brl_col, 255))  # barrel tip
            if arch == "pistol_comp":
                fill_rect(brl, 32, 32, 23, 12, 26, 15, (*rec_col, 255))  # compensator
                fill_rect(rec, 32, 32, x0 + 2, 22, x0 + 5, 27, (*mag_col, 255))  # extended mag
        elif arch in ("smg", "smg_cb_45", "bullpup_pdw"):
            if arch == "bullpup_pdw":
                fill_rect(rec, 32, 32, 5, 12, 22, 18, (*trim_col, 255))
                fill_rect(rec, 32, 32, 9, 10, 22, 12, (*mag_col, 255))  # top horizontal mag
                fill_rect(rec, 32, 32, 12, 18, 15, 22, (*brl_col, 255))  # grip hole
                fill_rect(brl, 32, 32, 22, 13, 25, 15, (*brl_col, 255))
            elif arch == "smg_cb_45":
                fill_rect(rec, 32, 32, 3, 13, 8, 16, (*trim_col, 255))  # folding stock
                fill_rect(rec, 32, 32, 8, 12, 21, 17, (*rec_col, 255))
                fill_rect(rec, 32, 32, 15, 17, 20, 22, (*trim_col, 255))  # delayed-blowback housing
                fill_rect(rec, 32, 32, 16, 22, 19, 27, (*mag_col, 255))  # angled mag
                fill_rect(rec, 32, 32, 9, 17, 12, 23, (*trim_col, 255))  # grip
                fill_rect(brl, 32, 32, 21, 13, 25, 15, (*brl_col, 255))
            else:
                fill_rect(rec, 32, 32, 3, 13, 7, 15, (*brl_col, 255))  # wire stock
                fill_rect(rec, 32, 32, 7, 12, 19, 17, (*rec_col, 255))
                fill_rect(rec, 32, 32, 8, 17, 11, 24, (*trim_col, 255))
                fill_rect(rec, 32, 32, 14, 17, 17, 26, (*mag_col, 255))
                fill_rect(brl, 32, 32, 19, 13, 26, 15, (*brl_col, 255))
        elif arch in ("shotgun_db", "shotgun", "shotgun_mag", "shotgun_heavy"):
            fill_rect(rec, 32, 32, 2, 15, 8, 20, (*trim_col, 255))  # stock
            fill_rect(rec, 32, 32, 8, 13, 17, 17, (*rec_col, 255))  # receiver
            if arch == "shotgun_db":
                fill_rect(brl, 32, 32, 17, 12, 30, 14, (*brl_col, 255))  # upper barrel
                fill_rect(brl, 32, 32, 17, 14, 30, 16, (*rec_col, 255))  # lower barrel
                fill_rect(rec, 32, 32, 16, 15, 22, 17, (*trim_col, 255))  # wood forend
            else:
                fill_rect(brl, 32, 32, 17, 12, 29, 14, (*brl_col, 255))  # barrel
                fill_rect(brl, 32, 32, 17, 15, 27, 16, (*rec_col, 255))  # mag tube
                fill_rect(rec, 32, 32, 18, 16, 23, 18, (*trim_col, 255))  # pump forend
                if arch == "shotgun_mag":
                    fill_rect(rec, 32, 32, 13, 17, 17, 25, (*mag_col, 255))
                if arch == "shotgun_heavy":
                    fill_rect(brl, 32, 32, 17, 11, 26, 12, (*rec_col, 255))  # heat shield
        elif arch in ("lmg", "lmg_belt"):
            fill_rect(rec, 32, 32, 1, 14, 8, 19, (*trim_col, 255))  # stock
            fill_rect(rec, 32, 32, 8, 11, 20, 17, (*rec_col, 255))  # heavy receiver
            fill_rect(rec, 32, 32, 9, 17, 12, 23, (*trim_col, 255))  # grip
            if arch == "lmg_belt":
                fill_rect(rec, 32, 32, 13, 17, 19, 25, (*trim_col, 255))  # belt box
            else:
                fill_rect(rec, 32, 32, 14, 17, 17, 26, (*mag_col, 255))  # 45-rd mag
            fill_rect(brl, 32, 32, 20, 12, 29, 14, (*brl_col, 255))  # heavy barrel
            fill_rect(brl, 32, 32, 20, 15, 26, 16, (*rec_col, 255))  # gas tube
            fill_rect(brl, 32, 32, 26, 15, 27, 21, (*brl_col, 255))  # bipod leg
        elif arch in ("amr", "amr_bullpup"):
            if arch == "amr_bullpup":
                fill_rect(rec, 32, 32, 1, 12, 14, 18, (*rec_col, 255))
                fill_rect(rec, 32, 32, 4, 18, 8, 24, (*mag_col, 255))  # rear mag
                fill_rect(rec, 32, 32, 10, 18, 13, 23, (*trim_col, 255))  # grip
            else:
                fill_rect(rec, 32, 32, 1, 13, 7, 18, (*trim_col, 255))  # heavy stock
                fill_rect(rec, 32, 32, 7, 12, 17, 17, (*rec_col, 255))
                fill_rect(rec, 32, 32, 12, 17, 16, 23, (*mag_col, 255))
                fill_rect(rec, 32, 32, 8, 17, 11, 22, (*trim_col, 255))
            fill_rect(brl, 32, 32, 16, 12, 28, 15, (*brl_col, 255))  # heavy barrel
            fill_rect(brl, 32, 32, 28, 11, 31, 16, (*rec_col, 255))  # tank muzzle brake
            fill_rect(brl, 32, 32, 22, 16, 23, 22, (*brl_col, 255))  # heavy bipod
        elif arch in ("bullpup_rifle", "bullpup_sniper"):
            fill_rect(rec, 32, 32, 3, 12, 20, 18, (*trim_col, 255))
            fill_rect(rec, 32, 32, 9, 11, 19, 13, (*rec_col, 255))  # upper rail
            fill_rect(rec, 32, 32, 6, 18, 9, 25, (*mag_col, 255))  # rear bullpup mag
            fill_rect(rec, 32, 32, 13, 18, 16, 23, (*rec_col, 255))  # forward grip
            end_x = 30 if arch == "bullpup_sniper" else 28
            fill_rect(brl, 32, 32, 20, 13, end_x, 15, (*brl_col, 255))
            if arch == "bullpup_sniper":
                fill_rect(brl, 32, 32, 28, 12, 31, 16, (*rec_col, 255))
        elif arch in ("suppressed_dmr", "suppressed_rifle"):
            fill_rect(rec, 32, 32, 2, 14, 9, 19, (*trim_col, 255))  # stock
            fill_rect(rec, 32, 32, 9, 12, 18, 17, (*rec_col, 255))  # receiver
            fill_rect(rec, 32, 32, 9, 17, 12, 23, (*trim_col, 255))
            mag_h = 23 if arch == "suppressed_dmr" else 25
            fill_rect(rec, 32, 32, 14, 17, 17, mag_h, (*mag_col, 255))
            fill_rect(brl, 32, 32, 18, 12, 30, 16, (*brl_col, 255))  # fat integral suppressor
        elif arch == "ak_modern":
            # Modern inline AK (AK-12 / AK-15): aligned folding stock, full-length ribbed top rail, slotted handguard, curved AK mag, muzzle brake
            fill_rect(rec, 32, 32, 2, 12, 8, 16, (*trim_col, 255))  # inline collapsible stock
            fill_rect(rec, 32, 32, 2, 16, 4, 18, (*trim_col, 255))  # stock buttpad heel
            fill_rect(rec, 32, 32, 8, 12, 19, 17, (*rec_col, 255))  # receiver
            fill_rect(rec, 32, 32, 8, 11, 24, 11, (*brl_col, 255))  # full-length top rail
            for rx in range(9, 24, 2):
                put_px(rec, 32, 32, rx, 11, (*trim_col, 255))  # rail ribs
            fill_rect(rec, 32, 32, 9, 17, 12, 23, (*trim_col, 255))  # ergonomic grip
            fill_rect(rec, 32, 32, 14, 17, 17, 24, (*mag_col, 255))  # curved 30rd AK mag
            if wid == "weapon_ak15":
                fill_rect(rec, 32, 32, 15, 22, 19, 27, (*mag_col, 255))  # deeper 7.62x39 mag curve
                fill_rect(rec, 32, 32, 19, 12, 24, 16, (*trim_col, 255))  # handguard
                fill_rect(rec, 32, 32, 20, 14, 23, 14, (*brl_col, 255))  # side rail slot
                fill_rect(brl, 32, 32, 24, 12, 28, 15, (*brl_col, 255))  # heavy 7.62 barrel & gas block
                fill_rect(brl, 32, 32, 28, 11, 30, 15, (*rec_col, 255))  # 7.62 muzzle brake
            else:
                fill_rect(rec, 32, 32, 15, 22, 18, 26, (*mag_col, 255))  # 5.45x39 mag curve
                fill_rect(rec, 32, 32, 19, 12, 24, 16, (*trim_col, 255))  # handguard
                fill_rect(rec, 32, 32, 20, 14, 23, 14, (*brl_col, 255))  # side rail slot
                fill_rect(brl, 32, 32, 24, 13, 28, 15, (*brl_col, 255))  # 415mm barrel
                fill_rect(brl, 32, 32, 28, 12, 30, 15, (*rec_col, 255))  # 5.45 muzzle brake
        elif arch == "piston_rifle_191":
            # QBZ-191: sleek monolithic upper rail, compact telescoping polymer stock, straight-curved 5.8x42 mag, 368mm barrel + slot handguard
            fill_rect(rec, 32, 32, 2, 12, 8, 17, (*trim_col, 255))  # compact telescoping stock
            fill_rect(rec, 32, 32, 8, 12, 18, 17, (*rec_col, 255))  # upper/lower receiver
            fill_rect(rec, 32, 32, 8, 11, 24, 12, (*brl_col, 255))  # monolithic upper rail
            fill_rect(rec, 32, 32, 9, 17, 12, 23, (*trim_col, 255))  # pistol grip
            fill_rect(rec, 32, 32, 14, 17, 17, 25, (*mag_col, 255))  # straight-curved 5.8x42 mag
            put_px(rec, 32, 32, 17, 25, (*mag_col, 255))
            fill_rect(rec, 32, 32, 18, 12, 24, 16, (*trim_col, 255))  # slot handguard
            fill_rect(rec, 32, 32, 19, 14, 23, 14, (*brl_col, 255))  # handguard slot vents
            fill_rect(brl, 32, 32, 24, 13, 28, 15, (*brl_col, 255))  # exposed 368mm barrel + brake
        elif arch == "dmr_191":
            # QBU-191: long free-floated slot handguard, heavy cheek-riser stock, 20rd precision mag, folded bipod, 508mm heavy barrel
            fill_rect(rec, 32, 32, 1, 12, 8, 18, (*trim_col, 255))  # heavy precision stock
            fill_rect(rec, 32, 32, 2, 11, 6, 12, (*rec_col, 255))  # cheek riser
            fill_rect(rec, 32, 32, 8, 12, 18, 17, (*rec_col, 255))  # receiver
            fill_rect(rec, 32, 32, 8, 11, 25, 12, (*brl_col, 255))  # monolithic top rail
            fill_rect(rec, 32, 32, 9, 17, 12, 23, (*trim_col, 255))  # grip
            fill_rect(rec, 32, 32, 14, 17, 17, 23, (*mag_col, 255))  # 20rd precision mag
            fill_rect(rec, 32, 32, 18, 12, 25, 16, (*trim_col, 255))  # long free-floated handguard
            fill_rect(rec, 32, 32, 19, 14, 24, 14, (*brl_col, 255))  # handguard slots
            fill_rect(brl, 32, 32, 19, 13, 30, 15, (*brl_col, 255))  # 508mm heavy barrel
            fill_rect(brl, 32, 32, 29, 12, 31, 15, (*rec_col, 255))  # precision muzzle brake
            fill_rect(brl, 32, 32, 20, 16, 25, 18, (*brl_col, 255))  # folded bipod housing
            fill_rect(brl, 32, 32, 24, 16, 25, 20, (*brl_col, 255))  # folded bipod legs
        elif arch in ("bolt_wood", "sniper_bolt", "sniper_magnum", "dmr_svd", "dmr_ebr", "ar_dmr", "rifle_wood"):
            fill_rect(rec, 32, 32, 1, 14, 9, 20, (*trim_col, 255))  # stock
            fill_rect(rec, 32, 32, 9, 12, 19, 17, (*rec_col, 255))  # receiver
            fill_rect(rec, 32, 32, 10, 11, 18, 12, (*brl_col, 255))  # optic rail
            if arch in ("dmr_svd", "dmr_ebr", "ar_dmr", "sniper_magnum"):
                fill_rect(rec, 32, 32, 14, 17, 17, 23, (*mag_col, 255))
                fill_rect(rec, 32, 32, 9, 17, 12, 22, (*trim_col, 255))
            fill_rect(brl, 32, 32, 19, 13, 30, 15, (*brl_col, 255))  # long barrel
            if arch == "sniper_magnum":
                fill_rect(brl, 32, 32, 29, 12, 31, 16, (*rec_col, 255))
        else:
            # Conventional AR / AK / battle rifle / short carbine
            short = arch in ("ak_short", "ar_short")
            long_r = arch in ("ar_long",)
            fill_rect(rec, 32, 32, 2, 14, 8, 19, (*trim_col, 255))  # stock
            fill_rect(rec, 32, 32, 8, 12, 19, 17, (*rec_col, 255))  # receiver
            fill_rect(rec, 32, 32, 9, 17, 12, 23, (*trim_col, 255))  # grip
            fill_rect(rec, 32, 32, 14, 17, 17, 25, (*mag_col, 255))  # curved/straight mag
            if arch in ("ak_rifle", "ak_short"):
                fill_rect(rec, 32, 32, 15, 22, 18, 26, (*mag_col, 255))  # AK curve
            fill_rect(rec, 32, 32, 18, 13, 23 if not short else 21, 16, (*trim_col, 255))  # handguard
            brl_end = 30 if long_r else 25 if short else 28
            fill_rect(brl, 32, 32, 21 if short else 19, 13, brl_end, 15, (*brl_col, 255))

        for i in range(32 * 32):
            if rec[i][3] > 0:
                rec[i] = jitter(rec[i][:3], rng, 6)
                comp[i] = rec[i]
            if brl[i][3] > 0:
                brl[i] = jitter(brl[i][:3], rng, 6)
                comp[i] = brl[i]

        write_png(tex_dir / "item" / f"{wid}_receiver.png", 32, 32, rec)
        write_png(tex_dir / "item" / f"{wid}_barrel.png", 32, 32, brl)
        write_png(tex_dir / "item" / f"{wid}.png", 32, 32, comp)


def gen_item_textures(tex_dir: Path) -> None:
    # Ammo (16x16 cartridge silhouette)
    for a in cat.AMMOS:
        aid = a["id"]
        rng = seed_rng("ammo:" + aid)
        px = make_canvas(16, 16)
        brass = (206, 168, 72) if not a["black_powder"] else (175, 130, 62)
        if "12ga" in aid:
            hull = (168, 42, 42) if "buck" in aid else (48, 115, 72)
            fill_rect(px, 16, 16, 6, 3, 9, 10, (*hull, 255))
            fill_rect(px, 16, 16, 6, 11, 9, 13, (*brass, 255))
        else:
            tip = (195, 115, 65)
            if "ap" in aid or "m993" in aid or "m903" in aid or "m855a1" in aid:
                tip = (45, 48, 56)
            elif "m856" in aid or "m62" in aid or a.get("tracer"):
                tip = (225, 65, 50)
            elif "jhp" in aid or "hp" in aid:
                tip = (210, 175, 95)
            fill_rect(px, 16, 16, 7, 2, 8, 5, (*tip, 255))
            fill_rect(px, 16, 16, 6, 6, 9, 13, (*brass, 255))
        for i, c in enumerate(px):
            if c[3] > 0:
                px[i] = jitter(c[:3], rng, 7)
        write_png(tex_dir / "item" / f"{aid}.png", 16, 16, px)

    # Optics (32x32)
    for o in cat.OPTICS:
        oid = o["id"]
        rng = seed_rng("optic:" + oid)
        px = make_canvas(32, 32)
        body = (48, 54, 60) if not o["thermal"] else (92, 98, 76)
        lens = (85, 185, 225) if not o["thermal"] else (225, 115, 45)
        fill_rect(px, 32, 32, 6, 11, 25, 19, (*body, 255))
        fill_rect(px, 32, 32, 10, 19, 21, 22, (72, 78, 86, 255))
        fill_rect(px, 32, 32, 23, 12, 25, 18, (*lens, 255))
        for i, c in enumerate(px):
            if c[3] > 0:
                px[i] = jitter(c[:3], rng, 5)
        write_png(tex_dir / "item" / f"{oid}.png", 32, 32, px)

    # Parts (16x16)
    for p in cat.PARTS:
        pid = p["id"]
        rng = seed_rng("part:" + pid)
        px = make_canvas(16, 16)
        if p["slot"] == "magazine":
            col = (70, 74, 82) if p["tier"] != "r3" else (55, 62, 56)
            if "drum" in pid:
                fill_rect(px, 16, 16, 6, 2, 9, 6, (*col, 255))
                fill_rect(px, 16, 16, 3, 6, 12, 13, (*col, 255))
                fill_rect(px, 16, 16, 5, 8, 10, 11, (130, 136, 144, 255))
            elif pid == "mag_58x42_20":
                fill_rect(px, 16, 16, 5, 3, 10, 11, (*col, 255))
                fill_rect(px, 16, 16, 5, 10, 10, 12, (130, 136, 144, 255))
            else:
                fill_rect(px, 16, 16, 5, 2, 10, 13, (*col, 255))
                fill_rect(px, 16, 16, 5, 12, 11, 14, (130, 136, 144, 255))
        elif p["slot"] == "muzzle":
            fill_rect(px, 16, 16, 4, 6, 12, 9, (64, 68, 76, 255))
            fill_rect(px, 16, 16, 2, 7, 4, 8, (110, 116, 124, 255))
        elif p["slot"] == "stock":
            fill_rect(px, 16, 16, 2, 5, 13, 8, (76, 82, 90, 255))
            fill_rect(px, 16, 16, 2, 5, 5, 12, (58, 64, 72, 255))
        elif p["slot"] == "rail_adapter":
            fill_rect(px, 16, 16, 2, 6, 13, 8, (115, 124, 134, 255))
            fill_rect(px, 16, 16, 5, 8, 10, 11, (72, 78, 86, 255))
        else:
            fill_rect(px, 16, 16, 2, 6, 13, 9, (84, 90, 98, 255))
            fill_rect(px, 16, 16, 6, 9, 9, 13, (60, 66, 72, 255))
        for i, c in enumerate(px):
            if c[3] > 0:
                px[i] = jitter(c[:3], rng, 6)
        write_png(tex_dir / "item" / f"{pid}.png", 16, 16, px)

    # Armor Plates (16x16)
    plate_cols = {
        "plate_nij_iia": (95, 115, 135),
        "plate_nij_iiia": (75, 95, 82),
        "plate_nij_iii": (62, 68, 76),
        "plate_nij_iv": (44, 48, 56),
    }
    for ap in cat.ARMOR_PLATES:
        apid = ap["id"]
        rng = seed_rng("plate:" + apid)
        px = make_canvas(16, 16)
        col = plate_cols[apid]
        fill_rect(px, 16, 16, 3, 2, 12, 14, (*col, 255))
        put_px(px, 16, 16, 3, 2, (0, 0, 0, 0))
        put_px(px, 16, 16, 12, 2, (0, 0, 0, 0))
        fill_rect(px, 16, 16, 6, 6, 9, 7, (205, 185, 75, 255))
        for i, c in enumerate(px):
            if c[3] > 0:
                px[i] = jitter(c[:3], rng, 5)
        write_png(tex_dir / "item" / f"{apid}.png", 16, 16, px)

    # Industrial Intermediates (16x16)
    for m in cat.MATERIALS_AND_PARTS:
        mid = m["id"]
        rng = seed_rng("mat:" + mid)
        px = make_canvas(16, 16)
        if "barrel" in mid or "broach" in mid:
            fill_rect(px, 16, 16, 1, 7, 14, 8, (112, 118, 128, 255))
        elif "receiver" in mid or "bolt" in mid or "trigger" in mid or "furniture" in mid:
            col = (58, 72, 62) if "polymer" in mid else (98, 106, 116)
            fill_rect(px, 16, 16, 3, 5, 12, 10, (*col, 255))
            fill_rect(px, 16, 16, 5, 10, 8, 13, (*col, 255))
        elif "spring" in mid:
            col = (145, 152, 162) if "std" in mid else (196, 158, 72) if "heavy" in mid else (86, 185, 205)
            for sx in range(2, 14, 2):
                fill_rect(px, 16, 16, sx, 6, sx, 10, (*col, 255))
            fill_rect(px, 16, 16, 2, 7, 13, 8, (72, 78, 86, 255))
        elif "casing" in mid or "hull" in mid:
            fill_rect(px, 16, 16, 6, 5, 9, 13, (204, 168, 70, 255))
        elif "proj" in mid:
            col = (120, 126, 134) if "lead" in mid else (195, 120, 68) if "fmj" in mid else (60, 68, 80)
            fill_rect(px, 16, 16, 6, 4, 9, 11, (*col, 255))
        elif "powder" in mid or "propellant" in mid or "nitrocellulose" in mid or "compound" in mid or "primer" in mid:
            col = (48, 48, 52) if "black" in mid else (188, 175, 115) if "nitro" in mid else (130, 140, 110)
            fill_rect(px, 16, 16, 4, 5, 11, 12, (*col, 255))
        else:
            fill_rect(px, 16, 16, 4, 4, 11, 11, (90, 175, 185, 255))
        for i, c in enumerate(px):
            if c[3] > 0:
                px[i] = jitter(c[:3], rng, 8)
        write_png(tex_dir / "item" / f"{mid}.png", 16, 16, px)

    # HUD Scope Reticles (64x64)
    for reticle in ("reflex", "holo", "prism", "lpvo", "mil_dot", "bdc", "thermal"):
        px = make_canvas(64, 64)
        col = (
            (255, 55, 45, 235) if reticle in ("reflex", "holo", "lpvo")
            else (40, 240, 95, 235) if reticle == "thermal"
            else (235, 190, 45, 235) if reticle == "bdc"
            else (25, 25, 25, 235)
        )
        for i in range(64):
            if abs(i - 32) > 4:
                if reticle in ("prism", "lpvo", "mil_dot", "bdc", "thermal"):
                    put_px(px, 64, 64, i, 32, col)
                    if reticle != "bdc" or i > 32:
                        put_px(px, 64, 64, 32, i, col)
        if reticle == "mil_dot":
            for off in (8, 14, 20, 26, 38, 44, 50, 56):
                put_px(px, 64, 64, off, 31, col)
                put_px(px, 64, 64, off, 33, col)
                put_px(px, 64, 64, 31, off, col)
                put_px(px, 64, 64, 33, off, col)
        elif reticle == "bdc":
            # Central chevron + lower BDC chevrons
            for cy in (32, 38, 45):
                for dx in range(1, 4):
                    put_px(px, 64, 64, 32 - dx, cy + dx, col)
                    put_px(px, 64, 64, 32 + dx, cy + dx, col)
                put_px(px, 64, 64, 32, cy, (255, 85, 50, 255) if cy == 32 else col)
            # Bottom-left stadia rangefinder curve hint
            for dx in range(12):
                put_px(px, 64, 64, 10 + dx, 54, col)
                put_px(px, 64, 64, 10 + dx, 52 - (dx * dx) // 22, col)
        else:
            fill_rect(px, 64, 64, 31, 31, 32, 32, (255, 65, 55, 255))
        if reticle in ("holo", "prism"):
            for deg in range(0, 360, 6):
                rx = int(round(32 + 12 * math.cos(math.radians(deg))))
                ry = int(round(32 + 12 * math.sin(math.radians(deg))))
                put_px(px, 64, 64, rx, ry, col)
        write_png(tex_dir / "gui" / f"reticle_{reticle}.png", 64, 64, px)


def gen_models_and_blockstates(assets_dir: Path) -> None:
    for b in cat.BLOCKS:
        bid = b["id"]
        write_json(
            assets_dir / "blockstates" / f"{bid}.json",
            {"multipart": [{"apply": {"model": f"mig:block/{bid}"}}]},
        )
        write_json(
            assets_dir / "models" / "block" / f"{bid}.json",
            {
                "parent": "minecraft:block/orientable",
                "textures": {
                    "top": f"mig:block/{bid}_top",
                    "front": f"mig:block/{bid}_front",
                    "side": f"mig:block/{bid}_side",
                },
            },
        )
        write_json(
            assets_dir / "models" / "item" / f"{bid}.json",
            {"parent": f"mig:block/{bid}"},
        )

    for w in cat.WEAPONS:
        wid = w["id"]
        write_json(
            assets_dir / "models" / "item" / f"{wid}.json",
            {
                "parent": "minecraft:item/handheld",
                "textures": {
                    "layer0": f"mig:item/{wid}_receiver",
                    "layer1": f"mig:item/{wid}_barrel",
                },
                "display": {
                    "thirdperson_righthand": {"rotation": [0, -90, 55], "translation": [0, 3.0, 1.0], "scale": [0.95, 0.95, 0.95]},
                    "firstperson_righthand": {"rotation": [0, 0, 0], "translation": [0, 0, 0], "scale": [1.0, 1.0, 1.0]},
                    "gui": {"rotation": [0, 0, 0], "translation": [0, 0, 0], "scale": [1.0, 1.0, 1.0]},
                },
            },
        )

    for col in (cat.AMMOS, cat.OPTICS, cat.PARTS, cat.ARMOR_PLATES, cat.MATERIALS_AND_PARTS):
        for entry in col:
            iid = entry["id"]
            write_json(
                assets_dir / "models" / "item" / f"{iid}.json",
                {
                    "parent": "minecraft:item/generated",
                    "textures": {"layer0": f"mig:item/{iid}"},
                },
            )


# ---------------- Audio Synthesis (OGG Vorbis) ----------------
def _write_ogg_vorbis(path: Path, samples: list[float], sr: int = 44100) -> None:
    path.parent.mkdir(parents=True, exist_ok=True)
    import numpy as np  # noqa: PLC0415
    import soundfile as sf  # noqa: PLC0415

    arr = np.asarray(samples, dtype=np.float32)
    peak = float(np.max(np.abs(arr))) if arr.size else 1.0
    if peak > 1e-6:
        arr = (arr / peak) * 0.85
    buf = io.BytesIO()
    sf.write(buf, arr, sr, format="OGG", subtype="VORBIS")
    path.write_bytes(buf.getvalue())


def _synth_sfx(name: str, sr: int = 44100) -> list[float]:
    rng = seed_rng("sfx:" + name)
    if "fire" in name:
        dur = (
            0.40 if ("heavy" in name or "sniper" in name)
            else 0.32 if ("shotgun" in name or "battle" in name or "dmr" in name)
            else 0.17 if "smg" in name
            else 0.22
        )
        n = int(sr * dur)
        f0 = (
            95.0 if "heavy" in name
            else 125.0 if ("sniper" in name or "battle" in name)
            else 145.0 if ("dmr" in name or "shotgun" in name)
            else 165.0 if "rifle" in name
            else 255.0 if "smg" in name
            else 210.0
        )
        decay = (
            0.035 if "suppressed" in name
            else 0.055 if "smg" in name
            else 0.12 if ("heavy" in name or "sniper" in name)
            else 0.09
        )
        out: list[float] = []
        for i in range(n):
            t = i / sr
            env = math.exp(-t / decay)
            crack = (rng.random() * 2.0 - 1.0) * (0.25 if "suppressed" in name else 0.85)
            thump = math.sin(2.0 * math.pi * f0 * math.exp(-t * 14.0) * t) * 0.65
            out.append((crack + thump) * env)
        return out
    if name in ("weapon/dry_fire", "weapon/bolt_rack", "weapon/mag_out", "weapon/mag_in", "weapon/fault_jam"):
        n = int(sr * 0.14)
        freq = 1450.0 if "dry" in name else 780.0 if "bolt" in name else 520.0
        return [
            (math.sin(2.0 * math.pi * freq * (i / sr)) * 0.6 + (rng.random() * 2.0 - 1.0) * 0.4)
            * math.exp(-(i / sr) / 0.025)
            for i in range(n)
        ]
    if name == "weapon/supersonic_crack":
        n = int(sr * 0.12)
        return [
            (rng.random() * 2.0 - 1.0) * math.exp(-(i / sr) / 0.015)
            for i in range(n)
        ]
    if name == "machine/chronograph_beep":
        n = int(sr * 0.18)
        return [
            math.sin(2.0 * math.pi * 2200.0 * (i / sr)) * math.exp(-(i / sr) / 0.06)
            for i in range(n)
        ]
    # Machine loop hums
    n = int(sr * 0.8)
    base_f = 95.0 if "nitration" in name else 135.0 if "rifling" in name else 115.0
    return [
        (0.55 * math.sin(2.0 * math.pi * base_f * (i / sr))
         + 0.25 * math.sin(2.0 * math.pi * base_f * 2.0 * (i / sr))
         + 0.08 * (rng.random() * 2.0 - 1.0))
        for i in range(n)
    ]


SOUND_DEFS: list[tuple[str, str, str]] = [
    ("weapon/fire_pistol", "Pistol fires", "手枪击发"),
    ("weapon/fire_smg", "SMG chatters", "冲锋枪击发"),
    ("weapon/fire_rifle", "Rifle fires", "步枪击发"),
    ("weapon/fire_battle_rifle", "Battle rifle barks", "战斗步枪击发"),
    ("weapon/fire_dmr", "DMR cracks", "精确射手步枪击发"),
    ("weapon/fire_sniper", "Sniper rifle thunders", "狙击步枪击发"),
    ("weapon/fire_shotgun", "Shotgun blasts", "霰弹枪击发"),
    ("weapon/fire_heavy", "Anti-materiel rifle booms", "反器材步枪轰鸣"),
    ("weapon/fire_suppressed", "Suppressed shot pops", "消音器微声击发"),
    ("weapon/dry_fire", "Firing pin clicks", "空膛撞针咔哒"),
    ("weapon/bolt_rack", "Bolt cycles", "枪机拉动"),
    ("weapon/mag_out", "Magazine detaches", "弹匣卸下"),
    ("weapon/mag_in", "Magazine locks", "弹匣装入"),
    ("weapon/fault_jam", "Action binds", "枪机卡滞"),
    ("weapon/supersonic_crack", "Supersonic bullet snaps", "超音速弹道激波"),
    ("machine/rifling_machine", "Rifling machine cuts", "枪管拉线机切削"),
    ("machine/nitration_reactor", "Nitration reactor churns", "硝化反应釜运转"),
    ("machine/ammo_assembly_line", "Ammo line stamps", "弹药装配线冲压"),
    ("machine/mag_loader", "Magazine loader feeds", "装弹机压弹"),
    ("machine/chronograph_beep", "Chronograph chimes", "弹道测速仪提示"),
]


def gen_sounds(assets_dir: Path, force_audio: bool = False) -> None:
    sounds_json: dict[str, Any] = {}
    for sname, _, _ in SOUND_DEFS:
        event_id = sname.replace("/", ".")
        ogg_path = assets_dir / "sounds" / f"{sname}.ogg"
        if force_audio or not ogg_path.exists():
            _write_ogg_vorbis(ogg_path, _synth_sfx(sname))
        sounds_json[event_id] = {
            "subtitle": f"subtitles.mig.{event_id}",
            "sounds": [f"mig:{sname}"],
        }
    write_json(assets_dir / "sounds.json", sounds_json)


def gen_lang(assets_dir: Path) -> None:
    en: dict[str, str] = {
        "itemGroup.mig": "Modern Industry: Guns",
        "key.categories.mig": "Modern Industry: Guns",
        "key.mig.fire_mode": "Cycle Fire Mode",
        "key.mig.reload": "Reload / Tap-Rack",
        "key.mig.mag_op": "Magazine Strip / Check",
        "key.mig.inspect": "Inspect Chamber",
        "key.mig.unload": "Unload Chamber",
        "key.mig.optic_mode": "Toggle Thermal / Reticle",
        "key.mig.attachment_toggle": "Toggle Light / Bipod",
        "key.mig.brace": "Prone / Brace",
        "key.mig.lean_left": "Lean Left",
        "key.mig.lean_right": "Lean Right",
        "key.mig.zero_up": "Zero Elevation Up",
        "key.mig.zero_down": "Zero Elevation Down",
        "key.mig.breath_hold": "Hold Breath",
        "tooltip.mig.manufacturer": "Manufactured by MI-ARSENAL",
        "tooltip.mig.no_mag": "Magazine: None mounted",
        "tooltip.mig.status_line": "%s | Mag %s/%s | Ch %s | %s°C",
        "tooltip.mig.status_line_wear": "%s | Mag %s/%s | Ch %s | %s°C | Wear %s%%",
        "tooltip.mig.status_no_mag": "%s | Ch %s | %s°C",
        "tooltip.mig.status_no_mag_wear": "%s | Ch %s | %s°C | Wear %s%%",
        "tooltip.mig.fire_mode.safe": "SAFE",
        "tooltip.mig.fire_mode.semi": "SEMI",
        "tooltip.mig.fire_mode.burst": "BURST",
        "tooltip.mig.fire_mode.auto": "AUTO",
        "tooltip.mig.fire_mode.pump": "PUMP",
        "tooltip.mig.fire_mode.bolt": "BOLT",
        "tooltip.mig.attachments": "Attachments",
        "tooltip.mig.attachment_slot.optic": "Optic",
        "tooltip.mig.attachment_slot.muzzle": "Muzzle",
        "tooltip.mig.attachment_slot.underbarrel": "Underbarrel",
        "tooltip.mig.attachment_slot.magazine": "Magazine",
        "tooltip.mig.attachment_slot.stock": "Stock",
        "tooltip.mig.attachment_slot.rail_adapter": "Adapter",
        "tooltip.mig.service_parts": "Service Parts",
        "tooltip.mig.service_part.barrel": "Barrel",
        "tooltip.mig.service_part.bolt_carrier": "Bolt Carrier",
        "tooltip.mig.service_part.trigger_group": "Trigger",
        "tooltip.mig.service_part.recoil_spring": "Recoil Spring",
        "tooltip.mig.optic_zero": "Optic Zero: %sm",
        "tooltip.mig.mag_capacity": "Capacity: %s",
        "tooltip.mig.mounted_prefix": " - %s: %s",
        "msg.mig.mag_check.no_mag": "Magwell empty",
        "msg.mig.mag_check.empty": "Feels empty",
        "msg.mig.mag_check.nearly_empty": "Nearly empty",
        "msg.mig.mag_check.quarter": "About a quarter left",
        "msg.mig.mag_check.half": "Roughly half full",
        "msg.mig.mag_check.three_quarter": "Mostly full",
        "msg.mig.mag_check.almost_full": "Nearly full",
        "msg.mig.mag_check.full": "Feels full",
        "gui.mig.bench.title": "Gunsmith Bench",
        "gui.mig.bench.btn.assemble": "Crf",
        "gui.mig.bench.btn.repair": "Rep",
        "gui.mig.bench.btn.swap_barrel": "Brl",
        "gui.mig.bench.btn.swap_part": "Prt",
        "gui.mig.bench.btn.mount": "Mnt",
        "gui.mig.bench.btn.unmount": "Unm",
        "gui.mig.bench.btn.diagnose": "Diag",
        "gui.mig.bench.btn.clear_fault": "Clr",
        "gui.mig.bench.btn.author_dossier": "Dos",
        "gui.mig.bench.btn.install_plate": "Plt",
        "gui.mig.bench.btn.remove_plate": "-Pl",
        "gui.mig.bench.btn.unmount_optic": "Opt",
        "gui.mig.bench.btn.unmount_muzzle": "Muz",
        "gui.mig.bench.btn.unmount_underbarrel": "Und",
        "gui.mig.bench.btn.unmount_magazine": "Mag",
        "gui.mig.bench.btn.unmount_stock": "Stk",
        "gui.mig.bench.btn.unmount_adapter": "Adp",
        "gui.mig.bench.tip.assemble": "Assemble Firearm",
        "gui.mig.bench.tip.repair": "Repair & Clean",
        "gui.mig.bench.tip.swap_barrel": "Swap Barrel",
        "gui.mig.bench.tip.swap_part": "Swap Service Part",
        "gui.mig.bench.tip.mount": "Mount Attachment",
        "gui.mig.bench.tip.unmount": "Unmount First Attachment",
        "gui.mig.bench.tip.clear_fault": "Clear Malfunction",
        "gui.mig.bench.tip.author_dossier": "Author Technical Dossier",
        "gui.mig.bench.tip.install_plate": "Install Armor Plate",
        "gui.mig.bench.tip.remove_plate": "Remove Armor Plate",
        "gui.mig.bench.tip.unmount_optic": "Unmount Optic",
        "gui.mig.bench.tip.unmount_muzzle": "Unmount Muzzle Device",
        "gui.mig.bench.tip.unmount_underbarrel": "Unmount Underbarrel",
        "gui.mig.bench.tip.unmount_magazine": "Unmount Magazine",
        "gui.mig.bench.tip.unmount_stock": "Unmount Stock",
        "gui.mig.bench.tip.unmount_adapter": "Unmount Rail Adapter",
        "gui.mig.bench.wear": "B:%s G:%s T:%s S:%s",
        "gui.mig.fault.misfire": "Misfire",
        "gui.mig.fault.stovepipe": "Stovepipe",
        "gui.mig.fault.failure_to_feed": "Feed Failure",
        "gui.mig.fault.fte": "Failure to Extract",
        "gui.mig.fault.squib_load": "Squib Load",
        "gui.mig.fault.double_feed": "Double Feed",
        "gui.mig.fault.chamber_rupture": "Chamber Rupture",
        "gui.mig.bench.status.ready": "Diag: --",
        "gui.mig.bench.status.ok": "Diag: OK",
        "gui.mig.bench.status.fail": "Diag: %s",
        "gui.mig.bench.status.worn_out": "Diag: WORN OUT",
        "gui.mig.bench.slot.weapon": "Wpn/Arm",
        "gui.mig.bench.slot.part": "Part",
        "gui.mig.bench.slot.output": "Out",
        "gui.mig.mag_loader.title": "Magazine Loader",
        "gui.mig.mag_loader.magazine": "Mag",
        "gui.mig.mag_loader.ammo": "Ammo",
        "gui.mig.mag_loader.progress": "Loading: %s%%",
        "condition.mig.munitions_safety": "Requires Sealed Storage <= 35°C",
        "tooltip.mig.installed_plate": "Armor Plate: %s (%s%%)",
        "tooltip.mig.installed_plate_broken": "Armor Plate: %s (Shattered)",
        "death.attack.mig.bullet": "%1$s was shot",
        "death.attack.mig.bullet.player": "%1$s was shot by %2$s",
        "death.attack.mig.bullet.item": "%1$s was shot by %2$s using %3$s",
        "death.attack.mig.chamber_rupture": "%1$s suffered a catastrophic chamber rupture",
        "death.attack.mig.chamber_rupture.player": "%1$s suffered a chamber rupture while fighting %2$s",
        "death.attack.mig.chamber_rupture.item": "%1$s suffered a chamber rupture from %3$s while fighting %2$s",
    }
    zh: dict[str, str] = {
        "itemGroup.mig": "现代工业：枪械",
        "key.categories.mig": "现代工业：枪械",
        "key.mig.fire_mode": "切换射击模式",
        "key.mig.reload": "装填 / 拍底拉栓",
        "key.mig.mag_op": "拆装弹匣 / 余弹检查",
        "key.mig.inspect": "验枪检视",
        "key.mig.unload": "退出膛内实弹",
        "key.mig.optic_mode": "切换热成像 / 分划",
        "key.mig.attachment_toggle": "开关战术灯 / 两脚架",
        "key.mig.brace": "卧姿 / 依托架枪",
        "key.mig.lean_left": "向左探身",
        "key.mig.lean_right": "向右探身",
        "key.mig.zero_up": "归零距离上调",
        "key.mig.zero_down": "归零距离下调",
        "key.mig.breath_hold": "屏息稳枪",
        "tooltip.mig.manufacturer": "MI-ARSENAL 兵工厂制造",
        "tooltip.mig.no_mag": "弹匣：未安装",
        "tooltip.mig.status_line": "%s | 弹匣 %s/%s | 膛 %s | %s°C",
        "tooltip.mig.status_line_wear": "%s | 弹匣 %s/%s | 膛 %s | %s°C | 磨损 %s%%",
        "tooltip.mig.status_no_mag": "%s | 膛 %s | %s°C",
        "tooltip.mig.status_no_mag_wear": "%s | 膛 %s | %s°C | 磨损 %s%%",
        "tooltip.mig.fire_mode.safe": "保险",
        "tooltip.mig.fire_mode.semi": "半自动",
        "tooltip.mig.fire_mode.burst": "点射",
        "tooltip.mig.fire_mode.auto": "全自动",
        "tooltip.mig.fire_mode.pump": "泵动",
        "tooltip.mig.fire_mode.bolt": "栓动",
        "tooltip.mig.attachments": "已装配件",
        "tooltip.mig.attachment_slot.optic": "瞄具",
        "tooltip.mig.attachment_slot.muzzle": "枪口",
        "tooltip.mig.attachment_slot.underbarrel": "下挂",
        "tooltip.mig.attachment_slot.magazine": "弹匣",
        "tooltip.mig.attachment_slot.stock": "枪托",
        "tooltip.mig.attachment_slot.rail_adapter": "转接轨",
        "tooltip.mig.service_parts": "可替换内件",
        "tooltip.mig.service_part.barrel": "枪管",
        "tooltip.mig.service_part.bolt_carrier": "枪机框",
        "tooltip.mig.service_part.trigger_group": "扳机",
        "tooltip.mig.service_part.recoil_spring": "复进簧",
        "tooltip.mig.optic_zero": "瞄具归零：%s 米",
        "tooltip.mig.mag_capacity": "弹容：%s",
        "tooltip.mig.mounted_prefix": " - %s：%s",
        "msg.mig.mag_check.no_mag": "弹匣井空着",
        "msg.mig.mag_check.empty": "摸着已经空了",
        "msg.mig.mag_check.nearly_empty": "快空了",
        "msg.mig.mag_check.quarter": "大约剩四分之一",
        "msg.mig.mag_check.half": "大约一半",
        "msg.mig.mag_check.three_quarter": "大部分还有",
        "msg.mig.mag_check.almost_full": "接近满匣",
        "msg.mig.mag_check.full": "感觉是满的",
        "gui.mig.bench.title": "枪械工台",
        "gui.mig.bench.btn.assemble": "造",
        "gui.mig.bench.btn.repair": "修",
        "gui.mig.bench.btn.swap_barrel": "管",
        "gui.mig.bench.btn.swap_part": "件",
        "gui.mig.bench.btn.mount": "装",
        "gui.mig.bench.btn.unmount": "拆",
        "gui.mig.bench.btn.diagnose": "诊",
        "gui.mig.bench.btn.clear_fault": "排",
        "gui.mig.bench.btn.author_dossier": "卷",
        "gui.mig.bench.btn.install_plate": "板",
        "gui.mig.bench.btn.remove_plate": "卸",
        "gui.mig.bench.btn.unmount_optic": "镜",
        "gui.mig.bench.btn.unmount_muzzle": "口",
        "gui.mig.bench.btn.unmount_underbarrel": "下",
        "gui.mig.bench.btn.unmount_magazine": "匣",
        "gui.mig.bench.btn.unmount_stock": "托",
        "gui.mig.bench.btn.unmount_adapter": "轨",
        "gui.mig.bench.tip.assemble": "组装枪械",
        "gui.mig.bench.tip.repair": "维修与保养",
        "gui.mig.bench.tip.swap_barrel": "更换枪管",
        "gui.mig.bench.tip.swap_part": "更换内件",
        "gui.mig.bench.tip.mount": "安装配件",
        "gui.mig.bench.tip.unmount": "拆卸首个配件",
        "gui.mig.bench.tip.clear_fault": "排除故障",
        "gui.mig.bench.tip.author_dossier": "编纂技术卷宗",
        "gui.mig.bench.tip.install_plate": "安装防弹插板",
        "gui.mig.bench.tip.remove_plate": "卸下防弹插板",
        "gui.mig.bench.tip.unmount_optic": "拆卸瞄具",
        "gui.mig.bench.tip.unmount_muzzle": "拆卸枪口装置",
        "gui.mig.bench.tip.unmount_underbarrel": "拆卸下挂配件",
        "gui.mig.bench.tip.unmount_magazine": "拆卸弹匣",
        "gui.mig.bench.tip.unmount_stock": "拆卸枪托",
        "gui.mig.bench.tip.unmount_adapter": "拆卸转接导轨",
        "gui.mig.bench.wear": "管:%s 机:%s 扳:%s 簧:%s",
        "gui.mig.fault.misfire": "哑火",
        "gui.mig.fault.stovepipe": "卡壳",
        "gui.mig.fault.failure_to_feed": "供弹故障",
        "gui.mig.fault.fte": "抽壳故障",
        "gui.mig.fault.squib_load": "哑弹滞膛",
        "gui.mig.fault.double_feed": "双进弹",
        "gui.mig.fault.chamber_rupture": "炸膛损毁",
        "gui.mig.bench.status.ready": "诊断：--",
        "gui.mig.bench.status.ok": "诊断：正常",
        "gui.mig.bench.status.fail": "诊断：%s",
        "gui.mig.bench.status.worn_out": "诊断：零件报废",
        "gui.mig.bench.slot.weapon": "武器/护甲",
        "gui.mig.bench.slot.part": "配件",
        "gui.mig.bench.slot.output": "成品",
        "gui.mig.mag_loader.title": "装弹机",
        "gui.mig.mag_loader.magazine": "弹匣",
        "gui.mig.mag_loader.ammo": "弹药",
        "gui.mig.mag_loader.progress": "装弹进度：%s%%",
        "condition.mig.munitions_safety": "需要密封仓储且温度 <= 35°C",
        "tooltip.mig.installed_plate": "已装防弹插板：%s（%s%%）",
        "tooltip.mig.installed_plate_broken": "已装防弹插板：%s（已碎裂）",
        "death.attack.mig.bullet": "%1$s 中弹身亡",
        "death.attack.mig.bullet.player": "%1$s 被 %2$s 击毙",
        "death.attack.mig.bullet.item": "%1$s 被 %2$s 使用 %3$s 击毙",
        "death.attack.mig.chamber_rupture": "%1$s 因枪械炸膛身亡",
        "death.attack.mig.chamber_rupture.player": "%1$s 在与 %2$s 交战时因枪械炸膛身亡",
        "death.attack.mig.chamber_rupture.item": "%1$s 在与 %2$s 交战时因 %3$s 炸膛身亡",
    }

    temperament_labels: dict[str, tuple[str, str]] = {
        "ak12_modern_inline": ("Modern inline low-recoil 2-rd burst", "现代化直托双发低后坐"),
        "ak15_heavy_inline": ("Modern heavy-caliber inline AK", "现代化中口径直托突击"),
        "ak74_flat": ("Low-recoil flat impulse", "低后坐平直脉冲"),
        "ak_smg_steady": ("Steady stamped SMG", "稳健冲压冲锋枪"),
        "amr_bolt_compact": ("Compact heavy bolt kick", "紧凑重型栓动后坐"),
        "amr_bullpup_bolt": ("Bullpup anti-materiel surge", "无托反器材强后坐"),
        "amr_short_recoil": ("Heavy reciprocating barrel surge", "重型枪管短后坐"),
        "battle_climb": ("Sharp full-power muzzle climb", "全威力明显上跳"),
        "blowback_snappy": ("Snappy direct blowback", "脆爽自由枪机"),
        "bolt_precision": ("Crisp match bolt cycle", "清脆比赛级拉栓"),
        "bolt_surgical": ("Surgical long-range stillness", "精准远距沉稳"),
        "bolt_target_heavy": ("Heavy target-rifle settle", "重型靶枪回正"),
        "break_action_choked": ("Brisk choked break-action", "利落收束双管"),
        "buffered_heavy": ("Soft hydraulic-buffered pulse", "缓冲柔顺长点"),
        "bullpup_balanced": ("Balanced rear-heavy pivot", "平衡后重心无托"),
        "bullpup_buzz": ("Rapid high-tempo bullpup", "高速紧凑无托"),
        "chassis_heavy_dmr": ("Anchored chassis DMR", "重型底盘精确射手"),
        "chug_open_bolt": ("Slow rhythmic open-bolt", "慢节拍开膛连射"),
        "claw_bolt_classic": ("Controlled classic bolt throw", "经典受控拉栓"),
        "closed_lmg_steady": ("Steady closed-bolt support", "稳健闭膛支援"),
        "delayed_v_flat": ("Super-flat downward-delayed impulse", "下导延迟超平弹道"),
        "di_crisp": ("Crisp direct-impingement snap", "利落导气直吹"),
        "di_dmr_flat": ("Flat precision gas rifle", "平直精度导气"),
        "dmr_light_snap": ("Light-frame quick snap", "轻框快回弹射手"),
        "dual_mode_brute": ("Switchable pump/semi powerhouse", "泵动半自动双模重火力"),
        "duty_balanced": ("Balanced duty handling", "均衡勤务手感"),
        "gas_shotgun_fast": ("Fast auto-regulating gas shotgun", "高速气导半自动霰弹"),
        "gpmg_agile_open": ("Agile open-bolt belt gun", "机动开膛弹链机枪"),
        "gpmg_anchor_open": ("Heavy anchored belt gun", "重稳锚定弹链机枪"),
        "hv_feather": ("Featherweight hyper-velocity", "轻羽超高速弹道"),
        "hyper_burst": ("Shifted-pulse hyper-burst", "延迟后坐超高速点射"),
        "long_stroke_kick": ("Pronounced long-stroke thump", "明显长行程活塞冲击"),
        "long_tilting_br": ("Long-receiver tilting impulse", "长机匣偏转后坐"),
        "low_bore_flat": ("Low bore-axis flat recoil", "低枪轴线平直后坐"),
        "machine_pistol_burst": ("Fierce rapid-burst sidearm", "猛烈连射冲锋手枪"),
        "mag_shotgun_kick": ("Punchy mag-fed scattergun", "强劲弹匣霰弹冲击"),
        "magnum_bolt_titan": ("Massive magnum recoil impulse", "巨量马格南后坐"),
        "magnum_bullpup": ("Compact magnum surge", "紧凑马格南强冲"),
        "modern_br_thud": ("Solid modern battle-rifle thud", "扎实战斗步枪顿挫"),
        "open_slide_smooth": ("Smooth open-top cycling", "顺滑开顶套筒"),
        "piston_ar_clean": ("Clean short-stroke piston", "干脆短行程活塞"),
        "polymer_agile": ("Agile polymer maneuverability", "灵动聚合物操控"),
        "qbu191_dmr_heavy": ("Free-floated precision short-stroke DMR", "浮置重管高精度射手步枪"),
        "qbz191_piston_agile": ("Lightweight agile short-stroke rifle", "轻量灵动短行程步枪"),
        "pump_heavy": ("Heavy tactical pump rack", "沉稳战术泵动"),
        "pump_mil": ("Robust combat pump cycle", "硬朗军用泵动"),
        "revolver_heavy_da": ("Heavy double-action roll", "沉重双动滚转"),
        "revolver_precision": ("Smooth target-grade wheelgun", "顺滑精度转轮"),
        "rifle_di_flat": ("Full-length flat gas impulse", "全长平直导气脉冲"),
        "roller_br_heavy": ("Heavy roller-delayed thump", "重型滚柱延迟顿挫"),
        "roller_smooth": ("Silky roller-delayed chatter", "丝滑滚柱延迟连射"),
        "sa_crisp_heavy": ("Crisp heavy single-action", "清脆沉稳单动"),
        "saw_buzz_open": ("Sustained high-rate belt buzz", "高射速持续弹链"),
        "sbr_snappy": ("Snappy short-barrel bark", "脆猛短管卡宾"),
        "short_ak_bouncy": ("Bouncy short-barrel punch", "跳动短管冲击"),
        "slow_thump": ("Heavy slow rhythmic thump", "沉重慢节奏顿挫"),
        "stamped_buzz": ("Brisk stamped-steel buzz", "轻快冲压钢高速"),
        "steel_classic_9mm": ("Solid all-steel composure", "沉稳全钢经典"),
        "striker_duty": ("Consistent striker-fired draw", "一致击针勤务"),
        "subsonic_shredder": ("Muted rapid subsonic stream", "微声高速亚音速连射"),
        "subsonic_whisper": ("Whisper-quiet precision pulse", "耳语级精密微声"),
        "telescoping_steady": ("Linear telescoping steadiness", "线性伸缩稳健"),
        "tilting_smooth": ("Smooth tilting-bolt cadence", "顺滑偏转枪机节奏"),
        "vintage_heavy_bolt": ("Stiff vintage iron-bolt throw", "紧实经典铁栓"),
    }
    for key, (ten, tzh) in temperament_labels.items():
        en[f"tooltip.mig.temperament.{key}"] = ten
        zh[f"tooltip.mig.temperament.{key}"] = tzh

    for b in cat.BLOCKS:
        en[f"block.mig.{b['id']}"] = b["en"]
        zh[f"block.mig.{b['id']}"] = b["zh"]
    for w in cat.WEAPONS:
        en[f"item.mig.{w['id']}"] = w["display_name"]
        zh[f"item.mig.{w['id']}"] = w["zh"]
    for a in cat.AMMOS:
        en[f"item.mig.{a['id']}"] = a["en"]
        zh[f"item.mig.{a['id']}"] = a["zh"]
    for o in cat.OPTICS:
        en[f"item.mig.{o['id']}"] = o["display_name"]
        zh[f"item.mig.{o['id']}"] = o["zh"]
    for p in cat.PARTS:
        en[f"item.mig.{p['id']}"] = p["display_name"]
        zh[f"item.mig.{p['id']}"] = p["zh"]
    for ap in cat.ARMOR_PLATES:
        en[f"item.mig.{ap['id']}"] = ap["display_name"]
        zh[f"item.mig.{ap['id']}"] = ap["zh"]
    for m in cat.MATERIALS_AND_PARTS:
        en[f"item.mig.{m['id']}"] = m["en"]
        zh[f"item.mig.{m['id']}"] = m["zh"]
    for sname, sen, szh in SOUND_DEFS:
        ev = sname.replace("/", ".")
        en[f"subtitles.mig.{ev}"] = sen
        zh[f"subtitles.mig.{ev}"] = szh

    write_json(assets_dir / "lang" / "en_us.json", en)
    write_json(assets_dir / "lang" / "zh_cn.json", zh)


def gen_poses(assets_dir: Path) -> None:
    pose_dir = assets_dir / "mig" / "pose"
    bones = [
        {"name": "receiver", "parent": None, "pivot": [0.0, 0.0, 0.0]},
        {"name": "barrel", "parent": "receiver", "pivot": [0.0, 0.04, -0.35]},
        {"name": "bolt", "parent": "receiver", "pivot": [0.0, 0.05, 0.02]},
        {"name": "charging_handle", "parent": "bolt", "pivot": [0.02, 0.06, 0.06]},
        {"name": "trigger", "parent": "receiver", "pivot": [0.0, -0.04, 0.05]},
        {"name": "magazine", "parent": "receiver", "pivot": [0.0, -0.08, -0.05]},
        {"name": "optic", "parent": "receiver", "pivot": [0.0, 0.09, 0.0]},
        {"name": "muzzle", "parent": "barrel", "pivot": [0.0, 0.04, -0.55]},
        {"name": "underbarrel", "parent": "barrel", "pivot": [0.0, -0.02, -0.25]},
        {"name": "hand_r", "parent": "receiver", "pivot": [0.04, -0.09, 0.14]},
        {"name": "hand_l", "parent": "receiver", "pivot": [-0.05, -0.06, -0.20]},
    ]
    base_tracks = {
        "idle": {
            "duration_ms": 1200,
            "loop": True,
            "interpolation": "cubic",
            "keyframes": [
                {"t_ms": 0, "receiver": {"pos": [0.0, 0.0, 0.0], "rot": [0.0, 0.0, 0.0]}},
                {"t_ms": 600, "receiver": {"pos": [0.0, -0.004, 0.0], "rot": [0.4, 0.0, 0.0]}},
                {"t_ms": 1200, "receiver": {"pos": [0.0, 0.0, 0.0], "rot": [0.0, 0.0, 0.0]}},
            ],
        },
        "ads": {
            "duration_ms": 180,
            "loop": False,
            "interpolation": "cubic",
            "keyframes": [
                {"t_ms": 0, "receiver": {"pos": [0.16, -0.10, -0.25], "rot": [0.0, 0.0, 0.0]}},
                {"t_ms": 180, "receiver": {"pos": [0.0, 0.0, -0.18], "rot": [0.0, 0.0, 0.0]}},
            ],
        },
        "fire": {
            "duration_ms": 120,
            "loop": False,
            "interpolation": "linear",
            "keyframes": [
                {"t_ms": 0, "receiver": {"pos": [0.0, 0.0, 0.0], "rot": [0.0, 0.0, 0.0]}, "bolt": {"pos": [0.0, 0.0, 0.0]}},
                {"t_ms": 35, "receiver": {"pos": [0.0, 0.012, 0.038], "rot": [3.2, 0.0, 0.0]}, "bolt": {"pos": [0.0, 0.0, 0.065]}, "cue": "eject_brass"},
                {"t_ms": 120, "receiver": {"pos": [0.0, 0.0, 0.0], "rot": [0.0, 0.0, 0.0]}, "bolt": {"pos": [0.0, 0.0, 0.0]}},
            ],
        },
        "reload_tac": {
            "duration_ms": 1600,
            "loop": False,
            "interpolation": "cubic",
            "keyframes": [
                {"t_ms": 0, "magazine": {"pos": [0.0, 0.0, 0.0]}},
                {"t_ms": 450, "magazine": {"pos": [0.0, -0.28, 0.04]}, "cue": "sound:mig:weapon.mag_out"},
                {"t_ms": 1150, "magazine": {"pos": [0.0, -0.28, 0.04]}},
                {"t_ms": 1500, "magazine": {"pos": [0.0, 0.0, 0.0]}, "cue": "sound:mig:weapon.mag_in"},
                {"t_ms": 1600, "magazine": {"pos": [0.0, 0.0, 0.0]}},
            ],
        },
        "reload_dry": {
            "duration_ms": 2100,
            "loop": False,
            "interpolation": "cubic",
            "keyframes": [
                {"t_ms": 0, "magazine": {"pos": [0.0, 0.0, 0.0]}, "bolt": {"pos": [0.0, 0.0, 0.06]}},
                {"t_ms": 400, "magazine": {"pos": [0.0, -0.32, 0.06]}, "cue": "sound:mig:weapon.mag_out"},
                {"t_ms": 1350, "magazine": {"pos": [0.0, 0.0, 0.0]}, "cue": "sound:mig:weapon.mag_in"},
                {"t_ms": 1750, "bolt": {"pos": [0.0, 0.0, 0.06]}, "charging_handle": {"pos": [0.0, 0.0, 0.06]}},
                {"t_ms": 2100, "bolt": {"pos": [0.0, 0.0, 0.0]}, "charging_handle": {"pos": [0.0, 0.0, 0.0]}, "cue": "sound:mig:weapon.bolt_rack"},
            ],
        },
        "inspect": {
            "duration_ms": 1400,
            "loop": False,
            "interpolation": "cubic",
            "keyframes": [
                {"t_ms": 0, "receiver": {"pos": [0.0, 0.0, 0.0], "rot": [0.0, 0.0, 0.0]}, "bolt": {"pos": [0.0, 0.0, 0.0]}},
                {"t_ms": 450, "receiver": {"pos": [-0.04, 0.02, -0.05], "rot": [5.0, -24.0, -18.0]}, "bolt": {"pos": [0.0, 0.0, 0.035]}},
                {"t_ms": 1000, "receiver": {"pos": [-0.04, 0.02, -0.05], "rot": [5.0, -24.0, -18.0]}, "bolt": {"pos": [0.0, 0.0, 0.035]}},
                {"t_ms": 1400, "receiver": {"pos": [0.0, 0.0, 0.0], "rot": [0.0, 0.0, 0.0]}, "bolt": {"pos": [0.0, 0.0, 0.0]}},
            ],
        },
        "fault_clear": {
            "duration_ms": 900,
            "loop": False,
            "interpolation": "linear",
            "keyframes": [
                {"t_ms": 0, "charging_handle": {"pos": [0.0, 0.0, 0.0]}},
                {"t_ms": 300, "charging_handle": {"pos": [0.0, 0.0, 0.075]}, "bolt": {"pos": [0.0, 0.0, 0.075]}, "cue": "sound:mig:weapon.bolt_rack"},
                {"t_ms": 900, "charging_handle": {"pos": [0.0, 0.0, 0.0]}, "bolt": {"pos": [0.0, 0.0, 0.0]}},
            ],
        },
    }

    for archetype in ("default_rifle", "default_pistol", "default_smg", "default_shotgun", "default_sniper", "default_heavy"):
        write_json(
            pose_dir / f"{archetype}.json",
            {"id": f"mig:{archetype}", "bones": bones, "animations": base_tracks},
        )
    for w in cat.WEAPONS:
        wid = w["id"]
        h = w["handling"]
        kick_z = round(h["recoil_kick_z_mm"] / 1000.0, 4)
        pitch_deg = round(min(12.0, h["recoil_pitch_001_mrad"] / 160.0), 3)
        ads_ms = max(100, h["ads_time_ticks"] * 50)
        tac_ms = max(400, h["tac_reload_ticks"] * 50)
        dry_ms = max(600, h["dry_reload_ticks"] * 50)
        fire_dur = max(80, min(320, int(round(60000.0 / max(90, w["rpm"])))))
        arch = w["archetype"]
        feed = w["feed_action"]
        custom_tracks = dict(base_tracks)
        if feed == "cylinder_da_sa":
            ads_start, ads_end = [0.12, -0.07, -0.20], [0.0, 0.0, -0.14]
            bolt_throw = 0.0
            fire_frames = [
                {"t_ms": 0, "receiver": {"pos": [0.0, 0.0, 0.0], "rot": [0.0, 0.0, 0.0]}},
                {"t_ms": max(25, fire_dur // 4), "receiver": {"pos": [0.0, 0.020, kick_z], "rot": [round(pitch_deg * 1.25, 3), 0.0, 1.8]}},
                {"t_ms": fire_dur, "receiver": {"pos": [0.0, 0.0, 0.0], "rot": [0.0, 0.0, 0.0]}},
            ]
            tac_frames = [
                {"t_ms": 0, "receiver": {"rot": [0.0, 0.0, 0.0]}, "magazine": {"pos": [0.0, 0.0, 0.0]}},
                {"t_ms": int(tac_ms * 0.28), "receiver": {"rot": [6.0, 0.0, 22.0]}, "magazine": {"pos": [-0.12, -0.04, 0.0]}, "cue": "sound:mig:weapon.mag_out"},
                {"t_ms": int(tac_ms * 0.72), "receiver": {"rot": [8.0, 0.0, 24.0]}, "magazine": {"pos": [-0.14, -0.08, 0.04]}},
                {"t_ms": int(tac_ms * 0.94), "receiver": {"rot": [0.0, 0.0, 0.0]}, "magazine": {"pos": [0.0, 0.0, 0.0]}, "cue": "sound:mig:weapon.mag_in"},
                {"t_ms": tac_ms, "receiver": {"rot": [0.0, 0.0, 0.0]}, "magazine": {"pos": [0.0, 0.0, 0.0]}},
            ]
            dry_frames = tac_frames
        elif feed == "break_action":
            ads_start, ads_end = [0.16, -0.09, -0.24], [0.0, 0.0, -0.18]
            bolt_throw = 0.0
            fire_frames = [
                {"t_ms": 0, "receiver": {"pos": [0.0, 0.0, 0.0], "rot": [0.0, 0.0, 0.0]}},
                {"t_ms": max(30, fire_dur // 3), "receiver": {"pos": [0.0, 0.018, kick_z], "rot": [round(pitch_deg * 1.15, 3), 0.0, 0.0]}},
                {"t_ms": fire_dur, "receiver": {"pos": [0.0, 0.0, 0.0], "rot": [0.0, 0.0, 0.0]}},
            ]
            tac_frames = [
                {"t_ms": 0, "barrel": {"rot": [0.0, 0.0, 0.0]}, "receiver": {"rot": [0.0, 0.0, 0.0]}},
                {"t_ms": int(tac_ms * 0.28), "barrel": {"rot": [-28.0, 0.0, 0.0]}, "receiver": {"rot": [-10.0, 0.0, 0.0]}, "cue": "sound:mig:weapon.mag_out"},
                {"t_ms": int(tac_ms * 0.72), "barrel": {"rot": [-26.0, 0.0, 0.0]}, "receiver": {"rot": [-8.0, 0.0, 0.0]}, "magazine": {"pos": [0.0, 0.08, 0.08]}},
                {"t_ms": int(tac_ms * 0.94), "barrel": {"rot": [0.0, 0.0, 0.0]}, "receiver": {"rot": [0.0, 0.0, 0.0]}, "cue": "sound:mig:weapon.mag_in"},
                {"t_ms": tac_ms, "barrel": {"rot": [0.0, 0.0, 0.0]}, "receiver": {"rot": [0.0, 0.0, 0.0]}},
            ]
            dry_frames = tac_frames
        elif feed == "tube_pump":
            ads_start, ads_end = [0.16, -0.09, -0.25], [0.0, 0.0, -0.18]
            bolt_throw = 0.085
            fire_frames = [
                {"t_ms": 0, "receiver": {"pos": [0.0, 0.0, 0.0], "rot": [0.0, 0.0, 0.0]}, "hand_l": {"pos": [0.0, 0.0, 0.0]}, "charging_handle": {"pos": [0.0, 0.0, 0.0]}},
                {"t_ms": max(25, fire_dur // 4), "receiver": {"pos": [0.0, 0.016, kick_z], "rot": [pitch_deg, 0.0, 0.0]}, "hand_l": {"pos": [0.0, 0.0, 0.0]}, "charging_handle": {"pos": [0.0, 0.0, 0.0]}},
                {"t_ms": max(60, int(fire_dur * 0.65)), "receiver": {"pos": [0.0, 0.008, kick_z * 0.4], "rot": [round(pitch_deg * 0.45, 3), 0.0, -2.5]}, "hand_l": {"pos": [0.0, 0.0, 0.11]}, "charging_handle": {"pos": [0.0, 0.0, 0.11]}, "bolt": {"pos": [0.0, 0.0, bolt_throw]}, "cue": "eject_brass"},
                {"t_ms": fire_dur, "receiver": {"pos": [0.0, 0.0, 0.0], "rot": [0.0, 0.0, 0.0]}, "hand_l": {"pos": [0.0, 0.0, 0.0]}, "charging_handle": {"pos": [0.0, 0.0, 0.0]}, "bolt": {"pos": [0.0, 0.0, 0.0]}},
            ]
            tac_frames = [
                {"t_ms": 0, "receiver": {"rot": [0.0, 0.0, 0.0]}, "magazine": {"pos": [0.0, 0.0, 0.0]}},
                {"t_ms": int(tac_ms * 0.30), "receiver": {"rot": [8.0, 0.0, -14.0]}, "magazine": {"pos": [0.0, 0.06, -0.05]}, "cue": "sound:mig:weapon.mag_in"},
                {"t_ms": int(tac_ms * 0.72), "receiver": {"rot": [6.0, 0.0, -12.0]}, "magazine": {"pos": [0.0, 0.02, -0.02]}},
                {"t_ms": tac_ms, "receiver": {"rot": [0.0, 0.0, 0.0]}, "magazine": {"pos": [0.0, 0.0, 0.0]}},
            ]
            dry_frames = [
                {"t_ms": 0, "hand_l": {"pos": [0.0, 0.0, 0.0]}, "bolt": {"pos": [0.0, 0.0, bolt_throw]}},
                {"t_ms": int(dry_ms * 0.25), "receiver": {"rot": [8.0, 0.0, -14.0]}, "magazine": {"pos": [0.0, 0.06, -0.05]}, "cue": "sound:mig:weapon.mag_in"},
                {"t_ms": int(dry_ms * 0.75), "hand_l": {"pos": [0.0, 0.0, 0.11]}, "charging_handle": {"pos": [0.0, 0.0, 0.11]}, "bolt": {"pos": [0.0, 0.0, bolt_throw]}},
                {"t_ms": dry_ms, "hand_l": {"pos": [0.0, 0.0, 0.0]}, "charging_handle": {"pos": [0.0, 0.0, 0.0]}, "bolt": {"pos": [0.0, 0.0, 0.0]}, "cue": "sound:mig:weapon.bolt_rack"},
            ]
        elif feed in ("internal_box_bolt", "box_mag_bolt"):
            ads_start, ads_end = [0.17, -0.10, -0.26], [0.0, 0.0, -0.19]
            bolt_throw = 0.095 if arch in ("amr", "amr_bullpup", "sniper_magnum") else 0.082
            fire_frames = [
                {"t_ms": 0, "receiver": {"pos": [0.0, 0.0, 0.0], "rot": [0.0, 0.0, 0.0]}, "bolt": {"pos": [0.0, 0.0, 0.0]}, "charging_handle": {"rot": [0.0, 0.0, 0.0]}},
                {"t_ms": max(25, fire_dur // 4), "receiver": {"pos": [0.0, 0.015, kick_z], "rot": [pitch_deg, 0.0, 0.0]}, "bolt": {"pos": [0.0, 0.0, 0.0]}},
                {"t_ms": int(fire_dur * 0.55), "receiver": {"pos": [0.0, 0.006, kick_z * 0.3], "rot": [round(pitch_deg * 0.35, 3), 0.0, -5.0]}, "charging_handle": {"rot": [0.0, 0.0, -45.0]}, "bolt": {"pos": [0.0, 0.0, bolt_throw]}, "cue": "eject_brass"},
                {"t_ms": fire_dur, "receiver": {"pos": [0.0, 0.0, 0.0], "rot": [0.0, 0.0, 0.0]}, "charging_handle": {"rot": [0.0, 0.0, 0.0]}, "bolt": {"pos": [0.0, 0.0, 0.0]}},
            ]
            mag_drop = [0.0, 0.14, 0.0] if feed == "internal_box_bolt" else ([0.0, -0.26, 0.18] if "bullpup" in arch else [0.0, -0.26, 0.03])
            tac_frames = [
                {"t_ms": 0, "magazine": {"pos": [0.0, 0.0, 0.0]}, "charging_handle": {"rot": [0.0, 0.0, 0.0]}},
                {"t_ms": int(tac_ms * 0.28), "magazine": {"pos": mag_drop}, "charging_handle": {"rot": [0.0, 0.0, -45.0]}, "cue": "sound:mig:weapon.mag_out"},
                {"t_ms": int(tac_ms * 0.72), "magazine": {"pos": mag_drop}},
                {"t_ms": int(tac_ms * 0.94), "magazine": {"pos": [0.0, 0.0, 0.0]}, "charging_handle": {"rot": [0.0, 0.0, 0.0]}, "cue": "sound:mig:weapon.mag_in"},
                {"t_ms": tac_ms, "magazine": {"pos": [0.0, 0.0, 0.0]}},
            ]
            dry_frames = [
                {"t_ms": 0, "magazine": {"pos": [0.0, 0.0, 0.0]}, "bolt": {"pos": [0.0, 0.0, 0.0]}},
                {"t_ms": int(dry_ms * 0.20), "magazine": {"pos": mag_drop}, "cue": "sound:mig:weapon.mag_out"},
                {"t_ms": int(dry_ms * 0.56), "magazine": {"pos": [0.0, 0.0, 0.0]}, "cue": "sound:mig:weapon.mag_in"},
                {"t_ms": int(dry_ms * 0.78), "charging_handle": {"rot": [0.0, 0.0, -45.0]}, "bolt": {"pos": [0.0, 0.0, bolt_throw]}},
                {"t_ms": dry_ms, "charging_handle": {"rot": [0.0, 0.0, 0.0]}, "bolt": {"pos": [0.0, 0.0, 0.0]}, "cue": "sound:mig:weapon.bolt_rack"},
            ]
        elif feed == "belt_box_gas_piston":
            ads_start, ads_end = [0.18, -0.11, -0.26], [0.0, 0.0, -0.18]
            bolt_throw = 0.088
            fire_frames = [
                {"t_ms": 0, "receiver": {"pos": [0.0, 0.0, 0.0], "rot": [0.0, 0.0, 0.0]}, "bolt": {"pos": [0.0, 0.0, bolt_throw * 0.6]}},
                {"t_ms": max(20, fire_dur // 3), "receiver": {"pos": [0.0, 0.011, kick_z], "rot": [pitch_deg, 0.0, 0.0]}, "bolt": {"pos": [0.0, 0.0, 0.0]}, "cue": "eject_brass"},
                {"t_ms": fire_dur, "receiver": {"pos": [0.0, 0.0, 0.0], "rot": [0.0, 0.0, 0.0]}, "bolt": {"pos": [0.0, 0.0, bolt_throw * 0.6]}},
            ]
            tac_frames = [
                {"t_ms": 0, "magazine": {"pos": [0.0, 0.0, 0.0]}, "optic": {"rot": [0.0, 0.0, 0.0]}},
                {"t_ms": int(tac_ms * 0.25), "optic": {"rot": [-42.0, 0.0, 0.0]}, "magazine": {"pos": [-0.06, -0.38, 0.04]}, "cue": "sound:mig:weapon.mag_out"},
                {"t_ms": int(tac_ms * 0.72), "optic": {"rot": [-42.0, 0.0, 0.0]}, "magazine": {"pos": [-0.06, -0.38, 0.04]}},
                {"t_ms": int(tac_ms * 0.94), "optic": {"rot": [0.0, 0.0, 0.0]}, "magazine": {"pos": [0.0, 0.0, 0.0]}, "cue": "sound:mig:weapon.mag_in"},
                {"t_ms": tac_ms, "optic": {"rot": [0.0, 0.0, 0.0]}, "magazine": {"pos": [0.0, 0.0, 0.0]}},
            ]
            dry_frames = [
                {"t_ms": 0, "magazine": {"pos": [0.0, 0.0, 0.0]}, "bolt": {"pos": [0.0, 0.0, bolt_throw * 0.6]}},
                {"t_ms": int(dry_ms * 0.22), "optic": {"rot": [-42.0, 0.0, 0.0]}, "magazine": {"pos": [-0.06, -0.38, 0.04]}, "cue": "sound:mig:weapon.mag_out"},
                {"t_ms": int(dry_ms * 0.62), "optic": {"rot": [0.0, 0.0, 0.0]}, "magazine": {"pos": [0.0, 0.0, 0.0]}, "cue": "sound:mig:weapon.mag_in"},
                {"t_ms": int(dry_ms * 0.84), "charging_handle": {"pos": [0.0, 0.0, bolt_throw]}, "bolt": {"pos": [0.0, 0.0, bolt_throw]}},
                {"t_ms": dry_ms, "charging_handle": {"pos": [0.0, 0.0, 0.0]}, "bolt": {"pos": [0.0, 0.0, bolt_throw * 0.6]}, "cue": "sound:mig:weapon.bolt_rack"},
            ]
        elif arch in ("pistol", "compact_pistol", "pistol_comp"):
            ads_start, ads_end = [0.12, -0.07, -0.19], [0.0, 0.0, -0.13]
            bolt_throw = 0.042
            fire_frames = [
                {"t_ms": 0, "receiver": {"pos": [0.0, 0.0, 0.0], "rot": [0.0, 0.0, 0.0]}, "bolt": {"pos": [0.0, 0.0, 0.0]}},
                {"t_ms": max(18, fire_dur // 3), "receiver": {"pos": [0.0, 0.015, kick_z], "rot": [round(pitch_deg * 1.15, 3), 0.0, 0.0]}, "bolt": {"pos": [0.0, 0.0, bolt_throw]}, "cue": "eject_brass"},
                {"t_ms": fire_dur, "receiver": {"pos": [0.0, 0.0, 0.0], "rot": [0.0, 0.0, 0.0]}, "bolt": {"pos": [0.0, 0.0, 0.0]}},
            ]
            tac_frames = [
                {"t_ms": 0, "receiver": {"rot": [0.0, 0.0, 0.0]}, "magazine": {"pos": [0.0, 0.0, 0.0]}},
                {"t_ms": int(tac_ms * 0.28), "receiver": {"rot": [4.0, 0.0, -14.0]}, "magazine": {"pos": [0.0, -0.22, 0.06]}, "cue": "sound:mig:weapon.mag_out"},
                {"t_ms": int(tac_ms * 0.72), "receiver": {"rot": [4.0, 0.0, -14.0]}, "magazine": {"pos": [0.0, -0.22, 0.06]}},
                {"t_ms": int(tac_ms * 0.94), "receiver": {"rot": [0.0, 0.0, 0.0]}, "magazine": {"pos": [0.0, 0.0, 0.0]}, "cue": "sound:mig:weapon.mag_in"},
                {"t_ms": tac_ms, "receiver": {"rot": [0.0, 0.0, 0.0]}, "magazine": {"pos": [0.0, 0.0, 0.0]}},
            ]
            dry_frames = [
                {"t_ms": 0, "magazine": {"pos": [0.0, 0.0, 0.0]}, "bolt": {"pos": [0.0, 0.0, bolt_throw]}},
                {"t_ms": int(dry_ms * 0.22), "receiver": {"rot": [4.0, 0.0, -14.0]}, "magazine": {"pos": [0.0, -0.24, 0.08]}, "cue": "sound:mig:weapon.mag_out"},
                {"t_ms": int(dry_ms * 0.65), "receiver": {"rot": [0.0, 0.0, 0.0]}, "magazine": {"pos": [0.0, 0.0, 0.0]}, "cue": "sound:mig:weapon.mag_in"},
                {"t_ms": int(dry_ms * 0.85), "bolt": {"pos": [0.0, 0.0, bolt_throw]}},
                {"t_ms": dry_ms, "bolt": {"pos": [0.0, 0.0, 0.0]}, "cue": "sound:mig:weapon.bolt_rack"},
            ]
        elif arch == "bullpup_pdw":
            ads_start, ads_end = [0.15, -0.09, -0.22], [0.0, 0.0, -0.16]
            bolt_throw = 0.048
            fire_frames = [
                {"t_ms": 0, "receiver": {"pos": [0.0, 0.0, 0.0], "rot": [0.0, 0.0, 0.0]}, "bolt": {"pos": [0.0, 0.0, 0.0]}},
                {"t_ms": max(18, fire_dur // 3), "receiver": {"pos": [0.0, 0.008, kick_z], "rot": [pitch_deg, 0.0, 0.0]}, "bolt": {"pos": [0.0, 0.0, bolt_throw]}, "cue": "eject_brass"},
                {"t_ms": fire_dur, "receiver": {"pos": [0.0, 0.0, 0.0], "rot": [0.0, 0.0, 0.0]}, "bolt": {"pos": [0.0, 0.0, 0.0]}},
            ]
            tac_frames = [
                {"t_ms": 0, "magazine": {"pos": [0.0, 0.0, 0.0]}},
                {"t_ms": int(tac_ms * 0.28), "magazine": {"pos": [0.0, 0.18, -0.06]}, "cue": "sound:mig:weapon.mag_out"},
                {"t_ms": int(tac_ms * 0.72), "magazine": {"pos": [0.0, 0.18, -0.06]}},
                {"t_ms": int(tac_ms * 0.94), "magazine": {"pos": [0.0, 0.0, 0.0]}, "cue": "sound:mig:weapon.mag_in"},
                {"t_ms": tac_ms, "magazine": {"pos": [0.0, 0.0, 0.0]}},
            ]
            dry_frames = [
                {"t_ms": 0, "magazine": {"pos": [0.0, 0.0, 0.0]}, "bolt": {"pos": [0.0, 0.0, bolt_throw]}},
                {"t_ms": int(dry_ms * 0.22), "magazine": {"pos": [0.0, 0.18, -0.06]}, "cue": "sound:mig:weapon.mag_out"},
                {"t_ms": int(dry_ms * 0.64), "magazine": {"pos": [0.0, 0.0, 0.0]}, "cue": "sound:mig:weapon.mag_in"},
                {"t_ms": int(dry_ms * 0.84), "bolt": {"pos": [0.0, 0.0, bolt_throw]}, "charging_handle": {"pos": [0.0, 0.0, bolt_throw]}},
                {"t_ms": dry_ms, "bolt": {"pos": [0.0, 0.0, 0.0]}, "charging_handle": {"pos": [0.0, 0.0, 0.0]}, "cue": "sound:mig:weapon.bolt_rack"},
            ]
        else:
            is_bullpup = "bullpup" in arch
            is_ak = arch in ("ak_rifle", "ak_short", "ak_modern", "suppressed_dmr", "suppressed_rifle", "dmr_svd")
            is_smg = arch in ("smg", "smg_cb_45")
            is_amr = arch == "amr"
            if arch == "ak_modern":
                ads_start, ads_end = [0.155, -0.095, -0.24], [0.0, 0.0, -0.175]
                bolt_throw = 0.074
                mag_out_pos = [0.0, -0.28, 0.04]
                mag_out_rot = [-14.0, 0.0, 0.0]
                fire_rot = [pitch_deg, 0.6, 0.8]
                fire_y = 0.011
            elif arch == "piston_rifle_191":
                ads_start, ads_end = [0.15, -0.09, -0.235], [0.0, 0.0, -0.17]
                bolt_throw = 0.062
                mag_out_pos = [0.0, -0.27, 0.03]
                mag_out_rot = [-5.0, 0.0, 0.0]
                fire_rot = [pitch_deg, 0.0, 0.0]
                fire_y = 0.009
            elif arch == "dmr_191":
                ads_start, ads_end = [0.17, -0.105, -0.265], [0.0, 0.0, -0.195]
                bolt_throw = 0.068
                mag_out_pos = [0.0, -0.26, 0.035]
                mag_out_rot = [-4.0, 0.0, 0.0]
                fire_rot = [round(pitch_deg * 0.92, 3), 0.0, 0.0]
                fire_y = 0.010
            else:
                ads_start, ads_end = ([0.14, -0.08, -0.22], [0.0, 0.0, -0.16]) if is_smg else ([0.16, -0.10, -0.25], [0.0, 0.0, -0.18])
                bolt_throw = 0.098 if is_amr else 0.048 if arch == "smg_cb_45" else 0.058 if is_smg else 0.072 if is_ak else 0.065
                mag_out_pos = [0.0, -0.24, 0.20] if is_bullpup else [0.0, -0.28, 0.04]
                mag_out_rot = [-14.0, 0.0, 0.0] if is_ak else [0.0, 0.0, 0.0]
                fire_rot = [pitch_deg, 0.0, 0.0]
                fire_y = 0.012
            fire_frames = [
                {"t_ms": 0, "receiver": {"pos": [0.0, 0.0, 0.0], "rot": [0.0, 0.0, 0.0]}, "bolt": {"pos": [0.0, 0.0, 0.0]}},
                {"t_ms": max(18, fire_dur // 3), "receiver": {"pos": [0.0, fire_y, kick_z], "rot": fire_rot}, "bolt": {"pos": [0.0, 0.0, bolt_throw]}, "cue": "eject_brass"},
                {"t_ms": fire_dur, "receiver": {"pos": [0.0, 0.0, 0.0], "rot": [0.0, 0.0, 0.0]}, "bolt": {"pos": [0.0, 0.0, 0.0]}},
            ]
            tac_frames = [
                {"t_ms": 0, "magazine": {"pos": [0.0, 0.0, 0.0], "rot": [0.0, 0.0, 0.0]}},
                {"t_ms": int(tac_ms * 0.28), "magazine": {"pos": mag_out_pos, "rot": mag_out_rot}, "cue": "sound:mig:weapon.mag_out"},
                {"t_ms": int(tac_ms * 0.72), "magazine": {"pos": mag_out_pos, "rot": mag_out_rot}},
                {"t_ms": int(tac_ms * 0.94), "magazine": {"pos": [0.0, 0.0, 0.0], "rot": [0.0, 0.0, 0.0]}, "cue": "sound:mig:weapon.mag_in"},
                {"t_ms": tac_ms, "magazine": {"pos": [0.0, 0.0, 0.0], "rot": [0.0, 0.0, 0.0]}},
            ]
            dry_frames = [
                {"t_ms": 0, "magazine": {"pos": [0.0, 0.0, 0.0], "rot": [0.0, 0.0, 0.0]}, "bolt": {"pos": [0.0, 0.0, bolt_throw]}},
                {"t_ms": int(dry_ms * 0.20), "magazine": {"pos": [mag_out_pos[0], mag_out_pos[1] - 0.04, mag_out_pos[2] + 0.02], "rot": mag_out_rot}, "cue": "sound:mig:weapon.mag_out"},
                {"t_ms": int(dry_ms * 0.64), "magazine": {"pos": [0.0, 0.0, 0.0], "rot": [0.0, 0.0, 0.0]}, "cue": "sound:mig:weapon.mag_in"},
                {"t_ms": int(dry_ms * 0.84), "bolt": {"pos": [0.0, 0.0, bolt_throw]}, "charging_handle": {"pos": [0.0, 0.0, bolt_throw]}},
                {"t_ms": dry_ms, "bolt": {"pos": [0.0, 0.0, 0.0]}, "charging_handle": {"pos": [0.0, 0.0, 0.0]}, "cue": "sound:mig:weapon.bolt_rack"},
            ]
        custom_tracks["ads"] = {
            "duration_ms": ads_ms,
            "loop": False,
            "interpolation": "cubic",
            "keyframes": [
                {"t_ms": 0, "receiver": {"pos": ads_start, "rot": [0.0, 0.0, 0.0]}},
                {"t_ms": ads_ms, "receiver": {"pos": ads_end, "rot": [0.0, 0.0, 0.0]}},
            ],
        }
        custom_tracks["fire"] = {
            "duration_ms": fire_dur,
            "loop": False,
            "interpolation": "linear",
            "keyframes": fire_frames,
        }
        custom_tracks["reload_tac"] = {
            "duration_ms": tac_ms,
            "loop": False,
            "interpolation": "cubic",
            "keyframes": tac_frames,
        }
        custom_tracks["reload_dry"] = {
            "duration_ms": dry_ms,
            "loop": False,
            "interpolation": "cubic",
            "keyframes": dry_frames,
        }
        write_json(
            pose_dir / f"{wid}.json",
            {
                "id": f"mig:{wid}",
                "open_bolt": w["open_bolt"],
                "eye_relief_m": 0.075,
                "bones": bones,
                "animations": custom_tracks,
            },
        )


def generate_all(out_resources: Path, force_audio: bool = False) -> dict[str, int]:
    assets_dir = out_resources / "assets" / "mig"
    tex_dir = assets_dir / "textures"
    gen_block_textures(tex_dir)
    gen_weapon_textures(tex_dir)
    gen_item_textures(tex_dir)
    gen_models_and_blockstates(assets_dir)
    gen_sounds(assets_dir, force_audio=force_audio)
    gen_lang(assets_dir)
    gen_poses(assets_dir)
    return {
        "blocks": len(cat.BLOCKS),
        "items": len(cat.all_item_ids()),
        "sounds": len(SOUND_DEFS),
        "poses": 6 + len(cat.WEAPONS),
    }


def main() -> int:
    repo_root = Path(__file__).resolve().parent.parent
    parser = argparse.ArgumentParser(description="Generate all mig client assets, textures, SFX, lang, and poses.")
    parser.add_argument(
        "--out",
        type=Path,
        default=repo_root / "mig-neoforge" / "src" / "main" / "resources",
        help="Target resources root directory (containing assets/)",
    )
    parser.add_argument(
        "--force-audio",
        action="store_true",
        help="Regenerate existing OGG Vorbis audio assets even when already present",
    )
    args = parser.parse_args()
    summary = generate_all(args.out.resolve(), force_audio=args.force_audio)
    print(f"[gen_mig_assets] Generated assets into {args.out.resolve()}: {summary}")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
