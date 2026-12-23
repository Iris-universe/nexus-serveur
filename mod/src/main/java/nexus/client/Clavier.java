package nexus.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.core.BlockPos;
import net.neoforged.neoforge.network.PacketDistributor;
import nexus.*;
import org.lwjgl.glfw.GLFW;

/** Le bion clavier : ce qu'on tape sur le sien part dans la machine. Échap le lâche. */
public final class Clavier extends Ecrans.Base {
    private static final String[] RANGS = {"1234567890", "AZERTYUIOP", "QSDFGHJKLM", "WXCVBN"};
    private final BlockPos pos; private final Pose pose; private String mot; private int allumee = -1; private long quand;
    private Clavier(Reseau.ClavierVu v) { super(v.pose().bion().nom(), 190, 112); pos = v.pos(); pose = v.pose(); mot = v.mot(); }
    public static void vu(Reseau.ClavierVu v) { Minecraft mc = Minecraft.getInstance(); if (mc.screen == null) mc.setScreen(new Clavier(v)); }
    private void taper(int k) { PacketDistributor.sendToServer(new Reseau.Taper(pos, pose, k)); allumee = k; quand = net.minecraft.Util.getMillis(); if (k < 36) mot += signe(k); else if (k == 36) mot += " "; else if (k == 37) mot = ""; else if (k == 38 && !mot.isEmpty()) mot = mot.substring(0, mot.length() - 1); if (mot.length() > 8) mot = mot.substring(mot.length() - 8); }
    private static char signe(int k) { return (char) (k < 26 ? 'A' + k : '0' + k - 26); }
    private static int code(char c) { c = Character.toUpperCase(c); return c >= 'A' && c <= 'Z' ? c - 'A' : c >= '0' && c <= '9' ? 26 + c - '0' : c == ' ' ? 36 : -1; }
    @Override public boolean charTyped(char c, int m) { int k = code(c); if (k >= 0) taper(k); return true; }
    @Override public boolean keyPressed(int k, int s, int m) {
        if (k == GLFW.GLFW_KEY_ESCAPE) return super.keyPressed(k, s, m); int c = switch (k) { case GLFW.GLFW_KEY_ENTER, GLFW.GLFW_KEY_KP_ENTER -> 37; case GLFW.GLFW_KEY_BACKSPACE -> 38; case GLFW.GLFW_KEY_UP -> 39; case GLFW.GLFW_KEY_RIGHT -> 40; case GLFW.GLFW_KEY_DOWN -> 41; case GLFW.GLFW_KEY_LEFT -> 42; default -> -1; }; if (c >= 0) taper(c); return true;
    }
    private void touche(GuiGraphics g, int mx, int my, int x, int y, int l, String t, int k) { boolean la = k == allumee && net.minecraft.Util.getMillis() - quand < 150; bouton(g, mx, my, x, y, l, 14, t, true, la, () -> taper(k)); }
    @Override void dessin(GuiGraphics g, int mx, int my) {
        t(g, title.getString(), gx + 10, gy + 9, Ecrans.GRIS); droite(g, mot.isEmpty() ? "_" : mot + "_", gx + larg - 10, gy + 9, Ecrans.VIF);
        for (int r = 0; r < 4; r++) for (int i = 0; i < RANGS[r].length(); i++) touche(g, mx, my, gx + 10 + 17 * i + (r == 3 ? 17 : 0), gy + 23 + 16 * r, 16, RANGS[r].substring(i, i + 1), code(RANGS[r].charAt(i)));
        int y = gy + 23 + 64; touche(g, mx, my, gx + 10, y, 33, "Eff.", 38); touche(g, mx, my, gx + 44, y, 42, "", 36); touche(g, mx, my, gx + 87, y, 41, "Entrée", 37); String[] f = {"←", "↑", "↓", "→"}; int[] c = {42, 39, 41, 40}; for (int i = 0; i < 4; i++) touche(g, mx, my, gx + 129 + 13 * i, y, 12, f[i], c[i]);
    }
}
