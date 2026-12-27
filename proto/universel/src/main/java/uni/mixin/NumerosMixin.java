package uni.mixin;
import java.util.Optional;
import net.minecraft.core.*;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import uni.Numeros;
@SuppressWarnings({"unchecked", "rawtypes"})
@Mixin(MappedRegistry.class)
abstract class NumerosMixin {
    @org.spongepowered.asm.mixin.Unique private Numeros uni$n() { if (!Numeros.utile) return null; var n = Numeros.courant.get(); return n != null && n.connait((Registry<?>) this) ? n : null; }
    @Inject(method = "byId(I)Ljava/lang/Object;", at = @At("HEAD"), cancellable = true) private void uni$a(int i, CallbackInfoReturnable<Object> r) { var n = uni$n(); if (n != null) r.setReturnValue(n.valeur((Registry<?>) this, i)); }
    @Inject(method = "getId(Ljava/lang/Object;)I", at = @At("HEAD"), cancellable = true) private void uni$b(Object o, CallbackInfoReturnable<Integer> r) { var n = uni$n(); if (n != null) r.setReturnValue(n.rang((Registry<?>) this, o)); }
    @Inject(method = "getHolder(I)Ljava/util/Optional;", at = @At("HEAD"), cancellable = true) private void uni$c(int i, CallbackInfoReturnable<Optional> r) { var n = uni$n(); if (n != null) { var v = n.valeur((Registry<?>) this, i); r.setReturnValue(v == null ? Optional.empty() : ((Registry) this).getResourceKey(v).flatMap(k -> ((Registry) this).getHolder((net.minecraft.resources.ResourceKey) k))); } }
}
