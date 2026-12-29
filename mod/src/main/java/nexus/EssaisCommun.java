package nexus;

import java.util.*;
import net.minecraft.gametest.framework.*;
import net.minecraft.nbt.*;
import net.neoforged.neoforge.gametest.*;

/** L'inventaire commun ne double rien et ne perd rien : les règles (Depot), avec un réseau qui perd des mots et des univers qui tombent n'importe quand. */
@GameTestHolder("nexus")
@PrefixGameTestTemplate(false)
public class EssaisCommun {
    /** Un univers réduit à un joueur, un coffre et un tas de diamants. `d*` : ce qui est sur le disque. */
    private static final class U {
        final String nom; Depot f = new Depot(); CompoundTag df = f.ecrire(); int sac, coffre, dsac, dcoffre; long n, dn; boolean ici, allume = true; U(String x) { nom = x; }
        void ecrire() { df = f.ecrire().copy(); } void sauver() { dsac = sac; dn = n; dcoffre = coffre; }
        void tomber() { allume = false; ici = false; } void rallumer() { allume = true; f = Depot.lire(df.copy()); sac = dsac; n = dn; coffre = dcoffre; }
        static int compter(ListTag l) { int k = 0; for (Tag x : l) k += ((CompoundTag) x).getInt("d"); return k; }
        static ListTag tas(int d) { ListTag l = new ListTag(); if (d > 0) { CompoundTag c = new CompoundTag(); c.putInt("d", d); l.add(c); } return l; }
        /** Tout ce que cet univers croit avoir, sans ce qu'il a donné. */
        int tout() { int s = f.vider(n) ? 0 : sac; for (ListTag a : f.verser(n)) s += compter(a); return s + coffre; }
        void appliquer() { if (!f.retard(n)) return; if (f.vider(n)) sac = 0; for (ListTag a : f.verser(n)) sac += compter(a); n = f.k; } // rien ne s'écrit : après une panne, la fiche le redonne
        /** Ce que répond Commun.dire. */
        CompoundTag dire(String de, boolean donne, Collection<String> vus, Collection<String> jures, List<String> doutes) {
            CompoundTag r = new CompoundTag(); ListTag non = new ListTag(); for (String x : doutes) if (f.jurer(x)) non.add(StringTag.valueOf(x)); ecrire(); r.put("inconnus", non); if (ici) { r.putBoolean("ici", true); return r; }
            f.su(de, vus); for (String x : jures) f.reprendre(x, n); ecrire(); CompoundTag d = f.redire(de); if (d == null) { int s = f.vider(n) ? 0 : sac; for (ListTag a : f.verser(n)) s += compter(a); if (s == 0) return r; if (!donne) { r.putBoolean("reste", true); return r; } sauver(); d = f.partir(de, tas(s), n); ecrire(); } r.putString("id", d.getString("id")); r.put("sac", d.getList("sac", Tag.TAG_COMPOUND).copy()); return r;
        }
        void recevoir(String de, List<String> doutes, CompoundTag r) {
            Set<String> non = new HashSet<>(); for (Tag x : r.getList("inconnus", Tag.TAG_STRING)) non.add(x.getAsString()); for (String d : doutes) if (non.contains(d)) f.reprendre(d, n); else f.su(de, List.of(d)); if (!r.getBoolean("ici") && !r.getBoolean("reste") && !r.contains("id")) f.oublier(de); if (r.contains("id")) f.arriver(r.getString("id"), r.getList("sac", Tag.TAG_COMPOUND), n); ecrire(); if (ici) appliquer();
        }
    }
    /** Le joueur est ailleurs, mais `v` a donné à un troisième sans savoir s'il l'a : il lui demande, sans rien prendre. */
    private static void chasser(U v, String pour, List<U> l, java.util.function.BooleanSupplier perdu) { if (v.f.trouble(pour)) for (U w : l) if (w != v && w.allume && !v.f.doutes(w.nom).isEmpty()) { List<String> d = List.copyOf(v.f.doutes(w.nom)); CompoundTag r = w.dire(v.nom, false, List.copyOf(v.f.vus), List.copyOf(v.f.jures), d); if (!perdu.getAsBoolean()) v.recevoir(w.nom, d, r); } }
    private record Mot(U de, U a, List<String> doutes, CompoundTag r) {}

    @GameTest(template = "vide", timeoutTicks = 400) public static void rien_ne_double_rien_ne_se_perd(GameTestHelper h) {
        int passages = 0, pannes = 0, perdus = 0; for (int graine = 0; graine < 3000; graine++) {
            Random x = new Random(graine); List<U> l = List.of(new U("a"), new U("b"), new U("c")); int total = 0; for (U u : l) { u.sac = x.nextInt(9); u.coffre = x.nextInt(9); u.sauver(); total += u.sac + u.coffre; } List<Mot> enRoute = new ArrayList<>(); U ou = null;
            for (int pas = 0; pas < 60; pas++) { U u = l.get(x.nextInt(3)); switch (x.nextInt(9)) {
                case 0, 1 -> { if (ou != null && ou.allume) { ou.ici = false; ou.sauver(); } ou = u.allume ? u : null; if (ou != null) { ou.ici = true; ou.appliquer(); passages++; } } // il passe
                case 2 -> { if (ou != null && ou.allume && x.nextBoolean()) { int k = Math.min(ou.sac, x.nextInt(5)); ou.sac -= k; ou.coffre += k; } else if (ou != null && ou.allume) { int k = Math.min(ou.coffre, x.nextInt(5)); ou.coffre -= k; ou.sac += k; } }
                case 3, 4, 5 -> { if (ou != null && ou.allume) for (U v : l) if (v != ou && v.allume) { List<String> d = List.copyOf(ou.f.doutes(v.nom)); CompoundTag r = v.dire(ou.nom, true, List.copyOf(ou.f.vus), List.copyOf(ou.f.jures), d); if (x.nextInt(4) == 0) perdus++; else enRoute.add(new Mot(v, ou, d, r)); chasser(v, ou.nom, l, () -> x.nextInt(4) == 0); } }
                case 6 -> { if (!enRoute.isEmpty()) { Mot m = enRoute.remove(x.nextInt(enRoute.size())); if (m.a.allume) m.a.recevoir(m.de.nom, m.doutes, m.r); } } // dans le désordre
                case 7 -> { if (u.allume) { u.tomber(); pannes++; enRoute.removeIf(m -> m.a == u); if (ou == u) ou = null; } else u.rallumer(); }
                case 8 -> { if (u.allume) u.sauver(); }
            } }
            // le calme revient : il entre chez l'un, et tout le monde se parle
            enRoute.clear(); for (U u : l) { if (!u.allume) u.rallumer(); u.ici = false; } U u = l.get(x.nextInt(3)); u.ici = true; u.appliquer(); for (int i = 0; i < 6; i++) for (U v : l) if (v != u) { List<String> d = List.copyOf(u.f.doutes(v.nom)); u.recevoir(v.nom, d, v.dire(u.nom, true, List.copyOf(u.f.vus), List.copyOf(u.f.jures), d)); chasser(v, u.nom, l, () -> false); }
            int fin = l.stream().mapToInt(U::tout).sum(); h.assertTrue(fin == total, "graine " + graine + " : " + total + " diamants, puis " + fin); for (U v : l) if (v != u) h.assertTrue(v.tout() == v.coffre, "graine " + graine + " : il reste quelque chose chez " + v.nom); for (U v : l) h.assertTrue(!v.f.trouble(""), "graine " + graine + " : un départ reste en doute");
        }
        h.assertTrue(passages > 10_000 && pannes > 5000 && perdus > 5000, "pas assez d'essais : " + passages + " " + pannes + " " + perdus); h.succeed();
    }

    @GameTest(template = "vide") public static void un_depart_ne_compte_qu_une_fois(GameTestHelper h) {
        Depot a = new Depot(), b = new Depot(); String id = a.partir("b", U.tas(5), 0).getString("id"); h.assertTrue(a.vider(0) && a.redire("b").getString("id").equals(id) && a.chez().equals("b"), "le même, redit jusqu'à ce qu'il soit vu");
        h.assertTrue(b.arriver(id, U.tas(5), 0) && !b.arriver(id, U.tas(5), 1) && b.verser(0).size() == 1 && b.verser(b.k).isEmpty(), "reçu une fois"); h.assertTrue(!b.jurer(id), "il l'a eu, il ne peut pas jurer"); Depot c = new Depot(); h.assertTrue(c.jurer(id) && c.jurer(id) && !c.arriver(id, U.tas(5), 0), "juré : même s'il arrive en retard, il n'entre plus");
        h.assertTrue(a.reprendre(id, a.k) && !a.reprendre(id, a.k) && a.verser(1).size() == 1 && a.chez().isEmpty(), "repris une fois"); Depot d = Depot.lire(a.ecrire()); h.assertTrue(d.k == a.k && d.base == a.base && d.arrives.equals(a.arrives) && d.ecrire().equals(a.ecrire()), "pareil une fois relu"); id = a.partir("b", U.tas(5), a.k).getString("id"); a.su("b", Set.of(id)); h.assertTrue(a.redire("b") == null && a.doutes("b").isEmpty() && a.chez().equals("b") && Depot.lire(a.ecrire()).redire("b") == null, "vu : plus redit, plus en doute, mais on sait où il est"); a.oublier("b"); h.assertTrue(a.chez().isEmpty(), "il n'y a plus rien");
        for (int i = 0; i < 1000; i++) b.jurer("x" + i); h.assertTrue(b.jures.size() == Depot.VUS, "la mémoire est bornée"); h.succeed();
    }

    /** Par défaut, rien ne passe. */
    @GameTest(template = "vide") public static void sans_reglage_rien_ne_passe(GameTestHelper h) {
        var r = Echanges.lire(new com.google.gson.JsonObject(), Echanges.de("personne")); h.assertTrue(r.donner().isEmpty() && r.accepter().isEmpty() && !r.synchroniser() && r.cadeaux().isEmpty() && !r.ecoute(), "" + r); var o = com.google.gson.JsonParser.parseString("{\"donner\":[\"nexus:score\"],\"cadeaux\":{\"usine:plaque\":{\"objet\":\"minecraft:iron_ingot\",\"par_jour\":4},\"minecraft:bread\":2}}").getAsJsonObject(); var s = Echanges.lire(o, r); h.assertTrue(s.donner().equals(Set.of("nexus:score")) && s.accepter().isEmpty() && s.ecoute() && s.cadeaux().get("minecraft:bread").equals(new Echanges.Cadeau("minecraft:bread", 2)), "" + s);
        h.assertTrue(Echanges.lire(new com.google.gson.JsonObject(), s).equals(s), "un voisin sans réglage prend celui de tous"); boolean non = false; try { Echanges.lire(com.google.gson.JsonParser.parseString("{\"donner\":[\"Mes Objets\"]}").getAsJsonObject(), r); } catch (IllegalArgumentException e) { non = true; } h.assertTrue(non, "un sujet mal nommé se dit"); h.succeed();
    }
}
