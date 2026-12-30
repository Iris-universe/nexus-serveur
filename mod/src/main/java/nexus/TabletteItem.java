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

/** La tablette : une porte de 60 s, vers n'importe où. L'autre sorte est l'ancienne porte simple : un portail à déballer. */
public class TabletteItem extends Item {
    final String sorte;
    public TabletteItem(String sorte, Properties p) { super(p); this.sorte = sorte; }
    @Override public InteractionResultHolder<ItemStack> use(Level l, Player j, InteractionHand h) {
        if (sorte.equals(Acces.SIMPLE)) { if (j instanceof ServerPlayer s) { j.getItemInHand(h).consume(1, j); Registre.donner(s, new ItemStack(Registre.ANNEAU.get(), 12)); Registre.donner(s, new ItemStack(Registre.ELEC.get(Courant.Genre.PORTAIL).get())); } return InteractionResultHolder.sidedSuccess(j.getItemInHand(h), l.isClientSide); }
        if (h == InteractionHand.MAIN_HAND && j instanceof ServerPlayer s) montrer(s, sorte, "");
        return InteractionResultHolder.sidedSuccess(j.getItemInHand(h), l.isClientSide);
    }
    static void montrer(ServerPlayer j, String sorte, String mot) { PacketDistributor.sendToPlayer(j, new Reseau.Lieux(sorte, lieux(j, sorte), Acces.sortir(Acces.nom(j.level()), sorte) ? mot : "Rien ne s'allume ici : il faut la tablette")); }
    static List<Reseau.Lieu> lieux(ServerPlayer j, String sorte) {
        ServerLevel l = j.serverLevel(); List<Reseau.Lieu> r = new ArrayList<>();
        for (ServerLevel w : j.server.getAllLevels()) { if (Miroir.cache(Acces.nom(w))) continue; String d = Acces.nom(w); r.add(new Reseau.Lieu("", d, Univers.nomDe(d), Univers.nom().isEmpty() ? "Ici" : Univers.nom(), Acces.entre(Acces.nom(l), d, sorte), Poids.de(w))); }
        for (var v : Voisins.tous()) if (v.dims == null && v.cle != null) continue; else if (v.dims == null) r.add(new Reseau.Lieu(v.id, "", "éteint", v.nom, false, Poids.INCONNU)); else for (var d : v.dims) r.add(new Reseau.Lieu(v.id, d.id(), d.nom(), v.nom, Acces.sortir(Acces.nom(l), sorte) && d.entrer().contains(sorte), d.poids()));
        return r;
    }
    /** Le serveur revérifie : l'objet en main, l'adresse, l'accès. */
    static void ouvrir(ServerPlayer j, Reseau.Ouvrir o) {
        ItemStack s = j.getMainHandItem(); if (!(s.getItem() instanceof TabletteItem t) || !t.sorte.equals(Acces.TABLETTE) || !j.mayBuild() || j.getCooldowns().isOnCooldown(t)) return;
        ServerLevel l = j.serverLevel(); Adresse a = o.vers(); String non = Porte.refus(l, t.sorte, a); if (non != null) { montrer(j, t.sorte, non); return; } a = Porte.sure(l, a); if (a == null) { montrer(j, t.sorte, Porte.RIEN); return; }
        Vec3 d = Vec3.directionFromRotation(0, j.getYRot()), ou = j.position().add(d.scale(2.2)); BlockPos p = BlockPos.containing(ou.add(0, 1, 0)); if (!l.getBlockState(p).getCollisionShape(l, p).isEmpty()) ou = j.position().add(d.scale(.9));
        if (Porte.ouvrirPaire(l, Porte.debout(l, ou), j.getYRot() + 180, a) == null) return;
        j.getCooldowns().addCooldown(t, 40);
    }
    @Override public void appendHoverText(ItemStack s, TooltipContext c, List<Component> l, TooltipFlag f) { l.add(Component.literal(sorte.equals(Acces.TABLETTE) ? "Une porte de 60 s, vers n'importe où. La seule qui marche dans le Néant." : "Clic droit : 12 segments d'anneau et leur pupitre.").withStyle(net.minecraft.ChatFormatting.GRAY)); }
}
