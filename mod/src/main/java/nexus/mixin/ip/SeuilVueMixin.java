package nexus.mixin.ip;

import nexus.client.Ailleurs;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;
import qouteall.imm_ptl.core.render.CrossPortalViewRendering;

/** Pendant une visite, l'image ne part jamais de l'autre côté d'un portail de Minecraft. */
@Mixin(value = CrossPortalViewRendering.class, remap = false)
abstract class SeuilVueMixin {
    @Inject(method = "renderCrossPortalView", at = @At("HEAD"), cancellable = true) private static void nexus$ici(CallbackInfoReturnable<Boolean> c) { if (Ailleurs.dedans()) c.setReturnValue(false); }
}
