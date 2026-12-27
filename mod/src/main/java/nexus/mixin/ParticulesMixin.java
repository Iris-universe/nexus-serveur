package nexus.mixin;

import net.minecraft.client.particle.*;
import nexus.client.aisance.Aisance;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Pas plus de poussières par tour que ce que ce PC accepte, d'où qu'elles viennent. */
@Mixin(ParticleEngine.class)
abstract class ParticulesMixin {
    @Inject(method = "add", at = @At("HEAD"), cancellable = true)
    private void nexus$assez(Particle p, CallbackInfo c) { if (!Aisance.particule()) c.cancel(); }
}
