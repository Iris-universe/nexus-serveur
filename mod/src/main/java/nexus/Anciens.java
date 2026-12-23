package nexus;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import net.minecraft.nbt.*;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.entity.player.Player;

/**
 * Avant la 0.34, un seul univers gardait le sac et les autres notaient où il était. Ce qui était resté quelque part est récupéré, une fois :
 *   ailleurs/JOUEUR  « porte|numéro|univers » ou « sac|numéro|univers » : ce que ce monde a de lui est périmé
 *   arrives/N        arrivé, jamais ouvert → dans sa sauvegarde
 *   rendus/N         redonné, mais la réponse s'est peut-être perdue : l'autre univers le réclame par le numéro du départ
 *   partis/N         encore en route → Voyage continue de l'envoyer
 * Plus personne n'écrit ces fichiers : à retirer quand tous les mondes auront été ouverts une fois.
 */
final class Anciens {
    private static final org.slf4j.Logger JOURNAL = com.mojang.logging.LogUtils.getLogger(); private static MinecraftServer serveur; private static Path dossier;
    private interface Change { void faire(CompoundTag joueur, CompoundTag note) throws IOException; }

    static void demarrer(MinecraftServer s, Path d) throws IOException {
        serveur = s; dossier = d; for (Path p : liste("partis", ".nbt")) { CompoundTag t = Voisins.lire(Files.readAllBytes(p)); if (est(t) && !Files.exists(d.resolve("ailleurs/" + t.getUUID("joueur")))) { Files.createDirectories(d.resolve("ailleurs")); Files.writeString(d.resolve("ailleurs/" + t.getUUID("joueur")), "porte|" + t.getString("numero") + "|" + t.getCompound("vers").getString("univers")); } }
        for (Path p : liste("ailleurs", "")) {
            String[] o = Files.readString(p).split("\\|", 3); UUID u = UUID.fromString(p.getFileName().toString());
            // « sac » jamais donné (arrêt au mauvais moment) : il est resté ici
            if (o.length == 3 && (o[0].equals("porte") || Files.exists(d.resolve("rendus/" + o[1] + ".nbt")))) changer(u, (j, n) -> { if (!n.getString("nexus_parti").equals(o[1])) Passager.SAC.forEach(j::remove); n.putString("nexus_parti", o[1]); n.remove("nexus_depart"); if (o[0].equals("porte")) n.putString("nexus_ancien", o[1] + "|" + o[2]); });
            Files.delete(p); JOURNAL.info("Ancien sac de {} : il était dans {}", u, o[o.length - 1]);
        }
        for (Path p : liste("arrives", ".nbt")) { CompoundTag t = Voisins.lire(Files.readAllBytes(p)); if (est(t)) ranger(p, t); }
    }
    static boolean est(CompoundTag t) { return t.getString("genre").equals("joueur"); }
    private static List<Path> liste(String d, String fin) throws IOException { if (!Files.isDirectory(dossier.resolve(d))) return List.of(); try (var s = Files.list(dossier.resolve(d))) { return s.filter(p -> p.toString().endsWith(fin)).sorted().toList(); } }
    /** Réécrit la sauvegarde d'un joueur absent. */
    private static void changer(UUID u, Change c) throws IOException {
        Path f = Passager.sauvegarde(serveur, u); CompoundTag j = Files.exists(f) ? NbtIo.readCompressed(f, NbtAccounter.unlimitedHeap()) : new CompoundTag();
        if (j.isEmpty()) { Files.createDirectories(f.getParent()); var p = serveur.overworld().getSharedSpawnPos(); ListTag l = new ListTag(); for (double x : new double[]{p.getX() + .5, p.getY(), p.getZ() + .5}) l.add(DoubleTag.valueOf(x)); j.put("Pos", l); j.putString("Dimension", "minecraft:overworld"); }
        CompoundTag n = j.getCompound("NeoForgeData"), note = n.getCompound(Player.PERSISTED_NBT_TAG); n.put(Player.PERSISTED_NBT_TAG, note); j.put("NeoForgeData", n); c.faire(j, note); Voyage.ecrire(f, Voisins.octets(j));
    }
    /** Un sac entier rejoint la sauvegarde de son joueur ; s'il y a déjà quelque chose, il est rangé autour. */
    private static void ranger(Path p, CompoundTag t) throws IOException {
        String n = p.getFileName().toString().replace(".nbt", ""); UUID u = t.getUUID("joueur"); if (serveur.getPlayerList().getPlayer(u) != null) return; // à sa prochaine entrée
        Origine.verifier(t); Voyage.adopter(t); CompoundTag d = t.getCompound("donnees");
        changer(u, (j, note) -> {
            if (note.getString("nexus_venu").equals(n)) return; note.putString("nexus_venu", n); note.remove("nexus_depart"); String perime = t.getString("perime"); if (!perime.isEmpty() && !perime.equals(note.getString("nexus_parti"))) Passager.SAC.forEach(j::remove);
            if (j.getList("Inventory", Tag.TAG_COMPOUND).isEmpty() && j.getList("EnderItems", Tag.TAG_COMPOUND).isEmpty() && j.getInt("XpLevel") == 0) { for (String k : Passager.SAC) if (d.contains(k)) j.put(k, d.get(k)); return; }
            ListTag l = note.getList("nexus_main", Tag.TAG_COMPOUND); for (String k : List.of("Inventory", "EnderItems")) l.addAll(d.getList(k, Tag.TAG_COMPOUND)); note.put("nexus_main", l); Sac.points(j, Sac.points(j.getInt("XpLevel"), j.getFloat("XpP")) + Sac.points(d.getInt("XpLevel"), d.getFloat("XpP")));
        });
        Files.writeString(dossier.resolve("arrives/" + n + ".ok"), ""); Files.deleteIfExists(p); JOURNAL.info("Ancien sac de {} récupéré", t.getString("nom"));
    }
    /** Encore un sac d'avant, arrivé pendant que ce monde tournait ? true : sa sauvegarde a changé. */
    static boolean rattraper(UUID u) {
        boolean oui = false; try { for (Path p : liste("arrives", ".nbt")) { CompoundTag t = Voisins.lire(Files.readAllBytes(p)); if (est(t) && t.getUUID("joueur").equals(u)) { ranger(p, t); oui |= !Files.exists(p); } } } catch (IOException | RuntimeException e) { JOURNAL.error("Ancien sac de {}", u, e); } return oui;
    }
    /** `ancien` : « numéro du départ|univers ». Le numéro du retour s'en déduit, le même des deux côtés. */
    static void rendu(UUID u, String ancien) throws IOException {
        if (ancien.isEmpty()) return; String n = UUID.nameUUIDFromBytes((ancien.split("\\|")[0] + u).getBytes(StandardCharsets.UTF_8)).toString(); Path p = dossier.resolve("rendus/" + n + ".nbt"); if (!Files.exists(p)) return;
        CompoundTag t = Voisins.lire(Files.readAllBytes(p)); Path a = dossier.resolve("arrives/" + n + ".nbt"); ranger(a, t); Files.move(p, p.resolveSibling(n + ".pris"), StandardCopyOption.REPLACE_EXISTING);
    }
    private Anciens() {}
}
