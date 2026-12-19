#!/usr/bin/env python3
"""
Milestone 8 Step 6 higher-detail procedural 3D asset generator for Amar Gram (আমার গ্রাম).

Generates 3 new binary glTF 2.0 (.glb) meshes reusing existing 512px PBR textures:
  - models/buildings/duplex_house_l4.glb    : modern 2-story rural Bangladeshi duplex home (front -Z)
  - models/buildings/bike_shed.glb          : open-front tin-and-steel motorbike parking shelter
  - models/structures/solar_street_light.glb: tapered galvanized pole with tilted solar panel & LED head (+Z)
"""

from __future__ import annotations

import math
import os
import struct
import sys

SCRIPT_DIR = os.path.dirname(os.path.abspath(__file__))
if SCRIPT_DIR not in sys.path:
    sys.path.insert(0, SCRIPT_DIR)

from generate_starter_assets import MOD_DIR, GlbScene, v_norm  # noqa: E402
from generate_milestone8_bike_assets import _add_angled_cyl as _raw_angled_cyl  # noqa: E402

BLD_DIR = os.path.join(MOD_DIR, "buildings")
STRUCT_DIR = os.path.join(MOD_DIR, "structures")


def _set_emissive(scene: GlbScene, mat_idx: int, rgb: tuple[float, float, float]) -> None:
    scene.materials[mat_idx]["emissiveFactor"] = [float(rgb[0]), float(rgb[1]), float(rgb[2])]


def _add_angled_cyl(pb, p0, p1, r0, r1, segs=8, cap=True, cap_a=None, cap_b=None):
    """Adapts 3-tuple endpoints and cap flags to generate_milestone8_bike_assets._add_angled_cyl."""
    ca = cap if cap_a is None else cap_a
    cb = cap if cap_b is None else cap_b
    _raw_angled_cyl(pb, p0[0], p0[1], p0[2], p1[0], p1[1], p1[2], r0, r1, segs=segs, cap_a=ca, cap_b=cb)


def _add_tube_path(pb, pts, radius, segs=10, cap_ends=False):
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
    pb.add_box(cx, cy, cz, sx, sy, sz, uv_scale=uv_scale, yaw=yaw)
    if bevel > 0.005:
        pb.add_box(cx, cy + sy * 0.5 + bevel * 0.35, cz, sx - bevel, bevel * 0.7, sz - bevel, uv_scale=uv_scale, yaw=yaw)
        pb.add_box(cx, cy - sy * 0.5 - bevel * 0.35, cz, sx - bevel, bevel * 0.7, sz - bevel, uv_scale=uv_scale, yaw=yaw)


def _add_quad_out(pb, p0, p1, p2, p3, uvs=((0, 0), (1, 0), (1, 1), (0, 1)), expected_n=None):
    """Adds a quad ensuring CCW winding matches expected_n (never emits inverted triangles)."""
    ax, ay, az = p1[0] - p0[0], p1[1] - p0[1], p1[2] - p0[2]
    bx, by, bz = p2[0] - p0[0], p2[1] - p0[1], p2[2] - p0[2]
    nx = ay * bz - az * by
    ny = az * bx - ax * bz
    nz = ax * by - ay * bx
    n = v_norm((nx, ny, nz))
    if expected_n is not None and (n[0] * expected_n[0] + n[1] * expected_n[1] + n[2] * expected_n[2]) < 0.0:
        p1, p3 = p3, p1
        uvs = (uvs[0], uvs[3], uvs[2], uvs[1])
        n = (-n[0], -n[1], -n[2])
    pb.add_quad(p0, p1, p2, p3, uv0=uvs[0], uv1=uvs[1], uv2=uvs[2], uv3=uvs[3], n=n)


def _add_tilted_box_x(pb, cx, cy, cz, sx, sy, sz, pitch_rad, uv_scale=1.0):
    """Adds a box rotated around the local X axis by pitch_rad (guaranteed outward CCW winding)."""
    cp, sp = math.cos(pitch_rad), math.sin(pitch_rad)
    hx, hy, hz = sx * 0.5, sy * 0.5, sz * 0.5

    def xf(lx, ly, lz):
        ry = ly * cp - lz * sp
        rz = ly * sp + lz * cp
        return (cx + lx, cy + ry, cz + rz)

    def xfn(lx, ly, lz):
        return (lx, ly * cp - lz * sp, ly * sp + lz * cp)

    faces = [
        ((0, 0, 1), [(-hx, -hy, hz), (hx, -hy, hz), (hx, hy, hz), (-hx, hy, hz)], sx, sy),
        ((0, 0, -1), [(hx, -hy, -hz), (-hx, -hy, -hz), (-hx, hy, -hz), (hx, hy, -hz)], sx, sy),
        ((1, 0, 0), [(hx, -hy, hz), (hx, -hy, -hz), (hx, hy, -hz), (hx, hy, hz)], sz, sy),
        ((-1, 0, 0), [(-hx, -hy, -hz), (-hx, -hy, hz), (-hx, hy, hz), (-hx, hy, -hz)], sz, sy),
        ((0, 1, 0), [(-hx, hy, hz), (hx, hy, hz), (hx, hy, -hz), (-hx, hy, -hz)], sx, sz),
        ((0, -1, 0), [(-hx, -hy, -hz), (hx, -hy, -hz), (hx, -hy, hz), (-hx, -hy, hz)], sx, sz),
    ]
    for fn, corners, uw, vh in faces:
        pts = [xf(*c) for c in corners]
        u = max(0.05, uw * uv_scale)
        v = max(0.05, vh * uv_scale)
        _add_quad_out(pb, pts[0], pts[1], pts[2], pts[3], uvs=((0, 0), (u, 0), (u, v), (0, v)), expected_n=xfn(*fn))


def _add_window_z(pb_wood, pb_glass, pb_conc, pb_iron, cx, cy, wall_z, facing_sign,
                  w=1.22, h=1.08, add_chajja=True, panes_x=2, panes_y=2):
    """Adds a framed glazed window with mullions, security grill bars, sill, and optional chajja on a Z wall."""
    fs = float(facing_sign)  # -1 for front (-Z), +1 for rear (+Z)
    ft = 0.065
    # Backing dark reflective glass plane slightly proud of wall face to avoid z-fighting
    pb_glass.add_box(cx, cy, wall_z + fs * 0.015, w - ft, h - ft, 0.02)
    # Outer teak frame
    pb_wood.add_box(cx, cy + h * 0.5 - ft * 0.5, wall_z + fs * 0.035, w + 0.06, ft, 0.09)
    pb_wood.add_box(cx, cy - h * 0.5 + ft * 0.5, wall_z + fs * 0.035, w + 0.06, ft, 0.09)
    pb_wood.add_box(cx - w * 0.5 + ft * 0.5, cy, wall_z + fs * 0.035, ft, h, 0.09)
    pb_wood.add_box(cx + w * 0.5 - ft * 0.5, cy, wall_z + fs * 0.035, ft, h, 0.09)
    # Mullions
    for ix in range(1, panes_x):
        mx = cx - w * 0.5 + w * (ix / panes_x)
        pb_wood.add_box(mx, cy, wall_z + fs * 0.028, 0.038, h - ft, 0.05)
    for iy in range(1, panes_y):
        my = cy - h * 0.5 + h * (iy / panes_y)
        pb_wood.add_box(cx, my, wall_z + fs * 0.028, w - ft, 0.032, 0.05)
    # Slim horizontal Bangladeshi security grill bars (kept subtle and crisp)
    for gy in (-0.24, 0.24):
        if abs(gy) < h * 0.42:
            pb_iron.add_box(cx, cy + gy, wall_z + fs * 0.048, w - ft * 1.4, 0.014, 0.016)
    # Concrete sill
    pb_conc.add_box(cx, cy - h * 0.5 - 0.045, wall_z + fs * 0.11, w + 0.22, 0.08, 0.24)
    # Concrete sunshade chajja + twin corbel brackets
    if add_chajja:
        pb_conc.add_box(cx, cy + h * 0.5 + 0.075, wall_z + fs * 0.19, w + 0.28, 0.09, 0.38)
        pb_conc.add_box(cx, cy + h * 0.5 + 0.125, wall_z + fs * 0.15, w + 0.24, 0.045, 0.30)
        for sx in (-1.0, 1.0):
            pb_conc.add_box(cx + sx * (w * 0.46), cy + h * 0.5 - 0.02, wall_z + fs * 0.12, 0.07, 0.14, 0.20)


def _add_window_x(pb_wood, pb_glass, pb_conc, pb_iron, wall_x, cy, cz, facing_sign,
                  w=1.12, h=1.04, add_chajja=True):
    """Adds a framed glazed window on an X-facing side wall."""
    fs = float(facing_sign)
    ft = 0.06
    pb_glass.add_box(wall_x + fs * 0.015, cy, cz, 0.02, h - ft, w - ft)
    pb_wood.add_box(wall_x + fs * 0.035, cy + h * 0.5 - ft * 0.5, cz, 0.09, ft, w + 0.06)
    pb_wood.add_box(wall_x + fs * 0.035, cy - h * 0.5 + ft * 0.5, cz, 0.09, ft, w + 0.06)
    pb_wood.add_box(wall_x + fs * 0.035, cy, cz - w * 0.5 + ft * 0.5, 0.09, h, ft)
    pb_wood.add_box(wall_x + fs * 0.035, cy, cz + w * 0.5 - ft * 0.5, 0.09, h, ft)
    pb_wood.add_box(wall_x + fs * 0.028, cy, cz, 0.05, h - ft, 0.036)
    pb_wood.add_box(wall_x + fs * 0.028, cy, cz, 0.05, 0.032, w - ft)
    # Rear/side minimal single horizontal grill bar
    pb_iron.add_box(wall_x + fs * 0.048, cy, cz, 0.016, 0.014, w - ft * 1.4)
    pb_conc.add_box(wall_x + fs * 0.10, cy - h * 0.5 - 0.045, cz, 0.22, 0.08, w + 0.20)
    if add_chajja:
        pb_conc.add_box(wall_x + fs * 0.17, cy + h * 0.5 + 0.075, cz, 0.34, 0.085, w + 0.24)
        for sz in (-1.0, 1.0):
            pb_conc.add_box(wall_x + fs * 0.11, cy + h * 0.5 - 0.02, cz + sz * (w * 0.44), 0.18, 0.13, 0.07)


def build_duplex_house_l4():
    """
    Modern two-story rural Bangladeshi duplex home (L4) facing -Z.
    Fits strictly inside the existing MAIN_HOUSE collider XZ (8.6m x 6.0m at offset z=+0.1).
    """
    s = GlbScene()
    m_cream = s.mat(
        "duplex_plaster_cream", color=(0.94, 0.90, 0.82, 1.0), roughness=0.80,
        base_tex="tex_mud_plaster_albedo.jpg", normal_tex="tex_mud_plaster_normal.png", normal_scale=0.42,
    )
    m_sand = s.mat(
        "duplex_plaster_warm", color=(0.84, 0.72, 0.56, 1.0), roughness=0.78,
        base_tex="tex_concrete_albedo.jpg", normal_tex="tex_concrete_normal.png", normal_scale=0.45,
    )
    m_brick = s.mat(
        "duplex_brick_accent", color=(0.82, 0.44, 0.32, 1.0), roughness=0.84,
        base_tex="tex_brick_albedo.jpg", normal_tex="tex_brick_normal.png", normal_scale=0.75,
    )
    m_conc = s.mat(
        "duplex_concrete_trim", color=(0.88, 0.87, 0.84, 1.0), roughness=0.76,
        base_tex="tex_concrete_albedo.jpg", normal_tex="tex_concrete_normal.png", normal_scale=0.50,
    )
    m_plinth = s.mat(
        "duplex_plinth_stone", color=(0.56, 0.55, 0.53, 1.0), roughness=0.84,
        base_tex="tex_stone_albedo.jpg", normal_tex="tex_stone_normal.png", normal_scale=0.65,
    )
    m_wood = s.mat(
        "duplex_teak_wood", color=(0.44, 0.24, 0.12, 1.0), roughness=0.64,
        base_tex="tex_wood_albedo.png", normal_tex="tex_wood_normal.png", normal_scale=0.62,
    )
    m_glass = s.mat(
        "duplex_window_glass", color=(0.14, 0.26, 0.34, 1.0), metallic=0.18, roughness=0.16,
    )
    m_iron = s.mat(
        "duplex_charcoal_iron", color=(0.16, 0.18, 0.20, 1.0), metallic=0.48, roughness=0.42,
    )
    m_tank = s.mat(
        "duplex_water_tank", color=(0.12, 0.36, 0.62, 1.0), roughness=0.38,
    )
    m_foliage = s.mat(
        "duplex_planter_leaf", color=(0.82, 0.94, 0.78, 1.0), roughness=0.84,
        base_tex="tex_foliage_albedo.png",
    )
    m_brass = s.mat(
        "duplex_brass", color=(0.90, 0.72, 0.28, 1.0), metallic=0.52, roughness=0.34,
    )

    n = s.add_node("duplex_house_l4")
    pb_cr = s.prim(n, m_cream)
    pb_sa = s.prim(n, m_sand)
    pb_br = s.prim(n, m_brick)
    pb_co = s.prim(n, m_conc)
    pb_pl = s.prim(n, m_plinth)
    pb_wd = s.prim(n, m_wood)
    pb_gl = s.prim(n, m_glass)
    pb_ir = s.prim(n, m_iron)
    pb_tk = s.prim(n, m_tank)
    pb_fl = s.prim(n, m_foliage)
    pb_bs = s.prim(n, m_brass)

    # 1. Grounded plinth & front entry veranda (y = -0.22..0.46)
    pb_pl.add_box(0.0, 0.12, 0.12, 8.10, 0.68, 5.20, uv_scale=0.8)
    pb_co.add_box(0.0, 0.44, 0.12, 8.22, 0.08, 5.32, uv_scale=0.7)
    # Recessed front porch extension under main door (z = -2.48..-2.84)
    pb_pl.add_box(0.0, 0.12, -2.56, 3.10, 0.68, 0.66, uv_scale=0.9)
    pb_co.add_box(0.0, 0.44, -2.56, 3.22, 0.08, 0.74, uv_scale=0.8)
    # 3 crisp front entry steps
    for si, (sy, sh, sz, sw) in enumerate([
        (0.06, 0.16, -2.92, 2.36),
        (0.22, 0.16, -2.76, 2.26),
        (0.36, 0.14, -2.62, 2.16),
    ]):
        pb_co.add_box(0.0, sy, sz, sw, sh, 0.30, uv_scale=1.0)
        pb_pl.add_box(0.0, sy + sh * 0.48, sz - 0.14, sw + 0.02, 0.03, 0.04)

    # 2. Ground floor massing (y = 0.48..3.32, x in [-3.80, +3.80], z in [-2.20, +2.45])
    pb_cr.add_box(0.0, 1.90, 0.125, 7.60, 2.84, 4.65, uv_scale=0.55)
    # Brick wainscot dado strip around base of ground floor
    pb_br.add_box(0.0, 0.70, -2.21, 7.64, 0.44, 0.06, uv_scale=1.0)
    pb_br.add_box(0.0, 0.70, 2.46, 7.64, 0.44, 0.06, uv_scale=1.0)
    pb_br.add_box(-3.81, 0.70, 0.125, 0.06, 0.44, 4.66, uv_scale=1.0)
    pb_br.add_box(3.81, 0.70, 0.125, 0.06, 0.44, 4.66, uv_scale=1.0)
    # Corner architectural brick pilasters (ground + upper continuity)
    for sx in (-1.0, 1.0):
        for sz_pos in (-2.12, 2.37):
            pb_sa.add_box(sx * 3.74, 1.90, sz_pos, 0.28, 2.86, 0.28, uv_scale=0.9)
            pb_co.add_box(sx * 3.74, 3.24, sz_pos, 0.34, 0.14, 0.34)
    # Front subtle horizontal plaster reveal grooves on ground floor flanking bays
    for gy in (1.28, 2.58, 3.02):
        for sx in (-1.0, 1.0):
            pb_sa.add_box(sx * 2.42, gy, -2.215, 2.26, 0.045, 0.03)

    # Twin square portico columns flanking the main entrance (z = -2.68, x = ±1.28)
    for sx in (-1.0, 1.0):
        cx = sx * 1.28
        _add_beveled_box(pb_br, cx, 0.74, -2.68, 0.40, 0.52, 0.40, bevel=0.03)
        pb_co.add_box(cx, 2.08, -2.68, 0.28, 2.18, 0.28, uv_scale=0.9)
        _add_beveled_box(pb_co, cx, 3.20, -2.68, 0.38, 0.16, 0.38, bevel=0.025)
    # Portico lintel beam
    pb_co.add_box(0.0, 3.16, -2.68, 2.94, 0.24, 0.30)
    # Low planter boxes flanking the portico stairs on the front plinth
    for sx in (-1.0, 1.0):
        px = sx * 2.38
        _add_beveled_box(pb_br, px, 0.68, -2.44, 1.38, 0.38, 0.36, bevel=0.025)
        pb_co.add_box(px, 0.90, -2.44, 1.46, 0.06, 0.42)
        for ox in (-0.42, 0.0, 0.42):
            pb_fl.add_dome(px + ox, 0.92, -2.44, 0.18, 0.22, rings=3, segs=8)

    # Grand double carved teak front door (x = 0, z = -2.20)
    pb_wd.add_box(0.0, 1.56, -2.22, 1.62, 2.16, 0.09, uv_scale=0.9)
    # Door surround molding + transom glass fanlight
    pb_co.add_box(0.0, 2.74, -2.24, 1.88, 0.14, 0.12)
    pb_co.add_box(-0.88, 1.56, -2.23, 0.14, 2.24, 0.10)
    pb_co.add_box(0.88, 1.56, -2.23, 0.14, 2.24, 0.10)
    pb_gl.add_box(0.0, 2.48, -2.255, 1.42, 0.28, 0.02)
    pb_wd.add_box(0.0, 2.48, -2.265, 0.04, 0.28, 0.04)
    # Recessed decorative panels on both door leaves
    for sx in (-1.0, 1.0):
        lx = sx * 0.38
        pb_wd.add_box(lx, 1.00, -2.268, 0.50, 0.62, 0.03)
        pb_wd.add_box(lx, 1.84, -2.268, 0.50, 0.72, 0.03)
        pb_bs.add_cylinder(sx * 0.10, 1.40, -2.29, 0.022, 0.022, 0.22, segs=8)
    # Twin brass porch sconce lamps beside the door
    for sx in (-1.0, 1.0):
        lx = sx * 1.04
        pb_ir.add_box(lx, 2.18, -2.25, 0.10, 0.18, 0.10)
        pb_bs.add_cylinder(lx, 2.02, -2.30, 0.06, 0.08, 0.18, segs=8)
        pb_ir.add_dome(lx, 2.20, -2.30, 0.10, 0.08, rings=4, segs=8)

    # Ground-floor front windows (match mainHouseWindowGlows(4) at ±2.38, y=1.92, z=-2.24)
    _add_window_z(pb_wd, pb_gl, pb_co, pb_ir, -2.38, 1.92, -2.20, -1, w=1.24, h=1.08, add_chajja=True)
    _add_window_z(pb_wd, pb_gl, pb_co, pb_ir, 2.38, 1.92, -2.20, -1, w=1.24, h=1.08, add_chajja=True)
    # Ground-floor rear & side windows
    for rx in (-2.25, 0.0, 2.25):
        _add_window_z(pb_wd, pb_gl, pb_co, pb_ir, rx, 1.92, 2.45, 1, w=1.18, h=1.04, add_chajja=True)
    for sz_pos in (-0.85, 1.15):
        _add_window_x(pb_wd, pb_gl, pb_co, pb_ir, -3.80, 1.92, sz_pos, -1, w=1.08, h=1.00)
        _add_window_x(pb_wd, pb_gl, pb_co, pb_ir, 3.80, 1.92, sz_pos, 1, w=1.08, h=1.00)

    # 3. Inter-story floor slab & cantilevered front balcony slab (y = 3.32..3.60)
    pb_co.add_box(0.0, 3.46, 0.08, 8.12, 0.28, 5.26, uv_scale=0.65)
    pb_sa.add_box(0.0, 3.46, -2.56, 8.16, 0.10, 0.06)
    # Cantilevered balcony deck extending to z = -2.86 across x in [-2.85, +2.85]
    pb_co.add_box(0.0, 3.46, -2.52, 5.84, 0.28, 0.88, uv_scale=0.75)
    pb_br.add_box(0.0, 3.46, -2.96, 5.86, 0.12, 0.06)

    # 4. Upper floor massing (y = 3.60..6.36, x in [-3.65, +3.65], z in [-2.05, +2.35])
    pb_cr.add_box(0.0, 4.98, 0.15, 7.30, 2.76, 4.40, uv_scale=0.55)
    # Terracotta brick feature accent cladding around the upper center bay & vertical fin
    pb_br.add_box(-1.38, 4.98, -2.06, 0.34, 2.76, 0.08, uv_scale=1.0)
    pb_br.add_box(1.38, 4.98, -2.06, 0.34, 2.76, 0.08, uv_scale=1.0)
    pb_sa.add_box(0.0, 6.08, -2.06, 2.98, 0.42, 0.08, uv_scale=0.9)
    # Upper corner pilasters
    for sx in (-1.0, 1.0):
        for sz_pos in (-1.98, 2.28):
            pb_sa.add_box(sx * 3.58, 4.98, sz_pos, 0.26, 2.78, 0.26, uv_scale=0.9)
            pb_co.add_box(sx * 3.58, 6.26, sz_pos, 0.32, 0.14, 0.32)
    # Upper front subtle horizontal accent bands
    for gy in (4.30, 5.66):
        for sx in (-1.0, 1.0):
            pb_sa.add_box(sx * 2.50, gy, -2.065, 1.88, 0.04, 0.03)

    # Upper front flanking windows (match mainHouseWindowGlows(4) at ±2.38, y=5.04, z=-2.09)
    _add_window_z(pb_wd, pb_gl, pb_co, pb_ir, -2.38, 5.04, -2.05, -1, w=1.18, h=1.06, add_chajja=True)
    _add_window_z(pb_wd, pb_gl, pb_co, pb_ir, 2.38, 5.04, -2.05, -1, w=1.18, h=1.06, add_chajja=True)
    # Upper center balcony glazed French doors (match mainHouseWindowGlows(4) at ±0.58, y=4.90, z=-2.09)
    _add_window_z(pb_wd, pb_gl, pb_co, pb_ir, -0.58, 4.82, -2.05, -1, w=0.98, h=2.04, add_chajja=False, panes_x=2, panes_y=3)
    _add_window_z(pb_wd, pb_gl, pb_co, pb_ir, 0.58, 4.82, -2.05, -1, w=0.98, h=2.04, add_chajja=False, panes_x=2, panes_y=3)
    pb_wd.add_box(0.0, 4.82, -2.08, 0.10, 2.12, 0.09)
    pb_co.add_box(0.0, 5.90, -2.14, 2.26, 0.10, 0.22)
    # Upper rear & side windows
    for rx in (-2.15, 0.0, 2.15):
        _add_window_z(pb_wd, pb_gl, pb_co, pb_ir, rx, 5.04, 2.35, 1, w=1.14, h=1.02, add_chajja=True)
    for sz_pos in (-0.75, 1.05):
        _add_window_x(pb_wd, pb_gl, pb_co, pb_ir, -3.65, 5.04, sz_pos, -1, w=1.04, h=0.98)
        _add_window_x(pb_wd, pb_gl, pb_co, pb_ir, 3.65, 5.04, sz_pos, 1, w=1.04, h=0.98)

    # 5. Upper cantilevered front balcony balustrade, piers, handrail & planters (z = -2.86)
    bz = -2.86
    # Base curb
    pb_co.add_box(0.0, 3.70, bz, 5.68, 0.20, 0.18)
    for sx in (-1.0, 1.0):
        pb_co.add_box(sx * 2.80, 3.70, -2.44, 0.18, 0.20, 0.84)
    # 4 vertical piers along front balcony rail (inner 2 rise full height to support roof canopy!)
    for px in (-2.80, -1.28, 1.28, 2.80):
        _add_beveled_box(pb_co, px, 4.10, bz, 0.26, 0.96, 0.26, bevel=0.025)
    for sx in (-1.0, 1.0):
        px = sx * 1.28
        pb_co.add_box(px, 5.44, bz, 0.22, 1.84, 0.22)
        pb_br.add_box(px, 5.44, bz - 0.115, 0.10, 1.72, 0.03)
    # Top teak handrail & lower steel rail
    pb_wd.add_box(0.0, 4.58, bz, 5.74, 0.075, 0.14)
    pb_ir.add_box(0.0, 3.88, bz, 5.52, 0.03, 0.03)
    pb_ir.add_box(0.0, 4.46, bz, 5.52, 0.03, 0.03)
    for sx in (-1.0, 1.0):
        pb_wd.add_box(sx * 2.80, 4.58, -2.44, 0.14, 0.075, 0.86)
        pb_ir.add_box(sx * 2.80, 3.88, -2.44, 0.03, 0.03, 0.78)
        pb_ir.add_box(sx * 2.80, 4.46, -2.44, 0.03, 0.03, 0.78)
        for sz_i in range(4):
            zz = -2.72 + sz_i * 0.20
            pb_ir.add_box(sx * 2.80, 4.18, zz, 0.032, 0.76, 0.032)
    # Turned balusters across the 3 front spans (crisp square-profile wrought iron with brass collars)
    for span_a, span_b, cnt in [(-2.60, -1.46, 6), (-1.10, 1.10, 11), (1.46, 2.60, 6)]:
        for i in range(cnt):
            t = i / max(1, cnt - 1)
            bx = span_a + (span_b - span_a) * t
            pb_ir.add_box(bx, 4.18, bz, 0.032, 0.76, 0.032)
            if i % 2 == 0:
                pb_bs.add_box(bx, 4.18, bz, 0.052, 0.08, 0.052)
    # Twin balcony hanging flower planters
    for sx in (-1.0, 1.0):
        px = sx * 2.04
        pb_br.add_box(px, 4.34, bz - 0.14, 0.78, 0.18, 0.18)
        for ox in (-0.22, 0.0, 0.22):
            pb_fl.add_dome(px + ox, 4.43, bz - 0.14, 0.13, 0.15, rings=3, segs=6)

    # 6. Roof slab, overhang & parapet wall (y = 6.36..7.42)
    pb_co.add_box(0.0, 6.50, -0.02, 8.04, 0.28, 5.26, uv_scale=0.65)
    pb_co.add_box(0.0, 6.50, -2.56, 3.16, 0.28, 0.88, uv_scale=0.75)  # center canopy over balcony
    pb_sa.add_box(0.0, 6.50, -2.66, 8.08, 0.10, 0.05)
    # Rooftop floor screed
    pb_pl.add_box(0.0, 6.65, 0.12, 7.20, 0.05, 4.30, uv_scale=0.6)
    # Parapet walls around perimeter
    pb_cr.add_box(0.0, 7.02, -2.14, 7.36, 0.76, 0.22, uv_scale=0.7)
    pb_cr.add_box(0.0, 7.02, 2.38, 7.36, 0.76, 0.22, uv_scale=0.7)
    pb_cr.add_box(-3.60, 7.02, 0.12, 0.22, 0.76, 4.52, uv_scale=0.7)
    pb_cr.add_box(3.60, 7.02, 0.12, 0.22, 0.76, 4.52, uv_scale=0.7)
    # Decorative brick frieze & charcoal vent slots along front parapet
    pb_br.add_box(0.0, 7.04, -2.26, 7.16, 0.22, 0.05, uv_scale=1.1)
    for vx in (-2.5, -1.9, -0.5, 0.0, 0.5, 1.9, 2.5):
        pb_ir.add_box(vx, 7.04, -2.29, 0.28, 0.08, 0.03)
    # Molded parapet coping cap
    pb_co.add_box(0.0, 7.44, -2.14, 7.52, 0.10, 0.32)
    pb_co.add_box(0.0, 7.44, 2.38, 7.52, 0.10, 0.32)
    pb_co.add_box(-3.60, 7.44, 0.12, 0.32, 0.10, 4.68)
    pb_co.add_box(3.60, 7.44, 0.12, 0.32, 0.10, 4.68)
    # 8 rooftop parapet piers with caps & brass/concrete finials
    piers = [
        (-3.60, -2.14), (-1.28, -2.14), (1.28, -2.14), (3.60, -2.14),
        (-3.60, 2.38), (3.60, 2.38), (-3.60, 0.12), (3.60, 0.12),
    ]
    for px, pz in piers:
        _add_beveled_box(pb_br, px, 7.12, pz, 0.38, 0.96, 0.38, bevel=0.03)
        pb_co.add_box(px, 7.64, pz, 0.48, 0.10, 0.48)
        pb_co.add_dome(px, 7.69, pz, 0.14, 0.14, rings=3, segs=6)

    # 7. Rooftop stairhead cabin (cilekotha) & iconic overhead blue water tank
    sx_c, sz_c = 1.92, 0.96
    pb_cr.add_box(sx_c, 7.68, sz_c, 2.36, 2.08, 2.16, uv_scale=0.65)
    pb_co.add_box(sx_c, 8.78, sz_c, 2.74, 0.18, 2.54, uv_scale=0.7)
    pb_sa.add_box(sx_c, 8.58, sz_c, 2.42, 0.12, 2.22)
    # Small roof-access door facing -Z
    pb_wd.add_box(sx_c, 7.56, sz_c - 1.09, 0.92, 1.76, 0.06)
    pb_co.add_box(sx_c, 8.50, sz_c - 1.18, 1.12, 0.08, 0.24)
    # Overhead cylindrical blue water tank on 4 short concrete piers atop cilekotha
    for ox in (-0.38, 0.38):
        for oz in (-0.38, 0.38):
            pb_co.add_box(sx_c + ox, 9.02, sz_c + oz, 0.18, 0.32, 0.18)
    pb_co.add_box(sx_c, 9.20, sz_c, 1.18, 0.10, 1.18)
    pb_tk.add_cylinder(sx_c, 9.25, sz_c, 0.50, 0.48, 0.98, segs=12)
    pb_tk.add_cylinder(sx_c, 9.52, sz_c, 0.525, 0.525, 0.06, segs=12)
    pb_tk.add_cylinder(sx_c, 9.90, sz_c, 0.52, 0.52, 0.06, segs=12)
    pb_tk.add_dome(sx_c, 10.23, sz_c, 0.48, 0.16, rings=3, segs=12)
    pb_ir.add_cylinder(sx_c, 10.37, sz_c, 0.18, 0.18, 0.07, segs=8)
    # Outlet plumbing pipe down stairhead edge
    _add_tube_path(pb_ir, [(sx_c - 0.50, 9.34, sz_c), (sx_c - 1.24, 9.34, sz_c), (sx_c - 1.24, 6.72, sz_c)], 0.032, segs=8)

    # 8. Rooftop open timber shade pergola on west terrace (x = -1.65, z = -0.15)
    pg_x = (-2.95, -0.35)
    pg_z = (-1.40, 1.10)
    for cx in pg_x:
        for cz in pg_z:
            pb_co.add_box(cx, 6.80, cz, 0.28, 0.28, 0.28)
            pb_wd.add_box(cx, 7.80, cz, 0.16, 1.88, 0.16)
    for cz in pg_z:
        pb_wd.add_box(-1.65, 8.78, cz, 2.94, 0.15, 0.16)
    for li in range(9):
        lx = -3.00 + li * (2.70 / 8.0)
        pb_wd.add_box(lx, 8.92, -0.15, 0.08, 0.10, 2.90)

    # 9. Front facade decorative vertical timber louver fins (flanking upper windows)
    for sx in (-1.0, 1.0):
        base_x = sx * 3.16
        for fi in range(4):
            fx = base_x + sx * fi * 0.08
            pb_wd.add_box(fx, 4.98, -2.09, 0.035, 2.48, 0.08)

    return s.export(os.path.join(BLD_DIR, "duplex_house_l4.glb"))


def build_bike_shed():
    """
    Open-front, open-side modern rural tin-and-steel motorbike parking shelter centered at (0, 0, 0).
    Bike parks at (0, 0, 0) facing -Z with generous clearance to all 4 corner posts (±1.35, ±1.50)
    and rear low lattice screen (z = +1.50).
    """
    s = GlbScene()
    m_conc = s.mat(
        "shed_concrete", color=(0.82, 0.80, 0.76, 1.0), roughness=0.82,
        base_tex="tex_concrete_albedo.jpg", normal_tex="tex_concrete_normal.png", normal_scale=0.60,
    )
    m_brick = s.mat(
        "shed_brick", color=(0.84, 0.48, 0.36, 1.0), roughness=0.84,
        base_tex="tex_brick_albedo.jpg", normal_tex="tex_brick_normal.png", normal_scale=0.72,
    )
    m_tin = s.mat(
        "shed_tin_roof", color=(0.24, 0.48, 0.38, 1.0), metallic=0.24, roughness=0.50,
        base_tex="tex_tin_albedo.jpg", normal_tex="tex_tin_normal.png", normal_scale=0.82,
    )
    m_iron = s.mat(
        "shed_steel_dark", color=(0.18, 0.21, 0.24, 1.0), metallic=0.54, roughness=0.40,
    )
    m_wood = s.mat(
        "shed_timber", color=(0.56, 0.34, 0.18, 1.0), roughness=0.70,
        base_tex="tex_wood_albedo.png", normal_tex="tex_wood_normal.png", normal_scale=0.62,
    )
    m_stripe = s.mat(
        "shed_paint_yellow", color=(0.94, 0.78, 0.26, 1.0), roughness=0.55,
    )
    m_lamp = s.mat(
        "shed_lamp_lens", color=(0.96, 0.96, 0.92, 1.0), roughness=0.25,
    )

    n = s.add_node("bike_shed")
    pb_co = s.prim(n, m_conc)
    pb_br = s.prim(n, m_brick)
    pb_tn = s.prim(n, m_tin)
    pb_ir = s.prim(n, m_iron)
    pb_wd = s.prim(n, m_wood)
    pb_st = s.prim(n, m_stripe)
    pb_lm = s.prim(n, m_lamp)

    # 1. Grounded concrete parking pad (rests above courtyard 0.045m lift)
    pb_co.add_box(0.0, 0.0, 0.0, 3.16, 0.15, 3.44, uv_scale=0.75)
    # Beveled drive-in entry apron at front (-Z), sloping down toward courtyard (-Z)
    _add_tilted_box_x(pb_co, 0.0, 0.042, -1.84, 2.48, 0.06, 0.28, pitch_rad=-0.22, uv_scale=0.9)
    # Painted parking bay markings & rear rubber/concrete wheel-stop block (behind bike rear wheel)
    pb_st.add_box(-0.92, 0.080, -0.15, 0.07, 0.008, 2.55)
    pb_st.add_box(0.92, 0.080, -0.15, 0.07, 0.008, 2.55)
    pb_st.add_box(0.0, 0.080, 1.12, 1.91, 0.008, 0.07)
    _add_beveled_box(pb_co, 0.0, 0.125, 1.24, 1.26, 0.08, 0.14, bevel=0.015)
    for sx in (-0.36, 0.36):
        pb_st.add_box(sx, 0.172, 1.24, 0.26, 0.01, 0.13)

    # 2. 4 brick-pedestal corner posts (taller at front -Z, lower at rear +Z for rain runoff)
    front_h = 2.52
    rear_h = 2.20
    post_x = (-1.35, 1.35)
    post_z = (-1.50, 1.50)
    slope_pitch = math.atan2(front_h - rear_h, 3.00)  # positive tilts +Z downward in _add_tilted_box_x

    def roof_y_at(z: float) -> float:
        t = (z + 1.50) / 3.00
        return front_h + (rear_h - front_h) * t

    for px in post_x:
        for pz in post_z:
            top_y = roof_y_at(pz)
            _add_beveled_box(pb_br, px, 0.24, pz, 0.34, 0.36, 0.34, bevel=0.025)
            pb_co.add_box(px, 0.45, pz, 0.40, 0.06, 0.40)
            pb_ir.add_box(px, 0.50, pz, 0.22, 0.035, 0.22)
            # 4 anchor bolt heads
            for bx in (-0.075, 0.075):
                for bz in (-0.075, 0.075):
                    pb_ir.add_cylinder(px + bx, 0.515, pz + bz, 0.014, 0.014, 0.025, segs=6)
            pb_ir.add_cylinder(px, 0.51, pz, 0.062, 0.056, top_y - 0.51, segs=12)
            # Decorative capital collar
            pb_ir.add_cylinder(px, top_y - 0.08, pz, 0.082, 0.082, 0.06, segs=10)
            # Diagonal knee braces along X and Z
            dx_in = -0.36 if px > 0 else 0.36
            dz_in = -0.38 if pz > 0 else 0.38
            _add_angled_cyl(pb_ir, (px, top_y - 0.40, pz), (px + dx_in, top_y - 0.05, pz), 0.022, 0.022, segs=8)
            _add_angled_cyl(pb_ir, (px, top_y - 0.40, pz), (px, roof_y_at(pz + dz_in) - 0.05, pz + dz_in), 0.022, 0.022, segs=8)

    # 3. Roof steel framing: front/rear transverse beams, side sloped rafters, 7 purlins
    pb_ir.add_box(0.0, front_h - 0.04, -1.50, 2.90, 0.10, 0.09)
    pb_ir.add_box(0.0, rear_h - 0.04, 1.50, 2.90, 0.10, 0.09)
    for px in post_x:
        _add_angled_cyl(pb_ir, (px, roof_y_at(-1.82) - 0.02, -1.82), (px, roof_y_at(1.82) - 0.02, 1.82), 0.042, 0.042, segs=10)
        # Side slender truss sub-chord + struts
        _add_angled_cyl(pb_ir, (px, roof_y_at(-1.40) - 0.18, -1.40), (px, roof_y_at(1.40) - 0.18, 1.40), 0.022, 0.022, segs=8)
        for sz in (-0.95, 0.0, 0.95):
            _add_angled_cyl(pb_ir, (px, roof_y_at(sz) - 0.18, sz), (px, roof_y_at(sz) - 0.02, sz), 0.018, 0.018, segs=6)
    for pi in range(7):
        pz = -1.74 + pi * (3.48 / 6.0)
        py = roof_y_at(pz) + 0.025
        pb_ir.add_box(0.0, py, pz, 3.24, 0.045, 0.055)

    # 4. Sloped corrugated tin roof sheet + raised seam ribs + fascia + rear rainwater gutter
    mid_y = (front_h + rear_h) * 0.5 + 0.075
    _add_tilted_box_x(pb_tn, 0.0, mid_y, 0.0, 3.44, 0.045, 3.92, pitch_rad=slope_pitch, uv_scale=0.85)
    for ri in range(15):
        rx = -1.61 + ri * (3.22 / 14.0)
        _add_tilted_box_x(pb_tn, rx, mid_y + 0.032, 0.0, 0.055, 0.028, 3.94, pitch_rad=slope_pitch, uv_scale=0.9)
    # Clean perimeter fascia trim boards
    pb_ir.add_box(0.0, roof_y_at(-1.95) + 0.06, -1.96, 3.48, 0.11, 0.04)
    pb_ir.add_box(0.0, roof_y_at(1.95) + 0.06, 1.96, 3.48, 0.11, 0.04)
    for sx in (-1.0, 1.0):
        _add_tilted_box_x(pb_ir, sx * 1.72, mid_y, 0.0, 0.045, 0.11, 3.96, pitch_rad=slope_pitch)
    # Rear gutter trough & slim downspout along SE post (1.35, 1.50)
    gy = roof_y_at(1.96) + 0.01
    pb_ir.add_cylinder(0.0, gy, 2.02, 0.04, 0.04, 0.04, segs=6)  # cap anchor
    _add_angled_cyl(pb_ir, (-1.68, gy, 2.02), (1.68, gy, 2.02), 0.042, 0.042, segs=8)
    _add_tube_path(pb_ir, [(1.46, gy, 2.02), (1.46, gy - 0.14, 1.62), (1.46, 0.16, 1.62), (1.46, 0.10, 1.78)], 0.028, segs=8)

    # Under-roof slim LED tube fixture near front beam
    pb_ir.add_box(0.0, front_h - 0.10, -1.32, 0.96, 0.035, 0.065)
    pb_lm.add_box(0.0, front_h - 0.125, -1.32, 0.88, 0.02, 0.04)

    # 5. Rear decorative brick dwarf wall & open timber slat privacy screen (z = +1.50)
    pb_br.add_box(0.0, 0.30, 1.50, 2.42, 0.44, 0.16, uv_scale=1.0)
    pb_co.add_box(0.0, 0.54, 1.50, 2.50, 0.06, 0.22)
    pb_ir.add_box(0.0, 0.64, 1.50, 2.56, 0.04, 0.04)
    pb_ir.add_box(0.0, 1.32, 1.50, 2.56, 0.04, 0.04)
    pb_ir.add_box(0.0, 1.98, 1.50, 2.56, 0.04, 0.04)
    for si in range(13):
        sx = -1.14 + si * (2.28 / 12.0)
        pb_wd.add_box(sx, 1.31, 1.50, 0.09, 1.34, 0.028, uv_scale=1.0)
    # Small timber wall-mounted helmet/gear shelf & 3 hooks inside rear screen (z = +1.36)
    pb_wd.add_box(0.0, 1.48, 1.36, 1.06, 0.045, 0.22)
    for hx in (-0.34, 0.0, 0.34):
        _add_angled_cyl(pb_ir, (hx, 1.38, 1.45), (hx, 1.34, 1.35), 0.014, 0.014, segs=6)

    # Subtle side decorative top louver strips between posts (leaves sides wide open below y = 2.02)
    for sx in (-1.0, 1.0):
        px = sx * 1.35
        for zi in range(5):
            zz = -1.00 + zi * 0.50
            pb_wd.add_box(px, roof_y_at(zz) - 0.10, zz, 0.025, 0.12, 0.36)

    return s.export(os.path.join(BLD_DIR, "bike_shed.glb"))


def build_solar_street_light():
    """
    Rural Bangladeshi roadside solar LED street light (~5.1m tall).
    Luminaire bracket extends toward +Z; emissive diffuser lens is at (0, 4.42, 0.86)
    with material name 'solar_lamp_glow' and emissiveFactor initialized to [0, 0, 0].
    """
    s = GlbScene()
    m_conc = s.mat(
        "solar_plinth_conc", color=(0.80, 0.78, 0.74, 1.0), roughness=0.84,
        base_tex="tex_concrete_albedo.jpg", normal_tex="tex_concrete_normal.png", normal_scale=0.55,
    )
    m_pole = s.mat(
        "solar_galv_steel", color=(0.70, 0.73, 0.76, 1.0), metallic=0.42, roughness=0.38,
    )
    m_dark = s.mat(
        "solar_dark_metal", color=(0.18, 0.20, 0.23, 1.0), metallic=0.52, roughness=0.42,
    )
    m_panel = s.mat(
        "solar_pv_cell", color=(0.08, 0.16, 0.34, 1.0), metallic=0.22, roughness=0.20,
    )
    m_grid = s.mat(
        "solar_pv_frame", color=(0.82, 0.85, 0.88, 1.0), metallic=0.48, roughness=0.34,
    )
    m_glow = s.mat(
        "solar_lamp_glow", color=(0.94, 0.96, 0.92, 1.0), roughness=0.22,
    )
    _set_emissive(s, m_glow, (0.0, 0.0, 0.0))

    n = s.add_node("solar_street_light")
    pb_co = s.prim(n, m_conc)
    pb_pl = s.prim(n, m_pole)
    pb_dk = s.prim(n, m_dark)
    pb_pv = s.prim(n, m_panel)
    pb_gr = s.prim(n, m_grid)
    pb_gl = s.prim(n, m_glow)

    # 1. Grounded concrete octagonal plinth + steel base flange + 4 anchor bolts
    pb_co.add_cylinder(0.0, -0.28, 0.0, 0.28, 0.22, 0.68, segs=8)
    pb_co.add_cylinder(0.0, 0.40, 0.0, 0.24, 0.20, 0.06, segs=8)
    pb_dk.add_cylinder(0.0, 0.46, 0.0, 0.17, 0.17, 0.035, segs=8)
    for k in range(4):
        ang = k * math.pi * 0.5 + math.pi * 0.25
        bx, bz = math.cos(ang) * 0.125, math.sin(ang) * 0.125
        pb_pl.add_cylinder(bx, 0.49, bz, 0.014, 0.014, 0.032, segs=6)
    # 4 vertical triangular-look base gusset ribs
    for k in range(4):
        ang = k * math.pi * 0.5
        _add_angled_cyl(pb_dk, (math.cos(ang) * 0.145, 0.49, math.sin(ang) * 0.145),
                        (math.cos(ang) * 0.072, 0.72, math.sin(ang) * 0.072), 0.016, 0.014, segs=6)

    # 2. Tapered galvanized steel mast pole (y = 0.49..4.68) with collar rings
    pb_pl.add_cylinder(0.0, 0.49, 0.0, 0.078, 0.050, 4.19, segs=12)
    for cy, cr in [(1.10, 0.082), (2.40, 0.074), (3.76, 0.066), (4.62, 0.064)]:
        pb_dk.add_cylinder(0.0, cy, 0.0, cr, cr, 0.055, segs=12)
    # Inspection access hatch on lower pole (+Z)
    pb_dk.add_box(0.0, 1.38, 0.068, 0.07, 0.26, 0.025)
    # Weatherproof LiFePO4 battery & charge-controller box mounted at y = 2.95 on rear (-Z)
    _add_beveled_box(pb_dk, 0.0, 2.98, -0.18, 0.30, 0.42, 0.20, bevel=0.015)
    pb_gr.add_box(0.0, 2.98, -0.285, 0.24, 0.34, 0.012)
    pb_dk.add_box(0.0, 3.10, -0.295, 0.18, 0.05, 0.01)
    for by in (2.82, 3.14):
        pb_gr.add_cylinder(0.0, by, 0.0, 0.074, 0.074, 0.025, segs=10)
        pb_gr.add_box(0.0, by + 0.012, -0.10, 0.18, 0.025, 0.18)

    # 3. Curved tubular goose-neck luminaire bracket arm extending toward +Z + gusset strut
    arm_pts = []
    for k in range(10):
        t = k / 9.0
        az = 0.04 + 0.72 * t
        ay = 4.14 + math.sin(t * math.pi * 0.56) * 0.40
        arm_pts.append((0.0, ay, az))
    _add_tube_path(pb_pl, arm_pts, radius=0.030, segs=10, cap_ends=True)
    _add_angled_cyl(pb_dk, (0.0, 3.78, 0.04), (0.0, 4.35, 0.40), 0.018, 0.018, segs=8)
    # Mounting collar sleeve at arm root
    pb_dk.add_cylinder(0.0, 4.08, 0.0, 0.072, 0.072, 0.12, segs=12)

    # 4. Sleek die-cast aluminum LED cobra-head luminaire at (0, 4.49, 0.88)
    _add_beveled_box(pb_dk, 0.0, 4.50, 0.88, 0.28, 0.075, 0.46, bevel=0.018)
    # Cooling fins along top of LED housing
    for fi in range(6):
        fx = -0.10 + fi * 0.04
        pb_gr.add_box(fx, 4.558, 0.88, 0.012, 0.024, 0.38)
    # Rear neck clamp
    pb_pl.add_cylinder(0.0, 4.48, 0.64, 0.038, 0.038, 0.05, segs=8)
    # Glowing downward-facing LED diffuser lens (material 'solar_lamp_glow')
    pb_gl.add_box(0.0, 4.425, 0.89, 0.22, 0.028, 0.36)
    pb_gr.add_box(0.0, 4.442, 0.89, 0.26, 0.018, 0.40)

    # 5. Top tilting photovoltaic solar panel assembly (tilted 24 deg toward +Z)
    tilt = math.radians(24.0)
    pb_dk.add_cylinder(0.0, 4.66, 0.0, 0.068, 0.056, 0.22, segs=10)
    # Twin A-frame mounting struts
    for sx in (-0.22, 0.22):
        _add_angled_cyl(pb_dk, (0.0, 4.78, 0.0), (sx, 4.94, -0.14), 0.016, 0.016, segs=6)
        _add_angled_cyl(pb_dk, (0.0, 4.78, 0.0), (sx, 4.86, 0.14), 0.016, 0.016, segs=6)
    _add_tilted_box_x(pb_dk, 0.0, 4.92, 0.0, 0.62, 0.03, 0.06, tilt)
    # Aluminum perimeter frame + deep navy-indigo silicon surface
    pw, pd = 0.88, 0.58
    py_c, pz_c = 4.96, -0.02
    _add_tilted_box_x(pb_gr, 0.0, py_c, pz_c, pw, 0.038, pd, tilt)
    _add_tilted_box_x(pb_pv, 0.0, py_c + 0.014, pz_c + 0.006, pw - 0.06, 0.018, pd - 0.06, tilt)
    # Crisp silver busbar cell grid lines on panel face
    cp, sp = math.cos(tilt), math.sin(tilt)
    ny_up, nz_up = cp, sp
    ty_z, tz_z = -sp, cp
    for gx in (-0.26, -0.09, 0.09, 0.26):
        _add_tilted_box_x(pb_gr, gx, py_c + ny_up * 0.025, pz_c + nz_up * 0.025, 0.010, 0.005, pd - 0.06, tilt)
    for gz in (-0.16, 0.0, 0.16):
        _add_tilted_box_x(pb_gr, 0.0, py_c + ny_up * 0.025 + ty_z * gz, pz_c + nz_up * 0.025 + tz_z * gz,
                          pw - 0.06, 0.005, 0.010, tilt)
    # Rear conduit loop into pole cap
    _add_tube_path(pb_dk, [(0.08, 4.92, -0.10), (0.11, 4.78, -0.08), (0.04, 4.70, -0.02)], 0.011, segs=6)

    return s.export(os.path.join(STRUCT_DIR, "solar_street_light.glb"))


def verify_glb(path: str) -> None:
    with open(path, "rb") as f:
        hdr = f.read(12)
    magic, ver, length = struct.unpack("<III", hdr)
    actual = os.path.getsize(path)
    assert magic == 0x46546C67, f"Bad glTF magic in {path}"
    assert ver == 2, f"Bad glTF version {ver} in {path}"
    assert length == actual, f"Length mismatch in {path}: header={length} actual={actual}"


def main() -> None:
    os.makedirs(BLD_DIR, exist_ok=True)
    os.makedirs(STRUCT_DIR, exist_ok=True)
    jobs = [
        ("buildings/duplex_house_l4.glb", build_duplex_house_l4),
        ("buildings/bike_shed.glb", build_bike_shed),
        ("structures/solar_street_light.glb", build_solar_street_light),
    ]
    for rel, fn in jobs:
        tris, size = fn()
        full = os.path.join(MOD_DIR, rel)
        verify_glb(full)
        print(f"  {rel:36s} -> {tris:6d} tris, {size / 1024.0:7.1f} KB")


if __name__ == "__main__":
    main()
