package nexus;

import java.util.*;
import net.minecraft.core.*;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.*;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.*;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.*;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.neoforge.items.ItemHandlerHelper;

/**
 * Un bras à pince (`"geste": "bras"`) : en marche il prend ce qu'il a devant lui, arrêté il le repose. Par terre, dans un coffre, sur un tapis, ou un bloc léger entier.
 * Ce qu'il tient est dans sa soute (Automate) : il voyage avec son robot, et part avec la pièce si on la reprend.
 */
final class Bras {
    /** Un geste, en tours ; une prise dans un coffre. */ static final int GESTE = 12, PRISE = 16; /** Plus dur que ça, c'est trop lourd : la pierre passe, pas le fer. */ static final float LEGER = 2;
    static boolean est(Posee p) { return Univers.role(p.pose.id()) instanceof Machines.Role r && r.nature().geste().equals("bras"); }
    /** On vient de lui demander l'inverse, et il ne l'a pas encore essayé : son robot attend. */
    static boolean occupe(ServerLevel l, CadreBE b) { for (Posee p : b.poses()) if (est(p) && p.reglage.contains("vu") && Automate.arretee(p) == p.reglage.getBoolean("vu") && Machines.sous(l, b.getBlockPos(), p.pose)) return true; return false; }

    static int avancer(ServerLevel l, CadreBE b, Posee p, Automate.Cle k, Automate.Etat x, long t) {
        if (!p.reglage.contains("vu")) { p.reglage.putBoolean("vu", false); p.reglage.putBoolean("arret", true); b.setChanged(); Machines.change(b); Automate.montrer(b, p, Automate.ARRET); return -1; }
        boolean prend = !Automate.arretee(p), plein = p.reglage.contains("soute"); if (prend == plein) { x.fin = 0; vu(b, p, prend); Automate.montrer(b, p, plein ? Automate.MINE : Automate.ARRET); return -1; }
        if (!Machines.sous(l, k.pos(), p.pose)) { x.fin = 0; Automate.montrer(b, p, Nature.manque(b, p) != null ? Automate.TENSION : Automate.ARRET); return -1; }
        BlockPos c = Automate.cible(k.pos(), p.pose); if (!l.isLoaded(c) || Foreuse.ferme(l, c, Automate.main(l))) { x.fin = 0; vu(b, p, prend); Automate.montrer(b, p, Automate.INTERDIT); return 40; }
        if (x.fin == 0) { x.fin = t + GESTE; p.reglage.putLong("t0", t); b.rafraichir(); return GESTE; } if (t < x.fin) return (int) (x.fin - t); x.fin = 0;
        int e = prend ? prendre(l, b, p, c) : poser(l, b, p, c); vu(b, p, prend); Automate.montrer(b, p, e); if (e == Automate.MINE || e == Automate.ARRET) { b.rafraichir(); l.playSound(null, c, SoundEvents.COPPER_TRAPDOOR_CLOSE, SoundSource.BLOCKS, .4f, prend ? 1.9f : 1.6f); return -1; } return 20;
    }
    private static void vu(CadreBE b, Posee p, boolean v) { if (p.reglage.getBoolean("vu") != v) { p.reglage.putBoolean("vu", v); b.setChanged(); } }

    private static int prendre(ServerLevel l, CadreBE b, Posee p, BlockPos c) {
        for (ItemEntity i : l.getEntitiesOfClass(ItemEntity.class, new AABB(c).inflate(0, .1, 0), i -> i.isAlive() && !i.getItem().isEmpty())) { tenir(l, b, p, i.getItem().copy()); i.discard(); return Automate.MINE; }
        Convoi v = Convoi.de(l); Vec3 m = Vec3.atCenterOf(c); Voie.Bande d = v.pres(m, .5); if (d != null) { ItemStack s = v.prendre(l, d, m, .5, x -> true); if (!s.isEmpty()) { tenir(l, b, p, s); return Automate.MINE; } return Automate.VIDE; }
        var h = Convoi.recevoir(l, c, m, p.pose.dir().getOpposite()); if (h != null) { for (int i = 0; i < h.getSlots(); i++) { ItemStack s = h.extractItem(i, PRISE, false); if (!s.isEmpty()) { tenir(l, b, p, s); return Automate.MINE; } } return Automate.VIDE; }
        BlockState s = l.getBlockState(c); if (s.isAir() || !s.getFluidState().isEmpty()) return Automate.VIDE; if (!leger(l, c, s)) return Automate.DUR; var main = Automate.main(l);
        ItemStack outil = new ItemStack(Items.NETHERITE_PICKAXE); outil.enchant(l.registryAccess().lookupOrThrow(Registries.ENCHANTMENT).getOrThrow(Enchantments.SILK_TOUCH), 1); List<ItemStack> t = Block.getDrops(s, l, c, null, main, outil); if (t.size() != 1 || t.get(0).getCount() != 1 || !t.get(0).is(s.getBlock().asItem())) return Automate.DUR;
        if (NeoForge.EVENT_BUS.post(new BlockEvent.BreakEvent(l, c, s, main)).isCanceled() || !l.removeBlock(c, false)) return Automate.INTERDIT; tenir(l, b, p, t.get(0)); return Automate.MINE;
    }
    /** Un bloc entier à lui tout seul, qui ne contient rien. */
    private static boolean leger(ServerLevel l, BlockPos c, BlockState s) { float d = s.getDestroySpeed(l, c); return d >= 0 && d <= LEGER && !s.hasBlockEntity() && !(s.getBlock() instanceof CadreBlock) && !(s.getBlock() instanceof TuyauBlock) && !s.hasProperty(BlockStateProperties.DOUBLE_BLOCK_HALF) && !s.hasProperty(BlockStateProperties.BED_PART); }
    private static void tenir(ServerLevel l, CadreBE b, Posee p, ItemStack s) { Automate.garder(l, b, p, new ArrayList<>(List.of(s))); }

    private static int poser(ServerLevel l, CadreBE b, Posee p, BlockPos c) {
        List<ItemStack> g = Automate.soute(p); ItemStack s = g.get(0); Convoi v = Convoi.de(l); Vec3 m = Vec3.atCenterOf(c); Voie.Bande d = v.pres(m, .5); if (d != null) { if (!v.poser(l, d, m, s.copy(), false)) return Automate.PLEINE; g.remove(0); Automate.garder(l, b, p, g); return Automate.ARRET; }
        var h = Convoi.recevoir(l, c, m, p.pose.dir().getOpposite()); if (h != null) { ItemStack r = ItemHandlerHelper.insertItemStacked(h, s.copy(), false); g.set(0, r); boolean fini = r.isEmpty(); Automate.garder(l, b, p, g); return fini ? Automate.ARRET : Automate.PLEINE; }
        BlockState q = l.getBlockState(c); if (s.getCount() == 1 && Poseuse.bloc(s) && q.canBeReplaced() && Poseuse.poserBloc(l, b.getBlockPos(), c, p.pose.dir(), s.copy())) { g.remove(0); Automate.garder(l, b, p, g); return Automate.ARRET; }
        if (!q.getCollisionShape(l, c).isEmpty()) return Automate.PLEINE; ItemEntity i = new ItemEntity(l, m.x, c.getY() + .2, m.z, s.copy(), 0, 0, 0); i.setDefaultPickUpDelay(); if (!l.addFreshEntity(i)) return Automate.PLEINE; g.remove(0); Automate.garder(l, b, p, g); return Automate.ARRET;
    }
    private Bras() {}
}
