package nexus;

import java.util.*;
import net.minecraft.core.*;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.*;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.*;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.items.*;

/**
 * Une foreuse clipsée devant un cubion sur tuyau : au bout du tuyau, elle mine, pose un tuyau de sa réserve, avance. Une galerie se creuse.
 * Soute pleine ou plus de tuyaux : il recule jusqu'à l'autre bout, se vide dans le coffre qui touche ce tuyau, y prend des tuyaux, et repart.
 * Ce qu'elle garde (`soute`, `tubes`) est dans le réglage de la foreuse, donc avec le cubion.
 */
final class Taupe {
    static final int TUBES = 64; private final CubionTuyau c; private BlockPos cible; private BlockState bloc; private long debut, fin; private int cran = -1, vide;
    Taupe(CubionTuyau c) { this.c = c; }
    static boolean est(Pose p) { return p.bion() != null && p.bion().accueil() == 4; }
    private Posee piece() { for (Posee p : c.contenu()) if (est(p.pose) && p.pose.dir() == Direction.NORTH) return p; return null; }
    private void garder(Posee p, List<ItemStack> s, int tubes) { s.removeIf(ItemStack::isEmpty); if (s.isEmpty()) p.reglage.remove("soute"); else p.reglage.put("soute", Ligne.objets(s, c.registryAccess())); if (tubes > 0) p.reglage.putInt("tubes", tubes); else p.reglage.remove("tubes"); c.contenir(c.contenu()); }
    private void montrer(Posee p, int e) { if (p.reglage.contains("fore") && p.reglage.getInt("fore") == e) return; p.reglage.putInt("fore", e); c.contenir(c.contenu()); }
    void oublier() { if (cible != null && c.level() instanceof ServerLevel l) l.destroyBlockProgress(c.getId(), cible, -1); cible = null; bloc = null; cran = -1; }
    /** Ses tuyaux tombent ; ce qu'elle a miné reste dans la foreuse. */
    void vider() { Posee p = piece(); if (p == null || c.level().isClientSide) return; int n = p.reglage.getInt("tubes"); if (n > 0) c.spawnAtLocation(new ItemStack(Registre.TUYAU.get(), n)); p.reglage.remove("tubes"); p.reglage.remove("fore"); c.contenir(c.contenu()); }

    /** Une foreuse en main se clipse devant ; des tuyaux vont dans la réserve. */
    boolean clic(Player j, ItemStack s) {
        Posee p = piece(); boolean neuve = p == null && s.getItem() instanceof BionItem b && b.bion(s) != null && b.bion(s).accueil() == 4, tubes = p != null && s.is(Registre.TUYAU.get().asItem()); if (!neuve && !tubes || !j.mayBuild()) return false; if (c.level().isClientSide) return true;
        if (neuve) { var b = (BionItem) s.getItem(); List<Posee> l = new ArrayList<>(c.contenu()); Pose q = new Pose(b.id(s), 0, 0, 0, Rot.de(Direction.NORTH)); for (Posee o : l) if (o.pose.gene(q)) return true; l.add(new Posee(q, Paquet.de(s).copyTag().getCompound("r"))); c.contenir(l); s.consume(1, j); }
        else { int n = Math.min(s.getCount(), TUBES - p.reglage.getInt("tubes")); if (n > 0) { garder(p, Automate.soute(p), p.reglage.getInt("tubes") + n); s.consume(n, j); } j.displayClientMessage(Component.literal("Tuyaux : " + piece().reglage.getInt("tubes") + " / " + TUBES), true); }
        c.level().playSound(null, c.blockPosition(), SoundEvents.COPPER_TRAPDOOR_CLOSE, SoundSource.BLOCKS, .7f, 1.6f); return true;
    }
    /** Il est au bout du tuyau. Vrai : il a quelque chose à y faire, qu'il ne s'arrête pas. */
    boolean bout(ServerLevel l) {
        Posee p = piece(); if (p == null) return false; List<ItemStack> s = Automate.soute(p); int tubes = p.reglage.getInt("tubes"); if (!c.avance()) return coffre(l, p, s, tubes);
        if (s.size() >= Automate.SOUTE || tubes < 1) { oublier(); montrer(p, Automate.PLEINE); c.aller(-1, c.tourne()); return true; }
        Direction d = c.devantLui(); BlockPos q = c.sur().relative(d); if (!l.isLoaded(q)) return false; BlockState b = l.getBlockState(q); if (!q.equals(cible) || b != bloc) oublier();
        if (b.canBeReplaced() && b.getFluidState().isEmpty()) {
            if (vide >= 8) { vide = 0; montrer(p, Automate.VIDE); return false; }   // sortie à l'air libre : elle s'arrête
            if (Foreuse.ferme(l, q, Automate.main(l))) { montrer(p, Automate.INTERDIT); return false; } if (!l.setBlock(q, TuyauBlock.etat(l, q, 0), 3) || !(l.getBlockState(q).getBlock() instanceof TuyauBlock)) return false;
            l.playSound(null, q, SoundEvents.COPPER_PLACE, SoundSource.BLOCKS, .6f, 1.2f); vide++; garder(p, s, tubes - 1); montrer(p, Automate.VIDE); c.suivre(d); return true;
        }
        var f = Univers.role(p.pose.id()) == null ? null : Univers.role(p.pose.id()).foreuse(); int non = f == null || b.getBlock() instanceof LiquidBlock ? Automate.DUR : Foreuse.refus(l, q, b, f); if (non != 0) { montrer(p, non); return false; }
        long t = l.getGameTime(); if (cible == null) { cible = q; bloc = b; debut = t; fin = t + Foreuse.duree(l, q, b, f); } montrer(p, Automate.MINE);
        if (t < fin) { int n = (int) ((t - debut) * 5 / (fin - debut)); if (n != cran) { cran = n; l.destroyBlockProgress(c.getId(), q, n * 2); var z = b.getSoundType(l, q, null); l.playSound(null, q, z.getHitSound(), SoundSource.BLOCKS, .25f, z.getPitch() * .6f); } return true; }
        oublier(); int r = Foreuse.casser(l, q, b, f, s); if (r != 0) { montrer(p, r); return false; } vide = -1; garder(p, s, tubes); return true;
    }
    /** Revenu au départ : un coffre qui touche ce tuyau prend ce qu'elle a miné et donne des tuyaux. Sans coffre, il s'arrête là. */
    private boolean coffre(ServerLevel l, Posee p, List<ItemStack> s, int tubes) {
        if (c.tickCount % 10 != 0) return true; boolean un = false, change = false;
        for (Direction d : Direction.values()) {
            BlockPos q = c.sur().relative(d); IItemHandler h = l.isLoaded(q) ? l.getCapability(Capabilities.ItemHandler.BLOCK, q, d.getOpposite()) : null; if (h == null) continue; un = true;
            for (int i = 0; i < s.size(); i++) { ItemStack r = ItemHandlerHelper.insertItemStacked(h, s.get(i).copy(), false); if (r.getCount() < s.get(i).getCount()) { s.set(i, r); change = true; } }
            for (int i = 0; i < h.getSlots() && tubes < TUBES; i++) if (h.getStackInSlot(i).is(Registre.TUYAU.get().asItem())) { int n = h.extractItem(i, TUBES - tubes, false).getCount(); tubes += n; change |= n > 0; }
        }
        if (change) garder(p, s, tubes); s.removeIf(ItemStack::isEmpty); if (!un) return false; if (s.isEmpty() && tubes > 0) { montrer(p, Automate.VIDE); c.aller(1, c.tourne()); } return true;
    }
}
