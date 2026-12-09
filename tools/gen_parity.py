#!/usr/bin/env python3
"""12-09 parity pass art: textures (PIL, own pixel art in gen_art's palette), block models, blockstates, item models,
sounds.json for the new content (see Parity.java). Run after gen_art.py; reuses its helpers + palette."""
import colorsys
import math
import os
import sys

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import gen_art as ga
from gen_art import (new, rect, px, noise, outline, circle, bevel, casing, metal, save_tex, save_json, el, model, block, dir6,
                     hor4, axis3, T, item_dome, BS, CU, IRON, BR, AND, WOOD, GR, TEAL, GLOW, NAVY, RED, BLUE, CYAN, PAPER, MODID)
from PIL import Image, ImageDraw

DYES = ['white', 'orange', 'magenta', 'light_blue', 'yellow', 'lime', 'pink', 'gray', 'light_gray', 'cyan', 'purple', 'blue',
        'brown', 'green', 'red', 'black']
DISCS = ['2232', 'alveoli_alveolar', 'dregs_daggers', 'kinetic_currency', 'twisted_alive', 'unplug_the_earth']
ITEMS = []          # 2D items this script draws
TINTED = {}         # item -> second (tinted, white) layer


def pips(img, n, col):
    """tier pips along the bottom-right edge"""
    for k in range(n):
        x = 13 - k * 3
        px(img, x, 14, col); px(img, x - 1, 14, col); px(img, x, 13, ga.shade(col, 1.25)); px(img, x - 1, 13, col)


def tex():
    # ---------------- tiered upgrades: the 1.0 dome art + 1..4 tier pips (bronze, iron, gold, diamond)
    pipcol = [(176, 110, 60), (200, 204, 210), (250, 210, 70), (120, 240, 230)]
    domes = {'propulsion': (IRON, CU[1:], 111), 'smelting': ([(150, 70, 20), (210, 110, 30), (240, 150, 50), (255, 196, 90)], [(255, 240, 200), (255, 250, 220), (250, 220, 150)], 112),
             'smoking': (BLUE, [(200, 120, 80), (230, 150, 100), (250, 190, 140)], 113), 'haunting': (CYAN, [(20, 60, 70), (230, 255, 255), (160, 240, 250)], 114)}
    for k, (body, arcs, seed) in domes.items():
        for t in range(1, 5):
            img = item_dome(body, arcs, seed)
            pips(img, t, pipcol[t - 1])
            name = 'propulsion_upgrade_t%d' % t if k == 'propulsion' else 'processing_upgrade_%s_t%d' % (k, t)
            save_tex(img, 'items/' + name); ITEMS.append(name)

    # ---------------- fuels: dark briquette with teal oxidiser veins / glowing scorching / creative cake
    def briquette(base, vein, glow, seed):
        img, d = new()
        d.polygon([(2, 9), (7, 4), (14, 6), (9, 12)], fill=ga.c4(base[3]))
        d.polygon([(2, 9), (9, 12), (9, 14), (2, 11)], fill=ga.c4(base[1]))
        d.polygon([(9, 12), (14, 6), (14, 8), (9, 14)], fill=ga.c4(base[0]))
        for x, y in ((5, 8), (6, 7), (8, 7), (9, 6), (10, 8), (7, 9), (11, 7)):
            px(img, x, y, vein)
        for x, y in ((6, 8), (10, 7)):
            px(img, x, y, glow)
        noise(img, 4, seed)
        outline(img)
        return img
    save_tex(briquette(BS, (40, 150, 150), (130, 240, 230), 201), 'items/oxidized_solid_fuel'); ITEMS.append('oxidized_solid_fuel')
    save_tex(briquette([(90, 30, 10), (140, 50, 14), (190, 80, 20), (230, 120, 30)], (255, 180, 60), (255, 250, 200), 202), 'items/scorching_oxidized_solid_fuel')
    ITEMS.append('scorching_oxidized_solid_fuel')
    img, d = new()
    rect(d, 2, 8, 13, 12, (120, 40, 140)); rect(d, 2, 6, 13, 8, (220, 120, 230)); rect(d, 3, 5, 12, 6, (250, 200, 250))
    for x in (4, 7, 10):
        px(img, x, 9, (80, 240, 230)); px(img, x, 10, (40, 170, 170))
    px(img, 8, 3, (255, 230, 120)); px(img, 8, 4, (255, 160, 60))
    outline(img)
    save_tex(img, 'items/oxidized_creative_blaze_cake'); ITEMS.append('oxidized_creative_blaze_cake')

    # ---------------- pilot cap (leather cap + brass goggles) and its armour layer
    img, d = new()
    leather = [(70, 42, 24), (104, 64, 36), (140, 90, 52), (170, 116, 70)]
    d.ellipse((2, 3, 13, 12), fill=ga.c4(leather[2]))
    rect(d, 1, 9, 14, 11, leather[1]); rect(d, 3, 4, 9, 5, leather[3])
    for cx in (5, 10):
        circle(img, cx, 9, 2.2, BR[3], 1.2); circle(img, cx, 9, 1.2, (150, 220, 230))
    rect(d, 7, 9, 8, 9, BR[2])
    outline(img)
    save_tex(img, 'items/pilot_cap'); ITEMS.append('pilot_cap')
    arm = Image.new('RGBA', (64, 32), (0, 0, 0, 0))
    ad = ImageDraw.Draw(arm)
    # head box UV (8x8x8 at 0,0): top 8..16 x 0..8, sides row 8..16
    ad.rectangle((8, 0, 15, 7), fill=ga.c4(leather[2]))
    for x0 in (0, 8, 16, 24):
        ad.rectangle((x0, 8, x0 + 7, 11), fill=ga.c4(leather[1]))
        ad.rectangle((x0, 8, x0 + 7, 8), fill=ga.c4(leather[3]))
    for gx in (9, 13):                                       # goggles on the front face (8..16, 8..16)
        ad.rectangle((gx, 10, gx + 2, 12), fill=ga.c4(BR[3])); ad.point((gx + 1, 11), fill=(160, 230, 240, 255))
    ad.rectangle((0, 12, 7, 12), fill=ga.c4(BR[1])); ad.rectangle((16, 12, 31, 12), fill=ga.c4(BR[1]))
    # earflaps on the side faces
    ad.rectangle((2, 12, 5, 15), fill=ga.c4(leather[1])); ad.rectangle((18, 12, 21, 15), fill=ga.c4(leather[1]))
    os.makedirs(os.path.join(ga.ROOT, 'textures', 'models', 'armor'), exist_ok=True)
    arm.save(os.path.join(ga.ROOT, 'textures', 'models', 'armor', 'pilot_cap_layer_1.png'))

    # ---------------- thruster dye applicator (nozzle + tank; tank = white layer tinted with the colour)
    img, d = new()
    rect(d, 9, 2, 10, 6, IRON[3]); rect(d, 10, 1, 13, 3, BS[3]); px(img, 13, 2, BS[4])
    rect(d, 3, 9, 6, 14, BS[2]); rect(d, 4, 13, 9, 14, BS[1])
    outline(img)
    save_tex(img, 'items/thruster_dye')
    img2, d2 = new()
    rect(d2, 5, 5, 11, 11, (235, 235, 235)); rect(d2, 6, 6, 8, 7, (255, 255, 255)); rect(d2, 9, 10, 11, 11, (200, 200, 200))
    outline(img2)
    save_tex(img2, 'items/thruster_dye_tank')
    ITEMS.append('thruster_dye'); TINTED['thruster_dye'] = 'thruster_dye_tank'

    # ---------------- scissor arms (crossed lattice) + incomplete computation mechanism
    img, d = new()
    for k in range(0, 12):
        px(img, 2 + k, 2 + k, AND[3]); px(img, 3 + k, 2 + k, AND[1])
        px(img, 13 - k, 2 + k, AND[3]); px(img, 12 - k, 2 + k, AND[1])
    for x, y in ((2, 2), (13, 2), (7, 7), (8, 7), (2, 13), (13, 13)):
        px(img, x, y, BR[3])
    outline(img)
    save_tex(img, 'items/scissor_arms'); ITEMS.append('scissor_arms')
    img, d = new()
    circle(img, 8, 8, 6.2, BS[2], 3.2)
    for a in range(0, 360, 45):
        if a in (90, 135):
            continue
        x, y = 8 + 6.6 * math.cos(math.radians(a)), 8 + 6.6 * math.sin(math.radians(a))
        px(img, int(round(x)), int(round(y)), BS[3])
    rect(d, 6, 6, 9, 9, GR[1]); px(img, 7, 7, GR[3])
    outline(img)
    save_tex(img, 'items/incomplete_computation_mechanism'); ITEMS.append('incomplete_computation_mechanism')

    # ---------------- vertical gearbox / transmission icons (block face + up/down arrow)
    for name, face in (('vertical_bidirectional_gearbox', AND), ('vertical_variable_transmission', BR)):
        img, d = new()
        rect(d, 2, 3, 12, 13, face[2]); bevel(d, 2, 3, 12, 13, face, 4, 0)
        circle(img, 7, 8, 2.4, IRON[3], 1.2)
        for y in range(1, 15):
            px(img, 14, y, (240, 240, 240))
        for k in (1, 2):
            px(img, 14 - k, 1 + k, (240, 240, 240)); px(img, 14 + k if 14 + k < 16 else 15, 1 + k, (240, 240, 240))
            px(img, 14 - k, 14 - k, (240, 240, 240))
        outline(img)
        save_tex(img, 'items/' + name); ITEMS.append(name)

    # ---------------- custom mannequin (mannequin figure with a coloured shirt)
    img, d = new()
    rect(d, 6, 1, 9, 4, (214, 176, 140)); rect(d, 5, 5, 10, 10, (60, 120, 200)); rect(d, 3, 5, 4, 9, (60, 120, 200))
    rect(d, 11, 5, 12, 9, (60, 120, 200)); rect(d, 5, 11, 7, 14, (50, 50, 80)); rect(d, 8, 11, 10, 14, (50, 50, 80))
    rect(d, 6, 1, 9, 1, (90, 60, 30))
    outline(img)
    save_tex(img, 'items/custom_mannequin'); ITEMS.append('custom_mannequin')

    # ---------------- compute hardware: CPU (chip with pins), RAM (stick), SSD (drive); tiers = trim colour
    trims = [CU[3], IRON[4], BR[4]]
    for t in range(3):
        img, d = new()
        for k in range(3, 13, 2):
            px(img, k, 2, IRON[3]); px(img, k, 13, IRON[3]); px(img, 2, k, IRON[3]); px(img, 13, k, IRON[3])
        rect(d, 3, 3, 12, 12, BS[1]); rect(d, 5, 5, 10, 10, trims[t]); rect(d, 6, 6, 9, 9, ga.shade(trims[t], 0.7))
        for k in range(t + 1):
            px(img, 6 + k, 11, (120, 240, 140))
        outline(img)
        save_tex(img, 'items/cpu_tier_%d' % (t + 1)); ITEMS.append('cpu_tier_%d' % (t + 1))
        img, d = new()
        rect(d, 1, 5, 14, 10, (24, 90, 50)); rect(d, 1, 10, 14, 11, BR[3])
        for k in range(2, 14, 2):
            px(img, k, 11, BR[1])
        for k in range(2 + 0, 14, 3):
            if (k - 2) // 3 <= t + 1:
                rect(d, k, 6, k + 1, 8, BS[1])
        px(img, 13, 6, trims[t])
        outline(img)
        save_tex(img, 'items/ram_tier_%d' % (t + 1)); ITEMS.append('ram_tier_%d' % (t + 1))
        img, d = new()
        rect(d, 2, 3, 13, 12, BS[2]); bevel(d, 2, 3, 13, 12, BS, 4, 0); rect(d, 4, 5, 11, 7, trims[t]); rect(d, 4, 9, 6 + 2 * t, 10, (120, 240, 140))
        rect(d, 12, 11, 13, 12, BR[3])
        outline(img)
        save_tex(img, 'items/ssd_tier_%d' % (t + 1)); ITEMS.append('ssd_tier_%d' % (t + 1))

    # ---------------- minidisks: dark shell + white label (tinted per dye)
    img, d = new()
    rect(d, 2, 2, 13, 13, BS[1]); bevel(d, 2, 2, 13, 13, BS, 4, 0); rect(d, 5, 2, 10, 5, IRON[3]); rect(d, 8, 3, 9, 4, BS[0])
    outline(img)
    save_tex(img, 'items/minidisk')
    img2, d2 = new()
    rect(d2, 4, 7, 11, 12, (245, 245, 245)); rect(d2, 5, 8, 10, 8, (200, 200, 200)); rect(d2, 5, 10, 9, 10, (200, 200, 200))
    save_tex(img2, 'items/minidisk_label')
    for c in DYES:
        ITEMS.append('minidisk_' + c); TINTED['minidisk_' + c] = 'minidisk_label'

    # ---------------- music discs (own label art: a different glyph per track)
    hues = [0.0, 0.08, 0.55, 0.33, 0.78, 0.92]
    for i, n in enumerate(DISCS):
        img, d = new()
        circle(img, 8, 8, 7.2, (26, 24, 30), -1)
        for r in (5.5, 4.0):
            circle(img, 8, 8, r + 0.3, (40, 38, 46), r - 0.3)
        r_, g_, b_ = [int(v * 255) for v in colorsys.hsv_to_rgb(hues[i], 0.75, 0.95)]
        circle(img, 8, 8, 2.6, (r_, g_, b_))
        px(img, 8, 8, (20, 18, 24))
        for a in range(i + 2):
            ang = math.radians(a * 360 / (i + 2) + 30)
            px(img, int(round(8 + 6.4 * math.cos(ang))), int(round(8 + 6.4 * math.sin(ang))), (r_, g_, b_))
        px(img, 4, 4, (90, 90, 100)); px(img, 5, 3, (70, 70, 80))
        outline(img)
        save_tex(img, 'items/music_disc_' + n); ITEMS.append('music_disc_' + n)

    # ---------------- block textures
    img = casing(BS, 401)                                    # celebration thruster: blackstone with rainbow bands
    for y, h in ((5, 0.0), (6, 0.14), (7, 0.3), (8, 0.55), (9, 0.72), (10, 0.85)):
        r_, g_, b_ = [int(v * 255) for v in colorsys.hsv_to_rgb(h, 0.8, 0.95)]
        for x in range(1, 15):
            px(img, x, y, (r_, g_, b_))
    save_tex(img, 'blocks/celebration_side')
    img = casing([(60, 20, 70), (90, 30, 110), (130, 50, 150), (170, 80, 190), (210, 130, 230)], 402)   # creative RCS
    d = ImageDraw.Draw(img)
    rect(d, 5, 5, 10, 10, (250, 200, 250)); rect(d, 6, 6, 9, 9, (200, 90, 220))
    save_tex(img, 'blocks/creative_rcs_side')
    img = casing(BS, 403)                                    # compute module: vents + LED row
    d = ImageDraw.Draw(img)
    for y in (3, 5, 7):
        rect(d, 3, y, 12, y, BS[0])
    for k, c in enumerate([(90, 240, 120), (90, 240, 120), (250, 200, 60), (90, 200, 250)]):
        px(img, 3 + k * 3, 11, c)
    rect(d, 2, 13, 13, 13, BR[2])
    save_tex(img, 'blocks/compute_side')
    img = casing(BS, 404)
    d = ImageDraw.Draw(img)
    rect(d, 3, 3, 12, 12, (20, 60, 30))
    for k in range(3, 13, 3):
        rect(d, k, 3, k, 12, (60, 160, 80)); rect(d, 3, k, 12, k, (60, 160, 80))
    rect(d, 6, 6, 9, 9, IRON[3])
    save_tex(img, 'blocks/compute_top')
    img = metal(IRON, 405)                                   # camera body + lens
    d = ImageDraw.Draw(img)
    rect(d, 2, 2, 13, 3, BS[2]); px(img, 12, 5, (230, 40, 40))
    save_tex(img, 'blocks/camera_side')
    img, d = new((0, 0, 0, 255))
    circle(img, 8, 8, 7.5, BS[1]); circle(img, 8, 8, 5.5, (20, 26, 40)); circle(img, 8, 8, 3.5, (40, 70, 120)); px(img, 6, 6, (200, 230, 255)); px(img, 7, 6, (140, 180, 230))
    save_tex(img, 'blocks/camera_lens')
    img = casing(NAVY, 406)                                  # world hologram projector top: green contour grid
    d = ImageDraw.Draw(img)
    rect(d, 2, 2, 13, 13, (10, 30, 24))
    for k in range(2, 14, 3):
        rect(d, k, 2, k, 13, (30, 120, 90)); rect(d, 2, k, 13, k, (30, 120, 90))
    for x, y in ((5, 6), (6, 6), (7, 5), (8, 5), (9, 6), (10, 7), (6, 9), (7, 10), (8, 10)):
        px(img, x, y, (140, 255, 200))
    save_tex(img, 'blocks/world_holo_top')
    img = casing(BS, 407)                                    # worker pod: hazard-striped platform
    for y in range(16):
        for x in range(16):
            if 2 <= y <= 13 and (x < 2 or x > 13):
                continue
            if y < 2 or y > 13:
                px(img, x, y, (230, 190, 40) if ((x + y) // 2) % 2 == 0 else (30, 28, 30))
    d = ImageDraw.Draw(img)
    rect(d, 4, 4, 11, 11, IRON[2]); circle(img, 8, 8, 2.5, (240, 200, 60), 1.4)
    save_tex(img, 'blocks/worker_pod_top')
    img = casing(BS, 408)
    for x in range(16):
        px(img, x, 13, (230, 190, 40) if (x // 2) % 2 == 0 else (30, 28, 30)); px(img, x, 14, (230, 190, 40) if ((x + 1) // 2) % 2 == 0 else (30, 28, 30))
    save_tex(img, 'blocks/worker_pod_side')
    img = metal(WOOD, 409)                                   # advanced navigation table top: chart + compass rose
    d = ImageDraw.Draw(img)
    rect(d, 1, 1, 14, 14, PAPER[2]); rect(d, 2, 2, 13, 13, PAPER[3])
    for x, y in ((4, 9), (5, 8), (6, 8), (7, 7), (8, 6), (9, 6), (10, 5)):
        px(img, x, y, (60, 110, 170))
    for k in range(-2, 3):
        px(img, 11 + k, 11, (180, 40, 40)); px(img, 11, 11 + k, (180, 40, 40))
    rect(d, 1, 1, 14, 1, BR[2]); rect(d, 1, 14, 14, 14, BR[2])
    save_tex(img, 'blocks/adv_nav_top')
    img = metal(WOOD, 410)
    d = ImageDraw.Draw(img)
    rect(d, 0, 0, 15, 2, BR[2])
    for x in range(2, 14, 3):
        rect(d, x, 4, x + 1, 12, WOOD[1])
    save_tex(img, 'blocks/adv_nav_side')
    img, d = new()                                           # rope knot
    for y in range(16):
        for x in range(16):
            px(img, x, y, [(150, 112, 66), (178, 136, 84), (120, 88, 50)][(x + 2 * y) % 3])
    noise(img, 6, 411)
    save_tex(img, 'blocks/rope_knot')
    img = casing(AND, 412)                                   # copycat button frame
    d = ImageDraw.Draw(img)
    rect(d, 3, 3, 12, 12, (210, 210, 200)); rect(d, 4, 4, 11, 11, (232, 232, 224))
    save_tex(img, 'blocks/copycat_top')
    img = casing(BS, 413)                                    # big display (block / slab) side bezel
    save_tex(img, 'blocks/display_bezel')


def models():
    AC = 'create:block/andesite_casing'
    # small thruster: between the mini and the full one
    model('small_thruster', {'body': T('blackstone_casing'), 'bell': T('thruster_bell'), 'nozzle': T('thruster_top'), 'iron': T('iron'),
                             'br': T('thruster_bracket'), 'brass': T('brass')}, [
        el((2, 0, 2), (14, 2, 14), {'*': '#iron', 'down': '#br'}),
        el((3, 2, 3), (13, 9, 13), '#body'),
        el((3, 6, 3), (13, 7, 13), '#brass'),
        el((2, 9, 2), (14, 13, 14), {'*': '#bell', 'up': '#nozzle'}),
    ])
    block('small_thruster', dir6('small_thruster'), 'small_thruster')
    model('celebration_thruster', {'body': T('celebration_side'), 'top': T('blackstone_casing'), 'bell': T('thruster_bell'),
                                   'nozzle': T('thruster_top'), 'br': T('thruster_bracket'), 'iron': T('iron')}, [
        el((1, 0, 1), (15, 2, 15), {'*': '#iron', 'down': '#br'}),
        el((0, 2, 0), (16, 12, 16), {'*': '#body', 'down': '#br', 'up': '#top'}),
        el((2, 12, 2), (14, 16, 14), {'*': '#bell', 'up': '#nozzle'}),
    ], T('celebration_side'))
    block('celebration_thruster', dir6('celebration_thruster'), 'celebration_thruster')
    rcs = dict(ga.MODELS['rcs_thruster'])
    rt = dict(rcs['textures']); rt['side'] = T('creative_rcs_side'); rt['particle'] = T('creative_rcs_side')
    model('creative_rcs_thruster', rt, rcs['elements'], T('creative_rcs_side'))
    block('creative_rcs_thruster', {'normal': {'model': MODID + ':creative_rcs_thruster'}}, 'creative_rcs_thruster')

    for name, depth in (('acc_display_block', 16), ('acc_display_slab', 8), ('acc_display_panel', 4), ('acc_display_half_panel', 2)):
        model(name, {'front': T('display_front'), 'body': T('display_bezel' if depth >= 8 else 'blackstone_casing')}, [
            el((0, 0, 16 - depth), (16, 16, 16), {'*': '#body', 'north': '#front'})], T('blackstone_casing'))
        block(name, hor4(name), name)

    rat = ga.MODELS['ratchet_cogwheel']
    model('large_ratchet_cogwheel', dict(rat['textures']), rat['elements'])
    block('large_ratchet_cogwheel', axis3('large_ratchet_cogwheel'), 'large_ratchet_cogwheel_item')
    model('large_ratchet_cogwheel_item', {'w': T('ratchet_housing'), 'i': T('iron'), 'c': T('ratchet_side')}, [
        el((14, 3, 5), (16, 13, 11), '#w'), el((13, 10, 7), (14, 11, 9), '#i'), el((0, 6, 0), (16, 10, 16), '#c')])

    model('copycat_double_button', {'base': AC, 'top': T('copycat_top')}, [el((2, 0, 4), (14, 4, 12), {'*': '#base', 'up': '#top'})], AC)
    block('copycat_double_button', hor4('copycat_double_button'), 'copycat_double_button')

    model('advanced_navigation_table', {'top': T('adv_nav_top'), 'side': T('adv_nav_side'), 'w': 'minecraft:blocks/planks_spruce'}, [
        el((0, 9, 0), (16, 12, 16), {'*': '#side', 'up': '#top', 'down': '#w'}),
        el((1, 0, 1), (4, 9, 4), '#w'), el((12, 0, 1), (15, 9, 4), '#w'), el((1, 0, 12), (4, 9, 15), '#w'), el((12, 0, 12), (15, 9, 15), '#w'),
    ], T('adv_nav_side'))
    block('advanced_navigation_table', hor4('advanced_navigation_table'), 'advanced_navigation_table')

    model('compute_module', {'side': T('compute_side'), 'top': T('compute_top')}, [el((0, 0, 0), (16, 16, 16), {'*': '#side', 'up': '#top', 'down': '#top'})])
    block('compute_module', {'normal': {'model': MODID + ':compute_module'}}, 'compute_module')

    model('camera', {'side': T('camera_side'), 'lens': T('camera_lens'), 'iron': T('iron')}, [
        el((4, 0, 4), (12, 2, 12), '#iron'),
        el((5, 2, 5), (11, 8, 11), '#side'),
        el((6, 8, 6), (10, 10, 10), {'*': '#iron', 'up': '#lens'}),
    ], T('camera_side'))
    block('camera', dir6('camera'), 'camera')

    model('world_hologram_projector', {'side': T('holo_side'), 'top': T('world_holo_top'), 'lens': T('holo_lens'), 'brass': T('brass')}, [
        el((0, 0, 0), (16, 5, 16), {'*': '#side', 'up': '#top', 'down': '#side'}),
        el((6, 5, 6), (10, 6, 10), {'*': '#brass', 'up': '#lens'}),
    ], T('holo_side'))
    block('world_hologram_projector', {'normal': {'model': MODID + ':world_hologram_projector'}}, 'world_hologram_projector')

    model('worker_pod', {'top': T('worker_pod_top'), 'side': T('worker_pod_side'), 'bot': T('iron_casing')}, [
        el((0, 0, 0), (16, 8, 16), {'*': '#side', 'up': '#top', 'down': '#bot'})], T('worker_pod_side'))
    block('worker_pod', {'normal': {'model': MODID + ':worker_pod'}}, 'worker_pod')

    model('rope_knot', {'r': T('rope_knot'), 'i': T('iron')}, [
        el((6, 0, 6), (10, 1, 10), '#i'), el((5, 1, 5), (11, 5, 11), '#r'), el((6, 5, 6), (10, 6, 10), '#r')], T('rope_knot'))
    block('rope_knot', dir6('rope_knot'), 'rope_knot')


def item_models():
    for b in ('small_thruster', 'celebration_thruster', 'creative_rcs_thruster', 'acc_display_block', 'acc_display_slab', 'acc_display_panel',
              'acc_display_half_panel', 'large_ratchet_cogwheel', 'copycat_double_button', 'advanced_navigation_table', 'compute_module',
              'camera', 'world_hologram_projector', 'worker_pod', 'rope_knot'):
        save_json({'parent': MODID + ':block/' + ga.BLOCK_ITEM[b]}, 'models/item/%s.json' % b)
    for i in ITEMS:
        tex = {'layer0': MODID + ':items/' + (i if not i.startswith('minidisk_') else 'minidisk')}
        if i in TINTED:
            tex['layer1'] = MODID + ':items/' + TINTED[i]
        save_json({'parent': 'item/generated', 'textures': tex}, 'models/item/%s.json' % i)
    # the pre-tier upgrade items keep their old models (gen_art.py)


def sounds():
    save_json({'music_disc.' + n: {'category': 'record', 'sounds': [{'name': MODID + ':records/' + n, 'stream': True}]} for n in DISCS}, 'sounds.json')


if __name__ == '__main__':
    # gen_art builds the shared textures + MODELS first (deterministic, rewrites the same files)
    ga.tex_shared(); ga.tex_propulsion(); ga.tex_control(); ga.tex_kinetic(); ga.tex_parts(); ga.tex_items(); ga.tex_extras()
    ga.models(); ga.models_extras(); ga.item_models()
    tex()
    models()
    item_models()
    sounds()
    errs = [e for e in ga.validate() if 'no item' not in e or True]
    print('%d items, validation: %s' % (len(ITEMS), '; '.join(errs) if errs else 'OK'))
