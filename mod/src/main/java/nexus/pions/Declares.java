package nexus.pions;

import com.google.gson.*;
import java.nio.file.*;
import java.util.*;
import java.util.function.*;
import net.minecraft.core.*;
import net.minecraft.core.registries.*;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.TagKey;
import net.minecraft.util.RandomSource;
import net.minecraft.world.*;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.ai.attributes.*;
import net.minecraft.world.entity.ai.goal.*;
import net.minecraft.world.entity.ai.goal.target.*;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.food.FoodProperties;
import net.minecraft.world.item.*;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.*;
import net.minecraft.world.level.block.state.properties.*;
import net.minecraft.world.phys.*;
import net.minecraft.world.phys.shapes.*;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.event.entity.*;
import net.neoforged.neoforge.registries.RegisterEvent;

/**
 * Des blocs, des plantes, des objets et des créatures écrits dans le dossier d'un univers, sans une ligne de Java : univers/declares/ESPACE/{blocs,objets,creatures}/NOM.json, et leurs images dans univers/assets/ESPACE.
 * Recettes, butins, relief, apparitions : un datapack ordinaire, dans univers/data. Un univers qui veut plus écrit un mod de serveur ; ses joueurs n'en ont pas besoin non plus. Voir « Déclarer sans Java » dans docs/ARCHITECTURE.md.
 */
public final class Declares {
    public static Path dossier() { return Path.of(System.getProperty("nexus.univers", "univers")); }
    private static final Map<ResourceLocation, JsonObject> BLOCS = new TreeMap<>(), OBJETS = new TreeMap<>(), BETES = new TreeMap<>(); private static final Map<ResourceLocation, EntityType<Bete>> TYPES = new HashMap<>();
    static final Map<String, SoundType> SONS = Map.ofEntries(Map.entry("pierre", SoundType.STONE), Map.entry("bois", SoundType.WOOD), Map.entry("terre", SoundType.GRAVEL), Map.entry("herbe", SoundType.GRASS), Map.entry("sable", SoundType.SAND), Map.entry("verre", SoundType.GLASS), Map.entry("laine", SoundType.WOOL), Map.entry("metal", SoundType.METAL), Map.entry("culture", SoundType.CROP), Map.entry("cristal", SoundType.AMETHYST), Map.entry("neige", SoundType.SNOW));

    static void brancher(IEventBus bus) {
        lire("blocs", BLOCS); lire("objets", OBJETS); lire("creatures", BETES); if (BLOCS.isEmpty() && OBJETS.isEmpty() && BETES.isEmpty()) return;
        bus.addListener((RegisterEvent e) -> {
            if (e.getRegistryKey() == Registries.BLOCK) BLOCS.forEach((k, o) -> e.register(Registries.BLOCK, k, () -> bien(k, () -> { if (!o.has("couleur") && moyenne(k) instanceof String s) o.addProperty("couleur", s); return bloc(o); })));
            if (e.getRegistryKey() == Registries.ITEM) { BLOCS.forEach((k, o) -> { if (!OBJETS.containsKey(k) && oui(o, "objet", true)) e.register(Registries.ITEM, k, () -> new BlockItem(BuiltInRegistries.BLOCK.get(k), new Item.Properties())); }); OBJETS.forEach((k, o) -> e.register(Registries.ITEM, k, () -> bien(k, () -> objet(o)))); }
            if (e.getRegistryKey() == Registries.ENTITY_TYPE) BETES.forEach((k, o) -> e.register(Registries.ENTITY_TYPE, k, () -> bien(k, () -> { var t = type(k, o); TYPES.put(k, t); return t; })));
        });
        bus.addListener((EntityAttributeCreationEvent e) -> TYPES.forEach((k, t) -> { JsonObject o = BETES.get(k); e.put(t, Mob.createMobAttributes().add(Attributes.MAX_HEALTH, n(o, "vie", 10)).add(Attributes.MOVEMENT_SPEED, n(o, "vitesse", .25)).add(Attributes.FLYING_SPEED, n(o, "vitesse", .25)).add(Attributes.ATTACK_DAMAGE, n(o, "degats", 0)).add(Attributes.FOLLOW_RANGE, 24).build()); }));
        bus.addListener((RegisterSpawnPlacementsEvent e) -> TYPES.forEach((k, t) -> { boolean m = t.getCategory() == MobCategory.MONSTER; e.register(t, SpawnPlacementTypes.ON_GROUND, net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, (x, l, s, p, r) -> m ? l.getDifficulty() != Difficulty.PEACEFUL && l.getMaxLocalRawBrightness(p) < 8 : l.getRawBrightness(p, 0) > 8, RegisterSpawnPlacementsEvent.Operation.REPLACE); }));
    }
    /** Chez qui l'ouvre en solo : les images de son propre univers. */
    public static void images(net.neoforged.neoforge.event.AddPackFindersEvent e) {
        Path d = dossier(); if (!Files.isDirectory(d.resolve("assets")) || TYPES.isEmpty() && BLOCS.isEmpty() && OBJETS.isEmpty()) return; var c = net.minecraft.network.chat.Component.literal("Univers"); var l = new net.minecraft.server.packs.PackLocationInfo("nexus_univers", c, net.minecraft.server.packs.repository.PackSource.BUILT_IN, Optional.empty());
        e.addRepositorySource(x -> x.accept(new net.minecraft.server.packs.repository.Pack(l, new net.minecraft.server.packs.PathPackResources.PathResourcesSupplier(d), new net.minecraft.server.packs.repository.Pack.Metadata(c, net.minecraft.server.packs.repository.PackCompatibility.COMPATIBLE, net.minecraft.world.flag.FeatureFlagSet.of(), List.of(), false), new net.minecraft.server.packs.PackSelectionConfig(true, net.minecraft.server.packs.repository.Pack.Position.BOTTOM, true))));
    }
    public static Collection<EntityType<Bete>> types() { return TYPES.values(); }
    public static List<Item> objets() { var l = new ArrayList<Item>(); for (var m : List.of(BLOCS, OBJETS)) for (var k : m.keySet()) if (BuiltInRegistries.ITEM.containsKey(k) && !l.contains(BuiltInRegistries.ITEM.get(k))) l.add(BuiltInRegistries.ITEM.get(k)); return l; }
    private static void lire(String genre, Map<ResourceLocation, JsonObject> m) {
        Path d = dossier().resolve("declares"); if (!Files.isDirectory(d)) return;
        try (var s = Files.list(d)) { for (Path e : s.filter(Files::isDirectory).sorted().toList()) { Path g = e.resolve(genre); if (!Files.isDirectory(g)) continue; try (var l = Files.list(g)) { for (Path p : l.filter(x -> x.toString().endsWith(".json")).sorted().toList()) {
            ResourceLocation k = ResourceLocation.fromNamespaceAndPath(e.getFileName().toString(), p.getFileName().toString().replace(".json", "")); if (Etranger.connu(k)) throw new IllegalStateException(p + " : l'espace « " + k.getNamespace() + " » est déjà pris"); m.put(k, JsonParser.parseString(Files.readString(p)).getAsJsonObject()); } } }
        } catch (java.io.IOException | RuntimeException x) { throw new IllegalStateException("Déclaration illisible : " + x.getMessage(), x); }
    }
    private static <T> T bien(ResourceLocation k, Supplier<T> f) { try { return f.get(); } catch (RuntimeException e) { throw new IllegalStateException("Déclaration " + k + " : " + e.getMessage(), e); } }
    static double n(JsonObject o, String k, double d) { return o.has(k) ? o.get(k).getAsDouble() : d; } static boolean oui(JsonObject o, String k, boolean d) { return o.has(k) ? o.get(k).getAsBoolean() : d; } static String mot(JsonObject o, String k, String d) { return o.has(k) ? o.get(k).getAsString() : d; }
    private static <T> Predicate<Holder<T>> choix(ResourceLocation espace, net.minecraft.resources.ResourceKey<? extends Registry<T>> r, JsonArray l) { List<Predicate<Holder<T>>> p = new ArrayList<>(); for (JsonElement e : l) { String s = e.getAsString(); if (s.startsWith("#")) { var t = TagKey.create(r, ResourceLocation.parse(s.substring(1))); p.add(h -> h.is(t)); } else { var k = ResourceLocation.parse(s); p.add(h -> h.is(k)); } } return h -> p.stream().anyMatch(x -> x.test(h)); }

    // --- blocs
    private static final ThreadLocal<JsonObject> EN_COURS = new ThreadLocal<>();
    /** Sa couleur sur une carte, et de loin : `couleur`, sinon la moyenne de son image. */
    private static net.minecraft.world.level.material.MapColor couleur(JsonObject o) {
        if (!o.has("couleur")) return net.minecraft.world.level.material.MapColor.NONE; int c = Integer.parseInt(mot(o, "couleur", "").replace("#", ""), 16); var m = net.minecraft.world.level.material.MapColor.NONE; double d = 1e9;
        for (int i = 1; i < 62; i++) { var x = net.minecraft.world.level.material.MapColor.byId(i); double r = (x.col >> 16 & 255) - (c >> 16 & 255), v = (x.col >> 8 & 255) - (c >> 8 & 255), b = (x.col & 255) - (c & 255), e = 2 * r * r + 4 * v * v + 3 * b * b; if (e < d) { d = e; m = x; } } return m;
    }
    private static String moyenne(ResourceLocation k) {
        for (String s : List.of("", "_top", "_side", "0")) { Path p = dossier().resolve("assets/" + k.getNamespace() + "/textures/block/" + k.getPath() + s + ".png"); if (!Files.isRegularFile(p)) continue; try { var i = javax.imageio.ImageIO.read(p.toFile()); long r = 0, v = 0, b = 0, n = 0; for (int y = 0; y < i.getHeight(); y++) for (int x = 0; x < i.getWidth(); x++) { int c = i.getRGB(x, y); if (c >>> 24 < 128) continue; r += c >> 16 & 255; v += c >> 8 & 255; b += c & 255; n++; } if (n > 0) return String.format("%02x%02x%02x", r / n, v / n, b / n); } catch (java.io.IOException | RuntimeException e) { return null; } } return null;
    }
    private static Block bloc(JsonObject o) {
        var p = BlockBehaviour.Properties.of().strength((float) n(o, "durete", 1), (float) n(o, "resistance", n(o, "durete", 1))).sound(SONS.getOrDefault(mot(o, "son", "pierre"), SoundType.STONE)).friction((float) n(o, "glisse", .6)).speedFactor((float) n(o, "vitesse", 1)).jumpFactor((float) n(o, "saut", 1)); p.mapColor(couleur(o)); int lum = (int) Math.clamp(n(o, "lumiere", 0), 0, 15); if (lum > 0) p.lightLevel(s -> lum);
        if (oui(o, "traverse", false)) p.noCollission(); if (oui(o, "ajoure", false) || o.has("forme") || oui(o, "traverse", false)) p.noOcclusion(); if (oui(o, "outil", false)) p.requiresCorrectToolForDrops(); if (oui(o, "remplacable", false)) p.replaceable(); if (oui(o, "brule", false)) p.ignitedByLava(); if (o.has("pousse")) p.randomTicks(); if (o.has("de_travers")) p.offsetType(BlockBehaviour.OffsetType.XZ);
        EN_COURS.set(o); try { return o.has("sol") || o.has("pousse") ? new Plante(p, o) : new Simple(p, o); } finally { EN_COURS.remove(); }
    }
    private static VoxelShape forme(JsonObject o) { if (!o.has("forme")) return Shapes.block(); VoxelShape v = Shapes.empty(); for (JsonElement e : o.getAsJsonArray("forme")) { var a = e.getAsJsonArray(); double[] d = new double[6]; for (int i = 0; i < 6; i++) d[i] = a.get(i).getAsDouble(); v = Shapes.or(v, Block.box(d[0], d[1], d[2], d[3], d[4], d[5])); } return v; }
    /** Un bloc : sa forme, tourné ou non vers qui le pose. */
    static class Simple extends Block {
        private final VoxelShape forme; private final String tourne; Simple(Properties p, JsonObject o) { super(p); forme = forme(o); tourne = mot(o, "tourne", ""); if (tourne.equals("axe")) registerDefaultState(defaultBlockState().setValue(BlockStateProperties.AXIS, Direction.Axis.Y)); }
        @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) { switch (mot(EN_COURS.get(), "tourne", "")) { case "axe" -> b.add(BlockStateProperties.AXIS); case "face" -> b.add(BlockStateProperties.HORIZONTAL_FACING); default -> { } } }
        @Override protected VoxelShape getShape(BlockState s, BlockGetter g, BlockPos p, CollisionContext c) { return forme; }
        @Override public BlockState getStateForPlacement(net.minecraft.world.item.context.BlockPlaceContext c) { return switch (tourne) { case "axe" -> defaultBlockState().setValue(BlockStateProperties.AXIS, c.getClickedFace().getAxis()); case "face" -> defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING, c.getHorizontalDirection().getOpposite()); default -> defaultBlockState(); }; }
        @Override protected BlockState rotate(BlockState s, Rotation r) { return tourne.equals("face") ? s.setValue(BlockStateProperties.HORIZONTAL_FACING, r.rotate(s.getValue(BlockStateProperties.HORIZONTAL_FACING))) : s; }
    }
    /** Une plante : ce qui la porte (`sol`), comment elle grandit (`pousse` : etapes, chance), ce qu'on y cueille à maturité (`cueille` : objet, nombre, reste). */
    static class Plante extends Block implements BonemealableBlock {
        private final VoxelShape forme; private final int fin; private final double chance; private final JsonObject cueille; private final Predicate<Holder<Block>> sol; private final IntegerProperty age;
        private static IntegerProperty age(JsonObject o) { if (!o.has("pousse")) return null; int n = (int) Math.clamp(n(o.getAsJsonObject("pousse"), "etapes", 4), 2, 16) - 1; return switch (n) { case 1 -> BlockStateProperties.AGE_1; case 2 -> BlockStateProperties.AGE_2; case 3 -> BlockStateProperties.AGE_3; case 4 -> BlockStateProperties.AGE_4; case 5 -> BlockStateProperties.AGE_5; case 7 -> BlockStateProperties.AGE_7; case 15 -> BlockStateProperties.AGE_15; default -> IntegerProperty.create("age", 0, n); }; }
        Plante(Properties p, JsonObject o) { super(p.pushReaction(net.minecraft.world.level.material.PushReaction.DESTROY)); forme = forme(o); JsonObject q = o.has("pousse") ? o.getAsJsonObject("pousse") : new JsonObject(); age = trouver(); fin = age == null ? 0 : age.getPossibleValues().size() - 1; chance = n(q, "chance", .1); cueille = o.has("cueille") ? o.getAsJsonObject("cueille") : null; sol = o.has("sol") ? choix(null, Registries.BLOCK, o.getAsJsonArray("sol")) : null; }
        private IntegerProperty trouver() { return (IntegerProperty) getStateDefinition().getProperty("age"); }
        @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) { var a = age(EN_COURS.get()); if (a != null) b.add(a); }
        @Override protected VoxelShape getShape(BlockState s, BlockGetter g, BlockPos p, CollisionContext c) { return forme; }
        @Override protected boolean propagatesSkylightDown(BlockState s, BlockGetter g, BlockPos p) { return true; }
        @Override protected boolean canSurvive(BlockState s, LevelReader l, BlockPos p) { return sol == null || sol.test(l.getBlockState(p.below()).getBlockHolder()); }
        @Override protected BlockState updateShape(BlockState s, Direction d, BlockState v, LevelAccessor l, BlockPos p, BlockPos q) { return d == Direction.DOWN && !canSurvive(s, l, p) ? Blocks.AIR.defaultBlockState() : s; }
        private boolean mure(BlockState s) { return age == null || s.getValue(age) >= fin; }
        @Override protected void randomTick(BlockState s, ServerLevel l, BlockPos p, RandomSource r) { if (!mure(s) && l.getRawBrightness(p, 0) >= 8 && r.nextDouble() < chance) l.setBlock(p, s.setValue(age, s.getValue(age) + 1), 2); }
        @Override protected InteractionResult useWithoutItem(BlockState s, Level l, BlockPos p, Player j, BlockHitResult h) {
            if (cueille == null || !mure(s)) return InteractionResult.PASS; if (l.isClientSide) return InteractionResult.SUCCESS;
            popResource(l, p, new ItemStack(BuiltInRegistries.ITEM.get(ResourceLocation.parse(mot(cueille, "objet", "minecraft:air"))), (int) Math.clamp(n(cueille, "nombre", 1), 1, 64))); l.playSound(null, p, net.minecraft.sounds.SoundEvents.SWEET_BERRY_BUSH_PICK_BERRIES, net.minecraft.sounds.SoundSource.BLOCKS, 1, 1);
            if (age != null) l.setBlock(p, s.setValue(age, (int) Math.clamp(n(cueille, "reste", 0), 0, fin)), 2); else l.removeBlock(p, false); return InteractionResult.SUCCESS;
        }
        @Override public boolean isValidBonemealTarget(LevelReader l, BlockPos p, BlockState s) { return !mure(s); } @Override public boolean isBonemealSuccess(Level l, RandomSource r, BlockPos p, BlockState s) { return true; } @Override public void performBonemeal(ServerLevel l, RandomSource r, BlockPos p, BlockState s) { l.setBlock(p, s.setValue(age, Math.min(fin, s.getValue(age) + 1 + r.nextInt(2))), 2); }
    }

    // --- objets
    private static Item objet(JsonObject o) {
        var p = new Item.Properties().stacksTo((int) Math.clamp(n(o, "pile", 64), 1, 99)); if (oui(o, "brille", false)) p.component(net.minecraft.core.component.DataComponents.ENCHANTMENT_GLINT_OVERRIDE, true); if (o.has("rarete")) p.rarity(Rarity.valueOf(mot(o, "rarete", "COMMON").toUpperCase(Locale.ROOT))); if (oui(o, "ignifuge", false)) p.fireResistant();
        if (o.has("mange")) { JsonObject m = o.getAsJsonObject("mange"); var f = new FoodProperties.Builder().nutrition((int) Math.clamp(n(m, "faim", 1), 0, 20)).saturationModifier((float) n(m, "saturation", .3)); if (oui(m, "toujours", false)) f.alwaysEdible(); if (oui(m, "vite", false)) f.fast();
            if (m.has("effets")) for (JsonElement e : m.getAsJsonArray("effets")) { JsonObject x = e.getAsJsonObject(); var k = ResourceLocation.parse(mot(x, "effet", "")); f.effect(() -> new MobEffectInstance(BuiltInRegistries.MOB_EFFECT.getHolder(k).orElseThrow(() -> new IllegalStateException("effet inconnu " + k)), (int) n(x, "duree", 200), (int) n(x, "force", 0)), (float) n(x, "chance", 1)); } p.food(f.build()); }
        if (o.has("pose")) { var k = ResourceLocation.parse(mot(o, "pose", "")); if (!BuiltInRegistries.BLOCK.containsKey(k)) throw new IllegalArgumentException("bloc inconnu " + k); return new ItemNameBlockItem(BuiltInRegistries.BLOCK.get(k), p); } return new Item(p);
    }

    // --- créatures
    private static EntityType<Bete> type(ResourceLocation k, JsonObject o) {
        JsonArray t = o.getAsJsonArray("taille"); float l = t.get(0).getAsFloat(), h = t.get(1).getAsFloat(); boolean m = mot(o, "genre", "paisible").equals("hostile");
        var b = EntityType.Builder.<Bete>of((e, w) -> new Bete(e, w, o), m ? MobCategory.MONSTER : MobCategory.CREATURE).sized(l, h).eyeHeight((float) n(o, "yeux", h * .85)).clientTrackingRange(10); if (o.has("sieges")) { var v = new ArrayList<Vec3>(); for (JsonElement x : o.getAsJsonArray("sieges")) { var a = x.getAsJsonArray(); v.add(new Vec3(a.get(0).getAsDouble(), a.get(1).getAsDouble(), a.get(2).getAsDouble())); } b.passengerAttachments(v.toArray(new Vec3[0])); } return b.build(k.toString());
    }
    /** Une bête sans Java : elle flâne ou vole, mange et se reproduit, fuit ou attaque, et porte qui la monte si son Allure le dit. */
    public static final class Bete extends net.minecraft.world.entity.animal.Animal {
        private final JsonObject o; private final Predicate<Holder<Item>> aime;
        Bete(EntityType<? extends Bete> t, Level l, JsonObject o) { super(t, l); this.o = o; aime = o.has("mange") ? choix(null, Registries.ITEM, o.getAsJsonArray("mange")) : h -> false; if (oui(o, "vole", false)) { moveControl = new net.minecraft.world.entity.ai.control.FlyingMoveControl(this, 20, true); setNoGravity(true); } if (!l.isClientSide) buts(); }
        @Override protected net.minecraft.world.entity.ai.navigation.PathNavigation createNavigation(Level l) { return super.createNavigation(l); }
        private void buts() {
            boolean mechant = getType().getCategory() == MobCategory.MONSTER; double v = 1; goalSelector.addGoal(0, new FloatGoal(this)); if (!mechant && n(o, "degats", 0) == 0) goalSelector.addGoal(1, new PanicGoal(this, 1.6)); else goalSelector.addGoal(1, new MeleeAttackGoal(this, 1.2, true));
            if (o.has("mange")) { goalSelector.addGoal(2, new BreedGoal(this, v)); goalSelector.addGoal(3, new TemptGoal(this, 1.1, s -> aime.test(s.getItemHolder()), false)); goalSelector.addGoal(4, new FollowParentGoal(this, 1.1)); }
            goalSelector.addGoal(5, oui(o, "vole", false) ? new WaterAvoidingRandomFlyingGoal(this, v) : new WaterAvoidingRandomStrollGoal(this, v)); goalSelector.addGoal(6, new LookAtPlayerGoal(this, Player.class, 8)); goalSelector.addGoal(7, new RandomLookAroundGoal(this)); if (n(o, "degats", 0) > 0) targetSelector.addGoal(1, new HurtByTargetGoal(this)); if (mechant) targetSelector.addGoal(2, new NearestAttackableTargetGoal<>(this, Player.class, true));
        }
        @Override public boolean isFood(ItemStack s) { return aime != null && aime.test(s.getItemHolder()); }
        @Override public AgeableMob getBreedOffspring(ServerLevel l, AgeableMob m) { return (AgeableMob) getType().create(l); }
        @Override public InteractionResult mobInteract(Player j, InteractionHand h) { var r = super.mobInteract(j, h); if (r.consumesAction() || !oui(o, "monture", false) || isBaby() || j.isSecondaryUseActive() || isVehicle()) return r; if (!level().isClientSide) j.startRiding(this); return InteractionResult.sidedSuccess(level().isClientSide); }
        /** Le jeu de celui qui la mène dit où elle va, comme pour un cheval. */
        @Override public LivingEntity getControllingPassenger() { return oui(o, "monture", false) && getFirstPassenger() instanceof Player p ? p : null; }
        @Override public boolean causeFallDamage(float d, float m, net.minecraft.world.damagesource.DamageSource s) { return !oui(o, "vole", false) && super.causeFallDamage(d, m, s); }
        @Override protected net.minecraft.sounds.SoundEvent getAmbientSound() { return son("cri"); } @Override protected net.minecraft.sounds.SoundEvent getHurtSound(net.minecraft.world.damagesource.DamageSource s) { return son("mal"); } @Override protected net.minecraft.sounds.SoundEvent getDeathSound() { return son("mal"); }
        /** En l'air, s'accroupir la fait descendre, pas son cavalier (mixin/PionDescendreMixin). */
        public boolean retient() { return oui(o, "monture", false) && oui(o, "vole", false) && !onGround() && isAlive(); }
        private net.minecraft.sounds.SoundEvent son(String k) { return o == null || !o.has(k) ? null : net.minecraft.sounds.SoundEvent.createVariableRangeEvent(ResourceLocation.parse(mot(o, k, ""))); }
    }
    private Declares() {}
}
