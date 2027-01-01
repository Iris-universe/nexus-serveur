package nexus.client;

import com.mojang.blaze3d.pipeline.*;
import java.util.*;
import net.minecraft.client.*;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.IEventBus;
import nexus.Porte;
import nexus.client.aisance.Aisance;
import nexus.scene.*;
import org.joml.*;

/**
 * Une faille en trou de ver, côté joueur (docs/TROU-DE-VER.md) : ce qui entoure ses deux bouches, son dessin par-dessus l'image, et le passage.
 * Chaque image du jeu refait au plus une face d'une bouche (scene/Autour) : autant qu'une porte ouverte. Entre le moment où l'œil entre et celui où le serveur a déplacé le corps, l'autre côté se dessine avec ces faces : rien ne saute.
 */
final class Trous {
    /** Le décor d'une bouche : un monde de Minecraft, ou une scène ; son milieu, et vers où elle regarde, en degrés. */
    record Cote(String cle, ClientLevel monde, Visite scene, Vector3d milieu, double lacet, /** Du sol à son milieu : les yeux de qui marche là. */ double haut) { double sol() { return milieu.y - haut; } }
    final Bouche b; final float rayon; private final Map<String, Autour> autour = new HashMap<>(); private double prete = -1; /** Le passage en cours : par où, depuis quand, vers quel monde. */ Trou.Passage passage; private long depuis; private net.minecraft.resources.ResourceKey<Level> vers; private Vec3 avant; private Level avantMonde; private long essai;
    Trous(String forme, double t, boolean ouverte) { rayon = Trou.rayon(forme); b = ouverte ? Bouche.ouverte(t) : new Bouche(t); }
    private static Minecraft mc() { return Minecraft.getInstance(); }
    Autour autour(Cote c) { return c == null ? null : autour.computeIfAbsent(c.cle, k -> new Autour()); }
    boolean vue(Cote c) { Autour a = c == null ? null : autour.get(c.cle); return a != null && a.complet(); }
    void jeter() { autour.values().forEach(Autour::close); autour.clear(); }
    static int cote() { return Aisance.cran() > 2 ? 256 : switch (Aisance.profil()) { case LEGER -> 256; case NORMAL -> 512; case BEAU -> 768; }; }
    /** De 0, l'écume, à 1 : l'autre monde paraît quand on a tout ce qui l'entoure. */
    private float pret(boolean la, double t) { if (!la) return 0; if (prete < 0) prete = t; return (float) java.lang.Math.min(1, (t - prete) / .35); }

    // --- peindre ce qui l'entoure ------------------------------------------------------------------------------------------------------
    /** Combien de millisecondes entre deux faces : ce que coûte une bouche ne dépend pas du nombre d'images par seconde. */ private static int pause() { return Aisance.cran() > 2 ? 66 : switch (Aisance.profil()) { case LEGER -> 33; case NORMAL -> 16; case BEAU -> 0; }; }
    private static long derniere; private static int tour;
    /** Quel côté refaire à cette image ; null : aucun. Ce qui n'a jamais été vu d'abord, à chaque image ; puis une face sur quatre pour ce côté-ci, qui ne se voit que sur le bord. */
    Cote aFaire(Cote ici, Cote la) { boolean i = ici != null, l = la != null, pi = i && !vue(ici), pl = l && !vue(la); long t = net.minecraft.Util.getMillis(); if (!pi && !pl && t - derniere < pause()) return null; derniere = t; if (pl) return la; if (pi) return ici; return l && (!i || ++tour % 4 != 0) ? la : ici; }
    /** La face la plus utile : celle vers où part un rayon qui entre tout droit, ou, de ce côté-ci, celle qui est derrière l'œil. */
    int face(Cote c, Cote ici, Cote la, Vector3dc oeil) { Vector3f n = new Vector3f((float) (ici.milieu.x - oeil.x()), (float) (ici.milieu.y - oeil.y()), (float) (ici.milieu.z - oeil.z())); if (n.lengthSquared() < 1e-6) n.set(0, 0, 1); n.normalize(); if (c == la && c != ici) n = miroir(ici, la).transform(n); else n.negate(); return autour(c).prochaine(n); }
    void scene(Cote c, int f) { Visite x = c.scene; if (x == null || !x.prete()) return; double h = x.heure(); autour(c).peindre(f, cote(), (vue, pr) -> x.peintre.partout(new Peintre.Image(vue, pr, c.milieu, h, x.horloges, x.mobiles(h, null), x.futur(), x.dresses(h), 0), null)); mc().getMainRenderTarget().bindWrite(true); }
    /** L'image principale vient d'être dessinée avec cette vue et un quart de tour de haut : en prendre le carré du milieu. */
    void prendre(Cote c, int f, RenderTarget r) { autour(c).prendre(f, r.getColorTextureId(), r.getDepthTextureId(), r.width, r.height, Autour.projection(.05f, mc().gameRenderer.getDepthFar()), cote()); }
    /** Un quart de tour de haut, sur toute la largeur de l'écran. */ static Matrix4f projection() { var w = mc().getMainRenderTarget(); return new Matrix4f().setPerspective((float) (java.lang.Math.PI / 2), w.width / (float) java.lang.Math.max(1, w.height), .05f, mc().gameRenderer.getDepthFar()); }
    static Matrix3f miroir(Cote a, Cote b) { return Bouche.miroir(java.lang.Math.toRadians(a.lacet), java.lang.Math.toRadians(b.lacet)); }

    // --- la dessiner ----------------------------------------------------------------------------------------------------------------------
    /** Par-dessus l'image de ce côté-ci. */
    void dessiner(Matrix4f vue, Matrix4f projection, Vector3dc oeil, Cote ici, Cote la, double t) {
        Autour a = vue(ici) ? autour(ici) : null, l = vue(la) ? autour(la) : null; b.dessiner(new Bouche.Vue(vue, projection, vers(ici, oeil), rayon, a, l, la == null ? new Matrix3f() : miroir(ici, la), true), t, pret(l != null, t));
    }
    /** L'œil est passé, le corps pas encore : tout l'écran est l'autre côté, d'après ses faces. */
    private void attendre(Matrix4f vue, Matrix4f projection, Vector3dc oeil, Cote ici, Cote la, double t) { if (!vue(la)) return; b.dessiner(new Bouche.Vue(passage.vue(vue), projection, vers(la, passage.point(oeil)), rayon, autour(la), vue(ici) ? autour(ici) : null, miroir(la, ici), false), t, 1); }
    private static Vector3f vers(Cote c, Vector3dc o) { return new Vector3f((float) (c.milieu.x - o.x()), (float) (c.milieu.y - o.y()), (float) (c.milieu.z - o.z())); }

    // --- d'un Minecraft à l'autre -----------------------------------------------------------------------------------------------------------
    private static Cote cote(ClientLevel w, Vec3 milieu, float lacet) { return new Cote("mc:" + w.dimension().location(), w, null, new Vector3d(milieu.x, milieu.y, milieu.z), lacet, Trou.MILIEU); }
    static Cote ici(Porte p) { return cote((ClientLevel) p.level(), p.position().add(0, p.milieu(), 0), p.getYRot()); }
    /** L'autre bout de cette porte : un monde qu'on tient déjà, ou une scène. */
    static Cote la(Porte p) { if (!p.scene().isEmpty()) return Ailleurs.cote(p); if (!Ouvertures.LA) return null; Decoupe.Bout d = Decoupe.bout(p); return d == null ? null : cote(d.monde(), d.milieu(), p.getYRot()); }
    /** À chaque image, avant le dessin : le passage d'un Minecraft à l'autre. */
    void image(Porte p, float k) {
        LocalPlayer j = mc().player; Vec3 o = j.getEyePosition(k); if (passage != null) { if (net.minecraft.Util.getMillis() - depuis > 1500) { passage = null; avant = null; } return; } Vec3 a = avantMonde == j.level() ? avant : null; avant = o; avantMonde = j.level();
        if (a == null || !p.ouverte() || !b.passable(Failles.t()) || !p.scene().isEmpty() || j.isPassenger() || j.isSpectator() || !j.isAlive() || mc().getCameraEntity() != j) return; Cote ici = ici(p), la = la(p); if (la == null || !vue(la)) return;
        Vector3d n = Trou.entre(ici.milieu, rayon, v(a), v(o)); if (n == null) return; passage = Trou.passage(ici.milieu, ici.lacet, la.milieu, la.lacet, n, rayon); depuis = net.minecraft.Util.getMillis(); vers = la.monde.dimension();
    }
    /** Le serveur vient de changer le corps de monde : il reprend exactement là où l'image l'a mené, du même élan. */
    private void arriver(LocalPlayer j, Vec3 place, Vec3 placeAvant, Vec3 elan) {
        Trou.Passage q = passage; passage = null; avant = null; Vec3 s = j.position(), oeil = new Vec3(0, j.getEyeHeight(), 0); double dy = s.y - place.y; Vec3 p = ou(q, place.add(oeil), place.y + dy), pa = ou(q, placeAvant.add(oeil), placeAvant.y + dy); float[] r = q.regard(j.getYRot(), j.getXRot()), ra = q.regard(j.yRotO, j.xRotO);
        if (p.distanceToSqr(s) < 9 && j.level().noCollision(j, j.getBoundingBox().move(p.subtract(s)).deflate(.03))) { j.setPos(p.x, p.y, p.z); j.xo = j.xOld = pa.x; j.yo = j.yOld = pa.y; j.zo = j.zOld = pa.z; } float d = r[0] - j.getYRot(); j.setYRot(r[0]); pencher(j, r[1]); j.yRotO = r[0] - net.minecraft.util.Mth.wrapDegrees(r[0] - ra[0]); j.yHeadRot += d; j.yHeadRotO += d; j.yBodyRot += d; j.yBodyRotO += d; j.yBob += d; j.yBobO += d;
        Vector3d e = q.sens(elan.x, elan.y, elan.z); j.setDeltaMovement(e.x, e.y, e.z); j.fallDistance = 0; Failles.JOURNAL.info("Trou de ver : passé en {} ms, {} cm de la place du serveur", net.minecraft.Util.getMillis() - depuis, java.lang.Math.round(p.distanceTo(s) * 100));
    }
    private static Vec3 ou(Trou.Passage q, Vec3 oeil, double pieds) { Vector3d v = q.point(v(oeil)); return new Vec3(v.x, pieds, v.z); }
    private static Vector3d v(Vec3 a) { return new Vector3d(a.x, a.y, a.z); }
    /** Entré plus haut ou plus bas que le milieu, on ressort le regard penché d'autant : c'est bien ce que fait la sphère, et l'image ne saute pas. Puis la tête se redresse, pour ne pas finir le nez au sol. */ private static float penche; private static long image;
    static void pencher(LocalPlayer j, float x) { penche = x - j.getXRot(); j.setXRot(x); j.xRotO = x; }
    private static void redresser() { long t = net.minecraft.Util.getMillis(); float dt = java.lang.Math.min(.1f, (t - image) / 1000f); image = t; LocalPlayer j = mc().player; if (penche == 0 || j == null) return; float d = java.lang.Math.abs(penche) < .05f ? penche : penche * (1 - (float) java.lang.Math.exp(-dt * 7)); penche -= d; j.setXRot(net.minecraft.util.Mth.clamp(j.getXRot() - d, -90, 90)); j.xRotO = j.getXRot(); }
    /** Où était le corps à la dernière image, avant que le serveur le déplace. */ private static Vec3 place, placeAvant, elan; private static Level monde;
    /** Au début de chaque image, pour tous : le corps a-t-il changé de monde ? */
    static void suivre(Collection<Trous> l) { LocalPlayer j = mc().player; if (j.level() != monde && place != null) for (Trous t : l) if (t.passage != null && j.level().dimension() == t.vers) t.arriver(j, place, placeAvant, elan); monde = j.level(); place = j.position(); placeAvant = new Vec3(j.xo, j.yo, j.zo); elan = j.getDeltaMovement(); }
    /** Fini de dessiner ce monde-ci : la bouche par-dessus, et une face de plus. */
    void finir(Porte p, Matrix4f vue, Matrix4f projection, Vec3 oeil, double t) {
        Cote ici = ici(p), la = la(p); Vector3d o = v(oeil); if (passage != null && la != null && mc().options.getCameraType().isFirstPerson()) attendre(vue, projection, o, ici, la, t); else dessiner(vue, projection, o, ici, la, t); peindre(p, ici, la, o);
    }
    private void peindre(Porte p, Cote ici, Cote la, Vector3dc o) { if (p.etat() == 2 || p.distanceToSqr(o.x(), o.y(), o.z()) > 48 * 48) return; Cote c = aFaire(Ouvertures.LA ? ici : null, la); if (c == null) return; int f = face(c, ici, la == null ? ici : la, o); if (c.scene != null) scene(c, f); else Toile.demander(this, c, f); }

    /** Immersive Portals sait dessiner un autre monde dans une toile, une fois l'image finie ; on y prend la face au début de la suivante. */
    private static final class Toile {
        private static RenderTarget toile; private static Trous qui; private static Cote quoi; private static int face; private static Object chantier; static boolean encours;
        static void demander(Trous t, Cote c, int f) {
            if (qui != null || !qouteall.imm_ptl.core.ClientWorldLoader.getIsInitialized()) return; if (toile == null) toile = new TextureTarget(2, 2, true, Minecraft.ON_OSX); qui = t; quoi = c; face = f;
            chantier = new qouteall.imm_ptl.core.render.context_management.WorldRenderInfo.Builder().setWorld(c.monde).setCameraPos(new Vec3(c.milieu.x, c.milieu.y, c.milieu.z)).setCameraTransformation(Autour.vue(f)).setOverwriteCameraTransformation(true).setDescription(null).setRenderDistance(mc().options.getEffectiveRenderDistance()).setDoRenderHand(false).setEnableViewBobbing(false).build();
            qouteall.imm_ptl.core.render.GuiPortalRendering.submitNextFrameRendering((qouteall.imm_ptl.core.render.context_management.WorldRenderInfo) chantier, toile);
            /* Immersive Portals n'efface la profondeur de la toile que s'il ne peint pas de ciel : sans ça, celle des faces d'avant cache presque tout. */ com.mojang.blaze3d.systems.RenderSystem.depthMask(true); toile.clear(Minecraft.ON_OSX); mc().getMainRenderTarget().bindWrite(true);
        }
        static void prendre() { if (qui == null) return; Trous t = qui; qui = null; if (t.autour.containsKey(quoi.cle)) t.prendre(quoi, face, toile); }
        /** Les portes qu'on verrait dans cette face redessineraient chacune leur monde, en attendant à chaque fois la carte graphique : 28 ms au lieu de 3. Seule la belle image se les offre. */ private static qouteall.imm_ptl.core.render.renderer.PortalRenderer avant;
        static void seule(boolean oui) { if (oui && avant == null && Aisance.profil() != nexus.client.aisance.Profil.BEAU) { avant = qouteall.imm_ptl.core.IPCGlobal.renderer; qouteall.imm_ptl.core.IPCGlobal.renderer = qouteall.imm_ptl.core.IPCGlobal.rendererDummy; } else if (!oui && avant != null) { qouteall.imm_ptl.core.IPCGlobal.renderer = avant; avant = null; } }
        static boolean dessine() { return qui != null && qouteall.imm_ptl.core.render.GuiPortalRendering.getRenderingFrameBuffer() == toile; }
    }
    static void debut() { redresser(); Bouche.vite = Aisance.cran() > 2 || Aisance.profil() == nexus.client.aisance.Profil.LEGER; if (Ouvertures.LA) Toile.prendre(); }
    /** Une face se dessine en ce moment. */ static boolean face() { return Ouvertures.LA && Toile.dessine(); }
    static void brancher(IEventBus jeu) { jeu.addListener(net.neoforged.bus.api.EventPriority.LOWEST, (net.neoforged.neoforge.client.event.ViewportEvent.ComputeFov e) -> { if (!face()) return; e.setFOV(90); Toile.seule(true); }); jeu.addListener((net.neoforged.neoforge.client.event.RenderLevelStageEvent e) -> { if (e.getStage() == net.neoforged.neoforge.client.event.RenderLevelStageEvent.Stage.AFTER_LEVEL && face()) Toile.seule(false); }); }
}
