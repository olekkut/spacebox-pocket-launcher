# The launcher icon from the logo:
#   python3 art/logo/icon.py art/logo/logo-pixel.svg app/src/main/res/drawable
# Pixel-art SVG (rects only, groups "background" and "foreground") -> Android adaptive icon vector drawables.
# Each layer is flattened to its final pixel colours, then one path per colour from horizontal runs.
import sys, xml.etree.ElementTree as ET
src, out = sys.argv[1], sys.argv[2]
ns = {'s': 'http://www.w3.org/2000/svg'}
root = ET.parse(src).getroot()
def rects(group):
    g = root.find(f".//s:g[@id='{group}']", ns)
    return [(int(float(r.get('x'))), int(float(r.get('y'))), int(float(r.get('width'))), int(float(r.get('height'))), r.get('fill').upper()) for r in g.findall('s:rect', ns)]
E = 0.03  # a hair of overlap, so antialiased edges of neighbouring pixels leave no seams
def paths(rs, s, tx, ty, colour=None):
    grid = {}
    for x, y, w, h, c in rs:
        for yy in range(y, y + h):
            for xx in range(x, x + w):
                grid[(xx, yy)] = c
    byc = {}
    for yy in range(32):
        xx = 0
        while xx < 32:
            c = grid.get((xx, yy))
            if c is None:
                xx += 1
                continue
            run = 1
            while grid.get((xx + run, yy)) == c: run += 1
            col = colour(c) if colour else c
            if col:
                w = run * s + 2 * E
                byc.setdefault(col, []).append(f"M{tx+xx*s-E:.3f},{ty+yy*s-E:.3f}h{w:.3f}v{s+2*E:.3f}h{-w:.3f}z")
            xx += run
    return ''.join(f'    <path android:fillColor="{c}" android:pathData="{"".join(ds)}" />\n' for c, ds in byc.items())
head = '<?xml version="1.0" encoding="utf-8"?>\n<!-- {} -->\n<vector xmlns:android="http://schemas.android.com/apk/res/android"\n    android:width="108dp" android:height="108dp" android:viewportWidth="108" android:viewportHeight="108">\n'
bg, fg = rects('background'), rects('foreground')
open(f'{out}/ic_launcher_background.xml', 'w', newline='\n').write(head.format('Pocket Launcher: dark space with a few stars and sparks (logo, background layer).') + paths(bg, 108 / 32, 0, 0) + '</vector>\n')
S, TX, TY = 2.0, 54 - 16 * 2.0, 54 - 16.5 * 2.0
open(f'{out}/ic_launcher_foreground.xml', 'w', newline='\n').write(head.format('Pocket Launcher: a handheld with a planet on its screen (logo, foreground layer), inside the 66dp safe zone.') + paths(fg, S, TX, TY) + '</vector>\n')
def alpha(c):
    r, g, b = int(c[1:3], 16), int(c[3:5], 16), int(c[5:7], 16)
    a = min(1.0, (0.2126 * r + 0.7152 * g + 0.0722 * b) / 255 * 1.6)
    return None if a < 0.12 else '#%02XFFFFFF' % round(a * 255)
open(f'{out}/ic_launcher_monochrome.xml', 'w', newline='\n').write(head.format('Themed icons: the handheld in one colour, its shades as alpha.') + paths(fg, S, TX, TY, alpha) + '</vector>\n')
