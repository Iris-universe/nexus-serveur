package nexus.client;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.client.model.*;
import net.neoforged.neoforge.client.model.data.ModelData;
import net.neoforged.neoforge.client.model.pipeline.QuadBakingVertexConsumer;
import nexus.TuyauBlock;
import org.joml.Vector3f;

/** Le tuyau, vraiment rond (Ø35 mm) : droit, bouché, coude cintré, T, croix. Calculé une fois par façon d'être relié, puis cuit dans le décor. */
public class TuyauModele extends BakedModelWrapper<BakedModel> implements IDynamicBakedModel {
    private static final int COTES = 12;
    private static final float MM = 1 / 1024f, R = 17.5f * MM, MANCHON = 22 * MM, COURBE = 96 * MM;
    private static final int ACIER = 0, CUIVRE = 1, SOMBRE = 2;
    private static final Map<Integer, List<BakedQuad>> CUITS = new ConcurrentHashMap<>();
    static void vider() { CUITS.clear(); }
    public TuyauModele(BakedModel b) { super(b); }
    @Override public List<BakedQuad> getQuads(BlockState s, Direction c, RandomSource r, ModelData d, RenderType t) {
        return c != null || s == null ? List.of() : CUITS.computeIfAbsent(TuyauBlock.masque(s, false) | TuyauBlock.masque(s, true) << 6, TuyauModele::faire);
    }
    @Override public boolean useAmbientOcclusion() { return false; }

    /** Bits 0-5 : les bras ; 6-11 : ceux qui sont coupés (bouchés juste avant le voisin). */
    static List<BakedQuad> faire(int masque) {
        List<BakedQuad> l = new ArrayList<>(); List<Direction> ds = new ArrayList<>();
        for (Direction d : Direction.values()) if ((masque >> d.get3DDataValue() & 1) != 0) ds.add(d);
        boolean coude = ds.size() == 2 && ds.get(0).getAxis() != ds.get(1).getAxis();
        for (Direction d : ds) {
            boolean coupe = (masque >> 6 + d.get3DDataValue() & 1) != 0; float a = coude ? COURBE : 0, b = coupe ? .5f - 45 * MM : .5f;
            cylindre(l, d, a, b, R, ACIER);
            if (coupe) { manchon(l, d, b - 16 * MM, b + 6 * MM); disque(l, d, b + 6 * MM, 0, MANCHON, SOMBRE); }
            if (coude) manchon(l, d, COURBE - 4 * MM, COURBE + 22 * MM); else if (ds.size() > 2) manchon(l, d, 0, 48 * MM);
        }
        if (ds.isEmpty()) { bout(l, Direction.NORTH); bout(l, Direction.SOUTH); }
        else if (ds.size() == 1) bout(l, ds.get(0).getOpposite());
        else if (coude) coude(l, ds.get(0), ds.get(1));
        else if (ds.size() > 2) for (Direction d : Direction.values()) if (!ds.contains(d)) { cylindre(l, d, 0, MANCHON * .9f, MANCHON * .8f, CUIVRE); disque(l, d, MANCHON * .9f, 0, MANCHON * .8f, CUIVRE); }
        return List.copyOf(l);
    }
    /** Un bouchon au bout du tuyau. */
    private static void bout(List<BakedQuad> l, Direction d) { float a = 60 * MM; cylindre(l, d, 0, a, R, ACIER); manchon(l, d, a - 16 * MM, a + 6 * MM); disque(l, d, a + 6 * MM, 0, MANCHON, SOMBRE); }
    private static void manchon(List<BakedQuad> l, Direction d, float a, float b) { cylindre(l, d, a, b, MANCHON, CUIVRE); disque(l, d, b, R, MANCHON, CUIVRE); disque(l, d.getOpposite(), -a, R, MANCHON, CUIVRE); }
    private static Vector3f v(Direction d) { return new Vector3f(d.getStepX(), d.getStepY(), d.getStepZ()); }
    private static Vector3f[] repere(Direction d) { Vector3f u = d.getAxis() == Direction.Axis.Y ? new Vector3f(1, 0, 0) : new Vector3f(0, 1, 0); return new Vector3f[]{v(d), u, new Vector3f(v(d)).cross(u)}; }
    private static Vector3f rayon(Vector3f u, Vector3f w, int i) { double a = 2 * Math.PI * i / COTES; return new Vector3f(u).mul((float) Math.cos(a)).add(new Vector3f(w).mul((float) Math.sin(a))); }
    private static Vector3f point(Vector3f c, Vector3f n, float r) { return new Vector3f(n).mul(r).add(c); }

    private static void cylindre(List<BakedQuad> l, Direction d, float a, float b, float r, int mat) {
        Vector3f[] e = repere(d); Vector3f ca = new Vector3f(e[0]).mul(a), cb = new Vector3f(e[0]).mul(b);
        for (int i = 0; i < COTES; i++) { Vector3f n = rayon(e[1], e[2], i), m = rayon(e[1], e[2], i + 1); quad(l, mat, new Vector3f[]{point(ca, n, r), point(ca, m, r), point(cb, m, r), point(cb, n, r)}, new Vector3f[]{n, m, m, n}); }
    }
    private static void disque(List<BakedQuad> l, Direction d, float a, float r0, float r1, int mat) {
        Vector3f[] e = repere(d); Vector3f c = new Vector3f(e[0]).mul(a);
        for (int i = 0; i < COTES; i += r0 == 0 ? 2 : 1) {
            Vector3f n = rayon(e[1], e[2], i), m = rayon(e[1], e[2], i + 1), o = rayon(e[1], e[2], i + 2), k = e[0];
            quad(l, mat, r0 == 0 ? new Vector3f[]{c, point(c, n, r1), point(c, m, r1), point(c, o, r1)} : new Vector3f[]{point(c, n, r0), point(c, n, r1), point(c, m, r1), point(c, m, r0)}, new Vector3f[]{k, k, k, k});
        }
    }
    private static void coude(List<BakedQuad> l, Direction p, Direction q) {
        Vector3f a = v(p), b = v(q), z = new Vector3f(a).cross(b), centre = new Vector3f(a).add(b).mul(COURBE); int pas = 6;
        for (int s = 0; s < pas; s++) for (int i = 0; i < COTES; i++) {
            Vector3f[] pt = new Vector3f[4], no = new Vector3f[4];
            for (int k = 0; k < 4; k++) {
                double t = Math.PI / 2 * (s + (k == 2 || k == 3 ? 1 : 0)) / pas; int j = i + (k == 1 || k == 2 ? 1 : 0);
                // du bras p (t = 0) au bras q : le rayon part du centre du cintrage
                Vector3f dehors = new Vector3f(b).mul(-(float) Math.cos(t)).add(new Vector3f(a).mul(-(float) Math.sin(t))), n = rayon(dehors, z, j);
                no[k] = n; pt[k] = new Vector3f(dehors).mul(COURBE).add(centre).add(new Vector3f(n).mul(R));
            }
            quad(l, ACIER, pt, no);
        }
    }
    /** Un quad tourné vers dehors ; la lumière est prise dans la palette selon la normale de chaque sommet : rond et lisse sans rien calculer à l'image. */
    private static void quad(List<BakedQuad> l, int mat, Vector3f[] p, Vector3f[] n) {
        Vector3f k = new Vector3f(p[1]).sub(p[0]).cross(new Vector3f(p[2]).sub(p[0])), m = new Vector3f(n[0]).add(n[2]);
        boolean retourne = k.dot(m) < 0;
        TextureAtlasSprite s = NexusClient.image("tuyau");
        QuadBakingVertexConsumer c = new QuadBakingVertexConsumer();
        c.setSprite(s); c.setDirection(Direction.getNearest(m.x, m.y, m.z)); c.setShade(false); c.setHasAmbientOcclusion(false);
        for (int i = 0; i < 4; i++) {
            int j = retourne ? 3 - i : i; Vector3f o = n[j];
            float clair = .62f + (o.y > 0 ? .38f : .3f) * o.y + .1f * o.x * o.x - .04f * o.z * o.z;
            c.addVertex(p[j].x + .5f, p[j].y + .5f, p[j].z + .5f).setColor(-1).setUv(s.getU(.03f + .94f * Math.clamp(clair, 0f, 1f)), s.getV((mat + .5f) / 4)).setUv1(0, 10).setUv2(0, 0).setNormal(o.x, o.y, o.z);
        }
        l.add(c.bakeQuad());
    }
}
