package nexus.mixin;

import net.minecraft.client.gui.components.toasts.*;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Passer une porte n'est pas se connecter : pas d'annonce dans le coin. */
@Mixin(ToastComponent.class)
abstract class AnnoncesMixin {
    @Inject(method = "addToast", at = @At("HEAD"), cancellable = true)
    private void nexus$sansAnnonce(Toast t, CallbackInfo c) { if ((t instanceof RecipeToast || t instanceof SystemToast) && nexus.client.Bascule.sansToast()) c.cancel(); }
}
