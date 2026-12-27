package nexus.client;

import com.google.gson.*;
import com.mojang.blaze3d.vertex.*;
import com.mojang.math.Axis;
import java.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.*;
import net.neoforged.neoforge.client.event.*;
import nexus.*;
import org.joml.*;

/** Tic, dessiné là où il est, à la façon de l'appareil : en volume sur un hologramme, en LED sur une matrice ou un anneau, à l'écran du téléphone. Aucun geste d'ici : sa place et son allure viennent de lui. */
public final class Tic {
    private static Reseau.TicVu vu = Reseau.TicVu.RIEN; private static long quand; private static Allure allure = Allure.lire(""); private static String texte = ""; private static float x = 500, y = 500, z = 500; private static long image;
    public static void recu(Reseau.TicVu v) { if (vu.ou() != v.ou() || !vu.pos().equals(v.pos()) || vu.entite() != v.entite()) { x = v.x(); y = v.y(); z = v.z(); } vu = v; quand = System.currentTimeMillis(); if (!v.allure().equals(texte)) { texte = v.allure(); allure = Allure.lire(texte); } }
    static void quitter() { vu = Reseau.TicVu.RIEN; }
    private static boolean la() { if (vu.ou() != 0 && System.currentTimeMillis() - quand > 9000) vu = Reseau.TicVu.RIEN; return vu.ou() != 0; }
    private static void glisser() { long t = net.minecraft.Util.getMillis(); float k = 1 - (float) java.lang.Math.exp(-java.lang.Math.min(200, t - image) / 350f); image = t; x += (vu.x() - x) * k; y += (vu.y() - y) * k; z += (vu.z() - z) * k; }

    // --- son allure, décrite par son programme : bornée, et ce qu'on ne comprend pas est ignoré --------------------------------------
    record Dessin(char forme, float[] n, int c) {}
    record Allure(boolean carre, int corps, int cadran, int cloches, List<Dessin> dessins) {
        static Allure lire(String s) {
            boolean carre = false; int[] c = {0xF2A43A, 0xFFF1D6, 0xE6C83C}; List<Dessin> l = new ArrayList<>();
            try { if (!s.isEmpty()) for (JsonElement e : JsonParser.parseString(s).getAsJsonArray()) {
                JsonArray d = e.getAsJsonArray(); String m = d.get(0).getAsString(); int k = List.of("corps", "cadran", "cloches").indexOf(m);
                if (m.equals("forme")) carre = d.get(1).getAsString().equals("carre"); else if (k >= 0) { int v = couleur(d.get(1)); if (v >= 0) c[k] = v; }
                else { int n = switch (m) { case "cercle" -> 3; case "trait" -> 5; case "triangle" -> 6; default -> 0; }; if (n == 0 || d.size() < n + 2 || l.size() >= 32) continue; float[] f = new float[n]; boolean bon = true; for (int i = 0; i < n; i++) { f[i] = d.get(i + 1).getAsFloat(); bon &= Float.isFinite(f[i]); f[i] = Mth.clamp(f[i], -100, 200); } int v = couleur(d.get(n + 1)); if (bon && v >= 0) l.add(new Dessin(m.charAt(1), f, v)); }
            } } catch (RuntimeException e) { /* une allure illisible : son corps ordinaire */ }
            return new Allure(carre, c[0], c[1], c[2], List.copyOf(l));
        }
        private static int couleur(JsonElement e) { String s = e.getAsString(); if (s.matches("#[0-9a-fA-F]{3}")) s = "#" + s.charAt(1) + s.charAt(1) + s.charAt(2) + s.charAt(2) + s.charAt(3) + s.charAt(3); return s.matches("#[0-9a-fA-F]{6}") ? Integer.parseInt(s.substring(1), 16) : -1; }
    }

    // --- peindre, dans son repère : (0, 0) au milieu du corps, 21 de demi-côté, y vers le bas, z vers celui qui regarde --------------------
    private static final class Peintre {
        final VertexConsumer v; final Matrix4f m; final float dz; final int a; float z, clarte = 1;
        Peintre(VertexConsumer v, Matrix4f m, float dz, int a) { this.v = v; this.m = m; this.dz = dz; this.a = a; }
        void coin(float x, float y, float z, int c) { if (clarte < 1) c = ombre(c, (int) (clarte * 100)); v.addVertex(m, x, y, z).setColor(c >> 16 & 255, c >> 8 & 255, c & 255, a); }
        void quad(float x1, float y1, float x2, float y2, float x3, float y3, float x4, float y4, int c) { coin(x1, y1, z, c); coin(x2, y2, z, c); coin(x3, y3, z, c); coin(x4, y4, z, c); }
        void boite(float x1, float y1, float x2, float y2, int c) { quad(x1, y1, x1, y2, x2, y2, x2, y1, c); z += dz; }
        void trait(float x1, float y1, float x2, float y2, float e, int c) { float dx = x2 - x1, dy = y2 - y1, l = Mth.sqrt(dx * dx + dy * dy); if (l < 1e-4f) return; float nx = -dy / l * e / 2, ny = dx / l * e / 2; quad(x1 + nx, y1 + ny, x2 + nx, y2 + ny, x2 - nx, y2 - ny, x1 - nx, y1 - ny, c); z += dz; }
        void rond(float cx, float cy, float rx, float ry, int c) { int n = 16; for (int i = 0; i < n; i += 2) { float p = Mth.TWO_PI * i / n, q = Mth.TWO_PI * (i + 1) / n, r = Mth.TWO_PI * (i + 2) / n; quad(cx, cy, cx + rx * Mth.cos(p), cy + ry * Mth.sin(p), cx + rx * Mth.cos(q), cy + ry * Mth.sin(q), cx + rx * Mth.cos(r), cy + ry * Mth.sin(r), c); } z += dz; }
        void corps(float r, int c) { if (allure.carre) boite(-r, -r, r, r, c); else rond(0, 0, r, r, c); }
        /** Une barre pleine, vue de partout. */
        void barre(float x1, float y1, float z1, float x2, float y2, float z2, int c) {
            float[][] p = {{x1, y1, z1}, {x2, y1, z1}, {x2, y2, z1}, {x1, y2, z1}, {x1, y1, z2}, {x2, y1, z2}, {x2, y2, z2}, {x1, y2, z2}}; int[][] f = {{0, 1, 2, 3}, {4, 5, 6, 7}, {0, 1, 5, 4}, {3, 2, 6, 7}, {0, 3, 7, 4}, {1, 2, 6, 5}}; int[] o = {100, 100, 112, 74, 88, 88};
            for (int i = 0; i < 6; i++) for (int k : f[i]) coin(p[k][0], p[k][1], p[k][2], ombre(c, o[i]));
        }
    }
    private static int ombre(int c, int k) { return java.lang.Math.min(255, (c >> 16 & 255) * k / 100) << 16 | java.lang.Math.min(255, (c >> 8 & 255) * k / 100) << 8 | java.lang.Math.min(255, (c & 255) * k / 100); }
    private static int secondes() { return (int) java.lang.Math.floorMod(System.currentTimeMillis() / 1000 + vu.sec(), 60L); }
    private static float bord(float a) { return allure.carre ? 1 / java.lang.Math.max(Mth.abs(Mth.sin(a)), Mth.abs(Mth.cos(a))) : 1; }
    private static void devant(Peintre p) {
        p.corps(21, allure.corps); p.corps(16, allure.cadran); float z0 = p.z;
        for (int i = 0; i < 12; i++) { float a = i * Mth.PI / 6, b = bord(a); p.z = z0; p.trait(Mth.sin(a) * 13 * b, -Mth.cos(a) * 13 * b, Mth.sin(a) * 14.6f * b, -Mth.cos(a) * 14.6f * b, i % 3 == 0 ? 1.6f : .9f, 0xC9A77A); }
        boolean dort = vu.humeur().contains("dort"); for (int k = -1; k <= 1; k += 2) { p.z = z0 + p.dz; if (dort) p.trait(k * 6.5f - 2.6f, -4.9f, k * 6.5f + 2.6f, -4.9f, 1.6f, 0x1E1414); else { p.rond(k * 6.5f, -5.5f, 3.5f, 4, 0x8A7A66); p.rond(k * 6.5f, -5.5f, 3, 3.5f, 0xFFFFFF); } }
        p.z = z0 + 3 * p.dz; aiguille(p, vu.minutes() % 60 * 6, 12.5f, 1.5f, 0x4B2178); aiguille(p, vu.minutes() % 720 / 2f, 8.5f, 2.4f, 0x2A1A10); aiguille(p, secondes() * 6, 13.5f, .7f, 0xE5483C); p.rond(0, 0, 1.9f, 1.9f, 0xE5483C); float z1 = p.z;
        if (!dort) for (int k = -1; k <= 1; k += 2) { p.z = z1; p.rond(k * 6.5f, -5.5f, 1.7f, 2.1f, 0x1E1414); } decor(p);
    }
    private static void aiguille(Peintre p, float d, float l, float e, int c) { float a = d * Mth.DEG_TO_RAD; p.trait(0, 0, Mth.sin(a) * l, -Mth.cos(a) * l, e, c); }
    private static void decor(Peintre p) {
        for (Dessin d : allure.dessins) { float[] n = new float[d.n.length]; for (int i = 0; i < n.length; i++) n[i] = d.n[i] * .42f - 21; float e = Mth.clamp(d.n[d.n.length - 1], 0, 100) * .42f;
            switch (d.forme) { case 'e' -> p.rond(n[0], n[1], e, e, d.c); case 'r' -> { if (d.n.length == 5) p.trait(n[0], n[1], n[2], n[3], java.lang.Math.max(.5f, e), d.c); else { p.quad(n[0], n[1], n[2], n[3], n[4], n[5], n[4], n[5], d.c); p.z += p.dz; } } default -> { } } }
    }
    /** En volume : deux faces, sa tranche, ses pattes, ses bras, ses cloches, et la clé dans son dos. */
    private static void volume(VertexConsumer v, Matrix4f m, float dz) {
        Peintre p = new Peintre(v, m, dz, 235); for (int k = -1; k <= 1; k += 2) { p.barre(k * 9 - 2, 19, -2, k * 9 + 2, 29, 2, 0xC9C2B4); p.barre(k * 9 - 2.6f, 28, -2, k * 9 + 2.6f, 32, 6, 0xA8A194); p.barre(k * 23 - 2, 3, -1.6f, k * 23 + 2, 15, 1.6f, 0xC9C2B4); p.barre(k * 23 - 2.6f, 14, -2.4f, k * 23 + 2.6f, 19, 2.4f, 0xF7F0E0); p.barre(k * 13 - 6, -28, -4.5f, k * 13 + 6, -21, 4.5f, allure.cloches); }
        p.barre(-1.2f, -31, -1.2f, 1.2f, -21, 1.2f, 0xC9C2B4); if (allure.carre) p.barre(-21, -21, -5, 21, 21, 5, 0xC9761C); else for (int i = -5; i < 5; i++) { p.z = i; p.rond(0, 0, 21, 21, 0xC9761C); }
        p.z = 5 + dz; devant(p); Peintre d = new Peintre(v, m, -dz, 235); d.z = -5 - dz; d.corps(21, 0xDD8F2C); d.corps(16.6f, 0xA9621A); d.corps(15.4f, 0xDD8F2C); d.barre(-1.2f, -1.2f, -10, 1.2f, 1.2f, -5, 0xE6C83C); float a = secondes() * Mth.PI / 6, c = Mth.cos(a), s = Mth.sin(a);
        for (float q = -11.5f; q <= -10.4f; q += 1) { d.z = q; d.trait(-6.5f * c, -6.5f * s, 6.5f * c, 6.5f * s, 4, 0xE6C83C); }
    }

    /** De face, avec ses pattes et ses cloches. */
    private static void entier(Peintre p) { for (int s = -1; s <= 1; s += 2) { p.boite(s * 9 - 2, 20, s * 9 + 2, 30, 0xC9C2B4); p.boite(s * 13 - 6, -28, s * 13 + 6, -20, allure.cloches); } devant(p); }

    // --- projeté : une image, que Projecteurs pose sur les surfaces ----------------------------------------------------------------------
    private static final int COTE = 256; private static final float TOUR = 34; private static net.minecraft.client.renderer.texture.DynamicTexture diapo; private static List<Object> peinte;
    /** null : il n'est pas projeté en ce moment. */
    static Projecteurs.Image projete() {
        if (!la() || vu.genre() != Nid.PROJECTION) return null; glisser(); var a = List.<Object>of(texte, vu.minutes(), secondes(), vu.humeur()); if (!a.equals(peinte)) { peinte = a; peindre(); }
        float g = .4f * vu.gros() / 1000; return new Projecteurs.Image(diapo.getId(), (float) vu.terrain().s(x), (float) vu.terrain().t(y), g, g, new Projection.Source(vu.pos(), vu.pose(), vu.entite()), vu.terrain().autres());
    }
    /** Le même dessin, peint dans une image : deux points par point, puis lissé. */
    private static void peindre() {
        int n = COTE * 2; int[] f = new int[n * n]; entier(new Peintre(new Toile(f, n), new Matrix4f().scale(n / 2f / TOUR).translate(TOUR, TOUR, 0), 0, 255));
        if (diapo == null) { diapo = new net.minecraft.client.renderer.texture.DynamicTexture(COTE, COTE, false); diapo.setFilter(true, false); diapo.bind(); com.mojang.blaze3d.platform.GlStateManager._texParameter(3553, 10242, 33071); com.mojang.blaze3d.platform.GlStateManager._texParameter(3553, 10243, 33071); } var im = diapo.getPixels();
        for (int j = 0; j < COTE; j++) for (int i = 0; i < COTE; i++) { int r = 0, v = 0, b = 0, k = 0; for (int q = 0; q < 4; q++) { int c = f[(2 * j + q / 2) * n + 2 * i + q % 2]; if (c != 0) { k++; r += c >> 16 & 255; v += c >> 8 & 255; b += c & 255; } } im.setPixelRGBA(i, j, k == 0 ? 0 : k * 255 / 4 << 24 | b / k << 16 | v / k << 8 | r / k); } diapo.upload();
    }
    /** Reçoit des quadrilatères convexes et les remplit, dans l'ordre. */
    private static final class Toile implements VertexConsumer {
        private final int[] f; private final int n; private final float[] p = new float[8]; private int k, couleur; Toile(int[] f, int n) { this.f = f; this.n = n; }
        @Override public VertexConsumer addVertex(float x, float y, float z) { p[k++] = x; p[k++] = y; return this; }
        @Override public VertexConsumer setColor(int r, int g, int b, int a) { couleur = 255 << 24 | r << 16 | g << 8 | b; if (k == 8) { k = 0; remplir(); } return this; }
        private void remplir() {
            float h = n, b = 0; for (int i = 1; i < 8; i += 2) { h = java.lang.Math.min(h, p[i]); b = java.lang.Math.max(b, p[i]); }
            for (int y = java.lang.Math.max(0, (int) h); y < java.lang.Math.min(n, b + 1); y++) { float c = y + .5f, g = 1e9f, d = -1e9f; for (int i = 0; i < 4; i++) { float x1 = p[2 * i], y1 = p[2 * i + 1], x2 = p[(2 * i + 2) % 8], y2 = p[(2 * i + 3) % 8]; if (y1 <= c == y2 <= c) continue; float x = x1 + (x2 - x1) * (c - y1) / (y2 - y1); g = java.lang.Math.min(g, x); d = java.lang.Math.max(d, x); } for (int x = java.lang.Math.max(0, java.lang.Math.round(g)); x < java.lang.Math.min(n, java.lang.Math.round(d)); x++) f[y * n + x] = couleur; }
        }
        @Override public VertexConsumer setUv(float u, float v) { return this; } @Override public VertexConsumer setUv1(int u, int v) { return this; } @Override public VertexConsumer setUv2(int u, int v) { return this; } @Override public VertexConsumer setNormal(float x, float y, float z) { return this; }
    }

    // --- dans le monde ------------------------------------------------------------------------------------------------------------------------
    static void dessin(RenderLevelStageEvent e) {
        if (e.getStage() != RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS || !la() || vu.ou() >= 3 || vu.genre() == Nid.PROJECTION) return; Minecraft mc = Minecraft.getInstance(); if (mc.level == null) return; glisser();
        PoseStack ps = e.getPoseStack(); Vec3 cam = e.getCamera().getPosition(), c; Direction dir = Direction.NORTH; Pose q = vu.pose(); var buf = mc.renderBuffers().bufferSource();
        if (vu.ou() == 2) { var t = mc.level.getEntity(vu.entite()); if (t == null || vu.genre() != 3 && vu.genre() != Nid.QUATRE) return; c = t.getPosition(e.getPartialTick().getGameTimeDeltaPartialTick(false)).add(0, .19, 0); }
        else { if (!(mc.level.getBlockEntity(vu.pos()) instanceof CadreBE b) || b.trouver(q) == null || q.bion() == null) return; dir = q.dir(); c = Vec3.atLowerCornerOf(vu.pos()).add((q.mm(Direction.Axis.X) + q.mmMax(Direction.Axis.X)) / 2048., (q.mm(Direction.Axis.Y) + q.mmMax(Direction.Axis.Y)) / 2048., (q.mm(Direction.Axis.Z) + q.mmMax(Direction.Axis.Z)) / 2048.); }
        double loin = c.distanceTo(cam); if (loin > 48) return; Vec3 o = c.subtract(cam); ps.pushPose(); ps.translate(o.x, o.y, o.z);
        if (vu.genre() == 3 || vu.genre() == Nid.QUATRE) {
            Vector3f f = vu.ou() == 2 ? new Vector3f(0, 0, 1) : dir.getAxis() == Direction.Axis.Y ? Rot.q(q.rot()).transform(new Vector3f(0, 1, 0)) : new Vector3f(dir.getStepX(), 0, dir.getStepZ()); if (vu.ou() == 1) ps.translate(dir.getStepX() * .072, dir.getStepY() * .072, dir.getStepZ() * .072);
            rayon(buf.getBuffer(RenderType.lightning()), ps.last().pose(), dir, vu.ou() == 1); buf.endBatch(RenderType.lightning()); ps.mulPose(Axis.YP.rotation((float) java.lang.Math.atan2(f.x, f.z))); float k = java.lang.Math.min(vu.gros(), 1400) / 1000f / 1024;
            ps.translate((x - 500) / 500 * .02, (500 - y) / 500 * .012, (z - 500) / 500 * .014); ps.scale(k, -k, k); VertexConsumer v = buf.getBuffer(RenderType.debugQuads()); volume(v, ps.last().pose(), .12f + (float) loin * .05f);
        } else {
            // de face, en mm : x à droite de celui qui regarde, y en bas, z vers lui
            if (vu.genre() == Nid.JEU) { ps.mulPose(Rot.q(q.rot())); ps.scale(-1 / 1024f, -1 / 1024f, -1 / 1024f); ps.translate((x - 500) / 500 * NidJeu.LARGE, NidJeu.HAUT + (y - 500) / 500 * NidJeu.GRAND, 9.8f + loin * .05f); ps.scale(.36f, .36f, 1); entier(new Peintre(buf.getBuffer(RenderType.debugQuads()), ps.last().pose(), .12f + (float) loin * .03f, 255)); buf.endBatch(RenderType.debugQuads()); ps.popPose(); return; }
            ps.mulPose(Rot.q(q.rot())); float av = q.bion().plaque() ? q.bion().ep() / 2f : q.bion().mm() / 2f; ps.scale(-1 / 1024f, -1 / 1024f, -1 / 1024f); ps.translate(0, 0, av + 1.4f + loin * .05f); VertexConsumer v = buf.getBuffer(RenderType.debugQuads()); Peintre p = new Peintre(v, ps.last().pose(), .3f + (float) loin * .05f, 255); var af = q.bion().affiche(); if (af != null) { var t = q.bion().enMm(); float[] g = af.zone(); ps.translate(t[0] / 2f - (g[0] + g[2]) / 2, t[1] / 2f - (g[1] + g[3]) / 2, 0); p = new Peintre(v, ps.last().pose(), .3f + (float) loin * .05f, 255); dalle(p, af); } else if (vu.genre() == 2) matrice(p, q.bion().leds()); else anneau(p);
        }
        buf.endBatch(RenderType.debugQuads()); ps.popPose();
    }
    /** Son vrai cadran, sur le corps que ce jeu lui donne (PromeneurVu). Sans nouvelles de lui : le même, tout simple. */
    static void visage(PoseStack ps, net.minecraft.client.renderer.MultiBufferSource b, int entite, float clarte, float dz) { if (!la() || vu.ou() != 4 || vu.entite() != entite) allure = Allure.lire(texte = ""); Peintre p = new Peintre(b.getBuffer(RenderType.debugQuads()), ps.last().pose(), dz, 255); p.clarte = clarte; devant(p); }
    /** La lueur du plexi : du petit carré de l'écran vers le large. */
    private static void rayon(VertexConsumer v, Matrix4f m, Direction d, boolean pose) {
        if (!pose) return; Vector3f n = d.step(), u = d.getAxis() == Direction.Axis.Y ? new Vector3f(1, 0, 0) : new Vector3f(0, 1, 0), w = new Vector3f(n).cross(u); float a = .012f, b = .05f, p = -.064f, h = .052f; int[][] s = {{1, 1}, {1, -1}, {-1, -1}, {-1, 1}};
        for (int i = 0; i < 4; i++) { int[] r = s[i], t = s[(i + 1) % 4]; lueur(v, m, n, u, w, p, a, r, 60); lueur(v, m, n, u, w, p, a, t, 60); lueur(v, m, n, u, w, h, b, t, 8); lueur(v, m, n, u, w, h, b, r, 8); }
    }
    private static void lueur(VertexConsumer v, Matrix4f m, Vector3f n, Vector3f u, Vector3f w, float h, float r, int[] s, int a) { v.addVertex(m, n.x * h + (u.x * s[0] + w.x * s[1]) * r, n.y * h + (u.y * s[0] + w.y * s[1]) * r, n.z * h + (u.z * s[0] + w.z * s[1]) * r).setColor(90, 200, 255, a); }
    /** Ses LED : son contour, ses yeux, ses aiguilles. En rouge seulement, tout ce qui compte est allumé, le reste éteint. */
    static int[] leds(int n, Allure a, int minutes, boolean dort) {
        int[] d = new int[n * n]; boolean rouge = n == 16; for (int i = 0; i < d.length; i++) { int c = i % n, l = i / n; boolean b = c == 0 || l == 0 || c == n - 1 || l == n - 1, coin = (c == 0 || c == n - 1) && (l == 0 || l == n - 1); d[i] = b ? !a.carre && coin ? 0 : a.corps : rouge ? 0 : ombre(a.cadran, 20); }
        float m = (n - 1) / 2f; int[][] g = {{minutes % 60 * 6, rouge ? 0xFF0000 : 0x9650FF}, {minutes % 720 / 2, rouge ? 0xFF0000 : 0xE5483C}}; for (int i = 0; i < 2; i++) { float r = (i == 0 ? .72f : .45f) * m, w = g[i][0] * Mth.DEG_TO_RAD; for (float t = 0; t <= r; t += .25f) d[java.lang.Math.round(m - Mth.cos(w) * t) * n + java.lang.Math.round(m + Mth.sin(w) * t)] = g[i][1]; }
        int k = n / 8; for (int s = 0; s < 2; s++) for (int i = 0; i < k * k; i++) if (!dort || i / k == k - 1) d[(2 * k + i / k) * n + (s == 0 ? 2 * k : n - 3 * k) + i % k] = 0xFFFFFF; if (rouge) for (int i = 0; i < d.length; i++) if (d[i] != 0) d[i] = 0xFF2A22; return d;
    }
    private static void matrice(Peintre p, int n) { float e = n == 8 ? 7.75f : 7.5f, r = e * n / 2; p.boite(-r, -r, r, r, 0x0B0D14); int[] d = leds(n, allure, vu.minutes(), vu.humeur().contains("dort")); float z = p.z; for (int i = 0; i < d.length; i++) if (d[i] != 0) { p.z = z; p.rond((i % n - (n - 1) / 2f) * e, (i / n - (n - 1) / 2f) * e, 3.3f, 3.3f, d[i]); } }
    /** Sur un panneau de LED ou un écran : des points de la taille des siens, sur fond noir. */
    private static void dalle(Peintre p, nexus.Affiche.Dalle f) { float l = f.zone()[2] - f.zone()[0], h = f.zone()[3] - f.zone()[1], e = java.lang.Math.min(l, h) / 32; p.boite(-l / 2, -h / 2, l / 2, h / 2, 0x0B0D14); int[] d = leds(32, allure, vu.minutes(), vu.humeur().contains("dort")); float z = p.z; for (int i = 0; i < d.length; i++) if (d[i] != 0) { p.z = z; float x = (i % 32 - 16) * e, y = (i / 32 - 16) * e; p.boite(x, y, x + e, y + e, d[i]); } }
    /** Douze LED : l'heure, les minutes, et sa couleur autour. */
    private static void anneau(Peintre p) { int h = vu.minutes() / 60 % 12, m = vu.minutes() % 60 / 5; float z = p.z; for (int i = 0; i < 12; i++) { float a = i * Mth.PI / 6; p.z = z; p.rond(Mth.sin(a) * 35, -Mth.cos(a) * 35, 4, 4, i == h ? 0xFFFFFF : i == m ? 0x9650FF : allure.corps); } }

    // --- sur le téléphone ------------------------------------------------------------------------------------------------------------------------
    /** `t` : la hauteur de son corps, en points. */
    private static void plat(GuiGraphics g, float cx, float cy, float t) { g.pose().pushPose(); g.pose().translate(cx, cy, 300); float k = t / 42; g.pose().scale(k, k, 1); VertexConsumer v = g.bufferSource().getBuffer(RenderType.debugQuads()); entier(new Peintre(v, g.pose().last().pose(), .02f, 255)); g.flush(); g.bufferSource().endBatch(RenderType.debugQuads()); g.pose().popPose(); }
    /** Téléphone en main, rangé : tout petit, à côté des barres. */
    static void coin(GuiGraphics g, int px, int py) { if (la() && vu.ou() == 3) plat(g, px + 9, py - 9, 14); }
    static void ecran(GuiGraphics g, int ex, int ey, int el, int eh) { if (!la() || vu.ou() != 3) return; glisser(); plat(g, ex + 16 + (el - 32) * x / 1000, ey + 20 + (eh - 44) * y / 1000, 24); }
    private Tic() {}
}
