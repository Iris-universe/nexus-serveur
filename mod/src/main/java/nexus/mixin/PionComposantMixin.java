package nexus.mixin;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
/** Un composant d'objet d'un mod voyage avec sa longueur devant : celui qui ne sait pas le lire peut le garder fermé et le rendre. */
@Mixin(targets = "net.minecraft.core.component.DataComponentType$Builder$SimpleType")
abstract class PionComposantMixin<T> {
    @Unique private StreamCodec<? super RegistryFriendlyByteBuf, T> nexus$c; @Unique private boolean nexus$su;
    @Inject(method = "streamCodec", at = @At("RETURN"), cancellable = true)
    private void nexus$sceller(CallbackInfoReturnable<StreamCodec<? super RegistryFriendlyByteBuf, T>> r) {
        if (!nexus$su) { var k = BuiltInRegistries.DATA_COMPONENT_TYPE.getKey((DataComponentType<?>) this); if (k == null) return; nexus$su = true; var d = r.getReturnValue();
            if (!nexus.pions.Etranger.connu(k)) nexus$c = StreamCodec.of((b, v) -> { var t = new RegistryFriendlyByteBuf(io.netty.buffer.Unpooled.buffer(), b.registryAccess(), b.getConnectionType()); try { d.encode(t, v); b.writeVarInt(t.readableBytes()); b.writeBytes(t); } finally { t.release(); } },
                b -> { int n = b.readVarInt(); return d.decode(new RegistryFriendlyByteBuf(b.readSlice(n), b.registryAccess(), b.getConnectionType())); }); }
        if (nexus$c != null) r.setReturnValue(nexus$c);
    }
}
