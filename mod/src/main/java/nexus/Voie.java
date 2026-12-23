package nexus;

import java.util.*;
import net.minecraft.core.*;
import net.minecraft.nbt.*;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.*;

/**
 * Des tapis bout à bout : une seule file d'objets, un seul rendez-vous. Le même calcul sur le serveur et chez le joueur, qui n'apprend que les entrées et les sorties.
 * Chaque objet sait à quelle heure il arriverait au bout s'il était seul ; celui de devant le retient. L'heure s'arrête sans courant.
 */
public final class Voie {
    /** Ticks entre deux objets : 77 mm. */ public static final int PAS = 3;
    /** Un tapis : sa surface va de a à b, ses objets sont posés du côté `dessus`. */
    public record Bande(BlockPos pos, Pose pose, Vec3 a, Vec3 b, Direction sens, Direction dessus, /** Une trieuse : l'objet s'arrête en son milieu, puis part tout droit ou de côté. */ boolean tri) {
        static Bande de(BlockPos p, Pose q) {
            var r = Univers.role(q.id()); boolean fin = r != null && r.tapis() != null && (r.tapis().tri() || r.tapis().four() > 0); if (r == null || r.tapis() == null || q.bion() == null) return null; int[] t = q.bion().enMm(); Direction d = Rot.tourner(q.rot(), r.tapis().dessus()), s = Rot.tourner(q.rot(), r.tapis().sens()); Vec3 c = Convoi.milieu(p, q);
            Vec3 h = c.add(Vec3.atLowerCornerOf(d.getNormal()).scale(cote(q, d) / 2048.0)), l = Vec3.atLowerCornerOf(s.getNormal()).scale(cote(q, s) / 2048.0); return new Bande(p, q, h.subtract(l), fin ? h : h.add(l), s, d, fin);
        }
        /** Le bord de la trieuse de ce côté. */ Vec3 bord(Direction s) { return b.add(Vec3.atLowerCornerOf(s.getNormal()).scale(cote(pose, s) / 2048.0)); }
        /** À droite de son sens, ses objets en haut ; puis à gauche. */ Direction[] cotes() { Vec3 v = Vec3.atLowerCornerOf(sens.getNormal()).cross(Vec3.atLowerCornerOf(dessus.getNormal())); Direction d = Direction.getNearest(v); return new Direction[]{d, d.getOpposite()}; }
        private static int cote(Pose q, Direction d) { return q.mmMax(d.getAxis()) - q.mm(d.getAxis()); }
        public double longueur() { return a.distanceTo(b); }
        /** Où on est le long de ce tapis, de 0 à 1. */ double le(Vec3 p) { return Math.clamp(p.subtract(a).dot(Vec3.atLowerCornerOf(sens.getNormal())) / longueur(), 0, 1); }
        Vec3 a(double k) { return a.lerp(b, k); }
        public AABB boite() { return new AABB(Convoi.coin(pos, pose, false), Convoi.coin(pos, pose, true)); }
    }
    /** ecart : d'où il vient, à côté du milieu ; il glisse vers le milieu en quelques ticks. */
    public static final class Objet { ItemStack s; long n; final Vec3 ecart; final long venu; Objet(ItemStack s, long n, Vec3 e, long venu) { this.s = s; this.n = n; ecart = e; this.venu = venu; } public ItemStack objet() { return s; } }

    private static int suivant; public final int id = ++suivant; public final List<Bande> bandes; private final List<Vec3> points = new ArrayList<>(); private final List<Bande> porte = new ArrayList<>(); private final double[] cumul; private final double[] entree;
    /** Ticks d'un bout à l'autre. */ public final int longueur;
    final List<Objet> objets = new ArrayList<>(); long sorti = Long.MIN_VALUE / 2, base, depuis = -1, prochain; /** Là où elle verse ; null : pas un tapis. */ Voie suite; double vers; /** Le côté d'une trieuse, et ce qu'elle y envoie (Convoi.cle). */ Voie ecart; double versEcart; List<String> filtre = List.of(); /** Un four : l'heure où ce qui est dedans sera fondu ; 0 : rien ne cuit. */ long cuit;

    Voie(List<Bande> l) {
        bandes = List.copyOf(l); entree = new double[l.size()]; Vec3 ou = l.get(0).a; points.add(ou); porte.add(l.get(0)); double d = 0; List<Double> c = new ArrayList<>(List.of(0.0));
        for (int i = 0; i < l.size(); i++) { Bande b = l.get(i); Vec3 m = i == 0 ? b.a : b.a(b.le(ou)); if (m.distanceTo(ou) > 1e-3) { d += m.distanceTo(ou); c.add(d); points.add(m); porte.add(b); } entree[i] = d - m.distanceTo(b.a); d += m.distanceTo(b.b); c.add(d); points.add(b.b); porte.add(b); ou = b.b; }
        cumul = c.stream().mapToDouble(x -> x * Tapis.LENT).toArray(); longueur = Math.max(1, (int) Math.round(cumul[cumul.length - 1])); for (int i = 0; i < entree.length; i++) entree[i] *= Tapis.LENT;
    }
    /** Le point après p ticks de route, et le tapis qui le porte. */
    public Vec3 point(double p) { int i = morceau(p); double e = cumul[i] - cumul[i - 1]; return e <= 0 ? points.get(i) : points.get(i - 1).lerp(points.get(i), Math.clamp((p - cumul[i - 1]) / e, 0, 1)); }
    public Bande sur(double p) { return porte.get(morceau(p)); }
    private int morceau(double p) { int i = 1; while (i < cumul.length - 1 && cumul[i] < p) i++; return i; }
    /** Ticks de route jusqu'à cet endroit de ce tapis. */
    double place(Bande b, double k) { return Math.clamp(entree[bandes.indexOf(b)] + k * b.longueur() * Tapis.LENT, 0, longueur); }
    Vec3 bout() { return points.get(points.size() - 1); }
    Bande derniere() { return bandes.get(bandes.size() - 1); }

    public long heure(long t) { return depuis < 0 ? base : base + t - depuis; }
    public double heure(long t, float partiel) { return depuis < 0 ? base : base + Math.max(0, t - depuis) + partiel; }
    /** Quand le premier arrive au bout. */ long sortie() { return Math.max(objets.get(0).n, sorti + PAS); }
    /** Où ils sont tous à cette heure, le premier d'abord. */
    public double[] places(double h) { double[] p = new double[objets.size()]; double s = Math.max(h, sorti + PAS); for (int i = 0; i < p.length; i++) { s = Math.max(objets.get(i).n, i == 0 ? s : s + PAS); p[i] = Math.clamp(longueur - (s - h), 0, longueur); } return p; }
    public Vec3 ou(int i, double p, double h) { Objet o = objets.get(i); double k = 1 - (h - o.venu) / 5; Vec3 v = point(p); return k <= 0 ? v : v.add(o.ecart.scale(Math.min(1, k))); }
    public List<Objet> objets() { return objets; }

    // --- ce qui change : chaque geste se rejoue pareil chez le joueur --------------------------------------------------------------------------------
    boolean libre(double p, long h) { for (double q : places(h)) if (Math.abs(q - p) < PAS - .01) return false; return true; }
    Objet entrer(ItemStack s, double p, Vec3 d, long h) { return ranger(s, h + (long) Math.ceil(longueur - p), d.subtract(point(p)), h); }
    Objet ranger(ItemStack s, long n, Vec3 ecart, long venu) { Objet o = new Objet(s, n, ecart, venu); int i = objets.size(); while (i > 0 && objets.get(i - 1).n > n) i--; objets.add(i, o); return o; }
    void sortir(long h) { objets.remove(0); sorti = h; }
    /** On en prend un au milieu : ceux de derrière avancent d'où ils sont. */
    ItemStack prendre(int i, long h) { double[] p = places(h); for (int k = i + 1; k < p.length; k++) objets.get(k).n = h + (long) Math.ceil(longueur - p[k]); return objets.remove(i).s; }

    // --- garder et envoyer ----------------------------------------------------------------------------------------------------------------------------
    CompoundTag ecrire(HolderLookup.Provider r, boolean dessin) {
        CompoundTag t = new CompoundTag(); ListTag b = new ListTag(), o = new ListTag(); t.putLong("base", base); t.putLong("depuis", depuis); t.putLong("sorti", sorti); if (cuit > 0) t.putLong("cuit", cuit);
        for (Bande x : bandes) { CompoundTag c = new Posee(x.pose).ecrire(); c.putLong("bloc", x.pos.asLong()); if (dessin) { Ligne.point(c, "a", x.a); Ligne.point(c, "z", x.b); c.putByte("se", (byte) x.sens.get3DDataValue()); c.putByte("de", (byte) x.dessus.get3DDataValue()); c.putBoolean("tri", x.tri); } b.add(c); }
        for (Objet x : objets) { CompoundTag c = new CompoundTag(); c.put("s", x.s.save(r)); c.putLong("n", x.n); c.putLong("v", x.venu); Ligne.point(c, "e", x.ecart); o.add(c); } t.put("bandes", b); t.put("objets", o); if (!filtre.isEmpty()) { ListTag f = new ListTag(); for (String s : filtre) f.add(StringTag.valueOf(s)); t.put("filtre", f); } return t;
    }
    /** null : plus aucun de ses tapis n'existe ; `perdus` reçoit alors ses objets. */
    public static Voie lire(CompoundTag t, HolderLookup.Provider r, Map<BlockPos, List<ItemStack>> perdus) {
        List<Bande> l = new ArrayList<>(); BlockPos p = BlockPos.ZERO; boolean tout = true;
        for (Tag g : t.getList("bandes", Tag.TAG_COMPOUND)) { CompoundTag c = (CompoundTag) g; p = BlockPos.of(c.getLong("bloc")); Posee q = Posee.lire(c); Bande b = q == null ? null : c.contains("a") ? new Bande(p, q.pose, Ligne.point(c, "a"), Ligne.point(c, "z"), Direction.from3DDataValue(c.getByte("se")), Direction.from3DDataValue(c.getByte("de")), c.getBoolean("tri")) : Bande.de(p, q.pose); if (b != null) l.add(b); else tout = false; }
        List<Objet> o = new ArrayList<>(); for (Tag g : t.getList("objets", Tag.TAG_COMPOUND)) { CompoundTag c = (CompoundTag) g; ItemStack s = ItemStack.parseOptional(r, c.getCompound("s")); if (!s.isEmpty()) o.add(new Objet(s, c.getLong("n"), Ligne.point(c, "e"), c.getLong("v"))); }
        if (l.isEmpty() || !tout) { if (perdus != null) for (Objet x : o) perdus.computeIfAbsent(p, k -> new ArrayList<>()).add(x.s); return null; }
        Voie v = new Voie(l); v.objets.addAll(o); v.base = t.getLong("base"); v.depuis = t.getLong("depuis"); v.sorti = t.getLong("sorti"); v.cuit = t.getLong("cuit"); v.filtre = t.getList("filtre", Tag.TAG_STRING).stream().map(Tag::getAsString).toList(); return v;
    }
    /** Ce qui vient de se passer. quoi : 0 le premier est sorti, 1 un objet entre, 2 marche ou arrêt, 3 il reste n objets dans le premier, 4 on a pris le n-ième, 5 le premier est devenu s. */
    public record Geste(int quoi, long h, long n, ItemStack s, Vec3 e) {}
    public void rejouer(Geste g) { switch (g.quoi) { case 0 -> { if (!objets.isEmpty()) sortir(g.h); } case 1 -> ranger(g.s, g.n, g.e, g.h); case 2 -> { base = g.h; depuis = g.n; } case 3 -> { if (!objets.isEmpty()) objets.get(0).s.setCount((int) g.n); } case 5 -> { if (!objets.isEmpty()) objets.get(0).s = g.s; } default -> { if (g.n < objets.size()) prendre((int) g.n, g.h); } } }
}
