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
    private static final class Chez { final String entree; Visite v; final Oreille oreille = new Oreille(); volatile String adresse, non; /** Pourquoi on n'y va pas, à lire devant la porte. */ String mot; /** Où est notre faille dans cette scène, et son contour. */ Scene.Porte faille; /** Son décor est un site du web. */ Pages page; String forme = ""; long vu = net.minecraft.Util.getMillis(), relance; int dit = -1, lieu, dernier = -1; Chez(String e) { entree = e; } String porte() { return entree.substring(entree.indexOf('|') + 1); } boolean la() { return v != null && v.prete() && (page == null ? v.scene.page == null : page.prete()); } void fermer() { if (page != null) { page.fermer(); page = null; } faille = null; forme = ""; if (v != null) { oreille.close(); v.fermer(); v = null; } }
        /** Par où l'on y arrive quand on passe cette porte-ci : la sienne, ou la faille par où l'on en est sorti. */ String par(Porte p) { return faille != null && p.faille() && p.forme().equals(forme) ? FAILLE : porte(); }
        Scene.Porte lieu(String id) { if (id.equals(FAILLE)) return faille; if (v != null && v.scene != null) for (Scene.Porte x : v.scene.portes) if (x.id().equals(id)) return x; return null; } }
    private static final String FAILLE = "faille";
    /** La bouche d'un trou de ver dans une scène : sur la faille, ou un peu devant une porte posée, qui peut être contre un mur. */
    private static Trous.Cote cote(Chez c, Scene.Porte q, float rayon) { if (c == null || q == null || c.v == null || !c.v.prete()) return null; double y = java.lang.Math.toRadians(q.yaw()), d = q.id().equals(FAILLE) || flotte(c) ? 0 : rayon + .4, h = flotte(c) ? nexus.scene.Trou.FLOTTE : java.lang.Math.max(.8, java.lang.Math.min(2.4, c.v.oeil())); /* à hauteur des yeux de celui qui marche là */ return new Trous.Cote("scene:" + c.entree, null, c.v, new Vector3d(q.p()[0] + java.lang.Math.sin(y) * d, q.p()[1] + h, q.p()[2] - java.lang.Math.cos(y) * d), q.yaw(), h); }
    static Trous.Cote cote(Porte p) { Chez c = CHEZ.get(p.scene()); return c == null || !c.la() ? null : cote(c, c.lieu(c.par(p)), p.rayon()); }
    /** Cette porte mène à une page, qui ne se voit que d'un côté ? */ static boolean page(Porte p) { Chez c = CHEZ.get(p.scene()); return c != null && c.v != null && c.v.scene != null && c.v.scene.page != null; }
    /** Le trou de ver par où l'on regarde de la scène où l'on est, s'il y en a un, et ses deux côtés. */
    private record Ver(Trous t, Trous.Cote ici, Trous.Cote la, boolean mc) {}
    private static Ver ver() {
        if (dedans == null) return null; Fente f = fente; if (f != null) { if (f.v.t == null) return null; float r = f.v.t.rayon; boolean mc = f.mc && porte != null && porte.faille() && !porte.isRemoved(); return new Ver(f.v.t, cote(dedans, f.ici(), r), f.mc ? mc ? Trous.ici(porte) : null : cote(f.autre(), f.dela(), r), mc); }
        if (porte == null || !porte.ver()) return null; Failles.Vue v = Failles.vue(porte); return v == null || v.t == null ? null : new Ver(v.t, cote(dedans, dedans.lieu(bout), v.t.rayon), Trous.ici(porte), true);
    }
    // --- là où l'on flotte ---
    /** La tête de celui qui flotte ; null partout ailleurs. */ private static Flotteur tete;
    private static boolean flotte(Chez c) { return c != null && c.v != null && c.v.scene != null && c.v.scene.voyageur.flotte(); }
    /** La souris, quand Minecraft voudrait tourner son corps. */ public static boolean tourner(net.minecraft.world.entity.Entity e, double x, double y) { if (tete == null || dedans == null || e != mc().player || imbrique()) return false; suivreTete((LocalPlayer) e); tete.tourner(x, y); porterTete((LocalPlayer) e); return true; }
    /** Quelqu'un d'autre a tourné son corps (un passage, l'univers) : la tête repart de là, droite. */ private static void suivreTete(LocalPlayer j) { if (java.lang.Math.abs(j.getYRot() - tete.lacet) > .01f || java.lang.Math.abs(j.getXRot() - tete.tangage) > .01f) tete.viser(j.getYRot(), j.getXRot()); }
    private static void porterTete(LocalPlayer j) { j.setYRot(tete.lacet); j.setXRot(tete.tangage); j.yRotO = j.yHeadRot = j.yHeadRotO = j.yBodyRot = j.yBodyRotO = tete.lacet; j.xRotO = tete.tangage; }
    private static void flotter(Visite v, LocalPlayer j, boolean libre, float av, float co, long t) {
        if (tete == null) { Trous.pencher(j, j.getXRot()); tete = new Flotteur(j.getYRot(), j.getXRot()); } suivreTete(j); double dt = image0 == 0 ? 0 : java.lang.Math.min(.1, (t - image0) / 1000.); tete.redresser(dt, presDuPassage()); porterTete(j);
        net.minecraft.client.Options o = mc().options; float h = !libre ? 0 : (tenue(o.keyJump) ? 1 : 0) - (tenue(o.keyShift) ? 1 : 0); Vector3d d = tete.poussee(av, co, h); double n = d.length(); int b = libre && tenue(o.keySprint) ? nexus.scene.Pas.COURSE : 0; if (n < 1e-6) { v.marcher(0, 0, b, cadre.lacet(j.getYRot())); return; }
        v.marcher((float) n, 0, b, cadre.lacet((float) java.lang.Math.toDegrees(java.lang.Math.atan2(-d.x, d.z))), (float) java.lang.Math.asin(java.lang.Math.max(-1, java.lang.Math.min(1, d.y / n))));
    }
    /** Un passage vers Minecraft, ou vers un lieu où l'on marche, tout près : on s'y présente la tête droite. */
    private static boolean presDuPassage() { Scene.Porte q = fente != null && fente.fin != 0 ? fente.ici() : porte != null ? dedans.lieu(bout) : null; return q != null && oeil.distance(q.p()[0], q.p()[1] + nexus.scene.Trou.FLOTTE, q.p()[2]) < 2; }
    /** Les yeux de qui ressort en flottant deviennent ceux de quelqu'un de debout. */ private static Vector3d debout(Vector3d p) { return flotte(dedans) ? new Vector3d(p.x, p.y + hauteurOeil - 1.62, p.z) : p; }
    private static Trous.Cote faire; private static int face;
    /** Le rapport entre deux mondes après un passage : là où il était, là où il ressort ; le regard de Minecraft ne tourne pas, c'est le monde qui tourne autour. */
    private static Cadre apres(Cadre q, Vec3 ici, Vector3d la, float yaw, double lacet) { return new Cadre(ici, java.lang.Math.toRadians(yaw - lacet), la, q.porte, q.moitie, q.haut); }
    private static final Map<String, Chez> CHEZ = new HashMap<>(); private static List<Porte> portes = List.of(); private static Set<UUID> absents = Set.of(); static final Path CACHE = Path.of("nexus", "scenes");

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
        /** De la scène vers l'œil, quand Minecraft regarde par `m`. */ Matrix4f vue(Matrix4f m) { return new Matrix4f(m).rotateY((float) -tour); }
        float lacet(float yaw) { return (float) (java.lang.Math.toRadians(yaw) - tour); }
        /** L'œil est-il passé par le cadre entre ces deux places de la scène ? */
        boolean traverse(Vector3d a, Vector3d b) { return passe(porte, moitie, haut, a, b); }
        static boolean passe(Peintre.Porte porte, float moitie, float haut, Vector3d a, Vector3d b) { Vector3d la = porte.p();
            Vector3f n = porte.normale(), r = porte.droite(); double d = (a.x - la.x) * n.x + (a.z - la.z) * n.z, e = (b.x - la.x) * n.x + (b.z - la.z) * n.z; if (d == 0 || (d > 0) == (e > 0) || a.distanceSquared(b) > 25) return false;
            double k = d / (d - e), x = a.x + (b.x - a.x) * k - la.x, y = a.y + (b.y - a.y) * k - la.y, z = a.z + (b.z - a.z) * k - la.z; return java.lang.Math.abs(x * r.x + z * r.z) < moitie && y > 0 && y < haut;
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
        if (t < demande || saut) return; if (dechire()) { if (!loin && fente != null && !fente.v.fermee()) { demande = t + 3000; dire("la", "", ""); } return; } Vector3d o = v.pieds(); double a = 1e9, b = 1e9; for (Scene.Porte p : v.scene.portes) { double d = o.distance(p.p()[0], p.p()[1], p.p()[2]); if (p.id().equals(dedans.porte())) a = d; if (p.id().equals(traversee.porte())) b = d; }
        boolean veut = sortieOuverte && (b < 12 || (loin ? b < a + 6 : b < a)); if (veut != loin) { demande = t + 3000; dire(veut ? "la" : "ici", "", ""); }
    }
    /** Cette porte est celle par où l'on regarde déjà. */ static boolean bout(Porte p) { return dedans != null && porte != null && p != porte && p.position().distanceToSqr(porte.position()) < .01 && p.level() == porte.level(); }
    /** Immersive Portals rappelle le dessin du jeu pour chaque monde vu par une porte. Seul le premier appel est l'image du joueur : les autres ne touchent à rien d'ici, sinon la scène prend leur vue (celle d'un monde retourné, par exemple). */
    private static int etage; public static void etage(int k) { etage += k; } public static boolean imbrique() { return etage > 1 || Trous.face(); }
    /** Son corps ne bouge pas tant qu'il est là-bas : ni chute, ni vol, ni choc. */ public static boolean fige(net.minecraft.world.entity.Entity e) { return dedans != null && e == mc().player; }
    /** Où est la caméra de Minecraft pendant qu'on est là-bas : au même endroit par rapport à la porte. */ public static Vec3 oeilIci() { return oeilIci; }
    private static Minecraft mc() { return Minecraft.getInstance(); }

    // --- une faille ouverte dans une scène (docs/FAILLES.md) --------------------------------------------------------------------------
    /** Vers une autre scène, tout se passe ici : on reste relié aux deux, le corps ne bouge pas. Vers un Minecraft, c'est une traversée (Couloirs) dont la sortie est la faille. */
    private static final class Fente { final Chez de; Chez la; final String forme; final Failles.Vue v; final int n; Scene.Porte ou; boolean oui, mc, passee, prise; final long t0 = net.minecraft.Util.getMillis(); long fin; Porte aPorte; Cadre aCadre; String aBout; Fente(Chez d, String f, int n) { de = d; forme = f; this.n = n; v = Failles.vue(f); aPorte = porte; aCadre = cadre; aBout = bout; }
        /** Notre bout dans l'autre scène ; null tant qu'elle n'est pas là. */ private Scene.Porte bout() { return la == null ? null : la.lieu(la.porte()); } Scene.Porte ici() { return passee ? bout() : ou; } Scene.Porte dela() { return passee ? ou : bout(); } Chez autre() { return passee ? de : la; }
        boolean prete() { return ou != null && oui && (v.t == null || entouree()) && (mc ? loin && rive == null && porte != null && porte.faille() : la != null && la.la() && la.lieu(la.porte()) != null); } }
    private static boolean entouree() { Ver w = ver(); return w != null && w.t.vue(w.la); }
    private static Fente fente; private static String annonce = ""; private static long annonceFin; static void annoncer(String s) { annonce = s; annonceFin = net.minecraft.Util.getMillis() + 2500; }
    static boolean passable() { Fente f = fente; return f != null && f.fin != 0 && f.v.passable() && f.prete(); }
    private static boolean dechire() { return traversee != null && traversee.porte().equals(FAILLE); }
    static void fendre(Adresse a) {
        if (dedans == null || mc().player == null || cadre == null) return; if (traversee != null) { annoncer(dechire() ? "Un instant" : "Un couloir se finit, il ne se déchire pas"); return; } if (fente != null) { fente.v.tenue = false; fente.v.fermer(Failles.t()); coudre(fente); fente = null; }
        String f = dedans.page != null ? Contour.faille(new java.util.Random().nextLong() >>> 12) : Failles.nouvelle(a); int n = dedans.v.fendre(cadre.lacet(mc().player.getYRot()), f); if (n < 0) { annoncer("Rien ne se déchire ici"); return; } attendue = f; numero = n; attente = net.minecraft.Util.getMillis(); accord = null; dedans.v.place = null; PacketDistributor.sendToServer(new Reseau.Fendre("ouvrir", a, f));
    }
    /** Demandée, pas encore vue : l'univers dit où, notre serveur dit si. */ private static String attendue; private static int numero; private static long attente; private static Reseau.Fendue accord;
    static void reponse(Reseau.Fendue f) { if (dedans == null) return; if (!f.oui()) { if (dechire() && !loin && rive == null) { traversee = null; parOu = null; } attendue = null; if (fente != null) recoudre(); } else accord = f; }
    static boolean devantSoi() { if (attendue != null) return true; if (fente == null || mc().player == null) return false; Scene.Porte i = fente.ici(); if (i == null) return false; if (!fente.prise) return true; double l = cadre.lacet(mc().player.getYRot()), x = i.p()[0] - oeil.x, z = i.p()[2] - oeil.z, d = java.lang.Math.hypot(x, z); return d < .3 || (-java.lang.Math.sin(l) * x + java.lang.Math.cos(l) * z) / d > .4; }
    /** false : il n'y en a pas. */
    static boolean recoudre() { if (attendue != null) { attendue = null; Failles.dire("fermer"); return true; } if (fente == null || fente.v.fermee()) return false; fente.v.fermer(Failles.t()); coudre(fente); Failles.dire("fermer"); return true; }
    private static void coudre(Fente f) { if (f.de.v != null) f.de.v.recoudre(); }
    private static void tenir(long t) {
        if (dedans == null) return; if (attendue != null) { Visite v = dedans.v; if (v.place != null && v.place.n() == numero) { Visite.Place p = v.place; v.place = null; if (p.non() != null) { annoncer(p.non()); attendue = null; Failles.dire("fermer"); return; } fente = new Fente(dedans, attendue, numero); fente.v.tenue = true; fente.ou = p.ou(); dedans.faille = p.ou(); dedans.forme = attendue; attendue = null; } else if (t - attente > 5000) { attendue = null; annoncer("Rien ne se déchire ici"); Failles.dire("fermer"); } }
        Fente f = fente; if (f == null) return; f.v.tenue = true; f.de.vu = t; if (f.la != null) f.la.vu = t;
        if (accord != null) { f.oui = true; if (accord.entree().isEmpty()) f.mc = true; else { Chez c = CHEZ.get(accord.entree()); if (c == null) { if (CHEZ.size() >= 4) for (Chez x : List.copyOf(CHEZ.values())) if (x != dedans && CHEZ.size() >= 4) { x.fermer(); CHEZ.remove(x.entree); } CHEZ.put(accord.entree(), c = new Chez(accord.entree())); joindre(c); } c.vu = t; f.la = c; } accord = null; }
        double s = Failles.t(); if (f.v.fermee()) { if (f.v.finie(s)) { if (f.de.forme.equals(f.forme)) { f.de.faille = null; f.de.forme = ""; } f.v.tenue = false; fente = null; } return; }
        if (f.passee ? f.de.v == null : f.la != null && f.la.non != null) { annoncer("L'autre côté ne répond plus"); recoudre(); return; }
        if (f.v.t != null && f.fin == 0 && (Shaders.paquet() || f.la != null && f.la.v != null && f.la.v.scene != null && f.la.v.scene.page != null)) f.v.plate();
        if (f.fin == 0) { if (f.prete()) { f.v.ouvrir(s); f.fin = t + 30_000; JOURNAL.info("Faille : prête en {} ms", t - f.t0); } else if (t - f.t0 > (f.la != null && f.la.v != null && f.la.v.scene != null && f.la.v.scene.page != null ? 45_000 : 20_000)) { annoncer("L'autre côté ne répond pas"); recoudre(); } } else if (t > f.fin) recoudre();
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
        if (f.mc || f.fin == 0 || !f.v.passable() || !f.prete()) return false; if (f.v.t != null) return plonger(j, a, f); Scene.Porte ici = f.ici(), dela = f.dela(); Vector3d o = new Vector3d(ici.p()[0], ici.p()[1], ici.p()[2]); Peintre.Porte q0 = Failles.lieu(o, ici.yaw(), f.v.c, 1); Vector3d haut = new Vector3d(0, 1, 0);
        // l'œil, ou la taille s'il tombe d'une marche en passant
        if (!Cadre.passe(q0, f.v.c.moitie, f.v.c.haut, a, oeil) && !Cadre.passe(q0, f.v.c.moitie, f.v.c.haut, new Vector3d(a).add(haut), new Vector3d(oeil).add(haut))) return false;
        Cadre q = Cadre.entre(ici, dela, f.v.c, 1); Chez de = dedans, la = f.autre(); Visite v = de.v; Vector3d p = v.pieds(), x = q.versLa(new Vec3(p.x, p.y, p.z)), e = Cadre.tourner(v.corps.v[0], java.lang.Math.max(-3, v.corps.v[1]), v.corps.v[2], -q.tour); boolean fl = flotte(de) || flotte(la); if (fl) { x.y = oeil.y - o.y + q.la.y - la.v.scene.voyageur.oeil(); e.y = v.corps.v[1]; } if (!flotte(la)) x.y = java.lang.Math.max(x.y, q.la.y + .001); if (fl) hauteurOeil = (float) la.v.scene.voyageur.oeil();
        double l = cadre.lacet(j.getYRot()) - q.tour; la.v.entrer(f.passee ? FAILLE : la.porte(), new double[]{x.x, x.y, x.z}, new double[]{e.x, e.y, e.z}, (float) l); v.sortir(); de.oreille.taire(); dedans = la; oeil = q.versLa(new Vec3(oeil.x, oeil.y, oeil.z)); avantLa = null; image0 = 0; la.lieu = la.v.changements;
        if (f.passee) { Porte r = f.aPorte != null && f.aPorte.isRemoved() ? null : f.aPorte; porte = r; tourner(j, l, f.aCadre); cadre = f.aCadre; bout = f.aBout; } else { f.aPorte = porte; f.aCadre = cadre; f.aBout = bout; Vector3d z = q.la; Cadre n = new Cadre(cadre.versIci(o), cadre.tour + q.tour, z, q.porte, q.moitie, q.haut); porte = null; cadre = n; bout = ""; }
        f.passee = !f.passee; f.prise = true; oeilIci = cadre.versIci(oeil); Failles.dire("passe"); JOURNAL.info("Faille : de {} à {}", de.v.scene.nom, la.v.scene.nom); mc().getWindow().setTitle(la.v.scene.nom); return true;
    }
    /** Pareil par un trou de ver : on y entre de partout, et on ressort tourné d'autant. */
    private static boolean plonger(LocalPlayer j, Vector3d a, Fente f) {
        Ver w = ver(); if (w == null || w.ici == null || w.la == null) return false; Vector3d n = nexus.scene.Trou.entre(w.ici.milieu(), w.t.rayon, a, oeil); if (n == null) return false; var g = nexus.scene.Trou.passage(w.ici.milieu(), w.ici.lacet(), w.la.milieu(), w.la.lacet(), n, w.t.rayon);
        Chez de = dedans, la = f.autre(); Visite v = de.v; Vector3d p = v.pieds(), o = new Vector3d(oeil), y = g.point(oeil); double pied = w.la.sol() + java.lang.Math.max(.001, p.y - w.ici.sol()), haut = oeil.y - p.y; boolean fl = flotte(de) || flotte(la); if (fl) { double yeux = la.v.scene.voyageur.oeil(); pied = flotte(la) ? y.y - yeux : java.lang.Math.max(w.la.sol() + .001, y.y - yeux); haut = yeux; hauteurOeil = (float) yeux; } y.y = pied + haut; float[] r = g.regard(java.lang.Math.toDegrees(cadre.lacet(j.getYRot())), j.getXRot()); Vector3d e = g.sens(v.corps.v[0], fl ? v.corps.v[1] : 0, v.corps.v[2]); if (fl) { v.corps.v[1] = e.y; }
        la.v.entrer(f.passee ? FAILLE : la.porte(), new double[]{y.x, pied, y.z}, new double[]{e.x, java.lang.Math.max(-3, v.corps.v[1]), e.z}, (float) java.lang.Math.toRadians(r[0])); v.sortir(); de.oreille.taire(); dedans = la; oeil = y; avantLa = null; image0 = 0; la.lieu = la.v.changements; Trous.pencher(j, r[1]);
        if (f.passee) { porte = f.aPorte != null && f.aPorte.isRemoved() ? null : f.aPorte; tourner(j, java.lang.Math.toRadians(r[0]), f.aCadre); cadre = f.aCadre; bout = f.aBout; } else { f.aPorte = porte; f.aCadre = cadre; f.aBout = bout; cadre = apres(cadre, cadre.versIci(o), y, j.getYRot(), r[0]); porte = null; bout = ""; }
        f.passee = !f.passee; f.prise = true; oeilIci = cadre.versIci(oeil); Failles.dire("passe"); JOURNAL.info("Trou de ver : de {} à {}", de.v.scene.nom, la.v.scene.nom); mc().getWindow().setTitle(la.v.scene.nom); return true;
    }
    /** L'autre scène dans la faille, puis tout ce qui l'entoure ; et celles des autres visiteurs, dont on ne voit que le bord. */
    private static void dechirures(Matrix4f vue, Visite v) {
        Matrix4f loin = lointain(projMc); double s = Failles.t(); Fente f = fente; for (var e : v.failles.entrySet()) { Peintre.Porte q = v.lieuxFailles.get(e.getKey()); if (q != null) { double t = v.maintenant(); e.getValue().dessiner(new Matrix4f(vue), new Matrix4f(loin), oeil, new Peintre.Porte(q.p(), q.droite(), q.normale(), e.getValue().c.a(e.getValue().ouverte(t), null), e.getValue().c.triangles), t, true); } } v.failles.entrySet().removeIf(e -> { if (!e.getValue().finie(v.maintenant())) return false; v.lieuxFailles.remove(e.getKey()); return true; });
        for (var e : v.bouches.entrySet()) { var b = e.getValue(); b.b().dessiner(new nexus.scene.Bouche.Vue(new Matrix4f(vue), new Matrix4f(loin), new Vector3f((float) (b.milieu().x - oeil.x), (float) (b.milieu().y - oeil.y), (float) (b.milieu().z - oeil.z)), b.rayon(), null, null, new Matrix3f(), true), v.maintenant(), 0); } v.bouches.values().removeIf(b -> b.b().finie(v.maintenant()));
        Ver x0 = ver(); if (x0 != null) { if (x0.ici == null) return; x0.t.dessiner(new Matrix4f(vue), new Matrix4f(loin), oeil, x0.ici, x0.la, s); if (faire != null && faire.scene() != null) x0.t.scene(faire, face); return; }
        if (f != null) { Scene.Porte i = f.ici(); float k = f.v.k(); Vector3d o = new Vector3d(i.p()[0], i.p()[1], i.p()[2]); if (!f.mc && k >= .02f && f.autre() != null && f.autre().la() && f.dela() != null) { Cadre q = Cadre.entre(i, f.dela(), f.v.c, k); Visite w = f.autre().v; double t = w.heure(); w.peintre.dansLaPorte(new Peintre.Image(q.vue(vue), loin, q.versLa(new Vec3(oeil.x, oeil.y, oeil.z)), t, w.horloges, w.mobiles(t, q.porte), w.futur(), w.dresses(t), 0), q.porte, 0, loin); mc().getMainRenderTarget().bindWrite(true); } f.v.d.dessiner(new Matrix4f(vue), new Matrix4f(loin), oeil, Failles.lieu(o, i.yaw(), f.v.c, k), s, true); }
        else if (porte != null && porte.faille()) { Failles.Vue x = Failles.vue(porte); if (x != null) x.d.dessiner(new Matrix4f(vue), new Matrix4f(loin), oeil, cadre.porte, s, true); }
    }
    /** L'autre scène s'entend par la faille. */
    private static boolean entendre(Chez c, Matrix4f m, float son) { Fente f = fente; if (f == null || f.mc || f.fin == 0 || f.v.fermee() || c != f.autre() || !f.prete()) return false; Cadre q = Cadre.entre(f.ici(), f.dela(), f.v.c, 1); c.oreille.trou = new nexus.scene.Ouie.Trou(new Vector3d(q.la).add(0, 1.2, 0), new Vector3d(q.porte.droite()), new Vector3d(0, 1, 0), q.moitie, 1.15); c.oreille.tour(c.v, q.vue(cadre.vue(m)), q.versLa(new Vec3(oeil.x, oeil.y, oeil.z)), son); return true; }

    // --- ce que dit le serveur ----------------------------------------------------------------------------------------------------
    public static void viser(String e) { if (!e.startsWith("scene:") || e.indexOf('|') < 0) return; Chez c = CHEZ.get(e); if (c == null) { c = new Chez(e); if (CHEZ.size() >= 4 && !place(c)) return; CHEZ.put(e, c); joindre(c); } c.vu = net.minecraft.Util.getMillis(); }
    public static void absents(List<UUID> l) { absents = Set.copyOf(l); }
    /** Le serveur ne nous a pas laissé passer. */ public static void refuse() { if (dedans != null) revenir(false, "refusé"); }
    /** « scene:lien:CLÉ/PASSE|porte » : l'adresse sans ce qui suit, et le laissez-passer d'un univers sur invitation. */
    static String sansPasse(String e) { e = e.substring(0, e.indexOf('|')); int k = e.indexOf('/'); return k < 0 ? e : e.substring(0, k); }
    static String passe(String e) { e = e.substring(0, e.indexOf('|')); int k = e.indexOf('/'); return k < 0 ? "" : e.substring(k + 1); }
    private static void joindre(Chez c) {
        String a = sansPasse(c.entree).substring(6); boolean ici = chezNous(); c.non = null; c.mot = null; c.adresse = null;
        Thread.ofVirtual().start(() -> { try { c.adresse = a.startsWith("lien:") ? "127.0.0.1:" + Maison.port(a.substring(5)) : resoudre(a, ici); } catch (IOException | RuntimeException e) { c.non = "injoignable"; JOURNAL.info("Univers {} : {}", a, e.toString()); } });
    }
    /** Un serveur d'internet ne nous fait pas frapper aux portes de notre propre réseau. */
    static String resoudre(String a, boolean ici) throws IOException {
        int k = a.lastIndexOf(':'); int port = Integer.parseInt(a.substring(k + 1)); InetAddress i = InetAddress.getByName(a.substring(0, k)); if (port < 1 || port > 65535) throw new IOException("port"); if (!ici && prive(i)) throw new IOException("adresse d'un réseau privé, refusée"); String h = i.getHostAddress(); int z = h.indexOf('%'); if (z > 0) h = h.substring(0, z); return (i instanceof Inet6Address ? "[" + h + "]" : h) + ":" + port;
    }
    static boolean prive(InetAddress i) { byte[] b = i.getAddress(); int x = b[0] & 255, y = b[1] & 255; return i.isLoopbackAddress() || i.isAnyLocalAddress() || i.isLinkLocalAddress() || i.isSiteLocalAddress() || i.isMulticastAddress() || b.length == 4 && (x == 0 || x == 100 && y >= 64 && y < 128 || x >= 224) || b.length == 16 && ((x & 0xFE) == 0xFC || x == 0 && y == 0 || x == 0x20 && y == 2 || x == 0 && y == 0x64); }
    /** Le serveur où l'on joue est lui-même chez nous : il peut nous envoyer à côté de lui. Par une liaison, 127.0.0.1 est quelqu'un d'autre. */
    static boolean chezNous() { Minecraft mc = mc(); if (mc.getSingleplayerServer() != null) return true; return mc.getConnection() != null && mc.getConnection().getConnection().getRemoteAddress() instanceof InetSocketAddress s && s.getAddress() != null && prive(s.getAddress()) && !Maison.parLien(s.getPort()); }
    /** Ce qui nous désigne chez cet univers-là, pour y retrouver notre partie : un nom tiré d'un secret gardé ici, différent partout, donc rien qui nous suive d'un univers à l'autre. */
    private static String chezEux(String entree) {
        try { Path f = Path.of("nexus", "voyageur.cle"); byte[] k; synchronized (Ailleurs.class) { if (secret == null) { if (java.nio.file.Files.isRegularFile(f)) secret = java.nio.file.Files.readAllBytes(f); if (secret == null || secret.length != 32) { secret = new byte[32]; new java.security.SecureRandom().nextBytes(secret); java.nio.file.Files.createDirectories(f.getParent()); java.nio.file.Files.write(f, secret); } } k = secret; }
            var m = javax.crypto.Mac.getInstance("HmacSHA256"); m.init(new javax.crypto.spec.SecretKeySpec(k, "HmacSHA256")); return HexFormat.of().formatHex(m.doFinal(sansPasse(entree).getBytes(java.nio.charset.StandardCharsets.UTF_8))); } catch (IOException | java.security.GeneralSecurityException e) { JOURNAL.warn("Pas de nom de voyageur : {}", e.toString()); return ""; }
    }
    private static byte[] secret;
    static JsonObject capacites() { JsonObject o = new JsonObject(); o.addProperty("trois_d", true); o.addProperty("memoire_mo", java.lang.Runtime.getRuntime().maxMemory() >> 20); o.addProperty("triangles", 2_000_000); o.addProperty("debit_kbps", 20_000); o.add("pages", Pages.connues()); return o; }

    // --- à chaque image, avant tout le reste ----------------------------------------------------------------------------------------
    public static void image(DeltaTracker d) {
        if (imbrique()) return; Failles.image(); if (CHEZ.isEmpty()) return; Minecraft mc = mc(); long t = net.minecraft.Util.getMillis();
        for (Chez c : List.copyOf(CHEZ.values())) {
            if (c.v == null && c.adresse != null && c.non == null) { c.v = new Visite(c.adresse, CACHE, capacites(), new Peintre(), chezEux(c.entree), c.porte(), passe(c.entree)); c.lieu = 0; String q = System.getProperty("nexus.scene.qualite"); if (q != null) { c.v.peintre.qualite = Peintre.Qualite.valueOf(q); c.v.peintre.fixe = true; } mc.getMainRenderTarget().enableStencil(); }
            if (c.v != null) { c.v.tour(); if (c == parOu) porter(); if (c.v.souci() != null) { JOURNAL.info("Univers {} : {}", c.entree, c.v.souci()); if (dedans == c) revenir(false, "coupé"); if (c.v.scene == null) c.mot = c.v.souci(); c.fermer(); c.non = "parti"; } }
            if (c.v != null) feuilleter(c, d);
            if (c.non != null && c.relance == 0) c.relance = t + (c.mot == null ? 5000 : 60_000); if (c.relance != 0 && t > c.relance && c != dedans) { c.relance = 0; joindre(c); }
            if (c != dedans && t - c.vu > 15_000 && (c != parOu || traversee == null)) { c.fermer(); CHEZ.remove(c.entree); }
        }
        LocalPlayer j = mc.player; if (j == null || mc.level == null) return; if (dedans != null && (!j.isAlive() || traversee == null && j.level() != porteMonde)) { revenir(true, "corps parti"); return; }
        float k = d.getGameTimeDeltaPartialTick(true);
        if (dedans == null) {
            Vec3 o = j.getEyePosition(k); for (Porte p : portes) {
                Chez c = CHEZ.get(p.scene()); p.montre = !p.isRemoved() && Vues.scene(p) && (p.ouverte() || p.faille() && p.etat() == 2) && c != null && c.la() && Cadre.de(p, c, c.par(p)) != null; if (p.level() != j.level()) continue; Vec3 a = AVANT.put(p, o); if (!p.montre || a == null || j.isPassenger() || j.isSpectator() || mc.getCameraEntity() != j) continue;
                if (p.ver() && Failles.vue(p).t != null) { if (p.ouverte() && Failles.vue(p).passable() && plonger(c, p, j, k, a, o)) break; continue; } Cadre q = Cadre.de(p, c, c.par(p)); if (p.ouverte() && (!p.faille() || Failles.ouverture(p) > .5f) && q.traverse(q.versLa(a), q.versLa(o))) { entrer(c, p, q, j, k, o.subtract(a)); break; }
            }
        }
        if (dedans != null) { /* d'une scène, on revoit Minecraft par sa porte ; les autres portes à scène y sont des tourbillons */ for (Porte p : portes) if (p != porte) p.montre = false; suivre(j, t); tenir(t); if (dedans != null) avancer(mc, j, t); }
    }
    private static net.minecraft.world.level.Level porteMonde; private static Matrix4f projPorte;
    /** Un site entier pèse lourd : on n'en garde que là où l'on est, et un de plus, celui qu'on va voir. Dehors, la porte la plus proche ; il faut s'approcher nettement d'une autre pour changer. */
    private static boolean aTour(Chez c) { if (dedans != null) return c == dedans || fente != null && !fente.mc && c == fente.autre(); double a = loin(c); for (Chez x : CHEZ.values()) if (x != c && x.v != null && x.v.scene != null && x.v.scene.page != null) { double b = loin(x); if (b < a || b == a && x.entree.compareTo(c.entree) < 0) return false; } return true; }
    /** Quatre univers à la fois : une porte nettement plus proche prend la place de la plus lointaine. */
    private static boolean place(Chez c) { if (dedans != null) return false; Chez x = null; double d = loin(c) + 2; for (Chez y : CHEZ.values()) if (y != parOu && loin(y) > d) { d = loin(y); x = y; } if (x == null) return false; x.fermer(); CHEZ.remove(x.entree); return true; }
    private static double loin(Chez c) { LocalPlayer j = mc().player; double d = 1e9; boolean une = false; if (j == null) return d; for (Porte x : portes) if (x.scene().equals(c.entree) && !x.isRemoved() && x.level() == j.level()) { une = true; /* une faille, c'est qu'on vient de la demander */ d = java.lang.Math.min(d, x.distanceTo(j) - (x.faille() && x.etat() != 2 ? 8 : 0)); } return (une ? d : 0) - (c.page != null ? 1 : 0); }
    /** Le site qui fait le décor d'une scène (docs/PAGES.md) : l'ouvrir, lui dire où est l'œil par la porte la plus proche, et rester au même étage que l'univers. */
    private static void feuilleter(Chez c, DeltaTracker d) {
        Scene.Page g = c.v.scene == null ? null : c.v.scene.page; if (g == null) return; if (!aTour(c)) { if (c.page != null) { c.page.fermer(); c.page = null; c.v.peintre.fenetre = null; } c.dernier = -1; return; } if (c.page == null) { c.page = new Pages(g.id()); c.v.peintre.fenetre = c.page; }
        if (c.page.non() != null) { String m = c.page.non(); if (dedans == c) revenir(false, "page perdue"); c.fermer(); c.non = "page"; c.mot = m; return; }
        if (c.v.prete()) { int e = c.page.accorder(g.etage(), dedans == c); if (e >= 0) c.v.agir("etage:" + e); }
        if (dedans == c) { if (c.page.posee != c.dernier && !c.page.zoome) { boolean un = c.dernier < 0; c.dernier = c.page.posee; annoncer(c.page.titre(c.dernier) + (un ? c.page.aide() : "")); } return; } c.dernier = -1; if (dedans != null) { lorgner(c, g); return; }
        LocalPlayer j = mc().player; Camera k = mc().gameRenderer.getMainCamera(); if (j == null || dedans != null || !c.v.prete()) return; Porte p = null; for (Porte x : portes) if (x.level() == j.level() && !x.isRemoved() && x.scene().equals(c.entree) && (p == null || x.distanceToSqr(j) < p.distanceToSqr(j))) p = x; Cadre q = p == null ? null : Cadre.de(p, c, c.par(p)); if (q == null) { c.page.regarder(new Vector3d(c.v.scene.depart[0], c.v.scene.depart[1] + 1.6, c.v.scene.depart[2]), new Matrix4f(), new Matrix4f().perspective(1.2f, 1.78f, .1f, 100), null, g.etage(), g.echelle()); return; }
        Matrix4f m = projPorte != null ? projPorte : new Matrix4f().perspective(1.2f, mc().getWindow().getWidth() / (float) java.lang.Math.max(1, mc().getWindow().getHeight()), .05f, 100); c.page.regarder(q.versLa(j.getEyePosition(d.getGameTimeDeltaPartialTick(true))), q.vue(new Matrix4f().rotation(k.rotation().conjugate(new Quaternionf()))), m, q.porte, g.etage(), g.echelle());
    }
    /** D'une scène, par la faille ouverte devant nous, une page : lui dire d'où on la regarde. Avant qu'elle s'ouvre aussi, pour qu'elle se prépare. */
    private static void lorgner(Chez c, Scene.Page g) {
        Fente f = fente; if (f == null || f.mc || c != f.autre() || !c.v.prete() || c.page == null) return; Scene.Porte i = f.ici(), la = f.dela(); if (i == null || la == null || cadre == null) return; Cadre q = Cadre.entre(i, la, f.v.c, 1);
        c.page.regarder(q.versLa(new Vec3(oeil.x, oeil.y, oeil.z)), q.vue(cadre.vue(vueMc)), projMc, q.porte, g.etage(), g.echelle());
    }
    private static void entrer(Chez c, Porte p, Cadre q, LocalPlayer j, float k, Vec3 pas) {
        Minecraft mc = mc(); Vec3 pieds = j.getPosition(k); traversee = null; rive = null; parOu = null; loin = false; noir = 0; bout = c.par(p); dedans = c; fente = null; porte = p; porteMonde = j.level(); cadre = q; Vec3 dir = new Vec3(pas.x, 0, pas.z).normalize(); retour = pieds.subtract(dir.scale(1)); Vector3d x = q.versLa(pieds); Vec3 e = j.getDeltaMovement(); Vector3d v = Cadre.tourner(e.x * 20, java.lang.Math.max(e.y * 20, -3), e.z * 20, -q.tour); if (flotte(c)) { x.y += j.getEyePosition(k).y - pieds.y - c.v.scene.voyageur.oeil(); v.y = e.y * 20; } else x.y = java.lang.Math.max(x.y, q.la.y + .001); tete = null;
        c.v.entrer(bout, new double[]{x.x, x.y, x.z}, new double[]{v.x, v.y, v.z}, q.lacet(j.getViewYRot(k))); hauteurOeil = flotte(c) ? (float) c.v.scene.voyageur.oeil() : (float) (j.getEyePosition(k).y - pieds.y); avantLa = null; image0 = 0;
        camera = mc.options.getCameraType(); mc.options.setCameraType(CameraType.FIRST_PERSON); KeyMapping.releaseAll(); j.setSprinting(false); j.setDeltaMovement(Vec3.ZERO); mc.gameMode.stopDestroyBlock(); if (mc.screen != null) mc.setScreen(null); mc.getWindow().setTitle(c.v.scene.nom); PacketDistributor.sendToServer(new Reseau.Seuils(p.getId(), true));
    }
    private static boolean plonger(Chez c, Porte p, LocalPlayer j, float k, Vec3 a, Vec3 o) {
        Trous t = Failles.vue(p).t; Trous.Cote ici = Trous.ici(p), la = cote(p); if (la == null || !t.vue(la)) return false; Vector3d n = nexus.scene.Trou.entre(ici.milieu(), t.rayon, new Vector3d(a.x, a.y, a.z), new Vector3d(o.x, o.y, o.z)); if (n == null) return false; var g = nexus.scene.Trou.passage(ici.milieu(), ici.lacet(), la.milieu(), la.lacet(), n, t.rayon);
        Vec3 pieds = j.getPosition(k); Vector3d y = g.point(new Vector3d(o.x, o.y, o.z)); y.y = flotte(c) ? y.y - (o.y - pieds.y) : la.sol() + java.lang.Math.max(0, pieds.y - p.getY()); float yaw = j.getViewYRot(k); float[] r = g.regard(yaw, j.getXRot()); Cadre q = Cadre.de(p, c, c.par(p)); if (q == null) return false; entrer(c, p, apres(q, new Vec3(o.x, pieds.y, o.z), y, yaw, r[0]), j, k, o.subtract(a)); Trous.pencher(j, r[1]); JOURNAL.info("Trou de ver : entré dans {}", c.v.scene.nom); return true;
    }
    /** Un pas là-bas, puis où est l'œil ; repasser la porte ramène dans Minecraft, au même endroit et du même élan. */
    private static void avancer(Minecraft mc, LocalPlayer j, long t) {
        Visite v = dedans.v; net.minecraft.client.Options o = mc.options; if (jouee() && mc.screen != null) dedans.page.jouer(false); boolean libre = mc.screen == null && mc.isWindowActive() && !jouee(); if (jouee()) dedans.page.souris(); float av = !libre ? 0 : (tenue(o.keyUp) ? 1 : 0) - (tenue(o.keyDown) ? 1 : 0), co = !libre ? 0 : (tenue(o.keyLeft) ? 1 : 0) - (tenue(o.keyRight) ? 1 : 0);
        if (flotte(dedans)) flotter(v, j, libre, av, co, t); else { tete = null; }
        if (flotte(dedans)) ; else if (v.scene.vise) { int b = !libre ? 0 : (tenue(o.keyAttack) ? nexus.scene.Pas.AGIR : 0) | (tenue(o.keyJump) || tenue(o.keyUse) ? nexus.scene.Pas.SAUT : 0) | (tenue(o.keySprint) || tenue(o.keyShift) ? nexus.scene.Pas.COURSE : 0); v.marcher(av, co, b, cadre.lacet(j.getYRot()), (float) java.lang.Math.toRadians(-j.getXRot())); }
        else if (v.scene.jeu) { int b = !libre ? 0 : (tenue(o.keyAttack) ? nexus.scene.Pas.AGIR : 0) | (tenue(o.keyUse) || tenue(o.keyInventory) || tenue(o.keyJump) ? nexus.scene.Pas.SERVIR : 0) | (tenue(o.keySprint) || tenue(o.keyShift) ? nexus.scene.Pas.COURSE : 0); v.marcher(av, co, b, cadre.lacet(j.getYRot())); }
        else if (v.scene.voyageur.vol()) v.marcher(av, co, !libre ? 0 : (tenue(o.keyJump) ? nexus.scene.Pas.SAUT : 0) | (tenue(o.keyShift) ? nexus.scene.Pas.SERVIR : 0) | (tenue(o.keySprint) ? nexus.scene.Pas.COURSE : 0), cadre.lacet(j.getYRot()));
        else v.marcher(av, co, libre && tenue(o.keyJump), libre && (tenue(o.keySprint) || tenue(o.keyShift)), cadre.lacet(j.getYRot()));
        // un autre lieu du même univers : la porte y est ailleurs, on repart de là
        if (!v.prete()) return; if (dedans.lieu != v.changements) { dedans.lieu = v.changements; avantLa = null; image0 = 0; Cadre q = porte == null ? null : Cadre.de(porte, dedans, bout); if (q != null) cadre = q; else porte = null; }
        if (v.regard != null) { float y = (float) java.lang.Math.toDegrees(v.regard + cadre.tour); v.regard = null; if (v.regardT != null) { float x = (float) -java.lang.Math.toDegrees(v.regardT); v.regardT = null; j.setXRot(x); j.xRotO = x; } j.setYRot(y); j.yRotO = j.yHeadRot = j.yHeadRotO = j.yBodyRot = y; avantLa = null; }
        float dt = image0 == 0 ? 0 : Math.min(.1f, (t - image0) / 1000f); image0 = t; hauteurOeil += ((float) v.oeil() - hauteurOeil) * (1 - (float) java.lang.Math.exp(-dt * 8)); Vector3d p = v.pieds(); oeil = new Vector3d(p.x, p.y + hauteurOeil + v.balOeil(), p.z); oeilIci = cadre.versIci(oeil); faire = null;
        if (porte != null && porte.isRemoved()) porte = null; Vector3d a = avantLa; avantLa = new Vector3d(oeil); if (fente != null && a != null && sauter(j, a)) return; Ver x0 = ver(); if (x0 != null) { if (a != null && x0.mc && x0.ici != null && ressortir(j, a, p, x0)) return; faire = x0.ici == null ? null : x0.t.aFaire(x0.ici, x0.la); if (faire != null) { face = x0.t.face(faire, x0.ici, x0.la == null ? x0.ici : x0.la, oeil); if (faire.scene() == null) oeilIci = new Vec3(faire.milieu().x, faire.milieu().y, faire.milieu().z); } return; } if (porte != null && a != null && (!porte.faille() || Failles.ouverture(porte) > .5f && (loin || porte.ouverte())) && cadre.traverse(a, oeil)) {
            Vec3 la = cadre.versIci(debout(p)); Vector3d e = Cadre.tourner(v.corps.v[0] / 20, 0, v.corps.v[2] / 20, cadre.tour); double r = cadre.moitie - .32, c = java.lang.Math.cos(java.lang.Math.toRadians(porte.getYRot())), s = java.lang.Math.sin(java.lang.Math.toRadians(porte.getYRot())), x = (la.x - cadre.ici.x) * c + (la.z - cadre.ici.z) * s, k = r > 0 ? java.lang.Math.max(-r, java.lang.Math.min(r, x)) - x : 0;
            Vec3 b = new Vec3(la.x + c * k, java.lang.Math.max(la.y, cadre.ici.y), la.z + s * k); if (j.level().noCollision(j, j.getBoundingBox().move(b.subtract(j.position())).deflate(.02))) { retour = b; j.setDeltaMovement(e.x, 0, e.z); } if (loin) { if (dechire()) JOURNAL.info("Faille : ressorti dans Minecraft"); revenir(false, "sortie", true); } else revenir(false, "porte repassée");
        }
    }
    /** Par un trou de ver, de la scène à Minecraft. */
    private static boolean ressortir(LocalPlayer j, Vector3d a, Vector3d p, Ver w) {
        Failles.Vue f = Failles.vue(porte); if (f == null || !f.passable() || !loin && !porte.ouverte()) return false; Vector3d n = nexus.scene.Trou.entre(w.ici.milieu(), w.t.rayon, a, oeil); if (n == null) return false; var g = nexus.scene.Trou.passage(w.ici.milieu(), w.ici.lacet(), w.la.milieu(), w.la.lacet(), n, w.t.rayon);
        Visite v = dedans.v; Vector3d y = g.point(oeil); Vec3 b = new Vec3(y.x, flotte(dedans) ? java.lang.Math.max(porte.getY(), y.y - 1.62) : porte.getY() + java.lang.Math.max(0, p.y - w.ici.sol()), y.z); float[] r = g.regard(java.lang.Math.toDegrees(cadre.lacet(j.getYRot())), j.getXRot()); Vector3d e = g.sens(v.corps.v[0] / 20, 0, v.corps.v[2] / 20);
        if (!j.level().noCollision(j, j.getBoundingBox().move(b.subtract(j.position())).deflate(.02))) b = porte.position(); if (j.level().noCollision(j, j.getBoundingBox().move(b.subtract(j.position())).deflate(.02))) { retour = b; j.setDeltaMovement(e.x, 0, e.z); }
        float yaw = j.getYRot() + net.minecraft.util.Mth.wrapDegrees(r[0] - j.getYRot()); j.setYRot(yaw); j.yRotO = j.yHeadRot = j.yHeadRotO = j.yBodyRot = j.yBodyRotO = yaw; Trous.pencher(j, r[1]); JOURNAL.info("Trou de ver : ressorti dans Minecraft"); if (loin) revenir(false, "sortie", true); else revenir(false, "porte repassée"); return true;
    }
    /** perdu : le corps n'est plus là où on l'avait laissé (mort, autre monde) ; on n'y touche pas. */
    private static void revenir(boolean perdu, String cause) { revenir(perdu, cause, false); }
    /** sorti : par l'autre bout d'un couloir. */
    private static void revenir(boolean perdu, String cause, boolean sorti) {
        Minecraft mc = mc(); Chez c = dedans; if (c == null) return; dedans = null; tete = null; JOURNAL.info("Retour de {} : {}", c.entree, cause); if (c.v != null) { if (c.v.voyage) c.v.sortir(sorti && traversee != null && !dechire() ? traversee.porte() : null); c.oreille.taire(); } LocalPlayer j = mc.player;
        boolean la = loin, f = dechire(); loin = false; if (fente != null) { fente.v.tenue = false; if (!sorti) { fente.v.fermer(Failles.t()); coudre(fente); Failles.dire("fermer"); } fente = null; } if (la && !sorti) { noir = net.minecraft.Util.getMillis() + 4000; rive = null; } if (j != null && !perdu && (!la || sorti)) { Vec3 e = j.getDeltaMovement(); j.moveTo(retour.x, retour.y, retour.z, j.getYRot(), j.getXRot()); j.xo = j.xOld = retour.x; j.yo = j.yOld = retour.y; j.zo = j.zOld = retour.z; j.setDeltaMovement(e); j.fallDistance = 0; }
        if (camera != null) mc.options.setCameraType(camera); if (mc.screen instanceof Fenetres) mc.setScreen(null); KeyMapping.releaseAll(); if (mc.screen == null) KeyMapping.setAll(); mc.updateTitle(); AVANT.clear(); if (sorti) { dire("sorti", "", ""); if (f) { traversee = null; parOu = null; } } else { traversee = null; if (mc.getConnection() != null) PacketDistributor.sendToServer(new Reseau.Seuils(porte == null ? 0 : porte.getId(), false)); } porte = null; porteMonde = null;
    }
    private static void quitter() { fente = null; tete = null; traversee = null; rive = null; parOu = null; loin = false; noir = 0; if (dedans != null) { dedans = null; if (camera != null) mc().options.setCameraType(camera); mc().updateTitle(); } CHEZ.values().forEach(Chez::fermer); CHEZ.clear(); portes = List.of(); absents = Set.of(); AVANT.clear(); porte = null; porteMonde = null; Thread.ofVirtual().start(() -> Ligne.ranger(CACHE)); }

    // --- la scène dans le cadre ------------------------------------------------------------------------------------------------------
    /** La même image, avec d'autres distances : la scène va plus loin que la vue de Minecraft. */
    private static Matrix4f lointain(Matrix4f p) { float n = .05f, f = mc().gameRenderer.getDepthFar(), F = 20000, A = -(f + n) / (f - n), B = -2 * f * n / (f - n), A2 = -(F + n) / (F - n), B2 = -2 * F * n / (F - n), a = B2 / B, b = a * A - A2; return new Matrix4f(p).m02(a * p.m02() + b * p.m03()).m12(a * p.m12() + b * p.m13()).m22(a * p.m22() + b * p.m23()).m32(a * p.m32() + b * p.m33()); }
    private static void dessin(RenderLevelStageEvent e) {
        boolean fin = Shaders.paquet(); if (!imbrique() && e.getStage() == RenderLevelStageEvent.Stage.AFTER_SKY) projPorte = new Matrix4f(e.getProjectionMatrix()); if (e.getStage() != (fin ? RenderLevelStageEvent.Stage.AFTER_LEVEL : RenderLevelStageEvent.Stage.AFTER_BLOCK_ENTITIES) || dedans != null || portes.isEmpty()) return; Minecraft mc = mc(); Vec3 o = e.getCamera().getPosition();
        for (Porte p : portes) {
            if (p.ver() && Failles.vue(p).t != null || !p.montre || p.level() != mc.level || p.distanceToSqr(o) > 96 * 96 || !e.getFrustum().isVisible(p.getBoundingBoxForCulling())) continue; Chez c = CHEZ.get(p.scene()); if (c == null || !c.la()) continue; Cadre q = Cadre.de(p, c, c.par(p)); if (q == null || p.faille() && Failles.ouverture(p) < .02f) continue;
            double t = c.v.heure(); Matrix4f vue = q.vue(e.getModelViewMatrix()); Vector3d w = q.versLa(o); c.v.peintre.dansLaPorte(new Peintre.Image(vue, lointain(e.getProjectionMatrix()), w, t, c.v.horloges, c.v.mobiles(t, q.porte), c.v.futur(), c.v.dresses(t), 0), q.porte, fin ? 0 : Pochoir.couche(), e.getProjectionMatrix());
            if (p.grande() && !fin) { float k = e.getPartialTick().getGameTimeDeltaPartialTick(false); var ps = e.getPoseStack(); MultiBufferSource.BufferSource b = mc.renderBuffers().bufferSource(); ps.pushPose(); ps.translate(p.getX() - o.x, p.getY() - o.y + p.milieu(), p.getZ() - o.z); ps.mulPose(com.mojang.math.Axis.YP.rotationDegrees(-p.getYRot())); Passages.rectangle(p, 1, (p.tickCount + k) / 20, ps, b, mc.font, java.lang.Math.sqrt(p.distanceToSqr(o))); ps.popPose(); b.endBatch(); }
        }
    }
    /** Le filet de lumière d'une porte à scène se dessine après elle, sinon il la cacherait. */ static boolean apres(Porte p) { return p.montre && !Shaders.paquet(); }

    // --- la scène partout --------------------------------------------------------------------------------------------------------------
    private static Matrix4f vueMc = new Matrix4f(), projMc = new Matrix4f(); private static boolean ouvert;
    /** Minecraft ne se dessine plus que derrière la porte, et seulement si elle se voit. rendre : son dessin, avec la vue et la projection données. */
    public static void monde(Matrix4f vue, Matrix4f projection, BiConsumer<Matrix4f, Matrix4f> rendre) {
        if (dedans == null || imbrique()) { rendre.accept(vue, projection); return; } Minecraft mc = mc(); vueMc = new Matrix4f(vue); projMc = new Matrix4f(projection); ouvert = false; if (faire != null && faire.monde() != null) { entourer(rendre); return; } if (ver() != null) return; if (porte == null || dedans.page != null && dedans.page.mene()) return; if (porte.faille()) { if (Failles.ouverture(porte) < .02f) return; Cadre n = Cadre.de(porte, dedans, bout); if (n != null) cadre = n; } Vec3 o = oeilIci; AABB b = porte.getBoundingBoxForCulling().move(-o.x, -o.y, -o.z); if (o.distanceToSqr(cadre.ici) > 64 * 64) return;
        FrustumIntersection f = new FrustumIntersection(new Matrix4f(projection).mul(vue)); double d = distance(); if (d > 1 && !f.testAab((float) b.minX, (float) b.minY, (float) b.minZ, (float) b.maxX, (float) b.maxY, (float) b.maxZ)) return; ouvert = true;
        Matrix4f p = d < .06 ? projection : coupee(projection, vue, d); boolean s = mc.smartCull; mc.smartCull = false; mc.gameRenderer.resetProjectionMatrix(p); try { rendre.accept(vue, p); } finally { mc.smartCull = s; mc.gameRenderer.resetProjectionMatrix(projection); }
    }
    /** Une face de ce qui entoure la bouche, côté Minecraft ; l'image entière sera recouverte par la scène. */
    private static void entourer(BiConsumer<Matrix4f, Matrix4f> rendre) {
        Ver w = ver(); if (w == null) return; Minecraft mc = mc(); Matrix4f v = nexus.scene.Autour.vue(face), p = Trous.projection(); boolean s = mc.smartCull; mc.smartCull = false; mc.levelRenderer.prepareCullFrustum(oeilIci, v, p); mc.gameRenderer.resetProjectionMatrix(p); try { rendre.accept(v, p); } finally { mc.smartCull = s; mc.gameRenderer.resetProjectionMatrix(projMc); } w.t.prendre(faire, face, mc.getMainRenderTarget()); mc.getMainRenderTarget().bindWrite(true);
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
        if (dedans.page != null && v.prete()) dedans.page.regarder(oeil, vue, projMc, null, v.scene.page.etage(), v.scene.page.echelle());
        if (!v.prete() || dedans.page != null && dedans.page.mene()) { if (dedans.page != null) v.peintre.page(new Peintre.Image(vue, lointain(projMc), oeil, t, v.horloges, List.of())); var f = mc().getMainRenderTarget(); v.devant(f.width, f.height); return; }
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
            if (entendre(c, m, son)) continue; Cadre q = p == null || dedans != null || p.faille() && !p.ouverte() ? null : Cadre.de(p, c, c.par(p)); if (q == null) { c.oreille.taire(); continue; } var t = q.porte; double h = p.grande() ? p.hauteur() / 2. : 1.172; c.oreille.trou = new nexus.scene.Ouie.Trou(new Vector3d(q.la).add(0, p.milieu(), 0), new Vector3d(t.droite()), new Vector3d(0, 1, 0), q.moitie, h); c.oreille.tour(c.v, q.vue(m), q.versLa(cam.getPosition()), son); }
    }

    // --- les commandes ------------------------------------------------------------------------------------------------------------------------
    static boolean tenue(KeyMapping k) { InputConstants.Key q = k.getKey(); long w = mc().getWindow().getWindow(); return q.getType() == InputConstants.Type.MOUSE ? GLFW.glfwGetMouseButton(w, q.getValue()) == 1 : q.getType() == InputConstants.Type.KEYSYM && q.getValue() > 0 && InputConstants.isKeyDown(w, q.getValue()); }
    /** Le clavier, avant Minecraft et tous ses mods. true : c'est à nous, eux n'en sauront rien. */
    public static boolean touche(int k, int scan, int action) {
        Minecraft mc = mc(); if (dedans == null || mc.screen != null) return false; if (mc.options.keyFullscreen.matches(k, scan)) return false; if (jouee()) { if (k == GLFW.GLFW_KEY_ESCAPE) { if (action == 1) dedans.page.jouer(false); } else if (action != 2) dedans.page.touche(k, scan, action == 1); return true; } if (action != 1) return true; if (k == GLFW.GLFW_KEY_ESCAPE) mc.setScreen(new Pause()); else if (Failles.TOUCHE.matches(k, scan)) Failles.presser(); else if (dedans.v.scene.jeu) { for (int i = 0; i < 9; i++) if (mc.options.keyHotbarSlots[i].matches(k, scan)) dedans.v.choisir(i + 1); if (mc.options.keyInventory.matches(k, scan) || mc.options.keyUse.matches(k, scan)) dedans.v.impulsions |= nexus.scene.Pas.SERVIR; } else if (k == GLFW.GLFW_KEY_E) agir(); else for (int i = 0; i < dedans.v.scene.marques.length; i++) if (mc.options.keyHotbarSlots[i].matches(k, scan)) dedans.v.temps(dedans.v.scene.marques[i].i()); return true;
    }
    private static Scene.Cible cible() { LocalPlayer j = mc().player; if (dedans == null || j == null) return null; double y = cadre.lacet(j.getYRot()), x = java.lang.Math.toRadians(j.getXRot()), c = java.lang.Math.cos(x); return dedans.v.cible(oeil, new Vector3f((float) (-java.lang.Math.sin(y) * c), (float) -java.lang.Math.sin(x), (float) (java.lang.Math.cos(y) * c))); }
    private static void agir() { Scene.Cible c = cible(); if (c != null) dedans.v.agir(c.id()); else if (dedans.v.scene.marques.length > 0) dedans.v.agir("temps"); /* là où l'on choisit sa date, la borne est partout */ else if (dedans.page != null) dedans.page.jouer(true); }
    /** La page où l'on est a la main (Pages.jouer). */ private static boolean jouee() { return dedans != null && dedans.page != null && dedans.page.joue; }

    // --- ce qu'on lit : une police et des formes à nous --------------------------------------------------------------------------------------------
    private static final Style POLICE = Style.EMPTY.withFont(net.minecraft.resources.ResourceLocation.fromNamespaceAndPath("nexus", "ailleurs"));
    static void mot(GuiGraphics g, String s, int x, int y, int c, boolean milieu) { Component t = Component.literal(s).withStyle(POLICE); g.drawString(mc().font, t, milieu ? x - mc().font.width(t) / 2 : x, y, c, false); }
    static int large(String s) { return mc().font.width(Component.literal(s).withStyle(POLICE)); }
    /** Le temps d'ici, en bas : la date où l'on est, et celles qu'on atteint d'une touche. Il s'efface à demi quand on ne le touche plus. */ private static int datee = -1; private static long bouge;
    private static void ruban(GuiGraphics g) {
        Visite v = dedans.v; Scene s = v.scene; if (s.dates.length < 2 || !v.prete()) return; long t = net.minecraft.Util.getMillis(); int i = v.instant(); if (i != datee) { datee = i; bouge = t; } float a = 1 - .55f * java.lang.Math.min(1, java.lang.Math.max(0, (t - bouge - 4000) / 800f)); int fort = (int) (a * 255) << 24, doux = (int) (a * 110) << 24, w = java.lang.Math.min(280, g.guiWidth() - 60), x = (g.guiWidth() - w) / 2, y = g.guiHeight() - 26;
        String d = s.dates[i]; int l = large(d) + 20; g.fill(g.guiWidth() / 2 - l / 2, y - 21, g.guiWidth() / 2 + l / 2, y - 6, (int) (a * 176) << 24 | 0x101418); mot(g, d, g.guiWidth() / 2, y - 17, fort | 0xE8EEF2, true); g.fill(x, y, x + w, y + 1, doux | 0xFFFFFF);
        for (int k = 0; k < s.marques.length; k++) { int q = x + w * s.marques[k].i() / (s.dates.length - 1); g.fill(q, y - 2, q + 1, y + 3, fort | 0xE8EEF2); if (k == 0 || q - (x + w * s.marques[k - 1].i() / (s.dates.length - 1)) > 6) mot(g, "" + (k + 1), q + 1, y + 6, doux | 0xE8EEF2, true); }
        int q = x + java.lang.Math.round(w * v.ruban()); g.fill(q - 1, y - 4, q + 2, y + 5, fort | 0xF08A3C);
    }
    private static void devant(RenderGuiEvent.Pre e) {
        if (noir != 0) { LocalPlayer j = mc().player; if (net.minecraft.Util.getMillis() > noir || j == null || rive != null && !rive.loin() && arrive(j, rive)) { noir = 0; rive = null; } else { e.getGuiGraphics().fill(0, 0, e.getGuiGraphics().guiWidth(), e.getGuiGraphics().guiHeight(), 0xFF000000); if (dedans == null) { e.setCanceled(true); return; } } }
        if (dedans == null) return; e.setCanceled(true); Minecraft mc = mc(); GuiGraphics g = e.getGuiGraphics(); int x = g.guiWidth() / 2, y = g.guiHeight() / 2; if (mc.screen != null) return; if (net.minecraft.Util.getMillis() < annonceFin) { int w = large(annonce) + 20; g.fill(x - w / 2, y + 40, x + w / 2, y + 56, 0xB0101418); mot(g, annonce, x, y + 44, 0xFFE8EEF2, true); } ruban(g); if (dedans.v.scene.jeu) return; if (dedans.v.menu != null) { mc.setScreen(new Menu()); return; } Scene.Cible c = cible();
        g.fill(x - 1, y - 1, x + 1, y + 1, c == null ? 0x70FFFFFF : 0xFFFFFFFF); if (c == null) return; String s = c.texte(); int w = large(s) + 26; g.fill(x - w / 2, y + 16, x + w / 2, y + 32, 0xB0101418); g.fill(x - w / 2 + 3, y + 19, x - w / 2 + 14, y + 29, 0xFFE8EEF2); mot(g, "E", x - w / 2 + 6, y + 20, 0xFF101418, false); mot(g, s, x - w / 2 + 19, y + 20, 0xFFE8EEF2, false);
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
            if (dedans == null || dedans.v.menu == null) return; boutons.clear(); JsonObject m = dedans.v.menu; try { JsonArray l = m.getAsJsonArray("lignes"); int n = java.lang.Math.min(16, l.size()), h = 36; for (int i = 0; i < n; i++) h += l.get(i).getAsJsonObject().has("bouton") ? 22 : 14; int w = 210, x = width / 2 - w / 2, y = height / 2 - h / 2; g.fill(x, y, x + w, y + h, 0xE0101418); g.fill(x, y, x + w, y + 2, 0xFFF08A3C); mot(g, Scene.texte(m.get("titre").getAsString(), 40), x + 12, y + 11, 0xFFE8EEF2, false); int k = y + 30;
                for (int i = 0; i < n; i++) { JsonObject q = l.get(i).getAsJsonObject(); if (q.has("bouton")) { String b = q.get("bouton").getAsString(), id = m.get("id").getAsString(); bouton(g, mx, my, x + 12, k, w - 24, Scene.texte(q.get("nom").getAsString(), 40), () -> dedans.v.bouton(id, b)); k += 22; } else { mot(g, Scene.texte(q.get("texte").getAsString(), 60), x + 12, k + 2, 0xFFB8C4CC, false); k += 14; } } } catch (RuntimeException e) { dedans.v.menu = null; onClose(); }
        }
        @Override public boolean keyPressed(int k, int s, int m) { if (k == GLFW.GLFW_KEY_E) { onClose(); return true; } return super.keyPressed(k, s, m); }
        @Override public void onClose() { if (dedans != null) dedans.v.menu = null; super.onClose(); }
    }

    // --- plus rien de Minecraft ---------------------------------------------------------------------------------------------------------------------
    static void brancher(IEventBus jeu) {
        Apparitions.brancher(jeu); jeu.addListener(Ailleurs::dessin); jeu.addListener(Ailleurs::ecouter); jeu.addListener(EventPriority.HIGHEST, Ailleurs::devant);
        jeu.addListener((ClientPlayerNetworkEvent.LoggingOut e) -> quitter());
        jeu.addListener(EventPriority.LOWEST, (ViewportEvent.ComputeCameraAngles e) -> { if (tete != null && dedans != null && !imbrique()) { e.setYaw(tete.lacet); e.setPitch(tete.tangage); e.setRoll(tete.roulis); } });
        jeu.addListener((ClientTickEvent.Post e) -> tour());
        jeu.addListener(EventPriority.LOWEST, (MovementInputUpdateEvent e) -> { if (dedans == null) return; var i = e.getInput(); i.forwardImpulse = i.leftImpulse = 0; i.up = i.down = i.left = i.right = i.jumping = i.shiftKeyDown = false; });
        jeu.addListener(EventPriority.HIGHEST, (InputEvent.MouseButton.Pre e) -> { if (dedans == null || mc().screen != null) return; e.setCanceled(true); if (jouee()) { dedans.page.bouton(e.getButton(), e.getAction() == 1); return; } if (e.getAction() != 1) return; if (dedans.v.scene.jeu) dedans.v.impulsions |= mc().options.keyAttack.matchesMouse(e.getButton()) ? nexus.scene.Pas.AGIR : mc().options.keyUse.matchesMouse(e.getButton()) ? nexus.scene.Pas.SERVIR : 0; else if (e.getButton() < 2) agir(); });
        jeu.addListener(EventPriority.HIGHEST, (InputEvent.MouseScrollingEvent e) -> { if (dedans == null || mc().screen != null) return; e.setCanceled(true); if (dedans.page != null) dedans.page.molette(-e.getScrollDeltaY()); else if (dedans.v.scene.jeu && e.getScrollDeltaY() != 0) dedans.v.choisir(e.getScrollDeltaY() < 0 ? 11 : 12); else if (e.getScrollDeltaY() != 0) dedans.v.temps(dedans.v.instant() + (int) (java.lang.Math.signum(e.getScrollDeltaY()) * java.lang.Math.max(1, java.lang.Math.round(java.lang.Math.abs(e.getScrollDeltaY()))))); });
        jeu.addListener(EventPriority.HIGHEST, (RenderPlayerEvent.Pre e) -> { if (absents.contains(e.getEntity().getUUID()) || dedans != null && e.getEntity() == mc().player) e.setCanceled(true); });
        // un écran de Minecraft ne s'ouvre pas là-bas ; ceux qui changent tout (mort, déconnexion) ramènent d'abord
        jeu.addListener(EventPriority.HIGHEST, (ScreenEvent.Opening e) -> { Screen s = e.getNewScreen(); if (dedans == null || s == null || s instanceof Fenetres) return; if (s instanceof PauseScreen) { e.setNewScreen(new Pause()); return; } if (s instanceof DeathScreen || s instanceof DisconnectedScreen || s instanceof ReceivingLevelScreen && traversee == null || s instanceof TitleScreen || s instanceof ConnectScreen || s instanceof GenericMessageScreen || s instanceof ProgressScreen) { revenir(true, "corps parti"); return; } if (s instanceof net.minecraft.client.gui.screens.inventory.AbstractContainerScreen<?> && mc().player != null) mc().player.closeContainer(); e.setCanceled(true); });
    }
    private static void tour() { /* fermer un écran remet le titre de Minecraft */ if (dedans != null && dedans.v != null && dedans.v.scene != null && mc().player != null && mc().player.tickCount % 5 == 0) mc().getWindow().setTitle(dedans.v.scene.nom);
        Minecraft mc = mc(); if (mc.level == null || mc.player == null) return; List<Porte> l = new ArrayList<>(); for (var w : Ouvertures.mondes((net.minecraft.client.multiplayer.ClientLevel) mc.player.level())) for (var e : w.entitiesForRendering()) if (e instanceof Porte p && !p.scene().isEmpty()) l.add(p); for (Porte p : portes) if (!l.contains(p)) p.montre = false; portes = l;
        for (Chez c : CHEZ.values()) { int a = c.v == null ? 0 : (int) (c.v.avancement() * (c.page != null ? c.page.avancement() : 1) * 100); if (c.la()) a = 100; else a = java.lang.Math.min(a, 99); if (c.mot != null && dedans == null && mc().player != null && mc().player.tickCount % 20 == 0) for (Porte p : portes) if (p.level() == mc().player.level() && p.scene().equals(c.entree) && p.distanceToSqr(mc().player) < 36) { mc().gui.setOverlayMessage(Component.literal(c.mot), false); break; } if (c == dedans && a < 100) continue; if (a != c.dit && (a == 100 || a < c.dit || a >= c.dit + 5)) { c.dit = a; PacketDistributor.sendToServer(new Reseau.Avance(c.entree, a)); } }
    }
    private Ailleurs() {}
}
