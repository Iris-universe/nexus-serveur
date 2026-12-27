package nexus.mixin.ip;

import nexus.client.Ailleurs;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;
import qouteall.imm_ptl.core.teleportation.ClientTeleportationManager;

/** Pendant une visite, le corps ne passe aucun portail de Minecraft, même si l'œil est pile dessus. */
@Mixin(value = ClientTeleportationManager.class, remap = false)
abstract class SeuilImmobileMixin {
    @Inject(method = "manageTeleportation", at = @At("HEAD"), cancellable = true) private static void nexus$reste(boolean t, CallbackInfo c) { if (Ailleurs.dedans()) c.cancel(); }
}
