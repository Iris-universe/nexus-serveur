package uni.mixin;
import com.mojang.blaze3d.platform.*;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
/** Le jumeau note les dessins et ne les peint jamais : les images n'ont pas à partir vers une carte graphique qui, chez l'hôte, est souvent de la mémoire ordinaire. */
@Mixin(NativeImage.class)
abstract class TextureMixin { @Inject(method = "_upload", at = @At("HEAD"), cancellable = true) private void uni$a(CallbackInfo i) { if (uni.client.Jumeau.actif()) i.cancel(); } }
