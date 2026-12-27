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
import net.minecraft.client.multiplayer.*;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.game.ClientboundLevelChunkPacketData;

@Mixin(ClientPacketListener.class)
abstract class PionTerrainMixin {
    @WrapMethod(method = "updateLevelChunk") private void nexus$terrain(int x, int z, ClientboundLevelChunkPacketData d, Operation<Void> o) { Table t = Table.de(((ClientPacketListener) (Object) this).getConnection()), a = Table.TERRAIN.get(); Table.TERRAIN.set(t); try { o.call(x, z, d); } finally { Table.TERRAIN.set(a); } }
}
