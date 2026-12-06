#!/usr/bin/env python3
"""Draws the Cartoon wallpaper group: original flat scenes as SVG, rendered by headless Chrome to
1280x720 JPEGs in ../../assets/walls-cartoon. Run: python3 make.py [name ...]

Layout rule for every scene: the top-left (clock, weather) stays plain sky, the bottom third (app row)
is ground or water, and the subject sits right of centre.
"""
import os, random, subprocess, sys, tempfile
from PIL import Image

HERE = os.path.dirname(os.path.abspath(__file__))
OUT = os.path.join(HERE, "..", "..", "assets", "walls-cartoon")
CHROME = "/Applications/Google Chrome.app/Contents/MacOS/Google Chrome"
INK = "#2b2540"
# Everything a scene adds after LIFT is ground-level art: it is raised by the scene's entry in LIFTS so the
# characters stand above the app row, and the ground colour is continued down to the bottom edge.
LIFT = "<!--lift-->"
LIFTS = {"04-mushroom": (150, "#173b38"), "05-bunnies": (130, "#372d5c"), "07-frog": (170, "#14595f"),
         "08-penguins": (140, "#cfe8f6"), "10-cactus": (170, "#57345f"), "11-sheep": (150, "#243b58"),
         "12-boba": (150, "#5a3550"), "13-dino": (170, "#245548"), "15-bee": (130, "#315744"), "16-duck": (160, "#3b5876")}
CREAM = "#fff6d6"
PINK = "#ff9db5"


def c(x, y, r, f, o=1): return f'<circle cx="{x}" cy="{y}" r="{r}" fill="{f}" opacity="{o}"/>'
def e(x, y, rx, ry, f, o=1, rot=0): return f'<ellipse cx="{x}" cy="{y}" rx="{rx}" ry="{ry}" fill="{f}" opacity="{o}" transform="rotate({rot} {x} {y})"/>'
def rr(x, y, w, h, r, f, o=1, rot=0): return f'<rect x="{x}" y="{y}" width="{w}" height="{h}" rx="{r}" fill="{f}" opacity="{o}" transform="rotate({rot} {x + w / 2} {y + h / 2})"/>'
def p(d, f="none", s="none", sw=0, o=1): return f'<path d="{d}" fill="{f}" stroke="{s}" stroke-width="{sw}" stroke-linecap="round" stroke-linejoin="round" opacity="{o}"/>'
def g(body, x=0, y=0, s=1, rot=0, o=1): return f'<g transform="translate({x} {y}) rotate({rot}) scale({s})" opacity="{o}">{body}</g>'


def eyes(x, y, gap, r=5):
    return "".join(c(x + d, y, r, INK) + c(x + d + r * .35, y - r * .35, r * .32, "#fff") for d in (-gap, gap))

def sleepy(x, y, gap, w=8):
    return "".join(p(f"M{x + d - w} {y} q{w} {w} {2 * w} 0", s=INK, sw=3.2) for d in (-gap, gap))

def smile(x, y, w=7): return p(f"M{x - w} {y} q{w} {w} {2 * w} 0", s=INK, sw=3.2)
def blush(x, y, gap, r=8): return "".join(e(x + d, y, r * 1.3, r * .8, PINK, .6) for d in (-gap, gap))

def face(x, y, gap=18, sleep=False, r=5):
    return (sleepy(x, y, gap) if sleep else eyes(x, y, gap, r)) + smile(x, y + 10) + blush(x, y + 12, gap + 14)

def cloud(x, y, s=1, f="#ffffff", o=1):
    return g(c(0, 0, 34, f) + c(42, -16, 44, f) + c(92, -2, 36, f) + c(128, 8, 26, f) + rr(-8, 2, 150, 34, 17, f), x, y, s, o=o)

def sparkle(x, y, r, f=CREAM, o=1):
    return p(f"M{x} {y - r} Q{x} {y} {x + r} {y} Q{x} {y} {x} {y + r} Q{x} {y} {x - r} {y} Q{x} {y} {x} {y - r}Z", f, o=o)

def stars(seed, n=46, f="#ffffff", ymax=400):
    rnd = random.Random(seed)
    out = ""
    for i in range(n):
        x, y = rnd.uniform(20, 1260), rnd.uniform(15, ymax)
        out += sparkle(x, y, rnd.uniform(7, 12), CREAM, .8) if i % 9 == 0 else c(x, y, rnd.uniform(1.4, 3.2), f, rnd.uniform(.35, .9))
    return out

def hills(y, amp, f, seed, o=1):
    rnd = random.Random(seed)
    d, x = f"M0 {y}", 0
    while x < 1280:
        w = rnd.uniform(240, 420)
        d += f" q{w / 2} {-rnd.uniform(amp * .5, amp)} {w} 0"
        x += w
    return p(d + " V720 H0Z", f, o=o)

def moon(x, y, r, f=CREAM):
    return c(x, y, r * 1.35, f, .08) + c(x, y, r, f) + c(x - r * .3, y - r * .25, r * .16, "#000", .06) + c(x + r * .28, y + r * .3, r * .22, "#000", .06) + c(x + r * .2, y - r * .45, r * .09, "#000", .06)

def blob(x, y, s, body, ears, sleep=False, belly=None):
    """A round sitting animal, about 150 tall at s=1, feet at y."""
    b = ""
    if ears == "cat":
        b += p("M-44 -118 L-52 -168 L-10 -140Z", body) + p("M44 -118 L52 -168 L10 -140Z", body) + p("M-40 -128 L-45 -154 L-22 -140Z", PINK, o=.8) + p("M40 -128 L45 -154 L22 -140Z", PINK, o=.8)
    if ears == "bunny":
        b += e(-22, -178, 15, 46, body, rot=-8) + e(22, -178, 15, 46, body, rot=8) + e(-22, -176, 7, 32, PINK, .8, -8) + e(22, -176, 7, 32, PINK, .8, 8)
    if ears == "bear":
        b += c(-40, -142, 20, body) + c(40, -142, 20, body) + c(-40, -142, 10, PINK, .7) + c(40, -142, 10, PINK, .7)
    b += e(0, -44, 62, 52, body) + c(0, -104, 54, body)
    if belly: b += e(0, -34, 36, 34, belly)
    b += e(-30, -2, 20, 11, body) + e(30, -2, 20, 11, body)
    b += face(0, -106, 20, sleep)
    return g(b, x, y, s)


def ghost(x, y, s=1, rot=0, sleep=False):
    body = p("M-52 60 V-10 A52 52 0 0 1 52 -10 V60 q-13 -16 -26 0 q-13 16 -26 0 q-13 -16 -26 0 q-13 16 -26 0Z", "#fbf9ff")
    arms = e(-56, 8, 12, 9, "#fbf9ff", rot=-30) + e(56, 8, 12, 9, "#fbf9ff", rot=30)
    return g(arms + body + face(0, -12, 17, sleep), x, y, s, rot)


def scene_moon_cat():
    b = stars(1) + cloud(120, 470, 1.2, "#ffffff", .07) + cloud(560, 250, .8, "#ffffff", .06)
    b += '<mask id="cres"><rect width="1280" height="720" fill="#fff"/><circle cx="1010" cy="232" r="142" fill="#000"/></mask>'
    b += c(930, 300, 215, CREAM, .07) + f'<g mask="url(#cres)">{c(930, 300, 170, CREAM)}{c(850, 370, 22, "#000", .05)}{c(900, 430, 12, "#000", .05)}</g>'
    cat = p("M-70 0 q-34 -6 -30 -36", s="#e9e6f5", sw=15) + e(0, 0, 74, 34, "#f4f2fb") + c(62, -14, 34, "#f4f2fb")
    cat += p("M40 -36 L36 -64 L62 -46Z", "#f4f2fb") + p("M84 -36 L92 -62 L66 -47Z", "#f4f2fb") + sleepy(62, -14, 13, 6) + blush(62, -4, 24, 6)
    b += g(cat, 955, 392, 1, -12)
    b += f'<text x="1050" y="300" font-family="Arial Rounded MT Bold, Arial" font-size="30" fill="{CREAM}" opacity=".8">z</text><text x="1076" y="268" font-family="Arial Rounded MT Bold, Arial" font-size="22" fill="{CREAM}" opacity=".6">z</text>'
    return "#171b3d", "#2d2f66", b


def scene_ghosts():
    b = stars(2, 40) + moon(1090, 120, 46)
    b += hills(600, 60, "#2a1c40", 3) + hills(650, 40, "#221636", 4)
    b += ghost(800, 330, 1.25, -6) + ghost(980, 250, .85, 8) + ghost(1090, 400, .7, -4, sleep=True) + ghost(640, 430, .6, 6)
    b += sparkle(900, 180, 12) + sparkle(720, 300, 9) + sparkle(1160, 290, 10)
    return "#2a1b47", "#4a2c62", b


def scene_whale():
    b = stars(5, 30, ymax=300) + cloud(640, 470, 1.3, "#ffffff", .16) + cloud(980, 520, 1.6, "#ffffff", .2) + cloud(380, 560, 1.1, "#ffffff", .12) + cloud(60, 600, 1.5, "#ffffff", .14)
    w = p("M150 -10 q60 -50 70 -100 q-40 20 -62 6 q8 44 -40 80Z", "#7fb6e6")
    w += p("M-170 20 A170 130 0 0 1 170 20 q-10 110 -170 110 q-160 0 -170 -110Z", "#8cc4f0") + p("M-166 40 q20 90 166 90 q150 0 166 -90 q-60 50 -166 50 q-106 0 -166 -50Z", "#eaf6ff")
    w += c(-96, 6, 7, INK) + c(-93, 3, 2.4, "#fff") + e(-100, 28, 13, 8, PINK, .6) + p("M-128 44 q10 8 22 2", s=INK, sw=3.2) + e(-10, 70, 34, 14, "#7fb6e6", rot=18)
    b += g(w, 900, 280, 1, -6)
    b += c(840, 110, 9, "#eaf6ff", .9) + c(870, 82, 6, "#eaf6ff", .8) + c(816, 78, 5, "#eaf6ff", .7) + sparkle(846, 50, 10)
    return "#17365c", "#2f6a94", b


def scene_mushroom():
    b = stars(7, 30, ymax=260) + moon(1120, 110, 40)
    b += LIFT + hills(560, 70, "#1e4a45", 8) + hills(620, 40, "#173b38", 9)
    m = rr(-58, -20, 116, 150, 40, "#f6efe2") + p("M-150 -10 A150 120 0 0 1 150 -10 q0 26 -30 26 H-120 q-30 0 -30 -26Z", "#e8657f")
    m += c(-70, -70, 20, "#fff", .9) + c(20, -96, 26, "#fff", .9) + c(92, -50, 15, "#fff", .9) + c(-20, -36, 10, "#fff", .9)
    m += rr(-20, 62, 40, 68, 20, "#8a5a4a") + c(8, 100, 3.5, CREAM) + c(-34, 46, 15, "#ffe9a8") + p("M-49 46 H-19 M-34 31 V61", s="#8a5a4a", sw=3)
    b += g(m, 900, 430) + c(866, 476, 40, "#ffe9a8", .1)
    small = rr(-12, -6, 24, 44, 11, "#f6efe2") + p("M-40 -4 A40 34 0 0 1 40 -4 q0 10 -10 10 H-30 q-10 0 -10 -10Z", "#f08aa0") + c(-12, -18, 6, "#fff") + c(14, -22, 5, "#fff") + face(0, 12, 6, False, 2.5)
    b += g(small, 1090, 540, 1.1) + g(small, 700, 560, .8) + g(small, 1160, 580, .7)
    rnd = random.Random(10)
    for _ in range(14):
        x, y = rnd.uniform(560, 1240), rnd.uniform(260, 520)
        b += c(x, y, 9, "#ffe9a8", .12) + c(x, y, 3, "#fff3c4", .95)
    return "#14302f", "#235751", b


def scene_bunny():
    b = stars(11, 38, ymax=320) + moon(980, 170, 78)
    b += LIFT + hills(520, 90, "#5a4c86", 12) + hills(590, 60, "#463a70", 13) + hills(650, 40, "#372d5c", 14)
    b += blob(760, 548, 1.0, "#fbf7ff", "bunny", belly="#ffffff") + c(812, 520, 16, "#ffffff")
    b += blob(880, 572, .6, "#f0e4ff", "bunny")
    b += cloud(1040, 330, .7, "#ffffff", .12) + cloud(560, 380, .6, "#ffffff", .08)
    return "#2c2452", "#6a5a9a", b


def scene_bear():
    b = stars(15, 26, ymax=260) + cloud(620, 520, 1.5, "#ffffff", .18) + cloud(1000, 560, 1.7, "#ffffff", .22) + cloud(200, 600, 1.4, "#ffffff", .14) + cloud(1050, 150, .7, "#ffffff", .12)
    cols = ["#ff9db5", "#9fd8ff", "#c9b6ff", "#a9ecd0"]
    ball = ""
    for i, (dx, dy) in enumerate([(-66, -230), (-14, -276), (44, -240), (88, -196)]):
        ball += p(f"M40 -80 Q{dx * .6} {dy * .5} {dx} {dy + 44}", s="#ffffff", sw=2, o=.7) + e(dx, dy, 34, 42, cols[i]) + e(dx - 10, dy - 14, 7, 11, "#fff", .5) + p(f"M{dx - 6} {dy + 42} l6 10 l6 -10Z", cols[i])
    bear = ball + blob(0, 0, 1, "#c99a78", "bear", belly="#ecd3bd") + e(46, -74, 13, 20, "#c99a78", rot=-30)
    b += g(bear, 900, 470, 1, 4)
    return "#2a4f73", "#5f8fb5", b


def scene_frog():
    b = stars(17, 32, ymax=300) + moon(1060, 130, 54)
    b += LIFT + hills(470, 50, "#1d4d52", 18)
    b += rr(0, 500, 1280, 220, 0, "#14595f") + e(1060, 560, 60, 10, CREAM, .25) + e(1060, 596, 36, 6, CREAM, .15)
    for x, y, s in [(880, 590, 1.3), (620, 640, .8), (1130, 650, .9), (300, 610, .7)]:
        b += g(p("M0 0 L-90 -14 A92 30 0 1 0 -78 12Z", "#3fae7c") + e(-6, 2, 60, 14, "#55c690", .5), x, y, s)
    b += g(c(0, 0, 9, "#ffd3e0") + "".join(e(0, -15, 8, 15, "#ffb3c8", rot=a) for a in range(0, 360, 60)).replace('rotate(', 'rotate(').replace(" 0 -15)", " 0 0)") + c(0, 0, 7, CREAM), 640, 628, .9)
    f = e(0, -40, 66, 48, "#7ed99a") + c(-34, -86, 26, "#7ed99a") + c(34, -86, 26, "#7ed99a") + e(0, -28, 40, 28, "#d9f7df")
    f += c(-34, -88, 12, "#fff") + c(34, -88, 12, "#fff") + c(-32, -88, 6, INK) + c(36, -88, 6, INK) + p("M-16 -56 q16 14 32 0", s=INK, sw=3.2) + blush(0, -56, 44, 7)
    f += e(-50, -4, 22, 10, "#6ccb8a") + e(50, -4, 22, 10, "#6ccb8a")
    b += g(f, 860, 590)
    return "#123a45", "#1f6468", b


def scene_penguins():
    b = stars(19, 44, ymax=330)
    for i, (col, o) in enumerate([("#7df2c8", .16), ("#8ecbff", .14), ("#c9a8ff", .12)]):
        b += p(f"M300 {150 + i * 46} q260 -120 520 -20 t560 -40", s=col, sw=44, o=o)
    b += LIFT + p("M560 560 L700 380 L790 470 L900 300 L1040 470 L1110 420 L1240 560Z", "#bfe2f5") + p("M900 300 L1040 470 L960 440 L920 480 L880 400Z", "#e8f6ff")
    b += rr(0, 550, 1280, 170, 0, "#dff1fb") + rr(0, 610, 1280, 110, 0, "#c6e4f5", .7)
    def peng(x, y, s, scarf):
        q = e(0, -52, 44, 56, "#2d3a5e") + e(0, -44, 30, 42, "#ffffff") + e(-44, -50, 10, 28, "#2d3a5e", rot=18) + e(44, -50, 10, 28, "#2d3a5e", rot=-18)
        q += eyes(0, -76, 13, 4.5) + p("M-7 -66 L7 -66 L0 -56Z", "#ffcf5a") + blush(0, -64, 22, 6) + e(-14, 2, 14, 7, "#ffcf5a") + e(14, 2, 14, 7, "#ffcf5a")
        q += rr(-34, -40, 68, 13, 6, scarf) + rr(14, -34, 13, 34, 6, scarf)
        return g(q, x, y, s)
    b += peng(800, 566, 1.25, "#ff8fab") + peng(900, 572, .85, "#8fd3ff")
    return "#121a3e", "#27406e", b


def scene_rocket():
    b = stars(21, 70, ymax=700)
    b += c(1080, 170, 62, "#c9a8ff") + p("M1002 190 q78 34 156 -40", s="#f1e6ff", sw=9) + c(1060, 150, 12, "#000", .07) + c(1104, 196, 8, "#000", .07)
    b += c(640, 520, 34, "#8fe0d0") + c(630, 510, 8, "#000", .07) + c(1180, 470, 20, "#ff9db5") + c(700, 150, 14, "#9fd8ff")
    r = p("M-26 96 q26 60 52 0Z", "#9fd8ff", o=.9) + p("M-14 96 q14 34 28 0Z", "#ffffff", o=.9)
    r += p("M-50 40 L-84 110 L-40 92Z", "#ff8fab") + p("M50 40 L84 110 L40 92Z", "#ff8fab")
    r += p("M0 -140 Q70 -60 50 100 H-50 Q-70 -60 0 -140Z", "#f6f4ff") + p("M0 -140 Q34 -104 46 -62 H-46 Q-34 -104 0 -140Z", "#ff8fab")
    r += c(0, -8, 30, "#8fd3ff") + c(0, -8, 30, "none") + f'<circle cx="0" cy="-8" r="30" fill="none" stroke="#d5d0ea" stroke-width="7"/>' + face(0, 50, 15, False, 4)
    b += g(r, 880, 330, 1.05, 28)
    b += c(790, 470, 10, "#fff", .5) + c(762, 500, 7, "#fff", .35) + c(744, 524, 5, "#fff", .25)
    return "#14143a", "#2c2360", b


def scene_cactus():
    b = stars(23, 34, ymax=300) + moon(1090, 150, 60, "#ffe3ec")
    b += LIFT + hills(480, 80, "#8a5a86", 24, .8) + hills(560, 50, "#6e4474", 25) + hills(630, 36, "#57345f", 26)
    def cact(x, y, s, sleep=False, flower=True):
        q = p("M-52 -50 q-34 0 -34 -34 v-22", s="#5fbf8f", sw=26) + p("M52 -80 q34 0 34 -34 v-16", s="#5fbf8f", sw=26)
        q += rr(-38, -190, 76, 200, 38, "#6fd09d") + p("M-14 -170 V-10 M14 -170 V-10", s="#5fbf8f", sw=3, o=.7) + face(0, -110, 15, sleep, 4.5)
        if flower: q += c(0, -196, 12, "#ff9db5") + c(-12, -190, 9, "#ffb9cb") + c(12, -190, 9, "#ffb9cb") + c(0, -194, 5, CREAM)
        return g(q, x, y, s)
    b += cact(840, 600, 1.15) + cact(1010, 630, .75, sleep=True) + cact(690, 640, .55, flower=False)
    return "#3a2552", "#a46a94", b


def scene_sheep():
    b = stars(27, 50, ymax=360) + moon(1100, 120, 44)
    b += LIFT + hills(560, 60, "#2f4a6b", 28) + hills(630, 40, "#243b58", 29)
    def sheep(x, y, s, rot=0, sleep=False):
        q = rr(-34, 20, 10, 34, 5, "#3a3550") + rr(24, 20, 10, 34, 5, "#3a3550")
        q += "".join(c(dx, dy, r, "#ffffff") for dx, dy, r in [(-40, 0, 28), (-10, -22, 32), (26, -16, 30), (44, 8, 24), (6, 12, 34), (-24, 16, 26)])
        q += e(-58, -8, 24, 21, "#3a3550") + e(-76, -22, 9, 5, "#3a3550", rot=-30) + (sleepy(-60, -10, 9, 5) if sleep else eyes(-60, -10, 9, 3.5)).replace(INK, "#ffffff") + blush(-60, 0, 14, 4)
        return g(q, x, y, s, rot)
    for x in (760, 880, 1000, 1120):
        b += rr(x, 520, 12, 70, 6, "#c9b8a0")
    b += rr(740, 536, 400, 10, 5, "#c9b8a0") + rr(740, 562, 400, 10, 5, "#c9b8a0")
    b += sheep(940, 400, 1.15, -14) + sheep(1200, 548, .9, 0, True) + sheep(650, 560, .8)
    b += p("M700 500 Q820 330 930 380", s="#ffffff", sw=3, o=.25).replace("/>", ' stroke-dasharray="2 14"/>')
    return "#151d44", "#34507c", b


def scene_boba():
    b = stars(31, 18, ymax=240, f="#ffe3ec")
    b += LIFT + rr(0, 560, 1280, 160, 0, "#5a3550") + rr(0, 560, 1280, 10, 0, "#6b4160")
    def cup(x, y, s, tea, sleep=False):
        q = rr(-8, -250, 16, 150, 8, "#ff8fab", rot=8) + p("M-78 -150 H78 L62 20 q-4 22 -26 22 H-36 q-22 0 -26 -22Z", "#ffffff", o=.28)
        q += p("M-72 -96 H72 L62 20 q-4 22 -26 22 H-36 q-22 0 -26 -22Z", tea) + rr(-88, -168, 176, 26, 13, "#f6f0ff")
        q += "".join(c(dx, dy, 10, "#3a2540") for dx, dy in [(-38, 22), (-12, 28), (14, 22), (38, 26), (-26, 4), (2, 8), (28, 2)])
        return g(q + face(0, -52, 18, sleep), x, y, s)
    b += cup(830, 520, 1.15, "#f3c9a8") + cup(1010, 528, .85, "#f7b7cf", True)
    b += c(1140, 548, 22, "#e6b98a") + c(1134, 542, 3, "#7a4a3a") + c(1146, 552, 3, "#7a4a3a") + c(1138, 556, 2.5, "#7a4a3a")
    b += g(p("M0 0 c-10 -12 -26 -4 -22 10 c2 10 14 16 22 24 c8 -8 20 -14 22 -24 c4 -14 -12 -22 -22 -10Z", PINK), 700, 330, 1.1, o=.9) + g(p("M0 0 c-10 -12 -26 -4 -22 10 c2 10 14 16 22 24 c8 -8 20 -14 22 -24 c4 -14 -12 -22 -22 -10Z", "#ffc2d2"), 1160, 300, .7, o=.8) + sparkle(740, 250, 12) + sparkle(1130, 230, 9)
    return "#3b2340", "#7a4a6e", b


def scene_dino():
    b = stars(33, 30, ymax=260) + moon(700, 110, 36)
    b += LIFT + p("M960 520 L1080 300 q20 -24 40 0 L1240 520Z", "#4d5b7c") + p("M1056 344 L1080 300 q20 -24 40 0 L1146 346 q-22 20 -44 0 q-24 22 -46 -2Z", "#ff9db5", o=.9)
    b += c(1100, 250, 16, "#ffffff", .25) + c(1126, 214, 22, "#ffffff", .18) + c(1096, 176, 28, "#ffffff", .12)
    b += hills(540, 60, "#2f6b5e", 34) + hills(620, 40, "#245548", 35)
    d = p("M-120 -30 q-70 10 -92 -40 q40 26 80 -4Z", "#8fe0b0") + e(-30, -50, 96, 62, "#8fe0b0") + p("M30 -70 q20 -110 70 -116 q52 -4 56 40 q2 34 -44 40 q-20 30 -40 60Z", "#8fe0b0")
    d += rr(-78, -6, 26, 46, 13, "#7cd09f") + rr(-8, -6, 26, 46, 13, "#7cd09f") + e(-30, -36, 60, 34, "#d9f7e4", .8)
    d += "".join(p(f"M{x} {y} l12 -22 l12 22Z", "#ff9db5") for x, y in [(-90, -98), (-58, -110), (-26, -112), (6, -104)])
    d += eyes(112, -150, 14, 4.5) + p("M104 -128 q10 8 22 0", s=INK, sw=3.2) + e(86, -130, 9, 6, PINK, .6) + e(140, -130, 9, 6, PINK, .6)
    b += g(d, 760, 600, 1)
    return "#1b3350", "#3f7d78", b


def scene_octopus():
    rnd = random.Random(37)
    b = "".join(p(f"M{x} 0 L{x + 60} 0 L{x - 120} 720 L{x - 220} 720Z", "#ffffff", o=.035) for x in (500, 760, 1040, 1260))
    b += hills(600, 50, "#1c4a6e", 38) + hills(660, 30, "#173d5c", 39)
    # No seaweed: it stood behind the app row and cut through the tile wordmarks.
    o = "".join(p(f"M{dx} 20 q{dx * .4} 60 {dx * 1.25} 78 q{12 if dx > 0 else -12} 6 {16 if dx > 0 else -16} -8", s="#ff9db5", sw=24) for dx in (-66, -36, -8, 22, 52, 78))
    o += e(0, -30, 96, 86, "#ffa9bf") + e(-30, -66, 20, 12, "#ffffff", .35, -20) + face(0, -10, 26, False, 6)
    b += g(o, 880, 330)
    for _ in range(18):
        x, y, r = rnd.uniform(520, 1250), rnd.uniform(60, 560), rnd.uniform(5, 14)
        b += f'<circle cx="{x}" cy="{y}" r="{r}" fill="#ffffff" fill-opacity=".06" stroke="#ffffff" stroke-opacity=".4" stroke-width="2"/>'
    fish = p("M-22 0 q22 -22 44 0 q-22 22 -44 0Z M22 0 l16 -12 v24Z", "#ffe08a") + c(-8, -3, 2.5, INK)
    b += g(fish, 640, 300, 1.1) + g(fish, 700, 350, .8) + g(fish, 1140, 250, .9, 180)
    return "#123a66", "#1f6a8c", b


def scene_bee():
    b = stars(41, 22, ymax=240) + cloud(980, 150, .9, "#ffffff", .12) + cloud(560, 230, .6, "#ffffff", .08)
    b += LIFT + hills(560, 50, "#3e6b55", 42) + hills(630, 36, "#315744", 43)
    def flower(x, y, s, col, stem=130):
        q = p(f"M0 0 q-14 {stem / 2} 0 {stem}", s="#6fbf8a", sw=7) + e(-20, stem * .6, 18, 8, "#6fbf8a", rot=24)
        q += "".join(e(0, -22, 15, 22, col, rot=a).replace(" 0 -22)", " 0 0)") for a in range(0, 360, 60)) + c(0, 0, 15, CREAM) + face(0, -2, 6, False, 2.2)
        return g(q, x, y, s)
    b += flower(720, 470, 1.2, "#ff9db5") + flower(860, 500, .9, "#c9b6ff") + flower(1120, 480, 1.1, "#9fd8ff") + flower(1000, 530, .7, "#ffc2d2") + flower(1210, 540, .7, "#c9b6ff")
    bee = e(-18, -42, 22, 30, "#ffffff", .75, -24) + e(18, -42, 22, 30, "#ffffff", .75, 24) + e(0, 0, 56, 44, "#ffe08a")
    bee += f'<clipPath id="bb"><ellipse cx="0" cy="0" rx="56" ry="44"/></clipPath><g clip-path="url(#bb)">{rr(-6, -50, 20, 100, 0, "#3a3550")}{rr(28, -50, 18, 100, 0, "#3a3550")}</g>' + face(-28, -2, 11, False, 3.6)
    b += g(bee, 930, 300, 1, -8) + p("M990 330 q60 40 30 90 q-30 40 20 70", s="#ffffff", sw=3, o=.3).replace("/>", ' stroke-dasharray="2 14"/>')
    return "#1f3d4a", "#4f8a78", b


def scene_duck():
    rnd = random.Random(45)
    b = cloud(700, 130, 1.5, "#ffffff", .14) + cloud(1010, 100, 1.2, "#ffffff", .12) + cloud(420, 190, 1.0, "#ffffff", .08)
    for _ in range(70):
        x, y = rnd.uniform(380, 1270), rnd.uniform(170, 560)
        b += p(f"M{x} {y} l-5 16", s="#cfe6ff", sw=3, o=rnd.uniform(.2, .5))
    b += LIFT + rr(0, 560, 1280, 160, 0, "#3b5876") + e(860, 600, 190, 26, "#4d7193") + e(860, 600, 120, 14, "#5f86aa", .6) + e(1140, 660, 90, 12, "#4d7193")
    d = rr(26, -150, 7, 150, 3, "#f6f0ff") + p("M-80 -150 A110 100 0 0 1 140 -150 q-18 -16 -36 0 q-18 -16 -37 0 q-18 -16 -37 0 q-18 -16 -37 0 q-17 -16 -33 0Z", "#ff8fab") + c(30, -246, 6, "#ff8fab")
    d += e(0, -40, 60, 46, "#ffe58a") + p("M44 -50 q40 -10 44 -34 q-30 4 -50 0Z", "#ffe58a") + c(-26, -98, 44, "#ffe58a") + e(8, -34, 30, 20, "#ffd45a", .8, -10)
    d += eyes(-34, -104, 15, 4.5) + e(-36, -86, 16, 8, "#ffab5c") + blush(-34, -90, 30, 6) + e(-16, 4, 16, 7, "#ffab5c") + e(18, 4, 16, 7, "#ffab5c")
    b += g(d, 860, 598, 1.05)
    return "#24364f", "#4a6a8c", b


SCENES = [("01-moon-cat", scene_moon_cat), ("02-ghosts", scene_ghosts), ("03-whale", scene_whale), ("04-mushroom", scene_mushroom),
          ("05-bunnies", scene_bunny), ("06-bear", scene_bear), ("07-frog", scene_frog), ("08-penguins", scene_penguins),
          ("09-rocket", scene_rocket), ("10-cactus", scene_cactus), ("11-sheep", scene_sheep), ("12-boba", scene_boba),
          ("13-dino", scene_dino), ("14-octopus", scene_octopus), ("15-bee", scene_bee), ("16-duck", scene_duck)]


def render(name, fn, tmp):
    top, bottom, body = fn()
    if name in LIFTS:
        dy, fill = LIFTS[name]
        sky, ground = body.split(LIFT)
        body = sky + g(ground + rr(0, 716, 1280, dy + 8, 0, fill), y=-dy)
    svg = (f'<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 1280 720" width="1280" height="720"><defs>'
           f'<linearGradient id="bg" x1="0" y1="0" x2="0" y2="1"><stop offset="0" stop-color="{top}"/><stop offset="1" stop-color="{bottom}"/></linearGradient>'
           f'<linearGradient id="shade" x1="0" y1="0" x2="0" y2="1"><stop offset="0" stop-color="#000" stop-opacity=".22"/><stop offset=".45" stop-color="#000" stop-opacity="0"/><stop offset="1" stop-color="#000" stop-opacity=".2"/></linearGradient>'
           f'</defs><rect width="1280" height="720" fill="url(#bg)"/>{body}<rect width="1280" height="720" fill="url(#shade)"/></svg>')
    html = os.path.join(tmp, name + ".html")
    png = os.path.join(tmp, name + ".png")
    open(html, "w").write(f'<html><body style="margin:0;background:#000;overflow:hidden">{svg}</body></html>')
    subprocess.run([CHROME, "--headless=new", "--disable-gpu", "--hide-scrollbars", "--force-device-scale-factor=1",
                    "--window-size=1280,720", f"--screenshot={png}", "file://" + html],
                   check=True, stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL, timeout=60)
    Image.open(png).convert("RGB").crop((0, 0, 1280, 720)).save(os.path.join(OUT, name + ".jpg"), quality=90)


if __name__ == "__main__":
    os.makedirs(OUT, exist_ok=True)
    want = set(sys.argv[1:])
    with tempfile.TemporaryDirectory() as tmp:
        for name, fn in SCENES:
            if want and not any(w in name for w in want): continue
            render(name, fn, tmp)
            print("drew", name)
