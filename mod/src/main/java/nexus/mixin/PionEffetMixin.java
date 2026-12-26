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
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.MobEffectTextureManager;
import net.minecraft.core.Holder;
import net.minecraft.world.effect.MobEffect;

@Mixin(MobEffectTextureManager.class)
abstract class PionEffetMixin { @Inject(method = "get", at = @At("HEAD"), cancellable = true) private void nexus$icone(Holder<MobEffect> h, CallbackInfoReturnable<TextureAtlasSprite> r) { if (Greffon.pion(h.value())) r.setReturnValue(nexus.pions.client.Images.effet(h.value())); } }
