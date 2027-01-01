package nexus.mixin;

import net.minecraft.world.entity.Entity;
import nexus.client.Ailleurs;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Là où l'on flotte, la souris tourne la tête sans butée, au lieu de s'arrêter à la verticale. */
@Mixin(Entity.class)
abstract class AilleursTeteMixin {
    @Inject(method = "turn", at = @At("HEAD"), cancellable = true) private void nexus$tete(double x, double y, CallbackInfo c) { if (Ailleurs.tourner((Entity) (Object) this, x * .15, y * .15)) c.cancel(); }
}
