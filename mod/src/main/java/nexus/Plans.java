package nexus;

import com.google.gson.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.storage.LevelResource;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * Les bions inventés que ce monde connaît : un fichier par plan fabriqué, jamais réécrit. Son nom vient de son contenu : changer un plan en fait un autre,
 * et ceux déjà fabriqués restent comme ils sont.
 */
final class Plans {
    /** Ce que l'univers permet (« plans » dans univers.json). venus : les bions inventés ailleurs marchent ici aussi. */
    record Regle(String fabriquer, boolean venus, int max, int parJoueur) {
        static final Regle BASE = new Regle("tous", true, 2000, 200);
        static Regle lire(JsonObject u) {
            if (!u.has("plans")) return BASE; JsonObject o = u.getAsJsonObject("plans"); String f = Univers.texte(o, "fabriquer", "tous"); if (!Set.of("tous", "admins", "personne").contains(f)) throw new IllegalStateException("plans : fabriquer = tous, admins ou personne");
            return new Regle(f, !o.has("venus") || o.get("venus").getAsBoolean(), (int) Math.abs(Univers.nombre(o, "max", BASE.max, 3000)), (int) Math.abs(Univers.nombre(o, "par-joueur", BASE.parJoueur, 3000)));
        }
    }
    static Regle regle = Regle.BASE;
    private static Path dossier;

    static boolean est(Univers.Def d) { return d.brut().has("plan"); }
    static void demarrer(MinecraftServer s, Map<String, Univers.Def> connues) {
        dossier = s.getWorldPath(LevelResource.ROOT).resolve("data/nexus_plans"); if (!Files.isDirectory(dossier)) return;
        try (var l = Files.list(dossier)) {
            for (Path p : l.filter(x -> x.toString().endsWith(".json")).sorted().toList()) try { JsonObject o = JsonParser.parseString(Files.readString(p)).getAsJsonObject(); String k = o.get("id").getAsString(); connues.put(k, Univers.def(k, o)); }
                catch (IOException | RuntimeException e) { com.mojang.logging.LogUtils.getLogger().error("Plan illisible, laissé de côté : {}", p, e); }
        } catch (IOException e) { throw new UncheckedIOException(e); }
    }
    static Path fichier(String k) { return dossier.resolve(k.replace(':', '.') + ".json"); }
    static void ecrire(String k, Univers.Def d) {
        if (dossier == null) return; JsonObject o = new JsonObject(); o.addProperty("id", k); String q = est(d) ? "plan" : Electronique.est(d) ? "electronique" : Trace.est(d) ? "trace" : Ouvrage.est(d) ? "libre" : "modele"; o.add(q, d.brut().get(q));
        try { Files.createDirectories(dossier); Path p = fichier(k), t = dossier.resolve("ecriture.tmp"); if (Files.exists(p)) return; Files.write(t, o.toString().getBytes(StandardCharsets.UTF_8)); Files.move(t, p, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE); } catch (IOException e) { throw new UncheckedIOException(e); }
    }
    /** Marche-t-il ici ? Ceux d'ici toujours, ceux d'ailleurs si l'univers le veut. */
    static boolean ici(String k) { return k.startsWith(espace() + ":") || regle.venus; }
    static String espace() { return Univers.id().isEmpty() ? "monde" : Univers.id(); }
    static String nom(Plan p) { return espace() + ":plan-" + p.empreinte(); }
    /** Fait de ce plan une pièce de ce monde. Rend son nom complet, le même si on l'a déjà. */
    static String inscrire(Plan p, boolean prototype) {
        String k = espace() + (prototype ? Etabli.ESSAI : ":plan-") + p.empreinte(); if (Univers.connue(k) != null) return k;
        JsonObject o = new JsonObject(); o.add("plan", p.json()); var d = Univers.def(k, o); Univers.apprendre(k, d); if (!prototype) ecrire(k, d); dire(k, d); return k;
    }
    /** Les jeux connectés l'apprennent. */
    static void dire(String k, Univers.Def d) {
        Reseau.PieceNeuve n = new Reseau.PieceNeuve(Univers.vue(k), d.boites()); for (var j : Univers.serveur().getPlayerList().getPlayers()) if (j.connection.hasChannel(Reseau.PieceNeuve.T)) PacketDistributor.sendToPlayer(j, n);
    }
    /** Ce joueur, ou ce monde, en a-t-il déjà trop ? */
    static String plein(net.minecraft.server.level.ServerPlayer j, Plan p) { if (Univers.connue(nom(p)) != null) return null; int[] c = compte(Plan.propre(j.getScoreboardName(), 32)); return c[1] >= regle.parJoueur() ? "Tu as fabriqué trop de plans différents" : c[0] >= regle.max() ? "Ce monde connaît trop de plans" : null; }
    /** Combien de plans différents ce monde garde, et combien viennent de ce joueur. */
    static int[] compte(String joueur) { int a = 0, b = 0; for (var e : Univers.connues().entrySet()) if (est(e.getValue()) && !Etabli.prototype(e.getKey())) { a++; var l = Univers.liste(e.getValue().brut().getAsJsonObject("plan"), "auteurs"); if (!l.isEmpty() && l.get(l.size() - 1).getAsString().equals(joueur)) b++; } return new int[]{a, b}; }
    private Plans() {}
}
