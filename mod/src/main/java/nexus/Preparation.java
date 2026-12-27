package nexus;

import java.util.*;
import net.minecraft.server.level.*;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * « Prépare cette destination » / « prêt » : la même demande pour toutes les sortes d'univers, avant même que la porte s'ouvre.
 * Celui qui prépare redit `viser` au moins toutes les 5 s (un portail qui charge, une porte déjà ouverte) ; le jeu de chaque joueur proche charge tout seul et dit où il en est.
 * Une nouvelle sorte d'univers (un monde Bedrock…) se branche ici, sans toucher aux portes.
 */
final class Preparation {
    private record Cle(UUID joueur, String entree) {}
    private record Point(float f, long vu) {}
    private static final Map<Cle, Point> POINTS = new HashMap<>();
    /** Les joueurs à moins de `rayon` commencent à charger cette destination. */
    static void viser(ServerLevel l, Vec3 ou, double rayon, Adresse vers) {
        viser(l.players().stream().filter(j -> j.position().distanceToSqr(ou) < rayon * rayon).toList(), vers);
    }
    /** Les mêmes, choisis autrement : ceux qui voient cette porte par une autre. */
    static void viser(List<ServerPlayer> qui, Adresse vers) {
        String e = Scenes.entree(vers); if (e.isEmpty()) return;
        for (ServerPlayer j : qui) if (j.connection.hasChannel(Reseau.Viser.T)) PacketDistributor.sendToPlayer(j, new Reseau.Viser(e));
    }
    /** De 0 à 1. Un monde Minecraft se prépare déjà par la vue de sa porte (Miroir, Approche) : rien à attendre ici. */
    static float avance(ServerPlayer j, Adresse vers) { String e = Scenes.entree(vers); if (e.isEmpty()) return 1; Point p = POINTS.get(new Cle(j.getUUID(), e)); return p == null ? 0 : p.f; }
    /** Tous ceux qui sont près peuvent passer sans attendre. */
    static boolean prete(ServerLevel l, Vec3 ou, double rayon, Adresse vers) { for (ServerPlayer j : l.players()) if (j.position().distanceToSqr(ou) < rayon * rayon && avance(j, vers) < 1) return false; return true; }
    static void dit(ServerPlayer j, Reseau.Avance a) { long t = System.currentTimeMillis(); if (POINTS.size() > 512) POINTS.values().removeIf(p -> t - p.vu > 600_000); if (POINTS.size() < 4096) POINTS.put(new Cle(j.getUUID(), a.entree()), new Point(Math.clamp(a.pour() / 100f, 0, 1), t)); }
    static void partir(ServerPlayer j) { POINTS.keySet().removeIf(k -> k.joueur.equals(j.getUUID())); }
    static void vider() { POINTS.clear(); }
    private Preparation() {}
}
