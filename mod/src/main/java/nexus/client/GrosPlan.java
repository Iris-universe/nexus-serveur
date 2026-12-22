package nexus.client;

import com.mojang.blaze3d.platform.Lighting;
import com.mojang.blaze3d.vertex.PoseStack;
import java.util.*;
import net.minecraft.client.gui.*;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.item.*;
import net.neoforged.neoforge.network.PacketDistributor;
import nexus.*;
import org.joml.Quaternionf;

/** Un bion ou un cubion dans les mains, en grand : on le tourne à la souris, il se cale droit, et il se reposera comme on l'a laissé. */
public class GrosPlan extends Screen {
    private final ItemStack objet; private final BionItem bion;
    /** Du monde vers l'écran : le joueur regarde le fond de l'écran. */
    private final Quaternionf camera;
    private final Quaternionf q; private Quaternionf cible;
    private float zoom = 1, ouverture;
    GrosPlan(ItemStack s) {
        super(Component.empty()); objet = s; bion = (BionItem) s.getItem();
        var j = net.minecraft.client.Minecraft.getInstance().player;
        camera = Rot.q(Rot.de(j.getDirection())).invert();
        q = Rot.q(bion.bion(objet).plaque() ? Rot.de(j.getDirection().getOpposite()) : Grille.orientation(s, j)); cible = new Quaternionf(q);
    }
    @Override public boolean isPauseScreen() { return false; }
    @Override public void renderBackground(GuiGraphics g, int mx, int my, float p) { g.fillGradient(0, 0, width, height, 0x60080A14, 0xA0080A14); }
    @Override public void render(GuiGraphics g, int mx, int my, float p) {
        super.render(g, mx, my, p);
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
    }
    @Override public boolean mouseDragged(double x, double y, int b, double dx, double dy) {
        if (b != 0) return false;
        // autour des axes de l'écran, ramenés dans le monde
        Quaternionf d = new Quaternionf().rotationXYZ((float) dy * .012f, (float) dx * .012f, 0);
        q.premul(new Quaternionf(camera).invert().mul(d).mul(camera)).normalize(); cible = new Quaternionf(q); setDragging(true); return true;
    }
    @Override public boolean mouseReleased(double x, double y, int b) { setDragging(false); cible = Rot.q(Rot.proche(q)); return true; }
    @Override public boolean mouseScrolled(double x, double y, double h, double v) { zoom = Mth.clamp(zoom * (v > 0 ? 1.15f : .87f), .5f, 3); return true; }
    @Override public boolean mouseClicked(double x, double y, int b) { if (b == 1) { onClose(); return true; } return super.mouseClicked(x, y, b) || b == 0; }
    @Override public boolean keyPressed(int k, int s, int m) { if (minecraft.options.keyInventory.matches(k, s) || NexusClient.REGARDER.matches(k, s)) { onClose(); return true; } return super.keyPressed(k, s, m); }
    @Override public void removed() {
        if (bion.bion(objet).plaque() || minecraft.player == null || minecraft.player.getMainHandItem().getItem() != bion) return;
        int r = Rot.proche(cible); minecraft.player.getMainHandItem().set(Registre.ROT.get(), r); PacketDistributor.sendToServer(new Reseau.Tourner(r));
    }
}
