package nexus.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.sugar.Local;
import net.minecraft.core.component.DataComponentMap;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.commands.CloneCommands;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** /clone copie, /clone … move déplace. */
@Mixin(CloneCommands.class)
abstract class CopieCloneMixin {
    @ModifyExpressionValue(method = "clone", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/block/entity/BlockEntity;saveCustomOnly(Lnet/minecraft/core/HolderLookup$Provider;)Lnet/minecraft/nbt/CompoundTag;")) private static CompoundTag nexus$dedans(CompoundTag t, @Local(argsOnly = true) CloneCommands.Mode m) { return m == CloneCommands.Mode.MOVE ? t : nexus.Numeros.nettoyer(t); }
    @ModifyExpressionValue(method = "clone", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/block/entity/BlockEntity;components()Lnet/minecraft/core/component/DataComponentMap;")) private static DataComponentMap nexus$dessus(DataComponentMap t, @Local(argsOnly = true) CloneCommands.Mode m) { return m == CloneCommands.Mode.MOVE ? t : nexus.Numeros.nettoyer(t); }
}
