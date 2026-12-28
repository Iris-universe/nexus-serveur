package nexus;

import com.google.gson.*;
import java.util.*;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.*;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.portal.DimensionTransition;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.event.entity.*;
import net.neoforged.neoforge.event.entity.player.PlayerRespawnPositionEvent;

/**
 * Qui entre et qui sort d'une dimension, et par quelle sorte de porte : `acces` dans univers.json. Entrer et sortir se règlent à part.
 * Tout chemin qui n'est pas une porte du nexus (Nether, End, autre mod, commande) compte comme « simple ».
 */
public final class Acces {
    /** L'adresse d'un monde Bedrock, telle que la passerelle la comprend (client/Traducteur). */
    public static boolean bedrock(String a) { if (a.length() > 90 || !a.matches("(nethernet-lan://)?[A-Za-z0-9]([A-Za-z0-9.-]*[A-Za-z0-9])?:\\d{1,5}")) return false; int p = Integer.parseInt(a.substring(a.lastIndexOf(':') + 1)); return p > 0 && p < 65536; }
    public static final String SIMPLE = "simple", TABLETTE = "tablette", /** Au bout d'un univers traversé (Couloirs). */ COULOIR = "couloir";
    record Regle(Set<String> entrer, Set<String> sortir) {}
    private static Map<String, Regle> regles = Map.of();
    /** Ce qui passe en ce moment par une porte déjà contrôlée (fil du serveur seulement). */
    private static final Set<Entity> PASSE = Collections.newSetFromMap(new IdentityHashMap<>());

    private record Depart(ServerLevel l, net.minecraft.world.phys.Vec3 ou, int tour) {}
    private static final Map<UUID, Depart> EN_ROUTE = new HashMap<>();

    static Map<String, Regle> lire(JsonObject u) {
        Map<String, Regle> m = new HashMap<>();
        if (u.has("acces")) for (var e : u.getAsJsonObject("acces").entrySet()) m.put(e.getKey(), new Regle(sortes(e.getValue().getAsJsonObject(), "entrer"), sortes(e.getValue().getAsJsonObject(), "sortir")));
        return m;
    }
    private static Set<String> sortes(JsonObject o, String k) {
        if (!o.has(k)) return Set.of(SIMPLE, TABLETTE, COULOIR);
        Set<String> s = new HashSet<>(); for (JsonElement e : o.getAsJsonArray(k)) { if (!Set.of(SIMPLE, TABLETTE, COULOIR).contains(e.getAsString())) throw new IllegalStateException("acces : « simple », « tablette » ou « couloir », pas « " + e.getAsString() + " »"); s.add(e.getAsString()); }
        return Set.copyOf(s);
    }
    static void poser(Map<String, Regle> m) { regles = Map.copyOf(m); }
    public static boolean entrer(String dim, String sorte) { if (Miroir.cache(dim)) return false; Regle r = regles.get(dim); return r == null || r.entrer.contains(sorte); }
    public static boolean sortir(String dim, String sorte) { Regle r = regles.get(dim); return r == null || r.sortir.contains(sorte); }
    public static boolean entre(String de, String vers, String sorte) { return de.equals(vers) || sortir(de, sorte) && entrer(vers, sorte); }
    static String nom(Level l) { return l.dimension().location().toString(); }
    /** Fait passer quelque chose, contrôle déjà fait. */
    static Entity passer(Entity e, DimensionTransition t) { return controle(e, () -> e.changeDimension(t)); }
    static Entity controle(Entity e, java.util.function.Supplier<Entity> f) { var l = new ArrayList<Entity>(); e.getSelfAndPassengers().forEach(l::add); PASSE.addAll(l); try { return f.get(); } finally { l.forEach(PASSE::remove); } }

    static void brancher(IEventBus jeu) {
        jeu.addListener((EntityTravelToDimensionEvent e) -> {
            Entity x = e.getEntity(); if (x.level().isClientSide || PASSE.contains(x)) return;
            if (entre(nom(x.level()), e.getDimension().location().toString(), SIMPLE)) return;
            e.setCanceled(true); if (x instanceof ServerPlayer j) j.displayClientMessage(Component.literal("Ce passage ne s'ouvre pas : il faut la tablette").withColor(0xB7A6FF), true);
        });
        // la commande tp et certains mods recréent l'entité dans l'autre dimension sans prévenir : on la remet d'où elle vient
        jeu.addListener((EntityLeaveLevelEvent e) -> { if (e.getLevel() instanceof ServerLevel l && e.getEntity().getRemovalReason() == Entity.RemovalReason.CHANGED_DIMENSION && !PASSE.contains(e.getEntity()) && !(e.getEntity() instanceof ServerPlayer)) { if (EN_ROUTE.size() > 256) EN_ROUTE.clear(); EN_ROUTE.put(e.getEntity().getUUID(), new Depart(l, e.getEntity().position(), l.getServer().getTickCount())); } });
        jeu.addListener((EntityJoinLevelEvent e) -> {
            if (!(e.getLevel() instanceof ServerLevel l) || EN_ROUTE.isEmpty()) return; Entity x = e.getEntity(); Depart d = EN_ROUTE.remove(x.getUUID());
            if (d == null || d.l == l || l.getServer().getTickCount() - d.tour > 1 || entre(nom(d.l), nom(l), SIMPLE)) return;
            e.setCanceled(true); var t = new net.minecraft.nbt.CompoundTag(); if (!x.saveAsPassenger(t)) return;
            l.getServer().execute(() -> { Entity n = net.minecraft.world.entity.EntityType.create(t, d.l).orElse(null); if (n != null) { n.moveTo(d.ou.x, d.ou.y, d.ou.z, n.getYRot(), n.getXRot()); d.l.addFreshEntity(n); } });
        });
        // on meurt dans une dimension fermée : on y réapparaît. Et un lit ne fait jamais entrer ni sortir de là
        jeu.addListener((PlayerRespawnPositionEvent e) -> {
            ServerPlayer j = (ServerPlayer) e.getEntity(); ServerLevel de = j.serverLevel(); DimensionTransition t = e.getDimensionTransition();
            if (e.isFromEndFight() || t.newLevel() == de || entre(nom(de), nom(t.newLevel()), SIMPLE)) return;
            e.setDimensionTransition(new DimensionTransition(de, Porte.surface(de, j.getX(), j.getZ()), net.minecraft.world.phys.Vec3.ZERO, j.getYRot(), 0, DimensionTransition.DO_NOTHING));
        });
        // Immersive Portals déplace sans prévenir : ses portails ne peuvent ni naître dans une dimension fermée, ni y mener
        jeu.addListener((EntityJoinLevelEvent e) -> {
            if (e.getLevel().isClientSide || Fenetre.notre(e.getEntity()) || !net.minecraft.world.entity.EntityType.getKey(e.getEntity().getType()).getNamespace().startsWith("imm")) return;
            var t = new net.minecraft.nbt.CompoundTag(); e.getEntity().saveWithoutId(t); String vers = t.getString("dimensionTo");
            // une fenêtre de porte restée dans une sauvegarde : la porte refera la sienne
            if (t.getString("portalTag").equals("nexus")) { e.setCanceled(true); return; }
            if (!vers.isEmpty() && !(entre(nom(e.getLevel()), vers, SIMPLE))) e.setCanceled(true);
        });
    }
    private Acces() {}
}
