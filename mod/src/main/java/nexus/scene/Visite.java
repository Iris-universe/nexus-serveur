package nexus.scene;

import com.google.gson.*;
import java.nio.ByteBuffer;
import java.nio.file.Path;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;
import org.joml.*;
import org.joml.Math;

/**
 * Un univers étranger, vu de loin puis visité : sa liaison, sa scène, ce qui y bouge, et notre voyageur, deviné ici et corrigé par lui.
 * Regarder ne fait entrer personne ; `entrer` pose le voyageur là où il a passé la porte. Sans rien de Minecraft : le banc d'essai s'en sert tel quel.
 */
public final class Visite {
    private static final ExecutorService LECTEURS = Executors.newFixedThreadPool(3, r -> { Thread t = new Thread(r, "nexus-scene"); t.setDaemon(true); t.setPriority(3); return t; });
    public final Ligne ligne; public final Peintre peintre; public Scene scene; public final Horloges horloges = new Horloges(); private volatile String souci; private final AtomicInteger restent = new AtomicInteger(1), lus = new AtomicInteger(); private int total = 1; private final Queue<Runnable> prets = new ConcurrentLinkedQueue<>(); private final Forme[][] formes = {{}}; private byte[][] sons = {}; private boolean chargee, dehors; public final Vivants vivants = new Vivants(); private final List<Runnable> enRetard = new ArrayList<>();
    /** Où se trouve l'heure du serveur par rapport à la nôtre : la réponse la plus rapide a raison. */ private double decalage = -1e18; private final double[] ecarts = new double[64]; private int nEcarts;

    public Visite(String adresse, Path cache, JsonObject capacites, Peintre p) { this(adresse, cache, capacites, p, "", ""); }
    /** visiteur : ce qui nous désigne chez cet univers et nulle part ailleurs (il y retrouve notre partie) ; porte : celle par où l'on regarde. */
    public Visite(String adresse, Path cache, JsonObject capacites, Peintre p, String visiteur, String porte) { this(adresse, cache, capacites, p, visiteur, porte, ""); }
    /** passe : ce que l'univers demande pour entrer, s'il est sur invitation. */
    public Visite(String adresse, Path cache, JsonObject capacites, Peintre p, String visiteur, String porte, String passe) {
        peintre = p; JsonObject b = new JsonObject(); b.addProperty("t", "bonjour"); if (!visiteur.isEmpty()) b.addProperty("visiteur", visiteur); if (!porte.isEmpty()) b.addProperty("porte", porte); b.addProperty("scene", Scene.VERSION); if (!passe.isEmpty()) b.addProperty("passe", passe); b.add("cap", capacites); ligne = new Ligne(adresse, cache, b);
    }
    // --- une faille (docs/FAILLES.md) : l'univers dit seulement si elle peut s'ouvrir, et où ---
    /** Où elle s'ouvre ; ou pourquoi pas. */ public record Place(int n, Scene.Porte ou, String non) {}
    /** Sa réponse, à prendre une fois. */ public Place place; private int demandes; /** Celles des autres voyageurs, qu'on voit sans savoir où elles mènent. */ public final Map<Integer, Dechirure> failles = new HashMap<>(); /** Les mêmes, en trous de ver. */ public record Orifice(Bouche b, Vector3d milieu, float rayon) {} public final Map<Integer, Orifice> bouches = new HashMap<>(); public final Map<Integer, Peintre.Porte> lieuxFailles = new HashMap<>();
    /** Rend le numéro de la demande, ou -1 : cet univers ne connaît pas les failles. */
    public int fendre(float lacet, String forme) { if (scene == null || !scene.failles) return -1; JsonObject o = new JsonObject(); o.addProperty("t", "faille"); o.addProperty("n", ++demandes); o.addProperty("lacet", lacet); o.addProperty("forme", forme); ligne.dire(o); return demandes; }
    public void recoudre() { if (scene == null || !scene.failles) return; JsonObject o = new JsonObject(); o.addProperty("t", "faille"); o.addProperty("fin", true); ligne.dire(o); }
    private void faille(JsonObject o) {
        if (o.has("de")) { int i = o.get("de").getAsInt(); if (o.has("fin")) { Dechirure d = failles.get(i); if (d != null) d.fermer(maintenant()); Orifice b = bouches.get(i); if (b != null) b.b.fermer(maintenant()); return; } if (failles.size() + bouches.size() >= 32) return; String q = o.get("forme").getAsString(); if (Trou.bon(q)) { Scene.Porte p = lieu(o); Bouche b = new Bouche(maintenant()); b.ouvrir(maintenant()); bouches.put(i, new Orifice(b, new Vector3d(p.p()[0], p.p()[1] + Trou.MILIEU, p.p()[2]), Trou.rayon(q))); return; } Contour c = Contour.lire(o.get("forme").getAsString()); if (c == null) return; Scene.Porte p = lieu(o); double y = java.lang.Math.toRadians(p.yaw()); Dechirure d = new Dechirure(c, maintenant()); d.ouvrir(maintenant()); failles.put(i, d);
            lieuxFailles.put(i, new Peintre.Porte(new Vector3d(p.p()[0], p.p()[1], p.p()[2]), new Vector3f((float) java.lang.Math.cos(y), 0, (float) java.lang.Math.sin(y)), new Vector3f((float) -java.lang.Math.sin(y), 0, (float) java.lang.Math.cos(y)), c.a(0, null), c.triangles)); return; }
        place = o.has("non") ? new Place(o.get("n").getAsInt(), null, Scene.texte(o.get("non").getAsString(), 60)) : new Place(o.get("n").getAsInt(), lieu(o), null);
    }
    private static Scene.Porte lieu(JsonObject o) { JsonArray a = o.getAsJsonArray("p"); double[] p = new double[3]; for (int i = 0; i < 3; i++) { p[i] = a.get(i).getAsDouble(); if (!Double.isFinite(p[i]) || Math.abs(p[i]) > 1e5) throw new IllegalArgumentException("faille"); } double y = o.get("yaw").getAsDouble(); if (!Double.isFinite(y)) throw new IllegalArgumentException("faille"); return new Scene.Porte("faille", p, y); }
    public static double maintenant() { return System.nanoTime() / 1e9; }
    /** L'heure de l'univers. */ public double heure() { return maintenant() + Math.max(decalage, -1e17); }
    /** null tant que tout va bien. */ public String souci() { return souci != null ? souci : ligne.fini(); }
    public boolean prete() { return chargee && souci() == null; }
    /** De 0 à 1. */ public float avancement() { return chargee ? 1 : scene == null ? 0 : Math.min(.99f, .05f + .85f * lus.get() / Math.max(1, total)); }
    public byte[] son(int i) { return i < sons.length ? sons[i] : null; }
    public void fermer() { dehors = true; ligne.fermer(); peintre.close(); }

    // --- recevoir ------------------------------------------------------------------------------------------------------------
    /** À chaque image, sur le fil qui dessine. */
    public void tour() {
        if (souci() != null) return; double m = maintenant(); long lent = System.nanoTime(); survoler(); lent("survoler", lent); if (scene != null && m - signe > 5) { signe = m; sonder(); } try { for (Object o; (o = ligne.suivant()) != null; ) if (o instanceof JsonObject j) recu(j); else etat((ByteBuffer) o); for (Runnable r; (r = prets.poll()) != null; ) r.run(); if (!chargee && scene != null && restent.get() == 0 && prets.isEmpty() && avancer()) { lent = System.nanoTime(); peintre.scene(scene); preparer(); chargee = true; lent("scene", lent); if (voyage) reprendre(); } else if (!chargee && scene != null) avancer(); }
        catch (RuntimeException e) { souci = "Cet univers a envoyé quelque chose de faux"; System.err.println("[nexus-scene] " + e); }
    }
    /** Les morceaux de planète que l'univers nous destine ; un qui manque n'arrête rien. */ private JsonArray morceaux;
    private boolean avancer() { long t = System.nanoTime(); boolean b = peintre.avancer(4); lent("avancer", t); return b; } static final boolean LENT = Boolean.getBoolean("nexus.lent"); /** Pour le banc : ce qui a pris plus d'un trentième de seconde. */ static void lent(String quoi, long t) { if (LENT && System.nanoTime() - t > 30_000_000) System.out.println("[lent] " + quoi + " " + (System.nanoTime() - t) / 1_000_000 + " ms"); }
    /** Un morceau de planète par image : quatre mégaoctets à la fois ne se sentent pas. */ private final Queue<Runnable> morceauxLus = new java.util.concurrent.ConcurrentLinkedQueue<>();
    private void survoler() {
        Runnable lu = morceauxLus.poll(); if (lu != null) lu.run();
        if (morceaux == null || !chargee || scene.planete == null || !peintre.globe.prete()) return; JsonArray l = morceaux; morceaux = null; Globe g = peintre.globe; boolean moitie = g.moitie(); Scene de = scene;
        for (Globe.Morceau m : g.vouloir(l)) LECTEURS.execute(() -> { try { if (dehors) return; ByteBuffer[] b = Globe.lire(ligne.fichier(m.sha()), moitie); morceauxLus.add(() -> { if (scene == de) g.poser(m, b, maintenant()); }); } catch (Exception x) { prets.add(() -> g.rate(m)); System.err.println("[nexus-scene] planète : " + x); } });
    }
    /** Regarder sans rien dire : un signe toutes les 5 s, sinon l'univers nous croit partis. Il donne aussi l'aller-retour. */ private double signe;
    private void lire(String e, java.util.function.Consumer<byte[]> f) { restent.incrementAndGet(); LECTEURS.execute(() -> { try { if (dehors) return; f.accept(ligne.fichier(e)); lus.incrementAndGet(); restent.decrementAndGet(); } catch (Exception x) { if (souci == null) souci = "Une partie de cet univers n'arrive pas"; System.err.println("[nexus-scene] " + x); } }); }
    private static <T> T texte(byte[] b, Class<T> c) { return c.cast(JsonParser.parseString(new String(b, java.nio.charset.StandardCharsets.UTF_8))); }
    private void bienvenue(JsonObject o) {
        boolean suite = scene != null; if (suite && !chargee) throw new IllegalArgumentException("deux scènes à la fois"); Scene s = new Scene(o); if (suite) { chargee = false; restent.set(1); lus.set(0); horloges.oublier(); convois.clear(); etres.clear(); vivants.oublier(); chemins.clear(); autres.clear(); bruits.clear(); enAttente.clear(); failles.clear(); bouches.clear(); lieuxFailles.clear(); peintre.recommencer(); changements++; } scene = s; decaler(o.get("heure").getAsDouble()); sonder();
        if (o.has("ici")) { JsonObject q = o.getAsJsonObject("ici"); JsonArray a = q.getAsJsonArray("p"); for (int i = 0; i < 3; i++) { ici[i] = a.get(i).getAsDouble(); if (!Double.isFinite(ici[i]) || Math.abs(ici[i]) > 1e5) throw new IllegalArgumentException("place"); } regarder(q.get("lacet").getAsFloat()); regardT = q.has("tangage") && Float.isFinite(q.get("tangage").getAsFloat()) ? Math.clamp(-1.57f, 1.57f, q.get("tangage").getAsFloat()) : 0f; } sons = new byte[s.sons.size()][]; total = s.formes.size() + s.sons.size() + 2; lire(s.fDecor, b -> { var j = texte(b, JsonObject.class); s.decor(j); }); lire(s.fBoites, b -> s.collisions(JsonParser.parseString(new String(b, java.nio.charset.StandardCharsets.UTF_8)))); if (s.fFigures != null) { total++; lire(s.fFigures, b -> s.figures(texte(b, JsonObject.class))); }
        // les images d'abord : une forme cherche les siennes par leur nom
        AtomicInteger im = new AtomicInteger(s.images.size()); total += s.images.size(); for (int i = 0; i < s.images.size(); i++) { int k = i; if (peintre.connue(s.images.get(i), s.fImage.get(i), s.lectures.get(i))) { im.decrementAndGet(); lus.incrementAndGet(); continue; } lire(s.fImage.get(i), b -> { ByteBuffer p = Forme.png(b); prets.add(() -> { peintre.image(s.images.get(k), s.fImage.get(k), p, s.lectures.get(k)); if (im.decrementAndGet() == 0) { enRetard.forEach(Runnable::run); enRetard.clear(); } }); }); }
        Map<String, List<Integer>> pareils = new LinkedHashMap<>(); for (int i = 0; i < s.formes.size(); i++) pareils.computeIfAbsent(s.fForme.get(i), k -> new ArrayList<>()).add(i); total += pareils.size() - s.formes.size(); pareils.forEach((e, l) -> lire(e, b -> { Forme f = Forme.lire(b); prets.add(() -> { Runnable r = () -> { for (int i : l) { ranger(i, f); peintre.forme(i, f); } }; if (im.get() > 0) enRetard.add(r); else r.run(); }); }));
        for (int i = 0; i < sons.length; i++) { int k = i; lire(s.fSon.get(i), b -> { son(b); sons[k] = b; }); } Forme c = Forme.cube(); ranger(s.formes.size(), c); peintre.forme(s.formes.size(), c); restent.decrementAndGet();
    }
    private void ranger(int i, Forme f) { if (formes[0].length <= i) formes[0] = Arrays.copyOf(formes[0], i + 1); formes[0][i] = f; }
    public Forme forme(int i) { return formes[0][i]; }
    /** WAV, 16 bits, une voix, 8 à 48 kHz, dix secondes au plus : rien d'autre. */
    public static void son(byte[] b) { ByteBuffer f = ByteBuffer.wrap(b).order(java.nio.ByteOrder.LITTLE_ENDIAN); if (b.length < 46 || b.length > 1 << 20 || f.getInt(0) != 0x46464952 || f.getInt(8) != 0x45564157 || f.getInt(12) != 0x20746D66 || f.getInt(16) != 16 || f.getShort(20) != 1 || f.getShort(22) != 1 || f.getInt(24) < 8000 || f.getInt(24) > 48000 || f.getShort(34) != 16 || f.getInt(36) != 0x61746164 || f.getInt(40) != b.length - 44) throw new IllegalArgumentException("son refusé"); }
    private void recu(JsonObject o) {
        switch (o.get("t").getAsString()) {
            case "bienvenue" -> bienvenue(o); case "non" -> souci = Scene.texte(o.get("mot").getAsString(), 80); case "e" -> evenement(o);
            case "faille" -> faille(o); case "voyageur" -> { int i = o.get("id").getAsInt(); if (i != scene.moi && autres.size() < 256) { Autre a = new Autre(); a.forme = o.has("forme") ? scene.formes.indexOf(o.get("forme").getAsString()) : scene.formeVoyageur; autres.putIfAbsent(i, a); } } case "part" -> autres.remove(o.get("id").getAsInt()); case "dedans" -> dedans = true;
            case "issue" -> { if (issues.size() < 16) issues.add(new String[]{Scene.texte(o.get("quoi").getAsString(), 16), Scene.texte(o.get("heure").getAsString(), 16), Scene.texte(o.get("sceau").getAsString(), 64)}); } case "menu" -> menu = o; case "echo" -> { echo = (maintenant() - o.get("n").getAsDouble()) * 1000; if (echo >= 0 && echo < 2000) trajet = trajet < 0 ? echo / 1000 : trajet + (echo / 1000 - trajet) * .3; } case "regard" -> { if (chargee) { regarder(o.get("lacet").getAsFloat()); if (o.has("tangage")) { float a = o.get("tangage").getAsFloat(); if (Float.isFinite(a)) regardT = Math.clamp(-1.57f, 1.57f, a); } } } case "tenu" -> { if (scene != null && chargee) vivants.tenir(o, scene, heure()); }
            case "planete" -> morceaux = o.getAsJsonArray("l"); case "calques" -> calques(o.getAsJsonObject("c")); case "voile" -> { JsonArray a = o.getAsJsonArray("c"); for (int i = 0; i < 4; i++) voile[i] = Math.clamp(0f, 1f, a.get(i).getAsFloat()); clair = Math.clamp(0f, 1f, o.get("clair").getAsFloat()); } case "corps" -> { immobile = o.get("immobile").getAsBoolean(); if (o.has("oeil")) oeil = Math.clamp(.05f, 8f, o.get("oeil").getAsFloat()); } default -> { }
        }
    }
    /** h : horloges changées ; n : objets posés sur un tapis ; x : objets arrivés. */
    private void evenement(JsonObject o) {
        vivants.evenement(o, heure()); if (o.has("tout")) convois.clear(); if (o.has("zero")) horloges.vider(); if (o.has("s")) for (JsonElement e : o.getAsJsonArray("s")) { JsonArray a = e.getAsJsonArray(); int s = a.get(0).getAsInt(); if (s < 0 || s >= sons.length || bruits.size() >= 64) continue; float[] p = null; if (!a.get(1).isJsonNull()) { p = new float[3]; for (int i = 0; i < 3; i++) p[i] = a.get(1).getAsJsonArray().get(i).getAsFloat(); } bruits.add(new Bruit(s, p, Math.clamp(0f, 1f, a.get(2).getAsFloat()), Math.clamp(.5f, 200f, a.get(3).getAsFloat()), a.get(4).getAsDouble())); } if (o.has("h")) for (JsonElement e : o.getAsJsonArray("h")) { JsonArray a = e.getAsJsonArray(); horloges.mettre(a.get(0).getAsInt(), a.get(1).getAsDouble(), a.get(2).getAsDouble(), a.get(3).getAsDouble()); }
        if (o.has("n")) for (JsonElement e : o.getAsJsonArray("n")) { JsonArray a = e.getAsJsonArray(); if (convois.size() < 20_000) convois.put(a.get(0).getAsInt(), new double[]{a.get(1).getAsInt(), a.get(2).getAsInt(), a.get(3).getAsDouble()}); } if (o.has("x")) for (JsonElement e : o.getAsJsonArray("x")) convois.remove(e.getAsInt());
    }
    private void decaler(double h) { double e = h - maintenant(); ecarts[nEcarts++ & 63] = e; double m = -1e18; for (int i = 0; i < Math.min(nEcarts, 64); i++) m = java.lang.Math.max(m, ecarts[i]); decalage = m; }
    private void etat(ByteBuffer b) {
        if (scene == null) throw new IllegalArgumentException("message"); int genre = b.get(); if (genre == 2) { dresser(b); return; } if (genre == 3) { if (chargee) vivants.lire(b, scene); return; } if (genre != 1) throw new IllegalArgumentException("message"); double h = b.getDouble(); if (!Double.isFinite(h)) throw new IllegalArgumentException("heure"); decaler(h); int ack = b.getInt(), k = b.get();
        if ((k & 1) != 0) { for (double[] q : new double[][]{vrai.p, vrai.v, vrai.porte}) for (int i = 0; i < 3; i++) { q[i] = b.getDouble(); if (!Double.isFinite(q[i]) || Math.abs(q[i]) > 1e6) throw new IllegalArgumentException("place"); } vrai.sol = (k & 2) != 0; if (dedans && voyage && chargee) corriger(ack); }
        int n = b.getShort() & 65535; for (int i = 0; i < n; i++) { int id = b.getShort() & 65535; float x = b.getFloat(), y = b.getFloat(), z = b.getFloat(), l = b.getFloat(); int a = b.get(); Autre q = autres.get(id); if (q != null && Float.isFinite(x + y + z + l)) q.dire(h, x, y, z, l, a); }
    }

    // --- notre voyageur --------------------------------------------------------------------------------------------------------
    /** Une touche, et l'heure qu'il sera là-bas quand elle y arrivera : les sols qui bougent y seront à cette place-là. */ private record Attente(Pas.Commande k, double t) {}
    public final Pas.Corps corps = new Pas.Corps(); private final Pas.Corps vrai = new Pas.Corps(), avant = new Pas.Corps(); private final Deque<Attente> enAttente = new ArrayDeque<>(); private int seq; private double reste, dernier; /** Est-on dans cette scène ? */ public boolean voyage; private boolean dedans; private final Vector3d ecart = new Vector3d(); private final java.io.ByteArrayOutputStream paquet = new java.io.ByteArrayOutputStream(); private int nPaquet; /** L'heure du dernier pas du paquet : le serveur refait chacun à la même. */ private double auPas;
    /** Pour les mesures : sans deviner, chaque pas attend l'aller-retour. */ public boolean deviner = true; public int corrections; public double pireCorrection; public double echo = -1; private double trajet = -1;
    /** L'heure qu'il sera là-bas quand un pas fait maintenant y arrivera : les portes et les ascenseurs se dessinent à cette heure, comme nos pieds. */ public double futur() { return heure() + Math.max(0, trajet) + .008; }
    /** Les créatures se voient un peu en retard, pour glisser d'une place connue à la suivante ; le serveur juge un tir à cette heure-là. */ public static final double RETARD = .1;
    /** Où l'univers veut qu'on regarde (un téléporteur, un nouveau lieu), à prendre une fois. */ public Float regard; /** Pareil, vers le haut. */ public Float regardT; private void regarder(float l) { if (Float.isFinite(l)) regard = l; }
    /** Combien de fois l'univers a changé de lieu. */ public int changements; private final double[] ici = new double[3]; /** Il ne marche pas (mort, entre deux lieux). */ public boolean immobile; private float oeil = -1;
    public double oeil() { return oeil > 0 ? oeil : scene.voyageur.oeil(); }
    private void placer(double[] p) { for (int i = 0; i < 3; i++) { corps.p[i] = p[i]; corps.v[i] = corps.porte[i] = 0; } corps.sol = true; avant.copier(corps); vrai.copier(corps); ecart.zero(); reste = 0; dernier = maintenant(); enAttente.clear(); paquet.reset(); nPaquet = 0; }
    /** Le nouveau lieu est chargé : on y est. */ private void reprendre() { placer(ici); JsonObject o = new JsonObject(); o.addProperty("t", "pret"); o.addProperty("seq", seq); ligne.dire(o); }
    private void pas(Pas.Commande k, double t, Pas.Boite[] solides) { if (immobile) return; if (scene.arbre != null) scene.arbre.pas(corps, k, scene.voyageur, solides, new Arbre.Montres() { public double de(int h) { return horloges.a(h, t); } public double allure(int h) { return horloges.vitesse(h); } }); else if (scene.plan != null) scene.plan.pas(corps, k, scene.voyageur, solides, h -> horloges.a(h, t)); else Pas.pas(corps, k, scene.voyageur, boites(), horloges::vitesse); }
    /** Un grand lieu, ou des murs qui viennent et s'en vont : seulement ce qui est là, et tout près. Refait quand on a marché deux mètres ou qu'une horloge a changé. */ private Pas.Boite[] pres = {}; private double presX = 1e18, presZ; private int presH; private Scene presDe;
    private Pas.Boite[] boites() {
        if (scene.temporaires.length == 0 && scene.boites.length < 4096) return scene.boites; double x = corps.p[0], z = corps.p[2]; if (presDe == scene && presH == horloges.fois && Math.abs(x - presX) < 2 && Math.abs(z - presZ) < 2) return pres;
        List<Pas.Boite> r = new ArrayList<>(); for (Pas.Boite b : scene.boites) if (proche(b, x, z)) r.add(b); for (Pas.Boite b : scene.temporaires) if (proche(b, x, z) && horloges.a(b.h(), 0) >= .5) r.add(new Pas.Boite(b.a(), b.b(), 0, b.d())); presDe = scene; presX = x; presZ = z; presH = horloges.fois; return pres = r.toArray(RIEN);
    }
    private static boolean proche(Pas.Boite b, double x, double z) { return b.a()[0] < x + 4 && b.b()[0] > x - 4 && b.a()[2] < z + 4 && b.b()[2] > z - 4; }
    // --- le temps qu'on parcourt (docs/TEMPS.md) ---
    private int voulu = -1; private double quandVoulu; private boolean demande;
    /** À quel instant on est, ou celui qu'on vient de choisir. */ public int instant() { if (scene == null || scene.dates.length == 0) return 0; int i = Math.clamp(0, scene.dates.length - 1, (int) java.lang.Math.floor(horloges.a(scene.hTemps, heure()) + 1e-6)); if (voulu >= 0 && (voulu == i && demande || maintenant() - quandVoulu > 1.5)) voulu = -1; return voulu >= 0 ? voulu : i; }
    /** Où il en est sur le ruban, de 0 à 1. */ public float ruban() { int n = scene.dates.length - 1; return n < 1 ? 0 : (float) Math.clamp(0, 1, (voulu >= 0 ? voulu : horloges.a(scene.hTemps, heure())) / n); }
    public void temps(int i) { if (scene.dates.length == 0) return; instant(); voulu = Math.clamp(0, scene.dates.length - 1, i); quandVoulu = maintenant(); demande = false; }
    /** Un tour de molette vaut dix dates : une seule demande part, quand la main s'arrête. */ private void demanderTemps() { if (voulu < 0 || demande || maintenant() - quandVoulu < .12) return; demande = true; JsonObject o = new JsonObject(); o.addProperty("t", "geste"); o.addProperty("temps", voulu); ligne.dire(o); }
    /** Le balancement de la marche, de 0 à 1 selon l'élan. */ private double balance() { double v = corps.v[0] * corps.v[0] + corps.v[2] * corps.v[2], m = scene.voyageur.course(); return corps.sol && !immobile ? Math.min(1, v / Math.max(.01, m * m)) : 0; } private double bal;
    /** porte null : au point de départ. p : les pieds, v : l'élan, dans la scène. */
    public void entrer(String porte, double[] p, double[] v, float lacet) {
        for (int i = 0; i < 3; i++) { corps.p[i] = p[i]; corps.v[i] = v[i]; corps.porte[i] = 0; } corps.sol = false; avant.copier(corps); vrai.copier(corps); enAttente.clear(); seq = 0; reste = 0; dernier = maintenant(); ecart.zero(); voyage = true; dedans = false; paquet.reset(); nPaquet = 0;
        JsonObject o = new JsonObject(); o.addProperty("t", "entre"); if (porte != null) { o.addProperty("porte", porte); o.add("p", liste(p)); o.add("v", liste(v)); } o.addProperty("lacet", lacet); ligne.dire(o);
    }
    private static JsonArray liste(double[] v) { JsonArray a = new JsonArray(); for (double x : v) a.add(x); return a; }
    /** Ce que l'univers dit d'une traversée (quoi, heure, sceau), à porter au Minecraft qui l'attend. */ public final Deque<String[]> issues = new ArrayDeque<>();
    /** Une traversée : à qui il doit signer, son numéro, et la porte par où l'on ressort. */
    public void passage(String de, String cle, String numero, String porte) { JsonObject o = new JsonObject(); o.addProperty("t", "passage"); o.addProperty("de", de); o.addProperty("cle", cle); o.addProperty("numero", numero); o.addProperty("porte", porte); ligne.dire(o); }
    public void sortir() { sortir(null); }
    /** par : la porte de sortie d'une traversée ; l'univers vérifie que nos derniers pas y mènent. */
    public void sortir(String par) { voyage = false; vivants.tenu = null; dedans = false; menu = null; calques.clear(); voile[3] = 0; clair = 0; immobile = false; oeil = -1; JsonObject o = new JsonObject(); o.addProperty("t", "sors"); if (par != null) o.addProperty("porte", par); ligne.dire(o); }
    /** Avance d'autant de pas de 1/60 s que le temps passé. avance, cote : -1 à 1. */
    public void marcher(float avance, float cote, boolean saut, boolean course, float lacet) { marcher(avance, cote, (saut ? Pas.SAUT : 0) | (course ? Pas.COURSE : 0), lacet); }
    /** Un bouton touché entre deux pas, ou un choix : part avec le prochain, une seule fois. */ public int impulsions; public void choisir(int n) { impulsions = impulsions & 15 | (n & 15) << 4; }
    /** b : les boutons tenus (Pas.SAUT, COURSE, AGIR, SERVIR, un choix). */
    public void marcher(float avance, float cote, int b, float lacet) { marcher(avance, cote, b, lacet, 0); }
    /** tangage : vers le haut, en radians ; ne sert que si la scène dit `vise`. */
    public void marcher(float avance, float cote, int b, float lacet, float tangage) {
        double t = maintenant(); if (!chargee) { dernier = t; return; } demanderTemps(); reste = Math.min(reste + t - dernier, .25); double dt = t - dernier; dernier = t; Pas.Boite[] solides = solides(); double quand = futur(); bal += (balance() - bal) * (1 - java.lang.Math.exp(-dt * 12));
        while (reste >= Pas.D) { reste -= Pas.D; Pas.Commande k = new Pas.Commande(++seq, java.lang.Math.round(Math.clamp(-1f, 1f, avance) * 127), java.lang.Math.round(Math.clamp(-1f, 1f, cote) * 127), b | impulsions, lacet, incline() ? tangage : 0); impulsions = 0; avant.copier(corps); if (deviner) { double q = quand - reste; auPas = q; enAttente.add(new Attente(k, q)); if (enAttente.size() > 180) enAttente.poll(); pas(k, q, solides); double dy = corps.p[1] - avant.p[1]; if ((scene.plan != null || scene.arbre != null) && corps.sol && dy > .12) { avant.p[1] += dy; ecart.y -= dy; } } envoyer(k); }
        if (nPaquet > 0) partir(); ecart.mul(java.lang.Math.exp(-dt * 11));
    }
    /** Nos pas disent aussi vers où l'on penche. */ private boolean incline() { return scene.vise || scene.voyageur.flotte(); }
    private void envoyer(Pas.Commande k) { ByteBuffer b = ByteBuffer.allocate(incline() ? 15 : 11).order(java.nio.ByteOrder.LITTLE_ENDIAN); b.putInt(k.seq()).put((byte) k.avance()).put((byte) k.cote()).put((byte) k.boutons()).putFloat(k.lacet()); if (incline()) b.putFloat(k.tangage()); paquet.writeBytes(b.array()); if (++nPaquet >= 60) partir(); }
    private void partir() { byte[] c = paquet.toByteArray(); ByteBuffer b = ByteBuffer.allocate(c.length + (incline() ? 18 : scene.jeu ? 10 : 2)).order(java.nio.ByteOrder.LITTLE_ENDIAN); b.put((byte) (incline() ? 3 : scene.jeu ? 2 : 1)).put((byte) nPaquet); if (scene.jeu || incline()) b.putDouble(heure() - RETARD); if (incline()) b.putDouble(deviner ? auPas : futur()); b.put(c); ligne.dire(b.array()); paquet.reset(); nPaquet = 0; }
    /** Le serveur dit où on était après la touche `ack` : on repart de là et on refait les suivantes. L'écart se résorbe sans saut visible. */
    private void corriger(int ack) {
        if (!deviner) { avant.copier(corps); corps.copier(vrai); return; } double x = corps.p[0], y = corps.p[1], z = corps.p[2]; while (!enAttente.isEmpty() && enAttente.peek().k.seq() <= ack) enAttente.poll(); if (ack == 0) return;
        corps.copier(vrai); Pas.Boite[] solides = solides(); for (Attente k : enAttente) { avant.copier(corps); pas(k.k, k.t, solides); } double dx = x - corps.p[0], dy = y - corps.p[1], dz = z - corps.p[2], d = java.lang.Math.sqrt(dx * dx + dy * dy + dz * dz); if (d < 1e-6) return; corrections++; pireCorrection = java.lang.Math.max(pireCorrection, d); if (d < 3) ecart.add(dx, dy, dz); else ecart.zero();
    }
    /** Nos pieds, entre deux pas. */
    public Vector3d pieds() { double k = deviner ? reste / Pas.D : 1; return new Vector3d(avant.p[0] + (corps.p[0] - avant.p[0]) * k, avant.p[1] + (corps.p[1] - avant.p[1]) * k, avant.p[2] + (corps.p[2] - avant.p[2]) * k).add(ecart); }
    /** De combien l'œil monte et descend en marchant. */ public double balOeil() { return scene.balOeil == 0 ? 0 : bal * scene.balOeil * java.lang.Math.sin(maintenant() * java.lang.Math.PI * 2 / scene.balPeriode); }

    // --- ce qui se dresse face à nous : créatures, objets, projectiles --------------------------------------------------------------
    /** l : les dernières places dites (heure, x, y, z, lacet, figure, lumière, drapeaux). */
    private static final class Etre { final double[][] l = new double[8][]; int n; double fin = 1e18; float demi; int drapeaux; double[] der() { return l[n - 1 & 7]; } }
    private final Map<Integer, Etre> etres = new HashMap<>(); public int etres() { return etres.size(); }
    private void dresser(ByteBuffer b) {
        double h = b.getDouble(); if (!Double.isFinite(h)) throw new IllegalArgumentException("heure"); int n = b.getShort() & 65535; for (int i = 0; i < n; i++) { int id = b.getShort() & 65535, f = b.getShort() & 65535; float x = b.getFloat(), y = b.getFloat(), z = b.getFloat(); int la = b.get() & 255, lu = b.get() & 255, d = b.get() & 255, demi = b.get() & 255; if (!Float.isFinite(x + y + z) || etres.size() >= 8192 && !etres.containsKey(id)) continue; Etre e = etres.get(id); if (e == null || e.fin < 1e17) etres.put(id, e = new Etre()); e.l[e.n++ & 7] = new double[]{h, x, y, z, la * java.lang.Math.PI / 128, f, lu / 255.0, d}; e.demi = demi / 128f; e.drapeaux = d; }
        n = b.getShort() & 65535; for (int i = 0; i < n; i++) { Etre e = etres.get(b.getShort() & 65535); if (e != null) e.fin = h; }
    }
    /** Ce qui barre la route en ce moment, là où on le sait : le serveur a le dernier mot. */
    private Pas.Boite[] solides() { if (scene.plan == null && scene.arbre == null) return RIEN; List<Pas.Boite> r = new ArrayList<>(); vivants.solides(r, corps.p); for (Etre e : etres.values()) { if ((e.drapeaux & 1) == 0 || e.fin < 1e17) continue; double[] q = e.der(); if (Math.abs(q[1] - corps.p[0]) > 5 || Math.abs(q[3] - corps.p[2]) > 5) continue; r.add(new Pas.Boite(new double[]{q[1] - e.demi, -1e4, q[3] - e.demi}, new double[]{q[1] + e.demi, 1e4, q[3] + e.demi}, 0, new double[3])); } return r.toArray(RIEN); } private static final Pas.Boite[] RIEN = {};
    private final List<Peintre.Dresse> dresses = new ArrayList<>();
    public List<Peintre.Dresse> dresses(double t) {
        vivants.avancer(scene, t); peintre.vivants = vivants; peintre.tient = voyage && dedans; peintre.balance = (float) (balOeil() * bal); dresses.clear(); double q = t - RETARD; etres.values().removeIf(e -> e.fin <= q); for (var ee : etres.entrySet()) { Etre e = ee.getValue(); double[] a = null, b = null; for (double[] x : e.l) if (x != null) { if (x[0] <= q && (a == null || x[0] > a[0])) a = x; if (x[0] > q && (b == null || x[0] < b[0])) b = x; } if (a == null) { if (e.n > 1 || b[0] - q > RETARD * .5) continue; a = b; b = null; }
            double k = 0; if (b != null) { double de = Math.max(a[0], b[0] - RETARD), dx = b[1] - a[1], dy = b[2] - a[2], dz = b[3] - a[3]; if (dx * dx + dy * dy + dz * dz < 9) k = Math.max(0, Math.min(1, (q - de) / Math.max(1e-6, b[0] - de))); } else b = a;
            dresses.add(new Peintre.Dresse((int) a[5], a[1] + (b[1] - a[1]) * k, a[2] + (b[2] - a[2]) * k, a[3] + (b[3] - a[3]) * k, (float) a[4], (float) a[6], (int) a[7], ee.getKey())); } return dresses;
    }

    // --- ce qui se pose sur l'écran, et les bruits -------------------------------------------------------------------------------------
    /** p null : dans la tête. t : quand il naît ; 0 : tout de suite. */ public record Bruit(int son, float[] p, float volume, float portee, double t) {} public final Deque<Bruit> bruits = new ArrayDeque<>();
    /** Des images posées par l'univers : ce qu'on tient, une jauge, un tableau de fin. (figure, x, y, lumière, opacité) sur sa toile. */ public record Calque(float[][] l, boolean balance, boolean plein, double fin) {}
    private static final List<String> ORDRE = List.of("main", "barre", "avis", "ecran"); private final Map<String, Calque> calques = new HashMap<>(); public final float[] voile = new float[4]; /** Un éclair : la lumière ajoutée partout. */ public float clair;
    private void calques(JsonObject o) {
        for (var e : o.entrySet()) { if (!ORDRE.contains(e.getKey())) continue; if (e.getValue().isJsonNull()) { calques.remove(e.getKey()); continue; } JsonObject c = e.getValue().getAsJsonObject(); JsonArray l = c.getAsJsonArray("l"); if (l.size() > 512) throw new IllegalArgumentException("calque"); float[][] r = new float[l.size()][]; for (int i = 0; i < r.length; i++) { JsonArray a = l.get(i).getAsJsonArray(); r[i] = new float[]{a.get(0).getAsInt(), a.get(1).getAsFloat(), a.get(2).getAsFloat(), a.size() > 3 ? a.get(3).getAsFloat() : 1, a.size() > 4 ? a.get(4).getAsFloat() : 1}; for (float x : r[i]) if (!Float.isFinite(x) || Math.abs(x) > 1e5) throw new IllegalArgumentException("calque"); }
            calques.put(e.getKey(), new Calque(r, c.has("balance") && c.get("balance").getAsBoolean(), c.has("plein") && c.get("plein").getAsBoolean(), c.has("fin") ? c.get("fin").getAsDouble() : 1e18)); }
    }
    public Calque calque(String nom) { return calques.get(nom); }
    /** Par-dessus la scène, seulement quand on y est. */
    public void devant(int l, int h) {
        double t = heure(); List<Calque> r = new ArrayList<>(); for (String s : ORDRE) { Calque c = calques.get(s); if (c != null && c.fin > t) r.add(c); } double x = 0, y = 0; if (scene.balMain > 0) { double a = maintenant() * java.lang.Math.PI * 2 / scene.balMainPeriode; x = bal * scene.balMain * java.lang.Math.cos(a); y = bal * scene.balMain * Math.abs(java.lang.Math.sin(a)); } peintre.calques(scene.figures, r, l, h, (float) x, (float) y, voile, clair, chargee);
    }

    // --- ce qui bouge ------------------------------------------------------------------------------------------------------------
    private static final class Autre { final double[][] l = new double[8][]; int n, /** Son corps : celui de tout le monde, ou le sien (Tic). */ forme; final Peintre.Mobile m = new Peintre.Mobile(); void dire(double h, float x, float y, float z, float la, int a) { l[n++ & 7] = new double[]{h, x, y, z, la, a}; }
        /** Un dixième de seconde en retard, pour glisser d'une place connue à la suivante. */
        double[] a(double t) { double[] a = null, b = null; for (double[] q : l) if (q != null) { if (q[0] <= t && (a == null || q[0] > a[0])) a = q; if (q[0] > t && (b == null || q[0] < b[0])) b = q; } if (a == null) return b; if (b == null) return a; double k = Math.max(0, Math.min(1, (t - Math.max(a[0], b[0] - .06)) / Math.max(1e-6, b[0] - Math.max(a[0], b[0] - .06)))), d = java.lang.Math.IEEEremainder(b[4] - a[4], java.lang.Math.PI * 2); return new double[]{t, a[1] + (b[1] - a[1]) * k, a[2] + (b[2] - a[2]) * k, a[3] + (b[3] - a[3]) * k, a[4] + d * k, a[5]}; } }
    private final Map<Integer, Autre> autres = new HashMap<>(); private final Map<Integer, double[]> convois = new HashMap<>(); private Peintre.Mobile[] animes = {}; private Scene.Instance[] sources = {}; private Map<Integer, Scene.Chemin> chemins = new HashMap<>(); private final List<Peintre.Mobile> l = new ArrayList<>(), libres = new ArrayList<>(); private final Peintre.Mobile[] bords = new Peintre.Mobile[4]; private static final String[] GESTES = {"repos", "marche", "saut"};
    public int autres() { return autres.size(); } public int convois() { return convois.size(); }
    private void preparer() { for (double[] h : scene.horloges) horloges.base((int) h[0], h[1]); sources = Arrays.stream(scene.instances).filter(x -> x.mouv() != null).toArray(Scene.Instance[]::new); animes = new Peintre.Mobile[sources.length]; for (int i = 0; i < animes.length; i++) { Peintre.Mobile m = animes[i] = new Peintre.Mobile(); m.forme = sources[i].forme(); m.echelle = sources[i].echelle(); System.arraycopy(sources[i].teinte(), 0, m.teinte, 0, 3); } for (Scene.Chemin c : scene.chemins) chemins.put(c.h(), c); }
    /** Le cadre de la porte, à la taille de celui par où l'on vient : 4 bords. */
    public List<Peintre.Mobile> mobiles(double t, Peintre.Porte porte) {
        l.clear(); for (int i = 0; i < animes.length; i++) { Scene.Mouvement q = sources[i].mouv(); Peintre.Mobile m = animes[i]; double o = horloges.a(q.h(), t); m.m.set(sources[i].m()); switch (q.genre()) { case Scene.TOURNE -> m.m.rotate((float) (o * q.k() % (java.lang.Math.PI * 2)), q.axe()[0], q.axe()[1], q.axe()[2]); case Scene.VA -> { float d = q.ampl() * (float) (.5 - .5 * java.lang.Math.cos(o * q.k() * java.lang.Math.PI * 2)); m.m.translate(q.axe()[0] * d, q.axe()[1] * d, q.axe()[2] * d); } case Scene.ANIM -> os(m, q.anim(), o * q.k()); case Scene.PLACE -> { double u = futur(); m.cache = ((int) horloges.a(q.h() + 3, u) & (int) q.k()) != (int) q.ampl(); m.m.translationRotateScale((float) horloges.a(q.h(), u), (float) horloges.a(q.h() + 1, u), (float) horloges.a(q.h() + 2, u), 0, 0, 0, 1, m.echelle).mul(sources[i].m()); } default -> m.glisse = (float) (o * q.k() % 64); } l.add(m); }
        int n = 0; for (double[] c : convois.values()) { Scene.Chemin h = chemins.get((int) c[1]); if (h == null || c[0] < 0 || c[0] >= scene.convois.length) continue; float d = (float) Math.max(0, Math.min(horloges.a(h.h(), t) - c[2], h.loin()[h.loin().length - 1])); int k = 1; while (k < h.loin().length - 1 && h.loin()[k] < d) k++; float[] a = h.points()[k - 1], b = h.points()[k]; float g = (d - h.loin()[k - 1]) / Math.max(1e-6f, h.loin()[k] - h.loin()[k - 1]); if (libres.size() == n) libres.add(new Peintre.Mobile()); Peintre.Mobile m = libres.get(n++); m.forme = scene.convois[(int) c[0]]; m.m.translation(a[0] + (b[0] - a[0]) * g, a[1] + (b[1] - a[1]) * g, a[2] + (b[2] - a[2]) * g).rotateY(h.droit() ? 0 : (float) Math.atan2(a[2] - b[2], b[0] - a[0])); l.add(m); }
        for (Autre a : autres.values()) { double[] p = a.a(t - .12); if (p == null || a.forme < 0) continue; Peintre.Mobile m = a.m; m.forme = a.forme; m.m.translation((float) p[1], (float) p[2], (float) p[3]).rotateY((float) -p[4]); os(m, GESTES[Math.max(0, Math.min(2, (int) p[5]))], t); l.add(m); }
        if (porte != null && porte.triangles() == null && !scene.voyageur.flotte()) { float w = 0, h = 0; for (int i = 0; i < porte.contour().length; i += 2) { w = Math.max(w, porte.contour()[i]); h = Math.max(h, porte.contour()[i + 1]); } float e = .22f, z = .16f; for (int i = 0; i < 4; i++) { Peintre.Mobile m = bords[i] == null ? bords[i] = new Peintre.Mobile() : bords[i]; m.forme = scene.formes.size(); float[] b = i == 0 ? new float[]{-w - e, -e, w + e, 0} : i == 1 ? new float[]{-w - e, h, w + e, h + e} : i == 2 ? new float[]{-w - e, 0, -w, h} : new float[]{w, 0, w + e, h}; m.echelle = Math.max(b[2] - b[0], b[3] - b[1]);
            m.m.identity().translate((float) porte.p().x, (float) porte.p().y, (float) porte.p().z).mul(new Matrix4f(porte.droite().x, 0, porte.droite().z, 0, 0, 1, 0, 0, -porte.droite().z, 0, porte.droite().x, 0, 0, 0, 0, 1)).translate(b[0], b[1], -z).scale(b[2] - b[0], b[3] - b[1], z * 2); l.add(m); } }
        return l;
    }
    /** Les autres voyageurs seulement, chacun avec son numéro (`teinte` et place à nous) : pour les voir sans leur décor. */
    public Map<Integer, Peintre.Mobile> voyageurs(double t) { Map<Integer, Peintre.Mobile> r = new LinkedHashMap<>(); for (var e : autres.entrySet()) { Autre a = e.getValue(); double[] p = a.a(t - .12); if (p == null || a.forme < 0 || e.getKey() == 0) continue; Peintre.Mobile m = new Peintre.Mobile(); m.forme = a.forme; m.m.translation((float) p[1], (float) p[2], (float) p[3]).rotateY((float) -p[4]); os(m, GESTES[Math.max(0, Math.min(2, (int) p[5]))], t); r.put(e.getKey(), m); } return r; }
    private void os(Peintre.Mobile m, String anim, double t) { Forme f = formes[0][m.forme]; if (f.os.length == 0) return; if (m.os == null || m.os.length != f.os.length * 12) m.os = new float[f.os.length * 12]; f.poser(f.animation(anim), t, m.os); }

    // --- se servir de quelque chose --------------------------------------------------------------------------------------------------
    public JsonObject menu;
    /** Ce qu'on a devant soi, à portée de main ; ou null. */
    public Scene.Cible cible(Vector3d oeil, Vector3f regard) { Scene.Cible m = null; double best = .8; for (Scene.Cible c : scene.cibles) { double x = c.p()[0] - oeil.x, y = c.p()[1] - oeil.y, z = c.p()[2] - oeil.z, d = java.lang.Math.sqrt(x * x + y * y + z * z); if (d > 3 + c.r()) continue; double k = (x * regard.x + y * regard.y + z * regard.z) / Math.max(d, .01) + c.r() * .1; if (k > best) { best = k; m = c; } } return m; }
    public void agir(String cible) { JsonObject o = new JsonObject(); o.addProperty("t", "geste"); o.addProperty("cible", cible); ligne.dire(o); }
    public void bouton(String menu, String bouton) { JsonObject o = new JsonObject(); o.addProperty("t", "geste"); o.addProperty("menu", menu); o.addProperty("bouton", bouton); ligne.dire(o); }
    public void sonder() { JsonObject o = new JsonObject(); o.addProperty("t", "echo"); o.addProperty("n", maintenant()); ligne.dire(o); }
}
