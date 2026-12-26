package nexus.pions.client;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import nexus.pions.Pions;

/** Un coffre ou une machine d'un autre univers : ses vraies cases, à leur place, sur un fond gris. */
final class Ecran extends AbstractContainerScreen<Pions.MenuPion> {
    Ecran(Pions.MenuPion m, Inventory i, Component c) { super(m, i, c); }
    void placer() { int w = 176, h = 100; for (var s : menu.slots) if (Math.abs(s.x) < 1000 && Math.abs(s.y) < 1000) { w = Math.max(w, s.x + 24); h = Math.max(h, s.y + 24); } imageWidth = w; imageHeight = h; inventoryLabelY = h - 94; leftPos = (width - w) / 2; topPos = (height - h) / 2; }
    @Override protected void init() { placer(); super.init(); }
    @Override protected void renderBg(GuiGraphics g, float p, int x, int y) {
        g.fill(leftPos, topPos, leftPos + imageWidth, topPos + imageHeight, 0xFFC6C6C6); g.renderOutline(leftPos, topPos, imageWidth, imageHeight, 0xFF373737);
        for (var s : menu.slots) { int a = leftPos + s.x, b = topPos + s.y; g.fill(a - 1, b - 1, a + 17, b + 17, 0xFF373737); g.fill(a, b, a + 17, b + 17, 0xFFFFFFFF); g.fill(a, b, a + 16, b + 16, 0xFF8B8B8B); }
    }
    @Override public void render(GuiGraphics g, int x, int y, float p) { super.render(g, x, y, p); renderTooltip(g, x, y); }
}
