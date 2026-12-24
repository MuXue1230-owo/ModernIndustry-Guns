package io.github.muxue1230.mig.industry.logic;

import io.github.muxue1230.mi.api.capability.StructureCapability;
import io.github.muxue1230.mi.api.fluid.TemperedFluid;
import io.github.muxue1230.mi.api.machine.DataPointSink;
import io.github.muxue1230.mi.api.machine.MachineStatus;
import io.github.muxue1230.mi.api.machine.MaintenanceTarget;
import io.github.muxue1230.mi.api.machine.ReasonCode;
import io.github.muxue1230.mi.api.machine.WearView;
import io.github.muxue1230.mi.api.multiblock.PortInfo;
import io.github.muxue1230.mi.api.multiblock.PortRole;
import io.github.muxue1230.mi.api.multiblock.PortType;
import io.github.muxue1230.mi.api.multiblock.StructureContext;
import io.github.muxue1230.mi.api.multiblock.StructureLogic;
import io.github.muxue1230.mi.api.multiblock.SuspendReason;
import io.github.muxue1230.mig.api.MigConstants;
import io.github.muxue1230.mig.api.plc.IRwsPlcEndpoint;
import io.github.muxue1230.mig.core.component.MigDataComponents;
import io.github.muxue1230.mig.core.material.MigMaterialSheet;
import io.github.muxue1230.mig.core.math.MigFixedMath;
import io.github.muxue1230.mig.industry.plc.PlcReservationState;
import io.github.muxue1230.mig.platform.MigPlatform;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.Container;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

/**
 * Logic for {@code mig:rifling_machine} ({@code 3x3x5} fixed multiblock).
 * <p>
 * Reads 2+ item input/output {@link Container} ports, consumes {@code 50 mB} {@code mi:cutting_fluid}
 * and {@code 8_000 W} ({@code 400 J/tick}) via {@link io.github.muxue1230.mig.platform.MigPortBridge},
 * enforces {@link MaintenanceTarget} wear for {@code mig:rifling_broach} with {@code mi:heat_treatment}
 * durability bonus, checks {@code mi:five_axis_spindle} / {@code mi:operation/milling} for R3/R4 match barrels,
 * and publishes {@code mi:workmanship} / {@code quality_*} telemetry via {@link io.github.muxue1230.mig.platform.MigPhysicsBridge}.
 */
public final class RiflingMachineLogic implements StructureLogic, MaintenanceTarget, IRwsPlcEndpoint, WearView.Provider {
    public static final ResourceLocation LOGIC_ID = ResourceLocation.fromNamespaceAndPath(MigConstants.MOD_ID, "rifling_machine");
    public static final ResourceLocation PROCESS_ID = ResourceLocation.fromNamespaceAndPath(MigConstants.MOD_ID, "rifling");
    public static final ResourceLocation CUTTING_FLUID_ID = ResourceLocation.fromNamespaceAndPath("mi", "cutting_fluid");
    public static final ResourceLocation BROACH_ID = ResourceLocation.fromNamespaceAndPath(MigConstants.MOD_ID, "rifling_broach");
    public static final ResourceLocation STEEL_NUGGET_ID = ResourceLocation.fromNamespaceAndPath("mi", "steel_nugget");
    public static final ResourceLocation ALLOY_STEEL_ROD_ID = ResourceLocation.fromNamespaceAndPath("mi", "alloy_steel_rod");
    public static final ResourceLocation FIVE_AXIS_SPINDLE_ID = ResourceLocation.fromNamespaceAndPath("mi", "five_axis_spindle");
    public static final ResourceLocation MILLING_MACHINE_ID = ResourceLocation.fromNamespaceAndPath("mi", "milling_machine");
    public static final ResourceLocation DOSSIER_MATCH_RIFLING = ResourceLocation.fromNamespaceAndPath(MigConstants.MOD_ID, "match_rifling");
    public static final ResourceLocation DOSSIER_TUNGSTEN_PENETRATOR = ResourceLocation.fromNamespaceAndPath(MigConstants.MOD_ID, "tungsten_penetrator");
    public static final StructureCapability CAP_MILLING = StructureCapability.byId(ResourceLocation.fromNamespaceAndPath("mi", "operation/milling"));

    public static final String PART_RIFLING_BROACH = "rifling_broach";
    public static final long POWER_WATTS = 8_000L;
    public static final long ENERGY_PER_TICK_J = 400L;
    public static final long CUTTING_FLUID_MB = 50L;
    public static final long BASE_BROACH_LIFE = 250L;

    public record ItemReq(ResourceLocation itemId, int count) {}

    public record RiflingRecipe(
            ResourceLocation outputItemId,
            List<ItemReq> inputs,
            List<ResourceLocation> requiredDossiers,
            int requiredMillingLevel,
            int durationTicks,
            int baseHardness
    ) {}

    public static final List<RiflingRecipe> RECIPES = List.of(
            new RiflingRecipe(
                    ResourceLocation.fromNamespaceAndPath(MigConstants.MOD_ID, "barrel_magnum_match"),
                    List.of(
                            new ItemReq(ResourceLocation.fromNamespaceAndPath(MigConstants.MOD_ID, "barrel_blank_heavy"), 1),
                            new ItemReq(ALLOY_STEEL_ROD_ID, 1)
                    ),
                    List.of(DOSSIER_MATCH_RIFLING, DOSSIER_TUNGSTEN_PENETRATOR),
                    2,
                    280,
                    9
            ),
            new RiflingRecipe(
                    ResourceLocation.fromNamespaceAndPath(MigConstants.MOD_ID, "barrel_heavy_match"),
                    List.of(new ItemReq(ResourceLocation.fromNamespaceAndPath(MigConstants.MOD_ID, "barrel_blank_heavy"), 1)),
                    List.of(DOSSIER_MATCH_RIFLING, DOSSIER_TUNGSTEN_PENETRATOR),
                    2,
                    300,
                    9
            ),
            new RiflingRecipe(
                    ResourceLocation.fromNamespaceAndPath(MigConstants.MOD_ID, "barrel_rifle_match"),
                    List.of(
                            new ItemReq(ResourceLocation.fromNamespaceAndPath(MigConstants.MOD_ID, "barrel_blank_rifle"), 1),
                            new ItemReq(ALLOY_STEEL_ROD_ID, 2)
                    ),
                    List.of(DOSSIER_MATCH_RIFLING),
                    1,
                    240,
                    8
            ),
            new RiflingRecipe(
                    ResourceLocation.fromNamespaceAndPath(MigConstants.MOD_ID, "barrel_pistol_match"),
                    List.of(
                            new ItemReq(ResourceLocation.fromNamespaceAndPath(MigConstants.MOD_ID, "barrel_blank_pistol"), 1),
                            new ItemReq(ALLOY_STEEL_ROD_ID, 1)
                    ),
                    List.of(DOSSIER_MATCH_RIFLING),
                    1,
                    200,
                    8
            ),
            new RiflingRecipe(
                    ResourceLocation.fromNamespaceAndPath(MigConstants.MOD_ID, "barrel_rifle_std"),
                    List.of(new ItemReq(ResourceLocation.fromNamespaceAndPath(MigConstants.MOD_ID, "barrel_blank_rifle"), 1)),
                    List.of(),
                    0,
                    160,
                    7
            ),
            new RiflingRecipe(
                    ResourceLocation.fromNamespaceAndPath(MigConstants.MOD_ID, "barrel_pistol_std"),
                    List.of(new ItemReq(ResourceLocation.fromNamespaceAndPath(MigConstants.MOD_ID, "barrel_blank_pistol"), 1)),
                    List.of(),
                    0,
                    120,
                    7
            )
    );

    private static final MigMaterialSheet BARREL_REF_SHEET = new MigMaterialSheet(
            "rifling_barrel_ref", "METAL", 7_900, 1_465, 2_880, 475, 8, 32, 940, 76, 38_500
    );

    private final MultiblockPortAccess portAccess;
    private final PlcReservationState reservation = new PlcReservationState();

    private int activeRecipeIndex = -1;
    private int progressTicks;
    private long broachCapacity = BASE_BROACH_LIFE;
    private long broachDamage;
    private int broachWorkmanship = MigConstants.DEFAULT_WORKMANSHIP;
    private int broachHeatTreatment = MigConstants.DEFAULT_HEAT_TREATMENT;
    private int maintenanceStatus = STATUS_IDLE;
    private int lastMillingLevel;
    private long lastCuttingFluidMb;
    private boolean requireDossiers = true;

    public RiflingMachineLogic() {
        this(MultiblockPortAccess.LIVE);
    }

    public RiflingMachineLogic(MultiblockPortAccess portAccess) {
        this.portAccess = Objects.requireNonNull(portAccess, "portAccess");
    }

    public void setRequireDossiers(boolean requireDossiers) {
        this.requireDossiers = requireDossiers;
    }

    @Override
    public void onFormed(StructureContext ctx) {
        MigPlatform.physics().bindPlcEndpoint(ctx, this);
        lastMillingLevel = resolveMillingLevel(ctx);
    }

    @Override
    public void tick(StructureContext ctx, int dt) {
        if (dt <= 0) {
            return;
        }
        if (maintenanceStatus == STATUS_SWAPPING) {
            maintenanceStatus = STATUS_IDLE;
        }

        lastMillingLevel = resolveMillingLevel(ctx);
        lastCuttingFluidMb = MultiblockPortAccess.availableFluidMb(ctx, portAccess, CUTTING_FLUID_ID);

        if (isWornOut()) {
            ctx.setActive(false);
            ctx.fault(ReasonCode.WORN_OUT);
            return;
        }

        List<Container> itemInputs = MultiblockPortAccess.itemContainers(ctx, portAccess, PortRole.INPUT);
        List<Container> itemOutputs = MultiblockPortAccess.itemContainers(ctx, portAccess, PortRole.OUTPUT);
        MultiblockPortAccess.autoPushOutputs(ctx, portAccess, PortType.ITEM);

        if (activeRecipeIndex < 0) {
            MatchOutcome match = findNextRecipe(ctx, itemInputs, lastMillingLevel);
            if (match.blockedReason != null) {
                ctx.setActive(false);
                ctx.blocked(match.blockedReason);
                return;
            }
            if (match.recipeIndex < 0) {
                ctx.setActive(false);
                ctx.idle();
                return;
            }
            RiflingRecipe recipe = RECIPES.get(match.recipeIndex);
            Optional<Item> outItem = portAccess.findItem(recipe.outputItemId());
            if (outItem.isEmpty()) {
                ctx.setActive(false);
                ctx.blocked(ReasonCode.NO_RECIPE);
                return;
            }
            ItemStack outTemplate = new ItemStack(outItem.get());
            if (!MultiblockPortAccess.canInsertItem(itemOutputs, outTemplate, 1)) {
                ctx.setActive(false);
                ctx.blocked(ReasonCode.OUTPUT_FULL);
                return;
            }
            if (MultiblockPortAccess.availableFluidMb(ctx, portAccess, CUTTING_FLUID_ID) < CUTTING_FLUID_MB) {
                ctx.setActive(false);
                ctx.blocked(ReasonCode.MISSING_INPUT);
                return;
            }
            long startEnergy = ENERGY_PER_TICK_J * dt;
            if (!MultiblockPortAccess.drawEnergyFromPorts(ctx, portAccess, startEnergy, true)) {
                ctx.setActive(false);
                ctx.blocked(ReasonCode.NO_ENERGY);
                return;
            }
            // Commit recipe inputs + 50 mB cutting fluid + start tick energy
            for (ItemReq req : recipe.inputs()) {
                if (!MultiblockPortAccess.consumeItem(itemInputs, portAccess, req.itemId(), req.count())) {
                    ctx.setActive(false);
                    ctx.blocked(ReasonCode.MISSING_INPUT);
                    return;
                }
            }
            TemperedFluid consumedFluid = MultiblockPortAccess.consumeFluid(ctx, portAccess, CUTTING_FLUID_ID, CUTTING_FLUID_MB);
            if (consumedFluid == null) {
                ctx.setActive(false);
                ctx.blocked(ReasonCode.MISSING_INPUT);
                return;
            }
            MultiblockPortAccess.drawEnergyFromPorts(ctx, portAccess, startEnergy, false);
            activeRecipeIndex = match.recipeIndex;
            int stepTicks = (lastMillingLevel >= 2 && recipe.requiredMillingLevel() < 2) ? dt * 2 : dt;
            progressTicks = Math.min(recipe.durationTicks(), stepTicks);
            lastCuttingFluidMb = MultiblockPortAccess.availableFluidMb(ctx, portAccess, CUTTING_FLUID_ID);
            ctx.setActive(true);
            ctx.running();
            if (progressTicks >= recipe.durationTicks()) {
                completeActiveRecipe(ctx, itemOutputs, recipe);
            }
            ctx.markDirty();
            return;
        }

        RiflingRecipe active = RECIPES.get(activeRecipeIndex);
        if (progressTicks >= active.durationTicks()) {
            // Finished batch waiting for output space: retry delivery without drawing power.
            completeActiveRecipe(ctx, itemOutputs, active);
            if (activeRecipeIndex < 0 && !isWornOut()) {
                ctx.setActive(false);
                ctx.idle();
            }
            ctx.markDirty();
            return;
        }
        if (lastMillingLevel < active.requiredMillingLevel()) {
            ctx.setActive(false);
            ctx.blocked(ReasonCode.MISSING_MODULE);
            return;
        }

        long tickEnergy = ENERGY_PER_TICK_J * dt;
        if (!MultiblockPortAccess.drawEnergyFromPorts(ctx, portAccess, tickEnergy, false)) {
            ctx.setActive(false);
            ctx.blocked(ReasonCode.NO_ENERGY);
            return;
        }

        int stepTicks = (lastMillingLevel >= 2 && active.requiredMillingLevel() < 2) ? dt * 2 : dt;
        progressTicks += stepTicks;
        ctx.setActive(true);
        ctx.running();
        if (progressTicks >= active.durationTicks()) {
            completeActiveRecipe(ctx, itemOutputs, active);
        }
        ctx.markDirty();
    }

    private void completeActiveRecipe(StructureContext ctx, List<Container> itemOutputs, RiflingRecipe recipe) {
        ItemStack output = portAccess.findItem(recipe.outputItemId()).map(ItemStack::new).orElse(ItemStack.EMPTY);
        if (output.isEmpty() || !MultiblockPortAccess.canInsertItem(itemOutputs, output, 1)) {
            progressTicks = recipe.durationTicks();
            ctx.setActive(false);
            ctx.blocked(ReasonCode.OUTPUT_FULL);
            return;
        }
        Optional<DataComponentType<Integer>> wmType = MigDataComponents.lookup(MigDataComponents.MI_WORKMANSHIP);
        if (wmType.isPresent()) {
            int outWorkmanship = lastMillingLevel >= 2
                    ? Math.min(MigConstants.MAX_WORKMANSHIP, broachWorkmanship + 1)
                    : broachWorkmanship;
            output.set(wmType.get(), outWorkmanship);
        }
        MultiblockPortAccess.insertItem(itemOutputs, output, 1);
        MultiblockPortAccess.autoPushOutputs(ctx, portAccess, PortType.ITEM);
        activeRecipeIndex = -1;
        progressTicks = 0;
        broachDamage++;
        if (isWornOut()) {
            ctx.setActive(false);
            ctx.fault(ReasonCode.WORN_OUT);
        }
    }

    private record MatchOutcome(int recipeIndex, @Nullable ReasonCode blockedReason) {}

    private MatchOutcome findNextRecipe(StructureContext ctx, List<Container> itemInputs, int millingLevel) {
        ReasonCode firstBlocked = null;
        java.util.Set<ResourceLocation> blockedInputItems = new java.util.HashSet<>();
        for (int i = 0; i < RECIPES.size(); i++) {
            RiflingRecipe recipe = RECIPES.get(i);
            boolean hasItems = true;
            for (ItemReq req : recipe.inputs()) {
                if (MultiblockPortAccess.countItem(itemInputs, portAccess, req.itemId()) < req.count()) {
                    hasItems = false;
                    break;
                }
            }
            if (!hasItems) {
                continue;
            }
            if (requireDossiers && !recipe.requiredDossiers().isEmpty()) {
                boolean hasAllDossiers = true;
                for (ResourceLocation topic : recipe.requiredDossiers()) {
                    if (!MultiblockPortAccess.hasDossier(itemInputs, portAccess, topic)) {
                        hasAllDossiers = false;
                        break;
                    }
                }
                if (!hasAllDossiers) {
                    for (ItemReq req : recipe.inputs()) {
                        blockedInputItems.add(req.itemId());
                    }
                    continue;
                }
            }
            if (millingLevel < recipe.requiredMillingLevel()) {
                if (firstBlocked == null) {
                    firstBlocked = ReasonCode.MISSING_MODULE;
                }
                for (ItemReq req : recipe.inputs()) {
                    blockedInputItems.add(req.itemId());
                }
                continue;
            }
            boolean sharesBlockedInput = false;
            for (ItemReq req : recipe.inputs()) {
                if (blockedInputItems.contains(req.itemId())) {
                    sharesBlockedInput = true;
                    break;
                }
            }
            if (sharesBlockedInput) {
                continue;
            }
            return new MatchOutcome(i, null);
        }
        return new MatchOutcome(-1, firstBlocked);
    }

    public int resolveMillingLevel(StructureContext ctx) {
        int cap = MigFixedMath.toInt(ctx.capabilities().getOrZero(CAP_MILLING));
        Optional<Block> fiveAxis = MigPlatform.registries().findBlock(FIVE_AXIS_SPINDLE_ID);
        if (fiveAxis.isPresent() && ctx.memberCount(fiveAxis.get()) > 0) {
            cap = Math.max(cap, 2);
        }
        Optional<Block> milling = MigPlatform.registries().findBlock(MILLING_MACHINE_ID);
        if (milling.isPresent() && ctx.memberCount(milling.get()) > 0) {
            cap = Math.max(cap, 1);
        }
        return cap;
    }

    @Override
    public void onSuspended(StructureContext ctx, SuspendReason reason) {
        ctx.setActive(false);
    }

    @Override
    public boolean useItem(StructureContext ctx, ItemStack stack, Player player) {
        if (!acceptsSpare(PART_RIFLING_BROACH, stack) || activeRecipeIndex >= 0) {
            return false;
        }
        applySpareBroach(stack);
        if (!player.getAbilities().instabuild) {
            stack.shrink(1);
        }
        ctx.clearFault();
        ctx.markDirty();
        return true;
    }

    private void applySpareBroach(ItemStack spare) {
        int workmanship = portAccess.readWorkmanship(spare);
        int heatTreatment = portAccess.readHeatTreatment(spare);
        int lifeBp = MigMaterialSheet.lifeFactorBp(workmanship, heatTreatment);
        this.broachWorkmanship = workmanship;
        this.broachHeatTreatment = heatTreatment;
        this.broachCapacity = Math.max(1L, MigFixedMath.mulDiv(BASE_BROACH_LIFE, lifeBp, MigConstants.BP_ONE));
        this.broachDamage = 0L;
    }

    // ---- MaintenanceTarget ----

    @Override
    public List<String> maintenanceParts() {
        return List.of(PART_RIFLING_BROACH);
    }

    @Override
    public boolean acceptsSpare(String part, ItemStack stack) {
        if (!PART_RIFLING_BROACH.equals(part) || stack.isEmpty()) {
            return false;
        }
        return BROACH_ID.equals(portAccess.itemId(stack));
    }

    @Override
    public int spareCount(StructureContext ctx, String part) {
        return PART_RIFLING_BROACH.equals(part) ? MultiblockPortAccess.countSpares(ctx, portAccess, part, this) : 0;
    }

    @Override
    public @Nullable String canStartMaintenance(StructureContext ctx, String part) {
        if (!PART_RIFLING_BROACH.equals(part)) {
            return "unknown_part";
        }
        if (activeRecipeIndex >= 0 && ctx.status() == MachineStatus.RUNNING) {
            return "machine_running";
        }
        return null;
    }

    @Override
    public int requestMaintenance(StructureContext ctx, String part, @Nullable ResourceLocation preferredItem) {
        if (canStartMaintenance(ctx, part) != null) {
            maintenanceStatus = STATUS_REJECTED;
            return STATUS_REJECTED;
        }
        List<Container> containers = MultiblockPortAccess.maintenanceContainers(ctx, portAccess);
        for (Container c : containers) {
            int spareLimit = Math.min(4, c.getContainerSize());
            for (int slot = 0; slot < spareLimit; slot++) {
                ItemStack candidate = c.getItem(slot);
                if (!acceptsSpare(part, candidate)) {
                    continue;
                }
                if (preferredItem != null && !preferredItem.equals(portAccess.itemId(candidate))) {
                    continue;
                }
                ItemStack consumed = c.removeItem(slot, 1);
                if (!consumed.isEmpty()) {
                    applySpareBroach(consumed);
                    // Emit genuine scrap (if registered) into slots 4..5; never refund an intact broach
                    if (c.getContainerSize() >= 6) {
                        Optional<Item> scrapItem = MigPlatform.registries().findItem(STEEL_NUGGET_ID);
                        if (scrapItem.isPresent()) {
                            ItemStack scrap = new ItemStack(scrapItem.get(), 1);
                            for (int scrapSlot = 4; scrapSlot < 6; scrapSlot++) {
                                ItemStack existing = c.getItem(scrapSlot);
                                if (existing.isEmpty()) {
                                    c.setItem(scrapSlot, scrap);
                                    break;
                                } else if (ItemStack.isSameItemSameComponents(existing, scrap)
                                        && existing.getCount() < existing.getMaxStackSize()) {
                                    existing.grow(1);
                                    c.setChanged();
                                    break;
                                }
                            }
                        }
                    }
                    ctx.clearFault();
                    ctx.markDirty();
                    maintenanceStatus = STATUS_SWAPPING;
                    return STATUS_SWAPPING;
                }
            }
        }
        maintenanceStatus = STATUS_MISSING_SPARES;
        return STATUS_MISSING_SPARES;
    }

    @Override
    public int maintenanceStatus() {
        return maintenanceStatus;
    }

    // ---- WearView.Provider ----

    @Override
    public List<? extends WearView> wearParts() {
        final long cap = broachCapacity;
        final long dmg = broachDamage;
        final int lifeBp = MigMaterialSheet.lifeFactorBp(broachWorkmanship, broachHeatTreatment);
        return List.of(new WearView() {
            @Override public String name() { return PART_RIFLING_BROACH; }
            @Override public long capacity() { return cap; }
            @Override public long damage() { return dmg; }
            @Override public boolean hotSwap() { return true; }
            @Override public double lifeFactor() { return lifeBp / (double) MigConstants.BP_ONE; }
        });
    }

    public boolean isWornOut() {
        return broachDamage >= broachCapacity;
    }

    public long broachCapacity() {
        return broachCapacity;
    }

    public long broachDamage() {
        return broachDamage;
    }

    public int broachWorkmanship() {
        return broachWorkmanship;
    }

    public int broachHeatTreatment() {
        return broachHeatTreatment;
    }

    public int progressBp() {
        if (activeRecipeIndex < 0) {
            return 0;
        }
        int dur = RECIPES.get(activeRecipeIndex).durationTicks();
        return (int) MigFixedMath.mulDiv(progressTicks, MigConstants.BP_ONE, dur);
    }

    // ---- IRwsPlcEndpoint & DataPointProvider ----

    @Override
    public boolean reserve(UUID owner, long gameTick) {
        return reservation.reserve(owner, gameTick);
    }

    @Override
    public boolean release(UUID owner) {
        return reservation.release(owner);
    }

    @Override
    public boolean isReserved() {
        return reservation.isReserved();
    }

    @Override
    public @Nullable UUID owner() {
        return reservation.owner();
    }

    @Override
    public void writeDataPoints(DataPointSink sink) {
        reservation.writeDataPoints(sink);
        sink.put("progress_bp", progressBp());
        sink.put("broach_damage", broachDamage);
        sink.put("broach_capacity", broachCapacity);
        sink.put("broach_remaining", Math.max(0L, broachCapacity - broachDamage));
        sink.put("milling_level", lastMillingLevel);
        sink.put("has_five_axis_spindle", lastMillingLevel >= 2);
        sink.put("cutting_fluid_mb", lastCuttingFluidMb);
        sink.put("maintenance_status", maintenanceStatus);
        int effectiveHardness = BARREL_REF_SHEET.effective(broachWorkmanship, broachHeatTreatment).hardness();
        MigPlatform.physics().publishQualityTelemetry(sink, broachWorkmanship, effectiveHardness, !isWornOut());
    }

    @Override
    public void save(CompoundTag tag, HolderLookup.Provider registries) {
        reservation.save(tag);
        tag.putInt("active_recipe", activeRecipeIndex);
        tag.putInt("progress_ticks", progressTicks);
        tag.putLong("broach_capacity", broachCapacity);
        tag.putLong("broach_damage", broachDamage);
        tag.putInt("broach_workmanship", broachWorkmanship);
        tag.putInt("broach_heat_treatment", broachHeatTreatment);
        tag.putInt("maintenance_status", maintenanceStatus);
    }

    @Override
    public void load(CompoundTag tag, HolderLookup.Provider registries) {
        reservation.load(tag);
        activeRecipeIndex = tag.getInt("active_recipe");
        if (activeRecipeIndex >= RECIPES.size()) {
            activeRecipeIndex = -1;
        }
        progressTicks = Math.max(0, tag.getInt("progress_ticks"));
        broachCapacity = tag.contains("broach_capacity") ? Math.max(1L, tag.getLong("broach_capacity")) : BASE_BROACH_LIFE;
        broachDamage = Math.max(0L, tag.getLong("broach_damage"));
        broachWorkmanship = MigFixedMath.clamp(
                tag.contains("broach_workmanship") ? tag.getInt("broach_workmanship") : MigConstants.DEFAULT_WORKMANSHIP,
                0, MigConstants.MAX_WORKMANSHIP
        );
        broachHeatTreatment = MigFixedMath.clamp(tag.getInt("broach_heat_treatment"), 0, MigConstants.MAX_HEAT_TREATMENT);
        maintenanceStatus = tag.getInt("maintenance_status");
    }
}
