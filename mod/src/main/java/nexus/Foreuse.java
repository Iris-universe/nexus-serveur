package nexus;

import com.google.gson.*;
import com.mojang.authlib.GameProfile;
import java.nio.charset.StandardCharsets;
import java.util.*;
import net.minecraft.core.*;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.*;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.*;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.item.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.*;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.common.*;
import net.neoforged.neoforge.common.util.*;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.neoforge.items.*;

/**
 * Une face qui mine le bloc devant elle. Ce qui tombe va sur le tapis d'à côté, sinon dans un coffre contre son bloc, sinon elle le garde.
 * Elle ne se réveille qu'à ses rendez-vous (un cran, un bloc fini) ou quand quelque chose change : rien par tick pour une foreuse qui attend.
 * Elle a sa place avec sa pièce : ce qu'elle garde est dans `reglage.soute`, sauvé avec son bloc, et la suit si on la reprend.
 */
public final class Foreuse {
    /** `machine.foreuse` : {"outil": "minecraft:iron_pickaxe", "vitesse": 2}. Ce que cet outil ne sait pas récolter, elle n'y touche pas. */
    record Foret(Item outil, double vitesse) {
        static Foret lire(JsonObject o) {
            if (!o.has("foreuse")) return null; JsonObject f = o.getAsJsonObject("foreuse"); ResourceLocation r = ResourceLocation.tryParse(Univers.texte(f, "outil", "minecraft:iron_pickaxe")); if (r == null || !BuiltInRegistries.ITEM.containsKey(r)) throw new IllegalStateException("foreuse : outil inconnu");
            double v = f.has("vitesse") ? f.get("vitesse").getAsDouble() : 2; if (!(v >= .1 && v <= 100)) throw new IllegalStateException("foreuse : vitesse de 0,1 à 100"); return new Foret(BuiltInRegistries.ITEM.get(r), v);
        }
    }
    /** Piles qu'elle garde quand rien ne les prend. */ static final int SOUTE = 4;
    /** Ce qu'elle montre (`reglage.fore`) : arrêtée, au travail, rien devant, pleine, trop dur, interdit. */ public static final int ARRET = 0, MINE = 1, VIDE = 2, PLEINE = 3, DUR = 4, INTERDIT = 5;
    private static final int CRANS = 5;
    /** Les dimensions où l'univers interdit de creuser à la machine : `"creuser": {"neant:neant": false}`. */ static volatile Set<String> interdites = Set.of();
    static Set<String> interdites(JsonObject u) { Set<String> s = new HashSet<>(); if (u.has("creuser")) for (var e : u.getAsJsonObject("creuser").entrySet()) if (!e.getValue().getAsBoolean()) s.add(e.getKey()); return s; }

    private record Cle(BlockPos pos, Pose pose) {}
    private static final class Etat { long prochain; BlockState bloc; long debut, fin; int cran; }
    private static final Map<ServerLevel, Map<Cle, Etat>> TOUTES = new WeakHashMap<>();
    static void vider() { TOUTES.clear(); }
    static Foret foret(Pose p) { var r = Univers.role(p.id()); return r == null ? null : r.foreuse(); }
    static List<Posee> dans(CadreBE b) { List<Posee> l = List.of(); for (Posee p : b.poses()) if (foret(p.pose) != null) { if (l.isEmpty()) l = new ArrayList<>(); l.add(p); } return l; }
    static boolean arretee(Posee p) { return p.reglage.getBoolean("arret"); }
    static int nombre(ServerLevel l) { return TOUTES.getOrDefault(l, Map.of()).size(); }

    // --- réveiller, commander ------------------------------------------------------------------------------------------------------------------
    /** Ce bloc a changé, ou autour de lui, ou son courant. */
    static void reveiller(CadreBE b) { if (!(b.getLevel() instanceof ServerLevel l) || Miroir.cache(Acces.nom(l))) return; for (Posee p : dans(b)) TOUTES.computeIfAbsent(l, k -> new HashMap<>()).computeIfAbsent(new Cle(b.getBlockPos().immutable(), p.pose), k -> new Etat()).prochain = 0; }
    static void regler(CadreBE b, Posee p, boolean marche) {
        if (arretee(p) != marche || !(b.getLevel() instanceof ServerLevel l)) return; if (marche) p.reglage.remove("arret"); else p.reglage.putBoolean("arret", true); b.setChanged(); Machines.change(b); reveiller(b);
        l.playSound(null, b.getBlockPos(), net.minecraft.sounds.SoundEvents.LEVER_CLICK, SoundSource.BLOCKS, .4f, marche ? .8f : .6f);
    }
    /** Un signal de redstone la fait déjà suivre son niveau : l'impulsion qui l'accompagne ne la bascule pas. */ static boolean sourde;
    /** Un signal arrive dans ces pièces. null : l'inverse de ce qu'elle fait ; deux signaux à la fois n'en font qu'un. */
    static void commander(List<CadreBE.Noeud> l, Boolean marche) { if (sourde) return; for (var n : List.copyOf(l)) if (foret(n.p().pose) != null && n.be().getLevel() instanceof ServerLevel m) { long t = m.getGameTime(); if (marche == null) { if (n.p().recu > t) continue; n.p().recu = t + 5; } regler(n.be(), n.p(), marche == null ? arretee(n.p()) : marche); } }

    // --- travailler ------------------------------------------------------------------------------------------------------------------------------
    static void tour(ServerLevel l) {
        var m = TOUTES.get(l); if (m == null || m.isEmpty()) return; long t = l.getGameTime(); List<Map.Entry<Cle, Etat>> q = null; for (var e : m.entrySet()) if (e.getValue().prochain <= t) { if (q == null) q = new ArrayList<>(); q.add(e); }
        if (q != null) for (var e : q) { Cle k = e.getKey(); if (!l.isLoaded(k.pos) || !(l.getBlockEntity(k.pos) instanceof CadreBE b) || !(b.trouver(k.pose) instanceof Posee p) || foret(k.pose) == null) { cran(l, k, -1); m.remove(k); continue; } Etat x = e.getValue(); int d = avancer(l, b, p, k, x, t); x.prochain = d < 0 ? Long.MAX_VALUE : t + d; }
    }
    /** Dans combien de ticks la réveiller ; -1 : quand quelque chose change. */
    private static int avancer(ServerLevel l, CadreBE b, Posee p, Cle k, Etat x, long t) {
        Foret f = foret(p.pose); boolean courant = Machines.sous(l, k.pos, p.pose), reste = !ecouler(l, b, p);
        if (arretee(p) || !courant) { oublier(l, k, x); montrer(b, p, ARRET); return reste && courant ? 10 : -1; }
        if (reste && soute(p).size() >= SOUTE) { oublier(l, k, x); montrer(b, p, PLEINE); return 10; }
        BlockPos c = cible(k.pos, p.pose); if (!l.isLoaded(c)) { oublier(l, k, x); return 40; } BlockState s = l.getBlockState(c); int non = libre(b, p) ? refus(l, c, s, f) : VIDE; if (non != 0) { oublier(l, k, x); montrer(b, p, non); return 40; }
        if (x.bloc != s) { x.bloc = s; x.debut = t; x.fin = t + Math.max(4, (int) Math.ceil(s.getDestroySpeed(l, c) * 30 / f.vitesse)); x.cran = -1; }
        montrer(b, p, MINE); long d = x.fin - x.debut; if (t < x.fin) { int n = (int) ((t - x.debut) * CRANS / d); if (n != x.cran) { x.cran = n; cran(l, k, n * 10 / CRANS); var q = s.getSoundType(l, c, null); l.playSound(null, c, q.getHitSound(), SoundSource.BLOCKS, .25f, q.getPitch() * .6f); } return (int) Math.max(1, x.debut + (n + 1) * d / CRANS + (((n + 1) * d) % CRANS == 0 ? 0 : 1) - t); }
        // tout ce qui tombe entre dans sa soute au même instant que le bloc disparaît
        FakePlayer j = main(l); ItemStack o = new ItemStack(f.outil); if (NeoForge.EVENT_BUS.post(new BlockEvent.BreakEvent(l, c, s, j)).isCanceled()) { oublier(l, k, x); montrer(b, p, INTERDIT); return 100; }
        List<ItemStack> butin = Block.getDrops(s, l, c, null, j, o); oublier(l, k, x); if (!l.destroyBlock(c, false, j)) return 20; List<ItemStack> g = soute(p); for (ItemStack i : butin) if (!i.isEmpty()) Ligne.ranger(g, i); garder(l, b, p, g); ecouler(l, b, p); return 2;
    }
    private static final GameProfile MAIN = new GameProfile(UUID.nameUUIDFromBytes("nexus:foreuse".getBytes(StandardCharsets.UTF_8)), "[Foreuse]");
    static FakePlayer main(ServerLevel l) { return FakePlayerFactory.get(l, MAIN); }
    private static void oublier(ServerLevel l, Cle k, Etat x) { if (x.bloc != null) { x.bloc = null; cran(l, k, -1); } }
    private static void cran(ServerLevel l, Cle k, int n) { l.destroyBlockProgress(k.hashCode() | 1 << 30, cible(k.pos, k.pose), n); }
    static BlockPos cible(BlockPos p, Pose q) { return p.relative(q.dir()); }
    /** Rien d'autre dans son bloc entre elle et ce qu'elle creuse. */
    private static boolean libre(CadreBE b, Posee p) { AABB a = p.pose.boite().deflate(.02).expandTowards(Vec3.atLowerCornerOf(p.pose.dir().getNormal())); for (Posee o : b.poses()) if (o != p && !(o.pose.cage() && o.pose.contient(p.pose)) && !p.pose.contient(o.pose) && a.intersects(o.pose.boite())) return false; return true; }
    /** 0 : elle peut. Jamais un bloc qui contient quelque chose, ni une pièce, ni un tuyau. */
    static int refus(ServerLevel l, BlockPos c, BlockState s, Foret f) {
        if (s.isAir() || s.getBlock() instanceof LiquidBlock) return VIDE; if (interdites.contains(Acces.nom(l)) || Envoi.protege(l, c, main(l)) || Deplacement.verrou(l, c) || l.isOutsideBuildHeight(c) || !l.getWorldBorder().isWithinBounds(c)) return INTERDIT;
        if (s.getDestroySpeed(l, c) < 0 || s.hasBlockEntity() || s.getBlock() instanceof CadreBlock || s.getBlock() instanceof TuyauBlock || s.requiresCorrectToolForDrops() && !new ItemStack(f.outil).isCorrectToolForDrops(s)) return DUR; return 0;
    }
    private static void montrer(CadreBE b, Posee p, int e) { if (p.reglage.getInt("fore") == e && p.reglage.contains("fore")) return; p.reglage.putInt("fore", e); if (e == MINE) p.reglage.putBoolean("bouge", true); else p.reglage.remove("bouge"); b.rafraichir(); }

    // --- ce qui tombe ------------------------------------------------------------------------------------------------------------------------------
    static List<ItemStack> soute(Posee p) { return p.reglage.contains("soute") ? new ArrayList<>(Ligne.objets(p.reglage.getList("soute", Tag.TAG_COMPOUND), Univers.serveur().registryAccess())) : new ArrayList<>(); }
    private static void garder(ServerLevel l, CadreBE b, Posee p, List<ItemStack> s) { s.removeIf(ItemStack::isEmpty); if (s.isEmpty()) p.reglage.remove("soute"); else p.reglage.put("soute", Ligne.objets(s, l.registryAccess())); b.setChanged(); }
    static ItemStack soute(ServerLevel l, Posee p, int i) { var s = soute(p); return i < s.size() ? s.get(i) : ItemStack.EMPTY; }
    static ItemStack retirer(ServerLevel l, CadreBE b, Posee p, int i, int n, boolean essai) { var s = soute(p); if (i >= s.size()) return ItemStack.EMPTY; int k = Math.min(n, s.get(i).getCount()); ItemStack r = s.get(i).copyWithCount(k); if (!essai) { s.get(i).shrink(k); garder(l, b, p, s); reveiller(b); } return r; }
    /** Vide sa soute : le tapis à côté d'elle, ou un coffre contre son bloc, derrière d'abord. Vrai : il n'y a plus rien. */
    private static boolean ecouler(ServerLevel l, CadreBE b, Posee p) {
        if (!p.reglage.contains("soute")) return true; List<ItemStack> s = soute(p); Vec3 m = Convoi.milieu(b.getBlockPos(), p.pose); Convoi c = Convoi.de(l); Voie.Bande t = c.pres(m, .15); boolean un = false;
        if (t != null) { if (!s.isEmpty() && c.poser(l, t, m, s.get(0), false)) { s.remove(0); un = true; } }
        else for (Direction d : cotes(p.pose.dir())) { BlockPos q = b.getBlockPos().relative(d); if (!l.isLoaded(q) || l.getBlockEntity(q) instanceof CadreBE) continue; IItemHandler h = l.getCapability(Capabilities.ItemHandler.BLOCK, q, d.getOpposite()); if (h == null) continue; for (int i = 0; i < s.size(); i++) { ItemStack r = ItemHandlerHelper.insertItemStacked(h, s.get(i).copy(), false); if (r.getCount() < s.get(i).getCount()) { s.set(i, r); un = true; } } s.removeIf(ItemStack::isEmpty); if (s.isEmpty()) break; }
        if (un) garder(l, b, p, s); return s.isEmpty();
    }
    private static List<Direction> cotes(Direction d) { List<Direction> l = new ArrayList<>(List.of(d.getOpposite())); for (Direction x : new Direction[]{Direction.DOWN, Direction.NORTH, Direction.SOUTH, Direction.WEST, Direction.EAST, Direction.UP}) if (x != d && !l.contains(x)) l.add(x); return l; }
    private Foreuse() {}
}
