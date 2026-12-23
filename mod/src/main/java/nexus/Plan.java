package nexus;

import com.google.gson.*;
import java.io.*;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.zip.*;
import net.minecraft.core.Direction;

/**
 * Un bion inventé, en données : sa forme (16 x 16 x 16 cases), ses composants à leur vraie taille, son comportement, ses auteurs, sa version.
 * Le même calcul chez le joueur (pour montrer) et sur le serveur (pour décider). Format : docs/ARCHITECTURE.md, « Les plans ».
 * Mutable pour l'écran de l'établi ; partout ailleurs on ne le touche plus une fois lu.
 */
public final class Plan {
    public static final int N = 16, CASES = N * N * N, COMPOSANTS_MAX = 24, BLOCS_MAX = 32, LIENS_MAX = 8, OCTETS_MAX = 31000, MORCEAUX_MAX = 220;
    public static final List<Integer> TAILLES = List.of(16, 32, 48, 64, 96, 128);
    private static final int[] PALETTE = {0x1E212C, 0x3A3F52, 0x8F98B4, 0xE8ECF8, 0xE07A2C, 0xE25C3E, 0xF0C850, 0x46BE78, 0x1C5C46, 0x40D0E2, 0x3C6AE0, 0x9A8CFF, 0xE664F0, 0xF4A6C0, 0x8A5A3A, 0xD6C09A};

    /** Un composant : son premier coin en mm dans le cube, et son orientation (Rot). Au repos il est à plat, son dessus vers le haut. */
    public record Compo(String id, int x, int y, int z, int rot) {
        public Catalogue.Piece piece() { return Catalogue.PIECES.get(id); }
        public int dim(int a) { return Rot.dim(rot, piece().mm(), Direction.Axis.values()[a]); }
        public int min(int a) { return a == 0 ? x : a == 1 ? y : z; }
        public int max(int a) { return min(a) + dim(a); }
        public Direction dessus() { return Rot.tourner(rot, Direction.UP); }
        public Compo en(int[] c) { return new Compo(id, c[0], c[1], c[2], rot); }
        boolean croise(Compo o) { for (int a = 0; a < 3; a++) if (min(a) >= o.max(a) || o.min(a) >= max(a)) return false; return true; }
        /** Ses boîtes à sa place : x0 y0 z0 x1 y1 z1, couleur, s'allume. */
        public List<float[]> boites() {
            List<float[]> l = new ArrayList<>(); int[] m = piece().mm(); List<float[]> v = piece().vue().isEmpty() ? List.of(new float[]{0, 0, 0, m[0], m[1], m[2], 0x8F98B4, 0}) : piece().vue();
            for (float[] b : v) { double[] p = Rot.tourner(rot, b[0] - m[0] / 2.0, b[1] - m[1] / 2.0, b[2] - m[2] / 2.0), q = Rot.tourner(rot, b[3] - m[0] / 2.0, b[4] - m[1] / 2.0, b[5] - m[2] / 2.0); float[] o = new float[8]; o[6] = b[6]; o[7] = b[7];
                for (int a = 0; a < 3; a++) { double c = min(a) + dim(a) / 2.0; o[a] = (float) (c + Math.min(p[a], q[a])); o[a + 3] = (float) (c + Math.max(p[a], q[a])); } l.add(o); }
            return l;
        }
    }
    /** Un bloc de comportement, sa valeur, sa place sur la feuille, et les blocs qui viennent après. */
    public record Bloc(Programme.Sorte sorte, int p, int x, int y, List<Integer> vers) { public String texte() { return sorte.dire(p); } }
    /** Ce qui ne va pas : `bloque` = on ne peut pas le fabriquer. */
    public record Souci(boolean bloque, String texte, int composant, int bloc, /** Où, en mm ; ou null. */ double[] ou) { Souci(boolean b, String t, int c, int k) { this(b, t, c, k, null); } }

    public String nom = "Mon bion"; public int mm = 48; public byte[] forme = new byte[CASES]; public int[] couleurs = PALETTE.clone();
    public final List<Compo> composants = new ArrayList<>(); public final List<Bloc> blocs = new ArrayList<>(); public final List<String> auteurs = new ArrayList<>(); public int version = 1;
    /** Son dessin en 3D ; null : seulement l'ancienne forme en cases (`forme`), dont tout le reste se déduit. */ public Croquis dessin;
    /** Comment il se monte sur les autres : donné par l'univers de l'établi, jamais par le joueur. */ JsonObject montage;

    public static int i(int x, int y, int z) { return y << 8 | z << 4 | x; }
    static boolean dans(int x, int y, int z) { return (x | y | z) >= 0 && x < N && y < N && z < N; }
    public int v() { return mm / N; }
    /** Une boîte vide, une case d'épaisseur : le départ. */
    public static Plan neuf(int mm) { Plan p = new Plan(); p.mm = mm; p.remplir(0, 3); return p; }
    /** quoi : 0 boîte creuse, 1 boîte pleine, 2 boule creuse, 3 cylindre creux. */
    public void remplir(int quoi, int couleur) {
        for (int y = 0; y < N; y++) for (int z = 0; z < N; z++) for (int x = 0; x < N; x++) {
            double r = Math.hypot(x - 7.5, z - 7.5), s = Math.hypot(r, y - 7.5); boolean bord = x == 0 || y == 0 || z == 0 || x == N - 1 || y == N - 1 || z == N - 1;
            boolean la = switch (quoi) { case 0 -> bord; case 1 -> true; case 2 -> s <= 8 && s > 6.7; default -> r <= 8 && (r > 6.7 || y == 0 || y == N - 1); }; forme[i(x, y, z)] = (byte) (la ? couleur : 0);
        }
    }

    // --- lire et écrire --------------------------------------------------------------------------------------------------------------
    private static void exiger(boolean b, String m) { if (!b) throw new IllegalStateException("plan : " + m); }
    /** Rien n'est cru : ce qui sort d'ici a été relu valeur par valeur, le reste est oublié. */
    public static Plan lire(JsonObject o) {
        try {
            Plan p = new Plan(); exiger(o.get("plan").getAsInt() == 1, "ce mod lit les plans version 1"); p.mm = o.get("mm").getAsInt(); exiger(TAILLES.contains(p.mm), "taille " + TAILLES); p.nom = propre(Univers.texte(o, "nom", ""), 32); if (p.nom.isEmpty()) p.nom = "Mon bion";
            JsonArray c = o.getAsJsonArray("couleurs"), f = o.getAsJsonArray("forme"); exiger(c.size() >= 1 && c.size() <= 16, "1 à 16 couleurs"); p.couleurs = new int[c.size()]; for (int i = 0; i < c.size(); i++) { exiger(c.get(i).getAsString().matches("#[0-9a-fA-F]{6}"), "couleur"); p.couleurs[i] = Integer.parseInt(c.get(i).getAsString().substring(1), 16); }
            exiger(f.size() == N, "forme : 16 étages"); for (int y = 0; y < N; y++) { String s = f.get(y).getAsString(); exiger(s.length() == N * N, "forme : 256 cases par étage"); for (int k = 0; k < N * N; k++) { int v = s.charAt(k) == '.' ? 0 : s.charAt(k) - 'a' + 1; exiger(v >= 0 && v <= p.couleurs.length, "forme : case inconnue"); p.forme[y << 8 | k] = (byte) v; } }
            if (o.has("dessin")) { p.dessin = Croquis.lire(o.getAsJsonObject("dessin"), p.mm, p.couleurs.length); for (byte b : p.forme) p.dessin.vieux |= b != 0; }
            exiger(Univers.liste(o, "composants").size() <= COMPOSANTS_MAX, COMPOSANTS_MAX + " composants au plus");
            for (JsonElement e : Univers.liste(o, "composants")) { JsonObject x = e.getAsJsonObject(); JsonArray a = x.getAsJsonArray("ou"); String id = x.get("id").getAsString(); var q = Catalogue.PIECES.get(id); exiger(q != null && q.mm() != null, "composant inconnu"); int[] m = new int[3]; for (int i = 0; i < 3; i++) { m[i] = a.get(i).getAsInt(); exiger(m[i] >= -128 && m[i] <= 256, "composant trop loin"); } int r = x.get("rot").getAsInt(); exiger(Rot.bon(r), "orientation"); p.composants.add(new Compo(id, m[0], m[1], m[2], r)); }
            JsonArray b = Univers.liste(o, "comportement"); exiger(b.size() <= BLOCS_MAX, BLOCS_MAX + " blocs au plus");
            for (JsonElement e : b) { JsonObject x = e.getAsJsonObject(); var s = Programme.Sorte.de(x.get("fait").getAsString()); exiger(s != null, "bloc inconnu"); int v = x.has("p") ? x.get("p").getAsInt() : s.defaut; exiger(v >= s.min && v <= s.max, s.nom + " : de " + s.min + " à " + s.max);
                TreeSet<Integer> l = new TreeSet<>(); for (JsonElement g : Univers.liste(x, "vers")) { int k = g.getAsInt(); exiger(k >= 0 && k < b.size(), "lien vers rien"); l.add(k); } exiger(l.size() <= LIENS_MAX, LIENS_MAX + " liens au plus par bloc"); JsonArray a = Univers.liste(x, "ou"); p.blocs.add(new Bloc(s, v, a.size() == 2 ? Math.clamp(a.get(0).getAsInt(), 0, 2000) : 0, a.size() == 2 ? Math.clamp(a.get(1).getAsInt(), 0, 2000) : 0, List.copyOf(l))); }
            for (Bloc x : p.blocs) for (int k : x.vers) exiger(!p.blocs.get(k).sorte.quand, "un départ n'a pas d'entrée");
            for (JsonElement e : Univers.liste(o, "auteurs")) { String a = propre(e.getAsString(), 32); if (!a.isEmpty() && p.auteurs.size() < 8) p.auteurs.add(a); } p.version = o.has("version") ? Math.clamp(o.get("version").getAsInt(), 1, 9999) : 1;
            if (o.has("montage")) { JsonObject m = o.getAsJsonObject("montage"), n = new JsonObject(); for (String k : List.of("accroches", "prises")) if (m.has(k)) n.add(k, m.get(k)); Montage.lire(n, List.of(p.mm, p.mm, p.mm)); p.montage = n; }
            return p;
        } catch (NullPointerException | NumberFormatException | UnsupportedOperationException | ClassCastException | IndexOutOfBoundsException e) { throw new IllegalStateException("plan illisible", e); }
    }
    public static String propre(String s, int n) { s = s.replaceAll("[\\p{C}§]", "").strip().replaceAll("\\s+", " "); return s.length() > n ? s.substring(0, n).strip() : s; }
    public JsonObject json() { return json(false); }
    private JsonObject json(boolean sansPixels) { JsonObject o = contenu(sansPixels); o.addProperty("nom", propre(nom, 32)); JsonArray a = new JsonArray(); auteurs.forEach(a::add); o.add("auteurs", a); o.addProperty("version", version); if (montage != null) o.add("montage", montage); return o; }
    /** Ce qui fait que c'est ce bion-là : sans son nom, ses auteurs ni sa version. */
    private JsonObject contenu() { return contenu(false); }
    private JsonObject contenu(boolean sansPixels) {
        JsonObject o = new JsonObject(); o.addProperty("plan", 1); o.addProperty("mm", mm); JsonArray c = new JsonArray(), f = new JsonArray(), l = new JsonArray(), b = new JsonArray(); for (int x : couleurs) c.add(String.format("#%06x", x)); o.add("couleurs", c);
        for (int y = 0; y < N; y++) { StringBuilder s = new StringBuilder(); for (int k = 0; k < N * N; k++) { int v = forme[y << 8 | k]; s.append(v == 0 ? '.' : (char) ('a' + v - 1)); } f.add(s.toString()); } o.add("forme", f); if (dessin != null) o.add("dessin", dessin.json(false, sansPixels));
        for (Compo x : composants) { JsonObject e = new JsonObject(); e.addProperty("id", x.id); JsonArray a = new JsonArray(); a.add(x.x); a.add(x.y); a.add(x.z); e.add("ou", a); e.addProperty("rot", x.rot); l.add(e); } o.add("composants", l);
        for (Bloc x : blocs) { JsonObject e = new JsonObject(); e.addProperty("fait", x.sorte.id()); e.addProperty("p", x.p); JsonArray a = new JsonArray(), v = new JsonArray(); a.add(x.x); a.add(x.y); e.add("ou", a); x.vers.forEach(v::add); e.add("vers", v); b.add(e); } o.add("comportement", b); return o;
    }
    public String empreinteContenu() { return Univers.empreinte(contenu().toString().getBytes(StandardCharsets.UTF_8)); }
    /** Le même bion, quelle que soit sa couleur, son nom ou son auteur. */ String cle() { Plan p = copie(); p.teindre(0); return p.empreinteContenu().substring(0, 24); }
    String empreinte() { return Univers.empreinte(json().toString().getBytes(StandardCharsets.UTF_8)).substring(0, 16); }
    public byte[] emballer() {
        var s = new ByteArrayOutputStream(); var d = new Deflater(9); try (var z = new DeflaterOutputStream(s, d)) { z.write(json().toString().getBytes(StandardCharsets.UTF_8)); } catch (IOException e) { throw new UncheckedIOException(e); } finally { d.end(); } return s.toByteArray();
    }
    private static final Map<ByteBuffer, Plan> LUS = Collections.synchronizedMap(new LinkedHashMap<>(16, .75f, true) { @Override protected boolean removeEldestEntry(Map.Entry<ByteBuffer, Plan> e) { return size() > 64; } });
    /** null : illisible ou trop gros. Le même objet pour les mêmes octets : ne pas le modifier (voir copie). */
    public static Plan deballer(byte[] b) {
        if (b.length == 0 || b.length > OCTETS_MAX) return null; var c = ByteBuffer.wrap(b); Plan p = LUS.get(c); if (p != null) return p;
        try (var z = new InflaterInputStream(new ByteArrayInputStream(b))) { byte[] j = z.readNBytes(65537); if (j.length > 65536) return null; p = lire(JsonParser.parseString(new String(j, StandardCharsets.UTF_8)).getAsJsonObject()); LUS.put(ByteBuffer.wrap(b.clone()), p); return p; } catch (IOException | RuntimeException | StackOverflowError e) { return null; }
    }
    public Plan copie() { Plan p = lire(JsonParser.parseString(json(true).toString()).getAsJsonObject()); if (dessin != null && dessin.pixels != null) p.dessin.pixels = dessin.pixels.copie(); return p; }

    /** La coque seule, d'une seule teinte : ce que l'imprimante en fait. */
    Plan coque(int teinte) { Plan c = copie(); if (dessin != null) { c.dessin.figes = Croquis.figer(this, new Croquis.Masse(this)); c.dessin.carte = null; } c.composants.clear(); c.blocs.clear(); c.montage = null; c.teindre(teinte); c.nom = propre("Coque : " + nom, 32); return c; }
    private void teindre(int teinte) { couleurs = new int[]{teinte}; for (int i = 0; i < CASES; i++) if (forme[i] != 0) forme[i] = 1; if (dessin != null) { dessin.solides.replaceAll(s -> s.peint(1)); if (dessin.pixels != null) dessin.pixels = dessin.pixels.nus(); } }
    /** Sa forme sans ses couleurs, en court : deux coques pareilles vont au même bion. */
    public String forme() { byte[] b = new byte[CASES + 1]; b[CASES] = (byte) mm; for (int i = 0; i < CASES; i++) b[i] = (byte) (forme[i] != 0 ? 1 : 0); if (dessin == null) return Univers.empreinte(b).substring(0, 16);
        Croquis d = Croquis.lire(dessin.json(true), mm, 16); d.solides.replaceAll(s -> s.peint(1)); if (d.pixels != null) d.pixels = d.pixels.nus(); d.figes = Croquis.figer(this, new Croquis.Masse(this)); byte[] j = d.json(false).toString().getBytes(StandardCharsets.UTF_8), t = Arrays.copyOf(b, b.length + j.length); System.arraycopy(j, 0, t, b.length, j.length); return Univers.empreinte(t).substring(0, 16); }
    /** Le même bion dans cette coque déjà imprimée ; null : ce n'est pas la sienne. */
    Plan dans(Plan coque) { if (!coque.composants.isEmpty() || !coque.blocs.isEmpty() || coque.couleurs.length != 1 || !coque.forme().equals(forme())) return null; Plan p = copie(); p.teindre(coque.couleurs[0]); return p; }

    // --- est-ce que ça tient ? ---------------------------------------------------------------------------------------------------------
    /** Les cases que touche ce composant : premier et dernier numéro sur chaque axe. */
    private int[] cases(Compo c) { int v = v(); return new int[]{Math.floorDiv(c.x, v), Math.floorDiv(c.y, v), Math.floorDiv(c.z, v), Math.ceilDiv(c.max(0), v) - 1, Math.ceilDiv(c.max(1), v) - 1, Math.ceilDiv(c.max(2), v) - 1}; }
    public boolean sort(Compo c) { for (int a = 0; a < 3; a++) if (c.min(a) < 0 || c.max(a) > mm) return true; return false; }
    /** Il touche de la coque. */
    public boolean mord(Compo c) { if (dessin != null) return false; int[] k = cases(c); for (int y = Math.max(0, k[1]); y <= Math.min(N - 1, k[4]); y++) for (int z = Math.max(0, k[2]); z <= Math.min(N - 1, k[5]); z++) for (int x = Math.max(0, k[0]); x <= Math.min(N - 1, k[3]); x++) if (forme[i(x, y, z)] != 0) return true; return false; }
    private boolean cogne(Compo c, int sauf) { for (int i = 0; i < composants.size(); i++) if (i != sauf && composants.get(i).croise(c)) return true; return false; }
    public boolean tient(Compo c, int sauf) { return !sort(c) && !cogne(c, sauf) && !mord(c); }
    private void creuser(Compo c) { int[] k = cases(c); for (int y = Math.max(0, k[1]); y <= Math.min(N - 1, k[4]); y++) for (int z = Math.max(0, k[2]); z <= Math.min(N - 1, k[5]); z++) for (int x = Math.max(0, k[0]); x <= Math.min(N - 1, k[3]); x++) forme[i(x, y, z)] = 0; }
    /** Une place où il tient, à plat au fond d'abord. Ce qui doit toucher l'air est mis à fleur de la coque. null : nulle part. */
    public Compo ranger(String id) {
        var q = Catalogue.PIECES.get(id); if (q == null || q.mm() == null || composants.size() >= COMPOSANTS_MAX) return null; if (dessin != null) return chercher(id);
        if (q.dehors()) { for (Direction d : id.equals("bouton") ? new Direction[]{Direction.UP, Direction.NORTH, Direction.EAST, Direction.WEST, Direction.SOUTH, Direction.DOWN} : id.equals("pogo") ? new Direction[]{Direction.DOWN, Direction.SOUTH, Direction.EAST, Direction.WEST, Direction.NORTH, Direction.UP} : new Direction[]{Direction.NORTH, Direction.UP, Direction.EAST, Direction.WEST, Direction.SOUTH, Direction.DOWN}) { Compo c = fleur(id, d); if (c != null) return c; } return null; }
        Set<List<Integer>> vus = new HashSet<>(); int pas = Math.max(1, v());
        for (int t = 0; t < 24; t++) { int r = (Rot.de(Direction.NORTH) + t) % 24; Compo m = new Compo(id, 0, 0, 0, r); if (!vus.add(List.of(m.dim(0), m.dim(1), m.dim(2)))) continue;
            for (int y = 0; y + m.dim(1) <= mm; y += pas) for (int z = 0; z + m.dim(2) <= mm; z += pas) for (int x = 0; x + m.dim(0) <= mm; x += pas) { Compo c = new Compo(id, x, y, z, r); if (tient(c, -1)) return c; } }
        return null;
    }
    /** Dans une coque dessinée : au milieu d'une face si on doit le voir, sinon au fond, le plus près possible du milieu. */
    private Compo chercher(String id) {
        var q = Catalogue.PIECES.get(id); var m = new Croquis.Masse(this); boolean face = Croquis.montre(q) || Croquis.usb(q) != null; Compo mieux = null; double dm = 1e9;
        var clips = connecteurs();   // jamais sur leurs vis ni leurs fils ; si toutes les faces en ont un, juste devant
        for (int recul = 0; recul < 2; recul++) for (Direction f : face ? new Direction[]{Direction.NORTH, Direction.SOUTH, Direction.EAST, Direction.WEST, Direction.UP} : new Direction[]{Direction.DOWN, Direction.NORTH, Direction.SOUTH, Direction.EAST, Direction.WEST, Direction.UP}) { for (int u = 4; u < mm; u += 4) for (int v = 4; v < mm; v += 4) { Compo c = Croquis.contre(this, m, id, f, u, v); if (c != null && recul > 0) c = c.en(new int[]{c.x - 7 * f.getStepX(), c.y - 7 * f.getStepY(), c.z - 7 * f.getStepZ()}); if (c == null || sort(c) || cogne(c, -1) || surVis(c, clips)) continue; double e = Math.hypot(u - mm / 2.0, v - mm / 2.0); if (e < dm) { dm = e; mieux = c; } } if (mieux != null) return mieux; } return null;
    }
    private static boolean surVis(Compo x, List<Connecteur> clips) {
        var prise = Croquis.usb(x.piece()); for (Connecteur c : clips) { int k = c.vers().getAxis().ordinal(); float[] m = {c.x(), c.y(), c.z()}; double d = c.taille() / 2.0 + (prise != null && Rot.tourner(x.rot, Direction.NORTH) == c.vers() ? 4.5 : .5), f = Math.max(Connecteur.fond(c.taille()), 9); boolean plus = c.vers().getAxisDirection() == Direction.AxisDirection.POSITIVE, la = true; for (int i = 0; i < 3; i++) { double a = i != k ? m[i] - d : plus ? m[i] - f : m[i], b = i != k ? m[i] + d : plus ? m[i] : m[i] + f; la &= x.min(i) < b && x.max(i) > a; } if (la) return true; } return false;
    }
    private static int vers(Direction d) { for (int t = 0; t < 24; t++) { int r = (Rot.de(Direction.NORTH) + t) % 24; if (Rot.tourner(r, Direction.UP) == d) return r; } throw new IllegalStateException(); }
    private Compo fleur(String id, Direction d) {
        int r = vers(d); Compo m = new Compo(id, 0, 0, 0, r); int a = d.getAxis().ordinal(), u = (a + 1) % 3, w = (a + 2) % 3, pas = Math.max(1, v()); Compo mieux = null; double dm = 1e9;
        for (int i = pas; i + m.dim(u) <= mm - pas; i++) for (int j = pas; j + m.dim(w) <= mm - pas; j++) { int[] c = new int[3]; c[a] = d.getAxisDirection() == Direction.AxisDirection.POSITIVE ? mm - m.dim(a) : 0; c[u] = i; c[w] = j; Compo k = m.en(c); if (sort(k) || cogne(k, -1)) continue; double e = Math.hypot(i + m.dim(u) / 2.0 - mm / 2.0, j + m.dim(w) / 2.0 - mm / 2.0); if (e < dm) { dm = e; mieux = k; } }
        return mieux;
    }
    /** L'ajoute à sa place, et ouvre la coque devant lui s'il doit toucher l'air. */
    public boolean ajouter(String id) { Compo c = ranger(id); if (c == null) return false; composants.add(c); if (dessin == null && c.piece().dehors()) creuser(c); return true; }
    /** Le pousse du côté de son dessus jusqu'à fleur, et ouvre la coque devant. */
    public void affleurer(int n) { Compo c = composants.get(n); Direction d = c.dessus(); int a = d.getAxis().ordinal(); int[] m = {c.x, c.y, c.z}; m[a] = d.getAxisDirection() == Direction.AxisDirection.POSITIVE ? mm - c.dim(a) : 0; c = c.en(m); if (dessin != null) { int i = (a + 1) % 3, j = (a + 2) % 3; double s = new Croquis.Masse(this).surface(d, (c.min(i) + c.max(i)) / 2.0, (c.min(j) + c.max(j)) / 2.0); if (!Double.isNaN(s)) { m[a] = d.getAxisDirection() == Direction.AxisDirection.POSITIVE ? (int) Math.floor(s) - c.dim(a) : (int) Math.ceil(s); c = c.en(m); } composants.set(n, c); return; }
        composants.set(n, c); creuser(c); }

    /** Les cases vides que l'air du dehors atteint (grille de 18 : une case de marge tout autour). */
    private boolean[] air() { if (dessin != null) return null;
        int M = N + 2; boolean[] v = new boolean[M * M * M], plein = new boolean[M * M * M]; double c = v();
        for (int y = 0; y < N; y++) for (int z = 0; z < N; z++) for (int x = 0; x < N; x++) { boolean p = forme[i(x, y, z)] != 0; if (!p) for (Compo k : composants) if ((x + .5) * c > k.x && (x + .5) * c < k.max(0) && (y + .5) * c > k.y && (y + .5) * c < k.max(1) && (z + .5) * c > k.z && (z + .5) * c < k.max(2)) { p = true; break; } plein[((y + 1) * M + z + 1) * M + x + 1] = p; }
        int[] file = new int[v.length]; int a = 0, b = 0; file[b++] = 0; v[0] = true;
        while (a < b) { int k = file[a++], x = k % M, z = k / M % M, y = k / M / M; for (Direction d : Direction.values()) { int X = x + d.getStepX(), Y = y + d.getStepY(), Z = z + d.getStepZ(); if ((X | Y | Z) < 0 || X >= M || Y >= M || Z >= M) continue; int q = (Y * M + Z) * M + X; if (!v[q] && !plein[q]) { v[q] = true; file[b++] = q; } } }
        return v;
    }
    /** L'air le touche : on le voit, on peut appuyer dessus. */
    private boolean libre(Compo c, boolean[] air) { if (dessin != null) { double[][] b = Moule.boite(c); return moule().libre(b[0], b[1]); }
        int M = N + 2; int[] k = cases(c); for (int y = Math.max(0, k[1]); y <= Math.min(N - 1, k[4]); y++) for (int z = Math.max(0, k[2]); z <= Math.min(N - 1, k[5]); z++) for (int x = Math.max(0, k[0]); x <= Math.min(N - 1, k[3]); x++) { int q = ((y + 1) * M + z + 1) * M + x + 1; if (air[q] || air[q + 1] || air[q - 1] || air[q + M] || air[q - M] || air[q + M * M] || air[q - M * M]) return true; } return false;
    }
    /** Tout ce qu'il a dedans, circuit compris. */
    public List<Catalogue.Piece> pieces() { List<Catalogue.Piece> l = new ArrayList<>(); for (Compo c : composants) l.add(c.piece()); if (dessin != null && dessin.carte != null) for (String k : dessin.carte.ids()) l.add(Catalogue.PIECES.get(k)); return l; }
    boolean fait(String quoi) { for (var c : pieces()) if (c.fait().equals(quoi)) return true; return false; }
    /** Son circuit est câblé à la main : il faut cet objet-là, exactement. */ public boolean libre() { return dessin != null && dessin.carte != null && dessin.carte.cle().contains(Ouvrage.LIBRE); }
    /** Ce que fait son circuit sans puce : "bouton", "toujours" ou "". */ String direct() { return libre() && !puce() ? dessin.carte.direct() : ""; }
    /** Le serveur relit le circuit libre dans sa propre liste : ce que dit le jeu du joueur ne compte pas. Un texte : pourquoi non. */
    String relire() { if (!libre()) return null; Circuit c = Circuit.de(dessin.carte.cle()); if (c == null || c.libre == null) return "Son circuit n'existe pas ici"; var a = dessin.carte; dessin.carte = Croquis.Carte.de(a.nom(), a.cle(), c).en(a.ou(), a.rot()); return null; }
    public boolean puce() { for (var c : pieces()) if (!c.puce().isEmpty()) return true; return false; }
    boolean radio() { for (var c : pieces()) if (c.puce().equals("radio")) return true; return false; }
    boolean sens(String s) { for (var c : pieces()) if (c.sens().equals(s)) return true; return false; }
    private Moule moule; private String cleMoule = ""; private static final Map<String, Moule> MOULES = Collections.synchronizedMap(new LinkedHashMap<>(16, .75f, true) { @Override protected boolean removeEldestEntry(Map.Entry<String, Moule> e) { return size() > 96; } });
    private String cleMoule() { JsonObject o = contenu(); o.remove("comportement"); o.remove("couleurs"); return Univers.empreinte(o.toString().getBytes(StandardCharsets.UTF_8)); }
    /** Sa forme calculée : une fraction de seconde la première fois, donc à demander d'abord hors du fil du serveur (pret). */
    Moule moule() { String k = cleMoule(); if (moule != null && k.equals(cleMoule)) return moule; Moule m = MOULES.get(k); if (m == null) MOULES.put(k, m = new Moule(this)); moule = m; cleMoule = k; return m; }
    /** Rien à calculer : on peut le lire sur le fil du serveur. Sinon `calculer`, ailleurs. */
    boolean pret() { return dessin == null || MOULES.containsKey(cleMoule()) && MOULES.containsKey(teinte().cleMoule()) && MOULES.containsKey(coque(0).cleMoule()); }
    private Plan teinte() { Plan p = copie(); p.teindre(0); return p; }
    /** Avec sa coque seule et ce qu'il devient dedans : tout ce que le serveur en demandera. */
    void calculer() { if (dessin != null) { moule(); teinte().moule(); coque(0).moule(); } }
    private static final Set<String> EN_COURS = java.util.concurrent.ConcurrentHashMap.newKeySet();
    /** Prêt, ou bien on s'y met à côté, et on le saura en redemandant ; `apres` se fait sur le fil du serveur. */
    boolean prevoir(java.util.concurrent.Executor fil, Runnable apres) {
        if (pret()) return true; String k = cleMoule(); if (EN_COURS.size() >= 16 || !EN_COURS.add(k)) return false; Plan p = copie();
        java.util.concurrent.CompletableFuture.runAsync(p::calculer, net.minecraft.Util.backgroundExecutor()).whenComplete((x, e) -> { EN_COURS.remove(k); if (e == null && apres != null) fil.execute(apres); }); return false;
    }
    boolean enCours() { return EN_COURS.contains(cleMoule()); }
    static final String ATTENDS = "Je calcule sa forme : réessaie dans un instant";
    /** Le nom de ce qui manque pour ce bloc, ou null. */
    public String manque(Programme.Sorte s) { if (!puce()) return "une puce"; if (s.besoin.isEmpty() || fait(s.besoin) || s.besoin.equals("contact") && !connecteurs().isEmpty()) return null; StringJoiner j = new StringJoiner(" ou "); for (var p : Catalogue.PIECES.values()) if (p.fait().equals(s.besoin)) j.add(p.nom()); return j.toString(); }
    public List<Souci> soucis() {
        List<Souci> l = new ArrayList<>(); boolean[] air = air(); boolean vide = true; if (dessin != null) vide = moule().matiere < 1; else for (byte b : forme) if (b != 0) { vide = false; break; } if (vide) l.add(new Souci(true, "Il lui faut une coque", -1, -1));
        for (int i = 0; i < composants.size(); i++) { Compo c = composants.get(i); String n = c.piece().nom();
            if (sort(c)) l.add(new Souci(true, n + " dépasse", i, -1)); else if (cogne(c, i)) l.add(new Souci(true, n + " touche un autre composant", i, -1)); else if (mord(c)) l.add(new Souci(true, n + " mord dans la coque", i, -1));
            else if (!libre(c, air)) { if (c.piece().dehors() && !c.piece().fait().equals("lumiere")) l.add(new Souci(true, n + " est enfermé : ouvre la coque devant", i, -1)); else if (c.piece().fait().equals("lumiere")) l.add(new Souci(false, n + " est enfermée : on ne verra pas sa lumière", i, -1)); } }
        for (int i = 0; i < blocs.size(); i++) { String m = manque(blocs.get(i).sorte); if (m != null) l.add(new Souci(true, "« " + blocs.get(i).sorte.nom + " » demande : " + m, -1, i)); }
        int k = Programme.boucle(this); if (k >= 0) l.add(new Souci(true, "Boucle sans « Attendre »", -1, k));
        if (dessin != null) Croquis.soucis(this, moule(), l); int n = dessin != null ? 0 : morceaux().size(); if (n > MORCEAUX_MAX) l.add(new Souci(true, "Forme trop détaillée : " + n + " morceaux, " + MORCEAUX_MAX + " au plus", -1, -1));
        if (puce() && !fait("contact") && mAh() == 0 && connecteurs().isEmpty()) l.add(new Souci(false, "En vrai, il lui faudrait une batterie ou des contacts", -1, -1)); return l;
    }
    static String refus(Plan p) { for (Souci s : p.soucis()) if (s.bloque) return s.texte; return null; }

    // --- ce qu'il coûte et ce qu'il pèse -------------------------------------------------------------------------------------------------
    /** Le plastique, en grammes : PLA plein, 1,24 g/cm³. L'imprimante en aura besoin tel quel. */
    public double plastique() { if (dessin != null) return moule().matiere * 1.24 / 1000; int n = 0; for (byte b : forme) if (b != 0) n++; return n * Math.pow(v(), 3) * 1.24 / 1000; }
    public int coques() { return Math.max(1, (int) Math.ceil(plastique() / 50)); }
    /** Ce qu'il faut pour un exemplaire : des composants, et des coques imprimées de 50 g. */
    public Map<String, Integer> besoin() { Map<String, Integer> m = new LinkedHashMap<>(); m.put("coque", coques()); for (var c : pieces()) m.merge(c.id(), 1, Integer::sum); return m; }
    public int prix() { int s = 0; for (var e : besoin().entrySet()) s += Catalogue.PIECES.get(e.getKey()).prix() * e.getValue(); return s; }
    public int grammes() { double g = plastique(); for (var c : pieces()) g += c.grammes(); return (int) Math.round(g); }
    public int mA() { int s = 0; for (var c : pieces()) s += c.mA(); return s; }
    public int mAh() { int s = 0; for (var c : pieces()) s += c.mAh(); return s; }

    // --- la pièce qu'il devient --------------------------------------------------------------------------------------------------------------
    /** La coque vue de dehors, en peu de boîtes (cases x0 y0 z0 x1 y1 z1, couleur). Ce qu'on ne peut pas voir se fond dans le reste : une boîte fermée unie n'en fait qu'une. */
    private List<int[]> morceaux() {
        boolean[] air = air(); int M = N + 2; byte[] f = new byte[CASES]; List<Compo> vus = new ArrayList<>(); for (Compo c : composants) if (libre(c, air)) vus.add(c);
        // 0 vide, 1 à 16 une couleur qu'on voit, -1 caché : prend la couleur du voisin
        for (int y = 0; y < N; y++) for (int z = 0; z < N; z++) for (int x = 0; x < N; x++) { int q = ((y + 1) * M + z + 1) * M + x + 1; byte c = forme[i(x, y, z)]; boolean vu = air[q + 1] || air[q - 1] || air[q + M] || air[q - M] || air[q + M * M] || air[q - M * M]; f[i(x, y, z)] = c != 0 ? vu ? c : -1 : air[q] ? 0 : (byte) -1; }
        for (Compo c : vus) { int[] k = cases(c); for (int y = Math.max(0, k[1]); y <= Math.min(N - 1, k[4]); y++) for (int z = Math.max(0, k[2]); z <= Math.min(N - 1, k[5]); z++) for (int x = Math.max(0, k[0]); x <= Math.min(N - 1, k[3]); x++) if (forme[i(x, y, z)] == 0) f[i(x, y, z)] = 0; }
        List<int[]> l = new ArrayList<>(); boolean[] pris = new boolean[CASES];
        for (int y = 0; y < N; y++) for (int z = 0; z < N; z++) for (int x = 0; x < N; x++) { int c = f[i(x, y, z)]; if (c <= 0 || pris[i(x, y, z)]) continue; int[] b = {x, y, z, x + 1, y + 1, z + 1};
            for (int a = 0; a < 3; a++) while (b[a + 3] < N && tranche(f, pris, b, a, c)) b[a + 3]++;
            for (int Y = b[1]; Y < b[4]; Y++) for (int Z = b[2]; Z < b[5]; Z++) for (int X = b[0]; X < b[3]; X++) pris[i(X, Y, Z)] = true; l.add(new int[]{b[0], b[1], b[2], b[3], b[4], b[5], couleurs[c - 1]}); }
        return l;
    }
    private static boolean tranche(byte[] f, boolean[] pris, int[] b, int a, int c) { int[] d = b.clone(); d[a] = b[a + 3]; d[a + 3] = d[a] + 1; for (int y = d[1]; y < d[4]; y++) for (int z = d[2]; z < d[5]; z++) for (int x = d[0]; x < d[3]; x++) { int k = i(x, y, z); if (f[k] != c && f[k] != -1 || pris[k] && f[k] != -1) return false; } return true; }
    private static float r(double v) { return Math.round(v * 10) / 10f; }
    /** La place qu'il prend dans son cube, en mm : a premier coin, b dernier. */
    private void bornes(int[] a, int[] b) {
        int v = v(); if (dessin != null) moule().bornes(a, b); else
        for (int y = 0; y < N; y++) for (int z = 0; z < N; z++) for (int x = 0; x < N; x++) if (forme[i(x, y, z)] != 0) { int[] c = {x, y, z}; for (int k = 0; k < 3; k++) { a[k] = Math.min(a[k], c[k] * v); b[k] = Math.max(b[k], (c[k] + 1) * v); } }
        for (Compo c : composants) for (int k = 0; k < 3; k++) { a[k] = Math.max(0, Math.min(a[k], c.min(k))); b[k] = Math.min(mm, Math.max(b[k], c.max(k))); }
    }
    /**
     * Les faces libres ont toutes un connecteur, sans que le joueur le demande : au milieu, la plaque si la face est pleine sur 28 mm, sinon le petit de 16.
     * Un écran, un micro, un bouton ou un trou à cet endroit : pas de connecteur. Places en mm dans le cube du plan.
     */
    public List<Connecteur> connecteurs() {
        if (dessin != null) return Croquis.connecteurs(this, new Croquis.Masse(this));
        int[] a = {mm, mm, mm}, b = {0, 0, 0}; bornes(a, b); List<Connecteur> l = new ArrayList<>(); if (b[0] <= a[0]) return l;
        for (Direction d : Direction.values()) for (int t : new int[]{Connecteur.PLAT, Connecteur.PETIT}) if (carre(a, b, d, t) != null) { float[] p = new float[3]; for (int k = 0; k < 3; k++) p[k] = (a[k] + b[k]) / 2f; int k = d.getAxis().ordinal(); p[k] = d.getAxisDirection() == Direction.AxisDirection.POSITIVE ? b[k] : a[k]; l.add(new Connecteur(p[0], p[1], p[2], d, t)); break; }
        return l;
    }
    /** Les cases de surface qu'il prendrait : étage, puis première et dernière dans les deux sens de la face ; null : elles ne sont pas toutes là. */
    private int[] carre(int[] a, int[] b, Direction d, int taille) {
        int k = d.getAxis().ordinal(), u = (k + 1) % 3, w = (k + 2) % 3, v = v(), e = d.getAxisDirection() == Direction.AxisDirection.POSITIVE ? b[k] : a[k]; if (e % v != 0) return null; e = d.getAxisDirection() == Direction.AxisDirection.POSITIVE ? e / v - 1 : e / v;
        int[] r = {e, bas(a[u] + b[u], taille, v), bas(a[w] + b[w], taille, v), haut(a[u] + b[u], taille, v), haut(a[w] + b[w], taille, v)}; int[] c = new int[3]; c[k] = e;
        for (c[u] = r[1]; c[u] < r[3]; c[u]++) for (c[w] = r[2]; c[w] < r[4]; c[w]++) if (!dans(c[0], c[1], c[2]) || forme[i(c[0], c[1], c[2])] == 0 && !contacts(c)) return null; return r;
    }
    private static int bas(int somme, int taille, int v) { return Math.floorDiv(somme - taille, 2 * v); }
    private static int haut(int somme, int taille, int v) { return Math.ceilDiv(somme + taille, 2 * v); }
    /** Le fichier de pièce qu'un univers lirait : sa vraie taille (le vide autour ne compte pas), son apparence, comment il se monte. */
    JsonObject piece() {
        boolean[] air = air(); int v = v(); int[] a = {mm, mm, mm}, b = {0, 0, 0}; List<float[]> l = new ArrayList<>();
        bornes(a, b); if (b[0] <= a[0]) throw new IllegalStateException("plan vide");
        if (dessin != null) { for (float[] q : moule().boites) { float[] c = q.clone(); c[6] = couleurs[Math.min(couleurs.length, (int) q[6]) - 1]; l.add(c); } if (dessin.carte != null) for (float[] q : dessin.carte.placees()) if (moule().libre(new double[]{q[0], q[1], q[2]}, new double[]{q[3], q[4], q[5]})) l.add(q); } else for (int[] m : morceaux()) l.add(new float[]{m[0] * v, m[1] * v, m[2] * v, m[3] * v, m[4] * v, m[5] * v, m[6], 0}); for (Compo c : composants) if (libre(c, air)) l.addAll(c.boites());
        if (l.size() > Univers.BOITES_MAX) l.subList(Univers.BOITES_MAX, l.size()).clear();
        JsonObject o = new JsonObject(); JsonArray t = new JsonArray(), bo = new JsonArray(), e = new JsonArray(); for (int k = 0; k < 3; k++) t.add(b[k] - a[k]);
        for (float[] m : l) { JsonArray x = new JsonArray(); for (int k = 0; k < 6; k++) x.add(r(Math.clamp(m[k] - a[k % 3], 0, b[k % 3] - a[k % 3]))); x.add(String.format("#%06x", (int) m[6])); x.add((int) m[7]); bo.add(x); }
        e.add("bion"); e.add("plan"); o.addProperty("nom", nom); o.addProperty("etat", "idee"); o.add("mm", t); o.addProperty("effet", resume()); o.add("etiquettes", e); o.add("boites", bo);
        if (puce()) o.addProperty("puce", radio() ? "radio" : "fil"); if (montage != null && b[0] - a[0] == mm && b[1] - a[1] == mm && b[2] - a[2] == mm) for (String k : List.of("accroches", "prises")) if (montage.has(k)) o.add(k, montage.get(k));
        JsonArray co = new JsonArray(); for (Connecteur c : connecteurs()) { JsonObject q = new Connecteur(c.x() - a[0], c.y() - a[1], c.z() - a[2], c.vers(), c.taille()).json(); if (dessin != null && !c.plaque()) q.addProperty("petit", true); co.add(q); } o.add("connecteurs", co); o.add("plan", json()); return o;
    }
    /** Ce qu'il fait, en une ligne. */
    public String resume() {
        StringJoiner j = new StringJoiner(" · ");
        for (int n = 0; n < blocs.size(); n++) if (blocs.get(n).sorte.quand) { StringBuilder s = new StringBuilder(blocs.get(n).texte()); int k = n; Set<Integer> vus = new HashSet<>(); while (!blocs.get(k).vers.isEmpty() && vus.add(k)) { k = blocs.get(k).vers.get(0); s.append(" → ").append(blocs.get(k).texte()); if (s.length() > 120) break; } j.add(s); }
        if (blocs.isEmpty()) { if (direct().equals("bouton")) j.add("Quand on appuie → " + (fait("lumiere") ? "Allumer sa lumière" : "Sonner")); else if (direct().equals("toujours")) j.add("Toujours allumé"); }
        String s = j.toString(); return s.length() > 158 ? s.substring(0, 157) + "…" : s;
    }
    /** Ce que ce bion éclaire quand sa lampe est allumée ; 0 si la lumière ne sort pas. */
    int eclat() { boolean[] air = air(); int m = 0; for (Compo c : composants) if (c.piece().eclat() > m && libre(c, air)) m = c.piece().eclat(); return m; }

    /** La coque seule, à l'imprimante : ses cases, le logement de chaque connecteur avec ses trous de vis, et la place de chaque composant. */
    public Volume volume() { return volume(Croquis.FERME); }
    /** @param part Croquis.FERME, CORPS ou COUVERCLE */
    public Volume volume(int part) {
        if (dessin != null) return Croquis.volume(this, part, true); Volume v = new Volume(); v.cases.addAll(anciennes());
        for (Connecteur k : connecteurs()) k.loger(v, v.cases, 1); for (Compo k : composants) if (!k.piece().fait().equals("contact")) v.trous.add(Volume.Forme.boite(k.x, k.y, k.z, k.max(0), k.max(1), k.max(2), 0, 0)); return v;
    }
    /** L'ancienne forme en cases, en peu de boîtes. */
    List<Volume.Forme> anciennes() {
        List<Volume.Forme> l = new ArrayList<>(); int c = v(); boolean[] pris = new boolean[CASES];
        for (int y = 0; y < N; y++) for (int z = 0; z < N; z++) for (int x = 0; x < N; x++) { int t = forme[i(x, y, z)]; if (t == 0 || pris[i(x, y, z)]) continue; int[] b = {x, y, z, x + 1, y + 1, z + 1};
            for (int a = 0; a < 3; a++) while (b[a + 3] < N && tranche(forme, pris, b, a, t)) b[a + 3]++; for (int Y = b[1]; Y < b[4]; Y++) for (int Z = b[2]; Z < b[5]; Z++) for (int X = b[0]; X < b[3]; X++) pris[i(X, Y, Z)] = true;
            l.add(Volume.Forme.boite(b[0] * c, b[1] * c, b[2] * c, b[3] * c, b[4] * c, b[5] * c, 0, t)); }
        return l;
    }
    public byte[] stl() { return stl(Croquis.FERME); }
    public byte[] stl(int part) { return volume(part).peau(.5, 6_000_000).stl(); }
    /** Ce qu'on en montre dans l'éditeur : sans le détail des connecteurs, coupé à cette hauteur (mm). */
    public Volume apercu(double haut) { Volume v; if (dessin != null) v = Croquis.volume(this, Croquis.FERME, false); else { v = new Volume(); v.cases.addAll(anciennes()); } v.taille = mm; if (haut < mm) v.garde = new Volume.Forme(Volume.BOITE, new double[]{-9, -9, -9}, new double[]{mm + 9, haut, mm + 9}, 0, 0, 1); return v; }
    /** Il a un couvercle : deux pièces à imprimer. */ public boolean ouvre() { return dessin != null && dessin.ouvre(); }
    /** On va le retoucher en 3D : l'ancienne forme reste comme elle est, dessous, et ses connecteurs deviennent des pièces qu'on déplace. */
    public void enDessin() { if (dessin != null) return; Croquis d = new Croquis(); d.couvercle = null; for (Connecteur c : connecteurs()) { int k = c.vers().getAxis().ordinal(); float[] m = {c.x(), c.y(), c.z()}; d.ajouts.add(new Croquis.Ajout(Croquis.CONNECTEUR, c.vers(), Math.round(m[(k + 1) % 3]), Math.round(m[(k + 2) % 3]), c.taille())); } for (byte b : forme) d.vieux |= b != 0; dessin = d; }
    /** Repartir d'une forme simple ; les composants restent. */
    public void partir(int base, int teinte) { Arrays.fill(forme, (byte) 0); var c = dessin == null ? null : dessin.carte; dessin = Croquis.neuf(mm, base, teinte); dessin.carte = c; }
    /** Rien d'ancien dessous : on peut changer sa taille. */ public boolean recadrable() { return dessin != null && !dessin.vieux; }
    /** false : le dessin n'entre pas dans ce cube. */
    public boolean recadrer(int t) { enDessin(); for (byte b : forme) if (b != 0) return false; return Croquis.recadrer(this, t); }
    /** Pour qui le fabrique en vrai : où sont les connecteurs, ce qu'il leur faut, comment les câbler, et ce qui n'est pas sûr. */
    public String connecteursTexte() {
        var l = connecteurs(); if (l.isEmpty()) return "\nConnecteurs : aucun, toutes les faces sont prises.\n"; long petits = l.stream().filter(c -> !c.plaque()).count(), n = l.size() - petits;
        StringBuilder s = new StringBuilder("\nConnecteurs : " + l.size() + ", à l'essai\nÀ L'ESSAI : tout est dessiné, rien n'a été fabriqué ni essayé, ni la force ni le contact. Fais-en deux avant d'en faire vingt.\n");
        for (Connecteur c : l) { s.append("- ").append(c.cote()).append(" : ").append(c.taille()).append(" mm, milieu à ").append(Math.round(c.x())).append(", ").append(Math.round(c.y())).append(", ").append(Math.round(c.z())); String x = derriere(c); if (x != null) s.append(" ; trop près derrière : ").append(x); s.append("\n"); }
        if (n > 0) s.append(Connecteur.liste((int) n)); if (petits > 0) s.append("Pour les ").append(petits).append(" petits (16 mm) : ").append(petits).append(" x disque contact-bion-v4-3, ").append(3 * petits).append(" x picot C5221287, ").append(8 * petits).append(" x aimant Ø 2 x 2 (une clé, le nord dehors ; un creux, le sud). Ils ne vont que sur un autre petit.\n"); return s.toString();
    }
    private String derriere(Connecteur c) {
        int k = c.vers().getAxis().ordinal(); float[] m = {c.x(), c.y(), c.z()}; double f = Connecteur.fond(c.taille()), d = c.taille() / 2.0; boolean plus = c.vers().getAxisDirection() == Direction.AxisDirection.POSITIVE;
        for (Compo x : composants) { if (x.piece().fait().equals("contact")) continue; boolean la = true; for (int i = 0; i < 3; i++) { double a = i != k ? m[i] - d : plus ? m[i] - f : m[i], b = i != k ? m[i] + d : plus ? m[i] : m[i] + f; la &= x.min(i) < b && x.max(i) > a; } if (la) return x.piece().nom(); } return null;
    }
    /** Il y a un composant dans cette case. Des contacts posés là où vient un connecteur n'y comptent pas : ses trois anneaux les remplacent. */
    boolean prise(int x, int y, int z) { return en(false, x, y, z); }
    private boolean contacts(int[] c) { return en(true, c[0], c[1], c[2]) && !prise(c[0], c[1], c[2]); }
    private boolean en(boolean contacts, int... q) { for (Compo c : composants) if (c.piece().fait().equals("contact") == contacts) { int[] k = cases(c); boolean la = true; for (int n = 0; n < 3; n++) la &= q[n] >= k[n] && q[n] <= k[n + 3]; if (la) return true; } return false; }
}
