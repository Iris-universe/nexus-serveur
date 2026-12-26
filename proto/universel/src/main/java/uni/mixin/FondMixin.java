package uni.mixin;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import uni.client.Crayon;
@Mixin(Screen.class)
abstract class FondMixin {
    @Inject(method = {"renderBlurredBackground", "renderPanorama"}, at = @At("HEAD"), cancellable = true) private void uni$a(CallbackInfo i) { if (Crayon.note) i.cancel(); }
    @Inject(method = "renderTransparentBackground", at = @At("HEAD"), cancellable = true) private void uni$b(GuiGraphics g, CallbackInfo i) { if (Crayon.note) i.cancel(); }
}
