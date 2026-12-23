"""Canonical single source of truth for ModernIndustry-Guns (mig) items, blocks, specs, and localization."""
from __future__ import annotations

from typing import Any

MOD_ID = "mig"
MANUFACTURER = "MI-ARSENAL"

# 7 Blocks (and matching BlockItems)
BLOCKS: list[dict[str, Any]] = [
    {
        "id": "rifling_machine_controller",
        "tier": "r2",
        "en": "MI-ARSENAL Barrel Rifling Machine Controller",
        "zh": "MI-ARSENAL 枪管拉线机控制器",
        "material": "heavy_steel",
    },
    {
        "id": "nitration_reactor_controller",
        "tier": "r2",
        "en": "MI-ARSENAL Nitration Reactor Controller",
        "zh": "MI-ARSENAL 硝化反应釜控制器",
        "material": "stainless_chemical",
    },
    {
        "id": "ammo_assembly_line_controller",
        "tier": "r3",
        "en": "MI-ARSENAL Ammo Assembly Line Controller",
        "zh": "MI-ARSENAL 弹药自动装配线控制器",
        "material": "heavy_steel",
    },
    {
        "id": "gunsmith_bench",
        "tier": "r1",
        "en": "MI-ARSENAL Gunsmith Bench",
        "zh": "MI-ARSENAL 枪械整备台",
        "material": "workbench_steel",
    },
    {
        "id": "mag_loader",
        "tier": "r2",
        "en": "MI-ARSENAL Magazine Loader",
        "zh": "MI-ARSENAL 自动装弹机",
        "material": "workbench_steel",
    },
    {
        "id": "ballistic_chronograph",
        "tier": "r2",
        "en": "MI-ARSENAL Ballistic Chronograph",
        "zh": "MI-ARSENAL 弹道测速仪",
        "material": "electronic_instrument",
    },
    {
        "id": "nitration_control_valve",
        "tier": "r2",
        "en": "MI-ARSENAL Nitration Cooling Control Valve",
        "zh": "MI-ARSENAL 硝化冷却控制阀",
        "material": "stainless_chemical",
    },
]

# 7 Calibers
CALIBERS: list[dict[str, Any]] = [
    {"id": "caliber_357", "display_name": ".357 Magnum", "bore_um": 9070},
    {"id": "caliber_12ga", "display_name": "12/70 Gauge", "bore_um": 18530},
    {"id": "caliber_9x19", "display_name": "9x19mm NATO", "bore_um": 9020},
    {"id": "caliber_762x39", "display_name": "7.62x39mm", "bore_um": 7620},
    {"id": "caliber_556x45", "display_name": "5.56x45mm NATO", "bore_um": 5560},
    {"id": "caliber_762x51", "display_name": "7.62x51mm NATO", "bore_um": 7620},
    {"id": "caliber_127x99", "display_name": "12.7x99mm NATO", "bore_um": 12700},
]

# 27 Ammo Types (exact v1.2 parameters from SPEC.md §4.2)
AMMOS: list[dict[str, Any]] = [
    # .357
    {
        "id": "ammo_357_bp", "tier": "r1", "caliber": "mig:caliber_357",
        "proj_mass_mg": 10240, "prop_mass_mg": 1200, "ref_barrel_mm": 152, "ref_velocity_mm_s": 310000,
        "chamber_pressure_pa": 160_000_000, "bc_milli": 145, "rha_ref_um": 2200,
        "pellets": 1, "expansion_bp": 11500, "wear_bp": 14000, "fouling_bp": 35000,
        "frag_threshold_mm_s": 0, "tracer": False, "black_powder": True,
        "en": ".357 Magnum Black-Powder Lead", "zh": ".357 马格南黑火药铅弹",
    },
    {
        "id": "ammo_357_fmj", "tier": "r2", "caliber": "mig:caliber_357",
        "proj_mass_mg": 10240, "prop_mass_mg": 950, "ref_barrel_mm": 152, "ref_velocity_mm_s": 395000,
        "chamber_pressure_pa": 300_000_000, "bc_milli": 155, "rha_ref_um": 3800,
        "pellets": 1, "expansion_bp": 10000, "wear_bp": 10000, "fouling_bp": 10000,
        "frag_threshold_mm_s": 0, "tracer": False, "black_powder": False,
        "en": ".357 Magnum FMJ", "zh": ".357 马格南全被甲弹",
    },
    {
        "id": "ammo_357_jhp", "tier": "r3", "caliber": "mig:caliber_357",
        "proj_mass_mg": 8100, "prop_mass_mg": 1050, "ref_barrel_mm": 152, "ref_velocity_mm_s": 440000,
        "chamber_pressure_pa": 300_000_000, "bc_milli": 130, "rha_ref_um": 2600,
        "pellets": 1, "expansion_bp": 15500, "wear_bp": 10500, "fouling_bp": 10000,
        "frag_threshold_mm_s": 0, "tracer": False, "black_powder": False,
        "en": ".357 Magnum JHP", "zh": ".357 马格南空尖弹",
    },
    # 12ga
    {
        "id": "ammo_12ga_buck00_bp", "tier": "r1", "caliber": "mig:caliber_12ga",
        "proj_mass_mg": 3500, "prop_mass_mg": 4500, "ref_barrel_mm": 508, "ref_velocity_mm_s": 340000,
        "chamber_pressure_pa": 55_000_000, "bc_milli": 55, "rha_ref_um": 1400,
        "pellets": 9, "expansion_bp": 11000, "wear_bp": 12000, "fouling_bp": 40000,
        "frag_threshold_mm_s": 0, "tracer": False, "black_powder": True,
        "en": "12/70 00 Buckshot (Black Powder)", "zh": "12/70 00号黑火药鹿弹",
    },
    {
        "id": "ammo_12ga_buck00", "tier": "r2", "caliber": "mig:caliber_12ga",
        "proj_mass_mg": 3500, "prop_mass_mg": 2200, "ref_barrel_mm": 508, "ref_velocity_mm_s": 400000,
        "chamber_pressure_pa": 74_000_000, "bc_milli": 55, "rha_ref_um": 1800,
        "pellets": 9, "expansion_bp": 11000, "wear_bp": 10000, "fouling_bp": 10000,
        "frag_threshold_mm_s": 0, "tracer": False, "black_powder": False,
        "en": "12/70 00 Buckshot", "zh": "12/70 00号鹿弹",
    },
    {
        "id": "ammo_12ga_slug", "tier": "r2", "caliber": "mig:caliber_12ga",
        "proj_mass_mg": 28350, "prop_mass_mg": 2400, "ref_barrel_mm": 508, "ref_velocity_mm_s": 480000,
        "chamber_pressure_pa": 74_000_000, "bc_milli": 70, "rha_ref_um": 4500,
        "pellets": 1, "expansion_bp": 14000, "wear_bp": 10500, "fouling_bp": 11000,
        "frag_threshold_mm_s": 0, "tracer": False, "black_powder": False,
        "en": "12/70 Rifled Slug", "zh": "12/70 独头弹",
    },
    {
        "id": "ammo_12ga_ap20", "tier": "r3", "caliber": "mig:caliber_12ga",
        "proj_mass_mg": 24000, "prop_mass_mg": 2900, "ref_barrel_mm": 508, "ref_velocity_mm_s": 510000,
        "chamber_pressure_pa": 105_000_000, "bc_milli": 110, "rha_ref_um": 8500,
        "pellets": 1, "expansion_bp": 10000, "wear_bp": 12500, "fouling_bp": 10000,
        "frag_threshold_mm_s": 0, "tracer": False, "black_powder": False,
        "en": "12/70 AP-20 Sabot Slug", "zh": "12/70 AP-20 穿甲独头弹",
    },
    # 9x19
    {
        "id": "ammo_9x19_fmj", "tier": "r2", "caliber": "mig:caliber_9x19",
        "proj_mass_mg": 8040, "prop_mass_mg": 380, "ref_barrel_mm": 115, "ref_velocity_mm_s": 360000,
        "chamber_pressure_pa": 235_000_000, "bc_milli": 145, "rha_ref_um": 3200,
        "pellets": 1, "expansion_bp": 10000, "wear_bp": 10000, "fouling_bp": 10000,
        "frag_threshold_mm_s": 0, "tracer": False, "black_powder": False,
        "en": "9x19mm NATO FMJ", "zh": "9x19mm 北约全被甲弹",
    },
    {
        "id": "ammo_9x19_jhp", "tier": "r3", "caliber": "mig:caliber_9x19",
        "proj_mass_mg": 8040, "prop_mass_mg": 390, "ref_barrel_mm": 115, "ref_velocity_mm_s": 355000,
        "chamber_pressure_pa": 235_000_000, "bc_milli": 130, "rha_ref_um": 2000,
        "pellets": 1, "expansion_bp": 15000, "wear_bp": 10000, "fouling_bp": 9500,
        "frag_threshold_mm_s": 0, "tracer": False, "black_powder": False,
        "en": "9x19mm JHP", "zh": "9x19mm 空尖弹",
    },
    {
        "id": "ammo_9x19_sub", "tier": "r3", "caliber": "mig:caliber_9x19",
        "proj_mass_mg": 9530, "prop_mass_mg": 310, "ref_barrel_mm": 115, "ref_velocity_mm_s": 300000,
        "chamber_pressure_pa": 210_000_000, "bc_milli": 165, "rha_ref_um": 2900,
        "pellets": 1, "expansion_bp": 10500, "wear_bp": 9000, "fouling_bp": 9000,
        "frag_threshold_mm_s": 0, "tracer": False, "black_powder": False,
        "en": "9x19mm Subsonic", "zh": "9x19mm 亚音速弹",
    },
    {
        "id": "ammo_9x19_ap", "tier": "r3", "caliber": "mig:caliber_9x19",
        "proj_mass_mg": 5400, "prop_mass_mg": 490, "ref_barrel_mm": 115, "ref_velocity_mm_s": 460000,
        "chamber_pressure_pa": 280_000_000, "bc_milli": 115, "rha_ref_um": 7200,
        "pellets": 1, "expansion_bp": 8500, "wear_bp": 16000, "fouling_bp": 13000,
        "frag_threshold_mm_s": 0, "tracer": False, "black_powder": False,
        "en": "9x19mm AP 7N21", "zh": "9x19mm 钢芯穿甲弹",
    },
    # 7.62x39
    {
        "id": "ammo_762x39_ps", "tier": "r2", "caliber": "mig:caliber_762x39",
        "proj_mass_mg": 7970, "prop_mass_mg": 1600, "ref_barrel_mm": 415, "ref_velocity_mm_s": 715000,
        "chamber_pressure_pa": 355_000_000, "bc_milli": 275, "rha_ref_um": 7800,
        "pellets": 1, "expansion_bp": 10000, "wear_bp": 10000, "fouling_bp": 12000,
        "frag_threshold_mm_s": 0, "tracer": False, "black_powder": False,
        "en": "7.62x39mm PS Ball", "zh": "7.62x39mm PS 普通弹",
    },
    {
        "id": "ammo_762x39_hp", "tier": "r3", "caliber": "mig:caliber_762x39",
        "proj_mass_mg": 7970, "prop_mass_mg": 1600, "ref_barrel_mm": 415, "ref_velocity_mm_s": 720000,
        "chamber_pressure_pa": 355_000_000, "bc_milli": 250, "rha_ref_um": 5200,
        "pellets": 1, "expansion_bp": 14500, "wear_bp": 10000, "fouling_bp": 11000,
        "frag_threshold_mm_s": 0, "tracer": False, "black_powder": False,
        "en": "7.62x39mm HP", "zh": "7.62x39mm 空尖弹",
    },
    {
        "id": "ammo_762x39_ap", "tier": "r3", "caliber": "mig:caliber_762x39",
        "proj_mass_mg": 7900, "prop_mass_mg": 1680, "ref_barrel_mm": 415, "ref_velocity_mm_s": 730000,
        "chamber_pressure_pa": 355_000_000, "bc_milli": 280, "rha_ref_um": 11500,
        "pellets": 1, "expansion_bp": 8500, "wear_bp": 13500, "fouling_bp": 11500,
        "frag_threshold_mm_s": 0, "tracer": False, "black_powder": False,
        "en": "7.62x39mm BZ AP", "zh": "7.62x39mm BZ 穿甲弹",
    },
    {
        "id": "ammo_762x39_us", "tier": "r3", "caliber": "mig:caliber_762x39",
        "proj_mass_mg": 12500, "prop_mass_mg": 750, "ref_barrel_mm": 415, "ref_velocity_mm_s": 303000,
        "chamber_pressure_pa": 220_000_000, "bc_milli": 340, "rha_ref_um": 4200,
        "pellets": 1, "expansion_bp": 10000, "wear_bp": 8500, "fouling_bp": 14000,
        "frag_threshold_mm_s": 0, "tracer": False, "black_powder": False,
        "en": "7.62x39mm US Subsonic", "zh": "7.62x39mm US 亚音速弹",
    },
    # 5.56x45
    {
        "id": "ammo_556_m855", "tier": "r3", "caliber": "mig:caliber_556x45",
        "proj_mass_mg": 4020, "prop_mass_mg": 1650, "ref_barrel_mm": 508, "ref_velocity_mm_s": 940000,
        "chamber_pressure_pa": 430_000_000, "bc_milli": 304, "rha_ref_um": 10500,
        "pellets": 1, "expansion_bp": 10000, "wear_bp": 10000, "fouling_bp": 9000,
        "frag_threshold_mm_s": 760000, "tracer": False, "black_powder": False,
        "en": "5.56x45mm M855 Ball", "zh": "5.56x45mm M855 普通弹",
    },
    {
        "id": "ammo_556_m855a1", "tier": "r3", "caliber": "mig:caliber_556x45",
        "proj_mass_mg": 4020, "prop_mass_mg": 1750, "ref_barrel_mm": 508, "ref_velocity_mm_s": 960000,
        "chamber_pressure_pa": 430_000_000, "bc_milli": 310, "rha_ref_um": 13200,
        "pellets": 1, "expansion_bp": 10500, "wear_bp": 13000, "fouling_bp": 9500,
        "frag_threshold_mm_s": 650000, "tracer": False, "black_powder": False,
        "en": "5.56x45mm M855A1 EPR", "zh": "5.56x45mm M855A1 增强穿甲弹",
    },
    {
        "id": "ammo_556_mk262", "tier": "r3", "caliber": "mig:caliber_556x45",
        "proj_mass_mg": 4990, "prop_mass_mg": 1620, "ref_barrel_mm": 508, "ref_velocity_mm_s": 845000,
        "chamber_pressure_pa": 420_000_000, "bc_milli": 372, "rha_ref_um": 8200,
        "pellets": 1, "expansion_bp": 13500, "wear_bp": 9500, "fouling_bp": 8500,
        "frag_threshold_mm_s": 620000, "tracer": False, "black_powder": False,
        "en": "5.56x45mm Mk262 Match", "zh": "5.56x45mm Mk262 比赛级弹",
    },
    {
        "id": "ammo_556_m856", "tier": "r3", "caliber": "mig:caliber_556x45",
        "proj_mass_mg": 4130, "prop_mass_mg": 1650, "ref_barrel_mm": 508, "ref_velocity_mm_s": 900000,
        "chamber_pressure_pa": 430_000_000, "bc_milli": 290, "rha_ref_um": 8500,
        "pellets": 1, "expansion_bp": 10000, "wear_bp": 11500, "fouling_bp": 12000,
        "frag_threshold_mm_s": 780000, "tracer": True, "black_powder": False,
        "en": "5.56x45mm M856 Tracer", "zh": "5.56x45mm M856 曳光弹",
    },
    # 7.62x51
    {
        "id": "ammo_762x51_r1", "tier": "r1", "caliber": "mig:caliber_762x51",
        "proj_mass_mg": 9720, "prop_mass_mg": 2600, "ref_barrel_mm": 610, "ref_velocity_mm_s": 620000,
        "chamber_pressure_pa": 250_000_000, "bc_milli": 360, "rha_ref_um": 7000,
        "pellets": 1, "expansion_bp": 11000, "wear_bp": 13000, "fouling_bp": 32000,
        "frag_threshold_mm_s": 0, "tracer": False, "black_powder": True,
        "en": "7.62x51mm Early Black-Powder", "zh": "7.62x51mm 早期黑火药弹",
    },
    {
        "id": "ammo_762x51_m80", "tier": "r2", "caliber": "mig:caliber_762x51",
        "proj_mass_mg": 9530, "prop_mass_mg": 2850, "ref_barrel_mm": 508, "ref_velocity_mm_s": 840000,
        "chamber_pressure_pa": 415_000_000, "bc_milli": 393, "rha_ref_um": 12000,
        "pellets": 1, "expansion_bp": 10000, "wear_bp": 10000, "fouling_bp": 10000,
        "frag_threshold_mm_s": 0, "tracer": False, "black_powder": False,
        "en": "7.62x51mm M80 Ball", "zh": "7.62x51mm M80 普通弹",
    },
    {
        "id": "ammo_762x51_m62", "tier": "r3", "caliber": "mig:caliber_762x51",
        "proj_mass_mg": 9200, "prop_mass_mg": 2850, "ref_barrel_mm": 508, "ref_velocity_mm_s": 835000,
        "chamber_pressure_pa": 415_000_000, "bc_milli": 375, "rha_ref_um": 10500,
        "pellets": 1, "expansion_bp": 10000, "wear_bp": 11500, "fouling_bp": 12500,
        "frag_threshold_mm_s": 0, "tracer": True, "black_powder": False,
        "en": "7.62x51mm M62 Tracer", "zh": "7.62x51mm M62 曳光弹",
    },
    {
        "id": "ammo_762x51_m118", "tier": "r3", "caliber": "mig:caliber_762x51",
        "proj_mass_mg": 11340, "prop_mass_mg": 2800, "ref_barrel_mm": 610, "ref_velocity_mm_s": 790000,
        "chamber_pressure_pa": 415_000_000, "bc_milli": 496, "rha_ref_um": 11200,
        "pellets": 1, "expansion_bp": 12500, "wear_bp": 9500, "fouling_bp": 8500,
        "frag_threshold_mm_s": 0, "tracer": False, "black_powder": False,
        "en": "7.62x51mm M118LR Match", "zh": "7.62x51mm M118LR 远程比赛弹",
    },
    {
        "id": "ammo_762x51_m993", "tier": "r4", "caliber": "mig:caliber_762x51",
        "proj_mass_mg": 8200, "prop_mass_mg": 3050, "ref_barrel_mm": 508, "ref_velocity_mm_s": 910000,
        "chamber_pressure_pa": 415_000_000, "bc_milli": 385, "rha_ref_um": 20500,
        "pellets": 1, "expansion_bp": 8000, "wear_bp": 14500, "fouling_bp": 10000,
        "frag_threshold_mm_s": 0, "tracer": False, "black_powder": False,
        "en": "7.62x51mm M993 Tungsten AP", "zh": "7.62x51mm M993 钨芯穿甲弹",
    },
    # 12.7x99
    {
        "id": "ammo_127_m33", "tier": "r4", "caliber": "mig:caliber_127x99",
        "proj_mass_mg": 42800, "prop_mass_mg": 15200, "ref_barrel_mm": 737, "ref_velocity_mm_s": 855000,
        "chamber_pressure_pa": 380_000_000, "bc_milli": 670, "rha_ref_um": 24000,
        "pellets": 1, "expansion_bp": 10000, "wear_bp": 10000, "fouling_bp": 10000,
        "frag_threshold_mm_s": 0, "tracer": False, "black_powder": False,
        "en": "12.7x99mm M33 Ball", "zh": "12.7x99mm M33 普通弹",
    },
    {
        "id": "ammo_127_m8_api", "tier": "r4", "caliber": "mig:caliber_127x99",
        "proj_mass_mg": 40300, "prop_mass_mg": 15200, "ref_barrel_mm": 737, "ref_velocity_mm_s": 870000,
        "chamber_pressure_pa": 380_000_000, "bc_milli": 640, "rha_ref_um": 28500,
        "pellets": 1, "expansion_bp": 11000, "wear_bp": 12500, "fouling_bp": 11500,
        "frag_threshold_mm_s": 0, "tracer": False, "black_powder": False,
        "en": "12.7x99mm M8 API", "zh": "12.7x99mm M8 穿甲燃烧弹",
    },
    {
        "id": "ammo_127_m903", "tier": "r4", "caliber": "mig:caliber_127x99",
        "proj_mass_mg": 23200, "prop_mass_mg": 16500, "ref_barrel_mm": 737, "ref_velocity_mm_s": 1219000,
        "chamber_pressure_pa": 417_000_000, "bc_milli": 520, "rha_ref_um": 42000,
        "pellets": 1, "expansion_bp": 8500, "wear_bp": 16000, "fouling_bp": 11000,
        "frag_threshold_mm_s": 0, "tracer": False, "black_powder": False,
        "en": "12.7x99mm M903 SLAP", "zh": "12.7x99mm M903 脱壳穿甲弹",
    },
]

# 11 Firearms (exact SPEC.md §4.1, FaultType IDs matching FaultType.java)
WEAPONS: list[dict[str, Any]] = [
    {
        "id": "weapon_m357_service", "display_name": "MI-ARSENAL M357 Service", "zh": "MI-ARSENAL M357 制式转轮手枪",
        "tier": "r1", "caliber": "mig:caliber_357", "barrel_mm": 152, "feed_action": "cylinder_da_sa",
        "open_bolt": False, "fire_modes": ["semi"], "rpm": 180, "rail_standards": [], "capacity": 6,
        "base_faults_per_10k": {"misfire": 15}, "slots": ["muzzle"],
        "base_dispersion_001_mrad": 95, "thermal_mass_j_per_k": 380,
    },
    {
        "id": "weapon_m870", "display_name": "MI-ARSENAL M870", "zh": "MI-ARSENAL M870 泵动霰弹枪",
        "tier": "r1", "caliber": "mig:caliber_12ga", "barrel_mm": 508, "feed_action": "tube_pump",
        "open_bolt": False, "fire_modes": ["pump"], "rpm": 75, "rail_standards": ["mil_std_1913", "slot_rail"], "capacity": 8,
        "base_faults_per_10k": {"stovepipe": 12, "failure_to_feed": 10}, "slots": ["optic", "underbarrel"],
        "base_dispersion_001_mrad": 140, "thermal_mass_j_per_k": 520,
    },
    {
        "id": "weapon_m24", "display_name": "MI-ARSENAL M24", "zh": "MI-ARSENAL M24 栓动狙击步枪",
        "tier": "r1", "caliber": "mig:caliber_762x51", "barrel_mm": 610, "feed_action": "internal_box_bolt",
        "open_bolt": False, "fire_modes": ["bolt"], "rpm": 38, "rail_standards": ["mil_std_1913"], "capacity": 5,
        "base_faults_per_10k": {"stovepipe": 6, "misfire": 5}, "slots": ["optic", "muzzle", "underbarrel"],
        "base_dispersion_001_mrad": 26, "thermal_mass_j_per_k": 620,
    },
    {
        "id": "weapon_m9", "display_name": "MI-ARSENAL M9", "zh": "MI-ARSENAL M9 制式手枪",
        "tier": "r2", "caliber": "mig:caliber_9x19", "barrel_mm": 125, "feed_action": "box_mag_short_recoil",
        "open_bolt": False, "fire_modes": ["semi"], "rpm": 400, "rail_standards": ["mil_std_1913"], "capacity": 15,
        "base_faults_per_10k": {"stovepipe": 8, "failure_to_feed": 8}, "slots": ["muzzle", "underbarrel", "magazine"],
        "base_dispersion_001_mrad": 110, "thermal_mass_j_per_k": 320,
    },
    {
        "id": "weapon_k54_9", "display_name": "MI-ARSENAL K54-9", "zh": "MI-ARSENAL K54-9 滚柱延迟冲锋枪",
        "tier": "r2", "caliber": "mig:caliber_9x19", "barrel_mm": 225, "feed_action": "box_mag_roller_delayed",
        "open_bolt": False, "fire_modes": ["semi", "auto"], "rpm": 800, "rail_standards": ["mil_std_1913", "slot_rail"], "capacity": 30,
        "base_faults_per_10k": {"stovepipe": 10, "double_feed": 8}, "slots": ["optic", "muzzle", "underbarrel", "magazine"],
        "base_dispersion_001_mrad": 78, "thermal_mass_j_per_k": 440,
    },
    {
        "id": "weapon_akm", "display_name": "MI-ARSENAL AKM", "zh": "MI-ARSENAL AKM 自动步枪",
        "tier": "r2", "caliber": "mig:caliber_762x39", "barrel_mm": 415, "feed_action": "box_mag_long_stroke",
        "open_bolt": False, "fire_modes": ["semi", "auto"], "rpm": 600, "rail_standards": ["dovetail", "slot_rail"], "capacity": 30,
        "base_faults_per_10k": {"stovepipe": 6, "failure_to_feed": 6, "double_feed": 5}, "slots": ["optic", "muzzle", "underbarrel", "magazine"],
        "base_dispersion_001_mrad": 68, "thermal_mass_j_per_k": 490,
    },
    {
        "id": "weapon_m17", "display_name": "MI-ARSENAL M17", "zh": "MI-ARSENAL M17 击针式手枪",
        "tier": "r3", "caliber": "mig:caliber_9x19", "barrel_mm": 119, "feed_action": "box_mag_striker",
        "open_bolt": False, "fire_modes": ["semi"], "rpm": 420, "rail_standards": ["mil_std_1913"], "capacity": 17,
        "base_faults_per_10k": {"stovepipe": 6, "failure_to_feed": 6}, "slots": ["optic", "muzzle", "underbarrel", "magazine"],
        "base_dispersion_001_mrad": 98, "thermal_mass_j_per_k": 330,
    },
    {
        "id": "weapon_m4a1", "display_name": "MI-ARSENAL M4A1", "zh": "MI-ARSENAL M4A1 卡宾枪",
        "tier": "r3", "caliber": "mig:caliber_556x45", "barrel_mm": 368, "feed_action": "box_mag_direct_impingement",
        "open_bolt": False, "fire_modes": ["semi", "auto"], "rpm": 800, "rail_standards": ["mil_std_1913", "slot_rail"], "capacity": 30,
        "base_faults_per_10k": {"stovepipe": 7, "double_feed": 9}, "slots": ["optic", "muzzle", "underbarrel", "magazine"],
        "base_dispersion_001_mrad": 42, "thermal_mass_j_per_k": 460,
    },
    {
        "id": "weapon_m110", "display_name": "MI-ARSENAL M110", "zh": "MI-ARSENAL M110 精确射手步枪",
        "tier": "r3", "caliber": "mig:caliber_762x51", "barrel_mm": 508, "feed_action": "box_mag_direct_impingement",
        "open_bolt": False, "fire_modes": ["semi"], "rpm": 300, "rail_standards": ["mil_std_1913", "slot_rail"], "capacity": 20,
        "base_faults_per_10k": {"stovepipe": 7, "failure_to_feed": 7}, "slots": ["optic", "muzzle", "underbarrel", "magazine"],
        "base_dispersion_001_mrad": 29, "thermal_mass_j_per_k": 580,
    },
    {
        "id": "weapon_m240b", "display_name": "MI-ARSENAL M240B", "zh": "MI-ARSENAL M240B 通用机枪",
        "tier": "r3", "caliber": "mig:caliber_762x51", "barrel_mm": 550, "feed_action": "belt_box_gas_piston",
        "open_bolt": True, "fire_modes": ["auto"], "rpm": 650, "rail_standards": ["mil_std_1913"], "capacity": 100,
        "base_faults_per_10k": {"failure_to_feed": 8, "stovepipe": 6}, "slots": ["optic", "underbarrel", "magazine"],
        "base_dispersion_001_mrad": 64, "thermal_mass_j_per_k": 820,
    },
    {
        "id": "weapon_m107", "display_name": "MI-ARSENAL M107", "zh": "MI-ARSENAL M107 反器材步枪",
        "tier": "r4", "caliber": "mig:caliber_127x99", "barrel_mm": 737, "feed_action": "box_mag_short_recoil",
        "open_bolt": False, "fire_modes": ["semi"], "rpm": 120, "rail_standards": ["mil_std_1913"], "capacity": 10,
        "base_faults_per_10k": {"failure_to_feed": 8, "stovepipe": 5}, "slots": ["optic", "muzzle", "underbarrel", "magazine"],
        "base_dispersion_001_mrad": 28, "thermal_mass_j_per_k": 1150,
    },
]

# 6 Optics
OPTICS: list[dict[str, Any]] = [
    {
        "id": "optic_m68_cco", "display_name": "MI-ARSENAL M68 CCO Reflex", "zh": "MI-ARSENAL M68 CCO 反射式红点镜",
        "tier": "r3", "slot": "optic", "rail_standard": "mil_std_1913",
        "magnification_steps_bp": [10000], "eye_relief_um": 120000, "thermal": False,
        "zero_min_m": 50, "zero_max_m": 200, "zero_step_m": 50,
        "dispersion_mod_bp": 9400, "recoil_mod_bp": 10000, "velocity_mod_bp": 10000, "sound_mod_bp": 10000,
    },
    {
        "id": "optic_su231", "display_name": "MI-ARSENAL SU-231 Holographic", "zh": "MI-ARSENAL SU-231 全息瞄准镜",
        "tier": "r3", "slot": "optic", "rail_standard": "mil_std_1913",
        "magnification_steps_bp": [10000], "eye_relief_um": 110000, "thermal": False,
        "zero_min_m": 50, "zero_max_m": 300, "zero_step_m": 50,
        "dispersion_mod_bp": 9200, "recoil_mod_bp": 10000, "velocity_mod_bp": 10000, "sound_mod_bp": 10000,
    },
    {
        "id": "optic_prism_4x32", "display_name": "MI-ARSENAL 4x32 Prism Optic", "zh": "MI-ARSENAL 4x32 棱镜瞄准镜",
        "tier": "r3", "slot": "optic", "rail_standard": "mil_std_1913",
        "magnification_steps_bp": [40000], "eye_relief_um": 68000, "thermal": False,
        "zero_min_m": 100, "zero_max_m": 600, "zero_step_m": 100,
        "dispersion_mod_bp": 9000, "recoil_mod_bp": 10000, "velocity_mod_bp": 10000, "sound_mod_bp": 10000,
    },
    {
        "id": "optic_lpvo_1_8x24", "display_name": "MI-ARSENAL 1-8x24 LPVO", "zh": "MI-ARSENAL 1-8x24 低倍率变倍镜",
        "tier": "r3", "slot": "optic", "rail_standard": "mil_std_1913",
        "magnification_steps_bp": [10000, 20000, 40000, 60000, 80000], "eye_relief_um": 90000, "thermal": False,
        "zero_min_m": 100, "zero_max_m": 800, "zero_step_m": 100,
        "dispersion_mod_bp": 8800, "recoil_mod_bp": 10000, "velocity_mod_bp": 10000, "sound_mod_bp": 10000,
    },
    {
        "id": "optic_sniper_10x42", "display_name": "MI-ARSENAL 10x42 Mil Sniper Scope", "zh": "MI-ARSENAL 10x42 密位狙击镜",
        "tier": "r4", "slot": "optic", "rail_standard": "mil_std_1913",
        "magnification_steps_bp": [100000], "eye_relief_um": 85000, "thermal": False,
        "zero_min_m": 100, "zero_max_m": 1000, "zero_step_m": 50,
        "dispersion_mod_bp": 8200, "recoil_mod_bp": 10000, "velocity_mod_bp": 10000, "sound_mod_bp": 10000,
    },
    {
        "id": "optic_pas13", "display_name": "MI-ARSENAL PAS-13 Thermal Sight", "zh": "MI-ARSENAL PAS-13 热成像瞄准镜",
        "tier": "r4", "slot": "optic", "rail_standard": "mil_std_1913",
        "magnification_steps_bp": [20000, 40000], "eye_relief_um": 75000, "thermal": True,
        "zero_min_m": 100, "zero_max_m": 800, "zero_step_m": 100,
        "dispersion_mod_bp": 8500, "recoil_mod_bp": 10000, "velocity_mod_bp": 10000, "sound_mod_bp": 10000,
    },
]

# 19 Attachment Parts (3 rails, 5 muzzles, 3 underbarrels, 8 magazines)
PARTS: list[dict[str, Any]] = [
    # 3 Rail standards / adapters
    {
        "id": "part_rail_mil_std_1913", "display_name": "MI-ARSENAL MIL-STD-1913 Rail", "zh": "MI-ARSENAL MIL-STD-1913 战术导轨",
        "tier": "r2", "slot": "optic", "rail_standard": "mil_std_1913", "compatible_calibers": [],
        "dispersion_mod_bp": 9800, "recoil_mod_bp": 10000, "velocity_mod_bp": 10000, "sound_mod_bp": 10000, "capacity": 0,
    },
    {
        "id": "part_rail_slot_rail", "display_name": "MI-ARSENAL Slot-Rail Segment", "zh": "MI-ARSENAL Slot-Rail 槽轨片",
        "tier": "r2", "slot": "underbarrel", "rail_standard": "slot_rail", "compatible_calibers": [],
        "dispersion_mod_bp": 9900, "recoil_mod_bp": 9800, "velocity_mod_bp": 10000, "sound_mod_bp": 10000, "capacity": 0,
    },
    {
        "id": "part_rail_dovetail", "display_name": "MI-ARSENAL Dovetail Side Mount", "zh": "MI-ARSENAL 燕尾槽侧挂导轨",
        "tier": "r2", "slot": "optic", "rail_standard": "dovetail", "compatible_calibers": ["mig:caliber_762x39"],
        "dispersion_mod_bp": 9600, "recoil_mod_bp": 10000, "velocity_mod_bp": 10000, "sound_mod_bp": 10000, "capacity": 0,
    },
    # 5 Muzzles
    {
        "id": "part_muzzle_brake_762", "display_name": "MI-ARSENAL 7.62 Muzzle Brake", "zh": "MI-ARSENAL 7.62 制退器",
        "tier": "r2", "slot": "muzzle", "rail_standard": "none",
        "compatible_calibers": ["mig:caliber_762x39", "mig:caliber_762x51"],
        "dispersion_mod_bp": 9800, "recoil_mod_bp": 7800, "velocity_mod_bp": 10000, "sound_mod_bp": 11500, "capacity": 0,
    },
    {
        "id": "part_flash_hider_556", "display_name": "MI-ARSENAL 5.56 Flash Hider", "zh": "MI-ARSENAL 5.56 消焰器",
        "tier": "r3", "slot": "muzzle", "rail_standard": "none",
        "compatible_calibers": ["mig:caliber_556x45"],
        "dispersion_mod_bp": 9400, "recoil_mod_bp": 9200, "velocity_mod_bp": 10000, "sound_mod_bp": 9800, "capacity": 0,
    },
    {
        "id": "part_suppressor_9mm", "display_name": "MI-ARSENAL 9mm Sound Suppressor", "zh": "MI-ARSENAL 9mm 消音器",
        "tier": "r3", "slot": "muzzle", "rail_standard": "none",
        "compatible_calibers": ["mig:caliber_9x19", "mig:caliber_357"],
        "dispersion_mod_bp": 9600, "recoil_mod_bp": 9000, "velocity_mod_bp": 10150, "sound_mod_bp": 4500, "capacity": 0,
    },
    {
        "id": "part_suppressor_rifle", "display_name": "MI-ARSENAL Rifle Sound Suppressor", "zh": "MI-ARSENAL 步枪消音器",
        "tier": "r3", "slot": "muzzle", "rail_standard": "none",
        "compatible_calibers": ["mig:caliber_556x45", "mig:caliber_762x39", "mig:caliber_762x51"],
        "dispersion_mod_bp": 9500, "recoil_mod_bp": 8800, "velocity_mod_bp": 10100, "sound_mod_bp": 5000, "capacity": 0,
    },
    {
        "id": "part_muzzle_brake_127", "display_name": "MI-ARSENAL 12.7mm Tank Brake", "zh": "MI-ARSENAL 12.7mm 矢口制退器",
        "tier": "r4", "slot": "muzzle", "rail_standard": "none",
        "compatible_calibers": ["mig:caliber_127x99"],
        "dispersion_mod_bp": 9800, "recoil_mod_bp": 6500, "velocity_mod_bp": 10000, "sound_mod_bp": 12000, "capacity": 0,
    },
    # 3 Underbarrels
    {
        "id": "part_vertical_foregrip", "display_name": "MI-ARSENAL Vertical Foregrip", "zh": "MI-ARSENAL 垂直前握把",
        "tier": "r2", "slot": "underbarrel", "rail_standard": "slot_rail", "compatible_calibers": [],
        "dispersion_mod_bp": 9600, "recoil_mod_bp": 8500, "velocity_mod_bp": 10000, "sound_mod_bp": 10000, "capacity": 0,
    },
    {
        "id": "part_tactical_light", "display_name": "MI-ARSENAL Tactical Weapon Light", "zh": "MI-ARSENAL 战术枪灯",
        "tier": "r3", "slot": "underbarrel", "rail_standard": "mil_std_1913", "compatible_calibers": [],
        "dispersion_mod_bp": 9500, "recoil_mod_bp": 9800, "velocity_mod_bp": 10000, "sound_mod_bp": 10000, "capacity": 0,
    },
    {
        "id": "part_folding_bipod", "display_name": "MI-ARSENAL Folding Bipod", "zh": "MI-ARSENAL 折叠两脚架",
        "tier": "r2", "slot": "underbarrel", "rail_standard": "mil_std_1913", "compatible_calibers": [],
        "dispersion_mod_bp": 8200, "recoil_mod_bp": 7500, "velocity_mod_bp": 10000, "sound_mod_bp": 10000, "capacity": 0,
    },
    # 8 Detachable Magazines
    {
        "id": "mag_m9_15", "display_name": "MI-ARSENAL M9 15-Round Magazine", "zh": "MI-ARSENAL M9 15发弹匣",
        "tier": "r2", "slot": "magazine", "rail_standard": "none", "compatible_calibers": ["mig:caliber_9x19"],
        "dispersion_mod_bp": 10000, "recoil_mod_bp": 10000, "velocity_mod_bp": 10000, "sound_mod_bp": 10000, "capacity": 15,
    },
    {
        "id": "mag_k54_9_30", "display_name": "MI-ARSENAL K54-9 30-Round Magazine", "zh": "MI-ARSENAL K54-9 30发弹匣",
        "tier": "r2", "slot": "magazine", "rail_standard": "none", "compatible_calibers": ["mig:caliber_9x19"],
        "dispersion_mod_bp": 10000, "recoil_mod_bp": 10000, "velocity_mod_bp": 10000, "sound_mod_bp": 10000, "capacity": 30,
    },
    {
        "id": "mag_akm_30", "display_name": "MI-ARSENAL AKM 30-Round Magazine", "zh": "MI-ARSENAL AKM 30发弹匣",
        "tier": "r2", "slot": "magazine", "rail_standard": "none", "compatible_calibers": ["mig:caliber_762x39"],
        "dispersion_mod_bp": 10000, "recoil_mod_bp": 10000, "velocity_mod_bp": 10000, "sound_mod_bp": 10000, "capacity": 30,
    },
    {
        "id": "mag_m17_17", "display_name": "MI-ARSENAL M17 17-Round Magazine", "zh": "MI-ARSENAL M17 17发弹匣",
        "tier": "r3", "slot": "magazine", "rail_standard": "none", "compatible_calibers": ["mig:caliber_9x19"],
        "dispersion_mod_bp": 10000, "recoil_mod_bp": 10000, "velocity_mod_bp": 10000, "sound_mod_bp": 10000, "capacity": 17,
    },
    {
        "id": "mag_m4a1_30", "display_name": "MI-ARSENAL M4A1 30-Round Magazine", "zh": "MI-ARSENAL M4A1 30发弹匣",
        "tier": "r3", "slot": "magazine", "rail_standard": "none", "compatible_calibers": ["mig:caliber_556x45"],
        "dispersion_mod_bp": 10000, "recoil_mod_bp": 10000, "velocity_mod_bp": 10000, "sound_mod_bp": 10000, "capacity": 30,
    },
    {
        "id": "mag_m110_20", "display_name": "MI-ARSENAL M110 20-Round Magazine", "zh": "MI-ARSENAL M110 20发弹匣",
        "tier": "r3", "slot": "magazine", "rail_standard": "none", "compatible_calibers": ["mig:caliber_762x51"],
        "dispersion_mod_bp": 10000, "recoil_mod_bp": 10000, "velocity_mod_bp": 10000, "sound_mod_bp": 10000, "capacity": 20,
    },
    {
        "id": "mag_m240b_100", "display_name": "MI-ARSENAL M240B 100-Round Belt Box", "zh": "MI-ARSENAL M240B 100发弹链箱",
        "tier": "r3", "slot": "magazine", "rail_standard": "none", "compatible_calibers": ["mig:caliber_762x51"],
        "dispersion_mod_bp": 10000, "recoil_mod_bp": 10000, "velocity_mod_bp": 10000, "sound_mod_bp": 10000, "capacity": 100,
    },
    {
        "id": "mag_m107_10", "display_name": "MI-ARSENAL M107 10-Round Magazine", "zh": "MI-ARSENAL M107 10发弹匣",
        "tier": "r4", "slot": "magazine", "rail_standard": "none", "compatible_calibers": ["mig:caliber_127x99"],
        "dispersion_mod_bp": 10000, "recoil_mod_bp": 10000, "velocity_mod_bp": 10000, "sound_mod_bp": 10000, "capacity": 10,
    },
]

# 4 NIJ Armor Plates
ARMOR_PLATES: list[dict[str, Any]] = [
    {
        "id": "plate_nij_iia", "display_name": "MI-ARSENAL NIJ IIA Soft Plate", "zh": "MI-ARSENAL NIJ IIA 级软质防弹插板",
        "tier": "r2", "nij_level": "iia", "rha_um": 2500, "max_integrity_bp": 10000, "mass_mg": 1400000,
    },
    {
        "id": "plate_nij_iiia", "display_name": "MI-ARSENAL NIJ IIIA Aramid Plate", "zh": "MI-ARSENAL NIJ IIIA 级芳纶防弹插板",
        "tier": "r2", "nij_level": "iiia", "rha_um": 4800, "max_integrity_bp": 10000, "mass_mg": 1900000,
    },
    {
        "id": "plate_nij_iii", "display_name": "MI-ARSENAL NIJ III UHMWPE Plate", "zh": "MI-ARSENAL NIJ III 级聚乙烯防弹插板",
        "tier": "r3", "nij_level": "iii", "rha_um": 12500, "max_integrity_bp": 10000, "mass_mg": 2400000,
    },
    {
        "id": "plate_nij_iv", "display_name": "MI-ARSENAL NIJ IV Ceramic-Carbide Plate", "zh": "MI-ARSENAL NIJ IV 级复合碳化钨插板",
        "tier": "r4", "nij_level": "iv", "rha_um": 19000, "max_integrity_bp": 10000, "mass_mg": 3200000,
    },
]

# 39 Industrial Tooling, Barrels, Receivers, Propellants & Munitions Intermediates
MATERIALS_AND_PARTS: list[dict[str, Any]] = [
    # Tooling
    {"id": "rifling_broach", "tier": "r2", "en": "Alloy Steel Rifling Broach", "zh": "合金钢拉线拉刀", "mat": "tool_alloy", "hazardous": False},
    # Barrels & Blanks
    {"id": "barrel_revolver_r1", "tier": "r1", "en": "M357 Forged Revolver Barrel", "zh": "M357 锻造转轮枪管", "mat": "barrel_std", "hazardous": False},
    {"id": "barrel_shotgun_r1", "tier": "r1", "en": "12ga Smoothbore Shotgun Barrel", "zh": "12号滑膛霰弹枪管", "mat": "barrel_std", "hazardous": False},
    {"id": "barrel_rifle_r1", "tier": "r1", "en": "M24 Heavy Bore Rifle Barrel", "zh": "M24 初代重型步枪管", "mat": "barrel_std", "hazardous": False},
    {"id": "barrel_blank_pistol", "tier": "r2", "en": "Pistol Barrel Blank", "zh": "手枪枪管毛坯", "mat": "barrel_std", "hazardous": False},
    {"id": "barrel_blank_rifle", "tier": "r2", "en": "Rifle Barrel Blank", "zh": "步枪枪管毛坯", "mat": "barrel_std", "hazardous": False},
    {"id": "barrel_blank_heavy", "tier": "r4", "en": "12.7mm Heavy Barrel Blank", "zh": "12.7mm 重型枪管毛坯", "mat": "barrel_heavy", "hazardous": False},
    {"id": "barrel_pistol_std", "tier": "r2", "en": "Rifled Pistol Barrel", "zh": "线膛手枪管", "mat": "barrel_std", "hazardous": False},
    {"id": "barrel_rifle_std", "tier": "r2", "en": "Rifled Rifle Barrel", "zh": "线膛步枪管", "mat": "barrel_std", "hazardous": False},
    {"id": "barrel_pistol_match", "tier": "r3", "en": "Match-Grade Pistol Barrel", "zh": "比赛级手枪管", "mat": "barrel_match", "hazardous": False},
    {"id": "barrel_rifle_match", "tier": "r3", "en": "Match-Grade Rifle Barrel", "zh": "比赛级步枪管", "mat": "barrel_match", "hazardous": False},
    {"id": "barrel_heavy_match", "tier": "r4", "en": "Match-Grade 12.7mm Heavy Barrel", "zh": "比赛级 12.7mm 重型枪管", "mat": "barrel_heavy", "hazardous": False},
    # Receivers & Actions
    {"id": "receiver_revolver", "tier": "r1", "en": "Revolver Frame & Cylinder", "zh": "转轮枪架与弹巢", "mat": "workbench_steel", "hazardous": False},
    {"id": "receiver_shotgun", "tier": "r1", "en": "Pump Shotgun Receiver", "zh": "泵动霰弹机匣", "mat": "workbench_steel", "hazardous": False},
    {"id": "receiver_bolt_action", "tier": "r1", "en": "Bolt-Action Rifle Receiver", "zh": "栓动步枪机匣", "mat": "heavy_steel", "hazardous": False},
    {"id": "receiver_pistol", "tier": "r2", "en": "Forged Pistol Frame & Slide", "zh": "锻造手枪套筒与下机匣", "mat": "heavy_steel", "hazardous": False},
    {"id": "receiver_stamped", "tier": "r2", "en": "Stamped Automatic Receiver", "zh": "冲压自动机匣", "mat": "heavy_steel", "hazardous": False},
    {"id": "receiver_precision", "tier": "r3", "en": "CNC Precision Receiver", "zh": "数控精密机匣", "mat": "barrel_match", "hazardous": False},
    {"id": "receiver_anti_materiel", "tier": "r4", "en": "Superalloy Anti-Materiel Receiver", "zh": "高温合金反器材机匣", "mat": "barrel_heavy", "hazardous": False},
    {"id": "bolt_carrier_group", "tier": "r2", "en": "Bolt Carrier Group", "zh": "枪机框组件", "mat": "tool_alloy", "hazardous": False},
    {"id": "trigger_assembly", "tier": "r1", "en": "Fire Control Trigger Group", "zh": "击发扳机组", "mat": "workbench_steel", "hazardous": False},
    {"id": "polymer_furniture", "tier": "r3", "en": "Reinforced Polymer Furniture", "zh": "增强聚合物护木枪托", "mat": "polymer_composite", "hazardous": False},
    # Propellants, Primers, Casings & Projectiles
    {"id": "black_powder", "tier": "r1", "en": "Standardized Black Powder", "zh": "制式黑火药", "mat": "energetic_powder", "hazardous": True},
    {"id": "primer_percussion", "tier": "r1", "en": "Percussion Cap Primer", "zh": "早期限用底火", "mat": "energetic_powder", "hazardous": True},
    {"id": "primer_boxer", "tier": "r2", "en": "Boxer Non-Corrosive Primer", "zh": "博克塞无腐蚀底火", "mat": "energetic_powder", "hazardous": True},
    {"id": "nitrocellulose", "tier": "r2", "en": "Washed Nitrocellulose", "zh": "精制硝化纤维素", "mat": "energetic_powder", "hazardous": True},
    {"id": "smokeless_propellant", "tier": "r2", "en": "Double-Base Smokeless Propellant", "zh": "双基无烟发射药", "mat": "energetic_powder", "hazardous": True},
    {"id": "progressive_propellant", "tier": "r3", "en": "Extruded Progressive Propellant", "zh": "渐燃挤出无烟发射药", "mat": "energetic_powder", "hazardous": True},
    {"id": "casing_357", "tier": "r1", "en": ".357 Brass Casing", "zh": ".357 黄铜弹壳", "mat": "brass_ammo", "hazardous": False},
    {"id": "hull_12ga", "tier": "r1", "en": "12/70 Brass-Head Hull", "zh": "12/70 铜底弹壳", "mat": "brass_ammo", "hazardous": False},
    {"id": "casing_9x19", "tier": "r2", "en": "9x19mm Brass Casing", "zh": "9x19mm 黄铜弹壳", "mat": "brass_ammo", "hazardous": False},
    {"id": "casing_762x39", "tier": "r2", "en": "7.62x39mm Steel-Brass Casing", "zh": "7.62x39mm 钢铜复合弹壳", "mat": "brass_ammo", "hazardous": False},
    {"id": "casing_556x45", "tier": "r3", "en": "5.56x45mm Brass Casing", "zh": "5.56x45mm 黄铜弹壳", "mat": "brass_ammo", "hazardous": False},
    {"id": "casing_762x51", "tier": "r1", "en": "7.62x51mm Brass Casing", "zh": "7.62x51mm 黄铜弹壳", "mat": "brass_ammo", "hazardous": False},
    {"id": "casing_127x99", "tier": "r4", "en": "12.7x99mm Heavy Brass Casing", "zh": "12.7x99mm 重型黄铜弹壳", "mat": "brass_ammo", "hazardous": False},
    {"id": "proj_lead_core", "tier": "r1", "en": "Swaged Lead Projectile Core", "zh": "模压铅弹芯", "mat": "lead_proj", "hazardous": False},
    {"id": "proj_fmj_jacketed", "tier": "r2", "en": "Copper-Jacketed FMJ Projectile", "zh": "铜被甲弹头", "mat": "brass_ammo", "hazardous": False},
    {"id": "proj_steel_penetrator", "tier": "r3", "en": "Hardened Steel Penetrator Core", "zh": "硬化钢芯穿甲弹头", "mat": "tool_alloy", "hazardous": False},
    {"id": "proj_tungsten_core", "tier": "r4", "en": "Tungsten Carbide Penetrator Core", "zh": "碳化钨穿甲弹芯", "mat": "tungsten_carbide", "hazardous": False},
    {"id": "tracer_compound", "tier": "r3", "en": "Pyrotechnic Tracer Compound", "zh": "曳光药剂柱", "mat": "energetic_powder", "hazardous": True},
    {"id": "incendiary_compound", "tier": "r4", "en": "Armor-Piercing Incendiary Fill", "zh": "穿甲燃烧装药", "mat": "energetic_powder", "hazardous": True},
    {"id": "ir_bolometer_core", "tier": "r4", "en": "Uncooled IR Bolometer Core", "zh": "非制冷红外测辐射热计芯", "mat": "electronic_instrument", "hazardous": False},
]

# Block Ballistics
BLOCK_BALLISTICS: list[dict[str, Any]] = [
    {"file": "timber_planks", "target": "#minecraft:planks", "rha_um": 1200, "ricochet_angle_deg": 78, "shatters": False, "spall_bp": 1500},
    {"file": "logs", "target": "#minecraft:logs", "rha_um": 2400, "ricochet_angle_deg": 75, "shatters": False, "spall_bp": 1500},
    {"file": "sand", "target": "#minecraft:sand", "rha_um": 2500, "ricochet_angle_deg": 82, "shatters": False, "spall_bp": 500},
    {"file": "dirt", "target": "#minecraft:dirt", "rha_um": 2500, "ricochet_angle_deg": 82, "shatters": False, "spall_bp": 500},
    {"file": "glass", "target": "#c:glass_blocks", "rha_um": 400, "ricochet_angle_deg": 85, "shatters": True, "spall_bp": 2500},
    {"file": "stone", "target": "#minecraft:base_stone_overworld", "rha_um": 6500, "ricochet_angle_deg": 70, "shatters": False, "spall_bp": 3000},
    {"file": "stone_bricks", "target": "#minecraft:stone_bricks", "rha_um": 8500, "ricochet_angle_deg": 70, "shatters": False, "spall_bp": 3500},
    {"file": "iron_block", "target": "minecraft:iron_block", "rha_um": 20000, "ricochet_angle_deg": 65, "shatters": False, "spall_bp": 4500},
    {"file": "machine_casing", "target": "mi:machine_casing", "rha_um": 25000, "ricochet_angle_deg": 65, "shatters": False, "spall_bp": 4500},
    {"file": "obsidian", "target": "minecraft:obsidian", "rha_um": 60000, "ricochet_angle_deg": 60, "shatters": False, "spall_bp": 1000},
]


def all_block_ids() -> list[str]:
    return [f"{MOD_ID}:{b['id']}" for b in BLOCKS]


def all_item_ids() -> list[str]:
    ids: list[str] = []
    ids.extend(f"{MOD_ID}:{b['id']}" for b in BLOCKS)
    ids.extend(f"{MOD_ID}:{w['id']}" for w in WEAPONS)
    ids.extend(f"{MOD_ID}:{a['id']}" for a in AMMOS)
    ids.extend(f"{MOD_ID}:{o['id']}" for o in OPTICS)
    ids.extend(f"{MOD_ID}:{p['id']}" for p in PARTS)
    ids.extend(f"{MOD_ID}:{ap['id']}" for ap in ARMOR_PLATES)
    ids.extend(f"{MOD_ID}:{m['id']}" for m in MATERIALS_AND_PARTS)
    return ids


def all_hazardous_item_ids() -> list[str]:
    ids = [f"{MOD_ID}:{a['id']}" for a in AMMOS]
    ids.extend(f"{MOD_ID}:{m['id']}" for m in MATERIALS_AND_PARTS if m["hazardous"])
    return ids
