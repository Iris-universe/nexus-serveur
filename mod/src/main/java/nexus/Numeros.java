package nexus;

import java.util.*;
import java.util.function.Supplier;
import net.minecraft.core.NonNullList;
import net.minecraft.core.component.*;
import net.minecraft.nbt.*;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.*;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.*;
import net.neoforged.neoforge.items.IItemHandler;

/**
 * Une pile venue d'ailleurs porte le numéro de chacun de ses exemplaires (Cachet) ; ici, ils suivent ce que le jeu fait des piles.
 *   séparer    chaque moitié prend les siens
 *   réunir     le jeu grossit une pile et rapetisse l'autre, dans un ordre ou dans l'autre : ce que l'une perd, l'autre le prend, dans le même tour
 *   copier     (mode créatif, commandes, structures) la copie n'a pas de cachet, l'original garde le sien
 * Rien ici ne touche au nombre d'objets. Une pile sans cachet (tout ce qui est d'ici) ne coûte rien.
 */
public final class Numeros {
    private static volatile Thread fil; private static MinecraftServer serveur;
    /** > 0 : quelqu'un fait le compte lui-même. */
    private static int hors;
    /** Perdus par une pile, pas encore repris ; et les piles à qui il en manque, la dernière d'abord. */
    private static final Map<Cachet, Cachet> LIBRES = new LinkedHashMap<>(); private static final ArrayDeque<ItemStack> ATTENDENT = new ArrayDeque<>();
    private static boolean mange;

    static void demarrer(MinecraftServer s) { arreter(); serveur = s; fil = s.getRunningThread(); }
    static void arreter() { fil = null; serveur = null; hors = 0; mange = false; LIBRES.clear(); ATTENDENT.clear(); MAINS.clear(); }
    private static boolean ici() { return Thread.currentThread() == fil; }
    static DataComponentType<Cachet> type() { return Registre.CACHET.get(); }
    static Cachet de(ItemStack s) { return s.isEmpty() ? null : s.get(type()); }
    private static Cachet suivi(ItemStack s) { Cachet k = de(s); return k == null || !k.numerote() ? null : k; }
    /** Change le nombre sans toucher aux numéros. */
    static void compter(ItemStack s, int n) { hors++; try { s.setCount(n); } finally { hors--; } }

    // --- ce que le jeu fait des piles (mixin/PilesMixin) -------------------------------------------------------------------
    /** Cette pile va passer à `n`. */
    public static void change(ItemStack s, PatchedDataComponentMap c, int avant, int n) {
        if (n == avant || hors > 0 || !ici() || c.isPatchEmpty()) return; Cachet k = c.get(type()); if (k == null || !k.numerote()) return; long[] v = k.n(); long la = Plages.n(v);
        if (n < avant) { if (la <= n) return; long[] g = Plages.premiers(v, n); c.set(type(), k.garder(g)); rendre(k.sans(g)); }
        else if (la < n) { Cachet p = puiser(k, n - la); if (p != null) { c.set(type(), k.plus(p)); la += Plages.n(p.n()); } if (la < n) attendre(s); }
    }
    private static void attendre(ItemStack s) { if (ATTENDENT.size() > 4096) ATTENDENT.removeLast(); ATTENDENT.addFirst(s); }
    private static Cachet puiser(Cachet k, long n) { Cachet l = LIBRES.get(k); if (l == null) return null; long[] g = Plages.premiers(l.n(), n); if (g.length == l.n().length && Arrays.equals(g, l.n())) LIBRES.remove(k); else LIBRES.put(k, l.sans(g)); return l.garder(g); }
    private static void rendre(Cachet l) {
        if (mange) { Sejour.clore(serveur, l); return; } LIBRES.merge(l, l, (a, b) -> a.plus(b)); remplir(l);
    }
    private static void remplir(Cachet l) {
        for (var i = ATTENDENT.iterator(); i.hasNext() && LIBRES.containsKey(l); ) { ItemStack s = i.next(); Cachet k = suivi(s); if (k == null) { i.remove(); continue; } if (!k.equals(l)) continue; long m = s.getCount() - Plages.n(k.n()); if (m > 0) { Cachet p = puiser(k, m); s.set(type(), k.plus(p)); m -= Plages.n(p.n()); } if (m <= 0) i.remove(); }
    }
    /** La fin du tour : ce que personne n'a repris a servi, ou s'est perdu dans une pile qu'on n'a pas vue grossir. */
    static void tour(MinecraftServer s) {
        if (!ici()) return; if (!LIBRES.isEmpty()) { for (Cachet l : List.copyOf(LIBRES.values())) remplir(l); for (Cachet l : LIBRES.values()) Sejour.de(s).perdre(l); LIBRES.clear(); } ATTENDENT.clear(); if (!MAINS.isEmpty()) creatifTour(s);
    }
    public static ItemStack separe(ItemStack s, Supplier<ItemStack> jeu) {
        if (!ici() || hors > 0 || suivi(s) == null) return jeu.get(); long[] v = suivi(s).n(); ItemStack r; hors++; try { r = jeu.get(); } finally { hors--; } if (r.isEmpty()) return r;
        long[] g = Plages.premiers(v, s.getCount()), d = Plages.premiers(Plages.moins(v, g), r.getCount()); Cachet k = r.get(type()); if (k == null) return r; r.set(type(), k.garder(d)); s.set(type(), k.garder(g)); return r;
    }
    /** Une copie, plus petite : les mêmes derniers numéros que ceux que l'original perdra. Plus grande : il lui en manque. */
    public static ItemStack copie(ItemStack s, int n, Supplier<ItemStack> jeu) {
        if (!ici() || hors > 0 || suivi(s) == null) return jeu.get(); ItemStack r; hors++; try { r = jeu.get(); } finally { hors--; } Cachet k = suivi(r); if (k == null) { if (n == 0 && r.isEmpty() && r != ItemStack.EMPTY) r.set(type(), suivi(s).garder(Plages.VIDE)); return r; }
        long la = Plages.n(k.n()); if (la > n) r.set(type(), k.garder(Plages.derniers(k.n(), n))); else if (la < n) attendre(r); return r;
    }
    public static <T> T sansCompter(Supplier<T> jeu) { if (!ici()) return jeu.get(); hors++; try { return jeu.get(); } finally { hors--; } }
    /** Mangé, bu, cassé : ces numéros ne reviendront pas. */
    public static <T> T use(Supplier<T> jeu) { if (!ici() || mange) return jeu.get(); mange = true; try { return jeu.get(); } finally { mange = false; } }
    static void fabrique(net.minecraft.world.Container grille, ItemStack fait) {
        if (!ici()) return; Cachet f = suivi(fait); for (int i = 0; i < grille.getContainerSize(); i++) { Cachet k = suivi(grille.getItem(i)); if (k == null) continue; long[] un = Plages.derniers(k.n(), 1); if (f != null && f.o.equals(k.o)) un = Plages.moins(un, f.n()); if (un.length > 0) Sejour.clore(serveur, k.garder(un)); }
    }

    // --- plusieurs piles à la fois : on compte avant, on répartit après ------------------------------------------------------
    /** Aucun numéro deux fois, et ceux qui manquent repris dans `avant`. */
    private static void repartir(Collection<ItemStack> piles, Map<Cachet, Cachet> avant) {
        Map<Cachet, long[]> pris = new HashMap<>(); List<ItemStack> manque = new ArrayList<>();
        for (ItemStack s : piles) { Cachet k = suivi(s); if (k == null || !avant.containsKey(k)) continue; long[] p = pris.getOrDefault(k, Plages.VIDE), g = Plages.premiers(Plages.moins(k.n(), p), s.getCount()); if (!Arrays.equals(g, k.n())) s.set(type(), k.garder(g)); pris.put(k, Plages.plus(p, g)); if (Plages.n(g) < s.getCount()) manque.add(s); }
        for (ItemStack s : manque) { Cachet k = suivi(s), a = avant.get(k); long[] g = Plages.premiers(Plages.moins(a.n(), pris.get(k)), s.getCount() - Plages.n(k.n())); if (g.length == 0) continue; s.set(type(), k.plus(a.garder(g))); pris.merge(k, g, Plages::plus); }
        pris.forEach((k, p) -> { Cachet l = LIBRES.get(k); if (l == null) return; l = l.sans(p); if (l.lots.isEmpty()) LIBRES.remove(k); else LIBRES.put(k, l); });
    }
    private static Map<Cachet, Cachet> tout(Collection<ItemStack> l) { Map<Cachet, Cachet> m = new HashMap<>(); for (ItemStack s : l) { Cachet k = suivi(s); if (k != null) m.merge(k, k, (a, b) -> a.plus(b)); } return m; }
    private static List<ItemStack> piles(AbstractContainerMenu m, Player j) { Set<ItemStack> l = Collections.newSetFromMap(new IdentityHashMap<>()); List<ItemStack> r = new ArrayList<>(); for (Slot s : m.slots) if (l.add(s.getItem())) r.add(s.getItem()); var i = j.getInventory(); for (int k = 0; k < i.getContainerSize(); k++) if (l.add(i.getItem(k))) r.add(i.getItem(k)); if (l.add(m.getCarried())) r.add(m.getCarried()); r.removeIf(ItemStack::isEmpty); return r; }
    /** Un clic dans un écran, quel qu'il soit : glisser sur dix cases, tout ramasser d'un coup… */
    public static void clic(AbstractContainerMenu m, Player j, ClickType t, Runnable jeu) {
        boolean copie = t == ClickType.CLONE && m.getCarried().isEmpty(); if (!ici()) { jeu.run(); return; } var avant = tout(piles(m, j)); jeu.run(); if (copie) nettoyer(m.getCarried()); if (!avant.isEmpty()) repartir(piles(m, j), avant);
    }
    /** Une machine ou un coffre, par un entonnoir ou un tuyau (IItemHandler). */
    public static ItemStack casier(IItemHandler h, int i, ItemStack s, boolean essai, Supplier<ItemStack> jeu) {
        if (!ici()) return jeu.get(); if (essai) return sansCompter(jeu); List<ItemStack> l = new ArrayList<>(); if (i >= 0 && i < h.getSlots()) l.add(h.getStackInSlot(i)); l.add(s); var avant = tout(l); if (avant.isEmpty()) return jeu.get();
        ItemStack r = sansCompter(jeu); l.clear(); l.add(h.getStackInSlot(i)); if (r != l.get(0)) l.add(r); repartir(l, avant); return r;
    }

    // --- le mode créatif : le jeu du joueur décide, sans dire les numéros ------------------------------------------------------
    /** Ce qui a quitté son sac par l'écran du créatif : c'est au bout de sa souris, avec ses numéros. `attend` : posé avant d'être pris (deux cases échangées). */
    private static final class Main { final List<ItemStack> sortis = new ArrayList<>(), attend = new ArrayList<>(); int fin; }
    private static final Map<UUID, Main> MAINS = new HashMap<>();
    public static void creatifPose(ServerPlayer j, Slot c, ItemStack s) { ItemStack a = c.getItem(); if (marque(a)) { Main m = MAINS.computeIfAbsent(j.getUUID(), x -> new Main()); if (m.sortis.size() >= 256) m.sortis.remove(0); m.sortis.add(a.copy()); m.attend.removeIf(x -> x.isEmpty() || retrouver(m, x)); } if (marque(s)) { Main m = MAINS.computeIfAbsent(j.getUUID(), x -> new Main()); if (!retrouver(m, s)) { m.attend.add(s); m.fin = j.server.getTickCount() + 4; } } }
    public static void creatifJette(ServerPlayer j, ItemStack s) { if (!marque(s)) return; Main m = MAINS.computeIfAbsent(j.getUUID(), x -> new Main()); if (!retrouver(m, s) && !entame(s)) nettoyer(s); }
    private static boolean entame(ItemStack s) { Cachet k = suivi(s); return k != null && !k.lots.isEmpty(); }
    /** L'original qu'il avait pris : la même chose, avec ses numéros. true : il y est tout entier. */
    private static boolean retrouver(Main m, ItemStack s) {
        Cachet eu = suivi(s); if (eu != null && !m.attend.contains(s)) { eu = null; s.set(type(), suivi(s).garder(Plages.VIDE)); } int n = s.getCount() - (eu == null ? 0 : (int) Plages.n(eu.n())); Cachet k = eu;
        for (int i = m.sortis.size() - 1; i >= 0 && n > 0; i--) { ItemStack a = m.sortis.get(i); if (!ItemStack.isSameItemSameComponents(a, s)) continue; ItemStack q = a.split(Math.min(n, a.getCount())); n -= q.getCount(); if (a.isEmpty()) m.sortis.remove(i); Cachet c = suivi(q); k = k == null || c == null ? c : k.plus(c); s.applyComponents(q.getComponentsPatch()); if (k != null) s.set(type(), k); }
        return n <= 0;
    }
    private static void creatifTour(MinecraftServer s) { MAINS.entrySet().removeIf(e -> s.getPlayerList().getPlayer(e.getKey()) == null); for (Main m : MAINS.values()) if (!m.attend.isEmpty()) { boolean fin = s.getTickCount() >= m.fin; m.attend.removeIf(x -> x.isEmpty() || retrouver(m, x) || fin && fini(x)); } }
    /** Personne n'a pris l'original : c'est une copie. Pris à moitié : le reste se règle avec le sac (Sejour). */
    private static boolean fini(ItemStack s) { if (!entame(s)) nettoyer(s); return true; }

    // --- retirer les cachets d'une copie ------------------------------------------------------------------------------------
    /** Un cachet quelque part : dessus, ou dans ce qu'elle contient. */
    static boolean marque(ItemStack s) {
        if (s.isEmpty() || s.getComponentsPatch().isEmpty()) return false; if (s.get(type()) != null) return true; for (ItemStack x : dedans(s)) if (marque(x)) return true;
        for (TypedDataComponent<?> c : s.getComponents()) if (c.value() instanceof CustomData d && contient(d.getUnsafe())) return true; return false;
    }
    static List<ItemStack> dedans(ItemStack s) {
        List<ItemStack> l = new ArrayList<>(); ItemContainerContents c = s.get(DataComponents.CONTAINER); if (c != null) c.nonEmptyItems().forEach(l::add); BundleContents b = s.get(DataComponents.BUNDLE_CONTENTS); if (b != null) b.items().forEach(l::add); ChargedProjectiles p = s.get(DataComponents.CHARGED_PROJECTILES); if (p != null) l.addAll(p.getItems()); return l;
    }
    /** Les piles rangées dans celle-ci, à changer sur place ; `fermer` les y remet. */
    static List<ItemStack> ouvrir(ItemStack s, List<Runnable> fermer) {
        ItemContainerContents c = s.get(DataComponents.CONTAINER); BundleContents b = s.get(DataComponents.BUNDLE_CONTENTS); ChargedProjectiles p = s.get(DataComponents.CHARGED_PROJECTILES); List<ItemStack> l = new ArrayList<>();
        if (c != null && c.getSlots() > 0) { NonNullList<ItemStack> x = NonNullList.withSize(c.getSlots(), ItemStack.EMPTY); c.copyInto(x); l.addAll(x); fermer.add(() -> s.set(DataComponents.CONTAINER, ItemContainerContents.fromItems(x))); }
        if (b != null && !b.isEmpty()) { List<ItemStack> x = b.itemCopyStream().toList(); l.addAll(x); fermer.add(() -> s.set(DataComponents.BUNDLE_CONTENTS, new BundleContents(x))); }
        if (p != null && !p.isEmpty()) { List<ItemStack> x = p.getItems().stream().map(ItemStack::copy).toList(); l.addAll(x); fermer.add(() -> s.set(DataComponents.CHARGED_PROJECTILES, ChargedProjectiles.of(x))); }
        l.removeIf(ItemStack::isEmpty); return l;
    }
    public static ItemStack nettoyer(ItemStack s) {
        if (!marque(s)) return s; s.remove(type()); List<Runnable> f = new ArrayList<>(); List<ItemStack> l = ouvrir(s, f); if (l.stream().anyMatch(Numeros::marque)) { l.forEach(Numeros::nettoyer); f.forEach(Runnable::run); } nettoyerDonnees(s); return s;
    }
    @SuppressWarnings("unchecked") private static void nettoyerDonnees(ItemStack s) { for (TypedDataComponent<?> c : List.copyOf(s.getComponents().stream().toList())) if (c.value() instanceof CustomData d && contient(d.getUnsafe())) { CompoundTag t = d.copyTag(); nettoyer(t); s.set((DataComponentType<CustomData>) c.type(), CustomData.of(t)); } }
    public static List<ItemStack> nettoyer(List<ItemStack> l) { l.forEach(Numeros::nettoyer); return l; }
    static boolean contient(Tag t) { if (t instanceof CompoundTag c) { if (c.contains("nexus:cachet")) return true; for (String k : c.getAllKeys()) if (contient(c.get(k))) return true; } else if (t instanceof ListTag l && l.getElementType() != Tag.TAG_STRING) for (Tag x : l) if (contient(x)) return true; return false; }
    public static boolean contientCopie(CompoundTag t) { return contient(t); }
    public static CompoundTag nettoyer(CompoundTag t) { if (t != null && contient(t)) partout(t, (c, k) -> null); return t; }
    /** Pour /clone : ce qu'un bloc garde de l'objet qu'il était. */
    public static DataComponentMap nettoyer(DataComponentMap m) { ItemStack s = new ItemStack(net.minecraft.world.item.Items.STONE); s.applyComponents(m); return marque(s) ? DataComponentMap.builder().addAll(m.filter(x -> x != type())).build() : m; }
    /** Chaque cachet écrit dans ces données, même dans une boîte ou un cubion ; `f` reçoit l'objet et son cachet, et rend le nouveau (null : aucun). */
    static void partout(Tag t, java.util.function.BiFunction<CompoundTag, Cachet, Cachet> f) {
        if (t instanceof ListTag l) { if (l.getElementType() != Tag.TAG_STRING) l.forEach(x -> partout(x, f)); return; } if (!(t instanceof CompoundTag c)) return;
        for (String n : List.copyOf(c.getAllKeys())) if (n.equals("components") && c.get(n) instanceof CompoundTag k) { for (String m : List.copyOf(k.getAllKeys())) if (!m.equals("nexus:cachet")) partout(k.get(m), f); } else partout(c.get(n), f);
        CompoundTag k = c.getCompound("components"); if (k.contains("nexus:cachet")) { Cachet a = Cachet.lire(k.getCompound("nexus:cachet")), b = f.apply(c, a); if (b == null) k.remove("nexus:cachet"); else if (b != a) k.put("nexus:cachet", b.ecrire()); if (k.isEmpty()) c.remove("components"); }
        c.remove("nexus:cachet"); // ailleurs que sur un objet : écrit de travers
    }
    /** /data : ce qui y était déjà y reste, le reste est une copie. */
    public static CompoundTag modifie(CompoundTag avant, CompoundTag t) {
        if (!contient(t)) return t; Map<Cachet, long[]> la = new HashMap<>(); partout(avant.copy(), (c, k) -> { la.merge(k, k.n(), Plages::plus); return k; });
        partout(t, (c, k) -> { long[] v = la.get(k); if (v == null) return null; if (!k.numerote()) return k; long[] g = Plages.commun(k.n(), v); la.put(k, Plages.moins(v, g)); return g.length == 0 ? null : k.garder(g); }); return t;
    }
    private Numeros() {}
}
