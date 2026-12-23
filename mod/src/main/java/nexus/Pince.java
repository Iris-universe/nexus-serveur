package nexus;

import java.util.*;
import net.minecraft.core.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.*;
import net.neoforged.neoforge.items.*;

/**
 * Une face à bras : elle prend d'un côté et pose de l'autre, dans le sens de sa flèche. Tapis, coffre, caisse d'une ligne, machine d'un autre mod.
 * Elle ne prend que ce que l'autre côté accepte ; ce qu'elle tient est dans sa soute (Automate), jusqu'à ce que ce soit posé.
 */
public final class Pince {
    /** Du milieu de la face à ce qu'elle atteint : le milieu du cubion d'à côté, ou 64 mm dans le bloc voisin. */ public static final double PORTEE = .125;
    /** Un demi-tour du bras, en ticks. */ public static final int TOUR = 10;
    /** Objets pris d'un coup dans un coffre ; sur un tapis, la pile entière. */ private static final int PRISE = 16;
    /** Où elle prend (faux) ou pose (vrai), au ras de la face. */
    static Vec3 bout(BlockPos b, Pose p, boolean pose) { Vec3 d = Vec3.atLowerCornerOf(p.dir().getNormal()), s = Vec3.atLowerCornerOf(sens(p).getNormal()); return Convoi.milieu(b, p).add(d.scale(p.bion().enMm()[2] / 2048.0)).add(s.scale(pose ? PORTEE : -PORTEE)); }
    public static Direction sens(Pose p) { return Rot.tourner(p.rot(), Direction.UP); }
    static int avancer(ServerLevel l, CadreBE b, Posee p, long t) {
        if (Automate.arretee(p) || !Machines.sous(l, b.getBlockPos(), p.pose)) { Automate.montrer(b, p, Automate.ARRET); return -1; }
        Vec3 de = bout(b.getBlockPos(), p.pose, false), a = bout(b.getBlockPos(), p.pose, true); List<ItemStack> s = Automate.soute(p); long fini = p.reglage.getLong("t0") + TOUR; if (fini > t && fini <= t + TOUR) return (int) (fini - t);
        if (!s.isEmpty()) {
            ItemStack r = poser(l, a, s.get(0), p.pose.dir(), sens(p.pose), false); if (r.getCount() == s.get(0).getCount()) { Automate.montrer(b, p, Automate.PLEINE); return 5; }
            if (r.isEmpty()) { s.remove(0); if (s.isEmpty()) p.reglage.putLong("t0", t); } else s.set(0, r); Automate.garder(l, b, p, s); b.rafraichir(); return s.isEmpty() ? TOUR : 5;
        }
        List<String> f = Convoi.filtre(p); java.util.function.Predicate<ItemStack> bon = x -> (f.isEmpty() || f.contains(Convoi.cle(x))) && poser(l, a, x, p.pose.dir(), sens(p.pose), true).getCount() < x.getCount();
        Convoi c = Convoi.de(l); Voie.Bande d = c.pres(de, .05); ItemStack pris = ItemStack.EMPTY; boolean source = d != null;
        if (d != null) pris = c.prendre(l, d, de, .07, bon); else { IItemHandler h = donne(l, de.subtract(Vec3.atLowerCornerOf(p.pose.dir().getNormal()).scale(.03)), sens(p.pose)); if (h != null) { source = true; for (int i = 0; i < h.getSlots() && pris.isEmpty(); i++) { ItemStack x = h.extractItem(i, PRISE, true); if (!x.isEmpty() && bon.test(x)) pris = h.extractItem(i, PRISE, false); } } }
        if (pris.isEmpty()) { Automate.montrer(b, p, Automate.VIDE); return d != null ? 4 : source ? 10 : 40; }
        p.reglage.putLong("t0", t); Automate.garder(l, b, p, new ArrayList<>(List.of(pris))); p.reglage.putInt("fore", Automate.MINE); b.rafraichir(); return TOUR;
    }
    /** Ce qui n'a pas pu se poser à cet endroit. */
    private static ItemStack poser(ServerLevel l, Vec3 v, ItemStack s, Direction dessus, Direction sens, boolean essai) {
        Convoi c = Convoi.de(l); Voie.Bande d = c.pres(v, .05); if (d != null) return c.poser(l, d, v, s.copy(), essai) ? ItemStack.EMPTY : s;
        Vec3 q = v.subtract(Vec3.atLowerCornerOf(dessus.getNormal()).scale(.03)); BlockPos p = BlockPos.containing(q); if (!l.isLoaded(p)) return s; IItemHandler h = Convoi.recevoir(l, p, q, sens.getOpposite()); return h == null ? s : ItemHandlerHelper.insertItemStacked(h, s.copy(), essai);
    }
    /** Ce qui donne des objets à cet endroit : un coffre, une machine, la caisse d'une ligne. */
    private static IItemHandler donne(ServerLevel l, Vec3 q, Direction cote) { BlockPos p = BlockPos.containing(q); return l.isLoaded(p) ? Convoi.recevoir(l, p, q, cote) : null; }
    private Pince() {}
}
