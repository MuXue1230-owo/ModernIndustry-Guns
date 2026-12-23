package io.github.muxue1230.mig.industry.machine;

import io.github.muxue1230.mig.api.MigConstants;
import io.github.muxue1230.mig.api.component.ArmorPlateData;
import io.github.muxue1230.mig.api.component.AttachmentsData;
import io.github.muxue1230.mig.api.component.HiddenFaultData;
import io.github.muxue1230.mig.api.component.OpticStateData;
import io.github.muxue1230.mig.api.component.WeaponStateData;
import io.github.muxue1230.mig.api.spec.ArmorPlateSpec;
import io.github.muxue1230.mig.api.spec.AttachmentSlot;
import io.github.muxue1230.mig.api.spec.FireMode;
import io.github.muxue1230.mig.api.spec.OpticSpec;
import io.github.muxue1230.mig.api.spec.PartSpec;
import io.github.muxue1230.mig.api.spec.TechTier;
import io.github.muxue1230.mig.api.spec.WeaponSpec;
import io.github.muxue1230.mig.api.weapon.FaultType;
import io.github.muxue1230.mig.api.weapon.WeaponFsmState;
import io.github.muxue1230.mig.weapon.catalog.MigCanonicalCatalog;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.Container;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ArmorItem;
import net.minecraft.world.item.ElytraItem;
import net.minecraft.world.item.Equipable;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

/**
 * Pure-Java core state, crafting, repair, barrel swap, attachment mounting, fault diagnostic/clearing,
 * and research-dossier authoring logic for the single-block {@code mig:gunsmith_bench}.
 */
public final class GunsmithBenchCore {
    public static final ResourceLocation BLOCK_ID = ResourceLocation.fromNamespaceAndPath(MigConstants.MOD_ID, "gunsmith_bench");
    public static final ResourceLocation TECHNICAL_DOSSIER_ID = ResourceLocation.fromNamespaceAndPath("mi", "technical_dossier");

    public static final int SLOT_WEAPON = 0;
    public static final int SLOT_PART = 1;
    public static final int SLOT_AUX_1 = 2;
    public static final int SLOT_AUX_2 = 3;
    public static final int SLOT_AUX_3 = 4;
    public static final int SLOT_AUX_4 = 5;
    public static final int SLOT_AUX_5 = 6;
    public static final int SLOT_AUX_6 = 7;
    public static final int SLOT_OUTPUT = 8;
    public static final int CONTAINER_SIZE = 9;

    public record ItemReq(ResourceLocation itemId, int count) {}

    public record BenchRecipe(
            ResourceLocation outputWeaponId,
            List<ItemReq> inputs
    ) {}

    public record FaultDiagnostic(
            boolean faulted,
            FaultType faultType,
            int clearanceMask,
            long originTick
    ) {}

    public record OperationResult(
            boolean success,
            String code
    ) {
        public static final OperationResult OK = new OperationResult(true, "ok");

        public static OperationResult fail(String code) {
            return new OperationResult(false, code);
        }
    }

    public static final Map<ResourceLocation, List<ItemReq>> DOSSIER_AUTHORING_REQS = Map.of(
            ResourceLocation.fromNamespaceAndPath(MigConstants.MOD_ID, "smokeless_nitration"),
            List.of(
                    req("minecraft", "paper", 8),
                    req("minecraft", "ink_sac", 1),
                    req("minecraft", "blaze_powder", 2),
                    req("mi", "control_board", 1),
                    req(MigConstants.MOD_ID, "black_powder", 4)
            ),
            ResourceLocation.fromNamespaceAndPath(MigConstants.MOD_ID, "match_rifling"),
            List.of(
                    req("minecraft", "paper", 8),
                    req("minecraft", "ink_sac", 1),
                    req("mi", "carbide_tool", 1),
                    req("mi", "silicon_wafer", 1),
                    req("mi", "advanced_control_board", 1),
                    req(MigConstants.MOD_ID, "barrel_rifle_std", 1)
            ),
            ResourceLocation.fromNamespaceAndPath(MigConstants.MOD_ID, "tungsten_penetrator"),
            List.of(
                    req("minecraft", "paper", 8),
                    req("minecraft", "ink_sac", 1),
                    req("mi", "precision_casting_controller", 1),
                    req("mi", "tungsten_carbide_dust", 4),
                    req("mi", "titanium_sponge", 2),
                    req("minecraft", "ender_pearl", 1)
            ),
            ResourceLocation.fromNamespaceAndPath(MigConstants.MOD_ID, "composite_armor_optics"),
            List.of(
                    req("minecraft", "paper", 8),
                    req("minecraft", "ink_sac", 1),
                    req("mi", "titanium_sponge", 2),
                    req("mi", "tungsten_carbide_dust", 2),
                    req("mi", "polyethylene", 4),
                    req("mi", "quartz_lens", 2),
                    req("mi", "advanced_control_board", 1)
            )
    );

    public static final Map<ResourceLocation, BenchRecipe> WEAPON_RECIPES = Map.ofEntries(
            Map.entry(MigCanonicalCatalog.WEAPON_M357_SERVICE, new BenchRecipe(MigCanonicalCatalog.WEAPON_M357_SERVICE, List.of(
                    req(MigConstants.MOD_ID, "barrel_revolver_r1", 1),
                    req(MigConstants.MOD_ID, "receiver_revolver", 1),
                    req(MigConstants.MOD_ID, "trigger_assembly", 1),
                    req("minecraft", "oak_planks", 1)
            ))),
            Map.entry(MigCanonicalCatalog.WEAPON_M870, new BenchRecipe(MigCanonicalCatalog.WEAPON_M870, List.of(
                    req(MigConstants.MOD_ID, "barrel_shotgun_r1", 1),
                    req(MigConstants.MOD_ID, "receiver_shotgun", 1),
                    req(MigConstants.MOD_ID, "trigger_assembly", 1),
                    req("minecraft", "oak_planks", 2)
            ))),
            Map.entry(MigCanonicalCatalog.WEAPON_M24, new BenchRecipe(MigCanonicalCatalog.WEAPON_M24, List.of(
                    req(MigConstants.MOD_ID, "barrel_rifle_r1", 1),
                    req(MigConstants.MOD_ID, "receiver_bolt_action", 1),
                    req(MigConstants.MOD_ID, "trigger_assembly", 1),
                    req("mi", "steel_rod", 1)
            ))),
            Map.entry(MigCanonicalCatalog.WEAPON_M9, new BenchRecipe(MigCanonicalCatalog.WEAPON_M9, List.of(
                    req(MigConstants.MOD_ID, "barrel_pistol_std", 1),
                    req(MigConstants.MOD_ID, "receiver_pistol", 1),
                    req(MigConstants.MOD_ID, "trigger_assembly", 1),
                    req(MigConstants.MOD_ID, "mag_m9_15", 1)
            ))),
            Map.entry(MigCanonicalCatalog.WEAPON_K54_9, new BenchRecipe(MigCanonicalCatalog.WEAPON_K54_9, List.of(
                    req(MigConstants.MOD_ID, "barrel_pistol_std", 1),
                    req(MigConstants.MOD_ID, "receiver_stamped", 1),
                    req(MigConstants.MOD_ID, "bolt_carrier_group", 1),
                    req(MigConstants.MOD_ID, "trigger_assembly", 1),
                    req(MigConstants.MOD_ID, "mag_k54_9_30", 1)
            ))),
            Map.entry(MigCanonicalCatalog.WEAPON_AKM, new BenchRecipe(MigCanonicalCatalog.WEAPON_AKM, List.of(
                    req(MigConstants.MOD_ID, "barrel_rifle_std", 1),
                    req(MigConstants.MOD_ID, "receiver_stamped", 1),
                    req(MigConstants.MOD_ID, "bolt_carrier_group", 1),
                    req(MigConstants.MOD_ID, "trigger_assembly", 1),
                    req(MigConstants.MOD_ID, "mag_akm_30", 1)
            ))),
            Map.entry(MigCanonicalCatalog.WEAPON_M17, new BenchRecipe(MigCanonicalCatalog.WEAPON_M17, List.of(
                    req(MigConstants.MOD_ID, "barrel_pistol_match", 1),
                    req(MigConstants.MOD_ID, "receiver_precision", 1),
                    req(MigConstants.MOD_ID, "polymer_furniture", 1),
                    req(MigConstants.MOD_ID, "trigger_assembly", 1),
                    req(MigConstants.MOD_ID, "mag_m17_17", 1)
            ))),
            Map.entry(MigCanonicalCatalog.WEAPON_M4A1, new BenchRecipe(MigCanonicalCatalog.WEAPON_M4A1, List.of(
                    req(MigConstants.MOD_ID, "barrel_rifle_match", 1),
                    req(MigConstants.MOD_ID, "receiver_precision", 1),
                    req(MigConstants.MOD_ID, "bolt_carrier_group", 1),
                    req(MigConstants.MOD_ID, "polymer_furniture", 1),
                    req(MigConstants.MOD_ID, "mag_m4a1_30", 1)
            ))),
            Map.entry(MigCanonicalCatalog.WEAPON_M110, new BenchRecipe(MigCanonicalCatalog.WEAPON_M110, List.of(
                    req(MigConstants.MOD_ID, "barrel_rifle_match", 1),
                    req(MigConstants.MOD_ID, "receiver_precision", 1),
                    req(MigConstants.MOD_ID, "bolt_carrier_group", 1),
                    req(MigConstants.MOD_ID, "polymer_furniture", 1),
                    req(MigConstants.MOD_ID, "mag_m110_20", 1)
            ))),
            Map.entry(MigCanonicalCatalog.WEAPON_M240B, new BenchRecipe(MigCanonicalCatalog.WEAPON_M240B, List.of(
                    req(MigConstants.MOD_ID, "barrel_rifle_match", 1),
                    req(MigConstants.MOD_ID, "receiver_precision", 2),
                    req(MigConstants.MOD_ID, "bolt_carrier_group", 1),
                    req(MigConstants.MOD_ID, "part_folding_bipod", 1),
                    req(MigConstants.MOD_ID, "mag_m240b_100", 1)
            ))),
            Map.entry(MigCanonicalCatalog.WEAPON_M107, new BenchRecipe(MigCanonicalCatalog.WEAPON_M107, List.of(
                    req(MigConstants.MOD_ID, "barrel_heavy_match", 1),
                    req(MigConstants.MOD_ID, "receiver_anti_materiel", 1),
                    req(MigConstants.MOD_ID, "bolt_carrier_group", 1),
                    req(MigConstants.MOD_ID, "part_muzzle_brake_127", 1),
                    req(MigConstants.MOD_ID, "mag_m107_10", 1)
            )))
    );

    private final ComponentStorageAdapter storage;

    public GunsmithBenchCore() {
        this(ComponentStorageAdapter.LIVE);
    }

    public GunsmithBenchCore(ComponentStorageAdapter storage) {
        this.storage = Objects.requireNonNull(storage, "storage");
    }

    /**
     * Server-side bench diagnostic inspection (reveals {@link HiddenFaultData} on the gunsmith bench UI only).
     */
    public FaultDiagnostic inspectFault(ItemStack weaponStack) {
        if (weaponStack.isEmpty()) {
            return new FaultDiagnostic(false, FaultType.NONE, 0, 0L);
        }
        HiddenFaultData hidden = storage.readHiddenFault(weaponStack);
        return new FaultDiagnostic(hidden.isFaulted(), hidden.faultType(), hidden.clearanceMask(), hidden.originTick());
    }

    /**
     * Clears any server-side fault on the firearm in {@link #SLOT_WEAPON}.
     */
    public OperationResult clearFault(Container container) {
        ItemStack weaponStack = container.getItem(SLOT_WEAPON);
        if (weaponStack.isEmpty()) {
            return OperationResult.fail("missing_weapon");
        }
        WeaponSpec spec = resolveWeaponSpec(weaponStack);
        if (spec == null) {
            return OperationResult.fail("not_a_weapon");
        }
        WeaponStateData state = storage.readWeaponState(weaponStack);
        HiddenFaultData fault = storage.readHiddenFault(weaponStack);
        if (!fault.isFaulted()
                && state.fsmState() != WeaponFsmState.FAULTED
                && state.fsmState() != WeaponFsmState.CLEARING_STAGE_1
                && state.fsmState() != WeaponFsmState.CLEARING_STAGE_2) {
            return OperationResult.fail("no_fault");
        }
        WeaponFsmState nextFsm = (!spec.openBolt() && state.hasChamberedRound() && state.fireMode() != FireMode.SAFE)
                ? WeaponFsmState.READY
                : WeaponFsmState.IDLE;
        WeaponStateData cleared = new WeaponStateData(
                nextFsm, state.fireMode(), state.chamberedAmmoId(),
                state.barrelTemp01K(), state.barrelWearBp(), state.foulingBp(),
                false, 0, 0, FaultType.NONE
        );
        storage.writeWeaponState(weaponStack, cleared);
        storage.writeHiddenFault(weaponStack, HiddenFaultData.NONE);
        container.setChanged();
        return OperationResult.OK;
    }

    /**
     * Mounts the attachment or optic from {@link #SLOT_PART} onto the firearm in {@link #SLOT_WEAPON}.
     * Any previously mounted attachment in the same slot is placed into {@link #SLOT_OUTPUT} if empty.
     */
    public OperationResult mountAttachment(Container container) {
        ItemStack weaponStack = container.getItem(SLOT_WEAPON);
        ItemStack partStack = container.getItem(SLOT_PART);
        if (weaponStack.isEmpty() || partStack.isEmpty()) {
            return OperationResult.fail("missing_inputs");
        }
        WeaponSpec weapon = resolveWeaponSpec(weaponStack);
        if (weapon == null) {
            if (isChestArmor(weaponStack)) {
                return installArmorPlate(container);
            }
            return OperationResult.fail("not_a_weapon");
        }
        ResourceLocation partId = storage.itemId(partStack);
        if (partId == null) {
            return OperationResult.fail("unknown_part");
        }

        OpticSpec optic = MigCanonicalCatalog.findOptic(partId).orElse(null);
        PartSpec part = MigCanonicalCatalog.findPart(partId).orElse(null);
        AttachmentSlot targetSlot;
        if (optic != null) {
            MigCanonicalCatalog.AttachmentValidationResult res = MigCanonicalCatalog.validateOptic(weapon, optic);
            if (!res.valid()) {
                return OperationResult.fail("incompatible_" + res.reason().name().toLowerCase());
            }
            targetSlot = AttachmentSlot.OPTIC;
        } else if (part != null) {
            MigCanonicalCatalog.AttachmentValidationResult res = MigCanonicalCatalog.validateAttachment(weapon, part.slot(), part);
            if (!res.valid()) {
                return OperationResult.fail("incompatible_" + res.reason().name().toLowerCase());
            }
            targetSlot = part.slot();
        } else {
            return OperationResult.fail("not_an_attachment");
        }

        AttachmentsData attachments = storage.readAttachments(weaponStack);
        ResourceLocation previousId = attachments.get(targetSlot);
        if (previousId != null) {
            if (!container.getItem(SLOT_OUTPUT).isEmpty()) {
                return OperationResult.fail("output_occupied");
            }
            Optional<Item> prevItem = storage.findItem(previousId);
            if (prevItem.isPresent()) {
                container.setItem(SLOT_OUTPUT, new ItemStack(prevItem.get(), 1));
            }
        }

        AttachmentsData nextAttachments = attachments.withSlot(targetSlot, partId);
        storage.writeAttachments(weaponStack, nextAttachments);
        if (optic != null) {
            storage.writeOpticState(weaponStack, new OpticStateData(0, optic.zeroMinM(), 5, false));
        }

        partStack.shrink(1);
        if (partStack.isEmpty()) {
            container.setItem(SLOT_PART, ItemStack.EMPTY);
        }
        container.setChanged();
        return OperationResult.OK;
    }

    /**
     * Unmounts an attachment from {@code slot} on the firearm in {@link #SLOT_WEAPON} into {@link #SLOT_OUTPUT}.
     */
    public OperationResult unmountAttachment(Container container, AttachmentSlot slot) {
        ItemStack weaponStack = container.getItem(SLOT_WEAPON);
        if (weaponStack.isEmpty()) {
            return OperationResult.fail("missing_weapon");
        }
        if (!container.getItem(SLOT_OUTPUT).isEmpty()) {
            return OperationResult.fail("output_occupied");
        }
        AttachmentsData attachments = storage.readAttachments(weaponStack);
        ResourceLocation current = attachments.get(slot);
        if (current == null) {
            return OperationResult.fail("slot_empty");
        }
        Optional<Item> item = storage.findItem(current);
        if (item.isEmpty()) {
            return OperationResult.fail("unknown_part_item");
        }
        container.setItem(SLOT_OUTPUT, new ItemStack(item.get(), 1));
        storage.writeAttachments(weaponStack, attachments.withSlot(slot, null));
        container.setChanged();
        return OperationResult.OK;
    }

    /**
     * Installs an NIJ armor plate ({@code mig:plate_*}) from {@link #SLOT_PART} onto a chestplate
     * in {@link #SLOT_WEAPON}, writing {@code mig:armor_plate} ({@link ArmorPlateData}).
     * Any previously installed intact plate is returned to {@link #SLOT_OUTPUT} if empty.
     */
    public OperationResult installArmorPlate(Container container) {
        ItemStack chestStack = container.getItem(SLOT_WEAPON);
        ItemStack plateStack = container.getItem(SLOT_PART);
        if (chestStack.isEmpty() || plateStack.isEmpty()) {
            return OperationResult.fail("missing_inputs");
        }
        if (!isChestArmor(chestStack)) {
            return OperationResult.fail("not_a_chestplate");
        }
        if (chestStack.getCount() != 1) {
            return OperationResult.fail("stacked_armor");
        }
        ResourceLocation plateId = storage.itemId(plateStack);
        ArmorPlateSpec plateSpec = plateId != null ? MigCanonicalCatalog.findArmorPlate(plateId).orElse(null) : null;
        if (plateSpec == null) {
            return OperationResult.fail("not_an_armor_plate");
        }

        ArmorPlateData plateItemData = storage.readArmorPlate(plateStack);
        if (plateItemData != null && !plateItemData.isIntact()) {
            return OperationResult.fail("plate_destroyed");
        }
        int integrityBp = plateItemData != null ? plateItemData.integrityBp() : plateSpec.maxIntegrityBp();

        ArmorPlateData previous = storage.readArmorPlate(chestStack);
        if (previous != null && previous.isIntact()) {
            if (!container.getItem(SLOT_OUTPUT).isEmpty()) {
                return OperationResult.fail("output_occupied");
            }
            Optional<Item> prevItem = storage.findItem(previous.plateId());
            if (prevItem.isPresent()) {
                ItemStack prevOut = new ItemStack(prevItem.get(), 1);
                storage.writeArmorPlate(prevOut, previous);
                container.setItem(SLOT_OUTPUT, prevOut);
            }
        }

        storage.writeArmorPlate(chestStack, new ArmorPlateData(plateSpec.id(), integrityBp));
        plateStack.shrink(1);
        if (plateStack.isEmpty()) {
            container.setItem(SLOT_PART, ItemStack.EMPTY);
        }
        container.setChanged();
        return OperationResult.OK;
    }

    /**
     * Removes an installed NIJ armor plate from the chestplate in {@link #SLOT_WEAPON}
     * into {@link #SLOT_OUTPUT}.
     */
    public OperationResult removeArmorPlate(Container container) {
        ItemStack chestStack = container.getItem(SLOT_WEAPON);
        if (chestStack.isEmpty()) {
            return OperationResult.fail("missing_weapon");
        }
        if (!isChestArmor(chestStack)) {
            return OperationResult.fail("not_a_chestplate");
        }
        ArmorPlateData current = storage.readArmorPlate(chestStack);
        if (current == null) {
            return OperationResult.fail("no_plate_installed");
        }
        if (current.isIntact()) {
            if (!container.getItem(SLOT_OUTPUT).isEmpty()) {
                return OperationResult.fail("output_occupied");
            }
            Optional<Item> item = storage.findItem(current.plateId());
            if (item.isEmpty()) {
                return OperationResult.fail("unknown_plate_item");
            }
            ItemStack out = new ItemStack(item.get(), 1);
            storage.writeArmorPlate(out, current);
            container.setItem(SLOT_OUTPUT, out);
        }
        storage.clearArmorPlate(chestStack);
        container.setChanged();
        return OperationResult.OK;
    }

    /**
     * Replaces the firearm's barrel with a compatible replacement barrel in {@link #SLOT_PART},
     * resetting barrel wear and fouling to {@code 0} and temperature to ambient {@code 2932}.
     */
    public OperationResult swapBarrel(Container container) {
        ItemStack weaponStack = container.getItem(SLOT_WEAPON);
        ItemStack barrelStack = container.getItem(SLOT_PART);
        if (weaponStack.isEmpty() || barrelStack.isEmpty()) {
            return OperationResult.fail("missing_inputs");
        }
        WeaponSpec weapon = resolveWeaponSpec(weaponStack);
        if (weapon == null) {
            if (isChestArmor(weaponStack)) {
                return installArmorPlate(container);
            }
            return OperationResult.fail("not_a_weapon");
        }
        ResourceLocation barrelId = storage.itemId(barrelStack);
        if (barrelId == null || !isBarrelCompatible(weapon, barrelId)) {
            return OperationResult.fail("incompatible_barrel");
        }

        WeaponStateData state = storage.readWeaponState(weaponStack);
        WeaponStateData refreshed = new WeaponStateData(
                state.fsmState(), state.fireMode(), state.chamberedAmmoId(),
                MigConstants.AMBIENT_TEMP_01K, 0, 0,
                state.boltLocked(), state.stateTimerTicks(), 0, FaultType.NONE
        );
        storage.writeWeaponState(weaponStack, refreshed);
        int barrelWorkmanship = storage.readWorkmanship(barrelStack);
        storage.writeWorkmanship(weaponStack, barrelWorkmanship);

        barrelStack.shrink(1);
        if (barrelStack.isEmpty()) {
            container.setItem(SLOT_PART, ItemStack.EMPTY);
        }
        container.setChanged();
        return OperationResult.OK;
    }

    /**
     * Repairs barrel wear and removes propellant fouling using a maintenance material in {@link #SLOT_PART}.
     */
    public OperationResult repairAndClean(Container container) {
        ItemStack weaponStack = container.getItem(SLOT_WEAPON);
        ItemStack matStack = container.getItem(SLOT_PART);
        if (weaponStack.isEmpty() || matStack.isEmpty()) {
            return OperationResult.fail("missing_inputs");
        }
        if (resolveWeaponSpec(weaponStack) == null) {
            return OperationResult.fail("not_a_weapon");
        }
        ResourceLocation matId = storage.itemId(matStack);
        if (matId == null) {
            return OperationResult.fail("unknown_material");
        }
        int wearRestoreBp = switch (matId.toString()) {
            case "mi:alloy_steel_plate", "mi:superalloy_plate" -> 5_000;
            case "mi:steel_plate", "mi:steel_rod" -> 2_500;
            default -> 0;
        };
        int foulingClearBp = switch (matId.toString()) {
            case "mi:cutting_fluid", "minecraft:paper", "mi:steel_plate", "mi:alloy_steel_plate" -> 10_000;
            default -> 0;
        };
        if (wearRestoreBp == 0 && foulingClearBp == 0) {
            return OperationResult.fail("invalid_repair_material");
        }

        WeaponStateData state = storage.readWeaponState(weaponStack);
        if (state.barrelWearBp() == 0 && state.foulingBp() == 0) {
            return OperationResult.fail("already_mint");
        }

        int nextWear = Math.max(0, state.barrelWearBp() - wearRestoreBp);
        int nextFouling = Math.max(0, state.foulingBp() - foulingClearBp);
        WeaponStateData repaired = new WeaponStateData(
                state.fsmState(), state.fireMode(), state.chamberedAmmoId(),
                state.barrelTemp01K(), nextWear, nextFouling,
                state.boltLocked(), state.stateTimerTicks(), state.cookOffTicks(), FaultType.NONE
        );
        storage.writeWeaponState(weaponStack, repaired);
        matStack.shrink(1);
        if (matStack.isEmpty()) {
            container.setItem(SLOT_PART, ItemStack.EMPTY);
        }
        container.setChanged();
        return OperationResult.OK;
    }

    /**
     * Authors a survival {@code mi:technical_dossier} with {@code mi:research_topic = topicId}
     * from items across input slots {@code 0..7} into {@link #SLOT_OUTPUT}.
     */
    public OperationResult authorDossier(Container container, ResourceLocation topicId) {
        List<ItemReq> reqs = DOSSIER_AUTHORING_REQS.get(topicId);
        if (reqs == null) {
            return OperationResult.fail("unknown_topic");
        }
        if (!container.getItem(SLOT_OUTPUT).isEmpty()) {
            return OperationResult.fail("output_occupied");
        }
        if (!hasAllInputs(container, reqs)) {
            return OperationResult.fail("missing_ingredients");
        }
        Optional<Item> dossierItem = storage.findItem(TECHNICAL_DOSSIER_ID);
        if (dossierItem.isEmpty()) {
            return OperationResult.fail("dossier_item_unregistered");
        }
        consumeInputs(container, reqs);
        ItemStack dossier = new ItemStack(dossierItem.get(), 1);
        storage.writeResearchTopic(dossier, topicId);
        container.setItem(SLOT_OUTPUT, dossier);
        container.setChanged();
        return OperationResult.OK;
    }

    /**
     * Assembles a firearm from {@link #WEAPON_RECIPES} using input slots {@code 0..7} into {@link #SLOT_OUTPUT}.
     */
    public OperationResult assembleWeapon(Container container, ResourceLocation weaponId) {
        BenchRecipe recipe = WEAPON_RECIPES.get(weaponId);
        WeaponSpec spec = MigCanonicalCatalog.findWeapon(weaponId).orElse(null);
        if (recipe == null || spec == null) {
            return OperationResult.fail("unknown_weapon");
        }
        if (!container.getItem(SLOT_OUTPUT).isEmpty()) {
            return OperationResult.fail("output_occupied");
        }
        if (!hasAllInputs(container, recipe.inputs())) {
            return OperationResult.fail("missing_ingredients");
        }
        Optional<Item> weaponItem = storage.findItem(weaponId);
        if (weaponItem.isEmpty()) {
            return OperationResult.fail("weapon_item_unregistered");
        }
        consumeInputs(container, recipe.inputs());
        ItemStack out = new ItemStack(weaponItem.get(), 1);
        FireMode initialMode = spec.fireModes().isEmpty() ? FireMode.SEMI : spec.fireModes().get(0);
        storage.writeWeaponState(out, new WeaponStateData(
                WeaponFsmState.IDLE, initialMode, null,
                MigConstants.AMBIENT_TEMP_01K, 0, 0, false, 0, 0, FaultType.NONE
        ));
        storage.writeHiddenFault(out, HiddenFaultData.NONE);
        storage.writeAttachments(out, AttachmentsData.EMPTY);
        container.setItem(SLOT_OUTPUT, out);
        container.setChanged();
        return OperationResult.OK;
    }

    public static boolean isBarrelCompatible(WeaponSpec weapon, ResourceLocation barrelId) {
        if (!MigConstants.MOD_ID.equals(barrelId.getNamespace())) {
            return false;
        }
        String p = barrelId.getPath();
        if (!p.startsWith("barrel_") || p.contains("blank")) {
            return false;
        }
        if (weapon.caliberId().equals(MigCanonicalCatalog.CALIBER_127X99)) {
            return p.equals("barrel_heavy_match");
        }
        if (weapon.caliberId().equals(MigCanonicalCatalog.CALIBER_357)) {
            return p.equals("barrel_revolver_r1") || p.equals("barrel_pistol_std") || p.equals("barrel_pistol_match");
        }
        if (weapon.caliberId().equals(MigCanonicalCatalog.CALIBER_12GA)) {
            return p.equals("barrel_shotgun_r1");
        }
        if (weapon.caliberId().equals(MigCanonicalCatalog.CALIBER_9X19)) {
            if (weapon.tier() == TechTier.R3) {
                return p.equals("barrel_pistol_match");
            }
            return p.equals("barrel_pistol_std") || p.equals("barrel_pistol_match");
        }
        // Rifle calibers (7.62x39, 5.56x45, 7.62x51)
        if (weapon.tier() == TechTier.R1) {
            return p.equals("barrel_rifle_r1") || p.equals("barrel_rifle_std") || p.equals("barrel_rifle_match");
        }
        if (weapon.tier() == TechTier.R3) {
            return p.equals("barrel_rifle_match");
        }
        return p.equals("barrel_rifle_std") || p.equals("barrel_rifle_match");
    }

    private @Nullable WeaponSpec resolveWeaponSpec(ItemStack weaponStack) {
        ResourceLocation id = storage.itemId(weaponStack);
        return id != null ? MigCanonicalCatalog.findWeapon(id).orElse(null) : null;
    }

    private static boolean isChestArmor(ItemStack stack) {
        if (stack.isEmpty()) {
            return false;
        }
        if (stack.getItem() instanceof ArmorItem armor) {
            return armor.getEquipmentSlot() == EquipmentSlot.CHEST;
        }
        Equipable equipable = Equipable.get(stack);
        return equipable != null && equipable.getEquipmentSlot() == EquipmentSlot.CHEST
                && !(stack.getItem() instanceof ElytraItem);
    }

    private boolean hasAllInputs(Container container, List<ItemReq> reqs) {
        int inputLimit = Math.min(SLOT_OUTPUT, container.getContainerSize());
        for (ItemReq req : reqs) {
            int found = 0;
            for (int slot = 0; slot < inputLimit; slot++) {
                ItemStack s = container.getItem(slot);
                if (!s.isEmpty() && req.itemId().equals(storage.itemId(s))) {
                    found += s.getCount();
                }
            }
            if (found < req.count()) {
                return false;
            }
        }
        return true;
    }

    private void consumeInputs(Container container, List<ItemReq> reqs) {
        int inputLimit = Math.min(SLOT_OUTPUT, container.getContainerSize());
        for (ItemReq req : reqs) {
            int remaining = req.count();
            for (int slot = 0; slot < inputLimit && remaining > 0; slot++) {
                ItemStack s = container.getItem(slot);
                if (!s.isEmpty() && req.itemId().equals(storage.itemId(s))) {
                    int take = Math.min(remaining, s.getCount());
                    container.removeItem(slot, take);
                    remaining -= take;
                }
            }
        }
    }

    private static ItemReq req(String ns, String path, int count) {
        return new ItemReq(ResourceLocation.fromNamespaceAndPath(ns, path), count);
    }
}
