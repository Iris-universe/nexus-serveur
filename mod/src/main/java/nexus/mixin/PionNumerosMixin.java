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
import net.minecraft.core.*;

/** Pendant qu'on lit ou qu'on écrit un message, les numéros sont ceux de l'autre bout (pions/Table). */
@SuppressWarnings({"unchecked", "rawtypes"})
@Mixin(MappedRegistry.class)
abstract class PionNumerosMixin {
    @Unique private Table nexus$n() { if (!Table.utile) return null; var n = Table.COURANTE.get(); return n != null && n.connait((Registry<?>) this) ? n : null; }
    @Inject(method = "byId(I)Ljava/lang/Object;", at = @At("HEAD"), cancellable = true) private void nexus$a(int i, CallbackInfoReturnable<Object> r) { var n = nexus$n(); if (n != null) r.setReturnValue(n.valeur((Registry<?>) this, i)); }
    @Inject(method = "getId(Ljava/lang/Object;)I", at = @At("HEAD"), cancellable = true) private void nexus$b(Object o, CallbackInfoReturnable<Integer> r) { var n = nexus$n(); if (n != null) r.setReturnValue(n.rang((Registry<?>) this, o)); }
    @Inject(method = "getHolder(I)Ljava/util/Optional;", at = @At("HEAD"), cancellable = true) private void nexus$c(int i, CallbackInfoReturnable<Optional> r) { var n = nexus$n(); if (n != null) { var v = n.valeur((Registry<?>) this, i); r.setReturnValue(v == null ? Optional.empty() : ((Registry) this).getResourceKey(v).flatMap(k -> ((Registry) this).getHolder((net.minecraft.resources.ResourceKey) k))); } }
}
