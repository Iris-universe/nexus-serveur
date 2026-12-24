package nexus;

import java.util.*;
import net.minecraft.util.valueproviders.UniformInt;
import net.minecraft.world.item.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;
import net.neoforged.neoforge.registries.*;

/**
 * Ce que le nexus ajoute sous terre : l'étain (la soudure), le lithium (les batteries), le néodyme (les aimants) ; et le silicium des puces, qui se fond. Tout le reste est en données, écrit par outils/minerais.py :
 * où ils sont, ce qu'ils donnent, ce qu'on en fait. Partout les étiquettes communes (`c:ingots/tin`…) : l'étain d'un autre mod vaut le nôtre.
 */
final class Matieres {
    static final List<String> NOMS = List.of("etain", "lithium", "neodyme"); static final List<DeferredItem<? extends Item>> OBJETS = new ArrayList<>();
    static {
        for (String k : NOMS) {
            for (boolean profond : new boolean[]{false, true}) { DeferredBlock<Block> b = Registre.BLOCS.register("minerai_" + k + (profond ? "_profond" : ""), () -> new DropExperienceBlock(UniformInt.of(0, k.equals("etain") ? 0 : 2), BlockBehaviour.Properties.of().mapColor(profond ? MapColor.DEEPSLATE : MapColor.STONE).requiresCorrectToolForDrops().strength(profond ? 4.5f : 3, 3).sound(profond ? SoundType.DEEPSLATE : SoundType.STONE))); OBJETS.add(Registre.OBJETS.registerSimpleBlockItem(b)); }
            OBJETS.add(Registre.OBJETS.registerSimpleItem(k + "_brut")); OBJETS.add(Registre.OBJETS.registerSimpleItem("lingot_" + k));
        }
        OBJETS.add(Registre.OBJETS.registerSimpleItem("silicium"));
    }
    static void preparer() {}
    private Matieres() {}
}
