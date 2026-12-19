#!/usr/bin/env python3
"""
Milestone 8 Step 9 synthesized audio generator for Amar Gram (আমার গ্রাম).
Generates 2 compact offline Ogg Vorbis SFX clips (22,050 Hz mono, <1 MB PCM each):
  - app/src/main/assets/audio/sfx_pet_dog.ogg : friendly playful double bark
  - app/src/main/assets/audio/sfx_pet_cat.ogg : gentle melodic meow + soft purr
"""

from __future__ import annotations

import math
import os
import random
import struct
import subprocess
import tempfile
import wave

SCRIPT_DIR = os.path.dirname(os.path.abspath(__file__))
AUDIO_DIR = os.path.normpath(os.path.join(SCRIPT_DIR, "..", "app", "src", "main", "assets", "audio"))
SR = 22050


def _write_ogg(samples: list[float], out_path: str) -> None:
    os.makedirs(AUDIO_DIR, exist_ok=True)
    peak = max((abs(s) for s in samples), default=1.0)
    scale = 0.88 / max(peak, 1e-4)
    pcm = bytearray()
    for s in samples:
        v = max(-32767, min(32767, int(s * scale * 32767.0)))
        pcm.extend(struct.pack("<h", v))
    with tempfile.NamedTemporaryFile(suffix=".wav", delete=False) as tf:
        wav_path = tf.name
    try:
        with wave.open(wav_path, "wb") as wf:
            wf.setnchannels(1)
            wf.setsampwidth(2)
            wf.setframerate(SR)
            wf.writeframes(bytes(pcm))
        subprocess.run(
            ["ffmpeg", "-y", "-loglevel", "error", "-i", wav_path,
             "-c:a", "libvorbis", "-q:a", "2", "-ar", str(SR), "-ac", "1", out_path],
            check=True,
        )
    finally:
        if os.path.exists(wav_path):
            os.remove(wav_path)
    print(f"Generated {out_path} ({len(samples)/SR:.2f}s, {os.path.getsize(out_path)} bytes ogg, {len(pcm)} bytes PCM)")


def synth_dog_bark() -> list[float]:
    dur = 0.72
    n = int(SR * dur)
    out = [0.0] * n
    rng = random.Random(901)
    # Two friendly upbeat barks ("woof-woof!")
    barks = [(0.04, 0.19, 290.0, 440.0), (0.34, 0.22, 320.0, 490.0)]
    for start_t, length, f_lo, f_hi in barks:
        phase = 0.0
        phase2 = 0.0
        i0 = int(start_t * SR)
        il = int(length * SR)
        for k in range(il):
            idx = i0 + k
            if idx >= n:
                break
            u = k / il
            env = math.sin(min(1.0, u / 0.18) * math.pi * 0.5) * math.exp(-u * 3.1)
            pitch = f_lo + (f_hi - f_lo) * math.sin(min(1.0, u * 1.45) * math.pi)
            phase += 2.0 * math.pi * pitch / SR
            phase2 += 2.0 * math.pi * (pitch * 2.03) / SR
            breath = (rng.random() * 2.0 - 1.0) * 0.28 * math.exp(-u * 4.5)
            tone = 0.68 * math.sin(phase) + 0.28 * math.sin(phase2) + 0.14 * math.sin(phase * 3.0)
            out[idx] += (tone + breath) * env
    return out


def synth_cat_meow() -> list[float]:
    dur = 0.96
    n = int(SR * dur)
    out = [0.0] * n
    rng = random.Random(902)
    phase = 0.0
    for i in range(n):
        t = i / SR
        if t < 0.64:
            u = t / 0.64
            env = math.sin(u * math.pi) ** 0.72
            f = 540.0 + 300.0 * math.sin(u * math.pi * 0.92) - 120.0 * u * u
            phase += 2.0 * math.pi * f / SR
            meow = (
                0.62 * math.sin(phase)
                + 0.28 * math.sin(phase * 2.0 + 0.3)
                + 0.12 * math.sin(phase * 3.0)
                + (rng.random() * 2.0 - 1.0) * 0.06
            )
            out[i] += meow * env * 0.85
        # Soft purr tail (0.52..0.96s)
        if t > 0.48:
            pu = (t - 0.48) / 0.48
            penv = math.sin(min(1.0, pu) * math.pi) * 0.32
            mod = 0.55 + 0.45 * math.sin(2.0 * math.pi * 24.0 * t)
            purr = math.sin(2.0 * math.pi * 54.0 * t) * 0.6 + (rng.random() * 2.0 - 1.0) * 0.35
            out[i] += purr * mod * penv
    return out


def main() -> None:
    _write_ogg(synth_dog_bark(), os.path.join(AUDIO_DIR, "sfx_pet_dog.ogg"))
    _write_ogg(synth_cat_meow(), os.path.join(AUDIO_DIR, "sfx_pet_cat.ogg"))


if __name__ == "__main__":
    main()
