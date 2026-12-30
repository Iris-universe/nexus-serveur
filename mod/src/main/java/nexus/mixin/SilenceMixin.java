package nexus.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import net.minecraft.client.sounds.SoundEngine;
import net.minecraft.sounds.SoundSource;
import nexus.client.Frissons;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Les sons du monde s'éteignent, sorte par sorte, pour qui a peur (client/Frissons). */
@Mixin(SoundEngine.class)
abstract class SilenceMixin { @ModifyReturnValue(method = "calculateVolume(FLnet/minecraft/sounds/SoundSource;)F", at = @At("RETURN")) private float nexus$reste(float v, float volume, SoundSource s) { return v <= 0 ? v : v * Frissons.reste(s); } }
