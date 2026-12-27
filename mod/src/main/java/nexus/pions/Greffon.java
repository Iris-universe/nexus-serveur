package nexus.pions;

import it.unimi.dsi.fastutil.objects.*;
import java.util.*;
import net.minecraft.core.*;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.*;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.material.Fluid;

/**
 * Ajouter des noms aux listes du jeu pendant qu'il tourne, et les enlever. Toujours au bout, jamais un numéro qui change ; chaque liste est refaite à côté puis échangée : un monde solo qui lit les mêmes au même moment
 * voit l'ancienne ou la nouvelle, jamais une à moitié.
 */
public final class Greffon {
    private static final Map<MappedRegistry<?>, List<Object>> POSES = new IdentityHashMap<>(); private static final Set<Object> TOUS = Collections.newSetFromMap(new IdentityHashMap<>()); private static volatile boolean presents;
    /** Ce n'est pas une vraie chose de ce jeu : elle vient d'un autre univers. */
    public static boolean pion(Object o) { if (!presents) return false; synchronized (TOUS) { return TOUS.contains(o); } }
    public static boolean presents() { return presents; }
    /** Un pion de ce nom : pour un monde d'ici, un nom inconnu. */
    public static boolean pion(Registry<?> r, ResourceLocation k) { if (!presents || k == null || !(r instanceof MappedRegistry<?> m)) return false; var h = m.byLocation.get(k); return h != null && h.isBound() && pion(h.value()); }
    /** Sur le fil d'un monde qui tourne ici (le solo de ce joueur, ouvert en même temps qu'un autre univers), les noms des pions n'existent pas : ce qui les porte reste un souvenir, données intactes. */
    public static boolean monde() { return presents && Thread.currentThread().getThreadGroup() == net.neoforged.fml.util.thread.SidedThreadGroups.SERVER; }

    /** Combien de noms, sans les pions. */
    public static int sans(Registry<?> r) { var l = presents ? POSES.get(r) : null; return r.size() - (l == null ? 0 : l.size()); }

    static void ouvrir() { for (var r : BuiltInRegistries.REGISTRY) ((MappedRegistry<?>) r).frozen = false; }
    static void fermer() { for (var r : BuiltInRegistries.REGISTRY) { var m = (MappedRegistry<?>) r; if (m.unregisteredIntrusiveHolders != null) m.unregisteredIntrusiveHolders.clear(); m.frozen = true; } }

    static <T> void ajouter(MappedRegistry<T> r, Map<ResourceLocation, T> neufs) {
        if (neufs.isEmpty()) return;
        var cle = new HashMap<>(r.byKey); var lieu = new HashMap<>(r.byLocation); var val = new IdentityHashMap<>(r.byValue); var ids = new ObjectArrayList<>(r.byId); var num = new Reference2IntOpenHashMap<>(r.toId); num.defaultReturnValue(r.toId.defaultReturnValue()); var info = new IdentityHashMap<>(r.registrationInfos); List<Object> l = new ArrayList<>();
        neufs.forEach((k, v) -> {
            ResourceKey<T> c = ResourceKey.create(r.key(), k); Holder.Reference<T> h = r.unregisteredIntrusiveHolders == null ? null : r.unregisteredIntrusiveHolders.remove(v); if (h == null) { h = Holder.Reference.createStandAlone(r.holderOwner(), c); h.bindValue(v); } else h.bindKey(c);
            cle.put(c, h); lieu.put(k, h); val.put(v, h); num.put(v, ids.size()); ids.add(h); info.put(c, RegistrationInfo.BUILT_IN); l.add(v);
        });
        synchronized (TOUS) { TOUS.addAll(l); } presents = true; POSES.computeIfAbsent(r, x -> new ArrayList<>()).addAll(l);
        r.byKey = cle; r.byValue = val; r.toId = num; r.byId = ids; r.registrationInfos = info; r.byLocation = lieu;
        if (r == (Object) BuiltInRegistries.BLOCK) etats(Block.BLOCK_STATE_REGISTRY, l, x -> { var s = ((Block) x).getStateDefinition().getPossibleStates(); s.forEach(e -> e.initCache()); return s; }); if (r == (Object) BuiltInRegistries.FLUID) etats(Fluid.FLUID_STATE_REGISTRY, l, x -> ((Fluid) x).getStateDefinition().getPossibleStates());
    }
    private static <S> void etats(IdMapper<S> m, List<Object> l, java.util.function.Function<Object, ? extends List<S>> f) {
        var n = new Reference2IntOpenHashMap<>(m.tToId); n.defaultReturnValue(-1); var i = new ArrayList<>(m.idToT); for (Object x : l) for (S s : f.apply(x)) { n.put(s, i.size()); i.add(s); } m.idToT = i; m.tToId = n; m.nextId = i.size();
    }

    /** Plus personne ne s'en sert : les listes redeviennent celles d'avant. */
    @SuppressWarnings({"unchecked", "rawtypes"})
    static void retirer() {
        for (var e : POSES.entrySet()) {
            MappedRegistry r = e.getKey(); Set<Object> x = Collections.newSetFromMap(new IdentityHashMap<>()); x.addAll(e.getValue());
            if (r == (Object) BuiltInRegistries.BLOCK) sans(Block.BLOCK_STATE_REGISTRY, s -> x.contains(s.getBlock())); if (r == (Object) BuiltInRegistries.FLUID) sans(Fluid.FLUID_STATE_REGISTRY, s -> x.contains(s.getType()));
            var cle = new HashMap(r.byKey); var lieu = new HashMap(r.byLocation); var val = new IdentityHashMap(r.byValue); var num = new Reference2IntOpenHashMap(r.toId); num.defaultReturnValue(r.toId.defaultReturnValue()); var info = new IdentityHashMap(r.registrationInfos); var ids = new ObjectArrayList(r.byId);
            for (Object v : e.getValue()) { Holder.Reference h = (Holder.Reference) val.remove(v); if (h == null) continue; cle.remove(h.key()); lieu.remove(h.key().location()); info.remove(h.key()); num.removeInt(v); } ids.removeIf(h -> x.contains(((Holder.Reference) h).value()));
            r.byLocation = lieu; r.byKey = cle; r.byValue = val; r.toId = num; r.byId = ids; r.registrationInfos = info;
        }
        POSES.clear(); presents = false; synchronized (TOUS) { TOUS.clear(); }
    }
    private static <S> void sans(IdMapper<S> m, java.util.function.Predicate<S> f) { var i = new ArrayList<>(m.idToT); i.removeIf(s -> s != null && f.test(s)); var n = new Reference2IntOpenHashMap<S>(i.size()); n.defaultReturnValue(-1); for (int k = 0; k < i.size(); k++) if (i.get(k) != null) n.put(i.get(k), k); m.tToId = n; m.idToT = i; m.nextId = i.size(); }
    private Greffon() {}
}
