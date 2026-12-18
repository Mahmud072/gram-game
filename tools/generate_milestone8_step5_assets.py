#!/usr/bin/env python3
"""
Milestone 8 Step 5 higher-detail procedural 3D asset generator for Amar Gram (আমার গ্রাম).

Regenerates:
  - models/environment/village_terrain.glb (expanded [-114, +114], shared-vertex grid; [-42, +42] identical)
  - models/environment/village_water.glb   (extended canal [-114, +114], pond untouched)
  - models/environment/village_roads.glb   (refreshes outer x=±42..44 tips flush with updated terrain)

Generates 5 new binary glTF 2.0 (.glb) meshes reusing existing 512px PBR textures:
  - models/environment/ring_road.glb       : ~4.8m paved loop at ±68m (r=10m corners), E/W connectors & spurs
  - models/structures/culvert_bridge.glb   : reinforced concrete twin-barrel canal culvert bridge (instanced E & W)
  - models/structures/fuel_pump_station.glb: rural mini petrol/octane filling station with canopy & twin dispensers
  - models/structures/mela_plaza.glb       : stepped circular brick/terracotta festival plaza with dais & entry gate
  - models/structures/river_viewpoint.glb  : raised brick-and-timber canal overlook terrace with benches & pergola
"""

from __future__ import annotations

import math
import os
import struct
import sys

SCRIPT_DIR = os.path.dirname(os.path.abspath(__file__))
if SCRIPT_DIR not in sys.path:
    sys.path.insert(0, SCRIPT_DIR)

from generate_starter_assets import (  # noqa: E402
    MOD_DIR,
    GlbScene,
    build_roads,
    build_terrain,
    build_water,
    canal_center_z,
    terrain_height,
    v_norm,
)
from generate_milestone8_bike_assets import _add_angled_cyl as _raw_angled_cyl  # noqa: E402

ENV_DIR = os.path.join(MOD_DIR, "environment")
STRUCT_DIR = os.path.join(MOD_DIR, "structures")
TWO_PI = math.pi * 2.0

RING_HALF = 68.0
RING_CORNER_R = 10.0
CULVERT_DECK_Y = 0.56
CULVERT_FLAT_HALF = 3.8
CULVERT_HALF_LEN = 5.4


def _add_angled_cyl(pb, p0, p1, r0, r1, segs=8, cap=True, cap_a=None, cap_b=None):
    """Adapts 3-tuple endpoints and cap flags to generate_milestone8_bike_assets._add_angled_cyl."""
    ca = cap if cap_a is None else cap_a
    cb = cap if cap_b is None else cap_b
    _raw_angled_cyl(pb, p0[0], p0[1], p0[2], p1[0], p1[1], p1[2], r0, r1, segs=segs, cap_a=ca, cap_b=cb)


def _add_tube_path(pb, pts, radius, segs=10, cap_ends=False):
    """Sweeps a smooth segmented tube along a 3D polyline using _add_angled_cyl."""
    for i in range(len(pts) - 1):
        p0, p1 = pts[i], pts[i + 1]
        if math.dist(p0, p1) < 1e-4:
            continue
        _add_angled_cyl(
            pb, p0, p1, radius, radius, segs=segs,
            cap_a=(cap_ends and i == 0),
            cap_b=(cap_ends and i == len(pts) - 2),
        )


def _add_beveled_box(pb, cx, cy, cz, sx, sy, sz, bevel=0.04, uv_scale=1.0, yaw=0.0):
    """Adds a box with chamfered top/bottom cornice collars for crisp silhouette catchlights."""
    pb.add_box(cx, cy, cz, sx, sy, sz, uv_scale=uv_scale, yaw=yaw)
    if bevel > 0.005:
        pb.add_box(cx, cy + sy * 0.5 + bevel * 0.35, cz, sx - bevel, bevel * 0.7, sz - bevel, uv_scale=uv_scale, yaw=yaw)
        pb.add_box(cx, cy - sy * 0.5 - bevel * 0.35, cz, sx - bevel, bevel * 0.7, sz - bevel, uv_scale=uv_scale, yaw=yaw)


def _add_ring_ribbon(pb_road, pb_curb, pb_stripe, samples, half_w, curb_w=0.22, curb_h=0.075,
                     lift=0.048, closed=False, skip_culverts=False, dashed=True, uv_len=2.2):
    """Emits a crowned paved road strip with dual concrete curbs, edge lines, and dashed centerlines."""
    n = len(samples)
    if n < 2:
        return
    segs = n if closed else n - 1
    dist_acc = 0.0

    def in_culvert_gap(x, z):
        if not skip_culverts:
            return False
        if abs(abs(x) - RING_HALF) < 3.0 and abs(z - canal_center_z(x)) < 4.9:
            return True
        return False

    def tangent_at(idx):
        if closed:
            p_prev = samples[(idx - 1) % n]
            p_next = samples[(idx + 1) % n]
        elif idx == 0:
            p_prev, p_next = samples[0], samples[1]
        elif idx == n - 1:
            p_prev, p_next = samples[n - 2], samples[n - 1]
        else:
            p_prev, p_next = samples[idx - 1], samples[idx + 1]
        dx = p_next[0] - p_prev[0]
        dz = p_next[1] - p_prev[1]
        ln = math.hypot(dx, dz) or 1.0
        return dx / ln, dz / ln

    def crown_y(x, z, offset_frac):
        # Subtle 2.5cm parabolic center crown so rain visually sheds toward curbs
        return terrain_height(x, z) + lift + (1.0 - offset_frac * offset_frac) * 0.025

    for i in range(segs):
        i0 = i % n
        i1 = (i + 1) % n
        x0, z0 = samples[i0]
        x1, z1 = samples[i1]
        seg_len = math.hypot(x1 - x0, z1 - z0)
        if seg_len < 1e-4:
            continue
        mx, mz = 0.5 * (x0 + x1), 0.5 * (z0 + z1)
        if in_culvert_gap(mx, mz) or (in_culvert_gap(x0, z0) and in_culvert_gap(x1, z1)):
            dist_acc += seg_len
            continue

        tx0, tz0 = tangent_at(i0)
        tx1, tz1 = tangent_at(i1)
        # Right-hand perpendicular in XZ
        rx0, rz0 = -tz0, tx0
        rx1, rz1 = -tz1, tx1

        v0 = dist_acc / uv_len
        v1 = (dist_acc + seg_len) / uv_len

        # 3-point cross section (-1, 0, +1) for smooth road camber
        fracs = (-1.0, 0.0, 1.0)
        p_row0 = []
        p_row1 = []
        for f in fracs:
            ax, az = x0 + rx0 * (f * half_w), z0 + rz0 * (f * half_w)
            bx, bz = x1 + rx1 * (f * half_w), z1 + rz1 * (f * half_w)
            p_row0.append((ax, crown_y(ax, az, f), az))
            p_row1.append((bx, crown_y(bx, bz, f), bz))

        for k in range(2):
            u_a = (fracs[k] + 1.0) * half_w / uv_len
            u_b = (fracs[k + 1] + 1.0) * half_w / uv_len
            pb_road.add_quad(
                p_row0[k], p_row0[k + 1], p_row1[k + 1], p_row1[k],
                (u_a, v0), (u_b, v0), (u_b, v1), (u_a, v1),
                n=(0.0, 1.0, 0.0),
            )

        # Raised concrete curbs on both sides (top + inner + outer + tiny lip into terrain)
        if pb_curb is not None:
            for side in (-1.0, 1.0):
                in0 = side * half_w
                out0 = side * (half_w + curb_w)
                ix0, iz0 = x0 + rx0 * in0, z0 + rz0 * in0
                ox0, oz0 = x0 + rx0 * out0, z0 + rz0 * out0
                ix1, iz1 = x1 + rx1 * in0, z1 + rz1 * in0
                ox1, oz1 = x1 + rx1 * out0, z1 + rz1 * out0
                yi0 = terrain_height(ix0, iz0) + lift
                yi1 = terrain_height(ix1, iz1) + lift
                yo0 = terrain_height(ox0, oz0) + lift
                yo1 = terrain_height(ox1, oz1) + lift
                ti0 = (ix0, yi0 + curb_h, iz0)
                to0 = (ox0, yo0 + curb_h, oz0)
                ti1 = (ix1, yi1 + curb_h, iz1)
                to1 = (ox1, yo1 + curb_h, oz1)
                bi0 = (ix0, yi0 - 0.08, iz0)
                bi1 = (ix1, yi1 - 0.08, iz1)
                bo0 = (ox0, yo0 - 0.14, oz0)
                bo1 = (ox1, yo1 - 0.14, oz1)
                if side > 0:
                    pb_curb.add_quad(ti0, to0, to1, ti1, (0, v0), (0.3, v0), (0.3, v1), (0, v1), n=(0, 1, 0))
                    pb_curb.add_quad(bi0, ti0, ti1, bi1)
                    pb_curb.add_quad(to0, bo0, bo1, to1)
                else:
                    pb_curb.add_quad(to0, ti0, ti1, to1, (0, v0), (0.3, v0), (0.3, v1), (0, v1), n=(0, 1, 0))
                    pb_curb.add_quad(ti0, bi0, bi1, ti1)
                    pb_curb.add_quad(bo0, to0, to1, bo1)

        # Painted edge stripes + dashed centerline
        if pb_stripe is not None:
            for side in (-1.0, 1.0):
                ew0 = side * (half_w - 0.18)
                ew1 = side * (half_w - 0.07)
                a0 = (x0 + rx0 * ew0, crown_y(x0 + rx0 * ew0, z0 + rz0 * ew0, 0.94) + 0.012, z0 + rz0 * ew0)
                b0 = (x0 + rx0 * ew1, crown_y(x0 + rx0 * ew1, z0 + rz0 * ew1, 0.98) + 0.012, z0 + rz0 * ew1)
                a1 = (x1 + rx1 * ew0, crown_y(x1 + rx1 * ew0, z1 + rz1 * ew0, 0.94) + 0.012, z1 + rz1 * ew0)
                b1 = (x1 + rx1 * ew1, crown_y(x1 + rx1 * ew1, z1 + rz1 * ew1, 0.98) + 0.012, z1 + rz1 * ew1)
                if side > 0:
                    pb_stripe.add_quad(a0, b0, b1, a1, n=(0, 1, 0))
                else:
                    pb_stripe.add_quad(b0, a0, a1, b1, n=(0, 1, 0))
            if dashed and (int(dist_acc / 2.2) % 2 == 0):
                cw = 0.075
                c_l0 = (x0 - rx0 * cw, crown_y(x0, z0, 0.0) + 0.014, z0 - rz0 * cw)
                c_r0 = (x0 + rx0 * cw, crown_y(x0, z0, 0.0) + 0.014, z0 + rz0 * cw)
                c_l1 = (x1 - rx1 * cw, crown_y(x1, z1, 0.0) + 0.014, z1 - rz1 * cw)
                c_r1 = (x1 + rx1 * cw, crown_y(x1, z1, 0.0) + 0.014, z1 + rz1 * cw)
                pb_stripe.add_quad(c_l0, c_r0, c_r1, c_l1, n=(0, 1, 0))

        dist_acc += seg_len


def build_ring_road():
    s = GlbScene()
    # Naming contains "brick_road" so rain wetness darkening hooks in automatically
    m_pave = s.mat("brick_road_ring", color=(0.56, 0.56, 0.58, 1.0), roughness=0.86,
                   base_tex="tex_concrete_albedo.jpg", normal_tex="tex_concrete_normal.png", normal_scale=0.65)
    m_brick = s.mat("brick_road_conn", roughness=0.89,
                    base_tex="tex_brick_albedo.jpg", normal_tex="tex_brick_normal.png", normal_scale=0.80)
    m_curb = s.mat("road_curb", color=(0.82, 0.80, 0.76, 1.0), roughness=0.84,
                   base_tex="tex_stone_albedo.jpg", normal_tex="tex_stone_normal.png", normal_scale=0.55)
    m_stripe = s.mat("road_stripe", color=(0.94, 0.90, 0.72, 1.0), roughness=0.72)

    n = s.add_node("ring_road")
    pb_p = s.prim(n, m_pave)
    pb_b = s.prim(n, m_brick)
    pb_c = s.prim(n, m_curb)
    pb_s = s.prim(n, m_stripe)

    # Rounded-rectangle centerline samples going clockwise around ±68m (corner radius 10m)
    inner = RING_HALF - RING_CORNER_R  # 58.0
    pts = []

    def add_line(x0, z0, x1, z1, step=2.0):
        ln = math.hypot(x1 - x0, z1 - z0)
        cnt = max(2, int(round(ln / step)))
        for i in range(cnt):
            t = i / cnt
            pts.append((x0 + (x1 - x0) * t, z0 + (z1 - z0) * t))

    def add_arc(cx, cz, a0, a1, cnt=12):
        for i in range(cnt):
            a = a0 + (a1 - a0) * (i / cnt)
            pts.append((cx + math.cos(a) * RING_CORNER_R, cz + math.sin(a) * RING_CORNER_R))

    # North (-inner..+inner, -68)
    add_line(-inner, -RING_HALF, inner, -RING_HALF, step=2.2)
    # NE corner
    add_arc(inner, -inner, -math.pi * 0.5, 0.0, cnt=12)
    # East (+68, -inner..+inner)
    add_line(RING_HALF, -inner, RING_HALF, inner, step=1.8)
    # SE corner
    add_arc(inner, inner, 0.0, math.pi * 0.5, cnt=12)
    # South (+inner..-inner, +68)
    add_line(inner, RING_HALF, -inner, RING_HALF, step=2.2)
    # SW corner
    add_arc(-inner, inner, math.pi * 0.5, math.pi, cnt=12)
    # West (-68, +inner..-inner)
    add_line(-RING_HALF, inner, -RING_HALF, -inner, step=1.8)
    # NW corner
    add_arc(-inner, -inner, math.pi, math.pi * 1.5, cnt=12)

    _add_ring_ribbon(pb_p, pb_c, pb_s, pts, half_w=2.40, curb_w=0.22, curb_h=0.08,
                     lift=0.048, closed=True, skip_culverts=True, dashed=True, uv_len=2.6)

    # East & West brick connectors joining existing main village road (x=±42, z=-25) to ring road (x=±66)
    def line_pts(x0, z0, x1, z1, segs):
        return [(x0 + (x1 - x0) * (i / segs), z0 + (z1 - z0) * (i / segs)) for i in range(segs + 1)]

    _add_ring_ribbon(pb_b, pb_c, None, line_pts(42.0, -25.0, 66.2, -25.0, 14),
                     half_w=1.85, curb_w=0.16, curb_h=0.06, lift=0.046, closed=False, dashed=False, uv_len=2.0)
    _add_ring_ribbon(pb_b, pb_c, None, line_pts(-66.2, -25.0, -42.0, -25.0, 14),
                     half_w=1.85, curb_w=0.16, curb_h=0.06, lift=0.046, closed=False, dashed=False, uv_len=2.0)

    # Short paved service spurs from ring road into the 3 outer landmarks
    _add_ring_ribbon(pb_p, pb_c, None, line_pts(50.0, -66.2, 50.0, -60.0, 5),
                     half_w=2.05, curb_w=0.16, curb_h=0.06, lift=0.046, closed=False, dashed=False, uv_len=2.2)
    _add_ring_ribbon(pb_b, pb_c, None, line_pts(-51.5, -66.2, -51.5, -61.2, 4),
                     half_w=1.95, curb_w=0.16, curb_h=0.06, lift=0.046, closed=False, dashed=False, uv_len=2.0)
    _add_ring_ribbon(pb_b, pb_c, None, line_pts(-66.2, -7.2, -55.8, -7.2, 6),
                     half_w=1.45, curb_w=0.14, curb_h=0.055, lift=0.045, closed=False, dashed=False, uv_len=2.0)

    return s.export(os.path.join(ENV_DIR, "ring_road.glb"))


def _add_horiz_arch_ring(pb, x0, x1, cy, cz, r_in, r_out, segs=18):
    """Adds a twin-sided arched concrete culvert barrel ring along the X axis."""
    for s in range(segs):
        a0 = -0.18 * math.pi + (1.36 * math.pi) * (s / segs)
        a1 = -0.18 * math.pi + (1.36 * math.pi) * ((s + 1) / segs)
        c0, s0 = math.cos(a0), math.sin(a0)
        c1, s1 = math.cos(a1), math.sin(a1)
        iy0, iz0 = cy + s0 * r_in, cz + c0 * r_in
        iy1, iz1 = cy + s1 * r_in, cz + c1 * r_in
        oy0, oz0 = cy + s0 * r_out, cz + c0 * r_out
        oy1, oz1 = cy + s1 * r_out, cz + c1 * r_out
        # Inner soffit (faces radially inward)
        pb.add_quad((x0, iy0, iz0), (x0, iy1, iz1), (x1, iy1, iz1), (x1, iy0, iz0))
        # Outer rim (faces radially outward)
        pb.add_quad((x0, oy0, oz0), (x1, oy0, oz0), (x1, oy1, oz1), (x0, oy1, oz1))
        # West cap (x0) & East cap (x1)
        pb.add_quad((x0, iy0, iz0), (x0, oy0, oz0), (x0, oy1, oz1), (x0, iy1, iz1), n=(-1, 0, 0))
        pb.add_quad((x1, oy0, oz0), (x1, iy0, iz0), (x1, iy1, iz1), (x1, oy1, oz1), n=(1, 0, 0))


def build_culvert_bridge():
    """Twin-barrel reinforced concrete canal culvert bridge (origin y=0 at world datum, deck y=0.56)."""
    s = GlbScene()
    m_deck = s.mat("brick_road_culvert", color=(0.58, 0.58, 0.60, 1.0), roughness=0.86,
                   base_tex="tex_concrete_albedo.jpg", normal_tex="tex_concrete_normal.png", normal_scale=0.65)
    m_conc = s.mat("culvert_concrete", color=(0.82, 0.81, 0.78, 1.0), roughness=0.84,
                   base_tex="tex_concrete_albedo.jpg", normal_tex="tex_concrete_normal.png", normal_scale=0.70)
    m_stone = s.mat("culvert_stone", color=(0.66, 0.64, 0.60, 1.0), roughness=0.88,
                    base_tex="tex_stone_albedo.jpg", normal_tex="tex_stone_normal.png", normal_scale=0.80)
    m_brick = s.mat("culvert_brick", color=(0.88, 0.80, 0.74, 1.0), roughness=0.89,
                    base_tex="tex_brick_albedo.jpg", normal_tex="tex_brick_normal.png", normal_scale=0.75)
    m_dark = s.mat("culvert_interior", color=(0.14, 0.16, 0.17, 1.0), roughness=0.95)
    m_yellow = s.mat("safety_yellow", color=(0.94, 0.72, 0.14, 1.0), roughness=0.58)
    m_char = s.mat("safety_charcoal", color=(0.18, 0.19, 0.21, 1.0), roughness=0.68)
    m_stripe = s.mat("bridge_stripe", color=(0.94, 0.91, 0.78, 1.0), roughness=0.72)

    n = s.add_node("culvert_bridge")
    pb_d = s.prim(n, m_deck)
    pb_c = s.prim(n, m_conc)
    pb_st = s.prim(n, m_stone)
    pb_b = s.prim(n, m_brick)
    pb_k = s.prim(n, m_dark)
    pb_y = s.prim(n, m_yellow)
    pb_ch = s.prim(n, m_char)
    pb_sp = s.prim(n, m_stripe)

    def deck_y(z):
        dz = abs(z)
        if dz <= CULVERT_FLAT_HALF:
            return CULVERT_DECK_Y
        t = min(1.0, (dz - CULVERT_FLAT_HALF) / (CULVERT_HALF_LEN - CULVERT_FLAT_HALF))
        return CULVERT_DECK_Y * (1.0 - t) + 0.04 * t

    # Segmented deck slab + sloped approach ramps
    hw = 2.52
    zs = [-5.4 + (10.8 * i / 18) for i in range(19)]
    for i in range(len(zs) - 1):
        z0, z1 = zs[i], zs[i + 1]
        y0, y1 = deck_y(z0), deck_y(z1)
        by0, by1 = y0 - 0.34, y1 - 0.34
        pb_d.add_quad((-hw, y0, z0), (-hw, y1, z1), (hw, y1, z1), (hw, y0, z0),
                      (0, z0 / 2.2), (0, z1 / 2.2), (2.2, z1 / 2.2), (2.2, z0 / 2.2), n=(0, 1, 0))
        pb_c.add_quad((-hw - 0.28, by0, z0), (-hw - 0.28, by1, z1), (-hw - 0.28, y1, z1), (-hw - 0.28, y0, z0))
        pb_c.add_quad((hw + 0.28, y0, z0), (hw + 0.28, y1, z1), (hw + 0.28, by1, z1), (hw + 0.28, by0, z0))
        # Edge stripes + dashed center
        for side in (-1.0, 1.0):
            ex0, ex1 = side * (hw - 0.22), side * (hw - 0.11)
            if side > 0:
                pb_sp.add_quad((ex0, y0 + 0.012, z0), (ex0, y1 + 0.012, z1), (ex1, y1 + 0.012, z1), (ex1, y0 + 0.012, z0), n=(0, 1, 0))
            else:
                pb_sp.add_quad((ex1, y0 + 0.012, z0), (ex1, y1 + 0.012, z1), (ex0, y1 + 0.012, z1), (ex0, y0 + 0.012, z0), n=(0, 1, 0))
        if i % 3 != 1:
            pb_sp.add_quad((-0.07, y0 + 0.014, z0), (-0.07, y1 + 0.014, z1), (0.07, y1 + 0.014, z1), (0.07, y0 + 0.014, z0), n=(0, 1, 0))

    # End abutments & central pier submerged cleanly into the canal bed
    pb_st.add_box(0.0, -0.78, -3.55, 5.56, 2.04, 1.75, uv_scale=1.6)
    pb_st.add_box(0.0, -0.78, 3.55, 5.56, 2.04, 1.75, uv_scale=1.6)
    pb_st.add_box(0.0, -0.82, 0.0, 5.66, 2.12, 0.78, uv_scale=1.5)
    # Cutwater noses on central pier (east & west)
    for sx in (-1.0, 1.0):
        pb_c.add_cylinder(sx * 2.95, -1.75, 0.0, 0.42, 0.36, 2.05, segs=14)
        pb_c.add_dome(sx * 2.95, 0.30, 0.0, 0.38, 0.22, rings=6, segs=14)

    # Ramp retaining fill under both slopes (reaches down to -0.45 so terrain undulation never leaves a gap)
    for sz in (-1.0, 1.0):
        pb_b.add_box(0.0, -0.18, sz * 4.55, 5.36, 0.72, 1.65, uv_scale=1.6)

    # Twin arched concrete culvert pipes + beveled headwall spandrels + dark interior shadow discs
    for bz in (-1.42, 1.42):
        _add_horiz_arch_ring(pb_c, -2.86, 2.86, -0.62, bz, 0.90, 1.12, segs=22)
        _add_horiz_arch_ring(pb_k, -2.80, 2.80, -0.62, bz, 0.02, 0.89, segs=18)
        # Decorative keystone & flanking brick spandrel blocks on each side headwall
        for sx in (-1.0, 1.0):
            _add_beveled_box(pb_c, sx * 2.82, 0.38, bz, 0.24, 0.32, 0.36, bevel=0.025)
            pb_b.add_box(sx * 2.74, 0.26, bz - 0.88, 0.16, 0.46, 0.55, uv_scale=1.0)
            pb_b.add_box(sx * 2.74, 0.26, bz + 0.88, 0.16, 0.46, 0.55, uv_scale=1.0)

    # 4 flared masonry wing walls with coping caps
    for sx in (-1.0, 1.0):
        for sz in (-1.0, 1.0):
            yaw = sx * sz * 0.52
            wx = sx * 3.45
            wz = sz * 4.35
            pb_b.add_box(wx, -0.45, wz, 1.95, 1.65, 0.36, uv_scale=1.4, yaw=yaw)
            pb_c.add_box(wx, 0.44, wz, 2.04, 0.16, 0.46, uv_scale=1.2, yaw=yaw)
            pb_c.add_box(wx + sx * 0.82, 0.05, wz + sz * 0.45, 0.48, 1.05, 0.48, yaw=yaw)

    # Side parapet walls, posts, recessed rails, and alternating yellow/charcoal ramp bollards
    post_zs = [-3.8, -2.55, -1.28, 0.0, 1.28, 2.55, 3.8]
    for sx in (-1.0, 1.0):
        px = sx * 2.66
        # Raised curb + continuous beveled top coping + mid beam
        pb_c.add_box(px, CULVERT_DECK_Y + 0.10, 0.0, 0.34, 0.20, 7.8, uv_scale=1.5)
        pb_c.add_box(px, CULVERT_DECK_Y + 0.78, 0.0, 0.34, 0.13, 7.9, uv_scale=1.5)
        pb_c.add_box(px, CULVERT_DECK_Y + 0.46, 0.0, 0.18, 0.12, 7.6, uv_scale=1.5)
        # Decorative coping bevel stripe along parapet outer edge
        pb_y.add_box(px - sx * 0.14, CULVERT_DECK_Y + 0.10, 0.0, 0.08, 0.16, 7.6)
        for pi, pz in enumerate(post_zs):
            is_end = (pi == 0 or pi == len(post_zs) - 1)
            pw = 0.44 if is_end else 0.36
            ph = 0.96 if is_end else 0.86
            _add_beveled_box(pb_c, px, CULVERT_DECK_Y + ph * 0.5, pz, pw, ph, pw, bevel=0.03)
            # Painted charcoal/yellow reflection band on inner face of every post
            band_pb = pb_y if (pi % 2 == 0) else pb_ch
            band_pb.add_box(px, CULVERT_DECK_Y + ph * 0.62, pz, pw + 0.03, 0.12, pw + 0.03)
            if is_end:
                pb_c.add_dome(px, CULVERT_DECK_Y + ph + 0.03, pz, 0.20, 0.13, rings=6, segs=12)

        # Twin vertical balusters inside each of the 6 parapet bays
        for bi in range(len(post_zs) - 1):
            z_a, z_b = post_zs[bi], post_zs[bi + 1]
            for f in (0.33, 0.67):
                bz = z_a + (z_b - z_a) * f
                pb_c.add_cylinder(px, CULVERT_DECK_Y + 0.18, bz, 0.065, 0.065, 0.56, segs=10)

        # Sloped approach ramp curb + safety reflector bollards
        for sz in (-1.0, 1.0):
            for k, rz in enumerate((4.35, 4.90, 5.38)):
                zz = sz * rz
                ry = deck_y(zz)
                pb_ch.add_cylinder(px, ry - 0.05, zz, 0.09, 0.085, 0.26, segs=12)
                pb_y.add_cylinder(px, ry + 0.21, zz, 0.086, 0.082, 0.22, segs=12)
                pb_ch.add_cylinder(px, ry + 0.43, zz, 0.083, 0.075, 0.14, segs=12)
                pb_y.add_dome(px, ry + 0.57, zz, 0.078, 0.05, rings=4, segs=10)

    return s.export(os.path.join(STRUCT_DIR, "culvert_bridge.glb"))


def _add_fuel_dispenser(pb_body, pb_trim, pb_dark, pb_metal, pb_hose, pb_glass, cx, base_y, cz):
    """Builds a detailed multi-part Petrol/Octane dispenser cabinet with meter, keypad, dial, hose & nozzle."""
    # Stepped plinth & main housing
    pb_metal.add_box(cx, base_y + 0.05, cz, 0.86, 0.10, 0.54)
    pb_body.add_box(cx, base_y + 0.72, cz, 0.76, 1.24, 0.46)
    # Recessed cream/silver upper meter fascia bezel (front & back)
    pb_trim.add_box(cx, base_y + 1.06, cz, 0.68, 0.48, 0.49)
    for sz in (-1.0, 1.0):
        # Dark recessed digital LCD readout + glass pane
        pb_dark.add_box(cx, base_y + 1.12, cz + sz * 0.245, 0.52, 0.22, 0.03)
        pb_glass.add_box(cx, base_y + 1.12, cz + sz * 0.262, 0.50, 0.20, 0.012)
        # Numeric keypad panel & status buttons
        pb_metal.add_box(cx - 0.14, base_y + 0.90, cz + sz * 0.252, 0.20, 0.12, 0.018)
        pb_dark.add_box(cx + 0.14, base_y + 0.90, cz + sz * 0.252, 0.16, 0.08, 0.018)
        # Lower inspection door panel
        pb_trim.add_box(cx, base_y + 0.44, cz + sz * 0.232, 0.56, 0.44, 0.02)
        # Top illuminated header valance
        pb_body.add_box(cx, base_y + 1.46, cz, 0.82, 0.24, 0.50)
        pb_trim.add_box(cx, base_y + 1.46, cz + sz * 0.252, 0.66, 0.12, 0.015)

    # Top curved arch crown & hose mast hook
    pb_trim.add_box(cx, base_y + 1.60, cz, 0.72, 0.05, 0.44)
    pb_metal.add_cylinder(cx, base_y + 1.62, cz, 0.03, 0.03, 0.18, segs=10)

    # Side nozzle holsters & hanging flexible rubber hoses (both +X and -X sides)
    for sx in (-1.0, 1.0):
        hx = cx + sx * 0.40
        pb_dark.add_box(hx, base_y + 0.98, cz, 0.10, 0.34, 0.18)
        # Brass outlet elbow
        pb_metal.add_cylinder(hx + sx * 0.03, base_y + 1.24, cz, 0.035, 0.035, 0.08, segs=10)
        # Graceful catenary hose loop
        hose_pts = []
        for k in range(13):
            t = k / 12.0
            px = hx + sx * (0.04 + 0.16 * math.sin(t * math.pi))
            py = base_y + 1.28 * (1.0 - t) + 0.92 * t - 0.58 * math.sin(t * math.pi)
            pz = cz + 0.04 * math.sin(t * TWO_PI)
            hose_pts.append((px, py, pz))
        _add_tube_path(pb_hose, hose_pts, radius=0.022, segs=8, cap_ends=True)
        # Nozzle grip & spout tucked in boot
        pb_metal.add_box(hx + sx * 0.04, base_y + 0.96, cz, 0.08, 0.18, 0.09)
        _add_angled_cyl(pb_metal, (hx + sx * 0.03, base_y + 1.04, cz), (hx + sx * 0.01, base_y + 1.18, cz), 0.016, 0.012, segs=8)


def build_fuel_pump_station():
    """Rural Bangladeshi mini filling station (origin y=0 at ground center, drive-through along ±Z)."""
    s = GlbScene()
    m_apron = s.mat("brick_road_apron", color=(0.70, 0.69, 0.66, 1.0), roughness=0.86,
                    base_tex="tex_concrete_albedo.jpg", normal_tex="tex_concrete_normal.png", normal_scale=0.60)
    m_island = s.mat("pump_island", color=(0.86, 0.84, 0.80, 1.0), roughness=0.80,
                     base_tex="tex_concrete_albedo.jpg")
    m_tin = s.mat("canopy_tin", color=(0.88, 0.90, 0.92, 1.0), metallic=0.35, roughness=0.48,
                  base_tex="tex_tin_albedo.jpg", normal_tex="tex_tin_normal.png", normal_scale=0.75)
    m_green = s.mat("pump_green", color=(0.08, 0.44, 0.24, 1.0), roughness=0.46)
    m_red = s.mat("pump_red", color=(0.78, 0.18, 0.14, 1.0), roughness=0.44)
    m_gold = s.mat("pump_gold", color=(0.95, 0.72, 0.14, 1.0), roughness=0.46)
    m_cream = s.mat("pump_cream", color=(0.94, 0.92, 0.88, 1.0), roughness=0.58)
    m_dark = s.mat("pump_dark", color=(0.14, 0.15, 0.17, 1.0), roughness=0.70)
    m_metal = s.mat("pump_metal", color=(0.68, 0.70, 0.74, 1.0), metallic=0.65, roughness=0.36)
    m_glass = s.mat("pump_glass", color=(0.16, 0.56, 0.44, 1.0), roughness=0.20)
    m_blue = s.mat("drum_blue", color=(0.14, 0.36, 0.68, 1.0), roughness=0.48)
    m_led = s.mat("canopy_led", color=(1.0, 0.96, 0.82, 1.0), roughness=0.25)

    n = s.add_node("fuel_pump_station")
    pb_ap = s.prim(n, m_apron)
    pb_is = s.prim(n, m_island)
    pb_tn = s.prim(n, m_tin)
    pb_gn = s.prim(n, m_green)
    pb_rd = s.prim(n, m_red)
    pb_gd = s.prim(n, m_gold)
    pb_cr = s.prim(n, m_cream)
    pb_dk = s.prim(n, m_dark)
    pb_mt = s.prim(n, m_metal)
    pb_gl = s.prim(n, m_glass)
    pb_bl = s.prim(n, m_blue)
    pb_ld = s.prim(n, m_led)

    # Wide concrete apron with deep retaining skirt so gentle terrain undulation never exposes edges
    pb_ap.add_box(0.0, -0.11, 0.0, 10.8, 0.38, 8.8, uv_scale=2.4)
    # Painted bay guide lines (south & north drive-through lanes)
    for sz in (-1.0, 1.0):
        pb_gd.add_box(0.0, 0.088, sz * 1.15, 8.4, 0.012, 0.10)
        pb_cr.add_box(0.0, 0.088, sz * 4.05, 9.8, 0.012, 0.12)
    for sx in (-1.0, 1.0):
        pb_cr.add_box(sx * 4.95, 0.088, 0.0, 0.12, 0.012, 8.1)

    # Raised central rounded-end pump island (8.0m x 1.35m, top y=0.28)
    pb_is.add_box(0.0, 0.18, 0.0, 6.8, 0.20, 1.32, uv_scale=1.2)
    for sx in (-1.0, 1.0):
        pb_is.add_cylinder(sx * 3.40, 0.08, 0.0, 0.66, 0.64, 0.20, segs=18)
    # Yellow/black hazard curb blocks along island sides
    for k in range(13):
        bx = -3.0 + k * 0.50
        p = pb_gd if k % 2 == 0 else pb_dk
        for sz in (-1.0, 1.0):
            p.add_box(bx, 0.18, sz * 0.675, 0.46, 0.16, 0.04)

    # Twin fuel dispensers: Crimson (Octane) & Emerald (Petrol)
    _add_fuel_dispenser(pb_rd, pb_cr, pb_dk, pb_mt, pb_dk, pb_gl, -1.45, 0.28, 0.0)
    _add_fuel_dispenser(pb_gn, pb_cr, pb_dk, pb_mt, pb_dk, pb_gl, 1.45, 0.28, 0.0)

    # Small central receipt & cash desk post between the twin dispensers
    pb_mt.add_cylinder(0.0, 0.28, 0.0, 0.07, 0.07, 1.02, segs=12)
    _add_beveled_box(pb_gn, 0.0, 1.28, 0.0, 0.56, 0.18, 0.42, bevel=0.02)

    # 4 flanged steel canopy columns paired on the island ends (keeps both drive-through lanes wide open!)
    for sx in (-1.0, 1.0):
        px = sx * 3.15
        for sz in (-1.0, 1.0):
            pz = sz * 0.34
            # Flanged anchor plate + collar bolts
            pb_mt.add_box(px, 0.31, pz, 0.36, 0.06, 0.36)
            pb_gn.add_cylinder(px, 0.34, pz, 0.145, 0.135, 1.05, segs=14)
            pb_cr.add_cylinder(px, 1.39, pz, 0.125, 0.125, 2.16, segs=14)
            pb_gd.add_cylinder(px, 1.34, pz, 0.15, 0.15, 0.09, segs=14)
            pb_mt.add_box(px, 3.52, pz, 0.36, 0.08, 0.36)
        # Diagonal knee brace up to canopy beam
        _add_angled_cyl(pb_mt, (px, 2.85, 0.34), (px, 3.52, 1.45), 0.045, 0.045, segs=8)
        _add_angled_cyl(pb_mt, (px, 2.85, -0.34), (px, 3.52, -1.45), 0.045, 0.045, segs=8)
        _add_angled_cyl(pb_mt, (px, 2.85, 0.0), (px + sx * 1.15, 3.52, 0.0), 0.045, 0.045, segs=8)

    # Overhead canopy structure (9.8m x 5.2m, soffit y=3.55, fascia height 0.62)
    pb_cr.add_box(0.0, 3.58, 0.0, 9.6, 0.08, 5.0, uv_scale=2.0)  # ceiling soffit
    pb_gn.add_box(0.0, 3.88, 0.0, 9.85, 0.56, 5.25)               # main fascia drum
    # Crisp terracotta-red & gold horizontal branding stripes wrapping the fascia
    pb_rd.add_box(0.0, 3.74, 0.0, 9.92, 0.12, 5.32)
    pb_gd.add_box(0.0, 4.02, 0.0, 9.92, 0.09, 5.32)
    # Recessed bright soffit LED panels (2 rows x 3)
    for lx in (-2.9, 0.0, 2.9):
        for lz in (-1.35, 1.35):
            pb_mt.add_box(lx, 3.53, lz, 1.35, 0.04, 0.42)
            pb_ld.add_box(lx, 3.505, lz, 1.24, 0.02, 0.32)
    # Corrugated tin pitched roof ribs on top of canopy (20 ridges)
    pb_tn.add_box(0.0, 4.20, 0.0, 9.75, 0.08, 5.15, uv_scale=1.8)
    for ri in range(21):
        rx = -4.65 + ri * (9.30 / 20.0)
        pb_tn.add_box(rx, 4.27, 0.0, 0.10, 0.06, 5.10, uv_scale=1.0)
    # Overhead structural tie purlins beneath soffit
    for bx in (-3.15, 0.0, 3.15):
        pb_mt.add_box(bx, 3.52, 0.0, 0.14, 0.10, 4.7)

    # 6 yellow/black rounded-cap steel safety bollards guarding island ends & corners
    bollards = [(-4.22, -0.34), (-4.22, 0.34), (4.22, -0.34), (4.22, 0.34), (-2.38, 0.78), (2.38, -0.78)]
    for bx, bz in bollards:
        pb_dk.add_cylinder(bx, 0.08, bz, 0.085, 0.085, 0.30, segs=12)
        pb_gd.add_cylinder(bx, 0.38, bz, 0.086, 0.084, 0.30, segs=12)
        pb_dk.add_cylinder(bx, 0.68, bz, 0.084, 0.078, 0.14, segs=12)
        pb_gd.add_dome(bx, 0.82, bz, 0.08, 0.055, rings=4, segs=10)

    # Fire-bucket rack tucked on east end of island (3 conical red sand buckets)
    rx0, rz0 = 4.55, 0.0
    pb_mt.add_cylinder(rx0, 0.08, rz0 - 0.45, 0.03, 0.03, 1.18, segs=10)
    pb_mt.add_cylinder(rx0, 0.08, rz0 + 0.45, 0.03, 0.03, 1.18, segs=10)
    _add_angled_cyl(pb_mt, (rx0, 1.24, rz0 - 0.50), (rx0, 1.24, rz0 + 0.50), 0.028, 0.028, segs=10)
    for bk in (-0.28, 0.0, 0.28):
        pb_rd.add_cylinder(rx0, 0.80, rz0 + bk, 0.04, 0.125, 0.30, segs=12, cap_top=False)
        pb_cr.add_cylinder(rx0, 1.07, rz0 + bk, 0.122, 0.126, 0.04, segs=12, cap_top=False)

    # 2 ribbed 200L steel oil drums at west island flank
    for dx, dz, pb_dr in ((-4.65, -0.32, pb_bl), (-4.65, 0.34, pb_rd)):
        pb_dr.add_cylinder(dx, 0.08, dz, 0.28, 0.28, 0.88, segs=16)
        for ry in (0.34, 0.64):
            pb_mt.add_cylinder(dx, ry, dz, 0.295, 0.295, 0.04, segs=16, cap_top=False)

    # Corner price totem sign pylon (tucked cleanly inside apron NW edge)
    tx, tz = -4.65, -3.55
    pb_is.add_box(tx, 0.18, tz, 0.95, 0.20, 0.55)
    pb_gn.add_box(tx, 1.65, tz, 0.82, 2.75, 0.30)
    pb_gd.add_box(tx, 2.92, tz, 0.88, 0.16, 0.34)
    for sz in (-1.0, 1.0):
        pb_rd.add_box(tx, 2.52, tz + sz * 0.155, 0.68, 0.40, 0.02)
        pb_dk.add_box(tx, 1.98, tz + sz * 0.155, 0.68, 0.36, 0.02)
        pb_dk.add_box(tx, 1.50, tz + sz * 0.155, 0.68, 0.36, 0.02)

    return s.export(os.path.join(STRUCT_DIR, "fuel_pump_station.glb"))


def build_mela_plaza():
    """Stepped circular brick & terracotta festival plaza with alpona rings, dais, benches & entry gate."""
    s = GlbScene()
    m_brick = s.mat("brick_road_mela", color=(0.94, 0.88, 0.82, 1.0), roughness=0.88,
                    base_tex="tex_brick_albedo.jpg", normal_tex="tex_brick_normal.png", normal_scale=0.75)
    m_terra = s.mat("mela_terracotta", color=(0.86, 0.44, 0.26, 1.0), roughness=0.84,
                    base_tex="tex_terracotta_albedo.png")
    m_sand = s.mat("mela_sandstone", color=(0.92, 0.86, 0.72, 1.0), roughness=0.82,
                   base_tex="tex_sand_albedo.jpg")
    m_conc = s.mat("mela_concrete", color=(0.84, 0.82, 0.78, 1.0), roughness=0.84,
                   base_tex="tex_concrete_albedo.jpg", normal_tex="tex_concrete_normal.png", normal_scale=0.60)
    m_bamboo = s.mat("mela_bamboo", color=(0.86, 0.76, 0.50, 1.0), roughness=0.76,
                     base_tex="tex_bamboo_albedo.png", normal_tex="tex_bamboo_normal.png", normal_scale=0.70)
    m_wood = s.mat("mela_wood", color=(0.64, 0.42, 0.24, 1.0), roughness=0.78,
                   base_tex="tex_wood_albedo.png", normal_tex="tex_wood_normal.png", normal_scale=0.65)
    m_gold = s.mat("mela_gold", color=(0.92, 0.72, 0.22, 1.0), metallic=0.38, roughness=0.42)

    n = s.add_node("mela_plaza")
    pb_b = s.prim(n, m_brick)
    pb_t = s.prim(n, m_terra)
    pb_sa = s.prim(n, m_sand)
    pb_c = s.prim(n, m_conc)
    pb_bm = s.prim(n, m_bamboo)
    pb_w = s.prim(n, m_wood)
    pb_g = s.prim(n, m_gold)

    # Outer stepped circular base (r=8.2m, top y=0.10, skirt to -0.35)
    pb_c.add_cylinder(0.0, -0.35, 0.0, 8.35, 8.20, 0.45, segs=32, uv_u=16.0, uv_v=0.4)
    pb_b.add_cylinder(0.0, 0.08, 0.0, 7.95, 7.95, 0.03, segs=32, uv_u=12.0, uv_v=12.0)

    # Concentric Bengali alpona-inspired inlaid paving rings (annuli)
    def add_annulus(pb, r_in, r_out, y, segs=32, uv_s=2.0):
        for i in range(segs):
            a0 = (i / segs) * TWO_PI
            a1 = ((i + 1) / segs) * TWO_PI
            c0, s0 = math.cos(a0), math.sin(a0)
            c1, s1 = math.cos(a1), math.sin(a1)
            pb.add_quad(
                (c0 * r_in, y, s0 * r_in),
                (c1 * r_in, y, s1 * r_in),
                (c1 * r_out, y, s1 * r_out),
                (c0 * r_out, y, s0 * r_out),
                (0, i / uv_s), (0, (i + 1) / uv_s), (1, (i + 1) / uv_s), (1, i / uv_s),
                n=(0, 1, 0),
            )

    add_annulus(pb_sa, 6.95, 7.45, 0.118, segs=32)
    add_annulus(pb_t, 5.40, 5.85, 0.118, segs=32)
    add_annulus(pb_sa, 3.35, 3.70, 0.118, segs=32)
    # 16 radiating terracotta accent spokes connecting inner & outer rings
    for i in range(16):
        a = (i / 16.0) * TWO_PI
        pb_t.add_box(math.cos(a) * 4.55, 0.118, math.sin(a) * 4.55, 0.28, 0.012, 1.85, yaw=-a + math.pi * 0.5)

    # 28 beveled perimeter stone curb blocks (leaving N & S entry gaps open)
    for i in range(32):
        a = (i / 32.0) * TWO_PI
        cx, cz = math.cos(a) * 8.05, math.sin(a) * 8.05
        if abs(cx) < 2.25 and abs(cz) > 6.5:
            continue
        pb_c.add_box(cx, 0.16, cz, 1.25, 0.16, 0.34, yaw=-a + math.pi * 0.5)

    # Low central 2-step octagonal stone dais (r=2.1m, h=0.28m) + 8 brass-capped bollards
    pb_c.add_cylinder(0.0, 0.10, 0.0, 2.20, 2.12, 0.14, segs=16, uv_u=6.0, uv_v=0.3)
    pb_t.add_cylinder(0.0, 0.24, 0.0, 1.72, 1.66, 0.14, segs=16, uv_u=5.0, uv_v=0.3)
    pb_sa.add_cylinder(0.0, 0.37, 0.0, 1.22, 1.22, 0.02, segs=16)
    for i in range(8):
        a = (i / 8.0) * TWO_PI + math.pi / 8.0
        bx, bz = math.cos(a) * 1.98, math.sin(a) * 1.98
        pb_c.add_cylinder(bx, 0.24, bz, 0.09, 0.08, 0.38, segs=10)
        pb_g.add_dome(bx, 0.62, bz, 0.09, 0.08, rings=5, segs=10)

    # 4 curved-layout perimeter resting benches at diagonal quadrants
    for deg in (42, 138, 222, 318):
        a = math.radians(deg)
        bx, bz = math.cos(a) * 6.55, math.sin(a) * 6.55
        yaw = -a + math.pi * 0.5
        pb_c.add_box(bx, 0.28, bz, 2.10, 0.34, 0.56, yaw=yaw)
        for sl in (-0.18, 0.0, 0.18):
            sx = bx - math.cos(a) * sl
            sz = bz - math.sin(a) * sl
            pb_w.add_box(sx, 0.48, sz, 2.18, 0.06, 0.14, yaw=yaw)

    # Twin tall ceremonial brick-and-bamboo entry gate pillars at the south edge (z = +7.5)
    gz = 7.50
    for sx in (-1.0, 1.0):
        px = sx * 2.45
        _add_beveled_box(pb_c, px, 0.34, gz, 0.96, 0.52, 0.96, bevel=0.04)
        pb_b.add_box(px, 2.05, gz, 0.68, 2.95, 0.68, uv_scale=1.2)
        _add_beveled_box(pb_sa, px, 1.35, gz, 0.78, 0.16, 0.78, bevel=0.025)
        _add_beveled_box(pb_sa, px, 2.75, gz, 0.78, 0.16, 0.78, bevel=0.025)
        _add_beveled_box(pb_c, px, 3.64, gz, 0.92, 0.24, 0.92, bevel=0.035)
        pb_t.add_dome(px, 3.78, gz, 0.36, 0.32, rings=7, segs=14)
        pb_g.add_dome(px, 4.10, gz, 0.09, 0.18, rings=5, segs=10)
        # Decorative bamboo bracing ribs hugging each pillar
        for bz_off in (-0.36, 0.36):
            pb_bm.add_cylinder(px, 0.58, gz + bz_off, 0.04, 0.04, 2.98, segs=8)

    # Twin arched bamboo/timber gate lintels spanning x = -2.45..+2.45 + lattice cross-struts + central finial
    arch_lo = []
    arch_hi = []
    for k in range(17):
        t = k / 16.0
        x = -2.45 + 4.90 * t
        rise = math.sin(t * math.pi)
        y_lo = 3.25 + rise * 0.68
        y_hi = 3.72 + rise * 0.82
        arch_lo.append((x, y_lo, gz))
        arch_hi.append((x, y_hi, gz))
        if 1 <= k <= 15:
            _add_angled_cyl(pb_bm, (x, y_lo, gz), (x, y_hi, gz), 0.032, 0.032, segs=8)
    _add_tube_path(pb_w, arch_lo, radius=0.085, segs=10, cap_ends=True)
    _add_tube_path(pb_t, arch_hi, radius=0.095, segs=10, cap_ends=True)
    pb_g.add_dome(0.0, 4.62, gz, 0.16, 0.28, rings=6, segs=12)

    return s.export(os.path.join(STRUCT_DIR, "mela_plaza.glb"))


def build_river_viewpoint():
    """Raised brick-and-timber canal overlook terrace facing north (-Z), with benches, pergola & lantern."""
    s = GlbScene()
    m_brick = s.mat("brick_road_view", color=(0.90, 0.84, 0.78, 1.0), roughness=0.88,
                    base_tex="tex_brick_albedo.jpg", normal_tex="tex_brick_normal.png", normal_scale=0.80)
    m_conc = s.mat("view_concrete", color=(0.86, 0.84, 0.80, 1.0), roughness=0.82,
                   base_tex="tex_concrete_albedo.jpg", normal_tex="tex_concrete_normal.png", normal_scale=0.60)
    m_stone = s.mat("view_stone", color=(0.76, 0.74, 0.70, 1.0), roughness=0.84,
                    base_tex="tex_stone_albedo.jpg")
    m_wood = s.mat("view_wood", color=(0.58, 0.36, 0.20, 1.0), roughness=0.74,
                   base_tex="tex_wood_albedo.png", normal_tex="tex_wood_normal.png", normal_scale=0.70)
    m_iron = s.mat("view_iron", color=(0.20, 0.22, 0.24, 1.0), metallic=0.62, roughness=0.45)
    m_brass = s.mat("view_brass", color=(0.90, 0.72, 0.24, 1.0), metallic=0.48, roughness=0.38)
    m_glow = s.mat("view_lantern_glow", color=(1.0, 0.90, 0.62, 1.0), roughness=0.28)

    n = s.add_node("river_viewpoint")
    pb_b = s.prim(n, m_brick)
    pb_c = s.prim(n, m_conc)
    pb_st = s.prim(n, m_stone)
    pb_w = s.prim(n, m_wood)
    pb_ir = s.prim(n, m_iron)
    pb_br = s.prim(n, m_brass)
    pb_gl = s.prim(n, m_glow)

    deck_y = 0.36
    # Main raised terrace (7.2m x 4.4m, retaining brick skirt to -0.45) + concrete coping
    pb_b.add_box(0.0, -0.06, 0.0, 7.20, 0.80, 4.40, uv_scale=1.6)
    pb_c.add_box(0.0, deck_y - 0.04, 0.0, 7.42, 0.09, 4.62, uv_scale=1.8)
    # Inlaid stone compass medallion on deck center
    pb_st.add_cylinder(0.0, deck_y, -0.25, 1.15, 1.15, 0.015, segs=20)
    pb_b.add_cylinder(0.0, deck_y + 0.01, -0.25, 0.55, 0.55, 0.015, segs=12)

    # Curved scenic balcony bay protruding north (-Z) toward the canal
    pb_b.add_cylinder(0.0, -0.06, -2.05, 2.05, 2.05, 0.78, segs=20)
    pb_c.add_cylinder(0.0, deck_y - 0.04, -2.05, 2.18, 2.18, 0.09, segs=20)

    # 3 wide entry steps on the south side (z = +2.2..+3.15)
    for si in range(3):
        sy = deck_y * (2 - si) / 3.0 + 0.06
        sz = 2.42 + si * 0.34
        pb_st.add_box(0.0, sy * 0.5 - 0.08, sz, 2.85, sy + 0.16, 0.36, uv_scale=1.2)
    # Small side entry step on the west side aligning with the west spur walkway
    for si in range(2):
        sy = deck_y * (1 - si) / 2.0 + 0.08
        sx = -3.82 - si * 0.34
        pb_st.add_box(sx, sy * 0.5 - 0.08, 0.0, 0.36, sy + 0.16, 1.95, uv_scale=1.2)

    # Corner & bay masonry piers with sandstone caps
    piers = [
        (-3.55, -2.15), (-2.05, -2.15), (2.05, -2.15), (3.55, -2.15),
        (-3.55, 2.15), (3.55, 2.15), (-1.55, 2.15), (1.55, 2.15),
        (-3.55, -1.08), (-3.55, 1.08), (3.55, 0.0),
    ]
    for px, pz in piers:
        _add_beveled_box(pb_b, px, deck_y + 0.48, pz, 0.34, 0.96, 0.34, bevel=0.025)
        pb_c.add_box(px, deck_y + 1.00, pz, 0.44, 0.10, 0.44)

    # Helper for timber-and-baluster straight railing segments
    def add_rail_seg(x0, z0, x1, z1, balusters=5):
        mx, mz = 0.5 * (x0 + x1), 0.5 * (z0 + z1)
        ln = math.hypot(x1 - x0, z1 - z0)
        yaw = -math.atan2(z1 - z0, x1 - x0)
        pb_w.add_box(mx, deck_y + 0.88, mz, ln, 0.08, 0.11, yaw=yaw)
        pb_w.add_box(mx, deck_y + 0.18, mz, ln, 0.06, 0.09, yaw=yaw)
        for k in range(1, balusters + 1):
            t = k / (balusters + 1)
            bx, bz = x0 + (x1 - x0) * t, z0 + (z1 - z0) * t
            pb_c.add_cylinder(bx, deck_y + 0.18, bz, 0.042, 0.036, 0.68, segs=10)
            pb_c.add_cylinder(bx, deck_y + 0.46, bz, 0.056, 0.056, 0.12, segs=10, cap_top=False)

    add_rail_seg(-3.55, -2.15, -2.05, -2.15, 4)
    add_rail_seg(2.05, -2.15, 3.55, -2.15, 4)
    add_rail_seg(3.55, -2.15, 3.55, 0.0, 6)
    add_rail_seg(3.55, 0.0, 3.55, 2.15, 6)
    add_rail_seg(-3.55, -2.15, -3.55, -1.08, 3)
    add_rail_seg(-3.55, 1.08, -3.55, 2.15, 3)
    add_rail_seg(-3.55, 2.15, -1.55, 2.15, 5)
    add_rail_seg(1.55, 2.15, 3.55, 2.15, 5)

    # Curved balustrade around the north balcony arc
    arc_r = 2.02
    arc_pts = []
    for k in range(13):
        a = math.pi + (math.pi * k / 12.0)  # -X -> -Z -> +X
        arc_pts.append((math.cos(a) * arc_r, -2.05 + math.sin(a) * arc_r))
    for k in range(12):
        add_rail_seg(arc_pts[k][0], arc_pts[k][1], arc_pts[k + 1][0], arc_pts[k + 1][1], balusters=1)

    # 2 slatted teakwood benches facing north (-Z) toward the canal
    for bx in (-1.95, 1.95):
        bz = 0.85
        for lx in (-0.68, 0.0, 0.68):
            pb_ir.add_box(bx + lx, deck_y + 0.22, bz - 0.16, 0.06, 0.44, 0.06)
            pb_ir.add_box(bx + lx, deck_y + 0.44, bz + 0.18, 0.06, 0.88, 0.06)
            _add_angled_cyl(pb_ir, (bx + lx, deck_y + 0.22, bz - 0.16), (bx + lx, deck_y + 0.44, bz + 0.18), 0.022, 0.022, segs=6)
        # Armrests
        for lx in (-0.68, 0.68):
            pb_w.add_box(bx + lx, deck_y + 0.62, bz, 0.07, 0.05, 0.42)
        # Seat slats (4)
        for s_off in (-0.18, -0.06, 0.06, 0.18):
            pb_w.add_box(bx, deck_y + 0.45, bz + s_off, 1.56, 0.04, 0.09)
        # Backrest slats (3)
        for b_y in (0.60, 0.72, 0.84):
            pb_w.add_box(bx, deck_y + b_y, bz + 0.20, 1.56, 0.08, 0.035)

    # Open timber shade pergola over the east terrace half
    p_cols = [(0.75, -1.65), (3.15, -1.65), (0.75, 1.65), (3.15, 1.65)]
    for cx, cz in p_cols:
        pb_c.add_box(cx, deck_y + 0.14, cz, 0.30, 0.28, 0.30)
        pb_w.add_box(cx, deck_y + 1.48, cz, 0.18, 2.48, 0.18)
        _add_angled_cyl(pb_w, (cx, deck_y + 2.20, cz), (cx + (0.45 if cx < 2.0 else -0.45), deck_y + 2.68, cz), 0.05, 0.05, segs=8)
    for cx in (0.75, 3.15):
        pb_w.add_box(cx, deck_y + 2.74, 0.0, 0.18, 0.18, 3.85)
    for ri in range(10):
        rz = -1.80 + ri * (3.60 / 9.0)
        pb_w.add_box(1.95, deck_y + 2.90, rz, 2.95, 0.12, 0.09)

    # Classic cast-iron & brass riverside lantern post on NW pier (-3.55, -2.15)
    lx, lz = -3.55, -2.15
    pb_ir.add_cylinder(lx, deck_y + 1.05, lz, 0.09, 0.055, 1.35, segs=12)
    pb_br.add_cylinder(lx, deck_y + 2.40, lz, 0.12, 0.16, 0.08, segs=10)
    pb_gl.add_cylinder(lx, deck_y + 2.48, lz, 0.11, 0.14, 0.26, segs=8)
    pb_ir.add_dome(lx, deck_y + 2.74, lz, 0.20, 0.18, rings=5, segs=10)
    pb_br.add_dome(lx, deck_y + 2.92, lz, 0.045, 0.09, rings=4, segs=8)

    return s.export(os.path.join(STRUCT_DIR, "river_viewpoint.glb"))


def verify_glb(path: str) -> None:
    with open(path, "rb") as f:
        hdr = f.read(12)
    magic, ver, length = struct.unpack("<III", hdr)
    actual = os.path.getsize(path)
    assert magic == 0x46546C67, f"Bad glTF magic in {path}"
    assert ver == 2, f"Bad glTF version {ver} in {path}"
    assert length == actual, f"Length mismatch in {path}: header={length} actual={actual}"


def main() -> None:
    os.makedirs(ENV_DIR, exist_ok=True)
    os.makedirs(STRUCT_DIR, exist_ok=True)
    jobs = [
        ("environment/village_terrain.glb", build_terrain),
        ("environment/village_water.glb", build_water),
        ("environment/village_roads.glb", build_roads),
        ("environment/ring_road.glb", build_ring_road),
        ("structures/culvert_bridge.glb", build_culvert_bridge),
        ("structures/fuel_pump_station.glb", build_fuel_pump_station),
        ("structures/mela_plaza.glb", build_mela_plaza),
        ("structures/river_viewpoint.glb", build_river_viewpoint),
    ]
    for rel, fn in jobs:
        tris, size = fn()
        full = os.path.join(MOD_DIR, rel)
        verify_glb(full)
        print(f"  {rel:38s} -> {tris:6d} tris, {size / 1024.0:7.1f} KB")


if __name__ == "__main__":
    main()
