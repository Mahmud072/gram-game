#!/usr/bin/env python3
"""
Milestone 5 deterministic procedural PBR texture upgrader and lightweight glTF 2.0 (.glb)
atmosphere/FX generator for Amar Gram (আমার গ্রাম).

All generated models and textures are clearly labeled pure-Python procedural starter assets
(no Pillow/PIL, no Blender, no matc required) targeting Google Filament's gltfio UbershaderProvider.
Drop-in studio/CC0 replacements can overwrite any output file with zero Kotlin changes.

Upgrades 8 procedural PBR textures (256x256 RGB PNGs) in app/src/main/assets/textures/:
  - tex_water_albedo.png, tex_water_normal.png
  - tex_bamboo_albedo.png, tex_banana_leaf_albedo.png
  - tex_foliage_albedo.png, tex_wood_albedo.png
  - tex_rice_albedo.png, tex_bark_albedo.png

Adds 8 lightweight procedural .glb assets in app/src/main/assets/models/environment/:
  - sky_sun.glb, sky_moon.glb, sky_stars.glb, sky_cloud.glb
  - firefly.glb, water_ripple.glb, fx_smoke_puff.glb, fx_particle_orb.glb
"""

import math
import os
import random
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
    generate_sobel_normal,
    hash2,
    tile_noise,
    v_cross,
    v_norm,
    write_png_rgb,
)

ENV_DIR = os.path.join(MOD_DIR, "environment")
TMP_WATER_HEIGHT = "/tmp/h_water_m5.raw"


def set_emissive(scene: GlbScene, mat_idx: int, rgb: tuple) -> None:
    scene.materials[mat_idx]["emissiveFactor"] = [
        float(rgb[0]),
        float(rgb[1]),
        float(rgb[2]),
    ]


def upgrade_procedural_textures() -> list:
    """Upgrades 8 key procedural PBR textures (256x256) with richer multi-scale detail."""
    os.makedirs(TEX_DIR, exist_ok=True)
    sz = 256
    inv_sz = 1.0 / sz
    two_pi = 2.0 * math.pi
    buf = bytearray(sz * sz * 3)
    written = []

    # 1 & 2. Water albedo + crisp multi-scale Sobel normal map (emerald-teal rural pond)
    h_water = bytearray(sz * sz)
    for y in range(sz):
        v = y * inv_sz
        row = y * sz
        for x in range(sz):
            u = x * inv_sz
            n_lo = fbm_tile(u, v, 4, 3, 503)
            n_hi = fbm_tile(u, v, 16, 2, 521)
            w1 = math.sin((u * 5.0 + v * 3.0 + n_lo * 1.4) * two_pi) * 0.5 + 0.5
            w2 = math.sin((u * 3.0 - v * 6.0 + n_hi * 0.9) * two_pi) * 0.5 + 0.5
            ripple = 0.42 * n_lo + 0.28 * w1 + 0.18 * w2 + 0.12 * n_hi
            caustic = max(0.0, 1.0 - abs(w1 - w2) * 5.2) ** 2
            h_water[row + x] = clamp_u8(ripple * 255.0)

            depth = 0.78 + 0.30 * ripple
            spec = caustic * 36.0
            i = (row + x) * 3
            buf[i] = clamp_u8(44.0 * depth + spec * 0.65)
            buf[i + 1] = clamp_u8(90.0 * depth + spec * 0.92)
            buf[i + 2] = clamp_u8(82.0 * depth + spec * 0.96)
    p_wa = os.path.join(TEX_DIR, "tex_water_albedo.png")
    write_png_rgb(p_wa, sz, sz, bytes(buf))
    written.append(p_wa)

    p_wn = os.path.join(TEX_DIR, "tex_water_normal.png")
    try:
        with open(TMP_WATER_HEIGHT, "wb") as f:
            f.write(bytes(h_water))
        generate_sobel_normal(TMP_WATER_HEIGHT, p_wn, sz, 1.45)
        written.append(p_wn)
    finally:
        if os.path.exists(TMP_WATER_HEIGHT):
            os.remove(TMP_WATER_HEIGHT)

    # 3. Bamboo culms (woven/slatted golden-olive stalks with twin raised node rings & sheen)
    for y in range(sz):
        v = y * inv_sz
        row = y * sz
        for x in range(sz):
            u = x * inv_sz
            culm_f = u * 8.0
            cid = int(culm_f)
            cu = culm_f - cid
            cyl = 0.66 + 0.34 * math.sin(cu * math.pi)
            sheen = max(0.0, math.sin((cu - 0.12) * math.pi)) ** 5 * 0.18
            seam = 0.44 if (cu < 0.055 or cu > 0.945) else (0.82 if (cu < 0.09 or cu > 0.91) else 1.0)
            np_ = (v * 3.0 + cid * 0.37) % 1.0
            dnode = abs(np_ - 0.5)
            if dnode < 0.016:
                node = 0.62
            elif dnode < 0.036:
                node = 1.12
            elif dnode < 0.058:
                node = 0.80
            else:
                node = 1.0
            fiber = fbm_tile(u * 4.0, v * 0.5, 16, 3, 541)
            fine = math.sin(cu * 24.0 * math.pi + fiber * 1.5) * 0.04 + 0.96
            warm = hash2(cid, 5, 547)
            tint = 0.86 + 0.24 * hash2(cid, 2, 557)
            m = (cyl + sheen) * seam * node * tint * fine * (0.86 + 0.22 * fiber)
            i = (row + x) * 3
            buf[i] = clamp_u8((150.0 + 22.0 * warm) * m)
            buf[i + 1] = clamp_u8((146.0 + 10.0 * warm) * m)
            buf[i + 2] = clamp_u8((88.0 - 8.0 * warm) * m)
    p_bam = os.path.join(TEX_DIR, "tex_bamboo_albedo.png")
    write_png_rgb(p_bam, sz, sz, bytes(buf))
    written.append(p_bam)

    # 4. Banana & palm leaf (crisp chevron veins, sunlit pale midrib, subtle gloss mottle)
    for y in range(sz):
        v = y * inv_sz
        row = y * sz
        for x in range(sz):
            u = x * inv_sz
            du = abs(u - 0.5)
            rib_d = du * 2.0
            vein = 0.84 + 0.16 * math.sin((v * 44.0 + du * 18.0) * math.pi)
            sub_vein = 0.94 + 0.06 * math.sin((v * 88.0 + du * 36.0) * math.pi)
            mottle = fbm_tile(u, v, 8, 3, 563)
            edge_warm = max(0.0, (rib_d - 0.78) / 0.22)
            base_m = vein * sub_vein * (0.80 + 0.30 * mottle)
            r = (66.0 + 18.0 * edge_warm) * base_m
            g = (128.0 + 8.0 * mottle - 10.0 * edge_warm) * base_m
            b = 44.0 * base_m
            if du < 0.048:
                t = 1.0 - (du / 0.048)
                t2 = t * t
                r = r * (1.0 - t2) + 162.0 * t2
                g = g * (1.0 - t2) + 186.0 * t2
                b = b * (1.0 - t2) + 92.0 * t2
            i = (row + x) * 3
            buf[i] = clamp_u8(r)
            buf[i + 1] = clamp_u8(g)
            buf[i + 2] = clamp_u8(b)
    p_ban = os.path.join(TEX_DIR, "tex_banana_leaf_albedo.png")
    write_png_rgb(p_ban, sz, sz, bytes(buf))
    written.append(p_ban)

    # 5. Shade-tree foliage (layered dappled tropical canopy with sunlit leaf clusters)
    for y in range(sz):
        v = y * inv_sz
        row = y * sz
        for x in range(sz):
            u = x * inv_sz
            macro = fbm_tile(u, v, 6, 3, 577)
            mid = tile_noise(u, v, 16, 587)
            micro = tile_noise(u, v, 32, 593)
            speck = tile_noise(u, v, 64, 599)
            cluster = 0.45 * macro + 0.30 * mid + 0.15 * micro + 0.10 * speck
            sun = max(0.0, (cluster - 0.56) * 2.1)
            shade = 0.56 + 0.62 * cluster
            i = (row + x) * 3
            buf[i] = clamp_u8(46.0 * shade + 34.0 * sun)
            buf[i + 1] = clamp_u8(94.0 * shade + 38.0 * sun)
            buf[i + 2] = clamp_u8(38.0 * shade + 10.0 * sun)
    p_fol = os.path.join(TEX_DIR, "tex_foliage_albedo.png")
    write_png_rgb(p_fol, sz, sz, bytes(buf))
    written.append(p_fol)

    # 6. Seasoned tropical timber wood planks (grain waves, knots, beveled seams)
    knots = [(0.11, 0.28, 0.045), (0.50, 0.68, 0.055), (0.88, 0.42, 0.040)]
    for y in range(sz):
        v = y * inv_sz
        row = y * sz
        for x in range(sz):
            u = x * inv_sz
            pf = u * 5.0
            plank = int(pf)
            pu = pf - plank
            seam = 0.36 if (pu < 0.03 or pu > 0.97) else (0.80 if (pu < 0.065 or pu > 0.935) else 1.0)
            warp = 0.0
            knot_dark = 1.0
            for ku, kv, kr in knots:
                du = min(abs(u - ku), 1.0 - abs(u - ku))
                dv = min(abs(v - kv), 1.0 - abs(v - kv)) * 0.45
                d = math.hypot(du, dv)
                if d < kr * 2.5:
                    warp += (1.0 - d / (kr * 2.5)) * 1.4
                if d < kr:
                    knot_dark *= 0.55 + 0.45 * (d / kr)
            streak = fbm_tile(u * 2.5 + plank * 0.19, v * 0.35, 12, 3, 607)
            ring = 0.5 + 0.5 * math.sin((pu * 11.0 + streak * 5.5 + warp) * math.pi)
            fine = 0.92 + 0.12 * tile_noise(u, v, 32, 613)
            var = 0.84 + 0.26 * hash2(plank, 3, 617)
            tone = (0.74 + 0.34 * streak) * (0.82 + 0.24 * ring) * fine * seam * var * knot_dark
            i = (row + x) * 3
            buf[i] = clamp_u8(122.0 * tone)
            buf[i + 1] = clamp_u8(86.0 * tone)
            buf[i + 2] = clamp_u8(56.0 * tone)
    p_wood = os.path.join(TEX_DIR, "tex_wood_albedo.png")
    write_png_rgb(p_wood, sz, sz, bytes(buf))
    written.append(p_wood)

    # 7. Rice paddy stalks (lush emerald-green base blending to sunlit golden-chartreuse tips)
    for y in range(sz):
        v = y * inv_sz
        row = y * sz
        tip = max(0.0, (1.0 - v - 0.35) / 0.65)
        tip2 = tip * tip
        for x in range(sz):
            u = x * inv_sz
            n = fbm_tile(u, v, 10, 3, 631)
            b1 = 0.72 + 0.32 * math.sin((u * 34.0 + n * 1.8) * math.pi)
            b2 = 0.86 + 0.14 * math.sin(u * 68.0 * math.pi)
            grain_tip = tile_noise(u, v, 48, 641) * tip2 * 28.0
            grad = 0.72 + 0.34 * (1.0 - v)
            m = b1 * b2 * grad * (0.84 + 0.24 * n)
            i = (row + x) * 3
            buf[i] = clamp_u8((88.0 + 48.0 * tip2) * m + grain_tip)
            buf[i + 1] = clamp_u8((142.0 + 18.0 * tip) * m + grain_tip * 0.7)
            buf[i + 2] = clamp_u8((44.0 - 8.0 * tip2) * m)
    p_rice = os.path.join(TEX_DIR, "tex_rice_albedo.png")
    write_png_rgb(p_rice, sz, sz, bytes(buf))
    written.append(p_rice)

    # 8. Tropical tree bark (deep vertical furrows, horizontal lenticel rings, subtle moss flecks)
    for y in range(sz):
        v = y * inv_sz
        row = y * sz
        for x in range(sz):
            u = x * inv_sz
            macro = fbm_tile(u, v, 8, 3, 653)
            furrow_n = fbm_tile(u * 3.0, v * 0.5, 16, 3, 659)
            ridge = 0.5 + 0.5 * math.sin((u * 18.0 + macro * 2.2) * math.pi)
            rings = 0.88 + 0.12 * math.sin(v * 28.0 * math.pi + macro * 2.4)
            moss_n = tile_noise(u, v, 12, 661)
            moss = max(0.0, (moss_n - 0.68) * 3.1) * (1.0 - ridge * 0.6)
            tone = (0.50 + 0.42 * furrow_n + 0.24 * ridge) * rings
            i = (row + x) * 3
            buf[i] = clamp_u8(100.0 * tone * (1.0 - moss) + 54.0 * moss)
            buf[i + 1] = clamp_u8(84.0 * tone * (1.0 - moss) + 78.0 * moss)
            buf[i + 2] = clamp_u8(66.0 * tone * (1.0 - moss) + 40.0 * moss)
    p_bark = os.path.join(TEX_DIR, "tex_bark_albedo.png")
    write_png_rgb(p_bark, sz, sz, bytes(buf))
    written.append(p_bark)

    return written


def _add_octahedron(pb, cx: float, cy: float, cz: float, r: float) -> None:
    top = (cx, cy + r, cz)
    bot = (cx, cy - r, cz)
    e = (cx + r, cy, cz)
    w = (cx - r, cy, cz)
    s = (cx, cy, cz + r)
    n = (cx, cy, cz - r)
    pb.add_tri(top, s, e)
    pb.add_tri(top, e, n)
    pb.add_tri(top, n, w)
    pb.add_tri(top, w, s)
    pb.add_tri(bot, e, s)
    pb.add_tri(bot, n, e)
    pb.add_tri(bot, w, n)
    pb.add_tri(bot, s, w)


def _add_ring(pb, r_in: float, r_out: float, segs: int = 20, y: float = 0.0) -> None:
    for s in range(segs):
        a0 = (s / segs) * 2.0 * math.pi
        a1 = ((s + 1) / segs) * 2.0 * math.pi
        c0, s0 = math.cos(a0), math.sin(a0)
        c1, s1 = math.cos(a1), math.sin(a1)
        p0 = (c0 * r_in, y, s0 * r_in)
        p1 = (c0 * r_out, y, s0 * r_out)
        p2 = (c1 * r_out, y, s1 * r_out)
        p3 = (c1 * r_in, y, s1 * r_in)
        pb.add_quad(p0, p3, p2, p1, (0.0, 0.0), (1.0, 0.0), (1.0, 1.0), (0.0, 1.0), (0.0, 1.0, 0.0))


def build_sky_sun() -> tuple:
    s = GlbScene()
    m_core = s.mat("sun_core", color=(1.0, 0.96, 0.80, 1.0), roughness=0.25)
    set_emissive(s, m_core, (1.0, 0.93, 0.70))
    m_halo = s.mat("sun_halo", color=(1.0, 0.88, 0.56, 0.24), roughness=0.95, alpha_mode="BLEND")
    set_emissive(s, m_halo, (1.0, 0.86, 0.52))
    root = s.add_node("sky_sun_root")
    s.prim(root, m_core).add_sphere_cluster(0.0, 0.0, 0.0, 4.8, 4.8, 4.8, rings=8, segs=12, jitter=0.0, seed=1)
    s.prim(root, m_halo).add_sphere_cluster(0.0, 0.0, 0.0, 7.8, 7.8, 7.8, rings=6, segs=10, jitter=0.0, seed=2)
    return s.export(os.path.join(ENV_DIR, "sky_sun.glb"))


def build_sky_moon() -> tuple:
    s = GlbScene()
    m_core = s.mat("moon_core", color=(0.94, 0.96, 1.0, 1.0), roughness=0.65)
    set_emissive(s, m_core, (0.88, 0.93, 1.0))
    m_halo = s.mat("moon_halo", color=(0.80, 0.88, 1.0, 0.18), roughness=0.95, alpha_mode="BLEND")
    set_emissive(s, m_halo, (0.76, 0.86, 1.0))
    root = s.add_node("sky_moon_root")
    s.prim(root, m_core).add_sphere_cluster(0.0, 0.0, 0.0, 3.6, 3.6, 3.6, rings=8, segs=12, jitter=0.0, seed=3)
    s.prim(root, m_halo).add_sphere_cluster(0.0, 0.0, 0.0, 5.8, 5.8, 5.8, rings=6, segs=10, jitter=0.0, seed=4)
    return s.export(os.path.join(ENV_DIR, "sky_moon.glb"))


def build_sky_stars() -> tuple:
    """Upper-hemisphere starfield dome (r=86m) safely inside LOW graphics far clip (115m)."""
    s = GlbScene()
    m_cool = s.mat("star_cool", color=(0.94, 0.97, 1.0, 1.0), roughness=0.4, double_sided=True)
    set_emissive(s, m_cool, (0.94, 0.97, 1.0))
    m_warm = s.mat("star_warm", color=(1.0, 0.95, 0.82, 1.0), roughness=0.4, double_sided=True)
    set_emissive(s, m_warm, (1.0, 0.93, 0.78))
    root = s.add_node("sky_stars_root")
    pb_cool = s.prim(root, m_cool)
    pb_warm = s.prim(root, m_warm)

    rng = random.Random(5050)
    radius = 86.0
    for i in range(148):
        az = rng.uniform(0.0, 2.0 * math.pi)
        el = math.radians(rng.uniform(13.0, 86.0))
        ce, se = math.cos(el), math.sin(el)
        dx, dy, dz = ce * math.cos(az), se, ce * math.sin(az)
        cx, cy, cz = dx * radius, dy * radius, dz * radius
        inward = (-dx, -dy, -dz)
        ref = (1.0, 0.0, 0.0) if abs(dy) > 0.9 else (0.0, 1.0, 0.0)
        right = v_norm(v_cross(ref, inward))
        up = v_norm(v_cross(inward, right))
        sz = rng.uniform(0.24, 0.52) * (1.28 if (i % 11 == 0) else 1.0)
        p0 = (cx - right[0] * sz, cy - right[1] * sz, cz - right[2] * sz)
        p1 = (cx - up[0] * sz, cy - up[1] * sz, cz - up[2] * sz)
        p2 = (cx + right[0] * sz, cy + right[1] * sz, cz + right[2] * sz)
        p3 = (cx + up[0] * sz, cy + up[1] * sz, cz + up[2] * sz)
        pb = pb_warm if (i % 3 == 0) else pb_cool
        pb.add_quad(p0, p1, p2, p3, n=inward)
    return s.export(os.path.join(ENV_DIR, "sky_stars.glb"))


def build_sky_cloud() -> tuple:
    """Soft clustered Bengali-sky cumulus cloud centered at origin (approx 10m x 3m x 6m)."""
    s = GlbScene()
    m_cloud = s.mat(
        "cloud_puff",
        color=(0.98, 0.98, 1.0, 0.88),
        roughness=0.98,
        alpha_mode="BLEND",
    )
    set_emissive(s, m_cloud, (0.44, 0.46, 0.50))
    root = s.add_node("sky_cloud_root")
    pb = s.prim(root, m_cloud)
    puffs = [
        (0.0, 0.9, 0.0, 2.8, 1.55, 2.2, 11),
        (-2.5, 0.45, 0.3, 2.2, 1.25, 1.85, 12),
        (2.6, 0.5, -0.2, 2.3, 1.20, 1.9, 13),
        (-1.2, 1.25, -0.9, 2.0, 1.35, 1.7, 14),
        (1.3, 1.15, 0.85, 1.95, 1.25, 1.65, 15),
        (0.2, 0.25, 0.1, 4.1, 0.78, 2.4, 16),
    ]
    for cx, cy, cz, rx, ry, rz, seed in puffs:
        pb.add_sphere_cluster(cx, cy, cz, rx, ry, rz, rings=5, segs=8, jitter=0.07, seed=seed)
    return s.export(os.path.join(ENV_DIR, "sky_cloud.glb"))


def build_firefly() -> tuple:
    s = GlbScene()
    m_core = s.mat("firefly_core", color=(0.94, 1.0, 0.50, 1.0), roughness=0.25)
    set_emissive(s, m_core, (0.86, 1.0, 0.34))
    m_glow = s.mat("firefly_glow", color=(0.88, 1.0, 0.42, 0.30), roughness=0.9, alpha_mode="BLEND")
    set_emissive(s, m_glow, (0.80, 1.0, 0.30))
    root = s.add_node("firefly_root")
    _add_octahedron(s.prim(root, m_core), 0.0, 0.0, 0.0, 0.075)
    _add_octahedron(s.prim(root, m_glow), 0.0, 0.0, 0.0, 0.145)
    return s.export(os.path.join(ENV_DIR, "firefly.glb"))


def build_water_ripple() -> tuple:
    s = GlbScene()
    m_ring = s.mat(
        "water_ripple_ring",
        color=(0.88, 0.97, 0.97, 0.48),
        roughness=0.45,
        double_sided=True,
        alpha_mode="BLEND",
    )
    set_emissive(s, m_ring, (0.36, 0.50, 0.50))
    root = s.add_node("water_ripple_root")
    pb = s.prim(root, m_ring)
    _add_ring(pb, 0.74, 1.00, segs=20, y=0.0)
    _add_ring(pb, 0.44, 0.56, segs=16, y=0.002)
    return s.export(os.path.join(ENV_DIR, "water_ripple.glb"))


def build_fx_smoke_puff() -> tuple:
    s = GlbScene()
    m_smoke = s.mat(
        "smoke_puff",
        color=(0.88, 0.87, 0.84, 0.44),
        roughness=0.98,
        alpha_mode="BLEND",
    )
    set_emissive(s, m_smoke, (0.30, 0.30, 0.29))
    root = s.add_node("fx_smoke_puff_root")
    pb = s.prim(root, m_smoke)
    pb.add_sphere_cluster(0.0, 0.0, 0.0, 0.38, 0.32, 0.36, rings=5, segs=8, jitter=0.18, seed=31)
    pb.add_sphere_cluster(0.22, 0.10, -0.10, 0.24, 0.22, 0.24, rings=4, segs=6, jitter=0.14, seed=32)
    pb.add_sphere_cluster(-0.20, -0.05, 0.14, 0.22, 0.20, 0.22, rings=4, segs=6, jitter=0.14, seed=33)
    return s.export(os.path.join(ENV_DIR, "fx_smoke_puff.glb"))


def build_fx_particle_orb() -> tuple:
    s = GlbScene()
    m_orb = s.mat("particle_orb", color=(1.0, 1.0, 1.0, 1.0), roughness=0.72)
    set_emissive(s, m_orb, (0.38, 0.38, 0.38))
    root = s.add_node("fx_particle_orb_root")
    _add_octahedron(s.prim(root, m_orb), 0.0, 0.0, 0.0, 0.11)
    return s.export(os.path.join(ENV_DIR, "fx_particle_orb.glb"))


def main() -> None:
    os.makedirs(ENV_DIR, exist_ok=True)
    textures = upgrade_procedural_textures()
    print(f"Upgraded {len(textures)} procedural PBR textures:")
    for t in textures:
        print(f"  - {os.path.basename(t)}: {os.path.getsize(t):,} bytes")

    builders = [
        ("sky_sun.glb", build_sky_sun),
        ("sky_moon.glb", build_sky_moon),
        ("sky_stars.glb", build_sky_stars),
        ("sky_cloud.glb", build_sky_cloud),
        ("firefly.glb", build_firefly),
        ("water_ripple.glb", build_water_ripple),
        ("fx_smoke_puff.glb", build_fx_smoke_puff),
        ("fx_particle_orb.glb", build_fx_particle_orb),
    ]
    total_bytes = 0
    print(f"Generated {len(builders)} Milestone 5 procedural .glb models:")
    for name, fn in builders:
        tris, size = fn()
        total_bytes += size
        print(f"  - environment/{name}: {tris} tris, {size:,} bytes")
    print(f"Total new GLB bytes: {total_bytes:,}")


if __name__ == "__main__":
    main()
