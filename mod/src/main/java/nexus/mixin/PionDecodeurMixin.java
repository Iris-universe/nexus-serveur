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
import io.netty.buffer.ByteBuf;
import io.netty.channel.ChannelHandlerContext;
import net.minecraft.network.PacketDecoder;

@Mixin(PacketDecoder.class)
abstract class PionDecodeurMixin { @WrapMethod(method = "decode") private void nexus$lire(ChannelHandlerContext x, ByteBuf b, List<Object> l, Operation<Void> o) { Table.message(x.channel(), () -> Table.avec(Table.de(x.channel()), () -> o.call(x, b, l))); } }
