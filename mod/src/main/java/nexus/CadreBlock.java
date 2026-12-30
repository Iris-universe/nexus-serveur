package nexus;

import com.mojang.serialization.MapCodec;
import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.core.*;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.*;
import net.minecraft.world.*;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.*;
import net.minecraft.world.level.block.state.properties.*;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.minecraft.world.phys.*;
import net.minecraft.world.phys.shapes.*;

/** Le bloc qui porte la grille 64x64x64 : des cubions, des faces, des bions, à leur vraie taille. */
/** Voir aussi AnneauBlock : le cadre d'un portail. */
public class CadreBlock extends BaseEntityBlock {
    public static final MapCodec<CadreBlock> CODEC = simpleCodec(CadreBlock::new);
    public static final BooleanProperty ACTIF = BooleanProperty.create("actif");
    public static final IntegerProperty LUMIERE = IntegerProperty.create("lumiere", 0, 15);
    public CadreBlock(Properties p) { super(p); registerDefaultState(stateDefinition.any().setValue(ACTIF, false).setValue(LUMIERE, 0)); }
    @Override protected MapCodec<CadreBlock> codec() { return CODEC; }
    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) { b.add(ACTIF, LUMIERE); }
    /** Un bouclier thermique dans ce bloc : le souffle s'arrête sur lui. */
    @Override public float getExplosionResistance(BlockState s, BlockGetter l, BlockPos p, Explosion e) { if (l.getBlockEntity(p) instanceof CadreBE b) for (Posee x : b.poses()) if (Univers.role(x.pose.id()) instanceof Machines.Role r && r.nature().abri()) return 1200; return super.getExplosionResistance(s, l, p, e); }
    @Override public BlockEntity newBlockEntity(BlockPos p, BlockState s) { return new CadreBE(p, s); }
    @Override protected RenderShape getRenderShape(BlockState s) { return RenderShape.MODEL; }
    /** Un bion en main : les cages sont pleines, on vise leur côté. Sinon on vise à travers les barres. */
    @Override protected VoxelShape getShape(BlockState s, BlockGetter l, BlockPos p, CollisionContext c) { return l.getBlockEntity(p) instanceof CadreBE b ? b.forme(c instanceof EntityCollisionContext e && e.getEntity() instanceof Player j && enMain(j)) : Shapes.block(); }
    @Override protected VoxelShape getCollisionShape(BlockState s, BlockGetter l, BlockPos p, CollisionContext c) { return l.getBlockEntity(p) instanceof CadreBE b ? b.forme(true) : Shapes.empty(); }
    public static boolean enMain(Player j) { return j.getMainHandItem().getItem() instanceof BionItem b && b.bion(j.getMainHandItem()) != null && b.bion(j.getMainHandItem()).surGrille(); }
    @Override protected VoxelShape getOcclusionShape(BlockState s, BlockGetter l, BlockPos p) { return Shapes.empty(); }
    @Override protected boolean propagatesSkylightDown(BlockState s, BlockGetter l, BlockPos p) { return true; }
    @Override public int getLightEmission(BlockState s, BlockGetter l, BlockPos p) { return s.getValue(LUMIERE); }
    @Override protected boolean isSignalSource(BlockState s) { return true; }
    @Override protected int getSignal(BlockState s, BlockGetter l, BlockPos p, Direction d) { return s.getValue(ACTIF) ? 15 : 0; }
    @Override protected boolean hasAnalogOutputSignal(BlockState s) { return true; }
    /** Un comparateur lit la mesure du capteur, de 0 à 15. */
    @Override protected int getAnalogOutputSignal(BlockState s, Level l, BlockPos p) { return l.getBlockEntity(p) instanceof CadreBE b ? Valeurs.comparer(b) : 0; }
    @Override protected void tick(BlockState s, ServerLevel l, BlockPos p, RandomSource r) { if (l.getBlockEntity(p) instanceof CadreBE b) b.rendezVous(); }
    /** De la redstone (pas un autre cubion : eux se parlent par leurs contacts) allume le cubion. */
    @Override protected void neighborChanged(BlockState s, Level l, BlockPos p, Block de, BlockPos ou, boolean m) {
        if (l instanceof ServerLevel sl && l.getBlockEntity(p) instanceof CadreBE k) { Machines.redstone(k); Machines.ombre(sl, k); Chaleur.revoir(sl, k); Automate.reveiller(k); Convoi.reveiller(sl, List.of(p)); }
        if (!l.isClientSide && !(de instanceof CadreBlock) && !(l.getBlockState(ou).getBlock() instanceof CadreBlock)
            && l.getSignal(ou, Direction.getNearest(Vec3.atLowerCornerOf(ou.subtract(p)))) > 0 && l.getBlockEntity(p) instanceof CadreBE b && !b.actif()) { Automate.sourde = true; try { b.impulsion(x -> true, 40); } finally { Automate.sourde = false; } }
    }
    @Override protected void entityInside(BlockState s, Level l, BlockPos p, net.minecraft.world.entity.Entity e) { if (l instanceof ServerLevel sl && e instanceof net.minecraft.world.entity.item.ItemEntity i) Convoi.ramasser(sl, i); }
    @Override public void stepOn(Level l, BlockPos p, BlockState s, net.minecraft.world.entity.Entity e) { if (l instanceof ServerLevel sl && e instanceof net.minecraft.world.entity.item.ItemEntity i) Convoi.ramasser(sl, i); super.stepOn(l, p, s, e); }
    /** Un bion en main se pose, il n'appuie pas sur ce qu'il touche. */
    @Override protected ItemInteractionResult useItemOn(ItemStack m, BlockState s, Level l, BlockPos p, Player j, InteractionHand h, BlockHitResult r) {
        if (m.getItem() instanceof CableItem && l.getBlockEntity(p) instanceof CadreBE b && b.borne(0) != null) { if (l instanceof ServerLevel s2) CableItem.tirer(s2, (ServerPlayer) j, m, new Borne(p.immutable(), b.borneVers(r.getLocation().subtract(Vec3.atLowerCornerOf(p))))); return ItemInteractionResult.sidedSuccess(l.isClientSide); }
        // du bois, du charbon : dans le foyer qu'on vise. Accroupi, tout ce qui tient
        int f = m.getItem() instanceof BionItem ? 0 : m.getBurnTime(null); if (f > 0 && l.getBlockEntity(p) instanceof CadreBE b && b.vise(r.getLocation().subtract(Vec3.atLowerCornerOf(p)), false) instanceof Posee v && v.pose.bion().foyer()) {
            if (l.isClientSide) return ItemInteractionResult.SUCCESS; int k = !j.mayBuild() ? 0 : Machines.nourrir(b, v, f, j.isShiftKeyDown() ? m.getCount() : 1); if (k < 1) return ItemInteractionResult.CONSUME;
            ItemStack reste = m.getCraftingRemainingItem(); if (!j.hasInfiniteMaterials()) { m.shrink(k); if (!reste.isEmpty()) Registre.donner(j, reste.copyWithCount(k)); } l.playSound(null, p, SoundEvents.FIRECHARGE_USE, SoundSource.BLOCKS, .35f, 1.4f); return ItemInteractionResult.CONSUME;
        }
        // un disque tendu à un lecteur : son morceau s'ajoute à la file, le disque reste en main
        if (h == InteractionHand.MAIN_HAND && Son.disque(m) != null && l.getBlockEntity(p) instanceof CadreBE b && b.vise(r.getLocation().subtract(Vec3.atLowerCornerOf(p)), false) instanceof Posee v && Son.lecteur(v.pose)) {
            if (!l.isClientSide && j.mayBuild() && l.mayInteract(j, p)) l.playSound(null, p, Son.copier(b, v, m) ? SoundEvents.ITEM_FRAME_ADD_ITEM : SoundEvents.CHAIN_HIT, SoundSource.BLOCKS, .5f, 1.3f); return ItemInteractionResult.sidedSuccess(l.isClientSide);
        }
        // un objet tendu à un plateau tournant : il le montre
        if (h == InteractionHand.MAIN_HAND && !m.isEmpty() && !(m.getItem() instanceof EnsembleItem || m.getItem() instanceof CleItem) && !j.isShiftKeyDown() && l.getBlockEntity(p) instanceof CadreBE b && b.vise(r.getLocation().subtract(Vec3.atLowerCornerOf(p)), false) instanceof Posee v && Rayon.de(v.pose) == Rayon.Geste.PLATEAU) {
            if (!l.isClientSide && j.mayBuild() && l.mayInteract(j, p)) { Rayon.montrer(b, v, m); l.playSound(null, p, SoundEvents.ITEM_FRAME_ADD_ITEM, SoundSource.BLOCKS, .5f, 1.3f); } return ItemInteractionResult.sidedSuccess(l.isClientSide);
        }
        // un livre, une carte, un plan tendu à une mémoire : il y est copié
        if (h == InteractionHand.MAIN_HAND && (m.is(net.minecraft.world.item.Items.WRITTEN_BOOK) || m.is(net.minecraft.world.item.Items.FILLED_MAP) || m.is(Registre.PLAN.get()) || m.is(Registre.PLAN_ENSEMBLE.get())) && l.getBlockEntity(p) instanceof CadreBE b && b.vise(r.getLocation().subtract(Vec3.atLowerCornerOf(p)), false) instanceof Posee v && v.pose.bion().accueil() == 6) {
            if (l instanceof ServerLevel && j.mayBuild() && l.mayInteract(j, p)) Liaison.copier((ServerPlayer) j, b, v, m); return ItemInteractionResult.sidedSuccess(l.isClientSide);
        }
        // on tend un objet à une face : il se pose sur un tapis, une trieuse ou une pince le retient, une poseuse le prend (une pièce : par devant). Accroupi, il s'utilise comme ailleurs
        if (!(m.getItem() instanceof EnsembleItem || m.getItem() instanceof CleItem) && h == InteractionHand.MAIN_HAND && l.getBlockEntity(p) instanceof CadreBE b && b.vise(r.getLocation().subtract(Vec3.atLowerCornerOf(p)), false) instanceof Posee v && v.pose.bion().accueil() > 0 && v.pose.bion().accueil() < 7 && v.pose.bion().accueil() != 4 && v.pose.bion().accueil() != 6 && (v.pose.bion().accueil() == 2 || v.pose.bion().accueil() == 5 || !(m.getItem() instanceof BionItem) || v.pose.bion().accueil() == 3 && r.getDirection() == v.pose.dir() && Poseuse.prend(m))) {
            if (!(l instanceof ServerLevel sl) || !j.mayBuild() || !l.mayInteract(j, p)) return ItemInteractionResult.sidedSuccess(l.isClientSide); boolean fait;
            if (v.pose.bion().accueil() == 2 || v.pose.bion().accueil() == 5) fait = (!Comptoir.est(v) || j.getUUID().equals(Comptoir.compte(v)) && Comptoir.prix(Convoi.cle(m), 1) > 0) && Convoi.montrer(sl, b, v, m); else { fait = v.pose.bion().accueil() == 1 ? Convoi.de(sl).poser(sl, Convoi.de(sl).bande(p, v.pose), r.getLocation(), m.copy(), false) : Poseuse.garnir(sl, b, v, m.copy()); if (fait && !j.hasInfiniteMaterials()) m.setCount(0); }
            l.playSound(null, p, fait ? SoundEvents.ITEM_FRAME_ADD_ITEM : SoundEvents.CHAIN_HIT, SoundSource.BLOCKS, .5f, 1.3f); return ItemInteractionResult.CONSUME;
        }
        return m.getItem() instanceof BionItem || m.getItem() instanceof EnsembleItem || m.getItem() instanceof CleItem ? ItemInteractionResult.SKIP_DEFAULT_BLOCK_INTERACTION : super.useItemOn(m, s, l, p, j, h, r);
    }
    /** Main vide : un bouton s'actionne, le reste se prend dans les mains. Accroupi : tout se prend. */
    @Override protected InteractionResult useWithoutItem(BlockState s, Level l, BlockPos p, Player j, BlockHitResult h) {
        if (!(l.getBlockEntity(p) instanceof CadreBE b)) return InteractionResult.PASS;
        Posee v = b.vise(h.getLocation().subtract(Vec3.atLowerCornerOf(p)), false);
        if (v == null) return InteractionResult.PASS;
        if (!j.isShiftKeyDown() && v.pose.bion().leds() > 0) { if (l.isClientSide) nexus.client.NexusClient.dessiner(p, v); return InteractionResult.sidedSuccess(l.isClientSide); }
        if (!j.isShiftKeyDown() && Son.lecteur(v.pose)) { if (l.isClientSide) nexus.client.NexusClient.ecouter(p, v); return InteractionResult.sidedSuccess(l.isClientSide); }
        if (!j.isShiftKeyDown() && Affiche.de(v.pose) != null) { if (l.isClientSide) nexus.client.NexusClient.afficher(p, v); return InteractionResult.sidedSuccess(l.isClientSide); }
        boolean bouton = !j.isShiftKeyDown() && v.pose.bion().bouton(); boolean prend = !bouton && j.getMainHandItem().isEmpty();
        if (l.isClientSide) { if (bouton) nexus.client.Ondes.rouvrir(); if (prend) nexus.client.NexusClient.prendre(); return InteractionResult.SUCCESS; }
        // main vide sur un tapis : l'objet visé d'abord, la pièce ensuite
        if (Automate.tapis(v.pose) && j.getMainHandItem().isEmpty() && !j.isShiftKeyDown() && j.mayBuild()) { Convoi c = Convoi.de((ServerLevel) l); ItemStack o = c.prendre((ServerLevel) l, c.bande(p, v.pose), h.getLocation()); if (!o.isEmpty()) { j.setItemInHand(InteractionHand.MAIN_HAND, o); l.playSound(null, p, SoundEvents.ITEM_PICKUP, SoundSource.BLOCKS, .3f, 1.4f); return InteractionResult.CONSUME; } }
        if (bouton && v.pose.id().equals("bion_nfc") && !Serrure.libre(v)) { j.displayClientMessage(Component.literal("Il lui faut sa carte").withColor(0xE65C5C), true); return InteractionResult.CONSUME; }
        if (bouton && Rayon.cliquable(v.pose)) { Rayon.clic((ServerPlayer) j, b, v, h.getLocation().subtract(Vec3.atLowerCornerOf(p)), h.getDirection()); return InteractionResult.CONSUME; }
        if (bouton && Commandes.genre(v.pose.id()) != null) { Commandes.clic((ServerPlayer) j, b, v, h.getLocation().subtract(Vec3.atLowerCornerOf(p))); return InteractionResult.CONSUME; }
        if (bouton && Valeurs.capteur(v.pose.id()) != null && !Programme.cliquable(v.pose.id())) { Capteurs.ouvrir((ServerPlayer) j, p, v, true); return InteractionResult.CONSUME; }
        if (bouton && Ordi.clic((ServerPlayer) j, b, v, h.getDirection())) return InteractionResult.CONSUME;
        var role = bouton ? Univers.role(v.pose.id()) : null; if (role != null && role.nature().appui() != null) { Robot.ouvrir((ServerPlayer) j, b, Robot.VUE); return InteractionResult.CONSUME; } if (role != null && !role.nature().jeu().isEmpty()) { BabyFoot.clic((ServerPlayer) j, b, v); return InteractionResult.CONSUME; } if (role != null && role.comptoir()) { Comptoir.clic((ServerPlayer) j, b, v); return InteractionResult.CONSUME; } if (role != null && role.commandee()) { if (j.mayBuild() && l.mayInteract(j, p)) { Automate.regler(b, v, Automate.arretee(v)); String non = Automate.arretee(v) ? null : Nature.manque(b, v); if (non != null) j.displayClientMessage(Component.literal(non), true); } return InteractionResult.CONSUME; } if (role != null && role.bout() != null) { if (Chaine.ouvrir((ServerPlayer) j, b, v)) return InteractionResult.CONSUME; role = null; bouton = false; prend = j.getMainHandItem().isEmpty(); } if (role != null && (role.imprime() || role.fer() != null)) { if (role.imprime() && Imprimante.ouvrir((ServerPlayer) j, b, v) || Brasage.ouvrir((ServerPlayer) j, b, v)) return InteractionResult.CONSUME; role = null; bouton = false; prend = j.getMainHandItem().isEmpty(); }
        if (role != null && role.bouton()) {
            ServerPlayer sj = (ServerPlayer) j; if (role.etabli() != null) Etabli.ouvrir(sj, b, v); else if (role.relais()) { Machines.de((ServerLevel) l).revoir(p); Toile.montrerAntenne(sj, p, role.passerelle()); } else if (role.donnee()) Toile.montrerInfo(sj, p, v, true); else if (role.sceau()) Sceau.toucher(sj, p, b, v); else if (role.interrupteur()) { if (j.mayBuild()) Machines.basculer(b, v, !v.reglage.getBoolean("ouvert")); } else if (role.portail() && Courant.de((ServerLevel) l).noeud(Borne.de(p, v.pose)) != null) Portail.montrer(sj, p, "");
            else { var n = Machines.noeud((ServerLevel) l, p, v); if (n != null) Reseau.ouvrirCourant(sj, n); else j.displayClientMessage(Component.literal(role.portail() ? "Un seul pupitre par bloc" : "Pas de courant : monte-le avec un bion secteur, une batterie…"), true); } return InteractionResult.CONSUME;
        }
        if (bouton && Cerveau.cliquable(v.pose.id())) { Cerveau.ouvrir((ServerPlayer) j, b, v); return InteractionResult.CONSUME; }
        if (bouton && Broches.genre(v.pose.id()).equals("bouton")) { if (!Broches.presser(b, v)) b.impulsion(v, 20); l.playSound(null, p, SoundEvents.STONE_BUTTON_CLICK_ON, SoundSource.BLOCKS, .3f, 1.9f); return InteractionResult.CONSUME; }
        if (bouton && Liaison.cliquable(v.pose.id()) && !Programme.cliquable(v.pose.id())) { Liaison.ouvrir((ServerPlayer) j, b, v); return InteractionResult.CONSUME; }
        if (bouton && v.pose.id().equals("nid")) { Nid.dire((ServerPlayer) j, p); return InteractionResult.CONSUME; }
        if (bouton && Programme.cliquable(v.pose.id())) { Programme.evenement(b, v, Programme.Sorte.BOUTON, 0); Programme.evenement(b, v, Programme.Sorte.BADGE, 0); l.playSound(null, p, SoundEvents.STONE_BUTTON_CLICK_ON, SoundSource.BLOCKS, 0.4f, 1.6f); return InteractionResult.CONSUME; }
        if (!bouton && !j.isShiftKeyDown() && !Etabli.prototype(v.pose.id()) && Commandes.frapper((ServerPlayer) j, b, v, h.getLocation().subtract(Vec3.atLowerCornerOf(p)), h.getDirection())) return InteractionResult.CONSUME;
        if (bouton) { if (v.pose.bion().venue()) { Univers.faire("utiliser", v.pose.id(), (ServerLevel) l, h.getLocation(), j, b, v); return InteractionResult.CONSUME; } if ((v.pose.id().equals("bion_interface") || v.pose.id().equals("dock") || v.pose.id().equals("bion_lumiere"))) b.basculer(v); else b.impulsion(v, 40); l.playSound(null, p, SoundEvents.STONE_BUTTON_CLICK_ON, SoundSource.BLOCKS, 0.4f, 1.6f); }
        else if (prend && Etabli.prototype(v.pose.id())) { b.retirer(v); bruit(l, p); }
        else if (prend && v.pose.cage() && Imprimante.occupe(Montage.portees(b.poses(), v))) Imprimante.ouvrir((ServerPlayer) j, b, v);   // elle travaille : on ne l'emporte pas
        else if (prend && !j.isShiftKeyDown() && plateau(v) && Imprimante.dessus((ServerPlayer) j, b, v)) return InteractionResult.CONSUME;
        else if (prend) { if (!j.mayBuild() || !l.mayInteract(j, p) || Serrure.tient((ServerPlayer) j, b, v)) return InteractionResult.FAIL; int r = v.pose.rot(); ItemStack o = b.retirer(v); o.set(Registre.ROT.get(), v.pose.bion().plaque() ? 0 : r); j.setItemInHand(InteractionHand.MAIN_HAND, o); bruit(l, p); }
        else j.displayClientMessage(Component.literal(v.pose.bion().nom()).withColor(v.pose.bion().couleur()).append(Component.literal(" · " + v.pose.bion().etatEnClair()).withStyle(ChatFormatting.GRAY)), true);
        return InteractionResult.CONSUME;
    }
    private static boolean plateau(Posee v) { var r = Univers.role(v.pose.id()); return r != null && r.plateau(); }
    private static void bruit(Level l, BlockPos p) { l.playSound(null, p, SoundEvents.COPPER_BREAK, SoundSource.BLOCKS, 0.6f, 1.5f); }
    /** La touche « quart de tour » sur une pièce posée. */
    static void tourner(ServerPlayer j, BlockPos p, Pose quoi, Direction vise, boolean plus) {
        Level l = j.level(); if (!j.mayBuild() || j.isSpectator() || Deplacement.verrou(l, p) || !j.canInteractWithBlock(p, 1) || !l.isLoaded(p) || !l.mayInteract(j, p) || !(l.getBlockEntity(p) instanceof CadreBE b)) return; Posee v = b.trouver(quoi); if (v == null) return;
        boolean ok = b.tourner(v, vise, plus); l.playSound(null, p, ok ? SoundEvents.COPPER_TRAPDOOR_CLOSE : SoundEvents.CHAIN_HIT, SoundSource.BLOCKS, .6f, ok ? 1.7f : .7f);
    }
    /** Clic gauche : la pièce visée, seule. Même une frame garnie : le reste tient en place. Un vêtement part avec ses bions : rien d'autre ne les tenait. */
    static void decrocher(ServerPlayer j, BlockPos p, Pose quoi) {
        Level l = j.level();
        if (!j.mayBuild() || Deplacement.verrou(l, p) || !j.canInteractWithBlock(p, 1) || !l.isLoaded(p) || !l.mayInteract(j, p) || !(l.getBlockEntity(p) instanceof CadreBE b)) return;
        Posee vu = b.trouver(quoi); ItemStack o; if (Serrure.tient(j, b, vu)) return;
        // accroupi sur une frame : elle s'ouvre en deux (vide seulement)
        if (vu != null && j.isShiftKeyDown() && Montage.moitie(quoi.id()) != null) { o = b.separer(vu); if (o.isEmpty()) { l.playSound(null, p, SoundEvents.CHAIN_HIT, SoundSource.BLOCKS, 0.5f, 0.7f); return; } }
        else { Imprimante.avant(b, vu); o = vu != null && vu.pose.bion() != null && vu.pose.bion().accueil() >= Tenue.ACCUEIL ? b.retirer(vu) : b.retirerSeule(vu); }
        if (o.isEmpty()) return;
        bruit(l, p);
        if (!j.hasInfiniteMaterials()) Registre.donner(j, o);
    }
    @Override protected void onRemove(BlockState s, Level l, BlockPos p, BlockState n, boolean m) { super.onRemove(s, l, p, n, m); if (!s.is(n.getBlock()) && l instanceof ServerLevel sl) { Machines.parti(sl, p); Valeurs.change(sl, p); Liaison.parti(sl, p); } }
    @Override protected List<ItemStack> getDrops(BlockState s, LootParams.Builder c) {
        return c.getOptionalParameter(LootContextParams.BLOCK_ENTITY) instanceof CadreBE b ? b.tout() : List.of();
    }
    @Override public ItemStack getCloneItemStack(BlockState s, HitResult t, LevelReader l, BlockPos p, Player j) {
        if (!(l.getBlockEntity(p) instanceof CadreBE b)) return ItemStack.EMPTY;
        Posee v = b.vise(t.getLocation().subtract(Vec3.atLowerCornerOf(p)), enMain(j));
        return CadreBE.objet(v != null ? v.pose.id() : "cubion");
    }
}
