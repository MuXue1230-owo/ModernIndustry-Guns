package io.github.muxue1230.mig.neoforge.blockentity;

import io.github.muxue1230.mi.api.control.ControlPoint;
import io.github.muxue1230.mi.api.machine.DataPointProvider;
import io.github.muxue1230.mi.api.machine.DataPointSink;
import io.github.muxue1230.mig.api.plc.IRwsPlcEndpoint;
import io.github.muxue1230.mig.api.spec.AmmoSpec;
import io.github.muxue1230.mig.industry.machine.BallisticChronographCore;
import io.github.muxue1230.mig.neoforge.registry.MigRegistriesNeo;
import io.github.muxue1230.mig.platform.MigPlatform;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;

import java.util.UUID;

/**
 * Single-block {@code mig:ballistic_chronograph} entity exposing {@link ControlPoint},
 * {@link DataPointProvider}, and {@link IRwsPlcEndpoint}.
 */
public class BallisticChronographBlockEntity extends BlockEntity implements ControlPoint, DataPointProvider, IRwsPlcEndpoint {
    private final BallisticChronographCore core = new BallisticChronographCore();

    public BallisticChronographBlockEntity(BlockPos pos, BlockState state) {
        super(MigRegistriesNeo.BALLISTIC_CHRONOGRAPH_BE.get(), pos, state);
    }

    public BallisticChronographCore core() {
        return core;
    }

    @Override
    public void onLoad() {
        super.onLoad();
        if (level != null && !level.isClientSide()) {
            MigPlatform.physics().bindPlcEndpoint(this, this);
        }
    }

    public BallisticChronographCore.Measurement recordProjectilePass(AmmoSpec ammo, int velocityMmS) {
        BallisticChronographCore.Measurement m = core.recordShot(ammo, velocityMmS);
        setChanged();
        if (level != null && !level.isClientSide()) {
            level.playSound(null, worldPosition, MigRegistriesNeo.SOUND_CHRONOGRAPH_BEEP.get(), SoundSource.BLOCKS, 0.8f, m.passed() ? 1.1f : 0.7f);
        }
        return m;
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
