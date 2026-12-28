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

/** NeoForge refuse un serveur ordinaire quand un mod a besoin du sien, et remet alors ses réglages à zéro. Vers la passerelle Bedrock, aucun mod ne parle : rien à refuser, rien à remettre. */
@Mixin(value = net.neoforged.neoforge.network.registration.NetworkRegistry.class, remap = false)
abstract class EscaleAccordMixin {
    @Inject(method = "initializeOtherConnection(Lnet/minecraft/network/protocol/configuration/ClientConfigurationPacketListener;)V", at = @At("HEAD"), cancellable = true)
    private static void nexus$accord(net.minecraft.network.protocol.configuration.ClientConfigurationPacketListener l, CallbackInfo c) {
        if (!Escale.est(l.getConnection())) return; c.cancel();
        net.neoforged.neoforge.network.registration.ChannelAttributes.setPayloadSetup(l.getConnection(), net.neoforged.neoforge.network.registration.NetworkPayloadSetup.empty()); net.neoforged.neoforge.network.registration.ChannelAttributes.setConnectionType(l.getConnection(), l.getConnectionType()); net.neoforged.neoforge.network.filters.NetworkFilters.injectIfNecessary(l.getConnection());
    }
}
