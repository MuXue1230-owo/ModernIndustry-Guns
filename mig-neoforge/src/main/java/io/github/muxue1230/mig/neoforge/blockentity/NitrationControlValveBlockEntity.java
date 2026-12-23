package io.github.muxue1230.mig.neoforge.blockentity;

import io.github.muxue1230.mi.api.control.ControlPoint;
import io.github.muxue1230.mi.api.machine.DataPointProvider;
import io.github.muxue1230.mi.api.machine.DataPointSink;
import io.github.muxue1230.mig.api.plc.IRwsPlcEndpoint;
import io.github.muxue1230.mig.industry.logic.NitrationReactorLogic;
import io.github.muxue1230.mig.industry.machine.NitrationControlValveCore;
import io.github.muxue1230.mig.neoforge.registry.MigRegistriesNeo;
import io.github.muxue1230.mig.platform.MigPlatform;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Standalone {@code mig:nitration_control_valve} block entity exposing {@link ControlPoint},
 * {@link DataPointProvider}, and {@link IRwsPlcEndpoint}, and syncing {@code cooling_valve_bp}
 * to adjacent {@link NitrationReactorLogic} controllers.
 */
public class NitrationControlValveBlockEntity extends BlockEntity implements ControlPoint, DataPointProvider, IRwsPlcEndpoint {
    private static final MethodHandles.Lookup LOOKUP = MethodHandles.publicLookup();
    private static final MethodHandle NO_LOGIC = MethodHandles.identity(Object.class);
    private static final Map<Class<?>, MethodHandle> MH_LOGIC = new ConcurrentHashMap<>();

    private final NitrationControlValveCore core = new NitrationControlValveCore();

    public NitrationControlValveBlockEntity(BlockPos pos, BlockState state) {
        super(MigRegistriesNeo.NITRATION_CONTROL_VALVE_BE.get(), pos, state);
    }

    public NitrationControlValveCore core() {
        return core;
    }

    @Override
    public void onLoad() {
        super.onLoad();
        if (level != null && !level.isClientSide()) {
            MigPlatform.physics().bindPlcEndpoint(this, this);
        }
    }

    public static void serverTick(Level level, BlockPos pos, BlockState state, NitrationControlValveBlockEntity be) {
        if (level.isClientSide() || (level.getGameTime() % 10L) != 0L) {
            return;
        }
        int flowBp = be.core.effectiveFlowBp();
        for (Direction dir : Direction.values()) {
            BlockEntity neighbor = level.getBlockEntity(pos.relative(dir));
            if (neighbor == null) continue;
            Object logic = extractLogic(neighbor);
            if (logic instanceof NitrationReactorLogic reactor && reactor.coolingValveBp() != flowBp) {
                reactor.setCoolingValveBp(flowBp);
                neighbor.setChanged();
            }
        }
    }

    private static @Nullable Object extractLogic(BlockEntity be) {
        MethodHandle mh = MH_LOGIC.get(be.getClass());
        if (mh == null) {
            try {
                mh = LOOKUP.unreflect(be.getClass().getMethod("logic"));
                MH_LOGIC.put(be.getClass(), mh);
            } catch (Throwable ignored) {
                MH_LOGIC.put(be.getClass(), NO_LOGIC);
                return null;
            }
        }
        if (mh == NO_LOGIC) return null;
        try {
            return mh.invoke(be);
        } catch (Throwable ignored) {
            return null;
        }
    }

    @Override
    public String label() {
        return core.label();
    }

    @Override
    public void setLabel(String label) {
        core.setLabel(label);
        setChanged();
    }

    @Override
    public double readControl(String field) {
        return core.readControl(field);
    }

    @Override
    public boolean writeControl(String field, double value) {
        boolean ok = core.writeControl(field, value);
        if (ok) setChanged();
        return ok;
    }

    @Override
    public boolean reserve(UUID owner, long gameTick) {
        boolean ok = core.reserve(owner, gameTick);
        if (ok) setChanged();
        return ok;
    }

    @Override
    public boolean release(UUID owner) {
        boolean ok = core.release(owner);
        if (ok) setChanged();
        return ok;
    }

    @Override
    public boolean isReserved() {
        return core.isReserved();
    }

    @Override
    public @Nullable UUID owner() {
        return core.owner();
    }

    @Override
    public void writeDataPoints(DataPointSink sink) {
        core.writeDataPoints(sink);
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        core.save(tag);
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        core.load(tag);
    }
}
