package nexus.client;

import java.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.*;
import net.minecraft.client.gui.components.*;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.*;
import net.neoforged.neoforge.network.PacketDistributor;
import nexus.*;

/** Les deux écrans du mod : le magasin stellaire et l'étal. Fond nuit, traits fins, une seule couleur vive. */
public final class Ecrans {
    static final int NUIT = 0xF00B0E1A, TRAIT = 0xFF2A3350, CARTE = 0xFF141A2C, SURVOL = 0xFF1E2742, VIF = 0xFFFF9A3D, CLAIR = 0xFFE8ECF8, GRIS = 0xFF8791AD, VERT = 0xFF46BE78;

    public static void magasin(Reseau.MagasinVu v) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.screen instanceof MagasinEcran e) e.recevoir(v); else mc.setScreen(new MagasinEcran(v));
    }
    public static void etal(Reseau.EtalVu v) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.screen instanceof EtalEcran e) e.recevoir(v); else mc.setScreen(new EtalEcran(v));
    }

    abstract static class Base extends Screen {
        record Zone(int x, int y, int l, int h, Runnable r) { boolean dans(double a, double b) { return a >= x && a < x + l && b >= y && b < y + h; } }
        final List<Zone> zones = new ArrayList<>();
        int gx, gy, larg, haut;
        Base(String t, int l, int h) { super(Component.literal(t)); larg = l; haut = h; }
        @Override protected void init() { gx = (width - larg) / 2; gy = (height - haut) / 2; }
        @Override public boolean isPauseScreen() { return false; }
        @Override public void renderBackground(GuiGraphics g, int mx, int my, float p) {
            renderTransparentBackground(g);
            g.fill(gx, gy, gx + larg, gy + haut, NUIT); g.renderOutline(gx, gy, larg, haut, TRAIT);
            g.fill(gx, gy, gx + larg, gy + 1, VIF);
        }
        @Override public void render(GuiGraphics g, int mx, int my, float p) { zones.clear(); super.render(g, mx, my, p); dessin(g, mx, my); }
        abstract void dessin(GuiGraphics g, int mx, int my);
        void bouton(GuiGraphics g, int mx, int my, int x, int y, int l, int h, String t, boolean actif, boolean fort, Runnable r) {
            boolean s = actif && mx >= x && mx < x + l && my >= y && my < y + h;
            g.fill(x, y, x + l, y + h, !actif ? CARTE : fort ? (s ? 0xFFFFB56E : VIF) : s ? SURVOL : CARTE);
            if (!fort || !actif) g.renderOutline(x, y, l, h, TRAIT);
            g.drawString(font, t, x + (l - font.width(t)) / 2, y + (h - 8) / 2 + 1, !actif ? 0xFF4A5470 : fort ? 0xFF1A1020 : CLAIR, false);
            if (actif) zones.add(new Zone(x, y, l, h, r));
        }
        void t(GuiGraphics g, String s, int x, int y, int c) { g.drawString(font, s, x, y, c, false); }
        String court(String s, int l) { return font.width(s) <= l ? s : font.plainSubstrByWidth(s, l - font.width("…")).stripTrailing() + "…"; }
        void droite(GuiGraphics g, String s, int x, int y, int c) { t(g, s, x - font.width(s), y, c); }
        @Override public boolean mouseClicked(double x, double y, int b) {
            for (Zone z : List.copyOf(zones)) if (z.dans(x, y)) { minecraft.getSoundManager().play(net.minecraft.client.resources.sounds.SimpleSoundInstance.forUI(net.minecraft.sounds.SoundEvents.UI_BUTTON_CLICK, 1.2f)); z.r.run(); return true; }
            return super.mouseClicked(x, y, b);
        }
        EditBox champ(int x, int y, int l, String v) {
            EditBox e = new EditBox(font, x, y, l, 14, Component.empty()); e.setMaxLength(9); e.setFilter(s -> s.matches("-?\\d*")); e.setValue(v); return addRenderableWidget(e);
        }
        static Integer nombre(EditBox e) { try { return Integer.valueOf(e.getValue()); } catch (NumberFormatException x) { return null; } }
    }

    static class MagasinEcran extends Base {
        Reseau.MagasinVu v; final Map<String, Integer> panier = new LinkedHashMap<>(); EditBox cx, cz; boolean vente; long recu; int haut0;
        MagasinEcran(Reseau.MagasinVu v) { super("Magasin stellaire", 344, 222); this.v = v; recu = System.currentTimeMillis(); }
        void recevoir(Reseau.MagasinVu n) { if (n.mot().equals("Commande partie")) panier.clear(); v = n; recu = System.currentTimeMillis(); }
        @Override protected void init() {
            String x = cx != null ? cx.getValue() : "" + minecraft.player.getBlockX(), z = cz != null ? cz.getValue() : "" + (minecraft.player.getBlockZ() + 3);
            super.init(); cx = champ(gx + 236, gy + 128, 46, x); cz = champ(gx + 290, gy + 128, 46, z);
        }
        @Override void dessin(GuiGraphics g, int mx, int my) {
            t(g, "✦ Magasin stellaire", gx + 10, gy + 9, CLAIR); droite(g, v.solde() + " crédits", gx + larg - 10, gy + 9, VIF);
            bouton(g, mx, my, gx + 124, gy + 5, 50, 15, "Acheter", true, !vente, () -> vente = false);
            bouton(g, mx, my, gx + 176, gy + 5, 50, 15, "Vendre", true, vente, () -> vente = true);
            g.fill(gx + 228, gy + 26, gx + 229, gy + haut - 8, TRAIT);
            ItemStack bulle = ItemStack.EMPTY;
            int i = 0, rangs = (Catalogue.PIECES.size() + 1) / 2; haut0 = Math.clamp(haut0, 0, Math.max(0, rangs - RANGS));
            if (!vente && rangs > RANGS) { int h = RANGS * 24 - 1, b = h * RANGS / rangs; g.fill(gx + 224, gy + 27, gx + 226, gy + 27 + h, CARTE); g.fill(gx + 224, gy + 27 + (h - b) * haut0 / (rangs - RANGS), gx + 226, gy + 27 + (h - b) * haut0 / (rangs - RANGS) + b, VIF); }
            if (!vente) for (var p : Catalogue.PIECES.values()) {
                int x = gx + 8 + i % 2 * 109, y = gy + 27 + (i / 2 - haut0) * 24, rang = i++ / 2 - haut0; if (rang < 0 || rang >= RANGS) continue;
                ItemStack s = objet("nexus", p.id());
                if (carte(g, mx, my, x, y, s, p.nom(), p.prix() + " cr", panier.getOrDefault(p.id(), 0))) bulle = s;
                zones.add(new Zone(x, y, 106, 23, () -> panier.merge(p.id(), hasShiftDown() ? 8 : 1, (a, b) -> Math.min(Magasin.PAR_LIGNE, a + b))));
            }
            else for (var e : Magasin.RACHAT.entrySet()) {
                int x = gx + 8 + i % 2 * 109, y = gy + 27 + i / 2 * 24; i++;
                ItemStack s = objet("minecraft", e.getKey());
                carte(g, mx, my, x, y, s, s.getHoverName().getString(), e.getValue() + " cr", minecraft.player.getInventory().countItem(s.getItem()));
                zones.add(new Zone(x, y, 106, 23, () -> PacketDistributor.sendToServer(new Reseau.Vendre(e.getKey()))));
            }
            if (vente) t(g, "Encore " + v.aVendre() + " cr aujourd'hui", gx + 10, gy + haut - 14, GRIS);
            int x = gx + 236, y = gy + 28, n = 0;
            t(g, "Panier", x, y, GRIS);
            for (var e : List.copyOf(panier.entrySet())) {
                if (n >= 7) { t(g, "… " + (panier.size() - 6) + " autres", x, y + 12 + n * 11, GRIS); break; }
                int yy = y + 12 + n++ * 11; boolean s = mx >= x && mx < x + 100 && my >= yy && my < yy + 11;
                t(g, court(e.getValue() + " " + Catalogue.PIECES.get(e.getKey()).nom(), 98), x, yy, s ? VIF : CLAIR);
                zones.add(new Zone(x, yy, 100, 11, () -> panier.computeIfPresent(e.getKey(), (k, q) -> q > 1 && !hasShiftDown() ? q - 1 : null)));
            }
            if (panier.isEmpty()) t(g, "vide", x, y + 12, 0xFF4A5470);
            t(g, "Livrer en X", x, gy + 117, GRIS); t(g, "Z", gx + 298, gy + 117, GRIS);
            long prix = Magasin.prix(panier); Integer ax = nombre(cx), az = nombre(cz);
            bouton(g, mx, my, x, gy + 147, 100, 17, panier.isEmpty() ? "Commander" : "Commander · " + prix, !panier.isEmpty() && prix <= v.solde() && ax != null && az != null, true, () -> PacketDistributor.sendToServer(new Reseau.Commander(new LinkedHashMap<>(panier), ax, az)));
            int k = 0, ecoule = (int) ((System.currentTimeMillis() - recu) / 1000);
            for (var r : v.routes()) { if (k >= 4) break; int s = r.secondes() - ecoule; t(g, "▲ " + (s > 0 ? s / 60 + ":" + String.format("%02d", s % 60) : "arrive") + " · " + r.x() + " " + r.z(), x, gy + 170 + k++ * 10, s > 0 ? GRIS : VERT); }
            if (!v.mot().isEmpty() && System.currentTimeMillis() - recu < 4000) t(g, font.plainSubstrByWidth(v.mot(), 102), x, gy + haut - 12, VIF);
            if (!bulle.isEmpty()) g.renderTooltip(font, bulle, mx, my);
        }
        private static final int RANGS = 8;
        @Override public boolean mouseScrolled(double x, double y, double dx, double dy) { haut0 -= (int) Math.signum(dy); return true; }
        boolean carte(GuiGraphics g, int mx, int my, int x, int y, ItemStack s, String nom, String prix, int n) {
            boolean sur = mx >= x && mx < x + 106 && my >= y && my < y + 23;
            g.fill(x, y, x + 106, y + 23, sur ? SURVOL : CARTE); g.renderOutline(x, y, 106, 23, n > 0 ? VIF : TRAIT); g.renderItem(s, x + 4, y + 3);
            t(g, court(nom, 80), x + 24, y + 3, CLAIR); t(g, prix, x + 24, y + 13, GRIS); if (n > 0) droite(g, "×" + n, x + 102, y + 13, VIF);
            return sur;
        }
    }

    static class EtalEcran extends Base {
        Reseau.EtalVu v; EditBox prix; int n = 1;
        EtalEcran(Reseau.EtalVu v) { super("Étal", 200, 118); this.v = v; }
        void recevoir(Reseau.EtalVu x) { v = x; n = Math.max(1, Math.min(n, Math.min(64, v.stock()))); }
        @Override protected void init() { super.init(); if (v.aMoi()) prix = champ(gx + 12, gy + 78, 60, "" + v.prix()); }
        @Override void dessin(GuiGraphics g, int mx, int my) {
            t(g, v.aMoi() ? "Ton étal" : "Étal de " + v.nom(), gx + 12, gy + 10, CLAIR); droite(g, v.solde() + " cr", gx + larg - 12, gy + 10, VIF);
            if (v.article().isEmpty()) t(g, v.aMoi() ? "Clique avec un objet en main" : "Rien à vendre", gx + 12, gy + 40, GRIS);
            else {
                g.fill(gx + 12, gy + 28, gx + 40, gy + 56, CARTE); g.renderOutline(gx + 12, gy + 28, 28, 28, TRAIT); g.renderItem(v.article(), gx + 18, gy + 34);
                t(g, font.plainSubstrByWidth(v.article().getHoverName().getString(), 138), gx + 48, gy + 31, CLAIR);
                t(g, v.prix() + " cr l'unité · " + v.stock() + " en stock", gx + 48, gy + 44, GRIS);
                if (mx >= gx + 12 && mx < gx + 40 && my >= gy + 28 && my < gy + 56) g.renderTooltip(font, v.article(), mx, my);
            }
            if (v.aMoi()) {
                t(g, "Prix", gx + 12, gy + 66, GRIS); Integer p = nombre(prix);
                bouton(g, mx, my, gx + 80, gy + 76, 60, 17, "Changer", p != null && p >= 1 && p <= 1_000_000, true, () -> PacketDistributor.sendToServer(new Reseau.Etal(v.pos(), 0, p)));
                t(g, "Accroupi + clic : reprendre", gx + 12, gy + 102, GRIS);
            } else if (v.stock() > 0) {
                bouton(g, mx, my, gx + 12, gy + 76, 17, 17, "-", n > 1, false, () -> n = Math.max(1, n - (hasShiftDown() ? 8 : 1)));
                t(g, "" + n, gx + 40 - font.width("" + n) / 2, gy + 81, CLAIR);
                bouton(g, mx, my, gx + 51, gy + 76, 17, 17, "+", n < Math.min(64, v.stock()), false, () -> n = Math.min(Math.min(64, v.stock()), n + (hasShiftDown() ? 8 : 1)));
                bouton(g, mx, my, gx + 80, gy + 76, 108, 17, "Acheter · " + v.prix() * n, v.prix() * n <= v.solde(), true, () -> PacketDistributor.sendToServer(new Reseau.Etal(v.pos(), n, v.prix())));
            }
            if (!v.mot().isEmpty()) droite(g, v.mot(), gx + larg - 12, gy + 102, VIF);
        }
    }
    static ItemStack objet(String m, String id) { return new ItemStack(BuiltInRegistries.ITEM.get(ResourceLocation.fromNamespaceAndPath(m, id))); }
    private Ecrans() {}
}
