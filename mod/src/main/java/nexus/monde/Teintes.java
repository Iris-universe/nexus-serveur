package nexus.monde;

import com.google.gson.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.*;

/** De quoi un bloc a l'air pour qui n'a ni Minecraft ni ce mod : un grain à nous, une couleur par côté. La couleur est la moyenne de sa propre image quand on l'a ici, sinon celle qu'il a sur une carte. Son image ne part jamais. */
final class Teintes {
    /** grain : rang dans Formes.GRAINS, ou LUEUR ; dessus, cote, dessous : 0xRRGGBB. */ record Teinte(int grain, int dessus, int cote, int dessous) {}
    static final int PIERRE = 0, TERRE = 1, HERBE = 2, PLANCHES = 3, TRONC = 4, FEUILLES = 5, SABLE = 6, LAINE = 7, METAL = 8, VERRE = 9, EAU = 10, PLANTE = 11, TAILLE = 12, LUEUR = 13;
    private static final Map<Block, int[]> MOYENNES = new ConcurrentHashMap<>(); private static final int[] RIEN = {};
    /** Ces trois-là prennent la couleur du biome (biome()). */ static final int VERT = 0x7FB24A, FEUILLE = 0x4C7F2C, TIGE = 0x69A03C;
    /** L'herbe (ou les feuilles) d'un biome : selon sa chaleur et sa pluie, entre trois couleurs ; sinon ce que le biome dit lui-même. */
    static int biome(net.minecraft.world.level.biome.Biome b, boolean herbe) {
        var e = b.getSpecialEffects(); var dit = herbe ? e.getGrassColorOverride() : e.getFoliageColorOverride(); double t = Math.clamp(b.getBaseTemperature(), 0, 1), h = Math.clamp(b.getModifiedClimateSettings().downfall(), 0, 1) * t; int froid = herbe ? 0x80B497 : 0x60A17B, sec = herbe ? 0xBFB755 : 0xAEA42A, humide = herbe ? 0x47CD33 : 0x1ABF00, r = 0;
        for (int i = 0; i <= 16; i += 8) { double x = dit.isPresent() ? dit.get() >> i & 255 : (froid >> i & 255) * (1 - t) + (sec >> i & 255) * (t - h) + (humide >> i & 255) * h; r |= (int) Math.clamp(x * (herbe ? .7 : .6), 0, 255) << i; } return r;
    }

    static Teinte de(BlockState s) {
        Block b = s.getBlock(); int g = grain(s), carte; try { carte = s.getMapColor(EmptyBlockGetter.INSTANCE, BlockPos.ZERO).col; } catch (RuntimeException e) { carte = 0x808080; } if (carte == 0) carte = g == VERRE ? 0xDDEEF4 : 0x8C8C8C;
        int[] m = MOYENNES.computeIfAbsent(b, Teintes::moyennes);
        if (b == Blocks.GRASS_BLOCK) return new Teinte(g, VERT, 0x86643F, 0x86603F); if (b == Blocks.WATER) return new Teinte(EAU, 0x3E6FD0, 0x3E6FD0, 0x3E6FD0); if (b == Blocks.LAVA) return new Teinte(LUEUR, 0xE8701C, 0xE8701C, 0xE8701C);
        if (m.length == 3) { int d = m[0], c = m[1], f = m[2]; if (g == FEUILLES || g == PLANTE || b instanceof GrassBlock || b instanceof VineBlock) { int t = g == FEUILLES ? FEUILLE : VERT; if (gris(d)) d = fois(d, t); if (gris(c) && !(b instanceof GrassBlock)) c = fois(c, t); } return new Teinte(g, d, c, f); }
        if (g == FEUILLES) carte = b.toString().contains("birch") ? 0x6B9140 : b.toString().contains("spruce") ? 0x426B42 : b.toString().contains("cherry") ? 0xE3A9C7 : b.toString().contains("azalea") ? 0x6E8A3A : (carte & 0xFF00) == 0x7C00 ? 0x4C7F2C : carte; else if (g == PLANTE && (carte & 0xFF00) == 0x7C00) carte = fleur(b);
        return new Teinte(g, carte, carte, carte);
    }
    /** Une fleur de Minecraft a la couleur d'une feuille sur les cartes. */
    private static int fleur(Block b) { String n = BuiltInRegistries.BLOCK.getKey(b).getPath(); String[] k = {"dandelion", "poppy", "blue_orchid", "allium", "azure", "red_tulip", "orange_tulip", "white_tulip", "pink_tulip", "oxeye", "cornflower", "lily_of", "sunflower", "lilac", "rose", "peony", "torchflower", "wheat", "carrots", "beetroot", "sugar"}; int[] c = {0xF5D537, 0xD8352A, 0x3FA9E0, 0xB578DE, 0xE6E8E0, 0xD0392F, 0xE8862E, 0xE9EDE6, 0xE8A9D0, 0xEDEDE0, 0x4468D8, 0xF2F5F0, 0xF2C52B, 0xBE86C4, 0xC92A2A, 0xE4B1D8, 0xE8782A, 0xD0B04A, 0x5FA03A, 0x5FA03A, 0x8FC267}; for (int i = 0; i < k.length; i++) if (n.contains(k[i])) return c[i]; return TIGE; }
    private static boolean gris(int c) { int r = c >> 16 & 255, v = c >> 8 & 255, b = c & 255; return Math.max(r, Math.max(v, b)) - Math.min(r, Math.min(v, b)) < 14; }
    private static int fois(int a, int b) { int r = 0; for (int i = 0; i <= 16; i += 8) r |= Math.min(255, (a >> i & 255) * (b >> i & 255) / 190) << i; return r; }
    private static int grain(BlockState s) {
        Block b = s.getBlock(); if (s.getLightEmission() >= 9) return LUEUR; SoundType q = s.getSoundType(); if (b instanceof LeavesBlock) return FEUILLES; if (plante(s)) return PLANTE; if (b instanceof GrassBlock) return HERBE;
        if (q == SoundType.GLASS || b instanceof TransparentBlock) return VERRE; if (b instanceof RotatedPillarBlock && (q == SoundType.WOOD || q == SoundType.CHERRY_WOOD || q == SoundType.NETHER_WOOD || q == SoundType.STEM)) return TRONC; if (q == SoundType.WOOD || q == SoundType.CHERRY_WOOD || q == SoundType.NETHER_WOOD || q == SoundType.BAMBOO_WOOD || q == SoundType.LADDER || q == SoundType.CHISELED_BOOKSHELF) return PLANCHES;
        if (q == SoundType.SAND || q == SoundType.SNOW || q == SoundType.POWDER_SNOW) return SABLE; if (q == SoundType.WOOL) return LAINE; if (q == SoundType.METAL || q == SoundType.COPPER || q == SoundType.NETHERITE_BLOCK || q == SoundType.ANVIL || q == SoundType.LANTERN || q == SoundType.CHAIN) return METAL; if (q == SoundType.GRAVEL || q == SoundType.ROOTED_DIRT || q == SoundType.MUD) return TERRE; if (q == SoundType.GRASS || q == SoundType.MOSS) return HERBE;
        String n = BuiltInRegistries.BLOCK.getKey(b).getPath(); return n.contains("brick") || n.contains("tile") || n.contains("cobble") ? TAILLE : PIERRE;
    }
    static boolean plante(BlockState s) { return s.getBlock() instanceof BushBlock && !(s.getBlock() instanceof WaterlilyBlock) || s.getBlock() instanceof SugarCaneBlock || s.getBlock() instanceof GrowingPlantBlock; }

    // --- la moyenne de son image, si elle est ici (mods du serveur ; tout, dans un monde solo) -------------------------------------------
    private static byte[] ressource(String esp, String chemin) {
        try { var m = net.neoforged.fml.ModList.get().getModFileById(esp); Path p = m == null ? null : m.getFile().findResource("assets", esp, chemin); return p != null && Files.isRegularFile(p) ? Files.readAllBytes(p) : null; } catch (IOException | RuntimeException e) { return null; }
    }
    private static JsonObject json(String esp, String chemin) { byte[] b = ressource(esp, chemin); return b == null ? null : JsonParser.parseString(new String(b, StandardCharsets.UTF_8)).getAsJsonObject(); }
    private static String modele(JsonElement e) { if (e == null) return null; if (e.isJsonArray()) return e.getAsJsonArray().isEmpty() ? null : modele(e.getAsJsonArray().get(0)); JsonObject o = e.getAsJsonObject(); if (o.has("model") && o.get("model").isJsonPrimitive()) return o.get("model").getAsString(); for (String k : List.of("variants", "multipart", "apply")) if (o.has(k)) return modele(o.get(k)); for (var x : o.entrySet()) if (x.getValue().isJsonObject() || x.getValue().isJsonArray()) { String r = modele(x.getValue()); if (r != null) return r; } return null; }
    private static int[] moyennes(Block b) {
        try {
            ResourceLocation id = BuiltInRegistries.BLOCK.getKey(b); String m = modele(json(id.getNamespace(), "blockstates/" + id.getPath() + ".json")); Map<String, String> t = new HashMap<>();
            for (int i = 0; m != null && i < 8; i++) { ResourceLocation q = ResourceLocation.parse(m); JsonObject o = json(q.getNamespace(), "models/" + q.getPath() + ".json"); if (o == null) break; if (o.has("textures")) for (var e : o.getAsJsonObject("textures").entrySet()) if (e.getValue().isJsonPrimitive()) t.putIfAbsent(e.getKey(), e.getValue().getAsString()); m = o.has("parent") ? o.get("parent").getAsString() : null; }
            if (t.isEmpty()) return RIEN; Integer c = image(t, "side", "all", "cross", "wall", "front", "texture", "0", "1", "particle"), d = image(t, "top", "end", "up", "all"), f = image(t, "bottom", "end", "down", "all"); if (c == null) for (String k : t.keySet()) if ((c = image(t, k)) != null) break; if (c == null) c = d; if (c == null) return RIEN; return new int[]{d == null ? c : d, c, f == null ? c : f};
        } catch (RuntimeException e) { return RIEN; }
    }
    private static Integer image(Map<String, String> t, String... cles) {
        for (String k : cles) { String v = t.get(k); for (int i = 0; v != null && v.startsWith("#") && i < 8; i++) v = t.get(v.substring(1)); if (v == null || v.startsWith("#")) continue; ResourceLocation q = ResourceLocation.tryParse(v); byte[] b = q == null ? null : ressource(q.getNamespace(), "textures/" + q.getPath() + ".png"); if (b == null) continue;
            try { var i = javax.imageio.ImageIO.read(new ByteArrayInputStream(b)); if (i == null) continue; double r = 0, g = 0, bl = 0, n = 0; int h = Math.min(i.getHeight(), i.getWidth()); for (int y = 0; y < h; y++) for (int x = 0; x < i.getWidth(); x++) { int c = i.getRGB(x, y); if (c >>> 24 < 100) continue; r += Math.pow(c >> 16 & 255, 2); g += Math.pow(c >> 8 & 255, 2); bl += Math.pow(c & 255, 2); n++; } if (n > 0) return (int) Math.sqrt(r / n) << 16 | (int) Math.sqrt(g / n) << 8 | (int) Math.sqrt(bl / n); } catch (IOException | RuntimeException e) { /* la suivante */ } }
        return null;
    }
    private Teintes() {}
}
