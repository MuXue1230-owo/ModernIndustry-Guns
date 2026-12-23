package io.github.muxue1230.mig.neoforge.block;

import io.github.muxue1230.mig.neoforge.blockentity.NitrationControlValveBlockEntity;
import io.github.muxue1230.mig.neoforge.registry.MigRegistriesNeo;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.phys.BlockHitResult;
import org.jetbrains.annotations.Nullable;

public class NitrationControlValveBlock extends Block implements EntityBlock {
    public static final DirectionProperty FACING = HorizontalDirectionalBlock.FACING;

    public NitrationControlValveBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING);
    }

    @Override
    public @Nullable BlockState getStateForPlacement(BlockPlaceContext context) {
        return defaultBlockState().setValue(FACING, context.getHorizontalDirection().getOpposite());
    }

    @Override
    public @Nullable BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new NitrationControlValveBlockEntity(pos, state);
    }

    @Override
    public @Nullable <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
        if (level.isClientSide() || type != MigRegistriesNeo.NITRATION_CONTROL_VALVE_BE.get()) {
            return null;
        }
        return (lvl, pos, st, be) -> NitrationControlValveBlockEntity.serverTick(lvl, pos, st, (NitrationControlValveBlockEntity) be);
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hitResult) {
        if (!level.isClientSide() && level.getBlockEntity(pos) instanceof NitrationControlValveBlockEntity be) {
            int cur = be.core().coolingValveBp();
            int next = player.isShiftKeyDown() ? Math.max(0, cur - 1_000) : (cur >= 10_000 ? 0 : cur + 1_000);
            be.core().setCoolingValveBp(next);
            be.setChanged();
            player.displayClientMessage(Component.literal("Nitration Cooling Valve: " + (next / 100) + "%"), true);
        }
        return InteractionResult.sidedSuccess(level.isClientSide());
    }
}
