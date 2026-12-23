package nexus;

import com.google.gson.JsonObject;
import java.util.*;
import net.minecraft.core.*;
import net.minecraft.nbt.*;
import net.minecraft.server.level.*;
import net.minecraft.sounds.*;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.phys.*;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.items.*;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * Les tapis roulants : toute pièce qui a `machine.tapis`, une face de cubion comme un convoyeur. Ceux qui se suivent ne font qu'une voie (Voie).
 * Aucun objet n'est une entité. Une voie ne se réveille que quand son premier objet arrive au bout ; elle vit dans la sauvegarde du monde, donc aussi là où rien n'est chargé.
 * Rien ne se perd : bout plein ou courant coupé, tout attend ; tapis retiré, ce qu'il portait tombe.
 */
public final class Convoi extends SavedData {
    /** `machine.tapis` : {"dessus": "nord", "sens": "haut"}. De quel côté sont les objets, et vers où ils vont, la pièce au repos. */
    record Sens(Direction dessus, Direction sens) {
        static Sens lire(JsonObject o) {
            if (!o.has("tapis")) return "convoyeur".equals(Univers.texte(o, "chaine", "")) ? new Sens(Direction.UP, Direction.EAST) : null; JsonObject t = o.getAsJsonObject("tapis"); Direction d = Connecteur.cote(Univers.texte(t, "dessus", "haut")), s = Connecteur.cote(Univers.texte(t, "sens", "est"));
            if (d == null || s == null || d.getAxis() == s.getAxis()) throw new IllegalStateException("tapis : dessus et sens, deux côtés qui ne se font pas face"); return new Sens(d, s);
        }
    }
    /** Un bout de tapis touche le suivant à 17 mm près : les faces d'un cubion sont un peu en retrait. */ private static final double PRES = 17 / 1024.0;
    private final Map<Integer, Voie> voies = new LinkedHashMap<>(); private final Map<BlockPos, List<Voie.Bande>> ici = new HashMap<>(); private final Map<Voie.Bande, Voie> par = new HashMap<>(); private final Map<BlockPos, List<ItemStack>> perdus = new HashMap<>();
    private final Set<Voie> reveils = new LinkedHashSet<>(), aMontrer = new LinkedHashSet<>(); private final Map<Voie, List<Voie.Geste>> gestes = new LinkedHashMap<>(); private long prochain = Long.MIN_VALUE;
    static Convoi de(ServerLevel l) { return l.getDataStorage().computeIfAbsent(new Factory<>(Convoi::new, Convoi::lire), "nexus_convoi"); }
    Collection<Voie> voies() { return voies.values(); }
    static double mm(Pose p, Direction.Axis a, boolean max) { return (max ? p.mmMax(a) : p.mm(a)) / 1024.0; }
    static Vec3 coin(BlockPos b, Pose p, boolean max) { return new Vec3(b.getX() + mm(p, Direction.Axis.X, max), b.getY() + mm(p, Direction.Axis.Y, max), b.getZ() + mm(p, Direction.Axis.Z, max)); }
    static Vec3 milieu(BlockPos b, Pose p) { return coin(b, p, false).add(coin(b, p, true)).scale(.5); }
    /** Une ligne de fabrication ne pose ses bions que sur un tapis à plat. */
    static boolean plat(CadreBE.Noeud n) { var b = Voie.Bande.de(n.be().getBlockPos(), n.p().pose); return b != null && b.dessus() == Direction.UP; }

    // --- qui suit qui ------------------------------------------------------------------------------------------------------------------------
    /** Machines vient de relire ces blocs : les voies qui y passaient sont refaites, chaque objet reste où il est. */
    static void relire(ServerLevel l, Collection<BlockPos> blocs, List<List<CadreBE.Noeud>> groupes) {
        Convoi c = de(l); long t = l.getGameTime(); record Reste(ItemStack s, Voie.Bande b, double k, Vec3 v) {} List<Reste> reste = new ArrayList<>(); Set<Voie> vieilles = new LinkedHashSet<>(); Set<BlockPos> s = new HashSet<>(blocs);
        for (BlockPos p : s) for (Voie.Bande b : c.ici.getOrDefault(p, List.of())) vieilles.add(c.par.get(b)); boolean un = false; for (var g : groupes) for (var n : g) if (Voie.Bande.de(n.be().getBlockPos(), n.p().pose) != null) { un = true; break; } if (vieilles.isEmpty() && !un) return;
        for (Voie v : vieilles) { long h = v.heure(t); double[] p = v.places(h); for (int i = 0; i < p.length; i++) { Voie.Bande b = v.sur(p[i]); Vec3 q = v.point(p[i]); reste.add(new Reste(v.objets.get(i).s, b, b.le(q), q)); } c.oter(l, v); }
        List<Voie.Bande> neuves = new ArrayList<>(); Map<Voie.Bande, Integer> groupe = new HashMap<>();
        for (int i = 0; i < groupes.size(); i++) for (var n : groupes.get(i)) { Voie.Bande b = Voie.Bande.de(n.be().getBlockPos().immutable(), n.p().pose); if (b == null || b.dessus() == Direction.DOWN || c.par.containsKey(b) || groupe.putIfAbsent(b, i) != null) continue; neuves.add(b); c.ici.computeIfAbsent(b.pos(), k -> new ArrayList<>()).add(b); }
        // le meilleur suivant de chacun ; et de chaque suivant, un seul « avant » dans la même voie : les autres s'y versent
        Map<Voie.Bande, Voie.Bande> apres = new HashMap<>(), avant = new HashMap<>(); for (Voie.Bande b : neuves) { Voie.Bande n = c.suivante(b); if (n == null || !groupe.containsKey(n) || !groupe.get(n).equals(groupe.get(b))) continue; Voie.Bande o = avant.get(n); if (o != null && accord(o, n) >= accord(b, n)) continue; if (o != null) apres.remove(o); avant.put(n, b); apres.put(b, n); }
        Set<Voie.Bande> faites = new HashSet<>(); for (boolean boucle : new boolean[]{false, true}) for (Voie.Bande b : neuves) { if (faites.contains(b) || !boucle && avant.containsKey(b)) continue; List<Voie.Bande> f = new ArrayList<>(); for (Voie.Bande k = b; k != null && faites.add(k); k = apres.get(k)) f.add(k); c.mettre(new Voie(f)); }
        for (Voie v : c.voies.values()) c.verser(v);
        for (Reste r : reste) { Voie v = c.par.get(r.b); if (v == null) { if (l.isLoaded(r.b.pos())) lacher(l, r.v, r.s); else c.perdus.computeIfAbsent(r.b.pos(), k -> new ArrayList<>()).add(r.s); continue; } long h = v.heure(t); v.entrer(r.s, v.place(r.b, r.k), r.v, h); }
        for (Voie.Bande b : neuves) l.invalidateCapabilities(b.pos()); for (BlockPos p : s) l.invalidateCapabilities(p); c.setDirty();
    }
    private void mettre(Voie v) { voies.put(v.id, v); for (Voie.Bande b : v.bandes) par.put(b, v); reveils.add(v); aMontrer.add(v); }
    private void oter(ServerLevel l, Voie v) { voies.remove(v.id); reveils.remove(v); aMontrer.remove(v); gestes.remove(v); for (Voie.Bande b : v.bandes) { par.remove(b); var i = ici.get(b.pos()); if (i != null) { i.remove(b); if (i.isEmpty()) ici.remove(b.pos()); } } envoyer(l, v, new Reseau.VoieVue(v.id, new CompoundTag())); }
    /** Où cette voie se verse : un tapis d'une autre machine, ou le milieu d'une autre voie. */
    private void verser(Voie v) { Voie.Bande n = suivante(v.derniere()); Voie s = n == null ? null : par.get(n); double p = s == null ? 0 : s.place(n, n.le(v.bout())); if (s != v.suite || p != v.vers) { v.suite = s; v.vers = p; reveils.add(v); } }
    private static double accord(Voie.Bande a, Voie.Bande b) { return (a.sens() == b.sens() ? 2 : 0) + (a.dessus() == b.dessus() ? 1 : 0); }
    private Voie.Bande suivante(Voie.Bande b) {
        Voie.Bande m = null; double dm = 0; for (Voie.Bande o : autour(b.b())) { if (o.equals(b) || !o.boite().inflate(PRES).contains(b.b())) continue; double k = o.le(b.b()); if (k > .9) continue; double d = accord(b, o) + (1 - k) * .1; if (m == null || d > dm) { m = o; dm = d; } } return m;
    }
    private List<Voie.Bande> autour(Vec3 v) { List<Voie.Bande> l = new ArrayList<>(); Set<BlockPos> s = new HashSet<>(); for (int i = 0; i < 8; i++) s.add(BlockPos.containing(v.x + ((i & 1) == 0 ? -PRES : PRES), v.y + ((i & 2) == 0 ? -PRES : PRES), v.z + ((i & 4) == 0 ? -PRES : PRES))); for (BlockPos p : s) l.addAll(ici.getOrDefault(p, List.of())); return l; }
    static void lacher(ServerLevel l, Vec3 v, ItemStack s) { ItemEntity e = new ItemEntity(l, v.x, v.y + .02, v.z, s, 0, .05, 0); e.setPickUpDelay(20); l.addFreshEntity(e); }

    // --- avancer -----------------------------------------------------------------------------------------------------------------------------
    static void tour(ServerLevel l) {
        Convoi c = de(l); if (c.voies.isEmpty() && c.perdus.isEmpty()) return; long t = l.getGameTime(); if (!c.perdus.isEmpty() && t % 20 == 0) c.rendre(l);
        if (!c.reveils.isEmpty() || t >= c.prochain) { List<Voie> q = new ArrayList<>(c.reveils); c.reveils.clear(); for (Voie v : q) if (c.voies.get(v.id) == v) c.avancer(l, v, t); c.prochain = Long.MAX_VALUE; for (Voie v : c.voies.values()) { if (v.prochain <= t) c.avancer(l, v, t); c.prochain = Math.min(c.prochain, v.prochain); } c.setDirty(); }
        for (Voie v : c.aMontrer) c.envoyer(l, v, c.vue(l, v)); for (var e : c.gestes.entrySet()) if (!c.aMontrer.contains(e.getKey())) c.envoyer(l, e.getKey(), new Reseau.VoieGestes(e.getKey().id, List.copyOf(e.getValue()))); c.aMontrer.clear(); c.gestes.clear();
    }
    private void rendre(ServerLevel l) { for (var i = perdus.entrySet().iterator(); i.hasNext(); ) { var e = i.next(); if (!l.isLoaded(e.getKey())) continue; e.getValue().forEach(s -> Block.popResource(l, e.getKey(), s)); i.remove(); setDirty(); } }
    private void dire(Voie v, int quoi, long h, long n, ItemStack s, Vec3 e) { gestes.computeIfAbsent(v, k -> new ArrayList<>()).add(new Voie.Geste(quoi, h, n, s, e)); }
    private void avancer(ServerLevel l, Voie v, long t) {
        boolean c = Machines.sous(l, v.bandes.get(0).pos(), v.bandes.get(0).pose()); long h = v.heure(t); if (c != v.depuis >= 0) { v.base = h; v.depuis = c ? t : -1; dire(v, 2, v.base, v.depuis, ItemStack.EMPTY, Vec3.ZERO); if (c) amont(v); } v.prochain = Long.MAX_VALUE; if (!c) return;
        while (!v.objets.isEmpty()) {
            long s = v.sortie(); if (s > h) { v.prochain = t + s - h; return; } int r = livrer(l, v, t, h); if (r == 0) { v.sortir(h); dire(v, 0, h, 0, ItemStack.EMPTY, Vec3.ZERO); amont(v); continue; } v.prochain = r < 0 ? Long.MAX_VALUE : t + r; return;
        }
    }
    /** Il y a de la place : ceux qui attendaient pour y entrer peuvent. */
    private void amont(Voie v) { for (Voie o : voies.values()) if (o.suite == v && o != v && !o.objets.isEmpty()) reveils.add(o); }
    /** Le premier objet est au bout. 0 : parti ; sinon, dans combien de ticks réessayer ; -1 : on nous réveillera. */
    private int livrer(ServerLevel l, Voie v, long t, long h) {
        Voie.Objet o = v.objets.get(0); if (v.suite != null) { Voie w = v.suite; if (w.depuis < 0) return -1; long k = w.heure(t); if (!w.libre(v.vers, k)) return 2; mettre(w, o.s, v.vers, v.bout(), k); return 0; }
        Vec3 d = Vec3.atLowerCornerOf(v.derniere().sens().getNormal()), e = v.bout().add(d.scale(.1)); boolean coffre = false;
        for (boolean dessous : new boolean[]{false, true}) {
            if (dessous && v.derniere().sens() == Direction.UP) break; Vec3 q = dessous ? e.add(0, -.3, 0) : e; BlockPos p = BlockPos.containing(q); if (!l.isLoaded(p)) return 40; IItemHandler b = recevoir(l, p, q, dessous ? Direction.UP : v.derniere().sens().getOpposite()); if (b == null) continue; coffre = true;
            ItemStack r = ItemHandlerHelper.insertItemStacked(b, o.s.copy(), false); if (r.isEmpty()) return 0; if (r.getCount() < o.s.getCount()) { o.s.setCount(r.getCount()); dire(v, 3, h, r.getCount(), ItemStack.EMPTY, Vec3.ZERO); }
        }
        // devant une porte ouverte, il saute dedans : ensuite c'est un voyageur comme un autre (Voyage)
        if (!coffre) for (Porte p : l.getEntitiesOfClass(Porte.class, new AABB(e, e).inflate(.3))) if (p.ouverte()) { Vec3 q = p.getBoundingBox().getCenter(); Vec3 m = new Vec3(d.x != 0 ? q.x : e.x, e.y, d.z != 0 ? q.z : e.z); ItemEntity x = new ItemEntity(l, m.x, m.y, m.z, o.s, d.x * .1, .02, d.z * .1); x.setPickUpDelay(10); return l.addFreshEntity(x) ? 0 : 20; }
        return coffre ? 10 : 20;
    }
    /** Ce qui prend des objets à cet endroit : un coffre, un entonnoir, une machine d'un autre mod, une caisse. */
    static IItemHandler recevoir(ServerLevel l, BlockPos p, Vec3 q, Direction cote) {
        if (l.getBlockEntity(p) instanceof CadreBE b) { Posee x = b.vise(q.subtract(Vec3.atLowerCornerOf(p)), false); var r = x == null ? null : Univers.role(x.pose.id()); return r != null && r.bout() != null && r.bout().quoi().equals("caisse") ? Chaine.bac(b) : null; }
        return l.getCapability(Capabilities.ItemHandler.BLOCK, p, cote);
    }
    private void mettre(Voie w, ItemStack s, double p, Vec3 d, long h) { Voie.Objet o = w.entrer(s, p, d, h); dire(w, 1, h, o.n, s.copy(), o.ecart); reveils.add(w); setDirty(); }
    /** Le courant a pu changer dans ces machines, ou une boîte à côté. */
    static void reveiller(ServerLevel l, Collection<BlockPos> blocs) { Convoi c = de(l); if (c.voies.isEmpty()) return; for (BlockPos p : blocs) for (Voie.Bande b : c.ici.getOrDefault(p, List.of())) c.reveils.add(c.par.get(b)); }

    // --- y mettre, y prendre --------------------------------------------------------------------------------------------------------------------
    /** Le tapis le plus près de ce point, à cette distance au plus. */
    Voie.Bande pres(Vec3 v, double max) { Voie.Bande m = null; double d = max * max; BlockPos c = BlockPos.containing(v); for (BlockPos p : BlockPos.betweenClosed(c.offset(-1, -1, -1), c.offset(1, 1, 1))) for (Voie.Bande b : ici.getOrDefault(p, List.of())) { double e = b.boite().distanceToSqr(v); if (e < d) { d = e; m = b; } } return m; }
    /** Pose cette pile sur ce tapis, au plus près de ce point. Faux : pas la place, rien n'a changé. essai : rien ne change. */
    boolean poser(ServerLevel l, Voie.Bande b, Vec3 v, ItemStack s, boolean essai) { Voie w = b == null || s.isEmpty() ? null : par.get(b); if (w == null) return false; long h = w.heure(l.getGameTime()); double p = w.place(b, b.le(v)); if (!w.libre(p, h)) return false; if (!essai) mettre(w, s, p, v, h); return true; }
    /** Reprend l'objet le plus près de ce point, à 7 cm au plus. */
    ItemStack prendre(ServerLevel l, Voie.Bande b, Vec3 v) { Voie w = b == null ? null : par.get(b); if (w == null) return ItemStack.EMPTY; long h = w.heure(l.getGameTime()); double[] p = w.places(h); int m = -1; double d = .07 * .07; for (int i = 0; i < p.length; i++) { double e = w.ou(i, p[i], h).distanceToSqr(v); if (e < d) { d = e; m = i; } } return m < 0 ? ItemStack.EMPTY : oter(w, m, h); }
    private ItemStack oter(Voie w, int i, long h) { ItemStack s = w.prendre(i, h); dire(w, 4, h, i, ItemStack.EMPTY, Vec3.ZERO); reveils.add(w); amont(w); setDirty(); return s; }
    Voie.Bande bande(BlockPos p, Pose q) { for (Voie.Bande b : ici.getOrDefault(p, List.of())) if (b.pose().equals(q)) return b; return null; }
    /** Un objet jeté sur un tapis y reste. */
    static void ramasser(ServerLevel l, ItemEntity e) { if (e.tickCount < 5 || e.isRemoved() || e.getItem().isEmpty()) return; Convoi c = de(l); if (c.voies.isEmpty()) return; Voie.Bande b = c.pres(e.position(), .13); if (b != null && c.poser(l, b, e.position(), e.getItem().copy(), false)) { e.setItem(ItemStack.EMPTY); e.discard(); } }

    /** Pour les entonnoirs et les autres mods : case 0, on pose sur le tapis le plus près de ce côté ; ensuite, ce qui attend au bout d'un tapis sans suite, et ce que les foreuses gardent. */
    private record Bac(ServerLevel l, CadreBE be, Direction cote) implements IItemHandler {
        private Vec3 bord() { Vec3 c = Vec3.atCenterOf(be.getBlockPos()); return cote == null ? c : c.add(Vec3.atLowerCornerOf(cote.getNormal()).scale(.5)); }
        private Voie.Bande tapis() { Voie.Bande m = null; double d = 9; for (Voie.Bande b : de(l).ici.getOrDefault(be.getBlockPos(), List.of())) { double e = b.boite().distanceToSqr(bord()); if (e < d) { d = e; m = b; } } return m; }
        private List<Voie> bouts() { Convoi c = de(l); Set<Voie> s = new LinkedHashSet<>(); for (Voie.Bande b : c.ici.getOrDefault(be.getBlockPos(), List.of())) { Voie v = c.par.get(b); if (v.suite == null && v.derniere().equals(b) && !v.objets.isEmpty() && v.sortie() <= v.heure(l.getGameTime())) s.add(v); } return List.copyOf(s); }
        @Override public int getSlots() { return 1 + bouts().size() + Foreuse.SOUTE * Foreuse.dans(be).size(); }
        private ItemStack[] soute(int i) { int k = i - 1 - bouts().size(); var f = Foreuse.dans(be); return k < 0 || k >= Foreuse.SOUTE * f.size() ? null : new ItemStack[]{Foreuse.soute(l, f.get(k / Foreuse.SOUTE), k % Foreuse.SOUTE)}; }
        @Override public ItemStack getStackInSlot(int i) { var b = bouts(); if (i >= 1 && i <= b.size()) return b.get(i - 1).objets.get(0).s; var s = soute(i); return s == null ? ItemStack.EMPTY : s[0]; }
        @Override public ItemStack insertItem(int i, ItemStack s, boolean essai) { if (i != 0 || s.isEmpty()) return s; Voie.Bande b = tapis(); return b != null && de(l).poser(l, b, bord(), s.copy(), essai) ? ItemStack.EMPTY : s; }
        @Override public ItemStack extractItem(int i, int n, boolean essai) {
            if (n < 1) return ItemStack.EMPTY; var b = bouts(); if (i >= 1 && i <= b.size()) { Voie v = b.get(i - 1); ItemStack s = v.objets.get(0).s; int k = Math.min(n, s.getCount()); if (essai) return s.copyWithCount(k); Convoi c = de(l); long h = v.heure(l.getGameTime()); if (k == s.getCount()) return c.oter(v, 0, h); ItemStack o = s.split(k); c.dire(v, 3, h, s.getCount(), ItemStack.EMPTY, Vec3.ZERO); c.setDirty(); return o; }
            int k = i - 1 - b.size(); var f = Foreuse.dans(be); return k < 0 || k >= Foreuse.SOUTE * f.size() ? ItemStack.EMPTY : Foreuse.retirer(l, be, f.get(k / Foreuse.SOUTE), k % Foreuse.SOUTE, n, essai);
        }
        @Override public int getSlotLimit(int i) { return 64; }
        @Override public boolean isItemValid(int i, ItemStack s) { return i == 0 && tapis() != null; }
    }
    /** Ce qu'un bloc de pièces montre aux entonnoirs : sa caisse, ses tapis, ses foreuses. */
    static IItemHandler bac(CadreBE b, Direction cote) {
        IItemHandler c = Chaine.bac(b); if (!(b.getLevel() instanceof ServerLevel l) || !de(l).ici.containsKey(b.getBlockPos()) && Foreuse.dans(b).isEmpty()) return c; IItemHandler t = new Bac(l, b, cote); if (c == null) return t;
        return new IItemHandler() {
            private boolean a(int i) { return i < c.getSlots(); }
            @Override public int getSlots() { return c.getSlots() + t.getSlots(); }
            @Override public ItemStack getStackInSlot(int i) { return a(i) ? c.getStackInSlot(i) : t.getStackInSlot(i - c.getSlots()); }
            // ce qui sert à la ligne y va ; le reste ne tombe pas sur ses tapis
            @Override public ItemStack insertItem(int i, ItemStack s, boolean e) { return a(i) ? c.insertItem(i, s, e) : s; }
            @Override public ItemStack extractItem(int i, int n, boolean e) { return a(i) ? c.extractItem(i, n, e) : t.extractItem(i - c.getSlots(), n, e); }
            @Override public int getSlotLimit(int i) { return 64; }
            @Override public boolean isItemValid(int i, ItemStack s) { return a(i) && c.isItemValid(i, s); }
        };
    }

    // --- dire aux jeux -----------------------------------------------------------------------------------------------------------------------------
    private Reseau.VoieVue vue(ServerLevel l, Voie v) { return new Reseau.VoieVue(v.id, v.ecrire(l.registryAccess(), true)); }
    private void envoyer(ServerLevel l, Voie v, net.minecraft.network.protocol.common.custom.CustomPacketPayload m) { Set<ServerPlayer> j = new LinkedHashSet<>(); Set<ChunkPos> c = new HashSet<>(); for (Voie.Bande b : v.bandes) if (c.add(new ChunkPos(b.pos()))) j.addAll(l.getChunkSource().chunkMap.getPlayers(new ChunkPos(b.pos()), false)); for (ServerPlayer p : j) if (p.connection.hasChannel(m.type())) PacketDistributor.sendToPlayer(p, m); }
    static void voir(ServerPlayer j, ServerLevel l, ChunkPos p) { Convoi c = de(l); for (Voie v : c.voies.values()) if (v.bandes.stream().anyMatch(b -> new ChunkPos(b.pos()).equals(p)) && j.connection.hasChannel(Reseau.VoieVue.T)) PacketDistributor.sendToPlayer(j, c.vue(l, v)); }

    // --- garder ------------------------------------------------------------------------------------------------------------------------------------
    @Override public CompoundTag save(CompoundTag t, HolderLookup.Provider r) {
        ListTag l = new ListTag(), p = new ListTag(); for (Voie v : voies.values()) l.add(v.ecrire(r, false)); perdus.forEach((k, s) -> { CompoundTag x = new CompoundTag(); x.putLong("p", k.asLong()); x.put("s", Ligne.objets(s, r)); p.add(x); }); t.put("voies", l); t.put("perdus", p); return t;
    }
    private static Convoi lire(CompoundTag t, HolderLookup.Provider r) {
        Convoi c = new Convoi(); for (Tag g : t.getList("perdus", Tag.TAG_COMPOUND)) { CompoundTag x = (CompoundTag) g; c.perdus.put(BlockPos.of(x.getLong("p")), new ArrayList<>(Ligne.objets(x.getList("s", Tag.TAG_COMPOUND), r))); }
        for (Tag g : t.getList("voies", Tag.TAG_COMPOUND)) { Voie v = Voie.lire((CompoundTag) g, r, c.perdus); if (v == null) continue; for (Voie.Bande b : v.bandes) c.ici.computeIfAbsent(b.pos(), k -> new ArrayList<>()).add(b); c.mettre(v); } for (Voie v : c.voies.values()) c.verser(v); return c;
    }
}
