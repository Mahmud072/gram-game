#!/usr/bin/env python3
"""
Deterministic starter PBR texture and binary glTF 2.0 (.glb) generator for Amar Gram (আমার গ্রাম).

All generated .glb meshes are clearly labeled starter/placeholder geometry designed for
Google Filament's gltfio UbershaderProvider. Replace any .glb in app/src/main/assets/models/
with a real Blender/CC0 .glb (Y-up, meters, origin at ground pivot) without changing Kotlin code.
"""

import json
import math
import os
import random
import struct
import zlib

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
ASSETS = os.path.join(ROOT, "app", "src", "main", "assets")
TEX_DIR = os.path.join(ASSETS, "textures")
MOD_DIR = os.path.join(ASSETS, "models")

# ---------------------------------------------------------------------------
# Pure-Python PNG writer + deterministic procedural PBR textures & normals
# ---------------------------------------------------------------------------

def write_png_rgb(path: str, width: int, height: int, rgb_bytes: bytes) -> None:
    raw = bytearray()
    stride = width * 3
    for y in range(height):
        raw.append(0)
        raw.extend(rgb_bytes[y * stride:(y + 1) * stride])

    def chunk(tag: bytes, data: bytes) -> bytes:
        return struct.pack(">I", len(data)) + tag + data + struct.pack(">I", zlib.crc32(tag + data) & 0xFFFFFFFF)

    ihdr = struct.pack(">IIBBBBB", width, height, 8, 2, 0, 0, 0)
    data = b"\x89PNG\r\n\x1a\n" + chunk(b"IHDR", ihdr) + chunk(b"IDAT", zlib.compress(bytes(raw), 6)) + chunk(b"IEND", b"")
    with open(path, "wb") as f:
        f.write(data)


def hash2(ix: int, iy: int, seed: int) -> float:
    n = (ix * 374761393 + iy * 668265263 + seed * 1442695041) & 0xFFFFFFFF
    n = ((n ^ (n >> 13)) * 1274126177) & 0xFFFFFFFF
    return ((n ^ (n >> 16)) & 0xFFFFFF) / 16777216.0


def tile_noise(x: float, y: float, period: int, seed: int) -> float:
    fx = (x * period) % period
    fy = (y * period) % period
    ix = int(math.floor(fx))
    iy = int(math.floor(fy))
    tx = fx - ix
    ty = fy - iy
    ux = tx * tx * (3.0 - 2.0 * tx)
    uy = ty * ty * (3.0 - 2.0 * ty)
    x1 = (ix + 1) % period
    y1 = (iy + 1) % period
    a = hash2(ix, iy, seed)
    b = hash2(x1, iy, seed)
    c = hash2(ix, y1, seed)
    d = hash2(x1, y1, seed)
    return a + (b - a) * ux + (c - a) * uy + (a - b - c + d) * ux * uy


def fbm_tile(u: float, v: float, base_p: int, octaves: int, seed: int) -> float:
    val = 0.0
    amp = 0.5
    norm = 0.0
    p = base_p
    for i in range(octaves):
        val += amp * tile_noise(u, v, p, seed + i * 31)
        norm += amp
        amp *= 0.5
        p *= 2
    return val / norm


def clamp_u8(v: float) -> int:
    if v < 0.0:
        return 0
    if v > 255.0:
        return 255
    return int(v)


def generate_sobel_normal(raw_path: str, out_png: str, size: int = 256, strength: float = 2.2) -> None:
    if not os.path.exists(raw_path):
        return
    with open(raw_path, "rb") as f:
        h = f.read()
    out = bytearray(size * size * 3)
    mask = size - 1
    for y in range(size):
        ym = (y - 1) & mask
        yp = (y + 1) & mask
        ry = y * size
        rym = ym * size
        ryp = yp * size
        for x in range(size):
            xm = (x - 1) & mask
            xp = (x + 1) & mask
            tl = h[rym + xm] / 255.0
            tc = h[rym + x] / 255.0
            tr = h[rym + xp] / 255.0
            ml = h[ry + xm] / 255.0
            mr = h[ry + xp] / 255.0
            bl = h[ryp + xm] / 255.0
            bc = h[ryp + x] / 255.0
            br = h[ryp + xp] / 255.0
            dx = (tr + 2.0 * mr + br) - (tl + 2.0 * ml + bl)
            dy = (bl + 2.0 * bc + br) - (tl + 2.0 * tc + tr)
            nx = -dx * strength
            ny = -dy * strength
            nz = 1.0
            inv = 1.0 / math.sqrt(nx * nx + ny * ny + nz * nz)
            idx = (ry + x) * 3
            out[idx] = clamp_u8((nx * inv * 0.5 + 0.5) * 255.0)
            out[idx + 1] = clamp_u8((ny * inv * 0.5 + 0.5) * 255.0)
            out[idx + 2] = clamp_u8((nz * inv * 0.5 + 0.5) * 255.0)
    write_png_rgb(out_png, size, size, bytes(out))


def generate_procedural_textures() -> None:
    os.makedirs(TEX_DIR, exist_ok=True)
    # Sobel normal maps for hero photographic textures
    generate_sobel_normal("/tmp/h_brick.raw", os.path.join(TEX_DIR, "tex_brick_normal.png"), 256, 2.8)
    generate_sobel_normal("/tmp/h_tin.raw", os.path.join(TEX_DIR, "tex_tin_normal.png"), 256, 2.4)
    generate_sobel_normal("/tmp/h_mud.raw", os.path.join(TEX_DIR, "tex_mud_normal.png"), 256, 1.8)
    generate_sobel_normal("/tmp/h_grass.raw", os.path.join(TEX_DIR, "tex_grass_normal.png"), 256, 1.5)

    sz = 256
    # 1. Bamboo (vertical woven/slatted culms with horizontal node rings)
    buf = bytearray(sz * sz * 3)
    for y in range(sz):
        v = y / sz
        for x in range(sz):
            u = x / sz
            culm_id = int(u * 8.0)
            cu = (u * 8.0) - culm_id
            round_shade = 0.72 + 0.28 * math.sin(cu * math.pi)
            seam = 0.55 if (cu < 0.06 or cu > 0.94) else 1.0
            node_phase = (v * 3.0 + (culm_id * 0.37)) % 1.0
            node = 0.72 if abs(node_phase - 0.5) < 0.035 else 1.0
            grain = fbm_tile(u * 2.0, v * 0.5, 16, 3, 11)
            tint = 0.88 + 0.22 * hash2(culm_id, 3, 19)
            m = round_shade * seam * node * tint * (0.86 + 0.22 * grain)
            idx = (y * sz + x) * 3
            buf[idx] = clamp_u8(152 * m)
            buf[idx + 1] = clamp_u8(146 * m)
            buf[idx + 2] = clamp_u8(94 * m)
    write_png_rgb(os.path.join(TEX_DIR, "tex_bamboo_albedo.png"), sz, sz, bytes(buf))

    # 2. Weathered tropical timber wood planks
    for y in range(sz):
        v = y / sz
        for x in range(sz):
            u = x / sz
            plank = int(u * 5.0)
            pu = (u * 5.0) - plank
            seam = 0.45 if (pu < 0.035 or pu > 0.965) else 1.0
            streak = fbm_tile(u * 3.0 + plank * 0.13, v * 0.35, 12, 4, 23)
            ring = 0.5 + 0.5 * math.sin((pu * 9.0 + streak * 5.0) * math.pi)
            tone = (0.78 + 0.30 * streak) * (0.86 + 0.18 * ring) * seam * (0.88 + 0.20 * hash2(plank, 1, 29))
            idx = (y * sz + x) * 3
            buf[idx] = clamp_u8(116 * tone)
            buf[idx + 1] = clamp_u8(84 * tone)
            buf[idx + 2] = clamp_u8(58 * tone)
    write_png_rgb(os.path.join(TEX_DIR, "tex_wood_albedo.png"), sz, sz, bytes(buf))

    # 3. Tree bark (warm dark grey-brown with vertical/ring furrows)
    for y in range(sz):
        v = y / sz
        for x in range(sz):
            u = x / sz
            n1 = fbm_tile(u, v, 8, 4, 41)
            n2 = fbm_tile(u * 2.0, v * 0.5, 16, 3, 47)
            rings = 0.86 + 0.14 * math.sin(v * 26.0 * math.pi + n1 * 3.0)
            tone = (0.62 + 0.52 * n2) * rings
            idx = (y * sz + x) * 3
            buf[idx] = clamp_u8(102 * tone)
            buf[idx + 1] = clamp_u8(86 * tone)
            buf[idx + 2] = clamp_u8(69 * tone)
    write_png_rgb(os.path.join(TEX_DIR, "tex_bark_albedo.png"), sz, sz, bytes(buf))

    # 4. Tropical shade-tree foliage (deep muted mango/jackfruit leaf mottle)
    for y in range(sz):
        v = y / sz
        for x in range(sz):
            u = x / sz
            n1 = fbm_tile(u, v, 8, 4, 53)
            n2 = tile_noise(u, v, 32, 59)
            leaf = 0.65 + 0.48 * n1 + 0.14 * n2
            idx = (y * sz + x) * 3
            buf[idx] = clamp_u8(52 * leaf)
            buf[idx + 1] = clamp_u8(94 * leaf)
            buf[idx + 2] = clamp_u8(42 * leaf)
    write_png_rgb(os.path.join(TEX_DIR, "tex_foliage_albedo.png"), sz, sz, bytes(buf))

    # 5. Banana & coconut palm leaf (fresh ribbed muted tropical green)
    for y in range(sz):
        v = y / sz
        for x in range(sz):
            u = x / sz
            vein = 0.88 + 0.12 * math.sin((v * 38.0 + abs(u - 0.5) * 14.0) * math.pi)
            midrib = 1.18 if abs(u - 0.5) < 0.04 else 1.0
            n = fbm_tile(u, v, 8, 3, 67)
            m = vein * (0.82 + 0.28 * n)
            idx = (y * sz + x) * 3
            buf[idx] = clamp_u8(68 * m * midrib)
            buf[idx + 1] = clamp_u8(120 * m * (1.06 if midrib > 1 else 1.0))
            buf[idx + 2] = clamp_u8(46 * m)
    write_png_rgb(os.path.join(TEX_DIR, "tex_banana_leaf_albedo.png"), sz, sz, bytes(buf))

    # 6. Young rice paddy stalks (vibrant natural sunlit yellow-green)
    for y in range(sz):
        v = y / sz
        for x in range(sz):
            u = x / sz
            blade = 0.78 + 0.28 * math.sin(u * 28.0 * math.pi)
            n = fbm_tile(u, v, 10, 3, 73)
            grad = 0.75 + 0.35 * v
            m = blade * grad * (0.85 + 0.25 * n)
            idx = (y * sz + x) * 3
            buf[idx] = clamp_u8(96 * m)
            buf[idx + 1] = clamp_u8(142 * m)
            buf[idx + 2] = clamp_u8(52 * m)
    write_png_rgb(os.path.join(TEX_DIR, "tex_rice_albedo.png"), sz, sz, bytes(buf))

    # 7. Rural pond water (murky emerald-teal-olive with gentle organic ripples)
    h_water = bytearray(sz * sz)
    for y in range(sz):
        v = y / sz
        for x in range(sz):
            u = x / sz
            r1 = fbm_tile(u, v, 6, 4, 83)
            r2 = 0.5 + 0.5 * math.sin((u * 6.0 + v * 4.0 + r1 * 2.5) * math.pi)
            w = 0.65 * r1 + 0.35 * r2
            h_water[y * sz + x] = clamp_u8(w * 255.0)
            m = 0.80 + 0.28 * w
            idx = (y * sz + x) * 3
            buf[idx] = clamp_u8(48 * m)
            buf[idx + 1] = clamp_u8(84 * m)
            buf[idx + 2] = clamp_u8(74 * m)
    write_png_rgb(os.path.join(TEX_DIR, "tex_water_albedo.png"), sz, sz, bytes(buf))
    with open("/tmp/h_water.raw", "wb") as f:
        f.write(bytes(h_water))
    generate_sobel_normal("/tmp/h_water.raw", os.path.join(TEX_DIR, "tex_water_normal.png"), 256, 0.9)

    # 8. Furrowed farmland dry soil
    h_farm = bytearray(sz * sz)
    for y in range(sz):
        v = y / sz
        for x in range(sz):
            u = x / sz
            furrow = 0.5 + 0.5 * math.sin(v * 14.0 * math.pi)
            n = fbm_tile(u, v, 12, 4, 97)
            fv = 0.55 * furrow + 0.45 * n
            h_farm[y * sz + x] = clamp_u8(fv * 255.0)
            m = 0.68 + 0.48 * fv
            idx = (y * sz + x) * 3
            buf[idx] = clamp_u8(122 * m)
            buf[idx + 1] = clamp_u8(94 * m)
            buf[idx + 2] = clamp_u8(66 * m)
    write_png_rgb(os.path.join(TEX_DIR, "tex_furrow_soil_albedo.png"), sz, sz, bytes(buf))
    with open("/tmp/h_farm.raw", "wb") as f:
        f.write(bytes(h_farm))
    generate_sobel_normal("/tmp/h_farm.raw", os.path.join(TEX_DIR, "tex_furrow_soil_normal.png"), 256, 2.4)


# ---------------------------------------------------------------------------
# Deterministic Terrain Heightfield (MUST stay identical to VillageTerrainMath.kt!)
# ---------------------------------------------------------------------------

def smoothstep(edge0: float, edge1: float, x: float) -> float:
    t = max(0.0, min(1.0, (x - edge0) / (edge1 - edge0)))
    return t * t * (3.0 - 2.0 * t)


def canal_center_z(x: float) -> float:
    return -16.5 + 1.8 * math.sin(x * 0.085)


def terrain_height(x: float, z: float) -> float:
    # Base flat village ground with gentle natural meadow undulation toward outer edges
    dist_core = max(abs(x), abs(z) - 4.0)
    undul_mask = smoothstep(22.0, 42.0, dist_core)
    h = (0.16 * math.sin(x * 0.11) * math.cos(z * 0.09) + 0.08 * math.cos((x + z) * 0.07)) * undul_mask

    # Pond basin (centered at 18.0, 10.0) with low natural earthen berm
    px = (x - 18.0) / 10.5
    pz = (z - 10.0) / 8.0
    pd = math.sqrt(px * px + pz * pz)
    if pd < 1.38:
        berm = math.exp(-((pd - 1.08) / 0.15) ** 2) * 0.36
        # Flatten berm slightly around the west ghat approach
        ghat_dist = math.hypot(x - 7.8, z - 9.0)
        berm *= smoothstep(1.6, 4.2, ghat_dist)
        pit = (1.0 - smoothstep(0.45, 0.98, pd)) * 2.15
        h += berm - pit

    # Small winding northern canal
    cz = canal_center_z(x)
    cd = abs(z - cz)
    if cd < 4.8:
        c_berm = math.exp(-((cd - 3.6) / 0.65) ** 2) * 0.18
        # Flatten around bridge approach x=0
        c_berm *= smoothstep(1.8, 4.5, abs(x))
        c_pit = (1.0 - smoothstep(1.1, 3.1, cd)) * 1.35
        h += c_berm - c_pit

    # Perimeter tree-lined gentle embankment ([-42, +42] core stays identical)
    edge = max(abs(x), abs(z))
    if edge > 82.0:
        h += smoothstep(82.0, 110.0, edge) * 3.4

    return h


# ---------------------------------------------------------------------------
# Spec-compliant glTF 2.0 (.glb) Builder
# ---------------------------------------------------------------------------

def v_sub(a, b):
    return (a[0] - b[0], a[1] - b[1], a[2] - b[2])


def v_add(a, b):
    return (a[0] + b[0], a[1] + b[1], a[2] + b[2])


def v_mul(a, s):
    return (a[0] * s, a[1] * s, a[2] * s)


def v_cross(a, b):
    return (a[1] * b[2] - a[2] * b[1], a[2] * b[0] - a[0] * b[2], a[0] * b[1] - a[1] * b[0])


def v_norm(a):
    l = math.sqrt(a[0] * a[0] + a[1] * a[1] + a[2] * a[2])
    if l < 1e-8:
        return (0.0, 1.0, 0.0)
    return (a[0] / l, a[1] / l, a[2] / l)


def tangent_for_normal(n):
    nx, ny, nz = n
    ref = (1.0, 0.0, 0.0) if abs(ny) > 0.9 else (0.0, 1.0, 0.0)
    t = v_norm(v_cross(ref, n))
    return (t[0], t[1], t[2], 1.0)


class PrimBuf:
    def __init__(self, mat_idx: int):
        self.mat_idx = mat_idx
        self.pos = []
        self.norm = []
        self.uv = []
        self.tan = []
        self.idx = []

    def add_vert(self, p, n, uv, tan=None) -> int:
        i = len(self.pos)
        self.pos.append(p)
        nn = v_norm(n)
        self.norm.append(nn)
        self.uv.append(uv)
        self.tan.append(tan if tan is not None else tangent_for_normal(nn))
        return i

    def add_tri(self, p0, p1, p2, uv0=(0, 0), uv1=(1, 0), uv2=(1, 1), n=None):
        if n is None:
            n = v_norm(v_cross(v_sub(p1, p0), v_sub(p2, p0)))
        t = tangent_for_normal(n)
        i0 = self.add_vert(p0, n, uv0, t)
        i1 = self.add_vert(p1, n, uv1, t)
        i2 = self.add_vert(p2, n, uv2, t)
        self.idx.extend((i0, i1, i2))

    def add_quad(self, p0, p1, p2, p3, uv0=(0, 0), uv1=(1, 0), uv2=(1, 1), uv3=(0, 1), n=None):
        """CCW quad p0->p1->p2->p3."""
        if n is None:
            n = v_norm(v_cross(v_sub(p1, p0), v_sub(p2, p0)))
        t = tangent_for_normal(n)
        i0 = self.add_vert(p0, n, uv0, t)
        i1 = self.add_vert(p1, n, uv1, t)
        i2 = self.add_vert(p2, n, uv2, t)
        i3 = self.add_vert(p3, n, uv3, t)
        self.idx.extend((i0, i1, i2, i0, i2, i3))

    def add_box(self, cx, cy, cz, sx, sy, sz, uv_scale=1.0, skip_bottom=False, yaw=0.0):
        hx, hy, hz = sx * 0.5, sy * 0.5, sz * 0.5
        cyaw, syaw = math.cos(yaw), math.sin(yaw)

        def xf(lx, ly, lz):
            return (cx + lx * cyaw + lz * syaw, cy + ly, cz - lx * syaw + lz * cyaw)

        def xfn(nx, ny, nz):
            return (nx * cyaw + nz * syaw, ny, -nx * syaw + nz * cyaw)

        us, vs, ws = sx / uv_scale, sy / uv_scale, sz / uv_scale
        # +Z front
        self.add_quad(xf(-hx, -hy, hz), xf(hx, -hy, hz), xf(hx, hy, hz), xf(-hx, hy, hz),
                      (0, vs), (us, vs), (us, 0), (0, 0), xfn(0, 0, 1))
        # -Z back
        self.add_quad(xf(hx, -hy, -hz), xf(-hx, -hy, -hz), xf(-hx, hy, -hz), xf(hx, hy, -hz),
                      (0, vs), (us, vs), (us, 0), (0, 0), xfn(0, 0, -1))
        # +X right
        self.add_quad(xf(hx, -hy, hz), xf(hx, -hy, -hz), xf(hx, hy, -hz), xf(hx, hy, hz),
                      (0, vs), (ws, vs), (ws, 0), (0, 0), xfn(1, 0, 0))
        # -X left
        self.add_quad(xf(-hx, -hy, -hz), xf(-hx, -hy, hz), xf(-hx, hy, hz), xf(-hx, hy, -hz),
                      (0, vs), (ws, vs), (ws, 0), (0, 0), xfn(-1, 0, 0))
        # +Y top
        self.add_quad(xf(-hx, hy, hz), xf(hx, hy, hz), xf(hx, hy, -hz), xf(-hx, hy, -hz),
                      (0, 0), (us, 0), (us, ws), (0, ws), xfn(0, 1, 0))
        if not skip_bottom:
            self.add_quad(xf(-hx, -hy, -hz), xf(hx, -hy, -hz), xf(hx, -hy, hz), xf(-hx, -hy, hz),
                          (0, 0), (us, 0), (us, ws), (0, ws), xfn(0, -1, 0))

    def add_cylinder(self, cx, y0, cz, r0, r1, height, segs=8, uv_u=1.0, uv_v=2.0, cap_top=True, cap_bottom=False,
                     offset_top=(0.0, 0.0)):
        y1 = y0 + height
        ox, oz = offset_top
        ring0 = []
        ring1 = []
        for s in range(segs + 1):
            a = (s / segs) * 2.0 * math.pi
            ca, sa = math.cos(a), math.sin(a)
            p0 = (cx + ca * r0, y0, cz + sa * r0)
            p1 = (cx + ox + ca * r1, y1, cz + oz + sa * r1)
            n = v_norm((ca, (r0 - r1) / max(height, 0.01), sa))
            u = (s / segs) * uv_u
            ring0.append(self.add_vert(p0, n, (u, uv_v)))
            ring1.append(self.add_vert(p1, n, (u, 0.0)))
        for s in range(segs):
            self.idx.extend((ring0[s], ring1[s], ring1[s + 1], ring0[s], ring1[s + 1], ring0[s + 1]))
        if cap_top and r1 > 1e-4:
            ct = self.add_vert((cx + ox, y1, cz + oz), (0, 1, 0), (0.5, 0.5))
            for s in range(segs):
                a0 = (s / segs) * 2.0 * math.pi
                a1 = ((s + 1) / segs) * 2.0 * math.pi
                v0 = self.add_vert((cx + ox + math.cos(a0) * r1, y1, cz + oz + math.sin(a0) * r1), (0, 1, 0), (0.5 + 0.5 * math.cos(a0), 0.5 + 0.5 * math.sin(a0)))
                v1 = self.add_vert((cx + ox + math.cos(a1) * r1, y1, cz + oz + math.sin(a1) * r1), (0, 1, 0), (0.5 + 0.5 * math.cos(a1), 0.5 + 0.5 * math.sin(a1)))
                self.idx.extend((ct, v1, v0))
        if cap_bottom and r0 > 1e-4:
            cb = self.add_vert((cx, y0, cz), (0, -1, 0), (0.5, 0.5))
            for s in range(segs):
                a0 = (s / segs) * 2.0 * math.pi
                a1 = ((s + 1) / segs) * 2.0 * math.pi
                v0 = self.add_vert((cx + math.cos(a0) * r0, y0, cz + math.sin(a0) * r0), (0, -1, 0), (0.5, 0.5))
                v1 = self.add_vert((cx + math.cos(a1) * r0, y0, cz + math.sin(a1) * r0), (0, -1, 0), (0.5, 0.5))
                self.idx.extend((cb, v0, v1))

    def add_sphere_cluster(self, cx, cy, cz, rx, ry, rz, rings=6, segs=10, jitter=0.14, seed=1):
        rng = random.Random(seed)
        grid = []
        for r in range(rings + 1):
            phi = (r / rings) * math.pi
            sp, cp = math.sin(phi), math.cos(phi)
            row = []
            for s in range(segs + 1):
                theta = ((s % segs) / segs) * 2.0 * math.pi
                ct, st = math.cos(theta), math.sin(theta)
                j = 1.0 + (rng.random() * 2.0 - 1.0) * jitter if (0 < r < rings and s < segs) else 1.0
                if s == segs:
                    row.append(row[0])
                    continue
                px = cx + rx * sp * ct * j
                py = cy + ry * cp * j
                pz = cz + rz * sp * st * j
                n = v_norm((sp * ct / max(rx, 0.01), cp / max(ry, 0.01), sp * st / max(rz, 0.01)))
                row.append(self.add_vert((px, py, pz), n, ((s / segs) * 2.0, (r / rings) * 2.0)))
            grid.append(row)
        for r in range(rings):
            for s in range(segs):
                a = grid[r][s]
                b = grid[r + 1][s]
                c = grid[r + 1][s + 1]
                d = grid[r][s + 1]
                if r != 0:
                    self.idx.extend((a, c, b))
                if r != rings - 1:
                    self.idx.extend((a, d, c))

    def add_dome(self, cx, y0, cz, radius, height, rings=8, segs=14):
        grid = []
        for r in range(rings + 1):
            t = r / rings
            phi = t * (math.pi * 0.5)
            sp = math.cos(phi)
            # Subtle graceful mosque dome swell
            swell = 1.0 + 0.08 * math.sin(t * math.pi)
            py = y0 + math.sin(phi) * height
            rad = radius * sp * swell
            row = []
            for s in range(segs + 1):
                a = (s / segs) * 2.0 * math.pi
                ca, sa = math.cos(a), math.sin(a)
                px = cx + ca * rad
                pz = cz + sa * rad
                n = v_norm((ca * sp, math.sin(phi) + 0.15, sa * sp))
                row.append(self.add_vert((px, py, pz), n, ((s / segs) * 3.0, t * 2.0)))
            grid.append(row)
        for r in range(rings):
            for s in range(segs):
                a = grid[r][s]
                b = grid[r + 1][s]
                c = grid[r + 1][s + 1]
                d = grid[r][s + 1]
                self.idx.extend((a, b, c, a, c, d))

    def add_arched_frond(self, ox, oy, oz, yaw, length, width, arch_up, droop_down, segs=5):
        cyaw, syaw = math.cos(yaw), math.sin(yaw)
        rx, rz = cyaw, -syaw
        fx, fz = syaw, cyaw
        lefts = []
        rights = []
        for i in range(segs + 1):
            t = i / segs
            d = t * length
            y = oy + arch_up * math.sin(t * math.pi * 0.72) - droop_down * (t * t)
            w = width * math.sin(max(0.08, t) * math.pi * 0.92) * (1.0 - 0.18 * t)
            bx = ox + fx * d
            bz = oz + fz * d
            # Slight V-fold on leaf
            dy_edge = -w * 0.16
            pl = (bx - rx * w * 0.5, y + dy_edge, bz - rz * w * 0.5)
            pr = (bx + rx * w * 0.5, y + dy_edge, bz + rz * w * 0.5)
            n = v_norm((-fx * (droop_down * 0.4 * t), 1.0, -fz * (droop_down * 0.4 * t)))
            lefts.append(self.add_vert(pl, n, (0.0, t)))
            rights.append(self.add_vert(pr, n, (1.0, t)))
        for i in range(segs):
            self.idx.extend((lefts[i], rights[i], rights[i + 1], lefts[i], rights[i + 1], lefts[i + 1]))

    def add_sloped_roof_slab(self, x0, x1, z_low, y_low, z_high, y_high, thickness=0.06, uv_u=1.6, uv_v=1.6):
        dx = x1 - x0
        dz = z_high - z_low
        dy = y_high - y_low
        slope_len = math.hypot(dz, dy)
        us = abs(dx) / uv_u
        vs = slope_len / uv_v
        # Outward normal of top face
        p_tl0 = (x0, y_low, z_low)
        p_tl1 = (x1, y_low, z_low)
        p_th1 = (x1, y_high, z_high)
        p_th0 = (x0, y_high, z_high)
        n_top = v_norm(v_cross(v_sub(p_tl1, p_tl0), v_sub(p_th1, p_tl0)))
        if n_top[1] < 0:
            n_top = v_mul(n_top, -1.0)
            self.add_quad(p_tl0, p_th0, p_th1, p_tl1, (0, vs), (0, 0), (us, 0), (us, vs), n_top)
            p_bl0 = v_add(p_tl0, v_mul(n_top, -thickness))
            p_bl1 = v_add(p_tl1, v_mul(n_top, -thickness))
            p_bh1 = v_add(p_th1, v_mul(n_top, -thickness))
            p_bh0 = v_add(p_th0, v_mul(n_top, -thickness))
            self.add_quad(p_bl0, p_bl1, p_bh1, p_bh0, (0, 0), (us, 0), (us, vs), (0, vs), v_mul(n_top, -1.0))
            self.add_quad(p_bl0, p_tl0, p_tl1, p_bl1)
            self.add_quad(p_bh1, p_th1, p_th0, p_bh0)
            self.add_quad(p_bh0, p_th0, p_tl0, p_bl0)
            self.add_quad(p_bl1, p_tl1, p_th1, p_bh1)
        else:
            self.add_quad(p_tl0, p_tl1, p_th1, p_th0, (0, vs), (us, vs), (us, 0), (0, 0), n_top)
            p_bl0 = v_add(p_tl0, v_mul(n_top, -thickness))
            p_bl1 = v_add(p_tl1, v_mul(n_top, -thickness))
            p_bh1 = v_add(p_th1, v_mul(n_top, -thickness))
            p_bh0 = v_add(p_th0, v_mul(n_top, -thickness))
            self.add_quad(p_bl0, p_bh0, p_bh1, p_bl1, (0, 0), (0, vs), (us, vs), (us, 0), v_mul(n_top, -1.0))
            self.add_quad(p_bl1, p_tl1, p_tl0, p_bl0)
            self.add_quad(p_bh0, p_th0, p_th1, p_bh1)
            self.add_quad(p_bl0, p_tl0, p_th0, p_bh0)
            self.add_quad(p_bh1, p_th1, p_tl1, p_bl1)


class GlbScene:
    def __init__(self):
        self.images = []
        self.image_map = {}
        self.textures = []
        self.materials = []
        self.mat_map = {}
        self.nodes = []  # dicts: {name, prims: {mat_idx: PrimBuf}, translation, children}

    def _get_tex(self, uri: str) -> int:
        if uri in self.image_map:
            return self.image_map[uri]
        idx = len(self.images)
        mime = "image/jpeg" if uri.endswith(".jpg") else "image/png"
        self.images.append({"uri": uri, "mimeType": mime})
        self.textures.append({"sampler": 0, "source": idx})
        self.image_map[uri] = idx
        return idx

    def mat(self, name: str, color=(1.0, 1.0, 1.0, 1.0), metallic=0.0, roughness=0.88,
            base_tex: str = None, normal_tex: str = None, normal_scale=1.0,
            double_sided=False, alpha_mode="OPAQUE") -> int:
        if name in self.mat_map:
            return self.mat_map[name]
        pbr = {
            "baseColorFactor": list(color),
            "metallicFactor": metallic,
            "roughnessFactor": roughness,
        }
        if base_tex:
            pbr["baseColorTexture"] = {"index": self._get_tex(base_tex)}
        m = {"name": name, "pbrMetallicRoughness": pbr}
        if normal_tex:
            m["normalTexture"] = {"index": self._get_tex(normal_tex), "scale": normal_scale}
        if double_sided:
            m["doubleSided"] = True
        if alpha_mode != "OPAQUE":
            m["alphaMode"] = alpha_mode
        idx = len(self.materials)
        self.materials.append(m)
        self.mat_map[name] = idx
        return idx

    def add_node(self, name: str, translation=(0.0, 0.0, 0.0), parent=None) -> int:
        idx = len(self.nodes)
        self.nodes.append({
            "name": name,
            "prims": {},
            "translation": list(translation),
            "children": [],
            "parent": parent,
        })
        if parent is not None:
            self.nodes[parent]["children"].append(idx)
        return idx

    def prim(self, node_idx: int, mat_idx: int) -> PrimBuf:
        prims = self.nodes[node_idx]["prims"]
        if mat_idx not in prims:
            prims[mat_idx] = PrimBuf(mat_idx)
        return prims[mat_idx]

    def export(self, out_path: str) -> tuple:
        os.makedirs(os.path.dirname(out_path), exist_ok=True)
        bin_data = bytearray()
        buffer_views = []
        accessors = []
        meshes = []
        gltf_nodes = []
        root_nodes = []
        total_tris = 0

        def append_bytes(b: bytes, target=None) -> int:
            while len(bin_data) % 4 != 0:
                bin_data.append(0)
            offset = len(bin_data)
            bin_data.extend(b)
            bv = {"buffer": 0, "byteOffset": offset, "byteLength": len(b)}
            if target is not None:
                bv["target"] = target
            buffer_views.append(bv)
            return len(buffer_views) - 1

        for ni, node in enumerate(self.nodes):
            gn = {"name": node["name"]}
            tx, ty, tz = node["translation"]
            if tx != 0.0 or ty != 0.0 or tz != 0.0:
                gn["translation"] = [tx, ty, tz]
            if node["children"]:
                gn["children"] = list(node["children"])
            if node["parent"] is None:
                root_nodes.append(ni)

            if node["prims"]:
                g_prims = []
                for mat_idx, pb in node["prims"].items():
                    if not pb.idx:
                        continue
                    vcount = len(pb.pos)
                    total_tris += len(pb.idx) // 3

                    pos_b = struct.pack(f"<{vcount * 3}f", *[c for p in pb.pos for c in p])
                    pmin = [min(p[k] for p in pb.pos) for k in range(3)]
                    pmax = [max(p[k] for p in pb.pos) for k in range(3)]
                    bv_pos = append_bytes(pos_b, 34962)
                    acc_pos = len(accessors)
                    accessors.append({"bufferView": bv_pos, "componentType": 5126, "count": vcount, "type": "VEC3", "min": pmin, "max": pmax})

                    norm_b = struct.pack(f"<{vcount * 3}f", *[c for p in pb.norm for c in p])
                    bv_norm = append_bytes(norm_b, 34962)
                    acc_norm = len(accessors)
                    accessors.append({"bufferView": bv_norm, "componentType": 5126, "count": vcount, "type": "VEC3"})

                    uv_b = struct.pack(f"<{vcount * 2}f", *[c for p in pb.uv for c in p])
                    bv_uv = append_bytes(uv_b, 34962)
                    acc_uv = len(accessors)
                    accessors.append({"bufferView": bv_uv, "componentType": 5126, "count": vcount, "type": "VEC2"})

                    tan_b = struct.pack(f"<{vcount * 4}f", *[c for p in pb.tan for c in p])
                    bv_tan = append_bytes(tan_b, 34962)
                    acc_tan = len(accessors)
                    accessors.append({"bufferView": bv_tan, "componentType": 5126, "count": vcount, "type": "VEC4"})

                    if vcount <= 65535:
                        idx_b = struct.pack(f"<{len(pb.idx)}H", *pb.idx)
                        comp = 5123
                    else:
                        idx_b = struct.pack(f"<{len(pb.idx)}I", *pb.idx)
                        comp = 5125
                    bv_idx = append_bytes(idx_b, 34963)
                    acc_idx = len(accessors)
                    accessors.append({"bufferView": bv_idx, "componentType": comp, "count": len(pb.idx), "type": "SCALAR"})

                    g_prims.append({
                        "attributes": {"POSITION": acc_pos, "NORMAL": acc_norm, "TEXCOORD_0": acc_uv, "TANGENT": acc_tan},
                        "indices": acc_idx,
                        "material": mat_idx,
                    })
                if g_prims:
                    gn["mesh"] = len(meshes)
                    meshes.append({"name": node["name"] + "_mesh", "primitives": g_prims})
            gltf_nodes.append(gn)

        while len(bin_data) % 4 != 0:
            bin_data.append(0)

        doc = {
            "asset": {"version": "2.0", "generator": "Amar Gram Starter Asset Generator"},
            "scene": 0,
            "scenes": [{"nodes": root_nodes}],
            "nodes": gltf_nodes,
            "meshes": meshes,
            "materials": self.materials,
            "buffers": [{"byteLength": len(bin_data)}],
            "bufferViews": buffer_views,
            "accessors": accessors,
        }
        if self.images:
            doc["samplers"] = [{"magFilter": 9729, "minFilter": 9987, "wrapS": 10497, "wrapT": 10497}]
            doc["images"] = self.images
            doc["textures"] = self.textures

        json_bytes = bytearray(json.dumps(doc, separators=(",", ":")).encode("utf-8"))
        while len(json_bytes) % 4 != 0:
            json_bytes.append(0x20)

        total_len = 12 + 8 + len(json_bytes) + 8 + len(bin_data)
        with open(out_path, "wb") as f:
            f.write(struct.pack("<III", 0x46546C67, 2, total_len))
            f.write(struct.pack("<II", len(json_bytes), 0x4E4F534A))
            f.write(json_bytes)
            f.write(struct.pack("<II", len(bin_data), 0x004E4942))
            f.write(bin_data)
        return total_tris, total_len


# ---------------------------------------------------------------------------
# Individual Rural Bangladeshi Starter Models
# ---------------------------------------------------------------------------

def _axis_samples(half: float, is_z: bool) -> list:
    vals = []
    cur = -half
    while cur < half - 1e-4:
        vals.append(cur)
        ac = abs(cur)
        if is_z and -23.0 <= cur <= -10.0:
            step = 1.0
        elif not is_z and 63.0 <= ac <= 73.0:
            step = 1.35
        elif ac <= 42.0:
            step = 1.25
        elif ac <= 82.0:
            step = 2.0
        else:
            step = 3.5
        cur = min(half, cur + step)
    vals.append(half)
    return vals


def build_terrain():
    s = GlbScene()
    m_grass = s.mat("grass_ground", roughness=0.92, base_tex="tex_grass_albedo.jpg", normal_tex="tex_grass_normal.png", normal_scale=0.65)
    m_mud_bed = s.mat("pond_mud_bed", color=(0.82, 0.78, 0.72, 1.0), roughness=0.88, base_tex="tex_mud_albedo.jpg")
    n = s.add_node("village_terrain")
    pb_g = s.prim(n, m_grass)
    pb_m = s.prim(n, m_mud_bed)

    half = 114.0
    xs = _axis_samples(half, is_z=False)
    zs = _axis_samples(half, is_z=True)
    nx = len(xs)
    nz = len(zs)

    def normal_at(x, z):
        e = 0.55
        return v_norm((terrain_height(x - e, z) - terrain_height(x + e, z), 2.0 * e, terrain_height(x, z - e) - terrain_height(x, z + e)))

    pts = [
        [((x, terrain_height(x, z), z), normal_at(x, z), (x / 4.2, z / 4.2)) for x in xs]
        for z in zs
    ]

    cache_g = {}
    cache_m = {}

    def get_v(pb, cache, iz, ix):
        key = (iz, ix)
        idx = cache.get(key)
        if idx is None:
            p, nm, uv = pts[iz][ix]
            idx = pb.add_vert(p, nm, uv)
            cache[key] = idx
        return idx

    for iz in range(nz - 1):
        for ix in range(nx - 1):
            havg = 0.25 * (pts[iz][ix][0][1] + pts[iz + 1][ix][0][1] + pts[iz + 1][ix + 1][0][1] + pts[iz][ix + 1][0][1])
            pb, cache = (pb_m, cache_m) if havg < -0.18 else (pb_g, cache_g)
            i0 = get_v(pb, cache, iz, ix)
            i1 = get_v(pb, cache, iz + 1, ix)
            i2 = get_v(pb, cache, iz + 1, ix + 1)
            i3 = get_v(pb, cache, iz, ix + 1)
            pb.idx.extend((i0, i1, i2, i0, i2, i3))
    return s.export(os.path.join(MOD_DIR, "environment", "village_terrain.glb"))


def add_ground_strip(pb, x0, z0, x1, z1, width, segs, lift=0.04, uv_scale=2.2):
    dx, dz = x1 - x0, z1 - z0
    length = math.hypot(dx, dz)
    rx, rz = -dz / length * (width * 0.5), dx / length * (width * 0.5)
    lefts, rights = [], []
    for i in range(segs + 1):
        t = i / segs
        cx, cz = x0 + dx * t, z0 + dz * t
        lx, lz = cx + rx, cz + rz
        rrx, rrz = cx - rx, cz - rz
        yl = terrain_height(lx, lz) + lift
        yr = terrain_height(rrx, rrz) + lift
        lefts.append(pb.add_vert((lx, yl, lz), (0, 1, 0), (0.0, (t * length) / uv_scale)))
        rights.append(pb.add_vert((rrx, yr, rrz), (0, 1, 0), (width / uv_scale, (t * length) / uv_scale)))
    for i in range(segs):
        pb.idx.extend((lefts[i], lefts[i + 1], rights[i + 1], lefts[i], rights[i + 1], rights[i]))


def build_roads():
    s = GlbScene()
    m_brick = s.mat("brick_road", roughness=0.90, base_tex="tex_brick_albedo.jpg", normal_tex="tex_brick_normal.png", normal_scale=0.8)
    m_mud = s.mat("mud_path", roughness=0.92, base_tex="tex_mud_albedo.jpg", normal_tex="tex_mud_normal.png", normal_scale=0.6)
    m_court = s.mat("courtyard_earth", color=(1.04, 1.0, 0.94, 1.0), roughness=0.93, base_tex="tex_mud_plaster_albedo.jpg")
    n = s.add_node("village_roads")
    pb_b = s.prim(n, m_brick)
    pb_m = s.prim(n, m_mud)
    pb_c = s.prim(n, m_court)

    # Main east-west brick village road north of the canal
    add_ground_strip(pb_b, -44.0, -25.0, 44.0, -25.0, 3.3, 44, lift=0.045, uv_scale=2.0)
    # Brick connector from north bridge end to main road
    add_ground_strip(pb_b, 0.0, -20.0, 0.0, -24.5, 2.3, 4, lift=0.048, uv_scale=1.9)

    # Narrow muddy village lanes south of canal
    add_ground_strip(pb_m, 0.0, -13.0, 0.0, 12.5, 2.3, 18, lift=0.042, uv_scale=2.4)
    # Branch east to pond ghat
    add_ground_strip(pb_m, 0.0, 8.8, 7.6, 8.8, 1.9, 6, lift=0.044, uv_scale=2.2)
    # Branch west to farmland plots
    add_ground_strip(pb_m, 0.0, 3.0, -16.0, 3.0, 1.9, 10, lift=0.044, uv_scale=2.2)
    # Branch toward outdoor kitchen & east shed sites
    add_ground_strip(pb_m, 0.0, 18.0, 11.5, 22.0, 1.8, 8, lift=0.043, uv_scale=2.2)
    # Branch south-west toward market / east canal path
    add_ground_strip(pb_m, 0.0, -8.5, 16.0, -8.5, 1.6, 10, lift=0.04, uv_scale=2.2)

    # Smooth compacted rural courtyard (uthan) in front of the player's house
    cx0, cx1, cz0, cz1 = -11.5, 4.5, 11.5, 24.5
    nx, nz = 8, 8
    grid = []
    for iz in range(nz + 1):
        z = cz0 + (cz1 - cz0) * (iz / nz)
        row = []
        for ix in range(nx + 1):
            x = cx0 + (cx1 - cx0) * (ix / nx)
            row.append(pb_c.add_vert((x, terrain_height(x, z) + 0.05, z), (0, 1, 0), ((x - cx0) / 3.0, (z - cz0) / 3.0)))
        grid.append(row)
    for iz in range(nz):
        for ix in range(nx):
            pb_c.idx.extend((grid[iz][ix], grid[iz + 1][ix], grid[iz + 1][ix + 1], grid[iz][ix], grid[iz + 1][ix + 1], grid[iz][ix + 1]))

    return s.export(os.path.join(MOD_DIR, "environment", "village_roads.glb"))


def build_water():
    s = GlbScene()
    m_water = s.mat("pond_water", color=(0.82, 0.90, 0.86, 0.88), metallic=0.04, roughness=0.10,
                    base_tex="tex_water_albedo.png", normal_tex="tex_water_normal.png", normal_scale=0.55,
                    alpha_mode="BLEND", double_sided=True)
    n = s.add_node("village_water")
    pb = s.prim(n, m_water)

    # Pond oval at (18, -0.26, 10)
    cx, cz, rx, rz, wy = 18.0, 10.0, 10.6, 8.1, -0.26
    segs = 28
    center = pb.add_vert((cx, wy, cz), (0, 1, 0), (0.0, 0.0))
    ring = []
    for i in range(segs + 1):
        a = (i / segs) * 2.0 * math.pi
        x = cx + math.cos(a) * rx
        z = cz + math.sin(a) * rz
        ring.append(pb.add_vert((x, wy, z), (0, 1, 0), (math.cos(a) * 3.5, math.sin(a) * 2.8)))
    for i in range(segs):
        pb.idx.extend((center, ring[i + 1], ring[i]))

    # Winding northern canal ribbon spanning the full expanded valley
    segs_c = 116
    c_wy = -0.34
    cw = 3.15
    lefts, rights = [], []
    for i in range(segs_c + 1):
        x = -114.0 + (228.0 * i / segs_c)
        zc = canal_center_z(x)
        lefts.append(pb.add_vert((x, c_wy, zc - cw), (0, 1, 0), (x / 4.0, 0.0)))
        rights.append(pb.add_vert((x, c_wy, zc + cw), (0, 1, 0), (x / 4.0, 1.5)))
    for i in range(segs_c):
        pb.idx.extend((lefts[i], rights[i], rights[i + 1], lefts[i], rights[i + 1], lefts[i + 1]))

    return s.export(os.path.join(MOD_DIR, "environment", "village_water.glb"))


def build_pond_ghat():
    s = GlbScene()
    m_brick = s.mat("brick", roughness=0.88, base_tex="tex_brick_albedo.jpg", normal_tex="tex_brick_normal.png", normal_scale=0.9)
    m_conc = s.mat("concrete", roughness=0.86, base_tex="tex_concrete_albedo.jpg")
    n = s.add_node("pond_ghat")
    pb_b = s.prim(n, m_brick)
    pb_c = s.prim(n, m_conc)
    # 5 stepped tiers descending into +X toward pond center
    for i in range(5):
        pb_b.add_box(i * 0.48, 0.05 - i * 0.22 - 0.16, 0.0, 0.56, 0.36, 2.8, uv_scale=1.2)
        pb_c.add_box(i * 0.48, 0.05 - i * 0.22 + 0.04, 0.0, 0.52, 0.06, 2.74, uv_scale=1.4)
    # Low side parapet walls
    for sz in (-1.48, 1.48):
        pb_b.add_box(0.85, -0.25, sz, 2.5, 0.95, 0.24, uv_scale=1.2)
        pb_c.add_box(0.85, 0.25, sz, 2.58, 0.07, 0.30, uv_scale=1.4)
    return s.export(os.path.join(MOD_DIR, "environment", "pond_ghat.glb"))


def build_bamboo_bridge():
    s = GlbScene()
    m_bam = s.mat("bamboo", roughness=0.78, base_tex="tex_bamboo_albedo.png")
    m_wood = s.mat("wood", roughness=0.84, base_tex="tex_wood_albedo.png")
    n = s.add_node("bamboo_bridge")
    pb_b = s.prim(n, m_bam)
    pb_w = s.prim(n, m_wood)

    length = 7.6
    width = 2.2
    planks = 24
    for i in range(planks):
        t = (i + 0.5) / planks
        z = -length * 0.5 + t * length
        arch = math.sin(t * math.pi) * 0.48
        pb_w.add_box(0.0, arch + 0.08, z, width, 0.07, 0.25, uv_scale=1.0)
    # Longitudinal bamboo stringers & handrails
    for sx in (-0.98, 0.0, 0.98):
        for i in range(8):
            t0, t1 = i / 8.0, (i + 1) / 8.0
            zm = -length * 0.5 + (t0 + t1) * 0.5 * length
            ym = math.sin((t0 + t1) * 0.5 * math.pi) * 0.48
            pb_b.add_box(sx, ym - 0.02, zm, 0.12, 0.12, length / 8.0 + 0.05, uv_scale=0.8)
    # Support pilings and handrail posts
    for t in (0.04, 0.26, 0.5, 0.74, 0.96):
        z = -length * 0.5 + t * length
        arch = math.sin(t * math.pi) * 0.48
        for sx in (-1.04, 1.04):
            pb_b.add_cylinder(sx, -1.6, z, 0.075, 0.065, arch + 2.65, segs=6)
    for sx in (-1.04, 1.04):
        for i in range(4):
            t0, t1 = i / 4.0, (i + 1) / 4.0
            zm = -length * 0.5 + (t0 + t1) * 0.5 * length
            ym = math.sin((t0 + t1) * 0.5 * math.pi) * 0.48 + 0.96
            pb_b.add_box(sx, ym, zm, 0.07, 0.07, length / 4.0 + 0.04, uv_scale=0.8)
            pb_b.add_box(sx, ym - 0.42, zm, 0.055, 0.055, length / 4.0 + 0.04, uv_scale=0.8)
    return s.export(os.path.join(MOD_DIR, "environment", "bamboo_bridge.glb"))


def build_bamboo_fence():
    s = GlbScene()
    m_bam = s.mat("bamboo", roughness=0.80, base_tex="tex_bamboo_albedo.png")
    n = s.add_node("bamboo_fence")
    pb = s.prim(n, m_bam)
    # 3 vertical posts + woven bamboo panel + 2 cross rails
    for x in (-1.45, 0.0, 1.45):
        pb.add_cylinder(x, -0.1, 0.0, 0.055, 0.048, 1.32, segs=6)
    pb.add_box(0.0, 0.56, 0.0, 2.9, 1.02, 0.05, uv_scale=0.85)
    for y in (0.28, 0.88):
        pb.add_box(0.0, y, 0.04, 2.96, 0.06, 0.05, uv_scale=0.8)
    return s.export(os.path.join(MOD_DIR, "environment", "bamboo_fence.glb"))


def build_signpost():
    s = GlbScene()
    m_wood = s.mat("wood", roughness=0.86, base_tex="tex_wood_albedo.png")
    m_board = s.mat("board", color=(1.05, 0.95, 0.82, 1.0), roughness=0.85, base_tex="tex_wood_albedo.png")
    n = s.add_node("signpost")
    s.prim(n, m_wood).add_cylinder(0.0, -0.05, 0.0, 0.055, 0.048, 1.55, segs=6)
    s.prim(n, m_board).add_box(0.0, 1.28, 0.05, 0.72, 0.34, 0.05, uv_scale=0.6)
    return s.export(os.path.join(MOD_DIR, "environment", "signpost.glb"))


def build_build_site():
    s = GlbScene()
    m_soil = s.mat("dry_soil", roughness=0.94, base_tex="tex_dry_soil_albedo.jpg")
    m_bam = s.mat("bamboo", roughness=0.82, base_tex="tex_bamboo_albedo.png")
    n = s.add_node("build_site")
    s.prim(n, m_soil).add_box(0.0, 0.04, 0.0, 4.0, 0.08, 3.0, uv_scale=1.6, skip_bottom=True)
    pb_b = s.prim(n, m_bam)
    for sx in (-1.9, 1.9):
        for sz in (-1.4, 1.4):
            pb_b.add_cylinder(sx, -0.05, sz, 0.05, 0.045, 0.85, segs=6)
    pb_b.add_box(0.0, 0.65, 1.4, 3.85, 0.035, 0.035)
    pb_b.add_box(0.0, 0.65, -1.4, 3.85, 0.035, 0.035)
    pb_b.add_box(-1.9, 0.65, 0.0, 0.035, 0.035, 2.85)
    pb_b.add_box(1.9, 0.65, 0.0, 0.035, 0.035, 2.85)
    return s.export(os.path.join(MOD_DIR, "environment", "build_site.glb"))


def build_rain_sheet():
    s = GlbScene()
    m_rain = s.mat("rain", color=(0.76, 0.82, 0.88, 0.34), roughness=0.15, alpha_mode="BLEND", double_sided=True)
    n = s.add_node("rain_sheet")
    pb = s.prim(n, m_rain)
    rng = random.Random(101)
    for _ in range(130):
        x = rng.uniform(-11.0, 11.0)
        z = rng.uniform(-11.0, 11.0)
        if math.hypot(x, z) < 1.2:
            continue
        y = rng.uniform(0.0, 10.0)
        h = rng.uniform(0.65, 1.25)
        w = 0.018
        pb.add_quad((x - w, y, z), (x + w, y, z), (x + w + 0.08, y + h, z), (x - w + 0.08, y + h, z), n=(0, 0, 1))
    return s.export(os.path.join(MOD_DIR, "environment", "rain_sheet.glb"))


def build_tin_house():
    """Hero traditional Bangladeshi corrugated-tin-roof village house with brick plinth & veranda."""
    s = GlbScene()
    m_brick = s.mat("brick", roughness=0.89, base_tex="tex_brick_albedo.jpg", normal_tex="tex_brick_normal.png", normal_scale=0.95)
    m_mud = s.mat("mud_wall", color=(1.04, 0.99, 0.92, 1.0), roughness=0.92, base_tex="tex_mud_plaster_albedo.jpg")
    m_tin = s.mat("tin_roof", metallic=0.56, roughness=0.48, base_tex="tex_tin_albedo.jpg", normal_tex="tex_tin_normal.png", normal_scale=1.15)
    m_wood = s.mat("wood", roughness=0.82, base_tex="tex_wood_albedo.png")
    m_dark_wood = s.mat("dark_wood", color=(0.56, 0.48, 0.42, 1.0), roughness=0.80, base_tex="tex_wood_albedo.png")
    m_bam = s.mat("bamboo", roughness=0.78, base_tex="tex_bamboo_albedo.png")
    m_conc = s.mat("concrete", roughness=0.85, base_tex="tex_concrete_albedo.jpg")

    n = s.add_node("tin_house")
    pb_b = s.prim(n, m_brick)
    pb_m = s.prim(n, m_mud)
    pb_t = s.prim(n, m_tin)
    pb_w = s.prim(n, m_wood)
    pb_dw = s.prim(n, m_dark_wood)
    pb_bam = s.prim(n, m_bam)
    pb_c = s.prim(n, m_conc)

    # Raised brick plinth (8.4 x 5.8) + concrete veranda top + entry steps facing -Z (north toward courtyard)
    pb_b.add_box(0.0, 0.28, 0.0, 8.4, 0.56, 5.8, uv_scale=1.4, skip_bottom=True)
    pb_c.add_box(0.0, 0.58, 0.0, 8.46, 0.06, 5.86, uv_scale=2.0, skip_bottom=True)
    # 2 brick steps on front (-Z)
    pb_b.add_box(0.0, 0.14, -3.35, 2.0, 0.28, 0.9, uv_scale=1.2)
    pb_b.add_box(0.0, 0.38, -3.08, 1.85, 0.24, 0.42, uv_scale=1.2)

    # Main enclosed room (shifted +Z so front -Z has a 1.6m open veranda)
    # Width 7.8, depth 3.8, center z = 0.72, y base 0.61 -> top 3.15
    pb_m.add_box(0.0, 1.88, 0.72, 7.8, 2.54, 3.8, uv_scale=2.0, skip_bottom=True)
    # Brick lower damp-proof dado band around room
    pb_b.add_box(0.0, 0.96, 0.72, 7.9, 0.70, 3.9, uv_scale=1.35, skip_bottom=True)

    # Gable triangles on -X and +X (mud plaster + tin gable trim)
    z_f, z_b, z_m = -1.18, 2.62, 0.72
    y_eave, y_ridge = 3.15, 4.68
    pb_bam.add_tri((-3.9, y_eave, z_b), (-3.9, y_eave, z_f), (-3.9, y_ridge, z_m), (0, 0), (2, 0), (1, 1), (-1, 0, 0))
    pb_bam.add_tri((3.9, y_eave, z_f), (3.9, y_eave, z_b), (3.9, y_ridge, z_m), (0, 0), (2, 0), (1, 1), (1, 0, 0))

    # Main pitched corrugated tin roof (do-chala) with generous monsoon overhang
    pb_t.add_sloped_roof_slab(-4.45, 4.45, -1.65, 2.94, 0.72, 4.74, thickness=0.07, uv_u=1.8, uv_v=1.8)
    pb_t.add_sloped_roof_slab(-4.45, 4.45, 3.09, 2.94, 0.72, 4.74, thickness=0.07, uv_u=1.8, uv_v=1.8)
    # Ridge cap
    pb_t.add_box(0.0, 4.76, 0.72, 8.95, 0.14, 0.24, uv_scale=1.2)

    # Lower slanted corrugated tin veranda roof on front (-Z)
    pb_t.add_sloped_roof_slab(-4.45, 4.45, -3.28, 2.38, -1.15, 3.04, thickness=0.06, uv_u=1.8, uv_v=1.6)

    # 4 sturdy timber veranda posts
    for px in (-3.92, -1.32, 1.32, 3.92):
        pb_w.add_box(px, 1.52, -2.72, 0.15, 1.84, 0.15, uv_scale=0.8)
    # Low decorative brick veranda rail on outer bays
    for px in (-2.62, 2.62):
        pb_b.add_box(px, 0.90, -2.72, 2.45, 0.58, 0.18, uv_scale=1.2)
        pb_c.add_box(px, 1.21, -2.72, 2.52, 0.06, 0.24, uv_scale=1.2)
    # Veranda top wooden beam
    pb_w.add_box(0.0, 2.44, -2.72, 8.05, 0.14, 0.16, uv_scale=1.2)

    # Corner bamboo/timber structural posts
    for px in (-3.92, 3.92):
        for pz in (-1.20, 2.64):
            pb_w.add_box(px, 1.88, pz, 0.14, 2.58, 0.14, uv_scale=1.0)

    # Front timber doorway (centered x=0, z=-1.21)
    pb_dw.add_box(0.0, 1.58, -1.21, 1.08, 1.94, 0.08, uv_scale=0.9)
    pb_w.add_box(-0.58, 1.58, -1.22, 0.10, 2.04, 0.12, uv_scale=0.8)
    pb_w.add_box(0.58, 1.58, -1.22, 0.10, 2.04, 0.12, uv_scale=0.8)
    pb_w.add_box(0.0, 2.58, -1.22, 1.28, 0.11, 0.14, uv_scale=0.8)

    # Front & side wooden-shuttered windows
    def add_window(wx, wy, wz, along_z=False, sign=-1.0):
        if not along_z:
            pb_dw.add_box(wx, wy, wz + sign * 0.03, 0.98, 1.04, 0.06, uv_scale=0.8)
            pb_w.add_box(wx, wy + 0.56, wz + sign * 0.04, 1.18, 0.10, 0.12, uv_scale=0.8)
            pb_w.add_box(wx, wy - 0.56, wz + sign * 0.04, 1.18, 0.10, 0.12, uv_scale=0.8)
            # Open wooden shutters flanking window
            pb_w.add_box(wx - 0.72, wy, wz + sign * 0.05, 0.42, 1.02, 0.05, uv_scale=0.7)
            pb_w.add_box(wx + 0.72, wy, wz + sign * 0.05, 0.42, 1.02, 0.05, uv_scale=0.7)
        else:
            pb_dw.add_box(wx + sign * 0.03, wy, wz, 0.06, 1.04, 0.98, uv_scale=0.8)
            pb_w.add_box(wx + sign * 0.04, wy + 0.56, wz, 0.12, 0.10, 1.18, uv_scale=0.8)
            pb_w.add_box(wx + sign * 0.04, wy - 0.56, wz, 0.12, 0.10, 1.18, uv_scale=0.8)
            pb_w.add_box(wx + sign * 0.05, wy, wz - 0.72, 0.05, 1.02, 0.42, uv_scale=0.7)
            pb_w.add_box(wx + sign * 0.05, wy, wz + 0.72, 0.05, 1.02, 0.42, uv_scale=0.7)

    add_window(-2.2, 1.92, -1.18, along_z=False, sign=-1.0)
    add_window(2.2, 1.92, -1.18, along_z=False, sign=-1.0)
    add_window(-3.9, 1.92, 0.72, along_z=True, sign=-1.0)
    add_window(3.9, 1.92, 0.72, along_z=True, sign=1.0)
    add_window(-1.9, 1.92, 2.62, along_z=False, sign=1.0)
    add_window(1.9, 1.92, 2.62, along_z=False, sign=1.0)

    return s.export(os.path.join(MOD_DIR, "buildings", "tin_house.glb"))


def build_outdoor_kitchen():
    s = GlbScene()
    m_mud = s.mat("mud", roughness=0.93, base_tex="tex_mud_plaster_albedo.jpg")
    m_bam = s.mat("bamboo", roughness=0.80, base_tex="tex_bamboo_albedo.png")
    m_tin = s.mat("tin", metallic=0.52, roughness=0.52, base_tex="tex_tin_albedo.jpg", normal_tex="tex_tin_normal.png")
    m_dw = s.mat("dw", color=(0.45, 0.38, 0.32, 1.0), roughness=0.85, base_tex="tex_wood_albedo.png")
    n = s.add_node("outdoor_kitchen")
    s.prim(n, m_mud).add_box(0.0, 0.14, 0.0, 3.6, 0.28, 2.7, uv_scale=1.4)
    s.prim(n, m_mud).add_box(0.0, 0.72, 0.0, 3.2, 0.96, 2.3, uv_scale=1.4)
    s.prim(n, m_bam).add_box(0.0, 1.62, 0.0, 3.16, 0.86, 2.26, uv_scale=0.9)
    s.prim(n, m_dw).add_box(0.0, 1.08, -1.16, 0.88, 1.62, 0.06, uv_scale=0.8)
    s.prim(n, m_tin).add_sloped_roof_slab(-2.05, 2.05, 1.52, 2.02, -1.52, 2.58, thickness=0.05, uv_u=1.5, uv_v=1.5)
    return s.export(os.path.join(MOD_DIR, "buildings", "outdoor_kitchen.glb"))


def build_mud_house():
    s = GlbScene()
    m_mud = s.mat("mud", color=(0.94, 0.86, 0.74, 1.0), roughness=0.94, base_tex="tex_mud_plaster_albedo.jpg")
    m_tin = s.mat("tin", color=(0.88, 0.80, 0.74, 1.0), metallic=0.45, roughness=0.56, base_tex="tex_tin_albedo.jpg", normal_tex="tex_tin_normal.png")
    m_wood = s.mat("wood", roughness=0.84, base_tex="tex_wood_albedo.png")
    m_dw = s.mat("dw", color=(0.50, 0.42, 0.36, 1.0), roughness=0.84, base_tex="tex_wood_albedo.png")
    n = s.add_node("mud_house")
    pb_m = s.prim(n, m_mud)
    pb_t = s.prim(n, m_tin)
    pb_m.add_box(0.0, 0.22, 0.0, 6.4, 0.44, 4.6, uv_scale=1.8)
    pb_m.add_box(0.0, 1.56, 0.45, 5.8, 2.28, 3.4, uv_scale=1.8)
    pb_m.add_tri((-2.9, 2.7, 2.15), (-2.9, 2.7, -1.25), (-2.9, 4.05, 0.45))
    pb_m.add_tri((2.9, 2.7, -1.25), (2.9, 2.7, 2.15), (2.9, 4.05, 0.45))
    pb_t.add_sloped_roof_slab(-3.45, 3.45, -1.78, 2.48, 0.45, 4.12, thickness=0.06)
    pb_t.add_sloped_roof_slab(-3.45, 3.45, 2.68, 2.48, 0.45, 4.12, thickness=0.06)
    pb_t.add_sloped_roof_slab(-3.45, 3.45, -2.55, 2.08, -1.22, 2.55, thickness=0.05)
    for px in (-2.95, 0.0, 2.95):
        s.prim(n, m_wood).add_cylinder(px, 0.4, -2.18, 0.065, 0.055, 1.72, segs=6)
    s.prim(n, m_dw).add_box(0.0, 1.32, -1.28, 0.96, 1.78, 0.08)
    for wx in (-1.65, 1.65):
        s.prim(n, m_dw).add_box(wx, 1.62, -1.28, 0.78, 0.82, 0.07)
    return s.export(os.path.join(MOD_DIR, "buildings", "mud_house.glb"))


def build_brick_house():
    s = GlbScene()
    m_brick = s.mat("brick", roughness=0.90, base_tex="tex_brick_albedo.jpg", normal_tex="tex_brick_normal.png")
    m_conc = s.mat("conc", color=(0.94, 0.93, 0.90, 1.0), roughness=0.84, base_tex="tex_concrete_albedo.jpg")
    m_dw = s.mat("dw", color=(0.40, 0.44, 0.48, 1.0), roughness=0.72, base_tex="tex_wood_albedo.png")
    n = s.add_node("brick_house")
    pb_b = s.prim(n, m_brick)
    pb_c = s.prim(n, m_conc)
    pb_c.add_box(0.0, 0.24, 0.0, 7.6, 0.48, 5.4, uv_scale=2.0)
    pb_b.add_box(0.0, 1.88, 0.0, 7.2, 2.86, 4.9, uv_scale=1.5)
    # Concrete roof slab & parapet coping
    pb_c.add_box(0.0, 3.40, 0.0, 7.7, 0.22, 5.4, uv_scale=2.0)
    pb_b.add_box(0.0, 3.76, -2.42, 7.2, 0.56, 0.18, uv_scale=1.4)
    pb_b.add_box(0.0, 3.76, 2.42, 7.2, 0.56, 0.18, uv_scale=1.4)
    pb_b.add_box(-3.52, 3.76, 0.0, 0.18, 0.56, 4.9, uv_scale=1.4)
    pb_b.add_box(3.52, 3.76, 0.0, 0.18, 0.56, 4.9, uv_scale=1.4)
    s.prim(n, m_dw).add_box(0.0, 1.48, 2.48, 1.06, 2.02, 0.08)
    pb_c.add_box(0.0, 2.56, 2.68, 1.5, 0.10, 0.52)
    for wx in (-2.05, 2.05):
        s.prim(n, m_dw).add_box(wx, 1.86, 2.48, 1.15, 1.08, 0.08)
        pb_c.add_box(wx, 2.48, 2.66, 1.38, 0.09, 0.44)
    return s.export(os.path.join(MOD_DIR, "buildings", "brick_house.glb"))


def build_tea_stall():
    s = GlbScene()
    m_wood = s.mat("wood", roughness=0.84, base_tex="tex_wood_albedo.png")
    m_tin = s.mat("tin", metallic=0.50, roughness=0.52, base_tex="tex_tin_albedo.jpg", normal_tex="tex_tin_normal.png")
    m_bam = s.mat("bamboo", roughness=0.80, base_tex="tex_bamboo_albedo.png")
    m_mud = s.mat("mud", roughness=0.92, base_tex="tex_mud_albedo.jpg")
    m_dark = s.mat("dark", color=(0.24, 0.20, 0.18, 1.0), roughness=0.92)
    n = s.add_node("tea_stall")
    s.prim(n, m_mud).add_box(0.0, 0.10, 0.0, 4.4, 0.20, 2.8, uv_scale=1.4)
    # Back & side bamboo-wood walls
    s.prim(n, m_bam).add_box(0.0, 1.28, -1.22, 4.0, 2.18, 0.09, uv_scale=0.9)
    s.prim(n, m_bam).add_box(-1.96, 1.28, 0.0, 0.09, 2.18, 2.5, uv_scale=0.9)
    s.prim(n, m_bam).add_box(1.96, 1.28, 0.0, 0.09, 2.18, 2.5, uv_scale=0.9)
    s.prim(n, m_dark).add_box(0.0, 1.22, -1.14, 3.8, 2.0, 0.06)
    # Front counter & open tin awning facing +Z (toward brick road)
    s.prim(n, m_wood).add_box(0.0, 0.62, 1.12, 3.9, 0.92, 0.48, uv_scale=1.0)
    s.prim(n, m_tin).add_sloped_roof_slab(-2.35, 2.35, -1.62, 2.20, 1.72, 2.68, thickness=0.05)
    for px in (-1.92, 1.92):
        s.prim(n, m_wood).add_box(px, 1.38, 1.28, 0.11, 2.36, 0.11)
    # Two rural wooden tea benches in front
    for bx in (-1.05, 1.05):
        s.prim(n, m_wood).add_box(bx, 0.42, 2.18, 1.55, 0.08, 0.36, uv_scale=0.8)
        s.prim(n, m_wood).add_box(bx - 0.62, 0.21, 2.18, 0.08, 0.42, 0.30)
        s.prim(n, m_wood).add_box(bx + 0.62, 0.21, 2.18, 0.08, 0.42, 0.30)
    return s.export(os.path.join(MOD_DIR, "buildings", "tea_stall.glb"))


def build_market_stall():
    s = GlbScene()
    m_brick = s.mat("brick", roughness=0.90, base_tex="tex_brick_albedo.jpg")
    m_wood = s.mat("wood", roughness=0.84, base_tex="tex_wood_albedo.png")
    m_tin = s.mat("tin", metallic=0.54, roughness=0.49, base_tex="tex_tin_albedo.jpg", normal_tex="tex_tin_normal.png")
    n = s.add_node("market_stall")
    s.prim(n, m_brick).add_box(0.0, 0.14, 0.0, 5.4, 0.28, 3.2, uv_scale=1.5)
    for px in (-2.42, 0.0, 2.42):
        for pz in (-1.35, 1.35):
            s.prim(n, m_wood).add_box(px, 1.38, pz, 0.14, 2.28, 0.14)
    s.prim(n, m_tin).add_sloped_roof_slab(-2.95, 2.95, -1.85, 2.38, 0.0, 3.25, thickness=0.06)
    s.prim(n, m_tin).add_sloped_roof_slab(-2.95, 2.95, 1.85, 2.38, 0.0, 3.25, thickness=0.06)
    # Wooden display table
    s.prim(n, m_wood).add_box(0.0, 0.92, 0.0, 4.1, 0.10, 1.15, uv_scale=1.2)
    for lx in (-1.8, 0.0, 1.8):
        s.prim(n, m_wood).add_box(lx, 0.56, -0.45, 0.10, 0.68, 0.10)
        s.prim(n, m_wood).add_box(lx, 0.56, 0.45, 0.10, 0.68, 0.10)
    return s.export(os.path.join(MOD_DIR, "buildings", "market_stall.glb"))


def build_mosque():
    s = GlbScene()
    m_white = s.mat("plaster", color=(0.95, 0.95, 0.92, 1.0), roughness=0.86, base_tex="tex_concrete_albedo.jpg")
    m_green = s.mat("mosque_green", color=(0.22, 0.46, 0.30, 1.0), roughness=0.68, base_tex="tex_concrete_albedo.jpg")
    m_brass = s.mat("brass", color=(0.76, 0.62, 0.28, 1.0), metallic=0.78, roughness=0.34)
    m_dw = s.mat("door", color=(0.28, 0.34, 0.28, 1.0), roughness=0.78)
    n = s.add_node("mosque")
    pb_w = s.prim(n, m_white)
    pb_g = s.prim(n, m_green)
    # Raised platform & steps
    pb_w.add_box(0.0, 0.28, 0.0, 10.2, 0.56, 8.6, uv_scale=2.2)
    pb_w.add_box(0.0, 0.14, 4.65, 3.6, 0.28, 0.8)
    # Main prayer hall
    pb_w.add_box(0.0, 2.48, 0.0, 9.2, 3.88, 7.6, uv_scale=2.4)
    pb_g.add_box(0.0, 4.52, 0.0, 9.45, 0.32, 7.85, uv_scale=2.0)
    pb_w.add_box(0.0, 4.86, 0.0, 9.2, 0.36, 7.6, uv_scale=2.0)
    # Central drum + green dome + brass finial
    pb_w.add_cylinder(0.0, 5.02, 0.0, 2.35, 2.35, 0.72, segs=16)
    pb_g.add_dome(0.0, 5.70, 0.0, 2.42, 2.45, rings=8, segs=16)
    s.prim(n, m_brass).add_cylinder(0.0, 8.10, 0.0, 0.05, 0.02, 0.95, segs=6)
    # Single modest corner minaret
    pb_w.add_cylinder(4.55, 0.56, 3.75, 0.68, 0.56, 8.4, segs=10)
    pb_g.add_cylinder(4.55, 7.2, 3.75, 0.88, 0.88, 0.35, segs=10)
    pb_g.add_dome(4.55, 8.95, 3.75, 0.62, 0.95, rings=6, segs=10)
    s.prim(n, m_brass).add_cylinder(4.55, 9.88, 3.75, 0.035, 0.015, 0.65, segs=6)
    # Arched-style entrance & windows facing +Z
    for dx in (-2.2, 0.0, 2.2):
        s.prim(n, m_dw).add_box(dx, 1.82, 3.83, 1.18, 2.42, 0.08)
        pb_g.add_box(dx, 3.12, 3.85, 1.42, 0.22, 0.10)
    return s.export(os.path.join(MOD_DIR, "buildings", "mosque.glb"))


def build_school():
    s = GlbScene()
    m_wall = s.mat("school_wall", color=(0.94, 0.90, 0.80, 1.0), roughness=0.88, base_tex="tex_concrete_albedo.jpg")
    m_brick = s.mat("brick", roughness=0.90, base_tex="tex_brick_albedo.jpg")
    m_tin = s.mat("tin", metallic=0.52, roughness=0.48, base_tex="tex_tin_albedo.jpg", normal_tex="tex_tin_normal.png")
    m_dw = s.mat("dw", color=(0.30, 0.42, 0.50, 1.0), roughness=0.76)
    n = s.add_node("school")
    pb_w = s.prim(n, m_wall)
    pb_b = s.prim(n, m_brick)
    pb_b.add_box(0.0, 0.26, 0.0, 13.8, 0.52, 5.8, uv_scale=2.0)
    pb_w.add_box(0.0, 2.02, -0.75, 13.2, 3.04, 4.1, uv_scale=2.4)
    pb_b.add_box(0.0, 0.94, -0.75, 13.3, 0.82, 4.2, uv_scale=1.6)
    # Long front veranda with square pillars facing +Z
    for px in (-6.3, -3.15, 0.0, 3.15, 6.3):
        pb_w.add_box(px, 1.72, 2.55, 0.28, 2.46, 0.28)
    pb_w.add_box(0.0, 2.96, 2.55, 13.1, 0.20, 0.28)
    s.prim(n, m_tin).add_sloped_roof_slab(-7.3, 7.3, -3.2, 3.25, -0.75, 4.65, thickness=0.07)
    s.prim(n, m_tin).add_sloped_roof_slab(-7.3, 7.3, 3.05, 2.86, -0.75, 4.65, thickness=0.07)
    for dx in (-4.2, 0.0, 4.2):
        s.prim(n, m_dw).add_box(dx, 1.56, 1.33, 1.12, 2.06, 0.08)
    for wx in (-2.1, 2.1):
        s.prim(n, m_dw).add_box(wx, 2.02, 1.33, 1.35, 1.12, 0.08)
    return s.export(os.path.join(MOD_DIR, "buildings", "school.glb"))


def build_coconut_tree():
    s = GlbScene()
    m_bark = s.mat("bark", roughness=0.90, base_tex="tex_bark_albedo.png")
    m_leaf = s.mat("leaf", roughness=0.76, base_tex="tex_banana_leaf_albedo.png", double_sided=True)
    m_nut = s.mat("coconut", color=(0.34, 0.46, 0.22, 1.0), roughness=0.68)
    n = s.add_node("coconut_tree")
    pb_t = s.prim(n, m_bark)
    segs = 8
    total_h = 10.4
    cx, cz = 0.0, 0.0
    for i in range(segs):
        t0, t1 = i / segs, (i + 1) / segs
        y0 = t0 * total_h
        sh = total_h / segs
        r0 = 0.30 * (1.0 - 0.56 * t0)
        r1 = 0.30 * (1.0 - 0.56 * t1)
        dx = math.sin(t1 * math.pi * 0.65) * 0.22
        dz = math.sin(t1 * math.pi * 0.5) * 0.14
        pb_t.add_cylinder(cx, y0, cz, r0, r1, sh + 0.05, segs=7, uv_v=0.8, cap_top=(i == segs - 1), offset_top=(dx, dz))
        cx += dx
        cz += dz
    pb_l = s.prim(n, m_leaf)
    for i in range(11):
        yaw = (i / 11.0) * 2.0 * math.pi + (0.18 if i % 2 else 0.0)
        arch = 1.05 if i % 2 == 0 else 1.55
        droop = 2.05 if i % 2 == 0 else 1.35
        pb_l.add_arched_frond(cx, total_h - 0.1, cz, yaw, 3.65, 1.05, arch, droop, segs=5)
    pb_n = s.prim(n, m_nut)
    for i in range(4):
        a = i * math.pi * 0.5
        pb_n.add_sphere_cluster(cx + math.cos(a) * 0.24, total_h - 0.28, cz + math.sin(a) * 0.24, 0.15, 0.18, 0.15, rings=4, segs=6, jitter=0.05)
    return s.export(os.path.join(MOD_DIR, "trees", "coconut_tree.glb"))


def build_betel_nut_tree():
    s = GlbScene()
    m_bark = s.mat("bark", color=(1.08, 1.06, 1.02, 1.0), roughness=0.88, base_tex="tex_bark_albedo.png")
    m_leaf = s.mat("leaf", roughness=0.76, base_tex="tex_banana_leaf_albedo.png", double_sided=True)
    n = s.add_node("betel_nut_tree")
    pb_t = s.prim(n, m_bark)
    pb_t.add_cylinder(0.0, 0.0, 0.0, 0.16, 0.10, 5.8, segs=6, uv_v=3.0, offset_top=(0.18, 0.10))
    pb_t.add_cylinder(0.18, 5.75, 0.10, 0.10, 0.075, 5.6, segs=6, uv_v=3.0, offset_top=(0.24, 0.08))
    pb_l = s.prim(n, m_leaf)
    for i in range(9):
        yaw = (i / 9.0) * 2.0 * math.pi
        pb_l.add_arched_frond(0.42, 11.25, 0.18, yaw, 2.25, 0.72, 0.85, 1.15, segs=4)
    return s.export(os.path.join(MOD_DIR, "trees", "betel_nut_tree.glb"))


def build_banana_tree():
    s = GlbScene()
    m_stem = s.mat("stem", color=(0.56, 0.64, 0.42, 1.0), roughness=0.82, base_tex="tex_bamboo_albedo.png")
    m_leaf = s.mat("banana_leaf", roughness=0.72, base_tex="tex_banana_leaf_albedo.png", double_sided=True)
    n = s.add_node("banana_tree")
    s.prim(n, m_stem).add_cylinder(0.0, 0.0, 0.0, 0.22, 0.13, 2.55, segs=7, uv_v=1.5)
    pb_l = s.prim(n, m_leaf)
    for i in range(8):
        yaw = (i / 8.0) * 2.0 * math.pi
        arch = 1.15 if i % 2 == 0 else 1.55
        droop = 1.35 if i % 2 == 0 else 0.90
        pb_l.add_arched_frond(0.0, 2.42, 0.0, yaw, 2.35, 0.92, arch, droop, segs=5)
    return s.export(os.path.join(MOD_DIR, "trees", "banana_tree.glb"))


def build_shade_tree():
    s = GlbScene()
    m_bark = s.mat("bark", roughness=0.92, base_tex="tex_bark_albedo.png")
    m_fol = s.mat("foliage", roughness=0.86, base_tex="tex_foliage_albedo.png")
    m_fol2 = s.mat("foliage_hi", color=(1.14, 1.16, 1.06, 1.0), roughness=0.85, base_tex="tex_foliage_albedo.png")
    n = s.add_node("shade_tree")
    pb_b = s.prim(n, m_bark)
    pb_b.add_cylinder(0.0, -0.1, 0.0, 0.56, 0.36, 3.2, segs=8, uv_v=2.0)
    # 3 spreading limbs
    for (ox, oz) in ((-1.15, 0.45), (1.10, -0.35), (0.15, -1.05)):
        pb_b.add_cylinder(0.0, 2.8, 0.0, 0.24, 0.14, 2.1, segs=6, offset_top=(ox, oz))
    pb_f = s.prim(n, m_fol)
    pb_f2 = s.prim(n, m_fol2)
    lobes = [
        (0.0, 5.9, 0.0, 3.1, 2.15, 3.0, 1),
        (-2.1, 5.1, 0.7, 2.2, 1.65, 2.1, 2),
        (2.0, 5.2, -0.6, 2.3, 1.70, 2.2, 3),
        (0.4, 5.0, -1.9, 2.1, 1.55, 2.0, 4),
        (-0.5, 5.0, 2.0, 2.1, 1.55, 2.0, 5),
        (0.3, 7.1, -0.2, 2.0, 1.45, 1.9, 6),
    ]
    for i, (cx, cy, cz, rx, ry, rz, sd) in enumerate(lobes):
        (pb_f2 if i in (0, 5) else pb_f).add_sphere_cluster(cx, cy, cz, rx, ry, rz, rings=6, segs=10, jitter=0.18, seed=sd * 17)
    return s.export(os.path.join(MOD_DIR, "trees", "shade_tree.glb"))


def build_bamboo_grove():
    s = GlbScene()
    m_bam = s.mat("bamboo", color=(0.86, 0.96, 0.78, 1.0), roughness=0.78, base_tex="tex_bamboo_albedo.png")
    m_fol = s.mat("bamboo_leaf", color=(1.05, 1.12, 0.92, 1.0), roughness=0.82, base_tex="tex_foliage_albedo.png")
    n = s.add_node("bamboo_grove")
    pb_b = s.prim(n, m_bam)
    pb_f = s.prim(n, m_fol)
    rng = random.Random(33)
    for i in range(9):
        a = (i / 9.0) * 2.0 * math.pi + rng.uniform(-0.2, 0.2)
        rad = rng.uniform(0.15, 0.95)
        bx, bz = math.cos(a) * rad, math.sin(a) * rad
        h = rng.uniform(7.2, 10.2)
        lean_x = math.cos(a) * rng.uniform(0.6, 1.6)
        lean_z = math.sin(a) * rng.uniform(0.6, 1.6)
        pb_b.add_cylinder(bx, -0.1, bz, 0.085, 0.042, h, segs=6, uv_v=4.0, offset_top=(lean_x, lean_z))
        pb_f.add_sphere_cluster(bx + lean_x * 0.9, h * 0.88, bz + lean_z * 0.9, 1.15, 0.85, 1.10, rings=5, segs=8, jitter=0.22, seed=i + 40)
    return s.export(os.path.join(MOD_DIR, "trees", "bamboo_grove.glb"))


def build_bush():
    s = GlbScene()
    m_fol = s.mat("bush", color=(0.90, 0.96, 0.86, 1.0), roughness=0.88, base_tex="tex_foliage_albedo.png")
    n = s.add_node("bush")
    pb = s.prim(n, m_fol)
    pb.add_sphere_cluster(0.0, 0.45, 0.0, 0.78, 0.52, 0.74, rings=5, segs=8, jitter=0.20, seed=12)
    pb.add_sphere_cluster(0.42, 0.36, 0.25, 0.52, 0.38, 0.50, rings=4, segs=7, jitter=0.18, seed=13)
    pb.add_sphere_cluster(-0.38, 0.34, -0.22, 0.48, 0.36, 0.46, rings=4, segs=7, jitter=0.18, seed=14)
    return s.export(os.path.join(MOD_DIR, "vegetation", "bush.glb"))


def build_rice_clump():
    s = GlbScene()
    m_rice = s.mat("rice", roughness=0.80, base_tex="tex_rice_albedo.png", double_sided=True)
    n = s.add_node("rice_clump")
    pb = s.prim(n, m_rice)
    for i in range(6):
        yaw = (i / 6.0) * 2.0 * math.pi
        pb.add_arched_frond(0.0, 0.0, 0.0, yaw, 0.62, 0.22, 0.68, 0.42, segs=3)
    return s.export(os.path.join(MOD_DIR, "vegetation", "rice_clump.glb"))


def build_crop_plot_dry():
    s = GlbScene()
    m_soil = s.mat("furrow_soil", roughness=0.92, base_tex="tex_furrow_soil_albedo.png", normal_tex="tex_furrow_soil_normal.png", normal_scale=1.1)
    m_bund = s.mat("bund", roughness=0.94, base_tex="tex_mud_albedo.jpg")
    n = s.add_node("crop_plot_dry")
    s.prim(n, m_soil).add_box(0.0, 0.05, 0.0, 3.6, 0.10, 2.4, uv_scale=1.2, skip_bottom=True)
    pb_b = s.prim(n, m_bund)
    pb_b.add_box(0.0, 0.10, -1.28, 3.96, 0.18, 0.24, uv_scale=1.0)
    pb_b.add_box(0.0, 0.10, 1.28, 3.96, 0.18, 0.24, uv_scale=1.0)
    pb_b.add_box(-1.88, 0.10, 0.0, 0.24, 0.18, 2.4, uv_scale=1.0)
    pb_b.add_box(1.88, 0.10, 0.0, 0.24, 0.18, 2.4, uv_scale=1.0)
    return s.export(os.path.join(MOD_DIR, "farming", "crop_plot_dry.glb"))


def build_paddy_field():
    """Decorative rural rice paddy patch (11m x 9m) with mud bunds and lush rice strips."""
    s = GlbScene()
    m_wet = s.mat("wet_soil", roughness=0.28, base_tex="tex_wet_soil_albedo.jpg")
    m_bund = s.mat("bund", roughness=0.92, base_tex="tex_grass_dry_albedo.jpg")
    m_rice = s.mat("rice", roughness=0.78, base_tex="tex_rice_albedo.png", double_sided=True)
    n = s.add_node("paddy_field")
    s.prim(n, m_wet).add_box(0.0, 0.03, 0.0, 10.6, 0.06, 8.6, uv_scale=2.4, skip_bottom=True)
    pb_b = s.prim(n, m_bund)
    pb_b.add_box(0.0, 0.14, -4.4, 11.2, 0.26, 0.36, uv_scale=1.5)
    pb_b.add_box(0.0, 0.14, 4.4, 11.2, 0.26, 0.36, uv_scale=1.5)
    pb_b.add_box(-5.4, 0.14, 0.0, 0.36, 0.26, 8.6, uv_scale=1.5)
    pb_b.add_box(5.4, 0.14, 0.0, 0.36, 0.26, 8.6, uv_scale=1.5)
    pb_r = s.prim(n, m_rice)
    # Crossed vertical textured rice rows (efficient & lush from eye level)
    for iz in range(10):
        z = -3.8 + iz * 0.84
        for ix in range(4):
            x = -4.0 + ix * 2.65
            pb_r.add_quad((x - 1.25, 0.05, z), (x + 1.25, 0.05, z), (x + 1.25, 0.68, z), (x - 1.25, 0.68, z),
                          (0, 0), (3.0, 0), (3.0, 1.0), (0, 1.0), (0, 0.2, 1.0))
            pb_r.add_quad((x - 1.25, 0.05, z + 0.25), (x + 1.25, 0.05, z - 0.25), (x + 1.25, 0.66, z - 0.25), (x - 1.25, 0.66, z + 0.25),
                          (0, 0), (3.0, 0), (3.0, 1.0), (0, 1.0), (0, 0.2, -1.0))
    return s.export(os.path.join(MOD_DIR, "environment", "paddy_field.glb"))


def build_player_villager():
    """Articulated realistic-proportion human character (~1.72m tall, origin at feet y=0)."""
    s = GlbScene()
    m_skin = s.mat("skin", color=(0.56, 0.39, 0.29, 1.0), roughness=0.72)
    m_hair = s.mat("hair", color=(0.11, 0.10, 0.09, 1.0), roughness=0.84)
    m_shirt = s.mat("panjabi", color=(0.86, 0.84, 0.77, 1.0), roughness=0.88)
    m_lungi = s.mat("lower_wear", color=(0.24, 0.33, 0.42, 1.0), roughness=0.88)
    m_sandal = s.mat("sandal", color=(0.26, 0.20, 0.15, 1.0), roughness=0.85)
    m_gamcha = s.mat("gamcha", color=(0.72, 0.24, 0.18, 1.0), roughness=0.88)

    root = s.add_node("player_root")
    pelvis = s.add_node("pelvis", (0.0, 0.90, 0.0), parent=root)
    torso = s.add_node("torso", (0.0, 0.06, 0.0), parent=pelvis)
    head = s.add_node("head", (0.0, 0.56, 0.0), parent=torso)
    arm_l = s.add_node("arm_left", (-0.24, 0.46, 0.0), parent=torso)
    arm_r = s.add_node("arm_right", (0.24, 0.46, 0.0), parent=torso)
    leg_l = s.add_node("leg_left", (-0.105, -0.02, 0.0), parent=pelvis)
    leg_r = s.add_node("leg_right", (0.105, -0.02, 0.0), parent=pelvis)

    # Pelvis / waist
    s.prim(pelvis, m_lungi).add_box(0.0, 0.0, 0.0, 0.33, 0.16, 0.21)
    # Torso (cotton shirt/kurta + subtle folded red gamcha draped over left shoulder)
    s.prim(torso, m_shirt).add_box(0.0, 0.25, 0.0, 0.37, 0.50, 0.22)
    s.prim(torso, m_shirt).add_box(0.0, -0.02, 0.0, 0.36, 0.16, 0.23)  # kurta hem
    s.prim(torso, m_gamcha).add_box(-0.12, 0.31, 0.0, 0.10, 0.42, 0.245)  # authentic rural gamcha scarf
    # Neck + head + hair
    s.prim(head, m_skin).add_cylinder(0.0, -0.05, 0.0, 0.055, 0.052, 0.10, segs=8)
    s.prim(head, m_skin).add_sphere_cluster(0.0, 0.12, 0.0, 0.105, 0.125, 0.115, rings=7, segs=10, jitter=0.0)
    s.prim(head, m_hair).add_sphere_cluster(0.0, 0.165, -0.015, 0.108, 0.092, 0.116, rings=5, segs=10, jitter=0.02)
    # Arms (origin at shoulder joint, hanging down -Y)
    for arm in (arm_l, arm_r):
        s.prim(arm, m_shirt).add_cylinder(0.0, -0.32, 0.0, 0.048, 0.056, 0.34, segs=7)
        s.prim(arm, m_skin).add_cylinder(0.0, -0.58, 0.0, 0.038, 0.046, 0.27, segs=7)
        s.prim(arm, m_skin).add_box(0.0, -0.61, 0.01, 0.065, 0.085, 0.075)
    # Legs (origin at hip joint, hanging down -Y; +Z is forward)
    for leg in (leg_l, leg_r):
        s.prim(leg, m_lungi).add_cylinder(0.0, -0.68, 0.0, 0.062, 0.078, 0.68, segs=8)
        s.prim(leg, m_skin).add_cylinder(0.0, -0.84, 0.0, 0.045, 0.054, 0.18, segs=7)
        s.prim(leg, m_sandal).add_box(0.0, -0.855, 0.045, 0.095, 0.05, 0.22)

    return s.export(os.path.join(MOD_DIR, "characters", "player_villager.glb"))


def main():
    for sub in ("characters", "buildings", "trees", "vegetation", "animals", "farming", "environment"):
        os.makedirs(os.path.join(MOD_DIR, sub), exist_ok=True)
    for sub in ("materials", "animations", "audio"):
        os.makedirs(os.path.join(ASSETS, sub), exist_ok=True)

    print("Generating procedural PBR textures and Sobel normal maps...")
    generate_procedural_textures()

    builders = [
        ("environment/village_terrain.glb", build_terrain),
        ("environment/village_roads.glb", build_roads),
        ("environment/village_water.glb", build_water),
        ("environment/pond_ghat.glb", build_pond_ghat),
        ("environment/bamboo_bridge.glb", build_bamboo_bridge),
        ("environment/bamboo_fence.glb", build_bamboo_fence),
        ("environment/signpost.glb", build_signpost),
        ("environment/build_site.glb", build_build_site),
        ("environment/rain_sheet.glb", build_rain_sheet),
        ("environment/paddy_field.glb", build_paddy_field),
        ("buildings/tin_house.glb", build_tin_house),
        ("buildings/outdoor_kitchen.glb", build_outdoor_kitchen),
        ("buildings/mud_house.glb", build_mud_house),
        ("buildings/brick_house.glb", build_brick_house),
        ("buildings/tea_stall.glb", build_tea_stall),
        ("buildings/market_stall.glb", build_market_stall),
        ("buildings/mosque.glb", build_mosque),
        ("buildings/school.glb", build_school),
        ("trees/coconut_tree.glb", build_coconut_tree),
        ("trees/betel_nut_tree.glb", build_betel_nut_tree),
        ("trees/banana_tree.glb", build_banana_tree),
        ("trees/shade_tree.glb", build_shade_tree),
        ("trees/bamboo_grove.glb", build_bamboo_grove),
        ("vegetation/bush.glb", build_bush),
        ("vegetation/rice_clump.glb", build_rice_clump),
        ("farming/crop_plot_dry.glb", build_crop_plot_dry),
        ("characters/player_villager.glb", build_player_villager),
    ]
    total_bytes = 0
    for name, fn in builders:
        tris, size = fn()
        total_bytes += size
        print(f"  {name:34s}  {tris:6d} tris  {size / 1024:6.1f} KB")
    print(f"Done! {len(builders)} GLB assets, total {total_bytes / 1024:.1f} KB")


if __name__ == "__main__":
    main()
