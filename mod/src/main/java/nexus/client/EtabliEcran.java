package nexus.client;

import com.google.gson.*;
import com.mojang.blaze3d.vertex.*;
import java.nio.file.*;
import java.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.core.*;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.network.PacketDistributor;
import nexus.*;
import org.joml.*;
import org.lwjgl.glfw.GLFW;

/** L'établi : la forme, les composants, le comportement, puis fabriquer. Tout se dessine ici ; le serveur relit tout. */
public final class EtabliEcran extends Ecrans.Base {
    private static final int ROUGE = 0xFFFF6B5E, BLEU = 0xFF6FA8FF, SOMBRE = 0xFF5A6480, FOND = 0xFF090C16, G = 116;
    private static final String[] ONGLETS = {"Forme", "Composants", "Comportement", "Fabriquer"}, OUTILS = {"Creuser", "Percer", "Ajouter", "Peindre"}, FORMES = {"Boîte", "Pleine", "Boule", "Cylindre"};
    private final BlockPos ou; private final Pose pose; private Plan p; private String base, envoye, essaye = "", ici = ""; private boolean essai, attend; private String mot = ""; private long motA;
    private int onglet, outil, taille = 2, encre = 3, coupe, choisi = -1, defile, n = 1; private EditBox nom; private List<Connecteur> clips = List.of(); private List<Plan.Souci> soucis; private final Deque<Plan> avant = new ArrayDeque<>();
    private final Quaternionf q = new Quaternionf().rotationXYZ(.45f, -.6f + (float) java.lang.Math.PI, 0); private float zoom = 1; private double resteX, resteY; private int geste;   // geste : 1 tourner, 2 peindre, 3 bouger un composant, 4 bouger un bloc, 5 relier
    private int bloc = -1, bx, by; private int vx, vy, vl, vh; private int[] vise;

    public static void vu(Reseau.EtabliVu v) { Minecraft mc = Minecraft.getInstance(); if (mc.screen instanceof EtabliEcran e && e.ou.equals(v.pos()) && e.pose.equals(v.pose())) e.recevoir(v); else if (v.ouvre()) mc.setScreen(new EtabliEcran(v)); }
    private EtabliEcran(Reseau.EtabliVu v) { super("Établi", 0, 0); ou = v.pos(); pose = v.pose(); essai = v.essai(); charger(Plan.deballer(v.plan())); if (essai) essaye = p.empreinteContenu(); }
    private void charger(Plan x) { p = x == null ? Plan.neuf(48) : x.copie(); base = x == null ? "" : p.empreinteContenu(); envoye = p.empreinteContenu() + p.nom; choisi = -1; soucis = null; if (nom != null) nom.setValue(p.nom); }
    private void recevoir(Reseau.EtabliVu v) {
        essai = v.essai(); mot = v.mot(); motA = System.currentTimeMillis(); Plan x = Plan.deballer(v.plan()); if (x != null && x.empreinteContenu().equals(p.empreinteContenu())) { p.auteurs.clear(); p.auteurs.addAll(x.auteurs); p.version = x.version; base = x.empreinteContenu(); }
        if (attend && essai && mot.isEmpty()) { attend = false; envoye = p.empreinteContenu() + p.nom; onClose(); } attend = false;   // l'essai est là : on regarde
    }
    private void envoyer(int quoi, int k) { p.nom = nom.getValue(); PacketDistributor.sendToServer(new Reseau.EtabliGeste(ou, pose, quoi, k, quoi == 2 ? new byte[0] : p.emballer(), base)); envoye = p.empreinteContenu() + p.nom; }
    @Override public void removed() { if (nom != null) p.nom = nom.getValue(); if (!(p.empreinteContenu() + p.nom).equals(envoye)) envoyer(0, 0); }
    @Override protected void init() {
        larg = java.lang.Math.min(width - 8, 640); haut = java.lang.Math.min(height - 8, 356); super.init(); String t = nom == null ? p.nom : nom.getValue();
        nom = new EditBox(font, gx + 8, gy + 38, G + 40, 14, Component.empty()); nom.setMaxLength(32); nom.setValue(t); nom.visible = onglet == 3; addRenderableWidget(nom);
    }
    private void avant() { p.nom = nom.getValue(); avant.push(p.copie()); if (avant.size() > 60) avant.removeLast(); soucis = null; mot = ""; }
    private void annuler() { if (avant.isEmpty()) return; p = avant.pop(); choisi = -1; bloc = -1; soucis = null; }
    private List<Plan.Souci> soucis() { if (soucis == null) { soucis = p.soucis(); clips = p.connecteurs(); ici = p.empreinteContenu(); } return soucis; }

    // --- tout l'écran ------------------------------------------------------------------------------------------------------------------
    @Override void dessin(GuiGraphics g, int mx, int my) {
        for (int i = 0; i < 4; i++) { int k = i, l = (larg - 16) / 4; boolean la = i == onglet; g.fill(gx + 8 + i * l, gy + 6, gx + 6 + (i + 1) * l, gy + 21, la ? Ecrans.SURVOL : Ecrans.CARTE); if (la) g.fill(gx + 8 + i * l, gy + 20, gx + 6 + (i + 1) * l, gy + 21, Ecrans.VIF); String t = i + 1 + "  " + ONGLETS[i]; t(g, t, gx + 7 + i * l + (l - font.width(t)) / 2, gy + 10, la ? Ecrans.CLAIR : Ecrans.GRIS); zones.add(new Zone(gx + 8 + i * l, gy + 6, l - 2, 15, () -> { onglet = k; defile = 0; bloc = -1; nom.visible = k == 3; setFocused(null); })); }
        int bas = gy + haut - 22; vise = null;
        switch (onglet) { case 0 -> forme(g, mx, my, bas); case 1 -> composants(g, mx, my, bas); case 2 -> comportement(g, mx, my, bas); default -> fabriquer(g, mx, my, bas); }
        // en bas : ce qui ne va pas, et essayer
        g.fill(gx + 8, bas, gx + larg - 8, bas + 1, Ecrans.TRAIT); int lb = 84; boolean faux = soucis().stream().anyMatch(Plan.Souci::bloque);
        boolean meme = essai && ici.equals(essaye);   // changé depuis : « Essayer » remplace le prototype
        bouton(g, mx, my, gx + larg - 8 - lb, bas + 4, lb, 15, meme ? "Ranger l'essai" : "Essayer", meme || !faux, !meme, () -> { attend = !meme; if (!meme) essaye = p.empreinteContenu(); envoyer(meme ? 2 : 1, 0); });
        bouton(g, mx, my, gx + larg - 12 - lb - 50, bas + 4, 50, 15, "Annuler", !avant.isEmpty(), false, this::annuler);
        String t; int c; if (!mot.isEmpty() && System.currentTimeMillis() - motA < 5000) { t = mot; c = Ecrans.VIF; } else { var s = soucis().stream().filter(Plan.Souci::bloque).findFirst().or(() -> soucis().stream().findFirst()).orElse(null); long k = soucis().stream().filter(Plan.Souci::bloque).count(); t = s == null ? "Tout tient" : s.texte() + (k > 1 ? "  (+" + (k - 1) + ")" : ""); c = s == null ? Ecrans.VERT : s.bloque() ? ROUGE : 0xFFEBC23C; }
        t(g, court(t, larg - lb - 86), gx + 10, bas + 8, c);
    }
    private void titre(GuiGraphics g, String s, int x, int y) { t(g, s, x, y, SOMBRE); }

    // --- la vue en volume ----------------------------------------------------------------------------------------------------------------
    /** coque : 0 pleine, 1 transparente. */
    private void volume(GuiGraphics g, int x, int y, int l, int h, boolean verre) {
        vx = x; vy = y; vl = l; vh = h; g.fill(x, y, x + l, y + h, FOND); g.renderOutline(x, y, l, h, Ecrans.TRAIT); g.enableScissor(x + 1, y + 1, x + l - 1, y + h - 1); g.flush();
        PoseStack ps = g.pose(); ps.pushPose(); float t = echelle(); ps.translate(x + l / 2f, y + h / 2f, 220); ps.scale(t, -t, java.lang.Math.min(t, 100)); ps.mulPose(q); Matrix4f m = ps.last().pose(); float[] o = new float[6];
        for (Direction d : Direction.values()) { var v = q.transform(new Vector3f(d.getStepX(), d.getStepY(), d.getStepZ())); o[d.ordinal()] = Mth.clamp(.66f + .22f * v.y + .16f * v.z, .3f, 1.05f); }
        var buf = g.bufferSource(); VertexConsumer b = buf.getBuffer(RenderType.debugQuads());
        for (int i = 0; i < p.composants.size(); i++) { var c = p.composants.get(i); int k = i; boolean mal = soucis().stream().anyMatch(s -> s.bloque() && s.composant() == k); for (float[] e : c.boites()) boite(b, m, e, mal ? meler((int) e[6], 0xFF2A20, .65f) : i == choisi && onglet == 1 ? meler((int) e[6], 0xFFFFFF, .3f) : (int) e[6], 255, o); }
        g.flush(); b = buf.getBuffer(RenderType.debugQuads()); coque(b, m, o, verre ? 46 : 255); soucis(); for (var c : clips) if (coupe == 0 || onglet != 0 || c.vers() == Direction.DOWN) motif(b, m, c, verre ? 90 : 255, o[c.vers().ordinal()]); g.flush(); ps.popPose(); g.disableScissor();
    }
    /** Un connecteur : sa couronne, ses clés, ses trois anneaux. */
    private void motif(VertexConsumer b, Matrix4f m, Connecteur c, int a, float o) {
        if (c.plaque()) { carre(b, m, c, 14, .2f, 0x5C647E, a, o); secteur(b, m, c, 0, 6.5f, 0, 180, 12, .3f, 0x3A2A1C, a, o); for (double[] r : Connecteur.CERCLES) secteur(b, m, c, (float) r[0], (float) r[1], 0, 180, 12, .5f, 0xD6AC54, a, o); for (int k = 0; k < 8; k++) { double[] t = Connecteur.trou(k); rond(b, m, c, t, k < 4 ? 2.5f : 1.9f, .4f, k < 4 ? 0xD4DAE6 : 0x7C8292, a, o); } }
        if (c.taille() == Connecteur.GRAND) for (int k = 0; k < 8; k++) secteur(b, m, c, Connecteur.R0, Connecteur.R1, 22.5 + 45 * k, 19.5, 3, k % 2 == 0 ? Connecteur.DENT : .25f, k % 2 == 0 ? 0x96A0BC : 0x3A4054, a, o);
        if (c.plaque()) return; for (int k = 0; k < 4; k++) { secteur(b, m, c, 7.4f, 9, 32 + 90 * k, 11, 1, 1, 0x96A0BC, a, o); secteur(b, m, c, 7.4f, 9, 58 + 90 * k, 11, 1, .25f, 0x3A4054, a, o); }
        secteur(b, m, c, 0, 6.5f, 0, 180, 12, .3f, 0x1A4A34, a, o); for (float r : new float[]{2.15f, 3.45f, 4.75f}) secteur(b, m, c, r, r + 1.1f, 0, 180, 12, .5f, 0xD6AC54, a, o);
    }
    private void point(VertexConsumer b, Matrix4f m, Connecteur c, double u, double v, float h, int t, int a, float o) { int[] x = Connecteur.axes(c.vers()); float[] z = {c.x(), c.y(), c.z()}; z[x[0]] += (float) u; z[x[1]] += (float) v; z[c.vers().getAxis().ordinal()] += c.vers().getAxisDirection().getStep() * h; b.addVertex(m, z[0] / p.mm - .5f, z[1] / p.mm - .5f, z[2] / p.mm - .5f).setColor(java.lang.Math.min(255, (int) ((t >> 16 & 255) * o)), java.lang.Math.min(255, (int) ((t >> 8 & 255) * o)), java.lang.Math.min(255, (int) ((t & 255) * o)), a); }
    private void carre(VertexConsumer b, Matrix4f m, Connecteur c, float d, float h, int t, int a, float o) { point(b, m, c, -d, -d, h, t, a, o); point(b, m, c, d, -d, h, t, a, o); point(b, m, c, d, d, h, t, a, o); point(b, m, c, -d, d, h, t, a, o); }
    private void rond(VertexConsumer b, Matrix4f m, Connecteur c, double[] p, float r, float h, int t, int a, float o) { for (int i = 0; i < 4; i++) { double k = i * java.lang.Math.PI / 4; for (int e = 0; e < 4; e++) { double z = k + (e == 1 ? 0 : e == 2 ? java.lang.Math.PI / 4 : 0), s = e == 0 ? 0 : e == 3 ? k + java.lang.Math.PI / 4 : z; point(b, m, c, p[0] + (e == 0 ? 0 : r * java.lang.Math.cos(s)), p[1] + (e == 0 ? 0 : r * java.lang.Math.sin(s)), h, t, a, o); } } }
    private void secteur(VertexConsumer b, Matrix4f m, Connecteur c, float r0, float r1, double milieu, double demi, int n, float h, int teinte, int a, float o) {
        int[] x = Connecteur.axes(c.vers()); int k = c.vers().getAxis().ordinal(), s = c.vers().getAxisDirection().getStep(); int r = java.lang.Math.min(255, (int) ((teinte >> 16 & 255) * o)), v = java.lang.Math.min(255, (int) ((teinte >> 8 & 255) * o)), l = java.lang.Math.min(255, (int) ((teinte & 255) * o));
        for (int i = 0; i < n; i++) for (int e = 0; e < 4; e++) { double t = java.lang.Math.toRadians(milieu - demi + 2 * demi * (i + (e == 2 || e == 3 ? 1 : 0)) / n); float q = e == 1 || e == 2 ? r1 : r0; float[] z = {c.x(), c.y(), c.z()}; z[x[0]] += q * (float) java.lang.Math.cos(t); z[x[1]] += q * (float) java.lang.Math.sin(t); z[k] += s * h; b.addVertex(m, z[0] / p.mm - .5f, z[1] / p.mm - .5f, z[2] / p.mm - .5f).setColor(r, v, l, a); }
    }
    private float echelle() { return java.lang.Math.min(vl, vh) * .56f * zoom; }
    private static int meler(int a, int b, float f) { int r = 0; for (int s = 0; s < 24; s += 8) r |= (int) Mth.lerp(f, a >> s & 255, b >> s & 255) << s; return r; }
    private void boite(VertexConsumer b, Matrix4f m, float[] e, int c, int a, float[] o) { for (Direction d : Direction.values()) face(b, m, d, e[0], e[1], e[2], e[3], e[4], e[5], c, a, o[d.ordinal()]); }
    private void face(VertexConsumer b, Matrix4f m, Direction d, float x0, float y0, float z0, float x1, float y1, float z1, int c, int a, float o) {
        float k = 1f / p.mm; int i = d.getAxis().ordinal(), u = (i + 1) % 3, w = (i + 2) % 3; boolean plus = d.getAxisDirection() == Direction.AxisDirection.POSITIVE; float[] lo = {x0 * k - .5f, y0 * k - .5f, z0 * k - .5f}, hi = {x1 * k - .5f, y1 * k - .5f, z1 * k - .5f};
        int r = java.lang.Math.min(255, (int) ((c >> 16 & 255) * o)), v = java.lang.Math.min(255, (int) ((c >> 8 & 255) * o)), bl = java.lang.Math.min(255, (int) ((c & 255) * o));
        for (int n = 0; n < 4; n++) { int h = plus ? n : 3 - n; float[] s = new float[3]; s[i] = plus ? hi[i] : lo[i]; s[u] = h == 1 || h == 2 ? hi[u] : lo[u]; s[w] = h >= 2 ? hi[w] : lo[w]; b.addVertex(m, s[0], s[1], s[2]).setColor(r, v, bl, a); }
    }
    /** Cette case est là, et pas dans la partie coupée. */
    private boolean la(int x, int y, int z) { return x >= 0 && y >= 0 && z >= 0 && x < 16 && y < 16 && z < 16 && !coupee(x, y, z) && p.forme[Plan.i(x, y, z)] != 0; }
    private boolean coupee(int x, int y, int z) { return coupe > 0 && onglet == 0 && y >= 16 - coupe; }
    private void coque(VertexConsumer b, Matrix4f m, float[] o, int a) {
        int v = p.v(); for (int y = 0; y < 16; y++) for (int z = 0; z < 16; z++) for (int x = 0; x < 16; x++) if (la(x, y, z)) { int c = p.couleurs[p.forme[Plan.i(x, y, z)] - 1]; if (vise != null && dansPinceau(x, y, z)) c = meler(c, 0xFFFFFF, .45f);
            for (Direction d : Direction.values()) if (!la(x + d.getStepX(), y + d.getStepY(), z + d.getStepZ())) face(b, m, d, x * v, y * v, z * v, (x + 1) * v, (y + 1) * v, (z + 1) * v, c, a, o[d.ordinal()] * ((x + y + z & 1) == 0 ? 1 : .955f)); }
    }
    private boolean dansPinceau(int x, int y, int z) { if (outil == 2) return false; int[] a = pinceau(vise[0], vise[1], vise[2]); return x >= a[0] && x < a[0] + a[3] && y >= a[1] && y < a[1] + a[4] && z >= a[2] && z < a[2] + a[5]; }
    /** Les cases du pinceau autour d'une case ; à plat contre la face visée pour peindre et percer. */
    private int[] pinceau(int x, int y, int z) { int k = (taille - 1) / 2; int[] a = {x - k, y - k, z - k, taille, taille, taille}; if (outil == 1 || outil == 3) { int i = Direction.from3DDataValue(vise[6]).getAxis().ordinal(); a[i] = new int[]{x, y, z}[i]; a[i + 3] = 1; } return a; }

    /** Le rayon sous la souris, en cases : départ et pas. */
    private Vector3f[] rayon(double mx, double my) { float t = echelle(); Quaternionf i = new Quaternionf(q).invert(); Vector3f o = i.transform(new Vector3f((float) (mx - vx - vl / 2f) / t, -(float) (my - vy - vh / 2f) / t, 2)), d = i.transform(new Vector3f(0, 0, -1)); return new Vector3f[]{o.add(.5f, .5f, .5f).mul(16), d.mul(.04f)}; }
    /** La case touchée, la case vide juste devant, et le côté : x y z x' y' z' côté ; null : rien. */
    private int[] viser(double mx, double my) {
        if (mx < vx || my < vy || mx >= vx + vl || my >= vy + vh) return null; var r = rayon(mx, my); Vector3f o = r[0], d = r[1]; int X = Mth.floor(o.x), Y = Mth.floor(o.y), Z = Mth.floor(o.z);
        for (int i = 0; i < 1700; i++) { o.add(d); int x = Mth.floor(o.x), y = Mth.floor(o.y), z = Mth.floor(o.z); if (x == X && y == Y && z == Z) continue; if (la(x, y, z)) {
            Direction c = Direction.getNearest(X - x, Y - y, Z - z); return new int[]{x, y, z, x + c.getStepX(), y + c.getStepY(), z + c.getStepZ(), c.get3DDataValue()}; } X = x; Y = y; Z = z; }
        return null;
    }
    private int viserComposant(double mx, double my) {
        var r = rayon(mx, my); Vector3f o = r[0].mul(p.v()), d = r[1].mul(p.v()); for (int i = 0; i < 1700; i++) { o.add(d); for (int k = 0; k < p.composants.size(); k++) { var c = p.composants.get(k); if (o.x >= c.min(0) && o.x < c.max(0) && o.y >= c.min(1) && o.y < c.max(1) && o.z >= c.min(2) && o.z < c.max(2)) return k; } } return -1;
    }

    // --- 1 la forme ------------------------------------------------------------------------------------------------------------------------
    private void forme(GuiGraphics g, int mx, int my, int bas) {
        int x = gx + 8, y = gy + 27; titre(g, "Taille, en mm", x, y); y += 11; for (int i = 0; i < 6; i++) { int t = Plan.TAILLES.get(i); bouton(g, mx, my, x + i % 3 * 37, y + i / 3 * 16, 35, 14, "" + t, true, p.mm == t, () -> tailler(t)); } y += 37;
        titre(g, "Partir de", x, y); y += 11; for (int i = 0; i < 4; i++) { int k = i; bouton(g, mx, my, x + i % 2 * 56, y + i / 2 * 16, 54, 14, court(FORMES[i], 52), true, false, () -> { avant(); p.remplir(k, encre); reposer(); }); } y += 37;
        titre(g, "Outil", x, y); y += 11; for (int i = 0; i < 4; i++) { int k = i; bouton(g, mx, my, x + i % 2 * 56, y + i / 2 * 16, 54, 14, OUTILS[i], true, outil == i, () -> outil = k); } y += 37;
        titre(g, "Pinceau : " + taille * p.v() + " mm", x, y); y += 11; for (int i = 0; i < 5; i++) { int t = new int[]{1, 2, 4, 6, 10}[i]; bouton(g, mx, my, x + i * 22, y, 20, 14, "" + t, true, taille == t, () -> taille = t); } y += 21;
        titre(g, "Couleur", x, y); y += 11; for (int i = 0; i < p.couleurs.length; i++) { int k = i + 1, a = x + i % 8 * 14, b = y + i / 8 * 14; g.fill(a, b, a + 12, b + 12, 0xFF000000 | p.couleurs[i]); if (encre == k) g.renderOutline(a - 1, b - 1, 14, 14, 0xFFFFFFFF); zones.add(new Zone(a, b, 12, 12, () -> encre = k)); } y += 33;
        if (y + 14 < bas) { titre(g, "Coupe", x, y + 3); bouton(g, mx, my, x + 40, y, 18, 14, "-", coupe > 0, false, () -> coupe--); t(g, "" + coupe, x + 68, y + 3, Ecrans.CLAIR); bouton(g, mx, my, x + 86, y, 18, 14, "+", coupe < 15, false, () -> coupe++); }
        vx = gx + G + 14; vy = gy + 27; vl = larg - G - 22; vh = bas - gy - 33; if (geste != 1) vise = viser(mx, my); volume(g, vx, vy, vl, vh, false);
        t(g, "Clic : " + OUTILS[outil].toLowerCase(Locale.ROOT) + " · Clic droit : tourner · Molette : approcher · Maj + molette : couper", vx + 6, vy + vh - 12, SOMBRE);
    }
    private void tailler(int t) { if (t == p.mm) return; avant(); p.mm = t; reposer(); }
    /** La boîte a changé : chaque composant cherche sa nouvelle place ; ceux qui n'en ont plus restent au milieu, en rouge. */
    private void reposer() { var l = List.copyOf(p.composants); p.composants.clear(); for (var c : l) if (!p.ajouter(c.id())) auMilieu(c.id()); choisi = -1; soucis = null; }
    private void auMilieu(String id) { int[] m = Catalogue.PIECES.get(id).mm(); p.composants.add(new Plan.Compo(id, (p.mm - m[0]) / 2, (p.mm - m[1]) / 2, (p.mm - m[2]) / 2, Rot.de(Direction.NORTH))); }
    private void coup(boolean premier) {
        if (vise == null || !premier && outil != 3) return; if (premier) avant(); soucis = null; Direction d = Direction.from3DDataValue(vise[6]); int[] a = outil == 2 ? pinceau(vise[3], vise[4], vise[5]) : pinceau(vise[0], vise[1], vise[2]);
        if (outil == 1) { // percer : tout droit, jusqu'à ressortir de cette paroi
            int k = 0; int[] c = {vise[0], vise[1], vise[2]}; while (la(c[0] - d.getStepX() * k, c[1] - d.getStepY() * k, c[2] - d.getStepZ() * k)) { peindre(a, -d.getStepX() * k, -d.getStepY() * k, -d.getStepZ() * k, 0); k++; } return; }
        peindre(a, 0, 0, 0, outil == 0 ? 0 : encre);
    }
    private void peindre(int[] a, int dx, int dy, int dz, int c) {
        for (int y = a[1] + dy; y < a[1] + dy + a[4]; y++) for (int z = a[2] + dz; z < a[2] + dz + a[5]; z++) for (int x = a[0] + dx; x < a[0] + dx + a[3]; x++) { if (x < 0 || y < 0 || z < 0 || x > 15 || y > 15 || z > 15 || coupee(x, y, z)) continue; int k = Plan.i(x, y, z); if (outil == 3 ? p.forme[k] != 0 : true) p.forme[k] = (byte) c; }
    }

    // --- 2 les composants ----------------------------------------------------------------------------------------------------------------------
    private static final List<Catalogue.Piece> POSABLES = Catalogue.PIECES.values().stream().filter(c -> c.mm() != null).toList();
    private void composants(GuiGraphics g, int mx, int my, int bas) {
        int x = gx + 8, y = gy + 27, rangs = (bas - y - 14) / 22; titre(g, "Ajouter", x, y); defile = Mth.clamp(defile, 0, java.lang.Math.max(0, POSABLES.size() - rangs)); ItemStack bulle = null; String dit = "";
        for (int i = defile; i < POSABLES.size() && i < defile + rangs; i++) { var c = POSABLES.get(i); int b = y + 11 + (i - defile) * 22; boolean s = mx >= x && mx < x + G && my >= b && my < b + 20; g.fill(x, b, x + G, b + 20, s ? Ecrans.SURVOL : Ecrans.CARTE); g.renderOutline(x, b, G, 20, Ecrans.TRAIT); ItemStack o = Ecrans.objet("nexus", c.id()); g.renderItem(o, x + 2, b + 2); int k = Etabli.compter(minecraft.player, o.getItem());
            t(g, court(c.nom(), G - 24), x + 21, b + 2, Ecrans.CLAIR); t(g, c.mm()[0] + "×" + c.mm()[2] + "×" + c.mm()[1], x + 21, b + 11, SOMBRE); droite(g, "" + k, x + G - 3, b + 11, k > 0 ? Ecrans.VERT : SOMBRE);
            zones.add(new Zone(x, b, G, 20, () -> { if (p.composants.size() >= Plan.COMPOSANTS_MAX) return; avant(); if (!p.ajouter(c.id())) { auMilieu(c.id()); mot = "Pas de place pour " + c.nom() + " : agrandis ou creuse"; motA = System.currentTimeMillis(); } choisi = p.composants.size() - 1; soucis = null; })); }
        if (POSABLES.size() > rangs) { int h = rangs * 22 - 2, b = h * rangs / POSABLES.size(); g.fill(x + G + 1, y + 11 + (h - b) * defile / (POSABLES.size() - rangs), x + G + 3, y + 11 + (h - b) * defile / (POSABLES.size() - rangs) + b, Ecrans.VIF); }
        int d = gx + larg - 8 - G; volume(g, x + G + 6, y, larg - 2 * G - 28, bas - y - 6, true);
        titre(g, "Dedans · " + p.composants.size(), d, y); int r = 0, place = (bas - y - 110) / 12; for (int i = 0; i < p.composants.size() && r < place; i++, r++) { int k = i, b = y + 11 + r * 12; boolean mal = soucis().stream().anyMatch(s -> s.bloque() && s.composant() == k); if (i == choisi) g.fill(d - 2, b - 1, d + G, b + 10, Ecrans.SURVOL); t(g, court(p.composants.get(i).piece().nom(), G - 4), d, b, mal ? ROUGE : i == choisi ? Ecrans.VIF : Ecrans.CLAIR); zones.add(new Zone(d - 2, b - 1, G + 2, 11, () -> choisi = k)); }
        if (choisi >= p.composants.size()) choisi = -1; int b = bas - 88; if (choisi < 0) { t(g, "Clique un composant", d, b + 62, SOMBRE); t(g, "pour le déplacer", d, b + 72, SOMBRE); return; } var c = p.composants.get(choisi);
        g.fill(d - 2, b - 4, d + G, b - 3, Ecrans.TRAIT); t(g, court(c.piece().nom(), G - 4), d, b, Ecrans.VIF); t(g, c.dim(0) + "×" + c.dim(2) + "×" + c.dim(1) + " mm · " + c.piece().grammes() + " g", d, b + 11, Ecrans.GRIS);
        bouton(g, mx, my, d, b + 23, 56, 14, "Tourner", true, false, () -> tourner(hasShiftDown())); bouton(g, mx, my, d + 58, b + 23, 56, 14, "Basculer", true, false, () -> tourner(true)); bouton(g, mx, my, d, b + 39, 56, 14, "À fleur", true, false, () -> { avant(); p.affleurer(choisi); }); bouton(g, mx, my, d + 58, b + 39, 56, 14, "Retirer", true, false, this::retirer);
        t(g, "Glisser : déplacer", d, b + 58, SOMBRE); t(g, "Maj + molette : fond", d, b + 68, SOMBRE);
    }
    private void retirer() { if (choisi < 0) return; avant(); p.composants.remove(choisi); choisi = -1; }
    /** Un quart de tour autour de la verticale, ou basculé vers l'avant ; son milieu ne bouge pas. */
    private void tourner(boolean bascule) {
        if (choisi < 0) return; avant(); var c = p.composants.get(choisi); int r = Rot.proche((bascule ? new Quaternionf().rotationX((float) java.lang.Math.PI / 2) : new Quaternionf().rotationY((float) java.lang.Math.PI / 2)).mul(Rot.q(c.rot()))); var d = new Plan.Compo(c.id(), 0, 0, 0, r); int[] m = new int[3]; for (int a = 0; a < 3; a++) m[a] = java.lang.Math.floorDiv(c.min(a) + c.max(a) - d.dim(a), 2); p.composants.set(choisi, d.en(m));
    }
    /** L'axe de la boîte le plus proche de cette direction de l'écran, et son sens. */
    private int[] axe(float x, float y, float z, int sauf) { Vector3f v = new Quaternionf(q).invert().transform(new Vector3f(x, y, z)); int m = -1; for (int a = 0; a < 3; a++) if (a != sauf && (m < 0 || java.lang.Math.abs(v.get(a)) > java.lang.Math.abs(v.get(m)))) m = a; return new int[]{m, v.get(m) < 0 ? -1 : 1}; }
    private void pousser(int[] a, int de) { if (choisi < 0 || de == 0) return; var c = p.composants.get(choisi); int[] m = {c.x(), c.y(), c.z()}; m[a[0]] = Mth.clamp(m[a[0]] + a[1] * de, -c.dim(a[0]) / 2, p.mm - c.dim(a[0]) / 2); p.composants.set(choisi, c.en(m)); soucis = null; }

    // --- 3 le comportement ------------------------------------------------------------------------------------------------------------------------
    private static final int BL = 118, BH = 27;
    private static int teinte(Programme.Sorte s) { return s.partie() == 0 ? Ecrans.VIF : s.partie() == 1 ? BLEU : Ecrans.VERT; }
    private void comportement(GuiGraphics g, int mx, int my, int bas) {
        int x = gx + 8, y = gy + 27; String dit = "";
        for (int partie = 0; partie < 3; partie++) { titre(g, new String[]{"Quand…", "Entre les deux", "Il fait"}[partie], x, y); y += 10;
            for (var s : Programme.Sorte.values()) { if (s.partie() != partie) continue; String m = p.manque(s); boolean sur = mx >= x && mx < x + G + 18 && my >= y && my < y + 13; g.fill(x, y, x + G + 18, y + 13, sur && m == null ? Ecrans.SURVOL : Ecrans.CARTE); g.fill(x, y, x + 2, y + 13, m == null ? teinte(s) : 0xFF2A3350); t(g, court(s.nom, G + 10), x + 6, y + 3, m == null ? Ecrans.CLAIR : 0xFF4A5470); if (sur && m != null) dit = "Il faut " + m;
                if (m == null && p.blocs.size() < Plan.BLOCS_MAX) zones.add(new Zone(x, y, G + 18, 13, () -> poser(s))); y += 14; } y += 4; }
        vx = x + G + 24; vy = gy + 27; vl = larg - G - 40; vh = bas - vy - 6; g.fill(vx, vy, vx + vl, vy + vh, FOND); g.renderOutline(vx, vy, vl, vh, Ecrans.TRAIT); g.enableScissor(vx + 1, vy + 1, vx + vl - 1, vy + vh - 1);
        for (int i = vx + 12; i < vx + vl; i += 16) for (int j = vy + 12; j < vy + vh; j += 16) g.fill(i, j, i + 1, j + 1, 0xFF1B2236);
        for (var b : p.blocs) for (int k : b.vers()) { var c = p.blocs.get(k); lien(g, vx + b.x() + BL, vy + b.y() + BH / 2, vx + c.x(), vy + c.y() + BH / 2, teinte(b.sorte())); }
        if (geste == 5 && bloc >= 0) { var b = p.blocs.get(bloc); lien(g, vx + b.x() + BL, vy + b.y() + BH / 2, mx, my, Ecrans.CLAIR); }
        for (int i = 0; i < p.blocs.size(); i++) { var b = p.blocs.get(i); int a = vx + b.x(), c = vy + b.y(), k = i, t = teinte(b.sorte()); boolean mal = soucis().stream().anyMatch(s -> s.bloque() && s.bloc() == k), sur = i == surBloc(mx, my); g.fill(a, c, a + BL, c + BH, sur ? Ecrans.SURVOL : Ecrans.CARTE); g.renderOutline(a, c, BL, BH, mal ? ROUGE : sur ? t : Ecrans.TRAIT); g.fill(a, c, a + BL, c + 2, t);
            String v = b.sorte().valeur(b.p()); t(g, court(b.sorte().nom, BL - 10), a + 6, c + (v.isEmpty() ? 11 : 5), Ecrans.CLAIR); if (!v.isEmpty()) { t(g, v, a + 6, c + 16, t); t(g, "-", a + BL - 28, c + 16, Ecrans.GRIS); t(g, "+", a + BL - 15, c + 16, Ecrans.GRIS); }
            if (!b.sorte().quand) g.fill(a - 3, c + BH / 2 - 3, a + 3, c + BH / 2 + 3, Ecrans.GRIS); g.fill(a + BL - 3, c + BH / 2 - 3, a + BL + 3, c + BH / 2 + 3, t); }
        g.disableScissor(); if (p.blocs.isEmpty()) { String s = "Choisis un « Quand… » à gauche, puis ce qu'il fait"; t(g, s, vx + (vl - font.width(s)) / 2, vy + vh / 2, Ecrans.GRIS); }
        t(g, dit.isEmpty() ? "Tire la prise de droite vers un autre bloc pour relier · Molette : régler · Clic droit : enlever" : dit, vx + 6, vy + vh - 11, dit.isEmpty() ? SOMBRE : Ecrans.VIF);
    }
    private void lien(GuiGraphics g, int a, int b, int c, int d, int t) {
        if (c >= a + 6) { int m = (a + c) / 2; trait(g, a, b, m, b, t); trait(g, m, b, m, d, t); trait(g, m, d, c, d, t); return; }
        int m = java.lang.Math.max(b, d) + BH / 2 + 6; trait(g, a, b, a + 8, b, t); trait(g, a + 8, b, a + 8, m, t); trait(g, a + 8, m, c - 8, m, t); trait(g, c - 8, m, c - 8, d, t); trait(g, c - 8, d, c, d, t);
    }
    private static void trait(GuiGraphics g, int a, int b, int c, int d, int t) { g.fill(java.lang.Math.min(a, c), java.lang.Math.min(b, d), java.lang.Math.max(a, c) + 1, java.lang.Math.max(b, d) + 1, t); }
    private int surBloc(double mx, double my) { for (int i = p.blocs.size() - 1; i >= 0; i--) { var b = p.blocs.get(i); if (mx >= vx + b.x() - 4 && mx < vx + b.x() + BL + 5 && my >= vy + b.y() && my < vy + b.y() + BH) return i; } return -1; }
    /** À la suite du dernier bloc s'il peut le suivre, et déjà relié : le cas le plus courant ne demande aucun fil. */
    private void poser(Programme.Sorte s) {
        avant(); int k = p.blocs.size(), x = 10, y = 10; int d = k - 1; if (!s.quand && d >= 0) { var b = p.blocs.get(d); x = b.x() + BL + 24; y = b.y(); if (x + BL > vl) { x = 10; y = b.y() + BH + 14; } if (b.vers().size() < Plan.LIENS_MAX) { var l = new ArrayList<>(b.vers()); l.add(k); p.blocs.set(d, new Plan.Bloc(b.sorte(), b.p(), b.x(), b.y(), List.copyOf(l))); } }
        for (int e = 0; e < 40 && occupe(x, y); e++) { y += BH + 14; if (y + BH > vh - 14) { y = 10; x += 30; } } p.blocs.add(new Plan.Bloc(s, s.defaut, Mth.clamp(x, 6, java.lang.Math.max(6, vl - BL - 6)), Mth.clamp(y, 4, java.lang.Math.max(4, vh - BH - 14)), List.of()));
    }
    private boolean occupe(int x, int y) { for (var b : p.blocs) if (java.lang.Math.abs(b.x() - x) < BL + 8 && java.lang.Math.abs(b.y() - y) < BH + 4) return true; return false; }
    private void enlever(int i) { avant(); p.blocs.remove(i); for (int k = 0; k < p.blocs.size(); k++) { var b = p.blocs.get(k); p.blocs.set(k, new Plan.Bloc(b.sorte(), b.p(), b.x(), b.y(), b.vers().stream().filter(v -> v != i).map(v -> v > i ? v - 1 : v).toList())); } bloc = -1; }
    private void regler(int i, int sens) {
        var b = p.blocs.get(i); var s = b.sorte(); if (s.min == s.max) return; int v = b.p(), pas = !s.duree() ? hasShiftDown() ? 10 : 1 : v + (sens < 0 ? -1 : 0) < 20 ? 1 : v + (sens < 0 ? -1 : 0) < 100 ? 5 : v < 600 ? 10 : 600; if (s.duree() && hasShiftDown()) pas *= 5;
        v = Mth.clamp(v + sens * pas, s.min, s.max); if (s.duree() && v >= 20 && pas >= 5) v = java.lang.Math.round(v / (float) pas) * pas; p.blocs.set(i, new Plan.Bloc(s, Mth.clamp(v, s.min, s.max), b.x(), b.y(), b.vers())); soucis = null;
    }

    // --- 4 fabriquer ------------------------------------------------------------------------------------------------------------------------------
    private void fabriquer(GuiGraphics g, int mx, int my, int bas) {
        int x = gx + 8, y = gy + 27, l = G + 40; titre(g, "Nom", x, y); y += 30; t(g, court("Version " + p.version + (p.auteurs.isEmpty() ? "" : " · " + String.join(", puis ", p.auteurs)), l), x, y, Ecrans.GRIS); y += 11; t(g, "● seulement une idée", x, y, 0xFF9A8CFF); y += 15;
        var b = p.besoin(); boolean tout = true; titre(g, n > 1 ? "Pour " + n : "Il faut", x, y); y += 11; int reste = java.lang.Math.max(3, (bas - y - 62) / 11), k = 0;
        String forme = p.forme(); boolean faites = false; for (ItemStack s : minecraft.player.getInventory().items) faites |= s.getCount() >= n && Etabli.coqueDe(s).equals(forme);
        ItemStack elec = Etabli.brasee(minecraft.player, p, n); if (!elec.isEmpty()) { b = Etabli.reste(p, elec); if (k++ < reste) { t(g, court(n + " Électronique brasée", l - 14), x, y, Ecrans.CLAIR); droite(g, "✔", x + l, y, Ecrans.VERT); y += 11; } }
        for (var e : b.entrySet()) { if (e.getValue() < 1) continue; if (faites && e.getKey().equals("coque")) { if (k++ < reste) { t(g, court(n + " Coque sortie de l'imprimante", l - 14), x, y, Ecrans.CLAIR); droite(g, "✔", x + l, y, Ecrans.VERT); y += 11; } continue; } int a = Etabli.compter(minecraft.player, Ecrans.objet("nexus", e.getKey()).getItem()), f = e.getValue() * n; tout &= a >= f; if (k++ >= reste) continue; t(g, court(f + " " + Catalogue.PIECES.get(e.getKey()).nom(), l - 34), x, y, Ecrans.CLAIR); droite(g, a >= f ? "✔" : a + "/" + f, x + l, y, a >= f ? Ecrans.VERT : ROUGE); y += 11; }
        if (!clips.isEmpty() && k < reste) t(g, "● " + clips.size() + (clips.size() > 1 ? " connecteurs" : " connecteur") + ", à l'essai", x, y, 0xFFEBA03C); if (k > reste) t(g, "… " + (k - reste) + " autres", x, y, SOMBRE); boolean libre = minecraft.player.hasInfiniteMaterials(), faux = soucis().stream().anyMatch(Plan.Souci::bloque); int f = bas - 56;
        t(g, p.prix() + " cr · " + p.grammes() + " g · " + p.mA() + " mA" + (p.mAh() > 0 && p.mA() > 0 ? " · " + heures(p.mAh() / (double) p.mA()) : ""), x, f, Ecrans.GRIS);
        bouton(g, mx, my, x, f + 12, 16, 17, "-", n > 1, false, () -> n = java.lang.Math.max(1, n - (hasShiftDown() ? 8 : 1))); t(g, "" + n, x + 26 - font.width("" + n) / 2, f + 17, Ecrans.CLAIR); bouton(g, mx, my, x + 36, f + 12, 16, 17, "+", n < 64, false, () -> n = java.lang.Math.min(64, n + (hasShiftDown() ? 8 : 1)));
        bouton(g, mx, my, x + 56, f + 12, l - 56, 17, "Fabriquer", !faux && (libre || tout), true, () -> envoyer(4, n));
        bouton(g, mx, my, x, f + 32, l / 2 + 7, 17, "Garder le plan", !faux, false, () -> envoyer(3, 0)); bouton(g, mx, my, x + l / 2 + 9, f + 32, l / 2 - 9, 17, "Exporter", !faux, false, this::exporter);
        int d = gx + larg - 8 - G; titre(g, "Plans dans ton sac", d, gy + 27); int r = 0; for (ItemStack s : minecraft.player.getInventory().items) { byte[] z = Etabli.PlanItem.octets(s); if (z.length == 0 || r >= (bas - gy - 60) / 18) continue; Plan o = Plan.deballer(z); int c = gy + 38 + r++ * 18; boolean sur = mx >= d && mx < d + G && my >= c && my < c + 16; g.fill(d, c, d + G, c + 16, sur ? Ecrans.SURVOL : Ecrans.CARTE); t(g, court(o.nom, G - 8), d + 4, c + 4, Ecrans.CLAIR); zones.add(new Zone(d, c, G, 16, () -> { avant(); charger(o); envoye = ""; })); }
        if (r == 0) t(g, "aucun", d, gy + 38, SOMBRE); bouton(g, mx, my, d, bas - 20, G, 14, "Nouveau plan", true, false, () -> { avant(); charger(null); envoye = ""; });
        if (geste != 1) q.premul(new Quaternionf().rotationXYZ(.45f, 0, 0).rotateY(.006f).rotateX(-.45f)); volume(g, x + l + 8, gy + 27, larg - l - G - 32, bas - gy - 33, false);
    }
    private static String heures(double h) { return h >= 1 ? java.lang.Math.round(h) + " h sur batterie" : java.lang.Math.round(h * 60) + " min sur batterie"; }
    /** Pour le fabriquer en vrai, ou le proposer à un univers : trois fichiers à côté du jeu. */
    private void exporter() {
        p.nom = nom.getValue(); String f = java.text.Normalizer.normalize(p.nom, java.text.Normalizer.Form.NFD).toLowerCase(Locale.ROOT).replaceAll("\\p{M}", "").replaceAll("[^a-z0-9]+", "-").replaceAll("^-|-$", ""); if (f.isEmpty()) f = "bion"; Path d = minecraft.gameDirectory.toPath().resolve("nexus-plans").resolve(f);
        StringBuilder s = new StringBuilder(p.nom + "\n" + p.mm + " mm, version " + p.version + ", " + String.join(", puis ", p.auteurs) + "\n\nComposants\n"); for (var e : p.besoin().entrySet()) if (!e.getKey().equals("coque")) s.append("- ").append(e.getValue()).append(" x ").append(Catalogue.PIECES.get(e.getKey()).nom()).append("\n");
        s.append(String.format(Locale.FRENCH, "%nCoque : %.0f g de PLA plein (coque.stl, en mm)%nMasse : %d g · consommation au plus : %d mA%n%nComportement%n%s%n%nPlaces, en mm depuis le coin (largeur, hauteur, profondeur)%n", p.plastique(), p.grammes(), p.mA(), p.resume())); for (var c : p.composants) s.append("- ").append(c.piece().nom()).append(" : ").append(c.x()).append(", ").append(c.y()).append(", ").append(c.z()).append(" ; prend ").append(c.dim(0)).append(" x ").append(c.dim(1)).append(" x ").append(c.dim(2)).append("\n");
        s.append(p.connecteursTexte());
        s.append("\nCe que le jeu simplifie : ni fils, ni vis, ni fixations, ni jeu entre les pièces ; le courant n'est pas compté ; les cotes sont celles de modèles courants, à mesurer sur les tiens.\n");
        JsonObject o = new JsonObject(); o.add("plan", p.json()); Plan c = p.copie(); String ou = f; boolean plaques = c.connecteurs().stream().anyMatch(Connecteur::plaque); mot = "Je prépare les fichiers…"; motA = System.currentTimeMillis() + 60000;
        // tirer les formes prend quelques secondes : jamais sur le fil du jeu
        java.util.concurrent.CompletableFuture.supplyAsync(() -> { try { Files.createDirectories(d); Files.write(d.resolve("coque.stl"), c.stl()); if (plaques) Files.write(d.resolve("connecteur.stl"), Connecteur.corps().peau(.4, 4_000_000).stl()); Files.writeString(d.resolve("a-lire.txt"), s.toString()); Files.writeString(d.resolve(ou + ".json"), new GsonBuilder().setPrettyPrinting().create().toJson(o)); return "Dans nexus-plans/" + ou; } catch (java.io.IOException | RuntimeException e) { return "Export impossible : " + e.getMessage(); } }, net.minecraft.Util.backgroundExecutor())
            .thenAcceptAsync(m -> { mot = m; motA = System.currentTimeMillis(); if (m.startsWith("Dans")) net.minecraft.Util.getPlatform().openPath(d); }, minecraft);
    }

    // --- la souris et le clavier --------------------------------------------------------------------------------------------------------------------
    private boolean dansVue(double x, double y) { return x >= vx && y >= vy && x < vx + vl && y < vy + vh; }
    @Override public boolean mouseClicked(double x, double y, int b) {
        for (Zone z : zones) if (z.dans(x, y) && !dansVue(x, y)) return b == 0 && super.mouseClicked(x, y, b); if (nom.visible && nom.mouseClicked(x, y, b)) { setFocused(nom); return true; } setFocused(null); if (!dansVue(x, y)) return false;
        if (onglet == 2) { int i = surBloc(x, y); if (i < 0) return false; if (b == 1) { enlever(i); return true; } var c = p.blocs.get(i); double u = x - vx - c.x(), v = y - vy - c.y(); if (u > BL - 7 && v > 6 && v < 21) { bloc = i; geste = 5; return true; }
            if (v > 13 && c.sorte().min != c.sorte().max && u > BL - 34) { avant(); regler(i, u > BL - 21 ? 1 : -1); return true; } avant(); bloc = i; geste = 4; bx = (int) u; by = (int) v; return true; }
        if (b != 0 || onglet == 3) { geste = 1; return true; } if (onglet == 0) { vise = viser(x, y); if (vise == null) geste = 1; else { geste = 2; coup(true); } return true; }
        choisi = viserComposant(x, y); if (choisi < 0) geste = 1; else { avant(); geste = 3; resteX = resteY = 0; } return true;
    }
    @Override public boolean mouseDragged(double x, double y, int b, double dx, double dy) {
        switch (geste) {
            case 1 -> q.premul(new Quaternionf().rotationXYZ((float) dy * .012f, (float) dx * .012f, 0)).normalize(); case 2 -> { if (outil == 3) { vise = viser(x, y); coup(false); } }
            case 3 -> { int[] h = axe(1, 0, 0, -1), v = axe(0, 1, 0, h[0]); double k = p.mm / (double) echelle(); resteX += dx * k; resteY -= dy * k; int a = (int) resteX, c = (int) resteY; resteX -= a; resteY -= c; pousser(h, a); pousser(v, c); }
            case 4 -> { var c = p.blocs.get(bloc); p.blocs.set(bloc, new Plan.Bloc(c.sorte(), c.p(), Mth.clamp((int) x - vx - bx, 6, vl - BL - 6), Mth.clamp((int) y - vy - by, 4, vh - BH - 14), c.vers())); }
            case 5 -> {} default -> { return super.mouseDragged(x, y, b, dx, dy); } } return true;
    }
    @Override public boolean mouseReleased(double x, double y, int b) {
        if (geste == 5 && bloc >= 0) { int i = surBloc(x, y); var c = p.blocs.get(bloc); if (i >= 0 && i != bloc && !p.blocs.get(i).sorte().quand) { avant(); var l = new TreeSet<>(c.vers()); if (!l.remove(i)) l.add(i); if (l.size() <= Plan.LIENS_MAX) p.blocs.set(bloc, new Plan.Bloc(c.sorte(), c.p(), c.x(), c.y(), List.copyOf(l))); } } bloc = -1; geste = 0; return super.mouseReleased(x, y, b);
    }
    @Override public boolean mouseScrolled(double x, double y, double h, double v) {
        int s = (int) java.lang.Math.signum(v == 0 ? h : v); if (onglet == 1 && x < vx) { defile -= s; return true; } if (onglet == 2) { int i = surBloc(x, y); if (i >= 0) { avant(); regler(i, s); } return true; }
        if (hasShiftDown() && onglet == 0) coupe = Mth.clamp(coupe - s, 0, 15); else if (hasShiftDown() && onglet == 1) { if (choisi >= 0) { avant(); pousser(axe(0, 0, 1, -1), s); } } else zoom = Mth.clamp(zoom * (s > 0 ? 1.12f : .89f), .5f, 5); return true;
    }
    @Override public boolean keyPressed(int k, int s, int m) {
        if (nom.visible && nom.isFocused() && k != GLFW.GLFW_KEY_ESCAPE) return nom.keyPressed(k, s, m) || true; if (hasControlDown() && k == GLFW.GLFW_KEY_Z) { annuler(); return true; } if (minecraft.options.keyInventory.matches(k, s)) { onClose(); return true; }
        if (onglet == 1 && choisi >= 0) { if (k == GLFW.GLFW_KEY_R) { tourner(hasShiftDown()); return true; } if (k == GLFW.GLFW_KEY_DELETE || k == GLFW.GLFW_KEY_BACKSPACE) { retirer(); return true; } int[] d = k == GLFW.GLFW_KEY_RIGHT ? new int[]{1, 0} : k == GLFW.GLFW_KEY_LEFT ? new int[]{-1, 0} : k == GLFW.GLFW_KEY_UP ? new int[]{0, 1} : k == GLFW.GLFW_KEY_DOWN ? new int[]{0, -1} : null; if (d != null) { avant(); int[] h = axe(1, 0, 0, -1), v = axe(0, 1, 0, h[0]); pousser(h, d[0]); pousser(v, d[1]); return true; } }
        return super.keyPressed(k, s, m);
    }
}
