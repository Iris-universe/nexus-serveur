package nexus.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.*;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.*;
import nexus.client.Rendu;
import org.joml.Vector3f;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** La couleur de la lumière, que l'univers choisit (client/Rendu). */
@Mixin(LightTexture.class)
public abstract class LumiereMixin {
    @Shadow private boolean updateLightTexture;
    @Inject(method = "updateLightTexture", at = @At("HEAD")) private void nexus$refaire(float p, CallbackInfo i) { if (Rendu.refaire()) updateLightTexture = true; }
    @WrapOperation(method = "updateLightTexture", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/DimensionSpecialEffects;adjustLightmapColors(Lnet/minecraft/client/multiplayer/ClientLevel;FFFFIILorg/joml/Vector3f;)V"))
    private void nexus$teinter(DimensionSpecialEffects d, ClientLevel l, float a, float b, float c, float e, int x, int y, Vector3f couleur, Operation<Void> o) { o.call(d, l, a, b, c, e, x, y, couleur); Rendu.eclairer(couleur); }
}
