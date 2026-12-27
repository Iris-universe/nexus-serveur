package nexus.mixin;

import net.minecraft.client.*;
import nexus.client.Ailleurs;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(KeyboardHandler.class)
abstract class AilleursTouchesMixin {
    @Inject(method = "keyPress", at = @At("HEAD"), cancellable = true) private void nexus$touche(long w, int k, int scan, int action, int m, CallbackInfo c) { if (w == Minecraft.getInstance().getWindow().getWindow() && Ailleurs.touche(k, scan, action)) c.cancel(); }
}
