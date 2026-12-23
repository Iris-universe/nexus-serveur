package nexus;

import java.util.Arrays;
import net.minecraft.server.level.ServerPlayer;

/**
 * Le dessin d'une face en matrice LED : un octet par LED, ligne par ligne depuis le coin haut gauche vu de devant.
 * 8 x 8 en couleurs : rouge, vert, bleu sur 4 niveaux chacun (bits 5-4, 3-2, 1-0), comme le vrai programme. 16 x 16 : rouge, allumée ou pas.
 */
public final class Dessin {
    public static final int COULEURS = 8;
    private static final int[] NIVEAUX = {0, 120, 190, 255};
    private static final String[] COEUR = {"........", ".##..##.", "########", "########", ".######.", "..####..", "...##...", "........"};
    /** Tant que personne n'a dessiné : un cœur. */
    public static byte[] depart(int n) { byte[] d = new byte[n * n]; int k = n / 8; for (int i = 0; i < d.length; i++) if (COEUR[i / n / k].charAt(i % n / k) == '#') d[i] = 0x30; return d; }
    public static byte[] de(net.minecraft.nbt.CompoundTag reglage, int n) { byte[] d = reglage.getByteArray("dessin"); return d.length == n * n ? d : depart(n); }
    public static int couleur(int v) { return NIVEAUX[v >> 4 & 3] << 16 | NIVEAUX[v >> 2 & 3] << 8 | NIVEAUX[v & 3]; }
    /** Ce qui éclaire autour : plus il y a de LED allumées, plus c'est clair. */
    static int lumiere(Posee p) {
        int n = p.pose.bion().leds(); if (n == 0) return 0; int k = 0; for (byte b : de(p.reglage, n)) if (b != 0) k++;
        return k == 0 ? 0 : 3 + 6 * k / (n * n);
    }
    static boolean recevoir(ServerPlayer j, Reseau.Dessiner d) {
        var l = j.level(); if (!j.mayBuild() || !l.isLoaded(d.pos()) || !j.canInteractWithBlock(d.pos(), 2) || !l.mayInteract(j, d.pos()) || !(l.getBlockEntity(d.pos()) instanceof CadreBE b)) return false;
        Posee p = b.trouver(d.pose()); int n = p == null ? 0 : p.pose.bion().leds(); if (n == 0 || d.dessin().length != n * n) return false;
        byte[] v = d.dessin().clone(); for (int i = 0; i < v.length; i++) v[i] = (byte) (n == COULEURS ? v[i] & 63 : v[i] != 0 ? 0x30 : 0);
        boolean change = !Arrays.equals(v, de(p.reglage, n)); if (change || p.reglage.contains("auto")) { p.reglage.putByteArray("dessin", v); p.reglage.remove("auto"); }
        if (p.on != d.on()) b.basculerVers(p, d.on()); else if (change) b.rafraichir();
        return true;
    }
    private Dessin() {}
}
