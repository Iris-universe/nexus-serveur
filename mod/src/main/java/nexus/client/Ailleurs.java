package nexus.client;

import com.google.gson.*;
import com.mojang.blaze3d.platform.InputConstants;
import java.io.IOException;
import java.net.*;
import java.nio.file.Path;
import java.util.*;
import java.util.function.BiConsumer;
import net.minecraft.client.*;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.*;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.network.chat.*;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.*;
import net.neoforged.bus.api.*;
import net.neoforged.neoforge.client.event.*;
import net.neoforged.neoforge.network.PacketDistributor;
import nexus.*;
import nexus.scene.Contour;
import nexus.scene.Scene;
import nexus.scene.Ligne;
import nexus.scene.Oreille;
import nexus.scene.Peintre;
import nexus.scene.Plat;
import nexus.scene.Visite;
import org.joml.*;
import org.joml.Math;
import org.lwjgl.glfw.GLFW;
import org.lwjgl.opengl.GL11;

/**
 * Un univers qui n'est pas un Minecraft (docs/SCENE.md). Sa scène se dessine dans le cadre de la porte, à sa vraie place ; quand l'œil passe, elle prend tout l'écran et plus rien de Minecraft ne se voit, ne s'entend ni ne répond.
 * Une seule transformation relie les deux mondes, un mètre pour un bloc : au passage, l'image ne change pas d'un point. Le corps reste au bord de la porte ; en se retournant, on revoit Minecraft dedans.
 */
public final class Ailleurs {
    private static final org.slf4j.Logger JOURNAL = com.mojang.logging.LogUtils.getLogger();
    private static final class Chez { final String entree; Visite v; final Oreille oreille = new Oreille(); volatile String adresse, non; /** Où est notre faille dans cette scène, et son contour. */ Scene.Porte faille; String forme = ""; long vu = net.minecraft.Util.getMillis(), relance; int dit = -1, lieu; Chez(String e) { entree = e; } String porte() { return entree.substring(entree.indexOf('|') + 1); } void fermer() { faille = null; forme = ""; if (v != null) { oreille.close(); v.fermer(); v = null; } }
        /** Par où l'on y arrive quand on passe cette porte-ci : la sienne, ou la faille par où l'on en est sorti. */ String par(Porte p) { return faille != null && p.faille() && p.forme().equals(forme) ? FAILLE : porte(); }
        Scene.Porte lieu(String id) { if (id.equals(FAILLE)) return faille; if (v != null && v.scene != null) for (Scene.Porte x : v.scene.portes) if (x.id().equals(id)) return x; return null; } }
    private static final String FAILLE = "faille";
    private static final Map<String, Chez> CHEZ = new HashMap<>(); private static List<Porte> portes = List.of(); private static Set<UUID> absents = Set.of(); private static final Path CACHE = Path.of("nexus", "scenes");

    /** Un cadre vu des deux mondes : la même porte, ici et là-bas. */
    private record Cadre(Vec3 ici, double tour, Vector3d la, Peintre.Porte porte, float moitie, float haut) {
        static Cadre de(Porte p, Chez s, String nom) {
            Scene.Porte q = s.lieu(nom); if (q == null) return null; double y = java.lang.Math.toRadians(q.yaw()); float w, h; float[] c; int[] tr = null; Failles.Vue f = p.faille() ? Failles.vue(p) : null;
            if (f != null) { w = f.c.moitie; h = f.c.haut; c = f.c.a(f.k(), null); tr = f.c.triangles; } else if (p.grande()) { w = p.largeur() / 2f; h = p.hauteur(); c = new float[]{-w, 0, w, 0, w, h, -w, h}; } else { w = .775f; h = 2.48f; c = new float[56]; for (int i = 0; i < 28; i++) { c[i * 2] = w * Mth.cos(i * Mth.TWO_PI / 28); c[i * 2 + 1] = 1.3f + 1.172f * Mth.sin(i * Mth.TWO_PI / 28); } }
            Vector3d la = new Vector3d(q.p()[0], q.p()[1], q.p()[2]); return new Cadre(p.position(), java.lang.Math.toRadians(p.getYRot()) - y, la, new Peintre.Porte(la, new Vector3f((float) java.lang.Math.cos(y), 0, (float) java.lang.Math.sin(y)), new Vector3f((float) -java.lang.Math.sin(y), 0, (float) java.lang.Math.cos(y)), c, tr), w, h);
        }
        /** D'une scène à une autre, par une faille. */
        static Cadre entre(Scene.Porte a, Scene.Porte b, Contour c, float k) { Vector3d la = new Vector3d(b.p()[0], b.p()[1], b.p()[2]); return new Cadre(new Vec3(a.p()[0], a.p()[1], a.p()[2]), java.lang.Math.toRadians(a.yaw()) - java.lang.Math.toRadians(b.yaw()), la, Failles.lieu(la, b.yaw(), c, k), c.moitie, c.haut); }
        Vector3d versLa(Vec3 v) { Vector3d r = tourner(v.x - ici.x, v.y - ici.y, v.z - ici.z, -tour); return r.add(la); }
        Vec3 versIci(Vector3d v) { Vector3d r = tourner(v.x - la.x, v.y - la.y, v.z - la.z, tour); return new Vec3(r.x + ici.x, r.y + ici.y, r.z + ici.z); }
        static Vector3d tourner(double x, double y, double z, double a) { double c = java.lang.Math.cos(a), s = java.lang.Math.sin(a); return new Vector3d(x * c - z * s, y, x * s + z * c); }
        /** Et l'inverse. */ Matrix4f vueIci(Matrix4f m) { return new Matrix4f(m).rotateY((float) tour); } /** De la scène vers l'œil, quand Minecraft regarde par `m`. */ Matrix4f vue(Matrix4f m) { return new Matrix4f(m).rotateY((float) -tour); }
        float lacet(float yaw) { return (float) (java.lang.Math.toRadians(yaw) - tour); }
        /** L'œil est-il passé par le cadre entre ces deux places de la scène ? */
        boolean traverse(Vector3d a, Vector3d b) { return passe(porte, moitie, haut, a, b); }
        static boolean passe(Peintre.Porte porte, float moitie, float haut, Vector3d a, Vector3d b) { Vector3d la = porte.p();
            Vector3f n = porte.normale(), r = porte.droite(); double d = (a.x - la.x) * n.x + (a.z - la.z) * n.z, e = (b.x - la.x) * n.x + (b.z - la.z) * n.z; if (d == 0 || (d > 0) == (e > 0) || a.distanceSquared(b) > 25) return false;
            double k = d / (d - e), x = a.x + (b.x - a.x) * k - la.x, y = a.y + (b.y - a.y) * k - la.y, z = a.z + (b.z - a.z) * k - la.z; return java.lang.Math.abs(x * r.x + z * r.z) < moitie && y > 0 && y < haut;
        }
        /** oeil : d'où l'on regarde. Un monde à plat n'a qu'un endroit : il se montre pareil par les deux faces de la porte. */
        static Cadre de(Porte p, Chez s, String nom, Vec3 oeil) {
            Cadre c = de(p, s, nom); double a = java.lang.Math.toRadians(p.getYRot()); if (c == null || oeil == null || s.v.scene.plat == null || p.faille() || (oeil.x - p.getX()) * -java.lang.Math.sin(a) + (oeil.z - p.getZ()) * java.lang.Math.cos(a) <= 0) return c;
            return new Cadre(c.ici, c.tour + java.lang.Math.PI, c.la, c.porte, c.moitie, c.haut);
        }
    }

    // --- où l'on est ------------------------------------------------------------------------------------------------------------
    private static Chez dedans; private static Porte porte; private static Cadre cadre; private static Vec3 retour, avantOeil; private static Porte avantPorte; private static Vector3d oeil = new Vector3d(), avantLa; private static float hauteurOeil; private static CameraType camera; private static long image0; private static Vec3 oeilIci = Vec3.ZERO; private static final Map<Porte, Vec3> AVANT = new WeakHashMap<>();
    /** Les portes à scène de tous les mondes qu'on tient. */ static List<Porte> portes() { return portes; }
    public static boolean dedans() { return dedans != null; }
    // --- un couloir (Couloirs) : on ressort ailleurs ---
    /** La traversée en cours ; `rive` : son corps vient de changer de bout, à prendre dès que le terrain est là. */ private static Reseau.Traversee traversee; private static Reseau.Rive rive; private static Chez parOu; private static String bout = ""; private static boolean loin, sortieOuverte, saut; private static long demande;
    /** Remis à l'entrée : noir jusqu'à ce qu'il y soit. On ne voit pas la sortie en renonçant. */ private static long noir;
    public static void traverser(Reseau.Traversee t) { if (dedans == null || dedans.v == null) return; traversee = t; parOu = dedans; rive = null; loin = sortieOuverte = saut = false; demande = 0; dedans.v.issues.clear(); if (t.porte().equals(FAILLE)) { sortieOuverte = true; return; } dedans.v.passage(t.de(), t.cle(), t.numero(), t.porte()); }
    public static void rive(Reseau.Rive r) { rive = r; }
    private static boolean arrive(LocalPlayer j, Reseau.Rive r) { if (!j.level().dimension().location().toString().equals(r.monde()) || j.distanceToSqr(r.cx(), r.cy(), r.cz()) > 16) return false; int x = Mth.floor(r.cx()) >> 4, z = Mth.floor(r.cz()) >> 4; for (int a = -2; a <= 2; a++) for (int b = -2; b <= 2; b++) if (!j.level().getChunkSource().hasChunk(x + a, z + b)) return false; return true; }
    private static void dire(String quoi, String heure, String sceau) { if (mc().getConnection() != null) PacketDistributor.sendToServer(new Reseau.Issue(quoi, heure, sceau)); }
    /** Porter les mots de l'univers à notre serveur. */
    private static void porter() { if (traversee == null || parOu == null || parOu.v == null) return; for (String[] m; (m = parOu.v.issues.poll()) != null; ) { if (m[0].equals("ouverte")) sortieOuverte = true; else if (m[0].equals("fermee")) sortieOuverte = false; dire(m[0], m[1], m[2]); if (dedans == null && !m[0].equals("ouverte") && !m[0].equals("fermee")) traversee = null; } }
    /** Le corps va au bout le plus proche de nous, si la sortie est ouverte ; quand il y est et que le terrain est là, on le voit par la porte. */
    private static void suivre(LocalPlayer j, long t) {
        if (traversee == null) return; Visite v = dedans.v;
        if (rive != null) { if (!arrive(j, rive)) return; Reseau.Rive r = rive; rive = null; if (dechire() && !r.loin()) { rendre(j, r); return; } Porte p = Porte.image(j.level(), new Vec3(r.x(), r.y(), r.z()), r.yaw(), r.w(), r.h()); if (dechire()) p.forme(dedans.forme); String n = r.loin() ? traversee.porte() : dedans.porte(); Cadre q = Cadre.de(p, dedans, n); if (q == null) return;
            float y = (float) java.lang.Math.toDegrees(cadre.lacet(j.getYRot()) + q.tour), dy = y - j.getYRot(); j.setYRot(y); j.yRotO += dy; j.yHeadRot = j.yHeadRotO = j.yBodyRot = y; porte = p; cadre = q; bout = n; loin = r.loin(); porteMonde = j.level(); retour = new Vec3(r.cx(), r.cy(), r.cz()); avantLa = null; demande = t + 1000; if (saut && loin) { saut = false; revenir(false, "de l'autre côté", true); traversee = null; } return; }
        if (porteMonde != j.level()) { porte = null; porteMonde = j.level(); }
        if (t < demande || saut) return; if (dechire()) { if (!loin && fente != null && !fente.v.d.fermee()) { demande = t + 3000; dire("la", "", ""); } return; } Vector3d o = v.pieds(); double a = 1e9, b = 1e9; for (Scene.Porte p : v.scene.portes) { double d = o.distance(p.p()[0], p.p()[1], p.p()[2]); if (p.id().equals(dedans.porte())) a = d; if (p.id().equals(traversee.porte())) b = d; }
        boolean veut = sortieOuverte && (b < 12 || (loin ? b < a + 6 : b < a)); if (veut != loin) { demande = t + 3000; dire(veut ? "la" : "ici", "", ""); }
    }
    /** Cette porte est celle par où l'on regarde déjà. */ static boolean bout(Porte p) { return dedans != null && porte != null && p != porte && p.position().distanceToSqr(porte.position()) < .01 && p.level() == porte.level(); }
    /** Immersive Portals rappelle le dessin du jeu pour chaque monde vu par une porte. Seul le premier appel est l'image du joueur : les autres ne touchent à rien d'ici, sinon la scène prend leur vue (celle d'un monde retourné, par exemple). */
    private static int etage; public static void etage(int k) { etage += k; } public static boolean imbrique() { return etage > 1; }
    /** Son corps ne bouge pas tant qu'il est là-bas : ni chute, ni vol, ni choc. */ public static boolean fige(net.minecraft.world.entity.Entity e) { return dedans != null && e == mc().player; }
    /** Où est la caméra de Minecraft pendant qu'on est là-bas : au même endroit par rapport à la porte. */ public static Vec3 oeilIci() { return oeilIci; }
    private static Minecraft mc() { return Minecraft.getInstance(); }

    // --- un monde à plat (docs/PLAT.md) ------------------------------------------------------------------------------------------------
    /** Le passage en cours, et la vue de cet instant ; projVue : la projection de Minecraft, telle qu'il l'a donnée la dernière fois. */
    private static Plat plat; private static Plat.Vue platVue; private static Matrix4f projVue = new Matrix4f().setPerspective(1.2f, 16 / 9f, .05f, 3000); private static float platYaw, platTangage, d0; private static Vec3 oeilEntree = Vec3.ZERO; /** La touche qui a fait ressortir, tant qu'on la tient : elle avance encore (porte au bout), ou ne fait plus rien. */ private static int elan; private static boolean elanAvant; private static long platT; private static final Map<Porte, Plat> VUS = new WeakHashMap<>();
    /** On est encore dans Minecraft pour l'œil : la porte grandit devant lui. */ private static boolean approche() { return dedans != null && plat != null && plat.passe.grandit() && !plat.plate(); }
    private static boolean calme() { return Boolean.getBoolean("nexus.plat.calme") || mc().options.screenEffectScale().get() < .01; }
    private static int touches() { Minecraft mc = mc(); if (mc.screen != null || !mc.isWindowActive()) return 0; var o = mc.options; return (tenue(o.keyUp) ? Plat.HAUT : 0) | (tenue(o.keyDown) ? Plat.BAS : 0) | (tenue(o.keyLeft) ? Plat.GAUCHE : 0) | (tenue(o.keyRight) ? Plat.DROITE : 0); }
    private static Plat.Passe passeDe(Chez c, Porte p) { return c.v == null || c.v.scene == null || c.v.scene.plat == null ? null : c.v.scene.plat.passe(c.par(p)); }
    /** On marche vers une porte qui grandit : elle part avant qu'on y touche. */
    private static boolean approcher(Cadre q, Vector3d a, Vector3d b) { if (elan != 0 || (touches() & Plat.HAUT) == 0) return false; Vector3f n = q.porte.normale(), r = q.porte.droite(); Vector3d d = new Vector3d(b).sub(q.la); double z = d.x * n.x + d.z * n.z, x = d.x * r.x + d.z * r.z, pas = (b.x - a.x) * n.x + (b.z - a.z) * n.z; return z > -1.6 && z < 0 && pas > .001 && java.lang.Math.abs(x) < q.moitie && d.y > 0 && d.y < q.haut; }
    private static void aplatir(Chez c, Cadre q, LocalPlayer j, float k) {
        Scene.Porte s = c.lieu(bout); plat = new Plat(c.v.scene.plat, s, c.v.scene.plat.passe(bout)); String t = System.getProperty("nexus.plat.duree"); if (t != null) plat.duree = Math.clamp(.2f, 3f, Float.parseFloat(t)); plat.calme = calme(); if (plat.calme) voiler(); plat.entrer(touches(), q.lacet(j.getViewYRot(k)), (float) java.lang.Math.toRadians(j.getViewXRot(k))); platYaw = Float.NaN; platT = 0; oeilEntree = j.getEyePosition(k); d0 = (float) java.lang.Math.abs(oeilEntree.subtract(q.ici).dot(normale())); platVue = null;
    }
    private static void avancerPlat(Minecraft mc, LocalPlayer j) {
        Visite v = dedans.v; long n = System.nanoTime(); double dt = platT == 0 ? 0 : java.lang.Math.min(.1, (n - platT) / 1e9); platT = n; boolean libre = mc.screen == null && mc.isWindowActive(), ecran = plat.r.ecran() != null; if (!Float.isNaN(platYaw)) plat.souris(Mth.wrapDegrees(j.getYRot() - platYaw), j.getXRot() - platTangage);
        boolean sortait = plat.enSortie(); Plat.Pas2 p = plat.commander(touches(), libre && tenue(mc.options.keyJump), libre && (tenue(mc.options.keySprint) || tenue(mc.options.keyShift)), v.pieds(), v.corps.sol, dt); if (plat.calme && plat.enSortie() && !sortait) voiler();
        v.marcher(ecran ? 0 : p.avance(), ecran ? 0 : p.cote(), ecran ? 0 : p.boutons(), p.lacet()); if (!v.prete()) return; Vector3d x = v.pieds(); hauteurOeil += ((float) v.oeil() - hauteurOeil) * (1 - (float) java.lang.Math.exp(-dt * 8)); oeil = new Vector3d(x.x, x.y + hauteurOeil, x.z); v.corpsLacet = plat.corps();
        platYaw = (float) java.lang.Math.toDegrees(plat.lacet + cadre.tour); float dy = Mth.wrapDegrees(platYaw - j.getYRot()); platYaw = j.getYRot() + dy; platTangage = (float) java.lang.Math.toDegrees(plat.tangage); j.setYRot(platYaw); j.yRotO = j.yHeadRot = j.yHeadRotO = j.yBodyRot = platYaw; j.setXRot(platTangage); j.xRotO = platTangage;
        int h = mc.getMainRenderTarget().height; float rapport = projVue.m11() / projVue.m00(); plat.suivre(x, v.corps.v[0], v.corps.v[2], dt, rapport, h); Vector3d a = avantLa; avantLa = new Vector3d(oeil);
        if (porte != null && porte.isRemoved()) porte = null;
        if (plat.passe.grandit()) { Vec3 m = normale(); double d = oeilEntree.subtract(cadre.ici).dot(m); oeilIci = oeilEntree.subtract(m.scale(java.lang.Math.signum(d) * (d0 - plat.glisse(d0)))); platVue = plat.vue(regardPlat(), lointain(projVue), cadre.versLa(oeilIci), h); v.corpsVoir = ecran ? 0 : Math.min(1, plat.k * 5); v.corpsMince = .05f; if (plat.enSortie() && plat.k <= 0) { elan(false); revenir(false, "porte rétrécie"); return; } }
        else { platVue = plat.vue(regardPlat(), lointain(projVue), oeil, h); oeilIci = cadre.versIci(platVue.oeil()); v.corpsVoir = Math.clamp(0, 1, (float) (platVue.oeil().distance(oeil) - 1.2) / .7f); v.corpsMince = 1 - .95f * Plat.doux(plat.k);
            if ((plat.k <= 0 || plat.enSortie()) /* arrivé trop vite (un saut, un départ tout près) : une image qui saute un peu vaut mieux que le bout du monde */ && porte != null && a != null && cadre.traverse(a, oeil)) { Vec3 la = cadre.versIci(x); Vector3d e = Cadre.tourner(v.corps.v[0] / 20, 0, v.corps.v[2] / 20, cadre.tour); Vec3 b = new Vec3(la.x, java.lang.Math.max(la.y, cadre.ici.y), la.z); if (j.level().noCollision(j, j.getBoundingBox().move(b.subtract(j.position())).deflate(.02))) { retour = b; j.setDeltaMovement(e.x, 0, e.z); } elan(plat.auBout()); revenir(false, "porte repassée"); return; } }
        if (ecran && mc.screen == null && plat.k > .6f && !plat.enSortie()) mc.setScreen(new Appli());
    }
    private static void elan(boolean avant) { elan = touches(); elanAvant = avant; }
    private static Matrix4f regardPlat() { return new Matrix4f().rotateX(plat.tangage).rotateY(plat.lacet + (float) java.lang.Math.PI); }
    /** Ce que montre une porte vers un monde à plat, vu d'ici. */
    private static Peintre.Image parLaPorte(Peintre.Image i, Porte p, Chez c, Matrix4f vue, Vector3d o) { Plat.Passe a = passeDe(c, p); if (a == null || !a.image()) return i; Plat q = VUS.get(p); if (q == null || q.r != c.v.scene.plat) { Scene.Porte s = c.lieu(c.par(p)); if (s == null) return i; VUS.put(p, q = new Plat(c.v.scene.plat, s, a)); } return i.a(q.vue(vue, i.projection(), o, mc().getMainRenderTarget().height), vue, o); }
    /** La vue plate, partout ; ou dans la porte qui grandit, par-dessus Minecraft. */
    private static void finirPlat(Visite v, double t) {
        if (platVue == null) return; Peintre.Image i = new Peintre.Image(platVue.vue(), platVue.projection(), platVue.oeil(), t, v.horloges, v.mobiles(t, null), v.futur(), v.dresses(t), 0);
        if (approche()) { Matrix4f m = cadre.vue(vueMc); Vector3d o = cadre.versLa(oeilIci); Peintre.Porte q = cadre.porte; float d = (float) distance(); v.peintre.dansLaPorte(i.a(platVue, m, o), new Peintre.Porte(q.p(), q.droite(), q.normale(), plat.contour(q.contour(), d)), 0, projMc, true); return; }
        Peintre.Porte q = null; if (ouvert) { float l = plat.large(platVue.aplat()); float[] c = cadre.porte.contour().clone(); for (int k = 0; k < c.length; k += 2) c[k] *= l; q = new Peintre.Porte(cadre.porte.p(), cadre.porte.droite(), cadre.porte.normale(), c); } v.peintre.partout(i.a(platVue, null, null), q);
    }
    /** La main et ce que Minecraft écrit s'effacent au début du passage et reviennent à la fin : 1, entiers ; 0, plus rien. */
    private static float reste() { return plat == null || plat.calme ? 0 : Math.clamp(0f, 1f, 1 - plat.k * 5); } public static boolean sansMain() { return dedans != null && reste() <= 0; }
    private static void main(RenderHandEvent e) { if (plat != null) { float r = 1 - reste(); e.getPoseStack().translate(0, -r * r * .9f, 0); } }
    /** Le fondu du passage sans mouvement : la dernière image, qui s'efface. */
    private static com.mojang.blaze3d.pipeline.TextureTarget voile; private static long voileT;
    private static void voiler() { var f = mc().getMainRenderTarget(); if (voile == null || voile.width != f.width || voile.height != f.height) { if (voile != null) voile.destroyBuffers(); voile = new com.mojang.blaze3d.pipeline.TextureTarget(f.width, f.height, false, Minecraft.ON_OSX); } org.lwjgl.opengl.GL30.glBindFramebuffer(0x8CA8, f.frameBufferId); org.lwjgl.opengl.GL30.glBindFramebuffer(0x8CA9, voile.frameBufferId); org.lwjgl.opengl.GL30.glBlitFramebuffer(0, 0, f.width, f.height, 0, 0, f.width, f.height, GL11.GL_COLOR_BUFFER_BIT, GL11.GL_NEAREST); f.bindWrite(true); voileT = System.nanoTime(); }
    private static void devoiler(GuiGraphics g) {
        if (voileT == 0 || voile == null) return; float a = 1 - (System.nanoTime() - voileT) / 3.5e8f; if (a <= 0) { voileT = 0; return; } a = Plat.doux(a); g.flush(); var S = com.mojang.blaze3d.systems.RenderSystem.class; com.mojang.blaze3d.systems.RenderSystem.enableBlend(); com.mojang.blaze3d.systems.RenderSystem.defaultBlendFunc(); com.mojang.blaze3d.systems.RenderSystem.disableDepthTest(); com.mojang.blaze3d.systems.RenderSystem.setShader(net.minecraft.client.renderer.GameRenderer::getPositionTexColorShader); com.mojang.blaze3d.systems.RenderSystem.setShaderTexture(0, voile.getColorTextureId()); float w = g.guiWidth(), h = g.guiHeight(); int c = (int) (a * 255) << 24 | 0xFFFFFF;
        var b = com.mojang.blaze3d.vertex.Tesselator.getInstance().begin(com.mojang.blaze3d.vertex.VertexFormat.Mode.QUADS, com.mojang.blaze3d.vertex.DefaultVertexFormat.POSITION_TEX_COLOR); Matrix4f m = g.pose().last().pose(); b.addVertex(m, 0, h, 0).setUv(0, 0).setColor(c); b.addVertex(m, w, h, 0).setUv(1, 0).setColor(c); b.addVertex(m, w, 0, 0).setUv(1, 1).setColor(c); b.addVertex(m, 0, 0, 0).setUv(0, 1).setColor(c); com.mojang.blaze3d.vertex.BufferUploader.drawWithShader(b.buildOrThrow()); com.mojang.blaze3d.systems.RenderSystem.enableDepthTest();
    }

    // --- une faille ouverte dans une scène (docs/FAILLES.md) --------------------------------------------------------------------------
    /** Vers une autre scène, tout se passe ici : on reste relié aux deux, le corps ne bouge pas. Vers un Minecraft, c'est une traversée (Couloirs) dont la sortie est la faille. */
    private static final class Fente { final Chez de; Chez la; final String forme; final Failles.Vue v; final int n; Scene.Porte ou; boolean oui, mc, passee, prise; final long t0 = net.minecraft.Util.getMillis(); long fin; Porte aPorte; Cadre aCadre; String aBout; Fente(Chez d, String f, int n) { de = d; forme = f; this.n = n; v = Failles.vue(f); aPorte = porte; aCadre = cadre; aBout = bout; }
        Scene.Porte ici() { return passee ? la.lieu(la.porte()) : ou; } Scene.Porte dela() { return passee ? ou : la.lieu(la.porte()); } Chez autre() { return passee ? de : la; }
        boolean prete() { return ou != null && oui && (mc ? loin && rive == null && porte != null && porte.faille() : la != null && la.v != null && la.v.prete() && la.lieu(la.porte()) != null); } }
    private static Fente fente; private static String annonce = ""; private static long annonceFin; static void annoncer(String s) { annonce = s; annonceFin = net.minecraft.Util.getMillis() + 2500; }
    static boolean passable() { Fente f = fente; return f != null && f.fin != 0 && !f.v.d.fermee() && f.v.k() > .5f && f.prete(); }
    private static boolean dechire() { return traversee != null && traversee.porte().equals(FAILLE); }
    static void fendre(Adresse a) {
        if (dedans == null || mc().player == null || cadre == null) return; if (plat != null) { annoncer("Rien ne se déchire ici"); return; } if (traversee != null) { annoncer(dechire() ? "Un instant" : "Un couloir se finit, il ne se déchire pas"); return; } if (fente != null) { fente.v.tenue = false; fente.v.d.fermer(Failles.t()); coudre(fente); fente = null; }
        String f = Failles.nouvelle(); int n = dedans.v.fendre(cadre.lacet(mc().player.getYRot()), f); if (n < 0) { annoncer("Rien ne se déchire ici"); return; } attendue = f; numero = n; attente = net.minecraft.Util.getMillis(); accord = null; dedans.v.place = null; PacketDistributor.sendToServer(new Reseau.Fendre("ouvrir", a, f));
    }
    /** Demandée, pas encore vue : l'univers dit où, notre serveur dit si. */ private static String attendue; private static int numero; private static long attente; private static Reseau.Fendue accord;
    static void reponse(Reseau.Fendue f) { if (dedans == null) return; if (!f.oui()) { attendue = null; if (fente != null) recoudre(); } else accord = f; }
    static boolean devantSoi() { if (attendue != null) return true; if (fente == null || mc().player == null) return false; Scene.Porte i = fente.ici(); if (i == null) return false; if (!fente.prise) return true; double l = cadre.lacet(mc().player.getYRot()), x = i.p()[0] - oeil.x, z = i.p()[2] - oeil.z, d = java.lang.Math.hypot(x, z); return d < .3 || (-java.lang.Math.sin(l) * x + java.lang.Math.cos(l) * z) / d > .4; }
    /** false : il n'y en a pas. */
    static boolean recoudre() { if (attendue != null) { attendue = null; Failles.dire("fermer"); return true; } if (fente == null || fente.v.d.fermee()) return false; fente.v.d.fermer(Failles.t()); coudre(fente); Failles.dire("fermer"); return true; }
    private static void coudre(Fente f) { if (f.de.v != null) f.de.v.recoudre(); }
    private static void tenir(long t) {
        if (dedans == null) return; if (attendue != null) { Visite v = dedans.v; if (v.place != null && v.place.n() == numero) { Visite.Place p = v.place; v.place = null; if (p.non() != null) { annoncer(p.non()); attendue = null; Failles.dire("fermer"); return; } fente = new Fente(dedans, attendue, numero); fente.v.tenue = true; fente.ou = p.ou(); dedans.faille = p.ou(); dedans.forme = attendue; attendue = null; } else if (t - attente > 5000) { attendue = null; annoncer("Rien ne se déchire ici"); Failles.dire("fermer"); } }
        Fente f = fente; if (f == null) return; f.v.tenue = true; f.de.vu = t; if (f.la != null) f.la.vu = t;
        if (accord != null) { f.oui = true; if (accord.entree().isEmpty()) f.mc = true; else { Chez c = CHEZ.get(accord.entree()); if (c == null) { if (CHEZ.size() >= 4) for (Chez x : List.copyOf(CHEZ.values())) if (x != dedans && CHEZ.size() >= 4) { x.fermer(); CHEZ.remove(x.entree); } CHEZ.put(accord.entree(), c = new Chez(accord.entree())); joindre(c); } c.vu = t; f.la = c; } accord = null; }
        double s = Failles.t(); if (f.v.d.fermee()) { if (f.v.d.finie(s)) { if (f.de.forme.equals(f.forme)) { f.de.faille = null; f.de.forme = ""; } f.v.tenue = false; fente = null; } return; }
        if (f.passee ? f.de.v == null : f.la != null && f.la.non != null) { annoncer("L'autre côté ne répond plus"); recoudre(); return; }
        if (f.fin == 0) { if (f.prete()) { f.v.d.ouvrir(s); f.fin = t + 30_000; JOURNAL.info("Faille : prête en {} ms", t - f.t0); } else if (t - f.t0 > 20_000) { annoncer("L'autre côté ne répond pas"); recoudre(); } } else if (t > f.fin) recoudre();
    }
    /** Le corps est revenu à A, et lui toujours dans la scène : la porte d'avant reprend sa place, sans que l'image tourne. */
    private static void rendre(LocalPlayer j, Reseau.Rive r) {
        Fente f = fente; loin = false; traversee = null; parOu = null; porteMonde = j.level(); retour = new Vec3(r.cx(), r.cy(), r.cz()); if (f == null) { porte = null; return; } Porte p = f.aPorte; if (p != null && p.isRemoved()) { Porte q = null; for (Porte x : portes) if (x.level() == j.level() && x.position().distanceToSqr(p.position()) < .01) q = x; p = q; }
        Cadre q = p == null ? f.aCadre : Cadre.de(p, dedans, f.aBout); if (q == null) { p = null; q = f.aCadre; } tourner(j, cadre.lacet(j.getYRot()), q); porte = p; cadre = q; bout = f.aBout; avantLa = null;
    }
    private static void tourner(LocalPlayer j, double lacet, Cadre q) { float y = (float) java.lang.Math.toDegrees(lacet + q.tour), dy = y - j.getYRot(); j.setYRot(y); j.yRotO += dy; j.yHeadRot = j.yHeadRotO = j.yBodyRot = y; }
    /** D'une scène à l'autre : la même image, un autre monde autour. */
    private static boolean sauter(LocalPlayer j, Vector3d a) {
        Fente f = fente;
        if (f.mc || f.fin == 0 || f.v.d.fermee() || f.v.k() < .5f || !f.prete()) return false; Scene.Porte ici = f.ici(), dela = f.dela(); Vector3d o = new Vector3d(ici.p()[0], ici.p()[1], ici.p()[2]); Peintre.Porte q0 = Failles.lieu(o, ici.yaw(), f.v.c, 1); Vector3d haut = new Vector3d(0, 1, 0);
        // l'œil, ou la taille s'il tombe d'une marche en passant
        if (!Cadre.passe(q0, f.v.c.moitie, f.v.c.haut, a, oeil) && !Cadre.passe(q0, f.v.c.moitie, f.v.c.haut, new Vector3d(a).add(haut), new Vector3d(oeil).add(haut))) return false;
        Cadre q = Cadre.entre(ici, dela, f.v.c, 1); Chez de = dedans, la = f.autre(); Visite v = de.v; Vector3d p = v.pieds(), x = q.versLa(new Vec3(p.x, p.y, p.z)), e = Cadre.tourner(v.corps.v[0], java.lang.Math.max(-3, v.corps.v[1]), v.corps.v[2], -q.tour); x.y = java.lang.Math.max(x.y, q.la.y + .001);
        double l = cadre.lacet(j.getYRot()) - q.tour; la.v.entrer(f.passee ? FAILLE : la.porte(), new double[]{x.x, x.y, x.z}, new double[]{e.x, e.y, e.z}, (float) l); v.sortir(); de.oreille.taire(); dedans = la; oeil = q.versLa(new Vec3(oeil.x, oeil.y, oeil.z)); avantLa = null; image0 = 0; la.lieu = la.v.changements;
        if (f.passee) { Porte r = f.aPorte != null && f.aPorte.isRemoved() ? null : f.aPorte; porte = r; tourner(j, l, f.aCadre); cadre = f.aCadre; bout = f.aBout; } else { f.aPorte = porte; f.aCadre = cadre; f.aBout = bout; Vector3d z = q.la; Cadre n = new Cadre(cadre.versIci(o), cadre.tour + q.tour, z, q.porte, q.moitie, q.haut); porte = null; cadre = n; bout = ""; }
        f.passee = !f.passee; f.prise = true; oeilIci = cadre.versIci(oeil); Failles.dire("passe"); JOURNAL.info("Faille : de {} à {}", de.v.scene.nom, la.v.scene.nom); mc().getWindow().setTitle(la.v.scene.nom); return true;
    }
    /** L'autre scène dans la faille, puis tout ce qui l'entoure ; et celles des autres visiteurs, dont on ne voit que le bord. */
    private static void dechirures(Matrix4f vue, Visite v) {
        Matrix4f loin = lointain(projMc); double s = Failles.t(); Fente f = fente; for (var e : v.failles.entrySet()) { Peintre.Porte q = v.lieuxFailles.get(e.getKey()); if (q != null) { double t = v.maintenant(); e.getValue().dessiner(new Matrix4f(vue), new Matrix4f(loin), oeil, new Peintre.Porte(q.p(), q.droite(), q.normale(), e.getValue().c.a(e.getValue().ouverte(t), null), e.getValue().c.triangles), t, true); } } v.failles.entrySet().removeIf(e -> { if (!e.getValue().finie(v.maintenant())) return false; v.lieuxFailles.remove(e.getKey()); return true; });
        if (f != null) { Scene.Porte i = f.ici(); float k = f.v.k(); Vector3d o = new Vector3d(i.p()[0], i.p()[1], i.p()[2]); if (!f.mc && k >= .02f && f.autre() != null && f.autre().v != null && f.autre().v.prete() && f.dela() != null) { Cadre q = Cadre.entre(i, f.dela(), f.v.c, k); Visite w = f.autre().v; double t = w.heure(); w.peintre.dansLaPorte(new Peintre.Image(q.vue(vue), loin, q.versLa(new Vec3(oeil.x, oeil.y, oeil.z)), t, w.horloges, w.mobiles(t, q.porte), w.futur(), w.dresses(t), 0), q.porte, 0, loin); mc().getMainRenderTarget().bindWrite(true); } f.v.d.dessiner(new Matrix4f(vue), new Matrix4f(loin), oeil, Failles.lieu(o, i.yaw(), f.v.c, k), s, true); }
        else if (porte != null && porte.faille()) { Failles.Vue x = Failles.vue(porte); if (x != null) x.d.dessiner(new Matrix4f(vue), new Matrix4f(loin), oeil, cadre.porte, s, true); }
    }
    /** L'autre scène s'entend par la faille. */
    private static boolean entendre(Chez c, Matrix4f m, float son) { Fente f = fente; if (f == null || f.mc || f.fin == 0 || f.v.d.fermee() || c != f.autre() || !f.prete()) return false; Cadre q = Cadre.entre(f.ici(), f.dela(), f.v.c, 1); c.oreille.trou = new nexus.scene.Ouie.Trou(new Vector3d(q.la).add(0, 1.2, 0), new Vector3d(q.porte.droite()), new Vector3d(0, 1, 0), q.moitie, 1.15); c.oreille.tour(c.v, q.vue(cadre.vue(m)), q.versLa(new Vec3(oeil.x, oeil.y, oeil.z)), son); return true; }

    // --- ce que dit le serveur ----------------------------------------------------------------------------------------------------
    public static void viser(String e) { if (!e.startsWith("scene:") || e.indexOf('|') < 0) return; Chez c = CHEZ.get(e); if (c == null) { if (CHEZ.size() >= 4) return; CHEZ.put(e, c = new Chez(e)); joindre(c); } c.vu = net.minecraft.Util.getMillis(); }
    public static void absents(List<UUID> l) { absents = Set.copyOf(l); }
    /** Le serveur ne nous a pas laissé passer. */ public static void refuse() { if (dedans != null) revenir(false, "refusé"); }
    /** « scene:lien:CLÉ/PASSE|porte » : l'adresse sans ce qui suit, et le laissez-passer d'un univers sur invitation. */
    private static String sansPasse(String e) { e = e.substring(0, e.indexOf('|')); int k = e.indexOf('/'); return k < 0 ? e : e.substring(0, k); }
    private static String passe(String e) { e = e.substring(0, e.indexOf('|')); int k = e.indexOf('/'); return k < 0 ? "" : e.substring(k + 1); }
    private static void joindre(Chez c) {
        String a = sansPasse(c.entree).substring(6); boolean ici = chezNous(); c.non = null; c.adresse = null;
        Thread.ofVirtual().start(() -> { try { c.adresse = a.startsWith("lien:") ? "127.0.0.1:" + Maison.port(a.substring(5)) : resoudre(a, ici); } catch (IOException | RuntimeException e) { c.non = "injoignable"; JOURNAL.info("Univers {} : {}", a, e.toString()); } });
    }
    /** Un serveur d'internet ne nous fait pas frapper aux portes de notre propre réseau. */
    private static String resoudre(String a, boolean ici) throws IOException {
        int k = a.lastIndexOf(':'); int port = Integer.parseInt(a.substring(k + 1)); InetAddress i = InetAddress.getByName(a.substring(0, k)); if (port < 1 || port > 65535) throw new IOException("port"); if (!ici && prive(i)) throw new IOException("adresse d'un réseau privé, refusée"); String h = i.getHostAddress(); int z = h.indexOf('%'); if (z > 0) h = h.substring(0, z); return (i instanceof Inet6Address ? "[" + h + "]" : h) + ":" + port;
    }
    static boolean prive(InetAddress i) { byte[] b = i.getAddress(); int x = b[0] & 255, y = b[1] & 255; return i.isLoopbackAddress() || i.isAnyLocalAddress() || i.isLinkLocalAddress() || i.isSiteLocalAddress() || i.isMulticastAddress() || b.length == 4 && (x == 0 || x == 100 && y >= 64 && y < 128 || x >= 224) || b.length == 16 && ((x & 0xFE) == 0xFC || x == 0 && y == 0 || x == 0x20 && y == 2 || x == 0 && y == 0x64); }
    /** Le serveur où l'on joue est lui-même chez nous : il peut nous envoyer à côté de lui. Par une liaison, 127.0.0.1 est quelqu'un d'autre. */
    private static boolean chezNous() { Minecraft mc = mc(); if (mc.getSingleplayerServer() != null) return true; return mc.getConnection() != null && mc.getConnection().getConnection().getRemoteAddress() instanceof InetSocketAddress s && s.getAddress() != null && prive(s.getAddress()) && !Maison.parLien(s.getPort()); }
    /** Ce qui nous désigne chez cet univers-là, pour y retrouver notre partie : un nom tiré d'un secret gardé ici, différent partout, donc rien qui nous suive d'un univers à l'autre. */
    private static String chezEux(String entree) {
        try { Path f = Path.of("nexus", "voyageur.cle"); byte[] k; synchronized (Ailleurs.class) { if (secret == null) { if (java.nio.file.Files.isRegularFile(f)) secret = java.nio.file.Files.readAllBytes(f); if (secret == null || secret.length != 32) { secret = new byte[32]; new java.security.SecureRandom().nextBytes(secret); java.nio.file.Files.createDirectories(f.getParent()); java.nio.file.Files.write(f, secret); } } k = secret; }
            var m = javax.crypto.Mac.getInstance("HmacSHA256"); m.init(new javax.crypto.spec.SecretKeySpec(k, "HmacSHA256")); return HexFormat.of().formatHex(m.doFinal(sansPasse(entree).getBytes(java.nio.charset.StandardCharsets.UTF_8))); } catch (IOException | java.security.GeneralSecurityException e) { JOURNAL.warn("Pas de nom de voyageur : {}", e.toString()); return ""; }
    }
    private static byte[] secret;
    private static JsonObject capacites() { JsonObject o = new JsonObject(); o.addProperty("trois_d", true); o.addProperty("memoire_mo", java.lang.Runtime.getRuntime().maxMemory() >> 20); o.addProperty("triangles", 2_000_000); o.addProperty("debit_kbps", 20_000); o.addProperty("choses", 1); return o; }

    // --- à chaque image, avant tout le reste ----------------------------------------------------------------------------------------
    public static void image(DeltaTracker d) {
        if (imbrique()) return; Failles.image(); if (CHEZ.isEmpty()) return; Minecraft mc = mc(); long t = net.minecraft.Util.getMillis();
        for (Chez c : List.copyOf(CHEZ.values())) {
            if (c.v == null && c.adresse != null && c.non == null) { c.v = new Visite(c.adresse, CACHE, capacites(), new Peintre(), chezEux(c.entree), c.porte(), passe(c.entree)); c.lieu = 0; String q = System.getProperty("nexus.scene.qualite"); if (q != null) { c.v.peintre.qualite = Peintre.Qualite.valueOf(q); c.v.peintre.fixe = true; } mc.getMainRenderTarget().enableStencil(); }
            if (c.v != null) { c.v.tour(); if (c != dedans && c.v.rendu != null) { Bagages.rendre(c.v.rendu); c.v.rendu = null; } if (c == parOu) porter(); if (c.v.souci() != null) { JOURNAL.info("Univers {} : {}", c.entree, c.v.souci()); if (dedans == c) revenir(false, "coupé"); c.fermer(); c.non = "parti"; } }
            if (c.non != null && c.relance == 0) c.relance = t + 5000; if (c.relance != 0 && t > c.relance && c != dedans) { c.relance = 0; joindre(c); }
            if (c != dedans && t - c.vu > 15_000 && (c != parOu || traversee == null)) { c.fermer(); CHEZ.remove(c.entree); }
        }
        LocalPlayer j = mc.player; if (j == null || mc.level == null) return; if (dedans != null && (!j.isAlive() || traversee == null && j.level() != porteMonde)) { revenir(true, "corps parti"); return; }
        float k = d.getGameTimeDeltaPartialTick(true);
        if (dedans == null) {
            Vec3 o = j.getEyePosition(k); for (Porte p : portes) {
                Chez c = CHEZ.get(p.scene()); p.montre = !p.isRemoved() && Vues.scene(p) && (p.ouverte() || p.faille() && p.etat() == 2) && c != null && c.v != null && c.v.prete() && Cadre.de(p, c, c.par(p)) != null; if (p.level() != j.level()) continue; Vec3 a = AVANT.put(p, o); if (!p.montre || a == null || j.isPassenger() || j.isSpectator() || mc.getCameraEntity() != j) continue;
                Cadre q = Cadre.de(p, c, c.par(p), a); Plat.Passe g = passeDe(c, p); Vector3d q0 = q.versLa(a), q1 = q.versLa(o); if (p.ouverte() && (!p.faille() || Failles.ouverture(p) > .5f) && (g != null && g.grandit() ? approcher(q, q0, q1) : q.traverse(q0, q1))) { entrer(c, p, q, j, k, o.subtract(a)); break; }
            }
        }
        if (dedans != null) { /* d'une scène, on revoit Minecraft par sa porte ; les autres portes à scène y sont des tourbillons */ if (approche()) for (Porte p : portes) { Chez c = CHEZ.get(p.scene()); if (c != null) c.vu = t; } else for (Porte p : portes) if (p != porte) p.montre = false; suivre(j, t); tenir(t); if (dedans != null) { if (plat != null) avancerPlat(mc, j); else avancer(mc, j, t); } }
    }
    private static net.minecraft.world.level.Level porteMonde;
    private static void entrer(Chez c, Porte p, Cadre q, LocalPlayer j, float k, Vec3 pas) {
        Minecraft mc = mc(); Vec3 pieds = j.getPosition(k); traversee = null; rive = null; parOu = null; loin = false; noir = 0; bout = c.par(p); dedans = c; fente = null; porte = p; porteMonde = j.level(); cadre = q; Vec3 dir = new Vec3(pas.x, 0, pas.z).normalize(); retour = pieds.subtract(dir.scale(1)); Vector3d x = q.versLa(pieds); Vec3 e = j.getDeltaMovement(); Vector3d v = Cadre.tourner(e.x * 20, java.lang.Math.max(e.y * 20, -3), e.z * 20, -q.tour); x.y = java.lang.Math.max(x.y, q.la.y + .001); { Plat.Passe g = passeDe(c, p); if (g != null && g.grandit()) { Vector3f n = q.porte.normale(); x.set(q.la.x + n.x * .1, q.la.y + .001, q.la.z + n.z * .1); } }
        c.v.entrer(bout, new double[]{x.x, x.y, x.z}, new double[]{v.x, v.y, v.z}, q.lacet(j.getViewYRot(k))); hauteurOeil = (float) (j.getEyePosition(k).y - pieds.y); avantLa = null; image0 = 0;
        camera = mc.options.getCameraType(); mc.options.setCameraType(CameraType.FIRST_PERSON); KeyMapping.releaseAll(); j.setSprinting(false); j.setDeltaMovement(Vec3.ZERO); mc.gameMode.stopDestroyBlock(); if (mc.screen != null) mc.setScreen(null); mc.getWindow().setTitle(c.v.scene.nom); PacketDistributor.sendToServer(new Reseau.Seuils(p.getId(), true)); if (c.v.scene.plat != null && !p.faille()) aplatir(c, q, j, k); if (plat != null && plat.passe.grandit()) retour = pieds; c.v.rendu = null; Bagages.demander(p.getId(), c.v.jeton);
    }
    /** Le bagage signé par l'univers quitté, pour celui où l'on est. */ static void porter(byte[] b) { if (dedans != null && dedans.v != null && dedans.v.voyage) dedans.v.bagage(b); }
    /** Un pas là-bas, puis où est l'œil ; repasser la porte ramène dans Minecraft, au même endroit et du même élan. */
    private static void avancer(Minecraft mc, LocalPlayer j, long t) {
        Visite v = dedans.v; net.minecraft.client.Options o = mc.options; boolean libre = mc.screen == null && mc.isWindowActive(); float av = !libre ? 0 : (tenue(o.keyUp) ? 1 : 0) - (tenue(o.keyDown) ? 1 : 0), co = !libre ? 0 : (tenue(o.keyLeft) ? 1 : 0) - (tenue(o.keyRight) ? 1 : 0);
        if (v.scene.vise) { int b = !libre ? 0 : (tenue(o.keyAttack) ? nexus.scene.Pas.AGIR : 0) | (tenue(o.keyJump) || tenue(o.keyUse) ? nexus.scene.Pas.SAUT : 0) | (tenue(o.keySprint) || tenue(o.keyShift) ? nexus.scene.Pas.COURSE : 0); v.marcher(av, co, b, cadre.lacet(j.getYRot()), (float) java.lang.Math.toRadians(-j.getXRot())); }
        else if (v.scene.jeu) { int b = !libre ? 0 : (tenue(o.keyAttack) ? nexus.scene.Pas.AGIR : 0) | (tenue(o.keyUse) || tenue(o.keyInventory) || tenue(o.keyJump) ? nexus.scene.Pas.SERVIR : 0) | (tenue(o.keySprint) || tenue(o.keyShift) ? nexus.scene.Pas.COURSE : 0); v.marcher(av, co, b, cadre.lacet(j.getYRot())); }
        else v.marcher(av, co, libre && tenue(o.keyJump), libre && (tenue(o.keySprint) || tenue(o.keyShift)), cadre.lacet(j.getYRot()));
        // un autre lieu du même univers : la porte y est ailleurs, on repart de là
        if (!v.prete()) return; if (dedans.lieu != v.changements) { dedans.lieu = v.changements; avantLa = null; image0 = 0; Cadre q = porte == null ? null : Cadre.de(porte, dedans, bout); if (q != null) cadre = q; else porte = null; }
        if (v.regard != null) { float y = (float) java.lang.Math.toDegrees(v.regard + cadre.tour); v.regard = null; if (v.regardT != null) { float x = (float) -java.lang.Math.toDegrees(v.regardT); v.regardT = null; j.setXRot(x); j.xRotO = x; } j.setYRot(y); j.yRotO = j.yHeadRot = j.yHeadRotO = j.yBodyRot = y; avantLa = null; }
        float dt = image0 == 0 ? 0 : Math.min(.1f, (t - image0) / 1000f); image0 = t; hauteurOeil += ((float) v.oeil() - hauteurOeil) * (1 - (float) java.lang.Math.exp(-dt * 8)); Vector3d p = v.pieds(); oeil = new Vector3d(p.x, p.y + hauteurOeil + v.balOeil(), p.z); oeilIci = cadre.versIci(oeil);
        if (porte != null && porte.isRemoved()) porte = null; Vector3d a = avantLa; avantLa = new Vector3d(oeil); if (fente != null && a != null && sauter(j, a)) return; if (porte != null && a != null && (!porte.faille() || Failles.ouverture(porte) > .5f && (loin || porte.ouverte())) && cadre.traverse(a, oeil)) {
            Vec3 la = cadre.versIci(p); Vector3d e = Cadre.tourner(v.corps.v[0] / 20, 0, v.corps.v[2] / 20, cadre.tour); double r = cadre.moitie - .32, c = java.lang.Math.cos(java.lang.Math.toRadians(porte.getYRot())), s = java.lang.Math.sin(java.lang.Math.toRadians(porte.getYRot())), x = (la.x - cadre.ici.x) * c + (la.z - cadre.ici.z) * s, k = r > 0 ? java.lang.Math.max(-r, java.lang.Math.min(r, x)) - x : 0;
            Vec3 b = new Vec3(la.x + c * k, java.lang.Math.max(la.y, cadre.ici.y), la.z + s * k); if (j.level().noCollision(j, j.getBoundingBox().move(b.subtract(j.position())).deflate(.02))) { retour = b; j.setDeltaMovement(e.x, 0, e.z); } if (loin) { if (dechire()) JOURNAL.info("Faille : ressorti dans Minecraft"); revenir(false, "sortie", true); } else revenir(false, "porte repassée");
        }
    }
    /** perdu : le corps n'est plus là où on l'avait laissé (mort, autre monde) ; on n'y touche pas. */
    private static void revenir(boolean perdu, String cause) { revenir(perdu, cause, false); }
    /** sorti : par l'autre bout d'un couloir. */
    private static void revenir(boolean perdu, String cause, boolean sorti) {
        Minecraft mc = mc(); Chez c = dedans; if (c == null) return; dedans = null; if (plat != null && plat.calme && !plat.enSortie()) voiler(); plat = null; platVue = null; JOURNAL.info("Retour de {} : {}", c.entree, cause); if (c.v != null) { if (c.v.voyage) c.v.sortir(sorti && traversee != null && !dechire() ? traversee.porte() : null); c.oreille.taire(); } LocalPlayer j = mc.player;
        boolean la = loin, f = dechire(); loin = false; if (fente != null) { fente.v.tenue = false; if (!sorti) { fente.v.d.fermer(Failles.t()); coudre(fente); Failles.dire("fermer"); } fente = null; } if (la && !sorti) { noir = net.minecraft.Util.getMillis() + 4000; rive = null; } if (j != null && !perdu && (!la || sorti)) { Vec3 e = j.getDeltaMovement(); j.moveTo(retour.x, retour.y, retour.z, j.getYRot(), j.getXRot()); j.xo = j.xOld = retour.x; j.yo = j.yOld = retour.y; j.zo = j.zOld = retour.z; j.setDeltaMovement(e); j.fallDistance = 0; }
        if (camera != null) mc.options.setCameraType(camera); if (mc.screen instanceof Fenetres) mc.setScreen(null); KeyMapping.releaseAll(); if (mc.screen == null) KeyMapping.setAll(); mc.updateTitle(); AVANT.clear(); if (sorti) { dire("sorti", "", ""); if (f) { traversee = null; parOu = null; } } else { traversee = null; if (mc.getConnection() != null) PacketDistributor.sendToServer(new Reseau.Seuils(porte == null ? 0 : porte.getId(), false)); } porte = null; porteMonde = null;
    }
    private static void quitter() { plat = null; platVue = null; VUS.clear(); fente = null; traversee = null; rive = null; parOu = null; loin = false; noir = 0; if (dedans != null) { dedans = null; if (camera != null) mc().options.setCameraType(camera); mc().updateTitle(); } CHEZ.values().forEach(Chez::fermer); CHEZ.clear(); portes = List.of(); absents = Set.of(); AVANT.clear(); porte = null; porteMonde = null; Thread.ofVirtual().start(() -> Ligne.ranger(CACHE)); }

    // --- la scène dans le cadre ------------------------------------------------------------------------------------------------------
    /** La même image, avec d'autres distances : la scène va plus loin que la vue de Minecraft. */
    private static Matrix4f lointain(Matrix4f p) { float n = .05f, f = mc().gameRenderer.getDepthFar(), F = 3000, A = -(f + n) / (f - n), B = -2 * f * n / (f - n), A2 = -(F + n) / (F - n), B2 = -2 * F * n / (F - n), a = B2 / B, b = a * A - A2; return new Matrix4f(p).m02(a * p.m02() + b * p.m03()).m12(a * p.m12() + b * p.m13()).m22(a * p.m22() + b * p.m23()).m32(a * p.m32() + b * p.m33()); }
    private static void dessin(RenderLevelStageEvent e) {
        if (!imbrique()) projVue = new Matrix4f(e.getProjectionMatrix()); boolean fin = Shaders.paquet(); if (e.getStage() != (fin ? RenderLevelStageEvent.Stage.AFTER_LEVEL : RenderLevelStageEvent.Stage.AFTER_BLOCK_ENTITIES) || dedans != null && !approche() || portes.isEmpty()) return; Minecraft mc = mc(); Vec3 o = e.getCamera().getPosition();
        for (Porte p : portes) {
            if (!p.montre || p == porte && dedans != null || p.level() != mc.level || p.distanceToSqr(o) > 96 * 96 || !e.getFrustum().isVisible(p.getBoundingBoxForCulling())) continue; Chez c = CHEZ.get(p.scene()); if (c == null || c.v == null || !c.v.prete()) continue; Cadre q = Cadre.de(p, c, c.par(p), o); if (q == null || p.faille() && Failles.ouverture(p) < .02f) continue;
            double t = c.v.heure(); Matrix4f vue = q.vue(e.getModelViewMatrix()); Vector3d w = q.versLa(o); c.v.peintre.dansLaPorte(parLaPorte(new Peintre.Image(vue, lointain(e.getProjectionMatrix()), w, t, c.v.horloges, c.v.mobiles(t, q.porte), c.v.futur(), c.v.dresses(t), 0), p, c, vue, w), q.porte, fin ? 0 : Pochoir.couche(), e.getProjectionMatrix());
            if (p.grande() && !fin) { float k = e.getPartialTick().getGameTimeDeltaPartialTick(false); var ps = e.getPoseStack(); MultiBufferSource.BufferSource b = mc.renderBuffers().bufferSource(); ps.pushPose(); ps.translate(p.getX() - o.x, p.getY() - o.y + p.milieu(), p.getZ() - o.z); ps.mulPose(com.mojang.math.Axis.YP.rotationDegrees(-p.getYRot())); Passages.rectangle(p, 1, (p.tickCount + k) / 20, ps, b, mc.font, java.lang.Math.sqrt(p.distanceToSqr(o))); ps.popPose(); b.endBatch(); }
        }
    }
    /** Le filet de lumière d'une porte à scène se dessine après elle, sinon il la cacherait. */ static boolean apres(Porte p) { return p.montre && !Shaders.paquet(); }

    // --- la scène partout --------------------------------------------------------------------------------------------------------------
    private static Matrix4f vueMc = new Matrix4f(), projMc = new Matrix4f(); private static boolean ouvert;
    /** Minecraft ne se dessine plus que derrière la porte, et seulement si elle se voit. rendre : son dessin, avec la vue et la projection données. */
    public static void monde(Matrix4f vue, Matrix4f projection, BiConsumer<Matrix4f, Matrix4f> rendre) {
        if (dedans == null || imbrique()) { rendre.accept(vue, projection); return; } Minecraft mc = mc(); vueMc = new Matrix4f(vue); projMc = new Matrix4f(projection); ouvert = false; if (approche()) { ouvert = true; rendre.accept(vue, projection); return; } projVue = new Matrix4f(projection); if (porte == null) return; if (plat != null) { if (platVue == null || plat.plate() || cadre.versLa(oeilIci).sub(cadre.la).dot(new Vector3d(cadre.porte.normale())) < .02) return; vue = cadre.vueIci(platVue.vue()); float s = platVue.projection().m11() / lointain(projection).m11(); projection = new Matrix4f().scaling(s, s, 1).mul(projection); mc.levelRenderer.prepareCullFrustum(oeilIci, vue, projection); } if (porte.faille()) { if (Failles.ouverture(porte) < .02f) return; Cadre n = Cadre.de(porte, dedans, bout); if (n != null) cadre = n; } Vec3 o = oeilIci; AABB b = porte.getBoundingBoxForCulling().move(-o.x, -o.y, -o.z); if (o.distanceToSqr(cadre.ici) > 64 * 64) return;
        FrustumIntersection f = new FrustumIntersection(new Matrix4f(projection).mul(vue)); double d = distance(); if (d > 1 && !f.testAab((float) b.minX, (float) b.minY, (float) b.minZ, (float) b.maxX, (float) b.maxY, (float) b.maxZ)) return; ouvert = true;
        Matrix4f p = d < .06 ? projection : coupee(projection, vue, d); boolean s = mc.smartCull; mc.smartCull = false; mc.gameRenderer.resetProjectionMatrix(p); try { rendre.accept(vue, p); } finally { mc.smartCull = s; mc.gameRenderer.resetProjectionMatrix(projection); }
    }
    private static Vec3 normale() { double y = java.lang.Math.toRadians(porte.getYRot()); return new Vec3(-java.lang.Math.sin(y), 0, java.lang.Math.cos(y)); }
    private static double distance() { return java.lang.Math.abs(cadre.ici.subtract(oeilIci).dot(normale())); }
    /** Rien de ce qui est entre l'œil et la porte : le plan proche devient celui du cadre (Lengyel, « oblique near-plane clipping »). */
    static Matrix4f coupee(Matrix4f p, Matrix4f vue, double d) {
        Vec3 n = normale(); double s = java.lang.Math.signum(cadre.ici.subtract(oeilIci).dot(n)); Vector3f w = vue.transformDirection(new Vector3f((float) (n.x * s), 0, (float) (n.z * s))); Vector4f c = new Vector4f(w.x, w.y, w.z, (float) -d + .02f), q = new Matrix4f(p).invert().transpose().transform(new Vector4f(c)); q.set(java.lang.Math.signum(q.x), java.lang.Math.signum(q.y), 1, 1); new Matrix4f(p).invert().transform(q);
        Vector4f r = new Vector4f(p.m03(), p.m13(), p.m23(), p.m33()); float a = 2 * r.dot(q) / c.dot(q); return new Matrix4f(p).m02(a * c.x - r.x).m12(a * c.y - r.y).m22(a * c.z - r.z).m32(a * c.w - r.w);
    }
    /** Après Minecraft, par-dessus lui. */
    public static void finir() {
        if (dedans == null || imbrique()) return; Visite v = dedans.v; double t = v.heure(); Matrix4f vue = cadre.vue(vueMc); mc().getMainRenderTarget().bindWrite(true); if (!ouvert) { GL11.glClearColor(0, 0, 0, 1); }
        if (!v.prete()) { var f = mc().getMainRenderTarget(); v.devant(f.width, f.height); return; }
        if (plat != null) { finirPlat(v, t); mc().getMainRenderTarget().bindWrite(true); return; }
        v.peintre.partout(new Peintre.Image(vue, lointain(projMc), oeil, t, v.horloges, v.mobiles(t, porte == null ? null : cadre.porte), v.futur(), v.dresses(t), v.clair), ouvert ? cadre.porte : null);
        dechirures(vue, v);
        var f = mc().getMainRenderTarget(); v.devant(f.width, f.height);
    }

    // --- les sons ------------------------------------------------------------------------------------------------------------------------
    /** Pendant une visite, ce qu'on entend de Minecraft entre par la porte ; null : il est dans Minecraft. */
    static Ecoute.Passage passage() { return dedans == null || cadre == null ? null : new Ecoute.Passage(null, porte == null || porte.isRemoved() || !porte.ouverte() ? RIEN : Ecoute.trou(porte), a -> a, a -> a); }
    private static final nexus.scene.Ouie.Trou RIEN = new nexus.scene.Ouie.Trou(new Vector3d(0, -1e6, 0), new Vector3d(1, 0, 0), new Vector3d(0, 1, 0), 0, 0);
    private static void ecouter(RenderFrameEvent.Post e) {
        Minecraft mc = mc(); if (CHEZ.isEmpty() || mc.player == null) return; float son = mc.options.getSoundSourceVolume(SoundSource.BLOCKS); /* celui du volume principal est déjà dans l'oreille du jeu */ Camera cam = mc.gameRenderer.getMainCamera(); Matrix4f m = new Matrix4f().rotation(cam.rotation().conjugate(new Quaternionf()));
        for (Chez c : CHEZ.values()) { if (c.v == null || !c.v.prete()) continue; if (c == dedans) { c.oreille.trou = null; c.oreille.tour(c.v, cadre.vue(m), oeil, son); continue; } Porte p = null; for (Porte x : portes) if (x.montre && x.level() == mc.player.level() && x.scene().equals(c.entree) && (p == null || x.distanceToSqr(cam.getPosition()) < p.distanceToSqr(cam.getPosition()))) p = x;
            // d'ici, on n'entend que ce qui passe par l'ouverture
            if (entendre(c, m, son)) continue; Cadre q = p == null || dedans != null || p.faille() && !p.ouverte() ? null : Cadre.de(p, c, c.par(p), cam.getPosition()); if (q == null) { c.oreille.taire(); continue; } var t = q.porte; double h = p.grande() ? p.hauteur() / 2. : 1.172; c.oreille.trou = new nexus.scene.Ouie.Trou(new Vector3d(q.la).add(0, p.milieu(), 0), new Vector3d(t.droite()), new Vector3d(0, 1, 0), q.moitie, h); c.oreille.tour(c.v, q.vue(m), q.versLa(cam.getPosition()), son); }
    }

    // --- les commandes ------------------------------------------------------------------------------------------------------------------------
    static boolean tenue(KeyMapping k) { InputConstants.Key q = k.getKey(); long w = mc().getWindow().getWindow(); return q.getType() == InputConstants.Type.MOUSE ? GLFW.glfwGetMouseButton(w, q.getValue()) == 1 : q.getType() == InputConstants.Type.KEYSYM && q.getValue() > 0 && InputConstants.isKeyDown(w, q.getValue()); }
    /** Le clavier, avant Minecraft et tous ses mods. true : c'est à nous, eux n'en sauront rien. */
    public static boolean touche(int k, int scan, int action) {
        Minecraft mc = mc(); if (dedans == null || mc.screen != null) return false; if (mc.options.keyFullscreen.matches(k, scan)) return false; if (action != 1) return true; if (k == GLFW.GLFW_KEY_ESCAPE) mc.setScreen(new Pause()); else if (Failles.TOUCHE.matches(k, scan)) Failles.presser(); else if (dedans.v.scene.jeu) { for (int i = 0; i < 9; i++) if (mc.options.keyHotbarSlots[i].matches(k, scan)) dedans.v.choisir(i + 1); if (mc.options.keyInventory.matches(k, scan) || mc.options.keyUse.matches(k, scan)) dedans.v.impulsions |= nexus.scene.Pas.SERVIR; } else if (k == GLFW.GLFW_KEY_E) agir(); return true;
    }
    private static Scene.Cible cible() { LocalPlayer j = mc().player; if (dedans == null || plat != null || j == null) return null; double y = cadre.lacet(j.getYRot()), x = java.lang.Math.toRadians(j.getXRot()), c = java.lang.Math.cos(x); return dedans.v.cible(oeil, new Vector3f((float) (-java.lang.Math.sin(y) * c), (float) -java.lang.Math.sin(x), (float) (java.lang.Math.cos(y) * c))); }
    private static void agir() { Scene.Cible c = cible(); if (c != null) dedans.v.agir(c.id()); }

    // --- ce qu'on lit : une police et des formes à nous --------------------------------------------------------------------------------------------
    private static final Style POLICE = Style.EMPTY.withFont(net.minecraft.resources.ResourceLocation.fromNamespaceAndPath("nexus", "ailleurs"));
    static void mot(GuiGraphics g, String s, int x, int y, int c, boolean milieu) { Component t = Component.literal(s).withStyle(POLICE); g.drawString(mc().font, t, milieu ? x - mc().font.width(t) / 2 : x, y, c, false); }
    static int large(String s) { return mc().font.width(Component.literal(s).withStyle(POLICE)); }
    private static void devant(RenderGuiEvent.Pre e) {
        if (noir != 0) { LocalPlayer j = mc().player; if (net.minecraft.Util.getMillis() > noir || j == null || rive != null && !rive.loin() && arrive(j, rive)) { noir = 0; rive = null; } else { e.getGuiGraphics().fill(0, 0, e.getGuiGraphics().guiWidth(), e.getGuiGraphics().guiHeight(), 0xFF000000); if (dedans == null) { e.setCanceled(true); return; } } }
        devoiler(e.getGuiGraphics()); if (dedans == null) return; float reste = reste(); if (reste > 0) { com.mojang.blaze3d.systems.RenderSystem.enableBlend(); e.getGuiGraphics().setColor(1, 1, 1, reste); return; } e.setCanceled(true); Minecraft mc = mc(); GuiGraphics g = e.getGuiGraphics(); int x = g.guiWidth() / 2, y = g.guiHeight() / 2; if (mc.screen != null) return; if (net.minecraft.Util.getMillis() < annonceFin) { int w = large(annonce) + 20; g.fill(x - w / 2, y + 40, x + w / 2, y + 56, 0xB0101418); mot(g, annonce, x, y + 44, 0xFFE8EEF2, true); } if (dedans.v.scene.jeu || plat != null) return; Scene.Cible c = cible();
        g.fill(x - 1, y - 1, x + 1, y + 1, c == null ? 0x70FFFFFF : 0xFFFFFFFF); if (c == null) return; String s = c.texte(); int w = large(s) + 26; g.fill(x - w / 2, y + 16, x + w / 2, y + 32, 0xB0101418); g.fill(x - w / 2 + 3, y + 19, x - w / 2 + 14, y + 29, 0xFFE8EEF2); mot(g, "E", x - w / 2 + 6, y + 20, 0xFF101418, false); mot(g, s, x - w / 2 + 19, y + 20, 0xFFE8EEF2, false);
        if (dedans.v.menu != null) mc.setScreen(new Menu());
    }
    /** Nos écrans : un fond uni, des rectangles, la même police. */
    abstract static class Fenetres extends Screen {
        record Bouton(int x, int y, int w, int h, String nom, Runnable r) {} final List<Bouton> boutons = new ArrayList<>(); Fenetres() { super(Component.empty()); }
        @Override public boolean isPauseScreen() { return false; } @Override public void renderBackground(GuiGraphics g, int x, int y, float p) { } @Override protected void renderBlurredBackground(float p) { }
        void bouton(GuiGraphics g, int mx, int my, int x, int y, int w, String n, Runnable r) { boolean s = mx >= x && mx < x + w && my >= y && my < y + 20; g.fill(x, y, x + w, y + 20, s ? 0xFFE8EEF2 : 0x40E8EEF2); mot(g, n, x + w / 2, y + 6, s ? 0xFF101418 : 0xFFE8EEF2, true); boutons.add(new Bouton(x, y, w, 20, n, r)); }
        @Override public boolean mouseClicked(double x, double y, int b) { for (Bouton q : List.copyOf(boutons)) if (x >= q.x && x < q.x + q.w && y >= q.y && y < q.y + q.h) { q.r.run(); return true; } return true; }
        @Override public void tick() { if (dedans == null) minecraft.setScreen(null); }
    }
    /** Échap : toujours un chemin de retour, même si l'univers ne répond plus. */
    private static final class Pause extends Fenetres {
        @Override public void render(GuiGraphics g, int mx, int my, float p) { if (dedans == null) return; boutons.clear(); g.fill(0, 0, width, height, 0x90080C10); int x = width / 2, y = height / 2; mot(g, dedans.v.scene.nom, x, y - 44, 0xFFE8EEF2, true); bouton(g, mx, my, x - 70, y - 20, 140, "Continuer", this::onClose); bouton(g, mx, my, x - 70, y + 6, 140, "Revenir à la porte", () -> revenir(false, "à sa demande")); if (traversee != null && !traversee.oblige() && !saut && !dechire()) bouton(g, mx, my, x - 70, y + 32, 140, "Aller de l'autre côté", () -> { saut = true; dire("saut", "", ""); onClose(); }); }
    }
    /** Le menu d'une chose de là-bas : des lignes et des boutons, décrits par l'univers, dessinés par nous. */
    private static final class Menu extends Fenetres {
        @Override public void render(GuiGraphics g, int mx, int my, float p) {
            if (dedans == null || dedans.v.menu == null) return; boutons.clear(); JsonObject m = dedans.v.menu; try { JsonArray l = m.getAsJsonArray("lignes"); int n = java.lang.Math.min(16, l.size()), h = 34 + n * 16 + 8, w = 210, x = width / 2 - w / 2, y = height / 2 - h / 2; g.fill(x, y, x + w, y + h, 0xE0101418); g.fill(x, y, x + w, y + 2, 0xFFF08A3C); mot(g, Scene.texte(m.get("titre").getAsString(), 40), x + 12, y + 11, 0xFFE8EEF2, false); int k = y + 30;
                for (int i = 0; i < n; i++) { JsonObject q = l.get(i).getAsJsonObject(); if (q.has("bouton")) { String b = q.get("bouton").getAsString(), id = m.get("id").getAsString(); bouton(g, mx, my, x + 12, k, w - 24, Scene.texte(q.get("nom").getAsString(), 40), () -> dedans.v.bouton(id, b)); k += 22; } else { mot(g, Scene.texte(q.get("texte").getAsString(), 60), x + 12, k + 2, 0xFFB8C4CC, false); k += 14; } } } catch (RuntimeException e) { dedans.v.menu = null; onClose(); }
        }
        @Override public boolean keyPressed(int k, int s, int m) { if (k == GLFW.GLFW_KEY_E) { onClose(); return true; } return super.keyPressed(k, s, m); }
        @Override public void onClose() { if (dedans != null) dedans.v.menu = null; super.onClose(); }
    }

    /** Un logiciel en direct : la souris et les touches vont à lui. F12 : revenir. */
    private static final class Appli extends Fenetres {
        private final long ouvertA = net.minecraft.Util.getMillis(); private final Set<Integer> bas = new HashSet<>(); private int sx = -1, sy; private double reste;
        private int[] ou(double x, double y) { Plat.Ecran e = plat == null ? null : plat.r.ecran(); if (e == null || !plat.plate()) return null; var f = minecraft.getMainRenderTarget(); double r = f.width / (double) f.height, h = java.lang.Math.max(e.haut(), e.large() / r), w = h * r; int a = (int) java.lang.Math.floor(((x / width - .5) * w / e.large() + .5) * e.l()), b = (int) java.lang.Math.floor(((y / height - .5) * h / e.haut() + .5) * e.h()); return new int[]{Math.clamp(0, e.l() - 1, a), Math.clamp(0, e.h() - 1, b)}; }
        private void souris(double x, double y) { int[] p = ou(x, y); if (p == null || p[0] == sx && p[1] == sy) return; sx = p[0]; sy = p[1]; dedans.v.souris(sx, sy); }
        @Override public void render(GuiGraphics g, int mx, int my, float p) { if (dedans == null || plat == null) return; double q = minecraft.mouseHandler.xpos() / minecraft.getWindow().getScreenWidth() * width, r = minecraft.mouseHandler.ypos() / minecraft.getWindow().getScreenHeight() * height; souris(q, r); if (dedans.v.gestesEnAttente()) dedans.v.envoyerGestes(); long t = net.minecraft.Util.getMillis() - ouvertA; int a = (int) (Math.clamp(0f, 1f, (4200 - t) / 700f) * 255); if (a > 8) { String s = "F12 : revenir"; int w = large(s) + 16, x = width / 2; g.fill(x - w / 2, height - 24, x + w / 2, height - 8, a * 200 / 255 << 24 | 0x101418); mot(g, s, x, height - 20, a << 24 | 0xE8EEF2, true); } }
        @Override public boolean mouseClicked(double x, double y, int b) { souris(x, y); bouton(b, true); return true; } @Override public boolean mouseReleased(double x, double y, int b) { souris(x, y); bouton(b, false); return true; } private void bouton(int b, boolean oui) { if (dedans != null && b < 3 && plat != null && (plat.plate() || !oui)) dedans.v.bouton(b == 0 ? 1 : b == 1 ? 3 : 2, oui); }
        @Override public boolean mouseScrolled(double x, double y, double dx, double dy) { reste += dy; int n = (int) reste; reste -= n; if (n != 0 && dedans != null) dedans.v.molette(Math.clamp(-10, 10, n)); return true; }
        @Override public boolean keyPressed(int k, int s, int m) { if (k == GLFW.GLFW_KEY_F12) { onClose(); return true; } int c = signe(k, s, (m & (GLFW.GLFW_MOD_CONTROL | GLFW.GLFW_MOD_ALT)) != 0); if (c != 0 && dedans != null) { bas.add(c); dedans.v.signe(c, true); } return true; }
        @Override public boolean keyReleased(int k, int s, int m) { for (int c : new int[]{signe(k, s, true)}) if (c != 0 && bas.remove(c) && dedans != null) dedans.v.signe(c, false); return true; }
        @Override public boolean charTyped(char c, int m) { if (c >= 32 && c != 127 && dedans != null && (m & (GLFW.GLFW_MOD_CONTROL | GLFW.GLFW_MOD_ALT)) != GLFW.GLFW_MOD_CONTROL) { int s = c < 256 ? c : 0x1000000 | c; dedans.v.signe(s, true); dedans.v.signe(s, false); } return true; }
        /** Les touches qui n'écrivent rien, en signes de X11 ; lettres : avec Ctrl ou Alt tenus. */
        private static int signe(int k, int scan, boolean lettres) { if (k >= GLFW.GLFW_KEY_F1 && k <= GLFW.GLFW_KEY_F11) return 0xffbe + k - GLFW.GLFW_KEY_F1; int c = switch (k) { case GLFW.GLFW_KEY_ENTER, GLFW.GLFW_KEY_KP_ENTER -> 0xff0d; case GLFW.GLFW_KEY_ESCAPE -> 0xff1b; case GLFW.GLFW_KEY_TAB -> 0xff09; case GLFW.GLFW_KEY_BACKSPACE -> 0xff08; case GLFW.GLFW_KEY_DELETE -> 0xffff; case GLFW.GLFW_KEY_LEFT -> 0xff51; case GLFW.GLFW_KEY_UP -> 0xff52; case GLFW.GLFW_KEY_RIGHT -> 0xff53; case GLFW.GLFW_KEY_DOWN -> 0xff54; case GLFW.GLFW_KEY_HOME -> 0xff50; case GLFW.GLFW_KEY_END -> 0xff57; case GLFW.GLFW_KEY_PAGE_UP -> 0xff55; case GLFW.GLFW_KEY_PAGE_DOWN -> 0xff56; case GLFW.GLFW_KEY_INSERT -> 0xff63; case GLFW.GLFW_KEY_LEFT_SHIFT, GLFW.GLFW_KEY_RIGHT_SHIFT -> 0xffe1; case GLFW.GLFW_KEY_LEFT_CONTROL, GLFW.GLFW_KEY_RIGHT_CONTROL -> 0xffe3; case GLFW.GLFW_KEY_LEFT_ALT -> 0xffe9; default -> 0; }; if (c != 0 || !lettres) return c; String n = GLFW.glfwGetKeyName(k, scan); return n != null && n.length() == 1 ? n.charAt(0) : 0; }
        @Override public boolean shouldCloseOnEsc() { return false; } @Override public void onClose() { if (plat != null) { if (plat.calme) voiler(); plat.quitter(); } super.onClose(); } @Override public void removed() { if (dedans != null && dedans.v != null) for (int c : bas) dedans.v.signe(c, false); bas.clear(); }
    }

    // --- plus rien de Minecraft ---------------------------------------------------------------------------------------------------------------------
    static void brancher(IEventBus jeu) {
        jeu.addListener(Ailleurs::dessin); jeu.addListener(Ailleurs::ecouter); jeu.addListener(EventPriority.HIGHEST, Ailleurs::devant); jeu.addListener(Ailleurs::main); jeu.addListener((RenderGuiEvent.Post e) -> { if (plat != null) e.getGuiGraphics().setColor(1, 1, 1, 1); });
        jeu.addListener((ClientPlayerNetworkEvent.LoggingOut e) -> quitter());
        jeu.addListener((ClientTickEvent.Post e) -> tour());
        jeu.addListener(EventPriority.LOWEST, (MovementInputUpdateEvent e) -> { var i = e.getInput(); if (dedans == null) { if (elan == 0) return; if (touches() != elan) { elan = 0; return; } i.forwardImpulse = elanAvant ? 1 : 0; i.leftImpulse = 0; i.up = elanAvant; i.down = i.left = i.right = false; return; } i.forwardImpulse = i.leftImpulse = 0; i.up = i.down = i.left = i.right = i.jumping = i.shiftKeyDown = false; });
        jeu.addListener(EventPriority.HIGHEST, (InputEvent.MouseButton.Pre e) -> { if (dedans == null || mc().screen != null) return; e.setCanceled(true); if (e.getAction() != 1) return; if (dedans.v.scene.jeu) dedans.v.impulsions |= mc().options.keyAttack.matchesMouse(e.getButton()) ? nexus.scene.Pas.AGIR : mc().options.keyUse.matchesMouse(e.getButton()) ? nexus.scene.Pas.SERVIR : 0; else if (e.getButton() < 2) agir(); });
        jeu.addListener(EventPriority.HIGHEST, (InputEvent.MouseScrollingEvent e) -> { if (dedans == null || mc().screen != null) return; e.setCanceled(true); if (dedans.v.scene.jeu && e.getScrollDeltaY() != 0) dedans.v.choisir(e.getScrollDeltaY() < 0 ? 11 : 12); });
        jeu.addListener(EventPriority.HIGHEST, (RenderPlayerEvent.Pre e) -> { if (absents.contains(e.getEntity().getUUID()) || dedans != null && e.getEntity() == mc().player) e.setCanceled(true); });
        // un écran de Minecraft ne s'ouvre pas là-bas ; ceux qui changent tout (mort, déconnexion) ramènent d'abord
        jeu.addListener(EventPriority.HIGHEST, (ScreenEvent.Opening e) -> { Screen s = e.getNewScreen(); if (dedans == null || s == null || s instanceof Fenetres) return; if (s instanceof PauseScreen) { e.setNewScreen(new Pause()); return; } if (s instanceof DeathScreen || s instanceof DisconnectedScreen || s instanceof ReceivingLevelScreen && traversee == null || s instanceof TitleScreen || s instanceof ConnectScreen || s instanceof GenericMessageScreen || s instanceof ProgressScreen) { revenir(true, "corps parti"); return; } if (s instanceof net.minecraft.client.gui.screens.inventory.AbstractContainerScreen<?> && mc().player != null) mc().player.closeContainer(); e.setCanceled(true); });
    }
    private static void tour() { /* fermer un écran remet le titre de Minecraft */ if (dedans != null && dedans.v != null && dedans.v.scene != null && mc().player != null && mc().player.tickCount % 5 == 0) mc().getWindow().setTitle(dedans.v.scene.nom);
        Minecraft mc = mc(); if (mc.level == null || mc.player == null) return; List<Porte> l = new ArrayList<>(); for (var w : Ouvertures.mondes((net.minecraft.client.multiplayer.ClientLevel) mc.player.level())) for (var e : w.entitiesForRendering()) if (e instanceof Porte p && !p.scene().isEmpty()) l.add(p); for (Porte p : portes) if (!l.contains(p)) p.montre = false; portes = l;
        for (Chez c : CHEZ.values()) { int a = c.v == null ? 0 : (int) (c.v.avancement() * 100); if (c.v != null && c.v.prete()) a = 100; if (c == dedans && a < 100) continue; if (a != c.dit && (a == 100 || a < c.dit || a >= c.dit + 5)) { c.dit = a; PacketDistributor.sendToServer(new Reseau.Avance(c.entree, a)); } }
    }
    private Ailleurs() {}
}
