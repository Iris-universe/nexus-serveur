package nexus.client;

import com.google.gson.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.block.model.*;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.client.model.*;
import net.neoforged.neoforge.client.model.data.ModelData;
import net.neoforged.neoforge.client.model.pipeline.QuadBakingVertexConsumer;
import net.neoforged.neoforge.network.PacketDistributor;
import nexus.*;

/** L'apparence d'une pièce d'univers : des boîtes colorées en mm, demandées au serveur par leur empreinte, vérifiées, puis cuites comme le reste. */
final class Boites {
    private static final Map<String, float[][]> RECUES = new ConcurrentHashMap<>(), FINES = new ConcurrentHashMap<>();
    private static final Map<String, String> EMPREINTES = new ConcurrentHashMap<>();
    /** Les circuits, par empreinte, et si on les montre brasés. */
    private static final Map<String, Circuit> CIRCUITS = new ConcurrentHashMap<>(); private static final Set<String> BRASES = ConcurrentHashMap.newKeySet();
    static { Circuit.recus = k -> { String e = EMPREINTES.get(k); return e == null ? null : CIRCUITS.get(e); }; }
    /** Le shader de l'univers d'une pièce, par empreinte (Shaders). */ private static final Map<String, String> SHADERS = new ConcurrentHashMap<>();
    static String shader(String id) { String e = EMPREINTES.get(id); return e == null ? null : SHADERS.get(e); }
    private static final Set<String> DEMANDEES = new HashSet<>();

    /** Le serveur a dit quelles pièces existent : on ne demande que les apparences qu'on n'a pas. */
    static void pieces(Reseau.Pieces p) {
        Map<String, String> avant = Map.copyOf(EMPREINTES); boolean davance = Bascule.prepare(), change = false;
        // d'avance, on ajoute à côté de celles du monde où l'on est encore ; à l'échange elles sont déjà toutes là, et rien n'est à refaire
        if (davance) { DEMANDEES.clear(); for (var x : p.liste()) EMPREINTES.putIfAbsent(x.id(), x.empreinte()); } else { EMPREINTES.clear(); for (var x : p.liste()) { EMPREINTES.put(x.id(), x.empreinte()); change |= !x.empreinte().equals(avant.get(x.id())); } if (change) vider(); }
        for (String e : new LinkedHashSet<>(EMPREINTES.values())) if (!RECUES.containsKey(e) && DEMANDEES.add(e)) PacketDistributor.sendToServer(new Reseau.Demander(e));
        if (DEMANDEES.isEmpty() && !davance && (change || !Bascule.enCours())) redessiner();
    }
    /** Une seule de plus : rien n'est redessiné, elle n'est encore posée nulle part. */
    static void piece(Reseau.PieceNeuve p) { EMPREINTES.put(p.piece().id(), p.piece().empreinte()); if (!RECUES.containsKey(p.piece().empreinte())) cuire(p.piece().empreinte(), p.boites()); }
    static void recue(Reseau.Apparence a) {
        if (!DEMANDEES.remove(a.empreinte())) return;
        cuire(a.empreinte(), a.boites());
        if (DEMANDEES.isEmpty()) { vider(); redessiner(); }
    }
    /** L'autre côté d'une porte : on le garde sous son empreinte. En arrivant là-bas, rien à attendre. */
    static void preparer(Reseau.Preparer a) { if (RECUES.size() < 4096 && !RECUES.containsKey(a.empreinte())) cuire(a.empreinte(), a.boites()); }
    private static void cuire(String empreinte, byte[] brut) {
        if (Univers.empreinte(brut).equals(empreinte)) try {
            JsonElement j = JsonParser.parseString(new String(brut, StandardCharsets.UTF_8)); if (j.isJsonObject()) { JsonObject o = j.getAsJsonObject(); if (o.has("glsl")) { String g = o.get("glsl").getAsString(); SHADERS.put(empreinte, g); Shaders.preparer(g); } if (o.has("pcb")) { CIRCUITS.put(empreinte, Circuit.lire(o.getAsJsonObject("pcb"))); if (o.get("brasee").getAsBoolean()) BRASES.add(empreinte); } j = o.get("boites"); } JsonArray l = j.getAsJsonArray();
            // avec un détail : [boîtes du décor, boîtes en main]
            if (l.get(0).getAsJsonArray().get(0).isJsonArray()) { FINES.put(empreinte, boites(l.get(1).getAsJsonArray())); l = l.get(0).getAsJsonArray(); }
            RECUES.put(empreinte, boites(l));
        } catch (RuntimeException e) { com.mojang.logging.LogUtils.getLogger().warn("Apparence illisible {}", empreinte); }
    }
    private static float[][] boites(JsonArray l) {
        float[][] b = new float[Math.min(l.size(), 256)][];
        for (int i = 0; i < b.length; i++) { JsonArray x = l.get(i).getAsJsonArray(); b[i] = new float[8]; for (int k = 0; k < 6; k++) b[i][k] = x.get(k).getAsFloat(); b[i][6] = Integer.parseInt(x.get(6).getAsString().substring(1), 16); b[i][7] = x.get(7).getAsFloat(); }
        return b;
    }
    static void quitter() { if (Bascule.enCours()) return; DEMANDEES.clear(); EMPREINTES.clear(); }
    static boolean completes() { return DEMANDEES.isEmpty(); }
    private static void vider() { EnsembleVue.vider(); CadreModele.vider(); EnMain.VUS.clear(); }
    private static void redessiner() { var r = Minecraft.getInstance().levelRenderer; if (Minecraft.getInstance().level != null) r.allChanged(); }

    /** Milieu à l'origine (pour une face, celui de sa case de 16 mm), 128 mm = 1, comme les vraies formes. null : pas encore arrivée. */
    static List<BakedQuad> quads(String id, boolean on) { return quads(id, on, false); }
    static List<BakedQuad> quads(String id, boolean on, boolean fin) {
        var bion = Catalogue.bion(id); String e = EMPREINTES.get(id); float[][] l = e == null ? null : fin && FINES.containsKey(e) ? FINES.get(e) : RECUES.get(e);
        if (bion == null || l == null) return null;
        List<BakedQuad> q = new ArrayList<>(l.length * 6); var t = bion.taille();
        for (float[] b : l) { float[] p = new float[6]; for (int i = 0; i < 6; i++) p[i] = (b[i] - (i % 3 == 2 && bion.plaque() ? 8 : t.get(i % 3) / 2f)) / 128; for (Direction d : Direction.values()) q.add(cote(p, d, (int) b[6], on && b[7] == 1, b[7] >= 2 ? (int) b[7] : -1)); }
        Circuit c = CIRCUITS.get(e); if (c != null) { boolean b = BRASES.contains(e); float x = 0, y = 0, z = 0; if (b) { var m = c.montee(); x = m.x; y = m.y; z = m.z; for (float[] o : m.composants) { float[] p = new float[6]; for (int i = 0; i < 6; i++) p[i] = (o[i] - t.get(i % 3) / 2f) / 128; for (Direction d : Direction.values()) q.add(cote(p, d, (int) o[6], false, -1)); } }
            for (var p : c.dessin(b, fin)) { float[] s = coins(p, x, y, z); for (int i = 0; i < 12; i++) s[i] = (s[i] - t.get(i % 3) / 2f) / 128; q.add(plat(s, p.face() == 0 ? Direction.UP : Direction.DOWN, p.couleur())); } }
        Clips.ajouter(q, bion, on, fin); return List.copyOf(q);
    }
    /** Ses boîtes telles quelles : mm, couleur, marque (1 s'allume, 2 prend la teinte du filament, 3 bouge à part). null : pas encore là. */
    static float[][] brutes(String id) { String e = EMPREINTES.get(id); return e == null ? null : RECUES.get(e); }
    private static BakedQuad cote(float[] b, Direction d, int couleur, boolean brille, int marque) {
        var s = NexusClient.image("blanc"); var v = new QuadBakingVertexConsumer(); v.setSprite(s); v.setDirection(d); v.setTintIndex(marque); v.setShade(!brille);
        int a = d.getAxis().ordinal(), u = (a + 1) % 3, w = (a + 2) % 3; boolean plus = d.getAxisDirection() == Direction.AxisDirection.POSITIVE; float c = s.getU(.5f), f = s.getV(.5f);
        for (int i = 0; i < 4; i++) {
            int k = plus ? i : 3 - i; float[] p = new float[3]; p[a] = plus ? b[a + 3] : b[a]; p[u] = k == 1 || k == 2 ? b[u + 3] : b[u]; p[w] = k >= 2 ? b[w + 3] : b[w];
            v.addVertex(p[0], p[1], p[2]).setColor(couleur >> 16 & 255, couleur >> 8 & 255, couleur & 255, 255).setUv(c, f).setUv1(0, 10).setLight(brille ? net.minecraft.client.renderer.LightTexture.FULL_BRIGHT : 0).setNormal(d.getStepX(), d.getStepY(), d.getStepZ());
        }
        return v.bakeQuad();
    }

    /** Les quatre coins d'un bout de cuivre, en mm, la plaque posée en (x, y, z). */
    static float[] coins(Circuit.Plaque p, float x, float y, float z) { float[] s = new float[12]; float h = p.face() == 0 ? y + Circuit.EP + p.h() : y - p.h(); for (int i = 0; i < 4; i++) { s[3 * i] = x + p.c()[2 * i]; s[3 * i + 1] = h; s[3 * i + 2] = z + p.c()[2 * i + 1]; } return s; }
    private static BakedQuad plat(float[] p, Direction d, int couleur) {
        var s = NexusClient.image("blanc"); var v = new QuadBakingVertexConsumer(); v.setSprite(s); v.setDirection(d); v.setTintIndex(-1); v.setShade(true); float c = s.getU(.5f), f = s.getV(.5f);
        for (int i = 0; i < 4; i++) v.addVertex(p[3 * i], p[3 * i + 1], p[3 * i + 2]).setColor(couleur >> 16 & 255, couleur >> 8 & 255, couleur & 255, 255).setUv(c, f).setUv1(0, 10).setLight(0).setNormal(0, d.getStepY(), 0); return v.bakeQuad();
    }

    /** L'objet générique prend en main la forme de la pièce qu'il porte. */
    static final class EnMain extends BakedModelWrapper<BakedModel> {
        static final Map<String, BakedModel> VUS = new ConcurrentHashMap<>();
        EnMain(BakedModel b) { super(b); }
        @Override public ItemOverrides getOverrides() {
            return new ItemOverrides() {
                @Override public BakedModel resolve(BakedModel m, ItemStack s, ClientLevel l, LivingEntity e, int g) {
                    String id = s.getOrDefault(Registre.ID_PIECE.get(), ""); var dedans = Paquet.contenu(Paquet.de(s)); int teinte = CadreModele.teinte(Paquet.de(s).copyTag().getCompound("r")); var reg = Paquet.de(s).copyTag().getCompound("r"); boolean mon = reg.contains("mon"); String cle = dedans.isEmpty() && !mon ? id + teinte : id + Paquet.de(s).hashCode(); if (VUS.size() > 512) VUS.clear(); BakedModel v = VUS.get(cle); if (v != null) return v;
                    var q = quads(id, false, true); if (q == null) return m; if (mon) { int non = Clips.absents(Catalogue.bion(id), reg); q = new ArrayList<>(q); q.removeIf(x -> x.getTintIndex() >= Clips.MARQUE && (non >> x.getTintIndex() - Clips.MARQUE & 1) != 0); q.addAll(Clips.montage(Catalogue.bion(id), reg)); } q = CadreModele.teindre(q, teinte, false);
                    var tr = QuadTransformers.applying(new com.mojang.math.Transformation(new org.joml.Matrix4f().translate(.5f, .5f, .5f).scale(.62f * 128 / Catalogue.bion(id).mm())));
                    if (!dedans.isEmpty()) { q = new ArrayList<>(q); var t = Catalogue.bion(id).enMm(); var ici = QuadTransformers.applying(new com.mojang.math.Transformation(new org.joml.Matrix4f().translate(-t[0] / 256f, -t[1] / 256f, -t[2] / 256f))); for (Posee p : dedans) for (BakedQuad x : CadreModele.quads(p.pose, false, false, Pose.CUBION, CadreModele.teinte(p.reglage))) q.add(ici.process(x)); }
                    v = new Forme(originalModel, q.stream().map(tr::process).toList(), Circuit.de(id) != null || id.endsWith("-brasee")); ((Forme) v).porte = Tenue.place(s) >= 0; VUS.put(cle, v); return v;
                }
            };
        }
    }
    static final class Forme extends BakedModelWrapper<BakedModel> {
        private final List<BakedQuad> quads; private final boolean circuit; /** Un vêtement : sur la tête, Tenues le dessine, pas le jeu. */ boolean porte; /** Vu de trois quarts, grossi d'autant dans une case d'inventaire ; 0 : comme les autres objets. */ float gui;
        Forme(BakedModel b, List<BakedQuad> q, boolean circuit) { super(b); quads = q; this.circuit = circuit; }
        @Override public List<BakedQuad> getQuads(BlockState s, Direction c, RandomSource r) { return c == null ? quads : List.of(); }
        @Override public List<BakedQuad> getQuads(BlockState s, Direction c, RandomSource r, ModelData d, RenderType t) { return getQuads(s, c, r); }
        @Override public BakedModel applyTransform(net.minecraft.world.item.ItemDisplayContext t, com.mojang.blaze3d.vertex.PoseStack ps, boolean g) { if (porte && t == net.minecraft.world.item.ItemDisplayContext.HEAD) { ps.scale(0, 0, 0); return this; }
            // une icône de circuit se regarde de dessus, pas par la tranche
            if (circuit && t == net.minecraft.world.item.ItemDisplayContext.GUI) { ps.mulPose(new org.joml.Quaternionf().rotationX(1.1f).rotateY(-.35f)); ps.scale(1.35f, 1.35f, 1.35f); } else if (gui > 0 && t == net.minecraft.world.item.ItemDisplayContext.GUI) { ps.mulPose(new org.joml.Quaternionf().rotationX((float) Math.PI / 6).rotateY((float) Math.PI * 1.25f)); ps.scale(gui, gui, gui); } else super.applyTransform(t, ps, g); return this; }
        @Override public List<BakedModel> getRenderPasses(ItemStack s, boolean f) { return List.of(this); }
        @Override public List<RenderType> getRenderTypes(ItemStack s, boolean f) { return originalModel.getRenderTypes(s, f); }
        @Override public TextureAtlasSprite getParticleIcon() { return NexusClient.image("blanc"); }
    }
    private Boites() {}
}
