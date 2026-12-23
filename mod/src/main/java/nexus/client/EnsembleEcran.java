package nexus.client;

import com.google.gson.GsonBuilder;
import com.mojang.blaze3d.platform.Lighting;
import java.io.IOException;
import java.nio.file.*;
import java.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.renderer.*;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.*;
import net.minecraft.world.item.component.CustomData;
import net.neoforged.neoforge.network.PacketDistributor;
import nexus.*;
import org.joml.Quaternionf;

/** Un ensemble de près : ce qu'il y a dedans, et ce qu'on peut en faire. Ouvert par l'objet, par son plan, ou par la clé sur ce qui est monté (alors on le nomme). */
public final class EnsembleEcran extends Ecrans.Base {
    private ItemStack objet; private final BlockPos ou; private final CompoundTag lu; private boolean seul; private EditBox nom; private String mot = ""; private int haut0; private float tour = .6f; private boolean tient;
    private EnsembleEcran(ItemStack s, BlockPos ou, CompoundTag lu) { super("Ensemble", 344, 200); objet = s; this.ou = ou; this.lu = lu; if (lu != null) { seul = !lu.contains("tout"); choisir(); } }
    public static void ouvrir(ItemStack s) { Minecraft.getInstance().setScreen(new EnsembleEcran(s, null, null)); }
    public static void capture(Reseau.EnsembleVu v) { Minecraft.getInstance().setScreen(new EnsembleEcran(ItemStack.EMPTY, v.pos(), v.v())); }
    private void choisir() { CompoundTag e = lu.getCompound(seul ? "seul" : "tout"), t = new CompoundTag(); objet = ItemStack.EMPTY; if (e.isEmpty()) return; t.put("ensemble", e); objet = new ItemStack(Registre.PLAN_ENSEMBLE.get()); objet.set(Registre.DONNEES.get(), CustomData.of(t)); }
    @Override protected void init() {
        String n = nom == null ? "" : nom.getValue(); super.init(); nom = null; if (lu == null) return;
        nom = new EditBox(font, gx + 12, gy + 26, 156, 14, Component.empty()); nom.setMaxLength(48); nom.setHint(Component.literal("Son nom")); nom.setValue(n); addRenderableWidget(nom); setInitialFocus(nom);
    }
    @Override void dessin(GuiGraphics g, int mx, int my) {
        if (lu == null) { ItemStack s = minecraft.player.getMainHandItem(); if (!(s.getItem() instanceof EnsembleItem)) { onClose(); return; } objet = s; }
        Ensemble e = Ensemble.de(objet); boolean plan = objet.is(Registre.PLAN_ENSEMBLE.get()); t(g, lu != null ? "En faire un plan" : court(objet.getHoverName().getString(), 200), gx + 12, gy + 10, Ecrans.CLAIR); if (e != null) { int[] t = e.taille(); droite(g, e.pieces() + (e.pieces() > 1 ? " pièces · " : " pièce · ") + t[0] + " × " + t[1] + " × " + t[2], gx + larg - 12, gy + 10, Ecrans.GRIS); }
        if (lu != null) { bouton(g, mx, my, gx + 12, gy + 44, 100, 15, "Tout ce qui se tient", lu.contains("tout"), !seul, () -> { seul = false; choisir(); }); bouton(g, mx, my, gx + 114, gy + 44, 54, 15, "Ce bloc", lu.contains("seul"), seul, () -> { seul = true; choisir(); }); if (lu.contains("nonTout")) t(g, court(lu.getString("nonTout"), 156), gx + 12, gy + 62, Ecrans.VIF); }
        else if (e != null && !e.effet().isEmpty()) g.drawWordWrap(font, Component.literal(e.effet()), gx + 12, gy + 26, 156, Ecrans.GRIS);
        if (e == null) { t(g, lu != null ? court(lu.getString("nonSeul"), 156) : "Une de ses pièces est inconnue ici", gx + 12, gy + 80, Ecrans.GRIS); return; }
        // l'image : elle tourne toute seule, ou à la souris
        int y0 = gy + (lu != null ? 72 : 48), h = gy + haut - 34 - y0; if (!tient) tour += .006f; g.enableScissor(gx + 12, y0, gx + 168, y0 + h); var ps = g.pose(); ps.pushPose(); ps.translate(gx + 90, y0 + h / 2f, 200); float k = Math.min(h, 156) * 1.02f; ps.scale(k, -k, k); ps.mulPose(new Quaternionf().rotationXYZ(.42f, tour, 0)); Lighting.setupFor3DItems();
        var r = minecraft.getItemRenderer(); ItemStack im = plan ? forme(objet) : objet; r.render(im, ItemDisplayContext.NONE, false, ps, g.bufferSource(), LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY, r.getModel(im, minecraft.level, minecraft.player, 0)); g.flush(); ps.popPose(); g.disableScissor();
        // ce qu'il y a dedans ; pour un plan, ce qu'on en a déjà
        var m = List.copyOf(e.materiaux().entrySet()); var manque = e.manque(minecraft.player); int x = gx + 180, rangs = 8; haut0 = Math.clamp(haut0, 0, Math.max(0, m.size() - rangs)); ItemStack bulle = ItemStack.EMPTY;
        for (int i = haut0; i < m.size() && i < haut0 + rangs; i++) { var z = m.get(i); int y = gy + 26 + (i - haut0) * 17; ItemStack s = CadreBE.objet(z.getKey()); g.renderItem(s, x, y); int a = z.getValue() - manque.getOrDefault(z.getKey(), 0); String n = plan && lu == null ? a + " / " + z.getValue() : "×" + z.getValue(); t(g, court(Ensemble.nomDe(z.getKey()), 122 - font.width(n)), x + 20, y + 4, Ecrans.CLAIR); droite(g, n, gx + larg - 14, y + 4, !plan || lu != null ? Ecrans.GRIS : a == z.getValue() ? Ecrans.VERT : Ecrans.VIF); if (mx >= x && mx < gx + larg - 12 && my >= y && my < y + 17) bulle = s; }
        if (m.size() > rangs) { int hh = rangs * 17, b = hh * rangs / m.size(); g.fill(gx + larg - 9, gy + 26, gx + larg - 7, gy + 26 + hh, Ecrans.CARTE); g.fill(gx + larg - 9, gy + 26 + (hh - b) * haut0 / (m.size() - rangs), gx + larg - 7, gy + 26 + (hh - b) * haut0 / (m.size() - rangs) + b, Ecrans.VIF); }
        int y = gy + haut - 26; boolean papier = minecraft.player.hasInfiniteMaterials() || Etabli.compter(minecraft.player, Items.PAPER) > 0; if (!mot.isEmpty()) t(g, court(mot, 156), gx + 12, y - 10, Ecrans.VIF);
        if (lu != null) bouton(g, mx, my, gx + 180, y, 152, 17, !papier ? "Il faut 1 papier" : nom.getValue().isBlank() ? "Donne-lui un nom" : "Faire le plan · 1 papier", papier && !nom.getValue().isBlank(), true, () -> { geste(0, ou, seul ? 1 : 0, nom.getValue()); onClose(); });
        else {
            bouton(g, mx, my, gx + 12, y, 76, 17, "Exporter", true, false, () -> exporter(e)); bouton(g, mx, my, gx + 92, y, 122, 17, plan ? "Copier · 1 papier" : "Son plan · 1 papier", papier, false, () -> geste(2, BlockPos.ZERO, 0, ""));
            if (plan) bouton(g, mx, my, gx + 218, y, 114, 17, "Monter", manque.isEmpty(), true, () -> geste(1, BlockPos.ZERO, 0, "")); else bouton(g, mx, my, gx + 218, y, 114, 17, "Démonter", true, false, () -> geste(3, BlockPos.ZERO, 0, ""));
        }
        if (!bulle.isEmpty()) g.renderTooltip(font, bulle, mx, my);
    }
    /** La même donnée, vue comme l'ensemble : un plan est une feuille. */
    private static ItemStack forme(ItemStack s) { ItemStack o = new ItemStack(Registre.ENSEMBLE.get()); o.set(Registre.DONNEES.get(), Paquet.de(s)); return o; }
    private static void geste(int quoi, BlockPos p, int n, String nom) { PacketDistributor.sendToServer(new Reseau.EnsembleGeste(quoi, p, n, nom)); }
    /** Un fichier prêt pour le dossier ensembles/ d'un univers, ou à donner à quelqu'un. */
    private void exporter(Ensemble e) {
        String n = java.text.Normalizer.normalize(e.nom().toLowerCase(Locale.ROOT), java.text.Normalizer.Form.NFD).replaceAll("\\p{M}", "").replaceAll("[^a-z0-9]+", "-").replaceAll("^-+|-+$", ""); if (n.isEmpty()) n = "ensemble"; if (n.length() > 32) n = n.substring(0, 32);
        try { Path d = minecraft.gameDirectory.toPath().resolve("nexus-ensembles"); Files.createDirectories(d); Files.writeString(d.resolve(n + ".json"), new GsonBuilder().disableHtmlEscaping().create().toJson(e.versJson()) + "\n"); mot = "nexus-ensembles/" + n + ".json"; } catch (IOException x) { mot = "Écriture ratée"; }
    }
    @Override public boolean mouseScrolled(double x, double y, double dx, double dy) { haut0 -= (int) Math.signum(dy); return true; }
    @Override public boolean mouseClicked(double x, double y, int b) { tient = b == 0 && x < gx + 170 && x > gx + 12 && y > gy + 60 && y < gy + haut - 34; return super.mouseClicked(x, y, b); }
    @Override public boolean mouseReleased(double x, double y, int b) { tient = false; return super.mouseReleased(x, y, b); }
    @Override public boolean mouseDragged(double x, double y, int b, double dx, double dy) { if (tient) { tour += (float) dx * .012f; return true; } return super.mouseDragged(x, y, b, dx, dy); }
}
