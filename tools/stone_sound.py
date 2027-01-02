#!/usr/bin/env python3
"""Makes app/src/main/res/raw/stone.wav — a stone set down on a wooden board.

Synthesised here, so there is no recording to license: a tap of filtered noise,
the stone's short bright ring, and the board's low answer.
Needs numpy. Run from the repository root.
"""
import wave

import numpy as np

RATE = 44100
OUT = "app/src/main/res/raw/stone.wav"

t = np.arange(int(RATE * 0.16)) / RATE
rng = np.random.default_rng(8)


def ring(freq, decay_ms, gain, phase=0.0):
    return gain * np.sin(2 * np.pi * freq * t + phase) * np.exp(-t * 1000 / decay_ms)


def lowpass(x, cutoff):
    a = 1 - np.exp(-2 * np.pi * cutoff / RATE)
    y, out = 0.0, np.empty_like(x)
    for i, v in enumerate(x):
        y += a * (v - y)
        out[i] = y
    return out


noise = lowpass(rng.standard_normal(t.size), 3200) * np.exp(-t * 1000 / 2.2)
stone = ring(2350, 7, 0.30) + ring(3710, 4.5, 0.16, 0.7) + ring(1480, 9, 0.22, 0.3)
board = ring(415, 22, 0.50) + ring(248, 34, 0.42, 0.4) + ring(690, 14, 0.24, 1.1)
sound = lowpass(0.9 * noise + stone + board, 6500)

# No click at either end: half a millisecond in, the last 30 ms out.
sound *= np.minimum(t / 0.0005, 1) * np.minimum((t[-1] - t) / 0.03, 1)
sound *= 0.6 / np.abs(sound).max()

with wave.open(OUT, "wb") as f:
    f.setnchannels(1)
    f.setsampwidth(2)
    f.setframerate(RATE)
    f.writeframes((sound * 32767).astype("<i2").tobytes())
spec = np.abs(np.fft.rfft(sound))
freqs = np.fft.rfftfreq(sound.size, 1 / RATE)
print(OUT, "centroid %.0f Hz" % ((spec * freqs).sum() / spec.sum()),
      "-20 dB after %.0f ms" % (1000 * np.nonzero(np.abs(sound) > 0.06)[0][-1] / RATE))
