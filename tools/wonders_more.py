#!/usr/bin/env python3
# More Home screen themes built on the "Wonders of the World" stage (tools/wonders.py): five packs of scenes,
# each pack one paid theme that follows the clock from dawn to night.
#   python3 tools/wonders_more.py            -> write WonderPacks.swift and WonderPacks.kt
#   python3 tools/wonders_more.py sheet D    -> also paint one picture per pack into folder D (needs pycairo)
#   python3 tools/wonders_more.py full D     -> also paint every scene full size into folder D
#   python3 tools/wonders_more.py guide F    -> also paint all the scenes in one picture for the user guide to file F
import math, random, sys, os
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from wonders import P, Scene, smooth, band, under, pine, cypress, tree, skyline, interp, LEFT, RIGHT, f, paint, split, tones, hours_label, ROOT

# ---------------------------------------------------------------- small builders
def palm(S, cx, yb, h, col, lean=0.0, mon=False):
    add = S.mon if mon else S.shape
    tx, ty = cx + lean, yb - h
    S.line(col, h * 0.05, P().M(cx, yb).Q(cx + lean * 0.2, yb - h * 0.55, tx, ty), 1)
    fr = P()
    for a, ln, dr in ((-2.75, 0.50, 0.26), (-2.2, 0.48, 0.12), (-1.75, 0.40, 0.02), (-1.3, 0.40, 0.02), (-0.9, 0.48, 0.12), (-0.4, 0.50, 0.26), (-1.55, 0.3, 0)):
        ex = tx + math.cos(a) * h * ln; ey = ty + math.sin(a) * h * ln * 0.7 + h * dr
        mx = tx + math.cos(a) * h * ln * 0.55; my = ty + math.sin(a) * h * ln * 0.9 - h * 0.05
        fr.M(tx, ty).Q(mx, my, ex, ey).Q(mx, my + h * 0.09, tx, ty).Z()
    add(col, fr)

def lit(rng, x, y, w, h, cols, rows, prob=0.6, gx=0.45, gy=0.5):
    """Small window rectangles in a cols x rows grid inside the box, some of them left dark."""
    p = P(); cw = w / cols; rh = h / rows; any_ = False
    for i in range(cols):
        for j in range(rows):
            if rng.random() < prob: p.rect(x + i * cw + cw * (1 - gx) / 2, y + j * rh + rh * (1 - gy) / 2, cw * gx, rh * gy); any_ = True
    if not any_: p.rect(x + cw * 0.3, y + rh * 0.25, cw * gx, rh * gy)
    return p

def blob(rng, cx, cy, rx, ry, n=6):
    p = P()
    for i in range(n):
        a = rng.random() * 6.28; r = rng.random() ** 0.5
        p.ell(cx + math.cos(a) * rx * r * 0.7, cy + math.sin(a) * ry * r * 0.7, rx * (0.35 + 0.25 * rng.random()), ry * (0.4 + 0.25 * rng.random()))
    return p

def person(cx, yb, h):
    return P().ell(cx, yb - h * 0.88, h * 0.11, h * 0.12).poly([(cx - h * 0.16, yb), (cx + h * 0.16, yb), (cx + h * 0.12, yb - h * 0.74), (cx - h * 0.12, yb - h * 0.74)])

# ================================================================= PACK A — Wonders of the World II
def angkor():
    S = Scene('angkor', 'Angkor Wat', 5.0); rng = random.Random(21)
    S.add('sky', '2A1E5C', 'E86A5C', 'FFC978', 0.62)
    S.add('stars', 26, 0.4)
    S.add('orb', 50, -5, 55, -17, 6.5, 'FFF1C0', 'FF8A3D', 46, 0.9, 'sun')
    S.add('clouds', 3, -44, -30, 0.3, 'FFB088', 0.45, 3.2)
    tl = P()
    for i in range(64): tl.ell(LEFT + i * 4.5 + rng.random() * 2, -2.2 - rng.random() * 2.2, 3.0, 2.6)
    S.shape('5A2A5A', tl, 0.8)
    S.add('ground', 'D07A5C', '2A1638')
    S.add('reflect', 0.55)
    S.add('ripple', 'FFD08A', 0.5)
    D, M = '1F1233', '3B2150'
    S.mon(D, P().rect(6, -4.6, 88, 4.9).rect(22, -8.2, 56, 3.8).rect(35, -11.8, 30, 3.8))
    S.mon(M, P().rect(6, -5.0, 88, 0.5).rect(22, -8.6, 56, 0.5).rect(35, -12.2, 30, 0.5), 0.9)
    col = P()
    for k in range(40): col.rect(7.2 + k * 2.18, -3.6, 0.9, 2.8)
    S.mon('7A3A56', col, 0.55)
    def tower(cx, yb, w, h):
        S.mon(D, P().M(cx - w / 2, yb).C(cx - w / 2 - 0.5, yb - h * 0.5, cx - w * 0.2, yb - h * 0.86, cx, yb - h).C(cx + w * 0.2, yb - h * 0.86, cx + w / 2 + 0.5, yb - h * 0.5, cx + w / 2, yb).Z())
        t = P()
        for i in range(1, 6):
            fr = i / 6.5; wi = w * (1 - fr * 0.72) + 0.9; t.rect(cx - wi / 2, yb - h * fr, wi, 0.42)
        S.mon(M, t, 0.9)
        S.line(D, 0.22, P().M(cx, yb - h).L(cx, yb - h - 1.6), 1)
    tower(24, -4.6, 5.0, 10.5); tower(76, -4.6, 5.0, 10.5); tower(37.5, -8.2, 5.6, 14); tower(62.5, -8.2, 5.6, 14); tower(50, -11.8, 7.6, 21.5)
    S.mon(D, P().rect(46.5, -6.4, 7, 6.4).poly([(45.6, -6.4), (54.4, -6.4), (50, -10.2)]))
    S.mon('FFB45E', P().arch(48.9, 0, 2.2, 4.2), 0.55)
    for cx, h in ((2, 17), (9.5, 13), (15, 19), (85, 18), (91, 13), (98, 16)):
        S.line(D, 0.5, P().M(cx, 0).L(cx + 0.4, -h), 1)
        S.mon(D, blob(rng, cx + 0.4, -h, 3.6, 3.0, 7))
    S.add('motes', 9, 'FF9EC4,FFD1E3', 0.9, 4, 26, 0.5, 0.25)
    S.add('flock', 'long', 5, '2A1638', -40, -32, 1.9, 29, 18, 1, 4)
    S.add('flock', 'bird', 6, '3B2150', -30, -22, 0.9, 21, 13, -1, 9)
    return S

def santorini():
    S = Scene('santorini', 'Santorini', 7.5); rng = random.Random(22)
    S.add('sky', '2F86E0', '8CC8F5', 'E3F3FF', 0.6)
    S.add('orb', 82, -34, 76, -44, 5, 'FFFBE0', 'FFE9A0', 30, 0.7, 'sun')
    S.add('clouds', 3, -47, -36, 0.3, 'FFFFFF', 0.8, 3.0)
    S.add('ridge', '8FB4E0', -3.2, 2.0, 0.05, 1.2, 1, 0.3)
    S.add('ground', '2F80D4', '0C3878')
    S.add('reflect', 0.22)
    S.add('ripple', 'FFFFFF', 0.5)
    S.add('sail', 3, 5, 16, 0.5, 'FFFFFF', 2.4)
    top = [(LEFT, -8), (-10, -10), (8, -15), (26, -19), (44, -24), (62, -21), (80, -27), (100, -23), (130, -18), (RIGHT, -14)]
    cl = smooth(top)
    S.mon('C9A07E', under(cl, 0.3))
    S.mon('A9805F', under(smooth([(LEFT, -3), (0, -5), (20, -8), (44, -12), (70, -11), (100, -13), (RIGHT, -7)]), 0.3), 0.9)
    S.mon('8E6A4E', under(smooth([(LEFT, -1), (10, -2.5), (40, -5), (70, -4), (100, -5.5), (RIGHT, -2)]), 0.3), 0.8)
    x = -8.0; k = 0
    while x < 108:
        w = 3.6 + rng.random() * 2.6; h = 2.6 + rng.random() * 2.4; yt = interp(top, x + w / 2) + 0.6 - (k % 3) * 2.6
        S.mon('FFFFFF', P().rect(x, yt - h, w, h + 2.6)); S.mon('D6E2F2', P().rect(x + w * 0.72, yt - h, w * 0.28, h + 2.6))
        S.mon('2F6FD0', P().parch(x + w * 0.2, yt, w * 0.2, h * 0.55).rect(x + w * 0.52, yt - h * 0.62, w * 0.14, h * 0.24), 0.9)
        if k % 4 == 1:
            S.mon('2F6FD0', P().dome(x + w / 2, yt - h, w * 0.36, w * 0.5, 0.5)); S.mon('7FB0F0', P().ell(x + w * 0.4, yt - h - w * 0.25, w * 0.08, w * 0.14), 0.8)
            S.line('FFFFFF', 0.14, P().M(x + w / 2, yt - h - w * 0.5).L(x + w / 2, yt - h - w * 0.5 - 0.9).M(x + w / 2 - 0.35, yt - h - w * 0.5 - 0.6).L(x + w / 2 + 0.35, yt - h - w * 0.5 - 0.6), 1)
        if k % 5 == 3: S.shape('E0409A', blob(rng, x + w * 0.15, yt - h * 0.2, 1.1, 0.9, 5), 0.95)
        x += w * (0.62 + 0.3 * rng.random()); k += 1
    # windmill and bell tower
    S.mon('FFFFFF', P().poly([(13.2, -15.5), (17.2, -15.5), (16.6, -21), (13.8, -21)])); S.mon('8A6A4A', P().poly([(13.4, -21), (17, -21), (15.2, -23.6)]))
    wm = P()
    for i in range(8): a = i * 0.785 + 0.3; wm.M(15.2, -21.6).L(15.2 + math.cos(a) * 4.2, -21.6 + math.sin(a) * 4.2)
    S.line('6A5040', 0.14, wm, 0.9)
    S.mon('FFFFFF', P().rect(68, -32.5, 3.4, 8).arch(68.6, -27, 2.2, 3.4)); S.mon('2F6FD0', P().dome(69.7, -32.5, 1.5, 2.2, 0.5)); S.mon('8CC8F5', P().arch(68.9, -27.2, 1.6, 2.6))
    S.add('flock', 'bird', 5, 'FFFFFF', -40, -30, 0.9, 23, 14, 1, 2)
    return S

def fuji():
    S = Scene('fuji', 'Mount Fuji', 10.5); rng = random.Random(23)
    S.add('sky', '5FA8EE', 'BFE2FA', 'FBEFF3', 0.62)
    S.add('orb', 20, -46, 28, -49, 4.5, 'FFFDE8', 'FFF0B0', 26, 0.6, 'sun')
    S.add('clouds', 3, -46, -36, 0.25, 'FFFFFF', 0.85, 3.2)
    S.mon('7A92CC', P().M(-14, 0.5).Q(28, -7, 43.5, -31).L(56.5, -31).Q(72, -7, 114, 0.5).Z())
    S.mon('6480BE', P().M(52, -31).L(56.5, -31).Q(72, -7, 114, 0.5).L(70, 0.5).Q(62, -14, 52, -31).Z(), 0.7)
    S.mon('FFFFFF', P().M(43.5, -31).L(56.5, -31).Q(60.5, -25.5, 64, -20.5).L(60.6, -23.5).L(58.4, -19.4).L(55.4, -24).L(52.2, -18.8).L(49, -24).L(46, -19.6).L(43.4, -23.6).L(36, -20.5).Q(40, -26, 43.5, -31).Z())
    S.mon('DCE6F8', P().M(52, -31).L(56.5, -31).Q(60.5, -25.5, 64, -20.5).L(60.6, -23.5).L(58.4, -19.4).L(55.4, -24).Z(), 0.8)
    S.add('mist', 'FFFFFF', 0.55, -8.5, 5, 0.06)
    hl = P()
    for i in range(60): hl.ell(LEFT + i * 4.8 + rng.random() * 2, -1.8 - rng.random() * 2, 3.4, 2.8)
    S.mon('4F8F6E', hl)
    S.add('ground', '7FB8EA', '2A5AA6')
    S.add('reflect', 0.42)
    S.add('ripple', 'FFFFFF', 0.45)
    # the five-storey pagoda
    cx = 83.0; R, DK = 'C8323A', '3A2A3A'
    for i in range(5):
        w = 9.4 - i * 1.25; y = -3.4 - i * 4.3
        S.mon(R, P().rect(cx - w * 0.27, y - 3.0, w * 0.54, 3.2)); S.mon('8E1F2A', P().rect(cx + w * 0.1, y - 3.0, w * 0.17, 3.2), 0.8)
        S.mon(DK, P().M(cx - w / 2 - 1.5, y - 2.6).Q(cx - w / 2, y - 3.1, cx - w * 0.3, y - 4.3).L(cx + w * 0.3, y - 4.3).Q(cx + w / 2, y - 3.1, cx + w / 2 + 1.5, y - 2.6).L(cx + w / 2 + 1.5, y - 2.9).Z())
        S.mon('F4E3B8', P().rect(cx - w * 0.2, y - 2.0, w * 0.4, 0.5), 0.8)
    S.mon(DK, P().rect(cx - 4.6, -3.6, 9.2, 3.6)); S.line('C9A44A', 0.28, P().M(cx, -24.9).L(cx, -30.5), 1)
    # cherry trees
    for tx, h in ((8, 13), (19, 10), (95, 9)):
        S.line('5A3A3A', h * 0.07, P().M(tx, 0).Q(tx + 0.6, -h * 0.4, tx - 0.4, -h * 0.62), 1)
        S.mon('FF9EBE', blob(rng, tx, -h * 0.78, h * 0.46, h * 0.34, 9)); S.mon('FFD0E0', blob(rng, tx - h * 0.08, -h * 0.9, h * 0.3, h * 0.2, 6), 0.9)
    S.shape('5A3A3A', band(smooth([(-8, -47), (4, -44), (14, -43.4), (27, -45)]), 0.3, 0.3)); S.shape('5A3A3A', band(smooth([(8, -43.6), (15, -40), (22, -38)]), 0.22, 0.22))
    S.shape('FF9EBE', blob(rng, 6, -45, 7, 3.0, 10)); S.shape('FFD0E0', blob(rng, 18, -42, 8, 3.4, 12), 0.95); S.shape('FF86AE', blob(rng, 23, -39, 4, 2.2, 6), 0.9)
    S.add('fall', 'petal', 16, 'FFB7CE,FFD6E2,FFFFFF', 0.95, -62, 70, 5, 0.6, 1)
    S.add('flock', 'long', 3, 'FFFFFF', -40, -34, 1.8, 33, 20, 1, 6)
    return S

def sydney():
    S = Scene('sydney', 'Sydney Opera House', 13.5); rng = random.Random(24)
    S.add('sky', '2A7FDC', '7CC0F5', 'D4EEFF', 0.6)
    S.add('orb', 64, -47, 76, -44, 4.6, 'FFFDE8', 'FFF3B8', 28, 0.65, 'sun')
    S.add('clouds', 4, -46, -30, 0.3, 'FFFFFF', 0.85, 3.4)
    S.mon('9FB4D0', skyline(rng, 52, RIGHT, 3, 13, 2.6, 5.5, 0.12), 0.9)
    G = '55677F'
    S.line(G, 0.55, P().M(-12, -6).Q(19, -29, 50, -6), 1); S.line(G, 0.4, P().M(-12, -6).Q(19, -19, 50, -6), 1)
    v = P()
    for i in range(1, 16):
        s = i / 16.0; x = -12 + 62 * s; yu = -6 + (-23 * 2 * s * (1 - s)); yl = -6 + (-13 * 2 * s * (1 - s)); v.M(x, yu).L(x, yl).M(x, yl).L(x, -6)
        if i < 15: s2 = (i + 1) / 16.0; v.M(x, yl).L(-12 + 62 * s2, -6 + (-23 * 2 * s2 * (1 - s2)))
    S.line(G, 0.16, v, 1)
    S.mon(G, P().rect(LEFT, -6.6, 62 - LEFT, 1.0).rect(-15, -12, 3.2, 12.3).rect(49, -12, 3.2, 12.3).rect(-15.4, -12.8, 4, 0.8).rect(48.6, -12.8, 4, 0.8))
    S.add('ground', '2A7ACC', '0A3674')
    S.add('reflect', 0.36)
    S.add('ripple', 'FFFFFF', 0.5)
    S.add('sail', 4, 5, 18, 0.55, 'FFFFFF', 2.6)
    S.mon('C6B49C', P().rect(38, -3.0, 66, 3.3)); S.mon('A8947C', P().rect(38, -1.2, 66, 1.5), 0.9); S.mon('E0D2BE', P().rect(37.4, -3.5, 67.2, 0.6))
    def shell(x, w, h, dr, a=1.0):
        yb = -3.5
        S.mon('FFFFFF', P().M(x, yb).Q(x + dr * w * 0.12, yb - h * 0.92, x + dr * w, yb - h).Q(x + dr * w * 0.82, yb - h * 0.36, x + dr * w * 0.6, yb).Z(), a)
        S.mon('CBD8EA', P().M(x + dr * w * 0.6, yb).Q(x + dr * w * 0.82, yb - h * 0.36, x + dr * w, yb - h).Q(x + dr * w * 0.62, yb - h * 0.5, x + dr * w * 0.36, yb).Z(), 0.85 * a)
    shell(86, 9, 10, 1); shell(79, 10, 14, 1); shell(71, 11, 18, 1); shell(69, 7, 9, -1)
    shell(60, 8, 9, 1); shell(53, 9, 13, 1); shell(46, 10, 16, 1); shell(44.5, 6, 8, -1)
    S.mon('7FA0C8', P().rect(64, -6.2, 4.4, 2.7).rect(40.5, -5.6, 3.2, 2.1), 0.7)
    S.add('drift', 'F4F6FA', 1, 5, 0.25, 0.2, P().poly([(0, 6.4), (9, 6.4), (8, 8), (1, 8)]).rect(2, 4.6, 5, 1.8).s())
    S.add('drift', '2E8B57', 1, 5, 0.25, 0.2, P().rect(0.4, 6.4, 8.2, 0.5).s())
    S.add('flock', 'bird', 7, 'FFFFFF', -34, -22, 1.0, 18, 13, -1, 7)
    return S

def golden_gate():
    S = Scene('goldengate', 'Golden Gate Bridge', 16.5); rng = random.Random(25)
    S.add('sky', '3A4E9A', 'F08A6A', 'FFD490', 0.6)
    S.add('orb', 20, -16, 15, -4, 7, 'FFF1C0', 'FF7A3D', 48, 0.9, 'sun')
    S.add('clouds', 4, -46, -28, 0.3, 'FFB088', 0.5, 3.4)
    S.shape('7A4A72', under(smooth([(LEFT, -15), (-40, -20), (-12, -15), (6, -8), (18, -3), (26, 0.4)])), 0.9)
    S.shape('7A4A72', under(smooth([(76, 0.4), (86, -5), (98, -12), (116, -17), (140, -14), (RIGHT, -18)])), 0.9)
    S.add('ground', 'D07A5E', '2A2050')
    S.add('reflect', 0.34)
    S.add('ripple', 'FFD08A', 0.55)
    S.add('sail', 2, 8, 20, 0.4, 'FFF1E0', 2.2)
    R, DR, LR = 'D8452E', '9E2E1E', 'F26A4A'
    def cab(x):
        if x <= 28: return -9.6 + (x + 34) / 62.0 * (-27.0)
        if x >= 72: return -36.6 + (x - 72) / 62.0 * 27.0
        s = (x - 28) / 44.0; return (1 - s) ** 2 * -36.6 + 2 * s * (1 - s) * 15.0 + s * s * -36.6
    c = P().M(-34, -9.6); sus = P(); x = -34.0
    while x <= 134: c.L(x, cab(x)); x += 2
    x = -32.0
    while x < 134:
        if abs(x - 28) > 1.6 and abs(x - 72) > 1.6 and cab(x) < -10: sus.M(x, cab(x)).L(x, -9.2)
        x += 2.2
    S.line(DR, 0.13, sus, 0.9); S.line(R, 0.42, c, 1)
    S.mon(R, P().rect(LEFT, -9.6, RIGHT - LEFT, 1.3)); S.mon(DR, P().rect(LEFT, -8.7, RIGHT - LEFT, 0.5))
    for cx in (28, 72):
        S.mon(R, P().rect(cx - 2.7, -37.4, 1.6, 37.6).rect(cx + 1.1, -37.4, 1.6, 37.6)); S.mon(LR, P().rect(cx - 2.7, -37.4, 0.5, 37.6).rect(cx + 1.1, -37.4, 0.5, 37.6), 0.9)
        S.mon(R, P().rect(cx - 2.9, -38.2, 5.8, 1.0).rect(cx - 2.7, -32.5, 5.4, 1.5).rect(cx - 2.7, -25.5, 5.4, 1.5).rect(cx - 2.7, -18, 5.4, 1.5).rect(cx - 2.7, -5.4, 5.4, 1.0))
        S.mon(DR, P().rect(cx - 3.6, -1.6, 7.2, 1.9))
    S.add('mist', 'FFE3CC', 0.6, -5.5, 7, 0.07)
    S.add('mist', 'FFD2B8', 0.4, -15, 5, 0.05)
    S.add('flock', 'bird', 8, '4A2A4A', -44, -30, 1.0, 22, 14, 1, 5)
    return S

def big_ben():
    S = Scene('bigben', 'Big Ben', 18.5); rng = random.Random(26)
    S.add('sky', '1C2260', '6A4A9A', 'F2907C', 0.62)
    S.add('stars', 46, 0.65)
    S.add('orb', 22, -38, 17, -45, 4.2, 'F8F4E4', 'BFD0FF', 24, 0.5, 'moon')
    S.add('clouds', 3, -44, -30, 0.25, '8A5AA6', 0.4, 3.4)
    S.shape('3A2C5E', skyline(rng, LEFT, RIGHT, 2, 6, 2.4, 5, 0.1, True), 0.8)
    S.add('ground', '6A4488', '120E2C')
    S.add('reflect', 0.5)
    S.add('ripple', 'FFC27A', 0.5)
    ST, SH, DK = '6E5050', '4E3840', '2A1E2E'
    S.mon(SH, P().rect(6, -13.2, 60, 13.4)); S.mon(ST, P().rect(6, -13.2, 60, 1.1))
    pin = P()
    for k in range(21): pin.rect(6.3 + k * 2.92, -15.4, 0.7, 2.4).poly([(6.1 + k * 2.92, -15.4), (7.2 + k * 2.92, -15.4), (6.65 + k * 2.92, -16.6)])
    S.mon(SH, pin)
    S.mon('FFD98A', lit(rng, 8, -11.4, 56, 7.4, 28, 2, 0.8, 0.4, 0.6), 0.85)
    S.mon(SH, P().rect(4, -25, 9, 25.2)); S.mon(ST, P().rect(4, -25, 2.6, 25.2), 0.7)
    S.mon(SH, P().rect(3.6, -28, 1.1, 3.4).rect(11.3, -28, 1.1, 3.4).poly([(3.4, -28), (4.9, -28), (4.15, -30)]).poly([(11.1, -28), (12.6, -28), (11.85, -30)]))
    S.mon('FFD98A', lit(rng, 5, -22, 7, 14, 3, 4, 0.9, 0.4, 0.6), 0.8)
    S.line(DK, 0.16, P().M(8.5, -25).L(8.5, -33), 1); S.mon('C8202A', P().poly([(8.5, -33), (12, -32.3), (8.5, -31.4)]))
    cx = 78.0
    S.mon(SH, P().rect(cx - 3.7, -27, 7.4, 27.2)); S.mon(ST, P().rect(cx - 3.7, -27, 2.2, 27.2), 0.75)
    rib = P()
    for k in range(5): rib.rect(cx - 3.2 + k * 1.5, -26, 0.35, 25)
    S.mon(DK, rib, 0.35)
    S.mon(SH, P().rect(cx - 4.6, -35.4, 9.2, 8.6)); S.mon(ST, P().rect(cx - 4.6, -35.4, 9.2, 0.7).rect(cx - 4.6, -27.4, 9.2, 0.7))
    S.mon('FFF3C0', P().ell(cx, -31.1, 3.2, 3.2)); S.add('lamp', cx, -31.1, 11, 'FFE9A0', 0.5, 0)
    S.line(DK, 0.3, P().M(cx, -31.1).L(cx, -33.5).M(cx, -31.1).L(cx + 1.7, -30.3), 1); S.line(DK, 0.18, P().M(cx + 3.2, -31.1).L(cx + 2.6, -31.1).M(cx - 3.2, -31.1).L(cx - 2.6, -31.1).M(cx, -34.3).L(cx, -33.7).M(cx, -27.9).L(cx, -28.5), 1)
    S.mon(DK, P().poly([(cx - 4.6, -35.4), (cx + 4.6, -35.4), (cx + 2.6, -40.4), (cx - 2.6, -40.4)])); S.mon(SH, P().rect(cx - 2.2, -42.6, 4.4, 2.2)); S.mon('FFD98A', P().rect(cx - 1.6, -42.1, 3.2, 1.2), 0.9)
    S.mon(DK, P().poly([(cx - 2.6, -42.6), (cx + 2.6, -42.6), (cx, -49)])); S.line(DK, 0.18, P().M(cx, -49).L(cx, -51), 1)
    S.mon(DK, P().rect(LEFT, -4.4, RIGHT - LEFT, 1.4))
    br = P(); lw = P()
    for k in range(-5, 13):
        x0 = k * 15.0 - 4; br.rect(x0 - 1.2, -4.4, 2.4, 4.7); lw.M(x0 + 1.2, -0.2).Q(x0 + 7.5, -5.2, x0 + 13.8, -0.2)
    S.mon(DK, br); S.line(DK, 0.9, lw, 1)
    for k in range(-2, 16): S.add('lamp', k * 7.5 - 1, -5.6, 2.2, 'FFD9A0', 0.6, 0)
    S.add('drift', 'C8202A', 1, 5.5, 0, 0.1, P().rect(0, -7.6, 5.6, 3.1).s())
    S.add('drift', 'FFE9A0', 0.9, 5.5, 0, 0.1, P().rect(0.5, -7.1, 4.6, 0.8).rect(0.5, -5.9, 4.6, 0.8).s())
    S.add('drift', 'C8202A', 1, -4.2, 0, 0.55, P().rect(0, -7.6, 5.6, 3.1).s())
    S.add('drift', 'FFE9A0', 0.9, -4.2, 0, 0.55, P().rect(0.5, -7.1, 4.6, 0.8).rect(0.5, -5.9, 4.6, 0.8).s())
    S.add('flock', 'bird', 6, '1A1430', -42, -34, 0.9, 26, 14, -1, 8)
    return S

def burj():
    S = Scene('burj', 'Burj Khalifa', 20.5); rng = random.Random(27)
    S.add('sky', '050A24', '101A4C', '4A2E6E', 0.68)
    S.add('stars', 100, 0.95)
    S.add('shoot', 41)
    S.add('orb', 16, -40, 22, -46, 4.4, 'F8F4E4', 'BFD0FF', 26, 0.5, 'moon')
    S.mon('0E1638', skyline(rng, LEFT, RIGHT, 5, 17, 3.2, 6.5, 0.14))
    r2 = random.Random(5); x = LEFT
    w_ = P()
    while x < RIGHT:
        if r2.random() < 0.85: w_.rect(x, -1.2 - r2.random() * 9, 0.5, 0.5)
        x += 0.9 + r2.random() * 1.2
    S.mon('FFD98A', w_, 0.75)
    for bx, bw, bh, c in ((14, 6, 21, '16224E'), (27, 5, 16, '121C44'), (68, 5.5, 19, '16224E'), (82, 6.5, 24, '121C44')):
        S.mon(c, P().rect(bx, -bh, bw, bh + 0.3).poly([(bx, -bh), (bx + bw, -bh), (bx + bw * 0.5, -bh - 2.4)]))
        S.mon('8FD0FF', lit(r2, bx + 0.5, -bh + 1, bw - 1, bh - 2, 4, int(bh / 1.3), 0.45, 0.5, 0.4), 0.7)
    cx = 50.0; prof = [(0, 6.6), (6, 5.9), (11, 5.2), (16, 4.4), (21, 3.7), (26, 3.0), (30.5, 2.3), (35, 1.7), (39, 1.1), (42.5, 0.6), (45.5, 0.25)]
    for i, (h0, hw) in enumerate(prof):
        h1 = prof[i + 1][0] if i + 1 < len(prof) else 49.5
        off = (0.5 if i % 3 == 0 else (-0.4 if i % 3 == 1 else 0)) * (1 - i / 11.0)
        S.mon('26386E', P().rect(cx - hw + off, -h1, 2 * hw, h1 - h0 + 0.3)); S.mon('A9C8FF', P().rect(cx - hw + off, -h1, max(0.18, hw * 0.34), h1 - h0 + 0.3), 0.85)
        S.mon('E8F2FF', P().rect(cx - hw + off, -h1, 2 * hw, 0.22), 0.9)
    S.line('A9C8FF', 0.2, P().M(cx, -49.5).L(cx, -52.5), 1)
    S.add('lamp', cx, -52.5, 3, 'FF4A4A', 0.9, 3)
    S.add('lamp', cx, -24, 34, '6F9CFF', 0.2, 0)
    S.add('ground', '18286A', '040820')
    S.add('reflect', 0.5)
    S.add('ripple', 'A9BCFF', 0.45)
    for cxp, h in ((3, 11), (9, 8), (92, 9), (98, 12)): palm(S, cxp, 0.4, h, '070C22', (cxp % 2) * 1.2 - 0.6)
    S.add('jets', 15, 20, 80, 1.5, 15, 'CFE6FF', 0.8)
    S.add('jets', 9, 30, 70, 1.5, 21, 'FFFFFF', 0.55)
    S.add('motes', 6, 'FFD98A', 0.7, -3, 1, 0.25, 0.3)
    return S

PACK_A = [angkor(), santorini(), fuji(), sydney(), golden_gate(), big_ben(), burj()]

# ================================================================= pictures
def sheet(path, scenes, cols=4, cw=300, ch=520, horizon=0.34, hours=True):
    import cairo
    cap, gap = (50 if hours else 30), 14; rows = (len(scenes) + cols - 1) // cols
    Wd = cols * cw + (cols + 1) * gap; Ht = rows * (ch + cap) + (rows + 1) * gap
    sf = cairo.ImageSurface(cairo.FORMAT_ARGB32, Wd, Ht); cr = cairo.Context(sf)
    cr.set_source_rgb(0x18 / 255, 0x18 / 255, 0x1c / 255); cr.paint()
    for i, S in enumerate(scenes):
        x = gap + (i % cols) * (cw + gap); y = gap + (i // cols) * (ch + cap + gap)
        cr.save(); cr.translate(x, y); cr.rectangle(0, 0, cw, ch); cr.clip()
        paint(cr, cw, ch, 11.0 + i * 3.7, split(S), 0.5, horizon)
        cr.restore()
        cr.select_font_face('DejaVu Sans', cairo.FONT_SLANT_NORMAL, cairo.FONT_WEIGHT_BOLD); cr.set_font_size(15 if hours else 12); cr.set_source_rgb(1, 1, 1)
        e = cr.text_extents(S.name); cr.move_to(x + (cw - e.width) / 2, y + ch + 21); cr.show_text(S.name)
        if not hours: continue
        cr.select_font_face('DejaVu Sans', cairo.FONT_SLANT_NORMAL, cairo.FONT_WEIGHT_NORMAL); cr.set_font_size(12.5); cr.set_source_rgb(0.75, 0.75, 0.8)
        hl = hours_label(scenes, i); e = cr.text_extents(hl); cr.move_to(x + (cw - e.width) / 2, y + ch + 40); cr.show_text(hl)
    sf.write_to_png(path)

# ================================================================= PACK B — Incredible India
def munnar():
    S = Scene('munnar', 'Munnar Tea Hills', 5.0); rng = random.Random(31)
    S.add('sky', '5A6EC0', 'F5B6A0', 'FFE8BC', 0.6)
    S.add('stars', 14, 0.3)
    S.add('orb', 66, -12, 70, -25, 6, 'FFF6D0', 'FFB061', 40, 0.85, 'sun')
    S.add('clouds', 3, -46, -34, 0.3, 'FFD9D0', 0.55, 3.0)
    S.add('ridge', 'C3CCE6', -24, 6, 0.05, 0.4, 1, 0.3)
    S.add('ridge', 'A3BCCB', -18, 5, 0.07, 2.2, 1, 0.5)
    S.add('mist', 'FFF4E6', 0.4, -15, 5, 0.08)
    def hillrows(pts, c, row, n, floor=6):
        sm = smooth(pts, 3.2); S.shape(c, under(sm, floor))
        for k in range(1, n + 1):
            S.line(row, 0.2, P().poly([(x, y + k * 1.7 + 0.25 * math.sin(x * 0.5 + k)) for x, y in sm]).s()[:-1], 0.55)
    hillrows([(LEFT, -10), (-40, -15), (-14, -11), (6, -17), (26, -12), (44, -19), (62, -13), (82, -18), (104, -12), (130, -16), (RIGHT, -10)], '7DB874', 'A6D98A', 5)
    S.add('mist', 'FFFFFF', 0.4, -8, 4, 0.06)
    for tx, ty, h in ((12, -13.5, 8), (48, -17, 9), (90, -15.5, 7)): tree(S, tx, ty, h, '4A3A2A', '3F7F4A', '5FA060', rng)
    hillrows([(LEFT, -4), (-30, -9), (-6, -5), (16, -11), (34, -6), (54, -10), (74, -5), (92, -9), (116, -4), (RIGHT, -8)], '4F9A58', '86C97A', 5, 8)
    S.shape('F4EFE6', P().rect(60, -13.6, 7, 3.4)); S.shape('B8453A', P().poly([(59, -13.6), (68, -13.6), (65.6, -16.2), (61.4, -16.2)])); S.shape('6A4A3A', P().rect(62.6, -12.2, 1.2, 2))
    S.add('ground', '3A8A4C', '0F3A26')
    gp = smooth([(LEFT, 3), (-20, 1), (10, 4), (40, 1.5), (70, 5), (100, 2), (RIGHT, 4)], 4)
    for k in range(9): S.line('7CC474', 0.22 + k * 0.05, P().poly([(x, y + 2 + k * (3.4 + k * 0.9) + 0.4 * math.sin(x * 0.4 + k)) for x, y in gp]).s()[:-1], 0.5)
    S.add('mist', 'FFFFFF', 0.25, 2, 5, 0.05)
    S.add('flock', 'bird', 6, '3A5A4A', -38, -28, 0.9, 22, 14, 1, 3)
    return S

def backwaters():
    S = Scene('backwaters', 'Kerala Backwaters', 8.0); rng = random.Random(32)
    S.add('sky', '5FB8E6', 'BFE6F0', 'F6F8DC', 0.6)
    S.add('orb', 22, -38, 30, -46, 5, 'FFFBE0', 'FFEFA8', 30, 0.7, 'sun')
    S.add('clouds', 3, -47, -35, 0.25, 'FFFFFF', 0.85, 3.2)
    fl = P()
    for i in range(64): fl.ell(LEFT + i * 4.5 + rng.random() * 2, -2.4 - rng.random() * 2.2, 3.2, 2.8)
    S.mon('5FA878', fl)
    for i in range(22):
        x = -14 + i * 6.1 + rng.random() * 3; h = 9 + rng.random() * 9
        palm(S, x, 0.3, h, '2A7050' if i % 3 else '1F5A40', (rng.random() - 0.5) * 4, True)
    S.add('ground', '4FAE96', '0C4648')
    S.add('reflect', 0.5)
    S.add('ripple', 'FFFFFF', 0.4)
    S.add('motes', 7, 'FF9EC4,FFFFFF', 0.9, 30, 90, 0.6, 0.15)
    # the houseboat
    hull = P().M(0, 3.2).Q(-1.5, 0.6, -4, -0.6).Q(1, 6.6, 6, 6.6).L(26, 6.6).Q(31, 6.4, 35, -0.4).Q(32.5, 2.6, 28, 3.2).Z()
    roof = P().M(3, 3.2).L(3, -1.2).Q(15, -6.4, 27, -1.2).L(27, 3.2).Z()
    win = P().rect(5.5, -0.2, 3.4, 2.6).rect(10.5, -0.2, 3.4, 2.6).rect(15.5, -0.2, 3.4, 2.6).rect(20.5, -0.2, 3.4, 2.6)
    S.add('drift', 'D9B36A', 1, 2.4, 0.2, 0.25, roof.s()); S.add('drift', 'B38A45', 0.8, 2.4, 0.2, 0.25, P().M(3, -1.2).Q(15, -6.4, 27, -1.2).L(27, -0.4).Q(15, -5.4, 3, -0.4).Z().s())
    S.add('drift', '4A2E1A', 0.85, 2.4, 0.2, 0.25, win.s()); S.add('drift', '3A2414', 1, 2.4, 0.2, 0.25, hull.s())
    can = P().M(0, 14).Q(7, 16.6, 14, 14).L(13, 15.4).Q(7, 17, 1, 15.4).Z()
    S.add('drift', '2A1A10', 1, -1.6, 0.25, 0.7, can.s()); S.add('drift', '2A1A10', 1, -1.6, 0.25, 0.7, person(4, 14.6, 4.2).s()); S.add('drift', 'F2E6C8', 1, -1.6, 0.25, 0.7, P().ell(4, 10.6, 1.5, 0.45).s())
    S.add('flock', 'long', 5, 'FFFFFF', -36, -26, 1.9, 27, 18, -1, 2)
    return S

def ladakh():
    S = Scene('ladakh', 'Ladakh Monastery', 11.0); rng = random.Random(33)
    S.add('sky', '1A58C4', '5A9AE8', 'C4E0F8', 0.62)
    S.add('orb', 84, -46, 78, -50, 4.2, 'FFFDE8', 'FFF3B8', 26, 0.6, 'sun')
    S.add('clouds', 2, -44, -36, 0.2, 'FFFFFF', 0.9, 3.0)
    pk = [(LEFT, -16), (-30, -24), (-12, -18), (2, -29), (14, -21), (26, -33), (40, -23), (52, -30), (66, -22), (80, -34), (94, -24), (110, -30), (130, -20), (RIGHT, -26)]
    S.shape('9FB0D2', P().poly(pk + [(RIGHT, 1), (LEFT, 1)]))
    for (x, y) in pk:
        if y < -27: S.shape('FFFFFF', P().poly([(x, y), (x + 5, y + 6), (x + 2.4, y + 4.6), (x + 0.6, y + 7), (x - 1.4, y + 4.4), (x - 4.6, y + 6.4)]))
    S.shape('C29A70', under(smooth([(LEFT, -8), (-30, -12), (-8, -9), (10, -14), (28, -10), (50, -12), (80, -9), (104, -15), (130, -10), (RIGHT, -13)])))
    S.shape('A88058', under(smooth([(LEFT, -3), (-20, -6), (4, -4), (22, -7), (40, -4), (100, -5), (RIGHT, -4)])), 0.9)
    hp = [(30, 0.4), (38, -7), (48, -14), (58, -20), (66, -22), (76, -17), (86, -9), (96, 0.4)]
    S.mon('93704C', under(smooth(hp), 0.4)); S.mon('7C5C3C', P().poly([(66, -22), (76, -17), (86, -9), (96, 0.4), (74, 0.4)]), 0.5)
    for i in range(26):
        x = 36 + rng.random() * 50; yt = interp(hp, x) + 1.2 + rng.random() * 5
        if yt > -1.5: continue
        w = 3 + rng.random() * 3; h = 2 + rng.random() * 2
        S.mon('F6F1E8', P().rect(x - w / 2, yt, w, h)); S.mon('8E2A2A', P().rect(x - w / 2 - 0.1, yt - 0.1, w + 0.2, 0.55)); S.mon('2A1A1A', lit(rng, x - w / 2 + 0.3, yt + 0.8, w - 0.6, h - 1, max(2, int(w)), 1, 0.9, 0.35, 0.6), 0.85)
    S.mon('A83232', P().rect(59, -27, 12, 6)); S.mon('F6F1E8', P().rect(59, -23, 12, 2.2)); S.mon('E8B83A', P().poly([(58, -27), (72, -27), (70, -28.8), (60, -28.8)]).rect(64.2, -30.6, 1.6, 1.8)); S.mon('2A1A1A', lit(rng, 60, -25.8, 10, 2, 5, 1, 1, 0.4, 0.7), 0.85)
    # the chorten (stupa) and prayer flags
    S.mon('F6F1E8', P().rect(8, -3, 10, 3.2).rect(9.4, -5, 7.2, 2).ell(13, -7.4, 2.9, 2.7).rect(12, -11, 2, 1.6)); S.mon('D9D2C4', P().rect(15, -3, 3, 3.2).rect(14.6, -5, 2, 2), 0.8)
    S.mon('E8B83A', P().poly([(12.2, -11), (13.8, -11), (13, -15.4)]).ell(13, -15.8, 0.6, 0.5))
    FL = '2F6FD0,FFFFFF,D83A3A,2E9E5A,F2C230'
    S.add('flags', 'flag', 15, FL, 13, -15, 50, -19, 2.6, 1.3)
    S.add('flags', 'flag', 11, FL, -12, -24, 13, -15, 2.4, 1.3)
    S.add('flags', 'flag', 8, FL, 13, -15, 26, -1, 1.4, 1.1)
    S.add('ground', 'C6A078', '6A4A32')
    S.shape('4FB4CC', band(smooth([(LEFT, 14), (-10, 11), (20, 16), (50, 10), (80, 15), (110, 9), (RIGHT, 13)]), 2.2, 2.2), 0.9)
    S.shape('BFE8F2', band(smooth([(LEFT, 14), (-10, 11), (20, 16), (50, 10), (80, 15), (110, 9), (RIGHT, 13)]), 0.3, 0.3), 0.6)
    S.add('ridge', '8A6646', 30, 3, 0.05, 1.2, 0.8, 1.2)
    S.add('wheel', 44, -40, 9, 3, '3A2A22', 1.6, 26)
    return S

def hawa_mahal():
    S = Scene('hawamahal', 'Hawa Mahal, Jaipur', 15.0); rng = random.Random(34)
    S.add('sky', '4466C4', 'F0A878', 'FFDCA6', 0.6)
    S.add('orb', 86, -32, 90, -18, 6, 'FFF3C8', 'FF9A4A', 40, 0.85, 'sun')
    S.add('clouds', 3, -46, -32, 0.3, 'FFC8A8', 0.5, 3.2)
    hills = smooth([(LEFT, -8), (-30, -14), (-6, -10), (12, -16), (30, -11), (60, -13), (84, -17), (104, -11), (RIGHT, -14)])
    S.shape('C98E90', under(hills)); S.shape('B07478', band(hills, 0.9, 0), 0.9)
    PK, LT, DK, WH = 'E8796A', 'F6A08C', '8A2E3E', 'FFE9DC'
    for bx, bw, bh in ((-30, 38, 9), (4, 14, 12), (82, 14, 12), (94, 40, 9)):
        S.shape('D96A5E', P().rect(bx, -bh, bw, bh + 0.3)); S.shape(WH, P().rect(bx, -bh - 0.4, bw, 0.5), 0.9)
        a = P(); n = int(bw / 3.4)
        for k in range(n): a.parch(bx + 0.8 + k * (bw - 1) / n, -1, 1.6, 4.4); a.rect(bx + 1.0 + k * (bw - 1) / n, -bh + 1.6, 1.2, 1.8)
        S.shape(DK, a, 0.75)
    tiers = [(20, 80), (20, 80), (24, 76), (32, 68), (40, 60)]; th = 6.6
    for i, (x0, x1) in enumerate(tiers):
        yb = -i * th; n = int(round((x1 - x0) / 4.0)); bw = (x1 - x0) / n
        S.mon(PK, P().rect(x0, yb - th, x1 - x0, th + 0.2))
        lt = P(); win = P(); cap = P(); trim = P()
        for k in range(n):
            x = x0 + k * bw
            lt.rect(x + 0.15, yb - th + 0.9, 0.5, th - 0.9)
            win.parch(x + bw * 0.3, yb - 0.9, bw * 0.4, 2.6).rect(x + bw * 0.34, yb - 4.6, bw * 0.32, 0.9)
            trim.parch(x + bw * 0.24, yb - 0.75, bw * 0.52, 3.0)
            cap.M(x + 0.2, yb - th + 0.3).Q(x + bw / 2, yb - th - 1.9, x + bw - 0.2, yb - th + 0.3).Z()
        S.mon(LT, lt, 0.9); S.mon(WH, trim, 0.9); S.mon(DK, win); S.mon(LT, cap); S.mon(WH, P().rect(x0 - 0.3, yb - th + 0.1, x1 - x0 + 0.6, 0.45))
    S.mon(PK, P().rect(45, -37.6, 10, 4.8)); S.mon(DK, P().parch(46.4, -33.6, 1.8, 2.8).parch(49.1, -33.6, 1.8, 2.8).parch(51.8, -33.6, 1.8, 2.8))
    S.mon(LT, P().M(44.4, -37.4).Q(50, -43.6, 55.6, -37.4).Z()); S.mon('F2C230', P().rect(49.8, -42.6, 0.4, 2.2).ell(50, -42.8, 0.5, 0.45))
    S.mon('C8604F', P().rect(18, -1.6, 64, 1.9)); S.mon(DK, P().parch(47.6, 0.2, 4.8, 5.4))
    S.add('ground', 'DC9072', '5A2A3A')
    for cx, cy, c, ph in ((14, -36, 'E0409A', 0.1), (30, -44, 'F2C230', 0.4), (72, -42, '2EC4B6', 0.7), (90, -38, 'FF6B35', 0.25), (62, -48, '8E44AD', 0.55)):
        S.add('drift', c, 1, 0, 1.6, ph, P().poly([(cx, cy - 1.8), (cx + 1.4, cy), (cx, cy + 1.8), (cx - 1.4, cy)]).s())
        S.add('drift', 'FFFFFF', 0.7, 0, 1.6, ph, P().poly([(cx - 0.12, cy + 1.8), (cx + 0.12, cy + 1.8), (cx + 0.5, cy + 5), (cx + 0.3, cy + 5)]).s())
    S.add('swarm', 12, 50, -30, 44, 9, '5A3A4A', 0.8)
    return S

def varanasi():
    S = Scene('varanasi', 'Ganga Aarti, Varanasi', 18.0); rng = random.Random(35)
    S.add('sky', '1C1848', '8A3A6A', 'FF9A4A', 0.6)
    S.add('stars', 34, 0.55)
    S.add('clouds', 3, -44, -30, 0.25, 'B0507A', 0.4, 3.4)
    S.add('ground', '8A3E5C', '140A28')
    S.add('reflect', 0.5)
    S.add('ripple', 'FFB45E', 0.6)
    A, B, C = '2A1634', '3C1F42', '4E2A4E'
    x = LEFT
    while x < RIGHT:
        w = 5 + rng.random() * 7; h = 9 + rng.random() * 12
        S.mon(rng.choice([A, B, C]), P().rect(x, -h - 4, w, h + 0.2))
        if rng.random() < 0.8: S.mon('FFB45E', lit(rng, x + 0.6, -h - 2.6, w - 1.2, h - 3, max(2, int(w / 1.8)), max(2, int(h / 3)), 0.4, 0.4, 0.45), 0.8)
        x += w - 0.4
    def shikhara(cx, yb, w, h, c):
        S.mon(c, P().M(cx - w / 2, yb).C(cx - w / 2, yb - h * 0.55, cx - w * 0.22, yb - h * 0.88, cx, yb - h).C(cx + w * 0.22, yb - h * 0.88, cx + w / 2, yb - h * 0.55, cx + w / 2, yb).Z())
        S.mon('F2C230', P().ell(cx, yb - h - 0.5, 0.7, 0.55)); S.line('F2C230', 0.16, P().M(cx, yb - h - 1).L(cx, yb - h - 3.6), 1); S.mon('FF8A1E', P().poly([(cx, yb - h - 3.6), (cx + 2.2, yb - h - 3.1), (cx, yb - h - 2.4)]))
    shikhara(12, -14, 6, 16, C); shikhara(34, -16, 7.5, 21, B); shikhara(70, -15, 6.5, 18, C); shikhara(90, -13, 5.5, 14, B); shikhara(52, -12, 4.6, 12, A)
    st = P()
    for k in range(6): st.rect(LEFT, -4.2 + k * 0.72, RIGHT - LEFT, 0.26)
    S.mon('5E3048', P().rect(LEFT, -4.3, RIGHT - LEFT, 4.6)); S.mon('9A5A6A', st, 0.55)
    um = P()
    for ux in (6, 22, 41, 59, 78, 95): um.M(ux - 3, -6.6).Q(ux, -9.4, ux + 3, -6.6).Z().rect(ux - 0.12, -6.6, 0.24, 2.6)
    S.mon('D8A860', um)
    pr = P()
    for px in (16, 30, 44, 56, 70, 84): pr.rect(px - 1.8, -5.0, 3.6, 0.8); pr.ell(px, -8.5, 0.42, 0.46); pr.poly([(px - 0.6, -5), (px + 0.6, -5), (px + 0.45, -8.1), (px - 0.45, -8.1)]); pr.poly([(px + 0.3, -7.6), (px + 1.7, -8.6), (px + 1.8, -8.2), (px + 0.4, -7)])
    S.mon('1A0F26', pr)
    S.add('lamp', 50, -8, 40, 'FF8A1E', 0.3, 1.5)
    S.add('flames', 6, 12.5, 91, -9.2, 1.1, 'FFB340')
    for sx in (18, 46, 72): S.add('smoke', sx, -10, 16, 5, 'FFD9B0', 0.28)
    S.add('motes', 18, 'FFC24A,FFE08A', 0.95, 4, 70, 0.34, 0.25)
    boat = P().M(0, 9).Q(8, 12.4, 16, 9).L(14.6, 10.8).Q(8, 13, 1.4, 10.8).Z()
    for vx, ph, n in ((1.3, 0.2, 4), (-0.9, 0.62, 3)):
        S.add('drift', '160C22', 1, vx, 0.2, ph, boat.s())
        pp = P()
        for k in range(n): pp.ell(4 + k * 2.6, 7.2, 0.5, 0.55); pp.rect(3.5 + k * 2.6, 7.7, 1.0, 2.2)
        S.add('drift', '160C22', 1, vx, 0.2, ph, pp.s())
    S.add('flock', 'bird', 7, '1A0F26', -40, -30, 0.9, 24, 14, 1, 6)
    return S

def golden_temple():
    S = Scene('goldentemple', 'Golden Temple, Amritsar', 20.5); rng = random.Random(36)
    S.add('sky', '03081E', '0C1844', '2E387A', 0.66)
    S.add('stars', 120, 1.0)
    S.add('shoot', 43)
    S.add('orb', 84, -42, 76, -47, 5, 'F8F4E4', 'BFD0FF', 28, 0.55, 'moon')
    S.add('ground', '16286E', '03081E')
    S.add('reflect', 0.62)
    S.add('ripple', 'FFD98A', 0.5)
    W1, W2 = 'C4CEEC', '8E9CC8'
    S.mon(W1, P().rect(LEFT, -5.4, RIGHT - LEFT, 5.7)); S.mon('E6ECFC', P().rect(LEFT, -5.8, RIGHT - LEFT, 0.5))
    ar = P(); dm = P()
    for k in range(-30, 64):
        ar.parch(k * 3.0 + 0.6, 0, 1.8, 3.6)
        if k % 5 == 0: dm.dome(k * 3.0 + 1.5, -5.8, 1.5, 2.4, 0.7).rect(k * 3.0 + 0.2, -7.0, 2.6, 1.3)
    S.mon('4A5A94', ar, 0.75); S.mon('E6ECFC', dm)
    for tx in (6, 94):
        S.mon(W1, P().rect(tx - 2.4, -17, 4.8, 12)); S.mon(W2, P().rect(tx + 0.9, -17, 1.5, 12), 0.7); S.mon('E6ECFC', P().dome(tx, -17.4, 2.2, 3.6, 0.8).rect(tx - 2.8, -17.6, 5.6, 0.5)); S.mon('FFD98A', P().parch(tx - 0.8, -11, 1.6, 3).parch(tx - 0.8, -6.5, 1.6, 3), 0.85)
    S.mon(W1, P().rect(60, -1.6, RIGHT - 60, 1.9)); S.mon('E6ECFC', P().rect(60, -2.0, RIGHT - 60, 0.4))
    for k in range(9): S.add('lamp', 64 + k * 6, -3.2, 2.0, 'FFD9A0', 0.6, 0)
    G, GL, GS, GD = 'F2C230', 'FFE88A', 'C8922A', '8A5A14'
    S.add('lamp', 50, -11, 30, 'FFC24A', 0.4, 0)
    S.mon('F4F1E6', P().rect(38.5, -7.2, 23, 7.5)); S.mon('C9CDE0', P().rect(56.5, -7.2, 5, 7.5), 0.6)
    S.mon(GD, P().parch(48.4, 0.2, 3.2, 5.2)); S.mon(G, P().parch(41, -0.6, 2.2, 4.2).parch(44.6, -0.6, 2.2, 4.2).parch(53.2, -0.6, 2.2, 4.2).parch(56.8, -0.6, 2.2, 4.2), 0.9)
    S.mon(G, P().rect(38, -15, 24, 7.8)); S.mon(GS, P().rect(56, -15, 6, 7.8), 0.8); S.mon(GL, P().rect(38, -15, 3.4, 7.8), 0.8); S.mon(GL, P().rect(37.4, -15.5, 25.2, 0.6).rect(37.4, -7.6, 25.2, 0.5))
    wn = P()
    for k in range(7): wn.parch(39.6 + k * 3.1, -8.4, 1.7, 3.8)
    S.mon(GD, wn, 0.85)
    sd = P()
    for k in range(11): sd.dome(39 + k * 2.2, -15.5, 0.75, 1.3, 0.7)
    S.mon(GL, sd)
    for cx in (38.6, 61.4):
        S.mon(G, P().rect(cx - 1.4, -18, 2.8, 2.6)); S.mon(GD, P().parch(cx - 0.6, -15.6, 1.2, 1.8), 0.8); S.mon(GL, P().dome(cx, -18, 1.7, 2.8, 0.8)); S.line(GL, 0.14, P().M(cx, -20.8).L(cx, -22), 1)
    S.mon(G, P().rect(43.6, -19.8, 12.8, 4.4)); S.mon(GS, P().rect(52.6, -19.8, 3.8, 4.4), 0.8); S.mon(GD, P().parch(45, -15.9, 1.6, 2.8).parch(47.8, -15.9, 1.6, 2.8).parch(50.6, -15.9, 1.6, 2.8).parch(53.4, -15.9, 1.6, 2.8), 0.8)
    S.mon(GL, P().rect(43.2, -20.3, 13.6, 0.6)); S.mon(G, P().dome(50, -20.3, 5.2, 7.4, 0.85)); S.mon(GL, P().M(46, -21.4).C(45.2, -23.2, 46.4, -25, 48, -26.2).C(47.2, -24.6, 46.8, -22.8, 47.2, -21.4).Z(), 0.9); S.mon(GS, P().dome(52.6, -20.3, 2.4, 6.2, 0.9), 0.55)
    S.mon(GL, P().ell(50, -27.9, 0.9, 0.5).ell(50, -28.9, 0.5, 0.45)); S.line(GL, 0.2, P().M(50, -27.6).L(50, -31.4), 1)
    S.line('E8E2D0', 0.3, P().M(24, 0).L(24, -30), 1); S.mon('FF8A1E', P().poly([(24, -30), (24, -24.5), (29.5, -26.2)])); S.mon('F2C230', P().ell(24, -30.5, 0.5, 0.5))
    S.add('motes', 12, 'FFD98A,FFF1C0', 0.85, 6, 60, 0.3, 0.2)
    S.add('flock', 'long', 2, 'F4F6FF', -44, -36, 2.0, 37, 22, 1, 5)
    return S

PACK_B = [munnar(), backwaters(), ladakh(), hawa_mahal(), varanasi(), golden_temple()]

# ================================================================= PACK C — Festivals
RAINBOW = 'FF4FA0,FFC400,2ECC71,3FA9F5,9B59B6,FF6B35'
def star5(cx, cy, r):
    pts = []
    for i in range(10):
        a = -1.5708 + i * 0.6283; rr = r if i % 2 == 0 else r * 0.42; pts.append((cx + math.cos(a) * rr, cy + math.sin(a) * rr))
    return P().poly(pts)

def holi():
    S = Scene('holi', 'Holi', 6.0); rng = random.Random(41)
    S.add('sky', '5FB8F2', 'BFE6FF', 'FFF3E0', 0.6)
    S.add('orb', 78, -40, 84, -46, 5, 'FFFBE0', 'FFEFA8', 30, 0.7, 'sun')
    S.add('clouds', 2, -47, -38, 0.25, 'FFFFFF', 0.85, 3.0)
    for n, c, y0, y1, sp in ((1, 'FF4FA0', -30, -18, 0.5), (2, 'FFC400', -26, -12, 0.4), (3, '2ECC71', -24, -10, 0.35), (4, '3FA9F5', -32, -14, 0.3)):
        S.add('clouds', n, y0, y1, sp, c, 0.45, 4.2)
    x = LEFT; k = 0
    while x < RIGHT:
        w = 9 + rng.random() * 6; h = 8 + rng.random() * 7; c = ['FFFFFF', 'FFF1DC', 'FDE2E4', 'E2F0CB', 'DCEBFF'][k % 5]
        S.shape(c, P().rect(x, -h, w, h + 0.3)); S.shape('D9B08C', P().rect(x - 0.3, -h - 0.5, w + 0.6, 0.6))
        S.shape(['3FA9F5', 'E0409A', '2E9E5A', 'FF8A1E'][k % 4], P().parch(x + w * 0.38, 0.2, w * 0.24, h * 0.5).rect(x + w * 0.1, -h * 0.74, w * 0.2, h * 0.24).rect(x + w * 0.7, -h * 0.74, w * 0.2, h * 0.24), 0.9)
        x += w + 0.3; k += 1
    tree(S, 50, 0.3, 24, '6A4A3A', '4F9A58', '7DC474', rng)
    S.add('flags', 'tri', 22, RAINBOW, -6, -27, 50, -19, 3.2, 1.6)
    S.add('flags', 'tri', 22, RAINBOW, 50, -19, 106, -26, 3.2, 1.6)
    S.add('ground', 'F6DFC0', 'D2A482')
    for i in range(26):
        c = RAINBOW.split(',')[i % 6]; cx = rng.random() * 120 - 10; cy = 6 + rng.random() ** 1.4 * 110; r = 3 + rng.random() * 7
        S.shape(c, blob(rng, cx, cy, r, r * 0.42, 6), 0.4)
    for i, px in enumerate((16, 27, 39, 62, 74, 86)):
        c = RAINBOW.split(',')[i % 6]; h = 6.4 + (i % 3) * 0.5
        S.shape('FFFFFF', person(px, 0.6, h)); S.shape(c, blob(rng, px, -h * 0.45, 1.0, 1.4, 4), 0.85)
        S.line('FFFFFF', 0.5, P().M(px - 0.6, -h * 0.66).L(px - 2.2, -h * 1.0).M(px + 0.6, -h * 0.66).L(px + 2.2, -h * 1.04), 1)
        S.add('lamp', px + (2.4 if i % 2 else -2.4), -h * 1.15, 5.5, c, 0.6, 2.2)
    S.add('motes', 26, RAINBOW, 0.8, -34, -2, 0.7, 0.5)
    S.add('fall', 'snow', 40, RAINBOW, 0.75, -50, 60, 3.0, 0.5, 0)
    return S

def ganesh():
    S = Scene('ganesh', 'Ganesh Chaturthi', 10.0); rng = random.Random(42)
    S.add('sky', '4FA2F0', 'BFE2FA', 'FFF1D4', 0.6)
    S.add('orb', 14, -44, 20, -48, 4.6, 'FFFBE0', 'FFEFA8', 28, 0.65, 'sun')
    S.add('clouds', 3, -47, -38, 0.25, 'FFFFFF', 0.85, 3.0)
    S.shape('7DB874', skyline(rng, LEFT, RIGHT, 2, 4, 5, 9), 0.0)
    x = LEFT; k = 0
    while x < RIGHT:
        w = 8 + rng.random() * 6; h = 7 + rng.random() * 9; c = ['F2D9B8', 'E8C7A0', 'F6E6CC', 'E2CDB0'][k % 4]
        S.shape(c, P().rect(x, -h, w, h + 0.3)); S.shape('8A5A3A', lit(rng, x + 0.8, -h + 1.2, w - 1.6, h - 2.4, max(2, int(w / 3)), max(2, int(h / 3.4)), 0.9, 0.4, 0.5), 0.6)
        x += w + 0.2; k += 1
    R, G, GL = 'C8202A', 'F2C230', 'FFE27A'
    # the mandap
    S.shape(R, P().rect(22, -34, 56, 4.5)); S.shape(G, P().rect(21, -35, 58, 1.2).rect(21, -29.8, 58, 0.7))
    sc = P()
    for k in range(14): sc.M(22 + k * 4, -29.2).Q(24 + k * 4, -25.6, 26 + k * 4, -29.2).Z()
    S.shape(G, sc)
    for px in (23, 74.2): S.shape('E8B83A', P().rect(px, -29.5, 2.8, 29.8)); S.shape(R, P().rect(px, -22, 2.8, 1).rect(px, -12, 2.8, 1).rect(px - 0.6, -2, 4, 2.3))
    S.shape('FFF3DC', P().rect(26, -29.4, 48, 29.6), 0.5)
    S.add('lamp', 50, -18, 30, 'FFE27A', 0.55, 0)
    S.add('flags', 'bulb', 16, 'FF8A1E,FFC400', 25.8, -29.4, 50, -29.4, 3.6, 0.9)
    S.add('flags', 'bulb', 16, 'FFC400,FF8A1E', 50, -29.4, 74.2, -29.4, 3.6, 0.9)
    # the idol
    B, BD, BL, DH = 'F2A65A', 'DC8A3E', 'F9C88E', 'C8202A'
    S.shape(G, P().rect(38, -3.2, 24, 3.5)); S.shape(R, P().rect(39, -2.2, 22, 1.2)); S.shape('FF9EC4', P().ell(50, -3.6, 11, 1.5))
    S.shape(DH, P().ell(44.6, -5.4, 5.0, 2.3).ell(55.4, -5.4, 5.0, 2.3)); S.shape(BL, P().ell(40.6, -4.6, 1.4, 1.0).ell(59.4, -4.6, 1.4, 1.0))
    S.shape(B, P().ell(50, -10.6, 6.4, 6.0)); S.shape(BL, P().ell(48.6, -10.2, 3.6, 3.8), 0.6)
    S.shape(B, P().ell(42.9, -12.4, 1.8, 3.4).ell(57.1, -12.4, 1.8, 3.4))
    S.shape(B, P().ell(41.6, -16.4, 1.5, 1.6).ell(58.4, -16.4, 1.5, 1.6)); S.shape('FFFFFF', P().M(57.5, -17).Q(58.4, -19.6, 59.3, -17).Q(58.4, -16.2, 57.5, -17).Z())
    S.shape(BD, P().ell(42.8, -19.4, 3.2, 4.2).ell(57.2, -19.4, 3.2, 4.2)); S.shape(BL, P().ell(43.1, -19.4, 1.9, 2.9).ell(56.9, -19.4, 1.9, 2.9), 0.9)
    S.shape(B, P().ell(50, -19.6, 4.6, 4.4))
    S.shape(B, band(smooth([(50, -18.4), (50.1, -14.5), (49.4, -11.4), (47.4, -9.8), (45.9, -10.6), (46.4, -12.2)], 0.6), 1.25, 1.25)); S.shape(BD, band(smooth([(50, -17.4), (50.1, -14.5), (49.4, -11.4), (47.4, -9.8)], 0.6), 0.14, 0.14), 0.7)
    S.shape('FFFFFF', P().poly([(47.7, -17.4), (46.4, -15.6), (47.9, -16.2)]).poly([(52.3, -17.4), (53.6, -15.6), (52.1, -16.2)]))
    S.shape('3A2414', P().ell(48.2, -20.1, 0.42, 0.3).ell(51.8, -20.1, 0.42, 0.3)); S.shape(R, P().ell(50, -21.8, 0.36, 0.7))
    S.shape(G, P().poly([(46.2, -23), (53.8, -23), (52.8, -26.4), (51.2, -25.2), (50, -28.4), (48.8, -25.2), (47.2, -26.4)])); S.shape(R, P().ell(50, -24.4, 0.6, 0.6)); S.shape(GL, P().rect(46, -23.4, 8, 0.6))
    S.shape(G, P().M(45.6, -8).Q(50, -4.6, 54.4, -8).Q(50, -6.2, 45.6, -8).Z())
    S.add('flames', 7, 30, 70, -1.2, 0.9, 'FFB340')
    S.add('smoke', 33, -2, 14, 4, 'FFFFFF', 0.3); S.add('smoke', 67, -2, 14, 4, 'FFFFFF', 0.3)
    S.add('ground', 'ECBC88', '8A4A32')
    for i in range(7): S.shape(['FF8A1E', 'FFC400', 'FF4FA0'][i % 3], P().ell(50, 10 + i * 0.1, 26 - i * 3.6, 6.4 - i * 0.9), 0.55)
    S.add('fall', 'petal', 26, 'FF8A1E,FFC400,FF4FA0,FFFFFF', 0.95, -62, 40, 5, 0.6, 0.6)
    return S

def christmas():
    S = Scene('christmas', 'Christmas', 14.0); rng = random.Random(43)
    S.add('sky', '34508E', '8FA8D4', 'F4E4EC', 0.64)
    S.add('stars', 30, 0.5)
    S.add('orb', 82, -16, 86, -8, 5, 'FFF3DC', 'FFC8A0', 34, 0.6, 'sun')
    S.shape('C7D6EE', under(smooth([(LEFT, -12), (-30, -18), (-6, -13), (14, -20), (34, -14), (56, -19), (78, -13), (100, -18), (RIGHT, -12)])))
    for i in range(16): pine(S, -8 + i * 8 + rng.random() * 3, -11 - rng.random() * 3, 7 + rng.random() * 3, '7C93B8')
    S.shape('E6EEFA', under(smooth([(LEFT, -5), (-20, -9), (6, -6), (26, -10), (50, -6), (74, -10), (96, -6), (RIGHT, -9)])))
    def house(x, w, h, c, lit_=True):
        yb = interp([(LEFT, -4), (RIGHT, -4)], x)
        S.shape(c, P().rect(x, yb - h, w, h + 4)); S.shape('FFFFFF', P().poly([(x - 1, yb - h), (x + w + 1, yb - h), (x + w / 2, yb - h - w * 0.52)])); S.shape('D6E2F4', P().poly([(x + w / 2, yb - h - w * 0.52), (x + w + 1, yb - h), (x + w * 0.62, yb - h)]), 0.8)
        S.shape('FFD98A', P().rect(x + w * 0.16, yb - h * 0.68, w * 0.24, h * 0.34).rect(x + w * 0.6, yb - h * 0.68, w * 0.24, h * 0.34)); S.shape('6A3A2A', P().rect(x + w * 0.4, yb - h * 0.44, w * 0.2, h * 0.5))
        S.add('lamp', x + w * 0.28, yb - h * 0.5, 4.5, 'FFD98A', 0.5, 0)
        S.shape('8A4A3A', P().rect(x + w * 0.7, yb - h - w * 0.5, 1.3, 3)); S.shape('FFFFFF', P().rect(x + w * 0.7 - 0.2, yb - h - w * 0.5 - 0.4, 1.7, 0.6))
        S.add('smoke', x + w * 0.7 + 0.65, yb - h - w * 0.5 - 0.5, 10, 3.4, 'FFFFFF', 0.3)
    house(4, 11, 6.5, 'B8453A'); house(19, 9, 5.5, '4A7A9A'); house(74, 10, 6, '8A5A3A'); house(87, 11, 6.8, 'B8453A')
    S.shape('E8DCC8', P().rect(62, -17, 6, 13.5)); S.shape('FFFFFF', P().poly([(61.2, -17), (68.8, -17), (65, -27)])); S.shape('FFD98A', P().parch(64, -9, 2, 4.4)); S.line('F2C230', 0.2, P().M(65, -27).L(65, -30).M(64, -29).L(66, -29), 1)
    # the tree
    cx = 44.0
    S.shape('5A3A2A', P().rect(cx - 0.9, -5, 1.8, 3.4))
    for i in range(5):
        w = 9.6 - i * 1.7; y = -4.6 - i * 4.2
        S.shape('1F6A46', P().poly([(cx - w, y), (cx + w, y), (cx, y - 7.4)])); S.shape('2E8A5A', P().poly([(cx - w, y), (cx, y), (cx, y - 7.4)]), 0.6)
        S.shape('FFFFFF', P().M(cx - w, y).Q(cx - w * 0.5, y - 1.4, cx, y - 0.4).Q(cx + w * 0.5, y - 1.4, cx + w, y).Q(cx, y - 2.8, cx - w, y).Z(), 0.9)
        S.add('flags', 'bulb', 5 + (4 - i), 'FF4040,FFD23A,4AA8FF,6AE06A,FF7AD0', cx - w * 0.86, y - 1.2, cx + w * 0.86, y - 1.2, 0.9, 0.55)
    S.shape('FFE27A', star5(cx, -29.6, 2.0)); S.add('lamp', cx, -29.6, 8, 'FFE27A', 0.8, 2)
    S.add('flags', 'bulb', 14, 'FF4040,FFD23A,4AA8FF,6AE06A', 4, -13.6, 30, -12.4, 1.6, 0.5)
    S.add('flags', 'bulb', 14, 'FFD23A,FF4040,6AE06A,4AA8FF', 72, -13, 100, -14, 1.6, 0.5)
    S.add('ground', 'F4F8FF', 'B4C8E8')
    S.add('ridge', 'E2EBFA', 8, 2.4, 0.05, 0.6, 1, 1.0)
    S.add('ridge', 'D0DDF2', 26, 3, 0.04, 2.0, 1, 1.6)
    S.add('fall', 'snow', 70, 'FFFFFF', 0.95, -64, 150, 4.5, 0.42, 0)
    return S

def eid():
    S = Scene('eid', 'Eid', 17.5); rng = random.Random(44)
    S.add('sky', '241650', '9A4A7A', 'FFB266', 0.62)
    S.add('stars', 50, 0.7)
    S.add('lamp', 26, -41, 18, 'FFF3C0', 0.45, 0)
    r = 6.0; cx, cy = 26.0, -41.0; K_ = 0.5523
    S.shape('FFF3C0', P().M(cx, cy - r).C(cx + K_ * r, cy - r, cx + r, cy - K_ * r, cx + r, cy).C(cx + r, cy + K_ * r, cx + K_ * r, cy + r, cx, cy + r).C(cx + r * 0.72, cy + r * 0.56, cx + r * 0.72, cy - r * 0.56, cx, cy - r).Z())
    S.shape('FFF3C0', star5(cx - 1.6, cy, 1.5))
    S.add('clouds', 3, -40, -26, 0.25, 'C0608A', 0.4, 3.4)
    S.shape('4A2462', skyline(rng, LEFT, RIGHT, 2, 6, 3, 6, 0.0, True), 0.8)
    S.add('ground', '9A4E72', '180C2E')
    S.add('reflect', 0.48)
    S.add('ripple', 'FFC27A', 0.55)
    D, M_ = '1C1036', '2E1A4E'
    def minaret(mx, h):
        S.mon(D, P().poly([(mx - 1.5, 0.2), (mx + 1.5, 0.2), (mx + 1.1, -h), (mx - 1.1, -h)])); S.mon(M_, P().rect(mx - 2.0, -h * 0.5, 4, 0.8).rect(mx - 1.9, -h, 3.8, 0.8).rect(mx - 1.0, -h - 3, 2, 3))
        S.mon(D, P().dome(mx, -h - 3, 1.4, 2.8, 0.7)); S.line('F2C230', 0.16, P().M(mx, -h - 5.8).L(mx, -h - 7.6), 1); S.mon('FFB45E', P().parch(mx - 0.4, -h - 0.6, 0.8, 1.8), 0.9)
    minaret(22, 30); minaret(78, 30); minaret(8, 19); minaret(92, 19)
    S.mon(D, P().rect(12, -12, 76, 12.2)); S.mon(M_, P().rect(12, -12.6, 76, 0.7))
    S.mon(D, P().rect(34, -19, 32, 7.2)); S.mon(M_, P().rect(34, -19.6, 32, 0.7)); S.mon(D, P().dome(50, -19.6, 11, 15.5, 0.75)); S.mon(M_, P().dome(54.6, -19.6, 5.2, 13, 0.8), 0.6)
    S.line('F2C230', 0.22, P().M(50, -35.1).L(50, -38.6), 1); S.mon('F2C230', P().ell(50, -38.9, 0.6, 0.6))
    for dx in (20, 30, 70, 80): S.mon(D, P().dome(dx, -12.6, 3.4, 5.2, 0.75))
    ar = P()
    for k in range(9): ar.parch(15 + k * 8.2, 0.2, 4.4, 8.4)
    S.mon('FFB45E', ar, 0.9); S.mon('FFE2A8', P().parch(47.4, 0.2, 5.2, 9.6))
    w2 = P()
    for k in range(6): w2.parch(37 + k * 4.8, -13.4, 2.0, 3.6)
    S.mon('FFB45E', w2, 0.85)
    S.add('lamp', 50, -6, 36, 'FFB45E', 0.3, 0)
    for lx, ly in ((6, -34), (16, -44), (84, -44), (94, -34), (40, -48), (60, -48)):
        S.line('2A1A3A', 0.12, P().M(lx, -70).L(lx, ly - 2.4), 0.8)
        S.shape('E8B83A', P().poly([(lx - 0.9, ly - 2.4), (lx + 0.9, ly - 2.4), (lx + 1.5, ly - 1), (lx + 1.2, ly + 1.8), (lx - 1.2, ly + 1.8), (lx - 1.5, ly - 1)])); S.shape('FFF1B0', P().rect(lx - 0.7, ly - 0.9, 1.4, 2.3))
        S.add('lamp', lx, ly, 6.5, 'FFC24A', 0.6, 2.6)
    for cxp, h in ((1, 12), (98, 13)): palm(S, cxp, 0.4, h, '140A28', (cxp % 2) * 1.6 - 0.8)
    S.add('motes', 10, 'FFD98A', 0.8, 5, 60, 0.3, 0.2)
    S.add('flock', 'bird', 6, '1C1036', -36, -26, 0.9, 24, 14, 1, 4)
    return S

def navratri():
    S = Scene('navratri', 'Navratri Garba', 19.5); rng = random.Random(45)
    S.add('sky', '080C36', '2A1A5C', '7A2A6E', 0.66)
    S.add('stars', 70, 0.85)
    S.add('orb', 84, -44, 78, -48, 4.4, 'F8F4E4', 'BFD0FF', 24, 0.5, 'moon')
    tl = P()
    for i in range(50): tl.ell(LEFT + i * 5.8 + rng.random() * 2, -3.4 - rng.random() * 3.5, 4.2, 3.6)
    S.shape('1A1040', tl)
    S.add('motes', 30, 'FFD98A,FF8AD8,8AE0FF', 0.9, -8, -1, 0.22, 0.0)
    S.add('ground', 'B04A3E', '3A1422')
    for i in range(6): S.shape(['F2C230', 'FF6B35', 'E0409A'][i % 3], P().ell(50, 16, 60 - i * 9, 13 - i * 2), 0.22)
    # the lamp tower in the middle and its strings of lights
    S.shape('7A2E1E', P().rect(42, -1.6, 16, 2.6)); S.shape('F2C230', P().rect(41, -2.2, 18, 0.8))
    for i in range(5):
        w = 5.4 - i * 0.8; y = -2.2 - i * 3.6
        S.shape('C8202A' if i % 2 == 0 else 'F2C230', P().poly([(50 - w, y), (50 + w, y), (50 + w * 0.7, y - 3.6), (50 - w * 0.7, y - 3.6)])); S.shape('FFE27A', P().rect(50 - w * 0.9, y - 0.5, w * 1.8, 0.5))
    S.line('F2C230', 0.3, P().M(50, -20).L(50, -38), 1); S.add('lamp', 50, -21.6, 16, 'FFB340', 0.7, 3); S.add('flames', 1, 49.5, 50.5, -21, 1.6, 'FFB340')
    for (ex, ey) in ((-8, -22), (14, -8), (108, -22), (86, -8), (-10, -40), (110, -40)):
        S.add('flags', 'bulb', 16, 'FFD23A,FF4FA0,4AD0FF,7CFF9A,FF8A1E', 50, -38, ex, ey, 2.2, 0.7)
    def dancer(cx, yb, h, c1, c2, a):
        S.shape(c1, P().poly([(cx - h * 0.46, yb), (cx + h * 0.46, yb), (cx + h * 0.1, yb - h * 0.52), (cx - h * 0.1, yb - h * 0.52)])); S.shape(c2, P().poly([(cx - h * 0.46, yb), (cx + h * 0.46, yb), (cx + h * 0.4, yb - h * 0.08), (cx - h * 0.4, yb - h * 0.08)]))
        S.shape(c2, P().poly([(cx - h * 0.1, yb - h * 0.52), (cx + h * 0.1, yb - h * 0.52), (cx + h * 0.09, yb - h * 0.76), (cx - h * 0.09, yb - h * 0.76)])); S.shape('6A3A2A', P().ell(cx, yb - h * 0.86, h * 0.09, h * 0.1)); S.shape('1A0F1A', P().ell(cx, yb - h * 0.9, h * 0.095, h * 0.07))
        S.line('6A3A2A', h * 0.045, P().M(cx - h * 0.08, yb - h * 0.72).L(cx - h * 0.3, yb - h * (0.86 + 0.1 * a)).M(cx + h * 0.08, yb - h * 0.72).L(cx + h * 0.32, yb - h * (0.9 - 0.1 * a)), 1)
        S.line('F2E6C8', h * 0.03, P().M(cx - h * 0.3, yb - h * (0.86 + 0.1 * a)).L(cx - h * 0.14, yb - h * (1.08 + 0.1 * a)).M(cx + h * 0.32, yb - h * (0.9 - 0.1 * a)).L(cx + h * 0.16, yb - h * (1.12 - 0.1 * a)), 1)
    CC = [('E0409A', 'F2C230'), ('2EC4B6', 'FF6B35'), ('8E44AD', 'F2C230'), ('FF6B35', '2EC4B6'), ('F2C230', 'C8202A'), ('3FA9F5', 'FF4FA0')]
    for i, px in enumerate((8, 22, 34, 66, 78, 92)): dancer(px, 2.4, 9, CC[i][0], CC[i][1], 1 if i % 2 else -1)
    for i, px in enumerate((-2, 15, 30, 46, 62, 76, 93, 106)): dancer(px, 15, 14, CC[(i + 2) % 6][0], CC[(i + 2) % 6][1], -1 if i % 2 else 1)
    return S

def diwali():
    S = Scene('diwali', 'Diwali Night', 21.0); rng = random.Random(46)
    S.add('sky', '070824', '1A1448', '561E52', 0.68)
    S.add('stars', 60, 0.8)
    S.add('fire', 2.7, 3, 'FFC24A,FF4FA0,6FE0FF,B48CFF,7CFF9A', 4, 96, -52, -34, 9)
    S.shape('1A1040', skyline(rng, LEFT, RIGHT, 3, 9, 4, 8, 0.0, True))
    A, B, C = '3A1A48', '4C2458', '2A1238'
    S.shape(A, P().rect(8, -22, 84, 22.3)); S.shape(B, P().rect(8, -22.8, 84, 1).rect(8, -11.6, 84, 0.9))
    S.shape(B, P().rect(36, -30, 28, 8.2)); S.shape(C, P().rect(36, -30.8, 28, 0.9)); S.shape(B, P().dome(50, -30.8, 6, 7.6, 0.8)); S.line('F2C230', 0.2, P().M(50, -38.4).L(50, -41), 1)
    for dx in (12, 88): S.shape(B, P().rect(dx - 3.6, -26, 7.2, 4.2).dome(dx, -26, 3.2, 4.6, 0.8)); S.shape('FFB45E', P().parch(dx - 1, -22.4, 2, 2.8), 0.9)
    up = P(); lo = P()
    for k in range(10): up.parch(11.4 + k * 8.1, -12.6, 4.2, 7.0); lo.parch(11.4 + k * 8.1, 0.2, 4.2, 8.6)
    S.shape('FFB45E', up, 0.9); S.shape('FFC978', lo, 0.9)
    S.shape(C, P().parch(46.6, 0.2, 6.8, 10)); S.shape('FFE2A8', P().parch(47.6, 0.2, 4.8, 8.6))
    S.shape('FFB45E', P().parch(41, -23.4, 2.2, 4).parch(46, -23.4, 2.2, 4).parch(51.8, -23.4, 2.2, 4).parch(56.8, -23.4, 2.2, 4), 0.9)
    S.add('lamp', 50, -10, 44, 'FF9A2E', 0.3, 1.2)
    S.add('flames', 22, 8, 92, -23.4, 0.62, 'FFB340')
    S.add('flames', 22, 8, 92, -12.2, 0.62, 'FFB340')
    S.add('flames', 8, 36, 64, -31.4, 0.6, 'FFB340')
    S.add('flags', 'bulb', 18, 'FFD23A,FF4FA0,4AD0FF,7CFF9A', -4, -30, 36, -30.6, 4, 0.6)
    S.add('flags', 'bulb', 18, 'FF4FA0,FFD23A,7CFF9A,4AD0FF', 64, -30.6, 104, -30, 4, 0.6)
    S.add('ground', '6A2A4A', '14081E')
    rc = ['FF4FA0', 'FFC400', '2ECC71', '3FA9F5', 'FFFFFF', 'FF6B35']
    for i in range(6): S.shape(rc[i], P().ell(50, 22, 24 - i * 3.9, 8.4 - i * 1.36), 0.85)
    pt = P()
    for i in range(12): a = i * 0.5236; pt.ell(50 + math.cos(a) * 18, 22 + math.sin(a) * 6.3, 2.4, 0.9)
    S.shape('FFE27A', pt, 0.9)
    S.add('flames', 9, 22, 78, 33.5, 1.3, 'FFB340')
    S.add('flames', 2, 18, 22, 22, 1.3, 'FFB340'); S.add('flames', 2, 78, 82, 22, 1.3, 'FFB340'); S.add('flames', 6, 30, 70, 11.6, 1.0, 'FFB340')
    S.add('fire', 3.4, 2, 'FFE27A,FF8A1E,FFFFFF', 10, 90, -46, -36, 6)
    return S

def new_year():
    S = Scene('newyear', 'New Year', 23.0); rng = random.Random(47)
    S.add('sky', '03051A', '0A1240', '32205E', 0.68)
    S.add('stars', 90, 0.9)
    S.add('fire', 2.3, 4, 'FFD23A,FF4FA0,6FE0FF,B48CFF,7CFF9A,FFFFFF', 4, 96, -54, -26, 12)
    S.add('fire', 3.1, 2, 'FFE27A,FF6B35,FFFFFF', 15, 85, -44, -24, 8)
    S.mon('0E1436', skyline(rng, LEFT, RIGHT, 5, 15, 3.4, 6.5, 0.18))
    r2 = random.Random(9)
    for i in range(22):
        bx = -18 + i * 6.3 + r2.random() * 2; bw = 4 + r2.random() * 3; bh = 8 + r2.random() ** 1.5 * 22
        S.mon(['141C48', '10173C', '1A2452'][i % 3], P().rect(bx, -bh, bw, bh + 0.3))
        S.mon(['FFD98A', '8FD0FF', 'FFD98A'][i % 3], lit(r2, bx + 0.5, -bh + 1, bw - 1, bh - 2, max(2, int(bw / 1.3)), int(bh / 1.4), 0.4, 0.5, 0.4), 0.75)
        if bh > 22: S.line('A9C8FF', 0.18, P().M(bx + bw / 2, -bh).L(bx + bw / 2, -bh - 4), 1); S.add('lamp', bx + bw / 2, -bh - 4, 2.6, 'FF4A4A', 0.9, 3)
    S.add('ground', '121E58', '02040F')
    S.add('reflect', 0.55)
    S.add('ripple', 'A9BCFF', 0.5)
    S.mon('0A0E26', P().rect(LEFT, -4.2, RIGHT - LEFT, 1.2))
    br = P()
    for k in range(-5, 13): br.rect(k * 16.0 - 1, -4.2, 2, 4.5)
    S.mon('0A0E26', br)
    S.add('flags', 'bulb', 36, 'FFD23A,FF4FA0,4AD0FF,7CFF9A', -6, -6.4, 106, -6.4, 1.6, 0.55)
    S.add('motes', 14, 'FFD98A,FF8AD8,8AE0FF', 0.8, 6, 70, 0.3, 0.2)
    return S

PACK_C = [holi(), ganesh(), christmas(), eid(), navratri(), diwali(), new_year()]

# ================================================================= PACK D — Calm Corners
def zen():
    S = Scene('zen', 'Zen Garden', 6.0); rng = random.Random(51)
    S.add('sky', 'AFC2E8', 'F4D8CE', 'FFF3E0', 0.6)
    S.add('orb', 70, -30, 74, -40, 5, 'FFF8E0', 'FFD9A0', 34, 0.7, 'sun')
    S.add('ridge', 'C9D2E8', -20, 6, 0.045, 0.6, 1, 0.3)
    S.add('ridge', 'A9BCC8', -14, 4, 0.07, 2.2, 1, 0.5)
    S.add('mist', 'FFFFFF', 0.5, -11, 5, 0.06)
    bm = P()
    for i in range(70): bm.rect(LEFT + i * 4.0 + rng.random(), -18 - rng.random() * 8, 0.7, 30)
    S.shape('7FA878', bm, 0.55)
    S.shape('B89A6A', P().rect(LEFT, -7, RIGHT - LEFT, 7.3)); S.shape('8A6E46', P().rect(LEFT, -7.4, RIGHT - LEFT, 0.7).rect(LEFT, -3.6, RIGHT - LEFT, 0.4))
    fn = P()
    for i in range(140): fn.rect(LEFT + i * 2.0, -7, 0.22, 7)
    S.shape('8A6E46', fn, 0.6)
    # maple, pruned pine, stone lantern
    S.line('4A3228', 1.0, P().M(14, 0.3).Q(15.5, -8, 12, -13).M(13.6, -8).Q(18, -11, 21, -14), 1)
    S.shape('D8452E', blob(rng, 11, -17, 8, 5, 12)); S.shape('F26A3E', blob(rng, 19, -17.5, 6, 4, 9), 0.95); S.shape('B8301F', blob(rng, 14, -14, 5, 2.4, 6), 0.8)
    S.line('4A3228', 0.9, P().M(86, 0.3).Q(84, -6, 87, -11).Q(89, -15, 86, -19), 1)
    for (ex, ey, rx) in ((82, -11, 5), (90, -14.5, 4.4), (85, -20, 4.8)): S.shape('2F6A4A', P().ell(ex, ey, rx, 1.6).ell(ex - rx * 0.3, ey - 0.9, rx * 0.6, 1.2)); S.shape('4A8A62', P().ell(ex - rx * 0.2, ey - 1.1, rx * 0.5, 0.7), 0.8)
    G1, G2 = '8A8E96', '6A6E78'
    S.shape(G1, P().rect(63.2, -1, 3.6, 1.3).rect(64.3, -5, 1.4, 4).rect(63, -8.6, 4, 3).poly([(61.6, -8.6), (68.4, -8.6), (65, -11.4)]).ell(65, -11.8, 0.6, 0.55)); S.shape('FFE9A0', P().rect(64.2, -7.8, 1.6, 1.6), 0.9); S.shape(G2, P().rect(66, -8.6, 1, 3), 0.6)
    S.add('lamp', 65, -7, 5, 'FFE9A0', 0.45, 1.5)
    S.add('ground', 'EFE6D2', 'C9BA9C')
    for k in range(22):
        y = 3 + k * (2.2 + k * 0.42)
        S.line('B7A686', 0.2 + k * 0.02, P().poly([(x, y + 0.5 * math.sin(x * 0.12 + k * 0.4)) for x in range(LEFT, RIGHT + 1, 7)]).s()[:-1], 0.6)
    for (rx_, ry_, w, h) in ((30, 22, 9, 5), (70, 44, 13, 7), (22, 76, 11, 6)):
        for q in range(4, 0, -1): S.shape('EFE6D2' if q % 2 else 'B7A686', P().ell(rx_, ry_ + h * 0.35, w * (0.75 + q * 0.3), h * (0.5 + q * 0.2)), 1 if q % 2 else 0.55)
        S.shape('5E626C', P().M(rx_ - w / 2, ry_ + h * 0.4).Q(rx_ - w * 0.4, ry_ - h * 0.7, rx_ - w * 0.05, ry_ - h * 0.6).Q(rx_ + w * 0.42, ry_ - h * 0.5, rx_ + w / 2, ry_ + h * 0.4).Z())
        S.shape('7C808A', P().M(rx_ - w * 0.4, ry_ + h * 0.1).Q(rx_ - w * 0.3, ry_ - h * 0.55, rx_ - w * 0.05, ry_ - h * 0.5).Q(rx_ - w * 0.1, ry_ - h * 0.1, rx_ - w * 0.4, ry_ + h * 0.1).Z(), 0.9); S.shape('6FA060', P().ell(rx_ + w * 0.2, ry_ + h * 0.3, w * 0.22, h * 0.12), 0.9)
    S.add('fall', 'petal', 9, 'D8452E,F26A3E', 0.95, -30, 100, 3.5, 0.7, 1)
    S.add('flock', 'bird', 4, '5A6078', -40, -30, 0.9, 27, 15, 1, 3)
    return S

def chai():
    S = Scene('chai', 'Chai and Rain', 12.0); rng = random.Random(52)
    S.add('sky', '5E6E84', '94A2B2', 'CAD2DA', 0.62)
    S.add('clouds', 5, -50, -36, 0.5, '4C5868', 0.6, 5.0)
    S.add('ridge', '8494A0', -16, 5, 0.05, 0.6, 1, 0.3)
    S.add('ridge', '6C8088', -9, 4, 0.07, 2.2, 1, 0.5)
    for i in range(14):
        x = -8 + i * 8.4 + rng.random() * 3; h = 7 + rng.random() * 6
        S.shape('4A6A5A', blob(rng, x, -h, 4.4, 3.4, 7)); S.line('3A4A44', 0.5, P().M(x, 0.3).L(x, -h + 1), 1)
    S.add('mist', 'E6ECF0', 0.45, -5, 6, 0.08)
    S.add('fall', 'rain', 90, 'E3F0FA', 0.6, -66, 1, 70, 3.2, -1)
    S.add('flash', 19, 'DDE6FF', 0.5)
    WD, WL = '4A2E1E', '6A4630'
    S.shape(WD, P().rect(LEFT, -2.2, RIGHT - LEFT, 2.6).rect(48.6, -70, 2.8, 70).rect(LEFT, -30, RIGHT - LEFT, 1.6)); S.shape(WL, P().rect(LEFT, -2.2, RIGHT - LEFT, 0.6).rect(48.6, -70, 0.7, 68), 0.9)
    for sx, dr in ((0, 1), (100, -1)):
        S.shape('C8553A', P().M(sx - dr * 30, -70).L(sx + dr * 15, -70).Q(sx + dr * 9, -30, sx + dr * 3, -4).L(sx - dr * 30, -2).Z())
        S.shape('A8402A', P().M(sx + dr * 5, -70).Q(sx + dr * 3, -34, sx - dr * 1, -4).L(sx - dr * 4, -3.6).Q(sx - dr * 2, -36, sx - dr * 1, -70).Z(), 0.7)
    S.add('ground', 'B88052', '5A3A22')
    for k in range(7): S.shape('8E5E38', P().rect(LEFT, 10 + k * (9 + k * 2.4), RIGHT - LEFT, 0.5), 0.5)
    # potted plant on the sill
    S.shape('B8553A', P().poly([(15, -2.2), (23, -2.2), (21.8, 3.2), (16.2, 3.2)])); S.shape('8E3E28', P().rect(14.6, -3, 8.8, 1.1))
    for (lx, ly, a) in ((16, -10, -0.4), (19, -13, 0), (22, -10, 0.4), (14.5, -6.6, -0.9), (23.5, -6.6, 0.9)):
        S.shape('3F8A52', P().M(19, -3).Q(19 + a * 6, -7, lx, ly).Q(19 + a * 2, -6, 19, -3).Z()); S.shape('5FAE6A', P().ell(lx, ly, 1.4, 2.0), 0.9)
    # the glass of chai, steam, kettle and a plate
    S.shape('2A1A10', P().ell(59, 13.6, 9.6, 2.2), 0.25)
    S.shape('E9E2D6', P().ell(58, 12.4, 8.4, 2.0)); S.shape('CFC6B6', P().ell(58, 12.9, 6.2, 1.3))
    S.shape('C6813A', P().poly([(53.6, -1.6), (62.4, -1.6), (61.2, 12.4), (54.8, 12.4)])); S.shape('E8A860', P().ell(58, -1.6, 4.4, 1.1)); S.shape('FFFFFF', P().poly([(53.6, -1.6), (55, -1.6), (55.6, 12.4), (54.8, 12.4)]), 0.35); S.shape('FFFFFF', P().poly([(53.2, -3.4), (62.8, -3.4), (62.4, -1.6), (53.6, -1.6)]), 0.3)
    S.add('smoke', 58, -3, 20, 6, 'FFFFFF', 0.34)
    S.shape('2A1A10', P().ell(83, 13.8, 11, 2.2), 0.25)
    S.shape('A9B0B8', P().M(74, 12.6).Q(72, 2, 78, -1.6).L(88, -1.6).Q(94, 2, 92, 12.6).Z()); S.shape('D2D8DE', P().M(75.6, 11).Q(74.4, 3, 79, -0.4).L(81, -0.4).Q(77, 4, 78, 11).Z(), 0.8); S.shape('8A9098', P().rect(79, -3.2, 8, 1.7).ell(83, -4.2, 1.2, 1.0))
    S.line('8A9098', 1.2, P().M(92, 3).Q(98, 1, 97.6, -3.4), 1); S.line('3A2A22', 1.0, P().M(76, -1).Q(83, -12, 90, -1), 1)
    S.add('smoke', 97.6, -4, 12, 4, 'FFFFFF', 0.25)
    S.shape('2A1A10', P().ell(30, 22.8, 12, 2.4), 0.22); S.shape('F4F1E6', P().ell(30, 21, 11, 3.0)); S.shape('DCD6C6', P().ell(30, 21.6, 8, 1.9))
    for (bx, by) in ((25.5, 20.2), (30.5, 19.2), (34.6, 20.8), (28.6, 21.6)): S.shape('D89A4A', P().ell(bx, by, 2.4, 1.2)); S.shape('B87A2E', P().ell(bx + 0.3, by + 0.3, 1.5, 0.6), 0.7)
    return S

def study():
    S = Scene('study', 'Study Desk', 17.0); rng = random.Random(53)
    S.add('sky', '2E2440', '4C3850', '7A5258', 0.7)
    # the window with the evening outside
    S.shape('F08A5D', P().rect(8, -46, 26, 34)); S.shape('6A4A9A', P().rect(8, -46, 26, 12), 0.85); S.shape('B8608A', P().rect(8, -34, 26, 8), 0.6); S.shape('3A2A50', P().rect(8, -17, 4, 5).rect(12.4, -20, 3, 8).rect(16, -16, 4, 4).rect(21.8, -22, 3.4, 10).rect(25.6, -18, 4, 6).rect(30, -15.4, 4, 3.4))
    S.shape('2A1A2A', P().rect(6.6, -47.4, 28.8, 1.6).rect(6.6, -12.4, 28.8, 1.8).rect(6.6, -47.4, 1.6, 36.6).rect(33.8, -47.4, 1.6, 36.6).rect(20.3, -46, 1.4, 34).rect(8, -30, 26, 1.2))
    # bookshelf
    S.shape('3A2418', P().rect(58, -50, 48, 50.3)); S.shape('24160E', P().rect(60, -48, 44, 46))
    cols = ['B8453A', '3F7FA8', 'D8A84A', '4F8A5A', '8A5A9A', 'E8DCC8', 'C86A3A', '2E5A7A']
    for r_, yb in enumerate((-36.6, -23.6, -10.6)):
        S.shape('3A2418', P().rect(60, yb, 44, 1.4)); x = 61.0
        while x < 102:
            w = 1.2 + rng.random() * 1.6; h = 7 + rng.random() * 3.6
            if rng.random() < 0.9: S.shape(cols[int(rng.random() * 8)], P().rect(x, yb - h, w, h)); S.shape('FFFFFF', P().rect(x + w * 0.25, yb - h * 0.8, w * 0.5, 0.4), 0.35)
            x += w + 0.25
    S.shape('4F8A5A', blob(rng, 96, -53, 4, 2.6, 7)); S.shape('B8553A', P().poly([(93.6, -52), (98.4, -52), (97.6, -50), (94.4, -50)]))
    # lamp
    S.add('lamp', 44, -10, 34, 'FFD98A', 0.5, 0)
    S.line('C9A44A', 0.7, P().M(52, 0.4).L(52, -16).L(44, -24), 1); S.shape('C9A44A', P().ell(52, 0.3, 4, 0.9).ell(52, -16, 0.9, 0.9))
    S.shape('2E6A5A', P().poly([(40.4, -26.6), (47.2, -22.2), (44.4, -16.4), (35.6, -22)])); S.shape('FFF1B8', P().poly([(44.4, -16.4), (35.6, -22), (36.4, -21), (44, -16)]))
    S.shape('FFE9A0', P().poly([(44.2, -16.6), (35.8, -21.8), (22, 2), (58, 2)]), 0.13)
    S.add('motes', 10, 'FFE9A0', 0.6, -16, -2, 0.16, 0.3)
    S.add('ground', 'B07244', '4A2A1A')
    for k in range(6): S.shape('8A5632', P().rect(LEFT, 12 + k * (10 + k * 2.6), RIGHT - LEFT, 0.5), 0.45)
    S.shape('FFE9A0', P().ell(40, 12, 30, 9), 0.16)
    # open book, stack, mug, pencil
    S.shape('2A1A10', P().ell(39, 15.4, 19, 2.6), 0.2)
    S.shape('F6F1E6', P().poly([(21, 7), (38.6, 5), (38.6, 14.6), (20, 15.6)])); S.shape('ECE4D2', P().poly([(38.6, 5), (56, 7), (57.4, 15.6), (38.6, 14.6)])); S.shape('8A5A3A', P().poly([(20, 15.6), (38.6, 14.6), (57.4, 15.6), (57.4, 16.6), (38.6, 15.6), (20, 16.6)]))
    ln = P()
    for k in range(5): ln.M(23, 8.4 + k * 1.4).L(36.6, 7.2 + k * 1.4).M(40.6, 7.2 + k * 1.4).L(54.4, 8.4 + k * 1.4)
    S.line('A89A86', 0.18, ln, 0.8)
    for k, (c, w) in enumerate((('3F7FA8', 20), ('B8453A', 17), ('D8A84A', 18))): S.shape(c, P().rect(70 - w / 2 + k, 12 - k * 3.2, w, 3.0)); S.shape('F6F1E6', P().rect(70 - w / 2 + k + 0.6, 12.6 - k * 3.2, w - 1.2, 1.8))
    S.shape('2A1A10', P().ell(12, 14.6, 6.4, 1.5), 0.22); S.shape('E8E2D6', P().poly([(7.4, 3), (16.6, 3), (15.8, 14), (8.2, 14)])); S.shape('6A3E22', P().ell(12, 3, 4.6, 1.2)); S.line('E8E2D6', 1.1, P().M(16.4, 5.4).Q(20.6, 6.4, 19.6, 10).Q(18.8, 12, 16, 11.6), 1)
    S.add('smoke', 12, 2.4, 16, 5, 'FFFFFF', 0.3)
    S.shape('F2C230', P().poly([(60, 21), (78, 24), (77.8, 25), (59.8, 22)])); S.shape('3A2A22', P().poly([(78, 24), (80, 24.8), (77.8, 25)]))
    return S

def rooftop():
    S = Scene('rooftop', 'Rooftop at Night', 20.0); rng = random.Random(54)
    S.add('sky', '060A26', '14205A', '603A7C', 0.68)
    S.add('stars', 90, 0.9)
    S.add('shoot', 47)
    S.add('orb', 80, -42, 74, -48, 4.6, 'F8F4E4', 'BFD0FF', 26, 0.5, 'moon')
    S.shape('141A44', skyline(rng, LEFT, RIGHT, 6, 16, 3, 6, 0.2), 0.9)
    r2 = random.Random(11)
    for i in range(24):
        bx = -22 + i * 6.2 + r2.random() * 2; bw = 4 + r2.random() * 3.4; bh = 8 + r2.random() ** 1.4 * 24
        S.shape(['161E4C', '111840', '1C2656'][i % 3], P().rect(bx, -bh, bw, bh + 0.3))
        S.shape(['FFD98A', '8FD0FF', 'FFC27A'][i % 3], lit(r2, bx + 0.5, -bh + 1, bw - 1, bh - 2, max(2, int(bw / 1.3)), int(bh / 1.4), 0.42, 0.5, 0.4), 0.8)
        if bh > 24: S.line('A9C8FF', 0.18, P().M(bx + bw / 2, -bh).L(bx + bw / 2, -bh - 4), 1); S.add('lamp', bx + bw / 2, -bh - 4, 2.6, 'FF4A4A', 0.9, 3)
    S.add('lamp', 50, -2, 60, 'FF9A5E', 0.16, 0)
    S.shape('0A0C1E', P().rect(LEFT, -8.4, RIGHT - LEFT, 0.8).rect(LEFT, -1.4, RIGHT - LEFT, 1.8))
    rl = P()
    for i in range(48): rl.rect(LEFT + i * 6.0, -8.4, 0.6, 8)
    S.shape('0A0C1E', rl); S.shape('0A0C1E', P().rect(LEFT, -4.8, RIGHT - LEFT, 0.3), 0.8)
    S.add('flags', 'bulb', 20, 'FFD98A,FFE9B8', -8, -34, 50, -30, 6, 0.75)
    S.add('flags', 'bulb', 20, 'FFE9B8,FFD98A', 50, -30, 108, -35, 6, 0.75)
    S.add('ground', '2C2C44', '0A0A16')
    for k in range(8): S.shape('3C3C58', P().rect(LEFT, 8 + k * (7 + k * 2.2), RIGHT - LEFT, 0.35), 0.6)
    # table with a laptop, a chair and plants
    S.shape('000000', P().ell(52, 24.4, 26, 3), 0.3)
    S.shape('6A4630', P().poly([(26, 9), (78, 9), (82, 13), (22, 13)])); S.shape('4A2E1E', P().rect(22, 13, 60, 1.6).rect(26, 14.6, 2.2, 10).rect(75.8, 14.6, 2.2, 10))
    S.add('lamp', 52, 2, 20, '8FC8FF', 0.4, 0)
    S.shape('C9D2E0', P().poly([(42, -3.6), (62, -3.6), (62.6, 9), (41.4, 9)])); S.shape('8FC8FF', P().poly([(43.2, -2.4), (60.8, -2.4), (61.2, 7.8), (42.8, 7.8)])); S.shape('E6F2FF', P().rect(45, -0.6, 9, 0.8).rect(45, 1.2, 13, 0.8).rect(45, 3, 7, 0.8).rect(45, 4.8, 11, 0.8), 0.8)
    S.shape('AEB8C8', P().poly([(40.4, 9), (63.6, 9), (65.6, 12), (38.4, 12)]))
    S.shape('E8E2D6', P().poly([(69, 5), (74.4, 5), (73.8, 10.6), (69.6, 10.6)])); S.add('smoke', 71.7, 4.6, 11, 4, 'FFFFFF', 0.28)
    for (px, sc) in ((6, 1.0), (93, 1.2)):
        S.shape('8E5A3E', P().poly([(px - 4 * sc, 4), (px + 4 * sc, 4), (px + 3 * sc, 13 * sc), (px - 3 * sc, 13 * sc)])); S.shape('2F6A4A', blob(rng, px, -3 * sc, 6 * sc, 6 * sc, 9)); S.shape('4A8A62', blob(rng, px - sc, -5 * sc, 3.6 * sc, 3.4 * sc, 6), 0.9)
    S.add('motes', 8, 'FFE9B8', 0.6, -20, -4, 0.2, 0.3)
    return S

PACK_D = [zen(), chai(), study(), rooftop()]

# ================================================================= PACK E — Living Nature
def cappadocia():
    S = Scene('cappadocia', 'Balloons over Cappadocia', 5.0); rng = random.Random(61)
    S.add('sky', '46388A', 'F08A9A', 'FFDCA6', 0.6)
    S.add('stars', 18, 0.35)
    S.add('orb', 30, -6, 36, -18, 6.5, 'FFF3C8', 'FF9A4A', 44, 0.9, 'sun')
    S.add('clouds', 3, -46, -34, 0.25, 'FFC0B0', 0.45, 3.2)
    S.add('ridge', 'D9A6B0', -12, 4, 0.05, 0.8, 1, 0.3)
    S.shape('E2B49C', under(smooth([(LEFT, -6), (-20, -9), (0, -7), (20, -10), (40, -7), (60, -9), (80, -6), (104, -10), (RIGHT, -7)])))
    def chimney(cx, h, w):
        S.shape('D9A68A', P().M(cx - w, 0.4).Q(cx - w * 0.7, -h * 0.6, cx - w * 0.2, -h).L(cx + w * 0.2, -h).Q(cx + w * 0.7, -h * 0.6, cx + w, 0.4).Z())
        S.shape('B8826A', P().M(cx + w * 0.1, -h).L(cx + w * 0.2, -h).Q(cx + w * 0.7, -h * 0.6, cx + w, 0.4).L(cx + w * 0.5, 0.4).Q(cx + w * 0.5, -h * 0.5, cx + w * 0.1, -h).Z(), 0.8)
        S.shape('8A5E4E', P().poly([(cx - w * 0.5, -h), (cx + w * 0.5, -h), (cx + w * 0.2, -h - w * 0.9), (cx - w * 0.2, -h - w * 0.9)])); S.shape('4A2E2A', P().arch(cx - 0.5, -h * 0.34, 1, 1.6).rect(cx - 0.4, -h * 0.66, 0.8, 0.9), 0.8)
    for cx, h, w in ((6, 13, 3.4), (16, 9, 2.8), (27, 15, 3.6), (70, 12, 3.2), (80, 16, 3.8), (92, 10, 3)): chimney(cx, h, w)
    S.add('mist', 'FFE6D6', 0.4, -3, 5, 0.06)
    def balloon(cx, cy, r, c1, c2, ph):
        def env(k): return P().M(cx - r * k, cy).C(cx - r * k, cy - 1.32 * r, cx + r * k, cy - 1.32 * r, cx + r * k, cy).C(cx + r * k, cy + 0.8 * r, cx + 0.25 * r * k, cy + 1.2 * r, cx + 0.2 * r * min(1, k * 1.6), cy + 1.5 * r).L(cx - 0.2 * r * min(1, k * 1.6), cy + 1.5 * r).C(cx - 0.25 * r * k, cy + 1.2 * r, cx - r * k, cy + 0.8 * r, cx - r * k, cy).Z().s()
        S.add('drift', c1, 1, 0, 1.3, ph, env(1)); S.add('drift', c2, 1, 0, 1.3, ph, env(0.62)); S.add('drift', c1, 1, 0, 1.3, ph, env(0.24))
        S.add('drift', '4A2E2A', 1, 0, 1.3, ph, P().rect(cx - 0.2 * r, cy + 1.75 * r, 0.4 * r, 0.3 * r).s())
    balloon(50, -34, 6.4, 'E0403A', 'FFD23A', 0.1); balloon(22, -40, 4.2, '3F7FD0', 'FFFFFF', 0.45); balloon(78, -42, 4.6, 'FF8A1E', 'FFF1C0', 0.7)
    balloon(64, -22, 2.6, '8E44AD', 'FFC0E0', 0.3); balloon(10, -24, 2.2, '2E9E5A', 'FFF1C0', 0.85); balloon(92, -26, 2.8, 'E0409A', 'FFE27A', 0.55); balloon(38, -20, 1.8, 'FFD23A', 'E0403A', 0.95)
    S.add('ground', 'D29A80', '4A2A4A')
    S.add('ridge', 'B8806C', 8, 3, 0.05, 0.5, 0.9, 1.0)
    S.add('ridge', '8E5A58', 24, 4, 0.04, 2.0, 0.9, 1.6)
    S.add('flock', 'bird', 5, '5A3A5A', -30, -20, 0.8, 25, 14, 1, 2)
    return S

def sunflowers():
    S = Scene('sunflowers', 'Sunflower Field', 9.0); rng = random.Random(62)
    S.add('sky', '3A94EC', '9AD0F8', 'ECF7FF', 0.6)
    S.add('orb', 74, -42, 80, -48, 5, 'FFFDE8', 'FFF3B8', 30, 0.7, 'sun')
    S.add('clouds', 4, -46, -28, 0.3, 'FFFFFF', 0.9, 3.6)
    S.add('ridge', '9CC8A0', -10, 4, 0.04, 0.8, 1, 0.3)
    tl = P()
    for i in range(56): tl.ell(LEFT + i * 5.2 + rng.random() * 2, -3.6 - rng.random() * 2.6, 3.8, 3.2)
    S.shape('4F9658', tl)
    S.shape('B8453A', P().rect(72, -11, 13, 8)); S.shape('8E2E26', P().poly([(71, -11), (86, -11), (82, -15), (75, -15)])); S.shape('FFFFFF', P().rect(77, -8, 3, 5).rect(73.4, -9.2, 2, 2).rect(82.4, -9.2, 2, 2), 0.9); S.shape('C9D2DC', P().rect(88, -16, 3.6, 13).M(88, -16).Q(89.8, -19, 91.6, -16).Z())
    S.shape('F2C21E', P().rect(LEFT, -3.2, RIGHT - LEFT, 3.6)); S.shape('E0A010', P().rect(LEFT, -1.6, RIGHT - LEFT, 2), 0.7)
    S.add('ground', '6FB03A', '2A661C')
    for row, (y, r, step, np_) in enumerate(((2.5, 1.2, 4.6, 0), (9, 2.0, 7.4, 9), (20, 3.1, 11, 12), (37, 4.4, 16, 13))):
        x = -30 + (row % 2) * step * 0.5; pet = P(); mid = P(); hi = P(); stem = P(); leaf = P()
        while x < 130:
            cx = x + rng.random() * step * 0.2; cy = y + rng.random() * r; x += step
            def gon(q, x_, y_, rx, ry, n=8): q.poly([(x_ + math.cos(k * 6.2832 / n) * rx, y_ + math.sin(k * 6.2832 / n) * ry) for k in range(n)])
            if np_:
                stem.M(cx, cy).L(cx + r * 0.1, cy + r * 3.4)
                leaf.poly([(cx - r * 1.8, cy + r * 2.0), (cx - r * 0.9, cy + r * 1.64), (cx, cy + r * 2.0), (cx - r * 0.9, cy + r * 2.36)]).poly([(cx + r * 0.1, cy + r * 2.5), (cx + r * 1.0, cy + r * 2.14), (cx + r * 1.9, cy + r * 2.5), (cx + r * 1.0, cy + r * 2.86)])
            if np_ == 0: gon(pet, cx, cy, r * 1.15, r * 1.15)
            else:
                a0 = rng.random(); pet.poly([(cx + math.cos(a0 + k * 3.1416 / np_) * r * (1.3 if k % 2 == 0 else 0.86), cy + math.sin(a0 + k * 3.1416 / np_) * r * (1.3 if k % 2 == 0 else 0.86)) for k in range(np_ * 2)])
            gon(mid, cx, cy, r * 0.55, r * 0.55, 8 if np_ else 5)
            if np_ > 10: gon(hi, cx - r * 0.12, cy - r * 0.12, r * 0.28, r * 0.28, 6)
        S.line('3F7A2A', r * 0.22, stem, 1); S.shape('4F9A34', leaf); S.shape('FFC81E', pet); S.shape('5A3A1A', mid)
        if np_ > 10: S.shape('7A5228', hi, 0.8)
    for k in range(8): S.shape('86C24A', P().rect(LEFT, 58 + k * (8 + k * 1.6), RIGHT - LEFT, 0.6), 0.35)
    S.add('motes', 8, 'FFFFFF,FFE27A', 0.9, 2, 60, 0.3, 0.6)
    S.add('flock', 'bird', 5, '3A5A7A', -36, -26, 0.9, 21, 13, -1, 5)
    return S

def koi_pond():
    S = Scene('koipond', 'Koi Pond', 13.0); rng = random.Random(63)
    S.add('sky', 'A9D6EE', 'D8F0E6', 'F6F8E0', 0.6)
    S.add('orb', 26, -44, 34, -48, 4.6, 'FFFDE8', 'FFF3B8', 28, 0.6, 'sun')
    bm = P()
    for i in range(80): bm.rect(LEFT + i * 3.5 + rng.random(), -30 - rng.random() * 14, 0.8, 46)
    S.mon('6FA86A', bm, 0.7)
    lv = P()
    for i in range(90): lv.ell(LEFT + rng.random() * (RIGHT - LEFT), -22 - rng.random() * 22, 2.6, 0.7)
    S.mon('8CC47E', lv, 0.8)
    S.mon('3F7F4A', blob(rng, 10, -4, 14, 5, 12)); S.mon('2F6A3E', blob(rng, 92, -4, 12, 5, 12)); S.mon('4F9658', blob(rng, 50, -2.4, 30, 2.6, 16))
    S.add('ground', '45A09C', '0E4858')
    S.add('reflect', 0.36)
    S.add('ripple', 'FFFFFF', 0.3)
    R, DR = 'C8323A', '8E1F2A'
    S.line(R, 1.6, P().M(18, 0.2).Q(50, -17, 82, 0.2), 1); S.line(DR, 0.5, P().M(18, 1.0).Q(50, -16, 82, 1.0), 1); S.line(R, 0.5, P().M(18, -5.4).Q(50, -22.6, 82, -5.4), 1)
    po = P()
    for i in range(9): s = i / 8.0; x = 18 + 64 * s; y = 0.2 - 8.6 * 4 * s * (1 - s); po.rect(x - 0.35, y - 6.2, 0.7, 6.2)
    S.mon(R, po)
    G1 = '8A8E96'
    S.mon(G1, P().rect(89.2, -1, 3.6, 1.3).rect(90.3, -5, 1.4, 4).rect(89, -8.6, 4, 3).poly([(87.6, -8.6), (94.4, -8.6), (91, -11.4)])); S.mon('FFE9A0', P().rect(90.2, -7.8, 1.6, 1.6), 0.9)
    S.mon('5E626C', P().M(2, 0.4).Q(4, -5, 9, -4).Q(14, -3, 15, 0.4).Z()); S.mon('7C808A', P().M(84, 0.4).Q(85, -2.6, 88, -2.4).Q(90, -2, 90.6, 0.4).Z())
    S.add('koi', 10, 'fish', 'FF6B2A,FFFFFF,F2C230,E03A2A,FF8A4A', 12, 125, 2.0, 3.2)
    for i in range(11):
        px = rng.random() * 110 - 5; py = 8 + rng.random() ** 1.3 * 110; r = 3 + rng.random() * 3 + py * 0.02
        S.shape('3F9A5A', P().M(px, py).L(px + r, py - r * 0.1).C(px + r, py + r * 0.4, px - r, py + r * 0.4, px - r, py).C(px - r, py - r * 0.4, px + r * 0.5, py - r * 0.42, px + r * 0.8, py - r * 0.24).Z(), 0.95); S.shape('5FB870', P().ell(px - r * 0.3, py - r * 0.05, r * 0.4, r * 0.14), 0.7)
        if i % 3 == 0:
            fl = P()
            for k in range(5): a = -2.6 + k * 0.52; fl.ell(px + math.cos(a) * r * 0.3, py - r * 0.2 + math.sin(a) * r * 0.22, r * 0.2, r * 0.3)
            S.shape('FF9EC4', fl); S.shape('FFE27A', P().ell(px, py - r * 0.2, r * 0.1, r * 0.08))
    S.add('fall', 'petal', 8, '8CC47E,C8E6A0', 0.9, -40, 60, 3, 0.6, 0.6)
    S.add('motes', 6, 'FFFFFF', 0.6, 4, 80, 0.3, 0.2)
    return S

def monsoon():
    S = Scene('monsoon', 'Monsoon', 17.0); rng = random.Random(64)
    S.add('sky', '242E3E', '48566A', '7E8E98', 0.64)
    S.add('clouds', 6, -52, -34, 0.6, '222A38', 0.75, 5.4)
    S.add('clouds', 4, -40, -26, 0.4, '3A4658', 0.6, 4.6)
    S.add('ridge', '5E7480', -20, 6, 0.045, 0.6, 1, 0.3)
    S.add('ridge', '466A62', -12, 5, 0.07, 2.2, 1, 0.5)
    S.add('mist', 'C9D6DC', 0.4, -10, 5, 0.1)
    S.add('ridge', '2F5A48', -5, 3, 0.06, 1.0, 1, 0.8)
    for i in range(7):
        x = [3, 12, 24, 62, 76, 88, 97][i]; palm(S, x, 0.4, 13 + rng.random() * 8, '16382C', -2.4 - rng.random() * 2)
    S.shape('C29A72', P().rect(34, -8.4, 22, 8.8)); S.shape('9E7A56', P().rect(50, -8.4, 6, 8.8), 0.8); S.shape('4A2E1E', P().rect(42, -6, 4.2, 6.4)); S.shape('FFD98A', P().rect(36.4, -6.2, 3.4, 3)); S.add('lamp', 38, -4.8, 7, 'FFD98A', 0.6, 1.2)
    S.shape('A9B2BA', P().poly([(31, -8.2), (59, -8.2), (55.4, -14.4), (34.6, -14.4)])); S.shape('7E8890', P().poly([(31, -8.2), (59, -8.2), (58.6, -7.4), (31.4, -7.4)]))
    rf = P()
    for k in range(14): rf.M(34.8 + k * 1.52, -14.4).L(31.4 + k * 2.04, -8.2)
    S.line('7E8890', 0.14, rf, 0.9)
    for bx in (27, 63):
        for (a, ln) in ((-0.9, 8), (-0.2, 10), (0.5, 9), (1.1, 7)):
            S.shape('2F7A46', P().M(bx, 0.3).Q(bx + a * 2, -ln * 0.7, bx + a * 5, -ln).Q(bx + a * 4.4, -ln * 0.5, bx + 0.6, 0.3).Z())
    S.add('ground', '4A7C4E', '142E1C')
    for k in range(7): S.shape('8FB4A4', P().ell(20 + (k * 37) % 90, 10 + k * (7 + k * 2), 16 + k * 3, 1.6 + k * 0.5), 0.3)
    S.add('ripple', 'DDE8F2', 0.45)
    S.add('fall', 'rain', 130, 'DDE8F2', 0.55, -66, 150, 80, 3.6, -1.4)
    S.add('flash', 13, 'DDE6FF', 0.8)
    return S

def snowfall():
    S = Scene('snowfall', 'Snowfall in the Pines', 20.0); rng = random.Random(65)
    S.add('sky', '0A1238', '1E2E66', '51629C', 0.66)
    S.add('stars', 70, 0.85)
    S.add('orb', 24, -40, 30, -46, 5, 'F8F4E4', 'BFD0FF', 30, 0.55, 'moon')
    S.add('ridge', '3A4A84', -16, 6, 0.045, 0.6, 1, 0.3)
    for i in range(26): pine(S, -14 + i * 5.2 + rng.random() * 2, -7 - rng.random() * 3, 9 + rng.random() * 5, '22335E')
    S.shape('B8C9EC', under(smooth([(LEFT, -4), (-20, -8), (4, -5), (24, -9), (46, -5), (70, -9), (94, -5), (RIGHT, -8)])))
    def snowpine(cx, yb, h):
        pine(S, cx, yb, h, '173A46')
        p = P()
        for i in range(3):
            w = h * (0.52 - i * 0.11); y0 = yb - h * (0.12 + i * 0.26); p.poly([(cx - w * 0.5, y0 - h * 0.21), (cx, y0 - h * 0.42), (cx + w * 0.5, y0 - h * 0.21), (cx + w * 0.2, y0 - h * 0.24), (cx, y0 - h * 0.2), (cx - w * 0.22, y0 - h * 0.25)])
        S.shape('EAF2FF', p)
    for cx, h in ((4, 22), (14, 16), (24, 26), (82, 24), (92, 17), (99, 28), (70, 14)): snowpine(cx, 1.2, h)
    S.shape('5A3A2A', P().rect(40, -8, 18, 8.6)); S.shape('3E2618', P().rect(40, -5.6, 18, 0.5).rect(40, -3, 18, 0.5)); S.shape('EAF2FF', P().poly([(37.6, -8), (60.4, -8), (49, -16)])); S.shape('C4D4F0', P().poly([(49, -16), (60.4, -8), (53, -8)]), 0.8)
    S.shape('FFD98A', P().rect(43, -6.4, 4, 3.6)); S.shape('5A3A2A', P().rect(44.8, -6.4, 0.4, 3.6).rect(43, -4.8, 4, 0.4)); S.shape('3E2618', P().rect(50.6, -6, 3.6, 6.4)); S.add('lamp', 45, -4.6, 9, 'FFD98A', 0.65, 1.4)
    S.shape('6A4A3A', P().rect(53.6, -15.6, 2, 4.4)); S.shape('EAF2FF', P().rect(53.3, -16.1, 2.6, 0.7)); S.add('smoke', 54.6, -16.4, 14, 4.4, 'DCE6FA', 0.3)
    S.add('ground', 'DCE8FA', '6480B8')
    S.shape('FFE9A0', P().poly([(43, 0.4), (47, 0.4), (52, 12), (36, 12)]), 0.18)
    S.add('ridge', 'C6D6F2', 10, 2.6, 0.05, 0.6, 1, 1.0)
    S.add('ridge', 'AEC2E8', 30, 3.4, 0.04, 2.0, 1, 1.6)
    S.add('fall', 'snow', 80, 'FFFFFF', 0.95, -66, 150, 5, 0.45, 0)
    return S

PACK_E = [cappadocia(), sunflowers(), koi_pond(), monsoon(), snowfall()]

# ================================================================= the packs and their spec files
PACKS = [
    ('wonders2', 'Wonders of the World II', 'Seven more wonders, from sunrise at Angkor Wat to the fountains of Burj Khalifa at night.', PACK_A),
    ('india', 'Incredible India', 'Tea hills at dawn, the backwaters, Ladakh, Jaipur, the Ganga Aarti and the Golden Temple at night.', PACK_B),
    ('festivals', 'Festivals', 'Holi in the morning, Diwali at night and fireworks at midnight: seven festivals through the day.', PACK_C),
    ('corners', 'Calm Corners', 'A zen garden, chai in the rain, a study desk and a rooftop at night.', PACK_D),
    ('nature', 'Living Nature', 'Balloons at dawn, sunflowers, a koi pond, the monsoon and snowfall at night.', PACK_E),
]

def emit():
    sw = ['import Foundation', '', '// Generated by tools/wonders_more.py: do not edit by hand. Five more Home screen themes on the',
          '// "Wonders of the World" stage; each pack follows the clock from dawn to night. Wonders.swift reads and paints them.', '',
          'enum WonderPackSpecs {', '    struct Pack { let slug: String; let name: String; let blurb: String; let scenes: [WonderSpecs.Scene] }', '    static let packs: [Pack] = [']
    kt = ['package com.jondhale.iteam', '', '// Generated by tools/wonders_more.py: do not edit by hand. Five more Home screen themes on the',
          '// "Wonders of the World" stage; each pack follows the clock from dawn to night. Wonders.kt reads and paints them.', '',
          'class WonderPackSpec(val slug: String, val name: String, val blurb: String, val scenes: List<WonderScene>)', '', 'object WonderPackSpecs {', '    val packs = listOf(']
    texts = []; consts = []; total = 0
    swl = []
    for pi, (slug, name, blurb, scenes) in enumerate(PACKS):
        tone = tones(scenes)
        sw.append('        Pack(slug: "%s", name: "%s", blurb: "%s", scenes: %sScenes),' % (slug, name, blurb, slug))
        swl.append('    private static let %sScenes: [WonderSpecs.Scene] = [' % slug)
        kt.append('        WonderPackSpec("%s", "%s", "%s", listOf(' % (slug, name, blurb))
        for si, (S, tn) in enumerate(zip(scenes, tone)):
            swl.append('        WonderSpecs.Scene(slug: "%s", name: "%s", start: %s, tone: %s, text: %sText),' % (S.slug, S.name, f(S.start), f(tn), S.slug))
            texts.append((S.slug, S.L)); total += sum(len(l) for l in S.L)
            chunks = [[]]; size = 0
            for l in S.L:
                assert '$' not in l and '"' not in l
                if size + len(l) > 24000 and chunks[-1]: chunks.append([]); size = 0
                chunks[-1].append(l); size += len(l) + 1
            names = ['P%d_%d_%d' % (pi, si, j) for j in range(len(chunks))]
            kt.append('            WonderScene("%s", "%s", %s, %s, arrayOf(%s)),' % (S.slug, S.name, repr(float(S.start)), repr(float(tn)), ', '.join(names)))
            for nm, ch in zip(names, chunks): consts.append('private val %s = """%s"""' % (nm, '\n'.join(ch)))
        swl.append('    ]'); kt.append('        )),')
    sw.append('    ]'); sw.extend(swl)
    for slug, L in texts: sw.append(''); sw.append('    private static let %sText: String = """' % slug); sw.extend(L); sw.append('"""')
    sw.append('}'); sw.append('')
    kt.append('    )'); kt.append('}'); kt.append(''); kt.extend(consts); kt.append('')
    open(os.path.join(ROOT, 'iTeam/Features/Rewards/WonderPacks.swift'), 'w').write('\n'.join(sw))
    open(os.path.join(ROOT, 'android/app/src/main/java/com/jondhale/iteam/WonderPacks.kt'), 'w').write('\n'.join(kt))
    print('packs', len(PACKS), 'scenes', sum(len(p[3]) for p in PACKS), 'chars', total)

def full(folder):
    import cairo
    os.makedirs(folder, exist_ok=True); W, H = 393, 852
    for slug, name, blurb, scenes in PACKS:
        for i, S in enumerate(scenes):
            sf = cairo.ImageSurface(cairo.FORMAT_ARGB32, W * 2, H * 2); cr = cairo.Context(sf); cr.scale(2, 2)
            paint(cr, W, H, 11.0 + i * 3.7, split(S), 0.5)
            sf.write_to_png(os.path.join(folder, '%s_%02d_%s.png' % (slug, i + 1, S.slug)))

if __name__ == '__main__':
    emit()
    if len(sys.argv) > 2 and sys.argv[1] == 'sheet':
        os.makedirs(sys.argv[2], exist_ok=True)
        for slug, name, blurb, scenes in PACKS: sheet(os.path.join(sys.argv[2], slug + '.png'), scenes, cols=4 if len(scenes) != 6 and len(scenes) != 5 else 3)
    if len(sys.argv) > 2 and sys.argv[1] == 'full': full(sys.argv[2])
    if len(sys.argv) > 2 and sys.argv[1] == 'guide': sheet(sys.argv[2], [S for p_ in PACKS for S in p_[3]], cols=6, cw=190, ch=300, hours=False)
