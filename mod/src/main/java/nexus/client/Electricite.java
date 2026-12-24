package nexus.client;

import com.mojang.blaze3d.vertex.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.*;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.texture.*;
import net.minecraft.core.*;
import net.minecraft.util.Mth;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.*;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import nexus.*;

/** Les câbles dessinés, le bout qu'on tire, et le panneau d'un réseau. */
public final class Electricite {
    /** Un câble pend un peu ; chaque machine dessine sa moitié, donc il se voit même si l'autre bout est loin. */
    private static final int SEG = 7; private static final float R = .016f;
    private static Vec3 point(Vec3 a, Vec3 b, double t) { double l = a.distanceTo(b); return a.lerp(b, t).add(0, -4 * t * (1 - t) * Math.min(1.6, .012 * l * l + .02 * l), 0); }
    /** Il pend jusqu'au sol, pas dedans : entre deux bions posés, il traîne dessus. droit : le même point si le câble était tendu. */
    private static Vec3 pose(Level l, Vec3 droit, Vec3 q) {
        for (BlockPos.MutableBlockPos c = BlockPos.containing(droit).mutable(); c.getY() >= Math.floor(q.y - R); c.move(net.minecraft.core.Direction.DOWN)) {
            var e = l.getBlockState(c); if (e.isAir() || e.getBlock() instanceof CadreBlock) continue; var f = e.getCollisionShape(l, c); double haut = f.isEmpty() ? -1e9 : c.getY() + f.max(net.minecraft.core.Direction.Axis.Y) + R;
            if (haut > q.y && haut - R <= droit.y) return new Vec3(q.x, Math.min(haut, droit.y), q.z);
        }
        return q;
    }
    static void cable(PoseStack ps, VertexConsumer v, Level l, Vec3 o, Vec3 a, Vec3 b, double fin, int c) { cable(ps, v, l, o, a, b, fin, c, R); }
    static void cable(PoseStack ps, VertexConsumer v, Level l, Vec3 o, Vec3 a, Vec3 b, double fin, int c, float rayon) {
        TextureAtlasSprite s = NexusClient.image("blanc"); float u = s.getU(.5f), w = s.getV(.5f); var m = ps.last();
        Vec3 dir = b.subtract(a).normalize(), cote = Math.abs(dir.y) > .95 ? new Vec3(1, 0, 0) : dir.cross(new Vec3(0, 1, 0)).normalize(), haut = cote.cross(dir).normalize(); Vec3[] k = {cote.add(haut), haut.subtract(cote), cote.add(haut).reverse(), cote.subtract(haut)};
        int n = Math.max(2, (int) Math.min(SEG * 2, a.distanceTo(b) * fin + 2)); Vec3 p = a;
        for (int i = 1; i <= n; i++) {
            Vec3 q = pose(l, a.lerp(b, fin * i / n), point(a, b, fin * i / n)); int lum = LevelRenderer.getLightColor(l, BlockPos.containing(q));
            for (int f = 0; f < 4; f++) {
                Vec3 x = k[f].scale(rayon), y = k[(f + 1) % 4].scale(rayon), nn = x.add(y).normalize(); float ombre = .7f + .3f * (float) nn.y;
                int cc = 0xFF000000 | (int) ((c >> 16 & 255) * ombre) << 16 | (int) ((c >> 8 & 255) * ombre) << 8 | (int) ((c & 255) * ombre);
                for (Vec3 z : new Vec3[]{p.add(x), q.add(x), q.add(y), p.add(y)}) { Vec3 r = z.subtract(o); v.addVertex(m, (float) r.x, (float) r.y, (float) r.z).setColor(cc).setUv(u, w).setOverlay(OverlayTexture.NO_OVERLAY).setLight(lum).setNormal(m, (float) nn.x, (float) nn.y, (float) nn.z); }
            }
            p = q;
        }
    }
    static RenderType matiere() { return RenderType.entityCutoutNoCull(InventoryMenu.BLOCK_ATLAS); }
    static class Cables implements BlockEntityRenderer<ElecBE> {
        @Override public void render(ElecBE e, float p, PoseStack ps, MultiBufferSource b, int l, int o) {
            if (e.liens.isEmpty() || e.getLevel() == null) return; Vec3 a = e.genre().attache(e.getBlockPos()), z = Vec3.atLowerCornerOf(e.getBlockPos()); VertexConsumer v = b.getBuffer(matiere());
            for (var x : e.liens) { boolean monte = x.genre() == Courant.Genre.CADRE; Vec3 la = monte ? Courant.attache(e.getLevel(), x.pos(), x.n()) : null; cable(ps, v, e.getLevel(), z, a, la != null ? la : x.genre().attache(x.pos()), monte ? 1 : .5, 0x23262F); }   // le câble entier vient d'ici, sauf entre deux bions secteur
        }
        @Override public int getViewDistance() { return 128; }
        @Override public AABB getRenderBoundingBox(ElecBE e) { AABB r = new AABB(e.getBlockPos()).expandTowards(0, 1, 0); for (var x : e.liens) r = r.minmax(new AABB(x.pos()).expandTowards(0, 1, 0)); return r.expandTowards(0, -2, 0); }
    }
    /** Les blocs de pièces d'où partent des câbles vers un autre bion secteur : chacun dessine sa moitié. */
    private static final java.util.Set<CadreBE> SUIVIS = java.util.Collections.newSetFromMap(new java.util.WeakHashMap<>());
    public static void suivre(CadreBE b) { SUIVIS.add(b); } static void quitter() { SUIVIS.removeIf(Bascule::reste); }
    private static void entreBions(RenderLevelStageEvent e, Minecraft mc) {
        if (SUIVIS.isEmpty()) return; SUIVIS.removeIf(b -> b.isRemoved() || b.cables.isEmpty()); Vec3 cam = e.getCamera().getPosition(); var buf = mc.renderBuffers().bufferSource(); VertexConsumer v = null;
        for (CadreBE b : SUIVIS) { if (b.getLevel() != mc.level || b.getBlockPos().distToCenterSqr(cam) > 128 * 128) continue; for (var c : b.cables) { Vec3 a = b.borne(c.de()); if (a == null) continue; Vec3 z = Courant.attache(mc.level, c.vers().pos(), c.vers().n()); if (z == null) z = c.vers().genre().attache(c.vers().pos()); if (v == null) v = buf.getBuffer(matiere()); cable(e.getPoseStack(), v, mc.level, cam, a, z, .5, 0x23262F); } }
        if (v != null) buf.endBatch(matiere());
    }
    /** Le bout qu'on tient : orange s'il peut arriver là, rouge si c'est trop loin. */
    static void bout(RenderLevelStageEvent e) {
        if (e.getStage() != RenderLevelStageEvent.Stage.AFTER_BLOCK_ENTITIES) return; Minecraft mc = Minecraft.getInstance(); if (mc.player == null || mc.level == null) return; entreBions(e, mc); Cordons.dessiner(e, mc);
        ItemStack s = mc.player.getMainHandItem().getItem() instanceof CableItem ? mc.player.getMainHandItem() : mc.player.getOffhandItem(); GlobalPos d = s.get(Registre.DEBUT.get());
        if (d == null || d.dimension() != mc.level.dimension() ) return; Vec3 de = Courant.attache(mc.level, d.pos(), s.getOrDefault(Registre.DEBUT_N.get(), 0)); if (de == null) return;
        float t = e.getPartialTick().getGameTimeDeltaPartialTick(false); Vec3 a = de, cam = e.getCamera().getPosition(), b;
        Vec3 la = null; if (mc.hitResult instanceof BlockHitResult h && h.getType() == HitResult.Type.BLOCK) { BlockPos q = PoteauHaut.pied(mc.level, h.getBlockPos()); la = Courant.attache(mc.level, q, mc.level.getBlockEntity(q) instanceof CadreBE k ? k.borneVers(h.getLocation().subtract(Vec3.atLowerCornerOf(q))) : 0); }
        if (la != null && !la.equals(de)) b = la;
        else b = mc.player.getEyePosition(t).add(mc.player.getViewVector(t).scale(.9)).add(0, -.35, 0);
        if (a.distanceTo(b) < .05) return; var buf = mc.renderBuffers().bufferSource();
        cable(e.getPoseStack(), buf.getBuffer(matiere()), mc.level, cam, a, b, 1, a.distanceTo(b) > Courant.LONG ? 0xFF4040 : 0xFF9A3D); buf.endBatch(matiere());
    }

    public static void vu(Reseau.CourantVu v) { Minecraft mc = Minecraft.getInstance(); if (mc.screen instanceof Panneau p && p.v.pos().equals(v.pos()) && p.v.n() == v.n()) p.v = v; else if (mc.screen == null) mc.setScreen(new Panneau(v)); }
    static String watts(int w) { return w >= 10_000 ? String.format(java.util.Locale.FRENCH, "%.1f kW", w / 1000.) : w + " W"; }
    static String duree(double s) { return s < 60 ? (int) s + " s" : s < 3600 ? (int) (s / 60) + " min" : s < 360_000 ? (int) (s / 3600) + " h " + (int) (s % 3600 / 60) : "plus de 100 h"; }
    static class Panneau extends Ecrans.Base {
        static final int BLEU = 0xFF5CB8E6, ROUGE = 0xFFE65C5C; Reseau.CourantVu v; int age;
        Panneau(Reseau.CourantVu v) { super("Réseau électrique", 236, 176); this.v = v; }
        /** Relu une fois par seconde, seulement tant que le panneau est ouvert. */
        @Override public void tick() { if (++age % 20 == 0) PacketDistributor.sendToServer(new Reseau.CourantGeste(v.pos(), v.n(), 0)); }
        private void geste(int q) { PacketDistributor.sendToServer(new Reseau.CourantGeste(v.pos(), v.n(), q)); }
        @Override void dessin(GuiGraphics g, int mx, int my) {
            var k = Courant.Genre.de(v.genre()); String etat = v.etat() == 1 ? "Disjoncté" : v.etat() == 2 ? "Rien ne produit" : v.etat() == 3 ? "Coupé par son interrupteur" : "Sous tension";
            t(g, "Réseau électrique", gx + 10, gy + 9, Ecrans.CLAIR); droite(g, etat, gx + larg - 10, gy + 9, v.etat() == 1 ? ROUGE : v.etat() >= 2 ? Ecrans.GRIS : Ecrans.VERT);
            chiffre(g, 10, "Produit", v.produit(), Ecrans.VIF); chiffre(g, 84, "Demandé", v.demande(), BLEU); chiffre(g, 158, "Possible", v.capacite(), Ecrans.GRIS);
            courbe(g, gx + 10, gy + 52, larg - 20, 58);
            int y = gy + 116;
            t(g, v.machines() + (v.machines() > 1 ? " machines alimentées" : " machine alimentée").replace("alimentée", v.etat() == 0 ? "alimentée" : "à l'arrêt").replace("arrêts", "arrêt"), gx + 10, y, Ecrans.GRIS);
            if (v.pilesMax() > 0) {
                String s = v.charge() > 0 ? "pleines dans " + duree((v.pilesMax() - v.piles()) / (double) v.charge()) : v.charge() < 0 ? "vides dans " + duree(v.piles() / (double) -v.charge()) : "au repos";
                t(g, "Batteries " + 100L * v.piles() / v.pilesMax() + " % · " + s, gx + 10, y + 12, Ecrans.GRIS);
            }
            if (k == Courant.Genre.GENERATEUR) t(g, v.energie() < 1 ? "Vide : clique avec du charbon, du bois…" : "Combustible " + (v.flux() > 0 ? "pour " + duree(v.energie() / (double) v.flux()) : "au repos") + " · " + watts(v.flux()), gx + 10, y + 24, v.energie() < 1 ? Ecrans.VIF : Ecrans.GRIS);
            if (v.etat() == 1) bouton(g, mx, my, gx + 10, gy + haut - 24, 90, 17, "Réarmer", v.demande() <= v.capacite(), true, () -> geste(1));
            if (v.etat() == 1 && v.demande() > v.capacite()) t(g, "Il manque " + watts(v.demande() - v.capacite()), gx + 108, gy + haut - 19, ROUGE);
            else if (k == Courant.Genre.GENERATEUR || k == Courant.Genre.INTERRUPTEUR) bouton(g, mx, my, gx + larg - 90, gy + haut - 24, 80, 17, v.coupe() ? "Allumer" : "Éteindre", true, false, () -> geste(2));
        }
        private void chiffre(GuiGraphics g, int x, String n, int w, int c) { g.fill(gx + x, gy + 26, gx + x + 2, gy + 46, c); t(g, n, gx + x + 6, gy + 26, Ecrans.GRIS); t(g, watts(w), gx + x + 6, gy + 37, Ecrans.CLAIR); }
        /** Les cinq dernières minutes, en marches : la valeur ne bouge qu'aux vrais changements. */
        private void courbe(GuiGraphics g, int x, int y, int l, int h) {
            g.fill(x, y, x + l, y + h, Ecrans.CARTE); int max = 10; for (var p : v.histoire()) max = Math.max(max, Math.max(p.capacite(), Math.max(p.demande(), p.produit()))); double e = (h - 6) / (double) max; long d = v.t() - 6000;
            for (int serie = 0; serie < 3; serie++) {
                int c = serie == 0 ? 0xFF4A5470 : serie == 1 ? Ecrans.VIF : BLEU, avant = -1, i = 0; var q = v.histoire();
                for (int px = 0; px < l; px++) {
                    long t = d + 6000L * (px + 1) / l; while (i + 1 < q.size() && q.get(i + 1).t() <= t) i++; if (q.isEmpty() || q.get(i).t() > t) continue;
                    var p = q.get(i); int yy = y + h - 3 - (int) ((serie == 0 ? p.capacite() : serie == 1 ? p.produit() : p.demande()) * e); g.fill(x + px, avant < 0 ? yy : Math.min(avant, yy), x + px + 1, (avant < 0 ? yy : Math.max(avant, yy)) + 1, c); avant = yy;
                }
            }
            t(g, "5 min", x + 3, y + 3, 0xFF4A5470);
        }
    }
    private Electricite() {}
}
