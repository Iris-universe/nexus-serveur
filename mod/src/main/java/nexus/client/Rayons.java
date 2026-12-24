package nexus.client;

import com.mojang.blaze3d.vertex.*;
import java.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.*;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.*;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.item.*;
import net.minecraft.world.phys.*;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import nexus.*;
import nexus.Rayon.Geste;
import org.joml.*;

/** Ce qui bouge dans ces pièces : le trait d'un faisceau, l'objet du plateau, la couche d'un Rubik. */
public final class Rayons {
    private static final double LOIN = 48; private static final Set<CadreBE> CADRES = Collections.newSetFromMap(new WeakHashMap<>());
    public static void suivre(CadreBE b) { if (b.poses().stream().anyMatch(p -> Rayon.de(p.pose) != Geste.AUCUN)) CADRES.add(b); else CADRES.remove(b); }
    static void quitter() { CADRES.removeIf(Bascule::reste); }
    static void dessin(RenderLevelStageEvent e) {
        if (e.getStage() != RenderLevelStageEvent.Stage.AFTER_BLOCK_ENTITIES || CADRES.isEmpty()) return; Minecraft mc = Minecraft.getInstance(); ClientLevel l = mc.level; if (l == null) return; Vec3 cam = e.getCamera().getPosition(); PoseStack ps = e.getPoseStack(); var buf = mc.renderBuffers().bufferSource(); float partiel = e.getPartialTick().getGameTimeDeltaPartialTick(false);
        for (CadreBE b : List.copyOf(CADRES)) {
            if (b.isRemoved()) { CADRES.remove(b); continue; } if (b.getLevel() != l || b.getBlockPos().distToCenterSqr(cam) > LOIN * LOIN) continue; BlockPos o = b.getBlockPos();
            for (Posee p : b.poses()) { Geste g = Rayon.de(p.pose); if (g == Geste.AUCUN || g == Geste.OEIL) continue; CompoundTag r = p.reglage; boolean trait = r.contains(Rayon.TRAIT); if (!trait && !(g == Geste.RUBIK || g == Geste.PLATEAU || g == Geste.JEU || g == Geste.QUATRE)) continue; if (!trait && !e.getFrustum().isVisible(p.pose.boite().inflate(.15).move(Vec3.atLowerCornerOf(o)))) continue;
                ps.pushPose(); ps.translate(o.getX() - cam.x, o.getY() - cam.y, o.getZ() - cam.z); ps.mulPose(CadreModele.place(p.pose, CadreModele.seule(p.pose, List.of(new CadreBE.Vu(p.pose, p.on, r, null))), Pose.N)); int lum = LevelRenderer.getLightColor(l, BlockPos.containing(Vec3.atLowerCornerOf(o).add(p.pose.boite().getCenter()).add(Vec3.atLowerCornerOf(p.pose.dir().getNormal()).scale(.12))));
                if (g == Geste.RUBIK) rubik(ps, buf.getBuffer(RenderType.debugQuads()), r, l.getGameTime() + partiel, lum); else if (g == Geste.PLATEAU) plateau(mc, ps, buf, p, l, partiel, lum); else if (g == Geste.JEU) jeu(ps, buf.getBuffer(RenderType.debugQuads()), p, l.getGameTime(), partiel); else if (g == Geste.QUATRE) quatre(ps, buf.getBuffer(RenderType.lightning()), p); else if (g != Geste.MESSAGE || bit(r, l.getGameTime())) trait(ps, buf.getBuffer(RenderType.lightning()), p, r.getInt(Rayon.TRAIT) / 128f, g); ps.popPose(); }
        }
        buf.endBatch(RenderType.debugQuads()); buf.endBatch(RenderType.lightning());
    }
    /** Le bit qui passe : dix par seconde, le plus fort d'abord. */
    private static boolean bit(CompoundTag r, long t) { String m = r.getString(Rayon.ENVOI); long d = t - r.getLong(Rayon.DEPART); int i = (int) (d / Rayon.LETTRE); return d >= 0 && i < m.length() && (m.charAt(i) >> 7 - (int) (d % Rayon.LETTRE) / 2 & 1) != 0; }
    /** Une croix de deux bandes, un cœur clair dans un halo : visible de tous les côtés. */
    private static void trait(PoseStack ps, VertexConsumer v, Posee p, float long_, Geste g) {
        var m = ps.last().pose(); float z = -p.pose.bion().enMm()[2] / 256f; int[][] c = {{255, 40, 30, 70, 14}, {255, 170, 150, 230, 4}}; if (g == Geste.PORTE) c = new int[][]{{40, 160, 255, 70, 14}, {190, 230, 255, 230, 4}};
        for (int[] k : c) { float w = k[4] / 1024f; for (int a = 0; a < 2; a++) for (int s = 0; s < 2; s++) for (int i = 0; i < 4; i++) { int j = s == 0 ? i : 3 - i; float q = j == 1 || j == 2 ? w : -w, u = j >= 2 ? z - long_ : z; v.addVertex(m, a == 0 ? q : 0, a == 0 ? 0 : q, u).setColor(k[0], k[1], k[2], k[3]); } }
    }
    private static void plateau(Minecraft mc, PoseStack ps, MultiBufferSource buf, Posee p, ClientLevel l, float partiel, int lum) {
        String o = p.reglage.getString(Rayon.OBJET); if (o.isEmpty()) return; ItemStack s = objet(o); if (s.isEmpty()) return; float a = p.on ? (l.getGameTime() % 72000 + partiel) * vitesse(p) : 0;
        ps.translate(0, 0, -p.pose.bion().enMm()[2] / 256f - .02f); ps.mulPose(new Quaternionf().rotationX(-Mth_90)); ps.mulPose(new Quaternionf().rotationY(a)); ps.translate(0, .25f, 0); ps.scale(.72f, .72f, .72f); mc.getItemRenderer().renderStatic(s, ItemDisplayContext.FIXED, lum, OverlayTexture.NO_OVERLAY, ps, buf, l, 0);
    }
    private static final float Mth_90 = (float) (java.lang.Math.PI / 2);
    /** Un tour en huit secondes ; un curseur le ralentit. */ private static float vitesse(Posee p) { return (float) (2 * java.lang.Math.PI / 160) * Affiche.part(p.reglage) / 100f; }
    private static final Map<String, ItemStack> OBJETS = new HashMap<>();
    private static ItemStack objet(String k) { return OBJETS.computeIfAbsent(k, c -> { if (c.startsWith("=")) return CadreBE.objet(c.substring(1)); var id = ResourceLocation.tryParse(c); return id == null ? ItemStack.EMPTY : new ItemStack(BuiltInRegistries.ITEM.get(id)); }); }

    /** Huit petits cubes noirs et leurs vignettes. 152 mm, un quart de tour en huit tours de jeu. */
    private static void rubik(PoseStack ps, VertexConsumer v, CompoundTag r, float t, int lum) {
        byte[] c = Rayon.cube(r); int[] q = r.getIntArray(Rayon.TOURNE); float reste = 0; Vec3i n = Vec3i.ZERO; if (q.length == 4) { long d = (long) q[2] << 32 | q[3] & 0xFFFFFFFFL; float k = (float) (t - d) / 8; if (k >= 0 && k < 1) { n = Direction.from3DDataValue(q[0]).getNormal(); reste = (1 - k * k * (3 - 2 * k)) * Mth_90 * (q[1] == 1 ? 1 : -1); } }
        float ciel = java.lang.Math.max(LightTexture.block(lum), LightTexture.sky(lum) * Minecraft.getInstance().level.getSkyDarken(1)) / 15f, clair = .25f + .75f * ciel, u = 1 / 128f, e = 38.2f * u, h = 36.8f * u; var m = ps.last().pose();
        for (int i = 0; i < 8; i++) { int x = i & 1, y = i >> 1 & 1, z = i >> 2; Vector3f o = new Vector3f((2 * x - 1) * e, (2 * y - 1) * e, (2 * z - 1) * e); Quaternionf w = tour(n, 2 * x - 1, 2 * y - 1, 2 * z - 1, reste); for (Direction d : Direction.values()) carre(v, m, o, d, h, h, 0x101218, clair, w); }
        for (int i = 0; i < 24; i++) { int[] p = Rayon.place(i); carre(v, m, new Vector3f(p[0] * e, p[1] * e, p[2] * e), Direction.from3DDataValue(p[3]), h + .9f * u, 32 * u, Rayon.COULEURS[c[i]], clair, tour(n, p[0], p[1], p[2], reste)); }
    }
    /** Le jeu du nid : la flèche qui se balance, et la balle (ou le cookie) en vol. En mm, x à droite et y en bas pour qui regarde. */
    private static void jeu(PoseStack ps, VertexConsumer v, Posee p, long t, float partiel) {
        ps.scale(-1 / 128f, -1 / 128f, -1 / 128f); ps.translate(0, 0, 9.5f); var m = ps.last().pose(); float[] a = NidJeu.fleche(t + partiel); float x0 = 0, y0 = NidJeu.HAUT + .9f * NidJeu.GRAND, dx = (a[0] - 500) / 500 * NidJeu.LARGE - x0, dy = NidJeu.HAUT + (a[1] - 500) / 500 * NidJeu.GRAND - y0, n = (float) java.lang.Math.hypot(dx, dy);
        for (int i = 1; i < 6; i++) rond(v, m, x0 + dx / n * i * 6, y0 + dy / n * i * 6, 1.5f - i * .15f, 0, 0x5A6484);
        if (NidJeu.lire(p.reglage) instanceof NidJeu.Lancer k && k.vole(t)) { float[] q = k.place(t - k.t() + partiel); float x = (q[0] - 500) / 500 * NidJeu.LARGE, y = NidJeu.HAUT + (q[1] - 500) / 500 * NidJeu.GRAND; if (k.cookie()) { rond(v, m, x, y, 5, 1.6f, 0xC98A4B); for (int i = 0; i < 4; i++) rond(v, m, x + 2.6f * Mth.cos(i * 1.7f), y + 2.6f * Mth.sin(i * 1.7f), .9f, 1.8f, 0x4A2A14); } else { rond(v, m, x, y, 4.4f, 1.6f, 0xE5483C); rond(v, m, x - 1.3f, y - 1.3f, 1.3f, 1.8f, 0xFFC2BA); } }
    }
    private static void rond(VertexConsumer v, Matrix4f m, float x, float y, float r, float z, int c) { for (int i = 0; i < 12; i += 2) { for (int k = 0; k < 4; k++) { float a = Mth.TWO_PI * (i + k - 1) / 12; v.addVertex(m, k == 0 ? x : x + r * Mth.cos(a), k == 0 ? y : y + r * Mth.sin(a), z).setColor(c >> 16 & 255, c >> 8 & 255, c & 255, 255); } } }
    /** Une boîte à quatre dimensions, vue d'ici : la petite est le fond de la quatrième, la grande le devant, et les huit traits entre les deux. Tic y est placé par la même perspective (Nid.pres4). */
    private static void quatre(PoseStack ps, VertexConsumer v, Posee p) {
        boolean plat = p.pose.dir().getAxis() == Direction.Axis.Y; ps.translate(0, 0, -.576f); var m = ps.last().pose(); float[] d = {42 / 128f, (plat ? 40 : 44) / 128f, (plat ? 44 : 40) / 128f}; Vector3f[] s = new Vector3f[16]; for (int i = 0; i < 16; i++) { float k = (float) Nid.pres4((i >> 3) * 1000); s[i] = new Vector3f(((i & 1) * 2 - 1) * d[0] * k, ((i >> 1 & 1) * 2 - 1) * d[1] * k, ((i >> 2 & 1) * 2 - 1) * d[2] * k); }
        for (int i = 0; i < 16; i++) for (int b = 0; b < 4; b++) if ((i >> b & 1) == 0) arete(v, m, s[i], s[i | 1 << b], b == 3 ? 0x7A4BFF : (i >> 3) == 0 ? 0x40D0E2 : 0x9ADFFF);
    }
    private static void arete(VertexConsumer v, Matrix4f m, Vector3f a, Vector3f b, int c) { Vector3f d = new Vector3f(b).sub(a).normalize(), u = java.lang.Math.abs(d.y) < .9f ? new Vector3f(0, 1, 0) : new Vector3f(1, 0, 0), w = new Vector3f(d).cross(u).normalize(.006f); u = new Vector3f(d).cross(w).normalize(.006f); for (Vector3f e : new Vector3f[]{w, u}) for (int s = -1; s <= 1; s += 2) { Vector3f q = new Vector3f(e).mul(s); for (Vector3f z : new Vector3f[]{new Vector3f(a).sub(q), new Vector3f(a).add(q), new Vector3f(b).add(q), new Vector3f(b).sub(q)}) v.addVertex(m, z.x, z.y, z.z).setColor(c >> 16 & 255, c >> 8 & 255, c & 255, 150); } }
    private static Quaternionf tour(Vec3i n, int x, int y, int z, float a) { return a == 0 || x * n.getX() + y * n.getY() + z * n.getZ() != 1 ? null : new Quaternionf().rotationAxis(a, n.getX(), n.getY(), n.getZ()); }
    private static void carre(VertexConsumer v, Matrix4f m, Vector3f o, Direction d, float loin, float r, int c, float clair, Quaternionf w) {
        Vector3f n = d.step(), a = d.getAxis() == Direction.Axis.Y ? new Vector3f(1, 0, 0) : new Vector3f(0, 1, 0), b = new Vector3f(n).cross(a); float k = clair * (d == Direction.UP ? 1 : d == Direction.DOWN ? .6f : d.getAxis() == Direction.Axis.Z ? .88f : .76f); int[][] s = {{-1, -1}, {1, -1}, {1, 1}, {-1, 1}};
        for (int[] q : s) { Vector3f p = new Vector3f(o).fma(loin, n).fma(q[0] * r, a).fma(q[1] * r, b); if (w != null) w.transform(p); v.addVertex(m, p.x, p.y, p.z).setColor((int) ((c >> 16 & 255) * k), (int) ((c >> 8 & 255) * k), (int) ((c & 255) * k), 255); }
    }
    private Rayons() {}
}
