package nexus;

import java.util.*;
import net.minecraft.core.*;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.*;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.item.FallingBlockEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.*;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.common.Tags;
import net.neoforged.neoforge.items.*;

/**
 * Une foreuse clipsée devant un cubion sur tuyau : au bout du tuyau, elle mine, pose un tuyau de sa réserve, avance. Une galerie se creuse, et les minerais qu'elle découvre dans les parois sont pris.
 * Soute pleine, plus de tuyaux, plus assez de courant ou un bloc qu'elle ne peut pas passer : il recule jusqu'à l'autre bout, se vide dans ce qui touche ce tuyau, y prend des tuyaux et du courant, et repart.
 * Le courant vient des faces batterie clipsées sur ses côtés : ce que la foreuse prend, et ses moteurs. L'eau, la lave et le vide ne l'arrêtent pas : le tuyau y tient, et rien n'est jamais lâché par terre.
 * Ce qu'elle garde (`soute`, `tubes`, `loin`) est dans le réglage de la foreuse, donc avec le cubion.
 */
final class Taupe {
    static final int TUBES = 64, SOUTE = 9, /** Blocs vides d'affilée avant de renoncer : une grotte se traverse, pas la plaine. */ GROTTE = 128, /** Jusqu'où son foret s'enfonce dans une paroi pour un minerai. */ BRAS = 2, PLEIN_AIR = 8;
    /** Watts de ses deux moteurs avec une foreuse ; watts pris par batterie au départ (vingt-cinq fois ce qu'une vraie accepte : sinon elle attendrait plus qu'elle ne creuse). */ static final int MOTEURS = 30, RECHARGE = 500;
    private static final String PILE = "face_batterie"; private static final TagKey<net.minecraft.world.level.block.Block> MINERAIS = Tags.Blocks.ORES;
    private final CubionTuyau c; private BlockPos cible; private BlockState bloc; private long debut, fin; private int cran = -1, vide; private boolean fait = true; private double du;
    Taupe(CubionTuyau c) { this.c = c; }
    static boolean est(Pose p) { return p.bion() != null && p.bion().accueil() == 4; }
    boolean la() { return piece() != null; }
    private Posee piece() { for (Posee p : c.contenu()) if (est(p.pose) && p.pose.dir() == Direction.NORTH) return p; return null; }
    private void garder(Posee p, List<ItemStack> s, int tubes) { s.removeIf(ItemStack::isEmpty); if (s.isEmpty()) p.reglage.remove("soute"); else p.reglage.put("soute", Ligne.objets(s, c.registryAccess())); if (tubes > 0) p.reglage.putInt("tubes", tubes); else p.reglage.remove("tubes"); c.contenir(c.contenu()); }
    private void montrer(Posee p, int e) { if (p.reglage.contains("fore") && p.reglage.getInt("fore") == e) return; p.reglage.putInt("fore", e); c.contenir(c.contenu()); }
    void oublier() { if (cible != null && c.level() instanceof ServerLevel l) l.destroyBlockProgress(c.getId(), cible, -1); cible = null; bloc = null; cran = -1; }
    /** Ses tuyaux tombent ; ce qu'elle a miné reste dans la foreuse. */
    void vider() { Posee p = piece(); if (p == null || c.level().isClientSide) return; payer(true); int n = p.reglage.getInt("tubes"); if (n > 0) c.spawnAtLocation(new ItemStack(Registre.TUYAU.get(), n)); for (String k : new String[]{"tubes", "fore", "loin", "long"}) p.reglage.remove(k); c.contenir(c.contenu()); }

    // --- son courant ---------------------------------------------------------------------------------------------------------------------------------
    private List<Posee> piles() { List<Posee> l = new ArrayList<>(); for (Posee p : c.contenu()) if (p.pose.id().equals(PILE)) l.add(p); return l; }
    /** Ce qu'une face batterie contient ; neuve, elle est pleine. */
    private static int plein() { return Univers.role(PILE).reserve()[0]; } private static int joules(Posee p) { return p.reglage.contains("J") ? Machines.joules(p.reglage) : plein(); }
    private double energie() { double e = -du; for (Posee p : piles()) e += joules(p); return e; }
    /** Retire ce qui a été pris depuis la dernière fois ; pas à chaque tick, ses pièces seraient renvoyées à tout le monde. */
    private void payer(boolean tout) { if (du < (tout ? 1 : 150)) return; int d = (int) du; du -= d; for (Posee p : piles()) { int j = joules(p), k = Math.min(j, d); if (k < 1) continue; p.reglage.putInt("J", j - k); d -= k; if (d < 1) break; } c.contenir(c.contenu()); }
    /** Il roule. Faux : une foreuse sans courant, il n'avance pas d'un pas. */
    boolean roule(ServerLevel l) { Posee p = piece(); if (p == null) return true; if (energie() <= 0) { payer(true); if (c.tickCount % 10 == 0) charger(l); if (energie() <= 0) { oublier(); montrer(p, Automate.ARRET); return false; } } du += MOTEURS / 20.; payer(false); return true; }
    /** Il change de bloc : combien le séparent de son départ. */
    void pas(boolean avance) { trous.clear(); Posee p = piece(); if (p != null) { int n = Math.max(0, p.reglage.getInt("loin") + (avance ? 1 : -1)); p.reglage.putInt("loin", n); if (n > p.reglage.getInt("long")) p.reglage.putInt("long", n); } }
    /** Prend du courant à ce qui touche son tuyau : une machine montée, une batterie, un générateur. Rend vrai tant qu'il y a à prendre. Appelé toutes les 10 ticks. */
    private boolean charger(ServerLevel l) {
        payer(true); int manque = 0; for (Posee p : piles()) manque += Math.min(RECHARGE / 2, plein() - joules(p)); if (manque < 1) return false; Courant k = Courant.de(l); k.aJour(l); double pris = 0;
        for (Direction d : Direction.values()) for (Courant.Circuit q : Machines.circuits(l, c.sur().relative(d))) { double w = Math.min((q.capacite - q.demande) / 2, manque - pris); for (var n : List.copyOf(q.noeuds)) { if (w - 1e-6 <= 0) break; if (n.isole || n.coupe || n.tient() || n.genre != Courant.Genre.BATTERIE && n.genre != Courant.Genre.GENERATEUR) continue; double x = Math.min(Math.min(w, n.produit / 2.), Courant.maintenant(n, l.getGameTime())); if (x <= 0) continue; k.remplir(l, n, -x); w -= x; pris += x; } }
        int j = (int) (pris + 1e-6); if (j < 1) return false; for (Posee p : piles()) { int a = joules(p), b = Math.min(Math.min(RECHARGE / 2, plein() - a), j); if (b < 1) continue; if (a + b >= plein()) p.reglage.remove("J"); else p.reglage.putInt("J", a + b); j -= b; } c.contenir(c.contenu()); return pris >= (energie() > plein() / 2. ? 50 : 1);   // à moitié pleine, elle n'attend pas un filet de courant
    }

    /** Une foreuse en main se clipse au bout visé, une face batterie sur un côté libre ; des tuyaux vont dans la réserve. */
    boolean clic(Player j, ItemStack s, int bout) {
        Posee p = piece(); String id = s.getItem() instanceof BionItem b && b.bion(s) != null ? b.id(s) : ""; boolean neuve = p == null && !id.isEmpty() && ((BionItem) s.getItem()).bion(s).accueil() == 4, tubes = p != null && s.is(Registre.TUYAU.get().asItem()), pile = id.equals(PILE); if (!neuve && !tubes && !pile || !j.mayBuild()) return false; if (c.level().isClientSide) return true;
        if (tubes) { int n = Math.min(s.getCount(), TUBES - p.reglage.getInt("tubes")); if (n > 0) { garder(p, Automate.soute(p), p.reglage.getInt("tubes") + n); s.consume(n, j); } j.displayClientMessage(Component.literal("Tuyaux : " + p.reglage.getInt("tubes") + " / " + TUBES + (piles().isEmpty() ? " · il lui faut une face batterie" : " · batterie " + Math.round(100 * Math.max(0, energie()) / plein() / piles().size()) + " %")), true); }
        else {
            if (neuve && bout == 1) c.retourner(); Pose q = null; for (Direction d : neuve ? new Direction[]{Direction.NORTH} : new Direction[]{Direction.UP, Direction.EAST, Direction.WEST, Direction.DOWN}) { Pose x = neuve ? new Pose(id, 0, 0, 0, Rot.de(d)) : Grille.plaque(Catalogue.bion(id), new Pose("cubion", 0, 0, 0, Rot.de(Direction.NORTH)), d, 0); if (c.contenu().stream().noneMatch(o -> o.pose.gene(x))) { q = x; break; } }
            if (q == null) return true; List<Posee> l = new ArrayList<>(c.contenu()); l.add(new Posee(q, Paquet.de(s).copyTag().getCompound("r"))); c.contenir(l); s.consume(1, j);
        }
        c.level().playSound(null, c.blockPosition(), SoundEvents.COPPER_TRAPDOOR_CLOSE, SoundSource.BLOCKS, .7f, 1.6f); return true;
    }
    /** Il rentre au départ, en montrant pourquoi. */
    private boolean rentrer(Posee p, int pourquoi) { oublier(); montrer(p, pourquoi); vide = 0; c.aller(-1, c.tourne()); return true; }
    /** Il est au bout du tuyau. Vrai : il a quelque chose à y faire, qu'il ne s'arrête pas. */
    boolean bout(ServerLevel l) {
        Posee p = piece(); if (p == null) return false; List<ItemStack> s = Automate.soute(p); int tubes = p.reglage.getInt("tubes"); if (!c.avance()) return depot(l, p, s, tubes);
        var f = Univers.role(p.pose.id()) == null ? null : Univers.role(p.pose.id()).foreuse(); if (f == null) return false; int watts = Univers.role(p.pose.id()).watts();
        // de quoi revenir, une marge, et le bloc d'après
        double retour = (p.reglage.getInt("loin") + 2) * MOTEURS * 1.2 + watts * 3; if (s.size() >= SOUTE || tubes < 1 || energie() < retour) { fini(p, !fait && s.isEmpty() && tubes > 0); return rentrer(p, Automate.PLEINE); }   // partie pleine, et rien fait : la galerie est trop longue pour ses batteries
        Direction d = c.devantLui(); BlockPos q = c.sur().relative(d); if (!l.isLoaded(q)) return true; long t = l.getGameTime();
        if (cible != null && l.getBlockState(cible) != bloc) oublier();
        if (cible == null) { BlockPos m = filon(l, d, f); if (m != null) viser(l, m, f, t); }
        if (cible == null) {
            BlockState b = l.getBlockState(q); var bouge = l.getEntitiesOfClass(FallingBlockEntity.class, new AABB(q).expandTowards(0, 3, 0)); if (!bouge.isEmpty()) return true;   // du gravier tombe : il se poserait sur le tuyau et se perdrait
            if (b.canBeReplaced() || b.getBlock() instanceof LiquidBlock) {
                if (vide >= (l.canSeeSky(q) ? PLEIN_AIR : GROTTE)) { fini(p, true); return rentrer(p, Automate.VIDE); }
                if (Foreuse.ferme(l, q, Automate.main(l))) { fini(p, true); return rentrer(p, Automate.INTERDIT); } if (!l.setBlock(q, TuyauBlock.etat(l, q, 0), 3) || !(l.getBlockState(q).getBlock() instanceof TuyauBlock)) return true;
                l.playSound(null, q, SoundEvents.COPPER_PLACE, SoundSource.BLOCKS, .6f, 1.2f); vide++; fait = true; garder(p, s, tubes - 1); montrer(p, Automate.VIDE); c.suivre(d); return true;
            }
            int non = Foreuse.refus(l, q, b, f); if (non != 0) { fini(p, true); return rentrer(p, non); } viser(l, q, f, t);
        }
        montrer(p, Automate.MINE); du += watts / 20.; payer(false); if (t < fin) { int n = (int) ((t - debut) * 5 / (fin - debut)); if (n != cran) { cran = n; l.destroyBlockProgress(c.getId(), cible, n * 2); var z = bloc.getSoundType(l, cible, null); l.playSound(null, cible, z.getHitSound(), SoundSource.BLOCKS, .25f, z.getPitch() * .6f); } return true; }
        BlockPos k = cible; BlockState b = bloc; oublier(); int r = Foreuse.casser(l, k, b, f, s); if (r != 0) { if (!k.equals(q)) { sauf.add(k); return true; } fini(p, true); return rentrer(p, r); } if (k.equals(q)) vide = -1; else trous.add(k); fait = true; garder(p, s, tubes); return true;
    }
    private void viser(ServerLevel l, BlockPos q, Foreuse.Foret f, long t) { cible = q; bloc = l.getBlockState(q); debut = t; fin = t + Foreuse.duree(l, q, bloc, f); }
    private static void fini(Posee p, boolean f) { if (f) p.reglage.putBoolean("fini", true); else p.reglage.remove("fini"); }
    /** Un bloc protégé par un autre mod : on ne le redemande pas sans fin. */ private final Set<BlockPos> sauf = new HashSet<>(), /** Les minerais pris d'ici : le filon continue derrière. */ trous = new HashSet<>();
    /** Le minerai le plus proche qui touche ce tuyau, ou qui touche un minerai qui le touche, à 3 blocs au plus : elle suit le filon. Pas celui qui retient de la lave ou de l'eau. */
    private BlockPos filon(ServerLevel l, Direction d, Foreuse.Foret f) {
        BlockPos o = c.sur(); ArrayDeque<BlockPos> file = new ArrayDeque<>(); Set<BlockPos> vus = new HashSet<>(List.of(o)); file.add(o); BlockPos mieux = null; int loin = 99;
        while (!file.isEmpty()) { BlockPos x = file.poll(); boolean depart = x.equals(o); for (BlockPos y : BlockPos.betweenClosed(x.offset(-1, -1, -1), x.offset(1, 1, 1))) {
            if (depart && y.distManhattan(o) != 1 || Math.max(Math.abs(y.getX() - o.getX()), Math.max(Math.abs(y.getY() - o.getY()), Math.abs(y.getZ() - o.getZ()))) > 3 || vus.contains(y)) continue; BlockPos q = y.immutable(); vus.add(q); if (!l.isLoaded(q)) continue; BlockState b = l.getBlockState(q); if (trous.contains(q)) { file.add(q); continue; } if (!b.is(MINERAIS)) continue; file.add(q);
            int n = q.distManhattan(o); if (n < loin && !sauf.contains(q) && Foreuse.refus(l, q, b, f) == 0 && sec(l, q)) { loin = n; mieux = q; } } }
        if (mieux != null) return mieux;
        // rien à portée : son foret s'enfonce de deux blocs dans chaque paroi si un minerai l'y attend, en cassant la roche qui l'en sépare
        for (Direction s : Direction.values()) if (s.getAxis() != d.getAxis()) { mieux = null; for (int i = 1; i <= BRAS; i++) { BlockPos q = o.relative(s, i); if (trous.contains(q)) continue; if (!l.isLoaded(q) || sauf.contains(q)) break; BlockState b = l.getBlockState(q); if (b.isAir() || b.is(MINERAIS) || b.getBlock() instanceof TuyauBlock || Foreuse.refus(l, q, b, f) != 0 || !sec(l, q)) break; if (mieux == null) mieux = q;
            for (Direction e : Direction.values()) { BlockPos m = q.relative(e); if (!vus.contains(m) && l.isLoaded(m) && l.getBlockState(m).is(MINERAIS) && !sauf.contains(m) && Foreuse.refus(l, m, l.getBlockState(m), f) == 0 && sec(l, m)) return mieux; } } }
        return null;
    }
    private static boolean sec(ServerLevel l, BlockPos q) { for (Direction d : Direction.values()) if (!l.getFluidState(q.relative(d)).isEmpty()) return false; return true; }
    /** Revenu au départ : ce qui touche ce tuyau prend ce qu'elle a miné, donne des tuyaux et du courant. Un coffre où il y a des tuyaux ne reçoit le butin que s'il est seul. Rien ne touche : il s'arrête là. */
    private boolean depot(ServerLevel l, Posee p, List<ItemStack> s, int tubes) {
        p.reglage.remove("loin"); sauf.clear(); if (c.tickCount % 10 != 0) return true; List<IItemHandler> coffres = new ArrayList<>(), reserve = new ArrayList<>(); boolean change = false, tapis = false, source = false; Convoi v = Convoi.de(l);
        for (Direction d : Direction.values()) {
            BlockPos q = c.sur().relative(d); if (!l.isLoaded(q)) continue; source |= !Machines.circuits(l, q).isEmpty(); Voie.Bande t = tapis(l, v, q); if (t != null) { tapis = true; Vec3 m = t.boite().getCenter(); if (!s.isEmpty() && v.poser(l, t, m, s.get(0), false)) { s.remove(0); change = true; } }
            IItemHandler h = l.getCapability(Capabilities.ItemHandler.BLOCK, q, d.getOpposite()); if (h == null) continue; boolean tuyaux = false; for (int i = 0; i < h.getSlots(); i++) tuyaux |= h.getStackInSlot(i).is(Registre.TUYAU.get().asItem()); (tuyaux ? reserve : coffres).add(h);
        }
        if (!tapis) for (IItemHandler h : coffres.isEmpty() ? reserve : coffres) for (int i = 0; i < s.size(); i++) { ItemStack r = ItemHandlerHelper.insertItemStacked(h, s.get(i).copy(), false); if (r.getCount() < s.get(i).getCount()) { s.set(i, r); change = true; } }
        for (IItemHandler h : reserve) for (int i = 0; i < h.getSlots() && tubes < TUBES; i++) if (h.getStackInSlot(i).is(Registre.TUYAU.get().asItem())) { int n = h.extractItem(i, TUBES - tubes, false).getCount(); tubes += n; change |= n > 0; }
        if (change) garder(p, s, tubes); s.removeIf(ItemStack::isEmpty); boolean charge = charger(l); if (!tapis && !source && coffres.isEmpty() && reserve.isEmpty()) return false;
        if (!s.isEmpty()) return tapis || !coffres.isEmpty() || !reserve.isEmpty(); boolean f = p.reglage.getBoolean("fini"); if (charge) { if (!f) montrer(p, Automate.PLEINE); return true; } if (f) { fini(p, false); c.contenir(c.contenu()); return false; }
        if (tubes < 1) return !coffres.isEmpty() || !reserve.isEmpty(); if (energie() < Math.min(plein() * piles().size() * .95, plein() / 4. + p.reglage.getInt("long") * MOTEURS * 2.4)) {   // de quoi aller au bout, y travailler et revenir
            montrer(p, Automate.ARRET); return true; } montrer(p, Automate.VIDE); fait = false; c.aller(1, c.tourne()); return true;
    }
    /** Le tapis de ce bloc qui passe au ras du tuyau. */
    private Voie.Bande tapis(ServerLevel l, Convoi v, BlockPos q) { if (!(l.getBlockEntity(q) instanceof CadreBE b)) return null; Vec3 o = Vec3.atCenterOf(c.sur()); Voie.Bande m = null; double loin = .75 * .75; for (Posee x : b.poses()) if (Automate.tapis(x.pose)) { Voie.Bande t = v.bande(q, x.pose); if (t == null || t.tri()) continue; double e = t.boite().distanceToSqr(o); if (e < loin) { loin = e; m = t; } } return m; }
}
