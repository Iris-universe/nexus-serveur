package nexus.mixin;

import com.llamalad7.mixinextras.injector.*;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.*;
import com.llamalad7.mixinextras.sugar.Local;
import java.util.*;
import nexus.pions.*;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;
import io.netty.channel.ChannelHandlerContext;
import net.minecraft.network.protocol.Packet;
import net.neoforged.neoforge.network.filters.GenericPacketSplitter;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import net.neoforged.neoforge.network.payload.SplitPacketPayload;

/** Un message trop gros voyage en morceaux, que NeoForge écrit et relit à part. */
@Mixin(value = GenericPacketSplitter.class, remap = false)
abstract class PionDecoupeMixin {
    @WrapMethod(method = "encode(Lio/netty/channel/ChannelHandlerContext;Lnet/minecraft/network/protocol/Packet;Ljava/util/List;)V") private void nexus$ecrire(ChannelHandlerContext x, Packet<?> p, List<Object> l, Operation<Void> o) { Table.avec(Table.de(x.channel()), () -> o.call(x, p, l)); }
    @WrapMethod(method = "receivedPacket") private boolean nexus$lire(SplitPacketPayload p, IPayloadContext c, Operation<Boolean> o) { return Table.avec(Table.de(c.connection()), () -> o.call(p, c)); }
}
