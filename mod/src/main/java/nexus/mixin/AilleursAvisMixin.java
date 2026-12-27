package nexus.mixin;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.toasts.ToastComponent;
import nexus.client.Ailleurs;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Les avis (progrès, recettes) attendent le retour. */
@Mixin(ToastComponent.class)
abstract class AilleursAvisMixin {
    @Inject(method = "render", at = @At("HEAD"), cancellable = true) private void nexus$avis(GuiGraphics g, CallbackInfo c) { if (Ailleurs.dedans()) c.cancel(); }
}
