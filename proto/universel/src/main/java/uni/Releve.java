package uni;

import io.netty.buffer.Unpooled;
import java.nio.file.*;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.*;
import net.minecraft.network.*;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.chunk.*;
import net.neoforged.neoforge.network.connection.ConnectionType;

/** Essai des deux univers à la fois : un vrai serveur écrit ses octets et ce qu'ils veulent dire ; un seul jeu relit ceux de deux serveurs, en alternance. */
public class Releve {
    static int ecrire(MinecraftServer s, Path f) throws java.io.IOException {
        var b = new RegistryFriendlyByteBuf(Unpooled.buffer(), s.registryAccess(), ConnectionType.NEOFORGE); b.writeByteArray(Entree.fiche); var n = new FriendlyByteBuf(Unpooled.buffer()); Numeros.ecrire(n); var t = new byte[n.readableBytes()]; n.readBytes(t); b.writeByteArray(t);
        var l = s.overworld(); var sec = new ArrayList<LevelChunkSection>(); for (int x = -2; x <= 1; x++) for (int z = 0; z <= 1; z++) for (var c : l.getChunk(x, z).getSections()) if (!c.hasOnlyAir()) sec.add(c);
        b.writeVarInt(sec.size()); for (var c : sec) { var o = new FriendlyByteBuf(Unpooled.buffer()); c.write(o); var r = new byte[o.readableBytes()]; o.readBytes(r); b.writeByteArray(r); for (int i = 0; i < 4096; i++) b.writeUtf(c.getBlockState(i & 15, i >> 8, i >> 4 & 15).toString()); }
        var ob = new ArrayList<ItemStack>(); for (var i : BuiltInRegistries.ITEM) if (!Universel.connu(BuiltInRegistries.ITEM.getKey(i))) { var p = new ItemStack(i, 1); ob.add(p); var q = new ItemStack(net.minecraft.world.item.Items.STONE); for (var c : p.getComponents()) if (!Universel.connu(BuiltInRegistries.DATA_COMPONENT_TYPE.getKey(c.type()))) porter(q, c); if (!q.isComponentsPatchEmpty()) ob.add(q); }
        // des objets qui portent quelque chose : ceux qu'un vrai joueur aurait dans son sac
        for (var e : l.getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class, new net.minecraft.world.phys.AABB(BlockPos.ZERO).inflate(200))) ob.add(e.getItem());
        var bons = new ArrayList<byte[]>(); var noms = new ArrayList<String>(); for (var p : ob) { var o = new RegistryFriendlyByteBuf(Unpooled.buffer(), s.registryAccess(), ConnectionType.NEOFORGE); try { ItemStack.STREAM_CODEC.encode(o, p); var r = new byte[o.readableBytes()]; o.readBytes(r); bons.add(r); noms.add(p.getCount() + " " + BuiltInRegistries.ITEM.getKey(p.getItem()) + " " + p.getComponentsPatch().size()); } catch (Throwable x) { Universel.LOG.warn("objet {} : {}", p, x.toString()); } }
        b.writeVarInt(bons.size()); for (int i = 0; i < bons.size(); i++) { b.writeByteArray(bons.get(i)); b.writeUtf(noms.get(i)); }
        var r = new byte[b.readableBytes()]; b.readBytes(r); Files.write(f, r); return sec.size() * 1000 + bons.size();
    }
    static <T> void porter(ItemStack q, net.minecraft.core.component.TypedDataComponent<T> c) { q.set(c.type(), c.value()); }
    record Univers(String nom, Numeros n, List<byte[]> sections, List<String[]> blocs, List<byte[]> objets, List<String> piles) {}
    static Univers lire(Path f) throws java.io.IOException {
        var b = new FriendlyByteBuf(Unpooled.wrappedBuffer(Files.readAllBytes(f))); var fi = b.readByteArray(); Pions.lire(gonfler(fi)); var n = new Numeros(new FriendlyByteBuf(Unpooled.wrappedBuffer(b.readByteArray()))); var u = new Univers(f.getFileName().toString(), n, new ArrayList<>(), new ArrayList<>(), new ArrayList<>(), new ArrayList<>());
        for (int i = b.readVarInt(); i > 0; i--) { u.sections.add(b.readByteArray()); var s = new String[4096]; for (int j = 0; j < 4096; j++) s[j] = b.readUtf(); u.blocs.add(s); } for (int i = b.readVarInt(); i > 0; i--) { u.objets.add(b.readByteArray()); u.piles.add(b.readUtf()); } return u;
    }
    static byte[] gonfler(byte[] b) throws java.io.IOException { try (var i = new java.util.zip.InflaterInputStream(new java.io.ByteArrayInputStream(b))) { return i.readAllBytes(); } }
    public static void relire(Path dossier) {
        try { var l = new ArrayList<Univers>(); try (var d = Files.newDirectoryStream(dossier, "*.uni")) { for (var f : d) l.add(lire(f)); } if (l.size() < 2) return; int max = l.stream().mapToInt(u -> u.sections.size()).max().getAsInt();
            var acces = net.minecraft.core.RegistryAccess.fromRegistryOfRegistries(BuiltInRegistries.REGISTRY); var biomes = new net.minecraft.core.MappedRegistry<net.minecraft.world.level.biome.Biome>(Registries.BIOME, com.mojang.serialization.Lifecycle.stable());
            for (boolean avec : new boolean[]{ true, false }) { int justes = 0, faux = 0, objJ = 0, objF = 0; long t = System.nanoTime();
                for (int i = 0; i < max; i++) for (var u : l) { if (i >= u.sections.size()) continue; int k = i; // une section de l'un, une section de l'autre : jamais deux de suite du même
                    java.util.function.Supplier<PalettedContainer<net.minecraft.world.level.block.state.BlockState>> f = () -> { var b = new FriendlyByteBuf(Unpooled.wrappedBuffer(u.sections.get(k))); b.readShort(); var p = new PalettedContainer<>(net.minecraft.world.level.block.Block.BLOCK_STATE_REGISTRY, net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(), PalettedContainer.Strategy.SECTION_STATES); p.read(b); var o = new FriendlyByteBuf(Unpooled.buffer()); p.write(o); return p; };
                    try { var p = avec ? u.n.avec(f) : f.get(); for (int j = 0; j < 4096; j++) if (String.valueOf(p.get(j & 15, j >> 8, j >> 4 & 15)).equals(u.blocs.get(k)[j])) justes++; else faux++; } catch (Throwable x) { faux += 4096; } }
                for (var u : l) for (int i = 0; i < u.objets.size(); i++) { int k = i; java.util.function.Supplier<Boolean> f = () -> { var p = ItemStack.STREAM_CODEC.decode(new RegistryFriendlyByteBuf(Unpooled.wrappedBuffer(u.objets.get(k)), acces, ConnectionType.NEOFORGE)); var o = new RegistryFriendlyByteBuf(Unpooled.buffer(), acces, ConnectionType.NEOFORGE); ItemStack.STREAM_CODEC.encode(o, p); var r = new byte[o.readableBytes()]; o.readBytes(r);
                        return (p.getCount() + " " + BuiltInRegistries.ITEM.getKey(p.getItem()) + " " + p.getComponentsPatch().size()).equals(u.piles.get(k)) && Arrays.equals(r, u.objets.get(k)); }; boolean ok; try { ok = avec ? u.n.avec(f) : f.get(); } catch (Throwable x) { ok = false; if (avec && objF < 3) Universel.LOG.warn("objet {} : {}", u.piles.get(k), x.toString()); } if (ok) objJ++; else objF++; }
                Universel.LOG.info("EPREUVE deux univers ({}), {} : blocs justes {} faux {} ; objets rendus à l'octet près {} faux {} ({} ms)", l.stream().map(Univers::nom).toList(), avec ? "numéros par connexion" : "une seule liste", justes, faux, objJ, objF, (System.nanoTime() - t) / 1_000_000); }
            var st = net.minecraft.world.level.block.Blocks.OAK_STAIRS.defaultBlockState(); int x = 0; for (int tour = 0; tour < 3; tour++) { Numeros.utile = tour != 1; long t = System.nanoTime(); for (int i = 0; i < 50_000_000; i++) x += net.minecraft.world.level.block.Block.BLOCK_STATE_REGISTRY.getId(st); Universel.LOG.info("EPREUVE coût d'un numéro, {} : {} ns ({})", Numeros.utile ? "avec" : "sans", (System.nanoTime() - t) / 50_000_000.0, x); } Numeros.utile = false;
        } catch (Throwable t) { Universel.LOG.error("deux univers", t); } finally { Pions.retirer(); }
    }
}
