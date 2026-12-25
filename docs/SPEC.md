# Modern Industry: Guns (`mig`) — 现代工业：枪械 — Technical Specification (v1.4)

Target Platform: Minecraft `1.21.1` | NeoForge `21.1.268` | Java `21` | Mojmap + Parchment `2024.11.17` | ModDevGradle `2.0.149` | Gradle `9.2.1` | `MI Core 0.7.0` + `mi-api:0.8.0`.

---

## 1. Non-Negotiable Constraints & Module Architecture

### 1.1 8-Module Unidirectional Dependency DAG
All 7 core modules compile in **MDG Vanilla mode** (`neoFormVersion = 1.21.1-20240808.144430`, Parchment `2024.11.17`, **zero** `net.neoforged.*` or `net.fabricmc.*` imports). Only `mig-neoforge` uses MDG NeoForge mode (`version = 21.1.268`) and packages the single distribution JAR.

Strict unidirectional DAG (acyclic; lower modules never depend on higher modules):
1. `mig-api` (`io.github.muxue1230.mig.api`) — public contracts, records, unit constants, DataComponent/Packet payloads, `IRwsPlcEndpoint`. Depends on: `compileOnly mi-api:0.8.0`.
2. `mig-platform` (`io.github.muxue1230.mig.platform`) — loader-agnostic SPI (`MigPlatform`, `MigRegistries`, `MigNetwork`, `MigPortBridge`, `MigStorageBridge`, `MigPhysicsBridge`, `MigResourceScanner`). Depends on: `mig-api`, `compileOnly mi-api:0.8.0`.
3. `mig-core` (`io.github.muxue1230.mig.core`) — fixed-point math (`MigFixedMath`, `MigTrigLut`), `MigMaterialSheet` (`MaterialCatalogue.Sheet.effective` parity), `MigDataComponents`, dual-track JSON loaders (`MigEngineeringCatalogue`, `MigDatapackReloaders`), `TrademarkGuard`. Depends on: `mig-api`, `mig-platform`, `compileOnly mi-api:0.8.0`.
4. `mig-ballistics` (`io.github.muxue1230.mig.ballistics`) — internal ballistics, 19-point G1 external ballistics, terminal ballistics, RHA/armor/block penetration, acoustic delay, segmented hitboxes. Depends on: `mig-core`, `mig-api`, `compileOnly mi-api:0.8.0`.
5. `mig-weapon` (`io.github.muxue1230.mig.weapon`) — 64 firearms, 14 calibers, 47 ammo types, 3 rail standards (+ adapters), 10 optics, 67 non-optic attachments/magazines/drums/belts, 4 NIJ plates, replaceable service parts, 12-state FSM (with fractional-tick RPM accumulator & hyper-burst support), 3-level zero-text faults (`hidden_faults`), barrel thermodynamics, lean geometry, 9 C2S/S2C packets. Depends on: `mig-ballistics`, `mig-core`, `mig-platform`, `mig-api`, `compileOnly mi-api:0.8.0`.
6. `mig-pose` (`io.github.muxue1230.mig.pose`) — client presentation math (`PartHierarchy`, `PoseTimeline`, `SpringDamper6D`, `AdsSolver`, `assets/mig/mig/pose/*.json` loader, stencil/PiP view math). **Only** Vanilla module permitted to use `float` / `PoseStack` math. Depends on: `mig-weapon`, `mig-core`, `mig-platform`, `mig-api`, `compileOnly mi-api:0.8.0`.
7. `mig-industry` (`io.github.muxue1230.mig.industry`) — 6 industrial facilities, `StructureLogic` / `MaintenanceTarget` / `ControlPoint` / `DataPointProvider`, `mig:munitions_safety` storage condition, 4 research dossiers, `mi-p-api` soft-bridge. Depends on: `mig-weapon`, `mig-core`, `mig-platform`, `mig-api`, `compileOnly mi-api:0.8.0`.
8. `mig-neoforge` (`io.github.muxue1230.mig.neoforge`) — thin NeoForge shell (`@Mod("mig")`), DeferredRegisters, capability & packet registration, §7 keybinds, `HumanoidModel` / 1st-person / multi-part `BakedModel` / Stencil & PiP FBO renderers, GameTests, single-JAR assembly. Depends on: all 7 Vanilla modules, `compileOnly mi-api:0.8.0`, optional `runtimeOnly` `libs/modern-industry-neoforge-0.7.0.jar`.

### 1.2 Pure `mi-api` Boundary & Packaging Guard
- Repository Maven for `mi-api:0.8.0`:
  `https://raw.githubusercontent.com/MuXue1230-owo/ModernIndustry/maven` (`exclusiveContent` for `io.github.muxue1230.mi:mi-api`).
- **Never** depend on `mi-core`, `mi-platform`, `mi-process`, `mi-multiblock`, `mi-machines`, or `mi-logistics` at compile time.
- **Never** embed `io/github/muxue1230/mi/**` in the output JAR: `mig-neoforge` `jar` task asserts `zipTree(archiveFile)` contains zero `io/github/muxue1230/mi/**` entries and excludes `io/github/muxue1230/mig/neoforge/gametest/**`.
- `checkModuleBoundaries` verifies via source & bytecode scan that the 7 Vanilla modules contain zero `net.neoforged.*`, `net.fabricmc.*`, or internal MI classes, and follow the acyclic DAG.
- **No third-party core libraries**: only `mi-api`, NeoForge, Minecraft, JUnit 5, and optional `mi-p-api` reflection bridge.

### 1.3 Brand & Trademark Compliance
All private corporate firearms, optics, and tactical accessory trademarks are strictly prohibited across all `src/`, `data/`, `assets/`, `docs/`, and `README.md`. All manufacturer markings, lore, and tooltips unify to **`MI-ARSENAL`**.

---

## 2. Fixed-Point Units & Math Contracts

All simulation logic in `mig-core`, `mig-ballistics`, `mig-weapon`, and `mig-industry` uses integer fixed-point arithmetic (`int` / `long`). Floating-point is restricted strictly to `mig-pose` / `mig-neoforge` rendering.

### 2.1 Canonical Units
| Quantity | Type | Scale / Unit | Examples |
|---|---|---|---|
| Temperature | `int` | `0.1 K` | `0°C = 2732`, `20°C = 2932`, `170°C = 4432` |
| Pressure | `long` | `Pa` | `1 atm = 101_325 Pa`, `1 bar = 100_000 Pa` |
| Energy | `long` | `J` | `1 kJ = 1_000`, `1 MJ = 1_000_000` |
| Fluid volume | `int` / `long` | `mB` | `1 ingot = 144 mB`, `1 nugget = 16 mB`, `1 bucket = 1000 mB` |
| Length / Caliber / RHA | `int` | `μm` | `1 mm = 1_000 μm`, `1 m = 1_000_000 μm` |
| Mass | `long` | `mg` | `9.53 g = 9_530 mg`, `1 kg = 1_000_000 mg` |
| Velocity | `int` | `mm/s` | `840 m/s = 840_000 mm/s` |
| Impulse | `long` | `mN·s` | `(mass_mg * velocity_mm_s) / 1_000_000L` |
| Angle / Dispersion | `int` | `0.01 mrad` | `1 rad = 100_000`, `1 MOA ≈ 29` |
| Ratio / Lean / Fraction | `int` | `bp` (basis points) | `10_000 = 1.0`, `(val * bp) / 10_000L` |
| Ballistic Coefficient (G1) | `int` | `0.001` (`milli-BC`) | `BC 0.393 -> 393` |

### 2.2 Integer Trig LUT & Fixed-Point Operations
- `MigFixedMath`: delegates to `io.github.muxue1230.mi.api.unit.FixedMath` (`mulDiv`, saturating `add`/`sub`/`mul`), plus `isqrt(long x)` and `applyBp(long val, int bp)`.
- `MigTrigLut`: 1024-entry quarter-wave integer sine/cosine table indexed in `0.01 mrad` (`100_000` units/rad, `2π ≈ 628_319`) in `[-1_000_000, +1_000_000]` micro-units with linear interpolation, `sinMicro`, `cosMicro`, `sinBp`, `cosBp`, and `atan2_001Mrad`.

### 2.3 `MaterialCatalogue.Sheet.effective` Integer Parity
- `workmanship` clamped to `[0, 8]` (default `8`), `treatment` in `[0, 3]` (`0=none`, `1=quenched_tempered`, `2=annealed`, `3=quenched`).
- `deficit = 8 - clamp(workmanship, 0, 8)`.
- `hardness = clamp(baseHardness + hardnessShift(treatment) - (deficit + 1) / 4, 0, 10)`.
- `reduced(val, pct) = (int) ((val * (100L - pct) + 50L) / 100L)`:
  - `conductivity = reduced(baseConductivity, 4 * deficit)`
  - `strength = reduced(baseStrength, 5 * deficit)` (`strength_mpa`)
  - `toughness = reduced(baseToughness, 6 * deficit)`
  - `thermal_milli = (baseThermalMilli * (100L - 3L * deficit) + 50L) / 100L`
- `serviceFactorBp = ((8 + workmanship) * 10_000) / 16`; `treatmentLifeBp = {10_000, 15_000, 8_000, 12_500}`; `lifeFactorBp = (serviceFactorBp * treatmentLifeBp) / 10_000`.

---

## 3. `mi-api:0.8.0` & `MI Core 0.7.0` Integration Contracts

### 3.1 `DataComponentType` Keys
Resolved via `BuiltInRegistries.DATA_COMPONENT_TYPE`:
- `mi:temperature` (`int`, `0.1 K`)
- `mi:workmanship` (`int`, `0..8`, default `8`)
- `mi:heat_treatment` (`int`, `0..3`, default `0`)
- `mi:purity` (`PurityGrade`: `crude`, `industrial`, `high`, `electronic`)
- `mi:research_topic` (`ResourceLocation` on `mi:technical_dossier`)
- `mi:service_part`, `mi:service_state` (optional `mi_physics` components)

### 3.2 Dual-Track Data Loading
1. **Startup Track** (before registry freeze / mod setup): `data/mig/mi/engineering/*.json` parsed by `MigEngineeringCatalogue` and picked up by MI Core `MaterialCatalogue.load()`. Every registered `mig` item/block-item must have an engineering binding.
2. **Reloadable Datapack / Resource Track**:
   - `data/mig/recipe/*.json` (`mi:process` & vanilla crafting)
   - `data/mig/mi/structure/*.json`
   - `data/mig/mi/research/*.json` (4 research dossiers)
   - `data/mig/mig/{caliber,ammo,part,weapon,armor_plate,block_ballistics}/*.json`
   - `assets/mig/mig/pose/*.json`

### 3.3 Multiblock Port Access, PLC (`IRwsPlcEndpoint`), Storage & `mi-p-api` Bridges
- `IRwsPlcEndpoint` (`io.github.muxue1230.mig.api.plc.IRwsPlcEndpoint`, extending `DataPointProvider`) exposes `reserve(UUID, long)`, `release(UUID)`, `isReserved()`, `owner()`, and `writeDataPoints(DataPointSink)`.
- `MigPortBridge` abstracts fluid (`TemperedFluid`) and energy (`long` joules) access without compile-time dependency on `mi-machines`.
- `MigStorageBridge` registers `mig:munitions_safety` (`mi_storage:sealed && temperature <= 3082`) via `MiApi.storage().registerCondition(...)` inside `FMLCommonSetupEvent.enqueueWork(...)`.
- `MigPhysicsBridge` soft-bridges `mi_physics` (`mi-p-api`) via reflection when loaded, falling back cleanly to native `mig` implementations when absent.

---

## 4. Firearms, Ballistics, Fault FSM, Optics, Input & Rendering

### 4.1 64 Firearms & 258 Total Items (`mig:*`)
Canonical named core constants retained in `MigCanonicalCatalog` (full 64-firearm roster generated from `tools/mig_catalog.py` -> `MigWeaponCatalogGenerated.java` and `data/mig/mig/weapon/*.json`):
- **Total Registered Items**: `258` (`64` firearms, `47` ammo types across `14` calibers, `10` optics, `67` non-optic attachments/magazines/drums/belts, `4` NIJ plates, `7` block items, `59` industrial barrels/receivers/service parts/propellants/casings/projectiles/tooling).
- **Renamed Neutral Designations (`MI-ARSENAL` compliant)**: `weapon_m45_tac` (`M45-T`), `weapon_m226_s` (`M226-S`), `weapon_br76_rd` (`BR76-RD`), `weapon_c36_k` (`C36-K`), `optic_mrds_mini` (`MRDS-1`), `optic_ffp_5_25x56` (`FFP 5-25x56`), handling temperaments `delayed_v_flat` / `short_ak_bouncy`, archetype `smg_cb_45`.
- **Core Anchor Constants & Modern R3 Service Additions**:
| ID | Name | Tier | Caliber | Barrel (mm) | Feed / Action | Bolt | Fire Modes & RPM | Rail Standards | Cap | Base Fault (per 10k) |
|---|---|---|---|---|---|---|---|---|---|---|
| `mig:weapon_m357_service` | M357 Service | R1 | `.357 Mag` | 152 | Cylinder / DA-SA | Closed (Revolver) | Semi (180 RPM) | Iron (none) | 6 | `misfire:15` |
| `mig:weapon_m870` | M870 | R1 | `12/70 Gauge` | 508 | Tube / Pump | Closed | Pump (75 RPM) | `MIL-STD-1913`, `Slot-Rail` | 8 | `fte:12, failure_to_feed:10` |
| `mig:weapon_m24` | M24 | R1 | `7.62x51mm` | 610 | Internal Box / Bolt | Closed | Bolt (38 RPM) | `MIL-STD-1913` | 5 | `fte:6, misfire:5` |
| `mig:weapon_m9` | M9 | R2 | `9x19mm` | 125 | Box Mag / Short-Recoil | Closed | Semi (400 RPM) | `MIL-STD-1913` (under) | 15 | `stovepipe:8, failure_to_feed:8` |
| `mig:weapon_k54_9` | K54-9 | R2 | `9x19mm` | 225 | Box Mag / Roller-Delayed | Closed | Semi/Auto (800 RPM) | `MIL-STD-1913`, `Slot-Rail` | 30 | `stovepipe:10, double_feed:8` |
| `mig:weapon_akm` | AKM | R2 | `7.62x39mm` | 415 | Box Mag / Long-Stroke | Closed | Semi/Auto (600 RPM) | `Dovetail`, `Slot-Rail` | 30 | `fte:6, failure_to_feed:6, double_feed:5` |
| `mig:weapon_m17` | M17 | R3 | `9x19mm` | 119 | Box Mag / Striker | Closed | Semi (420 RPM) | `MIL-STD-1913` | 17 | `stovepipe:6, failure_to_feed:6` |
| `mig:weapon_m4a1` | M4A1 | R3 | `5.56x45mm` | 368 | Box Mag / Direct Impingement | Closed | Semi/Auto (800 RPM) | `MIL-STD-1913`, `Slot-Rail` | 30 | `stovepipe:7, double_feed:9` |
| `mig:weapon_m110` | M110 | R3 | `7.62x51mm` | 508 | Box Mag / Direct Impingement | Closed | Semi (300 RPM) | `MIL-STD-1913`, `Slot-Rail` | 20 | `fte:7, stovepipe:7` |
| `mig:weapon_m240b` | M240B | R3 | `7.62x51mm` | 550 | Belt Box / Gas Piston | **Open** | Auto (650 RPM) | `MIL-STD-1913` | 100 | `failure_to_feed:8, fte:6` (cook-off immune) |
| `mig:weapon_m107` | M107 | R4 | `12.7x99mm` | 737 | Box Mag / Short-Recoil | Closed | Semi (120 RPM) | `MIL-STD-1913` | 10 | `fte:8, stovepipe:5` |
| `mig:weapon_ak12` | AK-12 | R3 | `5.45x39mm` | 415 | Box Mag / Long-Stroke | Closed | Semi/2-rd Burst/Auto (680 RPM) | `MIL-STD-1913`, `Slot-Rail` | 30 | `stovepipe:4, failure_to_feed:4, double_feed:4` |
| `mig:weapon_ak15` | AK-15 | R3 | `7.62x39mm` | 415 | Box Mag / Long-Stroke | Closed | Semi/2-rd Burst/Auto (650 RPM) | `MIL-STD-1913`, `Slot-Rail` | 30 | `stovepipe:5, failure_to_feed:5, double_feed:4` |
| `mig:weapon_qbz191` | QBZ-191 | R3 | `5.8x42mm` | 368 | Box Mag / Short-Stroke | Closed | Semi/Auto (750 RPM) | `MIL-STD-1913`, `Slot-Rail` | 30 | `stovepipe:4, failure_to_feed:4, double_feed:4` |
| `mig:weapon_qbu191` | QBU-191 | R3 | `5.8x42mm` | 508 | Box Mag / Short-Stroke | Closed | Semi/Auto (700 RPM) | `MIL-STD-1913`, `Slot-Rail` | 20 | `stovepipe:4, failure_to_feed:4` |

### 4.2 14 Calibers & 47 Ammo Types
- **Calibers (14)**: `.357 Mag`, `12/70 Gauge`, `9x19mm`, `7.62x39mm`, `5.56x45mm`, `7.62x51mm`, `12.7x99mm`, `.45 ACP`, `5.45x39mm`, `7.62x54mmR`, `5.7x28mm`, `9x39mm`, `.338 Lapua Mag`, `5.8x42mm`.
- **47 Ammo Types**: full R1–R4 spectrum generated from `tools/mig_catalog.py`, with R3/R4 types crafted in `mig:ammo_assembly_line` (33 exact JSON-parity Java recipes) and R1/R2 in hand/assembly benches.
- **`5.8x42mm` Munitions & Accessories**: `casing_58x42` (steel-brass casing), 4 R3 cartridges (`ammo_58x42_dbp10` DBP10 Ball, `ammo_58x42_dvc12` DVC12 Match, `ammo_58x42_ap` DBU141 AP, `ammo_58x42_tracer` DBY10 Tracer), `part_muzzle_brake_58` (plus `part_suppressor_rifle` support), and 3 magazines (`mag_58x42_20`, `mag_58x42_30`, `mag_58x42_75_drum`).

### 4.3 Ballistics, Thermodynamics, 12-State FSM & Zero-Text Faults
- Internal barrel-length scaling (`ratio^0.205` 11-point LUT), propellant temperature sensitivity, impulse, and chamber-pressure safety checks via `InternalBallistics.isChamberPressureSafe(effectivePressurePa, maxSafePressurePa)` (incorporating `effectiveSafePressurePa` from workmanship, heat treatment, and barrel wear, plus `5x` `squibObstructedPressurePa` bore-obstruction spikes).
- External 19-point G1 RK2 fixed-point integrator (`25 ms` substeps, `c = 340_300 mm/s`, `g = 9_807 mm/s²`).
- Terminal RHA penetration (`(v/vRef)^1.42` 14-point LUT covering `[0, 1.3]` so barrels longer than `ref_barrel_mm` scale realistically up to `14_513 bp`), obliquity & ricochet, NIJ plates (`IIA 2500`, `IIIA 4800`, `III 12500`, `IV 19000` μm), Vanilla armor equivalents, block ballistics, acoustic delay separation (entity-bound muzzle report lookup), segmented hitboxes (`HEAD`, `TORSO`, `LIMB`) + lean (`±420_000 μm`, radius `220_000 μm`, clearance `180_000 μm`).
- Barrel cook-off (`>= 4432` in closed-bolt chambered weapons; open-bolt guns immune).
- 12-state FSM (`IDLE`, `READY`, `FIRING`, `CYCLING`, `BOLT_LOCKED_EMPTY`, `RELOADING_TAC`, `RELOADING_DRY`, `CHAMBERING`, `FAULTED`, `CLEARING_STAGE_1`, `CLEARING_STAGE_2`, `INSPECTING`), Bresenham signed fractional-tick RPM accumulator (`cycleDebtMticks`) for accurate 360–1200 RPM cyclic rates, same-tick hyper-burst support (`>1200 RPM`, e.g., AN-94 1800 RPM 2-round burst), anti-duplication magazine tracking (detachable mags require an explicit mounted `AttachmentSlot.MAGAZINE`), and `ServicePartsData` preservation across every transition.
- **100% Wear Seizure / Lockout (`10_000 bp`)**: Firing and cook-off discharge are locked out (`actionAccepted = false`, dry-click; cook-off fuse reset to `0`) whenever `barrelWearBp >= 10_000` or any installed service part (`BARREL`, `BOLT_CARRIER`, `TRIGGER_GROUP`, `RECOIL_SPRING`) reaches `10_000 bp`. The firearm `ItemStack` remains completely intact (non-firing handling ops such as `handleFireMode`, `MAG_CHECK`, `INSPECT_*`, `handleOpticAdjust`, and `UNLOAD_CHAMBER` still work) and is restored on `mig:gunsmith_bench` by replacing worn service part(s) or performing structural `repairAndClean` (bench UI reports `gui.mig.bench.status.worn_out`).
- **3-Level Zero-Text Malfunctions & Round Discard**: `hidden_faults` persists server-side via `HIDDEN_FAULT_CODEC` and registers an explicit zero-byte redacting `StreamCodec` (always decoding `HiddenFaultData.NONE`, overriding Minecraft 1.21.1's leaking `fromCodecWithRegistries` fallback), while `S2C_WEAPON_SYNC` and the `mig:weapon_state` stream codec also strip fault tags and `cookOffTicks`; battlefield HUD, tooltips, and chat never display fault names, while exact diagnosis (`MISFIRE`, `FAILURE_TO_FEED`, `STOVEPIPE`, `FTE`, `SQUIB_LOAD`, `DOUBLE_FEED`, `CHAMBER_RUPTURE`) is surfaced exclusively on `mig:gunsmith_bench`.
  - **Round Discard & Anti-Duplication**: Clearing any fault (`MISFIRE` tap-rack, Level 2 `Alt+R` / rack, or `DOUBLE_FEED` 4-step `Alt+R -> G -> R -> G`) discards the dud or jammed round (`ejectedAmmoId = null`) without returning live ammunition to inventory; open-bolt malfunctions never duplicate rounds; unfaulted `UNLOAD_CHAMBER` (`U`) continues returning 1 live round.
  - **Independent `FTE` (`Failure to Extract`)**: Level 2 fault with dedicated chamber-heat (`>= 3732` `0.1 K`), fouling, and extractor/barrel-wear triggers and distinct bolt offset cue (`2_000 bp`).
  - **Squib Load & Overpressure Chamber Rupture**: `SQUIB_LOAD` lodges a projectile in the bore; in the default catalog it occurs naturally via the `+2/10k` `black_powder: true` bonus (before condition/fouling scaling) on the 5 R1 black-powder loads (`ammo_357_bp`, `ammo_12ga_buck00_bp`, `ammo_762x51_r1`, `ammo_45acp_bp`, `ammo_762x54r_r1`), while standard smokeless loads have `0` base `squib_load` rate unless configured via datapack. Clearing `SQUIB_LOAD` via `RACK_OR_CLEAR` / `Alt+R` (`BOLT_LOCK`) restores safe operation (reloading alone does not clear it), whereas firing again with an uncleared `SQUIB_LOAD` (or firing under unsafe overpressure) fails `InternalBallistics.isChamberPressureSafe(...)`, triggers `CHAMBER_RUPTURE` (`boltLocked = true`), inflicts `6.0–16.0 HP` `mig:chamber_rupture` (`bypasses_armor`) shooter damage, and blocks firing, reloading, bolt-lock, rack-clear, unload-chamber, and magazine strip/eject (`handleFireMode`, `MAG_CHECK`, `INSPECT_*`, and `handleOpticAdjust` remain permitted) until repaired on `mig:gunsmith_bench` via structural `repairAndClean` or `BARREL` replacement (non-barrel part swaps do not clear a ruptured chamber).
- 10 optics (including `MRDS-1`, `PSO-1 4x24` BDC reticle, `FFP 5-25x56` mil-dot reticle, `PAS-13` thermal), 3 rail standards (`MIL-STD-1913`, `Slot-Rail`, `Dovetail`) + 3 adapters, 67 non-optic attachments/magazines/drums/belts (with class restrictions), 9 packets (`7 C2S + 2 S2C`), §7 zero-conflict keybinds, `mig-pose` archetype-diversified kinematics, stencil eye-relief & optional PiP FBO (true 1x outer FOV when PiP is enabled).

---

## 5. Industrial Facilities, Progression & Tooling

- **6 Dedicated Facilities**: `mig:rifling_machine` (`3x3x5`), `mig:nitration_reactor` (`3x3x4`, `15..30°C` normal / `30..45°C` `4x` wear / `>55°C` emergency relief dump + PLC interlock), `mig:gunsmith_bench`, `mig:ammo_assembly_line` (`1..8` segments), `mig:mag_loader`, `mig:ballistic_chronograph`.
- **4 Research Dossiers & R1–R4 Progression**: `mig:smokeless_nitration` (R2), `mig:match_rifling` (R3), `mig:tungsten_penetrator` (R4), `mig:composite_armor_optics` (R3/R4).
- **Verification**: `./gradlew :mig-neoforge:build checkModuleBoundaries unitTest --no-parallel`, `python tools/mig_reachability_check.py --strict`, `python tools/mig_automation_check.py --require-java`, `python tools/mig_balance_check.py`, and `./gradlew :mig-neoforge:runGameTestServer --no-parallel`.
