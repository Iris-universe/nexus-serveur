package nexus;

import java.util.*;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.*;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;

/** Monter et démonter une frame tenue dans les mains, pièce par pièce. Les mêmes accroches que dans le monde. */
public final class Atelier {
    /** La frame et ce qu'elle porte, comme si elle était posée au coin d'un bloc. */
    static List<Posee> ouvrir(ItemStack s) {
        if (!(s.getItem() instanceof BionItem b) || b.bion(s) == null || !b.bion(s).creux()) return List.of();
        return Paquet.ouvrir(new Pose(b.id(s), 0, 0, 0, Rot.de(Direction.NORTH)), Paquet.de(s));
    }
    /** Où cette pièce irait : la place libre la plus tournée vers nous ; sans prise, un coin libre au fond. null : elle n'y va pas. */
    public static Pose place(ItemStack frame, ItemStack piece, Direction cote) {
        List<Posee> l = ouvrir(frame); if (l.isEmpty() || !(piece.getItem() instanceof BionItem i)) return null; var b = i.bion(piece); if (b == null || !b.surGrille() || b.id().equals("cubion")) return null;
        Pose mieux = null; double dm = -9; int[] milieu = l.get(0).pose.bion().enMm();
        for (var p : Montage.places(l, b)) {
            Pose q = Montage.monter(b, p, Grille.tour(piece)); if (q == null || !tout(l, q, piece)) continue;
            double d = ((p.x() - milieu[0] / 2.0) * cote.getStepX() + (p.y() - milieu[1] / 2.0) * cote.getStepY() + (p.z() - milieu[2] / 2.0) * cote.getStepZ()) / 64; if (d > dm) { dm = d; mieux = q; }
        }
        if (mieux != null || !b.montage().prises().isEmpty()) return mieux; Pose cage = l.get(0).pose;
        if (b.plaque()) { for (int k = 0; k < 6; k++) { Direction d = k == 0 ? cote : Direction.values()[k - 1]; Pose q = Grille.plaque(b, cage, d, 0); if (tout(l, q, piece)) return q; } return null; }
        for (int n = 0; n < 512; n++) { Pose q = new Pose(b.id(), n & 7, n >> 6, n >> 3 & 7, Rot.de(Direction.NORTH)); if (cage.contient(q) && tout(l, q, piece)) return q; }
        return null;
    }
    private static boolean tout(List<Posee> l, Pose q, ItemStack piece) { if (l.size() >= 256) return false; for (Posee x : Paquet.ouvrir(q, Paquet.de(piece))) if (!Montage.libre(l, x.pose)) return false; return true; }
    static void geste(ServerPlayer j, Reseau.Mains g) {
        ItemStack f = j.getMainHandItem(); if (ouvrir(f).isEmpty() || j.isSpectator()) return;
        // une pile : on n'en monte qu'une, les autres retournent dans le sac
        if (f.getCount() > 1) { ItemStack reste = f.split(f.getCount() - 1); Registre.donner(j, reste); }
        List<Posee> l = new ArrayList<>(ouvrir(f)); ItemStack rendu = ItemStack.EMPTY;
        if (g.monter()) {
            if (g.quoi() < 0 || g.quoi() >= j.getInventory().items.size() || g.quoi() == j.getInventory().selected) return; ItemStack p = j.getInventory().items.get(g.quoi()); Pose q = place(f, p, Direction.from3DDataValue(Math.floorMod(g.cote(), 6))); if (q == null) return;
            ItemStack p2 = p.copy(); l.addAll(Paquet.ouvrir(q, Paquet.de(p))); p.consume(1, j); Pose n = Montage.fondre(l.get(0).pose, q);
            if (n != null) { var une = l.get(0).reglage; var deux = Paquet.de(p2).copyTag().getCompound("r"); l.removeIf(x -> x.pose.equals(q)); l.remove(0); int dx = -n.x(), dy = -n.y(), dz = -n.z(); l.replaceAll(x -> new Posee(x.pose.bouger(dx, dy, dz), x.reglage)); l.add(0, new Posee(n.bouger(dx, dy, dz), Montage.marier(une, deux))); }
        } else {
            if (g.quoi() < 0 || g.quoi() >= l.size()) return; Posee p = l.get(g.quoi());
            if (g.quoi() == 0) { var m = Montage.moitie(p.pose.id()); if (l.size() > 1 || m == null) return; l.set(0, new Posee(new Pose(m.id(), 0, 0, 0, Rot.de(Direction.NORTH)), Montage.separer(p.reglage, true))); rendu = Paquet.fermer(new Posee(l.get(0).pose, Montage.separer(p.reglage, false)), List.of()); }
            else { List<Posee> d = p.pose.cage() ? l.stream().filter(x -> x != p && p.pose.contient(x.pose)).toList() : List.of(); rendu = Paquet.fermer(p, d); l.remove(p); l.removeAll(d); }
        }
        ItemStack n = Paquet.fermer(l.get(0), l.subList(1, l.size())); j.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, n); if (!rendu.isEmpty()) Registre.donner(j, rendu);
        j.level().playSound(null, j.blockPosition(), g.monter() ? SoundEvents.COPPER_TRAPDOOR_CLOSE : SoundEvents.COPPER_TRAPDOOR_OPEN, SoundSource.PLAYERS, .6f, 1.9f);
    }
    private Atelier() {}
}
