package nexus;

import java.util.Optional;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.players.PlayerList;

/**
 * Passer d'une machine à l'autre sans écran, côté commun. Le jeu du joueur (client/Bascule) se connecte à l'autre serveur dès qu'il approche d'une porte,
 * et s'arrête juste avant d'y entrer (Reseau.Attente) : il n'y est pas, personne ne le voit. Son sac parti et reçu, il dit Reseau.Franchir, et n'a plus qu'à naître là-bas.
 */
public final class Seuil {
    /** Son monde solo, quand il est ailleurs : il tourne toujours, et se ferme quand il quitte le jeu. */
    public static volatile MinecraftServer derriere;
    /** Son monde solo, tombé pendant qu'il en partait. */
    public static volatile MinecraftServer tombe;
    /** Son jeu construit l'autre monde à côté de celui qu'il joue : ce qu'il lit en ce moment n'est pas encore là où il est. `chezLui` : celui qu'il joue est son monde solo. */
    public static volatile boolean prepare, chezLui;
    /** Un monde solo tourne dans ce programme pendant qu'on lit les messages d'un autre : les listes communes sont à lui. */
    public static boolean partage() { return derriere != null || prepare && chezLui; }
    public static Optional<CompoundTag> situer(PlayerList l, ServerPlayer j, Optional<CompoundTag> o) { return Passager.situer(l, j, o); }
    public static void avantSauver(ServerPlayer j) { Passager.avantSauver(j); }
    public static void adieu(ServerPlayer j) { Passager.adieu(j); }
    /** Le sac que son jeu a sur lui, et le nouveau que l'univers lui donne. */
    public static byte[] poche(java.util.UUID u) { return Sac.poche(u); }
    public static void ranger(java.util.UUID u, byte[] b) { Sac.ranger(u, b); }
    /** Pour les essais : un monde solo n'a pas de console, il lit ses commandes dans un fichier. */
    static void essai(MinecraftServer s) {
        if (System.getProperty("nexus.essai.voyage") == null || s.isDedicatedServer()) return; var f = java.nio.file.Path.of("commandes.txt"); if (!java.nio.file.Files.exists(f)) return;
        try { var l = java.nio.file.Files.readAllLines(f); java.nio.file.Files.delete(f); for (String c : l) if (c.equals("stop")) s.halt(false); else s.getCommands().performPrefixedCommand(s.createCommandSourceStack(), c); } catch (java.io.IOException e) { /* au prochain tour */ }
    }
    private Seuil() {}
}
