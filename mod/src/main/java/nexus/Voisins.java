package nexus;

import com.google.gson.*;
import com.sun.net.httpserver.*;
import java.io.*;
import java.net.*;
import java.net.http.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.security.*;
import java.time.Duration;
import java.util.*;
import java.util.concurrent.*;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import net.minecraft.nbt.*;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;
import org.slf4j.Logger;

/**
 * Les autres serveurs du multivers : voisins.json, à côté du monde, jamais dans git (il contient les clés).
 * {"port": 25830, "ecoute": "127.0.0.1", "voisins": {"neant": {"url": "http://127.0.0.1:25831", "cle": "64 caractères"}}}
 * Chaque demande et chaque réponse est signée avec la clé de la paire.
 */
public final class Voisins {
    private static final Logger JOURNAL = com.mojang.logging.LogUtils.getLogger();
    static final int CORPS_MAX = 262144;
    record Dim(String id, String nom, Set<String> entrer, int poids) {}
    static final class Voisin { final String id, url; final byte[] secret; /** Sa clé publique, s'il vient du multivers. */ final String cle; volatile String nom; volatile List<Dim> dims; volatile boolean joueurs; /** Depuis quand il répond. */ volatile long depuis; /** Il a scellé ses portes à notre univers : il le dit lui-même. */ volatile boolean ferme; /** Où un joueur s'y connecte. */ volatile String entree = ""; /** Sur invitation : on ne parle de lui à personne. */ volatile boolean prive; /** Quand il a dit adieu : une réponse partie avant ne le rallume pas. */ volatile long adieu; /** Ce n'est pas un Minecraft : une scène (Scenes). */ volatile boolean scene; /** Il veut bien un inventaire commun avec nous (Commun). */ volatile boolean commun; /** Il sait dire non à celui qui regarde chez lui par nous. */ volatile boolean relais; /** Il raconte ce qu'on y entend. */ volatile boolean sons; int rate; /** Ses derniers envois : 120 par minute au plus. */ long minute; int recus; /** La clé qui signe ses objets, dite par lui. */ private volatile String signe; String signe() { return cle != null ? cle : signe; } /** Des portes peuvent s'ouvrir entre nous. */ boolean passe() { return !ferme && !Sceau.banni(this); } Voisin(String i, String u, byte[] c, String k) { id = i; url = u; secret = c; cle = k; nom = i; } }
    private static final Map<String, Voisin> voisins = new ConcurrentHashMap<>();
    private static String publique = "";
    private static MinecraftServer serveur; private static HttpServer ecoute; private static HttpClient client; private static ScheduledExecutorService fil;
    private static final Map<String, Long> VUS = new ConcurrentHashMap<>();
    /** Pour les essais : couper ou perdre des réponses. */
    static volatile boolean perdreReponse;

    // quelqu'un qui n'en finit pas de parler ne bloque pas les autres
    static { System.setProperty("sun.net.httpserver.maxReqTime", "15"); System.setProperty("sun.net.httpserver.maxRspTime", "60"); }
    static void demarrer(MinecraftServer s) {
        serveur = s; Path f = Path.of(System.getProperty("nexus.voisins", "voisins.json")); Origine.demarrer(s); if (Univers.id().isEmpty()) return; boolean seul = !Files.exists(f); if (seul && Multivers.identite(s) == null) return;
        try {
            JsonObject o = seul ? JsonParser.parseString("{\"port\":0,\"voisins\":{}}").getAsJsonObject() : Multivers.lire(f); Map<String, Voisin> m = new LinkedHashMap<>();
            for (var e : o.getAsJsonObject("voisins").entrySet()) { JsonObject v = e.getValue().getAsJsonObject(); String c = v.get("cle").getAsString(); if (c.length() < 32 || e.getKey().equals(Univers.id())) throw new IllegalStateException("voisin " + e.getKey() + " : clé trop courte, ou c'est nous"); m.put(e.getKey(), new Voisin(e.getKey(), v.get("url").getAsString().replaceAll("/+$", ""), c.getBytes(StandardCharsets.UTF_8), null)); }
            publique = o.has("public") ? o.get("public").getAsString() : ""; if (!publique.isEmpty() && !publique.matches("[^:/\\s]+:\\d{1,5}")) throw new IllegalStateException("public : « adresse:port »");
            voisins.clear(); voisins.putAll(m); client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(4)).followRedirects(HttpClient.Redirect.NEVER).build();
            fil = Executors.newScheduledThreadPool(2, x -> { Thread t = new Thread(x, "nexus-voisins"); t.setDaemon(true); return t; });
            ecoute = HttpServer.create(new InetSocketAddress(o.has("ecoute") ? o.get("ecoute").getAsString() : "127.0.0.1", o.get("port").getAsInt()), 16);
            ecoute.setExecutor(Executors.newFixedThreadPool(8, x -> { Thread t = new Thread(x, "nexus-ecoute"); t.setDaemon(true); return t; }));
            ecoute.createContext("/", Voisins::repondre); ecoute.start();
            for (Voisin v : m.values()) fil.scheduleWithFixedDelay(() -> regarder(v), 0, 10, TimeUnit.SECONDS);
            JOURNAL.info("Multivers : {} écoute, voisins {}", Univers.id(), m.keySet()); Multivers.demarrer(s, ecoute.getAddress().getPort());
        } catch (IOException | RuntimeException e) { throw new IllegalStateException("voisins.json : " + e.getMessage(), e); }
    }
    static void arreter() { Multivers.adieu(); if (ecoute != null) ecoute.stop(0); if (fil != null) fil.shutdownNow(); ecoute = null; fil = null; voisins.clear(); Multivers.arreter(); }
    /** Un univers rencontré en route. On prend de ses nouvelles ; éteint, de moins en moins souvent. */
    static void ajouter(Voisin v) { voisins.put(v.id, v); suivre(v); }
    private static void suivre(Voisin v) { Thread.ofVirtual().start(() -> { while (voisins.get(v.id) == v) { regarder(v); v.rate = v.dims != null ? 0 : v.rate + 1; try { Thread.sleep(Math.min(300, 10L << Math.min(v.rate, 5)) * 1000); } catch (InterruptedException e) { return; } } }); }
    static void retirer(String id) { voisins.remove(id); }
    static Voisin parCle(String c) { for (Voisin v : voisins.values()) if (c.equals(v.cle)) return v; return null; }
    static Voisin parSignature(String c) { for (Voisin v : voisins.values()) if (c.equals(v.signe())) return v; return null; }
    static Voisin voisin(String id) { return voisins.get(id); }
    /** Où un joueur peut se connecter ici (« public » dans voisins.json, et accepts-transfers=true), ou vide. */
    static String adresse() { return serveur != null && serveur.acceptsTransfers() && !publique.isEmpty() ? publique : Multivers.entree(); }
    static Collection<Voisin> tous() { return voisins.values(); }
    static void plusTard(Runnable r, long s) { if (fil != null) try { fil.schedule(r, s, TimeUnit.SECONDS); } catch (RejectedExecutionException e) { /* le serveur s'arrête : le journal reprendra */ } }

    static String nom(Adresse a) {
        if (a.ici()) return Univers.nomDe(a.dimension());
        Voisin v = voisins.get(a.univers()); if (v != null && v.dims != null) for (Dim d : v.dims) if (d.id.equals(a.dimension())) return d.nom; return a.dimension();
    }
    static String refus(Adresse a, String sorte) {
        Voisin v = voisins.get(a.univers()); if (v == null) return "Univers inconnu"; List<Dim> l = v.dims; if (l == null) return v.nom + " ne répond pas"; if (!v.passe()) return v.ferme ? v.nom + " a scellé ses portes" : "Un sceau ferme la route vers " + v.nom;
        for (Dim d : l) if (d.id.equals(a.dimension())) return d.entrer.contains(sorte) ? null : "Seule la tablette mène là-bas"; return "Cette dimension n'existe pas";
    }
    static void regarder(Voisin v) {
        long avant = System.nanoTime(); try {
            JsonObject nous = new JsonObject(); nous.addProperty("cle", Origine.publique()); Reponse r = demander(v, "/etat", nous.toString().getBytes(StandardCharsets.UTF_8)); if (r.code != 200) { v.dims = null; return; }
            JsonObject o = JsonParser.parseString(r.texte).getAsJsonObject(); List<Dim> l = new ArrayList<>(); Set<String> c = new HashSet<>(); o.getAsJsonArray("capacites").forEach(x -> c.add(x.getAsString()));
            boolean sc = c.contains(Scenes.CAPACITE) && !c.contains("voyageur@1"); if (!sc && !c.contains("voyageur@1")) { v.dims = null; return; } v.scene = sc; v.relais = c.contains("relais@1"); v.sons = c.contains("sons@1");
            for (JsonElement e : o.getAsJsonArray("dimensions")) { if (l.size() >= 64) break; JsonObject d = e.getAsJsonObject(); Set<String> s = new HashSet<>(); d.getAsJsonArray("entrer").forEach(x -> s.add(x.getAsString())); l.add(new Dim(d.get("id").getAsString(), Multivers.propre(d.get("nom").getAsString(), "?"), s, d.has("poids") ? Math.clamp(d.get("poids").getAsInt(), 0, 3) : Poids.INCONNU)); }
            v.nom = Multivers.propre(o.get("nom").getAsString(), v.id); v.prive = o.has("prive") && o.get("prive").getAsBoolean(); if (o.has("cle") && Lien.cleBonne(o.get("cle").getAsString())) v.signe = o.get("cle").getAsString(); v.joueurs = c.contains("chacun@1") && o.has("joueurs") && o.get("joueurs").getAsBoolean(); v.entree = o.has("entree") && o.get("entree").getAsString().length() <= 100 && o.get("entree").getAsString().startsWith("scene:") == sc ? o.get("entree").getAsString() : ""; boolean f = o.has("ferme") && o.get("ferme").getAsBoolean(), neuf = f != v.ferme; v.ferme = f; boolean cm = o.has("commun") && o.get("commun").getAsBoolean(), revu = v.dims == null || cm != v.commun; v.commun = cm; if (v.dims == null) v.depuis = System.currentTimeMillis(); v.dims = List.copyOf(l); if (revu) Commun.regler(); if (v.adieu - avant > 0 && v.adieu != 0) v.dims = null; if (neuf) { Toile.changer(); if (f) serveur.execute(() -> Passager.renvoyer(v, "Ton univers a scellé ses portes à celui-ci")); } if (v.cle != null) Multivers.nommer(v.cle, v.nom);
        } catch (Exception e) { v.dims = null; }
    }

    // --- le courrier signé --------------------------------------------------------------------------------------------
    record Reponse(int code, String texte) {}
    /** ConnectException : rien n'est parti. Toute autre erreur : on ne sait pas si l'autre a reçu. */
    static Reponse demander(Voisin v, String chemin, byte[] corps) throws IOException, InterruptedException {
        String t = Long.toString(System.currentTimeMillis()), n = UUID.randomUUID().toString();
        var q = HttpRequest.newBuilder(URI.create(v.url + chemin)).timeout(Duration.ofSeconds(12)).header("X-Nexus-De", Univers.id()).header("X-Nexus-Heure", t).header("X-Nexus-Numero", n).header("X-Nexus-Cle", Multivers.publique()).header("X-Nexus-Signe", signer(v.secret, chemin, t, n, Univers.id(), v.cle == null ? v.id : v.cle, corps)).POST(HttpRequest.BodyPublishers.ofByteArray(corps)).build();
        var r = client.send(q, HttpResponse.BodyHandlers.ofInputStream()); byte[] b; try (InputStream i = r.body()) { b = i.readNBytes(CORPS_MAX + 1); }
        if (!egal(r.headers().firstValue("X-Nexus-Signe").orElse(""), signer(v.secret, "reponse", Integer.toString(r.statusCode()), n, v.cle == null ? v.id : v.cle, Univers.id(), b))) throw new IOException("réponse mal signée (" + r.statusCode() + ")");
        return new Reponse(r.statusCode(), new String(b, StandardCharsets.UTF_8));
    }
    private static String signer(byte[] cle, String quoi, String heure, String n, String de, String a, byte[] corps) {
        try { Mac m = Mac.getInstance("HmacSHA256"); m.init(new SecretKeySpec(cle, "HmacSHA256")); m.update((quoi + "\n" + heure + "\n" + n + "\n" + de + "\n" + a + "\n").getBytes(StandardCharsets.UTF_8)); return HexFormat.of().formatHex(m.doFinal(corps)); }
        catch (GeneralSecurityException e) { throw new IllegalStateException(e); }
    }
    /** Un mot qu'un univers confie à un joueur pour nous : signé pour cette traversée-là, il y a moins de deux minutes. */
    static boolean scelle(Voisin v, String heure, String numero, String corps, String sceau) { return heure.matches("\\d{1,15}") && Math.abs(System.currentTimeMillis() - Long.parseLong(heure)) < 120_000 && egal(sceau, signer(v.secret, "issue", heure, numero, v.cle == null ? v.id : v.cle, Univers.id(), corps.getBytes(StandardCharsets.UTF_8))); }
    private static boolean egal(String a, String b) { return MessageDigest.isEqual(a.getBytes(StandardCharsets.UTF_8), b.getBytes(StandardCharsets.UTF_8)); }
    private static void repondre(HttpExchange x) {
        try (x) {
            var h = x.getRequestHeaders(); String de = Objects.requireNonNullElse(h.getFirst("X-Nexus-De"), ""), t = Objects.requireNonNullElse(h.getFirst("X-Nexus-Heure"), ""), n = Objects.requireNonNullElse(h.getFirst("X-Nexus-Numero"), ""), chemin = x.getRequestURI().getPath();
            String cle = Objects.requireNonNullElse(h.getFirst("X-Nexus-Cle"), ""); byte[] b = x.getRequestBody().readNBytes(CORPS_MAX + 1); long ici = System.currentTimeMillis();
            // un voisin de voisins.json signe avec notre nom ; un univers du multivers, avec notre clé
            Voisin la = voisins.get(de); if (la != null && la.cle != null && !la.cle.equals(cle)) la = null; boolean juste = b.length <= CORPS_MAX && t.matches("\\d{1,15}") && n.length() == 36; String s = Objects.requireNonNullElse(h.getFirst("X-Nexus-Signe"), "");
            Voisin v = la != null || !juste ? la : Multivers.appel(cle, de, chemin.equals("/etat") ? b : new byte[0], k -> egal(s, signer(k, chemin, t, n, de, Multivers.publique(), b))); String nous = v == null || v.cle == null ? Univers.id() : Multivers.publique();
            boolean bon = v != null && b.length <= CORPS_MAX && t.matches("\\d{1,15}") && n.length() == 36 && Math.abs(ici - Long.parseLong(t)) < 120_000 && egal(Objects.requireNonNullElse(h.getFirst("X-Nexus-Signe"), ""), signer(v.secret, chemin, t, n, de, nous, b));
            VUS.values().removeIf(z -> ici - z > 300_000);
            if (!bon || VUS.putIfAbsent(n, ici) != null) { x.sendResponseHeaders(403, -1); return; }
            if (v.dims == null && chemin.equals("/etat")) { Voisin lui = v; Thread.ofVirtual().start(() -> regarder(lui)); } // il se rallume : on n'attend pas notre tour
            Reponse r;
            try { r = switch (chemin) { case "/etat" -> new Reponse(200, etat(v)); case "/connus" -> Multivers.connus(b); case "/adieu" -> { v.adieu = System.nanoTime(); v.dims = null; yield new Reponse(200, "ok"); } case "/voyageur" -> Voyage.recevoir(serveur, v, b); case "/porte" -> porte(b, v); case "/attendu" -> attendu(b, v); case "/fermer" -> { Porte.fermerPaire(UUID.fromString(new String(b, StandardCharsets.UTF_8)), de); yield new Reponse(200, "ok"); } case "/vue" -> vue(b, v); case "/sons" -> sons(b, v); case "/toile" -> toile(b, v); case "/nid" -> nid(b, v); case "/ancien" -> Anciens.repondre(b); case "/commun" -> Commun.repondre(v, b); case "/apparences" -> apparences(b); case "/disque" -> Demenage.repondre(b); default -> new Reponse(404, "?"); }; }
            catch (Exception e) { JOURNAL.warn("Voisin {} : {} en échec", de, chemin, e); r = new Reponse(500, "erreur"); }
            if (perdreReponse && chemin.equals("/voyageur")) return;
            byte[] o = r.texte.getBytes(StandardCharsets.UTF_8); x.getResponseHeaders().set("X-Nexus-Signe", signer(v.secret, "reponse", Integer.toString(r.code), n, nous, de, o)); x.sendResponseHeaders(r.code, o.length == 0 ? -1 : o.length); if (o.length > 0) x.getResponseBody().write(o);
        } catch (IOException e) { JOURNAL.debug("Voisin parti", e); }
    }
    // --- la liste blanche ne connaît pas les voyageurs --------------------------------------------------------------------------
    /** Qui est devant une porte qui mène ici, et jusqu'à quand on l'attend (ms). */ private static final Map<UUID, Long> ATTENDUS = new ConcurrentHashMap<>();
    /** Chez nous : qui on a annoncé là-bas, et quand. */ private static final Map<String, Long> ANNONCES = new ConcurrentHashMap<>();
    private static final long ATTENTE = 600_000;
    private static Reponse attendu(byte[] b, Voisin v) {
        if (!v.passe()) return new Reponse(403, "scellé"); long t = System.currentTimeMillis(); ATTENDUS.values().removeIf(x -> x < t); if (ATTENDUS.size() >= 1024) return new Reponse(429, "trop de monde"); ATTENDUS.put(UUID.fromString(new String(b, StandardCharsets.UTF_8)), t + ATTENTE); return new Reponse(200, "ok");
    }
    /** Un serveur qui a une liste blanche et qui laisse passer les visiteurs : celui-ci arrive par une porte, son univers vient de le dire (mixin/VisiteursMixin). */
    public static boolean attendu(UUID j) { Long t = ATTENDUS.get(j); return t != null && t > System.currentTimeMillis() && Multivers.visiteurs(serveur); }
    /** Un monde solo sur invitation : on n'y entre que par la porte d'un univers invité. */
    public static boolean refuse(MinecraftServer s, com.mojang.authlib.GameProfile p) { if (!Multivers.prive() || s.isDedicatedServer() || s.isSingleplayerOwner(p)) return false; Long t = ATTENDUS.get(p.getId()); return t == null || t < System.currentTimeMillis(); }
    /** Il s'approche d'une porte : on le dit en face, puis son jeu peut s'y connecter d'avance. Un univers qui ne sait pas l'entendre répond non, et sa liste blanche décide seule. */
    static void annoncer(Voisin v, UUID j, Runnable apres) {
        String k = v.id + " " + j; long t = System.currentTimeMillis(); ANNONCES.values().removeIf(x -> t - x > ATTENTE / 2); if (ANNONCES.putIfAbsent(k, t) != null) { apres.run(); return; } MinecraftServer s = serveur;
        Thread.ofVirtual().start(() -> { try { demander(v, "/attendu", j.toString().getBytes(StandardCharsets.UTF_8)); } catch (Exception e) { ANNONCES.remove(k); } s.execute(apres); });
    }
    private static String etat(Voisin v) {
        JsonObject o = new JsonObject(); o.addProperty("id", Univers.id()); o.addProperty("nom", Univers.nom()); JsonArray c = new JsonArray(); Univers.CAPACITES.forEach(c::add); o.add("capacites", c); o.addProperty("joueurs", !adresse().isEmpty()); o.addProperty("entree", adresse()); if (Multivers.prive()) o.addProperty("prive", true); if (Sceau.banni(v)) o.addProperty("ferme", true); if (Echanges.de(v.id).synchroniser()) o.addProperty("commun", true); if (!Origine.publique().isEmpty()) o.addProperty("cle", Origine.publique()); JsonArray l = new JsonArray();
        for (ServerLevel w : serveur.getAllLevels()) { if (Miroir.cache(Acces.nom(w))) continue; JsonObject d = new JsonObject(); String i = Acces.nom(w); d.addProperty("id", i); d.addProperty("nom", Univers.nomDe(i)); JsonArray s = new JsonArray(); for (String k : List.of(Acces.SIMPLE, Acces.TABLETTE, Acces.COULOIR)) if (Acces.entrer(i, k)) s.add(k); d.addProperty("poids", Poids.de(w)); d.add("entrer", s); l.add(d); }
        o.add("dimensions", l); JsonObject z = Visites.etat(serveur); if (z != null && !Sceau.banni(v)) { c.add(Visites.CAPACITE); o.add("visite", z); } return o.toString();
    }
    // --- préparer l'autre côté : les apparences de ses pièces arrivent pendant que la porte est ouverte ------------------------
    /** Va chercher les apparences que ce voisin a, puis les donne aux joueurs près de la porte. */
    static void preparer(Adresse a, java.util.function.Consumer<Map<String, byte[]>> pour) {
        Voisin v = voisins.get(a.univers()); if (v == null || fil == null) return;
        plusTard(() -> { try {
            Map<String, byte[]> tout = new LinkedHashMap<>();
            for (int tour = 0; tour < 16; tour++) {
                JsonArray ai = new JsonArray(); tout.keySet().forEach(ai::add); Reponse r = demander(v, "/apparences", ai.toString().getBytes(StandardCharsets.UTF_8)); if (r.code != 200) break; JsonObject o = JsonParser.parseString(r.texte).getAsJsonObject();
                for (var e : o.getAsJsonObject("ici").entrySet()) { byte[] b = Base64.getDecoder().decode(e.getValue().getAsString()); if (b.length > Univers.APPARENCE_MAX || !Univers.empreinte(b).equals(e.getKey())) throw new IOException("apparence fausse"); tout.put(e.getKey(), b); }
                if (!o.get("suite").getAsBoolean()) break;
            }
            serveur.execute(() -> pour.accept(tout));
        } catch (Exception e) { JOURNAL.info("Pas de préchargement depuis {} : {}", v.id, e.toString()); } }, 0);
    }
    // --- la vue d'une porte vers une autre machine (Miroir) ------------------------------------------------------------------
    /** `par` : non pas ce qu'il y a là, mais ce que montre cette porte-là, ouverte tout près (docs/PORTES.md). */
    static void voir(Adresse a, UUID par, java.util.function.Consumer<CompoundTag> pour) {
        Voisin v = voisins.get(a.univers()); if (v == null || v.dims == null || fil == null) return;
        Thread.ofVirtual().start(() -> { try { CompoundTag q = (CompoundTag) Adresse.CODEC.encodeStart(NbtOps.INSTANCE, a).getOrThrow(); if (par != null) q.putUUID("par", par); Reponse r = demander(v, "/vue", octets(q)); if (r.code != 200) return; CompoundTag t = lire(Base64.getDecoder().decode(r.texte)); MinecraftServer s = serveur; if (s != null) s.execute(() -> pour.accept(t)); } catch (Exception e) { JOURNAL.info("Pas de vue depuis {} : {}", v.id, e.toString()); } });
    }
    private static Reponse vue(byte[] b, Voisin v) throws Exception {
        CompoundTag q = lire(b); Adresse a = Adresse.CODEC.parse(NbtOps.INSTANCE, q).getOrThrow(); if (q.hasUUID("par")) return parLaPorte(a, q.getUUID("par"), v);
        // il regarde pour un autre : chez nous, c'est cet autre qui doit avoir le droit
        if (q.contains("pour") && Sceau.banni(q.getString("pour"))) return new Reponse(409, "scellé"); return prendre(a, v, false);
    }
    private static Reponse prendre(Adresse a, Voisin v, boolean sur) throws Exception {
        byte[] o = serveur.submit(() -> { ServerLevel l = a.bonne() && v.passe() && (sur || atteignable(a, v)) ? serveur.getLevel(a.cle()) : null; try { return l == null || Miroir.cache(a.dimension()) || !Acces.entrer(a.dimension(), Acces.TABLETTE) ? new byte[0] : Miroir.prendre(l, a); } catch (IOException e) { throw new CompletionException(e); } }).get(10, TimeUnit.SECONDS);
        return o.length == 0 || o.length * 4L / 3 > CORPS_MAX - 8 ? new Reponse(409, "pas de vue") : new Reponse(200, Base64.getEncoder().encodeToString(o));
    }
    /** Ce que montre une de nos portes, à un univers qui la voit par la sienne. Seulement une porte ouverte, qu'il voit vraiment ; et au-delà de nous, l'univers montré décide, en sachant pour qui. Personne ne s'y connecte. */
    private static Reponse parLaPorte(Adresse a, UUID par, Voisin v) throws Exception {
        Adresse w = serveur.submit(() -> { ServerLevel l = a.bonne() && v.passe() && atteignable(a, v) ? serveur.getLevel(a.cle()) : null; return l == null || Miroir.cache(a.dimension()) || !Acces.entrer(a.dimension(), Acces.TABLETTE) || !(l.getEntity(par) instanceof Porte p) || !Porte.vues(l, Porte.arrivee(l, a), null, Integer.MAX_VALUE).contains(p) || Porte.refus(l, p.sorte(), p.vers()) != null ? null : p.vers(); }).get(10, TimeUnit.SECONDS);
        if (w == null) return new Reponse(409, "pas de porte"); if (w.ici()) return prendre(w, v, true);
        if (w.univers().equals(v.id)) { CompoundTag t = new CompoundTag(); t.put("chez", Adresse.CODEC.encodeStart(NbtOps.INSTANCE, new Adresse("", w.dimension(), w.x(), w.y(), w.z(), w.moment())).getOrThrow()); return new Reponse(200, Base64.getEncoder().encodeToString(octets(t))); }
        Voisin c = voisins.get(w.univers()); if (c == null || c.dims == null || c.scene || !c.relais || !c.passe()) return new Reponse(409, "pas de vue par ici");
        CompoundTag q = (CompoundTag) Adresse.CODEC.encodeStart(NbtOps.INSTANCE, w).getOrThrow(); q.putString("pour", Objects.requireNonNullElse(v.signe(), "")); Reponse r = demander(c, "/vue", octets(q)); return r.code == 200 ? r : new Reponse(409, "pas de vue");
    }
    // --- ce qu'on entend par une porte vers une autre machine (Bruits) ----------------------------------------------------------
    /** null : il ne répond pas, ou ne sait pas raconter ses sons. */
    static void ecouter(Adresse a, long depuis, java.util.function.Consumer<CompoundTag> pour) {
        Voisin v = voisins.get(a.univers()); MinecraftServer s = serveur; if (v == null || v.dims == null || !v.sons || s == null) { pour.accept(null); return; }
        Thread.ofVirtual().start(() -> { CompoundTag t = null; try { CompoundTag q = (CompoundTag) Adresse.CODEC.encodeStart(NbtOps.INSTANCE, a).getOrThrow(); q.putLong("depuis", depuis); Reponse r = demander(v, "/sons", octets(q)); if (r.code == 200) t = lire(Base64.getDecoder().decode(r.texte)); } catch (Exception e) { JOURNAL.debug("Rien entendu de {}", v.id, e); } CompoundTag o = t; s.execute(() -> pour.accept(o)); });
    }
    private static Reponse sons(byte[] b, Voisin v) throws Exception {
        CompoundTag q = lire(b); Adresse a = Adresse.CODEC.parse(NbtOps.INSTANCE, q).getOrThrow(); long n = q.getLong("depuis");
        CompoundTag o = serveur.submit(() -> { ServerLevel l = a.bonne() && v.passe() && atteignable(a, v) ? serveur.getLevel(a.cle()) : null; return l == null || Miroir.cache(a.dimension()) || !Acces.entrer(a.dimension(), Acces.TABLETTE) || !l.hasChunkAt(net.minecraft.core.BlockPos.containing(a.x(), 0, a.z())) ? null : Bruits.dire(l, a, n); }).get(10, TimeUnit.SECONDS);
        return o == null ? new Reponse(409, "rien") : new Reponse(200, Base64.getEncoder().encodeToString(octets(o)));
    }
    /** Un univers venu par la liaison arrive près du point de départ, ou d'une porte ouverte vers lui : il ne regarde pas partout, et ne fait pas naître du terrain au loin. */
    static boolean atteignable(Adresse a, Voisin v) {
        if (v.cle == null) return true; ServerLevel l = serveur.getLevel(a.cle()); if (l == null) return false;
        var p = l.getSharedSpawnPos(); return Math.abs(a.x() - p.getX()) <= 512 && Math.abs(a.z() - p.getZ()) <= 512 || Porte.pres(l, a, v.id);
    }
    /** Ce qui arrive d'un autre univers : pourquoi non, ou null. `chezLui` : un joueur parti d'ici, qui revient. */
    static String trop(Voisin v, Adresse a, boolean chezLui) {
        if (v == null) return null; if (!chezLui && Sceau.banni(v)) return "un sceau ferme cet univers au tien"; if (v.cle == null) return null; long m = System.currentTimeMillis() / 60_000; if (v.minute != m) { v.minute = m; v.recus = 0; } if (++v.recus > 120) return "trop d'un coup, attends une minute";
        return chezLui || atteignable(a, v) ? null : "trop loin du point de départ de cet univers";
    }
    /** Le réseau du jeu, de part et d'autre d'une porte ouverte (Toile). */
    private static Reponse toile(byte[] b, Voisin v) throws Exception { JsonObject o = JsonParser.parseString(new String(b, StandardCharsets.UTF_8)).getAsJsonObject(), r = serveur.submit(() -> Toile.repondre(serveur, v, o)).get(10, TimeUnit.SECONDS); return r == null ? new Reponse(409, "pas de porte entre nous ici") : new Reponse(200, r.toString()); }
    /** Le courrier des nids de Tic (Nid). */
    private static Reponse nid(byte[] b, Voisin v) throws Exception { JsonObject o = JsonParser.parseString(new String(b, StandardCharsets.UTF_8)).getAsJsonObject(); return serveur.submit(() -> Nid.recevoir(v, o)).get(10, TimeUnit.SECONDS) ? new Reponse(200, "ok") : new Reponse(409, "non"); }
    private static Reponse apparences(byte[] b) throws Exception {
        Set<String> a = new HashSet<>(); JsonParser.parseString(new String(b, StandardCharsets.UTF_8)).getAsJsonArray().forEach(x -> a.add(x.getAsString()));
        return serveur.submit(() -> { JsonObject o = new JsonObject(), l = new JsonObject(); int n = 0; boolean suite = false; for (var e : Univers.apparences().entrySet()) { if (a.contains(e.getKey())) continue; if (n + e.getValue().length > 140_000) { suite = true; break; } n += e.getValue().length; l.addProperty(e.getKey(), Base64.getEncoder().encodeToString(e.getValue())); } o.add("ici", l); o.addProperty("suite", suite); return new Reponse(200, o.toString()); }).get(10, TimeUnit.SECONDS);
    }
    static byte[] octets(CompoundTag t) throws IOException { var o = new ByteArrayOutputStream(); NbtIo.writeCompressed(t, o); return o.toByteArray(); }
    static CompoundTag lire(byte[] b) throws IOException { return NbtIo.readCompressed(new ByteArrayInputStream(b), NbtAccounter.create(2_097_152)); }

    /** La tablette ouvre aussi le double de sa porte chez le voisin, pour pouvoir revenir. */
    static void doubler(Adresse vers, Adresse retour, UUID paire, long fin, float yaw) { doubler(vers, retour, paire, fin, yaw, null); }
    /** Le double d'une faille : le même contour. */
    static void fendre(Adresse vers, Adresse retour, UUID paire, long fin, float yaw, String forme) { doubler(vers, retour, paire, fin, yaw, null, forme); }
    /** Le double d'un portail électrique : son cadre, sa taille, combien de ticks il tiendra (0 : longtemps). */
    record Double(net.minecraft.core.BlockPos cadre, int w, int h, long tient) {}
    /** `d` : c'est un portail électrique ; redit toutes les 10 s tant qu'il tient. */
    static void doubler(Adresse vers, Adresse retour, UUID paire, long fin, float yaw, Double d) { doubler(vers, retour, paire, fin, yaw, d, ""); }
    private static void doubler(Adresse vers, Adresse retour, UUID paire, long fin, float yaw, Double d, String forme) {
        Voisin v = voisins.get(vers.univers()); if (v == null || fil == null) return;
        CompoundTag t = new CompoundTag(); t.put("vers", Adresse.CODEC.encodeStart(NbtOps.INSTANCE, vers).getOrThrow()); t.put("retour", Adresse.CODEC.encodeStart(NbtOps.INSTANCE, retour).getOrThrow()); t.putUUID("paire", paire); t.putFloat("yaw", yaw); t.putLong("reste", fin - System.currentTimeMillis()); if (!forme.isEmpty()) t.putString("forme", forme); if (d != null) { t.putLong("pupitre", d.cadre.asLong()); t.putInt("w", d.w); t.putInt("h", d.h); t.putLong("tient", d.tient); }
        fil.execute(() -> { try { demander(v, "/porte", octets(t)); } catch (Exception e) { JOURNAL.info("Porte de retour chez {} pas ouverte : {}", v.id, e.toString()); } });
    }
    /** Le double fermé à la main se ferme chez le voisin. On redit jusqu'à ce qu'il réponde, ou que l'heure de fin s'en charge. */
    static void fermerPaire(String univers, UUID paire, long fin) {
        Voisin v = voisins.get(univers); if (v == null || System.currentTimeMillis() >= fin) return;
        plusTard(() -> { try { demander(v, "/fermer", paire.toString().getBytes(StandardCharsets.UTF_8)); } catch (Exception e) { plusTard(() -> fermerPaire(univers, paire, fin), 3); } }, 0);
    }
    private static Reponse porte(byte[] b, Voisin v) throws Exception {
        CompoundTag t = lire(b); Adresse vers = Adresse.CODEC.parse(NbtOps.INSTANCE, t.get("vers")).getOrThrow(), retour = Adresse.CODEC.parse(NbtOps.INSTANCE, t.get("retour")).getOrThrow();
        UUID paire = t.hasUUID("paire") ? t.getUUID("paire") : null;
        return serveur.submit(() -> {
            if (Sceau.banni(v)) return new Reponse(409, "scellé"); if (Couloirs.garde(serveur, vers.dimension(), vers.x(), vers.z(), Acces.TABLETTE) != null) return new Reponse(409, "gardé"); if (v.cle != null && (!retour.univers().equals(v.id) || !vers.bonne() || !atteignable(vers, v) || !Porte.peuEncore(serveur, v.id, paire))) return new Reponse(409, "trop de portes");
            ServerLevel l = vers.bonne() ? serveur.getLevel(vers.cle()) : null; boolean grand = t.contains("pupitre"); if (l == null || !Acces.entrer(vers.dimension(), grand ? Acces.SIMPLE : Acces.TABLETTE)) return new Reponse(409, "refusé");
            if (grand) {
                float yaw = Math.abs(net.minecraft.util.Mth.wrapDegrees(t.getFloat("yaw"))) > 45 ? 90 : 0; Vec3 la = Porte.arrivee(l, vers); int w = t.contains("w") ? Math.clamp(t.getInt("w"), 1, Cadre.MAX) : 3, h = t.contains("h") ? Math.clamp(t.getInt("h"), Cadre.HAUT, Cadre.MAX) : 3; int[] d = Porte.place(l, la, yaw == 0, w, h);
                Porte.portail(l, la, yaw, retour, paire, net.minecraft.core.BlockPos.of(t.getLong("pupitre")), false, Math.max(1, t.getLong("reste")), d[0], d[1]); Porte.annoncer(paire, t.getLong("tient")); return new Reponse(200, "ok");
            }
            String forme = t.getString("forme"); if (!forme.isEmpty() && nexus.scene.Contour.lire(forme) != null) { if (Failles.interdite(l, vers.x(), vers.z()) || Porte.refus(l, Acces.TABLETTE, retour) != null) return new Reponse(409, "pas de faille ici"); return Porte.faille(l, Porte.arrivee(l, vers), Float.isFinite(t.getFloat("yaw")) ? t.getFloat("yaw") : 0, retour, forme, paire, null, 1, Math.clamp(t.getLong("reste"), 0, Failles.DUREE)) != null ? new Reponse(200, "ok") : new Reponse(409, "refusé"); }
            return Porte.ouvrir(l, Porte.arrivee(l, vers), Float.isFinite(t.getFloat("yaw")) ? t.getFloat("yaw") : 0, Acces.TABLETTE, retour, t.hasUUID("paire") ? t.getUUID("paire") : null, t.contains("reste") ? t.getLong("reste") : Porte.DUREE * 50L) != null ? new Reponse(200, "ok") : new Reponse(409, "refusé");
        }).get(10, TimeUnit.SECONDS);
    }
    private Voisins() {}
}
