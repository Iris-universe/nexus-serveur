package nexus;

import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.*;
import net.minecraft.gametest.framework.*;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.*;
import net.minecraft.world.item.crafting.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.common.Tags;
import net.neoforged.neoforge.gametest.*;

/** Les minerais du nexus : ce qui tombe, ce qui se fond, ce qu'on en fait, et qu'ils sont bien sous terre. */
@GameTestHolder("nexus")
@PrefixGameTestTemplate(false)
public class EssaisMatieres {
    private static Block bloc(String n) { return BuiltInRegistries.BLOCK.get(Registre.id(n)); }
    private static Item objet(String n) { return BuiltInRegistries.ITEM.get(Registre.id(n)); }
    @GameTest(template = "vide") public static void un_minerai_donne_son_brut_a_la_pioche_et_a_la_foreuse(GameTestHelper h) {
        var l = h.getLevel(); BlockPos p = h.absolutePos(new BlockPos(1, 1, 1)); for (String k : Matieres.NOMS) for (String s : List.of("", "_profond")) {
            BlockState b = bloc("minerai_" + k + s).defaultBlockState(); h.assertTrue(!b.isAir() && b.is(Tags.Blocks.ORES), k + s + " : pas un minerai pour la foreuse de galerie"); ItemStack fer = new ItemStack(Items.IRON_PICKAXE); h.assertTrue(fer.isCorrectToolForDrops(b) && !new ItemStack(Items.WOODEN_PICKAXE).isCorrectToolForDrops(b), k + s + " : mauvais outil");
            var t = Block.getDrops(b, l, p, null, null, fer); h.assertTrue(t.size() == 1 && t.getFirst().is(objet(k + "_brut")), k + s + " : " + t);
            l.setBlockAndUpdate(p, b); var butin = new ArrayList<ItemStack>(); h.assertTrue(Foreuse.casser(l, p, b, new Foreuse.Foret(Items.IRON_PICKAXE, 2), butin) == 0 && butin.size() == 1 && butin.getFirst().is(objet(k + "_brut")), "foreuse : " + butin);
        } h.succeed();
    }
    @GameTest(template = "vide") public static void tout_se_fond_et_sert(GameTestHelper h) {
        var l = h.getLevel(); var r = l.getRecipeManager(); for (String k : Matieres.NOMS) for (String n : List.of(k + "_brut", "minerai_" + k, "minerai_" + k + "_profond")) { h.assertTrue(Convoi.lingot(l, new ItemStack(objet(n))).is(objet("lingot_" + k)), n + " ne se fond pas dans la face four"); }
        for (Item i : List.of(Items.SAND, Items.QUARTZ)) { var x = r.getRecipeFor(RecipeType.BLASTING, new SingleRecipeInput(new ItemStack(i)), l); h.assertTrue(x.isPresent() && x.get().value().getResultItem(l.registryAccess()).is(objet("silicium")), i + " : pas de silicium"); }
        for (String n : List.of("aimant", "batterie", "xiao_c3", "xiao_s3", "pico", "esp32", "led", "pogo")) { var x = r.byKey(Registre.id("matiere_" + n)); h.assertTrue(x.isPresent() && x.get().value().getResultItem(l.registryAccess()).is(Registre.PIECES.get(n).get()), n + " : pas de recette"); for (Ingredient g : x.get().value().getIngredients()) h.assertTrue(g.getItems().length > 0 && !g.getItems()[0].is(Items.BARRIER), n + " : une étiquette est vide"); }
        // l'étain d'un autre mod vaut le nôtre : rien ne demande notre lingot par son nom
        for (var x : r.getRecipes()) if (x.id().getNamespace().equals("nexus") && x.id().getPath().startsWith("matiere_")) for (Ingredient g : x.value().getIngredients()) for (var v : g.getValues()) if (v instanceof Ingredient.ItemValue i) h.assertTrue(!BuiltInRegistries.ITEM.getKey(i.item().getItem()).getPath().startsWith("lingot_"), x.id() + " : par le nom"); h.succeed();
    }
    @GameTest(template = "vide") public static void ils_sont_sous_chaque_terre_du_monde(GameTestHelper h) {
        var a = h.getLevel().registryAccess(); var place = a.registryOrThrow(Registries.PLACED_FEATURE); var plaine = a.registryOrThrow(Registries.BIOME).get(ResourceLocation.withDefaultNamespace("plains")); Set<ResourceLocation> la = new HashSet<>(); plaine.getGenerationSettings().features().forEach(s -> s.forEach(x -> x.unwrapKey().ifPresent(k -> la.add(k.location()))));
        for (String k : Matieres.NOMS) h.assertTrue(place.containsKey(Registre.id("minerai_" + k)) && la.contains(Registre.id("minerai_" + k)), k + " : pas dans les plaines");
        var enfer = a.registryOrThrow(Registries.BIOME).get(ResourceLocation.withDefaultNamespace("nether_wastes")); enfer.getGenerationSettings().features().forEach(s -> s.forEach(x -> x.unwrapKey().ifPresent(k -> h.assertTrue(!k.location().getPath().startsWith("minerai_"), "dans le Nether")))); h.succeed();
    }
}
