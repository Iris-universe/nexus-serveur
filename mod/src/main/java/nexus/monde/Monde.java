package nexus.monde;

import com.google.gson.*;
import java.io.IOException;
import java.nio.*;
import java.security.MessageDigest;
import java.util.*;
import java.util.concurrent.*;
import net.minecraft.core.*;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.*;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.*;
import net.minecraft.world.level.*;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.*;
import nexus.scene.Pas;

/**
 * Ce Minecraft, mods compris, est un univers comme un autre : qui n'a pas Minecraft (Satisfactory, une page, un autre moteur) vient y marcher, voit les blocs changer, et est vu. Voir docs/MONDES.md.
 * Le monde part par morceaux de 16 blocs, nos formes et nos couleurs : ni image, ni modèle, ni son du jeu ou d'un mod.
 * Trois fils : celui du serveur copie les blocs et tient les corps ; quelques autres font les faces ; le dernier marche, 60 fois par seconde.
 */
public final class Monde {
    private static final org.slf4j.Logger JOURNAL = com.mojang.logging.LogUtils.getLogger();
    static final int RAYON = Math.clamp(Integer.getInteger("nexus.monde.rayon", 7), 2, 16), VISITEURS = 8; private static final double GENS = 56;
    private static final Pas.Reglages PAS = new Pas.Reglages(.6, 1.8, 1.62, 4.6, 7, 9, 32, 60, 14, .6);
    private static final TicketType<ChunkPos> TICKET = TicketType.create("nexus_visite", Comparator.comparingLong(ChunkPos::toLong), 60); public static final String MARQUE = "nexus_visiteur";
    private static volatile Monde ici;

    /** Ce que nexus.Visites décide : quels lieux, où l'on arrive, le mot de passe. */
    public interface Regles { List<String> lieux(); String nom(String lieu); ServerLevel monde(String lieu); Vec3 arrivee(ServerLevel l); float sens(ServerLevel l); String passe(); String univers(); /** Ce que ses mains peuvent faire : 0 rien, 1 ouvrir et appuyer, 2 casser et poser aussi. */ int mains(); }

    // --- un lieu : une dimension, vue depuis l'endroit où l'on arrive ------------------------------------------------------------
    private static final class Morceau { final int id; final SectionPos s; volatile Mailleur.Maille m; volatile int version, faite; /** En train de se faire. */ boolean enCours; /** Depuis quand la lumière seule a changé ; -1 : un bloc, tout de suite. */ int sali = -1; Morceau(int i, SectionPos s) { id = i; this.s = s; } boolean pret() { return m != null; } }
    private final class Lieu { final ServerLevel l; final BlockPos o; final Vec3 a; final float sens; final Map<Long, Morceau> morceaux = new ConcurrentHashMap<>(); final Map<Integer, Integer> gens = new HashMap<>(); int suite = 1, suiteGens = 1000; Lieu(ServerLevel l, Vec3 a, float sens) { this.l = l; o = BlockPos.containing(a); this.a = a; this.sens = sens; } double[] vers(Vec3 v) { return new double[]{v.x - o.getX(), v.y - o.getY(), v.z - o.getZ()}; } }
    private record Etre(int id, String forme, float x, float y, float z, float lacet, int allure) {}
    private final class Visiteur implements Prise.Appel {
        final Prise.Ligne g; final int id; Lieu lieu; volatile boolean dedans, parti; final Pas.Corps c = new Pas.Corps(); final ArrayDeque<Pas.Commande> file = new ArrayDeque<>(); double budget; int ack; float lacet, tangage; boolean fige = true; long entree; ArmorStand corps; int marche; long geste;
        /** Ce qu'il a, et la version qu'il en a. */ final Map<Long, Mailleur.Maille> a = new ConcurrentHashMap<>(); final Map<Long, Integer> versions = new HashMap<>(); /** Le centre du dernier tri. */ SectionPos centre; List<SectionPos> veut = List.of(); final Map<Integer, Etre> vus = new HashMap<>(); volatile List<Etre> autour = List.of();
        Visiteur(Prise.Ligne g, int id) { this.g = g; this.id = id; }
        void dire(JsonObject o) { g.dire(o.toString()); }
        @Override public void texte(String s) throws Exception {
            JsonObject o = JsonParser.parseString(s).getAsJsonObject(); String t = o.get("t").getAsString(); if (lieu == null && !t.equals("bonjour")) return;
            switch (t) {
                case "bonjour" -> bonjour(this, o);
                case "echo" -> { JsonObject r = mot("echo"); r.add("n", o.get("n")); r.addProperty("heure", heure()); dire(r); }
                case "entre" -> { synchronized (Monde.this) { if (dedans) return; double[] p = lieu.vers(lieu.a), q = trois(o, "p"), v = trois(o, "v"); if (q != null) for (int i = 0; i < 3; i++) { double b = i == 1 ? .5 : 3; p[i] += Math.clamp(q[i] - p[i], i == 1 ? 0 : -b, b); } System.arraycopy(p, 0, c.p, 0, 3); for (int i = 0; i < 3; i++) c.v[i] = v == null ? 0 : Math.clamp(v[i], -10, 10); c.sol = false; lacet = o.has("lacet") ? o.get("lacet").getAsFloat() : 0; if (!Float.isFinite(lacet)) lacet = 0; ack = 0; file.clear(); fige = true; figer(this, true); dedans = true; entree = System.nanoTime(); }
                    dire(mot("dedans")); serveur.execute(() -> incarner(this)); }
                case "sors" -> sortir(this);
                case "main" -> { double[] r = trois(o, "regard"); long n = System.nanoTime(); if (r == null || !dedans || n - geste < 120_000_000L) return; geste = n; String q = o.get("quoi").getAsString(); serveur.execute(() -> main(this, q, r)); }
                default -> {}
            }
        }
        @Override public void octets(ByteBuffer b) {
            int q = b.get(), n = b.get() & 255; if (q < 1 || q > 3) { g.fermer(); return; } if (q >= 2) b.getDouble(); if (q == 3) b.getDouble(); if (b.remaining() != n * (q == 3 ? 15 : 11)) { g.fermer(); return; }
            synchronized (Monde.this) { for (int i = 0; i < n; i++) { int s = b.getInt(), av = b.get(), co = b.get(), bo = b.get(); float la = b.getFloat(), ta = q == 3 ? b.getFloat() : 0; if (!Float.isFinite(la) || Math.abs(la) > 1e4 || !Float.isFinite(ta)) { g.fermer(); return; } if (file.size() < 120 && s > (file.isEmpty() ? ack : file.peekLast().seq())) file.add(new Pas.Commande(s, av, co, bo, la, ta)); } }
        }
        @Override public void fini() { sortir(this); parti = true; visiteurs.remove(id); }
    }

    private final MinecraftServer serveur; private final Regles regles; private final Prise prise; private final long debut = System.nanoTime(); private final Map<Integer, Visiteur> visiteurs = new ConcurrentHashMap<>(); private final Map<String, Lieu> lieux = new ConcurrentHashMap<>(); private final Map<String, byte[]> fichiers = new ConcurrentHashMap<>(); private final Map<EntityType<?>, String> betes = new HashMap<>(); private final Map<String, byte[]> corps = new TreeMap<>(); private final ThreadPoolExecutor ouvriers; private volatile boolean fini; private int suivant = 1;
    /** Pour les mesures : morceaux faits, microsecondes de copie (fil du serveur) et de fabrication, octets. */ private long nFaits, usCopie, usFait, octets, pireTour;
    private Monde(MinecraftServer s, Regles r, int port) throws IOException {
        serveur = s; regles = r; int n = Math.clamp(Runtime.getRuntime().availableProcessors() / 4, 1, 3); ouvriers = new ThreadPoolExecutor(n, n, 1, TimeUnit.MINUTES, new LinkedBlockingQueue<>(), x -> { Thread t = new Thread(x, "nexus-monde"); t.setDaemon(true); t.setPriority(3); return t; }); formes(); prise = new Prise(port, fichiers::get, g -> { synchronized (this) { Visiteur v = new Visiteur(g, suivant = suivant % 900 + 1); visiteurs.put(v.id, v); return v; } });
        Thread t = new Thread(this::boucle, "nexus-monde-pas"); t.setDaemon(true); t.start();
    }
    /** Le port d'ici où l'on vient. */
    public static synchronized int ouvrir(MinecraftServer s, Regles r) throws IOException { fermer(); Monde m = new Monde(s, r, Integer.getInteger("nexus.monde.port", 0)); ici = m; JOURNAL.info("Ce monde se visite sans Minecraft : port {}", m.prise.port()); return m.prise.port(); }
    public static synchronized void fermer() { Monde m = ici; ici = null; if (m == null) return; m.fini = true; m.prise.close(); for (Visiteur v : m.visiteurs.values()) { v.g.fermer(); if (v.corps != null) v.corps.discard(); } m.ouvriers.shutdownNow(); }
    public static int combien() { Monde m = ici; return m == null ? 0 : (int) m.visiteurs.values().stream().filter(v -> v.dedans).count(); }
    public static String mesures() { Monde m = ici; if (m == null) return "fermé"; long n = Math.max(1, m.nFaits), o = 0; for (Visiteur v : m.visiteurs.values()) o += v.g.octets; return m.visiteurs.size() + " visiteur(s), " + m.nFaits + " morceaux faits, copie " + m.usCopie / n + " µs, fabrication " + m.usFait / n + " µs, " + m.octets / n + " octets chacun, pire tour " + m.pireTour + " µs, envoyé " + o / 1024 + " Ko"; }
    private double heure() { return (System.nanoTime() - debut) / 1e9; }
    private static JsonObject mot(String t) { JsonObject o = new JsonObject(); o.addProperty("t", t); return o; }
    private static double[] trois(JsonObject o, String k) { if (!o.has(k)) return null; var a = o.getAsJsonArray(k); double[] r = new double[3]; for (int i = 0; i < 3; i++) { r[i] = a.get(i).getAsDouble(); if (!Double.isFinite(r[i]) || Math.abs(r[i]) > 1e5) return null; } return r; }
    private String ranger(byte[] b) { try { String e = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(b)); fichiers.put(e, b); return e; } catch (java.security.GeneralSecurityException e) { throw new IllegalStateException(e); } }
    private JsonObject fiche(byte[] b) { JsonObject o = new JsonObject(); o.addProperty("sha", ranger(b)); o.addProperty("octets", b.length); o.addProperty("gz", b.length); return o; }

    // --- la scène : ce qui ne change pas -----------------------------------------------------------------------------------------
    private void formes() {
        corps.put("voyageur", Formes.glb(Formes.debout(.6, 1.8, 0xE8862E, 0x3A424C, 0xD8DEE2))); corps.put("joueur", Formes.glb(Formes.debout(.6, 1.8, 0x23A5A5, 0x3B3F98, 0xC8937A)));
        for (var t : net.minecraft.core.registries.BuiltInRegistries.ENTITY_TYPE) { if (t.getCategory() == MobCategory.MISC && t != EntityType.VILLAGER && t != EntityType.IRON_GOLEM && t != EntityType.SNOW_GOLEM) continue; var oeuf = net.neoforged.neoforge.common.DeferredSpawnEggItem.deferredOnlyById(t); if (oeuf == null) oeuf = SpawnEggItem.byId(t); int a = oeuf == null ? 0x8A7A68 : oeuf.getColor(0) & 0xFFFFFF, b = oeuf == null ? 0x5A4C40 : oeuf.getColor(1) & 0xFFFFFF; double l = Math.clamp(t.getWidth(), .2, 8), h = Math.clamp(t.getHeight(), .2, 8);
            // les teintes d'un œuf, arrondies : des bêtes voisines partagent un corps, et la liste reste courte
            String n = (h > l * 1.7 ? "d" : "q") + Math.round(l * 4) + "_" + Math.round(h * 4) + "_" + Integer.toHexString(a >> 5 & 0x070707) + Integer.toHexString(b >> 5 & 0x070707); if (!corps.containsKey(n) && corps.size() >= 320) { betes.put(t, "joueur"); continue; } betes.put(t, n); corps.computeIfAbsent(n, k -> Formes.glb(h > l * 1.7 ? Formes.debout(l, h, a, b, b) : Formes.quatre(l, h, a, b))); }
    }
    private void bonjour(Visiteur v, JsonObject o) throws Exception {
        if (v.lieu != null) return; if (!o.has("scene") || o.get("scene").getAsInt() != 1 || !o.has("cap") || !o.getAsJsonObject("cap").has("morceaux")) { non(v, "Il faut une version plus récente pour venir ici"); return; }
        String passe = regles.passe(); if (passe != null && !MessageDigest.isEqual(passe.getBytes(), (o.has("passe") ? o.get("passe").getAsString() : "").getBytes())) { non(v, "Cet univers est sur invitation"); return; } if (visiteurs.size() > VISITEURS) { non(v, "Il y a déjà trop de monde"); return; }
        List<String> l = regles.lieux(); if (l.isEmpty()) { non(v, "Ce monde ne reçoit personne"); return; } String w = o.has("porte") ? o.get("porte").getAsString() : "", ou = l.contains(w) ? w : l.get(0);
        Lieu q = lieux.get(ou); if (q == null) q = CompletableFuture.supplyAsync(() -> lieux.computeIfAbsent(ou, k -> { ServerLevel m = regles.monde(k); Vec3 a = regles.arrivee(m); return new Lieu(m, a, regles.sens(m)); }), serveur).get(30, TimeUnit.SECONDS);
        JsonObject r = mot("bienvenue"); r.addProperty("scene", 1); r.addProperty("univers", regles.univers()); r.addProperty("nom", regles.nom(ou)); r.addProperty("moi", v.id); JsonObject f = new JsonObject(); corps.forEach((k, b) -> f.add(k, fiche(b))); r.add("formes", f);
        JsonObject im = new JsonObject(); for (String k : Formes.GRAINS) im.add(k, fiche(Formes.grain(k))); r.add("images", im); r.add("sons", new JsonObject()); r.add("decor", fiche(decor(q).toString().getBytes(java.nio.charset.StandardCharsets.UTF_8))); r.add("collisions", fiche("[]".getBytes()));
        double[] a = q.vers(q.a); JsonArray p = new JsonArray(); for (double x : a) p.add(x); r.add("depart", p); JsonObject d = new JsonObject(); d.addProperty("id", ou); d.add("p", p); d.addProperty("yaw", q.sens); JsonArray ps = new JsonArray(); ps.add(d); r.add("portes", ps);
        r.add("voyageur", JsonParser.parseString("{\"forme\":\"voyageur\",\"largeur\":" + PAS.largeur() + ",\"hauteur\":" + PAS.hauteur() + ",\"oeil\":" + PAS.oeil() + ",\"marche\":" + PAS.marche() + ",\"course\":" + PAS.course() + ",\"saut\":" + PAS.saut() + ",\"gravite\":" + PAS.gravite() + ",\"accel_sol\":" + PAS.accelSol() + ",\"accel_air\":" + PAS.accelAir() + ",\"marche_haute\":" + PAS.marcheHaute() + "}")); r.add("commandes", new JsonArray());
        r.addProperty("heure", heure()); v.dire(r); synchronized (this) { double[] c = q.vers(q.a); System.arraycopy(c, 0, v.c.p, 0, 3); figer(v, true); v.lieu = q; } JOURNAL.info("Un visiteur sans Minecraft regarde {}", ou);
    }
    private void non(Visiteur v, String s) throws InterruptedException { JsonObject o = mot("non"); o.addProperty("mot", s); v.dire(o); Thread.sleep(300); v.g.fermer(); }
    private JsonObject decor(Lieu q) {
        // l'heure et le temps qu'il fait quand on arrive
        ServerLevel l = q.l; double h = l.getTimeOfDay(1) * 2 * Math.PI, soleil = Math.cos(h); boolean ciel = l.dimensionType().hasSkyLight(); double j = !ciel ? .35 : Math.clamp(soleil * 2 + .35, .06, 1) * (l.isRaining() ? .7 : 1), soir = ciel ? Math.clamp(1 - Math.abs(soleil) * 4, 0, 1) : 0; double[] dir = {Math.sin(h) * .9, -Math.max(.25, Math.abs(soleil)), .35};
        String nuit = ciel ? "" : l.dimension() == Level.NETHER ? "[0.12,0.02,0.02]" : "[0.05,0.03,0.08]"; String haut = ciel ? "[" + .17 * j + "," + .36 * j + "," + .8 * j + "]" : nuit, bord = ciel ? "[" + (.55 * j + .35 * soir) + "," + (.7 * j + .05 * soir) + "," + .95 * j + "]" : nuit;
        JsonArray m = new JsonArray(); for (String g : Formes.GRAINS) { JsonObject o = new JsonObject(); o.addProperty("image", g); String k = g.equals("feuilles") || g.equals("plante") ? "troue" : g.equals("eau") || g.equals("verre") ? "fondu" : "plein"; o.addProperty("genre", k); if (g.equals("eau")) o.addProperty("opacite", .75); if (k.equals("fondu") || g.equals("metal")) o.addProperty("rugueux", g.equals("metal") ? .5 : .15); m.add(o); } m.add(JsonParser.parseString("{\"genre\":\"plein\",\"lueur\":1.6}"));
        return JsonParser.parseString("{\"instances\":[],\"lumieres\":[{\"genre\":\"soleil\",\"dir\":" + Arrays.toString(dir) + ",\"couleur\":[1," + (.95 - .3 * soir) + "," + (.86 - .5 * soir) + "],\"force\":" + (ciel ? 3 * Math.max(.05, j - .06) : .4) + "}],\"ciel\":{\"haut\":" + haut + ",\"horizon\":" + bord + ",\"bas\":" + bord + "},\"brouillard\":{\"couleur\":" + bord + ",\"debut\":" + RAYON * 10 + ",\"fin\":" + RAYON * 16 + "},\"morceaux\":{\"taille\":16,\"matieres\":" + m + "}}").getAsJsonObject();
    }

    // --- sur le fil du serveur : les blocs, les corps, les gens -------------------------------------------------------------------------
    /** Un bloc a changé, ou sa lumière. Les morceaux d'à côté aussi, s'il est au bord : leurs faces et leurs ombres en dépendent. */
    public static void change(ServerLevel l, BlockPos p) { Monde m = ici; if (m == null || m.lieux.isEmpty()) return; Lieu q = m.lieu(l); if (q == null) return; for (int x = -1; x <= 1; x++) for (int y = -1; y <= 1; y++) for (int z = -1; z <= 1; z++) { int sx = p.getX() + x >> 4, sy = p.getY() + y >> 4, sz = p.getZ() + z >> 4; if (x != 0 && sx == p.getX() >> 4 || y != 0 && sy == p.getY() >> 4 || z != 0 && sz == p.getZ() >> 4) continue; salir(q, SectionPos.asLong(sx, sy, sz), -1); } }
    public static void lumiere(ServerLevel l, SectionPos s) { Monde m = ici; if (m == null || m.lieux.isEmpty()) return; Lieu q = m.lieu(l); if (q != null) m.serveur.execute(() -> salir(q, s.asLong(), m.serveur.getTickCount())); }
    private static void salir(Lieu q, long k, int quand) { Morceau o = q.morceaux.get(k); if (o == null) return; o.sali = quand < 0 ? -1 : o.faite == o.version + 1 ? quand : o.sali; o.version++; }
    private Lieu lieu(ServerLevel l) { for (Lieu q : lieux.values()) if (q.l == l) return q; return null; }

    public static void tour(MinecraftServer s) { Monde m = ici; if (m != null && !m.visiteurs.isEmpty()) try { long t = System.nanoTime(); m.tourner(s.getTickCount()); m.pireTour = Math.max(m.pireTour, (System.nanoTime() - t) / 1000); } catch (RuntimeException e) { JOURNAL.error("Visite sans Minecraft", e); fermer(); } }
    private void tourner(int n) {
        long fin = System.nanoTime() + 2_500_000; Set<Lieu> vivants = new HashSet<>();
        for (Visiteur v : visiteurs.values()) { Lieu q = v.lieu; if (q == null || v.parti) continue; vivants.add(q); double[] p; synchronized (this) { p = v.c.p.clone(); } BlockPos b = BlockPos.containing(p[0] + q.o.getX(), p[1] + q.o.getY(), p[2] + q.o.getZ()); SectionPos c = SectionPos.of(b);
            if (n % 20 == 0 || !c.equals(v.centre)) { ChunkPos k = c.chunk(); q.l.getChunkSource().addRegionTicket(TICKET, k, RAYON + 2, k); }
            if (!c.equals(v.centre) || n % 10 == 0) { v.veut = trier(q, c, b.getY()); v.centre = c; Set<Long> la = new HashSet<>(); for (SectionPos s : v.veut) la.add(s.asLong()); v.versions.keySet().removeIf(k -> { if (la.contains(k) || loin(SectionPos.of(k), c) <= RAYON + 1 && Math.abs(SectionPos.y(k) - c.y()) < 5) return false; Morceau o = q.morceaux.get(k); v.a.remove(k); if (o != null) v.g.dire(ByteBuffer.allocate(5).order(ByteOrder.LITTLE_ENDIAN).put((byte) 4).putInt(o.id).array()); return true; }); }
            for (SectionPos s : v.veut) { long k = s.asLong(); Morceau o = q.morceaux.get(k); if (o == null) { if (System.nanoTime() > fin || !entoure(q.l, s)) continue; q.morceaux.put(k, o = new Morceau(q.suite++, s)); }
                // une lumière qui s'étale change vingt fois en une seconde : on attend qu'elle se pose
                if (!o.enCours && o.faite != o.version + 1 && (o.sali < 0 || n - o.sali >= 15) && System.nanoTime() < fin && ouvriers.getQueue().size() < 200) faire(q, o); Mailleur.Maille m = o.m; if (m == null || v.a.get(k) == m || v.g.attente() > 200) continue; envoyer(v, o, m); }
            if (v.corps != null) bouger(v, q, p, n); if (n % 2 == 0) v.autour = gens(v, q, new Vec3(p[0] + q.o.getX(), p[1] + q.o.getY(), p[2] + q.o.getZ()));
        }
        // ce que plus personne ne regarde
        if (n % 100 == 0) for (Lieu q : lieux.values()) q.morceaux.values().removeIf(o -> !o.enCours && visiteurs.values().stream().noneMatch(v -> v.lieu == q && (v.versions.containsKey(o.s.asLong()) || v.centre != null && loin(o.s, v.centre) <= RAYON + 2)));
    }
    private void envoyer(Visiteur v, Morceau o, Mailleur.Maille m) { byte[] b = new byte[5 + m.octets().length]; ByteBuffer.wrap(b).order(ByteOrder.LITTLE_ENDIAN).put((byte) 4).putInt(o.id).put(m.octets()); long k = o.s.asLong(); boolean neuf = v.versions.put(k, o.faite) == null; if (!(neuf && m.octets().length == 0)) v.g.dire(b); v.a.put(k, m); }
    private void faire(Lieu q, Morceau o) {
        int ver = o.version + 1; long t = System.nanoTime(); Mailleur.Releve r = Mailleur.relever(q.l, o.s); usCopie += (System.nanoTime() - t) / 1000; if (r == null) { o.m = VIDE; o.faite = ver; return; } o.enCours = true;
        ouvriers.execute(() -> { long d = System.nanoTime(); Mailleur.Maille m; try { m = Mailleur.mailler(r, q.o); } catch (RuntimeException e) { JOURNAL.warn("Morceau {} : {}", o.s, e.toString()); m = VIDE; } Mailleur.Maille f = m; long us = (System.nanoTime() - d) / 1000; serveur.execute(() -> { nFaits++; usFait += us; octets += f.octets().length; o.m = o.m != null && Arrays.equals(o.m.octets(), f.octets()) ? o.m : f; o.faite = ver; o.enCours = false; }); });
    }
    private static final Mailleur.Maille VIDE = new Mailleur.Maille(new byte[0], new Pas.Boite[0], 0);
    /** Ses voisins sont là aussi : sans eux, ses bords et sa lumière seraient à refaire. */
    private static boolean entoure(ServerLevel l, SectionPos s) { for (int x = -1; x <= 1; x++) for (int z = -1; z <= 1; z++) if (l.getChunkSource().getChunkNow(s.x() + x, s.z() + z) == null) return false; return true; }
    private static int loin(SectionPos a, SectionPos b) { int x = a.x() - b.x(), z = a.z() - b.z(); return (int) Math.sqrt(x * x + z * z); }
    /** Du plus près au plus loin. Sous terre, seulement ce qui entoure le visiteur : le reste ne se voit pas. */
    private static List<SectionPos> trier(Lieu q, SectionPos c, int y0) {
        List<SectionPos> r = new ArrayList<>(); var cs = q.l.getChunkSource(); int bas = q.l.getMinSection(), haut = q.l.getMaxSection(); boolean ciel = q.l.dimensionType().hasSkyLight();
        for (int x = -RAYON; x <= RAYON; x++) for (int z = -RAYON; z <= RAYON; z++) { if (x * x + z * z > RAYON * RAYON) continue; var k = cs.getChunkNow(c.x() + x, c.z() + z); if (k == null) continue; int sol = Integer.MAX_VALUE; if (ciel) for (int i = -1; i <= 1; i++) for (int j = -1; j <= 1; j++) { var w = cs.getChunkNow(c.x() + x + i, c.z() + z + j); if (w == null) continue; for (int a = 0; a < 16; a += 5) for (int b = 0; b < 16; b += 5) sol = Math.min(sol, w.getHeight(Heightmap.Types.OCEAN_FLOOR, a, b)); }
            for (int y = bas; y < haut; y++) { boolean pres = Math.abs(x) <= 2 && Math.abs(z) <= 2 && Math.abs(y - c.y()) <= 2; if (!pres && (ciel ? y < sol - 1 >> 4 : Math.abs(y - c.y()) > 4)) continue; if (k.getSections()[y - bas].hasOnlyAir() && !pres && !q.morceaux.containsKey(SectionPos.asLong(k.getPos().x, y, k.getPos().z))) continue; r.add(SectionPos.of(c.x() + x, y, c.z() + z)); } }
        r.sort(Comparator.comparingInt(s -> { int x = s.x() - c.x(), y = s.y() - c.y(), z = s.z() - c.z(); return x * x + z * z + 2 * y * y; })); return r;
    }

    // --- son corps ici ------------------------------------------------------------------------------------------------------------
    private void incarner(Visiteur v) {
        if (!v.dedans || v.corps != null || fini) return; ArmorStand a = new ArmorStand(EntityType.ARMOR_STAND, v.lieu.l); CompoundTag t = new CompoundTag(); a.saveWithoutId(t); t.putBoolean("ShowArms", true); t.putBoolean("NoBasePlate", true); t.putInt("DisabledSlots", 4144959); t.putBoolean("Invulnerable", true); t.putBoolean("NoGravity", true); t.putBoolean("Silent", true); a.load(t); a.setUUID(UUID.randomUUID()); a.addTag(MARQUE); a.setCustomName(net.minecraft.network.chat.Component.literal("Visiteur")); a.setCustomNameVisible(true);
        var k = List.of(Items.LEATHER_HELMET, Items.LEATHER_CHESTPLATE, Items.LEATHER_LEGGINGS, Items.LEATHER_BOOTS); int[] c = {0xD8DEE2, 0xE8862E, 0x3A424C, 0x20242C}; EquipmentSlot[] e = {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET}; for (int i = 0; i < 4; i++) { ItemStack s = new ItemStack(k.get(i)); s.set(net.minecraft.core.component.DataComponents.DYED_COLOR, new net.minecraft.world.item.component.DyedItemColor(c[i], false)); a.setItemSlot(e[i], s); }
        double[] p = v.c.p; a.moveTo(p[0] + v.lieu.o.getX(), p[1] + v.lieu.o.getY(), p[2] + v.lieu.o.getZ(), (float) Math.toDegrees(v.lacet), 0); v.lieu.l.addFreshEntity(a); v.corps = a; JOURNAL.info("Un visiteur sans Minecraft est entré");
    }
    private void bouger(Visiteur v, Lieu q, double[] p, int n) {
        ArmorStand a = v.corps; if (a.isRemoved()) { v.corps = null; if (v.dedans) incarner(v); return; } double x = p[0] + q.o.getX(), y = p[1] + q.o.getY(), z = p[2] + q.o.getZ(); double d = Math.hypot(x - a.getX(), z - a.getZ()); float la = (float) Math.toDegrees(v.lacet); a.moveTo(x, y, z, la, 0); a.setYHeadRot(la); a.setYBodyRot(la);
        if (d > .02) v.marche++; float b = d > .02 ? (float) Math.sin(v.marche * .65) * 38 : 0; a.setLeftLegPose(new Rotations(b, 0, 0)); a.setRightLegPose(new Rotations(-b, 0, 0)); a.setLeftArmPose(new Rotations(-b * .8f, 0, -6)); a.setRightArmPose(new Rotations(b * .8f, 0, 6));
    }
    /** Sa main : par le même chemin qu'un joueur, avec les protections des autres mods. L'hôte dit ce qu'elle peut (Regles.mains). */
    private void main(Visiteur v, String quoi, double[] r) {
        int d = regles.mains(); if (!v.dedans || d < (quoi.equals("ouvrir") ? 1 : 2)) return; ServerLevel l = v.lieu.l; Vec3 pied; synchronized (this) { pied = new Vec3(v.c.p[0] + v.lieu.o.getX(), v.c.p[1] + v.lieu.o.getY(), v.c.p[2] + v.lieu.o.getZ()); }
        var qui = net.neoforged.neoforge.common.util.FakePlayerFactory.get(l, new com.mojang.authlib.GameProfile(UUID.nameUUIDFromBytes("nexus/visiteur".getBytes()), "Visiteur")); qui.moveTo(pied.x, pied.y, pied.z, (float) Math.toDegrees(v.lacet), (float) -Math.toDegrees(Math.atan2(r[1], Math.hypot(r[0], r[2])))); qui.setGameMode(GameType.SURVIVAL);
        Vec3 o = pied.add(0, PAS.oeil(), 0), n = new Vec3(r[0], r[1], r[2]).normalize(); BlockHitResult h = l.clip(new ClipContext(o, o.add(n.scale(4.5)), ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, qui)); if (h.getType() != HitResult.Type.BLOCK) return; var s = l.getBlockState(h.getBlockPos());
        switch (quoi) {
            case "ouvrir" -> { qui.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, ItemStack.EMPTY); qui.gameMode.useItemOn(qui, l, ItemStack.EMPTY, net.minecraft.world.InteractionHand.MAIN_HAND, h); }
            case "casser" -> { if (s.getDestroySpeed(l, h.getBlockPos()) >= 0) qui.gameMode.destroyBlock(h.getBlockPos()); }
            case "poser" -> { ItemStack w = new ItemStack(Items.ORANGE_WOOL); qui.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, w); qui.setShiftKeyDown(true); qui.gameMode.useItemOn(qui, l, w, net.minecraft.world.InteractionHand.MAIN_HAND, h); qui.setShiftKeyDown(false); }
            default -> { return; }
        }
        qui.getInventory().clearContent(); if (v.corps != null) v.corps.setRightArmPose(new Rotations(-80, 0, 0));
    }
    private void sortir(Visiteur v) { boolean la; synchronized (this) { la = v.dedans; v.dedans = false; v.file.clear(); } if (la) JOURNAL.info("Un visiteur sans Minecraft est reparti"); serveur.execute(() -> { if (v.corps != null) { v.corps.discard(); v.corps = null; } }); if (la) for (Visiteur w : visiteurs.values()) if (w != v && w.lieu == v.lieu) { JsonObject o = mot("part"); o.addProperty("id", v.id); w.dire(o); } }
    private List<Etre> gens(Visiteur v, Lieu q, Vec3 c) {
        List<Etre> r = new ArrayList<>(); for (Entity e : q.l.getEntities((Entity) null, AABB.ofSize(c, 2 * GENS, 2 * GENS, 2 * GENS), e -> e instanceof LivingEntity && e.isAlive() && !e.isInvisible() && !e.isSpectator())) { String f = e instanceof Player ? "joueur" : betes.get(e.getType()); if (f == null) continue; Integer i = q.gens.get(e.getId()); if (i == null) { if (q.gens.size() > 20_000) q.gens.clear(); q.gens.put(e.getId(), i = q.suiteGens = q.suiteGens >= 59_000 ? 1000 : q.suiteGens + 1); }
            double[] p = q.vers(e.position()); r.add(new Etre(i, f, (float) p[0], (float) p[1], (float) p[2], (float) Math.toRadians(e instanceof LivingEntity w ? w.yBodyRot : e.getYRot()), !e.onGround() ? 2 : Math.hypot(e.getX() - e.xo, e.getZ() - e.zo) > .01 ? 1 : 0)); if (r.size() >= 200) break; }
        return r;
    }

    // --- marcher : 60 fois par seconde, hors du fil du serveur ----------------------------------------------------------------------------
    private void figer(Visiteur v, boolean oui) { v.fige = oui; JsonObject o = mot("corps"); o.addProperty("immobile", oui); v.dire(o); }
    private void boucle() {
        long n = 0; double avant = 0; while (!fini) try { n++; double but = n / 60.0, h = heure(); if (but > h) Thread.sleep((long) ((but - h) * 1000), (int) ((but - h) * 1e9 % 1e6)); else if (h - but > .5) n = (long) (h * 60); h = heure(); double dt = h - avant; avant = h;
            synchronized (this) { for (Visiteur v : visiteurs.values()) if (v.dedans) avancer(v, dt); if (n % 3 == 0) for (Visiteur v : visiteurs.values()) if (v.lieu != null) montrer(v, h); } } catch (InterruptedException e) { return; } catch (RuntimeException e) { JOURNAL.error("Visite sans Minecraft", e); }
    }
    private void avancer(Visiteur v, double dt) {
        v.budget = Math.min(v.budget + dt * 61.8, 45);
        while (v.budget >= 1 && !v.file.isEmpty()) { Pas.Commande k = v.file.poll(); v.budget--; v.ack = k.seq(); v.lacet = k.lacet(); v.tangage = k.tangage();
            // tant que le sol n'est pas parti chez lui, personne ne tombe : ni ici, ni là-bas
            Pas.Boite[] b = autour(v); if ((b == null) != v.fige) figer(v, b == null); if (b == null) continue; Pas.pas(v.c, k, PAS, b, i -> 0);
            if (v.c.p[1] + v.lieu.o.getY() < v.lieu.l.getMinBuildHeight() - 20) { System.arraycopy(v.lieu.vers(v.lieu.a), 0, v.c.p, 0, 3); Arrays.fill(v.c.v, 0); } }
    }
    /** Les murs à portée d'un pas, tels qu'il les a reçus. null : il lui en manque. */
    private Pas.Boite[] autour(Visiteur v) {
        double[] p = v.c.p, a = {p[0] - 1.6, p[1] - 1.6, p[2] - 1.6}, b = {p[0] + 1.6, p[1] + PAS.hauteur() + 1.6, p[2] + 1.6}; BlockPos o = v.lieu.o; List<Pas.Boite> r = new ArrayList<>(); int bas = v.lieu.l.getMinSection(), haut = v.lieu.l.getMaxSection();
        for (int x = s(a[0] + o.getX()); x <= s(b[0] + o.getX()); x++) for (int z = s(a[2] + o.getZ()); z <= s(b[2] + o.getZ()); z++) for (int y = Math.max(bas, s(a[1] - 1 + o.getY())); y <= Math.min(haut - 1, s(b[1] + o.getY())); y++) { Mailleur.Maille m = v.a.get(SectionPos.asLong(x, y, z)); if (m == null) return null; for (Pas.Boite q : m.murs()) if (q.a()[0] < b[0] && q.b()[0] > a[0] && q.a()[1] < b[1] && q.b()[1] > a[1] && q.a()[2] < b[2] && q.b()[2] > a[2]) r.add(q); }
        return r.toArray(Pas.Boite[]::new);
    }
    private static int s(double x) { return (int) Math.floor(x) >> 4; }
    private void montrer(Visiteur v, double h) {
        if (v.g.attente() > 400) return; List<Etre> l = new ArrayList<>(v.autour); for (Visiteur w : visiteurs.values()) if (w != v && w.dedans && w.lieu == v.lieu) l.add(new Etre(w.id, "voyageur", (float) w.c.p[0], (float) w.c.p[1], (float) w.c.p[2], w.lacet, !w.c.sol ? 2 : Math.hypot(w.c.v[0], w.c.v[2]) > .4 ? 1 : 0));
        Set<Integer> la = new HashSet<>(); List<Etre> neufs = new ArrayList<>(); for (Etre e : l) { la.add(e.id); Etre a = v.vus.get(e.id); if (a == null) { JsonObject o = mot("voyageur"); o.addProperty("id", e.id); o.addProperty("forme", e.forme); v.dire(o); } if (!e.equals(a)) neufs.add(e); } v.vus.keySet().removeIf(i -> { if (la.contains(i)) return false; JsonObject o = mot("part"); o.addProperty("id", i); v.dire(o); return true; }); for (Etre e : neufs) v.vus.put(e.id, e);
        if (!v.dedans && neufs.isEmpty()) return; ByteBuffer b = ByteBuffer.allocate(16 + 73 + neufs.size() * 19).order(ByteOrder.LITTLE_ENDIAN); b.put((byte) 1).putDouble(h).putInt(v.ack); if (v.dedans) { b.put((byte) (1 | (v.c.sol ? 2 : 0))); for (double[] q : new double[][]{v.c.p, v.c.v, v.c.porte}) for (double x : q) b.putDouble(x); } else b.put((byte) 0);
        b.putShort((short) neufs.size()); for (Etre e : neufs) b.putShort((short) e.id).putFloat(e.x).putFloat(e.y).putFloat(e.z).putFloat(e.lacet).put((byte) e.allure); v.g.dire(Arrays.copyOf(b.array(), b.position()));
    }
}
