#!/usr/bin/env python3
"""
Milestone 8 Step 7 higher-detail procedural 3D traffic vehicle generator for Amar Gram (আমার গ্রাম).

Generates 3 binary glTF 2.0 (.glb) meshes (~2,200-3,800 tris each, facing +Z forward) into
app/src/main/assets/models/vehicles/, reusing existing 512px PBR textures where appropriate,
with:
  - Separate spinning wheel child nodes translated to each wheel axle center
  - `traffic_body_paint` material for clean per-instance tinting in TrafficRenderer
  - `traffic_headlight` material initialized with emissiveFactor=[0,0,0] for runtime night glow
  - Guaranteed outward CCW triangle winding (0 inverted triangles)

Outputs:
  - models/vehicles/traffic_rickshaw.glb  : colorful Bangladeshi cycle rickshaw (3 wheels)
  - models/vehicles/traffic_easybike.glb  : electric 3-wheeler easy-bike / auto (3 wheels)
  - models/vehicles/traffic_bicycle.glb   : classic double-bar rural commuter bicycle (2 wheels)
"""

from __future__ import annotations

import json
import math
import os
import struct
import sys

SCRIPT_DIR = os.path.dirname(os.path.abspath(__file__))
if SCRIPT_DIR not in sys.path:
    sys.path.insert(0, SCRIPT_DIR)

from generate_starter_assets import MOD_DIR, GlbScene, v_norm  # noqa: E402
from generate_milestone8_step6_assets import (  # noqa: E402
    _add_angled_cyl,
    _add_beveled_box,
    _add_quad_out,
    _add_tilted_box_x,
    _add_tube_path,
    _set_emissive,
)

VEH_DIR = os.path.join(MOD_DIR, "vehicles")


def _add_torus_x(pb, major_r, minor_r, seg_u=20, seg_v=7, x_scale=0.88):
    """Adds a closed tire/rim torus centered at (0,0,0) with axle along X and outward CCW winding."""
    grid = []
    for iu in range(seg_u + 1):
        u = (iu / seg_u) * 2.0 * math.pi
        cu, su = math.cos(u), math.sin(u)
        ring = []
        for iv in range(seg_v + 1):
            v = (iv / seg_v) * 2.0 * math.pi
            cv, sv = math.cos(v), math.sin(v)
            r = major_r + minor_r * cv
            px = minor_r * sv * x_scale
            py = r * cu
            pz = r * su
            n = v_norm((sv / x_scale, cv * cu, cv * su))
            ring.append(pb.add_vert((px, py, pz), n, (iu / seg_u * 4.0, iv / seg_v)))
        grid.append(ring)
    for iu in range(seg_u):
        for iv in range(seg_v):
            a = grid[iu][iv]
            b = grid[iu + 1][iv]
            c = grid[iu + 1][iv + 1]
            d = grid[iu][iv + 1]
            # Verify (b-a) x (c-a) aligns with outward normal:
            pb.idx.extend((a, b, c, a, c, d))


def _add_arc_strip_x(pb, cx, cy, cz, radius, width, thickness, a0, a1, segs=12):
    """Adds a solid curved mudguard/canopy strip in the YZ plane centered at (cx, cy, cz)."""
    hw = width * 0.5
    ht = thickness * 0.5
    r_in = radius - ht
    r_out = radius + ht
    for i in range(segs):
        t0 = i / segs
        t1 = (i + 1) / segs
        ang0 = a0 + (a1 - a0) * t0
        ang1 = a0 + (a1 - a0) * t1
        c0, s0 = math.cos(ang0), math.sin(ang0)
        c1, s1 = math.cos(ang1), math.sin(ang1)
        # Note: angle 0 is +Y (top), positive angle moves toward +Z (front)
        ol0 = (cx - hw, cy + r_out * c0, cz + r_out * s0)
        or0 = (cx + hw, cy + r_out * c0, cz + r_out * s0)
        or1 = (cx + hw, cy + r_out * c1, cz + r_out * s1)
        ol1 = (cx - hw, cy + r_out * c1, cz + r_out * s1)

        il0 = (cx - hw, cy + r_in * c0, cz + r_in * s0)
        ir0 = (cx + hw, cy + r_in * c0, cz + r_in * s0)
        ir1 = (cx + hw, cy + r_in * c1, cz + r_in * s1)
        il1 = (cx - hw, cy + r_in * c1, cz + r_in * s1)

        am = 0.5 * (ang0 + ang1)
        n_out = (0.0, math.cos(am), math.sin(am))
        n_in = (0.0, -math.cos(am), -math.sin(am))
        uvs = ((0.0, t0), (1.0, t0), (1.0, t1), (0.0, t1))

        _add_quad_out(pb, ol0, or0, or1, ol1, uvs=uvs, expected_n=n_out)
        _add_quad_out(pb, ir0, il0, il1, ir1, uvs=uvs, expected_n=n_in)
        _add_quad_out(pb, il0, ol0, ol1, il1, uvs=uvs, expected_n=(-1.0, 0.0, 0.0))
        _add_quad_out(pb, or0, ir0, ir1, or1, uvs=uvs, expected_n=(1.0, 0.0, 0.0))
        if i == 0:
            n_start = (0.0, math.sin(ang0), -math.cos(ang0))
            _add_quad_out(pb, il0, ir0, or0, ol0, expected_n=n_start)
        if i == segs - 1:
            n_end = (0.0, -math.sin(ang1), math.cos(ang1))
            _add_quad_out(pb, ir1, il1, ol1, or1, expected_n=n_end)


def _add_wheel_node(
    s: GlbScene,
    parent: int,
    name: str,
    pos: tuple[float, float, float],
    outer_r: float,
    tire_r: float,
    x_scale: float,
    m_rubber: int,
    m_rim: int,
    m_hub: int,
    seg_u: int = 16,
    seg_v: int = 6,
    rim_u: int = 14,
    rim_v: int = 4,
    spokes: int = 8,
    spoke_r: float = 0.0045,
    hub_half_w: float = 0.036,
    hub_r: float = 0.022,
    add_brake_drum: bool = False,
) -> int:
    node = s.add_node(name, translation=pos, parent=parent)
    pb_rub = s.prim(node, m_rubber)
    pb_rim = s.prim(node, m_rim)
    pb_hub = s.prim(node, m_hub)

    tire_major = outer_r - tire_r
    _add_torus_x(pb_rub, tire_major, tire_r, seg_u=seg_u, seg_v=seg_v, x_scale=x_scale)
    rim_r = tire_r * 0.48
    rim_major = tire_major - tire_r * 0.72
    _add_torus_x(pb_rim, rim_major, rim_r, seg_u=rim_u, seg_v=rim_v, x_scale=x_scale * 0.85)
    _add_angled_cyl(pb_hub, (-hub_half_w, 0.0, 0.0), (hub_half_w, 0.0, 0.0), hub_r, hub_r, segs=8)
    _add_angled_cyl(pb_rim, (-hub_half_w - 0.012, 0.0, 0.0), (hub_half_w + 0.012, 0.0, 0.0), 0.008, 0.008, segs=6)

    if add_brake_drum:
        _add_angled_cyl(pb_hub, (-hub_half_w * 0.65, 0.0, 0.0), (hub_half_w * 0.65, 0.0, 0.0), rim_major * 0.46, rim_major * 0.46, segs=10)

    flange_x = hub_half_w * 0.62
    for i in range(spokes):
        a = (i / spokes) * 2.0 * math.pi
        side = -1.0 if (i % 2 == 0) else 1.0
        a_rim = a + side * 0.14
        p0 = (side * flange_x, hub_r * 0.85 * math.cos(a), hub_r * 0.85 * math.sin(a))
        p1 = (0.0, rim_major * math.cos(a_rim), rim_major * math.sin(a_rim))
        _add_angled_cyl(pb_rim, p0, p1, spoke_r, spoke_r, segs=4, cap=False)
    return node


def _common_mats(s: GlbScene, paint_rgb: tuple[float, float, float]):
    m = {
        "paint": s.mat(
            "traffic_body_paint",
            color=(*paint_rgb, 1.0),
            metallic=0.28,
            roughness=0.34,
        ),
        "chassis": s.mat("traffic_chassis", color=(0.10, 0.11, 0.13, 1.0), metallic=0.45, roughness=0.52),
        "chrome": s.mat("traffic_chrome", color=(0.84, 0.86, 0.89, 1.0), metallic=0.88, roughness=0.20),
        "rubber": s.mat("traffic_rubber", color=(0.06, 0.06, 0.07, 1.0), metallic=0.0, roughness=0.90),
        "seat": s.mat("traffic_seat", color=(0.18, 0.07, 0.07, 1.0), metallic=0.0, roughness=0.72),
        "brass": s.mat("traffic_brass", color=(0.88, 0.70, 0.24, 1.0), metallic=0.85, roughness=0.26),
        "yellow": s.mat("traffic_accent_yellow", color=(0.94, 0.76, 0.14, 1.0), metallic=0.08, roughness=0.42),
        "red": s.mat("traffic_accent_red", color=(0.82, 0.12, 0.14, 1.0), metallic=0.10, roughness=0.38),
        "teal": s.mat("traffic_accent_teal", color=(0.08, 0.56, 0.52, 1.0), metallic=0.08, roughness=0.44),
        "cream": s.mat("traffic_accent_cream", color=(0.94, 0.91, 0.82, 1.0), metallic=0.0, roughness=0.55),
        "wood": s.mat(
            "traffic_wood",
            color=(0.48, 0.30, 0.16, 1.0),
            roughness=0.78,
            base_tex="tex_wood_albedo.jpg",
            normal_tex="tex_wood_normal.png",
            normal_scale=0.45,
        ),
        "headlight": s.mat("traffic_headlight", color=(0.98, 0.96, 0.86, 1.0), metallic=0.05, roughness=0.16),
    }
    _set_emissive(s, m["headlight"], (0.0, 0.0, 0.0))
    return m


def _add_round_headlamp(pb_chrome, pb_lens, cx, cy, cz, r=0.048, depth=0.062):
    _add_angled_cyl(pb_chrome, (cx, cy, cz - depth), (cx, cy, cz), r * 0.72, r, segs=10)
    _add_angled_cyl(pb_lens, (cx, cy, cz - 0.005), (cx, cy, cz + 0.012), r * 0.88, r * 0.82, segs=10)


def build_traffic_rickshaw() -> GlbScene:
    """Colorful Bangladeshi 3-wheel cycle rickshaw facing +Z."""
    s = GlbScene()
    m = _common_mats(s, paint_rgb=(0.74, 0.11, 0.16))
    root = s.add_node("rickshaw_root")

    # 3 spinning wheels
    _add_wheel_node(s, root, "wheel_front", (0.0, 0.34, 0.88), 0.34, 0.026, 0.86,
                    m["rubber"], m["chrome"], m["chassis"], seg_u=16, seg_v=6, rim_u=14, rim_v=4, spokes=8)
    _add_wheel_node(s, root, "wheel_rl", (-0.46, 0.35, -0.58), 0.35, 0.028, 0.86,
                    m["rubber"], m["chrome"], m["chassis"], seg_u=16, seg_v=6, rim_u=14, rim_v=4, spokes=8)
    _add_wheel_node(s, root, "wheel_rr", (0.46, 0.35, -0.58), 0.35, 0.028, 0.86,
                    m["rubber"], m["chrome"], m["chassis"], seg_u=16, seg_v=6, rim_u=14, rim_v=4, spokes=8)

    pb_p = s.prim(root, m["paint"])
    pb_c = s.prim(root, m["chassis"])
    pb_ch = s.prim(root, m["chrome"])
    pb_rub = s.prim(root, m["rubber"])
    pb_seat = s.prim(root, m["seat"])
    pb_br = s.prim(root, m["brass"])
    pb_y = s.prim(root, m["yellow"])
    pb_r = s.prim(root, m["red"])
    pb_t = s.prim(root, m["teal"])
    pb_cr = s.prim(root, m["cream"])
    pb_w = s.prim(root, m["wood"])
    pb_hl = s.prim(root, m["headlight"])

    # Rear axle & leaf springs
    _add_angled_cyl(pb_c, (-0.45, 0.35, -0.58), (0.45, 0.35, -0.58), 0.018, 0.018, segs=8)
    for sx in (-0.31, 0.31):
        _add_tube_path(pb_c, [(sx, 0.44, -0.86), (sx, 0.36, -0.58), (sx, 0.44, -0.28)], 0.016, segs=6, cap_ends=True)

    # Rear mudguards + side wheel splash guards
    for sx in (-0.46, 0.46):
        _add_arc_strip_x(pb_p, sx, 0.35, -0.58, 0.378, 0.072, 0.010, -1.15, 1.05, segs=10)
        _add_arc_strip_x(pb_y, sx, 0.35, -0.58, 0.386, 0.018, 0.006, -1.05, 0.95, segs=8)

    # Passenger wooden deck, footrest & chassis underframe
    _add_beveled_box(pb_w, 0.0, 0.46, -0.52, 0.72, 0.045, 0.88, bevel=0.01)
    pb_w.add_box(0.0, 0.43, -0.02, 0.64, 0.032, 0.28)
    for sx in (-0.28, 0.28):
        _add_angled_cyl(pb_c, (sx, 0.44, -0.92), (sx, 0.41, 0.14), 0.015, 0.015, segs=6)
        _add_angled_cyl(pb_c, (sx, 0.41, 0.14), (0.0, 0.30, 0.24), 0.016, 0.016, segs=6)
        _add_angled_cyl(pb_c, (sx, 0.44, -0.10), (0.0, 0.72, 0.24), 0.014, 0.014, segs=6)

    # Passenger body box (painted side skirts, rear wall, vivid Bangladeshi art-panel stripes)
    pb_p.add_box(0.0, 0.62, -0.76, 0.78, 0.28, 0.42)
    pb_p.add_box(0.0, 0.90, -0.96, 0.82, 0.42, 0.055)
    # Colorful rickshaw-art rear panel layers
    pb_cr.add_box(0.0, 0.78, -0.992, 0.74, 0.46, 0.014)
    pb_t.add_box(0.0, 0.78, -1.002, 0.66, 0.36, 0.010)
    pb_y.add_box(0.0, 0.84, -1.010, 0.50, 0.14, 0.008)
    pb_r.add_box(0.0, 0.70, -1.010, 0.44, 0.11, 0.008)
    pb_y.add_box(0.0, 0.78, -1.015, 0.18, 0.18, 0.008)
    # Twin rear red reflectors
    for sx in (-0.30, 0.30):
        pb_r.add_box(sx, 0.50, -0.99, 0.075, 0.045, 0.022)

    # Side arm panels with painted trim & chrome grab rails
    for sx in (-1.0, 1.0):
        wx = sx * 0.39
        pb_p.add_box(wx, 0.79, -0.58, 0.042, 0.30, 0.76)
        pb_y.add_box(wx + sx * 0.023, 0.79, -0.58, 0.010, 0.08, 0.68)
        pb_t.add_box(wx + sx * 0.023, 0.69, -0.58, 0.010, 0.055, 0.64)
        pb_seat.add_box(wx, 0.96, -0.58, 0.075, 0.052, 0.72)
        _add_tube_path(pb_ch, [(wx, 0.98, -0.24), (wx, 0.88, -0.10), (wx * 0.82, 0.46, 0.05)], 0.010, segs=6)

    # Plush passenger cushion & tilted backrest
    _add_beveled_box(pb_seat, 0.0, 0.79, -0.68, 0.72, 0.11, 0.48, bevel=0.02)
    _add_tilted_box_x(pb_seat, 0.0, 1.02, -0.89, 0.72, 0.44, 0.095, pitch_rad=0.18)
    # Decorative backrest stripes
    for ix in (-0.20, 0.0, 0.20):
        _add_tilted_box_x(pb_y, ix, 1.02, -0.84, 0.032, 0.38, 0.014, pitch_rad=0.18)

    # Iconic folding ribbed canopy hood (4 curved ribs + arched fabric roof + colorful scalloped valance)
    piv_y, piv_z = 0.96, -0.64
    rib_specs = [
        (-0.82, 0.56, m["paint"]),
        (-0.34, 0.64, m["teal"]),
        (0.18, 0.68, m["paint"]),
        (0.68, 0.66, m["red"]),
    ]
    for ang, rad, _ in rib_specs:
        ty = piv_y + rad * math.cos(ang)
        tz = piv_z + rad * math.sin(ang)
        pts = [
            (-0.42, piv_y, piv_z),
            (-0.44, piv_y + 0.55 * (ty - piv_y), piv_z + 0.55 * (tz - piv_z)),
            (-0.38, ty, tz),
            (0.0, ty + 0.045, tz),
            (0.38, ty, tz),
            (0.44, piv_y + 0.55 * (ty - piv_y), piv_z + 0.55 * (tz - piv_z)),
            (0.42, piv_y, piv_z),
        ]
        _add_tube_path(pb_ch, pts, 0.0085, segs=5)

    # Canopy top segmented panels connecting adjacent ribs
    for ri in range(len(rib_specs) - 1):
        a0, r0, mat_idx = rib_specs[ri]
        a1, r1, _ = rib_specs[ri + 1]
        pb_can = s.prim(root, mat_idx)
        y0, z0 = piv_y + r0 * math.cos(a0), piv_z + r0 * math.sin(a0)
        y1, z1 = piv_y + r1 * math.cos(a1), piv_z + r1 * math.sin(a1)
        # 4 width strips across the gentle arched roof crown
        xs = (-0.43, -0.22, 0.0, 0.22, 0.43)
        dy = (0.0, 0.032, 0.048, 0.032, 0.0)
        for xi in range(len(xs) - 1):
            p0 = (xs[xi], y0 + dy[xi], z0)
            p1 = (xs[xi + 1], y0 + dy[xi + 1], z0)
            p2 = (xs[xi + 1], y1 + dy[xi + 1], z1)
            p3 = (xs[xi], y1 + dy[xi], z1)
            ny = math.cos(0.5 * (a0 + a1))
            nz = math.sin(0.5 * (a0 + a1))
            _add_quad_out(pb_can, p0, p1, p2, p3, expected_n=(0.0, ny, nz))
            # Underside ceiling
            q0 = (p0[0], p0[1] - 0.014, p0[2])
            q1 = (p1[0], p1[1] - 0.014, p1[2])
            q2 = (p2[0], p2[1] - 0.014, p2[2])
            q3 = (p3[0], p3[1] - 0.014, p3[2])
            _add_quad_out(pb_can, q1, q0, q3, q2, expected_n=(0.0, -ny, -nz))
        # Left & right side curtain wedges of canopy
        for sx in (-1.0, 1.0):
            sp0 = (sx * 0.43, piv_y + 0.04, piv_z + (z0 - piv_z) * 0.35)
            sp1 = (sx * 0.43, piv_y + 0.04, piv_z + (z1 - piv_z) * 0.35)
            sp2 = (sx * 0.43, y1, z1)
            sp3 = (sx * 0.43, y0, z0)
            _add_quad_out(pb_can, sp0, sp1, sp2, sp3, expected_n=(sx, 0.0, 0.0))
            _add_quad_out(
                pb_can,
                (sp1[0] - sx * 0.012, sp1[1], sp1[2]),
                (sp0[0] - sx * 0.012, sp0[1], sp0[2]),
                (sp3[0] - sx * 0.012, sp3[1], sp3[2]),
                (sp2[0] - sx * 0.012, sp2[1], sp2[2]),
                expected_n=(-sx, 0.0, 0.0),
            )
    # Rear canopy drop sheet & bright front yellow valance trim
    _add_tilted_box_x(pb_t, 0.0, 1.24, -0.98, 0.84, 0.28, 0.022, pitch_rad=-0.22)
    pb_y.add_box(0.0, 1.23, -0.996, 0.34, 0.14, 0.010)
    a_f, r_f, _ = rib_specs[-1]
    fy, fz = piv_y + r_f * math.cos(a_f), piv_z + r_f * math.sin(a_f)
    pb_y.add_box(0.0, fy + 0.015, fz + 0.012, 0.86, 0.068, 0.018)

    # Front bicycle diamond frame, fork, mudguard, handlebars, saddle, crankset
    bb = (0.0, 0.30, 0.24)
    st_top = (0.0, 0.78, 0.16)
    ht_bot = (0.0, 0.68, 0.72)
    ht_top = (0.0, 0.86, 0.67)
    _add_angled_cyl(pb_p, bb, st_top, 0.016, 0.016, segs=6)
    _add_angled_cyl(pb_p, bb, ht_bot, 0.017, 0.017, segs=6)
    _add_angled_cyl(pb_p, st_top, ht_top, 0.015, 0.015, segs=6)
    _add_angled_cyl(pb_p, (0.0, 0.71, 0.17), (0.0, 0.79, 0.69), 0.012, 0.012, segs=6)
    _add_angled_cyl(pb_p, ht_bot, ht_top, 0.020, 0.020, segs=8)
    for sx in (-1.0, 1.0):
        _add_angled_cyl(pb_p, (sx * 0.028, 0.66, 0.72), (sx * 0.044, 0.34, 0.88), 0.013, 0.010, segs=6)
    _add_arc_strip_x(pb_p, 0.0, 0.34, 0.88, 0.372, 0.062, 0.010, -0.95, 0.65, segs=8)

    # Stem, sweeping handlebars, grips, brass bell, headlamp
    stem_top = (0.0, 0.99, 0.63)
    _add_angled_cyl(pb_ch, ht_top, stem_top, 0.013, 0.013, segs=6)
    for sx in (-1.0, 1.0):
        _add_tube_path(pb_ch, [stem_top, (sx * 0.14, 1.03, 0.64), (sx * 0.27, 1.02, 0.56)], 0.011, segs=6)
        _add_angled_cyl(pb_rub, (sx * 0.22, 1.025, 0.59), (sx * 0.29, 1.015, 0.54), 0.016, 0.016, segs=6)
    _add_angled_cyl(pb_br, (0.14, 1.045, 0.64), (0.14, 1.08, 0.64), 0.026, 0.018, segs=8)
    _add_round_headlamp(pb_ch, pb_hl, 0.0, 0.80, 0.77, r=0.046, depth=0.060)

    # Rider saddle & pedals/chain guard
    _add_angled_cyl(pb_ch, st_top, (0.0, 0.90, 0.13), 0.013, 0.013, segs=6)
    _add_beveled_box(pb_seat, 0.0, 0.93, 0.13, 0.18, 0.055, 0.25, bevel=0.015)
    pb_p.add_box(0.055, 0.32, 0.02, 0.032, 0.13, 0.52)
    _add_angled_cyl(pb_ch, (-0.09, 0.30, 0.24), (0.09, 0.30, 0.24), 0.010, 0.010, segs=6)
    _add_angled_cyl(pb_ch, (-0.09, 0.30, 0.24), (-0.09, 0.16, 0.24), 0.008, 0.008, segs=5)
    _add_angled_cyl(pb_ch, (0.09, 0.30, 0.24), (0.09, 0.44, 0.24), 0.008, 0.008, segs=5)
    pb_rub.add_box(-0.135, 0.16, 0.24, 0.085, 0.026, 0.068)
    pb_rub.add_box(0.135, 0.44, 0.24, 0.085, 0.026, 0.068)

    return s


def build_traffic_easybike() -> GlbScene:
    """Bangladeshi electric 3-wheeler easy-bike / auto facing +Z."""
    s = GlbScene()
    m = _common_mats(s, paint_rgb=(0.06, 0.48, 0.40))
    m_glass = s.mat("traffic_windshield", color=(0.56, 0.72, 0.78, 0.62), metallic=0.15, roughness=0.12)
    s.materials[m_glass]["alphaMode"] = "BLEND"
    m_amber = s.mat("traffic_indicator", color=(0.96, 0.58, 0.08, 1.0), metallic=0.0, roughness=0.28)
    m_roof = s.mat("traffic_roof", color=(0.90, 0.90, 0.87, 1.0), metallic=0.12, roughness=0.45)

    root = s.add_node("easybike_root")

    # 3 spinning wheels (wider scooter tires)
    _add_wheel_node(s, root, "wheel_front", (0.0, 0.24, 1.02), 0.24, 0.056, 1.18,
                    m["rubber"], m["chrome"], m["chassis"], seg_u=18, seg_v=6, rim_u=14, rim_v=4,
                    spokes=6, spoke_r=0.008, hub_half_w=0.052, hub_r=0.028, add_brake_drum=True)
    _add_wheel_node(s, root, "wheel_rl", (-0.49, 0.24, -0.72), 0.24, 0.056, 1.18,
                    m["rubber"], m["chrome"], m["chassis"], seg_u=18, seg_v=6, rim_u=14, rim_v=4,
                    spokes=6, spoke_r=0.008, hub_half_w=0.052, hub_r=0.028, add_brake_drum=True)
    _add_wheel_node(s, root, "wheel_rr", (0.49, 0.24, -0.72), 0.24, 0.056, 1.18,
                    m["rubber"], m["chrome"], m["chassis"], seg_u=18, seg_v=6, rim_u=14, rim_v=4,
                    spokes=6, spoke_r=0.008, hub_half_w=0.052, hub_r=0.028, add_brake_drum=True)

    pb_p = s.prim(root, m["paint"])
    pb_c = s.prim(root, m["chassis"])
    pb_ch = s.prim(root, m["chrome"])
    pb_rub = s.prim(root, m["rubber"])
    pb_seat = s.prim(root, m["seat"])
    pb_y = s.prim(root, m["yellow"])
    pb_r = s.prim(root, m["red"])
    pb_rf = s.prim(root, m_roof)
    pb_gl = s.prim(root, m_glass)
    pb_am = s.prim(root, m_amber)
    pb_hl = s.prim(root, m["headlight"])

    # Heavy chassis, flat floor deck & tread ribs
    pb_c.add_box(0.0, 0.30, -0.04, 1.02, 0.075, 2.04)
    pb_c.add_box(0.0, 0.34, -0.08, 0.96, 0.035, 1.92)
    for rz in (-0.70, -0.45, -0.20, 0.05, 0.30, 0.55):
        pb_rub.add_box(0.0, 0.362, rz, 0.86, 0.012, 0.045)
    # Rear axle & coil shocks
    _add_angled_cyl(pb_c, (-0.48, 0.24, -0.72), (0.48, 0.24, -0.72), 0.026, 0.026, segs=8)
    _add_angled_cyl(pb_c, (-0.08, 0.24, -0.72), (0.08, 0.24, -0.72), 0.068, 0.068, segs=8)
    for sx in (-0.36, 0.36):
        _add_angled_cyl(pb_ch, (sx, 0.26, -0.72), (sx, 0.44, -0.68), 0.022, 0.022, segs=6)

    # Front fork & curved fender
    for sx in (-0.095, 0.095):
        _add_angled_cyl(pb_ch, (sx, 0.24, 1.02), (sx, 0.78, 0.92), 0.019, 0.021, segs=6)
    _add_arc_strip_x(pb_p, 0.0, 0.24, 1.02, 0.275, 0.175, 0.016, -0.85, 0.85, segs=8)

    # Sculpted front nose cowl / fairing (sloped apron + side cheeks + stripes)
    _add_tilted_box_x(pb_p, 0.0, 0.68, 1.04, 0.96, 0.68, 0.22, pitch_rad=0.22)
    _add_tilted_box_x(pb_p, 0.0, 0.42, 1.12, 0.90, 0.24, 0.20, pitch_rad=0.05)
    pb_p.add_box(0.0, 0.98, 0.92, 0.98, 0.10, 0.34)
    for sx in (-1.0, 1.0):
        pb_p.add_box(sx * 0.48, 0.66, 0.86, 0.065, 0.64, 0.36)
        pb_y.add_box(sx * 0.515, 0.58, 0.86, 0.012, 0.085, 0.32)
    # Front racing stripes, grille & green number plate
    _add_tilted_box_x(pb_y, 0.0, 0.72, 1.158, 0.88, 0.095, 0.016, pitch_rad=0.22)
    _add_tilted_box_x(pb_r, 0.0, 0.62, 1.178, 0.82, 0.055, 0.016, pitch_rad=0.22)
    pb_c.add_box(0.0, 0.48, 1.225, 0.46, 0.12, 0.020)
    pb_c.add_box(0.0, 0.35, 1.23, 0.24, 0.09, 0.014)

    # Wide twin headlights + amber indicators + chrome front bullbar
    for sx in (-0.28, 0.28):
        _add_round_headlamp(pb_ch, pb_hl, sx, 0.80, 1.15, r=0.072, depth=0.065)
        pb_am.add_box(sx * 1.48, 0.80, 1.14, 0.068, 0.052, 0.036)
    _add_tube_path(pb_ch, [(-0.46, 0.34, 1.18), (-0.42, 0.38, 1.30), (0.42, 0.38, 1.30), (0.46, 0.34, 1.18)], 0.016, segs=6)
    _add_tube_path(pb_ch, [(-0.34, 0.38, 1.30), (-0.28, 0.56, 1.26), (0.28, 0.56, 1.26), (0.34, 0.38, 1.30)], 0.013, segs=6)

    # Windshield A-pillars, sloped glass, visor brow, wiper & twin side mirrors
    for sx in (-1.0, 1.0):
        _add_angled_cyl(pb_p, (sx * 0.48, 0.98, 0.96), (sx * 0.46, 1.56, 0.78), 0.026, 0.024, segs=6)
        # Side mirrors
        _add_angled_cyl(pb_c, (sx * 0.48, 1.24, 0.88), (sx * 0.60, 1.28, 0.90), 0.008, 0.008, segs=5)
        pb_c.add_box(sx * 0.61, 1.30, 0.89, 0.045, 0.12, 0.075)
    _add_tilted_box_x(pb_gl, 0.0, 1.28, 0.87, 0.88, 0.54, 0.018, pitch_rad=0.29)
    _add_angled_cyl(pb_c, (0.0, 1.04, 0.96), (0.18, 1.30, 0.88), 0.007, 0.007, segs=4)
    pb_p.add_box(0.0, 1.58, 0.79, 1.00, 0.11, 0.18)
    pb_y.add_box(0.0, 1.58, 0.885, 0.88, 0.055, 0.012)

    # Driver dashboard, handlebar & cushioned driver seat
    pb_c.add_box(0.0, 0.98, 0.80, 0.78, 0.14, 0.22)
    for sx in (-1.0, 1.0):
        _add_tube_path(pb_ch, [(0.0, 1.02, 0.74), (sx * 0.22, 1.08, 0.66)], 0.012, segs=5)
        _add_angled_cyl(pb_rub, (sx * 0.18, 1.07, 0.67), (sx * 0.26, 1.09, 0.64), 0.018, 0.018, segs=5)
    _add_beveled_box(pb_seat, 0.0, 0.64, 0.42, 0.52, 0.11, 0.34, bevel=0.015)
    pb_seat.add_box(0.0, 0.86, 0.24, 0.48, 0.38, 0.075)
    pb_p.add_box(0.0, 0.64, 0.18, 0.96, 0.56, 0.055)
    _add_angled_cyl(pb_ch, (-0.42, 1.00, 0.18), (0.42, 1.00, 0.18), 0.013, 0.013, segs=6)

    # Rear passenger cabin lower side walls, wheel arches, pillars & chrome grab bars
    for sx in (-1.0, 1.0):
        wx = sx * 0.49
        # Rear panel around wheel arch + front half-skirt leaving boarding step open
        pb_p.add_box(wx, 0.64, -0.78, 0.058, 0.54, 0.56)
        pb_p.add_box(wx, 0.52, 0.04, 0.058, 0.34, 0.34)
        _add_arc_strip_x(pb_c, sx * 0.51, 0.24, -0.72, 0.295, 0.08, 0.022, -1.15, 1.15, segs=8)
        pb_y.add_box(wx + sx * 0.032, 0.64, -0.78, 0.012, 0.085, 0.50)
        pb_r.add_box(wx + sx * 0.032, 0.54, -0.78, 0.012, 0.050, 0.48)
        # B-pillars & C-pillars
        _add_angled_cyl(pb_c, (wx, 0.34, 0.18), (sx * 0.47, 1.60, 0.18), 0.020, 0.020, segs=6)
        _add_angled_cyl(pb_c, (wx, 0.34, -0.50), (sx * 0.47, 1.60, -0.50), 0.018, 0.018, segs=6)
        _add_angled_cyl(pb_p, (wx, 0.88, -1.04), (sx * 0.47, 1.60, -1.02), 0.026, 0.026, segs=6)
        # Side chrome grab rails
        _add_angled_cyl(pb_ch, (sx * 0.48, 0.96, -0.50), (sx * 0.48, 0.96, -1.02), 0.012, 0.012, segs=5)
        _add_angled_cyl(pb_ch, (sx * 0.48, 1.48, 0.72), (sx * 0.48, 1.48, -1.00), 0.012, 0.012, segs=5)

    # Rear tailgate, header, bumper & twin taillights
    pb_p.add_box(0.0, 0.64, -1.05, 1.02, 0.60, 0.068)
    pb_y.add_box(0.0, 0.68, -1.09, 0.90, 0.095, 0.012)
    pb_r.add_box(0.0, 0.57, -1.09, 0.84, 0.055, 0.012)
    pb_p.add_box(0.0, 1.54, -1.03, 0.98, 0.14, 0.08)
    _add_tilted_box_x(pb_gl, 0.0, 1.22, -1.04, 0.78, 0.44, 0.016, pitch_rad=0.0)
    pb_ch.add_box(0.0, 0.34, -1.11, 1.04, 0.065, 0.055)
    for sx in (-0.36, 0.36):
        pb_r.add_box(sx, 0.76, -1.095, 0.12, 0.062, 0.025)

    # Dual facing rear passenger benches + rear cross bench
    for sx in (-0.33, 0.33):
        _add_beveled_box(pb_seat, sx, 0.58, -0.34, 0.28, 0.09, 0.88, bevel=0.012)
        pb_seat.add_box(sx * 1.32, 0.80, -0.68, 0.068, 0.30, 0.52)
    _add_beveled_box(pb_seat, 0.0, 0.58, -0.86, 0.88, 0.095, 0.30, bevel=0.014)
    pb_seat.add_box(0.0, 0.82, -0.99, 0.88, 0.36, 0.072)

    # Slightly arched full-length roof canopy & luggage rack
    _add_beveled_box(pb_rf, 0.0, 1.63, -0.14, 1.02, 0.068, 1.88, bevel=0.018)
    for sx in (-0.42, 0.42):
        _add_tube_path(pb_ch, [(sx, 1.66, 0.62), (sx, 1.73, 0.56), (sx, 1.73, -0.88), (sx, 1.66, -0.94)], 0.011, segs=5)
    for cz in (0.36, 0.0, -0.36, -0.72):
        _add_angled_cyl(pb_ch, (-0.42, 1.72, cz), (0.42, 1.72, cz), 0.0085, 0.0085, segs=5)

    return s


def build_traffic_bicycle() -> GlbScene:
    """Classic Bangladeshi double-bar rural commuter bicycle facing +Z."""
    s = GlbScene()
    m = _common_mats(s, paint_rgb=(0.08, 0.30, 0.16))
    root = s.add_node("bicycle_root")

    # 2 tall spoked wheels (extra crisp since only 2 wheels)
    _add_wheel_node(s, root, "wheel_front", (0.0, 0.34, 0.56), 0.34, 0.024, 0.84,
                    m["rubber"], m["chrome"], m["chrome"], seg_u=22, seg_v=8, rim_u=20, rim_v=6,
                    spokes=12, spoke_r=0.004, hub_half_w=0.036, hub_r=0.020)
    _add_wheel_node(s, root, "wheel_rear", (0.0, 0.34, -0.54), 0.34, 0.024, 0.84,
                    m["rubber"], m["chrome"], m["chrome"], seg_u=22, seg_v=8, rim_u=20, rim_v=6,
                    spokes=12, spoke_r=0.004, hub_half_w=0.042, hub_r=0.022)

    pb_p = s.prim(root, m["paint"])
    pb_c = s.prim(root, m["chassis"])
    pb_ch = s.prim(root, m["chrome"])
    pb_rub = s.prim(root, m["rubber"])
    pb_seat = s.prim(root, m["seat"])
    pb_br = s.prim(root, m["brass"])
    pb_r = s.prim(root, m["red"])
    pb_hl = s.prim(root, m["headlight"])

    # Classic heavy-duty double-bar diamond steel frame
    bb = (0.0, 0.29, -0.06)
    st_top = (0.0, 0.78, -0.18)
    ht_bot = (0.0, 0.68, 0.42)
    ht_top = (0.0, 0.85, 0.37)

    _add_angled_cyl(pb_p, bb, st_top, 0.016, 0.016, segs=8)
    _add_angled_cyl(pb_p, bb, ht_bot, 0.017, 0.017, segs=8)
    _add_angled_cyl(pb_p, st_top, ht_top, 0.015, 0.015, segs=8)
    _add_angled_cyl(pb_p, (0.0, 0.70, -0.16), (0.0, 0.77, 0.39), 0.012, 0.012, segs=8)
    _add_angled_cyl(pb_p, ht_bot, ht_top, 0.020, 0.020, segs=10)
    # Brass head badge
    pb_br.add_box(0.0, 0.77, 0.415, 0.024, 0.048, 0.008)

    # Rear stays & front curved fork
    for sx in (-1.0, 1.0):
        _add_angled_cyl(pb_p, (sx * 0.018, 0.29, -0.06), (sx * 0.044, 0.34, -0.54), 0.011, 0.009, segs=6)
        _add_angled_cyl(pb_p, (sx * 0.016, 0.76, -0.18), (sx * 0.044, 0.34, -0.54), 0.010, 0.008, segs=6)
        _add_tube_path(pb_p, [(sx * 0.028, 0.67, 0.42), (sx * 0.036, 0.50, 0.48), (sx * 0.042, 0.34, 0.56)], 0.012, segs=7)

    # Full-coverage painted mudguards & slender chrome stay rods
    _add_arc_strip_x(pb_p, 0.0, 0.34, 0.56, 0.372, 0.056, 0.009, -1.35, 0.65, segs=14)
    _add_arc_strip_x(pb_p, 0.0, 0.34, -0.54, 0.372, 0.056, 0.009, -2.05, 1.15, segs=16)
    for sx in (-1.0, 1.0):
        _add_angled_cyl(pb_ch, (sx * 0.042, 0.34, 0.56), (sx * 0.028, 0.28, 0.20), 0.004, 0.004, segs=5, cap=False)
        _add_angled_cyl(pb_ch, (sx * 0.044, 0.34, -0.54), (sx * 0.028, 0.38, -0.90), 0.004, 0.004, segs=5, cap=False)
        _add_angled_cyl(pb_ch, (sx * 0.044, 0.34, -0.54), (sx * 0.028, 0.14, -0.84), 0.004, 0.004, segs=5, cap=False)

    # Stem, raised North-Road chrome handlebars, grips, brake levers, brass bell, headlamp
    stem_top = (0.0, 0.99, 0.34)
    _add_angled_cyl(pb_ch, ht_top, stem_top, 0.013, 0.013, segs=8)
    _add_angled_cyl(pb_ch, stem_top, (0.0, 1.01, 0.39), 0.013, 0.013, segs=8)
    for sx in (-1.0, 1.0):
        _add_tube_path(
            pb_ch,
            [(0.0, 1.01, 0.39), (sx * 0.11, 1.05, 0.40), (sx * 0.22, 1.04, 0.32), (sx * 0.25, 1.02, 0.21)],
            0.011,
            segs=7,
        )
        _add_angled_cyl(pb_rub, (sx * 0.23, 1.032, 0.28), (sx * 0.255, 1.018, 0.18), 0.016, 0.016, segs=8)
        _add_angled_cyl(pb_ch, (sx * 0.18, 1.01, 0.35), (sx * 0.22, 0.99, 0.26), 0.0045, 0.0045, segs=4)
    _add_angled_cyl(pb_br, (0.12, 1.06, 0.40), (0.12, 1.095, 0.40), 0.025, 0.017, segs=10)
    _add_angled_cyl(pb_ch, (0.0, 0.80, 0.40), (0.0, 0.82, 0.49), 0.007, 0.007, segs=5)
    _add_round_headlamp(pb_ch, pb_hl, 0.0, 0.84, 0.52, r=0.044, depth=0.058)

    # Heavy-duty rear luggage carrier rack + rear red reflector
    for sx in (-0.085, 0.085):
        _add_angled_cyl(pb_c, (sx, 0.77, -0.34), (sx, 0.77, -0.84), 0.009, 0.009, segs=6)
        _add_angled_cyl(pb_c, (sx * 0.4, 0.77, -0.18), (sx, 0.77, -0.34), 0.008, 0.008, segs=5)
        _add_angled_cyl(pb_c, (sx * 0.55, 0.34, -0.54), (sx, 0.77, -0.76), 0.008, 0.008, segs=5)
        _add_angled_cyl(pb_c, (sx * 0.55, 0.34, -0.54), (sx, 0.77, -0.52), 0.007, 0.007, segs=5)
    for cz in (-0.38, -0.50, -0.62, -0.74, -0.83):
        _add_angled_cyl(pb_c, (-0.085, 0.77, cz), (0.085, 0.77, cz), 0.0065, 0.0065, segs=5)
    pb_r.add_box(0.0, 0.77, -0.855, 0.052, 0.036, 0.018)

    # Sprung leather saddle, full chain guard, crankset, pedals & folded kickstand
    _add_angled_cyl(pb_ch, st_top, (0.0, 0.90, -0.20), 0.013, 0.013, segs=8)
    _add_beveled_box(pb_seat, 0.0, 0.935, -0.20, 0.17, 0.052, 0.25, bevel=0.014)
    for sx in (-0.055, 0.055):
        _add_angled_cyl(pb_ch, (sx, 0.87, -0.28), (sx, 0.915, -0.28), 0.014, 0.014, segs=6)
    pb_p.add_box(0.048, 0.315, -0.30, 0.030, 0.125, 0.52)
    _add_angled_cyl(pb_ch, (0.058, 0.29, -0.06), (0.068, 0.29, -0.06), 0.085, 0.085, segs=12)
    _add_angled_cyl(pb_ch, (-0.088, 0.29, -0.06), (0.088, 0.29, -0.06), 0.010, 0.010, segs=6)
    _add_angled_cyl(pb_ch, (-0.088, 0.29, -0.06), (-0.088, 0.15, -0.06), 0.008, 0.008, segs=5)
    _add_angled_cyl(pb_ch, (0.088, 0.29, -0.06), (0.088, 0.43, -0.06), 0.008, 0.008, segs=5)
    pb_rub.add_box(-0.132, 0.15, -0.06, 0.082, 0.025, 0.066)
    pb_rub.add_box(0.132, 0.43, -0.06, 0.082, 0.025, 0.066)
    # Tucked side kickstand
    _add_angled_cyl(pb_c, (-0.035, 0.28, -0.14), (-0.055, 0.26, -0.44), 0.007, 0.006, segs=5)

    return s


def verify_glb(path: str) -> tuple[int, int, int, list[str]]:
    data = open(path, "rb").read()
    magic, ver, length = struct.unpack_from("<III", data, 0)
    assert magic == 0x46546C67 and ver == 2 and length == len(data), f"Bad GLB header: {path}"
    jlen, _ = struct.unpack_from("<II", data, 12)
    gltf = json.loads(data[20 : 20 + jlen])
    boff = 20 + jlen
    blen, _ = struct.unpack_from("<II", data, boff)
    bin_data = data[boff + 8 : boff + 8 + blen]

    def read_acc(idx):
        acc = gltf["accessors"][idx]
        bv = gltf["bufferViews"][acc["bufferView"]]
        off = bv.get("byteOffset", 0) + acc.get("byteOffset", 0)
        ct = {5126: "f", 5123: "H", 5125: "I"}[acc["componentType"]]
        cnt = {"SCALAR": 1, "VEC2": 2, "VEC3": 3, "VEC4": 4}[acc["type"]]
        stride = bv.get("byteStride", struct.calcsize(ct) * cnt)
        return [struct.unpack_from("<" + ct * cnt, bin_data, off + i * stride) for i in range(acc["count"])]

    tris = 0
    inv = 0
    for mesh in gltf.get("meshes", []):
        for prim in mesh.get("primitives", []):
            pos = read_acc(prim["attributes"]["POSITION"])
            nrm = read_acc(prim["attributes"]["NORMAL"]) if "NORMAL" in prim["attributes"] else None
            idx = [x[0] for x in read_acc(prim["indices"])]
            for i in range(0, len(idx), 3):
                a, b, c = pos[idx[i]], pos[idx[i + 1]], pos[idx[i + 2]]
                e1 = (b[0] - a[0], b[1] - a[1], b[2] - a[2])
                e2 = (c[0] - a[0], c[1] - a[1], c[2] - a[2])
                fn = (e1[1] * e2[2] - e1[2] * e2[1], e1[2] * e2[0] - e1[0] * e2[2], e1[0] * e2[1] - e1[1] * e2[0])
                tris += 1
                if nrm:
                    an = (
                        nrm[idx[i]][0] + nrm[idx[i + 1]][0] + nrm[idx[i + 2]][0],
                        nrm[idx[i]][1] + nrm[idx[i + 1]][1] + nrm[idx[i + 2]][1],
                        nrm[idx[i]][2] + nrm[idx[i + 1]][2] + nrm[idx[i + 2]][2],
                    )
                    if fn[0] * an[0] + fn[1] * an[1] + fn[2] * an[2] < -1e-9:
                        inv += 1
    names = [n.get("name", "") for n in gltf.get("nodes", [])]
    return tris, inv, len(data), names


def main() -> None:
    os.makedirs(VEH_DIR, exist_ok=True)
    specs = [
        ("traffic_rickshaw.glb", build_traffic_rickshaw),
        ("traffic_easybike.glb", build_traffic_easybike),
        ("traffic_bicycle.glb", build_traffic_bicycle),
    ]
    for fname, fn in specs:
        out_path = os.path.join(VEH_DIR, fname)
        scene = fn()
        scene.export(out_path)
        tris, inv, size, names = verify_glb(out_path)
        print(f"  {fname:24s} -> {tris:4d} tris, {inv} inverted, {size / 1024:6.1f} KB, nodes={names}")
        assert inv == 0, f"Inverted triangles in {fname}: {inv}"
        assert 2200 <= tris <= 3800, f"Triangle count {tris} outside [2200, 3800] for {fname}"


if __name__ == "__main__":
    main()
