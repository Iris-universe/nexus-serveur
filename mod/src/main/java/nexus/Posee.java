package nexus;

import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;

/** Une pose et ce qu'elle est en train de faire. `reglage` : ce qui la suit quand on la reprend (dessin, charge…). */
public final class Posee {
    public final Pose pose;
    /** Allumée (la seule chose que le client a besoin de savoir). */
    public boolean on;
    boolean bascule;
    long jusqua;
    public CompoundTag reglage = new CompoundTag();
    int groupe;
    /** Posée avant les connecteurs : elle reste reliée à ses voisines du même temps, comme avant. */
    boolean ancien;
    /** Posée avant la plaque : ses connecteurs s'accouplaient à tous ceux du même temps. */
    boolean mixte;
    /** Un bion inventé dit lui-même si sa lumière brille : 0 = pas un bion inventé (elle suit `on`), 1 = éteinte, 2 = allumée. */
    byte vue;
    /** Pour son programme (Programme) : il est en train d'émettre ; sourd jusque-là ; pas faits dans cette seconde ; prochaine note permise. */
    boolean emet; long entendu, recu, seconde, note; int pas; /** Un contrôle : quand on l'a touché en dernier. */ long presse;
    /** Ce qu'on voit briller. */
    public boolean brille() { return vue == 0 ? on && Programme.de(pose.id()) == null : vue == 2; }

    public Posee(Pose p) { pose = p; }
    public Posee(Pose p, CompoundTag r) { pose = p; reglage = r.copy(); }
    public CompoundTag ecrire() {
        CompoundTag t = new CompoundTag();
        t.putString("id", pose.id()); if (pose.montee()) t.putIntArray("mm", new int[]{pose.mm(Direction.Axis.X), pose.mm(Direction.Axis.Y), pose.mm(Direction.Axis.Z), pose.rot()}); else t.putByteArray("c", new byte[]{(byte) pose.x(), (byte) pose.y(), (byte) pose.z(), (byte) pose.rot()});
        if (vue == 0 && Programme.de(pose.id()) != null) vue = Programme.repos(pose.id()); if (vue != 0) t.putByte("v", vue);
        if (on) t.putBoolean("on", true);
        if (bascule) t.putBoolean("b", true);
        if (ancien) t.putBoolean("a", true); if (mixte) t.putBoolean("m", true);
        if (jusqua > 0) t.putLong("j", jusqua);
        if (!reglage.isEmpty()) t.put("r", reglage.copy()); // le réseau et le disque lisent ce paquet plus tard, sur un autre fil, pendant que la pièce continue de changer
        return t;
    }
    public static Posee de(CompoundTag t) { return lire(t); }
    /** null si le bion n'existe plus dans le catalogue ou si la donnée est abîmée. */
    static Posee lire(CompoundTag t) {
        String id = t.getString("id"); byte[] c = t.getByteArray("c"), v = t.getByteArray("p");
        Pose p; int[] m = t.getIntArray("mm");
        if (m.length == 4) p = Pose.exacte(id, m[0], m[1], m[2], m[3]);
        else if (c.length == 4) p = new Pose(id, c[0], c[1], c[2], c[3]);
        // version 0.1 : un cubion remplissait le bloc. Il garde sa forme, à sa vraie taille, au milieu du bloc
        else if (v.length == 4) p = new Pose(id, v[0] + 28, v[1], v[2] + 28, Rot.de(Direction.from3DDataValue(v[3])));
        else return null;
        if (!p.valide()) return null;
        Posee o = new Posee(p, t.getCompound("r")); o.vue = t.getByte("v"); o.ancien = t.getBoolean("a"); o.mixte = t.getBoolean("m"); o.on = t.getBoolean("on"); o.bascule = t.getBoolean("b"); o.jusqua = t.getLong("j");
        return o;
    }
}
