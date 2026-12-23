package nexus;

import java.util.*;
import net.minecraft.core.*;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.*;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.*;
import net.minecraft.tags.*;
import net.minecraft.world.item.*;
import net.neoforged.neoforge.common.Tags;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.items.IItemHandler;

/**
 * Le guichet du magasin dans une usine : ce qu'un tapis lui apporte est vendu sur le compte de son joueur, et il commande ce qui manque à la ligne montée avec lui.
 * Même prix, même délai et même plafond par jour qu'à l'écran du magasin. Il reprend la pierre et la terre pour rien ; ce que le magasin ne prend pas reste dans ses bacs, où une pince le reprend.
 * On lui montre un objet du magasin : il en garde une pile d'avance, pour qui vient en prendre (la foreuse de galerie, ses tuyaux).
 * Tout est dans son réglage : `compte`, `soute` (les bacs), `achats` (payés, en route), `stock` (arrivés). Repris en main, il emporte tout sauf le compte.
 */
final class Comptoir {
    static final int BACS = 27, AVANCE = 64; /** Changé par les essais seulement. */ static int delai = Magasin.DELAI; private static final String TUYAU = "nexus:tuyau", CHARBON = "minecraft:coal";
    static boolean est(Posee p) { var r = Univers.role(p.pose.id()); return r != null && r.comptoir(); }
    static UUID compte(Posee p) { return p.reglage.hasUUID("compte") ? p.reglage.getUUID("compte") : null; }
    /** Celui qui le pose en est le client. */
    static void signer(CadreBE b, ServerPlayer j) { if (!(j instanceof FakePlayer)) signer(b, j.getUUID(), j.getScoreboardName()); }
    static void signer(CadreBE b, UUID u, String nom) { for (Posee p : b.poses()) if (est(p) && compte(p) == null) { p.reglage.putUUID("compte", u); p.reglage.putString("client", nom); b.setChanged(); Automate.reveiller(b); } }
    static void clic(ServerPlayer j, CadreBE b, Posee p) {
        if (compte(p) == null && j.mayBuild()) signer(b, j); if (!j.getUUID().equals(compte(p))) { j.displayClientMessage(Component.literal("Au compte de " + p.reglage.getString("client")), true); return; }
        Banque q = Banque.de(j.server); j.displayClientMessage(Component.literal(q.solde(j.getUUID()) + " crédits · encore " + q.resteAVendre(j.getUUID(), jour((ServerLevel) b.getLevel())) + " à vendre aujourd'hui"), true);
    }
    private static long jour(ServerLevel l) { return l.getServer().overworld().getDayTime() / 24000; }
    /** Ce que coûtent n de ces objets (Convoi.cle) ; 0 : le magasin n'en a pas. Deux tuyaux pour un crédit, comme leur cuivre ; deux charbons aussi. */
    static long prix(String cle, int n) { if (cle.equals(TUYAU) || cle.equals(CHARBON)) return (n + 1) / 2; String k = cle.startsWith("=") ? cle.substring(1) : cle.startsWith("nexus:") ? cle.substring(6) : ""; return k.isEmpty() ? 0 : (long) Catalogue.prix(k) * n; }

    // --- ce qu'on lui apporte ------------------------------------------------------------------------------------------------------------------------
    private static final List<TagKey<Item>> GRAVATS = List.of(Tags.Items.COBBLESTONES, Tags.Items.STONES, Tags.Items.GRAVELS, ItemTags.DIRT, Tags.Items.SANDS, Tags.Items.SANDSTONE_BLOCKS);
    private static boolean gravat(ItemStack s) { for (var t : GRAVATS) if (s.is(t)) return true; return false; }
    /** Rend ce qu'il ne prend pas. */
    private static ItemStack prendre(ServerLevel l, CadreBE b, Posee p, ItemStack s, boolean essai) {
        ItemStack r = s.copy(); Ligne x = ligne(l, b, p); if (x != null) { r = x.mettre(r, essai); if (!essai && r.getCount() < s.getCount()) Chaine.de(l).reveiller(x); } if (r.isEmpty()) return ItemStack.EMPTY; UUID u = compte(p); var id = BuiltInRegistries.ITEM.getKey(r.getItem());
        if (u != null && r.getComponentsPatch().isEmpty()) {
            if (gravat(r)) return ItemStack.EMPTY; Integer v = id.getNamespace().equals("minecraft") ? Magasin.RACHAT.get(id.getPath()) : null;
            if (v != null) { Banque q = Banque.de(l.getServer()); int n = (int) Math.min(r.getCount(), Math.max(0, q.resteAVendre(u, jour(l)) / v)); if (n > 0) { if (!essai) { q.vendu(u, jour(l), (long) n * v); Automate.reveiller(b); } r.shrink(n); if (r.isEmpty()) return ItemStack.EMPTY; } }
        }
        List<ItemStack> g = Automate.soute(p); int avant = g.stream().mapToInt(ItemStack::getCount).sum(), n = r.getCount(); Ligne.ranger(g, r); if (g.size() <= BACS) { if (!essai) Automate.garder(l, b, p, g); return ItemStack.EMPTY; }
        // il n'en rentre qu'une partie
        g = Automate.soute(p); for (ItemStack o : g) if (ItemStack.isSameItemSameComponents(o, r)) { int k = Math.min(r.getCount(), o.getMaxStackSize() - o.getCount()); if (k > 0) { o.grow(k); r.shrink(k); } } if (!essai && r.getCount() < n) Automate.garder(l, b, p, g); return r;
    }
    /** Case 0 : on lui donne ; ensuite ce qui est arrivé du magasin, puis ses bacs. */
    record Bac(ServerLevel l, CadreBE b, Posee p) implements IItemHandler {
        private List<ItemStack> liste(boolean s) { return s ? stock(l, p) : Automate.soute(p); }
        @Override public int getSlots() { return 1 + stock(l, p).size() + Automate.soute(p).size(); }
        @Override public ItemStack getStackInSlot(int i) { if (i < 1) return ItemStack.EMPTY; var s = stock(l, p); if (i <= s.size()) return s.get(i - 1); var g = Automate.soute(p); i -= s.size() + 1; return i < g.size() ? g.get(i) : ItemStack.EMPTY; }
        @Override public ItemStack insertItem(int i, ItemStack s, boolean essai) { return i != 0 || s.isEmpty() || b.trouver(p.pose) != p ? s : prendre(l, b, p, s, essai); }
        @Override public ItemStack extractItem(int i, int n, boolean essai) {
            if (i < 1 || n < 1 || b.trouver(p.pose) != p) return ItemStack.EMPTY; int m = stock(l, p).size(); boolean arrive = i <= m; var g = liste(arrive); int k = arrive ? i - 1 : i - 1 - m; if (k >= g.size()) return ItemStack.EMPTY; ItemStack r = g.get(k).copyWithCount(Math.min(n, g.get(k).getCount())); if (essai) return r;
            g.get(k).shrink(r.getCount()); if (arrive) stocker(l, b, p, g); else Automate.garder(l, b, p, g); return r;
        }
        @Override public int getSlotLimit(int i) { return 64; }
        @Override public boolean isItemValid(int i, ItemStack s) { return i == 0; }
    }
    static IItemHandler bac(CadreBE b) { if (b.getLevel() instanceof ServerLevel l) for (Posee p : b.poses()) if (est(p)) return new Bac(l, b, p); return null; }

    // --- ce qu'il commande ------------------------------------------------------------------------------------------------------------------------------
    private static Ligne ligne(ServerLevel l, CadreBE b, Posee p) { return Chaine.de(l).ligne(Machines.ligne(l, b.getBlockPos(), p.pose)); }
    private static List<ItemStack> stock(ServerLevel l, Posee p) { return p.reglage.contains("stock") ? new ArrayList<>(Ligne.objets(p.reglage.getList("stock", Tag.TAG_COMPOUND), l.registryAccess())) : new ArrayList<>(); }
    private static void stocker(ServerLevel l, CadreBE b, Posee p, List<ItemStack> s) { s.removeIf(ItemStack::isEmpty); if (s.isEmpty()) p.reglage.remove("stock"); else p.reglage.put("stock", Ligne.objets(s, l.registryAccess())); b.setChanged(); }
    private static int compter(List<ItemStack> s, String cle) { int n = 0; for (ItemStack i : s) if (Convoi.cle(i).equals(cle)) n += i.getCount(); return n; }
    static int avancer(ServerLevel l, CadreBE b, Posee p, long t) {
        if (Automate.arretee(p) || !Machines.sous(l, b.getBlockPos(), p.pose)) { Automate.montrer(b, p, Automate.ARRET); return -1; }
        ListTag a = p.reglage.getList("achats", Tag.TAG_COMPOUND), reste = new ListTag(); Map<String, Integer> route = new HashMap<>(); List<ItemStack> s = stock(l, p); boolean change = false;
        for (Tag g : a) { CompoundTag c = (CompoundTag) g; String k = c.getString("k"); int n = c.getInt("n"); if (c.getLong("t") > t) { reste.add(c); route.merge(k, n, Integer::sum); continue; } ItemStack o = Convoi.objet(k); change = true; if (!o.isEmpty()) Ligne.ranger(s, o.copyWithCount(n)); }
        List<String> avance = Convoi.filtre(p); Ligne x = ligne(l, b, p);
        if (x != null && x.f != null) for (int i = 0; i < s.size(); i++) if (!avance.contains(Convoi.cle(s.get(i)))) { ItemStack r = x.mettre(s.get(i), false); if (r.getCount() < s.get(i).getCount()) { s.set(i, r); change = true; Chaine.de(l).reveiller(x); } }
        s.removeIf(ItemStack::isEmpty); UUID u = compte(p); boolean pauvre = false; if (u != null) {
            Banque q = Banque.de(l.getServer()); Map<String, Integer> veut = new LinkedHashMap<>(); for (String k : avance) { int n = compter(s, k) + compter(Automate.soute(p), k) + route.getOrDefault(k, 0); if (n < AVANCE / 2) veut.put(k, AVANCE - n); }
            if (x != null && x.f != null) x.besoin().forEach((m, n) -> { ItemStack o = Fabrication.icone(m); if (o.isEmpty() || m.equals("coque")) return; String k = Convoi.cle(o); boolean verse = m.equals(Fabrication.FILAMENT) || m.equals(Fabrication.ETAIN); int la = route.getOrDefault(k, 0) + compter(s, k); if (verse ? la == 0 && x.n(m) < 2 * n : la + x.n(m) < 2 * n) veut.merge(k, verse ? 1 : 4 * n - la - x.n(m), Integer::sum); });
            long garde = 0; for (String k : avance) garde += 2 * prix(k, AVANCE);   // la ligne ne dépense pas ce qui rachètera les tuyaux : sans eux plus rien n'entre
            for (var e : veut.entrySet()) { int n = e.getValue(); if (prix(e.getKey(), 1) < 1) continue; long peut = q.solde(u) - (avance.contains(e.getKey()) ? 0 : garde); while (n > 0 && prix(e.getKey(), n) > peut) n /= 2; if (n < 1 || !q.prendre(u, prix(e.getKey(), n))) { pauvre = true; continue; } CompoundTag c = new CompoundTag(); c.putString("k", e.getKey()); c.putInt("n", n); c.putLong("t", t + delai); reste.add(c); change = true; }
        }
        if (change) { if (reste.isEmpty()) p.reglage.remove("achats"); else p.reglage.put("achats", reste); stocker(l, b, p, s); }
        Automate.montrer(b, p, u == null ? Automate.ARRET : pauvre ? Automate.DUR : Automate.soute(p).size() >= BACS ? Automate.PLEINE : reste.isEmpty() ? Automate.VIDE : Automate.MINE); return 20;
    }
    private Comptoir() {}
}
