package nexus.client;

import java.io.IOException;
import java.nio.file.*;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.*;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.core.*;
import net.minecraft.network.chat.Component;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.network.PacketDistributor;
import nexus.*;
import org.lwjgl.glfw.GLFW;

/** Le téléphone en main : la vraie page de xerboxion.org, dans un navigateur du jeu (MCEF), si une grande antenne relie ce réseau au vrai internet ; et sur le réseau du jeu, les infos, les messages et les appareils.
 *  La page est chargée par le jeu du joueur, jamais par le serveur. */
public final class Telephone extends Ecrans.Base {
    public static final String ACCUEIL = System.getProperty("nexus.telephone", "https://xerboxion.org/"); private static final int LARGEUR_PAGE = 412; // celle d'un vrai téléphone, en points
    /** Ce que le navigateur sait faire ; à part, pour que le jeu démarre sans MCEF. */
    interface Page { boolean pret(); /** Peut se dire avant d'être prête : elle ne le sera jamais. */ String panne(); String attente(); void taille(int l, int h, double zoom); void dessiner(GuiGraphics g, int x, int y, int l, int h); void aller(String u); void retour(); void recharger(); void souris(int x, int y); void bouton(int x, int y, int b, boolean bas); void molette(int x, int y, double d); void touche(int k, int s, int m, boolean bas); void lettre(char c, int m); void fermer(); /** Son image dans la carte graphique ; 0 : pas encore. */ int texture(); }
    private static Page page;
    static boolean possible() { return ModList.get().isLoaded("mcef"); }
    public static void ouvrir() { Minecraft.getInstance().setScreen(new Telephone()); }
    /** On quitte le monde : la page se ferme, son adresse reste. */
    static void quitter() { Vitre.quitter(); if (page != null) { page.fermer(); if (chez != null) page.aller(ACCUEIL); page = null; } capte = VIDE; onglet = 0; lus = 0; chez = null; }

    // --- le réseau ---------------------------------------------------------------------------------------------------------------
    private static final Reseau.NetVu VIDE = new Reseau.NetVu(false, 0, false, false, "", "", "", List.of(), List.of(), List.of()); private static final GlobalPos NULLE = GlobalPos.of(net.minecraft.world.level.Level.OVERWORLD, BlockPos.ZERO);
    private static Reseau.NetVu capte = VIDE; private static int onglet, age; private static long lus; private static String brouillon = "";
    /** La page d'univers ouverte à la place de l'accueil : oubliée en quittant ce monde. */ private static String chez;
    public static void recu(Reseau.NetVu v) { capte = v.tout() || !(Minecraft.getInstance().screen instanceof Telephone) ? v : capte; if (v.tout() && onglet == 2 && !v.textos().isEmpty()) lus = v.textos().getLast().n(); }
    private static void demander(int quoi, String t, GlobalPos p) { PacketDistributor.sendToServer(new Reseau.NetGeste(quoi, t, p)); }
    private static boolean enMain() { var j = Minecraft.getInstance().player; return j != null && j.isHolding(s -> s.getItem() instanceof TelephoneItem); }
    /** En main et rangé : une demande toutes les deux secondes, pour les barres. */
    static void tour(net.neoforged.neoforge.client.event.ClientTickEvent.Post e) { if (possible()) Vitre.tour(); if (enMain() && ++age % 40 == 1 && Minecraft.getInstance().screen == null) demander(0, "", NULLE); if (!enMain()) age = 0; }
    static void barres(GuiGraphics g) { var mc = Minecraft.getInstance(); if (!enMain() || mc.screen != null || mc.options.hideGui) return; int x = g.guiWidth() / 2 + 98, y = g.guiHeight() - 5; Antennes.barres(g, x, y, capte.barres(), couleur()); Tic.coin(g, x + 16, y + 2); if (capte.barres() == 0) g.drawString(mc.font, "×", x + 13, y - 8, Antennes.ROUGE, true); }
    private static int couleur() { return web() ? Ecrans.VERT : Ecrans.VIF; }
    /** Vert : le vrai internet est au bout. Orange : le réseau du jeu seulement. */
    private static boolean web() { return capte.internet() || capte.partout(); }
    private static Path accords() { return Minecraft.getInstance().gameDirectory.toPath().resolve("nexus/pages.txt"); }
    private static String accord() { return capte.univers() + " " + capte.page(); }
    private static boolean accepte() { try { return Files.exists(accords()) && Files.readAllLines(accords()).contains(accord()); } catch (IOException e) { return false; } }
    /** La page d'un univers : d'abord son adresse, en entier, et l'accord du joueur, gardé sur sa machine pour cette adresse-là. */
    private void univers() {
        String u = capte.page(); if (!sure(u)) return; if (accepte()) { aller(u); return; }
        minecraft.setScreen(new ConfirmScreen(oui -> { if (oui) { try { Files.createDirectories(accords().getParent()); Files.writeString(accords(), accord() + "\n", StandardOpenOption.CREATE, StandardOpenOption.APPEND); } catch (IOException e) { /* redemandé la prochaine fois */ } aller(u); } minecraft.setScreen(this); },
            Component.literal("Ouvrir la page de cet univers ?"), Component.literal(u + "\n\nElle est choisie par « " + capte.univers() + " » et s'ouvre dans ton jeu, comme dans un navigateur."), Component.literal("Ouvrir"), Component.literal("Non")));
    }
    private void aller(String u) { chez = u; onglet = 0; if (page == null && possible()) page = Chromium.creer("telephone"); if (page != null) page.aller(u); }
    /** https et un vrai nom : l'univers ne peut pas viser la box ou l'imprimante du joueur. */
    private static boolean sure(String u) { try { return !u.isEmpty() && Internet.accepte(u); } catch (RuntimeException e) { return false; } }

    private int ex, ey, el, eh; private boolean dedans;
    private Telephone() { super("Téléphone", 0, 0); }
    /** Tic par-dessus la page, là où son réseau l'a mis. */ void tic(GuiGraphics g) { Tic.ecran(g, ex, ey, el, eh); }
    private EditBox texte; private static String cherche = "", ouverte = ""; private static int defile; private int reste;
    @Override public void tick() { if (++age % 20 == 0) demander(1, "", NULLE); }
    @Override protected void init() {
        demander(1, "", NULLE);
        haut = height - 16; larg = Math.min(width - 16, (haut - 26) * 9 / 18 + 10); super.init(); ex = gx + 5; ey = gy + 9; el = larg - 10; eh = haut - 42; texte = null; if (onglet == 2) { texte = new EditBox(font, ex + 2, ey + eh - 15, el - 22, 13, Component.empty()); texte.setMaxLength(120); texte.setValue(brouillon); texte.setResponder(s -> brouillon = s); addRenderableWidget(texte); setInitialFocus(texte); }
        if (onglet == 4) { texte = new EditBox(font, ex + 2, ey + 2, el - 4, 13, Component.empty()); texte.setMaxLength(40); texte.setHint(Component.literal("Chercher")); texte.setValue(cherche); texte.setResponder(s -> { cherche = s; defile = 0; }); addRenderableWidget(texte); setInitialFocus(texte); }
        if (page == null && possible() && web()) page = Chromium.creer("telephone"); if (page != null) { double e = minecraft.getWindow().getGuiScale(); int l = (int) (el * e); page.taille(l, (int) (eh * e), l / (double) LARGEUR_PAGE); }
    }
    @Override public void renderBackground(GuiGraphics g, int mx, int my, float p) {
        g.fill(gx + 2, gy, gx + larg - 2, gy + haut, 0xFF15171F); g.fill(gx, gy + 2, gx + larg, gy + haut - 2, 0xFF15171F); g.renderOutline(gx + 1, gy + 1, larg - 2, haut - 2, 0xFF3A3F52); Antennes.barres(g, gx + larg - 18, gy + 8, capte.barres(), couleur()); g.fill(ex, ey, ex + el, ey + eh, 0xFF05060A);
    }
    @Override void dessin(GuiGraphics g, int mx, int my) {
        if (page == null && possible() && web()) init(minecraft, width, height);
        String[] noms = {"Web", "Infos", "Textos", "Objets"}; int o = el / 4, yo = gy + haut - 31; boolean neuf = !capte.textos().isEmpty() && capte.textos().getLast().n() > lus && !capte.textos().getLast().aMoi();
        for (int i = 0; i < 4; i++) { int k = i; bouton(g, mx, my, ex + i * o, yo, i == 3 ? el - 3 * o : o - 2, 13, font.plainSubstrByWidth(noms[i], o - 4), true, onglet == i || i == 1 && onglet == 4, () -> { onglet = k; rebuildWidgets(); }); if (i == 2 && neuf && onglet != 2) g.fill(ex + 3 * o - 6, yo + 2, ex + 3 * o - 3, yo + 5, Antennes.ROUGE); }
        if (onglet == 4) { guide(g, mx, my); return; }
        if (onglet == 1) bouton(g, mx, my, ex, gy + haut - 16, el, 13, "Guide des pièces", true, false, () -> { onglet = 4; rebuildWidgets(); });
        if (onglet > 0) { liste(g, mx, my); return; }
        if (!web()) { Affiches.xer(g, ex, ey, el, eh); milieu(g, capte.barres() == 0 ? "Pas de réseau ici. Il faut une antenne allumée, pas trop loin." : "Le réseau du jeu marche, mais rien ne le relie au vrai internet : il faut une grande antenne."); return; }
        String mot = !possible() ? "Pas de navigateur dans ce jeu" : page == null ? "Le téléphone démarre…" : page.pret() || page.panne() != null ? page.panne() : page.attente(); boolean la = mot == null;
        if (la) page.dessiner(g, ex, ey, el, eh); else { int y = ey + eh / 2 - 30; for (var l : font.split(Component.literal(mot), el - 12)) { g.drawString(font, l, ex + (el - font.width(l)) / 2, y, Ecrans.CLAIR, false); y += 11; }
            if (page != null && page.pret()) bouton(g, mx, my, ex + 10, y + 8, el - 20, 17, "Réessayer", true, true, page::recharger); else if (!possible() || page != null && page.panne() != null) bouton(g, mx, my, ex + 10, y + 8, el - 20, 17, "Ouvrir ailleurs", true, true, () -> ConfirmLinkScreen.confirmLinkNow(this, ACCUEIL)); }
        int b = (el - 8) / 3, y = gy + haut - 16; boolean p = page != null && page.pret(); bouton(g, mx, my, ex, y, b, 13, "◀", p, false, () -> page.retour()); bouton(g, mx, my, ex + b + 4, y, b, 13, "●", p, false, () -> { chez = null; page.aller(ACCUEIL); }); bouton(g, mx, my, ex + 2 * b + 8, y, b, 13, "↻", p, false, () -> page.recharger());
    }
    private void milieu(GuiGraphics g, String mot) { int y = onglet == 0 && !web() ? ey + eh - 48 : ey + eh / 2 - 24; for (var l : font.split(Component.literal(mot), el - 12)) { g.drawString(font, l, ex + (el - font.width(l)) / 2, y, Ecrans.CLAIR, false); y += 11; } }
    static String il_y_a(int s) { return s < 60 ? "à l'instant" : s < 3600 ? "il y a " + s / 60 + " min" : "il y a " + s / 3600 + " h"; }
    /** Toutes les pièces d'ici et ce qu'elles font, sans réseau : lues du catalogue, rien à tenir à jour. Un clic ouvre la ligne. */
    private void guide(GuiGraphics g, int mx, int my) {
        List<Catalogue.Bion> l = new java.util.ArrayList<>(Catalogue.BIONS.values()); l.addAll(Catalogue.venues().values()); String q = plat(cherche); l.removeIf(b -> !plat(b.nom() + " " + b.effet()).contains(q)); l.sort(java.util.Comparator.comparing(b -> plat(b.nom())));
        int haute = ey + 18, y = haute - defile; g.enableScissor(ex, haute, ex + el, ey + eh); boolean dans = my >= haute && my < ey + eh;
        for (var b : l) {
            boolean o = b.id().equals(ouverte); var t = o ? font.split(Component.literal(b.effet()), el - 12) : List.<net.minecraft.util.FormattedCharSequence>of(); int h = 20 + (o ? 13 + t.size() * 10 : 0);
            if (y + h > haute && y < ey + eh) {
                g.fill(ex + 2, y, ex + el - 2, y + h - 1, dans && mx >= ex && mx < ex + el && my >= y && my < y + h ? Ecrans.SURVOL : Ecrans.CARTE); g.renderItem(CadreBE.objet(b.id()), ex + 3, y + 1); g.fill(ex + el - 8, y + 8, ex + el - 5, y + 11, 0xFF000000 | b.couleur()); serre(g, b.nom(), ex + 22, y + 6, el - 34, Ecrans.CLAIR);
                if (o) { t(g, switch (b.etat()) { case "marche" -> "Vrai plan"; case "essai" -> "À essayer en vrai"; default -> "Idée"; }, ex + 6, y + 20, 0xFF000000 | b.couleur()); int k = y + 31; for (var z : t) { g.drawString(font, z, ex + 6, k, Ecrans.GRIS, false); k += 10; } }
                int a = Math.max(y, haute); zones.add(new Zone(ex, a, el, Math.min(y + h, ey + eh) - a, () -> ouverte = o ? "" : b.id()));
            }
            y += h;
        }
        g.disableScissor(); reste = Math.max(0, y + defile - ey - eh); defile = Math.min(defile, reste); if (l.isEmpty()) milieu(g, "Rien de ce nom");
    }
    private static String plat(String s) { return java.text.Normalizer.normalize(s, java.text.Normalizer.Form.NFD).replaceAll("\\p{M}", "").toLowerCase(java.util.Locale.ROOT); }
    /** Les infos, les messages, les appareils du réseau. */
    private void liste(GuiGraphics g, int mx, int my) {
        if (capte.barres() == 0) { milieu(g, "Pas de réseau ici. Il faut une antenne allumée, pas trop loin."); return; } g.enableScissor(ex, ey, ex + el, ey + eh); int y = ey + 4;
        if (onglet == 1) {
            if (!capte.internet()) milieu(g, "Les vraies infos passent par une grande antenne. Ce réseau n'en a pas.");
            else { for (var d : capte.donnees()) { g.fill(ex + 2, y, ex + el - 2, y + 24, Ecrans.CARTE); serre(g, d.nom(), ex + 6, y + 3, el - 12, Ecrans.GRIS); String a = d.age() < 60 ? "" : il_y_a(d.age()); t(g, d.age() < 0 ? "…" : court(d.texte(), el - 14 - font.width(a)), ex + 6, y + 13, Ecrans.CLAIR); droite(g, a, ex + el - 6, y + 13, 0xFF4A5470); y += 26; }
                if (sure(capte.page())) bouton(g, mx, my, ex + 2, Math.min(y + 2, ey + eh - 19), el - 4, 17, court(capte.pageNom(), el - 10), true, true, this::univers); }
        } else if (onglet == 2) {
            int bas = ey + eh - 20; var l = capte.textos(); if (l.isEmpty()) milieu(g, "Écris : tous ceux que ce réseau atteint le lisent.");
            for (int i = l.size() - 1; i >= 0 && bas > ey; i--) { var m = l.get(i); var lignes = font.split(Component.literal(m.texte()), el - 24); int h = lignes.size() * 10 + (m.aMoi() ? 4 : 14), x = m.aMoi() ? ex + 18 : ex + 2; bas -= h + 3; g.fill(x, bas, x + el - 20, bas + h, m.aMoi() ? 0xFF3A2A1C : Ecrans.CARTE); int k = bas + 3; if (!m.aMoi()) { serre(g, m.de(), x + 3, k, el - 24, Ecrans.VIF); k += 10; } for (var z : lignes) { g.drawString(font, z, x + 3, k, Ecrans.CLAIR, false); k += 10; } }
            bouton(g, mx, my, ex + el - 17, ey + eh - 16, 15, 15, "▶", !brouillon.isBlank(), true, this::ecrire);
        } else {
            if (capte.appareils().isEmpty()) milieu(g, "Aucun cubion à commander : il lui faut un bion radio, et une antenne qui le couvre.");
            for (var a : capte.appareils()) { var p = a.ou().pos(); g.fill(ex + 2, y, ex + el - 2, y + 24, Ecrans.CARTE); serre(g, a.monde(), ex + 6, y + 3, el - 40, Ecrans.GRIS); serre(g, p.getX() + " " + p.getY() + " " + p.getZ(), ex + 6, y + 13, el - 40, Ecrans.CLAIR); bouton(g, mx, my, ex + el - 30, y + 4, 25, 16, a.on() ? "ON" : "OFF", true, a.on(), () -> demander(3, "", a.ou())); y += 26; if (y > ey + eh) break; }
        }
        g.disableScissor();
    }
    private void ecrire() { if (!brouillon.isBlank() && capte.barres() > 0) { demander(2, brouillon, NULLE); brouillon = ""; if (texte != null) texte.setValue(""); } }
    private boolean sur(double x, double y) { return onglet == 0 && web() && page != null && page.pret() && page.panne() == null && x >= ex && x < ex + el && y >= ey && y < ey + eh; }
    private int px(double x) { return (int) ((x - ex) * minecraft.getWindow().getGuiScale()); }
    private int py(double y) { return (int) ((y - ey) * minecraft.getWindow().getGuiScale()); }
    @Override public void mouseMoved(double x, double y) { if (sur(x, y) || dedans) page.souris(px(x), py(y)); }
    @Override public boolean mouseClicked(double x, double y, int b) { if (sur(x, y)) { dedans = true; page.bouton(px(x), py(y), b, true); return true; } return super.mouseClicked(x, y, b); }
    @Override public boolean mouseReleased(double x, double y, int b) { if (dedans && page != null) { dedans = false; page.bouton(px(x), py(y), b, false); return true; } return super.mouseReleased(x, y, b); }
    @Override public boolean mouseScrolled(double x, double y, double h, double v) { if (onglet == 4) defile = Math.clamp((int) (defile - v * 20), 0, reste); else if (sur(x, y)) page.molette(px(x), py(y), v); return true; }
    @Override public boolean keyPressed(int k, int s, int m) { if (k == GLFW.GLFW_KEY_ESCAPE) { onClose(); return true; } if (onglet > 0) { if (onglet == 2 && texte != null && (k == GLFW.GLFW_KEY_ENTER || k == GLFW.GLFW_KEY_KP_ENTER)) { ecrire(); return true; } return super.keyPressed(k, s, m); } if (web() && page != null && page.pret()) page.touche(k, s, m, true); return true; }
    @Override public boolean keyReleased(int k, int s, int m) { if (onglet == 0 && web() && page != null && page.pret()) page.touche(k, s, m, false); return true; }
    @Override public boolean charTyped(char c, int m) { if (onglet > 0) return super.charTyped(c, m); if (web() && page != null && page.pret()) page.lettre(c, m); return true; }
}
