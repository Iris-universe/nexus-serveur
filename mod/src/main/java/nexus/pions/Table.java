package nexus.pions;

import io.netty.channel.Channel;
import io.netty.util.AttributeKey;
import it.unimi.dsi.fastutil.ints.*;
import it.unimi.dsi.fastutil.objects.Reference2IntOpenHashMap;
import java.util.*;
import net.minecraft.core.*;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.Connection;
import net.minecraft.resources.*;
import net.minecraft.tags.TagNetworkSerialization;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.registries.RegistrySnapshot;

/**
 * Les numéros d'UN serveur, gardés avec sa connexion. Le jeu n'a qu'une liste ; avant, il la refaisait à chaque serveur, et un monde solo ou l'autre univers d'une porte se retrouvait illisible.
 * Ici la liste du jeu ne bouge jamais : pendant qu'on lit ou qu'on écrit un message, les numéros sont ceux de l'autre bout. Mêmes numéros des deux côtés : pas de table, rien ne coûte.
 */
public final class Table {
    /** Celle du message en cours ; rien : les numéros du jeu. */ public static final ThreadLocal<Table> COURANTE = new ThreadLocal<>();
    /** Celle du terrain en cours de lecture : lui seul se lit après coup, sur le fil du dessin. */ public static final ThreadLocal<Table> TERRAIN = new ThreadLocal<>();
    public static boolean utile; private static final AttributeKey<Table> CLE = AttributeKey.valueOf("nexus:numeros"); private static final AttributeKey<Lot> LOT = AttributeKey.valueOf("nexus:lot");

    private final Map<Registry<?>, Object[]> valeurs = new IdentityHashMap<>(); private final Map<Registry<?>, Reference2IntOpenHashMap<Object>> rangs = new IdentityHashMap<>(); private BlockState[] etats; private Reference2IntOpenHashMap<Object> rangEtats;

    public static void lot(Connection c, Lot l) { c.channel().attr(LOT).set(l); } public static Lot lot(Connection c) { return c == null || c.channel() == null ? null : c.channel().attr(LOT).get(); }
    public static Table de(Channel c) { return utile && c != null ? c.attr(CLE).get() : null; } public static Table de(Connection c) { return c == null ? null : de(c.channel()); }

    /** La liste de ce serveur est arrivée. Rend les noms que ce jeu n'a pas. */
    public static Set<ResourceKey<?>> recevoir(Map<ResourceLocation, RegistrySnapshot> m, Connection c) {
        Lot lot = lot(c); Set<ResourceKey<?>> manque = new HashSet<>(); Table t = new Table(); boolean pareil = true;
        for (var e : m.entrySet()) { Registry<?> r = BuiltInRegistries.REGISTRY.get(e.getKey()); if (r == null) { if (lot == null && !e.getValue().getIds().isEmpty()) manque.add(ResourceKey.createRegistryKey(e.getKey())); continue; } pareil &= t.liste(r, e.getValue().getIds(), lot, manque); }
        if (!manque.isEmpty()) return Set.copyOf(manque); if (pareil) { c.channel().attr(CLE).set(null); return Set.of(); }
        t.compterEtats(); utile = true; c.channel().attr(CLE).set(t); Etranger.LOG.info("Numéros de ce serveur gardés à part : {} listes, {} états de blocs", t.valeurs.size(), t.etats.length); return Set.of();
    }
    private <T> boolean liste(Registry<T> r, Int2ObjectSortedMap<ResourceLocation> ids, Lot lot, Set<ResourceKey<?>> manque) {
        int max = ids.isEmpty() ? 0 : ids.lastIntKey() + 1; if (max > 1 << 22) throw new IllegalStateException("numéro démesuré"); var v = new Object[max]; var n = new Reference2IntOpenHashMap<Object>(max); n.defaultReturnValue(-1); boolean pareil = true;
        for (var e : ids.int2ObjectEntrySet()) { T x = lot == null ? r.containsKey(e.getValue()) && !Greffon.pion(r, e.getValue()) ? r.get(e.getValue()) : null : lot.get(r, e.getValue()); if (x == null) { manque.add(ResourceKey.create(r.key(), e.getValue())); continue; } v[e.getIntKey()] = x; n.put(x, e.getIntKey()); pareil &= r.getId(x) == e.getIntKey(); }
        // les états de blocs se comptent sur la liste entière ; un bloc que lui seul a ne change rien s'il est au bout
        valeurs.put(r, v); rangs.put(r, n); return pareil && (r != (Object) BuiltInRegistries.BLOCK || max == r.size());
    }
    private void compterEtats() { var l = new ArrayList<BlockState>(); Object[] b = valeurs.get(BuiltInRegistries.BLOCK); if (b == null) b = BuiltInRegistries.BLOCK.stream().toArray(); for (Object x : b) if (x != null) l.addAll(((Block) x).getStateDefinition().getPossibleStates()); etats = l.toArray(new BlockState[0]); rangEtats = new Reference2IntOpenHashMap<>(l.size()); rangEtats.defaultReturnValue(-1); for (int i = 0; i < etats.length; i++) rangEtats.put(etats[i], i); }

    public BlockState etat(int i) { return i >= 0 && i < etats.length ? etats[i] : null; } public int rangEtat(Object s) { return rangEtats.getInt(s); } public int nombreEtats() { return etats.length; }
    public boolean connait(Registry<?> r) { return valeurs.containsKey(r); } public Object valeur(Registry<?> r, int i) { var v = valeurs.get(r); return i >= 0 && i < v.length ? v[i] : null; } public int rang(Registry<?> r, Object v) { return rangs.get(r).getInt(v); }
    /** Un numéro d'état de là-bas → le nôtre. */ public int etatIci(int i) { BlockState s = etat(i); if (s == null) return 0; Table t = COURANTE.get(); COURANTE.set(null); try { return Block.BLOCK_STATE_REGISTRY.getId(s); } finally { COURANTE.set(t); } }

    /** Des étiquettes : les numéros de là-bas deviennent les nôtres, une fois pour toutes. */
    public Map<ResourceKey<? extends Registry<?>>, TagNetworkSerialization.NetworkPayload> etiquettes(Map<ResourceKey<? extends Registry<?>>, TagNetworkSerialization.NetworkPayload> m) {
        Table t = COURANTE.get(); COURANTE.set(null);
        try { var n = new HashMap<>(m); m.forEach((k, p) -> { Registry<?> r = BuiltInRegistries.REGISTRY.get(k.location()); if (r == null || !connait(r)) return; Map<ResourceLocation, IntList> x = new HashMap<>(); p.tags.forEach((e, l) -> { IntList o = new IntArrayList(l.size()); l.forEach((int i) -> { Object v = valeur(r, i); if (v != null) o.add(id(r, v)); }); x.put(e, o); }); n.put(k, new TagNetworkSerialization.NetworkPayload(x)); }); return n; } finally { COURANTE.set(t); }
    }
    @SuppressWarnings({"unchecked", "rawtypes"}) static int id(Registry r, Object v) { return r.getId(v); }

    public interface Action<T, E extends Throwable> { T faire() throws E; }
    // --- la passerelle Bedrock (client/Escale) : une connexion où aucun mod n'ajoute rien aux messages ---
    private static final AttributeKey<Boolean> DEHORS = AttributeKey.valueOf("nexus:dehors"); private static final ThreadLocal<Boolean> EN_DEHORS = new ThreadLocal<>(); /** Du fil du dessin : on lit ou on écrit pour elle. */ public static volatile java.util.function.BooleanSupplier dehorsIci = () -> false;
    public static void dehors(Connection c) { c.channel().attr(DEHORS).set(true); }
    public static void message(Channel c, Runnable r) { if (c == null || c.attr(DEHORS).get() == null) { r.run(); return; } EN_DEHORS.set(true); try { r.run(); } finally { EN_DEHORS.remove(); } }
    public static boolean passerelle() { return EN_DEHORS.get() != null || dehorsIci.getAsBoolean(); }
    public static <T, E extends Throwable> T avec(Table t, Action<T, E> f) throws E { if (t == null) return f.faire(); Table a = COURANTE.get(); COURANTE.set(t); try { return f.faire(); } finally { COURANTE.set(a); } }
}
