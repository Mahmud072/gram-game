#!/usr/bin/env python3
"""
Milestone 8 Step 5 procedural audio generator for Amar Gram (আমার গ্রাম).

Synthesizes 1 compact, royalty-free, offline mono Ogg Vorbis (.ogg) SFX clip at 22,050 Hz
via ffmpeg (libvorbis) into app/src/main/assets/audio/ (well below SoundPool's 1 MB PCM cap):
  - sfx_fuel_refill.ogg (~0.68 s one-shot): nozzle insert click, rising liquid petrol glug/fill,
    and crisp auto-shutoff latch click.

Does NOT overwrite any existing audio assets.
"""

from __future__ import annotations

import math
import os
import random
import shutil
import sys
import tempfile
from typing import List

SCRIPT_DIR = os.path.dirname(os.path.abspath(__file__))
if SCRIPT_DIR not in sys.path:
    sys.path.insert(0, SCRIPT_DIR)

from generate_milestone8_bike_audio import AUDIO_DIR, SR, TWO_PI, encode_mono_ogg, normalize  # noqa: E402


def gen_fuel_refill() -> List[float]:
    """~0.68 s nozzle click, rising resonant petrol pour/glug, and crisp shutoff click."""
    dur = 0.68
    n = int(round(SR * dur))
    rng = random.Random(85001)
    out = [0.0] * n

    lp1 = 0.0
    bp_prev = 0.0
    bp_prev2 = 0.0
    glug_phase = 0.0

    for i in range(n):
        t = i / SR
        white = rng.uniform(-1.0, 1.0)
        lp1 = lp1 * 0.72 + white * 0.28
        hiss = white - lp1

        # Main liquid pour envelope (0.06..0.55 s)
        if t < 0.055:
            pour_env = 0.0
        elif t < 0.11:
            pour_env = (t - 0.055) / 0.055
        elif t < 0.49:
            pour_env = 1.0
        elif t < 0.56:
            pour_env = max(0.0, (0.56 - t) / 0.07)
        else:
            pour_env = 0.0

        fill_frac = max(0.0, min(1.0, (t - 0.06) / 0.48))
        # Subtle glug modulation (~13 -> 19 Hz) as petrol fills metal tank
        glug_rate = 13.0 + 6.0 * fill_frac
        glug_phase += TWO_PI * glug_rate / SR
        glug_mod = 0.68 + 0.32 * math.sin(glug_phase)

        # Rising hollow tank cavity resonance (250 -> 590 Hz)
        cav_f = 250.0 + 340.0 * (fill_frac ** 1.15)
        w = TWO_PI * cav_f / SR
        r = 0.945
        bp = (lp1 * 0.55 + white * 0.20) * (1.0 - r) + 2.0 * r * math.cos(w) * bp_prev - r * r * bp_prev2
        bp_prev2 = bp_prev
        bp_prev = bp

        # Secondary harmonic overtone of rising fuel column
        overtone = math.sin(TWO_PI * (cav_f * 1.98) * t) * 0.08 * fill_frac * pour_env
        liquid = (bp * 1.15 * glug_mod + hiss * 0.24 + overtone) * pour_env

        # Crisp metallic nozzle latch-in click at t = 0.032 s
        click1 = 0.0
        dt1 = t - 0.032
        if 0.0 <= dt1 < 0.024:
            e1 = math.exp(-dt1 * 240.0)
            click1 = (math.sin(TWO_PI * 1950.0 * dt1) * 0.55 + math.sin(TWO_PI * 620.0 * dt1) * 0.35 + white * 0.25) * e1 * 0.72

        # Satisfying auto-shutoff click-clack at t = 0.585 s
        click2 = 0.0
        dt2 = t - 0.585
        if 0.0 <= dt2 < 0.038:
            e2 = math.exp(-dt2 * 185.0)
            click2 = (math.sin(TWO_PI * 2450.0 * dt2) * 0.50 + math.sin(TWO_PI * 840.0 * dt2) * 0.45 + white * 0.28) * e2 * 0.92
        dt3 = t - 0.608
        if 0.0 <= dt3 < 0.028:
            e3 = math.exp(-dt3 * 220.0)
            click2 += (math.sin(TWO_PI * 1420.0 * dt3) * 0.48 + white * 0.20) * e3 * 0.48

        fade = 1.0 if t < dur - 0.025 else max(0.0, (dur - t) / 0.025)
        out[i] = math.tanh((liquid + click1 + click2) * 1.18) * fade

    return normalize(out, peak=0.80)


def main() -> None:
    if not shutil.which("ffmpeg"):
        raise SystemExit("ffmpeg with libvorbis is required.")
    os.makedirs(AUDIO_DIR, exist_ok=True)
    samples = gen_fuel_refill()
    out_path = os.path.join(AUDIO_DIR, "sfx_fuel_refill.ogg")
    with tempfile.TemporaryDirectory() as tmp:
        encode_mono_ogg(out_path, samples, tmp)
    size = os.path.getsize(out_path)
    pcm_bytes = len(samples) * 2
    print(f"  sfx_fuel_refill.ogg      -> {len(samples)/SR:.2f}s, {size:6d} bytes ogg ({pcm_bytes} bytes PCM)")


if __name__ == "__main__":
    main()
