package nexus;

import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.*;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.*;
import net.minecraft.world.item.context.UseOnContext;

/** La clé à tuyau : un clic sur un bras coupe ou remet cette connexion, et elle seule. Sur ce qu'on a monté (accroupi, sur un tuyau aussi) : en faire un plan d'ensemble. */
public class CleItem extends Item {
    public CleItem(Properties p) { super(p); }
    @Override public InteractionResult useOn(UseOnContext c) {
        var l = c.getLevel(); var p = c.getClickedPos();
        boolean tuyau = l.getBlockState(p).getBlock() instanceof TuyauBlock; if (!tuyau && !(l.getBlockEntity(p) instanceof CadreBE) || c.getPlayer() == null || !c.getPlayer().mayBuild()) return InteractionResult.PASS;
        if (l.isClientSide) return InteractionResult.SUCCESS;
        if (!tuyau || c.getPlayer().isShiftKeyDown()) { Ensembles.montrer((net.minecraft.server.level.ServerPlayer) c.getPlayer(), p); return InteractionResult.CONSUME; }
        if (!TuyauBlock.basculer(l, p, TuyauBlock.cote(p, c.getClickLocation(), c.getClickedFace()))) return InteractionResult.FAIL;
        l.playSound(null, p, SoundEvents.COPPER_GRATE_PLACE, SoundSource.BLOCKS, 1, 1.4f);
        return InteractionResult.CONSUME;
    }
    @Override public void appendHoverText(ItemStack s, TooltipContext c, List<Component> l, TooltipFlag f) { l.add(Component.literal("Clic sur un tuyau : coupe ou remet cette connexion.").withStyle(ChatFormatting.GRAY)); l.add(Component.literal("Clic sur ce que tu as monté : en faire un plan.").withStyle(ChatFormatting.GRAY)); }
}
