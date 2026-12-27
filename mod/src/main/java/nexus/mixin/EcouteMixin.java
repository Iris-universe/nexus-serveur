package nexus.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.*;
import com.llamalad7.mixinextras.sugar.Local;
import net.minecraft.client.resources.sounds.*;
import net.minecraft.client.sounds.SoundEngine;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.phys.Vec3;
import nexus.client.Ecoute;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;

/** Chaque son garde le monde où il est né ; celui d'un autre monde arrive par la porte (client/Ecoute). */
@Mixin(SoundEngine.class)
abstract class EcouteMixin {
    @Inject(method = "play", at = @At("HEAD"), cancellable = true) private void nexus$jouer(SoundInstance s, CallbackInfo c) { if (!Ecoute.jouer(s)) c.cancel(); }
    @Inject(method = "queueTickingSound", at = @At("HEAD")) private void nexus$file(TickableSoundInstance s, CallbackInfo c) { Ecoute.retenir(s); }
    @Inject(method = "playDelayed", at = @At("HEAD")) private void nexus$tard(SoundInstance s, int t, CallbackInfo c) { Ecoute.retenir(s); }
    @WrapOperation(method = "play", at = @At(value = "NEW", target = "(DDD)Lnet/minecraft/world/phys/Vec3;")) private Vec3 nexus$place(double x, double y, double z, Operation<Vec3> o, @Local(argsOnly = true) SoundInstance s) { return Ecoute.ou(s, o.call(x, y, z)); }
    @WrapOperation(method = "tickNonPaused", at = @At(value = "NEW", target = "(DDD)Lnet/minecraft/world/phys/Vec3;")) private Vec3 nexus$suit(double x, double y, double z, Operation<Vec3> o, @Local TickableSoundInstance s) { return Ecoute.ou(s, o.call(x, y, z)); }
    @WrapOperation(method = "play", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/sounds/SoundEngine;calculateVolume(FLnet/minecraft/sounds/SoundSource;)F")) private float nexus$force(SoundEngine m, float v, SoundSource q, Operation<Float> o, @Local(argsOnly = true) SoundInstance s) { return Ecoute.volume(s, o.call(m, v, q)); }
    @Inject(method = "calculateVolume(Lnet/minecraft/client/resources/sounds/SoundInstance;)F", at = @At("RETURN"), cancellable = true) private void nexus$volume(SoundInstance s, CallbackInfoReturnable<Float> c) { c.setReturnValue(Ecoute.volume(s, c.getReturnValueF())); }
}
