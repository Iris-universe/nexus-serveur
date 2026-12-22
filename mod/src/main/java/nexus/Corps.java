package nexus;

import com.google.gson.JsonObject;
import java.util.*;
import net.minecraft.nbt.*;
import net.minecraft.network.chat.Component;
import net.minecraft.network.syncher.*;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.ai.attributes.*;
import net.minecraft.world.entity.ai.goal.*;
import net.minecraft.world.entity.ai.goal.target.*;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;

/**
 * Le corps générique : n'importe quel mob, d'ici ou d'ailleurs, avec SON apparence et le comportement que CET univers lui donne.
 * Ses données d'origine restent intactes : rentré chez lui, il redevient lui-même.
 */
public class Corps extends PathfinderMob {
    private static final EntityDataAccessor<String> ID = SynchedEntityData.defineId(Corps.class, EntityDataSerializers.STRING), NOM = SynchedEntityData.defineId(Corps.class, EntityDataSerializers.STRING);
    private static final EntityDataAccessor<CompoundTag> ALLURE = SynchedEntityData.defineId(Corps.class, EntityDataSerializers.COMPOUND_TAG);
    private static final EntityDataAccessor<Integer> LARGEUR = SynchedEntityData.defineId(Corps.class, EntityDataSerializers.INT), HAUTEUR = SynchedEntityData.defineId(Corps.class, EntityDataSerializers.INT);
    /** Rien de tout ça ne se voit, et certaines pèsent lourd : on ne l'envoie pas aux joueurs. */
    private static final List<String> CACHE = List.of("Brain", "Inventory", "Items", "Offers", "attributes", "Passengers", "active_effects", "Gossips", "neoforge:attachments", "NeoForgeData", "Pos", "Motion", "UUID", "Leash", "leash", "Owner");
    private CompoundTag origine;
    /** Dessin : le mob d'origine, jamais ajouté au monde. */
    public Entity modele; public String modeleDe = "";

    public Corps(EntityType<? extends Corps> t, Level l) { super(t, l); }
    static AttributeSupplier.Builder attributs() { return Mob.createMobAttributes().add(Attributes.ATTACK_DAMAGE, 2).add(Attributes.MOVEMENT_SPEED, .25).add(Attributes.FOLLOW_RANGE, 24); }
    @Override protected void defineSynchedData(SynchedEntityData.Builder b) { super.defineSynchedData(b); b.define(ID, ""); b.define(NOM, ""); b.define(ALLURE, new CompoundTag()); b.define(LARGEUR, 600); b.define(HAUTEUR, 900); }
    public String id() { return entityData.get(ID); }
    public CompoundTag allure() { return entityData.get(ALLURE); }
    /** Ses données d'origine, ou null si c'est un mob d'univers (il est ce qu'il est). */
    public CompoundTag origine() { return origine; }
    void devenir(String id, String nom, CompoundTag brut) {
        entityData.set(ID, id); entityData.set(NOM, nom); origine = brut == null || brut.isEmpty() || brut.getString("id").equals("nexus:corps") ? null : brut.copy(); int l = 600, h = 900;
        var d = Univers.connue(id); if (d != null) { l = Math.max(d.bion().taille().get(0), d.bion().taille().get(2)); h = d.bion().taille().get(1); }
        if (origine != null) { CompoundTag a = origine.copy(); CACHE.forEach(a::remove); entityData.set(ALLURE, a); var t = EntityType.by(origine).orElse(null); if (t != null) { Entity e = t.create(level()); if (e != null) try { e.load(a); l = (int) (e.getBbWidth() * 1024); h = (int) (e.getBbHeight() * 1024); } catch (RuntimeException x) { l = (int) (t.getWidth() * 1024); h = (int) (t.getHeight() * 1024); } } }
        entityData.set(LARGEUR, Math.clamp(l, 64, 4096)); entityData.set(HAUTEUR, Math.clamp(h, 64, 4096)); refreshDimensions(); vivre(true);
    }
    /** Ce que l'univers d'ici a décidé pour lui. Rien de prévu : il se promène en paix. */
    private void vivre(boolean neuf) {
        if (level().isClientSide) return;
        goalSelector.removeAllGoals(g -> true); targetSelector.removeAllGoals(g -> true); JsonObject o = Objects.requireNonNullElseGet(Univers.comportement(id(), level()), JsonObject::new); String c = Univers.texte(o, "comportement", "paisible");
        double v = Univers.nombre(o, "vitesse", 1, 3); getAttribute(Attributes.ATTACK_DAMAGE).setBaseValue(Math.abs(Univers.nombre(o, "degats", 2, 100))); getAttribute(Attributes.MAX_HEALTH).setBaseValue(Math.max(1, Univers.nombre(o, "vie", 20, 1000))); if (neuf) setHealth(getMaxHealth());
        setNoGravity(o.has("flotte") && o.get("flotte").getAsBoolean()); goalSelector.addGoal(0, new FloatGoal(this));
        switch (c) {
            case "attaque" -> { goalSelector.addGoal(2, new MeleeAttackGoal(this, v, false)); targetSelector.addGoal(1, new HurtByTargetGoal(this)); targetSelector.addGoal(2, new NearestAttackableTargetGoal<>(this, Player.class, true)); }
            case "defend" -> { goalSelector.addGoal(2, new MeleeAttackGoal(this, v, false)); targetSelector.addGoal(1, new HurtByTargetGoal(this)); }
            case "fuit" -> goalSelector.addGoal(1, new AvoidEntityGoal<>(this, Player.class, 10, v, v * 1.2));
            case "suit" -> goalSelector.addGoal(2, new Suivre(this, v));
            default -> goalSelector.addGoal(1, new PanicGoal(this, 1.3));
        }
        goalSelector.addGoal(6, new WaterAvoidingRandomStrollGoal(this, v * .8)); goalSelector.addGoal(7, new LookAtPlayerGoal(this, Player.class, 8)); goalSelector.addGoal(8, new RandomLookAroundGoal(this));
    }
    void revivre() { vivre(false); }
    static final class Suivre extends Goal {
        private final Corps m; private final double v; private Player j;
        Suivre(Corps m, double v) { this.m = m; this.v = v; setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK)); }
        @Override public boolean canUse() { j = m.level().getNearestPlayer(m, 16); return j != null && !j.isSpectator() && m.distanceToSqr(j) > 9; }
        @Override public boolean canContinueToUse() { return j != null && j.isAlive() && m.distanceToSqr(j) > 6 && m.distanceToSqr(j) < 400; }
        @Override public void tick() { m.getLookControl().setLookAt(j); if (m.tickCount % 10 == 0) m.getNavigation().moveTo(j, v); }
        @Override public void stop() { m.getNavigation().stop(); }
    }
    @Override public void tick() {
        super.tick(); if (!level().isClientSide || !(modele instanceof LivingEntity e)) return;
        e.walkAnimation.update(walkAnimation.speed(), 1); e.tickCount = tickCount;
    }
    @Override protected EntityDimensions getDefaultDimensions(net.minecraft.world.entity.Pose p) { return EntityDimensions.scalable(entityData.get(LARGEUR) / 1024f, entityData.get(HAUTEUR) / 1024f); }
    @Override public void onSyncedDataUpdated(EntityDataAccessor<?> a) { super.onSyncedDataUpdated(a); if (a.equals(LARGEUR) || a.equals(HAUTEUR)) refreshDimensions(); }
    @Override public Component getTypeName() { String n = entityData.get(NOM); return n.isEmpty() ? super.getTypeName() : Component.literal(n); }
    @Override public boolean removeWhenFarAway(double d) { return false; }
    @Override public boolean requiresCustomPersistence() { return true; }
    @Override public void addAdditionalSaveData(CompoundTag t) { super.addAdditionalSaveData(t); t.putString("piece", id()); t.putString("nom", entityData.get(NOM)); if (origine != null) t.put("origine", origine); }
    @Override public void readAdditionalSaveData(CompoundTag t) { float v = t.getFloat("Health"); devenir(t.getString("piece"), t.getString("nom"), t.getCompound("origine")); super.readAdditionalSaveData(t); vivre(false); if (t.contains("Health")) setHealth(v); }
}
