package nexus;

import java.util.*;
import net.minecraft.core.*;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.*;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.*;

/** Un tuyau rond de 35 mm : il se relie tout seul à ses voisins, sauf là où on a coupé. */
public class TuyauBlock extends Block {
    /** Les noms false/true viennent de la 0.2 : les anciens mondes se relisent sans rien perdre. */
    public enum Lien implements StringRepresentable {
        NON("false"), RELIE("true"), COUPE("coupe");
        private final String nom; Lien(String n) { nom = n; }
        @Override public String getSerializedName() { return nom; }
    }
    public static final Map<Direction, EnumProperty<Lien>> COTES = new EnumMap<>(Direction.class);
    static { for (Direction d : Direction.values()) COTES.put(d, EnumProperty.create(d.getName(), Lien.class)); }
    /** Le vrai tuyau fait 0,55 pixel ; on le vise dans un manchon de 96 mm, sinon c'est impossible. */
    private static final VoxelShape[] FORMES = forme(0.75), CHOC = forme(0.28);
    private static VoxelShape[] forme(double r) {
        VoxelShape[] f = new VoxelShape[64]; double a = 8 - r, b = 8 + r;
        for (int m = 0; m < 64; m++) {
            VoxelShape v = Block.box(a, a, a, b, b, b);
            for (Direction d : Direction.values()) if ((m >> d.get3DDataValue() & 1) != 0) v = Shapes.or(v, bras(d, a, b));
            f[m] = v;
        }
        return f;
    }
    private static VoxelShape bras(Direction d, double a, double b) { int x = d.getStepX(), y = d.getStepY(), z = d.getStepZ(); return Block.box(x < 0 ? 0 : a, y < 0 ? 0 : a, z < 0 ? 0 : a, x > 0 ? 16 : b, y > 0 ? 16 : b, z > 0 ? 16 : b); }

    public TuyauBlock(Properties p) { super(p); BlockState s = stateDefinition.any(); for (var c : COTES.values()) s = s.setValue(c, Lien.NON); registerDefaultState(s); }
    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) { COTES.values().forEach(b::add); }
    public static Lien lien(BlockState s, Direction d) { return s.getBlock() instanceof TuyauBlock ? s.getValue(COTES.get(d)) : Lien.NON; }
    /** Une coupure est gardée des deux côtés : un tuyau reposé la retrouve. */
    private static Lien avec(BlockState voisin, Direction d) { return !(voisin.getBlock() instanceof TuyauBlock) ? Lien.NON : lien(voisin, d.getOpposite()) == Lien.COUPE ? Lien.COUPE : Lien.RELIE; }
    /** Celui qu'on pose là, avec ces côtés coupés d'avance (un bit chacun). */
    static BlockState etat(Level l, BlockPos p, int coupes) { BlockState s = Registre.TUYAU.get().defaultBlockState(); for (Direction d : Direction.values()) s = s.setValue(COTES.get(d), (coupes >> d.get3DDataValue() & 1) != 0 ? Lien.COUPE : avec(l.getBlockState(p.relative(d)), d)); return s; }
    @Override public BlockState getStateForPlacement(BlockPlaceContext c) {
        BlockState s = defaultBlockState();
        for (Direction d : Direction.values()) s = s.setValue(COTES.get(d), avec(c.getLevel().getBlockState(c.getClickedPos().relative(d)), d));
        return s;
    }
    @Override protected BlockState updateShape(BlockState s, Direction d, BlockState v, LevelAccessor l, BlockPos p, BlockPos q) { return lien(s, d) == Lien.COUPE ? s : s.setValue(COTES.get(d), avec(v, d)); }
    /** Coupe ou remet cette connexion-là. false : rien à faire de ce côté. */
    public static boolean basculer(Level l, BlockPos p, Direction d) {
        BlockState s = l.getBlockState(p), v = l.getBlockState(p.relative(d)); boolean voisin = v.getBlock() instanceof TuyauBlock; Lien a = lien(s, d);
        if (!voisin && a != Lien.COUPE) return false;
        Lien n = !voisin ? Lien.NON : a == Lien.RELIE ? Lien.COUPE : Lien.RELIE; int muet = UPDATE_CLIENTS | UPDATE_KNOWN_SHAPE;
        l.setBlock(p, s.setValue(COTES.get(d), n), muet);
        if (voisin) l.setBlock(p.relative(d), v.setValue(COTES.get(d.getOpposite()), n), muet);
        return true;
    }
    /** Le côté dont on parle quand on vise là : le bras touché, sinon la face du milieu. */
    public static Direction cote(BlockPos p, Vec3 ou, Direction face) {
        Vec3 v = ou.subtract(Vec3.atCenterOf(p)); double m = Math.max(Math.abs(v.x), Math.max(Math.abs(v.y), Math.abs(v.z)));
        return m < .06 ? face : Direction.getNearest(v);
    }
    public static VoxelShape bras(Direction d) { return bras(d, 7.25, 8.75); }
    @Override protected VoxelShape getShape(BlockState s, BlockGetter l, BlockPos p, CollisionContext c) { return FORMES[masque(s, false)]; }
    @Override protected VoxelShape getCollisionShape(BlockState s, BlockGetter l, BlockPos p, CollisionContext c) { return CHOC[masque(s, false)]; }
    /** Un bit par côté qui a un bras ; ou seulement les coupés. */
    public static int masque(BlockState s, boolean coupes) { int m = 0; for (Direction d : Direction.values()) { Lien k = lien(s, d); if (coupes ? k == Lien.COUPE : k != Lien.NON) m |= 1 << d.get3DDataValue(); } return m; }
    @Override protected boolean propagatesSkylightDown(BlockState s, BlockGetter l, BlockPos p) { return true; }
}
