#!/usr/bin/env python3
"""Lang + crafting recipes for Create Legacy+: Gadgets & Gizmos (all text written by us)."""
import json, os
ROOT = os.path.join(os.path.dirname(__file__), '..', 'src', 'main', 'resources', 'assets', 'createlegacygizmos')
M = 'createlegacygizmos'

BLOCKS = {
 'thruster': 'Thruster', 'mini_thruster': 'Mini Thruster', 'beam_thruster': 'Beam Thruster', 'rcs_thruster': 'RCS Thruster',
 'fuel_oxidizer': 'Fuel Oxidizer', 'contraption_controller': 'Contraption Controller', 'joystick': 'Analogue Joystick',
 'advanced_contraption_controller': 'Advanced Contraption Controller', 'advanced_data_link': 'Advanced Data Link', 'double_button': 'Double Button',
 'ship_control_module': 'Ship Control Module', 'ship_dock': 'Ship Dock', 'holographic_display': 'Holographic Display', 'acc_display': 'ACC Display',
 'universal_display_adaptor': 'Universal Display Adaptor', 'servo_bearing': 'Servo Bearing', 'aileron_bearing': 'Aileron Bearing',
 'vector_bearing': 'Vector Bearing', 'scissor_piston': 'Scissor Piston', 'smart_gearbox': 'Smart Gearbox', 'bidirectional_gearshift': 'Bi-Directional Gearshift',
 'variable_transmission': 'Variable Transmission', 'ratchet_cogwheel': 'Ratchet Cogwheel', 'physics_gantry_shaft': 'Physics Gantry Shaft',
 'physics_gantry_carriage': 'Physics Gantry Carriage', 'claw': 'Claw', 'industrial_alternator': 'Industrial Alternator', 'industrial_motor': 'Industrial Motor',
 'andesite_cable': 'Andesite Cable', 'blackstone_alloy_block': 'Block of Blackstone Alloy',
 'smart_vault': 'Smart Vault', 'smart_tank': 'Smart Tank', 'smart_battery': 'Smart Battery', 'hull_door': 'Hull Door', 'ship_coupler': 'Ship Coupler',
 'belt_wheel': 'Belt Wheel'}
ITEMS = {
 'thruster_lens': 'Thruster Lens', 'propulsion_upgrade': 'Propulsion Upgrade', 'smelting_upgrade': 'Smelting Upgrade', 'smoking_upgrade': 'Smoking Upgrade',
 'haunting_upgrade': 'Haunting Upgrade', 'blackstone_alloy': 'Blackstone Alloy', 'blackstone_sheet': 'Blackstone Sheet', 'computation_mechanism': 'Computation Mechanism',
 'contraption_network_linker': 'Contraption Network Linker', 'configuration_clipboard': 'Configuration Clipboard', 'shipping_schedule': 'Shipping Schedule',
 'physics_staff': 'Physics Staff', 'smart_goggles': 'Smart Goggles', 'portable_contraption_controller': 'Portable Contraption Controller',
 'portable_advanced_contraption_controller': 'Portable Advanced Contraption Controller', 'powered_zipline': 'Powered Zipline', 'entity_launcher': 'Entity Launcher',
 'player_mannequin': 'Player Mannequin', 'shipping_manifest': 'Shipping Manifest', 'smart_tablet': 'Smart Tablet'}

T = {
 'itemGroup.%s' % M: 'Create Legacy+: Gadgets & Gizmos',
 'gizmos.cfg.on': 'On', 'gizmos.cfg.off': 'Off',
 # settings
 'gizmos.cfg.control': 'Control', 'gizmos.cfg.control.auto': 'Flight computer', 'gizmos.cfg.control.redstone': 'Redstone', 'gizmos.cfg.control.always': 'Always on', 'gizmos.cfg.control.link': 'Redstone Link',
 'gizmos.cfg.limit': 'Throttle limit %%', 'gizmos.cfg.group': 'Thruster group', 'gizmos.cfg.plume': 'Show plume', 'gizmos.cfg.damage': 'Exhaust burns', 'gizmos.cfg.length': 'Plume length %%', 'gizmos.cfg.extension': 'Max extension',
 'gizmos.cfg.yaw': 'Yaw (turning)', 'gizmos.cfg.translate': 'Strafe / brake',
 'gizmos.cfg.hover': 'Hover when idle', 'gizmos.cfg.level': 'Auto-level', 'gizmos.cfg.heading': 'Hold heading', 'gizmos.cfg.altitude': 'Hold altitude',
 'gizmos.cfg.speed': 'Max speed (m/s)', 'gizmos.cfg.climb': 'Climb rate (m/s)', 'gizmos.cfg.dac': 'Link level (DAC)', 'gizmos.cfg.trails': 'Motion trails',
 'gizmos.cfg.computer': 'Run program', 'gizmos.cfg.autopilot': 'Autopilot (schedule)', 'gizmos.cfg.cruise': 'Cruise height (+m)',
 'gizmos.cfg.name': 'Dock name', 'gizmos.cfg.refuel': 'Refuel docked ships', 'gizmos.cfg.hold_redstone': 'Redstone holds ship',
 'gizmos.cfg.mode': 'Mode', 'gizmos.cfg.mode.transmit': 'Transmit', 'gizmos.cfg.mode.receive': 'Receive',
 'gizmos.cfg.source': 'Reads', 'gizmos.cfg.source.redstone': 'Redstone', 'gizmos.cfg.source.comparator': 'Comparator', 'gizmos.cfg.source.readout': 'Machine read-out',
 'gizmos.cfg.mode_red': 'Red button', 'gizmos.cfg.mode_blue': 'Blue button',
 'gizmos.cfg.mode_red.pulse': 'Pulse', 'gizmos.cfg.mode_red.toggle': 'Toggle', 'gizmos.cfg.mode_red.hold': 'Hold 2 s',
 'gizmos.cfg.mode_blue.pulse': 'Pulse', 'gizmos.cfg.mode_blue.toggle': 'Toggle', 'gizmos.cfg.mode_blue.hold': 'Hold 2 s',
 'gizmos.cfg.radius': 'Scan radius', 'gizmos.cfg.size': 'Hologram size', 'gizmos.cfg.height': 'Height', 'gizmos.cfg.spin': 'Spin', 'gizmos.cfg.labels': 'Status tags',
 'gizmos.cfg.tint': 'Colour', 'gizmos.cfg.tint.cyan': 'Cyan', 'gizmos.cfg.tint.green': 'Green', 'gizmos.cfg.tint.amber': 'Amber', 'gizmos.cfg.tint.white': 'White',
 'gizmos.cfg.page': 'Page', 'gizmos.cfg.page.telemetry': 'Flight telemetry', 'gizmos.cfg.page.graph': 'ACC values', 'gizmos.cfg.page.adaptor': 'Adaptor source',
 'gizmos.cfg.color': 'Colour', 'gizmos.cfg.color.green': 'Green', 'gizmos.cfg.color.amber': 'Amber', 'gizmos.cfg.color.cyan': 'Cyan', 'gizmos.cfg.color.white': 'White',
 'gizmos.cfg.drive': 'Driven by', 'gizmos.cfg.drive.redstone': 'Redstone', 'gizmos.cfg.drive.pitch': 'Pilot W/S', 'gizmos.cfg.drive.yaw': 'Pilot A/D', 'gizmos.cfg.drive.roll': 'Pilot A/D (roll)',
 'gizmos.cfg.drive.lift': 'Pilot Space/X', 'gizmos.cfg.drive.command': 'Node graph', 'gizmos.cfg.drive.stabilize': 'Stabilize', 'gizmos.cfg.drive.keys': 'Pilot keys', 'gizmos.cfg.drive.lift keys': 'Pilot Space/X',
 'gizmos.cfg.max': 'Max angle', 'gizmos.cfg.rate': 'Speed (deg/tick)', 'gizmos.cfg.invert': 'Invert',
 'gizmos.cfg.rotor': 'Rotor thrusters', 'gizmos.cfg.rotor.auto': 'Flight computer', 'gizmos.cfg.rotor.redstone': 'Redstone', 'gizmos.cfg.rotor.always': 'Always',
 'gizmos.cfg.thrust': 'Thrust', 'gizmos.cfg.thrust.auto': 'Flight computer', 'gizmos.cfg.thrust.redstone': 'Redstone', 'gizmos.cfg.thrust.always': 'Always',
 'gizmos.cfg.lift': 'Lift %%', 'gizmos.cfg.lane_x': 'East-West lane %%', 'gizmos.cfg.lane_z': 'North-South lane %%', 'gizmos.cfg.lane_y': 'Up-Down lane %%',
 'gizmos.cfg.rpm': 'Target RPM',
 # read-outs
 'gizmos.read.thrust': 'Thrust', 'gizmos.read.fuel': 'Fuel', 'gizmos.read.energy': 'Energy', 'gizmos.read.upgrades': 'Upgrades', 'gizmos.read.oxidizer': 'Oxidizer',
 'gizmos.read.nozzle': 'Nozzle', 'gizmos.read.pilot': 'Pilot keys', 'gizmos.read.graph': 'Program', 'gizmos.read.status': 'Status', 'gizmos.read.dock': 'Dock',
 'gizmos.read.link': 'Link', 'gizmos.read.red': 'Red', 'gizmos.read.blue': 'Blue', 'gizmos.read.hologram': 'Hologram', 'gizmos.read.source': 'Source',
 'gizmos.read.alt': 'Altitude', 'gizmos.read.speed': 'Speed', 'gizmos.read.heading': 'Heading', 'gizmos.read.mass': 'Mass', 'gizmos.read.computer': 'Flight computer',
 'gizmos.read.angle': 'Angle', 'gizmos.read.rotor_thrusters': 'Rotor thrusters', 'gizmos.read.plates': 'Lifting plates', 'gizmos.read.gimbal': 'Gimbal',
 'gizmos.read.carried': 'Carrying', 'gizmos.read.extension': 'Extension', 'gizmos.read.claw': 'Claw', 'gizmos.read.inverted': 'Inverted faces',
 'gizmos.read.redstone': 'Redstone', 'gizmos.read.ratchet': 'Ratchet', 'gizmos.read.ratio': 'Ratio', 'gizmos.read.fe_out': 'Output', 'gizmos.read.target': 'Target',
 'gizmos.read.rpm': 'RPM', 'gizmos.read.stress': 'Stress', 'gizmos.read.fluid': 'Tank', 'gizmos.read.items': 'Items',
 # messages
 'gizmos.msg.upgrade_has': 'That upgrade is already fitted', 'gizmos.msg.upgrade_full': 'Both upgrade slots are full (sneak + empty hand takes them out)',
 'gizmos.msg.thruster_emptied': 'Thruster emptied: upgrades, lens and fuel returned', 'gizmos.msg.freq_set': 'Frequency set: %s',
 'gizmos.msg.rcs_auto': 'Nozzle %s back on the flight computer', 'gizmos.msg.schedule_set': 'Shipping Schedule loaded (%s stops)',
 'gizmos.msg.button_mode': 'Mode: %s', 'gizmos.msg.vector_blocked': 'Something is in the way - clear the block in front first',
 'gizmos.msg.no_rail': 'A carriage must sit against a Physics Gantry Shaft', 'gizmos.msg.face_inverted': '%s face inverted', 'gizmos.msg.face_normal': '%s face normal',
 'gizmos.msg.ratchet_cw': 'Ratchet passes clockwise rotation only', 'gizmos.msg.ratchet_ccw': 'Ratchet passes counter-clockwise rotation only',
 'gizmos.msg.linker_selected': 'Linking to %s (%s components). Click machines to add / remove them', 'gizmos.msg.linker_none': 'Sneak-click an Advanced Contraption Controller or Holographic Display first',
 'gizmos.msg.linker_lost': 'The selected controller is gone', 'gizmos.msg.linker_not_machine': 'Not a machine', 'gizmos.msg.linker_added': '%s linked as #%s',
 'gizmos.msg.linker_removed': '%s unlinked', 'gizmos.msg.linker_full': 'Already 32 components linked',
 'gizmos.msg.clipboard_copied': 'Copied the settings of %s', 'gizmos.msg.clipboard_pasted': 'Settings pasted', 'gizmos.msg.clipboard_wrong': 'These settings belong to a different block',
 'gizmos.msg.clipboard_cleared': 'Clipboard cleared', 'gizmos.msg.remote_bound': 'Paired', 'gizmos.msg.remote_unbound': 'Sneak-click its controller to pair it first',
 'gizmos.msg.remote_on': 'Remote control ON - your movement keys now fly the ship', 'gizmos.msg.remote_off': 'Remote control off',
 'gizmos.msg.staff_no_air': 'The staff needs air from a worn Copper Backtank', 'gizmos.msg.staff_no_ship': 'No physics ship there', 'gizmos.msg.staff_grab': 'Holding %s t - look to drag, sneak + scroll for reach, left click pins',
 'gizmos.msg.staff_release': 'Released', 'gizmos.msg.staff_pin': 'Pinned in place', 'gizmos.msg.staff_unpin': 'Released %s pinned ships',
 'gizmos.msg.zipline_no_rope': 'Aim at a rope (between a Rope Winch and a Rope Connector)', 'gizmos.msg.launcher_instant': 'Instant shots', 'gizmos.msg.launcher_charge': 'Charged shots',
 # tooltips
 'gizmos.tip.lens': 'Use on a thruster: focused, longer plume, +15% thrust', 'gizmos.tip.upgrade_propulsion': 'Thruster upgrade: +30% thrust, +30% fuel use',
 'gizmos.tip.upgrade_smelting': 'Thruster upgrade: items in the exhaust get smelted', 'gizmos.tip.upgrade_smoking': 'Thruster upgrade: food in the exhaust gets cooked',
 'gizmos.tip.upgrade_haunting': 'Thruster upgrade: soul-fire exhaust haunts items (sand -> soul sand, stone -> netherrack...)',
 'gizmos.tip.linker': 'Sneak-click an Advanced Contraption Controller / Holographic Display to select it,\\nthen click tanks, engines, motors, thrusters to link them',
 'gizmos.tip.clipboard': 'Sneak-click: copy a gizmo\'s settings. Click: paste. Sneak in the air: clear',
 'gizmos.tip.schedule': 'Use: edit the stops (Ship Dock names + wait).\\nClick an Advanced Contraption Controller on a Ship Control Module to load it',
 'gizmos.tip.staff': 'Use: grab a physics ship, drag it with your look\\nSneak + scroll: reach. Left click: pin. Sneak + use: let all pins go',
 'gizmos.tip.goggles': 'Shows what machines are doing: thrust, fuel, angles, links',
 'gizmos.tip.portable_controller': 'Sneak-click a Contraption Controller to pair; use: fly the ship remotely (use again: stop); sneak-use: its own screen',
 'gizmos.tip.portable_acc': 'Sneak-click an Advanced Contraption Controller to pair; use: open its node editor anywhere; sneak-use: its own screen',
 'gizmos.tip.zipline': 'Use near a rope: ride it. W / S drive, no key = slide, sneak = off',
 'gizmos.tip.launcher': 'Hold use to charge, let go to fire. Hooked a block? Hold use to pull yourself.\\nSneak + use: instant / charged shots',
 'gizmos.tip.controller': 'Sit at it to fly: W/S/A/D, Space/X, Ctrl. Sneak-click: flight computer settings. Click with an item: key frequencies (DAC)',
 'gizmos.tip.joystick': 'Sit at it to fly or drive: the stick gives 0-15 redstone per side. Sneak-click: settings',
 # hud / gui
 'gizmos.hud.speed': 'SPD', 'gizmos.hud.alt': 'ALT', 'gizmos.hud.alt_hold': 'ALT HOLD %s', 'gizmos.hud.thrust': 'THR', 'gizmos.hud.fuel': 'FUEL',
 'gizmos.hud.fc_on': 'FLIGHT COMPUTER', 'gizmos.hud.fc_off': 'MANUAL', 'gizmos.hud.auto': 'AUTOPILOT', 'gizmos.hud.remote': 'REMOTE CONTROL',
 'gizmos.gui.save': 'Save', 'gizmos.gui.close': 'Close', 'gizmos.gui.template_blank': 'Blank', 'gizmos.gui.template_alt': 'Altitude hold',
 'gizmos.gui.template_groups': 'Thruster groups', 'gizmos.gui.template_hover': 'Redstone hover', 'gizmos.gui.ship_show': 'Ship view', 'gizmos.gui.ship_hide': 'Hide ship',
 'gizmos.gui.saved': 'Saved (%s nodes) - running now', 'gizmos.gui.template_loaded': 'Template loaded - Save to run it', 'gizmos.gui.linked': '%s components linked',
 'gizmos.gui.ship_view': 'Ship: %s blocks (drag to turn)', 'gizmos.gui.no_components': 'Link machines with the Contraption Network Linker',
 'gizmos.gui.frequencies': 'Key frequencies (2 items each)', 'gizmos.gui.dock': 'Ship Dock', 'gizmos.gui.wait': 'Wait (s)',
 'gizmos.cat.input': 'Inputs', 'gizmos.cat.math': 'Maths', 'gizmos.cat.logic': 'Logic', 'gizmos.cat.output': 'Outputs',
}
T.update({'gizmos.gui.apply': 'Apply', 'gizmos.gui.grid': 'Grid %s', 'gizmos.gui.templates': 'Templates', 'gizmos.gui.linker': 'Linker', 'gizmos.gui.main_graph': 'Main Graph', 'gizmos.gui.scm_graph': 'SCM Graph', 'gizmos.gui.search_nodes': 'Search nodes...', 'gizmos.gui.node_library': 'NODE LIBRARY', 'gizmos.gui.search_graph': 'Search graph', 'gizmos.gui.zoom': 'ZOOM', 'gizmos.gui.nodes': 'NODES', 'gizmos.gui.minimap': 'MINIMAP', 'gizmos.gui.reset': 'RESET', 'gizmos.gui.template_hint': 'Select a starting template', 'gizmos.gui.shortcuts': 'Shortcuts', 'gizmos.gui.shortcut1': 'Drag empty space: pan', 'gizmos.gui.shortcut2': 'Mouse wheel: zoom (library: scroll)', 'gizmos.gui.shortcut3': 'Drag an output dot onto an input: wire', 'gizmos.gui.shortcut4': 'Right-click a header: delete node, an input: unwire', 'gizmos.gui.shortcut5': 'Drag a slider (Shift: fine), double-click: type', 'gizmos.gui.shortcut6': 'Delete: remove selected   Ctrl+D: duplicate', 'gizmos.gui.shortcut7': 'Ctrl+S: save   Home: reset view', 'gizmos.gui.shortcut8': '.0 on a node: full precision values', 'gizmos.gui.simulation': 'SIMULATION', 'gizmos.gui.scm_hint': 'Live 3D ship - drag to orbit - wheel to zoom - numbers = linked machines', 'gizmos.gui.scm_config': 'SCM Configuration', 'gizmos.gui.scm_sub': 'Autopilot, schedule, vehicle', 'gizmos.gui.vehicle_name': 'Vehicle Name', 'gizmos.gui.apply_name': 'Apply Vehicle Name', 'gizmos.gui.schedule': 'Shipping Schedule', 'gizmos.gui.saved_with': 'Saved with ACC Save (Ctrl+S)', 'gizmos.gui.name_applied': 'Vehicle name applied', 'gizmos.gui.set': 'Set', 'gizmos.cat.system': 'SYSTEM', 'gizmos.cat.sensors': 'SENSORS & I/O', 'gizmos.cat.flow': 'FLOW & LOGIC', 'gizmos.cat.curves': 'CURVES & RESPONSE', 'gizmos.cat.flight': 'FLIGHT CONTROL', 'gizmos.cat.outputs': 'OUTPUTS', 'gizmos.cfg.vehicle': 'Vehicle name', 'gizmos.cfg.page.plotter': 'Plotter', 'gizmos.read.plot': 'Plot', 'gizmos.scm.attached': 'Attached', 'gizmos.scm.on_ship': 'On a ship', 'gizmos.scm.running': 'Flight computer', 'gizmos.scm.thrusters': 'Thrusters', 'gizmos.scm.rcs': 'RCS Thrusters', 'gizmos.scm.bearings': 'Bearings', 'gizmos.scm.engines': 'Controllable Units', 'gizmos.scm.mass': 'Mass', 'gizmos.scm.weight': 'Weight', 'gizmos.scm.lift': 'Lift capacity', 'gizmos.scm.alt': 'Position Y', 'gizmos.scm.speed': 'Speed', 'gizmos.scm.vs': 'Velocity Y', 'gizmos.scm.yaw': 'Yaw', 'gizmos.scm.pitch': 'Pitch', 'gizmos.scm.roll': 'Roll', 'gizmos.scm.com_x': 'Center Mass X', 'gizmos.scm.com_y': 'Center Mass Y', 'gizmos.scm.com_z': 'Center Mass Z', 'gizmos.scm.alt_hold': 'Altitude hold', 'gizmos.scm.stop': 'Next stop'})
T.update({
 'gizmos.cfg.output': 'Push power out of the front', 'gizmos.cfg.drive.shaft': 'Shaft (RPM)',
 'gizmos.read.most': 'Most', 'gizmos.read.coupler': 'Coupler', 'gizmos.read.structure': 'Structure', 'gizmos.read.manifest': 'Manifest', 'gizmos.read.cargo': 'Last cargo',
 'gizmos.msg.belt_first': 'Belt started - now click the second Belt Wheel', 'gizmos.msg.belt_on': 'Belt fitted (%s blocks)', 'gizmos.msg.belt_off': 'Belt taken off',
 'gizmos.msg.belt_bad': 'Belt Wheels must share the same axis, sit in one plane across it and be at most 24 blocks apart',
 'gizmos.msg.manifest_set': 'Manifest lists %s kinds of items', 'gizmos.msg.manifest_collect': 'Manifest: COLLECT (dock -> ship)', 'gizmos.msg.manifest_deliver': 'Manifest: DELIVER (ship -> dock)',
 'gizmos.msg.manifest_in': 'Manifest put into the dock (sneak-click with an empty hand to take it back)',
 'gizmos.msg.tablet_added': 'Tablet: added %s (%s machines)', 'gizmos.msg.tablet_removed': 'Tablet: machine removed', 'gizmos.msg.tablet_cleared': 'Tablet cleared',
 'gizmos.tip.mannequin': 'Place it, then right-click it with armour or tools to dress it. Hit it to pick it back up.',
 'gizmos.tip.manifest': 'Sneak-click a chest: list its items. Right-click: Deliver / Collect. Click a Ship Dock: the dock moves those items when an autopilot ship docks. Packages travel by address on their own.',
 'gizmos.tip.manifest_collect': 'Collect: dock -> ship', 'gizmos.tip.manifest_deliver': 'Deliver: ship -> dock',
 'gizmos.tip.tablet': 'Sneak-click machines to add them (up to 8). Right-click: live read-outs + flight data. Sneak-right-click the air: clear.',
 'gizmos.pad.empty': 'No machines yet: sneak-click machines with the tablet', 'gizmos.pad.waiting': 'Waiting for data...', 'gizmos.pad.fly': 'Fly', 'gizmos.pad.stop': 'Stop',
 'gizmos.pad.editor': 'Editor', 'gizmos.pad.hint': 'Live from the server', 'gizmos.hud.remote_short': 'REMOTE LINK', 'gizmos.cat.events': 'EVENTS'})
for k in ['W', 'S', 'A', 'D', 'Space', 'X', 'Boost']:
    T['gizmos.key.' + k] = {'W': 'W (forward)', 'S': 'S (back)', 'A': 'A (left)', 'D': 'D (right)', 'Space': 'Space (up)', 'X': 'X (down)', 'Boost': 'Ctrl (boost)'}[k]
NODES = {
 'key': ('Key', 'A pilot key held = 1'), 'axis': ('Axis', 'Two keys as -1..1 (forward, turn, lift)'),
 'sensor': ('Sensor', 'Altitude, speed, vertical speed, heading, pitch, roll, mass, fuel %, throttle'),
 'component': ('Component', 'A linked machine\'s value 0..1 (fuel, RPM, thrust, tank...)'), 'redstone_in': ('Redstone In', 'Redstone reaching the controller 0..15'),
 'link_in': ('Link In', 'A Redstone Link frequency, e.g. minecraft:redstone+minecraft:gold_ingot'), 'const': ('Constant', 'A fixed number'),
 'add': ('Add', 'a + b'), 'sub': ('Subtract', 'a - b'), 'mul': ('Multiply', 'a * b'), 'div': ('Divide', 'a / b'), 'min': ('Min', 'smaller of a, b'), 'max': ('Max', 'bigger of a, b'),
 'abs': ('Absolute', '|in|'), 'clamp': ('Clamp', 'keeps in between min and max'), 'map': ('Map Range', 'in lo..hi becomes out lo..hi'),
 'pid': ('PID', 'Controller: drives measured toward set'), 'smooth': ('Smooth', 'Follows its input slowly'),
 'compare': ('Compare', '1 when a > b'), 'and': ('And', '1 when both > 0.5'), 'or': ('Or', '1 when either > 0.5'), 'not': ('Not', 'flips 0 / 1'),
 'switch': ('Switch', 'if > 0.5 then "then" else "else"'), 'toggle': ('Toggle', 'each pulse flips its state'),
 'thrusters': ('Thruster Group', 'Sets every thruster with this group name (thruster settings) 0..1'),
 'component_out': ('Command Component', 'Drives a linked machine: servo/vector angle -1..1, motor RPM, burner level, Aerodyne engine throttle'),
 'flight': ('Flight Computer', 'Altitude hold on/off, target altitude, heading, pitch, roll, max speed'),
 'link_out': ('Link Out', 'Sends 0..15 on a Redstone Link frequency'), 'redstone_out': ('Redstone Out', 'The controller gives 0..15 redstone'),
 'display': ('Display', 'Shows a value on ACC Displays (page "ACC values") and goggles'),
 'rising': ('On Rise', 'Event: a 1-tick pulse when the input goes on'), 'falling': ('On Fall', 'Event: a 1-tick pulse when the input goes off'),
 'on_change': ('On Change', 'Event: a pulse whenever the input moves by more than "by"'), 'timer': ('Timer', 'Event: a pulse every N seconds while "run" is on (or unwired)'),
 'delay': ('Delay', 'Event: the pulse comes out N seconds later'), 'latch': ('Latch', 'Set turns it on, Reset turns it off (remembers)'),
 'counter': ('Counter', 'Counts pulses; reset sets it to 0')}
for k, (n, tip) in NODES.items():
    T['gizmos.node.' + k] = n
    T['gizmos.node.%s.tip' % k] = tip
# ---------------------------------------------------------------- 12-09 parity pass (G&G 2.1.3 names; all text ours)
BLOCKS.update({'small_thruster': 'Small Thruster', 'celebration_thruster': 'Celebration Thruster', 'creative_rcs_thruster': 'Creative RCS Thruster',
 'acc_display_block': 'ACC Display (Block)', 'acc_display_slab': 'ACC Display (Slab)', 'acc_display_panel': 'ACC Display (Panel)', 'acc_display_half_panel': 'ACC Display (Half Panel)',
 'large_ratchet_cogwheel': 'Large Ratchet Cogwheel', 'copycat_double_button': 'Copycat Double Button', 'advanced_navigation_table': 'Advanced Navigation Table',
 'compute_module': 'Compute Module', 'camera': 'Camera', 'world_hologram_projector': 'World Hologram Projector', 'worker_pod': 'Worker Pod', 'rope_knot': 'Rope Knot'})
KIND = {'smelting': 'Smelting', 'smoking': 'Smoking', 'haunting': 'Haunting'}
for t in range(1, 5):
    ITEMS['propulsion_upgrade_t%d' % t] = 'Propulsion Upgrade Tier %d' % t
    for k, n in KIND.items(): ITEMS['processing_upgrade_%s_t%d' % (k, t)] = 'Processing Upgrade: %s Tier %d' % (n, t)
ITEMS.update({'oxidized_solid_fuel': 'Oxidized Solid Fuel', 'scorching_oxidized_solid_fuel': 'Scorching Oxidized Solid Fuel', 'oxidized_creative_blaze_cake': 'Creative Oxidized Fuel',
 'pilot_cap': 'Pilot Cap', 'thruster_dye': 'Thruster Dye Applicator', 'scissor_arms': 'Scissor Arms', 'incomplete_computation_mechanism': 'Incomplete Computation Mechanism',
 'vertical_bidirectional_gearbox': 'Vertical Smart Gearbox', 'vertical_variable_transmission': 'Vertical Variable Transmission', 'custom_mannequin': 'Custom Mannequin',
 'cpu_tier_1': '1 GHz Single Core CPU', 'cpu_tier_2': '1 GHz Dual Core CPU', 'cpu_tier_3': '3.2 GHz Quad Core CPU',
 'ram_tier_1': '1 GB RAM', 'ram_tier_2': '2 GB RAM', 'ram_tier_3': '4 GB RAM', 'ssd_tier_1': '512 KB SSD', 'ssd_tier_2': '1 MB SSD', 'ssd_tier_3': '2 MB SSD'})
DYE_NAMES = ['White', 'Orange', 'Magenta', 'Light Blue', 'Yellow', 'Lime', 'Pink', 'Gray', 'Light Gray', 'Cyan', 'Purple', 'Blue', 'Brown', 'Green', 'Red', 'Black']
for c, n in zip(['white', 'orange', 'magenta', 'light_blue', 'yellow', 'lime', 'pink', 'gray', 'light_gray', 'cyan', 'purple', 'blue', 'brown', 'green', 'red', 'black'], DYE_NAMES):
    ITEMS['minidisk_' + c] = n + ' Minidisk'
DISC_TITLES = {'2232': 'Thruster Waltz', 'alveoli_alveolar': 'Pressure Cabin', 'dregs_daggers': 'Iron Gale', 'kinetic_currency': 'Cogwork Market',
               'twisted_alive': 'Rotor Fever', 'unplug_the_earth': 'Last Flight Home'}
for d, title in DISC_TITLES.items():
    ITEMS['music_disc_' + d] = 'Music Disc'
    T['item.record.gizmos.%s.desc' % d] = 'Gizmo Chiptunes - ' + title
T.update({
 'gizmos.tip.upgrade_tier.0': 'Tier %s: +%s%% thrust and fuel use', 'gizmos.tip.upgrade_tier.1': 'Tier %s: an item is done every %s s',
 'gizmos.tip.upgrade_tier.2': 'Tier %s: food is done every %s s', 'gizmos.tip.upgrade_tier.3': 'Tier %s: an item is haunted every %s s',
 'gizmos.tip.creative_ox': 'Creative: put it in a thruster - endless oxidized fuel (never used up)',
 'gizmos.tip.ox_fuel': 'Burns for 2 min 40 s (two coal) at full thrust and counts as oxidized: +25% thrust, half the fuel, no Fuel Oxidizer needed',
 'gizmos.tip.scorching': 'Fresh from a Fuel Oxidizer (coal + 400 u). Not a fuel yet: burns whoever carries it.\\nCools in 30 s, or at once in water',
 'gizmos.tip.scorching_left': 'Cools in %s s', 'gizmos.tip.pilot_cap': 'A leather-strong cap with Smart Goggles built in:\\nmachine read-outs + flight data while worn',
 'gizmos.tip.dye_applicator': 'Use on a thruster: colours its plume (never used up).\\nSneak + use in the air: next colour',
 'gizmos.tip.vertical_gearbox': 'Places a Smart Gearbox with shafts up, down and along your look',
 'gizmos.tip.vertical_transmission': 'Places a Variable Transmission with its shaft running up-down',
 'gizmos.tip.custom_mannequin': 'A Player Mannequin wearing a real player\'s skin.\\nRename it in an anvil to the player\'s name (else: yours)',
 'gizmos.tip.hw0': 'Compute Module part: more ACC program nodes per tick', 'gizmos.tip.hw1': 'Compute Module part: memory for stateful nodes (PID, Smooth, events, Latch, Counter)',
 'gizmos.tip.hw2': 'Compute Module part: keeps old ACC programs (use the module with an empty hand to bring one back)',
 'gizmos.tip.hw0_value': '+%s nodes / tick', 'gizmos.tip.hw1_value': '+%s memory nodes', 'gizmos.tip.hw2_value': '%s program backups',
 'gizmos.tip.minidisk': 'Use on an ACC: load the program. Sneak + use on an ACC: save its program.\\nIn a Compute Module: boot disk. Sneak + use in the air: wipe',
 'gizmos.tip.disk_blank': 'Blank', 'gizmos.tip.disk_nodes': 'Program: %s nodes',
 'gizmos.msg.oxidizer_low': 'Needs %s u of oxidizer to soak the coal', 'gizmos.msg.dye_color': 'Plume colour: %s',
 'gizmos.msg.disk_saved': 'Program saved to the disk (%s nodes)', 'gizmos.msg.disk_loaded': 'Program loaded from the disk (%s nodes)', 'gizmos.msg.disk_empty': 'The disk is blank',
 'gizmos.msg.disk_wiped': 'Disk wiped', 'gizmos.msg.compute_full': 'No free slot for that', 'gizmos.msg.compute_installed': 'Installed %s',
 'gizmos.msg.compute_boot': 'Boot disk: the ACC runs the disk program (%s nodes) until it is taken out', 'gizmos.msg.compute_no_acc': 'Not joined to an ACC (stack modules under it)',
 'gizmos.msg.compute_status': 'Cluster: %s modules, %s nodes/tick, %s memory nodes, %s backups', 'gizmos.msg.compute_restored': 'Older program restored (%s nodes); the replaced one is kept as a backup',
 'gizmos.msg.camera_view': 'CAMERA %s %s %s  zoom %s deg  - mouse aims, scroll zooms, sneak leaves',
 'gizmos.msg.nav_full': 'The table holds 9 maps', 'gizmos.msg.nav_active': 'Map %s active, target %s',
 'gizmos.msg.knot_first': 'Rope started - now use the String on the other knot', 'gizmos.msg.knot_lost': 'The first knot is gone',
 'gizmos.msg.knot_far': 'Knots can be at most 48 m apart', 'gizmos.msg.knot_string': 'That needs %s string', 'gizmos.msg.knot_tied': 'Rope tied (%s m) - ride it with a Powered Zipline',
 'gizmos.msg.mannequin_bad_name': 'Rename it to a valid player name first', 'gizmos.msg.pod_has_worker': 'This pod already has a worker',
 'gizmos.msg.pod_worker': 'Worker assigned - use items on the pod to request them', 'gizmos.msg.pod_cleared': 'Requests cleared',
 'gizmos.msg.pod_request': 'Requested %s x %s', 'gizmos.msg.pod_full': 'Up to 9 kinds of requests',
 'gizmos.read.made': 'Output', 'gizmos.read.cpu': 'CPU', 'gizmos.read.ram': 'RAM', 'gizmos.read.ssd': 'SSD', 'gizmos.read.disk': 'Disk', 'gizmos.read.temp': 'Temperature',
 'gizmos.read.camera': 'Sees', 'gizmos.read.distance': 'Distance', 'gizmos.read.maps': 'Maps', 'gizmos.read.rope': 'Rope',
 'gizmos.cfg.page.camera': 'Camera', 'gizmos.cfg.yaw': 'Turn (deg)', 'gizmos.cfg.pitch': 'Tilt (deg)', 'gizmos.cfg.zoom': 'Field of view', 'gizmos.cfg.range': 'Range (m)',
 'gizmos.cfg.mobs': 'Show mobs + players', 'gizmos.cfg.tint.true': 'True colours',
})
for k, v in BLOCKS.items(): T['tile.%s.%s.name' % (M, k)] = v
for k, v in ITEMS.items(): T['item.%s.%s.name' % (M, k)] = v
os.makedirs(os.path.join(ROOT, 'lang'), exist_ok=True)
with open(os.path.join(ROOT, 'lang', 'en_us.lang'), 'w') as f:
    for k in sorted(T): f.write('%s=%s\n' % (k, T[k]))

# ---------------------------------------------------------------- recipes
ING = lambda d: {'item': 'create:ingredient', 'data': d}
K = {'A': ING(15), 'B': ING(18), 'C': ING(16), 'c': ING(22), 'b': ING(23), 'I': ING(24), 'P': ING(14), 'E': ING(10),
     'K': {'item': 'create:casing', 'data': 0}, 'Q': {'item': 'create:casing', 'data': 1}, 'R': {'item': 'create:casing', 'data': 2},
     'S': {'item': 'create:shaft'}, 'G': {'item': 'create:cogwheel_small'}, 'N': {'item': 'create:bearing'}, 'X': {'item': 'create:gearbox', 'data': 0},
     'L': {'item': 'create:redstone_linker'}, 'Y': {'item': M + ':blackstone_sheet'}, 'Z': {'item': M + ':blackstone_alloy'}, 'M': {'item': M + ':computation_mechanism'},
     'F': {'item': 'minecraft:fire_charge'}, 'D': {'item': 'minecraft:diamond'}, 'T': {'item': M + ':thruster_lens'}, 'g': {'item': 'minecraft:glass'},
     'p': {'item': 'minecraft:glass_pane'}, 'q': {'item': 'minecraft:quartz'}, 'U': {'item': 'minecraft:furnace'}, 'u': {'item': 'minecraft:bucket'},
     'V': {'item': 'minecraft:lever'}, 'O': {'item': 'minecraft:stone_button'}, 'W': {'item': 'minecraft:wool', 'data': 4}, 'r': {'item': 'minecraft:redstone'},
     'H': {'item': 'minecraft:piston'}, 's': {'item': 'minecraft:string'}, 'l': {'item': 'minecraft:lead'}, 'h': {'item': 'minecraft:tripwire_hook'},
     'k': {'item': 'minecraft:stick'}, 'a': {'item': 'minecraft:paper'}, 'o': {'item': 'create:goggles'}, 'w': {'type': 'forge:ore_dict', 'ore': 'logWood'},
     'x': {'item': 'minecraft:soul_sand'}, 'y': {'item': 'minecraft:porkchop'}, 't': {'item': 'minecraft:redstone_torch'}, 'v': {'item': 'minecraft:comparator'}}
R = {
 'blackstone_sheet': (['ZZ'], 1), 'computation_mechanism': ([' E ', 'rPr', ' E '], 1), 'blackstone_alloy_block': (['ZZZ', 'ZZZ', 'ZZZ'], 1),
 'thruster': (['Y Y', 'YFY', 'ccc'], 1), 'mini_thruster': ([' F ', 'YcY'], 2), 'beam_thruster': (['YTY', 'YDY', 'YEY'], 1),
 'rcs_thruster': (['c c', ' Y ', 'cSc'], 1), 'fuel_oxidizer': ([' I ', 'IuI', ' I '], 1), 'thruster_lens': ([' p ', 'pqp', ' p '], 1),
 'propulsion_upgrade': ([' Y ', 'YFY', ' c '], 1), 'smelting_upgrade': ([' Y ', 'YUY'], 1), 'smoking_upgrade': ([' Y ', 'YUY', ' y '], 1), 'haunting_upgrade': ([' Y ', 'YxY'], 1),
 'contraption_controller': (['E E', 'bMb', ' K '], 1), 'joystick': ([' V ', 'bMb'], 1), 'advanced_contraption_controller': (['EYE', 'YMY', 'YRY'], 1),
 'advanced_data_link': ([' E ', 'YLY'], 1), 'double_button': (['OLO'], 1), 'ship_control_module': (['YEY', 'MRM', 'YYY'], 1), 'ship_dock': (['WYW', 'YRY'], 1),
 'holographic_display': ([' g ', 'EME', 'YYY'], 1), 'acc_display': (['YgY'], 2), 'universal_display_adaptor': ([' L ', 'YEY'], 1),
 'servo_bearing': (['YMY', ' N '], 1), 'aileron_bearing': (['bNb'], 1), 'vector_bearing': (['MNM', ' N '], 1), 'scissor_piston': (['I I', ' I ', 'KHK'], 1),
 'smart_gearbox': ([' M ', 'RXR'], 1), 'bidirectional_gearshift': (['tXt'], 1), 'variable_transmission': (['SKS', ' v '], 1), 'ratchet_cogwheel': ([' G ', 'SKS'], 1),
 'physics_gantry_shaft': (['ISI'], 4), 'physics_gantry_carriage': ([' K ', 'GIG'], 1), 'claw': (['sKs', 'I I'], 1),
 'industrial_alternator': (['cCc', 'cSc', 'cKc'], 1), 'industrial_motor': (['IcI', 'ISI', 'IKI'], 1), 'andesite_cable': (['AcA'], 8),
 'contraption_network_linker': ([' L', 'k '], 1), 'configuration_clipboard': (['b', 'a'], 1), 'shipping_schedule': (['a', 'b'], 1),
 'physics_staff': (['  E', ' Y ', 'b  '], 1), 'smart_goggles': (['EoE'], 1), 'portable_contraption_controller': (['L', 'M', 'Y'], 1),
 'portable_advanced_contraption_controller': (['E', 'M', 'R'], 1), 'powered_zipline': (['YGY', ' l '], 1), 'entity_launcher': (['YYh', '  b'], 1),
 'smart_vault': (['YEY', 'Y Y', 'YYY'], 1), 'smart_tank': (['YgY', 'gug', 'YgY'], 1), 'smart_battery': (['YcY', 'cEc', 'YcY'], 1), 'hull_door': (['YY', 'YY'], 4),
 'ship_coupler': ([' h ', 'YIY'], 1), 'belt_wheel': ([' w ', 'wSw', ' w '], 1), 'player_mannequin': ([' w ', 'kwk', ' k '], 1), 'shipping_manifest': (['a', 'c'], 2),
 'smart_tablet': (['YpY', 'YEY'], 1)}
for k in ('propulsion_upgrade', 'smelting_upgrade', 'smoking_upgrade', 'haunting_upgrade'):
    pat, n = R.pop(k)
    R[(k.replace('_upgrade', '') == 'propulsion' and 'propulsion_upgrade_t1') or 'processing_upgrade_%s_t1' % k.replace('_upgrade', '')] = (pat, n)
K.update({'m': {'item': M + ':mini_thruster'}, 'n': {'item': 'minecraft:compass'}, 'e': {'item': 'minecraft:chest'}, 'j': {'item': M + ':scissor_arms'},
          'i': {'item': 'minecraft:iron_ingot'}, 'z': {'item': 'minecraft:ender_pearl'}})
R['scissor_piston'] = ([' j ', 'KHK'], 1)
R.update({'small_thruster': (['mFm'], 1), 'scissor_arms': (['I I', ' I ', 'I I'], 2), 'compute_module': (['YMY', 'YEY', 'YrY'], 1),
          'camera': ([' p ', 'YEY', ' Y '], 1), 'advanced_navigation_table': ([' n ', 'aMa', 'www'], 1), 'worker_pod': (['YMY', 'YeY'], 1),
          'rope_knot': (['ss', 'ss'], 2), 'cpu_tier_1': (['qrq', 'rMr', 'qrq'], 1), 'ram_tier_1': (['rEr', 'YYY'], 1), 'ssd_tier_1': (['YEY', 'qrq'], 1),
          'minidisk_white': (['YqY', 'YrY'], 4), 'acc_display_block': (['YgY', 'YEY', 'YYY'], 1)})
TIER_UP = [('P', 'c'), ('P', 'D'), ('D', 'M')]               # next tier = previous + precision mechanisms / diamonds / computation mechanisms
for base in ['propulsion_upgrade_t%d', 'processing_upgrade_smelting_t%d', 'processing_upgrade_smoking_t%d', 'processing_upgrade_haunting_t%d']:
    for t in (2, 3, 4):
        a_, b_ = TIER_UP[t - 2]
        K['0'] = {'item': M + ':' + base % (t - 1)}
        R[base % t] = ([' %s ' % a_, '%s0%s' % (b_, b_), ' %s ' % a_], 1)
        K[base % t] = dict(K['0'])
for kind in ('cpu', 'ram', 'ssd'):
    for t in (2, 3):
        a_, b_ = TIER_UP[t - 1]
        K['0'] = {'item': M + ':%s_tier_%d' % (kind, t - 1)}
        R['%s_tier_%d' % (kind, t)] = ([' %s ' % a_, '%s0%s' % (b_, b_), ' %s ' % a_], 1)
        K['%s_tier_%d' % (kind, t)] = dict(K['0'])
rd = os.path.join(ROOT, 'recipes'); os.makedirs(rd, exist_ok=True)
for name, (pat, n) in R.items():
    keys = sorted({ch for row in pat for ch in row if ch != ' '})
    km = {k: K[k] for k in keys if k != '0'}
    if '0' in keys: km['0'] = K[name]                          # tier-up recipes: the previous tier
    j = {'type': 'minecraft:crafting_shaped', 'pattern': pat, 'key': km, 'result': {'item': M + ':' + name, 'count': n}}
    json.dump(j, open(os.path.join(rd, name + '.json'), 'w'), indent=2)
json.dump({'type': 'minecraft:crafting_shapeless', 'ingredients': [{'item': 'minecraft:iron_ingot'}, {'item': 'minecraft:coal', 'data': 0}, {'item': 'minecraft:netherbrick'}],
           'result': {'item': M + ':blackstone_alloy', 'count': 2}}, open(os.path.join(rd, 'blackstone_alloy.json'), 'w'), indent=2)
json.dump({'type': 'minecraft:crafting_shapeless', 'ingredients': [{'item': M + ':blackstone_alloy_block'}],
           'result': {'item': M + ':blackstone_alloy', 'count': 9}}, open(os.path.join(rd, 'blackstone_alloy_from_block.json'), 'w'), indent=2)
def shapeless(name, ings, out, n=1):
    json.dump({'type': 'minecraft:crafting_shapeless', 'ingredients': ings, 'result': {'item': M + ':' + out, 'count': n}}, open(os.path.join(rd, name + '.json'), 'w'), indent=2)
it = lambda n: {'item': M + ':' + n}
for old in ('propulsion_upgrade', 'smelting_upgrade', 'smoking_upgrade', 'haunting_upgrade'):
    if os.path.exists(os.path.join(rd, old + '.json')): os.remove(os.path.join(rd, old + '.json'))
    shapeless('legacy_' + old, [it(old)], 'propulsion_upgrade_t1' if old.startswith('propulsion') else 'processing_upgrade_%s_t1' % old.split('_')[0])
shapeless('celebration_thruster', [it('thruster'), {'item': 'minecraft:fireworks'}, {'type': 'forge:ore_dict', 'ore': 'dyeRed'}, {'type': 'forge:ore_dict', 'ore': 'dyeYellow'}, {'type': 'forge:ore_dict', 'ore': 'dyeBlue'}], 'celebration_thruster')
shapeless('acc_display_panel', [it('acc_display')], 'acc_display_panel')
shapeless('acc_display_half_panel', [it('acc_display_panel')], 'acc_display_half_panel')
shapeless('acc_display_from_half_panel', [it('acc_display_half_panel')], 'acc_display')
shapeless('acc_display_slab', [it('acc_display'), it('acc_display')], 'acc_display_slab')
shapeless('large_ratchet_cogwheel', [it('ratchet_cogwheel'), {'type': 'forge:ore_dict', 'ore': 'plankWood'}], 'large_ratchet_cogwheel')
shapeless('copycat_double_button', [it('double_button'), {'item': 'minecraft:clay_ball'}], 'copycat_double_button')
shapeless('world_hologram_projector', [it('holographic_display'), {'item': 'minecraft:map'}, it('computation_mechanism')], 'world_hologram_projector')
shapeless('custom_mannequin', [it('player_mannequin'), {'item': 'minecraft:name_tag'}], 'custom_mannequin')
shapeless('pilot_cap', [{'item': 'minecraft:leather_helmet'}, it('smart_goggles')], 'pilot_cap')
shapeless('thruster_dye', [it('blackstone_sheet'), {'item': 'minecraft:stick'}, {'type': 'forge:ore_dict', 'ore': 'dye'}], 'thruster_dye')
shapeless('vertical_bidirectional_gearbox', [it('smart_gearbox')], 'vertical_bidirectional_gearbox')
shapeless('smart_gearbox_from_vertical', [it('vertical_bidirectional_gearbox')], 'smart_gearbox')
shapeless('vertical_variable_transmission', [it('variable_transmission')], 'vertical_variable_transmission')
shapeless('variable_transmission_from_vertical', [it('vertical_variable_transmission')], 'variable_transmission')
DYE_ORE = ['White', 'Orange', 'Magenta', 'LightBlue', 'Yellow', 'Lime', 'Pink', 'Gray', 'LightGray', 'Cyan', 'Purple', 'Blue', 'Brown', 'Green', 'Red', 'Black']
for c, o in zip(['white', 'orange', 'magenta', 'light_blue', 'yellow', 'lime', 'pink', 'gray', 'light_gray', 'cyan', 'purple', 'blue', 'brown', 'green', 'red', 'black'], DYE_ORE):
    if c != 'white': shapeless('minidisk_' + c, [it('minidisk_white'), {'type': 'forge:ore_dict', 'ore': 'dye' + o}], 'minidisk_' + c)
print(len(T), 'lang lines,', len(R) + 2, 'recipes')
