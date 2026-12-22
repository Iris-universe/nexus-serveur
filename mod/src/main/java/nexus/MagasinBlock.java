package nexus;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.*;
import net.minecraft.world.phys.BlockHitResult;

/** La borne du magasin stellaire. */
public class MagasinBlock extends HorizontalDirectionalBlock {
    public static final com.mojang.serialization.MapCodec<MagasinBlock> CODEC = simpleCodec(MagasinBlock::new);
    public MagasinBlock(Properties p) { super(p); registerDefaultState(stateDefinition.any().setValue(FACING, net.minecraft.core.Direction.NORTH)); }
    @Override protected com.mojang.serialization.MapCodec<MagasinBlock> codec() { return CODEC; }
    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) { b.add(FACING); }
    @Override public BlockState getStateForPlacement(BlockPlaceContext c) { return defaultBlockState().setValue(FACING, c.getHorizontalDirection().getOpposite()); }
    @Override protected InteractionResult useWithoutItem(BlockState s, Level l, BlockPos p, Player j, BlockHitResult h) {
        if (j instanceof ServerPlayer sj) Reseau.ouvrirMagasin(sj, "");
        return InteractionResult.sidedSuccess(l.isClientSide);
    }
}
