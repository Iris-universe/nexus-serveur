package uni.mixin;
import com.mojang.blaze3d.platform.*;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
/** Avec TextureMixin : ni la place des images, donc. */
@Mixin(TextureUtil.class)
abstract class PlancheMixin { @Inject(method = "prepareImage(Lcom/mojang/blaze3d/platform/NativeImage$InternalGlFormat;IIII)V", at = @At("HEAD"), cancellable = true) private static void uni$a(CallbackInfo i) { if (uni.client.Jumeau.actif()) i.cancel(); } }
