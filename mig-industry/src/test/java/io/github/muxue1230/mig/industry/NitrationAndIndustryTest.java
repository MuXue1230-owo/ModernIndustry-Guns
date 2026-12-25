package io.github.muxue1230.mig.industry;

import io.github.muxue1230.mi.api.capability.CapabilitySet;
import io.github.muxue1230.mi.api.fluid.TemperedFluid;
import io.github.muxue1230.mi.api.machine.DataPointSink;
import io.github.muxue1230.mi.api.machine.MachineStatus;
import io.github.muxue1230.mi.api.machine.MaintenanceTarget;
import io.github.muxue1230.mi.api.machine.ReasonCode;
import io.github.muxue1230.mi.api.material.PurityGrade;
import io.github.muxue1230.mi.api.multiblock.PortInfo;
import io.github.muxue1230.mi.api.multiblock.PortRole;
import io.github.muxue1230.mi.api.multiblock.PortType;
import io.github.muxue1230.mi.api.multiblock.StructureContext;
import io.github.muxue1230.mig.api.spec.AttachmentSlot;
import io.github.muxue1230.mi.api.storage.StorageEnvironment;
import io.github.muxue1230.mig.api.weapon.FaultType;
import io.github.muxue1230.mig.api.MigConstants;
import io.github.muxue1230.mig.api.component.ArmorPlateData;
import io.github.muxue1230.mig.api.component.AttachmentsData;
import io.github.muxue1230.mig.api.component.HiddenFaultData;
import io.github.muxue1230.mig.api.component.InstalledServicePart;
import io.github.muxue1230.mig.api.component.MagazineStateData;
import io.github.muxue1230.mig.api.component.OpticStateData;
import io.github.muxue1230.mig.api.component.ServicePartsData;
import io.github.muxue1230.mig.api.component.WeaponStateData;
import io.github.muxue1230.mig.api.spec.ServicePartSlot;
import io.github.muxue1230.mig.api.plc.IRwsPlcEndpoint;
import io.github.muxue1230.mig.api.spec.AmmoSpec;
import io.github.muxue1230.mig.api.spec.FireMode;
import io.github.muxue1230.mig.api.weapon.WeaponFsmState;
import io.github.muxue1230.mig.core.component.MigDataComponents;
import io.github.muxue1230.mig.industry.logic.AmmoAssemblyLineLogic;
import io.github.muxue1230.mig.industry.logic.MultiblockPortAccess;
import io.github.muxue1230.mig.industry.logic.NitrationReactorLogic;
import io.github.muxue1230.mig.industry.logic.RiflingMachineLogic;
import io.github.muxue1230.mig.industry.machine.BallisticChronographCore;
import io.github.muxue1230.mig.industry.machine.ComponentStorageAdapter;
import io.github.muxue1230.mig.industry.machine.GunsmithBenchCore;
import io.github.muxue1230.mig.industry.machine.MagLoaderCore;
import io.github.muxue1230.mig.industry.machine.NitrationControlValveCore;
import io.github.muxue1230.mig.industry.storage.MunitionsSafetyCondition;
import io.github.muxue1230.mig.platform.MigNetwork;
import io.github.muxue1230.mig.platform.MigPhysicsBridge;
import io.github.muxue1230.mig.platform.MigPlatform;
import io.github.muxue1230.mig.platform.MigPortBridge;
import io.github.muxue1230.mig.platform.MigRegistries;
import io.github.muxue1230.mig.platform.MigResourceScanner;
import io.github.muxue1230.mig.platform.MigStorageBridge;
import io.github.muxue1230.mig.weapon.catalog.MigCanonicalCatalog;
import io.github.muxue1230.mig.weapon.mag.MagazineOps;
import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.Bootstrap;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.material.Fluids;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

final class NitrationAndIndustryTest {
    private TestEnvironment env;

    @BeforeAll
    static void bootstrapVanilla() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @BeforeEach
    void setUp() {
        env = new TestEnvironment();
        MigPlatform.install(
                env.registries,
                MigNetwork.NOOP,
                MigPortBridge.DEFAULT,
                MigStorageBridge.DEFAULT,
                MigPhysicsBridge.DEFAULT,
                MigResourceScanner.EMPTY,
                false,
                false,
                modId -> false
        );
    }

    @AfterEach
    void tearDown() {
        MigPlatform.install(
                MigRegistries.DEFAULT,
                MigNetwork.NOOP,
                MigPortBridge.DEFAULT,
                MigStorageBridge.DEFAULT,
                MigPhysicsBridge.DEFAULT,
                MigResourceScanner.EMPTY,
                false,
                false,
                modId -> false
        );
    }

    // ---- 1. NitrationReactorLogic thermal zones, cooling & relief dump ----

    @Test
    void nitrationNormalZoneMaintains1xWearAndNominalYield() {
        NitrationReactorLogic reactor = new NitrationReactorLogic(env.portAccess);
        reactor.setRequireDossiers(false);
        FakeStructureContext ctx = env.createContext("nitration_reactor", 0, CapabilitySet.EMPTY);

        BlockPos inItemPos = new BlockPos(0, 0, 1);
        BlockPos outItemPos = new BlockPos(0, 0, 2);
        BlockPos inFluidAmmonia = new BlockPos(1, 0, 1);
        BlockPos inFluidAcid = new BlockPos(1, 0, 3);
        BlockPos inFluidWater = new BlockPos(1, 0, 4);
        BlockPos outFluidPos = new BlockPos(1, 0, 2);
        BlockPos energyPos = new BlockPos(2, 0, 1);

        SimpleContainer inItems = new SimpleContainer(9);
        SimpleContainer outItems = new SimpleContainer(9);
        inItems.setItem(0, env.stack("minecraft:paper", 16));
        inItems.setItem(1, env.stack("mi:catalyst_bed", 1));

        ctx.addPort(inItemPos, PortType.ITEM, PortRole.INPUT);
        ctx.addPort(outItemPos, PortType.ITEM, PortRole.OUTPUT);
        ctx.addPort(inFluidAmmonia, PortType.FLUID, PortRole.INPUT);
        ctx.addPort(inFluidAcid, PortType.FLUID, PortRole.INPUT);
        ctx.addPort(inFluidWater, PortType.FLUID, PortRole.INPUT);
        ctx.addPort(outFluidPos, PortType.FLUID, PortRole.OUTPUT);
        ctx.addPort(energyPos, PortType.ENERGY, PortRole.CONSUME);

        env.itemContainers.put(inItemPos, inItems);
        env.itemContainers.put(outItemPos, outItems);
        env.addFluidInput(inFluidAmmonia, "mi:ammonia", 1_000L);
        env.addFluidInput(inFluidAcid, "mi:sulfuric_acid", 1_000L);
        env.addFluidInput(inFluidWater, "minecraft:water", 5_000L);
        env.energyBuffers.put(energyPos, 200_000L);

        // Valve at 50% (5_000 bp) -> 10 mB/tick water removes exact 0.4 K/tick exothermic heat
        reactor.writeControl("COOLING_VALVE_BP", 5_000);
        reactor.setTemperature01K(MigConstants.AMBIENT_TEMP_01K); // 2932 = 20.0 C

        for (int t = 0; t < 120; t++) {
            reactor.tick(ctx, 1);
        }

        assertTrue(reactor.isNormalZone(), "Reactor should remain in 15..30C normal band");
        assertEquals(MigConstants.AMBIENT_TEMP_01K, reactor.temperature01K());
        assertEquals(1, reactor.currentWearRate());
        assertFalse(reactor.isThermalDrift());
        assertFalse(reactor.isReliefActive());
        assertEquals(120L, reactor.sealDamage());
        assertEquals(MigConstants.BP_ONE, reactor.lastBatchYieldBp());
        assertEquals(4, env.countItem(outItems, "mig:nitrocellulose"));

        List<TemperedFluid> steamOut = env.fluidOutputs.getOrDefault(outFluidPos, List.of());
        assertFalse(steamOut.isEmpty());
        assertEquals(PurityGrade.HIGH, steamOut.get(steamOut.size() - 1).purity());

        Map<String, Object> points = captureDataPoints(reactor);
        assertEquals(20L, points.get("temp_c"));
        assertEquals(1L, points.get("wear_rate"));
        assertEquals(10L, points.get("cooling_flow"));
        assertEquals(false, points.get("relief_active"));
        assertEquals(false, points.get("reserved"));
    }

    @Test
    void nitrationThermalDriftCauses4xWearAndDegradedPurity() {
        NitrationReactorLogic reactor = new NitrationReactorLogic(env.portAccess);
        reactor.setRequireDossiers(false);
        FakeStructureContext ctx = env.createContext("nitration_reactor", 0, CapabilitySet.EMPTY);

        BlockPos inItemPos = new BlockPos(0, 0, 1);
        BlockPos outItemPos = new BlockPos(0, 0, 2);
        BlockPos inFluidAmmonia = new BlockPos(1, 0, 1);
        BlockPos inFluidAcid = new BlockPos(1, 0, 3);
        BlockPos inFluidWater = new BlockPos(1, 0, 4);
        BlockPos outFluidPos = new BlockPos(1, 0, 2);
        BlockPos energyPos = new BlockPos(2, 0, 1);

        SimpleContainer inItems = new SimpleContainer(9);
        SimpleContainer outItems = new SimpleContainer(9);
        inItems.setItem(0, env.stack("minecraft:paper", 16));
        inItems.setItem(1, env.stack("mi:catalyst_bed", 1));

        ctx.addPort(inItemPos, PortType.ITEM, PortRole.INPUT);
        ctx.addPort(outItemPos, PortType.ITEM, PortRole.OUTPUT);
        ctx.addPort(inFluidAmmonia, PortType.FLUID, PortRole.INPUT);
        ctx.addPort(inFluidAcid, PortType.FLUID, PortRole.INPUT);
        ctx.addPort(inFluidWater, PortType.FLUID, PortRole.INPUT);
        ctx.addPort(outFluidPos, PortType.FLUID, PortRole.OUTPUT);
        ctx.addPort(energyPos, PortType.ENERGY, PortRole.CONSUME);

        env.itemContainers.put(inItemPos, inItems);
        env.itemContainers.put(outItemPos, outItems);
        env.addFluidInput(inFluidAmmonia, "mi:ammonia", 1_000L);
        env.addFluidInput(inFluidAcid, "mi:sulfuric_acid", 1_000L);
        env.addFluidInput(inFluidWater, "minecraft:water", 5_000L);
        env.energyBuffers.put(energyPos, 200_000L);

        // Start inside 30..45C thermal drift zone (3100 = 36.8 C) with balanced valve
        reactor.setTemperature01K(3_100);
        reactor.writeControl("COOLING_VALVE_BP", 5_000);

        for (int t = 0; t < 120; t++) {
            reactor.tick(ctx, 1);
        }

        assertTrue(reactor.isThermalDrift());
        assertEquals(4, reactor.currentWearRate());
        assertEquals(480L, reactor.sealDamage(), "Drift zone must apply 4x seal wear");
        assertEquals(3, env.countItem(outItems, "mig:nitrocellulose"), "Drift zone must reduce batch yield");
        assertEquals(7_500, reactor.lastBatchYieldBp());

        List<TemperedFluid> steamOut = env.fluidOutputs.getOrDefault(outFluidPos, List.of());
        assertEquals(PurityGrade.CRUDE, steamOut.get(steamOut.size() - 1).purity());
    }

    @Test
    void nitrationOver55CTiggersEmergencyReliefDumpAndOverheatFault() {
        NitrationReactorLogic reactor = new NitrationReactorLogic(env.portAccess);
        reactor.setRequireDossiers(false);
        FakeStructureContext ctx = env.createContext("nitration_reactor", 0, CapabilitySet.EMPTY);

        BlockPos inItemPos = new BlockPos(0, 0, 1);
        BlockPos outItemPos = new BlockPos(0, 0, 2);
        BlockPos inFluidAmmonia = new BlockPos(1, 0, 1);
        BlockPos inFluidAcid = new BlockPos(1, 0, 3);
        BlockPos energyPos = new BlockPos(2, 0, 1);

        SimpleContainer inItems = new SimpleContainer(9);
        SimpleContainer outItems = new SimpleContainer(9);
        inItems.setItem(0, env.stack("minecraft:paper", 16));
        inItems.setItem(1, env.stack("mi:catalyst_bed", 1));

        ctx.addPort(inItemPos, PortType.ITEM, PortRole.INPUT);
        ctx.addPort(outItemPos, PortType.ITEM, PortRole.OUTPUT);
        ctx.addPort(inFluidAmmonia, PortType.FLUID, PortRole.INPUT);
        ctx.addPort(inFluidAcid, PortType.FLUID, PortRole.INPUT);
        ctx.addPort(energyPos, PortType.ENERGY, PortRole.CONSUME);

        env.itemContainers.put(inItemPos, inItems);
        env.itemContainers.put(outItemPos, outItems);
        env.addFluidInput(inFluidAmmonia, "mi:ammonia", 1_000L);
        env.addFluidInput(inFluidAcid, "mi:sulfuric_acid", 1_000L);
        env.energyBuffers.put(energyPos, 200_000L);

        // Shut cooling valve completely -> uncooled exothermic runaway > 55 C (3282)
        NitrationControlValveCore valve = new NitrationControlValveCore();
        valve.writeControl("COOLING_VALVE_BP", 0);
        reactor.writeControl("COOLING_VALVE_BP", valve.effectiveFlowBp());
        reactor.setTemperature01K(3_250);

        for (int t = 0; t < 20; t++) {
            reactor.tick(ctx, 1);
        }

        assertTrue(reactor.isReliefActive());
        assertEquals(MachineStatus.FAULT, ctx.status());
        assertEquals(ReasonCode.OVERHEAT, ctx.reason());
        assertEquals(-1, reactor.activeRecipeIndex(), "Relief dump must vent active batch");
        assertEquals(0, reactor.progressTicks(), "Relief dump must clear progress");
        assertEquals(0, env.countItem(outItems, "mig:nitrocellulose"));

        Map<String, Object> points = captureDataPoints(reactor);
        assertEquals(true, points.get("relief_active"));

        // Reset rejected while still too hot, succeeds once cooled
        assertFalse(reactor.writeControl("RESET", 1.0));
        reactor.setTemperature01K(MigConstants.AMBIENT_TEMP_01K);
        assertTrue(reactor.clearRelief(ctx));
        assertFalse(reactor.isReliefActive());
        assertEquals(MachineStatus.IDLE, ctx.status());
    }

    @Test
    void nitrationControlValveClampsFlowAndRespectsRun() {
        NitrationControlValveCore valve = new NitrationControlValveCore();
        assertEquals(5_000, valve.coolingValveBp());
        assertTrue(valve.writeControl("COOLING_VALVE_BP", 15_000));
        assertEquals(10_000, valve.coolingValveBp());
        assertTrue(valve.writeControl("COOLING_VALVE_BP", -500));
        assertEquals(0, valve.coolingValveBp());
        assertTrue(valve.writeControl("VALVE", 7_500));
        assertEquals(7_500, valve.effectiveFlowBp());
        assertTrue(valve.writeControl("RUN", 0));
        assertEquals(0, valve.effectiveFlowBp());
        assertEquals(0.0, valve.readControl(""));
    }

    // ---- 2. IRwsPlcEndpoint reserve / release / conflict ----

    @Test
    void rwsPlcEndpointsEnforceExclusiveReservationAndRelease() {
        UUID plcA = UUID.randomUUID();
        UUID plcB = UUID.randomUUID();

        List<IRwsPlcEndpoint> endpoints = List.of(
                new RiflingMachineLogic(env.portAccess),
                new NitrationReactorLogic(env.portAccess),
                new AmmoAssemblyLineLogic(env.portAccess),
                new BallisticChronographCore(),
                new NitrationControlValveCore()
        );

        for (IRwsPlcEndpoint ep : endpoints) {
            assertFalse(ep.isReserved());
            assertNull(ep.owner());

            assertTrue(ep.reserve(plcA, 100L));
            assertTrue(ep.isReserved());
            assertEquals(plcA, ep.owner());
            assertTrue(ep.reserve(plcA, 110L), "Same owner re-reserve must succeed");
            assertFalse(ep.reserve(plcB, 115L), "Different owner reserve must conflict");
            assertFalse(ep.release(plcB), "Different owner release must fail");
            assertTrue(ep.isReserved());

            Map<String, Object> points = captureDataPoints(ep);
            assertEquals(true, points.get("reserved"));
            assertNotEquals(0L, points.get("owner_hash"));

            assertTrue(ep.release(plcA));
            assertFalse(ep.isReserved());
            assertNull(ep.owner());
            assertTrue(ep.reserve(plcB, 120L));
            assertEquals(plcB, ep.owner());
        }
    }

    // ---- 3. RiflingMachineLogic cutting fluid, spindle gate & MaintenanceTarget ----

    @Test
    void riflingMachineRequiresSpindleForMatchAndAppliesHeatTreatmentLifeBonus() {
        RiflingMachineLogic rifling = new RiflingMachineLogic(env.portAccess);
        rifling.setRequireDossiers(false);

        BlockPos in1 = new BlockPos(0, 0, 1);
        BlockPos in2 = new BlockPos(0, 0, 2);
        BlockPos out1 = new BlockPos(1, 0, 1);
        BlockPos out2 = new BlockPos(1, 0, 2);
        BlockPos fluidIn = new BlockPos(2, 0, 1);
        BlockPos energyIn = new BlockPos(2, 0, 2);
        BlockPos maintPos = new BlockPos(3, 0, 1);

        SimpleContainer inC1 = new SimpleContainer(4);
        SimpleContainer inC2 = new SimpleContainer(4);
        SimpleContainer outC1 = new SimpleContainer(4);
        SimpleContainer outC2 = new SimpleContainer(4);
        SimpleContainer maintC = new SimpleContainer(6);

        env.itemContainers.put(in1, inC1);
        env.itemContainers.put(in2, inC2);
        env.itemContainers.put(out1, outC1);
        env.itemContainers.put(out2, outC2);
        env.maintContainers.put(maintPos, maintC);
        env.addFluidInput(fluidIn, "mi:cutting_fluid", 500L);
        env.energyBuffers.put(energyIn, 500_000L);

        // Try R4 match barrel without spindle -> blocked MISSING_MODULE
        inC1.setItem(0, env.stack("mig:barrel_blank_heavy", 1));
        FakeStructureContext noSpindleCtx = env.createContext("rifling_machine", 0, CapabilitySet.EMPTY);
        addRiflingPorts(noSpindleCtx, in1, in2, out1, out2, fluidIn, energyIn, maintPos);

        rifling.tick(noSpindleCtx, 1);
        assertEquals(MachineStatus.BLOCKED, noSpindleCtx.status());
        assertEquals(ReasonCode.MISSING_MODULE, noSpindleCtx.reason());

        // Add mi:five_axis_spindle capability (operation/milling = 2) -> runs 300 ticks, consumes 50 mB cutting fluid & 120 kJ
        CapabilitySet withSpindle = CapabilitySet.builder().add(RiflingMachineLogic.CAP_MILLING, 2L).build();
        FakeStructureContext spindleCtx = env.createContext("rifling_machine", 0, withSpindle);
        addRiflingPorts(spindleCtx, in1, in2, out1, out2, fluidIn, energyIn, maintPos);

        for (int t = 0; t < 300; t++) {
            rifling.tick(spindleCtx, 1);
        }

        assertEquals(1, env.countItem(outC1, "mig:barrel_heavy_match") + env.countItem(outC2, "mig:barrel_heavy_match"));
        assertEquals(450L, env.fluidAmount(fluidIn, "mi:cutting_fluid"), "Must consume 50 mB cutting fluid");
        assertEquals(500_000L - (300L * 400L), env.energyBuffers.get(energyIn));
        assertEquals(1L, rifling.broachDamage());

        // MaintenanceTarget with mi:heat_treatment = 1 (1.5x durability -> 375 life)
        ItemStack temperedBroach = env.stack("mig:rifling_broach", 1);
        env.heatTreatmentMap.put(temperedBroach.getItem(), 1);
        env.workmanshipMap.put(temperedBroach.getItem(), 8);
        assertTrue(rifling.acceptsSpare(RiflingMachineLogic.PART_RIFLING_BROACH, temperedBroach));
        maintC.setItem(0, temperedBroach);

        int maintStatus = rifling.requestMaintenance(spindleCtx, RiflingMachineLogic.PART_RIFLING_BROACH, null);
        assertEquals(MaintenanceTarget.STATUS_SWAPPING, maintStatus);
        assertEquals(0L, rifling.broachDamage());
        assertEquals(375L, rifling.broachCapacity(), "Heat treatment 1 must grant 1.5x broach life (375)");
        assertFalse(rifling.acceptsSpare(RiflingMachineLogic.PART_RIFLING_BROACH, maintC.getItem(4)),
                "Scrap slot must never receive an intact rifling_broach");
        if (!maintC.getItem(4).isEmpty()) {
            assertEquals(RiflingMachineLogic.STEEL_NUGGET_ID, env.itemToId.get(maintC.getItem(4).getItem()));
        }

        Map<String, Object> points = captureDataPoints(rifling);
        assertEquals(8L, points.get("quality_workmanship"));
        assertEquals(10L, points.get("quality_hardness"));
        assertEquals(true, points.get("quality_pass"));
    }

    private static void addRiflingPorts(
            FakeStructureContext ctx,
            BlockPos in1, BlockPos in2, BlockPos out1, BlockPos out2,
            BlockPos fluidIn, BlockPos energyIn, BlockPos maintPos
    ) {
        ctx.addPort(in1, PortType.ITEM, PortRole.INPUT);
        ctx.addPort(in2, PortType.ITEM, PortRole.INPUT);
        ctx.addPort(out1, PortType.ITEM, PortRole.OUTPUT);
        ctx.addPort(out2, PortType.ITEM, PortRole.OUTPUT);
        ctx.addPort(fluidIn, PortType.FLUID, PortRole.INPUT);
        ctx.addPort(energyIn, PortType.ENERGY, PortRole.CONSUME);
        ctx.addPort(maintPos, PortType.MAINTENANCE, PortRole.NONE);
    }

    // ---- 4. AmmoAssemblyLineLogic 1..8 segment parallelism ----

    @Test
    void ammoAssemblyLineScalesParallelBatchesAcross1To8Segments() {
        assertEquals(1, AmmoAssemblyLineLogic.clampParallelCount(0));
        assertEquals(4, AmmoAssemblyLineLogic.clampParallelCount(4));
        assertEquals(8, AmmoAssemblyLineLogic.clampParallelCount(12));

        AmmoAssemblyLineLogic line = new AmmoAssemblyLineLogic(env.portAccess);
        line.setRequireDossiers(false);
        FakeStructureContext ctx = env.createContext("ammo_assembly_line", 6, CapabilitySet.EMPTY);

        BlockPos inPos = new BlockPos(0, 0, 1);
        BlockPos outPos = new BlockPos(0, 0, 2);
        BlockPos energyPos = new BlockPos(0, 0, 3);

        SimpleContainer inC = new SimpleContainer(9);
        SimpleContainer outC = new SimpleContainer(9);
        inC.setItem(0, env.stack("mig:casing_556x45", 64));
        inC.setItem(1, env.stack("mig:proj_steel_penetrator", 64));
        inC.setItem(2, env.stack("mig:progressive_propellant", 32));
        inC.setItem(3, env.stack("mig:primer_boxer", 64));

        ctx.addPort(inPos, PortType.ITEM, PortRole.INPUT);
        ctx.addPort(outPos, PortType.ITEM, PortRole.OUTPUT);
        ctx.addPort(energyPos, PortType.ENERGY, PortRole.CONSUME);

        env.itemContainers.put(inPos, inC);
        env.itemContainers.put(outPos, outC);
        env.energyBuffers.put(energyPos, 2_000_000L);

        // 8 ticks * dt=10 = 80 ticks -> 6 parallel batches of 6x ammo_556_m855 = 36 rounds!
        for (int i = 0; i < 8; i++) {
            line.tick(ctx, 10);
        }

        assertEquals(6, line.parallelCount());
        assertEquals(36, env.countItem(outC, "mig:ammo_556_m855"));

        Map<String, Object> points = captureDataPoints(line);
        assertEquals(6L, points.get("parallel_count"));
    }

    // ---- 5. MagLoaderCore LIFO filling ----

    @Test
    void magLoaderFillsLifoAndMovesFullMagazineToOutput() {
        ComponentStorageAdapter adapter = ComponentStorageAdapter.forTesting(env.itemResolver);
        MagLoaderCore loader = new MagLoaderCore(adapter, 2);
        SimpleContainer container = new SimpleContainer(MagLoaderCore.CONTAINER_SIZE);

        ItemStack mag = env.stack("mig:mag_m107_10", 1); // 10-rd 12.7x99 mag
        ItemStack wrongAmmo = env.stack("mig:ammo_556_m855", 10);
        container.setItem(MagLoaderCore.SLOT_MAG_IN, mag);
        container.setItem(MagLoaderCore.SLOT_AMMO_IN, wrongAmmo);

        assertEquals(MagLoaderCore.StepStatus.CALIBER_MISMATCH, loader.tick(container));

        // Load 9 M33 + 1 M903 on top (last pushed = top = first fed!)
        container.setItem(MagLoaderCore.SLOT_AMMO_IN, env.stack("mig:ammo_127_m33", 9));
        for (int i = 0; i < 18; i++) {
            loader.tick(container);
        }
        MagazineStateData partial = adapter.readMagazineState(container.getItem(MagLoaderCore.SLOT_MAG_IN));
        assertNotNull(partial);
        assertEquals(9, partial.count());
        assertTrue(container.getItem(MagLoaderCore.SLOT_MAG_OUT).isEmpty());

        container.setItem(MagLoaderCore.SLOT_AMMO_IN, env.stack("mig:ammo_127_m903", 1));
        loader.tick(container);
        assertEquals(MagLoaderCore.StepStatus.COMPLETED_MAG, loader.tick(container));
        assertTrue(container.getItem(MagLoaderCore.SLOT_MAG_IN).isEmpty());

        ItemStack fullMag = container.getItem(MagLoaderCore.SLOT_MAG_OUT);
        assertFalse(fullMag.isEmpty());
        MagazineStateData finalMag = adapter.readMagazineState(fullMag);
        assertNotNull(finalMag);
        assertTrue(finalMag.isFull());
        assertEquals(MigCanonicalCatalog.AMMO_127_M903, finalMag.peekTop());
        MagazineOps.PopResult firstPop = MagazineOps.popTopRound(finalMag);
        assertEquals(MigCanonicalCatalog.AMMO_127_M903, firstPop.poppedAmmoId());
        assertEquals(MigCanonicalCatalog.AMMO_127_M33, firstPop.updated().peekTop());
    }

    // ---- 6. BallisticChronographCore telemetry & ControlPoint ----

    @Test
    void ballisticChronographMeasuresTelemetryAndExposesControlPoint() {
        BallisticChronographCore chrono = new BallisticChronographCore();
        AmmoSpec m903 = MigCanonicalCatalog.requireAmmo(MigCanonicalCatalog.AMMO_127_M903);
        chrono.setPassCriteria(1_150, 35_000, 10);

        BallisticChronographCore.Measurement m = chrono.testBatch(m903, 737, MigConstants.AMBIENT_TEMP_01K, List.of(8, 8, 8));
        assertEquals(1_219, m.velocityMs());
        assertTrue(m.energyJ() > 17_000L);
        assertEquals(42_000, m.rhaUm());
        assertEquals(0, m.sdMs());
        assertTrue(m.passed());
        assertEquals(3, m.sampleCount());

        assertEquals(1_219.0, chrono.readControl("VELOCITY_MS"));
        assertEquals(1.0, chrono.readControl("PASSED"));
        assertTrue(chrono.writeControl("RUN", 0.0));
        assertEquals(0.0, chrono.readControl("RUN"));
        assertTrue(chrono.writeControl("RESET", 1.0));
        assertEquals(0, chrono.sampleCount());

        Map<String, Object> points = captureDataPoints(chrono);
        assertEquals(0L, points.get("velocity_ms"));
        assertEquals(false, points.get("passed"));
    }

    // ---- 7. GunsmithBenchCore crafting, repair, barrel swap, faults, dossier authoring ----

    @Test
    void gunsmithBenchHandlesAssemblyAttachmentsBarrelSwapFaultClearingAndDossier() {
        ComponentStorageAdapter adapter = ComponentStorageAdapter.forTesting(env.itemResolver);
        GunsmithBenchCore bench = new GunsmithBenchCore(adapter);
        SimpleContainer c = new SimpleContainer(GunsmithBenchCore.CONTAINER_SIZE);

        // Assemble M4A1 (missing match_rifling dossier must fail!)
        c.setItem(0, env.stack("mig:barrel_rifle_match", 1));
        c.setItem(1, env.stack("mig:receiver_precision", 1));
        c.setItem(2, env.stack("mig:bolt_carrier_group", 1));
        c.setItem(3, env.stack("mig:trigger_assembly", 1));
        c.setItem(4, env.stack("mig:recoil_spring_std", 1));
        c.setItem(5, env.stack("mig:polymer_furniture", 1));
        c.setItem(6, env.stack("mig:mag_m4a1_30", 1));
        GunsmithBenchCore.OperationResult noDos = bench.assembleWeapon(c, MigCanonicalCatalog.WEAPON_M4A1);
        assertFalse(noDos.success());
        assertEquals("missing_dossier", noDos.code());

        // Add non-consumed match_rifling dossier in slot 7 -> succeeds & mounts default mag!
        ItemStack matchDos = env.stack("mi:technical_dossier", 1);
        adapter.writeResearchTopic(matchDos, ResourceLocation.fromNamespaceAndPath(MigConstants.MOD_ID, "match_rifling"));
        c.setItem(7, matchDos);
        assertTrue(bench.assembleWeapon(c, MigCanonicalCatalog.WEAPON_M4A1).success());

        ItemStack m4a1 = c.getItem(GunsmithBenchCore.SLOT_OUTPUT);
        assertFalse(m4a1.isEmpty());
        assertEquals(MigCanonicalCatalog.PART_MAG_M4A1_30, adapter.readAttachments(m4a1).get(AttachmentSlot.MAGAZINE),
                "Assembled M4A1 must have its default mag mounted in ATTACHMENTS.MAGAZINE");
        assertFalse(c.getItem(7).isEmpty(), "Technical dossier must NOT be consumed");
        c.clearContent();

        // Mount M68 CCO optic + inspect/clear server-only hidden fault + swap barrel
        adapter.writeHiddenFault(m4a1, new HiddenFaultData(FaultType.DOUBLE_FEED, 0, 500L));
        adapter.writeWeaponState(m4a1, new WeaponStateData(
                WeaponFsmState.FAULTED, FireMode.SEMI, MigCanonicalCatalog.AMMO_556_M855,
                3_500, 4_000, 2_500, false, 0, 0, FaultType.NONE
        ));
        c.setItem(GunsmithBenchCore.SLOT_WEAPON, m4a1);
        c.setItem(GunsmithBenchCore.SLOT_PART, env.stack("mig:optic_m68_cco", 1));
        assertTrue(bench.mountAttachment(c).success());
        assertEquals(MigCanonicalCatalog.OPTIC_M68_CCO, adapter.readAttachments(m4a1).get(AttachmentSlot.OPTIC));

        GunsmithBenchCore.FaultDiagnostic diag = bench.inspectFault(m4a1);
        assertTrue(diag.faulted());
        assertEquals(FaultType.DOUBLE_FEED, diag.faultType());
        assertTrue(bench.clearFault(c).success());
        assertFalse(bench.inspectFault(m4a1).faulted());
        assertEquals(WeaponFsmState.READY, adapter.readWeaponState(m4a1).fsmState());

        c.setItem(GunsmithBenchCore.SLOT_PART, env.stack("mig:barrel_rifle_match", 1));
        assertTrue(bench.swapBarrel(c).success());
        assertEquals(0, adapter.readWeaponState(m4a1).barrelWearBp());
        assertEquals(0, adapter.readWeaponState(m4a1).foulingBp());
        assertEquals(MigConstants.AMBIENT_TEMP_01K, adapter.readWeaponState(m4a1).barrelTemp01K());

        // Author smokeless_nitration dossier
        c.clearContent();
        c.setItem(0, env.stack("minecraft:paper", 8));
        c.setItem(1, env.stack("minecraft:ink_sac", 1));
        c.setItem(2, env.stack("minecraft:blaze_powder", 2));
        c.setItem(3, env.stack("mi:control_board", 1));
        c.setItem(4, env.stack("mig:black_powder", 4));
        ResourceLocation topic = ResourceLocation.fromNamespaceAndPath(MigConstants.MOD_ID, "smokeless_nitration");
        assertTrue(bench.authorDossier(c, topic).success());
        ItemStack dossier = c.getItem(GunsmithBenchCore.SLOT_OUTPUT);
        assertEquals(topic, adapter.readResearchTopic(dossier));
    }

    @Test
    void gunsmithBenchPreservesPartMetaAdapterLocksAndServicePartsAcrossAll60Recipes() {
        ComponentStorageAdapter adapter = ComponentStorageAdapter.forTesting(env.itemResolver);
        GunsmithBenchCore bench = new GunsmithBenchCore(adapter);
        SimpleContainer c = new SimpleContainer(GunsmithBenchCore.CONTAINER_SIZE);

        // 1. Every single one of the 64 firearms has a GunsmithBench recipe
        assertEquals(64, GunsmithBenchCore.WEAPON_RECIPES.size());
        for (var weaponId : MigCanonicalCatalog.allWeapons().keySet()) {
            assertTrue(GunsmithBenchCore.WEAPON_RECIPES.containsKey(weaponId), "Missing bench recipe for " + weaponId);
        }

        // 2. Adapter mounting, adapter_in_use lock, and PartMeta preservation
        ItemStack akm = env.stack("mig:weapon_akm", 1);
        ItemStack adapterPart = env.stack("mig:part_adapter_dovetail_1913", 1);
        adapter.writePartWear(adapterPart, 1_500);
        adapter.writeWorkmanship(adapterPart, 6);
        adapter.writeHeatTreatment(adapterPart, 1);
        adapter.writeTemperature(adapterPart, 3_050);

        c.setItem(GunsmithBenchCore.SLOT_WEAPON, akm);
        c.setItem(GunsmithBenchCore.SLOT_PART, env.stack("mig:optic_lpvo_1_8x24", 1));
        assertFalse(bench.mountAttachment(c).success(), "AKM must reject 1913 optic without adapter");

        c.setItem(GunsmithBenchCore.SLOT_PART, adapterPart);
        assertTrue(bench.mountAttachment(c).success());

        c.setItem(GunsmithBenchCore.SLOT_PART, env.stack("mig:optic_lpvo_1_8x24", 1));
        assertTrue(bench.mountAttachment(c).success());

        GunsmithBenchCore.OperationResult lockFail = bench.unmountAttachment(c, AttachmentSlot.RAIL_ADAPTER);
        assertFalse(lockFail.success());
        assertEquals("adapter_in_use", lockFail.code());

        assertTrue(bench.unmountAttachment(c, AttachmentSlot.OPTIC).success());
        c.setItem(GunsmithBenchCore.SLOT_OUTPUT, ItemStack.EMPTY);
        assertTrue(bench.unmountAttachment(c, AttachmentSlot.RAIL_ADAPTER).success());
        ItemStack restoredAdapter = c.getItem(GunsmithBenchCore.SLOT_OUTPUT);
        assertEquals(1_500, adapter.readPartWear(restoredAdapter));
        assertEquals(6, adapter.readWorkmanship(restoredAdapter));
        assertEquals(1, adapter.readHeatTreatment(restoredAdapter));
        assertEquals(3_050, adapter.readTemperature(restoredAdapter));

        // 3. Service-part swaps across all 4 slots preserve receiver workmanship/HT, attachments, optic zero, and magazine
        c.clearContent();
        ItemStack m4 = env.stack("mig:weapon_m4a1", 1);
        adapter.writeWorkmanship(m4, 7);
        adapter.writeHeatTreatment(m4, 2);
        OpticStateData zero = new OpticStateData(3, 500, 8, false);
        MagazineStateData mag = MagazineOps.createFilled(MigCanonicalCatalog.CALIBER_556X45, 30, MigCanonicalCatalog.AMMO_556_M855, 19);
        AttachmentsData att = AttachmentsData.EMPTY.withSlot(AttachmentSlot.OPTIC, MigCanonicalCatalog.OPTIC_LPVO_1_8X24);
        adapter.writeOpticState(m4, zero);
        adapter.writeMagazineState(m4, mag);
        adapter.writeAttachments(m4, att);
        adapter.writeWeaponState(m4, new WeaponStateData(
                WeaponFsmState.READY, FireMode.SEMI, MigCanonicalCatalog.AMMO_556_M855,
                3_700, 4_200, 1_800, false, 0, 0, FaultType.NONE
        ));
        adapter.writeServiceParts(m4, ServicePartsData.EMPTY
                .withPart(ServicePartSlot.BARREL, new InstalledServicePart(ResourceLocation.fromNamespaceAndPath("mig", "barrel_rifle_std"), 4_200, 5, 1))
                .withPart(ServicePartSlot.BOLT_CARRIER, new InstalledServicePart(ResourceLocation.fromNamespaceAndPath("mig", "bolt_carrier_group"), 3_000, 6, 0))
                .withPart(ServicePartSlot.TRIGGER_GROUP, new InstalledServicePart(ResourceLocation.fromNamespaceAndPath("mig", "trigger_assembly"), 2_000, 5, 0))
                .withPart(ServicePartSlot.RECOIL_SPRING, new InstalledServicePart(ResourceLocation.fromNamespaceAndPath("mig", "recoil_spring_std"), 2_500, 4, 0)));

        c.setItem(GunsmithBenchCore.SLOT_WEAPON, m4);
        for (var swap : List.of(
                new String[]{"mig:barrel_rifle_match", "mig:barrel_rifle_std", "4200"},
                new String[]{"mig:bolt_carrier_match", "mig:bolt_carrier_group", "3000"},
                new String[]{"mig:trigger_match", "mig:trigger_assembly", "2000"},
                new String[]{"mig:recoil_spring_heavy", "mig:recoil_spring_std", "2500"}
        )) {
            c.setItem(GunsmithBenchCore.SLOT_OUTPUT, ItemStack.EMPTY);
            ItemStack newPart = env.stack(swap[0], 1);
            adapter.writeWorkmanship(newPart, 8);
            adapter.writeHeatTreatment(newPart, 2);
            c.setItem(GunsmithBenchCore.SLOT_PART, newPart);
            assertTrue(bench.swapServicePart(c).success(), "Swap failed for " + swap[0]);
            ItemStack oldOut = c.getItem(GunsmithBenchCore.SLOT_OUTPUT);
            assertEquals(ResourceLocation.parse(swap[1]), env.itemToId.get(oldOut.getItem()));
            assertEquals(Integer.parseInt(swap[2]), adapter.readPartWear(oldOut));
        }

        // Receiver workmanship/HT, attachments, optic zero, and magazine all preserved!
        assertEquals(7, adapter.readWorkmanship(m4));
        assertEquals(2, adapter.readHeatTreatment(m4));
        assertEquals(att, adapter.readAttachments(m4));
        assertEquals(zero, adapter.readOpticState(m4));
        assertEquals(mag, adapter.readMagazineState(m4));

        // 4. repairAndClean also restores ServicePartsData wear
        adapter.writeServiceParts(m4, adapter.readServiceParts(m4).withWear(ServicePartSlot.BOLT_CARRIER, 4_000));
        c.setItem(GunsmithBenchCore.SLOT_PART, env.stack("mi:alloy_steel_plate", 1));
        assertTrue(bench.repairAndClean(c).success());
        assertEquals(1_500, adapter.readServiceParts(m4).wearBp(ServicePartSlot.BOLT_CARRIER));

        // 5. All 64 firearm recipes are unique and non-duplicate (zero subset shadowing)
        Set<Map<ResourceLocation, Integer>> seenRecipes = new java.util.HashSet<>();
        for (var entry : GunsmithBenchCore.WEAPON_RECIPES.entrySet()) {
            Map<ResourceLocation, Integer> reqMap = new java.util.HashMap<>();
            for (var r : entry.getValue().inputs()) {
                reqMap.put(r.itemId(), r.count());
            }
            assertTrue(seenRecipes.add(reqMap), "Duplicate weapon recipe detected for " + entry.getKey());
        }
        assertEquals(64, seenRecipes.size());

        // 6a. Mounting a drum onto an M4A1 with NO mounted magazine MUST NOT conjure a free mag!
        c.clearContent();
        ItemStack m4NoMag = env.stack("mig:weapon_m4a1", 1);
        MagazineStateData orig30 = MagazineOps.createFilled(MigCanonicalCatalog.CALIBER_556X45, 30, MigCanonicalCatalog.AMMO_556_M855, 12);
        adapter.writeMagazineState(m4NoMag, orig30);
        ItemStack drum60NoMag = env.stack("mig:mag_556_60_drum", 1);
        c.setItem(GunsmithBenchCore.SLOT_WEAPON, m4NoMag);
        c.setItem(GunsmithBenchCore.SLOT_PART, drum60NoMag);
        assertTrue(bench.mountAttachment(c).success());
        assertTrue(c.getItem(GunsmithBenchCore.SLOT_OUTPUT).isEmpty(),
                "Mounting drum with ATTACHMENTS.MAGAZINE == null must NEVER conjure a free magazine");

        // 6b. Mounting a loaded 60-round drum onto M4A1 with real mounted 30-rd mag displaces it & preserves all rounds
        c.clearContent();
        ItemStack m4Drum = env.stack("mig:weapon_m4a1", 1);
        adapter.writeAttachments(m4Drum, AttachmentsData.EMPTY.withSlot(AttachmentSlot.MAGAZINE, MigCanonicalCatalog.PART_MAG_M4A1_30));
        adapter.writeMagazineState(m4Drum, orig30);
        ItemStack drum60 = env.stack("mig:mag_556_60_drum", 1);
        MagazineStateData loaded45 = MagazineOps.createFilled(MigCanonicalCatalog.CALIBER_556X45, 60, MigCanonicalCatalog.AMMO_556_M855A1, 45);
        adapter.writeMagazineState(drum60, loaded45);
        c.setItem(GunsmithBenchCore.SLOT_WEAPON, m4Drum);
        c.setItem(GunsmithBenchCore.SLOT_PART, drum60);
        assertTrue(bench.mountAttachment(c).success(), "Mounting loaded 60-round drum must succeed");
        assertEquals(loaded45, adapter.readMagazineState(m4Drum), "Weapon must adopt drum's capacity & 45 rounds");
        ItemStack returned30 = c.getItem(GunsmithBenchCore.SLOT_OUTPUT);
        assertEquals(MigCanonicalCatalog.PART_MAG_M4A1_30, env.itemToId.get(returned30.getItem()));
        assertEquals(orig30, adapter.readMagazineState(returned30), "Displaced mounted mag must keep its 12 rounds");

        c.setItem(GunsmithBenchCore.SLOT_OUTPUT, ItemStack.EMPTY);
        assertTrue(bench.unmountAttachment(c, AttachmentSlot.MAGAZINE).success(), "Unmounting drum must succeed");
        ItemStack returnedDrum = c.getItem(GunsmithBenchCore.SLOT_OUTPUT);
        assertEquals(ResourceLocation.fromNamespaceAndPath("mig", "mag_556_60_drum"), env.itemToId.get(returnedDrum.getItem()));
        assertEquals(loaded45, adapter.readMagazineState(returnedDrum), "Unmounted drum must preserve all 45 rounds");
        assertTrue(adapter.readMagazineState(m4Drum).isEmpty(), "Weapon mag must be empty after unmounting drum");

        // 7. Hot replacement barrel retains incoming temperature & invalid service parts are rejected
        c.clearContent();
        ItemStack hotBarrel = env.stack("mig:barrel_rifle_match", 1);
        adapter.writeTemperature(hotBarrel, 4_550);
        c.setItem(GunsmithBenchCore.SLOT_WEAPON, m4Drum);
        c.setItem(GunsmithBenchCore.SLOT_PART, hotBarrel);
        assertTrue(bench.swapServicePart(c).success());
        assertEquals(4_550, adapter.readWeaponState(m4Drum).barrelTemp01K(),
                "Swapping in a hot barrel must transfer its temperature to the weapon");

        c.clearContent();
        c.setItem(GunsmithBenchCore.SLOT_WEAPON, env.stack("mig:weapon_m357_service", 1));
        c.setItem(GunsmithBenchCore.SLOT_PART, env.stack("mig:recoil_spring_light", 1));
        assertFalse(bench.swapServicePart(c).success(), "Revolver must reject recoil spring");
        c.setItem(GunsmithBenchCore.SLOT_WEAPON, env.stack("mig:weapon_m24", 1));
        assertFalse(bench.swapServicePart(c).success(), "Bolt-action rifle must reject recoil spring");
    }

    // ---- 8. MunitionsSafetyCondition ----

    @Test
    void munitionsSafetyConditionRequiresSealedAndMax35C() {
        MunitionsSafetyCondition cond = new MunitionsSafetyCondition();
        assertEquals(ResourceLocation.fromNamespaceAndPath("mig", "munitions_safety"), cond.id());

        ItemStack propellant = env.stack("mig:smokeless_propellant", 1);
        ItemStack liveAmmo = env.stack("mig:ammo_762x51_m80", 1);
        ItemStack nonHazardous = env.stack("mig:barrel_rifle_std", 1);

        assertTrue(cond.appliesTo(propellant));
        assertTrue(cond.appliesTo(liveAmmo));
        assertFalse(cond.appliesTo(nonHazardous));
        assertFalse(cond.appliesTo(ItemStack.EMPTY));

        StorageEnvironment sealedOk = new StorageEnvironment(3082, 0.3, Set.of(MunitionsSafetyCondition.TRAIT_SEALED));
        StorageEnvironment sealedHot = new StorageEnvironment(3083, 0.3, Set.of(MunitionsSafetyCondition.TRAIT_SEALED));
        StorageEnvironment unsealedCool = new StorageEnvironment(2932, 0.3, Set.of());

        assertTrue(cond.test(sealedOk, propellant));
        assertTrue(cond.test(sealedOk, liveAmmo));
        assertFalse(cond.test(sealedHot, propellant), "> 35.0 C (3082) must fail");
        assertFalse(cond.test(unsealedCool, liveAmmo), "Unsealed warehouse must fail");
    }

    // ---- 9. Gate 2 Repair Regression Tests ----

    @Test
    void nitrationOverheatPlcResetClearsFaultOnTickWhenStopped() {
        NitrationReactorLogic reactor = new NitrationReactorLogic(env.portAccess);
        reactor.setRequireDossiers(false);
        FakeStructureContext ctx = env.createContext("nitration_reactor", 0, CapabilitySet.EMPTY);

        BlockPos inItemPos = new BlockPos(0, 0, 1);
        BlockPos outItemPos = new BlockPos(0, 0, 2);
        BlockPos inFluidAmmonia = new BlockPos(1, 0, 1);
        BlockPos inFluidAcid = new BlockPos(1, 0, 3);
        BlockPos energyPos = new BlockPos(2, 0, 1);

        SimpleContainer inItems = new SimpleContainer(9);
        SimpleContainer outItems = new SimpleContainer(9);
        inItems.setItem(0, env.stack("minecraft:paper", 16));
        inItems.setItem(1, env.stack("mi:catalyst_bed", 1));

        ctx.addPort(inItemPos, PortType.ITEM, PortRole.INPUT);
        ctx.addPort(outItemPos, PortType.ITEM, PortRole.OUTPUT);
        ctx.addPort(inFluidAmmonia, PortType.FLUID, PortRole.INPUT);
        ctx.addPort(inFluidAcid, PortType.FLUID, PortRole.INPUT);
        ctx.addPort(energyPos, PortType.ENERGY, PortRole.CONSUME);

        env.itemContainers.put(inItemPos, inItems);
        env.itemContainers.put(outItemPos, outItems);
        env.addFluidInput(inFluidAmmonia, "mi:ammonia", 1_000L);
        env.addFluidInput(inFluidAcid, "mi:sulfuric_acid", 1_000L);
        env.energyBuffers.put(energyPos, 200_000L);

        reactor.writeControl("COOLING_VALVE_BP", 0);
        reactor.setTemperature01K(3_275);
        for (int t = 0; t < 5; t++) {
            reactor.tick(ctx, 1);
        }
        assertTrue(reactor.isReliefActive());
        assertEquals(MachineStatus.FAULT, ctx.status());
        assertEquals(ReasonCode.OVERHEAT, ctx.reason());

        // Cool below 45 C and issue PLC RESET (clearRelief(null)) -> tickWhenStopped must un-stick FAULT
        reactor.setTemperature01K(MigConstants.AMBIENT_TEMP_01K);
        assertTrue(reactor.writeControl("RESET", 1.0));
        assertFalse(reactor.isReliefActive());

        reactor.tickWhenStopped(ctx, 1);
        assertEquals(MachineStatus.IDLE, ctx.status());
        assertEquals(ReasonCode.NONE, ctx.reason());

        reactor.writeControl("COOLING_VALVE_BP", 5_000);
        reactor.tick(ctx, 1);
        assertEquals(MachineStatus.RUNNING, ctx.status());
    }

    @Test
    void requireDossiersTrueEnforcesTechnicalDossierWithResearchTopic() {
        ComponentStorageAdapter adapter = ComponentStorageAdapter.forTesting(env.itemResolver);

        // 9a. NitrationReactorLogic with requireDossiers = true
        NitrationReactorLogic reactor = new NitrationReactorLogic(env.portAccess);
        FakeStructureContext nitCtx = env.createContext("nitration_reactor", 0, CapabilitySet.EMPTY);
        BlockPos nIn = new BlockPos(0, 1, 0);
        BlockPos nOut = new BlockPos(0, 1, 1);
        BlockPos nFluid = new BlockPos(0, 1, 2);
        BlockPos nWater = new BlockPos(0, 1, 4);
        BlockPos nSteamOut = new BlockPos(0, 1, 5);
        BlockPos nEnergy = new BlockPos(0, 1, 3);
        SimpleContainer nInC = new SimpleContainer(9);
        SimpleContainer nOutC = new SimpleContainer(9);
        nInC.setItem(0, env.stack("mig:nitrocellulose", 8));
        nitCtx.addPort(nIn, PortType.ITEM, PortRole.INPUT);
        nitCtx.addPort(nOut, PortType.ITEM, PortRole.OUTPUT);
        nitCtx.addPort(nFluid, PortType.FLUID, PortRole.INPUT);
        nitCtx.addPort(nWater, PortType.FLUID, PortRole.INPUT);
        nitCtx.addPort(nSteamOut, PortType.FLUID, PortRole.OUTPUT);
        nitCtx.addPort(nEnergy, PortType.ENERGY, PortRole.CONSUME);
        env.itemContainers.put(nIn, nInC);
        env.itemContainers.put(nOut, nOutC);
        env.addFluidInput(nFluid, "mi:caustic_soda", 500L);
        env.addFluidInput(nWater, "minecraft:water", 5_000L);
        env.energyBuffers.put(nEnergy, 500_000L);

        reactor.tick(nitCtx, 1);
        assertEquals(MachineStatus.IDLE, nitCtx.status(), "Dossier-gated nitration must not start without dossier");

        ItemStack wrongDossier = env.stack("mi:technical_dossier", 1);
        adapter.writeResearchTopic(wrongDossier, RiflingMachineLogic.DOSSIER_MATCH_RIFLING);
        nInC.setItem(2, wrongDossier);
        reactor.tick(nitCtx, 1);
        assertEquals(MachineStatus.IDLE, nitCtx.status(), "Wrong research_topic must not unlock smokeless_nitration");

        ItemStack nitDossier = env.stack("mi:technical_dossier", 1);
        adapter.writeResearchTopic(nitDossier, NitrationReactorLogic.DOSSIER_SMOKELESS);
        nInC.setItem(2, nitDossier);
        for (int t = 0; t < 140; t++) {
            reactor.tick(nitCtx, 1);
        }
        assertEquals(8, env.countItem(nOutC, "mig:smokeless_propellant"));
        assertEquals(1, nInC.getItem(2).getCount(), "Dossier must remain unconsumed");

        // 9b. RiflingMachineLogic with requireDossiers = true
        RiflingMachineLogic rifling = new RiflingMachineLogic(env.portAccess);
        CapabilitySet milling2 = CapabilitySet.builder().add(RiflingMachineLogic.CAP_MILLING, 2L).build();
        FakeStructureContext rifCtx = env.createContext("rifling_machine", 0, milling2);
        BlockPos rIn1 = new BlockPos(1, 1, 0);
        BlockPos rIn2 = new BlockPos(1, 1, 1);
        BlockPos rOut1 = new BlockPos(1, 1, 2);
        BlockPos rOut2 = new BlockPos(1, 1, 3);
        BlockPos rFluid = new BlockPos(1, 1, 4);
        BlockPos rEnergy = new BlockPos(1, 1, 5);
        BlockPos rMaint = new BlockPos(1, 1, 6);
        SimpleContainer rInC1 = new SimpleContainer(6);
        SimpleContainer rInC2 = new SimpleContainer(6);
        SimpleContainer rOutC1 = new SimpleContainer(4);
        SimpleContainer rOutC2 = new SimpleContainer(4);
        addRiflingPorts(rifCtx, rIn1, rIn2, rOut1, rOut2, rFluid, rEnergy, rMaint);
        env.itemContainers.put(rIn1, rInC1);
        env.itemContainers.put(rIn2, rInC2);
        env.itemContainers.put(rOut1, rOutC1);
        env.itemContainers.put(rOut2, rOutC2);
        env.addFluidInput(rFluid, "mi:cutting_fluid", 200L);
        env.energyBuffers.put(rEnergy, 500_000L);

        rInC1.setItem(0, env.stack("mig:barrel_blank_rifle", 1));
        rInC1.setItem(1, env.stack("mi:alloy_steel_rod", 2));
        rifling.tick(rifCtx, 1);
        assertEquals(MachineStatus.IDLE, rifCtx.status(), "Match barrel must not start without match_rifling dossier");

        ItemStack rifDossier = env.stack("mi:technical_dossier", 1);
        adapter.writeResearchTopic(rifDossier, RiflingMachineLogic.DOSSIER_MATCH_RIFLING);
        rInC2.setItem(0, rifDossier);
        for (int t = 0; t < 240; t++) {
            rifling.tick(rifCtx, 1);
        }
        assertEquals(1, env.countItem(rOutC1, "mig:barrel_rifle_match") + env.countItem(rOutC2, "mig:barrel_rifle_match"));
        assertEquals(1, rInC2.getItem(0).getCount());

        // 9c. AmmoAssemblyLineLogic with requireDossiers = true
        AmmoAssemblyLineLogic line = new AmmoAssemblyLineLogic(env.portAccess);
        FakeStructureContext lineCtx = env.createContext("ammo_assembly_line", 1, CapabilitySet.EMPTY);
        BlockPos aIn = new BlockPos(2, 1, 0);
        BlockPos aOut = new BlockPos(2, 1, 1);
        BlockPos aEnergy = new BlockPos(2, 1, 2);
        SimpleContainer aInC = new SimpleContainer(9);
        SimpleContainer aOutC = new SimpleContainer(9);
        lineCtx.addPort(aIn, PortType.ITEM, PortRole.INPUT);
        lineCtx.addPort(aOut, PortType.ITEM, PortRole.OUTPUT);
        lineCtx.addPort(aEnergy, PortType.ENERGY, PortRole.CONSUME);
        env.itemContainers.put(aIn, aInC);
        env.itemContainers.put(aOut, aOutC);
        env.energyBuffers.put(aEnergy, 500_000L);

        aInC.setItem(0, env.stack("mig:casing_556x45", 6));
        aInC.setItem(1, env.stack("mig:proj_fmj_jacketed", 6));
        aInC.setItem(2, env.stack("mig:progressive_propellant", 2));
        aInC.setItem(3, env.stack("mig:primer_boxer", 6));
        line.tick(lineCtx, 10);
        assertEquals(MachineStatus.IDLE, lineCtx.status(), "Mk262 must require match_rifling dossier");

        ItemStack mkDossier = env.stack("mi:technical_dossier", 1);
        adapter.writeResearchTopic(mkDossier, AmmoAssemblyLineLogic.DOSSIER_MATCH_RIFLING);
        aInC.setItem(4, mkDossier);
        for (int i = 0; i < 8; i++) {
            line.tick(lineCtx, 10);
        }
        assertEquals(6, env.countItem(aOutC, "mig:ammo_556_mk262"));
        assertEquals(1, aInC.getItem(4).getCount());
    }

    @Test
    void magLoaderRejectsStackedMagazinesWithoutDuplication() {
        ComponentStorageAdapter adapter = ComponentStorageAdapter.forTesting(env.itemResolver);
        MagLoaderCore loader = new MagLoaderCore(adapter, 2);
        SimpleContainer container = new SimpleContainer(MagLoaderCore.CONTAINER_SIZE);

        ItemStack stacked16 = env.stack("mig:mag_m107_10", 16);
        container.setItem(MagLoaderCore.SLOT_MAG_IN, stacked16);
        container.setItem(MagLoaderCore.SLOT_AMMO_IN, env.stack("mig:ammo_127_m33", 10));

        assertNotNull(loader.resolveOrInitializeMagazineState(stacked16));
        assertNull(adapter.readMagazineState(stacked16), "Must never mutate magazine_state on count > 1 stack");

        for (int i = 0; i < 40; i++) {
            assertEquals(MagLoaderCore.StepStatus.IDLE, loader.tick(container));
        }

        assertEquals(16, container.getItem(MagLoaderCore.SLOT_MAG_IN).getCount());
        assertEquals(10, container.getItem(MagLoaderCore.SLOT_AMMO_IN).getCount());
        assertTrue(container.getItem(MagLoaderCore.SLOT_MAG_OUT).isEmpty());
        assertNull(adapter.readMagazineState(container.getItem(MagLoaderCore.SLOT_MAG_IN)));
        assertEquals(0, loader.totalRoundsLoaded());

        loader.restoreCounters(-3, -10);
        assertEquals(0, loader.progressTicks());
        assertEquals(0, loader.totalRoundsLoaded());
        loader.restoreCounters(1, 42);
        assertEquals(1, loader.progressTicks());
        assertEquals(42, loader.totalRoundsLoaded());
    }

    @Test
    void riflingMatchBarrelsRequireMillingLevel2AndMaintenanceCountsSparesProperly() {
        RiflingMachineLogic rifling = new RiflingMachineLogic(env.portAccess);
        rifling.setRequireDossiers(false);

        BlockPos in1 = new BlockPos(3, 0, 1);
        BlockPos in2 = new BlockPos(3, 0, 2);
        BlockPos out1 = new BlockPos(4, 0, 1);
        BlockPos out2 = new BlockPos(4, 0, 2);
        BlockPos fluidIn = new BlockPos(5, 0, 1);
        BlockPos energyIn = new BlockPos(5, 0, 2);
        BlockPos maintPos = new BlockPos(6, 0, 1);

        SimpleContainer inC1 = new SimpleContainer(4);
        SimpleContainer inC2 = new SimpleContainer(4);
        SimpleContainer outC1 = new SimpleContainer(4);
        SimpleContainer outC2 = new SimpleContainer(4);
        SimpleContainer maintC = new SimpleContainer(6);

        env.itemContainers.put(in1, inC1);
        env.itemContainers.put(in2, inC2);
        env.itemContainers.put(out1, outC1);
        env.itemContainers.put(out2, outC2);
        env.maintContainers.put(maintPos, maintC);
        env.addFluidInput(fluidIn, "mi:cutting_fluid", 500L);
        env.energyBuffers.put(energyIn, 500_000L);

        CapabilitySet milling0 = CapabilitySet.EMPTY;
        CapabilitySet milling1 = CapabilitySet.builder().add(RiflingMachineLogic.CAP_MILLING, 1L).build();
        CapabilitySet milling2 = CapabilitySet.builder().add(RiflingMachineLogic.CAP_MILLING, 2L).build();
        FakeStructureContext lvl0Ctx = env.createContext("rifling_machine", 0, milling0);
        FakeStructureContext lvl1Ctx = env.createContext("rifling_machine", 0, milling1);
        FakeStructureContext lvl2Ctx = env.createContext("rifling_machine", 0, milling2);
        addRiflingPorts(lvl0Ctx, in1, in2, out1, out2, fluidIn, energyIn, maintPos);
        addRiflingPorts(lvl1Ctx, in1, in2, out1, out2, fluidIn, energyIn, maintPos);
        addRiflingPorts(lvl2Ctx, in1, in2, out1, out2, fluidIn, energyIn, maintPos);

        // R3 barrel_pistol_match requires >= 1 (blocks at 0, succeeds at 1, 2x faster at 2)
        inC1.setItem(0, env.stack("mig:barrel_blank_pistol", 1));
        inC1.setItem(1, env.stack("mi:alloy_steel_rod", 1));
        rifling.tick(lvl0Ctx, 1);
        assertEquals(MachineStatus.BLOCKED, lvl0Ctx.status());
        assertEquals(ReasonCode.MISSING_MODULE, lvl0Ctx.reason());

        for (int t = 0; t < 200; t++) {
            rifling.tick(lvl1Ctx, 1);
        }
        assertEquals(1, env.countItem(outC1, "mig:barrel_pistol_match") + env.countItem(outC2, "mig:barrel_pistol_match"));

        // R3 barrel_rifle_match requires >= 1 (blocks at 0, runs 2x faster in 120 ticks at level 2)
        inC1.clearContent();
        inC1.setItem(0, env.stack("mig:barrel_blank_rifle", 1));
        inC1.setItem(1, env.stack("mi:alloy_steel_rod", 2));
        rifling.tick(lvl0Ctx, 1);
        assertEquals(MachineStatus.BLOCKED, lvl0Ctx.status());
        assertEquals(ReasonCode.MISSING_MODULE, lvl0Ctx.reason());

        for (int t = 0; t < 120; t++) {
            rifling.tick(lvl2Ctx, 1);
        }
        assertEquals(1, env.countItem(outC1, "mig:barrel_rifle_match") + env.countItem(outC2, "mig:barrel_rifle_match"));

        // R4 barrel_heavy_match strictly requires milling level 2 (blocks at level 1, succeeds at level 2)
        inC1.clearContent();
        inC1.setItem(0, env.stack("mig:barrel_blank_heavy", 1));
        rifling.tick(lvl1Ctx, 1);
        assertEquals(MachineStatus.BLOCKED, lvl1Ctx.status());
        assertEquals(ReasonCode.MISSING_MODULE, lvl1Ctx.reason());
        for (int t = 0; t < 300; t++) {
            rifling.tick(lvl2Ctx, 1);
        }
        assertEquals(1, env.countItem(outC1, "mig:barrel_heavy_match") + env.countItem(outC2, "mig:barrel_heavy_match"));

        // spareCount across all 3 facilities + no scrap when steel_nugget absent
        assertEquals(0, rifling.spareCount(lvl2Ctx, RiflingMachineLogic.PART_RIFLING_BROACH));
        maintC.setItem(0, env.stack("mig:rifling_broach", 2));
        maintC.setItem(1, env.stack("mig:rifling_broach", 1));
        maintC.setItem(4, env.stack("mig:rifling_broach", 5)); // scrap slots ignored by spareCount
        assertEquals(3, rifling.spareCount(lvl2Ctx, RiflingMachineLogic.PART_RIFLING_BROACH));

        maintC.clearContent();
        maintC.setItem(0, env.stack("mig:rifling_broach", 1));
        env.missingItems.add(RiflingMachineLogic.STEEL_NUGGET_ID);
        assertEquals(MaintenanceTarget.STATUS_SWAPPING,
                rifling.requestMaintenance(lvl2Ctx, RiflingMachineLogic.PART_RIFLING_BROACH, null));
        assertTrue(maintC.getItem(4).isEmpty());
        assertTrue(maintC.getItem(5).isEmpty());

        NitrationReactorLogic nitration = new NitrationReactorLogic(env.portAccess);
        FakeStructureContext nitMaintCtx = env.createContext("nitration_reactor", 0, CapabilitySet.EMPTY);
        nitMaintCtx.addPort(maintPos, PortType.MAINTENANCE, PortRole.NONE);
        assertEquals(0, nitration.spareCount(nitMaintCtx, NitrationReactorLogic.PART_REACTOR_SEAL));
        maintC.setItem(0, env.stack("mi:synthetic_rubber", 4));
        assertEquals(4, nitration.spareCount(nitMaintCtx, NitrationReactorLogic.PART_REACTOR_SEAL));

        AmmoAssemblyLineLogic ammoLine = new AmmoAssemblyLineLogic(env.portAccess);
        FakeStructureContext ammoMaintCtx = env.createContext("ammo_assembly_line", 1, CapabilitySet.EMPTY);
        ammoMaintCtx.addPort(maintPos, PortType.MAINTENANCE, PortRole.NONE);
        assertEquals(0, ammoLine.spareCount(ammoMaintCtx, AmmoAssemblyLineLogic.PART_ASSEMBLY_DIE));
        maintC.setItem(2, env.stack("mi:carbide_tool", 2));
        maintC.setItem(3, env.stack("mi:hss_tool", 3));
        assertEquals(5, ammoLine.spareCount(ammoMaintCtx, AmmoAssemblyLineLogic.PART_ASSEMBLY_DIE));
    }

    @Test
    void gunsmithBenchAuthorsSevenItemDossierAndInstallsNijArmorPlates() {
        ComponentStorageAdapter adapter = ComponentStorageAdapter.forTesting(env.itemResolver);
        GunsmithBenchCore bench = new GunsmithBenchCore(adapter);
        SimpleContainer c = new SimpleContainer(GunsmithBenchCore.CONTAINER_SIZE);

        // 7-item composite_armor_optics dossier authoring across slots 0..6 -> output slot 8
        c.setItem(0, env.stack("minecraft:paper", 8));
        c.setItem(1, env.stack("minecraft:ink_sac", 1));
        c.setItem(2, env.stack("mi:titanium_sponge", 2));
        c.setItem(3, env.stack("mi:tungsten_carbide_dust", 2));
        c.setItem(4, env.stack("mi:polyethylene", 4));
        c.setItem(5, env.stack("mi:quartz_lens", 2));
        c.setItem(6, env.stack("mi:advanced_control_board", 1));

        ResourceLocation armorTopic = ResourceLocation.fromNamespaceAndPath(MigConstants.MOD_ID, "composite_armor_optics");
        assertTrue(bench.authorDossier(c, armorTopic).success());
        ItemStack authored = c.getItem(GunsmithBenchCore.SLOT_OUTPUT);
        assertEquals(armorTopic, adapter.readResearchTopic(authored));
        for (int slot = 0; slot < 7; slot++) {
            assertTrue(c.getItem(slot).isEmpty());
        }

        // 6-item match_rifling dossier authoring
        c.clearContent();
        c.setItem(0, env.stack("minecraft:paper", 8));
        c.setItem(1, env.stack("minecraft:ink_sac", 1));
        c.setItem(2, env.stack("mi:carbide_tool", 1));
        c.setItem(3, env.stack("mi:silicon_wafer", 1));
        c.setItem(4, env.stack("mi:advanced_control_board", 1));
        c.setItem(5, env.stack("mig:barrel_rifle_std", 1));
        assertTrue(bench.authorDossier(c, RiflingMachineLogic.DOSSIER_MATCH_RIFLING).success());
        assertEquals(RiflingMachineLogic.DOSSIER_MATCH_RIFLING, adapter.readResearchTopic(c.getItem(GunsmithBenchCore.SLOT_OUTPUT)));

        // Install NIJ IV plate onto a Netherite chestplate
        c.clearContent();
        ItemStack chest = new ItemStack(Items.NETHERITE_CHESTPLATE);
        ItemStack plate4 = env.stack("mig:plate_nij_iv", 1);
        c.setItem(GunsmithBenchCore.SLOT_WEAPON, chest);
        c.setItem(GunsmithBenchCore.SLOT_PART, plate4);

        assertTrue(bench.installArmorPlate(c).success());
        assertTrue(c.getItem(GunsmithBenchCore.SLOT_PART).isEmpty());
        ArmorPlateData installed = adapter.readArmorPlate(chest);
        assertNotNull(installed);
        assertEquals(MigCanonicalCatalog.PLATE_NIJ_IV, installed.plateId());
        assertEquals(MigConstants.BP_ONE, installed.integrityBp());

        // Swap in a damaged NIJ III plate via mountAttachment delegation -> previous NIJ IV returned to SLOT_OUTPUT
        ItemStack plate3 = env.stack("mig:plate_nij_iii", 1);
        adapter.writeArmorPlate(plate3, new ArmorPlateData(MigCanonicalCatalog.PLATE_NIJ_III, 6_000));
        c.setItem(GunsmithBenchCore.SLOT_PART, plate3);
        assertTrue(bench.mountAttachment(c).success());

        ArmorPlateData swapped = adapter.readArmorPlate(chest);
        assertNotNull(swapped);
        assertEquals(MigCanonicalCatalog.PLATE_NIJ_III, swapped.plateId());
        assertEquals(6_000, swapped.integrityBp());

        ItemStack returnedPlate = c.getItem(GunsmithBenchCore.SLOT_OUTPUT);
        ArmorPlateData returnedData = adapter.readArmorPlate(returnedPlate);
        assertNotNull(returnedData);
        assertEquals(MigCanonicalCatalog.PLATE_NIJ_IV, returnedData.plateId());
        assertEquals(MigConstants.BP_ONE, returnedData.integrityBp());

        // Remove plate into output
        c.setItem(GunsmithBenchCore.SLOT_OUTPUT, ItemStack.EMPTY);
        assertTrue(bench.removeArmorPlate(c).success());
        assertNull(adapter.readArmorPlate(chest));
        ArmorPlateData removedData = adapter.readArmorPlate(c.getItem(GunsmithBenchCore.SLOT_OUTPUT));
        assertNotNull(removedData);
        assertEquals(MigCanonicalCatalog.PLATE_NIJ_III, removedData.plateId());
    }

    @Test
    void ballisticChronographPersistsSampleBufferAcrossSaveAndLoad() {
        BallisticChronographCore chrono = new BallisticChronographCore();
        AmmoSpec m80 = MigCanonicalCatalog.requireAmmo(MigCanonicalCatalog.AMMO_762X51_M80);
        chrono.recordShot(m80, 800_000);
        chrono.recordShot(m80, 820_000);
        chrono.recordShot(m80, 840_000);

        int expectedSd = chrono.sdMs();
        assertTrue(expectedSd > 0);
        assertEquals(3, chrono.sampleCount());

        CompoundTag tag = new CompoundTag();
        chrono.save(tag);

        BallisticChronographCore reloaded = new BallisticChronographCore();
        reloaded.load(tag);
        assertEquals(3, reloaded.sampleCount());
        assertEquals(expectedSd, reloaded.sdMs());
        assertEquals(840_000, reloaded.velocityMmS());

        BallisticChronographCore.Measurement next = reloaded.recordShot(m80, 860_000);
        assertEquals(4, next.sampleCount());
        assertEquals(22, next.sdMs());
    }

    private static Map<String, Object> captureDataPoints(IRwsPlcEndpoint ep) {
        Map<String, Object> out = new LinkedHashMap<>();
        ep.writeDataPoints(new DataPointSink() {
            @Override public void put(String name, long value) { out.put(name, value); }
            @Override public void put(String name, double value) { out.put(name, value); }
            @Override public void put(String name, boolean value) { out.put(name, value); }
            @Override public void put(String name, String value) { out.put(name, value); }
        });
        return out;
    }

    // ---- Test doubles ----

    private static final class FakeStructureContext implements StructureContext {
        private final ResourceLocation structureId;
        private final int segmentCount;
        private final CapabilitySet capabilities;
        private final List<PortInfo> ports = new ArrayList<>();
        private MachineStatus status = MachineStatus.IDLE;
        private ReasonCode reason = ReasonCode.NONE;
        private boolean active;

        FakeStructureContext(ResourceLocation structureId, int segmentCount, CapabilitySet capabilities) {
            this.structureId = structureId;
            this.segmentCount = segmentCount;
            this.capabilities = capabilities;
        }

        void addPort(BlockPos pos, PortType type, PortRole role) {
            ports.add(new PortInfo(pos, type, role));
        }

        @Override public ServerLevel level() { return null; }
        @Override public BlockPos controllerPos() { return BlockPos.ZERO; }
        @Override public ResourceLocation structureId() { return structureId; }
        @Override public int segmentCount() { return segmentCount; }
        @Override public CapabilitySet capabilities() { return capabilities; }
        @Override public CompoundTag parameters() { return new CompoundTag(); }
        @Override public List<PortInfo> ports() { return ports; }
        @Override public List<PortInfo> ports(PortType type, PortRole role) {
            return ports.stream().filter(p -> p.type().equals(type) && p.role() == role).toList();
        }
        @Override public long gameTime() { return 0L; }
        @Override public MachineStatus status() { return status; }
        @Override public ReasonCode reason() { return reason; }
        @Override public void running() { status = MachineStatus.RUNNING; reason = ReasonCode.NONE; }
        @Override public void idle() { status = MachineStatus.IDLE; reason = ReasonCode.NONE; }
        @Override public void blocked(ReasonCode reason) { status = MachineStatus.BLOCKED; this.reason = reason; }
        @Override public void fault(ReasonCode reason) { status = MachineStatus.FAULT; this.reason = reason; }
        @Override public void clearFault() { status = MachineStatus.IDLE; reason = ReasonCode.NONE; }
        @Override public void setActive(boolean active) { this.active = active; }
        @Override public void markDirty() {}
    }

    private static final class TestEnvironment {
        private static final Item[] ITEM_POOL = {
                Items.IRON_INGOT, Items.GOLD_INGOT, Items.COPPER_INGOT, Items.DIAMOND, Items.EMERALD,
                Items.COAL, Items.CHARCOAL, Items.REDSTONE, Items.LAPIS_LAZULI, Items.QUARTZ,
                Items.AMETHYST_SHARD, Items.NETHERITE_INGOT, Items.STICK, Items.FLINT, Items.FEATHER,
                Items.STRING, Items.BONE, Items.LEATHER, Items.RABBIT_HIDE, Items.SLIME_BALL,
                Items.CLAY_BALL, Items.BRICK, Items.NETHER_BRICK, Items.PRISMARINE_SHARD, Items.PRISMARINE_CRYSTALS,
                Items.TURTLE_SCUTE, Items.PHANTOM_MEMBRANE, Items.GHAST_TEAR, Items.MAGMA_CREAM, Items.FERMENTED_SPIDER_EYE,
                Items.SPIDER_EYE, Items.SUGAR, Items.GUNPOWDER, Items.GLOWSTONE_DUST, Items.BLAZE_ROD,
                Items.NETHER_WART, Items.CHORUS_FRUIT, Items.POPPED_CHORUS_FRUIT, Items.SHULKER_SHELL, Items.HEART_OF_THE_SEA,
                Items.NAUTILUS_SHELL, Items.ECHO_SHARD, Items.DISC_FRAGMENT_5, Items.BREEZE_ROD, Items.HEAVY_CORE,
                Items.TRIAL_KEY, Items.OMINOUS_TRIAL_KEY, Items.HONEYCOMB, Items.DRIED_KELP, Items.BAMBOO
        };
        private static final Fluid[] FLUID_POOL = {
                Fluids.WATER, Fluids.FLOWING_WATER, Fluids.LAVA, Fluids.FLOWING_LAVA
        };

        private int nextItemIdx;
        private final Map<Item, ResourceLocation> itemToId = new HashMap<>();
        private final Map<ResourceLocation, Item> idToItem = new HashMap<>();
        private final Map<Fluid, ResourceLocation> fluidToId = new HashMap<>();
        private final Map<ResourceLocation, Fluid> idToFluid = new HashMap<>();

        final Map<BlockPos, Container> itemContainers = new HashMap<>();
        final Map<BlockPos, Container> maintContainers = new HashMap<>();
        final Map<BlockPos, List<TemperedFluid>> fluidInputs = new HashMap<>();
        final Map<BlockPos, List<TemperedFluid>> fluidOutputs = new HashMap<>();
        final Map<BlockPos, Long> energyBuffers = new HashMap<>();
        final Map<Item, Integer> workmanshipMap = new HashMap<>();
        final Map<Item, Integer> heatTreatmentMap = new HashMap<>();
        final Set<ResourceLocation> missingItems = new java.util.HashSet<>();

        TestEnvironment() {
            registerItem("minecraft:paper", Items.PAPER);
            registerItem("minecraft:ink_sac", Items.INK_SAC);
            registerItem("minecraft:blaze_powder", Items.BLAZE_POWDER);
            registerItem("minecraft:comparator", Items.COMPARATOR);
            registerItem("minecraft:ender_pearl", Items.ENDER_PEARL);
            registerItem("minecraft:oak_planks", Items.OAK_PLANKS);

            fluidToId.put(Fluids.WATER, ResourceLocation.fromNamespaceAndPath("minecraft", "water"));
            idToFluid.put(ResourceLocation.fromNamespaceAndPath("minecraft", "water"), Fluids.WATER);
            fluidToId.put(Fluids.LAVA, ResourceLocation.fromNamespaceAndPath("mi", "low_pressure_steam"));
            idToFluid.put(ResourceLocation.fromNamespaceAndPath("mi", "low_pressure_steam"), Fluids.LAVA);
        }

        private void registerItem(String idStr, Item item) {
            ResourceLocation id = ResourceLocation.parse(idStr);
            itemToId.put(item, id);
            idToItem.put(id, item);
        }

        Item itemFor(String idStr) {
            ResourceLocation id = ResourceLocation.parse(idStr);
            return idToItem.computeIfAbsent(id, k -> {
                Item allocated = ITEM_POOL[nextItemIdx++];
                itemToId.put(allocated, k);
                return allocated;
            });
        }

        Fluid fluidFor(String idStr) {
            ResourceLocation id = ResourceLocation.parse(idStr);
            return idToFluid.computeIfAbsent(id, k -> {
                for (Fluid f : FLUID_POOL) {
                    if (!fluidToId.containsKey(f)) {
                        fluidToId.put(f, k);
                        return f;
                    }
                }
                return Fluids.WATER;
            });
        }

        ItemStack stack(String idStr, int count) {
            return new ItemStack(itemFor(idStr), count);
        }

        void addFluidInput(BlockPos pos, String fluidIdStr, long amountMb) {
            Fluid f = fluidFor(fluidIdStr);
            fluidInputs.computeIfAbsent(pos, k -> new ArrayList<>())
                    .add(new TemperedFluid(f, amountMb, MigConstants.AMBIENT_TEMP_01K));
        }

        long fluidAmount(BlockPos pos, String fluidIdStr) {
            ResourceLocation id = ResourceLocation.parse(fluidIdStr);
            long total = 0L;
            for (TemperedFluid tf : fluidInputs.getOrDefault(pos, List.of())) {
                if (id.equals(fluidToId.get(tf.fluid()))) {
                    total += tf.amount();
                }
            }
            return total;
        }

        int countItem(Container c, String idStr) {
            ResourceLocation id = ResourceLocation.parse(idStr);
            int total = 0;
            for (int i = 0; i < c.getContainerSize(); i++) {
                ItemStack s = c.getItem(i);
                if (!s.isEmpty() && id.equals(itemToId.get(s.getItem()))) {
                    total += s.getCount();
                }
            }
            return total;
        }

        FakeStructureContext createContext(String path, int segmentCount, CapabilitySet caps) {
            return new FakeStructureContext(ResourceLocation.fromNamespaceAndPath("mig", path), segmentCount, caps);
        }

        final MigRegistries registries = new MigRegistries() {
            @Override public Optional<Item> findItem(ResourceLocation id) {
                if (missingItems.contains(id)) {
                    return Optional.empty();
                }
                return Optional.of(idToItem.containsKey(id) ? idToItem.get(id) : itemFor(id.toString()));
            }
            @Override public Optional<Fluid> findFluid(ResourceLocation id) {
                return Optional.of(idToFluid.containsKey(id) ? idToFluid.get(id) : fluidFor(id.toString()));
            }
            @Override public @Nullable ResourceLocation itemId(Item item) {
                return itemToId.getOrDefault(item, MigRegistries.DEFAULT.itemId(item));
            }
            @Override public @Nullable ResourceLocation fluidId(Fluid fluid) {
                return fluidToId.getOrDefault(fluid, MigRegistries.DEFAULT.fluidId(fluid));
            }
        };

        final ComponentStorageAdapter.ItemResolver itemResolver = new ComponentStorageAdapter.ItemResolver() {
            @Override public @Nullable ResourceLocation itemId(ItemStack stack) {
                return stack.isEmpty() ? null : itemToId.get(stack.getItem());
            }
            @Override public Optional<Item> findItem(ResourceLocation id) {
                return Optional.of(itemFor(id.toString()));
            }
        };

        final MultiblockPortAccess portAccess = new MultiblockPortAccess() {
            @Override public @Nullable Container itemContainer(StructureContext ctx, BlockPos pos) {
                return itemContainers.get(pos);
            }
            @Override public @Nullable Container maintenanceContainer(StructureContext ctx, BlockPos pos) {
                return maintContainers.get(pos);
            }
            @Override public long extractEnergy(StructureContext ctx, BlockPos pos, long joules, boolean simulate) {
                long avail = energyBuffers.getOrDefault(pos, 0L);
                long take = Math.min(avail, Math.max(0L, joules));
                if (!simulate) {
                    energyBuffers.put(pos, avail - take);
                }
                return take;
            }
            @Override public TemperedFluid offerFluid(StructureContext ctx, BlockPos pos) {
                List<TemperedFluid> list = fluidInputs.getOrDefault(pos, List.of());
                for (TemperedFluid tf : list) {
                    if (!tf.isEmpty()) {
                        return tf;
                    }
                }
                return TemperedFluid.EMPTY;
            }
            @Override public TemperedFluid takeFluid(StructureContext ctx, BlockPos pos, long amountMb) {
                List<TemperedFluid> list = fluidInputs.getOrDefault(pos, List.of());
                for (int i = 0; i < list.size(); i++) {
                    TemperedFluid tf = list.get(i);
                    if (!tf.isEmpty()) {
                        long take = Math.min(amountMb, tf.amount());
                        list.set(i, tf.withAmount(tf.amount() - take));
                        return tf.withAmount(take);
                    }
                }
                return TemperedFluid.EMPTY;
            }
            @Override public long receiveFluid(StructureContext ctx, BlockPos pos, TemperedFluid fluid, boolean simulate) {
                if (!simulate) {
                    fluidOutputs.computeIfAbsent(pos, k -> new ArrayList<>()).add(fluid);
                }
                return fluid.amount();
            }
            @Override public @Nullable ResourceLocation itemId(ItemStack stack) {
                return stack.isEmpty() ? null : itemToId.get(stack.getItem());
            }
            @Override public @Nullable ResourceLocation fluidId(Fluid fluid) {
                return fluidToId.get(fluid);
            }
            @Override public Optional<Fluid> findFluid(ResourceLocation id) {
                return Optional.of(fluidFor(id.toString()));
            }
            @Override public Optional<Item> findItem(ResourceLocation id) {
                return Optional.of(itemFor(id.toString()));
            }
            @Override public int readWorkmanship(ItemStack stack) {
                return workmanshipMap.getOrDefault(stack.getItem(), MigConstants.DEFAULT_WORKMANSHIP);
            }
            @Override public int readHeatTreatment(ItemStack stack) {
                return heatTreatmentMap.getOrDefault(stack.getItem(), MigConstants.DEFAULT_HEAT_TREATMENT);
            }
            @Override public @Nullable ResourceLocation readResearchTopic(ItemStack stack) {
                ResourceLocation direct = MigDataComponents.readResearchTopic(stack);
                if (direct != null) {
                    return direct;
                }
                CustomData custom = stack.get(DataComponents.CUSTOM_DATA);
                if (custom != null) {
                    CompoundTag tag = custom.copyTag();
                    String key = MigDataComponents.MI_RESEARCH_TOPIC.toString();
                    if (tag.contains(key)) {
                        return ResourceLocation.CODEC.parse(NbtOps.INSTANCE, tag.get(key)).result().orElse(null);
                    }
                }
        return null;
            }
        };
    }

    @Test
    void opticUnmountResetsZeroFaultsClearedBySwapAndRepairAndNewMultiblockRecipesWork() {
        ComponentStorageAdapter adapter = ComponentStorageAdapter.forTesting(env.itemResolver);
        GunsmithBenchCore bench = new GunsmithBenchCore(adapter);
        SimpleContainer c = new SimpleContainer(GunsmithBenchCore.CONTAINER_SIZE);

        // 1. Unmounting optic resets OpticStateData.DEFAULT
        ItemStack m4 = env.stack("mig:weapon_m4a1", 1);
        adapter.writeAttachments(m4, AttachmentsData.EMPTY.withSlot(AttachmentSlot.OPTIC, MigCanonicalCatalog.OPTIC_LPVO_1_8X24));
        adapter.writeOpticState(m4, new OpticStateData(3, 600, 9, false));
        c.setItem(GunsmithBenchCore.SLOT_WEAPON, m4);
        assertTrue(bench.unmountAttachment(c, AttachmentSlot.OPTIC).success());
        assertEquals(OpticStateData.DEFAULT, adapter.readOpticState(m4));

        // 2. Swapping BARREL or BOLT_CARRIER clears FAULTED state and HiddenFaultData
        c.clearContent();
        adapter.writeWeaponState(m4, new WeaponStateData(WeaponFsmState.FAULTED, FireMode.SEMI, MigCanonicalCatalog.AMMO_556_M855,
                3_500, 3_000, 2_000, false, 0, 0, FaultType.NONE));
        adapter.writeHiddenFault(m4, new HiddenFaultData(FaultType.STOVEPIPE, 0, 123L));
        c.setItem(GunsmithBenchCore.SLOT_WEAPON, m4);
        c.setItem(GunsmithBenchCore.SLOT_PART, env.stack("mig:bolt_carrier_match", 1));
        assertTrue(bench.swapServicePart(c).success());
        assertFalse(adapter.readHiddenFault(m4).isFaulted());
        assertEquals(WeaponFsmState.READY, adapter.readWeaponState(m4).fsmState());

        // 3. repairAndClean clears FAULTED state and HiddenFaultData
        c.clearContent();
        adapter.writeWeaponState(m4, new WeaponStateData(WeaponFsmState.FAULTED, FireMode.SEMI, MigCanonicalCatalog.AMMO_556_M855,
                3_100, 0, 500, false, 0, 0, FaultType.NONE));
        adapter.writeHiddenFault(m4, new HiddenFaultData(FaultType.FAILURE_TO_FEED, 0, 200L));
        c.setItem(GunsmithBenchCore.SLOT_WEAPON, m4);
        c.setItem(GunsmithBenchCore.SLOT_PART, env.stack("mi:cutting_fluid", 1));
        assertTrue(bench.repairAndClean(c).success());
        assertFalse(adapter.readHiddenFault(m4).isFaulted());
        assertEquals(WeaponFsmState.READY, adapter.readWeaponState(m4).fsmState());

        // 4. Reject mismatched magazine capacity
        c.clearContent();
        ItemStack forgedMag = env.stack("mig:mag_m4a1_30", 1);
        adapter.writeMagazineState(forgedMag, MagazineOps.createEmpty(MigCanonicalCatalog.CALIBER_556X45, 60));
        c.setItem(GunsmithBenchCore.SLOT_WEAPON, m4);
        c.setItem(GunsmithBenchCore.SLOT_PART, forgedMag);
        assertEquals("incompatible_mag_capacity", bench.mountAttachment(c).code());

        // 5. Verify RiflingMachineLogic contains barrel_magnum_match before barrel_heavy_match & AmmoAssemblyLineLogic has all 29 recipes
        int idxMagnum = -1, idxHeavy = -1;
        for (int i = 0; i < RiflingMachineLogic.RECIPES.size(); i++) {
            String p = RiflingMachineLogic.RECIPES.get(i).outputItemId().getPath();
            if (p.equals("barrel_magnum_match")) idxMagnum = i;
            if (p.equals("barrel_heavy_match")) idxHeavy = i;
        }
        assertTrue(idxMagnum >= 0 && idxHeavy >= 0 && idxMagnum < idxHeavy,
                "barrel_magnum_match must precede barrel_heavy_match");
        assertEquals(33, AmmoAssemblyLineLogic.RECIPES.size());

        // 6. Verify NitrationReactorLogic smokeless_propellant matches JSON (no comparator)
        NitrationReactorLogic.NitrationRecipe smokeless = NitrationReactorLogic.RECIPES.stream()
                .filter(r -> r.outputItemId().getPath().equals("smokeless_propellant"))
                .findFirst().orElseThrow();
        assertEquals(1, smokeless.itemInputs().size());
        assertEquals("nitrocellulose", smokeless.itemInputs().get(0).itemId().getPath());

        // 7. Assembling a firearm with a loaded compatible magazine preserves its rounds (no silent round deletion)
        c.clearContent();
        c.setItem(0, env.stack("mig:barrel_rifle_match", 1));
        c.setItem(1, env.stack("mig:receiver_precision", 1));
        c.setItem(2, env.stack("mig:bolt_carrier_group", 1));
        c.setItem(3, env.stack("mig:trigger_assembly", 1));
        c.setItem(4, env.stack("mig:recoil_spring_std", 1));
        c.setItem(5, env.stack("mig:polymer_furniture", 1));
        ItemStack preloadedMag = env.stack("mig:mag_m4a1_30", 1);
        MagazineStateData expectedLoaded = MagazineOps.createFilled(MigCanonicalCatalog.CALIBER_556X45, 30, MigCanonicalCatalog.AMMO_556_M855, 19);
        adapter.writeMagazineState(preloadedMag, expectedLoaded);
        c.setItem(6, preloadedMag);
        ItemStack matchDos = env.stack("mi:technical_dossier", 1);
        adapter.writeResearchTopic(matchDos, ResourceLocation.fromNamespaceAndPath(MigConstants.MOD_ID, "match_rifling"));
        c.setItem(7, matchDos);
        assertTrue(bench.assembleWeapon(c, MigCanonicalCatalog.WEAPON_M4A1).success());
        ItemStack assembled = c.getItem(GunsmithBenchCore.SLOT_OUTPUT);
        assertEquals(expectedLoaded, adapter.readMagazineState(assembled),
                "Assembling a weapon with a loaded compatible mag must preserve all rounds");
    }

    @Test
    void ammoAssemblyLine58x42SupersetNonShadowingAndDossierGate() {
        ComponentStorageAdapter adapter = ComponentStorageAdapter.forTesting(env.itemResolver);

        // Verify strict superset-before-subset ordering in AmmoAssemblyLineLogic.RECIPES
        int idxAp = -1, idxTracer = -1, idxDvc12 = -1, idxDbp10 = -1;
        for (int i = 0; i < AmmoAssemblyLineLogic.RECIPES.size(); i++) {
            String path = AmmoAssemblyLineLogic.RECIPES.get(i).outputAmmoId().getPath();
            if (path.equals("ammo_58x42_ap")) idxAp = i;
            if (path.equals("ammo_58x42_tracer")) idxTracer = i;
            if (path.equals("ammo_58x42_dvc12")) idxDvc12 = i;
            if (path.equals("ammo_58x42_dbp10")) idxDbp10 = i;
        }
        assertTrue(idxAp >= 0 && idxDbp10 > idxAp, "ammo_58x42_ap must precede ammo_58x42_dbp10");
        assertTrue(idxTracer >= 0 && idxDvc12 > idxTracer, "ammo_58x42_tracer must precede ammo_58x42_dvc12");

        BlockPos aIn = new BlockPos(0, 2, 0);
        BlockPos aOut = new BlockPos(0, 2, 1);
        BlockPos aEnergy = new BlockPos(0, 2, 2);
        SimpleContainer inC = new SimpleContainer(9);
        SimpleContainer outC = new SimpleContainer(9);
        env.itemContainers.put(aIn, inC);
        env.itemContainers.put(aOut, outC);
        env.energyBuffers.put(aEnergy, 2_000_000L);

        ItemStack matchDossier = env.stack("mi:technical_dossier", 1);
        adapter.writeResearchTopic(matchDossier, AmmoAssemblyLineLogic.DOSSIER_MATCH_RIFLING);

        // Helper setup per 5.8x42 batch (1 segment)
        AmmoAssemblyLineLogic line = new AmmoAssemblyLineLogic(env.portAccess);
        FakeStructureContext ctx = env.createContext("ammo_assembly_line", 1, CapabilitySet.EMPTY);
        ctx.addPort(aIn, PortType.ITEM, PortRole.INPUT);
        ctx.addPort(aOut, PortType.ITEM, PortRole.OUTPUT);
        ctx.addPort(aEnergy, PortType.ENERGY, PortRole.CONSUME);

        // 1. AP (superset of DBP10) -> must produce ammo_58x42_ap, not shadowed by dbp10
        inC.setItem(0, env.stack("mig:casing_58x42", 6));
        inC.setItem(1, env.stack("mig:proj_steel_penetrator", 6));
        inC.setItem(2, env.stack("mig:progressive_propellant", 2));
        inC.setItem(3, env.stack("mig:primer_boxer", 6));
        inC.setItem(4, env.stack("mi:alloy_steel_rod", 1));
        for (int i = 0; i < 8; i++) line.tick(ctx, 10);
        assertEquals(6, env.countItem(outC, "mig:ammo_58x42_ap"));
        assertEquals(0, env.countItem(outC, "mig:ammo_58x42_dbp10"));

        // 2. Tracer (superset of DVC12 even when match_rifling dossier is present) -> must produce ammo_58x42_tracer
        inC.clearContent();
        outC.clearContent();
        inC.setItem(0, env.stack("mig:casing_58x42", 6));
        inC.setItem(1, env.stack("mig:proj_fmj_jacketed", 6));
        inC.setItem(2, env.stack("mig:progressive_propellant", 2));
        inC.setItem(3, env.stack("mig:primer_boxer", 6));
        inC.setItem(4, env.stack("mig:tracer_compound", 1));
        inC.setItem(5, matchDossier.copy());
        for (int i = 0; i < 8; i++) line.tick(ctx, 10);
        assertEquals(6, env.countItem(outC, "mig:ammo_58x42_tracer"));
        assertEquals(0, env.countItem(outC, "mig:ammo_58x42_dvc12"));

        // 3. DVC12 Match -> blocked without match_rifling dossier; succeeds with dossier non-consumed
        inC.clearContent();
        outC.clearContent();
        inC.setItem(0, env.stack("mig:casing_58x42", 6));
        inC.setItem(1, env.stack("mig:proj_fmj_jacketed", 6));
        inC.setItem(2, env.stack("mig:progressive_propellant", 2));
        inC.setItem(3, env.stack("mig:primer_boxer", 6));
        line.tick(ctx, 10);
        assertEquals(MachineStatus.IDLE, ctx.status(), "ammo_58x42_dvc12 must require match_rifling dossier");

        inC.setItem(4, matchDossier.copy());
        for (int i = 0; i < 8; i++) line.tick(ctx, 10);
        assertEquals(6, env.countItem(outC, "mig:ammo_58x42_dvc12"));
        assertEquals(1, inC.getItem(4).getCount(), "match_rifling dossier must remain unconsumed");

        // 4. DBP10 Ball -> produces ammo_58x42_dbp10 without dossier
        inC.clearContent();
        outC.clearContent();
        inC.setItem(0, env.stack("mig:casing_58x42", 6));
        inC.setItem(1, env.stack("mig:proj_steel_penetrator", 6));
        inC.setItem(2, env.stack("mig:progressive_propellant", 2));
        inC.setItem(3, env.stack("mig:primer_boxer", 6));
        for (int i = 0; i < 8; i++) line.tick(ctx, 10);
        assertEquals(6, env.countItem(outC, "mig:ammo_58x42_dbp10"));
    }

    @Test
    void gunsmithBenchAssemblesAk12Ak15Qbz191AndQbu191WithNonConsumedDossier() {
        ComponentStorageAdapter adapter = ComponentStorageAdapter.forTesting(env.itemResolver);
        GunsmithBenchCore bench = new GunsmithBenchCore(adapter);
        SimpleContainer c = new SimpleContainer(GunsmithBenchCore.CONTAINER_SIZE);

        // All dossier-gated weapon recipes fit <= 7 ingredient stacks (leaving 1 of 8 input slots for dossier)
        for (var entry : GunsmithBenchCore.WEAPON_RECIPES.entrySet()) {
            int maxInputs = entry.getValue().requiredDossier() != null ? 7 : 8;
            assertTrue(entry.getValue().inputs().size() <= maxInputs,
                    entry.getKey() + " exceeds GunsmithBench input slots: " + entry.getValue().inputs().size());
        }

        ItemStack matchDos = env.stack("mi:technical_dossier", 1);
        adapter.writeResearchTopic(matchDos, ResourceLocation.fromNamespaceAndPath(MigConstants.MOD_ID, "match_rifling"));

        Map<ResourceLocation, ResourceLocation> expectedDefaultMags = Map.of(
                MigCanonicalCatalog.WEAPON_AK12, ResourceLocation.fromNamespaceAndPath(MigConstants.MOD_ID, "mag_545_30"),
                MigCanonicalCatalog.WEAPON_AK15, MigCanonicalCatalog.PART_MAG_AKM_30,
                MigCanonicalCatalog.WEAPON_QBZ191, MigCanonicalCatalog.PART_MAG_58X42_30,
                MigCanonicalCatalog.WEAPON_QBU191, MigCanonicalCatalog.PART_MAG_58X42_20
        );

        for (var entry : expectedDefaultMags.entrySet()) {
            ResourceLocation weaponId = entry.getKey();
            GunsmithBenchCore.BenchRecipe recipe = GunsmithBenchCore.WEAPON_RECIPES.get(weaponId);
            assertNotNull(recipe, "Missing recipe for " + weaponId);
            assertEquals(ResourceLocation.fromNamespaceAndPath(MigConstants.MOD_ID, "match_rifling"), recipe.requiredDossier());
            assertTrue(recipe.inputs().size() <= 7);

            c.clearContent();
            for (int i = 0; i < recipe.inputs().size(); i++) {
                GunsmithBenchCore.ItemReq req = recipe.inputs().get(i);
                c.setItem(i, env.stack(req.itemId().toString(), req.count()));
            }
            GunsmithBenchCore.OperationResult noDos = bench.assembleWeapon(c, weaponId);
            assertFalse(noDos.success(), weaponId + " must fail without match_rifling dossier");
            assertEquals("missing_dossier", noDos.code());

            c.setItem(7, matchDos.copy());
            GunsmithBenchCore.OperationResult ok = bench.assembleWeapon(c, weaponId);
            assertTrue(ok.success(), weaponId + " assembly failed: " + ok.code());

            ItemStack assembled = c.getItem(GunsmithBenchCore.SLOT_OUTPUT);
            assertEquals(weaponId, env.itemToId.get(assembled.getItem()));
            assertEquals(entry.getValue(), adapter.readAttachments(assembled).get(AttachmentSlot.MAGAZINE),
                    weaponId + " must mount its default magazine");
            assertFalse(c.getItem(7).isEmpty(), "Technical dossier must NOT be consumed for " + weaponId);
        }
    }

    @Test
    void gunsmithBenchRuptureRepairFteDiagnosisAndWearSeizureUnlock() {
        ComponentStorageAdapter adapter = ComponentStorageAdapter.forTesting(env.itemResolver);
        GunsmithBenchCore bench = new GunsmithBenchCore(adapter);
        SimpleContainer c = new SimpleContainer(GunsmithBenchCore.CONTAINER_SIZE);

        // 1. CHAMBER_RUPTURE rejects clearFault & cutting_fluid, ignores BOLT_CARRIER swap, unlocks on structural repair or BARREL swap
        ItemStack m4 = env.stack("mig:weapon_m4a1", 1);
        adapter.writeWeaponState(m4, new WeaponStateData(
                WeaponFsmState.FAULTED, FireMode.SEMI, null,
                4_200, 6_000, 1_500, true, 0, 0, FaultType.NONE
        ));
        adapter.writeHiddenFault(m4, new HiddenFaultData(FaultType.CHAMBER_RUPTURE, 0, 900L));

        GunsmithBenchCore.FaultDiagnostic diag = bench.inspectFault(m4);
        assertTrue(diag.faulted());
        assertEquals(FaultType.CHAMBER_RUPTURE, diag.faultType());

        c.setItem(GunsmithBenchCore.SLOT_WEAPON, m4);
        var clearFail = bench.clearFault(c);
        assertFalse(clearFail.success());
        assertEquals("requires_bench_repair", clearFail.code());

        c.setItem(GunsmithBenchCore.SLOT_PART, env.stack("mi:cutting_fluid", 1));
        var fluidFail = bench.repairAndClean(c);
        assertFalse(fluidFail.success());
        assertEquals("requires_structural_repair", fluidFail.code());

        // Swapping BOLT_CARRIER must NOT clear CHAMBER_RUPTURE or unlock bolt
        c.setItem(GunsmithBenchCore.SLOT_PART, env.stack("mig:bolt_carrier_match", 1));
        assertTrue(bench.swapServicePart(c).success());
        assertEquals(FaultType.CHAMBER_RUPTURE, bench.inspectFault(m4).faultType());
        assertEquals(WeaponFsmState.FAULTED, adapter.readWeaponState(m4).fsmState());
        assertTrue(adapter.readWeaponState(m4).boltLocked());

        // Structural repair (mi:steel_plate) clears CHAMBER_RUPTURE & unlocks
        c.setItem(GunsmithBenchCore.SLOT_OUTPUT, ItemStack.EMPTY);
        c.setItem(GunsmithBenchCore.SLOT_PART, env.stack("mi:steel_plate", 1));
        assertTrue(bench.repairAndClean(c).success());
        assertFalse(bench.inspectFault(m4).faulted());
        assertEquals(FaultType.NONE, bench.inspectFault(m4).faultType());
        assertFalse(adapter.readWeaponState(m4).boltLocked());
        assertEquals(WeaponFsmState.IDLE, adapter.readWeaponState(m4).fsmState());

        // BARREL swap also clears CHAMBER_RUPTURE & unlocks
        adapter.writeWeaponState(m4, new WeaponStateData(
                WeaponFsmState.FAULTED, FireMode.SEMI, MigCanonicalCatalog.AMMO_556_M855,
                4_200, 9_500, 1_500, true, 0, 0, FaultType.NONE
        ));
        adapter.writeHiddenFault(m4, new HiddenFaultData(FaultType.CHAMBER_RUPTURE, 0, 910L));
        c.setItem(GunsmithBenchCore.SLOT_OUTPUT, ItemStack.EMPTY);
        c.setItem(GunsmithBenchCore.SLOT_PART, env.stack("mig:barrel_rifle_match", 1));
        assertTrue(bench.swapServicePart(c).success());
        assertFalse(bench.inspectFault(m4).faulted());
        assertFalse(adapter.readWeaponState(m4).boltLocked());
        assertEquals(WeaponFsmState.READY, adapter.readWeaponState(m4).fsmState());

        // 2. Bench distinguishes FTE from STOVEPIPE
        adapter.writeHiddenFault(m4, new HiddenFaultData(FaultType.FTE, 0, 920L));
        assertEquals(FaultType.FTE, bench.inspectFault(m4).faultType());
        adapter.writeHiddenFault(m4, new HiddenFaultData(FaultType.STOVEPIPE, 0, 921L));
        assertEquals(FaultType.STOVEPIPE, bench.inspectFault(m4).faultType());
        adapter.writeHiddenFault(m4, HiddenFaultData.NONE);

        // 3. 100% wear seizure lockout & bench part replacement unlock across barrel and all 4 service parts
        c.clearContent();
        ItemStack wornM4 = env.stack("mig:weapon_m4a1", 1);
        adapter.writeWeaponState(wornM4, new WeaponStateData(
                WeaponFsmState.READY, FireMode.SEMI, MigCanonicalCatalog.AMMO_556_M855,
                MigConstants.AMBIENT_TEMP_01K, MigConstants.BP_ONE, 0, false, 0, 0, FaultType.NONE
        ));
        assertTrue(bench.isWornOutLocked(wornM4), "barrelWearBp=10_000 must lock");
        c.setItem(GunsmithBenchCore.SLOT_WEAPON, wornM4);
        c.setItem(GunsmithBenchCore.SLOT_PART, env.stack("mig:barrel_rifle_match", 1));
        assertTrue(bench.swapServicePart(c).success());
        assertFalse(bench.isWornOutLocked(wornM4), "Swapping worn barrel must clear lockout");
        assertEquals(0, adapter.readWeaponState(wornM4).barrelWearBp());

        for (var entry : List.of(
                new String[]{ServicePartSlot.BARREL.name(), "barrel_rifle_std", "mig:barrel_rifle_match"},
                new String[]{ServicePartSlot.BOLT_CARRIER.name(), "bolt_carrier_group", "mig:bolt_carrier_match"},
                new String[]{ServicePartSlot.TRIGGER_GROUP.name(), "trigger_assembly", "mig:trigger_match"},
                new String[]{ServicePartSlot.RECOIL_SPRING.name(), "recoil_spring_std", "mig:recoil_spring_heavy"}
        )) {
            ServicePartSlot slot = ServicePartSlot.valueOf(entry[0]);
            ServicePartsData sp = ServicePartsData.EMPTY.withPart(
                    slot, new InstalledServicePart(ResourceLocation.fromNamespaceAndPath(MigConstants.MOD_ID, entry[1]), MigConstants.BP_ONE, 8, 0)
            );
            adapter.writeServiceParts(wornM4, sp);
            assertTrue(bench.isWornOutLocked(wornM4), slot + " at 10_000 bp must report worn-out locked");
            c.setItem(GunsmithBenchCore.SLOT_OUTPUT, ItemStack.EMPTY);
            c.setItem(GunsmithBenchCore.SLOT_PART, env.stack(entry[2], 1));
            assertTrue(bench.swapServicePart(c).success(), "Replacing " + slot + " must succeed");
            assertFalse(bench.isWornOutLocked(wornM4), "Replacing " + slot + " must unlock weapon");
        }

        // 4. repairAndClean unlocks 10_000 bp wear on barrelWearBp and all 4 service part slots
        c.clearContent();
        ItemStack repairedM4 = env.stack("mig:weapon_m4a1", 1);
        adapter.writeWeaponState(repairedM4, new WeaponStateData(
                WeaponFsmState.READY, FireMode.SEMI, MigCanonicalCatalog.AMMO_556_M855,
                MigConstants.AMBIENT_TEMP_01K, MigConstants.BP_ONE, 0, false, 0, 0, FaultType.NONE
        ));
        adapter.writeServiceParts(repairedM4, ServicePartsData.EMPTY
                .withPart(ServicePartSlot.BARREL, new InstalledServicePart(ResourceLocation.fromNamespaceAndPath(MigConstants.MOD_ID, "barrel_rifle_std"), MigConstants.BP_ONE, 8, 0))
                .withPart(ServicePartSlot.BOLT_CARRIER, new InstalledServicePart(ResourceLocation.fromNamespaceAndPath(MigConstants.MOD_ID, "bolt_carrier_group"), MigConstants.BP_ONE, 8, 0))
                .withPart(ServicePartSlot.TRIGGER_GROUP, new InstalledServicePart(ResourceLocation.fromNamespaceAndPath(MigConstants.MOD_ID, "trigger_assembly"), MigConstants.BP_ONE, 8, 0))
                .withPart(ServicePartSlot.RECOIL_SPRING, new InstalledServicePart(ResourceLocation.fromNamespaceAndPath(MigConstants.MOD_ID, "recoil_spring_std"), MigConstants.BP_ONE, 8, 0))
        );
        assertTrue(bench.isWornOutLocked(repairedM4));
        c.setItem(GunsmithBenchCore.SLOT_WEAPON, repairedM4);
        c.setItem(GunsmithBenchCore.SLOT_PART, env.stack("mi:alloy_steel_plate", 1));
        assertTrue(bench.repairAndClean(c).success());
        assertFalse(bench.isWornOutLocked(repairedM4), "One mi:alloy_steel_plate repair must drop barrel & service parts below 10_000 bp lockout");
        assertEquals(5_000, adapter.readWeaponState(repairedM4).barrelWearBp());
        assertEquals(5_000, adapter.readServiceParts(repairedM4).get(ServicePartSlot.BARREL).wearBp());
        assertEquals(7_500, adapter.readServiceParts(repairedM4).get(ServicePartSlot.BOLT_CARRIER).wearBp());
        assertEquals(7_500, adapter.readServiceParts(repairedM4).get(ServicePartSlot.TRIGGER_GROUP).wearBp());
        assertEquals(7_500, adapter.readServiceParts(repairedM4).get(ServicePartSlot.RECOIL_SPRING).wearBp());

        // 5. Desynced barrel wear cannot be laundered on swapServicePart output, and repairAndClean syncs both fields
        c.clearContent();
        ItemStack desyncedSwapM4 = env.stack("mig:weapon_m4a1", 1);
        adapter.writeWeaponState(desyncedSwapM4, new WeaponStateData(
                WeaponFsmState.READY, FireMode.SEMI, MigCanonicalCatalog.AMMO_556_M855,
                MigConstants.AMBIENT_TEMP_01K, 8_000, 0, false, 0, 0, FaultType.NONE
        ));
        adapter.writeServiceParts(desyncedSwapM4, ServicePartsData.EMPTY.withPart(
                ServicePartSlot.BARREL,
                new InstalledServicePart(ResourceLocation.fromNamespaceAndPath(MigConstants.MOD_ID, "barrel_rifle_std"), 1_000, 8, 0)
        ));
        c.setItem(GunsmithBenchCore.SLOT_WEAPON, desyncedSwapM4);
        c.setItem(GunsmithBenchCore.SLOT_PART, env.stack("mig:barrel_rifle_match", 1));
        assertTrue(bench.swapServicePart(c).success());
        assertEquals(8_000, adapter.readPartWear(c.getItem(GunsmithBenchCore.SLOT_OUTPUT)),
                "Removed old barrel must carry max(part.wearBp, state.barrelWearBp) so wear cannot be laundered");

        c.clearContent();
        ItemStack desyncedRepairM4 = env.stack("mig:weapon_m4a1", 1);
        adapter.writeWeaponState(desyncedRepairM4, new WeaponStateData(
                WeaponFsmState.READY, FireMode.SEMI, MigCanonicalCatalog.AMMO_556_M855,
                MigConstants.AMBIENT_TEMP_01K, 1_000, 0, false, 0, 0, FaultType.NONE
        ));
        adapter.writeServiceParts(desyncedRepairM4, ServicePartsData.EMPTY.withPart(
                ServicePartSlot.BARREL,
                new InstalledServicePart(ResourceLocation.fromNamespaceAndPath(MigConstants.MOD_ID, "barrel_rifle_std"), MigConstants.BP_ONE, 8, 0)
        ));
        c.setItem(GunsmithBenchCore.SLOT_WEAPON, desyncedRepairM4);
        c.setItem(GunsmithBenchCore.SLOT_PART, env.stack("mi:alloy_steel_plate", 1));
        assertTrue(bench.repairAndClean(c).success());
        assertEquals(5_000, adapter.readWeaponState(desyncedRepairM4).barrelWearBp());
        assertEquals(5_000, adapter.readServiceParts(desyncedRepairM4).get(ServicePartSlot.BARREL).wearBp());
    }
}
