package uni;

import it.unimi.dsi.fastutil.objects.Reference2IntOpenHashMap;
import java.util.*;
import net.minecraft.core.*;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

/** Les numéros d'UN serveur. Deux univers ouverts à la fois ont chacun les leurs : lire avec ceux de la connexion d'où vient le paquet, sans jamais refaire la liste commune du jeu. */
public class Numeros {
    /** Celui de la connexion en cours de lecture ; rien : les numéros du jeu, comme avant. */
    public static final ThreadLocal<Numeros> courant = new ThreadLocal<>(); public static volatile boolean utile;
    final Map<Registry<?>, Object[]> valeurs = new IdentityHashMap<>(); final Map<Registry<?>, Reference2IntOpenHashMap<Object>> rangs = new IdentityHashMap<>(); final BlockState[] etats; final Reference2IntOpenHashMap<Object> rangEtats = new Reference2IntOpenHashMap<>();
    public static void ecrire(FriendlyByteBuf b) { var l = new ArrayList<Registry<?>>(); for (var r : BuiltInRegistries.REGISTRY) if (r.doesSync()) l.add(r); b.writeVarInt(l.size()); for (var r : l) noms(b, r); }
    static <T> void noms(FriendlyByteBuf b, Registry<T> r) { b.writeResourceLocation(r.key().location()); b.writeVarInt(r.size()); for (T v : r) { b.writeVarInt(r.getId(v)); b.writeResourceLocation(r.getKey(v)); } }
    public Numeros(FriendlyByteBuf b) {
        int n = b.readVarInt(); for (int i = 0; i < n; i++) { var r = BuiltInRegistries.REGISTRY.get(b.readResourceLocation()); int k = Pions.borne(b.readVarInt(), 200_000); var v = new Object[k + 1024]; var m = new Reference2IntOpenHashMap<Object>(k); m.defaultReturnValue(-1);
            for (int j = 0; j < k; j++) { int id = Pions.borne(b.readVarInt(), v.length - 1); var nom = b.readResourceLocation(); if (r == null || !r.containsKey(nom)) continue; v[id] = r.get(nom); m.put(v[id], id); } if (r != null) { valeurs.put(r, v); rangs.put(r, m); } }
        var e = new ArrayList<BlockState>(); for (var x : valeurs.get(BuiltInRegistries.BLOCK)) if (x instanceof Block c) e.addAll(c.getStateDefinition().getPossibleStates()); etats = e.toArray(new BlockState[0]); rangEtats.defaultReturnValue(-1); for (int i = 0; i < etats.length; i++) rangEtats.put(etats[i], i);
    }
    public BlockState etat(int i) { return i >= 0 && i < etats.length ? etats[i] : null; } public int rangEtat(Object s) { return rangEtats.getInt(s); } public int nombreEtats() { return etats.length; }
    public boolean connait(Registry<?> r) { return valeurs.containsKey(r); } public Object valeur(Registry<?> r, int i) { var v = valeurs.get(r); return i >= 0 && i < v.length ? v[i] : null; } public int rang(Registry<?> r, Object v) { return rangs.get(r).getInt(v); }
    public <T> T avec(java.util.function.Supplier<T> f) { var a = courant.get(); courant.set(this); utile = true; try { return f.get(); } finally { courant.set(a); } }
}
