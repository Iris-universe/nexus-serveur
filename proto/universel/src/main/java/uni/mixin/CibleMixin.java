package uni.mixin;
import com.mojang.blaze3d.pipeline.RenderTarget;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
@Mixin(RenderTarget.class)
abstract class CibleMixin {
    @Inject(method = "blitToScreen(II)V", at = @At("HEAD"), cancellable = true) private void uni$a(CallbackInfo i) { if (uni.client.Jumeau.actif()) i.cancel(); }
    @Inject(method = "clear", at = @At("HEAD"), cancellable = true) private void uni$b(CallbackInfo i) { if (uni.client.Jumeau.actif()) i.cancel(); }
}
