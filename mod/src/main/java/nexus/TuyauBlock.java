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
    /** Le vrai tuyau fait 35 mm (0,55 pixel) ; on le vise dans un manchon de 96 mm, sinon c'est impossible. */
    private static final VoxelShape[] FORMES = forme(0.75), CHOC = forme(0.28);
    private static VoxelShape[] forme(double r) {
        VoxelShape[] f = new VoxelShape[64]; double a = 8 - r, b = 8 + r;
        for (int m = 0; m < 64; m++) {
            VoxelShape v = Block.box(a, a, a, b, b, b);
            for (Direction d : Direction.values()) if ((m >> d.get3DDataValue() & 1) != 0) {
                int x = d.getStepX(), y = d.getStepY(), z = d.getStepZ();
                v = Shapes.or(v, Block.box(x < 0 ? 0 : a, y < 0 ? 0 : a, z < 0 ? 0 : a, x > 0 ? 16 : b, y > 0 ? 16 : b, z > 0 ? 16 : b));
            }
            f[m] = v;
        }
        return f;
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
        return FORMES[masque(s)];
    }
    @Override protected VoxelShape getCollisionShape(BlockState s, BlockGetter l, BlockPos p, CollisionContext c) { return CHOC[masque(s)]; }
    /** Un bit par côté relié. */
    public static int masque(BlockState s) { int m = 0; for (Direction d : Direction.values()) if (s.getValue(COTES.get(d))) m |= 1 << d.get3DDataValue(); return m; }
    @Override protected boolean propagatesSkylightDown(BlockState s, BlockGetter l, BlockPos p) { return true; }
}
