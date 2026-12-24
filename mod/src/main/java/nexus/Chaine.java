package nexus;

import com.google.gson.*;
import java.util.*;
import net.minecraft.core.*;
import net.minecraft.nbt.*;
import net.minecraft.server.level.*;
import net.minecraft.sounds.*;
import net.minecraft.world.item.*;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.phys.*;
import net.neoforged.neoforge.items.IItemHandler;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * Une ligne de fabrication : une régie et tout ce qui est monté avec elle. Les postes sont les machines de la fabrication à la main (tête, fraise, fer) ;
 * un bras les sert : près d'un fer il brase, près d'une prise de test il essaie, seul il assemble.
 * Aucune boucle par objet : chaque ligne connaît l'instant de son prochain changement, et ne se réveille qu'à ce moment, ou quand on y met, prend ou branche quelque chose.
 * Elle vit dans la sauvegarde du monde : elle avance aussi là où rien n'est chargé, avec ce qu'elle a en stock.
 */
public final class Chaine extends SavedData {
    /** Bornes : postes et convoyeurs d'une ligne. */ static final int POSTES_MAX = 64, TAPIS_MAX = 128;
    /** `machine.chaine` : regie, bras, test, convoyeur ou caisse. coques : pour la régie, la forme imprimée de chaque bion du mod. */
    record Bout(String quoi, Map<String, Fabrication.Coque> coques) {
        static Bout lire(JsonObject o) {
            if (!o.has("chaine")) return null; String q = o.get("chaine").getAsString(); if (!Set.of("regie", "bras", "test", "convoyeur", "caisse").contains(q)) throw new IllegalStateException("chaine : regie, bras, test, convoyeur ou caisse"); Map<String, Fabrication.Coque> m = new LinkedHashMap<>();
            if (o.has("coques")) for (var e : o.getAsJsonObject("coques").entrySet()) { JsonArray a = e.getValue().getAsJsonArray(); m.put(e.getKey(), new Fabrication.Coque(a.get(0).getAsString(), Math.clamp(a.get(1).getAsInt(), 1, 16))); } return new Bout(q, Collections.unmodifiableMap(m));
        }
        boolean regie() { return quoi.equals("regie"); }
    }

    // --- où elles sont ------------------------------------------------------------------------------------------------------------------------
    private final Map<String, Ligne> lignes = new LinkedHashMap<>(); private final Set<Ligne> reveils = new LinkedHashSet<>(), aMontrer = new LinkedHashSet<>(); private final Map<BlockPos, Ligne> caisses = new HashMap<>(); private long prochain = Long.MIN_VALUE;
    /** Les bions fabriqués ou essayés une fois à la main (gardé dans le premier monde). */ private final Set<String> connus = new LinkedHashSet<>();
    static Chaine de(ServerLevel l) { return l.getDataStorage().computeIfAbsent(new Factory<>(Chaine::new, Chaine::lire), "nexus_chaine"); }
    Collection<Ligne> lignes() { return lignes.values(); }
    Ligne ligne(String cle) { return lignes.get(cle); }
    Ligne ligne(BlockPos p, Pose q) { return lignes.get(Ligne.cle(p, q)); }
    static void connaitre(Plan p) { Chaine c = de(Univers.serveur().overworld()); if (c.connus.add(p.cle())) c.setDirty(); }
    static boolean connu(Plan p) { return Univers.connue(Plans.nom(p)) != null || de(Univers.serveur().overworld()).connus.contains(p.cle()); }

    // --- lire ce qui est monté ----------------------------------------------------------------------------------------------------------------
    private static Vec3 milieu(CadreBE.Noeud n) { return n.p().pose.boite().getCenter().add(Vec3.atLowerCornerOf(n.be().getBlockPos())); }
    private static AABB boite(CadreBE.Noeud n) { return n.p().pose.boite().move(n.be().getBlockPos()); }
    private static CompoundTag corps(CadreBE.Noeud n) { CompoundTag t = new Posee(n.p().pose).ecrire(); t.putLong("bloc", n.be().getBlockPos().asLong()); return t; }
    private static Bout bout(CadreBE.Noeud n) { var r = Univers.role(n.p().pose.id()); return r == null ? null : r.bout(); }
    private static boolean est(CadreBE.Noeud n, String quoi) { Bout b = bout(n); return b != null && b.quoi.equals(quoi); }
    /** Ce groupe a une régie : la ligne prend ce qu'il y a. Rend sa clé, ou null. Appelé par Machines quand une pièce change. */
    static String lire(ServerLevel l, List<CadreBE.Noeud> g) {
        CadreBE.Noeud r = null; for (var n : g) if (est(n, "regie") && (r == null || Ligne.cle(n.be().getBlockPos(), n.p().pose).compareTo(Ligne.cle(r.be().getBlockPos(), r.p().pose)) < 0)) r = n; if (r == null) return null;
        // deux lignes qu'on relie n'en font qu'une : celle qui travaille déjà garde la main
        Chaine c = de(l); for (var n : g) if (est(n, "regie") && n != r && c.ligne(n.be().getBlockPos(), n.p().pose) instanceof Ligne o) { Ligne deja = c.ligne(r.be().getBlockPos(), r.p().pose); if (o.f != null && (deja == null || deja.f == null)) r = n; }
        for (var n : g) if (est(n, "regie") && n != r) c.dissoudre(l, c.ligne(n.be().getBlockPos(), n.p().pose), true);
        Ligne x = c.ligne(r.be().getBlockPos(), r.p().pose); if (x == null) { x = new Ligne(r.be().getBlockPos(), r.p().pose); c.lignes.put(x.cle, x); CompoundTag m = r.p().reglage.getCompound("modele"); if (!m.isEmpty()) x.modele = m.copy(); }
        x.comprendre(bout(r).coques);
        List<Ligne.Poste> neufs = new ArrayList<>(); List<CadreBE.Noeud> bras = new ArrayList<>(), outils = new ArrayList<>(), plateaux = new ArrayList<>(), tapis = new ArrayList<>(); x.caisses.clear(); x.nCaisses = 0; x.wattsFixes = 0; List<Vec3> ou = new ArrayList<>();
        for (var n : g) { var o = Univers.role(n.p().pose.id()); if (o == null) continue; if (o.plateau()) plateaux.add(n); if (o.fer() != null) outils.add(n); if (o.bout() == null) continue; switch (o.bout().quoi) { case "bras" -> bras.add(n); case "test" -> outils.add(n); case "convoyeur" -> { x.wattsFixes += o.watts(); if (tapis.size() < TAPIS_MAX && Convoi.plat(n)) tapis.add(n); } case "caisse" -> { x.nCaisses++; x.caisses.add(n.be().getBlockPos().immutable()); ou.add(new Vec3(milieu(n).x, boite(n).minY + .03, milieu(n).z)); } case "regie" -> x.wattsFixes += o.watts(); default -> { } } }
        List<AABB> t = tapis.stream().map(Chaine::boite).toList(); if (!t.equals(x.convoyeurs)) { x.convoyeurs = t; x.tapis = new Tapis(t); }
        for (var n : g) {
            var o = Univers.role(n.p().pose.id()); if (o == null || o.tete() == null || neufs.size() >= POSTES_MAX) continue; var b = new Imprimante.Bloc(l, n.be().getBlockPos().immutable(), n.p().pose); Vec3 buse = b.buse(); var q = b.portique(); if (buse == null || q == null) continue;
            CadreBE.Noeud sous = null; for (var k : plateaux) { AABB z = boite(k); if (buse.x >= z.minX && buse.x <= z.maxX && buse.z >= z.minZ && buse.z <= z.maxZ && z.maxY <= buse.y && (sous == null || z.maxY > boite(sous).maxY)) sous = k; } if (sous == null) continue;
            neufs.add(new Ligne.Poste(o.fraise() ? Ligne.GRAVER : Ligne.IMPRIMER, o.tete()[2], o.watts() + Univers.role(q.p().pose.id()).watts(), new Vec3(buse.x, boite(sous).maxY, buse.z), List.of(corps(n), corps(q))));
        }
        // chaque outil prend le bras le plus proche, d'abord les paires les plus serrées
        record Paire(CadreBE.Noeud bras, CadreBE.Noeud outil, double d) {} List<Paire> paires = new ArrayList<>(); for (var a : bras) for (var o : outils) { double d = milieu(a).distanceTo(milieu(o)); if (d <= Brasage.MAIN) paires.add(new Paire(a, o, d)); } paires.sort(Comparator.comparingDouble(Paire::d)); Map<CadreBE.Noeud, CadreBE.Noeud> tient = new IdentityHashMap<>(); Set<CadreBE.Noeud> pris = Collections.newSetFromMap(new IdentityHashMap<>());
        for (var p : paires) if (!tient.containsKey(p.bras) && pris.add(p.outil)) tient.put(p.bras, p.outil);
        for (var a : bras) { if (neufs.size() >= POSTES_MAX) break; var o = tient.get(a); Vec3 m = milieu(a), p = x.tapis.sur(m); if (p == null || p.distanceTo(m) > .5) { Direction d = Rot.tourner(a.p().pose.rot(), Direction.NORTH); p = new Vec3(m.x + d.getStepX() * .1, boite(a).minY + .01, m.z + d.getStepZ() * .1); }
            int w = Univers.role(a.p().pose.id()).watts() + (o == null ? 0 : Univers.role(o.p().pose.id()).watts()); neufs.add(new Ligne.Poste(o == null ? Ligne.ASSEMBLER : est(o, "test") ? Ligne.TESTER : Ligne.BRASER, 0, w, p, o == null ? List.of(corps(a)) : List.of(corps(a), corps(o)))); }
        // un poste inchangé garde son travail ; celui d'un poste parti retourne au stock
        List<Ligne.Poste> vieux = new ArrayList<>(x.postes); x.postes.clear(); for (Ligne.Poste p : neufs) { Ligne.Poste v = null; for (Ligne.Poste q : vieux) if (q.pareil(p)) { v = q; break; } if (v != null) vieux.remove(v); x.postes.add(v != null ? v : p); }
        for (Ligne.Poste p : vieux) x.rendre(p); Ligne.Poste test = null; for (Ligne.Poste p : x.postes) if (p.sorte == Ligne.TESTER) test = p; final Ligne.Poste fin = test; x.sort = ou.isEmpty() ? milieu(r) : fin == null ? ou.get(0) : ou.stream().min(Comparator.comparingDouble(v -> v.distanceToSqr(fin.p))).get();
        c.caisses.values().removeIf(v -> !c.lignes.containsKey(v.cle)); final Ligne y = x; c.caisses.values().removeIf(v -> v == y); for (BlockPos p : x.caisses) { c.caisses.put(p, x); l.invalidateCapabilities(p); }
        marquer(g, x); c.reveils.add(x); c.aMontrer.add(x); c.setDirty(); return x.cle;
    }
    /** Le jeu du joueur dessine lui-même ce qui bouge dans une ligne qui a un modèle. */
    private static void marquer(List<CadreBE.Noeud> g, Ligne x) {
        for (var n : g) if (n.p().reglage.contains("imp")) return; Set<CompoundTag> s = new HashSet<>(); if (x.f != null) for (Ligne.Poste p : x.postes) for (CompoundTag t : p.corps) s.add(t); Set<CadreBE> b = new LinkedHashSet<>();
        for (var n : g) { var o = Univers.role(n.p().pose.id()); if (o == null || !o.imprime() && !est(n, "bras")) continue; boolean v = s.contains(corps(n)); if (v != n.p().reglage.getBoolean("bouge")) { if (v) n.p().reglage.putBoolean("bouge", true); else n.p().reglage.remove("bouge"); b.add(n.be()); } } for (CadreBE k : b) k.rafraichir();
    }
    /** Ces blocs viennent d'être relus : une régie qui n'y est plus rend tout ce que sa ligne avait. */
    static void verifier(ServerLevel l, Collection<BlockPos> blocs) {
        Chaine c = de(l); if (!c.lignes.isEmpty()) { Set<BlockPos> s = new HashSet<>(blocs); for (Ligne x : List.copyOf(c.lignes.values())) if (s.contains(x.pos) && !(l.getBlockEntity(x.pos) instanceof CadreBE b && b.trouver(x.pose) != null)) c.dissoudre(l, x, true); }
        // ce qui ne travaille plus pour une ligne se dessine de nouveau comme le reste
        for (BlockPos p : blocs) if (l.getBlockEntity(p) instanceof CadreBE b) { boolean un = false; for (Posee q : b.poses()) { var r = Univers.role(q.pose.id()); if (!q.reglage.getBoolean("bouge") || r == null || r.bout() == null && !r.imprime() || tient(l, p, q.pose) || (r.axes() != null || r.plateau()) && b.relies(q).stream().anyMatch(n -> n.p().reglage.contains("imp"))) continue; q.reglage.remove("bouge"); un = true; } if (un) b.rafraichir(); }
    }
    private void dissoudre(ServerLevel l, Ligne x, boolean jeter) {
        if (x == null) return; x.vider(); if (jeter) for (ItemStack s : x.sortie) Block.popResource(l, x.pos, s); lignes.remove(x.cle); reveils.remove(x); aMontrer.remove(x); caisses.values().removeIf(v -> v == x); x.caisses.forEach(l::invalidateCapabilities); dire(l, x, new CompoundTag()); setDirty();
    }
    /** Ce qui travaille pour une ligne ne sert pas à la main. */
    static boolean tient(ServerLevel l, BlockPos p, Pose q) { CompoundTag t = new Posee(q).ecrire(); t.putLong("bloc", p.asLong()); for (Ligne x : de(l).lignes.values()) if (x.f != null) for (Ligne.Poste o : x.postes) if (o.corps.contains(t)) return true; return false; }
    static int watts(ServerLevel l, String cle) { Ligne x = de(l).lignes.get(cle); return x == null ? 0 : x.watts; }
    /** Le courant de cette machine a changé, ou est revenu. */
    static void courant(ServerLevel l, BlockPos p) { Chaine c = de(l); if (c.lignes.isEmpty()) return; for (String k : Machines.de(l).lignes(p)) { Ligne x = c.lignes.get(k); if (x != null && Machines.alimentee(l, x.pos, x.cle) != x.depuis >= 0 && (x.depuis >= 0 || x.mot.equals("Pas de courant"))) c.reveils.add(x); } }

    // --- travailler ----------------------------------------------------------------------------------------------------------------------------
    static void tour(ServerLevel l) {
        Chaine c = de(l); if (c.lignes.isEmpty()) return; long t = l.getGameTime();
        if (!c.reveils.isEmpty() || t >= c.prochain) { List<Ligne> q = new ArrayList<>(c.reveils); c.reveils.clear(); c.prochain = Long.MAX_VALUE; for (Ligne x : c.lignes.values()) { if (x.prochain <= t || q.contains(x)) { if (x.f == null && x.refus.isEmpty() && !x.modele.isEmpty()) x.comprendre(coques(x)); c.avancer(l, x, t); } c.prochain = Math.min(c.prochain, x.prochain); } c.setDirty(); }
        if (!c.aMontrer.isEmpty()) { List<Ligne> q = List.copyOf(c.aMontrer); c.aMontrer.clear(); for (Ligne x : q) if (l.isLoaded(x.pos)) c.dire(l, x, x.vue(t, l.registryAccess())); }
    }
    private void avancer(ServerLevel l, Ligne x, long t) {
        long T = x.heure(t); boolean pret = x.f != null && x.a(Ligne.ASSEMBLER) && x.a(Ligne.TESTER), courant = pret && Machines.alimentee(l, x.pos, x.cle); long avant = x.faits;
        if (courant && x.depuis < 0) { x.base = T; x.depuis = t; }
        if (x.depuis >= 0) x.suivre(T); if (!courant) { x.base = T; x.depuis = -1; }
        x.prochain = Long.MAX_VALUE; long n = courant ? x.suivant(T) : Long.MAX_VALUE; boolean marche = n != Long.MAX_VALUE; if (marche) x.prochain = t + n - T;
        x.manque = pret ? x.manque() : ""; x.mot = x.f == null ? x.refus.isEmpty() ? "Donne-lui un modèle" : x.refus : !x.a(Ligne.ASSEMBLER) ? "Il lui faut un bras libre pour assembler" : !x.a(Ligne.TESTER) ? "Il lui faut un bras près d'une prise de test" : !courant ? "Pas de courant" : x.pleine() ? "Sortie pleine" : marche ? "" : x.manque.isEmpty() ? "Elle attend" : "Il manque : " + Fabrication.nomDe(x.manque);
        int w = x.wattsFixes; if (marche || !courant && x.watts > w) for (Ligne.Poste p : x.postes) if (x.sert(p.sorte)) w += p.watts; if (w != x.watts) { int d = w - x.watts; x.watts = w; Machines.demander(l, x.pos, x.cle, d); }
        if (x.faits != avant && l.isLoaded(x.pos)) l.playSound(null, x.sort.x, x.sort.y, x.sort.z, SoundEvents.NOTE_BLOCK_CHIME.value(), SoundSource.BLOCKS, .25f, 1.6f); aMontrer.add(x);
    }
    void reveiller(Ligne x) { reveils.add(x); setDirty(); }

    /** L'écran d'une ligne, ou ce que chaque jeu dessine. */
    private void dire(ServerLevel l, Ligne x, CompoundTag v) { for (ServerPlayer j : l.getChunkSource().chunkMap.getPlayers(new ChunkPos(x.pos), false)) if (j.connection.hasChannel(Reseau.ChaineVue.T)) PacketDistributor.sendToPlayer(j, new Reseau.ChaineVue(0, x.pos, x.pose, v)); }
    static void voir(ServerPlayer j, ServerLevel l, ChunkPos p) { for (Ligne x : de(l).lignes.values()) if (new ChunkPos(x.pos).equals(p) && j.connection.hasChannel(Reseau.ChaineVue.T)) PacketDistributor.sendToPlayer(j, new Reseau.ChaineVue(0, x.pos, x.pose, x.vue(l.getGameTime(), l.registryAccess()))); }

    public static Vec3 point(CompoundTag t, String k) { return Ligne.point(t, k); }
    private static Map<String, Fabrication.Coque> coques(Ligne x) { var r = Univers.role(x.pose.id()); return r == null || r.bout() == null ? Map.of() : r.bout().coques; }

    // --- les entonnoirs : une caisse prend ce qui sert et donne ce qui est fini ------------------------------------------------------------------
    /** Case 0 : on y met ; les autres : on y prend. */
    private record Bac(ServerLevel l, Ligne x) implements IItemHandler {
        @Override public int getSlots() { return 1 + Math.min(54, x.sortie.size()); }
        @Override public ItemStack getStackInSlot(int i) { return i < 1 || i > x.sortie.size() ? ItemStack.EMPTY : x.sortie.get(i - 1); }
        @Override public ItemStack insertItem(int i, ItemStack s, boolean essai) { if (i != 0 || s.isEmpty()) return s; ItemStack r = x.mettre(s, essai); if (!essai && r.getCount() < s.getCount()) de(l).reveiller(x); return r; }
        @Override public ItemStack extractItem(int i, int n, boolean essai) { if (i < 1 || i > x.sortie.size() || n < 1) return ItemStack.EMPTY; ItemStack s = x.sortie.get(i - 1); int k = Math.min(n, s.getCount()); if (essai) return s.copyWithCount(k); ItemStack o = s.split(k); if (s.isEmpty()) x.sortie.remove(i - 1); de(l).reveiller(x); return o; }
        @Override public int getSlotLimit(int i) { return 64; }
        @Override public boolean isItemValid(int i, ItemStack s) { String k = i == 0 ? x.cle(s) : null; return k != null && x.place(k) > 0; }
    }
    static IItemHandler bac(CadreBE b) { if (!(b.getLevel() instanceof ServerLevel l)) return null; Ligne x = de(l).caisses.get(b.getBlockPos()); return x == null ? null : new Bac(l, x); }

    // --- son écran ---------------------------------------------------------------------------------------------------------------------------------
    /** La ligne de ce qu'on a touché ; faux : pas de régie. */
    static boolean ouvrir(ServerPlayer j, CadreBE b, Posee v) { for (var n : b.relies(v)) if (de((ServerLevel) b.getLevel()).ligne(n.be().getBlockPos(), n.p().pose) instanceof Ligne x) { montrer(j, x, "", true); return true; } return false; }
    private static void montrer(ServerPlayer j, Ligne x, String mot, boolean ouvre) {
        if (!j.connection.hasChannel(Reseau.ChaineVue.T)) return; var r = j.registryAccess(); CompoundTag v = new CompoundTag(); v.putString("mot", mot); v.putString("etat", x.mot); v.putBoolean("pret", x.f != null); v.putLong("faits", x.faits); v.putInt("piles", Ligne.PILES * Math.max(1, x.nCaisses)); v.put("sortie", Ligne.objets(x.sortie.subList(0, Math.min(54, x.sortie.size())), r));
        ListTag e = new ListTag(), b = new ListTag(), s = new ListTag(); double pire = 1e9; int goulot = -1; for (int k = 0; k < 5; k++) if (x.f != null && x.sert(k)) { double d = x.a(k) ? x.debit(k) : 0; if (d > 0 && d < pire) { pire = d; goulot = k; } } if (x.f != null) for (int k = 0; k < 5; k++) if (x.sert(k)) { CompoundTag t = new CompoundTag(); t.putInt("s", k); t.putInt("n", x.combien(k)); t.putDouble("d", x.a(k) ? x.debit(k) : 0); t.putBoolean("g", k == goulot); int o = 0; for (Ligne.Poste p : x.postes) if (p.sorte == k && p.en != null && p.fin > x.vu) o++; t.putInt("o", x.depuis < 0 ? 0 : o); e.add(t); } v.put("etapes", e); v.putDouble("debit", pire > 1e8 ? 0 : pire);
        x.besoin().forEach((k, n) -> { CompoundTag t = new CompoundTag(); t.put("o", Fabrication.icone(k).saveOptional(r)); t.putString("nom", Fabrication.nomDe(k)); t.putInt("b", n); int a = x.n(k); if (k.equals("coque")) a += x.n(x.f.forme()) * n; t.putInt("a", a); t.putInt("u", k.equals(Fabrication.FILAMENT) ? 1 : k.equals(Fabrication.ETAIN) ? 2 : 0); b.add(t); }); v.put("besoin", b);
        if (x.f != null) { v.putString("nom", x.f.nom); v.put("fini", x.f.apercu().saveOptional(r)); v.putString("circuit", x.f.circuit.isEmpty() ? "" : Catalogue.nom(x.f.circuit)); v.putInt("circuits", x.f.circuits().size()); }
        else for (int i = 0; i < j.getInventory().items.size(); i++) { Object m = Fabrication.modele(j.getInventory().items.get(i)); if (m == null) continue; CompoundTag t = new CompoundTag(); t.putInt("i", i); t.putString("non", m instanceof String z ? z : ""); s.add(t); } v.put("sac", s);
        PacketDistributor.sendToPlayer(j, new Reseau.ChaineVue(ouvre ? 2 : 1, x.pos, x.pose, v));
    }
    /** quoi : 0 relire, 1 prendre pour modèle la case n du sac, 2 y verser le sac, 3 prendre ce qui est sorti, 4 la vider et changer de modèle, 5 le circuit suivant. */
    static void geste(ServerPlayer j, Reseau.ChaineGeste g) {
        var l = j.serverLevel(); if (j.isSpectator() || !j.mayBuild() || !l.isLoaded(g.pos()) || !j.canInteractWithBlock(g.pos(), 12) || !l.mayInteract(j, g.pos()) || Deplacement.verrou(l, g.pos())) return; Chaine c = de(l); Ligne x = c.ligne(g.pos(), g.pose()); if (x == null) return; String mot = "";
        switch (g.quoi()) {
            case 1 -> { if (x.f == null && g.n() >= 0 && g.n() < j.getInventory().items.size()) mot = c.choisir(j, l, x, j.getInventory().items.get(g.n())); }
            case 2 -> { boolean un = false; for (var s : j.getInventory().items) for (int n; !s.isEmpty() && (n = x.mettre(s, false).getCount()) < s.getCount(); un = true) s.setCount(n); if (!un) mot = "Rien dans ton sac ne lui sert"; else j.getInventory().setChanged(); }
            case 3 -> { List<ItemStack> o = List.copyOf(x.sortie); x.sortie.clear(); for (ItemStack s : o) if (!j.getInventory().add(s) && !s.isEmpty() || !s.isEmpty()) x.sortie.add(s); if (!x.sortie.isEmpty()) mot = "Ton sac est plein"; }
            case 4 -> { x.vider(); poser(l, x, new CompoundTag()); }
            case 5 -> { if (x.f != null) { List<String> k = new ArrayList<>(List.of("")); k.addAll(x.f.circuits()); String n = k.get((k.indexOf(x.f.circuit) + 1) % k.size()); CompoundTag m = x.modele.copy(); m.putString("circuit", n); var garde = new ArrayList<ItemStack>(); x.vider(); poser(l, x, m); for (ItemStack s : x.sortie) { ItemStack r = x.mettre(s, false); if (!r.isEmpty()) garde.add(r); } x.sortie.clear(); x.sortie.addAll(garde); } }
            default -> { }
        }
        if (g.quoi() != 0) { c.reveiller(x); c.avancer(l, x, l.getGameTime()); } montrer(j, x, mot, false);
    }
    String choisir(ServerPlayer j, ServerLevel l, Ligne x, ItemStack s) {
        Object m = Fabrication.modele(s); if (m == null) return "Montre-lui un plan, un bion, un cubion garni ou un ensemble"; if (m instanceof String non) return non; if (Plans.regle.fabriquer().equals("personne") || Plans.regle.fabriquer().equals("admins") && !j.hasPermissions(2)) return "Cet univers ne laisse pas fabriquer";
        CompoundTag t = (CompoundTag) m; if (t.contains("plan")) { Plan p = Plan.deballer(t.getByteArray("plan")); if (p == null) return "Plan illisible"; String non = Plans.plein(j, p); if (non != null) return non; }
        Map<String, Fabrication.Coque> q = coques(x); if (t.contains("plan") && Plan.deballer(t.getByteArray("plan")) instanceof Plan z && !z.prevoir(l.getServer(), null)) return Plan.ATTENDS; try { new Fabrication(t, q); } catch (IllegalStateException e) { return e.getMessage(); } poser(l, x, t); reveiller(x); return "";
    }
    /** Le modèle est aussi écrit dans la régie : reprise en main, elle s'en souvient. */
    private static void poser(ServerLevel l, Ligne x, CompoundTag m) {
        x.modele = m; x.faits = 0; x.comprendre(coques(x)); if (!(l.getBlockEntity(x.pos) instanceof CadreBE b)) return; Posee p = b.trouver(x.pose); if (p == null) return; if (m.isEmpty()) p.reglage.remove("modele"); else p.reglage.put("modele", m.copy()); marquer(b.relies(p), x); b.setChanged();
    }

    // --- garder ----------------------------------------------------------------------------------------------------------------------------------
    @Override public CompoundTag save(CompoundTag t, HolderLookup.Provider r) {
        ListTag l = new ListTag(), k = new ListTag(); for (Ligne x : lignes.values()) l.add(x.ecrire(r)); for (String s : connus) k.add(StringTag.valueOf(s)); t.put("lignes", l); t.put("connus", k); return t;
    }
    private static Chaine lire(CompoundTag t, HolderLookup.Provider r) {
        Chaine c = new Chaine(); for (Tag g : t.getList("lignes", Tag.TAG_COMPOUND)) { Ligne x = Ligne.lire((CompoundTag) g, r); if (x == null) continue; c.lignes.put(x.cle, x); c.reveils.add(x); for (BlockPos p : x.caisses) c.caisses.put(p, x); } for (Tag g : t.getList("connus", Tag.TAG_STRING)) c.connus.add(g.getAsString()); return c;
    }
}
