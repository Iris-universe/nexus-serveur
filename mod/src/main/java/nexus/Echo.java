package nexus;

import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.*;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;

/** La lueur que laisse un portail fermé, là où quelqu'un est resté : la toucher le ramène. Jamais sauvée : c'est Retours qui sait, et qui la repose. */
public class Echo extends Entity {
    UUID retour;
    public Echo(EntityType<? extends Echo> t, Level l) { super(t, l); noPhysics = true; setNoGravity(true); }
    @Override protected void defineSynchedData(SynchedEntityData.Builder b) {}
    @Override public void tick() {
        super.tick(); if (!level().isClientSide) { if (tickCount % 20 == 0 && !Retours.tenu(this)) discard(); return; }
        if (tickCount % 5 == 0) level().addParticle(net.minecraft.core.particles.ParticleTypes.END_ROD, getX() + random.nextGaussian() * .4, getY() + .1, getZ() + random.nextGaussian() * .4, 0, .03 + random.nextDouble() * .03, 0);
    }
    @Override public InteractionResult interact(Player j, InteractionHand h) { if (j instanceof ServerPlayer s && h == InteractionHand.MAIN_HAND) Retours.toucher(s, this); return InteractionResult.sidedSuccess(level().isClientSide); }
    /** On le voit de loin : son rai monte haut. */
    @Override public net.minecraft.world.phys.AABB getBoundingBoxForCulling() { return getBoundingBox().expandTowards(0, 64, 0); }
    @Override public boolean shouldRenderAtSqrDistance(double d) { return d < 256 * 256; }
    @Override public boolean isPickable() { return !isRemoved(); }
    @Override public boolean hurt(DamageSource s, float f) { return false; }
    @Override public Component getName() { return Component.literal("Écho : touche-le pour rentrer"); }
    @Override protected void readAdditionalSaveData(CompoundTag t) {}
    @Override protected void addAdditionalSaveData(CompoundTag t) {}
}
