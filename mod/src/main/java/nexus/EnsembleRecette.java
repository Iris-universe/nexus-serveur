package nexus;

import java.util.*;
import net.minecraft.core.HolderLookup;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.*;
import net.minecraft.world.level.Level;

/** Toutes les pièces d'un ensemble de l'univers, à l'établi du jeu, donnent l'ensemble (neuf cases au plus ; au-delà : son plan, ou le magasin). */
public final class EnsembleRecette extends CustomRecipe {
    public EnsembleRecette(CraftingBookCategory c) { super(c); }
    private static Ensemble trouver(CraftingInput g) {
        Map<String, Integer> m = new HashMap<>(); for (ItemStack s : g.items()) if (!s.isEmpty()) { String k = Ensemble.cle(s); if (k == null) return null; m.merge(k, 1, Integer::sum); } if (m.isEmpty()) return null;
        for (var d : Ensembles.tous().values()) { Ensemble e = d.ensemble(); if (e != null && e.materiaux().equals(m)) return e; } return null;
    }
    @Override public boolean matches(CraftingInput g, Level l) { return !l.isClientSide && trouver(g) != null; }
    @Override public ItemStack assemble(CraftingInput g, HolderLookup.Provider r) { Ensemble e = trouver(g); return e == null ? ItemStack.EMPTY : e.assembler(g.items().stream().filter(s -> !s.isEmpty()).map(s -> s.copyWithCount(1)).toList()); }
    @Override public boolean canCraftInDimensions(int l, int h) { return l * h >= 2; }
    @Override public RecipeSerializer<?> getSerializer() { return Registre.ENSEMBLE_RECETTE.get(); }
}
