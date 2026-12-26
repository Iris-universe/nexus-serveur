package nexus.pions.client;

import io.netty.buffer.Unpooled;
import java.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.*;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.*;
import net.neoforged.neoforge.client.ChunkRenderTypeSet;
import net.neoforged.neoforge.client.extensions.common.IClientFluidTypeExtensions;
import net.neoforged.neoforge.fluids.FluidType;
import net.neoforged.neoforge.registries.NeoForgeRegistries;
import nexus.pions.*;

/** Ce que seul un jeu qui a le mod sait dire : la teinte d'un feuillage, l'image d'un fluide. Un hôte qui joue en solo le relève et le donne en nombres ; un serveur sans écran ne le sait pas, on devine. */
final class Teintes {
    private static final ResourceLocation EAU = ResourceLocation.withDefaultNamespace("block/water_still"), COULE = ResourceLocation.withDefaultNamespace("block/water_flow");
    record Fluide(ResourceLocation repos, ResourceLocation coule, int teinte) {}

    static void relever(FriendlyByteBuf b) {
        var mc = Minecraft.getInstance(); var f = new LinkedHashMap<ResourceLocation, Fluide>(); for (var t : NeoForgeRegistries.FLUID_TYPES) { var k = NeoForgeRegistries.FLUID_TYPES.getKey(t); if (Etranger.connu(k) || Greffon.pion(t)) continue; try { var x = IClientFluidTypeExtensions.of(t); if (x.getStillTexture() != null) f.put(k, new Fluide(x.getStillTexture(), x.getFlowingTexture() == null ? x.getStillTexture() : x.getFlowingTexture(), x.getTintColor())); } catch (Throwable e) { } }
        b.writeVarInt(f.size()); f.forEach((k, v) -> { b.writeResourceLocation(k); b.writeResourceLocation(v.repos); b.writeResourceLocation(v.coule); b.writeInt(v.teinte); });
        var l = new LinkedHashMap<ResourceLocation, int[]>(); for (var x : BuiltInRegistries.BLOCK) { var k = BuiltInRegistries.BLOCK.getKey(x); if (Etranger.connu(k) || Greffon.pion(x)) continue; releve(l, k, i -> mc.getBlockColors().getColor(x.defaultBlockState(), null, null, i)); } teintes(b, l);
        l.clear(); for (var x : BuiltInRegistries.ITEM) { var k = BuiltInRegistries.ITEM.getKey(x); if (Etranger.connu(k) || Greffon.pion(x)) continue; releve(l, k, i -> mc.itemColors.getColor(new ItemStack(x), i)); } teintes(b, l);
    }
    private static void releve(Map<ResourceLocation, int[]> l, ResourceLocation k, java.util.function.IntUnaryOperator f) { var c = new int[4]; boolean u = false; for (int i = 0; i < 4; i++) { try { c[i] = f.applyAsInt(i); } catch (Throwable e) { c[i] = -1; } u |= c[i] != -1; } if (u) l.put(k, c); }
    private static void teintes(FriendlyByteBuf b, Map<ResourceLocation, int[]> l) { b.writeVarInt(l.size()); l.forEach((k, c) -> { b.writeResourceLocation(k); for (int i : c) b.writeInt(i); }); }
    private static Map<ResourceLocation, int[]> lire(FriendlyByteBuf b) { var l = new HashMap<ResourceLocation, int[]>(); int n = b.readVarInt(); if (n < 0 || n > 60000) throw new IllegalArgumentException("trop de teintes"); for (int i = 0; i < n; i++) l.put(b.readResourceLocation(), new int[]{b.readInt(), b.readInt(), b.readInt(), b.readInt()}); return l; }

    @SuppressWarnings("unchecked") private static Map<FluidType, IClientFluidTypeExtensions> table() { try { var f = Class.forName("net.neoforged.neoforge.client.extensions.common.ClientExtensionsManager").getDeclaredField("FLUID_TYPE_EXTENSIONS"); f.setAccessible(true); return (Map<FluidType, IClientFluidTypeExtensions>) f.get(null); } catch (ReflectiveOperationException e) { throw new IllegalStateException(e); } }
    private static ResourceLocation deviner(Paquet p, ResourceLocation k, String fin) { for (var d : List.of("block/", "fluid/", "block/fluid/", "blocks/", "liquid/", "block/fluids/")) for (var s : List.of("_" + fin, "/" + fin)) { var r = k.withPath(d + k.getPath() + s); if (p.lire(r, "textures", ".png") != null) return r; } return null; }
    /** translucides : les blocs dont une image laisse passer la couleur de derrière. */
    static void poser(Lot l, Paquet p, Images.Cuisine c, Set<net.minecraft.world.level.block.Block> translucides) {
        Map<ResourceLocation, Fluide> fluides = new HashMap<>(); Map<ResourceLocation, int[]> blocs = Map.of(), objets = Map.of();
        if (l.rendu.length > 0) { var b = new FriendlyByteBuf(Unpooled.wrappedBuffer(l.rendu)); int n = b.readVarInt(); if (n < 0 || n > 10000) throw new IllegalArgumentException("trop de fluides"); for (int i = 0; i < n; i++) fluides.put(b.readResourceLocation(), new Fluide(b.readResourceLocation(), b.readResourceLocation(), b.readInt())); blocs = lire(b); objets = lire(b); }
        var t = table(); l.liste(NeoForgeRegistries.FLUID_TYPES).forEach((id, v) -> { var x = fluides.get(id); if (x == null) { var s = deviner(p, id, "still"); var w = deviner(p, id, "flow"); x = s == null ? new Fluide(EAU, COULE, 0xFF9090A0) : new Fluide(s, w == null ? s : w, -1); } var y = x; c.image(y.repos); c.image(y.coule);
            t.put((FluidType) v, new IClientFluidTypeExtensions() { @Override public ResourceLocation getStillTexture() { return y.repos; } @Override public ResourceLocation getFlowingTexture() { return y.coule; } @Override public int getTintColor() { return y.teinte; } }); });
        var mc = Minecraft.getInstance(); blocs.forEach((k, x) -> { if (l.get(BuiltInRegistries.BLOCK, k) instanceof Pions.BlocPion b) mc.getBlockColors().register((s, g, q, i) -> i >= 0 && i < 4 ? x[i] : -1, b); }); objets.forEach((k, x) -> { var i = l.get(BuiltInRegistries.ITEM, k); if (i != null && Greffon.pion(i)) mc.itemColors.register((s, n) -> n >= 0 && n < 4 ? x[n] : -1, i); });
        // lues par les fils qui bâtissent les terrains : refaites à côté, puis échangées
        var f = new HashMap<>(ItemBlockRenderTypes.TYPE_BY_FLUID); for (var x : l.fluides) f.put(x, RenderType.translucent()); ItemBlockRenderTypes.TYPE_BY_FLUID = f;
        var a = new HashMap<>(ItemBlockRenderTypes.TYPE_BY_BLOCK); var e = new it.unimi.dsi.fastutil.objects.Object2ObjectOpenHashMap<>(ItemBlockRenderTypes.BLOCK_RENDER_TYPES); e.defaultReturnValue(ChunkRenderTypeSet.of(RenderType.solid())); for (var b : l.blocs) { var r = translucides.contains(b) ? RenderType.translucent() : !b.defaultBlockState().canOcclude() ? RenderType.cutoutMipped() : null; if (r == null) continue; a.put(b, r); e.put(b, ChunkRenderTypeSet.of(r)); } ItemBlockRenderTypes.TYPE_BY_BLOCK = a; ItemBlockRenderTypes.BLOCK_RENDER_TYPES = e;
    }
    static void retirer(List<Lot> lots) {
        var t = table(); for (Lot l : lots) l.liste(NeoForgeRegistries.FLUID_TYPES).values().forEach(t::remove);
        var f = new HashMap<>(ItemBlockRenderTypes.TYPE_BY_FLUID); f.keySet().removeIf(Greffon::pion); ItemBlockRenderTypes.TYPE_BY_FLUID = f; var a = new HashMap<>(ItemBlockRenderTypes.TYPE_BY_BLOCK); a.keySet().removeIf(Greffon::pion); ItemBlockRenderTypes.TYPE_BY_BLOCK = a; var e = new it.unimi.dsi.fastutil.objects.Object2ObjectOpenHashMap<>(ItemBlockRenderTypes.BLOCK_RENDER_TYPES); e.defaultReturnValue(ChunkRenderTypeSet.of(RenderType.solid())); e.keySet().removeIf(Greffon::pion); ItemBlockRenderTypes.BLOCK_RENDER_TYPES = e;
    }
    private Teintes() {}
}
