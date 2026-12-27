package nexus.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.level.Level;
import net.neoforged.bus.api.*;
import net.neoforged.neoforge.client.event.MovementInputUpdateEvent;
import nexus.pions.Regles;

/**
 * Deux mondes qui se rencontrent en haut (Regles.rencontres) : dans chacun, monter mène au plan. Qui le passe en tenant « saut » remontait donc aussitôt vers lui, et le monde se retournait dix fois par seconde.
 * La touche qui a fait passer ne ramène pas : il faut la relâcher d'abord. Vaut aussi pour une monture.
 */
final class Plans {
    private static Level avant; private static boolean retenue;
    static void brancher(IEventBus jeu) { jeu.addListener(EventPriority.LOWEST, (MovementInputUpdateEvent e) -> { if (e.getEntity() == Minecraft.getInstance().player && e.getEntity() instanceof LocalPlayer j) retenir(j, e.getInput()); }); }
    private static void retenir(LocalPlayer j, net.minecraft.client.player.Input i) {
        Level l = j.level(); if (l != avant) { retenue = avant != null && i.jumping && seRencontrent(avant, l); avant = l; } if (!i.jumping) retenue = false; else if (retenue) i.jumping = false;
    }
    private static boolean seRencontrent(Level a, Level b) { var r = Regles.de(b).rencontre(nom(b)); return r != null && a.dimension() != b.dimension() && r.est(nom(a)); }
    private static String nom(Level l) { return l.dimension().location().toString(); }
    private Plans() {}
}
