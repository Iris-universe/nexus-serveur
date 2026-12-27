package nexus;

import com.google.gson.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.storage.LevelResource;

/**
 * Un univers ouvert au multivers, sans serveur au milieu ni code : son identité est sa clé publique, les machines se parlent en direct (voir Lien).
 *   MONDE/nexus_multivers.json   {id, nom, cle (nom du fichier de clé), publique, ouvert, relais}
 *   nexus/cles/…                 les clés privées, hors du monde
 *   nexus/connus.json            les univers déjà rencontrés, par clé ; le premier qui porte un nom le garde
 * On trouve les autres dans un tableau commun, posé dans le réseau distribué de BitTorrent (personne ne le tient), puis de proche en proche : chaque univers dit lesquels il connaît.
 * Ouvert, c'est ouvert : on vient et on repart, comme entre deux serveurs qui se connaissent ; chaque univers garde ses objets et l'inventaire de chacun. Fermé, personne n'entre.
 */
public final class Multivers {
    private static final org.slf4j.Logger JOURNAL = com.mojang.logging.LogUtils.getLogger();
    private static final int MAX = 128, PARTAGE = 48; private static final Path CONNUS = Path.of("nexus", "connus.json");
    private static MinecraftServer serveur; private static volatile Lien lien; private static volatile String publique = "", mot = ""; private static final JsonObject connus = new JsonObject();
    /** Sur invitation : son code, et les clés qui l'ont montré. */ private static volatile String code; private static final Set<String> invites = ConcurrentHashMap.newKeySet();
    private static final Map<String, Object> EN_COURS = new ConcurrentHashMap<>();

    private static Path fichier(MinecraftServer s) { return s.getWorldPath(LevelResource.ROOT).resolve("nexus_multivers.json"); }
    static JsonObject lire(Path p) { if (!Files.exists(p)) return new JsonObject(); try (Reader r = Files.newBufferedReader(p)) { return JsonParser.parseReader(r).getAsJsonObject(); } catch (IOException e) { throw new UncheckedIOException(e); } }
    private static void ecrire(Path p, JsonObject o) { try { p = p.toAbsolutePath(); Files.createDirectories(p.getParent()); Voyage.ecrire(p, new GsonBuilder().setPrettyPrinting().create().toJson(o).getBytes(StandardCharsets.UTF_8)); } catch (IOException e) { throw new UncheckedIOException(e); } }
    /** Le nom d'un monde ouvert qui n'a pas de dossier d'univers. */
    static String[] identite(MinecraftServer s) { JsonObject o = s == null ? new JsonObject() : lire(fichier(s)); return o.has("id") ? new String[]{o.get("id").getAsString(), o.get("nom").getAsString()} : null; }
    /** Le fichier de la clé privée de cet univers, créée la première fois. Le monde n'en garde que le nom. */
    static synchronized Path cle(MinecraftServer s) throws IOException {
        JsonObject o = lire(fichier(s)); Path d = Path.of("nexus", "cles"); if (o.has("cle")) return d.resolve(o.get("cle").getAsString());
        String f = UUID.randomUUID() + ".cle"; o.addProperty("publique", Origine.neuve(d.resolve(f))); o.addProperty("cle", f); ecrire(fichier(s), o); return d.resolve(f);
    }
    public static boolean ouvert() { return lien != null; }
    public static String mot() { return mot; }
    public static boolean prive() { return lien != null && code != null; }
    /** Ce qu'on donne à quelqu'un pour qu'il vienne : la clé, et le code si on est sur invitation. */
    public static String invitation() { return lien == null ? "" : "nexus-" + publique + (code == null ? "" : "-" + code); }
    private static Path fCode(JsonObject o) { return Path.of("nexus", "cles", o.get("cle").getAsString() + ".code"); }
    /** Hors du monde, comme la clé : donner son monde ne donne pas ses invitations. */
    private static String code(JsonObject o) throws IOException { Path f = fCode(o); if (Files.exists(f)) return Files.readString(f).strip(); byte[] b = new byte[16]; new java.security.SecureRandom().nextBytes(b); String c = HexFormat.of().formatHex(b); Voyage.ecrire(f.toAbsolutePath(), c.getBytes(StandardCharsets.UTF_8)); return c; }
    private static synchronized void inviter(String cle) { MinecraftServer s = serveur; if (s == null || !invites.add(cle)) return; s.execute(() -> { JsonObject o = lire(fichier(s)); JsonArray a = new JsonArray(); invites.forEach(a::add); o.add("invites", a); ecrire(fichier(s), o); }); }
    public static String publique() { return publique; }
    /** Où un joueur entre ici quand cet univers n'a pas d'adresse publique : sa clé. */
    static String entree() { return lien == null ? "" : "lien:" + publique; }

    /** Voisins vient de démarrer son écoute locale : on la met sur la liaison. */
    static void demarrer(MinecraftServer s, int courrier) {
        serveur = s; JsonObject o = lire(fichier(s)); synchronized (Multivers.class) { for (String k : List.copyOf(connus.keySet())) connus.remove(k); lire(CONNUS).entrySet().forEach(e -> connus.add(e.getKey(), e.getValue())); } Sceau.revoir(s);
        if (o.has("accueil")) { if (o.remove("accueil").getAsString().equals("personne")) o.addProperty("ouvert", false); ecrire(fichier(s), o); } // avant la 0.38 : ouvert, c'est ouvert à tous
        if (!o.has("ouvert") || !o.get("ouvert").getAsBoolean() || Univers.id().isEmpty()) return; if (!Lien.possible()) { mot = "Pas encore de liaison pour ce système"; JOURNAL.warn(mot); return; }
        mot = "Connexion…"; int jeu; try { jeu = s.isDedicatedServer() ? s.getPort() : nexus.client.Maison.ouvrir(s); } catch (IOException | RuntimeException e) { mot = "Ce monde ne peut pas recevoir de visiteurs"; JOURNAL.error(mot, e); return; }
        Thread.ofVirtual().name("nexus-multivers").start(() -> { try {
            Lien l = new Lien(Path.of("nexus", "cles", o.get("cle").getAsString()), o.has("relais") && o.get("relais").getAsBoolean()); String moi = l.moi(); if (!moi.equals(o.get("publique").getAsString())) { l.fermer(); mot = "La clé de cet univers n'est plus là"; JOURNAL.error("{} : ce n'est pas la clé de {}", mot, Univers.id()); return; }
            l.trouve = Multivers::chercher; l.servir("courrier", courrier); l.servir("jeu", jeu); int visites = Visites.ouvrir(s); if (visites > 0) try { l.servir("scene", visites); } catch (IOException e) { JOURNAL.warn("Cette liaison ne sait pas encore porter les visites sans Minecraft : {}", e.toString()); Visites.fermer(); } invites.clear(); if (o.has("invites")) o.getAsJsonArray("invites").forEach(e -> invites.add(e.getAsString())); code = o.has("prive") && o.get("prive").getAsBoolean() ? code(o) : null; publique = moi; lien = l; mot = code == null ? "Ouvert" : "Sur invitation"; JOURNAL.info("Univers {} ouvert au multivers, clé {}", Univers.id(), moi);
            List<String> d; synchronized (Multivers.class) { d = connus.entrySet().stream().sorted(Comparator.comparingLong(e -> -vu(e.getValue()))).limit(MAX).map(Map.Entry::getKey).filter(k -> code == null || invites.contains(k)).toList(); }
            d.forEach(Multivers::chercher); if (code == null) l.annoncer(System.getProperty("nexus.salon", "nexus"));
            while (lien == l && l.vivant()) { Thread.sleep(45_000); propager(); }
        } catch (IOException | InterruptedException | RuntimeException e) { if (serveur == s) { mot = "La liaison ne démarre pas"; JOURNAL.warn("Multivers", e); } } });
    }
    static void arreter() { Visites.fermer(); Lien l = lien; lien = null; serveur = null; code = null; visiteurs = null; publique = ""; mot = ""; EN_COURS.clear(); if (l != null) l.fermer(); }
    /** On ferme : ceux qui nous connaissent nous retirent tout de suite de leur liste. Une seconde au plus. */
    static void adieu() {
        if (lien == null) return; var l = Voisins.tous().stream().filter(v -> v.cle != null && v.dims != null).limit(32).toList(); if (l.isEmpty()) return; var fini = new CountDownLatch(l.size());
        for (var v : l) Thread.ofVirtual().start(() -> { try { Voisins.demander(v, "/adieu", new byte[0]); } catch (Exception e) { /* il le verra */ } finally { fini.countDown(); } }); try { fini.await(1, TimeUnit.SECONDS); } catch (InterruptedException e) { Thread.currentThread().interrupt(); }
    }
    private static long vu(JsonElement e) { JsonObject o = e.getAsJsonObject(); return o.has("vu") ? o.get("vu").getAsLong() : 0; }

    // --- rencontrer ------------------------------------------------------------------------------------------------------
    /** Va voir l'univers qui a cette clé : il dit son nom, signé. */
    static void chercher(String cle) {
        Lien l = lien; if (l == null || cle.equals(publique) || Voisins.parCle(cle) != null || EN_COURS.size() > MAX || EN_COURS.putIfAbsent(cle, cle) != null) return;
        Thread.ofVirtual().start(() -> { try {
            var v = new Voisins.Voisin("?", "http://127.0.0.1:" + l.vers(cle, "courrier"), l.commun(cle).getBytes(StandardCharsets.UTF_8), cle); var r = Voisins.demander(v, "/etat", new byte[0]); if (r.code() != 200) return;
            JsonObject o = JsonParser.parseString(r.texte()).getAsJsonObject(); retenir(cle, o.get("id").getAsString(), o.get("nom").getAsString()); propager();
        } catch (Exception e) { JOURNAL.debug("Personne à {} : {}", cle, e.toString()); } finally { EN_COURS.remove(cle); } });
    }
    /** Une invitation reçue : « nexus-CLÉ » ou « nexus-CLÉ-CODE ». null = on y est ; sinon pourquoi non. Bloque : jamais sur le fil du jeu. */
    public static String rejoindre(String s) {
        var m = java.util.regex.Pattern.compile("nexus-([0-9a-f]{64})(?:-([0-9a-f]{32}))?").matcher(s.strip()); if (!m.matches()) return "Ce n'est pas une invitation"; Lien l = lien; if (l == null) return "Ouvre d'abord ton univers au multivers"; String cle = m.group(1), sien = m.group(2); if (cle.equals(publique)) return "C'est ton univers"; if (code != null) inviter(cle);
        try {
            var v = new Voisins.Voisin("?", "http://127.0.0.1:" + l.vers(cle, "courrier"), l.commun(cle).getBytes(StandardCharsets.UTF_8), cle); var r = Voisins.demander(v, "/etat", sien == null ? new byte[0] : sien.getBytes(StandardCharsets.UTF_8)); if (r.code() != 200) return "Cette invitation ne marche plus";
            JsonObject o = JsonParser.parseString(r.texte()).getAsJsonObject(); var la = retenir(cle, o.get("id").getAsString(), o.get("nom").getAsString()); if (la == null) return "Un autre univers porte déjà ce nom"; Voisins.regarder(la); return null;
        } catch (Exception e) { JOURNAL.debug("Invitation", e); return "Il est éteint, ou cette invitation ne marche plus"; }
    }
    /** Un nom venu d'ailleurs : sans couleurs ni caractères cachés, et court. */
    static String propre(String nom, String sinon) { nom = nom.replaceAll("[\\p{Cntrl}\\p{Cf}§]", "").strip(); return nom.isEmpty() ? sinon : nom.length() > 32 ? nom.substring(0, 32) : nom; }
    private static Voisins.Voisin retenir(String cle, String id, String nom) throws IOException {
        Lien l = lien; var la = Voisins.parCle(cle); if (la != null) return la; if (l == null || !Univers.idBon(id) || id.length() > 40) return null;
        return retenir(cle, id, propre(nom, id), l.vers(cle, "courrier"), l.commun(cle).getBytes(StandardCharsets.UTF_8));
    }
    /** Le premier qui porte un nom le garde : une autre clé avec le même nom reste dehors. */
    private static synchronized Voisins.Voisin retenir(String cle, String id, String nom, int port, byte[] secret) {
        var la = Voisins.parCle(cle); if (la != null) return la; if (lien == null || id.equals(Univers.id()) || Voisins.voisin(id) != null) return null;
        if (Voisins.tous().size() >= MAX) { var vieux = Voisins.tous().stream().filter(v -> v.cle != null && v.dims == null && v.rate > 2).findFirst().orElse(null); if (vieux == null) return null; Voisins.retirer(vieux.id); }
        for (var e : connus.entrySet()) if (!e.getKey().equals(cle) && e.getValue().getAsJsonObject().get("id").getAsString().equals(id) && System.currentTimeMillis() - vu(e.getValue()) < 90L * 86400_000) { JOURNAL.warn("{} se dit « {} », un nom déjà porté par une autre clé", cle, id); return null; }
        while (connus.size() >= 1000) { String k = connus.entrySet().stream().filter(e -> !e.getValue().getAsJsonObject().has("bloque")).min(Comparator.comparingLong(e -> vu(e.getValue()))).map(Map.Entry::getKey).orElse(null); if (k == null) return null; connus.remove(k); }
        JsonObject c = connus.has(cle) ? connus.getAsJsonObject(cle) : new JsonObject(); c.addProperty("id", id); c.addProperty("nom", nom); c.addProperty("vu", System.currentTimeMillis()); connus.add(cle, c); ecrire(CONNUS, connus);
        var v = new Voisins.Voisin(id, "http://127.0.0.1:" + port, secret, cle); v.nom = nom; Voisins.ajouter(v); JOURNAL.info("Rencontré : {} « {} »", id, nom); return v;
    }
    /** Un inconnu nous appelle : sa clé suffit à vérifier sa signature, il devient voisin. */
    static Voisins.Voisin appel(String cle, String id, byte[] corps, java.util.function.Predicate<byte[]> signe) {
        Lien l = lien; String c = code; if (l == null || !Lien.cleBonne(cle)) return null; boolean montre = c != null && java.security.MessageDigest.isEqual(corps, c.getBytes(StandardCharsets.UTF_8)); if (c != null && !montre && !invites.contains(cle)) return null;
        try { if (!signe.test(l.commun(cle).getBytes(StandardCharsets.UTF_8))) return null; if (id.equals("?") || !Univers.idBon(id)) return null; if (montre) inviter(cle); return retenir(cle, id, id); } catch (IOException e) { return null; }
    }
    /** Un univers dit son nom à lui, ou en change : la liste suit. */
    static synchronized void nommer(String cle, String nom) { if (!connus.has(cle)) return; JsonObject c = connus.getAsJsonObject(cle); if (nom.equals(c.get("nom").getAsString())) return; c.addProperty("nom", nom); ecrire(CONNUS, connus); }
    /** Dit à ses voisins qui on connaît, et apprend qui ils connaissent. */
    private static void propager() {
        if (code != null) return;
        for (var v : Voisins.tous()) if (v.cle != null && v.dims != null) Thread.ofVirtual().start(() -> { try { var r = Voisins.demander(v, "/connus", mesConnus().getBytes(StandardCharsets.UTF_8)); if (r.code() == 200) apprendre(r.texte()); } catch (Exception e) { /* la prochaine fois */ } });
    }
    private static String mesConnus() { JsonArray a = new JsonArray(); Voisins.tous().stream().filter(v -> v.cle != null && v.dims != null && !v.prive).limit(PARTAGE).forEach(v -> a.add(v.cle)); return a.toString(); }
    private static void apprendre(String s) { int n = 0; for (JsonElement e : JsonParser.parseString(s).getAsJsonArray()) { if (++n > PARTAGE) return; if (Lien.cleBonne(e.getAsString())) chercher(e.getAsString()); } }
    static Voisins.Reponse connus(byte[] b) { if (code != null) return new Voisins.Reponse(200, "[]"); apprendre(new String(b, StandardCharsets.UTF_8)); return new Voisins.Reponse(200, mesConnus()); }

    // --- tenir dehors ------------------------------------------------------------------------------------------------------
    /** Ceux que l'admin bloque à la main, en secours : comme un sceau (Sceau), sans l'objet. */
    static synchronized Map<String, String> bloques() { Map<String, String> m = new HashMap<>(); for (var e : connus.entrySet()) { JsonObject c = e.getValue().getAsJsonObject(); if (c.has("bloque")) m.put(e.getKey(), c.get("id").getAsString()); } return m; }
    static synchronized String bloquer(String id, boolean oui) {
        String cle = connus.entrySet().stream().filter(e -> e.getValue().getAsJsonObject().get("id").getAsString().equals(id)).map(Map.Entry::getKey).findFirst().orElse(null); var v = Voisins.voisin(id); if (cle == null && v != null) cle = v.signe(); if (cle == null) return "Pas d'univers « " + id + " » dans tes rencontres";
        JsonObject c = connus.has(cle) ? connus.getAsJsonObject(cle) : new JsonObject(); c.addProperty("id", id); if (!c.has("nom")) c.addProperty("nom", id); if (oui) c.addProperty("bloque", true); else c.remove("bloque"); connus.add(cle, c); ecrire(CONNUS, connus); Sceau.revoir(serveur); return null;
    }
    static synchronized List<String> liste() { List<String> l = new ArrayList<>(); for (var e : connus.entrySet()) { JsonObject c = e.getValue().getAsJsonObject(); String id = c.get("id").getAsString(); var v = Voisins.voisin(id); l.add(id + " · « " + c.get("nom").getAsString() + " » · " + (v != null && v.dims != null ? "allumé" : "éteint") + (c.has("bloque") ? ", bloqué" : v != null && !v.passe() ? ", scellé" : "")); } return l; }

    // --- ouvrir, fermer ----------------------------------------------------------------------------------------------------
    /** null = ouvert ; sinon pourquoi non. Hors du fil du serveur : la clé peut prendre une seconde. */
    public static String ouvrir(MinecraftServer s, String nom, boolean relais) { return ouvrir(s, nom, relais, false); }
    public static String ouvrir(MinecraftServer s, String nom, boolean relais, boolean prive) {
        nom = nom.strip(); if (nom.isEmpty() || nom.length() > 32) return "Donne un nom à ton univers"; if (!Lien.possible()) return "Pas encore de liaison pour ce système"; if (!s.usesAuthentication() && System.getProperty("nexus.essai.voyage") == null) return "Il faut vérifier les comptes Minecraft (online-mode=true)";
        try {
            cle(s); JsonObject o = lire(fichier(s)); if (!o.has("id")) {
                String moi = o.get("publique").getAsString();
                String court = java.text.Normalizer.normalize(nom.toLowerCase(Locale.ROOT), java.text.Normalizer.Form.NFD).replaceAll("\\p{M}", "").replaceAll("[^a-z0-9]+", "_").replaceAll("^_+|_+$", ""); if (court.length() > 20) court = court.substring(0, 20); if (court.isEmpty()) court = "univers";
                o.addProperty("id", Univers.id().isEmpty() ? court + "_" + moi.substring(0, 8) : Univers.id());
            }
            o.addProperty("nom", Univers.nom().isEmpty() || !dossier() ? nom : Univers.nom()); o.addProperty("relais", relais); o.addProperty("prive", prive); o.addProperty("ouvert", true);
            s.submit(() -> { JsonObject la = lire(fichier(s)); if (la.has("visiteurs")) o.add("visiteurs", la.get("visiteurs")); ecrire(fichier(s), o); Passager.fermer(s); Voisins.arreter(); Univers.charger(); Univers.envoyer(); Voisins.demarrer(s); }).get(20, TimeUnit.SECONDS); return null;
        } catch (IOException e) { return "La liaison ne démarre pas"; } catch (Exception e) { JOURNAL.error("Ouvrir au multivers", e); return "Ce monde n'a pas pu s'ouvrir"; }
    }
    private static boolean dossier() { return Files.exists(Univers.dossier().resolve("univers.json")); }
    /** Le monde redevient privé. Il garde son nom et sa clé, pour la prochaine fois. */
    public static void fermer(MinecraftServer s) { s.execute(() -> { JsonObject o = lire(fichier(s)); o.addProperty("ouvert", false); ecrire(fichier(s), o); Passager.fermer(s); Voisins.arreter(); Voisins.demarrer(s); }); }
    /** Ceux qui arrivent par une porte entrent sans être sur la liste blanche. Non au départ : une liste blanche reste une liste blanche tant que l'hôte n'a pas dit le contraire. */
    static boolean visiteurs(MinecraftServer s) { Boolean v = visiteurs; if (v == null && s != null) { JsonObject o = lire(fichier(s)); visiteurs = v = o.has("visiteurs") && o.get("visiteurs").getAsBoolean(); } return ouvert() && Boolean.TRUE.equals(v); }
    private static volatile Boolean visiteurs;
    static void visiteurs(MinecraftServer s, boolean oui) { JsonObject o = lire(fichier(s)); o.addProperty("visiteurs", oui); ecrire(fichier(s), o); visiteurs = oui; }
    /** Le laissez-passer de ceux qui viennent sans Minecraft ; null : ouvert à tous. */
    static String passe() { String c = code; return c == null ? null : Visites.passe(c); }
    static void mains(MinecraftServer s, int n) { JsonObject o = lire(fichier(s)); o.addProperty("mains", n); ecrire(fichier(s), o); }
    static void arrivee(MinecraftServer s, String dim, JsonArray a) { JsonObject o = lire(fichier(s)); if (!o.has("arrivees")) o.add("arrivees", new JsonObject()); o.getAsJsonObject("arrivees").add(dim, a); ecrire(fichier(s), o); }
    public static JsonObject reglages(MinecraftServer s) { return lire(fichier(s)); }
    private Multivers() {}
}
