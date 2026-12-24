package nexus;

import java.util.*;
import net.minecraft.core.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.*;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.*;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.items.IItemHandler;

/**
 * Une face qui pose devant elle dès que la place est libre : un bloc, ou une pièce. Elle se sert sur le tapis à côté d'elle, sinon dans un coffre contre son bloc ; on peut aussi lui en donner à la main.
 * Une pièce se pose comme à la main, avec les mêmes règles (Grille) : elle va tout droit jusqu'à ce qu'elle touche, et s'y clipse. Contre une autre pièce, elle ne la pose que reliée ; sinon elle attend.
 */
final class Poseuse {
    static boolean bloc(ItemStack s) { return s.getItem() instanceof BlockItem && !(s.getItem() instanceof BionItem); }
    /** Une pièce qui se pose sur la grille : bion, face, cubion et ce qu'il contient. */
    private static boolean piece(ItemStack s) { return s.getItem() instanceof BionItem i && i.bion(s) != null && i.bion(s).surGrille(); }
    static boolean prend(ItemStack s) { return bloc(s) || piece(s); }
    static boolean garnir(ServerLevel l, CadreBE b, Posee p, ItemStack s) { List<ItemStack> g = Automate.soute(p); if (!prend(s) || g.size() >= Automate.SOUTE) return false; Ligne.ranger(g, s); Automate.garder(l, b, p, g); Automate.reveiller(b); b.rafraichir(); return true; }
    static int avancer(ServerLevel l, CadreBE b, Posee p) {
        if (Automate.arretee(p) || !Machines.sous(l, b.getBlockPos(), p.pose)) { Automate.montrer(b, p, Automate.ARRET); return -1; }
        List<ItemStack> s = Automate.soute(p); if (s.isEmpty()) { int d = servir(l, b, p); if (d != 0) { Automate.montrer(b, p, Automate.VIDE); return d; } s = Automate.soute(p); }
        if (piece(s.get(0))) return monter(l, b, p, s);
        BlockPos c = Automate.cible(b.getBlockPos(), p.pose); if (!l.isLoaded(c)) return 40; BlockState avant = l.getBlockState(c); if (!avant.canBeReplaced()) { Automate.montrer(b, p, Automate.PLEINE); return 40; }
        FakePlayer j = Automate.main(l); if (Foreuse.ferme(l, c, j)) { Automate.montrer(b, p, Automate.INTERDIT); return 40; } if (!Foreuse.libre(b, p)) { Automate.montrer(b, p, Automate.DUR); return 40; }
        if (!poserBloc(l, b.getBlockPos(), c, p.pose.dir(), s.get(0).copyWithCount(1))) { Automate.montrer(b, p, Automate.DUR); return 20; } s.get(0).shrink(1); Automate.garder(l, b, p, s); Automate.montrer(b, p, Automate.MINE); b.rafraichir(); return 10;
    }
    /** Un bloc, posé là comme à la main. Faux : il n'y tient pas. */
    static boolean poserBloc(ServerLevel l, BlockPos de, BlockPos c, Direction d, ItemStack un) { FakePlayer j = Automate.main(l); placer(j, Vec3.atCenterOf(de), d); j.setItemInHand(InteractionHand.MAIN_HAND, un); try { return un.useOn(new UseOnContext(l, j, InteractionHand.MAIN_HAND, un, new BlockHitResult(Vec3.atCenterOf(c), d.getOpposite(), c, true))).consumesAction() && un.isEmpty(); } finally { j.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY); } }
    private static void placer(FakePlayer j, Vec3 oeil, Direction d) { j.setPos(oeil.x, oeil.y - j.getEyeHeight(), oeil.z); j.setYRot(d.getAxis() == Direction.Axis.Y ? 0 : d.toYRot()); j.setYHeadRot(j.getYRot()); j.setXRot(d == Direction.UP ? -90 : d == Direction.DOWN ? 90 : 0); }
    /** Jusqu'où elle tend une pièce, en blocs. */ static final double PORTEE = 1;
    /** Une pièce : elle avance tout droit depuis la face jusqu'à toucher. Son avant regarde la poseuse, son haut est celui de la poseuse. */
    private static int monter(ServerLevel l, CadreBE b, Posee p, List<ItemStack> s) {
        Direction d = p.pose.dir(); Vec3 n = Vec3.atLowerCornerOf(d.getNormal()), a = p.pose.boite().getCenter(); AABB k = p.pose.boite(); double bord = d.getAxisDirection() == Direction.AxisDirection.POSITIVE ? k.max(d.getAxis()) : k.min(d.getAxis());
        a = a.with(d.getAxis(), bord).add(n.scale(2e-3)).add(Vec3.atLowerCornerOf(b.getBlockPos())); Vec3 z = a.add(n.scale(PORTEE)); if (!l.isLoaded(BlockPos.containing(z))) return 40;
        FakePlayer j = Automate.main(l); ItemStack un = s.get(0).split(1); placer(j, a, d); j.setItemInHand(InteractionHand.MAIN_HAND, un); int e;
        try { e = viser(l, j, un, p.pose, a, z); } finally { j.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY); }
        Automate.montrer(b, p, e); if (e != Automate.MINE) { un.setCount(0); s.get(0).grow(1); return 20; } Automate.garder(l, b, p, s); b.rafraichir(); return 10;
    }
    private static int viser(ServerLevel l, FakePlayer j, ItemStack un, Pose moi, Vec3 a, Vec3 z) {
        BlockHitResult h = l.clip(new ClipContext(a, z, ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, j)); if (h.getType() != HitResult.Type.BLOCK) return Automate.VIDE; BlockPos q = h.getBlockPos(); if (Foreuse.ferme(l, q, j)) return Automate.INTERDIT;
        var bion = ((BionItem) un.getItem()).bion(un); if (bion.id().equals("cubion") && l.getBlockState(q).getBlock() instanceof TuyauBlock) return CubionTuyau.poser(l, q, j, un).consumesAction() && un.isEmpty() ? Automate.MINE : Automate.PLEINE;
        Direction haut = Rot.tourner(moi.rot(), Direction.UP); boolean contre = l.getBlockEntity(q) instanceof CadreBE, place = false; Vec3 regard = Vec3.atLowerCornerOf(moi.dir().getNormal());
        // une plaque se choisit par quarts de tour : celui où son haut est le nôtre ; un connecteur peut n'en permettre qu'un autre
        List<Grille.Cible> l4 = new ArrayList<>(); int face = Rot.composer(moi.rot(), Rot.de(Direction.SOUTH));
        for (int t = 0; t < 4; t++) { un.set(Registre.ROT.get(), bion.plaque() ? t : Rot.composer(face, Rot.de(Direction.NORTH) + t)); Grille.Cible c = Grille.viser(l, h, regard, j, un, false); if (!c.ok()) continue; if (contre && !tient(l, c)) { place = true; continue; } if (Foreuse.ferme(l, c.pos(), j)) return Automate.INTERDIT; l4.add(c); }
        for (Grille.Cible c : l4) if (Rot.tourner(c.pose().rot(), Direction.UP) == haut) return BionItem.poser(j, c.pos(), c.pose()) ? Automate.MINE : Automate.PLEINE;
        for (Grille.Cible c : l4) if (BionItem.poser(j, c.pos(), c.pose())) return Automate.MINE; return place ? Automate.DUR : Automate.PLEINE;
    }
    /** Elle tient à ce qu'elle touche : clipsée, vissée, contre une cage, ou dedans. */
    private static boolean tient(ServerLevel l, Grille.Cible c) { if (c.clip() || c.pose().montee() || c.pose().cubion()) return true; if (l.getBlockEntity(c.pos()) instanceof CadreBE b) for (Posee o : b.poses()) if (o.pose.cage() && o.pose.contient(c.pose())) return true; return false; }
    /** 0 : elle a de quoi ; sinon, dans combien de ticks regarder de nouveau. */
    private static int servir(ServerLevel l, CadreBE b, Posee p) {
        Vec3 m = Convoi.milieu(b.getBlockPos(), p.pose); Convoi c = Convoi.de(l); Voie.Bande t = c.pres(m, .15); boolean source = t != null;
        if (t != null) { ItemStack s = c.prendre(l, t, m, .15, Poseuse::prend); if (!s.isEmpty()) { Automate.garder(l, b, p, new ArrayList<>(List.of(s))); return 0; } return 4; }
        for (Direction d : Foreuse.cotes(p.pose.dir())) { BlockPos q = b.getBlockPos().relative(d); if (!l.isLoaded(q) || l.getBlockEntity(q) instanceof CadreBE) continue; IItemHandler h = l.getCapability(Capabilities.ItemHandler.BLOCK, q, d.getOpposite()); if (h == null) continue; source = true; for (int i = 0; i < h.getSlots(); i++) if (prend(h.extractItem(i, 16, true))) { Automate.garder(l, b, p, new ArrayList<>(List.of(h.extractItem(i, 16, false)))); return 0; } }
        return source ? 10 : 40;
    }
    private Poseuse() {}
}
