package nexus.client;

import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.datafixers.util.Either;
import java.util.*;
import net.minecraft.Util;
import net.minecraft.client.*;
import net.minecraft.client.gui.*;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.tooltip.ClientTooltipComponent;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.inventory.tooltip.TooltipComponent;
import net.minecraft.world.phys.*;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.client.event.*;
import nexus.*;
import org.lwjgl.glfw.GLFW;

/** Garder la touche appuyée sur une pièce, dans un sac ou devant soi : une jauge se remplit, et sa scène s'ouvre. Un appui bref, sans rien viser d'un écran : le sommaire. */
final class LeconTouche {
    static final KeyMapping TOUCHE = new KeyMapping("key.nexus.scene", InputConstants.KEY_G, "key.categories.nexus"); private static final float DUREE = .55f; private static final int LARGE = 60; /** Un jeu qui saccade ne doit pas faire lâcher la jauge : la pièce reste « regardée » ce temps-là (ms). */ private static final long LENT = 500;
    private static String sujet; private static float jauge; private static long quand; /** Il faut relâcher avant d'en ouvrir une autre. */ private static boolean usee; private static long survol; private static double motX = -1, motY = -1;
    record Invite(float jauge) implements TooltipComponent {}

    static void brancher(IEventBus bus, IEventBus jeu) {
        bus.addListener((RegisterKeyMappingsEvent e) -> e.register(TOUCHE)); bus.addListener(LeconScene::nuanceurs); bus.addListener((RegisterClientTooltipComponentFactoriesEvent e) -> e.register(Invite.class, Ligne::new)); bus.addListener((RegisterClientReloadListenersEvent e) -> e.registerReloadListener((net.minecraft.server.packs.resources.ResourceManagerReloadListener) LeconsVues::recharger));
        bus.addListener((RegisterGuiLayersEvent e) -> e.registerAbove(net.neoforged.neoforge.client.gui.VanillaGuiLayers.CROSSHAIR, Registre.id("scene"), (g, t) -> dehors(g)));
        jeu.addListener((RenderTooltipEvent.GatherComponents e) -> { if (Minecraft.getInstance().screen == null) return; String s = LeconsVues.sujet(e.getItemStack()); if (s == null || TOUCHE.isUnbound() || LeconsVues.de(s).isEmpty()) return; survol = Util.getMillis(); e.getTooltipElements().add(Either.right(new Invite(tenir(s, null)))); });
        // dans une recherche, avant JEI, qui la prendrait : la lettre ne s'écrit pas si la souris vient de se poser sur la pièce ; sans bouger la souris, on écrit
        jeu.addListener(net.neoforged.bus.api.EventPriority.HIGHEST, (ScreenEvent.CharacterTyped.Pre e) -> { if (prise()) e.setCanceled(true); else { var m = Minecraft.getInstance().mouseHandler; motX = m.xpos(); motY = m.ypos(); } }); jeu.addListener(net.neoforged.bus.api.EventPriority.HIGHEST, (ScreenEvent.KeyPressed.Pre e) -> { if (TOUCHE.matches(e.getKeyCode(), e.getScanCode()) && Util.getMillis() - survol < LENT && bouge()) e.setCanceled(true); });
    }
    private static boolean bouge() { var m = Minecraft.getInstance().mouseHandler; return m.xpos() != motX || m.ypos() != motY; } private static boolean prise() { return Util.getMillis() - survol < LENT && appuyee() && bouge(); }
    /** Lue au clavier même : dans un écran, le jeu ne suit pas ses touches. */
    static boolean appuyee() { var k = TOUCHE.getKey(); long w = Minecraft.getInstance().getWindow().getWindow(); return k.getValue() >= 0 && (k.getType() == InputConstants.Type.MOUSE ? GLFW.glfwGetMouseButton(w, k.getValue()) == 1 : k.getType() == InputConstants.Type.KEYSYM && InputConstants.isKeyDown(w, k.getValue())); }

    /** À chaque image où cette pièce est regardée ; rend où en est la jauge. Pleine, la scène s'ouvre. sauf : celle qu'on regarde déjà. */
    static float tenir(String s, LeconsVues.Carte sauf) {
        long n = Util.getMillis(); float dt = Math.min(.1f, (n - quand) / 1000f); boolean suite = s.equals(sujet) && n - quand < LENT; quand = n; if (!suite) { sujet = s; jauge = 0; dt = 0; } boolean bas = appuyee(); if (!bas) usee = false; jauge = Math.clamp(jauge + (bas && !usee && bouge() ? dt / DUREE : -dt * 3), 0, 1);
        if (jauge >= 1) { usee = true; jauge = 0; var l = LeconsVues.de(s).stream().filter(c -> c != sauf).toList(); if (!l.isEmpty()) { Minecraft mc = Minecraft.getInstance(); Screen e = mc.screen; var w = mc.getWindow(); int x = e == null ? w.getGuiScaledWidth() / 2 : (int) (mc.mouseHandler.xpos() * w.getGuiScaledWidth() / w.getScreenWidth()), y = e == null ? w.getGuiScaledHeight() / 2 : (int) (mc.mouseHandler.ypos() * w.getGuiScaledHeight() / w.getScreenHeight()); mc.tell(() -> { if (mc.screen == e) LeconEcran.ouvrir(l.get(0), e, x, y); }); } return 1; } return jauge;
    }
    /** La touche, puis la barre qui se remplit. */
    static void jauge(GuiGraphics g, int x, int y, float k) { String t = TOUCHE.getTranslatedKeyMessage().getString().toUpperCase(Locale.ROOT); var f = Minecraft.getInstance().font; int l = Math.max(11, f.width(t) + 6); boolean bas = k > 0; g.fill(x, y + 1, x + l, y + 12, 0xFF5F6A88); g.fill(x, y + (bas ? 1 : 0), x + l, y + (bas ? 11 : 10), bas ? 0xFFFFB56E : 0xFFE8ECF8); g.drawString(f, t, x + (l - f.width(t) + 1) / 2, y + (bas ? 2 : 1), 0xFF1A1F30, false); int a = x + l + 4, n = LARGE - l - 4; if (n < 20) n = 20; g.fill(a, y + 4, a + n, y + 7, 0xFF2A3350); g.fill(a, y + 4, a + Math.round(n * k * (2 - k)), y + 7, Ecrans.VIF); }
    private record Ligne(float k) implements ClientTooltipComponent {
        Ligne(Invite i) { this(i.jauge); } private static final String MOT = "Voir comment ça marche";
        @Override public int getHeight() { return 15; } @Override public int getWidth(Font f) { return LARGE + 6 + f.width(MOT); }
        @Override public void renderImage(Font f, int x, int y, GuiGraphics g) { g.pose().pushPose(); g.pose().translate(0, 0, 400); jauge(g, x, y + 1, k); g.drawString(f, MOT, x + LARGE + 6, y + 3, k > 0 ? Ecrans.CLAIR : Ecrans.GRIS, false); g.pose().popPose(); }
    }

    // --- sans écran ouvert : ce qu'on vise, sinon ce qu'on tient ---------------------------------------------------------------------------------------------
    private static long depuis; private static boolean ouverte;
    private static String vise() {
        Minecraft mc = Minecraft.getInstance(); if (mc.hitResult instanceof BlockHitResult h && h.getType() == HitResult.Type.BLOCK) { Posee p = NexusClient.vise(h); String s = p != null ? LeconsVues.complet(p.pose.id()) : BuiltInRegistries.BLOCK.getKey(mc.level.getBlockState(h.getBlockPos()).getBlock()).toString(); if (s.equals("nexus:cadre_portail")) s = "nexus:anneau"; if (!LeconsVues.de(s).isEmpty()) return s; } return LeconsVues.sujet(mc.player.getMainHandItem());
    }
    private static void dehors(GuiGraphics g) {
        Minecraft mc = Minecraft.getInstance(); if (mc.screen != null || mc.player == null || mc.level == null) { depuis = 0; ouverte = true; return; } while (TOUCHE.consumeClick()) {} long n = Util.getMillis(); boolean bas = appuyee();
        if (!bas) { usee = false; if (depuis > 0 && !ouverte && n - depuis < 300) { mc.tell(() -> { if (mc.screen == null) mc.setScreen(new LeconsSommaire(null)); }); } depuis = 0; ouverte = false; return; }
        if (ouverte) return; if (depuis == 0) depuis = n; if (n - depuis < 120) return; motX = -1; String s = vise(); if (s == null || LeconsVues.de(s).isEmpty()) return; float k = tenir(s, null); if (k >= 1) ouverte = true; jauge(g, g.guiWidth() / 2 - LARGE / 2, g.guiHeight() / 2 + 24, k);
    }
    private LeconTouche() {}
}
