package nexus;

import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.phys.AABB;

/** Un bion posé dans un bloc : sa case de départ sur la grille 8x8x8 et le côté qu'il regarde (ou auquel une face est collée). */
public record Pose(String id, int x, int y, int z, Direction dir) {
    public Catalogue.Bion bion() { return Catalogue.BIONS.get(id); }
    /** Dimensions en cases : un cube, ou une plaque d'une case d'épaisseur pour une face. */
    public int dim(Direction.Axis a) {
        var b = bion();
        return b.face() && dir.getAxis() == a ? 1 : b.cases();
    }
    public boolean dansLaGrille() {
        return x >= 0 && y >= 0 && z >= 0 && x + dim(Direction.Axis.X) <= 8 && y + dim(Direction.Axis.Y) <= 8 && z + dim(Direction.Axis.Z) <= 8;
    }
    public boolean touche(Pose o) {
        return x < o.x + o.dim(Direction.Axis.X) && o.x < x + dim(Direction.Axis.X)
            && y < o.y + o.dim(Direction.Axis.Y) && o.y < y + dim(Direction.Axis.Y)
            && z < o.z + o.dim(Direction.Axis.Z) && o.z < z + dim(Direction.Axis.Z);
    }
    public AABB boite() {
        return new AABB(x / 8.0, y / 8.0, z / 8.0, (x + dim(Direction.Axis.X)) / 8.0, (y + dim(Direction.Axis.Y)) / 8.0, (z + dim(Direction.Axis.Z)) / 8.0);
    }
    public CompoundTag ecrire() {
        CompoundTag t = new CompoundTag();
        t.putString("id", id); t.putByteArray("p", new byte[]{(byte) x, (byte) y, (byte) z, (byte) dir.get3DDataValue()});
        return t;
    }
    /** null si le bion n'existe plus dans le catalogue ou si la donnée est abîmée. */
    public static Pose lire(CompoundTag t) {
        byte[] p = t.getByteArray("p");
        if (p.length != 4 || !Catalogue.BIONS.containsKey(t.getString("id"))) return null;
        Pose o = new Pose(t.getString("id"), p[0], p[1], p[2], Direction.from3DDataValue(p[3]));
        return o.dansLaGrille() ? o : null;
    }
}
