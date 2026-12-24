package nexus;

import io.netty.buffer.ByteBuf;
import net.minecraft.core.Direction;
import net.minecraft.nbt.*;
import net.minecraft.network.codec.*;
import net.minecraft.world.phys.AABB;

/** Un bion posé dans un bloc : sa première case sur la grille 64x64x64 (une case = 16 mm, un bloc = 1024 mm) et son orientation (Rot). */
public final class Pose {
    public static final int N = 64, CUBION = 8;
static final StreamCodec<ByteBuf, Pose> C = StreamCodec.of((b, p) -> { ByteBufCodecs.stringUtf8(128).encode(b, p.id); for (int v : p.exacte ? new int[]{p.mm[0], p.mm[1], p.mm[2], p.rot | 32} : new int[]{p.x, p.y, p.z, p.rot}) ByteBufCodecs.VAR_INT.encode(b, v); },
        b -> { String i = ByteBufCodecs.stringUtf8(128).decode(b); int x = ByteBufCodecs.VAR_INT.decode(b), y = ByteBufCodecs.VAR_INT.decode(b), z = ByteBufCodecs.VAR_INT.decode(b), r = ByteBufCodecs.VAR_INT.decode(b); return (r & 32) != 0 ? exacte(i, x, y, z, r & 31) : new Pose(i, x, y, z, r); });
    private static final Direction[] COTES = Direction.values(); private static final Direction.Axis[] AXES = Direction.Axis.values();
    private final String id; private final int x, y, z, rot;
    /** Bornes calculées une fois : on les compare des milliers de fois quand un signal traverse un mur de cubions. */
    private final int[] max = new int[3]; /** Sa pièce est connue, ses bornes aussi. Une pose lue avant la liste des pièces (juste après une connexion) se mesure à la première question. */ private volatile boolean su;
    /** Bornes en mm (16 par case). Une pièce montée sur une accroche est placée au mm près, sans suivre les cases. */
    private final int[] mm = new int[3], mmMax = new int[3];
    private boolean cage; private final boolean exacte;

    public Pose(String id, int x, int y, int z, int rot) { this(id, x, y, z, rot, null); }
    public static Pose exacte(String id, int mx, int my, int mz, int rot) { return new Pose(id, Math.floorDiv(mx, 16), Math.floorDiv(my, 16), Math.floorDiv(mz, 16), rot, new int[]{mx, my, mz}); }
    private Pose(String id, int x, int y, int z, int rot, int[] coin) {
        this.id = id; this.x = x; this.y = y; this.z = z; this.rot = rot; exacte = coin != null; if (exacte) System.arraycopy(coin, 0, mm, 0, 3); mesurer();
    }
    private void mesurer() {
        var b = Catalogue.bion(id); if (b == null && !id.equals("cubion")) return; cage = id.equals("cubion") || b != null && b.creux();
        if (b == null || !Rot.bon(rot)) { su = b != null; return; }
        int[] d = b.cases(), t = b.enMm();
        for (Direction.Axis a : AXES) {
            int i = a.ordinal(); if (exacte) { mmMax[i] = mm[i] + Rot.dim(rot, t, a); max[i] = Math.ceilDiv(mmMax[i], 16); } else { max[i] = min(a) + Rot.dim(rot, d, a); mm[i] = min(a) * 16; mmMax[i] = max[i] * 16; }
        }
        // une face n'occupe que son épaisseur, contre le côté qu'elle ferme : derrière elle, la place est libre
        if (!exacte && b.plaque()) { Direction v = dir(); int i = v.getAxis().ordinal(); if (v.getAxisDirection() == Direction.AxisDirection.POSITIVE) mm[i] = mmMax[i] - b.ep(); else mmMax[i] = mm[i] + b.ep(); }
        su = true;
    }
    private int[] su(int[] l) { if (!su) mesurer(); return l; }
    public boolean montee() { return exacte; }
    public int mm(Direction.Axis a) { return su(mm)[a.ordinal()]; }
    public int mmMax(Direction.Axis a) { return su(mmMax)[a.ordinal()]; }
    /** Un cubion entier, à ranger librement (pas une demi-frame). */
    public boolean cubion() { return id.equals("cubion"); }
    public String id() { return id; }
    public int x() { return x; }
    public int y() { return y; }
    public int z() { return z; }
    public int rot() { return rot; }
    @Override public boolean equals(Object o) { return o instanceof Pose p && p.x == x && p.y == y && p.z == z && p.rot == rot && p.exacte == exacte && (!exacte || java.util.Arrays.equals(p.mm, mm)) && p.id.equals(id); }
    @Override public int hashCode() { return ((x * 64 + y) * 64 + z) * 24 + rot + id.hashCode() * 31; }
    @Override public String toString() { return id + " " + x + " " + y + " " + z + " r" + rot; }

    public Catalogue.Bion bion() { return Catalogue.bion(id); }
    public Direction dir() { return Rot.dir(rot); }
    /** Une cage de cubion : on peut mettre des choses dedans. */
    public boolean cage() { if (!su) mesurer(); return cage; }
    public int dim(Direction.Axis a) { return max(a) - min(a); }
    public int min(Direction.Axis a) { return a.choose(x, y, z); }
    public int max(Direction.Axis a) { return su(max)[a.ordinal()]; }
    public int volume() { su(max); return (max[0] - x) * (max[1] - y) * (max[2] - z); }
    public boolean valide() {
        var b = bion();
        if (b == null || !b.surGrille() || !Rot.bon(rot)) return false;
        for (Direction.Axis a : AXES) if (min(a) < 0 || max(a) > N) return false;
        return true;
    }
    public boolean contient(Pose o) {
        if (!cage() || o.volume() >= volume()) return false;
        for (Direction.Axis a : AXES) if (o.mm(a) < mm(a) || o.mmMax(a) > mmMax(a)) return false;
        return true;
    }
    private boolean croise(Pose o) {
        for (Direction.Axis a : AXES) if (min(a) >= o.max(a) || o.min(a) >= max(a)) return false;
        return true;
    }
    /** Les deux prennent la même place (être rangé dans une cage ne compte pas). */
    public boolean gene(Pose o) {
        if (!exacte && !o.exacte) return croise(o) && !contient(o) && !o.contient(this) && !(arete(o) && o.arete(this));
        if (cage() || o.cage()) return cage() && o.cage() && au(o) ;
        // des pièces montées s'emboîtent (dents, biseaux) : elles se gênent si le milieu de l'une est dans l'autre
        return au(o) || o.au(this);
    }
    /** Deux faces d'un même cubion se partagent leur arête : on peut garnir ses six côtés. Vrai si celle-ci est au bord de l'autre, de son côté à elle. */
    private boolean arete(Pose o) { if (bion() == null || o.bion() == null || !bion().plaque() || !o.bion().plaque()) return false; Direction d = dir(); Direction.Axis a = d.getAxis(); return a != o.dir().getAxis() && (d.getAxisDirection() == Direction.AxisDirection.POSITIVE ? max(a) == o.max(a) : min(a) == o.min(a)); }
    private boolean au(Pose o) { for (Direction.Axis a : AXES) { int c = o.mm(a) + o.mmMax(a); if (c <= 2 * mm(a) || c >= 2 * mmMax(a)) return false; } return true; }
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
        if (exacte && su(mm) != null) return new AABB(mm[0] / 1024.0, mm[1] / 1024.0, mm[2] / 1024.0, mmMax[0] / 1024.0, mmMax[1] / 1024.0, mmMax[2] / 1024.0);
        double k = N;
        return new AABB(x / k, y / k, z / k, max(Direction.Axis.X) / k, max(Direction.Axis.Y) / k, max(Direction.Axis.Z) / k);
    }
    public Pose bouger(int dx, int dy, int dz) { return exacte ? exacte(id, mm[0] + 16 * dx, mm[1] + 16 * dy, mm[2] + 16 * dz, rot) : new Pose(id, x + dx, y + dy, z + dz, rot); }
}
