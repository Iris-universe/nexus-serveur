package nexus.client;

import java.lang.invoke.*;
import java.util.*;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.lwjgl.opengl.GL11;

/**
 * Immersive Portals (facultatif) dessine le monde d'une porte dans un pochoir : seuls les points du cadre portent le numéro de sa couche. À la fin de ce monde le pochoir est encore en place,
 * donc une passe sur l'image s'arrête d'elle-même au bord. Pour le monde de devant, il faut l'inverse : percer un trou là où étaient ses portes. Tout par réflexion.
 */
final class Pochoir {
    private static final boolean LA; private static MethodHandle rend, couche, porte, dest, aire, borner, moteur, fond; private static Object normal;
    static {
        boolean la = false; if (net.neoforged.fml.ModList.get().isLoaded("immersive_portals_core")) try {
            var l = MethodHandles.publicLookup(); String R = "qouteall.imm_ptl.core.render."; Class<?> r = Class.forName(R + "context_management.PortalRendering"), p = Class.forName("qouteall.imm_ptl.core.portal.Portal"), g = Class.forName("qouteall.imm_ptl.core.IPCGlobal"), s = Class.forName(R + "renderer.RendererUsingStencil"), m = Class.forName(R + "renderer.PortalRenderer"); var b = boolean.class;
            rend = l.findStatic(r, "isRendering", MethodType.methodType(b)); couche = l.findStatic(r, "getPortalLayer", MethodType.methodType(int.class)); porte = l.findStatic(r, "getRenderingPortal", MethodType.methodType(p)).asType(MethodType.methodType(Object.class)); dest = l.findVirtual(p, "getDestPos", MethodType.methodType(Vec3.class)).asType(MethodType.methodType(Vec3.class, Object.class));
            fond = l.findVirtual(p, "isFuseView", MethodType.methodType(b)).asType(MethodType.methodType(b, Object.class));
            aire = l.findStatic(Class.forName(R + "ViewAreaRenderer"), "renderPortalArea", MethodType.methodType(void.class, p, Vec3.class, Matrix4f.class, Matrix4f.class, b, b, b, b)).asType(MethodType.methodType(void.class, Object.class, Vec3.class, Matrix4f.class, Matrix4f.class, b, b, b, b));
            borner = l.findStatic(s, "clampStencilValue", MethodType.methodType(void.class, int.class)); moteur = l.findStaticGetter(g, "renderer", m).asType(MethodType.methodType(Object.class)); normal = s; la = true;
        } catch (ReflectiveOperationException e) { com.mojang.logging.LogUtils.getLogger().warn("Immersive Portals a changé : pas de shader d'univers", e); rend = null; }
        LA = la;
    }
    private static IllegalStateException non(Throwable t) { return new IllegalStateException(t); }
    /** Peut-on découper au bord d'une porte ? Sans portes, il n'y a rien à découper. */
    static boolean possible() { if (LA) try { Object m = (Object) moteur.invokeExact(); return m != null && m.getClass() == normal; } catch (Throwable t) { throw non(t); } return !net.neoforged.fml.ModList.get().isLoaded("immersive_portals_core"); }
    /** 0 : le monde du joueur ; 1 : derrière une porte ; 2 : une porte vue dans une porte. */
    static int couche() { if (!LA) return 0; try { return (int) couche.invokeExact(); } catch (Throwable t) { throw non(t); } }
    /** L'endroit que montre la porte qu'on dessine, ou null. */
    static Vec3 la() { if (!LA) return null; try { return (boolean) rend.invokeExact() ? (Vec3) dest.invokeExact((Object) porte.invokeExact()) : null; } catch (Throwable t) { throw non(t); } }

    /** On dessine le monde d'en face, à travers un plan de rencontre : pas de ciel, et la même profondeur que le monde de devant. */
    static boolean fondue() { if (!LA) return false; try { return (boolean) rend.invokeExact() && (boolean) fond.invokeExact((Object) porte.invokeExact()); } catch (Throwable t) { throw non(t); } }

    /** Les portes dessinées dans chaque couche de cette image. */
    private static final List<List<Object>> VUES = new ArrayList<>();
    private static List<Object> vues(int n) { while (VUES.size() <= n) VUES.add(new ArrayList<>()); return VUES.get(n); }
    static void image() { VUES.forEach(List::clear); }
    /** Le monde de cette couche est fini : sa porte compte pour celle de devant. Rend les portes qu'il montrait lui-même. */
    static List<Object> finir(int n) { if (n > 0) try { vues(n - 1).add((Object) porte.invokeExact()); } catch (Throwable t) { throw non(t); } List<Object> l = List.copyOf(vues(n)); vues(n).clear(); return l; }
    /** Après ça, une passe ne touche que cette couche, sans les portes qu'elle montre. */
    static void percer(int n, List<Object> portes, Matrix4f vue, Matrix4f projection) {
        if (portes.isEmpty()) return; GL11.glEnable(GL11.GL_STENCIL_TEST); GL11.glStencilMask(255); GL11.glStencilFunc(GL11.GL_EQUAL, n, 255); GL11.glStencilOp(GL11.GL_KEEP, GL11.GL_KEEP, GL11.GL_INCR);
        try { for (Object p : portes) aire.invokeExact(p, Vec3.ZERO, vue, projection, true, false, false, true); } catch (Throwable t) { throw non(t); } GL11.glStencilOp(GL11.GL_KEEP, GL11.GL_KEEP, GL11.GL_KEEP);
    }
    static void reboucher(int n, List<Object> portes) {
        if (portes.isEmpty()) return; try { borner.invokeExact(n); } catch (Throwable t) { throw non(t); } GL11.glStencilFunc(n > 0 ? GL11.GL_EQUAL : GL11.GL_ALWAYS, n, 255); GL11.glStencilOp(GL11.GL_KEEP, GL11.GL_KEEP, GL11.GL_KEEP); if (n == 0) GL11.glDisable(GL11.GL_STENCIL_TEST);
    }
    private Pochoir() {}
}
