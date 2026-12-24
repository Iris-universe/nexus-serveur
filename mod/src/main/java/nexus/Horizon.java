package nexus;

import java.util.*;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.*;
import net.minecraft.world.level.Level;
import net.neoforged.neoforge.network.PacketDistributor;

/** Les autres univers, vus de loin : ceux qu'on peut rejoindre se lèvent dans le ciel (client/Lointains), plus vifs quand une porte y mène en ce moment. Toutes les cinq secondes, et seulement si quelque chose a changé. */
final class Horizon {
    static final int MAX = 16; private static final Map<String, Long> PORTES = new HashMap<>(); private static List<Reseau.Monde> dernier = List.of();
    /** Une porte ouverte se signale à chaque tour. */
    static void porte(Adresse a, long heure) { if (PORTES.size() < 256) PORTES.put(a.univers() + "|" + a.dimension(), heure + 60); }
    static void tour(MinecraftServer s) {
        long t = s.overworld().getGameTime(); if (t % 100 != 0) return; PORTES.values().removeIf(x -> x < t); List<Reseau.Monde> l = new ArrayList<>();
        for (ServerLevel w : s.getAllLevels()) { String d = w.dimension().location().toString(); if (w.dimension() == Level.OVERWORLD || Miroir.cache(d) || d.startsWith("nexus:") || l.size() >= MAX / 2) continue; l.add(new Reseau.Monde(d, couleur(d), PORTES.containsKey("|" + d))); }
        for (Voisins.Voisin v : Voisins.tous()) { if (l.size() >= MAX) break; if (v.dims == null || v.ferme) continue; l.add(new Reseau.Monde(v.id, vive(v.id), PORTES.keySet().stream().anyMatch(k -> k.startsWith(v.id + "|")))); }
        for (var x : l) if (x.ouvert() && dernier.stream().anyMatch(y -> y.id().equals(x.id()) && !y.ouvert())) aurore = t + AURORE;
        if (l.equals(dernier)) return; dernier = List.copyOf(l); for (ServerPlayer j : s.getPlayerList().getPlayers()) accueillir(j);
    }
    static void accueillir(ServerPlayer j) { if (j.connection.hasChannel(Reseau.MondesVus.T)) PacketDistributor.sendToPlayer(j, new Reseau.MondesVus(dernier)); }
    private static int couleur(String d) { var o = Rendus.relire(Rendus.de(d)); if (o != null && o.has("ciel") && o.getAsJsonObject("ciel").has("horizon")) return claire(Integer.parseInt(o.getAsJsonObject("ciel").get("horizon").getAsString().substring(1), 16)); return switch (d) { case "minecraft:the_nether" -> 0xFF6A45; case "minecraft:the_end" -> 0xEBDDA6; default -> vive(d); }; }
    /** La même teinte, assez claire pour se voir la nuit. */
    private static int claire(int c) { float[] h = java.awt.Color.RGBtoHSB(c >> 16 & 255, c >> 8 & 255, c & 255, null); return java.awt.Color.HSBtoRGB(h[0], Math.min(h[1], .6f), 1) & 0xFFFFFF; }
    private static int vive(String n) { return java.awt.Color.HSBtoRGB(Math.floorMod(n.hashCode() * 31, 360) / 360f, .5f, 1) & 0xFFFFFF; }
    /** Une porte qui s'ouvre lève une aurore à la couleur de l'autre univers (client/Aurore). Tant qu'elle dure, l'air renvoie les ondes : les radios portent deux fois plus loin, comme pendant une vraie. */
    static final int AURORE = 1800; private static long aurore; static boolean aurore(ServerLevel l) { return l.dimension() == Level.OVERWORLD && l.getGameTime() < aurore; }
    static void essai(ServerLevel l, boolean oui) { aurore = oui ? l.getGameTime() + 20 : 0; }
    /** `/nexus aurore` : comme si une porte s'ouvrait vers l'un des univers du ciel, au hasard. */
    static boolean lever(MinecraftServer s) { var l = dernier.stream().filter(x -> !x.ouvert()).toList(); if (l.isEmpty()) return false; var x = l.get(s.overworld().random.nextInt(l.size())); PORTES.put((x.id().contains(":") ? "|" : "") + x.id() + (x.id().contains(":") ? "" : "|"), s.overworld().getGameTime() + 160); return true; }
    static void vider() { aurore = 0; PORTES.clear(); dernier = List.of(); }
    private Horizon() {}
}
