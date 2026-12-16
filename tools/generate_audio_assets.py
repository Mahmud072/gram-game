#!/usr/bin/env python3
"""
Procedural starter audio generator for Amar Gram (আমার গ্রাম).

Synthesizes 17 original, royalty-free, offline starter sound clips using pure Python
and encodes them as 44.1 kHz Ogg Vorbis (.ogg) via ffmpeg (libvorbis):
  - 5 stereo looping ambience beds (8.0-10.0 s, overlap-crossfaded for smooth looping)
  - 12 mono one-shot SFX clips (0.09-0.78 s, normalized and cleanly faded)

Honesty note:
  These are lightweight synthesized starter/placeholder clips — NOT studio or field
  recordings. Players or developers may drop licensed/CC0 .ogg files with identical
  filenames into app/src/main/assets/audio/ at any time without code changes.
"""

from __future__ import annotations

import math
import os
import random
import shutil
import struct
import subprocess
import tempfile
import wave
from array import array
from typing import Callable, List, Sequence, Tuple

ROOT_DIR = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
AUDIO_DIR = os.path.join(ROOT_DIR, "app", "src", "main", "assets", "audio")

TARGET_RATE = 44100
AMB_GEN_RATE = 32000  # 16 kHz Nyquist; resampled to 44.1 kHz by ffmpeg for crisp, fast builds
TWO_PI = math.pi * 2.0


def clamp(x: float, lo: float = -1.0, hi: float = 1.0) -> float:
    return lo if x < lo else (hi if x > hi else x)


def remove_dc(samples: List[float]) -> None:
    if not samples:
        return
    mean = sum(samples) / len(samples)
    if abs(mean) > 1e-6:
        for i in range(len(samples)):
            samples[i] -= mean


def normalize(samples: List[float], peak_target: float) -> None:
    peak = max((abs(s) for s in samples), default=0.0)
    if peak < 1e-9:
        return
    scale = peak_target / peak
    for i in range(len(samples)):
        samples[i] = clamp(samples[i] * scale)


def fade_edges_mono(samples: List[float], sr: int, fade_in_ms: float, fade_out_ms: float) -> None:
    n = len(samples)
    fi = min(n // 2, max(1, int(sr * fade_in_ms / 1000.0)))
    fo = min(n // 2, max(1, int(sr * fade_out_ms / 1000.0)))
    for i in range(fi):
        t = i / fi
        samples[i] *= 0.5 - 0.5 * math.cos(math.pi * t)
    for i in range(fo):
        t = i / fo
        samples[n - 1 - i] *= 0.5 - 0.5 * math.cos(math.pi * t)


def biquad_filter(
    samples: Sequence[float],
    sr: int,
    mode: str,
    freq: float,
    q: float = 0.707,
) -> List[float]:
    """Direct Form II Transposed biquad filter ('lp', 'hp', 'bp')."""
    w0 = TWO_PI * clamp(freq / sr, 0.0005, 0.45)
    cw = math.cos(w0)
    sw = math.sin(w0)
    alpha = sw / (2.0 * max(0.15, q))
    if mode == "lp":
        b0 = (1.0 - cw) * 0.5
        b1 = 1.0 - cw
        b2 = (1.0 - cw) * 0.5
    elif mode == "hp":
        b0 = (1.0 + cw) * 0.5
        b1 = -(1.0 + cw)
        b2 = (1.0 + cw) * 0.5
    else:  # constant skirt peak bandpass normalized to peak 1
        b0 = alpha
        b1 = 0.0
        b2 = -alpha
    a0 = 1.0 + alpha
    a1 = -2.0 * cw
    a2 = 1.0 - alpha
    ib0, ib1, ib2 = b0 / a0, b1 / a0, b2 / a0
    ia1, ia2 = a1 / a0, a2 / a0

    out = [0.0] * len(samples)
    z1 = 0.0
    z2 = 0.0
    for i, x in enumerate(samples):
        y = ib0 * x + z1
        z1 = ib1 * x - ia1 * y + z2
        z2 = ib2 * x - ia2 * y
        out[i] = y
    return out


def pink_noise(n: int, rng: random.Random) -> List[float]:
    """Paul Kellet 3-pole economy pink-noise approximation (warm natural spectrum)."""
    out = [0.0] * n
    b0 = b1 = b2 = 0.0
    uni = rng.uniform
    for i in range(n):
        w = uni(-1.0, 1.0)
        b0 = 0.99765 * b0 + w * 0.0990460
        b1 = 0.96300 * b1 + w * 0.2965164
        b2 = 0.57000 * b2 + w * 1.0526913
        out[i] = (b0 + b1 + b2 + w * 0.1848) * 0.16
    return out


def make_seamless_loop(
    left: List[float],
    right: List[float],
    sr: int,
    xfade_sec: float = 1.2,
) -> Tuple[List[float], List[float]]:
    """
    Folds the final xfade_sec tail onto the start with equal-power sine/cosine
    crossfading so loop wrap-around avoids clicks or abrupt spectral jumps.
    """
    xf = int(sr * xfade_sec)
    n = len(left) - xf
    if n <= xf:
        return left, right
    out_l = left[:n]
    out_r = right[:n]
    half_pi = math.pi * 0.5
    for i in range(xf):
        t = i / xf
        g_in = math.sin(t * half_pi)
        g_out = math.cos(t * half_pi)
        out_l[i] = out_l[i] * g_in + left[n + i] * g_out
        out_r[i] = out_r[i] * g_in + right[n + i] * g_out
    return out_l, out_r


def add_stereo_wrapped(
    left: List[float],
    right: List[float],
    start: int,
    event: Sequence[float],
    gain_l: float,
    gain_r: float,
) -> None:
    n = len(left)
    for i, s in enumerate(event):
        idx = (start + i) % n
        left[idx] += s * gain_l
        right[idx] += s * gain_r


def pan_gains(pan: float) -> Tuple[float, float]:
    angle = (clamp(pan, -1.0, 1.0) + 1.0) * (math.pi * 0.25)
    return math.cos(angle), math.sin(angle)


# ---------------------------------------------------------------------------
# 5 Stereo Looping Ambience Beds
# ---------------------------------------------------------------------------

def gen_ambience_village_day() -> Tuple[int, List[float], List[float]]:
    sr = AMB_GEN_RATE
    xf = 1.2
    dur = 9.0
    n_raw = int(sr * (dur + xf))
    rng = random.Random(101)
    nl = biquad_filter(pink_noise(n_raw, rng), sr, "lp", 920.0, 0.7)
    nr = biquad_filter(pink_noise(n_raw, rng), sr, "lp", 960.0, 0.7)
    # Soft warm pastoral air resonance (very subtle, calming rural shimmer)
    sin = math.sin
    inv_sr = 1.0 / sr
    for i in range(n_raw):
        t = i * inv_sr
        swell = 0.72 + 0.28 * sin(TWO_PI * t * (1.0 / 4.5))
        air_mod = 0.85 + 0.15 * sin(TWO_PI * t * 0.37 + 0.8)
        drone = (
            0.045 * sin(TWO_PI * 196.0 * t)
            + 0.030 * sin(TWO_PI * 293.66 * t + 0.4)
            + 0.018 * sin(TWO_PI * 392.0 * t + 1.1)
        ) * swell
        nl[i] = nl[i] * 0.78 * air_mod + drone * (0.95 + 0.05 * sin(TWO_PI * t * 0.22))
        nr[i] = nr[i] * 0.78 * (1.7 - air_mod) + drone * (0.95 - 0.05 * sin(TWO_PI * t * 0.22))
    left, right = make_seamless_loop(nl, nr, sr, xf)
    # Sparse gentle leaf-rustle puffs
    for _ in range(7):
        elen = int(sr * rng.uniform(0.65, 1.35))
        puff = biquad_filter([rng.uniform(-1.0, 1.0) for _ in range(elen)], sr, "bp", rng.uniform(1350.0, 2300.0), 1.4)
        fade_edges_mono(puff, sr, 240.0, 320.0)
        gl, gr = pan_gains(rng.uniform(-0.75, 0.75))
        add_stereo_wrapped(left, right, rng.randrange(len(left)), puff, gl * 0.14, gr * 0.14)
    remove_dc(left)
    remove_dc(right)
    normalize_stereo(left, right, 0.56)
    return sr, left, right


def gen_ambience_village_night() -> Tuple[int, List[float], List[float]]:
    sr = AMB_GEN_RATE
    xf = 1.2
    dur = 9.0
    n_raw = int(sr * (dur + xf))
    rng = random.Random(102)
    nl = biquad_filter(pink_noise(n_raw, rng), sr, "lp", 520.0, 0.7)
    nr = biquad_filter(pink_noise(n_raw, rng), sr, "lp", 540.0, 0.7)
    for i in range(n_raw):
        nl[i] *= 0.36
        nr[i] *= 0.36
    left, right = make_seamless_loop(nl, nr, sr, xf)
    n = len(left)
    sin = math.sin
    inv_sr = 1.0 / sr
    # Three gentle, soothing rural cricket voices (never harsh)
    voices = [
        (3920.0, 31.0, 0.42, 0.38, -0.58, 0.24),
        (4310.0, 36.0, 0.36, 0.46, 0.62, 0.20),
        (3560.0, 26.0, 0.52, 0.62, 0.08, 0.15),
    ]
    for freq, pulse_hz, on_dur, off_dur, pan, amp in voices:
        period = on_dur + off_dur
        gl, gr = pan_gains(pan)
        t_cur = rng.uniform(0.0, off_dur)
        while t_cur < dur - 0.15:
            elen = int(sr * on_dur * rng.uniform(0.92, 1.08))
            ev = [0.0] * elen
            f_jit = freq * rng.uniform(0.992, 1.008)
            for j in range(elen):
                tj = j * inv_sr
                env = math.sin(math.pi * j / elen)
                env = env * env
                pulse = 0.5 - 0.5 * math.cos(TWO_PI * pulse_hz * tj)
                pulse = pulse ** 1.6
                carrier = sin(TWO_PI * f_jit * tj) + 0.18 * sin(TWO_PI * f_jit * 1.5 * tj)
                ev[j] = carrier * pulse * env * amp
            add_stereo_wrapped(left, right, int(t_cur * sr) % n, ev, gl, gr)
            t_cur += period * rng.uniform(0.88, 1.15)
    # Soft warm distant night-frog pulse (twice per loop, super subtle)
    for start_s, pan in [(2.1, -0.35), (6.4, 0.42)]:
        elen = int(sr * 0.28)
        ev = [0.0] * elen
        for j in range(elen):
            tj = j * inv_sr
            env = math.sin(math.pi * j / elen) ** 1.4
            f = 240.0 + 45.0 * (j / elen)
            ev[j] = (sin(TWO_PI * f * tj) + 0.3 * sin(TWO_PI * f * 2.0 * tj)) * (0.5 + 0.5 * sin(TWO_PI * 22.0 * tj)) * env * 0.09
        ev = biquad_filter(ev, sr, "bp", 340.0, 1.5)
        gl, gr = pan_gains(pan)
        add_stereo_wrapped(left, right, int(start_s * sr) % n, ev, gl, gr)
    remove_dc(left)
    remove_dc(right)
    normalize_stereo(left, right, 0.52)
    return sr, left, right


def make_bird_note(sr: int, f0: float, f1: float, dur: float, vibrato_hz: float = 0.0, amp: float = 0.5) -> List[float]:
    n = max(16, int(sr * dur))
    ev = [0.0] * n
    phase = 0.0
    inv_sr = 1.0 / sr
    sin = math.sin
    for i in range(n):
        u = i / n
        f = f0 + (f1 - f0) * (u * u * (3.0 - 2.0 * u))
        if vibrato_hz > 0.0:
            f *= 1.0 + 0.018 * sin(TWO_PI * vibrato_hz * i * inv_sr)
        phase += TWO_PI * f * inv_sr
        env = sin(math.pi * u) ** 1.25
        ev[i] = (sin(phase) + 0.14 * sin(phase * 2.0)) * env * amp
    return ev


def gen_ambience_birds() -> Tuple[int, List[float], List[float]]:
    sr = AMB_GEN_RATE
    dur = 10.0
    n = int(sr * dur)
    rng = random.Random(103)
    left = [0.0] * n
    right = [0.0] * n
    # Spaced, gentle, melodic rural bird calls (doel-like whistles + soft tiny chirps)
    phrases = [
        # (start_s, pan, [(offset_s, f0, f1, dur_s, vib, amp), ...])
        (0.45, -0.62, [(0.00, 2450, 3150, 0.18, 12, 0.42), (0.21, 3050, 2650, 0.22, 10, 0.36), (0.47, 2750, 3420, 0.16, 0, 0.32)]),
        (2.10, 0.55, [(0.00, 3300, 3950, 0.09, 0, 0.28), (0.13, 3450, 4120, 0.09, 0, 0.24)]),
        (3.40, 0.18, [(0.00, 2150, 2780, 0.24, 9, 0.34), (0.29, 2820, 2320, 0.26, 8, 0.30)]),
        (5.05, -0.30, [(0.00, 3600, 3180, 0.08, 0, 0.26), (0.12, 3720, 4180, 0.10, 0, 0.28), (0.26, 3900, 3380, 0.09, 0, 0.22)]),
        (6.65, 0.72, [(0.00, 2600, 3380, 0.20, 14, 0.38), (0.24, 3320, 3680, 0.17, 12, 0.30), (0.45, 3480, 2780, 0.24, 10, 0.26)]),
        (8.35, -0.74, [(0.00, 2980, 3540, 0.11, 0, 0.26), (0.16, 3100, 2720, 0.14, 0, 0.22)]),
        (9.20, 0.38, [(0.00, 3850, 4280, 0.07, 0, 0.18), (0.11, 3950, 3620, 0.08, 0, 0.16)]),
    ]
    for start_s, pan, notes in phrases:
        gl, gr = pan_gains(pan)
        for off_s, f0, f1, nd, vib, amp in notes:
            ev = make_bird_note(sr, f0 * rng.uniform(0.98, 1.02), f1 * rng.uniform(0.98, 1.02), nd, vib, amp)
            pos = int((start_s + off_s) * sr) % n
            add_stereo_wrapped(left, right, pos, ev, gl, gr)
            # Soft faint open-field echo for spaciousness
            echo_pos = (pos + int(0.19 * sr)) % n
            add_stereo_wrapped(left, right, echo_pos, ev, gr * 0.14, gl * 0.14)
    remove_dc(left)
    remove_dc(right)
    normalize_stereo(left, right, 0.56)
    return sr, left, right


def gen_ambience_wind() -> Tuple[int, List[float], List[float]]:
    sr = AMB_GEN_RATE
    xf = 1.4
    dur = 8.0
    n_raw = int(sr * (dur + xf))
    rng = random.Random(104)
    low_l = biquad_filter(pink_noise(n_raw, rng), sr, "bp", 310.0, 0.65)
    low_r = biquad_filter(pink_noise(n_raw, rng), sr, "bp", 335.0, 0.65)
    leaf_l = biquad_filter([rng.uniform(-1.0, 1.0) for _ in range(n_raw)], sr, "bp", 1750.0, 0.9)
    leaf_r = biquad_filter([rng.uniform(-1.0, 1.0) for _ in range(n_raw)], sr, "bp", 1880.0, 0.9)
    sin = math.sin
    inv_sr = 1.0 / sr
    nl = [0.0] * n_raw
    nr = [0.0] * n_raw
    for i in range(n_raw):
        t = i * inv_sr
        gust_l = 0.55 + 0.35 * sin(TWO_PI * t * 0.25) + 0.15 * sin(TWO_PI * t * 0.62 + 1.1)
        gust_r = 0.55 + 0.35 * sin(TWO_PI * t * 0.25 + 1.4) + 0.15 * sin(TWO_PI * t * 0.50 + 0.3)
        nl[i] = low_l[i] * 1.15 * gust_l + leaf_l[i] * 0.18 * (gust_l * gust_l)
        nr[i] = low_r[i] * 1.15 * gust_r + leaf_r[i] * 0.18 * (gust_r * gust_r)
    left, right = make_seamless_loop(nl, nr, sr, xf)
    remove_dc(left)
    remove_dc(right)
    normalize_stereo(left, right, 0.58)
    return sr, left, right


def gen_ambience_rain() -> Tuple[int, List[float], List[float]]:
    sr = AMB_GEN_RATE
    xf = 1.2
    dur = 8.0
    n_raw = int(sr * (dur + xf))
    rng = random.Random(105)
    # Warm monsoon-style foliage/mud rainfall (low-passed to avoid harsh static)
    bed_l = biquad_filter(pink_noise(n_raw, rng), sr, "lp", 3600.0, 0.65)
    bed_r = biquad_filter(pink_noise(n_raw, rng), sr, "lp", 3750.0, 0.65)
    hiss_l = biquad_filter([rng.uniform(-1.0, 1.0) for _ in range(n_raw)], sr, "bp", 2600.0, 0.6)
    hiss_r = biquad_filter([rng.uniform(-1.0, 1.0) for _ in range(n_raw)], sr, "bp", 2750.0, 0.6)
    sin = math.sin
    inv_sr = 1.0 / sr
    nl = [0.0] * n_raw
    nr = [0.0] * n_raw
    for i in range(n_raw):
        t = i * inv_sr
        mod = 0.88 + 0.12 * sin(TWO_PI * t * 0.375)
        nl[i] = (bed_l[i] * 1.1 + hiss_l[i] * 0.28) * mod
        nr[i] = (bed_r[i] * 1.1 + hiss_r[i] * 0.28) * (1.76 - mod)
    left, right = make_seamless_loop(nl, nr, sr, xf)
    n = len(left)
    # Soft randomized raindrop plinks/patter across stereo
    for _ in range(110):
        dlen = int(sr * rng.uniform(0.018, 0.048))
        f0 = rng.uniform(680.0, 1650.0)
        amp = rng.uniform(0.04, 0.14)
        ev = [0.0] * dlen
        ph = 0.0
        for j in range(dlen):
            u = j / dlen
            ph += TWO_PI * (f0 * (1.0 + 0.45 * u)) * inv_sr
            ev[j] = sin(ph) * math.exp(-u * 6.5) * amp
        gl, gr = pan_gains(rng.uniform(-0.92, 0.92))
        add_stereo_wrapped(left, right, rng.randrange(n), ev, gl, gr)
    remove_dc(left)
    remove_dc(right)
    normalize_stereo(left, right, 0.64)
    return sr, left, right


def normalize_stereo(left: List[float], right: List[float], peak_target: float) -> None:
    peak = max(max((abs(s) for s in left), default=0.0), max((abs(s) for s in right), default=0.0))
    if peak < 1e-9:
        return
    scale = peak_target / peak
    for i in range(len(left)):
        left[i] = clamp(left[i] * scale)
        right[i] = clamp(right[i] * scale)


# ---------------------------------------------------------------------------
# 12 Mono One-Shot SFX Clips
# ---------------------------------------------------------------------------

def gen_sfx_footstep_grass() -> Tuple[int, List[float]]:
    sr = TARGET_RATE
    n = int(sr * 0.24)
    rng = random.Random(201)
    swish = biquad_filter([rng.uniform(-1.0, 1.0) for _ in range(n)], sr, "bp", 2300.0, 0.8)
    out = [0.0] * n
    for i in range(n):
        t = i / sr
        thump = math.sin(TWO_PI * (105.0 - 40.0 * (i / n)) * t) * math.exp(-t * 28.0) * 0.42
        env = math.sin(math.pi * min(1.0, t / 0.19)) ** 1.4 if t < 0.19 else 0.0
        out[i] = swish[i] * env * 0.85 + thump
    fade_edges_mono(out, sr, 4.0, 28.0)
    normalize(out, 0.72)
    return sr, out


def gen_sfx_footstep_mud() -> Tuple[int, List[float]]:
    sr = TARGET_RATE
    n = int(sr * 0.26)
    rng = random.Random(202)
    grit = biquad_filter([rng.uniform(-1.0, 1.0) for _ in range(n)], sr, "bp", 780.0, 0.9)
    out = [0.0] * n
    ph = 0.0
    for i in range(n):
        t = i / sr
        ph += TWO_PI * (92.0 - 38.0 * min(1.0, t / 0.12)) / sr
        thud = math.sin(ph) * math.exp(-t * 22.0) * 0.72
        squish = grit[i] * math.exp(-((t - 0.065) / 0.055) ** 2) * 0.65
        out[i] = thud + squish
    fade_edges_mono(out, sr, 3.0, 32.0)
    normalize(out, 0.76)
    return sr, out


def gen_sfx_footstep_brick() -> Tuple[int, List[float]]:
    sr = TARGET_RATE
    n = int(sr * 0.17)
    rng = random.Random(203)
    tap = biquad_filter([rng.uniform(-1.0, 1.0) for _ in range(n)], sr, "bp", 1850.0, 1.2)
    out = [0.0] * n
    ph = 0.0
    for i in range(n):
        t = i / sr
        ph += TWO_PI * (270.0 - 110.0 * min(1.0, t / 0.06)) / sr
        heel = math.sin(ph) * math.exp(-t * 48.0) * 0.58
        click = tap[i] * math.exp(-t * 52.0) * 0.95
        # Soft secondary toe tap
        toe = tap[i] * math.exp(-((t - 0.058) / 0.016) ** 2) * 0.26
        out[i] = heel + click + toe
    fade_edges_mono(out, sr, 2.0, 22.0)
    normalize(out, 0.72)
    return sr, out


def gen_sfx_footstep_wood() -> Tuple[int, List[float]]:
    sr = TARGET_RATE
    n = int(sr * 0.22)
    rng = random.Random(204)
    knock = biquad_filter([rng.uniform(-1.0, 1.0) for _ in range(n)], sr, "bp", 1100.0, 1.6)
    out = [0.0] * n
    for i in range(n):
        t = i / sr
        # Hollow bamboo/wood double resonance
        res1 = math.sin(TWO_PI * 178.0 * t) * math.exp(-t * 26.0) * 0.65
        res2 = math.sin(TWO_PI * 412.0 * t) * math.exp(-t * 36.0) * 0.36
        res3 = math.sin(TWO_PI * 695.0 * t) * math.exp(-t * 54.0) * 0.16
        out[i] = res1 + res2 + res3 + knock[i] * math.exp(-t * 44.0) * 0.48
    fade_edges_mono(out, sr, 2.0, 26.0)
    normalize(out, 0.78)
    return sr, out


def gen_sfx_water_splash() -> Tuple[int, List[float]]:
    sr = TARGET_RATE
    n = int(sr * 0.56)
    rng = random.Random(205)
    raw = [rng.uniform(-1.0, 1.0) for _ in range(n)]
    bright = biquad_filter(raw, sr, "bp", 1950.0, 0.7)
    warm = biquad_filter(raw, sr, "lp", 920.0, 0.7)
    out = [0.0] * n
    for i in range(n):
        t = i / sr
        env_b = math.exp(-t * 7.5) * min(1.0, t / 0.015)
        env_w = math.exp(-t * 5.2) * min(1.0, t / 0.025)
        out[i] = bright[i] * env_b * 0.75 + warm[i] * env_w * 0.65
    # Gentle upward bubble plops
    for start_s, f0, dur_s, amp in [(0.06, 420, 0.09, 0.24), (0.14, 620, 0.08, 0.20), (0.23, 510, 0.10, 0.18), (0.34, 780, 0.07, 0.12)]:
        bn = int(sr * dur_s)
        s0 = int(start_s * sr)
        ph = 0.0
        for j in range(bn):
            if s0 + j >= n:
                break
            u = j / bn
            ph += TWO_PI * (f0 * (1.0 + 0.85 * u * u)) / sr
            out[s0 + j] += math.sin(ph) * math.sin(math.pi * u) * amp
    fade_edges_mono(out, sr, 4.0, 60.0)
    normalize(out, 0.78)
    return sr, out


def gen_sfx_farm_dig() -> Tuple[int, List[float]]:
    sr = TARGET_RATE
    n = int(sr * 0.34)
    rng = random.Random(206)
    soil = biquad_filter([rng.uniform(-1.0, 1.0) for _ in range(n)], sr, "bp", 920.0, 0.75)
    out = [0.0] * n
    ph = 0.0
    for i in range(n):
        t = i / sr
        ph += TWO_PI * (128.0 - 65.0 * min(1.0, t / 0.11)) / sr
        thump = math.sin(ph) * math.exp(-t * 20.0) * 0.78
        scrape = soil[i] * math.exp(-((t - 0.095) / 0.075) ** 2) * 0.88
        metal = math.sin(TWO_PI * 1420.0 * t) * math.exp(-t * 55.0) * 0.10
        out[i] = thump + scrape + metal
    fade_edges_mono(out, sr, 3.0, 38.0)
    normalize(out, 0.80)
    return sr, out


def gen_sfx_farm_water() -> Tuple[int, List[float]]:
    sr = TARGET_RATE
    n = int(sr * 0.62)
    rng = random.Random(207)
    shower = biquad_filter([rng.uniform(-1.0, 1.0) for _ in range(n)], sr, "bp", 2900.0, 0.6)
    soft = biquad_filter(pink_noise(n, rng), sr, "lp", 1800.0, 0.7)
    out = [0.0] * n
    for i in range(n):
        u = i / n
        env = math.sin(math.pi * u) ** 0.75
        out[i] = (shower[i] * 0.62 + soft[i] * 0.55) * env
    for _ in range(14):
        s0 = rng.randrange(int(n * 0.08), int(n * 0.86))
        dn = int(sr * 0.032)
        f0 = rng.uniform(760.0, 1480.0)
        ph = 0.0
        for j in range(dn):
            if s0 + j >= n:
                break
            u = j / dn
            ph += TWO_PI * (f0 * (1.0 + 0.5 * u)) / sr
            out[s0 + j] += math.sin(ph) * math.exp(-u * 6.0) * 0.14
    fade_edges_mono(out, sr, 18.0, 65.0)
    normalize(out, 0.74)
    return sr, out


def gen_sfx_farm_harvest() -> Tuple[int, List[float]]:
    sr = TARGET_RATE
    n = int(sr * 0.48)
    rng = random.Random(208)
    rustle = biquad_filter([rng.uniform(-1.0, 1.0) for _ in range(n)], sr, "bp", 2700.0, 0.9)
    out = [0.0] * n
    for i in range(n):
        t = i / sr
        out[i] = rustle[i] * math.exp(-((t - 0.055) / 0.045) ** 2) * 0.34
    # Warm gentle two-note wooden-marimba chime (C5 -> G5)
    for start_s, freq, amp in [(0.05, 523.25, 0.52), (0.16, 783.99, 0.48)]:
        s0 = int(start_s * sr)
        for i in range(s0, n):
            dt = (i - s0) / sr
            att = min(1.0, dt / 0.008)
            env = att * math.exp(-dt * 10.5)
            tone = math.sin(TWO_PI * freq * dt) + 0.22 * math.sin(TWO_PI * freq * 2.0 * dt) * math.exp(-dt * 18.0)
            out[i] += tone * env * amp
    fade_edges_mono(out, sr, 4.0, 48.0)
    normalize(out, 0.76)
    return sr, out


def gen_sfx_animal_chicken() -> Tuple[int, List[float]]:
    sr = TARGET_RATE
    n = int(sr * 0.44)
    out = [0.0] * n
    # Soft two-syllable "bok-bawk" using formant-shaped harmonic glides
    syllables = [
        (0.02, 0.12, 410.0, 560.0, 390.0, 0.65),
        (0.18, 0.19, 440.0, 640.0, 370.0, 0.90),
    ]
    for start_s, dur_s, f_start, f_peak, f_end, amp in syllables:
        sn = int(sr * dur_s)
        ev = [0.0] * sn
        ph = 0.0
        for j in range(sn):
            u = j / sn
            f = f_start + (f_peak - f_start) * (u / 0.4) if u < 0.4 else f_peak + (f_end - f_peak) * ((u - 0.4) / 0.6)
            ph += TWO_PI * f / sr
            env = math.sin(math.pi * u) ** 1.15
            sig = math.sin(ph) + 0.55 * math.sin(ph * 2.0) + 0.30 * math.sin(ph * 3.0)
            ev[j] = sig * env * amp
        ev = biquad_filter(ev, sr, "bp", 980.0, 1.35)
        s0 = int(start_s * sr)
        for j, s in enumerate(ev):
            if s0 + j < n:
                out[s0 + j] += s
    fade_edges_mono(out, sr, 6.0, 36.0)
    normalize(out, 0.72)
    return sr, out


def gen_sfx_animal_duck() -> Tuple[int, List[float]]:
    sr = TARGET_RATE
    n = int(sr * 0.46)
    out = [0.0] * n
    # Gentle nasal two-syllable "quack-quack"
    syllables = [(0.02, 0.16, 265.0, 215.0, 0.80), (0.22, 0.18, 255.0, 200.0, 0.75)]
    for start_s, dur_s, f0, f1, amp in syllables:
        sn = int(sr * dur_s)
        ev = [0.0] * sn
        ph = 0.0
        for j in range(sn):
            u = j / sn
            f = f0 + (f1 - f0) * u
            ph += TWO_PI * f / sr
            env = math.sin(math.pi * u) ** 0.9
            # Band-limited rich buzz
            sig = (
                math.sin(ph)
                + 0.70 * math.sin(ph * 2.0)
                + 0.55 * math.sin(ph * 3.0)
                + 0.40 * math.sin(ph * 4.0)
                + 0.25 * math.sin(ph * 5.0)
            )
            ev[j] = sig * env * amp
        f1_ev = biquad_filter(ev, sr, "bp", 820.0, 2.2)
        f2_ev = biquad_filter(ev, sr, "bp", 1580.0, 2.6)
        s0 = int(start_s * sr)
        for j in range(sn):
            if s0 + j < n:
                out[s0 + j] += f1_ev[j] * 0.85 + f2_ev[j] * 0.45
    fade_edges_mono(out, sr, 6.0, 38.0)
    normalize(out, 0.72)
    return sr, out


def gen_sfx_animal_cow() -> Tuple[int, List[float]]:
    sr = TARGET_RATE
    n = int(sr * 0.78)
    raw = [0.0] * n
    ph = 0.0
    for i in range(n):
        t = i / sr
        u = i / n
        # Warm pitch contour rising gently then settling lower
        base_f = 138.0 + 26.0 * math.sin(math.pi * min(1.0, u / 0.78)) - 14.0 * u
        f = base_f * (1.0 + 0.015 * math.sin(TWO_PI * 5.2 * t))
        ph += TWO_PI * f / sr
        att = min(1.0, u / 0.18) ** 1.3
        rel = min(1.0, (1.0 - u) / 0.28) ** 1.4
        env = att * rel
        sig = (
            math.sin(ph)
            + 0.72 * math.sin(ph * 2.0)
            + 0.52 * math.sin(ph * 3.0)
            + 0.36 * math.sin(ph * 4.0)
            + 0.22 * math.sin(ph * 5.0)
            + 0.12 * math.sin(ph * 6.0)
        )
        raw[i] = sig * env
    f1 = biquad_filter(raw, sr, "bp", 340.0, 1.9)
    f2 = biquad_filter(raw, sr, "bp", 760.0, 2.4)
    out = [f1[i] * 0.85 + f2[i] * 0.42 + raw[i] * 0.12 for i in range(n)]
    fade_edges_mono(out, sr, 18.0, 65.0)
    normalize(out, 0.74)
    return sr, out


def gen_sfx_ui_click() -> Tuple[int, List[float]]:
    sr = TARGET_RATE
    n = int(sr * 0.085)
    out = [0.0] * n
    ph = 0.0
    for i in range(n):
        t = i / sr
        ph += TWO_PI * (760.0 - 320.0 * min(1.0, t / 0.035)) / sr
        env = min(1.0, t / 0.003) * math.exp(-t * 58.0)
        out[i] = (math.sin(ph) + 0.18 * math.sin(ph * 2.2) * math.exp(-t * 95.0)) * env
    fade_edges_mono(out, sr, 1.5, 14.0)
    normalize(out, 0.62)
    return sr, out


# ---------------------------------------------------------------------------
# WAV -> Ogg Vorbis encoding & validation
# ---------------------------------------------------------------------------

def encode_ogg(
    out_path: str,
    sr: int,
    channels: List[List[float]],
    quality: float,
    tmp_dir: str,
) -> None:
    n_ch = len(channels)
    n_frames = len(channels[0])
    pcm = array("h")
    if n_ch == 1:
        c0 = channels[0]
        pcm.extend(int(clamp(s) * 32767.0) for s in c0)
    else:
        c0, c1 = channels[0], channels[1]
        for i in range(n_frames):
            pcm.append(int(clamp(c0[i]) * 32767.0))
            pcm.append(int(clamp(c1[i]) * 32767.0))

    wav_path = os.path.join(tmp_dir, "tmp.wav")
    with wave.open(wav_path, "wb") as wf:
        wf.setnchannels(n_ch)
        wf.setsampwidth(2)
        wf.setframerate(sr)
        wf.writeframes(pcm.tobytes())

    cmd = [
        "ffmpeg",
        "-y",
        "-hide_banner",
        "-loglevel",
        "error",
        "-i",
        wav_path,
        "-ar",
        str(TARGET_RATE),
        "-ac",
        str(n_ch),
        "-c:a",
        "libvorbis",
        "-q:a",
        f"{quality:.1f}",
        out_path,
    ]
    subprocess.run(cmd, check=True)


def validate_ogg(path: str, expected_channels: int) -> float:
    with open(path, "rb") as f:
        magic = f.read(4)
    if magic != b"OggS":
        raise RuntimeError(f"{path}: invalid Ogg header {magic!r}")
    if shutil.which("ffprobe"):
        out = subprocess.check_output(
            [
                "ffprobe",
                "-v",
                "error",
                "-select_streams",
                "a:0",
                "-show_entries",
                "stream=codec_name,sample_rate,channels:format=duration",
                "-of",
                "default=noprint_wrappers=1:nokey=1",
                path,
            ],
            text=True,
        ).strip().splitlines()
        if len(out) < 4:
            raise RuntimeError(f"{path}: unexpected ffprobe output {out}")
        codec, sr_str, ch_str, dur_str = out[0], out[1], out[2], out[3]
        if codec != "vorbis" or int(sr_str) != TARGET_RATE or int(ch_str) != expected_channels:
            raise RuntimeError(f"{path}: mismatch codec={codec} sr={sr_str} ch={ch_str}")
        return float(dur_str)
    return 0.0


def main() -> None:
    if not shutil.which("ffmpeg"):
        raise SystemExit("ffmpeg with libvorbis is required to encode .ogg audio assets.")
    os.makedirs(AUDIO_DIR, exist_ok=True)

    ambience_jobs: List[Tuple[str, Callable[[], Tuple[int, List[float], List[float]]]]] = [
        ("ambience_village_day.ogg", gen_ambience_village_day),
        ("ambience_village_night.ogg", gen_ambience_village_night),
        ("ambience_birds.ogg", gen_ambience_birds),
        ("ambience_wind.ogg", gen_ambience_wind),
        ("ambience_rain.ogg", gen_ambience_rain),
    ]
    sfx_jobs: List[Tuple[str, Callable[[], Tuple[int, List[float]]]]] = [
        ("sfx_footstep_grass.ogg", gen_sfx_footstep_grass),
        ("sfx_footstep_mud.ogg", gen_sfx_footstep_mud),
        ("sfx_footstep_brick.ogg", gen_sfx_footstep_brick),
        ("sfx_footstep_wood.ogg", gen_sfx_footstep_wood),
        ("sfx_water_splash.ogg", gen_sfx_water_splash),
        ("sfx_farm_dig.ogg", gen_sfx_farm_dig),
        ("sfx_farm_water.ogg", gen_sfx_farm_water),
        ("sfx_farm_harvest.ogg", gen_sfx_farm_harvest),
        ("sfx_animal_chicken.ogg", gen_sfx_animal_chicken),
        ("sfx_animal_duck.ogg", gen_sfx_animal_duck),
        ("sfx_animal_cow.ogg", gen_sfx_animal_cow),
        ("sfx_ui_click.ogg", gen_sfx_ui_click),
    ]

    total_bytes = 0
    with tempfile.TemporaryDirectory() as tmp_dir:
        for name, fn in ambience_jobs:
            sr, left, right = fn()
            out_path = os.path.join(AUDIO_DIR, name)
            encode_ogg(out_path, sr, [left, right], quality=3.0, tmp_dir=tmp_dir)
            dur = validate_ogg(out_path, expected_channels=2)
            sz = os.path.getsize(out_path)
            total_bytes += sz
            print(f"  {name:28s}  stereo  {dur:5.2f}s  {sz / 1024:6.1f} KB")

        for name, fn in sfx_jobs:
            sr, mono = fn()
            out_path = os.path.join(AUDIO_DIR, name)
            encode_ogg(out_path, sr, [mono], quality=4.0, tmp_dir=tmp_dir)
            dur = validate_ogg(out_path, expected_channels=1)
            sz = os.path.getsize(out_path)
            total_bytes += sz
            print(f"  {name:28s}  mono    {dur:5.2f}s  {sz / 1024:6.1f} KB")

    count = len(ambience_jobs) + len(sfx_jobs)
    print(f"Validated {count} Ogg Vorbis files ({total_bytes / 1024:.1f} KB total, 44.1 kHz).")


if __name__ == "__main__":
    main()
