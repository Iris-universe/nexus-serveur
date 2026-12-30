package nexus;

import com.google.gson.*;
import io.netty.buffer.ByteBuf;
import java.util.*;
import net.minecraft.core.Direction;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.world.phys.*;

/**
 * Comment une pièce se monte sur une autre, en données : ses `prises` (par où elle s'accroche) et ses `accroches` (ce qui s'accroche à elle).
 * Une prise va sur une accroche du même type, face contre face. Rien n'est propre au cubion : c'est la liste qui décide.
 * @param creux une frame : on monte des pièces dedans, elles partent avec elle
 * @param fait ce que deviennent deux exemplaires montés ensemble (deux demi-frames font un cubion), ou vide
 */
public record Montage(List<Point> accroches, List<Point> prises, boolean creux, String fait, /** Ses côtés pleins, quand elle est creuse : de la tôle, on ne prend rien au travers. */ Set<Direction> parois, /** Ou sa vraie forme, en boîtes de mm (x0, y0, z0, x1, y1, z1), quand des côtés pleins ne suffisent pas : un portable ouvert. */ List<int[]> coque) {
    Montage(List<Point> accroches, List<Point> prises, boolean creux, String fait) { this(accroches, prises, creux, fait, Set.of(), List.of()); }
    /** Où, en mm depuis le coin de la pièce au repos, et vers où ça regarde. `cran` : le côté qui doit tomber sur celui de l'autre (un détrompeur) ; null : elle se monte dans les quatre sens. */
    public record Point(String type, float x, float y, float z, Direction vers, Direction cran) { Point(String type, float x, float y, float z, Direction vers) { this(type, x, y, z, vers, null); } }
    static final Montage RIEN = new Montage(List.of(), List.of(), false, "");
    static final int MAX = 64;
    /** Le cubion tout fait du mod : six feuillures, une par côté, à 3 mm du bord (plan de la frame 128). */
    static Montage du(String id) {
        if (!id.equals("cubion")) return RIEN; List<Point> l = new ArrayList<>();
        for (Direction d : Direction.values()) l.add(new Point("feuillure-128", 64 + 61 * d.getStepX(), 64 + 61 * d.getStepY(), 64 + 61 * d.getStepZ(), d)); return new Montage(List.copyOf(l), List.of(), true, "");
    }
    static Montage lire(JsonObject o, List<Integer> t) {
        boolean creux = o.has("creux") && o.get("creux").getAsBoolean(); String fait = Univers.texte(o, "fait", ""); if (!fait.isEmpty() && !fait.equals("cubion") && !Univers.COMPLET.matcher(fait).matches()) throw new IllegalStateException("fait : nom refusé");
        Set<Direction> pleins = EnumSet.noneOf(Direction.class); if (Univers.liste(o, "parois").size() > 6) throw new IllegalStateException("parois : 6 au plus"); for (JsonElement e : Univers.liste(o, "parois")) if (cote(e.getAsString()) instanceof Direction d) pleins.add(d); else throw new IllegalStateException("parois : nord|sud|est|ouest|haut|bas"); return new Montage(points(o, "accroches", t), points(o, "prises", t), creux, fait, pleins, coque(o, t));
    }
    private static List<int[]> coque(JsonObject o, List<Integer> t) { List<int[]> l = new ArrayList<>(); for (JsonElement e : Univers.liste(o, "coque")) { JsonArray a = e.getAsJsonArray(); int[] v = new int[6]; if (a.size() != 6 || l.size() >= 16) throw new IllegalStateException("coque : 16 boîtes au plus, six nombres chacune"); for (int i = 0; i < 6; i++) v[i] = a.get(i).getAsInt(); for (int i = 0; i < 3; i++) if (v[i] < 0 || v[i] >= v[i + 3] || v[i + 3] > t.get(i)) throw new IllegalStateException("coque : une boîte sort de la pièce"); l.add(v); } return List.copyOf(l); }
    /** Sa coque à cette pose, en mm dans le bloc. */
    static List<int[]> coque(Pose p) { var b = p.bion(); if (b == null || b.montage().coque.isEmpty()) return List.of(); int[] t = b.enMm(); var c = p.boite().getCenter(); double[] m = {c.x * 1024, c.y * 1024, c.z * 1024}; List<int[]> l = new ArrayList<>(); for (int[] v : b.montage().coque) { double[] x = Rot.tourner(p.rot(), v[0] - t[0] / 2.0, v[1] - t[1] / 2.0, v[2] - t[2] / 2.0), y = Rot.tourner(p.rot(), v[3] - t[0] / 2.0, v[4] - t[1] / 2.0, v[5] - t[2] / 2.0); int[] r = new int[6]; for (int i = 0; i < 3; i++) { r[i] = (int) Math.round(m[i] + Math.min(x[i], y[i])); r[i + 3] = (int) Math.round(m[i] + Math.max(x[i], y[i])); } l.add(r); } return l; }
    private static List<Point> points(JsonObject o, String k, List<Integer> t) {
        List<Point> l = new ArrayList<>(); if (Univers.liste(o, k).size() > MAX) throw new IllegalStateException(k + " : " + MAX + " au plus");
        for (JsonElement e : Univers.liste(o, k)) {
            JsonObject p = e.getAsJsonObject(); JsonArray a = p.getAsJsonArray("ou"); String type = Univers.texte(p, "type", ""); Direction d = cote(Univers.texte(p, "vers", "")), cran = cote(Univers.texte(p, "cran", "")); if (d != null && cran != null && cran.getAxis() == d.getAxis()) throw new IllegalStateException(k + " : le cran est de côté");
            if (d == null || a == null || a.size() != 3 || !type.matches("[a-z0-9_:-]{1,48}")) throw new IllegalStateException(k + " : {\"type\", \"ou\": [x, y, z], \"vers\": nord|sud|est|ouest|haut|bas}");
            float[] v = new float[3]; for (int i = 0; i < 3; i++) { v[i] = a.get(i).getAsFloat(); if (!(v[i] >= -64 && v[i] <= t.get(i) + 64)) throw new IllegalStateException(k + " : point trop loin de la pièce"); }
            l.add(new Point(type, v[0], v[1], v[2], d, cran));
        }
        return List.copyOf(l);
    }
    private static Direction cote(String s) { return Direction.byName(switch (s) { case "nord" -> "north"; case "sud" -> "south"; case "est" -> "east"; case "ouest" -> "west"; case "haut" -> "up"; case "bas" -> "down"; default -> ""; }); }
    void ecrire(ByteBuf b) {
        for (var l : List.of(accroches, prises)) { b.writeByte(l.size()); for (Point p : l) { ByteBufCodecs.stringUtf8(48).encode(b, p.type); b.writeFloat(p.x); b.writeFloat(p.y); b.writeFloat(p.z); b.writeByte(p.vers.get3DDataValue() | (p.cran == null ? 0 : p.cran.get3DDataValue() + 1 << 4)); } }
        int n = creux ? 1 : 0; for (Direction d : parois) n |= 2 << d.get3DDataValue(); b.writeByte(n); ByteBufCodecs.stringUtf8(128).encode(b, fait); b.writeByte(coque.size()); for (int[] v : coque) for (int x : v) b.writeShort(x);
    }
    static Montage lire(ByteBuf b) {
        List<List<Point>> l = new ArrayList<>(); for (int k = 0; k < 2; k++) { int n = Math.min(b.readUnsignedByte(), MAX); List<Point> m = new ArrayList<>(); for (int i = 0; i < n; i++) { String t = ByteBufCodecs.stringUtf8(48).decode(b); float x = b.readFloat(), y = b.readFloat(), z = b.readFloat(); int d = b.readUnsignedByte(); m.add(new Point(t, x, y, z, Direction.from3DDataValue(d & 15), d >> 4 == 0 ? null : Direction.from3DDataValue((d >> 4) - 1))); } l.add(List.copyOf(m)); }
        int n = b.readUnsignedByte(); Set<Direction> p = EnumSet.noneOf(Direction.class); for (Direction d : Direction.values()) if ((n & 2 << d.get3DDataValue()) != 0) p.add(d); String fait = ByteBufCodecs.stringUtf8(128).decode(b); List<int[]> q = new ArrayList<>(); for (int i = Math.min(16, b.readUnsignedByte()); i > 0; i--) { int[] v = new int[6]; for (int k = 0; k < 6; k++) v[k] = b.readUnsignedShort(); q.add(v); } return new Montage(l.get(0), l.get(1), (n & 1) != 0, fait, p, List.copyOf(q));
    }

    // --- le calcul, le même dans le monde, dans les mains, chez le joueur et sur le serveur ---------------------------------------
    /** Une accroche d'une pièce posée : le point en mm dans le bloc, et sa direction. */
    record Place(Posee sur, Point accroche, double x, double y, double z, Direction vers) { /** Où tombe son détrompeur, si elle en a un. */ Direction cran() { return accroche.cran == null ? null : Rot.tourner(sur.pose.rot(), accroche.cran); } }
    public static double[] point(Pose p, Point a) {
        int[] t = p.bion().enMm(); double[] v = Rot.tourner(p.rot(), a.x - t[0] / 2.0, a.y - t[1] / 2.0, a.z - t[2] / 2.0); var c = p.boite().getCenter();
        return new double[]{c.x * 1024 + v[0], c.y * 1024 + v[1], c.z * 1024 + v[2]};
    }
    static List<Place> places(List<Posee> poses, Catalogue.Bion b) {
        Set<String> types = new HashSet<>(); for (Point p : b.montage().prises) types.add(p.type); List<Place> l = new ArrayList<>(); if (types.isEmpty()) return l;
        for (Posee o : poses) { var m = o.pose.bion(); if (m != null) for (Point a : m.montage().accroches) if (types.contains(a.type)) { double[] v = point(o.pose, a); l.add(new Place(o, a, v[0], v[1], v[2], Rot.tourner(o.pose.rot(), a.vers))); } }
        return l;
    }
    /** La pièce montée à cette place, `tour` quarts de tour autour de l'axe. */
    static Pose monter(Catalogue.Bion b, Place l, int tour) {
        for (Point p : b.montage().prises) {
            if (!p.type.equals(l.accroche.type)) continue; int k = 0;
            for (int r = 0; r < 24; r++) if (Rot.tourner(r, p.vers) == l.vers.getOpposite() && (p.cran == null || l.cran() == null ? k++ == (tour & 3) : Rot.tourner(r, p.cran) == l.cran())) {
                int[] t = b.enMm(); double[] v = Rot.tourner(r, p.x - t[0] / 2.0, p.y - t[1] / 2.0, p.z - t[2] / 2.0); double[] c = {l.x - v[0], l.y - v[1], l.z - v[2]}; int[] m = new int[3];
                for (var a : Direction.Axis.values()) m[a.ordinal()] = (int) Math.round(c[a.ordinal()] - Rot.dim(r, t, a) / 2.0);
                return Pose.exacte(b.id(), m[0], m[1], m[2], r);
            }
        }
        return null;
    }
    static boolean libre(List<Posee> poses, Pose p) { if (!p.valide()) return false; for (Posee o : poses) if (o.pose.gene(p)) return false; return true; }
    /** L'accroche la plus proche du regard, à 9 cm près. Libre d'abord ; sinon la place prise, pour la montrer en rouge. */
    static Pose viser(List<Posee> poses, Catalogue.Bion b, Vec3 a, Vec3 regard, int tour) {
        Pose mieux = null; double dm = 1e9;
        for (Place l : places(poses, b)) {
            Vec3 d = new Vec3(l.x, l.y, l.z).scale(1 / 1024.0).subtract(a); double t = Math.max(0, d.dot(regard)), e = d.subtract(regard.scale(t)).length(); if (e > .09 || t > .45 || mure(poses, a.subtract(regard.scale(.01)), new Vec3(l.x, l.y, l.z).scale(1 / 1024.0))) continue;
            Pose p = monter(b, l, tour); if (p == null) continue; double s = e + t * .25 + (libre(poses, p) ? 0 : 1); if (s < dm) { dm = s; mieux = p; }
        }
        return mieux;
    }
    /** Entre ce qu'on touche et cette place, la tôle d'un boîtier, ou une grande plaque mince qui le ferme. */
    private static boolean mure(List<Posee> poses, Vec3 a, Vec3 v) {
        for (Posee o : poses) { var b = o.pose.bion(); if (b == null || !o.pose.cage() || b.montage().parois.isEmpty() && b.montage().coque.isEmpty() || !o.pose.boite().inflate(1e-3).contains(v)) continue; AABB c = o.pose.boite();
            for (Direction w : b.montage().parois) { Direction d = Rot.tourner(o.pose.rot(), w); if (croise(cote(c, d), a, v)) return true; }
            for (int[] k : coque(o.pose)) if (croise(new AABB(k[0] / 1024., k[1] / 1024., k[2] / 1024., k[3] / 1024., k[4] / 1024., k[5] / 1024.), a, v)) return true;
            for (Posee q : poses) if (q != o && q.pose.bion() != null && c.inflate(1e-3).contains(q.pose.boite().getCenter())) { int[] m = q.pose.bion().enMm().clone(); Arrays.sort(m); if (m[0] <= 4 && m[1] >= 200 && croise(q.pose.boite(), a, v)) return true; } }
        return false;
    }
    private static AABB cote(AABB c, Direction d) { double e = 2 / 1024.0; return switch (d) { case WEST -> new AABB(c.minX, c.minY, c.minZ, c.minX + e, c.maxY, c.maxZ); case EAST -> new AABB(c.maxX - e, c.minY, c.minZ, c.maxX, c.maxY, c.maxZ); case DOWN -> new AABB(c.minX, c.minY, c.minZ, c.maxX, c.minY + e, c.maxZ); case UP -> new AABB(c.minX, c.maxY - e, c.minZ, c.maxX, c.maxY, c.maxZ); case NORTH -> new AABB(c.minX, c.minY, c.minZ, c.maxX, c.maxY, c.minZ + e); case SOUTH -> new AABB(c.minX, c.minY, c.maxZ - e, c.maxX, c.maxY, c.maxZ); }; }
    /** La place est sur la plaque elle-même : elle ne la cache pas. */ private static boolean croise(AABB b, Vec3 a, Vec3 v) { return !b.inflate(2 / 1024.0).contains(v) && (b.contains(a) || b.clip(a, v).isPresent()); }
    /** Est-ce vraiment une place prévue ? Le serveur ne croit pas la position envoyée. */
    static boolean prevue(List<Posee> poses, Pose p) { for (Place l : places(poses, p.bion())) for (int t = 0; t < 4; t++) if (p.equals(monter(p.bion(), l, t))) return true; return false; }
    /** Ce qui part avec cette cage : ce qu'elle contient, et pour une moitié de frame tout ce qui tient dessus, même si ça dépasse. */
    static List<Posee> portees(List<Posee> poses, Posee c) {
        if (!c.pose.cage()) return List.of(); List<Posee> l = new ArrayList<>(); for (Posee o : poses) if (o != c && c.pose.contient(o.pose)) l.add(o);
        if (c.pose.cubion()) return l;
        List<Posee> tenus = new ArrayList<>(l); tenus.add(c); Set<Posee> vus = Collections.newSetFromMap(new IdentityHashMap<>()); vus.addAll(tenus);
        for (int i = 0; i < tenus.size(); i++) for (Posee o : poses) if (o.pose.montee() && !o.pose.cage() && !vus.contains(o) && prevue(List.of(tenus.get(i)), o.pose)) { vus.add(o); tenus.add(o); l.add(o); }
        return l;
    }
    /** Deux moitiés montées ensemble deviennent une seule pièce. Rend la nouvelle pose, ou null. */
    static Pose fondre(Pose a, Pose b) {
        var m = a.bion(); if (!a.id().equals(b.id()) || m.montage().fait.isEmpty()) return null; var f = Catalogue.bion(m.montage().fait); if (f == null) return null; int[] c = new int[3], t = f.enMm();
        for (var x : Direction.Axis.values()) { c[x.ordinal()] = Math.min(a.mm(x), b.mm(x)); if (Math.max(a.mmMax(x), b.mmMax(x)) - c[x.ordinal()] != t[x.ordinal()] || c[x.ordinal()] % 16 != 0) return null; }
        return new Pose(f.id(), c[0] / 16, c[1] / 16, c[2] / 16, Rot.de(Direction.NORTH));
    }
    /** Deux moitiés de deux teintes : la pièce montre celle de la première, et rend la sienne à chacune quand on la rouvre. */
    static net.minecraft.nbt.CompoundTag marier(net.minecraft.nbt.CompoundTag a, net.minecraft.nbt.CompoundTag b) { var t = new net.minecraft.nbt.CompoundTag(); if (a.contains("teinte")) t.putInt("teinte", a.getInt("teinte")); if (b.contains("teinte")) t.putInt("teinte2", b.getInt("teinte")); return t; }
    /** premiere : la moitié qui reste ; sinon celle qu'on enlève. */
    static net.minecraft.nbt.CompoundTag separer(net.minecraft.nbt.CompoundTag t, boolean premiere) { var r = new net.minecraft.nbt.CompoundTag(); String k = premiere ? "teinte" : "teinte2"; if (t.contains(k)) r.putInt("teinte", t.getInt(k)); return r; }
    /** La moitié dont deux exemplaires font cette pièce, ou null. */
    public static Catalogue.Bion moitie(String id) { for (var b : Catalogue.venues().values()) if (b.montage().fait.equals(id)) return b; return null; }
}
