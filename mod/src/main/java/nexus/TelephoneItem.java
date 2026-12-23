package nexus;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.*;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.*;
import net.minecraft.world.level.Level;

/** Le téléphone. Tout se passe dans le jeu du joueur : le serveur ne voit ni la page, ni le compte. */
public class TelephoneItem extends Item {
    public TelephoneItem(Properties p) { super(p); }
    @Override public InteractionResultHolder<ItemStack> use(Level l, Player j, InteractionHand h) { if (l.isClientSide) nexus.client.Telephone.ouvrir(); return InteractionResultHolder.sidedSuccess(j.getItemInHand(h), l.isClientSide); }
    @Override public void appendHoverText(ItemStack s, TooltipContext c, java.util.List<Component> l, TooltipFlag f) { l.add(Component.literal("Ton compte reste sur ta machine.").withStyle(ChatFormatting.GRAY)); }
}
