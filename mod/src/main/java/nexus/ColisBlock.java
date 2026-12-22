package nexus;

import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.*;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.*;

/** Le colis : seul son destinataire l'ouvre. */
public class ColisBlock extends Block implements EntityBlock {
    static final VoxelShape FORME = Block.box(2, 0, 2, 14, 10, 14);
    public ColisBlock(Properties p) { super(p); }
    @Override public BlockEntity newBlockEntity(BlockPos p, BlockState s) { return new ColisBE(p, s); }
    @Override protected VoxelShape getShape(BlockState s, BlockGetter l, BlockPos p, CollisionContext c) { return FORME; }
    @Override protected InteractionResult useWithoutItem(BlockState s, Level l, BlockPos p, Player j, BlockHitResult h) {
        if (l.isClientSide) return InteractionResult.SUCCESS;
        if (!(l.getBlockEntity(p) instanceof ColisBE b)) return InteractionResult.PASS;
        if (b.a != null && !b.a.equals(j.getUUID())) { j.displayClientMessage(Component.literal("Ce colis n'est pas à toi"), true); return InteractionResult.CONSUME; }
        var c = new java.util.LinkedHashMap<>(b.contenu); b.contenu.clear(); l.removeBlock(p, false);
        c.forEach((id, n) -> { ItemStack o = CadreBE.objet(id); o.setCount(n); Registre.donner(j, o); });
        l.playSound(null, p, SoundEvents.BARREL_OPEN, SoundSource.BLOCKS, 1, 1.2f);
        return InteractionResult.CONSUME;
    }
}
