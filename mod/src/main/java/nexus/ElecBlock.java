package nexus;

import net.minecraft.core.*;
import net.minecraft.server.level.*;
import net.minecraft.sounds.*;
import net.minecraft.world.*;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.*;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.*;
import net.minecraft.world.level.block.state.properties.*;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.*;

/** Une machine électrique : poteau, générateur, panneau, batterie, interrupteur, lampe, prise ou pupitre de portail. Ce qu'elle fait est dans Courant. */
public class ElecBlock extends Block implements EntityBlock {
    public static final DirectionProperty FACING = BlockStateProperties.HORIZONTAL_FACING; public static final BooleanProperty ALLUME = BlockStateProperties.LIT;
    public final Courant.Genre genre; private final VoxelShape forme;
    public ElecBlock(Courant.Genre g, Properties p) {
        super(p); genre = g; registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH).setValue(ALLUME, false));
        forme = switch (g) { case POTEAU -> Shapes.or(box(5, 0, 5, 11, 2, 11), box(6, 0, 6, 10, 16, 10)); case PANNEAU -> box(0, 0, 0, 16, 8, 16); case BATTERIE -> box(2, 0, 2, 14, 16, 14);
            case INTERRUPTEUR -> box(4, 0, 4, 12, 15, 12); case LAMPE -> box(4, 0, 4, 12, 11.5, 12); case PRISE -> box(3, 0, 3, 13, 13, 13); case PORTAIL -> box(2, 0, 3, 14, 16, 14); default -> Shapes.block(); };
    }
    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) { b.add(FACING, ALLUME); }
    @Override public BlockEntity newBlockEntity(BlockPos p, BlockState s) { return new ElecBE(p, s); }
    @Override protected VoxelShape getShape(BlockState s, BlockGetter l, BlockPos p, CollisionContext c) { return forme; }
    /** Le poteau dépasse dans le bloc du dessus : il lui faut la place. */
    @Override public BlockState getStateForPlacement(BlockPlaceContext c) {
        if (genre == Courant.Genre.POTEAU && !c.getLevel().getBlockState(c.getClickedPos().above()).canBeReplaced()) return null;
        return defaultBlockState().setValue(FACING, c.getHorizontalDirection().getOpposite()).setValue(ALLUME, genre == Courant.Genre.INTERRUPTEUR);
    }
    @Override protected BlockState rotate(BlockState s, Rotation r) { return s.setValue(FACING, r.rotate(s.getValue(FACING))); }

    @Override protected ItemInteractionResult useItemOn(ItemStack m, BlockState s, Level l, BlockPos p, Player j, InteractionHand h, BlockHitResult r) {
        if (m.getItem() instanceof CableItem) { if (l instanceof ServerLevel sl) CableItem.tirer(sl, (ServerPlayer) j, m, Borne.de(p)); return ItemInteractionResult.sidedSuccess(l.isClientSide); }
        int f = genre == Courant.Genre.GENERATEUR ? m.getBurnTime(null) : 0; if (f <= 0) return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        if (l instanceof ServerLevel sl) {
            Courant c = Courant.de(sl); var n = c.poser(p, genre); c.aJour(sl); double un = f * Courant.PAR_TICK, place = genre.reserve - Courant.maintenant(n, sl.getGameTime());
            // accroupi : tout ce qui tient ; sinon un seul
            int k = Math.min(j.isShiftKeyDown() ? m.getCount() : 1, (int) (place / un)); if (k < 1) { if (place < genre.reserve / 2.) return ItemInteractionResult.CONSUME; k = 1; }
            c.remplir(sl, p, k * un); ItemStack reste = m.getCraftingRemainingItem(); if (!j.hasInfiniteMaterials()) { m.shrink(k); if (!reste.isEmpty()) Registre.donner(j, reste.copyWithCount(k)); }
            l.playSound(null, p, SoundEvents.FIRECHARGE_USE, SoundSource.BLOCKS, .35f, 1.4f);
        }
        return ItemInteractionResult.sidedSuccess(l.isClientSide);
    }
    @Override protected InteractionResult useWithoutItem(BlockState s, Level l, BlockPos p, Player j, BlockHitResult h) {
        if (!(l instanceof ServerLevel sl)) return InteractionResult.SUCCESS;
        if (genre == Courant.Genre.INTERRUPTEUR && !j.isShiftKeyDown()) basculer(sl, p, s.getValue(ALLUME)); else if (genre == Courant.Genre.PORTAIL && !j.isShiftKeyDown()) Portail.montrer((ServerPlayer) j, p, ""); else Reseau.ouvrirCourant((ServerPlayer) j, Courant.de(sl).noeud(p));
        return InteractionResult.CONSUME;
    }
    static void basculer(ServerLevel l, BlockPos p, boolean coupe) { Courant.de(l).basculer(p, coupe); l.playSound(null, p, SoundEvents.LEVER_CLICK, SoundSource.BLOCKS, .5f, coupe ? .5f : .7f); }

    /** Un interrupteur suit aussi la redstone : quand le signal change, il le suit ; sinon la main décide. */
    @Override protected void neighborChanged(BlockState s, Level l, BlockPos p, Block b, BlockPos q, boolean m) {
        if (genre != Courant.Genre.INTERRUPTEUR && genre != Courant.Genre.PORTAIL || !(l instanceof ServerLevel sl) || !(l.getBlockEntity(p) instanceof ElecBE)) return;
        boolean signal = l.hasNeighborSignal(p); var c = Courant.de(sl); if (c.signal(p, signal)) { if (genre == Courant.Genre.PORTAIL) Portail.signal(sl, p, signal); else basculer(sl, p, !signal); }
    }
    @Override protected boolean isSignalSource(BlockState s) { return genre == Courant.Genre.PRISE; }
    @Override protected int getSignal(BlockState s, BlockGetter l, BlockPos p, Direction d) { return genre == Courant.Genre.PRISE && s.getValue(ALLUME) ? 15 : 0; }

    @Override protected void onPlace(BlockState s, Level l, BlockPos p, BlockState a, boolean m) { super.onPlace(s, l, p, a, m); if (genre == Courant.Genre.POTEAU && !s.is(a.getBlock()) && l instanceof ServerLevel sl) PoteauHaut.poser(sl, p); }
    @Override protected void onRemove(BlockState s, Level l, BlockPos p, BlockState n, boolean m) {
        if (!s.is(n.getBlock()) && l instanceof ServerLevel sl) { if (genre == Courant.Genre.PORTAIL) Portail.fermer(sl, p); int k = Courant.de(sl).enlever(p); if (k > 0) popResource(l, p, new ItemStack(Registre.CABLE.get(), k)); }
        super.onRemove(s, l, p, n, m);
    }
}
