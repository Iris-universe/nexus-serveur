package uni;

import com.mojang.serialization.*;
import io.netty.buffer.Unpooled;
import java.lang.reflect.Proxy;
import java.util.*;
import net.minecraft.core.*;
import net.minecraft.core.component.*;
import net.minecraft.core.particles.*;
import net.minecraft.core.registries.*;
import net.minecraft.nbt.*;
import net.minecraft.network.*;
import net.minecraft.network.codec.*;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.*;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.effect.*;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.ai.attributes.*;
import net.minecraft.world.entity.player.*;
import net.minecraft.world.inventory.*;
import net.minecraft.world.item.*;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.*;
import net.minecraft.world.level.block.state.properties.*;
import net.minecraft.world.level.material.*;
import net.minecraft.world.phys.*;
import net.minecraft.world.phys.shapes.*;
import net.neoforged.neoforge.common.crafting.*;
import net.neoforged.neoforge.fluids.FluidType;
import net.neoforged.neoforge.registries.NeoForgeRegistries;

/** Côté joueur : la fiche relue, bornée, puis un pion par nom inconnu. Rien ici ne vient du serveur sous forme de code. */
@SuppressWarnings("unchecked")
public class Pions {
    static final int NOMS_MAX = 60_000, ETATS_MAX = 2_000_000;
    /** Ce qu'on a ajouté, pour pouvoir l'enlever en partant. */
    public static final Map<MappedRegistry<?>, List<ResourceKey<?>>> poses = new LinkedHashMap<>();
    public static final List<EntityType<?>> creatures = new ArrayList<>(); public static final List<MenuType<?>> menus = new ArrayList<>(); public static final List<ParticleType<?>> particules = new ArrayList<>();
    public static final List<FluidePion> fluides = new ArrayList<>(); public static final List<ResourceLocation> piles = new ArrayList<>();
    public static final Map<String, Integer> compte = new LinkedHashMap<>();
    static FriendlyByteBuf b;

    interface Lire<T> { T lire(ResourceLocation k); }
    /** Un mod peut allonger une liste du jeu (l'Aether ajoute une famille de créatures) : une valeur inconnue retombe sur la première. */
    static <E extends Enum<E>> E choix(Class<E> c) { int i = b.readVarInt(); var v = c.getEnumConstants(); return i >= 0 && i < v.length ? v[i] : v[0]; }
    static int borne(int n, int max) { if (n < 0 || n > max) throw new IllegalArgumentException("fiche refusée : " + n + " > " + max); return n; }
    @SuppressWarnings({"unchecked", "rawtypes"})
    static <T> void liste(Registry<? super T> r0, Lire<T> f) {
        var r = (MappedRegistry<T>) (Registry) r0; int n = borne(b.readVarInt(), NOMS_MAX), mis = 0; r.unfreeze();
        for (int i = 0; i < n; i++) {
            var k = b.readResourceLocation(); if (Universel.base(r, k)) throw new IllegalArgumentException("nom réservé : " + k);
            T v = f.lire(k); if (r.containsKey(k)) { var o = ((uni.mixin.OrphelinsMixin) r).uni$orphelins(); if (o != null) o.remove(v); continue; } // déjà là (le vrai mod, ou l'autre univers) : le premier l'emporte, le double est oublié
            var c = ResourceKey.create(r.key(), k); r.register(c, v, RegistrationInfo.BUILT_IN); poses.computeIfAbsent(r, x -> new ArrayList<>()).add(c); mis++;
        }
        if (mis > 0) compte.put(r.key().location().getPath(), mis);
    }
    @SuppressWarnings("unchecked") static <T> T muet(Class<?> i) { return (T) Proxy.newProxyInstance(Pions.class.getClassLoader(), new Class<?>[]{ i }, (p, m, a) -> switch (m.getName()) { case "hashCode" -> System.identityHashCode(p); case "equals" -> p == a[0]; case "toString" -> "pion " + i.getSimpleName();
        case "codec", "mapCodec" -> MapCodec.unit(p); case "streamCodec" -> StreamCodec.unit(p); default -> null; }); }

    /** Un composant d'objet que ce jeu ne sait pas lire : il garde les octets et les rend tels quels. */
    record Scelle(byte[] octets) { public boolean equals(Object o) { return o instanceof Scelle s && Arrays.equals(octets, s.octets); } public int hashCode() { return Arrays.hashCode(octets); } }
    record ComposantPion(boolean passager) implements DataComponentType<Scelle> {
        public Codec<Scelle> codec() { return passager ? null : Codec.PASSTHROUGH.xmap(d -> new Scelle(new byte[0]), s -> new Dynamic<>(NbtOps.INSTANCE, new CompoundTag())); }
        public StreamCodec<? super RegistryFriendlyByteBuf, Scelle> streamCodec() { return StreamCodec.of((o, s) -> o.writeByteArray(s.octets), i -> new Scelle(i.readByteArray(1 << 20))); }
        public boolean equals(Object o) { return this == o; } public int hashCode() { return System.identityHashCode(this); }
    }

    public static void lire(byte[] octets) {
        b = new FriendlyByteBuf(Unpooled.wrappedBuffer(octets)); compte.clear(); creatures.clear(); menus.clear(); particules.clear(); fluides.clear(); piles.clear();
        for (var r : BuiltInRegistries.REGISTRY) ((MappedRegistry<?>) r).unfreeze();
        try { tout(); if (b.isReadable()) throw new IllegalArgumentException("fiche trop longue"); } catch (Throwable t) { for (var r : BuiltInRegistries.REGISTRY) { var o = ((uni.mixin.OrphelinsMixin) r).uni$orphelins(); if (o != null) o.clear(); } throw t; } finally { for (var r : BuiltInRegistries.REGISTRY) r.freeze(); }
    }
    static class Effet extends MobEffect { Effet(MobEffectCategory c, int k) { super(c, k); } }
    static void tout() {
        liste(BuiltInRegistries.SOUND_EVENT, k -> SoundEvent.createVariableRangeEvent(b.readResourceLocation()));
        liste(BuiltInRegistries.ATTRIBUTE, k -> new RangedAttribute(b.readUtf(200), b.readDouble(), -1e9, 1e9).setSyncable(b.readBoolean()));
        liste(BuiltInRegistries.MOB_EFFECT, k -> new Effet(choix(MobEffectCategory.class), b.readInt()));
        liste(BuiltInRegistries.PARTICLE_TYPE, k -> { boolean s = b.readBoolean(); var p = new SimpleParticleType(false); if (s) particules.add(p); return p; });
        liste(BuiltInRegistries.POTION, k -> new net.minecraft.world.item.alchemy.Potion()); liste(BuiltInRegistries.VILLAGER_TYPE, k -> new net.minecraft.world.entity.npc.VillagerType(k.getPath()));
        liste(BuiltInRegistries.VILLAGER_PROFESSION, k -> new net.minecraft.world.entity.npc.VillagerProfession(k.toString(), h -> false, h -> false, com.google.common.collect.ImmutableSet.of(), com.google.common.collect.ImmutableSet.of(), null));
        liste(BuiltInRegistries.CAT_VARIANT, k -> new net.minecraft.world.entity.animal.CatVariant(b.readResourceLocation())); liste(BuiltInRegistries.FROG_VARIANT, k -> new net.minecraft.world.entity.animal.FrogVariant(b.readResourceLocation()));
        liste(BuiltInRegistries.MAP_DECORATION_TYPE, k -> new net.minecraft.world.level.saveddata.maps.MapDecorationType(b.readResourceLocation(), true, b.readInt(), false, true));
        liste(BuiltInRegistries.CUSTOM_STAT, k -> k); liste(BuiltInRegistries.STAT_TYPE, k -> new net.minecraft.stats.StatType<>(BuiltInRegistries.CUSTOM_STAT, Component.literal(k.toString())));
        liste(BuiltInRegistries.COMMAND_ARGUMENT_TYPE, k -> Pions.muet(net.minecraft.commands.synchronization.ArgumentTypeInfo.class)); liste(BuiltInRegistries.RECIPE_SERIALIZER, k -> Pions.muet(net.minecraft.world.item.crafting.RecipeSerializer.class));
        liste(BuiltInRegistries.POSITION_SOURCE_TYPE, k -> Pions.muet(net.minecraft.world.level.gameevent.PositionSourceType.class)); liste(BuiltInRegistries.NUMBER_FORMAT_TYPE, k -> Pions.muet(net.minecraft.network.chat.numbers.NumberFormatType.class));
        liste(BuiltInRegistries.ARMOR_MATERIAL, k -> { var l = new ArrayList<ArmorMaterial.Layer>(); int n = borne(b.readVarInt(), 16); for (int i = 0; i < n; i++) l.add(new ArmorMaterial.Layer(b.readResourceLocation(), b.readUtf(100), b.readBoolean()));
            return new ArmorMaterial(Map.of(), 0, net.minecraft.sounds.SoundEvents.ARMOR_EQUIP_GENERIC, () -> Ingredient.EMPTY, l, 0, 0); });
        liste(NeoForgeRegistries.ENTITY_DATA_SERIALIZERS, k -> net.minecraft.network.syncher.EntityDataSerializer.forValueType(StreamCodec.unit(0)));
        liste(NeoForgeRegistries.HOLDER_SET_TYPES, k -> Pions.muet(net.neoforged.neoforge.registries.holdersets.HolderSetType.class));
        liste(NeoForgeRegistries.INGREDIENT_TYPES, k -> new IngredientType<ICustomIngredient>(MapCodec.unit((ICustomIngredient) null), StreamCodec.of((o, v) -> {}, i -> null)));
        liste(NeoForgeRegistries.FLUID_INGREDIENT_TYPES, k -> new net.neoforged.neoforge.fluids.crafting.FluidIngredientType<net.neoforged.neoforge.fluids.crafting.FluidIngredient>(MapCodec.unit((net.neoforged.neoforge.fluids.crafting.FluidIngredient) null), StreamCodec.of((o, v) -> {}, i -> null)));
        liste(net.neoforged.neoforge.attachment.AttachmentSync.SYNCED_ATTACHMENT_TYPES, k -> { // NeoForge exige que la liste des données attachées connaisse d'abord le nom
            var t = net.neoforged.neoforge.attachment.AttachmentType.builder(() -> 0).build(); if (NeoForgeRegistries.ATTACHMENT_TYPES.containsKey(k)) return t; var r = (MappedRegistry<net.neoforged.neoforge.attachment.AttachmentType<?>>) NeoForgeRegistries.ATTACHMENT_TYPES; var c = ResourceKey.create(r.key(), k); r.register(c, t, RegistrationInfo.BUILT_IN); poses.computeIfAbsent(r, x -> new ArrayList<>()).add(c); return t; });
        liste(BuiltInRegistries.DATA_COMPONENT_TYPE, k -> new ComposantPion(b.readBoolean()));
        liste(NeoForgeRegistries.FLUID_TYPES, k -> new FluidType(FluidType.Properties.create()));
        liste(BuiltInRegistries.FLUID, k -> { var f = new FluidePion(b.readBoolean(), b.readResourceLocation(), b.readResourceLocation(), b.readResourceLocation()); f.nom = k; fluides.add(f); return f; });
        blocs();
        var ops = RegistryOps.create(NbtOps.INSTANCE, new RegistryOps.RegistryInfoLookup() {
            @SuppressWarnings("unchecked") public <T> Optional<RegistryOps.RegistryInfo<T>> lookup(ResourceKey<? extends Registry<? extends T>> c) {
                var r = (MappedRegistry<T>) BuiltInRegistries.REGISTRY.get(c.location()); return r == null ? Optional.empty() : Optional.of(new RegistryOps.RegistryInfo<>(r.asLookup(), r.createRegistrationLookup(), Lifecycle.stable())); }
        });
        liste(BuiltInRegistries.ITEM, k -> {
            var bl = BuiltInRegistries.BLOCK.get(b.readResourceLocation()); int ar = b.readByte(); var mat = ar == 0 ? null : BuiltInRegistries.ARMOR_MATERIAL.getHolder(b.readResourceLocation()).orElse(null);
            var d = b.readUtf(400); var an = choix(UseAnim.class); int du = b.readVarInt(); var tag = b.readNbt(); var p = new Item.Properties();
            if (tag != null) for (var n : tag.getAllKeys()) { var t = BuiltInRegistries.DATA_COMPONENT_TYPE.get(ResourceLocation.parse(n)); if (t != null) composant(p, t, tag.get(n), ops); }
            if (mat != null && ar <= ArmorItem.Type.values().length) return new ArmurePion(mat, ArmorItem.Type.values()[ar - 1], p, d);
            return bl != Blocks.AIR ? new BlocObjet(bl, p, d) : new ObjetPion(p, d, an, du);
        });
        liste(BuiltInRegistries.BLOCK_ENTITY_TYPE, k -> new BlockEntityType<>((x, y) -> null, Set.of(), null));
        liste(BuiltInRegistries.MENU, k -> { MenuType<MenuPion>[] t = new MenuType[1]; t[0] = new MenuType<>((i, inv) -> new MenuPion(t[0], i, inv), net.minecraft.world.flag.FeatureFlags.VANILLA_SET); menus.add(t[0]); return t[0]; });
        liste(BuiltInRegistries.ENTITY_TYPE, k -> {
            int q = borne(b.readByte(), Fiche.SORTES.length - 1); float l = b.readFloat(), h = b.readFloat(), y = b.readFloat(); var cat = choix(MobCategory.class); int tr = b.readVarInt(), ui = b.readVarInt(); boolean ig = b.readBoolean();
            var t = EntityType.Builder.of((EntityType<Entity> e, Level w) -> Creatures.neuve(q, e, w), cat).sized(l, h).eyeHeight(y).clientTrackingRange(borne(tr, 1000)).updateInterval(borne(ui, Integer.MAX_VALUE)); if (ig) t.fireImmune(); var e = t.build(k.toString());
            int n = borne(b.readVarInt(), 500); var a = AttributeSupplier.builder(); for (int i = 0; i < n; i++) { var c = b.readResourceLocation(); double v = b.readDouble(); BuiltInRegistries.ATTRIBUTE.getHolder(c).ifPresent(x -> a.add(x, v)); }
            if (n > 0) attributs(e, a.build()); creatures.add(e); return e;
        });
        int n = borne(b.readVarInt(), NOMS_MAX); for (int i = 0; i < n; i++) piles.add(b.readResourceLocation());
        var o = b.readByteArray(8 << 20); if (o.length > 0) Universel.jeu.rendu(new FriendlyByteBuf(Unpooled.wrappedBuffer(o)));
    }
    @SuppressWarnings({"unchecked", "rawtypes"}) static void attributs(EntityType<?> e, AttributeSupplier a) { attributs().put((EntityType) e, a); }
    static Map<EntityType<?>, AttributeSupplier> attributs() { try { var f = net.neoforged.neoforge.common.CommonHooks.class.getDeclaredField("FORGE_ATTRIBUTES"); f.setAccessible(true); return (Map<EntityType<?>, AttributeSupplier>) f.get(null); } catch (ReflectiveOperationException e) { throw new RuntimeException(e); } }
    static <T> void composant(Item.Properties p, DataComponentType<T> t, Tag v, DynamicOps<Tag> ops) { if (t.codec() != null) try { t.codec().parse(ops, v).result().ifPresent(x -> p.component(t, x)); } catch (RuntimeException e) { Universel.LOG.warn("composant {} : {}", t, e.toString()); } }

    // ————— blocs —————
    record Etat(VoxelShape forme, VoxelShape choc, VoxelShape occ, int lumiere, int voile, float dur, int dr, ResourceLocation fluide, int fq) { boolean d(int m) { return (dr & m) != 0; } }
    static final ThreadLocal<List<Property<?>>> enCours = new ThreadLocal<>();
    static final List<Property<?>> vanille = new ArrayList<>();
    static {
        for (var c : List.of(BlockStateProperties.class)) for (var f : c.getFields()) try { if (f.get(null) instanceof Property<?> p) vanille.add(p); } catch (ReflectiveOperationException e) {}
    }
    static class Mots extends Property<String> {
        final List<String> l; Mots(String n, List<String> l) { super(n, String.class); this.l = l; }
        public Collection<String> getPossibleValues() { return l; } public String getName(String s) { return s; } public Optional<String> getValue(String s) { return l.contains(s) ? Optional.of(s) : Optional.empty(); }
        public boolean equals(Object o) { return o instanceof Mots m && super.equals(o) && l.equals(m.l); } public int generateHashCode() { return 31 * super.generateHashCode() + l.hashCode(); }
    }
    static <T extends Comparable<T>> List<String> mots(Property<T> p) { return p.getPossibleValues().stream().map(p::getName).toList(); }
    static Property<?> propriete() {
        var n = b.readUtf(100); int q = b.readByte(), c = borne(b.readVarInt(), 4096); var l = new ArrayList<String>(); for (int i = 0; i < c; i++) l.add(b.readUtf(100));
        for (var p : vanille) if (p.getName().equals(n) && (p instanceof BooleanProperty ? 0 : p instanceof IntegerProperty ? 1 : 2) == q && mots(p).equals(l)) return p;
        if (q == 0) return BooleanProperty.create(n);
        if (q == 1) { int a = Integer.parseInt(l.getFirst()), z = Integer.parseInt(l.getLast()); if (a >= 0 && z > a && z - a + 1 == c) { var p = IntegerProperty.create(n, a, z); if (mots(p).equals(l)) return p; } }
        return new Mots(n, List.copyOf(l));
    }
    static void blocs() {
        int nf = borne(b.readVarInt(), 200_000); var formes = new VoxelShape[nf];
        for (int i = 0; i < nf; i++) { int n = borne(b.readVarInt(), 64); VoxelShape v = Shapes.empty(); for (int j = 0; j < n; j++) { var x = new double[6]; for (int m = 0; m < 6; m++) { x[m] = b.readFloat(); if (!(Math.abs(x[m]) <= 16)) throw new IllegalArgumentException("forme démesurée"); }
            v = Shapes.joinUnoptimized(v, Shapes.box(Math.min(x[0], x[3]), Math.min(x[1], x[4]), Math.min(x[2], x[5]), Math.max(x[0], x[3]), Math.max(x[1], x[4]), Math.max(x[2], x[5])), BooleanOp.OR); } formes[i] = n == 1 && Block.isShapeFullBlock(v) ? Shapes.block() : v.optimize(); }
        int ne = borne(b.readVarInt(), ETATS_MAX); var etats = new Etat[ne];
        for (int i = 0; i < ne; i++) etats[i] = new Etat(formes[b.readVarInt()], formes[b.readVarInt()], formes[b.readVarInt()], borne(b.readByte(), 15), borne(b.readByte(), 15), b.readFloat(), b.readVarInt(), b.readResourceLocation(), b.readByte());
        int[] total = {0};
        liste(BuiltInRegistries.BLOCK, k -> {
            int np = borne(b.readVarInt(), 64); var ps = new ArrayList<Property<?>>(); long prod = 1; for (int i = 0; i < np; i++) { var p = propriete(); ps.add(p); prod *= p.getPossibleValues().size(); if (prod > 200_000) throw new IllegalArgumentException("trop d'états : " + k); }
            var ind = b.readVarIntArray(200_000); if (ind.length != prod) throw new IllegalArgumentException("états faux : " + k); borne(total[0] += ind.length, ETATS_MAX); var t = new Etat[ind.length]; for (int i = 0; i < t.length; i++) t[i] = etats[ind[i]];
            float vo = b.readFloat(), pi = b.readFloat(); var so = new SoundEvent[5]; for (int i = 0; i < 5; i++) { var s = b.readResourceLocation(); so[i] = BuiltInRegistries.SOUND_EVENT.getOptional(s).orElse(SoundEvent.createVariableRangeEvent(s)); }
            float fr = b.readFloat(), sp = b.readFloat(), ju = b.readFloat(), ex = b.readFloat(); int mc = b.readByte() & 63; var d = b.readUtf(400); boolean ut = b.readBoolean(); int def = borne(b.readVarInt(), t.length - 1);
            var idx = new IdentityHashMap<BlockState, Etat>(); BlocPion[] moi = new BlocPion[1]; var e0 = t[def];
            java.util.function.Function<BlockState, Etat> f = s -> { var x = idx.get(s); if (x == null) { var l = s.getBlock().getStateDefinition().getPossibleStates(); for (int i = 0; i < l.size(); i++) idx.put(l.get(i), t[i]); x = idx.get(s); } return x == null ? e0 : x; };
            var p = BlockBehaviour.Properties.of().strength(e0.dur, ex).sound(new SoundType(vo, pi, so[0], so[1], so[2], so[3], so[4])).friction(fr).speedFactor(sp).jumpFactor(ju).mapColor(MapColor.byId(mc)).lightLevel(s -> e0.lumiere).noLootTable()
                .isRedstoneConductor((s, g, x) -> f.apply(s).d(64)).isViewBlocking((s, g, x) -> f.apply(s).d(128)).isSuffocating((s, g, x) -> f.apply(s).d(256)).emissiveRendering((s, g, x) -> f.apply(s).d(512));
            if (e0.d(1)) p.air(); if (!e0.d(2)) p.noOcclusion(); if (e0.d(32)) p.replaceable(); if (e0.d(8192)) p.requiresCorrectToolForDrops(); if (e0.d(4096)) p.liquid();
            enCours.set(ps); try { moi[0] = new BlocPion(p, f, ut, d); } finally { enCours.remove(); }
            var l = moi[0].getStateDefinition().getPossibleStates(); moi[0].defaut(l.get(def)); for (int i = 0; i < l.size(); i++) l.get(i).destroySpeed = t[i].dur; return moi[0];
        });
        compte.put("états", total[0]);
    }
    public static class BlocPion extends Block {
        final java.util.function.Function<BlockState, Etat> f; final boolean utilisable; final String nom;
        BlocPion(Properties p, java.util.function.Function<BlockState, Etat> f, boolean u, String n) { super(p); this.f = f; utilisable = u; nom = n; }
        void defaut(BlockState s) { registerDefaultState(s); }
        Etat e(BlockState s) { return f == null ? null : f.apply(s); }
        protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> x) { enCours.get().forEach(x::add); }
        public String getDescriptionId() { return nom; }
        protected VoxelShape getShape(BlockState s, BlockGetter g, BlockPos p, CollisionContext c) { return e(s).forme; }
        protected VoxelShape getCollisionShape(BlockState s, BlockGetter g, BlockPos p, CollisionContext c) { return e(s).choc; }
        protected VoxelShape getOcclusionShape(BlockState s, BlockGetter g, BlockPos p) { return e(s).occ; }
        protected boolean propagatesSkylightDown(BlockState s, BlockGetter g, BlockPos p) { return e(s).d(8); }
        protected int getLightBlock(BlockState s, BlockGetter g, BlockPos p) { return e(s).voile; }
        public int getLightEmission(BlockState s, BlockGetter g, BlockPos p) { return e(s).lumiere; }
        protected boolean useShapeForLightOcclusion(BlockState s) { return f != null && e(s).d(16); }
        protected RenderShape getRenderShape(BlockState s) { return RenderShape.values()[Math.min(2, e(s).dr >> 10 & 3)]; }
        protected FluidState getFluidState(BlockState s) {
            var e = e(s); if (e == null || e.fq == 0) return Fluids.EMPTY.defaultFluidState(); var x = BuiltInRegistries.FLUID.get(e.fluide);
            return x instanceof FlowingFluid w ? (e.fq & 16) != 0 ? w.getSource((e.fq & 32) != 0) : w.getFlowing(Math.max(1, Math.min(8, e.fq & 15)), (e.fq & 32) != 0) : x.defaultFluidState();
        }
        protected InteractionResult useWithoutItem(BlockState s, Level l, BlockPos p, Player j, BlockHitResult h) { return utilisable ? InteractionResult.CONSUME : InteractionResult.PASS; }
        protected net.minecraft.world.level.block.RenderShape forme(BlockState s) { return getRenderShape(s); }
    }
    public static class ObjetPion extends Item {
        final String nom; final UseAnim an; final int du; ObjetPion(Properties p, String n, UseAnim a, int d) { super(p); nom = n; an = a; du = d; }
        public String getDescriptionId() { return nom; } public UseAnim getUseAnimation(ItemStack s) { return an; } public int getUseDuration(ItemStack s, LivingEntity e) { return du; }
    }
    static class BlocObjet extends BlockItem { final String nom; BlocObjet(Block b, Properties p, String n) { super(b, p); nom = n; } public String getDescriptionId() { return nom; } }
    static class ArmurePion extends ArmorItem { final String nom; ArmurePion(Holder<ArmorMaterial> m, Type t, Properties p, String n) { super(m, t, p); nom = n; } public String getDescriptionId() { return nom; } }

    // ————— fluides —————
    public static class FluidePion extends FlowingFluid {
        final boolean source; final ResourceLocation s, c, type; public ResourceLocation nom;
        static final ThreadLocal<Boolean> src = new ThreadLocal<>();
        FluidePion(boolean source, ResourceLocation s, ResourceLocation c, ResourceLocation type) { this.source = source; this.s = s; this.c = c; this.type = type; }
        protected void createFluidStateDefinition(StateDefinition.Builder<Fluid, FluidState> x) { super.createFluidStateDefinition(x); x.add(LEVEL); }
        public Fluid getFlowing() { return BuiltInRegistries.FLUID.get(c); } public Fluid getSource() { return BuiltInRegistries.FLUID.get(s); }
        public FluidType getFluidType() { return NeoForgeRegistries.FLUID_TYPES.getOptional(type).orElse(net.neoforged.neoforge.common.NeoForgeMod.EMPTY_TYPE.value()); }
        public Item getBucket() { return Items.AIR; } protected boolean canBeReplacedWith(FluidState a, BlockGetter g, BlockPos p, Fluid f, Direction d) { return false; }
        public int getTickDelay(LevelReader l) { return 5; } protected float getExplosionResistance() { return 100; } protected BlockState createLegacyBlock(FluidState f) { return Blocks.AIR.defaultBlockState(); }
        protected boolean canConvertToSource(Level l) { return false; } protected void beforeDestroyingBlock(LevelAccessor l, BlockPos p, BlockState s) {} protected int getSlopeFindDistance(LevelReader l) { return 4; } protected int getDropOff(LevelReader l) { return 1; }
        public boolean isSource(FluidState f) { return source; } public int getAmount(FluidState f) { return source ? 8 : f.getValue(LEVEL); }
    }
    /** Les cases arrivent juste après l'ouverture ; ce sont de vraies cases, le reste du menu vit chez le serveur. */
    public static class MenuPion extends AbstractContainerMenu {
        final Inventory inv; public boolean pret; MenuPion(MenuType<?> t, int i, Inventory inv) { super(t, i); this.inv = inv; }
        public void cases(short[] x, short[] y) {
            if (pret) return; pret = true; int n = x.length; var c = new net.minecraft.world.SimpleContainer(n);
            for (int i = 0; i < n; i++) addSlot(new Slot(c, i, x[i], y[i]));
        }
        public ItemStack quickMoveStack(Player p, int i) { return ItemStack.EMPTY; } public boolean stillValid(Player p) { return true; }
    }

    /** En partant : les pions s'en vont, le jeu redevient celui d'avant. */
    @SuppressWarnings({"unchecked", "rawtypes"})
    public static void retirer() {
        for (var e : poses.entrySet()) { MappedRegistry r = e.getKey(); r.unfreeze();
            for (var k0 : e.getValue()) { ResourceKey k = k0; Object v = r.get(k); if (v == null) continue; r.byKey.remove(k); r.byLocation.remove(k.location()); r.byValue.remove(v); r.registrationInfos.remove(k); if (v instanceof Item i && i instanceof BlockItem x) Item.BY_BLOCK.remove(x.getBlock(), i); if (v instanceof EntityType t) attributs().remove(t); }
        }
        poses.clear();
    }
}
