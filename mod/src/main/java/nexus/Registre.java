package nexus;

import com.mojang.serialization.Codec;
import java.util.*;
import java.util.function.Supplier;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.registries.*;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.*;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.*;

public final class Registre {
    static final DeferredRegister.Blocks BLOCS = DeferredRegister.createBlocks("nexus");
    static final DeferredRegister.Items OBJETS = DeferredRegister.createItems("nexus");
    static final DeferredRegister<BlockEntityType<?>> BES = DeferredRegister.create(Registries.BLOCK_ENTITY_TYPE, "nexus");
    static final DeferredRegister<EntityType<?>> ENTITES = DeferredRegister.create(Registries.ENTITY_TYPE, "nexus");
    static final DeferredRegister<CreativeModeTab> ONGLETS = DeferredRegister.create(Registries.CREATIVE_MODE_TAB, "nexus");
    static final DeferredRegister<net.minecraft.world.item.crafting.RecipeSerializer<?>> RECETTES = DeferredRegister.create(Registries.RECIPE_SERIALIZER, "nexus");
    static final Supplier<net.minecraft.world.item.crafting.RecipeSerializer<CarteRecette>> CARTE_RECETTE = RECETTES.register("circuit", () -> new net.minecraft.world.item.crafting.SimpleCraftingRecipeSerializer<>(CarteRecette::new));
    static final Supplier<net.minecraft.world.item.crafting.RecipeSerializer<EnsembleRecette>> ENSEMBLE_RECETTE = RECETTES.register("ensemble", () -> new net.minecraft.world.item.crafting.SimpleCraftingRecipeSerializer<>(EnsembleRecette::new));
    static final DeferredRegister<com.mojang.serialization.MapCodec<? extends net.neoforged.neoforge.common.conditions.ICondition>> CONDITIONS = DeferredRegister.create(NeoForgeRegistries.Keys.CONDITION_CODECS, "nexus");
    static final DeferredRegister<net.minecraft.advancements.CriterionTrigger<?>> GESTES = DeferredRegister.create(Registries.TRIGGER_TYPE, "nexus");
    static final Supplier<Progres> PROGRES = GESTES.register("fait", Progres::new);
    static { CONDITIONS.register("sans_bions", () -> Univers.SansBions.CODEC); }
    static final DeferredRegister.DataComponents COMPOSANTS = DeferredRegister.createDataComponents(Registries.DATA_COMPONENT_TYPE, "nexus");

    public static final Supplier<DataComponentType<Integer>> ROT = COMPOSANTS.registerComponentType("rot", b -> b.persistent(Codec.INT).networkSynchronized(ByteBufCodecs.VAR_INT));
    /** Ce qu'un bion repris garde : ses réglages, et ce qu'il y a dans un cubion (voir Paquet). */
    public static final Supplier<DataComponentType<net.minecraft.world.item.component.CustomData>> DONNEES = COMPOSANTS.registerComponentType("donnees", b -> b.persistent(net.minecraft.world.item.component.CustomData.CODEC).networkSynchronized(net.minecraft.world.item.component.CustomData.STREAM_CODEC));

    /** Le nom complet d'une pièce d'univers : « neant:eclat ». */
    public static final Supplier<DataComponentType<String>> ID_PIECE = COMPOSANTS.registerComponentType("piece", b -> b.persistent(Codec.string(1, 128)).networkSynchronized(ByteBufCodecs.stringUtf8(128)));

    /** Ce qu'un objet était dans son univers, quand aucun mod d'ici ne le connaît : intact, jamais lu. */
    public static final Supplier<DataComponentType<net.minecraft.world.item.component.CustomData>> ORIGINE = COMPOSANTS.registerComponentType("origine", b -> b.persistent(net.minecraft.world.item.component.CustomData.CODEC).networkSynchronized(net.minecraft.world.item.component.CustomData.STREAM_CODEC));
    /** D'où il vient et lequel c'est, signé (voir Origine). */
    public static final Supplier<DataComponentType<Cachet>> CACHET = COMPOSANTS.registerComponentType("cachet", b -> b.persistent(Cachet.CODEC).networkSynchronized(Cachet.RESEAU));
    private static BlockBehaviour.Properties metal() { return BlockBehaviour.Properties.of().mapColor(MapColor.COLOR_BLACK).strength(0.6f, 6).sound(SoundType.COPPER); }
    /** Pleins pour l'eau et la lave : sans ça, une coulée les emporte et tout tombe. */
    public static final DeferredBlock<CadreBlock> CADRE = BLOCS.register("cadre", () -> new CadreBlock(metal().noOcclusion().forceSolidOn().pushReaction(PushReaction.BLOCK).isRedstoneConductor((s, l, p) -> false)));
    public static final DeferredBlock<ColisBlock> COLIS = BLOCS.register("colis", () -> new ColisBlock(metal().strength(-1, 3600000).noLootTable().noOcclusion().pushReaction(PushReaction.BLOCK)));
    public static final DeferredBlock<EtalBlock> ETAL = BLOCS.register("etal", () -> new EtalBlock(metal().strength(1.5f, 3600000).noOcclusion().pushReaction(PushReaction.BLOCK)));
    public static final DeferredBlock<MagasinBlock> MAGASIN = BLOCS.register("magasin", () -> new MagasinBlock(metal().strength(1.5f, 6).lightLevel(s -> 7)));
    public static final DeferredBlock<PlateauBlock> PLATEAU = BLOCS.register("plateau", () -> new PlateauBlock(metal().strength(1.5f, 6).lightLevel(s -> 4)));
    public static final Supplier<BlockEntityType<PlateauBE>> PLATEAU_BE = BES.register("plateau", () -> BlockEntityType.Builder.of(PlateauBE::new, PLATEAU.get()).build(null));
    static final DeferredItem<BlockItem> O_PLATEAU = OBJETS.registerSimpleBlockItem(PLATEAU);
    public static final DeferredBlock<TuyauBlock> TUYAU = BLOCS.register("tuyau", () -> new TuyauBlock(metal().noOcclusion().forceSolidOn()));

    /** Les machines électriques, une par genre. */
    public static final Map<Courant.Genre, DeferredBlock<ElecBlock>> ELEC = new EnumMap<>(Courant.Genre.class); static final List<DeferredItem<BlockItem>> O_ELEC = new ArrayList<>();
    static { for (var g : Courant.Genre.values()) { if (g == Courant.Genre.CADRE || g == Courant.Genre.PASSAGE || g == Courant.Genre.CHALEUR) continue;  var b = BLOCS.register(g == Courant.Genre.BATTERIE ? "bloc_batterie" : g == Courant.Genre.PORTAIL ? "pupitre" : g.name().toLowerCase(Locale.ROOT), () -> new ElecBlock(g, metal().noOcclusion().pushReaction(PushReaction.BLOCK).isRedstoneConductor((s, l, p) -> false).lightLevel(s -> !s.getValue(ElecBlock.ALLUME) ? 0 : g == Courant.Genre.LAMPE ? 15 : g == Courant.Genre.GENERATEUR ? 6 : 0))); ELEC.put(g, b); O_ELEC.add(OBJETS.registerSimpleBlockItem(b)); } }
    static final DeferredBlock<PoteauHaut> POTEAU_HAUT = BLOCS.register("poteau_haut", () -> new PoteauHaut(metal().noOcclusion().noLootTable().pushReaction(PushReaction.BLOCK).isRedstoneConductor((s, l, p) -> false)));
    public static final DeferredBlock<AnneauBlock> ANNEAU = BLOCS.register("anneau", () -> new AnneauBlock(metal().pushReaction(PushReaction.BLOCK).isRedstoneConductor((s, l, p) -> false).strength(1.5f, 6)));
    static final DeferredItem<BlockItem> O_ANNEAU = OBJETS.registerSimpleBlockItem(ANNEAU);
    public static final DeferredItem<CableItem> CABLE = OBJETS.register("cable", () -> new CableItem(new Item.Properties()));
    public static final Supplier<DataComponentType<GlobalPos>> DEBUT = COMPOSANTS.registerComponentType("debut", b -> b.persistent(GlobalPos.CODEC).networkSynchronized(GlobalPos.STREAM_CODEC));
    /** Le bion secteur d'où part le câble qu'on tire, dans son bloc (Borne). */
    public static final Supplier<DataComponentType<Integer>> DEBUT_N = COMPOSANTS.registerComponentType("debut_n", b -> b.persistent(Codec.INT).networkSynchronized(ByteBufCodecs.VAR_INT));
    public static final Supplier<BlockEntityType<ElecBE>> ELEC_BE = BES.register("elec", () -> BlockEntityType.Builder.of(ElecBE::new, ELEC.values().stream().map(DeferredBlock::get).toArray(Block[]::new)).build(null));

    public static final Supplier<BlockEntityType<CadreBE>> CADRE_BE = BES.register("cadre", () -> BlockEntityType.Builder.of(CadreBE::new, CADRE.get(), ANNEAU.get()).build(null));
    public static final Supplier<BlockEntityType<ColisBE>> COLIS_BE = BES.register("colis", () -> BlockEntityType.Builder.of(ColisBE::new, COLIS.get()).build(null));
    public static final Supplier<BlockEntityType<EtalBE>> ETAL_BE = BES.register("etal", () -> BlockEntityType.Builder.of(EtalBE::new, ETAL.get()).build(null));

    public static final Supplier<EntityType<Vaisseau>> VAISSEAU = ENTITES.register("vaisseau", () -> EntityType.Builder.<Vaisseau>of(Vaisseau::new, MobCategory.MISC).sized(3, 1.5f).noSave().noSummon().fireImmune().clientTrackingRange(10).updateInterval(20).build("vaisseau"));
    public static final Supplier<EntityType<CubionTuyau>> CUBION_TUYAU = ENTITES.register("cubion_tuyau", () -> EntityType.Builder.<CubionTuyau>of(CubionTuyau::new, MobCategory.MISC).sized(0.125f, 0.125f).fireImmune().clientTrackingRange(6).updateInterval(2).build("cubion_tuyau"));

    /** Le corps de Tic dans ce jeu : jamais sauvegardé, jamais invoqué. */ public static final Supplier<EntityType<Promeneur>> PROMENEUR = ENTITES.register("promeneur", () -> EntityType.Builder.<Promeneur>of(Promeneur::new, MobCategory.MISC).sized(.5f, .7f).eyeHeight(.5f).noSave().noSummon().fireImmune().clientTrackingRange(5).updateInterval(2).build("promeneur"));
    public static final Supplier<EntityType<Porte>> PORTE = ENTITES.register("porte", () -> EntityType.Builder.<Porte>of(Porte::new, MobCategory.MISC).sized(1.3f, 2.6f).fireImmune().clientTrackingRange(8).updateInterval(20).build("porte"));
    public static final Supplier<EntityType<Corps>> CORPS = ENTITES.register("corps", () -> EntityType.Builder.<Corps>of(Corps::new, MobCategory.CREATURE).sized(.6f, .9f).clientTrackingRange(8).build("corps"));

    /** Les objets du catalogue, dans l'ordre du fichier. */
    public static final Map<String, DeferredItem<? extends Item>> PIECES = new LinkedHashMap<>(), BIONS = new LinkedHashMap<>();
    static {
        for (var p : Catalogue.PIECES.values()) PIECES.put(p.id(), OBJETS.register(p.id(), () -> new Item(new Item.Properties()) {
            @Override public Component getName(ItemStack s) { int[] t = Ouvrage.PLAQUES.containsKey(p.id()) ? Paillasse.trous(s) : null; return Component.literal(t == null || Arrays.equals(t, Ouvrage.PLAQUES.get(p.id())) ? p.nom() : "Plaque à trous coupée, " + t[0] + " × " + t[1] + " trous"); }
        }));
        for (var b : Catalogue.BIONS.values()) BIONS.put(b.id(), OBJETS.register(b.id(), () -> new BionItem(b.id(), new Item.Properties())));
    }
    /** Toutes les pièces de tous les univers : un seul objet, l'identité est une donnée. Ajouter une pièce ne change donc jamais le mod. */
    public static final DeferredItem<BionItem> PIECE = OBJETS.register("piece", () -> new BionItem(null, new Item.Properties()));
    static final DeferredItem<BlockItem> O_ETAL = OBJETS.registerSimpleBlockItem(ETAL), O_MAGASIN = OBJETS.registerSimpleBlockItem(MAGASIN), O_TUYAU = OBJETS.registerSimpleBlockItem(TUYAU);
    public static final DeferredItem<CleItem> CLE = OBJETS.register("cle_tuyau", () -> new CleItem(new Item.Properties().stacksTo(1)));
    public static final DeferredItem<Etabli.PlanItem> PLAN = OBJETS.register("plan", () -> new Etabli.PlanItem(new Item.Properties()));
    /** Des pièces déjà à leur place, qui se posent d'un coup ; et la feuille qui dit comment en monter un (Ensemble). */
    public static final DeferredItem<EnsembleItem> ENSEMBLE = OBJETS.register("ensemble", () -> new EnsembleItem(false, new Item.Properties())), PLAN_ENSEMBLE = OBJETS.register("plan_ensemble", () -> new EnsembleItem(true, new Item.Properties()));
    public static final DeferredItem<TelephoneItem> TELEPHONE = OBJETS.register("telephone", () -> new TelephoneItem(new Item.Properties().stacksTo(1)));
    public static final DeferredItem<TabletteItem> O_PORTE = OBJETS.register("porte", () -> new TabletteItem(Acces.SIMPLE, new Item.Properties())), TABLETTE = OBJETS.register("tablette", () -> new TabletteItem(Acces.TABLETTE, new Item.Properties().stacksTo(1).fireResistant()));
    public static CreativeModeTab onglet() { return ONGLET.get(); }
    /** Ce que l'univers où l'on est a de plus que le modpack. Vide, il ne se montre pas. */
    static final Supplier<CreativeModeTab> ONGLET_UNIVERS = ONGLETS.register("univers", () -> CreativeModeTab.builder().title(Component.translatable("itemGroup.nexus.univers")).icon(() -> new ItemStack(Items.ENDER_EYE)).displayItems((p, o) -> { for (Item i : nexus.pions.Etranger.objets()) if (i != Items.AIR) o.accept(i); }).build());
    static final Supplier<CreativeModeTab> ONGLET = ONGLETS.register("nexus", () -> CreativeModeTab.builder().title(Component.literal("Nexus"))
        .icon(() -> new ItemStack(BIONS.get("bion_interface").get()))
        .displayItems((p, o) -> { for (var e : Ensembles.tous().values()) o.accept(e.objet()); o.accept(O_MAGASIN); o.accept(O_PLATEAU); o.accept(O_ETAL); BIONS.forEach((k, v) -> { if (!k.equals("cubion_tuyau")) o.accept(v); }); for (String id : Catalogue.venues().keySet()) if (!Etabli.prototype(id) && Ordi.ferme(id).equals(id)) o.accept(CadreBE.objet(id)); o.accept(O_TUYAU); o.accept(CLE); boolean bions = Catalogue.venues().values().stream().anyMatch(Catalogue.Bion::foyer); O_ELEC.forEach(x -> { if (!bions || x.get().getBlock() == ELEC.get(Courant.Genre.POTEAU).get()) o.accept(x); }); o.accept(O_ANNEAU); o.accept(CABLE); o.accept(TABLETTE); PIECES.values().forEach(o::accept); Matieres.OBJETS.forEach(o::accept); }).build());

    static void brancher(IEventBus bus) { Matieres.preparer(); for (var r : List.of(BLOCS, OBJETS, BES, ENTITES, ONGLETS, COMPOSANTS, RECETTES, CONDITIONS, GESTES)) r.register(bus); bus.addListener((net.neoforged.neoforge.event.entity.EntityAttributeCreationEvent e) -> e.put(CORPS.get(), Corps.attributs().build())); }
    public static ResourceLocation id(String s) { return ResourceLocation.fromNamespaceAndPath("nexus", s); }
    static void donner(Player j, ItemStack s) { if (!s.isEmpty() && !j.getInventory().add(s)) j.drop(s, false); }
    /** Au fond du sac d'abord : ce qu'on garde ne prend pas la place de ce qu'on tient. */
    static void ranger(Player j, ItemStack s) { var l = j.getInventory().items; for (int i = 9; i < l.size() && !s.isEmpty(); i++) if (l.get(i).isEmpty()) { l.set(i, s.copyAndClear()); j.getInventory().setChanged(); } donner(j, s); }
    private Registre() {}
}
