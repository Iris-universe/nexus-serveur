package nexus.pions.client;

import com.google.gson.*;
import com.mojang.blaze3d.platform.NativeImage;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.CompletableFuture;
import java.util.function.Function;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.*;
import net.minecraft.client.renderer.block.BlockModelShaper;
import net.minecraft.client.renderer.block.model.*;
import net.minecraft.client.renderer.texture.*;
import net.minecraft.client.renderer.texture.atlas.SpriteResourceLoader;
import net.minecraft.client.resources.model.*;
import net.minecraft.client.resources.sounds.*;
import net.minecraft.client.sounds.*;
import net.minecraft.core.*;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.locale.Language;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.resources.*;
import net.minecraft.util.*;
import net.minecraft.util.profiling.InactiveProfiler;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.bus.api.IEventBus;
import nexus.pions.*;

/**
 * Les images, modèles, sons et mots d'un univers, ajoutés à ceux du jeu pendant qu'on joue : ni écran de chargement, ni terrain qui se redessine. Les images vont dans un carré gardé libre au milieu de celles du jeu
 * (assets/nexus/textures/block/reserve.png) ; s'il déborde, le jeu recharge tout une fois, avec elles.
 */
public final class Images {
    private static final ResourceLocation RESERVE = ResourceLocation.fromNamespaceAndPath("nexus", "block/reserve"), ATLAS = TextureAtlas.LOCATION_BLOCKS; private static final SpriteResourceLoader LECTEUR = SpriteResourceLoader.create(SpriteLoader.DEFAULT_METADATA_SECTIONS);
    /** Les images lues d'avance, hors du fil du dessin. */ record Pretes(Map<ResourceLocation, SpriteContents> l) {}
    private record Pose(Lot lot, Paquet paquet) {}
    private static final Map<String, Pose> POSES = new LinkedHashMap<>(); private static final Map<Object, TextureAtlasSprite> EFFETS = new IdentityHashMap<>(); private static Langue langue; private static CompletableFuture<Void> recharge; private static boolean entier;
    /** Ce que prennent les images de tous les univers gardés, en points. */ static long points() { return points; } private static volatile long points; private static void compter() { points = POSES.values().stream().mapToLong(p -> p.paquet.points).sum(); }
    static CompletableFuture<Void> recharge() { var r = recharge; return r == null || r.isDone() ? null : r; }

    static void brancher(IEventBus bus) {
        // après un rechargement complet (F3+T, un pack de plus), le carré est vide et les listes neuves : on repose
        bus.addListener((net.neoforged.neoforge.client.event.RegisterClientReloadListenersEvent e) -> e.registerReloadListener((ResourceManagerReloadListener) m -> { langue = null; etages.clear(); EFFETS.clear(); for (Pose p : List.copyOf(POSES.values())) installer(p.lot, p.paquet, preparer(p.paquet, mip())); }));
        bus.addListener((net.neoforged.neoforge.event.AddPackFindersEvent e) -> { if (e.getPackType() != PackType.CLIENT_RESOURCES) return; Declares.images(e); e.addRepositorySource(c -> { if (!entier) return; for (Pose p : POSES.values()) { var l = new net.minecraft.server.packs.PackLocationInfo("nexus_etranger_" + p.lot.cle.substring(0, 8), net.minecraft.network.chat.Component.literal("Univers"), net.minecraft.server.packs.repository.PackSource.SERVER, Optional.empty());
            c.accept(new net.minecraft.server.packs.repository.Pack(l, new net.minecraft.server.packs.repository.Pack.ResourcesSupplier() { @Override public net.minecraft.server.packs.PackResources openPrimary(net.minecraft.server.packs.PackLocationInfo x) { return p.paquet; } @Override public net.minecraft.server.packs.PackResources openFull(net.minecraft.server.packs.PackLocationInfo x, net.minecraft.server.packs.repository.Pack.Metadata m) { return p.paquet; } },
                new net.minecraft.server.packs.repository.Pack.Metadata(net.minecraft.network.chat.Component.literal("Univers"), net.minecraft.server.packs.repository.PackCompatibility.COMPATIBLE, net.minecraft.world.flag.FeatureFlagSet.of(), List.of(), false), new net.minecraft.server.packs.PackSelectionConfig(true, net.minecraft.server.packs.repository.Pack.Position.BOTTOM, true))); } }); });
    }
    private static TextureAtlas atlas() { return Minecraft.getInstance().getModelManager().getAtlas(ATLAS); }
    static int mip() { return atlas().mipLevel; }

    // --- les images
    /** Sur n'importe quel fil. */
    static Pretes preparer(Paquet p, int mip) { var r = new HashMap<ResourceLocation, SpriteContents>(); for (String d : List.of("textures/block", "textures/item", "textures/particle", "textures/fluid")) p.dossier(d, ".png").forEach((k, b) -> { var n = k.withPrefix(d.substring(9) + "/"); var s = contenu(p, n, mip); if (s != null) r.put(n, s); }); return new Pretes(r); }
    private static SpriteContents contenu(Paquet p, ResourceLocation n, int mip) {
        byte[] b = p.lire(n, "textures", ".png"), m = p.lire(n, "textures", ".png.mcmeta"); if (b == null) return null;
        try { SpriteContents s = LECTEUR.loadSprite(n, Paquet.ressource(p, b, m)); if (s == null) return null; int c = 1 << mip, f = c / Math.min(c, pgcd(c, pgcd(s.width(), s.height())));
            if (f > 1) { // trop petite pour être vue de loin comme les autres : la même, agrandie sans rien changer
                NativeImage o = s.getOriginalImage(), g = new NativeImage(o.getWidth() * f, o.getHeight() * f, false); for (int y = 0; y < g.getHeight(); y++) for (int x = 0; x < g.getWidth(); x++) g.setPixelRGBA(x, y, o.getPixelRGBA(x / f, y / f)); var t = new net.minecraft.client.resources.metadata.animation.FrameSize(s.width() * f, s.height() * f); var meta = s.metadata(); s.close(); s = new SpriteContents(n, t, g, meta); }
            s.increaseMipLevel(mip); return s;
        } catch (RuntimeException e) { Etranger.LOG.warn("Image {} : {}", n, e.toString()); return null; }
    }
    private static int pgcd(int a, int b) { return b == 0 ? a : pgcd(b, a % b); }
    private static final class Etage { final int y, h; int x; Etage(int y, int h) { this.y = y; this.h = h; } }
    private static final List<Etage> etages = new ArrayList<>();
    private static int[] place(int l, int h, int cote) { int a = 16; l = (l + a - 1) / a * a; h = (h + a - 1) / a * a; int bas = 0; for (Etage e : etages) { bas = e.y + e.h; if (e.h == h && e.x + l <= cote) { int x = e.x; e.x += l; return new int[]{x, e.y}; } } if (l > cote || bas + h > cote) return null; Etage e = new Etage(bas, h); e.x = l; etages.add(e); return new int[]{0, bas}; }

    /** Ce qui sert à poser un univers : ses images, ses modèles, cuits une fois. */
    /** Le carré réservé quitte la liste dès qu'on y pose une image : deux images l'une sur l'autre font tourner sans fin l'index que Sodium en tire. */
    private static TextureAtlasSprite carre; private static TextureAtlasSprite reserve(TextureAtlas a) { var s = a.getTextures().get(RESERVE); if (s != null) carre = s; return carre; }
    /** Sodium garde un index « endroit → image » : il le refera. */
    private static void index(TextureAtlas a) { try { var f = TextureAtlas.class.getDeclaredField("fabric_spriteFinder"); f.setAccessible(true); f.set(a, null); Class.forName("net.caffeinemc.mods.sodium.client.render.texture.SpriteFinderCache").getMethod("resetSpriteFinder").invoke(null); } catch (ReflectiveOperationException e) { /* pas de Sodium */ } }
    static final class Cuisine implements ModelBaker {
        final Paquet p; final Pretes pretes; final TextureAtlas atlas = atlas(); final TextureAtlasSprite reserve = reserve(atlas), manque = atlas.getSprite(MissingTextureAtlasSprite.getLocation()); final Map<ResourceLocation, TextureAtlasSprite> posees = new HashMap<>(); final Set<TextureAtlasSprite> neuves = new LinkedHashSet<>(); boolean deborde; int manquantes;
        private final Map<ResourceLocation, UnbakedModel> crus = new HashMap<>(); private final Map<List<Object>, BakedModel> cuits = new HashMap<>(); final UnbakedModel vide = BlockModel.fromString(ModelBakery.MISSING_MODEL_MESH); private static final ItemModelGenerator PLAT = new ItemModelGenerator();
        Cuisine(Paquet p, Pretes q) { this.p = p; pretes = q; }
        TextureAtlasSprite image(ResourceLocation n) {
            TextureAtlasSprite s = posees.get(n); if (s != null) return s; SpriteContents c = pretes.l.remove(n); if (c == null) c = contenu(p, n, atlas.mipLevel);
            if (c == null || entier && atlas.getTextures().containsKey(n)) { if (c != null) c.close(); s = atlas.getSprite(n); if (s == manque) manquantes++; }
            else { int[] o = reserve == null ? null : place(c.width(), c.height(), reserve.contents().width()); if (o == null) { c.close(); deborde = true; s = manque; } else { s = new TextureAtlasSprite(ATLAS, c, atlas.width, atlas.height, reserve.getX() + o[0], reserve.getY() + o[1]); neuves.add(s); } }
            posees.put(n, s); return s;
        }
        void envoyer() {
            pretes.l.values().forEach(SpriteContents::close); pretes.l.clear(); if (neuves.isEmpty()) return; atlas.bind(); var noms = new HashMap<>(atlas.getTextures()); var c = new ArrayList<>(atlas.sprites); var a = new ArrayList<>(atlas.animatedTextures);
            for (var s : neuves) { s.uploadFirstFrame(); c.add(s.contents()); noms.put(s.contents().name(), s); var t = s.createTicker(); if (t != null) a.add(t); } if (!neuves.isEmpty()) noms.remove(RESERVE); atlas.texturesByName = Map.copyOf(noms); index(atlas); atlas.sprites = List.copyOf(c); atlas.animatedTextures = List.copyOf(a);
        }
        private JsonElement json(ResourceLocation k, String dossier) { byte[] b = p.lire(k, dossier, ".json"); return b == null ? null : JsonParser.parseString(new String(b, StandardCharsets.UTF_8)); }
        @Override public UnbakedModel getModel(ResourceLocation k) {
            UnbakedModel m = crus.get(k); if (m != null) return m; m = vide;
            if (k.getPath().equals("builtin/generated")) m = ModelBakery.GENERATION_MARKER; else if (k.getPath().equals("builtin/entity")) m = ModelBakery.BLOCK_ENTITY_MARKER;
            else try { byte[] b = p.lire(k, "models", ".json"); Reader r = b != null ? new InputStreamReader(new ByteArrayInputStream(b), StandardCharsets.UTF_8) : Minecraft.getInstance().getResourceManager().openAsReader(k.withPath("models/" + k.getPath() + ".json")); try (r) { BlockModel x = BlockModel.fromStream(r); x.name = k.toString(); m = x; } } catch (IOException | RuntimeException e) { Etranger.LOG.warn("Modèle {} : {}", k, e.toString()); }
            crus.put(k, m); return m;
        }
        final Function<Material, TextureAtlasSprite> images = m -> m.atlasLocation().equals(ATLAS) ? image(m.texture()) : m.sprite();
        @Override public BakedModel bake(ResourceLocation k, ModelState s) { return bake(k, s, images); }
        @Override public BakedModel bake(ResourceLocation k, ModelState s, Function<Material, TextureAtlasSprite> f) { var c = List.<Object>of(k, s.getRotation(), s.isUvLocked()); BakedModel m = cuits.get(c); if (m == null) { m = bakeUncached(getModel(k), s, f); cuits.put(c, m); } return m; }
        @Override public BakedModel bakeUncached(UnbakedModel u, ModelState s, Function<Material, TextureAtlasSprite> f) { return u instanceof BlockModel b && b.getRootModel() == ModelBakery.GENERATION_MARKER ? PLAT.generateBlockModel(f, b).bake(this, b, f, s, false) : u.bake(this, f, s); }
        @Override public UnbakedModel getTopLevelModel(ModelResourceLocation k) { return null; } @Override public Function<Material, TextureAtlasSprite> getModelTextureGetter() { return images; }
        /** null : illisible ; le jeu montrera son cube rose et noir. */
        BakedModel cuire(UnbakedModel u, Object quoi) { if (u == vide) return null; try { u.resolveParents(this::getModel); return bakeUncached(u, BlockModelRotation.X0_Y0, images); } catch (RuntimeException e) { Etranger.LOG.warn("Modèle de {} : {}", quoi, e.toString()); return null; } }
    }

    // --- poser, retirer
    static void poser(Lot l, Paquet p, Pretes q) {
        POSES.put(l.cle, new Pose(l, p)); compter(); if (installer(l, p, q)) return; if (entier) { Etranger.LOG.warn("Il manque de la place pour des images de cet univers"); return; }
        entier = true; Etranger.LOG.info("Beaucoup d'images : le jeu recharge les siennes avec elles, une fois"); recharge = Minecraft.getInstance().reloadResourcePacks();
    }
    private static String ici(Lot l, Registry<?> r, ResourceLocation k) { return k.toString(); }
    @SuppressWarnings({"unchecked", "rawtypes"}) private static ResourceLocation nom(Registry r, Object v) { return r.getKey(v); }
    /** Faux : le carré libre a débordé. */
    private static boolean installer(Lot l, Paquet p, Pretes q) {
        Minecraft mc = Minecraft.getInstance(); fichiers(p); mots(p); sons(p); Cuisine c = new Cuisine(p, q); ModelManager mm = mc.getModelManager(); BlockModelShaper shaper = mm.getBlockModelShaper();
        // les blocs : leur fichier d'états, sous le nom qu'ils ont ici
        var etats = new IdentityHashMap<>(shaper.modelByStateCache); var faits = new HashMap<ModelResourceLocation, BakedModel>(); var json = new HashMap<ResourceLocation, List<BlockStateModelLoader.LoadedJson>>(); Map<ResourceLocation, Object> blocs = l.liste(BuiltInRegistries.BLOCK); Set<Block> translucides = Collections.newSetFromMap(new IdentityHashMap<>()); int rates = 0;
        blocs.forEach((k, b) -> { try { JsonElement e = c.json(k, "blockstates"); if (e != null) json.put(BlockStateModelLoader.BLOCKSTATE_LISTER.idToFile(nom(BuiltInRegistries.BLOCK, b)), List.of(new BlockStateModelLoader.LoadedJson("univers", e))); } catch (RuntimeException e) { Etranger.LOG.warn("États de {} : {}", k, e.toString()); } });
        var crus = new HashMap<ModelResourceLocation, UnbakedModel>(); var chargeur = new BlockStateModelLoader(json, InactiveProfiler.INSTANCE, c.vide, mc.getBlockColors(), crus::put); var hasard = RandomSource.create(1);
        for (Object o : blocs.values()) {
            Block b = (Block) o; ResourceLocation ici = BuiltInRegistries.BLOCK.getKey(b); if (!json.containsKey(BlockStateModelLoader.BLOCKSTATE_LISTER.idToFile(ici))) { rates++; continue; } chargeur.loadBlockStateDefinitions(ici, b.getStateDefinition()); Map<UnbakedModel, BakedModel> memes = new IdentityHashMap<>();
            for (BlockState s : b.getStateDefinition().getPossibleStates()) { ModelResourceLocation m = BlockModelShaper.stateToModelLocation(ici, s); UnbakedModel u = crus.get(m); if (u == null) continue; BakedModel x = memes.containsKey(u) ? memes.get(u) : c.cuire(u, m); memes.put(u, x); if (x == null) { rates++; continue; } faits.put(m, x); etats.put(s, x); }
            BakedModel d = etats.get(b.defaultBlockState()); if (d != null && !b.defaultBlockState().canOcclude()) try { for (Direction f : new Direction[]{null, Direction.UP, Direction.NORTH}) for (var quad : d.getQuads(b.defaultBlockState(), f, hasard)) if (translucide(quad.getSprite())) translucides.add(b); } catch (RuntimeException e) { /* un modèle qui veut plus que ça */ }
        }
        // les objets
        var formes = mc.getItemRenderer().getItemModelShaper(); Map<Object, BakedModel> objets = new IdentityHashMap<>();
        for (var e : l.liste(BuiltInRegistries.ITEM).entrySet()) { BakedModel x = c.cuire(c.getModel(e.getKey().withPrefix("item/")), e.getKey()); if (x == null) { rates++; continue; } var m = ModelResourceLocation.inventory(nom(BuiltInRegistries.ITEM, e.getValue())); faits.put(m, x); }
        try { mm.bakedRegistry.putAll(faits); } catch (UnsupportedOperationException e) { var n = new HashMap<>(mm.bakedRegistry); n.putAll(faits); mm.bakedRegistry = n; } shaper.replaceCache(etats);
        for (var o : l.liste(BuiltInRegistries.ITEM).values()) formes.register((net.minecraft.world.item.Item) o, ModelResourceLocation.inventory(nom(BuiltInRegistries.ITEM, o)));
        particules(l, c); Teintes.poser(l, p, c, translucides); poussieres(l); c.envoyer(); net.minecraft.world.item.CreativeModeTabs.CACHED_PARAMETERS = null;
        l.compte.put("images", c.neuves.size()); if (c.manquantes > 0) l.compte.put("images absentes", c.manquantes); if (rates > 0) l.compte.put("modèles absents", rates); return !c.deborde;
    }
    private static boolean translucide(TextureAtlasSprite s) { NativeImage i = s.contents().getOriginalImage(); int n = 0, t = i.getWidth() * i.getHeight(); for (int y = 0; y < i.getHeight(); y++) for (int x = 0; x < i.getWidth(); x++) { int a = i.getPixelRGBA(x, y) >>> 24; if (a > 25 && a < 230) n++; } return n * 8 > t; }
    /** Ses fichiers se lisent comme ceux d'un pack : images des créatures, armures… */
    private static void fichiers(Paquet p) {
        if (!(Minecraft.getInstance().getResourceManager() instanceof ReloadableResourceManager r) || !(r.resources instanceof MultiPackResourceManager m)) return; var n = new HashMap<>(m.namespacedManagers);
        for (String e : p.getNamespaces(PackType.CLIENT_RESOURCES)) { if (Etranger.connu(ResourceLocation.fromNamespaceAndPath(e, "x"))) continue; var f = new FallbackResourceManager(PackType.CLIENT_RESOURCES, e); var v = n.get(e); if (v != null) f.fallbacks.addAll(v.fallbacks); if (f.fallbacks.stream().noneMatch(x -> x.resources() == p)) f.push(p); n.put(e, f); } m.namespacedManagers = n;
    }
    /** Les noms d'un univers s'ajoutent ; aucun ne remplace un mot du jeu. */
    private static final class Langue extends Language {
        final Language base; final Map<String, String> plus = new HashMap<>(); Langue(Language b) { base = b; }
        @Override public String getOrDefault(String k, String d) { String v = base.has(k) ? null : plus.get(k); return v != null ? v : base.getOrDefault(k, d); } @Override public boolean has(String k) { return base.has(k) || plus.containsKey(k); } @Override public boolean isDefaultRightToLeft() { return base.isDefaultRightToLeft(); }
        @Override public FormattedCharSequence getVisualOrder(net.minecraft.network.chat.FormattedText t) { return base.getVisualOrder(t); } @Override public Map<String, String> getLanguageData() { var m = new HashMap<>(plus); m.putAll(base.getLanguageData()); return m; } @Override public net.minecraft.network.chat.Component getComponent(String k) { return base.getComponent(k); }
    }
    private static void mots(Paquet p) {
        Language b = Language.getInstance(); Langue n = new Langue(b instanceof Langue l ? l.base : b); if (b instanceof Langue l) n.plus.putAll(l.plus); String c = Minecraft.getInstance().getLanguageManager().getSelected();
        for (String s : c.startsWith("fr") ? List.of("en_us", "fr_fr") : List.of("en_us")) p.dossier("lang", ".json").forEach((k, v) -> { if (k.getPath().equals(s) && !Etranger.connu(k)) try { JsonParser.parseString(new String(v, StandardCharsets.UTF_8)).getAsJsonObject().entrySet().forEach(e -> { if (e.getValue().isJsonPrimitive()) n.plus.put(e.getKey(), e.getValue().getAsString().replaceAll("%(\\d+\\$)?[\\d.]*[df]", "%$1s")); }); } catch (RuntimeException e) { Etranger.LOG.warn("Mots {} : {}", k, e.toString()); } });
        langue = n; Language.inject(n); net.minecraft.client.resources.language.I18n.setLanguage(n);
    }
    private static void sons(Paquet p) {
        SoundManager m = Minecraft.getInstance().getSoundManager(); var s = new SoundManager.Preparations(); s.registry.putAll(m.registry); var f = new HashMap<ResourceLocation, Resource>(); p.dossier("sounds", ".ogg").forEach((k, b) -> { if (!Etranger.connu(k)) f.put(k.withPath("sounds/" + k.getPath() + ".ogg"), Paquet.ressource(p, b, null)); }); s.soundCache = new HashMap<>(m.soundCache); s.soundCache.putAll(f);
        for (String e : p.getNamespaces(PackType.CLIENT_RESOURCES)) { byte[] b = p.f.get("assets/" + e + "/sounds.json"); if (b == null || Etranger.connu(ResourceLocation.fromNamespaceAndPath(e, "x"))) continue; try { Map<String, SoundEventRegistration> l = GsonHelper.fromJson(SoundManager.GSON, new StringReader(new String(b, StandardCharsets.UTF_8)), SoundManager.SOUND_EVENT_REGISTRATION_TYPE); l.forEach((k, v) -> { var n = ResourceLocation.tryBuild(e, k); if (n == null) return; s.registry.remove(n); s.handleRegistration(n, v); m.registry.put(n, s.registry.get(n)); }); } catch (RuntimeException x) { Etranger.LOG.warn("Sons de {} : {}", e, x.toString()); } }
        m.soundCache.putAll(f);
    }
    static void poussieres(Lot l) { for (Block b : l.blocs) if (b instanceof Pions.BlocPion x) { ResourceLocation k = l.vraiNom.getOrDefault(b, BuiltInRegistries.BLOCK.getKey(b)); x.poussieres = l.regles.poussieres.stream().filter(q -> q.de(k)).toList(); } }

    // --- particules : leurs images, dans le même carré que celles des blocs
    private static final class Grain extends TextureSheetParticle {
        private final List<TextureAtlasSprite> l; Grain(ClientLevel w, double x, double y, double z, double a, double b, double c, List<TextureAtlasSprite> l) { super(w, x, y, z); this.l = l; xd = a; yd = b; zd = c; lifetime = 16 + random.nextInt(16); quadSize *= 1.1f; friction = .96f; hasPhysics = false; choisir(); }
        private void choisir() { setSprite(l.get(Math.min(l.size() - 1, age * l.size() / Math.max(1, lifetime)))); } @Override public void tick() { super.tick(); choisir(); } @Override public ParticleRenderType getRenderType() { return ParticleRenderType.TERRAIN_SHEET; }
        @Override public float getQuadSize(float t) { return quadSize * Math.clamp((lifetime - age - t) / 6, 0, 1); }
    }
    private static void particules(Lot l, Cuisine c) {
        l.liste(BuiltInRegistries.PARTICLE_TYPE).forEach((k, t) -> { if (!(t instanceof SimpleParticleType)) return; var s = new ArrayList<TextureAtlasSprite>(); try { JsonElement j = c.json(k, "particles"); if (j != null) for (JsonElement e : j.getAsJsonObject().getAsJsonArray("textures")) s.add(c.image(ResourceLocation.parse(e.getAsString()).withPrefix("particle/"))); } catch (RuntimeException e) { Etranger.LOG.warn("Particule {} : {}", k, e.toString()); } if (s.isEmpty()) return;
            Minecraft.getInstance().particleEngine.providers.put(nom(BuiltInRegistries.PARTICLE_TYPE, t), (ParticleProvider<SimpleParticleType>) (o, w, x, y, z, a, b, d) -> new Grain(w, x, y, z, a, b, d, s)); });
    }
    /** L'icône d'un effet : son image seule, hors de celles du jeu (mixin/PionEffetMixin). */
    public static TextureAtlasSprite effet(net.minecraft.world.effect.MobEffect e) {
        return EFFETS.computeIfAbsent(e, x -> { for (Pose p : POSES.values()) for (var v : p.lot.liste(BuiltInRegistries.MOB_EFFECT).entrySet()) if (v.getValue() == e) { var n = v.getKey().withPrefix("mob_effect/"); byte[] b = p.paquet.lire(n, "textures", ".png"); if (b == null) break; try { SpriteContents c = LECTEUR.loadSprite(n, Paquet.ressource(p.paquet, b, null)); if (c != null) return new TextureAtlasSprite(n.withPath("textures/" + n.getPath() + ".png"), c, c.width(), c.height(), 0, 0); } catch (RuntimeException y) { break; } } return Minecraft.getInstance().getMobEffectTextures().getSprite(MissingTextureAtlasSprite.getLocation()); });
    }

    static void retirer(List<Lot> lots) {
        Minecraft mc = Minecraft.getInstance(); ModelManager mm = mc.getModelManager(); Set<Paquet> partis = Collections.newSetFromMap(new IdentityHashMap<>()); for (Lot l : lots) { Pose p = POSES.remove(l.cle); if (p != null) partis.add(p.paquet); } compter();
        var etats = new IdentityHashMap<>(mm.getBlockModelShaper().modelByStateCache); etats.keySet().removeIf(s -> Greffon.pion(s.getBlock())); mm.getBlockModelShaper().replaceCache(etats);
        for (Lot l : lots) { l.liste(BuiltInRegistries.PARTICLE_TYPE).values().forEach(t -> mc.particleEngine.providers.remove(nom(BuiltInRegistries.PARTICLE_TYPE, t))); } var noms = new HashSet<ResourceLocation>(); for (Lot l : lots) for (Registry<?> r : List.of(BuiltInRegistries.BLOCK, BuiltInRegistries.ITEM)) for (Object o : l.liste(r).values()) noms.add(nom(r, o)); try { mm.bakedRegistry.keySet().removeIf(k -> noms.contains(k.id())); } catch (UnsupportedOperationException e) { /* il les gardera jusqu'au prochain rechargement */ }
        if (mc.getResourceManager() instanceof ReloadableResourceManager r && r.resources instanceof MultiPackResourceManager m) { var n = new HashMap<>(m.namespacedManagers); n.values().removeIf(f -> { f.fallbacks.removeIf(x -> partis.contains(x.resources())); return f.fallbacks.isEmpty(); }); m.namespacedManagers = n; }
        for (Paquet p : partis) p.dossier("textures", ".png").keySet().forEach(k -> { if (!Etranger.connu(k)) mc.getTextureManager().release(k.withPath("textures/" + k.getPath() + ".png")); });
        SoundManager s = mc.getSoundManager(); for (Paquet p : partis) for (String e : p.getNamespaces(PackType.CLIENT_RESOURCES)) if (!Etranger.connu(ResourceLocation.fromNamespaceAndPath(e, "x")) && !net.neoforged.fml.ModList.get().isLoaded(e)) { s.registry.keySet().removeIf(k -> k.getNamespace().equals(e)); s.soundCache.keySet().removeIf(k -> k.getNamespace().equals(e)); }
        Teintes.retirer(lots); EFFETS.values().forEach(x -> { if (!x.atlasLocation().getPath().contains("atlas")) x.contents().close(); }); EFFETS.clear(); if (langue != null && Language.getInstance() == langue) { Language.inject(langue.base); net.minecraft.client.resources.language.I18n.setLanguage(langue.base); } langue = null; net.minecraft.world.item.CreativeModeTabs.CACHED_PARAMETERS = null;
        // le carré se libère : plus rien ne montre ces images
        TextureAtlas a = atlas(); TextureAtlasSprite res = reserve(a); if (res != null) { var gardes = new HashMap<>(a.getTextures()); Set<SpriteContents> finis = Collections.newSetFromMap(new IdentityHashMap<>()); gardes.values().removeIf(x -> { boolean d = x != res && x.getX() >= res.getX() && x.getX() < res.getX() + res.contents().width() && x.getY() >= res.getY() && x.getY() < res.getY() + res.contents().height(); if (d) finis.add(x.contents()); return d; });
            if (carre != null) gardes.putIfAbsent(RESERVE, carre); a.texturesByName = Map.copyOf(gardes); index(a); var c = new ArrayList<>(a.sprites); c.removeIf(finis::contains); a.sprites = List.copyOf(c); var t = new ArrayList<TextureAtlasSprite.Ticker>(); for (var x : a.animatedTextures) x.close(); for (var x : gardes.values()) { var k = x.createTicker(); if (k != null) t.add(k); } a.animatedTextures = List.copyOf(t); finis.forEach(SpriteContents::close); etages.clear(); }
        if (entier) { entier = false; mc.reloadResourcePacks(); }
    }
    private Images() {}
}
