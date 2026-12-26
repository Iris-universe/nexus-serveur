package uni.mixin;
import com.mojang.blaze3d.systems.RenderSystem;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import uni.client.Crayon;
@Mixin(value = RenderSystem.class, remap = false)
abstract class CadreMixin {
    @Inject(method = "enableScissor", at = @At("HEAD"), cancellable = true) private static void uni$a(int x, int y, int l, int h, CallbackInfo i) { if (Crayon.cadre(true, x, y, l, h)) i.cancel(); }
    @Inject(method = "disableScissor", at = @At("HEAD"), cancellable = true) private static void uni$b(CallbackInfo i) { if (Crayon.cadre(false, 0, 0, 0, 0)) i.cancel(); }
}
