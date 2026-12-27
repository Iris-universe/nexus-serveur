package nexus.mixin;

import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import nexus.client.Ailleurs;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Pendant une visite, le corps resté à la porte ne tombe pas, ne vole pas et n'est pas poussé. */
@Mixin(Player.class)
abstract class AilleursCorpsMixin {
    @Inject(method = "travel", at = @At("HEAD"), cancellable = true) private void nexus$fige(Vec3 v, CallbackInfo c) { Player j = (Player) (Object) this; if (Ailleurs.fige(j)) { j.setDeltaMovement(Vec3.ZERO); c.cancel(); } }
}
