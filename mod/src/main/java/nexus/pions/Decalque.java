package nexus.pions;

import java.io.*;
import java.util.*;
import net.minecraft.core.*;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.*;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.*;
import net.minecraft.world.level.*;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.MapColor;
import net.neoforged.neoforge.network.PacketDistributor;

/** Le décor d'une porte (Miroir) quand il contient des blocs que ce serveur ne connaît pas : il pose un bloc du jeu qui leur ressemble, et dit aux joueurs proches ce que c'était (Decors). */
public final class Decalque {
    private static final Map<Object, BlockState> PAREILS = new HashMap<>();
    /** Chez celui qui a le bloc : ce qui lui ressemble dans le jeu nu, à mettre dans sa vue. null : tout le monde l'a. */
    public static CompoundTag nu(BlockState e) {
        ResourceLocation k = BuiltInRegistries.BLOCK.getKey(e.getBlock()); if (Etranger.base(BuiltInRegistries.BLOCK, k)) return null; var v = EmptyBlockGetter.INSTANCE; BlockState r;
        try { if (!e.getFluidState().isEmpty()) r = e.getFluidState().is(net.minecraft.tags.FluidTags.LAVA) ? Blocks.LAVA.defaultBlockState() : Blocks.WATER.defaultBlockState(); else if (!e.isCollisionShapeFullBlock(v, BlockPos.ZERO)) r = Blocks.AIR.defaultBlockState(); else if (e.getMapColor(v, BlockPos.ZERO) == MapColor.NONE) r = Blocks.STONE.defaultBlockState(); else r = pareil(e.getMapColor(v, BlockPos.ZERO), e.getLightEmission(v, BlockPos.ZERO) > 7); } catch (RuntimeException x) { r = Blocks.STONE.defaultBlockState(); }
        return NbtUtils.writeBlockState(r);
    }
    /** Le premier bloc plein et ordinaire du jeu de cette couleur. */
    private static BlockState pareil(MapColor c, boolean luit) {
        return PAREILS.computeIfAbsent(List.of(c.id, luit), x -> { var v = EmptyBlockGetter.INSTANCE; BlockState seul = null; for (Block b : BuiltInRegistries.BLOCK) { if (!Etranger.base(BuiltInRegistries.BLOCK, BuiltInRegistries.BLOCK.getKey(b)) || b instanceof EntityBlock || b instanceof Fallable) continue; BlockState s = b.defaultBlockState(); if (s.getMapColor(v, BlockPos.ZERO) != c || !s.isCollisionShapeFullBlock(v, BlockPos.ZERO) || !s.canOcclude() && !luit) continue; if (s.getLightEmission(v, BlockPos.ZERO) > 7 == luit) return s; if (seul == null) seul = s; } return seul == null ? (luit ? Blocks.GLOWSTONE : Blocks.STONE).defaultBlockState() : seul; });
    }
    public static boolean inconnu(CompoundTag t) { ResourceLocation k = ResourceLocation.tryParse(t.getString("Name")); return k != null && !BuiltInRegistries.BLOCK.containsKey(k); }
    /** Les couleurs de là-bas : herbe, feuilles, eau, ciel, brume, par carré de 4 blocs, et 8 biomes au plus. Sans elles, le décor prend la couleur d'un pré ordinaire, et tout change d'un coup à l'arrivée. */
    public static final int CASE = 4, BIOMES = 8, TEINTES = 6, CLIMATS = 3;
    /** Un serveur sans écran n'a pas l'image des couleurs d'herbe et de feuilles : la lui demander rend du noir. Ses trois coins en donnent une couleur proche ; la vraie, c'est le jeu du joueur qui la lit, avec le climat (Decors). */
    public static int climat(Biome b, boolean herbe) { var k = b.getModifiedClimateSettings(); float t = Math.clamp(k.temperature(), 0, 1), p = Math.clamp(k.downfall(), 0, 1) * t; int a = herbe ? 0x80B497 : 0x60A17B, s = herbe ? 0xBFB755 : 0xAEA42A, h = herbe ? 0x47CD33 : 0x1ABF00, c = 0; for (int d = 16; d >= 0; d -= 8) c = c << 8 | Math.round((a >> d & 255) * (1 - t) + (s >> d & 255) * (t - p) + (h >> d & 255) * p); return c; }
    /** Température, pluie (en bits), puis : 1 l'herbe a sa couleur à elle, 2 les feuilles aussi, et au-dessus le mélange de l'herbe (marais, forêt sombre). */
    static int[] climats(Biome b) { var k = b.getModifiedClimateSettings(); var e = b.getSpecialEffects(); return new int[]{Float.floatToIntBits(k.temperature()), Float.floatToIntBits(k.downfall()), (e.getGrassColorOverride().isPresent() ? 1 : 0) | (e.getFoliageColorOverride().isPresent() ? 2 : 0) | e.getGrassColorModifier().ordinal() << 2}; }
    public static void teintes(ServerLevel w, BlockPos coin, int l, CompoundTag o) {
        int n = (l + CASE - 1) / CASE; Map<Object, Integer> m = new LinkedHashMap<>(); int[] ou = new int[n * n], c = new int[BIOMES * TEINTES], cl = new int[BIOMES * CLIMATS]; var p = new BlockPos.MutableBlockPos();
        for (int i = 0; i < ou.length; i++) { p.set(coin.getX() + i % n * CASE + 2, coin.getY(), coin.getZ() + i / n * CASE + 2); var b = w.getBiome(p); Integer k = m.get(b); if (k == null) { if (m.size() >= BIOMES) continue; m.put(b, k = m.size()); var x = b.value(); var e = x.getSpecialEffects(); System.arraycopy(climats(x), 0, cl, k * CLIMATS, CLIMATS); int[] t = {e.getGrassColorModifier().modifyColor(p.getX(), p.getZ(), e.getGrassColorOverride().orElseGet(() -> climat(x, true))), e.getFoliageColorOverride().orElseGet(() -> climat(x, false)), x.getWaterColor(), x.getWaterFogColor(), x.getSkyColor(), x.getFogColor()}; System.arraycopy(t, 0, c, k * TEINTES, TEINTES); } ou[i] = k; }
        o.putIntArray("teintes", Arrays.copyOf(c, m.size() * TEINTES)); o.putIntArray("biomes", ou); o.putIntArray("climats", Arrays.copyOf(cl, m.size() * CLIMATS));
    }
    /** blocs : numéros dans la palette, le coin d'abord ; `quels` : ceux de la palette qu'on ne connaît pas. Vide s'il n'y en a pas. */
    public static byte[] ecrire(String monde, BlockPos coin, int l, int h, int[] blocs, ListTag palette, BitSet quels, CompoundTag vue) {
        int[] num = new int[palette.size()]; ListTag p = new ListTag(); for (int i = quels.nextSetBit(0); i >= 0; i = quels.nextSetBit(i + 1)) { num[i] = p.size(); CompoundTag c = palette.getCompound(i).copy(); c.remove("nu"); p.add(c); }
        int n = 0; for (int b : blocs) if (quels.get(b)) n++; int[] te = vue.getIntArray("teintes"), bi = vue.getIntArray("biomes"); boolean peint = te.length > 0 && te.length <= BIOMES * TEINTES && bi.length <= 4096; if (n == 0 && !peint) return new byte[0]; int[] ou = new int[n], quoi = new int[n]; n = 0; int avant = 0; for (int i = 0; i < blocs.length; i++) if (quels.get(blocs[i])) { ou[n] = i - avant; avant = i; quoi[n++] = num[blocs[i]]; }
        CompoundTag t = new CompoundTag(); t.putString("monde", monde); t.putInt("x", coin.getX()); t.putInt("y", coin.getY()); t.putInt("z", coin.getZ()); t.putInt("l", l); t.putInt("h", h); t.putIntArray("ou", ou); t.putIntArray("quoi", quoi); t.put("palette", p); if (peint) { t.putIntArray("teintes", te); t.putIntArray("biomes", bi); int[] cl = vue.getIntArray("climats"); if (cl.length <= BIOMES * CLIMATS) t.putIntArray("climats", cl); }
        try { var o = new ByteArrayOutputStream(); NbtIo.write(t, new DataOutputStream(o)); byte[] r = Accueil.comprimer(o.toByteArray()); if (r.length <= 1 << 19) return r; Etranger.LOG.warn("Décor trop chargé : {} Ko", r.length >> 10); } catch (IOException e) { Etranger.LOG.warn("Décor : {}", e.toString()); } return new byte[0];
    }
    public static boolean envoyer(ServerPlayer j, int place, byte[] b) { if (j.connection == null || !j.connection.hasChannel(Etranger.Decor.T)) return false; PacketDistributor.sendToPlayer(j, new Etranger.Decor(place, b)); return true; }
    private Decalque() {}
}
