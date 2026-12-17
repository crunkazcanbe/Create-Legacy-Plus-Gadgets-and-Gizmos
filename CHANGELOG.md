# Changelog

## 1.3.0 - 2026-12-16

**Create Legacy+: Gadgets & Gizmos 1.3.0 (PREVIEW)** — a full Flight Control set and real supply lines for aircraft and ships.

- **Flight Control set (our own code and art):** Flight Control Computer with work / debug / fixed-wing modes, attitude and altitude stabilisers, velocity coupler, HUD projector, calculator and settings screens. Machines use Create's own casings under our details.
- **Supply lines:** thrusters and burners now need real fuel and power. Fuel is piped (fuel table per fuel, flame-out when a tank runs dry), electric thrusters run from a ship power bus with batteries, breakers and load priorities, a Grid Inlet takes power from Create: Power Grid Legacy, and a Supply panel plus HUD cautions show what is missing. Older builds keep working until a supply is put on their ship; solid fuel still works.
- **ION thruster** = Thruster + Lens.
- Fixed: electric thrusters stuck at 5 %, 400 V brown-out, ground bus ignoring batteries.

**Requirements:** Create Legacy+ 26w51a or newer (+ MelonLib / CTM / MixinBooter), Rifted Valkyrium 2.0.0. Optional: Create: Power Grid Legacy.

PREVIEW — expect bugs, please report them in Issues (attach `logs/latest.log`).

**Credits:** Our own code and art (MIT). Ideas from Create Aeronautics: Gadgets & Gizmos (Riieno) and Create: Flight Control; both are All Rights Reserved and nothing from them is included. Made with AI (Claude Opus 5.5), directed by Josie.

### Screenshots
![aircraft hover](https://raw.githubusercontent.com/crunkazcanbe/Create-Legacy-Plus-Gadgets-and-Gizmos/main/docs/images/aircraft_hover.png)
![flight control computer](https://raw.githubusercontent.com/crunkazcanbe/Create-Legacy-Plus-Gadgets-and-Gizmos/main/docs/images/flight_control_computer.png)
![ion thrusters](https://raw.githubusercontent.com/crunkazcanbe/Create-Legacy-Plus-Gadgets-and-Gizmos/main/docs/images/ion_thrusters.png)

## 1.1.0 - 2026-12-09

First public **PREVIEW** of **Create Legacy+: Gadgets & Gizmos 1.1.0**: thrusters, flight computer, autopilot, bearings, gantries and more for Create Legacy+ airships (Minecraft 1.12.2).

- **Thrusters**: normal, mini, beam and RCS, plus a fuel oxidizer boost
- **Flight control**: contraption controller, analogue joystick, and the **Advanced Contraption Controller**. The ACC is a node-graph flight computer with a 3D ship view and event nodes (On Rise / On Fall / On Change / Timer / Delay / Latch / Counter).
- **Ship Control Module autopilot**, which flies Shipping Schedules between Ship Docks. Shipping manifests and Create Legacy+ packages are delivered by address.
- Holographic display, ACC displays, universal display adaptor, smart tablet, portable controller screens
- **Kinetics**: servo, vector and aileron bearings, scissor piston, smart gearbox, bi-directional gearshift, variable transmission, ratchet cogwheel, belt wheels
- **Moving things**: physics gantry and claw, powered zipline, entity launcher, ship couplers, hull doors
- **Power**: industrial alternator and motor, andesite cable, Smart Vault / Tank / Battery
- Tools: physics staff, smart goggles, linker, clipboard, player mannequin
- Scissor platforms, gantry carriages and vector-bearing structures ride along when a ship is assembled or taken apart.

**Requirements:** Minecraft 1.12.2 (Forge or Cleanroom). **[Create Legacy+](https://github.com/crunkazcanbe/Create-Legacy-Plus/releases)** 26w50a or newer, plus its MelonLib / CTM / MixinBooter **Rifted Valkyrium 2.0.0** (Valkyrien Skies 1 for 1.12.2) for ships

**PREVIEW — expect bugs.** Please report them in Issues (attach `logs/latest.log`).

**Credits:** Code, models, textures and text: our own (MIT, see `LICENSE`). Uses **Create Legacy+** (Siepert / Melon Studios Create Legacy, MIT) and **Create** (simibubi and the Creators of Create, MIT) at runtime. Create's MIT textures are referenced as model parents. Ideas from *Create Aeronautics: Gadgets & Gizmos* (Riieno) and *Create: Flight Control*. Both are ARR; nothing from them is included. Made with AI (Claude Opus 5.5), directed by Josie.

