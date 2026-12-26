package uni.mixin;
import net.minecraft.client.multiplayer.ClientCommonPacketListenerImpl;
import net.minecraft.network.protocol.Packet;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
@Mixin(ClientCommonPacketListenerImpl.class)
abstract class SortieMixin { @Inject(method = "send", at = @At("HEAD"), cancellable = true) private void uni$a(Packet<?> p, CallbackInfo i) { if (uni.client.Jumeau.sortie(p)) i.cancel(); } }
