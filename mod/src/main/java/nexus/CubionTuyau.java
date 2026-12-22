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
    /** 1 m/s : vingt fois plus vite que le vrai, sinon on s'ennuie. */
    static final double PAS = 0.05, COURBE = 96 / 1024.0;
    private static final EntityDataAccessor<Boolean> MARCHE = SynchedEntityData.defineId(CubionTuyau.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<Direction> DEVANT = SynchedEntityData.defineId(CubionTuyau.class, EntityDataSerializers.DIRECTION);
    /** Dessin seulement : l'orientation glisse dans les virages. */
    public final org.joml.Quaternionf vue = new org.joml.Quaternionf();
    /** Le tuyau où il est, par où il y est entré, par où il sort (le même côté : cul-de-sac, il repart), et le chemin fait dedans. */
    private BlockPos ici = BlockPos.ZERO;
    private Direction entree = Direction.SOUTH, sortie = Direction.NORTH;
    private double fait = 0.5;
    private int lx; private double cx, cy, cz;

    public CubionTuyau(EntityType<? extends CubionTuyau> t, Level l) { super(t, l); noPhysics = true; setNoGravity(true); blocksBuilding = true; }
    void poserSur(BlockPos p) {
        ici = p.immutable(); fait = 0.5;
        for (Direction d : Direction.values()) if (relie(d)) { sortie = d; break; }
        entree = relie(sortie.getOpposite()) ? sortie.getOpposite() : sortie; entityData.set(DEVANT, sortie); placer();
    }
    @Override protected void defineSynchedData(SynchedEntityData.Builder b) { b.define(MARCHE, true); b.define(DEVANT, Direction.NORTH); }
    public Direction devant() { return entityData.get(DEVANT); }
    private boolean relie(Direction d) { return TuyauBlock.lien(level().getBlockState(ici), d) == TuyauBlock.Lien.RELIE; }
    private boolean coude() { return entree.getAxis() != sortie.getAxis(); }
    private double longueur() { return coude() ? 1 - 2 * COURBE + COURBE * Math.PI / 2 : 1; }
    /** Où il est après `x` de chemin dans ce tuyau : tout droit, ou le long du cintrage. */
    private Vec3 chemin(double x) {
        Vec3 c = Vec3.atCenterOf(ici), e = Vec3.atLowerCornerOf(entree.getNormal()), s = Vec3.atLowerCornerOf(sortie.getNormal()); double droit = 0.5 - COURBE;
        if (!coude()) return x < 0.5 ? c.add(e.scale(0.5 - x)) : c.add(s.scale(x - 0.5));
        if (x < droit) return c.add(e.scale(0.5 - x));
        double t = (x - droit) / COURBE;
        if (t < Math.PI / 2) return c.add(e.add(s).scale(COURBE)).subtract(s.scale(COURBE * Math.cos(t))).subtract(e.scale(COURBE * Math.sin(t)));
        return c.add(s.scale(0.5 - (longueur() - x)));
    }
    private void placer() { Vec3 v = chemin(fait); setPos(v.x, v.y - getBbHeight() / 2, v.z); }
    @Override public void tick() {
        super.tick();
        if (level().isClientSide) {
            if (lx > 0) { setPos(getX() + (cx - getX()) / lx, getY() + (cy - getY()) / lx, getZ() + (cz - getZ()) / lx); lx--; }
            return;
        }
        if (!level().isLoaded(ici) || !entityData.get(MARCHE)) return;
        if (!(level().getBlockState(ici).getBlock() instanceof TuyauBlock)) { casser(); return; }
        // tout seul sur un bout de tuyau sans voisin : il attend
        if (entree == sortie && !relie(sortie) && fait == 0.5) { for (Direction d : Direction.values()) if (relie(d)) { sortie = entree = d; return; } return; }
        // la sortie prévue a été coupée ou enlevée pendant qu'il arrivait
        if (fait <= 0.5 - COURBE && entree != sortie && !relie(sortie)) choisir();
        fait += PAS;
        if (fait >= longueur()) {
            fait -= longueur();
            if (relie(sortie)) { ici = ici.relative(sortie); entree = sortie.getOpposite(); } else entree = sortie;
            choisir();
        }
        // le moteur reste du même côté : en marche arrière, il ne fait pas demi-tour
        if (coude() && fait >= 0.5 - COURBE && devant().getAxis() != sortie.getAxis()) entityData.set(DEVANT, devant() == entree ? sortie.getOpposite() : sortie);
        placer();
    }
    private void choisir() {
        List<Direction> l = new ArrayList<>(); Direction droit = entree.getOpposite();
        for (Direction d : Direction.values()) if (d != entree && relie(d)) l.add(d);
        sortie = l.isEmpty() ? entree : l.contains(droit) && random.nextInt(3) != 0 ? droit : l.get(random.nextInt(l.size()));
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
    @Override protected void addAdditionalSaveData(CompoundTag t) { t.putLong("ici", ici.asLong()); t.putInt("e", entree.get3DDataValue()); t.putInt("s", sortie.get3DDataValue()); t.putInt("d", devant().get3DDataValue()); t.putDouble("fait", fait); t.putBoolean("marche", entityData.get(MARCHE)); }
    @Override protected void readAdditionalSaveData(CompoundTag t) {
        ici = BlockPos.of(t.getLong("ici")); entityData.set(MARCHE, t.getBoolean("marche"));
        if (t.contains("e")) { entree = Direction.from3DDataValue(t.getInt("e")); sortie = Direction.from3DDataValue(t.getInt("s")); fait = t.getDouble("fait"); entityData.set(DEVANT, Direction.from3DDataValue(t.getInt("d"))); }
        else { sortie = Direction.from3DDataValue(t.getInt("vers")); entree = sortie.getOpposite(); entityData.set(DEVANT, sortie); }
    }
}
