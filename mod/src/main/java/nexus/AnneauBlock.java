package nexus;

import java.util.List;
import net.minecraft.core.*;
import net.minecraft.server.level.*;
import net.minecraft.world.*;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.*;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.phys.*;
import net.minecraft.world.phys.shapes.*;

/**
 * Le cadre d'un portail : un bloc plein, et le seul. En rectangle debout il devient un portail (Cadre, Portail) ; sa lumière montre la charge.
 * C'est aussi un bloc de pièces comme les autres (CadreBE) : il porte un bion secteur à sa taille, avec un connecteur au milieu de chaque face.
 * Il s'appelait « segment d'anneau » : son nom dans le jeu n'a pas changé, donc les anciens sont devenus ces blocs-ci.
 */
public class AnneauBlock extends CadreBlock {
    public AnneauBlock(Properties p) { super(p); }
    @Override protected VoxelShape getShape(BlockState s, BlockGetter l, BlockPos p, CollisionContext c) { return Shapes.block(); }
    @Override protected VoxelShape getCollisionShape(BlockState s, BlockGetter l, BlockPos p, CollisionContext c) { return Shapes.block(); }
    @Override protected VoxelShape getOcclusionShape(BlockState s, BlockGetter l, BlockPos p) { return Shapes.block(); }
    @Override protected boolean propagatesSkylightDown(BlockState s, BlockGetter l, BlockPos p) { return false; }
    @Override public int getLightEmission(BlockState s, BlockGetter l, BlockPos p) { return s.getValue(LUMIERE) * 2 / 3; }
    @Override protected boolean isSignalSource(BlockState s) { return false; }
    @Override protected int getSignal(BlockState s, BlockGetter l, BlockPos p, Direction d) { return 0; }
    /** La redstone : le signal monte, il ouvre vers la dernière destination ; il descend, il ferme. */
    @Override protected void neighborChanged(BlockState s, Level l, BlockPos p, Block de, BlockPos ou, boolean m) { if (l instanceof ServerLevel w && !(de instanceof CadreBlock)) Portail.redstone(w, p); }
    /** Tant que le cadre n'est pas fermé, un bloc se pose dessus comme sur de la pierre : pour le monter, il faut de quoi se percher et caler les coins. */
    @Override protected ItemInteractionResult useItemOn(ItemStack m, BlockState s, Level l, BlockPos p, Player j, InteractionHand h, BlockHitResult r) {
        if (m.getItem() instanceof CableItem) { if (l instanceof ServerLevel w && l.getBlockEntity(p) instanceof CadreBE b) CableItem.tirer(w, (ServerPlayer) j, m, new Borne(p.immutable(), b.borneVers(Vec3.ZERO))); return ItemInteractionResult.sidedSuccess(l.isClientSide); }
        return m.getItem() instanceof BionItem || m.getItem() instanceof EnsembleItem || m.getItem() instanceof CleItem || m.is(asItem()) || m.getItem() instanceof BlockItem && Cadre.autour(l, p).isEmpty() ? ItemInteractionResult.SKIP_DEFAULT_BLOCK_INTERACTION : ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
    }
    @Override protected InteractionResult useWithoutItem(BlockState s, Level l, BlockPos p, Player j, BlockHitResult h) { if (j instanceof ServerPlayer sj) Portail.montrer(sj, p, ""); return InteractionResult.sidedSuccess(l.isClientSide); }
    @Override protected void onPlace(BlockState s, Level l, BlockPos p, BlockState a, boolean m) { super.onPlace(s, l, p, a, m); if (!s.is(a.getBlock()) && l instanceof ServerLevel w) Portail.change(w, p); }
    @Override protected void onRemove(BlockState s, Level l, BlockPos p, BlockState n, boolean m) { super.onRemove(s, l, p, n, m); if (!s.is(n.getBlock()) && l instanceof ServerLevel w) Portail.change(w, p); }
    @Override protected List<ItemStack> getDrops(BlockState s, LootParams.Builder c) { return List.of(new ItemStack(this)); }
    @Override public ItemStack getCloneItemStack(BlockState s, HitResult t, LevelReader l, BlockPos p, Player j) { return new ItemStack(this); }
}
