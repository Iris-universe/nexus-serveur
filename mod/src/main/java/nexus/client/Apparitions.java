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
    private static void vider() { UNES.values().forEach(Une::fermer); UNES.clear(); }

    /** Une apparition : elle cherche, se montre doucement, reste, s'efface doucement. */
    private abstract static class Une {
        final int id; final float force; final boolean doux; final ClientLevel monde = mc().level; final double nee = t(); final int duree; boolean la; double debut, sortie = -1; Vec3 ici = Vec3.ZERO; float tour;
        Une(int i, float f, int d, boolean x) { id = i; force = f; duree = d; doux = x; }
        abstract String quoi(); /** À chaque image, avant de dessiner. */ abstract void avancer(Vec3 pieds, double t); abstract void dessiner(Matrix4f vue, Matrix4f projection, Vec3 oeil, float partiel, double t); void fermer() {} void entendre(Matrix4f vue, Vec3 oeil, float son) {} void tic() {}
        void paraitre() { la = true; debut = t(); dire(id, true); JOURNAL.info("Apparition : {}", quoi()); if (DIRE) JOURNAL.info("Apparition en {}", ici); }
        void partir() { if (sortie < 0) sortie = t(); if (!la) debut = sortie = t() - 100; }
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
            if (sosie != null) { sosie.tour(la ? versLa(pieds.add(devant)) : null); if (sosie.etat == Sosie.Etat.PERDU) { partir(); return; } if (la && v.immobile) partir(); }
            if (la || sortie >= 0 || t - essai < .4) return; essai = t; double h = v.heure();
            if (sosie != null) { if (sosie.etat != Sosie.Etat.TROUVE) return; Vector3d p = sosie.pieds(); Sosie.Vivant m = null; double dm = 1e9; for (Sosie.Vivant x : sosie.vivants(h)) { double d = p.distance(x.x(), x.y(), x.z()); if (x.eveille() && d < dm) { dm = d; m = x; } } if (m == null) return; double a = ou(monde, j, Mth.clamp(dm + 2.5, 4, 14), 0); if (Double.isNaN(a)) return; tour = (float) (a - java.lang.Math.atan2(-(m.x() - p.x), m.z() - p.z)); devant = new Vec3(-java.lang.Math.sin(a) * 2.5, 0, java.lang.Math.cos(a) * 2.5); ici = pieds.add(devant); la0 = p; paraitre(); return; }
            var g = v.voyageurs(h); if (!g.isEmpty()) { var e = g.entrySet().stream().max(Comparator.comparingInt(x -> x.getKey() == 0 ? 0 : 1)).get(); double d = 6 + HASARD.nextDouble() * 3, a = ou(monde, j, d, 0); if (Double.isNaN(a)) return; qui = e.getKey(); Matrix4f m = e.getValue().m; la0 = new Vector3d(m.m30(), m.m31(), m.m32()); double x = pieds.x - java.lang.Math.sin(a) * d, z = pieds.z + java.lang.Math.cos(a) * d; ici = new Vec3(x, sol(monde, x, pieds.y, z), z); tour = (float) (HASARD.nextDouble() * 6.28); vus = " : quelqu'un"; paraitre(); return; }
            if (t - prete < 4) return; if (v.scene.jeu) { partir(); return; } // personne : dans une partie qui attend, rien ne bouge
            machines: { Scene.Porte q = v.scene.portes.stream().filter(x -> x.id().equals(porte())).findFirst().orElse(null); if (q == null) break machines; Peintre.Mobile m = null; double dm = 60; for (Peintre.Mobile x : v.mobiles(h, null)) { if (x.cache) continue; double d = java.lang.Math.hypot(x.m.m30() - q.p()[0], x.m.m32() - q.p()[2]) + HASARD.nextDouble() * 25; if (d < dm && Math.abs(x.m.m31() - q.p()[1]) < 4) { dm = d; m = x; } } if (m == null) break machines; double a = ou(monde, j, 8, 2.5); if (Double.isNaN(a)) return; la0 = new Vector3d(m.m.m30(), q.p()[1], m.m.m32()); centre = new Vector3d(la0).add(0, 1.6, 0); double x = pieds.x - java.lang.Math.sin(a) * 8, z = pieds.z + java.lang.Math.cos(a) * 8; ici = new Vec3(x, sol(monde, x, pieds.y, z) + .02, z); tour = (float) (a + HASARD.nextDouble() - .5); vus = " : ses machines"; paraitre(); return; }
            partir();
        }
        /** Ses pieds sur notre sol, celui à notre hauteur plutôt que la grotte dessous, sans saut d'une marche à l'autre ; ce qui vole garde sa hauteur au-dessus du sien. */
        private double poser(int i, double x, double y, double z, double dessus, double t) { Vec3 p = versIci(x, y, z); double s = sol(monde, p.x, mc().player.getY(), p.z); double[] q = pas.get(i); double but = Double.isNaN(s) ? q == null ? 0 : q[0] : s - ici.y; if (q == null) pas.put(i, q = new double[]{but, t}); q[0] += (but - q[0]) * (1 - java.lang.Math.exp(-(t - q[1]) * 9)); q[1] = t; return la0.y + q[0] + dessus; }
        @Override void dessiner(Matrix4f vue, Matrix4f projection, Vec3 oeil, float partiel, double t) {
            if (v == null || !v.prete() || la0 == null) return; double h = v.heure(); Vector3d o = versLa(oeil), moi = sosie != null ? sosie.pieds() : la0; Matrix4f w = new Matrix4f(vue).rotateY(-tour), vp = new Matrix4f(projection).mul(w); List<float[]> taches = new ArrayList<>(); List<Peintre.Dresse> d = new ArrayList<>(); List<Peintre.Mobile> m = new ArrayList<>(); int n = 0;
            for (Peintre.Dresse x : v.dresses(h)) { boolean vit = (x.drapeaux() & 8) != 0; if (centre != null || (x.drapeaux() & 12) == 0 || moi.distance(x.x(), x.y(), x.z()) > LOIN || Math.abs(x.y() - moi.y) > 5) continue; double y; if (vit) { double s = v.scene.plan == null ? x.y() : v.scene.plan.sol(x.x(), x.z(), q -> v.horloges.a(q, h)); y = poser(x.id(), x.x(), x.y(), x.z(), Double.isNaN(s) ? 0 : Math.max(0, x.y() - s), t); tache(taches, x.x(), y, x.z(), o, .65f); n++; } else y = la0.y + x.y() - moi.y; d.add(new Peintre.Dresse(x.figure(), x.x(), y, x.z(), x.lacet(), 1, x.drapeaux(), x.id())); }
            v.vivants.poses().removeIf(x -> centre != null || !x.vit || moi.distance(x.m.m30(), x.m.m31(), x.m.m32()) > LOIN || Math.abs(x.m.m31() - moi.y) > 6); for (Vivants.Pose x : v.vivants.poses()) { double y = poser(x.id, x.m.m30(), x.m.m31(), x.m.m32(), 0, t); tache(taches, x.m.m30(), y, x.m.m32(), o, .65f); x.m.m31((float) (y - x.bas)); Arrays.fill(x.lum, .5f); n++; }
            var g = v.voyageurs(h); if (qui >= 0 && !g.containsKey(qui)) partir(); for (var e : g.entrySet()) { Peintre.Mobile x = e.getValue(); if (moi.distance(x.m.m30(), x.m.m31(), x.m.m32()) > LOIN) continue; double y = poser(100_000 + e.getKey(), x.m.m30(), x.m.m31(), x.m.m32(), 0, t); tache(taches, x.m.m30(), y, x.m.m32(), o, .5f); x.m.m31((float) y); m.add(x); n++; }
            if (centre != null) for (Peintre.Mobile x : v.mobiles(h, null)) if (centre.distance(x.m.m30(), x.m.m31(), x.m.m32()) < 14) m.add(x); if (sosie != null && la && n == 0 && t - debut > 4) partir(); if (sosie != null) vus = " : " + n + " en vue"; pas.values().removeIf(q -> t - q[1] > 2);
            if (DIRE && t - essai > .5) { essai = t; taches.stream().min(Comparator.comparingDouble(q -> q[0] * q[0] + q[2] * q[2])).ifPresent(q -> JOURNAL.info("Apparition en {}", versIci(q[0] + o.x, q[1] + o.y, q[2] + o.z))); } float l = lumiere(monde, ici); lum = lum < 0 ? l : lum + (l - lum) * .05f; couche.taches(vp, taches); v.peintre.apparaitre(new Peintre.Image(w, projection, o, h, v.horloges, m, v.futur(), d, 0), lum, centre, 5 * vue(t));
        }
        private static void tache(List<float[]> l, double x, double y, double z, Vector3d o, float r) { l.add(new float[]{(float) (x - o.x), (float) (y - o.y) + .02f, (float) (z - o.z), r}); }
        @Override void entendre(Matrix4f m, Vec3 oeil, float son) { if (v == null || !v.prete()) return; if (la0 == null) { v.bruits.clear(); return; } oreille.tour(v, new Matrix4f(m).rotateY(-tour), versLa(oeil), son * .55f * vue(t())); }
    }

    // --- un autre monde de Minecraft ---------------------------------------------------------------------------------------------------------------------
    /** Ses êtres et ses blocs, tels que le jeu les dessine (Empreinte), par notre moteur. Les corps ne sont dans aucun monde : ils n'ont que leur image. */
    private static final class Voisin extends Une {
        private static final class Corps { LivingEntity e; double ax, ay, az, x, y, z, bx, by, bz; float cap, tete, haut, bcap, btete, bhaut; double sol, solA; int frappe; long vu; float marche; boolean pose; }
        private final Map<Integer, Corps> corps = new HashMap<>(); private Copie blocs; private Morceau m; private boolean neuf; private final Copie vivants = new Copie(true); private int n1; private double essai; private float lum = -1; private List<Etre> derniers = List.of();
        Voisin(Morceau p) { super(p.id(), p.force(), p.duree(), false); recevoir(p); } void recevoir(Morceau p) { m = p; neuf = true; }
        @Override String quoi() { return (m.blocs().isEmpty() ? "" : m.blocs().size() + " blocs, ") + corps.size() + " êtres d'un autre monde"; } @Override void fermer() { vivants.close(); if (blocs != null) blocs.close(); corps.clear(); }
        private Vec3 versIci(Vec3 p) { Vector3d r = tourner(p.x, p.y, p.z, tour); return new Vec3(r.x + ici.x, r.y + ici.y, r.z + ici.z); }
        @Override void avancer(Vec3 pieds, double t) {
            if (la || sortie >= 0 || t - essai < .4) return; essai = t; if (m.blocs().isEmpty() && derniers.isEmpty()) { if (t - nee > 6) partir(); return; } double d = m.blocs().isEmpty() ? 5 + HASARD.nextDouble() * 4 : 9, a = ou(monde, mc().player, d, m.blocs().isEmpty() ? 0 : 3.5); if (Double.isNaN(a)) return;
            double x = pieds.x - java.lang.Math.sin(a) * d, z = pieds.z + java.lang.Math.cos(a) * d; if (!m.blocs().isEmpty()) { x = Mth.floor(x) + .5; z = Mth.floor(z) + .5; } ici = new Vec3(x, sol(monde, x, pieds.y, z) + (m.blocs().isEmpty() ? 0 : .02), z); tour = m.blocs().isEmpty() ? (float) (HASARD.nextDouble() * 6.28) : HASARD.nextInt(4) * Mth.HALF_PI; paraitre(); corps.values().forEach(c -> c.pose = false); etres(derniers);
        }
        private LivingEntity naitre(Fiche f) { try { if (f.type() == EntityType.PLAYER) { PlayerInfo i = mc().getConnection() == null ? null : mc().getConnection().getPlayerInfo(f.uuid()); return new RemotePlayer(monde, i == null ? new GameProfile(f.uuid(), f.nom()) : i.getProfile()); } return f.type().create(monde) instanceof LivingEntity e ? e : null; } catch (RuntimeException x) { JOURNAL.info("Un être ne se montre pas : {}", x.toString()); return null; } }
        void etres(List<Etre> l) {
            derniers = l; long n = monde.getGameTime(); Set<Integer> ils = new HashSet<>(); for (Etre x : l) { ils.add(x.n()); Corps c = corps.get(x.n()); if (c == null) { if (x.fiche() == null) continue; c = new Corps(); c.e = naitre(x.fiche()); if (c.e == null) continue; c.e.setUUID(x.fiche().uuid()); corps.put(x.n(), c); }
                try { if (!x.donnees().isEmpty()) c.e.getEntityData().assignValues(x.donnees()); for (var q : x.tenue()) c.e.setItemSlot(q.getFirst(), q.getSecond()); if (x.allure().length > 0) nexus.pions.client.Betes.dire(c.e, x.allure()); } catch (RuntimeException e) { JOURNAL.info("Un être ne se lit pas : {}", e.toString()); }
                Vec3 p = versIci(x.p()); float g = (float) java.lang.Math.toDegrees(tour); c.bx = p.x; c.by = p.y; c.bz = p.z; c.bcap = x.corps() + g; c.btete = x.tete() + g; c.bhaut = x.haut(); c.e.setOnGround(x.sol()); if (x.frappe()) c.frappe = 6; if (x.mal()) { c.e.hurtTime = 10; c.e.hurtDuration = 10; } c.vu = n; if (!c.pose) { c.pose = true; c.x = c.ax = c.bx; c.y = c.ay = c.by; c.z = c.az = c.bz; c.cap = c.bcap; c.tete = c.btete; c.haut = c.bhaut; c.solA = c.sol = Double.NaN; } }
            corps.keySet().retainAll(ils);
        }
        @Override void tic() {
            if (!la) return;
            if (DIRE && la && ++n1 % 30 == 1) { var c = corps.values().stream().findFirst().orElse(null); JOURNAL.info("  {} ici {} regard {} ; {} blocs, {} sommets de corps ; premier {} en {}", quoi(), ici, mc().player.getYRot(), blocs == null ? 0 : blocs.sommets(), vivants.sommets(), c == null ? null : c.e.getType(), c == null ? null : place(c, 1)); }
            for (Corps c : corps.values()) { LivingEntity e = c.e; c.ax = c.x; c.ay = c.y; c.az = c.z; c.solA = c.sol; c.x += (c.bx - c.x) * .4; c.y += (c.by - c.y) * .4; c.z += (c.bz - c.z) * .4; e.yBodyRotO = e.yBodyRot = c.cap; e.yHeadRotO = e.yHeadRot = c.tete; e.yRotO = e.getYRot(); e.xRotO = c.haut; c.cap += Mth.wrapDegrees(c.bcap - c.cap) * .4f; c.tete += Mth.wrapDegrees(c.btete - c.tete) * .4f; c.haut += (c.bhaut - c.haut) * .4f; e.yBodyRot = c.cap; e.yHeadRot = c.tete; e.setYRot(c.cap); e.setXRot(c.haut); e.tickCount++;
                if (m.blocs().isEmpty()) { double s = sol(monde, c.x, mc().player.getY(), c.z); if (Double.isNaN(s)) s = Double.isNaN(c.sol) ? ici.y : c.sol; c.sol = Double.isNaN(c.sol) ? s : c.sol + (s - c.sol) * .45; if (Double.isNaN(c.solA)) c.solA = c.sol; }
                double dx = c.x - c.ax, dz = c.z - c.az; e.walkAnimation.update(Math.min(1, (float) java.lang.Math.sqrt(dx * dx + dz * dz) * 4), .4f); e.oAttackAnim = e.attackAnim; if (c.frappe > 0) { c.frappe--; e.swingingArm = net.minecraft.world.InteractionHand.MAIN_HAND; e.attackAnim = c.frappe == 0 ? 0 : 1 - c.frappe / 6f; if (e.attackAnim < e.oAttackAnim) e.oAttackAnim = 0; } if (e.hurtTime > 0) e.hurtTime--; Vec3 p = place(c, 1); e.xo = e.xOld = e.getX(); e.yo = e.yOld = e.getY(); e.zo = e.zOld = e.getZ(); e.setPos(p); }
        }
        /** Sur notre sol, sauf s'il saute, vole ou se tient sur les blocs venus avec lui. */ private Vec3 place(Corps c, double k) { double y = c.ay + (c.y - c.ay) * k; if (m.blocs().isEmpty() && !Double.isNaN(c.sol)) { double s = c.solA + (c.sol - c.solA) * k; y = c.e.onGround() ? s : s + Mth.clamp(y - ici.y, 0, 6); } return new Vec3(c.ax + (c.x - c.ax) * k, y, c.az + (c.z - c.az) * k); }
        /** Avant d'ouvrir la couche : le jeu dessine dans nos listes, pas sur l'image. */
        void prendre(Vec3 oeil, float partiel) {
            if (neuf && !m.blocs().isEmpty()) { neuf = false; if (blocs == null) blocs = new Copie(false); tailler(); } vivants.vider(); if (corps.isEmpty()) return; Empreinte e = new Empreinte(vivants); var d = mc().getEntityRenderDispatcher(); d.setRenderShadow(false); boolean hb = d.shouldRenderHitBoxes(); d.setRenderHitBoxes(false);
            try { for (Iterator<Corps> i = corps.values().iterator(); i.hasNext(); ) { Corps c = i.next(); Vec3 p = place(c, partiel).subtract(oeil); PoseStack ps = new PoseStack(); try { d.render(c.e, p.x, p.y, p.z, Mth.lerp(partiel, c.e.yRotO, c.e.getYRot()), partiel, ps, e, LightTexture.FULL_BRIGHT); } catch (RuntimeException x) { JOURNAL.info("Un être ne se dessine pas : {}", x.toString()); i.remove(); } } } finally { d.setRenderShadow(true); d.setRenderHitBoxes(hb); e.finir(); }
        }
        private void tailler() {
            blocs.vider(); Fragment f = new Fragment(monde, m); Empreinte e = new Empreinte(blocs); var r = mc().getBlockRenderer(); RandomSource h = RandomSource.create(); PoseStack ps = new PoseStack();
            for (nexus.Apparitions.Pose b : m.blocs()) { BlockState s = b.s(); BlockPos p = b.p().offset(8, 1, 8); try { if (!s.getFluidState().isEmpty()) { ps.pushPose(); r.renderLiquid(p, f, new Decale(e.getBuffer(ItemBlockRenderTypes.getRenderLayer(s.getFluidState()))), s, s.getFluidState()); ps.popPose(); } if (s.getRenderShape() != RenderShape.MODEL) continue; long g = s.getSeed(p); h.setSeed(g); var mod = r.getBlockModel(s); for (RenderType t : mod.getRenderTypes(s, h, ModelData.EMPTY)) { ps.pushPose(); ps.translate(b.p().getX() - .5, b.p().getY(), b.p().getZ() - .5); h.setSeed(g); r.renderBatched(s, p, f, ps, e.getBuffer(t), true, h, ModelData.EMPTY, t); ps.popPose(); } } catch (RuntimeException x) { JOURNAL.info("Un bloc ne se dessine pas : {} {}", s, x.toString()); } } e.finir();
        }
        @Override void dessiner(Matrix4f vue, Matrix4f projection, Vec3 oeil, float partiel, double t) {
            Matrix4f vp = new Matrix4f(projection).mul(vue); float l = lumiere(monde, ici); lum = lum < 0 ? l : lum + (l - lum) * .05f; List<float[]> taches = new ArrayList<>(); if (m.blocs().isEmpty()) for (Corps c : corps.values()) { Vec3 p = place(c, partiel); taches.add(new float[]{(float) (p.x - oeil.x), (float) ((Double.isNaN(c.sol) ? p.y : c.sol) - oeil.y) + .02f, (float) (p.z - oeil.z), Math.min(2, c.e.getBbWidth() * .85f)}); } couche.taches(vp, taches);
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
            for (Une u : List.copyOf(UNES.values())) { if (u.monde != mc.level || Ailleurs.dedans() || !j.isAlive()) { u.fermer(); UNES.remove(u.id); dire(u.id, u.la); continue; } u.avancer(pieds, t); if (u.finie(t)) { u.fermer(); UNES.remove(u.id); dire(u.id, false); continue; } float k = opacite(u, t); if (k <= .004f) continue;
                if (u instanceof Voisin v) v.prendre(oeil, p); if (couche == null) couche = new Couche(); var f = mc.getMainRenderTarget(); couche.ouvrir(f.width, f.height); try { u.dessiner(e.getModelViewMatrix(), e.getProjectionMatrix(), oeil, p, t); couche.poser(k, t, reduit() || u.doux ? 0 : (float) (mc.options.screenEffectScale().get() * (.5 + .7 * u.force))); } finally { couche.refermer(); } }
        } catch (RuntimeException x) { JOURNAL.warn("Plus d'apparitions jusqu'au prochain démarrage", x); rate = true; UNES.keySet().forEach(i -> dire(i, false)); vider(); }
        msFil = (System.nanoTime() - t0) / 1e6f;
    }
    private static void ecouter(RenderFrameEvent.Post e) { if (UNES.isEmpty() || mc().player == null) return; var c = mc().gameRenderer.getMainCamera(); Matrix4f m = new Matrix4f().rotation(c.rotation().conjugate(new Quaternionf())); float s = mc().options.getSoundSourceVolume(SoundSource.AMBIENT); for (Une u : UNES.values()) u.entendre(m, c.getPosition(), s); }
    static void brancher(IEventBus jeu) { jeu.addListener(Apparitions::dessin); jeu.addListener(Apparitions::ecouter); jeu.addListener((ClientTickEvent.Post e) -> { if (!mc().isPaused()) UNES.values().forEach(Une::tic); }); jeu.addListener((ClientPlayerNetworkEvent.LoggingOut e) -> { if (!UNES.isEmpty()) vider(); }); }
    private Apparitions() {}
}
