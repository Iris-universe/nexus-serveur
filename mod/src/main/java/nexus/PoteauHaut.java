package nexus;

import net.minecraft.core.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.*;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.*;
import net.minecraft.world.phys.shapes.*;

/** Le haut d'un poteau, là où sont les attaches : dessiné par le bas, mais visé, cassé et câblé comme lui. */
public class PoteauHaut extends Block {
    private static final VoxelShape FORME = Shapes.or(box(6, 0, 6, 10, 9, 10), box(3, 8, 3, 13, 14, 13)), TIGE = box(7, 0, 7, 9, 11, 9);
    public PoteauHaut(Properties p) { super(p); }
    @Override protected RenderShape getRenderShape(BlockState s) { return RenderShape.INVISIBLE; }
    @Override protected VoxelShape getShape(BlockState s, BlockGetter l, BlockPos p, CollisionContext c) { return FORME; }
    @Override protected VoxelShape getCollisionShape(BlockState s, BlockGetter l, BlockPos p, CollisionContext c) { return TIGE; }
    @Override protected VoxelShape getOcclusionShape(BlockState s, BlockGetter l, BlockPos p) { return Shapes.empty(); }
    @Override protected boolean propagatesSkylightDown(BlockState s, BlockGetter l, BlockPos p) { return true; }
    static boolean poteau(BlockState s) { return s.getBlock() instanceof ElecBlock e && e.genre == Courant.Genre.POTEAU; }
    /** La machine qu'on vise vraiment : le pied, si c'est le haut d'un poteau. */
    public static BlockPos pied(BlockGetter l, BlockPos p) { return l.getBlockState(p).getBlock() instanceof PoteauHaut ? p.below() : p; }
    /** Aussi pour les poteaux posés avant la 0.11, à leur chargement. */
    static void poser(ServerLevel l, BlockPos pied) { BlockPos h = pied.above(); if (poteau(l.getBlockState(pied)) && !(l.getBlockState(h).getBlock() instanceof PoteauHaut) && l.getBlockState(h).canBeReplaced() && !l.isOutsideBuildHeight(h)) l.setBlockAndUpdate(h, Registre.POTEAU_HAUT.get().defaultBlockState()); }

    @Override protected ItemInteractionResult useItemOn(ItemStack m, BlockState s, Level l, BlockPos p, Player j, InteractionHand h, BlockHitResult r) { BlockPos b = p.below(); return poteau(l.getBlockState(b)) ? l.getBlockState(b).useItemOn(m, l, j, h, r.withPosition(b)) : super.useItemOn(m, s, l, p, j, h, r); }
    @Override protected InteractionResult useWithoutItem(BlockState s, Level l, BlockPos p, Player j, BlockHitResult r) { BlockPos b = p.below(); return poteau(l.getBlockState(b)) ? l.getBlockState(b).useWithoutItem(l, j, r.withPosition(b)) : InteractionResult.PASS; }
    @Override public BlockState playerWillDestroy(Level l, BlockPos p, BlockState s, Player j) { if (!l.isClientSide && poteau(l.getBlockState(p.below()))) l.destroyBlock(p.below(), !j.hasInfiniteMaterials(), j); return super.playerWillDestroy(l, p, s, j); }
    @Override protected BlockState updateShape(BlockState s, Direction d, BlockState v, LevelAccessor l, BlockPos p, BlockPos q) { return d == Direction.DOWN && !poteau(v) ? Blocks.AIR.defaultBlockState() : s; }
    @Override public ItemStack getCloneItemStack(BlockState s, HitResult t, LevelReader l, BlockPos p, Player j) { return new ItemStack(Registre.ELEC.get(Courant.Genre.POTEAU).get()); }
}
