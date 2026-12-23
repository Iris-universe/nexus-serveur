package nexus.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Camera;
import net.minecraft.client.renderer.LevelRenderer;
import nexus.client.Rendu;
import org.joml.Matrix4f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Le ciel que l'univers a décrit, à la place de celui du jeu (client/Rendu). */
@Mixin(LevelRenderer.class)
public abstract class CielMixin {
    @Inject(method = "renderSky", at = @At("HEAD"), cancellable = true) private void nexus$ciel(Matrix4f vue, Matrix4f projection, float p, Camera c, boolean brume, Runnable brouillard, CallbackInfo i) { if (Rendu.ciel(vue, projection, c)) i.cancel(); }
    @Inject(method = "renderClouds", at = @At("HEAD"), cancellable = true) private void nexus$nuages(PoseStack s, Matrix4f a, Matrix4f b, float p, double x, double y, double z, CallbackInfo i) { if (Rendu.sansNuages()) i.cancel(); }
}
