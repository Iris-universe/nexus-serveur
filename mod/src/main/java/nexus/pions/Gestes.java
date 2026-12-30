package nexus.pions;

import java.util.*;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.*;
import net.minecraft.world.level.block.Block;
import net.neoforged.bus.api.*;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.*;
import net.neoforged.neoforge.network.PacketDistributor;

/** Côté serveur, pour le code d'un univers : les touches libres du joueur, et ce qu'il veut dire d'une créature en direct. */
public final class Gestes {
    /** Une touche libre (n de 0 à 2) vient d'être appuyée ou relâchée. */
    public static final class Appui extends Event { public final ServerPlayer joueur; public final int touche; public final boolean bas; Appui(ServerPlayer j, int t, boolean b) { joueur = j; touche = t; bas = b; } }
    static void touche(ServerPlayer j, Etranger.Touche t) { if (t.n() >= 0 && t.n() < Etranger.TOUCHES) NeoForge.EVENT_BUS.post(new Appui(j, t.n(), t.bas())); }

    private static final Map<Entity, float[]> DITS = Collections.synchronizedMap(new WeakHashMap<>());
    /** Les `entrees` de son Allure, dans l'ordre du fichier. Ne part que si ça change. */
    public static void etats(Entity e, float... v) {
        if (e.level().isClientSide || v.length > Etranger.VALEURS) return; float[] a = DITS.get(e); if (a != null && Arrays.equals(a, v)) return; DITS.put(e, v.clone());
        for (var c : ((net.minecraft.server.level.ServerLevel) e.level()).getChunkSource().chunkMap.getPlayers(e.chunkPosition(), false)) if (c.connection.hasChannel(Etranger.Etats.T)) PacketDistributor.sendToPlayer(c, new Etranger.Etats(e.getId(), v.clone()));
    }
    /** Ce qui a été dit d'elle, ou null. */ public static float[] de(Entity e) { return DITS.get(e); }
    static void brancher(IEventBus jeu) { jeu.addListener((PlayerEvent.StartTracking e) -> { float[] v = DITS.get(e.getTarget()); if (v != null && e.getEntity() instanceof ServerPlayer j && j.connection.hasChannel(Etranger.Etats.T)) PacketDistributor.sendToPlayer(j, new Etranger.Etats(e.getTarget().getId(), v)); }); }

    /** 1 : un clic y fait quelque chose ; 2 : sa pose se décide ici. */
    static int bloc(Block b) { return (Description.redefinit(b.getClass(), Block.class, "useWithoutItem", "useItemOn") ? 1 : 0) | (Description.redefinit(b.getClass(), Block.class, "getStateForPlacement", "canSurvive") ? 2 : 0); }
    static int objet(Item i) { Class<?> c = i.getClass(); return (Description.redefinit(c, Item.class, "use") ? 1 : 0) | (Description.redefinit(c, Item.class, "useOn") && !(i instanceof BlockItem) ? 2 : 0) | (Description.redefinit(c, Item.class, "interactLivingEntity") ? 4 : 0); }
    /** Son jeu a cru que ce clic servait à quelque chose, et n'enverra pas la suite : à nous de se servir de l'objet. */
    public static boolean cru(ServerPlayer j, Block b, ItemStack s, net.minecraft.world.InteractionHand m) {
        if (!Etranger.sans(j.connection.getConnection())) return false; boolean mains = !j.getMainHandItem().isEmpty() || !j.getOffhandItem().isEmpty();
        if (m == net.minecraft.world.InteractionHand.MAIN_HAND && !(j.isSecondaryUseActive() && mains) && etranger(b) && (bloc(b) & 1) != 0) return true;
        return !s.isEmpty() && !Etranger.base(net.minecraft.core.registries.BuiltInRegistries.ITEM, net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(s.getItem())) && (s.getItem() instanceof BlockItem i ? (bloc(i.getBlock()) & 2) != 0 : (objet(s.getItem()) & 2) != 0);
    }
    static boolean etranger(Block b) { return !Etranger.base(net.minecraft.core.registries.BuiltInRegistries.BLOCK, net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(b)); }
    private Gestes() {}
}
