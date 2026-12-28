package nexus.client;

import com.mojang.blaze3d.vertex.*;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.*;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.texture.*;
import net.minecraft.core.*;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.*;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.*;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.lighting.LevelLightEngine;
import net.minecraft.world.level.material.FluidState;
import net.neoforged.neoforge.client.extensions.common.IClientFluidTypeExtensions;
import net.neoforged.neoforge.client.model.data.ModelData;
import nexus.pions.Volume;
import org.lwjgl.system.MemoryUtil;

/**
 * Tailler un carré de vrais blocs (pions/Volume) en faces, comme le jeu taille ses chunks : les images, les teintes de biome, l'ombre des coins et la lumière sont les siennes. Les faces voisines et pareilles n'en font
 * qu'une, dont l'image se répète. Hors du fil du jeu.
 */
final class Tailleur {
    // --- un sommet : 24 octets --------------------------------------------------------------------------------------------------
    private static VertexFormatElement generique(VertexFormatElement.Type t) { return VertexFormatElement.register(VertexFormatElement.findNextId(), 0, t, VertexFormatElement.Usage.GENERIC, 4); }
    /** Place (et la face, et l'image de dessus), image (son coin dans la planche, puis où dedans, en blocs), teinte et ombre, jour (ciel, blocs, taille de l'image, drapeaux). */
    static final VertexFormat FORME = VertexFormat.builder().add("Place", generique(VertexFormatElement.Type.SHORT)).add("Tuile", generique(VertexFormatElement.Type.USHORT)).add("Color", VertexFormatElement.COLOR).add("Jour", generique(VertexFormatElement.Type.UBYTE)).build();
    private static final int OCTETS = 24, TUILE = 32; static final int AJOURE = 1, NET = 2, NU = 4;
    /** Les images posées par-dessus une autre (le bord d'herbe) : quelques-unes seulement, le nuanceur en a la liste. Leur rang, à partir de 1, voyage avec la face. */ private static final List<Couche> DESSUS = new ArrayList<>(); static final int DESSUS_MAX = 7;
    private static int dessus(Couche c) { synchronized (DESSUS) { for (int i = 0; i < DESSUS.size(); i++) { Couche k = DESSUS.get(i); if (k.u == c.u && k.v == c.v) return i + 1; } if (DESSUS.size() >= DESSUS_MAX) return 0; DESSUS.add(c); return DESSUS.size(); } }
    static float[] listeDessus() { float[] f = new float[2 * DESSUS_MAX]; synchronized (DESSUS) { for (int i = 0; i < DESSUS.size(); i++) { f[2 * i] = DESSUS.get(i).u; f[2 * i + 1] = DESSUS.get(i).v; } } return f; }

    /** Trois formes par carré : ce qui cache, ce qui est ajouré, ce qui est transparent. */
    static final class Taille { final MeshData[] formes = new MeshData[3]; final ByteBufferBuilder[] places = new ByteBufferBuilder[3]; int bas, haut, /** Le bas du monde : les hauteurs partent de là. */ monde; float unite; /** Par chunk du carré : là, ou pas encore fabriqué. */ boolean[] la; int chunks; /** Par forme : où commence chaque côté (bas, haut, nord, sud, ouest, est), puis ce qui n'en a pas. */ final int[][] cotes = new int[3][8]; void jeter() { for (MeshData m : formes) if (m != null) m.close(); for (ByteBufferBuilder b : places) if (b != null) b.close(); } }

    // --- les blocs, tels que le jeu les dessine -----------------------------------------------------------------------------------
    /** Une image sur une face entière ; sens : 1 échangée, 2 et 4 retournée. */ private record Couche(int u, int v, int taille, int sens, int teinte, int drapeaux, int forme, int dessus) { Couche(int u, int v, int taille, int sens, int teinte, int drapeaux, int forme) { this(u, v, taille, sens, teinte, drapeaux, forme, 0); } }
    private record Morceau(float[] p, float[] t, Couche c, Direction face, Direction contre, boolean ombre) {}
    private static final class Bloc { boolean cache, ombre, cube, eau, feuille; Couche[][] faces; List<Morceau> morceaux = List.of(); float haut = 1; BlockState etat; }
    private static final Map<BlockState, Bloc> BLOCS = new ConcurrentHashMap<>(); static void oublier() { BLOCS.clear(); synchronized (DESSUS) { DESSUS.clear(); } }
    private static int log(int n) { return 31 - Integer.numberOfLeadingZeros(Math.max(1, n)); }
    private static Couche couche(TextureAtlasSprite s, int sens, int teinte, int drapeaux, int forme) { return new Couche(s.getX(), s.getY(), log(s.contents().width()), sens, teinte, drapeaux, forme); }
    private static Bloc bloc(BlockState s) { return BLOCS.computeIfAbsent(s, Tailleur::apprendre); }
    private static Bloc apprendre(BlockState s) {
        Bloc b = new Bloc(); b.etat = s; b.cache = s.isSolidRender(EmptyBlockGetter.INSTANCE, BlockPos.ZERO); b.ombre = s.getShadeBrightness(EmptyBlockGetter.INSTANCE, BlockPos.ZERO) < .5f; b.feuille = s.getBlock() instanceof LeavesBlock; Minecraft mc = Minecraft.getInstance(); if (s.isAir()) return b;
        FluidState f = s.getFluidState();
        if (s.getBlock() instanceof LiquidBlock) { var x = IClientFluidTypeExtensions.of(f); TextureAtlasSprite q = mc.getTextureAtlas(TextureAtlas.LOCATION_BLOCKS).apply(x.getStillTexture()); boolean clair = ItemBlockRenderTypes.getRenderLayer(f) == RenderType.translucent(); Couche c = couche(q, 0, clair ? 0 : -1, 0, clair ? 2 : 0); b.eau = true; b.haut = 8 / 9f; b.faces = new Couche[6][]; Arrays.fill(b.faces, new Couche[]{c}); return b; }
        if (s.getRenderShape() != RenderShape.MODEL) { if (s.getRenderShape() == RenderShape.INVISIBLE) return b; }
        var m = mc.getBlockRenderer().getBlockModel(s); var r = RandomSource.create(42); List<Morceau> tous = new ArrayList<>(); boolean cube = true; Couche[][] faces = new Couche[6][];
        for (Direction d : new Direction[]{Direction.DOWN, Direction.UP, Direction.NORTH, Direction.SOUTH, Direction.WEST, Direction.EAST, null}) {
            List<Couche> l = new ArrayList<>();
            for (RenderType t : m.getRenderTypes(s, r, ModelData.EMPTY)) { int forme = t == RenderType.solid() ? 0 : t == RenderType.translucent() || t == RenderType.tripwire() ? 2 : 1, dr = t == RenderType.cutout() ? AJOURE | NET : forme == 1 ? AJOURE : 0; r.setSeed(42); for (BakedQuad q : m.getQuads(s, d, r, ModelData.EMPTY, t)) { Morceau k = morceau(q, d, dr, forme); if (forme != 1 || d != null || tous.stream().noneMatch(v -> v.face == k.face.getOpposite() && dos(v, k))) tous.add(k); int sens = d == null ? -1 : plein(k, d); if (sens < 0) cube = false; else l.add(new Couche(k.c.u, k.c.v, k.c.taille, sens, k.c.teinte, k.c.drapeaux, k.c.forme)); } }
            if (d != null) { if (l.isEmpty()) cube = false; if (l.size() == 2) { Couche a = l.get(0), h = l.get(1); int n; if (a.forme < 2 && a.teinte < 0 && h.forme == 1 && h.drapeaux == AJOURE && a.sens == h.sens && a.taille == h.taille && (n = dessus(h)) > 0) l = List.of(new Couche(a.u, a.v, a.taille, a.sens, h.teinte, 0, 0, n)); } faces[d.get3DDataValue()] = l.toArray(new Couche[0]); }
        }
        if (cube) { b.cube = true; b.faces = faces; } else { b.morceaux = tous; b.faces = new Couche[6][]; TextureAtlasSprite p = m.getParticleIcon(ModelData.EMPTY); int teinte = tous.stream().mapToInt(k -> k.c.teinte).max().orElse(-1); for (int d = 0; d < 6; d++) { Couche c = null; for (Morceau k : tous) if (k.contre != null && k.contre.get3DDataValue() == d || c == null && k.face.get3DDataValue() == d) c = k.c; b.faces[d] = new Couche[]{c == null ? couche(p, 0, teinte, 0, 0) : new Couche(c.u, c.v, c.taille, 0, c.teinte, c.drapeaux, c.forme)}; } } return b;
    }
    /** Une plante a deux faces au même endroit, une de chaque côté : l'ajouré se dessine des deux côtés, une suffit. */
    private static boolean dos(Morceau a, Morceau b) { for (int i = 0; i < 4; i++) { boolean un = false; for (int j = 0; j < 4 && !un; j++) un = Math.abs(a.p[i * 3] - b.p[j * 3]) + Math.abs(a.p[i * 3 + 1] - b.p[j * 3 + 1]) + Math.abs(a.p[i * 3 + 2] - b.p[j * 3 + 2]) < .001f; if (!un) return false; } return true; }
    private static Morceau morceau(BakedQuad q, Direction contre, int drapeaux, int forme) {
        int[] v = q.getVertices(); int n = v.length / 4; float[] p = new float[12], t = new float[8]; TextureAtlasSprite s = q.getSprite(); float du = s.getU1() - s.getU0(), dv = s.getV1() - s.getV0();
        for (int i = 0; i < 4; i++) { for (int k = 0; k < 3; k++) p[i * 3 + k] = Float.intBitsToFloat(v[i * n + k]); t[i * 2] = Math.clamp((Float.intBitsToFloat(v[i * n + 4]) - s.getU0()) / du, 0, 1); t[i * 2 + 1] = Math.clamp((Float.intBitsToFloat(v[i * n + 5]) - s.getV0()) / dv, 0, 1); } return new Morceau(p, t, couche(s, 0, q.getTintIndex(), drapeaux, forme), q.getDirection(), contre, q.isShade());
    }
    /** Cette face couvre-t-elle tout le côté du bloc ? Alors comment son image y est tournée ; sinon -1. */
    private static int plein(Morceau k, Direction d) {
        int axe = d.getAxis().ordinal(), un = d.getAxisDirection() == Direction.AxisDirection.POSITIVE ? 1 : 0; float[] a = new float[8];
        for (int i = 0; i < 4; i++) { if (Math.abs(k.p[i * 3 + axe] - un) > .001f) return -1; for (int j = 0; j < 3; j++) if (j != axe && Math.min(Math.abs(k.p[i * 3 + j]), Math.abs(k.p[i * 3 + j] - 1)) > .001f) return -1; if (Math.min(k.t[i * 2], 1 - k.t[i * 2]) > .02f || Math.min(k.t[i * 2 + 1], 1 - k.t[i * 2 + 1]) > .02f) return -1; a[i * 2] = u(d.get3DDataValue(), k.p[i * 3], k.p[i * 3 + 1], k.p[i * 3 + 2], 1, 1); a[i * 2 + 1] = v(d.get3DDataValue(), k.p[i * 3], k.p[i * 3 + 1], k.p[i * 3 + 2], 1, 1); }
        suite: for (int sens = 0; sens < 8; sens++) { for (int i = 0; i < 4; i++) { float u = (sens & 1) == 0 ? a[i * 2] : a[i * 2 + 1], v = (sens & 1) == 0 ? a[i * 2 + 1] : a[i * 2]; if ((sens & 2) != 0) u = 1 - u; if ((sens & 4) != 0) v = 1 - v; if (Math.abs(u - k.t[i * 2]) > .05f || Math.abs(v - k.t[i * 2 + 1]) > .05f) continue suite; } return sens; } return -1;
    }
    /** L'image posée comme le jeu la pose par défaut ; c, h : de quoi rester positif. */
    private static float u(int d, float x, float y, float z, float c, float h) { return switch (d) { case 2 -> c - x; case 4 -> z; case 5 -> c - z; default -> x; }; }
    private static float v(int d, float x, float y, float z, float c, float h) { return switch (d) { case 0 -> c - z; case 1 -> z; default -> h - y; }; }

    // --- les teintes de biome -------------------------------------------------------------------------------------------------------
    /** Le jeu demande la couleur de l'herbe à un monde : celui-ci n'a qu'un biome. */
    private record Teinte(ClientLevel monde, Biome biome) implements BlockAndTintGetter {
        @Override public float getShade(Direction d, boolean o) { return monde.getShade(d, o); } @Override public LevelLightEngine getLightEngine() { return monde.getLightEngine(); } @Override public int getBlockTint(BlockPos p, ColorResolver r) { return r.getColor(biome, p.getX(), p.getZ()); }
        @Override public BlockEntity getBlockEntity(BlockPos p) { return null; } @Override public BlockState getBlockState(BlockPos p) { return Blocks.AIR.defaultBlockState(); } @Override public FluidState getFluidState(BlockPos p) { return net.minecraft.world.level.material.Fluids.EMPTY.defaultFluidState(); } @Override public int getHeight() { return monde.getHeight(); } @Override public int getMinBuildHeight() { return monde.getMinBuildHeight(); }
    }
    private static int teinte(Bloc b, int index, Teinte t, BlockPos p) { if (index < 0) return -1; if (b.eau) return IClientFluidTypeExtensions.of(b.etat.getFluidState()).getTintColor(b.etat.getFluidState(), t, p); return Minecraft.getInstance().getBlockColors().getColor(b.etat, t, p, index); }

    // --- tailler --------------------------------------------------------------------------------------------------------------------
    private static final float[] JOUR = {.5f, 1, .8f, .8f, .6f, .6f};
    /** Par face (bas, haut, nord, sud, ouest, est) : les quatre coins en (a, b), dans le sens qui la montre de dehors. */
    private static final int[][] TOURS = {{0, 1, 0, 0, 1, 0, 1, 1}, {0, 0, 0, 1, 1, 1, 1, 0}, {1, 1, 1, 0, 0, 0, 0, 1}, {0, 1, 0, 0, 1, 0, 1, 1}, {0, 1, 0, 0, 1, 0, 1, 1}, {1, 1, 1, 0, 0, 0, 0, 1}};

    private final Volume.Recu r; private final ClientLevel monde; private final int x0, z0, pas, h, l = Volume.BORD, H; private final char[] g; private final Taille t = new Taille(); private final int[] sommets = new int[3];
    private final Bloc[] blocs; private final boolean[] cache, ombre; private final int[] jour; private final Teinte[] biomes; private final Map<Long, Integer> teintes = new HashMap<>();
    /** Un petit PC se passe des touffes d'herbe au loin. */ private final boolean touffes;
    private Tailleur(Volume.Recu r, ClientLevel m, int x, int z) {
        touffes = nexus.client.aisance.Aisance.profil() != nexus.client.aisance.Profil.LEGER;
        this.r = r; monde = m; pas = Volume.pas(r.niveau); x0 = x * Volume.cote(r.niveau); z0 = z * Volume.cote(r.niveau); h = r.mailles; H = h + 2; int n = r.etats.length; blocs = new Bloc[n]; cache = new boolean[n + 1]; ombre = new boolean[n + 1]; jour = new int[n + 1]; for (int i = 0; i < n; i++) { blocs[i] = r.etats[i] == null ? null : bloc(r.etats[i]); cache[i] = blocs[i] == null || blocs[i].cache; ombre[i] = blocs[i] == null || blocs[i].ombre; jour[i] = cache[i] ? 0 : r.lumieres[i]; } cache[n] = ombre[n] = true;
        // une maille pleine dessous, une d'air dessus : plus de bord à surveiller
        g = new char[l * l * H]; for (int c = 0; c < l * l; c++) { g[c * H] = (char) n; System.arraycopy(r.grille, c * h, g, c * H + 1, h); g[c * H + H - 1] = (char) (n - 1); }
        var reg = m.registryAccess().registryOrThrow(Registries.BIOME); biomes = new Teinte[r.biomes.length]; for (int i = 0; i < biomes.length; i++) { ResourceLocation k = ResourceLocation.tryParse(r.biomes[i]); Biome b = k == null ? null : reg.get(k); biomes[i] = new Teinte(m, b != null ? b : reg.iterator().next()); }
    }
    static Taille tailler(Volume.Recu r, ClientLevel m, int x, int z) { Tailleur t = new Tailleur(r, m, x, z); try { t.tout(); return t.t; } catch (RuntimeException e) { t.t.jeter(); throw e; } }

    private int ou(int x, int y, int z) { return (z * l + x) * H + y; }
    private void tout() {
        float max = Math.max(Volume.cote(r.niveau), r.haut); t.monde = r.bas; t.unite = 1; while (max / (t.unite / 2) <= 32000 && t.unite > 1 / 64f) t.unite /= 2; t.bas = Integer.MAX_VALUE; t.haut = Integer.MIN_VALUE;
        t.chunks = 4 << r.niveau; t.la = new boolean[t.chunks * t.chunks]; for (int j = 0; j < t.chunks; j++) for (int i = 0; i < t.chunks; i++) { int e = Math.max(1, 16 / pas), c = g[ou(1 + i * e, 1, 1 + j * e)]; t.la[j * t.chunks + i] = c >= r.rien.length || !r.rien[c]; }
        for (int d = 0; d < 6; d++) { for (int f = 0; f < 3; f++) t.cotes[f][d] = sommets[f]; face(d); } for (int f = 0; f < 3; f++) t.cotes[f][6] = sommets[f]; if (r.niveau == 0) menus(); for (int f = 0; f < 3; f++) t.cotes[f][7] = sommets[f];
        for (int f = 0; f < 3; f++) if (t.places[f] != null) { var b = t.places[f].build(); if (b != null) t.formes[f] = new MeshData(b, new MeshData.DrawState(FORME, sommets[f], sommets[f] / 4 * 6, VertexFormat.Mode.QUADS, VertexFormat.IndexType.least(sommets[f]))); }
        if (t.bas > t.haut) t.bas = t.haut = 0; else { t.bas = r.bas + t.bas; t.haut = r.bas + t.haut; }
    }
    private void face(int d) {
        boolean plat = d < 2; int A = Volume.COTE, B = plat ? Volume.COTE : h, N = plat ? h : Volume.COTE, sx = l == 0 ? 0 : H, sz = l * H; int dn = switch (d) { case 0 -> -1; case 1 -> 1; case 2 -> -sz; case 3 -> sz; case 4 -> -sx; default -> sx; }, da = d >= 4 ? sz : sx, db = plat ? sz : 1; int[] id = new int[A * B]; long[] coins = new long[A * B];
        for (int n = 0; n < N; n++) {
            boolean un = false; int o = plat ? ou(1, 1 + n, 1) : d < 4 ? ou(1, 1, 1 + n) : ou(1 + n, 1, 1); Arrays.fill(id, -1);
            for (int a = 0; a < A; a++) for (int b = 0; b < B; b++) {
                int i = o + a * da + b * db, m = g[i]; if (r.rien[m]) continue; Bloc k = blocs[m]; if (k != null && (k.faces == null || r.niveau == 0 && !k.cube && !k.eau)) continue; int v = g[i + dn]; if (cache[v]) { if (!plat && (n == 0 || n == N - 1) && (d & 1) == (n == 0 ? 0 : 1) && k != null && k.cache) jupe(i, m, a * B + b, id, coins, a, n, d); un |= id[a * B + b] != -1; continue; } Bloc w = blocs[v];
                if (k != null && w != null && !k.cache) { if (k.eau && w.eau && k.etat.getFluidState().getType().isSame(w.etat.getFluidState().getType())) continue; if (k.feuille && w.feuille) continue; if (w.etat == k.etat && k.etat.skipRendering(w.etat, Direction.from3DDataValue(d))) continue; }
                if (k != null && k.eau && d != 1 && !(r.niveau == 0 ? w == null || !w.eau : true)) continue; int cx = plat || d < 4 ? a : n, cz = plat ? b : d < 4 ? n : a; int bio = 0; if (k != null) for (Couche c : k.faces[d]) if (c.teinte >= 0) bio = r.biome[(cz >> 2) * 16 + (cx >> 2)] & 255; if (bio >= biomes.length) bio = 0;
                id[a * B + b] = m | bio << 16; int f = i + dn; coins[a * B + b] = coin(f, -da, -db) | (long) coin(f, da, -db) << 15 | (long) coin(f, -da, db) << 30 | (long) coin(f, da, db) << 45; un = true;
            }
            if (!un) continue;
            for (int a = 0; a < A; a++) for (int b = 0; b < B; b++) {
                int p = a * B + b, k = id[p]; if (k == -1) continue; long c = coins[p]; long c0 = c & 32767, c1 = c >> 15 & 32767, c2 = c >> 30 & 32767, c3 = c >> 45; int la = 1, lb = 1; boolean ua = c0 == c1 && c2 == c3, ub = c0 == c2 && c1 == c3;
                if (ub) while (b + lb < B && id[p + lb] == k && coins[p + lb] == c) lb++; if (ua) suite: while (a + la < A) { for (int q = 0; q < lb; q++) if (id[p + la * B + q] != k || coins[p + la * B + q] != c) break suite; la++; }
                for (int q = 0; q < la; q++) Arrays.fill(id, p + q * B, p + q * B + lb, -1); poser(d, n, a, b, la, lb, k, new int[]{(int) c0, (int) c1, (int) c2, (int) c3});
            }
        }
    }
    /** Au bord du carré, la surface descend de deux mailles même contre de la matière : le voisin peut être plus gros ou plus fin, et rien ne doit se voir entre les deux. */
    private void jupe(int i, int m, int p, int[] id, long[] coins, int a, int n, int d) {
        int u = !cache[g[i + 1]] ? g[i + 1] : i % H + 2 < H && !cache[g[i + 2]] ? g[i + 2] : -1; if (u < 0) return; int bio = r.biome[((d < 4 ? n : a) >> 2) * 16 + ((d < 4 ? a : n) >> 2)] & 255, j = jour[u]; long c = (long) (j >> 4) * 4 << 6 | (j & 15) * 4L; id[p] = m | (bio >= biomes.length ? 0 : bio) << 16; coins[p] = c | c << 15 | c << 30 | c << 45;
    }
    /** Un coin de face, comme le jeu : l'ombre et la lumière moyennes des quatre mailles qui s'y touchent, devant elle. */
    private int coin(int f, int da, int db) {
        int a = g[f + da], b = g[f + db], c = cache[a] && cache[b] ? a : g[f + da + db], m = g[f], j = jour[m], ja = jour[a] == 0 ? j : jour[a], jb = jour[b] == 0 ? j : jour[b], jc = jour[c] == 0 ? j : jour[c];
        int o = (ombre[a] ? 1 : 0) + (ombre[b] ? 1 : 0) + (ombre[c] ? 1 : 0) + (ombre[m] ? 1 : 0); return o << 12 | (j >> 4) + (ja >> 4) + (jb >> 4) + (jc >> 4) << 6 | (j & 15) + (ja & 15) + (jb & 15) + (jc & 15);
    }
    private void poser(int d, int n, int a, int b, int la, int lb, int id, int[] coins) {
        Bloc k = blocs[id & 0xFFFF]; float q = pas, C = Volume.cote(r.niveau); float[] pa = {a * q, (a + la) * q}, pb = {b * q, (b + lb) * q}; float pn = (n + (d & 1)) * q; if (k != null && k.eau && d == 1) pn -= 1 - k.haut; int[] tour = TOURS[d]; Couche[] cs = k == null ? null : k.faces[d];
        int[] ordre = {0, 1, 2, 3}; int[] c = new int[4]; for (int i = 0; i < 4; i++) c[i] = coins[tour[i * 2] + 2 * tour[i * 2 + 1]]; if ((c[0] >> 12) + (c[2] >> 12) > (c[1] >> 12) + (c[3] >> 12)) ordre = new int[]{1, 2, 3, 0};
        for (int e = 0; e < (cs == null ? 1 : cs.length); e++) {
            Couche u = cs == null ? null : cs[e]; int f = u == null ? 0 : u.forme, teinte = u == null ? 0x0A0A0A : couleur(k, id & 0xFFFF, u.teinte, id >>> 16); long m = place(f);
            for (int s : ordre) {
                float x, y, z, A = pa[tour[s * 2]], B = pb[tour[s * 2 + 1]]; if (d < 2) { x = A; y = pn; z = B; } else if (d < 4) { x = A; y = B; z = pn; } else { x = pn; y = B; z = A; }
                float uu = u(d, x, y, z, C, r.haut), vv = v(d, x, y, z, C, r.haut); if (u != null) { if ((u.sens & 1) != 0) { float w = uu; uu = vv; vv = w; } float M = Math.max(C, r.haut); if ((u.sens & 2) != 0) uu = M - uu; if ((u.sens & 4) != 0) vv = M - vv; }
                sommet(m, x, y, z, d, u, uu, vv, teinte, JOUR[d] * (1 - .2f * (c[s] >> 12)), (c[s] >> 6 & 63) * 4, (c[s] & 63) * 4, u == null ? NU : u.drapeaux); m += OCTETS;
            }
        }
    }
    private int couleur(Bloc k, int m, int index, int biome) { if (index < 0) return 0xFFFFFF; long cle = (long) m << 24 | (long) index << 16 | biome; Integer c = teintes.get(cle); if (c == null) teintes.put(cle, c = teinte(k, index, biomes[biome], new BlockPos(x0 + 32 * pas, 64, z0 + 32 * pas))); return c; }
    private long place(int f) { if (t.places[f] == null) t.places[f] = new ByteBufferBuilder(f == 0 ? 1 << 19 : 1 << 16); sommets[f] += 4; return t.places[f].reserve(4 * OCTETS); }
    private void sommet(long m, float x, float y, float z, int d, Couche u, float uu, float vv, int c, float ombre, int ciel, int feu, int drapeaux) {
        t.bas = Math.min(t.bas, (int) Math.floor(y)); t.haut = Math.max(t.haut, (int) Math.ceil(y)); float e = 1 / t.unite; MemoryUtil.memPutShort(m, (short) Math.round(x * e)); MemoryUtil.memPutShort(m + 2, (short) Math.round(y * e)); MemoryUtil.memPutShort(m + 4, (short) Math.round(z * e)); MemoryUtil.memPutShort(m + 6, (short) (d | (u == null ? 0 : u.dessus << 3)));
        MemoryUtil.memPutShort(m + 8, (short) (u == null ? 0 : u.u)); MemoryUtil.memPutShort(m + 10, (short) (u == null ? 0 : u.v)); MemoryUtil.memPutShort(m + 12, (short) Math.round(uu * TUILE)); MemoryUtil.memPutShort(m + 14, (short) Math.round(vv * TUILE));
        MemoryUtil.memPutByte(m + 16, (byte) (c >> 16)); MemoryUtil.memPutByte(m + 17, (byte) (c >> 8)); MemoryUtil.memPutByte(m + 18, (byte) c); MemoryUtil.memPutByte(m + 19, (byte) Math.round(ombre * 255)); MemoryUtil.memPutByte(m + 20, (byte) ciel); MemoryUtil.memPutByte(m + 21, (byte) feu); MemoryUtil.memPutByte(m + 22, (byte) (u == null ? 4 : u.taille)); MemoryUtil.memPutByte(m + 23, (byte) drapeaux);
    }
    /** Fleurs, dalles, barrières… : leur modèle, tel quel. */
    private void menus() {
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        for (int z = 0; z < Volume.COTE; z++) for (int x = 0; x < Volume.COTE; x++) for (int y = 0, i = ou(x + 1, 1, z + 1); y < h; y++, i++) {
            Bloc k = blocs[g[i]]; if (k == null || k.morceaux.isEmpty() || !touffes && k.etat.canBeReplaced()) continue; p.set(x0 + x, r.bas + y, z0 + z); var o = k.etat.getOffset(EmptyBlockGetter.INSTANCE, p); int bio = r.biome[(z >> 2) * 16 + (x >> 2)] & 255; if (bio >= biomes.length) bio = 0; int j = jour[g[i]];
            for (Morceau q : k.morceaux) { int ou = q.contre == null ? 0 : switch (q.contre) { case DOWN -> -1; case UP -> 1; case NORTH -> -l * H; case SOUTH -> l * H; case WEST -> -H; case EAST -> H; }; if (ou != 0 && cache[g[i + ou]]) continue; int lu = ou != 0 && jour[g[i + ou]] != 0 ? jour[g[i + ou]] : j, c = couleur(k, g[i], q.c.teinte, bio), d = q.face.get3DDataValue(); long m = place(q.c.forme); for (int s = 0; s < 4; s++, m += OCTETS) sommet(m, x + q.p[s * 3] + (float) o.x, y + q.p[s * 3 + 1] + (float) o.y, z + q.p[s * 3 + 2] + (float) o.z, d, q.c, q.t[s * 2], q.t[s * 2 + 1], c, q.ombre ? JOUR[d] : 1, (lu >> 4) * 16, (lu & 15) * 16, q.c.drapeaux | 8); }
        }
    }
}
