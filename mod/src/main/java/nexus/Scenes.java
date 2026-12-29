package nexus;

import java.util.*;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.DamageTypeTags;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.util.TriState;
import net.neoforged.neoforge.event.entity.living.*;
import net.neoforged.neoforge.event.entity.player.*;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * Les univers qui ne sont pas des Minecraft (docs/SCENE.md), vus de ce serveur : une porte dit au jeu du joueur où est la scène, et il s'y relie tout seul.
 * Pendant qu'il y est, son corps reste au bord de la porte : personne ne le voit, rien ne l'atteint, et rien de son sac ne passe : au plus une description, si l'hôte l'a voulu (Bagage).
 */
final class Scenes {
    static final String CAPACITE = "scene@1";
    private static final Map<UUID, Integer> AILLEURS = new HashMap<>();
    /** « entrée|porte » : où le jeu se relie et par quelle porte de cet univers il arrive ; vide si c'est un Minecraft. */
    static String entree(Adresse a) { if (a.ici()) return ""; Voisins.Voisin v = Voisins.voisin(a.univers()); if (v == null || !v.scene || v.entree.isEmpty()) return ""; return v.entree + "|" + a.dimension().substring(a.dimension().indexOf(':') + 1); }
    static boolean est(Adresse a) { Voisins.Voisin v = a.ici() ? null : Voisins.voisin(a.univers()); return v != null && v.scene; }
    static boolean parti(UUID j) { return AILLEURS.containsKey(j); }

    /** Son jeu vient de passer la porte, ou d'en revenir. Il ne dit que ça : ce qu'il fait là-bas ne regarde que l'autre univers. */
    static void franchir(ServerPlayer j, Reseau.Seuils f) {
        if (!f.dedans()) { Couloirs.ramener(j, "à sa demande"); revenir(j); return; }
        if (!(j.level().getEntity(f.porte()) instanceof Porte p) || p.scene().isEmpty() || !p.ouverte() || p.distanceToSqr(j) > 100 || !j.isAlive() || j.isSpectator()) { PacketDistributor.sendToPlayer(j, new Reseau.Seuils(f.porte(), false)); return; }
        if (AILLEURS.put(j.getUUID(), f.porte()) == null) { j.stopRiding(); j.stopUsingItem(); Bagage.franchir(j); dire(j); Failles.est(j, p.vers()); if (!p.couloir().isEmpty()) Couloirs.entrer(j, p); }
    }
    static void sortir(ServerPlayer j) { revenir(j); }
    private static void revenir(ServerPlayer j) { if (AILLEURS.remove(j.getUUID()) != null) { dire(j); Failles.est(j, null); } }
    private static void dire(ServerPlayer j) { for (ServerPlayer x : j.server.getPlayerList().getPlayers()) montrer(x); }
    private static void montrer(ServerPlayer x) { if (x.connection.hasChannel(Reseau.Absents.T)) PacketDistributor.sendToPlayer(x, new Reseau.Absents(AILLEURS.keySet().stream().limit(256).toList())); }

    static void brancher(IEventBus jeu) {
        jeu.addListener((LivingIncomingDamageEvent e) -> { if (parti(e.getEntity().getUUID()) && !e.getSource().is(DamageTypeTags.BYPASSES_INVULNERABILITY)) e.setCanceled(true); });
        jeu.addListener((LivingChangeTargetEvent e) -> { if (e.getNewAboutToBeSetTarget() != null && parti(e.getNewAboutToBeSetTarget().getUUID())) e.setCanceled(true); });
        jeu.addListener((ItemEntityPickupEvent.Pre e) -> { if (parti(e.getPlayer().getUUID())) e.setCanPickup(TriState.FALSE); });
        jeu.addListener((PlayerXpEvent.PickupXp e) -> { if (parti(e.getEntity().getUUID())) e.setCanceled(true); });
        jeu.addListener((PlayerTickEvent.Post e) -> { if (e.getEntity() instanceof ServerPlayer j && j.tickCount % 100 == 0 && parti(j.getUUID())) j.resetLastActionTime(); });
        jeu.addListener((PlayerEvent.PlayerLoggedInEvent e) -> { if (e.getEntity() instanceof ServerPlayer j && !AILLEURS.isEmpty()) montrer(j); });
        jeu.addListener((PlayerEvent.PlayerLoggedOutEvent e) -> { if (e.getEntity() instanceof ServerPlayer j) { revenir(j); Preparation.partir(j); } });
        jeu.addListener((PlayerEvent.PlayerChangedDimensionEvent e) -> { if (e.getEntity() instanceof ServerPlayer j && !Couloirs.tenu(j)) revenir(j); });
        jeu.addListener((PlayerEvent.PlayerRespawnEvent e) -> { if (e.getEntity() instanceof ServerPlayer j) revenir(j); });
        jeu.addListener((net.neoforged.neoforge.event.server.ServerStoppedEvent e) -> { AILLEURS.clear(); Preparation.vider(); Failles.vider(); });
    }
    private Scenes() {}
}
