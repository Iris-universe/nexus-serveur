package nexus.client;

import com.mojang.math.Transformation;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.block.model.*;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.model.*;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.client.model.*;
import net.neoforged.neoforge.client.model.data.ModelData;
import nexus.*;
import org.joml.*;

/** Le modèle d'un cadre : ses bions (vraies formes, mailles/) sont cuits dans le tronçon du monde, comme de la pierre. Aucun coût par image. */
public class CadreModele extends BakedModelWrapper<BakedModel> implements IDynamicBakedModel {
    private record Cle(Pose pose, boolean on, boolean seule, int cases, int teinte, int caches) {}
    private static final Map<Cle, List<BakedQuad>> CUITS = new ConcurrentHashMap<>();
    private static final Map<String, List<BakedQuad>> BRUTS = new ConcurrentHashMap<>();
    static Map<ModelResourceLocation, BakedModel> modeles = Map.of();
    static void recharger(Map<ModelResourceLocation, BakedModel> m) { EnsembleVue.vider(); modeles = m; CUITS.clear(); BRUTS.clear(); Contenu.VUS.clear(); Matrice.EnMain.VUS.clear(); TuyauModele.vider(); }
    static void vider() { CUITS.clear(); Contenu.VUS.clear(); }
    static ModelResourceLocation lieu(String id) { return ModelResourceLocation.standalone(Registre.id("block/" + id)); }

    public CadreModele(BakedModel base) { super(base); }
    @Override public List<BakedQuad> getQuads(BlockState s, Direction cote, RandomSource r, ModelData d, RenderType t) {
        if (cote != null) return List.of();
        List<CadreBE.Vu> vus = d.get(CadreBE.VUS);
        if (vus == null) return List.of();
        return monde(vus, null);
    }
    /** Tout ce qu'un bloc montre. leds : où mettre à part ce qui brille ; null : avec le reste. */
    static List<BakedQuad> monde(List<CadreBE.Vu> vus, List<BakedQuad> leds) {
        List<BakedQuad> l = new ArrayList<>();
        var caches = caches(vus);
        for (var v : vus) if (!caches.contains(v) && !v.reglage().contains("imp") && !v.reglage().contains("bouge") && !v.reglage().contains("bra") && nexus.Rayon.de(v.pose()) != nexus.Rayon.Geste.RUBIK) { boolean s1 = seule(v.pose(), vus); l.addAll(quads(v.pose(), v.on(), s1, Pose.N, teinte(v.reglage()), v.clips().caches() | Clips.absents(v.pose().bion(), v.reglage()))); if (v.reglage().contains("mon")) l.addAll(placer(Clips.montage(v.pose().bion(), v.reglage()), v.pose(), s1, Pose.N)); if (!v.clips().joints().isEmpty()) Clips.joints(l, v.clips().joints(), v.on()); if (!v.clips().pattes().isEmpty()) Clips.pattes(l, v.clips().pattes()); if (v.on() && v.pose().bion().leds() > 0) (leds == null ? l : leds).addAll(placer(Matrice.leds(v.pose().bion().leds(), v.reglage()), v.pose(), s1, Pose.N)); }
        return l;
    }
    /** Un cubion fermé sur ses six côtés ne montre plus son intérieur : inutile de le dessiner. */
    private static Set<CadreBE.Vu> caches(List<CadreBE.Vu> vus) {
        Set<CadreBE.Vu> s = Collections.newSetFromMap(new IdentityHashMap<>());
        for (var c : vus) if (c.pose().cubion()) {
            List<CadreBE.Vu> dedans = new ArrayList<>(); int cotes = 0; Set<CadreBE.Vu> portes = Collections.newSetFromMap(new IdentityHashMap<>());
            for (var o : vus) if (o != c && c.pose().contient(o.pose())) { dedans.add(o); for (Direction d : Direction.values()) if (ferme(c.pose(), o.pose(), d)) { cotes |= 1 << d.ordinal(); portes.add(o); } }
            if (cotes == 63) for (var o : dedans) if (!portes.contains(o)) s.add(o);
        }
        return s;
    }
    private static boolean ferme(Pose c, Pose o, Direction d) {
        var a = d.getAxis(); if (d.getAxisDirection() == Direction.AxisDirection.POSITIVE ? o.mmMax(a) < c.mmMax(a) - 1 : o.mm(a) > c.mm(a) + 1) return false;
        for (var x : Direction.Axis.values()) if (x != a && o.mmMax(x) - o.mm(x) < 112) return false; return true;
    }
    /** Une face hors d'un cubion se colle à son mur au lieu de flotter dans sa case. */
    static boolean seule(Pose p, List<CadreBE.Vu> vus) { if (p.montee() || p.bion() == null || !p.bion().plaque()) return false; for (var v : vus) if (v.pose().contient(p)) return false; return true; }
    static List<BakedQuad> bruts(String id) {
        if (id.indexOf(':') >= 0) { boolean on = id.endsWith("_on"); var l = Boites.quads(on ? id.substring(0, id.length() - 3) : id, on); return l == null ? List.of() : l; }
        return BRUTS.computeIfAbsent(id, k -> {
            BakedModel m = modeles.get(lieu(k));
            if (m == null) return List.of();
            List<BakedQuad> l = new ArrayList<>(); RandomSource r = RandomSource.create(1);
            for (Direction d : Direction.values()) l.addAll(m.getQuads(null, d, r, ModelData.EMPTY, null));
            l.addAll(m.getQuads(null, null, r, ModelData.EMPTY, null));
            Clips.ajouter(l, Catalogue.bion(k.endsWith("_on") ? k.substring(0, k.length() - 3) : k), k.endsWith("_on"), false); return l;
        });
    }
    /** La forme d'un bion (au repos : regarde le nord, son milieu à l'origine, 128 mm = 1) tournée et posée. `cases` = cases par unité : 64 dans un bloc. */
    static List<BakedQuad> quads(Pose p, boolean on, boolean seule, int cases) { return quads(p, on, seule, cases, -1); }
    static List<BakedQuad> quads(Pose p, boolean on, boolean seule, int cases, int teinte) { return quads(p, on, seule, cases, teinte, 0); }
    /** caches : ses connecteurs qu'un voisin couvre, un bit chacun. */
    static List<BakedQuad> quads(Pose p, boolean on, boolean seule, int cases, int teinte, int caches) {
        return CUITS.computeIfAbsent(new Cle(p, on, seule, cases, teinte, caches), k -> {
            List<BakedQuad> brut = bruts(p.id() + (on ? "_on" : ""));
            if (brut.isEmpty()) brut = bruts(p.id());
            if (caches != 0) brut = brut.stream().filter(q -> q.getTintIndex() < Clips.MARQUE || (caches >> q.getTintIndex() - Clips.MARQUE & 1) == 0).toList();
            if (p.bion().accueil() == 11 || p.bion().accueil() == 13) brut = brut.stream().filter(q -> q.getTintIndex() != 3).toList();   // la partie pliée : Ailes
            return placer(teindre(brut, teinte, p.id().equals("cubion")), p, seule, cases);
        });
    }
    /** La teinte du filament dont la pièce est faite ; -1 : sa couleur d'origine. */
    static int teinte(net.minecraft.nbt.CompoundTag r) { return r.contains("teinte") ? r.getInt("teinte") & 0xFFFFFF : -1; }
    /** Une seule matière : la teinte, plus sombre là où la pièce l'était. */
    static int melange(int c, int teinte) { float k = java.lang.Math.min(1, .35f + java.lang.Math.max(c >> 16 & 255, java.lang.Math.max(c >> 8 & 255, c & 255)) / 255f); return (int) ((teinte >> 16 & 255) * k) << 16 | (int) ((teinte >> 8 & 255) * k) << 8 | (int) ((teinte & 255) * k); }
    /** tout : la pièce a des images, on la teint entière ; sinon seulement les boîtes marquées 2. */
    static List<BakedQuad> teindre(List<BakedQuad> l, int teinte, boolean tout) {
        if (teinte < 0) return l; List<BakedQuad> o = new ArrayList<>(l.size());
        for (BakedQuad q : l) { if (!tout && q.getTintIndex() != 2) { o.add(q); continue; } int[] v = q.getVertices().clone(); for (int i = 0; i < 4; i++) { int a = v[i * 8 + 3], c = tout ? teinte : melange((a & 255) << 16 | a & 0xFF00 | a >> 16 & 255, teinte); v[i * 8 + 3] = a & 0xFF000000 | (c & 255) << 16 | c & 0xFF00 | c >> 16 & 255; } o.add(new BakedQuad(v, -1, q.getDirection(), q.getSprite(), q.isShade(), q.hasAmbientOcclusion())); }
        return o;
    }
    /** De son repère (milieu à l'origine, 128 mm = 1) à celui de son bloc. */
    static Matrix4f place(Pose p, boolean seule, int cases) {
        float e = Pose.CUBION / (float) cases, u = Pose.N / (float) cases; var c = p.boite().getCenter();
        Matrix4f m = new Matrix4f().translate((float) c.x * u, (float) c.y * u, (float) c.z * u).rotate(Rot.q(p.rot())).scale(e);
        if (seule) m.translate(0, 0, (16 - p.bion().ep()) / 128f);
        else if (p.montee() && p.bion().plaque()) m.translate(0, 0, (8 - p.bion().ep() / 2f) / 128f);   // son dessin est mesuré depuis le milieu de sa case
        return m;
    }
    private static List<BakedQuad> placer(List<BakedQuad> brut, Pose p, boolean seule, int cases) {
        Quaternionf q = Rot.q(p.rot()); Matrix4f m = place(p, seule, cases);
        IQuadTransformer tr = QuadTransformers.applying(new Transformation(m));
        List<BakedQuad> l = new ArrayList<>(brut.size());
        for (BakedQuad o : brut) {
            BakedQuad n = tr.process(o);
            Vector3f v = q.transform(new Vector3f(o.getDirection().getStepX(), o.getDirection().getStepY(), o.getDirection().getStepZ()));
            l.add(new BakedQuad(n.getVertices(), -1, Direction.getNearest(v.x, v.y, v.z), n.getSprite(), n.isShade(), false));
        }
        return List.copyOf(l);
    }
    @Override public boolean useAmbientOcclusion() { return false; }
    @Override public TextureAtlasSprite getParticleIcon(ModelData d) { BakedModel m = modeles.get(lieu("cubion")); return m == null ? super.getParticleIcon(d) : m.getParticleIcon(ModelData.EMPTY); }

    /** Le cubion en main montre ce qu'il contient. */
    static class Contenu extends BakedModelWrapper<BakedModel> {
        static final Map<CustomData, BakedModel> VUS = new ConcurrentHashMap<>();
        Contenu(BakedModel b) { super(b); }
        @Override public ItemOverrides getOverrides() {
            return new ItemOverrides() {
                @Override public BakedModel resolve(BakedModel m, ItemStack s, ClientLevel l, LivingEntity e, int g) {
                    CustomData d = Paquet.de(s);
                    if (d.isEmpty()) return m;
                    if (VUS.size() > 256) VUS.clear();
                    return VUS.computeIfAbsent(d, k -> new Garni(originalModel, k));
                }
            };
        }
    }
    static class Garni extends BakedModelWrapper<BakedModel> {
        final List<BakedQuad> plus = new ArrayList<>();
        Garni(BakedModel b, List<BakedQuad> q) { super(b); plus.addAll(q); }
        Garni(BakedModel b, CustomData d) {
            super(b);
            // le modèle en main fait 0,62 bloc et son milieu est à 0,5
            IQuadTransformer tr = QuadTransformers.applying(new Transformation(new Matrix4f().translate(.5f, .5f, .5f).scale(.62f).translate(-.5f, -.5f, -.5f)));
            for (Posee p : Paquet.contenu(d)) for (BakedQuad q : quads(p.pose, false, false, Pose.CUBION, teinte(p.reglage))) plus.add(tr.process(q));
        }
        @Override public List<BakedQuad> getQuads(BlockState s, Direction c, RandomSource r) { if (c != null) return super.getQuads(s, c, r); List<BakedQuad> l = new ArrayList<>(super.getQuads(s, null, r)); l.addAll(plus); return l; }
        @Override public List<BakedQuad> getQuads(BlockState s, Direction c, RandomSource r, ModelData d, RenderType t) { return getQuads(s, c, r); }
        @Override public BakedModel applyTransform(net.minecraft.world.item.ItemDisplayContext t, com.mojang.blaze3d.vertex.PoseStack ps, boolean g) { super.applyTransform(t, ps, g); return this; }
        @Override public List<BakedModel> getRenderPasses(ItemStack s, boolean f) { return List.of(this); }
        @Override public List<RenderType> getRenderTypes(ItemStack s, boolean f) { return originalModel.getRenderTypes(s, f); }
    }
}
