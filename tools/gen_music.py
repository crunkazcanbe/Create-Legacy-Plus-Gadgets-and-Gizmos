#!/usr/bin/env python3
"""Six own chiptune tracks for the Gadgets & Gizmos music discs (G&G's real tracks are ARR - these are ours).
Deterministic: a seeded chord progression + arpeggio + square-wave lead + triangle bass + noise drums, ~75 s each,
mono 32 kHz -> Ogg Vorbis (ffmpeg libvorbis q3) in assets/createlegacygizmos/sounds/records/."""
import os
import subprocess
import tempfile
import wave

import numpy as np

SR = 32000
OUT = os.path.join(os.path.dirname(os.path.abspath(__file__)), '..', 'src', 'main', 'resources', 'assets', 'createlegacygizmos', 'sounds', 'records')
# (name, seed, bpm, root midi, mode intervals, progression degrees)
MAJOR, MINOR, DORIAN, MIXO = [0, 2, 4, 5, 7, 9, 11], [0, 2, 3, 5, 7, 8, 10], [0, 2, 3, 5, 7, 9, 10], [0, 2, 4, 5, 7, 9, 10]
TRACKS = [('2232', 1, 138, 57, MINOR, [0, 5, 2, 6]), ('alveoli_alveolar', 2, 112, 60, DORIAN, [0, 3, 0, 4]),
          ('dregs_daggers', 3, 150, 52, MINOR, [0, 6, 5, 4]), ('kinetic_currency', 4, 126, 62, MAJOR, [0, 4, 5, 3]),
          ('twisted_alive', 5, 144, 55, MIXO, [0, 6, 3, 0]), ('unplug_the_earth', 6, 100, 58, MINOR, [0, 2, 5, 4])]


def hz(m): return 440.0 * 2 ** ((m - 69) / 12)


def env(n, a=0.005, r=0.08):
    e = np.ones(n)
    na, nr = max(1, int(a * SR)), max(1, int(r * SR))
    e[:na] = np.linspace(0, 1, na)
    e[-nr:] *= np.linspace(1, 0, nr)
    return e


def square(f, n, duty=0.5):
    t = np.arange(n) / SR
    return np.where((t * f) % 1 < duty, 1.0, -1.0)


def tri(f, n):
    t = np.arange(n) / SR
    return 2 * np.abs(2 * ((t * f) % 1) - 1) - 1


def track(seed, bpm, root, mode, prog):
    rng = np.random.default_rng(seed)
    beat = 60 / bpm
    bars = 32
    n = int(bars * 4 * beat * SR)
    mix = np.zeros(n + SR)
    def scale(deg, octave=0):
        return root + mode[deg % 7] + 12 * (deg // 7 + octave)
    # a 2-bar motif reused with variations (gives the tune its identity)
    motif = [int(x) for x in rng.integers(0, 8, 16)]
    rhythm = rng.choice([0.5, 0.5, 0.25, 1.0], 16)
    for bar in range(bars):
        chord = prog[bar % len(prog)]
        t0 = bar * 4 * beat
        section = bar // 8                                  # A A' B A''
        # bass (triangle) on beats
        for b in range(4):
            m = scale(chord, -2) if b % 2 == 0 else scale(chord + 4, -2)
            s, l = int((t0 + b * beat) * SR), int(beat * 0.9 * SR)
            mix[s:s + l] += 0.32 * tri(hz(m), l) * env(l, 0.004, 0.05)
        # arpeggio (12.5 % square) in 16ths
        if section != 2 or bar % 2 == 0:
            for k in range(16):
                m = scale(chord + [0, 2, 4, 7][k % 4], 1 if section == 3 else 0)
                s, l = int((t0 + k * beat / 4) * SR), int(beat / 4 * 0.8 * SR)
                mix[s:s + l] += 0.08 * square(hz(m), l, 0.125) * env(l, 0.002, 0.03)
        # lead (50 % square) plays the motif, transposed by the chord, varied per section
        if bar % 8 not in (7,) and section != 0 or bar >= 4:
            tt = t0
            for k in range(8):
                i = (bar % 2) * 8 + k
                dur = float(rhythm[i]) * beat
                if tt + dur > t0 + 4 * beat:
                    break
                deg = motif[i] + chord + (2 if section == 2 else 0)
                if rng.random() < 0.12 * section:
                    deg += int(rng.integers(-2, 3))
                s, l = int(tt * SR), int(dur * 0.92 * SR)
                vib = 1 + 0.004 * np.sin(2 * np.pi * 5.5 * np.arange(l) / SR)
                f = hz(scale(deg, 1))
                ph = np.cumsum(f * vib / SR)
                mix[s:s + l] += 0.13 * np.where(ph % 1 < 0.5, 1.0, -1.0) * env(l, 0.004, 0.06)
                tt += dur
        # drums: noise snare on 2 and 4, short kick on 1 and 3, hats in 8ths
        for b in range(4):
            s = int((t0 + b * beat) * SR)
            if b % 2 == 0:
                l = int(0.12 * SR)
                f = np.linspace(150, 45, l)
                mix[s:s + l] += 0.45 * np.sin(2 * np.pi * np.cumsum(f) / SR) * np.linspace(1, 0, l) ** 2
            else:
                l = int(0.1 * SR)
                mix[s:s + l] += 0.16 * rng.uniform(-1, 1, l) * np.linspace(1, 0, l) ** 2
            for h in (0, 0.5):
                sh, lh = int((t0 + (b + h) * beat) * SR), int(0.025 * SR)
                mix[sh:sh + lh] += 0.05 * rng.uniform(-1, 1, lh) * np.linspace(1, 0, lh)
    mix = mix[:n]
    fade = int(2.5 * SR)
    mix[-fade:] *= np.linspace(1, 0, fade)
    mix /= max(1e-6, np.max(np.abs(mix))) / 0.85
    return (mix * 32767).astype(np.int16)


if __name__ == '__main__':
    os.makedirs(OUT, exist_ok=True)
    for name, seed, bpm, root, mode, prog in TRACKS:
        pcm = track(seed, bpm, root, mode, prog)
        with tempfile.NamedTemporaryFile(suffix='.wav', delete=False) as f:
            w = wave.open(f.name, 'wb'); w.setnchannels(1); w.setsampwidth(2); w.setframerate(SR); w.writeframes(pcm.tobytes()); w.close()
            dst = os.path.join(OUT, name + '.ogg')
            subprocess.run(['ffmpeg', '-y', '-loglevel', 'error', '-i', f.name, '-c:a', 'libvorbis', '-q:a', '3', dst], check=True)
            os.unlink(f.name)
        print(name, '%.0f s' % (len(pcm) / SR), os.path.getsize(dst) // 1024, 'KB')
