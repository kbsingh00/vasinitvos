#!/usr/bin/env python3
"""Tile art for the home row: transparent 640x360 PNGs (icon + white wordmark) that the launcher lays
on its glass card. Wordmarks are Oswald, the nearest free face to the YouTube wordmark.
Usage: ./make.py [label for the HDMI tile]"""
import os, subprocess, sys

from PIL import Image

HERE = os.path.dirname(os.path.abspath(__file__))
CHROME = "/Applications/Google Chrome.app/Contents/MacOS/Google Chrome"
LABEL = sys.argv[1] if len(sys.argv) > 1 else "WirePlay"
WEIGHT = 500

CSS = f"""<style>@font-face{{font-family:O;src:url(Oswald.ttf)}}
html,body{{background:transparent}}
body{{margin:0;width:640px;height:360px;display:flex;align-items:center;justify-content:center;gap:22px;
font-family:O;font-weight:{WEIGHT};font-size:98px;line-height:1.1;letter-spacing:-2.5px;color:#fff;overflow:hidden}}</style>"""

PORT = """<svg width="146" height="102" viewBox="0 0 146 102">
<defs><linearGradient id="g" x1="0" x2="1"><stop offset="0" stop-color="#2FBF3A"/><stop offset="1" stop-color="#57DC57"/></linearGradient></defs>
<path d="M22 4C50 0 96 0 124 4c10 1.500 16 8 18 18 3 19 3 39 0 58-2 10-8 16.500-18 18-28 4-74 4-102 0C12 96.500 6 90 4 80 1 61 1 41 4 22 6 12 12 5.500 22 4Z" fill="url(#g)"/>
<g transform="translate(73 51) scale(1.2) translate(-73 -50)"><path d="M31 30h84a4 4 0 0 1 4 4v18c0 3-1 5-3.500 7l-9 8.500c-2 2-4.500 3-7.500 3H47c-3 0-5.500-1-7.500-3l-9-8.500C28 57 27 55 27 52V34a4 4 0 0 1 4-4Z" fill="none" stroke="#fff" stroke-width="6" stroke-linejoin="round"/>
<path d="M44 45h58v8h-9v-3h-6v3h-9v-3h-6v3h-9v-3h-6v3h-13z" fill="none" stroke="#fff" stroke-width="4" stroke-linejoin="round"/></g>
</svg>"""

BADGE = "M22 4C50 0 96 0 124 4c10 1.500 16 8 18 18 3 19 3 39 0 58-2 10-8 16.500-18 18-28 4-74 4-102 0C12 96.500 6 90 4 80 1 61 1 41 4 22 6 12 12 5.500 22 4Z"

AIR = f"""<svg width="146" height="102" viewBox="0 0 146 102">
<defs><linearGradient id="b" x1="0" x2="1" y2="1"><stop offset="0" stop-color="#FFFFFF"/><stop offset="1" stop-color="#E9EDF3"/></linearGradient></defs>
<path d="{BADGE}" fill="url(#b)"/>
<path d="M57 68H48a7 7 0 0 1-7-7V29a7 7 0 0 1 7-7h50a7 7 0 0 1 7 7v32a7 7 0 0 1-7 7h-9" fill="none" stroke="#17181D" stroke-width="6.500" stroke-linecap="round"/>
<path d="M73 55 93 81H53z" fill="#17181D" stroke="#17181D" stroke-width="3" stroke-linejoin="round"/>
</svg>"""

PAGES = {
    "plug": (f"{PORT}<div>{LABEL}</div>", "../res/drawable-nodpi/plug_banner.png"),
    # Solid: every tile has its own background.
    "airplay": (f'<div style="position:fixed;inset:0;background:#123B2E"></div><div style="position:relative;display:flex;align-items:center;gap:22px">{AIR}<div>AirPlay</div></div>', "../../airplay-rx/app/src/main/res/drawable-nodpi/banner.png"),
    # Official wordmarks from Wikimedia Commons; in their brand colours (Prime Video in its lighter UI blue, which reads on dark glass).
    "netflix": ('<img src="netflix-red.svg" style="width:372px">', "../res/drawable-nodpi/netflix_banner.png"),
    "prime": ('<img src="prime-blue.svg" style="width:356px">', "../res/drawable-nodpi/prime_banner.png"),
    # This launcher's own banner, for other launchers' app lists (opaque: they draw no card behind it).
    "home": ('<div style="position:fixed;inset:0;background:#17181D"></div><div style="position:relative">Home</div>', "../res/drawable-nodpi/home_banner.png"),
    # Xbox: the official sphere and wordmark in white on a solid Xbox-green tile.
    "xbox": ('<div style="position:fixed;inset:0;background:#107C10"></div><img src="xbox-white.svg" style="position:relative;width:430px">', "../res/drawable-nodpi/xbox_banner.png"),
    "youtube": ('<div style="position:fixed;inset:0;background:#fff"></div><img src="youtube-dark.png" style="position:relative;width:440px">', "../res/drawable-nodpi/youtube_banner.png"),
}
for name, (body, out) in PAGES.items():
    page = os.path.join(HERE, name + ".html")
    open(page, "w").write(f"<html><head>{CSS}</head><body>{body}</body></html>")
    subprocess.run([CHROME, "--headless=new", "--disable-gpu", "--hide-scrollbars", "--allow-file-access-from-files",
                    "--default-background-color=00000000", "--window-size=640,360", "--virtual-time-budget=2000",
                    "--screenshot=" + os.path.normpath(os.path.join(HERE, out)), "file://" + page],
                   check=True, stderr=subprocess.DEVNULL)
    os.remove(page)
    # Tiles show at 192x108dp. The launcher scales with plain bilinear filtering, which turns thin diagonals
    # jagged past 2x, so the art ships at exactly twice the projector's tile, reduced here with a proper filter.
    path = os.path.normpath(os.path.join(HERE, out))
    Image.open(path).resize((384, 216), Image.LANCZOS).save(path)
