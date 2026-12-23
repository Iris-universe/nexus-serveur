package nexus;

import com.google.gson.JsonObject;
import io.netty.buffer.ByteBuf;
import java.util.*;
import net.minecraft.core.*;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.*;
import net.minecraft.world.phys.shapes.*;

/**
 * Projeter une image sur les vraies surfaces : d'où part la lumière, ce qui l'arrête, et ce qu'on en voit. Rien n'est posé dans le monde, rien ne flotte.
 * Une pièce le devient avec `"machine": {"projecteur": {"ouverture": 40, "portee": 8, "lumens": 20}}`. Le dessin est chez le joueur (client/Projecteurs) ; ici, ce que les deux côtés savent calculer.
 * Une image se repère par (s, t) : -1 à 1 dans le cadre, s vers la droite de celui qui regarde dans le sens de la lumière, t vers le haut.
 */
public final class Projection {
    /** @param tan demi-largeur de l'image à un bloc de l'objectif @param portee en blocs @param lumens la lumière d'un vrai projecteur */
    public record Lampe(float tan, float portee, float lumens) {
        static Lampe lire(JsonObject machine) {
            if (!machine.has("projecteur")) return null; JsonObject o = machine.getAsJsonObject("projecteur");
            return new Lampe((float) Math.tan(Math.toRadians(borne(o, "ouverture", 40, 5, 100) / 2)), (float) borne(o, "portee", 8, 1, 16), (float) borne(o, "lumens", 20, 1, 10_000));
        }
        private static double borne(JsonObject o, String k, double d, double min, double max) { double v = o.has(k) ? o.get(k).getAsDouble() : d; if (!(v >= min && v <= max)) throw new IllegalStateException("projecteur : " + k + " de " + min + " à " + max); return v; }
        static void ecrire(ByteBuf b, Lampe l) { b.writeBoolean(l != null); if (l != null) b.writeFloat(l.tan).writeFloat(l.portee).writeFloat(l.lumens); }
        static Lampe lire(ByteBuf b) { return b.readBoolean() ? new Lampe(borne(b.readFloat(), .01f, 2), borne(b.readFloat(), 1, 16), borne(b.readFloat(), 1, 10_000)) : null; }
        private static float borne(float v, float min, float max) { return v >= min ? Math.min(v, max) : min; }
        public static Lampe de(Pose p) { var b = p.bion(); return b == null ? null : b.lampe(); }
    }
    /** L'objectif, son axe, la droite et le haut de l'image. */
    public record Foyer(Vec3 o, Vec3 d, Vec3 u, Vec3 v, Lampe l) {
        public Vec3 rayon(double s, double t) { return d.add(u.scale(s * l.tan)).add(v.scale(t * l.tan)); }
        /** Ce point dans l'image, et sa profondeur devant l'objectif ; null : derrière. */
        public double[] voir(Vec3 p) { Vec3 q = p.subtract(o); double z = q.dot(d); return z < .02 ? null : new double[]{q.dot(u) / (z * l.tan), q.dot(v) / (z * l.tan), z}; }
    }
    /** Un projecteur : posé dans un bloc, ou dans un cubion sur tuyau (`entite` ; 0 : posé). */
    public record Source(BlockPos pos, Pose pose, int entite) {}

    private static final double DEVANT = .002;
    private static Foyer foyer(Vec3 milieu, org.joml.Quaternionf r, Pose q, Lampe l) {
        Vec3 d = vers(r, 0, 0, -1), e = d.scale((q.mmMax(q.dir().getAxis()) - q.mm(q.dir().getAxis())) / 2048. + DEVANT); return new Foyer(milieu.add(e), d, vers(r, 1, 0, 0), vers(r, 0, 1, 0), l);
    }
    private static Vec3 vers(org.joml.Quaternionf r, float x, float y, float z) { var v = r.transform(new org.joml.Vector3f(x, y, z)); return new Vec3(v.x, v.y, v.z).normalize(); }
    /** null : cette pièce ne projette pas. */
    public static Foyer de(BlockPos p, Pose q) {
        Lampe l = Lampe.de(q); if (l == null) return null; var X = Direction.Axis.values(); double[] c = new double[3]; for (int i = 0; i < 3; i++) c[i] = (q.mm(X[i]) + q.mmMax(X[i])) / 2048.;
        return foyer(Vec3.atLowerCornerOf(p).add(c[0], c[1], c[2]), Rot.q(q.rot()), q, l);
    }
    /** Dans un cubion sur tuyau, à cet angle et à cet endroit. */
    public static Foyer de(CubionTuyau t, Pose q, float angle, Vec3 ou) { Lampe l = Lampe.de(q); return l == null ? null : foyer(t.milieu(q, angle).subtract(t.position()).add(ou), t.tournee(angle).mul(Rot.q(q.rot())), q, l); }
    /** Ses projecteurs éclairent-ils ? Il porte son courant : une face batterie. */
    public static boolean allume(CubionTuyau t, Posee p) { if (Lampe.de(p.pose) == null || eteint(p)) return false; for (Posee x : t.contenu()) if (x.pose.id().equals("face_batterie")) return true; return false; }
    static boolean eteint(Posee p) { return p.reglage.getBoolean("arret"); }

    // --- ce qui arrête la lumière ----------------------------------------------------------------------------------------------------------
    /** La forme qui reçoit l'image dans ce bloc. Le verre, l'eau, l'herbe et les portes ouvertes sur ailleurs la laissent passer. */
    public static VoxelShape forme(BlockGetter l, BlockPos p, BlockState s) {
        if (s.isAir()) return Shapes.empty(); if (s.getBlock() instanceof CadreBlock && !(s.getBlock() instanceof AnneauBlock)) return l.getBlockEntity(p) instanceof CadreBE b ? b.forme(false) : Shapes.empty();
        if (s.getBlock() instanceof TransparentBlock || s.is(net.neoforged.neoforge.common.Tags.Blocks.GLASS_PANES) || s.getRenderShape() == RenderShape.INVISIBLE) return Shapes.empty();
        return s.getCollisionShape(l, p).isEmpty() && !(s.getBlock() instanceof SnowLayerBlock) ? Shapes.empty() : s.getShape(l, p);
    }
    record Touche(Vec3 p, Direction cote, double loin) {}
    /** Le premier endroit éclairé dans cette direction ; null : la lumière se perd. */
    static Touche rayon(Level l, Vec3 a, Vec3 vers, double portee) {
        Vec3 b = a.add(vers.normalize().scale(portee)); BlockHitResult h = BlockGetter.traverseBlocks(a, b, l, (w, p) -> { if (!w.isLoaded(p)) return BlockHitResult.miss(a, Direction.UP, p); VoxelShape f = forme(w, p, w.getBlockState(p)); return f.isEmpty() ? null : f.clip(a, b, p); }, w -> null);
        return h == null || h.getType() == HitResult.Type.MISS || h.isInside() ? null : new Touche(h.getLocation(), h.getDirection(), h.getLocation().distanceTo(a));
    }

    // --- ce qu'on en voit --------------------------------------------------------------------------------------------------------------------
    /** La lumière qu'il y a déjà, en lux à la louche : torches et ciel de 0 à 15, jour de 0 à 1. En plein soleil, 6000. */
    public static double ambiance(double bloc, double ciel, double jour) { return .4 * Math.pow(1.45, bloc) + (ciel > 0 ? .4 * Math.pow(1.9, ciel) * jour * jour * jour : 0); }
    /** Les lux du projecteur à cette profondeur. `biais` : 1 de face, 0 rasant. */
    static double lux(Lampe l, double z, double biais) { return l.lumens / (4 * l.tan * l.tan * z * z) * biais; }
    /** De 0 (noyée) à 1 (nette). */
    static double contraste(double lux, double ambiance) { return Math.sqrt(lux / (lux + ambiance)); }

    // --- un terrain -----------------------------------------------------------------------------------------------------------------------------
    /** Ce que le joueur doit savoir du terrain : son étendue dans l'image du premier projecteur, et les autres qui l'agrandissent. */
    public record Vue(float s0, float s1, float t0, float t1, List<Source> autres) {
        static final Vue RIEN = new Vue(0, 0, 0, 0, List.of());
        public double s(double x) { return s0 + (s1 - s0) * x / 1000; }
        public double t(double y) { return t1 - (t1 - t0) * y / 1000; }
    }
    /**
     * Les surfaces éclairées par un projecteur, et par ceux qui le recouvrent : un seul terrain, repéré dans l'image du premier. Un endroit compte s'il est vu du premier et éclairé par l'un d'eux :
     * une image n'y est donc jamais deux fois. Côté serveur, pour qui s'y promène.
     */
    static final class Terrain {
        static final int N = 17, AUTRES = 7; /** L'image garde un peu de place autour d'elle ; un voisin l'étend jusque-là. */ static final double MARGE = .28, LOIN = 4;
        final Level l; final Foyer chef; final List<Source> autres = new ArrayList<>(); private final List<Foyer> foyers = new ArrayList<>(); final Vue vue; private final Touche[] grille = new Touche[N * N]; final boolean vide;
        Terrain(Level l, Foyer chef, Map<Source, Foyer> voisins) {
            this.l = l; this.chef = chef; foyers.add(chef); double[] b = {-1, 1, -1, 1}; Map<Source, Foyer> reste = new LinkedHashMap<>(voisins); boolean encore = true;
            while (encore && autres.size() < AUTRES) { encore = false; for (var it = reste.entrySet().iterator(); it.hasNext() && autres.size() < AUTRES; ) { var e = it.next(); double[] c = joindre(e.getValue()); if (c == null) continue; it.remove(); encore = true; foyers.add(e.getValue()); autres.add(e.getKey()); b = new double[]{Math.min(b[0], c[0]), Math.max(b[1], c[1]), Math.min(b[2], c[2]), Math.max(b[3], c[3])}; } }
            vue = new Vue((float) (b[0] + MARGE), (float) (b[1] - MARGE), (float) (b[2] + MARGE), (float) (b[3] - MARGE), List.copyOf(autres)); boolean un = false;
            for (int i = 0; i < N * N; i++) un |= (grille[i] = eclaire(i % N * 1000. / (N - 1), i / N * 1000. / (N - 1))) != null; vide = !un;
        }
        /** Ce projecteur touche-t-il le terrain ? Alors jusqu'où il l'étend, dans l'image du premier. */
        private double[] joindre(Foyer f) {
            double[] b = {9, -9, 9, -9}; int communs = 0;
            for (int i = 0; i < 49; i++) {
                Touche q = rayon(l, f.o, f.rayon(i % 7 / 3. - 1, i / 7 / 3. - 1), f.l.portee); if (q == null) continue; double[] v = chef.voir(q.p); if (v == null || Math.abs(v[0]) > LOIN || Math.abs(v[1]) > LOIN || !atteint(chef, q.p)) continue;
                for (Foyer g : foyers) if (couvre(g, q.p)) { communs++; break; } b[0] = Math.min(b[0], v[0]); b[1] = Math.max(b[1], v[0]); b[2] = Math.min(b[2], v[1]); b[3] = Math.max(b[3], v[1]);
            }
            return communs < 2 ? null : b;
        }
        private boolean atteint(Foyer f, Vec3 p) { Vec3 d = p.subtract(f.o); Touche q = rayon(l, f.o, d, d.length() + .1); return q != null && q.p.distanceToSqr(p) < .0025; }
        private boolean couvre(Foyer f, Vec3 p) { double[] v = f.voir(p); return v != null && Math.abs(v[0]) <= 1 && Math.abs(v[1]) <= 1 && p.distanceTo(f.o) <= f.l.portee && atteint(f, p); }
        /** L'endroit du monde sous (x, y) ‰ du terrain, s'il est éclairé. */
        Touche eclaire(double x, double y) {
            double s = vue.s(x), t = vue.t(y); boolean dans = Math.abs(s) <= 1 && Math.abs(t) <= 1; Touche q = rayon(l, chef.o, chef.rayon(s, t), dans ? chef.l.portee : 24); if (q == null || autres.isEmpty()) return q;
            boolean la = dans; for (int i = 1; i < foyers.size() && !la; i++) la = couvre(foyers.get(i), q.p); if (!la) return null;
            // au bout d'un terrain fait de plusieurs, la place qu'il garde autour de lui quand il est seul
            double r = MARGE * .9 * chef.l.tan * chef.voir(q.p)[2]; for (Vec3 d : List.of(chef.u, chef.v)) for (int i = -1; i < 2; i += 2) { Vec3 b = q.p.add(d.scale(i * r)); boolean un = false; for (Foyer f : foyers) { double[] v = f.voir(b); un |= v != null && Math.abs(v[0]) <= 1 && Math.abs(v[1]) <= 1; } if (!un) return null; }
            return q;
        }
        /** Le bord éclairé le plus proche de cet endroit, qui ne l'est pas ; null : il l'est, ou il n'y a rien. */
        double[] rentrer(double x, double y) {
            if (vide || eclaire(x, y) != null) return null; int m = -1; double dm = 1e18, pas = 1000. / (N - 1); for (int i = 0; i < N * N; i++) if (grille[i] != null) { double d = Math.pow(i % N * pas - x, 2) + Math.pow(i / N * pas - y, 2); if (d < dm) { dm = d; m = i; } }
            double bx = m % N * pas, by = m / N * pas, f = 0, g = 1; for (int k = 0; k < 6; k++) { double h = (f + g) / 2; if (eclaire(bx + (x - bx) * h, by + (y - by) * h) != null) f = h; else g = h; } return new double[]{bx + (x - bx) * f, by + (y - by) * f};
        }
        /** L'endroit éclairé le plus près de quelqu'un, des pieds aux yeux. */
        double[] pres(AABB qui) {
            double pas = 1000. / (N - 1), dm = 1e18, mx = -1, my = -1; for (int i = 0; i < N * N; i++) if (grille[i] != null) { double d = qui.distanceToSqr(grille[i].p); if (d < dm - 1e-9) { dm = d; mx = i % N * pas; my = i / N * pas; } } if (mx < 0) return null;
            for (double k = pas / 2; k > 10; k /= 2) { double cx = mx, cy = my; for (int i = 0; i < 9; i++) if (i != 4) { double x = Math.clamp(cx + (i % 3 - 1) * k, 0, 1000), y = Math.clamp(cy + (i / 3 - 1) * k, 0, 1000); Touche q = eclaire(x, y); if (q != null) { double d = qui.distanceToSqr(q.p); if (d < dm - 1e-9) { dm = d; mx = x; my = y; } } } }
            return new double[]{mx, my};
        }
        /** Ce qu'on y voit, de 0 à 100. */
        int nettete(Touche q) { double[] v = chef.voir(q.p); if (v == null) return 0; Vec3 r = q.p.subtract(chef.o); double b = Math.abs(r.dot(Vec3.atLowerCornerOf(q.cote.getNormal()))) / v[2]; BlockPos p = BlockPos.containing(q.p.add(Vec3.atLowerCornerOf(q.cote.getNormal()).scale(.1))); return (int) Math.round(100 * contraste(lux(chef.l, v[2], b), ambiance(l.getBrightness(LightLayer.BLOCK, p), l.getBrightness(LightLayer.SKY, p), Math.max(0, 1 - l.getSkyDarken() / 11.)))); }
    }
    private Projection() {}
}
