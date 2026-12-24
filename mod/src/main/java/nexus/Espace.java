package nexus;

import com.google.gson.JsonObject;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.*;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.ai.attributes.*;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.portal.DimensionTransition;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;

/**
 * Les dimensions sans pesanteur : `"espace": {"atelier:orbite": {"champ": true, "quai": [5, 64, 5], "station": {"structure": "atelier:orbite", "ou": [0, 63, 0]}}}` dans univers.json.
 * Tout y flotte, le soleil n'y baisse jamais. Les portes sans adresse précise arrivent au quai : ailleurs, il n'y a rien où poser le pied.
 * Descendre tout en bas, c'est retomber sur la planète : on rentre chez soi, entier. Personne ne peut donc y rester coincé.
 */
final class Espace {
    /** champ : une planète magnétique tout près, sur laquelle un magnétocoupleur s'appuie. */
    record Regle(boolean champ, BlockPos quai, /** Ce que le mod y pose une fois, le coin là : null, rien. */ String station, BlockPos ou) {}
    private static Map<String, Regle> regles = Map.of();
    static Map<String, Regle> lire(JsonObject u) {
        Map<String, Regle> m = new HashMap<>(); if (!u.has("espace")) return m;
        for (var e : u.getAsJsonObject("espace").entrySet()) { JsonObject o = e.getValue().getAsJsonObject(); var q = Univers.liste(o, "quai"); JsonObject s = o.has("station") ? o.getAsJsonObject("station") : null; if (q.size() != 3 || !Univers.COMPLET.matcher(e.getKey()).matches() || e.getKey().startsWith("minecraft:")) throw new IllegalStateException("espace : une dimension à soi, et quai = [x, y, z]"); m.put(e.getKey(), new Regle(o.has("champ") && o.get("champ").getAsBoolean(), point(q), s == null ? null : s.get("structure").getAsString(), s == null ? null : point(Univers.liste(s, "ou")))); }
        return m;
    }
    private static BlockPos point(com.google.gson.JsonArray a) { return new BlockPos(a.get(0).getAsInt(), a.get(1).getAsInt(), a.get(2).getAsInt()); }
    static void poser(Map<String, Regle> m) { regles = Map.copyOf(m); }
    /** Pour les essais : leur serveur ne lit pas les dimensions ajoutées. */ static void essai(String monde) { if (regles.containsKey(monde)) return; Map<String, Regle> m = new HashMap<>(regles); m.put(monde, new Regle(true, BlockPos.ZERO, null, null)); regles = Map.copyOf(m); }
    static boolean est(Level l) { return !regles.isEmpty() && regles.containsKey(Acces.nom(l)); }
    static boolean champ(Level l) { Regle r = regles.get(Acces.nom(l)); return r != null && r.champ; }
    /** Où arrive une porte ouverte sans adresse précise : quatre places au quai, la même à chaque fois. */
    static Vec3 quai(ServerLevel l, double x, double z) { batir(l); BlockPos q = regles.get(Acces.nom(l)).quai; int k = Math.floorMod(Mth(x) * 31 + Mth(z), 4); return Vec3.atBottomCenterOf(q.offset(5 * (k & 1), 0, 5 * (k >> 1))); }
    private static int Mth(double v) { return (int) Math.floor(v); }

    /** La station, une seule fois par monde, toujours au même endroit et dans le même sens (une structure du jeu tournerait au hasard, et le quai avec). Démontée, elle ne revient pas. */
    private static void batir(ServerLevel l) {
        Regle r = regles.get(Acces.nom(l)); if (r == null || r.station == null) return; var f = l.getDataStorage().computeIfAbsent(new net.minecraft.world.level.saveddata.SavedData.Factory<>(Faite::new, Faite::new), "nexus_station"); if (f.oui) return;
        var m = l.getStructureManager().get(net.minecraft.resources.ResourceLocation.parse(r.station)); f.oui = true; f.setDirty(); if (m.isEmpty()) { com.mojang.logging.LogUtils.getLogger().warn("Station introuvable : {}", r.station); return; }
        m.get().placeInWorld(l, r.ou, r.ou, new net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings(), l.random, 2);
    }
    static final class Faite extends net.minecraft.world.level.saveddata.SavedData { boolean oui; Faite() {} Faite(net.minecraft.nbt.CompoundTag t, net.minecraft.core.HolderLookup.Provider r) { oui = t.getBoolean("oui"); } @Override public net.minecraft.nbt.CompoundTag save(net.minecraft.nbt.CompoundTag t, net.minecraft.core.HolderLookup.Provider r) { t.putBoolean("oui", oui); return t; } }

    // --- flotter --------------------------------------------------------------------------------------------------------------
    private static final AttributeModifier POIDS = new AttributeModifier(Registre.id("espace"), -1, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL); private static final String FLOTTE = "nexus_flotte";
    static void brancher(IEventBus jeu) {
        jeu.addListener((EntityJoinLevelEvent e) -> { if (e.getLevel() instanceof ServerLevel l) regler(e.getEntity(), est(l)); });
    }
    private static void regler(Entity e, boolean vide) {
        if (e instanceof LivingEntity v) { for (var a : List.of(Attributes.GRAVITY, Attributes.FALL_DAMAGE_MULTIPLIER)) { var i = v.getAttribute(a); if (i == null || i.hasModifier(POIDS.id()) == vide) continue; if (vide) i.addTransientModifier(POIDS); else i.removeModifier(POIDS.id()); } }
        else if (e instanceof ItemEntity || e instanceof ExperienceOrb) { boolean f = e.getPersistentData().getBoolean(FLOTTE); if (vide && !e.isNoGravity()) { e.setNoGravity(true); e.getPersistentData().putBoolean(FLOTTE, true); } else if (!vide && f) { e.setNoGravity(false); e.getPersistentData().remove(FLOTTE); } }
    }
    static void tour(ServerLevel l) {
        if (l.getGameTime() % 10 != 0) return; boolean vide = est(l); if (!vide && regles.isEmpty()) return; if (vide && !l.players().isEmpty()) batir(l);
        for (ServerPlayer j : List.copyOf(l.players())) { regler(j, vide); if (vide && j.getY() < l.getMinBuildHeight() - 6 && j.isAlive() && !j.isSpectator()) rentrer(j); }
        if (vide) for (Entity e : l.getAllEntities()) if (e instanceof ItemEntity && e.getY() < l.getMinBuildHeight() + 1 && e.getDeltaMovement().y < 0) e.setDeltaMovement(e.getDeltaMovement().multiply(1, -.5, 1));   // rien ne tombe de l'autre côté
    }
    /** Retombé de l'orbite : à son lit, ou au point de départ du monde. */
    private static void rentrer(ServerPlayer j) {
        DimensionTransition t = j.findRespawnPositionAndUseSpawnBlock(false, DimensionTransition.DO_NOTHING); if (est(t.newLevel())) { ServerLevel w = j.server.overworld(); t = new DimensionTransition(w, Vec3.atBottomCenterOf(w.getSharedSpawnPos()), Vec3.ZERO, j.getYRot(), j.getXRot(), DimensionTransition.DO_NOTHING); }
        j.setDeltaMovement(Vec3.ZERO); j.resetFallDistance(); Acces.passer(j, new DimensionTransition(t.newLevel(), t.pos(), Vec3.ZERO, t.yRot(), t.xRot(), DimensionTransition.DO_NOTHING)); regler(j, false); j.displayClientMessage(Component.literal("Rentré sur la planète"), true);
    }
    private Espace() {}
}
