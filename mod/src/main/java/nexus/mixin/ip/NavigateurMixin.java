package nexus.mixin.ip;

import com.cinemamod.mcef.MCEF;
import nexus.client.aisance.Paresse;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Le navigateur (Chromium, cinq programmes) ne démarre que quand on ouvre une page, pas au lancement du jeu. */
@Mixin(value = MCEF.class, remap = false)
abstract class NavigateurMixin {
    @Inject(method = "initialize", at = @At("HEAD"), cancellable = true)
    private static void nexus$plusTard(CallbackInfoReturnable<Boolean> c) { if (!Paresse.voulu) c.setReturnValue(false); }
}
