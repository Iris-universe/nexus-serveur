package mesure;

import java.io.*;
import java.lang.management.*;
import java.util.Locale;
import net.minecraft.client.Minecraft;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import net.neoforged.neoforge.common.NeoForge;

/** Le chronomètre du banc : la durée de chaque image, la mémoire, l'écran affiché. Une ligne par seconde dans -Dmesure=FICHIER. Ne change rien au jeu, et n'est pas dans le modpack. */
@Mod(value = "mesure", dist = Dist.CLIENT)
public final class Mesure {
    private final PrintWriter f; private long avant, seconde; private final StringBuilder images = new StringBuilder(); private String ecran = "?";
    private static long tri() { long t = 0; for (var g : ManagementFactory.getGarbageCollectorMXBeans()) t += Math.max(0, g.getCollectionTime()); return t; }
    public Mesure() throws IOException {
        f = new PrintWriter(new FileWriter(System.getProperty("mesure", "mesure.txt")), true); f.println("D " + System.currentTimeMillis() + " " + ManagementFactory.getRuntimeMXBean().getStartTime());
        NeoForge.EVENT_BUS.addListener((RenderFrameEvent.Post e) -> image());
    }
    // --- « ordre » : des gestes pour outils/banc-pc/essai-premier.py, un par ligne ; et ce qui s'est retourné, compté à chaque image
    private String monde = "?"; private int passages, penchees, visites; private static final java.util.Set<String> TENUES = new java.util.HashSet<>();
    private void ordres() {
        var mc = Minecraft.getInstance(); if (mc.player == null) return; String m = mc.player.level().dimension().location().toString(); if (!m.equals(monde)) { passages++; monde = m; }
        try { var a = Class.forName("nexus.client.Ailleurs"); if (a.getMethod("dedans").invoke(null).equals(true)) { visites++; var v = a.getDeclaredField("vueMc"); v.setAccessible(true); var x = (org.joml.Matrix4f) v.get(null); if (Math.abs(x.m01()) > .02 || x.m11() < 0) penchees++; } } catch (ReflectiveOperationException e) {}
        var o = new File(System.getProperty("mesure", "mesure.txt") + ".ordre"); if (o.exists()) try { var l = java.nio.file.Files.readAllLines(o.toPath()); o.delete(); for (String q : l) ordre(mc, q.split(" ")); } catch (IOException | ReflectiveOperationException e) { f.println("X " + e); }
        for (String k : TENUES) touche(mc, k).setDown(true);
    }
    private static net.minecraft.client.KeyMapping touche(Minecraft mc, String k) { return k.equals("saut") ? mc.options.keyJump : k.equals("avant") ? mc.options.keyUp : mc.options.keyShift; }
    private void ordre(Minecraft mc, String[] q) throws ReflectiveOperationException {
        switch (q[0]) {
            case "inventaire" -> { var g = net.minecraft.client.MouseHandler.class.getDeclaredField("mouseGrabbed"); g.setAccessible(true); g.set(mc.mouseHandler, false); mc.setScreen(new net.minecraft.client.gui.screens.inventory.InventoryScreen(mc.player)); }
            // l'écran virtuel plante quand la souris est relâchée puis déplacée : ces gestes passent par le jeu, pas par elle
            case "utiliser" -> { var g = net.minecraft.client.MouseHandler.class.getDeclaredField("mouseGrabbed"); g.setAccessible(true); g.set(mc.mouseHandler, false); if (mc.hitResult instanceof net.minecraft.world.phys.BlockHitResult h && h.getType() == net.minecraft.world.phys.HitResult.Type.BLOCK) mc.gameMode.useItemOn(mc.player, net.minecraft.world.InteractionHand.MAIN_HAND, h); }
            case "case" -> mc.gameMode.handleInventoryMouseClick(mc.player.containerMenu.containerId, Integer.parseInt(q[1]), 0, net.minecraft.world.inventory.ClickType.valueOf(q[2]), mc.player);
            case "dire" -> mc.getConnection().sendChat(String.join(" ", q).substring(5)); case "commande" -> { var c = String.join(" ", q).substring(9); if (!net.neoforged.neoforge.client.ClientCommandHandler.runCommand(c)) mc.getConnection().sendCommand(c); }
            case "fermerCoffre" -> { if (mc.player.containerMenu != mc.player.inventoryMenu) mc.player.closeContainer(); }
            case "reapparaitre" -> { if (!mc.player.isAlive()) mc.player.respawn(); if (mc.screen instanceof net.minecraft.client.gui.screens.DeathScreen) mc.setScreen(null); }
            case "quitter" -> { var s = new net.minecraft.client.gui.screens.PauseScreen(true); mc.setScreen(s); var m = net.minecraft.client.gui.screens.PauseScreen.class.getDeclaredMethod("onDisconnect"); m.setAccessible(true); m.invoke(s); }
            case "fermer" -> mc.setScreen(null);
            case "vole" -> { mc.player.getAbilities().flying = true; mc.player.onUpdateAbilities(); }
            case "tenir" -> TENUES.add(q[1]); case "lacher" -> { TENUES.remove(q[1]); touche(mc, q[1]).setDown(false); }
            case "regard" -> { mc.player.setYRot(Float.parseFloat(q[1])); mc.player.setXRot(Float.parseFloat(q[2])); }
            case "etat" -> { f.println("O " + System.currentTimeMillis() + " passages=" + passages + " visites=" + visites + " penchees=" + penchees + " oeil=" + String.format(Locale.ROOT, "%.4f", mc.player.getEyeY()) + " monde=" + monde + " ecran=" + ecran); passages = penchees = visites = 0; }
            default -> {}
        }
    }
    private void image() {
        ordres();
        long t = System.nanoTime(); if (avant != 0) images.append(images.isEmpty() ? "" : ",").append(String.format(Locale.ROOT, "%.1f", (t - avant) / 1e6)); avant = t; var mc = Minecraft.getInstance();
        String e = mc.getOverlay() != null ? "chargement" : mc.screen != null ? mc.screen.getClass().getSimpleName() : mc.level == null ? "rien" : "jeu"; if (!e.equals(ecran)) f.println("E " + System.currentTimeMillis() + " " + (ecran = e));
        // « clic » : ouvrir ce qu'on tient. L'écran virtuel plante quand le jeu relâche la souris : on lui dit qu'elle l'est déjà
        var clic = new File(System.getProperty("mesure", "mesure.txt") + ".clic"); if (t - seconde > 1_000_000_000L && mc.player != null && clic.delete()) try { var g = net.minecraft.client.MouseHandler.class.getDeclaredField("mouseGrabbed"); g.setAccessible(true); g.set(mc.mouseHandler, false); var main = net.minecraft.world.InteractionHand.MAIN_HAND; if (mc.hitResult instanceof net.minecraft.world.phys.BlockHitResult h && h.getType() == net.minecraft.world.phys.HitResult.Type.BLOCK) mc.gameMode.useItemOn(mc.player, main, h); else mc.gameMode.useItem(mc.player, main); } catch (ReflectiveOperationException x) { f.println("X " + x); }
        if (t - seconde < 1_000_000_000L) return; seconde = t; Runtime r = Runtime.getRuntime(); long direct = 0; for (var p : ManagementFactory.getPlatformMXBeans(BufferPoolMXBean.class)) direct += p.getMemoryUsed();
        var l = mc.level; f.println("S " + System.currentTimeMillis() + " " + (r.totalMemory() - r.freeMemory() >> 20) + " " + (r.totalMemory() >> 20) + " " + (direct >> 20) + " " + tri() + " " + (l == null ? 0 : l.getEntityCount()) + " " + mc.options.getEffectiveRenderDistance() + " " + images); images.setLength(0);
        if (l != null) { var b = new StringBuilder("P " + System.currentTimeMillis()); for (var x : l.entitiesForRendering()) { String k = net.minecraft.world.entity.EntityType.getKey(x.getType()).toString(); if (k.contains("port")) { b.append(' ').append(k).append('@').append(x.blockPosition().toShortString().replace(" ", "")); try { b.append(x.getClass().getMethod("voit").invoke(x).equals(true) ? ":voit" : ":fermee"); } catch (ReflectiveOperationException y) {} } } f.println(b); }
    }
}
