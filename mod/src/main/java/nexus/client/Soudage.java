package nexus.client;

import com.mojang.blaze3d.vertex.*;
import java.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.*;
import net.minecraft.core.*;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.*;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import nexus.*;
import org.joml.*;
import org.lwjgl.glfw.GLFW;

/** Le poste à braser vu par le joueur : l'ouvrage sur le tapis, dessiné d'après ce que le fer sait (Brasage), et le gros plan où la souris tient le fer. */
public final class Soudage {
    private static final Set<CadreBE> SUIVIES = Collections.newSetFromMap(new WeakHashMap<>());
    static final int CUIVRE = 0xD68E4E, ETAIN = 0xDFE6F2, BRAISE = 0xFF8A2A;
    public static void suivre(CadreBE b) { SUIVIES.add(b); }
    static void quitter() { SUIVIES.removeIf(Bascule::reste); }

    // --- dans le monde ---------------------------------------------------------------------------------------------------------------------
    private static void mm(VertexConsumer v, PoseStack.Pose m, float[] b, int c, int l) { Impression.boite(v, m, b[0] / 1024, b[1] / 1024, b[2] / 1024, b[3] / 1024, b[4] / 1024, b[5] / 1024, c, l); }
    private static float[] pastille(Electronique.Point p, float r, float h) { return new float[]{p.x() - r, p.y(), p.z() - r, p.x() + r, p.y() + h, p.z() + r}; }
    /** Le même, à la taille de sa vraie pastille sur un circuit, du côté où on la brase. k : 1 = sa taille. */
    private static float[] pastille(Electronique x, int i, float r, float h, float k) { var p = x.points.get(i); float[] d = x.demi(i); if (d == null) return pastille(p, r, h); float a = d[0] * k, b = d[1] * k; boolean v = x.verso(i); return new float[]{p.x() - a, v ? p.y() - h - .3f : p.y(), p.z() - b, p.x() + a, v ? p.y() : p.y() + h + .3f, p.z() + b}; }
    /** Les pistes et les pastilles nues, comme les autres formes. */
    static void cuivre(VertexConsumer v, PoseStack.Pose m, List<Circuit.Plaque> l, float x, float y, float z, float jusque, int lumiere) {
        var s = NexusClient.image("blanc"); float U = s.getU(.5f), V = s.getV(.5f); for (var p : l) { if (p.fait() > jusque) continue; float[] c = Boites.coins(p, x, y, z); float o = p.face() == 0 ? 1 : .5f; for (int i = 0; i < 4; i++) v.addVertex(m, c[3 * i] / 1024, c[3 * i + 1] / 1024, c[3 * i + 2] / 1024).setColor((int) ((p.couleur() >> 16 & 255) * o), (int) ((p.couleur() >> 8 & 255) * o), (int) ((p.couleur() & 255) * o), 255).setUv(U, V).setOverlay(net.minecraft.client.renderer.texture.OverlayTexture.NO_OVERLAY).setLight(lumiere).setNormal(m, 0, p.face() == 0 ? 1 : -1, 0); }
    }
    /** Retourner l'ouvrage : autour de son milieu, comme une page. a : 0 à l'endroit, PI à l'envers. */
    private static void retourner(PoseStack ps, Electronique x, float a) { ps.translate(0, x.mm[1] / 2f, x.mm[2] / 2f); ps.mulPose(new Quaternionf().rotationX(a)); ps.translate(0, -x.mm[1] / 2f, -x.mm[2] / 2f); }
    static void dessin(RenderLevelStageEvent e) {
        if (e.getStage() != RenderLevelStageEvent.Stage.AFTER_BLOCK_ENTITIES || SUIVIES.isEmpty()) return; Minecraft mc = Minecraft.getInstance(); if (mc.level == null) return; Vec3 cam = e.getCamera().getPosition(); PoseStack ps = e.getPoseStack(); var buf = mc.renderBuffers().bufferSource(); boolean un = false; float partiel = e.getPartialTick().getGameTimeDeltaPartialTick(false);
        for (var it = SUIVIES.iterator(); it.hasNext(); ) {
            CadreBE b = it.next(); if (b.getLevel() != mc.level) continue; if (b.isRemoved() || !Brasage.occupe(b.poses())) { it.remove(); continue; } double loin = Vec3.atCenterOf(b.getBlockPos()).distanceToSqr(cam); if (loin > 64 * 64) continue;
            for (Posee f : b.poses()) {
                CompoundTag o = Brasage.ouvrage(f); if (o == null) continue; un = true; VertexConsumer v = buf.getBuffer(RenderType.cutout()); int l = LevelRenderer.getLightColor(mc.level, b.getBlockPos()); Vec3 c = f.pose.boite().getCenter().add(Vec3.atLowerCornerOf(b.getBlockPos())); float age = mc.level.getGameTime() - o.getLong("t") + partiel; int n = o.getInt("n");
                Ouvrage lib = loin < 24 * 24 && la(mc, o) ? Paillasse.lire(o) : null; if (lib != null) { libre(ps, v, cam, f, o, lib, c, age, n, l); continue; }
                Electronique x = loin < 24 * 24 && la(mc, o) ? Brasage.sur(o) : null; boolean touche = x != null && age >= 0 && age < 30 && n >= 0 && n < x.points.size();
                ps.pushPose(); ps.translate(c.x - cam.x, c.y - cam.y, c.z - cam.z); ps.mulPose(Rot.q(f.pose.rot())); Impression.piece(v, ps.last(), f.pose.id(), -1, false, l); if (!touche) Impression.piece(v, ps.last(), f.pose.id(), -1, true, l); ps.popPose(); if (x == null) continue;
                CompoundTag t = o.getCompound("tapis"); ps.pushPose(); ps.translate(t.getDouble("x") - cam.x, t.getDouble("y") - cam.y, t.getDouble("z") - cam.z); ps.mulPose(Rot.q(t.getInt("rot"))); ps.translate(-x.mm[0] / 2048f, 0, -x.mm[2] / 2048f); boolean dos = Brasage.retournee(o, x); if (dos) { ps.translate(0, x.mm[1] / 1024f, x.mm[2] / 1024f); ps.mulPose(new Quaternionf().rotationX(Mth.PI)); } var m = ps.last();
                for (float[] q : x.boites()) mm(v, m, q, (int) q[6], l); if (x.circuit != null) { var c0 = x.circuit.montee(); cuivre(v, m, x.circuit.dessin(false, false), c0.x, c0.y, c0.z, 1e9f, l); }
                for (int i = 0; i < x.points.size(); i++) { boolean fait = Brasage.brase(o, i); var p = x.points.get(i); if (!fait && x.circuit != null) continue; boolean chaud = touche && i == n && age < 16; mm(v, m, pastille(x, i, fait ? 1.2f : 1, fait ? 1 : .3f, .9f), chaud ? melange(ETAIN, BRAISE, 1 - age / 16) : fait ? ETAIN : CUIVRE, fait ? LightTexture.FULL_BRIGHT : l); if (fait) for (float[] q : x.fil(i)) mm(v, m, q, p.couleur(), l); }
                if (touche && x.verso(n) == dos) {
                    if (dos) { ps.translate(0, x.mm[1] / 1024f, x.mm[2] / 1024f); ps.mulPose(new Quaternionf().rotationX(-Mth.PI)); m = ps.last(); }
                    var p = x.points.get(n); if (dos) p = new Electronique.Point(p.x(), x.mm[1] - p.y(), x.mm[2] - p.z(), p.couleur(), -1); for (int k = 0; k < 6; k++) { float a = age - k * 2.2f; if (a < 0 || a > 18) continue; float r = 2.2f * (1 - a / 18) + .3f, y = p.y() + 2 + a * 2.2f, dx = Mth.sin(a * .35f + k * 2) * a * .25f, dz = Mth.cos(a * .3f + k) * a * .2f; mm(v, m, new float[]{p.x() + dx - r, y - r, p.z() + dz - r, p.x() + dx + r, y + r, p.z() + dz + r}, 0xC9CFDC, l); }
                    // le fer penché, sa pointe sur le point
                    float[] bout = pointe(f.pose.id()); float[][] g = Boites.brutes(f.pose.id()); if (g != null && bout != null) { ps.translate(p.x() / 1024, (p.y() + .6f) / 1024, p.z() / 1024); ps.mulPose(new Quaternionf().rotationZ(-.6f).rotateX(.35f)); for (float[] q : g) if (q[7] == 3) mm(v, ps.last(), new float[]{q[0] - bout[0], q[1] - bout[1], q[2] - bout[2], q[3] - bout[0], q[4] - bout[1], q[5] - bout[2]}, (int) q[6], l); }
                }
                ps.popPose();
            }
        }
        if (un) buf.endBatch(RenderType.cutout());
    }
    /** Un circuit libre, là où il est posé ; le fer va au dernier point touché. */
    private static void libre(PoseStack ps, VertexConsumer v, Vec3 cam, Posee f, CompoundTag o, Ouvrage w, Vec3 c, float age, int n, int l) {
        boolean touche = age >= 0 && age < 30 && w.existe(n) && w.atteint(n); ps.pushPose(); ps.translate(c.x - cam.x, c.y - cam.y, c.z - cam.z); ps.mulPose(Rot.q(f.pose.rot())); Impression.piece(v, ps.last(), f.pose.id(), -1, false, l); if (!touche) Impression.piece(v, ps.last(), f.pose.id(), -1, true, l); ps.popPose();
        CompoundTag t = o.getCompound("tapis"); int[] d = t.getIntArray("mm"); if (d.length != 2) return; ps.pushPose(); ps.translate(t.getDouble("x") - cam.x, t.getDouble("y") - cam.y, t.getDouble("z") - cam.z); ps.mulPose(Rot.q(t.getInt("rot"))); ps.translate(-d[0] / 2048f, 0, -d[1] / 2048f); var m = ps.last(); Set<Integer> brillent = Paillasse.alimente(o) ? w.bilan().actifs : Set.of(); var s = NexusClient.image("blanc"); float U = s.getU(.5f), V = s.getV(.5f);
        Libre.peindre(new Libre.Peintre() { public void boite(float[] b, int k) { mm(v, m, b, k, b.length == 9 && brillent.contains((int) b[8]) && b[7] == 1 ? LightTexture.FULL_BRIGHT : l); } public void plat(float[] q, int k) { for (int i = 0; i < 4; i++) v.addVertex(m, q[3 * i] / 1024, q[3 * i + 1] / 1024, q[3 * i + 2] / 1024).setColor(k >> 16 & 255, k >> 8 & 255, k & 255, 255).setUv(U, V).setOverlay(net.minecraft.client.renderer.texture.OverlayTexture.NO_OVERLAY).setLight(l).setNormal(m, 0, 1, 0); } }, w, brillent, false);
        if (touche) { float[] p = w.point(n), bout = pointe(f.pose.id()); float[][] g = Boites.brutes(f.pose.id()); for (int k = 0; k < 6; k++) { float a = age - k * 2.2f; if (a < 0 || a > 18) continue; float r = 2.2f * (1 - a / 18) + .3f, y = p[1] + 2 + a * 2.2f, dx = Mth.sin(a * .35f + k * 2) * a * .25f, dz = Mth.cos(a * .3f + k) * a * .2f; mm(v, m, new float[]{p[0] + dx - r, y - r, p[2] + dz - r, p[0] + dx + r, y + r, p[2] + dz + r}, 0xC9CFDC, l); } if (g != null && bout != null) { ps.translate(p[0] / 1024, (p[1] + .6f) / 1024, p[2] / 1024); ps.mulPose(new Quaternionf().rotationZ(-.6f).rotateX(.35f)); for (float[] q : g) if (q[7] == 3) mm(v, ps.last(), new float[]{q[0] - bout[0], q[1] - bout[1], q[2] - bout[2], q[3] - bout[0], q[4] - bout[1], q[5] - bout[2]}, (int) q[6], l); } } ps.popPose();
    }
    /** Le tapis est-il toujours là ? */
    private static boolean la(Minecraft mc, CompoundTag o) { CompoundTag t = o.getCompound("tapis"); Posee p = Posee.de(t.getCompound("pose")); return p != null && mc.level.getBlockEntity(BlockPos.of(t.getLong("pos"))) instanceof CadreBE b && b.trouver(p.pose) != null; }
    /** Le bout du fer : le milieu de sa boîte mobile la plus basse. */
    private static float[] pointe(String id) { float[][] g = Boites.brutes(id); float[] m = null; if (g != null) for (float[] q : g) if (q[7] == 3 && (m == null || q[1] < m[1])) m = q; return m == null ? null : new float[]{(m[0] + m[3]) / 2, m[1], (m[2] + m[5]) / 2}; }
    private static int melange(int a, int b, float f) { f = Mth.clamp(f, 0, 1); int r = 0; for (int s = 0; s < 24; s += 8) r |= (int) Mth.lerp(f, a >> s & 255, b >> s & 255) << s; return r; }

    // --- son écran ----------------------------------------------------------------------------------------------------------------------------
    public static void vu(Reseau.BrasageVu v) { Minecraft mc = Minecraft.getInstance(); if (mc.screen instanceof Libre.Ecran e && e.v.pos().equals(v.pos()) && e.v.fer().equals(v.fer())) e.recevoir(v); else if (mc.screen instanceof Ecran e && e.v.pos().equals(v.pos()) && e.v.fer().equals(v.fer())) e.recevoir(v); else if (v.ouvre()) mc.setScreen(new Libre.Ecran(v)); }
    static final class Ecran extends Ecrans.Base {
        /** Il faut rester ça sur un point, en ms. */ private static final int CHAUFFE = 260, /** Un petit composant à plat : on glisse dessus. */ PLAT = 130; private static final float PENTE = .96f;
        Reseau.BrasageVu v; private int choix, haut0, age, vx, vy, vl, vh, vise = -1; private boolean appuie, cache; private float chauffe; private long avant = System.currentTimeMillis(), finiA; private String cle = "";
        private Electronique fini; private float t, bascule; private int[] mm = {1, 1, 1};
        /** Ce qu'on vient de toucher et que le serveur n'a pas encore redit. */ private final Map<Integer, Long> touches = new HashMap<>();
        static final class Bouffee { float x, y, vx, r; long a; Bouffee(float x, float y) { this.x = x; this.y = y; a = System.currentTimeMillis(); vx = (float) (java.lang.Math.random() - .5) * 8; r = 2 + (float) java.lang.Math.random() * 2; } }
        private final List<Bouffee> fumee = new ArrayList<>(); private long derniere;
        /** Il choisit une recette ; sinon, sans ouvrage, on revient au tapis libre. */ private final boolean choisit;
        Ecran(Reseau.BrasageVu v) { this(v, false); }
        Ecran(Reseau.BrasageVu v, boolean choisit) { super("Poste à braser", 0, 0); this.v = v; this.choisit = choisit; }
        @Override protected void init() { larg = java.lang.Math.min(width - 8, 440); haut = java.lang.Math.min(height - 8, 290); super.init(); }
        void recevoir(Reseau.BrasageVu n) { if (!n.mot().isEmpty()) touches.clear(); v = n; for (int i = 0; i < v.liste().size(); i++) if (v.liste().get(i).cle().equals(cle)) choix = i; choix = java.lang.Math.clamp(choix, 0, java.lang.Math.max(0, v.liste().size() - 1)); }
        private void geste(int q, String c, int n) { PacketDistributor.sendToServer(new Reseau.BrasageGeste(v.pos(), v.fer(), q, c, n)); }
        private CompoundTag ouvrage() { if (!(minecraft.level.getBlockEntity(v.pos()) instanceof CadreBE b)) return null; Posee f = b.trouver(v.fer()); return f == null ? null : Brasage.ouvrage(f); }
        @Override public void tick() { if (++age % 20 == 0) geste(0, "", 0); }
        @Override public boolean mouseScrolled(double x, double y, double dx, double dy) { haut0 -= (int) java.lang.Math.signum(dy); return true; }
        @Override public boolean mouseClicked(double x, double y, int b) { if (super.mouseClicked(x, y, b)) return true; if (b == 0 && dansVue(x, y)) { appuie = true; return true; } return false; }
        @Override public boolean mouseReleased(double x, double y, int b) { appuie = false; return super.mouseReleased(x, y, b); }
        @Override public void removed() { cacher(false); super.removed(); }
        private boolean dansVue(double x, double y) { return x >= vx && x < vx + vl && y >= vy && y < vy + vh; }
        private void cacher(boolean c) { if (c != cache) { cache = c; GLFW.glfwSetInputMode(minecraft.getWindow().getWindow(), GLFW.GLFW_CURSOR, c ? GLFW.GLFW_CURSOR_HIDDEN : GLFW.GLFW_CURSOR_NORMAL); } }

        @Override void dessin(GuiGraphics g, int mx, int my) {
            long ici = System.currentTimeMillis(); float dt = java.lang.Math.min(100, ici - avant); avant = ici; touches.values().removeIf(x -> ici - x > 1500); CompoundTag o = ouvrage(); Electronique x = o == null ? null : Brasage.sur(o);
            t(g, "Poste à braser", gx + 10, gy + 9, Ecrans.CLAIR); String e = v.etain() / 10 + "," + v.etain() % 10 + " g d'étain"; droite(g, v.manque().isEmpty() ? e : court(v.manque(), larg - 110), gx + larg - 10, gy + 9, v.manque().isEmpty() ? Ecrans.GRIS : Antennes.ROUGE);
            if (x != null) { travail(g, mx, my, o, x, dt, ici); return; } cacher(false); vise = -1; appuie = false; touches.clear();
            // l'ouvrage vient de finir : on le regarde une seconde
            if (fini != null && ici - finiA < 1700) { float k = java.lang.Math.min(1, (ici - finiA) / 250f), s = 7 * (k + .15f * Mth.sin(k * Mth.PI)); g.pose().pushPose(); g.pose().translate(gx + larg / 2f, gy + haut / 2f, 0); g.pose().scale(s, s, s); g.pose().translate(-8, -8, 0); g.renderItem(CadreBE.objet(fini.carte != null ? fini.carte + "-brasee" : fini.id()), 0, 0); g.pose().popPose(); t(g, court(Electronique.texte(fini.ids), larg - 40), gx + (larg - java.lang.Math.min(larg - 40, font.width(Electronique.texte(fini.ids)))) / 2, gy + haut - 34, Ecrans.VERT); return; }
            fini = null; if (!choisit || Paillasse.est(o)) { minecraft.setScreen(new Libre.Ecran(v)); return; } choisir(g, mx, my);
        }

        // --- choisir ------------------------------------------------------------------------------------------------------------------------
        private void choisir(GuiGraphics g, int mx, int my) {
            var l = v.liste(); int rangs = (haut - 36) / 21, L = larg / 2; haut0 = java.lang.Math.clamp(haut0, 0, java.lang.Math.max(0, l.size() - rangs));
            for (int i = 0; i < rangs && i + haut0 < l.size(); i++) {
                int k = i + haut0, y = gy + 26 + i * 21; var x = l.get(k); boolean s = mx >= gx + 8 && mx < gx + 8 + L && my >= y && my < y + 20, assez = x.dessoude() || manque(x).isEmpty(); g.fill(gx + 8, y, gx + 8 + L, y + 20, s || k == choix ? Ecrans.SURVOL : Ecrans.CARTE); if (k == choix) g.fill(gx + 8, y, gx + 10, y + 20, Ecrans.VIF);
                g.renderItem(objet(x), gx + 13, y + 2); t(g, court(x.nom(), L - 30), gx + 33, y + 2, assez ? Ecrans.CLAIR : Ecrans.GRIS); t(g, (x.dessoude() ? "à dessouder · " : "") + x.points() + " points", gx + 33, y + 11, Ecrans.GRIS); zones.add(new Zone(gx + 8, y, L, 20, () -> { choix = k; cle = x.cle(); }));
            }
            if (l.size() > rangs) { int h = rangs * 21 - 1, b = java.lang.Math.max(8, h * rangs / l.size()), y = gy + 26 + (h - b) * haut0 / (l.size() - rangs); g.fill(gx + 10 + L, gy + 26, gx + 12 + L, gy + 26 + h, Ecrans.CARTE); g.fill(gx + 10 + L, y, gx + 12 + L, y + b, Ecrans.VIF); }
            if (l.isEmpty()) return; var x = l.get(choix); int a = gx + L + 22, w = larg - L - 32, y = gy + 28; for (var s : font.split(net.minecraft.network.chat.Component.literal(x.nom()), w)) { g.drawString(font, s, a, y, Ecrans.CLAIR, false); y += 10; } y += 6; boolean rien = minecraft.player.hasInfiniteMaterials();
            for (var c : compte(x).entrySet()) { ItemStack s = Ecrans.objet("nexus", c.getKey()); int j = Etabli.compter(minecraft.player, s.getItem()); boolean ok = x.dessoude() || rien || j >= c.getValue(); g.renderItem(s, a, y); t(g, court((c.getValue() > 1 ? c.getValue() + " " : "") + Catalogue.PIECES.get(c.getKey()).nom(), w - 44), a + 20, y + 4, Ecrans.CLAIR); if (!x.dessoude()) droite(g, ok ? "✔" : j + "/" + c.getValue(), a + w, y + 4, ok ? Ecrans.VERT : Antennes.ROUGE); y += 18; }
            if (!v.mot().isEmpty()) { y = gy + haut - 58; for (var s : font.split(net.minecraft.network.chat.Component.literal(v.mot()), w)) { g.drawString(font, s, a, y, Antennes.ROUGE, false); y += 10; } }
            bouton(g, mx, my, gx + larg - 66, gy + 4, 58, 15, "Tapis libre", true, false, () -> minecraft.setScreen(new Libre.Ecran(v)));
            bouton(g, mx, my, a, gy + haut - 28, w, 20, x.dessoude() ? "Dessouder" : "Poser sur le tapis", v.manque().isEmpty() && (x.dessoude() || rien || manque(x).isEmpty()), true, () -> geste(1, x.cle(), 0));
        }
        static List<String> liste(Reseau.Brasable x) { List<String> l = new ArrayList<>(); compte(x).forEach((k, n) -> l.addAll(Collections.nCopies(n, k))); return l; }
        private static Map<String, Integer> compte(Reseau.Brasable x) { Map<String, Integer> m = new LinkedHashMap<>(); for (String s : x.composants().split(",")) { int k = s.indexOf('*'); String id = k < 0 ? s : s.substring(0, k); if (Catalogue.PIECES.containsKey(id)) m.merge(id, k < 0 ? 1 : Integer.parseInt(s.substring(k + 1)), Integer::sum); } return m; }
        private String manque(Reseau.Brasable x) { if (minecraft.player.hasInfiniteMaterials()) return ""; for (var c : compte(x).entrySet()) if (Etabli.compter(minecraft.player, Ecrans.objet("nexus", c.getKey()).getItem()) < c.getValue()) return c.getKey(); return ""; }
        private ItemStack objet(Reseau.Brasable x) { if (x.cle().startsWith("pour:")) return CadreBE.objet(x.cle().substring(5)); int i = Integer.parseInt(x.cle().substring(x.cle().indexOf(':') + 1)); return i < minecraft.player.getInventory().items.size() ? minecraft.player.getInventory().items.get(i) : ItemStack.EMPTY; }

        // --- braser : la souris tient le fer ----------------------------------------------------------------------------------------------------
        private static final Quaternionf VUE = new Quaternionf().rotationX(PENTE);
        private float[] ecran(float x, float y, float z) { if (bascule > 0) { Vector3f q = new Vector3f(0, y - mm[1] / 2f, z - mm[2] / 2f).rotateX(bascule); y = q.y + mm[1] / 2f; z = q.z + mm[2] / 2f; } Vector3f p = VUE.transform(new Vector3f(x - mm[0] / 2f, y, z - mm[2] / 2f)); return new float[]{vx + vl / 2f + p.x * t, vy + vh / 2f - p.y * t}; }
        static int melange(int a, int b, float f) { return Soudage.melange(a, b, f); }
        private static final float[] OMBRE = {.45f, 1, .82f, .82f, .62f, .62f};
        static void boite(VertexConsumer b, Matrix4f m, float[] q, int c, int alpha) {
            for (Direction d : Direction.values()) { int a = d.getAxis().ordinal(), u = (a + 1) % 3, w = (a + 2) % 3; boolean plus = d.getAxisDirection() == Direction.AxisDirection.POSITIVE; float o = OMBRE[d.ordinal()]; for (int n = 0; n < 4; n++) { int h = plus ? n : 3 - n; float[] s = new float[3]; s[a] = plus ? q[a + 3] : q[a]; s[u] = h == 1 || h == 2 ? q[u + 3] : q[u]; s[w] = h >= 2 ? q[w + 3] : q[w]; b.addVertex(m, s[0], s[1], s[2]).setColor((int) ((c >> 16 & 255) * o), (int) ((c >> 8 & 255) * o), (int) ((c & 255) * o), alpha); } }
        }
        private boolean fait(CompoundTag o, int i) { return Brasage.brase(o, i) != touches.containsKey(i); }
        private void travail(GuiGraphics g, int mx, int my, CompoundTag o, Electronique x, float dt, long ici) {
            boolean de = o.getBoolean("de"); vx = gx + 8; vy = gy + 24; vl = larg - 16; vh = haut - 54; mm = x.mm; float sin = Mth.sin(PENTE), cos = Mth.cos(PENTE); t = java.lang.Math.min(6.5f, java.lang.Math.min(vl / (mm[0] + 24f), vh / (mm[2] * sin + mm[1] * cos + 20f))); touches.keySet().removeIf(i -> i >= x.points.size() || Brasage.brase(o, i) != de); boolean tient = dansVue(mx, my) && v.manque().isEmpty(); cacher(tient);
            boolean dos = x.retournee(i -> fait(o, i), de); float vers = dos ? Mth.PI : 0; bascule = x.circuit == null ? 0 : java.lang.Math.abs(vers - bascule) < .02f ? vers : Mth.lerp(java.lang.Math.min(1, dt / 90), bascule, vers); boolean stable = bascule == vers;
            // le point sous la pointe, parmi ceux qui restent
            int cible = -1; double pres = java.lang.Math.max(8, t * 2.2); int reste = 0; for (int i = 0; i < x.points.size(); i++) if (fait(o, i) == de) { reste++; if (x.verso(i) != dos || !stable) continue; var p = x.points.get(i); float[] s = ecran(p.x(), p.y() + (dos ? -.5f : .5f), p.z()); double d = java.lang.Math.hypot(s[0] - mx, s[1] - my); if (tient && d < pres) { pres = d; cible = i; } }
            if (cible != vise) { vise = cible; chauffe = 0; } if (vise >= 0 && appuie) { chauffe += dt; var p = x.points.get(vise); float[] s = ecran(p.x(), p.y() + 1, p.z()); if (ici - derniere > 35) { derniere = ici; fumee.add(new Bouffee(s[0], s[1])); } if (chauffe >= (x.plat(vise) ? PLAT : CHAUFFE)) { int n0 = 0; for (int i = 0; i < x.points.size(); i++) if (fait(o, i) == de && (i == vise || x.plat(vise) && x.ensemble(vise, i))) { touches.put(i, ici); n0++; } geste(2, "", vise); if (reste == n0) { fini = de ? null : x; finiA = ici + 250; } vise = -1; chauffe = 0; } } else chauffe = 0;
            g.fill(vx, vy, vx + vl, vy + vh, 0xFF0D1524); g.enableScissor(vx, vy, vx + vl, vy + vh); g.flush(); PoseStack ps = g.pose(); ps.pushPose(); ps.translate(vx + vl / 2f, vy + vh / 2f, 200); ps.scale(t, -t, .5f); ps.mulPose(VUE); ps.translate(-mm[0] / 2f, 0, -mm[2] / 2f); Matrix4f m = ps.last().pose(); VertexConsumer b = g.bufferSource().getBuffer(RenderType.debugQuads()); float M = 220;
            boite(b, m, new float[]{-M, -4, -M, mm[0] + M, 0, mm[2] + M}, 0x1D3A5C, 255); for (int k = -20; k < 45; k++) { int c = k % 5 == 0 ? 0x2F5680 : 0x234668; float w = 10 * k; boite(b, m, new float[]{w - .15f, 0, -M, w + .15f, .05f, mm[2] + M}, c, 255); boite(b, m, new float[]{-M, 0, w - .15f, mm[0] + M, .05f, w + .15f}, c, 255); }
            if (x.circuit != null) { retourner(ps, x, bascule); m = ps.last().pose(); } for (float[] q : x.boites()) boite(b, m, q, (int) q[6], 255); if (x.circuit != null) { var c0 = x.circuit.montee(); for (var k : x.circuit.dessin(false, true)) { float[] c = Boites.coins(k, c0.x, c0.y, c0.z); for (int i = 0; i < 4; i++) b.addVertex(m, c[3 * i], c[3 * i + 1], c[3 * i + 2]).setColor(0xFF000000 | k.couleur()); } } float pulse = .5f + .5f * Mth.sin(ici % 100000 / 180f), r = java.lang.Math.max(1.1f, 3.2f / t);
            for (int i = 0; i < x.points.size(); i++) {
                var p = x.points.get(i); boolean f = fait(o, i), ici1 = i == vise && appuie; float k = ici1 ? chauffe / CHAUFFE : 0; Long recent = touches.get(i); float eclat = recent == null ? 0 : 1 - java.lang.Math.min(1, (ici - recent) / 450f);
                if (f) { int c = ici1 ? melange(ETAIN, BRAISE, k) : melange(ETAIN, BRAISE, eclat); if (de && !ici1) c = melange(c, 0x6FA8FF, pulse * .5f); boite(b, m, pastille(x, i, r * 1.15f, .7f, 1), c, 255); boite(b, m, pastille(x, i, r * .7f, 1.4f, .6f), melange(c, 0xFFFFFF, .5f), 255); }
                else { int c = de ? 0x7A5230 : melange(CUIVRE, 0xFFE0A0, i == vise ? 1 : pulse * .7f); if (ici1) c = melange(c, BRAISE, k); if (x.circuit != null && x.verso(i) != dos) continue; boolean la = i == vise || vise >= 0 && x.plat(vise) && x.ensemble(vise, i); if (la) c = melange(c, 0xFFE0A0, .8f); boite(b, m, pastille(x, i, r * (i == vise ? 1.25f : 1), .5f, la ? 1.15f : 1), c, 255); }
            }
            for (int i = 0; i < x.points.size(); i++) if (fait(o, i)) for (float[] q : x.fil(i)) boite(b, m, q, x.points.get(i).couleur(), 255);
            g.flush(); b = g.bufferSource().getBuffer(RenderType.debugQuads()); for (int i = 0; i < x.points.size(); i++) if (!fait(o, i)) for (float[] q : x.fil(i)) boite(b, m, q, x.points.get(i).couleur(), 54); g.flush(); ps.popPose();
            // la fumée monte et s'efface
            fumer(g, fumee, ici);
            if (tient) { float cx = mx, cy = my; if (vise >= 0 && appuie) { var p = x.points.get(vise); float[] s = ecran(p.x(), p.y() + 1, p.z()); cx = s[0]; cy = s[1]; } outils(g, cx, cy, de, appuie && vise >= 0); }
            g.flush(); g.disableScissor(); g.renderOutline(vx, vy, vl, vh, Ecrans.TRAIT);
            int bas = gy + haut - 25; t(g, court(Electronique.texte(x.ids), larg - 200), gx + 10, bas + 6, Ecrans.GRIS); if (!v.mot().isEmpty()) t(g, court(v.mot(), vl - 12), vx + 6, vy + 6, Antennes.ROUGE);
            bouton(g, mx, my, gx + larg - 8 - 84, bas, 84, 17, "Tout reprendre", true, false, () -> { fini = null; geste(3, "", 0); }); if (de || reste < x.points.size()) bouton(g, mx, my, gx + larg - 8 - 84 - 74, bas, 70, 17, de ? "Braser" : "Dessouder", true, false, () -> { touches.clear(); geste(4, "", 0); });
        }
        static void fumer(GuiGraphics g, List<Bouffee> fumee, long ici) { PoseStack ps = g.pose(); fumee.removeIf(q -> ici - q.a > 900); ps.pushPose(); ps.translate(0, 0, 420); for (var q : fumee) { float a = (ici - q.a) / 900f, s = q.r + a * 5, X = q.x + q.vx * a + Mth.sin(a * 7 + q.r * 9) * 2.5f, Y = q.y - a * 42; int al = (int) (70 * (1 - a)); g.fill((int) (X - s), (int) (Y - s * .6f), (int) (X + s), (int) (Y + s * .6f), al << 24 | 0xD5DBE8); g.fill((int) (X - s * .6f), (int) (Y - s), (int) (X + s * .6f), (int) (Y + s), al << 24 | 0xD5DBE8); } ps.popPose(); }
        /** Le fer, sa pointe sous la souris ; en face, le fil d'étain, ou la pompe quand on dessoude. */
        static void outils(GuiGraphics g, float x, float y, boolean de, boolean feuVif) {
            PoseStack ps = g.pose(); VertexConsumer b = g.bufferSource().getBuffer(RenderType.debugQuads()); ps.pushPose(); ps.translate(x, y, 520); ps.scale(2.4f, -2.4f, .4f); ps.pushPose(); ps.mulPose(new Quaternionf().rotationZ(-.72f).rotateX(.5f).rotateY(.6f)); Matrix4f m = ps.last().pose(); int feu = feuVif ? BRAISE : 0xF0C850;
            boite(b, m, new float[]{-.7f, 0, -.7f, .7f, 5, .7f}, feu, 255); boite(b, m, new float[]{-1.4f, 5, -1.4f, 1.4f, 10, 1.4f}, 0xD68E4E, 255); boite(b, m, new float[]{-1.9f, 10, -1.9f, 1.9f, 30, 1.9f}, 0xBEC4D2, 255); boite(b, m, new float[]{-4.4f, 30, -4.4f, 4.4f, 35, 4.4f}, 0xE07A2C, 255); boite(b, m, new float[]{-3.7f, 35, -3.7f, 3.7f, 80, 3.7f}, 0x3A3F52, 255); boite(b, m, new float[]{-1.6f, 80, -1.6f, 1.6f, 160, 1.6f}, 0x1E212C, 255); ps.popPose();
            ps.pushPose(); ps.mulPose(new Quaternionf().rotationZ(.95f).rotateX(.5f).rotateY(.4f)); float loin = feuVif ? .5f : 6; ps.translate(0, loin, 0); m = ps.last().pose();
            if (de) { boite(b, m, new float[]{-1, 0, -1, 1, 6, 1}, 0xE8ECF8, 255); boite(b, m, new float[]{-4, 6, -4, 4, 60, 4}, 0x3C6AE0, 255); boite(b, m, new float[]{-1.5f, 60, -1.5f, 1.5f, 76, 1.5f}, 0xBEC4D2, 255); } else boite(b, m, new float[]{-.55f, 0, -.55f, .55f, 140, .55f}, 0xC9D2EA, 255); ps.popPose(); ps.popPose();
        }
    }
    private Soudage() {}
}
