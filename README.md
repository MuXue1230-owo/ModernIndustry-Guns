# Modern Industry: Guns / 现代工业：枪械 (`mig`)

Ballistic firearms, munitions engineering, and industrial ordnance addon for **Modern Industry (`MI Core 0.7.0`)** on Minecraft `1.21.1` / NeoForge `21.1.268` (Java `21`).

All firearms, optics, armor plates, and ordnance components are unified under the in-universe manufacturer **`MI-ARSENAL`**.

## Architecture

Strict unidirectional 8-module DAG:
1. `mig-api` — pure public contracts, unit constants, DataComponent & packet records, `IRwsPlcEndpoint` (MDG Vanilla)
2. `mig-platform` — loader-agnostic SPIs (`MigPlatform`, `MigRegistries`, `MigNetwork`, `MigPortBridge`, `MigStorageBridge`, `MigPhysicsBridge`, `MigResourceScanner`) (MDG Vanilla)
3. `mig-core` — integer fixed-point math (`MigFixedMath`, `MigTrigLut`), `MigMaterialSheet`, `MigDataComponents`, dual-track JSON loaders, `TrademarkGuard` (MDG Vanilla)
4. `mig-ballistics` — internal, 19-point G1 external, and terminal ballistics, RHA/armor/block penetration, acoustic delay, segmented hitboxes (MDG Vanilla)
5. `mig-weapon` — 64 firearms, 14 calibers, 47 ammo types, 3 rail standards (+ adapters), 10 optics, 67 non-optic attachments/magazines/drums/belts, 4 NIJ plates, replaceable service parts with 100% wear seizure/lockout, 12-state FSM with fractional-tick Bresenham RPM control & hyper-burst support, 3-level zero-text fault clearance (including `FTE`, `SQUIB_LOAD`, `CHAMBER_RUPTURE`, and fault-clearance round discard), barrel thermodynamics, lean geometry (MDG Vanilla)
6. `mig-pose` — client kinematics (`PartHierarchy`, `PoseTimeline`, `SpringDamper6D`, `AdsSolver`) (MDG Vanilla)
7. `mig-industry` — 6 industrial facilities (`mig:rifling_machine`, `mig:nitration_reactor`, `mig:gunsmith_bench`, `mig:ammo_assembly_line`, `mig:mag_loader`, `mig:ballistic_chronograph`), `mig:munitions_safety`, `mi-p-api` soft-bridge (MDG Vanilla)
8. `mig-neoforge` — NeoForge shell, registries, networking, keybinds, renderers, GameTests, single-JAR packaging

## Content Summary

- **258 registered items**: `64` firearms, `47` ammo types (`14` calibers), `10` optics, `67` non-optic attachments/magazines/drums/belts, `4` NIJ plates, `7` block items, and `59` industrial materials, barrels, receivers, service parts, propellants, and casings.
- **R3 Modern Service Rifles & `5.8x42mm` Ecosystem**: Includes `AK-12` (`5.45x39mm`, 415mm barrel, 680 RPM with 2-round burst), `AK-15` (`7.62x39mm`, 415mm barrel, 650 RPM with 2-round burst), `QBZ-191` (`5.8x42mm`, 368mm barrel, 750 RPM short-stroke piston), and `QBU-191` (`5.8x42mm` DMR, 508mm heavy barrel, 700 RPM), alongside `5.8x42mm` ammunition (`DBP10` Ball, `DVC12` Match, `DBU141` AP, `DBY10` Tracer), `casing_58x42`, `20/30/75`-round magazines/drum, and `part_muzzle_brake_58`.
- **Malfunction, Overpressure & Service-Wear Mechanics**:
  - **Zero-Text Battlefield Faults & Round Discard**: Clearing `MISFIRE`, `FAILURE_TO_FEED`, `STOVEPIPE`, `FTE` (independent extraction fault), `SQUIB_LOAD`, or `DOUBLE_FEED` discards dud/jammed rounds without duplicating live ammo; fault diagnosis is revealed only on `mig:gunsmith_bench`.
  - **Chamber Pressure Safety & Squib Obstruction**: `InternalBallistics.isChamberPressureSafe` guards every shot; firing with an uncleared `SQUIB_LOAD` or extreme overpressure triggers `CHAMBER_RUPTURE` (inflicting `mig:chamber_rupture` damage and locking the weapon until repaired or re-barreled on `mig:gunsmith_bench`).
  - **100% Wear Lockout (`10_000 bp`)**: Reaching 100% wear on the barrel or any of the 4 service parts (`BARREL`, `BOLT_CARRIER`, `TRIGGER_GROUP`, `RECOIL_SPRING`) locks firing without destroying the firearm until serviced on `mig:gunsmith_bench`.
- **6 facilities**: `mig:rifling_machine` (`3x3x5`), `mig:nitration_reactor` (`3x3x4`), `mig:gunsmith_bench`, `mig:ammo_assembly_line` (`1..8` parallel segments), `mig:mag_loader`, `mig:ballistic_chronograph`.

## Building & Testing

```powershell
$env:JAVA_HOME = 'D:\Program Files\Java\jdk-21.0.10'
$env:PATH = "$env:JAVA_HOME\bin;$env:PATH"

python tools/mig_reachability_check.py --strict
python tools/mig_automation_check.py --require-java
python tools/mig_balance_check.py
.\gradlew.bat :mig-neoforge:build checkModuleBoundaries unitTest --no-parallel
.\gradlew.bat :mig-neoforge:runGameTestServer --no-parallel
```

## License

- Library / API / Core modules: `LGPL-3.0-only` (see `LICENSE`)
- Combined / Mod distribution terms: `GPL-3.0` (see `COPYING`)
