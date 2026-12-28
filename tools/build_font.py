"""Builds Erebus Sans, the client's UI font, from Geist (SIL Open Font License 1.1).

Erebus Sans is a renamed, modified derivative of Geist:
  * subset to Latin, punctuation, arrows and the symbols the client uses
  * tabular (fixed-width) digits by default, so changing numbers on the HUD don't jitter
  * a set of UI icon glyphs in the Private Use Area (U+E000 onward), drawn below
  * renamed to "Erebus Sans" as the OFL asks of modified versions

Usage:
    pip install fonttools
    python tools/build_font.py <path to geist-sans folder> src/main/resources/erebus/font

After changing only the icons, the letters can stay as they are and Geist isn't needed:
    python tools/build_font.py --icons src/main/resources/erebus/font

The Geist TTFs come from the `geist` npm package (dist/fonts/geist-sans).
"""

import math
import sys
from pathlib import Path

from fontTools import subset
from fontTools.pens.ttGlyphPen import TTGlyphPen
from fontTools.ttLib import TTFont

# Source weight -> output style. Medium reads better than Regular at small UI sizes on dark backgrounds.
STYLES = {"Regular": "Geist-Medium.ttf", "Bold": "Geist-SemiBold.ttf"}

UNICODES = (
    list(range(0x20, 0x7F))        # Basic Latin
    + list(range(0xA0, 0x180))     # Latin-1 Supplement, Latin Extended-A
    + list(range(0x2010, 0x205F))  # general punctuation (dashes, quotes, bullet, ellipsis)
    + list(range(0x2190, 0x2200))  # arrows
    + [0x20AC, 0x2122, 0x2212, 0x2264, 0x2265, 0x2248, 0x00D7, 0x221E]
)

ICON_ADVANCE = 760


# ---------------------------------------------------------------------------------------------------- shapes
# Coordinates are font units (1000 per em), y up, baseline at 0, icons sit between y=0 and y=700.

def _area(pts):
    return sum(pts[i][0] * pts[(i + 1) % len(pts)][1] - pts[(i + 1) % len(pts)][0] * pts[i][1] for i in range(len(pts))) / 2


def polygon(pen, pts, clockwise=True):
    """A closed straight-edged contour. TrueType fills clockwise outer contours; holes run counter-clockwise."""
    pts = [(round(x), round(y)) for x, y in pts]
    if (_area(pts) < 0) != clockwise:
        pts = pts[::-1]
    pen.moveTo(pts[0])
    for p in pts[1:]:
        pen.lineTo(p)
    pen.closePath()


def ellipse(pen, cx, cy, rx, ry, clockwise=True, segments=12):
    """An ellipse from quadratic arcs: on-curve points on the ellipse, off-curve points at the tangent intersections."""
    step = 2 * math.pi / segments
    k = 1 / math.cos(step / 2)
    angles = [i * step for i in range(segments)]
    if clockwise:
        angles = [-a for a in angles]
        step = -step
    on = [(cx + rx * math.cos(a), cy + ry * math.sin(a)) for a in angles]
    off = [(cx + rx * k * math.cos(a + step / 2), cy + ry * k * math.sin(a + step / 2)) for a in angles]
    pen.moveTo((round(on[0][0]), round(on[0][1])))
    for i in range(segments):
        nxt = on[(i + 1) % segments]
        pen.qCurveTo((round(off[i][0]), round(off[i][1])), (round(nxt[0]), round(nxt[1])))
    pen.closePath()


def disc(pen, cx, cy, r):
    ellipse(pen, cx, cy, r, r)


def ring(pen, cx, cy, r, w, ry=None):
    ry = r if ry is None else ry
    ellipse(pen, cx, cy, r + w / 2, ry + w / 2, clockwise=True)
    ellipse(pen, cx, cy, r - w / 2, ry - w / 2, clockwise=False)


def stroke(pen, x1, y1, x2, y2, w, cap=True):
    """A straight stroke of width w; with cap, its ends are extended by w/2 for clean joins."""
    dx, dy = x2 - x1, y2 - y1
    length = math.hypot(dx, dy)
    ux, uy = dx / length, dy / length
    nx, ny = -uy * w / 2, ux * w / 2
    e = w / 2 if cap else 0
    a = (x1 - ux * e, y1 - uy * e)
    b = (x2 + ux * e, y2 + uy * e)
    polygon(pen, [(a[0] + nx, a[1] + ny), (b[0] + nx, b[1] + ny), (b[0] - nx, b[1] - ny), (a[0] - nx, a[1] - ny)])


def polyline(pen, pts, w):
    for i in range(len(pts) - 1):
        stroke(pen, *pts[i], *pts[i + 1], w)


def rect(pen, x, y, w, h):
    polygon(pen, [(x, y), (x, y + h), (x + w, y + h), (x + w, y)])


def rounded(pen, x, y, w, h, r):
    """Clockwise rounded rectangle."""
    r = min(r, w / 2, h / 2)
    pen.moveTo((round(x + r), round(y)))
    pen.qCurveTo((round(x), round(y)), (round(x), round(y + r)))
    pen.lineTo((round(x), round(y + h - r)))
    pen.qCurveTo((round(x), round(y + h)), (round(x + r), round(y + h)))
    pen.lineTo((round(x + w - r), round(y + h)))
    pen.qCurveTo((round(x + w), round(y + h)), (round(x + w), round(y + h - r)))
    pen.lineTo((round(x + w), round(y + r)))
    pen.qCurveTo((round(x + w), round(y)), (round(x + w - r), round(y)))
    pen.closePath()


# ---------------------------------------------------------------------------------------------------- icons

C = 380   # horizontal center
M = 330   # vertical center
W = 78    # stroke width


def icon_search(p):
    ring(p, 320, 400, 215, W)
    stroke(p, 480, 240, 660, 60, 96)


def icon_close(p):
    stroke(p, 150, 100, 610, 560, W)
    stroke(p, 150, 560, 610, 100, W)


def icon_chevron_right(p):
    polyline(p, [(260, 620), (520, 330), (260, 40)], W)


def icon_chevron_left(p):
    polyline(p, [(500, 620), (240, 330), (500, 40)], W)


def icon_chevron_down(p):
    polyline(p, [(90, 470), (380, 190), (670, 470)], W)


def icon_chevron_up(p):
    polyline(p, [(90, 190), (380, 470), (670, 190)], W)


def icon_check(p):
    polyline(p, [(90, 330), (290, 130), (670, 560)], 90)


def icon_sliders(p):
    for y, kx in ((600, 500), (330, 230), (60, 440)):
        stroke(p, 60, y, 700, y, 62, cap=False)
        disc(p, kx, y, 92)


def icon_pin(p):
    disc(p, C, 450, 250)
    polygon(p, [(160, 330), (600, 330), (C, -10)])
    ellipse(p, C, 450, 100, 100, clockwise=False)


def icon_crosshair(p):
    ring(p, C, M, 240, 70)
    for x1, y1, x2, y2 in ((C, -10, C, 170), (C, 490, C, 670), (40, M, 210, M), (550, M, 720, M)):
        stroke(p, x1, y1, x2, y2, 70, cap=False)
    disc(p, C, M, 55)


def icon_movement(p):
    polyline(p, [(110, 600), (340, 330), (110, 60)], W)
    polyline(p, [(400, 600), (630, 330), (400, 60)], W)


def icon_eye(p):
    ring(p, C, M, 320, 70, ry=190)
    disc(p, C, M, 115)


def icon_player(p):
    disc(p, C, 520, 150)
    rounded(p, 110, 0, 540, 300, 150)


def icon_globe(p):
    ring(p, C, M, 300, 64)
    ring(p, C, M, 120, 58, ry=300)
    stroke(p, 90, M, 670, M, 58, cap=False)


def icon_radar(p):
    ring(p, C, M, 300, 60)
    ring(p, C, M, 165, 56)
    disc(p, C, M, 58)
    stroke(p, C, M, 590, 540, 60)


def icon_dots(p):
    for x in (110, C, 650):
        disc(p, x, M, 82)


def icon_grid(p):
    for x, y in ((60, 380), (420, 380), (60, 20), (420, 20)):
        rounded(p, x, y, 280, 280, 60)


def icon_drop(p):
    disc(p, C, 230, 240)
    polygon(p, [(150, 300), (610, 300), (C, 700)])


def icon_logo(p):
    rect(p, 80, 0, 150, 700)
    rect(p, 80, 0, 600, 130)
    rect(p, 80, 285, 470, 130)
    rect(p, 80, 570, 600, 130)


def icon_plus(p):
    stroke(p, C, 40, C, 620, 86, cap=False)
    stroke(p, 90, M, 670, M, 86, cap=False)


def icon_flag(p):
    stroke(p, 170, -20, 170, 700, 70, cap=False)
    polygon(p, [(170, 700), (640, 560), (170, 410)])


def icon_info(p):
    disc(p, C, 620, 65)
    rect(p, 330, 0, 100, 460)


def icon_map(p):
    polygon(p, [(40, 80), (40, 640), (260, 700), (260, 140)])
    polygon(p, [(300, 140), (300, 700), (460, 640), (460, 80)])
    polygon(p, [(500, 80), (500, 640), (720, 700), (720, 140)])


def icon_trash(p):
    rect(p, 60, 560, 640, 80)
    rect(p, 280, 620, 200, 70)
    polygon(p, [(130, 520), (630, 520), (590, 0), (170, 0)])


def icon_copy(p):
    rounded(p, 220, 0, 480, 520, 70)
    rounded(p, 60, 180, 120, 520, 40)
    rounded(p, 60, 580, 480, 120, 40)


def icon_target(p):
    ring(p, C, M, 290, 60)
    ring(p, C, M, 160, 60)
    disc(p, C, M, 60)


def icon_warning(p):
    polygon(p, [(380, 690), (745, 10), (15, 10)])
    polygon(p, [(330, 280), (430, 280), (430, 540), (330, 540)], clockwise=False)  # exclamation stem
    ellipse(p, 380, 150, 65, 65, clockwise=False)  # exclamation dot


def arc(pen, cx, cy, r, w, a0, a1, ry=None):
    """Part of a ring from angle a0 to a1 in degrees (counter-clockwise from the right), with flat ends."""
    ry = r if ry is None else ry
    n = max(4, int(abs(a1 - a0) / 12))
    at = [math.radians(a0 + (a1 - a0) * i / n) for i in range(n + 1)]
    outer = [(cx + (r + w / 2) * math.cos(a), cy + (ry + w / 2) * math.sin(a)) for a in at]
    inner = [(cx + (r - w / 2) * math.cos(a), cy + (ry - w / 2) * math.sin(a)) for a in at]
    polygon(pen, outer + inner[::-1])


def hole(pen, pts):
    polygon(pen, pts, clockwise=False)


def rect_hole(pen, x, y, w, h):
    hole(pen, [(x, y), (x, y + h), (x + w, y + h), (x + w, y)])


def box(pen, x, y, w, h, line):
    """A square-cornered frame."""
    rect(pen, x, y, w, h)
    rect_hole(pen, x + line, y + line, w - 2 * line, h - 2 * line)


def diamond(cx, cy, rx, ry):
    return [(cx, cy + ry), (cx + rx, cy), (cx, cy - ry), (cx - rx, cy)]


def shield_points(cx, cy, s):
    """A heater shield around (cx, cy), s = 1 for the full height of an icon."""
    pts = [(-270, 260), (-130, 290), (0, 350), (130, 290), (270, 260), (270, 0), (225, -140), (130, -250), (0, -345),
           (-130, -250), (-225, -140), (-270, 0)]
    return [(cx + x * s, cy + y * s) for x, y in pts]


def head(pen, x, y, angle, size):
    """A solid arrow head whose tip is at (x, y), pointing along angle (degrees)."""
    a = math.radians(angle)
    ux, uy = math.cos(a), math.sin(a)
    bx, by = x - ux * size, y - uy * size
    k = size * 0.72
    polygon(pen, [(x, y), (bx - uy * k, by + ux * k), (bx + uy * k, by - ux * k)])


def sword(pen, x1, y1, x2, y2, w=80):
    """A sword from the pommel to the point."""
    dx, dy = x2 - x1, y2 - y1
    n = math.hypot(dx, dy)
    ux, uy = dx / n, dy / n
    stroke(pen, x1, y1, x2 - ux * w, y2 - uy * w, w * 0.92, cap=False)
    head(pen, x2, y2, math.degrees(math.atan2(dy, dx)), w)
    gx, gy = x1 + ux * n * 0.27, y1 + uy * n * 0.27
    stroke(pen, gx - uy * w * 1.5, gy + ux * w * 1.5, gx + uy * w * 1.5, gy - ux * w * 1.5, w * 0.85, cap=False)


# ---- the interface

def star_points(cx, cy, r, inner, points=5):
    return [(cx + (r if i % 2 == 0 else inner) * math.sin(math.pi * i / points),
             cy + (r if i % 2 == 0 else inner) * math.cos(math.pi * i / points)) for i in range(points * 2)]


def icon_star(p):
    polygon(p, star_points(C, 320, 380, 160))


def icon_star_outline(p):
    polygon(p, star_points(C, 320, 380, 165))
    hole(p, star_points(C, 320, 235, 100))


def icon_panels(p):
    for x, h in ((30, 560), (275, 380), (520, 470)):
        rect(p, x, 590, 210, 110)
        rect(p, x, 550 - h + 10, 210, h)


def icon_window(p):
    rounded(p, 30, 20, 700, 640, 60)
    rect_hole(p, 110, 100, 540, 390)


def icon_power(p):
    arc(p, C, 300, 260, 86, 125, 415)
    stroke(p, C, 330, C, 690, 90, cap=False)


# ---- modules: aim and clicks

def icon_aim(p):
    for sx, sy in ((1, 1), (-1, 1), (1, -1), (-1, -1)):
        x, y = C + sx * 290, M + sy * 290
        stroke(p, x, y, x - sx * 150, y, W, cap=True)
        stroke(p, x, y, x, y - sy * 150, W, cap=True)
    disc(p, C, M, 105)


def icon_aura(p):
    disc(p, C, M, 100)
    for a in range(0, 360, 60):
        arc(p, C, M, 215, 66, a + 8, a + 52)
    for a in range(30, 390, 120):
        arc(p, C, M, 330, 62, a + 12, a + 108)


def icon_hit_marker(p):
    # the mark a shooter shows when a shot lands: Trigger Bot clicks when you are on target
    for sx, sy in ((1, 1), (-1, 1), (1, -1), (-1, -1)):
        stroke(p, C + sx * 130, M + sy * 130, C + sx * 290, M + sy * 290, 88)
    disc(p, C, M, 58)


def icon_mouse(p):
    rounded(p, 130, -10, 500, 700, 250)
    rounded_hole(p, 210, 70, 340, 290, 150)
    rect_hole(p, 420, 420, 130, 110)
    rect_hole(p, 210, 350, 340, 62)


def rounded_hole(pen, x, y, w, h, r):
    """A hole with its two lower corners rounded."""
    n = 6
    pts = [(x, y + h), (x, y + r)]
    pts += [(x + r - r * math.cos(math.pi / 2 * i / n), y + r - r * math.sin(math.pi / 2 * i / n)) for i in range(1, n + 1)]
    pts += [(x + w - r + r * math.sin(math.pi / 2 * i / n), y + r - r * math.cos(math.pi / 2 * i / n)) for i in range(1, n + 1)]
    pts += [(x + w, y + h)]
    hole(pen, pts)


def icon_hourglass(p):
    rect(p, 110, 610, 540, 85)
    rect(p, 110, -30, 540, 85)
    polygon(p, [(170, 570), (590, 570), (C + 40, 330), (590, 95), (170, 95), (C - 40, 330)])


def icon_crit(p):
    polygon(p, star_points(310, 290, 320, 95, 4))
    polygon(p, star_points(610, 570, 150, 50, 4))


# ---- modules: knockback and combos

def icon_key_w(p):
    rounded(p, 40, -10, 680, 680, 120)
    hole(p, [(150, 500), (235, 500), (292, 268), (345, 440), (415, 440), (468, 268), (525, 500), (610, 500), (515, 150),
             (430, 150), (C, 312), (330, 150), (245, 150)])


def icon_reset(p):
    arc(p, C, 320, 255, 88, 60, 345)
    head(p, 640, 610, 62, 270)


def icon_pushback(p):
    # a push that stops at a wall
    stroke(p, 30, 335, 330, 335, 110, cap=False)
    head(p, 570, 335, 0, 270)
    rect(p, 620, 20, 100, 630)


def icon_gauge(p):
    arc(p, C, 190, 300, 90, -8, 188)
    stroke(p, C, 190, 555, 420, 80)
    disc(p, C, 190, 82)


def icon_flick(p):
    polyline(p, [(150, 10), (150, 400), (450, 400)], 100)
    head(p, 740, 400, 0, 300)


# ---- modules: crystals and anchors

def icon_crystal(p):
    polygon(p, diamond(C, 420, 290, 290))
    hole(p, diamond(C, 420, 175, 175))
    polygon(p, diamond(C, 420, 95, 95))
    rect(p, 130, -10, 500, 95)


def icon_crystal_hit(p):
    polygon(p, diamond(490, 460, 250, 250))
    hole(p, diamond(490, 460, 125, 125))
    sword(p, 20, -10, 390, 360, 84)


def respawn_anchor(pen, cx, cy, r):
    """A respawn anchor as a block seen from a corner, r from its middle to its side, with the portal on top."""
    h, g = r * 0.54, r * 0.075  # half the height of the top face; half the gap between the faces
    top = cy + r * 0.52
    polygon(pen, diamond(cx, top, r, h))
    hole(pen, diamond(cx, top, r * 0.66, h * 0.66))
    polygon(pen, diamond(cx, top, r * 0.36, h * 0.36))
    for side in (-1, 1):
        edge, middle = cx + side * r, cx + side * g
        polygon(pen, [(edge, top - g * 2), (middle, top - h - g * 2), (middle, top - h - r * 0.98),
                      (edge, top - r * 0.98)])


def icon_anchor(p):
    respawn_anchor(p, C, 345, 345)


def icon_anchor_safe(p):
    # the same block, cut out of a shield
    r, y = 190, 345
    polygon(p, shield_points(C, 340, 1.05))
    top = y + r * 0.52
    hole(p, [(C, top + r * 0.75), (C + r * 1.17, top + r * 0.1), (C + r * 1.17, top - r * 1.08), (C, top - r * 1.75),
             (C - r * 1.17, top - r * 1.08), (C - r * 1.17, top + r * 0.1)])
    respawn_anchor(p, C, y, r)


def icon_wrench(p):
    stroke(p, 110, 60, 450, 400, 130)
    arc(p, 530, 480, 160, 110, 85, 365)


# ---- modules: mace, axe and spear

def icon_mace(p):
    stroke(p, 60, 0, 400, 340, 92)
    disc(p, 500, 440, 175)
    for a in range(0, 360, 45):
        r = math.radians(a)
        x, y = 500 + 180 * math.cos(r), 440 + 180 * math.sin(r)
        stroke(p, 500, 440, x, y, 92)


def icon_slam(p):
    rect(p, 320, 430, 120, 270)
    head(p, C, 160, 270, 290)
    rect(p, 40, -10, 680, 85)
    stroke(p, 150, 150, 70, 270, 66)
    stroke(p, 610, 150, 690, 270, 66)


def icon_shield_split(p):
    left = [(-300, 250), (-150, 285), (-40, 330), (-100, 170), (-10, 60), (-110, -70), (-40, -190), (-70, -290),
            (-170, -215), (-250, -120), (-300, 10)]
    right = [(40, 340), (150, 285), (300, 250), (300, 10), (250, -120), (170, -215), (20, -335), (60, -190), (-15, -70),
             (90, 60), (0, 170)]
    polygon(p, [(C + x - 12, 335 + y) for x, y in left])
    polygon(p, [(C + x + 12, 335 + y) for x, y in right])


def icon_spear(p):
    stroke(p, 50, 0, 500, 450, 72)
    stroke(p, 370, 510, 560, 320, 66)
    polygon(p, [(740, 690), (700, 470), (590, 400), (450, 540), (520, 650)])


def icon_swap(p):
    stroke(p, 60, 480, 480, 480, 92, cap=False)
    head(p, 740, 480, 0, 280)
    stroke(p, 280, 160, 700, 160, 92, cap=False)
    head(p, 20, 160, 180, 280)


def icon_wind(p):
    for y, x, r, up in ((440, 420, 115, True), (290, 560, 105, True), (140, 380, 100, False)):
        stroke(p, 30, y, x, y, 78, cap=False)
        if up:
            arc(p, x, y + r, r, 78, -92, 170)
        else:
            arc(p, x, y - r, r, 78, 92, -150)


# ---- modules: defense

def icon_totem(p):
    rounded(p, 230, 380, 300, 320, 60)
    rect_hole(p, 290, 510, 62, 62)
    rect_hole(p, 408, 510, 62, 62)
    polygon(p, [(20, 370), (740, 370), (690, 230), (530, 230), (470, -10), (290, -10), (230, 230), (70, 230)])


def icon_double_tap(p):
    disc(p, 210, 330, 150)
    disc(p, 550, 330, 150)
    hole(p, [(75, 40), (0, 115), (610, 690), (685, 615)])
    stroke(p, 110, 60, 650, 600, 74)


def icon_shield(p):
    polygon(p, shield_points(C, 340, 1.05))


def icon_crystal_off(p):
    polygon(p, diamond(C, 340, 330, 330))
    hole(p, diamond(C, 340, 215, 215))
    stroke(p, 110, 60, 650, 620, 86)


def icon_fireball(p):
    disc(p, 280, 230, 240)
    ellipse(p, 280, 230, 110, 110, clockwise=False)
    for x1, y1, x2, y2 in ((330, 560, 440, 670), (505, 435, 690, 620), (590, 270, 700, 380)):
        stroke(p, x1, y1, x2, y2, 84)


def icon_swords(p):
    sword(p, 70, -10, 700, 660, 84)
    sword(p, 690, -10, 60, 660, 84)


# ---- modules: healing, pearls and throwables

def icon_potion(p):
    rect(p, 250, 610, 260, 85)
    rect(p, 300, 440, 160, 190)
    disc(p, C, 230, 250)
    hole(p, [(225, 300), (535, 300), (520, 360), (440, 410), (320, 410), (240, 360)])


def icon_heart(p):
    disc(p, 220, 455, 185)
    disc(p, 540, 455, 185)
    polygon(p, [(62, 360), (C, 520), (698, 360), (C, -10)])


def icon_pearl(p):
    disc(p, C, 335, 340)
    ellipse(p, C, 335, 235, 235, clockwise=False)
    ellipse(p, 330, 285, 175, 175)
    ellipse(p, 270, 330, 60, 60, clockwise=False)


def icon_catch(p):
    disc(p, C, 520, 165)
    arc(p, C, 360, 300, 96, 185, 355)


def icon_rod(p):
    # a fishing rod with its line and bobber
    stroke(p, 50, 10, 560, 650, 84)
    stroke(p, 560, 650, 640, 610, 60, cap=False)
    stroke(p, 640, 640, 640, 300, 44, cap=False)
    disc(p, 640, 220, 100)


# ---- modules: packets

def icon_sword(p):
    sword(p, 60, 0, 710, 650, 118)


def icon_rewind(p):
    head(p, 20, M, 180, 350)
    head(p, 370, M, 180, 350)


def icon_signal(p):
    for i, h in enumerate((180, 340, 510, 690)):
        rect(p, 40 + i * 180, 0, 130, h)


def icon_snowflake(p):
    for a in (90, 30, 150):
        r = math.radians(a)
        dx, dy = 340 * math.cos(r), 340 * math.sin(r)
        stroke(p, C - dx, M - dy, C + dx, M + dy, 70, cap=False)
    for a in range(30, 390, 60):
        r = math.radians(a)
        x, y = C + 180 * math.cos(r), M + 180 * math.sin(r)
        for s in (50, -50):
            b = math.radians(a + s)
            stroke(p, x, y, x + 120 * math.cos(b), y + 120 * math.sin(b), 58, cap=False)


def icon_ghost(p):
    n = 12
    top = [(C - 290 * math.cos(math.pi * i / n), 400 + 290 * math.sin(math.pi * i / n)) for i in range(n + 1)]
    polygon(p, top + [(670, -20), (575, 80), (477, -20), (C, 80), (283, -20), (185, 80), (90, -20)])
    ellipse(p, 275, 400, 66, 80, clockwise=False)
    ellipse(p, 485, 400, 66, 80, clockwise=False)


# ---- modules: movement

def icon_bucket(p):
    arc(p, C, 430, 250, 66, 0, 180)
    polygon(p, [(60, 450), (700, 450), (610, -20), (150, -20)])
    hole(p, [(160, 365), (600, 365), (585, 290), (175, 290)])


def icon_stairs(p):
    polygon(p, [(20, 0), (20, 210), (260, 210), (260, 420), (500, 420), (500, 650), (740, 650), (740, 420), (590, 330),
                (590, 330), (500, 210), (350, 120), (260, 0)])


def icon_bolt(p):
    polygon(p, [(470, 710), (110, 290), (340, 290), (270, -30), (650, 420), (410, 420)])


def icon_block_catch(p):
    rect(p, 60, -10, 640, 230)
    head(p, C, 290, 270, 220)
    rect(p, 325, 480, 110, 220)


def icon_void(p):
    ring(p, C, 130, 300, 84, ry=110)
    head(p, C, 710, 90, 260)
    rect(p, 322, 130, 116, 330)


def icon_wings(p):
    left = [(345, 640), (345, 330), (290, 40), (190, -10), (190, 90), (90, 60), (110, 180), (20, 180), (60, 380), (190, 580)]
    polygon(p, left)
    polygon(p, [(760 - x, y) for x, y in left])


# ---- modules: player

def icon_place(p):
    rect(p, 330, 60, 410, 540)
    for y, x in ((520, 60), (330, 0), (140, 110)):
        rect(p, x, y - 42, 270 - x, 84)


def icon_anvil(p):
    polygon(p, [(150, 610), (740, 610), (740, 480), (530, 400), (480, 250), (480, 170), (620, 110), (620, 0), (140, 0),
                (140, 110), (280, 170), (280, 260), (200, 380), (20, 480), (20, 550), (150, 550)])


# ---- modules: seeing things

def icon_player_box(p):
    for sx, sy in ((1, 1), (-1, 1), (1, -1), (-1, -1)):
        x, y = C + sx * 320, M + sy * 330
        stroke(p, x, y, x - sx * 100, y, 66)
        stroke(p, x, y, x, y - sy * 100, 66)
    disc(p, C, 465, 105)
    rounded(p, 215, 85, 330, 240, 110)


def icon_bed(p):
    rect(p, 20, 20, 90, 580)
    rect(p, 650, 20, 90, 330)
    rect(p, 20, 150, 720, 130)
    rounded(p, 150, 320, 190, 140, 50)
    rounded(p, 370, 320, 370, 140, 60)


def icon_camera(p):
    rounded(p, 20, 20, 720, 510, 90)
    polygon(p, [(230, 520), (290, 660), (470, 660), (530, 520)])
    ellipse(p, C, 275, 180, 180, clockwise=False)
    disc(p, C, 275, 95)


def icon_sun(p):
    disc(p, C, M, 165)
    for a in range(0, 360, 45):
        r = math.radians(a)
        stroke(p, C + 235 * math.cos(r), M + 235 * math.sin(r), C + 350 * math.cos(r), M + 350 * math.sin(r), 78, cap=False)


def icon_exit(p):
    rect(p, 40, -10, 380, 700)
    rect_hole(p, 126, 76, 208, 528)
    rect_hole(p, 330, 230, 95, 200)
    rect(p, 250, 285, 300, 90)
    head(p, 750, M, 0, 230)


def icon_arc_path(p):
    for x, y, r in ((70, 60, 74), (165, 330, 74), (370, 490, 74)):
        disc(p, x, y, r)
    ring(p, 580, 210, 140, 86)
    disc(p, 580, 210, 48)


def icon_ore(p):
    box(p, 30, -20, 700, 700, 84)
    for x, y, r in ((255, 450, 88), (520, 390, 76), (330, 200, 76)):
        disc(p, x, y, r)


# ---- modules: the world and other people's bases

def icon_seed(p):
    # a world seed is a number
    for x in (190, 440):
        stroke(p, x, 0, x + 130, 680, 96, cap=False)
    for y in (210, 470):
        stroke(p, 50, y, 710, y, 96, cap=False)


def icon_chunks(p):
    for row, cells in enumerate(("101", "110", "011")):
        for col, on in enumerate(cells):
            x, y = 40 + col * 240, 20 + row * 240
            if on == "1":
                rect(p, x, y, 200, 200)
            else:
                box(p, x, y, 200, 200, 52)


def icon_bulb(p):
    disc(p, C, 430, 260)
    polygon(p, [(190, 300), (570, 300), (480, 130), (280, 130)])
    rect(p, 270, 30, 220, 66)
    rect(p, 310, -45, 140, 50)


def icon_pulse(p):
    polyline(p, [(20, 310), (190, 310), (290, 590), (440, 60), (550, 310), (740, 310)], 84)


def icon_bricks(p):
    for x, y, w in ((20, 480, 430), (490, 480, 250), (20, 250, 210), (270, 250, 470), (20, 20, 430), (490, 20, 250)):
        rect(p, x, y, w, 190)


def icon_chest(p):
    rounded(p, 30, 380, 700, 270, 110)
    rect(p, 30, 380, 700, 90)
    rect(p, 30, 10, 700, 310)
    rect_hole(p, 305, 200, 150, 120)
    rect(p, 340, 235, 80, 160)


def icon_sheet(p):
    rounded(p, 90, -20, 580, 640, 60)
    rect(p, 250, 580, 260, 120)
    for y in (420, 270, 120):
        rect_hole(p, 190, y, 80, 76)
        rect_hole(p, 320, y, 250, 76)


def icon_pickaxe(p):
    stroke(p, 90, 10, 440, 360, 100)
    arc(p, 270, 190, 400, 110, -8, 98)


def icon_burrow(p):
    for x in (10, 570):
        rect(p, x, 20, 180, 200)
        rect(p, x, 270, 180, 200)
    rect(p, 10, 520, 340, 170)
    rect(p, 400, 520, 350, 170)
    disc(p, 380, 350, 95)
    rounded(p, 270, 20, 220, 200, 70)


def icon_contrast(p):
    ring(p, C, M, 295, W)
    a = [math.radians(d) for d in range(-90, 91, 10)]
    polygon(p, [(C + 295 * math.cos(t), M + 295 * math.sin(t)) for t in a])


def icon_web(p):
    # spokes from the middle, and two rounds of thread sagging in between them
    for a in range(0, 360, 60):
        r = math.radians(a + 30)
        stroke(p, C, M, C + 355 * math.cos(r), M + 355 * math.sin(r), 56, cap=False)
    for radius in (150, 285):
        pts = []
        for a in range(0, 361, 30):
            r = math.radians(a + 30)
            d = radius if a % 60 == 0 else radius * 0.72
            pts.append((C + d * math.cos(r), M + d * math.sin(r)))
        polyline(p, pts, 50)



def _turned(pts, cx, cy, degrees):
    a = math.radians(degrees)
    c, s_ = math.cos(a), math.sin(a)
    return [(cx + (x - cx) * c - (y - cy) * s_, cy + (x - cx) * s_ + (y - cy) * c) for x, y in pts]


def icon_web_trap(p):
    # a cobweb strung over a block: one put down on someone's feet
    cx, cy = C, 410
    for a in range(0, 360, 60):
        r = math.radians(a + 30)
        stroke(p, cx, cy, cx + 300 * math.cos(r), cy + 300 * math.sin(r), 54, cap=False)
    pts = []
    for a in range(0, 361, 30):
        r = math.radians(a + 30)
        d = 220 if a % 60 == 0 else 220 * 0.7
        pts.append((cx + d * math.cos(r), cy + d * math.sin(r)))
    polyline(p, pts, 50)
    rect(p, 40, -20, 680, 110)


def icon_lava(p):
    # a bucket tipped over to the right, pouring a fat drop
    body = _turned([(40, 470), (480, 470), (420, 150), (100, 150)], 260, 310, -115)
    polygon(p, body)
    hole(p, _turned([(130, 400), (390, 400), (375, 330), (145, 330)], 260, 310, -115))
    disc(p, 590, 130, 140)
    polygon(p, [(470, 195), (710, 195), (630, 390)])


def icon_fire_out(p):
    # a flame, struck through
    disc(p, C, 220, 220)
    polygon(p, [(165, 280), (595, 280), (590, 400), (510, 520), (500, 420), (430, 560), (C, 720), (310, 560),
                (220, 480), (170, 380)])
    ellipse(p, C, 200, 95, 100, clockwise=False)
    stroke(p, 90, 30, 670, 650, 86)



def icon_shield_nuke(p):
    # a shield, cracked through, with a burst of hits raining onto it
    polygon(p, shield_points(C, 260, 0.78))
    hole(p, [(C - 30, 470), (C + 40, 330), (C - 40, 250), (C + 30, 60), (C + 70, 60), (C + 10, 250),
             (C + 90, 330), (C + 10, 470)])
    for dx in (-210, 0, 210):
        stroke(p, C + dx, 720, C + dx * 0.8, 600, 70)


# ---- modules: blatant

def icon_lock(p):
    # a padlock: shackle, body, keyhole
    arc(p, C, 430, 170, 78, 0, 180)
    rounded(p, 130, 40, 500, 400, 74)
    ellipse(p, C, 300, 58, 58, clockwise=False)
    hole(p, [(C - 28, 300), (C - 40, 130), (C + 40, 130), (C + 28, 300)])


def icon_flight(p):
    # taking off: an arrow up over a runway line
    polygon(p, [(C, 700), (C + 220, 390), (C + 80, 390), (C + 80, 210), (C - 80, 210), (C - 80, 390), (C - 220, 390)])
    rect(p, 80, 20, 600, 90)


def icon_no_fall(p):
    # a downward arrow crossed out
    rect(p, C - 78, 300, 156, 390)
    polygon(p, [(C, 20), (C - 235, 320), (C + 235, 320)])
    stroke(p, 100, 30, 660, 650, 92)


def icon_speed(p):
    # two chevrons right, like fast-forward
    polyline(p, [(80, 600), (330, 330), (80, 60)], W)
    polyline(p, [(370, 600), (620, 330), (370, 60)], W)


def icon_high_jump(p):
    # two stacked chevrons up
    polyline(p, [(90, 20), (380, 300), (670, 20)], W)
    polyline(p, [(90, 350), (380, 630), (670, 350)], W)


def icon_gear(p):
    # a thin-walled cog: eight teeth around a large hole
    pts = []
    for i in range(8):
        a = math.pi / 4 * i
        for off, rad in ((-0.27, 258), (-0.17, 352), (0.17, 352), (0.27, 258)):
            pts.append((C + rad * math.cos(a + off), 350 + rad * math.sin(a + off)))
    polygon(p, pts)
    ellipse(p, C, 350, 172, 172, clockwise=False)


ICONS = [
    (0xE000, "search", icon_search),
    (0xE001, "close", icon_close),
    (0xE002, "chevron_right", icon_chevron_right),
    (0xE003, "chevron_down", icon_chevron_down),
    (0xE004, "check", icon_check),
    (0xE005, "sliders", icon_sliders),
    (0xE006, "pin", icon_pin),
    (0xE007, "crosshair", icon_crosshair),
    (0xE008, "movement", icon_movement),
    (0xE009, "eye", icon_eye),
    (0xE00A, "player", icon_player),
    (0xE00B, "globe", icon_globe),
    (0xE00C, "radar", icon_radar),
    (0xE00D, "dots", icon_dots),
    (0xE00E, "grid", icon_grid),
    (0xE00F, "drop", icon_drop),
    (0xE010, "logo", icon_logo),
    (0xE011, "plus", icon_plus),
    (0xE012, "flag", icon_flag),
    (0xE013, "info", icon_info),
    (0xE014, "chevron_left", icon_chevron_left),
    (0xE015, "chevron_up", icon_chevron_up),
    (0xE016, "map", icon_map),
    (0xE017, "trash", icon_trash),
    (0xE018, "copy", icon_copy),
    (0xE019, "target", icon_target),
    (0xE01A, "warning", icon_warning),
    (0xE01B, "star", icon_star),
    (0xE01C, "star_outline", icon_star_outline),
    (0xE01D, "panels", icon_panels),
    (0xE01E, "window", icon_window),
    (0xE01F, "power", icon_power),
    (0xE020, "aim", icon_aim),
    (0xE021, "aura", icon_aura),
    (0xE022, "hit_marker", icon_hit_marker),
    (0xE023, "mouse", icon_mouse),
    (0xE024, "hourglass", icon_hourglass),
    (0xE025, "crit", icon_crit),
    (0xE026, "key_w", icon_key_w),
    (0xE027, "reset", icon_reset),
    (0xE028, "pushback", icon_pushback),
    (0xE029, "gauge", icon_gauge),
    (0xE02A, "flick", icon_flick),
    (0xE02B, "crystal", icon_crystal),
    (0xE02C, "crystal_hit", icon_crystal_hit),
    (0xE02D, "anchor", icon_anchor),
    (0xE02E, "anchor_safe", icon_anchor_safe),
    (0xE02F, "wrench", icon_wrench),
    (0xE030, "mace", icon_mace),
    (0xE031, "slam", icon_slam),
    (0xE032, "shield_split", icon_shield_split),
    (0xE033, "spear", icon_spear),
    (0xE034, "swap", icon_swap),
    (0xE035, "wind", icon_wind),
    (0xE036, "totem", icon_totem),
    (0xE037, "double_tap", icon_double_tap),
    (0xE038, "shield", icon_shield),
    (0xE039, "crystal_off", icon_crystal_off),
    (0xE03A, "fireball", icon_fireball),
    (0xE03B, "swords", icon_swords),
    (0xE03C, "potion", icon_potion),
    (0xE03D, "heart", icon_heart),
    (0xE03E, "pearl", icon_pearl),
    (0xE03F, "catch", icon_catch),
    (0xE040, "rod", icon_rod),
    (0xE041, "sword", icon_sword),
    (0xE042, "rewind", icon_rewind),
    (0xE043, "signal", icon_signal),
    (0xE044, "snowflake", icon_snowflake),
    (0xE045, "ghost", icon_ghost),
    (0xE046, "bucket", icon_bucket),
    (0xE047, "stairs", icon_stairs),
    (0xE048, "bolt", icon_bolt),
    (0xE049, "block_catch", icon_block_catch),
    (0xE04A, "void", icon_void),
    (0xE04B, "wings", icon_wings),
    (0xE04C, "place", icon_place),
    (0xE04D, "anvil", icon_anvil),
    (0xE04E, "player_box", icon_player_box),
    (0xE04F, "bed", icon_bed),
    (0xE050, "camera", icon_camera),
    (0xE051, "sun", icon_sun),
    (0xE052, "exit", icon_exit),
    (0xE053, "arc_path", icon_arc_path),
    (0xE054, "ore", icon_ore),
    (0xE055, "seed", icon_seed),
    (0xE056, "chunks", icon_chunks),
    (0xE057, "bulb", icon_bulb),
    (0xE058, "pulse", icon_pulse),
    (0xE059, "bricks", icon_bricks),
    (0xE05A, "chest", icon_chest),
    (0xE05B, "sheet", icon_sheet),
    (0xE05C, "pickaxe", icon_pickaxe),
    (0xE05D, "burrow", icon_burrow),
    (0xE05E, "contrast", icon_contrast),
    (0xE05F, "web", icon_web),
    (0xE060, "web_trap", icon_web_trap),
    (0xE061, "lava", icon_lava),
    (0xE062, "fire_out", icon_fire_out),
    (0xE063, "shield_nuke", icon_shield_nuke),
    (0xE064, "lock", icon_lock),
    (0xE065, "flight", icon_flight),
    (0xE066, "no_fall", icon_no_fall),
    (0xE067, "speed", icon_speed),
    (0xE068, "high_jump", icon_high_jump),
    (0xE069, "gear", icon_gear),
]


# ---------------------------------------------------------------------------------------------------- build

def add_icons(font):
    """Draws every icon into the font, replacing the ones it already has."""
    glyf = font["glyf"]
    hmtx = font["hmtx"]
    order = list(font.getGlyphOrder())
    for code, name, draw in ICONS:
        gname = "icon_" + name
        pen = TTGlyphPen(None)
        draw(pen)
        glyph = pen.glyph()
        glyf.glyphs[gname] = glyph
        if gname not in order:
            order.append(gname)
        glyph.recalcBounds(glyf)
        hmtx.metrics[gname] = (ICON_ADVANCE, getattr(glyph, "xMin", 0))
        for table in font["cmap"].tables:
            if table.isUnicode():
                table.cmap[code] = gname
    font.setGlyphOrder(order)
    glyf.glyphOrder = order
    font["maxp"].numGlyphs = len(order)
    if "post" in font:
        font["post"].formatType = 2.0
        font["post"].extraNames = []
        font["post"].mapping = {}


def redraw(out: Path, style: str):
    """Redraws the icons in a font this script built before, leaving its letters as they are."""
    path = out / f"ErebusSans-{style}.ttf"
    font = TTFont(path)
    add_icons(font)
    font.save(path)
    print(f"redrew {len(ICONS)} icons in {path} ({path.stat().st_size // 1024} KB)")


def build(src: Path, out: Path, style: str):
    font = TTFont(src)

    # tabular digits by default: point the digit code points at the .tf glyphs
    cmap = font.getBestCmap()
    names = set(font.getGlyphOrder())
    digit_names = ["zero", "one", "two", "three", "four", "five", "six", "seven", "eight", "nine"]
    for table in font["cmap"].tables:
        if not table.isUnicode():
            continue
        for i, name in enumerate(digit_names):
            if name + ".tf" in names and (0x30 + i) in table.cmap:
                table.cmap[0x30 + i] = name + ".tf"

    opts = subset.Options()
    opts.layout_features = ["kern", "liga", "calt", "ccmp", "locl", "case"]
    opts.name_IDs = ["*"]
    opts.notdef_outline = True
    opts.glyph_names = True
    sub = subset.Subsetter(opts)
    sub.populate(unicodes=UNICODES)
    sub.subset(font)

    add_icons(font)

    family = "Erebus Sans"
    ps = "ErebusSans-" + style
    name = font["name"]
    for rec in list(name.names):
        if rec.nameID in (16, 17, 21, 22, 25):
            name.removeNames(nameID=rec.nameID)
    for nid, value in {
        1: family,
        2: style,
        3: f"{ps};erebus",
        4: f"{family} {style}",
        6: ps,
        5: "Version 1.000; derived from Geist",
        10: "Erebus Sans: UI font for the Erebus client, derived from Geist by Vercel. "
            "Subset, tabular figures by default, added UI icons in the Private Use Area.",
    }.items():
        name.setName(value, nid, 3, 1, 0x409)
        name.setName(value, nid, 1, 0, 0)

    out.mkdir(parents=True, exist_ok=True)
    path = out / f"{ps}.ttf"
    font.save(path)
    print(f"wrote {path} ({path.stat().st_size // 1024} KB, {len(order)} glyphs)")


def main():
    if len(sys.argv) == 3 and sys.argv[1] == "--icons":
        for style in STYLES:
            redraw(Path(sys.argv[2]), style)
        return
    if len(sys.argv) != 3:
        print(__doc__)
        sys.exit(1)
    src_dir, out_dir = Path(sys.argv[1]), Path(sys.argv[2])
    for style, file in STYLES.items():
        build(src_dir / file, out_dir, style)


if __name__ == "__main__":
    main()
