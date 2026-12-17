#!/usr/bin/env python3
"""
Milestone 7 Phase 1 deterministic low-poly 3D asset generator for Amar Gram (আমার গ্রাম).

Generates 26 compact binary glTF 2.0 (.glb) meshes reusing existing shared 512px PBR
textures from app/src/main/assets/textures/:
  - 3x2 sub-cell tilled pad, sculpted potato ridge (আলুর কান্দি), and corner reticle (3)
  - Single-cell 4-stage rice, potato, and tomato crop clusters for live planting/harvesting (12)
  - 7 handheld tools oriented with origin at grip along right hand (7)
  - 3-piece bamboo rod segment, red-white shola bobber, line segment, and water aim ring (4)

Does NOT overwrite any existing Milestone 1-6 GLB or texture files.
"""

import math
import os
import sys

SCRIPT_DIR = os.path.dirname(os.path.abspath(__file__))
if SCRIPT_DIR not in sys.path:
    sys.path.insert(0, SCRIPT_DIR)

from generate_starter_assets import MOD_DIR, GlbScene  # noqa: E402

FARM_DIR = os.path.join(MOD_DIR, "farming")
TOOLS_DIR = os.path.join(MOD_DIR, "tools")


def _add_angled_box(pb, ax, ay, az, bx, by, bz, width, depth):
    """Adds an oriented rectangular prism spanning from A to B with given cross-section."""
    dx, dy, dz = bx - ax, by - ay, bz - az
    length = math.sqrt(dx * dx + dy * dy + dz * dz)
    if length < 1e-5:
        return
    uy = (dx / length, dy / length, dz / length)
    ref = (0.0, 0.0, 1.0) if abs(uy[2]) < 0.9 else (1.0, 0.0, 0.0)
    ux = (
        uy[1] * ref[2] - uy[2] * ref[1],
        uy[2] * ref[0] - uy[0] * ref[2],
        uy[0] * ref[1] - uy[1] * ref[0],
    )
    ul = math.sqrt(ux[0] * ux[0] + ux[1] * ux[1] + ux[2] * ux[2])
    ux = (ux[0] / ul, ux[1] / ul, ux[2] / ul)
    uz = (
        ux[1] * uy[2] - ux[2] * uy[1],
        ux[2] * uy[0] - ux[0] * uy[2],
        ux[0] * uy[1] - ux[1] * uy[0],
    )
    hw, hd = width * 0.5, depth * 0.5

    def pt(ox, t, oz):
        return (
            ax + ux[0] * ox + uy[0] * (t * length) + uz[0] * oz,
            ay + ux[1] * ox + uy[1] * (t * length) + uz[1] * oz,
            az + ux[2] * ox + uy[2] * (t * length) + uz[2] * oz,
        )

    c000, c100 = pt(-hw, 0, -hd), pt(hw, 0, -hd)
    c101, c001 = pt(hw, 0, hd), pt(-hw, 0, hd)
    c010, c110 = pt(-hw, 1, -hd), pt(hw, 1, -hd)
    c111, c011 = pt(hw, 1, hd), pt(-hw, 1, hd)
    pb.add_quad(c000, c001, c011, c010)
    pb.add_quad(c101, c100, c110, c111)
    pb.add_quad(c001, c101, c111, c011)
    pb.add_quad(c100, c000, c010, c110)
    pb.add_quad(c010, c011, c111, c110)
    pb.add_quad(c001, c000, c100, c101)


def build_subcell_tilled():
    """Single 1.66m x 0.68m ploughed furrow sub-cell (1/6 of a 3x2 farmland bed)."""
    s = GlbScene()
    m_soil = s.mat(
        "plot_soil_tilled",
        color=(0.86, 0.78, 0.68, 1.0),
        roughness=0.92,
        base_tex="tex_furrow_soil_albedo.png",
        normal_tex="tex_furrow_soil_normal.png",
        normal_scale=1.25,
    )
    n = s.add_node("subcell_tilled")
    pb = s.prim(n, m_soil)
    pb.add_box(0.0, 0.088, 0.0, 1.66, 0.028, 0.68, uv_scale=1.3, skip_bottom=True)
    for z in (-0.17, 0.17):
        pb.add_box(0.0, 0.114, z, 1.60, 0.042, 0.24, uv_scale=1.2, skip_bottom=True)
        pb.add_box(0.0, 0.142, z, 1.56, 0.024, 0.13, uv_scale=1.1, skip_bottom=True)
    return s.export(os.path.join(FARM_DIR, "subcell_tilled.glb"))


def build_subcell_ridge():
    """Sculpted rounded potato ridge (আলুর কান্দি) with soft side irrigation troughs."""
    s = GlbScene()
    m_soil = s.mat(
        "plot_soil_tilled",
        color=(0.84, 0.74, 0.62, 1.0),
        roughness=0.93,
        base_tex="tex_furrow_soil_albedo.png",
        normal_tex="tex_furrow_soil_normal.png",
        normal_scale=1.35,
    )
    n = s.add_node("subcell_ridge")
    pb = s.prim(n, m_soil)
    # Darkened base pad with troughs on the +Z/-Z borders
    pb.add_box(0.0, 0.088, 0.0, 1.66, 0.028, 0.68, uv_scale=1.2, skip_bottom=True)
    # Three-tier trapezoidal rounded mound along X
    pb.add_box(0.0, 0.125, 0.0, 1.60, 0.065, 0.50, uv_scale=1.1, skip_bottom=True)
    pb.add_box(0.0, 0.172, 0.0, 1.54, 0.055, 0.34, uv_scale=1.0, skip_bottom=True)
    pb.add_box(0.0, 0.208, 0.0, 1.48, 0.032, 0.18, uv_scale=0.95, skip_bottom=True)
    return s.export(os.path.join(FARM_DIR, "subcell_ridge.glb"))


def build_subcell_reticle():
    """Crisp translucent 4-corner L-bracket reticle highlighting the targeted sub-cell."""
    s = GlbScene()
    m_ret = s.mat(
        "subcell_reticle",
        color=(0.30, 0.88, 0.44, 0.88),
        roughness=0.35,
        alpha_mode="BLEND",
    )
    n = s.add_node("subcell_reticle")
    pb = s.prim(n, m_ret)
    hx, hz = 0.84, 0.35
    arm_x, arm_z = 0.28, 0.19
    thick = 0.045
    y = 0.145
    for sx in (-1.0, 1.0):
        for sz in (-1.0, 1.0):
            pb.add_box(sx * (hx - arm_x * 0.5), y, sz * (hz - thick * 0.5), arm_x, 0.024, thick)
            pb.add_box(sx * (hx - thick * 0.5), y, sz * (hz - arm_z * 0.5), thick, 0.024, arm_z)
    return s.export(os.path.join(FARM_DIR, "subcell_reticle.glb"))


def build_crop_cell(slug: str, stage: int):
    """Single-cell (1.5m x 0.52m) crop cluster for live partial planting & sickle harvest."""
    s = GlbScene()
    n = s.add_node(f"crop_cell_{slug}_s{stage}")
    base_y = 0.11

    if slug == "rice":
        if stage == 3:
            m_leaf = s.mat("rice_gold", color=(1.0, 0.96, 0.82, 1.0), roughness=0.80,
                           base_tex="tex_rice_golden_albedo.png", double_sided=True)
        else:
            tint = (0.72, 0.92, 0.54, 1.0) if stage == 0 else (0.64, 0.86, 0.48, 1.0)
            m_leaf = s.mat("rice_green", color=tint, roughness=0.84,
                           base_tex="tex_rice_albedo.png", double_sided=True)
        pb = s.prim(n, m_leaf)
        height = (0.18, 0.36, 0.58, 0.72)[stage]
        spread = (0.08, 0.13, 0.18, 0.22)[stage]
        xs = (-0.56, -0.19, 0.19, 0.56)
        zs = (-0.15, 0.15)
        for ix, x in enumerate(xs):
            for iz, z in enumerate(zs):
                blades = 3 if stage == 0 else 4
                for b in range(blades):
                    yaw = (b * (2.0 * math.pi / blades)) + (ix * 0.5 + iz * 0.9)
                    pb.add_arched_frond(
                        x, base_y, z, yaw,
                        length=height,
                        width=0.055 if stage == 0 else 0.075,
                        arch_up=height * 0.82,
                        droop_down=spread * (1.25 if stage == 3 else 0.55),
                        segs=3,
                    )

    elif slug == "potato":
        m_leaf = s.mat(
            "potato_leaf",
            color=(0.48, 0.72, 0.34, 1.0) if stage < 3 else (0.62, 0.70, 0.30, 1.0),
            roughness=0.86,
            base_tex="tex_foliage_albedo.png",
        )
        pb = s.prim(n, m_leaf)
        xs = (-0.52, 0.0, 0.52)
        rx = (0.10, 0.18, 0.24, 0.28)[stage]
        ry = (0.08, 0.15, 0.22, 0.24)[stage]
        for idx, x in enumerate(xs):
            pb.add_sphere_cluster(x, base_y + ry * 0.75, 0.0, rx, ry, rx * 0.88, rings=4, segs=7, jitter=0.16, seed=11 + idx * 7 + stage)
            if stage >= 2:
                pb.add_sphere_cluster(x + 0.09, base_y + ry * 1.15, 0.04, rx * 0.55, ry * 0.55, rx * 0.5, rings=3, segs=6, jitter=0.15, seed=31 + idx)
        if stage == 3:
            # Tiny golden-brown potato peeks right out of the ridge soil to signal harvest readiness
            m_tub = s.mat("potato_tuber", color=(0.76, 0.60, 0.36, 1.0), roughness=0.90)
            pbt = s.prim(n, m_tub)
            for x in (-0.34, 0.18, 0.56):
                pbt.add_sphere_cluster(x, base_y + 0.035, 0.16, 0.065, 0.045, 0.055, rings=3, segs=6, jitter=0.1, seed=5)

    else:  # tomato
        m_stake = s.mat("tomato_stake", roughness=0.84, base_tex="tex_bamboo_albedo.png")
        m_leaf = s.mat("tomato_leaf", color=(0.40, 0.68, 0.32, 1.0), roughness=0.85, base_tex="tex_foliage_albedo.png")
        m_fruit = s.mat("tomato_fruit", color=(0.98, 0.92, 0.90, 1.0), roughness=0.42, base_tex="tex_tomato_fruit_albedo.png")
        xs = (-0.48, 0.0, 0.48)
        pbl = s.prim(n, m_leaf)
        for idx, x in enumerate(xs):
            if stage == 0:
                pbl.add_sphere_cluster(x, base_y + 0.07, 0.0, 0.08, 0.07, 0.08, rings=3, segs=6, jitter=0.14, seed=3 + idx)
            else:
                stake_h = (0.0, 0.42, 0.68, 0.78)[stage]
                s.prim(n, m_stake).add_cylinder(x, base_y, -0.02, 0.018, 0.014, stake_h, segs=5)
                r = (0.0, 0.14, 0.21, 0.23)[stage]
                h = (0.0, 0.26, 0.44, 0.52)[stage]
                pbl.add_sphere_cluster(x, base_y + h * 0.55, 0.02, r, h * 0.45, r * 0.86, rings=4, segs=7, jitter=0.18, seed=19 + idx)
                if stage == 3:
                    pbf = s.prim(n, m_fruit)
                    for fx, fy, fz in ((-0.09, 0.32, 0.13), (0.08, 0.46, 0.11), (0.0, 0.24, -0.11)):
                        pbf.add_sphere_cluster(x + fx, base_y + fy, fz, 0.052, 0.048, 0.052, rings=3, segs=6, jitter=0.05, seed=7)

    return s.export(os.path.join(FARM_DIR, f"crop_cell_{slug}_s{stage}.glb"))


def build_hoe(steel: bool):
    """Bangladeshi kodal (hoe). Origin at hand grip; handle extends along +Z."""
    s = GlbScene()
    name = "tool_steel_hoe" if steel else "tool_hoe"
    m_wood = s.mat("hoe_wood", color=(0.76, 0.58, 0.40, 1.0) if not steel else (0.58, 0.38, 0.24, 1.0),
                   roughness=0.80, base_tex="tex_wood_albedo.png")
    m_metal = s.mat("hoe_metal", color=(0.78, 0.82, 0.88, 1.0) if steel else (0.42, 0.44, 0.47, 1.0),
                    metallic=0.72 if steel else 0.45, roughness=0.30 if steel else 0.58)
    n = s.add_node(name)
    _add_angled_box(s.prim(n, m_wood), 0.0, 0.0, -0.18, 0.0, 0.0, 0.68, 0.036, 0.036)
    # Socket collar + angled wide kodal blade pointing downward (-Y)
    pbm = s.prim(n, m_metal)
    pbm.add_box(0.0, -0.01, 0.66, 0.068, 0.062, 0.068)
    _add_angled_box(pbm, 0.0, -0.02, 0.67, 0.0, -0.26, 0.57, 0.19 if steel else 0.17, 0.016)
    return s.export(os.path.join(TOOLS_DIR, f"{name}.glb"))


def build_watering_can(large: bool):
    """Handheld watering can with arched top handle and forward spout."""
    s = GlbScene()
    name = "tool_large_watering_can" if large else "tool_watering_can"
    sc = 1.22 if large else 1.0
    m_body = s.mat(
        "can_body",
        color=(0.30, 0.62, 0.70, 1.0) if large else (0.28, 0.60, 0.40, 1.0),
        metallic=0.42 if large else 0.28,
        roughness=0.40 if large else 0.48,
        base_tex="tex_tin_albedo.jpg",
    )
    m_rose = s.mat("can_rose", color=(0.86, 0.74, 0.42, 1.0), metallic=0.6, roughness=0.35)
    n = s.add_node(name)
    pb = s.prim(n, m_body)
    # Hangs slightly below the player's grip
    pb.add_cylinder(0.0, -0.26 * sc, 0.04 * sc, 0.105 * sc, 0.095 * sc, 0.21 * sc, segs=8, cap_top=True, cap_bottom=True)
    # Handle arcs up to grip at origin
    _add_angled_box(pb, 0.0, -0.06 * sc, -0.02 * sc, 0.0, 0.02, -0.04 * sc, 0.022, 0.022)
    _add_angled_box(pb, 0.0, 0.02, -0.04 * sc, 0.0, 0.02, 0.10 * sc, 0.024, 0.024)
    _add_angled_box(pb, 0.0, 0.02, 0.10 * sc, 0.0, -0.06 * sc, 0.10 * sc, 0.022, 0.022)
    # Spout forward (+Z)
    _add_angled_box(pb, 0.0, -0.20 * sc, 0.12 * sc, 0.0, -0.04 * sc, 0.34 * sc, 0.028 * sc, 0.028 * sc)
    # Sprinkler rose
    s.prim(n, m_rose).add_box(0.0, -0.03 * sc, 0.36 * sc, 0.072 * sc, 0.072 * sc, 0.028 * sc)
    return s.export(os.path.join(TOOLS_DIR, f"{name}.glb"))


def build_seed_pouch():
    """Woven jute seed pouch held in hand."""
    s = GlbScene()
    m_jute = s.mat("seed_jute", color=(0.82, 0.68, 0.46, 1.0), roughness=0.92, base_tex="tex_straw_albedo.png")
    m_tie = s.mat("seed_tie", color=(0.48, 0.30, 0.16, 1.0), roughness=0.90)
    n = s.add_node("tool_seed_pouch")
    pb = s.prim(n, m_jute)
    pb.add_sphere_cluster(0.0, -0.11, 0.04, 0.11, 0.12, 0.095, rings=5, segs=8, jitter=0.06, seed=2)
    pb.add_cylinder(0.0, -0.01, 0.04, 0.048, 0.068, 0.055, segs=7)
    s.prim(n, m_tie).add_cylinder(0.0, -0.015, 0.04, 0.054, 0.054, 0.018, segs=7)
    return s.export(os.path.join(TOOLS_DIR, "tool_seed_pouch.glb"))


def build_fertilizer_basket():
    """Small woven bamboo compost basket (ঝুড়ি)."""
    s = GlbScene()
    m_bask = s.mat("compost_basket", color=(0.84, 0.72, 0.48, 1.0), roughness=0.88, base_tex="tex_bamboo_albedo.png")
    m_comp = s.mat("compost_mound", color=(0.32, 0.24, 0.16, 1.0), roughness=0.96, base_tex="tex_wet_soil_albedo.jpg")
    n = s.add_node("tool_fertilizer")
    s.prim(n, m_bask).add_cylinder(0.0, -0.12, 0.10, 0.095, 0.155, 0.13, segs=8, cap_top=True, cap_bottom=True)
    s.prim(n, m_comp).add_dome(0.0, 0.0, 0.10, 0.14, 0.06, rings=4, segs=8)
    return s.export(os.path.join(TOOLS_DIR, "tool_fertilizer.glb"))


def build_sickle():
    """Traditional curved Bengali sickle (কাস্তে) for row-by-row harvesting."""
    s = GlbScene()
    m_wood = s.mat("sickle_wood", color=(0.64, 0.44, 0.26, 1.0), roughness=0.82, base_tex="tex_wood_albedo.png")
    m_blade = s.mat("sickle_blade", color=(0.80, 0.84, 0.88, 1.0), metallic=0.78, roughness=0.28)
    n = s.add_node("tool_sickle")
    _add_angled_box(s.prim(n, m_wood), 0.0, 0.0, -0.08, 0.0, 0.0, 0.10, 0.032, 0.032)
    pbb = s.prim(n, m_blade)
    pts = [
        (0.0, 0.0, 0.10),
        (0.02, 0.0, 0.21),
        (0.09, 0.0, 0.30),
        (0.19, 0.0, 0.33),
        (0.28, 0.0, 0.28),
        (0.32, 0.0, 0.19),
    ]
    for i in range(len(pts) - 1):
        t = i / (len(pts) - 1)
        w = 0.034 * (1.0 - 0.55 * t)
        _add_angled_box(pbb, *pts[i], *pts[i + 1], w, 0.010)
    return s.export(os.path.join(TOOLS_DIR, "tool_sickle.glb"))


def build_fishing_rod_seg():
    """1.0m unit tapered bamboo segment along +Y (0..1) for the 3-piece flexing rod."""
    s = GlbScene()
    m_bam = s.mat("rod_bamboo", color=(0.88, 0.78, 0.50, 1.0), roughness=0.72,
                  base_tex="tex_bamboo_albedo.png", normal_tex="tex_bamboo_normal.png")
    m_node = s.mat("rod_node", color=(0.48, 0.36, 0.18, 1.0), roughness=0.80)
    n = s.add_node("fishing_rod_seg")
    s.prim(n, m_bam).add_cylinder(0.0, 0.0, 0.0, 0.017, 0.012, 1.0, segs=6, cap_top=True, cap_bottom=True)
    for y in (0.33, 0.67):
        s.prim(n, m_node).add_cylinder(0.0, y - 0.012, 0.0, 0.019, 0.019, 0.024, segs=6)
    return s.export(os.path.join(TOOLS_DIR, "fishing_rod_seg.glb"))


def build_fishing_bobber():
    """Traditional Bengali red-and-white shola bobber (শোলা ফাতনা)."""
    s = GlbScene()
    m_white = s.mat("bobber_white", color=(0.96, 0.95, 0.92, 1.0), roughness=0.45)
    m_red = s.mat("bobber_red", color=(0.92, 0.20, 0.16, 1.0), roughness=0.35)
    m_tip = s.mat("bobber_tip", color=(0.14, 0.12, 0.10, 1.0), roughness=0.50)
    n = s.add_node("fishing_bobber")
    # Origin sits at the waterline
    s.prim(n, m_white).add_cylinder(0.0, -0.10, 0.0, 0.008, 0.036, 0.11, segs=7, cap_bottom=True)
    s.prim(n, m_red).add_cylinder(0.0, 0.01, 0.0, 0.038, 0.022, 0.09, segs=7, cap_top=True)
    s.prim(n, m_red).add_cylinder(0.0, 0.10, 0.0, 0.011, 0.008, 0.11, segs=6, cap_top=True)
    s.prim(n, m_tip).add_cylinder(0.0, 0.20, 0.0, 0.012, 0.008, 0.03, segs=6, cap_top=True)
    return s.export(os.path.join(TOOLS_DIR, "fishing_bobber.glb"))


def build_fishing_line_seg():
    """1.0m unit slim fishing line cylinder along +Y (0..1)."""
    s = GlbScene()
    m_line = s.mat("fishing_line", color=(0.94, 0.96, 0.98, 0.82), roughness=0.30, alpha_mode="BLEND")
    n = s.add_node("fishing_line_seg")
    s.prim(n, m_line).add_cylinder(0.0, 0.0, 0.0, 0.0045, 0.0045, 1.0, segs=4, cap_top=False, cap_bottom=False)
    return s.export(os.path.join(TOOLS_DIR, "fishing_line_seg.glb"))


def build_fishing_aim_ring():
    """Floating translucent aqua ring showing where the bamboo rod cast will land."""
    s = GlbScene()
    m_ring = s.mat("fishing_aim_ring", color=(0.24, 0.86, 0.82, 0.84), roughness=0.30, alpha_mode="BLEND")
    n = s.add_node("fishing_aim_ring")
    pb = s.prim(n, m_ring)
    segs = 14
    r = 0.36
    y = 0.03
    for i in range(segs):
        a0 = (i / segs) * 2.0 * math.pi
        a1 = ((i + 1) / segs) * 2.0 * math.pi
        _add_angled_box(pb, math.cos(a0) * r, y, math.sin(a0) * r,
                        math.cos(a1) * r, y, math.sin(a1) * r, 0.045, 0.018)
    pb.add_box(0.0, y, 0.0, 0.14, 0.016, 0.032)
    pb.add_box(0.0, y, 0.0, 0.032, 0.016, 0.14)
    return s.export(os.path.join(TOOLS_DIR, "fishing_aim_ring.glb"))


def main():
    os.makedirs(FARM_DIR, exist_ok=True)
    os.makedirs(TOOLS_DIR, exist_ok=True)
    builders = [
        ("subcell_tilled", build_subcell_tilled),
        ("subcell_ridge", build_subcell_ridge),
        ("subcell_reticle", build_subcell_reticle),
    ]
    for slug in ("rice", "potato", "tomato"):
        for stage in range(4):
            builders.append((f"crop_cell_{slug}_s{stage}", lambda sl=slug, st=stage: build_crop_cell(sl, st)))
    builders.extend([
        ("tool_hoe", lambda: build_hoe(False)),
        ("tool_steel_hoe", lambda: build_hoe(True)),
        ("tool_watering_can", lambda: build_watering_can(False)),
        ("tool_large_watering_can", lambda: build_watering_can(True)),
        ("tool_seed_pouch", build_seed_pouch),
        ("tool_fertilizer", build_fertilizer_basket),
        ("tool_sickle", build_sickle),
        ("fishing_rod_seg", build_fishing_rod_seg),
        ("fishing_bobber", build_fishing_bobber),
        ("fishing_line_seg", build_fishing_line_seg),
        ("fishing_aim_ring", build_fishing_aim_ring),
    ])
    total_bytes = 0
    for name, fn in builders:
        res = fn()
        # export() returns (size_bytes, tris) or similar
        path = os.path.join(FARM_DIR if (name.startswith("subcell_") or name.startswith("crop_cell_")) else TOOLS_DIR, f"{name}.glb")
        sz = os.path.getsize(path)
        total_bytes += sz
        print(f"OK {name}.glb ({sz} bytes, meta={res})")
    print(f"Generated {len(builders)} GLBs, total {total_bytes} bytes")


if __name__ == "__main__":
    main()
