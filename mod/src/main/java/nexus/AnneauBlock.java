package nexus;

import net.minecraft.core.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.*;
import net.minecraft.world.level.block.state.properties.*;
import net.minecraft.world.phys.shapes.*;

/** Un segment d'anneau de portail. Douze en rond (5 × 5 sans les coins) prennent leur vraie forme d'arc ; chacun s'allume quand la réserve passe son douzième. */
public class AnneauBlock extends Block {
    /** 0 = seul ; sinon sa place dans Portail.TOUR, plus un. */
    public static final IntegerProperty PLACE = IntegerProperty.create("place", 0, 12); public static final BooleanProperty LARGE = BooleanProperty.create("large"), ALLUME = BlockStateProperties.LIT;
    private static final VoxelShape X = box(0, 0, 3, 16, 16, 13), Z = box(3, 0, 0, 13, 16, 16);
    public AnneauBlock(Properties p) { super(p); registerDefaultState(stateDefinition.any().setValue(PLACE, 0).setValue(LARGE, true).setValue(ALLUME, false)); }
    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) { b.add(PLACE, LARGE, ALLUME); }
    @Override public BlockState getStateForPlacement(net.minecraft.world.item.context.BlockPlaceContext c) { return defaultBlockState().setValue(LARGE, c.getHorizontalDirection().getAxis() == Direction.Axis.Z); }
    @Override protected VoxelShape getShape(BlockState s, BlockGetter l, BlockPos p, CollisionContext c) { return s.getValue(LARGE) ? X : Z; }
    @Override protected void onPlace(BlockState s, Level l, BlockPos p, BlockState a, boolean m) { super.onPlace(s, l, p, a, m); if (!s.is(a.getBlock()) && l instanceof ServerLevel w) Portail.segment(w, p); }
    @Override protected void onRemove(BlockState s, Level l, BlockPos p, BlockState n, boolean m) { super.onRemove(s, l, p, n, m); if (!s.is(n.getBlock()) && l instanceof ServerLevel w) Portail.defaire(w, p, s); }
}
