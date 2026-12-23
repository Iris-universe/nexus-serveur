package nexus.client;

import com.google.gson.JsonParser;
import com.mojang.blaze3d.vertex.*;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.network.chat.Component;
import nexus.*;
import org.joml.Matrix4f;
import org.lwjgl.glfw.GLFW;

/** Dessiner son circuit : poser les composants, tirer les pistes, et voir tout de suite ce qui se touche ou ce qui manque. Les dessins restent dans le dossier nexus-circuits du jeu. */
public final class Traceur {
    // --- les fichiers du joueur --------------------------------------------------------------------------------------------------------------
    static final List<Un> LISTE = new ArrayList<>();
    static final class Un { Path ou; String nom; long date; Trace trace; /** Pourquoi il ne se taille pas ; vide : il est prêt. */ String mot = ""; int points; void juger() { points = trace == null ? 0 : trace.importe != null ? trace.importe.getAsJsonArray("pastilles").size() : trace.pattes().size(); if (trace != null) mot = Objects.requireNonNullElse(trace.refus(), ""); } }
    private static Path dossier() { return Minecraft.getInstance().gameDirectory.toPath().resolve("nexus-circuits"); }
    private static boolean kicad(Path p) { return p.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(".kicad_pcb"); }
    private static boolean lisible(Path p) { return kicad(p) || p.getFileName().toString().endsWith(".json"); }
    private static void rater(String m, Object o, Exception e) { com.mojang.logging.LogUtils.getLogger().warn("{} : {}", m, o, e); }
    /** 64 au plus, les plus récents d'abord. */
    static void relire() {
        List<Un> l = new ArrayList<>(); if (Files.isDirectory(dossier())) try (var s = Files.list(dossier())) {
            for (Path p : s.filter(Traceur::lisible).toList()) { long t = Files.getLastModifiedTime(p).toMillis(); Un u = null; for (Un x : LISTE) if (p.equals(x.ou) && x.date == t) u = x; if (u == null) { u = new Un(); u.ou = p; u.date = t; } l.add(u); }
        } catch (IOException e) { rater("nexus-circuits illisible", dossier(), e); }
        l.sort(Comparator.comparingLong((Un u) -> u.date).reversed()); if (l.size() > 64) l = l.subList(0, 64); Set<String> pris = new HashSet<>();
        for (Un u : l) {
            if (u.trace == null && u.mot.isEmpty()) try { String n = u.ou.getFileName().toString(); n = Plan.propre(n.substring(0, n.lastIndexOf('.')).replace('_', ' '), 32); u.nom = n; if (kicad(u.ou)) u.trace = Kicad.lire(u.ou, n); else if (Files.size(u.ou) <= Trace.TEXTE_MAX) u.trace = Trace.lire(JsonParser.parseString(Files.readString(u.ou)).getAsJsonObject()); else throw new IOException("Fichier trop lourd"); u.nom = u.trace.nom; u.juger(); }
                catch (IOException | RuntimeException e) { u.trace = null; u.mot = e instanceof IOException && e.getMessage() != null ? e.getMessage() : "Fichier illisible"; }
            String b = u.nom; for (int i = 2; !pris.add(u.nom); i++) u.nom = Plan.propre(b, 28) + " " + i;
        }
        LISTE.clear(); LISTE.addAll(l);
    }
    static String deposer(List<Path> l) {
        String n = null; for (Path p : l) if (lisible(p) && Files.isRegularFile(p)) try { Files.createDirectories(dossier()); Path o = dossier().resolve(p.getFileName().toString()); if (!o.toAbsolutePath().equals(p.toAbsolutePath())) Files.copy(p, o, StandardCopyOption.REPLACE_EXISTING); Files.setLastModifiedTime(o, java.nio.file.attribute.FileTime.fromMillis(System.currentTimeMillis())); relire(); for (Un u : LISTE) if (u.ou.equals(o)) n = u.nom; } catch (IOException e) { rater("Copie ratée", p, e); } return n;
    }
    static void ouvrir() { try { Files.createDirectories(dossier()); net.minecraft.Util.getPlatform().openPath(dossier()); } catch (IOException e) { rater("nexus-circuits", dossier(), e); } }
    /** Un fichier neuf prend le nom du circuit, puis le garde. */
    private static Path neuf(String nom, String fin) { String n = nom.replaceAll("[^\\p{L}\\p{N} _-]", "").strip(); if (n.isEmpty()) n = "circuit"; Path p = dossier().resolve(n + fin); for (int i = 2; Files.exists(p); i++) p = dossier().resolve(n + " " + i + fin); return p; }
    private static void ecrire(Path p, String s) throws IOException { Files.createDirectories(dossier()); Path t = dossier().resolve("ecriture.tmp"); Files.writeString(t, s, StandardCharsets.UTF_8); Files.move(t, p, StandardCopyOption.REPLACE_EXISTING); }

    // --- dessiner, vu de dessus ---------------------------------------------------------------------------------------------------------------
    private static final int DESSUS = 0xE08A4A, DESSOUS = 0x5A93E6, OR = 0xE2B450, TROU = 0x0B0C10, ROUGE = 0xFF5A4E, CREUX = 0x0D1524;
    /** Où tombe la plaque sur l'écran. */
    private static final class Vue { VertexConsumer b; Matrix4f m; float x, y, t; float X(float v) { return x + v * t; } float Y(float v) { return y + v * t; }
        void quad(int c, float... p) { for (int i = 0; i < 8; i += 2) b.addVertex(m, p[i], p[i + 1], 0).setColor(c); }
        void rect(float x0, float z0, float x1, float z1, int c) { quad(c, X(x0), Y(z0), X(x0), Y(z1), X(x1), Y(z1), X(x1), Y(z0)); }
        void disque(float cx, float cz, float r, int c) { float a = r * .414f; rect(cx - r, cz - a, cx + r, cz + a, c); for (int s = -1; s <= 1; s += 2) quad(c, X(cx - r), Y(cz + s * a), X(cx - a), Y(cz + s * r), X(cx + a), Y(cz + s * r), X(cx + r), Y(cz + s * a)); }
        void trait(float x0, float z0, float x1, float z1, float l, int c) { float d = (float) Math.hypot(x1 - x0, z1 - z0); disque(x0, z0, l / 2, c); if (d < 1e-3) return; disque(x1, z1, l / 2, c); float u = -(z1 - z0) / d * l / 2, v = (x1 - x0) / d * l / 2; quad(c, X(x0 + u), Y(z0 + v), X(x0 - u), Y(z0 - v), X(x1 - u), Y(z1 - v), X(x1 + u), Y(z1 + v)); }
        /** Un composant, transparent quand on dessine : on voit ses pattes au travers. */
        void corps(Circuit.Compo c, int alpha, int teinte) {
            int[] mm = Catalogue.PIECES.get(c.id()).mm(); float[] k = Trace.corps(c); var v = new ArrayList<>(Catalogue.PIECES.get(c.id()).vue()); if (v.isEmpty()) v.add(new float[]{0, 0, 0, mm[0], mm[1], mm[2], 0x8F98B4, 0}); v.sort(Comparator.comparingDouble(q -> q[4]));
            for (float[] q : v) { float[] p = tourner(c.angle(), q[0] - mm[0] / 2f, q[2] - mm[2] / 2f), r = tourner(c.angle(), q[3] - mm[0] / 2f, q[5] - mm[2] / 2f); rect(c.x() + Math.min(p[0], r[0]), c.z() + Math.min(p[1], r[1]), c.x() + Math.max(p[0], r[0]), c.z() + Math.max(p[1], r[1]), alpha << 24 | (int) q[6]); }
            float e = 1 / t; int a = 0xFF000000 | teinte; rect(k[0], k[1], k[2], k[1] + e, a); rect(k[0], k[3] - e, k[2], k[3], a); rect(k[0], k[1], k[0] + e, k[3], a); rect(k[2] - e, k[1], k[2], k[3], a);
        }
    }
    private static float[] tourner(int a, float x, float z) { return switch (a) { case 90 -> new float[]{z, -x}; case 180 -> new float[]{-x, -z}; case 270 -> new float[]{-z, x}; default -> new float[]{x, z}; }; }
    /** Le circuit entier dans un carré de `cote` pixels autour de (x, y). */
    static void montrer(GuiGraphics g, Trace t, int x, int y, int cote) {
        g.flush(); PoseStack ps = g.pose(); ps.pushPose(); ps.translate(0, 0, 100); Vue v = new Vue(); v.b = g.bufferSource().getBuffer(RenderType.debugQuads()); v.m = ps.last().pose(); v.t = cote / (float) Math.max(t.mm[0], t.mm[1]); v.x = x - t.mm[0] * v.t / 2; v.y = y - t.mm[1] * v.t / 2;
        if (t.importe != null) { Circuit c = lu(t); for (float[] q : c.montee().planche()) v.rect(q[0] - c.montee().x, q[2] - c.montee().z, q[3] - c.montee().x, q[5] - c.montee().z, 0xFF000000 | (int) q[6]); for (var p : c.dessin(false, false)) if (p.face() == 0) { float[] q = p.c(); v.quad(0xFF000000 | p.couleur(), v.X(q[0]), v.Y(q[1]), v.X(q[2]), v.Y(q[3]), v.X(q[4]), v.Y(q[5]), v.X(q[6]), v.Y(q[7])); } for (var k : c.composants) if (!k.dos()) v.corps(k, 255, 0x1A1C26); }
        else { v.rect(0, 0, t.mm[0], t.mm[1], 0xFF000000 | Integer.parseInt(t.vernis.substring(1), 16)); for (int f = 1; f >= 0; f--) for (var p : t.pistes) if (p.face() == f) v.trait(p.x0(), p.z0(), p.x1(), p.z1(), p.l(), 0xFF000000 | (f == 0 ? 0xC9A06A : 0x4A6E8C)); for (var p : t.pattes()) pastille(v, p, OR, 255); for (var k : t.composants) v.corps(k, 235, 0x1A1C26); }
        ps.popPose(); g.flush();
    }
    private static final Map<Trace, Circuit> LUS = new WeakHashMap<>();
    private static Circuit lu(Trace t) { return LUS.computeIfAbsent(t, x -> Circuit.lire(x.pcb())); }
    private static void pastille(Vue v, Trace.Patte p, int c, int alpha) { if (p.rond()) v.disque(p.x(), p.z(), p.l() / 2, alpha << 24 | c); else v.rect(p.x() - p.l() / 2, p.z() - p.p() / 2, p.x() + p.l() / 2, p.z() + p.p() / 2, alpha << 24 | c); }

    // --- son écran ------------------------------------------------------------------------------------------------------------------------------
    static final class Ecran extends Ecrans.Base {
        private static final float PAS = 1.27f; private static final float[] LARGEURS = {.4f, .8f, 1.2f}; private static final String[] VERNIS = {"#1c5c46", "#23262e", "#1d3a7c", "#8c2430", "#d8dce4"}; private static final int G = 124;
        private final Impression.Ecran retour; private final Un un; private Trace d; private final Deque<Trace> avant = new ArrayDeque<>(); private Trace.Bilan bilan; private EditBox nom; private boolean change, cadre = true; private int age; private String mot = ""; private long motA;
        private float t = 5, px, pz, larg0 = .8f; private int face, vx, vy, vl, vh, defile;
        /** En main : un composant à poser. */ private Circuit.Compo main;
        /** Une piste en cours : d'où elle part. */ private float[] de; private boolean coude;
        /** Ce que la souris tient : 1 la vue, 2 un composant. */ private int geste, prisI; private float gx0, gz0; private boolean bouge; private List<int[]> suivent = List.of(); private double sx, sy;
        Ecran(Impression.Ecran r, Un u) { super("Dessiner un circuit", 0, 0); retour = r; un = u == null ? new Un() : u; d = u == null ? new Trace() : u.trace.copie(); }
        @Override protected void init() {
            larg = Math.min(width - 8, 660); haut = Math.min(height - 8, 372); super.init(); String n = nom == null ? d.nom : nom.getValue(); nom = new EditBox(font, gx + 8, gy + 8, G, 14, Component.empty()); nom.setMaxLength(32); nom.setValue(n); addRenderableWidget(nom); vx = gx + G + 16; vy = gy + 8; vl = larg - G - 24; vh = haut - 38; if (cadre) { cadre = false; cadrer(); }
        }
        private void cadrer() { t = Math.min(vl / (d.mm[0] + 8f), vh / (d.mm[1] + 8f)); px = d.mm[0] / 2f; pz = d.mm[1] / 2f; }
        private Trace.Bilan bilan() { if (bilan == null) bilan = d.bilan(); return bilan; }
        private void avant() { avant.push(d.copie()); if (avant.size() > 100) avant.removeLast(); touche(); }
        private void touche() { bilan = null; change = true; }
        private void annuler() { if (de != null) { de = null; return; } if (avant.isEmpty()) return; d = avant.pop(); touche(); }
        private void dire(String s) { mot = s; motA = System.currentTimeMillis(); }
        private void garder() {
            String n = Plan.propre(nom.getValue(), 32); if (!n.isBlank() && !n.equals(d.nom)) { d.nom = n; change = true; } if (!change || un.ou == null && d.composants.isEmpty() && d.pistes.isEmpty()) return;
            try { if (un.ou == null) un.ou = neuf(d.nom, ".json"); ecrire(un.ou, d.json().toString()); change = false; } catch (IOException e) { rater("Circuit pas gardé", un.ou, e); dire("Impossible de l'enregistrer"); }
        }
        @Override public void tick() { if (++age % 100 == 0) garder(); }
        @Override public void removed() { garder(); }
        @Override public void onClose() { garder(); relire(); String n = null; for (Un u : LISTE) if (u.ou.equals(un.ou)) n = u.nom; minecraft.setScreen(retour); if (n != null) retour.choisir(n); }

        // --- où est la souris ------------------------------------------------------------------------------------------------------------------
        private float X(double mx) { return (float) (mx - vx - vl / 2f) / t + px; }
        private float Z(double my) { return (float) (my - vy - vh / 2f) / t + pz; }
        private boolean dansVue(double x, double y) { return x >= vx && x < vx + vl && y >= vy && y < vy + vh; }
        private static float grille(float v) { return Math.round(v / PAS) * PAS; }
        private int patte(float x, float z) { var l = d.pattes(); int m = -1; double k = 1e9; for (int i = 0; i < l.size(); i++) { var p = l.get(i); double e = Math.hypot(p.x() - x, p.z() - z); if (Math.abs(p.x() - x) <= Math.max(.7f, p.l() / 2) && Math.abs(p.z() - z) <= Math.max(.7f, p.p() / 2) && (p.trou() > 0 || face == 0) && e < k) { k = e; m = i; } } return m; }
        private int via(float x, float z) { for (int i = d.vias.size() - 1; i >= 0; i--) if (Math.hypot(d.vias.get(i).x() - x, d.vias.get(i).z() - z) < Math.max(.7, d.vias.get(i).d() / 2)) return i; return -1; }
        private static float[] sur(Circuit.Piste p, float x, float z) { float a = p.x1() - p.x0(), b = p.z1() - p.z0(), n = a * a + b * b, k = n < 1e-9f ? 0 : Math.clamp(((x - p.x0()) * a + (z - p.z0()) * b) / n, 0, 1); return new float[]{p.x0() + k * a, p.z0() + k * b}; }
        private int piste(float x, float z, boolean toutes) { int m = -1; double k = 1e9; for (int i = 0; i < d.pistes.size(); i++) { var p = d.pistes.get(i); if (!toutes && p.face() != face) continue; float[] q = sur(p, x, z); double e = Math.hypot(q[0] - x, q[1] - z) - p.l() / 2 + (p.face() == face ? 0 : .3); if (e < Math.max(.3, 3 / t) && e < k) { k = e; m = i; } } return m; }
        private int compo(float x, float z) { for (int i = d.composants.size() - 1; i >= 0; i--) { float[] c = Trace.corps(d.composants.get(i)); if (x >= c[0] && x <= c[2] && z >= c[1] && z <= c[3]) return i; } return -1; }
        /** Le point aimanté : une patte, une via, une piste, sinon la grille. Le troisième dit si c'est du cuivre. */
        private float[] aimant(float x, float z) {
            int i = patte(x, z); if (i >= 0) { var p = d.pattes().get(i); return new float[]{p.x(), p.z(), 1}; } i = via(x, z); if (i >= 0) return new float[]{d.vias.get(i).x(), d.vias.get(i).z(), 1};
            i = piste(x, z, false); if (i >= 0) { var p = d.pistes.get(i); for (float[] b : new float[][]{{p.x0(), p.z0()}, {p.x1(), p.z1()}}) if (Math.hypot(b[0] - x, b[1] - z) < .8) return new float[]{b[0], b[1], 1}; float[] q = sur(p, grille(x), grille(z)); return new float[]{q[0], q[1], 1}; }
            return new float[]{Math.clamp(grille(x), 0, d.mm[0]), Math.clamp(grille(z), 0, d.mm[1]), 0};
        }
        /** Le milieu du composant pour que sa première patte tombe sur la grille. */
        private Circuit.Compo caler(String id, int angle, float x, float z) { var e = Trace.pattes(new Circuit.Compo(id, 0, 0, angle, false), 0).get(0); return new Circuit.Compo(id, rond(grille(x + e.x()) - e.x()), rond(grille(z + e.z()) - e.z()), angle, false); }
        private static float rond(float v) { return Math.round(v * 100) / 100f; }
        /** D'un point à l'autre, droit puis en biais, comme sur une vraie carte. */
        private List<float[]> chemin(float[] a, float[] b) {
            float x = b[0] - a[0], z = b[1] - a[1], k = Math.min(Math.abs(x), Math.abs(z)); List<float[]> l = new ArrayList<>(); l.add(new float[]{a[0], a[1]}); float bx = Math.signum(x) * k, bz = Math.signum(z) * k; float[] m = coude ? new float[]{a[0] + bx, a[1] + bz} : new float[]{b[0] - bx, b[1] - bz};
            if (Math.hypot(m[0] - a[0], m[1] - a[1]) > .05 && Math.hypot(m[0] - b[0], m[1] - b[1]) > .05) l.add(m); l.add(new float[]{b[0], b[1]}); return l;
        }

        // --- les gestes --------------------------------------------------------------------------------------------------------------------------
        private boolean place(int pistes) { if (d.pistes.size() + pistes > Trace.PISTES_MAX) { dire("Trop de pistes"); return false; } return true; }
        private void tirer(float[] b) { var l = chemin(de, b); for (int i = 1; i < l.size(); i++) d.pistes.add(new Circuit.Piste(rond(l.get(i - 1)[0]), rond(l.get(i - 1)[1]), rond(l.get(i)[0]), rond(l.get(i)[1]), larg0, face)); }
        @Override public boolean mouseClicked(double mx, double my, int b) {
            if (!dansVue(mx, my)) return super.mouseClicked(mx, my, b); setFocused(null); float x = X(mx), z = Z(my); sx = mx; sy = my; bouge = false;
            if (b == 1 || b == 2) { geste = 1; return true; } if (b != 0) return true;
            if (main != null) { if (d.composants.size() >= Trace.COMPOSANTS_MAX) { dire(Trace.COMPOSANTS_MAX + " composants au plus"); return true; } avant(); d.composants.add(caler(main.id(), main.angle(), x, z)); if (!hasShiftDown()) main = null; return true; }
            float[] a = aimant(x, z);
            if (de != null) { if (Math.hypot(a[0] - de[0], a[1] - de[1]) < .05) return true; if (!place(2)) return true; avant(); tirer(a); de = a[2] == 1 ? null : a; return true; }
            if (a[2] == 1) { de = a; return true; } int c = compo(x, z);
            if (c >= 0) { geste = 2; prisI = c; gx0 = x; gz0 = z; List<int[]> l = new ArrayList<>(); var pa = Trace.pattes(d.composants.get(c), c); for (int i = 0; i < d.pistes.size(); i++) for (int k = 0; k < 2; k++) { var p = d.pistes.get(i); for (var q : pa) if (Math.hypot((k == 0 ? p.x0() : p.x1()) - q.x(), (k == 0 ? p.z0() : p.z1()) - q.z()) < .05) { l.add(new int[]{i, k}); break; } } suivent = l; return true; }
            geste = 1; return true;
        }
        @Override public boolean mouseDragged(double mx, double my, int b, double dx, double dy) {
            if (geste == 0) return super.mouseDragged(mx, my, b, dx, dy); if (!bouge && Math.hypot(mx - sx, my - sy) < 3) return true;
            if (geste == 1) { bouge = true; px = Math.clamp(px - (float) dx / t, 0, d.mm[0]); pz = Math.clamp(pz - (float) dy / t, 0, d.mm[1]); return true; }
            var c = d.composants.get(prisI); var n = caler(c.id(), c.angle(), c.x() + X(mx) - gx0, c.z() + Z(my) - gz0); if (n.x() == c.x() && n.z() == c.z()) return true; if (!bouge) { avant(); bouge = true; } float ex = n.x() - c.x(), ez = n.z() - c.z(); gx0 += ex; gz0 += ez; d.composants.set(prisI, n); suivre((x, z) -> new float[]{x + ex, z + ez}); touche(); return true;
        }
        private interface Deplacer { float[] de(float x, float z); }
        private void suivre(Deplacer f) { for (int[] s : suivent) { var p = d.pistes.get(s[0]); float[] a = {p.x0(), p.z0()}, b = {p.x1(), p.z1()}; if (s[1] == 0) a = f.de(a[0], a[1]); else b = f.de(b[0], b[1]); d.pistes.set(s[0], new Circuit.Piste(rond(a[0]), rond(a[1]), rond(b[0]), rond(b[1]), p.l(), p.face())); } }
        @Override public boolean mouseReleased(double mx, double my, int b) { if (geste == 1 && !bouge && b == 1) { if (main != null) main = null; else if (de != null) de = null; else effacer(X(mx), Z(my)); } geste = 0; return super.mouseReleased(mx, my, b); }
        @Override public boolean mouseScrolled(double mx, double my, double dx, double dy) { if (!dansVue(mx, my)) { defile -= (int) Math.signum(dy); return true; } float x = X(mx), z = Z(my); t = Math.clamp(t * (dy > 0 ? 1.2f : 1 / 1.2f), 2, 40); px = Math.clamp(px + x - X(mx), 0, d.mm[0]); pz = Math.clamp(pz + z - Z(my), 0, d.mm[1]); return true; }
        private void effacer(float x, float z) {
            int v = via(x, z), p = piste(x, z, true), c = compo(x, z); if (patte(x, z) >= 0) p = -1; if (v < 0 && p < 0 && c < 0) return; avant(); if (v >= 0) { d.vias.remove(v); return; } if (p < 0) { d.composants.remove(c); return; } d.pistes.remove(p);
        }
        @Override public boolean keyPressed(int k, int s, int m) {
            if (nom.isFocused() && k != GLFW.GLFW_KEY_ESCAPE) { if (k == GLFW.GLFW_KEY_ENTER) { setFocused(null); return true; } return super.keyPressed(k, s, m); } double mx = minecraft.mouseHandler.xpos() * width / minecraft.getWindow().getScreenWidth(), my = minecraft.mouseHandler.ypos() * height / minecraft.getWindow().getScreenHeight(); float x = X(mx), z = Z(my); boolean la = dansVue(mx, my); String l = GLFW.glfwGetKeyName(k, s); if (l == null) l = "";
            if (k == GLFW.GLFW_KEY_ESCAPE && (main != null || de != null)) { main = null; de = null; return true; } if (l.equals("z") && hasControlDown()) { annuler(); return true; } if (hasControlDown()) return super.keyPressed(k, s, m);
            if (l.equals("f") && de == null) { face ^= 1; return true; } if (l.equals("v")) { percer(x, z); return true; } if ((k == GLFW.GLFW_KEY_DELETE || k == GLFW.GLFW_KEY_BACKSPACE) && la) { effacer(x, z); return true; }
            if (l.equals("r")) { if (main != null) main = new Circuit.Compo(main.id(), 0, 0, (main.angle() + 90) % 360, false); else if (de != null) coude = !coude; else if (la && compo(x, z) >= 0) { int i = compo(x, z); var c = d.composants.get(i); avant(); d.composants.set(i, caler(c.id(), (c.angle() + 90) % 360, c.x(), c.z())); } return true; } return super.keyPressed(k, s, m);
        }
        /** La piste passe de l'autre côté par un petit trou. */
        private void percer(float x, float z) {
            if (de == null) { dire("Commence une piste, puis V la fait passer de l'autre côté"); return; } float[] a = aimant(x, z); if (!place(2) || d.vias.size() >= Trace.VIAS_MAX) return; if (a[2] == 1) { dire("Pas sur du cuivre : à côté"); return; } avant(); if (Math.hypot(a[0] - de[0], a[1] - de[1]) >= .05) tirer(a); d.vias.add(new Circuit.Via(rond(a[0]), rond(a[1]), Math.max(1.2f, larg0), .6f)); de = a; face ^= 1;
        }
        private void tailler(int c, int n) { int v = Math.clamp(d.mm[c] + n, Trace.COTE_MIN, Trace.COTE_MAX); if (v == d.mm[c]) return; avant(); d.mm[c] = v; cadrer(); }
        private void exporter() { try { garder(); Path p = neuf(d.nom, ".kicad_pcb"); Path kicad = dossier().resolve("vers-kicad"); Files.createDirectories(kicad); p = kicad.resolve(p.getFileName()); ecrire(p, Kicad.ecrire(d)); dire("Écrit : nexus-circuits/vers-kicad/" + p.getFileName()); net.minecraft.Util.getPlatform().openPath(kicad); } catch (IOException | RuntimeException e) { rater("Export raté", d.nom, e); dire("Export raté"); } }

        // --- tout l'écran ------------------------------------------------------------------------------------------------------------------------
        @Override void dessin(GuiGraphics g, int mx, int my) {
            String bulle = null; int x = gx + 8, y = gy + 28, i = 0;
            for (String id : Trace.EMPREINTES.keySet()) { int a = x + i % 6 * 21, b = y + i / 6 * 21; boolean s = mx >= a && mx < a + 20 && my >= b && my < b + 20, la = main != null && main.id().equals(id); g.fill(a, b, a + 20, b + 20, s || la ? Ecrans.SURVOL : Ecrans.CARTE); if (la) g.renderOutline(a, b, 20, 20, Ecrans.VIF); g.renderItem(Ecrans.objet("nexus", id), a + 2, b + 2); if (s) bulle = Catalogue.PIECES.get(id).nom(); zones.add(new Zone(a, b, 20, 20, () -> { de = null; main = new Circuit.Compo(id, 0, 0, 0, false); })); i++; }
            y += (i + 5) / 6 * 21 + 6; t(g, "Piste", x, y + 4, Ecrans.GRIS); for (int k = 0; k < 3; k++) { float l = LARGEURS[k]; bouton(g, mx, my, x + 36 + k * 30, y, 28, 15, ("" + l).replace('.', ','), true, l == larg0, () -> larg0 = l); }
            y += 19; t(g, "Face", x, y + 4, Ecrans.GRIS); bouton(g, mx, my, x + 36, y, 88, 15, face == 0 ? "Dessus (F)" : "Dessous (F)", de == null, false, () -> face ^= 1); g.fill(x + 38, y + 3, x + 41, y + 12, 0xFF000000 | (face == 0 ? DESSUS : DESSOUS));
            y += 19; t(g, "Taille", x, y + 4, Ecrans.GRIS); for (int k = 0; k < 2; k++) { int c = k, a = x + 36 + k * 46, pas = hasShiftDown() ? 10 : 1; bouton(g, mx, my, a, y, 11, 15, "-", true, false, () -> tailler(c, -pas)); String v = "" + d.mm[k]; t(g, v, a + 21 - font.width(v) / 2, y + 4, Ecrans.CLAIR); bouton(g, mx, my, a + 31, y, 11, 15, "+", true, false, () -> tailler(c, pas)); }
            y += 19; t(g, "Vernis", x, y + 4, Ecrans.GRIS); for (int k = 0; k < VERNIS.length; k++) { String v = VERNIS[k]; int a = x + 36 + k * 18; g.fill(a, y, a + 15, y + 15, 0xFF000000 | Integer.parseInt(v.substring(1), 16)); g.renderOutline(a - 1, y - 1, 17, 17, v.equals(d.vernis) ? Ecrans.VIF : Ecrans.TRAIT); zones.add(new Zone(a, y, 15, 15, () -> { avant(); d.vernis = v; })); }
            y += 22; int bas = gy + haut - 24; var s = bilan().soucis(); if (s.isEmpty()) t(g, "✔ Tout est relié", x, y, Ecrans.VERT);
            List<Object[]> lignes = new ArrayList<>(); for (var q : s) for (var f : font.split(Component.literal(q.texte()), G)) lignes.add(new Object[]{f, q.bloque() ? Antennes.ROUGE : 0xFFEBC23C}); int rangs = (bas - y) / 10; defile = Math.clamp(defile, 0, Math.max(0, lignes.size() - rangs)); for (int k = 0; k < rangs && k + defile < lignes.size(); k++) g.drawString(font, (net.minecraft.util.FormattedCharSequence) lignes.get(k + defile)[0], x, y + k * 10, (int) lignes.get(k + defile)[1], false);
            String b = plaque(g, mx, my); if (b != null) bulle = b;
            bouton(g, mx, my, gx + larg - 8 - 66, bas + 1, 66, 16, "Terminé", true, true, this::onClose); bouton(g, mx, my, gx + larg - 8 - 66 - 58, bas + 1, 54, 16, "Annuler", !avant.isEmpty() || de != null, false, this::annuler); bouton(g, mx, my, gx + larg - 8 - 66 - 58 - 72, bas + 1, 68, 16, "Vers KiCad", bilan().refus() == null, false, this::exporter);
            String aide = !mot.isEmpty() && System.currentTimeMillis() - motA < 5000 ? mot : main != null ? "Clic : poser · R : tourner" : de != null ? "Clic : avancer · V : autre face · R : coude" : "Clic : piste · clic droit : effacer · R : tourner"; t(g, court(aide, larg - G - 220), vx, bas + 5, Ecrans.GRIS);
            if (bulle != null) g.renderTooltip(font, Component.literal(bulle), mx, my);
        }
        /** La plaque et tout ce qu'elle porte. Rend ce qu'il faut écrire sous la souris. */
        private String plaque(GuiGraphics g, int mx, int my) {
            var l = d.pattes(); var k = bilan(); boolean la = dansVue(mx, my); float sx = X(mx), sz = Z(my); String bulle = null;
            g.fill(vx, vy, vx + vl, vy + vh, 0xFF000000 | CREUX); g.enableScissor(vx, vy, vx + vl, vy + vh); g.flush(); PoseStack ps = g.pose(); ps.pushPose(); ps.translate(0, 0, 20); Vue v = new Vue(); v.b = g.bufferSource().getBuffer(RenderType.debugQuads()); v.m = ps.last().pose(); v.t = t; v.x = vx + vl / 2f - px * t; v.y = vy + vh / 2f - pz * t;
            int fond = Integer.parseInt(d.vernis.substring(1), 16); v.rect(0, 0, d.mm[0], d.mm[1], 0xFF000000 | fond); int grille = (fond >> 8 & 255) > 160 ? 0x30000000 : 0x28FFFFFF; if (t > 3) { float e = Math.min(1, 6 / t) * .12f + .5f / t; for (float a = PAS; a < d.mm[0]; a += PAS) for (float c = PAS; c < d.mm[1]; c += PAS) v.rect(a - e / 2, c - e / 2, a + e / 2, c + e / 2, grille); }
            boolean clignote = System.currentTimeMillis() / 300 % 2 == 0; int rouge = clignote ? ROUGE : 0xC03028;
            for (int i = 0; i < d.composants.size(); i++) v.corps(d.composants.get(i), 70, k.composants().contains(i) ? ROUGE : 0x8F98B4);
            for (int o = 1; o >= 0; o--) { int f = o == 1 ? face ^ 1 : face; for (int i = 0; i < d.pistes.size(); i++) { var p = d.pistes.get(i); if (p.face() == f) v.trait(p.x0(), p.z0(), p.x1(), p.z1(), p.l(), (o == 1 ? 0x90000000 : 0xFF000000) | (k.pistes().contains(i) ? rouge : f == 0 ? DESSUS : DESSOUS)); } }
            for (int i = 0; i < l.size(); i++) { var p = l.get(i); boolean r = k.pattes().contains(i); if (r) { float e = 2 / t; v.rect(p.x() - p.l() / 2 - e, p.z() - p.p() / 2 - e, p.x() + p.l() / 2 + e, p.z() + p.p() / 2 + e, 0xFF000000 | rouge); } pastille(v, p, OR, p.trou() == 0 && face == 1 ? 120 : 255); if (p.trou() > 0 && t < 5) v.disque(p.x(), p.z(), p.trou() / 2, 0xFF000000 | TROU); }
            for (int i = 0; i < d.vias.size(); i++) { var p = d.vias.get(i); v.disque(p.x(), p.z(), p.d() / 2, 0xFF000000 | (k.vias().contains(i) ? rouge : 0xC9D2EA)); v.disque(p.x(), p.z(), p.trou() / 2, 0xFF000000 | TROU); }
            for (float[] q : k.liens()) { float n = (float) Math.hypot(q[2] - q[0], q[3] - q[1]), e = 1.4f / t; int c = Math.max(1, Math.round(n / (7 / t))); for (int i = 0; i < c; i++) { float a = i / (float) c, b = (i + .5f) / c; v.trait(q[0] + (q[2] - q[0]) * a, q[1] + (q[3] - q[1]) * a, q[0] + (q[2] - q[0]) * b, q[1] + (q[3] - q[1]) * b, e, 0xFFF2F4F8); } }
            float[] a = aimant(sx, sz); if (main != null && la) { var c = caler(main.id(), main.angle(), sx, sz); v.corps(c, 190, Ecrans.VIF & 0xFFFFFF); for (var p : Trace.pattes(c, 0)) pastille(v, p, OR, 220); }
            else if (de != null && la) { var c = chemin(de, a); for (int i = 1; i < c.size(); i++) v.trait(c.get(i - 1)[0], c.get(i - 1)[1], c.get(i)[0], c.get(i)[1], larg0, 0xC0000000 | (face == 0 ? DESSUS : DESSOUS)); v.disque(a[0], a[1], larg0 / 2 + 1.5f / t, a[2] == 1 ? 0xFF6BE58A : 0xFFFFFFFF); }
            else if (la && a[2] == 1 && geste == 0) v.disque(a[0], a[1], .45f, 0xFFFFFFFF);
            g.flush(); if (t >= 5) for (var p : l) if (p.trou() > 0 || t >= 9) { String n = p.nom(); float e = Math.min(.5f, p.l() * t * .92f / font.width(n)); ps.pushPose(); ps.translate(v.X(p.x()), v.Y(p.z()), 1); ps.scale(e, e, 1); g.drawString(font, n, -font.width(n) / 2, -4, 0xFF1A1020, false); ps.popPose(); }
            g.flush(); ps.popPose(); g.disableScissor(); g.renderOutline(vx, vy, vl, vh, Ecrans.TRAIT); if (!la || main != null) return null;
            int i = patte(sx, sz); if (i >= 0) { var p = l.get(i); bulle = Catalogue.PIECES.get(d.composants.get(p.compo()).id()).nom() + " · " + p.nom(); } else if (de == null && a[2] == 0 && compo(sx, sz) >= 0) bulle = Catalogue.PIECES.get(d.composants.get(compo(sx, sz)).id()).nom(); return bulle;
        }
    }
    private Traceur() {}
}
