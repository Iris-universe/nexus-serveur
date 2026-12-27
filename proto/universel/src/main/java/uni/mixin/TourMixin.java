package uni.mixin;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
/** Le jumeau endormi ne fait pas vivre son monde. */
@Mixin(Minecraft.class)
abstract class TourMixin { @Inject(method = "tick", at = @At("HEAD"), cancellable = true) private void uni$a(CallbackInfo i) { if (uni.client.Jumeau.sauter()) i.cancel(); } }
