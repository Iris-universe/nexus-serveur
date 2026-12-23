package nexus;

import java.util.*;
import net.minecraft.core.*;
import net.minecraft.nbt.*;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.phys.*;

/** Ce qui se passe dans une ligne de fabrication, sans jamais toucher au monde : ses postes, son stock, son heure. Voir Chaine. */
final class Ligne {
    static final int IMPRIMER = 0, GRAVER = 1, BRASER = 2, ASSEMBLER = 3, TESTER = 4, COQUE = 0, CIRCUIT = 1, ELEC = 2, PRODUIT = 3;
    /** Ce qui attend au plus devant un poste, par sorte ; d'avance pour combien d'exemplaires ; piles qui sortent, par caisse. */ static final int ATTENTE = 2, AVANCE = 32, PILES = 9;

    /** Ce qui avance d'un poste à l'autre. objets : ce que c'est vraiment ; id : ce qu'on dessine ; debut et fin : le trajet, à l'heure de la ligne. */
    static final class Charge {
        final int sorte, teinte; final String id; final List<ItemStack> objets; Vec3 de = Vec3.ZERO; long debut, fin; Charge(int s, int t, String id, List<ItemStack> o) { sorte = s; teinte = t; this.id = id; objets = o; }
        CompoundTag vue() { CompoundTag t = new CompoundTag(); t.putInt("s", sorte); t.putInt("c", teinte); t.putString("id", id); t.putLong("d", debut); t.putLong("f", fin); point(t, "p", de); return t; }
        CompoundTag ecrire(HolderLookup.Provider r) { CompoundTag t = vue(); t.put("o", objets(objets, r)); return t; }
        static Charge lire(CompoundTag t, HolderLookup.Provider r) { Charge c = new Charge(t.getInt("s"), t.getInt("c"), t.getString("id"), objets(t.getList("o", Tag.TAG_COMPOUND), r)); c.debut = t.getLong("d"); c.fin = t.getLong("f"); c.de = point(t, "p"); return c; }
    }
    static final class Poste {
        final int sorte, vitesse, watts; final Vec3 p; /** La machine et ce qui la porte : la pose de chacune, et son bloc. */ final List<CompoundTag> corps;
        /** Ce qu'il est en train de faire, et ce que ça a pris : arrêté, il le rend tel quel. */ Charge en; long debut, fin; final List<ItemStack> pris = new ArrayList<>(); int grammes, teinte, etain; final List<Charge> file = new ArrayList<>();
        Poste(int s, int v, int w, Vec3 p, List<CompoundTag> c) { sorte = s; vitesse = v; watts = w; this.p = p; corps = c; }
        boolean pareil(Poste o) { return sorte == o.sorte && vitesse == o.vitesse && watts == o.watts && p.equals(o.p) && corps.equals(o.corps); }
        int attend(int s) { int n = 0; for (Charge c : file) if (c.sorte == s) n++; return n; }
        Charge arrivee(int s, long t) { for (Charge c : file) if (c.sorte == s && c.fin <= t) return c; return null; }
    }
    static void point(CompoundTag t, String k, Vec3 v) { ListTag l = new ListTag(); for (double d : new double[]{v.x, v.y, v.z}) l.add(DoubleTag.valueOf(d)); t.put(k, l); }
    static Vec3 point(CompoundTag t, String k) { ListTag l = t.getList(k, Tag.TAG_DOUBLE); return new Vec3(l.getDouble(0), l.getDouble(1), l.getDouble(2)); }
    static ListTag objets(List<ItemStack> l, HolderLookup.Provider r) { ListTag t = new ListTag(); for (ItemStack s : l) if (!s.isEmpty()) t.add(s.save(r)); return t; }
    static List<ItemStack> objets(ListTag l, HolderLookup.Provider r) { List<ItemStack> o = new ArrayList<>(); for (Tag t : l) { ItemStack s = ItemStack.parseOptional(r, (CompoundTag) t); if (!s.isEmpty()) o.add(s); } return o; }

    final String cle; final BlockPos pos; final Pose pose; final List<Poste> postes = new ArrayList<>(); List<AABB> convoyeurs = List.of(); Tapis tapis = new Tapis(List.of()); final Set<BlockPos> caisses = new LinkedHashSet<>(); /** Là où sort un bion fini. */ Vec3 sort = Vec3.ZERO; int nCaisses, wattsFixes;
    CompoundTag modele = new CompoundTag(); Fabrication f; /** Pourquoi ce modèle ne se fait pas. */ String refus = "";
    final Map<String, List<ItemStack>> stock = new LinkedHashMap<>(); /** teinte → grammes. */ final Map<Integer, Integer> filament = new LinkedHashMap<>(); int etain; final List<ItemStack> sortie = new ArrayList<>(); /** Finis, encore en chemin vers la caisse : pour le dessin. */ final List<Charge> partis = new ArrayList<>();
    /** Son heure n'avance qu'avec du courant ; `vu` : jusqu'où elle est calculée. */ long base, depuis = -1, vu; /** Son prochain changement, à l'heure du monde. */ long prochain = Long.MAX_VALUE; long faits; int watts; String mot = "", manque = "";
    Ligne(BlockPos p, Pose q) { pos = p.immutable(); pose = q; cle = cle(p, q); }
    static String cle(BlockPos p, Pose q) { return p.asLong() + " " + q; }

    long heure(long t) { return depuis < 0 ? base : base + t - depuis; }
    int combien(int sorte) { int n = 0; for (Poste p : postes) if (p.sorte == sorte) n++; return n; }
    boolean a(int sorte) { return combien(sorte) > 0; }
    /** Ce poste a quelque chose à faire pour ce modèle. */
    boolean sert(int sorte) { return f != null && switch (sorte) { case IMPRIMER -> f.grammes > 0; case GRAVER -> !f.nu().isEmpty() && a(BRASER); case BRASER -> f.elec != null; default -> true; }; }
    private boolean fait(int sorte) { return sert(sorte) && a(sorte); }
    void comprendre(Map<String, Fabrication.Coque> coques) { f = null; refus = ""; if (!modele.isEmpty()) try { f = new Fabrication(modele, coques); } catch (IllegalStateException e) { refus = e.getMessage(); } }

    /** Pour un ensemble, une pièce est une pièce : la bobine reste une bobine, elle n'est pas dévidée. */
    String cle(ItemStack s) { return modele.contains("ensemble") ? Ensemble.cle(s) : Fabrication.cle(s); }

    // --- le stock --------------------------------------------------------------------------------------------------------------------------------
    int n(String k) { if (k.equals(Fabrication.FILAMENT)) return filament.values().stream().mapToInt(i -> i).max().orElse(0); if (k.equals(Fabrication.ETAIN)) return etain; int n = 0; for (ItemStack s : stock.getOrDefault(k, List.of())) n += s.getCount(); return n; }
    Map<String, Integer> besoin() { return f == null ? Map.of() : f.besoin(a(IMPRIMER), a(GRAVER), a(BRASER)); }
    /** Combien elle en prend encore. */
    int place(String k) {
        var m = besoin(); if (k.startsWith(Fabrication.FORME)) return f != null && k.equals(f.forme()) && m.containsKey("coque") ? Math.max(0, AVANCE - n(k)) : 0; int b = m.getOrDefault(k, 0); if (b == 0) return 0;
        if (k.equals(Fabrication.FILAMENT)) return filament.values().stream().mapToInt(i -> i).sum() < Math.max(1000, 4 * b) ? 1 : 0; return k.equals(Fabrication.ETAIN) ? etain < Math.max(600, AVANCE * b) ? 1 : 0 : Math.max(0, b * AVANCE - n(k));
    }
    /** Rend ce qui ne rentre pas. essai : rien ne change. */
    ItemStack mettre(ItemStack s, boolean essai) {
        String k = cle(s); int n = k == null ? 0 : Math.min(s.getCount(), place(k)); if (n == 0) return s; if (essai) return Numeros.sansCompter(() -> s.copyWithCount(s.getCount() - n)); ItemStack reste = s.copy(), pris = reste.split(n);
        if (k.equals(Fabrication.FILAMENT) || k.equals(Fabrication.ETAIN)) verser(pris, k); else ranger(stock.computeIfAbsent(k, x -> new ArrayList<>()), pris); return reste;
    }
    private void verser(ItemStack s, String k) { var r = Univers.role(s.getOrDefault(Registre.ID_PIECE.get(), "")); CompoundTag t = Paquet.de(s).copyTag().getCompound("r"); if (k.equals(Fabrication.ETAIN)) etain += s.getCount() * (t.contains("etain") ? Math.clamp(t.getInt("etain"), 0, r.etain()) : r.etain()); else { int c = Imprimante.teinte(t); filament.merge(c < 0 ? Imprimante.BLANC : c, s.getCount() * (t.contains("g") ? Math.clamp(t.getInt("g"), 0, r.bobine()) : r.bobine()), Integer::sum); } }
    private List<ItemStack> prendre(String k, int n) { List<ItemStack> r = new ArrayList<>(), l = stock.getOrDefault(k, List.of()); for (var i = l.iterator(); i.hasNext() && n > 0; ) { ItemStack s = i.next(); int q = Math.min(n, s.getCount()); r.add(s.split(q)); n -= q; if (s.isEmpty()) i.remove(); } if (l.isEmpty()) stock.remove(k); return r; }
    private boolean assez(Map<String, Integer> m) { for (var e : m.entrySet()) if (n(e.getKey()) < e.getValue() && !(e.getKey().equals("coque") && n(f.forme()) > 0)) return false; return true; }
    boolean pleine() { return sortie.size() >= PILES * Math.max(1, nCaisses); }
    static void ranger(List<ItemStack> l, ItemStack de) { ItemStack s = de.copy(); for (ItemStack o : l) if (ItemStack.isSameItemSameComponents(o, s)) { int k = Math.min(s.getCount(), o.getMaxStackSize() - o.getCount()); if (k > 0) { o.grow(k); s.shrink(k); } if (s.isEmpty()) return; } while (!s.isEmpty()) l.add(s.split(Math.min(s.getCount(), s.getMaxStackSize()))); }

    // --- rendre ------------------------------------------------------------------------------------------------------------------------------------
    /** Au stock si elle s'en sert, sinon dehors. */
    private void remettre(ItemStack s) { String k = cle(s); if (k != null && !k.startsWith("#") && besoin().containsKey(k)) ranger(stock.computeIfAbsent(k, x -> new ArrayList<>()), s); else ranger(sortie, s); }
    /** Ce poste s'en va, ou change de travail : ce qu'il avait pris revient entier. */
    void rendre(Poste p) {
        if (p.en != null) { if (p.grammes > 0) filament.merge(p.teinte, p.grammes, Integer::sum); etain += p.etain; p.pris.forEach(this::remettre); } for (Charge c : p.file) c.objets.forEach(this::remettre); p.en = null; p.pris.clear(); p.file.clear(); p.grammes = p.etain = 0;
    }
    /** Tout ce qu'elle contient passe à la sortie. */
    void vider() {
        for (Poste p : postes) rendre(p); stock.values().forEach(l -> l.forEach(s -> ranger(sortie, s))); stock.clear(); partis.clear(); String b = Univers.avec(r -> r.bobine() > 0), e = Univers.avec(r -> r.etain() > 0);
        if (b != null) { int max = Univers.role(b).bobine(); filament.forEach((c, g) -> { for (int n = g; n > 0; n -= max) { CompoundTag r = new CompoundTag(); r.putInt("teinte", c); r.putInt("g", Math.min(n, max)); ranger(sortie, avec(b, r)); } }); } if (e != null) { int max = Univers.role(e).etain(); for (int n = etain; n > 0; n -= max) { CompoundTag r = new CompoundTag(); if (n < max) r.putInt("etain", n); ranger(sortie, avec(e, r)); } } filament.clear(); etain = 0;
    }
    private static ItemStack avec(String id, CompoundTag r) { ItemStack s = CadreBE.objet(id); if (!r.isEmpty()) { CompoundTag t = new CompoundTag(); t.put("r", r); s.set(Registre.DONNEES.get(), CustomData.of(t)); } return s; }

    // --- avancer -------------------------------------------------------------------------------------------------------------------------------------
    int duree(Poste p) { return switch (p.sorte) { case IMPRIMER -> Imprimante.duree(p.vitesse, f.grammes); case GRAVER -> f.nu().isEmpty() ? 1 : Imprimante.duree(p.vitesse, Circuit.de(f.circuit)); case BRASER -> f.elec == null ? 1 : Math.min(1200, 20 + 8 * f.elec.points.size()); case ASSEMBLER -> 40 + 16 * Math.min(60, f.gestes()); default -> 60; }; }
    /** Bions par minute que ces postes-là peuvent suivre. */
    double debit(int sorte) { double d = 0; for (Poste p : postes) if (p.sorte == sorte) d += 1200.0 / duree(p); return d; }
    /** Le prochain changement après t ; MAX : plus rien ne bouge. */
    long suivant(long t) { long m = Long.MAX_VALUE; for (Poste p : postes) { if (p.en != null && p.fin > t) m = Math.min(m, p.fin); for (Charge c : p.file) if (c.fin > t) m = Math.min(m, c.fin); } return m; }
    /** Calcule jusqu'à cette heure, d'un changement au suivant. */
    void suivre(long T) { for (long n; f != null && (n = suivant(vu)) <= T; ) { vu = n; passe(); } if (T > vu) vu = T; passe(); partis.removeIf(c -> c.fin <= vu); }
    private void passe() { if (f == null) return; boolean c; do { c = false; for (Poste p : postes) c |= finir(p); for (Poste p : postes) if (p.en == null) c |= commencer(p); } while (c); }
    private boolean finir(Poste p) {
        if (p.en == null || p.fin > vu) return false; Charge c = p.en; c.de = p.p; c.debut = vu;
        if (p.sorte == TESTER) { if (pleine()) return false; c.objets.forEach(s -> ranger(sortie, s)); faits++; c.fin = vu + tapis.duree(p.p, sort); if (partis.size() < 8) partis.add(c); }
        else {
            // le poste d'après le moins servi, s'il a de la place
            int vers = p.sorte == IMPRIMER ? ASSEMBLER : p.sorte + 1; Poste d = null; for (Poste q : postes) if (q.sorte == vers && q.attend(c.sorte) < ATTENTE && (d == null || q.attend(c.sorte) < d.attend(c.sorte) || q.attend(c.sorte) == d.attend(c.sorte) && q.file.size() > d.file.size())) d = q; if (d == null) return false; c.fin = vu + tapis.duree(p.p, d.p); d.file.add(c);
        }
        p.en = null; p.pris.clear(); p.grammes = p.etain = 0; return true;
    }
    private void lancer(Poste p, Charge c) { p.en = c; p.debut = vu; p.fin = vu + duree(p); }
    private boolean commencer(Poste p) {
        if (!sert(p.sorte)) return false;
        switch (p.sorte) {
            case IMPRIMER -> { int t = f.teinte(filament); if (t < 0) return false; int g = filament.merge(t, -f.grammes, Integer::sum); if (g <= 0) filament.remove(t); p.grammes = f.grammes; p.teinte = t; lancer(p, new Charge(COQUE, t, f.idCoque(t), f.coque(t))); }
            case GRAVER -> { if (n(Fabrication.CUIVRE) < 1) return false; p.pris.addAll(prendre(Fabrication.CUIVRE, 1)); lancer(p, new Charge(CIRCUIT, -1, f.circuit, List.of(CadreBE.objet(f.circuit)))); }
            case BRASER -> {
                boolean taille = !f.nu().isEmpty() && a(GRAVER); Charge c = taille ? p.arrivee(CIRCUIT, vu) : null; if (taille && c == null || etain < f.elec.points.size()) return false; Map<String, Integer> m = f.composants(); if (!f.nu().isEmpty() && !taille) m.put(f.circuit, 1); if (!assez(m)) return false;
                m.forEach((k, n) -> p.pris.addAll(prendre(k, n))); if (c != null) { p.file.remove(c); p.pris.addAll(c.objets); } etain -= f.elec.points.size(); p.etain = f.elec.points.size(); lancer(p, new Charge(ELEC, -1, f.idElec(), List.of(f.elec.objet())));
            }
            case ASSEMBLER -> {
                Charge a = fait(IMPRIMER) ? p.arrivee(COQUE, vu) : null, b = fait(BRASER) ? p.arrivee(ELEC, vu) : null; if (fait(IMPRIMER) && a == null || fait(BRASER) && b == null) return false; Map<String, Integer> m = f.assembler(a != null, b != null); if (!assez(m)) return false;
                Map<String, List<ItemStack>> pris = new LinkedHashMap<>(); m.forEach((k, n) -> { boolean forme = k.equals("coque") && n(f.forme()) > 0; pris.put(forme ? f.forme() : k, prendre(forme ? f.forme() : k, forme ? 1 : n)); }); pris.values().forEach(l -> l.forEach(s -> p.pris.add(s.copy()))); for (Charge c : new Charge[]{a, b}) if (c != null) { p.file.remove(c); p.pris.addAll(c.objets); }
                ItemStack s = f.finir(a == null ? -1 : a.teinte, pris); lancer(p, new Charge(PRODUIT, -1, s.getItem() instanceof BionItem i ? i.id(s) : "", List.of(s)));
            }
            default -> { Charge c = p.arrivee(PRODUIT, vu); if (c == null) return false; p.file.remove(c); p.pris.addAll(c.objets); lancer(p, c); }
        }
        return true;
    }
    /** Le premier composant qui empêche d'en faire un de plus, ou "". */
    String manque() { for (var e : besoin().entrySet()) if (n(e.getKey()) < e.getValue() && !(e.getKey().equals("coque") && n(f.forme()) > 0)) return e.getKey(); return ""; }

    // --- ce que chaque jeu dessine ---------------------------------------------------------------------------------------------------------------------
    CompoundTag vue(long t, HolderLookup.Provider r) {
        CompoundTag v = new CompoundTag(); v.putLong("h", heure(t)); v.putLong("t", t); v.putBoolean("m", depuis >= 0); v.putBoolean("f", f != null); v.putInt("etat", f == null ? 0 : mot.isEmpty() ? 1 : mot.equals("Sortie pleine") ? 3 : depuis < 0 ? 4 : 2); if (!manque.isEmpty()) v.put("manque", Fabrication.icone(manque).saveOptional(r)); point(v, "sort", sort); if (f != null && f.garni()) v.put("fini", f.apercu().saveOptional(r));
        ListTag l = new ListTag(), c = new ListTag(), q = new ListTag(); for (AABB b : convoyeurs) { CompoundTag x = new CompoundTag(); point(x, "a", new Vec3(b.minX, b.minY, b.minZ)); point(x, "b", new Vec3(b.maxX, b.maxY, b.maxZ)); c.add(x); } v.put("tapis", c); for (Charge x : partis) q.add(x.vue()); v.put("partis", q);
        for (Poste p : postes) { CompoundTag x = new CompoundTag(); x.putInt("s", p.sorte); point(x, "p", p.p); ListTag k = new ListTag(), w = new ListTag(); k.addAll(p.corps); x.put("corps", k); for (Charge y : p.file) w.add(y.vue()); x.put("file", w); if (p.en != null) { x.put("en", p.en.vue()); x.putLong("d", p.debut); x.putLong("f", p.fin); if (p.sorte == GRAVER) x.putInt("v", p.vitesse); } l.add(x); } v.put("postes", l); return v;
    }

    // --- garder -------------------------------------------------------------------------------------------------------------------------------------------
    CompoundTag ecrire(HolderLookup.Provider r) {
        CompoundTag t = new CompoundTag(); t.putLong("pos", pos.asLong()); t.put("pose", new Posee(pose).ecrire()); t.put("modele", modele); t.putLong("base", base); t.putLong("depuis", depuis); t.putLong("vu", vu); t.putLong("prochain", prochain); t.putLong("faits", faits); t.putInt("etain", etain); t.putInt("w", watts); t.putInt("wf", wattsFixes); t.putInt("nc", nCaisses); point(t, "sort", sort); t.putLongArray("caisses", caisses.stream().mapToLong(BlockPos::asLong).toArray());
        ListTag s = new ListTag(), c = new ListTag(), p = new ListTag(); stock.values().forEach(l -> s.addAll(objets(l, r))); t.put("stock", s); t.put("sortie", objets(sortie, r)); t.putIntArray("filament", filament.entrySet().stream().flatMapToInt(e -> java.util.stream.IntStream.of(e.getKey(), e.getValue())).toArray());
        for (AABB b : convoyeurs) { CompoundTag x = new CompoundTag(); point(x, "a", new Vec3(b.minX, b.minY, b.minZ)); point(x, "b", new Vec3(b.maxX, b.maxY, b.maxZ)); c.add(x); } t.put("tapis", c);
        for (Poste q : postes) { CompoundTag x = new CompoundTag(); x.putInt("s", q.sorte); x.putInt("v", q.vitesse); x.putInt("w", q.watts); point(x, "p", q.p); ListTag k = new ListTag(), w = new ListTag(); k.addAll(q.corps); x.put("corps", k); for (Charge y : q.file) w.add(y.ecrire(r)); x.put("file", w); if (q.en != null) { x.put("en", q.en.ecrire(r)); x.put("pris", objets(q.pris, r)); x.putLong("d", q.debut); x.putLong("f", q.fin); x.putIntArray("g", new int[]{q.grammes, q.teinte, q.etain}); } p.add(x); } t.put("postes", p); return t;
    }
    private static List<AABB> boites(CompoundTag t) { List<AABB> l = new ArrayList<>(); for (Tag g : t.getList("tapis", Tag.TAG_COMPOUND)) l.add(new AABB(point((CompoundTag) g, "a"), point((CompoundTag) g, "b"))); return l; }
    /** null : sa régie n'existe plus dans le catalogue. */
    static Ligne lire(CompoundTag t, HolderLookup.Provider r) {
        Posee q = Posee.lire(t.getCompound("pose")); if (q == null) return null; Ligne x = new Ligne(BlockPos.of(t.getLong("pos")), q.pose); x.modele = t.getCompound("modele"); x.base = t.getLong("base"); x.depuis = t.getLong("depuis"); x.vu = t.getLong("vu"); x.prochain = t.getLong("prochain"); x.faits = t.getLong("faits"); x.etain = t.getInt("etain"); x.watts = t.getInt("w"); x.wattsFixes = t.getInt("wf"); x.nCaisses = t.getInt("nc"); x.sort = point(t, "sort"); for (long p : t.getLongArray("caisses")) x.caisses.add(BlockPos.of(p));
        for (ItemStack s : objets(t.getList("stock", Tag.TAG_COMPOUND), r)) { String k = x.cle(s); ranger(k == null ? x.sortie : x.stock.computeIfAbsent(k, y -> new ArrayList<>()), s); } x.sortie.addAll(objets(t.getList("sortie", Tag.TAG_COMPOUND), r)); int[] g = t.getIntArray("filament"); for (int i = 0; i + 1 < g.length; i += 2) x.filament.put(g[i], g[i + 1]); x.convoyeurs = boites(t); x.tapis = new Tapis(x.convoyeurs);
        for (Tag k : t.getList("postes", Tag.TAG_COMPOUND)) { CompoundTag y = (CompoundTag) k; List<CompoundTag> c = new ArrayList<>(); for (Tag z : y.getList("corps", Tag.TAG_COMPOUND)) c.add((CompoundTag) z); Poste p = new Poste(y.getInt("s"), y.getInt("v"), y.getInt("w"), point(y, "p"), c); for (Tag z : y.getList("file", Tag.TAG_COMPOUND)) p.file.add(Charge.lire((CompoundTag) z, r)); if (y.contains("en")) { p.en = Charge.lire(y.getCompound("en"), r); p.pris.addAll(objets(y.getList("pris", Tag.TAG_COMPOUND), r)); p.debut = y.getLong("d"); p.fin = y.getLong("f"); int[] v = y.getIntArray("g"); p.grammes = v[0]; p.teinte = v[1]; p.etain = v[2]; } x.postes.add(p); }
        return x;
    }
}
