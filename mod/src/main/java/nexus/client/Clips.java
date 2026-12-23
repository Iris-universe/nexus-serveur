package nexus.client;

import java.util.*;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.client.model.*;
import net.neoforged.neoforge.client.model.pipeline.QuadBakingVertexConsumer;
import nexus.*;

/** Le dessin d'un connecteur de bion : une image (outils/connecteur.py, tirée des vraies cotes) et ses dents en relief. Cuit dans le décor ; un connecteur couvert n'est pas dessiné. */
final class Clips {
    /** Un quad de connecteur porte ce numéro + le sien : on sait lequel enlever quand il est couvert. */
    static final int MARQUE = 100;
    private static final int ETEINT = 0x8A7348, ALLUME = 0xFFD98A, PATTE = 0x5C637C;

    /** À la suite de la pièce au repos : milieu à l'origine, 128 mm = 1. fin : en main, tout en relief. */
    static void ajouter(List<BakedQuad> l, Catalogue.Bion b, boolean on, boolean fin) {
        if (b == null || b.creux()) return; int[] t = b.enMm();
        for (int n = 0; n < b.connecteurs().size(); n++) { Connecteur c = b.connecteurs().get(n); un(l, c, new float[]{c.x() - t[0] / 2f, c.y() - t[1] / 2f, b.plaque() ? c.z() - 8 : c.z() - t[2] / 2f}, MARQUE + n, on, fin); }
    }
    private static void un(List<BakedQuad> l, Connecteur c, float[] o, int marque, boolean on, boolean fin) {
        boolean grand = c.taille() == Connecteur.GRAND; if (c.taille() == Connecteur.PLAT) { plaque(new Face(l, c.vers(), o, marque, "connecteur_28", 14)); if (on) new Face(l, c.vers(), o, marque, "connecteur_on", 8).plat(-6, -6, 6, 6, .7f, true); return; }
        Face f = new Face(l, c.vers(), o, marque, grand ? "connecteur_64" : "connecteur_16", grand ? 32 : 8); float d = grand ? 31 : 7.8f;
        f.plat(-d, -d, d, d, .5f, false); if (on) new Face(l, c.vers(), o, marque, "connecteur_on", 8).plat(-6.5f, -6.5f, 6.5f, 6.5f, .7f, true);
        if (grand) for (int k = 0; k < 4; k++) dent(f, 22.5 + 90 * k, fin ? 4 : 1);
        else if (fin) for (int k = 0; k < 4; k++) { double a = k * Math.PI / 2; float[][] p = {{6.3f, 2.1f}, {7.35f, 2.1f}, {7.35f, 7.2f}, {4.85f, 4.75f}}; for (float[] q : p) { double x = q[0] * Math.cos(a) - q[1] * Math.sin(a), y = q[0] * Math.sin(a) + q[1] * Math.cos(a); q[0] = (float) x; q[1] = (float) y; } f.bloc(p, .4f, 1); }
    }
    /** Un connecteur à moitié monté : son logement vide, ou les trous des aimants et des vis qui manquent (Monture). */
    static List<BakedQuad> montage(Catalogue.Bion b, net.minecraft.nbt.CompoundTag r) {
        List<BakedQuad> l = new ArrayList<>(); if (b == null || !r.contains("mon")) return l; int[] t = b.enMm();
        for (int n = 0; n < b.connecteurs().size(); n++) { Connecteur c = b.connecteurs().get(n); int e = Monture.etat(r, n); if (!c.plaque() || (e & 0x1FF) == 0x1FF) continue; float[] o = {c.x() - t[0] / 2f, c.y() - t[1] / 2f, b.plaque() ? c.z() - 8 : c.z() - t[2] / 2f}; Face f = new Face(l, c.vers(), o, -1, "blanc", 16, 0x232734);
            if ((e & Monture.PLAQUE) == 0) { f.plat(-14.2f, -14.2f, 14.2f, 14.2f, .3f, false); f.avec(0x0B0D14).disque(0, 0, 4.6f, .5f); for (int k = 4; k < 8; k++) { double[] p = Connecteur.trou(k); f.avec(0x3A4056).disque(p[0], p[1], 2.6f, .4f); f.avec(0x0B0D14).disque(p[0], p[1], .9f, .5f); } }
            else for (int k = 0; k < 8; k++) if ((e >> k + 1 & 1) == 0) { double[] p = Connecteur.trou(k); f.avec(0x0B0D14).disque(p[0], p[1], k < 4 ? 2.6f : 2, .7f); } }
        return l;
    }
    /** Les connecteurs dont la plaque n'est pas là : un bit chacun, à ne pas dessiner. */
    static int absents(Catalogue.Bion b, net.minecraft.nbt.CompoundTag r) { int m = 0; if (b != null && r.contains("mon")) for (int n = 0; n < b.connecteurs().size(); n++) if ((Monture.etat(r, n) & Monture.PLAQUE) == 0) m |= 1 << n; return m; }
    /** La plaque vissée : au ras de la face, ou visible sur ses côtés quand le corps est en retrait. */
    private static void plaque(Face f) { float d = (float) (Connecteur.PLAT / 2.0), e = (float) -Connecteur.EP, h = .4f; f.plat(-d, -d, d, d, h, false); float[][] c = {{-d, -d}, {d, -d}, {d, d}, {-d, d}}; for (int i = 0; i < 4; i++) { float[] a = c[i], b = c[(i + 1) % 4]; f.quad(new float[]{a[0], a[1], e}, new float[]{b[0], b[1], e}, new float[]{b[0], b[1], h}, new float[]{a[0], a[1], h}); } }
    /** Une dent de la couronne : son dessus, ses deux flancs en rampe, ses deux parois. */
    private static void dent(Face f, double milieu, int n) {
        float r0 = Connecteur.R0 + Connecteur.JEU, r1 = Connecteur.R1, h = Connecteur.DENT + .3f, b = .4f; double s = Connecteur.SOMMET, p = Connecteur.PLAN;
        for (int i = 0; i < n; i++) { double a = milieu - s + 2 * s * i / n, c = milieu - s + 2 * s * (i + 1) / n; f.quad(pol(r0, a, h), pol(r1, a, h), pol(r1, c, h), pol(r0, c, h)); f.quad(pol(r1, a, b), pol(r1, c, b), pol(r1, c, h), pol(r1, a, h)); f.quad(pol(r0, c, b), pol(r0, a, b), pol(r0, a, h), pol(r0, c, h)); }
        for (int i = -1; i < 2; i += 2) { double a = milieu + i * s, c = milieu + i * p; if (i > 0) f.quad(pol(r0, a, h), pol(r1, a, h), pol(r1, c, b), pol(r0, c, b)); else f.quad(pol(r0, c, b), pol(r1, c, b), pol(r1, a, h), pol(r0, a, h)); }
    }
    private static float[] pol(float r, double a, float h) { return new float[]{(float) (r * Math.cos(Math.toRadians(a))), (float) (r * Math.sin(Math.toRadians(a))), h}; }

    /** Le plan d'un connecteur : on y dessine en mm, u à droite, v en haut, h vers dehors ; l'image couvre ± demi. */
    private record Face(List<BakedQuad> l, Direction d, float[] o, int marque, String image, float demi, int teinte) {
        Face(List<BakedQuad> l, Direction d, float[] o, int marque, String image, float demi) { this(l, d, o, marque, image, demi, 0xFFFFFF); }
        Face avec(int t) { return new Face(l, d, o, marque, image, demi, t); }
        void disque(double u, double v, float r, float h) { float[][] p = new float[8][]; for (int i = 0; i < 8; i++) p[i] = new float[]{(float) (u + r * Math.cos(Math.PI / 8 + i * Math.PI / 4)), (float) (v + r * Math.sin(Math.PI / 8 + i * Math.PI / 4)), h}; quad(p[0], p[1], p[2], p[3]); quad(p[0], p[3], p[4], p[7]); quad(p[4], p[5], p[6], p[7]); }
        void plat(float u0, float v0, float u1, float v1, float h, boolean vif) { poser(vif, new float[]{u0, v0, h}, new float[]{u1, v0, h}, new float[]{u1, v1, h}, new float[]{u0, v1, h}); }
        void quad(float[]... p) { poser(false, p); }
        void bloc(float[][] p, float b, float h) { float[][] s = new float[4][], z = new float[4][]; for (int i = 0; i < 4; i++) { s[i] = new float[]{p[i][0], p[i][1], h}; z[i] = new float[]{p[i][0], p[i][1], b}; } quad(s); for (int i = 0; i < 4; i++) { int k = (i + 1) % 4; quad(z[i], z[k], s[k], s[i]); } }
        private void poser(boolean vif, float[]... p) {
            var s = NexusClient.image(image); int[] x = Connecteur.axes(d); int a = d.getAxis().ordinal(), sens = d.getAxisDirection().getStep(); float[][] q = new float[4][];
            for (int i = 0; i < 4; i++) { q[i] = o.clone(); q[i][x[0]] += p[i][0]; q[i][x[1]] += p[i][1]; q[i][a] += sens * p[i][2]; }
            // l'ombre suit le vrai côté de la dent, pas celui de la face
            float ux = q[1][0] - q[0][0], uy = q[1][1] - q[0][1], uz = q[1][2] - q[0][2], vx = q[2][0] - q[0][0], vy = q[2][1] - q[0][1], vz = q[2][2] - q[0][2]; Direction n = Direction.getNearest(uy * vz - uz * vy, uz * vx - ux * vz, ux * vy - uy * vx);
            var v = new QuadBakingVertexConsumer(); v.setSprite(s); v.setDirection(n); v.setTintIndex(marque); v.setShade(!vif);
            for (int i = 0; i < 4; i++) v.addVertex(q[i][0] / 128, q[i][1] / 128, q[i][2] / 128).setColor(teinte >> 16 & 255, teinte >> 8 & 255, teinte & 255, 255).setUv(s.getU(.5f + p[i][0] / demi / 2), s.getV(.5f - p[i][1] / demi / 2)).setUv1(0, 10).setLight(vif ? LightTexture.FULL_BRIGHT : 0).setNormal(n.getStepX(), n.getStepY(), n.getStepZ());
            l.add(v.bakeQuad());
        }
    }

    // --- ce qui se dessine dans le bloc : mm dans le bloc, 1024 par bloc ---------------------------------------------------------------------
    /** Deux connecteurs clipsés : un filet autour de la jonction, qui s'éclaire quand le courant passe. */
    static void joints(List<BakedQuad> l, List<Connecteur.Joint> joints, boolean on) {
        for (var j : joints) { int a = j.axe(), u = (a + 1) % 3, w = (a + 2) % 3; float[] b = new float[6]; b[a] = j.plan() - .9f; b[a + 3] = j.plan() + .9f; b[u] = j.u0() - .5f; b[u + 3] = j.u1() + .5f; b[w] = j.v0() - .5f; b[w + 3] = j.v1() + .5f;
            for (Direction d : Direction.values()) if (d.getAxis().ordinal() != a) l.add(cote(b, d, on ? ALLUME : ETEINT, on)); }
    }
    /** Une cage ouverte tient un bion par quatre bras, du connecteur jusqu'au cadre. */
    static void pattes(List<BakedQuad> l, List<Connecteur.Patte> pattes) {
        for (var p : pattes) { int a = p.vers().getAxis().ordinal(), s = p.vers().getAxisDirection().getStep(); float[] c = {p.x(), p.y(), p.z()}; float r = p.taille() / 2f;
            for (int k = 0; k < 4; k++) { int u = (a + 1 + k % 2) % 3, w = (a + 2 - k % 2) % 3, z = k < 2 ? 1 : -1; float[] b = new float[6]; float i = c[a] - s * .7f, e = c[a] - s * 3.4f; b[a] = Math.min(i, e); b[a + 3] = Math.max(i, e); b[u] = Math.min(c[u] + z * r, c[u] + z * 61); b[u + 3] = Math.max(c[u] + z * r, c[u] + z * 61); b[w] = c[w] - 5; b[w + 3] = c[w] + 5; for (Direction d : Direction.values()) l.add(cote(b, d, PATTE, false)); } }
    }
    private static BakedQuad cote(float[] b, Direction d, int c, boolean vif) {
        var s = NexusClient.image("blanc"); var v = new QuadBakingVertexConsumer(); v.setSprite(s); v.setDirection(d); v.setTintIndex(-1); v.setShade(!vif); int a = d.getAxis().ordinal(), u = (a + 1) % 3, w = (a + 2) % 3; boolean plus = d.getAxisDirection() == Direction.AxisDirection.POSITIVE;
        for (int i = 0; i < 4; i++) { int k = plus ? i : 3 - i; float[] p = new float[3]; p[a] = plus ? b[a + 3] : b[a]; p[u] = k == 1 || k == 2 ? b[u + 3] : b[u]; p[w] = k >= 2 ? b[w + 3] : b[w]; v.addVertex(p[0] / 1024, p[1] / 1024, p[2] / 1024).setColor(c >> 16 & 255, c >> 8 & 255, c & 255, 255).setUv(s.getU(.5f), s.getV(.5f)).setUv1(0, 10).setLight(vif ? LightTexture.FULL_BRIGHT : 0).setNormal(d.getStepX(), d.getStepY(), d.getStepZ()); }
        return v.bakeQuad();
    }

    /** Dans le sac et dans la main, un bion du mod montre aussi ses connecteurs. Dessinés au premier regard : les images ne sont pas prêtes avant. */
    static final class EnMain extends CadreModele.Garni {
        private final Catalogue.Bion b; private final net.minecraft.nbt.CompoundTag r; private volatile List<BakedQuad> clips; private final java.util.Map<List<Integer>, BakedModel> montes = new java.util.concurrent.ConcurrentHashMap<>();
        EnMain(BakedModel m, Catalogue.Bion b) { this(m, b, new net.minecraft.nbt.CompoundTag()); }
        private EnMain(BakedModel m, Catalogue.Bion b, net.minecraft.nbt.CompoundTag r) { super(m, List.of()); this.b = b; this.r = r; }
        /** Le même, ses connecteurs au point où il en est (Monture). */
        BakedModel monte(net.minecraft.world.item.ItemStack s) {
            var reglage = Paquet.de(s).copyTag().getCompound("r"); if (!reglage.contains("mon")) return this; if (montes.size() > 64) montes.clear();
            return montes.computeIfAbsent(java.util.Arrays.stream(reglage.getIntArray("mon")).boxed().toList(), k -> new EnMain(originalModel, b, reglage));
        }
        @Override public net.minecraft.client.renderer.block.model.ItemOverrides getOverrides() {
            return new net.minecraft.client.renderer.block.model.ItemOverrides() { @Override public BakedModel resolve(BakedModel m, net.minecraft.world.item.ItemStack s, net.minecraft.client.multiplayer.ClientLevel l, net.minecraft.world.entity.LivingEntity e, int g) { return monte(s); } };
        }
        private List<BakedQuad> clips() {
            var k = clips; if (k != null) return k; List<BakedQuad> l = new ArrayList<>(); ajouter(l, b, false, true); int non = absents(b, r); l.removeIf(q -> q.getTintIndex() >= MARQUE && (non >> q.getTintIndex() - MARQUE & 1) != 0); l.addAll(montage(b, r)); float t = .62f / b.mm();
            var tr = QuadTransformers.applying(new com.mojang.math.Transformation(new org.joml.Matrix4f().translate(.5f, .5f, .5f + (b.plaque() ? 4 * t : 0)).scale(128 * t))); return clips = l.stream().map(tr::process).toList();
        }
        @Override public List<BakedQuad> getQuads(BlockState s, Direction c, RandomSource r) { if (c != null) return super.getQuads(s, c, r); List<BakedQuad> l = new ArrayList<>(super.getQuads(s, null, r)); l.addAll(clips()); return l; }
    }
    private Clips() {}
}
