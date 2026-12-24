package nexus.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;
import nexus.Ordi;
import org.lwjgl.glfw.GLFW;

/** L'écran d'un ordinateur, en grand : ce qu'on tape et la souris vont à la machine. Échap le lâche ; Maj + Échap le lui envoie. */
public final class OrdiEcran extends Screen {
    private final Ordi.Ouvre o; private float x0, y0, k; private long bougee;
    private OrdiEcran(Ordi.Ouvre o) { super(Component.empty()); this.o = o; }
    public static void ouvrir(Ordi.Ouvre o) { Minecraft mc = Minecraft.getInstance(); if (mc.screen == null) mc.setScreen(new OrdiEcran(o)); }
    private void dire(int quoi, int a, int b) { PacketDistributor.sendToServer(new Ordi.Geste(o.id(), quoi, a, b)); }
    @Override public boolean isPauseScreen() { return false; }
    /** Une page s'ouvre par-dessus : il reste assis là. */ boolean garde;
    @Override protected void init() { garde = false; }
    @Override public void removed() { if (!garde) dire(6, 0, 0); }
    @Override public void renderBackground(GuiGraphics g, int mx, int my, float p) { renderTransparentBackground(g); }
    @Override public void render(GuiGraphics g, int mx, int my, float p) {
        super.render(g, mx, my, p); double e = minecraft.getWindow().getGuiScale(); float w = (float) (width * e), h = (float) (height * e - 26 * e), q = Math.min(w / o.l(), h / o.h()); q = q >= 1 ? (float) Math.floor(q) : q; k = (float) (q / e); x0 = Math.round((width - o.l() * k) / 2 * e) / (float) e; y0 = Math.round((height - 10 - o.h() * k) / 2 * e) / (float) e;
        g.fill((int) x0 - 3, (int) y0 - 3, (int) Math.ceil(x0 + o.l() * k) + 3, (int) Math.ceil(y0 + o.h() * k) + 3, 0xFF14161D); var i = Ordis.image(o.id() + "/" + o.ecran()); var s = g.pose(); s.pushPose(); s.translate(x0, y0, 0); s.scale(k, k, 1); if (i != null) g.blit(i.prete(), 0, 0, 0, 0, i.l, i.h, i.l, i.h); else g.fill(0, 0, o.l(), o.h(), 0xFF000000); s.popPose();
        String t = o.clavier() ? "Échap : lâcher le clavier · Maj + Échap : Échap" : "Branche un clavier pour écrire"; g.drawCenteredString(font, t, width / 2, height - 10, 0xFF8F98B4);
    }
    @Override public boolean charTyped(char c, int m) { if (Character.isSurrogate(c)) return true; dire(0, c, 0); return true; }
    /** Les touches qui ne donnent pas de lettre : leur numéro pour Linux. */
    private static int code(int t) {
        return switch (t) { case GLFW.GLFW_KEY_ENTER -> 28; case GLFW.GLFW_KEY_KP_ENTER -> 28; case GLFW.GLFW_KEY_BACKSPACE -> 14; case GLFW.GLFW_KEY_TAB -> 15; case GLFW.GLFW_KEY_UP -> 103; case GLFW.GLFW_KEY_DOWN -> 108; case GLFW.GLFW_KEY_LEFT -> 105; case GLFW.GLFW_KEY_RIGHT -> 106; case GLFW.GLFW_KEY_HOME -> 102; case GLFW.GLFW_KEY_END -> 107; case GLFW.GLFW_KEY_PAGE_UP -> 104; case GLFW.GLFW_KEY_PAGE_DOWN -> 109; case GLFW.GLFW_KEY_INSERT -> 110; case GLFW.GLFW_KEY_DELETE -> 111; case GLFW.GLFW_KEY_F11 -> 87; case GLFW.GLFW_KEY_F12 -> 88; default -> t >= GLFW.GLFW_KEY_F1 && t <= GLFW.GLFW_KEY_F10 ? 59 + t - GLFW.GLFW_KEY_F1 : 0; };
    }
    private static final String QWERTY = "qwertyuiop\0\0\0\0asdfghjkl\0\0\0\0\0zxcvbnm";
    /** Ctrl ou Alt avec une lettre : la lettre du clavier du joueur, à la touche où Linux l'attend. */
    private static int lettre(int t, int scan) { String n = GLFW.glfwGetKeyName(t, scan); if (n == null || n.length() != 1) return 0; char c = Character.toLowerCase(n.charAt(0)); int i = QWERTY.indexOf(c); return c == ' ' ? 57 : i >= 0 && c != 0 ? 16 + i : c >= '1' && c <= '9' ? 2 + c - '1' : c == '0' ? 11 : c == '-' ? 12 : c == '/' ? 53 : 0; }
    @Override public boolean keyPressed(int t, int s, int m) {
        boolean maj = (m & GLFW.GLFW_MOD_SHIFT) != 0, ctrl = (m & GLFW.GLFW_MOD_CONTROL) != 0, alt = (m & GLFW.GLFW_MOD_ALT) != 0 && !ctrl; if (t == GLFW.GLFW_KEY_ESCAPE) { if (maj) { frappe(1, 0); return true; } onClose(); return true; }
        // AltGr arrive comme Ctrl + Alt sous Windows : la lettre viendra par charTyped
        if (ctrl && (m & GLFW.GLFW_MOD_ALT) != 0) return true; if (ctrl && t == GLFW.GLFW_KEY_V) { String c = minecraft.keyboardHandler.getClipboard(); c.codePoints().limit(2000).forEach(x -> { if (x != '\r') dire(0, x, 0); }); return true; }
        int c = code(t), mods = (maj ? 1 : 0) | (ctrl ? 2 : 0) | (alt ? 4 : 0); if (c > 0) { frappe(c, mods); return true; } if ((ctrl || alt) && (c = lettre(t, s)) > 0) { frappe(c, mods); return true; } return true;
    }
    private void frappe(int c, int mods) { int[] q = {42, 29, 56}; for (int i = 0; i < 3; i++) if ((mods >> i & 1) != 0) dire(1, q[i], 0); dire(1, c, 0); dire(2, c, 0); for (int i = 2; i >= 0; i--) if ((mods >> i & 1) != 0) dire(2, q[i], 0); }
    private boolean aller(double x, double y, boolean force) { double u = (x - x0) / (o.l() * k), v = (y - y0) / (o.h() * k); if (!o.souris() || u < 0 || v < 0 || u > 1 || v > 1) return false; long t = System.currentTimeMillis(); if (!force && t - bougee < 40) return true; bougee = t; dire(3, (int) (u * 32767), (int) (v * 32767)); return true; }
    @Override public void mouseMoved(double x, double y) { aller(x, y, false); }
    @Override public boolean mouseDragged(double x, double y, int b, double dx, double dy) { return aller(x, y, false); }
    @Override public boolean mouseClicked(double x, double y, int b) { if (aller(x, y, true)) dire(4, b, 1); return true; }
    @Override public boolean mouseReleased(double x, double y, int b) { aller(x, y, true); dire(4, b, 0); return true; }
    @Override public boolean mouseScrolled(double x, double y, double dx, double dy) { if (o.souris()) dire(5, dy > 0 ? 1 : -1, 0); return true; }
}
