package io.github.muxue1230.mig.neoforge.registry;

import io.github.muxue1230.mi.api.MiApi;
import io.github.muxue1230.mig.api.MigConstants;
import io.github.muxue1230.mig.api.component.ArmorPlateData;
import io.github.muxue1230.mig.api.component.AttachmentsData;
import io.github.muxue1230.mig.api.component.HiddenFaultData;
import io.github.muxue1230.mig.api.component.MagazineStateData;
import io.github.muxue1230.mig.api.component.OpticStateData;
import io.github.muxue1230.mig.api.component.ServicePartsData;
import io.github.muxue1230.mig.api.component.WeaponStateData;
import io.github.muxue1230.mig.api.spec.AttachmentSlot;
import io.github.muxue1230.mig.api.spec.PartSpec;
import io.github.muxue1230.mig.core.component.MigDataComponents;
import io.github.muxue1230.mig.neoforge.block.BallisticChronographBlock;
import io.github.muxue1230.mig.neoforge.block.GunsmithBenchBlock;
import io.github.muxue1230.mig.neoforge.block.MagLoaderBlock;
import io.github.muxue1230.mig.neoforge.block.NitrationControlValveBlock;
import io.github.muxue1230.mig.neoforge.blockentity.BallisticChronographBlockEntity;
import io.github.muxue1230.mig.neoforge.blockentity.GunsmithBenchBlockEntity;
import io.github.muxue1230.mig.neoforge.blockentity.MagLoaderBlockEntity;
import io.github.muxue1230.mig.neoforge.blockentity.NitrationControlValveBlockEntity;
import io.github.muxue1230.mig.neoforge.item.MigAmmoItem;
import io.github.muxue1230.mig.neoforge.item.MigArmorPlateItem;
import io.github.muxue1230.mig.neoforge.item.MigMagazineItem;
import io.github.muxue1230.mig.neoforge.item.MigMaterialItem;
import io.github.muxue1230.mig.neoforge.item.MigOpticItem;
import io.github.muxue1230.mig.neoforge.item.MigPartItem;
import io.github.muxue1230.mig.neoforge.item.MigWeaponItem;
import io.github.muxue1230.mig.neoforge.menu.GunsmithBenchMenu;
import io.github.muxue1230.mig.neoforge.menu.MagLoaderMenu;
import io.github.muxue1230.mig.weapon.catalog.MigCanonicalCatalog;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.extensions.IMenuTypeExtension;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

/**
 * Canonical NeoForge registry definitions for all 8 DataComponents, 7 Blocks, 4 BlockEntities,
 * 258 Items, 20 SoundEvents, 2 MenuTypes, and the {@code mig} CreativeModeTab.
 */
public final class MigRegistriesNeo {
    private MigRegistriesNeo() {}

    public static final DeferredRegister.DataComponents DATA_COMPONENTS =
            DeferredRegister.createDataComponents(Registries.DATA_COMPONENT_TYPE, MigConstants.MOD_ID);
    public static final DeferredRegister.Blocks BLOCKS = DeferredRegister.createBlocks(MigConstants.MOD_ID);
    public static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(MigConstants.MOD_ID);
    public static final DeferredRegister<BlockEntityType<?>> BLOCK_ENTITIES =
            DeferredRegister.create(Registries.BLOCK_ENTITY_TYPE, MigConstants.MOD_ID);
    public static final DeferredRegister<SoundEvent> SOUND_EVENTS =
            DeferredRegister.create(Registries.SOUND_EVENT, MigConstants.MOD_ID);
    public static final DeferredRegister<MenuType<?>> MENU_TYPES =
            DeferredRegister.create(Registries.MENU, MigConstants.MOD_ID);
    public static final DeferredRegister<CreativeModeTab> CREATIVE_TABS =
            DeferredRegister.create(Registries.CREATIVE_MODE_TAB, MigConstants.MOD_ID);

    private static final List<DeferredItem<? extends Item>> ALL_ITEMS = new ArrayList<>(260);
    private static final List<DeferredItem<MigWeaponItem>> WEAPON_ITEMS = new ArrayList<>(64);

    // ---- 8 DataComponentTypes (§6 + service parts & part wear) ----

    public static final DeferredHolder<DataComponentType<?>, DataComponentType<WeaponStateData>> WEAPON_STATE =
            DATA_COMPONENTS.registerComponentType("weapon_state", builder -> builder
                    .persistent(MigDataComponents.WEAPON_STATE_CODEC)
                    .networkSynchronized(MigDataComponents.WEAPON_STATE_STREAM_CODEC));

    /**
     * Minecraft 1.21.1's {@code DataComponentType.Builder.build()} auto-generates
     * {@code ByteBufCodecs.fromCodecWithRegistries(codec)} when {@code networkSynchronized} is omitted,
     * which would leak {@link HiddenFaultData} over the wire in {@code ItemStack} sync packets.
     * This explicit redacting stream codec writes zero bytes and always decodes {@link HiddenFaultData#NONE}.
     */
    private static final StreamCodec<RegistryFriendlyByteBuf, HiddenFaultData> REDACTED_HIDDEN_FAULT_STREAM_CODEC =
            new StreamCodec<>() {
                @Override
                public HiddenFaultData decode(RegistryFriendlyByteBuf buf) {
                    return HiddenFaultData.NONE;
                }

                @Override
                public void encode(RegistryFriendlyByteBuf buf, HiddenFaultData value) {
                    // Intentionally write zero bytes: hidden fault identity is strictly server-only.
                }
            };

    /**
     * Server-only hidden fault storage: persists via {@link MigDataComponents#HIDDEN_FAULT_CODEC}
     * and redacts to zero bytes / {@link HiddenFaultData#NONE} on the network stream.
     */
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<HiddenFaultData>> HIDDEN_FAULTS =
            DATA_COMPONENTS.registerComponentType("hidden_faults", builder -> builder
                    .persistent(MigDataComponents.HIDDEN_FAULT_CODEC)
                    .networkSynchronized(REDACTED_HIDDEN_FAULT_STREAM_CODEC));

    public static final DeferredHolder<DataComponentType<?>, DataComponentType<MagazineStateData>> MAGAZINE_STATE =
            DATA_COMPONENTS.registerComponentType("magazine_state", builder -> builder
                    .persistent(MigDataComponents.MAGAZINE_STATE_CODEC)
                    .networkSynchronized(MigDataComponents.MAGAZINE_STATE_STREAM_CODEC));

    public static final DeferredHolder<DataComponentType<?>, DataComponentType<AttachmentsData>> ATTACHMENTS =
            DATA_COMPONENTS.registerComponentType("attachments", builder -> builder
                    .persistent(MigDataComponents.ATTACHMENTS_CODEC)
                    .networkSynchronized(MigDataComponents.ATTACHMENTS_STREAM_CODEC));

    public static final DeferredHolder<DataComponentType<?>, DataComponentType<OpticStateData>> OPTIC_STATE =
            DATA_COMPONENTS.registerComponentType("optic_state", builder -> builder
                    .persistent(MigDataComponents.OPTIC_STATE_CODEC)
                    .networkSynchronized(MigDataComponents.OPTIC_STATE_STREAM_CODEC));

    public static final DeferredHolder<DataComponentType<?>, DataComponentType<ArmorPlateData>> ARMOR_PLATE =
            DATA_COMPONENTS.registerComponentType("armor_plate", builder -> builder
                    .persistent(MigDataComponents.ARMOR_PLATE_CODEC)
                    .networkSynchronized(MigDataComponents.ARMOR_PLATE_STREAM_CODEC));

    public static final DeferredHolder<DataComponentType<?>, DataComponentType<ServicePartsData>> SERVICE_PARTS =
            DATA_COMPONENTS.registerComponentType("service_parts", builder -> builder
                    .persistent(MigDataComponents.SERVICE_PARTS_CODEC)
                    .networkSynchronized(MigDataComponents.SERVICE_PARTS_STREAM_CODEC));

    public static final DeferredHolder<DataComponentType<?>, DataComponentType<Integer>> PART_WEAR =
            DATA_COMPONENTS.registerComponentType("part_wear", builder -> builder
                    .persistent(MigDataComponents.PART_WEAR_CODEC)
                    .networkSynchronized(MigDataComponents.PART_WEAR_STREAM_CODEC));

    // ---- 7 Blocks ----

    private static BlockBehaviour.Properties machineProps() {
        return BlockBehaviour.Properties.of()
                .mapColor(MapColor.METAL)
                .strength(4.5f, 6.0f)
                .sound(SoundType.METAL)
                .requiresCorrectToolForDrops();
    }

    public static final DeferredBlock<Block> RIFLING_MACHINE_CONTROLLER =
            BLOCKS.register("rifling_machine_controller", () -> MiApi.structures().newController(machineProps()));
    public static final DeferredBlock<Block> NITRATION_REACTOR_CONTROLLER =
            BLOCKS.register("nitration_reactor_controller", () -> MiApi.structures().newController(machineProps()));
    public static final DeferredBlock<Block> AMMO_ASSEMBLY_LINE_CONTROLLER =
            BLOCKS.register("ammo_assembly_line_controller", () -> MiApi.structures().newController(machineProps()));

    public static final DeferredBlock<Block> GUNSMITH_BENCH =
            BLOCKS.register("gunsmith_bench", () -> new GunsmithBenchBlock(machineProps()));
    public static final DeferredBlock<Block> MAG_LOADER =
            BLOCKS.register("mag_loader", () -> new MagLoaderBlock(machineProps()));
    public static final DeferredBlock<Block> BALLISTIC_CHRONOGRAPH =
            BLOCKS.register("ballistic_chronograph", () -> new BallisticChronographBlock(machineProps()));
    public static final DeferredBlock<Block> NITRATION_CONTROL_VALVE =
            BLOCKS.register("nitration_control_valve", () -> new NitrationControlValveBlock(machineProps()));

    // ---- 4 Non-Controller BlockEntities ----

    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<GunsmithBenchBlockEntity>> GUNSMITH_BENCH_BE =
            BLOCK_ENTITIES.register("gunsmith_bench", () ->
                    BlockEntityType.Builder.of(GunsmithBenchBlockEntity::new, GUNSMITH_BENCH.get()).build(null));
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<MagLoaderBlockEntity>> MAG_LOADER_BE =
            BLOCK_ENTITIES.register("mag_loader", () ->
                    BlockEntityType.Builder.of(MagLoaderBlockEntity::new, MAG_LOADER.get()).build(null));
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<BallisticChronographBlockEntity>> BALLISTIC_CHRONOGRAPH_BE =
            BLOCK_ENTITIES.register("ballistic_chronograph", () ->
                    BlockEntityType.Builder.of(BallisticChronographBlockEntity::new, BALLISTIC_CHRONOGRAPH.get()).build(null));
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<NitrationControlValveBlockEntity>> NITRATION_CONTROL_VALVE_BE =
            BLOCK_ENTITIES.register("nitration_control_valve", () ->
                    BlockEntityType.Builder.of(NitrationControlValveBlockEntity::new, NITRATION_CONTROL_VALVE.get()).build(null));

    // ---- 2 MenuTypes ----

    public static final DeferredHolder<MenuType<?>, MenuType<GunsmithBenchMenu>> GUNSMITH_BENCH_MENU =
            MENU_TYPES.register("gunsmith_bench", () -> IMenuTypeExtension.create(GunsmithBenchMenu::new));
    public static final DeferredHolder<MenuType<?>, MenuType<MagLoaderMenu>> MAG_LOADER_MENU =
            MENU_TYPES.register("mag_loader", () -> IMenuTypeExtension.create(MagLoaderMenu::new));

    // ---- 20 SoundEvents ----

    public static final DeferredHolder<SoundEvent, SoundEvent> SOUND_FIRE_PISTOL = registerSound("weapon.fire_pistol");
    public static final DeferredHolder<SoundEvent, SoundEvent> SOUND_FIRE_SMG = registerSound("weapon.fire_smg");
    public static final DeferredHolder<SoundEvent, SoundEvent> SOUND_FIRE_RIFLE = registerSound("weapon.fire_rifle");
    public static final DeferredHolder<SoundEvent, SoundEvent> SOUND_FIRE_BATTLE_RIFLE = registerSound("weapon.fire_battle_rifle");
    public static final DeferredHolder<SoundEvent, SoundEvent> SOUND_FIRE_DMR = registerSound("weapon.fire_dmr");
    public static final DeferredHolder<SoundEvent, SoundEvent> SOUND_FIRE_SNIPER = registerSound("weapon.fire_sniper");
    public static final DeferredHolder<SoundEvent, SoundEvent> SOUND_FIRE_SHOTGUN = registerSound("weapon.fire_shotgun");
    public static final DeferredHolder<SoundEvent, SoundEvent> SOUND_FIRE_HEAVY = registerSound("weapon.fire_heavy");
    public static final DeferredHolder<SoundEvent, SoundEvent> SOUND_FIRE_SUPPRESSED = registerSound("weapon.fire_suppressed");
    public static final DeferredHolder<SoundEvent, SoundEvent> SOUND_DRY_FIRE = registerSound("weapon.dry_fire");
    public static final DeferredHolder<SoundEvent, SoundEvent> SOUND_BOLT_RACK = registerSound("weapon.bolt_rack");
    public static final DeferredHolder<SoundEvent, SoundEvent> SOUND_MAG_OUT = registerSound("weapon.mag_out");
    public static final DeferredHolder<SoundEvent, SoundEvent> SOUND_MAG_IN = registerSound("weapon.mag_in");
    public static final DeferredHolder<SoundEvent, SoundEvent> SOUND_FAULT_JAM = registerSound("weapon.fault_jam");
    public static final DeferredHolder<SoundEvent, SoundEvent> SOUND_SUPERSONIC_CRACK = registerSound("weapon.supersonic_crack");
    public static final DeferredHolder<SoundEvent, SoundEvent> SOUND_RIFLING_MACHINE = registerSound("machine.rifling_machine");
    public static final DeferredHolder<SoundEvent, SoundEvent> SOUND_NITRATION_REACTOR = registerSound("machine.nitration_reactor");
    public static final DeferredHolder<SoundEvent, SoundEvent> SOUND_AMMO_ASSEMBLY_LINE = registerSound("machine.ammo_assembly_line");
    public static final DeferredHolder<SoundEvent, SoundEvent> SOUND_MAG_LOADER = registerSound("machine.mag_loader");
    public static final DeferredHolder<SoundEvent, SoundEvent> SOUND_CHRONOGRAPH_BEEP = registerSound("machine.chronograph_beep");

    // ---- 258 Items ----
    // 7 BlockItems
    public static final DeferredItem<BlockItem> ITEM_RIFLING_MACHINE_CONTROLLER = regBlockItem("rifling_machine_controller", RIFLING_MACHINE_CONTROLLER);
    public static final DeferredItem<BlockItem> ITEM_NITRATION_REACTOR_CONTROLLER = regBlockItem("nitration_reactor_controller", NITRATION_REACTOR_CONTROLLER);
    public static final DeferredItem<BlockItem> ITEM_AMMO_ASSEMBLY_LINE_CONTROLLER = regBlockItem("ammo_assembly_line_controller", AMMO_ASSEMBLY_LINE_CONTROLLER);
    public static final DeferredItem<BlockItem> ITEM_GUNSMITH_BENCH = regBlockItem("gunsmith_bench", GUNSMITH_BENCH);
    public static final DeferredItem<BlockItem> ITEM_MAG_LOADER = regBlockItem("mag_loader", MAG_LOADER);
    public static final DeferredItem<BlockItem> ITEM_BALLISTIC_CHRONOGRAPH = regBlockItem("ballistic_chronograph", BALLISTIC_CHRONOGRAPH);
    public static final DeferredItem<BlockItem> ITEM_NITRATION_CONTROL_VALVE = regBlockItem("nitration_control_valve", NITRATION_CONTROL_VALVE);

    // 11 Named Weapon Constants (64 total weapons registered in static block below)
    public static final DeferredItem<MigWeaponItem> WEAPON_M357_SERVICE = regWeapon("weapon_m357_service");
    public static final DeferredItem<MigWeaponItem> WEAPON_M870 = regWeapon("weapon_m870");
    public static final DeferredItem<MigWeaponItem> WEAPON_M24 = regWeapon("weapon_m24");
    public static final DeferredItem<MigWeaponItem> WEAPON_M9 = regWeapon("weapon_m9");
    public static final DeferredItem<MigWeaponItem> WEAPON_K54_9 = regWeapon("weapon_k54_9");
    public static final DeferredItem<MigWeaponItem> WEAPON_AKM = regWeapon("weapon_akm");
    public static final DeferredItem<MigWeaponItem> WEAPON_M17 = regWeapon("weapon_m17");
    public static final DeferredItem<MigWeaponItem> WEAPON_M4A1 = regWeapon("weapon_m4a1");
    public static final DeferredItem<MigWeaponItem> WEAPON_M110 = regWeapon("weapon_m110");
    public static final DeferredItem<MigWeaponItem> WEAPON_M240B = regWeapon("weapon_m240b");
    public static final DeferredItem<MigWeaponItem> WEAPON_M107 = regWeapon("weapon_m107");

    static {
        // Remaining 53 Weapons (64 total including the 11 named static holders above)
        var namedWeaponIds = java.util.Set.of(
                MigCanonicalCatalog.WEAPON_M357_SERVICE,
                MigCanonicalCatalog.WEAPON_M870,
                MigCanonicalCatalog.WEAPON_M24,
                MigCanonicalCatalog.WEAPON_M9,
                MigCanonicalCatalog.WEAPON_K54_9,
                MigCanonicalCatalog.WEAPON_AKM,
                MigCanonicalCatalog.WEAPON_M17,
                MigCanonicalCatalog.WEAPON_M4A1,
                MigCanonicalCatalog.WEAPON_M110,
                MigCanonicalCatalog.WEAPON_M240B,
                MigCanonicalCatalog.WEAPON_M107
        );
        for (ResourceLocation weaponId : MigCanonicalCatalog.allWeapons().keySet()) {
            if (!namedWeaponIds.contains(weaponId)) {
                regWeapon(weaponId.getPath());
            }
        }
        // 47 Ammos
        for (ResourceLocation ammoId : MigCanonicalCatalog.allAmmos().keySet()) {
            regAmmo(ammoId.getPath());
        }
        // 10 Optics
        var opticIds = MigCanonicalCatalog.allOptics().keySet();
        for (ResourceLocation opticId : opticIds) {
            regOptic(opticId.getPath());
        }
        // 67 Non-optic Parts (rails, adapters, muzzles, underbarrels, stocks, magazines/drums/belts)
        for (PartSpec part : MigCanonicalCatalog.allParts().values()) {
            if (opticIds.contains(part.id())) {
                continue;
            }
            if (part.slot() == AttachmentSlot.MAGAZINE && !part.compatibleCalibers().isEmpty()) {
                ResourceLocation caliberId = part.compatibleCalibers().iterator().next();
                regMag(part.id().getPath(), caliberId, Math.max(1, part.capacity()));
            } else {
                regPart(part.id().getPath());
            }
        }

        // 4 Armor Plates
        for (ResourceLocation plateId : MigCanonicalCatalog.allArmorPlates().keySet()) {
            regPlate(plateId.getPath());
        }

        // 59 Industrial Tooling, Barrels, Service Parts, Receivers, Propellants & Munitions Intermediates
        regMat("rifling_broach", "r2", false);
        regMat("barrel_revolver_r1", "r1", false);
        regMat("barrel_pistol_r1", "r1", false);
        regMat("barrel_shotgun_r1", "r1", false);
        regMat("barrel_shotgun_std", "r2", false);
        regMat("barrel_rifle_r1", "r1", false);
        regMat("barrel_blank_pistol", "r2", false);
        regMat("barrel_blank_rifle", "r2", false);
        regMat("barrel_blank_heavy", "r4", false);
        regMat("barrel_pistol_std", "r2", false);
        regMat("barrel_rifle_std", "r2", false);
        regMat("barrel_pistol_match", "r3", false);
        regMat("barrel_rifle_match", "r3", false);
        regMat("barrel_heavy_match", "r4", false);
        regMat("barrel_magnum_match", "r4", false);

        regMat("receiver_revolver", "r1", false);
        regMat("receiver_pistol_r1", "r1", false);
        regMat("receiver_smg_r1", "r1", false);
        regMat("receiver_shotgun", "r1", false);
        regMat("receiver_bolt_action", "r1", false);
        regMat("receiver_pistol", "r2", false);
        regMat("receiver_stamped", "r2", false);
        regMat("receiver_precision", "r3", false);
        regMat("receiver_anti_materiel", "r4", false);
        regMat("bolt_carrier_group", "r2", false);
        regMat("bolt_carrier_match", "r3", false);
        regMat("trigger_assembly", "r1", false);
        regMat("trigger_match", "r3", false);
        regMat("recoil_spring_std", "r1", false);
        regMat("recoil_spring_heavy", "r2", false);
        regMat("recoil_spring_light", "r3", false);
        regMat("polymer_furniture", "r3", false);

        regMat("black_powder", "r1", true);
        regMat("primer_percussion", "r1", true);
        regMat("primer_boxer", "r2", true);
        regMat("nitrocellulose", "r2", true);
        regMat("smokeless_propellant", "r2", true);
        regMat("progressive_propellant", "r3", true);
        regMat("casing_357", "r1", false);
        regMat("hull_12ga", "r1", false);
        regMat("casing_9x19", "r2", false);
        regMat("casing_762x39", "r2", false);
        regMat("casing_556x45", "r3", false);
        regMat("casing_762x51", "r1", false);
        regMat("casing_127x99", "r4", false);
        regMat("casing_45acp", "r1", false);
        regMat("casing_545x39", "r2", false);
        regMat("casing_762x54r", "r1", false);
        regMat("casing_57x28", "r3", false);
        regMat("casing_9x39", "r3", false);
        regMat("casing_338lm", "r4", false);
        regMat("casing_58x42", "r3", false);
        regMat("proj_lead_core", "r1", false);
        regMat("proj_fmj_jacketed", "r2", false);
        regMat("proj_steel_penetrator", "r3", false);
        regMat("proj_tungsten_core", "r4", false);
        regMat("tracer_compound", "r3", true);
        regMat("incendiary_compound", "r4", true);
        regMat("ir_bolometer_core", "r4", false);
    }

    public static final DeferredHolder<CreativeModeTab, CreativeModeTab> MIG_TAB = CREATIVE_TABS.register("mig", () ->
            CreativeModeTab.builder()
                    .title(Component.translatable("itemGroup.mig"))
                    .icon(() -> new ItemStack(WEAPON_M4A1.get()))
                    .displayItems((params, output) -> {
                        for (DeferredItem<? extends Item> item : ALL_ITEMS) {
                            output.accept(item.get());
                        }
                    })
                    .build());

    /**
     * Registers all DeferredRegisters onto the mod event bus and tracks multiblock controllers
     * BEFORE {@code BlockEntityType} registration.
     */
    public static void register(IEventBus modBus) {
        DATA_COMPONENTS.register(modBus);
        BLOCKS.register(modBus);
        // Track controllers in mod constructor BEFORE BlockEntityType registration
        MiApi.structures().trackController(RIFLING_MACHINE_CONTROLLER);
        MiApi.structures().trackController(NITRATION_REACTOR_CONTROLLER);
        MiApi.structures().trackController(AMMO_ASSEMBLY_LINE_CONTROLLER);
        BLOCK_ENTITIES.register(modBus);
        ITEMS.register(modBus);
        SOUND_EVENTS.register(modBus);
        MENU_TYPES.register(modBus);
        CREATIVE_TABS.register(modBus);
    }

    public static List<DeferredItem<MigWeaponItem>> weaponItems() {
        return List.copyOf(WEAPON_ITEMS);
    }

    public static List<DeferredItem<? extends Item>> allItems() {
        return List.copyOf(ALL_ITEMS);
    }

    private static <T extends Item> DeferredItem<T> track(DeferredItem<T> item) {
        ALL_ITEMS.add(item);
        return item;
    }

    private static DeferredItem<BlockItem> regBlockItem(String name, DeferredBlock<Block> block) {
        return track(ITEMS.registerSimpleBlockItem(name, block));
    }

    private static DeferredItem<MigWeaponItem> regWeapon(String name) {
        ResourceLocation id = ResourceLocation.fromNamespaceAndPath(MigConstants.MOD_ID, name);
        DeferredItem<MigWeaponItem> item = ITEMS.register(name, () -> new MigWeaponItem(id, new Item.Properties()));
        WEAPON_ITEMS.add(item);
        return track(item);
    }

    private static DeferredItem<MigAmmoItem> regAmmo(String name) {
        ResourceLocation id = ResourceLocation.fromNamespaceAndPath(MigConstants.MOD_ID, name);
        return track(ITEMS.register(name, () -> new MigAmmoItem(id, new Item.Properties())));
    }

    private static DeferredItem<MigOpticItem> regOptic(String name) {
        ResourceLocation id = ResourceLocation.fromNamespaceAndPath(MigConstants.MOD_ID, name);
        return track(ITEMS.register(name, () -> new MigOpticItem(id, new Item.Properties())));
    }

    private static DeferredItem<MigPartItem> regPart(String name) {
        ResourceLocation id = ResourceLocation.fromNamespaceAndPath(MigConstants.MOD_ID, name);
        return track(ITEMS.register(name, () -> new MigPartItem(id, new Item.Properties())));
    }

    private static DeferredItem<MigMagazineItem> regMag(String name, ResourceLocation caliberId, int capacity) {
        ResourceLocation id = ResourceLocation.fromNamespaceAndPath(MigConstants.MOD_ID, name);
        return track(ITEMS.register(name, () -> new MigMagazineItem(id, caliberId, capacity, new Item.Properties())));
    }

    private static DeferredItem<MigArmorPlateItem> regPlate(String name) {
        ResourceLocation id = ResourceLocation.fromNamespaceAndPath(MigConstants.MOD_ID, name);
        return track(ITEMS.register(name, () -> new MigArmorPlateItem(id, new Item.Properties())));
    }

    private static DeferredItem<MigMaterialItem> regMat(String name, String tier, boolean hazardous) {
        return track(ITEMS.register(name, () -> new MigMaterialItem(tier, hazardous, new Item.Properties())));
    }

    private static DeferredHolder<SoundEvent, SoundEvent> registerSound(String path) {
        ResourceLocation id = ResourceLocation.fromNamespaceAndPath(MigConstants.MOD_ID, path);
        return SOUND_EVENTS.register(path, () -> SoundEvent.createVariableRangeEvent(id));
    }
}
