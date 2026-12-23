package nexus.client;

import java.util.*;
import mezz.jei.api.*;
import mezz.jei.api.constants.VanillaTypes;
import mezz.jei.api.gui.builder.IRecipeLayoutBuilder;
import mezz.jei.api.ingredients.subtypes.*;
import mezz.jei.api.recipe.*;
import mezz.jei.api.recipe.category.AbstractRecipeCategory;
import mezz.jei.api.registration.*;
import mezz.jei.api.runtime.IJeiRuntime;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.*;
import nexus.*;

/** JEI, s'il est là : chaque pièce d'univers y est un objet à part, et chaque ensemble montre de quoi il est fait. Rien d'autre du mod ne doit nommer cette classe sans vérifier que JEI est chargé. */
@JeiPlugin
public final class Jei implements IModPlugin {
    private static final RecipeType<Ensembles.Def> ENSEMBLE = RecipeType.create("nexus", "ensemble", Ensembles.Def.class);
    private static IJeiRuntime runtime; private static List<Ensembles.Def> montres = List.of(); private static final Set<String> AJOUTES = new HashSet<>();
    @Override public ResourceLocation getPluginUid() { return Registre.id("jei"); }
    private record Sorte(java.util.function.Function<ItemStack, Object> f) implements ISubtypeInterpreter<ItemStack> { @Override public Object getSubtypeData(ItemStack s, UidContext c) { return f.apply(s); } @Override public String getLegacyStringSubtypeInfo(ItemStack s, UidContext c) { return String.valueOf(f.apply(s)); } }
    @Override public void registerItemSubtypes(ISubtypeRegistration r) { r.registerSubtypeInterpreter(Registre.PIECE.get(), new Sorte(s -> s.get(Registre.ID_PIECE.get()))); r.registerSubtypeInterpreter(Registre.ENSEMBLE.get(), new Sorte(Paquet::de)); r.registerSubtypeInterpreter(Registre.PLAN_ENSEMBLE.get(), new Sorte(Paquet::de)); }
    @Override public void registerCategories(IRecipeCategoryRegistration r) { r.addRecipeCategories(new Categorie(r)); }
    @Override public void onRuntimeAvailable(IJeiRuntime r) { runtime = r; montres = List.of(); AJOUTES.clear(); recus(); }
    @Override public void onRuntimeUnavailable() { runtime = null; }
    /** Les pièces et les ensembles arrivent après l'entrée dans le monde, quand JEI est déjà prêt : on les lui donne là. */
    static void recus() {
        if (runtime == null) return; var m = runtime.getIngredientManager(); Set<String> la = new HashSet<>(AJOUTES); for (ItemStack s : m.getAllItemStacks()) if (s.is(Registre.PIECE.get())) la.add(s.getOrDefault(Registre.ID_PIECE.get(), "")); else if (s.is(Registre.ENSEMBLE.get())) la.add("=" + Paquet.de(s).hashCode());
        List<ItemStack> l = new ArrayList<>(); for (var d : Ensembles.tous().values()) if (la.add("=" + Paquet.de(d.objet()).hashCode())) l.add(d.objet()); for (String k : Catalogue.venues().keySet()) if (!k.startsWith("nexus:") && !k.contains(":plan-") && !k.contains(":circuit-") && la.add(k)) { ItemStack s = CadreBE.objet(k); if (!s.isEmpty()) l.add(s); }
        AJOUTES.addAll(la); if (!l.isEmpty()) m.addIngredientsAtRuntime(VanillaTypes.ITEM_STACK, l);
        var n = List.copyOf(Ensembles.tous().values()); if (n.equals(montres)) return; if (!montres.isEmpty()) runtime.getRecipeManager().hideRecipes(ENSEMBLE, montres); montres = n; if (!n.isEmpty()) runtime.getRecipeManager().addRecipes(ENSEMBLE, n);
    }
    private static final class Categorie extends AbstractRecipeCategory<Ensembles.Def> {
        Categorie(IRecipeCategoryRegistration r) { super(ENSEMBLE, Component.literal("Ensemble"), r.getJeiHelpers().getGuiHelper().createDrawableItemStack(new ItemStack(Registre.PLAN_ENSEMBLE.get())), 166, 76); }
        @Override public void setRecipe(IRecipeLayoutBuilder b, Ensembles.Def d, IFocusGroup f) {
            Ensemble e = d.ensemble(); if (e == null) return; int i = 0; for (var x : e.materiaux().entrySet()) { ItemStack s = CadreBE.objet(x.getKey()); s.setCount(x.getValue()); b.addInputSlot(1 + i % 7 * 18, 3 + i / 7 * 18).setStandardSlotBackground().addItemStack(s); i++; } b.addOutputSlot(145, 21).setStandardSlotBackground().addItemStack(d.objet());
        }
    }
}
