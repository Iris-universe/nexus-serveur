package nexus;

import com.google.gson.*;
import com.sun.net.httpserver.*;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;
import net.minecraft.core.*;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.*;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.*;
import net.minecraft.world.phys.*;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * Les nids de Tic. Tout appareil à puce est un endroit où il peut venir : ce qu'il y sent et ce qu'il y montre dépend de ce que l'appareil a vraiment.
 * Tic n'est JAMAIS dans le jeu ni dans le monde sauvegardé : un seul vrai nid tourne à côté (outils/nid/module_nexus.py), le jeu lui dit seulement quels appareils
 * existent et quels chemins sont ouverts, et dessine ce qu'il montre. Rien n'est calculé tant que ce nid ne demande rien.
 */
public final class Nid {
    // --- ce qu'une pièce a dedans --------------------------------------------------------------------------------------------------
    /** @param puce elle a un firmware @param radio sa puce capte les antennes @param montre 0 rien, 1 anneau, 2 matrice, 3 hologramme */
    record Puce(boolean puce, boolean radio, int montre, boolean son, boolean mouvement) {}
    static final int ANNEAU = 1, MATRICE = 2, HOLOGRAMME = 3; private static final List<String> MONTRES = List.of("", "anneau", "matrice", "hologramme");
    private static final Puce RIEN = new Puce(false, false, 0, false, false); private static final Map<String, Puce> PUCES = new ConcurrentHashMap<>();
    static Puce puce(String id) { return PUCES.computeIfAbsent(id, Nid::lire); }
    static boolean utile(String id) { return puce(id) != RIEN; }
    static void oublierPuces() { PUCES.clear(); }
    private static Puce lire(String id) {
        if (id.equals("cubion_tuyau")) return RIEN; var b = Catalogue.BIONS.get(id); boolean p = false, r = false, s = false, m = false; int v = 0;
        if (b != null) { for (String k : b.recette().keySet()) { var c = Catalogue.PIECES.get(k); p |= !c.puce().isEmpty(); r |= c.puce().equals("radio"); s |= c.sens().equals("son"); m |= c.sens().equals("mouvement"); } v = b.leds() > 0 ? MATRICE : MONTRES.indexOf(Catalogue.MONTRE.getOrDefault(id, "")); }
        else { var d = Univers.connue(id); if (d == null) return RIEN; JsonObject o = d.brut(); if (o.has("puce")) { p = true; r = o.get("puce").getAsString().equals("radio"); if (o.get("puce").getAsString().equals("non")) p = false; } var k = Programme.de(id); if (k != null) { s = k.micro(); m = k.gyro(); } }
        return p || s || m || v > 0 ? new Puce(p, r, v, s, m) : RIEN;
    }
    /** Une pièce d'univers qui ne dit rien : sa recette le dit. C'est écrit dans sa description, donc ça voyage avec elle. */
    static void annoter(MinecraftServer s, Map<String, Univers.Def> pieces) {
        for (var e : pieces.entrySet()) if (e.getValue().brut().has("puce")) { String v = e.getValue().brut().get("puce").getAsString(); if (!List.of("radio", "fil", "non").contains(v)) throw new IllegalStateException(e.getKey() + " : puce = radio, fil ou non, pas « " + v + " »"); }
        if (s == null) return;
        for (var h : s.getRecipeManager().getRecipes()) {
            var o = h.value().getResultItem(s.registryAccess()); String k = o.get(Registre.ID_PIECE.get()); var d = k == null ? null : pieces.get(k); if (d == null || d.brut().has("puce")) continue; String v = null;
            for (var i : h.value().getIngredients()) for (var x : i.getItems()) { var n = BuiltInRegistries.ITEM.getKey(x.getItem()); var c = n.getNamespace().equals("nexus") ? Catalogue.PIECES.get(n.getPath()) : null; if (c != null && !c.puce().isEmpty()) v = c.puce().equals("radio") || v == null ? c.puce() : v; }
            if (v != null) d.brut().addProperty("puce", v);
        }
    }

    // --- un appareil : ce qui est monté ensemble, avec au moins une puce --------------------------------------------------------------
    /** Ce qui le montre : une seule face par appareil, il n'y a qu'un Tic. */
    record Vitrine(BlockPos pos, Pose pose, int genre) {}
    record Appareil(String nom, Vec3 p, boolean radio, boolean son, boolean mouvement, Vitrine vitrine) {
        CompoundTag ecrire() { CompoundTag t = new CompoundTag(); t.putString("nom", nom); t.putDouble("x", p.x); t.putDouble("y", p.y); t.putDouble("z", p.z); t.putBoolean("radio", radio); t.putBoolean("son", son); t.putBoolean("mvt", mouvement); if (vitrine != null) { t.put("vue", new Posee(vitrine.pose).ecrire()); t.putLong("vp", vitrine.pos.asLong()); t.putInt("vg", vitrine.genre); } return t; }
        static Appareil lire(CompoundTag t) { Posee v = t.contains("vue") ? Posee.lire(t.getCompound("vue")) : null; return new Appareil(t.getString("nom"), new Vec3(t.getDouble("x"), t.getDouble("y"), t.getDouble("z")), t.getBoolean("radio"), t.getBoolean("son"), t.getBoolean("mvt"), v == null ? null : new Vitrine(BlockPos.of(t.getLong("vp")), v.pose, t.getInt("vg"))); }
    }
    static Appareil monter(List<CadreBE.Noeud> g) {
        BlockPos ou = null; Pose chef = null; boolean radio = false, son = false, mvt = false, cubion = false; Vitrine v = null;
        for (var n : g) {
            String id = n.p().pose.id(); cubion |= n.p().pose.cage(); Puce q = puce(id); if (q == RIEN) continue; BlockPos p = n.be().getBlockPos(); son |= q.son; mvt |= q.mouvement; if (q.montre > 0 && (v == null || q.montre > v.genre)) v = new Vitrine(p.immutable(), n.p().pose, q.montre);
            if (!q.puce) continue; radio |= q.radio; if (ou == null || p.asLong() < ou.asLong() || p.equals(ou) && n.p().pose.toString().compareTo(chef.toString()) < 0) { ou = p.immutable(); chef = n.p().pose; }
        }
        if (ou == null) return null; String t = cubion ? "cubion" : chef.id().replaceFirst("^.*:", "").replaceAll("[^a-z0-9]", "");
        return new Appareil(t + "-" + (ou.getX() * 64 + chef.x()) + "-" + (ou.getY() * 64 + chef.y()) + "-" + (ou.getZ() * 64 + chef.z()), chef.boite().getCenter().add(Vec3.atLowerCornerOf(ou)), radio, son, mvt, v);
    }
    /** Un endroit où il peut être en ce moment. `nets` : les réseaux qui y arrivent, par le câble ou par la radio de sa puce. */
    private record Lieu(String nom, ServerLevel l, Vec3 p, Set<Integer> nets, Appareil a, Set<BlockPos> blocs, boolean passerelle, ServerPlayer j, CubionTuyau t) { boolean relie(Set<Integer> n) { return !Collections.disjoint(nets, n); } }
    private static final int LIEUX_MAX = 4000, OFFERTS = 12; private static List<Lieu> fixes = List.of(); private static boolean sale = true; private static final Set<CubionTuyau> ROULANTS = Collections.newSetFromMap(new WeakHashMap<>());
    static void changer() { sale = true; }
    static void roulant(CubionTuyau t, boolean la) { if (la) ROULANTS.add(t); else ROULANTS.remove(t); }
    private static String suffixe(ServerLevel l) { String d = Acces.nom(l); return d.equals("minecraft:overworld") ? "" : "-" + d.replaceFirst("^.*:", "").replaceAll("[^a-z0-9]", ""); }
    private static List<Lieu> tous(MinecraftServer s) {
        if (sale) {
            sale = false; List<Lieu> f = new ArrayList<>(); Map<Courant.Circuit, Integer> seuls = new IdentityHashMap<>();
            for (ServerLevel l : s.getAllLevels()) { if (Miroir.cache(Acces.nom(l))) continue; Courant c = Courant.de(l); for (var m : Machines.de(l).machines) { if (m.appareil == null || f.size() >= LIEUX_MAX) continue; Set<Integer> n = new HashSet<>(); var x = Machines.circuit(c, m); if (x != null) { int r = Toile.parCable(x); n.add(r >= 0 ? r : seuls.computeIfAbsent(x, k -> -2 - seuls.size())); } if (m.appareil.radio) { int r = Toile.chemin(l, m.appareil.p).reseau(); if (r >= 0) n.add(r); } f.add(new Lieu(m.appareil.nom + suffixe(l), l, m.appareil.p, n, m.appareil, m.blocs, m.stations.stream().anyMatch(Machines.Station::ouverte), null, null)); } }
            fixes = f;
        }
        List<Lieu> l = new ArrayList<>(fixes);
        for (ServerPlayer j : s.getPlayerList().getPlayers()) if (telephone(j)) { int r = Toile.chemin(j.serverLevel(), j.getEyePosition()).reseau(); l.add(new Lieu("telephone-" + j.getUUID().toString().substring(0, 8), j.serverLevel(), j.getEyePosition(), r < 0 ? Set.of() : Set.of(r), null, Set.of(), false, j, null)); }
        for (CubionTuyau t : ROULANTS) if (!t.isRemoved() && t.level() instanceof ServerLevel w) { boolean p = false, r = false, son = false, mvt = false; int g = 0; for (Posee x : t.contenu()) { Puce q = puce(x.pose.id()); p |= q.puce; r |= q.radio; son |= q.son; mvt |= q.mouvement; g = Math.max(g, q.montre); } if (!p) continue; int n = r ? Toile.chemin(w, t.position()).reseau() : -1; String nom = "roulant-" + t.getUUID().toString().substring(0, 8); l.add(new Lieu(nom, w, t.position(), n < 0 ? Set.of() : Set.of(n), new Appareil(nom, t.position(), r, false, false, g == 0 ? null : new Vitrine(t.blockPosition(), null, g)), Set.of(), false, null, t)); }
        return l;
    }
    private static boolean telephone(ServerPlayer j) { return !j.isSpectator() && j.getInventory().contains(x -> x.getItem() instanceof TelephoneItem); }

    // --- le réglage : nexus/nid.json, à côté du monde ------------------------------------------------------------------------------------
    /** {"port": 25829, "cle": "…", "ouvert": true, "confiance": ["voisin"]} : sans ce fichier, aucun Tic ne peut venir. */
    private static Path fichier() { return Path.of(System.getProperty("nexus.nid", "nexus/nid.json")); }
    private static int port; private static String cle = ""; private static boolean ouvert; private static final Set<String> CONFIANCE = new TreeSet<>();
    private static MinecraftServer serveur; private static HttpServer ecoute; private static final int CORPS_MAX = 2 << 20;
    static void demarrer(MinecraftServer s) {
        serveur = s; vider(); if (!Files.exists(fichier())) return;
        try {
            JsonObject o = JsonParser.parseString(Files.readString(fichier())).getAsJsonObject(); port = o.get("port").getAsInt(); cle = o.get("cle").getAsString(); ouvert = !o.has("ouvert") || o.get("ouvert").getAsBoolean(); if (cle.length() < 32) throw new IllegalStateException("clé trop courte"); for (JsonElement e : Univers.liste(o, "confiance")) CONFIANCE.add(e.getAsString());
            ecoute = HttpServer.create(new InetSocketAddress(InetAddress.getByAddress(new byte[]{127, 0, 0, 1}), port), 4); ecoute.setExecutor(Executors.newFixedThreadPool(2, x -> { Thread t = new Thread(x, "nexus-nid"); t.setDaemon(true); return t; })); ecoute.createContext("/nid", Nid::demande); ecoute.start();
        } catch (IOException | RuntimeException e) { com.mojang.logging.LogUtils.getLogger().warn("nid.json : pas de nid ici, {}", e.toString()); if (ecoute != null) ecoute.stop(0); ecoute = null; }
    }
    static void arreter() { if (ecoute != null) { ecoute.stop(0); ((ExecutorService) ecoute.getExecutor()).shutdownNow(); } ecoute = null; vider(); }
    private static void vider() { fixes = List.of(); sale = true; CONFIANCE.clear(); COURRIER.clear(); PUCES.clear(); ROULANTS.clear(); VUS.clear(); tic = null; dernier = 0; ouvert = false; bruits = secousses = 0; sonne = secoue = 0; avant = null; }
    private static String garder() {
        try { JsonObject o = JsonParser.parseString(Files.readString(fichier())).getAsJsonObject(); o.addProperty("ouvert", ouvert); JsonArray a = new JsonArray(); CONFIANCE.forEach(a::add); o.add("confiance", a); Path t = fichier().resolveSibling("nid.tmp"); Files.writeString(t, o.toString()); Files.move(t, fichier(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE); return null; }
        catch (IOException | RuntimeException e) { return "pas gardé : " + e.getMessage(); }
    }
    /** Rend une phrase d'erreur, ou null. */
    static String regler(Boolean ouvre, String univers, boolean oui) { if (ecoute == null) return "Pas de nid à côté de ce serveur (nexus/nid.json)"; if (ouvre != null) ouvert = ouvre; if (univers != null) { if (oui) { if (Voisins.voisin(univers) == null) return "Univers inconnu"; CONFIANCE.add(univers); } else CONFIANCE.remove(univers); } return garder(); }

    // --- parler au nid d'à côté : cette machine seulement, avec la clé -------------------------------------------------------------------
    private static void demande(HttpExchange x) {
        try (x) {
            String k = Objects.requireNonNullElse(x.getRequestHeaders().getFirst("X-Nid-Cle"), ""); byte[] b = x.getRequestBody().readNBytes(CORPS_MAX + 1);
            if (!x.getRemoteAddress().getAddress().isLoopbackAddress() || !x.getRequestMethod().equals("POST") || b.length > CORPS_MAX || !java.security.MessageDigest.isEqual(k.getBytes(StandardCharsets.UTF_8), cle.getBytes(StandardCharsets.UTF_8))) { x.sendResponseHeaders(403, -1); return; }
            JsonObject o = JsonParser.parseString(new String(b, StandardCharsets.UTF_8)).getAsJsonObject(); byte[] r; int c = 200;
            try { r = serveur.submit(() -> repondre(o)).get(8, TimeUnit.SECONDS).toString().getBytes(StandardCharsets.UTF_8); } catch (Exception e) { com.mojang.logging.LogUtils.getLogger().warn("Nid : {}", e.toString()); r = new byte[0]; c = 500; }
            x.sendResponseHeaders(c, r.length == 0 ? -1 : r.length); if (r.length > 0) x.getResponseBody().write(r);
        } catch (IOException | JsonParseException | IllegalStateException e) { /* il redemandera */ }
    }
    private record Etat(String lieu, JsonObject montre) {}
    private static Etat tic; private static long dernier; private static Lieu avant; private static int bruits, secousses; private static double sonne, secoue; private static long demandes;
    private static JsonArray liste(Object... l) { JsonArray a = new JsonArray(); for (Object o : l) if (o instanceof Number n) a.add(n); else if (o instanceof JsonElement e) a.add(e); else a.add(String.valueOf(o)); return a; }
    /** Un battement : où il est, ce qu'il montre, ce qu'il veut faire ; en retour, les endroits et les chemins de cet instant. */
    private static JsonObject repondre(JsonObject o) {
        demandes++; dernier = System.currentTimeMillis(); boolean la = o.has("ici") && o.get("ici").getAsBoolean(); String lieu = Univers.texte(o, "lieu", ""), venu = Univers.texte(o, "venu", ""); List<Lieu> tous = tous(serveur); Set<Integer> net = Toile.dehors(); JsonObject r = new JsonObject();
        for (JsonElement e : Univers.liste(o, "courrier")) { JsonObject m = e.getAsJsonObject(); envoyer(m.get("vers").getAsString(), m.getAsJsonObject("msg")); }
        Lieu cur = null; if (la) for (Lieu x : tous) if (x.nom.equals(lieu)) cur = x;
        if (cur != null && avant != null && !cur.nom.equals(avant.nom)) { bruits = secousses = 0; sonne = secoue = 0; }
        Set<String> portes = new TreeSet<>(), entrees = new TreeSet<>(); Map<String, Toile.Passage> passages = new HashMap<>(); for (var p : Toile.passages(serveur)) if (CONFIANCE.contains(p.univers())) { passages.put(p.univers(), p); if (tous.stream().anyMatch(x -> x.relie(p.reseaux()))) entrees.add(p.univers()); if (cur != null && cur.relie(p.reseaux())) portes.add(p.univers()); }
        List<Lieu> l = new ArrayList<>(); Vec3 pres = null; ServerLevel monde = null;
        if (cur != null) { Lieu c = cur; for (Lieu x : tous) if (x == c || x.relie(c.nets)) l.add(x); pres = c.p; monde = c.l; }
        else if (la && !lieu.isEmpty() && avant != null) { // son appareil n'est plus là : le plus proche encore relié
            for (Lieu x : tous) if (x.l == avant.l && !x.nets.isEmpty() && x.p.distanceToSqr(avant.p) < 128 * 128) l.add(x); pres = avant.p; monde = avant.l; }
        else if (passages.containsKey(venu)) { var p = passages.get(venu); for (Lieu x : tous) if (x.relie(p.reseaux())) l.add(x); pres = p.ici(); monde = serveur.getLevel(p.monde()); }
        else { for (Lieu x : tous) if (x.relie(net)) { l.add(x); if (x.passerelle && pres == null) { pres = x.p; monde = x.l; } } if (pres == null && !l.isEmpty()) { pres = l.getFirst().p; monde = l.getFirst().l; } }
        Vec3 q = pres; ServerLevel w = monde; if (q != null) l.sort(Comparator.comparingDouble((Lieu x) -> x.l == w ? x.p.distanceToSqr(q) : 1e12 + x.p.distanceToSqr(q))); if (cur != null) { l.remove(cur); l.addFirst(cur); }
        // les plus proches, et quelques places gardées pour les autres mondes, derrière une porte
        List<Lieu> choix = new ArrayList<>(); int loin = (int) Math.min(3, l.stream().filter(x -> x.l != w).count()); for (Lieu x : l) if (x.l == w && choix.size() < OFFERTS - loin) choix.add(x); for (Lieu x : l) if (x.l != w && choix.size() < OFFERTS) choix.add(x);
        JsonArray noms = new JsonArray(); if (ouvert) for (Lieu x : choix) noms.add(x.nom); r.add("lieux", noms); r.addProperty("ouvert", ouvert); r.addProperty("internet", cur != null && cur.relie(net)); r.addProperty("entree", ouvert && tous.stream().anyMatch(x -> x.relie(net)));
        JsonArray a = new JsonArray(), b = new JsonArray(), c = new JsonArray(); portes.forEach(a::add); if (ouvert) entrees.forEach(b::add); CONFIANCE.forEach(c::add); r.add("portes", a); r.add("entrees", b); r.add("confiance", c);
        JsonArray recu = new JsonArray(); COURRIER.forEach((u, f) -> { JsonObject m; while ((m = f.poll()) != null) { JsonObject e = new JsonObject(); e.addProperty("de", u); e.add("msg", m); recu.add(e); } }); r.add("courrier", recu);
        // qui pourrait le voir : les joueurs près d'un appareil qui le montre
        int vus = 0; for (ServerPlayer j : serveur.getPlayerList().getPlayers()) if (!j.isSpectator()) for (Lieu x : tous) if ((x.j == j || x.a != null && x.a.vitrine != null && x.l == j.level() && x.p.distanceToSqr(j.position()) < 24 * 24) && (cur != null ? x.relie(cur.nets) : x.relie(net))) { vus++; break; } r.addProperty("vus", Math.min(3, vus));
        if (cur != null) { sentir(cur, r); if (cur.t != null && cur.t.roule()) { int[] f = cur.t.ticFait(); r.add("moteur", liste(liste("avance", f[0], f[1]), liste("tourne", f[2], f[3]))); if (o.has("bouge")) { int[] v = new int[2]; for (JsonElement e : Univers.liste(o, "bouge")) { JsonArray z = e.getAsJsonArray(); int n = z.get(0).getAsString().equals("avance") ? 0 : z.get(0).getAsString().equals("tourne") ? 1 : -1; if (n >= 0) v[n] = Math.clamp((int) z.get(1).getAsDouble(), -100, 100); } cur.t.tic(v[0], v[1]); } } avant = cur; }
        else if (!la) avant = null;
        r.addProperty("ecran", cur == null ? "" : cur.j != null ? "x,y" : cur.a != null && cur.a.vitrine != null && cur.a.vitrine.genre == HOLOGRAMME ? "x,y,z" : ""); tic = la ? new Etat(cur == null ? "" : cur.nom, o.has("montre") && o.get("montre").isJsonObject() ? o.getAsJsonObject("montre") : new JsonObject()) : null; montrer(cur); return r;
    }
    /** Seulement ce que l'appareil a : un micro, un gyroscope, une radio qui entend les téléphones à 10 m, la main qui le tient. */
    private static void sentir(Lieu c, JsonObject r) {
        JsonArray s = new JsonArray(); sonne = Math.min(100, sonne * .7 + 25 * bruits); secoue = Math.min(100, secoue * .7 + 34 * secousses); bruits = secousses = 0;
        if (c.a != null && c.a.son) s.add(liste("son", (int) sonne)); if (c.a != null && c.a.mouvement) s.add(liste("mouvement", (int) secoue)); if (c.j != null) s.add(liste("personnes", 2));
        else if (c.a != null && c.a.radio) { int n = 0; for (ServerPlayer j : c.l.players()) if (telephone(j) && j.position().distanceToSqr(c.p) < 100) n++; s.add(liste("telephones", Math.min(100, n))); s.add(liste("personnes", Math.min(100, 2 * n))); }
        r.add("sens", s);
    }
    static void entendre(BlockPos p, boolean son) { if (tic != null && avant != null && avant.blocs.contains(p)) if (son) bruits++; else secousses++; }

    // --- d'un univers à l'autre : seulement ceux de confiance, et seulement ces messages-là ---------------------------------------------------
    private static final Map<String, Deque<JsonObject>> COURRIER = new TreeMap<>(); private static final Set<String> TYPES = Set.of("fiche", "tic", "variante", "recu", "refus");
    /** Tic ne passe que si une porte est ouverte. Les nouvelles et les accusés passent toujours : c'est par eux qu'il n'y en a jamais deux. */
    private static boolean passe(String univers, JsonObject m) { String t = Univers.texte(m, "t", ""); return CONFIANCE.contains(univers) && TYPES.contains(t) && (!t.equals("tic") && !t.equals("variante") || ouvert && Toile.passages(serveur).stream().anyMatch(p -> p.univers().equals(univers))); }
    private static void envoyer(String univers, JsonObject m) { var v = Voisins.voisin(univers); if (v == null || !passe(univers, m)) return; byte[] b = m.toString().getBytes(StandardCharsets.UTF_8); if (b.length <= Voisins.CORPS_MAX) Voisins.plusTard(() -> { try { Voisins.demander(v, "/nid", b); } catch (Exception e) { /* sans accusé, il n'est jamais parti */ } }, 0); }
    static boolean recevoir(Voisins.Voisin v, JsonObject m) { if (ecoute == null || !passe(v.id, m)) return false; var f = COURRIER.computeIfAbsent(v.id, k -> new ArrayDeque<>()); if (f.size() >= 32) return false; f.add(m); return true; }

    // --- le montrer -------------------------------------------------------------------------------------------------------------------------
    private static final Set<UUID> VUS = new HashSet<>();
    private static void montrer(Lieu c) {
        Reseau.TicVu v = null; double loin = 0; JsonObject m = tic == null ? null : tic.montre;
        if (c != null && m != null && (c.j != null || c.a != null && c.a.vitrine != null)) {
            String[] h = Univers.texte(m, "heure", "0:0").split(":"); int min = 0; try { min = Integer.parseInt(h[0]) % 24 * 60 + Integer.parseInt(h[1]) % 60; } catch (RuntimeException e) { /* pas d'heure */ }
            JsonObject p = m.has("pos") && m.get("pos").isJsonObject() ? m.getAsJsonObject("pos") : new JsonObject(); String al = m.has("allure") ? m.get("allure").toString() : ""; var z = c.a == null ? null : c.a.vitrine;
            v = new Reseau.TicVu(c.j != null ? 3 : c.t != null ? 2 : 1, z == null ? BlockPos.ZERO : z.pos, z == null || z.pose == null ? new Pose("nid", 0, 0, 0, 0) : z.pose, c.t != null ? c.t.getId() : 0, z == null ? 0 : z.genre, min, m.has("sec") && m.get("sec").isJsonPrimitive() ? Math.floorMod(m.get("sec").getAsInt(), 60) : 0, court(Univers.texte(m, "humeur", "")), al.length() > 4096 ? "" : al, part(p, "x"), part(p, "y"), part(p, "z"), m.has("gros") && m.get("gros").isJsonPrimitive() ? Math.clamp(m.get("gros").getAsInt(), 1000, 2500) : 1000); loin = 64 * 64;
        }
        for (ServerPlayer j : serveur.getPlayerList().getPlayers()) { boolean le = v != null && (c.j != null ? c.j == j : j.level() == c.l && j.position().distanceToSqr(c.p) < loin) && j.connection.hasChannel(Reseau.TicVu.T); if (le) { PacketDistributor.sendToPlayer(j, v); VUS.add(j.getUUID()); } else if (VUS.remove(j.getUUID()) && j.connection.hasChannel(Reseau.TicVu.T)) PacketDistributor.sendToPlayer(j, Reseau.TicVu.RIEN); }
    }
    private static String court(String s) { return s.length() > 60 ? s.substring(0, 60) : s; }
    private static int part(JsonObject p, String k) { return (int) Math.clamp(Univers.nombre(p, k, 500, 1000), 0, 1000); }
    /** Le nid d'à côté s'est tu : on ne montre plus rien. */
    static void tour(MinecraftServer s) { if (tic != null && s.getTickCount() % 40 == 11 && System.currentTimeMillis() - dernier > 8000) { tic = null; montrer(null); } }

    // --- dire où on en est --------------------------------------------------------------------------------------------------------------------
    static String etat() {
        if (ecoute == null) return "Pas de nid à côté de ce serveur : Tic ne peut pas venir"; List<Lieu> t = tous(serveur); Set<Integer> n = Toile.dehors(); long r = t.stream().filter(x -> x.relie(n)).count();
        return (System.currentTimeMillis() - dernier > 20_000 ? "Le nid ne répond pas" : tic != null ? "Tic est ici" + (tic.lieu.isEmpty() ? "" : " : " + tic.lieu + (avant == null ? "" : " (" + Univers.nomDe(Acces.nom(avant.l)) + " " + BlockPos.containing(avant.p).toShortString() + ")")) : !ouvert ? "Fermé : Tic ne vient pas" : r > 0 ? "Tic peut venir" : "Aucun chemin depuis le vrai internet") + "\nAppareils à puce : " + t.size() + ", reliés au vrai internet : " + r + "\nUnivers où il peut aller par une porte : " + (CONFIANCE.isEmpty() ? "aucun" : String.join(", ", CONFIANCE));
    }
    /** Clic droit sur un nid. */
    static void dire(ServerPlayer j, BlockPos p) {
        Lieu c = null; for (Lieu x : tous(j.server)) if (x.blocs.contains(p) && x.l == j.level()) c = x; Set<Integer> net = Toile.dehors(); boolean la = c != null && tic != null && tic.lieu.equals(c.nom); boolean va = c != null && ecoute != null && ouvert;
        String m = la ? "Tic est ici" : ecoute == null ? "Aucun vrai nid à côté de ce serveur" : !ouvert ? "Les nids sont fermés ici" : c == null || c.nets.isEmpty() ? "Pas de réseau : il faut un câble, ou une antenne pas trop loin" : c.relie(net) ? "Relié au vrai internet : Tic peut venir" : "Relié, mais pas au vrai internet : il faut une grande antenne"; j.displayClientMessage(Component.literal(m).withColor(la || va && c.relie(net) ? 0x46BE78 : 0xFF9A3D), true);
    }
    /** Pour les bancs d'essai. */
    static String essai() { JsonObject o = new JsonObject(); o.addProperty("tic", tic == null ? "" : tic.lieu); o.addProperty("ici", tic != null); o.addProperty("demandes", demandes); JsonArray a = new JsonArray(); Set<Integer> n = Toile.dehors(); for (Lieu x : tous(serveur)) { JsonObject y = new JsonObject(); y.addProperty("nom", x.nom); y.addProperty("net", x.relie(n)); y.addProperty("relie", !x.nets.isEmpty()); a.add(y); } o.add("lieux", a); return o.toString(); }
    /** Pour les essais du mod : les appareils d'un monde. */
    static List<Appareil> appareils(ServerLevel l) { return Machines.de(l).machines.stream().map(m -> m.appareil).filter(Objects::nonNull).toList(); }
    private Nid() {}
}
