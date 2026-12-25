package io.github.muxue1230.mig.industry.logic;

import io.github.muxue1230.mi.api.control.ControlPoint;
import io.github.muxue1230.mi.api.fluid.TemperedFluid;
import io.github.muxue1230.mi.api.machine.DataPointSink;
import io.github.muxue1230.mi.api.machine.MachineStatus;
import io.github.muxue1230.mi.api.machine.MaintenanceTarget;
import io.github.muxue1230.mi.api.machine.ReasonCode;
import io.github.muxue1230.mi.api.machine.WearView;
import io.github.muxue1230.mi.api.material.PurityGrade;
import io.github.muxue1230.mi.api.multiblock.PortRole;
import io.github.muxue1230.mi.api.multiblock.PortType;
import io.github.muxue1230.mi.api.multiblock.StructureContext;
import io.github.muxue1230.mi.api.multiblock.StructureLogic;
import io.github.muxue1230.mi.api.multiblock.SuspendReason;
import io.github.muxue1230.mig.api.MigConstants;
import io.github.muxue1230.mig.api.plc.IRwsPlcEndpoint;
import io.github.muxue1230.mig.core.material.MigMaterialSheet;
import io.github.muxue1230.mig.core.math.MigFixedMath;
import io.github.muxue1230.mig.industry.plc.PlcReservationState;
import io.github.muxue1230.mig.platform.MigPlatform;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.Container;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.material.Fluid;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

/**
 * Logic for {@code mig:nitration_reactor} ({@code 3x3x4} fixed multiblock).
 * <p>
 * Pure-integer exothermic thermal model in {@code 0.1 K}:
 * <ul>
 *     <li>{@code 15..30°C} ({@code 2882..3032}): normal nitration, {@code 1x} seal wear, nominal yield/purity.</li>
 *     <li>{@code 30..45°C} ({@code 3033..3182}, up to {@code 3282}): thermal drift (degraded yield/purity) &amp; {@code 4x} seal wear.</li>
 *     <li>{@code >55°C} ({@code > 3282}): emergency relief dump (vents batch, clears progress, sets {@code reliefActive=true}, {@link ReasonCode#OVERHEAT}).</li>
 * </ul>
 */
public final class NitrationReactorLogic implements StructureLogic, MaintenanceTarget, ControlPoint, IRwsPlcEndpoint, WearView.Provider {
    public static final ResourceLocation LOGIC_ID = ResourceLocation.fromNamespaceAndPath(MigConstants.MOD_ID, "nitration_reactor");
    public static final ResourceLocation PROCESS_ID = ResourceLocation.fromNamespaceAndPath(MigConstants.MOD_ID, "nitration");

    public static final ResourceLocation WATER_ID = ResourceLocation.fromNamespaceAndPath("minecraft", "water");
    public static final ResourceLocation STEAM_ID = ResourceLocation.fromNamespaceAndPath("mi", "low_pressure_steam");
    public static final ResourceLocation AMMONIA_ID = ResourceLocation.fromNamespaceAndPath("mi", "ammonia");
    public static final ResourceLocation SULFURIC_ACID_ID = ResourceLocation.fromNamespaceAndPath("mi", "sulfuric_acid");
    public static final ResourceLocation CAUSTIC_SODA_ID = ResourceLocation.fromNamespaceAndPath("mi", "caustic_soda");
    public static final ResourceLocation CATALYST_BED_ID = ResourceLocation.fromNamespaceAndPath("mi", "catalyst_bed");
    public static final ResourceLocation SEAL_SPARE_ID = ResourceLocation.fromNamespaceAndPath("mi", "synthetic_rubber");
    public static final ResourceLocation DOSSIER_SMOKELESS = ResourceLocation.fromNamespaceAndPath(MigConstants.MOD_ID, "smokeless_nitration");

    public static final String PART_REACTOR_SEAL = "reactor_seal";
    public static final long POWER_WATTS = 8_000L;
    public static final long ENERGY_PER_TICK_J = 400L;
    public static final long BASE_SEAL_LIFE = 2_400L;

    /** Exothermic heat added per reaction tick (0.4 K/tick). */
    public static final int EXOTHERMIC_HEAT_01K_PER_TICK = 4;
    /** Max cooling water draw per tick at 10_000 bp valve opening (20 mB/tick -> 0.8 K/tick cooling). */
    public static final int MAX_COOLING_WATER_MB_PER_TICK = 20;
    /** Heat removed per mB/tick of cooling water in tenths of 0.1K (4 * mb / 10 -> 10 mB/tick = 4). */
    public static final int COOLING_NUMERATOR = 4;
    public static final int COOLING_DENOMINATOR = 10;

    public record ItemReq(ResourceLocation itemId, int count, boolean consumed) {}
    public record FluidReq(ResourceLocation fluidId, long amountMb) {}

    public record NitrationRecipe(
            ResourceLocation outputItemId,
            int outputCount,
            List<ItemReq> itemInputs,
            List<FluidReq> fluidInputs,
            long steamOutputMb,
            @Nullable ResourceLocation requiredDossier,
            int durationTicks
    ) {}

    public static final List<NitrationRecipe> RECIPES = List.of(
            new NitrationRecipe(
                    ResourceLocation.fromNamespaceAndPath(MigConstants.MOD_ID, "progressive_propellant"),
                    6,
                    List.of(
                            new ItemReq(ResourceLocation.fromNamespaceAndPath(MigConstants.MOD_ID, "smokeless_propellant"), 4, true),
                            new ItemReq(ResourceLocation.fromNamespaceAndPath("mi", "platinum_wire"), 2, true),
                            new ItemReq(ResourceLocation.fromNamespaceAndPath("mi", "rhodium_dust"), 1, true)
                    ),
                    List.of(
                            new FluidReq(AMMONIA_ID, 200L),
                            new FluidReq(SULFURIC_ACID_ID, 200L)
                    ),
                    250L,
                    DOSSIER_SMOKELESS,
                    160
            ),
            new NitrationRecipe(
                    ResourceLocation.fromNamespaceAndPath(MigConstants.MOD_ID, "smokeless_propellant"),
                    8,
                    List.of(
                            new ItemReq(ResourceLocation.fromNamespaceAndPath(MigConstants.MOD_ID, "nitrocellulose"), 4, true)
                    ),
                    List.of(new FluidReq(CAUSTIC_SODA_ID, 150L)),
                    200L,
                    DOSSIER_SMOKELESS,
                    140
            ),
            new NitrationRecipe(
                    ResourceLocation.fromNamespaceAndPath(MigConstants.MOD_ID, "nitrocellulose"),
                    4,
                    List.of(
                            new ItemReq(ResourceLocation.fromNamespaceAndPath("minecraft", "paper"), 4, true),
                            new ItemReq(CATALYST_BED_ID, 1, false)
                    ),
                    List.of(
                            new FluidReq(AMMONIA_ID, 250L),
                            new FluidReq(SULFURIC_ACID_ID, 250L)
                    ),
                    250L,
                    null,
                    120
            )
    );

    private final MultiblockPortAccess portAccess;
    private final PlcReservationState reservation = new PlcReservationState();

    private String label = "nitration_reactor";
    private boolean runEnabled = true;
    private int temp01K = MigConstants.AMBIENT_TEMP_01K;
    private int coolingValveBp = 5_000;
    private int lastCoolingFlowMbPerTick;
    private int activeRecipeIndex = -1;
    private int progressTicks;
    private boolean batchDegraded;
    private int lastBatchYieldBp = MigConstants.BP_ONE;
    private boolean reliefActive;
    private long sealCapacity = BASE_SEAL_LIFE;
    private long sealDamage;
    private int sealWorkmanship = MigConstants.DEFAULT_WORKMANSHIP;
    private int sealHeatTreatment = MigConstants.DEFAULT_HEAT_TREATMENT;
    private int maintenanceStatus = STATUS_IDLE;
    private boolean requireDossiers = true;

    public NitrationReactorLogic() {
        this(MultiblockPortAccess.LIVE);
    }

    public NitrationReactorLogic(MultiblockPortAccess portAccess) {
        this.portAccess = Objects.requireNonNull(portAccess, "portAccess");
    }

    public void setRequireDossiers(boolean requireDossiers) {
        this.requireDossiers = requireDossiers;
    }

    @Override
    public void onFormed(StructureContext ctx) {
        MigPlatform.physics().bindPlcEndpoint(ctx, this);
    }

    @Override
    public void tick(StructureContext ctx, int dt) {
        if (dt <= 0) {
            return;
        }
        if (maintenanceStatus == STATUS_SWAPPING) {
            maintenanceStatus = STATUS_IDLE;
        }

        if (reliefActive) {
            passiveCool(dt);
            ctx.setActive(false);
            ctx.fault(ReasonCode.OVERHEAT);
            return;
        }

        if (isWornOut()) {
            passiveCool(dt);
            ctx.setActive(false);
            ctx.fault(ReasonCode.WORN_OUT);
            return;
        }

        if (!runEnabled) {
            passiveCool(dt);
            ctx.setActive(false);
            ctx.idle();
            return;
        }

        List<Container> itemInputs = MultiblockPortAccess.itemContainers(ctx, portAccess, PortRole.INPUT);
        List<Container> itemOutputs = MultiblockPortAccess.itemContainers(ctx, portAccess, PortRole.OUTPUT);
        MultiblockPortAccess.autoPushOutputs(ctx, portAccess, PortType.ITEM);
        MultiblockPortAccess.autoPushOutputs(ctx, portAccess, PortType.FLUID);

        if (activeRecipeIndex < 0) {
            int matchIdx = findNextRecipe(itemInputs);
            if (matchIdx < 0) {
                passiveCool(dt);
                ctx.setActive(false);
                ctx.idle();
                return;
            }
            NitrationRecipe recipe = RECIPES.get(matchIdx);
            Optional<Item> outItem = portAccess.findItem(recipe.outputItemId());
            if (outItem.isEmpty()) {
                passiveCool(dt);
                ctx.setActive(false);
                ctx.blocked(ReasonCode.NO_RECIPE);
                return;
            }
            if (!MultiblockPortAccess.canInsertItem(itemOutputs, new ItemStack(outItem.get()), recipe.outputCount())) {
                passiveCool(dt);
                ctx.setActive(false);
                ctx.blocked(ReasonCode.OUTPUT_FULL);
                return;
            }
            for (FluidReq freq : recipe.fluidInputs()) {
                if (MultiblockPortAccess.availableFluidMb(ctx, portAccess, freq.fluidId()) < freq.amountMb()) {
                    passiveCool(dt);
                    ctx.setActive(false);
                    ctx.blocked(ReasonCode.MISSING_INPUT);
                    return;
                }
            }
            long startEnergy = ENERGY_PER_TICK_J * dt;
            if (!MultiblockPortAccess.drawEnergyFromPorts(ctx, portAccess, startEnergy, true)) {
                passiveCool(dt);
                ctx.setActive(false);
                ctx.blocked(ReasonCode.NO_ENERGY);
                return;
            }
            // Consume inputs & start batch
            for (ItemReq ireq : recipe.itemInputs()) {
                if (ireq.consumed() && !MultiblockPortAccess.consumeItem(itemInputs, portAccess, ireq.itemId(), ireq.count())) {
                    ctx.setActive(false);
                    ctx.blocked(ReasonCode.MISSING_INPUT);
                    return;
                }
            }
            for (FluidReq freq : recipe.fluidInputs()) {
                if (MultiblockPortAccess.consumeFluid(ctx, portAccess, freq.fluidId(), freq.amountMb()) == null) {
                    ctx.setActive(false);
                    ctx.blocked(ReasonCode.MISSING_INPUT);
                    return;
                }
            }
            MultiblockPortAccess.drawEnergyFromPorts(ctx, portAccess, startEnergy, false);
            activeRecipeIndex = matchIdx;
            progressTicks = 0;
            batchDegraded = false;
        } else {
            NitrationRecipe pending = RECIPES.get(activeRecipeIndex);
            if (progressTicks >= pending.durationTicks()) {
                // Batch already finished and only waits for output space: no power, no exotherm, no cooling
                // water, no seal wear, and (crucially) no emergency relief that could destroy the finished batch.
                passiveCool(dt);
                completeBatch(ctx, itemOutputs, pending);
                if (activeRecipeIndex < 0) {
                    ctx.setActive(false);
                    ctx.idle();
                }
                ctx.markDirty();
                return;
            }
            long tickEnergy = ENERGY_PER_TICK_J * dt;
            if (!MultiblockPortAccess.drawEnergyFromPorts(ctx, portAccess, tickEnergy, false)) {
                passiveCool(dt);
                ctx.setActive(false);
                ctx.blocked(ReasonCode.NO_ENERGY);
                return;
            }
        }

        // Execute dt reaction ticks with pure-integer exothermic + cooling water balance
        for (int step = 0; step < dt; step++) {
            stepReactionTick(ctx);
            if (reliefActive || isWornOut()) {
                ctx.markDirty();
                return;
            }
            progressTicks++;
            NitrationRecipe active = RECIPES.get(activeRecipeIndex);
            if (progressTicks >= active.durationTicks()) {
                completeBatch(ctx, itemOutputs, active);
                break;
            }
        }

        ctx.setActive(activeRecipeIndex >= 0);
        if (activeRecipeIndex >= 0) {
            ctx.running();
        }
        ctx.markDirty();
    }

    private void stepReactionTick(StructureContext ctx) {
        int requestedWaterMb = (int) (((long) MAX_COOLING_WATER_MB_PER_TICK * coolingValveBp) / MigConstants.BP_ONE);
        int actualWaterMb = 0;
        if (requestedWaterMb > 0) {
            long availWaterMb = MultiblockPortAccess.availableFluidMb(ctx, portAccess, WATER_ID);
            long drawMb = Math.min(requestedWaterMb, availWaterMb);
            TemperedFluid drawn = drawMb > 0L
                    ? MultiblockPortAccess.consumeFluid(ctx, portAccess, WATER_ID, drawMb)
                    : null;
            if (drawn != null) {
                actualWaterMb = (int) drawn.amount();
                Optional<Fluid> steamFluid = portAccess.findFluid(STEAM_ID);
                if (steamFluid.isPresent() && actualWaterMb > 0) {
                    int outTemp = Math.max(temp01K, MigConstants.ZERO_CELSIUS_01K + 1_050);
                    MultiblockPortAccess.outputFluid(
                            ctx,
                            portAccess,
                            new TemperedFluid(steamFluid.get(), Math.max(1L, actualWaterMb / 2L), outTemp)
                    );
                }
            }
        }
        lastCoolingFlowMbPerTick = actualWaterMb;
        int cooling01K = (actualWaterMb * COOLING_NUMERATOR) / COOLING_DENOMINATOR;

        if (temp01K < MigConstants.NITRATION_MIN_TEMP_01K) {
            // Electric jacket pre-heat toward 15..30°C normal band
            temp01K = Math.min(MigConstants.NITRATION_MIN_TEMP_01K, temp01K + EXOTHERMIC_HEAT_01K_PER_TICK);
        } else {
            int nextTemp = temp01K + EXOTHERMIC_HEAT_01K_PER_TICK - cooling01K;
            if (cooling01K > EXOTHERMIC_HEAT_01K_PER_TICK) {
                nextTemp = Math.max(MigConstants.NITRATION_MIN_TEMP_01K, nextTemp);
            }
            temp01K = Math.max(0, nextTemp);
        }

        // Check emergency relief threshold (> 55°C = 3282)
        if (temp01K > MigConstants.NITRATION_RELIEF_TEMP_01K) {
            triggerEmergencyRelief(ctx);
            return;
        }

        if (isThermalDrift()) {
            batchDegraded = true;
        }

        int wearRate = currentWearRate();
        sealDamage = Math.min(sealCapacity, sealDamage + wearRate);
        if (isWornOut()) {
            ctx.setActive(false);
            ctx.fault(ReasonCode.WORN_OUT);
        }
    }

    private void triggerEmergencyRelief(StructureContext ctx) {
        activeRecipeIndex = -1;
        progressTicks = 0;
        batchDegraded = true;
        lastBatchYieldBp = 0;
        reliefActive = true;
        ctx.setActive(false);
        ctx.fault(ReasonCode.OVERHEAT);
    }

    private void completeBatch(StructureContext ctx, List<Container> itemOutputs, NitrationRecipe recipe) {
        boolean drift = batchDegraded || isThermalDrift();
        int outputCount = drift ? Math.max(1, (recipe.outputCount() * 3) / 4) : recipe.outputCount();
        lastBatchYieldBp = (int) MigFixedMath.mulDiv(outputCount, MigConstants.BP_ONE, recipe.outputCount());

        ItemStack outStack = portAccess.findItem(recipe.outputItemId())
                .map(item -> new ItemStack(item, outputCount))
                .orElse(ItemStack.EMPTY);
        if (outStack.isEmpty() || !MultiblockPortAccess.canInsertItem(itemOutputs, outStack, outputCount)) {
            progressTicks = recipe.durationTicks();
            ctx.setActive(false);
            ctx.blocked(ReasonCode.OUTPUT_FULL);
            return;
        }
        MultiblockPortAccess.insertItem(itemOutputs, outStack, outputCount);
        MultiblockPortAccess.autoPushOutputs(ctx, portAccess, PortType.ITEM);

        Optional<Fluid> steamFluid = portAccess.findFluid(STEAM_ID);
        if (steamFluid.isPresent() && recipe.steamOutputMb() > 0L) {
            PurityGrade outPurity = drift ? PurityGrade.CRUDE : PurityGrade.HIGH;
            TemperedFluid steam = new TemperedFluid(steamFluid.get(), recipe.steamOutputMb(), temp01K + 800)
                    .withPurity(outPurity);
            MultiblockPortAccess.outputFluid(ctx, portAccess, steam);
            MultiblockPortAccess.autoPushOutputs(ctx, portAccess, PortType.FLUID);
        }

        activeRecipeIndex = -1;
        progressTicks = 0;
        batchDegraded = false;
    }

    private void passiveCool(int dt) {
        lastCoolingFlowMbPerTick = 0;
        int diff = temp01K - MigConstants.AMBIENT_TEMP_01K;
        if (diff == 0) {
            return;
        }
        int step = Math.max(1, Math.abs(diff) / 40);
        int delta = Math.min(Math.abs(diff), step * dt);
        temp01K = diff > 0 ? temp01K - delta : temp01K + delta;
    }

    private int findNextRecipe(List<Container> itemInputs) {
        for (int i = 0; i < RECIPES.size(); i++) {
            NitrationRecipe recipe = RECIPES.get(i);
            boolean hasItems = true;
            for (ItemReq req : recipe.itemInputs()) {
                if (MultiblockPortAccess.countItem(itemInputs, portAccess, req.itemId()) < req.count()) {
                    hasItems = false;
                    break;
                }
            }
            if (!hasItems) {
                continue;
            }
            if (requireDossiers && recipe.requiredDossier() != null) {
                if (!MultiblockPortAccess.hasDossier(itemInputs, portAccess, recipe.requiredDossier())) {
                    continue;
                }
            }
            return i;
        }
        return -1;
    }

    @Override
    public void tickWhenStopped(StructureContext ctx, int dt) {
        passiveCool(Math.max(1, dt));
        if (!reliefActive && !isWornOut() && ctx.status() == MachineStatus.FAULT && ctx.reason() == ReasonCode.OVERHEAT) {
            ctx.clearFault();
            ctx.markDirty();
        }
    }

    @Override
    public void onSuspended(StructureContext ctx, SuspendReason reason) {
        ctx.setActive(false);
    }

    @Override
    public boolean useItem(StructureContext ctx, ItemStack stack, Player player) {
        if (acceptsSpare(PART_REACTOR_SEAL, stack)) {
            applySpareSeal(stack);
            if (!player.getAbilities().instabuild) {
                stack.shrink(1);
            }
            if (!reliefActive) {
                ctx.clearFault();
            }
            ctx.markDirty();
            return true;
        }
        return false;
    }

    private void applySpareSeal(ItemStack spare) {
        int workmanship = portAccess.readWorkmanship(spare);
        int heatTreatment = portAccess.readHeatTreatment(spare);
        int lifeBp = MigMaterialSheet.lifeFactorBp(workmanship, heatTreatment);
        this.sealWorkmanship = workmanship;
        this.sealHeatTreatment = heatTreatment;
        this.sealCapacity = Math.max(1L, MigFixedMath.mulDiv(BASE_SEAL_LIFE, lifeBp, MigConstants.BP_ONE));
        this.sealDamage = 0L;
    }

    // ---- Thermal zone & state queries ----

    public int temperature01K() {
        return temp01K;
    }

    public void setTemperature01K(int temp01K) {
        this.temp01K = Math.max(0, temp01K);
    }

    public int temperatureWholeC() {
        return (temp01K - MigConstants.ZERO_CELSIUS_01K) / 10;
    }

    public int coolingValveBp() {
        return coolingValveBp;
    }

    public void setCoolingValveBp(int coolingValveBp) {
        this.coolingValveBp = MigFixedMath.clamp(coolingValveBp, 0, MigConstants.BP_ONE);
    }

    public int coolingFlowMbPerTick() {
        return lastCoolingFlowMbPerTick;
    }

    public boolean isNormalZone() {
        return temp01K >= MigConstants.NITRATION_MIN_TEMP_01K && temp01K <= MigConstants.NITRATION_NORMAL_MAX_01K;
    }

    public boolean isThermalDrift() {
        return temp01K > MigConstants.NITRATION_NORMAL_MAX_01K && temp01K <= MigConstants.NITRATION_RELIEF_TEMP_01K;
    }

    public boolean isReliefActive() {
        return reliefActive;
    }

    public boolean clearRelief(@Nullable StructureContext ctx) {
        if (temp01K > MigConstants.NITRATION_DRIFT_MAX_01K) {
            return false;
        }
        reliefActive = false;
        if (ctx != null && !isWornOut()) {
            ctx.clearFault();
        }
        return true;
    }

    public int currentWearRate() {
        return temp01K > MigConstants.NITRATION_NORMAL_MAX_01K ? 4 : 1;
    }

    public boolean isRunEnabled() {
        return runEnabled;
    }

    public void setRunEnabled(boolean runEnabled) {
        this.runEnabled = runEnabled;
    }

    public int progressTicks() {
        return progressTicks;
    }

    public int activeRecipeIndex() {
        return activeRecipeIndex;
    }

    public int lastBatchYieldBp() {
        return lastBatchYieldBp;
    }

    public long sealDamage() {
        return sealDamage;
    }

    public long sealCapacity() {
        return sealCapacity;
    }

    public boolean isWornOut() {
        return sealDamage >= sealCapacity;
    }

    // ---- MaintenanceTarget ----

    @Override
    public List<String> maintenanceParts() {
        return List.of(PART_REACTOR_SEAL);
    }

    @Override
    public boolean acceptsSpare(String part, ItemStack stack) {
        return PART_REACTOR_SEAL.equals(part) && !stack.isEmpty() && SEAL_SPARE_ID.equals(portAccess.itemId(stack));
    }

    @Override
    public int spareCount(StructureContext ctx, String part) {
        return PART_REACTOR_SEAL.equals(part) ? MultiblockPortAccess.countSpares(ctx, portAccess, part, this) : 0;
    }

    @Override
    public @Nullable String canStartMaintenance(StructureContext ctx, String part) {
        if (!PART_REACTOR_SEAL.equals(part)) {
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
            int limit = Math.min(4, c.getContainerSize());
            for (int slot = 0; slot < limit; slot++) {
                ItemStack candidate = c.getItem(slot);
                if (!acceptsSpare(part, candidate)) {
                    continue;
                }
                if (preferredItem != null && !preferredItem.equals(portAccess.itemId(candidate))) {
                    continue;
                }
                ItemStack consumed = c.removeItem(slot, 1);
                if (!consumed.isEmpty()) {
                    applySpareSeal(consumed);
                    if (!reliefActive) {
                        ctx.clearFault();
                    }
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
        final long cap = sealCapacity;
        final long dmg = sealDamage;
        final int lifeBp = MigMaterialSheet.lifeFactorBp(sealWorkmanship, sealHeatTreatment);
        return List.of(new WearView() {
            @Override public String name() { return PART_REACTOR_SEAL; }
            @Override public long capacity() { return cap; }
            @Override public long damage() { return dmg; }
            @Override public boolean hotSwap() { return false; }
            @Override public double lifeFactor() { return lifeBp / (double) MigConstants.BP_ONE; }
        });
    }

    // ---- ControlPoint & DataLabeled ----

    @Override
    public String label() {
        return label;
    }

    @Override
    public void setLabel(String label) {
        this.label = (label == null || label.isBlank()) ? "nitration_reactor" : label;
    }

    @Override
    public double readControl(String field) {
        String key = field == null ? "" : field.trim().toUpperCase();
        return switch (key) {
            case "", "TEMP_C" -> (temp01K - MigConstants.ZERO_CELSIUS_01K) / 10.0;
            case "TEMP_01K" -> temp01K;
            case "RUN" -> runEnabled ? 1.0 : 0.0;
            case "COOLING", "VALVE", "COOLING_VALVE_BP" -> coolingValveBp;
            case "COOLING_FLOW" -> lastCoolingFlowMbPerTick;
            case "WEAR_RATE" -> currentWearRate();
            case "RELIEF_ACTIVE" -> reliefActive ? 1.0 : 0.0;
            case "RESERVED" -> isReserved() ? 1.0 : 0.0;
            default -> Double.NaN;
        };
    }

    @Override
    public boolean writeControl(String field, double value) {
        if (Double.isNaN(value) || Double.isInfinite(value)) {
            return false;
        }
        String key = field == null ? "" : field.trim().toUpperCase();
        return switch (key) {
            case "RUN" -> {
                runEnabled = value >= 0.5;
                yield true;
            }
            case "COOLING", "VALVE", "COOLING_VALVE_BP" -> {
                coolingValveBp = MigFixedMath.clamp((int) Math.round(value), 0, MigConstants.BP_ONE);
                yield true;
            }
            case "RESET" -> {
                if (value >= 0.5) {
                    yield clearRelief(null);
                }
                yield true;
            }
            default -> false;
        };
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
        sink.put("temp_01k", temp01K);
        sink.put("temp_c", temperatureWholeC());
        sink.put("cooling_flow", lastCoolingFlowMbPerTick);
        sink.put("cooling_valve_bp", coolingValveBp);
        sink.put("wear_rate", currentWearRate());
        sink.put("thermal_drift", isThermalDrift());
        sink.put("relief_active", reliefActive);
        sink.put("run", runEnabled);
        sink.put("seal_damage", sealDamage);
        sink.put("seal_capacity", sealCapacity);
        sink.put("last_yield_bp", lastBatchYieldBp);
    }

    @Override
    public void save(CompoundTag tag, HolderLookup.Provider registries) {
        reservation.save(tag);
        tag.putString("label", label);
        tag.putBoolean("run_enabled", runEnabled);
        tag.putInt("temp_01k", temp01K);
        tag.putInt("cooling_valve_bp", coolingValveBp);
        tag.putInt("active_recipe", activeRecipeIndex);
        tag.putInt("progress_ticks", progressTicks);
        tag.putBoolean("batch_degraded", batchDegraded);
        tag.putInt("last_yield_bp", lastBatchYieldBp);
        tag.putBoolean("relief_active", reliefActive);
        tag.putLong("seal_capacity", sealCapacity);
        tag.putLong("seal_damage", sealDamage);
        tag.putInt("seal_workmanship", sealWorkmanship);
        tag.putInt("seal_heat_treatment", sealHeatTreatment);
        tag.putInt("maintenance_status", maintenanceStatus);
    }

    @Override
    public void load(CompoundTag tag, HolderLookup.Provider registries) {
        reservation.load(tag);
        if (tag.contains("label")) {
            setLabel(tag.getString("label"));
        }
        runEnabled = !tag.contains("run_enabled") || tag.getBoolean("run_enabled");
        temp01K = tag.contains("temp_01k") ? Math.max(0, tag.getInt("temp_01k")) : MigConstants.AMBIENT_TEMP_01K;
        coolingValveBp = tag.contains("cooling_valve_bp")
                ? MigFixedMath.clamp(tag.getInt("cooling_valve_bp"), 0, MigConstants.BP_ONE)
                : 5_000;
        activeRecipeIndex = tag.getInt("active_recipe");
        if (activeRecipeIndex >= RECIPES.size()) {
            activeRecipeIndex = -1;
        }
        progressTicks = Math.max(0, tag.getInt("progress_ticks"));
        batchDegraded = tag.getBoolean("batch_degraded");
        lastBatchYieldBp = tag.contains("last_yield_bp") ? tag.getInt("last_yield_bp") : MigConstants.BP_ONE;
        reliefActive = tag.getBoolean("relief_active");
        sealCapacity = tag.contains("seal_capacity") ? Math.max(1L, tag.getLong("seal_capacity")) : BASE_SEAL_LIFE;
        sealDamage = Math.max(0L, tag.getLong("seal_damage"));
        sealWorkmanship = MigFixedMath.clamp(
                tag.contains("seal_workmanship") ? tag.getInt("seal_workmanship") : MigConstants.DEFAULT_WORKMANSHIP,
                0, MigConstants.MAX_WORKMANSHIP
        );
        sealHeatTreatment = MigFixedMath.clamp(tag.getInt("seal_heat_treatment"), 0, MigConstants.MAX_HEAT_TREATMENT);
        maintenanceStatus = tag.getInt("maintenance_status");
    }
}
