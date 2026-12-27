package uni;

import java.util.*;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.projectile.*;
import net.minecraft.world.entity.vehicle.*;
import net.minecraft.world.item.*;
import net.minecraft.world.level.Level;

/** La plus proche parente connue du jeu d'une créature inconnue : ses champs communs (nom, feu, vie, bébé…) gardent leur sens. */
@SuppressWarnings({"unchecked", "rawtypes"})
public class Creatures {
    public interface Pion {}
    static Entity neuve(int q, EntityType t, Level l) {
        return switch (q) {
            case 0 -> new ItemEntity(t, l); case 1 -> new Boat(t, l); case 2 -> new Jet(t, l); case 3 -> new Fleche(t, l); case 4 -> new Projete(t, l); case 5 -> new Wagon(t, l); case 6 -> new Vehicule(t, l);
            case 7 -> new Compagnon(t, l); case 8 -> new Bete(t, l); case 9 -> new Petit(t, l); case 10 -> new Mobile(t, l); case 11 -> new Vivant(t, l); default -> new Chose(t, l); };
    }
    static class Jet extends ThrowableItemProjectile implements Pion { Jet(EntityType t, Level l) { super(t, l); } protected Item getDefaultItem() { return Items.SNOWBALL; } }
    static class Fleche extends AbstractArrow implements Pion { Fleche(EntityType t, Level l) { super(t, l); } protected ItemStack getDefaultPickupItem() { return new ItemStack(Items.ARROW); } }
    static class Projete extends Projectile implements Pion { Projete(EntityType t, Level l) { super(t, l); } protected void defineSynchedData(SynchedEntityData.Builder b) {} }
    static class Wagon extends AbstractMinecart implements Pion { Wagon(EntityType t, Level l) { super(t, l); } protected Item getDropItem() { return Items.MINECART; } public Type getMinecartType() { return Type.RIDEABLE; } }
    static class Vehicule extends VehicleEntity implements Pion { Vehicule(EntityType t, Level l) { super(t, l); } protected Item getDropItem() { return Items.AIR; } protected void readAdditionalSaveData(CompoundTag t) {} protected void addAdditionalSaveData(CompoundTag t) {} }
    static class Compagnon extends TamableAnimal implements Pion { Compagnon(EntityType t, Level l) { super(t, l); } public boolean isFood(ItemStack s) { return false; } public AgeableMob getBreedOffspring(ServerLevel l, AgeableMob m) { return null; } }
    static class Bete extends Animal implements Pion { Bete(EntityType t, Level l) { super(t, l); } public boolean isFood(ItemStack s) { return false; } public AgeableMob getBreedOffspring(ServerLevel l, AgeableMob m) { return null; } }
    static class Petit extends AgeableMob implements Pion { Petit(EntityType t, Level l) { super(t, l); } public AgeableMob getBreedOffspring(ServerLevel l, AgeableMob m) { return null; } }
    static class Mobile extends Mob implements Pion { Mobile(EntityType t, Level l) { super(t, l); } }
    static class Vivant extends LivingEntity implements Pion {
        final Map<EquipmentSlot, ItemStack> e = new EnumMap<>(EquipmentSlot.class); Vivant(EntityType t, Level l) { super(t, l); }
        public Iterable<ItemStack> getArmorSlots() { return List.of(); } public ItemStack getItemBySlot(EquipmentSlot s) { return e == null ? ItemStack.EMPTY : e.getOrDefault(s, ItemStack.EMPTY); } public void setItemSlot(EquipmentSlot s, ItemStack i) { e.put(s, i); } public HumanoidArm getMainArm() { return HumanoidArm.RIGHT; }
    }
    static class Chose extends Entity implements Pion { Chose(EntityType t, Level l) { super(t, l); } protected void defineSynchedData(SynchedEntityData.Builder b) {} protected void readAdditionalSaveData(CompoundTag t) {} protected void addAdditionalSaveData(CompoundTag t) {} }
}
