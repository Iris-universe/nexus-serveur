package nexus.client;

import com.google.gson.JsonObject;
import java.io.IOException;
import java.net.*;
import java.nio.file.Path;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.*;
import net.minecraft.client.gui.screens.*;
import net.minecraft.client.server.IntegratedServer;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.neoforged.neoforge.client.event.ScreenEvent;
import nexus.*;

/** Son univers chez soi : ouvrir son monde au multivers depuis le menu, et entrer chez les autres de machine à machine. */
public final class Maison {
    private static Lien lien;

    /** Le monde solo écoute, sur cette machine seulement (rien sur le réseau de la maison) : les visiteurs arrivent par la liaison. */
    public static int ouvrir(MinecraftServer s) throws IOException {
        IntegratedServer i = (IntegratedServer) s; if (i.isPublished()) return i.getPort(); int p; InetAddress ici = InetAddress.getByAddress(new byte[]{127, 0, 0, 1}); // pas getLoopbackAddress : dans le jeu, c'est ::1, et la liaison appelle 127.0.0.1
        try (ServerSocket x = new ServerSocket(0, 1, ici)) { p = x.getLocalPort(); }
        if (System.getProperty("nexus.essai.voyage") != null) i.setUsesAuthentication(false); // les essais n'ont pas de compte
        i.getConnection().startTcpServerListener(ici, p); i.publishedPort = p; return p;
    }

    /** Le port d'ici qui mène au jeu de cet univers. La liaison du joueur reste ouverte d'une porte à l'autre. */
    static int port(String cle) throws IOException { Lien l; synchronized (Maison.class) { if (lien == null || !lien.vivant()) lien = new Lien(Path.of("nexus", "cles", "joueur.cle"), false); l = lien; } int p = l.vers(cle, "jeu"); PORTS.add(p); return p; }
    private static final java.util.Set<Integer> PORTS = java.util.concurrent.ConcurrentHashMap.newKeySet();
    /** Ce port d'ici mène chez quelqu'un d'autre. */ static boolean parLien(int port) { return PORTS.contains(port); }

    static void pause(ScreenEvent.Init.Post e) {
        Minecraft mc = Minecraft.getInstance(); if (!(e.getScreen() instanceof PauseScreen p) || !p.showsPauseMenu() || mc.getSingleplayerServer() == null) return;
        e.addListener(Button.builder(Component.literal(Multivers.ouvert() ? "✦ Multivers : ouvert" : "✦ Ouvrir au multivers"), b -> mc.setScreen(new Ecran(mc.getSingleplayerServer()))).bounds(6, 6, 130, 20).build());
    }
    static class Ecran extends Ecrans.Base {
        final MinecraftServer s; EditBox nom, code; boolean relais, prive, attend; String mot = "";
        Ecran(MinecraftServer s) { super("Multivers", 290, 214); this.s = s; JsonObject o = Multivers.reglages(s); relais = o.has("relais") && o.get("relais").getAsBoolean(); prive = o.has("prive") && o.get("prive").getAsBoolean(); }
        @Override protected void init() {
            super.init(); JsonObject o = Multivers.reglages(s); String avant = nom != null ? nom.getValue() : o.has("nom") ? o.get("nom").getAsString() : s.getWorldData().getLevelName();
            nom = addRenderableWidget(new EditBox(font, gx + 12, gy + 42, 266, 16, Component.empty())); nom.setMaxLength(32); nom.setValue(avant.length() > 32 ? avant.substring(0, 32) : avant); nom.setEditable(!Multivers.ouvert());
            String ecrit = code == null ? "" : code.getValue(); code = addRenderableWidget(new EditBox(font, gx + 12, gy + 186, 180, 16, Component.empty())); code.setMaxLength(110); code.setValue(ecrit); code.setHint(Component.literal("Une invitation reçue"));
        }
        @Override void dessin(GuiGraphics g, int mx, int my) {
            boolean la = Multivers.ouvert(); t(g, "✦ Ton univers dans le multivers", gx + 12, gy + 10, Ecrans.CLAIR); if (la) droite(g, "ouvert", gx + larg - 12, gy + 10, Ecrans.VERT); t(g, "Son nom", gx + 12, gy + 30, Ecrans.GRIS);
            bouton(g, mx, my, gx + 12, gy + 66, 266, 17, relais ? "Toujours par un relais : ton adresse reste cachée" : "En direct : plus rapide", !attend, false, () -> { relais = !relais; if (la) lancer(); });
            t(g, relais ? "Le relais ne voit que des messages chiffrés." : "En direct, les autres peuvent voir ton IP.", gx + 12, gy + 87, Ecrans.GRIS);
            bouton(g, mx, my, gx + 12, gy + 100, la ? 180 : 266, 17, prive ? "Sur invitation" : "Ouvert à tous", !attend, false, () -> { prive = !prive; if (la) lancer(); }); if (la) bouton(g, mx, my, gx + 198, gy + 100, 80, 17, "Copier", !attend, false, () -> { minecraft.keyboardHandler.setClipboard(Multivers.invitation()); mot = "Invitation copiée"; });
            t(g, prive ? "Seuls ceux à qui tu donnes l'invitation le voient." : "Tout le monde peut venir, construire et casser.", gx + 12, gy + 121, Ecrans.GRIS); t(g, "Ton monde reste allumé quand tu passes une porte.", gx + 12, gy + 131, Ecrans.GRIS);
            bouton(g, mx, my, gx + 198, gy + 185, 80, 18, "Rejoindre", la && !attend, false, () -> { attend = true; mot = ""; String i = code.getValue(); Thread.ofVirtual().start(() -> { String non = Multivers.rejoindre(i); minecraft.execute(() -> { attend = false; mot = non == null ? "Il est dans ta tablette" : non; if (non == null) code.setValue(""); }); }); });
            bouton(g, mx, my, gx + 12, gy + 148, 120, 18, la ? "Fermer" : "Ouvrir", !attend, !la, () -> { if (la) { Multivers.fermer(s); mot = "Fermé"; nom.setEditable(true); } else lancer(); });
            String m = attend ? "Un instant…" : !mot.isEmpty() ? mot : Multivers.mot(); droite(g, court(m, 134), gx + larg - 12, gy + 153, Ecrans.VIF);
        }
        private void lancer() { attend = true; mot = ""; String n = nom.getValue(); boolean r = relais, q = prive; Thread.ofVirtual().start(() -> { String non = Multivers.ouvrir(s, n, r, q); minecraft.execute(() -> { attend = false; mot = non == null ? "" : non; nom.setEditable(non != null); }); }); }
    }
    private Maison() {}
}
