package nexus.client;

import com.google.gson.*;
import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.blaze3d.vertex.*;
import com.mojang.math.Axis;
import java.io.IOException;
import java.nio.file.*;
import java.text.Normalizer;
import java.util.*;
import net.minecraft.Util;
import net.minecraft.client.*;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.*;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.*;
import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.client.event.*;
import net.neoforged.neoforge.client.settings.KeyModifier;
import net.neoforged.neoforge.network.PacketDistributor;
import nexus.*;
import nexus.scene.*;
import org.joml.*;
import org.joml.Math;
import org.lwjgl.glfw.GLFW;

/** Déchirer la réalité, côté joueur (docs/FAILLES.md) : la touche, le choix de l'univers, l'animation et ses bruits. D'une scène, c'est Ailleurs qui tient la faille ; ici, ce qui sert aux deux. */
public final class Failles {
    static final org.slf4j.Logger JOURNAL = com.mojang.logging.LogUtils.getLogger();
    static final KeyMapping TOUCHE = new KeyMapping("key.nexus.faille", InputConstants.KEY_P, "key.categories.nexus");
    private static Minecraft mc() { return Minecraft.getInstance(); }
    static double t() { return Util.getNanos() / 1e9; }

    // --- une faille qu'on voit -------------------------------------------------------------------------------------------------------
    /** Les deux bouts d'une faille ont le même contour : c'est la même déchirure, on n'en rejoue pas l'ouverture en passant. */
    static final class Vue { final String forme; Contour c; Dechirure d; /** Un trou de ver ; null : une déchirure. */ Trous t; final Map<Level, Porte> portes = new WeakHashMap<>(); /** Ailleurs la tient. */ boolean tenue; private int bruits; private long vue = Util.getMillis(); Vue(String f, Contour c, boolean ouverte) { forme = f; this.c = c; if (Trou.est(f)) t = new Trous(f, Failles.t(), ouverte); d = ouverte ? Dechirure.ouverte(c, Failles.t()) : new Dechirure(c, Failles.t()); if (ouverte) bruits = 2; }
        /** Ce qui ne peut pas entourer une bouche (une page du xerboxion, un paquet de shaders) s'ouvre à l'ancienne. Avant qu'elle s'ouvre seulement. */
        void plate() { if (t == null) return; t.jeter(); t = null; c = Contour.lire(Trou.faille(forme)); d = new Dechirure(c, Failles.t()); }
        void ouvrir(double t) { if (this.t != null) this.t.b.ouvrir(t); else d.ouvrir(t); } void fermer(double t) { if (this.t != null) this.t.b.fermer(t); else d.fermer(t); }
        boolean fermee() { return t != null ? t.b.fermee() : d.fermee(); } boolean finie(double s) { return t != null ? t.b.finie(s) : d.finie(s); } boolean passable() { return !fermee() && (t != null ? t.b.passable(Failles.t()) : k() > .5f); }
        float k() { return t != null ? t.b.taille(Failles.t()) : d.ouverte(Failles.t()); }
        /** Un bruit quand elle fend l'air, un quand elle cède, un quand elle se referme. Passer ne fait pas de bruit. */
        private void bruits(Vec3 ou) { double t = Failles.t(); if (bruits == 0) { bruits = 1; bruit("faille.fend", ou); } if (bruits == 1 && !fermee() && (this.t != null ? this.t.b.grandit(t) : d.ouverte(t) > 0)) { bruits = 2; bruit("faille.ouvre", ou); } if (bruits < 3 && fermee()) { bruits = 3; bruit("faille.ferme", ou); } }
    }
    private static final Map<String, Vue> VUES = new HashMap<>();
    private static void bruit(String n, Vec3 ou) { var s = SoundEvent.createVariableRangeEvent(net.minecraft.resources.ResourceLocation.fromNamespaceAndPath("nexus", n)); if (Ailleurs.dedans()) mc().getSoundManager().play(SimpleSoundInstance.forUI(s, 1, .8f)); else if (ou != null && mc().level != null) mc().level.playLocalSound(ou.x, ou.y + 1.2, ou.z, s, SoundSource.BLOCKS, 1.1f, 1, false); }
    /** null : ce n'est pas un contour. */
    static Vue vue(String forme) { Vue v = VUES.get(forme); if (v == null) { Contour c = Contour.lire(forme); if (c == null) return null; VUES.put(forme, v = new Vue(forme, c, false)); } v.vue = Util.getMillis(); return v; }
    static Vue vue(Porte p) { Vue v = VUES.get(p.forme()); if (v == null && p.etat() == 1 && p.age() > 60) { Contour c = Contour.lire(p.forme()); if (c == null) return null; v = new Vue(p.forme(), c, true); VUES.put(p.forme(), v); } if (v == null) v = vue(p.forme()); return v; }
    static float ouverture(Porte p) { Vue v = vue(p); return v == null ? 0 : v.k(); }
    static Peintre.Porte lieu(Vector3d p, double yaw, Contour c, float k) { double y = java.lang.Math.toRadians(yaw); return new Peintre.Porte(p, new Vector3f((float) java.lang.Math.cos(y), 0, (float) java.lang.Math.sin(y)), new Vector3f((float) -java.lang.Math.sin(y), 0, (float) java.lang.Math.cos(y)), c.a(k, null), c.triangles); }

    /** À chaque image, avant tout dessin : où en est chacune. */
    static void image() {
        Minecraft mc = mc(); if (mc.level == null || mc.player == null) { vider(); return; } Trous.debut(); List<Trous> trous = new ArrayList<>(); for (Vue v : VUES.values()) if (v.t != null) trous.add(v.t); Trous.suivre(trous);
        for (Porte p : portes) { if (p.isRemoved()) continue; Vue v = vue(p); if (v == null) continue; v.portes.put(p.level(), p); double t = t(); if (v.t != null && p.etat() == 0 && (Shaders.paquet() || Ailleurs.page(p))) v.plate(); if (p.etat() == 1) v.ouvrir(t); if (p.etat() == 2) v.fermer(t); if (v.t != null) { if (!Ailleurs.dedans() && p.level() == mc.player.level()) v.t.image(p, mc.getTimer().getGameTimeDeltaPartialTick(true)); } else if (Ouvertures.LA && p.fenetre()) Decoupe.poser(p, v.c, v.k()); }
        if (choisie != 0 && passable()) { com.mojang.logging.LogUtils.getLogger().info("Faille : passable {} ms après le choix", Util.getMillis() - choisie); choisie = 0; }
        for (var i = VUES.values().iterator(); i.hasNext(); ) { Vue v = i.next(); if (!v.tenue && v.portes.values().stream().allMatch(net.minecraft.world.entity.Entity::isRemoved) && Util.getMillis() - v.vue > 300) v.fermer(t()); Porte p = v.portes.get(mc.player.level()); if (v.tenue || p != null) v.bruits(p == null ? null : p.position()); if (v.finie(t())) { if (v.t != null) v.t.jeter(); i.remove(); } }
    }
    private static List<Porte> portes = List.of(); private static final Set<Integer> DITES = new HashSet<>();
    private static void tour() {
        Minecraft mc = mc(); if (mc.player == null || mc.level == null) { portes = List.of(); bas = 0; return; } regler();
        List<Porte> l = new ArrayList<>(); for (ClientLevel w : Ouvertures.mondes((ClientLevel) mc.player.level())) for (var e : w.entitiesForRendering()) if (e instanceof Porte p && p.faille()) l.add(p); portes = l;
        for (Porte p : l) if (p.etat() == 0 && mienne(p) && p.scene().isEmpty() && !DITES.contains(p.getId()) && Ouvertures.LA && p.fenetre() && Decoupe.prete(p) && entouree(p)) { DITES.add(p.getId()); demander("prete", RIEN, ""); } if (l.isEmpty()) DITES.clear();
        boolean bas0 = Ailleurs.tenue(TOUCHE); while (TOUCHE.consumeClick()) if (mc.screen == null && !enfoncee) { presser(); enfoncee = true; /* le clavier répète une touche tenue */ } if (!bas0) enfoncee = false;
        for (Porte p : l) if (p.etat() == 0 && mienne(p)) ouverte = p.position(); if (bas != 0) { boolean tenue = mc.screen == null && Ailleurs.tenue(TOUCHE); long t = Util.getMillis() - bas; if (tenue && t >= TENIR) { bas = 0; if (dernier() == null) choisir(); else ouvrir(dernier()); } else if (!tenue) { bas = 0; if (mc.screen == null) choisir(); } }
    }
    private static void vider() { for (Vue v : VUES.values()) if (v.t != null) v.t.jeter(); VUES.clear(); }
    /** Un trou de ver s'ouvre quand on a tout ce qu'on verra dedans. */ private static boolean entouree(Porte p) { Vue v = vue(p); return v == null || v.t == null || v.t.vue(Trous.la(p)); }
    private static boolean mienne(Porte p) { return mc().player != null && p.a().equals(mc().player.getUUID().toString()); }
    /** Dans Minecraft : tout ce qui entoure les failles de ce monde. L'autre côté est déjà dessiné. */
    private static void dessin(RenderLevelStageEvent e) {
        if (e.getStage() != RenderLevelStageEvent.Stage.AFTER_LEVEL || Ailleurs.dedans() || Ailleurs.imbrique() || VUES.isEmpty()) return; Vec3 o = e.getCamera().getPosition(); Vector3d oeil = new Vector3d(o.x, o.y, o.z);
        for (Vue v : List.copyOf(VUES.values())) { Porte p = v.portes.get(mc().level); if (p == null || p.distanceToSqr(o) > 80 * 80) continue; if (v.t != null) { v.t.finir(p, new Matrix4f(e.getModelViewMatrix()), new Matrix4f(e.getProjectionMatrix()), o, t()); continue; } v.d.dessiner(new Matrix4f(e.getModelViewMatrix()), new Matrix4f(e.getProjectionMatrix()), oeil, lieu(new Vector3d(p.getX(), p.getY(), p.getZ()), p.getYRot(), v.c, v.k()), t(), !Shaders.paquet()); }
    }
    /** Sans vue en direct, un tourbillon dans le même contour ; vue par une autre porte, un simple liseré. */
    static void vue(Porte e, PoseStack ps, MultiBufferSource b, float t) {
        Vue f = vue(e); if (f != null && f.t != null) return; float k = f == null ? 0 : f.k(); if (k < .02f) return; float[] p = f.c.a(k, null), q = f.c.racine; int n = p.length / 2; ps.pushPose(); ps.mulPose(Axis.YP.rotationDegrees(-e.getYRot())); var m = ps.last();
        if (!Vues.voit(e)) { VertexConsumer v = b.getBuffer(RenderType.debugQuads()); int A = 6; for (int i = 0; i < n; i++) { int j = (i + 1) % n; for (int a = 0; a < A; a++) for (int[] x : new int[][]{{i, a}, {j, a}, {j, a + 1}, {i, a + 1}}) { float r = x[1] / (float) A, u = q[x[0] * 2] + (p[x[0] * 2] - q[x[0] * 2]) * r, w = q[x[0] * 2 + 1] + (p[x[0] * 2 + 1] - q[x[0] * 2 + 1]) * r, z = .5f + .5f * Mth.sin(w * 5 + r * 7 - t * 2.4f), g = Mth.clamp(z * (.3f + r) + r * r * r * .5f, 0, 1); v.addVertex(m, u, w, 0).setColor((int) (20 + 120 * g), (int) (14 + 110 * g), (int) (54 + 190 * g), 240); } } }
        if (Ailleurs.imbrique()) { VertexConsumer v = b.getBuffer(RenderType.lightning()); for (int i = 0; i < n; i++) { int j = (i + 1) % n; for (int s = 0; s < 2; s++) { float g = 1.06f; int x = s == 0 ? i : j, y = s == 0 ? j : i; v.addVertex(m, p[x * 2], p[x * 2 + 1], 0).setColor(220, 232, 255, 220); v.addVertex(m, p[y * 2], p[y * 2 + 1], 0).setColor(220, 232, 255, 220); v.addVertex(m, p[y * 2] * g, 1.2f + (p[y * 2 + 1] - 1.2f) * g, 0).setColor(120, 160, 255, 0); v.addVertex(m, p[x * 2] * g, 1.2f + (p[x * 2 + 1] - 1.2f) * g, 0).setColor(120, 160, 255, 0); } } }
        ps.popPose();
    }

    // --- la touche --------------------------------------------------------------------------------------------------------------------------
    /** Tenue plus longtemps que ça : la dernière destination, sans rien choisir. */ private static final long TENIR = 350; private static long bas; private static boolean enfoncee; /** Où l'on vient d'en ouvrir une, même si c'était à côté. */ private static Vec3 ouverte; private static final Adresse RIEN = new Adresse("", "x", 0, 0, 0, "");
    private static void demander(String quoi, Adresse a, String forme) { if (mc().getConnection() != null && mc().getConnection().hasChannel(Reseau.Fendre.T)) PacketDistributor.sendToServer(new Reseau.Fendre(quoi, a, forme)); }
    static void dire(String quoi) { demander(quoi, RIEN, ""); }
    static void presser() {
        Minecraft mc = mc(); if (mc.player == null) return; if (!mc.getConnection().hasChannel(Reseau.Fendre.T)) { mot("Ce serveur ne connaît pas les failles"); return; }
        /* celle qu'on a devant soi se referme ; celle qu'on a dans le dos laisse la place à une autre */ if (Ailleurs.dedans()) { if (Ailleurs.devantSoi() && Ailleurs.recoudre()) return; } else for (Porte p : portes) if (!p.isRemoved() && p.etat() < 2 && p.level() == mc.player.level() && mienne(p) && p.distanceToSqr(mc.player) < 24 * 24 && p.position().add(0, 1.2, 0).subtract(mc.player.getEyePosition()).normalize().dot(mc.player.getLookAngle()) > (p.age() < 160 && p.position().equals(ouverte) ? -2 : .4)) { dire("fermer"); return; } bas = Util.getMillis();
    }
    /** « Interactions sociales » est aussi sur P : tant que les deux se gênent, elle passe à Ctrl+P. Il peut tout changer dans les commandes. */
    private static void regler() {
        if (regle) return; regle = true; lire(); KeyMapping k = mc().options.keySocialInteractions; if (TOUCHE.getKey().getValue() != InputConstants.KEY_P || k.getKey().getValue() != InputConstants.KEY_P || k.getKeyModifier() != KeyModifier.NONE) return; k.setKeyModifierAndCode(KeyModifier.CONTROL, k.getKey()); KeyMapping.resetMapping(); mc().options.save();
    }
    private static boolean regle;
    /** Un trou de ver, si ce jeu peut le dessiner et si ce serveur les connaît ; sinon une déchirure. */ static String nouvelle(Adresse a) { long g = new java.util.Random().nextLong() >>> 12; boolean scene = a.dimension().startsWith("scene:"); return !Shaders.paquet() && (Ouvertures.LA || scene) && mc().getConnection().hasChannel(Reseau.Ver.T) ? Trou.neuf(g) : Contour.faille(g); }
    /** Pour le banc : peut-on passer par l'une d'elles ? Et combien de temps il a attendu. */ private static long choisie; public static boolean passable() { if (mc().player == null) return false; if (Ailleurs.dedans()) return Ailleurs.passable(); for (Vue v : VUES.values()) if (v.passable() && v.portes.containsKey(mc().player.level())) return true; return false; }
    private static void ouvrir(Adresse a) { choisie = Util.getMillis(); retenir(a); if (Ailleurs.dedans()) Ailleurs.fendre(a); else demander("ouvrir", a, nouvelle(a)); }
    public static void reponse(Reseau.Fendue f) { if (!f.oui() && !f.mot().isEmpty()) mot(f.mot()); Ailleurs.reponse(f); }
    static void mot(String s) { if (Ailleurs.dedans()) Ailleurs.annoncer(s); else if (mc().player != null) mc().player.displayClientMessage(Component.literal(s).withColor(0xB7A6FF), true); }

    // --- ce qu'on garde : les dernières, et les préférées ----------------------------------------------------------------------------------
    private static final Path FICHIER = Path.of("nexus", "failles.json"); private static JsonObject note = new JsonObject();
    private static void lire() { try { if (Files.isRegularFile(FICHIER)) note = JsonParser.parseString(Files.readString(FICHIER)).getAsJsonObject(); } catch (IOException | RuntimeException e) { note = new JsonObject(); } for (String k : List.of("dernieres", "preferees")) if (!note.has(k) || !note.get(k).isJsonArray()) note.add(k, new JsonArray()); }
    private static void ecrire() { try { Files.createDirectories(FICHIER.getParent()); Files.writeString(FICHIER, note.toString()); } catch (IOException e) { com.mojang.logging.LogUtils.getLogger().warn("Failles : {}", e.toString()); } }
    private static String cle(String u, String d) { return u + "|" + d; }
    private static List<String> liste(String k) { List<String> l = new ArrayList<>(); for (JsonElement e : note.getAsJsonArray(k)) l.add(e.getAsString()); return l; }
    private static void poser(String k, List<String> l) { JsonArray a = new JsonArray(); l.forEach(a::add); note.add(k, a); ecrire(); }
    private static void retenir(Adresse a) { List<String> l = liste("dernieres"); String c = cle(a.univers(), a.dimension()); l.remove(c); l.addFirst(c); poser("dernieres", l.size() > 12 ? l.subList(0, 12) : l); }
    private static Adresse adresse(String c) { int k = c.indexOf('|'); return new Adresse(c.substring(0, k), c.substring(k + 1), 0, Adresse.SURFACE, 0, ""); }
    private static Adresse dernier() { List<String> l = liste("dernieres"); return l.isEmpty() || l.getFirst().indexOf('|') < 0 ? null : adresse(l.getFirst()); }

    // --- choisir -------------------------------------------------------------------------------------------------------------------------------
    private static List<Reseau.Lieu> connus = List.of();
    static void lieux(Reseau.Lieux l) { connus = l.liste(); if (mc().screen instanceof Choix c) c.trier(); }
    private static void choisir() { dire("liste"); mc().setScreen(new Choix()); }
    private static String simple(String s) { return Normalizer.normalize(s, Normalizer.Form.NFD).replaceAll("\\p{M}", "").toLowerCase(Locale.ROOT); }
    /** Un panneau étroit : on tape, on descend, Entrée. Les préférées d'abord, puis les dernières. Le même partout, dans Minecraft comme dans une scène. */
    static final class Choix extends Ailleurs.Fenetres {
        private String cherche = ""; private int choix, haut; private List<Reseau.Lieu> l = List.of(); private static final int W = 230, N = 8, H = 24; private int mx0 = -1, my0 = -1; Choix() { trier(); }
        void trier() { List<String> p = liste("preferees"), d = liste("dernieres"); String[] m = simple(cherche).trim().split("\\s+"); l = connus.stream().filter(x -> { String s = simple(x.nom() + " " + x.univers2() + " " + x.univers() + " " + x.dimension()); for (String q : m) if (!s.contains(q)) return false; return true; }).sorted(Comparator.comparingInt((Reseau.Lieu x) -> { String c = cle(x.univers(), x.dimension()); int a = p.indexOf(c), b = d.indexOf(c); return (x.ok() ? 0 : 10_000) + (a >= 0 ? a : b >= 0 ? 100 + b : 1000); }).thenComparing(Reseau.Lieu::univers2)).toList(); viser(choix); }
        private void viser(int k) { choix = Mth.clamp(k, 0, Math.max(0, l.size() - 1)); haut = Mth.clamp(haut, Math.max(0, choix - N + 1), Math.max(0, Math.min(choix, Math.max(0, l.size() - 1)))); }
        private void prendre(int k) { if (k < 0 || k >= l.size() || !l.get(k).ok()) return; Reseau.Lieu x = l.get(k); onClose(); ouvrir(adresse(cle(x.univers(), x.dimension()))); }
        private void aimer(int k) { if (k < 0 || k >= l.size()) return; String c = cle(l.get(k).univers(), l.get(k).dimension()); List<String> p = liste("preferees"); if (!p.remove(c)) p.add(c); poser("preferees", p); trier(); }
        /** Deux endroits du même nom : on ajoute ce qui les distingue. */ private String nom(Reseau.Lieu x) { for (Reseau.Lieu y : connus) if (y != x && y.nom().equals(x.nom()) && y.univers().equals(x.univers())) return x.nom() + " · " + x.dimension().substring(x.dimension().indexOf(':') + 1); return x.nom(); }
        private static String court(String s, int w) { if (Ailleurs.large(s) <= w) return s; while (s.length() > 1 && Ailleurs.large(s + "…") > w) s = s.substring(0, s.length() - 1); return s + "…"; }
        @Override public void render(GuiGraphics g, int mx, int my, float p) {
            boutons.clear(); int x = width / 2 - W / 2, h = 34 + N * H + 18, y = Math.max(4, height / 2 - h / 2); boolean bouge = mx != mx0 || my != my0; mx0 = mx; my0 = my; g.fill(x, y, x + W, y + h, 0xD80A0C14); g.fill(x, y, x + W, y + 1, 0xFF9CC4FF);
            Ailleurs.mot(g, cherche.isEmpty() ? "Vers quel univers ?" : court(cherche, W - 30), x + 12, y + 12, cherche.isEmpty() ? 0xFF7C8AA0 : 0xFFE8EEF2, false); if (!cherche.isEmpty() && Util.getMillis() / 500 % 2 == 0) { int c = x + 13 + Ailleurs.large(court(cherche, W - 30)); g.fill(c, y + 10, c + 1, y + 21, 0xFFE8EEF2); } g.fill(x + 12, y + 25, x + W - 12, y + 26, 0x30E8EEF2);
            if (l.isEmpty()) Ailleurs.mot(g, connus.isEmpty() ? "…" : "Aucun univers de ce nom", x + W / 2, y + 60, 0xFF7C8AA0, true); List<String> aimees = liste("preferees");
            for (int i = 0; i < N && i + haut < l.size(); i++) { int k = i + haut, a = y + 30 + i * H; Reseau.Lieu q = l.get(k); boolean dessus = mx >= x + 6 && mx < x + W - 6 && my >= a && my < a + H; if (dessus && bouge) choix = k; if (k == choix) g.fill(x + 6, a, x + W - 6, a + H - 1, 0x309CC4FF);
                Ailleurs.mot(g, court(nom(q), W - 44), x + 12, a + 2, q.ok() ? 0xFFE8EEF2 : 0xFF59647A, false); Ailleurs.mot(g, court(q.ok() ? q.univers2() : q.univers2() + " · fermé", W - 44), x + 12, a + 13, q.ok() ? 0xFF8494AC : 0xFF4A5468, false); boolean aime = aimees.contains(cle(q.univers(), q.dimension()));
                if (aime || dessus || k == choix) losange(g, x + W - 18, a + H / 2 - 1, aime ? 0xFFFFC46B : 0x60E8EEF2); boutons.add(new Bouton(x + W - 28, a, 22, H, "", () -> aimer(k))); boutons.add(new Bouton(x + 6, a, W - 34, H, "", () -> prendre(k))); }
            Ailleurs.mot(g, "Entrée : ouvrir · Tab : préféré · P tenu : la dernière", x + W / 2, y + h - 13, 0xFF6A7890, true);
        }
        private static void losange(GuiGraphics g, int x, int y, int c) { for (int i = -3; i <= 3; i++) { int w = 3 - Math.abs(i); g.fill(x - w, y + i, x + w + 1, y + i + 1, c); } }
        @Override public boolean charTyped(char c, int m) { if (Character.isISOControl(c) || cherche.length() >= 40 || cherche.isEmpty() && c == ' ') return true; cherche += c; haut = choix = 0; trier(); return true; }
        @Override public boolean keyPressed(int k, int s, int m) {
            switch (k) { case GLFW.GLFW_KEY_DOWN -> viser(choix + 1); case GLFW.GLFW_KEY_UP -> viser(choix - 1); case GLFW.GLFW_KEY_PAGE_DOWN -> viser(choix + N); case GLFW.GLFW_KEY_PAGE_UP -> viser(choix - N); case GLFW.GLFW_KEY_ENTER, GLFW.GLFW_KEY_KP_ENTER -> prendre(choix); case GLFW.GLFW_KEY_TAB -> aimer(choix); case GLFW.GLFW_KEY_BACKSPACE -> { if (!cherche.isEmpty()) { cherche = (m & GLFW.GLFW_MOD_CONTROL) != 0 ? "" : cherche.substring(0, cherche.length() - 1); trier(); } } case GLFW.GLFW_KEY_ESCAPE -> onClose(); default -> { } } return true;
        }
        @Override public boolean mouseScrolled(double a, double b, double h, double d) { haut = Mth.clamp(haut - (int) java.lang.Math.signum(d) * 2, 0, Math.max(0, l.size() - N)); choix = Mth.clamp(choix, haut, Math.max(haut, Math.min(haut + N - 1, l.size() - 1))); return true; }
        @Override public void tick() { if (mc().player == null || !mc().player.isAlive()) onClose(); }
    }

    static void brancher(IEventBus jeu) { jeu.addListener(Failles::dessin); Trous.brancher(jeu); jeu.addListener((ClientTickEvent.Post e) -> tour()); jeu.addListener((ClientPlayerNetworkEvent.LoggingOut e) -> { vider(); portes = List.of(); connus = List.of(); bas = 0; }); }
    private Failles() {}
}
