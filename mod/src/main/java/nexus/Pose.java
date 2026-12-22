package nexus;

import io.netty.buffer.ByteBuf;
import net.minecraft.core.Direction;
import net.minecraft.nbt.*;
import net.minecraft.network.codec.*;
import net.minecraft.world.phys.AABB;

/** Un bion posé dans un bloc : sa première case sur la grille 64x64x64 (une case = 16 mm, un bloc = 1024 mm) et son orientation (Rot). */
public final class Pose {
    public static final int N = 64, CUBION = 8;
    static final StreamCodec<ByteBuf, Pose> C = StreamCodec.composite(ByteBufCodecs.stringUtf8(64), Pose::id, ByteBufCodecs.VAR_INT, Pose::x, ByteBufCodecs.VAR_INT, Pose::y, ByteBufCodecs.VAR_INT, Pose::z, ByteBufCodecs.VAR_INT, Pose::rot, Pose::new);
    private static final Direction[] COTES = Direction.values(); private static final Direction.Axis[] AXES = Direction.Axis.values();
    private final String id; private final int x, y, z, rot;
    /** Bornes calculées une fois : on les compare des milliers de fois quand un signal traverse un mur de cubions. */
    private final int[] max = new int[3];
    private final boolean cage;

    public Pose(String id, int x, int y, int z, int rot) {
        this.id = id; this.x = x; this.y = y; this.z = z; this.rot = rot; cage = id.equals("cubion");
        var b = Catalogue.BIONS.get(id);
        if (b != null && Rot.bon(rot)) { int[] d = b.cases(); for (Direction.Axis a : AXES) max[a.ordinal()] = min(a) + Rot.dim(rot, d, a); }
    }
    public String id() { return id; }
    public int x() { return x; }
    public int y() { return y; }
    public int z() { return z; }
    public int rot() { return rot; }
    @Override public boolean equals(Object o) { return o instanceof Pose p && p.x == x && p.y == y && p.z == z && p.rot == rot && p.id.equals(id); }
    @Override public int hashCode() { return ((x * 64 + y) * 64 + z) * 24 + rot + id.hashCode() * 31; }
    @Override public String toString() { return id + " " + x + " " + y + " " + z + " r" + rot; }

    public Catalogue.Bion bion() { return Catalogue.BIONS.get(id); }
    public Direction dir() { return Rot.dir(rot); }
    /** Une cage de cubion : on peut mettre des choses dedans. */
    public boolean cage() { return cage; }
    public int dim(Direction.Axis a) { return max[a.ordinal()] - min(a); }
    public int min(Direction.Axis a) { return a.choose(x, y, z); }
    public int max(Direction.Axis a) { return max[a.ordinal()]; }
    public int volume() { return (max[0] - x) * (max[1] - y) * (max[2] - z); }
    public boolean valide() {
        var b = bion();
        if (b == null || !b.surGrille() || !Rot.bon(rot)) return false;
        for (Direction.Axis a : AXES) if (min(a) < 0 || max(a) > N) return false;
        return true;
    }
    public boolean contient(Pose o) {
        if (!cage() || o.volume() >= volume()) return false;
        for (Direction.Axis a : AXES) if (o.min(a) < min(a) || o.max(a) > max(a)) return false;
        return true;
    }
    private boolean croise(Pose o) {
        for (Direction.Axis a : AXES) if (min(a) >= o.max(a) || o.min(a) >= max(a)) return false;
        return true;
    }
    /** Les deux prennent la même place (être rangé dans une cage ne compte pas). */
    public boolean gene(Pose o) { return croise(o) && !contient(o) && !o.contient(this); }
    /** Contact : l'un dans l'autre, ou face contre face. */
    public boolean colle(Pose o) {
        if (croise(o)) return true;
        for (Direction d : COTES) if (touche(o, d, 0)) return true;
        return false;
    }
    /** Le côté d de cette pose touche l'autre ; `saut` = décalage de l'autre quand il est dans le bloc d'à côté. */
    boolean touche(Pose o, Direction d, int saut) {
        Direction.Axis n = d.getAxis();
        boolean plus = d.getAxisDirection() == Direction.AxisDirection.POSITIVE;
        if (plus ? max(n) != o.min(n) + saut : min(n) != o.max(n) - saut) return false;
        for (Direction.Axis a : AXES) if (a != n && (min(a) >= o.max(a) || o.min(a) >= max(a))) return false;
        return true;
    }
    public AABB boite() {
        double k = N;
        return new AABB(x / k, y / k, z / k, max(Direction.Axis.X) / k, max(Direction.Axis.Y) / k, max(Direction.Axis.Z) / k);
    }
    public Pose bouger(int dx, int dy, int dz) { return new Pose(id, x + dx, y + dy, z + dz, rot); }
}
