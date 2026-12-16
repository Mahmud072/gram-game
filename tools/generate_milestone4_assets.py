#!/usr/bin/env python3
"""
Milestone 4 deterministic starter villager NPC, village dressing, boat & night-light asset generator
for Amar Gram (আমার গ্রাম).

Reuses GlbScene helpers from generate_starter_assets.py without regenerating or modifying any of the
50 existing Milestone 1-3 GLB files. Outputs 13 clearly labeled starter/placeholder binary glTF 2.0
(.glb) models (Y-up, meters) ready for zero-code drop-in replacement:
  Characters (5, articulated pelvis/torso/head/arm_left/arm_right/leg_left/leg_right, facing +Z):
    - characters/npc_tea_keeper.glb     (Karim Chacha — rolled-sleeve tunic, gamcha, lungi)
    - characters/npc_shopkeeper.glb     (Rahim Mia — crisp panjabi, white tupi, dark lungi)
    - characters/npc_farmer.glb         (Malek Bhai — woven conical mathal hat, earthy shirt, gamcha)
    - characters/npc_villager_elder.glb (Shamsul Kaku — cream panjabi, grey hair & beard, olive lungi)
    - characters/npc_villager_woman.glb (Amina Khala — warm terracotta & gold draped saree, hair bun)
  Props, Boats & Night Lights (8):
    - environment/dingi_boat.glb        (traditional curved wooden Bengali dingi boat + bamboo oar)
    - environment/haystack.glb          (conical golden rice-straw khorer gada + bamboo center pole)
    - environment/clay_pots.glb         (terracotta matir kolshi pitcher cluster)
    - environment/tube_well.glb         (green cast-iron rural hand pump nolkup on brick apron)
    - environment/wooden_bench.glb      (rustic slatted village seating bench)
    - environment/market_baskets.glb    (woven produce baskets jhuri & burlap rice sacks bosta)
    - environment/lantern_post.glb      (bamboo hanging hariken lantern post with emissive glass)
    - environment/window_glow.glb       (centered slim warm-amber emissive window accent, faces +Z)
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

CHAR_DIR = os.path.join(MOD_DIR, "characters")
ENV_DIR = os.path.join(MOD_DIR, "environment")


def set_emissive(scene: GlbScene, mat_idx: int, rgb: tuple) -> None:
    scene.materials[mat_idx]["emissiveFactor"] = [float(rgb[0]), float(rgb[1]), float(rgb[2])]


def generate_milestone4_textures() -> None:
    """Generates 2 compact procedural PBR albedo tiles for golden straw/weave and terracotta clay."""
    sz = 128

    # 1. Woven golden rice-straw albedo (haystacks, mathal hat, produce baskets)
    straw = bytearray(sz * sz * 3)
    for y in range(sz):
        v = y / sz
        for x in range(sz):
            u = x / sz
            n = fbm_tile(u, v, 4, 4, seed=411)
            fibers = math.sin((u * 46.0 + n * 5.0) * math.pi) * 0.5 + 0.5
            cross = math.sin((v * 24.0 - n * 3.0) * math.pi) * 0.5 + 0.5
            t = 0.45 * n + 0.38 * fibers + 0.17 * cross
            r = clamp_u8(168 + t * 58)
            g = clamp_u8(134 + t * 48)
            b = clamp_u8(62 + t * 28)
            i = (y * sz + x) * 3
            straw[i], straw[i + 1], straw[i + 2] = r, g, b
    write_png_rgb(os.path.join(TEX_DIR, "tex_straw_albedo.png"), sz, sz, bytes(straw))

    # 2. Warm matte terracotta clay albedo (matir kolshi pitchers)
    clay = bytearray(sz * sz * 3)
    for y in range(sz):
        v = y / sz
        for x in range(sz):
            u = x / sz
            n = fbm_tile(u, v, 3, 3, seed=427)
            ring = math.sin(v * 34.0 * math.pi) * 0.5 + 0.5
            t = 0.78 * n + 0.22 * ring
            r = clamp_u8(152 + t * 46)
            g = clamp_u8(78 + t * 30)
            b = clamp_u8(48 + t * 20)
            i = (y * sz + x) * 3
            clay[i], clay[i + 1], clay[i + 2] = r, g, b
    write_png_rgb(os.path.join(TEX_DIR, "tex_terracotta_albedo.png"), sz, sz, bytes(clay))


def _build_male_npc(
    filename: str,
    skin_color,
    hair_color,
    shirt_color,
    lungi_color,
    accent_color=None,
    has_gamcha: bool = False,
    has_tupi: bool = False,
    has_mathal: bool = False,
    has_beard: bool = False,
    height_scale: float = 1.0,
) -> tuple:
    """Articulated rural Bangladeshi villager matching CharacterAnimator's exact limb hierarchy."""
    s = GlbScene()
    m_skin = s.mat("skin", color=skin_color, roughness=0.74)
    m_hair = s.mat("hair", color=hair_color, roughness=0.86)
    m_shirt = s.mat("npc_shirt", color=shirt_color, roughness=0.88)
    m_lungi = s.mat("npc_lungi", color=lungi_color, roughness=0.88)
    m_sandal = s.mat("sandal", color=(0.25, 0.19, 0.14, 1.0), roughness=0.86)
    m_accent = s.mat("npc_accent", color=accent_color or (0.76, 0.28, 0.18, 1.0), roughness=0.88)
    m_straw = s.mat("mathal_straw", color=(0.98, 0.94, 0.84, 1.0), roughness=0.90, base_tex="tex_straw_albedo.png")

    root = s.add_node("npc_root")
    pelvis = s.add_node("pelvis", (0.0, 0.90 * height_scale, 0.0), parent=root)
    torso = s.add_node("torso", (0.0, 0.06, 0.0), parent=pelvis)
    head = s.add_node("head", (0.0, 0.56, 0.0), parent=torso)
    arm_l = s.add_node("arm_left", (-0.24, 0.46, 0.0), parent=torso)
    arm_r = s.add_node("arm_right", (0.24, 0.46, 0.0), parent=torso)
    leg_l = s.add_node("leg_left", (-0.105, -0.02, 0.0), parent=pelvis)
    leg_r = s.add_node("leg_right", (0.105, -0.02, 0.0), parent=pelvis)

    # Waist / lungi wrap
    s.prim(pelvis, m_lungi).add_box(0.0, 0.0, 0.0, 0.34, 0.17, 0.22)
    # Torso (panjabi / cotton shirt)
    s.prim(torso, m_shirt).add_box(0.0, 0.25, 0.0, 0.38, 0.50, 0.22)
    s.prim(torso, m_shirt).add_box(0.0, -0.03, 0.0, 0.37, 0.19, 0.23)
    if has_gamcha:
        s.prim(torso, m_accent).add_box(0.12, 0.31, 0.0, 0.10, 0.43, 0.248)

    # Neck, head & hair
    s.prim(head, m_skin).add_cylinder(0.0, -0.05, 0.0, 0.055, 0.052, 0.10, segs=8)
    s.prim(head, m_skin).add_sphere_cluster(0.0, 0.12, 0.0, 0.105, 0.125, 0.115, rings=6, segs=10, jitter=0.0)
    s.prim(head, m_hair).add_sphere_cluster(0.0, 0.165, -0.015, 0.108, 0.088, 0.116, rings=5, segs=10, jitter=0.015)

    if has_beard:
        s.prim(head, m_hair).add_box(0.0, 0.03, 0.072, 0.13, 0.11, 0.085)

    if has_tupi:
        m_tupi = s.mat("tupi", color=(0.94, 0.93, 0.89, 1.0), roughness=0.84)
        s.prim(head, m_tupi).add_cylinder(0.0, 0.185, 0.0, 0.108, 0.102, 0.082, segs=10)

    if has_mathal:
        # Traditional broad conical woven bamboo farmer sun hat
        s.prim(head, m_straw).add_cylinder(0.0, 0.195, 0.0, 0.295, 0.035, 0.17, segs=12, cap_bottom=True)
        m_band = s.mat("hat_band", color=(0.40, 0.28, 0.16, 1.0), roughness=0.88)
        s.prim(head, m_band).add_cylinder(0.0, 0.185, 0.0, 0.125, 0.120, 0.035, segs=10)

    # Arms
    for arm in (arm_l, arm_r):
        s.prim(arm, m_shirt).add_cylinder(0.0, -0.32, 0.0, 0.048, 0.056, 0.34, segs=7)
        s.prim(arm, m_skin).add_cylinder(0.0, -0.58, 0.0, 0.038, 0.046, 0.27, segs=7)
        s.prim(arm, m_skin).add_box(0.0, -0.61, 0.01, 0.065, 0.085, 0.075)

    # Legs
    leg_len = 0.68 * height_scale
    for leg in (leg_l, leg_r):
        s.prim(leg, m_lungi).add_cylinder(0.0, -leg_len, 0.0, 0.064, 0.080, leg_len, segs=8)
        s.prim(leg, m_skin).add_cylinder(0.0, -0.84 * height_scale, 0.0, 0.045, 0.054, 0.18, segs=7)
        s.prim(leg, m_sandal).add_box(0.0, -0.855 * height_scale, 0.045, 0.095, 0.05, 0.22)

    return s.export(os.path.join(CHAR_DIR, filename))


def build_npc_woman() -> tuple:
    """Articulated village homemaker in a traditional warm terracotta & gold-bordered tant saree."""
    s = GlbScene()
    m_skin = s.mat("skin", color=(0.59, 0.42, 0.31, 1.0), roughness=0.72)
    m_hair = s.mat("hair", color=(0.09, 0.08, 0.08, 1.0), roughness=0.84)
    m_saree = s.mat("npc_saree", color=(0.76, 0.30, 0.20, 1.0), roughness=0.86)
    m_border = s.mat("npc_saree_border", color=(0.88, 0.68, 0.24, 1.0), roughness=0.80)
    m_blouse = s.mat("npc_blouse", color=(0.86, 0.72, 0.38, 1.0), roughness=0.86)
    m_sandal = s.mat("sandal", color=(0.28, 0.20, 0.15, 1.0), roughness=0.85)

    root = s.add_node("npc_root")
    pelvis = s.add_node("pelvis", (0.0, 0.86, 0.0), parent=root)
    torso = s.add_node("torso", (0.0, 0.06, 0.0), parent=pelvis)
    head = s.add_node("head", (0.0, 0.52, 0.0), parent=torso)
    arm_l = s.add_node("arm_left", (-0.21, 0.42, 0.0), parent=torso)
    arm_r = s.add_node("arm_right", (0.21, 0.42, 0.0), parent=torso)
    leg_l = s.add_node("leg_left", (-0.09, -0.02, 0.0), parent=pelvis)
    leg_r = s.add_node("leg_right", (0.09, -0.02, 0.0), parent=pelvis)

    # Draped saree skirt attached cleanly to pelvis (subtle taper)
    s.prim(pelvis, m_saree).add_cylinder(0.0, -0.78, 0.0, 0.245, 0.175, 0.84, segs=12, cap_bottom=True)
    s.prim(pelvis, m_border).add_cylinder(0.0, -0.785, 0.0, 0.252, 0.245, 0.075, segs=12)

    # Torso (blouse + diagonal achol drape over left shoulder)
    s.prim(torso, m_blouse).add_box(0.0, 0.24, 0.0, 0.32, 0.44, 0.19)
    s.prim(torso, m_saree).add_box(-0.04, 0.21, 0.015, 0.26, 0.46, 0.215, yaw=0.22)
    s.prim(torso, m_border).add_box(-0.10, 0.25, 0.02, 0.065, 0.47, 0.228, yaw=0.22)

    # Neck, head, hair & traditional back bun (khopa)
    s.prim(head, m_skin).add_cylinder(0.0, -0.04, 0.0, 0.048, 0.046, 0.09, segs=8)
    s.prim(head, m_skin).add_sphere_cluster(0.0, 0.11, 0.0, 0.098, 0.118, 0.108, rings=6, segs=10, jitter=0.0)
    s.prim(head, m_hair).add_sphere_cluster(0.0, 0.145, -0.02, 0.104, 0.095, 0.112, rings=5, segs=10, jitter=0.01)
    s.prim(head, m_hair).add_sphere_cluster(0.0, 0.08, -0.115, 0.068, 0.062, 0.062, rings=5, segs=8, jitter=0.01)

    for arm in (arm_l, arm_r):
        s.prim(arm, m_blouse).add_cylinder(0.0, -0.20, 0.0, 0.044, 0.050, 0.22, segs=7)
        s.prim(arm, m_skin).add_cylinder(0.0, -0.52, 0.0, 0.034, 0.042, 0.33, segs=7)
        s.prim(arm, m_skin).add_box(0.0, -0.55, 0.01, 0.058, 0.078, 0.068)

    for leg in (leg_l, leg_r):
        s.prim(leg, m_skin).add_cylinder(0.0, -0.80, 0.0, 0.038, 0.046, 0.16, segs=6)
        s.prim(leg, m_sandal).add_box(0.0, -0.815, 0.04, 0.082, 0.042, 0.19)

    return s.export(os.path.join(CHAR_DIR, "npc_villager_woman.glb"))


def build_dingi_boat() -> tuple:
    """Traditional slim curved wooden Bangladeshi dingi nouka (~3.6m long along Z, y=0 at waterline)."""
    s = GlbScene()
    m_hull = s.mat("boat_wood", color=(0.44, 0.30, 0.20, 1.0), roughness=0.84, base_tex="tex_wood_albedo.png", double_sided=True)
    m_tar = s.mat("boat_tar", color=(0.18, 0.15, 0.13, 1.0), roughness=0.72, double_sided=True)
    m_seat = s.mat("boat_plank", color=(0.74, 0.58, 0.40, 1.0), roughness=0.86, base_tex="tex_wood_albedo.png")
    m_bam = s.mat("bamboo", roughness=0.80, base_tex="tex_bamboo_albedo.png")

    n = s.add_node("dingi_boat")
    pb_h = s.prim(n, m_hull)
    pb_t = s.prim(n, m_tar)
    pb_s = s.prim(n, m_seat)

    # Cross-section stations from stern (z=-1.8) to prow (z=+1.8): (z, half_width, keel_y, gunwale_y)
    stations = [
        (-1.80, 0.02, 0.34, 0.40),
        (-1.35, 0.24, 0.02, 0.34),
        (-0.75, 0.46, -0.14, 0.28),
        (0.00, 0.54, -0.17, 0.25),
        (0.75, 0.46, -0.14, 0.28),
        (1.35, 0.24, 0.02, 0.34),
        (1.80, 0.02, 0.34, 0.40),
    ]
    for i in range(len(stations) - 1):
        z0, w0, k0, g0 = stations[i]
        z1, w1, k1, g1 = stations[i + 1]
        m0_y = (k0 + g0) * 0.45
        m1_y = (k1 + g1) * 0.45
        mw0 = w0 * 0.72
        mw1 = w1 * 0.72
        u0, u1 = i * 0.5, (i + 1) * 0.5
        # Tarred lower hull (both sides)
        pb_t.add_quad((0, k0, z0), (mw0, m0_y, z0), (mw1, m1_y, z1), (0, k1, z1), (u0, 0), (u0, 0.5), (u1, 0.5), (u1, 0))
        pb_t.add_quad((0, k0, z0), (0, k1, z1), (-mw1, m1_y, z1), (-mw0, m0_y, z0), (u0, 0), (u1, 0), (u1, 0.5), (u0, 0.5))
        # Upper wooden plank strakes
        pb_h.add_quad((mw0, m0_y, z0), (w0, g0, z0), (w1, g1, z1), (mw1, m1_y, z1), (u0, 0.5), (u0, 1.0), (u1, 1.0), (u1, 0.5))
        pb_h.add_quad((-mw0, m0_y, z0), (-mw1, m1_y, z1), (-w1, g1, z1), (-w0, g0, z0), (u0, 0.5), (u1, 0.5), (u1, 1.0), (u0, 1.0))

    # Flat inner floorboard & 3 wooden thwart benches
    pb_s.add_box(0.0, -0.05, 0.0, 0.56, 0.04, 1.85, uv_scale=1.0)
    for tz, tw, ty in ((-0.82, 0.78, 0.21), (0.0, 0.96, 0.19), (0.82, 0.78, 0.21)):
        pb_s.add_box(0.0, ty, tz, tw, 0.045, 0.22, uv_scale=0.8)

    # Resting wooden oar / bamboo pole tucked diagonally across seats
    s.prim(n, m_bam).add_box(0.18, 0.255, 0.10, 0.045, 0.045, 2.25, yaw=0.06)
    pb_s.add_box(0.24, 0.255, 1.18, 0.13, 0.025, 0.36, yaw=0.06)

    return s.export(os.path.join(ENV_DIR, "dingi_boat.glb"))


def build_haystack() -> tuple:
    """Conical stacked golden rice-straw mound (khorer gada, ~2.3m tall) around a bamboo pole."""
    s = GlbScene()
    m_straw = s.mat("straw", color=(0.98, 0.92, 0.78, 1.0), roughness=0.94, base_tex="tex_straw_albedo.png")
    m_straw_dark = s.mat("straw_base", color=(0.76, 0.66, 0.48, 1.0), roughness=0.96, base_tex="tex_straw_albedo.png")
    m_bam = s.mat("bamboo", roughness=0.82, base_tex="tex_bamboo_albedo.png")

    n = s.add_node("haystack")
    # Slightly weathered base skirt
    s.prim(n, m_straw_dark).add_cylinder(0.0, 0.0, 0.0, 1.05, 1.14, 0.52, segs=12)
    # Layered golden straw tiers
    pb = s.prim(n, m_straw)
    pb.add_cylinder(0.0, 0.48, 0.0, 1.16, 0.96, 0.56, segs=12)
    pb.add_cylinder(0.0, 0.98, 0.0, 0.98, 0.62, 0.56, segs=12)
    pb.add_cylinder(0.0, 1.48, 0.0, 0.64, 0.12, 0.58, segs=12)
    # Central bamboo pole poking out the crown
    s.prim(n, m_bam).add_cylinder(0.0, 0.0, 0.0, 0.055, 0.042, 2.38, segs=6)

    return s.export(os.path.join(ENV_DIR, "haystack.glb"))


def build_clay_pots() -> tuple:
    """Cluster of 2 traditional terracotta water pitchers (matir kolshi) resting on the ground."""
    s = GlbScene()
    m_clay = s.mat("terracotta", color=(0.98, 0.88, 0.80, 1.0), roughness=0.86, base_tex="tex_terracotta_albedo.png")
    m_rim = s.mat("terracotta_dark", color=(0.68, 0.42, 0.30, 1.0), roughness=0.88, base_tex="tex_terracotta_albedo.png")

    n = s.add_node("clay_pots")
    for ox, oz, sc in ((-0.18, 0.0, 1.0), (0.20, 0.12, 0.78)):
        s.prim(n, m_clay).add_sphere_cluster(ox, 0.21 * sc, oz, 0.22 * sc, 0.21 * sc, 0.22 * sc, rings=6, segs=10, jitter=0.0)
        s.prim(n, m_clay).add_cylinder(ox, 0.37 * sc, oz, 0.09 * sc, 0.115 * sc, 0.10 * sc, segs=10, cap_top=True)
        s.prim(n, m_rim).add_cylinder(ox, 0.45 * sc, oz, 0.125 * sc, 0.120 * sc, 0.03 * sc, segs=10)

    return s.export(os.path.join(ENV_DIR, "clay_pots.glb"))


def build_tube_well() -> tuple:
    """Iconic rural Bangladeshi cast-iron green hand pump (nolkup) on a concrete/brick apron."""
    s = GlbScene()
    m_conc = s.mat("apron_concrete", color=(0.86, 0.85, 0.81, 1.0), roughness=0.90, base_tex="tex_concrete_albedo.jpg")
    m_brick = s.mat("apron_brick", roughness=0.90, base_tex="tex_brick_albedo.jpg")
    m_iron = s.mat("pump_green", color=(0.14, 0.42, 0.28, 1.0), metallic=0.36, roughness=0.52)
    m_dark = s.mat("pump_iron", color=(0.20, 0.22, 0.22, 1.0), metallic=0.42, roughness=0.54)

    n = s.add_node("tube_well")
    # Brick-rimmed concrete base pad + slight drainage channel
    s.prim(n, m_brick).add_box(0.0, 0.06, 0.0, 1.12, 0.12, 1.12, uv_scale=1.2)
    s.prim(n, m_conc).add_box(0.0, 0.10, 0.0, 0.96, 0.08, 0.96, uv_scale=1.0)
    # Vertical pump pedestal & cylinder body
    s.prim(n, m_iron).add_cylinder(0.0, 0.14, -0.06, 0.14, 0.08, 0.26, segs=8)
    s.prim(n, m_iron).add_cylinder(0.0, 0.40, -0.06, 0.072, 0.078, 0.56, segs=10)
    s.prim(n, m_iron).add_cylinder(0.0, 0.96, -0.06, 0.095, 0.082, 0.14, segs=10)
    # Forward-facing water spout (+Z)
    s.prim(n, m_iron).add_box(0.0, 0.84, 0.12, 0.075, 0.075, 0.28)
    # Overhead pivot & angled cast-iron lever handle (-Z)
    s.prim(n, m_dark).add_cylinder(0.0, 1.08, -0.06, 0.018, 0.018, 0.16, segs=6)
    s.prim(n, m_dark).add_box(0.0, 1.04, -0.34, 0.042, 0.048, 0.56)
    s.prim(n, m_iron).add_box(0.0, 0.98, -0.60, 0.062, 0.068, 0.10)

    return s.export(os.path.join(ENV_DIR, "tube_well.glb"))


def build_wooden_bench() -> tuple:
    """Rustic slatted wooden rural bench (~1.6m wide, seat height 0.44m, facing +Z)."""
    s = GlbScene()
    m_wood = s.mat("bench_wood", color=(0.76, 0.62, 0.46, 1.0), roughness=0.86, base_tex="tex_wood_albedo.png")
    m_leg = s.mat("bench_leg", color=(0.56, 0.44, 0.32, 1.0), roughness=0.88, base_tex="tex_wood_albedo.png")

    n = s.add_node("wooden_bench")
    pb_w = s.prim(n, m_wood)
    pb_l = s.prim(n, m_leg)
    # Two slatted seat planks
    pb_w.add_box(0.0, 0.44, -0.10, 1.60, 0.055, 0.17, uv_scale=1.0)
    pb_w.add_box(0.0, 0.44, 0.10, 1.60, 0.055, 0.17, uv_scale=1.0)
    # Simple backrest plank
    pb_w.add_box(0.0, 0.78, -0.20, 1.58, 0.16, 0.045, uv_scale=1.0)
    # Legs, cross-bar & back uprights
    for lx in (-0.64, 0.64):
        pb_l.add_box(lx, 0.22, 0.14, 0.08, 0.44, 0.08)
        pb_l.add_box(lx, 0.44, -0.18, 0.08, 0.88, 0.08)
        pb_l.add_box(lx, 0.18, -0.02, 0.06, 0.06, 0.32)
    pb_l.add_box(0.0, 0.18, -0.02, 1.24, 0.06, 0.06)

    return s.export(os.path.join(ENV_DIR, "wooden_bench.glb"))


def build_market_baskets() -> tuple:
    """Cluster of woven bamboo produce baskets (jhuri) and stacked burlap rice sacks (bosta)."""
    s = GlbScene()
    m_weave = s.mat("basket_weave", color=(0.90, 0.78, 0.56, 1.0), roughness=0.90, base_tex="tex_straw_albedo.png")
    m_burlap = s.mat("burlap_sack", color=(0.74, 0.64, 0.48, 1.0), roughness=0.94, base_tex="tex_straw_albedo.png")
    m_produce_g = s.mat("produce_green", color=(0.30, 0.56, 0.24, 1.0), roughness=0.84)
    m_produce_r = s.mat("produce_red", color=(0.76, 0.26, 0.20, 1.0), roughness=0.78)
    m_produce_y = s.mat("produce_rice", color=(0.90, 0.82, 0.58, 1.0), roughness=0.90)

    n = s.add_node("market_baskets")
    # Upright plump burlap sack
    s.prim(n, m_burlap).add_cylinder(-0.28, 0.0, -0.14, 0.22, 0.17, 0.58, segs=9)
    s.prim(n, m_burlap).add_box(-0.28, 0.60, -0.14, 0.18, 0.08, 0.10)
    # Second leaning/resting sack
    s.prim(n, m_burlap).add_box(-0.02, 0.14, -0.26, 0.46, 0.26, 0.30, yaw=0.28)
    # Two open woven produce baskets with colorful mounds
    for bx, bz, prod_mat in ((0.22, 0.12, m_produce_r), (-0.18, 0.24, m_produce_g), (0.34, -0.18, m_produce_y)):
        s.prim(n, m_weave).add_cylinder(bx, 0.0, bz, 0.16, 0.23, 0.20, segs=10)
        s.prim(n, prod_mat).add_dome(bx, 0.17, bz, 0.20, 0.11, rings=4, segs=10)

    return s.export(os.path.join(ENV_DIR, "market_baskets.glb"))


def build_lantern_post() -> tuple:
    """Weathered bamboo pole (~2.68m tall) with angled arm, tin rain hood & glowing hariken lantern."""
    s = GlbScene()
    m_bam = s.mat("bamboo", roughness=0.82, base_tex="tex_bamboo_albedo.png")
    m_iron = s.mat("lantern_metal", color=(0.20, 0.18, 0.16, 1.0), metallic=0.45, roughness=0.56)
    m_hood = s.mat("lantern_tin", color=(0.48, 0.44, 0.40, 1.0), metallic=0.35, roughness=0.58)
    m_glass = s.mat("lantern_glass", color=(0.86, 0.78, 0.64, 1.0), roughness=0.35)
    set_emissive(s, m_glass, (0.0, 0.0, 0.0))

    n = s.add_node("lantern_post")
    pb_b = s.prim(n, m_bam)
    # Small brick/stone collar at base
    s.prim(n, m_hood).add_cylinder(0.0, 0.0, 0.0, 0.14, 0.10, 0.16, segs=8)
    # Main vertical bamboo post + cross-arm pointing +Z
    pb_b.add_cylinder(0.0, 0.0, 0.0, 0.055, 0.042, 2.68, segs=7)
    pb_b.add_box(0.0, 2.54, 0.28, 0.06, 0.06, 0.62)
    pb_b.add_box(0.0, 2.34, 0.16, 0.045, 0.045, 0.36)
    # Hanging rod, tin hood, metal cap/base & warm glass lantern globe at (0, 2.24, 0.54)
    s.prim(n, m_iron).add_cylinder(0.0, 2.40, 0.54, 0.012, 0.012, 0.14, segs=6)
    s.prim(n, m_hood).add_cylinder(0.0, 2.34, 0.54, 0.18, 0.03, 0.08, segs=10, cap_bottom=True)
    s.prim(n, m_glass).add_sphere_cluster(0.0, 2.22, 0.54, 0.095, 0.115, 0.095, rings=6, segs=10, jitter=0.0)
    s.prim(n, m_iron).add_cylinder(0.0, 2.08, 0.54, 0.105, 0.095, 0.05, segs=10)

    return s.export(os.path.join(ENV_DIR, "lantern_post.glb"))


def build_window_glow() -> tuple:
    """Thin warm-amber emissive window glow pane (0.90 x 0.85m, centered at origin, facing +Z)."""
    s = GlbScene()
    m_glow = s.mat("window_glow", color=(1.0, 0.78, 0.34, 0.90), roughness=0.40, double_sided=True, alpha_mode="BLEND")
    set_emissive(s, m_glow, (1.0, 0.72, 0.24))
    n = s.add_node("window_glow")
    hw, hh = 0.45, 0.425
    s.prim(n, m_glow).add_quad(
        (-hw, -hh, 0.0), (hw, -hh, 0.0), (hw, hh, 0.0), (-hw, hh, 0.0),
        (0, 0), (1, 0), (1, 1), (0, 1),
        n=(0.0, 0.0, 1.0),
    )
    return s.export(os.path.join(ENV_DIR, "window_glow.glb"))


def validate_all_glbs() -> None:
    count = 0
    total_bytes = 0
    missing_uris = []
    for root_dir, _, files in os.walk(MOD_DIR):
        for fn in sorted(files):
            if not fn.endswith(".glb"):
                continue
            path = os.path.join(root_dir, fn)
            data = open(path, "rb").read()
            assert data[:4] == b"glTF", f"Invalid GLB magic: {path}"
            version, length = struct.unpack_from("<II", data, 4)
            assert version == 2 and length == len(data), f"Corrupt GLB header: {path}"
            json_len, json_type = struct.unpack_from("<II", data, 12)
            assert json_type == 0x4E4F534A, f"Missing JSON chunk: {path}"
            gltf = json.loads(data[20:20 + json_len].decode("utf-8"))
            for img in gltf.get("images", []):
                uri = img.get("uri")
                if uri:
                    cand = os.path.join(TEX_DIR, uri)
                    if not os.path.isfile(cand):
                        missing_uris.append((path, uri))
            count += 1
            total_bytes += len(data)
    assert not missing_uris, f"Missing external textures: {missing_uris}"
    print(f"Validated {count} GLB files ({total_bytes / 1024.0:.1f} KB total, 0 missing textures).")


def main() -> None:
    os.makedirs(CHAR_DIR, exist_ok=True)
    os.makedirs(ENV_DIR, exist_ok=True)
    generate_milestone4_textures()

    outputs = [
        (
            "characters/npc_tea_keeper.glb",
            _build_male_npc(
                "npc_tea_keeper.glb",
                skin_color=(0.54, 0.37, 0.27, 1.0),
                hair_color=(0.14, 0.13, 0.12, 1.0),
                shirt_color=(0.76, 0.82, 0.84, 1.0),
                lungi_color=(0.22, 0.36, 0.30, 1.0),
                accent_color=(0.82, 0.34, 0.18, 1.0),
                has_gamcha=True,
                height_scale=0.99,
            ),
        ),
        (
            "characters/npc_shopkeeper.glb",
            _build_male_npc(
                "npc_shopkeeper.glb",
                skin_color=(0.58, 0.41, 0.30, 1.0),
                hair_color=(0.16, 0.15, 0.14, 1.0),
                shirt_color=(0.92, 0.90, 0.84, 1.0),
                lungi_color=(0.24, 0.26, 0.38, 1.0),
                has_tupi=True,
                height_scale=1.01,
            ),
        ),
        (
            "characters/npc_farmer.glb",
            _build_male_npc(
                "npc_farmer.glb",
                skin_color=(0.50, 0.34, 0.24, 1.0),
                hair_color=(0.10, 0.09, 0.09, 1.0),
                shirt_color=(0.36, 0.50, 0.32, 1.0),
                lungi_color=(0.34, 0.26, 0.22, 1.0),
                accent_color=(0.78, 0.22, 0.18, 1.0),
                has_gamcha=True,
                has_mathal=True,
                height_scale=1.00,
            ),
        ),
        (
            "characters/npc_villager_elder.glb",
            _build_male_npc(
                "npc_villager_elder.glb",
                skin_color=(0.56, 0.40, 0.30, 1.0),
                hair_color=(0.78, 0.78, 0.76, 1.0),
                shirt_color=(0.88, 0.83, 0.72, 1.0),
                lungi_color=(0.30, 0.36, 0.28, 1.0),
                has_beard=True,
                height_scale=0.97,
            ),
        ),
        ("characters/npc_villager_woman.glb", build_npc_woman()),
        ("environment/dingi_boat.glb", build_dingi_boat()),
        ("environment/haystack.glb", build_haystack()),
        ("environment/clay_pots.glb", build_clay_pots()),
        ("environment/tube_well.glb", build_tube_well()),
        ("environment/wooden_bench.glb", build_wooden_bench()),
        ("environment/market_baskets.glb", build_market_baskets()),
        ("environment/lantern_post.glb", build_lantern_post()),
        ("environment/window_glow.glb", build_window_glow()),
    ]
    for rel, res in outputs:
        tris, nbytes = res
        print(f"  + {rel}: {tris} tris, {nbytes / 1024.0:.1f} KB")
    validate_all_glbs()


if __name__ == "__main__":
    main()
