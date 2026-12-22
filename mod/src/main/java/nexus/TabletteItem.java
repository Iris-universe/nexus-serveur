package nexus;

import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.*;
import net.minecraft.world.*;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.*;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.PacketDistributor;

/** La tablette (porte de 60 s, vers n'importe où) et la porte simple (elle reste là où on la pose). Même écran pour choisir où aller. */
public class TabletteItem extends Item {
    final String sorte;
    public TabletteItem(String sorte, Properties p) { super(p); this.sorte = sorte; }
    @Override public InteractionResultHolder<ItemStack> use(Level l, Player j, InteractionHand h) {
        if (h == InteractionHand.MAIN_HAND && j instanceof ServerPlayer s) montrer(s, sorte, "");
        return InteractionResultHolder.sidedSuccess(j.getItemInHand(h), l.isClientSide);
    }
    static void montrer(ServerPlayer j, String sorte, String mot) {
        ServerLevel l = j.serverLevel(); List<Reseau.Lieu> r = new ArrayList<>();
        for (ServerLevel w : j.server.getAllLevels()) { if (Miroir.cache(Acces.nom(w))) continue; String d = Acces.nom(w); r.add(new Reseau.Lieu("", d, Univers.nomDe(d), Univers.nom().isEmpty() ? "Ici" : Univers.nom(), Acces.entre(Acces.nom(l), d, sorte))); }
        for (var v : Voisins.tous()) if (v.dims == null) r.add(new Reseau.Lieu(v.id, "", "éteint", v.nom, false)); else for (var d : v.dims) r.add(new Reseau.Lieu(v.id, d.id(), d.nom(), v.nom, Acces.sortir(Acces.nom(l), sorte) && d.entrer().contains(sorte)));
        PacketDistributor.sendToPlayer(j, new Reseau.Lieux(sorte, r, Acces.sortir(Acces.nom(l), sorte) ? mot : "Rien ne s'allume ici : il faut la tablette"));
    }
    /** Le serveur revérifie : l'objet en main, l'adresse, l'accès. */
    static void ouvrir(ServerPlayer j, Reseau.Ouvrir o) {
        ItemStack s = j.getMainHandItem(); if (!(s.getItem() instanceof TabletteItem t) || !j.mayBuild() || j.getCooldowns().isOnCooldown(t)) return;
        ServerLevel l = j.serverLevel(); Adresse a = o.vers(); String non = Porte.refus(l, t.sorte, a); if (non != null) { montrer(j, t.sorte, non); return; }
        Vec3 d = Vec3.directionFromRotation(0, j.getYRot()), ou = j.position().add(d.scale(2.2)); BlockPos p = BlockPos.containing(ou.add(0, 1, 0)); if (!l.getBlockState(p).getCollisionShape(l, p).isEmpty()) ou = j.position().add(d.scale(.9));
        boolean tab = t.sorte.equals(Acces.TABLETTE); if (Porte.ouvrir(l, ou, j.getYRot() + 180, t.sorte, a) == null) return;
        j.getCooldowns().addCooldown(t, 40); if (!tab) s.consume(1, j);
        if (tab) { Adresse retour = Adresse.ici(l, j.position()); if (!a.ici()) Voisins.doubler(a, retour); else { ServerLevel w = j.server.getLevel(a.cle()); Porte.ouvrir(w, Porte.derriere(Porte.arrivee(w, a)), 0, t.sorte, retour); } }
    }
    @Override public void appendHoverText(ItemStack s, TooltipContext c, List<Component> l, TooltipFlag f) { l.add(Component.literal(sorte.equals(Acces.TABLETTE) ? "Une porte de 60 s, vers n'importe où. La seule qui marche dans le Néant." : "Une porte qui reste. Clic gauche pour la reprendre.").withStyle(net.minecraft.ChatFormatting.GRAY)); }
}
