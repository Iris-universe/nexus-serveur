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
            case "fermer" -> mc.setScreen(null);
            case "vole" -> { mc.player.getAbilities().flying = true; mc.player.onUpdateAbilities(); }
            case "tenir" -> TENUES.add(q[1]); case "lacher" -> { TENUES.remove(q[1]); touche(mc, q[1]).setDown(false); }
            case "regard" -> { mc.player.setYRot(Float.parseFloat(q[1])); mc.player.setXRot(Float.parseFloat(q[2])); }
            case "etat" -> { f.println("O " + System.currentTimeMillis() + " passages=" + passages + " visites=" + visites + " penchees=" + penchees + " oeil=" + String.format(Locale.ROOT, "%.4f", mc.player.getEyeY()) + " monde=" + monde + " ecran=" + ecran); passages = penchees = visites = 0; }
            // jouer sans la vraie souris (l'écran virtuel plante quand le jeu la relâche) : outils/banc-pc/essai-heure.py. Les clics dans un écran sont en pixels de la fenêtre.
            case "utilise" -> { var m = Minecraft.class.getDeclaredMethod("startUseItem"); m.setAccessible(true); try { m.invoke(mc); } catch (java.lang.reflect.InvocationTargetException e) { f.println("X " + e.getCause()); } }
            case "attaque" -> casse = System.nanoTime() + (long) (Double.parseDouble(q[1]) * 1e9);
            case "frappe" -> { prise(mc, true); var m = Minecraft.class.getDeclaredMethod("startAttack"); m.setAccessible(true); try { m.invoke(mc); } catch (java.lang.reflect.InvocationTargetException e) { f.println("X " + e.getCause()); } }
            case "souris" -> { sx = Double.parseDouble(q[1]); sy = Double.parseDouble(q[2]); }
            case "clic" -> { sx = Double.parseDouble(q[1]); sy = Double.parseDouble(q[2]); int b = q.length > 3 ? Integer.parseInt(q[3]) : 0; if (mc.screen == null) { f.println("X pas d'écran"); break; } double k = mc.getWindow().getGuiScale(); mc.screen.mouseClicked(sx / k, sy / k, b); if (mc.screen != null) mc.screen.mouseReleased(sx / k, sy / k, b); }
            // garder le bouton : « appuie X Y », puis « lache » (visser, glisser)
            case "appuie" -> { sx = Double.parseDouble(q[1]); sy = Double.parseDouble(q[2]); double k = mc.getWindow().getGuiScale(); if (mc.screen != null) mc.screen.mouseClicked(sx / k, sy / k, 0); }
            case "lache" -> { double k = mc.getWindow().getGuiScale(); if (mc.screen != null) mc.screen.mouseReleased(sx / k, sy / k, 0); }
            case "molette" -> { double k = mc.getWindow().getGuiScale(); if (mc.screen != null) mc.screen.mouseScrolled(sx / k, sy / k, 0, Double.parseDouble(q[1])); else mc.player.getInventory().swapPaint(Double.parseDouble(q[1])); }
            // marcher pour de vrai jusqu'à X Z (« avant » tenu, un saut quand ça bute) ; « va » tout seul : s'arrêter
            case "va" -> { if (va != null) mc.options.keyUp.setDown(false); mc.options.keyJump.setDown(false); mc.options.keyShift.setDown(false); va = q.length < 3 ? null : new double[]{Double.parseDouble(q[1]), Double.parseDouble(q[2]), q.length > 3 ? Double.parseDouble(q[3]) : .12}; }
            case "case" -> mc.player.getInventory().selected = Integer.parseInt(q[1]);
            // les scènes animées (outils/banc-pc/essai-lecons.py) : « scene CLÉ T » l'ouvre et l'arrête à T ; « scenes » relit celles du disque ; « sommaire » ; « ou » : où on en est
            case "scenes" -> { var k = Class.forName("nexus.client.LeconsVues").getDeclaredMethod("recharger", net.minecraft.server.packs.resources.ResourceManager.class); k.setAccessible(true); k.invoke(null, mc.getResourceManager()); }
            case "scene" -> { var v = Class.forName("nexus.client.LeconsVues"); var k = Class.forName("nexus.client.LeconEcran"); if (mc.screen == null || !mc.screen.getClass().equals(k) || !lire(mc.screen, "carte").toString().contains("cle=" + q[1] + ",")) { var c = v.getDeclaredMethod("carte", String.class); c.setAccessible(true); var o = c.invoke(null, q[1]); if (o == null) { f.println("X pas de scène " + q[1]); break; } var m = k.getDeclaredMethod("ouvrir", o.getClass(), net.minecraft.client.gui.screens.Screen.class, int.class, int.class); m.setAccessible(true); m.invoke(null, o, null, -1, -1); mettre(mc.screen, "ouvre", 1f); }
                if (q.length > 2) { mettre(mc.screen, "q", Float.parseFloat(q[2])); mettre(mc.screen, "joue", false); mettre(mc.screen, "phrase", 1f); mettre(mc.screen, "fin", 0f); } }
            case "joue" -> mettre(mc.screen, "joue", true);
            case "sommaire" -> { var c = Class.forName("nexus.client.LeconsSommaire").getDeclaredConstructor(net.minecraft.client.gui.screens.Screen.class); c.setAccessible(true); mc.setScreen((net.minecraft.client.gui.screens.Screen) c.newInstance((Object) null)); }
            case "ou" -> { if (mc.screen != null && mc.screen.getClass().getSimpleName().equals("LeconEcran")) { var m = mc.screen.getClass().getDeclaredMethod("etat"); m.setAccessible(true); f.println("L " + m.invoke(mc.screen)); } else f.println("L " + (mc.screen == null ? "jeu" : mc.screen.getClass().getSimpleName())); }
            default -> {}
        }
    }
    private static Object lire(Object o, String n) throws ReflectiveOperationException { var g = o.getClass().getDeclaredField(n); g.setAccessible(true); return g.get(o); }
    private static void mettre(Object o, String n, Object v) throws ReflectiveOperationException { var g = o.getClass().getDeclaredField(n); g.setAccessible(true); g.set(o, v); }
    private double[] va;
    private void marcher(Minecraft mc) {
        if (va == null || mc.player == null) return; double x = va[0] - mc.player.getX(), z = va[1] - mc.player.getZ(), d = Math.hypot(x, z); var o = mc.options; if (d < va[2] || mc.screen != null) { o.keyUp.setDown(false); o.keyJump.setDown(false); o.keyShift.setDown(false); if (d < va[2]) va = null; return; }
        mc.player.setYRot((float) Math.toDegrees(Math.atan2(-x, z))); o.keyUp.setDown(true); o.keyShift.setDown(d < .45); /* à petits pas : il s'arrête où il faut */ o.keyJump.setDown(mc.player.horizontalCollision || mc.player.isInWater());
    }
    private long casse; private double sx = -1, sy;
    private static void prise(Minecraft mc, boolean v) throws ReflectiveOperationException { var g = net.minecraft.client.MouseHandler.class.getDeclaredField("mouseGrabbed"); g.setAccessible(true); g.set(mc.mouseHandler, v); }
    private void mains(Minecraft mc) {
        if (!Boolean.getBoolean("mesure.mains")) return; try { boolean c = System.nanoTime() < casse; prise(mc, c && mc.screen == null); if (casse != 0) { mc.options.keyAttack.setDown(c); if (!c) casse = 0; }
            if (mc.screen != null && sx >= 0) for (String n : new String[]{"xpos", "ypos"}) { var g = net.minecraft.client.MouseHandler.class.getDeclaredField(n); g.setAccessible(true); g.set(mc.mouseHandler, n.equals("xpos") ? sx : sy); } } catch (ReflectiveOperationException e) { f.println("X " + e); }
    }
    private void image() {
        ordres(); marcher(Minecraft.getInstance()); mains(Minecraft.getInstance());
        long t = System.nanoTime(); if (avant != 0) images.append(images.isEmpty() ? "" : ",").append(String.format(Locale.ROOT, "%.1f", (t - avant) / 1e6)); avant = t; var mc = Minecraft.getInstance();
        String e = mc.getOverlay() != null ? "chargement" : mc.screen != null ? mc.screen.getClass().getSimpleName() : mc.level == null ? "rien" : "jeu"; if (!e.equals(ecran)) f.println("E " + System.currentTimeMillis() + " " + (ecran = e));
        // « clic » : ouvrir ce qu'on tient. L'écran virtuel plante quand le jeu relâche la souris : on lui dit qu'elle l'est déjà
        var clic = new File(System.getProperty("mesure", "mesure.txt") + ".clic"); if (t - seconde > 1_000_000_000L && mc.player != null && clic.delete()) try { var g = net.minecraft.client.MouseHandler.class.getDeclaredField("mouseGrabbed"); g.setAccessible(true); g.set(mc.mouseHandler, false); var main = net.minecraft.world.InteractionHand.MAIN_HAND; if (mc.hitResult instanceof net.minecraft.world.phys.BlockHitResult h && h.getType() == net.minecraft.world.phys.HitResult.Type.BLOCK) mc.gameMode.useItemOn(mc.player, main, h); else mc.gameMode.useItem(mc.player, main); } catch (ReflectiveOperationException x) { f.println("X " + x); }
        if (t - seconde < 1_000_000_000L) return; seconde = t; Runtime r = Runtime.getRuntime(); long direct = 0; for (var p : ManagementFactory.getPlatformMXBeans(BufferPoolMXBean.class)) direct += p.getMemoryUsed();
        var l = mc.level; f.println("S " + System.currentTimeMillis() + " " + (r.totalMemory() - r.freeMemory() >> 20) + " " + (r.totalMemory() >> 20) + " " + (direct >> 20) + " " + tri() + " " + (l == null ? 0 : l.getEntityCount()) + " " + mc.options.getEffectiveRenderDistance() + " " + images); images.setLength(0);
        if (l != null) { var b = new StringBuilder("P " + System.currentTimeMillis()); for (var x : l.entitiesForRendering()) { String k = net.minecraft.world.entity.EntityType.getKey(x.getType()).toString(); if (k.contains("port")) { b.append(' ').append(k).append('@').append(x.blockPosition().toShortString().replace(" ", "")); try { b.append(x.getClass().getMethod("voit").invoke(x).equals(true) ? ":voit" : ":fermee"); } catch (ReflectiveOperationException y) {} } } f.println(b); }
    }
}
