package nexus;

import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.*;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.storage.ChunkSerializer;
import net.neoforged.neoforge.gametest.*;
import nexus.pions.Volume;

/** Le vrai terrain au loin : un chunk du monde d'essai, tel qu'il s'écrit, revient avec ses vrais blocs ; ce qui est abîmé est refusé. L'image : essai dans le vrai jeu. */
@GameTestHolder("nexus")
@PrefixGameTestTemplate(false)
public class EssaisLointain {
    private static CompoundTag chunk(GameTestHelper h, BlockPos p) { var l = h.getLevel(); return ChunkSerializer.write(l, l.getChunk(p)); }
    private static BlockState a(Volume.Recu r, BlockPos p) { int n = r.niveau, c = Volume.cote(n), x = Math.floorMod(p.getX(), c) >> n, z = Math.floorMod(p.getZ(), c) >> n; int k = r.grille[((z + 1) * Volume.BORD + x + 1) * r.mailles + (p.getY() - r.bas >> n)]; return r.etats[k]; }
    /** Une arche en haut du ciel : du vide dessous, de la pierre dessus. */
    @GameTest(template = "vide") public static void une_arche_reste_une_arche(GameTestHelper h) throws java.io.IOException {
        BlockPos o = new BlockPos(h.absolutePos(BlockPos.ZERO).getX() & ~15, 240, h.absolutePos(BlockPos.ZERO).getZ() & ~15); var l = h.getLevel(); for (int x = 0; x < 16; x++) for (int z = 4; z < 12; z++) for (int y = 0; y < 8; y++) if (y >= 4 || x < 4 || x >= 12) l.setBlock(o.offset(x, y, z), Blocks.GOLD_BLOCK.defaultBlockState(), 2);
        CompoundTag t = chunk(h, o); for (int n = 0; n < 3; n++) { var r = Volume.essaiCarre(t, o.getX() >> 4, o.getZ() >> 4, l.getMinBuildHeight(), l.getHeight(), n); if (r == null) { h.fail("illisible, finesse " + n); return; } var dessus = a(r, o.offset(8, 7, 8)); if (dessus == null || !dessus.is(Blocks.GOLD_BLOCK)) h.fail("pas d'arche à la finesse " + n + " : " + dessus); var dessous = a(r, o.offset(8, 1, 8)); if (dessous == null || !dessous.isAir()) h.fail("arche bouchée à la finesse " + n + " : " + dessous); }
        long e = Volume.essaiEmpreinte(t); if (e != Volume.essaiEmpreinte(chunk(h, o))) h.fail("empreinte différente sans rien changer"); l.setBlock(o.offset(8, 9, 8), Blocks.DIRT.defaultBlockState(), 2); if (e == Volume.essaiEmpreinte(chunk(h, o))) h.fail("un bloc posé ne se voit pas");
        for (BlockPos p : BlockPos.betweenClosed(o, o.offset(15, 9, 15))) l.setBlock(p, Blocks.AIR.defaultBlockState(), 2); h.succeed();
    }
    @GameTest(template = "vide") public static void huit_mailles_en_une(GameTestHelper h) {
        int p = Volume.cle(Block.getId(Blocks.STONE.defaultBlockState()), 0), e = Volume.cle(Block.getId(Blocks.GRASS_BLOCK.defaultBlockState()), 0), v = Volume.cle(Block.getId(Blocks.WATER.defaultBlockState()), 0xE0), t = Volume.cle(Block.getId(Blocks.OAK_LOG.defaultBlockState()), 0), a = Volume.AIR;
        if (Volume.essaiFondre(new int[]{p, p, p, p, e, e, e, e}, 1) != e) h.fail("l'herbe est dessus"); if (Volume.essaiFondre(new int[]{p, p, p, p, v, v, v, v}, 2) >>> 8 != v >>> 8) h.fail("un étang est de l'eau"); if (Volume.essaiFondre(new int[]{t, a, a, a, t, a, a, a}, 1) != t) h.fail("un tronc reste"); if (Volume.essaiFondre(new int[]{p, a, a, a, a, a, a, a}, 1) != a) h.fail("un caillou disparaît"); if (Volume.essaiFondre(new int[]{-1, -1, -1, -1, -1, -1, -1, -1}, 1) != Volume.PLEIN) h.fail("la roche enterrée le reste"); h.succeed();
    }
    @GameTest(template = "vide") public static void un_volume_abime_ne_casse_rien(GameTestHelper h) {
        BlockPos o = h.absolutePos(BlockPos.ZERO); var l = h.getLevel(); List<BlockState> s = new ArrayList<>(); byte[] b = Volume.essaiCorps(chunk(h, o), o.getX() >> 4, o.getZ() >> 4, l.getMinBuildHeight(), l.getHeight(), s); if (Volume.recevoir(0, s, b) == null) h.fail("le bon est refusé"); if (Volume.recevoir(9, s, b) != null || Volume.recevoir(0, s, new byte[0]) != null || Volume.recevoir(0, s, Arrays.copyOf(b, b.length / 2)) != null) h.fail("un mauvais est accepté");
        var r = new Random(7); for (int n = 0; n < 300; n++) { byte[] x = b.clone(); for (int k = 0; k < 3; k++) x[r.nextInt(x.length)] = (byte) r.nextInt(); Volume.recevoir(0, s, x); } h.succeed();
    }
}
