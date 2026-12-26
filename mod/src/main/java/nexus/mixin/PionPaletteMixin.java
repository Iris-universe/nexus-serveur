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
import net.minecraft.core.IdMap;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.util.SimpleBitStorage;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.chunk.PalettedContainer;

/** Un terrain se lit après coup : ses numéros sont ceux du serveur qui l'a envoyé, et la place que prend chacun est écrite devant. */
@Mixin(PalettedContainer.class)
abstract class PionPaletteMixin<T> {
    @Shadow @Final private IdMap<T> registry; @Shadow private volatile PalettedContainer.Data<T> data;
    @Shadow private PalettedContainer.Data<T> createOrReuseData(PalettedContainer.Data<T> d, int n) { throw new AssertionError(); }
    @Shadow public abstract void acquire(); @Shadow public abstract void release();
    @WrapMethod(method = "read")
    private void nexus$lire(FriendlyByteBuf b, Operation<Void> o) {
        if (registry != (Object) Block.BLOCK_STATE_REGISTRY) { o.call(b); return; } Table t = Table.TERRAIN.get(); int n = b.getByte(b.readerIndex()); if (n <= 8) { Table.avec(t, () -> o.call(b)); return; }
        acquire(); try {
            b.readByte(); int[] v = new int[4096]; SimpleBitStorage s = new SimpleBitStorage(n, 4096); b.readLongArray(s.getRaw()); s.unpack(v); int a = -1, k = 0; var d = createOrReuseData(null, n); for (int i = 0; i < v.length; i++) { if (v[i] != a) { a = v[i]; k = t == null ? a : t.etatIci(a); } d.storage().set(i, k); } data = d;
        } finally { release(); }
    }
}
