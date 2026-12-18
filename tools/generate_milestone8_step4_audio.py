#!/usr/bin/env python3
"""
Milestone 8 Step 4 procedural audio generator for Amar Gram (আমার গ্রাম).

Synthesizes 3 compact, royalty-free, offline mono Ogg Vorbis (.ogg) SFX clips at 22,050 Hz
via ffmpeg (libvorbis) into app/src/main/assets/audio/ (well below SoundPool's 1 MB PCM cap):
  - sfx_paddle_stroke.ogg (~0.48 s one-shot): gentle wooden dingi boitha dip & water swirl
  - sfx_feed_scatter.ogg  (~0.42 s one-shot): crisp dry grain/feed toss patter on soil/water
  - sfx_milk_pour.ogg     (~0.52 s one-shot): soft rhythmic milk stream splashing into tin pail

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

from generate_milestone8_bike_audio import AUDIO_DIR, SR, TWO_PI, clamp, encode_mono_ogg, normalize  # noqa: E402


def gen_paddle_stroke() -> List[float]:
    """~0.48 s wooden oar dip (soft hollow thump + rising-then-falling turbulent water swirl)."""
    dur = 0.48
    n = int(round(SR * dur))
    rng = random.Random(84001)
    out = [0.0] * n
    lp1 = 0.0
    lp2 = 0.0
    bp_prev = 0.0
    bp_prev2 = 0.0
    for i in range(n):
        t = i / SR
        white = rng.uniform(-1.0, 1.0)
        # Dual-stage soft low-pass for foamy water whoosh
        lp1 = lp1 * 0.78 + white * 0.22
        lp2 = lp2 * 0.62 + lp1 * 0.38
        # Gentle resonant bandpass sweeping 420 -> 210 Hz as blade pulls deeper
        freq = 420.0 - 210.0 * min(1.0, t / 0.36)
        w = TWO_PI * freq / SR
        r = 0.90
        bp = lp1 * (1.0 - r) + 2.0 * r * math.cos(w) * bp_prev - r * r * bp_prev2
        bp_prev2 = bp_prev
        bp_prev = bp

        # Entry dip transient (~0.00..0.09 s)
        dip_env = math.exp(-((t - 0.042) / 0.028) ** 2)
        dip_tone = math.sin(TWO_PI * (155.0 - 55.0 * min(1.0, t / 0.12)) * t) * dip_env * 0.48
        # Main water pull swoosh (~0.05..0.40 s)
        if t < 0.06:
            pull_env = t / 0.06
        elif t < 0.24:
            pull_env = 1.0
        else:
            pull_env = max(0.0, (dur - t) / (dur - 0.24)) ** 1.4
        # Tiny bubble drip tail near exit
        drip_env = math.exp(-((t - 0.34) / 0.014) ** 2)
        drip = math.sin(TWO_PI * (520.0 + 360.0 * max(0.0, t - 0.32) / 0.04) * t) * drip_env * 0.18

        fade = 1.0 if t < dur - 0.035 else max(0.0, (dur - t) / 0.035)
        out[i] = math.tanh((dip_tone + (lp2 * 0.95 + bp * 0.55) * pull_env + drip) * 1.15) * fade
    return normalize(out, peak=0.80)


def gen_feed_scatter() -> List[float]:
    """~0.42 s crisp multi-grain poultry/fish feed toss patter."""
    dur = 0.42
    n = int(round(SR * dur))
    rng = random.Random(84002)
    out = [0.0] * n
    # Soft hand-swoosh whoosh in first 120 ms
    hp_prev = 0.0
    lp = 0.0
    for i in range(n):
        t = i / SR
        w = rng.uniform(-1.0, 1.0)
        hp = w - hp_prev
        hp_prev = w
        lp = lp * 0.55 + hp * 0.45
        swoosh = math.exp(-((t - 0.065) / 0.045) ** 2) * 0.26
        out[i] += lp * swoosh

    # 38 tiny crisp dry grain impacts clustered across 0.08..0.38 s
    for g in range(38):
        start_t = 0.075 + (g / 38.0) * 0.26 + rng.uniform(-0.018, 0.025)
        start_t = clamp(start_t, 0.04, dur - 0.02)
        start_i = int(start_t * SR)
        grain_len = int(rng.uniform(0.004, 0.011) * SR)
        freq = rng.uniform(1650.0, 4200.0)
        amp = rng.uniform(0.28, 0.72) * (0.65 + 0.35 * math.sin((start_t / dur) * math.pi))
        for k in range(grain_len):
            idx = start_i + k
            if idx >= n:
                break
            kt = k / SR
            env = math.exp(-kt * rng.uniform(280.0, 480.0))
            out[idx] += (math.sin(TWO_PI * freq * kt) * 0.65 + rng.uniform(-0.35, 0.35)) * env * amp

    for i in range(n):
        t = i / SR
        if t > dur - 0.03:
            out[i] *= max(0.0, (dur - t) / 0.03)
    return normalize(out, peak=0.78)


def gen_milk_pour() -> List[float]:
    """~0.52 s soft dual-pulse milk stream pouring into a galvanized metal pail."""
    dur = 0.52
    n = int(round(SR * dur))
    rng = random.Random(84003)
    out = [0.0] * n
    lp1 = 0.0
    lp2 = 0.0
    bp_prev = 0.0
    bp_prev2 = 0.0
    for i in range(n):
        t = i / SR
        white = rng.uniform(-1.0, 1.0)
        lp1 = lp1 * 0.70 + white * 0.30
        lp2 = lp2 * 0.45 + (white - lp1) * 0.55  # airy high-mid liquid hiss

        # Two warm milking squirts into the bucket
        p1 = math.exp(-((t - 0.13) / 0.075) ** 2)
        p2 = math.exp(-((t - 0.35) / 0.088) ** 2) * 1.08
        env = min(1.0, p1 + p2)

        # Metallic bucket resonance gently rising as milk fills
        res_f = 610.0 + 190.0 * (t / dur)
        w = TWO_PI * res_f / SR
        r = 0.92
        bp = white * (1.0 - r) * 0.5 + 2.0 * r * math.cos(w) * bp_prev - r * r * bp_prev2
        bp_prev2 = bp_prev
        bp_prev = bp

        # Subtle hollow tin body overtone
        tin = math.sin(TWO_PI * (310.0 + 55.0 * t / dur) * t) * 0.14 * env
        fade = min(1.0, t / 0.02) * (1.0 if t < dur - 0.035 else max(0.0, (dur - t) / 0.035))
        out[i] = math.tanh(((lp2 * 0.68 + bp * 0.62) * env + tin) * 1.15) * fade
    return normalize(out, peak=0.78)


def main() -> None:
    if not shutil.which("ffmpeg"):
        raise SystemExit("ffmpeg with libvorbis is required.")
    os.makedirs(AUDIO_DIR, exist_ok=True)
    specs = [
        ("sfx_paddle_stroke.ogg", gen_paddle_stroke),
        ("sfx_feed_scatter.ogg", gen_feed_scatter),
        ("sfx_milk_pour.ogg", gen_milk_pour),
    ]
    with tempfile.TemporaryDirectory() as tmp:
        for name, fn in specs:
            samples = fn()
            out_path = os.path.join(AUDIO_DIR, name)
            encode_mono_ogg(out_path, samples, tmp)
            size = os.path.getsize(out_path)
            pcm_bytes = len(samples) * 2
            print(f"  {name:24s} -> {len(samples)/SR:.2f}s, {size:6d} bytes ogg ({pcm_bytes} bytes PCM)")


if __name__ == "__main__":
    main()
