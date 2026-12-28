package nexus.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.*;
import net.minecraft.client.*;
import net.minecraft.client.renderer.*;
import nexus.client.Ailleurs;
import org.joml.Matrix4f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Dans un univers qui n'est pas un Minecraft : son monde derrière la porte seulement, la scène par-dessus, et pas de main. */
@Mixin(value = GameRenderer.class, priority = 1500)
abstract class AilleursMixin {
    @WrapMethod(method = "renderLevel") private void nexus$etage(DeltaTracker d, Operation<Void> o) { Ailleurs.etage(1); try { o.call(d); } finally { Ailleurs.etage(-1); } }
    @Inject(method = "renderLevel", at = @At("HEAD")) private void nexus$image(DeltaTracker d, CallbackInfo c) { Ailleurs.image(d); }
    @WrapOperation(method = "renderLevel", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/LevelRenderer;renderLevel(Lnet/minecraft/client/DeltaTracker;ZLnet/minecraft/client/Camera;Lnet/minecraft/client/renderer/GameRenderer;Lnet/minecraft/client/renderer/LightTexture;Lorg/joml/Matrix4f;Lorg/joml/Matrix4f;)V"))
    private void nexus$monde(LevelRenderer l, DeltaTracker d, boolean b, Camera c, GameRenderer g, LightTexture t, Matrix4f vue, Matrix4f projection, Operation<Void> o) { nexus.client.Escale.peindre(d, c, g, vue, projection); Ailleurs.monde(vue, projection, (v, p) -> o.call(l, d, b, c, g, t, v, p)); }
    @Inject(method = "renderLevel", at = @At(value = "FIELD", target = "Lnet/minecraft/client/renderer/GameRenderer;renderHand:Z")) private void nexus$finir(DeltaTracker d, CallbackInfo c) { Ailleurs.finir(); }
    @Inject(method = "renderItemInHand", at = @At("HEAD"), cancellable = true) private void nexus$main(Camera a, float f, Matrix4f m, CallbackInfo c) { if (Ailleurs.dedans()) c.cancel(); }
    @Inject(method = "renderItemActivationAnimation", at = @At("HEAD"), cancellable = true) private void nexus$objet(net.minecraft.client.gui.GuiGraphics g, float f, CallbackInfo c) { if (Ailleurs.dedans()) c.cancel(); }
    @Inject(method = "renderConfusionOverlay", at = @At("HEAD"), cancellable = true) private void nexus$nausee(net.minecraft.client.gui.GuiGraphics g, float f, CallbackInfo c) { if (Ailleurs.dedans()) c.cancel(); }
}
