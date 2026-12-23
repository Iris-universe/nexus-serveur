package nexus.mixin;

import net.minecraft.commands.arguments.blocks.BlockInput;
import net.minecraft.nbt.CompoundTag;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;

/** /setblock et /fill avec un contenu. */
@Mixin(BlockInput.class)
abstract class CopieBlocMixin { @ModifyArg(method = "place", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/block/entity/BlockEntity;loadWithComponents(Lnet/minecraft/nbt/CompoundTag;Lnet/minecraft/core/HolderLookup$Provider;)V"), index = 0) private CompoundTag nexus$net(CompoundTag t) { return nexus.Numeros.nettoyer(t); } }
