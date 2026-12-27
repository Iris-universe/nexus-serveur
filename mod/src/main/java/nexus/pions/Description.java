package nexus.pions;

import com.mojang.serialization.*;
import io.netty.buffer.Unpooled;
import java.util.*;
import java.util.function.BiConsumer;
import net.minecraft.core.*;
import net.minecraft.core.component.*;
import net.minecraft.core.registries.*;
import net.minecraft.nbt.*;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.resources.*;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.ai.attributes.*;
import net.minecraft.world.item.*;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.*;
import net.minecraft.world.level.block.state.properties.*;
import net.minecraft.world.level.material.*;
import net.minecraft.world.phys.shapes.*;

/** Côté serveur : tout ce que les mods ont enregistré et que le jeu du joueur doit pouvoir nommer, écrit en nombres et en mots. */
public final class Description {
    public static final Map<String, Object> compte = new LinkedHashMap<>();
    static FriendlyByteBuf b;
    static <T> List<Map.Entry<ResourceLocation, T>> ajouts(Registry<T> r) {
        var l = new ArrayList<Map.Entry<ResourceLocation, T>>();
        for (T v : r) { var k = r.getKey(v); if (k != null && !Etranger.base(r, k) && !Greffon.pion(v)) l.add(Map.entry(k, v)); }
        return l;
    }
    /** Ce serveur a-t-il de quoi décrire ? Des règles seules suffisent. */
    static boolean utile() { for (Registry<?> r : List.of(BuiltInRegistries.BLOCK, BuiltInRegistries.ITEM, BuiltInRegistries.ENTITY_TYPE, BuiltInRegistries.MOB_EFFECT, BuiltInRegistries.SOUND_EVENT, BuiltInRegistries.PARTICLE_TYPE, BuiltInRegistries.DATA_COMPONENT_TYPE, BuiltInRegistries.MENU, BuiltInRegistries.FLUID, BuiltInRegistries.ATTRIBUTE)) if (!ajouts(r).isEmpty()) return true; return !Regles.SERVEUR.vides(); }
    static <T> void liste(Registry<T> r, BiConsumer<ResourceLocation, T> f) {
        var l = ajouts(r); if (!l.isEmpty()) compte.put(r.key().location().getPath(), l.size());
        b.writeVarInt(l.size()); for (var e : l) { b.writeResourceLocation(e.getKey()); int i = b.writerIndex(); b.writeInt(0); f.accept(e.getKey(), e.getValue()); b.setInt(i, b.writerIndex() - i - 4); }
    }
    static <T> ResourceLocation nom(Registry<T> r, T v) { return r.getKey(v); }

    static final Class<?>[] SORTES = { net.minecraft.world.entity.item.ItemEntity.class, net.minecraft.world.entity.vehicle.Boat.class, net.minecraft.world.entity.projectile.ThrowableItemProjectile.class, net.minecraft.world.entity.projectile.AbstractArrow.class,
        net.minecraft.world.entity.projectile.Projectile.class, net.minecraft.world.entity.vehicle.AbstractMinecart.class, net.minecraft.world.entity.vehicle.VehicleEntity.class, TamableAnimal.class, net.minecraft.world.entity.animal.Animal.class, AgeableMob.class, Mob.class, LivingEntity.class, Entity.class };

    static byte[] ecrire(MinecraftServer s) {
        compte.clear(); b = new FriendlyByteBuf(Unpooled.buffer()); var ops = RegistryOps.create(NbtOps.INSTANCE, s.registryAccess());
        liste(BuiltInRegistries.SOUND_EVENT, (k, v) -> b.writeResourceLocation(v.getLocation()));
        liste(BuiltInRegistries.ATTRIBUTE, (k, v) -> { b.writeUtf(v.getDescriptionId()); b.writeDouble(v.getDefaultValue()); b.writeBoolean(v.isClientSyncable()); });
        liste(BuiltInRegistries.MOB_EFFECT, (k, v) -> { b.writeEnum(v.getCategory()); b.writeInt(v.getColor()); });
        liste(BuiltInRegistries.PARTICLE_TYPE, (k, v) -> b.writeBoolean(v instanceof net.minecraft.core.particles.SimpleParticleType));
        liste(BuiltInRegistries.POTION, (k, v) -> {}); liste(BuiltInRegistries.VILLAGER_TYPE, (k, v) -> {}); liste(BuiltInRegistries.VILLAGER_PROFESSION, (k, v) -> {});
        liste(BuiltInRegistries.CAT_VARIANT, (k, v) -> b.writeResourceLocation(v.texture())); liste(BuiltInRegistries.FROG_VARIANT, (k, v) -> b.writeResourceLocation(v.texture()));
        liste(BuiltInRegistries.MAP_DECORATION_TYPE, (k, v) -> { b.writeResourceLocation(v.assetId()); b.writeInt(v.mapColor()); });
        liste(BuiltInRegistries.CUSTOM_STAT, (k, v) -> {}); liste(BuiltInRegistries.STAT_TYPE, (k, v) -> {}); liste(BuiltInRegistries.COMMAND_ARGUMENT_TYPE, (k, v) -> {}); liste(BuiltInRegistries.RECIPE_SERIALIZER, (k, v) -> {});
        liste(BuiltInRegistries.POSITION_SOURCE_TYPE, (k, v) -> {}); liste(BuiltInRegistries.NUMBER_FORMAT_TYPE, (k, v) -> {});
        liste(BuiltInRegistries.ARMOR_MATERIAL, (k, v) -> { b.writeVarInt(v.layers().size()); for (var c : v.layers()) { var t = c.texture(false).getPath(); var m = java.util.regex.Pattern.compile("textures/models/armor/(.*)_layer_1(.*)\\.png").matcher(t);
            b.writeResourceLocation(ResourceLocation.fromNamespaceAndPath(c.texture(false).getNamespace(), m.matches() ? m.group(1) : "inconnu")); b.writeUtf(m.matches() ? m.group(2) : ""); b.writeBoolean(c.dyeable()); } });
        var nf = net.neoforged.neoforge.registries.NeoForgeRegistries.FLUID_TYPES;
        liste(net.neoforged.neoforge.registries.NeoForgeRegistries.ENTITY_DATA_SERIALIZERS, (k, v) -> {}); liste(net.neoforged.neoforge.registries.NeoForgeRegistries.HOLDER_SET_TYPES, (k, v) -> {});
        liste(net.neoforged.neoforge.registries.NeoForgeRegistries.INGREDIENT_TYPES, (k, v) -> {}); liste(net.neoforged.neoforge.registries.NeoForgeRegistries.FLUID_INGREDIENT_TYPES, (k, v) -> {});
        liste(net.neoforged.neoforge.attachment.AttachmentSync.SYNCED_ATTACHMENT_TYPES, (k, v) -> {});
        liste(BuiltInRegistries.DATA_COMPONENT_TYPE, (k, v) -> b.writeBoolean(v.isTransient()));
        liste(nf, (k, v) -> {});
        liste(BuiltInRegistries.FLUID, (k, v) -> { boolean f = v instanceof FlowingFluid; b.writeBoolean(f && v.isSource(v.defaultFluidState())); b.writeResourceLocation(f ? nom(BuiltInRegistries.FLUID, ((FlowingFluid) v).getSource()) : k); b.writeResourceLocation(f ? nom(BuiltInRegistries.FLUID, ((FlowingFluid) v).getFlowing()) : k); b.writeResourceLocation(nf.getKey(v.getFluidType())); });
        blocs();
        liste(BuiltInRegistries.ITEM, (k, v) -> {
            b.writeResourceLocation(v instanceof BlockItem i ? nom(BuiltInRegistries.BLOCK, i.getBlock()) : nom(BuiltInRegistries.BLOCK, Blocks.AIR));
            b.writeByte(v instanceof ArmorItem a ? 1 + a.getType().ordinal() : 0); if (v instanceof ArmorItem a) b.writeResourceLocation(nom(BuiltInRegistries.ARMOR_MATERIAL, a.getMaterial().value()));
            var pile = new ItemStack(v); String d; try { d = v.getDescriptionId(pile); } catch (Throwable t) { d = v.getDescriptionId(); } b.writeUtf(d);
            UseAnim an = UseAnim.NONE; int du = 0; try { an = v.getUseAnimation(pile); du = v.getUseDuration(pile, null); } catch (Throwable t) {} b.writeEnum(an); b.writeVarInt(du); b.writeByte(Gestes.objet(v));
            b.writeInt(v instanceof SpawnEggItem o ? o.getColor(0) : -1); b.writeInt(v instanceof SpawnEggItem o ? o.getColor(1) : -1);
            var tag = new CompoundTag();
            for (var c : v.components()) { var id = nom(BuiltInRegistries.DATA_COMPONENT_TYPE, c.type()); if (id == null || !id.getNamespace().equals("minecraft") || c.type().isTransient()) continue; try { c.encodeValue(ops).result().ifPresent(x -> tag.put(id.toString(), (Tag) x)); } catch (Throwable t) {} }
            b.writeNbt(tag);
        });
        liste(BuiltInRegistries.BLOCK_ENTITY_TYPE, (k, v) -> {});
        liste(BuiltInRegistries.MENU, (k, v) -> {});
        liste(BuiltInRegistries.ENTITY_TYPE, (k, v) -> {
            Entity e = null; try { e = v.create(s.overworld()); } catch (Throwable t) { Etranger.LOG.warn("créature {} : {}", k, t.toString()); }
            int q = SORTES.length - 1; if (e != null) for (q = 0; !SORTES[q].isInstance(e); q++);
            b.writeByte(q); b.writeFloat(v.getWidth()); b.writeFloat(v.getHeight()); b.writeFloat(v.getDimensions().eyeHeight()); b.writeEnum(v.getCategory()); b.writeVarInt(v.clientTrackingRange()); b.writeVarInt(v.updateInterval()); b.writeBoolean(v.fireImmune());
            var places = new ArrayList<net.minecraft.world.phys.Vec3>(); for (int i = 0; i < 16; i++) { var w = v.getDimensions().attachments().getNullable(EntityAttachment.PASSENGER, i, 0); if (w == null) break; places.add(w); } b.writeByte(places.size()); for (var w : places) { b.writeFloat((float) w.x); b.writeFloat((float) w.y); b.writeFloat((float) w.z); }
            var a = e instanceof LivingEntity && DefaultAttributes.hasSupplier(v) ? DefaultAttributes.getSupplier((EntityType<? extends LivingEntity>) v) : null; var la = new ArrayList<Holder.Reference<Attribute>>();
            if (a != null) BuiltInRegistries.ATTRIBUTE.holders().filter(a::hasAttribute).forEach(la::add);
            b.writeVarInt(la.size()); for (var h : la) { b.writeResourceLocation(h.key().location()); b.writeDouble(a.getBaseValue(h)); }
        });
        // les objets qui ont un inventaire créatif à remplir, dans l'ordre des mods
        var piles = new LinkedHashSet<ResourceLocation>(); ajouts(BuiltInRegistries.ITEM).forEach(e -> piles.add(e.getKey())); b.writeVarInt(piles.size()); piles.forEach(b::writeResourceLocation);
        // la teinte d'un feuillage, l'image d'un fluide : seul un hôte qui a l'image à l'écran sait les relever
        var x = new FriendlyByteBuf(Unpooled.buffer()); if (Etranger.jeu != null) Etranger.jeu.relever(x); var o = new byte[x.readableBytes()]; x.readBytes(o); b.writeByteArray(o); b.writeByteArray(Regles.SERVEUR.octets());
        var r = new byte[b.readableBytes()]; b.readBytes(r); return r;
    }

    record Etat(int forme, int choc, int occ, int lumiere, int voile, float dur, int drapeaux, ResourceLocation fluide, int fq) {}
    static final Map<List<Double>, Integer> formes = new LinkedHashMap<>(); static final Map<Etat, Integer> etats = new LinkedHashMap<>();
    static int forme(java.util.function.Supplier<VoxelShape> f, VoxelShape sinon) {
        VoxelShape v; try { v = f.get(); } catch (Throwable t) { v = sinon; } if (v == null) v = sinon;
        var l = new ArrayList<Double>(); for (var x : v.toAabbs()) { if (l.size() >= 6 * 64) break; l.addAll(List.of(x.minX, x.minY, x.minZ, x.maxX, x.maxY, x.maxZ)); }
        return formes.computeIfAbsent(l, k -> formes.size());
    }
    static boolean essai(java.util.function.BooleanSupplier s, boolean sinon) { try { return s.getAsBoolean(); } catch (Throwable t) { return sinon; } }
    /** Une classe de mod, plus bas que le jeu, change ça : ce jeu-là ne sait pas le deviner, il attend la réponse du serveur. */
    static boolean redefinit(Class<?> c, Class<?> fin, String... noms) {
        for (; c != null && c != fin && c != BlockBehaviour.class; c = c.getSuperclass()) try { for (var m : c.getDeclaredMethods()) for (var n : noms) if (m.getName().equals(n)) return true; } catch (Throwable t) { return true; }
        return false;
    }
    static void blocs() {
        formes.clear(); etats.clear(); var g = EmptyBlockGetter.INSTANCE; var z = BlockPos.ZERO; int total = 0;
        var blocs = ajouts(BuiltInRegistries.BLOCK); var ind = new ArrayList<int[]>();
        for (var e : blocs) {
            var bl = e.getValue(); var ps = bl.getStateDefinition().getPossibleStates(); var t = new int[ps.size()]; total += t.length;
            for (int i = 0; i < t.length; i++) {
                var st = ps.get(i); var f = st.getFluidState(); var dec = (decalage(bl) & 4) != 0 ? st.getOffset(g, z) : null; int fo = forme(() -> dec == null ? st.getShape(g, z) : st.getShape(g, z).move(-dec.x, -dec.y, -dec.z), Shapes.block());
                int dr = (st.isAir() ? 1 : 0) | (st.canOcclude() ? 2 : 0) | (essai(() -> st.isSolidRender(g, z), true) ? 4 : 0) | (essai(() -> st.propagatesSkylightDown(g, z), false) ? 8 : 0) | (st.useShapeForLightOcclusion ? 16 : 0) | (st.canBeReplaced() ? 32 : 0)
                    | (essai(() -> st.isRedstoneConductor(g, z), false) ? 64 : 0) | (essai(() -> st.isViewBlocking(g, z), false) ? 128 : 0) | (essai(() -> st.isSuffocating(g, z), false) ? 256 : 0) | (essai(() -> st.emissiveRendering(g, z), false) ? 512 : 0) | (st.getRenderShape().ordinal() << 10) | (st.liquid() ? 4096 : 0) | (st.requiresCorrectToolForDrops ? 8192 : 0);
                int li; try { li = st.getLightEmission(); } catch (Throwable x) { li = 0; } int vo; try { vo = st.getLightBlock(g, z); } catch (Throwable x) { vo = 0; }
                var et = new Etat(fo, forme(() -> st.getCollisionShape(g, z), Shapes.block()), forme(() -> st.getOcclusionShape(g, z), Shapes.block()), li, vo, st.destroySpeed, dr, nom(BuiltInRegistries.FLUID, f.getType()), f.isEmpty() ? 0 : f.getAmount() | (f.isSource() ? 16 : 0) | (f.hasProperty(BlockStateProperties.FALLING) && f.getValue(BlockStateProperties.FALLING) ? 32 : 0));
                t[i] = etats.computeIfAbsent(et, k -> etats.size());
            }
            ind.add(t);
        }
        b.writeVarInt(formes.size()); for (var f : formes.keySet()) { b.writeVarInt(f.size() / 6); for (double d : f) b.writeFloat((float) d); }
        b.writeVarInt(etats.size()); for (var e : etats.keySet()) { b.writeVarInt(e.forme); b.writeVarInt(e.choc); b.writeVarInt(e.occ); b.writeByte(e.lumiere); b.writeByte(e.voile); b.writeFloat(e.dur); b.writeVarInt(e.drapeaux); b.writeResourceLocation(e.fluide); b.writeByte(e.fq); }
        compte.put("états", total); compte.put("états différents", etats.size()); compte.put("formes", formes.size());
        b.writeVarInt(blocs.size()); compte.put("blocs", blocs.size());
        for (int i = 0; i < blocs.size(); i++) {
            var bl = blocs.get(i).getValue(); b.writeResourceLocation(blocs.get(i).getKey()); int long0 = b.writerIndex(); b.writeInt(0);
            var pr = bl.getStateDefinition().getProperties(); b.writeVarInt(pr.size()); for (var p : pr) propriete(p);
            b.writeVarIntArray(ind.get(i));
            var so = bl.defaultBlockState().getSoundType(); b.writeFloat(so.getVolume()); b.writeFloat(so.getPitch()); for (var x : List.of(so.getBreakSound(), so.getStepSound(), so.getPlaceSound(), so.getHitSound(), so.getFallSound())) b.writeResourceLocation(x.getLocation());
            b.writeFloat(bl.getFriction()); b.writeFloat(bl.getSpeedFactor()); b.writeFloat(bl.getJumpFactor()); b.writeFloat(bl.explosionResistance); b.writeByte(bl.defaultMapColor().id); b.writeUtf(bl.getDescriptionId());
            b.writeByte(Gestes.bloc(bl) | (essai(() -> bl.defaultBlockState().skipRendering(bl.defaultBlockState(), Direction.UP), false) ? 4 : 0) | decalage(bl) << 3); b.writeVarInt(bl.getStateDefinition().getPossibleStates().indexOf(bl.defaultBlockState())); b.setInt(long0, b.writerIndex() - long0 - 4);
        }
    }
    /** Une plante posée un peu de travers : 1 à plat, 2 aussi en hauteur ; + 4 : sa forme suit. */
    static int decalage(Block bl) {
        var s = bl.defaultBlockState(); if (!s.hasOffsetFunction()) return 0; var g = EmptyBlockGetter.INSTANCE; int q = 0; boolean suit = true;
        try { for (int i = 1; i < 6; i++) { var p = new BlockPos(i * 7, 0, i * 13); var o = s.getOffset(g, p); if (o.y != 0) q = 2; else if (o.x != 0 || o.z != 0) q = Math.max(q, 1); var z = s.getOffset(g, BlockPos.ZERO); var a = s.getShape(g, BlockPos.ZERO); var b = s.getShape(g, p); if (a.isEmpty() || b.isEmpty()) return q; var u = a.bounds(); var v = b.bounds(); suit &= Math.abs(v.minX - u.minX - o.x + z.x) < 1e-4 && Math.abs(v.minZ - u.minZ - o.z + z.z) < 1e-4; } } catch (Throwable t) { return q; }
        return q == 0 ? 0 : q | (suit ? 4 : 0);
    }
    static <T extends Comparable<T>> void propriete(Property<T> p) { b.writeUtf(p.getName()); b.writeByte(p instanceof BooleanProperty ? 0 : p instanceof IntegerProperty ? 1 : 2); var v = p.getPossibleValues(); b.writeVarInt(v.size()); for (T x : v) b.writeUtf(p.getName(x)); }
}
