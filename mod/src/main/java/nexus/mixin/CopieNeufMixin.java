package nexus.mixin;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.commands.SummonCommand;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;

/** /summon. */
@Mixin(SummonCommand.class)
abstract class CopieNeufMixin { @ModifyVariable(method = "createEntity", at = @At("HEAD"), argsOnly = true) private static CompoundTag nexus$net(CompoundTag t) { return nexus.Numeros.contientCopie(t) ? nexus.Numeros.nettoyer(t.copy()) : t; } }
