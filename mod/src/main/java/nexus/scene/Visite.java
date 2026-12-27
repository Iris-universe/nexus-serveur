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
    public final Ligne ligne; public final Peintre peintre; public Scene scene; public final Horloges horloges = new Horloges(); private volatile String souci; private final AtomicInteger restent = new AtomicInteger(1), lus = new AtomicInteger(); private int total = 1; private final Queue<Runnable> prets = new ConcurrentLinkedQueue<>(); private final Forme[][] formes = {{}}; private byte[][] sons = {}; private boolean chargee, dehors; private final List<Runnable> enRetard = new ArrayList<>();
    /** Où se trouve l'heure du serveur par rapport à la nôtre : la réponse la plus rapide a raison. */ private double decalage = -1e18; private final double[] ecarts = new double[64]; private int nEcarts;

    public Visite(String adresse, Path cache, JsonObject capacites, Peintre p) {
        peintre = p; JsonObject b = new JsonObject(); b.addProperty("t", "bonjour"); b.addProperty("scene", Scene.VERSION); b.add("cap", capacites); ligne = new Ligne(adresse, cache, b);
    }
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
        if (souci() != null) return; double m = maintenant(); if (scene != null && m - signe > 5) { signe = m; sonder(); } try { for (Object o; (o = ligne.suivant()) != null; ) if (o instanceof JsonObject j) recu(j); else etat((ByteBuffer) o); for (Runnable r; (r = prets.poll()) != null; ) r.run(); if (!chargee && scene != null && restent.get() == 0 && prets.isEmpty() && peintre.avancer(4)) { peintre.scene(scene); preparer(); chargee = true; } else if (!chargee && scene != null) peintre.avancer(4); }
        catch (RuntimeException e) { souci = "Cet univers a envoyé quelque chose de faux"; System.err.println("[nexus-scene] " + e); }
    }
    /** Regarder sans rien dire : un signe toutes les 5 s, sinon l'univers nous croit partis. Il donne aussi l'aller-retour. */ private double signe;
    private void lire(String e, java.util.function.Consumer<byte[]> f) { restent.incrementAndGet(); LECTEURS.execute(() -> { try { if (dehors) return; f.accept(ligne.fichier(e)); lus.incrementAndGet(); restent.decrementAndGet(); } catch (Exception x) { if (souci == null) souci = "Une partie de cet univers n'arrive pas"; System.err.println("[nexus-scene] " + x); } }); }
    private static <T> T texte(byte[] b, Class<T> c) { return c.cast(JsonParser.parseString(new String(b, java.nio.charset.StandardCharsets.UTF_8))); }
    private void bienvenue(JsonObject o) {
        if (scene != null) throw new IllegalArgumentException("deux scènes"); Scene s = scene = new Scene(o); if (o.has("jeton") && o.get("jeton").getAsString().matches("[0-9a-f]{32}")) jeton = o.get("jeton").getAsString(); decaler(o.get("heure").getAsDouble()); sons = new byte[s.sons.size()][]; total = s.formes.size() + s.sons.size() + 2; lire(s.fDecor, b -> { var j = texte(b, JsonObject.class); s.decor(j); }); lire(s.fBoites, b -> s.boites(texte(b, JsonArray.class)));
        // les images d'abord : une forme cherche les siennes par leur nom
        AtomicInteger im = new AtomicInteger(s.images.size()); total += s.images.size(); for (int i = 0; i < s.images.size(); i++) { int k = i; lire(s.fImage.get(i), b -> { ByteBuffer p = Forme.png(b); prets.add(() -> { peintre.image(s.images.get(k), p); if (im.decrementAndGet() == 0) { enRetard.forEach(Runnable::run); enRetard.clear(); } }); }); }
        Map<String, List<Integer>> pareils = new LinkedHashMap<>(); for (int i = 0; i < s.formes.size(); i++) pareils.computeIfAbsent(s.fForme.get(i), k -> new ArrayList<>()).add(i); total += pareils.size() - s.formes.size(); pareils.forEach((e, l) -> lire(e, b -> { Forme f = Forme.lire(b); prets.add(() -> { Runnable r = () -> { for (int i : l) { ranger(i, f); peintre.forme(i, f); } }; if (im.get() > 0) enRetard.add(r); else r.run(); }); }));
        for (int i = 0; i < sons.length; i++) { int k = i; lire(s.fSon.get(i), b -> { son(b); sons[k] = b; }); } Forme c = Forme.cube(); ranger(s.formes.size(), c); peintre.forme(s.formes.size(), c); restent.decrementAndGet();
    }
    private void ranger(int i, Forme f) { if (formes[0].length <= i) formes[0] = Arrays.copyOf(formes[0], i + 1); formes[0][i] = f; }
    public Forme forme(int i) { return formes[0][i]; }
    /** WAV, 16 bits, une voix, 8 à 48 kHz, dix secondes au plus : rien d'autre. */
    public static void son(byte[] b) { ByteBuffer f = ByteBuffer.wrap(b).order(java.nio.ByteOrder.LITTLE_ENDIAN); if (b.length < 46 || b.length > 1 << 20 || f.getInt(0) != 0x46464952 || f.getInt(8) != 0x45564157 || f.getInt(12) != 0x20746D66 || f.getInt(16) != 16 || f.getShort(20) != 1 || f.getShort(22) != 1 || f.getInt(24) < 8000 || f.getInt(24) > 48000 || f.getShort(34) != 16 || f.getInt(36) != 0x61746164 || f.getInt(40) != b.length - 44) throw new IllegalArgumentException("son refusé"); }
    private void recu(JsonObject o) {
        switch (o.get("t").getAsString()) {
            case "bienvenue" -> bienvenue(o); case "jeton" -> { if (o.get("jeton").getAsString().matches("[0-9a-f]{32}")) jeton = o.get("jeton").getAsString(); } case "non" -> souci = Scene.texte(o.get("mot").getAsString(), 80); case "e" -> evenement(o);
            case "voyageur" -> { int i = o.get("id").getAsInt(); if (i != scene.moi && autres.size() < 256) autres.putIfAbsent(i, new Autre()); } case "part" -> autres.remove(o.get("id").getAsInt()); case "dedans" -> dedans = true;
            case "menu" -> menu = o; case "bagage" -> { byte[] b = Base64.getDecoder().decode(o.get("b").getAsString()); if (b.length > 64 && b.length <= 24_064) rendu = b; } case "echo" -> echo = (maintenant() - o.get("n").getAsDouble()) * 1000; default -> { }
        }
    }
    /** h : horloges changées ; n : objets posés sur un tapis ; x : objets arrivés. */
    private void evenement(JsonObject o) {
        if (o.has("tout")) convois.clear(); if (o.has("h")) for (JsonElement e : o.getAsJsonArray("h")) { JsonArray a = e.getAsJsonArray(); horloges.mettre(a.get(0).getAsInt(), a.get(1).getAsDouble(), a.get(2).getAsDouble(), a.get(3).getAsDouble()); }
        if (o.has("n")) for (JsonElement e : o.getAsJsonArray("n")) { JsonArray a = e.getAsJsonArray(); if (convois.size() < 20_000) convois.put(a.get(0).getAsInt(), new double[]{a.get(1).getAsInt(), a.get(2).getAsInt(), a.get(3).getAsDouble()}); } if (o.has("x")) for (JsonElement e : o.getAsJsonArray("x")) convois.remove(e.getAsInt());
    }
    private void decaler(double h) { double e = h - maintenant(); ecarts[nEcarts++ & 63] = e; double m = -1e18; for (int i = 0; i < Math.min(nEcarts, 64); i++) m = java.lang.Math.max(m, ecarts[i]); decalage = m; }
    private void etat(ByteBuffer b) {
        if (scene == null || b.get() != 1) throw new IllegalArgumentException("message"); double h = b.getDouble(); if (!Double.isFinite(h)) throw new IllegalArgumentException("heure"); decaler(h); int ack = b.getInt(), k = b.get();
        if ((k & 1) != 0) { for (double[] q : new double[][]{vrai.p, vrai.v, vrai.porte}) for (int i = 0; i < 3; i++) { q[i] = b.getDouble(); if (!Double.isFinite(q[i]) || Math.abs(q[i]) > 1e6) throw new IllegalArgumentException("place"); } vrai.sol = (k & 2) != 0; if (dedans && voyage) corriger(ack); }
        int n = b.getShort() & 65535; for (int i = 0; i < n; i++) { int id = b.getShort() & 65535; float x = b.getFloat(), y = b.getFloat(), z = b.getFloat(), l = b.getFloat(); int a = b.get(); Autre q = autres.get(id); if (q != null && Float.isFinite(x + y + z + l)) q.dire(h, x, y, z, l, a); }
    }

    // --- notre voyageur --------------------------------------------------------------------------------------------------------
    public final Pas.Corps corps = new Pas.Corps(); private final Pas.Corps vrai = new Pas.Corps(), avant = new Pas.Corps(); private final Deque<Pas.Commande> enAttente = new ArrayDeque<>(); private int seq; private double reste, dernier; /** Est-on dans cette scène ? */ public boolean voyage; private boolean dedans; private final Vector3d ecart = new Vector3d(); private final java.io.ByteArrayOutputStream paquet = new java.io.ByteArrayOutputStream(); private int nPaquet;
    /** Pour les mesures : sans deviner, chaque pas attend l'aller-retour. */ public boolean deviner = true; public int corrections; public double pireCorrection; public double echo = -1;
    /** porte null : au point de départ. p : les pieds, v : l'élan, dans la scène. */
    public void entrer(String porte, double[] p, double[] v, float lacet) {
        for (int i = 0; i < 3; i++) { corps.p[i] = p[i]; corps.v[i] = v[i]; corps.porte[i] = 0; } corps.sol = false; avant.copier(corps); vrai.copier(corps); enAttente.clear(); seq = 0; reste = 0; dernier = maintenant(); ecart.zero(); voyage = true; dedans = false; paquet.reset(); nPaquet = 0;
        JsonObject o = new JsonObject(); o.addProperty("t", "entre"); if (porte != null) { o.addProperty("porte", porte); o.add("p", liste(p)); o.add("v", liste(v)); } o.addProperty("lacet", lacet); ligne.dire(o);
    }
    private static JsonArray liste(double[] v) { JsonArray a = new JsonArray(); for (double x : v) a.add(x); return a; }
    /** Le nombre que cet univers a tiré pour nous : un bagage fait pour un autre ne vaut rien ici. Il change à chaque sortie. */ public String jeton = ""; /** Ce qu'il nous a donné en partant, pour l'univers d'où l'on vient. */ public byte[] rendu;
    public void bagage(byte[] b) { JsonObject o = new JsonObject(); o.addProperty("t", "bagage"); o.addProperty("b", Base64.getEncoder().encodeToString(b)); ligne.dire(o); }
    public void sortir() { voyage = false; dedans = false; menu = null; JsonObject o = new JsonObject(); o.addProperty("t", "sors"); ligne.dire(o); }
    /** Avance d'autant de pas de 1/60 s que le temps passé. avance, cote : -1 à 1. */
    public void marcher(float avance, float cote, boolean saut, boolean course, float lacet) {
        double t = maintenant(); reste = Math.min(reste + t - dernier, .25); double dt = t - dernier; dernier = t; int b = (saut ? Pas.SAUT : 0) | (course ? Pas.COURSE : 0);
        while (reste >= Pas.D) { reste -= Pas.D; Pas.Commande k = new Pas.Commande(++seq, java.lang.Math.round(Math.clamp(-1f, 1f, avance) * 127), java.lang.Math.round(Math.clamp(-1f, 1f, cote) * 127), b, lacet); avant.copier(corps); if (deviner) { enAttente.add(k); if (enAttente.size() > 180) enAttente.poll(); Pas.pas(corps, k, scene.voyageur, scene.boites, horloges::vitesse); } envoyer(k); }
        if (nPaquet > 0) partir(); ecart.mul(java.lang.Math.exp(-dt * 11));
    }
    private void envoyer(Pas.Commande k) { ByteBuffer b = ByteBuffer.allocate(11).order(java.nio.ByteOrder.LITTLE_ENDIAN); b.putInt(k.seq()).put((byte) k.avance()).put((byte) k.cote()).put((byte) k.boutons()).putFloat(k.lacet()); paquet.writeBytes(b.array()); if (++nPaquet >= 60) partir(); }
    private void partir() { byte[] c = paquet.toByteArray(), b = new byte[c.length + 2]; b[0] = 1; b[1] = (byte) nPaquet; System.arraycopy(c, 0, b, 2, c.length); ligne.dire(b); paquet.reset(); nPaquet = 0; }
    /** Le serveur dit où on était après la touche `ack` : on repart de là et on refait les suivantes. L'écart se résorbe sans saut visible. */
    private void corriger(int ack) {
        if (!deviner) { avant.copier(corps); corps.copier(vrai); return; } double x = corps.p[0], y = corps.p[1], z = corps.p[2]; while (!enAttente.isEmpty() && enAttente.peek().seq() <= ack) enAttente.poll(); if (ack == 0) return;
        corps.copier(vrai); for (Pas.Commande k : enAttente) { avant.copier(corps); Pas.pas(corps, k, scene.voyageur, scene.boites, horloges::vitesse); } double dx = x - corps.p[0], dy = y - corps.p[1], dz = z - corps.p[2], d = java.lang.Math.sqrt(dx * dx + dy * dy + dz * dz); if (d < 1e-6) return; corrections++; pireCorrection = java.lang.Math.max(pireCorrection, d); if (d < 3) ecart.add(dx, dy, dz); else ecart.zero();
    }
    /** Nos pieds, entre deux pas. */
    public Vector3d pieds() { double k = deviner ? reste / Pas.D : 1; return new Vector3d(avant.p[0] + (corps.p[0] - avant.p[0]) * k, avant.p[1] + (corps.p[1] - avant.p[1]) * k, avant.p[2] + (corps.p[2] - avant.p[2]) * k).add(ecart); }

    // --- ce qui bouge ------------------------------------------------------------------------------------------------------------
    private static final class Autre { final double[][] l = new double[8][]; int n; final Peintre.Mobile m = new Peintre.Mobile(); void dire(double h, float x, float y, float z, float la, int a) { l[n++ & 7] = new double[]{h, x, y, z, la, a}; }
        /** Un dixième de seconde en retard, pour glisser d'une place connue à la suivante. */
        double[] a(double t) { double[] a = null, b = null; for (double[] q : l) if (q != null) { if (q[0] <= t && (a == null || q[0] > a[0])) a = q; if (q[0] > t && (b == null || q[0] < b[0])) b = q; } if (a == null) return b; if (b == null) return a; double k = Math.max(0, Math.min(1, (t - Math.max(a[0], b[0] - .06)) / Math.max(1e-6, b[0] - Math.max(a[0], b[0] - .06)))), d = java.lang.Math.IEEEremainder(b[4] - a[4], java.lang.Math.PI * 2); return new double[]{t, a[1] + (b[1] - a[1]) * k, a[2] + (b[2] - a[2]) * k, a[3] + (b[3] - a[3]) * k, a[4] + d * k, a[5]}; } }
    private final Map<Integer, Autre> autres = new HashMap<>(); private final Map<Integer, double[]> convois = new HashMap<>(); private Peintre.Mobile[] animes = {}; private Scene.Instance[] sources = {}; private Map<Integer, Scene.Chemin> chemins = new HashMap<>(); private final List<Peintre.Mobile> l = new ArrayList<>(), libres = new ArrayList<>(); private final Peintre.Mobile[] bords = new Peintre.Mobile[4]; private static final String[] GESTES = {"repos", "marche", "saut"};
    public int autres() { return autres.size(); } public int convois() { return convois.size(); }
    private void preparer() { sources = Arrays.stream(scene.instances).filter(x -> x.mouv() != null).toArray(Scene.Instance[]::new); animes = new Peintre.Mobile[sources.length]; for (int i = 0; i < animes.length; i++) { Peintre.Mobile m = animes[i] = new Peintre.Mobile(); m.forme = sources[i].forme(); m.echelle = sources[i].echelle(); System.arraycopy(sources[i].teinte(), 0, m.teinte, 0, 3); } for (Scene.Chemin c : scene.chemins) chemins.put(c.h(), c); }
    /** Le cadre de la porte, à la taille de celui par où l'on vient : 4 bords. */
    public List<Peintre.Mobile> mobiles(double t, Peintre.Porte porte) {
        l.clear(); for (int i = 0; i < animes.length; i++) { Scene.Mouvement q = sources[i].mouv(); Peintre.Mobile m = animes[i]; double o = horloges.a(q.h(), t); m.m.set(sources[i].m()); switch (q.genre()) { case Scene.TOURNE -> m.m.rotate((float) (o * q.k() % (java.lang.Math.PI * 2)), q.axe()[0], q.axe()[1], q.axe()[2]); case Scene.VA -> { float d = q.ampl() * (float) (.5 - .5 * java.lang.Math.cos(o * q.k() * java.lang.Math.PI * 2)); m.m.translate(q.axe()[0] * d, q.axe()[1] * d, q.axe()[2] * d); } case Scene.ANIM -> os(m, q.anim(), o * q.k()); default -> m.glisse = (float) (o * q.k() % 64); } l.add(m); }
        int n = 0; for (double[] c : convois.values()) { Scene.Chemin h = chemins.get((int) c[1]); if (h == null || c[0] < 0 || c[0] >= scene.convois.length) continue; float d = (float) Math.max(0, Math.min(horloges.a(h.h(), t) - c[2], h.loin()[h.loin().length - 1])); int k = 1; while (k < h.loin().length - 1 && h.loin()[k] < d) k++; float[] a = h.points()[k - 1], b = h.points()[k]; float g = (d - h.loin()[k - 1]) / Math.max(1e-6f, h.loin()[k] - h.loin()[k - 1]); if (libres.size() == n) libres.add(new Peintre.Mobile()); Peintre.Mobile m = libres.get(n++); m.forme = scene.convois[(int) c[0]]; m.m.translation(a[0] + (b[0] - a[0]) * g, a[1] + (b[1] - a[1]) * g, a[2] + (b[2] - a[2]) * g).rotateY((float) Math.atan2(a[2] - b[2], b[0] - a[0])); l.add(m); }
        for (Autre a : autres.values()) { double[] p = a.a(t - .12); if (p == null || scene.formeVoyageur < 0) continue; Peintre.Mobile m = a.m; m.forme = scene.formeVoyageur; m.m.translation((float) p[1], (float) p[2], (float) p[3]).rotateY((float) -p[4]); os(m, GESTES[Math.max(0, Math.min(2, (int) p[5]))], t); l.add(m); }
        if (porte != null) { float w = 0, h = 0; for (int i = 0; i < porte.contour().length; i += 2) { w = Math.max(w, porte.contour()[i]); h = Math.max(h, porte.contour()[i + 1]); } float e = .22f, z = .16f; for (int i = 0; i < 4; i++) { Peintre.Mobile m = bords[i] == null ? bords[i] = new Peintre.Mobile() : bords[i]; m.forme = scene.formes.size(); float[] b = i == 0 ? new float[]{-w - e, -e, w + e, 0} : i == 1 ? new float[]{-w - e, h, w + e, h + e} : i == 2 ? new float[]{-w - e, 0, -w, h} : new float[]{w, 0, w + e, h}; m.echelle = Math.max(b[2] - b[0], b[3] - b[1]);
            m.m.identity().translate((float) porte.p().x, (float) porte.p().y, (float) porte.p().z).mul(new Matrix4f(porte.droite().x, 0, porte.droite().z, 0, 0, 1, 0, 0, -porte.droite().z, 0, porte.droite().x, 0, 0, 0, 0, 1)).translate(b[0], b[1], -z).scale(b[2] - b[0], b[3] - b[1], z * 2); l.add(m); } }
        return l;
    }
    private void os(Peintre.Mobile m, String anim, double t) { Forme f = formes[0][m.forme]; if (f.os.length == 0) return; if (m.os == null || m.os.length != f.os.length * 12) m.os = new float[f.os.length * 12]; f.poser(f.animation(anim), t, m.os); }

    // --- se servir de quelque chose --------------------------------------------------------------------------------------------------
    public JsonObject menu;
    /** Ce qu'on a devant soi, à portée de main ; ou null. */
    public Scene.Cible cible(Vector3d oeil, Vector3f regard) { Scene.Cible m = null; double best = .8; for (Scene.Cible c : scene.cibles) { double x = c.p()[0] - oeil.x, y = c.p()[1] - oeil.y, z = c.p()[2] - oeil.z, d = java.lang.Math.sqrt(x * x + y * y + z * z); if (d > 3 + c.r()) continue; double k = (x * regard.x + y * regard.y + z * regard.z) / Math.max(d, .01) + c.r() * .1; if (k > best) { best = k; m = c; } } return m; }
    public void agir(String cible) { JsonObject o = new JsonObject(); o.addProperty("t", "geste"); o.addProperty("cible", cible); ligne.dire(o); }
    public void bouton(String menu, String bouton) { JsonObject o = new JsonObject(); o.addProperty("t", "geste"); o.addProperty("menu", menu); o.addProperty("bouton", bouton); ligne.dire(o); }
    public void sonder() { JsonObject o = new JsonObject(); o.addProperty("t", "echo"); o.addProperty("n", maintenant()); ligne.dire(o); }
}
