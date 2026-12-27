package nexus.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.network.protocol.game.ClientboundPlayerPositionPacket;
import nexus.client.Ailleurs;
import org.spongepowered.asm.mixin.Mixin;

/** Pendant une visite, le serveur peut déplacer son corps (Couloirs) ; son regard reste à lui. */
@Mixin(ClientPacketListener.class)
abstract class AilleursRegardMixin {
    @WrapMethod(method = "handleMovePlayer") private void nexus$regard(ClientboundPlayerPositionPacket p, Operation<Void> o) {
        var mc = Minecraft.getInstance(); var j = mc.player; if (!mc.isSameThread() || j == null || !Ailleurs.dedans()) { o.call(p); return; }
        float y = j.getYRot(), x = j.getXRot(), a = j.yRotO, b = j.xRotO; o.call(p); j = mc.player; if (j == null) return; j.setYRot(y); j.setXRot(x); j.yRotO = a; j.xRotO = b;
    }
}
