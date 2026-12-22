package nexus;

import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.core.*;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.*;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.*;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.*;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.gameevent.GameEvent;

/** Un bion en main : il se pose sur la grille, dans une cage, sur un tuyau ou en bloc selon ce qu'il est. */
public class BionItem extends Item {
    public final String id;
    public BionItem(String id, Properties p) { super(p); this.id = id; }
    public Catalogue.Bion bion() { return Catalogue.BIONS.get(id); }

    @Override public InteractionResult useOn(UseOnContext c) {
        Player j = c.getPlayer(); Level l = c.getLevel();
        if (j == null || !j.mayBuild()) return InteractionResult.FAIL;
        // sur la grille : le joueur envoie ce qu'il a vu (Reseau.Poser), le serveur n'a rien à deviner ici
        if (bion().surGrille()) return l.isClientSide && c.getHand() == InteractionHand.MAIN_HAND ? nexus.client.NexusClient.poser() : InteractionResult.PASS;
        BlockPos p = c.getClickedPos();
        if (!l.getBlockState(p).is(Registre.TUYAU.get())) return InteractionResult.FAIL;
        if (!l.isClientSide) { CubionTuyau e = new CubionTuyau(Registre.CUBION_TUYAU.get(), l); e.poserSur(p); l.addFreshEntity(e); }
        l.playSound(j, p, SoundEvents.COPPER_PLACE, SoundSource.BLOCKS, 0.8f, 1.3f);
        c.getItemInHand().consume(1, j);
        return InteractionResult.sidedSuccess(l.isClientSide);
    }
    /** Côté serveur : tout est revérifié, puis posé d'un coup. */
    static boolean poser(ServerPlayer j, BlockPos pos, Pose p) {
        Level l = j.level(); ItemStack m = j.getMainHandItem();
        if (!(m.getItem() instanceof BionItem b) || !b.id.equals(p.id()) || !j.mayBuild() || !j.canInteractWithBlock(pos, 1) || !Grille.possible(l, pos, p, j, m)) return false;
        if (!(l.getBlockEntity(pos) instanceof CadreBE) && !l.setBlock(pos, Registre.CADRE.get().defaultBlockState(), 11)) return false;
        if (!(l.getBlockEntity(pos) instanceof CadreBE c) || !c.ajouter(p, Paquet.de(m))) return false;
        l.playSound(null, pos, SoundEvents.COPPER_PLACE, SoundSource.BLOCKS, 0.8f, 1.3f);
        l.gameEvent(j, GameEvent.BLOCK_PLACE, pos);
        m.consume(1, j);
        return true;
    }
    @Override public Component getName(ItemStack s) { return Component.literal(bion().nom()); }
    @Override public void appendHoverText(ItemStack s, TooltipContext c, List<Component> l, TooltipFlag f) { infos(bion(), l); int n = Paquet.contenu(Paquet.de(s)).size(); if (n > 0) l.add(Component.literal(n + (n > 1 ? " pièces dedans" : " pièce dedans")).withStyle(ChatFormatting.GRAY)); }
    static void infos(Catalogue.Bion b, List<Component> l) {
        l.add(Component.literal("● " + b.etatEnClair()).withColor(b.couleur()).append(Component.literal(" · " + b.mm() + " mm").withStyle(ChatFormatting.DARK_GRAY)));
        l.add(Component.literal(b.effet()).withStyle(ChatFormatting.GRAY));
    }
}
