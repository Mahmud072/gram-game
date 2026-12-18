#!/usr/bin/env python3
"""
Milestone 8 Step 4 higher-detail procedural 3D asset generator for Amar Gram (আমার গ্রাম).

Generates 5 binary glTF 2.0 (.glb) meshes (~1,200-2,500 triangles each) reusing existing 512px
PBR albedo & tangent-space normal maps from app/src/main/assets/textures/:
  - models/tools/tool_boat_paddle.glb : carved wooden Bengali dingi boitha (grip at origin, +Z blade)
  - models/tools/prop_egg_basket.glb  : woven bamboo egg basket with straw nest & 7 eggs (handle at origin)
  - models/tools/prop_milk_pail.glb   : ribbed galvanized tin milk pail with brass lugs & milk surface
  - models/props/prop_hay_bundle.glb  : tied golden paddy-straw sheaf (ground origin y = 0)
  - models/props/prop_feed_scatter.glb: organic scattered golden grain/pellet feed patch (y = 0)

Does NOT overwrite any existing Milestone 1-8 Step 1-3 assets.
"""

from __future__ import annotations

import math
import os
import random
import struct
import sys

SCRIPT_DIR = os.path.dirname(os.path.abspath(__file__))
if SCRIPT_DIR not in sys.path:
    sys.path.insert(0, SCRIPT_DIR)

from generate_starter_assets import MOD_DIR, GlbScene, v_norm  # noqa: E402
from generate_milestone8_bike_assets import _add_angled_cyl  # noqa: E402

TOOLS_DIR = os.path.join(MOD_DIR, "tools")
PROPS_DIR = os.path.join(MOD_DIR, "props")
TWO_PI = math.pi * 2.0


def _add_torus(pb, cx, cy, cz, major_r, minor_r, maj_segs=24, min_segs=10, axis="y"):
    """Adds a smooth torus centered at (cx, cy, cz) around axis 'x', 'y', or 'z'."""
    rings = []
    for i in range(maj_segs + 1):
        u = (i / maj_segs) * TWO_PI
        cu, su = math.cos(u), math.sin(u)
        ring = []
        for j in range(min_segs + 1):
            v = (j / min_segs) * TWO_PI
            cv, sv = math.cos(v), math.sin(v)
            r = major_r + minor_r * cv
            if axis == "y":
                px, py, pz = r * cu, minor_r * sv, r * su
                nx, ny, nz = cv * cu, sv, cv * su
            elif axis == "z":
                px, py, pz = r * cu, r * su, minor_r * sv
                nx, ny, nz = cv * cu, cv * su, sv
            else:  # 'x'
                px, py, pz = minor_r * sv, r * cu, r * su
                nx, ny, nz = sv, cv * cu, cv * su
            ring.append(pb.add_vert((cx + px, cy + py, cz + pz), v_norm((nx, ny, nz)), (i / maj_segs * 4.0, j / min_segs)))
        rings.append(ring)
    for i in range(maj_segs):
        for j in range(min_segs):
            a = rings[i][j]
            b = rings[i + 1][j]
            c = rings[i + 1][j + 1]
            d = rings[i][j + 1]
            if axis == "y":
                pb.idx.extend((a, c, b, a, d, c))
            else:
                pb.idx.extend((a, b, c, a, c, d))


def _add_lathe_z(pb, profile, segs=18, cap_start=True, cap_end=True, uv_v_scale=1.0):
    """Revolves a list of (z, radius) points around the Z axis (for paddle shaft & collars)."""
    rings = []
    n_pts = len(profile)
    for i, (z, r) in enumerate(profile):
        z_prev, r_prev = profile[max(0, i - 1)]
        z_next, r_next = profile[min(n_pts - 1, i + 1)]
        dz = z_next - z_prev
        dr = r_next - r_prev
        # Outward normal in (r, z) plane is (dz, -dr)
        nr, nz = dz, -dr
        nl = math.hypot(nr, nz)
        if nl < 1e-6:
            nr, nz = 1.0, 0.0
        else:
            nr, nz = nr / nl, nz / nl
        ring = []
        v = z * uv_v_scale
        for s in range(segs + 1):
            a = (s / segs) * TWO_PI
            ca, sa = math.cos(a), math.sin(a)
            ring.append(pb.add_vert((ca * r, sa * r, z), v_norm((ca * nr, sa * nr, nz)), (s / segs, v)))
        rings.append(ring)
    for i in range(n_pts - 1):
        for s in range(segs):
            a = rings[i][s]
            b = rings[i + 1][s]
            c = rings[i + 1][s + 1]
            d = rings[i][s + 1]
            pb.idx.extend((a, b, c, a, c, d))
    if cap_start and profile[0][1] > 1e-4:
        z0, r0 = profile[0]
        c_idx = pb.add_vert((0.0, 0.0, z0), (0.0, 0.0, -1.0), (0.5, 0.5))
        for s in range(segs):
            a0 = (s / segs) * TWO_PI
            a1 = ((s + 1) / segs) * TWO_PI
            v0 = pb.add_vert((math.cos(a0) * r0, math.sin(a0) * r0, z0), (0.0, 0.0, -1.0), (0.5 + 0.5 * math.cos(a0), 0.5 + 0.5 * math.sin(a0)))
            v1 = pb.add_vert((math.cos(a1) * r0, math.sin(a1) * r0, z0), (0.0, 0.0, -1.0), (0.5 + 0.5 * math.cos(a1), 0.5 + 0.5 * math.sin(a1)))
            pb.idx.extend((c_idx, v1, v0))
    if cap_end and profile[-1][1] > 1e-4:
        z1, r1 = profile[-1]
        c_idx = pb.add_vert((0.0, 0.0, z1), (0.0, 0.0, 1.0), (0.5, 0.5))
        for s in range(segs):
            a0 = (s / segs) * TWO_PI
            a1 = ((s + 1) / segs) * TWO_PI
            v0 = pb.add_vert((math.cos(a0) * r1, math.sin(a0) * r1, z1), (0.0, 0.0, 1.0), (0.5 + 0.5 * math.cos(a0), 0.5 + 0.5 * math.sin(a0)))
            v1 = pb.add_vert((math.cos(a1) * r1, math.sin(a1) * r1, z1), (0.0, 0.0, 1.0), (0.5 + 0.5 * math.cos(a1), 0.5 + 0.5 * math.sin(a1)))
            pb.idx.extend((c_idx, v0, v1))


def _add_lathe_y(pb, profile, segs=24, cap_bottom=True, cap_top=True, uv_v_scale=1.0, flip_normals=False):
    """Revolves a list of (y, radius) points around the Y axis (bottom to top)."""
    rings = []
    n_pts = len(profile)
    for i, (y, r) in enumerate(profile):
        y_prev, r_prev = profile[max(0, i - 1)]
        y_next, r_next = profile[min(n_pts - 1, i + 1)]
        dy = y_next - y_prev
        dr = r_next - r_prev
        nr, ny = dy, -dr
        if flip_normals:
            nr, ny = -nr, -ny
        nl = math.hypot(nr, ny)
        if nl < 1e-6:
            nr, ny = (-1.0 if flip_normals else 1.0), 0.0
        else:
            nr, ny = nr / nl, ny / nl
        ring = []
        v = y * uv_v_scale
        for s in range(segs + 1):
            a = (s / segs) * TWO_PI
            ca, sa = math.cos(a), math.sin(a)
            ring.append(pb.add_vert((ca * r, y, sa * r), v_norm((ca * nr, ny, sa * nr)), (s / segs * 2.0, v)))
        rings.append(ring)
    for i in range(n_pts - 1):
        for s in range(segs):
            a = rings[i][s]
            b = rings[i + 1][s]
            c = rings[i + 1][s + 1]
            d = rings[i][s + 1]
            if flip_normals:
                pb.idx.extend((a, b, c, a, c, d))
            else:
                pb.idx.extend((a, c, b, a, d, c))
    if cap_bottom and profile[0][1] > 1e-4:
        y0, r0 = profile[0]
        c_idx = pb.add_vert((0.0, y0, 0.0), (0.0, -1.0, 0.0), (0.5, 0.5))
        for s in range(segs):
            a0 = (s / segs) * TWO_PI
            a1 = ((s + 1) / segs) * TWO_PI
            v0 = pb.add_vert((math.cos(a0) * r0, y0, math.sin(a0) * r0), (0.0, -1.0, 0.0), (0.5 + 0.5 * math.cos(a0), 0.5 + 0.5 * math.sin(a0)))
            v1 = pb.add_vert((math.cos(a1) * r0, y0, math.sin(a1) * r0), (0.0, -1.0, 0.0), (0.5 + 0.5 * math.cos(a1), 0.5 + 0.5 * math.sin(a1)))
            pb.idx.extend((c_idx, v0, v1))
    if cap_top and profile[-1][1] > 1e-4:
        y1, r1 = profile[-1]
        c_idx = pb.add_vert((0.0, y1, 0.0), (0.0, 1.0, 0.0), (0.5, 0.5))
        for s in range(segs):
            a0 = (s / segs) * TWO_PI
            a1 = ((s + 1) / segs) * TWO_PI
            v0 = pb.add_vert((math.cos(a0) * r1, y1, math.sin(a0) * r1), (0.0, 1.0, 0.0), (0.5 + 0.5 * math.cos(a0), 0.5 + 0.5 * math.sin(a0)))
            v1 = pb.add_vert((math.cos(a1) * r1, y1, math.sin(a1) * r1), (0.0, 1.0, 0.0), (0.5 + 0.5 * math.cos(a1), 0.5 + 0.5 * math.sin(a1)))
            pb.idx.extend((c_idx, v1, v0))


def _add_tube_curve(pb, pts, radii, segs=10, cap_a=True, cap_b=True):
    """Sweeps a smooth circular tube along a 3D polyline."""
    n = len(pts)
    if n < 2:
        return
    rings = []
    prev_u = None
    for i, p in enumerate(pts):
        p_prev = pts[max(0, i - 1)]
        p_next = pts[min(n - 1, i + 1)]
        t = v_norm((p_next[0] - p_prev[0], p_next[1] - p_prev[1], p_next[2] - p_prev[2]))
        if prev_u is None:
            ref = (0.0, 0.0, 1.0) if abs(t[2]) < 0.85 else (1.0, 0.0, 0.0)
            u = v_norm((t[1] * ref[2] - t[2] * ref[1], t[2] * ref[0] - t[0] * ref[2], t[0] * ref[1] - t[1] * ref[0]))
        else:
            # Parallel-transport to avoid twist
            dot = prev_u[0] * t[0] + prev_u[1] * t[1] + prev_u[2] * t[2]
            u = v_norm((prev_u[0] - dot * t[0], prev_u[1] - dot * t[1], prev_u[2] - dot * t[2]))
        prev_u = u
        v = (u[1] * t[2] - u[2] * t[1], u[2] * t[0] - u[0] * t[2], u[0] * t[1] - u[1] * t[0])
        r = radii[i]
        ring = []
        for s in range(segs + 1):
            a = (s / segs) * TWO_PI
            ca, sa = math.cos(a), math.sin(a)
            nx = u[0] * ca + v[0] * sa
            ny = u[1] * ca + v[1] * sa
            nz = u[2] * ca + v[2] * sa
            ring.append(pb.add_vert((p[0] + nx * r, p[1] + ny * r, p[2] + nz * r), v_norm((nx, ny, nz)), (s / segs, i / max(1, n - 1))))
        rings.append(ring)
    for i in range(n - 1):
        for s in range(segs):
            a, b, c, d = rings[i][s], rings[i + 1][s], rings[i + 1][s + 1], rings[i][s + 1]
            pb.idx.extend((a, b, c, a, c, d))


def _add_ellipsoid(pb, cx, cy, cz, rx, ry, rz, rings=10, segs=14, egg_taper=0.0):
    """Adds a smooth ellipsoid (with optional egg-shaped top taper)."""
    grid = []
    for r_i in range(rings + 1):
        v = r_i / rings
        phi = (v - 0.5) * math.pi  # -pi/2 .. +pi/2
        cp, sp = math.cos(phi), math.sin(phi)
        taper = 1.0 - egg_taper * (0.5 + 0.5 * sp)
        row = []
        for s_i in range(segs + 1):
            u = s_i / segs
            th = u * TWO_PI
            ct, st = math.cos(th), math.sin(th)
            px = cx + cp * ct * rx * taper
            py = cy + sp * ry
            pz = cz + cp * st * rz * taper
            nx = cp * ct / max(rx * taper, 1e-4)
            ny = sp / max(ry, 1e-4)
            nz = cp * st / max(rz * taper, 1e-4)
            row.append(pb.add_vert((px, py, pz), v_norm((nx, ny, nz)), (u, v)))
        grid.append(row)
    for r_i in range(rings):
        for s_i in range(segs):
            a = grid[r_i][s_i]
            b = grid[r_i + 1][s_i]
            c = grid[r_i + 1][s_i + 1]
            d = grid[r_i][s_i + 1]
            pb.idx.extend((a, c, b, a, d, c))


def build_boat_paddle() -> str:
    """Traditional carved wooden Bengali dingi boitha (grip at origin, blade extends along +Z)."""
    s = GlbScene()
    m_wood = s.mat("paddle_wood", color=(0.76, 0.54, 0.34, 1.0), roughness=0.66,
                   base_tex="tex_wood_albedo.png", normal_tex="tex_wood_normal.png")
    m_blade = s.mat("paddle_blade_wood", color=(0.82, 0.62, 0.40, 1.0), roughness=0.56,
                    base_tex="tex_wood_albedo.png", normal_tex="tex_wood_normal.png")
    m_cane = s.mat("paddle_cane_wrap", color=(0.78, 0.68, 0.42, 1.0), roughness=0.86,
                   base_tex="tex_bamboo_albedo.png", normal_tex="tex_bamboo_normal.png")
    m_red = s.mat("paddle_band_red", color=(0.74, 0.22, 0.14, 1.0), roughness=0.46)
    m_gold = s.mat("paddle_band_gold", color=(0.88, 0.68, 0.24, 1.0), roughness=0.42)
    n = s.add_node("tool_boat_paddle")

    # Main smoothly turned shaft with decorative pommel swell (-0.48 .. +0.62)
    shaft_profile = [
        (-0.48, 0.012), (-0.46, 0.024), (-0.43, 0.026), (-0.40, 0.019),
        (-0.22, 0.017), (-0.08, 0.020), (0.00, 0.021), (0.08, 0.020),
        (0.28, 0.018), (0.48, 0.020), (0.56, 0.022), (0.62, 0.019),
    ]
    _add_lathe_z(s.prim(n, m_wood), shaft_profile, segs=16, uv_v_scale=1.5)

    # Ergonomic curved wooden T-grip bar at z = -0.45 along X
    grip_pts = [
        (-0.078, 0.0, -0.445), (-0.052, 0.0, -0.460), (-0.022, 0.0, -0.468),
        (0.000, 0.0, -0.470),
        (0.022, 0.0, -0.468), (0.052, 0.0, -0.460), (0.078, 0.0, -0.445),
    ]
    grip_rad = [0.012, 0.017, 0.018, 0.019, 0.018, 0.017, 0.012]
    _add_tube_curve(s.prim(n, m_wood), grip_pts, grip_rad, segs=14)
    _add_ellipsoid(s.prim(n, m_wood), -0.078, 0.0, -0.445, 0.014, 0.014, 0.014, rings=6, segs=10)
    _add_ellipsoid(s.prim(n, m_wood), 0.078, 0.0, -0.445, 0.014, 0.014, 0.014, rings=6, segs=10)

    # Braided cane grip & throat lashings (stacked micro-torus rings)
    pb_cane = s.prim(n, m_cane)
    for z_off in (-0.365, -0.348, -0.052, -0.036, 0.036, 0.052, 0.506, 0.522):
        _add_torus(pb_cane, 0.0, 0.0, z_off, 0.0215, 0.0052, maj_segs=12, min_segs=5, axis="z")

    # Traditional folk terracotta & gold collar stripes above the blade
    _add_lathe_z(s.prim(n, m_red), [(0.42, 0.0198), (0.455, 0.0204)], segs=16)
    _add_lathe_z(s.prim(n, m_gold), [(0.455, 0.0208), (0.472, 0.0210)], segs=16)
    _add_lathe_z(s.prim(n, m_red), [(0.472, 0.0206), (0.495, 0.0210)], segs=16)

    # Sculpted beveled Bengali leaf-shaped paddle blade (z = 0.54 .. 1.24)
    # Cross-section: diamond-lenticular with raised central spine rib on +/-Y faces
    stations = [
        # (z, half_width_x, center_thick_y, edge_thick_y)
        (0.54, 0.020, 0.021, 0.014),
        (0.58, 0.030, 0.019, 0.009),
        (0.64, 0.052, 0.017, 0.0055),
        (0.71, 0.076, 0.015, 0.0040),
        (0.79, 0.094, 0.0135, 0.0032),
        (0.87, 0.102, 0.0120, 0.0028),
        (0.95, 0.100, 0.0108, 0.0025),
        (1.03, 0.090, 0.0095, 0.0022),
        (1.10, 0.072, 0.0082, 0.0020),
        (1.16, 0.048, 0.0068, 0.0018),
        (1.205, 0.024, 0.0052, 0.0015),
        (1.235, 0.006, 0.0032, 0.0012),
    ]
    pb_b = s.prim(n, m_blade)
    # 12 profile points around the lenticular perimeter with raised spine
    x_fracs = [0.0, 0.22, 0.58, 0.88, 1.0, 0.88, 0.58, 0.22, 0.0, -0.22, -0.58, -0.88, -1.0, -0.88, -0.58, -0.22]
    rings = []
    for st_i, (z, hw, ct, et) in enumerate(stations):
        v = st_i / (len(stations) - 1)
        ring = []
        for k, xf in enumerate(x_fracs):
            ax = abs(xf)
            is_top = (k <= 4 or k >= 12)
            sign = 1.0 if (k < 4 or k > 12) else (-1.0 if (4 < k < 12) else 0.0)
            spine = ct * math.exp(-(ax * 3.4) ** 2)
            camber = et * (1.0 - 0.55 * ax * ax) + 0.004 * (1.0 - ax)
            hy = spine + camber
            px = xf * hw
            py = sign * hy
            if k == 4:
                nm = (1.0, 0.0, 0.0)
            elif k == 12:
                nm = (-1.0, 0.0, 0.0)
            else:
                slope_x = -sign * (xf * 0.35)
                nm = v_norm((slope_x, sign if sign != 0 else 1.0, 0.06 if st_i > 8 else 0.0))
            ring.append(pb_b.add_vert((px, py, z), nm, (0.5 + 0.5 * xf, v * 1.4)))
        ring.append(ring[0])
        rings.append(ring)
    seg_cnt = len(x_fracs)
    for i in range(len(stations) - 1):
        for k in range(seg_cnt):
            a, b, c, d = rings[i][k], rings[i + 1][k], rings[i + 1][k + 1], rings[i][k + 1]
            pb_b.idx.extend((a, c, b, a, d, c))

    # Decorative tapered folk diamond stripe on both faces of blade (z = 0.66..0.76)
    pb_g = s.prim(n, m_gold)
    for sign in (1.0, -1.0):
        y_off = sign * 0.0175
        p_t = (0.0, y_off, 0.65)
        p_r = (0.036, sign * 0.0105, 0.72)
        p_b = (0.0, sign * 0.0155, 0.80)
        p_l = (-0.036, sign * 0.0105, 0.72)
        if sign > 0:
            pb_g.add_quad(p_t, p_r, p_b, p_l, n=(0.0, 1.0, 0.0))
        else:
            pb_g.add_quad(p_t, p_l, p_b, p_r, n=(0.0, -1.0, 0.0))

    # Tip reinforce band
    _add_angled_cyl(s.prim(n, m_red), -0.048, 0.0, 1.158, 0.048, 0.0, 1.158, 0.005, 0.005, segs=8)

    out_path = os.path.join(TOOLS_DIR, "tool_boat_paddle.glb")
    s.export(out_path)
    return out_path


def build_egg_basket() -> str:
    """Woven bamboo basket with arched handle, straw cushion & 7 smooth speckled eggs (grip at origin)."""
    s = GlbScene()
    m_bam = s.mat("basket_bamboo", color=(0.86, 0.72, 0.46, 1.0), roughness=0.84,
                  base_tex="tex_bamboo_albedo.png", normal_tex="tex_bamboo_normal.png")
    m_rim = s.mat("basket_rim", color=(0.66, 0.48, 0.26, 1.0), roughness=0.80,
                  base_tex="tex_wood_albedo.png", normal_tex="tex_wood_normal.png")
    m_straw = s.mat("basket_straw", color=(0.90, 0.78, 0.44, 1.0), roughness=0.95,
                    base_tex="tex_straw_albedo.png")
    m_egg_w = s.mat("egg_cream", color=(0.96, 0.93, 0.87, 1.0), roughness=0.36)
    m_egg_b = s.mat("egg_brown", color=(0.86, 0.72, 0.56, 1.0), roughness=0.38)
    n = s.add_node("prop_egg_basket")

    # Outer & inner flared bamboo bowl (y = -0.32 .. -0.17)
    outer_prof = [(-0.32, 0.105), (-0.30, 0.128), (-0.26, 0.155), (-0.21, 0.174), (-0.17, 0.184)]
    inner_prof = [(-0.305, 0.095), (-0.285, 0.118), (-0.245, 0.144), (-0.20, 0.163), (-0.17, 0.172)]
    pb_b = s.prim(n, m_bam)
    _add_lathe_y(pb_b, outer_prof, segs=18, cap_bottom=True, cap_top=False, uv_v_scale=4.0)
    _add_lathe_y(pb_b, inner_prof, segs=16, cap_bottom=False, cap_top=False, uv_v_scale=4.0, flip_normals=True)

    # 12 vertical woven bamboo ribs hugging the outer bowl
    for i in range(12):
        a = (i / 12.0) * TWO_PI
        ca, sa = math.cos(a), math.sin(a)
        pts = [(ca * (r + 0.004), y, sa * (r + 0.004)) for (y, r) in outer_prof]
        _add_tube_curve(pb_b, pts, [0.0055] * len(pts), segs=4)

    # 4 horizontal woven bamboo hoop bands + thick rolled rim
    pb_r = s.prim(n, m_rim)
    for y_h, r_h, tr in ((-0.305, 0.123, 0.006), (-0.26, 0.157, 0.0055), (-0.215, 0.175, 0.0055), (-0.17, 0.179, 0.011)):
        _add_torus(pb_r, 0.0, y_h, 0.0, r_h, tr, maj_segs=18, min_segs=6, axis="y")

    # Arched bamboo carry handle peaking at origin (0, 0, 0) along Z axis
    h_pts = []
    h_rad = []
    for i in range(13):
        t = i / 12.0
        ang = t * math.pi
        z = -math.cos(ang) * 0.176
        y = -0.172 + math.sin(ang) * 0.176
        h_pts.append((0.0, y, z))
        h_rad.append(0.0095 + 0.002 * math.sin(ang))
    _add_tube_curve(pb_r, h_pts, h_rad, segs=8)
    # Cane wrap bindings where handle meets rim
    for zs in (-0.176, 0.176):
        _add_torus(pb_b, 0.0, -0.168, zs, 0.014, 0.0045, maj_segs=12, min_segs=6, axis="z")

    # Soft golden straw nest mound + wispy protruding straw strands
    pb_s = s.prim(n, m_straw)
    pb_s.add_dome(0.0, -0.245, 0.0, 0.158, 0.048, rings=5, segs=16)
    for i in range(10):
        a = (i / 10.0) * TWO_PI + 0.25
        r0 = 0.06
        r1 = 0.165
        _add_angled_cyl(pb_s, math.cos(a) * r0, -0.202, math.sin(a) * r0,
                        math.cos(a) * r1, -0.180, math.sin(a) * r1, 0.004, 0.0025, segs=4)

    # 7 nestled farm eggs (mix of cream & warm brown)
    egg_coords = [
        (0.00, -0.182, 0.00, True),
        (0.068, -0.188, 0.032, False),
        (-0.064, -0.188, 0.040, True),
        (0.056, -0.190, -0.056, True),
        (-0.060, -0.190, -0.048, False),
        (0.002, -0.189, 0.082, False),
        (-0.006, -0.190, -0.084, True),
    ]
    pb_ew = s.prim(n, m_egg_w)
    pb_eb = s.prim(n, m_egg_b)
    for ex, ey, ez, is_white in egg_coords:
        _add_ellipsoid(pb_ew if is_white else pb_eb, ex, ey, ez, 0.032, 0.042, 0.030, rings=5, segs=8, egg_taper=0.22)

    out_path = os.path.join(TOOLS_DIR, "prop_egg_basket.glb")
    s.export(out_path)
    return out_path


def build_milk_pail() -> str:
    """Ribbed galvanized tin milk pail with brass lugs, wooden bail grip & frothy milk (grip at origin)."""
    s = GlbScene()
    m_tin = s.mat("pail_tin", color=(0.82, 0.85, 0.88, 1.0), metallic=0.68, roughness=0.34,
                  base_tex="tex_tin_albedo.jpg", normal_tex="tex_tin_normal.png")
    m_brass = s.mat("pail_brass", color=(0.86, 0.72, 0.36, 1.0), metallic=0.78, roughness=0.30)
    m_wood = s.mat("pail_wood_grip", color=(0.64, 0.42, 0.24, 1.0), roughness=0.72,
                   base_tex="tex_wood_albedo.png")
    m_milk = s.mat("pail_milk", color=(0.98, 0.97, 0.93, 1.0), roughness=0.18)
    n = s.add_node("prop_milk_pail")

    # Tapered galvanized body with embossed bottom skirt & 3 bead ribs (y = -0.36 .. -0.14)
    body_prof = [
        (-0.360, 0.104), (-0.348, 0.100), (-0.330, 0.106),
        (-0.295, 0.114), (-0.289, 0.119), (-0.283, 0.116),
        (-0.248, 0.123), (-0.242, 0.128), (-0.236, 0.125),
        (-0.198, 0.132), (-0.192, 0.137), (-0.186, 0.134),
        (-0.146, 0.141), (-0.140, 0.144),
    ]
    inner_prof = [(-0.195, 0.126), (-0.140, 0.137)]
    pb_t = s.prim(n, m_tin)
    _add_lathe_y(pb_t, body_prof, segs=22, cap_bottom=True, cap_top=False, uv_v_scale=3.0)
    _add_lathe_y(pb_t, inner_prof, segs=18, cap_bottom=False, cap_top=False, uv_v_scale=3.0, flip_normals=True)

    # Rolled top lip + bottom brass chime band
    pb_br = s.prim(n, m_brass)
    _add_torus(pb_br, 0.0, -0.141, 0.0, 0.141, 0.0075, maj_segs=22, min_segs=6, axis="y")
    _add_torus(pb_t, 0.0, -0.356, 0.0, 0.103, 0.0055, maj_segs=18, min_segs=6, axis="y")

    # Twin riveted brass ear lugs on +/-Z
    for sign in (-1.0, 1.0):
        z = sign * 0.145
        pb_br.add_box(0.0, -0.156, z, 0.036, 0.034, 0.009)
        _add_torus(pb_br, 0.0, -0.136, sign * 0.148, 0.012, 0.0038, maj_segs=12, min_segs=6, axis="z")
        for rx in (-0.011, 0.011):
            _add_ellipsoid(pb_br, rx, -0.161, sign * 0.150, 0.0035, 0.0035, 0.0025, rings=4, segs=6)

    # Arched wire bail handle peaking at (0, 0, 0) along Z
    b_pts = []
    for i in range(15):
        t = i / 14.0
        ang = t * math.pi
        b_pts.append((0.0, -0.136 + math.sin(ang) * 0.140, -math.cos(ang) * 0.148))
    _add_tube_curve(pb_br, b_pts, [0.0042] * len(b_pts), segs=8)

    # Turned wooden carry grip sleeve centered at top of bail handle
    grip_prof = [(-0.042, 0.008), (-0.034, 0.013), (0.0, 0.015), (0.034, 0.013), (0.042, 0.008)]
    _add_lathe_z(s.prim(n, m_wood), grip_prof, segs=14, uv_v_scale=4.0)

    # Fresh creamy milk surface with gentle foam meniscus
    pb_m = s.prim(n, m_milk)
    _add_lathe_y(pb_m, [(-0.180, 0.128), (-0.174, 0.132)], segs=24, cap_bottom=False, cap_top=True)
    _add_torus(pb_m, 0.0, -0.173, 0.0, 0.126, 0.005, maj_segs=22, min_segs=6, axis="y")

    out_path = os.path.join(TOOLS_DIR, "prop_milk_pail.glb")
    s.export(out_path)
    return out_path


def build_hay_bundle() -> str:
    """Tied golden paddy-straw sheaf lying horizontally on the ground (y = 0)."""
    s = GlbScene()
    m_straw = s.mat("hay_straw", color=(0.90, 0.76, 0.38, 1.0), roughness=0.95,
                    base_tex="tex_straw_albedo.png")
    m_gold = s.mat("hay_gold", color=(0.86, 0.68, 0.30, 1.0), roughness=0.94,
                   base_tex="tex_rice_golden_albedo.png")
    m_rope = s.mat("hay_rope", color=(0.48, 0.34, 0.18, 1.0), roughness=0.92,
                   base_tex="tex_bamboo_albedo.png")
    n = s.add_node("prop_hay_bundle")
    rng = random.Random(84104)

    # Core hourglass sheaf along X (centered at y = 0.20)
    cy = 0.20
    xs = [-0.46, -0.36, -0.24, -0.14, -0.06, 0.0, 0.06, 0.14, 0.24, 0.36, 0.46]
    rs = [0.22, 0.25, 0.22, 0.175, 0.19, 0.195, 0.19, 0.175, 0.22, 0.25, 0.22]
    pb_s = s.prim(n, m_straw)
    segs = 20
    rings = []
    for i, (x, r) in enumerate(zip(xs, rs)):
        ring = []
        for k in range(segs + 1):
            a = (k / segs) * TWO_PI
            ca, sa = math.cos(a), math.sin(a)
            wob = 0.90 + 0.18 * math.sin(a * 5.0 + i * 0.9) + rng.uniform(-0.04, 0.04)
            py = max(0.01, cy + sa * r * wob * 0.86)  # flatten slightly onto ground
            pz = ca * r * wob
            ring.append(pb_s.add_vert((x, py, pz), v_norm((0.0, sa, ca)), (i / (len(xs) - 1) * 2.5, k / segs * 2.0)))
        rings.append(ring)
    for i in range(len(xs) - 1):
        for k in range(segs):
            a, b, c, d = rings[i][k], rings[i + 1][k], rings[i + 1][k + 1], rings[i][k + 1]
            pb_s.idx.extend((a, c, b, a, d, c))

    # 34 protruding layered golden straw wisps fanning from waist toward both ends
    pb_g = s.prim(n, m_gold)
    for side in (-1.0, 1.0):
        for i in range(17):
            a = (i / 17.0) * TWO_PI + rng.uniform(-0.14, 0.14)
            r_in = rng.uniform(0.04, 0.15)
            r_out = rng.uniform(0.10, 0.28)
            x0 = side * rng.uniform(0.14, 0.26)
            x1 = side * rng.uniform(0.44, 0.56)
            y0 = max(0.02, cy + math.sin(a) * r_in * 0.82)
            z0 = math.cos(a) * r_in
            y1 = max(0.015, cy + math.sin(a) * r_out * 0.86 + rng.uniform(-0.02, 0.04))
            z1 = math.cos(a) * r_out
            _add_angled_cyl(pb_g if (i % 2 == 0) else pb_s, x0, y0, z0, x1, y1, z1, 0.022, 0.010, segs=5)

    # Twin braided rope cinch bands + top bow loops at x = -0.14 and +0.14
    pb_r = s.prim(n, m_rope)
    for rx in (-0.145, -0.130, 0.130, 0.145):
        _add_torus(pb_r, rx, cy, 0.0, 0.172, 0.012, maj_segs=20, min_segs=8, axis="x")
    for rx in (-0.138, 0.138):
        _add_ellipsoid(pb_r, rx, cy + 0.178, 0.0, 0.022, 0.018, 0.028, rings=6, segs=8)

    out_path = os.path.join(PROPS_DIR, "prop_hay_bundle.glb")
    s.export(out_path)
    return out_path


def build_feed_scatter() -> str:
    """Organic cluster of 72 golden paddy/maize/pellet grains scattered on ground/water (y = 0)."""
    s = GlbScene()
    m_gold = s.mat("feed_gold", color=(0.95, 0.78, 0.28, 1.0), roughness=0.72,
                   base_tex="tex_rice_golden_albedo.png")
    m_ochre = s.mat("feed_ochre", color=(0.82, 0.56, 0.22, 1.0), roughness=0.78,
                    base_tex="tex_sand_albedo.jpg")
    m_cream = s.mat("feed_cream", color=(0.94, 0.88, 0.66, 1.0), roughness=0.75)
    n = s.add_node("prop_feed_scatter")
    rng = random.Random(84105)
    pbs = (s.prim(n, m_gold), s.prim(n, m_ochre), s.prim(n, m_cream))

    for i in range(56):
        # Golden-angle spiral + jitter for natural toss distribution (radius ~0.04..0.95 m)
        frac = (i + 0.5) / 56.0
        r = math.sqrt(frac) * 0.92 + rng.uniform(-0.04, 0.04)
        a = i * 2.399963 + rng.uniform(-0.22, 0.22)
        gx = math.cos(a) * r
        gz = math.sin(a) * r
        sc = rng.uniform(0.022, 0.042) * (1.12 - 0.30 * frac)
        ry = sc * rng.uniform(0.45, 0.68)
        rz = sc * rng.uniform(1.15, 1.55)
        pb = pbs[i % 3]
        _add_ellipsoid(pb, gx, ry * 0.75 + 0.004, gz, sc, ry, rz, rings=3, segs=5)

    out_path = os.path.join(PROPS_DIR, "prop_feed_scatter.glb")
    s.export(out_path)
    return out_path


def count_glb_triangles(path: str) -> int:
    import json
    with open(path, "rb") as f:
        data = f.read()
    magic, _ver, _length = struct.unpack_from("<4sII", data, 0)
    if magic != b"glTF":
        raise RuntimeError(f"Bad glTF magic in {path}")
    jlen, _jtype = struct.unpack_from("<II", data, 12)
    doc = json.loads(data[20:20 + jlen].decode("utf-8"))
    acc = doc.get("accessors", [])
    tris = 0
    for mesh in doc.get("meshes", []):
        for prim in mesh.get("primitives", []):
            if "indices" in prim:
                tris += acc[prim["indices"]]["count"] // 3
            else:
                tris += acc[prim["attributes"]["POSITION"]]["count"] // 3
    return tris


def main() -> None:
    os.makedirs(TOOLS_DIR, exist_ok=True)
    os.makedirs(PROPS_DIR, exist_ok=True)
    builders = [
        build_boat_paddle,
        build_egg_basket,
        build_milk_pail,
        build_hay_bundle,
        build_feed_scatter,
    ]
    total_tris = 0
    total_bytes = 0
    for fn in builders:
        path = fn()
        tris = count_glb_triangles(path)
        sz = os.path.getsize(path)
        total_tris += tris
        total_bytes += sz
        rel = os.path.relpath(path, MOD_DIR)
        print(f"  {rel:34s} -> {tris:5d} tris, {sz:7d} bytes")
    print(f"  TOTAL: {len(builders)} GLBs, {total_tris} tris, {total_bytes} bytes")


if __name__ == "__main__":
    main()
