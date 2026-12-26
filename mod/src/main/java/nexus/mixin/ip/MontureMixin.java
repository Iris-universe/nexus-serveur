package nexus.mixin.ip;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import qouteall.imm_ptl.core.McHelper;

/** En changeant de monde, Immersive Portals pose la monture sans tenir compte de la hauteur du siège : une grande arrivait trois blocs trop haut, et son cavalier retraversait en boucle. */
@Mixin(value = McHelper.class, remap = false)
abstract class MontureMixin {
    @Inject(method = "getVehicleOffsetFromPassenger", at = @At("HEAD"), cancellable = true)
    private static void nexus$siege(Entity monture, Entity cavalier, CallbackInfoReturnable<Vec3> r) { r.setReturnValue(monture.position().subtract(monture.getPassengerRidingPosition(cavalier)).add(cavalier.getVehicleAttachmentPoint(monture))); }
}
