package nexus;

import com.mojang.serialization.*;
import io.netty.buffer.ByteBuf;
import java.nio.charset.StandardCharsets;
import java.util.*;
import net.minecraft.nbt.*;
import net.minecraft.network.codec.*;

/**
 * Le cachet d'un objet sorti de son univers : l'origine (o : sa clé, u : son nom), l'empreinte de ce que c'est (e), et le numéro de chaque exemplaire de la pile.
 * Les numéros viennent par lots : l'origine signe « ces numéros-là sont à ça » une fois pour tout le lot, chaque pile n'écrit que les siens (n).
 * Deux cachets de la même chose sont ÉGAUX quels que soient leurs numéros : les piles s'empilent partout, comme d'habitude. Ne se modifie pas.
 * Le jeu du joueur ne reçoit jamais les numéros : il n'en a pas besoin, et ne peut donc pas les recopier.
 */
public final class Cachet {
    /** r : les numéros signés ensemble ; f : ses sorts, son nom… au départ ; n : ceux qui sont dans cette pile. */
    record Lot(long[] r, String f, byte[] s, long[] n) {}
    static final Cachet NUL = new Cachet("", "", "", List.of(), null, 0); static final int LOTS = 256;
    /** Pas encore vérifié par l'origine · changé ailleurs (enchanté, renommé) · exemplaire en trop, revenu chez son origine : pas signé. */
    static final int ATTENTE = 1, CHANGE = 2, FAUX = 4;
    final String o, u, e; final List<Lot> lots; /** La signature d'avant les numéros (0.15 à 0.42) : elle dit d'où il vient, pas lequel c'est. */ final byte[] vieux; final int etat;
    private long[] n;
    Cachet(String o, String u, String e, List<Lot> lots, byte[] vieux, int etat) { this.o = o; this.u = u; this.e = e; this.lots = lots; this.vieux = vieux; this.etat = etat; }

    boolean numerote() { return vieux == null && etat < FAUX && !o.isEmpty(); }
    long[] n() { if (n == null) { long[] r = Plages.VIDE; for (Lot l : lots) r = Plages.plus(r, l.n); n = r; } return n; }
    /** Seulement ces numéros-là. */
    Cachet garder(long[] g) { if (Arrays.equals(g, n())) return this; List<Lot> l = new ArrayList<>(); long[] reste = g; for (Lot x : lots) { long[] c = Plages.commun(x.n, reste); if (c.length == 0) continue; reste = Plages.moins(reste, c); l.add(new Lot(x.r, x.f, x.s, c)); } return new Cachet(o, u, e, List.copyOf(l), vieux, etat); }
    Cachet sans(long[] g) { return garder(Plages.moins(n(), g)); }
    Cachet plus(Cachet b) {
        if (b == null || b.lots.isEmpty()) return this; List<Lot> l = new ArrayList<>(lots);
        for (Lot x : b.lots) { long[] v = Plages.moins(x.n, n()); if (v.length == 0) continue; int i = 0; while (i < l.size() && !Arrays.equals(l.get(i).s, x.s)) i++; if (i < l.size()) l.set(i, new Lot(x.r, x.f, x.s, Plages.plus(l.get(i).n, v))); else l.add(new Lot(x.r, x.f, x.s, v)); }
        return new Cachet(o, u, e, List.copyOf(l), vieux, etat | b.etat & ATTENTE);
    }
    Cachet etat(int x) { return x == etat ? this : new Cachet(o, u, e, lots, vieux, x); }
    /** Le même, dit autrement : mêmes numéros et même état ? */
    boolean pareil(Cachet b) { return equals(b) && etat == b.etat && Arrays.equals(n(), b.n()); }
    @Override public boolean equals(Object x) { return x instanceof Cachet c && o.equals(c.o) && e.equals(c.e) && u.equals(c.u) && (vieux == null) == (c.vieux == null) && (etat & FAUX) == (c.etat & FAUX); }
    @Override public int hashCode() { return o.hashCode() * 31 + e.hashCode(); }
    @Override public String toString() { return "Cachet[" + u + " " + Plages.texte(n()) + "]"; }

    // --- écrire, lire ---------------------------------------------------------------------------------------------------
    /** Un cachet illisible devient un cachet nul, jamais une erreur : l'objet, lui, se lit toujours. */
    static Cachet lire(CompoundTag t) {
        List<Lot> l = new ArrayList<>(); for (Tag x : t.getList("l", Tag.TAG_COMPOUND)) { CompoundTag c = (CompoundTag) x; long[] r = c.getLongArray("r"), n = c.contains("n") ? c.getLongArray("n") : r; byte[] s = c.getByteArray("s"); if (l.size() < LOTS && s.length == 64 && Plages.bonnes(r) && Plages.bonnes(n) && Plages.moins(n, r).length == 0 && c.getString("f").length() <= 16) l.add(new Lot(r, c.getString("f"), s, n)); }
        byte[] v = null; if (t.contains("s", Tag.TAG_STRING)) try { v = HexFormat.of().parseHex(t.getString("s")); } catch (IllegalArgumentException e) { return NUL; }
        return t.getString("o").length() > 64 || t.getString("u").length() > 40 || t.getString("e").length() > 32 ? NUL : new Cachet(t.getString("o"), t.getString("u"), t.getString("e"), List.copyOf(l), v, t.getInt("x"));
    }
    CompoundTag ecrire() {
        CompoundTag t = tete(); ListTag l = new ListTag(); for (Lot x : lots) { CompoundTag c = new CompoundTag(); c.putLongArray("r", x.r); if (!Arrays.equals(x.r, x.n)) c.putLongArray("n", x.n); if (!x.f.isEmpty()) c.putString("f", x.f); c.putByteArray("s", x.s); l.add(c); } if (!l.isEmpty()) t.put("l", l); if (vieux != null) t.putString("s", HexFormat.of().formatHex(vieux)); return t;
    }
    private CompoundTag tete() { CompoundTag t = new CompoundTag(); t.putString("o", o); t.putString("u", u); t.putString("e", e); if (etat != 0) t.putInt("x", etat); return t; }
    static final Codec<Cachet> CODEC = CompoundTag.CODEC.xmap(Cachet::lire, Cachet::ecrire);
    static final StreamCodec<ByteBuf, Cachet> RESEAU = ByteBufCodecs.TRUSTED_COMPOUND_TAG.map(Cachet::lire, k -> { CompoundTag t = k.tete(); if (k.vieux != null) t.putString("s", ""); return t; });
    /** Ce que l'origine signe. */
    static byte[] dit(String u, String e, String f, long[] r) { return ("nexus/objet/2\n" + u + "\n" + e + "\n" + f + "\n" + Plages.texte(r)).getBytes(StandardCharsets.UTF_8); }
}
