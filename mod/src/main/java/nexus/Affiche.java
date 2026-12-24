package nexus;

import com.google.gson.*;
import io.netty.buffer.ByteBuf;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.core.*;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.*;
import net.minecraft.sounds.*;
import nexus.Scene.Quoi;

/**
 * Tout ce qui montre quelque chose avec de la lumière : une face d'une seule couleur, un dessin éclairé, un panneau de LED, un écran, de l'encre électronique, un ruban, une guirlande.
 * Une pièce le devient avec `"affiche": {"genre": "points", "points": [64, 64], "zone": [0, 0, 128, 128]}` ; l'univers dit laquelle, le mod sait la peindre (Scene) et la dessiner (client/Affiches).
 * Le serveur ne garde que le réglage : quoi montrer, sa couleur, son mot, son dessin. Rien ne tourne et rien n'est envoyé tant qu'on n'y touche pas.
 */
public final class Affiche {
    public enum Genre {
        /** Une seule couleur à la fois. */ UNI, /** Un dessin, tout allumé ou tout éteint. */ DESSIN, /** Un panneau : on voit ses LED. */ POINTS, /** Un écran. */ IMAGE, /** Lisible au jour, noire la nuit ; elle garde son image sans courant. */ ENCRE, /** Des LED à la file. */ FIL;
        static final Genre[] TOUS = values();
        public boolean peut(Quoi q) { return switch (this) { case DESSIN -> q == Quoi.DESSIN; case UNI, FIL -> q != Quoi.XER && q != Quoi.PAGE && q != Quoi.CORPS && q != Quoi.CIEL && q != Quoi.TEXTE && q != Quoi.COURBE && q != Quoi.DESSIN; case ENCRE -> q == Quoi.HEURE || q == Quoi.TEXTE || q == Quoi.MESURE || q == Quoi.COURBE || q == Quoi.DESSIN || q == Quoi.CIEL || q == Quoi.XER; case POINTS -> q != Quoi.PAGE; default -> true; }; }
        /** Elle a une image, pas seulement des lumières. */ public boolean image() { return this != UNI && this != FIL; }
    }
    /** @param zone x0 y0 x1 y1 sur sa façade, et sa profondeur, en mm depuis le coin @param leds x y z de chaque LED d'un ruban, à la file @param scene ce qu'elle montre au départ @param lumiere ce qu'elle éclaire autour, de 0 à 15 */
    public record Dalle(Genre genre, int l, int h, float[] zone, float[] leds, float taille, int scene, int couleur, int lumiere) {
        static Dalle lire(JsonObject o, List<Integer> t) {
            Genre g; try { g = Genre.valueOf(Univers.texte(o, "genre", "").toUpperCase(Locale.ROOT)); } catch (IllegalArgumentException e) { throw new IllegalStateException("affiche : genre parmi " + Arrays.toString(Genre.TOUS).toLowerCase(Locale.ROOT)); }
            JsonArray p = Univers.liste(o, "points"), z = Univers.liste(o, "zone"), l = Univers.liste(o, "leds"); int a = p.size() == 2 ? p.get(0).getAsInt() : 16, b = p.size() == 2 ? p.get(1).getAsInt() : 16; vrai(a >= 8 && a <= 128 && b >= 8 && b <= 128, "points de 8 à 128");
            float[] f = new float[5]; if (g != Genre.FIL) { vrai(z.size() == 4 || z.size() == 5, "zone = [x0, y0, x1, y1, profondeur]"); for (int i = 0; i < z.size(); i++) { f[i] = z.get(i).getAsFloat(); vrai(f[i] >= 0 && f[i] <= t.get(i == 4 ? 2 : i % 2), "la zone dépasse de la pièce"); } vrai(f[2] > f[0] && f[3] > f[1], "zone vide"); }
            vrai(g == Genre.FIL ? !l.isEmpty() && l.size() <= 64 : l.isEmpty(), "leds : de 1 à 64, pour un fil seulement"); float[] v = new float[3 * l.size()]; for (int i = 0; i < l.size(); i++) { var q = l.get(i).getAsJsonArray(); for (int k = 0; k < 3; k++) { v[3 * i + k] = q.get(k).getAsFloat(); vrai(v[3 * i + k] >= 0 && v[3 * i + k] <= t.get(k), "une LED dépasse de la pièce"); } }
            Quoi q = Arrays.stream(Quoi.TOUS).filter(x -> x.name().equalsIgnoreCase(Univers.texte(o, "scene", g == Genre.DESSIN ? "dessin" : g == Genre.ENCRE ? "heure" : "couleur"))).findFirst().orElseThrow(() -> new IllegalStateException("affiche : scene inconnue")); vrai(g.peut(q), "cette scène ne va pas à ce genre");
            String c = Univers.texte(o, "couleur", "#a05cff"); vrai(c.matches("#[0-9a-fA-F]{6}"), "couleur"); int e = (int) Univers.nombre(o, "lumiere", 12, 15); return new Dalle(g, a, b, f, v, (float) Math.clamp(Univers.nombre(o, "taille", 5, 64), 1, 64), q.ordinal(), Integer.parseInt(c.substring(1), 16), Math.max(0, e));
        }
        private static void vrai(boolean b, String m) { if (!b) throw new IllegalStateException("affiche : " + m); }
        static void ecrire(ByteBuf b, Dalle f) { b.writeBoolean(f != null); if (f == null) return; b.writeByte(f.genre.ordinal()).writeByte(f.l).writeByte(f.h); for (float x : f.zone) b.writeFloat(x); b.writeByte(f.leds.length / 3); for (float x : f.leds) b.writeFloat(x); b.writeFloat(f.taille).writeByte(f.scene).writeInt(f.couleur).writeByte(f.lumiere); }
        static Dalle lire(ByteBuf b) { if (!b.readBoolean()) return null; Genre g = Genre.TOUS[Math.floorMod(b.readByte(), Genre.TOUS.length)]; int l = Math.clamp(b.readUnsignedByte(), 8, 128), h = Math.clamp(b.readUnsignedByte(), 8, 128); float[] z = new float[5]; for (int i = 0; i < 5; i++) z[i] = fini(b); float[] v = new float[3 * Math.min(64, b.readUnsignedByte())]; for (int i = 0; i < v.length; i++) v[i] = fini(b); return new Dalle(g, l, h, z, v, fini(b), Quoi.de(b.readByte()).ordinal(), b.readInt() & 0xFFFFFF, b.readByte()); }
        private static float fini(ByteBuf b) { float v = b.readFloat(); return v >= 0 && v <= 1024 ? v : 0; }
    }
    /** null : elle n'affiche rien. */
    public static Dalle de(Pose p) { var b = p.bion(); return b == null ? null : b.affiche(); }

    // --- ses réglages ------------------------------------------------------------------------------------------------------------------
    /** Quoi montrer, sa couleur, son mot, son dessin 16 × 16, éteinte à la main ; ce qui vient d'une source (Valeurs) ; l'heure où l'encre s'est figée ; le film du socle. */
    public static final String SCENE = "sc", COULEUR = "cl", MOT = "tx", DESSIN = "d16", NUIT = "nuit", VALEUR = "mv", PART = "mp", IMAGE = "mi", GEL = "gel", FILM = "film", HAUTEUR = "fy", WEB = "web"; public static final int MOT_MAX = 64;
    public static Quoi scene(Dalle f, CompoundTag r) { Quoi q = Quoi.de(r.contains(SCENE) ? r.getByte(SCENE) : f.scene); return f.genre.peut(q) ? q : Quoi.de(f.scene); }
    public static int couleur(Dalle f, CompoundTag r) { return r.contains(COULEUR) ? r.getInt(COULEUR) & 0xFFFFFF : f.couleur; }
    /** Des dessins tout prêts, 16 × 16 ; le premier est là tant que personne n'a peint. Un signe, une couleur (rouge, vert, bleu de 0 à 3). */
    public static final Map<String, String[]> MODELES = new LinkedHashMap<>();
    private static final String SIGNES = ".RVBJOPCWM"; private static final int[] TEINTES = {0, 060, 014, 003, 074, 064, 063, 017, 077, 021};
    static {
        MODELES.put("Cœur", new String[]{"................", "..RRRR....RRRR..", ".RRRRRR..RRRRRR.", "RRPPRRRRRRRRRRRR", "RRPRRRRRRRRRRRRR", "RRRRRRRRRRRRRRRR", "RRRRRRRRRRRRRRRR", "RRRRRRRRRRRRRRRR", ".RRRRRRRRRRRRRR.", "..RRRRRRRRRRRR..", "...RRRRRRRRRR...", "....RRRRRRRR....", ".....RRRRRR.....", "......RRRR......", ".......RR.......", "................"});
        MODELES.put("Sapin", new String[]{".......JJ.......", "......JJJJ......", ".......VV.......", "......VVVV......", ".....VVVVRV.....", "....VVBVVVVV....", "......VVVV......", ".....VVVVVV.....", "....VRVVVVJV....", "...VVVVVVVVVV...", "....VVVVBVVV....", "...VVJVVVVVVV...", "..VVVVVVRVVVVV..", ".VVVBVVVVVVVJVV.", ".......MM.......", ".......MM......."});
        MODELES.put("Éclair", new String[]{"................", ".......JJJJJ....", "......JJJJJ.....", "......JJJJ......", ".....JJJJ.......", ".....JJJ........", "....JJJJJJJJ....", "....JJJJJJJ.....", "......OJJJ......", "......JJJ.......", ".....JJJ........", ".....JJ.........", "....OJ..........", "....O...........", "................", "................"});
        MODELES.put("Fantôme", new String[]{"................", ".....WWWWWW.....", "...WWWWWWWWWW...", "..WWWWWWWWWWWW..", "..WWBBWWWWBBWW..", ".WWWBBWWWWBBWWW.", ".WWWBBWWWWBBWWW.", ".WWWWWWWWWWWWWW.", ".WWWWWPPPPWWWWW.", ".WWWWWWPPWWWWWW.", ".WWWWWWWWWWWWWW.", ".WWWWWWWWWWWWWW.", ".WWWWWWWWWWWWWW.", ".WW.WWWWWWWW.WW.", ".W...WW..WW...W.", "................"});
        MODELES.put("Étoile", new String[]{"................", ".......JJ.......", ".......JJ.......", "......JJJJ......", "......JJJJ......", ".JJJJJJJJJJJJJJ.", "..JJJJJJJJJJJJ..", "....JJJJJJJJ....", "....JJJJJJJJ....", "...JJJJJJJJJJ...", "...JJJJ..JJJJ...", "..JJJJ....JJJJ..", "..JJ........JJ..", ".JJ..........JJ.", "................", "................"});
    }
    public static byte[] modele(String nom) { byte[] d = new byte[256]; String[] m = MODELES.get(nom); for (int i = 0; i < 256; i++) d[i] = (byte) TEINTES[SIGNES.indexOf(m[i / 16].charAt(i % 16))]; return d; }
    private static final byte[] DEPART = modele("Cœur");
    public static byte[] dessin(CompoundTag r) { byte[] d = r.getByteArray(DESSIN); return d.length == 256 ? d : DEPART; }
    /** Ce qui reste de sa lumière si on la dose. */ public static int part(CompoundTag r) { return r.contains(Valeurs.FORCE) ? Math.clamp(r.getInt(Valeurs.FORCE), 0, 100) : 100; }
    /** Ce qu'elle éclaire autour d'elle. */
    static int lumiere(Dalle f, Posee p) { if (f.genre == Genre.ENCRE || !p.on) return 0; Quoi q = scene(f, p.reglage); int c = couleur(f, p.reglage), k = Math.max(c >> 16, Math.max(c >> 8 & 255, c & 255)) * 100 / 255; if (q == Quoi.ARC || q == Quoi.FEU) k = 100; else if (q != Quoi.COULEUR) k = q == Quoi.DESSIN ? 70 : 45; return Math.ceilDiv(f.lumiere * k * part(p.reglage), 10_000); }

    // --- la régler ---------------------------------------------------------------------------------------------------------------------
    /** Sans `tous`, elle seule ; sinon tout ce qui affiche dans sa machine prend la même couleur, et la même scène là où elle va. */
    static boolean recevoir(ServerPlayer j, Reseau.Afficher a) {
        var l = j.serverLevel(); if (!j.mayBuild() || j.isSpectator() || !l.isLoaded(a.pos()) || !j.canInteractWithBlock(a.pos(), 2) || !l.mayInteract(j, a.pos()) || !(l.getBlockEntity(a.pos()) instanceof CadreBE b)) return false;
        Posee p = b.trouver(a.pose()); Dalle f = p == null ? null : de(p.pose); if (f == null || a.dessin().length != 0 && a.dessin().length != 256 || Serrure.tient(j, b, p)) return false; Quoi q = Quoi.de(a.scene()); if (!f.genre.peut(q)) return false;
        String mot = net.minecraft.util.StringUtil.filterText(a.mot()); if (mot.length() > MOT_MAX) mot = mot.substring(0, MOT_MAX); Set<CadreBE> voir = new LinkedHashSet<>();
        for (var n : a.tous() ? b.relies(p) : List.of(new CadreBE.Noeud(b, p))) {
            Posee x = n.p(); Dalle g = de(x.pose); if (g == null) continue; CompoundTag r = x.reglage; boolean moi = x == p; if (g.genre.peut(q)) r.putByte(SCENE, (byte) q.ordinal()); r.putInt(COULEUR, a.couleur() & 0xFFFFFF); if (g.genre.image() && (moi || q == Quoi.TEXTE)) r.putString(MOT, mot);
            if (a.dessin().length == 256 && g.genre.image() && (moi || q == Quoi.DESSIN)) { byte[] d = a.dessin().clone(); for (int i = 0; i < 256; i++) d[i] &= 63; r.putByteArray(DESSIN, d); } allumer(x, a.on(), l); r.remove(FILM); voir.add(n.be());
        }
        for (CadreBE c : voir) { noter(c); c.rafraichir(); } return true;
    }
    private static void allumer(Posee x, boolean on, ServerLevel l) { x.bascule = on; if (!on) x.jusqua = 0; if (on) x.reglage.remove(NUIT); else x.reglage.putBoolean(NUIT, true); geler(x, on, l); }
    /** L'encre éteinte garde l'heure qu'elle montrait. */
    static void geler(Posee x, boolean on, ServerLevel l) { Dalle f = de(x.pose); if (f == null || f.genre != Genre.ENCRE) return; if (on) x.reglage.remove(GEL); else if (!x.reglage.contains(GEL)) x.reglage.putInt(GEL, (int) (l.getDayTime() % 24000)); }
    /** Posée, elle s'allume, sauf si on l'avait éteinte. */
    static void poser(CadreBE b, List<Posee> l) { for (Posee p : l) if (de(p.pose) != null && !p.reglage.getBoolean(NUIT) || Rayon.de(p.pose) == Rayon.Geste.PLATEAU) p.bascule = true; }

    // --- la vraie page web ----------------------------------------------------------------------------------------------------------------
    private static final Set<CadreBE> PAGES = Collections.newSetFromMap(new WeakHashMap<>());
    private static boolean page(Posee p) { Dalle f = de(p.pose); return f != null && scene(f, p.reglage) == Quoi.PAGE; }
    static void noter(CadreBE b) { if (b.poses().stream().anyMatch(Affiche::page)) PAGES.add(b); }
    /** Le vrai internet arrive-t-il jusqu'à ces écrans ? Relu toutes les deux secondes ; dit aux jeux quand ça change. */
    static void tour(MinecraftServer s) {
        if (s.getTickCount() % 40 != 17 || PAGES.isEmpty()) return; boolean partout = Internet.regle.partout();
        for (CadreBE b : List.copyOf(PAGES)) { if (b.isRemoved() || b.poses().stream().noneMatch(Affiche::page)) { PAGES.remove(b); continue; } if (!(b.getLevel() instanceof ServerLevel l) || !l.isLoaded(b.getBlockPos())) continue; boolean change = false; for (Posee p : b.poses()) if (page(p)) { boolean w = partout || Toile.chemin(l, Capteurs.milieu(b.getBlockPos(), p)).internet(); if (w != p.reglage.getBoolean(WEB)) { p.reglage.putBoolean(WEB, w); change = true; } } if (change) b.rafraichir(); }
    }

    // --- une valeur lui arrive ----------------------------------------------------------------------------------------------------------
    static boolean suit(Posee p) { return p.reglage.contains(VALEUR); }
    /** Elle montre un nombre : elle reste allumée même sous le seuil. */
    static boolean compte(Posee p) { Dalle f = de(p.pose); if (f == null) return false; Quoi q = scene(f, p.reglage); return f.genre == Genre.ENCRE || q == Quoi.MESURE || q == Quoi.COURBE; }
    static void oublier(CompoundTag r) { r.remove(VALEUR); r.remove(PART); r.remove(IMAGE); }
    /** Elle la garde ; ne la redit aux jeux que si elle la montre. */
    static void valeur(CadreBE.Noeud x, Dalle f, Valeurs.Lecture n, boolean lettres, Set<CadreBE> voir) {
        CompoundTag r = x.p().reglage; boolean change = !r.contains(VALEUR) || r.getInt(VALEUR) != n.v() || r.getInt(PART) != n.pct(); r.putInt(VALEUR, n.v()); r.putInt(PART, n.pct());
        if (n.image() == null) { change |= r.contains(IMAGE); r.remove(IMAGE); } else if (f.genre.image()) { byte[] d = n.image().apply(lettres ? 16 : 8); change |= !Arrays.equals(d, r.getByteArray(IMAGE)); r.putByteArray(IMAGE, d); }
        Quoi q = scene(f, r); if (change && (q == Quoi.MESURE || q == Quoi.COURBE)) voir.add(x.be());
    }

    // --- le cubion touche son socle --------------------------------------------------------------------------------------------------------
    private static final Map<String, Boolean> SOCLES = new ConcurrentHashMap<>();
    static void vider() { SOCLES.clear(); }
    static boolean socle(String id) { return id.equals("dock") || id.indexOf(':') >= 0 && SOCLES.computeIfAbsent(id, k -> { var d = Univers.connue(k); return d != null && d.brut().has("socle") && d.brut().get("socle").getAsBoolean(); }); }
    /** Y a-t-il un socle dans ce bloc ou contre lui ? Presque toujours non : on ne cherche pas plus loin. */
    private static boolean pres(CadreBE b, ServerLevel l) { for (Posee p : b.poses()) if (socle(p.pose.id())) return true; for (Direction d : Direction.values()) { BlockPos v = b.getBlockPos().relative(d); if (l.isLoaded(v) && l.getBlockEntity(v) instanceof CadreBE x) for (Posee p : x.poses()) if (socle(p.pose.id())) return true; } return false; }
    /** Un cubion vient d'être posé sur un socle : tout ce qui s'allume dedans joue le même film, 3,6 s, puis montre ce qu'il montrait. */
    static void contact(CadreBE b, List<Posee> poses) {
        if (!(b.getLevel() instanceof ServerLevel l)) return; Posee c = null; for (Posee p : poses) if (p.pose.cage()) { c = p; break; } if (c == null || !pres(b, l)) return; var g = b.relies(c); if (g.stream().noneMatch(n -> socle(n.p().pose.id()) && !poses.contains(n.p()))) return;
        int bas = Integer.MAX_VALUE, haut = Integer.MIN_VALUE; for (var n : g) { int y = n.be().getBlockPos().getY() * 1024; bas = Math.min(bas, y + n.p().pose.mm(Direction.Axis.Y)); haut = Math.max(haut, y + n.p().pose.mmMax(Direction.Axis.Y)); }
        Set<CadreBE> voir = new LinkedHashSet<>(); for (var n : g) if (joue(n.p().pose)) { n.p().reglage.putLong(FILM, l.getGameTime()); n.p().reglage.putIntArray(HAUTEUR, new int[]{bas, haut}); n.p().bascule = true; voir.add(n.be()); }
        if (voir.isEmpty()) return; for (CadreBE x : voir) x.rafraichir(); var o = Capteurs.milieu(b.getBlockPos(), c); l.playSound(null, o.x, o.y, o.z, SoundEvents.BEACON_ACTIVATE, SoundSource.BLOCKS, .7f, 1.5f); l.playSound(null, o.x, o.y, o.z, SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.BLOCKS, 1, .8f);
    }
    /** Elle joue le film : une affiche qui éclaire, ou les faces lumineuses du mod. */
    public static boolean joue(Pose p) { Dalle f = de(p); return f != null ? f.genre != Genre.ENCRE : p.bion() != null && (p.bion().leds() > 0 || p.id().equals("face_rgb")); }
    private Affiche() {}
}
