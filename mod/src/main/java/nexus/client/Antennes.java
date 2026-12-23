package nexus.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.neoforged.neoforge.network.PacketDistributor;
import nexus.*;

/** Ce qu'une antenne capte, et ce qu'un bion info attend. */
public final class Antennes {
    static final int ROUGE = 0xFFE65C5C;
    /** Quatre barres, comme sur un vrai téléphone ; x, y = en bas à gauche. */
    static void barres(GuiGraphics g, int x, int y, int n, int c) { for (int i = 0; i < 4; i++) g.fill(x + i * 3, y - 2 - i * 2, x + i * 3 + 2, y, i < n ? c : 0xFF3A3F52); }

    public static void antenne(Reseau.AntenneVu v) { Minecraft mc = Minecraft.getInstance(); if (mc.screen instanceof Antenne a && a.v.pos().equals(v.pos())) a.v = v; else if (mc.screen == null) mc.setScreen(new Antenne(v)); }
    static final class Antenne extends Ecrans.Base {
        Reseau.AntenneVu v;
        Antenne(Reseau.AntenneVu v) { super(v.passerelle() ? "Grande antenne" : "Antenne", 214, 96); this.v = v; }
        private void ligne(GuiGraphics g, int i, String n, String t, int c) { t(g, n, gx + 10, gy + 28 + i * 13, Ecrans.GRIS); droite(g, t, gx + larg - 10, gy + 28 + i * 13, c); }
        @Override void dessin(GuiGraphics g, int mx, int my) {
            boolean ok = v.etat() == 0, haut = v.hauteur() >= v.besoin() * 10, ouverte = ok && v.ciel() && haut; String h = String.format(java.util.Locale.FRENCH, "%.1f m", v.hauteur() / 10.);
            t(g, title.getString(), gx + 10, gy + 9, Ecrans.CLAIR); droite(g, v.etat() == 1 ? "Il manque un bion secteur" : v.etat() == 2 ? "Pas de courant" : "Allumée · " + Electricite.watts(v.watts()), gx + larg - 10, gy + 9, ok ? Ecrans.VERT : ROUGE);
            ligne(g, 0, "Hauteur", v.passerelle() ? h + (haut ? "" : ", il faut " + v.besoin() + " m") : h, !v.passerelle() || haut ? Ecrans.CLAIR : ROUGE);
            if (v.passerelle()) ligne(g, 1, "Ciel", v.ciel() ? "dégagé" : "bouché", v.ciel() ? Ecrans.CLAIR : ROUGE); else ligne(g, 1, "Portée", v.portee() + " blocs", Ecrans.CLAIR);
            ligne(g, 2, v.passerelle() ? "Antennes du réseau" : "Autres antennes reliées", "" + v.reliees(), v.passerelle() && v.reliees() == 0 ? ROUGE : Ecrans.CLAIR);
            ligne(g, 3, "Vrai internet", v.internet() ? "oui" : "non", v.internet() ? Ecrans.VERT : Ecrans.GRIS);
        }
    }

    public static void info(Reseau.InfoVu v) { Minecraft mc = Minecraft.getInstance(); if (mc.screen instanceof Info i && i.v.pos().equals(v.pos()) && i.v.pose().equals(v.pose())) i.v = v; else if (v.ouvre() && mc.screen == null) mc.setScreen(new Info(v)); }
    /** Choisir une donnée, un sens, un nombre : quand c'est vrai, le cubion s'allume. */
    static final class Info extends Ecrans.Base {
        Reseau.InfoVu v; int age, haut0;
        Info(Reseau.InfoVu v) { super("Bion info", 250, 178); this.v = v; }
        private void regler(String d, int sens, double seuil) { PacketDistributor.sendToServer(new Reseau.InfoRegle(v.pos(), v.pose(), d, sens, Math.round(seuil * 100) / 100.)); }
        @Override public void tick() { if (++age % 20 == 0) PacketDistributor.sendToServer(new Reseau.InfoRegle(v.pos(), v.pose(), "", -1, 0)); }
        @Override public boolean mouseScrolled(double x, double y, double dx, double dy) { haut0 -= (int) Math.signum(dy); return true; }
        static String nombre(double d) { return d == Math.rint(d) ? "" + (long) d : ("" + d).replace('.', ','); }
        @Override void dessin(GuiGraphics g, int mx, int my) {
            t(g, "Bion info", gx + 10, gy + 9, Ecrans.CLAIR); barres(g, gx + larg - 22, gy + 17, v.barres(), v.internet() ? Ecrans.VERT : Ecrans.VIF); droite(g, v.barres() == 0 ? "Pas de réseau" : v.internet() ? "Vrai internet" : "Pas de vrai internet", gx + larg - 27, gy + 9, v.internet() ? Ecrans.VERT : Ecrans.VIF);
            int rangs = 7; haut0 = Math.clamp(haut0, 0, Math.max(0, v.donnees().size() - rangs)); Reseau.DonneeVue la = null; for (var d : v.donnees()) if (d.id().equals(v.choix())) la = d;
            for (int i = 0; i < Math.min(rangs, v.donnees().size()); i++) {
                var d = v.donnees().get(i + haut0); int y = gy + 25 + i * 14; boolean moi = d == la, sur = mx >= gx + 8 && mx < gx + larg - 8 && my >= y && my < y + 13; g.fill(gx + 8, y, gx + larg - 8, y + 13, moi || sur ? Ecrans.SURVOL : Ecrans.CARTE); if (moi) g.fill(gx + 8, y, gx + 10, y + 13, Ecrans.VIF);
                t(g, court(d.nom(), 130), gx + 14, y + 3, Ecrans.CLAIR); droite(g, d.texte().isEmpty() ? "—" : court(d.texte(), 84), gx + larg - 12, y + 3, d.age() < 0 ? Ecrans.GRIS : Ecrans.CLAIR); double ici = d.chiffre() ? d.nombre() : 0; zones.add(new Zone(gx + 8, y, larg - 16, 13, () -> { if (!d.id().equals(v.choix())) regler(d.id(), 0, ici); }));
            }
            int y = gy + 130; if (la == null) { t(g, "Choisis ce qui doit l'allumer", gx + 10, y + 5, Ecrans.GRIS); return; }
            String id = v.choix(); int s = v.sens(); double n = v.seuil(), pas = hasShiftDown() ? 10 : hasControlDown() ? .1 : 1; t(g, "S'allume si", gx + 10, y + 5, Ecrans.GRIS); int x = gx + 14 + font.width("S'allume si");
            bouton(g, mx, my, x, y, 18, 17, Toile.SENS.get(Math.clamp(s, 0, 2)), true, false, () -> regler(id, (s + 1) % 3, n)); bouton(g, mx, my, x + 22, y, 17, 17, "-", true, false, () -> regler(id, s, n - pas)); g.drawCenteredString(font, nombre(n), x + 64, y + 5, Ecrans.CLAIR); bouton(g, mx, my, x + 89, y, 17, 17, "+", true, false, () -> regler(id, s, n + pas));
            t(g, v.vrai() ? "● Vrai maintenant : allumé" : !v.internet() ? "● Éteint : il faut une grande antenne" : "● Faux maintenant : éteint", gx + 10, gy + haut - 23, v.vrai() ? Ecrans.VERT : Ecrans.GRIS); t(g, "Maj : 10 · Ctrl : 0,1", gx + 10, gy + haut - 12, 0xFF4A5470);
        }
    }
    private Antennes() {}
}
