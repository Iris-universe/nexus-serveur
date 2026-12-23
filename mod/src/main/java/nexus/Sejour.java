package nexus;

import java.util.*;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.*;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.saveddata.SavedData;

/**
 * Les exemplaires venus d'ailleurs qui sont dans cet univers : pour chaque numéro, qui l'a. Se sauve avec le monde, donc revient en arrière avec lui après une panne.
 * Chaque univers refuse deux fois le même : le numéro qui arrive alors qu'il est déjà ici est en trop. Et il dit à l'origine lesquels il a (Sortis) ; elle répond ceux qui sont ailleurs.
 * Un exemplaire en trop reste là où il est, seul son cachet s'en va. L'origine ne répond pas : « pas encore vérifié », et on redemande.
 * Dans le sac d'un même joueur, c'est le compte du sac (Sac) qui dit combien il en a ; les numéros ne tranchent qu'entre deux porteurs.
 */
final class Sejour extends SavedData {
    private static final org.slf4j.Logger JOURNAL = com.mojang.logging.LogUtils.getLogger();
    private static final int DIRE = 0, SUR = 1, FAUX = 2, PARTI = 3, MAX = 100_000;
    /** Il joue ici · il arrive avec un sac d'ailleurs, ou l'objet sort d'une porte · un autre univers vient de corriger son sac. */
    static final int ICI = 0, ARRIVE = 1, CORRIGE = 2;
    /** p : le joueur qui l'a (null : dans le monde) ; de : l'univers qui l'a donné, par : le joueur qui l'a apporté. */
    private record Etat(UUID p, String de, UUID par, int st) { Etat st(int x) { return new Etat(p, de, par, x); } }
    private final Map<String, Plages.Carte<Etat>> cartes = new HashMap<>();
    /** À dire à l'origine : rendus (un autre univers les a), clos (ils ont servi). */
    private final Map<String, long[]> rendus = new HashMap<>(), clos = new HashMap<>();
    /** Sortis d'une pile sans qu'aucune autre ne les prenne : repris par celle à qui il en manque. */
    private final LinkedHashMap<Cachet, Cachet> perdus = new LinkedHashMap<>();
    /** Ce que chaque joueur avait la dernière fois. */
    private static final Map<UUID, Map<String, long[]>> AVANT = new HashMap<>(); private static final Map<String, int[]> QUAND = new HashMap<>(); private static final Set<String> EN_COURS = new HashSet<>();
    /** Piles dont les numéros ne tombaient pas juste, depuis le démarrage : {vues, reprises, cachet perdu}. */
    static final int[] ECARTS = new int[3];

    static Sejour de(MinecraftServer s) { return s.overworld().getDataStorage().computeIfAbsent(new Factory<>(Sejour::new, Sejour::lire), "nexus_sejour"); }
    static void vider() { AVANT.clear(); QUAND.clear(); EN_COURS.clear(); Arrays.fill(ECARTS, 0); }
    private Plages.Carte<Etat> carte(String o) { return cartes.computeIfAbsent(o, k -> new Plages.Carte<>()); }

    // --- trier des piles ------------------------------------------------------------------------------------------------
    /** Met chaque pile d'accord avec ses numéros (chez soi, c'est le registre qui tranche, pas ce qui attend déjà ici). Rend vrai si quelque chose a changé ; ce qui n'a plus de cachet et ne tient plus dans sa pile va dans `don`. `pris` : les numéros que `u` a. */
    private boolean trier(MinecraftServer sv, List<ItemStack> piles, UUID u, String de, int mode, List<ItemStack> don, Map<String, long[]> pris) {
        String moi = Origine.publique(); boolean change = false;
        for (ItemStack s : piles) {
            Cachet k = Numeros.de(s); if (k == null || k.etat >= Cachet.FAUX) continue; if (!k.numerote()) { if (k.vieux == null || k.o.equals(moi)) { s.remove(Numeros.type()); change = true; } continue; }
            int n = s.getCount(); long[] v = k.n(), bons = Plages.VIDE; boolean trop = false; if (Plages.n(v) != n) ECARTS[0]++;
            for (var b : carte(k.o).dans(v)) { Etat e = b.v(); if (e == null || k.o.equals(moi) || e.st != FAUX && (e.st == PARTI ? mode != ICI : e.p == null ? mode != ARRIVE : e.p.equals(u) || !tient(sv, e.p, k.o, b.plage()))) bons = Plages.plus(bons, b.plage()); else trop = true; }
            long[] p = pris.getOrDefault(k.o, Plages.VIDE), libre = Plages.moins(bons, p); long[] g = Plages.premiers(libre, n); Cachet neuf = k.garder(g);
            if (Plages.n(g) < n && mode != ARRIVE && !trop) { Cachet x = perdus.get(k); if (x != null) { long[] r = Plages.VIDE; for (var b : carte(k.o).dans(Plages.moins(x.n(), Plages.plus(p, g)))) if (b.v() != null && b.v().st < FAUX && (b.v().p == null || b.v().p.equals(u))) r = Plages.plus(r, b.plage()); r = Plages.premiers(r, n - Plages.n(g)); if (r.length > 0) { ECARTS[1]++; neuf = neuf.plus(x.garder(r)); g = Plages.plus(g, r); perdu(k, r); } } }
            pris.put(k.o, Plages.plus(p, g)); long faux = n - Plages.n(g); if (faux > 0) ECARTS[2]++; Cachet trace = null;
            if (k.o.equals(moi)) { // il est rentré : un objet comme les autres, sauf ceux dont l'original est ailleurs
                String d = de.isEmpty() ? moi : de; for (var b : carte(moi).dans(g)) if (b.v() != null && mode == ICI) d = b.v().de; var r = Sortis.rentrer(g, u, d, Origine.genre(s, k, sv)); trace = new Cachet(k.o, k.u, k.e, List.of(), null, Cachet.FAUX);
                if (r.attente().length == 0) { pris.put(k.o, p); carte(k.o).oter(g); neuf = null; g = Plages.moins(g, r.trop()); faux = n - Plages.n(g); if (faux == n) { s.set(Numeros.type(), trace); change = true; continue; } }
            }
            if (neuf != null) { int f = 0; for (var b : carte(k.o).dans(g)) if (b.v() == null || b.v().st != SUR || mode == ARRIVE) f = Cachet.ATTENTE; if (Origine.change(s, neuf, sv)) f |= Cachet.CHANGE; neuf = neuf.etat(f); if (!neuf.pareil(k)) change |= neuf.etat != k.etat; }
            if (faux == n) { s.remove(Numeros.type()); change = true; continue; }
            if (faux > 0) { ItemStack r = Numeros.sansCompter(s::copy); Numeros.compter(r, (int) faux); if (trace == null) r.remove(Numeros.type()); else r.set(Numeros.type(), trace); don.add(r); Numeros.compter(s, n - (int) faux); change = true; }
            if (neuf == null) { s.remove(Numeros.type()); change = true; } else if (neuf != k) s.set(Numeros.type(), neuf);
        }
        // qui les a maintenant
        for (var x : pris.entrySet()) { var c = carte(x.getKey()); for (var b : c.dans(x.getValue())) { Etat e = b.v(); if (e == null || mode == ARRIVE || e.st == PARTI) c.mettre(b.plage(), new Etat(u, de.isEmpty() ? moi : de, u, DIRE)); else if (!Objects.equals(u, e.p)) c.mettre(b.plage(), new Etat(u, e.de, e.par, DIRE)); else continue; setDirty(); bientot(x.getKey()); } }
        return change;
    }
    private static boolean trierTout(Sejour x, MinecraftServer sv, List<ItemStack> racines, UUID u, String de, int mode, List<ItemStack> don, Map<String, long[]> pris) {
        List<ItemStack> l = new ArrayList<>(); List<Runnable> f = new ArrayList<>(); for (ItemStack s : racines) { l.add(s); if (Numeros.marque(s)) dedans(s, l, f, pris); } boolean c = x.trier(sv, l, u, de, mode, don, pris); Collections.reverse(f); f.forEach(Runnable::run); return c;
    }
    private static void dedans(ItemStack s, List<ItemStack> l, List<Runnable> f, Map<String, long[]> pris) { for (ItemStack y : Numeros.ouvrir(s, f)) { l.add(y); if (Numeros.marque(y)) dedans(y, l, f, pris); } cubion(s, pris); }
    /** Rangés dans un cubion : on ne les trie pas, mais ils sont là. */
    private static void cubion(ItemStack s, Map<String, long[]> pris) { var d = s.get(Registre.DONNEES.get()); if (d != null && Numeros.contient(d.getUnsafe())) Numeros.partout(d.copyTag(), (c, k) -> { if (k.numerote()) pris.merge(k.o, k.n(), Plages::plus); return k; }); }
    /** Ce joueur l'a-t-il vraiment sur lui, en ce moment ? */
    private static boolean tient(MinecraftServer s, UUID u, String o, long[] r) {
        ServerPlayer j = s.getPlayerList().getPlayer(u); if (j == null || Passager.parti(j)) return false; Map<String, long[]> m = new HashMap<>(); for (ItemStack x : Passager.piles(j)) porte(x, m); return Plages.commun(r, m.getOrDefault(o, Plages.VIDE)).length > 0;
    }
    private static void porte(ItemStack s, Map<String, long[]> m) { if (!Numeros.marque(s)) return; Cachet k = Numeros.de(s); if (k != null && k.numerote()) m.merge(k.o, k.n(), Plages::plus); for (ItemStack y : Numeros.dedans(s)) porte(y, m); cubion(s, m); }

    // --- un joueur, un objet qui passe -------------------------------------------------------------------------------------
    /** Le sac de ce joueur, tel qu'il est maintenant. Vrai : un cachet a changé. */
    static boolean regarder(ServerPlayer j, String de, int mode) {
        if (Origine.publique().isEmpty()) return false; UUID u = j.getUUID(); var piles = Passager.piles(j); var avant = AVANT.getOrDefault(u, Map.of()); if (mode != ARRIVE && avant.isEmpty() && piles.stream().noneMatch(Numeros::marque)) return false;
        Sejour x = de(j.server); Map<String, long[]> pris = new HashMap<>(); List<ItemStack> don = new ArrayList<>(); if (mode == ARRIVE) { avant = new HashMap<>(); for (var c : x.cartes.entrySet()) for (var b : c.getValue().tout()) if (u.equals(b.v().p) && b.v().st < FAUX) avant.merge(c.getKey(), b.plage(), Plages::plus); }
        boolean change = trierTout(x, j.server, piles, u, de, mode, don, pris);
        for (var a : avant.entrySet()) {
            long[] r = Plages.moins(a.getValue(), pris.getOrDefault(a.getKey(), Plages.VIDE)); if (r.length == 0) continue; var c = x.carte(a.getKey());
            // il ne les a plus : posés, donnés, usés ; ou bien c'est ailleurs que ça s'est passé, et ils ne sont plus ici du tout
            for (var b : c.dans(r)) if (b.v() != null && u.equals(b.v().p) && b.v().st < FAUX) { if (mode == ICI) { c.mettre(b.plage(), new Etat(null, b.v().de, b.v().par, DIRE)); bientot(a.getKey()); } else { c.oter(b.plage()); if (mode == CORRIGE) x.rendus.merge(a.getKey(), b.plage(), Plages::plus); } x.setDirty(); }
        }
        pris.values().removeIf(r -> r.length == 0); if (pris.isEmpty()) AVANT.remove(u); else AVANT.put(u, pris); for (ItemStack r : don) Registre.donner(j, r); if (change) j.containerMenu.sendAllDataToRemote(); return change;
    }
    /** Un objet posé dans le monde, qui part ou qui arrive. Rend les exemplaires qui ont perdu leur cachet et ne tiennent plus dans la pile. */
    static List<ItemStack> objet(MinecraftServer s, ItemStack o, String de, int mode) { List<ItemStack> don = new ArrayList<>(); if (!Origine.publique().isEmpty() && Numeros.marque(o)) trierTout(de(s), s, List.of(o), null, de, mode, don, new HashMap<>()); return don; }
    /** Pareil pour ce qu'une bête porte, dans ses données : une pile qui ne tombe pas juste perd son cachet entier. */
    static void bete(MinecraftServer s, CompoundTag t, String de, int mode) {
        String moi = Origine.publique(); if (moi.isEmpty() || !Numeros.contient(t)) return; Sejour x = de(s); Map<String, long[]> pris = new HashMap<>();
        Numeros.partout(t, (c, k) -> {
            if (!k.numerote()) return k.vieux != null && !k.o.equals(moi) ? k : null; int n = Math.max(1, c.getInt("count")); long[] g = Plages.premiers(Plages.moins(k.n(), pris.getOrDefault(k.o, Plages.VIDE)), n); if (Plages.n(g) < n) return null;
            if (k.o.equals(moi)) { var r = Sortis.rentrer(g, null, de, ""); return r.trop().length > 0 || r.attente().length > 0 ? new Cachet(k.o, k.u, k.e, List.of(), null, Cachet.FAUX) : null; }
            for (var b : x.carte(k.o).dans(g)) { Etat e = b.v(); if (e != null && (e.st == FAUX || (e.st == PARTI ? mode == ICI : e.p == null ? mode == ARRIVE : tient(s, e.p, k.o, b.plage())))) return null; }
            pris.merge(k.o, g, Plages::plus); if (mode == ARRIVE) { x.carte(k.o).mettre(g, new Etat(null, de, null, DIRE)); x.setDirty(); bientot(k.o); } return k.garder(g).etat(mode == ARRIVE ? Cachet.ATTENTE : k.etat);
        });
    }
    /** Ils ont franchi une porte : le même numéro ne repart pas d'ici tant qu'il n'est pas revenu. */
    static void partis(MinecraftServer s, CompoundTag t) { if (!Numeros.contient(t)) return; Sejour x = de(s); Numeros.partout(t.copy(), (c, k) -> { if (k.numerote() && !k.o.equals(Origine.publique())) { x.carte(k.o).mettre(k.n(), new Etat(null, "", null, PARTI)); x.setDirty(); } return k; }); }
    /** Cet univers a vu ce joueur avec ces numéros : s'il les a, c'est par là qu'ils sont passés. */
    static void temoin(ServerPlayer j, CompoundTag t, String de) { if (!Numeros.contient(t)) return; Sejour x = de(j.server); UUID u = j.getUUID(); Numeros.partout(t.copy(), (c, k) -> { if (k.numerote()) for (var b : x.carte(k.o).dans(k.n())) if (b.v() != null && u.equals(b.v().p) && b.v().st == DIRE) { x.carte(k.o).mettre(b.plage(), new Etat(u, de, u, DIRE)); x.setDirty(); } return k; }); }
    static void clore(MinecraftServer s, Cachet k) { Sejour x = de(s); x.carte(k.o).oter(k.n()); x.clos.merge(k.o, k.n(), Plages::plus); x.setDirty(); }
    void perdre(Cachet k) { perdus.merge(k, k, (a, b) -> a.plus(b)); if (perdus.size() > 2048) perdus.remove(perdus.keySet().iterator().next()); setDirty(); }
    private void perdu(Cachet k, long[] r) { Cachet x = perdus.get(k).sans(r); if (x.lots.isEmpty()) perdus.remove(k); else perdus.put(k, x); setDirty(); }

    // --- le dire à l'origine --------------------------------------------------------------------------------------------------
    /** QUAND : {prochain tour où on lui parle, essais rapprochés}. */
    private static void bientot(String o) { int t = Univers.serveur() == null ? 0 : Univers.serveur().getTickCount() + 10; int[] q = QUAND.computeIfAbsent(o, k -> new int[2]); q[0] = q[0] <= t - 10 ? t : Math.min(q[0], t); q[1] = 0; }
    static void tour(MinecraftServer s) {
        if (Origine.publique().isEmpty()) return; int n = s.getTickCount(); if (n % 10 != 5) return; Sejour x = de(s); boolean tous = n % 200 == 5;
        for (String o : List.copyOf(x.cartes.keySet())) { int[] q = QUAND.get(o); if (!tous && (q == null || q[0] > n)) continue; if (q != null) q[0] = Integer.MAX_VALUE; if (o.equals(Origine.publique())) x.chezNous(s); else x.dire(s, o); }
        if (n % 6000 == 5) for (var c : x.cartes.values()) while (c.m.size() > MAX) { c.m.pollFirstEntry(); x.setDirty(); }
    }
    /** Des objets d'ici, revenus, dont l'original est peut-être encore ailleurs : on regarde de nouveau. */
    private void chezNous(MinecraftServer s) { Set<UUID> l = new HashSet<>(); for (var b : carte(Origine.publique()).tout()) if (b.v().p != null) l.add(b.v().p); for (UUID u : l) { ServerPlayer j = s.getPlayerList().getPlayer(u); if (j != null && !Passager.parti(j)) regarder(j, "", ICI); } }
    private void dire(MinecraftServer s, String o) {
        ListTag l = new ListTag(); var c = carte(o); List<Plages.Carte.Bout<Etat>> dits = new ArrayList<>();
        for (var b : c.tout()) { Etat e = b.v(); if (e.st != DIRE) continue; CompoundTag d = new CompoundTag(); d.putLongArray("r", b.plage()); d.putString("de", e.de); if (e.p != null) { d.putUUID("p", e.p); ServerPlayer j = s.getPlayerList().getPlayer(e.p); if (j == null || Passager.parti(j)) d.putBoolean("passe", true); } if (e.par != null) d.putUUID("par", e.par); l.add(d); dits.add(b); if (l.size() >= 500) break; }
        long[] rend = rendus.getOrDefault(o, Plages.VIDE), fin = clos.getOrDefault(o, Plages.VIDE); if (l.isEmpty() && rend.length + fin.length == 0) return; Voisins.Voisin v = Voisins.parSignature(o); if (v == null) { Multivers.chercher(o); return; } if (v.dims == null || !EN_COURS.add(o)) return;
        CompoundTag q = new CompoundTag(); q.put("l", l); q.putLongArray("libre", rend); q.putLongArray("clos", fin);
        Thread.ofVirtual().start(() -> { CompoundTag r = null; try { var x = Voisins.demander(v, "/numeros", Voisins.octets(q)); if (x.code() == 200) r = Voisins.lire(Base64.getDecoder().decode(x.texte())); } catch (Exception e) { JOURNAL.debug("{} ne dit rien des numéros : {}", v.id, e.toString()); } CompoundTag z = r; s.execute(() -> { EN_COURS.remove(o); if (z != null) apprendre(s, o, dits, z, rend, fin); }); });
    }
    private void apprendre(MinecraftServer s, String o, List<Plages.Carte.Bout<Etat>> dits, CompoundTag r, long[] rend, long[] fin) {
        long[] trop = r.getLongArray("trop"), attente = r.getLongArray("attente"); var c = carte(o); Set<UUID> l = new HashSet<>(); int n = 0;
        for (var d : dits) for (var b : c.dans(d.plage())) if (d.v().equals(b.v())) for (long[] p : List.of(Plages.commun(b.plage(), trop), Plages.moins(Plages.moins(b.plage(), trop), attente))) { if (p.length == 0) continue; boolean faux = Plages.commun(p, trop).length > 0; if (faux) n += Plages.n(p); c.mettre(p, d.v().st(faux ? FAUX : SUR)); if (d.v().p != null) l.add(d.v().p); }
        for (var m : List.of(rendus, clos)) { long[] x = Plages.moins(m.getOrDefault(o, Plages.VIDE), m == rendus ? rend : fin); if (x.length == 0) m.remove(o); else m.put(o, x); }
        if (attente.length > 0) { int[] q = QUAND.computeIfAbsent(o, k -> new int[2]); if (q[1]++ < 4) q[0] = s.getTickCount() + 40; } if (dits.size() >= 500) bientot(o); setDirty(); if (n > 0) JOURNAL.info("{} exemplaires en trop : l'original est ailleurs, ceux d'ici ne sont plus signés", n); l.forEach(Passager::revoir);
    }
    /** L'origine demande si ces numéros-là sont vraiment ici en ce moment. */
    static long[] ici(MinecraftServer s, String o, long[] r) { long[] l = Plages.VIDE; for (var b : de(s).carte(o).dans(r)) if (b.v() != null && b.v().st < FAUX && (b.v().p == null || tient(s, b.v().p, o, b.plage()))) l = Plages.plus(l, b.plage()); return l; }
    /** Pour les essais : qui est ici, et ce qui ne tombait pas juste. */
    static String etat(MinecraftServer s) { StringBuilder b = new StringBuilder("écarts " + ECARTS[0] + " repris " + ECARTS[1] + " perdus " + ECARTS[2]); for (var c : de(s).cartes.entrySet()) { long[] n = new long[4]; for (var x : c.getValue().tout()) n[x.v().st] += x.b() - x.a() + 1; b.append(" | ").append(c.getKey(), 0, 8).append(" à dire ").append(n[0]).append(" sûrs ").append(n[1]).append(" en trop ").append(n[2]).append(" partis ").append(n[3]); } return b.toString(); }

    // --- sur le disque ----------------------------------------------------------------------------------------------------
    static Sejour lire(CompoundTag t, HolderLookup.Provider r) {
        Sejour x = new Sejour(); for (Tag y : t.getList("l", Tag.TAG_COMPOUND)) { CompoundTag c = (CompoundTag) y; Etat e = new Etat(c.hasUUID("p") ? c.getUUID("p") : null, c.getString("de"), c.hasUUID("par") ? c.getUUID("par") : null, c.getInt("st")); long[] p = c.getLongArray("r"); if (Plages.bonnes(p)) x.carte(c.getString("o")).mettre(p, e); }
        for (var m : List.of(Map.entry("rendus", x.rendus), Map.entry("clos", x.clos))) { CompoundTag c = t.getCompound(m.getKey()); for (String o : c.getAllKeys()) m.getValue().put(o, c.getLongArray(o)); } for (Tag y : t.getList("perdus", Tag.TAG_COMPOUND)) { Cachet k = Cachet.lire((CompoundTag) y); if (k.numerote()) x.perdus.put(k, k); } return x;
    }
    @Override public CompoundTag save(CompoundTag t, HolderLookup.Provider r) {
        ListTag l = new ListTag(), p = new ListTag(); cartes.forEach((o, c) -> { Map<Etat, List<long[]>> g = new LinkedHashMap<>(); for (var b : c.tout()) g.computeIfAbsent(b.v(), k -> new ArrayList<>()).add(b.plage());
            g.forEach((e, z) -> { for (int i = 0; i < z.size(); i += 4096) { CompoundTag d = new CompoundTag(); d.putString("o", o); if (e.p != null) d.putUUID("p", e.p); if (e.par != null) d.putUUID("par", e.par); d.putString("de", e.de); d.putInt("st", e.st); d.putLongArray("r", z.subList(i, Math.min(z.size(), i + 4096)).stream().flatMapToLong(Arrays::stream).toArray()); l.add(d); } }); });
        t.put("l", l); for (var m : List.of(Map.entry("rendus", rendus), Map.entry("clos", clos))) { CompoundTag c = new CompoundTag(); m.getValue().forEach(c::putLongArray); t.put(m.getKey(), c); } perdus.values().forEach(k -> p.add(k.ecrire())); t.put("perdus", p); return t;
    }
}
