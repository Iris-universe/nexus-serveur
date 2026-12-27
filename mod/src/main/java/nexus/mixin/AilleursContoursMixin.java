package nexus.mixin;

import net.minecraft.client.renderer.LevelRenderer;
import nexus.client.Ailleurs;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(LevelRenderer.class)
abstract class AilleursContoursMixin {
    @Inject(method = "doEntityOutline", at = @At("HEAD"), cancellable = true) private void nexus$contours(CallbackInfo c) { if (Ailleurs.dedans()) c.cancel(); }
}
