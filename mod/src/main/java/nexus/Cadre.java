package nexus;

import java.util.*;
import net.minecraft.core.*;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.*;

/**
 * La forme d'un portail : un rectangle debout de blocs de cadre, coins posés ou non, comme celui du Nether. De 1 × 2 à 8 × 8 de passage.
 * @param coin la case vide du bas, du côté des petites coordonnées ; large : dans le plan est-ouest, sinon nord-sud ; w × h : le passage
 */
record Cadre(BlockPos coin, boolean large, int w, int h) {
    static final int MAX = 8, HAUT = 2;
    static boolean bloc(Level l, BlockPos p) { return l.isLoaded(p) && l.getBlockState(p).is(Registre.ANNEAU.get()); }
    /** a sur le côté, b en hauteur, depuis le coin. */
    BlockPos la(int a, int b) { return coin.offset(large ? a : 0, b, large ? 0 : a); }
    private int cote(BlockPos p) { return large ? p.getX() - coin.getX() : p.getZ() - coin.getZ(); }
    private boolean plan(BlockPos p) { return large ? p.getZ() == coin.getZ() : p.getX() == coin.getX(); }
    /** Un de ses blocs, coins compris. */
    boolean borde(BlockPos p) { int a = cote(p), b = p.getY() - coin.getY(); return plan(p) && a >= -1 && a <= w && b >= -1 && b <= h && (a < 0 || a == w || b < 0 || b == h); }
    boolean touche(BlockPos p) { int a = cote(p), b = p.getY() - coin.getY(); return plan(p) && a >= -1 && a <= w && b >= -1 && b <= h; }
    boolean dedans(BlockPos p) { return touche(p) && !borde(p); }
    /** Les blocs qu'il faut, de bas en haut : la jauge monte dans cet ordre. */
    List<BlockPos> bord() { List<BlockPos> l = new ArrayList<>(); for (int a = 0; a < w; a++) l.add(la(a, -1)); for (int b = 0; b < h; b++) { l.add(la(-1, b)); l.add(la(w, b)); } for (int a = 0; a < w; a++) l.add(la(a, h)); return l; }
    /** Les mêmes, avec les coins posés. */
    List<BlockPos> blocs(Level l) { List<BlockPos> r = new ArrayList<>(bord()); for (BlockPos p : coins()) if (bloc(l, p)) r.add(p.getY() < coin.getY() ? 0 : r.size(), p); return r; }
    List<BlockPos> coins() { return List.of(la(-1, -1), la(w, -1), la(-1, h), la(w, h)); }
    List<BlockPos> cases() { List<BlockPos> l = new ArrayList<>(); for (int b = 0; b < h; b++) for (int a = 0; a < w; a++) l.add(la(a, b)); return l; }
    boolean charge(Level l) { return l.isLoaded(la(-1, -1)) && l.isLoaded(la(w, h)); }
    boolean entier(Level l) { for (BlockPos p : bord()) if (!bloc(l, p)) return false; for (BlockPos p : cases()) if (bloc(l, p)) return false; return true; }
    /** Rien de dur dans le passage. */
    boolean degage(Level l) { for (BlockPos p : cases()) if (!l.getBlockState(p).getCollisionShape(l, p).isEmpty()) return false; return true; }
    /** Le bas du passage, au milieu. */
    Vec3 pied() { return new Vec3(coin.getX() + (large ? w / 2.0 : .5), coin.getY(), coin.getZ() + (large ? .5 : w / 2.0)); }
    float yaw() { return large ? 0 : 90; }
    /** Sa place dans le réseau : un nœud à lui, ni bloc ni bion. */
    Borne lieu() { return new Borne(coin.below().immutable(), large ? 0 : -1); }
    double loin(BlockPos p) { double m = 1e18; for (BlockPos q : bord()) m = Math.min(m, q.distSqr(p)); return Math.sqrt(m); }
    /** Le milieu d'un cadre de 3 × 3 est l'étalon : réserve et coût suivent la surface. */
    double part() { return w * h / 9.0; }

    /** Tous les cadres entiers dont ce bloc est un bord ou, retiré, l'intérieur. */
    static Set<Cadre> autour(Level l, BlockPos p) {
        Set<Cadre> s = new LinkedHashSet<>();
        for (boolean x : new boolean[]{true, false}) for (int a = -1; a <= 1; a++) for (int b = -1; b <= 1; b++) { Cadre c = dans(l, p.offset(x ? a : 0, b, x ? 0 : a), x); if (c != null) s.add(c); }
        return s;
    }
    private static Cadre dans(Level l, BlockPos c, boolean large) {
        if (bloc(l, c)) return null; Direction g = large ? Direction.WEST : Direction.NORTH; int a = mur(l, c, g), b = mur(l, c, Direction.DOWN); if (a < 0 || b < 0) return null;
        BlockPos coin = c.relative(g, a).below(b).immutable(); if (bloc(l, coin)) return null; int w = mur(l, coin, g.getOpposite()) + 1, h = mur(l, coin, Direction.UP) + 1;
        if (w < 1 || h < HAUT) return null; Cadre k = new Cadre(coin, large, w, h); return k.entier(l) ? k : null;
    }
    /** Le nombre de cases libres avant le cadre, de ce côté ; -1 : rien d'assez près. */
    private static int mur(Level l, BlockPos p, Direction d) { for (int i = 0; i < MAX; i++) if (bloc(l, p.relative(d, i + 1))) return i; return -1; }

    /** Pas de cadre entier ici : la phrase qui aide, et les places où il manque un bloc. */
    record Manque(String mot, List<BlockPos> places) {}
    static Manque manque(Level l, BlockPos p) {
        Manque m = null;
        for (boolean x : new boolean[]{true, false}) {
            Set<BlockPos> vus = new LinkedHashSet<>(List.of(p)); Deque<BlockPos> file = new ArrayDeque<>(vus);
            while (!file.isEmpty() && vus.size() < 80) { BlockPos q = file.poll(); for (int a = -1; a <= 1; a++) for (int b = -1; b <= 1; b++) { BlockPos r = q.offset(x ? a : 0, b, x ? 0 : a); if (bloc(l, r) && vus.add(r)) file.add(r); } }
            int a0 = 1 << 30, a1 = -a0, b0 = a0, b1 = -a0; for (BlockPos q : vus) { int a = x ? q.getX() : q.getZ(); a0 = Math.min(a0, a); a1 = Math.max(a1, a); b0 = Math.min(b0, q.getY()); b1 = Math.max(b1, q.getY()); }
            int w = a1 - a0 - 1, h = b1 - b0 - 1; if (w > MAX || h > MAX) { if (m == null) m = new Manque("Trop grand : " + MAX + " × " + MAX + " de passage au plus", List.of()); continue; } if (w < 1 || h < HAUT) continue;
            Cadre c = new Cadre(new BlockPos(x ? a0 + 1 : p.getX(), b0 + 1, x ? p.getZ() : a0 + 1), x, w, h); List<BlockPos> t = new ArrayList<>(); for (BlockPos q : c.bord()) if (!bloc(l, q)) t.add(q); if (m != null && !m.places.isEmpty() && m.places.size() <= t.size()) continue;
            m = t.isEmpty() ? new Manque("Enlève les blocs de cadre du milieu", List.of()) : new Manque("Il manque " + t.size() + (t.size() > 1 ? " blocs" : " bloc") + " au cadre", List.copyOf(t));
        }
        return m != null ? m : new Manque("Fais un rectangle debout, comme un portail du Nether : 1 × 2 de passage au moins", List.of());
    }

    CompoundTag ecrire() { CompoundTag t = new CompoundTag(); t.putLong("coin", coin.asLong()); t.putBoolean("large", large); t.putInt("w", w); t.putInt("h", h); return t; }
    static Cadre lire(CompoundTag t) { return !t.contains("coin") ? null : new Cadre(BlockPos.of(t.getLong("coin")), t.getBoolean("large"), Math.clamp(t.getInt("w"), 1, MAX), Math.clamp(t.getInt("h"), HAUT, MAX)); }
}
