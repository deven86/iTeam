#!/usr/bin/env python3
# "Wonders of the World" Home screen theme: ten scenes from dawn to night, as layer lists.
# One source for both apps: writes iTeam/Features/Rewards/WonderSpecs.swift and android/.../WonderSpecs.kt.
#   python3 tools/wonders.py            -> write the two spec files
#   python3 tools/wonders.py preview D  -> also paint every scene to PNGs in folder D (needs pycairo)
#   python3 tools/wonders.py guide F    -> also paint the ten-scene picture for the user guide to file F
#
# Stage: 100 units wide, the horizon is y = 0, up is negative. A layer is "op params… [path]".
# Paths: M L Q C Z with absolute numbers, commas between numbers, no spaces.
import math, random, sys, os

def f(v):
    s = ('%.2f' % v).rstrip('0').rstrip('.')
    return '0' if s in ('-0', '') else s

K = 0.5523
class P:
    def __init__(s, tf=None): s.o = []; s.tf = tf
    def _p(s, x, y):
        if s.tf: x, y = s.tf(x, y)
        return f(x) + ',' + f(y)
    def M(s, x, y): s.o.append('M' + s._p(x, y)); return s
    def L(s, x, y): s.o.append('L' + s._p(x, y)); return s
    def Q(s, a, b, x, y): s.o.append('Q' + s._p(a, b) + ',' + s._p(x, y)); return s
    def C(s, a, b, c, d, x, y): s.o.append('C' + s._p(a, b) + ',' + s._p(c, d) + ',' + s._p(x, y)); return s
    def Z(s): s.o.append('Z'); return s
    def rect(s, x, y, w, h): return s.M(x, y).L(x + w, y).L(x + w, y + h).L(x, y + h).Z()
    def poly(s, pts):
        s.M(*pts[0])
        for p in pts[1:]: s.L(*p)
        return s.Z()
    def ell(s, cx, cy, rx, ry):
        s.M(cx + rx, cy)
        s.C(cx + rx, cy + K * ry, cx + K * rx, cy + ry, cx, cy + ry)
        s.C(cx - K * rx, cy + ry, cx - rx, cy + K * ry, cx - rx, cy)
        s.C(cx - rx, cy - K * ry, cx - K * rx, cy - ry, cx, cy - ry)
        s.C(cx + K * rx, cy - ry, cx + rx, cy - K * ry, cx + rx, cy)
        return s.Z()
    def arch(s, x, yb, w, h):          # round-topped opening standing on yb
        r = w / 2; t = yb - h
        s.M(x, yb).L(x, t + r).C(x, t + r - K * r, x + r - K * r, t, x + r, t).C(x + r + K * r, t, x + w, t + r - K * r, x + w, t + r)
        return s.L(x + w, yb).Z()
    def parch(s, x, yb, w, h):         # pointed (Mughal) arch
        r = w / 2; t = yb - h; sh = min(h, w * 0.9)
        s.M(x, yb).L(x, t + sh).C(x, t + sh * 0.38, x + r * 0.5, t + sh * 0.16, x + r, t)
        s.C(x + w - r * 0.5, t + sh * 0.16, x + w, t + sh * 0.38, x + w, t + sh)
        return s.L(x + w, yb).Z()
    def dome(s, cx, yb, hw, h, bulge=1.0):   # onion dome sitting on yb, half-width hw at the base
        b = hw * bulge
        s.M(cx - hw, yb).C(cx - hw - b * 0.42, yb - h * 0.14, cx - hw - b * 0.30, yb - h * 0.46, cx - hw * 0.72, yb - h * 0.62)
        s.C(cx - hw * 0.42, yb - h * 0.76, cx - hw * 0.12, yb - h * 0.84, cx, yb - h)
        s.C(cx + hw * 0.12, yb - h * 0.84, cx + hw * 0.42, yb - h * 0.76, cx + hw * 0.72, yb - h * 0.62)
        s.C(cx + hw + b * 0.30, yb - h * 0.46, cx + hw + b * 0.42, yb - h * 0.14, cx + hw, yb)
        return s.Z()
    def s(s): return ''.join(s.o)

def smooth(pts, step=1.5):
    """Catmull-Rom through pts, sampled about every `step` units in x."""
    out = []
    n = len(pts)
    for i in range(n - 1):
        p0 = pts[max(i - 1, 0)]; p1 = pts[i]; p2 = pts[i + 1]; p3 = pts[min(i + 2, n - 1)]
        m = max(2, int(abs(p2[0] - p1[0]) / step))
        for j in range(m):
            t = j / m; t2 = t * t; t3 = t2 * t
            x = 0.5 * ((2 * p1[0]) + (-p0[0] + p2[0]) * t + (2 * p0[0] - 5 * p1[0] + 4 * p2[0] - p3[0]) * t2 + (-p0[0] + 3 * p1[0] - 3 * p2[0] + p3[0]) * t3)
            y = 0.5 * ((2 * p1[1]) + (-p0[1] + p2[1]) * t + (2 * p0[1] - 5 * p1[1] + 4 * p2[1] - p3[1]) * t2 + (-p0[1] + 3 * p1[1] - 3 * p2[1] + p3[1]) * t3)
            out.append((x, y))
    out.append(pts[-1])
    return out

def interp(table, x):
    for (x0, y0), (x1, y1) in zip(table, table[1:]):
        if x0 <= x <= x1: return y0 + (y1 - y0) * (x - x0) / (x1 - x0)
    return table[0][1] if x < table[0][0] else table[-1][1]

class Scene:
    def __init__(s, slug, name, start): s.slug = slug; s.name = name; s.start = start; s.L = []
    def add(s, *a): s.L.append(' '.join(x if isinstance(x, str) else f(x) for x in a)); return s
    def mon(s, col, path, a=1): return s.add('mon', col, a, path.s() if isinstance(path, P) else path)
    def shape(s, col, path, a=1): return s.add('shape', col, a, path.s() if isinstance(path, P) else path)
    def line(s, col, wd, path, a=1): return s.add('line', col, a, wd, path.s() if isinstance(path, P) else path)

LEFT, RIGHT = -90, 190        # shapes that must reach the edges of a wide screen span this much

# ---------------------------------------------------------------- small builders
def band(pts, up, down):
    """A strip following pts: `up` above and `down` below the line."""
    return P().poly([(x, y - up) for x, y in pts] + [(x, y + down) for x, y in reversed(pts)])

def under(pts, floor=3):
    return P().poly(list(pts) + [(pts[-1][0], floor), (pts[0][0], floor)])

def pine(S, cx, yb, h, col):
    p = P()
    for i in range(3):
        w = h * (0.52 - i * 0.11); y0 = yb - h * (0.12 + i * 0.26)
        p.poly([(cx - w, y0), (cx + w, y0), (cx, y0 - h * 0.42)])
    p.rect(cx - h * 0.04, yb - h * 0.14, h * 0.08, h * 0.16)
    S.shape(col, p)

def umbrella_pine(S, cx, yb, h, trunk, c1, c2):
    S.shape(trunk, P().poly([(cx - 0.35, yb), (cx + 0.35, yb), (cx + 0.55, yb - h * 0.55), (cx + 0.2, yb - h * 0.9), (cx - 0.2, yb - h * 0.9), (cx - 0.05, yb - h * 0.55)]))
    S.shape(c1, P().ell(cx, yb - h, h * 0.42, h * 0.13).ell(cx - h * 0.2, yb - h * 0.93, h * 0.26, h * 0.1).ell(cx + h * 0.22, yb - h * 0.94, h * 0.25, h * 0.1))
    S.shape(c2, P().ell(cx - h * 0.05, yb - h * 1.05, h * 0.3, h * 0.09).ell(cx + h * 0.16, yb - h * 1.02, h * 0.2, h * 0.07))

def cypress(S, cx, yb, h, col):
    S.shape(col, P().M(cx - h * 0.1, yb).C(cx - h * 0.16, yb - h * 0.5, cx - h * 0.06, yb - h * 0.9, cx, yb - h).C(cx + h * 0.06, yb - h * 0.9, cx + h * 0.16, yb - h * 0.5, cx + h * 0.1, yb).Z())

def tree(S, cx, yb, h, trunk, c1, c2, rng):
    S.shape(trunk, P().rect(cx - h * 0.04, yb - h * 0.5, h * 0.08, h * 0.5))
    p = P(); q = P()
    for i in range(5):
        a = rng.random() * 6.28; r = h * 0.2 * rng.random()
        p.ell(cx + math.cos(a) * r, yb - h * 0.68 + math.sin(a) * r * 0.7, h * (0.2 + 0.08 * rng.random()), h * (0.17 + 0.06 * rng.random()))
    for i in range(3):
        q.ell(cx - h * 0.1 + h * 0.12 * i * rng.random(), yb - h * (0.78 + 0.06 * rng.random()), h * 0.12, h * 0.09)
    S.shape(c1, p); S.shape(c2, q, 0.8)

def skyline(rng, x0, x1, hmin, hmax, wmin, wmax, spire=0.0, roof=False):
    p = P(); x = x0
    while x < x1:
        w = wmin + (wmax - wmin) * rng.random(); h = hmin + (hmax - hmin) * rng.random() ** 1.6
        p.rect(x, -h, w, h + 0.6)
        if roof: p.poly([(x - 0.1, -h), (x + w + 0.1, -h), (x + w * 0.85, -h - 0.9), (x + w * 0.15, -h - 0.9)])
        if rng.random() < spire: p.poly([(x + w * 0.35, -h), (x + w * 0.65, -h), (x + w * 0.5, -h - 2 - 3 * rng.random())])
        x += w + 0.15 * rng.random()
    return p

# ---------------------------------------------------------------- 1. Great Wall of China — dawn
def great_wall():
    S = Scene('wall', 'Great Wall of China', 5.0)
    S.add('sky', '4F5FA0', 'F2A3A2', 'FFDDB0', 0.6)
    S.add('stars', 22, 0.35)
    S.add('orb', 57, -19, 60, -33, 6, 'FFF3C8', 'FFB061', 36, 0.85, 'sun')
    S.add('clouds', 3, -46, -34, 0.35, 'FFD9D0', 0.5, 3.0)
    S.add('ridge', 'E3C3D6', -23, 6, 0.045, 0.6, 1, 0.3)
    S.add('ridge', 'CFA9C6', -17, 5, 0.07, 2.1, 1, 0.5)
    S.add('mist', 'FFF1E6', 0.32, -15, 5, 0.10)
    far = smooth([(LEFT, -12), (-50, -18), (-20, -13), (4, -21), (20, -15), (36, -24), (50, -17), (70, -27), (86, -19), (104, -25), (130, -16), (160, -22), (RIGHT, -14)])
    S.shape('B48FB6', under(far))
    S.shape('C9A5C6', band(far, 0, 3.2), 0.55)
    S.shape('8F6C98', band(far, 0.75, 0.15))
    S.line('F6CDB4', 0.14, P().poly([(x, y - 0.75) for x, y in far]).s()[:-1], 0.9)
    p = P()
    for cx, cy in [(-50, -18), (4, -21), (36, -24), (70, -27), (104, -25), (160, -22)]:
        p.rect(cx - 1.1, cy - 3.0, 2.2, 3.4).rect(cx - 1.4, cy - 3.5, 2.8, 0.6)
    S.shape('8F6C98', p)
    S.add('mist', 'FFF1E6', 0.36, -9, 6, 0.07)
    near = smooth([(LEFT, -8), (-60, -14), (-35, -9), (-12, -17), (8, -10), (24, -19), (39, -12), (52, -25), (66, -14), (80, -20), (96, -11), (112, -18), (135, -10), (160, -16), (RIGHT, -9)], 1.7)
    S.shape('6A4770', under(near, 6))
    S.shape('8A5F86', band(near, 0, 4.2), 0.5)
    S.shape('533659', band(near, 2.5, 0.5))
    S.line('F8C9A6', 0.36, P().poly([(x, y - 2.5) for x, y in near]).s()[:-1], 0.95)
    p = P()
    for i, (x, y) in enumerate(near):
        if i % 2 == 0: p.rect(x - 0.4, y - 3.3, 0.8, 0.9)
    S.shape('533659', p)
    for cx, cy in [(-60, -14), (-12, -17), (24, -19), (52, -25), (80, -20), (112, -18), (160, -16)]:
        w, h = 5.4, 7.2
        S.shape('4A2F52', P().rect(cx - w / 2, cy - h, w, h + 1.5).rect(cx - w / 2 - 0.6, cy - h - 1.2, w + 1.2, 1.2))
        q = P()
        for k in range(4): q.rect(cx - w / 2 - 0.6 + k * (w + 1.2) / 3.5, cy - h - 1.9, (w + 1.2) / 7, 0.75)
        S.shape('4A2F52', q)
        S.shape('F2B894', P().rect(cx + w / 2 - 0.8, cy - h, 0.8, h).rect(cx + w / 2 - 0.2, cy - h - 1.2, 0.8, 1.2), 0.9)
        S.shape('2B1A33', P().arch(cx - 0.7, cy - h + 4.2, 1.4, 2.2))
        S.shape('FFD9A8', P().arch(cx - 0.45, cy - h + 4.1, 0.9, 1.6), 0.55)
    S.add('ground', '4B3257', '241830')
    S.add('ridge', '3A2646', 2.5, 2.2, 0.06, 1.0, 1, 1.4)
    for cx, h in [(3, 9), (8, 12), (13, 8), (88, 10), (93, 13), (98, 9)]: pine(S, cx, 5.5, h, '2A1B35')
    S.add('ridge', '2A1B35', 6.5, 1.8, 0.05, 2.5, 1, 2.0)
    S.add('flock', 'long', 7, '3B2748', -41, -33, 2.0, 27, 17, -1, 1)
    S.add('flock', 'bird', 5, '6A4770', -30, -24, 0.9, 19, 13, 1, 5)
    return S

# ---------------------------------------------------------------- 2. Machu Picchu — early morning
def machu_picchu():
    S = Scene('machu', 'Machu Picchu', 6.5)
    rng = random.Random(2)
    S.add('sky', '4F9BDD', 'A9D8F4', 'E8F6EC', 0.6)
    S.add('orb', 16, -33, 24, -45, 5, 'FFF7D6', 'FFE9A6', 26, 0.7, 'sun')
    S.add('clouds', 3, -50, -40, 0.5, 'FFFFFF', 0.8, 2.8)
    S.add('ridge', 'B4D2D0', -27, 9, 0.06, 0.4, 1, 0.3)
    S.add('ridge', '8FBBB0', -17, 8, 0.085, 2.6, 1, 0.5)
    S.add('mist', 'FFFFFF', 0.45, -16, 5, 0.08)
    S.shape('6FA78E', under(smooth([(80, 2), (96, -14), (112, -27), (130, -34), (150, -37), (170, -33), (RIGHT, -28)]), 3))
    S.shape('5C9A6E', under(smooth([(LEFT, -36), (-50, -33), (-20, -25), (0, -17), (14, -10), (26, -4), (34, 2)]), 3))
    hp = smooth([(30, 2), (35, -10), (39, -17), (42.5, -20.5), (45.5, -19), (49, -12), (54, -4), (57, 2)], 1.0)
    S.shape('4A8A62', under(hp)); S.shape('3A7552', P().poly([(42.5, -20.5), (45.5, -19), (49, -12), (54, -4), (57, 2), (46, 2), (44.5, -9)]))
    wp = smooth([(46, 2), (51, -9), (55.5, -21), (59.5, -33), (63, -41.5), (66.2, -45.6), (69, -44.2), (72, -37.5), (76, -27), (81.5, -15), (88, -4), (92, 2)], 0.9)
    S.shape('3E7C5B', under(wp))
    S.shape('2E6448', P().poly([(66.2, -45.6), (69, -44.2), (72, -37.5), (76, -27), (81.5, -15), (88, -4), (92, 2), (72, 2), (70.5, -12), (68.5, -22), (69.5, -32), (67, -39)]))
    S.shape('5A9A72', P().poly([(60.5, -34), (63.2, -41), (65, -40), (63.4, -33), (61.5, -26), (59, -22)]).poly([(55, -18), (57.5, -24), (59, -20), (57, -12), (54, -9)]), 0.8)
    S.shape('A9BDAC', P().poly([(64.6, -43), (66.2, -45.6), (67.4, -44.4), (66.6, -41.5), (65.2, -40.8)]).poly([(67.5, -36), (69, -38.5), (70.2, -35), (69, -32.5)]), 0.75)
    S.add('clouds', 2, -33, -24, 0.45, 'FFFFFF', 0.72, 2.4)
    S.add('mist', 'FFFFFF', 0.5, -12.5, 4.5, 0.11)
    plat = smooth([(-12, 2), (-2, -5), (10, -9), (24, -11.2), (38, -10.6), (50, -8), (58, -4.5), (66, 2)], 1.0)
    S.shape('7DB86B', under(plat))
    S.shape('93C97C', band(plat, 0, 1.6), 0.7)
    t = P()
    for k in range(5):
        y = -1.6 - k * 1.7; x0 = -8 + k * 3.2; x1 = 20 - k * 1.4
        t.rect(x0, y, x1 - x0, 0.42)
    for k in range(4):
        y = -1.2 - k * 1.5; x0 = 50 - k * 2.2; x1 = 63 - k * 2.6
        t.rect(x0, y, x1 - x0, 0.4)
    S.shape('D2CBB0', t, 0.95)
    h1 = P(); h2 = P(); h3 = P()
    for (x, y, w, h, g) in [(20, -11.0, 3.2, 2.0, 1), (24.2, -11.2, 2.6, 1.7, 0), (27.6, -11.1, 3.4, 2.3, 1), (31.8, -10.9, 2.4, 1.6, 0), (34.8, -10.7, 3.2, 2.1, 1), (38.8, -10.3, 2.6, 1.7, 1),
                            (42.2, -9.7, 3.0, 1.9, 0), (46, -8.9, 2.6, 1.8, 1), (22, -8.2, 2.8, 1.6, 0), (26, -8.3, 3.2, 1.8, 1), (30.4, -8.1, 2.6, 1.5, 0), (34, -7.9, 3.0, 1.7, 1), (38.4, -7.4, 2.8, 1.6, 0)]:
        h1.rect(x, y - h, w, h)
        if g: h2.poly([(x, y - h), (x + w, y - h), (x + w / 2, y - h - 1.0)])
        h3.poly([(x + w * 0.38, y), (x + w * 0.62, y), (x + w * 0.57, y - h * 0.62), (x + w * 0.43, y - h * 0.62)])
    S.shape('DCD5C0', h1); S.shape('C6BEA6', h2); S.shape('5F5E4C', h3)
    S.shape('F3EEE0', P().rect(14.6, -11.55, 1.5, 0.75).rect(15.8, -12.9, 0.36, 1.5).rect(15.7, -13.2, 0.75, 0.42).rect(14.7, -10.85, 0.2, 0.75).rect(15.75, -10.85, 0.2, 0.75))
    S.add('ground', '5E9E5E', '2B5C3C')
    S.add('ridge', '4E8E52', 3.5, 1.6, 0.07, 0.5, 1, 1.4)
    S.add('ridge', '3F7A47', 7.5, 2.0, 0.05, 2.2, 1, 2.0)
    S.add('wheel', 69, -41, 15, 4.5, '26332C', 3.0, 34)
    S.add('flock', 'bird', 6, '2F4A3A', -31, -22, 1.0, 21, 13, 1, 3)
    return S

# ---------------------------------------------------------------- 3. Statue of Liberty — morning
def liberty():
    S = Scene('liberty', 'Statue of Liberty', 8.5)
    rng = random.Random(3)
    S.add('sky', '3A8FDC', '8CC8F4', 'E4F3FF', 0.62)
    S.add('orb', 20, -40, 33, -49, 5, 'FFFBE6', 'FFF0B0', 26, 0.7, 'sun')
    S.add('clouds', 4, -47, -27, 0.5, 'FFFFFF', 0.9, 2.8)
    S.shape('A9C6E2', skyline(rng, LEFT, RIGHT, 1.5, 9.5, 1.6, 4.2, 0.14), 0.85)
    S.shape('93B5D8', skyline(rng, LEFT, RIGHT, 0.8, 5, 2, 5), 0.8)
    S.add('ground', '4C9BD6', '1B4A82')
    S.add('reflect', 0.24)
    S.add('ripple', 'FFFFFF', 0.4)
    isl = P()
    for i in range(22): isl.ell(25.5 + i * 2.33 + rng.random(), -2.5 - rng.random() * 0.9, 1.7, 1.4)
    S.mon('3E7F4F', isl)
    S.mon('4F9160', P().poly([(23, 0.5), (24.5, -1.6), (28, -2.6), (72, -2.6), (75.5, -1.6), (77, 0.5)]))
    S.mon('D2C4A8', P().rect(22.5, -0.9, 55, 1.5))
    S.mon('B9A98A', P().rect(22.5, -0.1, 55, 0.7))
    S.mon('DDCDAA', P().poly([(36.5, -2.6), (38.6, -6.3), (61.4, -6.3), (63.5, -2.6)]).poly([(34.5, -2.6), (38.2, -4.6), (38.6, -2.6)]).poly([(65.5, -2.6), (61.8, -4.6), (61.4, -2.6)]))
    S.mon('C4B08A', P().poly([(50, -6.3), (61.4, -6.3), (63.5, -2.6), (50, -2.6)]).poly([(65.5, -2.6), (61.8, -4.6), (61.4, -2.6)]))
    S.mon('E6D8B8', P().rect(42.8, -8.5, 14.4, 2.2))
    S.mon('DFCFAC', P().poly([(44.4, -8.5), (55.6, -8.5), (54.3, -19.2), (45.7, -19.2)]))
    S.mon('C6B38E', P().poly([(50, -8.5), (55.6, -8.5), (54.3, -19.2), (50, -19.2)]))
    S.mon('8C7A5A', P().rect(47.2, -16.4, 1.0, 3.0).rect(49.5, -16.4, 1.0, 3.0).rect(51.8, -16.4, 1.0, 3.0))
    S.mon('EFE3C8', P().rect(44.9, -20.1, 10.2, 0.9).rect(44.4, -11.4, 11.2, 0.5))
    S.mon('DFCFAC', P().rect(46.2, -21.7, 7.6, 1.6)); S.mon('C6B38E', P().rect(50, -21.7, 3.8, 1.6))
    S.mon('5FA691', P().rect(46.9, -22.3, 6.2, 0.6))
    body = [(45.9, -22.3), (46.7, -28), (47.2, -33.5), (47.3, -36.7), (46.1, -40.3), (45.8, -44.4), (45.9, -45.1), (47.0, -45.1), (47.5, -41.1), (48.7, -39.0),
            (49.1, -39.5), (50.8, -39.5), (51.1, -39.0), (52.6, -38.3), (53.8, -36.1), (54.3, -33.5), (53.3, -31.7), (53.7, -28), (54.6, -22.3)]
    S.mon('71BBA5', P().poly(body))
    S.mon('529C88', P().poly([(50.4, -39.2), (51.1, -39.0), (52.6, -38.3), (53.8, -36.1), (54.3, -33.5), (53.3, -31.7), (53.7, -28), (54.6, -22.3), (50.9, -22.3), (51.3, -30)]))
    S.mon('7CC4AE', P().ell(49.95, -41.0, 1.12, 1.45)); S.mon('529C88', P().M(50.2, -42.45).C(51.2, -42.2, 51.2, -39.8, 50.2, -39.55).Z(), 0.8)
    S.mon('4A917E', P().poly([(52.3, -36.9), (54.7, -35.8), (54.2, -31.5), (52.0, -32.5)]))
    S.line('3F8573', 0.17, P().M(48.2, -35.2).L(47.5, -22.6).M(49.4, -34).L(49.3, -22.6).M(51.6, -31.2).L(52.5, -22.6).M(47.6, -36.4).L(52.6, -30.6), 0.8)
    rays = P()
    for a in (-66, -44, -22, 0, 22, 44, 66):
        r = math.radians(a - 90); cx, cy = 49.95, -41.6
        dx, dy = math.cos(r), math.sin(r); nx, ny = -dy * 0.24, dx * 0.24
        rays.poly([(cx + dx * 0.7 + nx, cy + dy * 0.7 + ny), (cx + dx * 0.7 - nx, cy + dy * 0.7 - ny), (cx + dx * 2.9, cy + dy * 2.9)])
    S.mon('71BBA5', rays)
    S.mon('5FA691', P().rect(48.8, -42.2, 2.3, 0.42))
    S.mon('5FA691', P().rect(45.95, -47.2, 1.0, 2.2).rect(45.35, -47.6, 2.2, 0.5))
    S.mon('FFD35A', P().M(45.85, -47.6).C(45.4, -48.8, 46.15, -49.3, 46.45, -50.6).C(46.8, -49.3, 47.5, -48.8, 47.05, -47.6).Z())
    S.add('lamp', 46.45, -48.8, 5.5, 'FFE08A', 0.6, 3)
    S.add('sail', 3, 2.5, 11, 0.45, 'FFFFFF', 2.6)
    S.add('flock', 'bird', 6, 'FFFFFF', -43, -31, 0.95, 16, 11, -1, 2)
    S.add('swarm', 5, 76, -34, 15, 6, 'FFFFFF', 0.8)
    return S

# ---------------------------------------------------------------- 4. Chichén Itzá — late morning
def chichen():
    S = Scene('chichen', 'Chichén Itzá', 10.5)
    rng = random.Random(4)
    S.add('sky', '1F86DE', '74C0F5', 'D9F1FF', 0.6)
    S.add('orb', 72, -50, 60, -52, 4.6, 'FFFBE0', 'FFF3B0', 24, 0.65, 'sun')
    S.add('clouds', 4, -46, -26, 0.45, 'FFFFFF', 0.92, 3.0)
    S.add('ridge', '4C9A5E', -8, 1.6, 0.55, 1.0, 1, 0.5)
    S.add('ridge', '388A50', -5.5, 1.4, 0.8, 2.4, 1, 0.7)
    for cx, h in [(-30, 15), (-12, 13), (2, 16), (11, 12), (89, 13), (98, 16), (112, 14), (130, 15)]:
        tree(S, cx, 0.5, h, '5A4630', '2C7443', '3F8F58', rng)
    S.add('ground', '86C266', '3A7A3D')
    S.shape('CDBC8E', P().poly([(44.5, 0), (55.5, 0), (66, 16), (34, 16)]), 0.55)
    n = 9; th = 3.0
    for i in range(n):
        yb = -i * th; yt = yb - th; a = 27 - i * 2.05; b = a - 0.95
        S.mon('E8DAB4' if i % 2 == 0 else 'DFCFA6', P().poly([(50 - a, yb), (50 + a, yb), (50 + b, yt), (50 - b, yt)]))
        S.mon('F6ECCC', P().rect(50 - b - 0.2, yt, 2 * b + 0.4, 0.42))
        S.mon('B9A77C', P().rect(50 - b, yt + 0.42, 2 * b, 0.3), 0.55)
        q = P(); m = max(2, int((a - 5.2) / 2.3))
        for side in (-1, 1):
            for k in range(m):
                x0 = 50 + side * (5.4 + k * (a - 6.6) / m); w = (a - 6.6) / m * 0.66
                q.rect(x0 if side > 0 else x0 - w, yb - 2.1, w, 1.3)
        S.mon('CDBB8E', q, 0.75)
    S.mon('000000', P().poly([(54.4, 0), (77, 0), (58.6, -27), (54.4, -27)]), 0.07)
    S.mon('F1E6C6', P().poly([(45.6, 0), (54.4, 0), (53.8, -27), (46.2, -27)]))
    st = P()
    for k in range(1, 27): y = -k * 27 / 27.0; hw = 4.4 - 0.6 * k / 27; st.M(50 - hw + 0.7, y).L(50 + hw - 0.7, y)
    S.line('BBA97C', 0.13, st, 0.9)
    S.mon('D6C69C', P().poly([(45.6, 0), (46.4, 0), (46.9, -27), (46.2, -27)]).poly([(54.4, 0), (53.6, 0), (53.1, -27), (53.8, -27)]))
    S.mon('C9B88C', P().rect(44.7, -1.5, 1.6, 1.5).rect(53.7, -1.5, 1.6, 1.5))
    S.mon('E3D5AE', P().rect(43.2, -33.2, 13.6, 6.2))
    S.mon('F6ECCC', P().rect(42.8, -34.0, 14.4, 0.9).rect(42.8, -30.2, 14.4, 0.45))
    S.mon('D3C39A', P().rect(43.2, -35.0, 13.6, 1.0))
    S.mon('5A4E34', P().rect(48.2, -30.2, 3.6, 3.2))
    S.mon('E3D5AE', P().rect(49.2, -30.2, 0.45, 3.2).rect(50.35, -30.2, 0.45, 3.2))
    S.mon('C4B287', P().rect(44.4, -33.0, 2.6, 2.2).rect(53.0, -33.0, 2.6, 2.2), 0.7)
    S.add('motes', 9, 'FFE066,FF8FB3,FFFFFF,FFB347', 0.95, -4, 5, 0.42, 0.9)
    S.add('flock', 'bird', 3, 'E5483A,F2B01E,2E7BE0', -36, -24, 1.5, 15, 10, 1, 4)
    S.add('flock', 'bird', 4, '2C5C3E', -44, -38, 0.8, 23, 14, -1, 8)
    return S

# ---------------------------------------------------------------- 5. Leaning Tower of Pisa — midday
def pisa():
    S = Scene('pisa', 'Leaning Tower of Pisa', 12.5)
    rng = random.Random(5)
    S.add('sky', '2F92E8', '86C9F8', 'E6F5FF', 0.6)
    S.add('orb', 38, -52, 52, -53, 4.6, 'FFFDF0', 'FFF6C8', 24, 0.6, 'sun')
    S.add('clouds', 4, -45, -24, 0.42, 'FFFFFF', 0.95, 3.2)
    S.add('ridge', 'B4D6A2', -8.5, 3, 0.06, 0.8, 1, 0.3)
    S.add('ridge', '97C484', -5, 2.2, 0.1, 2.2, 1, 0.5)
    for cx, h in [(-40, 9), (-22, 11), (-6, 8), (108, 10), (126, 12), (150, 9)]: cypress(S, cx, -3, h, '5E9A62')
    # the cathedral, to the left and a little behind
    S.shape('E9E1D0', P().rect(14, -11, 30, 11.5))
    S.shape('F3EDDF', P().rect(17, -15.6, 24, 4.7))
    S.shape('C9A58A', P().poly([(16.4, -15.6), (41.6, -15.6), (40.6, -17.4), (17.4, -17.4)]).rect(13.6, -11.7, 30.8, 0.7))
    S.shape('F8F4EA', P().rect(9.6, -13.2, 6.6, 13.7).poly([(9.6, -13.2), (16.2, -13.2), (12.9, -18)]))
    ar = P()
    for k in range(13): ar.arch(17.2 + k * 2.0, -1.2, 1.2, 5.2)
    for k in range(10): ar.arch(18.6 + k * 2.2, -12.0, 1.0, 2.6)
    for r_ in range(4):
        for k in range(4): ar.arch(10.3 + k * 1.4, -2.0 - r_ * 2.9, 0.8, 2.0)
    S.shape('B7AC96', ar, 0.7)
    S.shape('DCD1BC', P().M(31.6, -17.4).C(31.6, -22, 34, -24.6, 36, -24.8).C(38, -24.6, 40.4, -22, 40.4, -17.4).Z())
    S.shape('C7BBA4', P().M(36, -24.8).C(38, -24.6, 40.4, -22, 40.4, -17.4).L(38, -17.4).C(38.2, -21, 37.4, -23.6, 36, -24.8).Z())
    S.shape('DCD1BC', P().rect(35.6, -26.2, 0.8, 1.5))
    S.shape('E4DCCB', P().rect(31, -18.4, 10, 1.1))
    # the tower: drawn upright, then leaned 4 degrees
    a = math.radians(4.0); cx0, cy0 = 68.5, 0.4
    tf = lambda x, y: (cx0 + x * math.cos(a) - y * math.sin(a), cy0 + x * math.sin(a) + y * math.cos(a))
    T = lambda: P(tf)
    S.shape('2E6B45', P().ell(64, 1.2, 9, 1.2), 0.25)
    S.shape('E6DFD0', T().rect(-5.2, -0.7, 10.4, 0.7))
    S.shape('F5F1E7', T().rect(-4.7, -5.6, 9.4, 4.9))
    g = T()
    for k in range(5): g.arch(-4.0 + k * 1.68, -0.9, 1.25, 3.9)
    S.shape('CFC6B3', g)
    levels = [(-5.6 - i * 4.0) for i in range(6)]
    for i, yb in enumerate(levels):
        S.shape('F5F1E7', T().rect(-4.3, yb - 4.0, 8.6, 4.0))
        arc = T()
        for k in range(8): arc.arch(-4.0 + k * 1.012, yb - 0.55, 0.78, 3.0)
        S.shape('A0957F', arc)
        S.shape('FFFFFF', T().rect(-4.75, yb - 0.5, 9.5, 0.5))
    yb = levels[-1] - 4.0
    S.shape('FFFFFF', T().rect(-4.75, yb - 0.5, 9.5, 0.5))
    S.shape('F1ECE0', T().rect(-3.3, yb - 4.9, 6.6, 4.4))
    bl = T()
    for k in range(3): bl.arch(-2.7 + k * 1.95, yb - 0.9, 1.5, 3.2)
    S.shape('8E846F', bl)
    S.shape('FFFFFF', T().rect(-3.7, yb - 5.4, 7.4, 0.5))
    S.shape('000000', T().rect(1.3, yb - 5.4, 2.0, 4.9).rect(1.9, yb - 0.5, 2.4, -yb + 0.5 - 5.6).rect(2.1, -5.6, 2.6, 4.9), 0.10)
    S.shape('FFFFFF', T().rect(-3.3, yb - 4.9, 0.9, 4.4).rect(-4.3, yb, 1.3, -yb - 5.6).rect(-4.7, -5.6, 1.4, 4.9), 0.28)
    S.line('B9B09C', 0.12, T().M(0, yb - 5.4).L(0, yb - 7.6), 1)
    S.add('ground', '7CC460', '3A8743')
    for cx, h in [(88, 15), (93, 19), (98.5, 14)]: cypress(S, cx, 1.0, h, '2D6A44')
    umbrella_pine(S, 4, 1.0, 13, '5A4630', '2F6B45', '3F8256')
    S.add('flock', 'bird', 7, 'FFFFFF', -43, -31, 1.2, 17, 11, 1, 6)
    S.add('swarm', 4, 44, -30, 12, 4, 'F4F4F4', 1.0)
    return S

# ---------------------------------------------------------------- 6. Colosseum — afternoon
def colosseum():
    S = Scene('colosseum', 'Colosseum', 14.5)
    rng = random.Random(6)
    S.add('sky', '3D90DE', 'A6D4F4', 'FDE9C8', 0.6)
    S.add('orb', 27, -41, 17, -29, 5.2, 'FFF6D0', 'FFE09A', 30, 0.75, 'sun')
    S.add('clouds', 4, -47, -30, 0.4, 'FFF6EA', 0.9, 3.0)
    S.add('ridge', 'C9C2A8', -5, 1.6, 0.12, 1.1, 0.8, 0.4)
    S.shape('BFB497', skyline(rng, LEFT, RIGHT, 1.2, 4.2, 2.4, 5.5, 0.05, True), 0.8)
    S.add('ground', 'DCC69E', '8A7250')
    cx, R, H, st = 50.0, 34.0, 25.6, 6.4
    th = [math.radians(-78 + i * 12) for i in range(14)]
    xs = [cx + R * math.sin(t) for t in th]
    bulge = lambda x, lvl: 1.1 * (lvl / 4.0) * math.cos(math.asin(max(-1, min(1, (x - cx) / R))))
    top = lambda x, lvl: -(lvl * st) - bulge(x, lvl)
    split = xs[8]                                    # the tall outer ring stands to the left of this
    edge = [(x, top(x, 4)) for x in [xs[0] + (split - xs[0]) * k / 30 for k in range(31)]]
    S.mon('E8CBA2', P().poly([(xs[0], 0.3)] + edge + [(split, 0.3)]))
    inner = [(x, top(x, 2.35) + (rng.random() - 0.5) * 1.3) for x in [split + (xs[-1] - split) * k / 18 for k in range(19)]]
    S.mon('C6A077', P().poly([(split, 0.3)] + inner + [(xs[-1], 0.3)]))
    S.mon('B38C64', P().poly([(xs[11], 0.3), (xs[11], top(xs[11], 2.3)), (xs[-1], top(xs[-1], 2.2)), (xs[-1], 0.3)]), 0.6)
    S.mon('DDBB90', P().poly([(split - 0.2, 0.3), (split - 0.2, top(split, 4)), (split + 1.4, top(split, 3.6)), (split + 6.6, top(split + 6.6, 2.1)), (split + 6.6, 0.3)]))
    for lvl in range(3):
        col = '5E3E2B' if lvl == 0 else '7B553B'
        q = P(); q2 = P()
        for i in range(13):
            x0, x1 = xs[i], xs[i + 1]; w = (x1 - x0)
            if w < 1.6: continue
            ax = x0 + w * 0.2; aw = w * 0.6; yb = top((x0 + x1) / 2, lvl) - 0.55
            if x1 <= split + 0.01: q.arch(ax, yb, aw, 4.7)
            elif lvl < 2 and x0 >= split + 6: q2.arch(ax, yb, aw, 4.5)
        S.mon(col, q); S.mon('4E3324' if lvl == 0 else '63432F', q2)
    S.mon('5E3E2B', P().arch(split + 1.4, -0.3, 3.4, 4.6).arch(split + 2.2, top(split + 3, 1) - 0.6, 2.4, 3.6))
    pil = P(); win = P()
    for i in range(14):
        x = xs[i]
        if x <= split + 0.01: pil.rect(x - 0.28, top(x, 4), 0.56, -top(x, 4) + 0.3)
    for i in range(8):
        x0, x1 = xs[i], xs[i + 1]; w = x1 - x0
        if w < 2.2: continue
        if i % 2 == 1: win.rect(x0 + w * 0.36, top((x0 + x1) / 2, 3) - 3.6, w * 0.28, 1.5)
    S.mon('F5DFBC', pil, 0.85); S.mon('6B4A33', win)
    for lvl in (1, 2, 3, 4):
        pts = [(x, top(x, lvl)) for x in [xs[0] + (split - xs[0]) * k / 30 for k in range(31)]]
        S.mon('F7E3C2', band(pts, 0.45 if lvl < 4 else 0.6, 0.12))
        S.mon('A98560', band([(x, y + 0.3) for x, y in pts], 0, 0.22), 0.5)
    for lvl in (1, 2):
        pts = [(x, top(x, lvl)) for x in [split + 6.6 + (xs[-1] - split - 6.6) * k / 12 for k in range(13)]]
        S.mon('DDBE96', band(pts, 0.38, 0.1))
    S.mon('000000', P().poly([(xs[5], 0.3), (xs[5], top(xs[5], 4)), (split, top(split, 4)), (split, 0.3)]), 0.07)
    S.mon('FFFFFF', P().poly([(xs[0], 0.3), (xs[0], top(xs[0], 4)), (xs[2], top(xs[2], 4)), (xs[2], 0.3)]), 0.14)
    umbrella_pine(S, 5.5, 0.8, 17, '5A4630', '2F6B45', '3F8256')
    umbrella_pine(S, 12.5, 0.8, 12, '5A4630', '2A6340', '3A7B50')
    umbrella_pine(S, 93.5, 0.8, 15, '5A4630', '2F6B45', '3F8256')
    umbrella_pine(S, -22, 0.8, 16, '5A4630', '2F6B45', '3F8256'); umbrella_pine(S, 121, 0.8, 18, '5A4630', '2F6B45', '3F8256')
    S.shape('C9B48C', P().poly([(30, 2), (70, 2), (96, 12), (4, 12)]), 0.45)
    S.add('swarm', 10, 50, -33, 27, 7, '3A3340', 0.95)
    S.add('flock', 'bird', 5, '4A3F4A', -45, -36, 0.9, 22, 13, -1, 7)
    return S

# ---------------------------------------------------------------- 7. Pyramids of Giza — golden hour
def giza():
    S = Scene('giza', 'Pyramids of Giza', 16.25)
    rng = random.Random(7)
    S.add('sky', '5879B8', 'FFC27A', 'FFE4AC', 0.55)
    S.add('orb', 25, -22, 17, -7, 6.6, 'FFF4C4', 'FF9A3D', 40, 0.85, 'sun')
    S.add('clouds', 3, -44, -30, 0.3, 'FFD0A0', 0.6, 3.2)
    S.add('ridge', 'F0C68A', -4, 1.6, 0.05, 0.7, 1, 0.3)
    def pyr(x0, x1, ax, ay, lit, shade, sp=0.63, cap=None):
        bx = x0 + (x1 - x0) * sp
        S.mon(lit, P().poly([(x0, 0.4), (bx, 0.4), (ax, ay)]))
        S.mon(shade, P().poly([(bx, 0.4), (x1, 0.4), (ax, ay)]))
        ln = P(); n = int(-ay / 1.5)
        for k in range(1, n):
            y = -k * 1.5; tt = y / ay
            ln.M(x0 + (ax - x0) * tt, y).L(bx + (ax - bx) * tt, y)
        S.line('B98548', 0.11, ln, 0.5)
        ln = P()
        for k in range(1, n):
            y = -k * 1.5; tt = y / ay
            ln.M(bx + (ax - bx) * tt, y).L(x1 + (ax - x1) * tt, y)
        S.line('7E4E22', 0.11, ln, 0.45)
        if cap:
            tt = 0.76
            pl = (x0 + (ax - x0) * tt, ay * tt); pm = (bx + (ax - bx) * tt, ay * tt + 0.5); pr = (x1 + (ax - x1) * tt, ay * tt)
            S.mon(cap[0], P().poly([pl, pm, (ax, ay)])); S.mon(cap[1], P().poly([pm, pr, (ax, ay)]))
    pyr(55, 104, 79, -33, 'EDBB74', 'B67A3E')
    pyr(23, 68, 45.5, -31, 'F0C07A', 'BC8142', cap=('FBE3B4', 'D6A56A'))
    pyr(4, 30, 17, -15.5, 'F3C682', 'C28848')
    S.add('ground', 'E6AE66', '8A5526')
    S.add('ridge', 'DCA056', 1.2, 1.6, 0.05, 2.0, 1, 1.0)
    S.add('caravan', 4, 3.3, 1.1, '4A2A14', 0.95, -1)
    S.add('ridge', 'C98A45', 6.5, 2.4, 0.04, 0.3, 1, 1.8)
    for cx, h, lean in [(88, 15, 1.6), (95, 11, -1.2)]:
        S.shape('4E3118', P().poly([(cx - 0.5, 7.5), (cx + 0.5, 7.5), (cx + lean + 0.3, 7.5 - h), (cx + lean - 0.3, 7.5 - h)]))
        fr = P(); tx, ty = cx + lean, 7.5 - h
        for k in range(7):
            an = math.radians(-170 + k * 27); L_ = 4.6 + (k % 2) * 0.8
            ex, ey = tx + math.cos(an) * L_, ty + math.sin(an) * L_ * 0.55 + 2.0
            fr.M(tx, ty).Q(tx + math.cos(an) * L_ * 0.55, ty + math.sin(an) * L_ * 0.9 - 0.6, ex, ey)
        S.line('3F4A22', 0.5, fr, 1)
    S.add('motes', 16, 'FFE9B8', 0.5, -5, 7, 0.34, 3.2)
    S.add('flock', 'bird', 4, '6B3F1C', -38, -28, 1.0, 24, 14, -1, 9)
    return S

# ---------------------------------------------------------------- 8. Eiffel Tower — sunset (unlit: its night lighting is not drawn)
def eiffel():
    S = Scene('eiffel', 'Eiffel Tower', 17.5)
    rng = random.Random(8)
    S.add('sky', '353A8A', 'E8608C', 'FFB45E', 0.58)
    S.add('stars', 26, 0.4)
    S.add('orb', 35, -13, 31, -2, 7, 'FFE9B0', 'FF7A3D', 46, 0.9, 'sun')
    S.add('clouds', 4, -44, -24, 0.32, 'FF9EC0', 0.5, 3.4)
    S.add('clouds', 2, -30, -18, 0.22, '7A3F8A', 0.4, 3.8)
    S.shape('6A3F7A', skyline(rng, LEFT, RIGHT, 1.5, 4.5, 2.2, 5, 0.06, True), 0.75)
    S.add('ground', 'B0608A', '241A44')
    S.add('reflect', 0.32)
    S.add('ripple', 'FFC27A', 0.55)
    D = '2A1C3D'
    OW = [(0, 15.5), (3, 13.0), (6, 11.0), (9, 9.4), (11.5, 8.4), (15, 6.6), (19, 5.3), (23, 4.4), (28, 3.3), (34, 2.3), (40, 1.5), (45, 1.0), (47, 0.9)]
    IW = [(0, 9.8), (3, 8.6), (6, 7.4), (9, 6.2), (10.6, 5.4), (12.6, 4.3), (16, 3.2), (19.5, 2.2), (22.2, 1.6)]
    ow = lambda y: interp(OW, y); iw = lambda y: interp(IW, y)
    S.mon('1E1430', skyline(rng, LEFT, RIGHT, 1.8, 4.4, 2.4, 5.5, 0.05, True))
    tr_ = P()
    for i in range(70): tr_.ell(LEFT + i * 4 + rng.random() * 2, -1.4 - rng.random() * 1.6, 2.2, 1.9)
    S.mon('160E26', tr_)
    edges = P(); braces = P()
    def seg(y0, y1, step, both):
        ys = []; y = y0
        while y < y1 - 0.01: ys.append(y); y += step
        ys.append(y1)
        for sgn in (-1, 1):
            edges.M(50 + sgn * ow(ys[0]), -ys[0])
            for y in ys[1:]: edges.L(50 + sgn * ow(y), -y)
            if both:
                edges.M(50 + sgn * iw(ys[0]), -ys[0])
                for y in ys[1:]: edges.L(50 + sgn * iw(y), -y)
            for a_, b_ in zip(ys, ys[1:]):
                i0 = iw(a_) if both else 0; i1 = iw(b_) if both else 0
                braces.M(50 + sgn * ow(a_), -a_).L(50 + sgn * i1, -b_).M(50 + sgn * i0, -a_).L(50 + sgn * ow(b_), -b_)
                braces.M(50 + sgn * ow(b_), -b_).L(50 + sgn * i1, -b_)
    seg(0, 10.6, 2.65, True); seg(12.6, 22.2, 2.4, True)
    S.line(D, 0.62, edges, 1); S.line(D, 0.3, braces, 1)
    edges = P(); braces = P()
    seg(24, 40, 2.0, False)
    S.line(D, 0.5, edges, 1); S.line(D, 0.24, braces, 1)
    S.mon(D, P().poly([(50 - ow(40), -40), (50 + ow(40), -40), (50 + ow(47), -47), (50 - ow(47), -47)]))
    S.line(D, 0.85, P().M(50 - 8.7, -2.6).Q(50, -16.6, 50 + 8.7, -2.6), 1)
    S.line(D, 0.3, P().M(50 - 7.4, -5.2).Q(50, -14.4, 50 + 7.4, -5.2), 1)
    S.mon(D, P().rect(40.8, -12.7, 18.4, 2.1).rect(41.4, -13.2, 17.2, 0.5).rect(44.9, -24.0, 10.2, 1.8).rect(45.3, -24.5, 9.4, 0.5))
    S.mon(D, P().rect(48.5, -48.4, 3.0, 1.4).M(48.9, -48.4).C(48.9, -49.6, 51.1, -49.6, 51.1, -48.4).Z().rect(49.84, -53.2, 0.32, 4))
    S.mon(D, P().rect(34, -1.6, 6.4, 1.9).rect(59.6, -1.6, 6.4, 1.9))
    for k in range(9): S.add('lamp', 4 + k * 11.5, -0.9, 2.0, 'FFD9A0', 0.55, 0)
    S.add('flock', 'bird', 9, '2A1C3D', -31, -17, 1.0, 20, 13, 1, 3)
    S.add('flock', 'bird', 5, '3A2550', -42, -34, 0.8, 29, 15, -1, 11)
    return S

# ---------------------------------------------------------------- 9. Petra — dusk, by candlelight
def petra():
    S = Scene('petra', 'Petra', 18.75)
    rng = random.Random(9)
    S.add('sky', '14133E', '3E2C6E', '8A4A7A', 0.7)
    S.add('stars', 70, 0.9)
    top = [(LEFT, -50)]; x = LEFT
    while x < RIGHT:
        x += 3 + rng.random() * 6; top.append((x, -45 - rng.random() * 8))
    S.shape('93463B', under(top, 4))
    S.shape('A85443', band(top, 0, 5), 0.5)
    g = P()
    for i in range(46):
        x = LEFT + rng.random() * (RIGHT - LEFT); y0 = -44 + rng.random() * 8; g.M(x, y0).L(x + rng.random() * 2 - 1, y0 + 8 + rng.random() * 26)
    S.line('5E2824', 0.35, g, 0.4)
    st = P()
    for i in range(7): y = -40 + i * 5.6 + rng.random() * 2; st.M(LEFT, y).L(RIGHT, y + rng.random() * 3 - 1.5)
    S.line('C8705A', 0.5, st, 0.22)
    S.shape('7A342D', P().rect(33, -43.5, 34, 44))
    S.shape('5A2424', P().rect(33, -43.5, 34, 2.6).rect(33, -43.5, 1.2, 44).rect(65.8, -43.5, 1.2, 44))
    LT, MD, SH = 'F0AC86', 'D98F6C', 'B46A4E'
    S.add('lamp', 50, -8, 30, 'FF9A4A', 0.30, 1.3)
    S.shape('9C4B3A', P().rect(35.6, -16, 28.8, 14.4))
    S.shape(MD, P().rect(35, -1.7, 30, 1.9)); S.shape(LT, P().rect(35, -1.9, 30, 0.4)); S.shape(SH, P().rect(43.6, -0.9, 12.8, 1.1))
    S.shape('2E1014', P().rect(48.2, -9.4, 3.6, 7.7)); S.shape(MD, P().rect(47.7, -9.9, 4.6, 0.5).rect(47.7, -9.9, 0.5, 8.2).rect(51.8, -9.9, 0.5, 8.2))
    S.shape('2E1014', P().rect(38.8, -7.6, 2.2, 5.9).rect(59.0, -7.6, 2.2, 5.9), 0.75)
    for cx in (37.4, 42.4, 47.0, 53.0, 57.6, 62.6):
        S.shape(LT, P().rect(cx - 0.85, -15.4, 1.7, 13.5)); S.shape(SH, P().rect(cx + 0.25, -15.4, 0.6, 13.5), 0.75)
        S.shape(LT, P().rect(cx - 1.2, -16.3, 2.4, 0.9).rect(cx - 1.15, -2.5, 2.3, 0.65))
    S.shape(MD, P().rect(35.4, -18.2, 29.2, 1.9)); S.shape(LT, P().rect(35.2, -18.6, 29.6, 0.5).rect(35.4, -17.0, 29.2, 0.3))
    S.shape(SH, P().rect(35.6, -24.4, 28.8, 5.8))
    S.shape(MD, P().poly([(40.2, -18.6), (59.8, -18.6), (50, -23.6)])); S.shape(SH, P().poly([(42.6, -19.2), (57.4, -19.2), (50, -22.8)]))
    S.shape(LT, P().poly([(40.2, -18.6), (50, -23.6), (50, -24.1), (39.6, -18.9)]).poly([(59.8, -18.6), (50, -23.6), (50, -24.1), (60.4, -18.9)]))
    S.shape(LT, P().rect(35.4, -25.0, 29.2, 0.6))
    S.shape('7A342D', P().rect(43.0, -35.4, 3.0, 10.4).rect(54.0, -35.4, 3.0, 10.4))
    for x0 in (36.0, 57.4):
        S.shape(MD, P().rect(x0, -34.6, 6.6, 9.6))
        S.shape(LT, P().rect(x0 + 0.3, -34.6, 1.1, 9.6).rect(x0 + 5.2, -34.6, 1.1, 9.6)); S.shape(SH, P().rect(x0 + 2.0, -33.4, 2.6, 7.6))
        S.shape(LT, P().rect(x0 - 0.3, -35.8, 7.2, 1.2).rect(x0 - 0.2, -25.6, 7.0, 0.6))
    S.shape(MD, P().poly([(35.7, -35.8), (42.9, -35.8), (42.9, -39.2)])); S.shape(MD, P().poly([(64.3, -35.8), (57.1, -35.8), (57.1, -39.2)]))
    S.shape(LT, P().poly([(35.7, -35.8), (42.9, -39.2), (42.9, -39.8), (35.2, -36.1)]).poly([(64.3, -35.8), (57.1, -39.2), (57.1, -39.8), (64.8, -36.1)]))
    S.shape(MD, P().rect(46.3, -34.4, 7.4, 9.4)); S.shape(SH, P().rect(50.6, -34.4, 3.1, 9.4), 0.6)
    S.shape(LT, P().rect(46.5, -34.4, 0.9, 9.4).rect(48.4, -34.4, 0.9, 9.4).rect(50.7, -34.4, 0.9, 9.4).rect(52.6, -34.4, 0.9, 9.4))
    S.shape(LT, P().rect(45.6, -35.6, 8.8, 1.2).rect(45.8, -25.6, 8.4, 0.6))
    S.shape(MD, P().M(45.8, -35.6).Q(48.6, -37.2, 50, -40.4).Q(51.4, -37.2, 54.2, -35.6).Z())
    S.shape(LT, P().ell(50, -41.5, 0.85, 1.15).rect(49.6, -40.6, 0.8, 0.5))
    S.add('lamp', 50, -2, 12, 'FFD27A', 0.4, 2.2)
    S.shape('3E181E', P().poly([(LEFT, -70), (6, -70), (13, -44), (9, -24), (15, -9), (11, 4), (LEFT, 4)]))
    S.shape('3E181E', P().poly([(RIGHT, -70), (94, -70), (87, -41), (91, -22), (85, -7), (89, 4), (RIGHT, 4)]))
    S.shape('5E2A2A', P().poly([(6, -70), (13, -44), (9, -24), (15, -9), (11, 4), (8.5, 4), (12, -9), (6.5, -24), (10, -44), (3.5, -70)]), 0.8)
    S.shape('5E2A2A', P().poly([(94, -70), (87, -41), (91, -22), (85, -7), (89, 4), (91.5, 4), (88, -7), (93.5, -22), (90, -41), (96.5, -70)]), 0.8)
    S.add('ground', '7A382E', '24101A')
    S.shape('B8684E', P().poly([(43, 0.2), (57, 0.2), (74, 20), (26, 20)]), 0.25)
    S.add('flames', 8, 31, 69, 1.4, 0.7, 'FFC76A')
    S.add('flames', 7, 24, 76, 4.2, 1.0, 'FFC76A')
    S.add('flames', 6, 16, 84, 8.6, 1.4, 'FFC76A')
    S.add('flames', 5, 8, 92, 15, 1.9, 'FFC76A')
    S.add('motes', 10, 'FFD9A0', 0.6, -26, 2, 0.3, 0.5)
    return S

# ---------------------------------------------------------------- 10. Taj Mahal — night
def taj():
    S = Scene('taj', 'Taj Mahal', 20.0)
    rng = random.Random(10)
    S.add('sky', '040820', '0D1A4C', '2B3C80', 0.66)
    S.add('stars', 120, 1.0)
    S.add('shoot', 37)
    S.add('orb', 80, -45, 72, -50, 5.6, 'F8F4E4', 'BFD0FF', 30, 0.55, 'moon')
    S.add('clouds', 2, -40, -28, 0.2, '4A5CA8', 0.18, 3.6)
    S.add('lamp', 50, -26, 34, '6F8CFF', 0.16, 0)
    S.add('ridge', '0A1238', -2.4, 0.9, 0.9, 1.3, 1, 0.4)
    S.add('ground', '18286E', '040820')
    S.add('reflect', 0.45)
    S.add('ripple', 'A9BCFF', 0.45)
    S.add('mist', 'BFD0FF', 0.10, 1.2, 3, 0.05)
    LT, MD, SH, DK, DD = 'F1F5FF', 'DCE5FA', 'B4C1E8', '8090C8', '4C5A94'
    # mosque and guest house at the sides
    for bx in (-20, 92):
        S.mon('141D4E', P().rect(bx, -9.5, 28, 9.5).dome(bx + 14, -9.5, 4.2, 6.5).dome(bx + 5, -9.5, 2.6, 4.2).dome(bx + 23, -9.5, 2.6, 4.2))
        S.mon('0C1338', P().parch(bx + 11.5, 0, 5, 7).parch(bx + 3.4, 0, 3.2, 5).parch(bx + 21.4, 0, 3.2, 5))
    cyp = P()
    for i in range(9): cyp.ell(9.5 - i * 1.0, -2.6, 0.9, 2.6 + (i % 3) * 0.6); cyp.ell(90.5 + i * 1.0, -2.6, 0.9, 2.6 + (i % 3) * 0.6)
    S.mon('081030', cyp)
    S.mon(SH, P().rect(14.5, -4.4, 71, 4.7)); S.mon(LT, P().rect(14.2, -4.7, 71.6, 0.5))
    pa = P()
    for k in range(22): pa.parch(16.2 + k * 3.12, -0.1, 1.9, 2.9)
    S.mon(DK, pa, 0.45)
    def minaret(cx, top, sc, lt, sh):
        yb = -4.7; h = (top - yb)
        w0, w1 = 1.55 * sc, 1.12 * sc
        S.mon(lt, P().poly([(cx - w0, yb), (cx + w0, yb), (cx + w1, top), (cx - w1, top)]))
        S.mon(sh, P().poly([(cx + w0 * 0.25, yb), (cx + w0, yb), (cx + w1, top), (cx + w1 * 0.25, top)]), 0.8)
        for fr in (0.33, 0.66, 1.0):
            y = yb + h * fr; w = (w0 + (w1 - w0) * fr) + 0.55 * sc
            S.mon(LT, P().rect(cx - w, y - 0.1 * sc, 2 * w, 0.55 * sc)); S.mon(DK, P().rect(cx - w * 0.9, y + 0.45 * sc, 1.8 * w, 0.3 * sc), 0.6)
        S.mon(lt, P().rect(cx - 0.95 * sc, top - 2.0 * sc, 1.9 * sc, 1.9 * sc))
        S.mon(DD, P().parch(cx - 0.72 * sc, top - 0.15 * sc, 0.6 * sc, 1.5 * sc).parch(cx + 0.12 * sc, top - 0.15 * sc, 0.6 * sc, 1.5 * sc), 0.8)
        S.mon(LT, P().rect(cx - 1.3 * sc, top - 2.35 * sc, 2.6 * sc, 0.35 * sc)); S.mon(lt, P().dome(cx, top - 2.35 * sc, 1.05 * sc, 2.3 * sc, 0.8))
        S.line(lt, 0.16 * sc, P().M(cx, top - 4.6 * sc).L(cx, top - 5.9 * sc), 1)
    minaret(28.5, -23.6, 0.82, 'C9D4F2', 'A9B7E0'); minaret(71.5, -23.6, 0.82, 'C9D4F2', 'A9B7E0')
    # the tomb
    S.mon(MD, P().rect(33, -20.8, 34, 16.2)); S.mon(SH, P().rect(61.8, -20.8, 5.2, 16.2)); S.mon('C7D2F2', P().rect(33, -20.8, 5.2, 16.2))
    S.mon(LT, P().rect(43.1, -24.6, 13.8, 20.0)); S.mon(MD, P().rect(43.7, -24.0, 12.6, 19.4), 0.5)
    S.mon(DK, P().parch(45.5, -4.6, 9.0, 16.2)); S.mon('97A6D8', P().parch(46.3, -4.6, 7.4, 14.8))
    S.mon(DD, P().parch(48.2, -4.6, 3.6, 6.4)); S.mon(DD, P().parch(48.5, -12.2, 3.0, 3.8), 0.7)
    sb = P()
    for x0 in (39.0, 58.0):
        for yb in (-5.4, -13.4): sb.parch(x0, yb, 3.0, 5.8)
    for x0 in (34.3, 63.0):
        for yb in (-5.4, -13.4): sb.parch(x0, yb, 2.7, 5.6)
    S.mon(DK, sb, 0.85)
    S.mon(LT, P().rect(32.6, -21.3, 34.8, 0.55).rect(33, -12.6, 10.1, 0.3).rect(56.9, -12.6, 10.1, 0.3))
    S.mon(LT, P().rect(42.8, -27.2, 0.5, 2.8).rect(56.7, -27.2, 0.5, 2.8).rect(32.8, -23.6, 0.45, 2.6).rect(66.75, -23.6, 0.45, 2.6).rect(37.9, -23.2, 0.4, 2.2).rect(61.7, -23.2, 0.4, 2.2))
    for cx in (38.9, 61.1):
        S.mon(MD, P().rect(cx - 2.1, -23.7, 4.2, 2.6)); S.mon(DD, P().parch(cx - 1.7, -21.3, 0.9, 2.0).parch(cx - 0.45, -21.3, 0.9, 2.0).parch(cx + 0.8, -21.3, 0.9, 2.0), 0.75)
        S.mon(LT, P().rect(cx - 2.6, -24.1, 5.2, 0.4)); S.mon(LT, P().dome(cx, -24.1, 1.9, 3.8, 0.85)); S.mon(SH, P().dome(cx + 0.9, -24.1, 0.9, 3.0, 0.9), 0.55)
        S.line(LT, 0.16, P().M(cx, -27.8).L(cx, -29.2), 1)
    S.mon(MD, P().rect(44.2, -28.4, 11.6, 3.9)); S.mon(SH, P().rect(52.4, -28.4, 3.4, 3.9), 0.8); S.mon(LT, P().rect(43.9, -28.8, 12.2, 0.5))
    S.mon(LT, P().dome(50, -28.8, 5.9, 13.6, 0.9))
    S.mon(SH, P().M(50, -42.4).C(50.7, -40.2, 52.5, -39.1, 54.2, -37.2).C(57.0, -34.4, 58.0, -30.6, 55.9, -28.8).L(53.0, -28.8).C(54.6, -31.6, 53.6, -36.6, 50, -42.4).Z(), 0.7)
    S.mon('FFFFFF', P().M(45.4, -30.2).C(44.2, -32.6, 45.2, -35.4, 47.0, -37.4).C(46.0, -35, 45.6, -32.4, 46.4, -30.2).Z(), 0.55)
    S.mon(LT, P().ell(50, -42.5, 1.05, 0.5).ell(50, -43.7, 0.5, 0.42).ell(50, -44.7, 0.36, 0.32))
    S.line(LT, 0.2, P().M(50, -42.4).L(50, -46.8), 1)
    minaret(17.2, -27.0, 1.0, 'E6ECFC', 'B4C1E8'); minaret(82.8, -27.0, 1.0, 'E6ECFC', 'B4C1E8')
    S.add('swans', 2, 3.2, 7.5, 0.5, 'FFFFFF')
    S.add('motes', 8, 'E8FF9A', 0.85, -3.5, 1.5, 0.28, 0.35)
    S.add('flock', 'long', 2, 'F4F6FF', -46, -38, 2.2, 31, 21, -1, 2)
    return S

def build(): return [great_wall(), machu_picchu(), liberty(), chichen(), pisa(), colosseum(), giza(), eiffel(), petra(), taj()]

# ================================================================= preview painter (pycairo) — the apps' painters follow this line by line
def rnd(i, s):
    v = math.sin(i * 12.9898 + s * 78.233) * 43758.5453
    return v - math.floor(v)
def frac(v): return v - math.floor(v)
def hexc(h): return (int(h[0:2], 16) / 255, int(h[2:4], 16) / 255, int(h[4:6], 16) / 255)

def parse_path(cr, d):
    i = 0; n = len(d); cmd = None; buf = ''
    def flush(cmd, buf):
        if cmd is None: return
        v = [float(x) for x in buf.split(',')] if buf else []
        if cmd == 'M': cr.move_to(v[0], v[1])
        elif cmd == 'L': cr.line_to(v[0], v[1])
        elif cmd == 'Q':
            x0, y0 = cr.get_current_point()
            cr.curve_to(x0 + 2 / 3 * (v[0] - x0), y0 + 2 / 3 * (v[1] - y0), v[2] + 2 / 3 * (v[0] - v[2]), v[3] + 2 / 3 * (v[1] - v[3]), v[2], v[3])
        elif cmd == 'C': cr.curve_to(*v)
        elif cmd == 'Z': cr.close_path()
    for ch in d:
        if ch in 'MLQCZ': flush(cmd, buf); cmd = ch; buf = ''
        else: buf += ch
    flush(cmd, buf)

def paint(cr, W, H, t, layers, p, horizon=0.30):
    import cairo
    u = min(W / 100.0, H * horizon / 54.0); hy = H * horizon; ox = (W - 100 * u) / 2
    drift = math.sin(t * 0.07)
    def X(x): return ox + x * u
    def Y(y): return hy + y * u
    def col(h, a=1.0): r, g, b = hexc(h); cr.set_source_rgba(r, g, b, max(0, min(1, a)))
    def glow(x, y, r, h, a):
        if r <= 0.5: return
        r_, g_, b_ = hexc(h); gr = cairo.RadialGradient(x, y, 0, x, y, r)
        gr.add_color_stop_rgba(0, r_, g_, b_, max(0, min(1, a))); gr.add_color_stop_rgba(1, r_, g_, b_, 0)
        cr.set_source(gr); cr.arc(x, y, r, 0, 6.2832); cr.fill()
    def oval(x, y, rx, ry):
        cr.save(); cr.translate(x, y); cr.scale(max(rx, 0.01), max(ry, 0.01)); cr.arc(0, 0, 1, 0, 6.2832); cr.restore()
    def bird(x, y, s, a, h, al=1.0):                    # small bird: two curved wings from the body
        col(h, al); cr.set_line_width(max(0.6, s * 0.2)); cr.set_line_cap(cairo.LINE_CAP_ROUND)
        cr.move_to(x - s, y - s * 0.55 * a); cr.curve_to(x - s * 0.6, y - s * 0.35 - s * 0.3 * a, x - s * 0.25, y - s * 0.1, x, y)
        cr.curve_to(x + s * 0.25, y - s * 0.1, x + s * 0.6, y - s * 0.35 - s * 0.3 * a, x + s, y - s * 0.55 * a); cr.stroke()
    def longbird(x, y, s, a, dr, h):                    # crane / swan in flight: long neck, slow wings
        col(h, 0.55); cr.move_to(x - s * 0.2, y); cr.line_to(x + s * 0.2, y); cr.line_to(x - dr * s * 0.25, y - s * 1.0 * a * 0.8 - s * 0.12); cr.close_path(); cr.fill()
        col(h); oval(x, y, s * 0.55, s * 0.15); cr.fill()
        cr.set_line_width(max(0.6, s * 0.13)); cr.set_line_cap(cairo.LINE_CAP_ROUND)
        cr.move_to(x + dr * s * 0.45, y); cr.line_to(x + dr * s * 1.2, y - s * 0.1); cr.stroke()
        oval(x + dr * s * 1.24, y - s * 0.11, s * 0.1, s * 0.08); cr.fill()
        cr.set_line_width(max(0.5, s * 0.07)); cr.move_to(x - dr * s * 0.5, y); cr.line_to(x - dr * s * 1.0, y + s * 0.06); cr.stroke()
        cr.move_to(x - s * 0.28, y); cr.line_to(x + s * 0.24, y); cr.line_to(x - dr * s * 0.1, y - s * 1.05 * a); cr.close_path(); cr.fill()
    mons = [L for L in layers if L[0] in ('mon', 'line')]
    def draw_shape(L, alpha=1.0):
        if L[0] == 'line':
            col(L[1], float(L[2]) * alpha); cr.set_line_width(float(L[3])); cr.set_line_cap(cairo.LINE_CAP_ROUND); cr.set_line_join(cairo.LINE_JOIN_ROUND)
            parse_path(cr, L[4]); cr.stroke()
        else:
            col(L[1], float(L[2]) * alpha); parse_path(cr, L[3]); cr.fill()
    for L in layers:
        op = L[0]; d = lambda i: float(L[i])
        if op == 'sky':
            gr = cairo.LinearGradient(0, 0, 0, hy)
            for st, h in ((0, L[1]), (d(4), L[2]), (1, L[3])): gr.add_color_stop_rgb(st, *hexc(h))
            cr.set_source(gr); cr.rectangle(0, 0, W, hy + 1); cr.fill()
        elif op == 'orb':
            x = X(d(1) + (d(3) - d(1)) * p); y = Y(d(2) + (d(4) - d(2)) * p); r = d(5) * u
            glow(x, y, d(8) * u, L[7], d(9) * (0.92 + 0.08 * math.sin(t * 0.5)))
            glow(x, y, r * 2.2, L[6], 0.55)
            col(L[6]); oval(x, y, r, r); cr.fill()
            if L[10] == 'moon':
                for (ax, ay, ar) in ((-0.3, -0.25, 0.22), (0.28, 0.1, 0.16), (-0.05, 0.42, 0.13), (0.35, -0.4, 0.1)):
                    col('8E9AC8', 0.16); oval(x + ax * r, y + ay * r, ar * r, ar * r); cr.fill()
        elif op == 'stars':
            n = int(d(1)); a0 = d(2)
            for i in range(n):
                x = rnd(i, 1) * W; y = rnd(i, 2) * hy * 0.96
                al = a0 * (0.3 + 0.7 * (0.5 + 0.5 * math.sin(t * (0.6 + 1.9 * rnd(i, 3)) + 6.2832 * rnd(i, 4)))) * (1 - 0.55 * y / hy)
                r = (0.1 + 0.17 * rnd(i, 5)) * u
                col('FFFFFF', al); oval(x, y, r, r); cr.fill()
                if i % 9 == 0:
                    cr.set_line_width(max(0.5, 0.09 * u)); col('FFFFFF', al * 0.8)
                    cr.move_to(x - r * 3.4, y); cr.line_to(x + r * 3.4, y); cr.move_to(x, y - r * 3.4); cr.line_to(x, y + r * 3.4); cr.stroke()
        elif op == 'shoot':
            per = d(1); tau = t % per; c = math.floor(t / per)
            if tau < 1.2:
                q = tau / 1.2; sx = (0.15 + 0.6 * rnd(c, 11)) * W; sy = (0.06 + 0.3 * rnd(c, 12)) * hy
                hx = sx + q * 34 * u; hyy = sy + q * 13 * u; fade = math.sin(q * 3.1416)
                for k in range(6):
                    f0 = k / 6.0; f1 = (k + 1) / 6.0
                    col('FFFFFF', fade * (1 - f0) * 0.9); cr.set_line_width(max(0.6, 0.28 * u * (1 - f0)))
                    cr.move_to(hx - f0 * 12 * u, hyy - f0 * 4.6 * u); cr.line_to(hx - f1 * 12 * u, hyy - f1 * 4.6 * u); cr.stroke()
                glow(hx, hyy, 1.6 * u, 'FFFFFF', fade)
        elif op == 'ridge':
            base, amp, fq, ph, al, par = d(2), d(3), d(4), d(5), d(6), d(7)
            col(L[1], al); cr.move_to(0, H); n = 56
            for k in range(n + 1):
                x = W * k / n; sx = (x - ox) / u + par * drift
                cr.line_to(x, Y(base + amp * (0.6 * math.sin(fq * sx + ph) + 0.4 * math.sin(2.3 * fq * sx + 1.7 * ph))))
            cr.line_to(W, H); cr.close_path(); cr.fill()
        elif op == 'ground':
            gr = cairo.LinearGradient(0, hy, 0, H); gr.add_color_stop_rgb(0, *hexc(L[1])); gr.add_color_stop_rgb(1, *hexc(L[2]))
            cr.set_source(gr); cr.rectangle(0, hy, W, H - hy); cr.fill()
        elif op == 'reflect':
            cr.push_group(); cr.save(); cr.translate(ox + 0.6 * drift * u, hy); cr.scale(u, -u * 0.78)
            for M_ in mons: draw_shape(M_)
            cr.restore(); cr.pop_group_to_source(); cr.paint_with_alpha(d(1))
        elif op == 'ripple':
            m = 16
            for i in range(m):
                fy = ((i + 0.5) / m) ** 1.5; y = hy + fy * (H - hy) * 0.92 + 0.8 * u
                for j in range(4):
                    x = frac(rnd(i * 7 + j, 9) + t * 0.006 * (1 + i % 3) * (1 if i % 2 else -1)) * (W + 40 * u) - 20 * u
                    ln = (4 + 9 * rnd(i * 5 + j, 3)) * u * (0.6 + 1.6 * fy)
                    col(L[1], d(2) * (0.25 + 0.75 * rnd(i + j * 3, 4)) * (0.6 + 0.4 * math.sin(t * 0.9 + i + j)))
                    cr.rectangle(x, y, ln, max(0.6, 0.16 * u * (1 + 2 * fy))); cr.fill()
        elif op in ('mon', 'shape', 'line'):
            cr.save(); cr.translate(ox + 0.6 * drift * u, hy); cr.scale(u, u); draw_shape(L); cr.restore()
        elif op == 'lamp':
            fq = d(6); fl = 1.0 if fq <= 0 else 0.78 + 0.22 * math.sin(t * fq + d(1) * 3.7) * math.sin(t * fq * 0.37 + d(2))
            x = X(d(1)) + 0.6 * drift * u; y = Y(d(2))
            glow(x, y, d(3) * u, L[4], d(5) * fl)
            if d(3) < 8: col('FFFFFF', 0.85); oval(x, y, d(3) * u * 0.09, d(3) * u * 0.09); cr.fill()
        elif op == 'flames':
            n = int(d(1)); s = d(5) * u
            for i in range(n):
                x = X(d(2) + (d(3) - d(2)) * ((i + 0.5) / n) + (rnd(i, 41 + n) - 0.5) * 2.2); y = Y(d(4) + (rnd(i, 43 + n) - 0.5) * 0.8)
                fl = 0.72 + 0.28 * math.sin(t * (7 + 5 * rnd(i, 44)) + i * 2.1) * math.sin(t * 2.3 + i)
                glow(x, y - s * 0.4, s * 4.2, L[6], 0.42 * fl)
                col('B8684E', 0.9); cr.rectangle(x - s * 0.42, y, s * 0.84, s * 0.9); cr.fill()
                col(L[6]); oval(x, y - s * 0.45 * fl, s * 0.3, s * 0.62 * fl); cr.fill()
                col('FFF6D8'); oval(x, y - s * 0.3 * fl, s * 0.13, s * 0.3 * fl); cr.fill()
        elif op == 'flock':
            kind = L[1]; n = int(d(2)); cols = L[3].split(','); s = d(6) * u; per = d(7); dur = d(8); dr = d(9); seed = int(d(10))
            tt = t + seed * 7.3; tau = tt % per; c = math.floor(tt / per)
            if tau < dur:
                q = tau / dur; M_ = (n * 1.4 + 4) * s
                xl = -M_ + q * (W + 2 * M_); x0 = xl if dr > 0 else W - xl
                y0 = Y(d(4) + (d(5) - d(4)) * rnd(c, seed + 50)) - math.sin(q * 3.1416) * 3 * u
                for i in range(n):
                    row = (i + 1) // 2; side = 1 if i % 2 else -1
                    bx = x0 - dr * row * s * 2.3 + (rnd(i, seed + 51) - 0.5) * s; by = y0 + side * row * s * 0.95 + math.sin(t * 0.9 + i * 1.7) * 0.3 * s
                    if kind == 'long': longbird(bx, by, s, math.sin(t * 4.2 + i * 0.9), dr, cols[i % len(cols)])
                    else:
                        ph = t * 9 + i * 1.3; a = math.sin(ph) * (0.55 + 0.45 * math.sin(t * 0.7 + i))
                        bird(bx, by, s, a, cols[i % len(cols)])
        elif op == 'wheel':
            an = t * 6.2832 / d(7); x = X(d(1) + d(3) * math.cos(an)); y = Y(d(2) + d(4) * math.sin(an)); s = d(6) * u
            bird(x, y, s * (0.62 + 0.38 * abs(math.sin(an))), 0.25 + 0.12 * math.sin(t * 1.3), L[5])
        elif op == 'swarm':
            n = int(d(1)); s = d(7) * u
            for i in range(n):
                x = X(d(2) + d(4) * math.sin(t * (0.22 + 0.2 * rnd(i, 61)) + 6.2832 * rnd(i, 62)) * (0.45 + 0.55 * rnd(i, 63)))
                y = Y(d(3) + d(5) * math.sin(t * (0.31 + 0.24 * rnd(i, 64)) + 6.2832 * rnd(i, 65)))
                bird(x, y, s * (0.8 + 0.4 * rnd(i, 66)), math.sin(t * 11 + i * 2.1), L[6])
        elif op == 'clouds':
            n = int(d(1)); Wd = W + 60 * u
            for i in range(n):
                x = (rnd(i, 71 + n) * Wd + t * d(4) * u * (0.6 + 0.8 * rnd(i, 72))) % Wd - 30 * u
                y = Y(d(2) + (d(3) - d(2)) * rnd(i, 73 + n)); sc = d(7) * (0.7 + 0.6 * rnd(i, 74)) * u
                for (ax, ay, rx, ry) in ((0, 0, 3.2, 0.95), (-1.7, 0.2, 2.1, 0.75), (1.8, 0.28, 2.3, 0.7), (0.4, -0.62, 1.7, 0.85), (-0.9, -0.4, 1.2, 0.6)):
                    col(L[5], d(6) * 0.62); oval(x + ax * sc, y + ay * sc, rx * sc, ry * sc); cr.fill()
        elif op == 'mist':
            y0 = d(3); th = d(4) * u
            for k, (wm, am) in enumerate(((1.0, 0.45), (0.66, 0.35), (0.36, 0.3))):
                col(L[1], d(2) * am); cr.set_line_width(th * wm); cr.set_line_cap(cairo.LINE_CAP_ROUND)
                n = 28
                for j in range(n + 1):
                    x = -20 * u + (W + 40 * u) * j / n
                    y = Y(y0 + 0.9 * math.sin(x / u * 0.045 + t * d(5) + k * 1.3) + 0.5 * math.sin(x / u * 0.11 - t * d(5) * 0.6 + k))
                    cr.move_to(x, y) if j == 0 else cr.line_to(x, y)
                cr.stroke()
        elif op == 'swans':
            n = int(d(1)); Wd = W + 30 * u
            for i in range(n):
                dr = 1 if i % 2 == 0 else -1
                x = (rnd(i, 81) * Wd + dr * t * d(4) * u * (0.7 + 0.6 * rnd(i, 82))) % Wd - 15 * u
                fy = rnd(i, 83); y = Y(d(2) + (d(3) - d(2)) * fy) + math.sin(t * 0.8 + i) * 0.06 * u; s = (2.0 + 1.0 * fy) * u
                col(L[5], 0.2); oval(x, y + s * 0.42, s * 0.95, s * 0.2); cr.fill()
                col(L[5], 0.25); cr.set_line_width(max(0.5, s * 0.05))
                for k in (1, 2):
                    cr.move_to(x - dr * s * (0.9 + 0.5 * k), y + s * 0.12 * k); cr.line_to(x - dr * s * (1.9 + 0.9 * k), y + s * (0.12 * k + 0.1 * math.sin(t + k))); cr.stroke()
                col(L[5]); oval(x, y, s, s * 0.4); cr.fill()
                cr.move_to(x - dr * s * 0.55, y - s * 0.2); cr.line_to(x - dr * s * 1.3, y - s * 0.62); cr.line_to(x - dr * s * 0.9, y + s * 0.1); cr.close_path(); cr.fill()
                cr.set_line_width(s * 0.22); cr.set_line_cap(cairo.LINE_CAP_ROUND)
                cr.move_to(x + dr * s * 0.7, y - s * 0.12)
                cr.curve_to(x + dr * s * 1.25, y - s * 0.35, x + dr * s * 0.55, y - s * 1.0, x + dr * s * 0.98, y - s * 1.32); cr.stroke()
                oval(x + dr * s * 1.04, y - s * 1.34, s * 0.17, s * 0.13); cr.fill()
                col('F2A03D'); cr.move_to(x + dr * s * 1.15, y - s * 1.4); cr.line_to(x + dr * s * 1.42, y - s * 1.26); cr.line_to(x + dr * s * 1.15, y - s * 1.25); cr.close_path(); cr.fill()
        elif op == 'caravan':
            n = int(d(1)); s = d(5) * u; dr = d(6); Wd = W + 60 * u
            for i in range(n):
                x = (0.6 * Wd + dr * (t * d(3) * u) - dr * i * 8.5 * s) % Wd - 30 * u; y = Y(d(2)) + math.sin(x / u * 0.05 + 2.0) * 1.2 * u
                col(L[4])
                oval(x, y - 2.0 * s, 1.7 * s, 0.75 * s); cr.fill(); oval(x - dr * 0.15 * s, y - 2.75 * s, 0.75 * s, 0.6 * s); cr.fill()
                cr.set_line_cap(cairo.LINE_CAP_ROUND); cr.set_line_width(0.5 * s)
                cr.move_to(x + dr * 1.45 * s, y - 2.15 * s); cr.curve_to(x + dr * 2.0 * s, y - 2.3 * s, x + dr * 1.9 * s, y - 3.0 * s, x + dr * 2.35 * s, y - 3.45 * s); cr.stroke()
                oval(x + dr * 2.62 * s, y - 3.48 * s, 0.5 * s, 0.28 * s); cr.fill()
                cr.set_line_width(0.3 * s)
                for k, lx in enumerate((-1.15, -0.75, 0.85, 1.2)):
                    sw = math.sin(t * 2.4 + i * 1.1 + k * 1.57) * 0.5 * s
                    cr.move_to(x + lx * s, y - 1.6 * s); cr.line_to(x + lx * s + sw, y); cr.stroke()
                cr.set_line_width(0.14 * s); cr.move_to(x - dr * 1.65 * s, y - 2.1 * s); cr.line_to(x - dr * 1.9 * s, y - 1.3 * s); cr.stroke()
        elif op == 'sail':
            n = int(d(1)); Wd = W + 30 * u
            for i in range(n):
                dr = 1 if i % 2 == 0 else -1
                x = (rnd(i, 91) * Wd + dr * t * d(4) * u * (0.6 + 0.8 * rnd(i, 92))) % Wd - 15 * u
                fy = rnd(i, 93); y = Y(d(2) + (d(3) - d(2)) * fy) + math.sin(t * 0.9 + i) * 0.08 * u; s = d(6) * (0.6 + 0.7 * fy) * u
                col(L[5], 0.2); cr.move_to(x - s * 0.1, y + s * 0.18); cr.line_to(x + s * 0.7, y + s * 0.18); cr.line_to(x - s * 0.1, y + s * 1.3); cr.close_path(); cr.fill()
                col('35506E'); cr.move_to(x - s * 0.9, y - s * 0.12); cr.line_to(x + s * 0.95, y - s * 0.12); cr.line_to(x + s * 0.65, y + s * 0.16); cr.line_to(x - s * 0.7, y + s * 0.16); cr.close_path(); cr.fill()
                col(L[5]); cr.move_to(x - s * 0.06, y - s * 0.2); cr.line_to(x - s * 0.06, y - s * 1.9); cr.line_to(x + s * 0.8, y - s * 0.2); cr.close_path(); cr.fill()
                col(L[5], 0.85); cr.move_to(x - s * 0.16, y - s * 0.2); cr.line_to(x - s * 0.16, y - s * 1.5); cr.line_to(x - s * 0.7, y - s * 0.2); cr.close_path(); cr.fill()
        elif op == 'fall':                                # rain, snow or petals coming down over the whole picture
            kind = L[1]; n = int(d(2)); cols = L[3].split(','); y0 = d(5); y1 = d(6); sz = d(8) * u; sl = d(9)
            for i in range(n):
                q = frac(rnd(i, 112) + t * d(7) * (0.6 + 0.8 * rnd(i, 113)) / (y1 - y0))
                x = frac(rnd(i, 111) + sl * q * 0.25) * (W + 20 * u) - 10 * u; y = Y(y0 + (y1 - y0) * q)
                al = d(4) * (0.4 + 0.6 * rnd(i, 114)); c = cols[i % len(cols)]
                if kind == 'rain':
                    col(c, al); cr.set_line_width(max(0.5, 0.1 * u)); cr.set_line_cap(cairo.LINE_CAP_ROUND)
                    cr.move_to(x, y); cr.line_to(x + sl * sz * 0.25, y + sz); cr.stroke()
                else:
                    x += math.sin(t * 0.8 + i * 1.3) * 1.6 * u; r = sz * (0.5 + 0.7 * rnd(i, 115))
                    col(c, al)
                    if kind == 'snow': oval(x, y, r, r)
                    else: oval(x, y, r, r * (0.35 + 0.3 * abs(math.sin(t * 1.4 + i))))
                    cr.fill()
        elif op == 'fire':                                # fireworks: bursts that open and fade
            per = d(1); n = int(d(2)); cols = L[3].split(','); sz = d(8) * u
            for k in range(n):
                tt = t + k * per / n + 3.0; tau = tt % per; c = math.floor(tt / per) * 7 + k
                if tau < 1.9:
                    q = tau / 1.9; cx = X(d(4) + (d(5) - d(4)) * rnd(c, 121)); cy = Y(d(6) + (d(7) - d(6)) * rnd(c, 122))
                    R = sz * (0.6 + 0.6 * rnd(c, 123)) * (1 - (1 - q) ** 3); al = (1 - q) ** 1.3; h = cols[int(c) % len(cols)]
                    if q < 0.3: glow(cx, cy, R * 1.6, 'FFFFFF', 0.5 * (1 - q / 0.3))
                    glow(cx, cy, R * 1.5, h, 0.22 * al)
                    for j in range(16):
                        an = 6.2832 * j / 16 + rnd(c, 124) * 3; rr = R * (0.75 + 0.25 * rnd(c * 3 + j, 125))
                        px = cx + math.cos(an) * rr; py = cy + math.sin(an) * rr + q * q * sz * 0.3
                        col(h, al); cr.set_line_width(max(0.6, 0.16 * u)); cr.set_line_cap(cairo.LINE_CAP_ROUND)
                        cr.move_to(cx + math.cos(an) * rr * 0.72, cy + math.sin(an) * rr * 0.72 + q * q * sz * 0.2); cr.line_to(px, py); cr.stroke()
                        col('FFFFFF', al); oval(px, py, max(0.6, 0.14 * u), max(0.6, 0.14 * u)); cr.fill()
        elif op == 'flash':                               # lightning: the sky lights up and a bolt comes down
            per = d(1); tau = t % per; c = math.floor(t / per)
            if tau < 0.6:
                a = d(3) * abs(math.sin(tau * 3.1416 / 0.6)) * (0.65 + 0.35 * math.sin(tau * 42))
                col(L[2], a * 0.45); cr.rectangle(0, 0, W, H); cr.fill()
                x = (0.15 + 0.7 * rnd(c, 131)) * W; y = 0.0; col('FFFFFF', min(1, a * 1.6)); cr.set_line_width(max(0.8, 0.3 * u)); cr.set_line_join(cairo.LINE_JOIN_ROUND)
                cr.move_to(x, y)
                for j in range(7):
                    x += (rnd(c * 5 + j, 132) - 0.5) * 9 * u; y += hy * 0.9 / 7; cr.line_to(x, y)
                cr.stroke()
        elif op == 'drift':                               # a shape that sails across (or bobs where it is when vx is 0)
            vx = d(3); px = 0.0 if vx == 0 else -60 + frac(d(5) + t * vx / 220.0) * 220
            py = d(4) * math.sin(t * 0.6 + d(5) * 6.2832)
            cr.save(); cr.translate(ox + px * u, hy + py * u); cr.scale(u, u); col(L[1], d(2)); parse_path(cr, L[6]); cr.fill(); cr.restore()
        elif op == 'flags':                               # a hanging string of flags, pennants or bulbs
            kind = L[1]; n = int(d(2)); cols = L[3].split(','); s = d(9) * u
            def at(fr): return X(d(4) + (d(6) - d(4)) * fr) + 0.6 * drift * u, Y(d(5) + (d(7) - d(5)) * fr + d(8) * 4 * fr * (1 - fr))
            col('2A2A33', 0.55); cr.set_line_width(max(0.5, 0.08 * u))
            for j in range(n + 1):
                x, y = at(j / n)
                cr.move_to(x, y) if j == 0 else cr.line_to(x, y)
            cr.stroke()
            for j in range(n):
                x, y = at((j + 0.5) / n); c = cols[j % len(cols)]
                if kind == 'bulb':
                    tw = 0.55 + 0.45 * math.sin(t * (1.5 + rnd(j, 141)) + j * 1.7)
                    glow(x, y + s * 0.5, s * 3.2, c, 0.5 * tw); col(c, 0.6 + 0.4 * tw); oval(x, y + s * 0.5, s * 0.5, s * 0.5); cr.fill()
                else:
                    w = s * 0.35 * math.sin(t * 2.2 + j * 0.9); col(c)
                    if kind == 'tri': cr.move_to(x - s * 0.5, y); cr.line_to(x + s * 0.5, y); cr.line_to(x + w, y + s * 1.3)
                    else: cr.move_to(x - s * 0.5, y); cr.line_to(x + s * 0.5, y); cr.line_to(x + s * 0.5 + w, y + s * 1.2); cr.line_to(x - s * 0.5 + w, y + s * 1.2)
                    cr.close_path(); cr.fill()
        elif op == 'jets':                                # a dancing fountain
            n = int(d(1))
            for i in range(n):
                x = X(d(2) + (d(3) - d(2)) * (i + 0.5) / n); y = Y(d(4)); hg = d(5) * u * (0.3 + 0.7 * (0.5 + 0.5 * math.sin(t * 1.1 - i * 0.5)))
                col(L[6], d(7)); cr.set_line_width(max(0.7, 0.34 * u)); cr.set_line_cap(cairo.LINE_CAP_ROUND); cr.move_to(x, y); cr.line_to(x, y - hg); cr.stroke()
                col(L[6], d(7) * 0.5); cr.set_line_width(max(1.0, 0.8 * u)); cr.move_to(x, y); cr.line_to(x, y - hg * 0.45); cr.stroke()
                glow(x, y - hg, 1.1 * u, L[6], d(7) * 0.5); glow(x, y, 2.6 * u, L[6], d(7) * 0.4)
        elif op == 'koi':                                 # fish under the water
            n = int(d(1)); cols = L[3].split(','); Wd = W + 30 * u
            for i in range(n):
                dr = 1 if i % 2 == 0 else -1
                x = (rnd(i, 151) * Wd + dr * t * d(6) * u * (0.6 + 0.8 * rnd(i, 152))) % Wd - 15 * u
                y = Y(d(4) + (d(5) - d(4)) * rnd(i, 153)) + math.sin(t * 0.5 + i * 2.1) * 1.5 * u; s = d(7) * u * (0.7 + 0.6 * rnd(i, 154))
                wag = math.sin(t * 5 + i * 1.9) * 0.3 * s; c = cols[i % len(cols)]
                col('0A2A33', 0.18); oval(x + s * 0.2, y + s * 0.5, s * 1.05, s * 0.3); cr.fill()
                col(c, 0.92); cr.move_to(x - dr * s * 0.8, y); cr.line_to(x - dr * s * 1.7, y - s * 0.42 + wag); cr.line_to(x - dr * s * 1.7, y + s * 0.42 + wag); cr.close_path(); cr.fill()
                oval(x, y, s, s * 0.34); cr.fill()
                col('FFFFFF', 0.85); oval(x + dr * s * 0.35, y - s * 0.04, s * 0.34, s * 0.2); cr.fill()
        elif op == 'smoke':                               # soft wisps rising (steam, incense, a chimney)
            x0 = d(1); y0 = d(2); hg = d(3); wd = d(4)
            for k in range(2):
                for j in range(10):
                    fr = frac(j / 10.0 + t * 0.05 + k * 0.05)
                    x = X(x0 + (k - 0.5) * wd * 0.25 + math.sin(fr * 5 + t * 0.5 + k * 2.0) * wd * fr * 0.45) + 0.6 * drift * u
                    glow(x, Y(y0 - hg * fr), (0.5 + 1.6 * fr) * wd * 0.42 * u, L[5], d(6) * math.sin(fr * 3.1416) ** 0.7)
        elif op == 'motes':
            n = int(d(1)); cols = L[2].split(',')
            for i in range(n):
                x = frac(rnd(i, 101) + t * d(7) * (0.5 + rnd(i, 102)) * 0.01) * W
                y = Y(d(4) + (d(5) - d(4)) * rnd(i, 103)) + math.sin(t * 0.7 + rnd(i, 104) * 6) * 0.7 * u
                al = d(3) * (0.35 + 0.65 * math.sin(t * (0.8 + rnd(i, 106)) + rnd(i, 107) * 6) ** 2)
                r = d(6) * u * (0.6 + 0.8 * rnd(i, 105))
                glow(x, y, r * 3, cols[i % len(cols)], al * 0.4)
                col(cols[i % len(cols)], al); oval(x, y, r, r); cr.fill()

def split(S): return [l.split(' ') for l in S.L]

def preview(folder):
    import cairo
    os.makedirs(folder, exist_ok=True)
    scenes = build(); W, H = 393, 852
    for i, S in enumerate(scenes):
        sf = cairo.ImageSurface(cairo.FORMAT_ARGB32, W * 2, H * 2); cr = cairo.Context(sf); cr.scale(2, 2)
        paint(cr, W, H, 11.0 + i * 3.7, split(S), 0.5)
        sf.write_to_png(os.path.join(folder, '%02d_%s.png' % (i + 1, S.slug)))
        top = cairo.ImageSurface(cairo.FORMAT_ARGB32, W * 2, 620); c2 = cairo.Context(top); c2.set_source_surface(sf, 0, 0); c2.paint()
        top.write_to_png(os.path.join(folder, 'top_%02d_%s.png' % (i + 1, S.slug)))

# ================================================================= the two spec files
ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))

def tones(scenes):
    """How light each scene is behind the title of the chat list (0 dark … 1 light), measured on the painted scene.
    The apps use it to decide when the title needs a soft veil behind it."""
    import cairo
    W, H = 393, 852; out = []
    for S in scenes:
        sf = cairo.ImageSurface(cairo.FORMAT_RGB24, W, H); cr = cairo.Context(sf)
        paint(cr, W, H, 11.0, split(S), 0.5)
        buf = sf.get_data(); stride = sf.get_stride(); tot = 0.0; n = 0
        for y in range(int(H * 0.10), int(H * 0.19), 2):         # where the large title sits, on the left
            for x in range(int(W * 0.03), int(W * 0.36), 2):
                o = y * stride + x * 4; tot += 0.114 * buf[o] + 0.587 * buf[o + 1] + 0.299 * buf[o + 2]; n += 1
        out.append(round(tot / n / 255, 2))
    return out

def emit():
    scenes = build()
    tone = tones(scenes)
    sw = ['import Foundation', '', '// Generated by tools/wonders.py: do not edit by hand. The ten scenes of "Wonders of the World", dawn to night.',
          '// A scene is a list of layers, one per line; Wonders.swift reads and paints them.', '', 'enum WonderSpecs {',
          '    /// `tone`: how light the scene is behind the title (0 dark … 1 light).',
          '    struct Scene { let slug: String; let name: String; let start: Double; let tone: Double; let text: String }',
          '    /// In the order of the day; `start` is the hour the scene begins (the last one runs through the night).',
          '    static let scenes: [Scene] = [']
    for S, tn in zip(scenes, tone): sw.append('        Scene(slug: "%s", name: "%s", start: %s, tone: %s, text: %s),' % (S.slug, S.name, f(S.start), f(tn), S.slug + 'Text'))
    sw.append('    ]')
    for S in scenes:
        sw.append(''); sw.append('    private static let %sText = """' % S.slug); sw.extend(S.L); sw.append('"""')
    sw.append('}'); sw.append('')
    open(os.path.join(ROOT, 'iTeam/Features/Rewards/WonderSpecs.swift'), 'w').write('\n'.join(sw))

    kt = ['package com.jondhale.iteam', '', '// Generated by tools/wonders.py: do not edit by hand. The ten scenes of "Wonders of the World", dawn to night.',
          '// A scene is a list of layers, one per line (in pieces: a class file cannot hold one very long text); Wonders.kt reads and paints them.', '',
          '/** `tone`: how light the scene is behind the title (0 dark … 1 light). */',
          'class WonderScene(val slug: String, val name: String, val start: Double, val tone: Double, val parts: Array<String>)', '', 'object WonderSpecs {',
          '    /** In the order of the day; `start` is the hour the scene begins (the last one runs through the night). */', '    val scenes = listOf(']
    consts = []
    for i, S in enumerate(scenes):
        chunks = [[]]; size = 0
        for l in S.L:
            if size + len(l) > 24000 and chunks[-1]: chunks.append([]); size = 0
            chunks[-1].append(l); size += len(l) + 1
        names = ['W%d_%d' % (i, j) for j in range(len(chunks))]
        kt.append('        WonderScene("%s", "%s", %s, %s, arrayOf(%s)),' % (S.slug, S.name, repr(float(S.start)), repr(float(tone[i])), ', '.join(names)))
        for nm, ch in zip(names, chunks):
            assert all('$' not in l and '"' not in l for l in ch)
            consts.append('private val %s = """%s"""' % (nm, '\n'.join(ch)))
    kt.append('    )'); kt.append('}'); kt.append('')
    kt.extend(consts); kt.append('')
    open(os.path.join(ROOT, 'android/app/src/main/java/com/jondhale/iteam/WonderSpecs.kt'), 'w').write('\n'.join(kt))
    print('scenes', len(scenes), 'layers', sum(len(S.L) for S in scenes), 'chars', sum(len(l) for S in scenes for l in S.L), 'tones', tone)

def hours_label(scenes, i):
    def lab(h):
        m = int(round(h * 60)) % (24 * 60); hh, mm = divmod(m, 60); h12 = 12 if hh % 12 == 0 else hh % 12
        return ('%d %s' % (h12, 'am' if hh < 12 else 'pm')) if mm == 0 else ('%d:%02d %s' % (h12, mm, 'am' if hh < 12 else 'pm'))
    return lab(scenes[i].start) + ' – ' + lab(scenes[(i + 1) % len(scenes)].start)

def guide_sheet(path):
    """The picture of all ten scenes for the user guide (tools/guide)."""
    import cairo
    scenes = build(); cw, ch, cap, gap, cols = 300, 250, 54, 14, 5
    rows = (len(scenes) + cols - 1) // cols
    Wd = cols * cw + (cols + 1) * gap; Ht = rows * (ch + cap) + (rows + 1) * gap
    sf = cairo.ImageSurface(cairo.FORMAT_ARGB32, Wd * 2, Ht * 2); cr = cairo.Context(sf); cr.scale(2, 2)
    cr.set_source_rgb(0x18 / 255, 0x18 / 255, 0x1c / 255); cr.paint()
    for i, S in enumerate(scenes):
        x = gap + (i % cols) * (cw + gap); y = gap + (i // cols) * (ch + cap + gap)
        cr.save(); cr.translate(x, y)
        cr.new_sub_path(); r = 12
        cr.arc(cw - r, r, r, -1.5708, 0); cr.arc(cw - r, ch - r, r, 0, 1.5708); cr.arc(r, ch - r, r, 1.5708, 3.1416); cr.arc(r, r, r, 3.1416, 4.7124); cr.close_path(); cr.clip()
        paint(cr, cw, ch, 11.0 + i * 3.7, split(S), 0.5, 0.66)
        cr.restore()
        cr.select_font_face('DejaVu Sans', cairo.FONT_SLANT_NORMAL, cairo.FONT_WEIGHT_BOLD); cr.set_font_size(15); cr.set_source_rgb(1, 1, 1)
        nm = S.name; e = cr.text_extents(nm); cr.move_to(x + (cw - e.width) / 2, y + ch + 22); cr.show_text(nm)
        cr.select_font_face('DejaVu Sans', cairo.FONT_SLANT_NORMAL, cairo.FONT_WEIGHT_NORMAL); cr.set_font_size(12.5); cr.set_source_rgb(0.75, 0.75, 0.8)
        hl = hours_label(scenes, i); e = cr.text_extents(hl); cr.move_to(x + (cw - e.width) / 2, y + ch + 42); cr.show_text(hl)
    sf.write_to_png(path)

if __name__ == '__main__':
    emit()
    if len(sys.argv) > 2 and sys.argv[1] == 'guide': guide_sheet(sys.argv[2])
    if len(sys.argv) > 2 and sys.argv[1] == 'preview': preview(sys.argv[2])
