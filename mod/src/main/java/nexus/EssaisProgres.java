package nexus;

import java.util.List;
import net.minecraft.gametest.framework.*;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.neoforged.neoforge.gametest.*;

/** Les progrès : ils se lisent, se suivent, et un geste du mod les donne une fois. */
@GameTestHolder("nexus")
@PrefixGameTestTemplate(false)
public class EssaisProgres {
    @SuppressWarnings("removal")
    @GameTest(template = "vide") public static void un_geste_donne_son_progres(GameTestHelper h) {
        ServerPlayer j = h.makeMockServerPlayerInLevel(); j.setGameMode(GameType.SURVIVAL); var tous = h.getLevel().getServer().getAdvancements();
        for (String n : List.of("nexus", "magasin", "colis", "bion", "aimanter")) h.assertTrue(tous.get(Registre.id(n)) != null, "progrès illisible : " + n);
        java.util.function.Predicate<String> fait = n -> j.getAdvancements().getOrStartProgress(tous.get(Registre.id(n))).isDone();
        h.assertTrue(!fait.test("colis") && !fait.test("aimanter"), "donnés d'avance");
        Progres.fait(j, "commander"); h.assertTrue(fait.test("colis") && !fait.test("aimanter"), "commander ne donne pas le sien, ou en donne un autre");
        j.getInventory().add(new ItemStack(Registre.BIONS.get("bion_lumiere").get())); j.inventoryMenu.broadcastChanges(); net.minecraft.advancements.CriteriaTriggers.INVENTORY_CHANGED.trigger(j, j.getInventory(), j.getInventory().getItem(0));
        h.assertTrue(fait.test("bion"), "un bion en main ne compte pas"); j.server.getPlayerList().remove(j); h.succeed();
    }
}
