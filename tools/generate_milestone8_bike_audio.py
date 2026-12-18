#!/usr/bin/env python3
"""
Milestone 8 Step 1 procedural motorbike audio generator for Amar Gram (আমার গ্রাম).

Synthesizes 3 compact, royalty-free, offline mono Ogg Vorbis (.ogg) SFX clips at 22,050 Hz
via ffmpeg (libvorbis) into app/src/main/assets/audio/ (well below SoundPool's 1 MB PCM cap):
  - sfx_bike_engine.ogg (~1.20 s seamless loop): warm 125cc single-cylinder 4-stroke thump
  - sfx_bike_horn.ogg   (~0.34 s one-shot): classic dual-tone Bangladeshi commuter horn (395/495 Hz)
  - sfx_bike_start.ogg  (~0.55 s one-shot): electric self-starter crank -> ignition catch settle

Does NOT overwrite any existing Milestone 1-7 audio assets.
"""

from __future__ import annotations

import math
import os
import random
import shutil
import subprocess
import tempfile
import wave
from array import array
from typing import List

ROOT_DIR = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
AUDIO_DIR = os.path.join(ROOT_DIR, "app", "src", "main", "assets", "audio")

SR = 22050
TWO_PI = math.pi * 2.0


def clamp(x: float, lo: float = -1.0, hi: float = 1.0) -> float:
    return lo if x < lo else (hi if x > hi else x)


def normalize(samples: List[float], peak: float = 0.88) -> List[float]:
    if not samples:
        return samples
    mean = sum(samples) / len(samples)
    centered = [s - mean for s in samples]
    mx = max(abs(s) for s in centered)
    if mx < 1e-6:
        return centered
    scale = peak / mx
    return [clamp(s * scale) for s in centered]


def gen_engine_loop() -> List[float]:
    """
    Seamless ~1.20 s mono loop of a smooth 125cc 4-stroke single-cylinder commuter idle/cruise.
    Firing frequency = 25.0 Hz -> exactly 30 integer cycles in 1.20 s (zero seam click when looped).
    """
    n = int(round(SR * 1.20))  # 26,460 samples (52,920 bytes decoded 16-bit PCM)
    rng = random.Random(80125)
    raw = [0.0] * n
    lp = 0.0
    cycles = 30  # 25 Hz firing rate (~3000 RPM cruise-neutral base; SoundPool scales 0.68..1.72)
    for i in range(n):
        phase = (i / n) * cycles
        frac = phase - math.floor(phase)
        # Soft combustion pulse + integer-harmonic exhaust resonance (all phase-locked to loop)
        pulse = math.exp(-frac * 9.5) * math.sin(frac * TWO_PI * 1.0)
        sub = 0.42 * math.sin(phase * TWO_PI * 1.0)
        h2 = 0.30 * math.sin(phase * TWO_PI * 2.0 + 0.35)
        h3 = 0.16 * math.sin(phase * TWO_PI * 3.0 + 0.9)
        h4 = 0.09 * math.sin(phase * TWO_PI * 4.0)
        h5 = 0.05 * math.sin(phase * TWO_PI * 5.0 + 0.4)
        # Subtle intake/muffler filtered air texture
        white = rng.uniform(-1.0, 1.0)
        lp = lp * 0.86 + white * 0.14
        # Gentle soft-clipping for warm tubular exhaust tone
        s = (pulse * 0.85 + sub + h2 + h3 + h4 + h5) * 0.58 + lp * 0.18
        raw[i] = math.tanh(s * 1.45)

    # Short periodic overlap crossfade across the final 660 samples so filtered noise wraps seamlessly
    xf = 660
    out = list(raw)
    for k in range(xf):
        t = k / xf
        # Hann-like smooth blend at index k using wrapped tail
        w_a = 0.5 * (1.0 - math.cos(t * math.pi))
        out[k] = raw[k] * w_a + raw[n - xf + k] * (1.0 - w_a)
    return normalize(out, peak=0.78)


def gen_horn() -> List[float]:
    """~0.34 s crisp dual-tone commuter horn (395 Hz + 495 Hz major third with brassy odd harmonics)."""
    dur = 0.34
    n = int(round(SR * dur))
    out = [0.0] * n
    f1, f2 = 395.0, 496.0
    for i in range(n):
        t = i / SR
        # Snappy 14 ms attack, steady hold, smooth 48 ms release
        if t < 0.014:
            env = t / 0.014
        elif t > dur - 0.048:
            env = max(0.0, (dur - t) / 0.048)
        else:
            env = 1.0
        env = env * env * (3.0 - 2.0 * env) if (t < 0.014 or t > dur - 0.048) else 1.0
        # Slight pitch settle in first 25 ms
        glide = 1.0 - 0.018 * math.exp(-t * 90.0)
        p1 = TWO_PI * f1 * glide * t
        p2 = TWO_PI * f2 * glide * t
        tone1 = math.sin(p1) + 0.42 * math.sin(2.0 * p1) + 0.28 * math.sin(3.0 * p1) + 0.14 * math.sin(4.0 * p1)
        tone2 = math.sin(p2) + 0.38 * math.sin(2.0 * p2) + 0.24 * math.sin(3.0 * p2) + 0.12 * math.sin(4.0 * p2)
        out[i] = math.tanh((tone1 + tone2) * 0.48) * env
    return normalize(out, peak=0.86)


def gen_start() -> List[float]:
    """~0.55 s electric self-starter whir (0..0.28 s) transitioning into ignition catch & settle."""
    dur = 0.55
    n = int(round(SR * dur))
    rng = random.Random(80550)
    out = [0.0] * n
    phase = 0.0
    whir_phase = 0.0
    lp = 0.0
    for i in range(n):
        t = i / SR
        white = rng.uniform(-1.0, 1.0)
        lp = lp * 0.80 + white * 0.20
        if t < 0.27:
            # Starter motor gear whir + 2 compression chugs
            whir_freq = 320.0 + 110.0 * math.sin(t * TWO_PI * 7.5)
            whir_phase += TWO_PI * whir_freq / SR
            chug = 0.55 + 0.45 * math.sin(t * TWO_PI * 7.5)
            env = min(1.0, t / 0.025)
            s = (0.45 * math.sin(whir_phase) + 0.20 * math.sin(2.0 * whir_phase) + 0.35 * lp) * chug * env
        else:
            # Engine catches -> brief blip to ~36 Hz -> settles toward 18 Hz idle
            u = (t - 0.27) / (dur - 0.27)
            fire_freq = 36.0 * math.exp(-u * 2.2) + 16.0
            phase += fire_freq / SR
            frac = phase - math.floor(phase)
            burst = math.exp(-u * 4.0) * 0.45
            pulse = math.exp(-frac * 8.5) * math.sin(frac * TWO_PI)
            body = 0.45 * math.sin(phase * TWO_PI) + 0.28 * math.sin(phase * TWO_PI * 2.0) + 0.14 * math.sin(phase * TWO_PI * 3.0)
            fade_out = 1.0 if t < dur - 0.06 else max(0.0, (dur - t) / 0.06)
            s = (pulse + body + lp * 0.25 + burst * lp) * fade_out
        out[i] = math.tanh(s * 1.35)
    return normalize(out, peak=0.84)


def encode_mono_ogg(out_path: str, samples: List[float], tmp_dir: str, quality: float = 3.0) -> None:
    pcm = array("h", (int(clamp(s) * 32767.0) for s in samples))
    wav_path = os.path.join(tmp_dir, "tmp.wav")
    with wave.open(wav_path, "wb") as wf:
        wf.setnchannels(1)
        wf.setsampwidth(2)
        wf.setframerate(SR)
        wf.writeframes(pcm.tobytes())
    subprocess.run(
        [
            "ffmpeg", "-y", "-hide_banner", "-loglevel", "error",
            "-i", wav_path,
            "-ar", str(SR), "-ac", "1",
            "-c:a", "libvorbis", "-q:a", f"{quality:.1f}",
            out_path,
        ],
        check=True,
    )
    with open(out_path, "rb") as f:
        if f.read(4) != b"OggS":
            raise RuntimeError(f"Invalid OggS header: {out_path}")


def main() -> None:
    if not shutil.which("ffmpeg"):
        raise SystemExit("ffmpeg with libvorbis is required.")
    os.makedirs(AUDIO_DIR, exist_ok=True)
    specs = [
        ("sfx_bike_engine.ogg", gen_engine_loop),
        ("sfx_bike_horn.ogg", gen_horn),
        ("sfx_bike_start.ogg", gen_start),
    ]
    with tempfile.TemporaryDirectory() as tmp:
        for name, fn in specs:
            samples = fn()
            out_path = os.path.join(AUDIO_DIR, name)
            encode_mono_ogg(out_path, samples, tmp)
            size = os.path.getsize(out_path)
            pcm_bytes = len(samples) * 2
            print(f"  {name:22s} -> {len(samples)/SR:.2f}s, {size:6d} bytes ogg ({pcm_bytes} bytes PCM)")


if __name__ == "__main__":
    main()
