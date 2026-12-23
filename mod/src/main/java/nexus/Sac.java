package nexus;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;
import net.minecraft.nbt.*;

/**
 * Le sac est au joueur, pas à un univers : son jeu en garde l'état signé (nexus/sacs/JOUEUR.sac) et le présente partout où il entre.
 *   parts   clé publique d'un univers → {t, combien de chaque chose y a été prise (+) ou laissée (−)}. Lui seul écrit la sienne, avec un numéro t qui monte.
 * Ce que le joueur possède est la somme des parts. Deux versions qui se rencontrent, même nées chacune de leur côté : la plus récente de chaque part, puis la somme. Rien ne se perd, rien ne compte deux fois.
 * Une somme négative, c'est ce qui a servi deux fois avant que les univers ne se parlent : une dette, reprise dès que le joueur en a de nouveau.
 */
final class Sac {
    private static final org.slf4j.Logger JOURNAL = com.mojang.logging.LogUtils.getLogger();
    static final int MAX = 8 << 20; private static final int PARTS = 256; private static final byte[] ENTETE = "nexus/sac/1\n".getBytes(StandardCharsets.UTF_8);
    /** L'expérience se compte comme le reste, en points. */
    static final long XP = 0;
    /** Ce qui change sans que ce soit un autre objet : hors du compte. */
    static final Set<String> ETAT = Set.of("nexus:cachet", "nexus:donnees", "nexus:rot", "nexus:debut", "nexus:debut_n", "minecraft:damage", "minecraft:container", "minecraft:bundle_contents", "minecraft:charged_projectiles", "minecraft:enchantments", "minecraft:custom_name", "minecraft:repair_cost", "minecraft:lore", "minecraft:trim", "minecraft:dyed_color", "minecraft:writable_book_content");
    record Part(long t, String nom, Map<Long, Integer> n) {}

    /** Le passeport : joueur, nom, donnees (comme dans une sauvegarde), defs (les pièces d'univers citées) ; passage, s'il est en train de franchir une porte. */
    final CompoundTag t; final Map<String, Part> parts; /** La clé de l'univers qui l'a écrit. */ final String par;
    private Sac(CompoundTag t, String par) { this.t = t; this.par = par; parts = parts(t.getCompound("parts")); }

    // --- écrire, lire ---------------------------------------------------------------------------------------------------
    static CompoundTag parts(Map<String, Part> m) { CompoundTag o = new CompoundTag(); m.forEach((k, p) -> { CompoundTag c = nombres(p.n); c.putLong("t", p.t); c.putString("u", p.nom); o.put(k, c); }); return o; }
    static Map<String, Part> parts(CompoundTag o) { Map<String, Part> m = new TreeMap<>(); for (String k : o.getAllKeys()) { CompoundTag c = o.getCompound(k); if (Lien.cleBonne(k) && m.size() < PARTS) m.put(k, new Part(c.getLong("t"), c.getString("u"), nombres(c))); } return m; }
    static CompoundTag nombres(Map<Long, Integer> m) { CompoundTag c = new CompoundTag(); c.putLongArray("k", m.keySet().stream().mapToLong(x -> x).toArray()); c.putIntArray("n", m.values().stream().mapToInt(x -> x).toArray()); return c; }
    static Map<Long, Integer> nombres(CompoundTag c) { Map<Long, Integer> m = new HashMap<>(); long[] k = c.getLongArray("k"); int[] n = c.getIntArray("n"); for (int i = 0; i < Math.min(k.length, n.length); i++) if (n[i] != 0) m.put(k[i], n[i]); return m; }
    /** Signé par cet univers. */
    static byte[] ecrire(CompoundTag t) throws IOException { t.putString("par", Origine.publique()); byte[] b = Voisins.octets(t), s = Origine.signer(suite(ENTETE, b)); return suite(s, b); }
    private static byte[] suite(byte[] a, byte[] b) { byte[] r = Arrays.copyOf(a, a.length + b.length); System.arraycopy(b, 0, r, a.length, b.length); return r; }
    /** null : illisible, à quelqu'un d'autre, ou pas signé par l'univers qu'il nomme. */
    static Sac lire(byte[] b, UUID joueur) {
        if (b.length <= 64 || b.length > MAX) return null;
        try {
            byte[] c = Arrays.copyOfRange(b, 64, b.length); CompoundTag t = lire(c); String par = t.getString("par");
            if (!t.hasUUID("joueur") || !t.getUUID("joueur").equals(joueur) || !Origine.signe(par, suite(ENTETE, c), Arrays.copyOf(b, 64))) return null; Origine.verifier(t); return new Sac(t, par);
        } catch (IOException | RuntimeException e) { JOURNAL.warn("Sac illisible : {}", e.toString()); return null; }
    }
    static CompoundTag lire(byte[] b) throws IOException { return NbtIo.readCompressed(new ByteArrayInputStream(b), NbtAccounter.create(8L * MAX)); }

    // --- compter --------------------------------------------------------------------------------------------------------
    private static CompoundTag nu(CompoundTag c) { CompoundTag o = c.getCompound("components"); return o.contains("nexus:origine") ? o.getCompound("nexus:origine") : c; }
    static long cle(CompoundTag c) { c = nu(c); CompoundTag k = c.getCompound("components").copy(); ETAT.forEach(k::remove); long x = Long.parseUnsignedLong(Univers.empreinte((c.getString("id") + k).getBytes(StandardCharsets.UTF_8)).substring(0, 16), 16); return x == XP ? 1 : x; }
    /** Tout ce que l'objet est et de quel univers il vient, sauf combien et lesquels : on reprend plutôt ce qui est en trop que ce qui y ressemble. */
    private static String fin(CompoundTag b) { CompoundTag c = nu(b), k = c.getCompound("components").copy(), o = b.getCompound("components").getCompound("nexus:cachet"); if (o.isEmpty()) o = k.getCompound("nexus:cachet"); String u = o.getString("o"); k.remove("nexus:cachet"); return c.getString("id") + k + (u.equals(Origine.publique()) ? "" : u); }
    /** Chaque chose, où qu'elle soit rangée, même dans une boîte. */
    static Map<Long, Integer> compter(CompoundTag d) { Map<Long, Integer> m = new HashMap<>(); Origine.corps(d, c -> m.merge(cle(c), c.getInt("count"), Integer::sum), 0); int x = points(d.getInt("XpLevel"), d.getFloat("XpP")); if (x > 0) m.put(XP, x); return m; }
    static Map<Long, Integer> plus(Map<Long, Integer> a, Map<Long, Integer> b, int signe) { Map<Long, Integer> m = new HashMap<>(a); b.forEach((k, n) -> { if (m.merge(k, signe * n, Integer::sum) == 0) m.remove(k); }); return m; }
    static Map<Long, Integer> somme(Map<String, Part> l) { Map<Long, Integer> m = new HashMap<>(); for (Part p : l.values()) m = plus(m, p.n, 1); return m; }
    /** Retient la plus récente de chaque part, sauf la nôtre : elle est ici. true : on a appris quelque chose. */
    static boolean fondre(Map<String, Part> ici, Map<String, Part> venues, String moi) {
        boolean neuf = false; for (var e : venues.entrySet()) { Part la = ici.get(e.getKey()); if (e.getKey().equals(moi) || la != null && la.t >= e.getValue().t || la == null && ici.size() >= PARTS) continue; ici.put(e.getKey(), e.getValue()); neuf = true; } return neuf;
    }

    private static int besoin(int l) { return l >= 30 ? 112 + (l - 30) * 9 : l >= 15 ? 37 + (l - 15) * 5 : 7 + l * 2; }
    static int points(int l, float p) { double x = l <= 16 ? l * (double) l + 6 * l : l <= 31 ? 2.5 * l * l - 40.5 * l + 360 : 4.5 * l * l - 162.5 * l + 2220; return (int) Math.min(2e9, x + Math.round(Math.clamp(p, 0f, 1f) * besoin(l))); }
    static void points(CompoundTag d, int n) { int l = 0; while (l < 30000 && points(l + 1, 0) <= n) l++; d.putInt("XpLevel", l); d.putFloat("XpP", (n - points(l, 0)) / (float) besoin(l)); d.putInt("XpTotal", n); }

    // --- le compte d'un joueur, dans un univers -----------------------------------------------------------------------------
    /** Les parts des autres univers, ce qu'il a eu deux fois (`dette`), notre part telle qu'on l'a dite (t : son numéro). */
    static class Compte {
        Map<String, Part> autres = new TreeMap<>(); Map<Long, Integer> dette = Map.of(); Part moi; long t;
        static Compte lire(CompoundTag n) { Compte c = new Compte(); c.t = n.getLong("t"); c.autres = parts(n.getCompound("parts")); c.dette = nombres(n.getCompound("dette")); return c; }
        CompoundTag ecrire(long t) { CompoundTag n = new CompoundTag(); n.put("parts", parts(autres)); n.put("dette", nombres(dette)); n.putLong("t", t); return n; }
        /** Ce qu'il a pris ou laissé ici : tout ce qu'il a, moins ce que les autres expliquent. */
        Map<Long, Integer> part(CompoundTag d) { return plus(plus(compter(d), dette, -1), somme(autres), -1); }
        /** Dit notre part, avec un numéro neuf. */
        void dire(CompoundTag t, long heure, String nom) { this.t = Math.max(heure, this.t + 1); moi = new Part(this.t, nom, part(t.getCompound("donnees"))); poser(t); }
        void poser(CompoundTag t) { Map<String, Part> l = new TreeMap<>(autres); l.put(Origine.publique(), moi); t.put("parts", parts(l)); }
        /** Retient ce que d'autres savent. `d` : ce qu'il a. Rend le compte qu'il doit avoir ; null : rien de neuf. */
        Map<Long, Integer> fondre(CompoundTag d, Map<String, Part> venues, String moi) { Map<Long, Integer> ici = part(d); if (venues.get(moi) != null) t = Math.max(t, venues.get(moi).t); return Sac.fondre(autres, venues, moi) ? plus(ici, somme(autres), 1) : null; }
        /** Ce qu'il a de trop par rapport au compte est une dette ; ce qui lui manque (négatif) reste à lui rendre dès qu'on saura le refaire. */
        void devoir(CompoundTag d, Map<Long, Integer> cible) { dette = plus(compter(d), cible, -1); }
        /** Le compte y est déjà ? */
        static boolean juste(CompoundTag d, Map<Long, Integer> cible) { Map<Long, Integer> a = new HashMap<>(cible); a.values().removeIf(n -> n < 0); return a.equals(compter(d)); }
    }

    // --- ajuster --------------------------------------------------------------------------------------------------------
    /** Change le moins possible dans `d` pour que le compte y soit : ce qui manque vient de `source`, une autre version du sac. Ce qu'aucune des deux n'a plus, mais que le compte dit, est refait d'après son nom. */
    static void ajuster(CompoundTag d, Map<Long, Integer> cible, CompoundTag source) {
        Map<Long, Integer> trop = new HashMap<>(), manque = new HashMap<>(); plus(cible, compter(d), -1).forEach((k, n) -> { if (k == XP) return; if (n > 0) manque.put(k, n); else trop.put(k, -n); });
        int xp = Math.max(0, cible.getOrDefault(XP, 0)); if (xp != points(d.getInt("XpLevel"), d.getFloat("XpP"))) points(d, xp);
        Set<String> ici = new HashSet<>(), la = new HashSet<>(); if (!trop.isEmpty() || !manque.isEmpty()) { Origine.corps(d, c -> ici.add(fin(c)), 0); Origine.corps(source, c -> la.add(fin(c)), 0); }
        ListTag reste = new ListTag(); for (boolean tous : new boolean[]{false, true}) for (String k : List.of("Inventory", "EnderItems")) if (trop.values().stream().anyMatch(n -> n > 0)) d.put(k, retirer(d.getList(k, Tag.TAG_COMPOUND), false, trop, tous ? Set.of() : la, reste));
        ListTag l = d.getList("Inventory", Tag.TAG_COMPOUND); for (boolean tous : new boolean[]{false, true}) for (String k : List.of("Inventory", "EnderItems")) if (manque.values().stream().anyMatch(n -> n > 0)) for (Tag x : source.getList(k, Tag.TAG_COMPOUND)) prendre((CompoundTag) x, manque, tous ? Set.of() : ici, l);
        manque.forEach((k, n) -> { if (n <= 0) return; CompoundTag c = refaire(k); if (c == null) { JOURNAL.warn("Sac : {} objets ({}) ne sont dans aucune version, ils restent dus", n, Long.toHexString(k)); return; } for (int r = n; r > 0; r -= 64) { c.putInt("count", Math.min(64, r)); libre(c, l); } });
        l.addAll(reste); d.put("Inventory", l);
    }
    private static final Map<Long, CompoundTag> NOMS = new ConcurrentHashMap<>();
    /** Un objet neuf, d'après sa clé : tout ce qui n'est que son nom (les objets du jeu et des mods, les pièces d'univers). null : une potion, un livre… */
    private static CompoundTag refaire(long k) {
        if (NOMS.isEmpty()) for (var i : net.minecraft.core.registries.BuiltInRegistries.ITEM.keySet()) nommer(i.toString(), ""); CompoundTag c = NOMS.get(k); if (c == null) { for (String p : Catalogue.venues().keySet()) nommer("nexus:piece", Univers.base(p)); c = NOMS.get(k); } return c == null ? null : c.copy();
    }
    private static void nommer(String id, String piece) { CompoundTag c = new CompoundTag(), o = new CompoundTag(); c.putString("id", id); if (!piece.isEmpty()) { o.putString("nexus:piece", piece); c.put("components", o); } NOMS.put(cle(c), c); }
    /** Ce qui est de trop s'en va, d'abord ce que l'autre version n'a pas. Une boîte retirée laisse ce qu'elle contenait. */
    private static ListTag retirer(ListTag l, boolean range, Map<Long, Integer> trop, Set<String> garder, ListTag reste) {
        ListTag r = new ListTag();
        for (Tag x : l) {
            CompoundTag c = range ? ((CompoundTag) x).getCompound("item") : (CompoundTag) x, k = c.getCompound("components"); boolean g = garder.contains(fin(c));
            for (String b : List.of("minecraft:container", "minecraft:bundle_contents", "minecraft:charged_projectiles")) if (k.contains(b)) k.put(b, retirer(k.getList(b, Tag.TAG_COMPOUND), b.endsWith("container"), trop, garder, reste));
            int n = c.getInt("count"), m = g ? 0 : Math.min(n, trop.getOrDefault(cle(c), 0)); if (m > 0) trop.merge(cle(c), -m, Integer::sum); if (m < n) { c.putInt("count", n - m); r.add(x); continue; }
            for (String b : List.of("minecraft:container", "minecraft:bundle_contents", "minecraft:charged_projectiles")) for (Tag y : k.getList(b, Tag.TAG_COMPOUND)) libre(b.endsWith("container") ? ((CompoundTag) y).getCompound("item") : (CompoundTag) y, reste);
        }
        return r;
    }
    /** Case 255 : pas de place à lui, il est rangé où il y en a, ou posé par terre. */
    private static void libre(CompoundTag c, ListTag l) { c = c.copy(); c.putByte("Slot", (byte) 255); l.add(c); }
    /** Prend dans une pile ce qui manque, et dans ce qu'elle contient. */
    private static void prendre(CompoundTag c, Map<Long, Integer> manque, Set<String> deja, ListTag l) {
        int n = deja.contains(fin(c)) ? 0 : Math.min(c.getInt("count"), manque.getOrDefault(cle(c), 0)); CompoundTag o = c.copy(), k = o.getCompound("components");
        if (n > 0) { manque.merge(cle(c), -n, Integer::sum); o.putInt("count", n); }
        for (String b : List.of("minecraft:container", "minecraft:bundle_contents", "minecraft:charged_projectiles")) {
            if (!k.contains(b)) continue; boolean range = b.endsWith("container"); ListTag dedans = new ListTag(), r = new ListTag(); for (Tag y : k.getList(b, Tag.TAG_COMPOUND)) { dedans.clear(); prendre(range ? ((CompoundTag) y).getCompound("item") : (CompoundTag) y, manque, deja, dedans); if (n == 0) { l.addAll(dedans); continue; } boolean un = true; for (Tag z : dedans) { CompoundTag q = (CompoundTag) z; q.remove("Slot"); if (!un) { libre(q, l); continue; } un = false; if (range) { CompoundTag s = ((CompoundTag) y).copy(); s.put("item", q); r.add(s); } else r.add(q); } }
            k.put(b, r);
        }
        if (n > 0) libre(o, l);
    }

    // --- la poche : ce que garde le jeu du joueur, hors de tout monde ----------------------------------------------------------
    private static final Map<UUID, byte[]> POCHE = new ConcurrentHashMap<>(); private static final Set<UUID> A_ECRIRE = ConcurrentHashMap.newKeySet();
    private static final ExecutorService FIL = Executors.newSingleThreadExecutor(x -> { Thread f = new Thread(x, "nexus-poche"); f.setDaemon(true); return f; });
    static { Runtime.getRuntime().addShutdownHook(new Thread(() -> { FIL.shutdown(); try { FIL.awaitTermination(5, TimeUnit.SECONDS); } catch (InterruptedException e) { /* tant pis */ } }, "nexus-poche-fin")); }
    private static Path fichier(UUID u) { return Path.of("nexus", "sacs", u + ".sac").toAbsolutePath(); }
    static void ranger(UUID u, byte[] b) {
        POCHE.put(u, b); if (!A_ECRIRE.add(u)) return;
        try { FIL.execute(() -> { A_ECRIRE.remove(u); try { Path p = fichier(u); Files.createDirectories(p.getParent()); Voyage.ecrire(p, POCHE.get(u)); } catch (IOException e) { JOURNAL.error("Le sac ne s'écrit pas", e); } }); } catch (RejectedExecutionException e) { /* le jeu se ferme */ }
    }
    static byte[] poche(UUID u) { byte[] b = POCHE.get(u); if (b != null) return b; try { Path p = fichier(u); return Files.exists(p) && Files.size(p) <= MAX ? Files.readAllBytes(p) : new byte[0]; } catch (IOException e) { JOURNAL.error("Le sac ne se lit pas", e); return new byte[0]; } }
}
