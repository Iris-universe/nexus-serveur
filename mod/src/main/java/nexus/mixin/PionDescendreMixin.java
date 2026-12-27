package nexus.mixin;

import com.llamalad7.mixinextras.injector.*;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.*;
import com.llamalad7.mixinextras.sugar.Local;
import java.util.*;
import nexus.pions.*;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;
import net.minecraft.world.entity.player.Player;

/** S'accroupir en plein vol fait descendre la monture, pas tomber le cavalier. */
@Mixin(Player.class)
abstract class PionDescendreMixin { @Inject(method = "wantsToStopRiding", at = @At("HEAD"), cancellable = true) private void nexus$tenir(CallbackInfoReturnable<Boolean> r) { var j = (Player) (Object) this; if (j.getVehicle() instanceof Declares.Bete b && b.retient() || j.level().isClientSide && Creatures.conduite != null && j.getVehicle() instanceof net.minecraft.world.entity.LivingEntity v && Creatures.conduite.retient(v)) r.setReturnValue(false); } }
