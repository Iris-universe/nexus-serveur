package nexus.client;

import com.mojang.authlib.GameProfile;
import com.mojang.blaze3d.vertex.PoseStack;
import java.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.*;
import net.minecraft.client.player.*;
import net.minecraft.client.renderer.*;
import net.minecraft.core.*;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.*;
import net.minecraft.world.entity.*;
import net.minecraft.world.level.*;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.lighting.LevelLightEngine;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.phys.*;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.client.event.*;
import net.neoforged.neoforge.client.model.data.ModelData;
import net.neoforged.neoforge.network.PacketDistributor;
import nexus.Apparitions.*;
import nexus.scene.*;
import org.joml.*;
import org.joml.Math;

/**
 * Ce que les autres univers laissent voir ici (docs/APPARITIONS.md) : un monstre de Doom, un joueur d'un autre serveur, un bout d'un autre monde, à l'instant où ils y sont, posés sur le sol d'ici, à sa lumière, derrière ce qui les cache.
 * Tout passe par le même moteur (scene/Couche) : une scène par son Peintre, un dessin de Minecraft par une Copie. Rien ne touche au monde : ces êtres ne sont dans aucune liste, on les traverse, ils ne font rien.
 */
public final class Apparitions {
    private static final org.slf4j.Logger JOURNAL = com.mojang.logging.LogUtils.getLogger(); private static final float ENTREE = 3, SORTIE = 3.5f; private static final int LOIN = 24;
    private static final Map<Integer, Une> UNES = new LinkedHashMap<>(); private static Couche couche; private static boolean rate; private static final java.util.Random HASARD = new java.util.Random();
    /** Pour les mesures et les essais. */ public static float msFil; private static final boolean DIRE = System.getProperty("nexus.apparitions.dire") != null; public static String dit() { StringBuilder b = new StringBuilder(); UNES.values().forEach(u -> b.append(u.getClass().getSimpleName()).append(' ').append(u.la ? "vue" : "cherche").append(" (").append(u.quoi()).append(") ")); return b.toString().trim(); }
    private static Minecraft mc() { return Minecraft.getInstance(); } private static double t() { return Visite.maintenant(); }

    // --- ce que dit le serveur ------------------------------------------------------------------------------------------------------------------
    private static boolean veut() { var r = Ressentis.reglage(); return !rate && r != Ressentis.Reglage.AUCUN && r != Ressentis.Reglage.SON_SEUL && !Ailleurs.dedans() && mc().level != null; }
    private static void dire(int id, boolean vue) { if (mc().getConnection() != null) PacketDistributor.sendToServer(new Finie(id, vue)); }
    public static void scenette(Scenette p) { if (!veut() || !p.entree().startsWith("scene:") || p.entree().indexOf('|') < 0) { dire(p.id(), false); return; } UNES.put(p.id(), new Etrange(p)); }
    public static void morceau(Morceau p) { if (UNES.get(p.id()) instanceof Voisin v) { v.recevoir(p); return; } if (!veut()) { dire(p.id(), false); return; } UNES.put(p.id(), new Voisin(p)); }
    public static void etres(Etres p) { if (UNES.get(p.id()) instanceof Voisin v) v.etres(p.l()); }
    public static void finir(int id) { for (Une u : UNES.values()) if (id == 0 || u.id == id) u.partir(); }
    /** Ceux que l'univers place lui-même (Places) : leur numéro arrive avant eux. */ private static final Map<Integer, Tenue> TENUES = new HashMap<>();
    public static void places(Places p) { Tenue n = TENUES.computeIfAbsent(p.id(), k -> new Tenue()); n.ordres = p.l(); n.son = p.son(); n.but = p.visible(); n.recu = t(); TENUES.values().removeIf(x -> t() - x.recu > 120); }
    private static void vider() { UNES.values().forEach(Une::fermer); UNES.clear(); }

    /** Un être tenu : où on le voit, où on le veut. Il ne change de place que hors du regard, et sous le regard il est figé : la même image, tant qu'on ne cligne pas. */
    static final class Tenu { Vec3 a = Vec3.ZERO; double cap; boolean montre, vu, court; int qui = -1; Object fige; float clair = 1; double neuf; }
    static final class Tenue {
        List<Place> ordres = List.of(); float son, but, visible; double recu; final List<Tenu> l = new ArrayList<>(); private int dits = -1; private double dit;
        /** Là, à l'écran, sans rien devant, et pas mangé par la brume. */
        static boolean visible(Vec3 p, Vec3 oeil, Matrix4f vp) {
            LocalPlayer j = mc().player; if (p.distanceTo(oeil) > Frissons.portee() * 1.02) return false; boolean la = false; for (double h : new double[]{.15, 1, 1.9}) for (double c : new double[]{-.5, 0, .5}) { Vector4f q = vp.transform(new Vector4f((float) (p.x - oeil.x), (float) (p.y + h - oeil.y), (float) (p.z - oeil.z), 1)); if (q.w > .02f && Math.abs(q.x + c * q.w / Math.max(1, p.distanceTo(oeil))) < q.w * 1.06f && Math.abs(q.y) < q.w * 1.06f) { la = true; break; } } if (!la) return false;
            for (double h : new double[]{.3, 1.1, 1.7}) if (j.level().clip(new ClipContext(oeil, p.add(0, h, 0), ClipContext.Block.VISUAL, ClipContext.Fluid.NONE, j)).getType() == HitResult.Type.MISS) return true; return false;
        }
        private static double vers(Vec3 a, Vec3 b) { return java.lang.Math.atan2(-(b.x - a.x), b.z - a.z); }
        /** prets : combien d'êtres d'ailleurs attendent une place. */
        void avancer(int id, Vec3 oeil, Vec3 pieds, Matrix4f vp, double t, double dt, int prets) {
            visible += Math.clamp((float) -dt * .8f, (float) dt * .8f, but - visible); while (l.size() < ordres.size()) l.add(new Tenu()); int bits = 0;
            for (int i = 0; i < l.size(); i++) { Tenu n = l.get(i); Place o = i < ordres.size() && i < prets ? ordres.get(i) : Place.rien(n.a); boolean avant = n.vu; n.vu = n.montre && n.fige != null && i < prets && visible > .02f && visible(n.a, oeil, vp); n.clair += (o.clair() - n.clair) * (float) Math.min(1, dt * 2); n.court = false;
                switch (o.mode()) { case 0 -> { if (!n.vu) { n.montre = false; n.a = o.p(); n.fige = null; } } case 1 -> { if (!n.vu && (!visible(o.p(), oeil, vp) || visible < .02f) && (!n.montre || n.a.distanceToSqr(o.p()) > .01)) { n.a = o.p(); n.montre = true; n.neuf = t; } }
                    default -> { Vec3 b = o.mode() == 3 ? pieds : o.p(); if (!n.montre) { if (o.mode() == 3) n.a = o.p(); else n.a = o.p(); n.montre = true; n.neuf = t; } Vec3 d = b.subtract(n.a); double m = d.horizontalDistance(), v = o.vite() * dt; if (m > (o.mode() == 3 ? .9 : .1)) { double k = Math.min(1, v / m); Vec3 q = n.a.add(d.x * k, 0, d.z * k); double s = sol(mc().level, q.x, n.a.y, q.z); n.a = new Vec3(q.x, Double.isNaN(s) ? n.a.y : n.a.y + (s - n.a.y) * Math.min(1, dt * 10), q.z); n.court = true; n.cap = vers(n.a, b); } else n.cap = vers(n.a, pieds); } }
                if (!n.vu && o.mode() == 1) n.cap = vers(n.a, pieds); if (n.vu) bits |= 1 << i; }
            int d = prets << 8 | bits; if (d != dits && t - dit > .1 || t - dit > 1) { dits = d; dit = t; if (mc().getConnection() != null) PacketDistributor.sendToServer(new Regardes(id, prets, bits)); }
        }
        /** Son image est-elle à reprendre sur le vivant ? */ static boolean libre(Tenu n) { return n.fige == null || !n.vu || n.court; }
        boolean montre() { return visible > .004f && l.stream().anyMatch(n -> n.montre); }
    }

    /** Une apparition : elle cherche, se montre doucement, reste, s'efface doucement. */
    private abstract static class Une {
        final int id; final float force; final boolean doux; final ClientLevel monde = mc().level; final double nee = t(); final int duree; boolean la; double debut, sortie = -1; Vec3 ici = Vec3.ZERO; float tour; /** Non nul : c'est l'univers qui dit où. */ final Tenue tenue;
        Une(int i, float f, int d, boolean x) { id = i; tenue = TENUES.get(i); force = f; duree = d; doux = x; }
        abstract String quoi(); /** À chaque image, avant de dessiner. */ abstract void avancer(Vec3 pieds, double t); abstract void dessiner(Matrix4f vue, Matrix4f projection, Vec3 oeil, float partiel, double t); void fermer() {} void entendre(Matrix4f vue, Vec3 oeil, float son) {} void tic() {}
        void paraitre() { la = true; debut = t(); dire(id, true); JOURNAL.info("Apparition : {}", quoi()); if (DIRE) JOURNAL.info("Apparition en {}", ici); }
        void partir() { if (tenue != null) TENUES.remove(id); if (sortie < 0) sortie = t(); if (!la) debut = sortie = t() - 100; }
        float vue(double t) { if (!la) return 0; double k = Math.min(1, (t - debut) / ENTREE); if (sortie >= 0) k = Math.min(k, 1 - (t - sortie) / SORTIE); k = Math.max(0, k); return (float) (k * k * (3 - 2 * k)); }
        boolean finie(double t) { if (sortie < 0 && la && t - debut > duree / 20.) partir(); if (sortie < 0 && !la && t - nee > 95) partir(); return sortie >= 0 && t - sortie > SORTIE; }
        /** D'une direction à l'autre. */ static Vector3d tourner(double x, double y, double z, double a) { double c = java.lang.Math.cos(a), s = java.lang.Math.sin(a); return new Vector3d(x * c - z * s, y, x * s + z * c); }
    }

    // --- le sol d'ici ------------------------------------------------------------------------------------------------------------------------------
    /** Le sol le plus proche de cette hauteur ; NaN : aucun où se tenir. */
    static double sol(Level l, double x, double y, double z) {
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos(); double r = Double.NaN; int h = Mth.floor(y); boolean libre = l.getBlockState(p.set(Mth.floor(x), h + 4, Mth.floor(z))).getCollisionShape(l, p).isEmpty();
        for (int k = h + 3; k >= h - 7; k--) { p.set(Mth.floor(x), k, Mth.floor(z)); BlockState s = l.getBlockState(p); var f = s.getCollisionShape(l, p); if (f.isEmpty()) { libre = true; continue; } double m = k + f.max(Direction.Axis.Y); if (libre && (Double.isNaN(r) || Math.abs(m - y) < Math.abs(r - y))) r = m; libre = false; } return r;
    }
    /** La lumière de cet endroit, comme le jeu la compte ; jamais tout à fait noire. */
    static float lumiere(ClientLevel l, Vec3 p) { BlockPos b = BlockPos.containing(p.x, p.y + 1, p.z); float c = LightTexture.getBrightness(l.dimensionType(), l.getBrightness(LightLayer.SKY, b)) * l.getSkyDarken(1), t = LightTexture.getBrightness(l.dimensionType(), l.getBrightness(LightLayer.BLOCK, b)); return Mth.clamp(.14f + .86f * Math.max(c, t), .14f, 1); }
    /** Une direction dégagée, à peu près devant : le sol y est à notre hauteur et rien ne cache. NaN : pas ici, pas maintenant. */
    private static double ou(ClientLevel l, LocalPlayer j, double d, double large) {
        double c = java.lang.Math.toRadians(j.getYRot()); Vec3 o = j.getEyePosition(); List<double[]> bons = new ArrayList<>(); for (int k = 0; k < 24; k++) { double e = (k + 1) / 2 * (k % 2 == 0 ? 1 : -1) * .22, a = c + e; if (Math.abs(e) > 1.5 && !bons.isEmpty()) break; double x = j.getX() - java.lang.Math.sin(a) * d, z = j.getZ() + java.lang.Math.cos(a) * d, y = sol(l, x, j.getY(), z); if (Double.isNaN(y) || Math.abs(y - j.getY()) > 3) continue; boolean plat = true; double pire = 0; for (int q = 0; q < 8 && large > 0; q++) { double w = sol(l, x + java.lang.Math.cos(q * .785) * large, y, z + java.lang.Math.sin(q * .785) * large); if (Double.isNaN(w)) plat = false; else pire = Math.max(pire, Math.abs(w - y)); } if (!plat || pire > 1.6) continue;
            if (l.clip(new ClipContext(o, new Vec3(x, y + 1.2, z), ClipContext.Block.VISUAL, ClipContext.Fluid.NONE, j)).getType() != HitResult.Type.MISS) continue; bons.add(new double[]{a, Math.abs(e) + (Math.abs(e) > .7 ? 1 : 0) + pire * .4 + HASARD.nextDouble() * .5}); } return bons.stream().min(Comparator.comparingDouble(b -> b[1])).map(b -> b[0]).orElse(Double.NaN);
    }
    private static float opacite(Une u, double t) { return u.vue(t) * (float) ((u.doux ? .5 : .62 + .24 * u.force) + (reduit() ? 0 : .06 * java.lang.Math.sin(t * .9 + u.id))); }
    private static boolean reduit() { return Ressentis.reglage() == Ressentis.Reglage.REDUITS; }

    // --- une scène : son propre moteur, sans son décor ----------------------------------------------------------------------------------------------
    /** Un univers qui n'est pas un Minecraft. S'il s'y trouve de vrais voyageurs, ce sont eux ; sinon un sosie y va réveiller ce qui y vit ; et là où rien ne vit, on voit ses machines tourner. */
    private static final class Etrange extends Une {
        private final String entree; private final boolean seul; private volatile String adresse, non; private Visite v; private Sosie sosie; private final nexus.scene.Oreille oreille = new nexus.scene.Oreille(); private Vector3d la0; private Vector3d centre; private int qui = -1; private double prete = -1, essai; private float lum = -1; private final Map<Integer, double[]> pas = new HashMap<>(); private String vus = "";
        /** Son sosie marche deux pas et demi devant : ce qui lui saute dessus s'arrête sous nos yeux, pas dedans. */ private Vec3 devant = Vec3.ZERO;
        Etrange(Scenette p) { super(p.id(), p.force(), p.duree(), p.doux()); entree = p.entree(); seul = p.seul(); oreille.clair = .3f; String a = Ailleurs.sansPasse(entree).substring(6); boolean chez = Ailleurs.chezNous(); Thread.ofVirtual().start(() -> { try { adresse = a.startsWith("lien:") ? "127.0.0.1:" + Maison.port(a.substring(5)) : Ailleurs.resoudre(a, chez); } catch (java.io.IOException | RuntimeException e) { non = "injoignable"; } }); }
        private String porte() { return entree.substring(entree.indexOf('|') + 1); } @Override String quoi() { return (v != null && v.scene != null ? v.scene.nom : entree) + " " + porte() + vus; }
        @Override void fermer() { if (v != null) { oreille.close(); if (v.voyage) v.sortir(); v.fermer(); v = null; } }
        private Vector3d versLa(Vec3 p) { return tourner(p.x - ici.x, p.y - ici.y, p.z - ici.z, -tour).add(la0); }
        private Vec3 versIci(double x, double y, double z) { Vector3d r = tourner(x - la0.x, y - la0.y, z - la0.z, tour); return new Vec3(r.x + ici.x, r.y + ici.y, r.z + ici.z); }
        @Override void avancer(Vec3 pieds, double t) {
            if (non != null) { partir(); return; } if (v == null) { if (adresse == null) return; v = new Visite(adresse, Ailleurs.CACHE, Ailleurs.capacites(), new Peintre(), "", porte(), Ailleurs.passe(entree)); v.peintre.qualite = Peintre.Qualite.LEGERE; v.peintre.fixe = true; if (seul) sosie = new Sosie(v, porte()); }
            v.tour(); if (v.souci() != null) { JOURNAL.info("Apparition perdue : {}", v.souci()); non = v.souci(); if (la) partir(); return; } if (!v.prete()) return; if (prete < 0) prete = t; LocalPlayer j = mc().player;
            if (sosie != null) { sosie.tour(la && tenue == null ? versLa(pieds.add(devant)) : null); if (sosie.etat == Sosie.Etat.PERDU) { partir(); return; } if (la && v.immobile && tenue == null) partir(); } /* son sosie tombé, ceux qui l'ont eu sont toujours là : la mise en scène les garde */
            if (la || sortie >= 0 || t - essai < .4) return; essai = t; double h = v.heure();
            if (sosie != null) { if (sosie.etat != Sosie.Etat.TROUVE) return; Vector3d p = sosie.pieds(); Sosie.Vivant m = null; double dm = 1e9; for (Sosie.Vivant x : sosie.vivants(h)) { double d = p.distance(x.x(), x.y(), x.z()); if (x.eveille() && d < dm) { dm = d; m = x; } } if (m == null) return; if (tenue != null) { la0 = p; ici = pieds; tour = 0; paraitre(); return; } double a = ou(monde, j, Mth.clamp(dm + 2.5, 4, 14), 0); if (Double.isNaN(a)) return; tour = (float) (a - java.lang.Math.atan2(-(m.x() - p.x), m.z() - p.z)); devant = new Vec3(-java.lang.Math.sin(a) * 2.5, 0, java.lang.Math.cos(a) * 2.5); ici = pieds.add(devant); la0 = p; paraitre(); return; }
            var g = v.voyageurs(h); if (!g.isEmpty()) { var e = g.entrySet().stream().max(Comparator.comparingInt(x -> x.getKey() == 0 ? 0 : 1)).get(); double d = 6 + HASARD.nextDouble() * 3, a = ou(monde, j, d, 0); if (Double.isNaN(a)) return; qui = e.getKey(); Matrix4f m = e.getValue().m; la0 = new Vector3d(m.m30(), m.m31(), m.m32()); double x = pieds.x - java.lang.Math.sin(a) * d, z = pieds.z + java.lang.Math.cos(a) * d; ici = new Vec3(x, sol(monde, x, pieds.y, z), z); tour = (float) (HASARD.nextDouble() * 6.28); vus = " : quelqu'un"; paraitre(); return; }
            if (t - prete < 4) return; if (v.scene.jeu) { partir(); return; } // personne : dans une partie qui attend, rien ne bouge
            machines: { Scene.Porte q = v.scene.portes.stream().filter(x -> x.id().equals(porte())).findFirst().orElse(null); if (q == null) break machines; Peintre.Mobile m = null; double dm = 60; for (Peintre.Mobile x : v.mobiles(h, null)) { if (x.cache) continue; double d = java.lang.Math.hypot(x.m.m30() - q.p()[0], x.m.m32() - q.p()[2]) + HASARD.nextDouble() * 25; if (d < dm && Math.abs(x.m.m31() - q.p()[1]) < 4) { dm = d; m = x; } } if (m == null) break machines; double a = ou(monde, j, 8, 2.5); if (Double.isNaN(a)) return; la0 = new Vector3d(m.m.m30(), q.p()[1], m.m.m32()); centre = new Vector3d(la0).add(0, 1.6, 0); double x = pieds.x - java.lang.Math.sin(a) * 8, z = pieds.z + java.lang.Math.cos(a) * 8; ici = new Vec3(x, sol(monde, x, pieds.y, z) + .02, z); tour = (float) (a + HASARD.nextDouble() - .5); vus = " : ses machines"; paraitre(); return; }
            partir();
        }
        /** Ceux d'ici, du plus proche au plus loin ; chacun garde sa place tant qu'il vit. */
        private int prets; private final Map<Integer, double[]> vifs = new HashMap<>(); private double tenuA;
        private void tenir(Matrix4f vue, Matrix4f projection, Vec3 oeil, float partiel, double t) {
            double h = v.heure(); Vector3d moi = sosie.pieds(); List<Sosie.Vivant> l = new ArrayList<>(sosie.vivants(h)); l.removeIf(x -> moi.distance(x.x(), x.y(), x.z()) > LOIN || Math.abs(x.y() - moi.y) > 6); l.sort(Comparator.comparingDouble(x -> (x.eveille() ? 0 : 100) + moi.distance(x.x(), x.y(), x.z()))); vifs.clear(); for (var x : l) vifs.put(x.id(), new double[]{x.x(), x.y(), x.z()});
            for (Tenu n : tenue.l) if (n.qui >= 0 && !vifs.containsKey(n.qui) && !n.vu) n.qui = -1; for (Tenu n : tenue.l) if (n.qui < 0) for (var x : l) if (tenue.l.stream().noneMatch(q -> q.qui == x.id())) { n.qui = x.id(); n.fige = null; break; } prets = Math.max(l.size(), (int) tenue.l.stream().filter(n -> n.fige != null).count());
            Matrix4f vp = new Matrix4f(projection).mul(vue); double dt = Math.clamp(t - tenuA, 0, .1); tenuA = t; tenue.avancer(id, oeil, mc().player.getPosition(partiel), vp, t, dt, prets); if (!tenue.montre()) return; Vector3d o = versLa(oeil); List<Peintre.Dresse> d = new ArrayList<>(); List<float[]> taches = new ArrayList<>(); Vec3 pieds = mc().player.getPosition(partiel); float clair = 0; int nb = 0;
            // on fige une copie : sous le regard, pas un cheveu ne bouge ; dès qu'on se détourne, il reprend sa vraie vie
            for (Tenu n : tenue.l) { if (n.montre && Tenue.libre(n)) { double[] ou = vifs.get(n.qui); if (ou != null) { double vrai = java.lang.Math.atan2(-(moi.x - ou[0]), moi.z - ou[2]); for (Peintre.Dresse x : v.dresses(h)) if (x.id() == n.qui) n.fige = x; for (Vivants.Pose x : v.vivants.poses()) if (x.id == n.qui && x.vit) { Vivants.Pose c = new Vivants.Pose(); c.forme = x.forme; c.a = x.a; c.b = x.b; c.k = x.k; c.peau = x.peau; c.id = x.id; c.vit = true; c.bas = x.bas; Vector3f av = x.m.transformDirection(new Vector3f(1, 0, 0)); c.m.rotationY(-(float) java.lang.Math.atan2(-av.z, av.x)).mul(new Matrix4f(x.m).setTranslation(0, 0, 0)); n.fige = c; } } } }
            v.vivants.poses().clear(); for (Tenu n : tenue.l) { if (!n.montre || n.fige == null) continue; Vector3d p = versLa(n.a); tache(taches, p.x, p.y, p.z, o, .65f); clair += n.clair * lumiere(monde, n.a); nb++;
                if (n.fige instanceof Peintre.Dresse x) d.add(new Peintre.Dresse(x.figure(), p.x, p.y, p.z, (float) n.cap, 1, x.drapeaux(), x.id())); else if (n.fige instanceof Vivants.Pose x) { Vivants.Pose c = new Vivants.Pose(); c.forme = x.forme; c.a = x.a; c.b = x.b; c.k = x.k; c.peau = x.peau; c.id = x.id; c.vit = true; c.bas = x.bas; Arrays.fill(c.lum, .5f); c.m.translation((float) p.x, (float) (p.y - x.bas), (float) p.z).rotateY((float) (-n.cap - java.lang.Math.PI / 2)).mul(x.m); v.vivants.poses().add(c); } }
            vus = " : " + prets + " tenus"; if (nb == 0) return; float lu = clair / nb; lum = lum < 0 ? lu : lum + (lu - lum) * .05f; couche.taches(vp, taches); v.peintre.apparaitre(new Peintre.Image(new Matrix4f(vue), projection, o, h, v.horloges, new ArrayList<>(), v.futur(), d, 0), lum, null, 0);
        }
        /** Ses pieds sur notre sol, celui à notre hauteur plutôt que la grotte dessous, sans saut d'une marche à l'autre ; ce qui vole garde sa hauteur au-dessus du sien. */
        private double poser(int i, double x, double y, double z, double dessus, double t) { Vec3 p = versIci(x, y, z); double s = sol(monde, p.x, mc().player.getY(), p.z); double[] q = pas.get(i); double but = Double.isNaN(s) ? q == null ? 0 : q[0] : s - ici.y; if (q == null) pas.put(i, q = new double[]{but, t}); q[0] += (but - q[0]) * (1 - java.lang.Math.exp(-(t - q[1]) * 9)); q[1] = t; return la0.y + q[0] + dessus; }
        @Override void dessiner(Matrix4f vue, Matrix4f projection, Vec3 oeil, float partiel, double t) {
            if (v == null || !v.prete() || la0 == null) return; if (tenue != null) { tenir(vue, projection, oeil, partiel, t); return; } double h = v.heure(); Vector3d o = versLa(oeil), moi = sosie != null ? sosie.pieds() : la0; Matrix4f w = new Matrix4f(vue).rotateY(-tour), vp = new Matrix4f(projection).mul(w); List<float[]> taches = new ArrayList<>(); List<Peintre.Dresse> d = new ArrayList<>(); List<Peintre.Mobile> m = new ArrayList<>(); int n = 0;
            for (Peintre.Dresse x : v.dresses(h)) { boolean vit = (x.drapeaux() & 8) != 0; if (centre != null || (x.drapeaux() & 12) == 0 || moi.distance(x.x(), x.y(), x.z()) > LOIN || Math.abs(x.y() - moi.y) > 5) continue; double y; if (vit) { double s = v.scene.plan == null ? x.y() : v.scene.plan.sol(x.x(), x.z(), q -> v.horloges.a(q, h)); y = poser(x.id(), x.x(), x.y(), x.z(), Double.isNaN(s) ? 0 : Math.max(0, x.y() - s), t); tache(taches, x.x(), y, x.z(), o, .65f); n++; } else y = la0.y + x.y() - moi.y; d.add(new Peintre.Dresse(x.figure(), x.x(), y, x.z(), x.lacet(), 1, x.drapeaux(), x.id())); }
            v.vivants.poses().removeIf(x -> centre != null || !x.vit || moi.distance(x.m.m30(), x.m.m31(), x.m.m32()) > LOIN || Math.abs(x.m.m31() - moi.y) > 6); for (Vivants.Pose x : v.vivants.poses()) { double y = poser(x.id, x.m.m30(), x.m.m31(), x.m.m32(), 0, t); tache(taches, x.m.m30(), y, x.m.m32(), o, .65f); x.m.m31((float) (y - x.bas)); Arrays.fill(x.lum, .5f); n++; }
            var g = v.voyageurs(h); if (qui >= 0 && !g.containsKey(qui)) partir(); for (var e : g.entrySet()) { Peintre.Mobile x = e.getValue(); if (moi.distance(x.m.m30(), x.m.m31(), x.m.m32()) > LOIN) continue; double y = poser(100_000 + e.getKey(), x.m.m30(), x.m.m31(), x.m.m32(), 0, t); tache(taches, x.m.m30(), y, x.m.m32(), o, .5f); x.m.m31((float) y); m.add(x); n++; }
            if (centre != null) for (Peintre.Mobile x : v.mobiles(h, null)) if (centre.distance(x.m.m30(), x.m.m31(), x.m.m32()) < 14) m.add(x); if (sosie != null && la && n == 0 && t - debut > 4) partir(); if (sosie != null) vus = " : " + n + " en vue"; pas.values().removeIf(q -> t - q[1] > 2);
            if (DIRE && t - essai > .5) { essai = t; taches.stream().min(Comparator.comparingDouble(q -> q[0] * q[0] + q[2] * q[2])).ifPresent(q -> JOURNAL.info("Apparition en {}", versIci(q[0] + o.x, q[1] + o.y, q[2] + o.z))); } float l = lumiere(monde, ici); lum = lum < 0 ? l : lum + (l - lum) * .05f; couche.taches(vp, taches); v.peintre.apparaitre(new Peintre.Image(w, projection, o, h, v.horloges, m, v.futur(), d, 0), lum, centre, 5 * vue(t));
        }
        private static void tache(List<float[]> l, double x, double y, double z, Vector3d o, float r) { l.add(new float[]{(float) (x - o.x), (float) (y - o.y) + .02f, (float) (z - o.z), r}); }
        @Override void entendre(Matrix4f m, Vec3 oeil, float son) { if (v == null || !v.prete()) return; if (la0 == null) { v.bruits.clear(); return; } if (tenue != null) { Tenu n = tenue.l.isEmpty() ? null : tenue.l.getFirst(); double[] q = n == null ? null : vifs.get(n.qui); if (q == null) { if (tenue.son <= .01f) v.bruits.clear(); return; } Vec3 d = oeil.subtract(n.a); oreille.tour(v, new Matrix4f(m), new Vector3d(q[0] + d.x, q[1] + d.y, q[2] + d.z), son * tenue.son * .6f); return; } oreille.tour(v, new Matrix4f(m).rotateY(-tour), versLa(oeil), son * .55f * vue(t())); }
    }

    // --- un autre monde de Minecraft ---------------------------------------------------------------------------------------------------------------------
    /** Ses êtres et ses blocs, tels que le jeu les dessine (Empreinte), par notre moteur. Les corps ne sont dans aucun monde : ils n'ont que leur image. */
    private static final class Voisin extends Une {
        private static final class Corps { LivingEntity e; double ax, ay, az, x, y, z, bx, by, bz; float cap, tete, haut, bcap, btete, bhaut; double sol, solA; int frappe; long vu; float marche; boolean pose; /** Sa place, si on le tient. */ Tenu tenu; }
        private final Map<Integer, Corps> corps = new HashMap<>(); private Copie blocs; private Morceau m; private boolean neuf; private final Copie vivants = new Copie(true); private int n1; private double essai; private float lum = -1; private List<Etre> derniers = List.of();
        Voisin(Morceau p) { super(p.id(), p.force(), p.duree(), false); recevoir(p); } void recevoir(Morceau p) { m = p; neuf = true; }
        @Override String quoi() { return (m.blocs().isEmpty() ? "" : m.blocs().size() + " blocs, ") + corps.size() + " êtres d'un autre monde"; } @Override void fermer() { vivants.close(); if (blocs != null) blocs.close(); corps.clear(); }
        private Vec3 versIci(Vec3 p) { Vector3d r = tourner(p.x, p.y, p.z, tour); return new Vec3(r.x + ici.x, r.y + ici.y, r.z + ici.z); }
        @Override void avancer(Vec3 pieds, double t) {
            if (la || sortie >= 0 || t - essai < .4) return; essai = t; if (m.blocs().isEmpty() && derniers.isEmpty()) { if (t - nee > 6) partir(); return; } if (tenue != null) { ici = pieds; tour = 0; paraitre(); etres(derniers); return; } double d = m.blocs().isEmpty() ? 5 + HASARD.nextDouble() * 4 : 9, a = ou(monde, mc().player, d, m.blocs().isEmpty() ? 0 : 3.5); if (Double.isNaN(a)) return;
            double x = pieds.x - java.lang.Math.sin(a) * d, z = pieds.z + java.lang.Math.cos(a) * d; if (!m.blocs().isEmpty()) { x = Mth.floor(x) + .5; z = Mth.floor(z) + .5; } ici = new Vec3(x, sol(monde, x, pieds.y, z) + (m.blocs().isEmpty() ? 0 : .02), z); tour = m.blocs().isEmpty() ? (float) (HASARD.nextDouble() * 6.28) : HASARD.nextInt(4) * Mth.HALF_PI; paraitre(); corps.values().forEach(c -> c.pose = false); etres(derniers);
        }
        private LivingEntity naitre(Fiche f) { try { if (f.type() == EntityType.PLAYER) { PlayerInfo i = mc().getConnection() == null ? null : mc().getConnection().getPlayerInfo(f.uuid()); return new RemotePlayer(monde, i == null ? new GameProfile(f.uuid(), f.nom()) : i.getProfile()); } return f.type().create(monde) instanceof LivingEntity e ? e : null; } catch (RuntimeException x) { JOURNAL.info("Un être ne se montre pas : {}", x.toString()); return null; } }
        void etres(List<Etre> l) {
            derniers = l; long n = monde.getGameTime(); Set<Integer> ils = new HashSet<>(); for (Etre x : l) { ils.add(x.n()); Corps c = corps.get(x.n()); if (c == null) { if (x.fiche() == null) continue; c = new Corps(); c.e = naitre(x.fiche()); if (c.e == null) continue; c.e.setUUID(x.fiche().uuid()); corps.put(x.n(), c); }
                try { if (!x.donnees().isEmpty()) c.e.getEntityData().assignValues(x.donnees()); for (var q : x.tenue()) c.e.setItemSlot(q.getFirst(), q.getSecond()); if (x.allure().length > 0) nexus.pions.client.Betes.dire(c.e, x.allure()); } catch (RuntimeException e) { JOURNAL.info("Un être ne se lit pas : {}", e.toString()); }
                Vec3 p = versIci(x.p()); float g = (float) java.lang.Math.toDegrees(tour); c.bx = p.x; c.by = p.y; c.bz = p.z; c.bcap = x.corps() + g; c.btete = x.tete() + g; c.bhaut = x.haut(); c.e.setOnGround(x.sol()); if (x.frappe()) c.frappe = 6; if (x.mal()) { c.e.hurtTime = 10; c.e.hurtDuration = 10; } c.vu = n; if (!c.pose) { c.pose = true; c.x = c.ax = c.bx; c.y = c.ay = c.by; c.z = c.az = c.bz; c.cap = c.bcap; c.tete = c.btete; c.haut = c.bhaut; c.solA = c.sol = Double.NaN; } }
            corps.keySet().retainAll(ils);
        }
        private double tenuA;
        /** Avant de le dessiner : chacun à la place qu'on lui veut, tourné vers nous. */
        void tenir(Matrix4f vue, Matrix4f projection, Vec3 oeil, float partiel, double t) {
            for (Tenu n : tenue.l) if (n.qui >= 0 && !corps.containsKey(n.qui)) n.qui = -1; for (var e : corps.entrySet()) if (e.getValue().tenu == null) for (Tenu n : tenue.l) if (n.qui < 0) { n.qui = e.getKey(); e.getValue().tenu = n; n.fige = this; break; }
            double dt = Math.clamp(t - tenuA, 0, .1); tenuA = t; tenue.avancer(id, oeil, mc().player.getPosition(partiel), new Matrix4f(projection).mul(vue), t, dt, corps.size());
            float l = 0; int nb = 0; for (Corps c : corps.values()) if (c.tenu != null && c.tenu.montre) { l += c.tenu.clair * lumiere(monde, c.tenu.a); nb++; } if (nb > 0) lum = lum < 0 ? l / nb : lum + (l / nb - lum) * .05f;
        }
        @Override void tic() {
            if (!la) return;
            if (DIRE && la && ++n1 % 30 == 1) { var c = corps.values().stream().findFirst().orElse(null); JOURNAL.info("  {} ici {} regard {} ; {} blocs, {} sommets de corps ; premier {} en {}", quoi(), ici, mc().player.getYRot(), blocs == null ? 0 : blocs.sommets(), vivants.sommets(), c == null ? null : c.e.getType(), c == null ? null : place(c, 1)); }
            if (tenue != null) { for (Corps c : corps.values()) { Tenu n = c.tenu; if (n == null || !n.montre || n.vu && !n.court) continue; LivingEntity e = c.e; float g = (float) java.lang.Math.toDegrees(n.cap); e.yBodyRotO = e.yBodyRot = e.yHeadRotO = e.yHeadRot = e.yRotO = g; e.setYRot(g); e.xRotO = 0; e.setXRot(0); e.hurtTime = 0; e.tickCount++; e.walkAnimation.update(n.court ? 1.1f : 0, .5f); e.setPos(n.a); e.xo = e.xOld = n.a.x; e.yo = e.yOld = n.a.y; e.zo = e.zOld = n.a.z; } return; }
            for (Corps c : corps.values()) { LivingEntity e = c.e; c.ax = c.x; c.ay = c.y; c.az = c.z; c.solA = c.sol; c.x += (c.bx - c.x) * .4; c.y += (c.by - c.y) * .4; c.z += (c.bz - c.z) * .4; e.yBodyRotO = e.yBodyRot = c.cap; e.yHeadRotO = e.yHeadRot = c.tete; e.yRotO = e.getYRot(); e.xRotO = c.haut; c.cap += Mth.wrapDegrees(c.bcap - c.cap) * .4f; c.tete += Mth.wrapDegrees(c.btete - c.tete) * .4f; c.haut += (c.bhaut - c.haut) * .4f; e.yBodyRot = c.cap; e.yHeadRot = c.tete; e.setYRot(c.cap); e.setXRot(c.haut); e.tickCount++;
                if (m.blocs().isEmpty()) { double s = sol(monde, c.x, mc().player.getY(), c.z); if (Double.isNaN(s)) s = Double.isNaN(c.sol) ? ici.y : c.sol; c.sol = Double.isNaN(c.sol) ? s : c.sol + (s - c.sol) * .45; if (Double.isNaN(c.solA)) c.solA = c.sol; }
                double dx = c.x - c.ax, dz = c.z - c.az; e.walkAnimation.update(Math.min(1, (float) java.lang.Math.sqrt(dx * dx + dz * dz) * 4), .4f); e.oAttackAnim = e.attackAnim; if (c.frappe > 0) { c.frappe--; e.swingingArm = net.minecraft.world.InteractionHand.MAIN_HAND; e.attackAnim = c.frappe == 0 ? 0 : 1 - c.frappe / 6f; if (e.attackAnim < e.oAttackAnim) e.oAttackAnim = 0; } if (e.hurtTime > 0) e.hurtTime--; Vec3 p = place(c, 1); e.xo = e.xOld = e.getX(); e.yo = e.yOld = e.getY(); e.zo = e.zOld = e.getZ(); e.setPos(p); }
        }
        /** Sur notre sol, sauf s'il saute, vole ou se tient sur les blocs venus avec lui. */ private Vec3 place(Corps c, double k) { double y = c.ay + (c.y - c.ay) * k; if (m.blocs().isEmpty() && !Double.isNaN(c.sol)) { double s = c.solA + (c.sol - c.solA) * k; y = c.e.onGround() ? s : s + Mth.clamp(y - ici.y, 0, 6); } return new Vec3(c.ax + (c.x - c.ax) * k, y, c.az + (c.z - c.az) * k); }
        /** Avant d'ouvrir la couche : le jeu dessine dans nos listes, pas sur l'image. */
        void prendre(Vec3 oeil, float partiel) {
            if (neuf && !m.blocs().isEmpty()) { neuf = false; if (blocs == null) blocs = new Copie(false); tailler(); } vivants.vider(); if (corps.isEmpty()) return; Empreinte e = new Empreinte(vivants); var d = mc().getEntityRenderDispatcher(); d.setRenderShadow(false); boolean hb = d.shouldRenderHitBoxes(); d.setRenderHitBoxes(false);
            try { for (Iterator<Corps> i = corps.values().iterator(); i.hasNext(); ) { Corps c = i.next(); if (tenue != null && (c.tenu == null || !c.tenu.montre)) continue; Vec3 p = (tenue != null ? c.tenu.a : place(c, partiel)).subtract(oeil); PoseStack ps = new PoseStack(); try { d.render(c.e, p.x, p.y, p.z, Mth.lerp(partiel, c.e.yRotO, c.e.getYRot()), partiel, ps, e, LightTexture.FULL_BRIGHT); } catch (RuntimeException x) { JOURNAL.info("Un être ne se dessine pas : {}", x.toString()); i.remove(); } } } finally { d.setRenderShadow(true); d.setRenderHitBoxes(hb); e.finir(); }
        }
        private void tailler() {
            blocs.vider(); Fragment f = new Fragment(monde, m); Empreinte e = new Empreinte(blocs); var r = mc().getBlockRenderer(); RandomSource h = RandomSource.create(); PoseStack ps = new PoseStack();
            for (nexus.Apparitions.Pose b : m.blocs()) { BlockState s = b.s(); BlockPos p = b.p().offset(8, 1, 8); try { if (!s.getFluidState().isEmpty()) { ps.pushPose(); r.renderLiquid(p, f, new Decale(e.getBuffer(ItemBlockRenderTypes.getRenderLayer(s.getFluidState()))), s, s.getFluidState()); ps.popPose(); } if (s.getRenderShape() != RenderShape.MODEL) continue; long g = s.getSeed(p); h.setSeed(g); var mod = r.getBlockModel(s); for (RenderType t : mod.getRenderTypes(s, h, ModelData.EMPTY)) { ps.pushPose(); ps.translate(b.p().getX() - .5, b.p().getY(), b.p().getZ() - .5); h.setSeed(g); r.renderBatched(s, p, f, ps, e.getBuffer(t), true, h, ModelData.EMPTY, t); ps.popPose(); } } catch (RuntimeException x) { JOURNAL.info("Un bloc ne se dessine pas : {} {}", s, x.toString()); } } e.finir();
        }
        @Override void dessiner(Matrix4f vue, Matrix4f projection, Vec3 oeil, float partiel, double t) {
            Matrix4f vp = new Matrix4f(projection).mul(vue); float l = tenue != null ? lum : lumiere(monde, ici); lum = lum < 0 ? l : lum + (l - lum) * .05f; List<float[]> taches = new ArrayList<>(); if (m.blocs().isEmpty()) for (Corps c : corps.values()) { if (tenue != null) { if (c.tenu != null && c.tenu.montre) taches.add(new float[]{(float) (c.tenu.a.x - oeil.x), (float) (c.tenu.a.y - oeil.y) + .02f, (float) (c.tenu.a.z - oeil.z), Math.min(2, c.e.getBbWidth() * .85f)}); continue; } Vec3 p = place(c, partiel); taches.add(new float[]{(float) (p.x - oeil.x), (float) ((Double.isNaN(c.sol) ? p.y : c.sol) - oeil.y) + .02f, (float) (p.z - oeil.z), Math.min(2, c.e.getBbWidth() * .85f)}); } couche.taches(vp, taches);
            if (blocs != null) { Vector3f d = new Vector3f((float) (ici.x - oeil.x), (float) (ici.y - oeil.y), (float) (ici.z - oeil.z)); couche.copie(vp, blocs, d, tour, lum, new float[]{d.x, d.y + 1.5f, d.z, (nexus.Apparitions.R + 1.2f) * (.25f + .75f * vue(t))}); } couche.copie(vp, vivants, new Vector3f(), 0, lum, null);
        }
    }
    /** Un liquide se dessine à sa place dans son cube de seize blocs : on la ramène autour du milieu. */
    private record Decale(com.mojang.blaze3d.vertex.VertexConsumer c) implements com.mojang.blaze3d.vertex.VertexConsumer { @Override public com.mojang.blaze3d.vertex.VertexConsumer addVertex(float x, float y, float z) { c.addVertex(x - 8.5f, y - 1, z - 8.5f); return this; } @Override public com.mojang.blaze3d.vertex.VertexConsumer setColor(int r, int g, int b, int a) { c.setColor(r, g, b, a); return this; } @Override public com.mojang.blaze3d.vertex.VertexConsumer setUv(float u, float v) { c.setUv(u, v); return this; } @Override public com.mojang.blaze3d.vertex.VertexConsumer setUv1(int u, int v) { return this; } @Override public com.mojang.blaze3d.vertex.VertexConsumer setUv2(int u, int v) { return this; } @Override public com.mojang.blaze3d.vertex.VertexConsumer setNormal(float x, float y, float z) { c.setNormal(x, y, z); return this; } }
    /** Le morceau vu comme un tout petit monde : ses blocs, la couleur de l'herbe de chez lui, en plein jour (la lumière d'ici vient après). */
    private static final class Fragment implements BlockAndTintGetter {
        private final ClientLevel monde; private final Map<BlockPos, BlockState> b = new HashMap<>(); private final Biome biome;
        Fragment(ClientLevel l, Morceau m) { monde = l; for (nexus.Apparitions.Pose p : m.blocs()) b.put(p.p().offset(8, 1, 8), p.s()); var r = l.registryAccess().registryOrThrow(Registries.BIOME); ResourceLocation k = ResourceLocation.tryParse(m.biome()); Biome x = k == null ? null : r.get(k); biome = x != null ? x : r.iterator().next(); }
        @Override public float getShade(Direction d, boolean o) { return !o ? 1 : switch (d) { case DOWN -> .5f; case UP -> 1; case NORTH, SOUTH -> .8f; default -> .6f; }; } @Override public LevelLightEngine getLightEngine() { return monde.getLightEngine(); } @Override public int getBrightness(LightLayer t, BlockPos p) { return 15; } @Override public int getRawBrightness(BlockPos p, int n) { return 15; }
        @Override public int getBlockTint(BlockPos p, ColorResolver r) { return r.getColor(biome, p.getX(), p.getZ()); } @Override public BlockEntity getBlockEntity(BlockPos p) { return null; } @Override public BlockState getBlockState(BlockPos p) { return b.getOrDefault(p, Blocks.AIR.defaultBlockState()); } @Override public FluidState getFluidState(BlockPos p) { return getBlockState(p).getFluidState(); } @Override public int getHeight() { return 64; } @Override public int getMinBuildHeight() { return -16; }
    }

    // --- à chaque image --------------------------------------------------------------------------------------------------------------------------------------
    private static void dessin(RenderLevelStageEvent e) {
        if (e.getStage() != RenderLevelStageEvent.Stage.AFTER_LEVEL || UNES.isEmpty() || Ailleurs.imbrique()) return; Minecraft mc = mc(); LocalPlayer j = mc.player; if (j == null || mc.level == null) return; long t0 = System.nanoTime(); double t = t(); float p = e.getPartialTick().getGameTimeDeltaPartialTick(false); Vec3 pieds = j.getPosition(p), oeil = e.getCamera().getPosition();
        try {
            for (Une u : List.copyOf(UNES.values())) { if (u.monde != mc.level || Ailleurs.dedans() || !j.isAlive()) { u.fermer(); UNES.remove(u.id); dire(u.id, u.la); continue; } u.avancer(pieds, t); if (u.finie(t)) { u.fermer(); UNES.remove(u.id); dire(u.id, false); continue; } float k = u.tenue != null ? u.la ? u.tenue.visible : 0 : opacite(u, t); if (k <= .004f && (u.tenue == null || !u.la)) continue; boolean tenu = u.tenue != null; if (tenu && u.sortie >= 0) k *= u.vue(t);
                if (u instanceof Voisin v) { if (tenu) v.tenir(e.getModelViewMatrix(), e.getProjectionMatrix(), oeil, p, t); v.prendre(oeil, p); } if (couche == null) couche = new Couche(); var f = mc.getMainRenderTarget(); couche.ouvrir(f.width, f.height); try { u.dessiner(e.getModelViewMatrix(), e.getProjectionMatrix(), oeil, p, t); Matrix4f inv = new Matrix4f(e.getProjectionMatrix()).mul(e.getModelViewMatrix()).invert(); float[] air = Frissons.brume(p); if (tenu) air[3] *= .6f; /* une silhouette plus noire que la brume qui l'entoure */ couche.air(air, inv, tenu ? Math.clamp(Ressentis.a(Ressentis.SATURATION, p), 0, 1) : 1); couche.poser(k, t, reduit() || u.doux || tenu ? 0 : (float) (mc.options.screenEffectScale().get() * (.5 + .7 * u.force))); } finally { couche.refermer(); } }
        } catch (RuntimeException x) { JOURNAL.warn("Plus d'apparitions jusqu'au prochain démarrage", x); rate = true; UNES.keySet().forEach(i -> dire(i, false)); vider(); }
        msFil = (System.nanoTime() - t0) / 1e6f;
    }
    private static void ecouter(RenderFrameEvent.Post e) { if (UNES.isEmpty() || mc().player == null) return; var c = mc().gameRenderer.getMainCamera(); Matrix4f m = new Matrix4f().rotation(c.rotation().conjugate(new Quaternionf())); float s = mc().options.getSoundSourceVolume(SoundSource.AMBIENT); for (Une u : UNES.values()) u.entendre(m, c.getPosition(), s); }
    static void brancher(IEventBus jeu) { jeu.addListener(Apparitions::dessin); jeu.addListener(Apparitions::ecouter); jeu.addListener((ClientTickEvent.Post e) -> { if (!mc().isPaused()) UNES.values().forEach(Une::tic); }); jeu.addListener((ClientPlayerNetworkEvent.LoggingOut e) -> { if (!UNES.isEmpty()) vider(); }); }
    private Apparitions() {}
}
