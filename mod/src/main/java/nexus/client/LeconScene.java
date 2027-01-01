package nexus.client;

import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.*;
import com.mojang.math.Axis;
import java.util.*;
import java.util.regex.Pattern;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.renderer.*;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.texture.*;
import net.minecraft.client.resources.PlayerSkin;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.commands.arguments.blocks.BlockStateParser;
import net.minecraft.core.*;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.RandomSource;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.item.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.*;
import net.neoforged.neoforge.client.event.RegisterShadersEvent;
import net.neoforged.neoforge.client.extensions.common.IClientFluidTypeExtensions;
import net.neoforged.neoforge.client.model.data.ModelData;
import nexus.*;
import nexus.Lecon.Geste;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.joml.Vector4f;

/**
 * Une scène (Lecon), dessinée avec les vraies formes du jeu : les pièces telles que leur modèle les cuit, les blocs et les objets du pack du joueur, son personnage.
 * L'image à l'heure t ne dépend que de t : `mettre` repart de zéro et rejoue tous les gestes commencés. C'est ce qui permet de reculer et de sauter. Le site fait le même calcul (wiki/page/scene.js).
 */
final class LeconScene implements AutoCloseable {
    /** Le champ de vision vertical du format. */ private static final float CHAMP = (float) Math.toRadians(32); private static final int PIECES_MAX = 1200;
    /** Ces pièces ont une partie mobile qui n'est pas une roue : elle reste en place. */ private static final Pattern PAS_ROND = Pattern.compile(".*(patte|chenille|antenne-deployable|panneau-depliant|tete|fraise)$");
    private static ShaderInstance nuanceur, porte;
    static void nuanceurs(RegisterShadersEvent e) {
        try { e.registerShader(new ShaderInstance(e.getResourceProvider(), Registre.id("lecon"), DefaultVertexFormat.POSITION_TEX_COLOR_NORMAL), s -> nuanceur = s); e.registerShader(new ShaderInstance(e.getResourceProvider(), Registre.id("lecon_porte"), DefaultVertexFormat.POSITION_TEX), s -> porte = s); } catch (java.io.IOException x) { throw new java.io.UncheckedIOException(x); }
    }
    static boolean prete() { return nuanceur != null && porte != null; }

    // --- les formes, cuites une fois ----------------------------------------------------------------------------------------------------------
    private static final class Forme { VertexBuffer fixe, mobile; final Vector3f min = new Vector3f(1e9f), max = new Vector3f(-1e9f), axe = new Vector3f(); int tour = 1; void jeter() { if (fixe != null) fixe.close(); if (mobile != null) mobile.close(); } }
    private final Map<Object, Forme> formes = new HashMap<>();
    private Forme forme(Object cle, List<BakedQuad> l, int teinte, boolean roues) {
        return formes.computeIfAbsent(cle, k -> {
            Forme f = new Forme(); List<BakedQuad> fixe = new ArrayList<>(), mobile = new ArrayList<>(); for (BakedQuad q : l) { (roues && q.getTintIndex() == 3 ? mobile : fixe).add(q); borner(q, f.min, f.max); } if (l.isEmpty()) { f.min.zero(); f.max.zero(); return f; }
            if (!mobile.isEmpty()) { Vector3f a = new Vector3f(1e9f), b = new Vector3f(-1e9f); for (BakedQuad q : mobile) borner(q, a, b); a.add(b, f.axe).mul(.5f); Vector3f d = b.sub(a, new Vector3f()); f.tour = d.x <= d.y && d.x <= d.z ? 0 : d.y <= d.z ? 1 : 2; f.mobile = cuire(mobile, teinte, f.axe); }
            f.fixe = cuire(fixe, teinte, new Vector3f()); return f;
        });
    }
    private static void borner(BakedQuad q, Vector3f min, Vector3f max) { int[] v = q.getVertices(); int n = v.length / 4; for (int i = 0; i < 4; i++) { Vector3f p = new Vector3f(Float.intBitsToFloat(v[i * n]), Float.intBitsToFloat(v[i * n + 1]), Float.intBitsToFloat(v[i * n + 2])); min.min(p); max.max(p); } }
    /** teinte : la couleur que le jeu donnerait aux faces teintées (l'herbe, les feuilles) ; -1 : aucune. */
    private static VertexBuffer cuire(List<BakedQuad> l, int teinte, Vector3f o) {
        if (l.isEmpty()) return null; BufferBuilder b = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX_COLOR_NORMAL);
        for (BakedQuad q : l) {
            int[] v = q.getVertices(); int n = v.length / 4; Vector3f[] p = new Vector3f[4]; for (int i = 0; i < 4; i++) p[i] = new Vector3f(Float.intBitsToFloat(v[i * n]), Float.intBitsToFloat(v[i * n + 1]), Float.intBitsToFloat(v[i * n + 2])).sub(o);
            Vector3f u = p[2].sub(p[0], new Vector3f()).cross(p[3].sub(p[1], new Vector3f())); if (u.lengthSquared() < 1e-16f) u.set(0, 1, 0); u.normalize(); boolean teint = teinte >= 0 && q.isTinted();
            for (int i = 0; i < 4; i++) { int c = v[i * n + 3], r = c & 255, g = c >> 8 & 255, bl = c >> 16 & 255; if (teint) { r = r * (teinte >> 16 & 255) / 255; g = g * (teinte >> 8 & 255) / 255; bl = bl * (teinte & 255) / 255; } b.addVertex(p[i].x, p[i].y, p[i].z).setUv(Float.intBitsToFloat(v[i * n + 4]), Float.intBitsToFloat(v[i * n + 5])).setColor(r, g, bl, (v[i * n + 6] & 0xF000F0) != 0 ? 100 : 255).setNormal(u.x, u.y, u.z); }
        }
        return Rendu.envoyer(b);
    }

    // --- ce qui est posé ------------------------------------------------------------------------------------------------------------------------
    /** Ce que la carte graphique ne garde pas : un coffre, un personnage, un objet du jeu. */ private interface Vivant { void dessiner(PoseStack ps, MultiBufferSource b, Objet o); }
    static final class Piece { /** Son nom, pour le dire quand on la montre ; null : rien. */ String sujet; Forme eteinte, allumee; final Matrix4f base = new Matrix4f(), la = new Matrix4f(); Vivant vivant; Vector3f min, max; Posee posee; float seuil; boolean vue, on; float angle; }
    static final class Objet {
        final Geste g; final List<Piece> p = new ArrayList<>(); final Vector3f c = new Vector3f(), s = new Vector3f(); boolean passage, visible; float ouvre, lueur, pas, allure; int couleur; final Vector3f ici = new Vector3f();
        // l'état à l'heure t, refait à chaque image
        final Vector3f de = new Vector3f(); final Matrix4f tours = new Matrix4f(); int allume; float depuis, anime, ferme, parti; int halo; Geste dehors, montre;
        Objet(Geste g) { this.g = g; } void zero() { de.zero(); tours.identity(); allume = -1; halo = -1; anime = ferme = parti = pas = allure = 0; dehors = montre = null; }
    }
    final Lecon l; private final Map<String, Objet> objets = new LinkedHashMap<>(); private final Map<Geste, ItemStack> jetes = new IdentityHashMap<>(); private final boolean completes;
    float vx, vy, vz, loin, tour, haut; /** Ce que le joueur a tourné et approché, en plus de la caméra de la scène. */ float dTour, dHaut, dLoin = 1; private float t;
    private final Matrix4f vue = new Matrix4f(), projection = new Matrix4f(); private final Vector3f oeil = new Vector3f();
    private PlayerModel<?> corps; private ResourceLocation peau;

    LeconScene(Lecon l) {
        this.l = l; completes = Boites.completes(); Map<BlockPos, List<Pose>> voisines = new HashMap<>(); int n = 0;
        for (Geste g : l.gestes) {
            if (g.fait.equals("jette")) jetes.put(g, LeconsVues.objet(g.id)); if (!g.fait.equals("pose") && !g.fait.equals("passage")) continue; Objet o = new Objet(g); objets.put(g.nom, o);
            if (g.fait.equals("passage")) { o.passage = true; o.c.set(g.ou); o.s.set(g.large[0], g.large[1], .1f); continue; }
            contenu(g, o.p, voisines); if (g.seulement != null) { List<Piece> tous = List.copyOf(o.p); o.p.clear(); for (int i : g.seulement) if (i < tous.size()) o.p.add(tous.get(i)); } if ((n += o.p.size()) > PIECES_MAX) { o.p.clear(); continue; }
        }
        // la forme se cuit ici, une fois la scène entière connue : une face seule se colle à son mur, dans un cubion elle flotte à sa place
        for (Objet o : objets.values()) { Vector3f min = new Vector3f(1e9f), max = new Vector3f(-1e9f); for (Piece p : o.p) { if (p.posee != null) cuirePose(p, voisines); if (p.eteinte != null) { p.min = p.eteinte.min; p.max = p.eteinte.max; } if (o.g.taille != 1) { Vector3f m = p.min.add(p.max, new Vector3f()).mul(.5f); p.base.translate(m).scale(o.g.taille).translate(m.negate()); } coins(p, p.base, min, max); } if (!o.p.isEmpty()) { min.add(max, o.c).mul(.5f); max.sub(min, o.s); } }
    }
    /** Une apparence n'était pas encore arrivée du serveur : à refaire dès qu'elle est là. */ boolean aRefaire() { return !completes && Boites.completes(); }
    private static void coins(Piece p, Matrix4f m, Vector3f min, Vector3f max) { for (int i = 0; i < 8; i++) { Vector3f v = m.transformPosition(new Vector3f((i & 1) == 0 ? p.min.x : p.max.x, (i & 2) == 0 ? p.min.y : p.max.y, (i & 4) == 0 ? p.min.z : p.max.z)); min.min(v); max.max(v); } }

    /** Toutes ses pièces existent dans cet univers. */
    static boolean possible(Lecon l) {
        for (Geste g : l.gestes) { if (!g.fait.equals("pose") || g.par != null) continue; if (g.machine != null) { var d = Ensembles.tous().get(g.machine); Ensemble e = d == null ? null : d.ensemble(); if (e == null) return false; } else if (g.jeu != null) { if (etat(g.jeu) == null) return false; } else if (g.forme != null) { if (!g.forme.equals("joueur") && !NexusClient.DECORS.contains(decor(g.forme))) return false; } else if (Catalogue.bion(nu(g.id)) == null && bloc(g.id) == null) return false; else if ((g.c != null || g.mm != null) && Catalogue.bion(nu(g.id)) == null) return false; }
        return true;
    }
    private static String decor(String f) { return f.startsWith("nexus:block/") ? f.substring(12) : ""; } private static String nu(String id) { return id.startsWith("nexus:") ? id.substring(6) : id; }
    private static Block bloc(String id) { ResourceLocation r = ResourceLocation.tryParse(LeconsVues.complet(id)); return r == null ? null : BuiltInRegistries.BLOCK.getOptional(r).orElse(null); }
    private static BlockState etat(String s) { try { return BlockStateParser.parseForBlock(BuiltInRegistries.BLOCK.asLookup(), s, false).blockState(); } catch (com.mojang.brigadier.exceptions.CommandSyntaxException e) { return null; } }

    private void contenu(Geste g, List<Piece> l, Map<BlockPos, List<Pose>> voisines) {
        float x = g.bloc[0], y = g.bloc[1], z = g.bloc[2]; Matrix4f ou = new Matrix4f().translate(x + .5f, y + .5f, z + .5f).rotate(Rot.q(g.rot));
        if (g.machine != null) { machine(Ensembles.tous().get(g.machine).ensemble(), new Vector3f(x, y, z), l, voisines); return; }
        if (g.par != null) { Vec3 a = new Vec3(new Vector3f(g.par[0]).add(x, y, z)), b = new Vec3(new Vector3f(g.par[1]).add(x, y, z)); Piece p = new Piece(); p.sujet = "nexus:cable"; p.eteinte = p.allumee = forme(List.of("cable", a, b), cable(a, b, 0), -1, false); l.add(p); return; }
        if (g.jeu != null) { BlockState s = etat(g.jeu); if (s != null) { Piece p = bloc(s, ou.translate(-.5f, -.5f, -.5f)); p.sujet = BuiltInRegistries.BLOCK.getKey(s.getBlock()).toString(); l.add(p); } return; }
        if (g.forme != null) { Piece p = new Piece(); if (g.forme.equals("joueur")) { joueur(p, new Matrix4f().translate(x + .5f, y, z + .5f).rotate(Rot.q(g.rot))); } else { String d = decor(g.forme); p.eteinte = p.allumee = forme("decor/" + d, CadreModele.bruts(d), -1, false); p.base.set(ou.translate(-.5f, -.5f, -.5f)); } l.add(p); return; }
        String id = nu(g.id); if (g.c != null || g.mm != null) { l.add(posee(new Posee(g.mm != null ? Pose.exacte(id, g.mm[0], g.mm[1], g.mm[2], g.rot) : new Pose(id, g.c[0], g.c[1], g.c[2], g.rot), new CompoundTag()), new Vector3f(x, y, z), voisines)); return; }
        if (Catalogue.bion(id) != null) { Piece p = new Piece(); p.sujet = LeconsVues.complet(id); boolean r = !PAS_ROND.matcher(id).matches(); p.eteinte = forme(id, CadreModele.bruts(id), -1, r); p.allumee = allumee(id, new CompoundTag(), r, p.eteinte); p.base.set(ou.scale(.125f)); l.add(p); return; }
        Piece p = bloc(bloc(g.id).defaultBlockState(), ou.translate(-.5f, -.5f, -.5f)); p.sujet = LeconsVues.complet(g.id); l.add(p);
    }
    private static Piece posee(Posee q, Vector3f o, Map<BlockPos, List<Pose>> voisines) { Piece p = new Piece(); p.posee = q; p.sujet = LeconsVues.complet(q.pose.id()); p.base.translation(o); voisines.computeIfAbsent(BlockPos.containing(o.x, o.y, o.z), k -> new ArrayList<>()).add(q.pose); return p; }
    private void cuirePose(Piece p, Map<BlockPos, List<Pose>> voisines) {
        Pose q = p.posee.pose; String id = q.id(); var b = q.bion(); boolean r = !PAS_ROND.matcher(id).matches() && b.accueil() != 11 && b.accueil() != 13; Vector3f o = p.base.getTranslation(new Vector3f()); boolean seule = !q.montee() && b.plaque() && voisines.getOrDefault(BlockPos.containing(o.x, o.y, o.z), List.of()).stream().noneMatch(x -> x.contient(q));
        int t = CadreModele.teinte(p.posee.reglage); p.eteinte = forme(id + "/" + t, CadreModele.teindre(CadreModele.bruts(id), t, id.equals("cubion")), -1, r); p.allumee = allumee(id, p.posee.reglage, r, p.eteinte); p.base.mul(CadreModele.place(q, seule, Pose.N));
    }
    private Forme allumee(String id, CompoundTag g, boolean r, Forme sinon) {
        var b = Catalogue.bion(id); List<BakedQuad> l = CadreModele.bruts(id + "_on"); if (b.leds() > 0) { l = new ArrayList<>(CadreModele.bruts(id)); l.addAll(Matrice.leds(b.leds(), g)); } if (l.isEmpty()) return sinon; int t = CadreModele.teinte(g); return forme(id + "_on/" + g, CadreModele.teindre(l, t, id.equals("cubion")), -1, r);
    }
    /** Dans l'ordre de son fichier : les blocs et leurs pièces, les cubions roulants, puis les câbles. « seulement » compte dans cet ordre-là. */
    private void machine(Ensemble e, Vector3f o, List<Piece> l, Map<BlockPos, List<Pose>> voisines) {
        Set<BlockPos> tuyaux = new HashSet<>(); for (var b : e.blocs()) if (b.genre().equals(Ensemble.TUYAU)) tuyaux.add(b.ou());
        for (var b : e.blocs()) { Vector3f k = new Vector3f(o).add(b.ou().getX(), b.ou().getY(), b.ou().getZ());
            if (b.genre().equals(Ensemble.TUYAU)) { int m = 0; for (Direction d : Direction.values()) if (tuyaux.contains(b.ou().relative(d))) m |= 1 << d.get3DDataValue(); m |= (b.coupes() & m) << 6; Piece p = new Piece(); p.sujet = "nexus:tuyau"; p.eteinte = p.allumee = forme("tuyau/" + m, TuyauModele.faire(m), -1, false); p.base.translation(k); l.add(p); }
            else if (b.genre().equals(Ensemble.ANNEAU)) { Piece p = bloc(Registre.ANNEAU.get().defaultBlockState(), new Matrix4f().translation(k)); p.sujet = "nexus:anneau"; l.add(p); }
            else for (Posee q : b.poses()) l.add(posee(q, k, voisines)); }
        for (var r : e.roulants()) { Vector3f k = new Vector3f(o).add(r.ou().getX(), r.ou().getY(), r.ou().getZ()); Pose f = new Pose(Ensemble.FRAME, 28, 28, 28, Rot.de(r.vers())); CompoundTag t = new CompoundTag(); net.minecraft.nbt.ListTag d = new net.minecraft.nbt.ListTag(); for (Posee q : r.poses()) d.add(q.ecrire()); t.put("dedans", d); for (Posee q : Paquet.ouvrir(f, net.minecraft.world.item.component.CustomData.of(t))) l.add(posee(q, k, voisines)); }
        for (var f : e.fils()) { Vec3 a = bout(e, f.a(), f.pa(), o), b = bout(e, f.b(), f.pb(), o); Piece p = new Piece(); p.sujet = "nexus:cable"; p.eteinte = p.allumee = forme(List.of("cable", a, b), cable(a, b, o.y), -1, false); l.add(p); }
    }
    private static Vec3 bout(Ensemble e, int b, int p, Vector3f o) {
        var k = e.blocs().get(b); double x = o.x + k.ou().getX(), y = o.y + k.ou().getY(), z = o.z + k.ou().getZ(); if (k.poses().isEmpty()) return new Vec3(x + .5, y + .5, z + .5); Pose q = k.poses().get(p).pose;
        for (var a : q.bion().montage().accroches()) if (a.type().equals("secteur")) { double[] v = Montage.point(q, a); return new Vec3(x + v[0] / 1024, y + v[1] / 1024, z + v[2] / 1024); } AABB c = q.boite(); return new Vec3(x + (c.minX + c.maxX) / 2, y + c.maxY, z + (c.minZ + c.maxZ) / 2);
    }
    /** La même courbe que dans le monde ; il traîne sur le tapis au lieu de passer dessous. */
    private static List<BakedQuad> cable(Vec3 a, Vec3 b, double sol) {
        List<BakedQuad> l = new ArrayList<>(); double R = .012; Vec3 dir = b.subtract(a).normalize(), cote = Math.abs(dir.y) > .95 ? new Vec3(1, 0, 0) : dir.cross(new Vec3(0, 1, 0)).normalize(); Vec3 avant = null, sens = dir; int n = 24;
        for (int i = 1; i <= n; i++) { Vec3 p = sol(Electricite.point(a, b, (i - 1.) / n), sol + R), q = sol(Electricite.point(a, b, (double) i / n), sol + R); for (int f = 0; f < 6; f++) { Vec3[] c = new Vec3[2]; for (int k = 0; k < 2; k++) { double w = (f + k) * Math.PI / 3; c[k] = cote.scale(Math.cos(w) * R).add(0, Math.sin(w) * R, 0).add(cote.cross(dir).scale(0)); } l.add(quad(p.add(c[0]), p.add(c[1]), q.add(c[1]), q.add(c[0]), 0x23262F)); } }
        return l;
    }
    private static Vec3 sol(Vec3 p, double y) { return p.y < y ? new Vec3(p.x, y, p.z) : p; }
    private static BakedQuad quad(Vec3 a, Vec3 b, Vec3 c, Vec3 d, int couleur) { TextureAtlasSprite s = NexusClient.blanc(); int[] v = new int[32]; Vec3[] p = {a, b, c, d}; for (int i = 0; i < 4; i++) { v[i * 8] = Float.floatToRawIntBits((float) p[i].x); v[i * 8 + 1] = Float.floatToRawIntBits((float) p[i].y); v[i * 8 + 2] = Float.floatToRawIntBits((float) p[i].z); v[i * 8 + 3] = 0xFF000000 | (couleur & 255) << 16 | couleur & 0xFF00 | couleur >> 16 & 255; v[i * 8 + 4] = Float.floatToRawIntBits(s.getU(.5f)); v[i * 8 + 5] = Float.floatToRawIntBits(s.getV(.5f)); } return new BakedQuad(v, -1, Direction.UP, s, true); }

    /** Un bloc du jeu, avec les images du joueur. Un coffre, une enseigne : c'est le jeu qui les dessine. */
    private Piece bloc(BlockState s, Matrix4f base) {
        Piece p = new Piece(); p.base.set(base); var f = s.getFluidState(); if (!f.isEmpty() && s.getBlock() instanceof LiquidBlock) { var x = IClientFluidTypeExtensions.of(f); int c = x.getTintColor() & 0xFFFFFF; boolean lave = f.is(net.minecraft.tags.FluidTags.LAVA); p.eteinte = p.allumee = forme(s, liquide(Minecraft.getInstance().getModelManager().getAtlas(InventoryMenu.BLOCK_ATLAS).getSprite(x.getStillTexture()), c, lave), -1, false); return p; }
        if (s.getRenderShape() != RenderShape.MODEL) { p.min = new Vector3f(0, 0, 0); p.max = new Vector3f(1, 1, 1); p.vivant = (ps, b, o) -> Minecraft.getInstance().getBlockRenderer().renderSingleBlock(s, ps, b, LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY, ModelData.EMPTY, null); return p; }
        BlockState on = s.hasProperty(CadreBlock.LUMIERE) ? s.setValue(CadreBlock.LUMIERE, 15) : s.hasProperty(BlockStateProperties.LIT) ? s.setValue(BlockStateProperties.LIT, true) : s; p.eteinte = forme(s, quads(s), teinte(s), false); p.allumee = on == s ? p.eteinte : forme(on, quads(on), teinte(on), false); return p;
    }
    private static int teinte(BlockState s) { return Minecraft.getInstance().getBlockColors().getColor(s, null, null, 0) & 0xFFFFFF; }
    private static List<BakedQuad> quads(BlockState s) { BakedModel m = Minecraft.getInstance().getBlockRenderer().getBlockModel(s); List<BakedQuad> l = new ArrayList<>(); RandomSource r = RandomSource.create(42); for (Direction d : Direction.values()) { r.setSeed(42); l.addAll(m.getQuads(s, d, r, ModelData.EMPTY, null)); } r.setSeed(42); l.addAll(m.getQuads(s, null, r, ModelData.EMPTY, null)); return l; }
    private static List<BakedQuad> liquide(TextureAtlasSprite s, int c, boolean brille) {
        List<BakedQuad> l = new ArrayList<>(); float h = 14 / 16f; float[][][] f = {{{0, h, 0}, {0, h, 1}, {1, h, 1}, {1, h, 0}}, {{0, 0, 0}, {0, h, 0}, {1, h, 0}, {1, 0, 0}}, {{1, 0, 1}, {1, h, 1}, {0, h, 1}, {0, 0, 1}}, {{0, 0, 1}, {0, h, 1}, {0, h, 0}, {0, 0, 0}}, {{1, 0, 0}, {1, h, 0}, {1, h, 1}, {1, 0, 1}}}; float[][] u = {{0, 1}, {0, 0}, {1, 0}, {1, 1}};
        for (float[][] q : f) { int[] v = new int[32]; for (int i = 0; i < 4; i++) { for (int k = 0; k < 3; k++) v[i * 8 + k] = Float.floatToRawIntBits(q[i][k]); v[i * 8 + 3] = 0xFF000000 | (c & 255) << 16 | c & 0xFF00 | c >> 16 & 255; v[i * 8 + 4] = Float.floatToRawIntBits(s.getU(u[i][0])); v[i * 8 + 5] = Float.floatToRawIntBits(s.getV(u[i][1])); if (brille) v[i * 8 + 6] = LightTexture.FULL_BRIGHT; } l.add(new BakedQuad(v, -1, Direction.UP, s, true)); } return l;
    }
    /** Le personnage du joueur lui-même ; ses jambes suivent le chemin parcouru, donc elles reculent avec la scène. */
    private void joueur(Piece p, Matrix4f base) {
        var mc = Minecraft.getInstance(); if (corps == null) { PlayerSkin s = mc.player != null ? mc.player.getSkin() : net.minecraft.client.resources.DefaultPlayerSkin.get(mc.getGameProfile()); boolean fin = s.model() == PlayerSkin.Model.SLIM; corps = new PlayerModel<>(mc.getEntityModels().bakeLayer(fin ? ModelLayers.PLAYER_SLIM : ModelLayers.PLAYER), fin); corps.young = false; peau = s.texture(); }
        p.base.set(base); p.min = new Vector3f(-.3f, 0, -.2f); p.max = new Vector3f(.3f, 1.8f, .2f);
        p.vivant = (ps, b, o) -> { float a = (float) Math.sin(o.pas * 3.4) * .75f * o.allure; for (var m : List.of(corps.rightLeg, corps.rightPants)) m.xRot = a; for (var m : List.of(corps.leftLeg, corps.leftPants)) m.xRot = -a; for (var m : List.of(corps.rightArm, corps.rightSleeve)) { m.xRot = -a * .8f; m.zRot = .05f; } for (var m : List.of(corps.leftArm, corps.leftSleeve)) { m.xRot = a * .8f; m.zRot = -.05f; } ps.scale(-.9375f, -.9375f, .9375f); ps.translate(0, -1.501, 0); corps.renderToBuffer(ps, b.getBuffer(RenderType.entityCutoutNoCull(peau)), LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY); };
    }

    // --- l'heure t --------------------------------------------------------------------------------------------------------------------------------
    static float doux(float x) { x = Math.clamp(x, 0, 1); return x * x * (3 - 2 * x); } static float sort(float x) { x = 1 - Math.clamp(x, 0, 1); return 1 - x * x * x; }
    private static float part(float t, float a, float d) { return d > 0 ? Math.clamp((t - a) / d, 0, 1) : t >= a ? 1 : 0; }
    int etape(float t) { int i = 0; while (i + 1 < l.etapes.size() && l.etapes.get(i + 1).debut() <= t + 1e-4f) i++; return i; }
    private static Vector3f cote(String c, float n) { Direction d = Direction.from3DDataValue(Lecon.COTES.indexOf(c)); return new Vector3f(d.getStepX() * n, d.getStepY() * n, d.getStepZ() * n); }

    /** Toute la scène à l'heure t, sans rien garder d'avant. */
    void mettre(float t) {
        this.t = t; var v = l.vue; vx = v.vers()[0]; vy = v.vers()[1]; vz = v.vers()[2]; loin = v.loin(); tour = v.tour(); haut = v.haut(); objets.values().forEach(Objet::zero);
        for (Geste g : l.gestes) {
            if (t < g.t) continue; float k = part(t, g.t, g.en), e = doux(k);
            switch (g.fait) {
                case "vue" -> { if (!Float.isNaN(g.loin)) loin += (g.loin - loin) * e; if (!Float.isNaN(g.tour)) tour += (g.tour - tour) * e; if (!Float.isNaN(g.haut)) haut += (g.haut - haut) * e; if (g.vers != null) { vx += (g.vers[0] - vx) * e; vy += (g.vers[1] - vy) * e; vz += (g.vers[2] - vz) * e; } }
                case "bouge" -> { for (String n : g.noms) { Objet o = objets.get(n); o.de.add(g.de[0] * e, g.de[1] * e, g.de[2] * e); o.pas += (float) Math.hypot(g.de[0], g.de[2]) * e; if (k < 1) o.allure = Math.min(1, (float) Math.sin(Math.PI * k) * 2); } }
                case "tourne" -> { for (String n : g.noms) { Objet o = objets.get(n); Vector3f p = g.pivot != null ? new Vector3f(g.pivot) : new Vector3f(o.c); Quaternionf q = new Quaternionf().rotationAxis((float) Math.toRadians(g.deg) * e, g.axe.equals("x") ? 1 : 0, g.axe.equals("y") ? 1 : 0, g.axe.equals("z") ? 1 : 0); o.tours.mulLocal(new Matrix4f().translate(p).rotate(q).translate(p.negate())); } }
                case "allume" -> { for (String n : g.noms) { Objet o = objets.get(n); o.allume = g.unParUn > 0 ? (int) ((t - g.t) / g.unParUn) : Integer.MAX_VALUE; if (g.couleur >= 0) o.halo = g.couleur; if (g.montre != null) o.montre = g; o.depuis = g.t; } }
                case "eteint" -> { for (String n : g.noms) { Objet o = objets.get(n); o.allume = -1; o.halo = -1; } } case "anime" -> { for (String n : g.noms) objets.get(n).anime += Math.min(t - g.t, g.dure); }
                case "retire" -> { for (String n : g.noms) { Objet o = objets.get(n); o.dehors = g; o.parti = k; } } case "ferme" -> { for (String n : g.noms) objets.get(n).ferme = k; } default -> {}
            }
        }
        for (Objet o : objets.values()) {
            Geste g = o.g; float dt = t - g.t; if (o.passage) { o.ouvre = sort(part(t, g.t, g.en)) * (1 - doux(o.ferme)); o.visible = dt >= 0 && o.ouvre > .001f; continue; }
            o.visible = dt >= 0 && !(o.dehors != null && o.parti >= 1); o.ici.set(o.c); o.lueur = 0; if (!o.visible) continue; float d0 = Float.isNaN(g.loin) ? Math.clamp(Math.max(o.s.x, Math.max(o.s.y, o.s.z)) * .9f, .09f, .9f) : g.loin; Vector3f out = o.dehors == null ? new Vector3f() : cote(o.dehors.depuis, (Float.isNaN(o.dehors.loin) ? .5f : o.dehors.loin) * o.parti * o.parti);
            for (int j = 0; j < o.p.size(); j++) { Piece p = o.p.get(j); p.vue = dt >= g.unParUn * j; if (!p.vue) continue; Vector3f a = cote(g.depuis, d0 * (1 - sort(part(dt, g.unParUn * j, g.en)))).add(out); p.la.translation(o.de).mul(o.tours).translate(a); if (j == 0) p.la.transformPosition(o.ici); p.la.mul(p.base); p.on = j <= o.allume && o.allume >= 0; p.angle = o.anime * 6; }
            if (o.halo >= 0) { o.couleur = o.halo; o.lueur = .42f * doux(part(t, o.depuis, .4f)); }
        }
    }

    // --- dessiner -----------------------------------------------------------------------------------------------------------------------------------
    /** bas : la part de l'image prise en bas par le texte ; la scène se centre au-dessus. ouvre : 0 à 1, l'arrivée. */
    void cadrer(float rapport, float bas, float ouvre) {
        float o = sort(ouvre), marge = 1 / (1 - bas), h = (float) Math.toRadians(Math.clamp(haut + dHaut + 14 * (1 - o), -80, 86)), a = (float) Math.toRadians(tour + dTour - 46 * (1 - o)), d = loin * (loin < 2 ? 1 : 1.12f) * dLoin * marge * Math.max(1, 1.25f / rapport) * (1 + .7f * (1 - o));
        oeil.set(vx + d * (float) (Math.sin(a) * Math.cos(h)), vy + d * (float) Math.sin(h), vz - d * (float) (Math.cos(a) * Math.cos(h))); vue.setLookAt(oeil.x, oeil.y, oeil.z, vx, vy, vz, 0, 1, 0); projection.translation(0, bas * .92f, 0).mul(new Matrix4f().setPerspective(CHAMP, rapport, d / 60, d * 40)); echelle = d;
    }
    private float echelle;
    /** Dans la toile déjà ouverte, vide. */
    void dessiner(float ouvre, Piece montree) {
        RenderSystem.backupProjectionMatrix(); RenderSystem.setProjectionMatrix(projection, VertexSorting.DISTANCE_TO_ORIGIN); var mv = RenderSystem.getModelViewStack(); mv.pushMatrix(); mv.identity().mul(vue); RenderSystem.applyModelViewMatrix(); RenderSystem.enableDepthTest(); RenderSystem.depthFunc(515); RenderSystem.depthMask(true); RenderSystem.disableCull(); RenderSystem.disableBlend(); RenderSystem.setShaderColor(1, 1, 1, 1);
        try {
            sol(sort(ouvre * 1.15f)); ombres(sort(ouvre * 1.15f)); formes(montree); vivants(); passages(); affiches(); lueurs();
        } finally { mv.popMatrix(); RenderSystem.applyModelViewMatrix(); RenderSystem.restoreProjectionMatrix(); RenderSystem.enableCull(); RenderSystem.disableBlend(); RenderSystem.defaultBlendFunc(); RenderSystem.enableDepthTest(); RenderSystem.depthMask(true); RenderSystem.setShaderColor(1, 1, 1, 1); }
    }
    private void formes(Piece montree) {
        ShaderInstance s = nuanceur; s.setSampler("Sampler0", Minecraft.getInstance().getTextureManager().getTexture(InventoryMenu.BLOCK_ATLAS)); s.MODEL_VIEW_MATRIX.set(vue); s.PROJECTION_MATRIX.set(projection); s.COLOR_MODULATOR.set(1f, 1f, 1f, 1f); var m = s.safeGetUniform("Modele"); var eclat = s.safeGetUniform("Eclat"); eclat.set(0f); s.apply(); float avant = 0; Matrix4f r = new Matrix4f();
        for (Objet o : objets.values()) if (o.visible) for (Piece p : o.p) {
            if (!p.vue) continue; Forme f = p.on ? p.allumee : p.eteinte; if (f == null) continue; float c = p == montree ? .22f : 0; if (c != avant) { eclat.set(c); ((com.mojang.blaze3d.shaders.Uniform) eclat).upload(); avant = c; }
            if (f.fixe != null) { poser(m, p.la); f.fixe.bind(); f.fixe.draw(); }
            if (f.mobile != null) { r.set(p.la).translate(f.axe).rotate(p.angle, f.tour == 0 ? 1 : 0, f.tour == 1 ? 1 : 0, f.tour == 2 ? 1 : 0); poser(m, r); f.mobile.bind(); f.mobile.draw(); }
        }
        VertexBuffer.unbind(); s.clear();
    }
    private static void poser(com.mojang.blaze3d.shaders.AbstractUniform u, Matrix4f m) { u.set(m); if (u instanceof com.mojang.blaze3d.shaders.Uniform x) x.upload(); }
    /** Les coffres, les personnages, les objets jetés : ce que le jeu dessine lui-même, à la lumière du plein jour. */
    private void vivants() {
        var mc = Minecraft.getInstance(); boolean un = false; for (Objet o : objets.values()) for (Piece p : o.p) un |= p.vivant != null; if (!un && jetes.isEmpty()) return; RenderSystem.setShaderLights(new Vector3f(-.45f, .75f, -.5f).normalize(), new Vector3f(.6f, .5f, .45f).normalize()); var b = mc.renderBuffers().bufferSource();
        for (Objet o : objets.values()) if (o.visible) for (Piece p : o.p) if (p.vue && p.vivant != null) { PoseStack ps = new PoseStack(); ps.mulPose(p.la); p.vivant.dessiner(ps, b, o); }
        for (Geste g : jetes.keySet()) { float u = part(t, g.t, g.dure); if (t < g.t || u >= 1) continue; Vector3f a = le(g.par, u); PoseStack ps = new PoseStack(); ps.translate(a.x, a.y, a.z); ps.mulPose(Axis.YP.rotation(t * (g.petit ? .6f : 2.4f))); ItemStack s = jetes.get(g); BakedModel m = mc.getItemRenderer().getModel(s, null, null, 0); float k = (g.petit ? .09f : .15f) * (m.isGui3d() ? 2 : 1.5f); ps.scale(k, k, k); mc.getItemRenderer().render(s, ItemDisplayContext.FIXED, false, ps, b, LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY, m); }
        b.endBatch(); RenderSystem.disableCull(); RenderSystem.enableDepthTest(); RenderSystem.depthMask(true);
    }
    /** Un point du chemin, à vitesse égale. */
    private static Vector3f le(float[][] p, float u) { float tot = 0; float[] d = new float[p.length - 1]; for (int i = 0; i < d.length; i++) tot += d[i] = new Vector3f(p[i]).distance(new Vector3f(p[i + 1])); float r = u * tot; int j = 0; while (j < d.length - 1 && r > d[j]) r -= d[j++]; return new Vector3f(p[j]).lerp(new Vector3f(p[j + 1]), d[j] == 0 ? 0 : Math.min(1, r / d[j])); }

    private static final Map<String, float[]> MONDES = Map.of("nether", couleurs(0x5a1410, 0xe8642a, 0x2a0c0c, 0xffb04a, 0), "orbite", couleurs(0x04060e, 0x0e1c3c, 0x2b5fa8, 0xd8ecff, 1), "neant", couleurs(0x0a0614, 0x3a1a6a, 0x0c0818, 0xb48aff, 2), "plaine", couleurs(0x5aa7e8, 0xd6ecf2, 0x5a9a3c, 0xfff6d0, 0));
    private static float[] couleurs(int h, int b, int s, int l, int genre) { return new float[]{Rendu.r(h), Rendu.g(h), Rendu.b(h), Rendu.r(b), Rendu.g(b), Rendu.b(b), Rendu.r(s), Rendu.g(s), Rendu.b(s), Rendu.r(l), Rendu.g(l), Rendu.b(l), genre}; }
    private void passages() {
        for (Objet o : objets.values()) { if (!o.passage || !o.visible) continue; Geste g = o.g; float[] c = MONDES.getOrDefault(g.monde, MONDES.get("plaine")); ShaderInstance s = porte; s.safeGetUniform("Heure").set(t); s.safeGetUniform("Ouvre").set(o.ouvre); s.safeGetUniform("Dechire").set(g.boule ? 2f : g.dechire ? 1f : 0f); s.safeGetUniform("Centre").set(g.ou[0], g.ou[1], g.ou[2]); s.safeGetUniform("Genre").set(c[12]); s.safeGetUniform("Haut").set(c[0], c[1], c[2]); s.safeGetUniform("Bas").set(c[3], c[4], c[5]); s.safeGetUniform("Sol").set(c[6], c[7], c[8]); s.safeGetUniform("Lueur").set(c[9], c[10], c[11]); s.safeGetUniform("Oeil").set(oeil.x, oeil.y, oeil.z);
            float w = g.large[0] * (g.dechire ? 1.35f : 1) / 2, h = g.large[1] / 2; Vector3f dr = new Vector3f(1, 0, 0), ht = new Vector3f(0, 1, 0); if (g.boule) { Vector3f a = new Vector3f(g.ou).sub((float) oeil.x, (float) oeil.y, (float) oeil.z).normalize(); dr = new Vector3f(a).cross(0, 1, 0).normalize(); ht = new Vector3f(dr).cross(a); } BufferBuilder b = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX); for (int i = 0; i < 4; i++) { boolean d = i == 1 || i == 2, e = i >= 2; float x = d ? w : -w, y = e ? h : -h; b.addVertex(g.ou[0] + dr.x * x + ht.x * y, g.ou[1] + dr.y * x + ht.y * y, g.ou[2] + dr.z * x + ht.z * y).setUv(d ? 1 : 0, e ? 1 : 0); }
            RenderSystem.setShader(() -> porte); BufferUploader.drawWithShader(b.buildOrThrow()); }
    }
    /** Un panneau, un écran, un ruban allumés montrent ce qu'ils montrent en vrai : le même peintre que dans le monde (Scene). */
    private int[] px = new int[0];
    private record Ecran(Piece p, Affiche.Dalle f, Scene.Vue v, int[] mm, float pz, Vector3f ou) {}
    private void affiches() {
        Map<List<Object>, List<Ecran>> murs = new LinkedHashMap<>(); BufferBuilder b = null; for (Objet o : objets.values()) if (o.visible) for (Piece p : o.p) {
            if (!p.vue || !p.on || p.posee == null) continue; var f = Affiche.de(p.posee.pose); if (f == null || f.genre() == Affiche.Genre.ENCRE) continue; if (b == null) b = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR); CompoundTag r = p.posee.reglage; var bion = p.posee.pose.bion(); int[] mm = bion.enMm(); float pz = bion.plaque() ? 8 : mm[2] / 2f;
            float[] courbe = new float[32]; for (int i = 0; i < 32; i++) courbe[i] = (float) (50 + 45 * Math.sin(t * 5 + i * .7) * Math.sin(t * 2.3 + i * .21)); Scene.Quoi quoi = Affiche.scene(f, r); if (o.montre != null) for (Scene.Quoi c : Scene.Quoi.values()) if (c.name().equalsIgnoreCase(o.montre.montre) && f.genre().peut(c)) quoi = c;
            var v = new Scene.Vue(quoi, Affiche.couleur(f, r), o.montre != null && !o.montre.texte.isEmpty() ? Lecon.dit(o.montre.texte, LeconsVues.langue()) : r.getString(Affiche.MOT), Affiche.dessin(r), 60 + (int) (30 * Math.sin(t)), 60 + (int) (30 * Math.sin(t)), courbe, 5000, t + 20, List.of(), false);
            if (!f.genre().image()) { float q = f.taille() / 2; if (f.genre() == Affiche.Genre.UNI) { float[] z = f.zone(); carre(b, p.la, mm, pz, z[0], z[1], z[2], z[3], z[4] - .6f, Scene.point(v, 0, 0)); } else for (int i = 0; i < f.leds().length / 3; i++) { float x = f.leds()[3 * i], y = f.leds()[3 * i + 1], z = f.leds()[3 * i + 2]; cube(b, p.la, mm, pz, x, y, z, q, Scene.point(v, x / 1024, i)); } continue; }
            // bord à bord et réglés pareil, ils ne font qu'une image, comme dans le monde
            Quaternionf q = p.la.getNormalizedRotation(new Quaternionf()); Vector3f lieu = q.conjugate(new Quaternionf()).transform(p.la.getTranslation(new Vector3f())).div(.125f); murs.computeIfAbsent(List.of(f.genre(), f.l(), f.h(), v.quoi(), v.couleur(), v.texte(), Math.round(q.x * 100), Math.round(q.y * 100), Math.round(q.z * 100), Math.round(lieu.z * 16), f.genre() == Affiche.Genre.POINTS ? 0 : murs.size()), k -> new ArrayList<>()).add(new Ecran(p, f, v, mm, pz, lieu));
        }
        for (var mur : murs.values()) {
            Ecran e0 = mur.get(0); float x0 = 1e9f, x1 = -1e9f, y0 = 1e9f, y1 = -1e9f; for (Ecran e : mur) { x0 = Math.min(x0, e.ou.x); x1 = Math.max(x1, e.ou.x); y0 = Math.min(y0, e.ou.y); y1 = Math.max(y1, e.ou.y); } var f = e0.f; int l = f.l(), h = f.h(), n = Math.min(8, Math.round(x1 - x0) + 1), m = Math.min(4, Math.round(y1 - y0) + 1), w = l * n, tout = w * h * m; if (px.length < tout) px = new int[tout]; Scene.peindre(px, w, h * m, e0.v);
            float[] z = f.zone(); float dx = (z[2] - z[0]) / l, dy = (z[3] - z[1]) / h, j = f.genre() == Affiche.Genre.IMAGE ? 0 : .12f;
            // vue de devant (on regarde vers le sud), la gauche est à l'est ; le noir est déjà peint d'un seul carré
            for (Ecran e : mur) { int cx = Math.round(x1 - e.ou.x), cy = Math.round(y1 - e.ou.y); if (cx >= n || cy >= m) continue; carre(b, e.p.la, e.mm, e.pz, z[0], z[1], z[2], z[3], z[4] - .5f, 0); for (int y = 0; y < h; y++) for (int x = 0; x < l; x++) { int c = px[(cy * h + y) * w + cx * l + x] & 0xFFFFFF; if (c != 0) carre(b, e.p.la, e.mm, e.pz, z[2] - (x + 1 - j) * dx, z[3] - (y + 1 - j) * dy, z[2] - (x + j) * dx, z[3] - (y + j) * dy, z[4] - .8f, c); } }
        }
        if (b != null) { var d = b.build(); if (d != null) { RenderSystem.setShader(GameRenderer::getPositionColorShader); BufferUploader.drawWithShader(d); } }
    }
    private static void point(BufferBuilder b, Matrix4f m, int[] mm, float pz, float x, float y, float z, int c) { b.addVertex(m, (x - mm[0] / 2f) / 128, (y - mm[1] / 2f) / 128, (z - pz) / 128).setColor(0xFF000000 | c); }
    private static void carre(BufferBuilder b, Matrix4f m, int[] mm, float pz, float x0, float y0, float x1, float y1, float z, int c) { point(b, m, mm, pz, x0, y0, z, c); point(b, m, mm, pz, x0, y1, z, c); point(b, m, mm, pz, x1, y1, z, c); point(b, m, mm, pz, x1, y0, z, c); }
    private static void cube(BufferBuilder b, Matrix4f m, int[] mm, float pz, float x, float y, float z, float q, int c) { for (int f = 0; f < 6; f++) for (int i = 0; i < 4; i++) { int a = f / 2, u = (a + 1) % 3, w = (a + 2) % 3; float[] p = {x, y, z}; p[a] += (f & 1) == 0 ? -q : q; p[u] += i == 1 || i == 2 ? q : -q; p[w] += i >= 2 ? q : -q; point(b, m, mm, pz, p[0], p[1], p[2], c); } }

    /** Le tapis de coupe : le même que sur le site. */
    private void sol(float k) {
        float[] s = l.sol; float cx = (s[0] + s[2]) / 2, cz = (s[1] + s[3]) / 2, w = (s[2] - s[0]) / 2 * k, p = (s[3] - s[1]) / 2 * k, y = echelle * .0011f; if (k <= .001f) return; BufferBuilder b = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR); plat(b, cx - w, cz - p, cx + w, cz + p, -2.2f * y, 0xFF174A52);
        float pas = l.vue.loin() < 1.5f ? .125f : 1, e = echelle * .0011f; for (int axe = 0; axe < 2; axe++) { float a = axe == 0 ? s[0] : s[1], z = axe == 0 ? s[2] : s[3], c = axe == 0 ? cx : cz, n = axe == 0 ? w : p; for (int i = 0; i <= Math.round((z - a) / pas) && i < 1024; i++) { float v = a + i * pas; if (Math.abs(v - c) > n + 1e-3f) continue; boolean fort = Math.abs(v - Math.round(v)) < 1e-3; int t = fort ? 0xFF2F8A90 : 0xFF1F6169; if (axe == 0) plat(b, v - e, cz - p, v + e, cz + p, fort ? -y * .6f : -y * 1.2f, t); else plat(b, cx - w, v - e, cx + w, v + e, fort ? -y * .5f : -y * 1.1f, t); } }
        RenderSystem.setShader(GameRenderer::getPositionColorShader); BufferUploader.drawWithShader(b.buildOrThrow());
    }
    /** Une ombre douce sous chaque chose posée, plus pâle et plus large quand elle est en l'air : on voit ce qui touche le tapis. */
    private void ombres(float k) {
        BufferBuilder b = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR); float[] s = l.sol;
        for (Objet o : objets.values()) {
            if (!o.visible || o.passage) continue; Vector3f min = new Vector3f(1e9f), max = new Vector3f(-1e9f); for (Piece p : o.p) if (p.vue) coins(p, p.la, min, max); float h = Math.max(0, min.y), f = .5f * (1 - h / 1.5f) * k; if (min.x > max.x || f <= .02f) continue;
            float r = Math.min(.3f, .06f + .18f * Math.min(max.x - min.x, max.z - min.z)) * (1 + 2 * h), d = r * .45f; float[] x = {min.x - r + d, min.x + d, max.x - d, max.x + r - d}, z = {min.z - r + d, min.z + d, max.z - d, max.z + r - d}; if (x[1] > x[2]) x[1] = x[2] = (x[1] + x[2]) / 2; if (z[1] > z[2]) z[1] = z[2] = (z[1] + z[2]) / 2;
            for (int i = 0; i < 4; i++) { x[i] = Math.clamp(x[i], s[0], s[2]); z[i] = Math.clamp(z[i], s[1], s[3]); } int plein = (int) (f * 255) << 24 | 0x04141A, rien = 0x04141A; for (int i = 0; i < 3; i++) for (int j = 0; j < 3; j++) { int[][] q = {{i, j}, {i, j + 1}, {i + 1, j + 1}, {i + 1, j}}; int tete = i == j ? 0 : 1; /* la coupe du carré passe par le coin sombre */ for (int e = 0; e < 4; e++) { int[] c = q[(e + tete) % 4]; b.addVertex(x[c[0]], 0, z[c[1]]).setColor((c[0] == 1 || c[0] == 2) && (c[1] == 1 || c[1] == 2) ? plein : rien); } }
        }
        RenderSystem.enableBlend(); RenderSystem.blendFuncSeparate(770, 771, 0, 1); /* le tapis reste plein */ RenderSystem.depthMask(false); RenderSystem.setShader(GameRenderer::getPositionColorShader); rendre(b); RenderSystem.defaultBlendFunc(); RenderSystem.depthMask(true); RenderSystem.disableBlend();
    }
    private static void plat(BufferBuilder b, float x0, float z0, float x1, float z1, float y, int c) { b.addVertex(x0, y, z0).setColor(c); b.addVertex(x0, y, z1).setColor(c); b.addVertex(x1, y, z1).setColor(c); b.addVertex(x1, y, z0).setColor(c); }

    /** Par-dessus le reste : les miettes, les halos, le courant qui file, les flèches, les cadres. */
    private void lueurs() {
        RenderSystem.setShader(GameRenderer::getPositionColorShader); BufferBuilder b = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);
        for (Geste g : l.gestes) if (g.fait.equals("eclats")) { float u = part(t, g.t, g.dure); if (t < g.t || u >= 1) continue; for (int j = 0; j < 16; j++) { float f = (u * 2.2f + j * .13f) % 1, a = j * 2.4f, q = .015f * (1 - f); Matrix4f m = new Matrix4f().translate(g.ou[0] + (float) Math.cos(a) * f * .32f, g.ou[1] + ((float) Math.sin(a * 1.7) * .25f + .3f) * f - f * f * .3f, g.ou[2] - f * .12f * (j % 3)).rotateXYZ(a, f * 5, 0).scale(q); boite(b, m, g.couleur < 0 ? 0xC8C8C8 : g.couleur); } }
        rendre(b); RenderSystem.enableBlend(); RenderSystem.depthMask(false); RenderSystem.disableDepthTest(); RenderSystem.blendFuncSeparate(770, 1, 0, 1); b = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);
        for (Objet o : objets.values()) if (o.visible && o.lueur > 0) aura(b, o.ici, Math.max(o.s.x, o.s.y) * 1.3f, o.couleur, o.lueur);
        for (Geste g : l.gestes) if (g.fait.equals("courant")) { float u = part(t, g.t, g.dure); if (t < g.t || u >= 1) continue; if (g.plein) { int c = g.couleur < 0 ? 0x7DF0FF : g.couleur; for (int i = 1; i < g.par.length; i++) for (int k = 0; k < 2; k++) trait(b, new Vector3f(g.par[i - 1]), new Vector3f(g.par[i]), echelle * (k == 0 ? .0018f : .007f), (k == 0 ? 0xFF000000 : 0x38000000) | c); continue; } for (int j = 0; j < 7; j++) { float f = u * 1.5f - j * .07f; if (f > 0 && f < 1) aura(b, le(g.par, f), loin * .025f * (1 - j * .08f), g.couleur < 0 ? 0x7DF0FF : g.couleur, 1); } }
        rendre(b); RenderSystem.blendFuncSeparate(770, 771, 1, 771); b = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);
        for (Geste g : l.gestes) { float u = part(t, g.t, g.dure); if (t < g.t || u >= 1) continue; if (g.fait.equals("fleche")) fleche(b, g, u); else if (g.fait.equals("entoure")) entoure(b, g, u); }
        rendre(b); RenderSystem.enableDepthTest(); RenderSystem.depthMask(true); RenderSystem.disableBlend(); RenderSystem.defaultBlendFunc();
    }
    private static void rendre(BufferBuilder b) { var d = b.build(); if (d != null) BufferUploader.drawWithShader(d); }
    private static void boite(BufferBuilder b, Matrix4f m, int c) { float[] o = {.55f, 1, .8f, .8f, .68f, .68f}; for (int f = 0; f < 6; f++) { int a = switch (f / 2) { case 0 -> 1; case 1 -> 2; default -> 0; }, u = (a + 1) % 3, w = (a + 2) % 3, k = Scene.fois(c, o[f]); for (int i = 0; i < 4; i++) { float[] p = new float[3]; p[a] = (f & 1) == 0 ? -1 : 1; p[u] = i == 1 || i == 2 ? 1 : -1; p[w] = i >= 2 ? 1 : -1; b.addVertex(m, p[0], p[1], p[2]).setColor(0xFF000000 | k); } } }
    /** Un rond de lumière tourné vers l'œil, qui s'éteint au bord. */
    private void aura(BufferBuilder b, Vector3f c, float r, int couleur, float force) {
        Vector3f d = vue.positiveX(new Vector3f()), h = vue.positiveY(new Vector3f()); float[] R = {0, .35f, 1}, A = {.75f, .22f, 0}; int n = 20;
        for (int a = 0; a < 2; a++) for (int i = 0; i < n; i++) for (int k = 0; k < 4; k++) { boolean ext = k == 1 || k == 2; double w = (i + (k >= 2 ? 1 : 0)) * Math.PI * 2 / n; float q = r * R[ext ? a + 1 : a]; Vector3f p = new Vector3f(d).mul((float) Math.cos(w) * q).add(new Vector3f(h).mul((float) Math.sin(w) * q)).add(c); b.addVertex(p.x, p.y, p.z).setColor((int) (255 * A[ext ? a + 1 : a] * force) << 24 | couleur); }
    }
    private void fleche(BufferBuilder b, Geste g, float u) {
        Vector3f a = new Vector3f(g.de), z = new Vector3f(g.a), d = z.sub(a, new Vector3f()); float n = d.length(), k = sort(u * 6) * (1 + .05f * (float) Math.sin(t * 7)); if (n < 1e-4f) return; d.normalize(); Vector3f w = new Vector3f(oeil).sub(a).cross(d).normalize(), q = new Vector3f(w).cross(d); int c = (int) (255 * Math.min(1, (1 - u) * 6)) << 24 | 0xF0803C; n *= k;
        for (int f = 0; f < 2; f++) { Vector3f e = f == 0 ? w : q; for (float[] p : new float[][]{{-.045f, 0}, {.045f, 0}, {.045f, .72f}, {-.045f, .72f}, {-.14f, .7f}, {.14f, .7f}, {0, 1}, {0, 1}}) b.addVertex(a.x + e.x * p[0] * n + d.x * p[1] * n, a.y + e.y * p[0] * n + d.y * p[1] * n, a.z + e.z * p[0] * n + d.z * p[1] * n).setColor(c); }
    }
    private void entoure(BufferBuilder b, Geste g, float u) {
        Objet o = objets.get(g.sur); float k = (1.05f + .04f * (float) Math.sin(t * 6)) / 2, e = echelle * .0016f; int c = (int) (255 * Math.clamp(Math.min(u * 8, (1 - u) * 5), 0, 1)) << 24 | (g.couleur < 0 ? 0xF0803C : g.couleur); float[] s = {o.s.x * k + e, o.s.y * k + e, o.s.z * k + e};
        for (int a = 0; a < 3; a++) for (int i = 0; i < 4; i++) { float[] p = new float[3], q = new float[3]; p[a] = -s[a]; q[a] = s[a]; int v = (a + 1) % 3, w = (a + 2) % 3; p[v] = q[v] = (i & 1) == 0 ? -s[v] : s[v]; p[w] = q[w] = (i & 2) == 0 ? -s[w] : s[w]; trait(b, new Vector3f(p).add(o.ici), new Vector3f(q).add(o.ici), e, c); }
    }
    private void trait(BufferBuilder b, Vector3f a, Vector3f z, float e, int c) { Vector3f w = new Vector3f(oeil).sub(a).cross(new Vector3f(z).sub(a)).normalize().mul(e); b.addVertex(a.x - w.x, a.y - w.y, a.z - w.z).setColor(c); b.addVertex(a.x + w.x, a.y + w.y, a.z + w.z).setColor(c); b.addVertex(z.x + w.x, z.y + w.y, z.z + w.z).setColor(c); b.addVertex(z.x - w.x, z.y - w.y, z.z - w.z).setColor(c); }

    // --- de la scène à l'écran, et retour --------------------------------------------------------------------------------------------------------------
    /** Où se dessine le signe de ce geste : x et y de 0 à 1 depuis le haut à gauche ; null : pas maintenant. z : son opacité. */
    Vector3f signe(Geste g) { float u = part(t, g.t, g.dure); if (t < g.t || u >= 1) return null; Vector3f p; if (g.ou != null) p = new Vector3f(g.ou); else { Objet o = objets.get(g.sur); p = new Vector3f(o.ici); if (!g.fait.equals("clic")) p.y += o.s.y / 2; } Vector4f v = projection.transform(vue.transform(new Vector4f(p, 1))); if (v.w <= 0) return null; return new Vector3f((v.x / v.w + 1) / 2, (1 - v.y / v.w) / 2, Math.clamp(Math.min(u * 8, (1 - u) * 6), 0, 1)); }
    static boolean appuie(Geste g, float t) { float u = (t - g.t) / g.dure; return u > .3f && u < .6f; }
    /** La pièce sous la souris, la plus proche ; null : aucune. */
    Piece viser(float x, float y) {
        Matrix4f inv = new Matrix4f(projection).mul(vue).invert(); Vector4f a = inv.transform(new Vector4f(x * 2 - 1, 1 - y * 2, -1, 1)), z = inv.transform(new Vector4f(x * 2 - 1, 1 - y * 2, 1, 1)); Vector3f p = new Vector3f(a.x, a.y, a.z).div(a.w), q = new Vector3f(z.x, z.y, z.z).div(z.w); Piece m = null; double pres = 2;
        for (Objet o : objets.values()) if (o.visible) for (Piece c : o.p) { if (!c.vue || c.sujet == null || c.min == null) continue; Matrix4f i = new Matrix4f(c.la).invert(); Vector3f u = i.transformPosition(new Vector3f(p)), v = i.transformPosition(new Vector3f(q)); double d = touche(u, v, c.min, c.max); if (d < pres) { pres = d; m = c; } } return m;
    }
    private static double touche(Vector3f a, Vector3f b, Vector3f min, Vector3f max) { double t0 = 0, t1 = 1; for (int i = 0; i < 3; i++) { double o = a.get(i), d = b.get(i) - o; if (Math.abs(d) < 1e-9) { if (o < min.get(i) || o > max.get(i)) return 9; continue; } double u = (min.get(i) - o) / d, v = (max.get(i) - o) / d; t0 = Math.max(t0, Math.min(u, v)); t1 = Math.min(t1, Math.max(u, v)); } return t0 <= t1 ? t0 : 9; }
    @Override public void close() { formes.values().forEach(Forme::jeter); formes.clear(); }

    // --- la toile ---------------------------------------------------------------------------------------------------------------------------------------
    /** Une image à part, aux bords lissés (4 points par pixel), posée ensuite sur l'écran : l'arrivée peut la fondre, et rien du monde derrière ne s'y mêle. */
    static final class Toile implements AutoCloseable {
        private int l, h, lisse, couleurs, fond, net, image;
        void ouvrir(int l, int h) {
            if (l != this.l || h != this.h) { close(); this.l = l; this.h = h; int n = Math.min(4, GlStateManager._getInteger(36183 /* GL_MAX_SAMPLES */)); image = GlStateManager._genTexture(); GlStateManager._bindTexture(image); GlStateManager._texParameter(3553, 10241, 9729); GlStateManager._texParameter(3553, 10240, 9729); GlStateManager._texParameter(3553, 10242, 33071); GlStateManager._texParameter(3553, 10243, 33071); GlStateManager._texImage2D(3553, 0, 32856, l, h, 0, 6408, 5121, null);
                net = GlStateManager.glGenFramebuffers(); GlStateManager._glBindFramebuffer(36160, net); GlStateManager._glFramebufferTexture2D(36160, 36064, 3553, image, 0); lisse = GlStateManager.glGenFramebuffers(); GlStateManager._glBindFramebuffer(36160, lisse); couleurs = tampon(32856, n, 36064); fond = tampon(33190, n, 36096); if (GlStateManager.glCheckFramebufferStatus(36160) != 36053) { com.mojang.logging.LogUtils.getLogger().warn("Scènes : pas d'image lissée sur cette carte"); org.lwjgl.opengl.GL30.glDeleteRenderbuffers(new int[]{couleurs, fond}); couleurs = tampon(32856, 0, 36064); fond = tampon(33190, 0, 36096); } }
            GlStateManager._glBindFramebuffer(36160, lisse); RenderSystem.viewport(0, 0, l, h); RenderSystem.disableScissor(); RenderSystem.colorMask(true, true, true, true); RenderSystem.depthMask(true); RenderSystem.clearColor(0, 0, 0, 0); RenderSystem.clearDepth(1); RenderSystem.clear(16640, Minecraft.ON_OSX);
        }
        private int tampon(int genre, int n, int ou) { int t = GlStateManager.glGenRenderbuffers(); GlStateManager._glBindRenderbuffer(36161, t); if (n > 0) org.lwjgl.opengl.GL30.glRenderbufferStorageMultisample(36161, n, genre, l, h); else GlStateManager._glRenderbufferStorage(36161, genre, l, h); GlStateManager._glFramebufferRenderbuffer(36160, ou, 36161, t); return t; }
        void fermer() { GlStateManager._glBindFramebuffer(36008, lisse); GlStateManager._glBindFramebuffer(36009, net); GlStateManager._glBlitFrameBuffer(0, 0, l, h, 0, 0, l, h, 16384, 9728); Minecraft.getInstance().getMainRenderTarget().bindWrite(true); }
        /** Sur tout l'écran ; ses couleurs sont déjà mêlées à leur transparence. */
        void montrer(Matrix4f m, float larg, float haut, float force) {
            RenderSystem.setShaderTexture(0, image); RenderSystem.setShader(GameRenderer::getPositionTexShader); RenderSystem.enableBlend(); RenderSystem.blendFunc(1, 771); RenderSystem.disableDepthTest(); RenderSystem.setShaderColor(force, force, force, force); BufferBuilder b = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX); b.addVertex(m, 0, haut, 0).setUv(0, 0); b.addVertex(m, larg, haut, 0).setUv(1, 0); b.addVertex(m, larg, 0, 0).setUv(1, 1); b.addVertex(m, 0, 0, 0).setUv(0, 1); BufferUploader.drawWithShader(b.buildOrThrow());
            RenderSystem.setShaderColor(1, 1, 1, 1); RenderSystem.defaultBlendFunc(); RenderSystem.enableDepthTest();
        }
        @Override public void close() { if (image == 0) return; GlStateManager._deleteTexture(image); GlStateManager._glDeleteFramebuffers(net); GlStateManager._glDeleteFramebuffers(lisse); org.lwjgl.opengl.GL30.glDeleteRenderbuffers(new int[]{couleurs, fond}); image = l = h = 0; }
    }
}
