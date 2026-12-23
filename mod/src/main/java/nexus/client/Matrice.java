package nexus.client;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.block.model.*;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.core.*;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.client.model.*;
import net.neoforged.neoforge.client.model.pipeline.QuadBakingVertexConsumer;
import net.neoforged.neoforge.network.PacketDistributor;
import nexus.*;

/** Les faces en matrice LED : la lumière de chaque LED, et l'écran pour dessiner dessus. */
final class Matrice {
    /** L'écart entre deux LED, en mm : celui des vrais plans. */
    private static float pas(int n) { return n == 8 ? 7.75f : 7.5f; }
    /** Les LED allumées, dans le repère de la pièce au repos (128 mm = 1), à 1 mm devant sa façade pour ne pas scintiller avec elle. */
    static List<BakedQuad> leds(int n, CompoundTag reglage) {
        byte[] d = Dessin.de(reglage, n); List<BakedQuad> l = new ArrayList<>(); float p = pas(n), r = 3.4f, z = (-64 + 56 - 1) / 128f; var s = NexusClient.image("led");
        for (int i = 0; i < d.length; i++) if (d[i] != 0) {
            // vue de devant (on regarde vers le sud), la gauche est à l'est
            float x = ((n - 1) / 2f - i % n) * p, y = ((n - 1) / 2f - i / n) * p; int c = Dessin.couleur(n == Dessin.COULEURS ? d[i] : 0x30);
            var v = new QuadBakingVertexConsumer(); v.setSprite(s); v.setDirection(Direction.NORTH); v.setShade(false);
            for (int k = 0; k < 4; k++) { boolean g = k < 2, h = k == 0 || k == 3; v.addVertex((x + (g ? r : -r)) / 128, (y + (h ? r : -r)) / 128, z).setColor(c >> 16 & 255, c >> 8 & 255, c & 255, 255).setUv(s.getU(g ? 0 : 1), s.getV(h ? 0 : 1)).setUv1(0, 10).setLight(LightTexture.FULL_BRIGHT).setNormal(0, 0, -1); }
            l.add(v.bakeQuad());
        }
        return l;
    }

    /** Dans le sac et dans la main, une face dessinée montre son dessin : on la reconnaît. */
    static final class EnMain extends BakedModelWrapper<BakedModel> {
        static final Map<List<Object>, BakedModel> VUS = new ConcurrentHashMap<>(); final Catalogue.Bion b;
        EnMain(BakedModel m, Catalogue.Bion b) { super(m); this.b = b; }
        @Override public ItemOverrides getOverrides() {
            return new ItemOverrides() {
                @Override public BakedModel resolve(BakedModel m, ItemStack s, ClientLevel l, LivingEntity e, int g) {
                    var d = Paquet.de(s); if (d.isEmpty()) return m; if (VUS.size() > 256) VUS.clear();
                    return VUS.computeIfAbsent(List.of(b.id(), d), k -> {
                        float t = .62f / b.mm(); var tr = QuadTransformers.applying(new com.mojang.math.Transformation(new org.joml.Matrix4f().translate(.5f, .5f, .5f + 4 * t).scale(128 * t)));
                        return new CadreModele.Garni(originalModel instanceof Clips.EnMain c ? c.monte(s) : originalModel, leds(b.leds(), d.copyTag().getCompound("r")).stream().map(tr::process).toList());
                    });
                }
            };
        }
    }

    /** Clic gauche : peindre. Clic droit : effacer. Chaque trait part tout de suite sur la face. */
    static final class Ecran extends Ecrans.Base {
        private static byte[] copie;
        final BlockPos ou; final Pose pose; final int n, c; byte[] d; boolean on, trait; int encre; final Deque<byte[]> avant = new ArrayDeque<>();
        Ecran(BlockPos ou, Posee p) { super(p.pose.bion().nom(), p.pose.bion().leds() == 8 ? 270 : 274, 178); this.ou = ou; pose = p.pose; n = p.pose.bion().leds(); c = 144 / n; d = Dessin.de(p.reglage, n).clone(); on = p.on; encre = n == 8 ? 0x3F : 0x30; }
        private void envoyer() { PacketDistributor.sendToServer(new Reseau.Dessiner(ou, pose, d.clone(), on)); }
        private void changer(byte[] x) { avant.push(d); if (avant.size() > 50) avant.removeLast(); d = x; envoyer(); }
        private void decaler(int dx, int dy) { byte[] x = new byte[n * n]; for (int i = 0; i < x.length; i++) x[Math.floorMod(i / n + dy, n) * n + Math.floorMod(i % n + dx, n)] = d[i]; changer(x); }
        /** La LED sous la souris, ou -1. */
        private int led(double x, double y) { int a = (int) Math.floor((x - gx - 10) / c), b = (int) Math.floor((y - gy - 24) / c); return a < 0 || b < 0 || a >= n || b >= n ? -1 : b * n + a; }
        private void peindre(int i, int b) { d[i] = (byte) (b == 1 ? 0 : encre); }
        @Override void dessin(GuiGraphics g, int mx, int my) {
            t(g, title.getString(), gx + 10, gy + 9, Ecrans.CLAIR); int x0 = gx + 10, y0 = gy + 24, vu = led(mx, my);
            g.fill(x0 - 1, y0 - 1, x0 + 145, y0 + 145, 0xFF05070E);
            for (int i = 0; i < d.length; i++) { int x = x0 + i % n * c, y = y0 + i / n * c; g.fill(x + 1, y + 1, x + c - 1, y + c - 1, d[i] == 0 ? 0xFF171D30 : 0xFF000000 | Dessin.couleur(d[i])); if (i == vu) g.renderOutline(x, y, c, c, Ecrans.CLAIR); }
            int x = gx + 164, y = gy + 24, l = larg - 174;
            if (n == 8) { for (int i = 0; i < 64; i++) { int v = i, a = x + (i >> 4 & 3) * 24 + (i & 3) * 6, b = y + (i >> 2 & 3) * 10; g.fill(a, b, a + 6, b + 10, 0xFF000000 | Dessin.couleur(v)); zones.add(new Zone(a, b, 6, 10, () -> encre = v)); }
                int a = x + (encre >> 4 & 3) * 24 + (encre & 3) * 6, b = y + (encre >> 2 & 3) * 10; g.renderOutline(a - 1, b - 1, 8, 12, 0xFFFFFFFF); y += 46; }
            int p = l / 4; String[] f = {"◀", "▲", "▼", "▶"}; int[][] v = {{-1, 0}, {0, -1}, {0, 1}, {1, 0}};
            for (int i = 0; i < 4; i++) { int[] w = v[i]; bouton(g, mx, my, x + i * p, y, p - 2, 15, f[i], true, false, () -> decaler(w[0], w[1])); } y += 18;
            bouton(g, mx, my, x, y, l / 2 - 1, 15, "Vider", true, false, () -> changer(new byte[n * n])); bouton(g, mx, my, x + l / 2 + 1, y, l / 2 - 1, 15, "Annuler", !avant.isEmpty(), false, this::annuler); y += 18;
            bouton(g, mx, my, x, y, l / 2 - 1, 15, "Copier", true, false, () -> copie = d.clone()); bouton(g, mx, my, x + l / 2 + 1, y, l / 2 - 1, 15, "Coller", copie != null && copie.length == d.length, false, () -> changer(copie.clone()));
            bouton(g, mx, my, x, gy + 151, l, 18, on ? "Éteindre" : "Allumer", true, !on, () -> { on = !on; envoyer(); });
        }
        private void annuler() { if (!avant.isEmpty()) { d = avant.pop(); envoyer(); } }
        @Override public boolean mouseClicked(double x, double y, int b) {
            int i = led(x, y); if (i < 0 || b > 1) return super.mouseClicked(x, y, b);
            avant.push(d.clone()); if (avant.size() > 50) avant.removeLast(); trait = true; peindre(i, b); return true;
        }
        @Override public boolean mouseDragged(double x, double y, int b, double dx, double dy) {
            if (!trait) return super.mouseDragged(x, y, b, dx, dy); int k = 1 + (int) (Math.hypot(dx, dy) / c * 2); for (int j = 0; j <= k; j++) { int i = led(x - dx * j / k, y - dy * j / k); if (i >= 0) peindre(i, b); } return true;
        }
        @Override public boolean mouseReleased(double x, double y, int b) { if (trait) { trait = false; envoyer(); return true; } return super.mouseReleased(x, y, b); }
        @Override public boolean keyPressed(int k, int s, int m) { if (hasControlDown() && k == org.lwjgl.glfw.GLFW.GLFW_KEY_Z) { annuler(); return true; } if (minecraft.options.keyInventory.matches(k, s)) { onClose(); return true; } return super.keyPressed(k, s, m); }
        @Override public void removed() { if (trait) envoyer(); }
    }
    private Matrice() {}
}
