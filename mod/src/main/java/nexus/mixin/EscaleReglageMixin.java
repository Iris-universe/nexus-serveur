package nexus.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.common.*;
import nexus.client.Escale;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** La mise en place d'une partie Bedrock ne remplace pas les étiquettes communes à tout le jeu. */
@Mixin(net.minecraft.client.multiplayer.ClientConfigurationPacketListenerImpl.class)
abstract class EscaleReglageMixin {
    @WrapMethod(method = "handleConfigurationFinished") private void nexus$finir(net.minecraft.network.protocol.configuration.ClientboundFinishConfigurationPacket p, Operation<Void> o) { Escale.lire(((net.minecraft.client.multiplayer.ClientConfigurationPacketListenerImpl) (Object) this).getConnection(), () -> o.call(p)); }
}
