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
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;

/** Celle qu'on monte avance comme son Allure le dit, dans le jeu de qui la mène. */
@Mixin(LivingEntity.class)
abstract class PionConduiteMixin { @Inject(method = "travel", at = @At("HEAD"), cancellable = true) private void nexus$mener(Vec3 v, CallbackInfo i) { var e = (LivingEntity) (Object) this; if (e.level().isClientSide && e.isVehicle() && nexus.pions.client.Betes.conduire(e)) i.cancel(); } }
