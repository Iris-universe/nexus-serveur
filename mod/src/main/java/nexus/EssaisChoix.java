package nexus;

import java.util.*;
import net.minecraft.gametest.framework.*;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.server.ServerAboutToStartEvent;

/** Pendant qu'on cherche : `outils/essais.sh EssaisEspace` ne joue que ceux de cette classe, ou dont le nom contient ce mot. Sans mot, tous. */
@EventBusSubscriber(modid = "nexus")
final class EssaisChoix {
    @SubscribeEvent static void choisir(ServerAboutToStartEvent e) throws ReflectiveOperationException {
        String m = System.getProperty("nexus.essais", ""); if (m.isEmpty() || !(e.getServer() instanceof GameTestServer g)) return; var f = GameTestServer.class.getDeclaredField("testFunctions"); f.setAccessible(true);
        @SuppressWarnings("unchecked") var l = (Collection<TestFunction>) f.get(g); Set<String> noms = new HashSet<>(); try { for (var x : Class.forName("nexus." + m).getDeclaredMethods()) if (x.isAnnotationPresent(GameTest.class)) noms.add(x.getName().toLowerCase(Locale.ROOT)); } catch (ClassNotFoundException x) { noms.add(m.toLowerCase(Locale.ROOT)); }
        l.removeIf(t -> noms.stream().noneMatch(t.testName().toLowerCase(Locale.ROOT)::contains)); if (l.isEmpty()) throw new IllegalStateException("aucun essai : " + m);
    }
}
