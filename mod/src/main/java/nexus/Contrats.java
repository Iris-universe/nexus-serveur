package nexus;

import com.google.gson.*;
import java.io.*;
import java.nio.file.*;
import java.util.*;
import net.minecraft.core.*;
import net.minecraft.nbt.*;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.*;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.phys.Vec3;

/**
 * Les contrats du vaisseau : il demande une machine, on l'invente comme on veut, le jeu juge ce qu'elle FAIT (Epreuve), il repart avec, paie, et ouvre un rayon du magasin.
 * Tout est écrit par l'univers : `contrats/*.json`, et `contrats` dans univers.json (les rayons ouverts d'office, le premier colis, les demandes sans fin). Un univers qui n'en dit rien n'a ni contrat ni rayon fermé.
 * Ce que chacun a livré vit dans la sauvegarde du monde. Fermer un rayon n'empêche que d'y acheter : fabriquer, poser, le créatif, rien d'autre ne change, et personne ne perd ni objet ni crédit.
 */
public final class Contrats extends SavedData {
    /** image : une pièce. apres : ce qu'il faut avoir livré. geste : jugé sur un geste (Progres) et non au plateau. pieces, watts : ce qu'elle peut avoir au plus (0 : autant qu'on veut). */
    record Contrat(String id, int rang, String nom, String demande, String image, int paie, List<Famille> ouvre, List<String> apres, Map<String, Integer> pret, List<Epreuve.Cas> cas, int tours, String geste, int pieces, int watts, /** Comment s'y prendre : une ligne par phrase, à droite de la liste. */ String aide) {
        String limites() { StringJoiner s = new StringJoiner(", "); if (pieces > 0) s.add(pieces + " pièces au plus"); if (watts > 0) s.add(watts + " W au plus"); return s.toString(); }
    }
    /** Un « quand » ou un « alors » des demandes sans fin. */
    record Quand(String mot, List<String> oui, List<String> non, int paie) {}
    record Alors(String mot, String attend, String image, int paie) {}
    /** rayons : ferment-ils ? des : combien de contrats livrés avant les demandes sans fin (-1 : jamais). */
    record Regle(boolean rayons, Set<Famille> libres, Map<String, Integer> colis, int des, List<Quand> quand, List<Alors> alors, /** À tant de blocs d'un plateau, aucun monstre n'apparaît en surface (0 : comme partout). */ int abri) { Regle(boolean rayons, Set<Famille> libres, Map<String, Integer> colis, int des, List<Quand> quand, List<Alors> alors) { this(rayons, libres, colis, des, quand, alors, 0); } static final Regle RIEN = new Regle(false, Set.of(), Map.of(), -1, List.of(), List.of()); }
    static final int MAX = 200, OFFRES = 3;
    private static volatile Map<String, Contrat> tous = Map.of(); private static volatile Regle regle = Regle.RIEN;
    static boolean actifs() { return !tous.isEmpty() || !regle.alors.isEmpty(); }
    static Map<String, Contrat> tous() { return tous; } static Regle regle() { return regle; }

    // --- lire l'univers ------------------------------------------------------------------------------------------------------------------------
    static Map<String, Contrat> lire(Path d) {
        Map<String, Contrat> m = new LinkedHashMap<>(); if (!Files.isDirectory(d)) return m; List<Contrat> l = new ArrayList<>();
        try (var s = Files.list(d)) { for (Path p : s.filter(x -> x.toString().endsWith(".json")).sorted().toList()) { String id = p.getFileName().toString().replaceFirst("\\.json$", ""); try (Reader r = Files.newBufferedReader(p)) { l.add(lire(id, JsonParser.parseReader(r).getAsJsonObject())); } catch (RuntimeException e) { throw new IllegalStateException("contrat « " + id + " » : " + e.getMessage(), e); } } } catch (IOException e) { throw new UncheckedIOException(e); }
        if (l.size() > MAX) throw new IllegalStateException("trop de contrats : " + l.size()); l.sort(Comparator.comparingInt(Contrat::rang).thenComparing(Contrat::id)); for (Contrat c : l) m.put(c.id, c);
        for (Contrat c : l) for (String a : c.apres) if (!m.containsKey(a)) throw new IllegalStateException("contrat « " + c.id + " » : « apres » inconnu : " + a); return m;
    }
    static Contrat lire(String id, JsonObject o) {
        if (!id.matches("[a-z0-9_-]{1,40}")) non("nom de fichier refusé"); String nom = Univers.texte(o, "nom", ""), demande = Univers.texte(o, "demande", ""), geste = Univers.texte(o, "geste", ""); if (nom.isEmpty() || demande.isEmpty()) non("il lui faut un nom et une demande");
        List<Epreuve.Cas> cas = new ArrayList<>(); for (JsonElement e : Univers.liste(o, "epreuve")) cas.add(Epreuve.Cas.lire(e.getAsJsonObject())); if (cas.isEmpty() == geste.isEmpty()) non("une « epreuve » ou un « geste »"); if (cas.size() > 16) non("16 cas au plus");
        return new Contrat(id, o.has("rang") ? o.get("rang").getAsInt() : 100, nom, demande, Univers.texte(o, "image", "cubion"), entier(o, "paie", 0, 1_000_000), familles(o, "ouvre"), mots(o, "apres"), compte(o, "pret"), List.copyOf(cas), entier(o, "tours", 0, 16), geste, entier(o, "pieces", 0, 512), entier(o, "watts", 0, 1_000_000), Univers.texte(o, "aide", ""));
    }
    static Regle regle(JsonObject u) {
        if (!u.has("contrats")) return Regle.RIEN; JsonObject o = u.getAsJsonObject("contrats"), f = o.has("sans_fin") ? o.getAsJsonObject("sans_fin") : new JsonObject(); List<Quand> q = new ArrayList<>(); List<Alors> a = new ArrayList<>();
        for (JsonElement e : Univers.liste(f, "quand")) { JsonObject x = e.getAsJsonObject(); q.add(new Quand(Univers.texte(x, "mot", "?"), mots(x, "oui"), mots(x, "non"), entier(x, "paie", 0, 100_000))); q.getLast().oui.forEach(Epreuve::verifierFait); q.getLast().non.forEach(Epreuve::verifierFait); }
        for (JsonElement e : Univers.liste(f, "alors")) { JsonObject x = e.getAsJsonObject(); a.add(new Alors(Univers.texte(x, "mot", "?"), Univers.texte(x, "attend", ""), Univers.texte(x, "image", "cubion"), entier(x, "paie", 0, 100_000))); Epreuve.verifierAttente(a.getLast().attend); }
        if (q.isEmpty() != a.isEmpty()) non("contrats.sans_fin : des « quand » et des « alors »");
        return new Regle(o.has("rayons") && o.get("rayons").getAsBoolean(), Set.copyOf(familles(o, "libres")), compte(o, "colis"), a.isEmpty() ? -1 : entier(f, "des", 0, MAX), List.copyOf(q), List.copyOf(a), entier(o, "abri", 0, 128));
    }
    private static void non(String m) { throw new IllegalStateException(m); }
    private static int entier(JsonObject o, String k, int min, int max) { int n = o.has(k) ? o.get(k).getAsInt() : 0; if (n < min || n > max) non(k + " : de " + min + " à " + max); return n; }
    private static List<String> mots(JsonObject o, String k) { List<String> l = new ArrayList<>(); for (JsonElement e : Univers.liste(o, k)) l.add(e.getAsString()); return List.copyOf(l); }
    private static List<Famille> familles(JsonObject o, String k) { List<Famille> l = new ArrayList<>(); for (String s : mots(o, k)) try { l.add(Famille.valueOf(s.toUpperCase(Locale.ROOT))); } catch (IllegalArgumentException e) { non(k + " : rayon inconnu « " + s + " »"); } return List.copyOf(l); }
    private static Map<String, Integer> compte(JsonObject o, String k) { Map<String, Integer> m = new LinkedHashMap<>(); if (o.has(k)) for (var e : o.getAsJsonObject(k).entrySet()) { int n = e.getValue().getAsInt(); if (n < 1 || n > Magasin.PAR_LIGNE) non(k + " : 1 à " + Magasin.PAR_LIGNE); m.put(e.getKey(), n); } return Collections.unmodifiableMap(m); }
    static void poser(Map<String, Contrat> l, Regle r) { tous = Collections.unmodifiableMap(l); regle = r; }

    // --- ce que chacun a fait --------------------------------------------------------------------------------------------------------------------
    /** faits : livrés. rayons : ouverts, gardés même si l'univers change ses contrats. choix : la demande prise. livres : combien de demandes sans fin. */
    static final class Dossier { final Set<String> faits = new LinkedHashSet<>(), prets = new HashSet<>(), /** Les ensembles qu'il a achetés tout faits. */ achetes = new HashSet<>(), /** Payés pour une machine à lui, et non pour avoir aidé. */ miens = new HashSet<>(); final Set<Famille> rayons = EnumSet.noneOf(Famille.class); String choix = ""; int livres; boolean colis; }
    private final Map<UUID, Dossier> dossiers = new HashMap<>();
    static Contrats de(MinecraftServer s) { return s.overworld().getDataStorage().computeIfAbsent(new Factory<>(Contrats::new, Contrats::lire), "nexus_contrats"); }
    Dossier dossier(UUID u) { return dossiers.computeIfAbsent(u, k -> new Dossier()); }

    /** Ce qu'il peut prendre, dans l'ordre : les contrats de l'univers dont les précédents sont livrés, puis trois demandes tirées au sort, les mêmes tant qu'il n'en a pas livré une. */
    List<Contrat> offres(UUID u) {
        Dossier d = dossier(u); List<Contrat> l = new ArrayList<>(); for (Contrat c : tous.values()) if (!d.faits.contains(c.id) && d.faits.containsAll(c.apres)) l.add(c);
        if (regle.des >= 0 && d.faits.size() >= Math.min(regle.des, tous.size())) { Set<String> vus = new HashSet<>(); for (int i = 0; i < 12 && vus.size() < OFFRES; i++) { Contrat c = tirer(u, d.livres, i); if (vus.add(c.demande)) l.add(c); } } return l;
    }
    Contrat choisi(UUID u) { String k = dossier(u).choix; if (k.isEmpty()) return null; for (Contrat c : offres(u)) if (c.id.equals(k)) return c; return null; }
    /** Toujours la même pour les mêmes nombres : rien à garder. Plus on en livre, plus il en demande à la fois. */
    static Contrat tirer(UUID u, int livres, int i) {
        Random h = new Random(u.getMostSignificantBits() ^ u.getLeastSignificantBits() * 31 ^ livres * 7919L ^ i * 104729L); for (int k = 0; k < 3; k++) h.nextInt(); Alors a = regle.alors.get(h.nextInt(regle.alors.size())); Quand q = regle.quand.get(h.nextInt(regle.quand.size())), r = regle.quand.get(h.nextInt(regle.quand.size()));
        int dur = Math.min(3, i % OFFRES + livres / 4); boolean envers = dur > 0 && h.nextInt(4) == 0, deux = dur > 0 && !r.mot.equals(q.mot) && Collections.disjoint(r.oui, q.non) && Collections.disjoint(r.non, q.oui), et = deux && dur > 1 && h.nextBoolean(); List<Epreuve.Cas> l = new ArrayList<>(); int paie = a.paie + q.paie;
        for (boolean x : new boolean[]{true, false}) for (boolean y : deux ? new boolean[]{true, false} : new boolean[]{true}) { List<String> f = new ArrayList<>(x ? q.oui : q.non); if (deux) f.addAll(y ? r.oui : r.non); boolean v = (!deux ? x : et ? x && y : x || y) != envers; l.add(new Epreuve.Cas(List.copyOf(f), List.of((v ? "" : "!") + a.attend), Epreuve.DUREE)); }
        String mot = a.mot + " " + (envers ? "sauf " : "") + q.mot + (deux ? (et ? ", et seulement " : ", ou ") + r.mot : ""); if (deux) paie += r.paie + (et ? 250 : 80); if (envers) paie += 40; int pieces = dur > 1 && h.nextInt(3) == 0 ? et ? 14 : 6 : 0; if (pieces > 0) paie += 80;
        return new Contrat("sans-fin-" + livres + "-" + i, 1000 + i, "Demande n° " + (livres * OFFRES + i % OFFRES + 1), mot, a.image, paie, List.of(), List.of(), Map.of(), List.copyOf(l), deux ? 7 : 5, "", pieces, 0, "");
    }
    /** Il prend cette demande (vide : il laisse la sienne). Ce que le vaisseau prête pour elle arrive avec lui, une seule fois. */
    static String prendre(ServerPlayer j, String id) {
        Contrats t = de(j.server); Dossier d = t.dossier(j.getUUID()); if (id.isEmpty()) { d.choix = ""; t.setDirty(); return null; } Contrat c = t.offres(j.getUUID()).stream().filter(x -> x.id.equals(id)).findFirst().orElse(null); if (c == null) return "Il ne le demande plus";
        d.choix = id; t.setDirty(); if (!c.pret.isEmpty() && d.prets.add(id)) { BlockPos p = j.blockPosition().relative(j.getDirection().getClockWise(), 2); envoyer(j, c.pret, p, 10); } return null;
    }
    private static void envoyer(ServerPlayer j, Map<String, Integer> l, BlockPos p, int secondes) { Banque b = Banque.de(j.server); b.commandes.add(new Banque.Commande(UUID.randomUUID(), j.getUUID(), j.serverLevel().dimension(), new BlockPos(p.getX(), j.getBlockY(), p.getZ()), j.server.overworld().getGameTime() + 20L * secondes, new LinkedHashMap<>(l))); b.setDirty(); }

    /** Montée par lui, elle est payée ce qu'il a dit. Achetée toute faite : la moitié, mais jamais moins que ce qu'elle a coûté. */
    int paie(UUID u, Contrat c, Ensemble e) { if (e != null) for (var d : Ensembles.tous().values()) if (d.prix() > 0 && dossier(u).achetes.contains(d.id()) && d.ensemble() instanceof Ensemble x && x.materiaux().equals(e.materiaux())) return Math.min(c.paie, Math.max(c.paie / 2, d.prix())); return c.paie; }
    /** Sa machine peut-elle partir ? Il a pris ce contrat ; ou un autre du camp l'a livré pendant l'épreuve : la sienne compte aussi, une fois. */
    boolean attend(UUID u, Contrat c) { Contrat k = choisi(u); Dossier d = dossier(u); return k != null && k.id.equals(c.id) || tous.containsKey(c.id) && d.faits.contains(c.id) && !d.miens.contains(c.id); }
    /** Livrée. Ceux qui sont là ont aidé : ils se partagent la paie, et chacun gagne le rayon. */
    void livrer(ServerPlayer j, Contrat c, int paie, List<ServerPlayer> avec) {
        dossier(j.getUUID()).miens.add(c.id); int n = 1 + avec.size(); Banque b = Banque.de(j.server); List<ServerPlayer> l = new ArrayList<>(List.of(j)); l.addAll(avec);
        for (ServerPlayer x : l) { Dossier d = dossier(x.getUUID()); b.donner(x.getUUID(), x == j ? paie - (long) paie / n * (n - 1) : paie / n); d.rayons.addAll(c.ouvre); if (d.choix.equals(c.id) && (x == j || tous.containsKey(c.id))) d.choix = ""; if (tous.containsKey(c.id)) { if (x == j || d.faits.containsAll(c.apres)) d.faits.add(c.id); } else if (x == j) d.livres++; Progres.fait(x, "livrer"); }
        setDirty();
    }
    /** Ceux du camp : ils ont aidé, même partis chercher de la lave. Autour d'un plateau, c'est l'abri ; 24 blocs au moins. */
    static List<ServerPlayer> autour(ServerLevel l, Vec3 v, ServerPlayer j) { double n = Math.max(24, regle.abri); return l.getPlayers(x -> x != j && x.isAlive() && !x.isSpectator() && x.distanceToSqr(v) < n * n); }
    /** À chacun : ce qu'il a touché, avec qui, et le rayon qui s'ouvre. */
    static void annoncer(ServerPlayer j, Contrat c, int paie, List<ServerPlayer> avec) {
        int n = 1 + avec.size(); String r = c.ouvre.isEmpty() ? "" : ". Rayon ouvert : " + String.join(", ", c.ouvre.stream().map(f -> f.nom).toList());
        if (n > 1 || !r.isEmpty()) j.displayClientMessage(Component.literal((n > 1 ? "À " + n + " : + " + (paie - (long) paie / n * (n - 1)) + " cr pour toi" : "+ " + paie + " cr") + r).withColor(0xFF9A3D), true);
        for (ServerPlayer x : avec) x.displayClientMessage(Component.literal("« " + c.nom + " » livré avec " + j.getGameProfile().getName() + " : + " + paie / n + " cr pour toi" + r).withColor(0xFF9A3D), true);
    }
    /** Un contrat jugé sur un geste : il vient de le faire. Ceux qui sont là ont aidé, comme au plateau. */
    static void geste(ServerPlayer j, String quoi) {
        if (!actifs() || quoi.equals("livrer")) return; Contrats t = de(j.server); Contrat c = t.choisi(j.getUUID()); if (c == null || !c.geste.equals(quoi)) return; List<ServerPlayer> avec = autour(j.serverLevel(), j.position(), j); t.livrer(j, c, c.paie, avec); PlateauBE.fete(j.serverLevel(), j.position().add(0, 1, 0)); /* sans menu : on regarde ce qu'on vient de faire */ if (avec.isEmpty()) j.displayClientMessage(Component.literal("Livré : + " + c.paie + " cr").withColor(0x5BE38A), true); else annoncer(j, c, c.paie, avec);
    }

    // --- l'abri ---
    /** On lit une demande, on règle un capteur : ce n'est pas le moment d'être tué. Autour d'un plateau, la nuit reste la nuit, mais rien n'y apparaît. Dessous, dans les grottes, tout est comme avant ; ce qui vient de plus loin aussi. */
    static boolean abrite(ServerLevel l, double x, double y, double z) {
        int n = regle.abri; if (n < 1) return false; for (BlockPos p : PlateauBE.poses(l)) if (Math.abs(p.getX() + .5 - x) <= n && Math.abs(p.getZ() + .5 - z) <= n && y > p.getY() - 6) return true; return false;
    }

    // --- les rayons ------------------------------------------------------------------------------------------------------------------------------
    Set<Famille> fermes(ServerPlayer j) {
        Set<Famille> f = EnumSet.noneOf(Famille.class); if (!regle.rayons || j.hasInfiniteMaterials()) return f; Dossier d = dossier(j.getUUID()); for (Famille x : Famille.values()) if (!regle.libres.contains(x) && !d.rayons.contains(x) && tous.values().stream().anyMatch(c -> c.ouvre.contains(x))) f.add(x); return f;   // un rayon qu'aucun contrat n'ouvre n'est jamais fermé
    }
    /** Le premier rayon fermé dont cet article a besoin, ou null. Un ensemble a besoin de tous ceux de ses pièces. */
    public static Famille ferme(Set<Famille> f, String article) {
        if (f.isEmpty()) return null; Ensembles.Def d = Ensembles.de(article); if (d == null) { Famille x = Famille.ici(article); return f.contains(x) ? x : null; } Ensemble e = d.ensemble(); if (e != null) for (String m : e.materiaux().keySet()) { Famille x = Famille.ici(m); if (f.contains(x)) return x; } return null;
    }
    static void achete(ServerPlayer j, Set<String> panier) { if (!actifs()) return; Contrats t = de(j.server); for (String k : panier) if (Ensembles.de(k) instanceof Ensembles.Def d && t.dossier(j.getUUID()).achetes.add(d.id())) t.setDirty(); }
    static void ouvrirTout(ServerPlayer j, boolean oui) { Contrats t = de(j.server); Dossier d = t.dossier(j.getUUID()); if (oui) d.rayons.addAll(List.of(Famille.values())); else { d.rayons.clear(); for (Contrat c : tous.values()) if (d.faits.contains(c.id)) d.rayons.addAll(c.ouvre); } t.setDirty(); }

    // --- le premier colis --------------------------------------------------------------------------------------------------------------------------
    /** À qui vient pour la première fois, dehors : le vaisseau descend devant lui avec de quoi commencer. */
    static void tour(MinecraftServer s) {
        if (s.getTickCount() % 40 != 0 || regle.colis.isEmpty() && !regle.rayons) return; Contrats t = null;
        for (ServerPlayer j : s.getPlayerList().getPlayers()) { if (j.tickCount < 60 || !j.isAlive() || j.isSpectator() || j.level().dimensionType().hasCeiling() || !j.level().dimensionType().hasSkyLight()) continue; if (t == null) t = de(s); Dossier d = t.dossier(j.getUUID()); if (d.colis) continue; d.colis = true; t.setDirty(); ancien(s, j.getUUID(), d); if (!regle.colis.isEmpty()) envoyer(j, regle.colis, devant(j), 3); }
    }
    /** Il jouait ici avant les contrats : ce qu'il pouvait acheter, il le peut toujours. */
    static void ancien(MinecraftServer s, UUID u, Dossier d) { if (d.faits.isEmpty() && Banque.de(s).servi(u)) d.rayons.addAll(List.of(Famille.values())); }
    /** Sous ses yeux, là où le sol est à peu près au même niveau que lui. */
    private static BlockPos devant(ServerPlayer j) {
        ServerLevel l = j.serverLevel(); BlockPos p = j.blockPosition(), mieux = p.relative(j.getDirection(), 4); int m = 99; Direction d = j.getDirection();
        for (Direction v : new Direction[]{d, d.getClockWise(), d.getCounterClockWise(), d.getOpposite()}) for (int n = 5; n >= 3; n--) { BlockPos q = p.relative(v, n); int y = Magasin.sol(l, q).getY(), e = Math.abs(y - p.getY()) * 2 + (v == d ? 0 : v == d.getOpposite() ? 3 : 2) + (l.canSeeSky(new BlockPos(q.getX(), Math.max(y, p.getY() + 1), q.getZ())) ? 0 : 4); if (!l.getFluidState(new BlockPos(q.getX(), y - 1, q.getZ())).isEmpty()) e += 20; if (e < m) { m = e; mieux = q; } } return mieux;
    }

    // --- ce qu'on montre au joueur ----------------------------------------------------------------------------------------------------------------------
    /** Pour l'écran : les demandes, la sienne, son épreuve, et ce qui est fermé. Vide : cet univers n'a pas de contrats. */
    static CompoundTag vue(ServerPlayer j) {
        CompoundTag t = new CompoundTag(); if (!actifs()) return t; Contrats k = de(j.server); Dossier d = k.dossier(j.getUUID()); ListTag l = new ListTag(); for (Contrat c : k.offres(j.getUUID())) l.add(ecrire(c, c.id.equals(d.choix))); t.put("offres", l); ListTag f = new ListTag(); for (String s : d.faits) if (tous.get(s) instanceof Contrat c) f.add(StringTag.valueOf(c.nom)); t.put("faits", f); t.putInt("tous", tous.size()); t.putInt("livres", d.livres);
        CompoundTag r = new CompoundTag(); for (Famille x : k.fermes(j)) r.putString(x.name(), tous.values().stream().filter(c -> c.ouvre.contains(x) && !d.faits.contains(c.id)).findFirst().map(Contrat::nom).orElse("")); t.put("fermes", r); return t;
    }
    private static CompoundTag ecrire(Contrat c, boolean pris) {
        CompoundTag t = new CompoundTag(); t.putString("id", c.id); t.putString("nom", c.nom); t.putString("demande", c.demande); t.putString("image", c.image); t.putInt("paie", c.paie); t.putString("limites", c.cas.isEmpty() ? "" : (c.limites().isEmpty() ? "" : c.limites() + ". ") + "Achetée toute faite : moitié prix"); t.putBoolean("pris", pris); t.putBoolean("geste", !c.geste.isEmpty()); t.putString("aide", c.aide); t.putIntArray("ouvre", c.ouvre.stream().mapToInt(Enum::ordinal).toArray());
        ListTag l = new ListTag(); for (var x : c.cas) l.add(StringTag.valueOf(x.phrase())); t.put("cas", l); CompoundTag p = new CompoundTag(); c.pret.forEach(p::putInt); t.put("pret", p); return t;
    }

    // --- garder -------------------------------------------------------------------------------------------------------------------------------------------
    @Override public CompoundTag save(CompoundTag t, HolderLookup.Provider r) {
        ListTag l = new ListTag(); dossiers.forEach((u, d) -> { CompoundTag x = new CompoundTag(); x.putUUID("u", u); x.put("faits", liste(d.faits)); x.put("prets", liste(d.prets)); x.put("achetes", liste(d.achetes)); x.put("miens", liste(d.miens)); x.put("rayons", liste(d.rayons.stream().map(Enum::name).toList())); x.putString("choix", d.choix); x.putInt("livres", d.livres); x.putBoolean("colis", d.colis); l.add(x); }); t.put("dossiers", l); return t;
    }
    private static ListTag liste(Collection<String> c) { ListTag l = new ListTag(); for (String s : c) l.add(StringTag.valueOf(s)); return l; }
    static Contrats lire(CompoundTag t, HolderLookup.Provider r) {
        Contrats c = new Contrats(); for (Tag g : t.getList("dossiers", Tag.TAG_COMPOUND)) { CompoundTag x = (CompoundTag) g; Dossier d = c.dossier(x.getUUID("u")); for (Tag s : x.getList("faits", Tag.TAG_STRING)) d.faits.add(s.getAsString()); for (Tag s : x.getList("prets", Tag.TAG_STRING)) d.prets.add(s.getAsString()); for (Tag s : x.getList("achetes", Tag.TAG_STRING)) d.achetes.add(s.getAsString()); for (Tag s : x.getList("miens", Tag.TAG_STRING)) d.miens.add(s.getAsString()); for (Tag s : x.getList("rayons", Tag.TAG_STRING)) try { d.rayons.add(Famille.valueOf(s.getAsString())); } catch (IllegalArgumentException e) { /* un rayon qui n'existe plus */ } d.choix = x.getString("choix"); d.livres = x.getInt("livres"); d.colis = x.getBoolean("colis"); } return c;
    }
}
