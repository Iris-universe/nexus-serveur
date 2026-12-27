package uni.client;

import java.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.*;
import net.neoforged.neoforge.client.extensions.common.IClientFluidTypeExtensions;
import net.neoforged.neoforge.fluids.FluidType;
import net.neoforged.neoforge.registries.NeoForgeRegistries;
import uni.*;

/** Ce que seul un jeu qui a le mod sait dire : la teinte d'un feuillage, l'image d'un fluide. L'hôte le relève une fois, le joueur le reçoit en nombres. */
public class Fluides {
    static final ResourceLocation EAU = ResourceLocation.withDefaultNamespace("block/water_still"), COULE = ResourceLocation.withDefaultNamespace("block/water_flow");
    record Fluide(ResourceLocation repos, ResourceLocation coule, int teinte) {}
    static final Map<ResourceLocation, Fluide> fluides = new HashMap<>(); static final Map<ResourceLocation, int[]> blocs = new HashMap<>(), objets = new HashMap<>();

    static void relever(FriendlyByteBuf b) {
        var mc = Minecraft.getInstance(); var f = new LinkedHashMap<ResourceLocation, Fluide>(); for (var t : NeoForgeRegistries.FLUID_TYPES) { var k = NeoForgeRegistries.FLUID_TYPES.getKey(t); if (Universel.connu(k) && !k.getPath().equals("milk")) continue; try { var x = IClientFluidTypeExtensions.of(t); if (x.getStillTexture() != null) f.put(k, new Fluide(x.getStillTexture(), x.getFlowingTexture() == null ? x.getStillTexture() : x.getFlowingTexture(), x.getTintColor())); } catch (Throwable e) {} }
        b.writeVarInt(f.size()); f.forEach((k, v) -> { b.writeResourceLocation(k); b.writeResourceLocation(v.repos); b.writeResourceLocation(v.coule); b.writeInt(v.teinte); });
        var l = new LinkedHashMap<ResourceLocation, int[]>(); for (var x : BuiltInRegistries.BLOCK) { var k = BuiltInRegistries.BLOCK.getKey(x); if (Universel.connu(k)) continue; var c = new int[4]; boolean u = false; for (int i = 0; i < 4; i++) try { c[i] = mc.getBlockColors().getColor(x.defaultBlockState(), null, null, i); u |= c[i] != -1; } catch (Throwable e) { c[i] = -1; } if (u) l.put(k, c); } teintes(b, l);
        l.clear(); for (var x : BuiltInRegistries.ITEM) { var k = BuiltInRegistries.ITEM.getKey(x); if (Universel.connu(k)) continue; var c = new int[4]; boolean u = false; for (int i = 0; i < 4; i++) try { c[i] = mc.itemColors.getColor(new ItemStack(x), i); u |= c[i] != -1; } catch (Throwable e) { c[i] = -1; } if (u) l.put(k, c); } teintes(b, l);
    }
    static void teintes(FriendlyByteBuf b, Map<ResourceLocation, int[]> l) { b.writeVarInt(l.size()); l.forEach((k, c) -> { b.writeResourceLocation(k); for (int i : c) b.writeInt(i); }); }
    static void lireTeintes(FriendlyByteBuf b, Map<ResourceLocation, int[]> l) { l.clear(); int n = b.readVarInt(); if (n < 0 || n > 60000) throw new IllegalArgumentException("trop de teintes"); for (int i = 0; i < n; i++) l.put(b.readResourceLocation(), new int[]{ b.readInt(), b.readInt(), b.readInt(), b.readInt() }); }
    static void lire(FriendlyByteBuf b) { fluides.clear(); int n = b.readVarInt(); if (n < 0 || n > 10000) throw new IllegalArgumentException("trop de fluides"); for (int i = 0; i < n; i++) fluides.put(b.readResourceLocation(), new Fluide(b.readResourceLocation(), b.readResourceLocation(), b.readInt())); lireTeintes(b, blocs); lireTeintes(b, objets); }

    @SuppressWarnings("unchecked") static Map<FluidType, IClientFluidTypeExtensions> table() { try { var f = Class.forName("net.neoforged.neoforge.client.extensions.common.ClientExtensionsManager").getDeclaredField("FLUID_TYPE_EXTENSIONS"); f.setAccessible(true); return (Map<FluidType, IClientFluidTypeExtensions>) f.get(null); } catch (ReflectiveOperationException e) { throw new RuntimeException(e); } }
    static ResourceLocation deviner(ResourceLocation k, String fin) { for (var d : List.of("block/", "fluid/", "block/fluid/", "blocks/", "liquid/", "block/fluids/")) for (var s : List.of("_" + fin, "/" + fin)) { var r = k.withPath(d + k.getPath() + s); if (Client.pack != null && Client.pack.f.containsKey("assets/" + r.getNamespace() + "/textures/" + r.getPath() + ".png")) return r; } return null; }
    static void brancher() {
        var t = table(); var r = Pions.poses.get(NeoForgeRegistries.FLUID_TYPES);
        if (r != null) for (var k : r) { var id = k.location(); var x = fluides.get(id); if (x == null) { var s = deviner(id, "still"); var c = deviner(id, "flow"); x = s == null ? new Fluide(EAU, COULE, 0xFF9090A0) : new Fluide(s, c == null ? s : c, -1); } var y = x;
            t.put(NeoForgeRegistries.FLUID_TYPES.get(id), new IClientFluidTypeExtensions() { public ResourceLocation getStillTexture() { return y.repos; } public ResourceLocation getFlowingTexture() { return y.coule; } public int getTintColor() { return y.teinte; } }); }
        var mc = Minecraft.getInstance(); blocs.forEach((k, c) -> { if (BuiltInRegistries.BLOCK.get(k) instanceof Pions.BlocPion b) mc.getBlockColors().register((s, g, p, i) -> i >= 0 && i < 4 ? c[i] : -1, b); });
        objets.forEach((k, c) -> { var i = BuiltInRegistries.ITEM.get(k); if (i != Items.AIR) mc.itemColors.register((s, n) -> n >= 0 && n < 4 ? c[n] : -1, i); });
        for (var f : Pions.fluides) net.minecraft.client.renderer.ItemBlockRenderTypes.TYPE_BY_FLUID.put(f, net.minecraft.client.renderer.RenderType.translucent());
        // un modèle dit souvent lui-même comment il se peint ; sinon, tout bloc qui ne bouche pas la vue peut avoir des trous
        var bl = Pions.poses.get(BuiltInRegistries.BLOCK); if (bl != null) for (var k : bl) { var b = BuiltInRegistries.BLOCK.get(k.location()); if (!b.defaultBlockState().canOcclude()) { net.minecraft.client.renderer.ItemBlockRenderTypes.TYPE_BY_BLOCK.put(b, net.minecraft.client.renderer.RenderType.cutoutMipped()); net.minecraft.client.renderer.ItemBlockRenderTypes.BLOCK_RENDER_TYPES.put(b, net.neoforged.neoforge.client.ChunkRenderTypeSet.of(net.minecraft.client.renderer.RenderType.cutoutMipped())); } }
    }
}
