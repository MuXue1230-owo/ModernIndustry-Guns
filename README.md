# ModernIndustry-Guns (`mig`)

Ballistic firearms, munitions engineering, and industrial ordnance addon for **Modern Industry (`MI Core 0.7.0`)** on Minecraft `1.21.1` / NeoForge `21.1.268` (Java `21`).

All firearms, optics, armor plates, and ordnance components are unified under the in-universe manufacturer **`MI-ARSENAL`**.

## Architecture

Strict unidirectional 8-module DAG:
1. `mig-api` — pure public contracts, unit constants, DataComponent & packet records, `IRwsPlcEndpoint` (MDG Vanilla)
2. `mig-platform` — loader-agnostic SPIs (`MigPlatform`, `MigRegistries`, `MigNetwork`, `MigPortBridge`, `MigStorageBridge`, `MigPhysicsBridge`, `MigResourceScanner`) (MDG Vanilla)
3. `mig-core` — integer fixed-point math (`MigFixedMath`, `MigTrigLut`), `MigMaterialSheet`, `MigDataComponents`, dual-track JSON loaders, `TrademarkGuard` (MDG Vanilla)
4. `mig-ballistics` — internal, 19-point G1 external, and terminal ballistics, RHA/armor/block penetration, acoustic delay, segmented hitboxes (MDG Vanilla)
5. `mig-weapon` — 11 firearms, 7 calibers, 27 ammo types, 3 rail standards, 6 optics, 4 NIJ plates, 12-state FSM, 3-level zero-text fault clearance, barrel thermodynamics, lean geometry (MDG Vanilla)
6. `mig-pose` — client kinematics (`PartHierarchy`, `PoseTimeline`, `SpringDamper6D`, `AdsSolver`) (MDG Vanilla)
7. `mig-industry` — 6 industrial facilities (`mig:rifling_machine`, `mig:nitration_reactor`, `mig:gunsmith_bench`, `mig:ammo_assembly_line`, `mig:mag_loader`, `mig:ballistic_chronograph`), `mig:munitions_safety`, `mi-p-api` soft-bridge (MDG Vanilla)
8. `mig-neoforge` — NeoForge shell, registries, networking, keybinds, renderers, GameTests, single-JAR packaging

## Building & Testing

```powershell
$env:JAVA_HOME = 'D:\Program Files\Java\jdk-21.0.10'
$env:PATH = "$env:JAVA_HOME\bin;$env:PATH"

.\gradlew.bat checkModuleBoundaries unitTest
.\gradlew.bat :mig-neoforge:build
```

## License

- Library / API / Core modules: `LGPL-3.0-only` (see `LICENSE`)
- Combined / Mod distribution terms: `GPL-3.0` (see `COPYING`)
