package io.github.muxue1230.mig.neoforge.gametest;

import io.github.muxue1230.mi.api.fluid.TemperedFluid;
import io.github.muxue1230.mig.api.MigConstants;
import io.github.muxue1230.mig.api.component.ArmorPlateData;
import io.github.muxue1230.mig.api.component.AttachmentsData;
import io.github.muxue1230.mig.api.component.HiddenFaultData;
import io.github.muxue1230.mig.api.component.InstalledServicePart;
import io.github.muxue1230.mig.api.component.MagazineStateData;
import io.github.muxue1230.mig.api.component.OpticStateData;
import io.github.muxue1230.mig.api.component.ServicePartsData;
import io.github.muxue1230.mig.api.component.WeaponStateData;
import io.github.muxue1230.mig.api.network.C2SClearStepPacket;
import io.github.muxue1230.mig.api.network.C2SFirePacket;
import io.github.muxue1230.mig.api.network.C2SMagOpPacket;
import io.github.muxue1230.mig.api.network.C2SReloadPacket;
import io.github.muxue1230.mig.api.network.S2CWeaponSyncPacket;
import io.github.muxue1230.mig.api.spec.AmmoSpec;
import io.github.muxue1230.mig.api.spec.AttachmentSlot;
import io.github.muxue1230.mig.api.spec.FireMode;
import io.github.muxue1230.mig.api.spec.ServicePartSlot;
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
import io.github.muxue1230.mig.neoforge.item.MigWeaponItem;
import io.github.muxue1230.mig.neoforge.menu.GunsmithBenchMenu;
import io.github.muxue1230.mig.neoforge.registry.MigRegistriesNeo;
import io.github.muxue1230.mig.neoforge.server.MigProjectileTicker;
import io.github.muxue1230.mig.neoforge.server.MigServerWeaponHandler;
import io.github.muxue1230.mig.platform.MigPlatform;
import io.github.muxue1230.mig.weapon.catalog.MigCanonicalCatalog;
import io.github.muxue1230.mig.weapon.mag.MagazineOps;
import io.github.muxue1230.mig.weapon.service.WeaponFireCoordinator;
import com.mojang.authlib.GameProfile;
import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.NonNullList;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.entity.EquipmentSlot;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.common.util.FakePlayerFactory;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.UUID;
import net.minecraft.world.Container;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.IronGolem;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerSynchronizer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.TooltipFlag;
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

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.ParameterizedType;
import java.lang.reflect.Type;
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

    @GameTest(template = "empty_9x9", timeoutTicks = 80)
    public static void faultClearanceDiscardsRoundsAndPreventsOpenBoltDuplicationE2E(GameTestHelper helper) {
        DamageableFakePlayer player = new DamageableFakePlayer(helper.getLevel(), "mig_fault_clear_tester");
        player.setPos(helper.absolutePos(new BlockPos(4, 2, 4)).getCenter());
        Item ammo556Item = requireItem("mig:ammo_556_m855");
        Item ammo762Item = requireItem("mig:ammo_762x51_m80");

        // 1. Closed-bolt M4A1 simple faults (MISFIRE, STOVEPIPE, FAILURE_TO_FEED, FTE, SQUIB_LOAD) discard round
        //    (0 returned to inventory) and advance mag.count() 10 -> 9 on re-chamber.
        for (FaultType ft : List.of(FaultType.MISFIRE, FaultType.STOVEPIPE, FaultType.FAILURE_TO_FEED, FaultType.FTE, FaultType.SQUIB_LOAD)) {
            player.getInventory().clearContent();
            ItemStack m4 = new ItemStack(requireItem("mig:weapon_m4a1"), 1);
            WeaponFsmState initialFsm = ft == FaultType.SQUIB_LOAD ? WeaponFsmState.READY : WeaponFsmState.FAULTED;
            m4.set(MigRegistriesNeo.WEAPON_STATE.get(), new WeaponStateData(
                    initialFsm, FireMode.AUTO, MigCanonicalCatalog.AMMO_556_M855,
                    MigConstants.AMBIENT_TEMP_01K, 0, 0, false, 0, 0, FaultType.NONE
            ));
            m4.set(MigRegistriesNeo.HIDDEN_FAULTS.get(), new HiddenFaultData(ft, 0, 10L));
            m4.set(MigRegistriesNeo.ATTACHMENTS.get(), AttachmentsData.EMPTY.withSlot(AttachmentSlot.MAGAZINE, MigCanonicalCatalog.PART_MAG_M4A1_30));
            m4.set(MigRegistriesNeo.MAGAZINE_STATE.get(),
                    MagazineOps.createFilled(MigCanonicalCatalog.CALIBER_556X45, 30, MigCanonicalCatalog.AMMO_556_M855, 10));
            player.setItemInHand(InteractionHand.MAIN_HAND, m4);

            MigServerWeaponHandler.handleClearStep(player, new C2SClearStepPacket(1, C2SClearStepPacket.ClearOp.RACK_OR_CLEAR));
            HiddenFaultData afterFault = m4.get(MigRegistriesNeo.HIDDEN_FAULTS.get());
            helper.assertTrue(afterFault == null || !afterFault.isFaulted(),
                    ft + " must clear via RACK_OR_CLEAR, got: " + afterFault);
            helper.assertTrue(!containsItem(player.getInventory(), ammo556Item),
                    "Clearing " + ft + " must discard dud/jammed round instead of returning ammo to inventory");
            helper.assertTrue(m4.get(MigRegistriesNeo.MAGAZINE_STATE.get()).count() == 9,
                    "Clearing closed-bolt " + ft + " must pop 1 replacement round (10 -> 9), got: "
                            + m4.get(MigRegistriesNeo.MAGAZINE_STATE.get()).count());
        }

        // 2. Closed-bolt M4A1 DOUBLE_FEED 4-step clearance (Alt+R -> G -> R -> G) discards jammed round
        //    Cover both empty-mag (count == 0 -> post-Step-4 count == 0) and full-mag (count == 30 -> post-Step-4 count == 29)
        for (int magCount : new int[]{0, 30}) {
            player.getInventory().clearContent();
            ItemStack dfM4 = new ItemStack(requireItem("mig:weapon_m4a1"), 1);
            dfM4.set(MigRegistriesNeo.WEAPON_STATE.get(), new WeaponStateData(
                    WeaponFsmState.FAULTED, FireMode.AUTO, MigCanonicalCatalog.AMMO_556_M855,
                    MigConstants.AMBIENT_TEMP_01K, 0, 0, false, 0, 0, FaultType.NONE
            ));
            dfM4.set(MigRegistriesNeo.HIDDEN_FAULTS.get(), new HiddenFaultData(FaultType.DOUBLE_FEED, 0, 20L));
            dfM4.set(MigRegistriesNeo.ATTACHMENTS.get(), AttachmentsData.EMPTY.withSlot(AttachmentSlot.MAGAZINE, MigCanonicalCatalog.PART_MAG_M4A1_30));
            dfM4.set(MigRegistriesNeo.MAGAZINE_STATE.get(),
                    MagazineOps.createFilled(MigCanonicalCatalog.CALIBER_556X45, 30, MigCanonicalCatalog.AMMO_556_M855, magCount));
            player.setItemInHand(InteractionHand.MAIN_HAND, dfM4);

            MigServerWeaponHandler.handleReload(player, new C2SReloadPacket(2, C2SReloadPacket.ReloadOp.BOLT_LOCK));
            MigServerWeaponHandler.handleMagOp(player, new C2SMagOpPacket(3, C2SMagOpPacket.MagOp.STRIP_OR_INSERT));
            MigServerWeaponHandler.handleClearStep(player, new C2SClearStepPacket(4, C2SClearStepPacket.ClearOp.RACK_OR_CLEAR));
            helper.assertTrue(!containsItem(player.getInventory(), ammo556Item),
                    "DOUBLE_FEED Step 3 rack (magCount=" + magCount + ") must discard jammed round without returning ammo");
            MigServerWeaponHandler.handleMagOp(player, new C2SMagOpPacket(5, C2SMagOpPacket.MagOp.STRIP_OR_INSERT));
            WeaponStateData postState = dfM4.get(MigRegistriesNeo.WEAPON_STATE.get());
            MagazineStateData postMag = dfM4.get(MigRegistriesNeo.MAGAZINE_STATE.get());
            if (magCount == 0) {
                helper.assertTrue(postState.fsmState() == WeaponFsmState.IDLE && !postState.hasChamberedRound() && postMag.count() == 0,
                        "DOUBLE_FEED empty-mag clear must yield IDLE, empty chamber, count=0; got " + postState + " mag=" + postMag);
            } else {
                helper.assertTrue(postState.fsmState() == WeaponFsmState.READY && postState.hasChamberedRound() && postMag.count() == 29,
                        "DOUBLE_FEED full-mag clear must yield READY, chambered round, count=29; got " + postState + " mag=" + postMag);
            }
        }

        // 3. Open-bolt M240B faults via RACK_OR_CLEAR, BOLT_LOCK (Level 2), and TAC_RELOAD (MISFIRE) never duplicate rounds
        for (FaultType ft : List.of(FaultType.MISFIRE, FaultType.STOVEPIPE, FaultType.FAILURE_TO_FEED, FaultType.FTE)) {
            for (String op : List.of("RACK", ft == FaultType.MISFIRE ? "TAC_RELOAD" : "BOLT_LOCK")) {
                player.getInventory().clearContent();
                ItemStack m240 = new ItemStack(requireItem("mig:weapon_m240b"), 1);
                ResourceLocation chambered = ft == FaultType.MISFIRE ? MigCanonicalCatalog.AMMO_762X51_M80 : null;
                m240.set(MigRegistriesNeo.WEAPON_STATE.get(), new WeaponStateData(
                        WeaponFsmState.FAULTED, FireMode.AUTO, chambered,
                        MigConstants.AMBIENT_TEMP_01K, 0, 0, false, 0, 0, FaultType.NONE
                ));
                m240.set(MigRegistriesNeo.HIDDEN_FAULTS.get(), new HiddenFaultData(ft, 0, 30L));
                m240.set(MigRegistriesNeo.ATTACHMENTS.get(), AttachmentsData.EMPTY.withSlot(AttachmentSlot.MAGAZINE, MigCanonicalCatalog.PART_MAG_M240B_100));
                m240.set(MigRegistriesNeo.MAGAZINE_STATE.get(),
                        MagazineOps.createFilled(MigCanonicalCatalog.CALIBER_762X51, 100, MigCanonicalCatalog.AMMO_762X51_M80, 20));
                player.setItemInHand(InteractionHand.MAIN_HAND, m240);

                if ("RACK".equals(op)) {
                    MigServerWeaponHandler.handleClearStep(player, new C2SClearStepPacket(6, C2SClearStepPacket.ClearOp.RACK_OR_CLEAR));
                } else if ("TAC_RELOAD".equals(op)) {
                    MigServerWeaponHandler.handleReload(player, new C2SReloadPacket(6, C2SReloadPacket.ReloadOp.TAC_RELOAD));
                } else {
                    MigServerWeaponHandler.handleReload(player, new C2SReloadPacket(6, C2SReloadPacket.ReloadOp.BOLT_LOCK));
                }
                helper.assertTrue(!m240.get(MigRegistriesNeo.HIDDEN_FAULTS.get()).isFaulted(),
                        "Open-bolt " + ft + " via " + op + " must clear fault");
                helper.assertTrue(!containsItem(player.getInventory(), ammo762Item),
                        "Open-bolt " + ft + " via " + op + " must never return/duplicate rounds");
                helper.assertTrue(m240.get(MigRegistriesNeo.MAGAZINE_STATE.get()).count() == 20,
                        "Open-bolt " + ft + " via " + op + " must preserve exact belt count (20)");
            }
        }

        // 4. Intentional UNLOAD_CHAMBER (U) on unfaulted live chamber still returns 1 live round
        player.getInventory().clearContent();
        ItemStack unfaultedM4 = new ItemStack(requireItem("mig:weapon_m4a1"), 1);
        unfaultedM4.set(MigRegistriesNeo.WEAPON_STATE.get(), new WeaponStateData(
                WeaponFsmState.READY, FireMode.SEMI, MigCanonicalCatalog.AMMO_556_M855,
                MigConstants.AMBIENT_TEMP_01K, 0, 0, false, 0, 0, FaultType.NONE
        ));
        unfaultedM4.set(MigRegistriesNeo.HIDDEN_FAULTS.get(), HiddenFaultData.NONE);
        unfaultedM4.set(MigRegistriesNeo.MAGAZINE_STATE.get(),
                MagazineOps.createFilled(MigCanonicalCatalog.CALIBER_556X45, 30, MigCanonicalCatalog.AMMO_556_M855, 5));
        player.setItemInHand(InteractionHand.MAIN_HAND, unfaultedM4);

        MigServerWeaponHandler.handleClearStep(player, new C2SClearStepPacket(7, C2SClearStepPacket.ClearOp.UNLOAD_CHAMBER));
        helper.assertTrue(containsItem(player.getInventory(), ammo556Item),
                "Intentional UNLOAD_CHAMBER on unfaulted live M4A1 must return 1 live round to inventory");
        helper.assertTrue(!unfaultedM4.get(MigRegistriesNeo.WEAPON_STATE.get()).hasChamberedRound(),
                "Intentional UNLOAD_CHAMBER must clear chambered round");

        helper.succeed();
    }

    @GameTest(template = "empty_9x9", timeoutTicks = 80)
    public static void overpressureRuptureAndSquibLoadLiveDamageE2E(GameTestHelper helper) {
        DamageableFakePlayer shooter = new DamageableFakePlayer(helper.getLevel(), "mig_rupture_tester");
        shooter.setPos(helper.absolutePos(new BlockPos(4, 2, 4)).getCenter());

        // Set up live GunsmithBenchBlockEntity for rupture lock/repair verification
        BlockPos benchPos = new BlockPos(1, 3, 1);
        helper.setBlock(benchPos, withFacing(MigRegistriesNeo.GUNSMITH_BENCH.get(), Direction.NORTH));
        GunsmithBenchBlockEntity bench = (GunsmithBenchBlockEntity) helper.getBlockEntity(benchPos);
        helper.assertTrue(bench != null, "Missing GunsmithBenchBlockEntity");

        // 1. Direct overpressure: degraded barrel (workmanship=0, ht=2 annealed, wear=9_500) + extreme temp (8_500 0.1 K)
        ItemStack hotM4 = new ItemStack(requireItem("mig:weapon_m4a1"), 1);
        hotM4.set(MigRegistriesNeo.WEAPON_STATE.get(), new WeaponStateData(
                WeaponFsmState.READY, FireMode.SEMI, MigCanonicalCatalog.AMMO_556_M855,
                8_500, 9_500, 0, false, 0, 0, FaultType.NONE
        ));
        hotM4.set(MigRegistriesNeo.SERVICE_PARTS.get(), ServicePartsData.EMPTY.withPart(
                ServicePartSlot.BARREL,
                new InstalledServicePart(ResourceLocation.fromNamespaceAndPath("mig", "barrel_rifle_std"), 9_500, 0, 2)
        ));
        hotM4.set(MigRegistriesNeo.ATTACHMENTS.get(), AttachmentsData.EMPTY.withSlot(AttachmentSlot.MAGAZINE, MigCanonicalCatalog.PART_MAG_M4A1_30));
        hotM4.set(MigRegistriesNeo.MAGAZINE_STATE.get(),
                MagazineOps.createFilled(MigCanonicalCatalog.CALIBER_556X45, 30, MigCanonicalCatalog.AMMO_556_M855, 10));
        shooter.setHealth(20.0f);
        shooter.setItemInHand(InteractionHand.MAIN_HAND, hotM4);

        MigServerWeaponHandler.handleFireWithRoll(shooter, new C2SFirePacket(1, 0, 0, 0, false), 9_999);
        float hpAfterOverpressure = shooter.getHealth();
        float overpressureDmg = 20.0f - hpAfterOverpressure;
        DamageSource overpressureSrc = shooter.getLastDamageSource();
        helper.assertTrue(overpressureSrc != null && overpressureSrc.is(MigServerWeaponHandler.CHAMBER_RUPTURE_DAMAGE_TYPE),
                "Damage source must be mig:chamber_rupture (NOT EXPLOSION fallback), got: " + overpressureSrc);
        helper.assertTrue(overpressureSrc.is(DamageTypeTags.BYPASSES_ARMOR),
                "mig:chamber_rupture damage source must carry BYPASSES_ARMOR tag");
        helper.assertTrue(overpressureDmg >= 6.0f && overpressureDmg <= 16.0f,
                "Overpressure chamber rupture damage must be in [6.0, 16.0], got: " + overpressureDmg);
        HiddenFaultData ruptureFault = hotM4.get(MigRegistriesNeo.HIDDEN_FAULTS.get());
        helper.assertTrue(ruptureFault != null && ruptureFault.faultType() == FaultType.CHAMBER_RUPTURE,
                "Expected CHAMBER_RUPTURE fault, got: " + ruptureFault);
        helper.assertTrue(hotM4.get(MigRegistriesNeo.WEAPON_STATE.get()).boltLocked(),
                "CHAMBER_RUPTURE must lock bolt");

        // Field fire, clear, unload, reload, and mag eject all rejected while ruptured
        MigServerWeaponHandler.handleFireWithRoll(shooter, new C2SFirePacket(2, 0, 0, 0, false), 9_999);
        helper.assertTrue(shooter.getHealth() == hpAfterOverpressure,
                "Firing ruptured weapon must be rejected without dealing repeat damage");
        MigServerWeaponHandler.handleClearStep(shooter, new C2SClearStepPacket(2, C2SClearStepPacket.ClearOp.RACK_OR_CLEAR));
        MigServerWeaponHandler.handleClearStep(shooter, new C2SClearStepPacket(2, C2SClearStepPacket.ClearOp.UNLOAD_CHAMBER));
        MigServerWeaponHandler.handleReload(shooter, new C2SReloadPacket(2, C2SReloadPacket.ReloadOp.TAC_RELOAD));
        MigServerWeaponHandler.handleMagOp(shooter, new C2SMagOpPacket(2, C2SMagOpPacket.MagOp.EJECT_MAG));
        helper.assertTrue(hotM4.get(MigRegistriesNeo.HIDDEN_FAULTS.get()).faultType() == FaultType.CHAMBER_RUPTURE,
                "Field ops must NOT clear CHAMBER_RUPTURE");
        helper.assertTrue(hotM4.get(MigRegistriesNeo.ATTACHMENTS.get()).get(AttachmentSlot.MAGAZINE) != null,
                "EJECT_MAG must be rejected while CHAMBER_RUPTURE is active");

        // Bench clearFault & BOLT_CARRIER swap rejected / do not clear rupture; steel_plate repairAndClean unlocks
        bench.setItem(GunsmithBenchCore.SLOT_WEAPON, hotM4);
        helper.assertTrue(!bench.core().clearFault(bench).success(),
                "Bench clearFault must reject CHAMBER_RUPTURE");
        bench.setItem(GunsmithBenchCore.SLOT_PART, new ItemStack(requireItem("mig:bolt_carrier_match"), 1));
        helper.assertTrue(bench.core().swapServicePart(bench).success(),
                "Swapping bolt carrier on ruptured weapon must succeed on slot");
        helper.assertTrue(bench.core().inspectFault(hotM4).faultType() == FaultType.CHAMBER_RUPTURE,
                "Swapping BOLT_CARRIER must NOT clear CHAMBER_RUPTURE");
        bench.setItem(GunsmithBenchCore.SLOT_OUTPUT, ItemStack.EMPTY);
        bench.setItem(GunsmithBenchCore.SLOT_PART, new ItemStack(requireItem("mi:steel_plate"), 1));
        helper.assertTrue(bench.core().repairAndClean(bench).success(),
                "Structural repair with mi:steel_plate must clear CHAMBER_RUPTURE");
        helper.assertTrue(!bench.core().inspectFault(hotM4).faulted(),
                "Bench repair must unlock CHAMBER_RUPTURE");

        // 2. Squib-load obstructed bore: unarmored vs full diamond armor must take identical [6.0, 16.0] mig:chamber_rupture damage
        float[] squibDmgs = new float[2];
        for (int armored = 0; armored <= 1; armored++) {
            shooter.setItemSlot(EquipmentSlot.HEAD, armored == 1 ? new ItemStack(Items.DIAMOND_HELMET) : ItemStack.EMPTY);
            shooter.setItemSlot(EquipmentSlot.CHEST, armored == 1 ? new ItemStack(Items.DIAMOND_CHESTPLATE) : ItemStack.EMPTY);
            shooter.setItemSlot(EquipmentSlot.LEGS, armored == 1 ? new ItemStack(Items.DIAMOND_LEGGINGS) : ItemStack.EMPTY);
            shooter.setItemSlot(EquipmentSlot.FEET, armored == 1 ? new ItemStack(Items.DIAMOND_BOOTS) : ItemStack.EMPTY);

            ItemStack squibM4 = new ItemStack(requireItem("mig:weapon_m4a1"), 1);
            squibM4.set(MigRegistriesNeo.WEAPON_STATE.get(), new WeaponStateData(
                    WeaponFsmState.READY, FireMode.SEMI, MigCanonicalCatalog.AMMO_556_M855,
                    MigConstants.AMBIENT_TEMP_01K, 0, 0, false, 0, 0, FaultType.NONE
            ));
            squibM4.set(MigRegistriesNeo.HIDDEN_FAULTS.get(), new HiddenFaultData(FaultType.SQUIB_LOAD, 0, 50L));
            squibM4.set(MigRegistriesNeo.ATTACHMENTS.get(), AttachmentsData.EMPTY.withSlot(AttachmentSlot.MAGAZINE, MigCanonicalCatalog.PART_MAG_M4A1_30));
            squibM4.set(MigRegistriesNeo.MAGAZINE_STATE.get(),
                    MagazineOps.createFilled(MigCanonicalCatalog.CALIBER_556X45, 30, MigCanonicalCatalog.AMMO_556_M855, 10));
            shooter.setHealth(20.0f);
            shooter.setItemInHand(InteractionHand.MAIN_HAND, squibM4);

            MigServerWeaponHandler.handleFireWithRoll(shooter, new C2SFirePacket(3, 0, 0, 0, false), 0);
            squibDmgs[armored] = 20.0f - shooter.getHealth();
            DamageSource squibSrc = shooter.getLastDamageSource();
            helper.assertTrue(squibSrc != null && squibSrc.is(MigServerWeaponHandler.CHAMBER_RUPTURE_DAMAGE_TYPE),
                    "Squib rupture must deal mig:chamber_rupture, got: " + squibSrc);
            helper.assertTrue(squibDmgs[armored] >= 6.0f && squibDmgs[armored] <= 16.0f,
                    "Squib rupture damage must be in [6.0, 16.0], got: " + squibDmgs[armored]);
            helper.assertTrue(squibM4.get(MigRegistriesNeo.HIDDEN_FAULTS.get()).faultType() == FaultType.CHAMBER_RUPTURE,
                    "Firing into uncleared SQUIB_LOAD must trigger CHAMBER_RUPTURE");

            if (armored == 1) {
                // Verify BARREL swap clears CHAMBER_RUPTURE in E2E
                bench.clearContent();
                bench.setItem(GunsmithBenchCore.SLOT_WEAPON, squibM4);
                bench.setItem(GunsmithBenchCore.SLOT_PART, new ItemStack(requireItem("mig:barrel_rifle_match"), 1));
                helper.assertTrue(bench.core().swapServicePart(bench).success(),
                        "BARREL swap on ruptured weapon must succeed in E2E");
                helper.assertTrue(!bench.core().inspectFault(squibM4).faulted(),
                        "BARREL swap must clear CHAMBER_RUPTURE in E2E");
                helper.assertTrue(!squibM4.get(MigRegistriesNeo.WEAPON_STATE.get()).boltLocked(),
                        "BARREL swap must unlock bolt in E2E");
            }
        }
        helper.assertTrue(Math.abs(squibDmgs[0] - squibDmgs[1]) < 0.01f,
                "mig:chamber_rupture must bypass full diamond armor: unarmored=" + squibDmgs[0] + " armored=" + squibDmgs[1]);

        // 3. Clearing SQUIB_LOAD via Alt+R (BOLT_LOCK) avoids rupture and restores safe firing
        ItemStack clearedSquibM4 = new ItemStack(requireItem("mig:weapon_m4a1"), 1);
        clearedSquibM4.set(MigRegistriesNeo.WEAPON_STATE.get(), new WeaponStateData(
                WeaponFsmState.READY, FireMode.SEMI, MigCanonicalCatalog.AMMO_556_M855,
                MigConstants.AMBIENT_TEMP_01K, 0, 0, false, 0, 0, FaultType.NONE
        ));
        clearedSquibM4.set(MigRegistriesNeo.HIDDEN_FAULTS.get(), new HiddenFaultData(FaultType.SQUIB_LOAD, 0, 60L));
        clearedSquibM4.set(MigRegistriesNeo.ATTACHMENTS.get(), AttachmentsData.EMPTY.withSlot(AttachmentSlot.MAGAZINE, MigCanonicalCatalog.PART_MAG_M4A1_30));
        clearedSquibM4.set(MigRegistriesNeo.MAGAZINE_STATE.get(),
                MagazineOps.createFilled(MigCanonicalCatalog.CALIBER_556X45, 30, MigCanonicalCatalog.AMMO_556_M855, 10));
        shooter.setHealth(20.0f);
        shooter.setItemInHand(InteractionHand.MAIN_HAND, clearedSquibM4);

        MigServerWeaponHandler.handleReload(shooter, new C2SReloadPacket(4, C2SReloadPacket.ReloadOp.BOLT_LOCK));
        helper.assertTrue(!clearedSquibM4.get(MigRegistriesNeo.HIDDEN_FAULTS.get()).isFaulted(),
                "Alt+R (BOLT_LOCK) must clear SQUIB_LOAD");
        MigServerWeaponHandler.handleFireWithRoll(shooter, new C2SFirePacket(5, 0, 0, 0, false), 9_999);
        helper.assertTrue(shooter.getHealth() == 20.0f,
                "Firing after clearing SQUIB_LOAD must deal 0 shooter damage, hp=" + shooter.getHealth());
        helper.assertTrue(!clearedSquibM4.get(MigRegistriesNeo.HIDDEN_FAULTS.get()).isFaulted(),
                "Firing after clearing SQUIB_LOAD must not rupture");

        // 4. Live E2E receiver mi:heat_treatment (barrel == null): annealed (2) ruptures where quenched (1) survives
        var workComp = MigDataComponents.<Integer>lookup(MigDataComponents.MI_WORKMANSHIP).orElseThrow();
        var htComp = MigDataComponents.<Integer>lookup(MigDataComponents.MI_HEAT_TREATMENT).orElseThrow();
        for (int ht : new int[]{1, 2}) {
            ItemStack bareHtM4 = new ItemStack(requireItem("mig:weapon_m4a1"), 1);
            bareHtM4.set(workComp, 4);
            bareHtM4.set(htComp, ht);
            bareHtM4.set(MigRegistriesNeo.WEAPON_STATE.get(), new WeaponStateData(
                    WeaponFsmState.READY, FireMode.SEMI, MigCanonicalCatalog.AMMO_556_M855,
                    3_600, 9_500, 0, false, 0, 0, FaultType.NONE
            ));
            bareHtM4.set(MigRegistriesNeo.ATTACHMENTS.get(), AttachmentsData.EMPTY.withSlot(AttachmentSlot.MAGAZINE, MigCanonicalCatalog.PART_MAG_M4A1_30));
            bareHtM4.set(MigRegistriesNeo.MAGAZINE_STATE.get(),
                    MagazineOps.createFilled(MigCanonicalCatalog.CALIBER_556X45, 30, MigCanonicalCatalog.AMMO_556_M855, 10));
            shooter.setHealth(20.0f);
            shooter.setItemInHand(InteractionHand.MAIN_HAND, bareHtM4);
            MigProjectileTicker.clearAll();
            MigServerWeaponHandler.handleFireWithRoll(shooter, new C2SFirePacket(6 + ht, 0, 0, 0, false), 9_999);
            if (ht == 1) {
                helper.assertTrue(shooter.getHealth() == 20.0f
                                && bareHtM4.get(MigRegistriesNeo.HIDDEN_FAULTS.get()).faultType() == FaultType.NONE
                                && MigProjectileTicker.countForLevel(helper.getLevel()) == 1,
                        "Quenched receiver (mi:heat_treatment=1) must survive 501.6 MPa shot and spawn 1 projectile");
            } else {
                helper.assertTrue(shooter.getHealth() < 20.0f
                                && shooter.getLastDamageSource() != null
                                && shooter.getLastDamageSource().is(MigServerWeaponHandler.CHAMBER_RUPTURE_DAMAGE_TYPE)
                                && bareHtM4.get(MigRegistriesNeo.HIDDEN_FAULTS.get()).faultType() == FaultType.CHAMBER_RUPTURE
                                && MigProjectileTicker.countForLevel(helper.getLevel()) == 0,
                        "Annealed receiver (mi:heat_treatment=2) must rupture on 501.6 MPa shot without spawning projectile");
            }
        }

        // 5. Live E2E AN-94 hyper-burst: Shot 1 spawns into MigProjectileTicker even when Shot 2 hits CHAMBER_RUPTURE
        ResourceLocation ammo545Ps = ResourceLocation.fromNamespaceAndPath(MigConstants.MOD_ID, "ammo_545x39_ps");
        ItemStack an94 = new ItemStack(requireItem("mig:weapon_an94_hb"), 1);
        an94.set(workComp, 0);
        an94.set(htComp, 2);
        an94.set(MigRegistriesNeo.WEAPON_STATE.get(), new WeaponStateData(
                WeaponFsmState.READY, FireMode.BURST, ammo545Ps,
                MigConstants.AMBIENT_TEMP_01K, 9_500, 0, false, 0, 0, FaultType.NONE
        ));
        an94.set(MigRegistriesNeo.SERVICE_PARTS.get(), ServicePartsData.EMPTY.withPart(
                ServicePartSlot.BARREL,
                new InstalledServicePart(ResourceLocation.fromNamespaceAndPath(MigConstants.MOD_ID, "barrel_rifle_std"), 9_500, 0, 2)
        ));
        an94.set(MigRegistriesNeo.ATTACHMENTS.get(), AttachmentsData.EMPTY.withSlot(
                AttachmentSlot.MAGAZINE, ResourceLocation.fromNamespaceAndPath(MigConstants.MOD_ID, "mag_545_30")
        ));
        an94.set(MigRegistriesNeo.MAGAZINE_STATE.get(),
                MagazineOps.createFilled(ResourceLocation.fromNamespaceAndPath(MigConstants.MOD_ID, "caliber_545x39"), 30, ammo545Ps, 10));
        shooter.setHealth(20.0f);
        shooter.setItemInHand(InteractionHand.MAIN_HAND, an94);
        MigProjectileTicker.clearAll();
        MigServerWeaponHandler.handleFireWithRoll(shooter, new C2SFirePacket(9, 0, 0, 0, false), 9_999);
        float an94Dmg = 20.0f - shooter.getHealth();
        int spawnedCount = MigProjectileTicker.countForLevel(helper.getLevel());
        MigProjectileTicker.clearAll();
        helper.assertTrue(spawnedCount == 1,
                "Live AN-94 Shot 1 must spawn in MigProjectileTicker when Shot 2 ruptures, got: " + spawnedCount);
        helper.assertTrue(shooter.getLastDamageSource() != null
                        && shooter.getLastDamageSource().is(MigServerWeaponHandler.CHAMBER_RUPTURE_DAMAGE_TYPE),
                "Live AN-94 Shot 2 rupture must deal mig:chamber_rupture");
        helper.assertTrue(an94Dmg >= 6.0f && an94Dmg <= 16.0f,
                "Live AN-94 Shot 2 rupture damage must be in [6.0, 16.0], got: " + an94Dmg);
        helper.assertTrue(an94.get(MigRegistriesNeo.HIDDEN_FAULTS.get()).faultType() == FaultType.CHAMBER_RUPTURE
                        && an94.get(MigRegistriesNeo.WEAPON_STATE.get()).boltLocked()
                        && an94.get(MigRegistriesNeo.MAGAZINE_STATE.get()).count() == 9,
                "Live AN-94 Shot 2 rupture must lock bolt, preserve CHAMBER_RUPTURE, and leave mag count at 9");

        helper.succeed();
    }

    @GameTest(template = "empty_9x9", timeoutTicks = 80)
    public static void independentFteBenchDiagnosisAndZeroTextRedactionE2E(GameTestHelper helper) {
        DamageableFakePlayer player = new DamageableFakePlayer(helper.getLevel(), "mig_fte_tester");
        player.setPos(helper.absolutePos(new BlockPos(4, 2, 4)).getCenter());

        BlockPos benchPos = new BlockPos(1, 3, 1);
        helper.setBlock(benchPos, withFacing(MigRegistriesNeo.GUNSMITH_BENCH.get(), Direction.NORTH));
        GunsmithBenchBlockEntity bench = (GunsmithBenchBlockEntity) helper.getBlockEntity(benchPos);
        helper.assertTrue(bench != null, "Missing GunsmithBenchBlockEntity");

        // 1. Live GunsmithBenchMenu DataSlot diagnoses FTE separately from STOVEPIPE
        ItemStack m240 = new ItemStack(requireItem("mig:weapon_m240b"), 1);
        m240.set(MigRegistriesNeo.WEAPON_STATE.get(), new WeaponStateData(
                WeaponFsmState.FAULTED, FireMode.AUTO, null,
                4_200, 0, 0, false, 0, 0, FaultType.NONE
        ));
        m240.set(MigRegistriesNeo.HIDDEN_FAULTS.get(), new HiddenFaultData(FaultType.FTE, 0, 100L));
        m240.set(MigRegistriesNeo.ATTACHMENTS.get(), AttachmentsData.EMPTY.withSlot(AttachmentSlot.MAGAZINE, MigCanonicalCatalog.PART_MAG_M240B_100));
        m240.set(MigRegistriesNeo.MAGAZINE_STATE.get(),
                MagazineOps.createFilled(MigCanonicalCatalog.CALIBER_762X51, 100, MigCanonicalCatalog.AMMO_762X51_M80, 30));

        bench.setItem(GunsmithBenchCore.SLOT_WEAPON, m240);
        GunsmithBenchMenu menu = new GunsmithBenchMenu(1, player.getInventory(), bench);
        attachTestSynchronizer(menu);
        menu.sendAllDataToRemote();
        helper.assertTrue(menu.diagnosedFault() == FaultType.FTE,
                "Bench menu must diagnose FaultType.FTE, got: " + menu.diagnosedFault());

        m240.set(MigRegistriesNeo.HIDDEN_FAULTS.get(), new HiddenFaultData(FaultType.STOVEPIPE, 0, 101L));
        menu.broadcastChanges();
        helper.assertTrue(menu.diagnosedFault() == FaultType.STOVEPIPE,
                "Bench menu must diagnose FaultType.STOVEPIPE separately, got: " + menu.diagnosedFault());

        // 2. Combat clearance of FTE via Alt+R (BOLT_LOCK) discards casing without returning live ammo
        m240.set(MigRegistriesNeo.HIDDEN_FAULTS.get(), new HiddenFaultData(FaultType.FTE, 0, 102L));
        player.getInventory().clearContent();
        player.setItemInHand(InteractionHand.MAIN_HAND, m240);
        MigServerWeaponHandler.handleReload(player, new C2SReloadPacket(1, C2SReloadPacket.ReloadOp.BOLT_LOCK));
        helper.assertTrue(!m240.get(MigRegistriesNeo.HIDDEN_FAULTS.get()).isFaulted(),
                "Combat Alt+R must clear FTE");
        helper.assertTrue(!containsItem(player.getInventory(), requireItem("mig:ammo_762x51_m80")),
                "Clearing FTE in combat must discard spent casing without returning live ammo");

        // 3. 3-tier zero-text rule: hidden_faults persists on disk but MUST redact to zero bytes / HiddenFaultData.NONE
        //    on the wire (MC 1.21.1 DataComponentType.Builder.build() falls back to a leaking codec if omitted).
        helper.assertTrue(MigRegistriesNeo.HIDDEN_FAULTS.get().codec() != null,
                "mig:hidden_faults must retain persistent codec");
        StreamCodec<? super RegistryFriendlyByteBuf, HiddenFaultData> hiddenStream =
                MigRegistriesNeo.HIDDEN_FAULTS.get().streamCodec();
        helper.assertTrue(hiddenStream != null, "mig:hidden_faults must register explicit redacting streamCodec");
        for (Field f : MigDataComponents.class.getDeclaredFields()) {
            if (StreamCodec.class.isAssignableFrom(f.getType()) && f.getGenericType() instanceof ParameterizedType pt) {
                for (Type arg : pt.getActualTypeArguments()) {
                    helper.assertTrue(!HiddenFaultData.class.equals(arg),
                            "MigDataComponents must NEVER define a StreamCodec for HiddenFaultData: " + f.getName());
                }
            }
        }

        for (FaultType ft : List.of(
                FaultType.MISFIRE, FaultType.STOVEPIPE, FaultType.FAILURE_TO_FEED,
                FaultType.FTE, FaultType.DOUBLE_FEED, FaultType.SQUIB_LOAD, FaultType.CHAMBER_RUPTURE
        )) {
            RegistryFriendlyByteBuf hiddenBuf = new RegistryFriendlyByteBuf(
                    Unpooled.buffer(), helper.getLevel().registryAccess());
            hiddenStream.encode(hiddenBuf, new HiddenFaultData(ft, 7, 999L));
            helper.assertTrue(hiddenBuf.readableBytes() == 0,
                    "mig:hidden_faults streamCodec must write zero bytes for " + ft + ", wrote " + hiddenBuf.readableBytes());
            HiddenFaultData decodedHidden = hiddenStream.decode(hiddenBuf);
            helper.assertTrue(HiddenFaultData.NONE.equals(decodedHidden),
                    "mig:hidden_faults streamCodec must decode HiddenFaultData.NONE for " + ft + ", got " + decodedHidden);

            WeaponStateData tainted = new WeaponStateData(
                    WeaponFsmState.FAULTED, FireMode.AUTO, MigCanonicalCatalog.AMMO_556_M855,
                    4_500, 100, 100, true, 0, 0, ft
            );
            ByteBuf buf = Unpooled.buffer();
            MigDataComponents.WEAPON_STATE_STREAM_CODEC.encode(buf, tainted);
            WeaponStateData decoded = MigDataComponents.WEAPON_STATE_STREAM_CODEC.decode(buf);
            helper.assertTrue(decoded.diagnosticFaultTag() == FaultType.NONE,
                    "WEAPON_STATE_STREAM_CODEC must redact " + ft);

            S2CWeaponSyncPacket pkt = S2CWeaponSyncPacket.fromServerState(player.getId(), 0, tainted, 10, 2_000);
            helper.assertTrue(pkt.hiddenFaultRedacted() == FaultType.NONE,
                    "S2CWeaponSyncPacket must redact " + ft);

            ItemStack faultedWeapon = new ItemStack(requireItem("mig:weapon_m4a1"), 1);
            faultedWeapon.set(MigRegistriesNeo.WEAPON_STATE.get(), tainted.forServerStorage());
            faultedWeapon.set(MigRegistriesNeo.HIDDEN_FAULTS.get(), new HiddenFaultData(ft, 0, 200L));
            MagazineStateData testMag = MagazineOps.createFilled(
                    MigCanonicalCatalog.CALIBER_556X45, 30, MigCanonicalCatalog.AMMO_556_M855, 17
            );
            AttachmentsData testAtt = AttachmentsData.EMPTY.withSlot(
                    AttachmentSlot.MAGAZINE, MigCanonicalCatalog.PART_MAG_M4A1_30
            );
            OpticStateData testOptic = new OpticStateData(1, 300, 7, false);
            ServicePartsData testParts = ServicePartsData.EMPTY.withPart(
                    ServicePartSlot.BARREL,
                    new InstalledServicePart(ResourceLocation.fromNamespaceAndPath(MigConstants.MOD_ID, "barrel_rifle_match"), 250, 7, 1)
            );
            faultedWeapon.set(MigRegistriesNeo.MAGAZINE_STATE.get(), testMag);
            faultedWeapon.set(MigRegistriesNeo.ATTACHMENTS.get(), testAtt);
            faultedWeapon.set(MigRegistriesNeo.OPTIC_STATE.get(), testOptic);
            faultedWeapon.set(MigRegistriesNeo.SERVICE_PARTS.get(), testParts);

            // Full multi-component ItemStack.STREAM_CODEC round-trip: zero fault bytes leaked, framing & sibling components intact
            RegistryFriendlyByteBuf stackBuf = new RegistryFriendlyByteBuf(
                    Unpooled.buffer(), helper.getLevel().registryAccess());
            ItemStack.STREAM_CODEC.encode(stackBuf, faultedWeapon);
            byte[] wireBytes = new byte[stackBuf.readableBytes()];
            stackBuf.getBytes(stackBuf.readerIndex(), wireBytes);
            String wireLower = new String(wireBytes, StandardCharsets.ISO_8859_1).toLowerCase(Locale.ROOT);
            for (String forbidden : List.of("misfire", "stovepipe", "failure_to_feed", "fte", "double_feed", "squib", "rupture")) {
                helper.assertTrue(!wireLower.contains(forbidden),
                        "Serialized ItemStack wire bytes must NEVER contain fault token (" + forbidden + ") for " + ft);
            }
            ItemStack decodedStack = ItemStack.STREAM_CODEC.decode(stackBuf);
            helper.assertTrue(stackBuf.readableBytes() == 0,
                    "ItemStack.STREAM_CODEC must consume all bytes cleanly for " + ft + ", leftover=" + stackBuf.readableBytes());
            helper.assertTrue(HiddenFaultData.NONE.equals(decodedStack.getOrDefault(MigRegistriesNeo.HIDDEN_FAULTS.get(), HiddenFaultData.NONE)),
                    "Decoded ItemStack HIDDEN_FAULTS must be NONE for " + ft);
            WeaponStateData decodedState = decodedStack.get(MigRegistriesNeo.WEAPON_STATE.get());
            helper.assertTrue(decodedState != null && decodedState.diagnosticFaultTag() == FaultType.NONE && decodedState.cookOffTicks() == 0,
                    "Decoded ItemStack WEAPON_STATE must redact fault & cookOffTicks for " + ft);
            helper.assertTrue(testMag.equals(decodedStack.get(MigRegistriesNeo.MAGAZINE_STATE.get()))
                            && testAtt.equals(decodedStack.get(MigRegistriesNeo.ATTACHMENTS.get()))
                            && testOptic.equals(decodedStack.get(MigRegistriesNeo.OPTIC_STATE.get()))
                            && testParts.equals(decodedStack.get(MigRegistriesNeo.SERVICE_PARTS.get())),
                    "ItemStack.STREAM_CODEC must preserve sibling components intact alongside redacted HIDDEN_FAULTS for " + ft);

            List<Component> lines = new ArrayList<>();
            ((MigWeaponItem) faultedWeapon.getItem()).appendHoverText(
                    faultedWeapon, Item.TooltipContext.of(helper.getLevel()), lines, TooltipFlag.Default.NORMAL
            );
            for (Component line : lines) {
                String lower = line.getString().toLowerCase(Locale.ROOT);
                for (String forbidden : List.of("misfire", "stovepipe", "failure_to_feed", "fte", "double_feed", "squib", "rupture")) {
                    helper.assertTrue(!lower.contains(forbidden),
                            "Weapon tooltip must NEVER expose fault text (" + forbidden + ") for " + ft + ": " + line.getString());
                }
            }
        }

        helper.succeed();
    }

    @GameTest(template = "empty_9x9", timeoutTicks = 80)
    public static void wearSeizureLockoutAndBenchPartReplacementE2E(GameTestHelper helper) {
        DamageableFakePlayer shooter = new DamageableFakePlayer(helper.getLevel(), "mig_wear_lock_tester");
        shooter.setPos(helper.absolutePos(new BlockPos(4, 2, 4)).getCenter());

        BlockPos benchPos = new BlockPos(1, 3, 1);
        helper.setBlock(benchPos, withFacing(MigRegistriesNeo.GUNSMITH_BENCH.get(), Direction.NORTH));
        GunsmithBenchBlockEntity bench = (GunsmithBenchBlockEntity) helper.getBlockEntity(benchPos);
        helper.assertTrue(bench != null, "Missing GunsmithBenchBlockEntity");

        // 1. Standalone barrelWearBp == 10_000 (no BARREL service part installed): blocks fire, allows UNLOAD_CHAMBER, unlocks via repairAndClean
        ItemStack bareWorn = new ItemStack(requireItem("mig:weapon_m4a1"), 1);
        bareWorn.set(MigRegistriesNeo.WEAPON_STATE.get(), new WeaponStateData(
                WeaponFsmState.READY, FireMode.SEMI, MigCanonicalCatalog.AMMO_556_M855,
                MigConstants.AMBIENT_TEMP_01K, MigConstants.BP_ONE, 0, false, 0, 0, FaultType.NONE
        ));
        bareWorn.set(MigRegistriesNeo.ATTACHMENTS.get(), AttachmentsData.EMPTY.withSlot(AttachmentSlot.MAGAZINE, MigCanonicalCatalog.PART_MAG_M4A1_30));
        bareWorn.set(MigRegistriesNeo.MAGAZINE_STATE.get(),
                MagazineOps.createFilled(MigCanonicalCatalog.CALIBER_556X45, 30, MigCanonicalCatalog.AMMO_556_M855, 10));
        shooter.getInventory().clearContent();
        shooter.setItemInHand(InteractionHand.MAIN_HAND, bareWorn);
        MigServerWeaponHandler.handleFireWithRoll(shooter, new C2SFirePacket(1, 0, 0, 0, false), 9_999);
        helper.assertTrue(bareWorn.get(MigRegistriesNeo.MAGAZINE_STATE.get()).count() == 10,
                "Standalone barrelWearBp=10_000 must block fire without consuming ammo");
        MigServerWeaponHandler.handleClearStep(shooter, new C2SClearStepPacket(2, C2SClearStepPacket.ClearOp.UNLOAD_CHAMBER));
        helper.assertTrue(containsItem(shooter.getInventory(), requireItem("mig:ammo_556_m855")),
                "UNLOAD_CHAMBER must still return live round while 10_000 bp wear-locked");
        bench.clearContent();
        bench.setItem(GunsmithBenchCore.SLOT_WEAPON, bareWorn);
        bench.setItem(GunsmithBenchCore.SLOT_PART, new ItemStack(requireItem("mi:alloy_steel_plate"), 1));
        helper.assertTrue(bench.core().repairAndClean(bench).success() && !bench.core().isWornOutLocked(bareWorn),
                "repairAndClean with mi:alloy_steel_plate must unlock standalone barrelWearBp=10_000");

        // 2. Burst follow-up lockout: M16A4 fires Shot 1 at 9_999 bp -> hits 10_000 bp -> burst follow-up ticks are locked out
        ItemStack m16Edge = new ItemStack(requireItem("mig:weapon_m16a4"), 1);
        m16Edge.set(MigRegistriesNeo.WEAPON_STATE.get(), new WeaponStateData(
                WeaponFsmState.READY, FireMode.BURST, MigCanonicalCatalog.AMMO_556_M855,
                MigConstants.AMBIENT_TEMP_01K, 9_999, 0, false, 0, 0, FaultType.NONE
        ));
        m16Edge.set(MigRegistriesNeo.ATTACHMENTS.get(), AttachmentsData.EMPTY.withSlot(AttachmentSlot.MAGAZINE, MigCanonicalCatalog.PART_MAG_M4A1_30));
        m16Edge.set(MigRegistriesNeo.MAGAZINE_STATE.get(),
                MagazineOps.createFilled(MigCanonicalCatalog.CALIBER_556X45, 30, MigCanonicalCatalog.AMMO_556_M855, 10));
        shooter.getInventory().clearContent();
        shooter.setItemInHand(InteractionHand.MAIN_HAND, m16Edge);
        MigServerWeaponHandler.handleFireWithRoll(shooter, new C2SFirePacket(3, 0, 0, 0, false), 9_999);
        for (int t = 0; t < 8; t++) {
            MigServerWeaponHandler.tickPlayerWithRoll(shooter, 9_999);
        }
        WeaponStateData m16After = m16Edge.get(MigRegistriesNeo.WEAPON_STATE.get());
        helper.assertTrue(m16After.barrelWearBp() == MigConstants.BP_ONE && m16After.burstRemaining() == 0 && m16After.hasChamberedRound(),
                "M16A4 burst hitting 10_000 bp after Shot 1 must clear burstRemaining and preserve chambered Shot 2, got: " + m16After);
        helper.assertTrue(m16Edge.get(MigRegistriesNeo.MAGAZINE_STATE.get()).count() == 9,
                "M16A4 burst hitting 10_000 bp after Shot 1 must lock follow-up shots (mag count 9), got: "
                        + m16Edge.get(MigRegistriesNeo.MAGAZINE_STATE.get()).count());

        // 3. Each of the 4 ServicePartSlots at 10_000 bp independently (with barrelWearBp == 0)
        for (Object[] cfg : List.of(
                new Object[]{ServicePartSlot.BARREL, "mig:barrel_rifle_std", "mig:barrel_rifle_match"},
                new Object[]{ServicePartSlot.BOLT_CARRIER, "mig:bolt_carrier_group", "mig:bolt_carrier_match"},
                new Object[]{ServicePartSlot.TRIGGER_GROUP, "mig:trigger_assembly", "mig:trigger_match"},
                new Object[]{ServicePartSlot.RECOIL_SPRING, "mig:recoil_spring_std", "mig:recoil_spring_heavy"}
        )) {
            ServicePartSlot slot = (ServicePartSlot) cfg[0];
            String wornPartId = (String) cfg[1];
            String freshPartId = (String) cfg[2];

            ItemStack m4 = new ItemStack(requireItem("mig:weapon_m4a1"), 1);
            m4.set(MigRegistriesNeo.WEAPON_STATE.get(), new WeaponStateData(
                    WeaponFsmState.READY, FireMode.SEMI, MigCanonicalCatalog.AMMO_556_M855,
                    MigConstants.AMBIENT_TEMP_01K, 0, 0, false, 0, 0, FaultType.NONE
            ));
            m4.set(MigRegistriesNeo.ATTACHMENTS.get(), AttachmentsData.EMPTY.withSlot(AttachmentSlot.MAGAZINE, MigCanonicalCatalog.PART_MAG_M4A1_30));
            m4.set(MigRegistriesNeo.MAGAZINE_STATE.get(),
                    MagazineOps.createFilled(MigCanonicalCatalog.CALIBER_556X45, 30, MigCanonicalCatalog.AMMO_556_M855, 10));
            m4.set(MigRegistriesNeo.SERVICE_PARTS.get(), ServicePartsData.EMPTY.withPart(
                    slot, new InstalledServicePart(ResourceLocation.parse(wornPartId), MigConstants.BP_ONE, 8, 0)
            ));

            // Live handleFireWithRoll blocks firing while preserving the intact item and ammo
            shooter.setItemInHand(InteractionHand.MAIN_HAND, m4);
            MigServerWeaponHandler.handleFireWithRoll(shooter, new C2SFirePacket(1, 0, 0, 0, false), 9_999);
            ItemStack afterBlocked = shooter.getMainHandItem();
            helper.assertTrue(!afterBlocked.isEmpty() && afterBlocked.getItem() == requireItem("mig:weapon_m4a1"),
                    slot + " wear lockout must keep firearm ItemStack intact");
            helper.assertTrue(afterBlocked.get(MigRegistriesNeo.MAGAZINE_STATE.get()).count() == 10,
                    slot + " wear lockout must not consume magazine ammo");
            helper.assertTrue(MigCanonicalCatalog.AMMO_556_M855.equals(afterBlocked.get(MigRegistriesNeo.WEAPON_STATE.get()).chamberedAmmoId()),
                    slot + " wear lockout must preserve chambered round");

            // Bench menu reports 100% wear lockout; replacing worn part unlocks and restores live firing
            bench.clearContent();
            bench.setItem(GunsmithBenchCore.SLOT_WEAPON, m4);
            GunsmithBenchMenu menu = new GunsmithBenchMenu(2, shooter.getInventory(), bench);
            attachTestSynchronizer(menu);
            menu.sendAllDataToRemote();
            helper.assertTrue(menu.serviceWearPercent(slot) == 100 && menu.isWornOutLocked(),
                    "Bench menu must report 100% wear lockout for " + slot);

            bench.setItem(GunsmithBenchCore.SLOT_PART, new ItemStack(requireItem(freshPartId), 1));
            helper.assertTrue(bench.core().swapServicePart(bench).success(),
                    "Replacing 100%-worn " + slot + " on bench must succeed");
            menu.broadcastChanges();
            helper.assertTrue(!menu.isWornOutLocked(),
                    "Replacing 100%-worn " + slot + " must clear bench lockout");
            if (slot == ServicePartSlot.BARREL) {
                helper.assertTrue(m4.get(MigRegistriesNeo.WEAPON_STATE.get()).barrelWearBp() == 0,
                        "Swapping fresh BARREL must reset barrelWearBp to 0");
            }

            shooter.setItemInHand(InteractionHand.MAIN_HAND, m4);
            MigServerWeaponHandler.handleFireWithRoll(shooter, new C2SFirePacket(2, 0, 0, 0, false), 9_999);
            for (int t = 0; t < 4; t++) {
                MigServerWeaponHandler.tickPlayerWithRoll(shooter, 9_999);
            }
            helper.assertTrue(m4.get(MigRegistriesNeo.MAGAZINE_STATE.get()).count() == 9,
                    "After replacing 100%-worn " + slot + ", firing must succeed and cycle round 9");
        }

        helper.succeed();
    }

    private static void attachTestSynchronizer(AbstractContainerMenu menu) {
        menu.setSynchronizer(new ContainerSynchronizer() {
            @Override
            public void sendInitialData(AbstractContainerMenu m, NonNullList<ItemStack> items, ItemStack carried, int[] data) {
                for (int i = 0; i < data.length; i++) {
                    m.setData(i, data[i]);
                }
            }

            @Override
            public void sendSlotChange(AbstractContainerMenu m, int slot, ItemStack stack) {}

            @Override
            public void sendCarriedChange(AbstractContainerMenu m, ItemStack stack) {}

            @Override
            public void sendDataChange(AbstractContainerMenu m, int id, int value) {
                m.setData(id, value);
            }
        });
    }

    private static final class DamageableFakePlayer extends FakePlayer {
        DamageableFakePlayer(ServerLevel level, String name) {
            super(level, new GameProfile(UUID.randomUUID(), name));
            this.gameMode.changeGameModeForPlayer(GameType.SURVIVAL);
            try {
                Field spawnInvuln = ServerPlayer.class.getDeclaredField("spawnInvulnerableTime");
                spawnInvuln.setAccessible(true);
                spawnInvuln.setInt(this, 0);
            } catch (ReflectiveOperationException e) {
                throw new IllegalStateException("Failed clearing ServerPlayer.spawnInvulnerableTime on DamageableFakePlayer", e);
            }
        }

        @Override
        public boolean isInvulnerableTo(DamageSource source) {
            return false;
        }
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
