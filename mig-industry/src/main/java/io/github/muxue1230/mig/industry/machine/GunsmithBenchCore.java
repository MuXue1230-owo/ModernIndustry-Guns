package io.github.muxue1230.mig.industry.machine;

import io.github.muxue1230.mig.api.MigConstants;
import io.github.muxue1230.mig.api.component.ArmorPlateData;
import io.github.muxue1230.mig.api.component.AttachmentsData;
import io.github.muxue1230.mig.api.component.HiddenFaultData;
import io.github.muxue1230.mig.api.component.InstalledServicePart;
import io.github.muxue1230.mig.api.component.MagazineStateData;
import io.github.muxue1230.mig.api.component.OpticStateData;
import io.github.muxue1230.mig.api.component.ServicePartsData;
import io.github.muxue1230.mig.api.component.WeaponStateData;
import io.github.muxue1230.mig.api.spec.ArmorPlateSpec;
import io.github.muxue1230.mig.api.spec.AttachmentSlot;
import io.github.muxue1230.mig.api.spec.FireMode;
import io.github.muxue1230.mig.api.spec.OpticSpec;
import io.github.muxue1230.mig.api.spec.PartSpec;
import io.github.muxue1230.mig.api.spec.ServicePartSlot;
import io.github.muxue1230.mig.api.spec.WeaponSpec;
import io.github.muxue1230.mig.api.weapon.FaultType;
import io.github.muxue1230.mig.api.weapon.WeaponFsmState;
import io.github.muxue1230.mig.weapon.catalog.MigCanonicalCatalog;
import io.github.muxue1230.mig.weapon.catalog.MigWeaponCatalogGenerated;
import io.github.muxue1230.mig.weapon.mag.MagazineOps;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.Container;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ArmorItem;
import net.minecraft.world.item.ElytraItem;
import net.minecraft.world.item.Equipable;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

import java.util.Collections;
import java.util.EnumMap;
import java.util.LinkedHashMap;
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
            List<ItemReq> inputs,
            @Nullable ResourceLocation requiredDossier
    ) {
        public BenchRecipe(ResourceLocation outputWeaponId, List<ItemReq> inputs) {
            this(outputWeaponId, inputs, null);
        }
    }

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

    public static final Map<ResourceLocation, List<ItemReq>> DOSSIER_AUTHORING_REQS = buildDossierAuthoringReqs();

    private static Map<ResourceLocation, List<ItemReq>> buildDossierAuthoringReqs() {
        Map<ResourceLocation, List<ItemReq>> out = new LinkedHashMap<>();
        out.put(
                ResourceLocation.fromNamespaceAndPath(MigConstants.MOD_ID, "smokeless_nitration"),
                List.of(
                        req("minecraft", "paper", 8),
                        req("minecraft", "ink_sac", 1),
                        req("minecraft", "blaze_powder", 2),
                        req("mi", "control_board", 1),
                        req(MigConstants.MOD_ID, "black_powder", 4)
                )
        );
        out.put(
                ResourceLocation.fromNamespaceAndPath(MigConstants.MOD_ID, "match_rifling"),
                List.of(
                        req("minecraft", "paper", 8),
                        req("minecraft", "ink_sac", 1),
                        req("mi", "carbide_tool", 1),
                        req("mi", "silicon_wafer", 1),
                        req("mi", "advanced_control_board", 1),
                        req(MigConstants.MOD_ID, "barrel_rifle_std", 1)
                )
        );
        out.put(
                ResourceLocation.fromNamespaceAndPath(MigConstants.MOD_ID, "tungsten_penetrator"),
                List.of(
                        req("minecraft", "paper", 8),
                        req("minecraft", "ink_sac", 1),
                        req("mi", "precision_casting_controller", 1),
                        req("mi", "tungsten_carbide_dust", 4),
                        req("mi", "titanium_sponge", 2),
                        req("minecraft", "ender_pearl", 1)
                )
        );
        out.put(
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
        return Collections.unmodifiableMap(out);
    }

    public static final Map<ResourceLocation, BenchRecipe> WEAPON_RECIPES = buildWeaponRecipes();

    private static Map<ResourceLocation, BenchRecipe> buildWeaponRecipes() {
        Map<ResourceLocation, BenchRecipe> out = new LinkedHashMap<>();
        Map<ResourceLocation, ResourceLocation> dossiers = MigWeaponCatalogGenerated.weaponDossiers();
        for (Map.Entry<ResourceLocation, List<MigWeaponCatalogGenerated.RecipeEntry>> e
                : MigWeaponCatalogGenerated.weaponRecipes().entrySet()) {
            List<ItemReq> reqs = e.getValue().stream()
                    .map(r -> new ItemReq(r.itemId(), r.count()))
                    .toList();
            out.put(e.getKey(), new BenchRecipe(e.getKey(), reqs, dossiers.get(e.getKey())));
        }
        return Collections.unmodifiableMap(out);
    }

    private final ComponentStorageAdapter storage;

    public GunsmithBenchCore() {
        this(ComponentStorageAdapter.LIVE);
    }

    public GunsmithBenchCore(ComponentStorageAdapter storage) {
        this.storage = Objects.requireNonNull(storage, "storage");
    }

    /**
     * Returns {@code true} when the firearm in {@code weaponStack} is locked out due to 100% wear
     * ({@code barrelWearBp >= 10_000} or any installed service part at {@code wearBp >= 10_000}).
     */
    public boolean isWornOutLocked(ItemStack weaponStack) {
        if (weaponStack.isEmpty() || resolveWeaponSpec(weaponStack) == null) {
            return false;
        }
        WeaponStateData state = storage.readWeaponState(weaponStack);
        ServicePartsData serviceParts = storage.readServiceParts(weaponStack);
        return state.barrelWearBp() >= MigConstants.BP_ONE || serviceParts.hasWornOutPart();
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
     * {@link FaultType#CHAMBER_RUPTURE} cannot be field-cleared and requires structural bench repair or barrel swap.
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
        if (fault.faultType() == FaultType.CHAMBER_RUPTURE) {
            return OperationResult.fail("requires_bench_repair");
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
        AttachmentsData attachments = storage.readAttachments(weaponStack);
        AttachmentSlot targetSlot;
        if (optic != null) {
            MigCanonicalCatalog.AttachmentValidationResult res = MigCanonicalCatalog.validateOptic(weapon, optic, attachments);
            if (!res.valid()) {
                return OperationResult.fail("incompatible_" + res.reason().name().toLowerCase());
            }
            targetSlot = AttachmentSlot.OPTIC;
        } else if (part != null) {
            MigCanonicalCatalog.AttachmentValidationResult res = MigCanonicalCatalog.validateAttachment(weapon, part.slot(), part, attachments);
            if (!res.valid()) {
                return OperationResult.fail("incompatible_" + res.reason().name().toLowerCase());
            }
            targetSlot = part.slot();
        } else {
            return OperationResult.fail("not_an_attachment");
        }

        if (targetSlot == AttachmentSlot.RAIL_ADAPTER && isAdapterRequiredByMountedParts(weapon, attachments, partId)) {
            return OperationResult.fail("adapter_in_use");
        }

        MagazineStateData incomingMag = null;
        MagazineStateData currentMag = null;
        if (targetSlot == AttachmentSlot.MAGAZINE && part != null) {
            incomingMag = storage.readMagazineState(partStack);
            if (incomingMag == null) {
                incomingMag = MagazineOps.createEmpty(weapon.caliberId(), Math.max(1, part.capacity()));
            }
            if (!MagazineOps.isCompatible(incomingMag, weapon)) {
                return OperationResult.fail("incompatible_caliber_incompatible");
            }
            if (part.capacity() > 0 && incomingMag.capacity() != part.capacity()) {
                return OperationResult.fail("incompatible_mag_capacity");
            }
            currentMag = storage.readMagazineState(weaponStack);
        }

        ResourceLocation previousId = attachments.get(targetSlot);
        if (previousId != null) {
            if (!container.getItem(SLOT_OUTPUT).isEmpty()) {
                return OperationResult.fail("output_occupied");
            }
            Optional<Item> prevItem = storage.findItem(previousId);
            if (prevItem.isPresent()) {
                ItemStack prevOut = new ItemStack(prevItem.get(), 1);
                writePartMetaToStack(prevOut, attachments.meta(targetSlot));
                if (targetSlot == AttachmentSlot.MAGAZINE && currentMag != null) {
                    storage.writeMagazineState(prevOut, currentMag);
                }
                container.setItem(SLOT_OUTPUT, prevOut);
            }
        }

        AttachmentsData.PartMeta incomingMeta = new AttachmentsData.PartMeta(
                storage.readPartWear(partStack),
                storage.readWorkmanship(partStack),
                storage.readHeatTreatment(partStack),
                storage.readTemperature(partStack)
        );
        AttachmentsData nextAttachments = attachments.withSlot(targetSlot, partId, incomingMeta);
        storage.writeAttachments(weaponStack, nextAttachments);
        if (optic != null) {
            storage.writeOpticState(weaponStack, new OpticStateData(0, optic.zeroMinM(), 5, false));
        }
        if (targetSlot == AttachmentSlot.MAGAZINE && incomingMag != null) {
            storage.writeMagazineState(weaponStack, incomingMag);
        }

        partStack.shrink(1);
        if (partStack.isEmpty()) {
            container.setItem(SLOT_PART, ItemStack.EMPTY);
        }
        container.setChanged();
        return OperationResult.OK;
    }

    /**
     * Unmounts an attachment from {@code slot} on the firearm in {@link #SLOT_WEAPON} into {@link #SLOT_OUTPUT},
     * restoring its original wear, workmanship, heat treatment, and temperature.
     */
    public OperationResult unmountAttachment(Container container, AttachmentSlot slot) {
        ItemStack weaponStack = container.getItem(SLOT_WEAPON);
        if (weaponStack.isEmpty()) {
            return OperationResult.fail("missing_weapon");
        }
        if (!container.getItem(SLOT_OUTPUT).isEmpty()) {
            return OperationResult.fail("output_occupied");
        }
        WeaponSpec weapon = resolveWeaponSpec(weaponStack);
        AttachmentsData attachments = storage.readAttachments(weaponStack);
        ResourceLocation current = attachments.get(slot);
        if (current == null) {
            return OperationResult.fail("slot_empty");
        }
        if (slot == AttachmentSlot.RAIL_ADAPTER && weapon != null && isAdapterRequiredByMountedParts(weapon, attachments, null)) {
            return OperationResult.fail("adapter_in_use");
        }
        Optional<Item> item = storage.findItem(current);
        if (item.isEmpty()) {
            return OperationResult.fail("unknown_part_item");
        }
        ItemStack out = new ItemStack(item.get(), 1);
        writePartMetaToStack(out, attachments.meta(slot));
        if (slot == AttachmentSlot.MAGAZINE) {
            MagazineStateData currentMag = storage.readMagazineState(weaponStack);
            if (currentMag != null) {
                storage.writeMagazineState(out, currentMag);
            }
            if (weapon != null) {
                storage.writeMagazineState(weaponStack, MagazineOps.createEmptyForWeapon(weapon));
            }
        }
        container.setItem(SLOT_OUTPUT, out);
        storage.writeAttachments(weaponStack, attachments.withSlot(slot, null));
        if (slot == AttachmentSlot.OPTIC) {
            storage.writeOpticState(weaponStack, OpticStateData.DEFAULT);
        }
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
     * Replaces a firearm's replaceable service part (barrel, bolt carrier, trigger group, or recoil spring)
     * from {@link #SLOT_PART}, preserving receiver workmanship/heat treatment, attachments, optic zeroing,
     * and magazine contents, and returning the old worn part to {@link #SLOT_OUTPUT}.
     */
    public OperationResult swapServicePart(Container container) {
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
        MigCanonicalCatalog.ServicePartSpec spec = MigCanonicalCatalog.findServicePart(partId).orElse(null);
        if (spec == null || !MigCanonicalCatalog.isServicePartCompatible(weapon, spec.slot(), partId)) {
            return OperationResult.fail("incompatible_service_part");
        }

        ServicePartSlot slot = spec.slot();
        WeaponStateData state = storage.readWeaponState(weaponStack);
        ServicePartsData serviceParts = storage.readServiceParts(weaponStack);
        InstalledServicePart prev = serviceParts.get(slot);
        ResourceLocation prevPartId = prev != null ? prev.partId() : defaultServicePartId(weapon, slot);
        if (prevPartId != null) {
            if (!container.getItem(SLOT_OUTPUT).isEmpty()) {
                return OperationResult.fail("output_occupied");
            }
            Optional<Item> prevItem = storage.findItem(prevPartId);
            if (prevItem.isPresent()) {
                ItemStack oldOut = new ItemStack(prevItem.get(), 1);
                int oldWear = slot == ServicePartSlot.BARREL
                        ? Math.max(prev != null ? prev.wearBp() : 0, state.barrelWearBp())
                        : (prev != null ? prev.wearBp() : 0);
                int oldWork = prev != null ? prev.workmanship() : storage.readWorkmanship(weaponStack);
                int oldHt = prev != null ? prev.heatTreatment() : storage.readHeatTreatment(weaponStack);
                int oldTemp = prev != null
                        ? (slot == ServicePartSlot.BARREL ? state.barrelTemp01K() : prev.temperature01K())
                        : (slot == ServicePartSlot.BARREL ? state.barrelTemp01K() : MigConstants.AMBIENT_TEMP_01K);
                storage.writePartWear(oldOut, oldWear);
                storage.writeWorkmanship(oldOut, oldWork);
                storage.writeHeatTreatment(oldOut, oldHt);
                storage.writeTemperature(oldOut, oldTemp);
                container.setItem(SLOT_OUTPUT, oldOut);
            }
        }

        int newWear = storage.readPartWear(partStack);
        int newWork = storage.readWorkmanship(partStack);
        int newHt = storage.readHeatTreatment(partStack);
        int newTemp = storage.readTemperature(partStack);
        InstalledServicePart installed = new InstalledServicePart(partId, newWear, newWork, newHt, newTemp);
        storage.writeServiceParts(weaponStack, serviceParts.withPart(slot, installed));

        if (slot == ServicePartSlot.BARREL || slot == ServicePartSlot.BOLT_CARRIER) {
            HiddenFaultData existingFault = storage.readHiddenFault(weaponStack);
            boolean rupture = existingFault.faultType() == FaultType.CHAMBER_RUPTURE;
            boolean faulted = existingFault.isFaulted()
                    || state.fsmState() == WeaponFsmState.FAULTED
                    || state.fsmState() == WeaponFsmState.CLEARING_STAGE_1
                    || state.fsmState() == WeaponFsmState.CLEARING_STAGE_2;
            // Only swapping the BARREL can clear a catastrophic CHAMBER_RUPTURE; swapping BOLT_CARRIER
            // (or TRIGGER_GROUP / RECOIL_SPRING) must preserve FAULTED + CHAMBER_RUPTURE + boltLocked.
            boolean clearingFault = faulted && (!rupture || slot == ServicePartSlot.BARREL);
            WeaponFsmState nextFsm = clearingFault
                    ? ((!weapon.openBolt() && state.hasChamberedRound() && state.fireMode() != FireMode.SAFE)
                            ? WeaponFsmState.READY
                            : WeaponFsmState.IDLE)
                    : state.fsmState();
            int nextTemp = slot == ServicePartSlot.BARREL ? newTemp : state.barrelTemp01K();
            int nextWear = slot == ServicePartSlot.BARREL ? newWear : state.barrelWearBp();
            int nextFouling = slot == ServicePartSlot.BARREL ? 0 : state.foulingBp();
            int nextCookOff = slot == ServicePartSlot.BARREL ? 0 : state.cookOffTicks();
            WeaponStateData refreshed = new WeaponStateData(
                    nextFsm, state.fireMode(), state.chamberedAmmoId(),
                    nextTemp, nextWear, nextFouling,
                    clearingFault ? false : state.boltLocked(),
                    clearingFault ? 0 : state.stateTimerTicks(),
                    nextCookOff,
                    FaultType.NONE,
                    clearingFault ? 0 : state.burstRemaining(),
                    clearingFault ? 0 : state.cycleDebtMticks()
            );
            storage.writeWeaponState(weaponStack, refreshed);
            if (clearingFault) {
                storage.writeHiddenFault(weaponStack, HiddenFaultData.NONE);
            }
        }

        partStack.shrink(1);
        if (partStack.isEmpty()) {
            container.setItem(SLOT_PART, ItemStack.EMPTY);
        }
        container.setChanged();
        return OperationResult.OK;
    }

    /**
     * Replaces the firearm's barrel with a compatible replacement barrel in {@link #SLOT_PART},
     * preserving receiver workmanship, attachments, optic zeroing, and magazine contents.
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
        return swapServicePart(container);
    }

    /**
     * Repairs barrel/service-part wear and removes propellant fouling using a maintenance material in {@link #SLOT_PART}.
     */
    public OperationResult repairAndClean(Container container) {
        ItemStack weaponStack = container.getItem(SLOT_WEAPON);
        ItemStack matStack = container.getItem(SLOT_PART);
        if (weaponStack.isEmpty() || matStack.isEmpty()) {
            return OperationResult.fail("missing_inputs");
        }
        WeaponSpec weapon = resolveWeaponSpec(weaponStack);
        if (weapon == null) {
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
        HiddenFaultData existingFault = storage.readHiddenFault(weaponStack);
        if (existingFault.faultType() == FaultType.CHAMBER_RUPTURE && wearRestoreBp == 0) {
            return OperationResult.fail("requires_structural_repair");
        }
        ServicePartsData serviceParts = storage.readServiceParts(weaponStack);
        boolean anyPartWorn = serviceParts.parts().values().stream().anyMatch(p -> p.wearBp() > 0);
        boolean faulted = existingFault.isFaulted()
                || state.fsmState() == WeaponFsmState.FAULTED
                || state.fsmState() == WeaponFsmState.CLEARING_STAGE_1
                || state.fsmState() == WeaponFsmState.CLEARING_STAGE_2;
        if (state.barrelWearBp() == 0 && state.foulingBp() == 0 && !anyPartWorn && !faulted) {
            return OperationResult.fail("already_mint");
        }

        InstalledServicePart existingBarrel = serviceParts.get(ServicePartSlot.BARREL);
        int effBarrelWear = existingBarrel != null
                ? Math.max(existingBarrel.wearBp(), state.barrelWearBp())
                : state.barrelWearBp();
        int nextWear = wearRestoreBp > 0
                ? Math.max(0, effBarrelWear - wearRestoreBp)
                : state.barrelWearBp();
        int nextFouling = Math.max(0, state.foulingBp() - foulingClearBp);
        boolean clearFault = faulted && (wearRestoreBp > 0
                || (foulingClearBp > 0 && existingFault.faultType() != FaultType.CHAMBER_RUPTURE));
        WeaponFsmState nextFsm = clearFault
                ? ((!weapon.openBolt() && state.hasChamberedRound() && state.fireMode() != FireMode.SAFE)
                        ? WeaponFsmState.READY
                        : WeaponFsmState.IDLE)
                : state.fsmState();
        WeaponStateData repaired = new WeaponStateData(
                nextFsm, state.fireMode(), state.chamberedAmmoId(),
                state.barrelTemp01K(), nextWear, nextFouling,
                clearFault ? false : state.boltLocked(),
                clearFault ? 0 : state.stateTimerTicks(),
                state.cookOffTicks(),
                FaultType.NONE,
                clearFault ? 0 : state.burstRemaining(),
                clearFault ? 0 : state.cycleDebtMticks()
        );
        storage.writeWeaponState(weaponStack, repaired);
        if (clearFault) {
            storage.writeHiddenFault(weaponStack, HiddenFaultData.NONE);
        }
        if (!serviceParts.parts().isEmpty() && wearRestoreBp > 0) {
            ServicePartsData updatedParts = serviceParts;
            for (Map.Entry<ServicePartSlot, InstalledServicePart> entry : serviceParts.parts().entrySet()) {
                int restored = entry.getKey() == ServicePartSlot.BARREL
                        ? nextWear
                        : Math.max(0, entry.getValue().wearBp() - (wearRestoreBp / 2));
                updatedParts = updatedParts.withWear(entry.getKey(), restored);
            }
            storage.writeServiceParts(weaponStack, updatedParts);
        }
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
        if (recipe.requiredDossier() != null && !hasDossier(container, recipe.requiredDossier())) {
            return OperationResult.fail("missing_dossier");
        }
        Optional<Item> weaponItem = storage.findItem(weaponId);
        if (weaponItem.isEmpty()) {
            return OperationResult.fail("weapon_item_unregistered");
        }
        Map<ServicePartSlot, InstalledServicePart> initialParts = captureServicePartsFromInputs(container, recipe.inputs());
        int receiverWorkmanship = MigConstants.DEFAULT_WORKMANSHIP;
        int receiverHeatTreatment = MigConstants.DEFAULT_HEAT_TREATMENT;
        int inputLimit = Math.min(SLOT_OUTPUT, container.getContainerSize());
        for (ItemReq req : recipe.inputs()) {
            if (req.itemId().getPath().startsWith("receiver_")) {
                for (int slot = 0; slot < inputLimit; slot++) {
                    ItemStack s = container.getItem(slot);
                    if (!s.isEmpty() && req.itemId().equals(storage.itemId(s))) {
                        receiverWorkmanship = storage.readWorkmanship(s);
                        receiverHeatTreatment = storage.readHeatTreatment(s);
                        break;
                    }
                }
                break;
            }
        }
        AttachmentsData initialAttachments = captureDefaultMagazineFromInputs(container, spec, recipe.inputs());
        ResourceLocation mountedMagId = initialAttachments.get(AttachmentSlot.MAGAZINE);
        MagazineStateData mountedMagState = null;
        if (mountedMagId != null) {
            mountedMagState = captureDefaultMagazineStateFromInputs(container, mountedMagId);
        }
        consumeInputs(container, recipe.inputs());
        ItemStack out = new ItemStack(weaponItem.get(), 1);
        storage.writeWorkmanship(out, receiverWorkmanship);
        storage.writeHeatTreatment(out, receiverHeatTreatment);
        FireMode initialMode = spec.fireModes().isEmpty() ? FireMode.SEMI : spec.fireModes().get(0);
        int initialWear = initialParts.containsKey(ServicePartSlot.BARREL)
                ? initialParts.get(ServicePartSlot.BARREL).wearBp()
                : 0;
        storage.writeWeaponState(out, new WeaponStateData(
                WeaponFsmState.IDLE, initialMode, null,
                MigConstants.AMBIENT_TEMP_01K, initialWear, 0, false, 0, 0, FaultType.NONE
        ));
        storage.writeHiddenFault(out, HiddenFaultData.NONE);
        storage.writeAttachments(out, initialAttachments);
        if (mountedMagId != null) {
            PartSpec magPart = MigCanonicalCatalog.findPart(mountedMagId).orElse(null);
            int magCap = magPart != null && magPart.capacity() > 0 ? magPart.capacity() : spec.capacity();
            if (mountedMagState == null || !MagazineOps.isCompatible(mountedMagState, spec) || mountedMagState.capacity() != magCap) {
                mountedMagState = MagazineOps.createEmpty(spec.caliberId(), magCap);
            }
            storage.writeMagazineState(out, mountedMagState);
        } else {
            storage.writeMagazineState(out, MagazineOps.createEmptyForWeapon(spec));
        }
        if (!initialParts.isEmpty()) {
            storage.writeServiceParts(out, new ServicePartsData(initialParts));
        }
        container.setItem(SLOT_OUTPUT, out);
        container.setChanged();
        return OperationResult.OK;
    }

    public static boolean isBarrelCompatible(WeaponSpec weapon, ResourceLocation barrelId) {
        return MigCanonicalCatalog.isServicePartCompatible(weapon, ServicePartSlot.BARREL, barrelId);
    }

    private boolean isAdapterRequiredByMountedParts(
            WeaponSpec weapon,
            AttachmentsData currentAttachments,
            @Nullable ResourceLocation replacementAdapterId
    ) {
        AttachmentsData testAttachments = currentAttachments.withSlot(AttachmentSlot.RAIL_ADAPTER, replacementAdapterId);
        ResourceLocation opticId = currentAttachments.get(AttachmentSlot.OPTIC);
        if (opticId != null) {
            OpticSpec optic = MigCanonicalCatalog.findOptic(opticId).orElse(null);
            if (optic != null && !MigCanonicalCatalog.validateOptic(weapon, optic, testAttachments).valid()) {
                return true;
            }
        }
        ResourceLocation underId = currentAttachments.get(AttachmentSlot.UNDERBARREL);
        if (underId != null) {
            PartSpec under = MigCanonicalCatalog.findPart(underId).orElse(null);
            if (under != null && !MigCanonicalCatalog.validateAttachment(weapon, AttachmentSlot.UNDERBARREL, under, testAttachments).valid()) {
                return true;
            }
        }
        return false;
    }

    private void writePartMetaToStack(ItemStack stack, AttachmentsData.PartMeta meta) {
        storage.writePartWear(stack, meta.wearBp());
        storage.writeWorkmanship(stack, meta.workmanship());
        storage.writeHeatTreatment(stack, meta.heatTreatment());
        storage.writeTemperature(stack, meta.temperature01K());
    }

    private @Nullable ResourceLocation defaultServicePartId(WeaponSpec weapon, ServicePartSlot slot) {
        BenchRecipe recipe = WEAPON_RECIPES.get(weapon.id());
        if (recipe == null) {
            return null;
        }
        for (ItemReq req : recipe.inputs()) {
            MigCanonicalCatalog.ServicePartSpec sp = MigCanonicalCatalog.findServicePart(req.itemId()).orElse(null);
            if (sp != null && sp.slot() == slot) {
                return req.itemId();
            }
        }
        return null;
    }

    private AttachmentsData captureDefaultMagazineFromInputs(Container container, WeaponSpec spec, List<ItemReq> reqs) {
        if (!spec.slots().contains(AttachmentSlot.MAGAZINE)) {
            return AttachmentsData.EMPTY;
        }
        int inputLimit = Math.min(SLOT_OUTPUT, container.getContainerSize());
        for (ItemReq req : reqs) {
            PartSpec part = MigCanonicalCatalog.findPart(req.itemId()).orElse(null);
            if (part == null || part.slot() != AttachmentSlot.MAGAZINE) {
                continue;
            }
            for (int slot = 0; slot < inputLimit; slot++) {
                ItemStack s = container.getItem(slot);
                if (!s.isEmpty() && req.itemId().equals(storage.itemId(s))) {
                    AttachmentsData.PartMeta meta = new AttachmentsData.PartMeta(
                            storage.readPartWear(s),
                            storage.readWorkmanship(s),
                            storage.readHeatTreatment(s),
                            storage.readTemperature(s)
                    );
                    return AttachmentsData.EMPTY.withSlot(AttachmentSlot.MAGAZINE, req.itemId(), meta);
                }
            }
        }
        return AttachmentsData.EMPTY;
    }

    private @Nullable MagazineStateData captureDefaultMagazineStateFromInputs(Container container, ResourceLocation magId) {
        int inputLimit = Math.min(SLOT_OUTPUT, container.getContainerSize());
        for (int slot = 0; slot < inputLimit; slot++) {
            ItemStack s = container.getItem(slot);
            if (!s.isEmpty() && magId.equals(storage.itemId(s))) {
                return storage.readMagazineState(s);
            }
        }
        return null;
    }

    private boolean hasDossier(Container container, ResourceLocation topicId) {
        int inputLimit = Math.min(SLOT_OUTPUT, container.getContainerSize());
        for (int slot = 0; slot < inputLimit; slot++) {
            ItemStack s = container.getItem(slot);
            if (!s.isEmpty() && TECHNICAL_DOSSIER_ID.equals(storage.itemId(s))
                    && topicId.equals(storage.readResearchTopic(s))) {
                return true;
            }
        }
        return false;
    }

    private Map<ServicePartSlot, InstalledServicePart> captureServicePartsFromInputs(Container container, List<ItemReq> reqs) {
        Map<ServicePartSlot, InstalledServicePart> parts = new EnumMap<>(ServicePartSlot.class);
        int inputLimit = Math.min(SLOT_OUTPUT, container.getContainerSize());
        for (ItemReq req : reqs) {
            MigCanonicalCatalog.ServicePartSpec sp = MigCanonicalCatalog.findServicePart(req.itemId()).orElse(null);
            if (sp == null || parts.containsKey(sp.slot())) {
                continue;
            }
            for (int slot = 0; slot < inputLimit; slot++) {
                ItemStack s = container.getItem(slot);
                if (!s.isEmpty() && req.itemId().equals(storage.itemId(s))) {
                    parts.put(sp.slot(), new InstalledServicePart(
                            req.itemId(),
                            storage.readPartWear(s),
                            storage.readWorkmanship(s),
                            storage.readHeatTreatment(s),
                            storage.readTemperature(s)
                    ));
                    break;
                }
            }
        }
        return parts;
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
