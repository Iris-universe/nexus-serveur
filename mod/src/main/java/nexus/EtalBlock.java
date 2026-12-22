package nexus;

import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.*;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.*;

public class EtalBlock extends Block implements EntityBlock {
    static final VoxelShape FORME = Shapes.or(Block.box(0, 0, 0, 16, 10, 16), Block.box(1, 10, 1, 15, 11, 15));
    public EtalBlock(Properties p) { super(p); }
    @Override public BlockEntity newBlockEntity(BlockPos p, BlockState s) { return new EtalBE(p, s); }
    @Override protected VoxelShape getShape(BlockState s, BlockGetter l, BlockPos p, CollisionContext c) { return FORME; }
    @Override public void setPlacedBy(Level l, BlockPos p, BlockState s, LivingEntity j, ItemStack i) {
        if (!l.isClientSide && j instanceof Player q && l.getBlockEntity(p) instanceof EtalBE b) { b.a = q.getUUID(); b.nomA = q.getGameProfile().getName(); b.change(); }
    }
    static boolean aLui(EtalBE b, Player j) { return b.a == null || b.a.equals(j.getUUID()); }
    /** Le propriétaire remplit son étal avec ce qu'il a en main. */
    @Override protected ItemInteractionResult useItemOn(ItemStack m, BlockState s, Level l, BlockPos p, Player j, InteractionHand h, BlockHitResult r) {
        if (m.isEmpty() || !(l.getBlockEntity(p) instanceof EtalBE b) || !aLui(b, j)) return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        if (b.stock > 0 && !ItemStack.isSameItemSameComponents(b.article, m)) return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        if (l.isClientSide) return ItemInteractionResult.SUCCESS;
        int n = Math.min(m.getCount(), EtalBE.STOCK_MAX - b.stock);
        if (n > 0) { b.article = m.copyWithCount(1); b.stock += n; m.shrink(n); b.change(); }
        return ItemInteractionResult.CONSUME;
    }
    @Override protected InteractionResult useWithoutItem(BlockState s, Level l, BlockPos p, Player j, BlockHitResult h) {
        if (!(l.getBlockEntity(p) instanceof EtalBE b)) return InteractionResult.PASS;
        if (l.isClientSide) return InteractionResult.SUCCESS;
        if (j.isShiftKeyDown() && aLui(b, j)) { reprendre(b, j); return InteractionResult.CONSUME; }
        Reseau.ouvrirEtal((ServerPlayer) j, b);
        return InteractionResult.CONSUME;
    }
    static void reprendre(EtalBE b, Player j) {
        if (b.stock <= 0) return;
        int n = Math.min(b.stock, b.article.getMaxStackSize()); ItemStack o = b.article.copyWithCount(n);
        b.stock -= n; if (b.stock == 0) b.article = ItemStack.EMPTY; b.change(); Registre.donner(j, o);
    }
    /** null = vendu. */
    static String acheter(ServerPlayer j, EtalBE b, int n, long prixVu) {
        if (n < 1 || n > 64 || b.stock < n || b.article.isEmpty()) return "Plus assez en stock";
        if (b.prix != prixVu) return "Le prix vient de changer";
        if (b.a == null || b.a.equals(j.getUUID())) return "C'est ton étal";
        if (!Banque.de(j.server).payer(j.getUUID(), b.a, Math.multiplyExact(b.prix, (long) n))) return "Pas assez de crédits";
        ItemStack o = b.article.copy();
        b.stock -= n; if (b.stock == 0) b.article = ItemStack.EMPTY; b.change();
        while (n > 0) { int k = Math.min(n, o.getMaxStackSize()); Registre.donner(j, o.copyWithCount(k)); n -= k; }
        return null;
    }
    /** Personne d'autre ne casse l'étal de quelqu'un. */
    @Override protected float getDestroyProgress(BlockState s, Player j, BlockGetter l, BlockPos p) {
        return l.getBlockEntity(p) instanceof EtalBE b && !aLui(b, j) && !j.hasPermissions(2) ? 0 : super.getDestroyProgress(s, j, l, p);
    }
    @Override protected List<ItemStack> getDrops(BlockState s, LootParams.Builder c) {
        List<ItemStack> l = new ArrayList<>(List.of(new ItemStack(this)));
        if (c.getOptionalParameter(LootContextParams.BLOCK_ENTITY) instanceof EtalBE b)
            for (int n = b.stock; n > 0; n -= b.article.getMaxStackSize()) l.add(b.article.copyWithCount(Math.min(n, b.article.getMaxStackSize())));
        return l;
    }
}
