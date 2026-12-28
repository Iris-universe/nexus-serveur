package nexus.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import java.util.*;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.*;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.client.event.*;
import net.neoforged.neoforge.network.PacketDistributor;
import nexus.*;
import qouteall.imm_ptl.core.*;
import qouteall.imm_ptl.core.portal.Portal;

/**
 * Une porte qui n'est pas encore ouverte (Porte.prepare) : un voile plein la couvre, et derrière lui l'autre monde se dessine déjà, le temps que ses terrains soient construits.
 * Ce jeu dit au serveur où il en est ; quand le cadre est chargé et que tout est là, elle s'ouvre et le voile se dissipe sur une vue finie. Derrière le voile on ne dessine plus dès que c'est prêt : attendre ne coûte rien.
 */
public final class Voile {
    private static final org.slf4j.Logger JOURNAL = com.mojang.logging.LogUtils.getLogger(); private static final boolean ESSAI = System.getProperty("nexus.essai.voyage") != null;
    /** Le voile se dissipe en tant de ms ; l'image de derrière est finie après tant de tours sans rien à construire. */ private static final int FOND = 450, CALME = 4;
    private static final class Etat {
        final Porte p; final boolean avant; boolean chaud, vue; int calme, dit = -1; long tour = -1, ouverte, finie; final long nee = Util.getMillis(); final List<Float> images = new ArrayList<>(); Etat(Porte p) { this.p = p; avant = p.prepare(); }
        float alpha() { return ouverte == 0 ? avant ? 1 : 0 : !avant ? 0 : Mth.clamp(1 - (Util.getMillis() - ouverte) / (float) FOND, 0, 1); }
    }
    /** Essais : toutes les images des 6 s qui suivent une ouverture, passage compris. */ private static final List<Float> APRES = new ArrayList<>(); private static boolean suit; private static long debut;
    private static final Map<Porte, Etat> ETATS = new WeakHashMap<>(); private static long image, tour;

    private static void tour() {
        Minecraft mc = Minecraft.getInstance(); if (mc.level == null || mc.player == null) { ETATS.clear(); return; } tour++;
        for (ClientLevel w : Ouvertures.mondes((ClientLevel) mc.player.level())) for (var e : w.entitiesForRendering()) if (e instanceof Porte p && !p.faille() && (p.prepare() || ESSAI && p.tickCount < 5) && !ETATS.containsKey(p)) ETATS.put(p, new Etat(p));
        for (Etat e : List.copyOf(ETATS.values())) { if (e.p.isRemoved() && !(ESSAI && e.ouverte != 0 && !e.vue)) { ETATS.remove(e.p); continue; } suivre(mc, e); }
    }
    private static void suivre(Minecraft mc, Etat e) {
        Porte p = e.p; long t = Util.getMillis(); if (!p.prepare() && e.ouverte == 0) { e.ouverte = t; if (ESSAI && p.level() == mc.level && p.distanceToSqr(mc.player) < 100 && !suit) { suit = true; debut = t; APRES.clear(); } }
        boolean scene = !p.scene().isEmpty(), la = scene ? p.montre : terrains(p) == 1 && dessinee(e); if (la) e.calme++; else e.calme = 0;
        if (e.ouverte == 0) {
            if (scene || p.distanceToSqr(mc.player) > 40 * 40) return; float f = terrains(p); boolean regarde = p.level() == mc.level && mc.levelRenderer.getFrustum().isVisible(p.getBoundingBoxForCulling()) && Vues.compteDans(p);
            if (f == 1 && e.calme >= CALME) e.chaud = true; int a = f < 1 ? (int) (f * 80) : e.chaud || !regarde ? 100 : 85; if (p.dehors() && !Bascule.prete()) a = Math.min(a, 90);
            if (a != e.dit && mc.getConnection() != null) { if (ESSAI) JOURNAL.info("Préparer {} : {} % après {} ms (terrain {} %, connexion {})", p.destination(), a, t - e.nee, Math.round(f * 100), !p.dehors() ? "inutile" : Bascule.prete() ? "prête" : "en cours"); e.dit = a; PacketDistributor.sendToServer(new Reseau.Avance("porte:" + p.getUUID(), a)); } return;
        }
        if (e.finie == 0 && (scene ? la : e.calme >= CALME)) e.finie = t - (scene ? 0 : CALME * 50);
        if (ESSAI && !e.vue && t - e.ouverte > 6000) { e.vue = true; List<Float> l = new ArrayList<>(e.images); Collections.sort(l); JOURNAL.info("Première vue vers {} depuis {} : {} après l'ouverture ({}) | les 6 s qui suivent : pire image {} ms, {} au-dessus de 50 ms, médiane {} ms, {} images", p.destination(), p.blockPosition().toShortString(), e.finie == 0 ? "jamais complète" : "complète " + Math.max(0, e.finie - e.ouverte) + " ms", e.avant ? "préparée" : "à froid", l.isEmpty() ? 0 : Math.round(l.getLast()), l.stream().filter(x -> x > 50).count(), l.isEmpty() ? 0 : l.get(l.size() / 2), l.size()); }
        if (ESSAI ? e.vue || t - e.ouverte > 60_000 : e.alpha() == 0) { if (!p.prepare()) ETATS.remove(p); }
    }
    /** De 0 à 1 : le terrain d'en face reçu, près de l'arrivée. Sans Immersive Portals, il n'y a rien à voir d'avance. */
    private static float terrains(Porte p) { return !Ouvertures.LA ? 1 : p.fenetre() ? Vrai.terrains(p) : 0; }
    private static boolean dessinee(Etat e) { return !Ouvertures.LA || e.tour >= tour - 2 && Vrai.finie(e.p); }

    private static final class Vrai {
        static List<Portal> de(Porte p) { Vec3 c = p.position().add(0, p.milieu(), 0); return IPMcHelper.getNearbyPortalList((ClientLevel) p.level(), c, 1, q -> "nexus".equals(q.portalTag) && q.getOriginPos().distanceToSqr(c) < .01); }
        /** Jamais getOptionalWorld ici : il créerait le monde. */
        static ClientLevel monde(Portal q) { if (ClientWorldLoader.getIsInitialized()) for (ClientLevel w : ClientWorldLoader.getClientWorlds()) if (w.dimension() == q.getDestDim()) return w; return null; }
        static float terrains(Porte p) {
            for (Portal q : de(p)) { ClientLevel w = monde(q); if (w == null) return 0; int x = Mth.floor(q.getDestPos().x) >> 4, z = Mth.floor(q.getDestPos().z) >> 4, r = w.dimension().location().getPath().startsWith("miroir") ? 1 : Math.clamp(Minecraft.getInstance().options.getEffectiveRenderDistance() - 1, 1, 3), n = 0;
                for (int a = -r; a <= r; a++) for (int b = -r; b <= r; b++) if (w.getChunkSource().hasChunk(x + a, z + b)) n++; return n / (float) ((2 * r + 1) * (2 * r + 1)); } return 0;
        }
        static boolean finie(Porte p) { for (Portal q : de(p)) { ClientLevel w = monde(q); LevelRenderer d = w == null ? null : ClientWorldLoader.WORLD_RENDERER_MAP.get(w.dimension()); return d != null && d.hasRenderedAllSections() && w.isLightUpdateQueueEmpty(); } return false; }
    }
    private static Etat etat(net.minecraft.world.level.Level l, Vec3 milieu) { for (Etat e : ETATS.values()) if (e.p.level() == l && e.p.position().add(0, e.p.milieu(), 0).distanceToSqr(milieu) < .01) return e; return null; }
    /** Faut-il dessiner ce qu'il y a derrière ? Appelée quand on va le faire : c'est aussi comme ça qu'on sait que ça l'a été. */
    static boolean cache(net.minecraft.world.level.Level l, Vec3 milieu) {
        if (ETATS.isEmpty()) return false; Etat e = etat(l, milieu); if (e == null) return false; if (e.ouverte == 0 && (e.chaud || e.p.taille < .96f || !e.p.prepare())) return e.p.prepare(); e.tour = tour; return false;
    }
    /** Pas encore ouverte : on n'entend rien de l'autre côté. */
    static boolean muette(net.minecraft.world.level.Level l, Vec3 milieu) { if (ETATS.isEmpty()) return false; Etat e = etat(l, milieu); return e != null && e.p.prepare(); }

    /** Après les portes : il les couvre. */
    private static void dessin(RenderLevelStageEvent e) {
        if (e.getStage() != RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS || ETATS.isEmpty()) return; Minecraft mc = Minecraft.getInstance(); Vec3 o = e.getCamera().getPosition(); float k = e.getPartialTick().getGameTimeDeltaPartialTick(false); boolean un = false; var b = mc.renderBuffers().bufferSource();
        for (Etat x : ETATS.values()) {
            Porte p = x.p; float a = x.alpha(); if (a <= 0 || p.isRemoved() || p.level() != mc.level || p.distanceToSqr(o) > 96 * 96) continue; PoseStack ps = e.getPoseStack(); ps.pushPose(); ps.translate(p.getX() - o.x, p.getY() + p.milieu() - o.y, p.getZ() - o.z); ps.mulPose(Axis.YP.rotationDegrees(-p.getYRot()));
            double y = Math.toRadians(p.getYRot()); ps.translate(0, 0, (o.z - p.getZ()) * Math.cos(y) - (o.x - p.getX()) * Math.sin(y) < 0 ? -.035 : .035); float t = (p.tickCount + k) / 20, g = Mth.lerp(k, p.tailleAvant, p.taille);
            var v = b.getBuffer(RenderType.debugQuads()); if (p.grande()) Passages.voile(p, g, t, ps.last(), v, a); else Voyages.PorteVue.voile(g, t, ps, v, a, p.sorte().equals(Acces.TABLETTE)); ps.popPose(); un = true;
        }
        if (un) b.endBatch(RenderType.debugQuads());
    }
    static void brancher(IEventBus jeu) {
        jeu.addListener((ClientTickEvent.Post e) -> tour()); jeu.addListener(Voile::dessin); jeu.addListener((ClientPlayerNetworkEvent.LoggingOut e) -> ETATS.clear());
        if (ESSAI) jeu.addListener((RenderFrameEvent.Post e) -> { long t = System.nanoTime(); float ms = image == 0 ? 0 : (t - image) / 1e6f; image = t; if (suit) { APRES.add(ms); if (Util.getMillis() - debut > 6000) { suit = false; JOURNAL.info("Depuis l'ouverture : pire image {} ms, {} au-dessus de 50 ms, {} images en 6 s", Math.round(Collections.max(APRES)), APRES.stream().filter(x -> x > 50).count(), APRES.size()); } } for (Etat x : ETATS.values()) if (x.ouverte != 0 && !x.vue && x.images.size() < 5000) x.images.add(ms); });
    }
    private Voile() {}
}
