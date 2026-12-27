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
    private void image() {
        long t = System.nanoTime(); if (avant != 0) images.append(images.isEmpty() ? "" : ",").append(String.format(Locale.ROOT, "%.1f", (t - avant) / 1e6)); avant = t; var mc = Minecraft.getInstance();
        String e = mc.getOverlay() != null ? "chargement" : mc.screen != null ? mc.screen.getClass().getSimpleName() : mc.level == null ? "rien" : "jeu"; if (!e.equals(ecran)) f.println("E " + System.currentTimeMillis() + " " + (ecran = e));
        if (t - seconde < 1_000_000_000L) return; seconde = t; Runtime r = Runtime.getRuntime(); long direct = 0; for (var p : ManagementFactory.getPlatformMXBeans(BufferPoolMXBean.class)) direct += p.getMemoryUsed();
        var l = mc.level; f.println("S " + System.currentTimeMillis() + " " + (r.totalMemory() - r.freeMemory() >> 20) + " " + (r.totalMemory() >> 20) + " " + (direct >> 20) + " " + tri() + " " + (l == null ? 0 : l.getEntityCount()) + " " + mc.options.getEffectiveRenderDistance() + " " + images); images.setLength(0);
    }
}
