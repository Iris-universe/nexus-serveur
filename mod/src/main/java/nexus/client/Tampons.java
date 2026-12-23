package nexus.client;

import java.util.ArrayDeque;

/** Les tampons d'envoi de Sodium (16 Mo chacun), que chaque nouveau monde refaisait : jusqu'à 180 ms d'arrêt au passage. Ils passent d'un monde à l'autre, et les deux premiers se font d'avance. */
public final class Tampons {
    private static final int PLACES = 3;
    private static final ArrayDeque<Object> LIBRES = new ArrayDeque<>();
    private static boolean fait;

    public static Object prendre() { return LIBRES.poll(); }
    /** Faux : il n'y a plus de place, qu'il soit détruit. */
    public static boolean rendre(Object t) { return LIBRES.size() < PLACES && LIBRES.add(t); }
    /** En jeu calme, sur le fil du dessin. Sans Sodium, rien. */
    static void davance() {
        if (fait) return; fait = true; if (!net.neoforged.fml.ModList.get().isLoaded("sodium")) return;
        try {
            String s = "net.caffeinemc.mods.sodium.client."; Class<?> d = Class.forName(s + "gl.device.RenderDevice"), l = Class.forName(s + "gl.device.CommandList"); var m = Class.forName(s + "render.chunk.region.RenderRegionManager").getDeclaredMethod("createStagingBuffer", l); m.setAccessible(true);
            d.getMethod("enterManagedCode").invoke(null);
            try { Object c = d.getMethod("createCommandList").invoke(d.getField("INSTANCE").get(null)); Object a = m.invoke(null, c), b = m.invoke(null, c); rendre(a); rendre(b); } finally { d.getMethod("exitManagedCode").invoke(null); }
        } catch (ReflectiveOperationException | RuntimeException e) { com.mojang.logging.LogUtils.getLogger().warn("Tampons de Sodium pas faits d'avance : {}", e.toString()); }
    }
}
