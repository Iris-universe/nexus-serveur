package nexus.client;

import com.mojang.blaze3d.vertex.*;
import java.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.*;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.*;
import net.minecraft.nbt.*;
import net.minecraft.util.Mth;
import net.minecraft.world.item.*;
import net.minecraft.world.phys.*;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import nexus.*;
import org.joml.*;

/** Une ligne de fabrication vue par le joueur : ses bras, ses têtes et tout ce qui avance, dessinés d'après la dernière nouvelle du serveur (Chaine). Et l'écran de la régie. */
public final class Lignes {
    private record Charge(int sorte, int teinte, String id, Vec3 de, long debut, long fin) { static Charge de(CompoundTag t) { return new Charge(t.getInt("s"), t.getInt("c"), t.getString("id"), Chaine.point(t, "p"), t.getLong("d"), t.getLong("f")); } }
    private record Corps(BlockPos pos, Pose pose) { Vec3 milieu() { return pose.boite().getCenter().add(Vec3.atLowerCornerOf(pos)); } double haut() { return pose.boite().maxY + pos.getY(); } double bas() { return pose.boite().minY + pos.getY(); } }
    private record Poste(int sorte, Vec3 p, List<Corps> corps, List<Charge> file, Charge en, long debut, long fin) {}
    private static final class Vue {
        final BlockPos pos; final Pose pose; final long h, t; final boolean marche; final int etat; final Tapis tapis; final List<AABB> convoyeurs = new ArrayList<>(); final List<Poste> postes = new ArrayList<>(); final List<Charge> partis = new ArrayList<>(); final Vec3 sort; final ItemStack manque; final List<Posee> dedans; final String cage; final ItemStack ensemble;
        Vue(Reseau.ChaineVue m) {
            CompoundTag v = m.v(); var r = Minecraft.getInstance().level.registryAccess(); pos = m.pos(); pose = m.pose(); h = v.getLong("h"); t = v.getLong("t"); marche = v.getBoolean("m"); etat = v.getInt("etat"); sort = Chaine.point(v, "sort"); manque = ItemStack.parseOptional(r, v.getCompound("manque")); ItemStack f = ItemStack.parseOptional(r, v.getCompound("fini")); dedans = Paquet.contenu(Paquet.de(f)); ensemble = f.is(Registre.ENSEMBLE.get()) ? f : ItemStack.EMPTY; cage = f.getItem() instanceof BionItem i ? i.id(f) : "";
            for (Tag g : v.getList("tapis", Tag.TAG_COMPOUND)) convoyeurs.add(new AABB(Chaine.point((CompoundTag) g, "a"), Chaine.point((CompoundTag) g, "b"))); tapis = new Tapis(convoyeurs); for (Tag g : v.getList("partis", Tag.TAG_COMPOUND)) partis.add(Charge.de((CompoundTag) g));
            for (Tag g : v.getList("postes", Tag.TAG_COMPOUND)) { CompoundTag x = (CompoundTag) g; List<Corps> c = new ArrayList<>(); for (Tag k : x.getList("corps", Tag.TAG_COMPOUND)) { Posee q = Posee.de((CompoundTag) k); if (q != null && q.pose.bion() != null) c.add(new Corps(BlockPos.of(((CompoundTag) k).getLong("bloc")), q.pose)); } List<Charge> l = new ArrayList<>(); for (Tag k : x.getList("file", Tag.TAG_COMPOUND)) l.add(Charge.de((CompoundTag) k)); if (!c.isEmpty()) postes.add(new Poste(x.getInt("s"), Chaine.point(x, "p"), c, l, x.contains("en") ? Charge.de(x.getCompound("en")) : null, x.getLong("d"), x.getLong("f"))); }
        }
        double heure(long jeu, float partiel) { return marche ? h + java.lang.Math.max(0, jeu - t) + partiel : h; }
    }
    private static final Map<String, Vue> VUES = new HashMap<>();
    static void quitter() { VUES.clear(); }
    public static void vue(Reseau.ChaineVue m) {
        Minecraft mc = Minecraft.getInstance(); if (mc.level == null) return; if (m.quoi() == 0) { String k = m.pos().asLong() + " " + m.pose(); if (m.v().isEmpty()) VUES.remove(k); else VUES.put(k, new Vue(m)); return; }
        if (mc.screen instanceof Ecran e && e.v.pos().equals(m.pos()) && e.v.pose().equals(m.pose())) e.recevoir(m); else if (m.quoi() == 2) mc.setScreen(new Ecran(m));
    }

    // --- dans le monde -------------------------------------------------------------------------------------------------------------------------
    static final int[] ETATS = {0x4A5470, 0x46BE78, 0xEBA03C, 0x3C9AE0, 0xE25C3E};
    /** Une pièce entière, posée sur ce point, tournée de `tour`. */
    private static void objet(VertexConsumer v, PoseStack ps, Vue w, String id, int teinte, Vec3 p, float tour, int l) {
        if (id.isEmpty() && !w.ensemble.isEmpty()) { ps.pushPose(); ps.translate(p.x, p.y + .11f, p.z); ps.mulPose(new Quaternionf().rotationY(tour)); ps.scale(.3f, .3f, .3f); ps.translate(-.5f, -.5f, -.5f); quads(v, ps, Minecraft.getInstance().getItemRenderer().getModel(w.ensemble, null, null, 0).getQuads(null, null, net.minecraft.util.RandomSource.create(1)), l); ps.popPose(); return; }
        var b = Catalogue.bion(id); if (b == null) return; ps.pushPose(); ps.translate(p.x, p.y + b.enMm()[1] / 2048f, p.z); ps.mulPose(new Quaternionf().rotationY(tour)); ps.scale(.125f, .125f, .125f); quads(v, ps, CadreModele.teindre(CadreModele.bruts(id), teinte, id.equals("cubion")), l);
        if (id.equals(w.cage)) { int[] m = b.boiteMm(); for (Posee q : w.dedans) { Vec3 c = q.pose.boite().getCenter().scale(8).subtract(m[0] / 256.0, m[1] / 256.0, m[2] / 256.0); ps.pushPose(); ps.translate(c.x, c.y, c.z); ps.mulPose(Rot.q(q.pose.rot())); quads(v, ps, CadreModele.bruts(q.pose.id()), l); ps.popPose(); } } ps.popPose();
    }
    private static void quads(VertexConsumer v, PoseStack ps, List<net.minecraft.client.renderer.block.model.BakedQuad> q, int l) { float[] o = {.55f, 1, .85f, .85f, .7f, .7f}; for (var k : q) { float f = o[k.getDirection().ordinal()]; v.putBulkData(ps.last(), k, f, f, f, 1, l, OverlayTexture.NO_OVERLAY); } }
    /** Une barre de a à b. */
    private static void barre(VertexConsumer v, PoseStack ps, Vec3 a, Vec3 b, float e, int c, int l) { Vector3f d = b.subtract(a).toVector3f(); float n = d.length(); if (n < 1e-4) return; ps.pushPose(); ps.translate(a.x, a.y, a.z); ps.mulPose(new Quaternionf().rotationTo(new Vector3f(0, 1, 0), d.div(n))); Impression.boite(v, ps.last(), -e, 0, -e, e, n, e, c, l); ps.popPose(); }
    private static void cube(VertexConsumer v, PoseStack ps, Vec3 p, float r, int c, int l) { ps.pushPose(); ps.translate(p.x, p.y, p.z); Impression.boite(v, ps.last(), -r, -r, -r, r, r, r, c, l); ps.popPose(); }
    private static void machine(VertexConsumer v, PoseStack ps, Corps c, Vec3 d, boolean mobile, int l) { Vec3 m = c.milieu().add(d); ps.pushPose(); ps.translate(m.x, m.y, m.z); ps.mulPose(Rot.q(c.pose.rot())); Impression.piece(v, ps.last(), c.pose.id(), -1, mobile, l); ps.popPose(); }

    /** Le bras : une épaule sur son socle, un coude, et l'outil au bout. */
    private static void bras(VertexConsumer v, PoseStack ps, Corps c, Vec3 cible, int outil, boolean chaud, int l) {
        Vec3 e = new Vec3(c.milieu().x, c.haut() - .006, c.milieu().z), poignet = cible.add(0, .045, 0), d = poignet.subtract(e); double n = d.length(), L = java.lang.Math.max(.085, n * .56), h = java.lang.Math.sqrt(java.lang.Math.max(0, L * L - n * n / 4)); Vec3 u = n < 1e-4 ? new Vec3(1, 0, 0) : d.scale(1 / n), plat = new Vec3(0, 1, 0).subtract(u.scale(u.y)); if (plat.lengthSqr() < 1e-6) plat = new Vec3(1, 0, 0); Vec3 coude = e.add(d.scale(.5)).add(plat.normalize().scale(h));
        cube(v, ps, e, .017f, 0x3A3F52, l); barre(v, ps, e, coude, .011f, 0xDFE4F0, l); cube(v, ps, coude, .015f, 0xE07A2C, l); barre(v, ps, coude, poignet, .009f, 0xDFE4F0, l); cube(v, ps, poignet, .011f, 0x3A3F52, l); barre(v, ps, poignet, cible, .004f, outil, chaud ? LightTexture.FULL_BRIGHT : l);
    }
    static void dessin(RenderLevelStageEvent e) {
        if (e.getStage() != RenderLevelStageEvent.Stage.AFTER_BLOCK_ENTITIES || VUES.isEmpty()) return; Minecraft mc = Minecraft.getInstance(); if (mc.level == null) { VUES.clear(); return; } Vec3 cam = e.getCamera().getPosition(); PoseStack ps = e.getPoseStack(); var buf = mc.renderBuffers().bufferSource(); boolean un = false; float partiel = e.getPartialTick().getGameTimeDeltaPartialTick(false);
        for (var it = VUES.values().iterator(); it.hasNext(); ) {
            Vue w = it.next(); double loin = Vec3.atCenterOf(w.pos).distanceToSqr(cam); if (loin > 80 * 80) { if (!mc.level.isLoaded(w.pos)) it.remove(); continue; } if (!(mc.level.getBlockEntity(w.pos) instanceof CadreBE b) || b.trouver(w.pose) == null) continue; AABB zone = new AABB(w.pos); for (Poste p : w.postes) zone = zone.minmax(new AABB(p.p, p.p).inflate(1)); if (!e.getFrustum().isVisible(zone)) continue;
            un = true; double T = w.heure(mc.level.getGameTime(), partiel); ps.pushPose(); ps.translate(-cam.x, -cam.y, -cam.z); ligne(mc, w, T, ps, buf, loin < 40 * 40); ps.popPose();
        }
        if (un) buf.endBatch(RenderType.cutout());
    }
    private static void ligne(Minecraft mc, Vue w, double T, PoseStack ps, MultiBufferSource buf, boolean pres) {
        VertexConsumer v = buf.getBuffer(RenderType.cutout()); boolean vif = w.etat == 1;
        for (AABB b : w.convoyeurs) if (pres) { int l = LevelRenderer.getLightColor(mc.level, BlockPos.containing(b.getCenter()).above(0)); boolean x = b.getXsize() >= b.getZsize(); double n = x ? b.getXsize() : b.getZsize(), d = vif ? T / 40 % .064 : 0; for (double k = d; k < n - .01; k += .064) { double a = (x ? b.minX : b.minZ) + k, c = java.lang.Math.min(a + .012, x ? b.maxX : b.maxZ); ps.pushPose(); if (x) Impression.boite(v, move(ps, a, b.maxY, b.minZ + .016), 0, 0, 0, (float) (c - a), .0012f, (float) (b.getZsize() - .032), 0x4A5470, l); else Impression.boite(v, move(ps, b.minX + .016, b.maxY, a), 0, 0, 0, (float) (b.getXsize() - .032), .0012f, (float) (c - a), 0x4A5470, l); ps.popPose(); } }
        AABB r = w.pose.boite().move(w.pos); double pulse = w.etat == 1 ? 1 : .55 + .45 * java.lang.Math.sin(mc.level.getGameTime() / 6.0); int ec = ETATS[w.etat]; if (w.etat > 1) ec = CadreModele.melange(0xFFFFFF, sombre(ec, (float) pulse)); ps.pushPose(); Impression.boite(v, move(ps, r.minX + .006, r.maxY, r.minZ + .006), 0, 0, 0, (float) r.getXsize() - .012f, .003f, (float) r.getZsize() - .012f, ec, LightTexture.FULL_BRIGHT); ps.popPose();
        for (Poste p : w.postes) {
            int l = LevelRenderer.getLightColor(mc.level, BlockPos.containing(p.p.add(0, .05, 0))); float k = p.en == null ? 0 : (float) Mth.clamp((T - p.debut) / java.lang.Math.max(1, p.fin - p.debut), 0, 1); boolean fait = p.en != null && k < 1 && w.marche; Vec3 cible;
            if (p.sorte < 2) {
                Corps tete = p.corps.get(0); double hauteur = 0; int[] m = null; if (p.en != null && Catalogue.bion(p.en.id) != null) { m = Catalogue.bion(p.en.id).enMm(); hauteur = m[1] / 1024.0 * (p.sorte == 0 ? k : 1); if (p.sorte == 0 && k < 1) monter(v, ps, p.en, p.p, hauteur * 1024, l); else if (p.sorte == 0) objet(v, ps, w, p.en.id, p.en.teinte, p.p, 0, l); else graver(v, ps, p.en, p.p, k, l); }
                Vec3 d = Vec3.ZERO; if (fait && m != null) { double a = T * (p.sorte == 0 ? .55 : .3), x = m[0] / 2048.0 * .92, z = m[2] / 2048.0 * .92, s = a % 4; double[] c = s < 1 ? new double[]{2 * s - 1, -1} : s < 2 ? new double[]{1, 2 * s - 3} : s < 3 ? new double[]{5 - 2 * s, 1} : new double[]{-1, 7 - 2 * s}; if (p.sorte == 1) { c[0] = java.lang.Math.sin(a * 1.7); c[1] = 2 * k - 1; } d = new Vec3(p.p.x + c[0] * x - tete.milieu().x, p.p.y + hauteur - tete.bas(), p.p.z + c[1] * z - tete.milieu().z); }
                machine(v, ps, tete, d, false, l); machine(v, ps, tete, d, true, l); if (p.corps.size() > 1) { Corps q = p.corps.get(1); Vector3f o = Rot.q(q.pose.rot()).conjugate().transform(d.toVector3f()); Vec3 haut = new Vec3(Rot.q(q.pose.rot()).transform(new Vector3f(0, o.y, 0))), large = new Vec3(Rot.q(q.pose.rot()).transform(new Vector3f(0, o.y, o.z))); machine(v, ps, q, haut, false, l); machine(v, ps, q, large, true, l); }
            } else {
                Corps c = p.corps.get(0); machine(v, ps, c, Vec3.ZERO, false, l); machine(v, ps, c, Vec3.ZERO, true, l); double h = 0, lx = .02, lz = .02; if (p.en != null) { var bion = Catalogue.bion(p.en.id); if (bion != null) { int[] m = bion.enMm(); h = m[1] / 1024.0; lx = m[0] / 2048.0 * .8; lz = m[2] / 2048.0 * .8; } }
                int geste = (int) (T / (p.sorte == 2 ? 8 : 14)); float g = (float) (T / (p.sorte == 2 ? 8 : 14) - geste); Vec3 repos = new Vec3(c.milieu().x, c.haut() + .05, c.milieu().z).lerp(new Vec3(p.p.x, c.haut() + .05, p.p.z), .6);
                if (p.en != null) { if (p.sorte == 3 && k < 1) assembler(v, ps, w, p, k, l); else objet(v, ps, w, p.en.id, p.en.teinte, p.p, 0, l); }
                if (!fait) cible = repos; else if (p.sorte == 2) { Vec3 a = point(p.p, h, lx, lz, geste), b = point(p.p, h, lx, lz, geste + 1); float s = Mth.clamp(g * 3 - 2, 0, 1); cible = a.lerp(b, s).add(0, .02 * Mth.sin(s * Mth.PI), 0); if (g < .6f && pres) for (int i = 0; i < 3; i++) { float y = g + i * .16f; cube(v, ps, a.add(.004 * Mth.sin(i * 2 + geste), .01 + y * .06, .004 * Mth.cos(geste + i)), .003f * (1.3f - y), 0xC9CFDC, l); } }
                else if (p.sorte == 3) { Vec3 a = repos.lerp(p.p, -.35).add(0, -.03, 0), b = p.p.add(0, h * k + .01, 0); float s = .5f - .5f * Mth.cos(g * Mth.TWO_PI); cible = a.lerp(b, s).add(0, .04 * Mth.sin(s * Mth.PI), 0); }
                else cible = p.p.add(0, h + .002 + .03 * java.lang.Math.abs(Mth.cos((float) T * .16f)), 0);
                bras(v, ps, c, cible, p.sorte == 2 ? 0xFF8A2A : p.sorte == 4 ? 0x40D0E2 : 0x8F98B4, fait && p.sorte != 3, l); if (p.sorte == 4 && fait && cible.y - p.p.y - h < .006) cube(v, ps, cible, .006f, 0x46BE78, LightTexture.FULL_BRIGHT);
            }
            int rang = 0; for (Charge c : p.file) { var ch = w.tapis.chemin(c.de, p.p); double n = Tapis.longueur(ch), f = Mth.clamp((T - c.debut) / java.lang.Math.max(1, c.fin - c.debut), 0, 1); double fin = n - (p.en != null || rang > 0 ? java.lang.Math.min(n * .8, .075 * (rang + (p.en != null ? 1 : 0))) : 0); rang++; marcher(v, ps, w, c, ch, n, java.lang.Math.min(f * n, fin), l); }
        }
        for (Charge c : w.partis) { double f = (T - c.debut) / java.lang.Math.max(1, c.fin - c.debut); if (f >= 1) continue; var ch = w.tapis.chemin(c.de, w.sort); double n = Tapis.longueur(ch); marcher(v, ps, w, c, ch, n, java.lang.Math.max(0, f) * n, LevelRenderer.getLightColor(mc.level, BlockPos.containing(c.de))); }
        if (w.etat == 2 && !w.manque.isEmpty() && pres) { ps.pushPose(); ps.translate((r.minX + r.maxX) / 2, r.maxY + .11 + .012 * java.lang.Math.sin(mc.level.getGameTime() / 8.0), (r.minZ + r.maxZ) / 2); ps.mulPose(new Quaternionf().rotationY(mc.level.getGameTime() % 360 * .05f)); ps.scale(.16f, .16f, .16f); mc.getItemRenderer().renderStatic(w.manque, ItemDisplayContext.FIXED, LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY, ps, buf, mc.level, 0); ps.popPose(); }
    }
    private static PoseStack.Pose move(PoseStack ps, double x, double y, double z) { ps.translate(x, y, z); return ps.last(); }
    private static int sombre(int c, float k) { return (int) ((c >> 16 & 255) * k) << 16 | (int) ((c >> 8 & 255) * k) << 8 | (int) ((c & 255) * k); }
    private static Vec3 point(Vec3 p, double h, double lx, double lz, int n) { return p.add(lx * Mth.sin(n * 2.4f), h * .6, lz * Mth.cos(n * 3.9f)); }
    /** Il quitte la machine en l'air, puis se laisse porter. */
    private static void marcher(VertexConsumer v, PoseStack ps, Vue w, Charge c, List<Vec3> ch, double n, double d, int l) { Vec3 p = Tapis.a(ch, d); double e = ch.size() == 2 ? .08 * java.lang.Math.sin(java.lang.Math.PI * d / java.lang.Math.max(1e-6, n)) : 0; objet(v, ps, w, c.id, c.teinte, p.add(0, .001 + e, 0), 0, l); }
    /** La coque sort couche par couche. */
    private static void monter(VertexConsumer v, PoseStack ps, Charge c, Vec3 p, double h, int l) {
        float[][] b = Boites.brutes(c.id); if (b == null) return; int[] m = Catalogue.bion(c.id).enMm(); ps.pushPose(); ps.translate(p.x - m[0] / 2048.0, p.y, p.z - m[2] / 2048.0); for (float[] x : b) if (x[1] < h) Impression.boite(v, ps.last(), x[0] / 1024, x[1] / 1024, x[2] / 1024, x[3] / 1024, (float) java.lang.Math.min(x[4], h) / 1024, x[5] / 1024, x[7] == 2 && c.teinte >= 0 ? CadreModele.melange((int) x[6], c.teinte) : (int) x[6], l); ps.popPose();
    }
    /** La plaque de cuivre, et le circuit qui la remplace du fond vers l'avant. */
    private static void graver(VertexConsumer v, PoseStack ps, Charge c, Vec3 p, float k, int l) {
        float[][] b = Boites.brutes(c.id); var x = Circuit.de(c.id); if (b == null || x == null) return; int[] m = Catalogue.bion(c.id).enMm(); float z = m[2] * k; ps.pushPose(); ps.translate(p.x - m[0] / 2048.0, p.y, p.z - m[2] / 2048.0); for (float[] q : b) if (q[2] < z) Impression.boite(v, ps.last(), q[0] / 1024, q[1] / 1024, q[2] / 1024, q[3] / 1024, q[4] / 1024, java.lang.Math.min(q[5], z) / 1024, (int) q[6], l);
        List<Circuit.Plaque> t = new ArrayList<>(); for (var q : x.dessin(false, false)) if (q.c()[1] < z) t.add(q); Soudage.cuivre(v, ps.last(), t, 0, 0, 0, 1e9f, l); Impression.boite(v, ps.last(), 0, 0, z / 1024, m[0] / 1024f, m[1] / 1024f, m[2] / 1024f, 0xD68E4E, l); ps.popPose();
    }
    /** Un bion se remplit ; un cubion reçoit ses pièces une par une. */
    private static void assembler(VertexConsumer v, PoseStack ps, Vue w, Poste p, float k, int l) {
        if (p.en.id.isEmpty()) { float s = .3f + .7f * k; ps.pushPose(); ps.translate(p.p.x, p.p.y, p.p.z); ps.scale(s, s, s); objet(v, ps, w, "", -1, Vec3.ZERO, 0, l); ps.popPose(); return; }
        var b = Catalogue.bion(p.en.id); if (b == null) return; int[] m = b.boiteMm(); if (!p.en.id.equals(w.cage) || w.dedans.isEmpty()) { float s = .55f + .45f * java.lang.Math.min(1, k * 1.2f); ps.pushPose(); ps.translate(p.p.x, p.p.y, p.p.z); ps.scale(1, s, 1); objet(v, ps, w, p.en.id, p.en.teinte, Vec3.ZERO, 0, l); ps.popPose(); return; }
        ps.pushPose(); ps.translate(p.p.x, p.p.y + m[1] / 2048f, p.p.z); ps.scale(.125f, .125f, .125f); quads(v, ps, CadreModele.bruts(p.en.id), l); int n = w.dedans.size(); for (int i = 0; i < n; i++) { float a = Mth.clamp(k * (n + 1) - i, 0, 1); if (a <= 0) break; Posee q = w.dedans.get(i); Vec3 c = q.pose.boite().getCenter().scale(8).subtract(m[0] / 256.0, m[1] / 256.0, m[2] / 256.0); ps.pushPose(); ps.translate(c.x, c.y + (1 - a) * .6, c.z); ps.mulPose(Rot.q(q.pose.rot())); quads(v, ps, CadreModele.bruts(q.pose.id()), l); ps.popPose(); } ps.popPose();
    }

    // --- l'écran de la régie --------------------------------------------------------------------------------------------------------------------------
    static final class Ecran extends Ecrans.Base {
        private static final String[] NOMS = {"Imprimer", "Graver", "Braser", "Assembler", "Essayer"}, OUTILS = {"une tête sous un portique, avec son plateau", "une fraise sous un portique, avec son plateau", "un bras près d'un fer", "un bras seul", "un bras près d'une prise de test"};
        Reseau.ChaineVue v; private int age, haut0, choix = -1; private ItemStack fini = ItemStack.EMPTY; private final List<ItemStack> sortie = new ArrayList<>(), besoin = new ArrayList<>();
        Ecran(Reseau.ChaineVue v) { super("Ligne de fabrication", 0, 0); recevoir(v); }
        @Override protected void init() { larg = java.lang.Math.min(width - 8, 420); haut = java.lang.Math.min(height - 8, 236); super.init(); }
        void recevoir(Reseau.ChaineVue n) { v = n; var r = Minecraft.getInstance().level.registryAccess(); CompoundTag t = v.v(); fini = ItemStack.parseOptional(r, t.getCompound("fini")); sortie.clear(); for (Tag g : t.getList("sortie", Tag.TAG_COMPOUND)) sortie.add(ItemStack.parseOptional(r, (CompoundTag) g)); besoin.clear(); for (Tag g : t.getList("besoin", Tag.TAG_COMPOUND)) besoin.add(ItemStack.parseOptional(r, ((CompoundTag) g).getCompound("o"))); }
        private void geste(int q, int n) { PacketDistributor.sendToServer(new Reseau.ChaineGeste(v.pos(), v.pose(), q, n)); }
        @Override public void tick() { if (++age % 10 == 0) geste(0, 0); }
        @Override public boolean mouseScrolled(double x, double y, double dx, double dy) { haut0 -= (int) java.lang.Math.signum(dy); return true; }
        private static String nombre(double d) { return d >= 10 ? "" + java.lang.Math.round(d) : String.format(Locale.FRENCH, "%.1f", d); }
        @Override void dessin(GuiGraphics g, int mx, int my) {
            CompoundTag t = v.v(); boolean pret = t.getBoolean("pret"); String etat = t.getString("etat"), mot = t.getString("mot"); t(g, "Ligne de fabrication", gx + 10, gy + 9, Ecrans.CLAIR); droite(g, etat.isEmpty() ? "● En marche" : court(etat, larg - 140), gx + larg - 10, gy + 9, etat.isEmpty() ? Ecrans.VERT : pret ? Ecrans.VIF : Ecrans.GRIS); if (!pret) { choisir(g, mx, my, t, mot); return; }
            // le bion qui sort, et à quel rythme
            g.renderItem(fini, gx + 12, gy + 26); t(g, court(t.getString("nom"), 190), gx + 34, gy + 26, Ecrans.CLAIR); double d = t.getDouble("debit"); t(g, d > 0 ? nombre(d) + " par minute · " + t.getLong("faits") + (t.getLong("faits") > 1 ? " faits" : " fait") : t.getLong("faits") + (t.getLong("faits") > 1 ? " faits" : " fait"), gx + 34, gy + 37, Ecrans.GRIS);
            bouton(g, mx, my, gx + larg - 110, gy + 27, 100, 17, "Changer de modèle", true, false, () -> geste(4, 0)); if (t.getInt("circuits") > 0) { String c = t.getString("circuit"); bouton(g, mx, my, gx + larg - 234, gy + 27, 118, 17, court(c.isEmpty() ? "Soudé avec des fils" : c, 110), true, false, () -> geste(5, 0)); }
            // les postes : le plus lent donne le rythme
            ListTag e = t.getList("etapes", Tag.TAG_COMPOUND); int n = java.lang.Math.max(1, e.size()), L = (larg - 20 - 6 * (n - 1)) / n, y = gy + 54; double max = 0; for (Tag k : e) max = java.lang.Math.max(max, ((CompoundTag) k).getDouble("d")); String aide = "";
            for (int i = 0; i < e.size(); i++) { CompoundTag k = e.getCompound(i); int x = gx + 10 + i * (L + 6), s = k.getInt("s"), nb = k.getInt("n"); boolean lent = k.getBoolean("g") && e.size() > 1, non = nb == 0; g.fill(x, y, x + L, y + 46, Ecrans.CARTE); g.renderOutline(x, y, L, 46, lent ? Ecrans.VIF : Ecrans.TRAIT); if (i > 0) t(g, "›", x - 5, y + 18, Ecrans.GRIS); t(g, NOMS[s], x + 6, y + 6, non ? Ecrans.GRIS : Ecrans.CLAIR); droite(g, non ? "" : "× " + nb, x + L - 6, y + 6, Ecrans.GRIS);
                double f = k.getDouble("d"); t(g, non ? s >= 3 ? "manque" : "à fournir" : nombre(f) + "/min", x + 6, y + 18, non ? s >= 3 ? Antennes.ROUGE : Ecrans.GRIS : lent ? Ecrans.VIF : Ecrans.GRIS); if (lent) droite(g, "le plus lent", x + L - 6, y + 34, Ecrans.VIF); int B = L - 12; if (!non) { g.fill(x + 6, y + 29, x + 6 + B, y + 31, Ecrans.TRAIT); g.fill(x + 6, y + 29, x + 6 + B * k.getInt("o") / nb, y + 31, Ecrans.VERT); if (!lent) t(g, k.getInt("o") + " au travail", x + 6, y + 34, Ecrans.GRIS); }
                if (mx >= x && mx < x + L && my >= y && my < y + 46) aide = NOMS[s] + " : " + OUTILS[s]; }
            // ce qu'il lui faut
            int M = larg * 58 / 100, y0 = gy + 108, h = haut - 108 - 34, rangs = h / 18; t(g, "En stock / pour un exemplaire", gx + 10, y0, Ecrans.GRIS); ListTag b = t.getList("besoin", Tag.TAG_COMPOUND); int col = 2, W = (M - 16) / col, lignes = (b.size() + 1) / 2; haut0 = java.lang.Math.clamp(haut0, 0, java.lang.Math.max(0, lignes - rangs + 1));
            for (int i = haut0 * 2; i < b.size() && i / 2 - haut0 < rangs - 1 + 0; i++) { CompoundTag k = b.getCompound(i); int x = gx + 10 + i % 2 * W, yy = y0 + 12 + (i / 2 - haut0) * 18, a = k.getInt("a"), q = k.getInt("b"), u = k.getInt("u"); g.renderItem(besoin.get(i), x, yy); String s = u == 2 ? "" + a / 10 : "" + a; t(g, court(k.getString("nom"), W - 26), x + 20, yy, Ecrans.CLAIR); t(g, s + " / " + (u == 1 ? q + " g" : u == 2 ? q / 10 + "," + q % 10 + " g" : "" + q), x + 20, yy + 9, a >= q ? Ecrans.GRIS : Antennes.ROUGE); }
            if (lignes > rangs - 1) t(g, "▾", gx + M - 8, y0, Ecrans.GRIS); g.fill(gx + M, y0, gx + M + 1, gy + haut - 34, Ecrans.TRAIT);
            // ce qui est sorti
            int x0 = gx + M + 10, par = java.lang.Math.max(1, (larg - M - 18) / 18); t(g, "Sortie · " + sortie.size() + "/" + t.getInt("piles"), x0, y0, Ecrans.GRIS); for (int i = 0; i < sortie.size() && i / par < rangs - 1; i++) { int x = x0 + i % par * 18, yy = y0 + 12 + i / par * 18; g.renderItem(sortie.get(i), x, yy); g.renderItemDecorations(font, sortie.get(i), x, yy); if (mx >= x && mx < x + 17 && my >= yy && my < yy + 17) aide = sortie.get(i).getHoverName().getString(); }
            int bas = gy + haut - 26; bouton(g, mx, my, gx + 10, bas, 120, 18, "Verser mon sac", true, true, () -> geste(2, 0)); bouton(g, mx, my, gx + larg - 110, bas, 100, 18, "Tout prendre", !sortie.isEmpty(), true, () -> geste(3, 0)); String s = !mot.isEmpty() ? mot : aide; t(g, court(s, larg - 250), gx + 136, bas + 5, mot.isEmpty() ? Ecrans.GRIS : Antennes.ROUGE);
        }
        private void choisir(GuiGraphics g, int mx, int my, CompoundTag t, String mot) {
            ListTag l = t.getList("sac", Tag.TAG_COMPOUND); int rangs = (haut - 74) / 21; haut0 = java.lang.Math.clamp(haut0, 0, java.lang.Math.max(0, l.size() - rangs)); t(g, l.isEmpty() ? "Prends sur toi un plan, un bion ou un cubion garni : elle refera le même." : "Lequel refaire ? Il reste à toi, elle le copie.", gx + 10, gy + 26, Ecrans.GRIS);
            for (int i = 0; i < rangs && i + haut0 < l.size(); i++) { CompoundTag k = l.getCompound(i + haut0); int n = k.getInt("i"), y = gy + 40 + i * 21; ItemStack s = minecraft.player.getInventory().items.get(n); String non = k.getString("non"); boolean la = mx >= gx + 10 && mx < gx + larg - 10 && my >= y && my < y + 20; g.fill(gx + 10, y, gx + larg - 10, y + 20, la && non.isEmpty() ? Ecrans.SURVOL : Ecrans.CARTE); g.renderItem(s, gx + 14, y + 2); t(g, court(s.getHoverName().getString(), 190), gx + 36, y + 6, non.isEmpty() ? Ecrans.CLAIR : Ecrans.GRIS); if (!non.isEmpty()) droite(g, court(non, larg - 250), gx + larg - 16, y + 6, Ecrans.GRIS); else zones.add(new Zone(gx + 10, y, larg - 20, 20, () -> geste(1, n))); }
            int bas = gy + haut - 26; if (!sortie.isEmpty()) bouton(g, mx, my, gx + larg - 110, bas, 100, 18, "Tout prendre", true, true, () -> geste(3, 0)); t(g, court(mot, larg - 130), gx + 10, bas + 5, Antennes.ROUGE);
        }
    }
    private Lignes() {}
}
