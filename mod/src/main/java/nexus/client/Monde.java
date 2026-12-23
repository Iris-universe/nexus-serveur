package nexus.client;

import java.lang.reflect.*;
import java.util.*;
import net.minecraft.client.*;
import net.minecraft.client.multiplayer.*;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.server.IntegratedServer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.HitResult;

/**
 * Une partie, côté jeu : tout ce dont Minecraft croit n'avoir qu'un exemplaire (monde, joueur, dessin des terrains, caméra…, et les listes d'Immersive Portals).
 * Le temps d'une porte il y en a deux : celle qu'on joue, et celle d'en face qu'on construit à côté. `avec` fait passer le jeu dans l'autre le temps de quelques millisecondes.
 */
final class Monde {
    ClientLevel level; LocalPlayer joueur; LevelRenderer dessin;
    private MultiPlayerGameMode mode; private Entity oeil, viseE; private HitResult vise; private IntegratedServer solo; private boolean local; private Camera camera, cameraE; private int loin; private Portails portails;
    private Monde() {}
    /** Celle qu'on joue. */
    static Monde ici() { Monde m = new Monde(); if (Portails.LA) m.portails = new Portails(); m.prendre(); return m; }
    /** Une partie vide, qui se dessinera avec `d`. */
    static Monde neuf(LevelRenderer d, IntegratedServer solo) { Monde m = new Monde(); m.dessin = d; m.solo = solo; m.local = solo != null; m.camera = new Camera(); if (Portails.LA) m.portails = new Portails(); return m; }

    private void prendre() {
        Minecraft mc = Minecraft.getInstance(); level = mc.level; joueur = mc.player; dessin = mc.levelRenderer; mode = mc.gameMode; oeil = mc.cameraEntity; vise = mc.hitResult; viseE = mc.crosshairPickEntity; solo = mc.singleplayerServer; local = mc.isLocalServer;
        camera = mc.gameRenderer.mainCamera; cameraE = mc.getEntityRenderDispatcher().camera; loin = mc.options.serverRenderDistance; if (portails != null) portails.prendre();
    }
    void mettre() {
        Minecraft mc = Minecraft.getInstance(); mc.level = level; mc.player = joueur; mc.levelRenderer = dessin; mc.gameMode = mode; mc.cameraEntity = oeil; mc.hitResult = vise; mc.crosshairPickEntity = viseE; mc.singleplayerServer = solo; mc.isLocalServer = local;
        mc.gameRenderer.mainCamera = camera; mc.getEntityRenderDispatcher().setLevel(level); mc.getEntityRenderDispatcher().camera = cameraE; mc.options.serverRenderDistance = loin; mc.particleEngine.level = level; mc.getBlockEntityRenderDispatcher().level = level; if (portails != null) portails.mettre();
    }
    void avec(Runnable r) { Monde avant = ici(); mettre(); try { r.run(); } finally { prendre(); avant.mettre(); } }

    /** Ce qu'il faut pour s'en défaire, par petits morceaux, une image chacun. `rendu` reçoit le dessin vidé, qui resservira. */
    List<Runnable> ruines(java.util.function.Consumer<LevelRenderer> rendu) {
        List<Runnable> l = new ArrayList<>(); ClientLevel w = level;
        if (w != null) l.add(() -> avec(() -> net.neoforged.neoforge.common.NeoForge.EVENT_BUS.post(new net.neoforged.neoforge.event.level.LevelEvent.Unload(w))));
        if (portails != null) for (Object o : portails.contenu[1].values()) { LevelRenderer d = (LevelRenderer) o; if (d != dessin) l.add(() -> avec(() -> { d.setLevel(null); d.close(); Portails.finir(d); })); }
        l.add(() -> avec(() -> dessin.setLevel(null)));
        l.add(() -> { if (portails != null) portails.eteindre(); LevelRenderer d = dessin; level = null; joueur = null; mode = null; oeil = viseE = null; dessin = null; portails = null; rendu.accept(d); }); return l;
    }

    /** Immersive Portals garde une liste de mondes par nom de dimension, pour une seule connexion : chaque partie a la sienne. Tout par réflexion : il est facultatif. */
    private static final class Portails {
        static final boolean LA; private static final Field[] LISTES = new Field[3], VALEURS = new Field[3]; private static Method finir, eteindre;
        static {
            boolean la = false; if (net.neoforged.fml.ModList.get().isLoaded("immersive_portals_core")) try {
                Class<?> c = Class.forName("qouteall.imm_ptl.core.ClientWorldLoader"), n = Class.forName("qouteall.q_misc_util.dimension.DimensionIntId"); int i = 0; for (String s : List.of("CLIENT_WORLD_MAP", "WORLD_RENDERER_MAP", "RENDER_HELPER_MAP")) LISTES[i++] = c.getDeclaredField(s);
                VALEURS[0] = c.getDeclaredField("isInitialized"); VALEURS[1] = c.getDeclaredField("dimIdToDimTypeId"); VALEURS[2] = n.getDeclaredField("clientRecord"); for (Field f : LISTES) f.setAccessible(true); for (Field f : VALEURS) f.setAccessible(true);
                finir = Class.forName("qouteall.imm_ptl.core.ducks.IEWorldRenderer").getMethod("portal_fullyDispose"); eteindre = Class.forName("qouteall.imm_ptl.core.render.context_management.DimensionRenderHelper").getMethod("cleanUp"); la = true;
            } catch (ReflectiveOperationException | RuntimeException e) { com.mojang.logging.LogUtils.getLogger().warn("Immersive Portals a changé : passage sans lui", e); } LA = la;
        }
        final Map<?, ?>[] contenu = {Map.of(), Map.of(), Map.of()}; private final Object[] valeurs = {false, null, null};
        @SuppressWarnings("unchecked") private static Map<Object, Object> liste(int i) throws IllegalAccessException { return (Map<Object, Object>) LISTES[i].get(null); }
        void prendre() { try { for (int i = 0; i < 3; i++) { contenu[i] = new HashMap<>(liste(i)); valeurs[i] = VALEURS[i].get(null); } } catch (IllegalAccessException e) { throw new IllegalStateException(e); } }
        void mettre() { try { for (int i = 0; i < 3; i++) { Map<Object, Object> m = liste(i); m.clear(); m.putAll(contenu[i]); VALEURS[i].set(null, valeurs[i]); } } catch (IllegalAccessException e) { throw new IllegalStateException(e); } }
        static void finir(LevelRenderer d) { try { finir.invoke(d); } catch (ReflectiveOperationException e) { throw new IllegalStateException(e); } }
        void eteindre() { for (Object o : contenu[2].values()) try { eteindre.invoke(o); } catch (ReflectiveOperationException e) { throw new IllegalStateException(e); } }
    }
    /** À l'échange : Immersive Portals oublie ce qu'il suivait dans le monde quitté (ses propres listes sont déjà à part). */
    static void oublier() {
        if (!Portails.LA) return; try { net.neoforged.neoforge.common.NeoForge.EVENT_BUS.post((net.neoforged.bus.api.Event) Class.forName(NETTOYAGE).getConstructor().newInstance()); } catch (ReflectiveOperationException e) { com.mojang.logging.LogUtils.getLogger().warn("Immersive Portals", e); }
    }
    private static final String NETTOYAGE = "de.nick1st.imm_ptl.events.ClientCleanupEvent";
}
