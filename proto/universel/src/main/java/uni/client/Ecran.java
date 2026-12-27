package uni.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import uni.Pions;

/** Un écran de mod vu par un jeu qui ne l'a pas : de vraies cases ici, et le décor dessiné par le jumeau quand il y en a un. */
public class Ecran extends AbstractContainerScreen<Pions.MenuPion> {
    Toile t; int sx = -1, sy = -1;
    public Ecran(Pions.MenuPion m, Inventory i, Component c) { super(m, i, c); }
    void placer() { if (t != null) return; int w = 176, h = 100; for (var s : menu.slots) if (Math.abs(s.x) < 1000 && Math.abs(s.y) < 1000) { w = Math.max(w, s.x + 24); h = Math.max(h, s.y + 24); } imageWidth = w; imageHeight = h; inventoryLabelY = h - 94; leftPos = (width - w) / 2; topPos = (height - h) / 2; }
    void toile(Toile n) { t = n; leftPos = n.gauche; topPos = n.haut; for (int i = 0; i < n.x.length && i < menu.slots.size(); i++) { var s = menu.slots.get(i); s.x = n.vif[i] ? n.x[i] : -9999; s.y = n.vif[i] ? n.y[i] : -9999; } }
    protected void init() { placer(); super.init(); if (t != null) { leftPos = t.gauche; topPos = t.haut; } Toile.geste(0, 0, 0, width, height, 0); }
    protected void renderBg(GuiGraphics g, float p, int x, int y) {
        if (t != null) { t.peindre(g); return; }
        g.fill(leftPos, topPos, leftPos + imageWidth, topPos + imageHeight, 0xFFC6C6C6); g.renderOutline(leftPos, topPos, imageWidth, imageHeight, 0xFF373737);
        for (var s : menu.slots) { int a = leftPos + s.x, b = topPos + s.y; g.fill(a - 1, b - 1, a + 17, b + 17, 0xFF373737); g.fill(a, b, a + 17, b + 17, 0xFFFFFFFF); g.fill(a, b, a + 16, b + 16, 0xFF8B8B8B); }
    }
    protected void renderLabels(GuiGraphics g, int x, int y) { if (t == null) super.renderLabels(g, x, y); }
    public void render(GuiGraphics g, int x, int y, float p) { if (x != sx || y != sy) { sx = x; sy = y; Toile.geste(1, x, y, 0, 0, 0); } super.render(g, x, y, p); if (t == null) renderTooltip(g, x, y); }
    public boolean mouseClicked(double x, double y, int b) { if (hoveredSlot == null || t == null) Toile.geste(2, x, y, b, 0, 0); if (t != null && hoveredSlot == null) return true; return super.mouseClicked(x, y, b); }
    public boolean mouseReleased(double x, double y, int b) { Toile.geste(3, x, y, b, 0, 0); return super.mouseReleased(x, y, b); }
    public boolean mouseDragged(double x, double y, int b, double a, double c) { Toile.geste(8, x, y, b, (int) a, (int) c); return super.mouseDragged(x, y, b, a, c); }
    public boolean mouseScrolled(double x, double y, double a, double c) { Toile.geste(4, x, y, (int) (c * 100), 0, 0); return true; }
    public boolean keyPressed(int k, int s, int m) { if (k == 256) { Rendu.fermeA = System.nanoTime(); onClose(); return true; } /* 3 s sans réouverture : le joueur peut toujours atteindre le menu Pause */ Toile.geste(5, sx, sy, k, s, m); return hoveredSlot != null && super.keyPressed(k, s, m); }
    public boolean charTyped(char c, int m) { Toile.geste(6, sx, sy, c, m, 0); return true; }
    public void removed() { Toile.geste(7, 0, 0, 0, 0, 0); super.removed(); }

    /** Un écran sans cases (livre, réglage) : rien que la toile. Échap ferme toujours, sans demander à personne. */
    static class Libre extends Screen {
        Toile t; int sx = -1, sy = -1; Libre(Toile t) { super(Component.empty()); this.t = t; }
        protected void init() { Toile.geste(0, 0, 0, width, height, 0); }
        public void render(GuiGraphics g, int x, int y, float p) { if (x != sx || y != sy) { sx = x; sy = y; Toile.geste(1, x, y, 0, 0, 0); } super.render(g, x, y, p); t.peindre(g); }
        public boolean mouseClicked(double x, double y, int b) { Toile.geste(2, x, y, b, 0, 0); return true; }
        public boolean mouseReleased(double x, double y, int b) { Toile.geste(3, x, y, b, 0, 0); return true; }
        public boolean mouseScrolled(double x, double y, double a, double c) { Toile.geste(4, x, y, (int) (c * 100), 0, 0); return true; }
        public boolean keyPressed(int k, int s, int m) { if (k == 256) { Rendu.fermeA = System.nanoTime(); onClose(); return true; } /* 3 s sans réouverture : le joueur peut toujours atteindre le menu Pause */ Toile.geste(5, sx, sy, k, s, m); return true; }
        public boolean charTyped(char c, int m) { Toile.geste(6, sx, sy, c, m, 0); return true; }
        public void removed() { Toile.geste(7, 0, 0, 0, 0, 0); } public boolean isPauseScreen() { return false; }
    }
}
