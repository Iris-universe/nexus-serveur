package nexus.client;

import com.mojang.blaze3d.platform.Lighting;
import com.mojang.blaze3d.vertex.PoseStack;
import java.util.*;
import net.minecraft.client.gui.*;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.core.Direction;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.item.*;
import net.neoforged.neoforge.network.PacketDistributor;
import nexus.*;
import org.joml.Quaternionf;

/** Un bion ou un cubion dans les mains, en grand : on le tourne à la souris, il se cale droit, et il se reposera comme on l'a laissé. */
public class GrosPlan extends Screen {
    private ItemStack objet; private final BionItem bion; private final List<int[]> zones = new ArrayList<>();
    /** Du monde vers l'écran : le joueur regarde le fond de l'écran. */
    private final Quaternionf camera;
    private final Quaternionf q; private Quaternionf cible;
    private float zoom = 1, ouverture; private int haut;
    GrosPlan(ItemStack s) {
        super(Component.empty()); objet = s; bion = (BionItem) s.getItem();
        var j = net.minecraft.client.Minecraft.getInstance().player;
        camera = Rot.q(Rot.de(j.getDirection())).invert();
        q = Rot.q(bion.bion(objet).plaque() ? Rot.de(j.getDirection().getOpposite()) : Grille.orientation(s, j)); cible = new Quaternionf(q);
    }
    @Override public boolean isPauseScreen() { return false; }
    @Override public void renderBackground(GuiGraphics g, int mx, int my, float p) { g.fillGradient(0, 0, width, height, 0x60080A14, 0xA0080A14); }
    @Override public void render(GuiGraphics g, int mx, int my, float p) {
        super.render(g, mx, my, p); ItemStack la = minecraft.player.getMainHandItem(); if (la.getItem() == bion && bion.bion(la) != null) objet = la; else { onClose(); return; }
        ouverture = Mth.lerp(.25f, ouverture, 1); if (!isDragging()) q.slerp(cible, .3f);
        float t = Math.min(width, height) * .62f * zoom * (.6f + .4f * ouverture);
        PoseStack ps = g.pose(); ps.pushPose(); ps.translate(width / 2f, height * .42f, 300); ps.scale(t, -t, t);
        ps.mulPose(new Quaternionf().rotationXYZ(.38f, -.45f, 0)); ps.mulPose(camera); ps.mulPose(q);
        Lighting.setupFor3DItems();
        var r = minecraft.getItemRenderer();
        r.render(objet, ItemDisplayContext.NONE, false, ps, g.bufferSource(), LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY, r.getModel(objet, minecraft.level, minecraft.player, 0));
        g.flush(); ps.popPose();
        var b = bion.bion(objet); int y = height - 88;
        g.drawCenteredString(font, Component.literal(b.nom()).withColor(b.couleur()).append(Component.literal("  " + b.mm() + " mm · " + b.etatEnClair()).withColor(Ecrans.GRIS)), width / 2, y, -1);
        Map<String, Integer> n = new LinkedHashMap<>(); for (Posee o : Paquet.contenu(Paquet.de(objet))) n.merge(o.pose.bion().nom(), 1, Integer::sum);
        StringJoiner l = new StringJoiner(" · "); n.forEach((k, v) -> l.add(v > 1 ? v + " " + k : k));
        g.drawCenteredString(font, n.isEmpty() ? b.effet() : l.toString(), width / 2, y + 12, Ecrans.CLAIR);
        g.drawCenteredString(font, "Glisser : tourner · Molette : approcher · Clic droit : fermer", width / 2, y + 28, 0xFF5A6480);
        zones.clear(); if (b.creux()) atelier(g, mx, my);
    }
    /** À gauche ce qui est monté (clic : démonter), à droite ce qui irait dessus (clic : monter du côté qu'on voit). */
    private void atelier(GuiGraphics g, int mx, int my) {
        List<Posee> l = Paquet.contenu(Paquet.de(objet)); Direction cote = cote(); int y = 34, n = 0; boolean ouvre = l.isEmpty() && !objet.is(Registre.PIECE.get());
        g.drawString(font, l.isEmpty() ? "Monté" : "Monté · " + l.size(), 12, 20, Ecrans.GRIS, false); g.drawString(font, "À monter", width - 130, 20, Ecrans.GRIS, false);
        if (ouvre) ligne(g, mx, my, 12, y, "Séparer en deux", CadreBE.objet("cubion"), 0, 0, 0);
        int max = Math.max(1, (height - 60) / 20);
        haut = Mth.clamp(haut, 0, Math.max(0, l.size() - max));
        for (int i = l.size() - 1 - haut; i >= 0 && n < max; i--, n++) { Posee p = l.get(i); if (p.pose.bion() != null) ligne(g, mx, my, 12, y + n * 20, p.pose.bion().nom(), CadreBE.objet(p.pose.id()), 0, i + 1, 0); }
        n = 0; var sac = minecraft.player.getInventory(); Set<String> vus = new HashSet<>();
        for (int i = 0; i < sac.items.size() && n < max; i++) {
            ItemStack s = sac.items.get(i); if (i == sac.selected || !(s.getItem() instanceof BionItem k) || !vus.add(k.id(s) + Paquet.de(s).hashCode()) || Atelier.place(objet, s, cote) == null) continue;
            ligne(g, mx, my, width - 130, y + n++ * 20, s.getHoverName().getString(), s, 1, i, cote.get3DDataValue());
        }
        if (n == 0) g.drawString(font, "rien dans ton sac", width - 130, y + 4, 0xFF5A6480, false);
    }
    private void ligne(GuiGraphics g, int mx, int my, int x, int y, String t, ItemStack s, int monter, int quoi, int cote) {
        boolean sur = mx >= x && mx < x + 118 && my >= y && my < y + 18; g.fill(x, y, x + 118, y + 18, sur ? Ecrans.SURVOL : Ecrans.CARTE); g.renderOutline(x, y, 118, 18, sur ? Ecrans.VIF : Ecrans.TRAIT); g.renderItem(s, x + 1, y + 1);
        g.drawString(font, font.plainSubstrByWidth(t, 94), x + 20, y + 5, Ecrans.CLAIR, false); zones.add(new int[]{x, y, monter, quoi, cote});
    }
    /** Le côté de la frame qui nous fait face. */
    private Direction cote() {
        Quaternionf r = new Quaternionf().rotationXYZ(.38f, -.45f, 0).mul(camera).mul(q); Direction m = Direction.NORTH; float z = -9;
        for (Direction d : Direction.values()) { var v = r.transform(new org.joml.Vector3f(d.getStepX(), d.getStepY(), d.getStepZ())); if (v.z > z) { z = v.z; m = d; } } return m;
    }
    @Override public boolean mouseDragged(double x, double y, int b, double dx, double dy) {
        if (b != 0) return false;
        // autour des axes de l'écran, ramenés dans le monde
        Quaternionf d = new Quaternionf().rotationXYZ((float) dy * .012f, (float) dx * .012f, 0);
        q.premul(new Quaternionf(camera).invert().mul(d).mul(camera)).normalize(); cible = new Quaternionf(q); setDragging(true); return true;
    }
    @Override public boolean mouseReleased(double x, double y, int b) { setDragging(false); cible = Rot.q(Rot.proche(q)); return true; }
    @Override public boolean mouseScrolled(double x, double y, double h, double v) { if (x < 140 && !zones.isEmpty()) { haut -= (int) Math.signum(v); return true; } zoom = Mth.clamp(zoom * (v > 0 ? 1.15f : .87f), .5f, 3); return true; }
    @Override public boolean mouseClicked(double x, double y, int b) { if (b == 1) { onClose(); return true; } for (int[] o : zones) if (x >= o[0] && x < o[0] + 118 && y >= o[1] && y < o[1] + 18) { PacketDistributor.sendToServer(new Reseau.Mains(o[3], o[4], o[2] == 1)); return true; } return super.mouseClicked(x, y, b) || b == 0; }
    @Override public boolean keyPressed(int k, int s, int m) { if (minecraft.options.keyInventory.matches(k, s) || NexusClient.REGARDER.matches(k, s)) { onClose(); return true; } return super.keyPressed(k, s, m); }
    @Override public void removed() {
        if (bion.bion(objet).plaque() || minecraft.player == null || minecraft.player.getMainHandItem().getItem() != bion) return;
        int r = Rot.proche(cible); minecraft.player.getMainHandItem().set(Registre.ROT.get(), r); PacketDistributor.sendToServer(new Reseau.Tourner(r));
    }
}
