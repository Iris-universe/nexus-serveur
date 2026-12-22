package nexus.client;

import com.mojang.math.Transformation;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.block.model.*;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.model.*;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.client.model.*;
import net.neoforged.neoforge.client.model.data.ModelData;
import nexus.*;
import org.joml.*;

/** Le modèle d'un cadre : ses bions sont cuits dans le tronçon du monde, comme de la pierre. Aucun coût par image. */
public class CadreModele extends BakedModelWrapper<BakedModel> implements IDynamicBakedModel {
    private record Cle(Pose pose, boolean actif) {}
    private static final Map<Cle, List<BakedQuad>> CUITS = new ConcurrentHashMap<>();
    static Map<ModelResourceLocation, BakedModel> modeles = Map.of();
    static void recharger(Map<ModelResourceLocation, BakedModel> m) { modeles = m; CUITS.clear(); }
    static ModelResourceLocation lieu(String id) { return ModelResourceLocation.standalone(Registre.id("block/" + id)); }

    public CadreModele(BakedModel base) { super(base); }
    @Override public List<BakedQuad> getQuads(BlockState s, Direction cote, RandomSource r, ModelData d, RenderType t) {
        if (cote != null) return List.of();
        List<Pose> poses = d.get(CadreBE.POSES);
        List<BakedQuad> l = new ArrayList<>();
        if (Boolean.TRUE.equals(d.get(CadreBE.COQUE))) l.addAll(bruts("cubion"));
        boolean on = s != null && s.hasProperty(CadreBlock.ACTIF) && s.getValue(CadreBlock.ACTIF);
        if (poses != null) for (Pose p : poses) l.addAll(quads(p, on));
        return l;
    }
    static List<BakedQuad> bruts(String id) {
        BakedModel m = modeles.get(lieu(id));
        if (m == null) return List.of();
        List<BakedQuad> l = new ArrayList<>(); RandomSource r = RandomSource.create(1);
        for (Direction d : Direction.values()) l.addAll(m.getQuads(null, d, r, ModelData.EMPTY, null));
        l.addAll(m.getQuads(null, null, r, ModelData.EMPTY, null));
        return l;
    }
    /** Le modèle d'un bion (regardant le nord, contre l'origine) tourné et posé à sa case. */
    static List<BakedQuad> quads(Pose p, boolean actif) {
        return CUITS.computeIfAbsent(new Cle(p, actif), k -> {
            List<BakedQuad> brut = bruts(p.id() + (actif ? "_on" : ""));
            if (brut.isEmpty()) brut = bruts(p.id());
            var b = p.bion();
            // milieu du modèle au repos, puis rotation nord -> dir, puis milieu de la pose
            float t = b.cases() / 16f;
            Vector3f avant = new Vector3f(t, t, b.face() ? 1 / 16f : t);
            Quaternionf q = switch (p.dir()) {
                case NORTH -> new Quaternionf();
                case SOUTH -> new Quaternionf().rotationY((float) java.lang.Math.PI);
                case WEST -> new Quaternionf().rotationY((float) java.lang.Math.PI / 2);
                case EAST -> new Quaternionf().rotationY(-(float) java.lang.Math.PI / 2);
                case UP -> new Quaternionf().rotationX((float) java.lang.Math.PI / 2);
                case DOWN -> new Quaternionf().rotationX(-(float) java.lang.Math.PI / 2);
            };
            var c = p.boite().getCenter();
            Matrix4f m = new Matrix4f().translate((float) c.x, (float) c.y, (float) c.z).rotate(q).translate(-avant.x, -avant.y, -avant.z);
            IQuadTransformer tr = QuadTransformers.applying(new Transformation(m));
            List<BakedQuad> l = new ArrayList<>(brut.size());
            for (BakedQuad o : brut) {
                BakedQuad n = tr.process(o);
                Vector3f v = q.transform(new Vector3f(o.getDirection().getStepX(), o.getDirection().getStepY(), o.getDirection().getStepZ()));
                l.add(new BakedQuad(n.getVertices(), n.getTintIndex(), Direction.getNearest(v.x, v.y, v.z), n.getSprite(), n.isShade(), n.hasAmbientOcclusion()));
            }
            return List.copyOf(l);
        });
    }
    @Override public boolean useAmbientOcclusion() { return false; }
    @Override public TextureAtlasSprite getParticleIcon(ModelData d) { BakedModel m = modeles.get(lieu("cubion")); return m == null ? super.getParticleIcon(d) : m.getParticleIcon(ModelData.EMPTY); }
}
