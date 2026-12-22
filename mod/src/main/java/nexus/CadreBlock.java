package nexus;

import com.mojang.serialization.MapCodec;
import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.core.*;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.*;
import net.minecraft.world.level.block.state.properties.*;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.minecraft.world.phys.*;
import net.minecraft.world.phys.shapes.*;

/** Le bloc qui porte la grille 8x8x8 : une cage de cubion, ou des bions posés seuls. */
public class CadreBlock extends BaseEntityBlock {
    public static final MapCodec<CadreBlock> CODEC = simpleCodec(CadreBlock::new);
    public static final BooleanProperty ACTIF = BooleanProperty.create("actif");
    public static final IntegerProperty LUMIERE = IntegerProperty.create("lumiere", 0, 15);
    static final VoxelShape CAGE;
    static {
        VoxelShape v = Shapes.empty();
        for (int a = 0; a < 16; a += 15) for (int b = 0; b < 16; b += 15)
            v = Shapes.or(v, Block.box(0, a, b, 16, a + 1, b + 1), Block.box(a, 0, b, a + 1, 16, b + 1), Block.box(a, b, 0, a + 1, b + 1, 16));
        CAGE = v;
    }
    public CadreBlock(Properties p) { super(p); registerDefaultState(stateDefinition.any().setValue(ACTIF, false).setValue(LUMIERE, 0)); }
    @Override protected MapCodec<CadreBlock> codec() { return CODEC; }
    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) { b.add(ACTIF, LUMIERE); }
    @Override public BlockEntity newBlockEntity(BlockPos p, BlockState s) { return new CadreBE(p, s); }
    @Override protected RenderShape getRenderShape(BlockState s) { return RenderShape.MODEL; }
    @Override protected VoxelShape getShape(BlockState s, BlockGetter l, BlockPos p, CollisionContext c) { return l.getBlockEntity(p) instanceof CadreBE b ? b.forme() : Shapes.block(); }
    @Override protected VoxelShape getOcclusionShape(BlockState s, BlockGetter l, BlockPos p) { return Shapes.empty(); }
    @Override protected boolean propagatesSkylightDown(BlockState s, BlockGetter l, BlockPos p) { return true; }
    @Override public int getLightEmission(BlockState s, BlockGetter l, BlockPos p) { return s.getValue(LUMIERE); }
    @Override protected boolean isSignalSource(BlockState s) { return true; }
    @Override protected int getSignal(BlockState s, BlockGetter l, BlockPos p, Direction d) { return s.getValue(ACTIF) ? 15 : 0; }
    @Override protected void tick(BlockState s, ServerLevel l, BlockPos p, RandomSource r) { if (l.getBlockEntity(p) instanceof CadreBE b) b.rendezVous(); }
    /** De la redstone (pas un autre cubion : eux se parlent par leurs contacts) allume le cubion. */
    @Override protected void neighborChanged(BlockState s, Level l, BlockPos p, Block de, BlockPos ou, boolean m) {
        if (!l.isClientSide && !(de instanceof CadreBlock) && !(l.getBlockState(ou).getBlock() instanceof CadreBlock)
            && l.getSignal(ou, Direction.getNearest(Vec3.atLowerCornerOf(ou.subtract(p)))) > 0 && l.getBlockEntity(p) instanceof CadreBE b && !b.actif()) b.impulsion(40);
    }
    @Override protected InteractionResult useWithoutItem(BlockState s, Level l, BlockPos p, Player j, BlockHitResult h) {
        if (!(l.getBlockEntity(p) instanceof CadreBE b)) return InteractionResult.PASS;
        Pose v = b.vise(h.getLocation().subtract(Vec3.atLowerCornerOf(p)));
        if (v == null) return InteractionResult.PASS;
        if (l.isClientSide) return InteractionResult.SUCCESS;
        if (j.isShiftKeyDown()) { if (!j.mayBuild()) return InteractionResult.FAIL; Registre.donner(j, b.retirer(v)); return InteractionResult.CONSUME; }
        switch (v.id()) {
            case "bion_interface" -> b.basculer();
            case "bion_nfc" -> b.impulsion(40);
            default -> j.displayClientMessage(Component.literal(v.bion().nom()).withColor(v.bion().couleur())
                    .append(Component.literal(" · " + v.bion().etatEnClair()).withStyle(ChatFormatting.GRAY)), true);
        }
        return InteractionResult.CONSUME;
    }
    @Override protected List<ItemStack> getDrops(BlockState s, LootParams.Builder c) {
        return c.getOptionalParameter(LootContextParams.BLOCK_ENTITY) instanceof CadreBE b ? b.tout() : List.of();
    }
    @Override public ItemStack getCloneItemStack(BlockState s, HitResult t, LevelReader l, BlockPos p, Player j) {
        if (!(l.getBlockEntity(p) instanceof CadreBE b)) return ItemStack.EMPTY;
        Pose v = b.vise(t.getLocation().subtract(Vec3.atLowerCornerOf(p)));
        return v != null ? CadreBE.objet(v.id()) : CadreBE.objet("cubion");
    }
}
