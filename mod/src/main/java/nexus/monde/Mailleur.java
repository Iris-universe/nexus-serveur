package nexus.monde;

import java.io.*;
import java.nio.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.zip.*;
import net.minecraft.core.*;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.*;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.shapes.*;
import nexus.scene.Pas;

/**
 * Un cube de 16 blocs du monde devient des faces et des murs, sans rien savoir des mods : leurs formes et leurs couleurs, demandées au bloc lui-même. Le format est dans docs/MONDES.md.
 * `relever` se fait sur le fil du serveur (des copies, quelques dizaines de microsecondes) ; `mailler`, n'importe où.
 */
final class Mailleur {
    private static final int N = 18, FACES = 120_000, FORMES = 48; private static final AABB CUBE = new AABB(0, 0, 0, 1, 1, 1);
    /** Ce qu'un état de bloc a de visible et de solide. cache : il cache la face d'à côté ; cube : il remplit sa case. */
    private record Etat(boolean vide, boolean cache, boolean cube, boolean murPlein, boolean plante, int liquide, boolean bouge, List<AABB> formes, List<AABB> murs, Teintes.Teinte t, int lum, String nom) {}
    private static final Map<BlockState, Etat> ETATS = new ConcurrentHashMap<>();
    private static List<AABB> boites(VoxelShape v) { List<AABB> l = v.toAabbs(); return l.size() > FORMES ? List.of(v.bounds()) : l; }
    private static boolean plein(List<AABB> l) { return l.size() == 1 && l.get(0).equals(CUBE); }
    private static Etat etat(BlockState s) {
        return ETATS.computeIfAbsent(s, k -> {
            var id = BuiltInRegistries.BLOCK.getKey(k.getBlock()); String nom = id.getNamespace() + "/" + id.getPath(); if (k.isAir()) return new Etat(true, false, false, false, false, 0, false, List.of(), List.of(), null, 0, nom);
            List<AABB> f, m; try { f = k.getRenderShape() == RenderShape.INVISIBLE ? List.of() : boites(k.getShape(EmptyBlockGetter.INSTANCE, BlockPos.ZERO)); } catch (RuntimeException e) { f = List.of(CUBE); } try { m = boites(k.getCollisionShape(EmptyBlockGetter.INSTANCE, BlockPos.ZERO)); } catch (RuntimeException e) { m = f; }
            var liq = k.getFluidState(); int l = liq.isEmpty() ? 0 : liq.is(net.minecraft.tags.FluidTags.LAVA) ? 2 : 1; boolean cube = plein(f), p = Teintes.plante(k); if (k.getBlock() instanceof net.minecraft.world.level.block.LiquidBlock) { f = List.of(); m = List.of(); cube = false; }
            return new Etat(false, cube && k.canOcclude(), cube, plein(m), p, l, k.getBlock().hasDynamicShape() || k.hasBlockEntity(), f, m, Teintes.de(k), k.getLightEmission(), nom); });
    }

    /** Une copie de ce qu'il faut, avec un bloc de plus tout autour. `vus` et `murs` : les formes que seul le monde connaît. */
    static final class Releve { final SectionPos s; final BlockState[] b = new BlockState[N * N * N]; final byte[] lum = new byte[N * N * N]; final Map<Integer, List<AABB>> vus = new HashMap<>(), murs = new HashMap<>(); /** La couleur du biome, par carré de quatre blocs. */ final int[] herbe = new int[16], feuille = new int[16]; Releve(SectionPos s) { this.s = s; }
        int peindre(int c, int x, int z) { int k = (z >> 2) * 4 + (x >> 2); return c == Teintes.VERT || c == Teintes.TIGE ? herbe[k] : c == Teintes.FEUILLE ? feuille[k] : c; } }
    private static int i(int x, int y, int z) { return ((y + 1) * N + z + 1) * N + x + 1; }
    private static final BlockState AIR = net.minecraft.world.level.block.Blocks.AIR.defaultBlockState();
    /** null : rien que de l'air. */
    static Releve relever(ServerLevel l, SectionPos s) {
        LevelChunkSection[][] c = new LevelChunkSection[9][]; for (int dz = -1; dz <= 1; dz++) for (int dx = -1; dx <= 1; dx++) { LevelChunk k = l.getChunkSource().getChunkNow(s.x() + dx, s.z() + dz); if (k != null) c[(dz + 1) * 3 + dx + 1] = k.getSections(); }
        int iy = l.getSectionIndexFromSectionY(s.y()); if (c[4] == null || iy < 0 || iy >= c[4].length || c[4][iy].hasOnlyAir()) return null; Releve r = new Releve(s); for (int k = 0; k < 16; k++) { var bi = c[4][iy].getNoiseBiome(k & 3, 2, k >> 2).value(); r.herbe[k] = Teintes.biome(bi, true); r.feuille[k] = Teintes.biome(bi, false); } var le = l.getLightEngine(); DataLayer[] ciel = new DataLayer[27], feu = new DataLayer[27];
        for (int y = -1; y <= 1; y++) for (int z = -1; z <= 1; z++) for (int x = -1; x <= 1; x++) { int k = ((y + 1) * 3 + z + 1) * 3 + x + 1; var q = SectionPos.of(s.x() + x, s.y() + y, s.z() + z); ciel[k] = le.getLayerListener(LightLayer.SKY).getDataLayerData(q); feu[k] = le.getLayerListener(LightLayer.BLOCK).getDataLayerData(q); }
        boolean aCiel = l.dimensionType().hasSkyLight(); int fond = aCiel ? 0 : Math.round(l.dimensionType().ambientLight() * 9);
        for (int y = -1; y <= 16; y++) for (int z = -1; z <= 16; z++) for (int x = -1; x <= 16; x++) {
            int cx = (x + 16 >> 4), cy = (y + 16 >> 4), cz = (z + 16 >> 4), k = (cy * 3 + cz) * 3 + cx, j = i(x, y, z), jy = iy + cy - 1; var cs = c[cz * 3 + cx]; r.b[j] = cs == null || jy < 0 || jy >= cs.length ? AIR : cs[jy].getBlockState(x & 15, y & 15, z & 15);
            // sans donnée de lumière du ciel, on est au-dessus de tout : plein jour
            int lc = !aCiel ? fond : ciel[k] == null ? cs == null || jy >= 0 && jy < cs.length && !dehors(l, s, x, y, z) ? 0 : 15 : ciel[k].get(x & 15, y & 15, z & 15), lf = feu[k] == null ? 0 : feu[k].get(x & 15, y & 15, z & 15); r.lum[j] = (byte) Math.max(lc, lf);
        }
        var p = new BlockPos.MutableBlockPos(); for (int y = 0; y < 16; y++) for (int z = 0; z < 16; z++) for (int x = 0; x < 16; x++) { int j = i(x, y, z); BlockState b = r.b[j]; if (b.isAir()) continue; Etat e = etat(b); if (!e.bouge) continue; p.set(s.minBlockX() + x, s.minBlockY() + y, s.minBlockZ() + z);
            try { var v = b.getShape(l, p); if (e.formes.isEmpty() ? b.getRenderShape() != RenderShape.INVISIBLE && !v.isEmpty() : !e.cube || !Shapes.block().equals(v)) r.vus.put(j, boites(v)); r.murs.put(j, boites(b.getCollisionShape(l, p))); } catch (RuntimeException x2) { /* la forme par défaut */ } }
        return r;
    }
    private static boolean dehors(ServerLevel l, SectionPos s, int x, int y, int z) { var c = l.getChunkSource().getChunkNow(s.minBlockX() + x >> 4, s.minBlockZ() + z >> 4); return c == null || s.minBlockY() + y >= c.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.WORLD_SURFACE, x & 15, z & 15); }

    /** octets : prêts à partir (sans numéro), vide s'il n'y a rien. murs : dans le repère de la scène. */
    record Maille(byte[] octets, Pas.Boite[] murs, int faces) {}
    private static final class Sortie {
        final Map<Long, Integer> rangs = new HashMap<>(); final ByteArrayOutputStream noms = new ByteArrayOutputStream(); ByteBuffer f = ByteBuffer.allocate(1 << 16).order(ByteOrder.LITTLE_ENDIAN); int n;
        int rang(Etat e, int grain, int c) { long k = (long) System.identityHashCode(e.nom) << 30 ^ (long) grain << 24 ^ c; return rangs.computeIfAbsent(k, q -> { byte[] b = e.nom.getBytes(StandardCharsets.UTF_8); int t = Math.min(b.length, 120); noms.write(grain); noms.write(c >> 16); noms.write(c >> 8); noms.write(c); noms.write(t); noms.write(b, 0, t); return rangs.size(); }); }
        void face(int nom, int sens, int lum, int coins, double d, double u0, double v0, double u1, double v1) { if (n >= FACES) return; if (f.remaining() < 15) f = ByteBuffer.allocate(f.capacity() * 2).order(ByteOrder.LITTLE_ENDIAN).put(f.flip()); f.putShort((short) nom).put((byte) sens).put((byte) lum).put((byte) coins); for (double x : new double[]{d, u0, v0, u1, v1}) f.putShort(q(x)); n++; }
    }
    private static short q(double x) { return (short) Math.clamp(Math.round(x * 256), 0, 65535); }
    private static int clarte(int l) { double v = l / 15.0; return (int) Math.round(255 * (.1 + .9 * v / (4 - 3 * v))); }
    private static final int[][] SENS = {{-1, 0, 0}, {1, 0, 0}, {0, -1, 0}, {0, 1, 0}, {0, 0, -1}, {0, 0, 1}};
    private static int couleur(Teintes.Teinte t, int sens) { return sens == 3 ? t.dessus() : sens == 2 ? t.dessous() : t.cote(); }
    private static final Teintes.Teinte MER = new Teintes.Teinte(Teintes.EAU, 0x3E6FD0, 0x3E6FD0, 0x3E6FD0), FEU = new Teintes.Teinte(Teintes.LUEUR, 0xE8701C, 0xE8701C, 0xE8701C);

    static Maille mailler(Releve r, BlockPos o) {
        Etat[] e = new Etat[N * N * N]; for (int j = 0; j < e.length; j++) e[j] = etat(r.b[j]); Sortie s = new Sortie(); long[] m = new long[256]; int[] p = new int[3];
        for (int f = 0; f < 6; f++) { int a = f / 2, u = (a + 1) % 3, v = (a + 2) % 3; int[] d = SENS[f]; boolean plus = (f & 1) == 1;
            for (int k = 0; k < 16; k++) { boolean rien = true;
                for (int y = 0; y < 16; y++) for (int x = 0; x < 16; x++) { p[a] = k; p[u] = x; p[v] = y; int j = i(p[0], p[1], p[2]), h = i(p[0] + d[0], p[1] + d[1], p[2] + d[2]); Etat q = e[j], w = e[h]; long c = 0;
                    if (q.cube && !r.vus.containsKey(j) && !w.cache && !(w == q || w.cube && w.nom == q.nom && !q.cache)) { int ao = 0; for (int i = 0; i < 4; i++) { int su = i == 1 || i == 2 ? 1 : -1, sv = i >= 2 ? 1 : -1; int[] g = {p[0] + d[0], p[1] + d[1], p[2] + d[2]}; g[u] += su; boolean b1 = e[i(g[0], g[1], g[2])].cache; g[v] += sv; boolean b2 = e[i(g[0], g[1], g[2])].cache; g[u] -= su; boolean b3 = e[i(g[0], g[1], g[2])].cache; ao |= (b1 && b3 ? 0 : 3 - (b1 ? 1 : 0) - (b2 ? 1 : 0) - (b3 ? 1 : 0)) << i * 2; }
                        c = 1L + s.rang(q, q.t.grain(), r.peindre(couleur(q.t, f), p[0], p[2])) | (long) clarte(Math.max(r.lum[h], q.lum)) << 20 | (long) ao << 28; }
                    else if (q.liquide > 0 && f == 3 && w.liquide == 0) c = 1L + s.rang(q, q.liquide == 1 ? Teintes.EAU : Teintes.LUEUR, (q.liquide == 1 ? MER : FEU).dessus()) | (long) clarte(Math.max(r.lum[h], q.lum)) << 20 | 255L << 28 | 1L << 40;
                    m[y * 16 + x] = c; rien &= c == 0; }
                if (rien) continue;
                for (int y = 0; y < 16; y++) for (int x = 0; x < 16; x++) { long c = m[y * 16 + x]; if (c == 0) continue; int l = 1, g = 1; while (x + l < 16 && m[y * 16 + x + l] == c) l++; suite: while (y + g < 16) { for (int i = 0; i < l; i++) if (m[(y + g) * 16 + x + i] != c) break suite; g++; } for (int i = 0; i < g; i++) Arrays.fill(m, (y + i) * 16 + x, (y + i) * 16 + x + l, 0);
                    s.face((int) (c & 0xFFFFF) - 1, f, (int) (c >> 20) & 255, (int) (c >> 28) & 255, k + ((c >> 40 & 1) != 0 ? .875 : plus ? 1 : 0), x, y, x + l, y + g); }
            } }
        // ce qui ne remplit pas sa case : chaque boîte de sa forme
        for (int y = 0; y < 16; y++) for (int z = 0; z < 16; z++) for (int x = 0; x < 16; x++) { int j = i(x, y, z); Etat q = e[j]; if (q.vide) continue; List<AABB> vus = r.vus.get(j); if (q.cube && vus == null) continue; int ici = r.lum[j];
            if (q.plante) { double h = q.formes.isEmpty() ? .9 : Math.clamp(q.formes.get(0).maxY + .15, .3, 1); s.face(s.rang(q, Teintes.PLANTE, r.peindre(q.t.cote(), x, z)), 6, clarte(Math.max(ici, q.lum)), 255, x + .5, y, z + .5, .45, h); continue; }
            for (AABB b : vus == null ? q.formes : vus) for (int f = 0; f < 6; f++) { int a = f / 2; boolean plus = (f & 1) == 1; double[] lo = {b.minX, b.minY, b.minZ}, hi = {b.maxX, b.maxY, b.maxZ}, w = {x, y, z}; double c = plus ? hi[a] : lo[a]; int h = i(x + SENS[f][0], y + SENS[f][1], z + SENS[f][2]); boolean bord = plus ? c >= 1 - 1e-6 : c <= 1e-6; if (bord && e[h].cache) continue;
                int u = (a + 1) % 3, v = (a + 2) % 3; if (hi[u] - lo[u] < .002 || hi[v] - lo[v] < .002) continue; s.face(s.rang(q, q.t.grain(), r.peindre(couleur(q.t, f), x, z)), f, clarte(Math.max(q.lum, bord ? r.lum[h] : Math.max(ici, f == 3 ? r.lum[i(x, y + 1, z)] : 0))), f == 2 ? 0xAA : 255, w[a] + c, w[u] + lo[u], w[v] + lo[v], w[u] + hi[u], w[v] + hi[v]); } }
        // les murs : le plein d'abord, en grands blocs
        List<double[]> murs = new ArrayList<>(); boolean[] pl = new boolean[4096]; for (int y = 0; y < 16; y++) for (int z = 0; z < 16; z++) for (int x = 0; x < 16; x++) { int j = i(x, y, z); Etat q = e[j]; if (q.vide) continue; List<AABB> w = r.murs.get(j); if (w == null ? q.murPlein : plein(w)) { pl[(y << 8) + (z << 4) + x] = true; continue; }
            for (AABB b : w == null ? q.murs : w) murs.add(new double[]{x + b.minX, y + b.minY, z + b.minZ, x + b.maxX, y + b.maxY, z + b.maxZ}); if (q.liquide > 0 && e[i(x, y + 1, z)].liquide == 0) murs.add(new double[]{x, y + .75, z, x + 1, y + .875, z + 1}); /* on marche sur l'eau : ici personne ne nage */ }
        for (int y = 0; y < 16; y++) for (int z = 0; z < 16; z++) for (int x = 0; x < 16; x++) { if (!pl[(y << 8) + (z << 4) + x]) continue; int l = 1, g = 1, h = 1; while (x + l < 16 && pl[(y << 8) + (z << 4) + x + l]) l++; while (z + g < 16 && ligne(pl, x, y, z + g, l)) g++; haut: while (y + h < 16) { for (int k = 0; k < g; k++) if (!ligne(pl, x, y + h, z + k, l)) break haut; h++; } for (int b = 0; b < h; b++) for (int k = 0; k < g; k++) Arrays.fill(pl, (y + b << 8) + (z + k << 4) + x, (y + b << 8) + (z + k << 4) + x + l, false); murs.add(new double[]{x, y, z, x + l, y + h, z + g}); }
        int[] or = {r.s.minBlockX() - o.getX(), r.s.minBlockY() - o.getY(), r.s.minBlockZ() - o.getZ()}; int nm = Math.min(murs.size(), 65535); Pas.Boite[] bo = new Pas.Boite[nm]; ByteBuffer g = ByteBuffer.allocate(20 + s.noms.size() + s.n * 15 + nm * 12).order(ByteOrder.LITTLE_ENDIAN); for (int x : or) g.putInt(x); g.putShort((short) s.rangs.size()).put(s.noms.toByteArray()).putInt(s.n).put(s.f.flip()).putShort((short) nm);
        for (int k = 0; k < nm; k++) { double[] b = murs.get(k), a = new double[3], z = new double[3]; for (int x = 0; x < 6; x++) { short v = q(b[x]); g.putShort(v); (x < 3 ? a : z)[x % 3] = (v & 0xFFFF) / 256.0 + or[x % 3]; } bo[k] = new Pas.Boite(a, z, 0, new double[3]); }
        if (s.n == 0 && nm == 0) return new Maille(new byte[0], bo, 0); Deflater df = new Deflater(4); df.setInput(g.array(), 0, g.position()); df.finish(); var z = new ByteArrayOutputStream(); byte[] t = new byte[8192]; while (!df.finished()) z.write(t, 0, df.deflate(t)); df.end(); return new Maille(z.toByteArray(), bo, s.n);
    }
    private static boolean ligne(boolean[] p, int x, int y, int z, int l) { for (int i = 0; i < l; i++) if (!p[(y << 8) + (z << 4) + x + i]) return false; return true; }
    private Mailleur() {}
}
