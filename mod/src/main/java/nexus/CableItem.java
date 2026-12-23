package nexus;

import net.minecraft.core.*;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.*;
import net.minecraft.sounds.*;
import net.minecraft.world.*;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.*;
import net.minecraft.world.level.Level;

/** Le câble : une machine, puis l'autre. Entre deux déjà reliées, il se reprend. Il repart du poteau qu'on vient d'atteindre. */
public class CableItem extends Item {
    public CableItem(Properties p) { super(p); }
    static void tirer(ServerLevel l, ServerPlayer j, ItemStack s, BlockPos p) {
        GlobalPos d = s.get(Registre.DEBUT.get()); GlobalPos ici = GlobalPos.of(l.dimension(), p.immutable());
        Courant c = Courant.de(l); if (l.getBlockState(p).getBlock() instanceof ElecBlock e) c.poser(p, e.genre); else if (c.noeud(p) == null) return;
        if (d == null || d.dimension() != l.dimension() || c.noeud(d.pos()) == null) { s.set(Registre.DEBUT.get(), ici); son(l, p, 1.2f); return; }
        s.remove(Registre.DEBUT.get()); if (d.equals(ici)) return;
        if (c.couper(d.pos(), p)) { if (!j.hasInfiniteMaterials()) Registre.donner(j, new ItemStack(Registre.CABLE.get())); son(l, p, .8f); return; }
        String non = c.relier(d.pos(), p); if (non != null) { s.set(Registre.DEBUT.get(), d); j.displayClientMessage(Component.literal(non), true); return; }
        s.consume(1, j); son(l, p, 1); if (!s.isEmpty() && c.noeud(p).genre == Courant.Genre.POTEAU) s.set(Registre.DEBUT.get(), ici);
    }
    private static void son(Level l, BlockPos p, float h) { l.playSound(null, p, SoundEvents.COPPER_PLACE, SoundSource.BLOCKS, .7f, h); }
    /** On lâche le bout accroupi, ou en rangeant le câble. Un clic à côté ne le lâche pas. */
    @Override public InteractionResultHolder<ItemStack> use(Level l, Player j, InteractionHand h) { ItemStack s = j.getItemInHand(h); if (!j.isShiftKeyDown() || s.remove(Registre.DEBUT.get()) == null) return InteractionResultHolder.pass(s); if (!l.isClientSide) son(l, j.blockPosition(), .6f); return InteractionResultHolder.sidedSuccess(s, l.isClientSide); }
    @Override public void inventoryTick(ItemStack s, Level l, Entity e, int i, boolean tenu) { if (!l.isClientSide && !tenu && s.has(Registre.DEBUT.get()) && !(e instanceof Player j && j.getOffhandItem() == s)) s.remove(Registre.DEBUT.get()); }
}
