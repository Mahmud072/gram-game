#!/usr/bin/env python3
"""
Milestone 6 procedural semi-realistic rural Bangladeshi character generator for Amar Gram (0.6.0-m6).
Builds 6 original, self-contained binary glTF 2.0 (.glb) articulated villager models:
  - player_villager.glb (1.72m — modern-rural hero, ivory rolled-sleeve panjabi, red gamcha, indigo trousers)
  - npc_tea_keeper.glb  (1.70m — Karim Chacha)
  - npc_shopkeeper.glb  (1.71m — Rahim Mia)
  - npc_farmer.glb      (1.72m — Malek Bhai)
  - npc_villager_elder.glb (1.67m — Shamsul Kaku)
  - npc_villager_woman.glb (1.61m — Amina Khala)

Features:
  - ~7.5-head realistic-stylized human proportions, origin at feet y=0, facing +Z, right-handed Y-up.
  - Smooth lofted/lathed anatomy with averaged vertex normals (no raw boxy torso/limb cubes).
  - Sculpted head (cranium, jaw, chin, cheekbones, nose bridge, brow, ears) with embedded 256x256
    painted face PNG texture (warm skin shading, almond eyes with iris/pupil/catchlight, eyebrows,
    lips, and optional mustache/beard/tip).
  - Embedded 128x128 woven fabric & hair PNG textures + shared woven fabric normal map.
  - 12-node articulated hierarchy (pelvis, torso, neck, head, arm_left/right, forearm_left/right,
    leg_left/right, shin_left/right) fully backward-compatible with CharacterAnimator.

Note: These are polished procedural starter/fallback models (~2,000–3,200 tris each), not sculpted
10k+ studio artwork. Any slot can be drop-in replaced with a real rigged .glb in assets or Settings.
"""

import json
import math
import os
import struct
import zlib

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
CHAR_DIR = os.path.join(ROOT, "app", "src", "main", "assets", "models", "characters")


def clamp(v: float, lo: float = 0.0, hi: float = 1.0) -> float:
    return lo if v < lo else (hi if v > hi else v)


def lerp(a: float, b: float, t: float) -> float:
    return a + (b - a) * t


def smoothstep(e0: float, e1: float, x: float) -> float:
    t = clamp((x - e0) / max(1e-6, e1 - e0))
    return t * t * (3.0 - 2.0 * t)


def hash2(ix: int, iy: int, seed: int = 0) -> float:
    n = (ix * 374761393 + iy * 668265263 + seed * 1442695041) & 0xFFFFFFFF
    n = ((n ^ (n >> 13)) * 1274126177) & 0xFFFFFFFF
    return ((n ^ (n >> 16)) & 0xFFFFFF) / float(0xFFFFFF)


def encode_png_rgb(width: int, height: int, rgb: bytearray) -> bytes:
    """Encodes a compact valid 8-bit RGB PNG using only stdlib zlib."""
    raw = bytearray()
    stride = width * 3
    for y in range(height):
        raw.append(0)  # Filter type None (fast & clean)
        row = y * stride
        raw.extend(rgb[row : row + stride])
    compressed = zlib.compress(bytes(raw), level=9)

    def chunk(tag: bytes, payload: bytes) -> bytes:
        crc = zlib.crc32(tag)
        crc = zlib.crc32(payload, crc) & 0xFFFFFFFF
        return struct.pack(">I", len(payload)) + tag + payload + struct.pack(">I", crc)

    ihdr = struct.pack(">IIBBBBB", width, height, 8, 2, 0, 0, 0)
    return b"\x89PNG\r\n\x1a\n" + chunk(b"IHDR", ihdr) + chunk(b"IDAT", compressed) + chunk(b"IEND", b"")


def to_srgb_byte(c: float) -> int:
    c = clamp(c, 0.0, 1.0)
    return int(round((c ** (1.0 / 2.2)) * 255.0))


def lin_rgb_to_srgb_tuple(c: tuple[float, float, float]) -> tuple[float, float, float]:
    return (c[0] ** (1.0 / 2.2), c[1] ** (1.0 / 2.2), c[2] ** (1.0 / 2.2))


def blend_px(buf: bytearray, idx: int, r: float, g: float, b: float, a: float) -> None:
    if a <= 0.0:
        return
    a = clamp(a)
    ia = 1.0 - a
    buf[idx] = int(clamp(buf[idx] * ia + r * 255.0 * a, 0, 255))
    buf[idx + 1] = int(clamp(buf[idx + 1] * ia + g * 255.0 * a, 0, 255))
    buf[idx + 2] = int(clamp(buf[idx + 2] * ia + b * 255.0 * a, 0, 255))


def make_face_png(
    skin_lin: tuple[float, float, float],
    hair_lin: tuple[float, float, float],
    *,
    is_female: bool = False,
    has_mustache: bool = False,
    has_beard_stubble: bool = False,
    has_elder_lines: bool = False,
    has_bindi: bool = False,
    seed: int = 1,
) -> bytes:
    """
    Paints a 256x256 cylindrical head texture centered on u=0.5 (+Z front).
    v=0 is crown (+Y), v=1 is under-chin (-Y).
    """
    w = h = 256
    sr, sg, sb = lin_rgb_to_srgb_tuple(skin_lin)
    hr, hg, hb = lin_rgb_to_srgb_tuple(hair_lin)
    buf = bytearray(w * h * 3)

    for y in range(h):
        v = y / (h - 1.0)  # 0 top, 1 bottom
        for x in range(w):
            u = x / (w - 1.0)  # 0.5 front
            dx = u - 0.5  # -0.5..+0.5
            adx = abs(dx)
            # Subtle warm subsurface & organic pore grain
            grain = (hash2(x, y, seed) - 0.5) * 0.024
            r, g, b = sr + grain, sg + grain * 0.9, sb + grain * 0.85

            # Soft forehead & nose-bridge highlight (front center)
            fore = math.exp(-((adx / 0.095) ** 2 + ((v - 0.34) / 0.08) ** 2))
            nose_hi = math.exp(-((adx / 0.014) ** 2 + ((v - 0.57) / 0.075) ** 2))
            cheek_hi = math.exp(-(((adx - 0.068) / 0.042) ** 2 + ((v - 0.59) / 0.045) ** 2))
            hi = (fore * 0.055 + nose_hi * 0.075 + cheek_hi * 0.045)
            r += hi
            g += hi * 0.90
            b += hi * 0.78

            # Warm gentle cheek blush
            blush_amt = 0.11 if is_female else 0.055
            blush = math.exp(-(((adx - 0.078) / 0.048) ** 2 + ((v - 0.63) / 0.048) ** 2)) * blush_amt
            r = lerp(r, r * 1.18 + 0.05, blush)
            g = lerp(g, g * 0.88, blush)
            b = lerp(b, b * 0.86, blush)

            # Subtle ambient occlusion in eye sockets, sides of nose, temples, and under-chin
            socket = math.exp(-(((adx - 0.056) / 0.036) ** 2 + ((v - 0.495) / 0.032) ** 2))
            nose_side = math.exp(-(((adx - 0.023) / 0.012) ** 2 + ((v - 0.575) / 0.062) ** 2))
            chin_ao = smoothstep(0.80, 0.98, v)
            back_ao = smoothstep(0.20, 0.45, adx) * 0.12
            ao = clamp(socket * 0.14 + nose_side * 0.13 + chin_ao * 0.24 + back_ao, 0.0, 0.42)
            r *= 1.0 - ao * 0.88
            g *= 1.0 - ao * 0.98
            b *= 1.0 - ao * 1.02

            # Subtle beard shadow / elder stubble around jaw & chin
            if has_beard_stubble and v > 0.65 and adx < 0.16:
                jaw_m = smoothstep(0.65, 0.73, v) * (1.0 - smoothstep(0.11, 0.16, adx))
                mouth_cut = 1.0 - math.exp(-((adx / 0.038) ** 2 + ((v - 0.725) / 0.024) ** 2))
                st = jaw_m * mouth_cut * (0.28 + 0.12 * hash2(x, y, seed + 17))
                r = lerp(r, hr * 0.75 + r * 0.25, st)
                g = lerp(g, hg * 0.75 + g * 0.25, st)
                b = lerp(b, hb * 0.75 + b * 0.25, st)

            # Soft hair root tint on top & back of cranium so hairline blends seamlessly
            crown = 1.0 - smoothstep(0.20, 0.30, v)
            back_hair = smoothstep(0.18, 0.24, adx) * (1.0 - smoothstep(0.62, 0.74, v))
            sideburn = smoothstep(0.145, 0.17, adx) * (1.0 - smoothstep(0.18, 0.20, adx)) * smoothstep(0.32, 0.38, v) * (1.0 - smoothstep(0.58, 0.66, v))
            hm = clamp(max(crown, back_hair, sideburn * 0.85), 0.0, 1.0)
            if hm > 0.0:
                strand = 0.88 + 0.24 * math.sin(u * 420.0 + hash2(x // 2, y // 6, seed + 3) * 2.5)
                r = lerp(r, hr * strand, hm)
                g = lerp(g, hg * strand, hm)
                b = lerp(b, hb * strand, hm)

            # Subtle forehead/smile lines for elder
            if has_elder_lines and adx < 0.075:
                for ly in (0.365, 0.39):
                    ln = math.exp(-((v - ly) / 0.0045) ** 2) * (1.0 - smoothstep(0.04, 0.075, adx))
                    r *= 1.0 - ln * 0.16
                    g *= 1.0 - ln * 0.18
                    b *= 1.0 - ln * 0.18

            idx = (y * w + x) * 3
            buf[idx] = int(clamp(r * 255.0, 0, 255))
            buf[idx + 1] = int(clamp(g * 255.0, 0, 255))
            buf[idx + 2] = int(clamp(b * 255.0, 0, 255))

            # Crisp expressive almond eyes (left & right symmetric around u=0.5)
            for side in (-1.0, 1.0):
                ex = 0.5 + side * 0.056
                ey = 0.502
                rx = 0.025 if is_female else 0.024
                ry = 0.0145 if is_female else 0.0125
                ux = (u - ex) / rx
                uy = (v - ey) / ry
                # Almond shape pinch at corners
                arch = -0.18 * (1.0 - ux * ux)
                uy_a = uy - arch
                d2 = ux * ux + uy_a * uy_a
                if d2 < 1.15:
                    # Sclera (slightly warm creamy white, shaded under upper lid)
                    mask = 1.0 - smoothstep(0.72, 1.05, d2)
                    lid_sh = 1.0 - 0.26 * smoothstep(-0.2, -0.95, uy_a)
                    blend_px(buf, idx, 0.90 * lid_sh, 0.87 * lid_sh, 0.83 * lid_sh, mask)
                    # Rich dark-brown iris
                    ix_d = (u - ex) / 0.0115
                    iy_d = (v - (ey - 0.0008)) / 0.0118
                    id2 = ix_d * ix_d + iy_d * iy_d
                    if id2 < 1.0:
                        im = (1.0 - smoothstep(0.76, 1.0, id2)) * mask
                        limbal = smoothstep(0.62, 0.98, id2)
                        lower_glow = smoothstep(-0.1, 0.75, iy_d) * (1.0 - limbal)
                        ir = lerp(0.24 + lower_glow * 0.14, 0.07, limbal)
                        ig = lerp(0.15 + lower_glow * 0.09, 0.05, limbal)
                        ib = lerp(0.10 + lower_glow * 0.05, 0.04, limbal)
                        blend_px(buf, idx, ir, ig, ib, im)
                        # Sharp pupil
                        pd2 = (ix_d / 0.48) ** 2 + (iy_d / 0.48) ** 2
                        if pd2 < 1.0:
                            blend_px(buf, idx, 0.03, 0.03, 0.03, (1.0 - smoothstep(0.65, 1.0, pd2)) * im)
                        # Crisp catchlight sparkle
                        cd2 = ((u - (ex - 0.0040)) / 0.0030) ** 2 + ((v - (ey - 0.0038)) / 0.0030) ** 2
                        if cd2 < 1.0:
                            blend_px(buf, idx, 0.98, 0.97, 0.95, (1.0 - smoothstep(0.3, 1.0, cd2)) * mask)
                # Upper eyelid lash line & subtle crease
                if abs(ux) <= 1.08:
                    lid_y = ey - math.sqrt(max(0.0, 1.0 - min(0.99, (ux / 1.06) ** 2))) * ry + arch * ry
                    thick = 0.0036 if is_female else 0.0026
                    lash = math.exp(-((v - lid_y) / thick) ** 2) * (1.0 - smoothstep(0.85, 1.08, abs(ux)))
                    blend_px(buf, idx, 0.08, 0.06, 0.05, lash * (0.92 if is_female else 0.78))
                    crease_y = lid_y - 0.0085
                    crease = math.exp(-((v - crease_y) / 0.0024) ** 2) * (1.0 - smoothstep(0.75, 1.0, abs(ux)))
                    blend_px(buf, idx, sr * 0.56, sg * 0.48, sb * 0.44, crease * 0.45)

                # Natural tapered eyebrow
                bx = (u - ex) / 0.033
                if abs(bx) <= 1.0:
                    arch_b = -0.0075 * math.sin((bx * side * 0.5 + 0.5) * math.pi)
                    by_c = 0.456 + arch_b - 0.0025 * (bx * side)
                    b_thick = (0.0046 if is_female else 0.0068) * (1.0 - 0.55 * bx * bx)
                    bm = math.exp(-((v - by_c) / max(0.001, b_thick)) ** 2) * (1.0 - smoothstep(0.78, 1.0, abs(bx)))
                    blend_px(buf, idx, hr * 0.72, hg * 0.68, hb * 0.65, bm * 0.88)

            # Soft nostrils & under-nose shadow
            if adx < 0.032 and 0.605 < v < 0.655:
                for side in (-1.0, 1.0):
                    nx_d = (u - (0.5 + side * 0.0115)) / 0.0058
                    ny_d = (v - 0.630) / 0.0038
                    nd2 = nx_d * nx_d + ny_d * ny_d
                    if nd2 < 1.0:
                        blend_px(buf, idx, sr * 0.34, sg * 0.25, sb * 0.22, (1.0 - nd2) * 0.72)

            # Natural warm lips (calm friendly expression)
            mx = dx / (0.035 if is_female else 0.037)
            if abs(mx) <= 1.0 and 0.69 < v < 0.76:
                smile = -0.0045 * (mx * mx)
                mid_y = 0.722 + smile
                upper_h = 0.0085 * (1.0 - mx * mx) * (0.85 + 0.25 * math.exp(-((abs(mx) - 0.24) / 0.20) ** 2))
                lower_h = 0.0115 * (1.0 - mx * mx)
                lr_c = lerp(sr, 0.68 if is_female else 0.56, 0.52)
                lg_c = lerp(sg, 0.30 if is_female else 0.30, 0.52)
                lb_c = lerp(sb, 0.30 if is_female else 0.27, 0.48)
                if mid_y - upper_h <= v <= mid_y:
                    t_u = 1.0 - smoothstep(0.6, 1.0, (mid_y - v) / max(1e-4, upper_h))
                    blend_px(buf, idx, lr_c * 0.84, lg_c * 0.80, lb_c * 0.80, t_u * 0.82)
                elif mid_y < v <= mid_y + lower_h:
                    t_l = 1.0 - smoothstep(0.62, 1.0, (v - mid_y) / max(1e-4, lower_h))
                    glint = math.exp(-((mx / 0.45) ** 2 + ((v - (mid_y + lower_h * 0.42)) / 0.003) ** 2)) * 0.14
                    blend_px(buf, idx, lr_c * 1.05 + glint, lg_c * 1.00 + glint * 0.9, lb_c * 0.98 + glint * 0.9, t_l * 0.80)
                # Soft mouth parting line
                line = math.exp(-((v - mid_y) / 0.0018) ** 2) * (1.0 - smoothstep(0.75, 1.0, abs(mx)))
                blend_px(buf, idx, sr * 0.28, sg * 0.18, sb * 0.17, line * 0.78)

            # Neat mustache (Karim Chacha / elder)
            if has_mustache and adx < 0.044 and 0.66 < v < 0.72:
                msx = adx / 0.044
                ms_y = 0.684 + 0.010 * (msx * msx)
                ms_t = 0.011 * (1.0 - 0.55 * msx * msx)
                mm = math.exp(-((v - ms_y) / ms_t) ** 2) * (1.0 - smoothstep(0.78, 1.0, msx))
                mm *= 0.80 + 0.20 * hash2(x, y, seed + 41)
                blend_px(buf, idx, hr, hg, hb, mm * 0.92)

            # Classic crimson Bengali tip (bindi) for Amina Khala
            if has_bindi:
                bd2 = (dx / 0.0095) ** 2 + ((v - 0.428) / 0.0095) ** 2
                if bd2 < 1.0:
                    blend_px(buf, idx, 0.72, 0.11, 0.12, (1.0 - smoothstep(0.72, 1.0, bd2)) * 0.95)

    return encode_png_rgb(w, h, buf)


def make_cotton_png(base_lin: tuple[float, float, float], seed: int = 1, slub: float = 0.045) -> bytes:
    """128x128 woven cotton/linen panjabi or shirt texture."""
    sz = 128
    br, bg, bb = lin_rgb_to_srgb_tuple(base_lin)
    buf = bytearray(sz * sz * 3)
    for y in range(sz):
        wy = math.sin(y * math.pi * 0.85) * 0.018
        for x in range(sz):
            wx = math.sin(x * math.pi * 0.85) * 0.018
            weave = ((x + y) & 1) * 0.022 - 0.011
            n = (hash2(x // 2, y // 4, seed) - 0.5) * slub
            f = clamp(1.0 + wx + wy + weave + n, 0.78, 1.16)
            i = (y * sz + x) * 3
            buf[i] = int(clamp(br * f * 255.0, 0, 255))
            buf[i + 1] = int(clamp(bg * f * 255.0, 0, 255))
            buf[i + 2] = int(clamp(bb * f * 255.0, 0, 255))
    return encode_png_rgb(sz, sz, buf)


def make_plaid_png(
    c1_lin: tuple[float, float, float],
    c2_lin: tuple[float, float, float],
    accent_lin: tuple[float, float, float],
    period: int = 32,
    seed: int = 7,
) -> bytes:
    """128x128 authentic Bangladeshi handloom checkered lungi or gamcha texture."""
    sz = 128
    c1 = lin_rgb_to_srgb_tuple(c1_lin)
    c2 = lin_rgb_to_srgb_tuple(c2_lin)
    ca = lin_rgb_to_srgb_tuple(accent_lin)
    buf = bytearray(sz * sz * 3)
    for y in range(sz):
        py = y % period
        hy = 1 if py < period // 2 else 0
        ay = 1 if py in (period // 2 - 1, period // 2, 1, 2) else 0
        for x in range(sz):
            px = x % period
            hx = 1 if px < period // 2 else 0
            ax = 1 if px in (period // 2 - 1, period // 2, 1, 2) else 0
            t = 0.5 * (hx + hy)
            r = lerp(c1[0], c2[0], t)
            g = lerp(c1[1], c2[1], t)
            b = lerp(c1[2], c2[2], t)
            if ax or ay:
                at = 0.78 if (ax and ay) else 0.52
                r = lerp(r, ca[0], at)
                g = lerp(g, ca[1], at)
                b = lerp(b, ca[2], at)
            weave = 1.0 + (((x + y) & 1) * 0.04 - 0.02) + (hash2(x, y, seed) - 0.5) * 0.03
            i = (y * sz + x) * 3
            buf[i] = int(clamp(r * weave * 255.0, 0, 255))
            buf[i + 1] = int(clamp(g * weave * 255.0, 0, 255))
            buf[i + 2] = int(clamp(b * weave * 255.0, 0, 255))
    return encode_png_rgb(sz, sz, buf)


def make_saree_png(base_lin: tuple[float, float, float], gold_lin: tuple[float, float, float]) -> bytes:
    """128x128 tant saree texture with delicate subtle vertical pleat shading & woven zari dots."""
    sz = 128
    br, bg, bb = lin_rgb_to_srgb_tuple(base_lin)
    gr, gg, gb = lin_rgb_to_srgb_tuple(gold_lin)
    buf = bytearray(sz * sz * 3)
    for y in range(sz):
        for x in range(sz):
            pleat = 1.0 + 0.065 * math.sin(x * math.pi * 2.0 / 16.0)
            weave = 1.0 + (((x + y) & 1) * 0.025 - 0.012)
            r, g, b = br * pleat * weave, bg * pleat * weave, bb * pleat * weave
            # Tiny traditional diamond buti motif
            mx = (x % 32) - 16
            my = ((y + (16 if (x // 32) & 1 else 0)) % 32) - 16
            if abs(mx) + abs(my) <= 2:
                r, g, b = lerp(r, gr, 0.72), lerp(g, gg, 0.72), lerp(b, gb, 0.72)
            i = (y * sz + x) * 3
            buf[i] = int(clamp(r * 255.0, 0, 255))
            buf[i + 1] = int(clamp(g * 255.0, 0, 255))
            buf[i + 2] = int(clamp(b * 255.0, 0, 255))
    return encode_png_rgb(sz, sz, buf)


def make_hair_png(base_lin: tuple[float, float, float], seed: int = 3) -> bytes:
    """128x128 directional strand hair texture."""
    sz = 128
    br, bg, bb = lin_rgb_to_srgb_tuple(base_lin)
    buf = bytearray(sz * sz * 3)
    for y in range(sz):
        for x in range(sz):
            s1 = math.sin(x * 1.15 + math.sin(y * 0.14) * 1.6) * 0.14
            s2 = (hash2(x, y // 6, seed) - 0.5) * 0.16
            f = clamp(1.0 + s1 + s2, 0.65, 1.35)
            i = (y * sz + x) * 3
            buf[i] = int(clamp(br * f * 255.0, 0, 255))
            buf[i + 1] = int(clamp(bg * f * 255.0, 0, 255))
            buf[i + 2] = int(clamp(bb * f * 255.0, 0, 255))
    return encode_png_rgb(sz, sz, buf)


def make_fabric_normal_png() -> bytes:
    """64x64 fine woven cotton tangent-space normal map."""
    sz = 64
    h = [0.0] * (sz * sz)
    for y in range(sz):
        for x in range(sz):
            warp = math.sin(x * math.pi * 0.5)
            weft = math.sin(y * math.pi * 0.5)
            check = 1.0 if ((x // 2 + y // 2) & 1) == 0 else -1.0
            h[y * sz + x] = 0.5 + 0.18 * check * (warp - weft) * 0.5 + 0.04 * (hash2(x, y, 99) - 0.5)
    buf = bytearray(sz * sz * 3)
    mask = sz - 1
    for y in range(sz):
        ym, yp = (y - 1) & mask, (y + 1) & mask
        for x in range(sz):
            xm, xp = (x - 1) & mask, (x + 1) & mask
            dx = (h[ym * sz + xp] + 2 * h[y * sz + xp] + h[yp * sz + xp]) - (h[ym * sz + xm] + 2 * h[y * sz + xm] + h[yp * sz + xm])
            dy = (h[yp * sz + xm] + 2 * h[yp * sz + x] + h[yp * sz + xp]) - (h[ym * sz + xm] + 2 * h[ym * sz + x] + h[ym * sz + xp])
            nx, ny, nz = -dx * 0.9, -dy * 0.9, 1.0
            inv = 1.0 / math.sqrt(nx * nx + ny * ny + nz * nz)
            i = (y * sz + x) * 3
            buf[i] = int(clamp((nx * inv * 0.5 + 0.5) * 255.0, 0, 255))
            buf[i + 1] = int(clamp((ny * inv * 0.5 + 0.5) * 255.0, 0, 255))
            buf[i + 2] = int(clamp((nz * inv * 0.5 + 0.5) * 255.0, 0, 255))
    return encode_png_rgb(sz, sz, buf)


FABRIC_NORMAL_PNG = make_fabric_normal_png()


class SmoothPrim:
    """Indexed smooth-normal triangle mesh primitive."""

    def __init__(self, mat_idx: int):
        self.mat_idx = mat_idx
        self.pos: list[list[float]] = []
        self.nrm: list[list[float]] = []
        self.uv: list[tuple[float, float]] = []
        self.idx: list[int] = []

    def add_vert(self, x: float, y: float, z: float, nx: float, ny: float, nz: float, u: float, v: float) -> int:
        i = len(self.pos)
        self.pos.append([x, y, z])
        self.nrm.append([nx, ny, nz])
        self.uv.append((u, v))
        return i

    def _accumulate_and_normalize_normals(self, start_v: int, end_v: int, start_i: int) -> None:
        for vi in range(start_v, end_v):
            self.nrm[vi] = [0.0, 0.0, 0.0]
        for ti in range(start_i, len(self.idx), 3):
            a, b, c = self.idx[ti], self.idx[ti + 1], self.idx[ti + 2]
            pa, pb, pc = self.pos[a], self.pos[b], self.pos[c]
            ex, ey, ez = pb[0] - pa[0], pb[1] - pa[1], pb[2] - pa[2]
            fx, fy, fz = pc[0] - pa[0], pc[1] - pa[1], pc[2] - pa[2]
            nx = ey * fz - ez * fy
            ny = ez * fx - ex * fz
            nz = ex * fy - ey * fx
            for vi in (a, b, c):
                self.nrm[vi][0] += nx
                self.nrm[vi][1] += ny
                self.nrm[vi][2] += nz
        for vi in range(start_v, end_v):
            nx, ny, nz = self.nrm[vi]
            ln = math.sqrt(nx * nx + ny * ny + nz * nz)
            if ln > 1e-8:
                self.nrm[vi] = [nx / ln, ny / ln, nz / ln]
            else:
                self.nrm[vi] = [0.0, 1.0, 0.0]

    def add_loft(
        self,
        rings: list[dict],
        segs: int = 16,
        cap_top: bool = True,
        cap_bottom: bool = True,
        u_repeat: float = 1.0,
        v_repeat: float = 1.0,
        pleat_amp: float = 0.0,
        pleat_freq: int = 0,
    ) -> None:
        """
        Lofts smoothly across cross-section rings ordered top-to-bottom (descending y).
        Each ring dict supports: y, rx, rz, cx=0, cz=0, zf=1 (front +Z scale), zb=1 (back -Z scale),
        sq=0 (0=ellipse, >0 squircle fullness).
        """
        if len(rings) < 2:
            return
        start_v = len(self.pos)
        start_i = len(self.idx)
        n_rings = len(rings)
        y_top = rings[0]["y"]
        y_bot = rings[-1]["y"]
        y_span = max(1e-5, abs(y_top - y_bot))
        cols = segs + 1

        for ri, ring in enumerate(rings):
            y = ring["y"]
            rx = ring["rx"]
            rz = ring["rz"]
            cx = ring.get("cx", 0.0)
            cz = ring.get("cz", 0.0)
            zf = ring.get("zf", 1.0)
            zb = ring.get("zb", 1.0)
            sq = ring.get("sq", 0.0)
            v = ((y_top - y) / y_span) * v_repeat
            for j in range(cols):
                theta = -math.pi + (2.0 * math.pi) * (j / segs)
                st = math.sin(theta)
                ct = math.cos(theta)
                # Subtle squircle shaping for realistic chest/shoulders/hands
                if sq > 0.0:
                    p = 1.0 - sq * 0.32
                    st = math.copysign(abs(st) ** p, st)
                    ct = math.copysign(abs(ct) ** p, ct)
                z_scale = zf if ct >= 0.0 else zb
                pleat = 1.0
                if pleat_amp > 0.0 and pleat_freq > 0:
                    t_drop = ri / (n_rings - 1.0)
                    pleat += pleat_amp * t_drop * math.sin(theta * pleat_freq)
                x = cx + st * rx * pleat
                z = cz + ct * rz * z_scale * pleat
                u = (j / segs) * u_repeat
                self.add_vert(x, y, z, st, 0.0, ct, u, v)

        # Outward CCW winding when rings descend in Y and theta runs -pi -> +pi (x=sin, z=cos)
        flip = y_top < y_bot
        for ri in range(n_rings - 1):
            r0 = start_v + ri * cols
            r1 = start_v + (ri + 1) * cols
            for j in range(segs):
                a, b, c, d = r0 + j, r1 + j, r1 + j + 1, r0 + j + 1
                if not flip:
                    self.idx.extend((a, b, c, a, c, d))
                else:
                    self.idx.extend((a, c, b, a, d, c))

        end_side_v = len(self.pos)
        self._accumulate_and_normalize_normals(start_v, end_side_v, start_i)
        # Weld seam normals (j=0 and j=segs) for seamless shading down the back
        for ri in range(n_rings):
            i0 = start_v + ri * cols
            i1 = i0 + segs
            nx = self.nrm[i0][0] + self.nrm[i1][0]
            ny = self.nrm[i0][1] + self.nrm[i1][1]
            nz = self.nrm[i0][2] + self.nrm[i1][2]
            ln = max(1e-8, math.sqrt(nx * nx + ny * ny + nz * nz))
            avg = [nx / ln, ny / ln, nz / ln]
            self.nrm[i0] = avg[:]
            self.nrm[i1] = avg[:]

        if cap_top and (rings[0]["rx"] > 1e-4 or rings[0]["rz"] > 1e-4):
            r = rings[0]
            ny = 1.0 if not flip else -1.0
            ci = self.add_vert(r.get("cx", 0.0), r["y"], r.get("cz", 0.0), 0.0, ny, 0.0, 0.5, 0.0)
            ring_start = start_v
            for j in range(segs):
                v0 = self.pos[ring_start + j]
                v1 = self.pos[ring_start + j + 1]
                k0 = self.add_vert(v0[0], v0[1], v0[2], 0.0, ny, 0.0, 0.5, 0.0)
                k1 = self.add_vert(v1[0], v1[1], v1[2], 0.0, ny, 0.0, 0.5, 0.0)
                if not flip:
                    self.idx.extend((ci, k0, k1))
                else:
                    self.idx.extend((ci, k1, k0))

        if cap_bottom and (rings[-1]["rx"] > 1e-4 or rings[-1]["rz"] > 1e-4):
            r = rings[-1]
            ny = -1.0 if not flip else 1.0
            ci = self.add_vert(r.get("cx", 0.0), r["y"], r.get("cz", 0.0), 0.0, ny, 0.0, 0.5, v_repeat)
            ring_start = start_v + (n_rings - 1) * cols
            for j in range(segs):
                v0 = self.pos[ring_start + j]
                v1 = self.pos[ring_start + j + 1]
                k0 = self.add_vert(v0[0], v0[1], v0[2], 0.0, ny, 0.0, 0.5, v_repeat)
                k1 = self.add_vert(v1[0], v1[1], v1[2], 0.0, ny, 0.0, 0.5, v_repeat)
                if not flip:
                    self.idx.extend((ci, k1, k0))
                else:
                    self.idx.extend((ci, k0, k1))

    def add_sculpted_head(self, cy: float, rx: float, ry: float, rz: float, is_female: bool = False) -> None:
        """
        Smooth sculpted human head (18 rings x 24 segs) with cranium, cheekbones, jaw taper,
        chin, subtle eye-socket recess, and integrated nose bridge + tip facing +Z.
        UVs align exactly with make_face_png (u=0.5 front, v=0 crown, v=1 chin).
        """
        n_rings = 18
        segs = 24
        cols = segs + 1
        start_v = len(self.pos)
        start_i = len(self.idx)

        for ri in range(n_rings + 1):
            v = ri / n_rings  # 0 top, 1 bottom
            phi = v * math.pi  # 0..pi
            sp = math.sin(phi)
            cp = math.cos(phi)
            # Human head profile modulation
            # Taper jaw gracefully below cheekbones (v > 0.56)
            jaw_t = smoothstep(0.56, 0.96, v)
            width_mod = lerp(1.0, 0.66 if is_female else 0.72, jaw_t)
            # Slightly fuller cranium at temples/parietal (v ~ 0.28)
            width_mod += 0.06 * math.exp(-((v - 0.28) / 0.14) ** 2)
            # Slightly narrower forehead temple pinch
            width_mod -= 0.04 * math.exp(-((v - 0.42) / 0.09) ** 2)
            depth_mod = 1.0 + 0.06 * math.exp(-((v - 0.34) / 0.16) ** 2) - 0.10 * jaw_t

            for j in range(cols):
                u = j / segs
                theta = -math.pi + 2.0 * math.pi * u  # 0 = front +Z
                st = math.sin(theta)
                ct = math.cos(theta)
                x = st * sp * rx * width_mod
                y = cy + cp * ry
                z = ct * sp * rz * depth_mod

                # Back of skull slightly rounded/elongated; front face plane slightly flatter & sculpted
                if ct > 0.0:
                    dx = u - 0.5
                    adx = abs(dx)
                    # Subtle brow ridge
                    brow = math.exp(-((adx / 0.11) ** 2 + ((v - 0.455) / 0.032) ** 2))
                    z += brow * (0.0045 if is_female else 0.0075)
                    # Gentle eye socket recess
                    for side in (-1.0, 1.0):
                        sock = math.exp(-(((dx - side * 0.056) / 0.036) ** 2 + ((v - 0.502) / 0.034) ** 2))
                        z -= sock * 0.0068
                        # Subtle cheekbone fullness
                        cheek = math.exp(-(((dx - side * 0.088) / 0.048) ** 2 + ((v - 0.59) / 0.055) ** 2))
                        z += cheek * 0.0072
                        x += side * cheek * 0.0055
                    # Sculpted nose bridge & rounded tip
                    bridge = math.exp(-((adx / 0.017) ** 2 + ((v - 0.565) / 0.058) ** 2))
                    tip = math.exp(-((adx / 0.022) ** 2 + ((v - 0.612) / 0.028) ** 2))
                    z += bridge * 0.0145 + tip * 0.0135
                    # Subtle protruding upper/lower lips & sculpted chin
                    lips = math.exp(-((adx / 0.040) ** 2 + ((v - 0.722) / 0.026) ** 2))
                    chin = math.exp(-((adx / 0.052) ** 2 + ((v - 0.855) / 0.052) ** 2))
                    z += lips * 0.0058 + chin * (0.010 if is_female else 0.0135)
                    # Jaw angle definition
                    if not is_female:
                        j_ang = math.exp(-(((adx - 0.145) / 0.04) ** 2 + ((v - 0.77) / 0.06) ** 2))
                        x += math.copysign(j_ang * 0.006, dx)
                else:
                    # Slight occiput (back skull) rounding
                    occ = math.exp(-((v - 0.38) / 0.22) ** 2) * (-ct)
                    z -= occ * 0.008

                self.add_vert(x, y, z, st * sp, cp, ct * sp, u, v)

        for ri in range(n_rings):
            r0 = start_v + ri * cols
            r1 = start_v + (ri + 1) * cols
            for j in range(segs):
                a, b, c, d = r0 + j, r1 + j, r1 + j + 1, r0 + j + 1
                self.idx.extend((a, b, c, a, c, d))

        end_v = len(self.pos)
        self._accumulate_and_normalize_normals(start_v, end_v, start_i)
        # Weld seam & poles
        for ri in range(n_rings + 1):
            i0 = start_v + ri * cols
            i1 = i0 + segs
            nx = self.nrm[i0][0] + self.nrm[i1][0]
            ny = self.nrm[i0][1] + self.nrm[i1][1]
            nz = self.nrm[i0][2] + self.nrm[i1][2]
            ln = max(1e-8, math.sqrt(nx * nx + ny * ny + nz * nz))
            avg = [nx / ln, ny / ln, nz / ln]
            self.nrm[i0] = avg[:]
            self.nrm[i1] = avg[:]
        for j in range(cols):
            self.nrm[start_v + j] = [0.0, 1.0, 0.0]
            self.nrm[start_v + n_rings * cols + j] = [0.0, -1.0, 0.0]

    def add_ellipsoid(self, cx: float, cy: float, cz: float, rx: float, ry: float, rz: float,
                      rings: int = 8, segs: int = 12, yaw: float = 0.0, tilt_x: float = 0.0,
                      u_repeat: float = 1.0, v_repeat: float = 1.0) -> None:
        cols = segs + 1
        start_v = len(self.pos)
        cyw, syw = math.cos(yaw), math.sin(yaw)
        ctx, stx = math.cos(tilt_x), math.sin(tilt_x)
        for ri in range(rings + 1):
            v = ri / rings
            phi = v * math.pi
            sp, cp = math.sin(phi), math.cos(phi)
            for j in range(cols):
                u = j / segs
                th = -math.pi + 2.0 * math.pi * u
                st, ct = math.sin(th), math.cos(th)
                lx, ly, lz = st * sp * rx, cp * ry, ct * sp * rz
                nx, ny, nz = st * sp / max(1e-4, rx), cp / max(1e-4, ry), ct * sp / max(1e-4, rz)
                ln = max(1e-8, math.sqrt(nx * nx + ny * ny + nz * nz))
                nx, ny, nz = nx / ln, ny / ln, nz / ln
                # Tilt X
                ly2, lz2 = ly * ctx - lz * stx, ly * stx + lz * ctx
                ny2, nz2 = ny * ctx - nz * stx, ny * stx + nz * ctx
                # Yaw Y
                lx3, lz3 = lx * cyw + lz2 * syw, -lx * syw + lz2 * cyw
                nx3, nz3 = nx * cyw + nz2 * syw, -nx * syw + nz2 * cyw
                self.add_vert(cx + lx3, cy + ly2, cz + lz3, nx3, ny2, nz3, u * u_repeat, v * v_repeat)
        for ri in range(rings):
            r0 = start_v + ri * cols
            r1 = start_v + (ri + 1) * cols
            for j in range(segs):
                a, b, c, d = r0 + j, r1 + j, r1 + j + 1, r0 + j + 1
                self.idx.extend((a, b, c, a, c, d))

    def add_hair_cap(self, cy: float, rx: float, ry: float, rz: float,
                     *, style: str = "modern", is_female: bool = False) -> None:
        """Sculpted partial-sphere hair cap with textured crown & front sweep (keeps face clear)."""
        n_rings = 10
        segs = 20
        cols = segs + 1
        start_v = len(self.pos)
        start_i = len(self.idx)
        for ri in range(n_rings + 1):
            t = ri / n_rings
            for j in range(cols):
                u = j / segs
                th = -math.pi + 2.0 * math.pi * u
                ct = math.cos(th)  # +1 front, -1 back
                st = math.sin(th)
                # Hairline drops low in back, higher on forehead (+Z)
                front_w = clamp((ct + 0.18) / 1.18)
                max_v = lerp(0.70 if not is_female else 0.78, 0.30 if style != "modern" else 0.33, front_w ** 1.25)
                if style == "modern" and ct > 0.3:
                    # Slight stylish side-part wave on front forehead
                    max_v -= 0.028 * math.sin((st + 0.35) * 2.4) * front_w
                v = t * max_v
                phi = v * math.pi
                sp, cp = math.sin(phi), math.cos(phi)
                # Subtle organic volume puff on top
                puff = 1.0 + (0.095 if style == "modern" else 0.06) * (1.0 - t * 0.55)
                if style == "modern":
                    puff += 0.045 * clamp(cp) * (0.5 + 0.5 * st)
                wave = 1.0 + 0.014 * math.sin(th * 9.0 + t * 4.0)
                x = st * sp * (rx * 1.055) * puff * wave
                y = cy + cp * (ry * 1.05) * puff
                z = ct * sp * (rz * 1.06) * puff * wave - 0.008 * (1.0 - front_w)
                self.add_vert(x, y, z, st * sp, cp, ct * sp, u * 2.0, t * 1.5)
        for ri in range(n_rings):
            r0 = start_v + ri * cols
            r1 = start_v + (ri + 1) * cols
            for j in range(segs):
                a, b, c, d = r0 + j, r1 + j, r1 + j + 1, r0 + j + 1
                self.idx.extend((a, b, c, a, c, d))
        self._accumulate_and_normalize_normals(start_v, len(self.pos), start_i)


class SelfContainedGlb:
    """Minimal spec-compliant glTF 2.0 (.glb) writer with embedded PNG bufferViews."""

    def __init__(self):
        self.embedded_images: list[tuple[bytes, str, bool]] = []  # (bytes, mime, clamp)
        self.external_images: list[tuple[str, str, bool]] = []    # (uri, mime, clamp)
        self.tex_entries: list[tuple[str, int, bool]] = []        # ("emb"|"ext", idx, clamp)
        self.materials: list[dict] = []
        self.nodes: list[dict] = []

    def add_embedded_png(self, png_bytes: bytes, clamp_edge: bool = False) -> int:
        ei = len(self.embedded_images)
        self.embedded_images.append((png_bytes, "image/png", clamp_edge))
        ti = len(self.tex_entries)
        self.tex_entries.append(("emb", ei, clamp_edge))
        return ti

    def add_external_tex(self, uri: str, clamp_edge: bool = False) -> int:
        mime = "image/jpeg" if uri.endswith(".jpg") else "image/png"
        ei = len(self.external_images)
        self.external_images.append((uri, mime, clamp_edge))
        ti = len(self.tex_entries)
        self.tex_entries.append(("ext", ei, clamp_edge))
        return ti

    def mat(
        self,
        name: str,
        color=(1.0, 1.0, 1.0, 1.0),
        metallic: float = 0.0,
        roughness: float = 0.85,
        base_tex: int | None = None,
        normal_tex: int | None = None,
        normal_scale: float = 0.45,
        double_sided: bool = False,
    ) -> int:
        pbr: dict = {
            "baseColorFactor": [float(c) for c in color],
            "metallicFactor": float(metallic),
            "roughnessFactor": float(roughness),
        }
        if base_tex is not None:
            pbr["baseColorTexture"] = {"index": base_tex}
        m: dict = {"name": name, "pbrMetallicRoughness": pbr}
        if normal_tex is not None:
            m["normalTexture"] = {"index": normal_tex, "scale": float(normal_scale)}
        if double_sided:
            m["doubleSided"] = True
        idx = len(self.materials)
        self.materials.append(m)
        return idx

    def add_node(self, name: str, translation=(0.0, 0.0, 0.0), parent: int | None = None) -> int:
        idx = len(self.nodes)
        self.nodes.append({
            "name": name,
            "translation": [float(t) for t in translation],
            "children": [],
            "parent": parent,
            "prims": {},
        })
        if parent is not None:
            self.nodes[parent]["children"].append(idx)
        return idx

    def prim(self, node_idx: int, mat_idx: int) -> SmoothPrim:
        prims = self.nodes[node_idx]["prims"]
        if mat_idx not in prims:
            prims[mat_idx] = SmoothPrim(mat_idx)
        return prims[mat_idx]

    def export(self, out_path: str) -> tuple[int, int]:
        os.makedirs(os.path.dirname(out_path), exist_ok=True)
        bin_data = bytearray()
        buffer_views = []
        accessors = []
        meshes = []
        gltf_nodes = []
        root_nodes = []
        total_tris = 0

        def append_buf(data: bytes, target: int | None = None) -> int:
            while len(bin_data) % 4 != 0:
                bin_data.append(0)
            off = len(bin_data)
            bin_data.extend(data)
            bv: dict = {"buffer": 0, "byteOffset": off, "byteLength": len(data)}
            if target is not None:
                bv["target"] = target
            buffer_views.append(bv)
            return len(buffer_views) - 1

        # Images & textures
        images = []
        emb_img_map = {}
        for ei, (png_b, mime, _) in enumerate(self.embedded_images):
            bv_i = append_buf(png_b)
            emb_img_map[ei] = len(images)
            images.append({"bufferView": bv_i, "mimeType": mime})
        ext_img_map = {}
        for ei, (uri, mime, _) in enumerate(self.external_images):
            ext_img_map[ei] = len(images)
            images.append({"uri": uri, "mimeType": mime})

        textures = []
        for kind, ei, clamp_edge in self.tex_entries:
            src_i = emb_img_map[ei] if kind == "emb" else ext_img_map[ei]
            textures.append({"sampler": 1 if clamp_edge else 0, "source": src_i})

        samplers = [
            {"magFilter": 9729, "minFilter": 9987, "wrapS": 10497, "wrapT": 10497},  # REPEAT
            {"magFilter": 9729, "minFilter": 9987, "wrapS": 33071, "wrapT": 33071},  # CLAMP_TO_EDGE
        ]

        for ni, node in enumerate(self.nodes):
            gn: dict = {"name": node["name"]}
            tx, ty, tz = node["translation"]
            if abs(tx) > 1e-6 or abs(ty) > 1e-6 or abs(tz) > 1e-6:
                gn["translation"] = [tx, ty, tz]
            if node["children"]:
                gn["children"] = list(node["children"])
            if node["prims"]:
                g_prims = []
                for mat_idx, p in node["prims"].items():
                    if not p.idx:
                        continue
                    vcount = len(p.pos)
                    min_p = [min(v[k] for v in p.pos) for k in range(3)]
                    max_p = [max(v[k] for v in p.pos) for k in range(3)]
                    pos_b = struct.pack(f"<{vcount * 3}f", *(c for v in p.pos for c in v))
                    nrm_b = struct.pack(f"<{vcount * 3}f", *(c for v in p.nrm for c in v))
                    uv_b = struct.pack(f"<{vcount * 2}f", *(c for v in p.uv for c in v))
                    bv_pos = append_buf(pos_b, 34962)
                    bv_nrm = append_buf(nrm_b, 34962)
                    bv_uv = append_buf(uv_b, 34962)
                    acc_pos = len(accessors)
                    accessors.append({"bufferView": bv_pos, "componentType": 5126, "count": vcount, "type": "VEC3", "min": min_p, "max": max_p})
                    acc_nrm = len(accessors)
                    accessors.append({"bufferView": bv_nrm, "componentType": 5126, "count": vcount, "type": "VEC3"})
                    acc_uv = len(accessors)
                    accessors.append({"bufferView": bv_uv, "componentType": 5126, "count": vcount, "type": "VEC2"})

                    icount = len(p.idx)
                    if vcount < 65536:
                        idx_b = struct.pack(f"<{icount}H", *p.idx)
                        comp_t = 5123
                    else:
                        idx_b = struct.pack(f"<{icount}I", *p.idx)
                        comp_t = 5125
                    bv_idx = append_buf(idx_b, 34963)
                    acc_idx = len(accessors)
                    accessors.append({"bufferView": bv_idx, "componentType": comp_t, "count": icount, "type": "SCALAR"})

                    g_prims.append({
                        "attributes": {"POSITION": acc_pos, "NORMAL": acc_nrm, "TEXCOORD_0": acc_uv},
                        "indices": acc_idx,
                        "material": mat_idx,
                    })
                    total_tris += icount // 3
                if g_prims:
                    gn["mesh"] = len(meshes)
                    meshes.append({"name": f"{node['name']}_mesh", "primitives": g_prims})
            gltf_nodes.append(gn)
            if node["parent"] is None:
                root_nodes.append(ni)

        while len(bin_data) % 4 != 0:
            bin_data.append(0)

        gltf = {
            "asset": {"version": "2.0", "generator": "AmarGram-M6-CharacterGen"},
            "scene": 0,
            "scenes": [{"nodes": root_nodes}],
            "nodes": gltf_nodes,
            "meshes": meshes,
            "materials": self.materials,
            "textures": textures,
            "images": images,
            "samplers": samplers,
            "accessors": accessors,
            "bufferViews": buffer_views,
            "buffers": [{"byteLength": len(bin_data)}],
        }
        jbytes = json.dumps(gltf, separators=(",", ":")).encode("utf-8")
        while len(jbytes) % 4 != 0:
            jbytes += b" "

        total_len = 12 + 8 + len(jbytes) + 8 + len(bin_data)
        with open(out_path, "wb") as f:
            f.write(struct.pack("<III", 0x46546C67, 2, total_len))
            f.write(struct.pack("<II", len(jbytes), 0x4E4F534A))
            f.write(jbytes)
            f.write(struct.pack("<II", len(bin_data), 0x004E4942))
            f.write(bin_data)
        return total_tris, total_len


def _add_arm_rig(g: SelfContainedGlb, arm_node: int, fore_node: int, side: float,
                 m_sleeve: int, m_skin: int, s: float, *, slim: float = 1.0,
                 short_sleeve: bool = False, rolled_cuff: bool = True) -> None:
    """Adds smooth tapered shoulder, upper arm, sleeve, elbow, forearm, and sculpted hand/thumb."""
    # Shoulder cap deltoid
    g.prim(arm_node, m_sleeve).add_ellipsoid(0.0, -0.015 * s, 0.0, 0.062 * slim * s, 0.060 * s, 0.058 * slim * s, rings=7, segs=12)
    sleeve_end = -0.175 * s if short_sleeve else -0.245 * s
    g.prim(arm_node, m_sleeve).add_loft([
        {"y": 0.005 * s, "rx": 0.056 * slim * s, "rz": 0.054 * slim * s},
        {"y": -0.08 * s, "rx": 0.054 * slim * s, "rz": 0.052 * slim * s},
        {"y": sleeve_end, "rx": (0.048 if rolled_cuff else 0.046) * slim * s, "rz": (0.046 if rolled_cuff else 0.044) * slim * s},
    ], segs=12, u_repeat=1.5, v_repeat=1.2)
    if rolled_cuff:
        g.prim(arm_node, m_sleeve).add_loft([
            {"y": sleeve_end + 0.025 * s, "rx": 0.052 * slim * s, "rz": 0.050 * slim * s},
            {"y": sleeve_end - 0.006 * s, "rx": 0.051 * slim * s, "rz": 0.049 * slim * s},
        ], segs=12, u_repeat=1.5, v_repeat=0.4)
    # Bare lower bicep down to elbow
    g.prim(arm_node, m_skin).add_loft([
        {"y": sleeve_end + 0.01 * s, "rx": 0.043 * slim * s, "rz": 0.041 * slim * s},
        {"y": -0.285 * s, "rx": 0.040 * slim * s, "rz": 0.039 * slim * s},
    ], segs=12, cap_bottom=True)

    # Elbow & forearm (parented to fore_node at y=-0.285*s)
    g.prim(fore_node, m_skin).add_ellipsoid(0.0, 0.0, 0.0, 0.040 * slim * s, 0.038 * s, 0.039 * slim * s, rings=6, segs=10)
    g.prim(fore_node, m_skin).add_loft([
        {"y": 0.0, "rx": 0.040 * slim * s, "rz": 0.039 * slim * s},
        {"y": -0.075 * s, "rx": 0.041 * slim * s, "rz": 0.039 * slim * s},
        {"y": -0.175 * s, "rx": 0.033 * slim * s, "rz": 0.031 * slim * s},
        {"y": -0.255 * s, "rx": 0.028 * slim * s, "rz": 0.024 * slim * s},
    ], segs=12)
    # Sculpted palm + tapered finger block + thumb (facing slightly inward)
    g.prim(fore_node, m_skin).add_loft([
        {"y": -0.250 * s, "rx": 0.024 * slim * s, "rz": 0.030 * slim * s, "sq": 0.45},
        {"y": -0.305 * s, "rx": 0.019 * slim * s, "rz": 0.039 * slim * s, "sq": 0.55},
        {"y": -0.355 * s, "rx": 0.015 * slim * s, "rz": 0.034 * slim * s, "cz": 0.004 * s, "sq": 0.45},
        {"y": -0.392 * s, "rx": 0.010 * slim * s, "rz": 0.021 * slim * s, "cz": 0.008 * s},
    ], segs=10)
    g.prim(fore_node, m_skin).add_ellipsoid(
        -side * 0.014 * slim * s, -0.308 * s, 0.034 * slim * s,
        0.010 * slim * s, 0.028 * s, 0.011 * slim * s,
        rings=5, segs=8, tilt_x=0.42,
    )


def _add_sandal_foot(g: SelfContainedGlb, shin_node: int, m_skin: int, m_sandal: int, s: float, slim: float = 1.0) -> None:
    """Adds sculpted foot + sole + leather cross-strap sandal bottoming cleanly at y=-0.46*s."""
    # Foot bridge (ankle at -0.405*s, bottom at -0.445*s)
    g.prim(shin_node, m_skin).add_loft([
        {"y": -0.395 * s, "rx": 0.036 * slim * s, "rz": 0.044 * s, "cz": 0.008 * s},
        {"y": -0.422 * s, "rx": 0.042 * slim * s, "rz": 0.082 * s, "cz": 0.040 * s, "zf": 1.15, "sq": 0.35},
        {"y": -0.444 * s, "rx": 0.043 * slim * s, "rz": 0.102 * s, "cz": 0.052 * s, "zf": 1.12, "sq": 0.40},
    ], segs=12)
    # Sandal sole (bottom strictly y=-0.460*s)
    g.prim(shin_node, m_sandal).add_loft([
        {"y": -0.442 * s, "rx": 0.048 * slim * s, "rz": 0.114 * s, "cz": 0.054 * s, "zf": 1.12, "sq": 0.42},
        {"y": -0.460 * s, "rx": 0.049 * slim * s, "rz": 0.116 * s, "cz": 0.054 * s, "zf": 1.12, "sq": 0.42},
    ], segs=12)
    # Cross strap
    g.prim(shin_node, m_sandal).add_ellipsoid(
        0.0, -0.418 * s, 0.072 * s,
        0.046 * slim * s, 0.015 * s, 0.022 * s,
        rings=5, segs=10,
    )


def build_male_villager(
    filename: str,
    root_name: str,
    *,
    skin: tuple[float, float, float],
    hair: tuple[float, float, float],
    shirt: tuple[float, float, float],
    lower_c1: tuple[float, float, float],
    lower_c2: tuple[float, float, float],
    lower_acc: tuple[float, float, float],
    is_trousers: bool = False,
    gamcha_side: float = 0.0,  # -1 left shoulder, +1 right shoulder, 0 none
    gamcha_c1=(0.68, 0.14, 0.12),
    gamcha_c2=(0.90, 0.84, 0.74),
    has_tupi: bool = False,
    has_mathal: bool = False,
    has_beard: bool = False,
    has_mustache: bool = False,
    has_stubble: bool = False,
    has_elder_lines: bool = False,
    hair_style: str = "classic",
    height_scale: float = 1.0,
    seed: int = 1,
) -> tuple[int, int]:
    s = height_scale
    g = SelfContainedGlb()

    t_fab_n = g.add_embedded_png(FABRIC_NORMAL_PNG, clamp_edge=False)
    t_face = g.add_embedded_png(
        make_face_png(skin, hair, has_mustache=has_mustache, has_beard_stubble=has_stubble or has_beard,
                      has_elder_lines=has_elder_lines, seed=seed),
        clamp_edge=True,
    )
    t_hair = g.add_embedded_png(make_hair_png(hair, seed=seed + 5))
    t_shirt = g.add_embedded_png(make_cotton_png(shirt, seed=seed + 11))
    if is_trousers:
        t_lower = g.add_embedded_png(make_cotton_png(lower_c1, seed=seed + 19, slub=0.06))
    else:
        t_lower = g.add_embedded_png(make_plaid_png(lower_c1, lower_c2, lower_acc, period=32, seed=seed + 19))
    t_gamcha = g.add_embedded_png(make_plaid_png(gamcha_c1, gamcha_c2, (0.20, 0.08, 0.07), period=24, seed=seed + 29))

    m_face = g.mat("face_skin", roughness=0.58, base_tex=t_face)
    m_skin = g.mat("skin", color=(*skin, 1.0), roughness=0.60)
    m_hair = g.mat("hair", roughness=0.62, base_tex=t_hair, double_sided=True)
    m_shirt = g.mat("panjabi", roughness=0.84, base_tex=t_shirt, normal_tex=t_fab_n, normal_scale=0.35)
    m_placket = g.mat("placket", color=(shirt[0] * 0.86, shirt[1] * 0.85, shirt[2] * 0.84, 1.0), roughness=0.82)
    m_button = g.mat("button", color=(0.24, 0.19, 0.15, 1.0), roughness=0.38, metallic=0.10)
    m_lower = g.mat("lower_wear", roughness=0.86, base_tex=t_lower, normal_tex=t_fab_n, normal_scale=0.38)
    m_sandal = g.mat("sandal", color=(0.24, 0.17, 0.12, 1.0), roughness=0.68)
    m_gamcha = g.mat("gamcha", roughness=0.88, base_tex=t_gamcha, normal_tex=t_fab_n, normal_scale=0.40)

    root = g.add_node(root_name)
    pelvis = g.add_node("pelvis", (0.0, 0.91 * s, 0.0), parent=root)
    torso = g.add_node("torso", (0.0, 0.06 * s, 0.0), parent=pelvis)
    neck = g.add_node("neck", (0.0, 0.51 * s, 0.0), parent=torso)
    head = g.add_node("head", (0.0, 0.09 * s, 0.0), parent=neck)
    arm_l = g.add_node("arm_left", (-0.215 * s, 0.445 * s, 0.0), parent=torso)
    fore_l = g.add_node("forearm_left", (0.0, -0.285 * s, 0.0), parent=arm_l)
    arm_r = g.add_node("arm_right", (0.215 * s, 0.445 * s, 0.0), parent=torso)
    fore_r = g.add_node("forearm_right", (0.0, -0.285 * s, 0.0), parent=arm_r)
    leg_l = g.add_node("leg_left", (-0.096 * s, -0.02 * s, 0.0), parent=pelvis)
    shin_l = g.add_node("shin_left", (0.0, -0.43 * s, 0.0), parent=leg_l)
    leg_r = g.add_node("leg_right", (0.096 * s, -0.02 * s, 0.0), parent=pelvis)
    shin_r = g.add_node("shin_right", (0.0, -0.43 * s, 0.0), parent=leg_r)

    # Smooth contoured pelvis / hips
    g.prim(pelvis, m_lower).add_loft([
        {"y": 0.075 * s, "rx": 0.168 * s, "rz": 0.112 * s, "sq": 0.25},
        {"y": 0.005 * s, "rx": 0.180 * s, "rz": 0.122 * s, "zf": 1.02, "zb": 1.08, "sq": 0.22},
        {"y": -0.085 * s, "rx": 0.172 * s, "rz": 0.118 * s, "sq": 0.18},
    ], segs=16, u_repeat=2.0, v_repeat=0.8)

    # Athletic contoured male torso (broad shoulders, defined chest, tapered waist, flowing panjabi hem)
    hem_y = -0.185 * s if not is_trousers else -0.145 * s
    g.prim(torso, m_shirt).add_loft([
        {"y": 0.505 * s, "rx": 0.088 * s, "rz": 0.072 * s, "sq": 0.10},
        {"y": 0.472 * s, "rx": 0.202 * s, "rz": 0.108 * s, "zf": 1.08, "sq": 0.32},
        {"y": 0.375 * s, "rx": 0.206 * s, "rz": 0.126 * s, "zf": 1.15, "zb": 1.02, "sq": 0.34},
        {"y": 0.245 * s, "rx": 0.176 * s, "rz": 0.112 * s, "zf": 1.06, "sq": 0.24},
        {"y": 0.095 * s, "rx": 0.168 * s, "rz": 0.108 * s, "sq": 0.20},
        {"y": -0.015 * s, "rx": 0.184 * s, "rz": 0.124 * s, "sq": 0.20},
        {"y": hem_y, "rx": 0.194 * s, "rz": 0.132 * s, "sq": 0.16},
    ], segs=18, u_repeat=2.2, v_repeat=2.0, pleat_amp=0.018, pleat_freq=8)

    # Mandarin collar & front placket with subtle buttons
    g.prim(torso, m_placket).add_loft([
        {"y": 0.538 * s, "rx": 0.074 * s, "rz": 0.068 * s, "cz": 0.004 * s},
        {"y": 0.492 * s, "rx": 0.084 * s, "rz": 0.078 * s, "cz": 0.006 * s},
    ], segs=14, cap_top=True)
    g.prim(torso, m_placket).add_ellipsoid(0.0, 0.375 * s, 0.136 * s, 0.020 * s, 0.105 * s, 0.008 * s, rings=6, segs=8)
    for bi in range(4):
        by = (0.445 - bi * 0.044) * s
        g.prim(torso, m_button).add_ellipsoid(0.0, by, 0.142 * s, 0.0055 * s, 0.0055 * s, 0.004 * s, rings=4, segs=6)

    # Draped folded rural gamcha scarf hugging shoulder
    if abs(gamcha_side) > 0.1:
        gx = gamcha_side * 0.118 * s
        # Shoulder arch
        g.prim(torso, m_gamcha).add_ellipsoid(gx, 0.478 * s, 0.005 * s, 0.046 * s, 0.036 * s, 0.108 * s, rings=7, segs=12, u_repeat=1.5, v_repeat=1.0)
        # Front drape
        g.prim(torso, m_gamcha).add_loft([
            {"y": 0.468 * s, "rx": 0.042 * s, "rz": 0.016 * s, "cx": gx, "cz": 0.106 * s, "sq": 0.4},
            {"y": 0.355 * s, "rx": 0.045 * s, "rz": 0.016 * s, "cx": gx * 0.96, "cz": 0.146 * s, "sq": 0.4},
            {"y": 0.215 * s, "rx": 0.048 * s, "rz": 0.015 * s, "cx": gx * 0.94, "cz": 0.132 * s, "sq": 0.4},
            {"y": 0.095 * s, "rx": 0.044 * s, "rz": 0.013 * s, "cx": gx * 0.98, "cz": 0.124 * s, "sq": 0.4},
        ], segs=10, u_repeat=0.8, v_repeat=2.2)
        # Back drape
        g.prim(torso, m_gamcha).add_loft([
            {"y": 0.465 * s, "rx": 0.042 * s, "rz": 0.016 * s, "cx": gx, "cz": -0.098 * s, "sq": 0.4},
            {"y": 0.340 * s, "rx": 0.045 * s, "rz": 0.015 * s, "cx": gx * 0.97, "cz": -0.128 * s, "sq": 0.4},
            {"y": 0.175 * s, "rx": 0.044 * s, "rz": 0.014 * s, "cx": gx * 0.98, "cz": -0.118 * s, "sq": 0.4},
        ], segs=10, u_repeat=0.8, v_repeat=1.8)

    # Tapered neck with sternocleidomastoid fullness
    g.prim(neck, m_skin).add_loft([
        {"y": 0.105 * s, "rx": 0.056 * s, "rz": 0.054 * s},
        {"y": 0.045 * s, "rx": 0.054 * s, "rz": 0.052 * s},
        {"y": -0.018 * s, "rx": 0.068 * s, "rz": 0.064 * s},
    ], segs=14)

    # Sculpted head + painted face + ears + hair
    h_cy = 0.040 * s
    h_rx, h_ry, h_rz = 0.090 * s, 0.112 * s, 0.102 * s
    g.prim(head, m_face).add_sculpted_head(h_cy, h_rx, h_ry, h_rz, is_female=False)
    for side in (-1.0, 1.0):
        g.prim(head, m_skin).add_ellipsoid(
            side * (h_rx * 0.96), h_cy - 0.008 * s, -0.006 * s,
            0.013 * s, 0.030 * s, 0.019 * s,
            rings=6, segs=8, yaw=-side * 0.25,
        )
    g.prim(head, m_hair).add_hair_cap(h_cy, h_rx, h_ry, h_rz, style=hair_style, is_female=False)
    if hair_style == "modern":
        # Subtle swept-back stylized front crest (original, clean, heroic silhouette)
        g.prim(head, m_hair).add_ellipsoid(
            0.010 * s, h_cy + 0.102 * s, 0.042 * s,
            0.068 * s, 0.026 * s, 0.058 * s,
            rings=6, segs=10, tilt_x=-0.38, yaw=0.14,
        )

    if has_beard:
        g.prim(head, m_hair).add_loft([
            {"y": h_cy - 0.032 * s, "rx": 0.072 * s, "rz": 0.056 * s, "cz": 0.044 * s},
            {"y": h_cy - 0.078 * s, "rx": 0.066 * s, "rz": 0.052 * s, "cz": 0.054 * s},
            {"y": h_cy - 0.118 * s, "rx": 0.046 * s, "rz": 0.038 * s, "cz": 0.056 * s},
            {"y": h_cy - 0.140 * s, "rx": 0.020 * s, "rz": 0.018 * s, "cz": 0.052 * s},
        ], segs=12, u_repeat=1.5, v_repeat=1.2)

    if has_tupi:
        t_tupi = g.add_embedded_png(make_cotton_png((0.92, 0.91, 0.87), seed=seed + 53, slub=0.05))
        m_tupi = g.mat("tupi", roughness=0.82, base_tex=t_tupi, normal_tex=t_fab_n, normal_scale=0.45)
        g.prim(head, m_tupi).add_loft([
            {"y": h_cy + 0.148 * s, "rx": 0.076 * s, "rz": 0.082 * s},
            {"y": h_cy + 0.128 * s, "rx": 0.098 * s, "rz": 0.106 * s},
            {"y": h_cy + 0.066 * s, "rx": 0.100 * s, "rz": 0.108 * s},
        ], segs=16, u_repeat=2.0, v_repeat=0.8)

    if has_mathal:
        t_straw = g.add_external_tex("tex_straw_albedo.png")
        m_straw = g.mat("mathal_straw", color=(0.98, 0.94, 0.84, 1.0), roughness=0.90, base_tex=t_straw, double_sided=True)
        m_rim = g.mat("mathal_rim", color=(0.36, 0.24, 0.14, 1.0), roughness=0.88)
        g.prim(head, m_straw).add_loft([
            {"y": h_cy + 0.255 * s, "rx": 0.018 * s, "rz": 0.018 * s},
            {"y": h_cy + 0.195 * s, "rx": 0.115 * s, "rz": 0.120 * s},
            {"y": h_cy + 0.120 * s, "rx": 0.235 * s, "rz": 0.242 * s},
            {"y": h_cy + 0.072 * s, "rx": 0.305 * s, "rz": 0.312 * s},
        ], segs=18, cap_bottom=True, u_repeat=3.0, v_repeat=1.5)
        g.prim(head, m_rim).add_loft([
            {"y": h_cy + 0.095 * s, "rx": 0.112 * s, "rz": 0.118 * s},
            {"y": h_cy + 0.065 * s, "rx": 0.114 * s, "rz": 0.120 * s},
        ], segs=16)

    # Arms
    _add_arm_rig(g, arm_l, fore_l, -1.0, m_shirt, m_skin, s, rolled_cuff=True)
    _add_arm_rig(g, arm_r, fore_r, +1.0, m_shirt, m_skin, s, rolled_cuff=True)

    # Smooth articulated legs (thigh -> knee -> shin/calf -> ankle -> sandal)
    for leg_n, shin_n in ((leg_l, shin_l), (leg_r, shin_r)):
        g.prim(leg_n, m_lower).add_ellipsoid(0.0, 0.0, 0.0, 0.082 * s, 0.075 * s, 0.084 * s, rings=6, segs=12)
        if is_trousers:
            g.prim(leg_n, m_lower).add_loft([
                {"y": 0.0, "rx": 0.084 * s, "rz": 0.088 * s},
                {"y": -0.18 * s, "rx": 0.078 * s, "rz": 0.082 * s},
                {"y": -0.34 * s, "rx": 0.068 * s, "rz": 0.070 * s},
                {"y": -0.435 * s, "rx": 0.062 * s, "rz": 0.064 * s},
            ], segs=14, u_repeat=1.5, v_repeat=2.0)
            g.prim(shin_n, m_lower).add_ellipsoid(0.0, 0.0, 0.0, 0.062 * s, 0.056 * s, 0.064 * s, rings=6, segs=10)
            g.prim(shin_n, m_lower).add_loft([
                {"y": 0.0, "rx": 0.062 * s, "rz": 0.064 * s},
                {"y": -0.12 * s, "rx": 0.064 * s, "rz": 0.068 * s, "cz": -0.004 * s},
                {"y": -0.28 * s, "rx": 0.052 * s, "rz": 0.054 * s},
                {"y": -0.375 * s, "rx": 0.048 * s, "rz": 0.050 * s},
            ], segs=14, u_repeat=1.4, v_repeat=1.8)
            g.prim(shin_n, m_skin).add_loft([
                {"y": -0.365 * s, "rx": 0.040 * s, "rz": 0.042 * s},
                {"y": -0.415 * s, "rx": 0.036 * s, "rz": 0.040 * s},
            ], segs=10)
        else:
            # Relaxed draped checkered lungi around each articulated leg (moves cleanly without clipping)
            g.prim(leg_n, m_lower).add_loft([
                {"y": 0.0, "rx": 0.092 * s, "rz": 0.098 * s},
                {"y": -0.19 * s, "rx": 0.088 * s, "rz": 0.094 * s},
                {"y": -0.435 * s, "rx": 0.082 * s, "rz": 0.088 * s},
            ], segs=14, u_repeat=1.6, v_repeat=2.0, pleat_amp=0.025, pleat_freq=6)
            g.prim(shin_n, m_lower).add_ellipsoid(0.0, 0.0, 0.0, 0.080 * s, 0.068 * s, 0.084 * s, rings=6, segs=10)
            g.prim(shin_n, m_lower).add_loft([
                {"y": 0.0, "rx": 0.082 * s, "rz": 0.088 * s},
                {"y": -0.20 * s, "rx": 0.078 * s, "rz": 0.082 * s},
                {"y": -0.325 * s, "rx": 0.074 * s, "rz": 0.078 * s},
            ], segs=14, u_repeat=1.6, v_repeat=1.6, pleat_amp=0.022, pleat_freq=6)
            g.prim(shin_n, m_skin).add_loft([
                {"y": -0.310 * s, "rx": 0.044 * s, "rz": 0.046 * s},
                {"y": -0.415 * s, "rx": 0.036 * s, "rz": 0.040 * s},
            ], segs=10)
        _add_sandal_foot(g, shin_n, m_skin, m_sandal, s)

    return g.export(os.path.join(CHAR_DIR, filename))


def build_female_villager(filename: str) -> tuple[int, int]:
    """Amina Khala (1.61m) — warm terracotta tant saree with golden zari border, khopa bun & crimson tip."""
    s = 0.936  # 1.72 * 0.936 = 1.61m
    skin = (0.58, 0.40, 0.29)
    hair = (0.07, 0.06, 0.06)
    saree_c = (0.72, 0.24, 0.16)
    gold_c = (0.86, 0.65, 0.20)
    blouse_c = (0.82, 0.62, 0.24)

    g = SelfContainedGlb()
    t_fab_n = g.add_embedded_png(FABRIC_NORMAL_PNG)
    t_face = g.add_embedded_png(make_face_png(skin, hair, is_female=True, has_bindi=True, seed=71), clamp_edge=True)
    t_hair = g.add_embedded_png(make_hair_png(hair, seed=73))
    t_saree = g.add_embedded_png(make_saree_png(saree_c, gold_c))
    t_blouse = g.add_embedded_png(make_cotton_png(blouse_c, seed=79, slub=0.035))

    m_face = g.mat("face_skin", roughness=0.56, base_tex=t_face)
    m_skin = g.mat("skin", color=(*skin, 1.0), roughness=0.58)
    m_hair = g.mat("hair", roughness=0.56, base_tex=t_hair, double_sided=True)
    m_saree = g.mat("npc_saree", roughness=0.78, base_tex=t_saree, normal_tex=t_fab_n, normal_scale=0.32)
    m_border = g.mat("npc_saree_border", color=(*gold_c, 1.0), metallic=0.22, roughness=0.46)
    m_blouse = g.mat("npc_blouse", roughness=0.80, base_tex=t_blouse, normal_tex=t_fab_n, normal_scale=0.30)
    m_sandal = g.mat("sandal", color=(0.28, 0.19, 0.14, 1.0), roughness=0.66)

    root = g.add_node("npc_root")
    pelvis = g.add_node("pelvis", (0.0, 0.91 * s, 0.0), parent=root)
    torso = g.add_node("torso", (0.0, 0.06 * s, 0.0), parent=pelvis)
    neck = g.add_node("neck", (0.0, 0.50 * s, 0.0), parent=torso)
    head = g.add_node("head", (0.0, 0.085 * s, 0.0), parent=neck)
    arm_l = g.add_node("arm_left", (-0.188 * s, 0.43 * s, 0.0), parent=torso)
    fore_l = g.add_node("forearm_left", (0.0, -0.285 * s, 0.0), parent=arm_l)
    arm_r = g.add_node("arm_right", (0.188 * s, 0.43 * s, 0.0), parent=torso)
    fore_r = g.add_node("forearm_right", (0.0, -0.285 * s, 0.0), parent=arm_r)
    leg_l = g.add_node("leg_left", (-0.086 * s, -0.02 * s, 0.0), parent=pelvis)
    shin_l = g.add_node("shin_left", (0.0, -0.43 * s, 0.0), parent=leg_l)
    leg_r = g.add_node("leg_right", (0.086 * s, -0.02 * s, 0.0), parent=pelvis)
    shin_r = g.add_node("shin_right", (0.0, -0.43 * s, 0.0), parent=leg_r)

    # Smooth pleated flowing saree skirt attached to pelvis
    g.prim(pelvis, m_saree).add_loft([
        {"y": 0.095 * s, "rx": 0.146 * s, "rz": 0.106 * s},
        {"y": 0.000 * s, "rx": 0.188 * s, "rz": 0.138 * s, "zb": 1.12},
        {"y": -0.20 * s, "rx": 0.194 * s, "rz": 0.148 * s},
        {"y": -0.48 * s, "rx": 0.208 * s, "rz": 0.168 * s},
        {"y": -0.76 * s, "rx": 0.232 * s, "rz": 0.190 * s},
        {"y": -0.82 * s, "rx": 0.238 * s, "rz": 0.196 * s},
    ], segs=22, u_repeat=2.8, v_repeat=3.0, pleat_amp=0.042, pleat_freq=10)
    # Golden woven paar bottom border
    g.prim(pelvis, m_border).add_loft([
        {"y": -0.755 * s, "rx": 0.236 * s, "rz": 0.194 * s},
        {"y": -0.828 * s, "rx": 0.244 * s, "rz": 0.201 * s},
    ], segs=22, pleat_amp=0.040, pleat_freq=10)

    # Graceful contoured female torso (blouse + smooth fitted saree wrap)
    g.prim(torso, m_blouse).add_loft([
        {"y": 0.495 * s, "rx": 0.072 * s, "rz": 0.060 * s},
        {"y": 0.455 * s, "rx": 0.172 * s, "rz": 0.092 * s, "sq": 0.22},
        {"y": 0.345 * s, "rx": 0.174 * s, "rz": 0.122 * s, "zf": 1.24, "sq": 0.18},
        {"y": 0.225 * s, "rx": 0.142 * s, "rz": 0.098 * s, "sq": 0.14},
        {"y": 0.110 * s, "rx": 0.138 * s, "rz": 0.098 * s},
        {"y": 0.025 * s, "rx": 0.150 * s, "rz": 0.108 * s},
    ], segs=18, u_repeat=2.0, v_repeat=1.6)
    # Smooth diagonal contoured achol drape from right waist up over left shoulder
    g.prim(torso, m_saree).add_loft([
        {"y": 0.468 * s, "rx": 0.062 * s, "rz": 0.042 * s, "cx": -0.102 * s, "cz": 0.048 * s},
        {"y": 0.345 * s, "rx": 0.122 * s, "rz": 0.065 * s, "cx": -0.042 * s, "cz": 0.095 * s},
        {"y": 0.215 * s, "rx": 0.144 * s, "rz": 0.078 * s, "cx": 0.015 * s, "cz": 0.042 * s},
        {"y": 0.085 * s, "rx": 0.150 * s, "rz": 0.106 * s, "cx": 0.008 * s, "cz": 0.004 * s},
    ], segs=14, u_repeat=1.6, v_repeat=1.8, pleat_amp=0.03, pleat_freq=8)
    # Golden border trim along front edge of achol
    g.prim(torso, m_border).add_loft([
        {"y": 0.472 * s, "rx": 0.018 * s, "rz": 0.016 * s, "cx": -0.138 * s, "cz": 0.072 * s},
        {"y": 0.345 * s, "rx": 0.020 * s, "rz": 0.016 * s, "cx": -0.055 * s, "cz": 0.154 * s},
        {"y": 0.215 * s, "rx": 0.020 * s, "rz": 0.016 * s, "cx": 0.068 * s, "cz": 0.112 * s},
        {"y": 0.095 * s, "rx": 0.020 * s, "rz": 0.016 * s, "cx": 0.146 * s, "cz": 0.045 * s},
    ], segs=10)
    # Flowing back achol pallu drape
    g.prim(torso, m_saree).add_loft([
        {"y": 0.460 * s, "rx": 0.056 * s, "rz": 0.018 * s, "cx": -0.102 * s, "cz": -0.084 * s},
        {"y": 0.285 * s, "rx": 0.078 * s, "rz": 0.016 * s, "cx": -0.092 * s, "cz": -0.112 * s},
        {"y": 0.080 * s, "rx": 0.092 * s, "rz": 0.014 * s, "cx": -0.085 * s, "cz": -0.128 * s},
    ], segs=10, u_repeat=1.2, v_repeat=2.0)

    # Slender neck
    g.prim(neck, m_skin).add_loft([
        {"y": 0.098 * s, "rx": 0.047 * s, "rz": 0.045 * s},
        {"y": 0.042 * s, "rx": 0.046 * s, "rz": 0.044 * s},
        {"y": -0.015 * s, "rx": 0.058 * s, "rz": 0.054 * s},
    ], segs=14)

    # Sculpted female head + painted face + ears + small gold earrings + hair + low khopa bun
    h_cy = 0.038 * s
    h_rx, h_ry, h_rz = 0.085 * s, 0.106 * s, 0.096 * s
    g.prim(head, m_face).add_sculpted_head(h_cy, h_rx, h_ry, h_rz, is_female=True)
    for side in (-1.0, 1.0):
        g.prim(head, m_skin).add_ellipsoid(side * h_rx * 0.96, h_cy - 0.008 * s, -0.005 * s, 0.011 * s, 0.026 * s, 0.016 * s, rings=5, segs=8)
        g.prim(head, m_border).add_ellipsoid(side * h_rx * 0.99, h_cy - 0.032 * s, -0.004 * s, 0.006 * s, 0.009 * s, 0.006 * s, rings=4, segs=6)
    g.prim(head, m_hair).add_hair_cap(h_cy, h_rx, h_ry, h_rz, style="classic", is_female=True)
    # Traditional low sculpted khopa bun at nape + thin gold hair pin band
    g.prim(head, m_hair).add_ellipsoid(0.0, h_cy - 0.032 * s, -0.118 * s, 0.058 * s, 0.052 * s, 0.048 * s, rings=8, segs=12)
    g.prim(head, m_border).add_ellipsoid(0.0, h_cy - 0.026 * s, -0.096 * s, 0.054 * s, 0.048 * s, 0.012 * s, rings=6, segs=10)

    # Graceful arms (short blouse sleeve + slender bare forearm + gold bangles!)
    _add_arm_rig(g, arm_l, fore_l, -1.0, m_blouse, m_skin, s, slim=0.84, short_sleeve=True, rolled_cuff=False)
    _add_arm_rig(g, arm_r, fore_r, +1.0, m_blouse, m_skin, s, slim=0.84, short_sleeve=True, rolled_cuff=False)
    for fn in (fore_l, fore_r):
        g.prim(fn, m_border).add_ellipsoid(0.0, -0.238 * s, 0.0, 0.028 * s, 0.010 * s, 0.024 * s, rings=4, segs=10)

    # Ankles & sandals peeking cleanly below saree hem
    for shin_n in (shin_l, shin_r):
        g.prim(shin_n, m_skin).add_loft([
            {"y": -0.340 * s, "rx": 0.036 * s, "rz": 0.038 * s},
            {"y": -0.415 * s, "rx": 0.032 * s, "rz": 0.035 * s},
        ], segs=10)
        _add_sandal_foot(g, shin_n, m_skin, m_sandal, s, slim=0.88)

    return g.export(os.path.join(CHAR_DIR, filename))


def main() -> None:
    specs = [
        ("player_villager.glb", build_male_villager(
            "player_villager.glb", "player_root",
            skin=(0.56, 0.39, 0.28),
            hair=(0.08, 0.07, 0.07),
            shirt=(0.86, 0.83, 0.75),
            lower_c1=(0.16, 0.22, 0.31),
            lower_c2=(0.14, 0.19, 0.27),
            lower_acc=(0.24, 0.31, 0.42),
            is_trousers=True,
            gamcha_side=-1.0,
            gamcha_c1=(0.68, 0.15, 0.12),
            gamcha_c2=(0.90, 0.84, 0.74),
            hair_style="modern",
            height_scale=1.00,
            seed=101,
        )),
        ("npc_tea_keeper.glb", build_male_villager(
            "npc_tea_keeper.glb", "npc_root",
            skin=(0.53, 0.36, 0.26),
            hair=(0.11, 0.10, 0.10),
            shirt=(0.62, 0.74, 0.76),
            lower_c1=(0.18, 0.34, 0.28),
            lower_c2=(0.10, 0.22, 0.19),
            lower_acc=(0.76, 0.74, 0.64),
            gamcha_side=1.0,
            gamcha_c1=(0.78, 0.30, 0.14),
            gamcha_c2=(0.92, 0.86, 0.74),
            has_mustache=True,
            height_scale=0.988,
            seed=202,
        )),
        ("npc_shopkeeper.glb", build_male_villager(
            "npc_shopkeeper.glb", "npc_root",
            skin=(0.58, 0.41, 0.30),
            hair=(0.12, 0.11, 0.11),
            shirt=(0.90, 0.88, 0.81),
            lower_c1=(0.20, 0.24, 0.38),
            lower_c2=(0.12, 0.15, 0.26),
            lower_acc=(0.82, 0.78, 0.70),
            has_tupi=True,
            has_stubble=True,
            height_scale=0.994,
            seed=303,
        )),
        ("npc_farmer.glb", build_male_villager(
            "npc_farmer.glb", "npc_root",
            skin=(0.48, 0.32, 0.22),
            hair=(0.08, 0.08, 0.08),
            shirt=(0.34, 0.48, 0.30),
            lower_c1=(0.34, 0.23, 0.18),
            lower_c2=(0.22, 0.15, 0.12),
            lower_acc=(0.78, 0.68, 0.54),
            gamcha_side=1.0,
            gamcha_c1=(0.72, 0.16, 0.14),
            gamcha_c2=(0.92, 0.88, 0.78),
            has_mathal=True,
            has_mustache=True,
            height_scale=1.00,
            seed=404,
        )),
        ("npc_villager_elder.glb", build_male_villager(
            "npc_villager_elder.glb", "npc_root",
            skin=(0.55, 0.39, 0.29),
            hair=(0.76, 0.76, 0.74),
            shirt=(0.86, 0.81, 0.70),
            lower_c1=(0.26, 0.32, 0.25),
            lower_c2=(0.18, 0.22, 0.17),
            lower_acc=(0.78, 0.75, 0.68),
            has_beard=True,
            has_mustache=True,
            has_elder_lines=True,
            height_scale=0.971,
            seed=505,
        )),
        ("npc_villager_woman.glb", build_female_villager("npc_villager_woman.glb")),
    ]
    summary = []
    for name, (tris, nbytes) in specs:
        summary.append(f"{name}={tris}tris/{nbytes // 1024}KB")
    print("M6_CHARS_OK " + " | ".join(summary))


if __name__ == "__main__":
    main()
