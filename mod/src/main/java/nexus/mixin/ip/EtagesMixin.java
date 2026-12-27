package nexus.mixin.ip;

import nexus.client.aisance.Aisance;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import qouteall.imm_ptl.core.render.context_management.PortalRendering;

/** Une porte vue dans une porte : seulement autant de fois que ce PC peut. */
@Mixin(value = PortalRendering.class, remap = false)
abstract class EtagesMixin {
    @Inject(method = "getMaxPortalLayer", at = @At("RETURN"), cancellable = true)
    private static void nexus$etages(CallbackInfoReturnable<Integer> c) { c.setReturnValue(Aisance.etages(c.getReturnValueI())); }
}
