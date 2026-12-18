#!/usr/bin/env python3
"""
Milestone 8 Step 1 deterministic low-poly 3D asset generator for Amar Gram (আমার গ্রাম).

Generates 5 compact binary glTF 2.0 (.glb) meshes for a classic 125cc Bangladeshi commuter
motorcycle under app/src/main/assets/models/vehicles/ (< 2,200 triangles combined):
  - bike_125_frame.glb     : sculpted chassis, fuel tank (mat_bike_paint), long commuter seat,
                             rear grab rail, 125cc air-cooled engine block & cooling fins,
                             chrome exhaust muffler (rider's right -X), chain guard, twin rear
                             shocks, side panels, footpegs, rear fender, tail lamp
                             (mat_bike_taillight), saree guard (rider's left +X), license plate.
  - bike_125_fork.glb      : steerable front assembly pivoted at the steering head (0, 0, 0):
                             twin telescopic fork tubes, triple clamp, commuter cowl & round
                             headlamp lens (mat_bike_headlight), amber turn indicators, handlebar,
                             rubber grips, brake/clutch levers, twin mirrors, speedometer pod,
                             and painted front mudguard.
  - bike_125_wheel.glb     : spoked 5-arm alloy commuter wheel + rounded rubber tire centered at
                             (0, 0, 0), rolling radius 0.30 m, axle along X axis.
  - bike_125_kickstand.glb : side stand arm pivoted at top hinge (0, 0, 0), extending down -Y.
  - bike_headlight_beam.glb: soft translucent BLEND warm-white volumetric headlight cone pivoted
                             at the headlamp lens (0, 0, 0) opening forward along +Z.

Coordinate convention (matches Filament right-handed Y-up and Matrix4Util.trsYaw):
  - Forward: +Z   Up: +Y   Rider's Left: +X   Rider's Right: -X
  - Frame origin (0, 0, 0) sits on the ground plane directly between the two tire contact patches.
  - Wheelbase: 1.16 m (rear axle z = -0.58, front axle z = +0.58, axle y = 0.30).
  - Steering head pivot (in frame space): (0.0, 0.78, +0.44), raked gently forward to axle.
  - Kickstand hinge (in frame space): (+0.14, 0.28, -0.06) on rider's left.

Does NOT overwrite any existing Milestone 1-7 GLB or texture files.
"""

from __future__ import annotations

import math
import os
import sys

SCRIPT_DIR = os.path.dirname(os.path.abspath(__file__))
if SCRIPT_DIR not in sys.path:
    sys.path.insert(0, SCRIPT_DIR)

from generate_starter_assets import MOD_DIR, GlbScene, v_norm  # noqa: E402
from generate_milestone7_assets import _add_angled_box  # noqa: E402

VEHICLES_DIR = os.path.join(MOD_DIR, "vehicles")

WHEEL_RADIUS = 0.30
TIRE_TUBE_R = 0.048
HALF_WHEELBASE = 0.58
STEER_PIVOT_Y = 0.78
STEER_PIVOT_Z = 0.44


def _add_angled_cyl(pb, ax, ay, az, bx, by, bz, r0, r1, segs=8, cap_a=True, cap_b=True):
    """Adds a tapered cylinder spanning from A to B with given end radii."""
    dx, dy, dz = bx - ax, by - ay, bz - az
    length = math.sqrt(dx * dx + dy * dy + dz * dz)
    if length < 1e-5:
        return
    uy = (dx / length, dy / length, dz / length)
    ref = (0.0, 0.0, 1.0) if abs(uy[2]) < 0.9 else (1.0, 0.0, 0.0)
    ux = v_norm((
        uy[1] * ref[2] - uy[2] * ref[1],
        uy[2] * ref[0] - uy[0] * ref[2],
        uy[0] * ref[1] - uy[1] * ref[0],
    ))
    uz = (
        ux[1] * uy[2] - ux[2] * uy[1],
        ux[2] * uy[0] - ux[0] * uy[2],
        ux[0] * uy[1] - ux[1] * uy[0],
    )
    slope = (r0 - r1) / max(length, 1e-4)
    ring0 = []
    ring1 = []
    for s in range(segs + 1):
        a = (s / segs) * 2.0 * math.pi
        ca, sa = math.cos(a), math.sin(a)
        rx = ux[0] * ca + uz[0] * sa
        ry = ux[1] * ca + uz[1] * sa
        rz = ux[2] * ca + uz[2] * sa
        n = v_norm((rx + uy[0] * slope, ry + uy[1] * slope, rz + uy[2] * slope))
        u = s / segs
        ring0.append(pb.add_vert((ax + rx * r0, ay + ry * r0, az + rz * r0), n, (u, 1.0)))
        ring1.append(pb.add_vert((bx + rx * r1, by + ry * r1, bz + rz * r1), n, (u, 0.0)))
    for s in range(segs):
        pb.idx.extend((ring0[s], ring1[s], ring1[s + 1], ring0[s], ring1[s + 1], ring0[s + 1]))
    if cap_b and r1 > 1e-4:
        cb = pb.add_vert((bx, by, bz), uy, (0.5, 0.5))
        for s in range(segs):
            a0 = (s / segs) * 2.0 * math.pi
            a1 = ((s + 1) / segs) * 2.0 * math.pi
            p0 = (
                bx + (ux[0] * math.cos(a0) + uz[0] * math.sin(a0)) * r1,
                by + (ux[1] * math.cos(a0) + uz[1] * math.sin(a0)) * r1,
                bz + (ux[2] * math.cos(a0) + uz[2] * math.sin(a0)) * r1,
            )
            p1 = (
                bx + (ux[0] * math.cos(a1) + uz[0] * math.sin(a1)) * r1,
                by + (ux[1] * math.cos(a1) + uz[1] * math.sin(a1)) * r1,
                bz + (ux[2] * math.cos(a1) + uz[2] * math.sin(a1)) * r1,
            )
            pb.idx.extend((cb, pb.add_vert(p1, uy, (0.5, 0.5)), pb.add_vert(p0, uy, (0.5, 0.5))))
    if cap_a and r0 > 1e-4:
        neg_uy = (-uy[0], -uy[1], -uy[2])
        ca_v = pb.add_vert((ax, ay, az), neg_uy, (0.5, 0.5))
        for s in range(segs):
            a0 = (s / segs) * 2.0 * math.pi
            a1 = ((s + 1) / segs) * 2.0 * math.pi
            p0 = (
                ax + (ux[0] * math.cos(a0) + uz[0] * math.sin(a0)) * r0,
                ay + (ux[1] * math.cos(a0) + uz[1] * math.sin(a0)) * r0,
                az + (ux[2] * math.cos(a0) + uz[2] * math.sin(a0)) * r0,
            )
            p1 = (
                ax + (ux[0] * math.cos(a1) + uz[0] * math.sin(a1)) * r0,
                ay + (ux[1] * math.cos(a1) + uz[1] * math.sin(a1)) * r0,
                az + (ux[2] * math.cos(a1) + uz[2] * math.sin(a1)) * r0,
            )
            pb.idx.extend((ca_v, pb.add_vert(p0, neg_uy, (0.5, 0.5)), pb.add_vert(p1, neg_uy, (0.5, 0.5))))


def _add_torus_x(pb, major_r, minor_r, seg_u=20, seg_v=7, x_scale=0.88):
    """Adds a closed tire torus centered at (0,0,0) with axle along the X axis."""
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
            pb.idx.extend((a, c, b, a, d, c))


def _add_shared_bike_mats(s: GlbScene):
    paint = s.mat("mat_bike_paint", color=(0.72, 0.11, 0.10, 1.0), metallic=0.35, roughness=0.28)
    chassis = s.mat("mat_bike_chassis", color=(0.09, 0.10, 0.11, 1.0), metallic=0.45, roughness=0.52)
    chrome = s.mat("mat_bike_chrome", color=(0.82, 0.85, 0.88, 1.0), metallic=0.90, roughness=0.18)
    alloy = s.mat("mat_bike_alloy", color=(0.24, 0.26, 0.29, 1.0), metallic=0.68, roughness=0.36)
    engine = s.mat("mat_bike_engine", color=(0.56, 0.58, 0.61, 1.0), metallic=0.72, roughness=0.42)
    seat = s.mat("mat_bike_seat", color=(0.08, 0.08, 0.09, 1.0), metallic=0.0, roughness=0.84)
    rubber = s.mat("mat_bike_rubber", color=(0.06, 0.06, 0.07, 1.0), metallic=0.0, roughness=0.90)
    amber = s.mat("mat_bike_indicator", color=(0.95, 0.56, 0.08, 1.0), metallic=0.0, roughness=0.28)
    stripe = s.mat("mat_bike_stripe", color=(0.90, 0.88, 0.84, 1.0), metallic=0.20, roughness=0.34)
    plate = s.mat("mat_bike_plate", color=(0.12, 0.36, 0.18, 1.0), metallic=0.10, roughness=0.48)
    return {
        "paint": paint,
        "chassis": chassis,
        "chrome": chrome,
        "alloy": alloy,
        "engine": engine,
        "seat": seat,
        "rubber": rubber,
        "amber": amber,
        "stripe": stripe,
        "plate": plate,
    }


def build_frame():
    s = GlbScene()
    m = _add_shared_bike_mats(s)
    tail = s.mat("mat_bike_taillight", color=(0.78, 0.06, 0.06, 1.0), metallic=0.0, roughness=0.24)
    s.materials[tail]["emissiveFactor"] = [0.22, 0.02, 0.02]

    n = s.add_node("bike_125_frame")
    pb_paint = s.prim(n, m["paint"])
    pb_chassis = s.prim(n, m["chassis"])
    pb_chrome = s.prim(n, m["chrome"])
    pb_alloy = s.prim(n, m["alloy"])
    pb_engine = s.prim(n, m["engine"])
    pb_seat = s.prim(n, m["seat"])
    pb_rubber = s.prim(n, m["rubber"])
    pb_amber = s.prim(n, m["amber"])
    pb_stripe = s.prim(n, m["stripe"])
    pb_plate = s.prim(n, m["plate"])
    pb_tail = s.prim(n, tail)

    # 1. Tubular steel cradle & backbone frame
    _add_angled_box(pb_chassis, 0.0, 0.78, 0.44, 0.0, 0.62, -0.50, 0.065, 0.065)  # backbone
    _add_angled_box(pb_chassis, 0.0, 0.75, 0.42, 0.0, 0.30, 0.24, 0.048, 0.048)   # downtube
    _add_angled_box(pb_chassis, 0.0, 0.30, 0.24, 0.0, 0.28, -0.18, 0.055, 0.050)  # lower cradle
    _add_angled_box(pb_chassis, 0.0, 0.28, -0.18, 0.0, 0.66, -0.14, 0.050, 0.050) # seatpost
    # Subframe rails under seat
    for side in (-1.0, 1.0):
        _add_angled_box(pb_chassis, side * 0.09, 0.62, -0.16, side * 0.09, 0.68, -0.68, 0.030, 0.032)
        _add_angled_box(pb_chassis, side * 0.09, 0.32, -0.20, side * 0.09, 0.66, -0.58, 0.024, 0.024)
        # Rear swingarm
        _add_angled_box(pb_chassis, side * 0.085, 0.30, -0.18, side * 0.088, 0.30, -HALF_WHEELBASE, 0.028, 0.042)
        # Twin rear shock absorbers (black spring body + chrome lower rod)
        _add_angled_cyl(pb_chassis, side * 0.105, 0.34, -0.52, side * 0.105, 0.62, -0.44, 0.022, 0.022, segs=6)
        _add_angled_cyl(pb_chrome, side * 0.105, 0.30, -0.53, side * 0.105, 0.42, -0.50, 0.014, 0.014, segs=6)

    # 2. Classic 125cc commuter sculpted fuel tank (layered low-poly profile)
    pb_paint.add_box(0.0, 0.78, 0.14, 0.28, 0.18, 0.42)
    pb_paint.add_box(0.0, 0.87, 0.15, 0.22, 0.06, 0.36, skip_bottom=True)
    pb_paint.add_box(0.0, 0.75, 0.35, 0.23, 0.14, 0.11)  # tank knee shroud front
    pb_paint.add_box(0.0, 0.73, -0.07, 0.20, 0.12, 0.10) # taper into seat
    # Tank graphic stripe (both flanks) & chrome fuel cap
    for side in (-1.0, 1.0):
        pb_stripe.add_box(side * 0.143, 0.79, 0.14, 0.008, 0.036, 0.34)
    pb_chrome.add_cylinder(0.0, 0.90, 0.20, 0.038, 0.038, 0.016, segs=8, cap_top=True, cap_bottom=False)

    # 3. Painted commuter side panels & tail cowl
    for side in (-1.0, 1.0):
        pb_paint.add_box(side * 0.115, 0.56, -0.14, 0.036, 0.16, 0.30)
        pb_stripe.add_box(side * 0.136, 0.57, -0.14, 0.007, 0.022, 0.22)
        pb_paint.add_box(side * 0.105, 0.65, -0.52, 0.034, 0.11, 0.34)
    pb_paint.add_box(0.0, 0.66, -0.71, 0.21, 0.09, 0.09)

    # 4. Long flat two-up commuter seat
    pb_seat.add_box(0.0, 0.70, -0.22, 0.24, 0.09, 0.30)
    pb_seat.add_box(0.0, 0.735, -0.52, 0.25, 0.10, 0.34)
    pb_seat.add_box(0.0, 0.77, -0.49, 0.21, 0.035, 0.30, skip_bottom=True)
    # Rear chrome grab rail / pillion carrier
    _add_angled_box(pb_chrome, -0.10, 0.73, -0.66, -0.10, 0.76, -0.80, 0.018, 0.018)
    _add_angled_box(pb_chrome, 0.10, 0.73, -0.66, 0.10, 0.76, -0.80, 0.018, 0.018)
    _add_angled_box(pb_chrome, -0.10, 0.76, -0.80, 0.10, 0.76, -0.80, 0.018, 0.018)

    # 5. 125cc air-cooled single-cylinder engine + cooling fins
    pb_engine.add_box(0.0, 0.36, 0.04, 0.21, 0.17, 0.28) # crankcase
    pb_alloy.add_box(0.0, 0.50, 0.10, 0.15, 0.16, 0.16)  # cylinder block
    for fy in (0.45, 0.49, 0.53, 0.57):
        pb_engine.add_box(0.0, fy, 0.10, 0.185, 0.014, 0.185)  # cooling fins
    pb_engine.add_box(0.0, 0.60, 0.10, 0.16, 0.055, 0.17)      # cylinder head
    pb_alloy.add_box(0.0, 0.49, -0.05, 0.12, 0.11, 0.12)       # carb & airbox

    # 6. Exhaust header & chrome/black commuter muffler (rider's right = -X)
    _add_angled_cyl(pb_chrome, -0.08, 0.54, 0.17, -0.13, 0.25, 0.16, 0.019, 0.019, segs=6)
    _add_angled_cyl(pb_chrome, -0.13, 0.25, 0.16, -0.145, 0.24, -0.18, 0.020, 0.022, segs=6)
    _add_angled_cyl(pb_chassis, -0.145, 0.24, -0.18, -0.155, 0.32, -0.68, 0.046, 0.050, segs=8)
    _add_angled_cyl(pb_chrome, -0.155, 0.32, -0.68, -0.158, 0.33, -0.73, 0.042, 0.032, segs=8)
    # Chrome heat shield on outer flank of muffler
    pb_chrome.add_box(-0.198, 0.28, -0.44, 0.010, 0.048, 0.34)

    # 7. Enclosed chain guard & iconic Bangladeshi saree guard (rider's left = +X)
    pb_chassis.add_box(0.112, 0.30, -0.36, 0.028, 0.10, 0.44)
    pb_chassis.add_box(0.142, 0.44, -0.46, 0.010, 0.19, 0.26)
    pb_chrome.add_box(0.152, 0.35, -0.46, 0.050, 0.014, 0.18)  # lady footrest bar

    # 8. Leg crash guard & rider/pillion footpegs
    for side in (-1.0, 1.0):
        _add_angled_box(pb_chrome, 0.0, 0.56, 0.34, side * 0.24, 0.54, 0.30, 0.016, 0.016)
        _add_angled_box(pb_chrome, side * 0.24, 0.54, 0.30, side * 0.22, 0.36, 0.26, 0.016, 0.016)
        _add_angled_box(pb_chrome, side * 0.22, 0.36, 0.26, 0.0, 0.35, 0.24, 0.016, 0.016)
        # Rider footpeg
        pb_rubber.add_box(side * 0.19, 0.27, 0.00, 0.11, 0.028, 0.032)
        # Pillion footpeg
        pb_rubber.add_box(side * 0.18, 0.35, -0.40, 0.09, 0.024, 0.028)

    # 9. Rear fender / mudflap, tail lamp, rear indicators, green BD number plate
    _add_angled_box(pb_chassis, 0.0, 0.62, -0.72, 0.0, 0.36, -0.89, 0.15, 0.022)
    pb_tail.add_box(0.0, 0.67, -0.765, 0.12, 0.068, 0.036)
    for side in (-1.0, 1.0):
        pb_amber.add_box(side * 0.115, 0.60, -0.77, 0.042, 0.028, 0.028)
    pb_plate.add_box(0.0, 0.50, -0.815, 0.135, 0.082, 0.010)
    pb_stripe.add_box(0.0, 0.50, -0.822, 0.105, 0.018, 0.004)

    return s.export(os.path.join(VEHICLES_DIR, "bike_125_frame.glb"))


def build_fork():
    """Steerable front fork assembly pivoted at steering head (0, 0, 0)."""
    s = GlbScene()
    m = _add_shared_bike_mats(s)
    head = s.mat("mat_bike_headlight", color=(0.94, 0.94, 0.88, 1.0), metallic=0.05, roughness=0.14)
    s.materials[head]["emissiveFactor"] = [0.05, 0.05, 0.04]
    glass = s.mat("mat_bike_visor", color=(0.07, 0.09, 0.12, 1.0), metallic=0.30, roughness=0.12)

    n = s.add_node("bike_125_fork")
    pb_paint = s.prim(n, m["paint"])
    pb_chassis = s.prim(n, m["chassis"])
    pb_chrome = s.prim(n, m["chrome"])
    pb_alloy = s.prim(n, m["alloy"])
    pb_rubber = s.prim(n, m["rubber"])
    pb_amber = s.prim(n, m["amber"])
    pb_stripe = s.prim(n, m["stripe"])
    pb_head = s.prim(n, head)
    pb_glass = s.prim(n, glass)

    # Axle position relative to steering head (0, 0.78, 0.44) -> (0, 0.30, 0.58)
    ax_y = WHEEL_RADIUS - STEER_PIVOT_Y     # -0.48
    ax_z = HALF_WHEELBASE - STEER_PIVOT_Z   # +0.14

    # Upper & lower triple clamps
    pb_alloy.add_box(0.0, 0.12, -0.02, 0.19, 0.032, 0.085)
    pb_alloy.add_box(0.0, -0.06, 0.02, 0.19, 0.030, 0.080)
    # Twin telescopic fork tubes (upper chrome stanchions + lower dark sliders)
    for side in (-1.0, 1.0):
        x = side * 0.078
        mid_y = (0.12 + ax_y) * 0.52
        mid_z = (-0.02 + ax_z) * 0.52
        _add_angled_cyl(pb_chrome, x, 0.13, -0.02, x, mid_y, mid_z, 0.017, 0.017, segs=6)
        _add_angled_cyl(pb_chassis, x, mid_y, mid_z, x, ax_y, ax_z, 0.023, 0.021, segs=6)

    # Painted front mudguard hugging front wheel
    pb_paint.add_box(0.0, ax_y + 0.33, ax_z, 0.125, 0.026, 0.24)
    _add_angled_box(pb_paint, 0.0, ax_y + 0.32, ax_z + 0.11, 0.0, ax_y + 0.22, ax_z + 0.26, 0.118, 0.024)
    _add_angled_box(pb_paint, 0.0, ax_y + 0.32, ax_z - 0.11, 0.0, ax_y + 0.14, ax_z - 0.25, 0.118, 0.024)

    # Commuter headlamp visor cowl + lens + amber turn signals
    pb_paint.add_box(0.0, 0.08, 0.10, 0.22, 0.17, 0.15)
    pb_glass.add_box(0.0, 0.19, 0.075, 0.17, 0.095, 0.065)
    pb_stripe.add_box(0.0, 0.155, 0.145, 0.19, 0.016, 0.018)
    pb_head.add_box(0.0, 0.065, 0.178, 0.155, 0.105, 0.022)
    for side in (-1.0, 1.0):
        pb_amber.add_box(side * 0.135, 0.085, 0.115, 0.044, 0.030, 0.032)

    # Speedometer twin-pod cluster visible in 1P cockpit view
    pb_chassis.add_box(0.0, 0.185, 0.015, 0.15, 0.048, 0.068)
    pb_stripe.add_box(-0.036, 0.211, 0.012, 0.042, 0.004, 0.040)
    pb_stripe.add_box(0.036, 0.211, 0.012, 0.042, 0.004, 0.040)

    # Handlebar, rubber grips, levers, and rearview mirrors
    _add_angled_cyl(pb_chrome, -0.04, 0.13, -0.03, -0.14, 0.21, -0.07, 0.012, 0.012, segs=6)
    _add_angled_cyl(pb_chrome, 0.04, 0.13, -0.03, 0.14, 0.21, -0.07, 0.012, 0.012, segs=6)
    _add_angled_cyl(pb_chrome, -0.14, 0.21, -0.07, -0.24, 0.215, -0.10, 0.012, 0.012, segs=6)
    _add_angled_cyl(pb_chrome, 0.14, 0.21, -0.07, 0.24, 0.215, -0.10, 0.012, 0.012, segs=6)
    for side in (-1.0, 1.0):
        _add_angled_cyl(pb_rubber, side * 0.23, 0.215, -0.095, side * 0.34, 0.215, -0.115, 0.017, 0.017, segs=6)
        pb_alloy.add_box(side * 0.25, 0.215, -0.068, 0.095, 0.010, 0.014)  # brake/clutch lever
        # Rearview mirror stalk + head
        _add_angled_cyl(pb_chassis, side * 0.18, 0.22, -0.07, side * 0.24, 0.33, -0.05, 0.007, 0.007, segs=5)
        pb_chassis.add_box(side * 0.255, 0.345, -0.048, 0.095, 0.052, 0.020)

    return s.export(os.path.join(VEHICLES_DIR, "bike_125_fork.glb"))


def build_wheel():
    """Single 5-spoke alloy commuter wheel + tire centered at (0, 0, 0), rolling radius 0.30 m."""
    s = GlbScene()
    m = _add_shared_bike_mats(s)
    n = s.add_node("bike_125_wheel")
    pb_rubber = s.prim(n, m["rubber"])
    pb_alloy = s.prim(n, m["alloy"])
    pb_chrome = s.prim(n, m["chrome"])

    # Outer tire torus (major + minor = 0.252 + 0.048 = 0.300 m)
    _add_torus_x(pb_rubber, major_r=WHEEL_RADIUS - TIRE_TUBE_R, minor_r=TIRE_TUBE_R, seg_u=18, seg_v=6, x_scale=0.92)
    # Inner alloy rim band
    _add_torus_x(pb_alloy, major_r=0.205, minor_r=0.016, seg_u=16, seg_v=5, x_scale=1.35)
    # Center hub & axle
    _add_angled_cyl(pb_chrome, -0.052, 0.0, 0.0, 0.052, 0.0, 0.0, 0.046, 0.046, segs=10)
    # 5 alloy spokes
    for k in range(5):
        a = (k / 5.0) * 2.0 * math.pi
        cy = math.cos(a) * 0.202
        cz = math.sin(a) * 0.202
        _add_angled_box(pb_alloy, 0.0, math.cos(a) * 0.04, math.sin(a) * 0.04, 0.0, cy, cz, 0.020, 0.022)

    return s.export(os.path.join(VEHICLES_DIR, "bike_125_wheel.glb"))


def build_kickstand():
    """Side kickstand pivoted at hinge (0, 0, 0), hanging straight down along -Y."""
    s = GlbScene()
    chassis = s.mat("mat_bike_chassis", color=(0.10, 0.11, 0.12, 1.0), metallic=0.55, roughness=0.45)
    n = s.add_node("bike_125_kickstand")
    pb = s.prim(n, chassis)
    _add_angled_cyl(pb, 0.0, 0.0, 0.0, 0.04, -0.26, -0.02, 0.012, 0.009, segs=6)
    pb.add_box(0.045, -0.265, -0.02, 0.045, 0.012, 0.038)
    return s.export(os.path.join(VEHICLES_DIR, "bike_125_kickstand.glb"))


def build_headlight_beam():
    """Soft translucent warm-white headlight cone pivoted at (0,0,0), opening along +Z."""
    s = GlbScene()
    beam = s.mat(
        "mat_bike_beam",
        color=(1.0, 0.95, 0.80, 0.16),
        metallic=0.0,
        roughness=0.95,
        double_sided=True,
        alpha_mode="BLEND",
    )
    s.materials[beam]["emissiveFactor"] = [0.65, 0.60, 0.45]
    n = s.add_node("bike_headlight_beam")
    pb = s.prim(n, beam)
    # 10-sided open frustum pointing gently downward along +Z (6.2 m length)
    _add_angled_cyl(pb, 0.0, 0.0, 0.0, 0.0, -0.58, 6.2, 0.075, 1.48, segs=10, cap_a=False, cap_b=False)
    return s.export(os.path.join(VEHICLES_DIR, "bike_headlight_beam.glb"))


def main():
    os.makedirs(VEHICLES_DIR, exist_ok=True)
    builders = [
        ("bike_125_frame.glb", build_frame),
        ("bike_125_fork.glb", build_fork),
        ("bike_125_wheel.glb", build_wheel),
        ("bike_125_kickstand.glb", build_kickstand),
        ("bike_headlight_beam.glb", build_headlight_beam),
    ]
    total_tris = 0
    total_bytes = 0
    for name, fn in builders:
        tris, size_bytes = fn()
        total_tris += tris
        total_bytes += size_bytes
        print(f"  {name:24s} -> {tris:4d} tris, {size_bytes:6d} bytes")
    print(f"Total: {total_tris} tris, {total_bytes} bytes")
    if total_tris >= 2200:
        raise SystemExit(f"Triangle budget exceeded: {total_tris} >= 2200")


if __name__ == "__main__":
    main()
