package nexus.mixin.ip;

import nexus.client.Ailleurs;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;
import qouteall.imm_ptl.core.render.TransformationManager;

/** La caméra qui se redresse après un portail retourné ne penche pas la scène d'une visite. */
@Mixin(value = TransformationManager.class, remap = false)
abstract class SeuilTourMixin {
    @Inject(method = "getAnimationProgress", at = @At("HEAD"), cancellable = true) private static void nexus$droit(CallbackInfoReturnable<Double> c) { if (Ailleurs.dedans()) c.setReturnValue(null); }
}
