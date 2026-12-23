package nexus;

import java.util.*;
import net.minecraft.core.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.*;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.*;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.items.IItemHandler;

/** Une face qui pose un bloc devant elle dès que la place est libre. Elle se sert sur le tapis à côté d'elle, sinon dans un coffre contre son bloc ; on peut aussi lui en donner à la main. */
final class Poseuse {
    private static boolean bloc(ItemStack s) { return s.getItem() instanceof BlockItem && !(s.getItem() instanceof BionItem); }
    static boolean garnir(ServerLevel l, CadreBE b, Posee p, ItemStack s) { List<ItemStack> g = Automate.soute(p); if (!bloc(s) || g.size() >= Automate.SOUTE) return false; Ligne.ranger(g, s); Automate.garder(l, b, p, g); Automate.reveiller(b); b.rafraichir(); return true; }
    static int avancer(ServerLevel l, CadreBE b, Posee p) {
        if (Automate.arretee(p) || !Machines.sous(l, b.getBlockPos(), p.pose)) { Automate.montrer(b, p, Automate.ARRET); return -1; }
        List<ItemStack> s = Automate.soute(p); if (s.isEmpty()) { int d = servir(l, b, p); if (d != 0) { Automate.montrer(b, p, Automate.VIDE); return d; } s = Automate.soute(p); }
        BlockPos c = Automate.cible(b.getBlockPos(), p.pose); if (!l.isLoaded(c)) return 40; BlockState avant = l.getBlockState(c); if (!avant.canBeReplaced()) { Automate.montrer(b, p, Automate.PLEINE); return 40; }
        FakePlayer j = Automate.main(l); if (Foreuse.ferme(l, c, j)) { Automate.montrer(b, p, Automate.INTERDIT); return 40; } if (!Foreuse.libre(b, p)) { Automate.montrer(b, p, Automate.DUR); return 40; }
        Direction d = p.pose.dir(); Vec3 m = Vec3.atCenterOf(b.getBlockPos()); j.setPos(m.x, m.y - j.getEyeHeight(), m.z); j.setYRot(d.getAxis() == Direction.Axis.Y ? 0 : d.toYRot()); j.setYHeadRot(j.getYRot()); j.setXRot(d == Direction.UP ? -90 : d == Direction.DOWN ? 90 : 0);
        ItemStack un = s.get(0).copyWithCount(1); j.setItemInHand(InteractionHand.MAIN_HAND, un); boolean fait; try { fait = un.useOn(new UseOnContext(l, j, InteractionHand.MAIN_HAND, un, new BlockHitResult(Vec3.atCenterOf(c), d.getOpposite(), c, true))).consumesAction() && un.isEmpty(); } finally { j.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY); }
        if (!fait) { Automate.montrer(b, p, Automate.DUR); return 20; } s.get(0).shrink(1); Automate.garder(l, b, p, s); Automate.montrer(b, p, Automate.MINE); b.rafraichir(); return 10;
    }
    /** 0 : elle a de quoi ; sinon, dans combien de ticks regarder de nouveau. */
    private static int servir(ServerLevel l, CadreBE b, Posee p) {
        Vec3 m = Convoi.milieu(b.getBlockPos(), p.pose); Convoi c = Convoi.de(l); Voie.Bande t = c.pres(m, .15); boolean source = t != null;
        if (t != null) { ItemStack s = c.prendre(l, t, m, .15, Poseuse::bloc); if (!s.isEmpty()) { Automate.garder(l, b, p, new ArrayList<>(List.of(s))); return 0; } return 4; }
        for (Direction d : Foreuse.cotes(p.pose.dir())) { BlockPos q = b.getBlockPos().relative(d); if (!l.isLoaded(q) || l.getBlockEntity(q) instanceof CadreBE) continue; IItemHandler h = l.getCapability(Capabilities.ItemHandler.BLOCK, q, d.getOpposite()); if (h == null) continue; source = true; for (int i = 0; i < h.getSlots(); i++) if (bloc(h.extractItem(i, 16, true))) { Automate.garder(l, b, p, new ArrayList<>(List.of(h.extractItem(i, 16, false)))); return 0; } }
        return source ? 10 : 40;
    }
    private Poseuse() {}
}
