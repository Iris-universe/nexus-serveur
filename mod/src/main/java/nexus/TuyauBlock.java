package nexus;

import java.util.*;
import net.minecraft.core.*;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.*;
import net.minecraft.world.level.block.state.properties.*;
import net.minecraft.world.phys.shapes.*;

/** Un tuyau : il se relie tout seul à ses voisins, et le cubion roule dessus. */
public class TuyauBlock extends Block {
    static final Map<Direction, BooleanProperty> COTES = PipeBlock.PROPERTY_BY_DIRECTION;
    private static final VoxelShape[] FORMES = new VoxelShape[64];
    static {
        for (int m = 0; m < 64; m++) {
            VoxelShape v = Block.box(5, 5, 5, 11, 11, 11);
            for (Direction d : Direction.values()) if ((m >> d.get3DDataValue() & 1) != 0) {
                int x = d.getStepX(), y = d.getStepY(), z = d.getStepZ();
                v = Shapes.or(v, Block.box(x < 0 ? 0 : 5, y < 0 ? 0 : 5, z < 0 ? 0 : 5, x > 0 ? 16 : 11, y > 0 ? 16 : 11, z > 0 ? 16 : 11));
            }
            FORMES[m] = v;
        }
    }
    public TuyauBlock(Properties p) { super(p); BlockState s = stateDefinition.any(); for (var c : COTES.values()) s = s.setValue(c, false); registerDefaultState(s); }
    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) { COTES.values().forEach(b::add); }
    @Override public BlockState getStateForPlacement(BlockPlaceContext c) {
        BlockState s = defaultBlockState();
        for (Direction d : Direction.values()) s = s.setValue(COTES.get(d), c.getLevel().getBlockState(c.getClickedPos().relative(d)).is(this));
        return s;
    }
    @Override protected BlockState updateShape(BlockState s, Direction d, BlockState v, LevelAccessor l, BlockPos p, BlockPos q) { return s.setValue(COTES.get(d), v.is(this)); }
    @Override protected VoxelShape getShape(BlockState s, BlockGetter l, BlockPos p, CollisionContext c) {
        int m = 0; for (Direction d : Direction.values()) if (s.getValue(COTES.get(d))) m |= 1 << d.get3DDataValue();
        return FORMES[m];
    }
    @Override protected boolean propagatesSkylightDown(BlockState s, BlockGetter l, BlockPos p) { return true; }
}
