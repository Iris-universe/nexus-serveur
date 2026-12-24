package nexus;

import com.google.gson.*;
import java.util.*;
import net.minecraft.core.*;
import net.minecraft.nbt.*;
import net.minecraft.server.level.*;
import net.minecraft.sounds.*;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.*;

/**
 * Un ensemble : des pièces, chacune à sa place, qu'on tient et qu'on pose d'un coup. Une fois posé il n'existe plus : il ne reste que ses pièces.
 * C'est une donnée (NBT dans un objet, JSON dans ensembles/ d'un univers). Au repos, son devant regarde le nord.
 * @param taille en blocs ; mots : ce qu'on tape pour le trouver
 */
public record Ensemble(String nom, String effet, String mots, List<Bloc> blocs, List<Roulant> roulants, List<Fil> fils, int[] taille) {
    public static final int COTE = 8, PIECES_MAX = 512; public static final String TUYAU = "tuyau", ANNEAU = "anneau", CABLE = "cable", FRAME = "cubion";
    /** genre : "" des pièces, "tuyau" ou "anneau" ; coupes : les côtés coupés d'un tuyau, un bit chacun. */
    public record Bloc(BlockPos ou, String genre, int coupes, List<Posee> poses) {}
    /** Un cubion autour du tuyau qui est là, tourné vers `vers`. Ses pièces, faces tuyau comprises, comme dans un cubion en main. */
    public record Roulant(BlockPos ou, Direction vers, List<Posee> poses) {}
    /** Un câble : le numéro du bloc et celui de la pièce, à chaque bout. */
    public record Fil(int a, int pa, int b, int pb) {}

    // --- lire et écrire ------------------------------------------------------------------------------------------------------------------------
    /** Lève une phrase si ça ne tient pas debout. */
    static Ensemble lire(CompoundTag t) {
        List<Bloc> l = new ArrayList<>(); List<Roulant> r = new ArrayList<>(); List<Fil> f = new ArrayList<>(); Map<BlockPos, Bloc> la = new HashMap<>(); int n = 0; int[] m = new int[3];
        for (Tag x : t.getList("blocs", Tag.TAG_COMPOUND)) {
            CompoundTag b = (CompoundTag) x; BlockPos o = coin(b.getIntArray("o")); String g = b.getString("g"); if (!g.isEmpty() && !g.equals(TUYAU) && !g.equals(ANNEAU)) non("bloc inconnu : " + g); List<Posee> p = poses(b); if (p.isEmpty() == g.isEmpty()) non("un bloc a des pièces, ou c'est un tuyau ou un cadre");
            for (int i = 0; i < p.size(); i++) for (int k = 0; k < i; k++) if (p.get(i).pose.gene(p.get(k).pose)) non(p.get(i).pose.id() + " et " + p.get(k).pose.id() + " se gênent");
            Bloc c = new Bloc(o, g, g.equals(TUYAU) ? b.getInt("k") & 63 : 0, p); if (la.put(o, c) != null) non("deux blocs au même endroit"); l.add(c); n += Math.max(1, p.size()); for (int i = 0; i < 3; i++) m[i] = Math.max(m[i], o.get(Direction.Axis.values()[i]) + 1); if (n > PIECES_MAX) non(PIECES_MAX + " pièces au plus");
        }
        if (l.isEmpty()) non("il est vide");
        for (Tag x : t.getList("roulants", Tag.TAG_COMPOUND)) {
            CompoundTag b = (CompoundTag) x; BlockPos o = coin(b.getIntArray("o")); if (la.get(o) == null || !la.get(o).genre.equals(TUYAU)) non("un cubion roulant sans tuyau"); int d = b.getInt("d"); if (d < 0 || d > 5) non("direction"); List<Posee> p = poses(b); n += 1 + p.size();
            if (p.stream().anyMatch(q -> CubionTuyau.type(q.pose.id()) != 0 ? q.pose.dir().getAxis() != Direction.Axis.Z : !Taupe.est(q.pose) && CubionTuyau.gene(q.pose))) non("le tuyau passe au milieu du cubion"); r.add(new Roulant(o, Direction.from3DDataValue(d), p));
        }
        int[] c = t.getIntArray("cables"); for (int i = 0; i + 3 < c.length; i += 4) { if (!piece(l, c[i], c[i + 1]) || !piece(l, c[i + 2], c[i + 3])) non("un câble ne tient à rien"); f.add(new Fil(c[i], c[i + 1], c[i + 2], c[i + 3])); } if (n + f.size() > PIECES_MAX) non(PIECES_MAX + " pièces au plus");
        return new Ensemble(couper(t.getString("nom"), 48), couper(t.getString("effet"), 160), couper(t.getString("mots"), 200), List.copyOf(l), List.copyOf(r), List.copyOf(f), m);
    }
    private static void non(String m) { throw new IllegalStateException(m); }
    private static String couper(String s, int n) { return s.length() <= n ? s : s.substring(0, n); }
    private static boolean piece(List<Bloc> l, int b, int p) { return b >= 0 && b < l.size() && p >= 0 && (l.get(b).genre.equals(ANNEAU) ? p == 0 : p < l.get(b).poses.size()); }
    private static BlockPos coin(int[] o) { if (o.length != 3) non("place d'un bloc"); for (int i : o) if (i < 0 || i >= COTE) non(COTE + " blocs de côté au plus"); return new BlockPos(o[0], o[1], o[2]); }
    private static List<Posee> poses(CompoundTag t) { List<Posee> l = new ArrayList<>(); for (Tag x : t.getList("p", Tag.TAG_COMPOUND)) { Posee p = Posee.lire((CompoundTag) x); if (p == null) non("pièce inconnue ou mal placée : " + ((CompoundTag) x).getString("id")); if (Etabli.prototype(p.pose.id()) || p.pose.id().equals(Catalogue.CADRE)) non("pièce refusée : " + p.pose.id()); l.add(new Posee(p.pose, p.reglage)); } return List.copyOf(l); }
    CompoundTag ecrire() {
        CompoundTag t = new CompoundTag(); t.putString("nom", nom); if (!effet.isEmpty()) t.putString("effet", effet); if (!mots.isEmpty()) t.putString("mots", mots); ListTag l = new ListTag(), r = new ListTag();
        for (Bloc b : blocs) { CompoundTag x = new CompoundTag(); x.putIntArray("o", tab(b.ou)); if (!b.genre.isEmpty()) x.putString("g", b.genre); if (b.coupes != 0) x.putInt("k", b.coupes); if (!b.poses.isEmpty()) x.put("p", poses(b.poses)); l.add(x); } t.put("blocs", l);
        for (Roulant b : roulants) { CompoundTag x = new CompoundTag(); x.putIntArray("o", tab(b.ou)); x.putInt("d", b.vers.get3DDataValue()); x.put("p", poses(b.poses)); r.add(x); } if (!r.isEmpty()) t.put("roulants", r);
        if (!fils.isEmpty()) t.putIntArray("cables", fils.stream().flatMapToInt(f -> java.util.stream.IntStream.of(f.a, f.pa, f.b, f.pb)).toArray()); return t;
    }
    private static int[] tab(BlockPos p) { return new int[]{p.getX(), p.getY(), p.getZ()}; }
    private static ListTag poses(List<Posee> l) { ListTag t = new ListTag(); for (Posee p : l) t.add(new Posee(p.pose, p.reglage).ecrire()); return t; }
    /** Le fichier d'un univers : comme le NBT, avec « c » (cases) ou « mm », « rot », et « r » écrit comme dans une commande du jeu. */
    static CompoundTag json(JsonObject o) {
        CompoundTag t = new CompoundTag(); for (String k : List.of("nom", "effet", "mots")) t.putString(k, Univers.texte(o, k, "")); ListTag l = new ListTag(), r = new ListTag();
        for (JsonElement e : Univers.liste(o, "blocs")) { JsonObject b = e.getAsJsonObject(); CompoundTag x = new CompoundTag(); x.putIntArray("o", entiers(b, "o")); if (b.has("genre")) x.putString("g", b.get("genre").getAsString()); if (b.has("coupes")) { int k = 0; for (JsonElement d : b.getAsJsonArray("coupes")) k |= 1 << cote(d.getAsString()).get3DDataValue(); x.putInt("k", k); } if (b.has("pieces")) x.put("p", pieces(b)); l.add(x); } t.put("blocs", l);
        for (JsonElement e : Univers.liste(o, "roulants")) { JsonObject b = e.getAsJsonObject(); CompoundTag x = new CompoundTag(); x.putIntArray("o", entiers(b, "o")); x.putInt("d", cote(Univers.texte(b, "vers", "nord")).get3DDataValue()); x.put("p", pieces(b)); r.add(x); } if (!r.isEmpty()) t.put("roulants", r);
        List<Integer> c = new ArrayList<>(); for (JsonElement e : Univers.liste(o, "cables")) { if (e.getAsJsonArray().size() != 4) non("cables : [bloc, pièce, bloc, pièce]"); for (JsonElement i : e.getAsJsonArray()) c.add(i.getAsInt()); } if (!c.isEmpty()) t.putIntArray("cables", c); return t;
    }
    private static final List<String> COTES = List.of("bas", "haut", "nord", "sud", "ouest", "est");
    private static Direction cote(String s) { int i = COTES.indexOf(s); if (i < 0) non("côté : " + String.join(", ", COTES)); return Direction.from3DDataValue(i); }
    private static int[] entiers(JsonObject o, String k) { JsonArray a = o.getAsJsonArray(k); int[] t = new int[a.size()]; for (int i = 0; i < t.length; i++) t[i] = a.get(i).getAsInt(); return t; }
    private static ListTag pieces(JsonObject b) {
        ListTag l = new ListTag(); for (JsonElement e : b.getAsJsonArray("pieces")) {
            JsonObject o = e.getAsJsonObject(); CompoundTag t = new CompoundTag(); t.putString("id", o.get("id").getAsString()); boolean mm = o.has("mm"); int[] c = Arrays.copyOf(entiers(o, mm ? "mm" : "c"), 4); c[3] = o.has("rot") ? o.get("rot").getAsInt() : Rot.de(Direction.NORTH);
            if (mm) t.putIntArray("mm", c); else t.putByteArray("c", new byte[]{(byte) c[0], (byte) c[1], (byte) c[2], (byte) c[3]}); if (o.has("r")) try { t.put("r", TagParser.parseTag(o.get("r").getAsString())); } catch (com.mojang.brigadier.exceptions.CommandSyntaxException x) { non("r : " + x.getMessage()); } l.add(t);
        } return l;
    }
    /** L'inverse : prêt à ranger dans ensembles/ d'un univers. */
    public JsonObject versJson() {
        JsonObject o = new JsonObject(); o.addProperty("nom", nom); if (!effet.isEmpty()) o.addProperty("effet", effet); if (!mots.isEmpty()) o.addProperty("mots", mots); JsonArray l = new JsonArray(), r = new JsonArray(), c = new JsonArray();
        for (Bloc b : blocs) { JsonObject x = new JsonObject(); x.add("o", json(tab(b.ou))); if (!b.genre.isEmpty()) x.addProperty("genre", b.genre); if (b.coupes != 0) { JsonArray k = new JsonArray(); for (int i = 0; i < 6; i++) if ((b.coupes >> i & 1) != 0) k.add(COTES.get(i)); x.add("coupes", k); } if (!b.poses.isEmpty()) x.add("pieces", json(b.poses)); l.add(x); } o.add("blocs", l);
        for (Roulant b : roulants) { JsonObject x = new JsonObject(); x.add("o", json(tab(b.ou))); x.addProperty("vers", COTES.get(b.vers.get3DDataValue())); x.add("pieces", json(b.poses)); r.add(x); } if (!r.isEmpty()) o.add("roulants", r); for (Fil f : fils) c.add(json(new int[]{f.a, f.pa, f.b, f.pb})); if (!c.isEmpty()) o.add("cables", c); return o;
    }
    private static JsonArray json(int[] t) { JsonArray a = new JsonArray(); for (int i : t) a.add(i); return a; }
    private static JsonArray json(List<Posee> l) { JsonArray a = new JsonArray(); for (Posee p : l) { JsonObject o = new JsonObject(); var q = p.pose; o.addProperty("id", q.id()); if (q.montee()) o.add("mm", json(new int[]{q.mm(Direction.Axis.X), q.mm(Direction.Axis.Y), q.mm(Direction.Axis.Z)})); else o.add("c", json(new int[]{q.x(), q.y(), q.z()})); o.addProperty("rot", q.rot()); if (!p.reglage.isEmpty()) o.addProperty("r", p.reglage.toString()); a.add(o); } return a; }

    // --- l'objet ---------------------------------------------------------------------------------------------------------------------------------
    private static final Map<CustomData, Optional<Ensemble>> LUS = new LinkedHashMap<>(64, .75f, true) { @Override protected boolean removeEldestEntry(Map.Entry<CustomData, Optional<Ensemble>> e) { return size() > 256; } };
    private static Map<String, Catalogue.Bion> avec;
    /** Ce que cet objet (ensemble ou plan d'ensemble) contient ; null : rien, ou une pièce inconnue ici (l'objet reste intact). */
    public static Ensemble de(ItemStack s) { return s.getItem() instanceof EnsembleItem ? de(Paquet.de(s)) : null; }
    public static Ensemble de(CustomData d) {
        if (d.isEmpty()) return null; synchronized (LUS) { var v = Catalogue.venues(); if (avec != v) { LUS.clear(); avec = v; } return LUS.computeIfAbsent(d, k -> { try { return Optional.of(lire(k.copyTag().getCompound("ensemble"))); } catch (IllegalStateException e) { return Optional.empty(); } }).orElse(null); }
    }
    public ItemStack objet() { return objet(false); }
    /** Le plan : la disposition et les dessins, aucune des pièces ni ce qu'elles contiennent. */
    public ItemStack objet(boolean plan) { ItemStack s = new ItemStack(plan ? Registre.PLAN_ENSEMBLE.get() : Registre.ENSEMBLE.get()); CompoundTag t = new CompoundTag(); t.put("ensemble", (plan ? nu() : this).ecrire()); s.set(Registre.DONNEES.get(), CustomData.of(t)); return s; }
    Ensemble nu() { return new Ensemble(nom, effet, mots, blocs.stream().map(b -> new Bloc(b.ou, b.genre, b.coupes, nu(b.poses))).toList(), roulants.stream().map(b -> new Roulant(b.ou, b.vers, nu(b.poses))).toList(), fils, taille); }
    private static List<Posee> nu(List<Posee> l) { return l.stream().map(p -> new Posee(p.pose, dessin(p.reglage, new CompoundTag()))).toList(); }
    /** Ce qu'on a le droit de recopier : un dessin, le modèle d'une régie, ce qu'on a montré à une trieuse. Jamais ce qui se fabrique ou se consomme. */
    private static CompoundTag dessin(CompoundTag de, CompoundTag vers) { for (String k : List.of("dessin", "modele", "tri")) if (de.contains(k)) vers.put(k, de.get(k).copy()); return vers; }
    Ensemble nommer(String n) { return new Ensemble(n, effet, mots, blocs, roulants, fils, taille); }

    // --- les pièces --------------------------------------------------------------------------------------------------------------------------------
    /** Ce dont il est fait : le nom d'une pièce, d'un tuyau, d'un bloc de cadre ou d'un câble, et combien. Un portable ouvert compte comme fermé : c'est la même pièce. */
    public Map<String, Integer> materiaux() {
        Map<String, Integer> m = new LinkedHashMap<>(); for (Bloc b : blocs) { if (!b.genre.isEmpty()) m.merge(b.genre, 1, Integer::sum); for (Posee p : b.poses) m.merge(Ordi.ferme(p.pose.id()), 1, Integer::sum); } for (Roulant r : roulants) { m.merge(FRAME, 1, Integer::sum); for (Posee p : r.poses) m.merge(Ordi.ferme(p.pose.id()), 1, Integer::sum); } if (!fils.isEmpty()) m.merge(CABLE, fils.size(), Integer::sum); return m;
    }
    public int pieces() { return materiaux().values().stream().mapToInt(i -> i).sum(); }
    public static String nomDe(String k) { return switch (k) { case TUYAU -> "Tuyau"; case ANNEAU -> "Bloc de cadre"; case CABLE -> "Câble"; default -> Catalogue.nom(k); }; }
    /** Ce qu'est cet objet pour un ensemble : une pièce vide et d'ici, un tuyau, un bloc de cadre, un câble ; null : rien. */
    public static String cle(ItemStack s) {
        if (s.isEmpty() || s.has(Registre.ORIGINE.get())) return null; if (s.is(Registre.O_TUYAU.get())) return TUYAU; if (s.is(Registre.O_ANNEAU.get())) return ANNEAU; if (s.is(Registre.CABLE.get())) return CABLE;
        return s.getItem() instanceof BionItem i && i.bion(s) != null && Paquet.contenu(Paquet.de(s)).isEmpty() ? i.id(s) : null;
    }
    /** Toutes les pièces, démontées, chacune avec ce qu'elle a : ni plus ni moins. */
    List<ItemStack> demonter() {
        List<ItemStack> l = new ArrayList<>(); java.util.function.Consumer<List<Posee>> f = x -> { for (Posee p : x) Ligne.ranger(l, Paquet.fermer(p, List.of())); };
        for (Bloc b : blocs) { if (!b.genre.isEmpty()) Ligne.ranger(l, CadreBE.objet(b.genre)); f.accept(b.poses); } for (Roulant r : roulants) { Ligne.ranger(l, CadreBE.objet(FRAME)); f.accept(r.poses); } for (Fil x : fils) Ligne.ranger(l, CadreBE.objet(CABLE)); return l;
    }
    /** Monté avec ces pièces-là : chacune garde ce qu'elle a (une batterie vide reste vide). `pris` doit être le compte exact. */
    ItemStack assembler(Collection<ItemStack> pris) {
        Map<String, Deque<CompoundTag>> r = new HashMap<>(); for (ItemStack s : pris) for (int i = 0; i < s.getCount(); i++) r.computeIfAbsent(cle(s), x -> new ArrayDeque<>()).add(Paquet.de(s).copyTag().getCompound("r"));
        java.util.function.UnaryOperator<List<Posee>> f = l -> l.stream().map(p -> { var q = r.get(p.pose.id()); return new Posee(p.pose, dessin(p.reglage, q == null || q.isEmpty() ? new CompoundTag() : q.poll().copy())); }).toList();
        return new Ensemble(nom, effet, mots, blocs.stream().map(b -> new Bloc(b.ou, b.genre, b.coupes, f.apply(b.poses))).toList(), roulants.stream().map(b -> new Roulant(b.ou, b.vers, f.apply(b.poses))).toList(), fils, taille).objet();
    }
    /** Ce qui manque dans ce sac pour en faire un. */
    public Map<String, Integer> manque(Player j) { Map<String, Integer> m = materiaux(); for (ItemStack s : j.getInventory().items) { String k = cle(s); if (k != null) m.computeIfPresent(k, (x, n) -> n > s.getCount() ? n - s.getCount() : null); } return m; }
    /** Prend les pièces dans son sac et donne l'ensemble ; ou une phrase, et rien n'a bougé. */
    String fabriquer(ServerPlayer j) {
        var m = manque(j); if (!m.isEmpty()) { var e = m.entrySet().iterator().next(); return "Il manque : " + e.getValue() + " " + nomDe(e.getKey()); }
        Map<String, Integer> b = materiaux(); List<ItemStack> pris = new ArrayList<>(); for (ItemStack s : j.getInventory().items) { String k = cle(s); int n = k == null ? 0 : Math.min(s.getCount(), b.getOrDefault(k, 0)); if (n > 0) { b.merge(k, -n, Integer::sum); pris.add(s.split(n)); } }
        j.getInventory().setChanged(); Registre.donner(j, assembler(pris)); return null;
    }

    // --- tourner, poser ------------------------------------------------------------------------------------------------------------------------------
    private static final int[] BLOC = {1024, 1024, 1024}; private static final Vec3i NORD = new Vec3i(0, 0, -1);
    /** Son devant regarde maintenant ce côté-là. */
    public Ensemble tourner(Direction devant) {
        if (devant == Direction.NORTH) return this; int r = Rot.de(devant); boolean cote = devant.getAxis() == Direction.Axis.X; int[] t = cote ? new int[]{taille[2], taille[1], taille[0]} : taille;
        java.util.function.UnaryOperator<BlockPos> f = p -> { double[] v = Rot.tourner(r, 2 * p.getX() + 1 - taille[0], 0, 2 * p.getZ() + 1 - taille[2]); return new BlockPos((int) Math.round(v[0] + t[0] - 1) / 2, p.getY(), (int) Math.round(v[2] + t[2] - 1) / 2); };
        return new Ensemble(nom, effet, mots, blocs.stream().map(b -> { int k = 0; for (Direction d : Direction.values()) if ((b.coupes >> d.get3DDataValue() & 1) != 0) k |= 1 << Rot.tourner(r, d).get3DDataValue(); return new Bloc(f.apply(b.ou), b.genre, k, b.poses.stream().map(p -> new Posee(Rot.tourner(p.pose, r, BLOC, BLOC), p.reglage)).toList()); }).toList(),
            roulants.stream().map(b -> new Roulant(f.apply(b.ou), Rot.tourner(r, b.vers), b.poses)).toList(), fils, t);
    }
    /** Le coin de l'ensemble tourné, posé pour que le milieu de son devant soit sur ce bloc. */
    private static BlockPos coin(Ensemble e, Direction devant, BlockPos p) { int[] t = e.taille; return switch (devant) { case NORTH -> p.offset(-(t[0] / 2), 0, 0); case SOUTH -> p.offset(-((t[0] - 1) / 2), 0, 1 - t[2]); case EAST -> p.offset(1 - t[0], 0, -(t[2] / 2)); default -> p.offset(0, 0, -((t[2] - 1) / 2)); }; }
    /** Où il irait : tourné, son coin, et les blocs où ça coince (vide : tout passe). */
    public record Cible(Ensemble e, Direction devant, BlockPos coin, List<BlockPos> genes) { public boolean ok() { return genes.isEmpty(); } }
    /** La même réponse chez le joueur (le fantôme) et au serveur (la pose). null : ce n'est pas un ensemble d'ici. */
    public static Cible viser(Level l, Player j, ItemStack s, BlockHitResult h) {
        Ensemble e = de(s); if (e == null || !s.is(Registre.ENSEMBLE.get())) return null; Direction d = j.getDirection().getOpposite(); for (int i = Grille.tour(s); i > 0; i--) d = d.getClockWise(); Ensemble t = e.tourner(d); BlockPos p = h.getBlockPos();
        if (!l.getBlockState(p).canBeReplaced()) { if (l.getBlockEntity(p) instanceof CadreBE b && !b.portail()) { Cible c = new Cible(t, d, coin(t, d, p), t.genes(l, j, coin(t, d, p))); if (c.ok()) return c; } p = p.relative(h.getDirection()); }
        return new Cible(t, d, coin(t, d, p), t.genes(l, j, coin(t, d, p)));
    }
    List<BlockPos> genes(Level l, Player j, BlockPos coin) {
        List<BlockPos> r = new ArrayList<>(); for (Bloc b : blocs) if (!passe(l, j, coin.offset(b.ou), b)) r.add(coin.offset(b.ou)); if (!r.isEmpty()) return r;
        var la = l.getEntitiesOfClass(LivingEntity.class, new AABB(coin.getX(), coin.getY(), coin.getZ(), coin.getX() + taille[0], coin.getY() + taille[1], coin.getZ() + taille[2]), x -> x.isAlive() && !x.isSpectator()); if (la.isEmpty()) return r;
        for (Bloc b : blocs) { BlockPos p = coin.offset(b.ou); if (la.stream().anyMatch(x -> b.genre.equals(ANNEAU) ? x.getBoundingBox().intersects(new AABB(p).deflate(1e-3)) : b.genre.isEmpty() && b.poses.stream().anyMatch(q -> x.getBoundingBox().intersects(q.pose.boite().move(p).deflate(1e-3))))) r.add(p); } return r;
    }
    private static boolean passe(Level l, Player j, BlockPos p, Bloc b) {
        if (!l.isInWorldBounds(p) || !l.isLoaded(p) || !l.getWorldBorder().isWithinBounds(p) || !l.mayInteract(j, p) || !l.isClientSide && Deplacement.verrou(l, p)) return false; BlockState s = l.getBlockState(p); if (!l.getFluidState(p).isEmpty()) return false; if (s.canBeReplaced()) return true;
        if (!b.genre.isEmpty() || !(l.getBlockEntity(p) instanceof CadreBE c) || c.portail() || c.poses().size() + b.poses.size() > CadreBE.POSES_MAX) return false; for (Posee q : b.poses) { if (!c.libre(q.pose)) return false; for (Posee o : c.poses()) if (Connecteur.mord(q.pose, o.pose)) return false; } return true;
    }
    /** Tout, ou rien. */
    static boolean poser(ServerPlayer j, ItemStack s, BlockHitResult h) {
        ServerLevel l = j.serverLevel(); Cible c = viser(l, j, s, h); if (c == null || !c.ok() || !j.mayBuild()) return false; if (!c.e.poser(l, c.coin, x -> { if (!j.hasInfiniteMaterials()) Registre.donner(j, x); })) return false; for (Bloc b : c.e.blocs) if (l.getBlockEntity(c.coin.offset(b.ou)) instanceof CadreBE k) { Comptoir.signer(k, j); Serrure.signer(k, j); }
        BlockPos p = h.getBlockPos(); l.playSound(null, p, SoundEvents.COPPER_PLACE, SoundSource.BLOCKS, 1, .9f); l.playSound(null, p, SoundEvents.COPPER_TRAPDOOR_CLOSE, SoundSource.BLOCKS, .7f, 1.5f); l.gameEvent(j, net.minecraft.world.level.gameevent.GameEvent.BLOCK_PLACE, p); s.consume(1, j); return true;
    }
    /** Déjà tourné, la place déjà vérifiée. rendre : ce qui n'a pas pu se brancher. */
    boolean poser(ServerLevel l, BlockPos coin, java.util.function.Consumer<ItemStack> rendre) {
        Map<BlockPos, BlockState> avant = new LinkedHashMap<>();
        for (Bloc b : blocs) {
            BlockPos p = coin.offset(b.ou); if (l.getBlockEntity(p) instanceof CadreBE) continue; BlockState s = b.genre.equals(TUYAU) ? TuyauBlock.etat(l, p, b.coupes) : b.genre.equals(ANNEAU) ? Registre.ANNEAU.get().defaultBlockState() : Registre.CADRE.get().defaultBlockState(); avant.put(p, l.getBlockState(p));
            if (!l.setBlock(p, s, Block.UPDATE_ALL)) { avant.forEach((q, a) -> l.setBlock(q, a, Block.UPDATE_ALL)); return false; }
        }
        for (Bloc b : blocs) if (!b.poses.isEmpty() && l.getBlockEntity(coin.offset(b.ou)) instanceof CadreBE c) c.ajouter(b.poses.stream().map(p -> new Posee(p.pose, p.reglage)).toList());
        for (Roulant r : roulants) {
            CubionTuyau e = new CubionTuyau(Registre.CUBION_TUYAU.get(), l); e.poserSur(coin.offset(r.ou), r.vers); int[] f = new int[2]; List<Posee> d = new ArrayList<>(); for (Posee p : r.poses) { int t = CubionTuyau.type(p.pose.id()); if (t != 0) f[p.pose.dir() == Direction.NORTH ? 0 : 1] = t; else d.add(new Posee(p.pose, p.reglage)); }
            e.contenir(d); e.garnir(f[0], f[1]); l.addFreshEntity(e);
        }
        if (!fils.isEmpty()) { Machines.tour(l); Courant k = Courant.de(l); for (Fil f : fils) if (k.relier(borne(coin, f.a, f.pa), borne(coin, f.b, f.pb)) != null) rendre.accept(CadreBE.objet(CABLE)); }
        return true;
    }
    private Borne borne(BlockPos coin, int b, int p) { Bloc x = blocs.get(b); BlockPos q = coin.offset(x.ou); return x.genre.equals(ANNEAU) ? new Borne(q, 1) : Borne.de(q, x.poses.get(p).pose); }

    // --- lire ce qui est monté ----------------------------------------------------------------------------------------------------------------------------
    /** Ce qui est monté là : ce bloc seul, ou tout ce qui se touche et tout ce qu'un câble y relie. devant : le côté qui deviendra son devant. Lève une phrase si c'est trop grand. */
    static Ensemble capturer(ServerLevel l, BlockPos de, boolean seul, Direction devant) {
        Set<BlockPos> vus = new LinkedHashSet<>(List.of(de.immutable())); Deque<BlockPos> file = new ArrayDeque<>(vus); Courant c = Courant.de(l); BlockPos a = de, b = de;
        while (!seul && !file.isEmpty()) {
            BlockPos p = file.poll(); List<BlockPos> v = new ArrayList<>(); for (Direction d : Direction.values()) if (colle(l, p, d)) v.add(p.relative(d).immutable()); for (Borne x : c.ici(p)) { var n = c.noeud(x); if (n != null) for (Borne q : n.cables) if (l.isLoaded(q.pos()) && l.getBlockEntity(q.pos()) instanceof CadreBE) v.add(q.pos()); }
            for (BlockPos q : v) if (vus.add(q)) { a = BlockPos.min(a, q); b = BlockPos.max(b, q); if (b.getX() - a.getX() >= COTE || b.getY() - a.getY() >= COTE || b.getZ() - a.getZ() >= COTE) non("Trop grand : " + COTE + " blocs de côté au plus"); file.add(q); }
        }
        List<Bloc> l1 = new ArrayList<>(); List<Roulant> l2 = new ArrayList<>(); List<Fil> l3 = new ArrayList<>(); List<BlockPos> ordre = new ArrayList<>();
        for (BlockPos p : vus) {
            BlockPos o = p.subtract(a); BlockState s = l.getBlockState(p);
            if (s.getBlock() instanceof TuyauBlock) {
                int k = 0; for (Direction d : Direction.values()) if (TuyauBlock.lien(s, d) == TuyauBlock.Lien.COUPE && vus.contains(p.relative(d))) k |= 1 << d.get3DDataValue(); l1.add(new Bloc(o, TUYAU, k, List.of())); ordre.add(p);
                for (CubionTuyau e : l.getEntitiesOfClass(CubionTuyau.class, new AABB(p))) if (e.sur().equals(p)) { List<Posee> d = new ArrayList<>(e.contenu()); for (int i = 0; i < 2; i++) if (e.face(i) != 0) d.add(new Posee(new Pose(e.face(i) == 1 ? "face_tuyau_a" : "face_tuyau_b", 0, 0, i == 0 ? 0 : 7, Rot.de(i == 0 ? Direction.NORTH : Direction.SOUTH)))); l2.add(new Roulant(o, e.devant(), d)); }
            } else if (l.getBlockEntity(p) instanceof CadreBE x) { List<Posee> d = x.portail() ? List.of() : x.poses().stream().filter(q -> !Etabli.prototype(q.pose.id())).toList(); if (!x.portail() && d.isEmpty()) continue; l1.add(new Bloc(o, x.portail() ? ANNEAU : "", 0, d)); ordre.add(p); }
        }
        if (l1.isEmpty()) non("Il n'y a rien de monté ici"); Set<Set<Borne>> faits = new HashSet<>();
        for (int i = 0; i < l1.size(); i++) for (Borne x : c.ici(ordre.get(i))) { var n = c.noeud(x); int pa = n == null ? -1 : index(l1.get(i), x); if (pa >= 0) for (Borne y : n.cables) { int k = ordre.indexOf(y.pos()), pb = k < 0 ? -1 : index(l1.get(k), y); if (pb >= 0 && faits.add(Set.of(x, y))) l3.add(new Fil(i, pa, k, pb)); } }
        BlockPos t = b.subtract(a); Ensemble e = new Ensemble("", "", "", l1, l2, l3, new int[]{t.getX() + 1, t.getY() + 1, t.getZ() + 1}); if (e.pieces() > PIECES_MAX) non("Trop de pièces : " + PIECES_MAX + " au plus");
        return e.nu().tourner(devant.getAxis() == Direction.Axis.X ? devant.getOpposite() : devant);
    }
    private static int index(Bloc b, Borne x) { if (b.genre.equals(ANNEAU)) return x.n() == 1 ? 0 : -1; for (int i = 0; i < b.poses.size(); i++) if (Borne.de(x.pos(), b.poses.get(i).pose).equals(x)) return i; return -1; }
    /** Ce bloc et celui d'à côté tiennent-ils ensemble ? Deux tuyaux reliés, un tuyau contre des pièces, deux pièces qui se touchent. */
    private static boolean colle(Level l, BlockPos p, Direction d) {
        BlockPos q = p.relative(d); if (!l.isLoaded(q)) return false; boolean t = l.getBlockState(p).getBlock() instanceof TuyauBlock, u = l.getBlockState(q).getBlock() instanceof TuyauBlock; var a = l.getBlockEntity(p) instanceof CadreBE x ? x : null; var b = l.getBlockEntity(q) instanceof CadreBE x ? x : null;
        if (t && u) return true; if (t && b != null || u && a != null) return true; if (a == null || b == null) return false; for (Posee x : a.poses()) for (Posee y : b.poses()) if (x.pose.touche(y.pose, d, Pose.N)) return true; return false;
    }
}
