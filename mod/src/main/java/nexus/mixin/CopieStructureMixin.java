package nexus.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;

/** Une structure se pose autant de fois qu'on veut. */
@Mixin(StructureTemplate.class)
abstract class CopieStructureMixin {
    @ModifyArg(method = "placeInWorld", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/block/entity/BlockEntity;loadWithComponents(Lnet/minecraft/nbt/CompoundTag;Lnet/minecraft/core/HolderLookup$Provider;)V"), index = 0) private CompoundTag nexus$bloc(CompoundTag t) { return nexus.Numeros.nettoyer(t); }
    @ModifyExpressionValue(method = "addEntitiesToWorld", at = @At(value = "INVOKE", target = "Lnet/minecraft/nbt/CompoundTag;copy()Lnet/minecraft/nbt/CompoundTag;")) private CompoundTag nexus$bete(CompoundTag t) { return nexus.Numeros.nettoyer(t); }
}
