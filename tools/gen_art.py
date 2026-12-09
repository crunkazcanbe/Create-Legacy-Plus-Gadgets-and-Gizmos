#!/usr/bin/env python3
"""Create Legacy+: Gadgets & Gizmos - ALL art (textures, block models, blockstates, item models).

Every pixel and every model here is our own, drawn with PIL in a Create-mod palette (dark blackstone casings, copper,
brass, iron, green circuits). Nothing is copied/traced from Create Aeronautics: Gadgets & Gizmos (ARR). Some models
reference Create Legacy+'s own MIT textures (create:block/andesite_casing, brass_casing).

Deterministic. Run from anywhere:  python3 tools/gen_art.py
"""
import json
import math
import os
import random

from PIL import Image, ImageDraw

HERE = os.path.dirname(os.path.abspath(__file__))
ROOT = os.path.join(HERE, '..', 'src', 'main', 'resources', 'assets', 'createlegacygizmos')
CREATE_TEX = os.path.expanduser('~/mc-mods/create-legacy/src/main/resources/assets/create/textures')
MODID = 'createlegacygizmos'
SHEET = os.path.expanduser('~/Pictures/CreateGizmos/art_sheet.png')

# ------------------------------------------------------------------ palettes (dark -> light)
BS = [(20, 19, 24), (31, 29, 36), (42, 40, 48), (56, 54, 63), (78, 75, 86)]
CU = [(96, 46, 30), (138, 74, 48), (178, 94, 62), (204, 110, 72), (228, 140, 94), (246, 182, 130)]
IRON = [(46, 48, 52), (72, 76, 82), (104, 108, 114), (140, 144, 150), (186, 190, 196)]
BR = [(100, 68, 30), (150, 110, 50), (178, 140, 62), (214, 174, 84), (238, 204, 112)]
AND = [(70, 74, 72), (104, 108, 104), (130, 135, 132), (154, 164, 157), (176, 186, 178)]
WOOD = [(72, 46, 26), (104, 70, 40), (140, 98, 58), (172, 126, 78), (198, 152, 98)]
GR = [(24, 60, 30), (61, 138, 63), (92, 176, 76), (126, 211, 106), (190, 242, 160)]
TEAL = [(14, 48, 54), (26, 92, 98), (42, 144, 146), (92, 204, 192), (180, 246, 236)]
GLOW = [(120, 40, 10), (214, 96, 20), (250, 160, 40), (255, 222, 110), (255, 250, 210)]
NAVY = [(14, 18, 40), (26, 34, 70), (40, 52, 104), (62, 78, 140), (96, 116, 180)]
RED = [(90, 20, 20), (150, 36, 34), (200, 56, 48), (236, 96, 80)]
BLUE = [(20, 36, 96), (36, 70, 170), (60, 110, 220), (120, 170, 250)]
CYAN = [(10, 70, 90), (30, 150, 170), (80, 220, 230), (190, 250, 255)]
PAPER = [(150, 140, 120), (200, 192, 170), (230, 224, 204), (248, 244, 232)]
OUT = (16, 14, 20, 255)

TEXTURES = {}   # rel path -> Image (for the contact sheet)


def c4(c):
    return tuple(c[:3]) + (255,)


def shade(c, k):
    return tuple(max(0, min(255, int(v * k))) for v in c[:3]) + (255,)


def new(fill=(0, 0, 0, 0), w=16, h=16):
    img = Image.new('RGBA', (w, h), c4(fill) if len(fill) == 3 else fill)
    return img, ImageDraw.Draw(img)


def rect(d, x0, y0, x1, y1, c):
    """inclusive pixel rect"""
    d.rectangle([x0, y0, x1, y1], fill=c4(c))


def px(img, x, y, c):
    if 0 <= x < img.width and 0 <= y < img.height:
        img.putpixel((x, y), c4(c))


def noise(img, amt=6, seed=1, box=None):
    rnd = random.Random(seed)
    p = img.load()
    x0, y0, x1, y1 = box or (0, 0, img.width - 1, img.height - 1)
    for y in range(y0, y1 + 1):
        for x in range(x0, x1 + 1):
            r, g, b, a = p[x, y]
            if a == 0:
                continue
            k = rnd.randint(-amt, amt)
            p[x, y] = (max(0, min(255, r + k)), max(0, min(255, g + k)), max(0, min(255, b + k)), a)


def outline(img, c=OUT):
    """dark 1px outline around every opaque pixel (item sprites)"""
    src = img.copy().load()
    for y in range(img.height):
        for x in range(img.width):
            if src[x, y][3]:
                continue
            for dx, dy in ((1, 0), (-1, 0), (0, 1), (0, -1)):
                xx, yy = x + dx, y + dy
                if 0 <= xx < img.width and 0 <= yy < img.height and src[xx, yy][3] and src[xx, yy][:3] != c[:3]:
                    img.putpixel((x, y), c)
                    break


def circle(img, cx, cy, r, c, r_in=-1):
    for y in range(img.height):
        for x in range(img.width):
            dd = math.hypot(x + 0.5 - cx, y + 0.5 - cy)
            if r_in < dd <= r:
                img.putpixel((x, y), c4(c))


def bevel(d, x0, y0, x1, y1, pal, hi=4, lo=1):
    rect(d, x0, y0, x1, y0, pal[hi])
    rect(d, x0, y0, x0, y1, pal[hi])
    rect(d, x0, y1, x1, y1, pal[lo])
    rect(d, x1, y0, x1, y1, pal[lo])


def casing(pal, seed, rivets=True):
    """Create-style casing: dark outline, 2px bevelled frame, recessed noisy panel, corner rivets"""
    img, d = new(pal[2])
    noise(img, 5, seed)
    rect(d, 1, 1, 14, 2, pal[3]); rect(d, 1, 13, 14, 14, pal[3]); rect(d, 1, 1, 2, 14, pal[3]); rect(d, 13, 1, 14, 14, pal[3])
    rect(d, 1, 1, 14, 1, pal[4]); rect(d, 1, 1, 1, 14, pal[4])
    rect(d, 1, 14, 14, 14, pal[1]); rect(d, 14, 1, 14, 14, pal[1])
    rect(d, 3, 3, 12, 3, pal[1]); rect(d, 3, 3, 3, 12, pal[1])
    d.rectangle([0, 0, 15, 15], outline=c4(pal[0]))
    if rivets:
        for x, y in ((2, 2), (13, 2), (2, 13), (13, 13)):
            px(img, x, y, pal[4] if pal is not BS else IRON[3])
    return img


def metal(pal, seed, vertical=False):
    """plain brushed metal (brass/copper/iron) with soft streaks"""
    img, d = new(pal[2])
    rnd = random.Random(seed)
    for i in range(16):
        k = rnd.choice([1, 2, 2, 3])
        if vertical:
            rect(d, i, 0, i, 15, pal[k])
        else:
            rect(d, 0, i, 15, i, pal[k])
    noise(img, 4, seed + 7)
    rect(d, 0, 0, 15, 0, pal[4]); rect(d, 0, 15, 15, 15, pal[0])
    return img


def save_tex(img, rel):
    p = os.path.join(ROOT, 'textures', rel + '.png')
    os.makedirs(os.path.dirname(p), exist_ok=True)
    img.save(p)
    TEXTURES[rel] = img


def save_json(obj, rel):
    p = os.path.join(ROOT, rel)
    os.makedirs(os.path.dirname(p), exist_ok=True)
    with open(p, 'w') as f:
        json.dump(obj, f, indent=2)
        f.write('\n')


# ================================================================== TEXTURES: shared
def tex_shared():
    save_tex(casing(BS, 11), 'blocks/blackstone_casing')
    save_tex(metal(CU, 12), 'blocks/copper')
    save_tex(metal(BR, 13), 'blocks/brass')
    save_tex(metal(IRON, 14), 'blocks/iron')
    save_tex(casing(IRON, 15), 'blocks/iron_casing')

    # socket: dark recess with an iron collar (seen through shaft holes / under sockets)
    img, d = new(BS[0])
    circle(img, 8, 8, 6, IRON[1]); circle(img, 8, 8, 5, IRON[3]); circle(img, 8, 8, 4, BS[1]); circle(img, 8, 8, 3, BS[0])
    rect(d, 0, 0, 15, 0, BS[1]); rect(d, 0, 0, 0, 15, BS[1])
    save_tex(img, 'blocks/socket')

    # blackstone alloy block: 4 big plates
    img, d = new(BS[2])
    noise(img, 5, 21)
    for ox in (0, 8):
        for oy in (0, 8):
            bevel(d, ox, oy, ox + 7, oy + 7, BS, 4, 0)
            rect(d, ox + 1, oy + 1, ox + 6, oy + 1, BS[3])
            px(img, ox + 2, oy + 2, IRON[2]); px(img, ox + 5, oy + 5, BS[1])
    save_tex(img, 'blocks/blackstone_alloy_block')


# ================================================================== TEXTURES: propulsion
def tex_propulsion():
    # copper exhaust bell top: rim, bright ring, deep exhaust throat with ember
    img, d = new(CU[1])
    circle(img, 8, 8, 8.2, CU[1]); circle(img, 8, 8, 7, CU[3]); circle(img, 8, 8, 5.6, CU[4], 4.6)
    circle(img, 8, 8, 4.6, BS[1]); circle(img, 8, 8, 3.4, BS[0]); circle(img, 8, 8, 1.6, (70, 30, 18))
    for x, y in ((4, 3), (3, 4), (5, 2)):
        px(img, x, y, CU[5])
    save_tex(img, 'blocks/thruster_top')

    # copper bell side: ridged rings
    img, d = new(CU[2])
    for y in range(16):
        rect(d, 0, y, 15, y, [CU[4], CU[3], CU[2], CU[2], CU[1]][y % 5] if y not in (0, 15) else (CU[5] if y == 0 else CU[0]))
    noise(img, 4, 31)
    for y in range(16):
        px(img, 3, y, CU[4]); px(img, 12, y, CU[1])
    save_tex(img, 'blocks/thruster_bell')

    # thruster body side: blackstone casing with a copper heat band near the top and vents
    img = casing(BS, 32)
    d = ImageDraw.Draw(img)
    for x in range(4, 12, 2):
        rect(d, x, 5, x, 10, BS[0]); px(img, x + 1, 5, BS[3])
    rect(d, 3, 11, 12, 11, CU[2]); rect(d, 3, 12, 12, 12, CU[1])
    save_tex(img, 'blocks/thruster_side')

    # iron bracket (back) face
    img = casing(IRON, 33)
    d = ImageDraw.Draw(img)
    rect(d, 5, 5, 10, 10, IRON[1]); rect(d, 6, 6, 9, 9, BS[1])
    for x, y in ((4, 4), (11, 4), (4, 11), (11, 11)):
        px(img, x, y, BS[0])
    save_tex(img, 'blocks/thruster_bracket')

    # beam thruster lens top: dark frame, brass rim, orange glowing core
    img = casing(BS, 34, rivets=False)
    circle(img, 8, 8, 5.8, BR[1]); circle(img, 8, 8, 5, BR[3], 4.2)
    circle(img, 8, 8, 4.2, GLOW[1]); circle(img, 8, 8, 3.2, GLOW[2]); circle(img, 8, 8, 2, GLOW[3]); circle(img, 8, 8, 1, GLOW[4])
    for x, y in ((1, 1), (14, 1), (1, 14), (14, 14)):
        px(img, x, y, CU[3])
    save_tex(img, 'blocks/beam_top')

    img = casing(BS, 35)
    d = ImageDraw.Draw(img)
    rect(d, 4, 4, 11, 11, BS[1])
    for y in (5, 7, 9):
        rect(d, 5, y, 10, y, GLOW[1]); rect(d, 6, y, 9, y, GLOW[2])
    rect(d, 3, 12, 12, 12, CU[2])
    save_tex(img, 'blocks/beam_side')

    # rcs
    img = casing(BS, 36)
    d = ImageDraw.Draw(img)
    for (x0, y0, x1, y1) in ((7, 4, 8, 5), (7, 10, 8, 11), (4, 7, 5, 8), (10, 7, 11, 8)):
        rect(d, x0, y0, x1, y1, IRON[3])
    circle(img, 8, 8, 2, IRON[1]); circle(img, 8, 8, 1, BS[0])
    save_tex(img, 'blocks/rcs_top')
    img = casing(BS, 37)
    d = ImageDraw.Draw(img)
    rect(d, 3, 6, 12, 6, IRON[2])
    save_tex(img, 'blocks/rcs_side')
    img, d = new(IRON[3])
    noise(img, 4, 38)
    bevel(d, 0, 0, 15, 15, IRON, 4, 1)
    circle(img, 8, 8, 5.5, IRON[1]); circle(img, 8, 8, 4.5, BS[1]); circle(img, 8, 8, 3, BS[0])
    save_tex(img, 'blocks/rcs_nozzle')

    # fuel oxidizer: silver cylinder with bands and a gauge
    img, d = new(IRON[3])
    shadecol = [1, 2, 3, 3, 4, 4, 4, 3, 3, 3, 3, 2, 2, 2, 1, 1]
    for x in range(16):
        rect(d, x, 0, x, 15, IRON[shadecol[x]])
    noise(img, 3, 41)
    for y in (2, 13):
        rect(d, 0, y, 15, y + 1, IRON[1]); rect(d, 0, y, 15, y, IRON[2])
    circle(img, 8, 8, 3.2, BR[2]); circle(img, 8, 8, 2.4, PAPER[3])
    px(img, 8, 8, RED[1]); px(img, 9, 7, RED[2]); px(img, 10, 6, RED[2])
    rect(d, 7, 11, 8, 12, BR[1])
    save_tex(img, 'blocks/oxidizer_side')
    img, d = new(IRON[2])
    circle(img, 8, 8, 8, IRON[1]); circle(img, 8, 8, 7, IRON[3]); circle(img, 8, 8, 5, IRON[2])
    circle(img, 8, 8, 3, RED[1]); circle(img, 8, 8, 2, RED[2], 1); px(img, 7, 7, IRON[3]); px(img, 8, 8, IRON[3])
    save_tex(img, 'blocks/oxidizer_top')


# ================================================================== TEXTURES: control
def screen(img, x0, y0, x1, y1, pal, seed, graph=True):
    d = ImageDraw.Draw(img)
    rect(d, x0, y0, x1, y1, pal[0])
    for y in range(y0 + 1, y1, 2):
        rect(d, x0, y, x1, y, shade(pal[0], 1.25))
    if graph:
        rnd = random.Random(seed)
        h = (y0 + y1) // 2
        for x in range(x0 + 1, x1):
            h = max(y0 + 1, min(y1 - 1, h + rnd.choice([-1, 0, 0, 1])))
            px(img, x, h, pal[3])
    px(img, x0 + 1, y0 + 1, pal[4])


def tex_control():
    # contraption controller
    img, d = new(AND[2])
    noise(img, 5, 51)
    bevel(d, 0, 0, 15, 15, AND, 4, 0)
    # side element spans y2..8 -> texture rows 8..14 (vanilla position UVs)
    rect(d, 1, 8, 14, 10, BR[2]); rect(d, 1, 8, 14, 8, BR[4]); rect(d, 1, 10, 14, 10, BR[1])
    for x in (3, 12):
        px(img, x, 12, AND[0])
    save_tex(img, 'blocks/controller_side')
    img, d = new(AND[3])
    noise(img, 5, 52)
    bevel(d, 0, 0, 15, 15, AND, 4, 0)
    rect(d, 1, 1, 14, 2, BR[3]); rect(d, 1, 1, 14, 1, BR[4])
    for x0 in (3, 9):     # handle sockets around pixel (5,9) and (11,9)
        rect(d, x0, 7, x0 + 3, 10, BR[1]); rect(d, x0 + 1, 8, x0 + 2, 9, BS[0])
    rect(d, 7, 12, 8, 13, GR[3]); px(img, 6, 12, RED[2])
    save_tex(img, 'blocks/controller_top')
    img, d = new(BR[2])
    bevel(d, 0, 0, 15, 15, BR, 4, 0)
    screen(img, 2, 2, 13, 13, GR, 53)
    save_tex(img, 'blocks/controller_screen')

    # joystick top + brass socket
    img, d = new(AND[3])
    noise(img, 5, 54)
    bevel(d, 0, 0, 15, 15, AND, 4, 0)
    circle(img, 8, 8, 4.5, BR[1]); circle(img, 8, 8, 3.6, BR[3]); circle(img, 8, 8, 2.2, BS[0])
    for x, y in ((2, 2), (13, 2), (2, 13), (13, 13)):
        px(img, x, y, BR[4])
    save_tex(img, 'blocks/joystick_top')

    # advanced contraption controller
    img = casing(BS, 55)
    d = ImageDraw.Draw(img)
    rect(d, 3, 5, 12, 6, GR[1]); rect(d, 3, 5, 12, 5, GR[3])
    for x in (4, 7, 10):
        px(img, x, 9, GR[3]); px(img, x, 10, BS[0])
    save_tex(img, 'blocks/acc_side')
    img, d = new(GR[1])
    rnd = random.Random(56)
    noise(img, 4, 56)
    for _ in range(7):     # traces
        x, y = rnd.randint(2, 13), rnd.randint(2, 13)
        for _s in range(rnd.randint(3, 7)):
            px(img, x, y, GR[3])
            if rnd.random() < 0.5:
                x = max(1, min(14, x + rnd.choice([-1, 1])))
            else:
                y = max(1, min(14, y + rnd.choice([-1, 1])))
    rect(d, 5, 5, 10, 10, BS[1]); bevel(d, 5, 5, 10, 10, BS, 3, 0)
    for i in range(6, 10, 2):
        px(img, 4, i, BR[3]); px(img, 11, i, BR[3]); px(img, i, 4, BR[3]); px(img, i, 11, BR[3])
    rect(d, 2, 12, 3, 13, BS[1]); px(img, 12, 2, (255, 70, 50)); px(img, 13, 2, GR[4])
    d.rectangle([0, 0, 15, 15], outline=c4(BS[0])); rect(d, 1, 1, 14, 1, BS[3])
    save_tex(img, 'blocks/acc_top')
    img = casing(BS, 57, rivets=False)
    screen(img, 2, 2, 13, 11, GR, 58)
    d = ImageDraw.Draw(img)
    for x in (4, 7, 10):
        rect(d, x, 13, x + 1, 13, BR[3])
    save_tex(img, 'blocks/acc_front')

    # data link
    img, d = new(AND[3])
    noise(img, 4, 59)
    bevel(d, 0, 0, 15, 15, AND, 4, 0)
    rect(d, 4, 4, 11, 11, BS[1]); bevel(d, 4, 4, 11, 11, BS, 3, 0)
    rect(d, 6, 6, 9, 9, BR[2]); rect(d, 7, 7, 8, 8, BS[0])
    px(img, 2, 2, GR[4]); px(img, 13, 2, (255, 70, 50))
    save_tex(img, 'blocks/link_top')

    # double button top: two recesses under the TESR buttons (x 3..7.5 / 8.5..13, z 5.5..10.5)
    img, d = new(AND[3])
    noise(img, 4, 60)
    bevel(d, 0, 0, 15, 15, AND, 4, 0)
    rect(d, 2, 4, 8, 11, BS[1]); rect(d, 8, 4, 13, 11, BS[1]); rect(d, 8, 4, 8, 11, AND[1])
    rect(d, 3, 5, 7, 10, RED[0]); rect(d, 9, 5, 12, 10, BLUE[0])
    rect(d, 2, 13, 13, 13, BR[2])
    save_tex(img, 'blocks/double_button_top')

    # ship control module: blackstone + teal grid
    img = casing(BS, 61)
    d = ImageDraw.Draw(img)
    rect(d, 4, 4, 11, 11, TEAL[0])
    for i in (5, 8, 11):
        rect(d, 4, i, 11, i, TEAL[1]); rect(d, i, 4, i, 11, TEAL[1])
    px(img, 8, 8, TEAL[4]); px(img, 5, 5, TEAL[3]); px(img, 11, 11, TEAL[3])
    save_tex(img, 'blocks/scm_side')
    img = casing(BS, 62)
    screen(img, 3, 3, 12, 8, TEAL, 63)
    d = ImageDraw.Draw(img)
    for i, c in enumerate((TEAL[3], BR[3], RED[2], TEAL[3])):
        rect(d, 3 + i * 3, 10, 4 + i * 3, 11, c)
    save_tex(img, 'blocks/scm_top')

    # ship dock: hazard trim + landing pad
    img = casing(IRON, 64)
    d = ImageDraw.Draw(img)
    for x in range(16):
        for y in range(0, 4):
            px(img, x, y, (236, 190, 40) if ((x + y) // 2) % 2 == 0 else BS[0])
    rect(d, 0, 4, 15, 4, BS[0])
    save_tex(img, 'blocks/dock_side')
    img, d = new(BS[2])
    noise(img, 4, 65)
    for i in range(16):
        for j in (0, 15):
            c = (236, 190, 40) if (i // 2) % 2 == 0 else BS[0]
            px(img, i, j, c); px(img, j, i, c)
    circle(img, 8, 8, 6, (236, 190, 40), 5); circle(img, 8, 8, 5, BS[1])
    rect(d, 6, 5, 6, 10, PAPER[2]); rect(d, 9, 5, 9, 10, PAPER[2]); rect(d, 6, 8, 9, 8, PAPER[2])
    px(img, 13, 2, GR[4]); px(img, 2, 13, GR[4])
    save_tex(img, 'blocks/dock_top')

    # holographic display
    img = casing(IRON, 66)
    d = ImageDraw.Draw(img)
    rect(d, 3, 12, 12, 13, CYAN[1]); rect(d, 3, 12, 12, 12, CYAN[2])   # slab y0..5 -> rows 11..15
    save_tex(img, 'blocks/holo_side')
    img = casing(IRON, 67, rivets=True)
    circle(img, 8, 8, 6, BS[1]); circle(img, 8, 8, 5, BR[2], 4)
    save_tex(img, 'blocks/holo_top')
    img, d = new(CYAN[1])
    circle(img, 8, 8, 8.5, CYAN[1]); circle(img, 8, 8, 6, CYAN[2]); circle(img, 8, 8, 3.5, CYAN[3]); circle(img, 7, 7, 1.2, (255, 255, 255))
    bevel(d, 0, 0, 15, 15, CYAN, 3, 0)
    save_tex(img, 'blocks/holo_lens')

    # acc display: slim frame, dark screen
    img, d = new(BS[1])
    d.rectangle([0, 0, 15, 15], outline=c4(BS[3]))
    rect(d, 1, 1, 14, 14, (12, 16, 18))
    rect(d, 1, 1, 14, 1, (24, 34, 36))
    px(img, 2, 2, TEAL[1]); px(img, 0, 0, BR[3]); px(img, 15, 0, BR[3]); px(img, 0, 15, BR[3]); px(img, 15, 15, BR[3])
    save_tex(img, 'blocks/display_front')

    # universal display adaptor
    img = casing(IRON, 68)
    d = ImageDraw.Draw(img)
    rect(d, 4, 5, 11, 10, BS[1]); bevel(d, 4, 5, 11, 10, BS, 0, 3)
    for x in range(5, 11, 2):
        px(img, x, 7, BR[4]); px(img, x + 1, 8, BR[3])
    save_tex(img, 'blocks/adaptor_side')
    img = casing(IRON, 69)
    d = ImageDraw.Draw(img)
    for x0, y0 in ((4, 4), (9, 4), (4, 9), (9, 9)):
        rect(d, x0, y0, x0 + 2, y0 + 2, BS[1]); px(img, x0 + 1, y0 + 1, CU[4])
    save_tex(img, 'blocks/adaptor_top')


# ================================================================== TEXTURES: actuators / kinetics
def tex_kinetic():
    # servo bearing side: blackstone casing with a green circuit band (top = head side)
    def bearing_side(pal, band, trim, seed):
        img = casing(pal, seed, rivets=False)
        d = ImageDraw.Draw(img)
        rect(d, 1, 1, 14, 4, band[1]); rect(d, 1, 1, 14, 1, band[3]); rect(d, 1, 4, 14, 4, band[0])
        for x in range(2, 14, 3):
            px(img, x, 2, band[3]); px(img, x + 1, 3, band[2])
        rect(d, 1, 12, 14, 13, trim[2]); rect(d, 1, 12, 14, 12, trim[4])
        d.rectangle([0, 0, 15, 15], outline=c4(pal[0]))
        return img
    save_tex(bearing_side(BS, GR, BR, 71), 'blocks/servo_side')
    img, d = new(IRON[2])
    noise(img, 4, 72)
    bevel(d, 0, 0, 15, 15, IRON, 4, 0)
    circle(img, 8, 8, 5, IRON[1]); circle(img, 8, 8, 4, GR[1]); circle(img, 8, 8, 2, GR[3])
    for x, y in ((2, 2), (13, 2), (2, 13), (13, 13), (8, 1), (8, 14), (1, 8), (14, 8)):
        px(img, x, y, BS[0])
    save_tex(img, 'blocks/servo_top')
    save_tex(bearing_side(IRON, BLUE, BR, 73), 'blocks/aileron_side')
    img, d = new(BR[2])
    noise(img, 4, 74)
    bevel(d, 0, 0, 15, 15, BR, 4, 0)
    circle(img, 8, 8, 5, BR[1]); circle(img, 8, 8, 4, BLUE[1]); circle(img, 8, 8, 2, BLUE[3])
    for x, y in ((2, 2), (13, 2), (2, 13), (13, 13)):
        px(img, x, y, BR[0])
    save_tex(img, 'blocks/aileron_top')
    img = casing(BS, 75)
    d = ImageDraw.Draw(img)
    rect(d, 3, 6, 12, 9, IRON[2]); rect(d, 3, 6, 12, 6, IRON[3]); rect(d, 7, 6, 8, 9, BS[1])
    save_tex(img, 'blocks/bearing_bottom')

    # vector bearing: turntable top with arm sockets at x1..3 / x13..15, z 6..9
    img = casing(BS, 76, rivets=False)
    d = ImageDraw.Draw(img)
    circle(img, 8, 8, 6.5, BR[1]); circle(img, 8, 8, 5.5, BR[3], 4.5); circle(img, 8, 8, 4.5, GR[1]); circle(img, 8, 8, 2.5, GR[3]); circle(img, 8, 8, 1, BS[0])
    rect(d, 1, 6, 2, 9, BS[0]); rect(d, 13, 6, 14, 9, BS[0])
    save_tex(img, 'blocks/vector_top')
    img = casing(BS, 77)
    d = ImageDraw.Draw(img)
    rect(d, 1, 9, 14, 10, GR[1]); rect(d, 1, 9, 14, 9, GR[3])
    save_tex(img, 'blocks/vector_side')

    # scissor piston
    img = casing(BS, 78)
    d = ImageDraw.Draw(img)
    rect(d, 1, 1, 14, 4, IRON[2]); rect(d, 1, 1, 14, 1, IRON[4]); rect(d, 1, 4, 14, 4, IRON[1])
    for x in (4, 8, 12):
        px(img, x, 2, BS[0])
    rect(d, 3, 7, 12, 7, BR[2]); rect(d, 3, 10, 12, 10, BR[2])
    for i in range(5):     # little X lattice motif
        px(img, 5 + i, 7 + min(i, 3), IRON[3]); px(img, 10 - i, 7 + min(i, 3), IRON[3])
    save_tex(img, 'blocks/scissor_side')
    img = casing(IRON, 79)
    save_tex(img, 'blocks/scissor_top')

    # smart gearbox / bidirectional gearshift (brass casing faces)
    def brass_box(seed):
        img = casing(BR, seed)
        return img, ImageDraw.Draw(img)
    img, d = brass_box(81)
    rect(d, 5, 5, 10, 10, BS[1]); bevel(d, 5, 5, 10, 10, BS, 0, 3)
    for x, y in ((6, 6), (9, 6), (6, 9), (9, 9)):
        px(img, x, y, GR[2])
    rect(d, 7, 7, 8, 8, GR[4])
    save_tex(img, 'blocks/smart_gearbox_top')
    img, d = brass_box(82)
    rect(d, 4, 4, 11, 11, BS[1])
    for i in range(3):     # red arrow up-right, blue arrow down-left
        px(img, 9 + i - 1, 5 + i, RED[2]); px(img, 9 - i + 1, 5 + i, RED[2])
        px(img, 6 + i - 1, 10 - i, BLUE[2]); px(img, 6 - i + 1, 10 - i, BLUE[2])
    rect(d, 9, 5, 9, 9, RED[3]); rect(d, 6, 6, 6, 10, BLUE[3])
    save_tex(img, 'blocks/bidi_gearshift_top')

    # variable transmission walls: andesite with a dial
    img = casing(AND, 83)
    circle(img, 8, 8, 4.5, BR[2]); circle(img, 8, 8, 3.6, PAPER[3])
    for (x, y) in ((8, 6), (8, 5), (9, 7)):
        px(img, x, y, RED[1])
    for (x, y) in ((5, 8), (11, 8), (8, 11)):
        px(img, x, y, BS[1])
    save_tex(img, 'blocks/transmission_side')

    # ratchet: wooden frame, brass toothed wheel + pawl
    img, d = new(WOOD[2])
    for y in range(16):
        rect(d, 0, y, 15, y, WOOD[[2, 3, 2, 1][y % 4]])
    noise(img, 6, 84)
    bevel(d, 0, 0, 15, 15, WOOD, 4, 0)
    for a in range(12):
        ang = a * math.pi / 6
        px(img, int(round(8 + 5.2 * math.cos(ang) - 0.5)), int(round(8 + 5.2 * math.sin(ang) - 0.5)), BR[3])
    circle(img, 8, 8, 4.6, BR[1]); circle(img, 8, 8, 3.8, BR[3]); circle(img, 8, 8, 1.6, BS[0])
    rect(d, 11, 2, 13, 3, IRON[3]); px(img, 12, 4, IRON[2]); px(img, 11, 4, IRON[1])
    for x, y in ((1, 1), (14, 1), (1, 14), (14, 14)):
        px(img, x, y, IRON[3])
    save_tex(img, 'blocks/ratchet_side')

    # gantry shaft rail
    img, d = new(IRON[2])
    for x in range(16):
        rect(d, x, 0, x, 15, IRON[[1, 3, 4, 3, 2, 2, 2, 1][x % 8]])
    noise(img, 3, 85)
    for y in (3, 11):
        rect(d, 0, y, 15, y, BS[1])
    save_tex(img, 'blocks/gantry_rail')

    # carriage
    img = casing(IRON, 86)
    d = ImageDraw.Draw(img)
    for x0 in (3, 10):
        rect(d, x0, 6, x0 + 2, 9, BS[1]); px(img, x0 + 1, 7, BR[3])
    save_tex(img, 'blocks/carriage_top')

    # claw crate
    img, d = new(WOOD[2])
    for x in range(16):
        rect(d, x, 0, x, 15, WOOD[[2, 3, 3, 2, 1][x % 5]])
    noise(img, 6, 87)
    rect(d, 0, 0, 15, 1, IRON[2]); rect(d, 0, 14, 15, 15, IRON[2]); rect(d, 0, 0, 1, 15, IRON[2]); rect(d, 14, 0, 15, 15, IRON[2])
    rect(d, 0, 0, 15, 0, IRON[4]); rect(d, 0, 15, 15, 15, IRON[0]); rect(d, 0, 0, 0, 15, IRON[3]); rect(d, 15, 0, 15, 15, IRON[0])
    for i in range(2, 14):    # diagonal brace
        px(img, i, i, WOOD[4]); px(img, i + 1, i, WOOD[1])
    for x, y in ((1, 1), (14, 1), (1, 14), (14, 14)):
        px(img, x, y, IRON[4])
    save_tex(img, 'blocks/claw_crate')

    # alternator side: copper coil windings between iron end bars
    img, d = new(CU[2])
    for y in range(16):
        rect(d, 0, y, 15, y, CU[[3, 2, 4, 1][y % 4]])
    noise(img, 4, 88)
    rect(d, 0, 0, 1, 15, IRON[2]); rect(d, 14, 0, 15, 15, IRON[2]); rect(d, 0, 0, 0, 15, IRON[4]); rect(d, 15, 0, 15, 15, IRON[0])
    rect(d, 2, 0, 13, 0, IRON[3]); rect(d, 2, 15, 13, 15, IRON[1])
    save_tex(img, 'blocks/alternator_side')
    img = casing(IRON, 89)
    circle(img, 8, 8, 5, CU[1]); circle(img, 8, 8, 4, CU[3]); circle(img, 8, 8, 2.2, CU[4]); circle(img, 8, 8, 1, BS[0])
    save_tex(img, 'blocks/alternator_top')
    img = casing(IRON, 90)
    d = ImageDraw.Draw(img)
    for y in (4, 11):
        rect(d, 1, y, 14, y + 1, BR[2]); rect(d, 1, y, 14, y, BR[4])
    for x in range(4, 12, 2):
        rect(d, x, 7, x, 8, BS[0])
    save_tex(img, 'blocks/motor_side')
    img = casing(IRON, 91)
    circle(img, 8, 8, 5.5, BS[1])
    for a in range(4):     # fan blades
        ang = a * math.pi / 2 + 0.4
        for r in (1.5, 2.5, 3.5, 4.5):
            px(img, int(8 + r * math.cos(ang)), int(8 + r * math.sin(ang)), IRON[3])
    circle(img, 8, 8, 1.2, BR[3])
    save_tex(img, 'blocks/motor_top')

    # andesite cable
    img, d = new(AND[2])
    noise(img, 4, 92)
    rect(d, 0, 0, 15, 0, AND[4]); rect(d, 0, 15, 15, 15, AND[0])
    rect(d, 0, 7, 15, 8, CU[3]); rect(d, 0, 7, 15, 7, CU[4])
    for x in range(1, 16, 4):
        rect(d, x, 1, x, 14, AND[1])
    save_tex(img, 'blocks/cable_side')
    img, d = new(AND[3])
    bevel(d, 0, 0, 15, 15, AND, 4, 0)
    circle(img, 8, 8, 5, AND[1]); circle(img, 8, 8, 3.5, CU[2]); circle(img, 8, 8, 2, CU[4])
    save_tex(img, 'blocks/cable_end')


# ================================================================== TEXTURES: TESR part sprites
def tex_parts():
    img, d = new(IRON[1])
    for x in range(16):
        rect(d, x, 0, x, 15, [BS[2], IRON[0], IRON[1], IRON[2], IRON[1], IRON[0], BS[2], BS[1]][x % 8])
    noise(img, 3, 101)
    save_tex(img, 'blocks/part/stick')
    img, d = new((224, 224, 224))
    noise(img, 4, 102)
    bevel(d, 0, 0, 15, 15, [(120, 120, 120), (170, 170, 170), (200, 200, 200), (232, 232, 232), (252, 252, 252)], 4, 1)
    circle(img, 6, 6, 2.5, (250, 250, 250))
    save_tex(img, 'blocks/part/knob')
    img = metal(IRON, 103)
    d = ImageDraw.Draw(img)
    for x in range(0, 16, 3):
        rect(d, x, 13, x + 1, 15, IRON[4]); px(img, x + 2, 15, BS[1])
    rect(d, 6, 4, 9, 7, BS[1])
    save_tex(img, 'blocks/part/jaw')
    img = casing(BS, 104)
    d = ImageDraw.Draw(img)
    rect(d, 3, 6, 12, 9, IRON[2]); rect(d, 3, 6, 12, 6, IRON[4])
    save_tex(img, 'blocks/part/yoke')
    img = metal(IRON, 105)
    d = ImageDraw.Draw(img)
    for x in (2, 8, 13):
        circle(img, x + 0.5, 8, 1.6, BS[1])
    save_tex(img, 'blocks/part/scissor_bar')
    save_tex(casing(AND, 106), 'blocks/part/trolley')
    img, d = new(WOOD[3])
    for y in range(16):
        for x in range(16):
            px(img, x, y, [(196, 160, 104), (172, 134, 84), (150, 112, 66), (186, 150, 96)][(x + y) % 4])
    noise(img, 6, 107)
    save_tex(img, 'blocks/part/rope')
    for name, pal in (('button_red', RED), ('button_blue', BLUE)):
        img, d = new(pal[2])
        noise(img, 4, 108)
        bevel(d, 0, 0, 15, 15, pal, 3, 0)
        rect(d, 2, 2, 5, 3, pal[3])
        save_tex(img, 'blocks/part/' + name)
    img, d = new((255, 255, 255))
    save_tex(img, 'blocks/part/screen')


# ================================================================== TEXTURES: items
def item_dome(body, arcs, seed):
    img, d = new()
    for y in range(4, 14):
        for x in range(2, 14):
            if math.hypot(x + 0.5 - 8, (y + 0.5 - 13) * 1.1) <= 8.6 or y >= 11:
                px(img, x, y, body[2])
    for y in range(4, 14):    # shading
        for x in range(2, 14):
            if img.getpixel((x, y))[3]:
                if x + y < 12:
                    px(img, x, y, body[3])
                elif x > 10 or y > 12:
                    px(img, x, y, body[1])
    for r, c in ((7, arcs[1]), (5, arcs[2]), (3, arcs[1])):
        for y in range(4, 13):
            for x in range(2, 14):
                dd = math.hypot(x + 0.5 - 8, y + 0.5 - 12.5)
                if r - 0.5 <= dd < r + 0.5 and y < 12:
                    px(img, x, y, c)
    px(img, 8, 12, arcs[2]); px(img, 7, 12, arcs[2])
    noise(img, 3, seed)
    outline(img)
    return img


def tex_items():
    # thruster lens: dark-green square frame, glass with corner glints
    img, d = new()
    rect(d, 2, 2, 13, 13, (24, 52, 44)); rect(d, 3, 3, 12, 12, (150, 214, 210)); rect(d, 4, 4, 11, 11, (176, 230, 226))
    for x, y in ((4, 4), (5, 4), (4, 5), (11, 11), (10, 11), (11, 10)):
        px(img, x, y, (240, 255, 255))
    for x, y in ((11, 4), (4, 11)):
        px(img, x, y, (120, 190, 190))
    outline(img)
    save_tex(img, 'items/thruster_lens')

    save_tex(item_dome(IRON, CU[1:], 111), 'items/propulsion_upgrade')
    save_tex(item_dome([(150, 70, 20), (210, 110, 30), (240, 150, 50), (255, 196, 90)], [(255, 240, 200), (255, 250, 220), (250, 220, 150)], 112), 'items/smelting_upgrade')
    save_tex(item_dome(BLUE, [(200, 120, 80), (230, 150, 100), (250, 190, 140)], 113), 'items/smoking_upgrade')
    save_tex(item_dome(CYAN, [(20, 60, 70), (230, 255, 255), (160, 240, 250)], 114), 'items/haunting_upgrade')

    # blackstone alloy ingot (own shape: chunky bar seen at an angle)
    img, d = new()
    d.polygon([(2, 9), (6, 5), (14, 5), (10, 9)], fill=c4(BS[4]))
    rect(d, 2, 9, 10, 12, BS[2]); d.polygon([(10, 9), (14, 5), (14, 8), (10, 12)], fill=c4(BS[1]))
    rect(d, 3, 9, 9, 9, (110, 106, 120)); px(img, 7, 6, (120, 116, 130)); px(img, 8, 6, (100, 96, 110))
    outline(img)
    save_tex(img, 'items/blackstone_alloy')
    img, d = new()
    d.polygon([(1, 10), (7, 4), (15, 4), (9, 10)], fill=c4(BS[3]))
    d.polygon([(1, 10), (9, 10), (9, 12), (1, 12)], fill=c4(BS[1]))
    d.polygon([(9, 10), (15, 4), (15, 6), (9, 12)], fill=c4(BS[0]))
    for x, y in ((6, 6), (9, 7), (12, 5)):
        px(img, x, y, BS[4])
    outline(img)
    save_tex(img, 'items/blackstone_sheet')

    # computation mechanism: dark cog disc with green circuit centre
    img, d = new()
    for a in range(8):
        ang = a * math.pi / 4
        cx, cy = 8 + 6 * math.cos(ang), 8 + 6 * math.sin(ang)
        rect(d, int(cx - 1), int(cy - 1), int(cx), int(cy), BS[3])
    circle(img, 8, 8, 5.6, BS[2]); circle(img, 8, 8, 4.4, BR[2]); circle(img, 8, 8, 3.6, GR[1]); circle(img, 8, 8, 1.6, GR[4])
    px(img, 6, 8, GR[3]); px(img, 10, 8, GR[3]); px(img, 8, 6, GR[3])
    outline(img)
    save_tex(img, 'items/computation_mechanism')

    # contraption network linker: andesite handle + copper link coil
    img, d = new()
    for i in range(6):
        rect(d, 3 + i, 12 - i, 4 + i, 13 - i, AND[2 if i % 2 else 3])
    rect(d, 2, 12, 4, 14, BR[2])
    circle(img, 11, 5, 4.2, CU[3], 2.4); circle(img, 11, 5, 3.4, CU[4], 2.6)
    px(img, 11, 5, GR[4]); px(img, 10, 2, CU[5])
    outline(img)
    save_tex(img, 'items/contraption_network_linker')

    # configuration clipboard
    img, d = new()
    rect(d, 3, 2, 13, 15, WOOD[2]); rect(d, 3, 15, 13, 15, WOOD[1])
    rect(d, 4, 4, 12, 14, PAPER[3])
    for y in (7, 9, 11, 13):
        rect(d, 5, y, 11 if y != 13 else 8, y, (120, 140, 170))
    rect(d, 6, 1, 10, 4, BR[3]); rect(d, 6, 1, 10, 1, BR[4]); rect(d, 7, 2, 9, 2, BR[1])
    outline(img)
    save_tex(img, 'items/configuration_clipboard')

    # shipping schedule
    img, d = new()
    rect(d, 3, 2, 12, 14, PAPER[2]); rect(d, 3, 2, 12, 4, (60, 100, 170)); rect(d, 3, 2, 12, 2, (90, 130, 200))
    for y in (6, 8, 10, 12):
        rect(d, 5, y, 6, y, BR[2]); rect(d, 8, y, 11, y, PAPER[0])
    rect(d, 12, 3, 13, 14, PAPER[1]); px(img, 13, 14, PAPER[0])
    outline(img)
    save_tex(img, 'items/shipping_schedule')

    # physics staff: navy shaft, brass band, white tip
    img, d = new()
    for i in range(13):
        x, y = 1 + i, 14 - i
        col = NAVY[2] if i % 3 else NAVY[3]
        if 5 <= i <= 6:
            col = BR[3] if i == 5 else BR[1]
        if i >= 11:
            col = (240, 240, 236)
        if i == 10 or i == 1:
            col = (214, 200, 160)
        px(img, x, y, col); px(img, x + 1, y, shade(col, 0.7))
    px(img, 14, 1, (255, 255, 255)); px(img, 13, 1, (220, 220, 216))
    outline(img)
    save_tex(img, 'items/physics_staff')

    # smart goggles
    img, d = new()
    rect(d, 1, 7, 14, 8, (70, 46, 30))
    for cx in (5, 11):
        circle(img, cx, 8, 3.4, BR[3]); circle(img, cx, 8, 2.3, (90, 200, 120)); px(img, cx - 1, 7, (210, 255, 220))
    rect(d, 7, 7, 8, 8, BR[1])
    outline(img)
    save_tex(img, 'items/smart_goggles')

    # portable contraption controller (remote)
    img, d = new()
    rect(d, 2, 6, 13, 13, AND[3]); rect(d, 2, 12, 13, 13, AND[1]); rect(d, 2, 6, 13, 6, AND[4])
    rect(d, 2, 9, 13, 9, BR[2])
    for x in (4, 10):
        rect(d, x, 3, x + 1, 5, IRON[1]); rect(d, x, 2, x + 1, 2, (230, 230, 230))
    px(img, 7, 7, RED[2]); px(img, 8, 7, BLUE[2]); px(img, 7, 11, GR[3])
    outline(img)
    save_tex(img, 'items/portable_contraption_controller')
    img, d = new()
    rect(d, 1, 4, 14, 14, BS[3]); rect(d, 1, 13, 14, 14, BS[1]); rect(d, 1, 4, 14, 4, BS[4])
    screen(img, 3, 6, 12, 10, GR, 115)
    for x in (3, 6, 9, 12):
        px(img, x, 12, BR[3])
    rect(d, 2, 2, 3, 3, IRON[2]); rect(d, 12, 2, 13, 3, IRON[2])
    outline(img)
    save_tex(img, 'items/portable_advanced_contraption_controller')

    # powered zipline trolley: wheel on top, andesite body, hook below
    img, d = new()
    rect(d, 1, 3, 14, 3, (180, 150, 100))
    circle(img, 8, 4, 3, IRON[3]); circle(img, 8, 4, 1.4, BS[1])
    rect(d, 4, 6, 11, 10, AND[3]); rect(d, 4, 10, 11, 10, AND[1]); rect(d, 5, 7, 10, 7, BR[3]); px(img, 10, 9, GR[4])
    rect(d, 7, 11, 8, 13, IRON[2]); rect(d, 5, 13, 7, 14, IRON[3]); px(img, 5, 12, IRON[3])
    outline(img)
    save_tex(img, 'items/powered_zipline')

    # entity launcher: grapple gun
    img, d = new()
    for i in range(8):
        rect(d, 5 + i, 9 - i, 6 + i, 10 - i, IRON[2] if i % 2 else IRON[3])
    rect(d, 4, 9, 7, 12, BS[3]); rect(d, 3, 11, 5, 14, WOOD[2]); rect(d, 3, 14, 5, 14, WOOD[1])
    rect(d, 7, 9, 8, 9, BR[3])
    px(img, 13, 1, CU[4]); px(img, 14, 2, CU[4]); px(img, 14, 1, CU[5]); px(img, 12, 1, CU[3]); px(img, 14, 3, CU[3])
    outline(img)
    save_tex(img, 'items/entity_launcher')

    # goggles armor layer (64x32): band around the head, lenses on the front (head front = x 8..15, y 8..15)
    img = Image.new('RGBA', (64, 32), (0, 0, 0, 0))
    d = ImageDraw.Draw(img)
    rect(d, 0, 11, 31, 12, (70, 46, 30)); rect(d, 0, 11, 31, 11, (96, 66, 44))
    for x0 in (8, 12):
        rect(d, x0, 10, x0 + 3, 13, BR[3]); rect(d, x0 + 1, 11, x0 + 2, 12, (90, 200, 120)); px(img, x0 + 1, 11, (210, 255, 220))
    rect(d, 11, 11, 12, 11, BR[1])
    os.makedirs(os.path.join(ROOT, 'textures', 'models', 'armor'), exist_ok=True)
    img.save(os.path.join(ROOT, 'textures', 'models', 'armor', 'smart_goggles_layer_1.png'))
    TEXTURES['models/armor/smart_goggles_layer_1'] = img


# ================================================================== MODELS
FACES = ('north', 'south', 'east', 'west', 'up', 'down')


def T(n):
    return MODID + ':blocks/' + n


def el(frm, to, tex, skip=(), rot=None):
    """element; tex = '#key' or {face: '#key', '*': default}. UVs left to vanilla's position-based default."""
    faces = {}
    for f in FACES:
        if f in skip:
            continue
        t = tex if isinstance(tex, str) else tex.get(f, tex.get('*'))
        if t is None:
            continue
        face = {'texture': t}
        on_edge = {'north': frm[2] == 0, 'south': to[2] == 16, 'west': frm[0] == 0, 'east': to[0] == 16,
                   'down': frm[1] == 0, 'up': to[1] == 16}[f]
        if on_edge:
            face['cullface'] = f
        faces[f] = face
    e = {'from': list(frm), 'to': list(to), 'faces': faces}
    if rot:
        e['rotation'] = rot
    return e


MODELS = {}


def model(name, textures, elements, particle=None):
    tex = dict(textures)
    tex['particle'] = particle or next(iter(textures.values()))
    obj = {'parent': 'block/block', 'textures': tex, 'elements': elements}
    MODELS[name] = obj
    save_json(obj, 'models/block/%s.json' % name)


def dir6(m):
    return {'facing=up': {'model': MODID + ':' + m}, 'facing=down': {'model': MODID + ':' + m, 'x': 180},
            'facing=north': {'model': MODID + ':' + m, 'x': 90}, 'facing=south': {'model': MODID + ':' + m, 'x': 90, 'y': 180},
            'facing=west': {'model': MODID + ':' + m, 'x': 90, 'y': 270}, 'facing=east': {'model': MODID + ':' + m, 'x': 90, 'y': 90}}


def hor4(m):
    return {'facing=north': {'model': MODID + ':' + m}, 'facing=south': {'model': MODID + ':' + m, 'y': 180},
            'facing=west': {'model': MODID + ':' + m, 'y': 270}, 'facing=east': {'model': MODID + ':' + m, 'y': 90}}


def axis3(m):
    """models drawn along Y; x:90 turns Y into Z, then y:90 turns Z into X"""
    return {'axis=y': {'model': MODID + ':' + m}, 'axis=z': {'model': MODID + ':' + m, 'x': 90},
            'axis=x': {'model': MODID + ':' + m, 'x': 90, 'y': 90}}


BLOCK_ITEM = {}


def block(name, variants, item_model):
    save_json({'variants': variants}, 'blockstates/%s.json' % name)
    BLOCK_ITEM[name] = item_model


def back_ring(y0, y1, tex, o=3):
    """4 bars at y0..y1 framing an open square o..16-o (shaft hole / recess)"""
    return [el((0, y0, 0), (16, y1, o), tex), el((0, y0, 16 - o), (16, y1, 16), tex),
            el((0, y0, o), (o, y1, 16 - o), tex), el((16 - o, y0, o), (16, y1, 16 - o), tex)]


def models():
    AC, BC = 'create:block/andesite_casing', 'create:block/brass_casing'

    # 1 thruster: iron bracket (back), blackstone body, copper bell (front/up)
    model('thruster', {'body': T('thruster_side'), 'top': T('blackstone_casing'), 'bell': T('thruster_bell'),
                       'nozzle': T('thruster_top'), 'br': T('thruster_bracket'), 'iron': T('iron')}, [
        el((1, 0, 1), (15, 2, 15), {'*': '#iron', 'down': '#br'}),
        el((0, 2, 0), (16, 12, 16), {'*': '#body', 'down': '#br', 'up': '#top'}),
        el((2, 12, 2), (14, 16, 14), {'*': '#bell', 'up': '#nozzle'}),
    ], T('thruster_side'))
    block('thruster', dir6('thruster'), 'thruster')

    # 2 mini thruster
    model('mini_thruster', {'body': T('blackstone_casing'), 'bell': T('thruster_bell'), 'nozzle': T('thruster_top'),
                            'iron': T('iron'), 'br': T('thruster_bracket')}, [
        el((3, 0, 3), (13, 2, 13), {'*': '#iron', 'down': '#br'}),
        el((4, 2, 4), (12, 9, 12), '#body'),
        el((3, 9, 3), (13, 12, 13), {'*': '#bell', 'up': '#nozzle'}),
    ])
    block('mini_thruster', dir6('mini_thruster'), 'mini_thruster')

    # 3 beam thruster: frame with glowing lens, a raised brass lens ring
    model('beam_thruster', {'side': T('beam_side'), 'top': T('beam_top'), 'br': T('thruster_bracket'), 'brass': T('brass')}, [
        el((0, 0, 0), (16, 15, 16), {'*': '#side', 'up': '#top', 'down': '#br'}),
        el((3, 15, 3), (13, 16, 13), {'*': '#brass', 'up': '#top'}),
    ], T('beam_side'))
    block('beam_thruster', dir6('beam_thruster'), 'beam_thruster')

    # 4 rcs: plate y4..10, skirt legs y0..4 leaving the shaft open, 4 side nozzles
    rcs = [el((1, 4, 1), (15, 10, 15), {'*': '#side', 'up': '#top', 'down': '#socket'})]
    rcs += [el((1, 0, 1), (15, 4, 3), '#side'), el((1, 0, 13), (15, 4, 15), '#side'),
            el((1, 0, 3), (3, 4, 13), '#side'), el((13, 0, 3), (15, 4, 13), '#side')]
    rcs += [el((6, 5, 0), (10, 9, 1), {'*': '#iron', 'north': '#noz'}), el((6, 5, 15), (10, 9, 16), {'*': '#iron', 'south': '#noz'}),
            el((0, 5, 6), (1, 9, 10), {'*': '#iron', 'west': '#noz'}), el((15, 5, 6), (16, 9, 10), {'*': '#iron', 'east': '#noz'})]
    model('rcs_thruster', {'side': T('rcs_side'), 'top': T('rcs_top'), 'socket': T('socket'), 'iron': T('iron'), 'noz': T('rcs_nozzle')}, rcs)
    block('rcs_thruster', {'normal': {'model': MODID + ':rcs_thruster'}}, 'rcs_thruster')

    # 5 fuel oxidizer: tank + valve collar
    model('fuel_oxidizer', {'side': T('oxidizer_side'), 'top': T('oxidizer_top'), 'iron': T('iron')}, [
        el((2, 0, 2), (14, 15, 14), {'*': '#side', 'up': '#top', 'down': '#top'}),
        el((5, 15, 5), (11, 16, 11), {'*': '#iron', 'up': '#top'}),
    ], T('oxidizer_side'))
    block('fuel_oxidizer', {'normal': {'model': MODID + ':fuel_oxidizer'}}, 'fuel_oxidizer')

    # 6 contraption controller: andesite desk, brass rim, screen panel at the back, handle sockets at (5,8,9)/(11,8,9)
    model('contraption_controller', {'base': AC, 'side': T('controller_side'), 'top': T('controller_top'),
                                     'scr': T('controller_screen'), 'brass': T('brass')}, [
        el((0, 0, 0), (16, 2, 16), '#base'),
        el((1, 2, 2), (15, 8, 15), {'*': '#side', 'up': '#top'}),
        el((2, 8, 12), (14, 14, 15), {'*': '#brass', 'north': '#scr'}),
        el((4, 8, 8), (6, 8.5, 10), '#brass'),
        el((10, 8, 8), (12, 8.5, 10), '#brass'),
    ], AC)
    block('contraption_controller', hor4('contraption_controller'), 'contraption_controller')

    # 7 joystick: low base + brass socket ring at (8,5,8)
    model('joystick', {'base': AC, 'top': T('joystick_top'), 'brass': T('brass'), 'sock': T('socket')}, [
        el((2, 0, 2), (14, 3, 14), '#base'),
        el((3, 3, 3), (13, 5, 13), {'*': '#base', 'up': '#top'}),
        el((6, 5, 6), (10, 6, 10), {'*': '#brass', 'up': '#sock'}),
    ], AC)
    block('joystick', hor4('joystick'), 'joystick')

    # 8 advanced contraption controller (full block)
    model('advanced_contraption_controller', {'side': T('acc_side'), 'top': T('acc_top'), 'front': T('acc_front'), 'bot': T('blackstone_casing')}, [
        el((0, 0, 0), (16, 16, 16), {'*': '#side', 'up': '#top', 'north': '#front', 'down': '#bot'}),
    ])
    block('advanced_contraption_controller', hor4('advanced_contraption_controller'), 'advanced_contraption_controller')

    # 9 advanced data link: plate + cap + antenna nub
    model('advanced_data_link', {'base': AC, 'top': T('link_top'), 'body': T('blackstone_casing'), 'iron': T('iron'), 'brass': T('brass')}, [
        el((3, 0, 3), (13, 2, 13), '#base'),
        el((4, 2, 4), (12, 4, 12), {'*': '#body', 'up': '#top'}),
        el((7, 4, 7), (9, 7, 9), '#iron'),
        el((6.5, 7, 6.5), (9.5, 8, 9.5), '#brass'),
    ], AC)
    block('advanced_data_link', dir6('advanced_data_link'), 'advanced_data_link')

    # 10 double button base
    model('double_button', {'base': AC, 'top': T('double_button_top')}, [
        el((2, 0, 4), (14, 4, 12), {'*': '#base', 'up': '#top'}),
    ], AC)
    block('double_button', hor4('double_button'), 'double_button')

    # 11 ship control module / 12 ship dock (full cubes)
    model('ship_control_module', {'side': T('scm_side'), 'top': T('scm_top'), 'bot': T('blackstone_casing')},
          [el((0, 0, 0), (16, 16, 16), {'*': '#side', 'up': '#top', 'down': '#bot'})])
    block('ship_control_module', {'normal': {'model': MODID + ':ship_control_module'}}, 'ship_control_module')
    model('ship_dock', {'side': T('dock_side'), 'top': T('dock_top'), 'bot': T('iron_casing')},
          [el((0, 0, 0), (16, 16, 16), {'*': '#side', 'up': '#top', 'down': '#bot'})])
    block('ship_dock', {'normal': {'model': MODID + ':ship_dock'}}, 'ship_dock')

    # 13 holographic display: projector slab + lens
    model('holographic_display', {'side': T('holo_side'), 'top': T('holo_top'), 'lens': T('holo_lens'), 'brass': T('brass')}, [
        el((1, 0, 1), (15, 5, 15), {'*': '#side', 'up': '#top', 'down': '#top'}),
        el((4, 5, 4), (12, 6, 12), {'*': '#brass', 'up': '#lens'}),
    ], T('holo_side'))
    block('holographic_display', {'normal': {'model': MODID + ':holographic_display'}}, 'holographic_display')

    # 14 acc display: thin panel at the back, screen faces north
    model('acc_display', {'front': T('display_front'), 'body': T('blackstone_casing')}, [
        el((0, 0, 13), (16, 16, 16), {'*': '#body', 'north': '#front'}),
    ], T('blackstone_casing'))
    block('acc_display', hor4('acc_display'), 'acc_display')

    # 15 universal display adaptor
    model('universal_display_adaptor', {'side': T('adaptor_side'), 'top': T('adaptor_top')}, [
        el((1, 1, 1), (15, 15, 15), {'*': '#side', 'up': '#top', 'down': '#top'}),
    ], T('adaptor_side'))
    block('universal_display_adaptor', {'normal': {'model': MODID + ':universal_display_adaptor'}}, 'universal_display_adaptor')

    # 16/17 servo + aileron bearing: Create's bearing layout (4 walls + inner core, head plate on top);
    # assembled = walls/core cut to y12 (Create's TESR then draws the turning plate 12..16)
    for name, side, head in (('servo_bearing', 'servo_side', 'servo_top'), ('aileron_bearing', 'aileron_side', 'aileron_top')):
        for asm, h in (('', 16), ('_assembled', 12)):
            top = '#bot' if asm else '#head'
            model(name + asm, {'side': T(side), 'head': T(head), 'bot': T('bearing_bottom')}, [
                el((0, 0, 0), (16, h, 2), {'*': '#side', 'up': top, 'down': '#bot'}),
                el((0, 0, 14), (16, h, 16), {'*': '#side', 'up': top, 'down': '#bot'}),
                el((0, 0, 2), (2, h, 14), {'east': '#side', 'west': '#side', 'up': top, 'down': '#bot'}),
                el((14, 0, 2), (16, h, 14), {'east': '#side', 'west': '#side', 'up': top, 'down': '#bot'}),
                el((2, 0, 2), (14, h, 14), {'up': top, 'down': '#bot'}),
            ], T(side))
        v = {}
        for asm in ('false', 'true'):
            for k, val in dir6(name + ('_assembled' if asm == 'true' else '')).items():
                v['assembled=%s,%s' % (asm, k)] = val
        block(name, v, name)

    # 18 vector bearing: turntable base + brass collars around the fork-arm sockets
    model('vector_bearing', {'side': T('vector_side'), 'top': T('vector_top'), 'bot': T('bearing_bottom'), 'brass': T('brass')}, [
        el((0, 0, 0), (16, 8, 16), {'*': '#side', 'up': '#top', 'down': '#bot'}),
        el((0.5, 8, 6), (3.5, 9, 6.5), '#brass'), el((0.5, 8, 9.5), (3.5, 9, 10), '#brass'),
        el((12.5, 8, 6), (15.5, 9, 6.5), '#brass'), el((12.5, 8, 9.5), (15.5, 9, 10), '#brass'),
    ], T('vector_side'))
    block('vector_bearing', dir6('vector_bearing'), 'vector_bearing')

    # 19 scissor piston: casing body + top frame with a slot
    model('scissor_piston', {'side': T('scissor_side'), 'top': T('scissor_top'), 'bot': T('bearing_bottom'),
                             'iron': T('iron'), 'sock': T('socket')}, [
        el((0, 0, 0), (16, 12, 16), {'*': '#side', 'up': '#sock', 'down': '#bot'}),
        el((0, 12, 0), (16, 16, 5), {'*': '#side', 'up': '#top', 'south': '#iron'}),
        el((0, 12, 11), (16, 16, 16), {'*': '#side', 'up': '#top', 'north': '#iron'}),
        el((0, 12, 5), (3, 16, 11), {'*': '#side', 'up': '#top', 'east': '#iron'}),
        el((13, 12, 5), (16, 16, 11), {'*': '#side', 'up': '#top', 'west': '#iron'}),
    ], T('scissor_side'))
    block('scissor_piston', dir6('scissor_piston'), 'scissor_piston')

    # 20/21 smart gearbox + bidirectional gearshift: drawn for axis=y (no shafts up/down), recessed holes on the 4 sides
    for name, top in (('smart_gearbox', 'smart_gearbox_top'), ('bidirectional_gearshift', 'bidi_gearshift_top')):
        fr = {'*': '#frame', 'up': '#top', 'down': '#top'}
        model(name, {'top': T(top), 'frame': T('brass'), 'sock': T('socket')}, [
            el((0, 0, 0), (16, 2, 16), fr), el((0, 14, 0), (16, 16, 16), fr),
            el((0, 2, 0), (2, 14, 2), '#frame'), el((14, 2, 0), (16, 14, 2), '#frame'),
            el((0, 2, 14), (2, 14, 16), '#frame'), el((14, 2, 14), (16, 14, 16), '#frame'),
            el((2, 2, 2), (14, 14, 14), {'north': '#sock', 'south': '#sock', 'east': '#sock', 'west': '#sock'}),
        ], T(top))
        block(name, axis3(name), name)

    # 22/23 variable transmission + ratchet cogwheel: drawn for axis=y, holes recessed on top/bottom (Create encased shaft)
    for name, wall in (('variable_transmission', 'transmission_side'),):
        w = {'*': '#wall', 'up': '#rim', 'down': '#rim'}
        model(name, {'wall': T(wall), 'rim': T('iron'), 'sock': T('socket')}, [
            el((0, 0, 0), (16, 16, 2), w), el((0, 0, 14), (16, 16, 16), w),
            el((0, 0, 2), (2, 16, 14), w), el((14, 0, 2), (16, 16, 14), w),
            el((2, 2, 2), (14, 14, 14), {'up': '#sock', 'down': '#sock'}),
        ], T(wall))
        block(name, axis3(name), name)

    # 24 physics gantry shaft: 4 corner rails along Y + mid ties, centre 6..10 free for the shaft
    g = [el((x, 0, z), (x + 3, 16, z + 3), '#rail') for x in (1, 12) for z in (1, 12)]
    g += [el((4, 7, 1), (12, 9, 2), '#brass'), el((4, 7, 14), (12, 9, 15), '#brass'),
          el((1, 7, 4), (2, 9, 12), '#brass'), el((14, 7, 4), (15, 9, 12), '#brass')]
    model('physics_gantry_shaft', {'rail': T('gantry_rail'), 'brass': T('brass')}, g)
    block('physics_gantry_shaft', axis3('physics_gantry_shaft'), 'physics_gantry_shaft')

    # 25 physics gantry carriage: base + brass middle + iron top plate
    model('physics_gantry_carriage', {'base': AC, 'mid': BC, 'top': T('carriage_top'), 'iron': T('iron')}, [
        el((1, 0, 1), (15, 4, 15), '#base'),
        el((3, 4, 3), (13, 8, 13), '#mid'),
        el((1, 8, 1), (15, 10, 15), {'*': '#iron', 'up': '#top'}),
    ], AC)
    block('physics_gantry_carriage', dir6('physics_gantry_carriage'), 'physics_gantry_carriage')

    # 26 claw: wooden crate, iron top plate, rope eye arch, jaw hinge brackets at y 1..3 (jaws hinge at y=2)
    model('claw', {'crate': T('claw_crate'), 'iron': T('iron'), 'top': T('iron_casing')}, [
        el((2, 3, 2), (14, 13, 14), '#crate'),
        el((2, 13, 2), (14, 14, 14), {'*': '#iron', 'up': '#top'}),
        el((6, 14, 7), (7, 15, 9), '#iron'), el((9, 14, 7), (10, 15, 9), '#iron'), el((6, 15, 7), (10, 16, 9), '#iron'),
        el((2, 2, 2), (14, 3, 14), '#iron'),
        el((2, 1, 6), (4, 2, 10), '#iron'), el((12, 1, 6), (14, 2, 10), '#iron'),
    ], T('claw_crate'))
    block('claw', {'normal': {'model': MODID + ':claw'}}, 'claw')

    # 27/28 alternator + motor: back recess ring (shaft hole), body, front cap, two brass terminals
    for name, side, top in (('industrial_alternator', 'alternator_side', 'alternator_top'), ('industrial_motor', 'motor_side', 'motor_top')):
        model(name, {'side': T(side), 'top': T(top), 'ring': T('iron_casing'), 'sock': T('socket'), 'brass': T('brass'), 'iron': T('iron')},
              back_ring(0, 2, '#ring') + [
            el((0, 2, 0), (16, 12, 16), {'*': '#side', 'down': '#sock', 'up': '#iron'}),
            el((1, 12, 1), (15, 15, 15), {'*': '#iron', 'up': '#top'}),
            el((2, 15, 7), (4, 16, 9), '#brass'), el((12, 15, 7), (14, 16, 9), '#brass'),
        ], T(side))
        block(name, dir6(name), name)

    # 29 andesite cable (multipart)
    model('andesite_cable_core', {'side': T('cable_side'), 'end': T('cable_end')}, [el((5, 5, 5), (11, 11, 11), '#end')])
    arms = {'down': ((6, 0, 6), (10, 5, 10)), 'up': ((6, 11, 6), (10, 16, 10)), 'north': ((6, 6, 0), (10, 10, 5)),
            'south': ((6, 6, 11), (10, 10, 16)), 'west': ((0, 6, 6), (5, 10, 10)), 'east': ((11, 6, 6), (16, 10, 10))}
    opp = {'down': 'up', 'up': 'down', 'north': 'south', 'south': 'north', 'west': 'east', 'east': 'west'}
    for side, (a, b) in arms.items():
        model('andesite_cable_' + side, {'side': T('cable_side'), 'end': T('cable_end')},
              [el(a, b, {'*': '#side', side: '#end'}, skip=(opp[side],))])
    mp = [{'apply': {'model': MODID + ':andesite_cable_core'}}]
    mp += [{'when': {s: 'true'}, 'apply': {'model': MODID + ':andesite_cable_' + s}} for s in arms]
    save_json({'multipart': mp}, 'blockstates/andesite_cable.json')
    model('andesite_cable_item', {'side': T('cable_side'), 'end': T('cable_end')}, [
        el((5, 5, 5), (11, 11, 11), '#end'), el((0, 6, 6), (5, 10, 10), {'*': '#side', 'west': '#end'}, skip=('east',)),
        el((11, 6, 6), (16, 10, 10), {'*': '#side', 'east': '#end'}, skip=('west',))])
    BLOCK_ITEM['andesite_cable'] = 'andesite_cable_item'

    # 30 blackstone alloy block
    model('blackstone_alloy_block', {'all': T('blackstone_alloy_block')}, [el((0, 0, 0), (16, 16, 16), '#all')])
    block('blackstone_alloy_block', {'normal': {'model': MODID + ':blackstone_alloy_block'}}, 'blackstone_alloy_block')


# ================================================================== COMPLETION PASS: storage, ship parts, belt wheel, items
def tex_extras():
    # smart vault: blackstone casing, brass band, cyan status lamp; front = vault door with brass wheel
    img = casing(BS, 301)
    d = ImageDraw.Draw(img)
    rect(d, 1, 7, 14, 8, BR[3]); rect(d, 1, 9, 14, 9, BR[1])
    px(img, 12, 4, CYAN[2]); px(img, 12, 5, CYAN[1])
    save_tex(img, 'blocks/smart_vault_side')
    img = casing(BS, 302)
    d = ImageDraw.Draw(img)
    rect(d, 3, 3, 12, 12, BS[1]); bevel(d, 3, 3, 12, 12, BS, 4, 0)
    circle(img, 8, 8, 3.6, BR[3], 2.2); circle(img, 8, 8, 1.2, BR[2])
    for x, y in ((8, 4), (8, 11), (4, 8), (11, 8)):
        px(img, x, y, BR[4])
    px(img, 11, 4, CYAN[3])
    save_tex(img, 'blocks/smart_vault_front')
    img = casing(BS, 303)
    d = ImageDraw.Draw(img)
    rect(d, 4, 4, 11, 11, BR[1]); rect(d, 5, 5, 10, 10, BR[2]); rect(d, 5, 5, 10, 5, BR[4])
    save_tex(img, 'blocks/smart_vault_top')

    # smart tank: blackstone frame around a glass window (cutout), brass ring on top
    img, d = new((0, 0, 0, 0))
    for y in range(16):
        for x in range(16):
            if x < 2 or x > 13 or y < 2 or y > 13:
                px(img, x, y, BS[[2, 3][(x + y) % 2]])
    bevel(d, 0, 0, 15, 15, BS, 4, 0)
    for i in range(3):
        px(img, 4 + i, 10 - i, (220, 235, 240)); px(img, 9 + i, 5 - i if 5 - i > 1 else 2, (200, 220, 230))
    for x, y in ((1, 1), (14, 1), (1, 14), (14, 14)):
        px(img, x, y, BR[3])
    save_tex(img, 'blocks/smart_tank_side')
    img = casing(BS, 304)
    circle(img, 8, 8, 5, BR[3], 3.6); circle(img, 8, 8, 3.6, BS[1])
    save_tex(img, 'blocks/smart_tank_top')

    # smart battery: casing with copper coil bands; front = copper terminal with a plus
    img = casing(BS, 305)
    d = ImageDraw.Draw(img)
    for y in (4, 7, 10):
        rect(d, 3, y, 12, y + 1, CU[[2, 3][y % 2]])
    save_tex(img, 'blocks/smart_battery_side')
    img = casing(BS, 306)
    d = ImageDraw.Draw(img)
    rect(d, 4, 4, 11, 11, CU[1]); rect(d, 5, 5, 10, 10, CU[3])
    rect(d, 7, 5, 8, 10, CU[5]); rect(d, 5, 7, 10, 8, CU[5])
    save_tex(img, 'blocks/smart_battery_front')

    # hull door: riveted blackstone hull plate with a yellow / black edge stripe
    img = casing(BS, 307, rivets=False)
    d = ImageDraw.Draw(img)
    for x in range(16):
        c = BR[3] if (x // 2) % 2 == 0 else BS[0]
        px(img, x, 0, c); px(img, x, 15, c)
    for x in (3, 7, 11):
        px(img, x, 3, IRON[3]); px(img, x, 12, IRON[3])
    rect(d, 7, 5, 8, 10, BS[4])
    save_tex(img, 'blocks/hull_door')
    img = casing(BS, 308)
    save_tex(img, 'blocks/hull_frame')

    # ship coupler: yellow-striped base, brass coupling head
    img = casing(BS, 309)
    d = ImageDraw.Draw(img)
    for i in range(16):
        if (i // 2) % 2 == 0:
            px(img, i, 13, BR[3]); px(img, i, 14, BR[3])
    save_tex(img, 'blocks/ship_coupler_base')
    img = metal(BR, 310)
    d = ImageDraw.Draw(img)
    rect(d, 6, 6, 9, 9, BS[1])
    save_tex(img, 'blocks/ship_coupler_head')

    # belt wheel yoke: dark wood + iron
    img = metal(IRON, 311, vertical=True)
    save_tex(img, 'blocks/belt_yoke')

    # ratchet housing (wood + pawl)
    img, d = new(WOOD[2])
    for y in range(16):
        rect(d, 0, y, 15, y, WOOD[[2, 3, 2, 1][y % 4]])
    noise(img, 5, 312)
    bevel(d, 0, 0, 15, 15, WOOD, 4, 0)
    save_tex(img, 'blocks/ratchet_housing')

    # items
    img, d = new()          # mannequin: little wooden figure on a stand
    for (x0, y0, x1, y1) in ((6, 1, 9, 4), (5, 5, 10, 10), (3, 5, 4, 9), (11, 5, 12, 9), (6, 11, 7, 13), (8, 11, 9, 13)):
        rect(d, x0, y0, x1, y1, WOOD[3])
    rect(d, 5, 5, 10, 5, WOOD[4]); rect(d, 6, 1, 9, 1, WOOD[4]); rect(d, 9, 6, 10, 10, WOOD[2])
    rect(d, 4, 14, 11, 14, BR[2]); rect(d, 7, 10, 8, 13, WOOD[1])
    px(img, 7, 7, BR[3]); px(img, 8, 7, BR[3])
    noise(img, 3, 313)
    outline(img)
    save_tex(img, 'items/player_mannequin')
    img, d = new()          # manifest: paper with item rows + a brass clip
    rect(d, 3, 2, 12, 14, PAPER[2]); rect(d, 3, 2, 12, 2, PAPER[3]); rect(d, 12, 3, 12, 14, PAPER[0])
    for y in (5, 7, 9, 11):
        rect(d, 5, y, 6, y, GR[2] if y < 9 else RED[2]); rect(d, 8, y, 11, y, PAPER[0])
    rect(d, 6, 1, 9, 3, BR[3]); rect(d, 7, 1, 8, 1, BR[4])
    outline(img)
    save_tex(img, 'items/shipping_manifest')
    img, d = new()          # tablet: blackstone slab, cyan screen with bars, brass button
    rect(d, 2, 2, 13, 13, BS[2]); bevel(d, 2, 2, 13, 13, BS, 4, 0)
    screen(img, 4, 4, 11, 10, TEAL, 314)
    rect(d, 7, 12, 8, 12, BR[3])
    outline(img)
    save_tex(img, 'items/smart_tablet')

    # mannequin entity skin (64x64 player layout): varnished wood, brass joints, plain face plate
    img, d = new(WOOD[2], 64, 64)
    rnd = random.Random(315)
    for y in range(64):
        for x in range(64):
            k = [2, 3, 2, 1][(y + rnd.randint(0, 1)) % 4]
            px(img, x, y, WOOD[k])
    noise(img, 4, 316)
    rect(d, 8, 8, 15, 15, WOOD[3]); rect(d, 10, 11, 10, 11, WOOD[0]); rect(d, 13, 11, 13, 11, WOOD[0])   # face: two dots
    for (x0, y0, w) in ((40, 16, 16), (32, 48, 16), (0, 16, 16), (16, 48, 16)):                          # brass elbow / knee bands
        rect(d, x0, y0 + 9, x0 + w - 1, y0 + 9, BR[3])
    rect(d, 16, 20, 39, 20, BR[2]); rect(d, 16, 31, 39, 31, BR[1])                                         # body: collar + belt
    save_tex(img, 'entity/player_mannequin')


def models_extras():
    AC = 'create:block/andesite_casing'
    tv = {'side': T('smart_vault_side'), 'front': T('smart_vault_front'), 'top': T('smart_vault_top')}
    model('smart_vault', tv, [el((0, 0, 0), (16, 16, 16), {'*': '#side', 'north': '#front', 'up': '#top', 'down': '#top'})])
    block('smart_vault', hor4('smart_vault'), 'smart_vault')

    model('smart_tank', {'side': T('smart_tank_side'), 'top': T('smart_tank_top')}, [
        el((1, 0, 1), (15, 16, 15), {'*': '#side', 'up': '#top', 'down': '#top'})])
    block('smart_tank', {'normal': {'model': MODID + ':smart_tank'}}, 'smart_tank')

    model('smart_battery', {'side': T('smart_battery_side'), 'front': T('smart_battery_front'), 'back': T('iron_casing')}, [
        el((0, 0, 0), (16, 16, 16), {'*': '#side', 'up': '#front', 'down': '#back'})])
    block('smart_battery', dir6('smart_battery'), 'smart_battery')

    model('hull_door', {'all': T('hull_door')}, [el((0, 0, 0), (16, 16, 16), '#all')])
    model('hull_door_open', {'f': T('hull_frame')}, [
        el((0, 0, 0), (16, 2, 2), '#f'), el((0, 14, 0), (16, 16, 2), '#f'), el((0, 2, 0), (2, 14, 2), '#f'), el((14, 2, 0), (16, 14, 2), '#f')])
    block('hull_door', {'open=false': {'model': MODID + ':hull_door'}, 'open=true': {'model': MODID + ':hull_door_open'}}, 'hull_door')

    model('ship_coupler', {'base': T('ship_coupler_base'), 'head': T('ship_coupler_head'), 'iron': T('iron')}, [
        el((2, 0, 2), (14, 4, 14), '#base'), el((6, 4, 6), (10, 7, 10), '#iron'),
        el((4, 7, 5), (12, 9, 11), '#head'), el((4, 9, 5), (6, 10, 11), '#head'), el((10, 9, 5), (12, 10, 11), '#head')])
    block('ship_coupler', dir6('ship_coupler'), 'ship_coupler')

    # belt wheel (axis Y): C-shaped iron yoke, the pulley + shaft are drawn turning by the renderer
    model('belt_wheel', {'y': T('belt_yoke')}, [
        el((5, 0, 5), (16, 2, 11), '#y'), el((5, 14, 5), (16, 16, 11), '#y'), el((15, 2, 6), (16, 14, 10), '#y')])
    block('belt_wheel', axis3('belt_wheel'), 'belt_wheel')
    model('belt_wheel_item', {'y': T('belt_yoke'), 'r': T('brass')}, [
        el((5, 0, 5), (16, 2, 11), '#y'), el((5, 14, 5), (16, 16, 11), '#y'), el((15, 2, 6), (16, 14, 10), '#y'),
        el((2, 6, 2), (15, 10, 14), '#r')])
    BLOCK_ITEM['belt_wheel'] = 'belt_wheel_item'

    # ratchet cogwheel (axis Y): open cog (drawn turning) with a wooden pawl housing on one side
    model('ratchet_cogwheel', {'w': T('ratchet_housing'), 'i': T('iron')}, [
        el((14, 3, 5), (16, 13, 11), '#w'), el((13, 10, 7), (14, 11, 9), '#i')])
    block('ratchet_cogwheel', axis3('ratchet_cogwheel'), 'ratchet_cogwheel_item')
    model('ratchet_cogwheel_item', {'w': T('ratchet_housing'), 'i': T('iron'), 'c': T('ratchet_side')}, [
        el((14, 3, 5), (16, 13, 11), '#w'), el((13, 10, 7), (14, 11, 9), '#i'), el((2, 6, 2), (13, 10, 14), '#c')])


ITEMS = ['thruster_lens', 'propulsion_upgrade', 'smelting_upgrade', 'smoking_upgrade', 'haunting_upgrade', 'blackstone_alloy',
         'blackstone_sheet', 'computation_mechanism', 'contraption_network_linker', 'configuration_clipboard', 'shipping_schedule',
         'physics_staff', 'smart_goggles', 'portable_contraption_controller', 'portable_advanced_contraption_controller',
         'powered_zipline', 'entity_launcher', 'player_mannequin', 'shipping_manifest', 'smart_tablet']
HANDHELD = {'smart_tablet', 'physics_staff', 'entity_launcher', 'portable_contraption_controller', 'portable_advanced_contraption_controller', 'contraption_network_linker'}


def item_models():
    for b, m in BLOCK_ITEM.items():
        save_json({'parent': MODID + ':block/' + m}, 'models/item/%s.json' % b)
    for i in ITEMS:
        save_json({'parent': 'item/handheld' if i in HANDHELD else 'item/generated', 'textures': {'layer0': MODID + ':items/' + i}},
                  'models/item/%s.json' % i)


# ================================================================== VALIDATION + CONTACT SHEET
REQUIRED_BLOCKS = ['thruster', 'mini_thruster', 'beam_thruster', 'rcs_thruster', 'fuel_oxidizer', 'contraption_controller', 'joystick',
                   'advanced_contraption_controller', 'advanced_data_link', 'double_button', 'ship_control_module', 'ship_dock',
                   'holographic_display', 'acc_display', 'universal_display_adaptor', 'servo_bearing', 'aileron_bearing',
                   'vector_bearing', 'scissor_piston', 'smart_gearbox', 'bidirectional_gearshift', 'variable_transmission',
                   'ratchet_cogwheel', 'physics_gantry_shaft', 'physics_gantry_carriage', 'claw', 'industrial_alternator', 'smart_vault', 'smart_tank', 'smart_battery', 'hull_door', 'ship_coupler', 'belt_wheel',
                   'industrial_motor', 'andesite_cable', 'blackstone_alloy_block']


def tex_exists(ref):
    ns, path = ref.split(':', 1)
    if ns == MODID:
        return os.path.isfile(os.path.join(ROOT, 'textures', path + '.png'))
    if ns == 'create':
        return os.path.isfile(os.path.join(CREATE_TEX, path + '.png'))
    return True


def touches(a, b):
    """boxes overlap or share a face (closed intervals on all axes)"""
    return all(a['from'][i] <= b['to'][i] and b['from'][i] <= a['to'][i] for i in range(3))


def validate():
    errs = []
    for dirpath, _, files in os.walk(ROOT):
        for f in files:
            if f.endswith('.json'):
                try:
                    json.load(open(os.path.join(dirpath, f)))
                except Exception as e:
                    errs.append('bad json %s: %s' % (f, e))
    for name, m in MODELS.items():
        for k, ref in m['textures'].items():
            if not tex_exists(ref):
                errs.append('%s: missing texture %s' % (name, ref))
        els = m['elements']
        if len(els) > 40:
            errs.append('%s: %d elements' % (name, len(els)))
        for e in els:
            for f in e['faces'].values():
                if f['texture'][1:] not in m['textures']:
                    errs.append('%s: undefined key %s' % (name, f['texture']))
        # connectivity: every element must be reachable from the first by touching boxes
        seen, todo = {0}, [0]
        while todo:
            i = todo.pop()
            for j in range(len(els)):
                if j not in seen and touches(els[i], els[j]):
                    seen.add(j)
                    todo.append(j)
        if len(seen) != len(els) and not name.startswith('andesite_cable_'):
            errs.append('%s: floating elements %s' % (name, sorted(set(range(len(els))) - seen)))
    for b in REQUIRED_BLOCKS:
        if not os.path.isfile(os.path.join(ROOT, 'blockstates', b + '.json')):
            errs.append('no blockstate ' + b)
        if not os.path.isfile(os.path.join(ROOT, 'models', 'item', b + '.json')):
            errs.append('no item model ' + b)
    for i in ITEMS:
        if not os.path.isfile(os.path.join(ROOT, 'textures', 'items', i + '.png')):
            errs.append('no item texture ' + i)
    # every blockstate variant points at an existing model
    for f in os.listdir(os.path.join(ROOT, 'blockstates')):
        bs = json.load(open(os.path.join(ROOT, 'blockstates', f)))
        refs = [v['model'] for v in bs.get('variants', {}).values()] + [p['apply']['model'] for p in bs.get('multipart', [])]
        for r in refs:
            if not os.path.isfile(os.path.join(ROOT, 'models', 'block', r.split(':')[1] + '.json')):
                errs.append('%s -> missing model %s' % (f, r))
    return errs


def contact_sheet():
    from PIL import ImageFont
    font = ImageFont.load_default()
    names = sorted(TEXTURES)
    cell, cols = 80, 10
    rows = (len(names) + cols - 1) // cols
    sheet = Image.new('RGBA', (cols * cell, rows * (cell + 14)), (58, 92, 58, 255))
    d = ImageDraw.Draw(sheet)
    for i, n in enumerate(names):
        img = TEXTURES[n]
        s = 4 if img.width == 16 else 1
        big = img.resize((img.width * s, img.height * s), Image.NEAREST)
        x, y = (i % cols) * cell + 8, (i // cols) * (cell + 14) + 4
        sheet.alpha_composite(big, (x, y))
        d.text((x - 6, y + 66), n.split('/')[-1][:13], fill=(255, 255, 255, 255), font=font)
    os.makedirs(os.path.dirname(SHEET), exist_ok=True)
    sheet.save(SHEET)


if __name__ == '__main__':
    tex_shared()
    tex_propulsion()
    tex_control()
    tex_kinetic()
    tex_parts()
    tex_items()
    tex_extras()
    models()
    models_extras()
    item_models()
    problems = validate()
    contact_sheet()
    print('%d textures, %d block models, %d block items, %d items' % (len(TEXTURES), len(MODELS), len(BLOCK_ITEM), len(ITEMS)))
    print('\n'.join(problems) if problems else 'validation OK')
    print('sheet:', SHEET)
