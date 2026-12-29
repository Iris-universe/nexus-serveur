package nexus;

import java.util.*;
import net.minecraft.nbt.*;

/**
 * Où est l'inventaire commun d'un joueur, vu d'un univers (Commun). Rien que des règles : ni monde, ni réseau, ni disque ; EssaisCommun le malmène des milliers de fois.
 * L'inventaire n'est qu'à UN endroit. Chaque départ et chaque arrivée prend ici un numéro qui monte (k), écrit sur le disque avant d'agir ; l'inventaire du joueur porte le dernier numéro qu'il a suivi (n).
 * Après une panne, l'inventaire est en retard sur la fiche : elle dit ce qu'il reste à faire. Avant le dernier départ (n < base) : tout ça est parti. Une arrivée plus récente que n : elle reste à verser.
 *   departs   {id, vers, sac, k, recu} : donné à `vers`, et gardé tant qu'on n'est pas sûr qu'il l'a. S'il jure ne l'avoir jamais reçu, on le reprend. `recu` : il l'a ; le dernier reste, pour dire où il est et pour le secours de l'hôte.
 *   vus       les départs des autres qu'on a reçus. Un même départ ne compte donc qu'une fois, même redit cent fois.
 *   jures     ceux qu'on n'a jamais reçus et qu'on n'acceptera plus. À part : le serment aussi peut se perdre en route, il faut pouvoir le redire.
 */
final class Depot {
    static final int VUS = 256;
    long k, base; final List<CompoundTag> departs = new ArrayList<>(), arrives = new ArrayList<>(); final LinkedHashSet<String> vus = new LinkedHashSet<>(), jures = new LinkedHashSet<>();

    static Depot lire(CompoundTag t) {
        Depot f = new Depot(); f.k = t.getLong("k"); f.base = t.getLong("base"); for (Tag x : t.getList("departs", Tag.TAG_COMPOUND)) f.departs.add((CompoundTag) x); for (Tag x : t.getList("arrives", Tag.TAG_COMPOUND)) f.arrives.add((CompoundTag) x); for (Tag x : t.getList("vus", Tag.TAG_STRING)) f.vus.add(x.getAsString()); for (Tag x : t.getList("jures", Tag.TAG_STRING)) f.jures.add(x.getAsString()); return f;
    }
    CompoundTag ecrire() {
        CompoundTag t = new CompoundTag(); t.putLong("k", k); t.putLong("base", base); ListTag d = new ListTag(), a = new ListTag(), v = new ListTag(), j = new ListTag(); d.addAll(departs); a.addAll(arrives); vus.forEach(x -> v.add(StringTag.valueOf(x))); t.put("departs", d); t.put("arrives", a); jures.forEach(x -> j.add(StringTag.valueOf(x))); t.put("vus", v); t.put("jures", j); return t;
    }

    // --- son inventaire, qui en est resté à n ------------------------------------------------------------------------------
    boolean retard(long n) { return n < k; }
    boolean vider(long n) { return n < base; }
    List<ListTag> verser(long n) { List<ListTag> l = new ArrayList<>(); for (CompoundTag a : arrives) if (a.getLong("k") > Math.max(n, base)) l.add(a.getList("sac", Tag.TAG_COMPOUND)); return l; }

    // --- il part, il arrive --------------------------------------------------------------------------------------------------
    /** Tout ce qu'il a ici s'en va chez `vers`. `sac` contient déjà les arrivées pas encore versées. */
    CompoundTag partir(String vers, ListTag sac, long n) {
        k = Math.max(k, n) + 1; base = k; arrives.clear(); oublier(null); CompoundTag d = new CompoundTag(); d.putString("id", UUID.randomUUID().toString()); d.putString("vers", vers); d.put("sac", sac); d.putLong("k", k); departs.add(d); return d;
    }
    /** `vers` dit ce qu'il a vu. */
    void su(String vers, Collection<String> sesVus) { for (CompoundTag d : departs) if (d.getString("vers").equals(vers) && sesVus.contains(d.getString("id"))) d.putBoolean("recu", true); }
    /** Ce qu'on a donné à `vers` et qu'il ne dit pas avoir vu : il faut le lui redire, le même, avant quoi que ce soit d'autre. */
    CompoundTag redire(String vers) { for (CompoundTag d : departs) if (d.getString("vers").equals(vers) && !d.getBoolean("recu")) return d; return null; }
    /** Ceux dont on est sûr ne servent plus (null : chez qui que ce soit). */ void oublier(String vers) { departs.removeIf(d -> d.getBoolean("recu") && (vers == null || d.getString("vers").equals(vers))); }
    List<String> doutes(String vers) { return departs.stream().filter(d -> d.getString("vers").equals(vers) && !d.getBoolean("recu")).map(d -> d.getString("id")).toList(); }
    private static void noter(LinkedHashSet<String> l, String id) { l.add(id); while (l.size() > VUS) l.remove(l.iterator().next()); }
    private void verse(ListTag sac, long n) { k = Math.max(k, n) + 1; CompoundTag a = new CompoundTag(); a.put("sac", sac); a.putLong("k", k); arrives.add(a); }
    /** false : déjà reçu, ou refusé pour toujours. */
    boolean arriver(String id, ListTag sac, long n) { if (vus.contains(id) || jures.contains(id)) return false; noter(vus, id); oublier(null); verse(sac, n); return true; }
    /** L'autre demande si on a reçu ceci. true : jamais, et on jure de ne plus l'accepter ; il peut le reprendre. */
    boolean jurer(String id) { if (vus.contains(id)) return false; noter(jures, id); return true; }
    /** Il a juré ne l'avoir jamais eu : c'est de nouveau à nous. */
    boolean reprendre(String id, long n) { for (CompoundTag d : departs) if (d.getString("id").equals(id)) { departs.remove(d); verse(d.getList("sac", Tag.TAG_COMPOUND), n); return true; } return false; }
    /** À qui d'autre que `vers` on a donné sans savoir s'il l'a : il faut tirer ça au clair, le joueur est ailleurs. */
    boolean trouble(String vers) { return departs.stream().anyMatch(d -> !d.getBoolean("recu") && !d.getString("vers").equals(vers)); }
    /** L'univers à qui on l'a donné en dernier, ou vide. */
    String chez() { return departs.isEmpty() ? "" : departs.getLast().getString("vers"); }
}
