package nexus.pions;

import net.minecraft.server.level.*;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.player.Player;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.living.LivingFallEvent;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.event.tick.EntityTickEvent;

/** Ce que la pesanteur d'un univers (Regles) change aux chutes, et les mondes qui se rencontrent. */
final class Pesees {
    private static final String PASSE = "nexus_passe";
    private static Regles.Rencontre la(Entity e) { return e.level().isClientSide || Regles.SERVEUR.rencontres.isEmpty() ? null : Regles.SERVEUR.rencontre(e.level().dimension().location().toString()); }
    static void brancher(IEventBus jeu) {
        // arrivé d'en face : la première chute ne blesse pas. On n'a pas choisi la hauteur d'où on tombe quand le monde se retourne
        jeu.addListener((EntityJoinLevelEvent e) -> { if (e.loadedFromDisk() || !(e.getEntity() instanceof LivingEntity v)) return; var r = la(v); if (r != null && r.plan() - v.getEyeY() < 4) { v.getPersistentData().putBoolean(PASSE, true); v.resetFallDistance(); } });
        jeu.addListener((LivingFallEvent e) -> { if (Regles.de(e.getEntity().level()).colonnes(e.getEntity()) < 1) { e.setCanceled(true); return; } var t = e.getEntity().getPersistentData(); if (!t.contains(PASSE)) return; t.remove(PASSE); if (la(e.getEntity()) != null) e.setCanceled(true); });
        // posé sans choc (dans l'eau, sur une pente au ras du plan, en volant) : la grâce est finie
        jeu.addListener((EntityTickEvent.Post e) -> { if (e.getEntity() instanceof LivingEntity v && !v.level().isClientSide && v.tickCount % 10 == 0 && v.getPersistentData().contains(PASSE) && (v.onGround() || v.isInWater() || v instanceof Player j && j.getAbilities().flying)) v.getPersistentData().remove(PASSE); });
        jeu.addListener((ServerStartedEvent e) -> relier(e.getServer()));
    }
    /** Immersive Portals dessine le monde d'en face, le charge et redresse la caméra. Sans lui, les deux mondes existent, sans se voir. */
    static void relier(net.minecraft.server.MinecraftServer s) { if (net.neoforged.fml.ModList.get().isLoaded("immersive_portals_core")) Rencontres.poser(s); else if (!Regles.SERVEUR.rencontres.isEmpty()) Etranger.LOG.warn("Des mondes devraient se rencontrer : il manque Immersive Portals"); }
    private Pesees() {}
}
