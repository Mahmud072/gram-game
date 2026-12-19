#!/usr/bin/env python3
"""
Milestone 8 Step 9 higher-detail procedural 3D asset generator for Amar Gram (আমার গ্রাম).

Generates 4 new binary glTF 2.0 (.glb) assets (all outward-wound, 0 inverted triangles):
  1. models/structures/mela_ferris_wheel.glb : Nagordola village fair Ferris wheel with
     `wheel_rotor` child node rotating around Z axis, 12 spoked colorful gondolas, A-frame steel
     support legs, central hub, and `mela_bulb_glow` emissive fairy lights (init [0,0,0]).
  2. models/structures/mela_stall_bunting.glb : Traditional rural mela stall with striped red/gold
     canopy, timber counter, sweet jars/clay pots, pennant bunting flags, and `mela_bulb_glow`
     emissive bulbs (init [0,0,0]).
  3. models/animals/pet_dog.glb : Friendly deshi village dog with warm tan-gold coat, white chest,
     collar + brass bell, floppy ears, articulated `head` and `tail` child nodes.
  4. models/animals/pet_cat.glb : Cozy ginger-cream village cat with white paws, collar,
     pointed ears, articulated `head` and `tail` child nodes.
"""

from __future__ import annotations

import math
import os
import sys

SCRIPT_DIR = os.path.dirname(os.path.abspath(__file__))
if SCRIPT_DIR not in sys.path:
    sys.path.insert(0, SCRIPT_DIR)

from generate_starter_assets import MOD_DIR, GlbScene, v_norm  # noqa: E402
from generate_milestone8_step6_assets import _add_angled_cyl, _add_tube_path, _set_emissive  # noqa: E402

STRUCT_DIR = os.path.join(MOD_DIR, "structures")
ANIMALS_DIR = os.path.join(MOD_DIR, "animals")


def _add_torus_z(pb, cx, cy, cz, major_r, minor_r, maj_segs=28, min_segs=10):
    """Adds a torus lying in the XY plane (around Z axis) with guaranteed outward CCW winding."""
    pts = []
    for i in range(maj_segs + 1):
        a = (2.0 * math.pi * i) / maj_segs
        pts.append((cx + math.cos(a) * major_r, cy + math.sin(a) * major_r, cz))
    _add_tube_path(pb, pts, minor_r, segs=min_segs, cap_ends=False)


def _add_uv_sphere(pb, cx, cy, cz, rx, ry, rz, rings=10, segs=14):
    """Adds an outward-wound ellipsoid centered at (cx, cy, cz)."""
    grid = []
    for r in range(rings + 1):
        phi = math.pi * r / rings
        sp, cp = math.sin(phi), math.cos(phi)
        row = []
        for s in range(segs):
            th = 2.0 * math.pi * s / segs
            ct, st = math.cos(th), math.sin(th)
            px = cx + rx * sp * ct
            py = cy + ry * cp
            pz = cz + rz * sp * st
            nx, ny, nz = v_norm((sp * ct / max(rx, 1e-4), cp / max(ry, 1e-4), sp * st / max(rz, 1e-4)))
            row.append(((px, py, pz), (nx, ny, nz), (s / segs, r / rings)))
        grid.append(row)
    for r in range(rings):
        for s in range(segs):
            ns = (s + 1) % segs
            p0, n0, uv0 = grid[r][s]
            p1, n1, uv1 = grid[r][ns]
            p2, n2, uv2 = grid[r + 1][ns]
            p3, n3, uv3 = grid[r + 1][s]
            avg = v_norm((n0[0] + n1[0] + n2[0] + n3[0], n0[1] + n1[1] + n2[1] + n3[1], n0[2] + n1[2] + n2[2] + n3[2]))
            if r == 0:
                e1 = (p2[0] - p0[0], p2[1] - p0[1], p2[2] - p0[2])
                e2 = (p3[0] - p0[0], p3[1] - p0[1], p3[2] - p0[2])
                cn = (e1[1]*e2[2]-e1[2]*e2[1], e1[2]*e2[0]-e1[0]*e2[2], e1[0]*e2[1]-e1[1]*e2[0])
                if cn[0]*avg[0]+cn[1]*avg[1]+cn[2]*avg[2] < 0:
                    pb.add_tri(p0, p3, p2, uv0=uv0, uv1=uv3, uv2=uv2, n=avg)
                else:
                    pb.add_tri(p0, p2, p3, uv0=uv0, uv1=uv2, uv2=uv3, n=avg)
            elif r == rings - 1:
                e1 = (p1[0] - p0[0], p1[1] - p0[1], p1[2] - p0[2])
                e2 = (p3[0] - p0[0], p3[1] - p0[1], p3[2] - p0[2])
                cn = (e1[1]*e2[2]-e1[2]*e2[1], e1[2]*e2[0]-e1[0]*e2[2], e1[0]*e2[1]-e1[1]*e2[0])
                if cn[0]*avg[0]+cn[1]*avg[1]+cn[2]*avg[2] < 0:
                    pb.add_tri(p0, p3, p1, uv0=uv0, uv1=uv3, uv2=uv1, n=avg)
                else:
                    pb.add_tri(p0, p1, p3, uv0=uv0, uv1=uv1, uv2=uv3, n=avg)
            else:
                e1 = (p1[0] - p0[0], p1[1] - p0[1], p1[2] - p0[2])
                e2 = (p2[0] - p0[0], p2[1] - p0[1], p2[2] - p0[2])
                cn = (e1[1]*e2[2]-e1[2]*e2[1], e1[2]*e2[0]-e1[0]*e2[2], e1[0]*e2[1]-e1[1]*e2[0])
                if cn[0]*avg[0]+cn[1]*avg[1]+cn[2]*avg[2] < 0:
                    pb.add_quad(p0, p3, p2, p1, uv0=uv0, uv1=uv3, uv2=uv2, uv3=uv1, n=avg)
                else:
                    pb.add_quad(p0, p1, p2, p3, uv0=uv0, uv1=uv1, uv2=uv2, uv3=uv3, n=avg)


def build_ferris_wheel(out_path: str) -> None:
    """Nagordola village fair Ferris wheel with `wheel_rotor` child node pivoting at (0, 4.9, 0)."""
    scene = GlbScene()
    m_steel = scene.mat("wheel_steel", color=(0.18, 0.24, 0.34, 1.0), metallic=0.72, roughness=0.42)
    m_red = scene.mat("wheel_red", color=(0.78, 0.16, 0.14, 1.0), metallic=0.25, roughness=0.48)
    m_gold = scene.mat("wheel_gold", color=(0.88, 0.66, 0.16, 1.0), metallic=0.38, roughness=0.42)
    m_teal = scene.mat("wheel_teal", color=(0.12, 0.56, 0.54, 1.0), metallic=0.20, roughness=0.50)
    m_wood = scene.mat("wheel_wood", color=(0.44, 0.29, 0.16, 1.0), metallic=0.0, roughness=0.84)
    m_bulb = scene.mat("mela_bulb_glow", color=(1.0, 0.90, 0.62, 1.0), metallic=0.0, roughness=0.24)
    _set_emissive(scene, m_bulb, (0.0, 0.0, 0.0))

    HUB_Y = 4.9
    R_OUTER = 3.65
    R_INNER = 2.65
    HALF_W = 0.72

    n_base = scene.add_node("ferris_base")
    pb_base_wood = scene.prim(n_base, m_wood)
    pb_base_steel = scene.prim(n_base, m_steel)
    pb_base_red = scene.prim(n_base, m_red)
    pb_base_gold = scene.prim(n_base, m_gold)
    pb_base_bulb = scene.prim(n_base, m_bulb)

    # Raised wooden boarding platform & trim rails
    pb_base_wood.add_box(0.0, 0.12, 0.0, 4.6, 0.24, 3.0)
    pb_base_red.add_box(0.0, 0.25, 0.0, 4.68, 0.06, 3.08)
    # 4 A-frame steel legs flanking Z sides + horizontal braces
    for side in (-1.0, 1.0):
        lz = side * 1.18
        for foot_x in (-1.95, 1.95):
            _add_angled_cyl(pb_base_steel, (foot_x, 0.22, lz), (0.0, HUB_Y, lz), 0.10, 0.08, segs=10, cap=True)
            pb_base_gold.add_box(foot_x, 0.30, lz, 0.36, 0.16, 0.36)
        _add_angled_cyl(pb_base_red, (-1.15, 2.1, lz), (1.15, 2.1, lz), 0.06, 0.06, segs=8, cap=True)
        _add_angled_cyl(pb_base_gold, (-0.58, 3.55, lz), (0.58, 3.55, lz), 0.05, 0.05, segs=8, cap=True)
        # Hub bearing housing
        _add_uv_sphere(pb_base_gold, 0.0, HUB_Y, lz, 0.22, 0.22, 0.16, rings=8, segs=12)
        # Platform corner fairy bulbs
        for bx in (-2.0, -0.7, 0.7, 2.0):
            _add_uv_sphere(pb_base_bulb, bx, 0.42, side * 1.42, 0.06, 0.06, 0.06, rings=6, segs=8)

    # Central horizontal axle
    _add_angled_cyl(pb_base_steel, (0.0, HUB_Y, -1.32), (0.0, HUB_Y, 1.32), 0.11, 0.11, segs=12, cap=True)

    # Rotating child node pivoted at the hub (0, HUB_Y, 0)
    n_rotor = scene.add_node("wheel_rotor", translation=(0.0, HUB_Y, 0.0), parent=n_base)
    pb_r_steel = scene.prim(n_rotor, m_steel)
    pb_r_red = scene.prim(n_rotor, m_red)
    pb_r_gold = scene.prim(n_rotor, m_gold)
    pb_r_teal = scene.prim(n_rotor, m_teal)
    pb_r_bulb = scene.prim(n_rotor, m_bulb)

    # Twin outer & inner rim rings
    for side in (-1.0, 1.0):
        z = side * HALF_W
        _add_torus_z(pb_r_red, 0.0, 0.0, z, R_OUTER, 0.065, maj_segs=28, min_segs=8)
        _add_torus_z(pb_r_gold, 0.0, 0.0, z, R_INNER, 0.048, maj_segs=24, min_segs=8)

    # Center medallion star hub
    _add_angled_cyl(pb_r_gold, (0.0, 0.0, -0.82), (0.0, 0.0, 0.82), 0.34, 0.34, segs=14, cap=True)

    # 12 spokes + colorful festival gondolas + emissive rim bulbs
    num_gondolas = 12
    gondola_mats = [pb_r_red, pb_r_gold, pb_r_teal]
    for i in range(num_gondolas):
        ang = (2.0 * math.pi * i) / num_gondolas
        ca, sa = math.cos(ang), math.sin(ang)
        gx, gy = ca * R_OUTER, sa * R_OUTER
        for side in (-1.0, 1.0):
            z = side * HALF_W
            _add_angled_cyl(pb_r_steel, (0.0, 0.0, z), (gx, gy, z), 0.032, 0.028, segs=6, cap=False)
            # Bulb at every spoke outer rim intersection
            _add_uv_sphere(pb_r_bulb, gx, gy, z + side * 0.09, 0.075, 0.075, 0.075, rings=6, segs=8)
        # Crossbar axle holding gondola
        _add_angled_cyl(pb_r_steel, (gx, gy, -HALF_W), (gx, gy, HALF_W), 0.032, 0.032, segs=6, cap=False)
        # Gondola cab (alternating festival colors)
        gm = gondola_mats[i % 3]
        gm.add_box(gx, gy - 0.14, 0.0, 0.72, 0.36, 0.86)
        pb_r_gold.add_box(gx, gy + 0.06, 0.0, 0.78, 0.06, 0.92)
        pb_r_steel.add_box(gx, gy + 0.36, 0.0, 0.76, 0.05, 0.90)
        for sx in (-0.32, 0.32):
            for sz in (-0.38, 0.38):
                _add_angled_cyl(pb_r_steel, (gx + sx, gy + 0.04, sz), (gx + sx, gy + 0.36, sz), 0.02, 0.02, segs=5, cap=False)

    os.makedirs(STRUCT_DIR, exist_ok=True)
    scene.export(out_path)


def build_stall_bunting(out_path: str) -> None:
    """Traditional Bangladeshi village mela stall with striped canopy, sweets counter, and fairy bulbs."""
    scene = GlbScene()
    m_wood = scene.mat("stall_wood", color=(0.45, 0.29, 0.16, 1.0), metallic=0.0, roughness=0.84)
    m_red = scene.mat("stall_red", color=(0.80, 0.16, 0.14, 1.0), metallic=0.0, roughness=0.72)
    m_cream = scene.mat("stall_cream", color=(0.96, 0.90, 0.76, 1.0), metallic=0.0, roughness=0.78)
    m_gold = scene.mat("stall_gold", color=(0.92, 0.68, 0.16, 1.0), metallic=0.18, roughness=0.52)
    m_clay = scene.mat("stall_clay", color=(0.68, 0.36, 0.20, 1.0), metallic=0.0, roughness=0.78)
    m_teal = scene.mat("stall_teal", color=(0.14, 0.52, 0.50, 1.0), metallic=0.0, roughness=0.70)
    m_bulb = scene.mat("mela_bulb_glow", color=(1.0, 0.90, 0.62, 1.0), metallic=0.0, roughness=0.24)
    _set_emissive(scene, m_bulb, (0.0, 0.0, 0.0))

    n = scene.add_node("mela_stall_root")
    pb_w = scene.prim(n, m_wood)
    pb_r = scene.prim(n, m_red)
    pb_c = scene.prim(n, m_cream)
    pb_g = scene.prim(n, m_gold)
    pb_cl = scene.prim(n, m_clay)
    pb_t = scene.prim(n, m_teal)
    pb_b = scene.prim(n, m_bulb)

    # 4 corner bamboo/timber posts
    for sx in (-1.45, 1.45):
        for sz in (-0.85, 0.85):
            h = 2.55 if sz < 0 else 2.28
            _add_angled_cyl(pb_w, (sx, 0.0, sz), (sx, h, sz), 0.065, 0.055, segs=8, cap=True)

    # Front counter & skirt banner
    pb_w.add_box(0.0, 0.48, 0.72, 2.95, 0.96, 0.62)
    pb_r.add_box(0.0, 0.46, 1.04, 2.86, 0.64, 0.05)
    pb_g.add_box(0.0, 0.98, 0.72, 3.08, 0.07, 0.74)

    # Back shelf
    pb_w.add_box(0.0, 1.12, -0.78, 2.85, 0.08, 0.32)
    pb_t.add_box(0.0, 0.78, -0.84, 2.88, 1.48, 0.05)

    # Striped canopy roof (8 alternating red/cream panels)
    stripes = 8
    total_w = 3.40
    sw = total_w / stripes
    for i in range(stripes):
        cx = -total_w * 0.5 + sw * (i + 0.5)
        pm = pb_r if i % 2 == 0 else pb_c
        pm.add_sloped_roof_slab(cx - sw * 0.5, cx + sw * 0.5, 1.15, 2.18, -1.10, 2.66, thickness=0.06)
        # Scalloped front valance tab
        pm.add_box(cx, 2.08, 1.14, sw * 0.96, 0.22, 0.04)

    # Colorful clay sweet jars & toy drums on counter
    for idx, jx in enumerate((-1.05, -0.58, -0.10, 0.42, 0.95)):
        jm = [pb_cl, pb_g, pb_t][idx % 3]
        _add_uv_sphere(jm, jx, 1.14, 0.68, 0.14, 0.16, 0.14, rings=7, segs=10)
        _add_angled_cyl(pb_c, (jx, 1.28, 0.68), (jx, 1.33, 0.68), 0.08, 0.09, segs=8, cap=True)

    # Draped bunting string + triangular pennants + emissive fairy bulbs across front edge
    bunting_pts = []
    segs = 12
    for i in range(segs + 1):
        u = i / segs
        bx = -1.62 + u * 3.24
        by = 1.96 - math.sin(u * math.pi) * 0.22
        bunting_pts.append((bx, by, 1.18))
    _add_tube_path(pb_w, bunting_pts, 0.014, segs=6, cap_ends=False)
    for i in range(1, segs):
        bx, by, bz = bunting_pts[i]
        fm = [pb_r, pb_g, pb_t, pb_c][i % 4]
        fm.add_tri((bx - 0.11, by, bz), (bx, by - 0.22, bz), (bx + 0.11, by, bz), n=(0.0, 0.0, 1.0))
        fm.add_tri((bx + 0.11, by, bz), (bx, by - 0.22, bz), (bx - 0.11, by, bz), n=(0.0, 0.0, -1.0))
        if i % 2 == 1:
            _add_uv_sphere(pb_b, bx, by + 0.05, bz + 0.03, 0.055, 0.055, 0.055, rings=6, segs=8)

    os.makedirs(STRUCT_DIR, exist_ok=True)
    scene.export(out_path)


def build_pet_dog(out_path: str) -> None:
    """Friendly rural Bangladeshi deshi dog with articulated `head` and `tail` child nodes."""
    scene = GlbScene()
    m_coat = scene.mat("dog_coat", color=(0.76, 0.52, 0.26, 1.0), metallic=0.0, roughness=0.84)
    m_cream = scene.mat("dog_cream", color=(0.94, 0.87, 0.72, 1.0), metallic=0.0, roughness=0.88)
    m_dark = scene.mat("dog_dark", color=(0.14, 0.11, 0.10, 1.0), metallic=0.0, roughness=0.55)
    m_collar = scene.mat("dog_collar", color=(0.78, 0.16, 0.14, 1.0), metallic=0.1, roughness=0.55)
    m_bell = scene.mat("dog_bell", color=(0.92, 0.72, 0.18, 1.0), metallic=0.82, roughness=0.30)

    n_body = scene.add_node("dog_root")
    pb_c = scene.prim(n_body, m_coat)
    pb_cr = scene.prim(n_body, m_cream)
    pb_col = scene.prim(n_body, m_collar)
    pb_b = scene.prim(n_body, m_bell)

    # Torso & white chest blaze (facing +Z)
    _add_uv_sphere(pb_c, 0.0, 0.42, -0.02, 0.16, 0.15, 0.30, rings=10, segs=14)
    _add_uv_sphere(pb_cr, 0.0, 0.39, 0.16, 0.11, 0.12, 0.14, rings=8, segs=12)
    # 4 legs with cream paws
    for sx in (-0.10, 0.10):
        for sz in (-0.19, 0.17):
            _add_angled_cyl(pb_c, (sx, 0.06, sz), (sx, 0.36, sz), 0.044, 0.056, segs=8, cap=True)
            _add_uv_sphere(pb_cr, sx, 0.045, sz + 0.025, 0.048, 0.042, 0.062, rings=6, segs=8)
    # Red collar & brass bell
    _add_angled_cyl(pb_col, (0.0, 0.49, 0.19), (0.0, 0.56, 0.24), 0.115, 0.105, segs=12, cap=True)
    _add_uv_sphere(pb_b, 0.0, 0.43, 0.29, 0.032, 0.032, 0.032, rings=6, segs=8)

    # Head child node
    n_head = scene.add_node("head", translation=(0.0, 0.56, 0.24), parent=n_body)
    pb_hc = scene.prim(n_head, m_coat)
    pb_hcr = scene.prim(n_head, m_cream)
    pb_hd = scene.prim(n_head, m_dark)

    _add_uv_sphere(pb_hc, 0.0, 0.05, 0.05, 0.125, 0.118, 0.135, rings=10, segs=14)
    # Snout & nose
    _add_uv_sphere(pb_hcr, 0.0, 0.01, 0.16, 0.068, 0.052, 0.095, rings=8, segs=10)
    _add_uv_sphere(pb_hd, 0.0, 0.03, 0.245, 0.028, 0.022, 0.024, rings=6, segs=8)
    # Eyes & floppy ears
    for sx in (-1.0, 1.0):
        _add_uv_sphere(pb_hd, sx * 0.058, 0.088, 0.155, 0.019, 0.019, 0.015, rings=6, segs=8)
        _add_uv_sphere(pb_hc, sx * 0.118, 0.035, 0.02, 0.036, 0.088, 0.058, rings=6, segs=8)

    # Wagging tail child node
    n_tail = scene.add_node("tail", translation=(0.0, 0.48, -0.28), parent=n_body)
    pb_t = scene.prim(n_tail, m_coat)
    pb_tcr = scene.prim(n_tail, m_cream)
    tail_pts = [(0.0, 0.0, 0.0), (0.0, 0.08, -0.10), (0.0, 0.20, -0.16), (0.0, 0.28, -0.12)]
    _add_tube_path(pb_t, tail_pts, 0.032, segs=8, cap_ends=True)
    _add_uv_sphere(pb_tcr, 0.0, 0.29, -0.11, 0.036, 0.036, 0.036, rings=6, segs=8)

    os.makedirs(ANIMALS_DIR, exist_ok=True)
    scene.export(out_path)


def build_pet_cat(out_path: str) -> None:
    """Cozy ginger-and-cream Bangladeshi village cat with articulated `head` and `tail` child nodes."""
    scene = GlbScene()
    m_ginger = scene.mat("cat_ginger", color=(0.86, 0.50, 0.20, 1.0), metallic=0.0, roughness=0.82)
    m_cream = scene.mat("cat_cream", color=(0.97, 0.92, 0.84, 1.0), metallic=0.0, roughness=0.86)
    m_dark = scene.mat("cat_dark", color=(0.12, 0.16, 0.12, 1.0), metallic=0.0, roughness=0.45)
    m_collar = scene.mat("cat_collar", color=(0.14, 0.56, 0.54, 1.0), metallic=0.1, roughness=0.52)
    m_bell = scene.mat("cat_bell", color=(0.94, 0.76, 0.20, 1.0), metallic=0.82, roughness=0.28)

    n_body = scene.add_node("cat_root")
    pb_g = scene.prim(n_body, m_ginger)
    pb_cr = scene.prim(n_body, m_cream)
    pb_col = scene.prim(n_body, m_collar)
    pb_b = scene.prim(n_body, m_bell)

    # Compact sleek torso + cream belly patch
    _add_uv_sphere(pb_g, 0.0, 0.30, 0.0, 0.118, 0.108, 0.23, rings=10, segs=14)
    _add_uv_sphere(pb_cr, 0.0, 0.25, 0.04, 0.088, 0.068, 0.16, rings=8, segs=10)
    # 4 dainty legs with white socks
    for sx in (-0.072, 0.072):
        for sz in (-0.145, 0.135):
            _add_angled_cyl(pb_g, (sx, 0.055, sz), (sx, 0.25, sz), 0.032, 0.040, segs=8, cap=True)
            _add_uv_sphere(pb_cr, sx, 0.036, sz + 0.018, 0.036, 0.032, 0.046, rings=6, segs=8)
    # Teal collar & golden bell
    _add_angled_cyl(pb_col, (0.0, 0.35, 0.145), (0.0, 0.40, 0.185), 0.088, 0.080, segs=12, cap=True)
    _add_uv_sphere(pb_b, 0.0, 0.31, 0.225, 0.025, 0.025, 0.025, rings=6, segs=8)

    # Head child node
    n_head = scene.add_node("head", translation=(0.0, 0.42, 0.18), parent=n_body)
    pb_hg = scene.prim(n_head, m_ginger)
    pb_hcr = scene.prim(n_head, m_cream)
    pb_hd = scene.prim(n_head, m_dark)

    _add_uv_sphere(pb_hg, 0.0, 0.04, 0.03, 0.108, 0.098, 0.102, rings=10, segs=14)
    _add_uv_sphere(pb_hcr, 0.0, 0.005, 0.108, 0.058, 0.042, 0.045, rings=6, segs=10)
    _add_uv_sphere(pb_hd, 0.0, 0.022, 0.148, 0.018, 0.014, 0.014, rings=6, segs=8)
    # Eyes & pointed triangular ears
    for sx in (-1.0, 1.0):
        _add_uv_sphere(pb_hd, sx * 0.048, 0.062, 0.118, 0.018, 0.020, 0.012, rings=6, segs=8)
        _add_angled_cyl(pb_hg, (sx * 0.068, 0.10, 0.02), (sx * 0.088, 0.20, 0.02), 0.038, 0.006, segs=6, cap=True)

    # Curled tail child node
    n_tail = scene.add_node("tail", translation=(0.0, 0.34, -0.21), parent=n_body)
    pb_t = scene.prim(n_tail, m_ginger)
    pb_tcr = scene.prim(n_tail, m_cream)
    tail_pts = [(0.0, 0.0, 0.0), (0.0, 0.12, -0.09), (0.0, 0.26, -0.11), (0.0, 0.36, -0.04)]
    _add_tube_path(pb_t, tail_pts, 0.026, segs=8, cap_ends=True)
    _add_uv_sphere(pb_tcr, 0.0, 0.37, -0.03, 0.030, 0.030, 0.030, rings=6, segs=8)

    os.makedirs(ANIMALS_DIR, exist_ok=True)
    scene.export(out_path)


def main() -> None:
    targets = [
        (os.path.join(STRUCT_DIR, "mela_ferris_wheel.glb"), build_ferris_wheel),
        (os.path.join(STRUCT_DIR, "mela_stall_bunting.glb"), build_stall_bunting),
        (os.path.join(ANIMALS_DIR, "pet_dog.glb"), build_pet_dog),
        (os.path.join(ANIMALS_DIR, "pet_cat.glb"), build_pet_cat),
    ]
    for path, fn in targets:
        fn(path)
        print(f"Generated {path} ({os.path.getsize(path)/1024.0:.1f} KB)")


if __name__ == "__main__":
    main()
