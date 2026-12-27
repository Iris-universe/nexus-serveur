package nexus.mixin.ip;

import nexus.client.aisance.Aisance;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import qouteall.imm_ptl.core.render.renderer.PortalRenderer;

/** Par une porte on voit toujours l'autre monde ; sur un petit PC, moins loin, et une porte dans une porte n'est pas suivie à l'infini. */
@Mixin(value = PortalRenderer.class, remap = false)
abstract class PorteeMixin {
    @Inject(method = "getPortalRenderDistance", at = @At("RETURN"), cancellable = true)
    private static void nexus$portee(CallbackInfoReturnable<Integer> c) { c.setReturnValue(Aisance.porte(c.getReturnValueI())); }
}
