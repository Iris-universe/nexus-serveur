package nexus.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import java.util.Optional;
import net.minecraft.core.*;
import net.minecraft.resources.*;
import nexus.pions.Greffon;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Un monde d'ici ne connaît pas les noms venus d'ailleurs : voir Greffon.monde. */
@Mixin(MappedRegistry.class)
abstract class PionNomsMixin<T> {
    @ModifyReturnValue(method = {"getHolder(Lnet/minecraft/resources/ResourceLocation;)Ljava/util/Optional;", "getHolder(Lnet/minecraft/resources/ResourceKey;)Ljava/util/Optional;"}, at = @At("RETURN"))
    private Optional<Holder.Reference<T>> nexus$tenu(Optional<Holder.Reference<T>> o) { return o.isPresent() && Greffon.monde() && o.get().isBound() && Greffon.pion(o.get().value()) ? Optional.empty() : o; }
    @ModifyReturnValue(method = {"get(Lnet/minecraft/resources/ResourceLocation;)Ljava/lang/Object;", "get(Lnet/minecraft/resources/ResourceKey;)Ljava/lang/Object;"}, at = @At("RETURN"))
    private T nexus$chose(T v) { return v != null && Greffon.monde() && Greffon.pion(v) ? null : v; }
    @ModifyReturnValue(method = "containsKey(Lnet/minecraft/resources/ResourceLocation;)Z", at = @At("RETURN"))
    private boolean nexus$la(boolean b, ResourceLocation k) { return b && !(Greffon.monde() && Greffon.pion((Registry<?>) this, k)); }
    @ModifyReturnValue(method = "containsKey(Lnet/minecraft/resources/ResourceKey;)Z", at = @At("RETURN"))
    private boolean nexus$laCle(boolean b, ResourceKey<T> k) { return b && !(Greffon.monde() && Greffon.pion((Registry<?>) this, k.location())); }
}
