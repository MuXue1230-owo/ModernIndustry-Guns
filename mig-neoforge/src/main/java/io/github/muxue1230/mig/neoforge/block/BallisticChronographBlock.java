package io.github.muxue1230.mig.neoforge.block;

import io.github.muxue1230.mig.api.spec.AmmoSpec;
import io.github.muxue1230.mig.industry.machine.BallisticChronographCore;
import io.github.muxue1230.mig.neoforge.blockentity.BallisticChronographBlockEntity;
import io.github.muxue1230.mig.neoforge.item.MigAmmoItem;
import io.github.muxue1230.mig.weapon.catalog.MigCanonicalCatalog;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.phys.BlockHitResult;
import org.jetbrains.annotations.Nullable;

public class BallisticChronographBlock extends Block implements EntityBlock {
    public static final DirectionProperty FACING = HorizontalDirectionalBlock.FACING;

    public BallisticChronographBlock(Properties properties) {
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
        return new BallisticChronographBlockEntity(pos, state);
    }

    @Override
    protected ItemInteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hitResult) {
        if (!level.isClientSide() && stack.getItem() instanceof MigAmmoItem ammoItem
                && level.getBlockEntity(pos) instanceof BallisticChronographBlockEntity be) {
            AmmoSpec spec = MigCanonicalCatalog.findAmmo(ammoItem.ammoId()).orElse(null);
            if (spec != null) {
                BallisticChronographCore.Measurement m = be.core().testBatchShot(spec, spec.refBarrelMm(), 2932, 8);
                be.setChanged();
                player.displayClientMessage(Component.literal(String.format(
                        "Chrono: %d m/s | %d J | %.1f mm RHA | SD %d m/s | %s",
                        m.velocityMs(), m.energyJ(), m.rhaUm() / 1000.0, m.sdMs(), m.passed() ? "PASS" : "FAIL"
                )), true);
                return ItemInteractionResult.SUCCESS;
            }
        }
        return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hitResult) {
        if (!level.isClientSide() && level.getBlockEntity(pos) instanceof BallisticChronographBlockEntity be) {
            BallisticChronographCore.Measurement m = be.core().currentMeasurement();
            player.displayClientMessage(Component.literal(String.format(
                    "Chrono [%d samples]: %d m/s | %d J | %.1f mm RHA | SD %d m/s | %s",
                    m.sampleCount(), m.velocityMs(), m.energyJ(), m.rhaUm() / 1000.0, m.sdMs(), m.passed() ? "PASS" : "FAIL"
            )), true);
        }
        return InteractionResult.sidedSuccess(level.isClientSide());
    }
}
