package io.github.muxue1230.mig.industry.logic;

import io.github.muxue1230.mi.api.machine.DataPointSink;
import io.github.muxue1230.mi.api.machine.MachineStatus;
import io.github.muxue1230.mi.api.machine.MaintenanceTarget;
import io.github.muxue1230.mi.api.machine.ReasonCode;
import io.github.muxue1230.mi.api.machine.WearView;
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
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

/**
 * Logic for {@code mig:ammo_assembly_line} (modular {@code 1..8} segment parallel ammunition assembly).
 * <p>
 * Computes {@code parallelCount = clamp(ctx.segmentCount(), 1, 8)} and runs up to {@code parallelCount}
 * concurrent cartridge batches per cycle, exposing {@link MaintenanceTarget} and {@link IRwsPlcEndpoint}.
 */
public final class AmmoAssemblyLineLogic implements StructureLogic, MaintenanceTarget, IRwsPlcEndpoint, WearView.Provider {
    public static final ResourceLocation LOGIC_ID = ResourceLocation.fromNamespaceAndPath(MigConstants.MOD_ID, "ammo_assembly_line");
    public static final ResourceLocation PROCESS_ID = ResourceLocation.fromNamespaceAndPath(MigConstants.MOD_ID, "ammo_assembly");

    public static final ResourceLocation CARBIDE_TOOL_ID = ResourceLocation.fromNamespaceAndPath("mi", "carbide_tool");
    public static final ResourceLocation HSS_TOOL_ID = ResourceLocation.fromNamespaceAndPath("mi", "hss_tool");
    public static final ResourceLocation DOSSIER_MATCH_RIFLING = ResourceLocation.fromNamespaceAndPath(MigConstants.MOD_ID, "match_rifling");
    public static final ResourceLocation DOSSIER_TUNGSTEN_PENETRATOR = ResourceLocation.fromNamespaceAndPath(MigConstants.MOD_ID, "tungsten_penetrator");

    public static final String PART_ASSEMBLY_DIE = "assembly_die";
    public static final int MIN_SEGMENTS = 1;
    public static final int MAX_SEGMENTS = 8;
    public static final long POWER_PER_BATCH_WATTS = 12_000L;
    public static final long ENERGY_PER_TICK_PER_BATCH_J = 600L;
    public static final int DURATION_TICKS = 80;
    public static final long BASE_DIE_LIFE = 1_000L;

    public record ItemReq(ResourceLocation itemId, int count, boolean consumed) {}

    public record AmmoRecipe(
            ResourceLocation outputAmmoId,
            int outputCount,
            List<ItemReq> inputs,
            @Nullable ResourceLocation requiredDossier,
            int durationTicks
    ) {}

    private static final ResourceLocation PRIMER_BOXER = mig("primer_boxer");
    private static final ResourceLocation SMOKELESS_PROP = mig("smokeless_propellant");
    private static final ResourceLocation PROGRESSIVE_PROP = mig("progressive_propellant");
    private static final ResourceLocation PROJ_LEAD = mig("proj_lead_core");
    private static final ResourceLocation PROJ_FMJ = mig("proj_fmj_jacketed");
    private static final ResourceLocation PROJ_STEEL = mig("proj_steel_penetrator");
    private static final ResourceLocation PROJ_TUNGSTEN = mig("proj_tungsten_core");
    private static final ResourceLocation TRACER = mig("tracer_compound");
    private static final ResourceLocation INCENDIARY = mig("incendiary_compound");
    private static final ResourceLocation POLYETHYLENE = ResourceLocation.fromNamespaceAndPath("mi", "polyethylene");
    private static final ResourceLocation ALLOY_STEEL_ROD = ResourceLocation.fromNamespaceAndPath("mi", "alloy_steel_rod");
    private static final ResourceLocation COPPER_PLATE = ResourceLocation.fromNamespaceAndPath("mi", "copper_plate");

    public static final List<AmmoRecipe> RECIPES = List.of(
            // 12.7x99 R4 (most specific first)
            new AmmoRecipe(mig("ammo_127_m903"), 2, List.of(
                    req(mig("casing_127x99"), 2), req(PROJ_TUNGSTEN, 2), req(POLYETHYLENE, 1), req(PROGRESSIVE_PROP, 4), req(PRIMER_BOXER, 2)
            ), DOSSIER_TUNGSTEN_PENETRATOR, DURATION_TICKS),
            new AmmoRecipe(mig("ammo_127_m8_api"), 2, List.of(
                    req(mig("casing_127x99"), 2), req(PROJ_STEEL, 2), req(INCENDIARY, 1), req(PROGRESSIVE_PROP, 4), req(PRIMER_BOXER, 2)
            ), null, DURATION_TICKS),
            new AmmoRecipe(mig("ammo_127_m33"), 2, List.of(
                    req(mig("casing_127x99"), 2), req(PROJ_STEEL, 2), req(PROGRESSIVE_PROP, 4), req(PRIMER_BOXER, 2)
            ), null, DURATION_TICKS),

            // .338 Lapua R4
            new AmmoRecipe(mig("ammo_338lm_ap"), 3, List.of(
                    req(mig("casing_338lm"), 3), req(PROJ_TUNGSTEN, 3), req(PROGRESSIVE_PROP, 3), req(PRIMER_BOXER, 3)
            ), DOSSIER_TUNGSTEN_PENETRATOR, DURATION_TICKS),
            new AmmoRecipe(mig("ammo_338lm_fmj"), 3, List.of(
                    req(mig("casing_338lm"), 3), req(PROJ_FMJ, 3), req(PROGRESSIVE_PROP, 3), req(PRIMER_BOXER, 3)
            ), DOSSIER_MATCH_RIFLING, DURATION_TICKS),

            // 7.62x54R R3 (7N13 hardened steel core AP before 7N1 match)
            new AmmoRecipe(mig("ammo_762x54r_7n13"), 4, List.of(
                    req(mig("casing_762x54r"), 4), req(PROJ_STEEL, 4), req(PROGRESSIVE_PROP, 2), req(PRIMER_BOXER, 4), req(ALLOY_STEEL_ROD, 1)
            ), null, DURATION_TICKS),
            new AmmoRecipe(mig("ammo_762x54r_7n1"), 4, List.of(
                    req(mig("casing_762x54r"), 4), req(PROJ_FMJ, 4), req(PROGRESSIVE_PROP, 2), req(PRIMER_BOXER, 4)
            ), DOSSIER_MATCH_RIFLING, DURATION_TICKS),

            // 7.62x51 R3/R4
            new AmmoRecipe(mig("ammo_762x51_m993"), 4, List.of(
                    req(mig("casing_762x51"), 4), req(PROJ_TUNGSTEN, 4), req(PROGRESSIVE_PROP, 2), req(PRIMER_BOXER, 4)
            ), DOSSIER_TUNGSTEN_PENETRATOR, DURATION_TICKS),
            new AmmoRecipe(mig("ammo_762x51_m62"), 4, List.of(
                    req(mig("casing_762x51"), 4), req(PROJ_FMJ, 4), req(PROGRESSIVE_PROP, 2), req(TRACER, 1), req(PRIMER_BOXER, 4)
            ), null, DURATION_TICKS),
            new AmmoRecipe(mig("ammo_762x51_m118"), 4, List.of(
                    req(mig("casing_762x51"), 4), req(PROJ_FMJ, 4), req(PROGRESSIVE_PROP, 2), req(PRIMER_BOXER, 4)
            ), DOSSIER_MATCH_RIFLING, DURATION_TICKS),

            // 5.8x42mm R3 (ap superset before dbp10; tracer superset before dvc12)
            new AmmoRecipe(mig("ammo_58x42_ap"), 6, List.of(
                    req(mig("casing_58x42"), 6), req(PROJ_STEEL, 6), req(PROGRESSIVE_PROP, 2), req(PRIMER_BOXER, 6), req(ALLOY_STEEL_ROD, 1)
            ), null, DURATION_TICKS),
            new AmmoRecipe(mig("ammo_58x42_tracer"), 6, List.of(
                    req(mig("casing_58x42"), 6), req(PROJ_FMJ, 6), req(PROGRESSIVE_PROP, 2), req(TRACER, 1), req(PRIMER_BOXER, 6)
            ), null, DURATION_TICKS),
            new AmmoRecipe(mig("ammo_58x42_dvc12"), 6, List.of(
                    req(mig("casing_58x42"), 6), req(PROJ_FMJ, 6), req(PROGRESSIVE_PROP, 2), req(PRIMER_BOXER, 6)
            ), DOSSIER_MATCH_RIFLING, DURATION_TICKS),
            new AmmoRecipe(mig("ammo_58x42_dbp10"), 6, List.of(
                    req(mig("casing_58x42"), 6), req(PROJ_STEEL, 6), req(PROGRESSIVE_PROP, 2), req(PRIMER_BOXER, 6)
            ), null, DURATION_TICKS),

            // 5.56x45 R3 (m855a1 superset before m855)
            new AmmoRecipe(mig("ammo_556_m855a1"), 6, List.of(
                    req(mig("casing_556x45"), 6), req(PROJ_STEEL, 6), req(PROGRESSIVE_PROP, 2), req(PRIMER_BOXER, 6), req(COPPER_PLATE, 1)
            ), null, DURATION_TICKS),
            new AmmoRecipe(mig("ammo_556_m856"), 6, List.of(
                    req(mig("casing_556x45"), 6), req(PROJ_FMJ, 6), req(PROGRESSIVE_PROP, 2), req(TRACER, 1), req(PRIMER_BOXER, 6)
            ), null, DURATION_TICKS),
            new AmmoRecipe(mig("ammo_556_mk262"), 6, List.of(
                    req(mig("casing_556x45"), 6), req(PROJ_FMJ, 6), req(PROGRESSIVE_PROP, 2), req(PRIMER_BOXER, 6)
            ), DOSSIER_MATCH_RIFLING, DURATION_TICKS),
            new AmmoRecipe(mig("ammo_556_m855"), 6, List.of(
                    req(mig("casing_556x45"), 6), req(PROJ_STEEL, 6), req(PROGRESSIVE_PROP, 2), req(PRIMER_BOXER, 6)
            ), null, DURATION_TICKS),

            // 5.45x39 R3 (bp superset before pp)
            new AmmoRecipe(mig("ammo_545x39_bp"), 6, List.of(
                    req(mig("casing_545x39"), 6), req(PROJ_STEEL, 6), req(PROGRESSIVE_PROP, 2), req(PRIMER_BOXER, 6), req(ALLOY_STEEL_ROD, 1)
            ), null, DURATION_TICKS),
            new AmmoRecipe(mig("ammo_545x39_pp"), 6, List.of(
                    req(mig("casing_545x39"), 6), req(PROJ_STEEL, 6), req(PROGRESSIVE_PROP, 1), req(PRIMER_BOXER, 6)
            ), null, DURATION_TICKS),

            // 5.7x28 R3
            new AmmoRecipe(mig("ammo_57x28_ss190"), 6, List.of(
                    req(mig("casing_57x28"), 6), req(PROJ_STEEL, 6), req(PROGRESSIVE_PROP, 1), req(PRIMER_BOXER, 6)
            ), null, DURATION_TICKS),
            new AmmoRecipe(mig("ammo_57x28_ss197"), 6, List.of(
                    req(mig("casing_57x28"), 6), req(PROJ_FMJ, 6), req(PROGRESSIVE_PROP, 1), req(PRIMER_BOXER, 6)
            ), null, DURATION_TICKS),

            // 9x39 R3
            new AmmoRecipe(mig("ammo_9x39_sp5"), 4, List.of(
                    req(mig("casing_9x39"), 4), req(PROJ_LEAD, 4), req(SMOKELESS_PROP, 1), req(PRIMER_BOXER, 4), req(POLYETHYLENE, 1)
            ), null, DURATION_TICKS),
            new AmmoRecipe(mig("ammo_9x39_sp6"), 4, List.of(
                    req(mig("casing_9x39"), 4), req(PROJ_STEEL, 4), req(PROGRESSIVE_PROP, 1), req(PRIMER_BOXER, 4)
            ), null, DURATION_TICKS),

            // 7.62x39 R3
            new AmmoRecipe(mig("ammo_762x39_ap"), 4, List.of(
                    req(mig("casing_762x39"), 4), req(PROJ_STEEL, 4), req(PROGRESSIVE_PROP, 1), req(PRIMER_BOXER, 4)
            ), null, DURATION_TICKS),
            new AmmoRecipe(mig("ammo_762x39_hp"), 4, List.of(
                    req(mig("casing_762x39"), 4), req(PROJ_FMJ, 4), req(PROGRESSIVE_PROP, 1), req(PRIMER_BOXER, 4)
            ), null, DURATION_TICKS),
            new AmmoRecipe(mig("ammo_762x39_us"), 4, List.of(
                    req(mig("casing_762x39"), 4), req(PROJ_LEAD, 4), req(SMOKELESS_PROP, 1), req(PRIMER_BOXER, 4), req(POLYETHYLENE, 1)
            ), null, DURATION_TICKS),

            // .45 ACP R3
            new AmmoRecipe(mig("ammo_45acp_jhp"), 4, List.of(
                    req(mig("casing_45acp"), 4), req(PROJ_FMJ, 4), req(PROGRESSIVE_PROP, 1), req(PRIMER_BOXER, 4)
            ), null, DURATION_TICKS),

            // 9x19 R3
            new AmmoRecipe(mig("ammo_9x19_ap"), 6, List.of(
                    req(mig("casing_9x19"), 6), req(PROJ_STEEL, 6), req(PROGRESSIVE_PROP, 1), req(PRIMER_BOXER, 6)
            ), null, DURATION_TICKS),
            new AmmoRecipe(mig("ammo_9x19_jhp"), 6, List.of(
                    req(mig("casing_9x19"), 6), req(PROJ_FMJ, 6), req(PROGRESSIVE_PROP, 1), req(PRIMER_BOXER, 6)
            ), null, DURATION_TICKS),
            new AmmoRecipe(mig("ammo_9x19_sub"), 6, List.of(
                    req(mig("casing_9x19"), 6), req(PROJ_LEAD, 6), req(SMOKELESS_PROP, 1), req(PRIMER_BOXER, 6), req(POLYETHYLENE, 1)
            ), null, DURATION_TICKS),

            // 12ga & .357 R3
            new AmmoRecipe(mig("ammo_12ga_ap20"), 4, List.of(
                    req(mig("hull_12ga"), 4), req(PROJ_STEEL, 4), req(PROGRESSIVE_PROP, 1), req(PRIMER_BOXER, 4)
            ), null, DURATION_TICKS),
            new AmmoRecipe(mig("ammo_357_jhp"), 4, List.of(
                    req(mig("casing_357"), 4), req(PROJ_FMJ, 4), req(PROGRESSIVE_PROP, 1), req(PRIMER_BOXER, 4)
            ), null, DURATION_TICKS)
    );

    private final MultiblockPortAccess portAccess;
    private final PlcReservationState reservation = new PlcReservationState();

    private int parallelCount = 1;
    private int activeRecipeIndex = -1;
    private int activeBatches;
    private int progressTicks;
    private long dieCapacity = BASE_DIE_LIFE;
    private long dieDamage;
    private int dieWorkmanship = MigConstants.DEFAULT_WORKMANSHIP;
    private int dieHeatTreatment = MigConstants.DEFAULT_HEAT_TREATMENT;
    private int maintenanceStatus = STATUS_IDLE;
    private boolean requireDossiers = true;

    public AmmoAssemblyLineLogic() {
        this(MultiblockPortAccess.LIVE);
    }

    public AmmoAssemblyLineLogic(MultiblockPortAccess portAccess) {
        this.portAccess = Objects.requireNonNull(portAccess, "portAccess");
    }

    public void setRequireDossiers(boolean requireDossiers) {
        this.requireDossiers = requireDossiers;
    }

    public static int clampParallelCount(int segmentCount) {
        return MigFixedMath.clamp(segmentCount, MIN_SEGMENTS, MAX_SEGMENTS);
    }

    @Override
    public int tickInterval() {
        return 10;
    }

    @Override
    public void onFormed(StructureContext ctx) {
        parallelCount = clampParallelCount(ctx.segmentCount());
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

        parallelCount = clampParallelCount(ctx.segmentCount());

        if (isWornOut()) {
            ctx.setActive(false);
            ctx.fault(ReasonCode.WORN_OUT);
            return;
        }

        List<Container> itemInputs = MultiblockPortAccess.itemContainers(ctx, portAccess, PortRole.INPUT);
        List<Container> itemOutputs = MultiblockPortAccess.itemContainers(ctx, portAccess, PortRole.OUTPUT);
        MultiblockPortAccess.autoPushOutputs(ctx, portAccess, PortType.ITEM);

        if (activeRecipeIndex < 0) {
            int matchIdx = findNextRecipe(itemInputs);
            if (matchIdx < 0) {
                ctx.setActive(false);
                ctx.idle();
                return;
            }
            AmmoRecipe recipe = RECIPES.get(matchIdx);
            Optional<Item> outItem = portAccess.findItem(recipe.outputAmmoId());
            if (outItem.isEmpty()) {
                ctx.setActive(false);
                ctx.blocked(ReasonCode.NO_RECIPE);
                return;
            }
            ItemStack template = new ItemStack(outItem.get());

            int maxByInputs = maxAffordableBatches(itemInputs, recipe, parallelCount);
            int maxByOutput = 0;
            for (int b = maxByInputs; b >= 1; b--) {
                if (MultiblockPortAccess.canInsertItem(itemOutputs, template, recipe.outputCount() * b)) {
                    maxByOutput = b;
                    break;
                }
            }
            if (maxByOutput <= 0) {
                ctx.setActive(false);
                ctx.blocked(ReasonCode.OUTPUT_FULL);
                return;
            }

            long perBatchTickJ = ENERGY_PER_TICK_PER_BATCH_J * dt;
            long availJ = MultiblockPortAccess.availableEnergy(ctx, portAccess, perBatchTickJ * maxByOutput);
            int batches = (int) Math.min(maxByOutput, availJ / perBatchTickJ);
            if (batches <= 0) {
                ctx.setActive(false);
                ctx.blocked(ReasonCode.NO_ENERGY);
                return;
            }

            // Consume inputs for `batches` parallel batches
            for (ItemReq req : recipe.inputs()) {
                if (req.consumed()) {
                    if (!MultiblockPortAccess.consumeItem(itemInputs, portAccess, req.itemId(), req.count() * batches)) {
                        ctx.setActive(false);
                        ctx.blocked(ReasonCode.MISSING_INPUT);
                        return;
                    }
                }
            }
            MultiblockPortAccess.drawEnergyFromPorts(ctx, portAccess, perBatchTickJ * batches, false);

            activeRecipeIndex = matchIdx;
            activeBatches = batches;
            progressTicks = Math.min(recipe.durationTicks(), dt);
            ctx.setActive(true);
            ctx.running();
            if (progressTicks >= recipe.durationTicks()) {
                completeActiveBatches(ctx, itemOutputs, recipe);
            }
            ctx.markDirty();
            return;
        }

        AmmoRecipe active = RECIPES.get(activeRecipeIndex);
        if (progressTicks >= active.durationTicks()) {
            // Finished batch waiting for output space: retry delivery without drawing power.
            completeActiveBatches(ctx, itemOutputs, active);
            if (activeRecipeIndex < 0 && !isWornOut()) {
                ctx.setActive(false);
                ctx.idle();
            }
            ctx.markDirty();
            return;
        }
        long tickEnergy = ENERGY_PER_TICK_PER_BATCH_J * Math.max(1, activeBatches) * dt;
        if (!MultiblockPortAccess.drawEnergyFromPorts(ctx, portAccess, tickEnergy, false)) {
            ctx.setActive(false);
            ctx.blocked(ReasonCode.NO_ENERGY);
            return;
        }

        progressTicks += dt;
        ctx.setActive(true);
        ctx.running();
        if (progressTicks >= active.durationTicks()) {
            completeActiveBatches(ctx, itemOutputs, active);
        }
        ctx.markDirty();
    }

    private void completeActiveBatches(StructureContext ctx, List<Container> itemOutputs, AmmoRecipe recipe) {
        int totalOutput = recipe.outputCount() * Math.max(1, activeBatches);
        ItemStack template = portAccess.findItem(recipe.outputAmmoId()).map(ItemStack::new).orElse(ItemStack.EMPTY);
        if (template.isEmpty() || !MultiblockPortAccess.canInsertItem(itemOutputs, template, totalOutput)) {
            progressTicks = recipe.durationTicks();
            ctx.setActive(false);
            ctx.blocked(ReasonCode.OUTPUT_FULL);
            return;
        }
        MultiblockPortAccess.insertItem(itemOutputs, template, totalOutput);
        MultiblockPortAccess.autoPushOutputs(ctx, portAccess, PortType.ITEM);
        dieDamage = Math.min(dieCapacity, dieDamage + activeBatches);
        activeRecipeIndex = -1;
        activeBatches = 0;
        progressTicks = 0;
        if (isWornOut()) {
            ctx.setActive(false);
            ctx.fault(ReasonCode.WORN_OUT);
        }
    }

    private int maxAffordableBatches(List<Container> itemInputs, AmmoRecipe recipe, int cap) {
        int max = cap;
        for (ItemReq req : recipe.inputs()) {
            int have = MultiblockPortAccess.countItem(itemInputs, portAccess, req.itemId());
            if (req.consumed()) {
                max = Math.min(max, have / req.count());
            } else if (have < req.count()) {
                return 0;
            }
        }
        return max;
    }

    private int findNextRecipe(List<Container> itemInputs) {
        for (int i = 0; i < RECIPES.size(); i++) {
            AmmoRecipe recipe = RECIPES.get(i);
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
    public void onSuspended(StructureContext ctx, SuspendReason reason) {
        ctx.setActive(false);
    }

    @Override
    public boolean useItem(StructureContext ctx, ItemStack stack, Player player) {
        if (!acceptsSpare(PART_ASSEMBLY_DIE, stack) || activeRecipeIndex >= 0) {
            return false;
        }
        applySpareDie(stack);
        if (!player.getAbilities().instabuild) {
            stack.shrink(1);
        }
        ctx.clearFault();
        ctx.markDirty();
        return true;
    }

    private void applySpareDie(ItemStack spare) {
        int workmanship = portAccess.readWorkmanship(spare);
        int heatTreatment = portAccess.readHeatTreatment(spare);
        int lifeBp = MigMaterialSheet.lifeFactorBp(workmanship, heatTreatment);
        this.dieWorkmanship = workmanship;
        this.dieHeatTreatment = heatTreatment;
        this.dieCapacity = Math.max(1L, MigFixedMath.mulDiv(BASE_DIE_LIFE, lifeBp, MigConstants.BP_ONE));
        this.dieDamage = 0L;
    }

    public int parallelCount() {
        return parallelCount;
    }

    public int activeBatches() {
        return activeBatches;
    }

    public int progressBp() {
        if (activeRecipeIndex < 0) {
            return 0;
        }
        int dur = RECIPES.get(activeRecipeIndex).durationTicks();
        return (int) MigFixedMath.mulDiv(progressTicks, MigConstants.BP_ONE, dur);
    }

    public boolean isWornOut() {
        return dieDamage >= dieCapacity;
    }

    // ---- MaintenanceTarget ----

    @Override
    public List<String> maintenanceParts() {
        return List.of(PART_ASSEMBLY_DIE);
    }

    @Override
    public boolean acceptsSpare(String part, ItemStack stack) {
        if (!PART_ASSEMBLY_DIE.equals(part) || stack.isEmpty()) {
            return false;
        }
        ResourceLocation id = portAccess.itemId(stack);
        return CARBIDE_TOOL_ID.equals(id) || HSS_TOOL_ID.equals(id);
    }

    @Override
    public int spareCount(StructureContext ctx, String part) {
        return PART_ASSEMBLY_DIE.equals(part) ? MultiblockPortAccess.countSpares(ctx, portAccess, part, this) : 0;
    }

    @Override
    public @Nullable String canStartMaintenance(StructureContext ctx, String part) {
        if (!PART_ASSEMBLY_DIE.equals(part)) {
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
                    applySpareDie(consumed);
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
        final long cap = dieCapacity;
        final long dmg = dieDamage;
        final int lifeBp = MigMaterialSheet.lifeFactorBp(dieWorkmanship, dieHeatTreatment);
        return List.of(new WearView() {
            @Override public String name() { return PART_ASSEMBLY_DIE; }
            @Override public long capacity() { return cap; }
            @Override public long damage() { return dmg; }
            @Override public boolean hotSwap() { return true; }
            @Override public double lifeFactor() { return lifeBp / (double) MigConstants.BP_ONE; }
        });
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
        sink.put("parallel_count", parallelCount);
        sink.put("active_batches", activeBatches);
        sink.put("progress_bp", progressBp());
        sink.put("die_damage", dieDamage);
        sink.put("die_capacity", dieCapacity);
        sink.put("die_remaining", Math.max(0L, dieCapacity - dieDamage));
        sink.put("maintenance_status", maintenanceStatus);
    }

    @Override
    public void save(CompoundTag tag, HolderLookup.Provider registries) {
        reservation.save(tag);
        tag.putInt("parallel_count", parallelCount);
        tag.putInt("active_recipe", activeRecipeIndex);
        tag.putInt("active_batches", activeBatches);
        tag.putInt("progress_ticks", progressTicks);
        tag.putLong("die_capacity", dieCapacity);
        tag.putLong("die_damage", dieDamage);
        tag.putInt("die_workmanship", dieWorkmanship);
        tag.putInt("die_heat_treatment", dieHeatTreatment);
        tag.putInt("maintenance_status", maintenanceStatus);
    }

    @Override
    public void load(CompoundTag tag, HolderLookup.Provider registries) {
        reservation.load(tag);
        parallelCount = tag.contains("parallel_count") ? clampParallelCount(tag.getInt("parallel_count")) : 1;
        activeRecipeIndex = tag.getInt("active_recipe");
        if (activeRecipeIndex >= RECIPES.size()) {
            activeRecipeIndex = -1;
        }
        activeBatches = Math.max(0, tag.getInt("active_batches"));
        progressTicks = Math.max(0, tag.getInt("progress_ticks"));
        dieCapacity = tag.contains("die_capacity") ? Math.max(1L, tag.getLong("die_capacity")) : BASE_DIE_LIFE;
        dieDamage = Math.max(0L, tag.getLong("die_damage"));
        dieWorkmanship = MigFixedMath.clamp(
                tag.contains("die_workmanship") ? tag.getInt("die_workmanship") : MigConstants.DEFAULT_WORKMANSHIP,
                0, MigConstants.MAX_WORKMANSHIP
        );
        dieHeatTreatment = MigFixedMath.clamp(tag.getInt("die_heat_treatment"), 0, MigConstants.MAX_HEAT_TREATMENT);
        maintenanceStatus = tag.getInt("maintenance_status");
    }

    private static ItemReq req(ResourceLocation itemId, int count) {
        return new ItemReq(itemId, count, true);
    }

    private static ResourceLocation mig(String path) {
        return ResourceLocation.fromNamespaceAndPath(MigConstants.MOD_ID, path);
    }
}
