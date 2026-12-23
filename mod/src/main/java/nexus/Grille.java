package nexus;

import java.util.*;
import net.minecraft.core.*;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.*;

/** Où un bion se poserait. Le fantôme calcule, le joueur envoie exactement ce qu'il a vu, le serveur vérifie avec `possible`. */
public final class Grille {
    /** clip : ses connecteurs s'emboîtent dans ceux de ce qu'on vise ; la molette le tourne alors autour de cet axe. */
    public record Cible(BlockPos pos, Pose pose, Direction sur, boolean ok, boolean clip) { Cible(BlockPos pos, Pose pose, Direction sur, boolean ok) { this(pos, pose, sur, ok, false); } }

    /** @param fin accroupi : pas de 16 mm au lieu de 32 (128 pour un cubion), sans aimant */
    public static Cible viser(Level monde, BlockHitResult hit, Vec3 regard, Player j, ItemStack s, boolean fin) {
        var b = ((BionItem) s.getItem()).bion(s);
        Direction n = hit.getDirection(); Vec3 h = hit.getLocation(); BlockPos pos = hit.getBlockPos();
        int[] zone = {0, 0, 0, Pose.N, Pose.N, Pose.N};
        CadreBE la = monde.getBlockEntity(pos) instanceof CadreBE c ? c : null;
        Posee touche = la == null ? null : la.vise(h.subtract(Vec3.atLowerCornerOf(pos)), true);
        boolean dansUneCage = false;
        // une prise et une accroche du même type : la pièce se monte exactement à sa place
        if (!b.montage().prises().isEmpty()) {
            BlockPos ou = BlockPos.containing(h.add(Vec3.atLowerCornerOf(n.getNormal()).scale(1e-3)));
            for (BlockPos q : ou.equals(pos) ? List.of(pos) : List.of(pos, ou)) if (monde.getBlockEntity(q) instanceof CadreBE c) { Pose p = Montage.viser(c.poses(), b, h.subtract(Vec3.atLowerCornerOf(q)), regard, tour(s)); if (p != null) return new Cible(q, p, n, possible(monde, q, p, j, s)); }
        }
        if (touche != null && touche.pose.cubion()) {
            Pose cage = touche.pose;
            if (b.plaque()) {
                // une face de cubion se clipse sur le côté visé de la cage
                Pose p = plaque(b, cage, n, tour(s));
                if (la.libre(p)) return new Cible(pos, p, n, possible(monde, pos, p, j, s));
            } else if (b.max() < Pose.CUBION) {
                // un petit bion va dans la cage, contre ce qu'on voit au fond
                Vec3 o = Vec3.atLowerCornerOf(pos), a = h.subtract(o).add(regard.scale(1e-4)), z = a.add(regard.scale(0.5));
                Vec3 fond = null; Direction cote = n; double dm = 9; Posee devant = null;
                for (Posee q : la.poses()) if (cage.contient(q.pose)) {
                    var r = AABB.clip(List.of(q.pose.boite()), a, z, BlockPos.ZERO);
                    if (r != null && r.getLocation().distanceToSqr(a) < dm) { dm = r.getLocation().distanceToSqr(a); fond = r.getLocation(); cote = r.getDirection(); devant = q; }
                }
                if (fond == null) {
                    double t = 9; AABB k = cage.boite();
                    for (Direction.Axis x : Direction.Axis.values()) {
                        double v = regard.get(x); if (Math.abs(v) < 1e-6) continue;
                        double u = ((v > 0 ? k.max(x) : k.min(x)) - a.get(x)) / v;
                        if (u < t) { t = u; cote = Direction.fromAxisAndDirection(x, v > 0 ? Direction.AxisDirection.NEGATIVE : Direction.AxisDirection.POSITIVE); }
                    }
                    fond = a.add(regard.scale(t));
                }
                h = fond.add(o); n = cote; dansUneCage = true; Cible k = clipser(monde, pos, devant == null ? touche : devant, h, n, devant == null, b, j, s, fin); if (k != null && cage.contient(k.pose)) return k;
                zone = new int[]{cage.x(), cage.y(), cage.z(), cage.x() + 8, cage.y() + 8, cage.z() + 8};
            }
        }
        if (!dansUneCage) {
            if (touche != null) { Cible k = clipser(monde, pos, touche, h, n, false, b, j, s, fin); if (k != null) return k; }
            BlockPos ou = BlockPos.containing(h.add(Vec3.atLowerCornerOf(n.getNormal()).scale(1e-3)));
            if (!ou.equals(pos)) { pos = ou; la = monde.getBlockEntity(pos) instanceof CadreBE c ? c : null; }
        }
        int rot = b.plaque() ? Rot.composer(aPlat(n, j.getDirection()), Rot.de(Direction.NORTH) + tour(s)) : orientation(s, j);
        Pose p = new Pose(b.id(), 0, 0, 0, rot);
        int[] c = new int[3], g = new int[3]; double[] brut = new double[3];
        for (Direction.Axis a : Direction.Axis.values()) {
            int i = a.ordinal(), d = p.dim(a); double v = (h.get(a) - pos.get(a)) * Pose.N;
            if (a == n.getAxis()) { brut[i] = c[i] = g[i] = n.getAxisDirection() == Direction.AxisDirection.POSITIVE ? Mth.ceil(v - 0.02) : Mth.floor(v + 0.02) - d; }
            else { brut[i] = v - d / 2.0; int pas = fin ? 1 : d >= Pose.CUBION ? Pose.CUBION : 2; c[i] = g[i] = (int) Math.round((brut[i] - zone[i]) / pas) * pas + zone[i]; }
            brut[i] = Mth.clamp(brut[i], zone[i], zone[i + 3] - d); c[i] = g[i] = Mth.clamp(c[i], zone[i], zone[i + 3] - d);
        }
        if (!fin && la != null) for (Direction.Axis a : Direction.Axis.values()) if (a != n.getAxis()) c[a.ordinal()] = aimant(la, p, brut, c, a, n, zone);
        p = new Pose(b.id(), c[0], c[1], c[2], rot);
        // l'aimant a visé trop juste : la grille simple passe peut-être
        if (la != null && !la.libre(p)) { Pose q = new Pose(b.id(), g[0], g[1], g[2], rot); if (la.libre(q)) p = q; }
        if (!fin && la != null) { var a = Connecteur.appeler(pos, la.poses(), p, Monture.reglage(s)); if (a != null && possible(monde, a.pos(), a.pose(), j, s)) return new Cible(a.pos(), a.pose(), n, true, true); }
        return new Cible(pos, p, n, possible(monde, pos, p, j, s));
    }
    /** Un connecteur en face d'un connecteur : la pièce s'aligne seule. Elle garde le sens choisi parmi les quatre. */
    private static Cible clipser(Level monde, BlockPos pos, Posee sur, Vec3 h, Direction n, boolean dedans, Catalogue.Bion b, Player j, ItemStack s, boolean fin) {
        Vec3 a = h.subtract(Vec3.atLowerCornerOf(pos)).scale(1024); int rot = b.plaque() ? Rot.composer(aPlat(n, j.getDirection()), Rot.de(Direction.NORTH) + tour(s)) : orientation(s, j);
        var c = Connecteur.viser(pos, sur, new double[]{a.x, a.y, a.z}, n, dedans, b, Monture.reglage(s), rot, fin); return c != null && possible(monde, c.pos(), c.pose(), j, s) ? new Cible(c.pos(), c.pose(), n, true, true) : null;
    }
    /** Attiré par les voisins : bord contre bord, ou aligné. */
    private static int aimant(CadreBE la, Pose p, double[] brut, int[] c, Direction.Axis a, Direction n, int[] zone) {
        int i = a.ordinal(), d = p.dim(a), mieux = c[i]; double dm = Math.max(2, d / 2.0) + 0.01;
        for (Posee o : la.poses()) {
            boolean pres = true;
            for (Direction.Axis k : Direction.Axis.values()) if (k != a) { double u = brut[k.ordinal()]; pres &= u < o.pose.max(k) + 2 && o.pose.min(k) < u + p.dim(k) + 2; }
            if (!pres) continue;
            int u = o.pose.min(a), v = o.pose.max(a);
            for (int k : new int[]{u - d, v, u, v - d}) { double e = Math.abs(k - brut[i]); if (e < dm && k >= zone[i] && k + d <= zone[i + 3]) { dm = e; mieux = k; } }
        }
        return mieux;
    }
    /** Le serveur ne croit personne : place libre, bloc remplaçable, personne dedans. */
    static boolean possible(Level l, BlockPos pos, Pose p, Player j, ItemStack s) {
        if (!p.valide() || !l.isInWorldBounds(pos) || !l.isLoaded(pos) || !l.mayInteract(j, pos)) return false;
        List<Posee> tout = Paquet.ouvrir(p, Paquet.de(s)); boolean vissee = l.getBlockEntity(pos) instanceof CadreBE b && p.montee() && Montage.prevue(b.poses(), p); if (p.montee() && !vissee && !Connecteur.prevu(l, pos, p, Monture.reglage(s))) return false;
        if (l.getBlockEntity(pos) instanceof CadreBE b) { if (b.poses().size() + tout.size() > CadreBE.POSES_MAX) return false; for (Posee q : tout) if (!b.libre(q.pose)) return false; if (!vissee) for (Posee o : b.poses()) if (Connecteur.mord(p, o.pose)) return false; }
        else if (!l.getBlockState(pos).canBeReplaced() || !l.getFluidState(pos).isEmpty()) return false;
        return l.getEntitiesOfClass(LivingEntity.class, p.boite().move(pos).deflate(1e-3), e -> e.isAlive() && !e.isSpectator()).isEmpty();
    }
    static Pose plaque(Catalogue.Bion b, Pose cage, Direction n, int tour) {
        int rot = Rot.composer(Rot.de(n), Rot.de(Direction.NORTH) + tour); Pose p = new Pose(b.id(), 0, 0, 0, rot);
        int[] c = new int[3];
        for (Direction.Axis a : Direction.Axis.values()) c[a.ordinal()] = a == n.getAxis() && n.getAxisDirection() == Direction.AxisDirection.POSITIVE ? cage.max(a) - p.dim(a) : cage.min(a) + (a == n.getAxis() ? 0 : (Pose.CUBION - p.dim(a)) / 2);
        return p.bouger(c[0], c[1], c[2]);
    }
    /** Une face posée à plat : son dessin vers l'extérieur, son haut loin du joueur. */
    private static int aPlat(Direction n, Direction joueur) {
        int r = Rot.de(n);
        if (n.getAxis() != Direction.Axis.Y) return r;
        for (int t = 0; t < 4; t++) { var v = Rot.q(r + t).transform(new org.joml.Vector3f(0, 1, 0)); if (Direction.getNearest(v.x, v.y, v.z) == joueur) return r + t; }
        return r;
    }
    public static int tour(ItemStack s) { Integer r = s.get(Registre.ROT.get()); return r == null ? 0 : r & 3; }
    /** Vers le joueur, ou comme il l'a tourné. */
    public static int orientation(ItemStack s, Player j) { Integer r = s.get(Registre.ROT.get()); return r != null && Rot.bon(r) ? r : Rot.de(j.getDirection().getOpposite()); }
    private Grille() {}
}
