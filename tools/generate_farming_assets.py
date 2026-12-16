#!/usr/bin/env python3
"""
Milestone 2 deterministic starter farming asset generator for Amar Gram (আমার গ্রাম).

Reuses GlbScene helpers from generate_starter_assets.py without regenerating the 27
existing Milestone 1 GLBs. Outputs clearly labeled starter/placeholder binary glTF 2.0
(.glb) models (Y-up, meters, origin at ground center of the 3.6m x 2.4m bed) ready for
zero-code drop-in replacement by higher-detail Blender/CC0 assets.
"""

import json
import math
import os
import random
import struct
import sys

SCRIPT_DIR = os.path.dirname(os.path.abspath(__file__))
if SCRIPT_DIR not in sys.path:
    sys.path.insert(0, SCRIPT_DIR)

from generate_starter_assets import (  # noqa: E402
    MOD_DIR,
    TEX_DIR,
    GlbScene,
    clamp_u8,
    fbm_tile,
    write_png_rgb,
)

FARM_DIR = os.path.join(MOD_DIR, "farming")


def generate_farming_textures() -> None:
    # 1. Golden-amber ripe paddy stalks (256x256)
    sz = 256
    buf = bytearray(sz * sz * 3)
    for y in range(sz):
        v = y / sz
        for x in range(sz):
            u = x / sz
            blade = 0.5 + 0.5 * math.sin(u * 42.0 * math.pi + fbm_tile(u, v, 6, 2, 311) * 3.2)
            grain = fbm_tile(u, v, 16, 3, 419)
            # Subtle warm straw-gold top, deeper olive-ochre base
            base_mix = max(0.0, min(1.0, (1.0 - v) * 1.15))
            r = (146 + 58 * base_mix) * (0.76 + 0.34 * blade) * (0.86 + 0.24 * grain)
            g = (128 + 42 * base_mix) * (0.76 + 0.32 * blade) * (0.86 + 0.22 * grain)
            b = (56 + 10 * base_mix) * (0.74 + 0.26 * blade)
            idx = (y * sz + x) * 3
            buf[idx] = clamp_u8(r)
            buf[idx + 1] = clamp_u8(g)
            buf[idx + 2] = clamp_u8(b)
    write_png_rgb(os.path.join(TEX_DIR, "tex_rice_golden_albedo.png"), sz, sz, bytes(buf))

    # 2. Natural ripe tomato skin (128x128, muted organic crimson, not plastic)
    tsz = 128
    tbuf = bytearray(tsz * tsz * 3)
    for y in range(tsz):
        v = y / tsz
        for x in range(tsz):
            u = x / tsz
            mottle = fbm_tile(u, v, 8, 3, 523)
            # Slightly warmer orange-red near shoulder, deeper crimson lower
            r = (168 + 34 * (1.0 - v)) * (0.88 + 0.20 * mottle)
            g = (44 + 26 * (1.0 - v)) * (0.84 + 0.26 * mottle)
            b = (32 + 12 * mottle)
            idx = (y * tsz + x) * 3
            tbuf[idx] = clamp_u8(r)
            tbuf[idx + 1] = clamp_u8(g)
            tbuf[idx + 2] = clamp_u8(b)
    write_png_rgb(os.path.join(TEX_DIR, "tex_tomato_fruit_albedo.png"), tsz, tsz, bytes(tbuf))


def _add_plot_bunds(s: GlbScene, node: int, mat_bund: int) -> None:
    pb = s.prim(node, mat_bund)
    pb.add_box(0.0, 0.10, -1.28, 3.96, 0.18, 0.24, uv_scale=1.0)
    pb.add_box(0.0, 0.10, 1.28, 3.96, 0.18, 0.24, uv_scale=1.0)
    pb.add_box(-1.88, 0.10, 0.0, 0.24, 0.18, 2.4, uv_scale=1.0)
    pb.add_box(1.88, 0.10, 0.0, 0.24, 0.18, 2.4, uv_scale=1.0)


def build_crop_plot_dry() -> tuple:
    """Flat fallow dry-earth plot bed (unprepared) framed by low mud bunds."""
    s = GlbScene()
    m_soil = s.mat(
        "plot_soil_dry",
        color=(0.94, 0.90, 0.84, 1.0),
        roughness=0.95,
        base_tex="tex_dry_soil_albedo.jpg",
    )
    m_bund = s.mat("plot_bund", roughness=0.94, base_tex="tex_mud_albedo.jpg")
    n = s.add_node("crop_plot_dry")
    s.prim(n, m_soil).add_box(0.0, 0.045, 0.0, 3.6, 0.09, 2.4, uv_scale=1.25, skip_bottom=True)
    _add_plot_bunds(s, n, m_bund)
    return s.export(os.path.join(FARM_DIR, "crop_plot_dry.glb"))


def build_crop_plot_tilled() -> tuple:
    """Ploughed farmland bed with sculpted furrow ridges and normal-mapped soil."""
    s = GlbScene()
    m_soil = s.mat(
        "plot_soil_tilled",
        color=(0.86, 0.78, 0.68, 1.0),
        roughness=0.92,
        base_tex="tex_furrow_soil_albedo.png",
        normal_tex="tex_furrow_soil_normal.png",
        normal_scale=1.25,
    )
    m_bund = s.mat("plot_bund", roughness=0.94, base_tex="tex_mud_albedo.jpg")
    n = s.add_node("crop_plot_tilled")
    pb_s = s.prim(n, m_soil)
    pb_s.add_box(0.0, 0.045, 0.0, 3.58, 0.09, 2.38, uv_scale=1.4, skip_bottom=True)
    # 6 soft parallel ploughed ridges along X
    for i in range(6):
        z = -0.92 + i * 0.368
        pb_s.add_box(0.0, 0.11, z, 3.44, 0.075, 0.24, uv_scale=1.2, skip_bottom=True)
        pb_s.add_box(0.0, 0.15, z, 3.40, 0.04, 0.13, uv_scale=1.1, skip_bottom=True)
    _add_plot_bunds(s, n, m_bund)
    return s.export(os.path.join(FARM_DIR, "crop_plot_tilled.glb"))


def build_crop_plot_highlight() -> tuple:
    """Crisp sunlit-gold translucent corner bracket frame marking the targeted plot."""
    s = GlbScene()
    m_hi = s.mat(
        "plot_highlight_gold",
        color=(0.94, 0.72, 0.22, 0.80),
        metallic=0.05,
        roughness=0.45,
        alpha_mode="BLEND",
    )
    n = s.add_node("crop_plot_highlight")
    pb = s.prim(n, m_hi)
    hx = 2.08
    hz = 1.48
    arm = 0.62
    thick = 0.08
    h = 0.045
    y = 0.215
    for sx in (-1.0, 1.0):
        for sz in (-1.0, 1.0):
            # Bar along X
            pb.add_box(sx * (hx - arm * 0.5), y, sz * hz, arm, h, thick, skip_bottom=True)
            # Bar along Z
            pb.add_box(sx * hx, y, sz * (hz - arm * 0.5), thick, h, arm, skip_bottom=True)
    return s.export(os.path.join(FARM_DIR, "crop_plot_highlight.glb"))


def _build_rice_stage(stage: int) -> tuple:
    s = GlbScene()
    rng = random.Random(100 + stage * 17)
    is_ripe = stage == 3
    m_rice = s.mat(
        f"rice_s{stage}",
        color=(1.04, 1.02, 0.94, 1.0) if is_ripe else (0.94, 1.02, 0.88, 1.0),
        roughness=0.80 if not is_ripe else 0.84,
        base_tex="tex_rice_golden_albedo.png" if is_ripe else "tex_rice_albedo.png",
        double_sided=True,
    )
    n = s.add_node(f"crop_rice_s{stage}")
    pb = s.prim(n, m_rice)

    cols, rows = (5, 3) if stage == 0 else (6, 4)
    blades = (3, 4, 5, 6)[stage]
    length = (0.14, 0.28, 0.52, 0.72)[stage]
    width = (0.045, 0.075, 0.11, 0.14)[stage]
    arch = (0.12, 0.26, 0.54, 0.70)[stage]
    droop = (0.04, 0.09, 0.22, 0.42)[stage]

    for r in range(rows):
        z_base = -0.82 + (r / max(1, rows - 1)) * 1.64
        for c in range(cols):
            x_base = -1.42 + (c / max(1, cols - 1)) * 2.84
            ox = x_base + rng.uniform(-0.07, 0.07)
            oz = z_base + rng.uniform(-0.06, 0.06)
            base_yaw = rng.uniform(0.0, math.pi * 2.0)
            sc = rng.uniform(0.88, 1.12)
            for b in range(blades):
                yaw = base_yaw + (b / blades) * math.pi * 2.0 + rng.uniform(-0.18, 0.18)
                pb.add_arched_frond(
                    ox, 0.13, oz, yaw,
                    length * sc, width * sc, arch * sc, droop * sc,
                    segs=2 if stage <= 1 else 3,
                )
    return s.export(os.path.join(FARM_DIR, f"crop_rice_s{stage}.glb"))


def _build_potato_stage(stage: int) -> tuple:
    s = GlbScene()
    rng = random.Random(200 + stage * 23)
    leaf_tint = (
        (0.95, 1.08, 0.82, 1.0),
        (0.88, 1.04, 0.78, 1.0),
        (0.82, 0.98, 0.72, 1.0),
        (1.06, 0.98, 0.68, 1.0),  # maturing olive-gold foliage
    )[stage]
    m_leaf = s.mat(f"potato_leaf_s{stage}", color=leaf_tint, roughness=0.86, base_tex="tex_foliage_albedo.png")
    m_mound = s.mat("potato_mound", color=(0.76, 0.66, 0.54, 1.0), roughness=0.93, base_tex="tex_furrow_soil_albedo.png")
    m_tuber = s.mat("potato_tuber", color=(0.76, 0.60, 0.40, 1.0), roughness=0.88, base_tex="tex_sand_albedo.jpg")

    n = s.add_node(f"crop_potato_s{stage}")
    pb_m = s.prim(n, m_mound)
    pb_l = s.prim(n, m_leaf)
    pb_t = s.prim(n, m_tuber) if stage == 3 else None

    rows, cols = 4, 5
    for r in range(rows):
        z_row = -0.82 + (r / (rows - 1)) * 1.64
        pb_m.add_box(0.0, 0.17, z_row, 3.24, 0.10, 0.26, uv_scale=1.1, skip_bottom=True)
        for c in range(cols):
            x = -1.30 + (c / (cols - 1)) * 2.60 + rng.uniform(-0.05, 0.05)
            z = z_row + rng.uniform(-0.03, 0.03)
            sc = rng.uniform(0.88, 1.14)
            if stage == 0:
                pb_l.add_sphere_cluster(x, 0.23, z, 0.08 * sc, 0.05 * sc, 0.08 * sc, rings=3, segs=6, jitter=0.16, seed=r * 10 + c)
            elif stage == 1:
                pb_l.add_sphere_cluster(x, 0.26, z, 0.16 * sc, 0.10 * sc, 0.15 * sc, rings=4, segs=7, jitter=0.18, seed=r * 10 + c)
            else:
                rx = (0.24 if stage == 2 else 0.26) * sc
                ry = (0.16 if stage == 2 else 0.15) * sc
                pb_l.add_sphere_cluster(x, 0.30, z, rx, ry, rx * 0.92, rings=4, segs=7, jitter=0.20, seed=r * 10 + c)
                pb_l.add_sphere_cluster(x + 0.08, 0.36, z - 0.04, rx * 0.65, ry * 0.68, rx * 0.62, rings=3, segs=6, jitter=0.20, seed=r * 13 + c)
            if pb_t is not None and (c + r) % 1 == 0:
                # Subtle earthy potatoes peeking along the ridge side
                for ti in range(2):
                    tx = x + rng.uniform(-0.14, 0.14)
                    tz = z + (0.14 if ti == 0 else -0.14)
                    pb_t.add_sphere_cluster(tx, 0.20, tz, 0.058, 0.042, 0.048, rings=3, segs=6, jitter=0.10, seed=r * 20 + c * 3 + ti)
    return s.export(os.path.join(FARM_DIR, f"crop_potato_s{stage}.glb"))


def _build_tomato_stage(stage: int) -> tuple:
    s = GlbScene()
    rng = random.Random(300 + stage * 29)
    m_leaf = s.mat(
        f"tomato_leaf_s{stage}",
        color=(0.76, 0.96, 0.70, 1.0),
        roughness=0.84,
        base_tex="tex_foliage_albedo.png",
    )
    m_stake = s.mat("tomato_bamboo", roughness=0.78, base_tex="tex_bamboo_albedo.png")
    m_bud = s.mat("tomato_bud", color=(0.82, 0.88, 0.42, 1.0), roughness=0.72)
    m_fruit = s.mat("tomato_fruit", roughness=0.58, base_tex="tex_tomato_fruit_albedo.png")

    n = s.add_node(f"crop_tomato_s{stage}")
    pb_l = s.prim(n, m_leaf)
    pb_s = s.prim(n, m_stake) if stage >= 1 else None
    pb_b = s.prim(n, m_bud) if stage == 2 else None
    pb_f = s.prim(n, m_fruit) if stage == 3 else None

    rows, cols = 3, 5
    stake_h = (0.0, 0.56, 0.86, 0.98)[stage]
    for r in range(rows):
        z_row = -0.74 + (r / (rows - 1)) * 1.48
        if pb_s is not None and stage >= 2:
            # Horizontal bamboo support rail authentic to rural Bangladeshi tomato beds
            pb_s.add_box(0.0, stake_h * 0.68, z_row - 0.04, 2.78, 0.022, 0.022, uv_scale=1.0)
        for c in range(cols):
            x = -1.28 + (c / (cols - 1)) * 2.56 + rng.uniform(-0.04, 0.04)
            z = z_row + rng.uniform(-0.03, 0.03)
            sc = rng.uniform(0.90, 1.12)
            if pb_s is not None:
                pb_s.add_cylinder(x - 0.04, 0.12, z - 0.04, 0.014, 0.010, stake_h * sc, segs=5)
            if stage == 0:
                pb_l.add_sphere_cluster(x, 0.21, z, 0.07 * sc, 0.06 * sc, 0.07 * sc, rings=3, segs=6, jitter=0.14, seed=r * 7 + c)
            elif stage == 1:
                pb_l.add_sphere_cluster(x, 0.29, z, 0.14 * sc, 0.14 * sc, 0.14 * sc, rings=4, segs=7, jitter=0.18, seed=r * 7 + c)
            else:
                pb_l.add_sphere_cluster(x, 0.34, z, 0.20 * sc, 0.18 * sc, 0.19 * sc, rings=4, segs=7, jitter=0.20, seed=r * 11 + c)
                pb_l.add_sphere_cluster(x + 0.03, 0.58 * sc, z + 0.02, 0.22 * sc, 0.20 * sc, 0.20 * sc, rings=4, segs=7, jitter=0.22, seed=r * 17 + c)
                if stage == 3:
                    pb_l.add_sphere_cluster(x - 0.02, 0.78 * sc, z, 0.17 * sc, 0.15 * sc, 0.16 * sc, rings=3, segs=6, jitter=0.20, seed=r * 23 + c)
            if pb_b is not None:
                for bi in range(3):
                    ang = bi * 2.1 + rng.uniform(-0.2, 0.2)
                    pb_b.add_sphere_cluster(x + math.cos(ang) * 0.18, 0.42 + bi * 0.11, z + math.sin(ang) * 0.18, 0.032, 0.030, 0.032, rings=3, segs=5, jitter=0.05, seed=bi)
            if pb_f is not None:
                for fi in range(5):
                    ang = fi * 1.28 + rng.uniform(-0.2, 0.2)
                    rad = rng.uniform(0.16, 0.22)
                    fy = 0.34 + fi * 0.105 + rng.uniform(-0.02, 0.02)
                    pb_f.add_sphere_cluster(x + math.cos(ang) * rad, fy, z + math.sin(ang) * rad, 0.044, 0.040, 0.044, rings=3, segs=6, jitter=0.04, seed=r * 31 + c * 5 + fi)
    return s.export(os.path.join(FARM_DIR, f"crop_tomato_s{stage}.glb"))


def validate_all_glbs() -> None:
    glb_paths = []
    for root, _, files in os.walk(MOD_DIR):
        for fn in sorted(files):
            if fn.endswith(".glb"):
                glb_paths.append(os.path.join(root, fn))
    glb_paths.sort()
    missing = []
    total_bytes = 0
    for path in glb_paths:
        data = open(path, "rb").read()
        total_bytes += len(data)
        magic, version, length = struct.unpack_from("<4sII", data, 0)
        assert magic == b"glTF", f"Bad magic in {path}"
        assert version == 2, f"Bad version in {path}"
        assert length == len(data), f"Length mismatch in {path}: {length} != {len(data)}"
        jlen, jtype = struct.unpack_from("<II", data, 12)
        assert jtype == 0x4E4F534A, f"Missing JSON chunk in {path}"
        doc = json.loads(data[20:20 + jlen].decode("utf-8"))
        for img in doc.get("images", []):
            uri = img.get("uri")
            if uri:
                if not os.path.exists(os.path.join(TEX_DIR, uri)):
                    missing.append((path, uri))
    if missing:
        raise SystemExit(f"Missing external textures: {missing}")
    print(f"Validated {len(glb_paths)} GLB files ({total_bytes / 1024:.1f} KB total), 0 missing texture URIs.")


def main() -> None:
    os.makedirs(FARM_DIR, exist_ok=True)
    print("Generating Milestone 2 procedural farming textures...")
    generate_farming_textures()

    builders = [
        ("farming/crop_plot_dry.glb", build_crop_plot_dry),
        ("farming/crop_plot_tilled.glb", build_crop_plot_tilled),
        ("farming/crop_plot_highlight.glb", build_crop_plot_highlight),
    ]
    for st in range(4):
        builders.append((f"farming/crop_rice_s{st}.glb", lambda s=st: _build_rice_stage(s)))
    for st in range(4):
        builders.append((f"farming/crop_potato_s{st}.glb", lambda s=st: _build_potato_stage(s)))
    for st in range(4):
        builders.append((f"farming/crop_tomato_s{st}.glb", lambda s=st: _build_tomato_stage(s)))

    for name, fn in builders:
        tris, size = fn()
        print(f"  {name:34s}  {tris:6d} tris  {size / 1024:6.1f} KB")
    validate_all_glbs()


if __name__ == "__main__":
    main()
