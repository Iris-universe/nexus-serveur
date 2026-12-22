package nexus;

import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.core.*;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.*;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.*;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.gameevent.GameEvent;
import net.minecraft.world.phys.BlockHitResult;

/** Un bion en main : il se pose sur la grille, dans une cage, sur un tuyau ou en bloc selon ce qu'il est. */
public class BionItem extends Item {
    public final String id;
    public BionItem(String id, Properties p) { super(p); this.id = id; }
    public Catalogue.Bion bion() { return Catalogue.BIONS.get(id); }

    /** Le côté que le bion regarde : vers le joueur, ou celui choisi à la molette. */
    public static Direction regard(ItemStack s, Player j) {
        Integer c = s.get(Registre.COTE.get());
        return c != null ? Direction.from3DDataValue(Math.floorMod(c, 6)) : j.getDirection().getOpposite();
    }
    @Override public InteractionResult useOn(UseOnContext c) {
        Player j = c.getPlayer(); Level l = c.getLevel();
        if (j == null || !j.mayBuild()) return InteractionResult.FAIL;
        ItemStack m = c.getItemInHand();
        BlockHitResult h = new BlockHitResult(c.getClickLocation(), c.getClickedFace(), c.getClickedPos(), c.isInside());
        BlockPos fait = null;
        if (id.equals("cubion_tuyau")) {
            BlockPos p = c.getClickedPos();
            if (!l.getBlockState(p).is(Registre.TUYAU.get())) return InteractionResult.FAIL;
            if (!l.isClientSide) { CubionTuyau e = new CubionTuyau(Registre.CUBION_TUYAU.get(), l); e.poserSur(p); l.addFreshEntity(e); }
            fait = p;
        } else if (id.equals("cubion")) {
            // des bions déjà posés seuls : la cage vient autour d'eux
            if (l.getBlockEntity(c.getClickedPos()) instanceof CadreBE b && !b.coque()) { if (!l.isClientSide) b.mettreCoque(); fait = c.getClickedPos(); }
            else {
                BlockPos p = l.getBlockState(c.getClickedPos()).canBeReplaced() ? c.getClickedPos() : c.getClickedPos().relative(c.getClickedFace());
                if (l.getBlockEntity(p) instanceof CadreBE b && !b.coque()) { if (!l.isClientSide) b.mettreCoque(); fait = p; }
                else if (peutPoser(l, j, p, c.getClickedFace(), m) && l.setBlock(p, Registre.CADRE.get().defaultBlockState(), 11)) { if (l.getBlockEntity(p) instanceof CadreBE b) b.mettreCoque(); fait = p; }
            }
        } else if (bion().surGrille()) {
            Grille.Cible t = Grille.viser(l, h, id, regard(m, j));
            if (!t.ok()) return InteractionResult.FAIL;
            if (!(l.getBlockEntity(t.pos()) instanceof CadreBE)) {
                if (!peutPoser(l, j, t.pos(), c.getClickedFace(), m) || !l.setBlock(t.pos(), Registre.CADRE.get().defaultBlockState(), 11)) return InteractionResult.FAIL;
            } else if (!l.mayInteract(j, t.pos())) return InteractionResult.FAIL;
            if (l.getBlockEntity(t.pos()) instanceof CadreBE b && (l.isClientSide || b.ajouter(t.pose()))) fait = t.pos();
        }
        if (fait == null) return InteractionResult.FAIL;
        l.playSound(j, fait, SoundEvents.COPPER_PLACE, SoundSource.BLOCKS, 0.8f, 1.3f);
        l.gameEvent(j, GameEvent.BLOCK_PLACE, fait);
        m.consume(1, j);
        return InteractionResult.sidedSuccess(l.isClientSide);
    }
    private static boolean peutPoser(Level l, Player j, BlockPos p, Direction f, ItemStack m) {
        return l.isInWorldBounds(p) && l.getBlockState(p).canBeReplaced() && l.mayInteract(j, p) && j.mayUseItemAt(p, f, m);
    }
    @Override public Component getName(ItemStack s) { return Component.literal(bion().nom()); }
    @Override public void appendHoverText(ItemStack s, TooltipContext c, List<Component> l, TooltipFlag f) { infos(bion(), l); }
    static void infos(Catalogue.Bion b, List<Component> l) {
        l.add(Component.literal("● " + b.etatEnClair()).withColor(b.couleur()).append(Component.literal(" · " + b.mm() + " mm").withStyle(ChatFormatting.DARK_GRAY)));
        l.add(Component.literal(b.effet()).withStyle(ChatFormatting.GRAY));
    }
}
