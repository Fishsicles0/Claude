#!/usr/bin/env python3
"""Makes the textures Evade Shaders ships (all computed here from scratch, no outside art). Needs numpy.

  textures/clouds.bin   64x64x64, 2 bytes per point (RG8), tiles in every direction.
                        R: billowy cloud shapes (smooth noise pushed up by cell noise), G: finer puffs for the edges
  textures/water.png    256x256, tiles. An ocean surface built from a wind-wave spectrum:
                        RG: slope of the surface (x, z), B: height, A: 255

Usage: python3 scripts/build-shader-textures.py    (same bytes every time)
"""
import pathlib, struct, zlib
import numpy as np

OUT = pathlib.Path(__file__).resolve().parent.parent / "shaders/evade-shaders/shaders/textures"


def perlin(n, cells, rng):
    """Tiling gradient noise on an n^3 grid with `cells` cells per side, about -1..1."""
    g = rng.normal(size=(cells, cells, cells, 3))
    g /= np.linalg.norm(g, axis=-1, keepdims=True)
    t = np.arange(n) * cells / n
    i, f = t.astype(int), t - t.astype(int)
    s = f * f * f * (f * (f * 6 - 15) + 10)
    out = np.zeros((n, n, n))
    for dz in (0, 1):
        for dy in (0, 1):
            for dx in (0, 1):
                gr = g[np.ix_((i + dz) % cells, (i + dy) % cells, (i + dx) % cells)]
                dot = gr[..., 0] * (f - dx)[None, None, :] + gr[..., 1] * (f - dy)[None, :, None] + gr[..., 2] * (f - dz)[:, None, None]
                w = [(1 - s, s)[d] for d in (dz, dy, dx)]
                out += dot * w[0][:, None, None] * w[1][None, :, None] * w[2][None, None, :]
    return out * 1.5


def worley(n, cells, rng):
    """Tiling cell noise: 1 at a cell's point, falling to 0 half way to the next."""
    pts = rng.random((cells, cells, cells, 3))
    t = np.arange(n) * cells / n
    i, f = t.astype(int), t - t.astype(int)
    best = np.full((n, n, n), 9.0)
    for dz in (-1, 0, 1):
        for dy in (-1, 0, 1):
            for dx in (-1, 0, 1):
                p = pts[np.ix_((i + dz) % cells, (i + dy) % cells, (i + dx) % cells)]
                d = ((p[..., 0] + dx - f[None, None, :]) ** 2 + (p[..., 1] + dy - f[None, :, None]) ** 2
                     + (p[..., 2] + dz - f[:, None, None]) ** 2)
                best = np.minimum(best, d)
    return np.clip(1 - np.sqrt(best), 0, 1)


def stretch(a, lo=0.5, hi=99.5):
    a0, a1 = np.percentile(a, [lo, hi])
    return np.clip((a - a0) / (a1 - a0), 0, 1)


def clouds():
    rng = np.random.default_rng(1999)
    n = 64
    smooth = sum(perlin(n, c, rng) * 0.5 ** k for k, c in enumerate((3, 6, 12)))
    smooth = stretch(smooth)
    puffs = worley(n, 5, rng) * 0.6 + worley(n, 10, rng) * 0.28 + worley(n, 20, rng) * 0.12
    puffs = stretch(puffs)
    shape = stretch(puffs + smooth * (1 - puffs) * 0.9 + smooth * 0.55)      # smooth masses with billowing sides
    fine = stretch(worley(n, 8, rng) * 0.55 + worley(n, 16, rng) * 0.3 + worley(n, 30, rng) * 0.15)
    # Spread values evenly so "how much sky is covered" maps straight onto a threshold.
    order = np.argsort(shape, axis=None)
    even = np.empty(shape.size)
    even[order] = np.linspace(0, 1, shape.size)
    shape = 0.65 * even.reshape(shape.shape) + 0.35 * shape
    rg = np.stack([shape, fine], -1)
    (OUT / "clouds.bin").write_bytes((rg * 255 + 0.5).astype("u1").tobytes())
    (OUT / "clouds.bin.mcmeta").write_text('{"texture":{"blur":true,"clamp":false}}\n')


def png(path, img):
    h, w, c = img.shape
    raw = b"".join(b"\0" + img[y].tobytes() for y in range(h))
    chunk = lambda t, d: struct.pack(">I", len(d)) + t + d + struct.pack(">I", zlib.crc32(t + d))
    path.write_bytes(b"\x89PNG\r\n\x1a\n" + chunk(b"IHDR", struct.pack(">IIBBBBB", w, h, 8, 6, 0, 0, 0))
                     + chunk(b"IDAT", zlib.compress(raw, 9)) + chunk(b"IEND", b""))


def water():
    rng = np.random.default_rng(42)
    n = 256
    k = np.fft.fftfreq(n, 1 / n)
    kx, kz = np.meshgrid(k, k)
    m = np.hypot(kx, kz)
    m[0, 0] = 1
    peak = 5.0                                                    # about 5 main waves across the tile
    along = (kx * 0.86 + kz * 0.51) / m                           # the wind's direction
    amp = np.exp(-(peak / m) ** 2 * 1.2) * m ** -2.15 * (0.35 + 0.65 * along ** 2) * np.exp(-(m / 70) ** 2)
    amp[0, 0] = 0
    spec = amp * (rng.normal(size=(n, n)) + 1j * rng.normal(size=(n, n)))
    height = np.fft.ifft2(spec)
    # Pull the surface towards the crests a little (sharper tops, wider troughs, as real waves have).
    h = height.real
    h = h / h.std()
    h = h + 0.22 * (h * h - 1)
    f = np.fft.fft2(h)
    sx = np.fft.ifft2(1j * kx * f).real
    sz = np.fft.ifft2(1j * kz * f).real
    s = max(np.percentile(abs(sx), 99.7), np.percentile(abs(sz), 99.7))
    enc = lambda a: np.clip(a * 127 + 127.5, 0, 255).astype("u1")
    img = np.stack([enc(sx / s), enc(sz / s), enc(h / 3.2), np.full((n, n), 255, "u1")], -1)
    png(OUT / "water.png", img)
    (OUT / "water.png.mcmeta").write_text('{"texture":{"blur":true,"clamp":false}}\n')


if __name__ == "__main__":
    OUT.mkdir(exist_ok=True)
    clouds()
    water()
    for p in sorted(OUT.iterdir()):
        print(p.name, p.stat().st_size)
