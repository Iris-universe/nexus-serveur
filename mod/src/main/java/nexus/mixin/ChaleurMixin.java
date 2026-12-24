package nexus.mixin;

import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;
import nexus.client.Tenues;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** La caméra thermique de la visière : un corps chaud se détache (client/Tenues). */
@Mixin(Minecraft.class)
abstract class ChaleurMixin {
    @Inject(method = "shouldEntityAppearGlowing", at = @At("HEAD"), cancellable = true) private void nexus$chaud(Entity e, CallbackInfoReturnable<Boolean> c) { if (Tenues.chaud(e)) c.setReturnValue(true); }
}
