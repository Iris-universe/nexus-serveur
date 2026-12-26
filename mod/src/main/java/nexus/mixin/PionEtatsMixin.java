package nexus.mixin;
import net.minecraft.core.IdMapper;
import net.minecraft.world.level.block.Block;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import nexus.pions.Table;
@Mixin(IdMapper.class)
abstract class PionEtatsMixin {
    @org.spongepowered.asm.mixin.Unique private Table nexus$n() { return Table.utile && (Object) this == Block.BLOCK_STATE_REGISTRY ? Table.COURANTE.get() : null; }
    @Inject(method = "byId", at = @At("HEAD"), cancellable = true) private void nexus$a(int i, CallbackInfoReturnable<Object> r) { var n = nexus$n(); if (n != null) r.setReturnValue(n.etat(i)); }
    @Inject(method = "getId", at = @At("HEAD"), cancellable = true) private void nexus$b(Object o, CallbackInfoReturnable<Integer> r) { var n = nexus$n(); if (n != null) r.setReturnValue(n.rangEtat(o)); }
    @Inject(method = "size", at = @At("HEAD"), cancellable = true) private void nexus$c(CallbackInfoReturnable<Integer> r) { var n = nexus$n(); if (n != null) r.setReturnValue(n.nombreEtats()); }
}
