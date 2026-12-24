package nexus;

import java.util.*;
import net.minecraft.core.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.*;
import net.minecraft.world.phys.Vec3;

/**
 * Deux faces d'amarrage face à face : l'engin se cale au millimètre, puis courant et données passent de l'une à l'autre, comme par des connecteurs.
 * Ni mâle ni femelle. Il lâche dès qu'on lui demande de bouger. Marche aussi au sol : un robot à roues se gare contre sa station.
 */
final class Amarrage {
    /** Le geste qu'une pièce attend de ce qu'on lui tend (Catalogue.Bion.accueil) : une face d'amarrage. */ static final int PORT = 12; private static final String CLE = "am"; private static final Direction[] COTES = Direction.values();
    static boolean port(Pose p) { return p.bion() != null && p.bion().accueil() == PORT; }
    static boolean pris(Posee p) { return p.reglage.getBoolean(CLE); }
    /** L'autre est-il devant le nez de ce port ? d : il est dans le bloc de ce côté ; null : dans le même. */
    static boolean devant(Pose p, Pose o, Direction d) { if (!port(p)) return false; Direction v = p.dir(); if (d != null) return d == v; var a = v.getAxis(); return v.getAxisDirection() == Direction.AxisDirection.POSITIVE ? o.min(a) >= p.max(a) : o.max(a) <= p.min(a); }
    /** null : ce n'est pas l'affaire d'un port. Sinon : reliés, seulement si les deux se tiennent. */
    static Boolean lies(Posee a, Posee b, Direction d) { if (!devant(a.pose, b.pose, d) && !devant(b.pose, a.pose, d == null ? null : d.getOpposite())) return null; return port(a.pose) && port(b.pose) && a.pose.dir() == b.pose.dir().getOpposite() && pris(a) && pris(b); }

    /** Celui qui tient ce port, dans le bloc d'à côté ; null : personne. */
    private static CadreBE.Noeud autre(CadreBE b, Posee p) {
        Direction d = p.pose.dir(); BlockPos q = b.getBlockPos().relative(d); if (!b.getLevel().isLoaded(q) || !(b.getLevel().getBlockEntity(q) instanceof CadreBE o)) return null;
        for (Posee x : o.poses()) if (port(x.pose) && x.pose.dir() == d.getOpposite() && p.pose.touche(x.pose, d, Pose.N)) return new CadreBE.Noeud(o, x); return null;
    }
    /** Est-il amarré ? Un port dont le voisin a disparu ne tient plus rien. */
    static boolean tenu(CadreBE b) { boolean un = false; for (Posee p : b.poses()) if (port(p.pose) && pris(p)) { var o = autre(b, p); if (o != null && pris(o.p())) un = true; else p.reglage.remove(CLE); } return un; }
    static boolean lacher(CadreBE b) {
        boolean un = false; for (Posee p : List.copyOf(b.poses())) if (port(p.pose) && pris(p)) { var o = autre(b, p); p.reglage.remove(CLE); un = true; if (o != null) { o.p().reglage.remove(CLE); o.be().change(); } }
        if (un) { b.change(); son(b, .7f); } return un;
    }
    private static void son(CadreBE b, float ton) { b.getLevel().playSound(null, b.getBlockPos(), SoundEvents.IRON_TRAPDOOR_CLOSE, SoundSource.BLOCKS, .6f, ton); }

    /** À l'arrêt, un port libre en face d'un des siens : il s'y cale. au sol, seulement s'ils sont à la même hauteur. */
    static boolean chercher(Robot.R r, CadreBE b, Robot.Forme f, long t) {
        ServerLevel l = r.l; for (Posee p : b.poses()) if (port(p.pose) && !pris(p)) {
            Direction d = p.pose.dir(); BlockPos q = r.pos.relative(d); if (!l.isLoaded(q) || !(l.getBlockEntity(q) instanceof CadreBE o)) continue;
            for (Posee x : o.poses()) { if (!port(x.pose) || pris(x) || x.pose.dir() != d.getOpposite()) continue; var a = d.getAxis(); boolean plus = d.getAxisDirection() == Direction.AxisDirection.POSITIVE;
                // l'autre est un engin libre, au milieu de son bloc : c'est lui qui vient d'abord au bord
                if (plus ? x.pose.min(a) != 0 : x.pose.max(a) != Pose.N) { if (Robot.de(o) instanceof Robot.R v && !v.ordre() && v.elan == null && v.attend <= t && !tenu(o)) { int[] k = {0, 0, 0}; k[a.ordinal()] = plus ? -x.pose.min(a) : Pose.N - x.pose.max(a); if (Robot.caler(v, o, k, t)) return true; } continue; }
                int[] k = new int[3]; for (var e : Direction.Axis.values()) k[e.ordinal()] = e == a ? plus ? Pose.N - p.pose.max(a) : -p.pose.min(a) : x.pose.min(e) - p.pose.min(e); if (!f.vole() && k[1] != 0) { r.mot = "Le port d'en face n'est pas à sa hauteur"; continue; }
                if (k[0] != 0 || k[1] != 0 || k[2] != 0) { if (Robot.caler(r, b, k, t)) return true; r.mot = "Quelque chose dépasse devant son port"; continue; }
                p.reglage.putBoolean(CLE, true); x.reglage.putBoolean(CLE, true); o.change(); b.change(); son(b, 1.5f); Vec3 m = Vec3.atCenterOf(r.pos).add(Vec3.atLowerCornerOf(d.getNormal()).scale(.5)); l.sendParticles(net.minecraft.core.particles.ParticleTypes.ELECTRIC_SPARK, m.x, m.y, m.z, 8, .08, .08, .08, .02); return true;
            }
        } return false;
    }
    private Amarrage() {}
}
