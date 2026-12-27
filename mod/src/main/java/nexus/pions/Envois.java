package nexus.pions;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.core.RegistrySynchronization;
import net.minecraft.core.registries.*;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket;
import net.minecraft.network.protocol.game.*;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.server.network.*;
import net.neoforged.neoforge.network.registration.NetworkRegistry;
import net.neoforged.neoforge.registries.NeoForgeRegistries;

/** Ce qui part vers un jeu qui n'a pas les mods d'ici : les paquets propres aux mods sont tus (et comptés), les recettes et particules illisibles aussi. */
@SuppressWarnings("unchecked")
public final class Envois {
    public static final Map<Connection, Integer> tus = new ConcurrentHashMap<>(), dits = new ConcurrentHashMap<>();
    public static final Map<String, Integer> parCanal = new ConcurrentHashMap<>();
    static void vider() { tus.clear(); dits.clear(); parCanal.clear(); } public static void oublier(Connection c) { tus.remove(c); dits.remove(c); Etranger.SANS.remove(c); }
    public static Packet<?> filtrer(Packet<?> p, ServerCommonPacketListenerImpl l) {
        var c = l.getConnection(); if (!Etranger.SANS.contains(c)) return p;
        // un lot qui ne contiendrait que des paquets tus ne doit pas partir vide : le jeu couperait
        if (p instanceof ClientboundBundlePacket lot) { var r = new ArrayList<Packet<? super net.minecraft.network.protocol.game.ClientGamePacketListener>>(); for (var x : lot.subPackets()) { var y = filtrer(x, l); if (y != null) r.add((Packet<? super net.minecraft.network.protocol.game.ClientGamePacketListener>) y); } return r.isEmpty() ? null : new ClientboundBundlePacket(r); }
        if (p instanceof ClientboundCustomPayloadPacket x) {
            var id = x.payload().type().id(); boolean ok = Etranger.connu(id) || NetworkRegistry.hasChannel(c, l.protocol(), id);
            if (id.toString().equals("neoforge:sync_attachments")) ok = false;
            (ok ? dits : tus).merge(c, 1, Integer::sum); if (!ok) parCanal.merge(id.toString(), 1, Integer::sum); return ok ? p : null;
        }
        dits.merge(c, 1, Integer::sum);
        if (p instanceof ClientboundUpdateRecipesPacket r) return new ClientboundUpdateRecipesPacket(r.getRecipes().stream().filter(h -> { try { var k = BuiltInRegistries.RECIPE_SERIALIZER.getKey(h.value().getSerializer()); return k != null && Etranger.connu(k) && h.value().getIngredients().stream().noneMatch(i -> i.isCustom()); } catch (Throwable t) { return false; } }).toList());
        if (p instanceof net.minecraft.network.protocol.common.ClientboundUpdateTagsPacket t) { var m = new HashMap<>(t.getTags()); m.keySet().removeIf(k -> !Etranger.connu(k.location())); return m.size() == t.getTags().size() ? p : new net.minecraft.network.protocol.common.ClientboundUpdateTagsPacket(m); }
        if (p instanceof ClientboundLevelParticlesPacket q) { var k = BuiltInRegistries.PARTICLE_TYPE.getKey(q.getParticle().getType()); return Etranger.connu(k) || q.getParticle() instanceof net.minecraft.core.particles.SimpleParticleType ? p : null; }
        if (p instanceof ClientboundSetEntityDataPacket d) { var v = d.packedItems().stream().filter(x -> { int i = EntityDataSerializers.getSerializedId(x.serializer()); var k = NeoForgeRegistries.ENTITY_DATA_SERIALIZERS.getKey(x.serializer()); return i >= 0 && (k == null || Etranger.connu(k)); }).toList(); return v.isEmpty() ? null : v.size() == d.packedItems().size() ? p : new ClientboundSetEntityDataPacket(d.id(), new ArrayList<>(v)); }
        if (p instanceof net.minecraft.network.protocol.configuration.ClientboundRegistryDataPacket d && d.registry().equals(Registries.ENCHANTMENT)) return new net.minecraft.network.protocol.configuration.ClientboundRegistryDataPacket(d.registry(), d.entries().stream().map(e -> e.data().isEmpty() || !(e.data().get() instanceof net.minecraft.nbt.CompoundTag t) || !t.contains("effects") ? e : new RegistrySynchronization.PackedRegistryEntry(e.id(), Optional.of(lisible(t)))).toList());
        return p;
    }
    /** Les effets d'enchantement propres à un mod se calculent chez le serveur : le joueur garde le nom, le niveau et les effets connus. */
    static net.minecraft.nbt.CompoundTag lisible(net.minecraft.nbt.CompoundTag t0) { var t = t0.copy(); var f = t.getCompound("effects"); for (var k : new ArrayList<>(f.getAllKeys())) if (!Etranger.connu(net.minecraft.resources.ResourceLocation.parse(k)) || etranger(f.get(k))) f.remove(k); return t; }
    static boolean etranger(net.minecraft.nbt.Tag t) {
        if (t instanceof net.minecraft.nbt.CompoundTag c) { for (var k : c.getAllKeys()) { var v = c.get(k); if (v instanceof net.minecraft.nbt.StringTag x) { var i = net.minecraft.resources.ResourceLocation.tryParse(x.getAsString().replaceFirst("^#", "")); if (i != null && x.getAsString().contains(":") && !Etranger.connu(i)) return true; } else if (etranger(v)) return true; } }
        else if (t instanceof net.minecraft.nbt.ListTag l) for (var x : l) if (etranger(x)) return true;
        return false;
    }
}
