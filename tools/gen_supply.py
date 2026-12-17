#!/usr/bin/env python3
"""Supply lines (12-16): own art for the Power Inlet (FE) and Grid Inlet (Power Grid), models, blockstates, lang."""
import json, os
from PIL import Image, ImageDraw
R = os.path.join(os.path.dirname(__file__), '..', 'src/main/resources/assets/createlegacygizmos')
T = os.path.join(R, 'textures/blocks')

def casing(base=(150, 150, 140)):
    im = Image.new('RGBA', (16, 16), base + (255,)); d = ImageDraw.Draw(im)
    d.rectangle([0, 0, 15, 15], outline=(96, 92, 84, 255)); d.rectangle([1, 1, 14, 14], outline=(176, 172, 160, 255))
    for p in [(2, 2), (13, 2), (2, 13), (13, 13)]: d.point(p, (80, 76, 70, 255))
    return im, d

im, d = casing(); d.rectangle([4, 4, 11, 11], fill=(214, 170, 40, 255), outline=(120, 90, 20, 255))
d.polygon([(8, 5), (6, 8), (8, 8), (7, 10), (10, 7), (8, 7), (9, 5)], fill=(40, 30, 10, 255)); im.save(os.path.join(T, 'power_inlet_side.png'))
im, d = casing(); d.ellipse([5, 5, 10, 10], fill=(60, 60, 64, 255), outline=(214, 170, 40, 255)); d.point((7, 7), (200, 200, 200, 255)); d.point((8, 8), (200, 200, 200, 255))
im.save(os.path.join(T, 'power_inlet_top.png'))
im, d = casing((120, 110, 100)); d.rectangle([3, 3, 12, 12], fill=(60, 56, 52, 255))
d.rectangle([4, 6, 6, 9], fill=(206, 112, 60, 255)); d.rectangle([9, 6, 11, 9], fill=(206, 112, 60, 255))
d.text((4, 10), '', fill=(0, 0, 0, 255)); im.save(os.path.join(T, 'grid_inlet_side.png'))
im, d = casing((120, 110, 100)); d.rectangle([2, 2, 13, 13], outline=(206, 112, 60, 255)); d.line([4, 8, 11, 8], fill=(220, 220, 220, 255))
im.save(os.path.join(T, 'grid_inlet_top.png'))

def model(name, side, top, box=None):
    m = {'parent': 'block/cube', 'textures': {'particle': side, 'north': side, 'south': side, 'east': side, 'west': side, 'up': top, 'down': top}}
    json.dump(m, open(os.path.join(R, 'models/block', name + '.json'), 'w'), indent=1)
    json.dump({'parent': 'createlegacygizmos:block/' + name}, open(os.path.join(R, 'models/item', name + '.json'), 'w'), indent=1)

model('power_inlet', 'createlegacygizmos:blocks/power_inlet_side', 'createlegacygizmos:blocks/power_inlet_top')
model('grid_inlet', 'createlegacygizmos:blocks/grid_inlet_side', 'createlegacygizmos:blocks/grid_inlet_top')
json.dump({'variants': {'normal': {'model': 'createlegacygizmos:power_inlet'}}}, open(os.path.join(R, 'blockstates/power_inlet.json'), 'w'), indent=1)
json.dump({'variants': {'facing=' + f: {'model': 'createlegacygizmos:grid_inlet', 'y': y} for f, y in [('north', 0), ('east', 90), ('south', 180), ('west', 270)]}},
          open(os.path.join(R, 'blockstates/grid_inlet.json'), 'w'), indent=1)

LANG = """
# supply lines (12-16)
tile.createlegacygizmos.power_inlet.name=Power Inlet
tile.createlegacygizmos.grid_inlet.name=Grid Inlet
gizmos.cfg.mixture=Mixture %
gizmos.cfg.flow=Fuel flow limit (mB/s)
gizmos.cfg.source=Fuel source
gizmos.cfg.source.engine=Engine tank
gizmos.cfg.source.ship=Ship tanks
gizmos.cfg.source.both=Engine + ship
gizmos.cfg.igniter=Electric igniter
gizmos.cfg.priority=Power priority
gizmos.cfg.breaker=Breaker (A, 0 = none)
gizmos.cfg.tripped=Breaker tripped
gizmos.read.tank=Tank
gizmos.read.burner=Burner
gizmos.read.power=Power
gizmos.read.volts=Voltage
gizmos.read.amps=Current
gizmos.read.computer=Computer
gizmos.hud.no_power=! FLIGHT COMPUTER: NO POWER
gizmos.hud.flameout=! FLAME-OUT: %s engine(s)
gizmos.hud.starved=FUEL STARVATION: %s engine(s)
gizmos.hud.low_fuel=LOW FUEL: %s engine(s)
gizmos.hud.low_power=LOW POWER: %s thruster(s)
gizmos.supply.tab.fuel=Fuel
gizmos.supply.tab.power=Power
gizmos.supply.tab.graphs=Graphs
gizmos.supply.settings=Settings
gizmos.supply.output=Output
gizmos.supply.state.off=Shut down
gizmos.supply.state.running=Running
gizmos.supply.state.low=Low fuel
gizmos.supply.state.starved=Fuel starvation
gizmos.supply.state.flameout=FLAME-OUT
gizmos.supply.state.igniting=Igniting
gizmos.supply.fuel=Fuel
gizmos.supply.empty=(empty)
gizmos.supply.no_fuel=No fuel
gizmos.supply.impulse=Impulse
gizmos.supply.energy=Energy
gizmos.supply.flow=Flow
gizmos.supply.endurance=Endurance
gizmos.supply.supplied=Supplied
gizmos.supply.mixture=Mixture
gizmos.supply.lean=Lean: saves fuel
gizmos.supply.rich=Rich: more push, thirsty
gizmos.supply.stoich=Stoichiometric
gizmos.supply.flow_limit=Flow limit
gizmos.supply.source=Tank
gizmos.supply.src.engine=Engine tank
gizmos.supply.src.ship=Ship tanks
gizmos.supply.src.both=Both
gizmos.supply.igniter=Igniter
gizmos.supply.off=Off
gizmos.supply.electric=Electric
gizmos.supply.mix_effect=Mixture: thrust %s%%, fuel use %s%%
gizmos.supply.no_elec=No electric side
gizmos.supply.volts=Bus volts
gizmos.supply.power=Power in
gizmos.supply.rated=Rated
gizmos.supply.amps=Current
gizmos.supply.demand=Demand
gizmos.supply.met=Demand met
gizmos.supply.buffer=Buffer
gizmos.supply.grandfathered=Older build: runs free until a supply is fitted
gizmos.supply.tripped=BREAKER TRIPPED - reset below
gizmos.supply.brownout=Brown-out: not enough power
gizmos.supply.ok=Supply OK
gizmos.supply.priority=Priority
gizmos.supply.prio.0=Low
gizmos.supply.prio.1=Normal
gizmos.supply.prio.2=High
gizmos.supply.prio.3=Critical
gizmos.supply.breaker=Breaker
gizmos.supply.none=none
gizmos.supply.reset=Reset breaker
gizmos.supply.trip=Trip (isolate)
gizmos.supply.g.thrust=Thrust (60 s)
gizmos.supply.g.flow=Fuel flow
gizmos.supply.g.fuel=Tank level
gizmos.supply.g.power=Power in
gizmos.supply.g.volts=Bus voltage
"""
p = os.path.join(R, 'lang/en_us.lang')
s = open(p).read()
if 'supply lines (12-16)' not in s: open(p, 'a').write(LANG)
print('ok')
