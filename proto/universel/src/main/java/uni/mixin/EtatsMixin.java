package uni.mixin;
import net.minecraft.core.IdMapper;
import net.minecraft.world.level.block.Block;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import uni.Numeros;
@Mixin(IdMapper.class)
abstract class EtatsMixin {
    @org.spongepowered.asm.mixin.Unique private Numeros uni$n() { return Numeros.utile && (Object) this == Block.BLOCK_STATE_REGISTRY ? Numeros.courant.get() : null; }
    @Inject(method = "byId", at = @At("HEAD"), cancellable = true) private void uni$a(int i, CallbackInfoReturnable<Object> r) { var n = uni$n(); if (n != null) r.setReturnValue(n.etat(i)); }
    @Inject(method = "getId", at = @At("HEAD"), cancellable = true) private void uni$b(Object o, CallbackInfoReturnable<Integer> r) { var n = uni$n(); if (n != null) r.setReturnValue(n.rangEtat(o)); }
    @Inject(method = "size", at = @At("HEAD"), cancellable = true) private void uni$c(CallbackInfoReturnable<Integer> r) { var n = uni$n(); if (n != null) r.setReturnValue(n.nombreEtats()); }
}
