package uni.mixin;
import com.mojang.blaze3d.vertex.*;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import uni.client.Crayon;
@Mixin(value = BufferUploader.class)
abstract class PeintureMixin {
    @Inject(method = "drawWithShader", at = @At("HEAD"), cancellable = true) private static void uni$noter(MeshData d, CallbackInfo i) { if (Crayon.noter(d)) { d.close(); i.cancel(); } }
    @Inject(method = "draw", at = @At("HEAD"), cancellable = true) private static void uni$noter2(MeshData d, CallbackInfo i) { if (Crayon.noter(d)) { d.close(); i.cancel(); } }
}
