package nexus;

import net.minecraft.core.HolderLookup;
import net.minecraft.core.NonNullList;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.item.*;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.crafting.*;
import net.minecraft.world.level.Level;

/** Un circuit dessiné et brasé remplace, dans les recettes de montage, l'électronique faite des mêmes composants. Le bion s'en souvient : le dessouder rend le circuit. */
public final class CarteRecette extends CustomRecipe {
    public CarteRecette(CraftingBookCategory c) { super(c); }
    /** La même grille, avec l'électronique du catalogue à la place ; null : pas un seul circuit dedans. */
    private static CraftingInput traduire(CraftingInput g) {
        int ou = -1; for (int i = 0; i < g.size(); i++) if (Circuit.brasee(g.getItem(i).getOrDefault(Registre.ID_PIECE.get(), ""))) { if (ou >= 0) return null; ou = i; } if (ou < 0) return null; var ids = Electronique.dans(g.getItem(ou)); return ids.isEmpty() ? null : avec(g, ou, ids);
    }
    private static CraftingInput avec(CraftingInput g, int ou, java.util.List<String> ids) {
        NonNullList<ItemStack> l = NonNullList.withSize(g.size(), ItemStack.EMPTY); for (int i = 0; i < l.size(); i++) l.set(i, i == ou ? CadreBE.objet(Electronique.id(ids)) : g.getItem(i)); return CraftingInput.of(g.width(), g.height(), l);
    }
    private static java.util.Optional<RecipeHolder<CraftingRecipe>> vraie(CraftingInput g, Level l) { return l.getRecipeManager().getRecipeFor(RecipeType.CRAFTING, g, l); }
    /** La grille qui donne un bion. Un circuit câblé à la main peut porter ses passifs, sa batterie ou ses connecteurs en plus : la recette n'a pas à les nommer. */
    private static CraftingInput bonne(CraftingInput g, Level l) {
        var t = traduire(g); if (t == null || vraie(t, l).isPresent()) return t; for (int i = 0; i < g.size(); i++) if (Ouvrage.de(g.getItem(i).getOrDefault(Registre.ID_PIECE.get(), "")) instanceof Ouvrage w) for (var ids : java.util.List.of(w.ids(), w.utiles().stream().filter(k -> !java.util.Set.of("connecteur", "pogo", "batterie").contains(k)).toList())) { var q = ids.isEmpty() ? null : avec(g, i, ids); if (q != null && vraie(q, l).isPresent()) return q; } return null;
    }
    @Override public boolean matches(CraftingInput g, Level l) { return !l.isClientSide && bonne(g, l) instanceof CraftingInput t && vraie(t, l).isPresent(); }
    @Override public ItemStack assemble(CraftingInput g, HolderLookup.Provider r) {
        var t = Univers.serveur() == null ? null : bonne(g, Univers.serveur().overworld()); if (t == null) return ItemStack.EMPTY; ItemStack s = vraie(t, Univers.serveur().overworld()).map(x -> x.value().assemble(t, r)).orElse(ItemStack.EMPTY); if (s.isEmpty()) return s;
        for (int i = 0; i < g.size(); i++) { String k = g.getItem(i).getOrDefault(Registre.ID_PIECE.get(), ""); if (Circuit.brasee(k)) noter(s, k); } return s;
    }
    static void noter(ItemStack s, String circuit) { CompoundTag t = Paquet.de(s).copyTag(), r = t.getCompound("r"); r.putString("circuit", circuit); t.put("r", r); s.set(Registre.DONNEES.get(), CustomData.of(t)); }
    @Override public boolean canCraftInDimensions(int l, int h) { return l * h >= 2; }
    @Override public RecipeSerializer<?> getSerializer() { return Registre.CARTE_RECETTE.get(); }
}
