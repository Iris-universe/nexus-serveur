package nexus;

import com.google.gson.*;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.*;
import java.util.*;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.*;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import nexus.monde.Monde;

/** Ce Minecraft s'annonce aussi à ceux qui n'ont pas Minecraft (nexus.monde.Monde), par les mêmes règles qu'aux autres : même clé, même invitation, mêmes dimensions ouvertes, mêmes sceaux. */
final class Visites {
    static final String CAPACITE = "visite@1"; private static volatile boolean ouvert;
    static void brancher(IEventBus jeu) {
        jeu.addListener((ServerTickEvent.Post e) -> Monde.tour(e.getServer()));
        // un corps laissé par un arrêt brutal ne revient pas
        jeu.addListener((EntityJoinLevelEvent e) -> { if (e.loadedFromDisk() && !e.getLevel().isClientSide && e.getEntity().getTags().contains(Monde.MARQUE)) e.setCanceled(true); });
    }
    /** Le port d'ici, à mettre sur la liaison ; −1 : pas possible. */
    static int ouvrir(MinecraftServer s) { try { int p = Monde.ouvrir(s, new Regles(s)); ouvert = true; return p; } catch (IOException e) { com.mojang.logging.LogUtils.getLogger().warn("Ce monde ne se visite pas sans Minecraft", e); return -1; } }
    static void fermer() { ouvert = false; Monde.fermer(); }
    private static List<String> lieux(MinecraftServer s) { List<String> l = new ArrayList<>(); for (ServerLevel w : s.getAllLevels()) { String n = Acces.nom(w); if (!Miroir.cache(n) && Acces.entrer(n, Acces.SIMPLE)) l.add(n.startsWith("minecraft:") ? n.substring(10) : n); } l.sort(Comparator.comparingInt(n -> n.equals("overworld") ? 0 : 1)); return l; }
    /** Ce que /etat en dit ; null : fermé. */
    static JsonObject etat(MinecraftServer s) {
        if (!ouvert || Multivers.publique().isEmpty()) return null; JsonObject o = new JsonObject(); String p = Multivers.passe(); o.addProperty("entree", "scene:lien:" + Multivers.publique() + (p == null ? "" : "/" + p)); JsonArray d = new JsonArray(); for (String n : lieux(s)) { JsonObject x = new JsonObject(); x.addProperty("id", "scene:" + n); x.addProperty("nom", nom(n)); d.add(x); } o.add("dimensions", d); return o;
    }
    private static String nom(String n) { return Univers.nomDe(n.contains(":") ? n : "minecraft:" + n); }
    private record Regles(MinecraftServer s) implements Monde.Regles {
        @Override public List<String> lieux() { return Visites.lieux(s); }
        @Override public String nom(String l) { return l.equals("overworld") ? Univers.nom().isEmpty() ? "Minecraft" : Univers.nom() : Visites.nom(l); }
        @Override public ServerLevel monde(String l) { return s.getLevel(ResourceKey.create(Registries.DIMENSION, ResourceLocation.parse(l))); }
        /** Là où l'hôte l'a dit (`/nexus multivers arrivee`), sinon au départ du monde. */
        @Override public Vec3 arrivee(ServerLevel l) { double[] a = choisie(l); if (a != null) return new Vec3(a[0], a[1], a[2]); var p = l.getSharedSpawnPos(); Vec3 v = Porte.surface(l, p.getX() + .5, p.getZ() + .5); return v == null ? p.getBottomCenter() : v; }
        /** Une porte regarde celui qui arrive ; on entre en lui tournant le dos. */
        @Override public float sens(ServerLevel l) { double[] a = choisie(l); return a == null ? 0 : (float) net.minecraft.util.Mth.wrapDegrees(a[3] + 180); }
        @Override public String passe() { return Multivers.passe(); }
        @Override public int mains() { JsonObject o = Multivers.reglages(s); return o.has("mains") ? o.get("mains").getAsInt() : 0; }
        @Override public String univers() { return Univers.id(); }
    }
    private static double[] choisie(ServerLevel l) { JsonObject o = Multivers.reglages(l.getServer()); if (!o.has("arrivees") || !o.getAsJsonObject("arrivees").has(Acces.nom(l))) return null; var a = o.getAsJsonObject("arrivees").getAsJsonArray(Acces.nom(l)); double[] r = new double[4]; for (int i = 0; i < 4; i++) r[i] = a.get(i).getAsDouble(); return r; }
    /** Ceux qui viennent sans Minecraft arriveront ici, en regardant par là. */
    static void arrivee(ServerLevel l, Vec3 v, float yaw) { JsonArray a = new JsonArray(); for (double x : new double[]{v.x, v.y, v.z, yaw}) a.add(Math.round(x * 100) / 100.0); Multivers.arrivee(l.getServer(), Acces.nom(l), a); }
    /** Le même laissez-passer que pour tout univers sur invitation (scene/src/hote.rs). */
    static String passe(String code) { try { return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(("nexus/passe/1/" + code).getBytes(StandardCharsets.UTF_8)), 0, 8); } catch (GeneralSecurityException e) { throw new IllegalStateException(e); } }
    private Visites() {}
}
