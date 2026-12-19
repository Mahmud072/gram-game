#!/usr/bin/env python3
"""
Milestone 8 Step 8 procedural audio generator for Amar Gram (আমার গ্রাম).

Synthesizes 1 compact, royalty-free, offline mono Ogg Vorbis (.ogg) SFX clip at 22,050 Hz
via ffmpeg (libvorbis) into app/src/main/assets/audio/ (well below SoundPool's 1 MB PCM cap):
  - sfx_well_pump.ogg (~1.15 s one-shot): cast-iron village tube-well lever creak + two
    rhythmic pump strokes + rushing cool water spout splash.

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


def gen_well_pump() -> List[float]:
    """~1.15 s cast-iron tube well pump clunk-creak followed by fresh water gush & splash."""
    dur = 1.15
    n = int(round(SR * dur))
    rng = random.Random(88001)
    out = [0.0] * n

    # One-pole low-pass & high-pass state for filtered water rush
    lp1 = 0.0
    lp2 = 0.0
    # Two lever strokes
    strokes = [(0.02, 0.24, 1.0), (0.48, 0.28, 0.92)]

    for i in range(n):
        t = i / SR
        s = 0.0

        # Metallic hinge creak + iron pivot clunk per stroke
        for t0, span, gain in strokes:
            dt = t - t0
            if 0.0 <= dt <= span:
                u = dt / span
                env = math.sin(math.pi * u) ** 0.65
                # Slight rising-then-falling iron groan
                f_creak = 420.0 + 185.0 * math.sin(math.pi * u) + 32.0 * math.sin(TWO_PI * 24.0 * dt)
                creak = (
                    math.sin(TWO_PI * f_creak * dt) * 0.45
                    + math.sin(TWO_PI * (f_creak * 2.13) * dt) * 0.22
                    + math.sin(TWO_PI * (f_creak * 3.07) * dt) * 0.12
                ) * env * 0.34
                s += creak * gain
                # Clunk at bottom of stroke
                clunk_dt = dt - (span - 0.04)
                if 0.0 <= clunk_dt < 0.06:
                    c_env = math.exp(-clunk_dt * 68.0)
                    s += (
                        math.sin(TWO_PI * 195.0 * clunk_dt) * 0.42
                        + math.sin(TWO_PI * 520.0 * clunk_dt) * 0.18
                    ) * c_env * gain

        # Fresh water gush from spout starting after first stroke
        white = rng.uniform(-1.0, 1.0)
        lp1 += 0.24 * (white - lp1)
        lp2 += 0.06 * (lp1 - lp2)
        water_band = lp1 - lp2

        gush_env = 0.0
        for g0, g_len, g_amp in ((0.20, 0.34, 0.72), (0.64, 0.46, 1.00)):
            gd = t - g0
            if 0.0 <= gd <= g_len:
                gu = gd / g_len
                attack = min(1.0, gd / 0.045)
                tail = max(0.0, 1.0 - max(0.0, (gu - 0.55) / 0.45)) ** 1.4
                bubble_mod = 0.78 + 0.22 * math.sin(TWO_PI * 14.0 * gd + math.sin(TWO_PI * 5.0 * gd))
                gush_env = max(gush_env, g_amp * attack * tail * bubble_mod)
        s += water_band * gush_env * 1.15

        # Soft droplet plinks near tail
        for d0, dfreq, dgain in ((0.84, 980.0, 0.14), (0.93, 1210.0, 0.11), (1.01, 860.0, 0.10)):
            dd = t - d0
            if 0.0 <= dd < 0.07:
                f = dfreq * (1.0 + 0.38 * (dd / 0.07))
                s += math.sin(TWO_PI * f * dd) * math.exp(-dd * 52.0) * dgain

        fade = 1.0 if t < dur - 0.045 else max(0.0, (dur - t) / 0.045)
        out[i] = math.tanh(s * 0.85) * fade

    return normalize(out, peak=0.80)


def main() -> None:
    if not shutil.which("ffmpeg"):
        raise SystemExit("ffmpeg with libvorbis is required.")
    os.makedirs(AUDIO_DIR, exist_ok=True)
    samples = gen_well_pump()
    out_path = os.path.join(AUDIO_DIR, "sfx_well_pump.ogg")
    with tempfile.TemporaryDirectory() as tmp:
        encode_mono_ogg(out_path, samples, tmp)
    size = os.path.getsize(out_path)
    pcm_bytes = len(samples) * 2
    print(f"  sfx_well_pump.ogg        -> {len(samples)/SR:.2f}s, {size:6d} bytes ogg ({pcm_bytes} bytes PCM)")


if __name__ == "__main__":
    main()
