#!/usr/bin/env python3
"""
Milestone 3 deterministic starter livestock & building asset generator for Amar Gram (আমার গ্রাম).

Reuses GlbScene helpers from generate_starter_assets.py without regenerating the 41
existing Milestone 1 & 2 GLBs. Outputs 9 clearly labeled starter/placeholder binary glTF 2.0
(.glb) models (Y-up, meters, origin at ground center) ready for zero-code drop-in replacement:
  - buildings/chicken_shelter_l1.glb  (bamboo & corrugated-tin coop, front -Z)
  - buildings/chicken_shelter_l2.glb  (brick-plinth expanded coop, front -Z)
  - buildings/cow_shed_l1.glb         (open bamboo & tin goalghor, front -Z)
  - buildings/cow_shed_l2.glb         (brick-pillar expanded goalghor, front -Z)
  - buildings/tin_house_l2.glb        (improved tin-brick homestead, front -Z; L3 reuses brick_house.glb)
  - animals/chicken.glb               (starter rural hen, facing +Z)
  - animals/duck.glb                  (starter village duck, facing +Z)
  - animals/cow.glb                   (starter Bangladeshi deshi cow, facing +Z)
  - animals/pond_fish.glb             (starter rui-style pond fish, facing +Z)
"""

import json
import math
import os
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

BLDG_DIR = os.path.join(MOD_DIR, "buildings")
ANIM_DIR = os.path.join(MOD_DIR, "animals")


def generate_milestone3_textures() -> None:
    """Generates 3 compact procedural PBR albedo tiles for animal coats, feathers, and fish scales."""
    # 1. Soft layered warm russet/cream poultry feather pattern (128x128)
    sz = 128
    fbuf = bytearray(sz * sz * 3)
    for y in range(sz):
        v = y / sz
        for x in range(sz):
            u = x / sz
            scallop = 0.5 + 0.5 * math.sin((u * 14.0 + math.sin(v * 20.0 * math.pi) * 0.25) * math.pi)
            row = 0.5 + 0.5 * math.cos(v * 20.0 * math.pi)
            noise = fbm_tile(u, v, 8, 3, 607)
            shade = 0.78 + 0.14 * scallop * row + 0.12 * noise
            idx = (y * sz + x) * 3
            fbuf[idx] = clamp_u8(204 * shade)
            fbuf[idx + 1] = clamp_u8(142 * shade)
            fbuf[idx + 2] = clamp_u8(94 * shade)
    write_png_rgb(os.path.join(TEX_DIR, "tex_feather_warm_albedo.png"), sz, sz, bytes(fbuf))

    # 2. Patched warm brown & cream deshi cow hide (128x128)
    cbuf = bytearray(sz * sz * 3)
    for y in range(sz):
        v = y / sz
        for x in range(sz):
            u = x / sz
            patch = fbm_tile(u, v, 3, 3, 733)
            grain = fbm_tile(u, v, 16, 2, 811)
            t = max(0.0, min(1.0, (patch - 0.44) * 5.2))
            r = (132 * (1.0 - t) + 218 * t) * (0.90 + 0.16 * grain)
            g = (88 * (1.0 - t) + 198 * t) * (0.90 + 0.16 * grain)
            b = (58 * (1.0 - t) + 168 * t) * (0.88 + 0.16 * grain)
            idx = (y * sz + x) * 3
            cbuf[idx] = clamp_u8(r)
            cbuf[idx + 1] = clamp_u8(g)
            cbuf[idx + 2] = clamp_u8(b)
    write_png_rgb(os.path.join(TEX_DIR, "tex_cow_hide_albedo.png"), sz, sz, bytes(cbuf))

    # 3. Silver-olive carp/rui fish scale shimmer (128x128)
    sbuf = bytearray(sz * sz * 3)
    for y in range(sz):
        v = y / sz
        for x in range(sz):
            u = x / sz
            row_idx = int(v * 18.0)
            su = (u * 18.0 + (0.5 if row_idx % 2 else 0.0)) % 1.0 - 0.5
            sv = (v * 18.0) % 1.0 - 0.5
            ring = math.hypot(su, sv)
            edge = 0.80 if ring > 0.36 else 1.0
            dorsal = max(0.0, min(1.0, (0.55 - abs(v - 0.25)) * 1.4))
            noise = 0.92 + 0.12 * fbm_tile(u, v, 12, 2, 919)
            r = (182 * (1.0 - dorsal) + 92 * dorsal) * edge * noise
            g = (196 * (1.0 - dorsal) + 124 * dorsal) * edge * noise
            b = (202 * (1.0 - dorsal) + 114 * dorsal) * edge * noise
            idx = (y * sz + x) * 3
            sbuf[idx] = clamp_u8(r)
            sbuf[idx + 1] = clamp_u8(g)
            sbuf[idx + 2] = clamp_u8(b)
    write_png_rgb(os.path.join(TEX_DIR, "tex_fish_scale_albedo.png"), sz, sz, bytes(sbuf))


def build_chicken_shelter_l1() -> tuple:
    """Compact bamboo-slat & corrugated-tin poultry coop on short earth plinth & wooden stilts (front -Z)."""
    s = GlbScene()
    m_soil = s.mat("coop_earth", roughness=0.94, base_tex="tex_dry_soil_albedo.jpg")
    m_mud = s.mat("coop_mud", roughness=0.92, base_tex="tex_mud_plaster_albedo.jpg")
    m_bam = s.mat("coop_bamboo", roughness=0.80, base_tex="tex_bamboo_albedo.png")
    m_wood = s.mat("coop_wood", roughness=0.84, base_tex="tex_wood_albedo.png")
    m_dark = s.mat("coop_dark", color=(0.24, 0.20, 0.16, 1.0), roughness=0.90)
    m_tin = s.mat("coop_tin", metallic=0.42, roughness=0.52, base_tex="tex_tin_albedo.jpg", normal_tex="tex_tin_normal.png")

    n = s.add_node("chicken_shelter_l1")
    # Compact compacted-earth pad
    s.prim(n, m_soil).add_box(0.0, 0.05, 0.0, 3.3, 0.10, 2.3, uv_scale=1.5, skip_bottom=True)
    # 4 bamboo corner stilts raising coop above monsoon damp
    pb_b = s.prim(n, m_bam)
    for sx in (-1.15, 1.15):
        for sz in (-0.62, 0.72):
            pb_b.add_cylinder(sx, 0.05, sz, 0.055, 0.05, 1.68, segs=6)
    # Raised timber floor deck (y = 0.42)
    pb_w = s.prim(n, m_wood)
    pb_w.add_box(0.0, 0.42, 0.05, 2.52, 0.09, 1.56, uv_scale=1.1)
    # Mud-daubed lower walls + woven bamboo upper walls
    s.prim(n, m_mud).add_box(0.0, 0.72, 0.05, 2.40, 0.52, 1.44, uv_scale=1.4, skip_bottom=True)
    pb_b.add_box(0.0, 1.24, 0.05, 2.36, 0.54, 1.40, uv_scale=0.85, skip_bottom=True)
    # Front dark coop doorway facing -Z + slats
    s.prim(n, m_dark).add_box(0.0, 0.84, -0.68, 0.58, 0.68, 0.08)
    for sx in (-0.34, 0.34):
        pb_w.add_box(sx, 0.84, -0.70, 0.07, 0.74, 0.08)
    pb_w.add_box(0.0, 1.22, -0.70, 0.76, 0.08, 0.10)
    # Sloped wooden chicken ramp stepping down to -Z
    pb_w.add_sloped_roof_slab(-0.26, 0.26, -1.24, 0.10, -0.70, 0.44, thickness=0.04, uv_u=0.8, uv_v=0.8)
    # Slanted corrugated-tin roof sloping down toward back (+Z)
    s.prim(n, m_tin).add_sloped_roof_slab(-1.58, 1.58, 1.08, 1.48, -1.02, 1.98, thickness=0.05, uv_u=1.4, uv_v=1.4)
    # Small wooden feed trough beside front-left corner
    pb_w.add_box(-0.92, 0.18, -0.96, 0.68, 0.14, 0.24, uv_scale=0.7)
    s.prim(n, m_dark).add_box(-0.92, 0.24, -0.96, 0.58, 0.04, 0.16)
    return s.export(os.path.join(BLDG_DIR, "chicken_shelter_l1.glb"))


def build_chicken_shelter_l2() -> tuple:
    """Expanded brick-plinth poultry coop with pitched twin-slope tin roof and nesting box (front -Z)."""
    s = GlbScene()
    m_brick = s.mat("coop_brick", roughness=0.89, base_tex="tex_brick_albedo.jpg", normal_tex="tex_brick_normal.png")
    m_mud = s.mat("coop_mud", color=(1.04, 1.00, 0.94, 1.0), roughness=0.90, base_tex="tex_mud_plaster_albedo.jpg")
    m_bam = s.mat("coop_bamboo", roughness=0.78, base_tex="tex_bamboo_albedo.png")
    m_wood = s.mat("coop_wood", roughness=0.82, base_tex="tex_wood_albedo.png")
    m_dark = s.mat("coop_dark", color=(0.24, 0.20, 0.16, 1.0), roughness=0.88)
    m_tin = s.mat("coop_tin", metallic=0.45, roughness=0.50, base_tex="tex_tin_albedo.jpg", normal_tex="tex_tin_normal.png")

    n = s.add_node("chicken_shelter_l2")
    pb_br = s.prim(n, m_brick)
    pb_w = s.prim(n, m_wood)
    pb_b = s.prim(n, m_bam)
    pb_t = s.prim(n, m_tin)
    # Sturdy brick plinth (3.8 x 2.6)
    pb_br.add_box(0.0, 0.18, 0.0, 3.76, 0.36, 2.52, uv_scale=1.35, skip_bottom=True)
    # Brick lower wall + clean plastered upper room + bamboo ventilation grille band
    pb_br.add_box(0.0, 0.68, 0.14, 3.24, 0.68, 1.78, uv_scale=1.25, skip_bottom=True)
    s.prim(n, m_mud).add_box(0.0, 1.24, 0.14, 3.16, 0.50, 1.72, uv_scale=1.5, skip_bottom=True)
    pb_b.add_box(0.0, 1.62, 0.14, 3.12, 0.30, 1.68, uv_scale=0.8, skip_bottom=True)
    # Twin doors facing -Z
    for dx in (-0.68, 0.68):
        s.prim(n, m_dark).add_box(dx, 0.78, -0.76, 0.56, 0.76, 0.08)
        pb_w.add_box(dx - 0.32, 0.78, -0.78, 0.06, 0.80, 0.08)
        pb_w.add_box(dx + 0.32, 0.78, -0.78, 0.06, 0.80, 0.08)
        pb_w.add_box(dx, 1.20, -0.78, 0.70, 0.07, 0.09)
        pb_w.add_sloped_roof_slab(dx - 0.24, dx + 0.24, -1.26, 0.06, -0.78, 0.38, thickness=0.04)
    # Side exterior wooden nesting box (+X side)
    pb_w.add_box(1.76, 0.72, 0.14, 0.38, 0.44, 1.05, uv_scale=0.9)
    pb_t.add_sloped_roof_slab(1.56, 2.00, 0.68, 0.96, -0.40, 1.06, thickness=0.03)
    # Front timber overhang posts
    for px in (-1.62, 0.0, 1.62):
        pb_w.add_box(px, 1.06, -1.10, 0.11, 1.42, 0.11, uv_scale=0.8)
    # Gable triangles
    y_eave, y_ridge = 1.76, 2.38
    s.prim(n, m_mud).add_tri((-1.58, y_eave, 1.00), (-1.58, y_eave, -0.72), (-1.58, y_ridge, 0.14))
    s.prim(n, m_mud).add_tri((1.58, y_eave, -0.72), (1.58, y_eave, 1.00), (1.58, y_ridge, 0.14))
    # Do-chala pitched tin roof
    pb_t.add_sloped_roof_slab(-1.98, 1.98, -1.36, 1.66, 0.14, 2.42, thickness=0.05, uv_u=1.5, uv_v=1.5)
    pb_t.add_sloped_roof_slab(-1.98, 1.98, 1.32, 1.66, 0.14, 2.42, thickness=0.05, uv_u=1.5, uv_v=1.5)
    pb_t.add_box(0.0, 2.44, 0.14, 4.00, 0.09, 0.16, uv_scale=1.0)
    # Long wooden feed & water trough along front apron
    pb_w.add_box(0.0, 0.44, -1.04, 1.15, 0.14, 0.24, uv_scale=0.8)
    return s.export(os.path.join(BLDG_DIR, "chicken_shelter_l2.glb"))


def build_cow_shed_l1() -> tuple:
    """Traditional open-sided bamboo-and-tin Bangladeshi goalghor with wooden manger (front -Z)."""
    s = GlbScene()
    m_soil = s.mat("shed_earth", roughness=0.94, base_tex="tex_mud_albedo.jpg")
    m_bam = s.mat("shed_bamboo", roughness=0.80, base_tex="tex_bamboo_albedo.png")
    m_wood = s.mat("shed_wood", roughness=0.84, base_tex="tex_wood_albedo.png")
    m_straw = s.mat("shed_straw", color=(0.86, 0.74, 0.44, 1.0), roughness=0.92, base_tex="tex_rice_golden_albedo.png")
    m_tin = s.mat("shed_tin", metallic=0.42, roughness=0.52, base_tex="tex_tin_albedo.jpg", normal_tex="tex_tin_normal.png")

    n = s.add_node("cow_shed_l1")
    # Raised compacted earth floor (3.5 x 2.5)
    s.prim(n, m_soil).add_box(0.0, 0.09, 0.0, 3.5, 0.18, 2.5, uv_scale=1.6, skip_bottom=True)
    # 6 sturdy bamboo corner & center posts
    pb_b = s.prim(n, m_bam)
    for px in (-1.52, 0.0, 1.52):
        pb_b.add_cylinder(px, 0.14, -1.02, 0.07, 0.06, 2.18, segs=6)
        pb_b.add_cylinder(px, 0.14, 1.02, 0.07, 0.06, 1.82, segs=6)
    # Back half-height woven bamboo windbreak (+Z) + side rails
    pb_b.add_box(0.0, 0.74, 1.02, 3.12, 1.12, 0.08, uv_scale=0.9)
    for sx in (-1.52, 1.52):
        pb_b.add_box(sx, 0.62, 0.0, 0.07, 0.08, 2.08)
        pb_b.add_box(sx, 1.10, 0.0, 0.07, 0.08, 2.08)
    # Roof beams
    pb_b.add_box(0.0, 2.30, -1.02, 3.24, 0.09, 0.09)
    pb_b.add_box(0.0, 1.94, 1.02, 3.24, 0.09, 0.09)
    # Single-slope corrugated tin roof shedding rain toward +Z
    s.prim(n, m_tin).add_sloped_roof_slab(-1.82, 1.82, 1.38, 1.82, -1.32, 2.42, thickness=0.055, uv_u=1.6, uv_v=1.6)
    # Wooden feeding manger & golden straw along back wall
    pb_w = s.prim(n, m_wood)
    pb_w.add_box(0.0, 0.44, 0.68, 2.65, 0.46, 0.48, uv_scale=1.0)
    s.prim(n, m_straw).add_box(0.0, 0.70, 0.68, 2.45, 0.12, 0.36, uv_scale=1.0)
    return s.export(os.path.join(BLDG_DIR, "cow_shed_l1.glb"))


def build_cow_shed_l2() -> tuple:
    """Spacious brick-pillar corrugated-tin goalghor with concrete apron and stone trough (front -Z)."""
    s = GlbScene()
    m_brick = s.mat("shed_brick", roughness=0.89, base_tex="tex_brick_albedo.jpg", normal_tex="tex_brick_normal.png")
    m_conc = s.mat("shed_conc", roughness=0.86, base_tex="tex_concrete_albedo.jpg")
    m_wood = s.mat("shed_wood", roughness=0.82, base_tex="tex_wood_albedo.png")
    m_straw = s.mat("shed_straw", color=(0.88, 0.76, 0.46, 1.0), roughness=0.92, base_tex="tex_rice_golden_albedo.png")
    m_tin = s.mat("shed_tin", metallic=0.46, roughness=0.49, base_tex="tex_tin_albedo.jpg", normal_tex="tex_tin_normal.png")

    n = s.add_node("cow_shed_l2")
    pb_br = s.prim(n, m_brick)
    pb_c = s.prim(n, m_conc)
    pb_w = s.prim(n, m_wood)
    pb_t = s.prim(n, m_tin)
    # Raised brick-edged concrete floor (3.9 x 2.8)
    pb_br.add_box(0.0, 0.14, 0.0, 3.88, 0.28, 2.76, uv_scale=1.4, skip_bottom=True)
    pb_c.add_box(0.0, 0.30, 0.0, 3.92, 0.05, 2.80, uv_scale=1.8, skip_bottom=True)
    # 6 sturdy red-brick pillars
    for px in (-1.68, 0.0, 1.68):
        for pz in (-1.12, 1.12):
            pb_br.add_box(px, 1.24, pz, 0.28, 1.88, 0.28, uv_scale=1.0)
            pb_c.add_box(px, 2.20, pz, 0.34, 0.07, 0.34, uv_scale=0.8)
    # Brick dwarf wall along back (+Z) and partial sides
    pb_br.add_box(0.0, 0.86, 1.12, 3.50, 1.10, 0.18, uv_scale=1.25)
    for sx in (-1.68, 1.68):
        pb_br.add_box(sx, 0.72, 0.28, 0.18, 0.82, 1.56, uv_scale=1.25)
    # Timber roof beams
    pb_w.add_box(0.0, 2.28, -1.12, 3.74, 0.12, 0.14, uv_scale=1.0)
    pb_w.add_box(0.0, 2.28, 1.12, 3.74, 0.12, 0.14, uv_scale=1.0)
    # Twin-slope do-chala tin roof
    pb_t.add_sloped_roof_slab(-1.98, 1.98, -1.42, 2.18, 0.0, 2.94, thickness=0.06, uv_u=1.6, uv_v=1.6)
    pb_t.add_sloped_roof_slab(-1.98, 1.98, 1.42, 2.18, 0.0, 2.94, thickness=0.06, uv_u=1.6, uv_v=1.6)
    pb_t.add_box(0.0, 2.96, 0.0, 4.02, 0.10, 0.18, uv_scale=1.0)
    # Brick-and-concrete feed manger with hay + stacked straw bale
    pb_br.add_box(0.0, 0.58, 0.74, 3.06, 0.52, 0.52, uv_scale=1.1)
    s.prim(n, m_straw).add_box(0.0, 0.88, 0.74, 2.86, 0.14, 0.38, uv_scale=1.0)
    s.prim(n, m_straw).add_box(1.16, 0.56, -0.35, 0.62, 0.46, 0.48, uv_scale=0.9)
    return s.export(os.path.join(BLDG_DIR, "cow_shed_l2.glb"))


def build_tin_house_l2() -> tuple:
    """
    Level 2 Improved Tin-Brick Homestead (same 8.4 x 5.8 footprint as tin_house.glb, door facing -Z).
    Features painted cream lime-plaster upper walls, higher red-brick base, sturdy brick veranda
    pillars with concrete capitals, and fresh terracotta-tinted corrugated-tin chala roof.
    """
    s = GlbScene()
    m_brick = s.mat("brick_l2", roughness=0.88, base_tex="tex_brick_albedo.jpg", normal_tex="tex_brick_normal.png")
    m_plaster = s.mat("plaster_cream", color=(0.96, 0.91, 0.80, 1.0), roughness=0.88, base_tex="tex_concrete_albedo.jpg")
    m_conc = s.mat("conc_l2", color=(0.92, 0.90, 0.86, 1.0), roughness=0.84, base_tex="tex_concrete_albedo.jpg")
    m_tin = s.mat("tin_roof_l2", color=(0.76, 0.86, 0.78, 1.0), metallic=0.46, roughness=0.46,
                  base_tex="tex_tin_albedo.jpg", normal_tex="tex_tin_normal.png", normal_scale=1.1)
    m_wood = s.mat("wood_l2", color=(0.66, 0.46, 0.30, 1.0), roughness=0.76, base_tex="tex_wood_albedo.png")
    m_shutter = s.mat("shutter_l2", color=(0.24, 0.44, 0.34, 1.0), roughness=0.72, base_tex="tex_wood_albedo.png")

    n = s.add_node("tin_house_l2")
    pb_b = s.prim(n, m_brick)
    pb_p = s.prim(n, m_plaster)
    pb_c = s.prim(n, m_conc)
    pb_t = s.prim(n, m_tin)
    pb_w = s.prim(n, m_wood)
    pb_sh = s.prim(n, m_shutter)

    # Raised brick plinth + concrete deck + wide front steps (-Z)
    pb_b.add_box(0.0, 0.30, 0.0, 8.48, 0.60, 5.88, uv_scale=1.4, skip_bottom=True)
    pb_c.add_box(0.0, 0.62, 0.0, 8.56, 0.07, 5.96, uv_scale=2.0, skip_bottom=True)
    pb_b.add_box(0.0, 0.16, -3.40, 2.35, 0.32, 0.96, uv_scale=1.2)
    pb_c.add_box(0.0, 0.33, -3.40, 2.40, 0.05, 1.00, uv_scale=1.2)
    pb_b.add_box(0.0, 0.44, -3.12, 2.15, 0.24, 0.44, uv_scale=1.2)

    # Main room: solid brick lower half + crisp cream-plaster upper walls
    pb_b.add_box(0.0, 1.18, 0.72, 7.92, 1.10, 3.92, uv_scale=1.35, skip_bottom=True)
    pb_c.add_box(0.0, 1.75, 0.72, 7.98, 0.08, 3.98, uv_scale=1.5)
    pb_p.add_box(0.0, 2.48, 0.72, 7.86, 1.44, 3.86, uv_scale=1.8, skip_bottom=True)

    # Plastered gable triangles on -X and +X
    z_f, z_b, z_m = -1.21, 2.65, 0.72
    y_eave, y_ridge = 3.20, 4.82
    pb_p.add_tri((-3.93, y_eave, z_b), (-3.93, y_eave, z_f), (-3.93, y_ridge, z_m), (0, 0), (2, 0), (1, 1), (-1, 0, 0))
    pb_p.add_tri((3.93, y_eave, z_f), (3.93, y_eave, z_b), (3.93, y_ridge, z_m), (0, 0), (2, 0), (1, 1), (1, 0, 0))

    # Main pitched corrugated tin roof (sage-green painted rural tin)
    pb_t.add_sloped_roof_slab(-4.52, 4.52, -1.72, 3.00, 0.72, 4.88, thickness=0.075, uv_u=1.8, uv_v=1.8)
    pb_t.add_sloped_roof_slab(-4.52, 4.52, 3.16, 3.00, 0.72, 4.88, thickness=0.075, uv_u=1.8, uv_v=1.8)
    pb_t.add_box(0.0, 4.90, 0.72, 9.08, 0.14, 0.24, uv_scale=1.2)

    # Front slanted veranda tin roof (-Z)
    pb_t.add_sloped_roof_slab(-4.52, 4.52, -3.35, 2.44, -1.16, 3.10, thickness=0.065, uv_u=1.8, uv_v=1.6)

    # 4 sturdy square brick veranda pillars with concrete bases & capitals
    for px in (-3.90, -1.30, 1.30, 3.90):
        pb_b.add_box(px, 1.56, -2.72, 0.30, 1.84, 0.30, uv_scale=0.9)
        pb_c.add_box(px, 0.72, -2.72, 0.38, 0.14, 0.38, uv_scale=0.8)
        pb_c.add_box(px, 2.48, -2.72, 0.38, 0.12, 0.38, uv_scale=0.8)
    # Brick veranda balustrade with neat concrete coping on outer bays
    for px in (-2.60, 2.60):
        pb_b.add_box(px, 0.98, -2.72, 2.36, 0.68, 0.22, uv_scale=1.2)
        pb_c.add_box(px, 1.34, -2.72, 2.46, 0.08, 0.28, uv_scale=1.2)
    pb_c.add_box(0.0, 2.54, -2.72, 8.16, 0.14, 0.24, uv_scale=1.2)

    # Carved wooden front double door (-Z)
    pb_w.add_box(0.0, 1.66, -1.24, 1.18, 2.02, 0.09, uv_scale=0.9)
    pb_c.add_box(0.0, 2.74, -1.28, 1.52, 0.12, 0.26, uv_scale=0.8)

    # Painted heritage-green shuttered windows with concrete sunshades
    def add_window(wx, wy, wz, along_z=False, sign=-1.0):
        if not along_z:
            pb_w.add_box(wx, wy, wz + sign * 0.03, 1.04, 1.08, 0.06)
            pb_c.add_box(wx, wy + 0.62, wz + sign * 0.14, 1.32, 0.09, 0.34)
            pb_c.add_box(wx, wy - 0.58, wz + sign * 0.06, 1.24, 0.08, 0.16)
            pb_sh.add_box(wx - 0.74, wy, wz + sign * 0.05, 0.44, 1.04, 0.05)
            pb_sh.add_box(wx + 0.74, wy, wz + sign * 0.05, 0.44, 1.04, 0.05)
        else:
            pb_w.add_box(wx + sign * 0.03, wy, wz, 0.06, 1.08, 1.04)
            pb_c.add_box(wx + sign * 0.14, wy + 0.62, wz, 0.34, 0.09, 1.32)
            pb_c.add_box(wx + sign * 0.06, wy - 0.58, wz, 0.16, 0.08, 1.24)
            pb_sh.add_box(wx + sign * 0.05, wy, wz - 0.74, 0.05, 1.04, 0.44)
            pb_sh.add_box(wx + sign * 0.05, wy, wz + 0.74, 0.05, 1.04, 0.44)

    add_window(-2.22, 1.98, -1.21, along_z=False, sign=-1.0)
    add_window(2.22, 1.98, -1.21, along_z=False, sign=-1.0)
    add_window(-3.93, 1.98, 0.72, along_z=True, sign=-1.0)
    add_window(3.93, 1.98, 0.72, along_z=True, sign=1.0)
    add_window(-1.95, 1.98, 2.65, along_z=False, sign=1.0)
    add_window(1.95, 1.98, 2.65, along_z=False, sign=1.0)

    return s.export(os.path.join(BLDG_DIR, "tin_house_l2.glb"))


def build_chicken() -> tuple:
    """Starter rural Bangladeshi hen facing +Z (height ~0.46m, origin at ground center)."""
    s = GlbScene()
    m_body = s.mat("chicken_feather", roughness=0.86, base_tex="tex_feather_warm_albedo.png")
    m_wing = s.mat("chicken_wing", color=(0.76, 0.50, 0.32, 1.0), roughness=0.88, base_tex="tex_feather_warm_albedo.png")
    m_comb = s.mat("chicken_comb", color=(0.78, 0.18, 0.14, 1.0), roughness=0.72)
    m_beak = s.mat("chicken_beak", color=(0.88, 0.66, 0.20, 1.0), roughness=0.68)

    n = s.add_node("chicken")
    pb = s.prim(n, m_body)
    # Plump oval torso
    pb.add_sphere_cluster(0.0, 0.24, 0.0, 0.13, 0.125, 0.18, rings=5, segs=8, jitter=0.04, seed=11)
    # Neck & head (+Z)
    pb.add_cylinder(0.0, 0.28, 0.12, 0.055, 0.045, 0.11, segs=6, offset_top=(0.0, 0.04))
    pb.add_sphere_cluster(0.0, 0.41, 0.16, 0.062, 0.062, 0.068, rings=4, segs=8, jitter=0.02, seed=12)
    # Wings
    pb_w = s.prim(n, m_wing)
    for sx in (-0.125, 0.125):
        pb_w.add_sphere_cluster(sx, 0.24, -0.01, 0.032, 0.085, 0.13, rings=4, segs=6, jitter=0.02, seed=13)
    # Upright fan tail (-Z)
    pb_w.add_box(0.0, 0.34, -0.18, 0.12, 0.14, 0.05)
    # Red comb & wattle
    pb_c = s.prim(n, m_comb)
    pb_c.add_box(0.0, 0.48, 0.16, 0.026, 0.055, 0.085)
    pb_c.add_sphere_cluster(0.0, 0.36, 0.21, 0.018, 0.024, 0.018, rings=3, segs=5, jitter=0.0, seed=14)
    # Beak & legs
    pb_k = s.prim(n, m_beak)
    pb_k.add_box(0.0, 0.40, 0.24, 0.032, 0.026, 0.065)
    for sx in (-0.055, 0.055):
        pb_k.add_cylinder(sx, 0.0, 0.0, 0.013, 0.012, 0.14, segs=5)
        pb_k.add_box(sx, 0.01, 0.025, 0.048, 0.014, 0.068)
    return s.export(os.path.join(ANIM_DIR, "chicken.glb"))


def build_duck() -> tuple:
    """Starter village duck facing +Z (height ~0.48m, warm ivory/slate-teal plumage)."""
    s = GlbScene()
    m_body = s.mat("duck_feather", color=(0.94, 0.92, 0.86, 1.0), roughness=0.82)
    m_head = s.mat("duck_head", color=(0.18, 0.40, 0.36, 1.0), roughness=0.70)
    m_wing = s.mat("duck_wing", color=(0.74, 0.72, 0.66, 1.0), roughness=0.84)
    m_bill = s.mat("duck_bill", color=(0.90, 0.56, 0.16, 1.0), roughness=0.64)

    n = s.add_node("duck")
    pb = s.prim(n, m_body)
    # Boat-shaped horizontal torso
    pb.add_sphere_cluster(0.0, 0.22, -0.02, 0.135, 0.115, 0.22, rings=5, segs=8, jitter=0.03, seed=21)
    # Slender neck & teal head (+Z)
    pb.add_cylinder(0.0, 0.26, 0.13, 0.05, 0.042, 0.14, segs=6, offset_top=(0.0, 0.03))
    s.prim(n, m_head).add_sphere_cluster(0.0, 0.42, 0.16, 0.065, 0.062, 0.075, rings=4, segs=8, jitter=0.02, seed=22)
    # Folded wings & short pointed tail
    pb_w = s.prim(n, m_wing)
    for sx in (-0.13, 0.13):
        pb_w.add_sphere_cluster(sx, 0.23, -0.03, 0.032, 0.08, 0.16, rings=4, segs=6, jitter=0.02, seed=23)
    pb_w.add_box(0.0, 0.27, -0.24, 0.10, 0.06, 0.10)
    # Broad flat bill & webbed feet
    pb_b = s.prim(n, m_bill)
    pb_b.add_box(0.0, 0.40, 0.26, 0.062, 0.026, 0.10)
    for sx in (-0.06, 0.06):
        pb_b.add_cylinder(sx, 0.0, -0.02, 0.015, 0.014, 0.13, segs=5)
        pb_b.add_box(sx, 0.01, 0.02, 0.075, 0.014, 0.085)
    return s.export(os.path.join(ANIM_DIR, "duck.glb"))


def build_cow() -> tuple:
    """Starter Bangladeshi deshi cow facing +Z (length ~1.95m, shoulder height ~1.22m)."""
    s = GlbScene()
    m_hide = s.mat("cow_hide", roughness=0.86, base_tex="tex_cow_hide_albedo.png")
    m_muzzle = s.mat("cow_muzzle", color=(0.30, 0.24, 0.22, 1.0), roughness=0.78)
    m_horn = s.mat("cow_horn", color=(0.82, 0.76, 0.62, 1.0), roughness=0.66)
    m_udder = s.mat("cow_udder", color=(0.88, 0.72, 0.68, 1.0), roughness=0.80)

    n = s.add_node("cow")
    pb = s.prim(n, m_hide)
    # Barrel torso
    pb.add_sphere_cluster(0.0, 0.88, 0.0, 0.34, 0.34, 0.72, rings=6, segs=10, jitter=0.03, seed=31)
    # Subtle characteristic South Asian zebu/deshi shoulder hump
    pb.add_sphere_cluster(0.0, 1.18, 0.34, 0.14, 0.13, 0.18, rings=4, segs=8, jitter=0.03, seed=32)
    # Neck & head (+Z)
    pb.add_cylinder(0.0, 0.88, 0.56, 0.19, 0.15, 0.34, segs=7, offset_top=(0.0, 0.22))
    pb.add_box(0.0, 1.14, 0.86, 0.28, 0.26, 0.38, uv_scale=0.8)
    # Ears
    for sx in (-0.21, 0.21):
        pb.add_box(sx, 1.22, 0.74, 0.16, 0.07, 0.11, uv_scale=0.5)
    # 4 legs with hooves
    pb_m = s.prim(n, m_muzzle)
    for sx in (-0.20, 0.20):
        for sz in (-0.46, 0.44):
            pb.add_cylinder(sx, 0.08, sz, 0.058, 0.075, 0.62, segs=6)
            pb_m.add_cylinder(sx, 0.0, sz, 0.064, 0.058, 0.09, segs=6)
    # Muzzle & hanging tail
    pb_m.add_box(0.0, 1.08, 1.07, 0.24, 0.16, 0.12)
    pb.add_cylinder(0.0, 0.38, -0.74, 0.022, 0.032, 0.56, segs=5)
    pb_m.add_sphere_cluster(0.0, 0.35, -0.74, 0.048, 0.075, 0.048, rings=3, segs=6, jitter=0.05, seed=33)
    # Short curved horns
    pb_h = s.prim(n, m_horn)
    for sx in (-0.12, 0.12):
        pb_h.add_cylinder(sx, 1.25, 0.76, 0.028, 0.012, 0.18, segs=5, offset_top=(sx * 0.65, 0.04))
    # Subtle udder
    s.prim(n, m_udder).add_sphere_cluster(0.0, 0.56, -0.28, 0.13, 0.09, 0.15, rings=4, segs=7, jitter=0.02, seed=34)
    return s.export(os.path.join(ANIM_DIR, "cow.glb"))


def build_pond_fish() -> tuple:
    """Starter carp/rui pond fish facing +Z (length ~0.58m, origin centered vertically)."""
    s = GlbScene()
    m_body = s.mat("fish_body", roughness=0.38, metallic=0.12, base_tex="tex_fish_scale_albedo.png")
    m_fin = s.mat("fish_fin", color=(0.56, 0.36, 0.32, 1.0), roughness=0.52, double_sided=True)

    n = s.add_node("pond_fish")
    pb = s.prim(n, m_body)
    pb.add_sphere_cluster(0.0, 0.0, 0.02, 0.085, 0.11, 0.24, rings=5, segs=8, jitter=0.02, seed=41)
    pb_f = s.prim(n, m_fin)
    # Forked tail fin (-Z)
    pb_f.add_tri((0.0, 0.0, -0.18), (0.0, 0.13, -0.34), (0.0, 0.0, -0.27))
    pb_f.add_tri((0.0, 0.0, -0.18), (0.0, 0.0, -0.27), (0.0, -0.13, -0.34))
    # Dorsal fin (top)
    pb_f.add_tri((0.0, 0.09, 0.08), (0.0, 0.19, -0.02), (0.0, 0.08, -0.11))
    # Pectoral side fins
    pb_f.add_tri((0.07, -0.02, 0.08), (0.16, -0.06, -0.02), (0.06, -0.05, -0.04))
    pb_f.add_tri((-0.07, -0.02, 0.08), (-0.06, -0.05, -0.04), (-0.16, -0.06, -0.02))
    return s.export(os.path.join(ANIM_DIR, "pond_fish.glb"))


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
        with open(path, "rb") as f:
            data = f.read()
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
            if uri and not os.path.exists(os.path.join(TEX_DIR, uri)):
                missing.append((path, uri))
    if missing:
        raise SystemExit(f"Missing external textures: {missing}")
    print(f"Validated {len(glb_paths)} GLB files ({total_bytes / 1024:.1f} KB total), 0 missing texture URIs.")


def main() -> None:
    os.makedirs(BLDG_DIR, exist_ok=True)
    os.makedirs(ANIM_DIR, exist_ok=True)
    print("Generating Milestone 3 procedural textures...")
    generate_milestone3_textures()

    builders = [
        ("buildings/chicken_shelter_l1.glb", build_chicken_shelter_l1),
        ("buildings/chicken_shelter_l2.glb", build_chicken_shelter_l2),
        ("buildings/cow_shed_l1.glb", build_cow_shed_l1),
        ("buildings/cow_shed_l2.glb", build_cow_shed_l2),
        ("buildings/tin_house_l2.glb", build_tin_house_l2),
        ("animals/chicken.glb", build_chicken),
        ("animals/duck.glb", build_duck),
        ("animals/cow.glb", build_cow),
        ("animals/pond_fish.glb", build_pond_fish),
    ]
    for name, fn in builders:
        tris, size = fn()
        print(f"  {name:34s}  {tris:6d} tris  {size / 1024:6.1f} KB")
    validate_all_glbs()


if __name__ == "__main__":
    main()
