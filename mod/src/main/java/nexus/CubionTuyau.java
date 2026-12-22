package nexus;

import java.util.*;
import net.minecraft.core.*;
import net.minecraft.nbt.*;
import net.minecraft.network.syncher.*;
import net.minecraft.world.*;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.*;

/** Le cubion qui roule sur les tuyaux : tout droit, un choix au hasard aux croisements, demi-tour au bout. */
public class CubionTuyau extends Entity {
    static final double PAS = 0.05;
    private static final EntityDataAccessor<Boolean> MARCHE = SynchedEntityData.defineId(CubionTuyau.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<Direction> VERS = SynchedEntityData.defineId(CubionTuyau.class, EntityDataSerializers.DIRECTION);
    /** Dessin seulement : l'orientation glisse au lieu de sauter dans les virages. */
    public final org.joml.Quaternionf vue = new org.joml.Quaternionf();
    private BlockPos ici = BlockPos.ZERO;
    private Direction vers = Direction.NORTH;
    private double avance;
    private int lx; private double cx, cy, cz;

    public CubionTuyau(EntityType<? extends CubionTuyau> t, Level l) { super(t, l); noPhysics = true; setNoGravity(true); blocksBuilding = true; }
    void poserSur(BlockPos p) { ici = p.immutable(); avance = 0; placer(); }
    @Override protected void defineSynchedData(SynchedEntityData.Builder b) { b.define(MARCHE, true); b.define(VERS, Direction.NORTH); }
    public Direction vers() { return entityData.get(VERS); }
    private boolean tuyau(BlockPos p) { return level().getBlockState(p).is(Registre.TUYAU.get()); }
    private void placer() {
        Vec3 c = Vec3.atCenterOf(ici).add(Vec3.atLowerCornerOf(vers.getNormal()).scale(avance));
        setPos(c.x, c.y - getBbHeight() / 2, c.z);
    }
    @Override public void tick() {
        super.tick();
        if (level().isClientSide) {
            if (lx > 0) { setPos(getX() + (cx - getX()) / lx, getY() + (cy - getY()) / lx, getZ() + (cz - getZ()) / lx); lx--; }
            return;
        }
        if (!level().isLoaded(ici) || !entityData.get(MARCHE)) return;
        if (!tuyau(ici)) { casser(); return; }
        if (avance <= 0) choisir();
        if (avance >= 0 && tuyau(ici.relative(vers))) { avance += PAS; if (avance >= 1) { ici = ici.relative(vers); avance = 0; } placer(); }
        else if (avance > 0) { avance = 0; placer(); }
    }
    private void choisir() { tirer(); entityData.set(VERS, vers); }
    private void tirer() {
        List<Direction> l = new ArrayList<>();
        for (Direction d : Direction.values()) if (d != vers.getOpposite() && tuyau(ici.relative(d))) l.add(d);
        if (l.contains(vers) && random.nextInt(3) != 0) return;
        if (!l.isEmpty()) vers = l.get(random.nextInt(l.size()));
        else if (tuyau(ici.relative(vers.getOpposite()))) vers = vers.getOpposite();
    }
    private void casser() { ejectPassengers(); spawnAtLocation(CadreBE.objet("cubion_tuyau")); discard(); }
    @Override public void lerpTo(double x, double y, double z, float a, float b, int n) { cx = x; cy = y; cz = z; lx = Math.max(n, 1); }
    @Override public InteractionResult interact(Player j, InteractionHand h) {
        if (j.isShiftKeyDown()) { if (!level().isClientSide) entityData.set(MARCHE, !entityData.get(MARCHE)); return InteractionResult.sidedSuccess(level().isClientSide); }
        return level().isClientSide ? InteractionResult.SUCCESS : j.startRiding(this) ? InteractionResult.CONSUME : InteractionResult.PASS;
    }
    @Override public boolean hurt(DamageSource s, float f) {
        if (level().isClientSide || isRemoved()) return true;
        if (!(s.getEntity() instanceof Player j) || !j.mayBuild()) return false;
        if (j.isCreative()) { ejectPassengers(); discard(); } else casser();
        return true;
    }
    @Override protected Vec3 getPassengerAttachmentPoint(Entity e, EntityDimensions d, float s) { return new Vec3(0, d.height(), 0); }
    @Override public float getPickRadius() { return 0.06f; }
    @Override public boolean isPickable() { return !isRemoved(); }
    @Override public ItemStack getPickResult() { return CadreBE.objet("cubion_tuyau"); }
    @Override protected void addAdditionalSaveData(CompoundTag t) { t.putLong("ici", ici.asLong()); t.putInt("vers", vers.get3DDataValue()); t.putDouble("avance", avance); t.putBoolean("marche", entityData.get(MARCHE)); }
    @Override protected void readAdditionalSaveData(CompoundTag t) { ici = BlockPos.of(t.getLong("ici")); vers = Direction.from3DDataValue(t.getInt("vers")); avance = t.getDouble("avance"); entityData.set(VERS, vers); entityData.set(MARCHE, t.getBoolean("marche")); }
}
