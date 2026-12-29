package nexus.client;

import com.google.gson.*;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.toasts.SystemToast;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.*;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.client.event.*;
import net.neoforged.neoforge.network.PacketDistributor;
import nexus.Reseau;

/**
 * Le bagage passe par le jeu du joueur (nexus.Bagage) : c'est donc ici qu'il le voit et qu'il le coupe, pour tous les univers à la fois. Coupé : il est jeté avant d'être montré à qui que ce soit.
 * /bagage : ce qui part · /bagage couper · /bagage remettre. Aucune fenêtre : une étiquette dans un coin, la première fois qu'on approche d'un univers.
 */
public final class Bagages {
    private static final Path REGLAGE = Path.of("nexus", "bagage.json"); private static Boolean coupe; private static byte[] prochain; private static JsonObject dernier; private static String annonce = "";
    private static boolean coupe() { if (coupe == null) try { coupe = Files.exists(REGLAGE) && JsonParser.parseString(Files.readString(REGLAGE)).getAsJsonObject().get("coupe").getAsBoolean(); } catch (IOException | RuntimeException e) { coupe = true; } return coupe; } // illisible : dans le doute, rien ne part
    private static void couper(boolean oui) { coupe = oui; prochain = null; try { Files.createDirectories(REGLAGE.getParent()); Files.writeString(REGLAGE, "{\"coupe\": " + oui + "}\n"); } catch (IOException e) { dire("Pas écrit : ce choix ne tient que jusqu'à la fermeture du jeu", 0xFF9090); } dire(oui ? "Plus rien n'est dit de toi aux autres univers" : "Les autres univers peuvent lire ce que le tien leur donne", 0xB7A6FF); }

    /** Ce que l'univers d'ici donnera à lire à celui de la porte. */
    public static void annoncer(Reseau.Douane d) {
        annonce = d.nom(); List<String> l = new ArrayList<>(); if (!coupe()) for (String s : d.sujets().split(" ")) if (!s.isEmpty()) l.add(sujet(s)); String t = l.isEmpty() ? "" : "Pourra lire : " + String.join(", ", l) + " · /bagage"; if (d.commun()) t = "Ton inventaire te suit" + (t.isEmpty() ? "" : ". " + t); if (!t.isEmpty()) SystemToast.add(Minecraft.getInstance().getToasts(), SystemToast.SystemToastId.PERIODIC_NOTIFICATION, Component.literal(d.nom()), Component.literal(t));
    }
    private static String sujet(String s) { return switch (s) { case "nexus:objets" -> "tes objets"; case "nexus:apparence" -> "ta tenue"; case "nexus:score" -> "ton score"; default -> s; }; }
    /** 64 octets de signature vides : ce n'est pas un départ, il a demandé à voir. */
    public static void recevoir(byte[] b) {
        JsonObject o; try { o = JsonParser.parseString(new String(b, 64, b.length - 64, StandardCharsets.UTF_8)).getAsJsonObject(); } catch (RuntimeException e) { return; }
        boolean voir = true; for (int i = 0; i < 64; i++) voir &= b[i] == 0; if (voir) { montrer("« " + o.get("vers").getAsString() + " » pourra lire", o); return; } if (coupe()) return; dernier = o; if (Ailleurs.dedans()) Ailleurs.porter(b); else prochain = b;
    }
    /** Pour le seuil de l'autre serveur ; une seule fois. */
    static byte[] prendre() { byte[] b = prochain; prochain = null; return coupe() ? null : b; }
    /** Son jeu entre dans une scène : il demande son bagage, au nombre qu'elle a tiré. */
    static void demander(int porte, String jeton) { if (!coupe() && !jeton.isEmpty()) envoyer(porte, jeton); }
    private static void envoyer(int porte, String jeton) { var c = Minecraft.getInstance().getConnection(); if (c != null && c.hasChannel(Reseau.Jeton.T)) PacketDistributor.sendToServer(new Reseau.Jeton(porte, jeton)); }
    /** Ce qu'une scène donne à la sortie, pour l'univers d'ici. */
    static void rendre(byte[] b) { var c = Minecraft.getInstance().getConnection(); if (!coupe() && c != null && c.hasChannel(Reseau.Valise.T)) PacketDistributor.sendToServer(new Reseau.Valise(b)); }

    private static void dire(String t, int couleur) { var j = Minecraft.getInstance().player; if (j != null) j.displayClientMessage(Component.literal(t).withColor(couleur), false); }
    private static void montrer(String titre, JsonObject o) {
        dire(titre + " :", 0xB7A6FF); JsonObject s = o.getAsJsonObject("sujets"); if (s.isEmpty()) dire("  rien", 0x9A9AA8); for (var e : s.entrySet()) { String t = resume(e.getValue()); dire("  " + sujet(e.getKey()) + " : " + (t.length() > 400 ? t.substring(0, 400) + "…" : t), 0xD8D8E0); }
    }
    private static String resume(JsonElement e) {
        if (e instanceof JsonArray a) { List<String> l = new ArrayList<>(); a.forEach(x -> l.add(resume(x))); return a.isEmpty() ? "rien" : String.join(", ", l); } if (!(e instanceof JsonObject o)) return e.isJsonPrimitive() ? e.getAsString() : e.toString();
        if (o.has("nom")) return o.get("nom").getAsString() + (o.has("nombre") ? " × " + o.get("nombre").getAsString() : o.has("valeur") ? " " + o.get("valeur").getAsString() : ""); List<String> l = new ArrayList<>(); for (var x : o.entrySet()) l.add(x.getKey() + " " + resume(x.getValue())); return String.join(", ", l);
    }
    private static int voir() { if (coupe()) dire("Coupé : rien n'est dit de toi aux autres univers. /bagage remettre", 0xB7A6FF); if (dernier != null && !coupe()) montrer("La dernière fois, « " + dernier.getAsJsonObject("de").get("nom").getAsString() + " » a dit", dernier); if (annonce.isEmpty()) { if (dernier == null && !coupe()) dire("Approche d'une porte vers un autre univers : ce qu'il pourra lire se montre ici. /bagage couper : plus rien ne part", 0xB7A6FF); } else envoyer(-1, ""); return 1; }
    static void brancher(IEventBus jeu) {
        jeu.addListener((RegisterClientCommandsEvent e) -> e.getDispatcher().register(Commands.literal("bagage").executes(c -> voir()).then(Commands.literal("couper").executes(c -> { couper(true); return 1; })).then(Commands.literal("remettre").executes(c -> { couper(false); return 1; }))));
        jeu.addListener((ClientPlayerNetworkEvent.LoggingOut e) -> annonce = "");
    }
    private Bagages() {}
}
