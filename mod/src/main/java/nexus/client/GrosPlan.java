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
    // --- monter ses connecteurs (Monture) ---------------------------------------------------------------------------------------------------
    private boolean tout, fer, pose; private String mot = ""; private long motA, visA; private int visN = -1, dernier = -1; private int[] boutonTout; private final Set<Integer> envoyes = new HashSet<>();
    public static void vu(Reseau.MonterVu v) { if (net.minecraft.client.Minecraft.getInstance().screen instanceof GrosPlan g) { g.tout = v.tout(); g.fer = v.fer(); g.envoyes.clear(); if (!v.mot().isEmpty()) { g.mot = v.mot(); g.motA = System.currentTimeMillis(); } } }
    @Override protected void init() { if (monte()) { PacketDistributor.sendToServer(new Reseau.Monter(0, -1, true)); /* tourné vers ce qui reste à monter */ var l = bion.bion(objet).connecteurs(); var r = Monture.reglage(objet); for (int n = 0; n < l.size(); n++) if (l.get(n).plaque() && Monture.etat(r, n) != Monture.TOUT) { montrer(n); break; } } }
    private boolean monte() { return Monture.compte(objet)[1] > 0; }
    private org.joml.Matrix4f matrice() { float t = Math.min(width, height) * .62f * zoom * (.6f + .4f * ouverture); return new org.joml.Matrix4f().translate(width / 2f, height * .42f, 0).scale(t, -t, t).rotate(new Quaternionf().rotationXYZ(.38f, -.45f, 0)).rotate(camera).rotate(q); }
    /** Le milieu d'un connecteur à l'écran, puis ce que vaut un mm vers la droite et vers le haut sur sa face ; null : on ne le voit pas. */
    private org.joml.Vector3f[] repere(Connecteur c, org.joml.Matrix4f m) {
        var b = bion.bion(objet); int[] t = b.enMm(); float k = .62f / b.mm(); var n = m.transformDirection(new org.joml.Vector3f(c.vers().getStepX(), c.vers().getStepY(), c.vers().getStepZ())); if (n.normalize().z < .2f) return null;
        int[] a = Connecteur.axes(c.vers()); var u = new org.joml.Vector3f(); u.setComponent(a[0], k); var v = new org.joml.Vector3f(); v.setComponent(a[1], k);
        return new org.joml.Vector3f[]{m.transformPosition(new org.joml.Vector3f((c.x() - t[0] / 2f) * k, (c.y() - t[1] / 2f) * k, (b.plaque() ? c.z() - 8 : c.z() - t[2] / 2f) * k)), m.transformDirection(u), m.transformDirection(v)};
    }
    /** La pièce de connecteur sous la souris : son connecteur et son bit ; null : aucune. */
    private int[] viser(double mx, double my) {
        if (!monte()) return null; var m = matrice(); var r = Monture.reglage(objet); var l = bion.bion(objet).connecteurs();
        for (int n = 0; n < l.size(); n++) { if (!l.get(n).plaque()) continue; var f = repere(l.get(n), m); if (f == null) continue; double x = mx - f[0].x, y = my - f[0].y, d = f[1].x * f[2].y - f[1].y * f[2].x; if (Math.abs(d) < 1e-6) continue; double u = (x * f[2].y - y * f[2].x) / d, v = (f[1].x * y - f[1].y * x) / d; if (Math.abs(u) > 14 || Math.abs(v) > 14) continue;
            if ((Monture.etat(r, n) & Monture.PLAQUE) == 0) return new int[]{n, 0}; double h = Math.hypot(u, v); if (h < 6.4) return new int[]{n, h < 2.3 ? 9 : h < 4.1 ? 10 : 11}; for (int k = 0; k < 8; k++) { double[] p = Connecteur.trou(k); if (Math.hypot(u - p[0], v - p[1]) < 3.4) return new int[]{n, k + 1}; } return new int[]{n, -1}; }
        return null;
    }
    private boolean met(int[] o) { return (Monture.etat(Monture.reglage(objet), o[0]) >> o[1] & 1) != 0; }
    private void poser(int[] o, boolean met) { if (envoyes.add(o[0] << 4 | o[1])) { dernier = o[0]; PacketDistributor.sendToServer(new Reseau.Monter(o[0], o[1], met)); } }
    /** Le bouton tenu, on passe sur les trous : chaque pièce se met. Une vis demande un tour de tournevis. */
    private void passer(double mx, double my) { int[] o = viser(mx, my); if (o == null || o[1] < 0 || met(o)) { visN = -1; return; } if (o[1] > 4 && o[1] < 9) { int k = o[0] << 4 | o[1]; if (visN != k) { visN = k; visA = System.currentTimeMillis(); return; } if (System.currentTimeMillis() - visA < 220) return; } poser(o, true); }
    private void montrer(int n) { var d = bion.bion(objet).connecteurs().get(n).vers(); int m = -1; float dm = -9; for (int r = 0; r < 24; r++) { var v = new Quaternionf(camera).mul(Rot.q(r)).transform(new org.joml.Vector3f(d.getStepX(), d.getStepY(), d.getStepZ())); float s = v.z * 10 + Math.abs(Rot.q(r).dot(cible)); if (s > dm) { dm = s; m = r; } } cible = Rot.q(m); }
    private void connecteurs(GuiGraphics g, int mx, int my) {
        var b = bion.bion(objet); var r = Monture.reglage(objet); var m = matrice(); if (pose) passer(mx, my); boutonTout = null; int fini = 0; double clin = .5 + .5 * Math.sin(System.currentTimeMillis() / 180.0);
        var ps = g.pose(); ps.pushPose(); ps.translate(0, 0, 600); int[] sur = viser(mx, my); int y = 34; g.drawString(font, "Connecteurs", 12, 20, Ecrans.GRIS, false);
        int[] etats = new int[b.connecteurs().size()]; for (int n = 0; n < etats.length; n++) { Connecteur c = b.connecteurs().get(n); int e = etats[n] = Monture.etat(r, n); if (!c.plaque()) continue; if (e == Monture.TOUT) fini++;
            boolean la = mx >= 12 && mx < 112 && my >= y && my < y + 14; g.fill(12, y, 112, y + 14, la ? Ecrans.SURVOL : Ecrans.CARTE); g.fill(12, y + 13, 12 + 100 * Integer.bitCount(e) / Monture.BITS, y + 14, e == Monture.TOUT ? Ecrans.VERT : Ecrans.VIF); g.drawString(font, Croquis.cote(c.vers()), 17, y + 3, Ecrans.CLAIR, false); String t = e == Monture.TOUT ? "monté" : Integer.bitCount(e) + "/" + Monture.BITS; g.drawString(font, t, 108 - font.width(t), y + 3, e == Monture.TOUT ? Ecrans.VERT : Ecrans.GRIS, false); y += 17;
            var f = repere(c, m); if (f == null) continue; for (int bit = (e & 1) == 0 ? 0 : 1; bit < ((e & 1) == 0 ? 1 : Monture.BITS); bit++) { if ((e >> bit & 1) != 0) continue; double[] p = bit == 0 || bit == 9 ? new double[2] : bit < 9 ? Connecteur.trou(bit - 1) : bit == 10 ? new double[]{3.2, 0} : new double[]{0, 5.05}; int x = Math.round((float) (f[0].x + f[1].x * p[0] + f[2].x * p[1])), z = Math.round((float) (f[0].y + f[1].y * p[0] + f[2].y * p[1])); boolean ici = sur != null && sur[0] == n && sur[1] == bit; int t2 = bit < 9 ? 0xFF9A3D : bit == 9 ? 0xFF5A4E : bit == 10 ? 0x5AB4FF : 0xB8C0D4, s = bit == 0 ? 4 : ici ? 3 : 2; g.fill(x - s, z - s, x + s, z + s, (int) (110 + 145 * (ici ? 1 : clin)) << 24 | t2); } }
        // le tournevis tourne au-dessus de la vis qu'on serre
        if (pose && visN >= 0) { double a = (System.currentTimeMillis() - visA) / 220.0 * Math.PI; for (int i = -5; i <= 5; i++) { int x = mx + (int) Math.round(i * Math.cos(a)), z = my + (int) Math.round(i * Math.sin(a)); g.fill(x, z, x + 1, z + 1, 0xFFFFFFFF); } }
        String t; int c = Ecrans.CLAIR; if (System.currentTimeMillis() - motA < 2500 && !mot.isEmpty()) { t = mot; c = Ecrans.VIF; } else if (sur != null && sur[1] >= 0) { boolean la = met(sur); t = (la ? "Maj + clic : enlever " : sur[1] > 8 ? "Souder " : sur[1] > 4 ? "Visser " : "Poser ") + (sur[1] == 0 ? "la plaque" : sur[1] < 5 ? "l'aimant" : sur[1] < 9 ? "la vis" : "le " + Monture.nom(sur[1])); if (!la && sur[1] > 8 && !fer) t += " : il faut un fer allumé à côté"; } else t = "Clique sur les points, ou garde le bouton et passe dessus";
        g.drawCenteredString(font, t, width / 2, height - 50, c); int reste = Monture.compte(objet)[1] - Monture.compte(objet)[0];
        if (tout && reste > 0) { boolean s = mx >= 12 && mx < 112 && my >= y + 4 && my < y + 21; g.fill(12, y + 4, 112, y + 21, s ? 0xFFFFB56E : Ecrans.VIF); g.drawString(font, "Tout poser", 62 - font.width("Tout poser") / 2, y + 9, 0xFF1A1020, false); boutonTout = new int[]{12, y + 4}; } ps.popPose();
        // celui-ci est fini : le suivant vient devant
        if (dernier >= 0 && dernier < etats.length && etats[dernier] == Monture.TOUT) { for (int k = 1; k < etats.length; k++) { int n = (dernier + k) % etats.length; if (etats[n] != Monture.TOUT) { montrer(n); break; } } dernier = -1; }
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
        g.drawCenteredString(font, "Glisser : tourner · Molette : approcher · Clic droit : fermer", width / 2, y + 25, Ecrans.GRIS);
        var barre = minecraft.gui; if (barre.overlayMessageTime > 0 && barre.overlayMessageString != null) { annonce = barre.overlayMessageString; annonceFin = net.minecraft.Util.getMillis() + 3500; barre.overlayMessageTime = 0; }
        if (annonce != null && net.minecraft.Util.getMillis() < annonceFin) { g.pose().pushPose(); g.pose().translate(width / 2f, height / 12f, 400); g.pose().scale(2, 2, 1); g.drawCenteredString(font, annonce, 0, 0, Ecrans.CLAIR); g.pose().popPose(); }
        zones.clear(); if (b.creux()) atelier(g, mx, my); else if (monte()) connecteurs(g, mx, my);
    }
    /** Ce que la barre d'action vient de dire : derrière la pièce, on ne le lisait pas. */ private net.minecraft.network.chat.Component annonce; private long annonceFin;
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
        if (b != 0) return false; if (pose) { passer(x, y); return true; }
        // autour des axes de l'écran, ramenés dans le monde
        Quaternionf d = new Quaternionf().rotationXYZ((float) dy * .012f, (float) dx * .012f, 0);
        q.premul(new Quaternionf(camera).invert().mul(d).mul(camera)).normalize(); cible = new Quaternionf(q); setDragging(true); return true;
    }
    @Override public boolean mouseReleased(double x, double y, int b) { boolean tourne = isDragging(); setDragging(false); if (pose) { pose = false; visN = -1; return true; } if (tourne) cible = Rot.q(Rot.proche(q)); /* un simple clic a pu demander un autre côté */ return true; }
    @Override public boolean mouseScrolled(double x, double y, double h, double v) { if (x < 140 && !zones.isEmpty()) { haut -= (int) Math.signum(v); return true; } zoom = Mth.clamp(zoom * (v > 0 ? 1.15f : .87f), .5f, 3); return true; }
    @Override public boolean mouseClicked(double x, double y, int b) { if (b == 1) { onClose(); return true; } if (monte() && b == 0) {
            if (boutonTout != null && x >= boutonTout[0] && x < boutonTout[0] + 100 && y >= boutonTout[1] && y < boutonTout[1] + 17) { PacketDistributor.sendToServer(new Reseau.Monter(0, Monture.BITS, true)); return true; }
            var l = bion.bion(objet).connecteurs(); int z = 34; for (int n = 0; n < l.size(); n++) if (l.get(n).plaque()) { if (x >= 12 && x < 112 && y >= z && y < z + 14) { montrer(n); return true; } z += 17; }
            int[] o = viser(x, y); if (o != null && o[1] >= 0 && met(o) && hasShiftDown()) { poser(o, false); return true; } if (o != null && o[1] >= 0 && !met(o)) { pose = true; passer(x, y); return true; } }
        for (int[] o : zones) if (x >= o[0] && x < o[0] + 118 && y >= o[1] && y < o[1] + 18) { PacketDistributor.sendToServer(new Reseau.Mains(o[3], o[4], o[2] == 1)); return true; } return super.mouseClicked(x, y, b) || b == 0; }
    @Override public boolean keyPressed(int k, int s, int m) { if (minecraft.options.keyInventory.matches(k, s) || NexusClient.REGARDER.matches(k, s)) { onClose(); return true; } return super.keyPressed(k, s, m); }
    @Override public void removed() {
        if (bion.bion(objet).plaque() || minecraft.player == null || minecraft.player.getMainHandItem().getItem() != bion) return;
        int r = Rot.proche(cible); minecraft.player.getMainHandItem().set(Registre.ROT.get(), r); PacketDistributor.sendToServer(new Reseau.Tourner(r));
    }
}
