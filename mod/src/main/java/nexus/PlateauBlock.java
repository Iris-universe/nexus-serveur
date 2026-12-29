package nexus;

import net.minecraft.core.*;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.*;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.entity.*;
import net.minecraft.world.level.block.state.*;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.phys.BlockHitResult;

/** Le plateau d'essai : on y monte sa machine, un clic et l'épreuve commence (Epreuve). Le visiteur arrive du côté de la flèche. */
public class PlateauBlock extends HorizontalDirectionalBlock implements EntityBlock {
    public static final com.mojang.serialization.MapCodec<PlateauBlock> CODEC = simpleCodec(PlateauBlock::new); public static final BooleanProperty SIGNAL = BooleanProperty.create("signal");
    public PlateauBlock(Properties p) { super(p); registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH).setValue(SIGNAL, false)); }
    @Override protected com.mojang.serialization.MapCodec<PlateauBlock> codec() { return CODEC; }
    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) { b.add(FACING, SIGNAL); }
    @Override public BlockEntity newBlockEntity(BlockPos p, BlockState s) { return new PlateauBE(p, s); }
    /** Il lui faut une place vide : ce qui est déjà monté là, à toi ou à un autre, le vaisseau ne l'emportera jamais. */
    @Override public BlockState getStateForPlacement(BlockPlaceContext c) {
        for (BlockPos q : Epreuve.blocs(c.getClickedPos())) if (c.getLevel().getBlockEntity(q) instanceof CadreBE || c.getLevel().getBlockState(q).getBlock() instanceof PlateauBlock) { if (c.getPlayer() instanceof ServerPlayer j) j.displayClientMessage(Component.literal("Pas si près de ce qui est déjà monté").withColor(0xE65C5C), true); return null; }
        return defaultBlockState().setValue(FACING, c.getHorizontalDirection().getOpposite());
    }
    @Override protected InteractionResult useWithoutItem(BlockState s, Level l, BlockPos p, Player j, BlockHitResult h) { if (j instanceof ServerPlayer x && l.getBlockEntity(p) instanceof PlateauBE b) b.clic(x); return InteractionResult.sidedSuccess(l.isClientSide); }
    /** Ce qui se pose, se pose dessus : une pièce, un coffre, une porte, un seau. Le reste, ou la main vide : l'épreuve. */
    @Override protected net.minecraft.world.ItemInteractionResult useItemOn(net.minecraft.world.item.ItemStack i, BlockState s, Level l, BlockPos p, Player j, net.minecraft.world.InteractionHand m, BlockHitResult h) {
        return i.getItem() instanceof net.minecraft.world.item.BlockItem || i.getItem() instanceof net.minecraft.world.item.BucketItem || net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(i.getItem()).getNamespace().equals("nexus") ? net.minecraft.world.ItemInteractionResult.SKIP_DEFAULT_BLOCK_INTERACTION : net.minecraft.world.ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
    }
    @Override protected boolean isSignalSource(BlockState s) { return true; }
    @Override protected int getSignal(BlockState s, BlockGetter l, BlockPos p, Direction d) { return s.getValue(SIGNAL) ? 15 : 0; }
    @SuppressWarnings("unchecked") @Override public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level l, BlockState s, BlockEntityType<T> t) { return l.isClientSide || t != Registre.PLATEAU_BE.get() ? null : (w, p, q, b) -> ((PlateauBE) b).tour(); }
    @Override protected void onRemove(BlockState s, Level l, BlockPos p, BlockState n, boolean m) { if (!s.is(n.getBlock()) && l instanceof ServerLevel w && l.getBlockEntity(p) instanceof PlateauBE b) b.arreter(w); super.onRemove(s, l, p, n, m); }
}
