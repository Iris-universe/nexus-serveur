package uni.mixin;
import com.mojang.blaze3d.platform.GlStateManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
/** Le jumeau ne montre rien à personne. Sans carte graphique chez l'hôte, peindre pour rien prenait 0,3 cœur au repos et plus de 2 avec un écran ouvert. */
@Mixin(GlStateManager.class)
abstract class PinceauMixin {
    @Inject(method = "_drawElements", at = @At("HEAD"), cancellable = true) private static void uni$a(CallbackInfo i) { if (uni.client.Jumeau.actif()) i.cancel(); }
    @Inject(method = "_clear", at = @At("HEAD"), cancellable = true) private static void uni$b(CallbackInfo i) { if (uni.client.Jumeau.actif()) i.cancel(); }
}
