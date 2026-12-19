#!/usr/bin/env python3
"""
Milestone 8 Step 8 higher-detail procedural 3D asset generator for Amar Gram (আমার গ্রাম).

Generates 1 new binary glTF 2.0 (.glb) handheld lantern (hariken) model reusing existing textures:
  - models/tools/tool_hand_lantern.glb : classic rural Bangladeshi kerosene hariken lantern
    held in the player's hand at dusk/night, featuring brass oil base, filler cap, burner collar,
    bulged frosted glass chimney (`hand_lantern_glow`, emissiveFactor initialized to [0,0,0] for
    runtime night glow), twin side air tubes, protective wire cage, vented chimney cap, and arched
    bail handle.

All triangles verified outward-wound (0 inverted).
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

TOOLS_DIR = os.path.join(MOD_DIR, "tools")


def _add_lathe_y(pb, profile, segs=24, cap_bottom=True, cap_top=True):
    """Revolves a (radius, y) profile around the Y axis with outward CCW winding."""
    rings = []
    for r, y in profile:
        ring = []
        for i in range(segs):
            a = (2.0 * math.pi * i) / segs
            ring.append((math.cos(a) * r, y, math.sin(a) * r))
        rings.append((r, y, ring))

    for ri in range(len(rings) - 1):
        r0, y0, g0 = rings[ri]
        r1, y1, g1 = rings[ri + 1]
        dy = y1 - y0
        dr = r1 - r0
        for i in range(segs):
            ni = (i + 1) % segs
            a_mid = (2.0 * math.pi * (i + 0.5)) / segs
            # Outward radial normal perpendicular to profile tangent
            tn = v_norm((math.cos(a_mid) * dy, -dr, math.sin(a_mid) * dy))
            u0, u1 = i / segs, (i + 1) / segs
            v0, v1 = ri / (len(rings) - 1), (ri + 1) / (len(rings) - 1)
            # Ensure winding matches tn
            p0, p1, p2, p3 = g0[i], g0[ni], g1[ni], g1[i]
            e1 = (p1[0] - p0[0], p1[1] - p0[1], p1[2] - p0[2])
            e2 = (p2[0] - p0[0], p2[1] - p0[1], p2[2] - p0[2])
            cn = (e1[1] * e2[2] - e1[2] * e2[1], e1[2] * e2[0] - e1[0] * e2[2], e1[0] * e2[1] - e1[1] * e2[0])
            if cn[0] * tn[0] + cn[1] * tn[1] + cn[2] * tn[2] < 0.0:
                pb.add_quad(p0, p3, p2, p1, uv0=(u0, v0), uv1=(u0, v1), uv2=(u1, v1), uv3=(u1, v0), n=tn)
            else:
                pb.add_quad(p0, p1, p2, p3, uv0=(u0, v0), uv1=(u1, v0), uv2=(u1, v1), uv3=(u0, v1), n=tn)

    if cap_bottom and rings[0][0] > 1e-4:
        _, y0, g0 = rings[0]
        c = (0.0, y0, 0.0)
        for i in range(segs):
            ni = (i + 1) % segs
            p1, p2 = g0[i], g0[ni]
            e1 = (p1[0] - c[0], p1[1] - c[1], p1[2] - c[2])
            e2 = (p2[0] - c[0], p2[1] - c[1], p2[2] - c[2])
            ny = e1[2] * e2[0] - e1[0] * e2[2]
            if ny < 0.0:
                pb.add_tri(c, p1, p2, uv0=(0.5, 0.5), uv1=(1, 0), uv2=(0, 0), n=(0.0, -1.0, 0.0))
            else:
                pb.add_tri(c, p2, p1, uv0=(0.5, 0.5), uv1=(0, 0), uv2=(1, 0), n=(0.0, -1.0, 0.0))

    if cap_top and rings[-1][0] > 1e-4:
        _, yt, gt = rings[-1]
        c = (0.0, yt, 0.0)
        for i in range(segs):
            ni = (i + 1) % segs
            p1, p2 = gt[i], gt[ni]
            e1 = (p1[0] - c[0], p1[1] - c[1], p1[2] - c[2])
            e2 = (p2[0] - c[0], p2[1] - c[1], p2[2] - c[2])
            ny = e1[2] * e2[0] - e1[0] * e2[2]
            if ny > 0.0:
                pb.add_tri(c, p1, p2, uv0=(0.5, 0.5), uv1=(1, 0), uv2=(0, 0), n=(0.0, 1.0, 0.0))
            else:
                pb.add_tri(c, p2, p1, uv0=(0.5, 0.5), uv1=(0, 0), uv2=(1, 0), n=(0.0, 1.0, 0.0))


def _add_ring_y(pb, cy, radius, tube_r, maj_segs=24, min_segs=10):
    """Adds a horizontal torus ring around the Y axis with outward CCW winding."""
    pts = []
    for i in range(maj_segs + 1):
        a = (2.0 * math.pi * i) / maj_segs
        pts.append((math.cos(a) * radius, cy, math.sin(a) * radius))
    _add_tube_path(pb, pts, tube_r, segs=min_segs, cap_ends=False)


def build_hand_lantern(out_path: str) -> None:
    """
    Origin (0, 0, 0) sits near the top bail handle grip so when attached to the player's right
    hand bone the lantern hangs naturally below the fingers with zero floating or palm clipping.
    Total hang height: ~0.46 m.
    """
    scene = GlbScene()
    m_brass = scene.mat("hand_lantern_brass", color=(0.70, 0.48, 0.19, 1.0), metallic=0.82, roughness=0.34)
    m_iron = scene.mat("hand_lantern_iron", color=(0.16, 0.18, 0.21, 1.0), metallic=0.72, roughness=0.46)
    m_rust = scene.mat("hand_lantern_trim", color=(0.48, 0.22, 0.14, 1.0), metallic=0.35, roughness=0.58)
    m_glass = scene.mat("hand_lantern_glow", color=(0.98, 0.86, 0.58, 1.0), metallic=0.0, roughness=0.22)
    _set_emissive(scene, m_glass, (0.0, 0.0, 0.0))

    n = scene.add_node("hand_lantern_root")
    pb_brass = scene.prim(n, m_brass)
    pb_iron = scene.prim(n, m_iron)
    pb_trim = scene.prim(n, m_rust)
    pb_glass = scene.prim(n, m_glass)

    # Shift everything downward so origin (0, 0, 0) is the bail handle grip
    OY = -0.44

    # 1. Stepped brass oil reservoir tank (fount)
    tank_profile = [
        (0.088, OY + 0.00),
        (0.106, OY + 0.012),
        (0.112, OY + 0.044),
        (0.102, OY + 0.068),
        (0.080, OY + 0.086),
        (0.056, OY + 0.095),
        (0.050, OY + 0.112),
    ]
    _add_lathe_y(pb_brass, tank_profile, segs=24, cap_bottom=True, cap_top=True)

    # Red painted accent band around reservoir waist
    band_profile = [
        (0.114, OY + 0.022),
        (0.115, OY + 0.038),
    ]
    _add_lathe_y(pb_trim, band_profile, segs=24, cap_bottom=False, cap_top=False)

    # Filler cap + wick adjuster knob + thumb wheel
    _add_angled_cyl(pb_brass, (0.068, OY + 0.072, 0.028), (0.084, OY + 0.096, 0.034), 0.014, 0.012, segs=12, cap=True)
    _add_angled_cyl(pb_iron, (0.084, OY + 0.096, 0.034), (0.088, OY + 0.102, 0.036), 0.016, 0.016, segs=12, cap=True)
    _add_angled_cyl(pb_brass, (0.045, OY + 0.104, 0.0), (0.102, OY + 0.104, 0.0), 0.005, 0.005, segs=8, cap=True)
    _add_angled_cyl(pb_brass, (0.102, OY + 0.104, 0.0), (0.108, OY + 0.104, 0.0), 0.016, 0.016, segs=12, cap=True)

    # 2. Bulged hurricane glass globe chimney (emissive glow controlled at runtime)
    glass_profile = [
        (0.048, OY + 0.112),
        (0.068, OY + 0.145),
        (0.082, OY + 0.188),
        (0.080, OY + 0.228),
        (0.064, OY + 0.268),
        (0.048, OY + 0.294),
    ]
    _add_lathe_y(pb_glass, glass_profile, segs=24, cap_bottom=False, cap_top=False)

    # Inner brass burner dome collar visible subtly at base of chimney
    _add_lathe_y(pb_brass, [(0.052, OY + 0.110), (0.056, OY + 0.122), (0.046, OY + 0.130)], segs=20, cap_bottom=False, cap_top=True)

    # 3. Upper vented chimney cap & tiered rain hood
    cap_profile = [
        (0.048, OY + 0.292),
        (0.060, OY + 0.302),
        (0.056, OY + 0.320),
        (0.044, OY + 0.334),
        (0.068, OY + 0.342),
        (0.048, OY + 0.354),
        (0.028, OY + 0.368),
        (0.016, OY + 0.376),
    ]
    _add_lathe_y(pb_iron, cap_profile, segs=24, cap_bottom=True, cap_top=True)

    # Brass rim collar on hood edge
    _add_ring_y(pb_brass, OY + 0.342, 0.069, 0.005, maj_segs=24, min_segs=8)
    _add_ring_y(pb_iron, OY + 0.112, 0.054, 0.005, maj_segs=20, min_segs=8)
    _add_ring_y(pb_iron, OY + 0.292, 0.054, 0.005, maj_segs=20, min_segs=8)

    # 4. Twin curved side air tubes (signature silhouette of a Bangladeshi hariken!)
    for side in (-1.0, 1.0):
        tube_pts = [
            (side * 0.095, OY + 0.062, 0.0),
            (side * 0.126, OY + 0.095, 0.0),
            (side * 0.132, OY + 0.175, 0.0),
            (side * 0.128, OY + 0.258, 0.0),
            (side * 0.105, OY + 0.312, 0.0),
            (side * 0.052, OY + 0.332, 0.0),
        ]
        _add_tube_path(pb_trim, tube_pts, 0.011, segs=10, cap_ends=True)
        # Brass tube collar lugs
        _add_angled_cyl(pb_brass, (side * 0.129, OY + 0.172, 0.0), (side * 0.132, OY + 0.186, 0.0), 0.0145, 0.0145, segs=10, cap=True)
        _add_angled_cyl(pb_brass, (side * 0.126, OY + 0.254, 0.0), (side * 0.129, OY + 0.268, 0.0), 0.0145, 0.0145, segs=10, cap=True)

    # 5. Protective wire cage (2 horizontal guard rings + 4 angled vertical guard ribs)
    _add_ring_y(pb_iron, OY + 0.168, 0.096, 0.0038, maj_segs=20, min_segs=6)
    _add_ring_y(pb_iron, OY + 0.238, 0.094, 0.0038, maj_segs=20, min_segs=6)
    for k in range(4):
        ang = math.radians(45.0 + k * 90.0)
        ca, sa = math.cos(ang), math.sin(ang)
        rib_pts = [
            (ca * 0.062, OY + 0.112, sa * 0.062),
            (ca * 0.096, OY + 0.168, sa * 0.096),
            (ca * 0.094, OY + 0.238, sa * 0.094),
            (ca * 0.062, OY + 0.292, sa * 0.062),
        ]
        _add_tube_path(pb_iron, rib_pts, 0.0035, segs=6, cap_ends=False)

    # 6. Arched wire bail handle anchored to air-tube lugs with wooden grip sleeve at (0, 0, 0)
    bail_pts = []
    bail_steps = 14
    for i in range(bail_steps + 1):
        u = i / bail_steps
        ang = math.pi * u  # 0 (+X) -> pi (-X)
        bx = math.cos(ang) * 0.128
        by = (OY + 0.305) + math.sin(ang) * (0.44 - 0.305)
        bail_pts.append((bx, by, 0.0))
    _add_tube_path(pb_iron, bail_pts, 0.0045, segs=8, cap_ends=True)
    # Grip wrap at top center (0, 0, 0)
    _add_angled_cyl(pb_brass, (-0.028, 0.0, 0.0), (0.028, 0.0, 0.0), 0.009, 0.009, segs=10, cap=True)

    # Top hanging loop ring
    _add_ring_y(pb_iron, OY + 0.382, 0.014, 0.0035, maj_segs=14, min_segs=6)

    os.makedirs(TOOLS_DIR, exist_ok=True)
    scene.export(out_path)


def main() -> None:
    out_path = os.path.join(TOOLS_DIR, "tool_hand_lantern.glb")
    build_hand_lantern(out_path)
    print(f"Generated {out_path} ({os.path.getsize(out_path) / 1024.0:.1f} KB)")


if __name__ == "__main__":
    main()
