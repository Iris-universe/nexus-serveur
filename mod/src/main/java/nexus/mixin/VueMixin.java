package nexus.mixin;

import net.minecraft.client.Options;
import nexus.client.aisance.Aisance;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Quand le jeu rame, on voit moins loin, sans toucher au réglage du joueur. */
@Mixin(Options.class)
abstract class VueMixin {
    @Inject(method = "getEffectiveRenderDistance", at = @At("RETURN"), cancellable = true)
    private void nexus$aise(CallbackInfoReturnable<Integer> c) { int v = c.getReturnValueI(), w = Aisance.vue(v); if (w != v) c.setReturnValue(w); }
}
