package nexus;

import java.util.UUID;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.*;
import net.minecraft.world.entity.*;
import net.minecraft.world.level.Level;

/** Le vaisseau de livraison : il descend, pose le colis, repart. Sa hauteur ne dépend que du temps, donc rien à envoyer à chaque tick. */
public class Vaisseau extends Entity {
    public static final int DESCENTE = 120, POSE = 30, MONTEE = 100;
    public static final double HAUT = 70;
    private static final EntityDataAccessor<Float> SOL = SynchedEntityData.defineId(Vaisseau.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Integer> AGE = SynchedEntityData.defineId(Vaisseau.class, EntityDataSerializers.INT);
    private UUID commande; /** Il vient pour autre chose qu'un colis : ce qu'il fait au sol. */ private Runnable geste;
    private int age;
    private boolean depose;

    public Vaisseau(EntityType<? extends Vaisseau> t, Level l) { super(t, l); noPhysics = true; setNoGravity(true); }
    void partir(UUID c, double x, double sol, double z) { commande = c; entityData.set(SOL, (float) sol); setPos(x, sol + HAUT, z); }
    void partir(Runnable g, double x, double sol, double z) { geste = g; entityData.set(SOL, (float) sol); setPos(x, sol + HAUT, z); }
    @Override protected void defineSynchedData(SynchedEntityData.Builder b) { b.define(SOL, 0f); b.define(AGE, 0); }
    @Override public void onSyncedDataUpdated(EntityDataAccessor<?> a) { super.onSyncedDataUpdated(a); if (AGE.equals(a) && level().isClientSide) age = entityData.get(AGE); }
    public static double hauteur(double t) {
        if (t < DESCENTE) { double r = 1 - t / DESCENTE; return HAUT * r * r * r; }
        if (t < DESCENTE + POSE) return 0;
        double r = Math.min(1, (t - DESCENTE - POSE) / MONTEE); return HAUT * r * r * r;
    }
    public double hauteurVue(float p) { return entityData.get(SOL) + 1.6 + hauteur(age + p); }
    public float age(float p) { return age + p; }
    @Override public void tick() {
        super.tick();
        age++;
        setPos(getX(), entityData.get(SOL) + 1.6 + hauteur(age), getZ());
        if (level() instanceof ServerLevel l) {
            if (age % 40 == 0) entityData.set(AGE, age);
            if (age == 1) l.playSound(null, getX(), entityData.get(SOL), getZ(), SoundEvents.BEACON_ACTIVATE, SoundSource.BLOCKS, 3, 0.6f);
            if (age >= DESCENTE && !depose) { if (geste == null) depose = Magasin.deposer(l, commande); else { depose = true; geste.run(); } l.playSound(null, blockPosition(), SoundEvents.PISTON_CONTRACT, SoundSource.BLOCKS, 1, 0.7f); if (!depose) discard(); }
            if (age > DESCENTE + POSE + MONTEE) discard();
        } else if (hauteur(age) < 25) for (int i = 0; i < 3; i++)
            level().addParticle(ParticleTypes.END_ROD, getX() + (random.nextDouble() - .5) * 2, getY() - .3, getZ() + (random.nextDouble() - .5) * 2, 0, -0.25, 0);
    }
    @Override public void remove(RemovalReason r) { if (!level().isClientSide && commande != null) Magasin.atterri(commande); super.remove(r); }
    @Override public boolean shouldRenderAtSqrDistance(double d) { return d < 160 * 160; }
    @Override public boolean isPickable() { return false; }
    @Override protected void readAdditionalSaveData(CompoundTag t) {}
    @Override protected void addAdditionalSaveData(CompoundTag t) {}
}
