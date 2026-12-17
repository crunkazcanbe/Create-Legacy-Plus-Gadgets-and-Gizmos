#!/usr/bin/env python3
"""Flight Control blocks (12-16 round 4): OUR OWN textures (PIL, Create-style palette), blockstates, item models, lang,
recipes. Block geometry is built in Blockbench (tools/fc_models/*.json = Blockbench Java-block exports, made through the
blockbench_bridge MCP from tools/fc_specs.json) and copied in here with texture paths fixed.
Nothing of Create: Flight Control (ARR) is used: drawn from scratch after watching the real mod.

Run: python3 tools/gen_flightcontrol.py [--specs]   (--specs only writes tools/fc_specs.json for Blockbench)
"""
import json, os, sys
from PIL import Image, ImageDraw

HERE = os.path.dirname(os.path.abspath(__file__))
R = os.path.join(HERE, '..', 'src/main/resources/assets/createlegacygizmos')
TB = os.path.join(R, 'textures/blocks/fc')
TI = os.path.join(R, 'textures/items')
TP = os.path.join(R, 'textures/blocks/part')
M = 'createlegacygizmos'
for d in (TB, TI, TP, os.path.join(R, 'models/block/fc')): os.makedirs(d, exist_ok=True)

BR = [(100, 68, 30), (150, 110, 50), (178, 140, 62), (214, 174, 84), (238, 204, 112)]
AND = [(70, 74, 72), (104, 108, 104), (130, 135, 132), (154, 164, 157), (176, 186, 178)]
NAVY = [(10, 14, 30), (20, 28, 58), (34, 48, 96), (60, 80, 140)]
GRN = (110, 230, 120); CY = (90, 220, 235); RED = (210, 50, 44); MAG = (210, 70, 200); ORG = (240, 150, 40)
BLK = (24, 22, 26)


def img():
    im = Image.new('RGBA', (16, 16), (0, 0, 0, 0)); return im, ImageDraw.Draw(im)


def px(d, x, y, c): d.point((x, y), fill=tuple(c) + (255,) if len(c) == 3 else c)


def rect(d, x0, y0, x1, y1, c, outline=None):
    d.rectangle([x0, y0, x1, y1], fill=tuple(c) + (255,), outline=(tuple(outline) + (255,)) if outline else None)


CREATE_TEX = os.path.expanduser('~/mc-mods/create-legacy/src/main/resources/assets/create/textures/block')
# Create Legacy+'s own casings (MIT, Create commit 6cd9c9be) as the base: our blocks are Create add-on parts, so they wear
# Create's andesite / brass / copper / creative casing and only add their own ports, gauges and lenses on top
CASE = {id(BR): 'brass_casing', id(AND): 'andesite_casing'}


def create_casing(name):
    im = Image.open(os.path.join(CREATE_TEX, name + '.png')).convert('RGBA').crop((0, 0, 16, 16))
    return im, ImageDraw.Draw(im)


def casing(pal, bolts=True):
    if id(pal) in CASE: return create_casing(CASE[id(pal)])
    if pal and pal[0] == (90, 30, 90): return create_casing('creative_casing')
    if pal and pal[0] == (40, 50, 80): return create_casing('copper_casing')
    im, d = img()
    rect(d, 0, 0, 15, 15, pal[2])
    for y in range(1, 15, 3): d.line([1, y, 14, y], fill=tuple(pal[3]) + (90,))
    d.rectangle([0, 0, 15, 15], outline=tuple(pal[0]) + (255,))
    d.rectangle([1, 1, 14, 14], outline=tuple(pal[4]) + (255,))
    d.line([2, 14, 14, 14], fill=tuple(pal[1]) + (255,)); d.line([14, 2, 14, 14], fill=tuple(pal[1]) + (255,))
    if bolts:
        for x, y in ((2, 2), (13, 2), (2, 13), (13, 13)): px(d, x, y, pal[0])
    return im, d


def save(im, path):
    im.save(path)


def brass(): return casing(BR)


def andesite(): return casing(AND)


T = {}


def tex(name, im, folder=TB):
    save(im, os.path.join(folder, name + '.png')); T[name] = im


# ---------------------------------------------------------------- casings
im, d = brass(); tex('brass_side', im)
im, d = brass(); rect(d, 4, 4, 11, 11, BR[1], BR[0]); rect(d, 6, 6, 9, 9, BR[4]); tex('brass_top', im)
im, d = andesite(); tex('andesite_side', im)
im, d = andesite(); rect(d, 5, 5, 10, 10, BLK, AND[0]); tex('bottom_socket', im)               # shaft goes in here
im, d = andesite(); d.line([1, 7, 14, 7], fill=BR[3] + (255,)); d.line([1, 8, 14, 8], fill=BR[1] + (255,)); tex('andesite_band', im)


def screen(base=NAVY, line=GRN, frame=BR):
    im, d = img(); rect(d, 0, 0, 15, 15, frame[1]); rect(d, 1, 1, 14, 14, base[1], base[0])
    for y in (4, 8, 12): d.line([2, y, 13, y], fill=tuple(base[3]) + (160,))
    return im, d


im, d = screen(); d.line([2, 10, 5, 7, 8, 9, 11, 4, 13, 5], fill=GRN + (255,)); px(d, 3, 3, CY); px(d, 4, 3, CY); tex('fcc_screen', im)
im, d = screen(); rect(d, 2, 2, 13, 3, (40, 60, 110)); [px(d, x, 6, GRN) for x in range(3, 13, 2)]; tex('fcc_keys', im)
im, d = screen(line=MAG); d.line([2, 10, 5, 7, 8, 9, 11, 4, 13, 5], fill=MAG + (255,)); tex('fcc_screen_creative', im)
im, d = casing([(90, 30, 90), (140, 50, 140), (176, 76, 170), (206, 110, 200), (236, 160, 230)]); tex('creative_side', im)

# ---------------------------------------------------------------- controller faces (icons on a brass-framed dark gauge)


def gauge():
    im, d = img(); rect(d, 0, 0, 15, 15, BR[2]); d.rectangle([0, 0, 15, 15], outline=BR[0] + (255,))
    d.ellipse([2, 2, 13, 13], fill=(30, 26, 24, 255), outline=BR[4] + (255,)); return im, d


im, d = gauge(); d.line([3, 8, 12, 8], fill=CY + (255,)); d.line([5, 6, 7, 8], fill=ORG + (255,)); d.line([7, 8, 8, 6], fill=ORG + (255,)); rect(d, 3, 9, 12, 11, (60, 40, 20)); tex('ctl_attitude', im)
im, d = gauge(); d.line([7, 4, 7, 11], fill=GRN + (255,)); d.polygon([(5, 6), (7, 3), (9, 6)], fill=GRN + (255,)); [d.line([10, y, 12, y], fill=(200, 200, 200, 255)) for y in (5, 8, 11)]; tex('ctl_altitude', im)
im, d = gauge(); d.line([4, 8, 11, 8], fill=CY + (255,)); d.polygon([(9, 5), (12, 8), (9, 11)], fill=CY + (255,)); tex('ctl_velocity', im)
im, d = gauge(); d.arc([4, 4, 11, 11], 30, 330, fill=ORG + (255,)); d.polygon([(10, 3), (12, 6), (9, 6)], fill=ORG + (255,)); tex('ctl_angular', im)
im, d = gauge(); d.line([4, 4, 4, 11], fill=(220, 220, 220, 255)); d.line([11, 4, 11, 11], fill=(220, 220, 220, 255)); d.line([5, 8, 10, 8], fill=GRN + (255,)); px(d, 5, 7, GRN); px(d, 10, 7, GRN); px(d, 5, 9, GRN); px(d, 10, 9, GRN); tex('ctl_distance', im)
im, d = gauge(); d.polygon([(6, 4), (6, 11), (8, 9), (10, 12), (11, 11), (9, 8), (11, 8)], fill=(235, 235, 235, 255)); tex('ctl_terminal', im)
im, d = brass(); rect(d, 3, 3, 12, 12, (40, 32, 26), BR[0]); rect(d, 5, 5, 10, 10, BR[3]); px(d, 7, 7, BLK); px(d, 8, 8, BLK); tex('ctl_top', im)

# ---------------------------------------------------------------- displays, projector, indicator, proxy
im, d = andesite(); d.ellipse([3, 3, 12, 12], fill=(20, 60, 70, 255), outline=CY + (255,)); d.ellipse([6, 6, 9, 9], fill=CY + (255,)); tex('display_top', im)
im, d = andesite(); rect(d, 2, 5, 13, 10, (20, 40, 50)); d.line([3, 7, 12, 7], fill=CY + (200,)); tex('display_side', im)
im, d = andesite(); d.ellipse([4, 4, 11, 11], fill=(10, 40, 50, 255), outline=BR[4] + (255,)); px(d, 6, 6, (220, 255, 255)); tex('hud_lens', im)
im, d = andesite(); rect(d, 2, 2, 13, 4, BR[3]); tex('hud_side', im)
im, d = brass(); d.polygon([(8, 2), (12, 7), (9, 7), (9, 13), (7, 13), (7, 7), (4, 7)], fill=(250, 250, 250, 255), outline=BLK + (255,)); tex('forward_top', im)
im, d = andesite(); rect(d, 5, 5, 10, 10, (60, 16, 16), BLK); rect(d, 6, 6, 9, 9, RED); px(d, 6, 6, (255, 140, 120)); tex('proxy_side', im)
im, d = andesite(); rect(d, 3, 3, 12, 12, BR[2], BR[0]); [rect(d, x, y, x + 1, y + 1, RED) for x, y in ((5, 5), (9, 5), (5, 9), (9, 9))]; tex('proxy_top', im)

# ---------------------------------------------------------------- Smart Vector Thrusters
for name, pal, acc in (('svt', AND, ORG), ('svt_ion', [(40, 50, 80), (60, 80, 120), (80, 104, 150), (110, 140, 190), (150, 180, 230)], CY),
                       ('svt_creative', [(90, 30, 90), (140, 50, 140), (176, 76, 170), (206, 110, 200), (236, 160, 230)], MAG)):
    im, d = casing(pal); rect(d, 5, 5, 10, 10, BLK, BR[1]); rect(d, 6, 6, 9, 9, acc); rect(d, 1, 12, 14, 13, BR[3]); tex(name + '_side', im)
    im, d = casing(pal); d.ellipse([2, 2, 13, 13], fill=BLK + (255,), outline=BR[4] + (255,)); d.ellipse([5, 5, 10, 10], outline=acc + (255,)); tex(name + '_top', im)
im, d = andesite(); rect(d, 4, 4, 11, 11, BLK, BR[1]); tex('svt_bottom', im)
# nozzle part (TESR) + item
im, d = img(); rect(d, 0, 0, 15, 15, (150, 150, 158))
for i in range(0, 16, 2): d.line([i, 0, i, 15], fill=(120, 120, 128, 255))
d.line([0, 0, 15, 0], fill=(200, 190, 170, 255)); d.line([0, 15, 15, 15], fill=(80, 60, 50, 255)); tex('svt_nozzle', im, TP)
im, d = img(); rect(d, 0, 0, 15, 15, (232, 226, 210))
for y in range(0, 16, 4): d.line([0, y, 15, y], fill=(210, 202, 184, 255))
for x in range(0, 16, 4): d.line([x, 0, x, 15], fill=(216, 208, 190, 255))
tex('sail_cloth', im, TP)
for i, tier in enumerate(('i', 'ii', 'iii')):
    im, d = img(); rect(d, 0, 0, 15, 15, (120, 84, 50)); d.rectangle([0, 0, 15, 15], outline=(70, 46, 26, 255))
    for k in range(i + 1): rect(d, 4 + k * 3, 6, 5 + k * 3, 9, BR[4])
    tex('sail_frame_' + tier, im)

# ---------------------------------------------------------------- navigation, trails, arrester
im, d = screen(); [px(d, x, y, ORG) for x, y in ((4, 11), (7, 7), (11, 4))]; d.line([4, 11, 7, 7, 11, 4], fill=CY + (180,)); tex('nav_screen', im)
im, d = brass(); rect(d, 3, 6, 12, 9, BLK); rect(d, 4, 7, 11, 8, (90, 90, 90)); tex('nav_side', im)
im, d = andesite(); d.ellipse([4, 4, 11, 11], fill=BLK + (255,), outline=(230, 230, 230, 255)); px(d, 7, 7, (255, 255, 255)); tex('trail_top', im)
im, d = andesite(); [d.line([3 + k * 3, 3, 3 + k * 3, 12], fill=(230, 230, 240, 160)) for k in range(4)]; tex('trail_side', im)
im, d = img(); rect(d, 0, 0, 15, 15, (220, 180, 30))
for k in range(-16, 16, 6): d.polygon([(k, 15), (k + 3, 15), (k + 18, 0), (k + 15, 0)], fill=BLK + (255,))
tex('hazard', im)
im, d = andesite(); rect(d, 1, 4, 14, 11, (50, 50, 54)); [d.line([1, y, 14, y], fill=(90, 90, 96, 255)) for y in (5, 7, 9)]; tex('wire_drum', im)

# ---------------------------------------------------------------- items (flat)
im, d = img(); d.polygon([(2, 9), (10, 5), (14, 5), (14, 8), (8, 11), (6, 14), (3, 14)], fill=(120, 124, 130, 255), outline=BLK + (255,))
rect(d, 10, 6, 13, 7, ORG); rect(d, 4, 10, 5, 13, BR[3]); px(d, 14, 6, CY); tex('flight_control_tool_gun', im, TI)
im, d = img(); rect(d, 3, 1, 12, 14, (60, 60, 66), BLK); rect(d, 4, 2, 11, 5, (120, 200, 120)); [rect(d, 4 + (k % 3) * 3, 7 + (k // 3) * 3, 5 + (k % 3) * 3, 8 + (k // 3) * 3, BR[3] if k != 8 else ORG) for k in range(9)]; tex('calculator', im, TI)
im, d = img(); rect(d, 2, 2, 13, 13, (210, 200, 170), (90, 70, 50)); d.line([4, 11, 7, 6, 11, 4], fill=RED + (255,)); px(d, 4, 11, BLK); px(d, 11, 4, BLK); tex('navigation_profile', im, TI)
im, d = img(); rect(d, 2, 3, 13, 13, BR[2], BR[0]); rect(d, 4, 5, 11, 9, NAVY[1]); d.line([5, 8, 8, 6, 10, 7], fill=GRN + (255,)); rect(d, 5, 11, 10, 11, BLK); tex('navigation_profile_builder', im, TI)
im, d = img(); rect(d, 3, 3, 12, 12, (30, 90, 40), BLK); [d.line([3, y, 0, y], fill=BR[4] + (255,)) for y in (5, 8, 11)]; [d.line([12, y, 15, y], fill=BR[4] + (255,)) for y in (5, 8, 11)]; rect(d, 6, 6, 9, 9, BLK); px(d, 7, 7, ORG); tex('control_unit', im, TI)
im, d = img(); rect(d, 3, 3, 12, 12, (30, 90, 40), BLK); [d.line([3, y, 0, y], fill=BR[4] + (255,)) for y in (5, 8)]; tex('incomplete_control_unit', im, TI)

# ---------------------------------------------------------------- model specs (for Blockbench) -------------------------------
F = lambda t: {f: t for f in ('north', 'south', 'east', 'west', 'up', 'down')}


def c(name, frm, to, faces, rot=None):
    e = {'name': name, 'from': frm, 'to': to, 'faces': faces}
    if rot: e['rotation'] = rot
    return e


def fs(side, top=None, bottom=None, north=None):
    f = F(side); f['up'] = top or side; f['down'] = bottom or side
    if north: f['north'] = north
    return f


SPECS = {
    'flight_control_computer': {'tex': ['brass_side', 'brass_top', 'fcc_screen', 'fcc_keys', 'bottom_socket'], 'el': [
        c('base', [0, 0, 0], [16, 8, 16], fs('brass_side', 'brass_top', 'bottom_socket')),
        c('desk', [1, 8, 1], [15, 10, 9], fs('brass_side', 'fcc_keys')),
        c('screen_back', [2, 8, 9], [14, 15, 12], fs('brass_side', 'brass_side', north='fcc_screen'), {'angle': -22.5, 'axis': 'x', 'origin': [8, 8, 9]})]},
    'fc_controller': {'tex': ['andesite_band', 'ctl_top', 'bottom_socket', 'ctl_attitude'], 'el': [
        c('foot', [1, 0, 1], [15, 3, 15], fs('andesite_band', 'ctl_top', 'bottom_socket')),
        c('body', [0, 3, 0], [16, 13, 16], fs('andesite_band', 'ctl_top', 'bottom_socket', north='ctl_attitude')),
        c('cap', [2, 13, 2], [14, 14, 14], fs('andesite_band', 'ctl_top'))]},
    'attitude_display': {'tex': ['display_side', 'display_top', 'bottom_socket'], 'el': [
        c('base', [1, 0, 1], [15, 3, 15], fs('display_side', 'display_top', 'bottom_socket')),
        c('emitter', [5, 3, 5], [11, 5, 11], fs('display_side', 'display_top'))]},
    'hud_projector': {'tex': ['hud_side', 'hud_lens', 'brass_top'], 'el': [
        c('body', [2, 0, 3], [14, 7, 14], fs('hud_side', 'brass_top', 'brass_top', north='hud_lens')),
        c('lens', [5, 2, 2], [11, 6, 3], F('hud_lens'))]},
    'forward_indicator': {'tex': ['brass_side', 'forward_top'], 'el': [
        c('plate', [1, 0, 1], [15, 3, 15], fs('brass_side', 'forward_top')),
        c('fin', [7, 3, 2], [9, 6, 8], F('brass_side'))]},
    'flight_control_redstone_proxy': {'tex': ['proxy_side', 'proxy_top'], 'el': [
        c('body', [0, 0, 0], [16, 16, 16], fs('proxy_side', 'proxy_top', 'proxy_top'))]},
    'smart_vector_thruster': {'tex': ['svt_side', 'svt_top', 'svt_bottom'], 'el': [
        c('housing', [0, 0, 0], [16, 9, 16], fs('svt_side', 'svt_top', 'svt_bottom')),
        c('collar', [3, 9, 3], [13, 10, 13], fs('svt_side', 'svt_top'))]},
    'smart_vector_thruster_small': {'tex': ['svt_side', 'svt_top', 'svt_bottom'], 'el': [
        c('base', [3, 0, 3], [13, 4, 13], fs('svt_side', 'svt_top', 'svt_bottom')),
        c('yoke_l', [3, 4, 6], [5, 10, 10], F('svt_side')),
        c('yoke_r', [11, 4, 6], [13, 10, 10], F('svt_side'))]},
    'smart_vector_thruster_nozzle': {'tex': ['svt_nozzle_item'], 'el': [
        c('ring', [5, 0, 5], [11, 3, 11], F('svt_nozzle_item')),
        c('bell', [4, 3, 4], [12, 8, 12], F('svt_nozzle_item')),
        c('lip', [3, 8, 3], [13, 12, 13], F('svt_nozzle_item'))]},
    'copycat_integrated_sail': {'tex': ['sail_frame_i'], 'el': [
        c('n', [0, 0, 0], [16, 2, 1], F('sail_frame_i')), c('s', [0, 0, 15], [16, 2, 16], F('sail_frame_i')),
        c('w', [0, 0, 1], [1, 2, 15], F('sail_frame_i')), c('e', [15, 0, 1], [16, 2, 15], F('sail_frame_i'))]},
    'navigation_terminal': {'tex': ['nav_side', 'brass_top', 'nav_screen', 'bottom_socket'], 'el': [
        c('base', [0, 0, 0], [16, 7, 16], fs('nav_side', 'brass_top', 'bottom_socket')),
        c('screen', [1, 7, 3], [15, 9, 15], fs('nav_side', 'nav_screen'), {'angle': 22.5, 'axis': 'x', 'origin': [8, 7, 9]})]},
    'aerodynamic_trail_creator': {'tex': ['trail_side', 'trail_top'], 'el': [
        c('body', [4, 0, 4], [12, 6, 12], fs('trail_side', 'trail_top')),
        c('nozzle', [6, 6, 6], [10, 8, 10], fs('trail_side', 'trail_top'))]},
    'arrester_hook': {'tex': ['hazard', 'brass_side'], 'el': [
        c('mount', [4, 0, 3], [12, 2, 13], F('brass_side')),
        c('arm', [7, 2, 4], [9, 4, 14], F('hazard')),
        c('hook', [6, 0, 12], [10, 3, 14], F('hazard'))]},
    'arrester_wire': {'tex': ['brass_side', 'wire_drum', 'hazard'], 'el': [
        c('post', [4, 0, 4], [12, 5, 12], fs('hazard', 'brass_side')),
        c('drum', [3, 5, 3], [13, 9, 13], fs('wire_drum', 'brass_side'))]},
}

if '--specs' in sys.argv:
    texdir = {k: os.path.join(TB, k + '.png') for s in SPECS.values() for k in s['tex']}
    texdir['svt_nozzle_item'] = os.path.join(TP, 'svt_nozzle.png')
    json.dump({'specs': SPECS, 'tex': texdir, 'out': os.path.join(HERE, 'fc_models')}, open(os.path.join(HERE, 'fc_specs.json'), 'w'), indent=1)
    os.makedirs(os.path.join(HERE, 'fc_models'), exist_ok=True)
    print('specs written'); sys.exit()

# ---------------------------------------------------------------- models from the Blockbench exports
BBDIR = os.path.join(HERE, 'fc_models')


def tref(k):
    return M + (':blocks/part/svt_nozzle' if k == 'svt_nozzle_item' else ':blocks/fc/' + k)


ICON = ('ctl_', 'fcc_screen', 'hud_lens', 'nav_screen', 'forward_top', 'display_top', 'svt_top', 'svt_ion_top', 'svt_creative_top', 'svt_side', 'proxy_', 'trail_top', 'wire_drum')


def load_bb(name):
    """Blockbench export -> 1.12 block model: its textures as exported, picture faces (gauges, screens, lenses) get the whole
    16x16 picture instead of Blockbench's position crop"""
    m = json.load(open(os.path.join(BBDIR, name + '.json')))
    out = {'textures': dict(m['textures']), 'elements': m['elements']}
    out['textures']['particle'] = m['textures']['0']
    for e in out['elements']:
        e.pop('name', None)
        for f in e['faces'].values():
            t = out['textures'][f['texture'][1:]].split('/')[-1]
            if t.startswith(ICON): f['uv'] = [0, 0, 16, 16]
    return out


def write(path, obj): json.dump(obj, open(path, 'w'), indent=1)


models = {}
for n in SPECS: models[n] = load_bb(n)

# variants by texture swap
def variant(base, name, swap):
    m = json.loads(json.dumps(models[base]))
    for k, v in m['textures'].items():
        for a, b in swap.items():
            if v.endswith('/' + a): m['textures'][k] = v[:-len(a)] + b
    models[name] = m


for i, ctl in enumerate(('attitude_hold', 'altitude_hold', 'velocity_coupler', 'angular_velocity_coupler', 'distance_coupler', 'mouse_flight_controller')):
    variant('fc_controller', ctl, {'ctl_attitude': 'ctl_' + ['attitude', 'altitude', 'velocity', 'angular', 'distance', 'terminal'][i]})
variant('flight_control_computer', 'creative_flight_control_computer', {'brass_side': 'creative_side', 'fcc_screen': 'fcc_screen_creative'})
for small in ('', '_small'):
    variant('smart_vector_thruster' + small, 'smart_vector_ion_thruster' + small, {'svt_side': 'svt_ion_side', 'svt_top': 'svt_ion_top'})
    variant('smart_vector_thruster' + small, 'creative_smart_vector_thruster' + small, {'svt_side': 'svt_creative_side', 'svt_top': 'svt_creative_top'})
for t in ('i', 'ii', 'iii'): variant('copycat_integrated_sail', 'copycat_integrated_sail_' + t, {'sail_frame_i': 'sail_frame_' + t})
del models['fc_controller'], models['copycat_integrated_sail']
nozzle_item = models.pop('smart_vector_thruster_nozzle')

for n, m in models.items():
    write(os.path.join(R, 'models/block/fc', n + '.json'), m)
    write(os.path.join(R, 'models/item', n + '.json'), {'parent': M + ':block/fc/' + n})
nozzle_item['parent'] = 'block/block'
write(os.path.join(R, 'models/item/smart_vector_thruster_nozzle.json'), nozzle_item)
for it in ('flight_control_tool_gun', 'calculator', 'navigation_profile', 'navigation_profile_builder', 'control_unit', 'incomplete_control_unit'):
    write(os.path.join(R, 'models/item', it + '.json'), {'parent': 'item/generated', 'textures': {'layer0': M + ':items/' + it}})

# blockstates: GHor (facing n/e/s/w; our models face north), GDir (six-way; models drawn facing up), controllers GHor
HOR = ['flight_control_computer', 'creative_flight_control_computer', 'attitude_hold', 'altitude_hold', 'velocity_coupler', 'angular_velocity_coupler',
       'distance_coupler', 'mouse_flight_controller', 'hud_projector', 'forward_indicator', 'flight_control_redstone_proxy', 'navigation_terminal', 'arrester_wire']
DIR = ['smart_vector_thruster', 'smart_vector_thruster_small', 'smart_vector_ion_thruster', 'smart_vector_ion_thruster_small', 'creative_smart_vector_thruster',
       'creative_smart_vector_thruster_small', 'copycat_integrated_sail_i', 'copycat_integrated_sail_ii', 'copycat_integrated_sail_iii', 'arrester_hook']
for n in HOR:
    write(os.path.join(R, 'blockstates', n + '.json'), {'variants': {'facing=' + f: {'model': M + ':fc/' + n, 'y': y} for f, y in
                                                                     (('north', 0), ('east', 90), ('south', 180), ('west', 270))}})
DIRROT = {'up': (0, 0), 'down': (180, 0), 'north': (90, 0), 'south': (90, 180), 'west': (90, 270), 'east': (90, 90)}
for n in DIR:
    write(os.path.join(R, 'blockstates', n + '.json'), {'variants': {'facing=' + f: dict({'model': M + ':fc/' + n}, **({'x': x} if x else {}), **({'y': y} if y else {}))
                                                                     for f, (x, y) in DIRROT.items()}})
for n in ('attitude_display', 'aerodynamic_trail_creator'):
    write(os.path.join(R, 'blockstates', n + '.json'), {'variants': {'normal': {'model': M + ':fc/' + n}}})

# ---------------------------------------------------------------- recipes (our own)
RD = os.path.join(R, 'recipes')
CU = {'item': M + ':control_unit'}
BRS = {'item': 'create:casing', 'data': 2}
AC = {'item': 'create:casing', 'data': 0}
SH = {'item': 'create:shaft'}


def shaped(name, pat, key, count=1, res=None):
    write(os.path.join(RD, 'fc_' + name + '.json'), {'type': 'minecraft:crafting_shaped', 'pattern': pat, 'key': key, 'result': {'item': res or M + ':' + name, 'count': count}})


shaped('control_unit', [' R ', 'CMC', ' R '], {'R': {'item': 'minecraft:redstone'}, 'C': {'item': 'minecraft:comparator'}, 'M': {'item': M + ':computation_mechanism'}})
shaped('flight_control_computer', ['GGG', 'UBU', ' S '], {'G': {'item': 'minecraft:glass_pane'}, 'U': CU, 'B': BRS, 'S': {'item': 'minecraft:redstone_block'}})
for n, extra in (('attitude_hold', {'item': 'minecraft:compass'}), ('altitude_hold', {'item': 'minecraft:feather'}), ('velocity_coupler', {'item': 'minecraft:sugar'}),
                 ('angular_velocity_coupler', {'item': 'minecraft:clock'}), ('distance_coupler', {'item': 'minecraft:ender_eye'}), ('mouse_flight_controller', {'item': 'minecraft:lever'})):
    shaped(n, [' X ', 'UAU', ' S '], {'X': extra, 'U': CU, 'A': AC, 'S': SH})
shaped('attitude_display', ['GDG', 'UAU'], {'G': {'item': 'minecraft:glass_pane'}, 'D': {'item': 'minecraft:diamond'}, 'U': CU, 'A': AC})
shaped('hud_projector', ['GLG', 'UAU'], {'G': {'item': 'minecraft:glass_pane'}, 'L': {'item': 'minecraft:glowstone_dust'}, 'U': CU, 'A': AC})
shaped('forward_indicator', [' A ', 'BBB'], {'A': {'item': 'minecraft:arrow'}, 'B': {'item': 'create:ingredient', 'data': 10}}, res=M + ':forward_indicator')
shaped('flight_control_redstone_proxy', ['RUR', 'RAR'], {'R': {'item': 'minecraft:redstone'}, 'U': CU, 'A': AC})
shaped('smart_vector_thruster', ['IUI', 'IBI', 'I I'], {'I': {'item': 'minecraft:iron_ingot'}, 'U': CU, 'B': {'item': 'minecraft:blaze_powder'}})
shaped('smart_vector_thruster_small', ['IUI', 'IBI'], {'I': {'item': 'minecraft:iron_ingot'}, 'U': CU, 'B': {'item': 'minecraft:blaze_powder'}})
shaped('smart_vector_ion_thruster', ['IUI', 'IGI', 'I I'], {'I': {'item': 'minecraft:iron_ingot'}, 'U': CU, 'G': {'item': 'minecraft:glowstone'}})
shaped('smart_vector_ion_thruster_small', ['IUI', 'IGI'], {'I': {'item': 'minecraft:iron_ingot'}, 'U': CU, 'G': {'item': 'minecraft:glowstone'}})
shaped('smart_vector_thruster_nozzle', ['I I', 'I I', ' N '], {'I': {'item': 'minecraft:iron_ingot'}, 'N': {'item': 'minecraft:iron_nugget'}})
for i, t in enumerate(('i', 'ii', 'iii')):
    shaped('copycat_integrated_sail_' + t, ['SSS', 'WCW'][:2] if i == 0 else ['SSS', 'WCW'], {'S': {'item': 'minecraft:wool', 'data': 0} if i == 0 else {'item': M + ':copycat_integrated_sail_' + ('i' if i == 1 else 'ii')},
                                                                                              'W': {'item': 'minecraft:stick'}, 'C': {'item': 'create:ingredient', 'data': 10}}, count=3 if i == 0 else 1)
shaped('navigation_terminal', ['GMG', 'UBU'], {'G': {'item': 'minecraft:glass_pane'}, 'M': {'item': 'minecraft:map'}, 'U': CU, 'B': BRS})
shaped('navigation_profile', ['PPP', 'PRP', 'PPP'], {'P': {'item': 'minecraft:paper'}, 'R': {'item': 'minecraft:redstone'}}, count=4)
shaped('navigation_profile_builder', ['BUB', 'BPB'], {'B': {'item': 'create:ingredient', 'data': 10}, 'U': CU, 'P': {'item': 'minecraft:paper'}})
shaped('aerodynamic_trail_creator', [' W ', 'IAI'], {'W': {'item': 'minecraft:wool', 'data': 0}, 'I': {'item': 'minecraft:iron_ingot'}, 'A': AC})
shaped('arrester_hook', ['  I', ' I ', 'BI '], {'I': {'item': 'minecraft:iron_ingot'}, 'B': BRS})
shaped('arrester_wire', ['SSS', 'IAI'], {'S': {'item': 'minecraft:string'}, 'I': {'item': 'minecraft:iron_ingot'}, 'A': AC}, count=2)
shaped('calculator', ['GBG', 'BUB', 'BBB'], {'G': {'item': 'minecraft:glass_pane'}, 'B': {'item': 'minecraft:stone_button'}, 'U': CU})
shaped('flight_control_tool_gun', ['IUD', ' B '], {'I': {'item': 'minecraft:iron_ingot'}, 'U': CU, 'D': {'item': 'minecraft:diamond'}, 'B': {'item': 'create:ingredient', 'data': 10}})
print('flight control art done:', len(T), 'textures,', len(models), 'block models')

# ---------------------------------------------------------------- lang (between markers, rewritten each run)
LANG = r"""
tile.createlegacygizmos.flight_control_computer.name=Flight Control Computer
tile.createlegacygizmos.flight_control_computer.tip=Collects the demands of the controllers linked to it and shares the force and torque out over the linked Smart Vector Thrusters by where they sit and point.\nNeeds 150 W from the craft's power bus (Power Inlet / Grid Inlet).\nThrusters must be enabled, fuelled and fitted with nozzles.\nDebug Mode: test one of 12 force / torque directions (Preview or Apply).\nLink with the Tool Gun.
tile.createlegacygizmos.creative_flight_control_computer.name=Creative Flight Control Computer
tile.createlegacygizmos.creative_flight_control_computer.tip=Built-in attitude, altitude, velocity and angular velocity controllers that push straight at the craft's centre of mass.\nNo stress, no engines, no power.
tile.createlegacygizmos.attitude_hold.name=Attitude Stabilizer
tile.createlegacygizmos.attitude_hold.tip=Modes: Level (pitch / roll level, yaw free), Level + Heading, Hold Attitude.\nTakes stress from the shaft below; stops without rotation.\nIncrease P for stronger correction; keep D moderate to avoid instability.\nA proxy Mode pulse selects the next mode.
tile.createlegacygizmos.altitude_hold.name=Altitude Stabilizer
tile.createlegacygizmos.altitude_hold.tip=Modes: Hold Current, Hold Set, Minimum (lifts only below the set altitude).\nA blank Set Altitude captures the current Y.\nProxy +Y / -Y step the target by Step every Delay.\nTakes stress from the shaft below.
tile.createlegacygizmos.velocity_coupler.name=Velocity Coupler
tile.createlegacygizmos.velocity_coupler.tip=Tracks a body-frame velocity from proxy +-X / +-Y / +-Z inputs.\nWith no input, the coupled axes brake to zero.\nTakes stress from the shaft below.
tile.createlegacygizmos.angular_velocity_coupler.name=Angular Velocity Coupler
tile.createlegacygizmos.angular_velocity_coupler.tip=Tracks a body-frame turn rate from proxy inputs (X pitch, Y yaw, Z roll).\nNo input holds the rotation still.\nTakes stress from the shaft below.
tile.createlegacygizmos.distance_coupler.name=Distance Coupler
tile.createlegacygizmos.distance_coupler.tip=Holds a distance interval to the ground (or what linked Optical Sensors see): no force inside it, a pull toward the nearest boundary outside it.\nSensors: average, max or min.\nTakes stress from the shaft below.
tile.createlegacygizmos.mouse_flight_controller.name=Flight Control Terminal
tile.createlegacygizmos.mouse_flight_controller.tip=Mouse flight: the craft follows the bound seat's view with pitch, yaw and automatic bank.\nBind a seat first with the Tool Gun (seat, then terminal).\nA rising proxy Mode pulse toggles it.\nTakes stress from the shaft below.
tile.createlegacygizmos.attitude_display.name=Attitude Display
tile.createlegacygizmos.attitude_display.tip=Active when placed: a hologram above it with a level horizon grid (world frame) and the craft's body axes (X red, Y green, Z blue).
tile.createlegacygizmos.hud_projector.name=Flight HUD Projector
tile.createlegacygizmos.hud_projector.tip=Projects the pitch / yaw / roll and velocity HUD into the view of everyone aboard.
tile.createlegacygizmos.forward_indicator.name=Forward Indicator
tile.createlegacygizmos.forward_indicator.tip=Its arrow records the craft's forward for every display and controller on board. Goggles show N / E / S / W.
tile.createlegacygizmos.flight_control_redstone_proxy.name=Flight Control Redstone Proxy
tile.createlegacygizmos.flight_control_redstone_proxy.tip=Maps each of its 6 faces to an action of the devices linked to it (Master Switch, +-X/Y/Z, Mode pulse, Level).\nAnalog inputs on the same action add up, capped at 15.\nLink devices with the Tool Gun.
tile.createlegacygizmos.smart_vector_thruster.name=Smart Vector Thruster
tile.createlegacygizmos.smart_vector_thruster.tip=Burns fluid fuel piped into the 4 faces across the nozzle (lava, diesel, biodiesel, gasoline, kerosene and more).\nNeeds a Smart Vector Thruster Nozzle fitted.\nGimballed nozzle, up to 30 degrees.\nDye recolours the flame.
tile.createlegacygizmos.smart_vector_thruster_small.name=Small Smart Vector Thruster
tile.createlegacygizmos.smart_vector_thruster_small.tip=Fuel in through the base underside; built-in tank 1000 mB; about 500 mB/min at full thrust, scaled by actual thrust.\nNozzle built in, with pan / tilt drive and idle yaw / pitch.
tile.createlegacygizmos.smart_vector_ion_thruster.name=Smart Vector Ion Thruster
tile.createlegacygizmos.smart_vector_ion_thruster.tip=Runs on FE into any of the 4 side faces (or the craft's power bus).\nUse goggles to inspect energy.
tile.createlegacygizmos.smart_vector_ion_thruster_small.name=Small Smart Vector Ion Thruster
tile.createlegacygizmos.smart_vector_ion_thruster_small.tip=Built-in battery 100,000 FE; 250 FE/tick at full thrust, scaled by actual thrust.
tile.createlegacygizmos.creative_smart_vector_thruster.name=Creative Smart Vector Thruster
tile.createlegacygizmos.creative_smart_vector_thruster.tip=No fuel, FE or nozzle needed.
tile.createlegacygizmos.creative_smart_vector_thruster_small.name=Creative Small Smart Vector Thruster
tile.createlegacygizmos.creative_smart_vector_thruster_small.tip=No fuel, FE or nozzle needed.
tile.createlegacygizmos.copycat_integrated_sail_i.name=Copycat Integrated Sail I
tile.createlegacygizmos.copycat_integrated_sail_ii.name=Copycat Integrated Sail II
tile.createlegacygizmos.copycat_integrated_sail_iii.name=Copycat Integrated Sail III
tile.createlegacygizmos.copycat_integrated_sail_i.tip=A lifting surface that takes the look of any full block used on it. Shape and material do not change lift; the tier does.\nSneak + empty hand: rectangle / triangle.\nAerodynamics are off by default (Default State, Master Switch, or a fixed-wing computer that links it).
tile.createlegacygizmos.copycat_integrated_sail_ii.tip=1.6x the lift of tier I. Sneak + empty hand: rectangle / triangle.
tile.createlegacygizmos.copycat_integrated_sail_iii.tip=2.4x the lift of tier I. Sneak + empty hand: rectangle / triangle.
tile.createlegacygizmos.navigation_terminal.name=Navigation Terminal
tile.createlegacygizmos.navigation_terminal.tip=Waypoint autopilot: runs automatically while enabled and holding a valid Navigation Profile (use one on it).
tile.createlegacygizmos.aerodynamic_trail_creator.name=Aerodynamic Trail Creator
tile.createlegacygizmos.aerodynamic_trail_creator.tip=Wing-tip trail ribbons while the craft flies faster than its minimum speed.
tile.createlegacygizmos.arrester_hook.name=Tailhook
tile.createlegacygizmos.arrester_hook.tip=Catches an arresting cable stretched between two Arresting Cable Anchors and brakes the craft to a stop.
tile.createlegacygizmos.arrester_wire.name=Arresting Cable Anchor
tile.createlegacygizmos.arrester_wire.tip=Place two facing each other (up to 32 blocks apart): a cable runs between them for tailhooks.
item.createlegacygizmos.smart_vector_thruster_nozzle.name=Smart Vector Thruster Nozzle
item.createlegacygizmos.navigation_profile.name=Navigation Profile
item.createlegacygizmos.navigation_profile_builder.name=Navigation Profile Builder
item.createlegacygizmos.calculator.name=Calculator
item.createlegacygizmos.flight_control_tool_gun.name=Flight Control Tool Gun
item.createlegacygizmos.control_unit.name=Control Unit
item.createlegacygizmos.incomplete_control_unit.name=Incomplete Control Unit
gizmos.tip.svt_nozzle=Fit it to a Smart Vector Thruster (used up in survival). Without it a standard thruster gives no thrust.\nSneak + empty hand takes it back out.
gizmos.tip.nav_profile=Waypoints for a Navigation Terminal. Edit it with a Navigation Profile Builder in your other hand.
gizmos.tip.nav_builder=Use with a Navigation Profile in your other hand: name, waypoints, offset frame, attitude, throttle.
gizmos.tip.calculator=Use on a block of a craft to record its pose, mass and thrust; use in the air to read the records.
gizmos.tip.tool_gun=Use a device to select it, then a computer or proxy to link / unlink it.\nSneak + use a computer or proxy: clear its links.\nLeft-click: link lines on / off (never breaks blocks).\n+1.5 block reach.
gizmos.tip.lens=Insert into a Thruster's lens slot: Focused Mode - the thruster stops burning fuel and runs on FE from cables or the power bus (the ION Thruster).
gizmos.read.links=Links
gizmos.read.value=Reading
gizmos.read.forward=Forward
gizmos.read.profile=Profile
gizmos.read.nozzle=Nozzle
gizmos.msg.nav_hold_profile=Hold a Navigation Profile in your other hand
gizmos.msg.calc_no_craft=Not a block of a craft
gizmos.msg.calc_recorded=Craft recorded (%s)
gizmos.msg.gun_cleared=Cleared the links of %s
gizmos.msg.gun_wrong=That cannot be linked there
gizmos.msg.gun_unlinked=Unlinked %s from %s
gizmos.msg.gun_linked=Linked %s to %s
gizmos.msg.gun_selected=Selected %s
gizmos.msg.gun_lines_on=Link lines shown
gizmos.msg.gun_lines_off=Link lines hidden
gizmos.fc.on=On
gizmos.fc.off=Off
gizmos.fc.apply=Apply
gizmos.fc.cancel=Cancel
gizmos.fc.confirm=Confirm
gizmos.fc.exit=Exit
gizmos.fc.save=Save
gizmos.fc.reset=Reset
gizmos.fc.reset_flame=Reset Flame Color
gizmos.fc.supply_panel=Fuel / power panel
gizmos.fc.controller_summary=Controller Summary
gizmos.fc.capture=(blank = capture)
gizmos.fc.default_coupling=Default Coupling: %s
gizmos.fc.default_enabled=Default Enabled: %s
gizmos.fc.presets=Control Strength
gizmos.fc.presets_tip=Weak / Medium / Strong P and D
gizmos.fc.preset.0=Control strength: Weak
gizmos.fc.preset.1=Control strength: Medium
gizmos.fc.preset.2=Control strength: Strong
gizmos.fc.default_short=Default: %s
gizmos.fc.tab.work=Work Mode
gizmos.fc.tab.debug=Debug Mode
gizmos.fc.tab.wing=Fixed-wing config
gizmos.fc.tab.sonic=Sonic boom config
gizmos.fc.no_power=! NO POWER - connect a Power Inlet / Grid Inlet
gizmos.fc.counts=Controller: %s  Engine: %s  Mount: %s
gizmos.fc.controllers=%s Controller(s) (%s Active)
gizmos.fc.no_controllers=No linked controllers
gizmos.fc.engines=%s Engine(s) (%s Active)
gizmos.fc.no_engines=No engines linked
gizmos.fc.cannot_apply=Cannot apply requested wrench: no usable thruster
gizmos.fc.gravity=Consider Gravity: %s
gizmos.fc.iterations=Iteration presets
gizmos.fc.preview=Preview Thrust
gizmos.fc.apply_thrust=Apply Thrust
gizmos.fc.debug_stop=Stop test (back to Work Mode)
gizmos.fc.sails=Fixed sails on this body: %s
gizmos.fc.sails_note=Lift, drag and torque of linked sails included
gizmos.fc.wings=Drive linked sails: %s
gizmos.fc.speed_now=Speed now: %.1f m/s
gizmos.fc.boom=Sonic boom: %s
gizmos.fc.boomspeed=Boom speed: %s m/s
gizmos.fc.linked_blocks=Linked Blocks
gizmos.fc.no_links=(no blocks linked)
gizmos.fc.face_input=Face Input
gizmos.fc.channel_input=Channel Input
gizmos.fc.channel_note=Channels: put a Create Redstone Link against a face of the proxy - its signal comes in through that face.
gizmos.fc.face.front=Front
gizmos.fc.face.back=Back
gizmos.fc.face.left=Left
gizmos.fc.face.right=Right
gizmos.fc.face.top=Top
gizmos.fc.face.bottom=Bottom
gizmos.fc.act.none=None
gizmos.fc.act.master=Master Switch (ON/OFF)
gizmos.fc.act.plus_x=+X
gizmos.fc.act.minus_x=-X
gizmos.fc.act.plus_y=+Y
gizmos.fc.act.minus_y=-Y
gizmos.fc.act.plus_z=+Z (forward)
gizmos.fc.act.minus_z=-Z (back)
gizmos.fc.act.mode=Mode pulse
gizmos.fc.act.level=Level (throttle)
gizmos.fc.redstone=Redstone
gizmos.fc.redstone_tip=Redstone: link a Redstone Proxy to the terminal.\nMaster Switch turns it on / off.
gizmos.fc.nav_auto=Navigation starts automatically while the terminal is enabled and a valid profile is loaded.
gizmos.fc.default_nav=Default: %s
gizmos.fc.enabled=Enabled
gizmos.fc.disabled=Disabled
gizmos.fc.pathaa=Path AA: %s
gizmos.fc.terminal_enabled=Terminal Enabled
gizmos.fc.terminal_disabled=Terminal Disabled
gizmos.fc.block_reason=Block reason
gizmos.fc.builder_title=Navigation Profile Builder
gizmos.fc.profile_name=Profile Name
gizmos.fc.path_mode=Path mode
gizmos.fc.waypoint=Waypoint
gizmos.fc.frame=Offset frame: %s
gizmos.fc.frame_world=World
gizmos.fc.frame_rel=Start position
gizmos.fc.attitude=Attitude: %s
gizmos.fc.att.0=Face path
gizmos.fc.att.1=Fixed heading
gizmos.fc.att.2=Free
gizmos.fc.yaw_deg=Yaw deg
gizmos.fc.lin=Linear Velocity Throttle: %s / 15
gizmos.fc.vars=Available Variables
gizmos.fc.use_here=Waypoint = where I stand
gizmos.fc.default_behavior=Default Behavior Active
gizmos.fc.default_on=Default ON
gizmos.fc.default_off=Default OFF
gizmos.fc.alpha=Alpha
gizmos.fc.calc_title=Calculator - recorded craft
gizmos.fc.calc_empty=Use the Calculator on a block of a craft to record it.
gizmos.fc.cfg.default=Default State
gizmos.fc.cfg.mode=Mode
gizmos.fc.cfg.mode.level=Level
gizmos.fc.cfg.mode.level_heading=Level + Heading
gizmos.fc.cfg.mode.hold=Hold Attitude
gizmos.fc.cfg.p=P
gizmos.fc.cfg.d=D
gizmos.fc.cfg.nose=Nose
gizmos.fc.cfg.nose.n=N
gizmos.fc.cfg.nose.e=E
gizmos.fc.cfg.nose.s=S
gizmos.fc.cfg.nose.w=W
gizmos.fc.cfg.hmode=Hold Mode
gizmos.fc.cfg.hmode.current=Hold Current
gizmos.fc.cfg.hmode.set=Hold Set
gizmos.fc.cfg.hmode.minimum=Minimum
gizmos.fc.cfg.delay=Delay
gizmos.fc.cfg.step=Step
gizmos.fc.cfg.alt=Altitude
gizmos.fc.cfg.alt.off=Off
gizmos.fc.cfg.alt.current=Hold Current
gizmos.fc.cfg.alt.set=Hold Set
gizmos.fc.cfg.alt.minimum=Minimum
gizmos.fc.cfg.altset=Set Altitude
gizmos.fc.cfg.max=Max speed
gizmos.fc.cfg.cx=Couple X (sideways)
gizmos.fc.cfg.cy=Couple Y (vertical)
gizmos.fc.cfg.cz=Couple Z (forward)
gizmos.fc.cfg.xmax=Pitch rate max
gizmos.fc.cfg.ymax=Yaw rate max
gizmos.fc.cfg.zmax=Roll rate max
gizmos.fc.cfg.dmode=Distance Mode
gizmos.fc.cfg.dmode.average=Average
gizmos.fc.cfg.dmode.max=Max
gizmos.fc.cfg.dmode.min=Min
gizmos.fc.cfg.lower=Lower
gizmos.fc.cfg.upper=Upper
gizmos.fc.cfg.invert=Invert Selection
gizmos.fc.cfg.range=Sensor range
gizmos.fc.cfg.xhair=Nose crosshair distance
gizmos.fc.cfg.preset=Preset
gizmos.fc.cfg.preset.agile=Agile
gizmos.fc.cfg.preset.steady=Steady
gizmos.fc.cfg.maxbank=Maximum bank
gizmos.fc.cfg.fullbank=Full-bank angle
gizmos.fc.cfg.height=Projection Height
gizmos.fc.cfg.scale=Projection
gizmos.fc.cfg.ground=Ground Height
gizmos.fc.cfg.plane=Ground Plane
gizmos.fc.cfg.axes=Body Axes
gizmos.fc.cfg.offset=Forward Offset
gizmos.fc.cfg.size=HUD Size
gizmos.fc.cfg.flame=Mode
gizmos.fc.cfg.flame.cone=Cone Flame
gizmos.fc.cfg.flame.jet=Jet Flame
gizmos.fc.cfg.flame.off=No Flame
gizmos.fc.cfg.deflect=Max Deflection
gizmos.fc.cfg.nspeed=Nozzle Speed
gizmos.fc.cfg.length=Flame Length
gizmos.fc.cfg.volume=Volume
gizmos.fc.cfg.maxthrust=Max Thrust
gizmos.fc.cfg.svmode=Control Mode
gizmos.fc.cfg.svmode.smart=Smart Takeover
gizmos.fc.cfg.svmode.player=Player Control
gizmos.fc.cfg.svmode.computer=Computer Control
gizmos.fc.cfg.idleyaw=Idle Yaw
gizmos.fc.cfg.idlepitch=Idle Pitch
gizmos.fc.cfg.att=Attitude
gizmos.fc.cfg.att.off=Off
gizmos.fc.cfg.att.level=Level
gizmos.fc.cfg.att.level_heading=Level + Heading
gizmos.fc.cfg.att.hold=Hold Attitude
gizmos.fc.cfg.vel=Velocity Coupler
gizmos.fc.cfg.ang=Angular Velocity Coupler
gizmos.fc.cfg.gravity=Consider Gravity
gizmos.fc.cfg.brake=Cable brake
gizmos.fc.cfg.trail.length=Trail Length
gizmos.fc.cfg.trail.thick=Trail Thickness
gizmos.fc.cfg.trail.minspeed=Min Speed
gizmos.fc.cfg.trail.density=Particle Density
gizmos.fc.short.p=P
gizmos.fc.short.d=D
gizmos.fc.short.delay=Delay
gizmos.fc.short.step=Step
gizmos.fc.short.max=Max
gizmos.fc.short.xmax=wx
gizmos.fc.short.ymax=wy
gizmos.fc.short.zmax=wz
gizmos.fc.short.lower=Low
gizmos.fc.short.upper=High
gizmos.fc.short.range=Range
gizmos.fc.short.xhair=X-hair
gizmos.fc.short.maxbank=Bank
gizmos.fc.short.fullbank=Full
"""
lp = os.path.join(R, 'lang/en_us.lang')
s = open(lp).read()
A, B = '# --- flight control (round 4) ---', '# --- end flight control ---'
if A in s: s = s[:s.index(A)] + s[s.index(B) + len(B):]
s = s.replace('gizmos.tip.lens=Use on a thruster: focused, longer plume, +15% thrust\n', '')
s = s.rstrip('\n') + '\n' + A + LANG + B + '\n'
open(lp, 'w').write(s)
print('lang ok')
