package nexus.mixin.ip;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import qouteall.imm_ptl.core.network.ImmPtlNetworkConfig;

/** Immersive Portals ajoute la dimension à chaque déplacement si « le serveur l'a » : une seule réponse pour tout le jeu. La passerelle Bedrock ne l'a pas. */
@Mixin(value = ImmPtlNetworkConfig.class, remap = false)
abstract class EscaleMixin {
    @Inject(method = "doesServerHaveImmPtl", at = @At("HEAD"), cancellable = true) private static void nexus$passerelle(CallbackInfoReturnable<Boolean> c) { if (nexus.pions.Table.passerelle()) c.setReturnValue(false); }
}
