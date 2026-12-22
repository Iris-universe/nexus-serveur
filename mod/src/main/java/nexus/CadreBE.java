package nexus;

import java.util.*;
import net.minecraft.core.*;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.*;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.gameevent.*;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.*;
import net.neoforged.neoforge.client.model.data.*;

/**
 * Tous les bions d'un bloc, dans UN seul bloc spécial. Il ne tourne jamais tout seul (aucun « ticker ») :
 * il se réveille sur un événement (bruit, badge, radio) et s'éteint par un seul rendez-vous programmé.
 */
public class CadreBE extends BlockEntity implements GameEventListener.Provider<CadreBE.Oreille> {
    public static final ModelProperty<List<Pose>> POSES = new ModelProperty<>();
    public static final ModelProperty<Boolean> COQUE = new ModelProperty<>();
    /** Cubions reliés : au plus ça d'un coup, pour qu'un mur géant ne coûte jamais cher. */
    static final int GROUPE_MAX = 64;
    private final List<Pose> poses = new ArrayList<>();
    private boolean coque, bascule;
    private long jusqua;
    private VoxelShape forme;
    private final Oreille oreille = new Oreille(this);

    public CadreBE(BlockPos p, BlockState s) { super(Registre.CADRE_BE.get(), p, s); }

    public List<Pose> poses() { return Collections.unmodifiableList(poses); }
    public boolean coque() { return coque; }
    public boolean vide() { return poses.isEmpty() && !coque; }
    public boolean a(String id) { for (Pose p : poses) if (p.id().equals(id)) return true; return false; }
    public boolean libre(Pose p) {
        if (!p.dansLaGrille()) return false;
        for (Pose o : poses) if (o.touche(p)) return false;
        return true;
    }
    public boolean ajouter(Pose p) {
        if (!libre(p)) return false;
        poses.add(p); change();
        if (level instanceof ServerLevel s && p.id().equals("bion_radio")) Radio.entrer(s, worldPosition);
        return true;
    }
    public boolean mettreCoque() { if (coque) return false; coque = true; change(); return true; }
    /** Le bion touché à cet endroit (coordonnées dans le bloc), ou null. */
    public Pose vise(Vec3 dedans) {
        Pose mieux = null; double dm = 0.02;
        for (Pose p : poses) { double d = p.boite().distanceToSqr(dedans); if (d < dm) { dm = d; mieux = p; } }
        return mieux;
    }
    public ItemStack retirer(Pose p) {
        if (p == null || !poses.remove(p)) return ItemStack.EMPTY;
        if (level instanceof ServerLevel s && !a("bion_radio")) Radio.sortir(s, worldPosition);
        change();
        return objet(p.id());
    }
    public static ItemStack objet(String id) { return new ItemStack(BuiltInRegistries.ITEM.get(Registre.id(id))); }
    public List<ItemStack> tout() {
        List<ItemStack> l = new ArrayList<>();
        if (coque) l.add(objet("cubion"));
        for (Pose p : poses) l.add(objet(p.id()));
        return l;
    }
    private void change() {
        forme = null; setChanged();
        if (level != null && !level.isClientSide) {
            if (vide()) { level.removeBlock(worldPosition, false); return; }
            rafraichir();
        }
    }

    // --- le signal --------------------------------------------------------------------------------------------
    public boolean actif() { return bascule || level != null && level.getGameTime() < jusqua; }
    /** Allume ce cubion et ceux qui le touchent pendant `ticks`. */
    public void impulsion(int ticks) { if (level instanceof ServerLevel s) { for (CadreBE c : groupe()) c.allumer(ticks); Radio.emettre(s, this, ticks); } }
    public void basculer() { boolean v = !bascule; for (CadreBE c : groupe()) { c.bascule = v; c.jusqua = 0; c.setChanged(); c.rafraichir(); } }
    void allumer(int ticks) {
        long fin = level.getGameTime() + ticks + (a("face_batterie") ? 600 : 0);
        if (fin <= jusqua) return;
        jusqua = fin; setChanged(); rafraichir();
        level.scheduleTick(worldPosition, getBlockState().getBlock(), (int) (fin - level.getGameTime()));
    }
    void rendezVous() {
        long reste = jusqua - level.getGameTime();
        if (reste > 0) level.scheduleTick(worldPosition, getBlockState().getBlock(), (int) reste); else rafraichir();
    }
    List<CadreBE> groupe() {
        List<CadreBE> l = new ArrayList<>(List.of(this)); Set<BlockPos> vus = new HashSet<>(Set.of(worldPosition));
        for (int i = 0; i < l.size() && l.size() < GROUPE_MAX; i++)
            for (Direction d : Direction.values()) {
                BlockPos p = l.get(i).worldPosition.relative(d);
                if (vus.add(p) && level.isLoaded(p) && level.getBlockEntity(p) instanceof CadreBE c && l.size() < GROUPE_MAX) l.add(c);
            }
        return l;
    }
    private void rafraichir() {
        boolean on = actif();
        BlockState s = getBlockState(), v = s.setValue(CadreBlock.ACTIF, on).setValue(CadreBlock.LUMIERE, on && a("face_rgb") ? 15 : 0);
        if (v != s) level.setBlock(worldPosition, v, Block.UPDATE_ALL);
        level.sendBlockUpdated(worldPosition, s, v, Block.UPDATE_CLIENTS);
    }

    // --- le micro et le gyroscope : réveillés par les vibrations du jeu, jamais par une boucle ----------------
    @Override public Oreille getListener() { return oreille; }
    public record Oreille(CadreBE be) implements GameEventListener {
        @Override public PositionSource getListenerSource() { return new BlockPositionSource(be.worldPosition); }
        @Override public int getListenerRadius() { return be.a("bion_micro") ? 8 : be.a("bion_gyro") ? 3 : 0; }
        @Override public boolean handleGameEvent(ServerLevel l, Holder<GameEvent> e, GameEvent.Context c, Vec3 ou) {
            if (e.is(GameEvent.BLOCK_CHANGE) || be.isRemoved()) return false;
            boolean secousse = e.is(GameEvent.HIT_GROUND) || e.is(GameEvent.EXPLODE);
            boolean entend = be.a("bion_micro") && (secousse || e.is(net.minecraft.tags.GameEventTags.VIBRATIONS));
            if (e.is(GameEvent.STEP) && c.sourceEntity() != null && c.sourceEntity().isSteppingCarefully()) entend = false;
            boolean bouge = be.a("bion_gyro") && secousse && ou.distanceToSqr(Vec3.atCenterOf(be.worldPosition)) <= 9;
            if (!entend && !bouge || be.jusqua - l.getGameTime() > 20) return false;
            be.impulsion(40);
            return true;
        }
    }

    // --- forme, sauvegarde, affichage -------------------------------------------------------------------------
    public VoxelShape forme() {
        if (forme == null) {
            VoxelShape v = coque ? CadreBlock.CAGE : Shapes.empty();
            for (Pose p : poses) v = Shapes.joinUnoptimized(v, Shapes.create(p.boite()), BooleanOp.OR);
            forme = v.isEmpty() ? Shapes.block() : v.optimize();
        }
        return forme;
    }
    @Override public void setLevel(Level l) { super.setLevel(l); }
    @Override public void onLoad() { super.onLoad(); if (level instanceof ServerLevel s && a("bion_radio")) Radio.entrer(s, worldPosition); }
    @Override public void setRemoved() { if (level instanceof ServerLevel s) Radio.sortir(s, worldPosition); super.setRemoved(); }
    @Override protected void saveAdditional(CompoundTag t, HolderLookup.Provider r) {
        super.saveAdditional(t, r);
        ListTag l = new ListTag(); for (Pose p : poses) l.add(p.ecrire());
        t.put("poses", l); t.putBoolean("coque", coque); t.putBoolean("bascule", bascule); t.putLong("jusqua", jusqua);
    }
    @Override protected void loadAdditional(CompoundTag t, HolderLookup.Provider r) {
        super.loadAdditional(t, r);
        poses.clear(); forme = null;
        for (Tag x : t.getList("poses", Tag.TAG_COMPOUND)) { Pose p = Pose.lire((CompoundTag) x); if (p != null && libre(p)) poses.add(p); }
        coque = t.getBoolean("coque"); bascule = t.getBoolean("bascule"); jusqua = t.getLong("jusqua");
        if (level != null && level.isClientSide) { requestModelDataUpdate(); level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), Block.UPDATE_ALL_IMMEDIATE); }
    }
    @Override public CompoundTag getUpdateTag(HolderLookup.Provider r) { return saveCustomOnly(r); }
    @Override public ClientboundBlockEntityDataPacket getUpdatePacket() { return ClientboundBlockEntityDataPacket.create(this); }
    @Override public ModelData getModelData() { return ModelData.builder().with(POSES, List.copyOf(poses)).with(COQUE, coque).build(); }
}
