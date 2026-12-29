package nexus.client;

import com.mojang.blaze3d.vertex.*;
import com.mojang.math.Axis;
import java.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.renderer.*;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.entity.*;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.*;
import net.minecraft.world.inventory.InventoryMenu;
import net.neoforged.neoforge.network.PacketDistributor;
import net.minecraft.world.phys.Vec3;
import nexus.*;

/** Les portes, les voyageurs et l'écran de la tablette. */
public final class Voyages {
    public static void lieux(Reseau.Lieux l) { if (l.sorte().equals("faille")) { Failles.lieux(l); return; } Minecraft mc = Minecraft.getInstance(); if (mc.screen instanceof Ecran e) e.recevoir(l); else mc.setScreen(new Ecran(l)); }

    /** Où aller : la liste des dimensions, puis les coordonnées si on veut un endroit précis. */
    static class Ecran extends Ecrans.Base {
        Reseau.Lieux v; int choix = -1, haut0; EditBox cx, cy, cz; private long recu = System.currentTimeMillis();
        Ecran(Reseau.Lieux v) { super("Où aller", 300, 196); this.v = v; premier(); }
        private void premier() { if (choix < 0 || choix >= v.liste().size() || !v.liste().get(choix).ok()) { choix = -1; for (int i = 0; i < v.liste().size() && choix < 0; i++) if (v.liste().get(i).ok()) choix = i; } }
        void recevoir(Reseau.Lieux l) { v = l; recu = System.currentTimeMillis(); premier(); }
        @Override protected void init() {
            String x = cx != null ? cx.getValue() : "" + minecraft.player.getBlockX(), y = cy != null ? cy.getValue() : "", z = cz != null ? cz.getValue() : "" + minecraft.player.getBlockZ(); super.init();
            cx = champ(gx + 200, gy + 44, 88, x); cy = champ(gx + 200, gy + 74, 88, y); cz = champ(gx + 200, gy + 104, 88, z);
        }
        @Override public boolean mouseScrolled(double a, double b, double h, double d) { haut0 = Mth.clamp(haut0 - (int) Math.signum(d), 0, Math.max(0, v.liste().size() - 6)); return true; }
        @Override void dessin(GuiGraphics g, int mx, int my) {
            serre(g, titre(), gx + 10, gy + 9, 280, Ecrans.CLAIR);
            for (int i = 0; i < 6 && i + haut0 < v.liste().size(); i++) {
                int k = i + haut0, y = gy + 28 + i * 26; var l = v.liste().get(k); boolean s = l.ok() && mx >= gx + 8 && mx < gx + 186 && my >= y && my < y + 24;
                g.fill(gx + 8, y, gx + 186, y + 24, s ? Ecrans.SURVOL : Ecrans.CARTE); g.renderOutline(gx + 8, y, 178, 24, k == choix ? Ecrans.VIF : Ecrans.TRAIT);
                serre(g, l.nom(), gx + 14, y + 4, 166, l.ok() ? Ecrans.CLAIR : 0xFF4A5470); if (l.ok() && l.poids() > 0) { String p = Poids.nom(l.poids()); g.drawString(net.minecraft.client.Minecraft.getInstance().font, p, gx + 180 - net.minecraft.client.Minecraft.getInstance().font.width(p), y + 14, l.poids() == 1 ? 0xFF6BCB77 : l.poids() == 2 ? 0xFFFFC46B : 0xFFFF6A5C, false); } serre(g, l.ok() ? l.univers2() : l.univers2() + " · fermé", gx + 14, y + 14, l.poids() > 0 ? 130 : 166, l.ok() ? Ecrans.GRIS : 0xFF4A5470);
                if (l.ok()) zones.add(new Zone(gx + 8, y, 178, 24, () -> choix = k));
            }
            t(g, "X", gx + 200, gy + 33, Ecrans.GRIS); t(g, "Y (vide : surface)", gx + 200, gy + 63, Ecrans.GRIS); t(g, "Z", gx + 200, gy + 93, Ecrans.GRIS);
            Integer x = nombre(cx), y = cy.getValue().isEmpty() ? Integer.valueOf((int) Adresse.SURFACE) : nombre(cy), z = nombre(cz); boolean ok = choix >= 0 && x != null && y != null && z != null;
            Adresse a = !ok ? null : new Adresse(v.liste().get(choix).univers(), v.liste().get(choix).dimension(), x + .5, y, z + .5, ""); agir(g, mx, my, a);
            if (!v.mot().isEmpty()) serre(g, v.mot(), gx + 10, gy + haut - 12, 280, Ecrans.VIF);
        }
        String titre() { return "Tablette · où aller ?"; }
        void agir(GuiGraphics g, int mx, int my, Adresse a) { bouton(g, mx, my, gx + 200, gy + 130, 88, 20, "Ouvrir", a != null, true, () -> { PacketDistributor.sendToServer(new Reseau.Ouvrir(a)); if (v.mot().isEmpty()) onClose(); else v = new Reseau.Lieux(v.sorte(), v.liste(), ""); }); }
    }

    public static void telecommande(CubionTuyau c) { Minecraft.getInstance().setScreen(new Telecommande(c)); }
    /** Les ordres du vrai programme (a r g d s), pour un cubion sur tuyau. */
    static final class Telecommande extends Ecrans.Base {
        private final CubionTuyau c; /** Une pièce à régler dedans : une tête d'impression. */ private nexus.Pose regler;
        Telecommande(CubionTuyau c) { super("Télécommande", 176, 124); for (Posee p : c.contenu()) if (p.pose.bion() != null && p.pose.bion().venue() && p.pose.bion().bouton()) { regler = p.pose; haut = 146; break; } this.c = c; }
        /** En bas, sans assombrir : on le regarde rouler. */
        @Override protected void init() { super.init(); gy = height - haut - 26; }
        @Override public void renderBackground(GuiGraphics g, int mx, int my, float p) { g.fill(gx, gy, gx + larg, gy + haut, Ecrans.NUIT); g.renderOutline(gx, gy, larg, haut, Ecrans.TRAIT); g.fill(gx, gy, gx + larg, gy + 1, Ecrans.VIF); }
        @Override public void tick() { if (c.isRemoved() || minecraft.player.distanceToSqr(c) > 400) onClose(); }
        private void touche(GuiGraphics g, int mx, int my, int x, int y, String t, char q, boolean on) { bouton(g, mx, my, gx + x, gy + y, 50, 24, t, c.roule() || q == 'm', on, () -> { PacketDistributor.sendToServer(new Reseau.Telecommande(c.getId(), q)); if (q == 'm') onClose(); }); }
        @Override void dessin(GuiGraphics g, int mx, int my) {
            t(g, "Cubion sur tuyau", gx + 10, gy + 9, Ecrans.CLAIR); int m = c.marche(), r = c.tourne();
            touche(g, mx, my, 63, 26, "Avance", 'a', m > 0); touche(g, mx, my, 9, 53, "◀ Tourne", 'g', r < 0); touche(g, mx, my, 63, 53, "Stop", 's', false); touche(g, mx, my, 117, 53, "Tourne ▶", 'd', r > 0); touche(g, mx, my, 63, 80, "Recule", 'r', m < 0); touche(g, mx, my, 117, 80, "Monter", 'm', false);
            if (regler != null) bouton(g, mx, my, gx + 9, gy + 120, 158, 18, court(regler.bion().nom(), 150), true, false, () -> Impression.ouvrir(c, regler));
            if (!c.roule()) t(g, c.face(0) == 0 && c.face(1) == 0 ? "Il lui faut deux faces tuyau, A et B" : c.face(0) == c.face(1) ? "Deux faces pareilles : il faut A et B" : "Il manque la face " + (c.face(0) + c.face(1) == 1 ? "B" : "A"), gx + 10, gy + 110, Ecrans.VIF);
        }
    }
    public static void pupitre(Reseau.PortailVu v) { Minecraft mc = Minecraft.getInstance(); if (mc.screen instanceof Pupitre p && p.p.pos().equals(v.pos())) p.recevoir(v); else if (mc.screen == null) mc.setScreen(new Pupitre(v)); }
    /** Le même choix que la tablette, avec la réserve du portail, ce qu'il coûte et combien de temps il tient. */
    static final class Pupitre extends Ecran {
        private Reseau.PortailVu p; private int age;
        Pupitre(Reseau.PortailVu p) { super(new Reseau.Lieux(Acces.SIMPLE, p.liste(), p.mot())); this.p = p; haut = 226; for (int i = 0; i < v.liste().size(); i++) if (v.liste().get(i).ok() && vise(v.liste().get(i))) { choix = i; haut0 = Math.max(0, Math.min(i, v.liste().size() - 6)); } }
        /** C'est la destination déjà choisie, ou la dernière. */
        private boolean vise(Reseau.Lieu l) { Adresse a = p.choisi(); return a.dimension().equals(l.dimension()) && (a.univers().equals(l.univers()) || a.ici() && l.univers().isEmpty()); }
        @Override protected void init() { boolean neuf = cx == null; super.init(); if (neuf && !p.choisi().univers().equals("?")) { cx.setValue("" + (int) Math.floor(p.choisi().x())); if (p.choisi().y() > Adresse.SURFACE + 1) cy.setValue("" + (int) p.choisi().y()); cz.setValue("" + (int) Math.floor(p.choisi().z())); } }
        private boolean pareil(Adresse a) { Adresse c = p.choisi(); return choix >= 0 && choix < v.liste().size() && vise(v.liste().get(choix)) && Math.abs(a.x() - c.x()) < 1 && Math.abs(a.z() - c.z()) < 1 && Math.abs(a.y() - c.y()) < 1; }
        void recevoir(Reseau.PortailVu n) { p = n; recevoir(new Reseau.Lieux(Acces.SIMPLE, n.liste(), n.mot())); }
        private void geste(int q, Adresse a) { PacketDistributor.sendToServer(new Reseau.PortailGeste(p.pos(), q, a)); }
        private static final Adresse RIEN = new Adresse("", "x", 0, 0, 0, "");
        @Override public void tick() { if (++age % 20 == 0) geste(0, RIEN); }
        @Override String titre() { return switch (p.etat()) { case 3 -> "Portail · ouvert vers " + p.vers(); case 2 -> "Portail · prépare " + p.vers(); case 1 -> "Portail · se charge pour " + p.vers(); default -> "Portail · vers où ?"; }; }
        @Override void agir(GuiGraphics g, int mx, int my, Adresse a) {
            int y = gy + haut - 34, w = 178; boolean plein = p.energie() >= p.reserve() - 2;
            if (p.ouvert()) bouton(g, mx, my, gx + 200, gy + 130, 88, 20, "Fermer", true, true, () -> geste(2, RIEN)); else if (p.etat() > 0 && (a == null || pareil(a))) bouton(g, mx, my, gx + 200, gy + 130, 88, 20, "Annuler", true, false, () -> geste(2, RIEN)); else bouton(g, mx, my, gx + 200, gy + 130, 88, 20, p.etat() > 0 ? "Changer" : plein ? "Ouvrir" : "Charger", a != null, true, () -> geste(1, a));
            int prix = p.ouvert() ? p.prend() : a == null ? 0 : a.ici() || a.univers().isEmpty() ? p.ici() : p.ailleurs();
            int tient = p.ouvert() || a == null || a.ici() || a.univers().isEmpty() ? p.tientIci() : p.tientLoin(); if ((p.ouvert() || a != null && prix <= p.libre()) && tient != 0) t(g, tient < 0 ? "tient longtemps" : "tient " + Electricite.duree(tient), gx + 200, gy + 178, tient >= 0 && tient < 120 ? Electricite.Panneau.ROUGE : Ecrans.GRIS);
            if (prix > 0) { t(g, "Tenir ouvert", gx + 200, gy + 156, Ecrans.GRIS); t(g, Electricite.watts(prix), gx + 200, gy + 167, p.ouvert() || prix <= p.libre() ? Ecrans.CLAIR : Electricite.Panneau.ROUGE); }
            // la réserve, un segment par bloc du cadre
            int N = p.crans(), k = p.ouvert() ? N : (int) ((long) N * p.energie() / Math.max(1, p.reserve())); for (int i = 0; i < N; i++) g.fill(gx + 8 + i * w / N, y, gx + 7 + (i + 1) * w / N, y + 7, p.faible() ? Electricite.Panneau.ROUGE : i < k ? 0xFF28B5C8 : Ecrans.CARTE);
            String s = p.faible() && p.ouvert() ? "Le courant manque · se ferme dans " + p.tientIci() + " s" : p.ouvert() ? "Ouvert" : p.faible() ? 100L * p.energie() / p.reserve() + " % · pas de courant : un câble sur le cadre, ou une face batterie" : p.etat() == 0 ? plein ? "Chargé · choisis où il mène" : 100L * p.energie() / p.reserve() + " % · choisis où il mène, il se charge ensuite" : plein ? "Chargé · prépare l'autre côté" : p.prend() > 0 ? 100L * p.energie() / p.reserve() + " % · s'ouvre dans " + Electricite.duree((p.reserve() - p.energie()) / (double) p.prend()) : 100L * p.energie() / p.reserve() + " % · rien en trop sur le réseau"; serre(g, s, gx + 8, y + 11, 280, Ecrans.GRIS);
        }
    }

    /** Un tourbillon de lumière, plat, vu des deux côtés ; dans un cadre : Passages. Tout est calculé, aucune image. */
    static final class PorteVue extends EntityRenderer<Porte> {
        PorteVue(EntityRendererProvider.Context c) { super(c); shadowRadius = 0; }
        @Override public ResourceLocation getTextureLocation(Porte p) { return InventoryMenu.BLOCK_ATLAS; }
        /** L'endroit que montre la porte qu'on est en train de dessiner (Immersive Portals), ou null. */
        private static final java.lang.invoke.MethodHandle OU = ou();
        private static java.lang.invoke.MethodHandle ou() {
            if (net.neoforged.fml.ModList.get().isLoaded("immersive_portals_core")) try {
                var l = java.lang.invoke.MethodHandles.publicLookup(); Class<?> r = Class.forName("qouteall.imm_ptl.core.render.context_management.PortalRendering"), p = Class.forName("qouteall.imm_ptl.core.portal.Portal");
                var rend = l.findStatic(r, "isRendering", java.lang.invoke.MethodType.methodType(boolean.class)); var dest = java.lang.invoke.MethodHandles.filterReturnValue(l.findStatic(r, "getRenderingPortal", java.lang.invoke.MethodType.methodType(p)), l.findVirtual(p, "getDestPos", java.lang.invoke.MethodType.methodType(Vec3.class)));
                return java.lang.invoke.MethodHandles.guardWithTest(rend, dest, java.lang.invoke.MethodHandles.constant(Vec3.class, null));
            } catch (ReflectiveOperationException e) { com.mojang.logging.LogUtils.getLogger().warn("Immersive Portals a changé : le double d'une porte se verra", e); }
            return null;
        }
        /** À travers une porte, son double est exactement dans le cadre : il ne se dessine pas. */
        @Override public boolean shouldRender(Porte p, net.minecraft.client.renderer.culling.Frustum f, double x, double y, double z) {
            if (OU != null) try { Vec3 v = (Vec3) OU.invokeExact(); if (v != null && Math.abs(v.x - p.getX()) < .1 && Math.abs(v.z - p.getZ()) < .1 && v.y > p.getY() && v.y < p.getY() + Math.max(2.6, 8)) return false; } catch (Throwable t) { throw new IllegalStateException(t); }
            if (Ailleurs.bout(p)) return false;
            return super.shouldRender(p, f, x, y, z);
        }
        @Override protected boolean shouldShowName(Porte p) { return !p.grande() && !p.faille() && entityRenderDispatcher.distanceToSqr(p) < 64; }
        @Override protected float getShadowRadius(Porte p) { return 0; }
        @Override public void render(Porte e, float yaw, float p, PoseStack ps, MultiBufferSource b, int l) {
            float k = Mth.lerp(p, e.tailleAvant, e.taille), t = (e.tickCount + p) / 20; if (k < .01f) return; if (e.faille()) { Failles.vue(e, ps, b, t); return; } boolean tab = e.sorte().equals(Acces.TABLETTE);
            int[] c = tab ? new int[]{0x2B1A5E, 0x8F6BFF, 0xE9DFFF} : new int[]{0x062B3A, 0x28B5C8, 0xD8FBFF};
            ps.pushPose(); ps.translate(0, e.milieu(), 0); ps.mulPose(Axis.YP.rotationDegrees(-e.getYRot())); if (e.grande() && Ailleurs.apres(e)) { ps.popPose(); return; } if (e.grande()) { Passages.rectangle(e, k, t, ps, b, getFont(), Math.sqrt(entityRenderDispatcher.distanceToSqr(e))); ps.popPose(); return; } ps.scale(.82f * k, 1.24f * k, 1);
            var m = ps.last(); VertexConsumer v = b.getBuffer(RenderType.debugQuads()); int S = 40, A = 9;
            if (!e.prepare() && !Vues.voit(e)) for (int a = 0; a < A; a++) for (int s = 0; s < S; s++) {
                float r0 = a / (float) A, r1 = (a + 1f) / A;
                point(v, m, r0, s, S, t, c); point(v, m, r1, s, S, t, c); point(v, m, r1, s + 1, S, t, c); point(v, m, r0, s + 1, S, t, c);
            }
            VertexConsumer h = b.getBuffer(RenderType.lightning());
            for (int s = 0; s < S; s++) for (int f = 0; f < 2; f++) for (int q = 0; q < 2; q++) {
                float r0 = f == 0 ? .95f : 1.02f, r1 = f == 0 ? 1.02f : 1.22f, a0 = f == 0 ? .9f : .45f, a1 = f == 0 ? .9f : 0; int s0 = q == 0 ? s : s + 1, s1 = q == 0 ? s + 1 : s;
                halo(h, m, r0, s0, S, t, c[2], a0); halo(h, m, r1, s0, S, t, c[1], a1); halo(h, m, r1, s1, S, t, c[1], a1); halo(h, m, r0, s1, S, t, c[2], a0);
            }
            ps.popPose(); super.render(e, yaw, p, ps, b, LightTexture.FULL_BRIGHT);
        }
        /** Le tourbillon, plein : il cache ce qui se prépare derrière (Voile), puis se dissipe. */
        static void voile(float k, float t, PoseStack ps, VertexConsumer v, float alpha, boolean tab) {
            int[] c = tab ? new int[]{0x2B1A5E, 0x8F6BFF, 0xE9DFFF} : new int[]{0x062B3A, 0x28B5C8, 0xD8FBFF}; ps.scale(.82f * k, 1.24f * k, 1); var m = ps.last(); int S = 40, A = 9, o = (int) (255 * alpha);
            for (int a = 0; a < A; a++) for (int s = 0; s < S; s++) { float r0 = a / (float) A, r1 = (a + 1f) / A; point(v, m, r0, s, S, t, c, o); point(v, m, r1, s, S, t, c, o); point(v, m, r1, s + 1, S, t, c, o); point(v, m, r0, s + 1, S, t, c, o); }
        }
        private static void point(VertexConsumer v, PoseStack.Pose m, float r, int s, int S, float t, int[] c) { point(v, m, r, s, S, t, c, (int) (235 - 60 * (1 - r))); }
        private static void point(VertexConsumer v, PoseStack.Pose m, float r, int s, int S, float t, int[] c, int opaque) {
            float a = (s % S) * Mth.TWO_PI / S, o = .5f + .5f * Mth.sin(a * 3 + r * 9 - t * 2.4f), n = .5f + .5f * Mth.sin(a * 5 - r * 14 + t * 1.7f), f = Mth.clamp(o * n * 1.3f * (.35f + r) + r * r * r * .7f, 0, 1);
            int x = f < .6f ? melange(c[0], c[1], f / .6f) : melange(c[1], c[2], (f - .6f) / .4f);
            v.addVertex(m, Mth.cos(a) * r, Mth.sin(a) * r, 0).setColor(x >> 16 & 255, x >> 8 & 255, x & 255, opaque);
        }
        private static void halo(VertexConsumer v, PoseStack.Pose m, float r, int s, int S, float t, int c, float a) { float w = (s % S) * Mth.TWO_PI / S, q = r * (1 + .025f * Mth.sin(w * 6 + t * 3)); v.addVertex(m, Mth.cos(w) * q, Mth.sin(w) * q, 0).setColor(c >> 16 & 255, c >> 8 & 255, c & 255, (int) (a * 255)); }
        private static int melange(int a, int b, float f) { int o = 0; for (int i = 0; i < 24; i += 8) o |= (int) Mth.lerp(f, a >> i & 255, b >> i & 255) << i; return o; }
    }

    /** Le voyageur a l'air de ce qu'il était : on dessine son mob d'origine, ou ses boîtes. */
    static final class CorpsVu extends EntityRenderer<Corps> {
        CorpsVu(EntityRendererProvider.Context c) { super(c); shadowRadius = .3f; }
        @Override public ResourceLocation getTextureLocation(Corps c) { return InventoryMenu.BLOCK_ATLAS; }
        @SuppressWarnings({"unchecked", "rawtypes"}) @Override public void render(Corps c, float yaw, float p, PoseStack ps, MultiBufferSource b0, int l) {
            MultiBufferSource b = Shaders.avec(b0, c.id()); String cle = c.id() + c.allure().hashCode();
            if (!cle.equals(c.modeleDe)) { c.modeleDe = cle; c.modele = null; EntityType.by(c.allure()).ifPresent(t -> { try { Entity e = t.create(c.level()); if (e != null) { e.load(c.allure()); e.setCustomName(null); c.modele = e; } } catch (RuntimeException x) { com.mojang.logging.LogUtils.getLogger().warn("Apparence de {} illisible", c.id(), x); } }); }
            if (c.modele instanceof Entity e) {
                e.setPos(c.position()); e.xo = c.xo; e.yo = c.yo; e.zo = c.zo; e.xOld = c.xOld; e.yOld = c.yOld; e.zOld = c.zOld; e.setYRot(c.getYRot()); e.yRotO = c.yRotO; e.setXRot(c.getXRot()); e.xRotO = c.xRotO; e.tickCount = c.tickCount; e.setOnGround(c.onGround());
                if (e instanceof LivingEntity v) { v.yBodyRot = c.yBodyRot; v.yBodyRotO = c.yBodyRotO; v.yHeadRot = c.yHeadRot; v.yHeadRotO = c.yHeadRotO; v.hurtTime = c.hurtTime; v.deathTime = c.deathTime; }
                ((EntityRenderer) entityRenderDispatcher.getRenderer(e)).render(e, yaw, p, ps, b, l);
            } else {
                String id = c.id(); var q = Boites.quads(Catalogue.bion(id) != null ? id : "", c.getTarget() != null); if (q == null) return; var f = Catalogue.bion(id); float k = 128 / 1024f, marche = Mth.sin((c.tickCount + p) * .6f) * Math.min(1, c.walkAnimation.speed(p));
                ps.pushPose(); ps.mulPose(Axis.YP.rotationDegrees(180 - Mth.rotLerp(p, c.yBodyRotO, c.yBodyRot))); ps.translate(0, f.taille().get(1) / 2048f + Math.abs(marche) * .06f, 0); ps.mulPose(Axis.ZP.rotationDegrees(marche * 5)); ps.scale(k, k, k);
                VertexConsumer v = b.getBuffer(RenderType.entityCutout(InventoryMenu.BLOCK_ATLAS)); int o = LivingEntityRenderer.getOverlayCoords(c, 0);
                for (BakedQuad x : q) v.putBulkData(ps.last(), x, 1, 1, 1, 1, x.isShade() ? l : LightTexture.FULL_BRIGHT, o, true); ps.popPose();
            }
            super.render(c, yaw, p, ps, b0, l);
        }
    }
    private Voyages() {}
}
