package nexus.client;

import com.google.gson.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import net.minecraft.client.Minecraft;
import nexus.scene.Peintre;
import nexus.scene.Scene;
import org.joml.*;
import org.joml.Math;

/**
 * Un site 3D du web comme décor d'un univers (docs/PAGES.md). La page tourne dans le Chromium du joueur (MCEF) ; on lui dit où est l'œil, elle dessine, et son image se pose derrière la scène.
 * Elle a toujours deux ou trois images de retard. Chaque image porte dans son coin le numéro de l'œil qui l'a faite : on la remet dans la direction où elle a été vue, donc le cadre de la porte et le monde bougent ensemble.
 * Un univers ne donne qu'un nom ; l'adresse vient de la liste du mod, jamais du serveur.
 */
final class Pages implements Peintre.Fenetre {
    private static final org.slf4j.Logger JOURNAL = com.mojang.logging.LogUtils.getLogger(); private static final int LARGE = Integer.getInteger("nexus.page.large", 1600);
    record Site(String id, String nom, String adresse, String hote, String js) {} private static Map<String, Site> sites; /** Une famille de pages : tout ce qui commence par là se trouve à la même adresse (docs/LIEUX.md). */ private static final Map<String, Site> FAMILLES = new LinkedHashMap<>();
    /** Pour essayer chez soi des pages qui ne sont pas dans la liste : un dossier à nous (liste.json, ID.js, lieux/ID.json), dit au lancement du jeu. Jamais par un serveur. */ private static final String ICI = System.getProperty("nexus.pages", "");
    private static String ici(String f) { if (ICI.isEmpty()) return ""; try { return java.nio.file.Files.readString(java.nio.file.Path.of(ICI, f)); } catch (IOException e) { return ""; } }
    private static String lire(String f) { String chez = ici(f); if (!chez.isEmpty()) return chez; try (InputStream s = Pages.class.getResourceAsStream("/assets/nexus/pages/" + f)) { return s == null ? "" : new String(s.readAllBytes(), StandardCharsets.UTF_8); } catch (IOException e) { return ""; } }
    /** Lue dans le mod lui-même : un pack de ressources n'y ajoute rien. */
    static Map<String, Site> sites() {
        if (sites == null) { Map<String, Site> m = new LinkedHashMap<>(); String essai = System.getProperty("nexus.page.essai", ""); for (var e : JsonParser.parseString(lire("liste.json")).getAsJsonObject().entrySet()) { JsonObject o = e.getValue().getAsJsonObject(); String u = essai.isEmpty() ? o.get("adresse").getAsString() : essai; boolean f = e.getKey().endsWith("/"); (f ? FAMILLES : m).put(e.getKey(), new Site(e.getKey(), o.get("nom").getAsString(), u, java.net.URI.create(u).getHost(), o.has("js") ? o.get("js").getAsString() : e.getKey() + ".js")); } sites = m; } return sites;
    }
    /** Une page de la liste, ou une de ses familles : « px/mon-monde ». Rien d'autre que des lettres, des chiffres et des tirets ne va dans l'adresse. */
    static Site trouver(String id) { Site s = sites().get(id); if (s != null) return s; int i = id.indexOf('/') + 1; Site f = FAMILLES.get(id.substring(0, i)); String q = id.substring(i); return f == null || !q.matches("[a-z0-9][a-z0-9-]{0,63}") ? null : new Site(id, q, f.adresse + q, f.hote, f.js); }
    static JsonArray connues() { JsonArray a = new JsonArray(); if (Telephone.possible()) { sites().keySet().forEach(a::add); FAMILLES.keySet().forEach(f -> a.add(f + "*")); } return a; }

    /** La page elle-même (Chromium.page) : seule à connaître MCEF. */
    interface Toile { /** À chaque image, tant que ce n'est pas vrai : le navigateur démarre. */ boolean pret(); void taille(int l, int h); void js(String s); int texture(); void fermer(); String panne(); }
    /** Un étage du site, comme il le raconte. */ record Etage(String nom, double taille) {}
    private record Oeil(int n, Quaternionf q, float tx, float ty, long quand) {}
    final Site site; private final Toile toile; private final Oeil[] yeux = new Oeil[256]; private int n, l, h; private boolean fermee; private final List<Etage> etages = new ArrayList<>();
    /** Ce que dit la dernière image : l'œil qui l'a faite ; à quel point c'est le nôtre (0 : la page mène). */ private int de = -1; private float k; boolean zoome; int posee = -1; private String non; private boolean vue; /** Le retard d'une image, en secondes. */ private double retard = .05; private long images, perdues, debut;
    private Vector3d avant; private long tAvant; /** Ce que la page dessine de trop : la tête tourne pendant que l'image arrive. */ private float marge; private final Vector3d elan = new Vector3d();
    Pages(String id) { site = trouver(id); if (site == null || !Telephone.possible()) { toile = null; non = site == null ? "Cette page n'est pas dans la liste du mod" : "Il manque le navigateur (MCEF)"; } else toile = Chromium.page(this, declaree(id) + lire(site.js) + "\n" + lire("noyau.js")); }
    /** Ce qu'un ploxion ne dit pas encore de lui-même, seulement pour qui l'essaie chez soi (nexus.pages). */ private static String declaree(String id) { String d = ici("lieux/" + id.substring(id.indexOf('/') + 1) + ".json"); return d.isEmpty() ? "" : "window.NEXUS_LIEU = " + d + ";\n"; }

    // --- ce qu'elle dit ------------------------------------------------------------------------------------------------------------
    void dit(String s) {
        try { JsonObject o = JsonParser.parseString(s).getAsJsonObject(); switch (o.get("t").getAsString()) {
            case "pret" -> { etages.clear(); for (JsonElement e : o.getAsJsonArray("etages")) if (etages.size() < 32) { JsonObject q = e.getAsJsonObject(); etages.add(new Etage(Scene.texte(q.get("nom").getAsString(), 40), q.get("taille").getAsDouble())); } jeu = o.has("jeu") && o.get("jeu").getAsBoolean(); plus = o.has("plus") && o.get("plus").getAsBoolean(); veut = -1; JOURNAL.info("Page {} : prête, {} étages", site.id, etages.size()); }
            case "etage" -> { int e = o.get("n").getAsInt(); if (e >= 0 && e < etages.size()) { posee = e; arrive = net.minecraft.Util.getMillis(); } } case "plus" -> Ailleurs.annoncer(Scene.texte(o.get("mot").getAsString(), 40)); case "non" -> panne(Scene.texte(o.get("mot").getAsString(), 60)); default -> { } } } catch (RuntimeException e) { panne("La page a changé"); }
    }
    long arrive;
    void panne(String m) { if (non == null) { non = m; JOURNAL.info("Page {} : {}", site == null ? "?" : site.id, m); } }
    /** Le coin d'une image : 8 bits à nous, l'œil, la part, le zoom, l'étage. Un coin illisible : elle n'est pas de nous, on garde ce qu'on savait. */
    void coin(int bits) { if (bits >>> 24 != 0xB2) { perdues++; return; } images++; de = bits >>> 12 & 4095; k = (bits >>> 6 & 63) / 63f; zoome = (bits >>> 5 & 1) != 0; Oeil o = yeux[de & 255]; if (o != null && o.n == de) { vue = true; double r = (System.nanoTime() - o.quand) / 1e9; if (r < 1) retard += (r - retard) * .1; } }
    /** Pourquoi elle ne viendra pas ; null : tout va bien. */ String non() { return non != null ? non : toile.panne(); }
    boolean prete() { return non() == null && !etages.isEmpty() && vue && toile.texture() != 0; }
    float avancement() { return prete() ? 1 : etages.isEmpty() ? .2f : .8f; }
    /** Ce qu'on peut y faire, dit une fois en entrant. */ String aide() { return etages.size() > 1 ? " · molette : zoomer" : (jeu ? " · clic : jouer" : "") + (plus ? " · molette : une dimension de plus" : ""); }
    String titre(int e) { if (e < 0 || e >= etages.size()) return ""; Etage x = etages.get(e); return x.taille <= 0 ? x.nom : x.nom + " · " + longueur(x.taille); }
    private static final double AL = 9.4607e15, UA = 1.495978707e11;
    static String longueur(double m) { return m < .1 ? nombre(m * 1000) + " mm" : m < 1 ? nombre(m * 100) + " cm" : m < 1000 ? nombre(m) + " m" : m < 1e10 ? nombre(m / 1000) + " km" : m < AL / 10 ? nombre(m / UA) + " fois la distance au Soleil" : m < 1e6 * AL ? nombre(m / AL) + " années de lumière" : nombre(m / AL / 1e9) + " milliards d'années de lumière"; }
    private static String nombre(double x) { return x >= 100 ? String.format(Locale.FRANCE, "%,d", java.lang.Math.round(x)).replaceAll("[\\u202F\\u00A0]", " ") : String.format(Locale.FRANCE, x >= 10 || x == java.lang.Math.rint(x) ? "%.0f" : "%.1f", x); }

    // --- les étages ----------------------------------------------------------------------------------------------------------------
    /** Où on l'a envoyée ; −1 : nulle part. */ private int veut = -1; private double cran; private long redit, voulu;
    /** La molette : un cran, un étage ; plusieurs d'affilée, plusieurs étages. d > 0 : vers le grand. */
    void molette(double d) { if (!prete() || posee < 0) return; if (joue) { toile.js("NX.roule(" + (d > 0 ? 1 : -1) + ")"); return; } if (etages.size() == 1) { if (plus) toile.js("NX.plus(" + (d > 0 ? -1 : 1) + ")"); return; } if (d * cran < 0) cran = 0; cran += d; int p = (int) cran, m = etages.size(); if (p == 0) return; cran -= p; int ou = java.lang.Math.floorMod((veut >= 0 ? veut : posee) + p, m), loin = java.lang.Math.floorMod(ou - posee + m / 2, m) - m / 2; if (Math.abs(loin) <= 5) aller(ou); }
    private void aller(int e) { veut = e; voulu = net.minecraft.Util.getMillis(); toile.js("NX.aller(" + e + ")"); }
    /** L'étage où l'univers nous sait et celui de la page finissent d'accord : dedans, c'est la page qui mène ; à la porte, l'univers. Rend l'étage à demander à l'univers, ou −1. */
    int accorder(int univers, boolean dedans) {
        if (etages.isEmpty() || posee < 0 || zoome) return -1; long t = net.minecraft.Util.getMillis(); if (veut == posee || t - voulu > 4000) veut = -1;
        if (posee == univers) redit = 0; else if (t > redit && veut < 0) { redit = t + 1000; if (dedans) return posee; aller(univers); } return -1;
    }

    // --- y jouer : sa caméra, ses touches, sa souris (pages/ploxion.js) ----------------------------------------------------------------
    /** Ce qu'elle sait faire. */ boolean jeu, plus; /** Ses commandes sont à elle ; on ne bouge plus. */ boolean joue; private float y0, x0; private final Set<Integer> bas = new HashSet<>();
    void jouer(boolean oui) { var j = Minecraft.getInstance().player; if (oui == joue || oui && (!jeu || !prete() || j == null)) return; joue = oui; bas.clear(); toile.js("NX.jouer(" + oui + ")"); if (j != null) { y0 = j.getYRot(); x0 = j.getXRot(); } Ailleurs.annoncer(oui ? "Échap : arrêter de jouer" : titre(posee)); }
    /** La tête ne tourne pas : ce que la souris a fait va à la page. */
    void souris() { var j = Minecraft.getInstance().player; if (!joue || j == null) return; float dx = (j.getYRot() - y0) / .15f, dy = (j.getXRot() - x0) / .15f; if (Math.abs(x0) > 60) x0 = 0; j.setYRot(y0); j.setXRot(x0); j.yRotO = j.yHeadRot = j.yHeadRotO = j.yBodyRot = y0; j.xRotO = x0; if (dx != 0 || dy != 0) toile.js(String.format(Locale.ROOT, "NX.bouge(%.1f,%.1f)", dx, dy)); }
    void bouton(int n, boolean b) { if (joue && n < 3) toile.js("NX.bouton(" + (n == 1 ? 2 : n == 2 ? 1 : 0) + "," + b + ")"); }
    /** Les touches de marche de Minecraft deviennent celles de tous les jeux du web (W A S D), où qu'elles soient sur ce clavier. */
    void touche(int k, int scan, boolean b) { var o = Minecraft.getInstance().options; String c = null, t = null; int i = 0; for (var m : List.of(o.keyUp, o.keyLeft, o.keyDown, o.keyRight)) { if (m.matches(k, scan)) t = "wasd".substring(i, i + 1); i++; } if (t == null && k >= 65 && k <= 90) t = String.valueOf((char) (k + 32)); if (t != null) c = "Key" + t.toUpperCase(Locale.ROOT); else if (k >= 48 && k <= 57) c = "Digit" + (t = String.valueOf((char) k)); else switch (k) { case 32 -> { c = "Space"; t = " "; } case 257 -> c = t = "Enter"; case 258 -> c = t = "Tab"; case 262 -> c = t = "ArrowRight"; case 263 -> c = t = "ArrowLeft"; case 264 -> c = t = "ArrowDown"; case 265 -> c = t = "ArrowUp"; case 340 -> { c = "ShiftLeft"; t = "Shift"; } case 341 -> { c = "ControlLeft"; t = "Control"; } default -> { return; } } if (b ? bas.add(k) : bas.remove(k)) toile.js("NX.touche(" + b + ",'" + c + "','" + t + "')"); }
    /** Sa caméra à elle est encore à l'écran : rien du nôtre par-dessus. */ boolean mene() { return joue || k < .98f && !zoome && vue; }

    // --- où est l'œil ----------------------------------------------------------------------------------------------------------------
    /** @param vue du monde vers l'œil ; porte : on regarde par elle, la page ne dessine que ce qu'elle montre ; echelle : combien de mètres de la page dans un des nôtres. */
    void regarder(Vector3d oeil, Matrix4f vue, Matrix4f projection, Peintre.Porte porte, int etage, float echelle) {
        if (non() != null) return; var f = Minecraft.getInstance().getMainRenderTarget(); float r = Math.min(1, LARGE / (float) f.width); int a = Math.max(320, (int) (f.width * r)) & ~1, b = Math.max(180, (int) (f.height * r)) & ~1; if (a != l || b != h) toile.taille(l = a, h = b); if (!toile.pret() || etages.isEmpty()) return;
        long t = System.nanoTime(); double dt = (t - tAvant) / 1e9; if (avant != null && dt > 0 && dt < .25 && avant.distanceSquared(oeil) < 25) elan.lerp(new Vector3d(oeil).sub(avant).div(dt), 1 - java.lang.Math.exp(-dt * 14)); else if (dt >= .25 || avant == null || avant.distanceSquared(oeil) >= 25) elan.zero(); avant = new Vector3d(oeil); tAvant = t;
        Quaternionf q = vue.getUnnormalizedRotation(new Quaternionf()); float ty = 1 / Math.abs(projection.m11()), rap = l / (float) h, tx; Oeil d = yeux[n & 255]; float vite = d == null ? 0 : 2 * Math.safeAcos(Math.min(1, Math.abs(d.q.dot(q)))) / (float) Math.max(.004, (t - d.quand) / 1e9); marge = Math.max(Math.min(.9f, vite * (float) retard * 1.4f), marge * (float) java.lang.Math.exp(-Math.min(.1, dt) * 5)); float voulu = ty * 1.14f + marge;
        if (porte != null) { Vector3f c = new Vector3f(); int m = porte.contour().length / 2; Vector3f[] w = new Vector3f[m]; for (int i = 0; i < m; i++) { w[i] = new Vector3f((float) (porte.p().x - oeil.x) + porte.droite().x * porte.contour()[i * 2], (float) (porte.p().y - oeil.y) + porte.contour()[i * 2 + 1], (float) (porte.p().z - oeil.z) + porte.droite().z * porte.contour()[i * 2]); c.add(w[i]); } if (c.lengthSquared() > 1e-6f) { c.normalize(); if (Math.abs(c.y) < .98f) { Quaternionf g = new Matrix4f().lookAlong(c, new Vector3f(0, 1, 0)).getUnnormalizedRotation(new Quaternionf()); float x = 0; for (Vector3f v : w) { g.transform(v); x = v.z > -.05f ? 99 : Math.max(x, Math.max(Math.abs(v.y), Math.abs(v.x) / rap) / -v.z); } x = x * 1.6f + .12f; if (x < voulu) { q = g; voulu = Math.max(.07f, x); } } } }
        ty = Math.min(voulu, 2.7f); tx = ty * rap; n = n + 1 & 4095; yeux[n & 255] = new Oeil(n, q, tx, ty, t); Vector3f x = q.transformInverse(new Vector3f(0, 0, -1)), y = q.transformInverse(new Vector3f(0, 1, 0)); double p = Math.min(.1, retard); Vector3d o = new Vector3d(elan).mul(p).add(oeil).mul(echelle);
        toile.js(String.format(Locale.ROOT, "NX.o(%d,%d,%.4f,%.4f,%.4f,%.5f,%.5f,%.5f,%.5f,%.5f,%.5f,%.3f,%b%s)", n, etage, o.x, o.y, o.z, x.x, x.y, x.z, y.x, y.y, y.z, java.lang.Math.toDegrees(2 * java.lang.Math.atan(ty)), porte != null, porte == null ? "" : String.format(Locale.ROOT, ",[%.4f,%.4f,%.5f,%.5f]", porte.p().x * echelle, porte.p().z * echelle, porte.droite().x, porte.droite().z)));
        if (debut == 0) debut = t; if (t - debut > 10_000_000_000L) { JOURNAL.info("Page {} : {} images/s en {}×{}, {} illisibles, retard {} ms", site.id, java.lang.Math.round(images / ((t - debut) / 1e9)), l, h, perdues, java.lang.Math.round(retard * 1000)); debut = t; images = perdues = 0; }
    }
    /** La dernière image, dans la direction où elle a été vue. Pendant un zoom la page mène : son image remplit l'écran. */
    @Override public Peintre.Page pour(Peintre.Image im) {
        if (toile == null || toile.texture() == 0 || de < 0) return null; Quaternionf q = im.vue().getUnnormalizedRotation(new Quaternionf()); float ty = 1 / Math.abs(im.projection().m11()), tx = 1 / Math.abs(im.projection().m00()); Oeil o = yeux[de & 255]; if (o != null && o.n == de) { q.slerp(o.q, k); tx += (o.tx - tx) * k; ty += (o.ty - ty) * k; }
        return new Peintre.Page(toile.texture(), q.get(new Matrix3f()), tx, ty, 6f / Math.max(1, h));
    }
    void fermer() { if (!fermee && toile != null) toile.fermer(); fermee = true; }
}
