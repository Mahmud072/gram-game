#!/usr/bin/env python3
"""
Milestone 8 Step 7 procedural audio generator for Amar Gram (আমার গ্রাম).

Synthesizes 1 compact, royalty-free, offline mono Ogg Vorbis (.ogg) SFX clip at 22,050 Hz
via ffmpeg (libvorbis) into app/src/main/assets/audio/ (well below SoundPool's 1 MB PCM cap):
  - sfx_rickshaw_bell.ogg (~0.56 s one-shot): classic bright double-ring brass rickshaw/bicycle
    "tring-tring!" bell with crisp lever striker taps and shimmering inharmonic bell partials.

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


def gen_rickshaw_bell() -> List[float]:
    """~0.56 s classic Bangladeshi brass bicycle/rickshaw double-ring bell (tring-tring!)."""
    dur = 0.56
    n = int(round(SR * dur))
    rng = random.Random(87001)
    out = [0.0] * n

    # Two rapid thumb-flick double strikes: press-down & spring-return ("tr-ing, tr-ing!")
    strikes = [
        (0.012, 1.00, 1.000),
        (0.068, 0.78, 1.004),
        (0.195, 0.96, 1.000),
        (0.252, 0.84, 1.005),
    ]
    # Bright inharmonic dome-bell partials (Hz, amplitude, decay rate 1/s)
    partials = [
        (2420.0, 1.00, 10.5),
        (2446.0, 0.52, 11.2),  # gentle metallic beating shimmer
        (4890.0, 0.58, 16.0),
        (4932.0, 0.30, 17.5),
        (7240.0, 0.32, 23.0),
        (9120.0, 0.14, 32.0),
    ]

    for i in range(n):
        t = i / SR
        s = 0.0
        for t0, gain, pitch in strikes:
            dt = t - t0
            if dt < 0.0:
                continue
            # Tiny 1.2 ms striker attack transient
            atk = 1.0 if dt >= 0.0012 else (dt / 0.0012)
            ring = 0.0
            for freq, amp, decay in partials:
                if dt * decay > 9.0:
                    continue
                ring += math.sin(TWO_PI * freq * pitch * dt) * amp * math.exp(-dt * decay)
            # Crisp brass clapper ping
            if dt < 0.009:
                clink = rng.uniform(-1.0, 1.0) * math.exp(-dt * 420.0) * 0.28
                ring += clink
            s += ring * gain * atk

        # Gentle fade-out on final 35 ms
        fade = 1.0 if t < dur - 0.035 else max(0.0, (dur - t) / 0.035)
        out[i] = math.tanh(s * 0.62) * fade

    return normalize(out, peak=0.78)


def main() -> None:
    if not shutil.which("ffmpeg"):
        raise SystemExit("ffmpeg with libvorbis is required.")
    os.makedirs(AUDIO_DIR, exist_ok=True)
    samples = gen_rickshaw_bell()
    out_path = os.path.join(AUDIO_DIR, "sfx_rickshaw_bell.ogg")
    with tempfile.TemporaryDirectory() as tmp:
        encode_mono_ogg(out_path, samples, tmp)
    size = os.path.getsize(out_path)
    pcm_bytes = len(samples) * 2
    print(f"  sfx_rickshaw_bell.ogg    -> {len(samples)/SR:.2f}s, {size:6d} bytes ogg ({pcm_bytes} bytes PCM)")


if __name__ == "__main__":
    main()
