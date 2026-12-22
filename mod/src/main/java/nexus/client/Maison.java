package nexus.client;

import com.google.gson.JsonObject;
import java.io.IOException;
import java.net.*;
import java.nio.file.Path;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.*;
import net.minecraft.client.gui.screens.*;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.multiplayer.resolver.ServerAddress;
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

    public static void partir(String adresse) {
        Minecraft mc = Minecraft.getInstance(); if (!adresse.startsWith("lien:")) { aller(mc, adresse); return; } String cle = adresse.substring(5);
        Thread.ofVirtual().start(() -> { try {
            synchronized (Maison.class) { if (lien == null || !lien.vivant()) lien = new Lien(Path.of("nexus", "cles", "joueur.cle"), false); } int p = lien.vers(cle, "jeu"); mc.execute(() -> aller(mc, "127.0.0.1:" + p));
        } catch (IOException e) { com.mojang.logging.LogUtils.getLogger().warn("Liaison", e); mc.execute(() -> { if (mc.player != null) mc.player.displayClientMessage(Component.literal("La liaison ne s'ouvre pas : " + e.getMessage()), true); }); } });
    }
    private static void aller(Minecraft mc, String ou) {
        if (!ServerAddress.isValidAddress(ou)) return; boolean chezMoi = mc.isLocalServer(); if (mc.level != null) mc.level.disconnect();
        if (chezMoi) mc.disconnect(new GenericMessageScreen(Component.literal("Ton monde se ferme…"))); else mc.disconnect();
        ConnectScreen.startConnecting(new TitleScreen(), mc, ServerAddress.parseString(ou), new ServerData("Nexus", ou, ServerData.Type.OTHER), false, null);
    }

    static void pause(ScreenEvent.Init.Post e) {
        Minecraft mc = Minecraft.getInstance(); if (!(e.getScreen() instanceof PauseScreen p) || !p.showsPauseMenu() || mc.getSingleplayerServer() == null) return;
        e.addListener(Button.builder(Component.literal(Multivers.ouvert() ? "✦ Multivers : ouvert" : "✦ Ouvrir au multivers"), b -> mc.setScreen(new Ecran(mc.getSingleplayerServer()))).bounds(6, 6, 130, 20).build());
    }
    static class Ecran extends Ecrans.Base {
        static final String[] QUI = {"tous", "connus", "personne"}, DIT = {"Tout le monde peut venir", "Seulement ceux déjà rencontrés", "Personne n'entre"};
        final MinecraftServer s; EditBox nom; int qui; boolean relais, attend; String mot = "";
        Ecran(MinecraftServer s) { super("Multivers", 290, 174); this.s = s; JsonObject o = Multivers.reglages(s); if (o.has("accueil")) qui = Math.max(0, java.util.List.of(QUI).indexOf(o.get("accueil").getAsString())); relais = o.has("relais") && o.get("relais").getAsBoolean(); }
        @Override protected void init() {
            super.init(); JsonObject o = Multivers.reglages(s); String avant = nom != null ? nom.getValue() : o.has("nom") ? o.get("nom").getAsString() : s.getWorldData().getLevelName();
            nom = addRenderableWidget(new EditBox(font, gx + 12, gy + 42, 266, 16, Component.empty())); nom.setMaxLength(32); nom.setValue(avant.length() > 32 ? avant.substring(0, 32) : avant); nom.setEditable(!Multivers.ouvert());
        }
        @Override void dessin(GuiGraphics g, int mx, int my) {
            boolean la = Multivers.ouvert(); t(g, "✦ Ton univers dans le multivers", gx + 12, gy + 10, Ecrans.CLAIR); if (la) droite(g, "ouvert", gx + larg - 12, gy + 10, Ecrans.VERT); t(g, "Son nom", gx + 12, gy + 30, Ecrans.GRIS);
            bouton(g, mx, my, gx + 12, gy + 66, 266, 17, DIT[qui], !attend, false, () -> { qui = (qui + 1) % 3; if (la) lancer(); });
            bouton(g, mx, my, gx + 12, gy + 87, 266, 17, relais ? "Toujours par un relais : ton adresse reste cachée" : "En direct : plus rapide", !attend, false, () -> { relais = !relais; if (la) lancer(); });
            t(g, relais ? "Le relais ne voit que des messages chiffrés." : "En direct, les autres peuvent voir ton IP.", gx + 12, gy + 108, Ecrans.GRIS);
            t(g, "Qui vient peut construire et casser.", gx + 12, gy + 119, Ecrans.GRIS); t(g, "Ton monde s'éteint quand tu le quittes.", gx + 12, gy + 129, Ecrans.GRIS);
            bouton(g, mx, my, gx + 12, gy + 146, 120, 18, la ? "Fermer" : "Ouvrir", !attend, !la, () -> { if (la) { Multivers.fermer(s); mot = "Fermé"; nom.setEditable(true); } else lancer(); });
            String m = attend ? "Un instant…" : !mot.isEmpty() ? mot : Multivers.mot(); droite(g, court(m, 120), gx + larg - 12, gy + 151, Ecrans.VIF);
        }
        private void lancer() { attend = true; mot = ""; String n = nom.getValue(), q = QUI[qui]; boolean r = relais; Thread.ofVirtual().start(() -> { String non = Multivers.ouvrir(s, n, q, r); minecraft.execute(() -> { attend = false; mot = non == null ? "" : non; nom.setEditable(non != null); }); }); }
    }
    private Maison() {}
}
