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
    static void tirer(ServerLevel l, ServerPlayer j, ItemStack s, Borne p) {
        GlobalPos d = s.get(Registre.DEBUT.get()); GlobalPos ici = GlobalPos.of(l.dimension(), p.pos()); Borne de = d == null ? null : new Borne(d.pos(), s.getOrDefault(Registre.DEBUT_N.get(), 0));
        Courant c = Courant.de(l); if (l.getBlockState(p.pos()).getBlock() instanceof ElecBlock e) c.poser(p, e.genre); else if (c.noeud(p) == null) return;
        if (d == null || d.dimension() != l.dimension() || c.noeud(de) == null) { debut(s, ici, p.n()); son(l, p.pos(), 1.2f); return; }
        lacher(s); if (de.equals(p)) return;
        if (c.couper(de, p)) { if (!j.hasInfiniteMaterials()) Registre.donner(j, new ItemStack(Registre.CABLE.get())); son(l, p.pos(), .8f); return; }
        String non = c.relier(de, p); if (non != null) { debut(s, d, de.n()); j.displayClientMessage(Component.literal(non), true); return; }
        Progres.fait(j, "cabler"); s.consume(1, j); son(l, p.pos(), 1); if (!s.isEmpty() && c.noeud(p).genre == Courant.Genre.POTEAU) debut(s, ici, 0);
    }
    private static void debut(ItemStack s, GlobalPos p, int n) { s.set(Registre.DEBUT.get(), p); if (n > 0) s.set(Registre.DEBUT_N.get(), n); else s.remove(Registre.DEBUT_N.get()); }
    private static GlobalPos lacher(ItemStack s) { s.remove(Registre.DEBUT_N.get()); return s.remove(Registre.DEBUT.get()); }
    private static void son(Level l, BlockPos p, float h) { l.playSound(null, p, SoundEvents.COPPER_PLACE, SoundSource.BLOCKS, .7f, h); }
    /** On lâche le bout accroupi, ou en rangeant le câble. Un clic à côté ne le lâche pas. */
    @Override public InteractionResultHolder<ItemStack> use(Level l, Player j, InteractionHand h) { ItemStack s = j.getItemInHand(h); if (!j.isShiftKeyDown() || lacher(s) == null) return InteractionResultHolder.pass(s); if (!l.isClientSide) son(l, j.blockPosition(), .6f); return InteractionResultHolder.sidedSuccess(s, l.isClientSide); }
    @Override public void inventoryTick(ItemStack s, Level l, Entity e, int i, boolean tenu) { if (!l.isClientSide && !tenu && s.has(Registre.DEBUT.get()) && !(e instanceof Player j && j.getOffhandItem() == s)) lacher(s); }
}
