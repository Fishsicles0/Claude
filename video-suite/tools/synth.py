"""Evade's own sounds: every drum, bass, chord and click here is made from maths, so there is nothing to license.
A small stereo synth toolkit; tools/music.py arranges it."""
import numpy as np
from scipy.signal import butter, sosfilt, sosfiltfilt, fftconvolve
SR = 48000
rng = np.random.default_rng(7)

def t(sec): return np.arange(int(sec * SR)) / SR
def filt(x, f, kind='low', order=2):
    f = np.clip(np.asarray(f, float) / (SR / 2), 1e-4, .999)
    return sosfilt(butter(order, f, btype=kind, output='sos'), x, axis=0)
def env(n, a, d, curve=5.):
    x = np.arange(n) / SR
    return np.minimum(1, x / max(a, 1e-4)) * np.exp(-np.maximum(0, x - a) * curve / d)
def st(x, w=0.): return np.stack([x * (1 - max(0, w)), x * (1 + min(0, w))], 1) if x.ndim == 1 else x
def widen(x, ms=11, amt=.5):
    d = int(ms * SR / 1000); y = np.concatenate([np.zeros(d), x[:-d]]) if len(x) > d else x
    return np.stack([x + amt * y, x - amt * y], 1) / (1 + amt * .5)
def sweep(f0, f1, n, k=5.):
    x = np.arange(n) / n
    return np.cumsum(f1 + (f0 - f1) * np.exp(-x * k)) * 2 * np.pi / SR
def saw(f, n, ph=0.):      # band-limited saw (polyBLEP)
    dt = f / SR; p = (ph + np.arange(n) * dt) % 1.
    y = 2 * p - 1
    m = p < dt; q = p[m] / dt; y[m] -= q + q - q * q - 1
    m = p > 1 - dt; q = (p[m] - 1) / dt; y[m] -= q * q + q + q + 1
    return y
def note(m): return 440. * 2 ** ((m - 69) / 12)

def reverb(x, sec=1.6, bright=5200, pre=.012, mix=.25):
    n = int(sec * SR)
    ir = rng.standard_normal((n, 2)) * np.exp(-np.arange(n) / SR * 6.2 / sec)[:, None]
    ir = filt(filt(ir, bright), 260, 'high')
    ir = np.concatenate([np.zeros((int(pre * SR), 2)), ir]); ir /= np.sqrt((ir ** 2).sum(0)).max()
    w = np.stack([fftconvolve(x[:, c], ir[:, c]) for c in (0, 1)], 1)
    y = np.zeros_like(w); y[:len(x)] = x
    return y + mix * w

# ---- drums
def kick():
    n = int(.34 * SR); b = np.sin(sweep(165, 47, n, 9)) * env(n, .001, .30, 5)
    c = filt(rng.standard_normal(n), 3500, 'high') * env(n, .0003, .006)
    return st(np.tanh(1.7 * b) * .95 + .16 * c)
def clap():
    n = int(.30 * SR); x = rng.standard_normal((n, 2)); e = np.zeros(n)
    for d, g in ((0, .7), (.009, .6), (.019, .9)):
        i = int(d * SR); e[i:] += g * env(n - i, .0004, .012 if d < .019 else .15, 5)
    y = filt(filt(x, 1100, 'high'), 9500) * e[:, None]
    s = np.sin(sweep(240, 185, n, 9)) * env(n, .001, .08)
    return y * .42 + st(s) * .28
def hat(open_=False, w=0.):
    n = int((.22 if open_ else .05) * SR); x = filt(rng.standard_normal(n), 8200, 'high', 4)
    return st(x * env(n, .0005, .16 if open_ else .028), w) * .30
def rim():
    n = int(.06 * SR); x = np.sin(2 * np.pi * 1720 * t(.06)[:n]) + .6 * np.sin(2 * np.pi * 2510 * t(.06)[:n])
    return st(x * env(n, .0003, .018), .25) * .22

# ---- tones
def bass(m, sec, drive=1.6, cut=420):
    n = int(sec * SR); f = note(m)
    x = np.sin(2 * np.pi * f * np.arange(n) / SR) * .9 + filt(saw(f, n) + saw(f * 1.004, n, .3), cut) * .35
    e = np.minimum(1, np.arange(n) / (.006 * SR)) * np.minimum(1, (n - np.arange(n)) / (.02 * SR))
    return st(np.tanh(drive * x * e) * .62)
def stab(ms, sec, cut=2600, dec=.32):
    n = int(sec * SR); L = np.zeros(n); R = np.zeros(n)
    for m in ms:
        for k, d in enumerate((-.09, -.03, .04, .1)):
            s = saw(note(m + d), n, rng.random())
            L += s * (1 - .25 * (k % 2)); R += s * (.75 + .25 * (k % 2))
    x = np.stack([L, R], 1) / (len(ms) * 4)
    e = env(n, .003, dec, 5)
    a = filt(x, cut, order=2); b = filt(x, cut * .33)
    m_ = np.exp(-np.arange(n) / SR * 9)[:, None]
    return (a * m_ + b * (1 - m_)) * e[:, None] * 1.5
def pluck(m, sec=.5, w=0.):
    n = int(sec * SR); f = note(m); x = np.arange(n) / SR
    y = np.sin(2 * np.pi * f * x + 1.6 * np.exp(-x * 22) * np.sin(2 * np.pi * f * 3 * x)) + .25 * np.sin(2 * np.pi * 2 * f * x) * np.exp(-x * 14)
    return st(y * env(n, .002, .34, 5), w) * .30
def pad(ms, sec, cut=900):
    n = int(sec * SR); o = np.zeros((n, 2))
    for m in ms:
        for d, w in ((-.07, -.6), (0, 0), (.06, .6)): o += st(saw(note(m + d), n, rng.random()), w)
    e = np.minimum(1, np.arange(n) / (.5 * SR)) * np.minimum(1, (n - np.arange(n)) / (.35 * SR))
    return filt(o / (3 * len(ms)), cut) * e[:, None]

# ---- transitions and interface
def riser(sec):
    n = int(sec * SR); k = np.arange(n) / n; x = rng.standard_normal((n, 2)); o = np.zeros((n, 2)); B = 24
    for b in range(B):               # a rising band of noise
        i, j = b * n // B, min(n, (b + 1) * n // B + 1200)
        s = filt(x[max(0, i - 2400):j], [300 * 24 ** (b / B), min(20000, 900 * 18 ** (b / B))], 'band')[i - max(0, i - 2400):]
        w = np.ones(j - i); f = min(1200, len(w)); w[:f] *= np.linspace(0, 1, f) if b else 1; w[-f:] *= np.linspace(1, 0, f) if b < B - 1 else 1
        o[i:j] += s * w[:, None]
    return o * (k ** 2.4)[:, None] * .5
def impact(sec=1.6, f0=95, f1=34):
    n = int(sec * SR); s = np.sin(sweep(f0, f1, n, 5)) * env(n, .001, sec * .8, 5)
    c = filt(rng.standard_normal((n, 2)), 1900) * env(n, .0006, .16)[:, None]
    return reverb(st(np.tanh(1.5 * s)) * .9 + c * .32, 1.2, 3000, mix=.22)
def whoosh(sec=.42, lo=500, hi=5200, rev=False):
    n = int(sec * SR); k = np.arange(n) / n; x = rng.standard_normal((n, 2)); o = np.zeros((n, 2)); B = 14
    for b in range(B):
        i, j = b * n // B, min(n, (b + 1) * n // B + 500); u = np.sin(np.pi * (b + .5) / B); c = lo + (hi - lo) * u
        i0 = max(0, i - 1200); s = filt(x[i0:j], [c * .6, min(21000, c * 1.6)], 'band')[i - i0:]
        w = np.ones(j - i); f = min(500, len(w)); w[:f] *= np.linspace(0, 1, f) if b else 1; w[-f:] *= np.linspace(1, 0, f) if b < B - 1 else 1
        o[i:j] += s * w[:, None]
    e = np.sin(np.pi * k ** (1.6 if not rev else .6)) ** 2
    pan = np.stack([1 - k * .7, .3 + k * .7], 1)
    return o * e[:, None] * pan * .55
def tick(f=3100, g=1.):          # glass tap
    n = int(.09 * SR); x = np.arange(n) / SR
    y = sum(a * np.sin(2 * np.pi * f * r * x) * np.exp(-x * d) for a, r, d in ((1, 1, 70), (.5, 2.71, 120), (.3, 4.9, 190)))
    y += .5 * filt(rng.standard_normal(n), 5000, 'high') * np.exp(-x * 900)
    return st(y) * .16 * g
def key(seed=0):                  # mechanical switch: down click + bottom-out
    r = np.random.default_rng(seed); n = int(.12 * SR); x = np.arange(n) / SR; y = np.zeros(n)
    for d, f, g, k in ((0, 3900, .5, 650), (.012 + r.uniform(0, .004), 1500, .9, 230), (.014, 420 * r.uniform(.9, 1.15), .8, 90)):
        i = int(d * SR); m = n - i
        y[i:] += g * (np.sin(2 * np.pi * f * x[:m]) * .4 + filt(r.standard_normal(m), [f * .6, min(20000, f * 1.9)], 'band') * 1.4) * np.exp(-x[:m] * k)
    return st(y, r.uniform(-.2, .2)) * .42
def toggle(on=True):
    a = tick(1800 if on else 1500, .8); b = tick(2700 if on else 1100, 1.); n = int(.045 * SR)
    o = np.zeros((n + len(b), 2)); o[:len(a)][:] += a[:len(o)]; o[n:] += b
    return o
def glassbreak():
    n = int(1.3 * SR); o = np.zeros((n, 2))
    for i in range(70):
        s = int(rng.exponential(.13) * SR)
        if s >= n - 4000: continue
        f = rng.uniform(2400, 9800); m = min(n - s, int(.25 * SR)); x = np.arange(m) / SR
        o[s:s + m] += st(np.sin(2 * np.pi * f * x) * np.exp(-x * rng.uniform(25, 90)), rng.uniform(-.8, .8)) * rng.uniform(.02, .11)
    c = filt(rng.standard_normal((n, 2)), 3000, 'high') * env(n, .0006, .09)[:, None] * .5
    return reverb(o + c, 1.0, 9000, mix=.2)

class Mix:
    def __init__(s, sec): s.n = int(sec * SR); s.b = {}
    def bus(s, name): return s.b.setdefault(name, np.zeros((s.n, 2)))
    def add(s, name, x, at, g=1.):
        i = int(round(at * SR)); b = s.bus(name)
        if i < 0: x = x[-i:]; i = 0
        m = min(len(x), s.n - i)
        if m > 0: b[i:i + m] += x[:m] * g
    def duck(s, name, kicks, depth=.7, rel=.2):
        g = np.ones(s.n)
        for k in kicks:
            i = int(k * SR); m = min(int(rel * 2 * SR), s.n - i)
            if m > 0: g[i:i + m] = np.minimum(g[i:i + m], 1 - depth * np.exp(-np.arange(m) / SR * 3.2 / rel))
        s.b[name] = s.bus(name) * g[:, None]
    def out(s, path, gains, lufs=-14.):
        import subprocess, wave
        x = sum(s.b[k] * gains.get(k, 1.) for k in s.b)
        x = sosfiltfilt(butter(2, 28 / (SR / 2), 'high', output='sos'), x, axis=0)
        x = np.tanh(x * 1.05) / np.tanh(1.05); f = int(.012 * SR); x[-f:] *= np.linspace(1, 0, f)[:, None]
        x /= np.abs(x).max() / .89
        raw = path + '.raw.wav'
        with wave.open(raw, 'wb') as w:
            w.setnchannels(2); w.setsampwidth(2); w.setframerate(SR); w.writeframes((x * 32767).astype('<i2').tobytes())
        import json, re, os
        r = subprocess.run(['ffmpeg', '-hide_banner', '-i', raw, '-af', f'loudnorm=I={lufs}:TP=-1.2:LRA=9:print_format=json', '-f', 'null', '-'], capture_output=True, text=True).stderr
        j = json.loads(re.search(r'\{[^{}]*\}\s*$', r[:r.rfind('}') + 1]).group(0))
        subprocess.run(['ffmpeg', '-loglevel', 'error', '-y', '-i', raw, '-af', f"volume={lufs - float(j['input_i']):.2f}dB,alimiter=limit=0.87:level=false:attack=2:release=60", '-ar', '48000', '-c:a', 'pcm_s16le', path], check=True)
        os.remove(raw); print(path, 'was', j['input_i'], 'LUFS')
