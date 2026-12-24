package nexus.client;

import com.mojang.blaze3d.platform.*;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.*;
import java.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.*;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.texture.*;
import net.minecraft.core.*;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.*;
import net.neoforged.neoforge.client.event.*;
import net.neoforged.neoforge.client.model.data.ModelData;
import nexus.*;
import nexus.Projection.*;
import org.joml.*;

/**
 * Ce qu'un projecteur éclaire, vu d'ici. Chaque face de bloc que la lumière atteint est découpée exactement (ce qui passe devant la cache), puis repeinte en lumière par-dessus la vraie, avec sa matière :
 * l'image suit le relief, s'étire de biais et pâlit parce que ce sont les vraies surfaces, vues de l'objectif. Refait seulement quand un bloc, la lumière ou le projecteur change. Les gens et les bêtes y font leur ombre.
 */
public final class Projecteurs {
    private static final int MAX = 8, OMBRE = 128, BETES = 8; private static final double LOIN = 48;
    private static final Set<CadreBE> CADRES = Collections.newSetFromMap(new WeakHashMap<>()); private static final Set<CubionTuyau> TUYAUX = Collections.newSetFromMap(new WeakHashMap<>()); private static final Map<Source, Faisceau> FAISCEAUX = new HashMap<>();
    private static ShaderInstance shader;
    static void nuanceur(RegisterShadersEvent e) { try { e.registerShader(new ShaderInstance(e.getResourceProvider(), Registre.id("projection"), DefaultVertexFormat.POSITION_TEX_COLOR_NORMAL), s -> shader = s); } catch (java.io.IOException x) { throw new java.io.UncheckedIOException(x); } }
    private static boolean projette(Posee p) { return p.pose.bion() == null || Lampe.de(p.pose) != null; }
    public static void suivre(CadreBE b) { if (b.poses().stream().anyMatch(Projecteurs::projette)) CADRES.add(b); else CADRES.remove(b); }
    public static void suivre(CubionTuyau t) { if (t.contenu().stream().anyMatch(Projecteurs::projette)) TUYAUX.add(t); else TUYAUX.remove(t); }
    static void quitter() { CADRES.removeIf(Bascule::reste); TUYAUX.clear(); FAISCEAUX.values().forEach(Faisceau::fermer); FAISCEAUX.clear(); }

    // --- ce qu'on projette ------------------------------------------------------------------------------------------------------------------
    /** Une image à projeter : sa texture, sa place et sa demi-taille dans le cadre (-1 à 1) de `chef`. Les `autres` montrent la même, à la même place du monde. */
    public record Image(int texture, float s, float t, float large, float haut, Source chef, List<Source> autres) {}
    /** Qui a une image pour les projecteurs d'ici, à cet instant ? Tic en est un ; un écran de la même machine aussi (Affiches) ; une vidéo ou un plan s'ajoute ici. */
    public interface Montreur { /** null : rien à montrer. */ Image image(ClientLevel l); }
    public static final List<Montreur> MONTREURS = new ArrayList<>(List.of(l -> Tic.projete()));

    // --- découper la lumière, exactement --------------------------------------------------------------------------------------------------------
    /** Un bout plat du monde. Le bloc, le côté et la boîte : pour sa matière. */
    record Face(Vec3[] p, Vec3 n, BlockPos bloc, BlockState etat, Direction cote, AABB boite) {}
    /** Une face vue de l'objectif : son contour dans l'image (x, y, x, y…), et 1/profondeur = a·s + b·t + c, exact partout sur elle. */
    static final class Pan { final Face f; double[] q; final double a, b, c; double x0, x1, y0, y1; Pan(Face f, double[] q, double a, double b, double c) { this.f = f; this.q = q; this.a = a; this.b = b; this.c = c; cadrer(); } void cadrer() { x0 = y0 = 1e9; x1 = y1 = -1e9; for (int i = 0; i < q.length; i += 2) { x0 = java.lang.Math.min(x0, q[i]); x1 = java.lang.Math.max(x1, q[i]); y0 = java.lang.Math.min(y0, q[i + 1]); y1 = java.lang.Math.max(y1, q[i + 1]); } } Pan avec(double[] r) { return new Pan(f, r, a, b, c); } }
    private static Pan voir(Foyer o, Face f, double limite) {
        double k = f.n.dot(f.p[0].subtract(o.o())); if (k > -1e-6) return null; double tan = o.l().tan(); double[][] l = new double[f.p.length][]; for (int i = 0; i < l.length; i++) { Vec3 q = f.p[i].subtract(o.o()); l[i] = new double[]{q.dot(o.u()) / tan, q.dot(o.v()) / tan, q.dot(o.d())}; }
        for (double[] h : new double[][]{{0, 0, 1, -.02}, {-1, 0, limite, 0}, {1, 0, limite, 0}, {0, -1, limite, 0}, {0, 1, limite, 0}}) { l = trancher(l, h); if (l.length < 3) return null; }
        double[] q = new double[2 * l.length]; for (int i = 0; i < l.length; i++) { q[2 * i] = l[i][0] / l[i][2]; q[2 * i + 1] = l[i][1] / l[i][2]; } if (aire(q) < 0) { double[] r = new double[q.length]; for (int i = 0; i < l.length; i++) { r[2 * i] = q[q.length - 2 - 2 * i]; r[2 * i + 1] = q[q.length - 1 - 2 * i]; } q = r; }
        return aire(q) < 1e-9 ? null : new Pan(f, q, tan * f.n.dot(o.u()) / k, tan * f.n.dot(o.v()) / k, f.n.dot(o.d()) / k);
    }
    private static double[][] trancher(double[][] l, double[] h) { List<double[]> r = new ArrayList<>(l.length + 1); for (int i = 0; i < l.length; i++) { double[] p = l[i], q = l[(i + 1) % l.length]; double a = p[0] * h[0] + p[1] * h[1] + p[2] * h[2] + h[3], b = q[0] * h[0] + q[1] * h[1] + q[2] * h[2] + h[3]; if (a >= 0) r.add(p); if (a >= 0 != b >= 0) { double k = a / (a - b); r.add(new double[]{p[0] + (q[0] - p[0]) * k, p[1] + (q[1] - p[1]) * k, p[2] + (q[2] - p[2]) * k}); } } return r.toArray(double[][]::new); }
    /** Le côté de la droite x·a + y·b + c ≥ 0. */
    private static double[] moitie(double[] q, double a, double b, double c) { double[] r = new double[q.length + 4]; int n = 0; for (int i = 0; i < q.length; i += 2) { int j = (i + 2) % q.length; double u = q[i] * a + q[i + 1] * b + c, v = q[j] * a + q[j + 1] * b + c; if (u >= 0) { r[n++] = q[i]; r[n++] = q[i + 1]; } if (u >= 0 != v >= 0 && n + 2 <= r.length) { double k = u / (u - v); r[n++] = q[i] + (q[j] - q[i]) * k; r[n++] = q[i + 1] + (q[j + 1] - q[i + 1]) * k; } } return n < 6 ? null : Arrays.copyOf(r, n); }
    private static double aire(double[] q) { double s = 0; for (int i = 0; i < q.length; i += 2) { int j = (i + 2) % q.length; s += q[i] * q[j + 1] - q[j] * q[i + 1]; } return s / 2; }
    private static boolean petit(double[] q) { return q == null || java.lang.Math.abs(aire(q)) < 1e-8; }
    /** Ce que `o` voit de ces faces, `masques` devant ; ce qu'il n'en voit pas va dans `caches`. */
    static void couper(Foyer o, List<Face> cibles, List<Face> masques, double limite, List<Pan> vus, List<Pan> caches) {
        List<Pan> m = new ArrayList<>(masques.size()); for (Face f : masques) { Pan p = voir(o, f, limite); if (p != null) m.add(p); }
        for (Face f : cibles) {
            Pan p = voir(o, f, limite); if (p == null) { if (caches != null) caches.add(new Pan(f, new double[0], 0, 0, 0)); continue; } List<double[]> reste = new ArrayList<>(List.of(p.q));
            for (Pan g : m) {
                if (g.f == f || g.x1 <= p.x0 || g.x0 >= p.x1 || g.y1 <= p.y0 || g.y0 >= p.y1) continue; double[] d = moitie(g.q, g.a - p.a, g.b - p.b, g.c - p.c - 1e-4); if (petit(d)) continue; List<double[]> suite = new ArrayList<>();
                for (double[] q : reste) { double[] dedans = q; for (int i = 0; i < d.length && dedans != null; i += 2) { int j = (i + 2) % d.length; double ex = d[j] - d[i], ey = d[j + 1] - d[i + 1]; if (ex * ex + ey * ey < 1e-16) continue; double a = -ey, b = ex, c = ey * d[i] - ex * d[i + 1]; double[] dehors = moitie(dedans, -a, -b, -c); if (!petit(dehors)) suite.add(dehors); dedans = moitie(dedans, a, b, c); if (petit(dedans)) dedans = null; } if (dedans != null && caches != null) caches.add(p.avec(dedans)); }
                reste = suite; if (reste.isEmpty() || reste.size() > 200) break;
            }
            for (double[] q : reste) vus.add(p.avec(q));
        }
    }
    private static Vec3 point(Foyer o, Pan p, double s, double t) { return o.rayon(s, t).scale(1 / (p.a * s + p.b * t + p.c)); }

    // --- ce qu'il y a devant -----------------------------------------------------------------------------------------------------------------------
    private record Bloc(BlockPos p, BlockState s) {}
    /** Les blocs du cône (de toute la zone, si `large`). Rend leur empreinte : si elle n'a pas changé, il n'y a rien à refaire. */
    private static long blocs(ClientLevel l, Foyer o, AABB zone, boolean large, List<Bloc> r) {
        long h = 7; double tan = o.l().tan(); BlockPos a = BlockPos.containing(zone.minX, zone.minY, zone.minZ), b = BlockPos.containing(zone.maxX, zone.maxY, zone.maxZ);
        for (BlockPos p : BlockPos.betweenClosed(a, b)) {
            if (!large) { double x = p.getX() + .5 - o.o().x, y = p.getY() + .5 - o.o().y, w = p.getZ() + .5 - o.o().z, z = x * o.d().x + y * o.d().y + w * o.d().z; if (z < -.9 || java.lang.Math.abs(x * o.u().x + y * o.u().y + w * o.u().z) > (z + .9) * tan + .9 || java.lang.Math.abs(x * o.v().x + y * o.v().y + w * o.v().z) > (z + .9) * tan + .9) continue; }
            BlockState s = l.getBlockState(p); h = h * 31 + (l.getBrightness(LightLayer.BLOCK, p) << 4 | l.getBrightness(LightLayer.SKY, p)); if (s.isAir()) continue; h = h * 31 + net.minecraft.world.level.block.Block.getId(s); if (l.getBlockEntity(p) instanceof CadreBE c) for (Posee q : c.poses()) h = h * 31 + q.pose.hashCode(); r.add(new Bloc(p.immutable(), s));
        }
        return h;
    }
    /** Leurs faces tournées vers l'objectif, sans celles qu'un bloc plein recouvre. */
    private static List<Face> faces(ClientLevel l, List<Bloc> blocs, Vec3 o) {
        List<Face> r = new ArrayList<>(); var m = new BlockPos.MutableBlockPos();
        for (Bloc b : blocs) for (AABB x : Projection.forme(l, b.p, b.s).toAabbs()) for (Direction d : Direction.values()) {
            double au = d.getAxisDirection() == Direction.AxisDirection.POSITIVE ? x.max(d.getAxis()) : x.min(d.getAxis()), ici = au + b.p.get(d.getAxis()), vers = d.getAxis().choose(o.x, o.y, o.z); int e = d.getAxisDirection().getStep(); if ((vers - ici) * e < 1e-4) continue;
            if (au == (e > 0 ? 1 : 0)) { m.setWithOffset(b.p, d); BlockState v = l.getBlockState(m); if (v.canOcclude() && v.isCollisionShapeFullBlock(l, m)) continue; }
            Vec3[] p = new Vec3[4]; for (int i = 0; i < 4; i++) { boolean u = i == 1 || i == 2, w = i >= 2; p[i] = switch (d.getAxis()) { case X -> new Vec3(au, u ? x.maxY : x.minY, w ? x.maxZ : x.minZ); case Y -> new Vec3(u ? x.maxX : x.minX, au, w ? x.maxZ : x.minZ); case Z -> new Vec3(u ? x.maxX : x.minX, w ? x.maxY : x.minY, au); }; p[i] = p[i].add(b.p.getX(), b.p.getY(), b.p.getZ()); }
            r.add(new Face(p, Vec3.atLowerCornerOf(d.getNormal()), b.p, b.s, d, x));
        }
        return r;
    }

    // --- la matière d'une face : la lumière prend sa couleur ------------------------------------------------------------------------------------------
    /** u et v selon les deux autres axes, dans le bloc ; et sa teinte. */
    private record Matiere(double[] uv, int teinte) {}
    private static int k1(Direction d) { return d.getAxis() == Direction.Axis.X ? 1 : 0; } private static int k2(Direction d) { return d.getAxis() == Direction.Axis.Z ? 1 : 2; }
    private static Matiere matiere(ClientLevel l, Face f) {
        Minecraft mc = Minecraft.getInstance(); int a = k1(f.cote), b = k2(f.cote), n = f.cote.getAxis().ordinal(); double[] c = {f.boite.getCenter().x, f.boite.getCenter().y, f.boite.getCenter().z}; double au = f.cote.getAxisDirection() == Direction.AxisDirection.POSITIVE ? f.boite.max(f.cote.getAxis()) : f.boite.min(f.cote.getAxis());
        if (!(f.etat.getBlock() instanceof CadreBlock) && f.etat.getRenderShape() == net.minecraft.world.level.block.RenderShape.MODEL) {
            var m = mc.getBlockRenderer().getBlockModel(f.etat); var g = RandomSource.create(f.etat.getSeed(f.bloc)); List<BakedQuad> q = new ArrayList<>(m.getQuads(f.etat, f.cote, g, ModelData.EMPTY, null)); g.setSeed(f.etat.getSeed(f.bloc)); for (BakedQuad x : m.getQuads(f.etat, null, g, ModelData.EMPTY, null)) if (x.getDirection() == f.cote) q.add(x);
            for (BakedQuad x : q) {
                int[] v = x.getVertices(); int pas = v.length / 4; float[][] p = new float[4][5]; for (int i = 0; i < 4; i++) { for (int k = 0; k < 3; k++) p[i][k] = Float.intBitsToFloat(v[i * pas + k]); p[i][3] = Float.intBitsToFloat(v[i * pas + 4]); p[i][4] = Float.intBitsToFloat(v[i * pas + 5]); }
                float x0 = 9, x1 = -9, y0 = 9, y1 = -9; for (float[] z : p) { x0 = java.lang.Math.min(x0, z[a]); x1 = java.lang.Math.max(x1, z[a]); y0 = java.lang.Math.min(y0, z[b]); y1 = java.lang.Math.max(y1, z[b]); } if (java.lang.Math.abs(p[0][n] - au) > .02 || c[a] < x0 || c[a] > x1 || c[b] < y0 || c[b] > y1) continue;
                double ax = p[1][a] - p[0][a], ay = p[1][b] - p[0][b], bx = p[3][a] - p[0][a], by = p[3][b] - p[0][b], det = ax * by - ay * bx; if (java.lang.Math.abs(det) < 1e-9) continue; double[] uv = new double[6]; for (int k = 0; k < 2; k++) { double da = p[1][3 + k] - p[0][3 + k], db = p[3][3 + k] - p[0][3 + k]; uv[3 * k] = (da * by - db * ay) / det; uv[3 * k + 1] = (db * ax - da * bx) / det; uv[3 * k + 2] = p[0][3 + k] - uv[3 * k] * p[0][a] - uv[3 * k + 1] * p[0][b]; }
                return new Matiere(uv, x.isTinted() ? mc.getBlockColors().getColor(f.etat, l, f.bloc, x.getTintIndex()) & 0xFFFFFF : 0xFFFFFF);
            }
        }
        var s = NexusClient.image("blanc"); int t = f.etat.getBlock() instanceof CadreBlock ? 0xAEB4C2 : f.etat.getMapColor(l, f.bloc).col; return new Matiere(new double[]{0, 0, s.getU(.5f), 0, 0, s.getV(.5f)}, t == 0 ? 0xC0C0C0 : t);
    }
    /** La lumière du lieu contre cette surface, lissée d'un bloc à l'autre. */
    private static double ambiance(ClientLevel l, Vec3 p, Vec3 n, double jour) {
        double x = p.x + n.x * .5 - .5, y = p.y + n.y * .5 - .5, z = p.z + n.z * .5 - .5; int X = (int) java.lang.Math.floor(x), Y = (int) java.lang.Math.floor(y), Z = (int) java.lang.Math.floor(z); double b = 0, c = 0, s = 0; var m = new BlockPos.MutableBlockPos();
        for (int i = 0; i < 8; i++) { double w = (i % 2 == 0 ? 1 - x + X : x - X) * (i / 2 % 2 == 0 ? 1 - y + Y : y - Y) * (i / 4 == 0 ? 1 - z + Z : z - Z); if (w < 1e-3) continue; m.set(X + i % 2, Y + i / 2 % 2, Z + i / 4); if (l.getBlockState(m).canOcclude()) continue; b += w * l.getBrightness(LightLayer.BLOCK, m); c += w * l.getBrightness(LightLayer.SKY, m); s += w; }
        return s == 0 ? .4 : Projection.ambiance(b / s, c / s, jour);
    }

    // --- un projecteur ------------------------------------------------------------------------------------------------------------------------------------
    private static final class Faisceau {
        final Source source; Foyer o, chef; long empreinte, scan = Long.MIN_VALUE, vu; int jour; VertexBuffer vus, caches; int nv, nc; AABB zone; List<Bloc> blocs = List.of();
        final NativeImage ombre = new NativeImage(OMBRE, OMBRE, false); final DynamicTexture texture = new DynamicTexture(ombre); final float[] fond = new float[OMBRE * OMBRE]; boolean sombre; long peintes;
        Faisceau(Source s) { source = s; texture.setFilter(false, false); }
        void fermer() { texture.close(); if (vus != null) vus.close(); if (caches != null) caches.close(); }
        void suivre(ClientLevel l, Foyer f, Foyer c) {
            long t = l.getGameTime(); boolean bouge = !f.equals(o) || !Objects.equals(c, chef); if (!bouge && t - scan < 3 && t >= scan) return; scan = t;
            if (!f.equals(o)) { Vec3 a = f.o(), b = a; for (int i = 0; i < 4; i++) { Vec3 q = f.o().add(f.rayon(i % 2 * 2 - 1, i / 2 * 2 - 1).scale(f.l().portee())); a = new Vec3(java.lang.Math.min(a.x, q.x), java.lang.Math.min(a.y, q.y), java.lang.Math.min(a.z, q.z)); b = new Vec3(java.lang.Math.max(b.x, q.x), java.lang.Math.max(b.y, q.y), java.lang.Math.max(b.z, q.z)); } zone = new AABB(a, b); }
            List<Bloc> r = new ArrayList<>(); long h = blocs(l, f, zone, false, r); double clair = java.lang.Math.max(0, 1 - l.getSkyDarken() / 11.); if (l.dimensionType().hasSkyLight()) clair = clarte(l); int j = (int) (clair * 40); if (!bouge && h == empreinte && j == jour) return;
            o = f; chef = c; empreinte = h; jour = j; blocs = r; long n0 = System.nanoTime(); refaire(l, clair); refaits++; tRefaire += System.nanoTime() - n0;
        }
        private void refaire(ClientLevel l, double clair) {
            List<Face> f = faces(l, blocs, o.o()); List<Pan> v = new ArrayList<>(), c = new ArrayList<>(); couper(o, f, f, 1, v, null);
            if (chef != null) { // il montre l'image d'un autre : seulement là où cet autre voit aussi
                List<Face> bouts = new ArrayList<>(); AABB z = new AABB(chef.o(), chef.o()); for (Pan p : v) { Vec3[] q = new Vec3[p.q.length / 2]; for (int i = 0; i < q.length; i++) { q[i] = point(o, p, p.q[2 * i], p.q[2 * i + 1]).add(o.o()); z = z.minmax(new AABB(q[i], q[i])); } bouts.add(new Face(q, p.f.n, p.f.bloc, p.f.etat, p.f.cote, p.f.boite)); }
                List<Bloc> b = new ArrayList<>(); if (z.getXsize() * z.getYsize() * z.getZsize() < 40_000) blocs(l, chef, z, true, b); List<Face> devant = faces(l, b, chef.o()); List<Pan> v2 = new ArrayList<>(), c2 = new ArrayList<>(); couper(chef, bouts, devant, 6, v2, c2);
                nv = charger(vus = neuf(vus), l, v2, chef, clair); nc = charger(caches = neuf(caches), l, c2, chef, clair); return;
            }
            nv = charger(vus = neuf(vus), l, v, o, clair); nc = 0;
        }
        private static VertexBuffer neuf(VertexBuffer b) { return b != null ? b : new VertexBuffer(VertexBuffer.Usage.DYNAMIC); }
        /** `par` : d'où ces pans ont été vus. Les sommets partent toujours de NOTRE objectif. */
        private int charger(VertexBuffer vb, ClientLevel l, List<Pan> pans, Foyer par, double clair) {
            var b = Tesselator.getInstance().begin(VertexFormat.Mode.TRIANGLES, DefaultVertexFormat.POSITION_TEX_COLOR_NORMAL); int n = 0; Map<Object, Matiere> vues = new HashMap<>();
            for (Pan p : pans) {
                Vec3[] w = p.q.length == 0 ? p.f.p : new Vec3[p.q.length / 2]; if (p.q.length > 0) for (int i = 0; i < w.length; i++) w[i] = point(par, p, p.q[2 * i], p.q[2 * i + 1]).add(par.o());
                Matiere m = vues.computeIfAbsent(List.of(p.f.bloc, p.f.cote, p.f.boite), k -> matiere(l, p.f)); float[][] s = new float[w.length][]; int[] teinte = new int[w.length]; int a = k1(p.f.cote), e = k2(p.f.cote);
                for (int i = 0; i < w.length; i++) { Vec3 q = w[i].subtract(o.o()); double[] d = {w[i].x - p.f.bloc.getX(), w[i].y - p.f.bloc.getY(), w[i].z - p.f.bloc.getZ()}; s[i] = new float[]{(float) q.x, (float) q.y, (float) q.z, (float) (m.uv[0] * d[a] + m.uv[1] * d[e] + m.uv[2]), (float) (m.uv[3] * d[a] + m.uv[4] * d[e] + m.uv[5])}; teinte[i] = m.teinte | net.minecraft.util.Mth.clamp((int) java.lang.Math.round(255 * java.lang.Math.log(ambiance(l, w[i], p.f.n, clair) / .3) / 11), 0, 255) << 24; }
                for (int i = 1; i + 1 < w.length; i++) for (int k : new int[]{0, i, i + 1}) { b.addVertex(s[k][0], s[k][1], s[k][2]).setUv(s[k][3], s[k][4]).setColor(teinte[k]).setNormal((float) p.f.n.x, (float) p.f.n.y, (float) p.f.n.z); n++; }
            }
            MeshData d = b.build(); if (d == null) return 0; vb.bind(); vb.upload(d); VertexBuffer.unbind(); return n;
        }

        // --- ce qui passe devant : la vraie forme de qui est là, telle que le jeu la dessine ---
        void ombres(ClientLevel l, float partiel) {
            Entity soi = source.entite() == 0 ? null : l.getEntity(source.entite()); List<Entity> la = l.getEntities(soi, zone, e -> !e.isSpectator() && !e.isInvisible() && !RATES.contains(e.getClass())); la.removeIf(e -> !dedans(e.getBoundingBox())); la.sort(Comparator.comparingDouble(e -> e.distanceToSqr(o.o())));
            if (la.isEmpty()) { sombre = false; return; } long n0 = System.nanoTime(); if (sombre && n0 - peintes < 30_000_000) return; peintes = n0; Arrays.fill(fond, 1); var dis = Minecraft.getInstance().getEntityRenderDispatcher(); Trieur t = new Trieur(this); dis.setRenderShadow(false);
            for (Entity e : la.subList(0, java.lang.Math.min(BETES, la.size()))) try { Vec3 p = e.getPosition(partiel).subtract(o.o()); dis.render(e, p.x, p.y, p.z, net.minecraft.util.Mth.lerp(partiel, e.yRotO, e.getYRot()), partiel, new PoseStack(), t, 0); } catch (RuntimeException x) { RATES.add(e.getClass()); com.mojang.logging.LogUtils.getLogger().warn("Pas d'ombre pour {} : {}", e.getType(), x.toString()); }
            dis.setRenderShadow(Minecraft.getInstance().options.entityShadows().get());
            for (int i = 0; i < fond.length; i++) { int z = (int) (fond[i] * 65535); ombre.setPixelRGBA(i % OMBRE, i / OMBRE, 0xFF000000 | (z & 255) << 8 | z >> 8); } long n1 = System.nanoTime(); tFormes += n1 - n0; texture.upload(); tEnvoi += System.nanoTime() - n1; sombre = true;
        }
        private boolean dedans(AABB b) { double tan = o.l().tan(), r = b.getSize() * .9; Vec3 q = b.getCenter().subtract(o.o()); double z = q.dot(o.d()); return z > -r && z < o.l().portee() + r && java.lang.Math.abs(q.dot(o.u())) < (z + r) * tan + r && java.lang.Math.abs(q.dot(o.v())) < (z + r) * tan + r; }
        /** Un quadrilatère, depuis l'objectif : sa profondeur, là où il est le plus proche. */
        void remplir(float[] p) {
            double tan = o.l().tan(); double[][] l = new double[4][]; for (int i = 0; i < 4; i++) { double x = p[3 * i], y = p[3 * i + 1], z = p[3 * i + 2]; l[i] = new double[]{(x * o.u().x + y * o.u().y + z * o.u().z) / tan, (x * o.v().x + y * o.v().y + z * o.v().z) / tan, x * o.d().x + y * o.d().y + z * o.d().z}; }
            l = trancher(l, new double[]{0, 0, 1, -.02}); int n = l.length; if (n < 3) return; double h = OMBRE / 2.; double[] x = new double[n], y = new double[n], z = new double[n]; double y0 = 1e9, y1 = -1e9, x0 = 1e9, x1 = -1e9; for (int i = 0; i < n; i++) { x[i] = (l[i][0] / l[i][2] + 1) * h; y[i] = (1 - l[i][1] / l[i][2]) * h; z[i] = o.l().portee() / l[i][2]; y0 = java.lang.Math.min(y0, y[i]); y1 = java.lang.Math.max(y1, y[i]); x0 = java.lang.Math.min(x0, x[i]); x1 = java.lang.Math.max(x1, x[i]); }
            if (x1 <= 0 || x0 >= OMBRE) return; int fin = (int) java.lang.Math.min(OMBRE - 1, java.lang.Math.ceil(y1 - .5));
            // ligne par ligne : seulement les points couverts, et 1/profondeur avance d'un pas égal
            for (int j = (int) java.lang.Math.max(0, java.lang.Math.floor(y0)); j <= fin; j++) {
                double c = j + .5, g = 1e9, d = -1e9, zg = 0, zd = 0; for (int i = 0; i < n; i++) { int k = i + 1 == n ? 0 : i + 1; if (y[i] <= c == y[k] <= c) continue; double t = (c - y[i]) / (y[k] - y[i]), u = x[i] + (x[k] - x[i]) * t, w = z[i] + (z[k] - z[i]) * t; if (u < g) { g = u; zg = w; } if (u > d) { d = u; zd = w; } } if (d <= g) continue;
                double pas = (zd - zg) / (d - g); int a = (int) java.lang.Math.max(0, java.lang.Math.ceil(g - .5)), e = (int) java.lang.Math.min(OMBRE - 1, java.lang.Math.floor(d - .5)); double w = zg + pas * (a + .5 - g); for (int i = j * OMBRE + a, m = j * OMBRE + e; i <= m; i++, w += pas) { float q = (float) (1 / w); if (q < fond[i]) fond[i] = q; }
            }
        }
        void dessiner(RenderLevelStageEvent e, Image im, Foyer ref) {
            Vec3 c = e.getCamera().getPosition(); float tan = o.l().tan(); shader.safeGetUniform("Objectif").set((float) (o.o().x - c.x), (float) (o.o().y - c.y), (float) (o.o().z - c.z)); vecteur("AxeU", o.u().scale(1 / tan)); vecteur("AxeV", o.v().scale(1 / tan)); vecteur("AxeD", o.d()); shader.safeGetUniform("Lampe").set(o.l().lumens() / (4 * tan * tan), o.l().portee(), .035f, sombre ? 1f : 0f); RenderSystem.setShaderTexture(2, texture.getId());
            if (ref != null) { float k = ref.l().tan(); vecteur("Depuis", o.o().subtract(ref.o())); vecteur("ImageU", ref.u().scale(1 / k)); vecteur("ImageV", ref.v().scale(1 / k)); vecteur("ImageD", ref.d()); }
            if (nv > 0) { cadre(im, ref); tirer(vus, e); } if (nc > 0) { cadre(null, null); tirer(caches, e); }
        }
        private static void cadre(Image i, Foyer ref) { if (i == null || ref == null) shader.safeGetUniform("Cadre").set(1e6f, 1e6f, 1f, 1f); else { RenderSystem.setShaderTexture(1, i.texture); shader.safeGetUniform("Cadre").set(i.s, i.t, i.large, i.haut); } }
        private static void tirer(VertexBuffer b, RenderLevelStageEvent e) { b.bind(); b.drawWithShader(e.getModelViewMatrix(), e.getProjectionMatrix(), shader); VertexBuffer.unbind(); }
        private static void vecteur(String n, Vec3 v) { shader.safeGetUniform(n).set((float) v.x, (float) v.y, (float) v.z); }
    }
    private static double clarte(ClientLevel l) { return java.lang.Math.clamp((l.getSkyDarken(1) - .2) / .8, 0, 1); }
    private static final Set<Class<?>> RATES = new HashSet<>();
    /** Reçoit ce que le jeu dessine d'une bête ou d'un joueur, et n'en garde que la forme. */
    private static final class Trieur implements MultiBufferSource, VertexConsumer {
        private final Faisceau f; private final float[] p = new float[12]; private int n; private static final VertexConsumer RIEN = new Muet(); Trieur(Faisceau f) { this.f = f; }
        @Override public VertexConsumer getBuffer(RenderType t) { n = 0; return t.format() == DefaultVertexFormat.NEW_ENTITY && t.mode() == VertexFormat.Mode.QUADS ? this : RIEN; }
        @Override public VertexConsumer addVertex(float x, float y, float z) { p[n++] = x; p[n++] = y; p[n++] = z; if (n == 12) { n = 0; f.remplir(p); } return this; }
        @Override public VertexConsumer setColor(int r, int g, int b, int a) { return this; } @Override public VertexConsumer setUv(float u, float v) { return this; } @Override public VertexConsumer setUv1(int u, int v) { return this; } @Override public VertexConsumer setUv2(int u, int v) { return this; } @Override public VertexConsumer setNormal(float x, float y, float z) { return this; }
    }
    private static final class Muet implements VertexConsumer {
        @Override public VertexConsumer addVertex(float x, float y, float z) { return this; } @Override public VertexConsumer setColor(int r, int g, int b, int a) { return this; } @Override public VertexConsumer setUv(float u, float v) { return this; } @Override public VertexConsumer setUv1(int u, int v) { return this; } @Override public VertexConsumer setUv2(int u, int v) { return this; } @Override public VertexConsumer setNormal(float x, float y, float z) { return this; }
    }

    // --- chaque image du jeu ----------------------------------------------------------------------------------------------------------------------------------
    private static final boolean MESURE = Boolean.getBoolean("nexus.projection.mesure"); private static long tRefaire, tOmbres, tFormes, tEnvoi, tTout; private static int refaits, images;
    private static Map<Source, Foyer> allumes(ClientLevel l, Vec3 cam, float partiel) {
        Map<Source, Foyer> m = new HashMap<>();
        for (var i = CADRES.iterator(); i.hasNext(); ) { CadreBE b = i.next(); if (b.isRemoved()) { i.remove(); continue; } if (b.getLevel() != l || Vec3.atCenterOf(b.getBlockPos()).distanceToSqr(cam) > LOIN * LOIN) continue; for (Posee p : b.poses()) if (p.on && Projection.de(b.getBlockPos(), p.pose) instanceof Foyer f) m.put(new Source(b.getBlockPos(), p.pose, 0), f); }
        for (var i = TUYAUX.iterator(); i.hasNext(); ) { CubionTuyau t = i.next(); if (t.isRemoved()) { i.remove(); continue; } if (t.level() != l || t.distanceToSqr(cam) > LOIN * LOIN) continue; for (Posee p : t.contenu()) if (Projection.allume(t, p) && Projection.de(t, p.pose, t.angle(partiel), t.getPosition(partiel)) instanceof Foyer f) m.put(new Source(BlockPos.ZERO, p.pose, t.getId()), f); }
        return m;
    }
    /** Un cubion sur tuyau change de bloc sans arrêt : c'est lui qu'on suit. */
    private static Source cle(Source s) { return s.entite() == 0 ? s : new Source(BlockPos.ZERO, s.pose(), s.entite()); }
    static void dessin(RenderLevelStageEvent e) {
        if (e.getStage() != RenderLevelStageEvent.Stage.AFTER_BLOCK_ENTITIES || CADRES.isEmpty() && TUYAUX.isEmpty() || shader == null) return; Minecraft mc = Minecraft.getInstance(); ClientLevel l = mc.level; if (l == null) return; long n0 = System.nanoTime();
        Vec3 cam = e.getCamera().getPosition(); float partiel = e.getPartialTick().getGameTimeDeltaPartialTick(false); var la = allumes(l, cam, partiel); long t = l.getGameTime(); if (la.isEmpty() && FAISCEAUX.isEmpty()) return;
        FAISCEAUX.values().removeIf(f -> { if (la.containsKey(f.source) || t - f.vu < 40 && t >= f.vu) return false; f.fermer(); return true; }); Map<Source, Image> images = new HashMap<>(); Map<Source, Foyer> refs = new HashMap<>();
        List<Image> quoi = new ArrayList<>(); for (Montreur m : MONTREURS) if (m.image(l) instanceof Image i) quoi.add(i); quoi.addAll(Affiches.projetees(l, la.keySet())); for (Image i : quoi) { Foyer ref = la.get(cle(i.chef)); if (ref == null || images.putIfAbsent(cle(i.chef), i) != null) continue; refs.put(cle(i.chef), ref); for (Source s : i.autres) if (la.containsKey(cle(s)) && images.putIfAbsent(cle(s), i) == null) refs.put(cle(s), ref); }
        var ordre = la.entrySet().stream().sorted(Comparator.comparingDouble(x -> x.getValue().o().distanceToSqr(cam))).limit(MAX).toList(); boolean pret = false;
        for (var x : ordre) {
            Faisceau f = FAISCEAUX.computeIfAbsent(x.getKey(), Faisceau::new); f.vu = t; Foyer ref = refs.get(x.getKey()); f.suivre(l, x.getValue(), ref == x.getValue() ? null : ref); if (f.nv + f.nc == 0 || !e.getFrustum().isVisible(f.zone)) continue; long n1 = System.nanoTime(); f.ombres(l, partiel); tOmbres += System.nanoTime() - n1;
            if (!pret) { pret = true; RenderSystem.setShaderTexture(0, InventoryMenu.BLOCK_ATLAS); RenderSystem.enableDepthTest(); RenderSystem.depthMask(false); RenderSystem.enableBlend(); RenderSystem.blendFuncSeparate(GlStateManager.SourceFactor.ONE, GlStateManager.DestFactor.ONE, GlStateManager.SourceFactor.ZERO, GlStateManager.DestFactor.ONE); RenderSystem.enablePolygonOffset(); RenderSystem.polygonOffset(-1, -10); RenderSystem.disableCull(); }
            f.dessiner(e, images.get(x.getKey()), ref);
        }
        if (pret) { RenderSystem.enableCull(); RenderSystem.polygonOffset(0, 0); RenderSystem.disablePolygonOffset(); RenderSystem.defaultBlendFunc(); RenderSystem.disableBlend(); RenderSystem.depthMask(true); }
        if (MESURE) { tTout += System.nanoTime() - n0; if (++Projecteurs.images == 200) { com.mojang.logging.LogUtils.getLogger().info("Projecteurs : {} allumés, {} µs par image (ombres {} : formes {}, envoi {}), {} refaits de {} µs, {} images/s, {} sommets", la.size(), tTout / 200_000, tOmbres / 200_000, tFormes / 200_000, tEnvoi / 200_000, refaits, refaits == 0 ? 0 : tRefaire / 1000 / refaits, mc.getFps(), FAISCEAUX.values().stream().mapToInt(f -> f.nv + f.nc).sum()); tTout = tOmbres = tFormes = tEnvoi = tRefaire = 0; refaits = Projecteurs.images = 0; } }
    }
    private Projecteurs() {}
}
