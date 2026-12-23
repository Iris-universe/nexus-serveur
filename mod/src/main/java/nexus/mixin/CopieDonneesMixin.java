package nexus.mixin;

import com.mojang.brigadier.exceptions.CommandSyntaxException;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.commands.data.*;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;

/** /data merge, /data modify : ce qui était là garde son cachet, ce qu'on y écrit n'en a pas. */
@Mixin({BlockDataAccessor.class, EntityDataAccessor.class})
abstract class CopieDonneesMixin {
    @ModifyVariable(method = "setData", at = @At("HEAD"), argsOnly = true) private CompoundTag nexus$net(CompoundTag t) throws CommandSyntaxException { return nexus.Numeros.modifie(((DataAccessor) this).getData(), t); }
}
