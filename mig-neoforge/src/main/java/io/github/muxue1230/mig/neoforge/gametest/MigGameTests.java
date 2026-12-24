package io.github.muxue1230.mig.neoforge.gametest;

import io.github.muxue1230.mi.api.fluid.TemperedFluid;
import io.github.muxue1230.mig.api.MigConstants;
import io.github.muxue1230.mig.api.component.ArmorPlateData;
import io.github.muxue1230.mig.api.component.AttachmentsData;
import io.github.muxue1230.mig.api.component.HiddenFaultData;
import io.github.muxue1230.mig.api.component.MagazineStateData;
import io.github.muxue1230.mig.api.component.OpticStateData;
import io.github.muxue1230.mig.api.component.ServicePartsData;
import io.github.muxue1230.mig.api.component.WeaponStateData;
import io.github.muxue1230.mig.api.network.C2SFirePacket;
import io.github.muxue1230.mig.api.network.C2SMagOpPacket;
import io.github.muxue1230.mig.api.network.C2SReloadPacket;
import io.github.muxue1230.mig.api.spec.AmmoSpec;
import io.github.muxue1230.mig.api.spec.AttachmentSlot;
import io.github.muxue1230.mig.api.spec.FireMode;
import io.github.muxue1230.mig.api.spec.WeaponSpec;
import io.github.muxue1230.mig.api.weapon.FaultType;
import io.github.muxue1230.mig.api.weapon.WeaponFsmState;
import io.github.muxue1230.mig.ballistics.ExternalBallistics;
import io.github.muxue1230.mig.core.component.MigDataComponents;
import io.github.muxue1230.mig.core.data.MigEngineeringCatalogue;
import io.github.muxue1230.mig.industry.machine.GunsmithBenchCore;
import io.github.muxue1230.mig.industry.machine.MagLoaderCore;
import io.github.muxue1230.mig.neoforge.blockentity.GunsmithBenchBlockEntity;
import io.github.muxue1230.mig.neoforge.blockentity.MagLoaderBlockEntity;
import io.github.muxue1230.mig.neoforge.registry.MigRegistriesNeo;
import io.github.muxue1230.mig.neoforge.server.MigProjectileTicker;
import io.github.muxue1230.mig.neoforge.server.MigServerWeaponHandler;
import io.github.muxue1230.mig.platform.MigPlatform;
import io.github.muxue1230.mig.weapon.catalog.MigCanonicalCatalog;
import io.github.muxue1230.mig.weapon.mag.MagazineOps;
import io.github.muxue1230.mig.weapon.service.WeaponFireCoordinator;
import com.mojang.authlib.GameProfile;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.common.util.FakePlayerFactory;
import java.util.UUID;
import net.minecraft.world.Container;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.IronGolem;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.Fluid;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Live NeoForge GameTests verifying all 258 items, engineering bindings,
 * modular attachments/adapters/service parts, weapon temperament/burst/suppression,
 * live server handler persistence (hyper-burst, cook-off, mag sync),
 * and end-to-end {@code mig:ammo_assembly_line} + {@code mig:mag_loader} automation
 * against {@code modern-industry-neoforge-0.7.0.jar}.
 */
@GameTestHolder(MigConstants.MOD_ID)
@PrefixGameTestTemplate(false)
public final class MigGameTests {
    private static final int EXPECTED_MIG_ITEMS = 258;

    @GameTest(template = "empty_9x9")
    public static void everyMigItemHasARecipe(GameTestHelper helper) {
        HolderLookup.Provider registries = helper.getLevel().registryAccess();
        Set<Item> producedItems = new HashSet<>();

        for (RecipeHolder<?> holder : helper.getLevel().getRecipeManager().getRecipes()) {
            Recipe<?> recipe = holder.value();
            ItemStack primary = recipe.getResultItem(registries);
            if (!primary.isEmpty()) {
                producedItems.add(primary.getItem());
            }
            // Also inspect ProcessRecipe.itemOutputs() reflectively without compile-time MI Core deps
            collectProcessOutputs(recipe, producedItems);
        }

        List<ResourceLocation> migItems = new ArrayList<>();
        List<ResourceLocation> missing = new ArrayList<>();
        for (var entry : BuiltInRegistries.ITEM.entrySet()) {
            ResourceLocation id = entry.getKey().location();
            if (MigConstants.MOD_ID.equals(id.getNamespace())) {
                migItems.add(id);
                if (!producedItems.contains(entry.getValue())) {
                    missing.add(id);
                }
            }
        }

        helper.assertTrue(migItems.size() == EXPECTED_MIG_ITEMS,
                "Expected " + EXPECTED_MIG_ITEMS + " registered mig items, found " + migItems.size());
        helper.assertTrue(missing.isEmpty(),
                "Items missing live RecipeManager output (" + missing.size() + "): " + missing);
        helper.succeed();
    }

    @GameTest(template = "empty_9x9")
    public static void everyMigItemHasEngineeringBinding(GameTestHelper helper) {
        MigEngineeringCatalogue.Snapshot engSnap = MigEngineeringCatalogue.get();
        Method miLookup = resolveMiMaterialLookup();
        helper.assertTrue(miLookup != null, "MI MaterialCatalogue.lookup(ResourceLocation) must be resolvable at runtime");

        List<ResourceLocation> migItems = new ArrayList<>();
        List<ResourceLocation> missingLocal = new ArrayList<>();
        List<ResourceLocation> missingMi = new ArrayList<>();

        for (var entry : BuiltInRegistries.ITEM.entrySet()) {
            ResourceLocation id = entry.getKey().location();
            if (MigConstants.MOD_ID.equals(id.getNamespace())) {
                migItems.add(id);
                if (!engSnap.hasItemBinding(id)) {
                    missingLocal.add(id);
                }
                try {
                    Object sheet = miLookup.invoke(null, id);
                    if (sheet == null) {
                        missingMi.add(id);
                    }
                } catch (ReflectiveOperationException e) {
                    helper.fail("Failed invoking MaterialCatalogue.lookup for " + id + ": " + e);
                    return;
                }
            }
        }

        helper.assertTrue(migItems.size() == EXPECTED_MIG_ITEMS,
                "Expected " + EXPECTED_MIG_ITEMS + " registered mig items, found " + migItems.size());
        helper.assertTrue(missingLocal.isEmpty(),
                "Items missing MigEngineeringCatalogue binding: " + missingLocal);
        helper.assertTrue(missingMi.isEmpty(),
                "Items missing MI MaterialCatalogue binding: " + missingMi);
        helper.succeed();
    }

    @GameTest(template = "empty_9x9", timeoutTicks = 400)
    public static void ammoAssemblyLineAndMagLoaderE2E(GameTestHelper helper) {
        Block casing = requireBlock("mi:machine_casing");
        Block glass = requireBlock("mi:industrial_glass");
        Block frame = requireBlock("mi:steel_frame");
        Block itemInPort = requireBlock("mi:item_input_port");
        Block itemOutPort = requireBlock("mi:item_output_port");
        Block energyPort = requireBlock("mi:mv_energy_port");
        Block controller = MigRegistriesNeo.AMMO_ASSEMBLY_LINE_CONTROLLER.get();
        Block magLoaderBlock = MigRegistriesNeo.MAG_LOADER.get();

        // Build 5-segment mig:ammo_assembly_line facing NORTH (right=-X, back=+Z) inside 9x9 template
        // Controller at (4, 3, 1); spans X=3..5, Y=2..4, Z=1..8
        for (int z = 1; z <= 8; z++) {
            for (int x = 3; x <= 5; x++) {
                helper.setBlock(new BlockPos(x, 2, z), casing.defaultBlockState());
            }
        }
        // Y=3 Head Z=1..2
        helper.setBlock(new BlockPos(5, 3, 1), withFacing(itemInPort, Direction.NORTH));
        helper.setBlock(new BlockPos(4, 3, 1), withFacing(controller, Direction.NORTH));
        helper.setBlock(new BlockPos(3, 3, 1), withFacing(itemOutPort, Direction.WEST));

        helper.setBlock(new BlockPos(5, 3, 2), casing.defaultBlockState());
        helper.setBlock(new BlockPos(4, 3, 2), withFacing(energyPort, Direction.NORTH));
        helper.setBlock(new BlockPos(3, 3, 2), casing.defaultBlockState());

        // Y=3 Segments Z=3..7 (5 parallel segments -> 30 rounds per 80-tick batch)
        for (int z = 3; z <= 7; z++) {
            helper.setBlock(new BlockPos(5, 3, z), glass.defaultBlockState());
            helper.destroyBlock(new BlockPos(4, 3, z));
            helper.setBlock(new BlockPos(3, 3, z), glass.defaultBlockState());
        }
        // Y=3 Tail Z=8
        for (int x = 3; x <= 5; x++) {
            helper.setBlock(new BlockPos(x, 3, 8), casing.defaultBlockState());
        }
        // Y=4 Roof Z=1..8
        for (int z = 1; z <= 8; z++) {
            helper.setBlock(new BlockPos(5, 4, z), casing.defaultBlockState());
            helper.setBlock(new BlockPos(4, 4, z), (z >= 3 && z <= 7) ? frame.defaultBlockState() : casing.defaultBlockState());
            helper.setBlock(new BlockPos(3, 4, z), casing.defaultBlockState());
        }

        // Place mig:mag_loader adjacent to item_output_port (X=2, Y=3, Z=1)
        BlockPos magLoaderPos = new BlockPos(2, 3, 1);
        helper.setBlock(magLoaderPos, withFacing(magLoaderBlock, Direction.NORTH));

        // Form multiblock using mi:wrench (Item.useOn)
        BlockPos controllerPos = new BlockPos(4, 3, 1);
        Player wrenchPlayer = helper.makeMockPlayer(GameType.SURVIVAL);
        Item wrench = requireItem("mi:wrench");
        ItemStack wrenchStack = new ItemStack(wrench, 1);
        wrenchPlayer.setItemInHand(InteractionHand.MAIN_HAND, wrenchStack);
        BlockPos absControllerPos = helper.absolutePos(controllerPos);
        wrench.useOn(new UseOnContext(
                helper.getLevel(),
                wrenchPlayer,
                InteractionHand.MAIN_HAND,
                wrenchStack,
                new BlockHitResult(Vec3.atCenterOf(absControllerPos), Direction.NORTH, absControllerPos, false)
        ));

        BlockEntity ctrlBe = helper.getBlockEntity(controllerPos);
        helper.assertTrue(ctrlBe != null, "Missing ControllerBlockEntity");
        String ctrlState = readControllerStateName(ctrlBe);
        helper.assertTrue("FORMED".equals(ctrlState),
                "Expected FORMED multiblock, got: " + ctrlState + " errors=" + readControllerErrors(ctrlBe));

        // Feed 5 batches worth of mig:ammo_556_m855 components into item_input_port
        Container inputPort = (Container) helper.getBlockEntity(new BlockPos(5, 3, 1));
        helper.assertTrue(inputPort != null, "Missing item_input_port Container");
        inputPort.setItem(0, new ItemStack(requireItem("mig:casing_556x45"), 30));
        inputPort.setItem(1, new ItemStack(requireItem("mig:proj_steel_penetrator"), 30));
        inputPort.setItem(2, new ItemStack(requireItem("mig:progressive_propellant"), 10));
        inputPort.setItem(3, new ItemStack(requireItem("mig:primer_boxer"), 30));
        inputPort.setChanged();

        // Place empty mig:mag_m4a1_30 into MagLoader SLOT_MAG_IN
        MagLoaderBlockEntity magLoader = (MagLoaderBlockEntity) helper.getBlockEntity(magLoaderPos);
        helper.assertTrue(magLoader != null, "Missing MagLoaderBlockEntity");
        Item magItem = requireItem("mig:mag_m4a1_30");
        magLoader.setItem(MagLoaderCore.SLOT_MAG_IN, new ItemStack(magItem, 1));

        BlockEntity energyBe = helper.getBlockEntity(new BlockPos(4, 3, 2));
        Container outputPort = (Container) helper.getBlockEntity(new BlockPos(3, 3, 1));
        helper.assertTrue(energyBe != null && outputPort != null, "Missing energy or output port");

        Item expectedAmmo = requireItem("mig:ammo_556_m855");

        // Tick until ammo_assembly_line produces 30 rounds and real port auto-push feeds mag_loader into SLOT_MAG_OUT
        helper.succeedWhen(() -> {
            // Keep MV energy port supplied each tick
            MigPlatform.ports().insertEnergy(energyBe, 50_000L, false);

            ItemStack outMag = magLoader.getItem(MagLoaderCore.SLOT_MAG_OUT);
            helper.assertTrue(!outMag.isEmpty() && outMag.getItem() == magItem,
                    "Waiting for completed mig:mag_m4a1_30 in MagLoader SLOT_MAG_OUT"
                            + " [ctrl=" + readControllerStateName(ctrlBe)
                            + ", magIn=" + magLoader.getItem(MagLoaderCore.SLOT_MAG_IN)
                            + ", ammoIn=" + magLoader.getItem(MagLoaderCore.SLOT_AMMO_IN)
                            + ", outPort0=" + outputPort.getItem(0)
                            + ", energy=" + MigPlatform.ports().extractEnergy(energyBe, 1_000_000L, true) + "]");
            MagazineStateData magState = outMag.get(MigRegistriesNeo.MAGAZINE_STATE.get());
            helper.assertTrue(magState != null && magState.isFull() && magState.count() == 30,
                    "Expected full 30-round magazine_state, got: " + magState);
            ResourceLocation expectedAmmoId = BuiltInRegistries.ITEM.getKey(expectedAmmo);
            helper.assertTrue(expectedAmmoId.equals(magState.peekTop()),
                    "Expected top LIFO round " + expectedAmmoId + ", got: " + magState.peekTop());
        });
    }

    @GameTest(template = "empty_9x9", timeoutTicks = 400)
    public static void riflingMachineFluidPortAndGunsmithPlateE2E(GameTestHelper helper) {
        Block casing = requireBlock("mi:machine_casing");
        Block glass = requireBlock("mi:industrial_glass");
        Block spindle = requireBlock("mi:five_axis_spindle");
        Block itemInPort = requireBlock("mi:item_input_port");
        Block itemOutPort = requireBlock("mi:item_output_port");
        Block fluidInPort = requireBlock("mi:fluid_input_port");
        Block energyPort = requireBlock("mi:mv_energy_port");
        Block maintenancePort = requireBlock("mi:maintenance_port");
        Block controller = MigRegistriesNeo.RIFLING_MACHINE_CONTROLLER.get();

        // Build 3x3x5 mig:rifling_machine facing NORTH at (4, 3, 1); spans X=3..5, Y=2..4, Z=1..5
        for (int z = 1; z <= 5; z++) {
            for (int x = 3; x <= 5; x++) {
                helper.setBlock(new BlockPos(x, 2, z), casing.defaultBlockState());
                helper.setBlock(new BlockPos(x, 4, z),
                        (x == 4 && z >= 2 && z <= 4) ? glass.defaultBlockState() : casing.defaultBlockState());
            }
        }
        // Y=3 rows
        helper.setBlock(new BlockPos(5, 3, 1), withFacing(itemInPort, Direction.NORTH));
        helper.setBlock(new BlockPos(4, 3, 1), withFacing(controller, Direction.NORTH));
        helper.setBlock(new BlockPos(3, 3, 1), withFacing(itemOutPort, Direction.WEST));

        helper.setBlock(new BlockPos(5, 3, 2), withFacing(itemInPort, Direction.EAST));
        helper.destroyBlock(new BlockPos(4, 3, 2));
        helper.setBlock(new BlockPos(3, 3, 2), withFacing(itemOutPort, Direction.WEST));

        helper.setBlock(new BlockPos(5, 3, 3), withFacing(fluidInPort, Direction.EAST));
        helper.setBlock(new BlockPos(4, 3, 3), spindle.defaultBlockState());
        helper.setBlock(new BlockPos(3, 3, 3), withFacing(energyPort, Direction.WEST));

        helper.setBlock(new BlockPos(5, 3, 4), withFacing(maintenancePort, Direction.EAST));
        helper.destroyBlock(new BlockPos(4, 3, 4));
        helper.setBlock(new BlockPos(3, 3, 4), casing.defaultBlockState());

        for (int x = 3; x <= 5; x++) {
            helper.setBlock(new BlockPos(x, 3, 5), casing.defaultBlockState());
        }

        // Form multiblock via mi:wrench
        BlockPos controllerPos = new BlockPos(4, 3, 1);
        Player wrenchPlayer = helper.makeMockPlayer(GameType.SURVIVAL);
        Item wrench = requireItem("mi:wrench");
        ItemStack wrenchStack = new ItemStack(wrench, 1);
        wrenchPlayer.setItemInHand(InteractionHand.MAIN_HAND, wrenchStack);
        BlockPos absControllerPos = helper.absolutePos(controllerPos);
        wrench.useOn(new UseOnContext(
                helper.getLevel(),
                wrenchPlayer,
                InteractionHand.MAIN_HAND,
                wrenchStack,
                new BlockHitResult(Vec3.atCenterOf(absControllerPos), Direction.NORTH, absControllerPos, false)
        ));

        BlockEntity ctrlBe = helper.getBlockEntity(controllerPos);
        helper.assertTrue(ctrlBe != null, "Missing rifling ControllerBlockEntity");
        String ctrlState = readControllerStateName(ctrlBe);
        helper.assertTrue("FORMED".equals(ctrlState),
                "Expected FORMED rifling_machine, got: " + ctrlState + " errors=" + readControllerErrors(ctrlBe));

        // Fill fluid_input_port with 1000 mB mi:cutting_fluid and verify ReflectivePortBridge.offerFluid reads it
        BlockEntity fluidBe = helper.getBlockEntity(new BlockPos(5, 3, 3));
        helper.assertTrue(fluidBe != null, "Missing fluid_input_port");
        Fluid cuttingFluid = requireFluid("mi:cutting_fluid");
        long filled = MigPlatform.ports().receiveFluid(fluidBe, new TemperedFluid(cuttingFluid, 1_000L, MigConstants.AMBIENT_TEMP_01K), false);
        helper.assertTrue(filled == 1_000L, "Expected 1000 mB filled into fluid_input_port, got " + filled);
        TemperedFluid offered = MigPlatform.ports().offerFluid(fluidBe);
        helper.assertTrue(!offered.isEmpty() && offered.amount() == 1_000L,
                "ReflectivePortBridge.offerFluid failed on INPUT port: " + offered);

        // Supply spare broach in maintenance port and barrel blank in item_input_port
        Container maintPort = (Container) helper.getBlockEntity(new BlockPos(5, 3, 4));
        helper.assertTrue(maintPort != null, "Missing maintenance_port");
        maintPort.setItem(0, new ItemStack(requireItem("mig:rifling_broach"), 1));
        maintPort.setChanged();

        Container inPort = (Container) helper.getBlockEntity(new BlockPos(5, 3, 1));
        helper.assertTrue(inPort != null, "Missing item_input_port");
        inPort.setItem(0, new ItemStack(requireItem("mig:barrel_blank_rifle"), 1));
        inPort.setChanged();

        BlockEntity energyBe = helper.getBlockEntity(new BlockPos(3, 3, 3));
        Container outPort1 = (Container) helper.getBlockEntity(new BlockPos(3, 3, 1));
        Container outPort2 = (Container) helper.getBlockEntity(new BlockPos(3, 3, 2));
        helper.assertTrue(energyBe != null && outPort1 != null && outPort2 != null, "Missing energy/output ports");

        // Adjacent chests to verify real RiflingMachineLogic output autoPush
        BlockPos chestPos1 = new BlockPos(2, 3, 1);
        BlockPos chestPos2 = new BlockPos(2, 3, 2);
        helper.setBlock(chestPos1, Blocks.CHEST.defaultBlockState());
        helper.setBlock(chestPos2, Blocks.CHEST.defaultBlockState());
        Container chest1 = (Container) helper.getBlockEntity(chestPos1);
        Container chest2 = (Container) helper.getBlockEntity(chestPos2);
        helper.assertTrue(chest1 != null && chest2 != null, "Missing adjacent output chests");

        // Verify GunsmithBenchCore NIJ plate installation & removal on chestplate
        BlockPos benchPos = new BlockPos(1, 3, 1);
        helper.setBlock(benchPos, withFacing(MigRegistriesNeo.GUNSMITH_BENCH.get(), Direction.NORTH));
        GunsmithBenchBlockEntity bench = (GunsmithBenchBlockEntity) helper.getBlockEntity(benchPos);
        helper.assertTrue(bench != null, "Missing GunsmithBenchBlockEntity");
        bench.setItem(GunsmithBenchCore.SLOT_WEAPON, new ItemStack(Items.IRON_CHESTPLATE, 1));
        bench.setItem(GunsmithBenchCore.SLOT_PART, new ItemStack(requireItem("mig:plate_nij_iii"), 1));
        GunsmithBenchCore.OperationResult plateRes = bench.core().installArmorPlate(bench);
        helper.assertTrue(plateRes.success(), "Expected NIJ plate install to succeed, got: " + plateRes.code());
        ArmorPlateData installed = bench.getItem(GunsmithBenchCore.SLOT_WEAPON).get(MigRegistriesNeo.ARMOR_PLATE.get());
        helper.assertTrue(installed != null
                        && ResourceLocation.fromNamespaceAndPath(MigConstants.MOD_ID, "plate_nij_iii").equals(installed.plateId())
                        && installed.integrityBp() == MigConstants.BP_ONE,
                "Expected mig:plate_nij_iii installed on chestplate, got: " + installed);

        Item expectedBarrel = requireItem("mig:barrel_rifle_std");
        helper.succeedWhen(() -> {
            MigPlatform.ports().insertEnergy(energyBe, 50_000L, false);

            boolean pushedToChest = containsItem(chest1, expectedBarrel) || containsItem(chest2, expectedBarrel);
            TemperedFluid remaining = MigPlatform.ports().offerFluid(fluidBe);
            helper.assertTrue(pushedToChest,
                    "Waiting for mig:barrel_rifle_std auto-pushed into adjacent chest [fluid=" + remaining.amount()
                            + ", chest1=" + chest1.getItem(0)
                            + ", chest2=" + chest2.getItem(0)
                            + ", out1=" + outPort1.getItem(0)
                            + ", out2=" + outPort2.getItem(0)
                            + ", energy=" + MigPlatform.ports().extractEnergy(energyBe, 1_000_000L, true) + "]");
            helper.assertTrue(remaining.amount() == 950L,
                    "Expected 50 mB mi:cutting_fluid consumed (950 mB left), got: " + remaining.amount());
        });
    }

    @GameTest(template = "empty_9x9", timeoutTicks = 300)
    public static void nitrationReactorAutoPushAndDossierE2E(GameTestHelper helper) {
        Block casing = requireBlock("mi:machine_casing");
        Block glass = requireBlock("mi:industrial_glass");
        Block itemInPort = requireBlock("mi:item_input_port");
        Block itemOutPort = requireBlock("mi:item_output_port");
        Block fluidInPort = requireBlock("mi:fluid_input_port");
        Block fluidOutPort = requireBlock("mi:fluid_output_port");
        Block energyPort = requireBlock("mi:mv_energy_port");
        Block controller = MigRegistriesNeo.NITRATION_REACTOR_CONTROLLER.get();

        // Build 3x3x4 mig:nitration_reactor facing NORTH at (4, 3, 1); spans X=3..5, Y=2..5, Z=1..3
        for (int z = 1; z <= 3; z++) {
            for (int x = 3; x <= 5; x++) {
                helper.setBlock(new BlockPos(x, 2, z), casing.defaultBlockState());
                helper.setBlock(new BlockPos(x, 5, z), casing.defaultBlockState());
            }
        }
        // Y=3: P@P / W.W / CPC
        helper.setBlock(new BlockPos(5, 3, 1), withFacing(itemInPort, Direction.NORTH));
        helper.setBlock(new BlockPos(4, 3, 1), withFacing(controller, Direction.NORTH));
        helper.setBlock(new BlockPos(3, 3, 1), withFacing(itemOutPort, Direction.WEST));
        helper.setBlock(new BlockPos(5, 3, 2), casing.defaultBlockState());
        helper.destroyBlock(new BlockPos(4, 3, 2));
        helper.setBlock(new BlockPos(3, 3, 2), casing.defaultBlockState());
        helper.setBlock(new BlockPos(5, 3, 3), casing.defaultBlockState());
        helper.setBlock(new BlockPos(4, 3, 3), withFacing(energyPort, Direction.SOUTH));
        helper.setBlock(new BlockPos(3, 3, 3), casing.defaultBlockState());
        // Y=4: CWC / P.P / CWC
        helper.setBlock(new BlockPos(5, 4, 1), casing.defaultBlockState());
        helper.setBlock(new BlockPos(4, 4, 1), glass.defaultBlockState());
        helper.setBlock(new BlockPos(3, 4, 1), casing.defaultBlockState());
        helper.setBlock(new BlockPos(5, 4, 2), withFacing(fluidInPort, Direction.EAST));
        helper.destroyBlock(new BlockPos(4, 4, 2));
        helper.setBlock(new BlockPos(3, 4, 2), withFacing(fluidOutPort, Direction.WEST));
        helper.setBlock(new BlockPos(5, 4, 3), casing.defaultBlockState());
        helper.setBlock(new BlockPos(4, 4, 3), glass.defaultBlockState());
        helper.setBlock(new BlockPos(3, 4, 3), casing.defaultBlockState());
        // Y=5 roof override: CPC / PWP / CCC
        helper.setBlock(new BlockPos(4, 5, 1), withFacing(fluidInPort, Direction.NORTH));
        helper.setBlock(new BlockPos(4, 5, 2), glass.defaultBlockState());

        // Adjacent chest next to item_output_port (3, 3, 1) facing WEST
        BlockPos outChestPos = new BlockPos(2, 3, 1);
        helper.setBlock(outChestPos, Blocks.CHEST.defaultBlockState());
        Container outChest = (Container) helper.getBlockEntity(outChestPos);
        helper.assertTrue(outChest != null, "Missing nitration output chest");

        BlockPos controllerPos = new BlockPos(4, 3, 1);
        Player wrenchPlayer = helper.makeMockPlayer(GameType.SURVIVAL);
        Item wrench = requireItem("mi:wrench");
        ItemStack wrenchStack = new ItemStack(wrench, 1);
        wrenchPlayer.setItemInHand(InteractionHand.MAIN_HAND, wrenchStack);
        BlockPos absControllerPos = helper.absolutePos(controllerPos);
        wrench.useOn(new UseOnContext(
                helper.getLevel(), wrenchPlayer, InteractionHand.MAIN_HAND, wrenchStack,
                new BlockHitResult(Vec3.atCenterOf(absControllerPos), Direction.NORTH, absControllerPos, false)
        ));

        BlockEntity ctrlBe = helper.getBlockEntity(controllerPos);
        helper.assertTrue(ctrlBe != null && "FORMED".equals(readControllerStateName(ctrlBe)),
                "Expected FORMED nitration_reactor, got: " + (ctrlBe == null ? "null" : readControllerStateName(ctrlBe) + " errors=" + readControllerErrors(ctrlBe)));

        // Feed nitrocellulose:4 + smokeless_nitration dossier WITHOUT minecraft:comparator!
        Container inPort = (Container) helper.getBlockEntity(new BlockPos(5, 3, 1));
        helper.assertTrue(inPort != null, "Missing nitration item_input_port");
        inPort.setItem(0, new ItemStack(requireItem("mig:nitrocellulose"), 4));
        ItemStack dossier = new ItemStack(requireItem("mi:technical_dossier"), 1);
        var topicType = MigDataComponents.lookup(MigDataComponents.MI_RESEARCH_TOPIC).orElse(null);
        helper.assertTrue(topicType != null, "Missing mi:research_topic DataComponentType");
        dossier.set(topicType, ResourceLocation.fromNamespaceAndPath(MigConstants.MOD_ID, "smokeless_nitration"));
        inPort.setItem(1, dossier);
        inPort.setChanged();

        BlockEntity causticBe = helper.getBlockEntity(new BlockPos(5, 4, 2));
        BlockEntity waterBe = helper.getBlockEntity(new BlockPos(4, 5, 1));
        BlockEntity steamOutBe = helper.getBlockEntity(new BlockPos(3, 4, 2));
        BlockEntity energyBe = helper.getBlockEntity(new BlockPos(4, 3, 3));
        helper.assertTrue(causticBe != null && waterBe != null && steamOutBe != null && energyBe != null, "Missing nitration fluid/energy ports");

        Fluid causticSoda = requireFluid("mi:caustic_soda");
        Fluid water = requireFluid("minecraft:water");
        long cFill = MigPlatform.ports().receiveFluid(causticBe, new TemperedFluid(causticSoda, 500L, MigConstants.AMBIENT_TEMP_01K), false);
        long wFill = MigPlatform.ports().receiveFluid(waterBe, new TemperedFluid(water, 4_000L, MigConstants.AMBIENT_TEMP_01K), false);
        helper.assertTrue(cFill == 500L && wFill == 4_000L, "Failed filling caustic/water ports: c=" + cFill + " w=" + wFill);

        Item expectedPropellant = requireItem("mig:smokeless_propellant");
        helper.succeedWhen(() -> {
            MigPlatform.ports().insertEnergy(energyBe, 50_000L, false);
            int pushedCount = 0;
            for (int i = 0; i < outChest.getContainerSize(); i++) {
                ItemStack st = outChest.getItem(i);
                if (!st.isEmpty() && st.getItem() == expectedPropellant) {
                    pushedCount += st.getCount();
                }
            }
            TemperedFluid steam = MigPlatform.ports().offerFluid(steamOutBe);
            helper.assertTrue(pushedCount >= 6,
                    "Waiting for smokeless_propellant (no comparator!) auto-pushed into chest, got count="
                            + pushedCount + " steam=" + steam.amount()
                            + " in0=" + inPort.getItem(0)
                            + " energy=" + MigPlatform.ports().extractEnergy(energyBe, 1_000_000L, true));
            helper.assertTrue(!steam.isEmpty() && steam.amount() > 0L,
                    "Expected steam output from water-cooled nitration reactor, got: " + steam);
        });
    }

    @GameTest(template = "empty_9x9", timeoutTicks = 40)
    public static void buckshotNinePelletsBypassInvulnerableTimeE2E(GameTestHelper helper) {
        IronGolem golem = EntityType.IRON_GOLEM.create(helper.getLevel());
        helper.assertTrue(golem != null, "Failed creating IronGolem target");
        golem.setNoAi(true);
        Vec3 targetPos = helper.absolutePos(new BlockPos(4, 2, 6)).getBottomCenter();
        golem.setPos(targetPos.x, targetPos.y, targetPos.z);
        golem.setHealth(golem.getMaxHealth());
        helper.getLevel().addFreshEntity(golem);

        AmmoSpec buck = MigCanonicalCatalog.requireAmmo(MigCanonicalCatalog.AMMO_12GA_BUCK00);
        long startX = Math.round(targetPos.x * 1_000_000.0);
        long startY = Math.round((targetPos.y + 1.4) * 1_000_000.0);
        long startZ = Math.round((targetPos.z - 1.5) * 1_000_000.0);

        List<ExternalBallistics.ProjectileState> pellets = new ArrayList<>(9);
        for (int i = 0; i < 9; i++) {
            pellets.add(new ExternalBallistics.ProjectileState(
                    startX, startY, startZ,
                    0, 0, buck.refVelocityMmS(),
                    buck.bcMilli(), buck.refVelocityMmS(), buck.rhaRefUm(), 0
            ));
        }
        float beforeHp = golem.getHealth();
        MigProjectileTicker.spawn(helper.getLevel(), UUID.randomUUID(), buck, pellets);

        helper.succeedWhen(() -> {
            float dmg = beforeHp - golem.getHealth();
            // Each 00 buck pellet deals ~5.86 HP (torso); 9 simultaneous pellets must deal far more than 1 pellet (~6 HP)
            helper.assertTrue(dmg >= 40.0f,
                    "Expected all 9 buckshot pellets to bypass invulnerableTime (>=40 dmg), got dmg=" + dmg);
        });
    }

    @GameTest(template = "empty_9x9", timeoutTicks = 100)
    public static void modularAttachmentsServicePartsAndWeaponFeelE2E(GameTestHelper helper) {
        // 1. Verify 64 firearms with distinct handling temperaments
        var allWeapons = MigCanonicalCatalog.allWeapons();
        helper.assertTrue(allWeapons.size() == 64, "Expected 64 registered weapons, got " + allWeapons.size());
        Set<String> temperaments = new HashSet<>();
        for (WeaponSpec ws : allWeapons.values()) {
            temperaments.add(ws.handling().temperamentTag());
        }
        helper.assertTrue(temperaments.size() >= 50,
                "Expected >= 50 distinct weapon temperament tags, got " + temperaments.size());

        // 2. Live GunsmithBench rail-adapter mounting, adapter_in_use lock, and PartMeta preservation
        BlockPos benchPos = new BlockPos(1, 3, 1);
        helper.setBlock(benchPos, withFacing(MigRegistriesNeo.GUNSMITH_BENCH.get(), Direction.NORTH));
        GunsmithBenchBlockEntity bench = (GunsmithBenchBlockEntity) helper.getBlockEntity(benchPos);
        helper.assertTrue(bench != null, "Missing GunsmithBenchBlockEntity");

        ItemStack akm = new ItemStack(requireItem("mig:weapon_akm"), 1);
        bench.setItem(GunsmithBenchCore.SLOT_WEAPON, akm);
        bench.setItem(GunsmithBenchCore.SLOT_PART, new ItemStack(requireItem("mig:optic_lpvo_1_8x24"), 1));
        helper.assertTrue(!bench.core().mountAttachment(bench).success(),
                "AKM without 1913 adapter must reject LPVO");

        ItemStack adapter = new ItemStack(requireItem("mig:part_adapter_dovetail_1913"), 1);
        adapter.set(MigRegistriesNeo.PART_WEAR.get(), 1_200);
        bench.setItem(GunsmithBenchCore.SLOT_PART, adapter);
        helper.assertTrue(bench.core().mountAttachment(bench).success(), "AKM must accept dovetail->1913 adapter");

        bench.setItem(GunsmithBenchCore.SLOT_PART, new ItemStack(requireItem("mig:optic_lpvo_1_8x24"), 1));
        helper.assertTrue(bench.core().mountAttachment(bench).success(), "AKM with adapter must accept LPVO");

        GunsmithBenchCore.OperationResult lockRes = bench.core().unmountAttachment(bench, AttachmentSlot.RAIL_ADAPTER);
        helper.assertTrue(!lockRes.success() && "adapter_in_use".equals(lockRes.code()),
                "Removing adapter while LPVO relies on it must fail with adapter_in_use, got: " + lockRes.code());

        helper.assertTrue(bench.core().unmountAttachment(bench, AttachmentSlot.OPTIC).success(),
                "Must unmount LPVO cleanly");
        bench.setItem(GunsmithBenchCore.SLOT_OUTPUT, ItemStack.EMPTY);
        helper.assertTrue(bench.core().unmountAttachment(bench, AttachmentSlot.RAIL_ADAPTER).success(),
                "Must unmount adapter after removing LPVO");
        ItemStack returnedAdapter = bench.getItem(GunsmithBenchCore.SLOT_OUTPUT);
        helper.assertTrue(Integer.valueOf(1_200).equals(returnedAdapter.get(MigRegistriesNeo.PART_WEAR.get())),
                "Adapter round-trip must preserve mig:part_wear=1200");

        // 3. Service-part swapping on M4A1 preserving attachments, optic zero, magazine, and returning old part
        bench.clearContent();
        ItemStack m4 = new ItemStack(requireItem("mig:weapon_m4a1"), 1);
        OpticStateData zeroed = new OpticStateData(2, 400, 7, false);
        MagazineStateData loadedMag = MagazineOps.createFilled(MigCanonicalCatalog.CALIBER_556X45, 30, MigCanonicalCatalog.AMMO_556_M855, 17);
        m4.set(MigRegistriesNeo.OPTIC_STATE.get(), zeroed);
        m4.set(MigRegistriesNeo.MAGAZINE_STATE.get(), loadedMag);
        m4.set(MigRegistriesNeo.ATTACHMENTS.get(), AttachmentsData.EMPTY.withSlot(AttachmentSlot.OPTIC, MigCanonicalCatalog.OPTIC_LPVO_1_8X24));
        m4.set(MigRegistriesNeo.WEAPON_STATE.get(), new WeaponStateData(
                WeaponFsmState.READY, FireMode.SEMI, MigCanonicalCatalog.AMMO_556_M855,
                3_600, 3_500, 1_500, false, 0, 0, FaultType.NONE
        ));
        bench.setItem(GunsmithBenchCore.SLOT_WEAPON, m4);
        bench.setItem(GunsmithBenchCore.SLOT_PART, new ItemStack(requireItem("mig:barrel_rifle_match"), 1));
        helper.assertTrue(bench.core().swapServicePart(bench).success(), "M4A1 barrel swap must succeed");
        ItemStack oldBarrel = bench.getItem(GunsmithBenchCore.SLOT_OUTPUT);
        helper.assertTrue(!oldBarrel.isEmpty() && Integer.valueOf(3_500).equals(oldBarrel.get(MigRegistriesNeo.PART_WEAR.get())),
                "Old barrel returned to SLOT_OUTPUT must retain wear=3500");
        helper.assertTrue(zeroed.equals(m4.get(MigRegistriesNeo.OPTIC_STATE.get())), "Barrel swap must preserve optic zeroing");
        helper.assertTrue(loadedMag.equals(m4.get(MigRegistriesNeo.MAGAZINE_STATE.get())), "Barrel swap must preserve magazine contents");
        helper.assertTrue(MigCanonicalCatalog.OPTIC_LPVO_1_8X24.equals(m4.get(MigRegistriesNeo.ATTACHMENTS.get()).get(AttachmentSlot.OPTIC)),
                "Barrel swap must preserve mounted optic");

        // 4. AN-94 2-round 1800 RPM hyper-burst discharges both rounds in the same tick & VSS-9x39 integral suppression
        WeaponSpec an94 = MigCanonicalCatalog.requireWeapon(ResourceLocation.fromNamespaceAndPath("mig", "weapon_an94_hb"));
        ResourceLocation ammo545 = ResourceLocation.fromNamespaceAndPath("mig", "ammo_545x39_ps");
        WeaponStateData anReady = new WeaponStateData(
                WeaponFsmState.READY, FireMode.BURST, ammo545,
                MigConstants.AMBIENT_TEMP_01K, 0, 0, false, 0, 0, FaultType.NONE
        );
        MagazineStateData anMag = MagazineOps.createFilled(an94.caliberId(), 30, ammo545, 5);
        WeaponFireCoordinator.FireResolution b1 = WeaponFireCoordinator.resolveFire(
                1, 0, an94, anReady, HiddenFaultData.NONE, anMag,
                OpticStateData.DEFAULT, AttachmentsData.EMPTY, ServicePartsData.EMPTY,
                new C2SFirePacket(1, 0, 0, 0, false), 0, 1_620_000L, 0, 2_000_000L,
                MigConstants.AMBIENT_TEMP_01K, 8, 100L, 9_999, 1L, false
        );
        helper.assertTrue(b1.shotFired() && b1.spawnedProjectiles().size() == 2 && b1.fsmResult().state().burstRemaining() == 0,
                "AN-94 1800 RPM hyper-burst must discharge both rounds on tick 0, got projectiles="
                        + b1.spawnedProjectiles().size() + " burstRem=" + b1.fsmResult().state().burstRemaining());
        helper.assertTrue(b1.fsmResult().magazine().count() == 4,
                "AN-94 hyper-burst must consume 1 mag round (plus chambered round), got count=" + b1.fsmResult().magazine().count());

        WeaponSpec vss = MigCanonicalCatalog.requireWeapon(ResourceLocation.fromNamespaceAndPath("mig", "weapon_vss_9x39"));
        int vssSoundBp = WeaponFireCoordinator.computeEffectiveSoundModBp(vss, MigCanonicalCatalog.AttachmentModifiers.IDENTITY);
        helper.assertTrue(vssSoundBp < WeaponFireCoordinator.SUPPRESSED_SOUND_THRESHOLD_BP,
                "VSS-9x39 must be integrally suppressed out of the box, got soundModBp=" + vssSoundBp);

        helper.succeed();
    }

    @GameTest(template = "empty_9x9", timeoutTicks = 100)
    public static void liveServerWeaponHandlerBurstCookOffAndMagSyncE2E(GameTestHelper helper) {
        ServerPlayer shooter = FakePlayerFactory.get(
                helper.getLevel(),
                new GameProfile(UUID.randomUUID(), "mig_live_tester")
        );
        shooter.getInventory().clearContent();
        shooter.setPos(helper.absolutePos(new BlockPos(4, 2, 4)).getCenter());

        // 1. Live AN-94 1800 RPM hyper-burst persisted deterministically through MigServerWeaponHandler.handleFireWithRoll
        ResourceLocation anId = ResourceLocation.fromNamespaceAndPath("mig", "weapon_an94_hb");
        ResourceLocation ammo545 = ResourceLocation.fromNamespaceAndPath("mig", "ammo_545x39_ps");
        ItemStack an94 = new ItemStack(requireItem(anId.toString()), 1);
        an94.set(MigRegistriesNeo.WEAPON_STATE.get(), new WeaponStateData(
                WeaponFsmState.READY, FireMode.BURST, ammo545,
                MigConstants.AMBIENT_TEMP_01K, 0, 0, false, 0, 0, FaultType.NONE
        ));
        an94.set(MigRegistriesNeo.ATTACHMENTS.get(), AttachmentsData.EMPTY.withSlot(
                AttachmentSlot.MAGAZINE, ResourceLocation.fromNamespaceAndPath("mig", "mag_545_30")));
        an94.set(MigRegistriesNeo.MAGAZINE_STATE.get(),
                MagazineOps.createFilled(MigCanonicalCatalog.CALIBER_545X39, 30, ammo545, 5));
        shooter.setItemInHand(InteractionHand.MAIN_HAND, an94);

        MigServerWeaponHandler.handleFireWithRoll(shooter, new C2SFirePacket(1, 0, 0, 0, false), 9_999);
        WeaponStateData afterBurst = an94.get(MigRegistriesNeo.WEAPON_STATE.get());
        MagazineStateData anMagAfter = an94.get(MigRegistriesNeo.MAGAZINE_STATE.get());
        helper.assertTrue(afterBurst != null && afterBurst.burstRemaining() == 0,
                "Live handleFireWithRoll on AN-94 1800 RPM BURST must finish both rounds in tick 0, got: " + afterBurst);
        helper.assertTrue(anMagAfter != null && anMagAfter.count() == 4,
                "Live AN-94 hyper-burst must pop & fire round 2 (4 remaining in mag), got: " + anMagAfter);

        // 2. Live reload from mounted 60-rd drum to 30-rd mag must update ATTACHMENTS.MAGAZINE (no drum dupe!)
        shooter.getInventory().clearContent();
        ItemStack m4 = new ItemStack(requireItem("mig:weapon_m4a1"), 1);
        ResourceLocation drumId = ResourceLocation.fromNamespaceAndPath("mig", "mag_556_60_drum");
        ResourceLocation mag30Id = MigCanonicalCatalog.PART_MAG_M4A1_30;
        m4.set(MigRegistriesNeo.WEAPON_STATE.get(), new WeaponStateData(
                WeaponFsmState.READY, FireMode.SEMI, MigCanonicalCatalog.AMMO_556_M855,
                MigConstants.AMBIENT_TEMP_01K, 0, 0, false, 0, 0, FaultType.NONE
        ));
        m4.set(MigRegistriesNeo.ATTACHMENTS.get(), AttachmentsData.EMPTY.withSlot(AttachmentSlot.MAGAZINE, drumId));
        m4.set(MigRegistriesNeo.MAGAZINE_STATE.get(),
                MagazineOps.createFilled(MigCanonicalCatalog.CALIBER_556X45, 60, MigCanonicalCatalog.AMMO_556_M855, 10));
        shooter.setItemInHand(InteractionHand.MAIN_HAND, m4);

        ItemStack invMag30 = new ItemStack(requireItem(mag30Id.toString()), 1);
        invMag30.set(MigRegistriesNeo.MAGAZINE_STATE.get(),
                MagazineOps.createFilled(MigCanonicalCatalog.CALIBER_556X45, 30, MigCanonicalCatalog.AMMO_556_M855A1, 30));
        shooter.getInventory().add(invMag30);

        MigServerWeaponHandler.handleReload(shooter, new C2SReloadPacket(2, C2SReloadPacket.ReloadOp.TAC_RELOAD));
        AttachmentsData m4Att = m4.get(MigRegistriesNeo.ATTACHMENTS.get());
        helper.assertTrue(m4Att != null && mag30Id.equals(m4Att.get(AttachmentSlot.MAGAZINE)),
                "Live reload must update ATTACHMENTS.MAGAZINE to inserted mag_m4a1_30 (anti-dupe), got: " + m4Att);
        helper.assertTrue(containsItem(shooter.getInventory(), requireItem(drumId.toString())),
                "Ejected 60-round drum must be returned to player inventory");

        // 3a. Negative anti-dupe test: ejecting unmounted M40A5 magazine must return NOTHING
        shooter.getInventory().clearContent();
        ItemStack m40Unmounted = new ItemStack(requireItem("mig:weapon_m40a5_bolt"), 1);
        MagazineStateData mag5 = MagazineOps.createFilled(MigCanonicalCatalog.CALIBER_762X51, 5, MigCanonicalCatalog.AMMO_762X51_M118, 4);
        m40Unmounted.set(MigRegistriesNeo.MAGAZINE_STATE.get(), mag5);
        m40Unmounted.set(MigRegistriesNeo.ATTACHMENTS.get(), AttachmentsData.EMPTY);
        m40Unmounted.set(MigRegistriesNeo.WEAPON_STATE.get(), WeaponStateData.DEFAULT);
        shooter.setItemInHand(InteractionHand.MAIN_HAND, m40Unmounted);

        MigServerWeaponHandler.handleMagOp(shooter, new C2SMagOpPacket(3, C2SMagOpPacket.MagOp.EJECT_MAG));
        Item expectedMag5 = requireItem("mig:mag_762x51_5");
        helper.assertTrue(!containsItem(shooter.getInventory(), expectedMag5),
                "Unmounted M40A5 eject MUST NOT conjure a free mig:mag_762x51_5");

        // 3b. Positive test: live M40A5 with real mounted mig:mag_762x51_5 ejects it with all 4 rounds intact
        ItemStack m40 = new ItemStack(requireItem("mig:weapon_m40a5_bolt"), 1);
        m40.set(MigRegistriesNeo.ATTACHMENTS.get(), AttachmentsData.EMPTY.withSlot(
                AttachmentSlot.MAGAZINE, ResourceLocation.fromNamespaceAndPath("mig", "mag_762x51_5")));
        m40.set(MigRegistriesNeo.MAGAZINE_STATE.get(), mag5);
        m40.set(MigRegistriesNeo.WEAPON_STATE.get(), WeaponStateData.DEFAULT);
        shooter.setItemInHand(InteractionHand.MAIN_HAND, m40);

        MigServerWeaponHandler.handleMagOp(shooter, new C2SMagOpPacket(4, C2SMagOpPacket.MagOp.EJECT_MAG));
        ItemStack returnedMag5 = ItemStack.EMPTY;
        for (int i = 0; i < shooter.getInventory().getContainerSize(); i++) {
            ItemStack st = shooter.getInventory().getItem(i);
            if (!st.isEmpty() && st.getItem() == expectedMag5) {
                returnedMag5 = st;
                break;
            }
        }
        helper.assertTrue(!returnedMag5.isEmpty() && mag5.equals(returnedMag5.get(MigRegistriesNeo.MAGAZINE_STATE.get())),
                "Ejecting M40A5 mag must return mig:mag_762x51_5 with all 4 rounds intact, got: " + returnedMag5);
        AttachmentsData m40After = m40.get(MigRegistriesNeo.ATTACHMENTS.get());
        helper.assertTrue(m40After == null || m40After.get(AttachmentSlot.MAGAZINE) == null,
                "Ejecting M40A5 mag must clear ATTACHMENTS.MAGAZINE");

        // 4. Live closed-bolt cook-off persists cookOffTicks on server ItemStack and discharges
        ItemStack hotM4 = new ItemStack(requireItem("mig:weapon_m4a1"), 1);
        hotM4.set(MigRegistriesNeo.WEAPON_STATE.get(), new WeaponStateData(
                WeaponFsmState.READY, FireMode.SEMI, MigCanonicalCatalog.AMMO_556_M855,
                6_000, 0, 0, false, 0, 0, FaultType.NONE
        ));
        hotM4.set(MigRegistriesNeo.MAGAZINE_STATE.get(), MagazineOps.createEmpty(MigCanonicalCatalog.CALIBER_556X45, 30));
        shooter.setItemInHand(InteractionHand.MAIN_HAND, hotM4);

        MigServerWeaponHandler.tickPlayerWithRoll(shooter, 9_999);
        WeaponStateData armed = hotM4.get(MigRegistriesNeo.WEAPON_STATE.get());
        helper.assertTrue(armed != null && armed.cookOffTicks() > 0,
                "Hot closed-bolt M4A1 must persist cookOffTicks > 0 on server ItemStack, got: " + armed);
        boolean cookedOff = false;
        for (int t = 0; t < 65; t++) {
            MigServerWeaponHandler.tickPlayerWithRoll(shooter, 9_999);
            WeaponStateData cur = hotM4.get(MigRegistriesNeo.WEAPON_STATE.get());
            if (cur != null && !cur.hasChamberedRound()) {
                cookedOff = true;
                break;
            }
        }
        helper.assertTrue(cookedOff, "Hot closed-bolt M4A1 must discharge chambered round via cook-off");

        helper.succeed();
    }

    @GameTest(template = "empty_9x9", timeoutTicks = 100)
    public static void ak12Ak15Qbz191Qbu191And58x42E2E(GameTestHelper helper) {
        BlockPos benchPos = new BlockPos(1, 3, 1);
        helper.setBlock(benchPos, withFacing(MigRegistriesNeo.GUNSMITH_BENCH.get(), Direction.NORTH));
        GunsmithBenchBlockEntity bench = (GunsmithBenchBlockEntity) helper.getBlockEntity(benchPos);
        helper.assertTrue(bench != null, "Missing GunsmithBenchBlockEntity");

        var topicType = MigDataComponents.lookup(MigDataComponents.MI_RESEARCH_TOPIC).orElse(null);
        helper.assertTrue(topicType != null, "Missing mi:research_topic DataComponentType");
        ItemStack matchDossier = new ItemStack(requireItem("mi:technical_dossier"), 1);
        matchDossier.set(topicType, ResourceLocation.fromNamespaceAndPath(MigConstants.MOD_ID, "match_rifling"));

        // 1. Live GunsmithBench assembly of QBZ-191 and QBU-191 with non-consumed match_rifling dossier
        for (var weaponId : List.of(MigCanonicalCatalog.WEAPON_QBZ191, MigCanonicalCatalog.WEAPON_QBU191)) {
            bench.clearContent();
            GunsmithBenchCore.BenchRecipe recipe = GunsmithBenchCore.WEAPON_RECIPES.get(weaponId);
            helper.assertTrue(recipe != null && recipe.inputs().size() <= 7,
                    "Missing or oversized recipe for " + weaponId);
            for (int i = 0; i < recipe.inputs().size(); i++) {
                var req = recipe.inputs().get(i);
                bench.setItem(i, new ItemStack(requireItem(req.itemId().toString()), req.count()));
            }
            bench.setItem(7, matchDossier.copy());
            GunsmithBenchCore.OperationResult res = bench.core().assembleWeapon(bench, weaponId);
            helper.assertTrue(res.success(), "Live GunsmithBench assembly failed for " + weaponId + ": " + res.code());
            helper.assertTrue(!bench.getItem(7).isEmpty(), "match_rifling dossier must remain unconsumed for " + weaponId);
        }

        // 2. Live 5.8x42mm attachment mounting, drum swap, and cross-caliber rejection on QBZ-191 & QBU-191
        ItemStack qbz = bench.getItem(GunsmithBenchCore.SLOT_OUTPUT);
        helper.assertTrue(qbz.getItem() == requireItem("mig:weapon_qbu191"),
                "Expected QBU-191 in SLOT_OUTPUT, got " + qbz);
        ItemStack qbzRifle = new ItemStack(requireItem("mig:weapon_qbz191"), 1);
        qbzRifle.set(MigRegistriesNeo.ATTACHMENTS.get(), AttachmentsData.EMPTY.withSlot(
                AttachmentSlot.MAGAZINE, MigCanonicalCatalog.PART_MAG_58X42_30));
        qbzRifle.set(MigRegistriesNeo.MAGAZINE_STATE.get(),
                MagazineOps.createEmpty(MigCanonicalCatalog.CALIBER_58X42, 30));

        bench.clearContent();
        bench.setItem(GunsmithBenchCore.SLOT_WEAPON, qbzRifle);
        bench.setItem(GunsmithBenchCore.SLOT_PART, new ItemStack(requireItem("mig:part_muzzle_brake_58"), 1));
        helper.assertTrue(bench.core().mountAttachment(bench).success(), "QBZ-191 must mount 5.8x42 brake");
        bench.setItem(GunsmithBenchCore.SLOT_PART, new ItemStack(requireItem("mig:part_suppressor_rifle"), 1));
        helper.assertTrue(bench.core().mountAttachment(bench).success(), "QBZ-191 must mount rifle suppressor");
        bench.setItem(GunsmithBenchCore.SLOT_OUTPUT, ItemStack.EMPTY);
        bench.setItem(GunsmithBenchCore.SLOT_PART, new ItemStack(requireItem("mig:part_heavy_bipod"), 1));
        helper.assertTrue(bench.core().mountAttachment(bench).success(), "QBZ-191 must mount heavy bipod");
        bench.setItem(GunsmithBenchCore.SLOT_PART, new ItemStack(requireItem("mig:part_stock_precision"), 1));
        helper.assertTrue(bench.core().mountAttachment(bench).success(), "QBZ-191 must mount precision stock");
        bench.setItem(GunsmithBenchCore.SLOT_PART, new ItemStack(requireItem("mig:optic_lpvo_1_8x24"), 1));
        helper.assertTrue(bench.core().mountAttachment(bench).success(), "QBZ-191 must mount LPVO");

        ItemStack drum75 = new ItemStack(requireItem("mig:mag_58x42_75_drum"), 1);
        drum75.set(MigRegistriesNeo.MAGAZINE_STATE.get(),
                MagazineOps.createFilled(MigCanonicalCatalog.CALIBER_58X42, 75, MigCanonicalCatalog.AMMO_58X42_DBP10, 50));
        bench.setItem(GunsmithBenchCore.SLOT_PART, drum75);
        helper.assertTrue(bench.core().mountAttachment(bench).success(), "QBZ-191 must mount 5.8x42 75-rd drum");
        helper.assertTrue(bench.getItem(GunsmithBenchCore.SLOT_OUTPUT).getItem() == requireItem("mig:mag_58x42_30"),
                "Mounting 75-rd drum must displace default 30-rd 5.8x42 magazine");

        bench.setItem(GunsmithBenchCore.SLOT_OUTPUT, ItemStack.EMPTY);
        bench.setItem(GunsmithBenchCore.SLOT_PART, new ItemStack(requireItem("mig:mag_545_30"), 1));
        helper.assertTrue(!bench.core().mountAttachment(bench).success(),
                "QBZ-191 must reject 5.45x39 magazine");

        bench.setItem(GunsmithBenchCore.SLOT_WEAPON, new ItemStack(requireItem("mig:weapon_ak12"), 1));
        bench.setItem(GunsmithBenchCore.SLOT_PART, new ItemStack(requireItem("mig:mag_58x42_30"), 1));
        helper.assertTrue(!bench.core().mountAttachment(bench).success(),
                "AK-12 must reject 5.8x42 magazine");

        bench.setItem(GunsmithBenchCore.SLOT_WEAPON, new ItemStack(requireItem("mig:weapon_ak15"), 1));
        bench.setItem(GunsmithBenchCore.SLOT_PART, new ItemStack(requireItem("mig:part_muzzle_brake_58"), 1));
        helper.assertTrue(!bench.core().mountAttachment(bench).success(),
                "AK-15 must reject 5.8x42 muzzle brake");

        // 3. Live server firing & reloading for AK-12, AK-15, QBZ-191, QBU-191
        ServerPlayer shooter = FakePlayerFactory.get(
                helper.getLevel(),
                new GameProfile(UUID.randomUUID(), "mig_191_ak_tester")
        );
        shooter.setPos(helper.absolutePos(new BlockPos(4, 2, 4)).getCenter());

        for (Object[] burstSpec : List.of(
                new Object[]{"mig:weapon_ak12", MigCanonicalCatalog.CALIBER_545X39, "mig:ammo_545x39_ps", "mig:mag_545_30"},
                new Object[]{"mig:weapon_ak15", MigCanonicalCatalog.CALIBER_762X39, "mig:ammo_762x39_ps", "mig:mag_akm_30"}
        )) {
            shooter.getInventory().clearContent();
            ResourceLocation calId = (ResourceLocation) burstSpec[1];
            ResourceLocation ammoId = ResourceLocation.parse((String) burstSpec[2]);
            ItemStack rifle = new ItemStack(requireItem((String) burstSpec[0]), 1);
            rifle.set(MigRegistriesNeo.WEAPON_STATE.get(), new WeaponStateData(
                    WeaponFsmState.READY, FireMode.BURST, ammoId,
                    MigConstants.AMBIENT_TEMP_01K, 0, 0, false, 0, 0, FaultType.NONE
            ));
            rifle.set(MigRegistriesNeo.ATTACHMENTS.get(), AttachmentsData.EMPTY.withSlot(
                    AttachmentSlot.MAGAZINE, ResourceLocation.parse((String) burstSpec[3])));
            rifle.set(MigRegistriesNeo.MAGAZINE_STATE.get(), MagazineOps.createFilled(calId, 30, ammoId, 10));
            shooter.setItemInHand(InteractionHand.MAIN_HAND, rifle);

            MigServerWeaponHandler.handleFireWithRoll(shooter, new C2SFirePacket(1, 0, 0, 0, false), 9_999);
            WeaponStateData mid = rifle.get(MigRegistriesNeo.WEAPON_STATE.get());
            helper.assertTrue(mid != null && mid.burstRemaining() == 1,
                    burstSpec[0] + " 2-rd BURST must queue 1 follow-up round, got: " + mid);
            for (int t = 0; t < 6; t++) {
                MigServerWeaponHandler.tickPlayerWithRoll(shooter, 9_999);
            }
            WeaponStateData done = rifle.get(MigRegistriesNeo.WEAPON_STATE.get());
            MagazineStateData magDone = rifle.get(MigRegistriesNeo.MAGAZINE_STATE.get());
            helper.assertTrue(done != null && done.burstRemaining() == 0,
                    burstSpec[0] + " 2-rd BURST must finish within 6 ticks, got: " + done);
            helper.assertTrue(magDone != null && magDone.count() == 8,
                    burstSpec[0] + " 2-rd BURST must leave 8 rounds in mag (10 -> 8 after 2 shots + chambering), got: " + magDone);
        }

        // QBZ-191 live 5.8x42mm firing + reload to 75-rd drum
        shooter.getInventory().clearContent();
        ItemStack qbzLive = new ItemStack(requireItem("mig:weapon_qbz191"), 1);
        qbzLive.set(MigRegistriesNeo.WEAPON_STATE.get(), new WeaponStateData(
                WeaponFsmState.READY, FireMode.AUTO, MigCanonicalCatalog.AMMO_58X42_DBP10,
                MigConstants.AMBIENT_TEMP_01K, 0, 0, false, 0, 0, FaultType.NONE
        ));
        qbzLive.set(MigRegistriesNeo.ATTACHMENTS.get(), AttachmentsData.EMPTY.withSlot(
                AttachmentSlot.MAGAZINE, MigCanonicalCatalog.PART_MAG_58X42_30));
        qbzLive.set(MigRegistriesNeo.MAGAZINE_STATE.get(),
                MagazineOps.createFilled(MigCanonicalCatalog.CALIBER_58X42, 30, MigCanonicalCatalog.AMMO_58X42_DBP10, 15));
        shooter.setItemInHand(InteractionHand.MAIN_HAND, qbzLive);
        MigServerWeaponHandler.handleFireWithRoll(shooter, new C2SFirePacket(2, 0, 0, 0, false), 9_999);
        for (int t = 0; t < 4; t++) {
            MigServerWeaponHandler.tickPlayerWithRoll(shooter, 9_999);
        }
        MagazineStateData qbzMagAfterFire = qbzLive.get(MigRegistriesNeo.MAGAZINE_STATE.get());
        helper.assertTrue(qbzMagAfterFire != null && qbzMagAfterFire.count() == 14,
                "QBZ-191 live fire must cycle next DBP10 round (14 left in mag), got: " + qbzMagAfterFire);

        ItemStack invDrum = new ItemStack(requireItem("mig:mag_58x42_75_drum"), 1);
        invDrum.set(MigRegistriesNeo.MAGAZINE_STATE.get(),
                MagazineOps.createFilled(MigCanonicalCatalog.CALIBER_58X42, 75, MigCanonicalCatalog.AMMO_58X42_AP, 75));
        shooter.getInventory().add(invDrum);
        MigServerWeaponHandler.handleReload(shooter, new C2SReloadPacket(3, C2SReloadPacket.ReloadOp.TAC_RELOAD));
        AttachmentsData qbzAttAfter = qbzLive.get(MigRegistriesNeo.ATTACHMENTS.get());
        helper.assertTrue(qbzAttAfter != null && MigCanonicalCatalog.PART_MAG_58X42_75_DRUM.equals(qbzAttAfter.get(AttachmentSlot.MAGAZINE)),
                "QBZ-191 reload must update ATTACHMENTS.MAGAZINE to 75-rd drum, got: " + qbzAttAfter);
        helper.assertTrue(containsItem(shooter.getInventory(), requireItem("mig:mag_58x42_30")),
                "QBZ-191 reload must return previous 30-rd magazine to inventory");

        // QBU-191 DMR live suppressed firing & 945 m/s DBP10 ballistics
        WeaponSpec qbuSpec = MigCanonicalCatalog.requireWeapon(MigCanonicalCatalog.WEAPON_QBU191);
        AttachmentsData qbuSupAtt = AttachmentsData.EMPTY
                .withSlot(AttachmentSlot.MAGAZINE, MigCanonicalCatalog.PART_MAG_58X42_20)
                .withSlot(AttachmentSlot.MUZZLE, MigCanonicalCatalog.PART_SUPPRESSOR_RIFLE);
        WeaponFireCoordinator.FireResolution qbuRes = WeaponFireCoordinator.resolveFire(
                1, 0, qbuSpec,
                new WeaponStateData(WeaponFsmState.READY, FireMode.SEMI, MigCanonicalCatalog.AMMO_58X42_DBP10,
                        MigConstants.AMBIENT_TEMP_01K, 0, 0, false, 0, 0, FaultType.NONE),
                HiddenFaultData.NONE,
                MagazineOps.createFilled(MigCanonicalCatalog.CALIBER_58X42, 20, MigCanonicalCatalog.AMMO_58X42_DBP10, 10),
                OpticStateData.DEFAULT, qbuSupAtt, ServicePartsData.EMPTY,
                new C2SFirePacket(4, 0, 0, 0, false), 0L, 1_620_000L, 0L, 2_000_000L,
                MigConstants.AMBIENT_TEMP_01K, 8, 200L, 9_999, 1L, false
        );
        helper.assertTrue(qbuRes.shotFired() && qbuRes.suppressed(),
                "Suppressed QBU-191 must fire and report suppressed=true");
        helper.assertTrue(qbuRes.internalSolution() != null && qbuRes.internalSolution().muzzleVelocityMmS() == 945_000,
                "QBU-191 508mm barrel must yield 945 m/s nominal DBP10 velocity, got: " + qbuRes.internalSolution());

        helper.succeed();
    }

    private static boolean containsItem(Container container, Item item) {
        for (int i = 0; i < container.getContainerSize(); i++) {
            ItemStack s = container.getItem(i);
            if (!s.isEmpty() && s.getItem() == item) {
                return true;
            }
        }
        return false;
    }

    private static void collectProcessOutputs(Recipe<?> recipe, Set<Item> out) {
        try {
            Method m = recipe.getClass().getMethod("itemOutputs");
            Object listObj = m.invoke(recipe);
            if (listObj instanceof List<?> list) {
                for (Object itemOut : list) {
                    Method resMethod = itemOut.getClass().getMethod("result");
                    Object stackObj = resMethod.invoke(itemOut);
                    if (stackObj instanceof ItemStack stack && !stack.isEmpty()) {
                        out.add(stack.getItem());
                    }
                }
            }
        } catch (ReflectiveOperationException ignored) {
            // Non-ProcessRecipe
        }
    }

    private static Method resolveMiMaterialLookup() {
        try {
            Class<?> cls = Class.forName("io.github.muxue1230.mi.material.MaterialCatalogue");
            return cls.getMethod("lookup", ResourceLocation.class);
        } catch (ReflectiveOperationException e) {
            return null;
        }
    }

    private static String readControllerStateName(BlockEntity ctrlBe) {
        try {
            Object state = ctrlBe.getClass().getMethod("state").invoke(ctrlBe);
            return String.valueOf(state);
        } catch (ReflectiveOperationException e) {
            return "ERROR:" + e.getMessage();
        }
    }

    private static String readControllerErrors(BlockEntity ctrlBe) {
        try {
            Object errs = ctrlBe.getClass().getMethod("lastErrors").invoke(ctrlBe);
            return String.valueOf(errs);
        } catch (ReflectiveOperationException e) {
            return "ERROR:" + e.getMessage();
        }
    }

    private static BlockState withFacing(Block block, Direction dir) {
        BlockState def = block.defaultBlockState();
        if (def.hasProperty(HorizontalDirectionalBlock.FACING)) {
            return def.setValue(HorizontalDirectionalBlock.FACING, dir);
        }
        return def;
    }

    private static Block requireBlock(String id) {
        return BuiltInRegistries.BLOCK.getOptional(ResourceLocation.parse(id))
                .orElseThrow(() -> new IllegalStateException("Missing block: " + id));
    }

    private static Item requireItem(String id) {
        return BuiltInRegistries.ITEM.getOptional(ResourceLocation.parse(id))
                .orElseThrow(() -> new IllegalStateException("Missing item: " + id));
    }

    private static Fluid requireFluid(String id) {
        return BuiltInRegistries.FLUID.getOptional(ResourceLocation.parse(id))
                .orElseThrow(() -> new IllegalStateException("Missing fluid: " + id));
    }
}
