package nexus.mixin;

import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.client.sounds.SoundEngine;
import nexus.client.Ailleurs;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(SoundEngine.class)
abstract class AilleursSonsMixin {
    @Inject(method = "play", at = @At("HEAD"), cancellable = true) private void nexus$muet(SoundInstance s, CallbackInfo c) { if (Ailleurs.dedans()) c.cancel(); }
}
