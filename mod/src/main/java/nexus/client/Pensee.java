package nexus.client;

import java.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import net.neoforged.neoforge.network.PacketDistributor;
import nexus.*;
import org.lwjgl.glfw.GLFW;

/** Le bion agent : ce qui pense avec lui, et la conversation. Sa réponse s'écrit au rythme mesuré pour de vrai. */
public final class Pensee {
    public static void vu(Cerveau.CerveauVu v) { Minecraft mc = Minecraft.getInstance(); if (mc.screen instanceof Ecran e && e.v.pos().equals(v.pos()) && e.v.pose().equals(v.pose())) e.recevoir(v); else if (!v.nouveau() && mc.screen == null) mc.setScreen(new Ecran(v)); }
    static final class Ecran extends Ecrans.Base {
        Cerveau.CerveauVu v; EditBox texte; String brouillon = ""; int age, debut = -9999;
        Ecran(Cerveau.CerveauVu v) { super(v.nom(), 250, v.agent() ? 186 : 66); this.v = v; }
        void recevoir(Cerveau.CerveauVu n) { v = n; if (n.nouveau()) debut = age; }
        @Override protected void init() { super.init(); texte = null; if (!v.agent()) return; texte = new EditBox(font, gx + 10, gy + haut - 22, larg - 20, 15, Component.empty()); texte.setMaxLength(120); texte.setHint(Component.literal(v.dit().isEmpty() ? "Allume. Quand il fait nuit, allume. Aide" : "Écris-lui")); texte.setValue(brouillon); texte.setResponder(s -> brouillon = s); addRenderableWidget(texte); setInitialFocus(texte); }
        @Override public void tick() { age++; }
        @Override public boolean keyPressed(int k, int s, int m) { if (texte != null && (k == GLFW.GLFW_KEY_ENTER || k == GLFW.GLFW_KEY_KP_ENTER)) { if (!brouillon.isBlank()) { PacketDistributor.sendToServer(new Cerveau.CerveauGeste(v.pos(), v.pose(), brouillon)); texte.setValue(""); } return true; } return super.keyPressed(k, s, m); }
        private static String ram(int m) { return m < 1024 ? m + " Mo" : String.format(Locale.FRENCH, m % 1024 == 0 ? "%.0f Go" : "%.1f Go", m / 1024.); }
        @Override void dessin(GuiGraphics g, int mx, int my) {
            t(g, v.nom(), gx + 10, gy + 9, Ecrans.CLAIR); droite(g, "simulé", gx + larg - 10, gy + 9, 0xFF9A8CFF);
            if (v.ram() == 0) { t(g, v.agent() || v.bions() == 0 ? "Pas de courant, ou pas de cerveau" : "", gx + 10, gy + 24, Antennes.ROUGE); return; }
            t(g, (v.bions() > 1 ? v.bions() + " cerveaux, " : "1 cerveau, ") + ram(v.ram()) + " de mémoire", gx + 10, gy + 23, Ecrans.VERT); if (v.regles() > 0) droite(g, v.regles() + (v.regles() > 1 ? " règles" : " règle"), gx + larg - 10, gy + 23, Ecrans.VIF);
            serre(g, v.modele().isEmpty() ? "Trop peu pour un modèle" : "Un modèle de " + v.modele() + " de paramètres, " + v.mots() + " mots/s", gx + 10, gy + 34, larg - 20, Ecrans.GRIS); if (!v.agent()) { serre(g, "Colle-en d'autres : plus de mémoire, pas plus de vitesse", gx + 10, gy + 48, larg - 20, Ecrans.GRIS); return; }
            int bas = gy + haut - 28, haut0 = gy + 47; g.enableScissor(gx, haut0, gx + larg, bas); int mots = (int) ((age - debut) / 20. * v.mots());
            for (int i = v.dit().size() - 1; i >= 0 && bas > haut0; i--) {
                String s = v.dit().get(i); boolean moi = s.startsWith("> "), autre = s.startsWith("< "); if (moi || autre) s = s.substring(2); if (i == v.dit().size() - 1 && !moi) { String[] m = s.split(" "); if (mots < m.length) s = String.join(" ", Arrays.copyOf(m, Math.max(0, mots))) + " …"; }
                List<FormattedCharSequence> l = font.split(Component.literal(s), larg - 60); int h = l.size() * 10 + 4, x = moi ? gx + 44 : gx + 10; bas -= h + 2; g.fill(x, bas, x + larg - 54, bas + h, moi ? 0xFF3A2A1C : Ecrans.CARTE); if (autre) g.fill(x, bas, x + 2, bas + h, 0xFF9A8CFF); int k = bas + 3; for (var z : l) { g.drawString(font, z, x + 5, k, Ecrans.CLAIR, false); k += 10; }
            }
            g.disableScissor();
        }
    }
    private Pensee() {}
}
