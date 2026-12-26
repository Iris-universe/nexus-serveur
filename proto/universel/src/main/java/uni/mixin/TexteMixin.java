package uni.mixin;
import net.minecraft.client.gui.Font;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.network.chat.Style;
import net.minecraft.util.*;
import org.joml.Matrix4f;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import uni.client.Crayon;
@Mixin(Font.class)
abstract class TexteMixin {
    @Shadow public abstract int width(FormattedCharSequence s); @Shadow public abstract int width(String s);
    @Inject(method = "drawInternal(Lnet/minecraft/util/FormattedCharSequence;FFIZLorg/joml/Matrix4f;Lnet/minecraft/client/renderer/MultiBufferSource;Lnet/minecraft/client/gui/Font$DisplayMode;II)I", at = @At("HEAD"), cancellable = true)
    private void uni$a(FormattedCharSequence s, float x, float y, int c, boolean o, Matrix4f m, MultiBufferSource b, Font.DisplayMode d, int f, int l, CallbackInfoReturnable<Integer> r) { if (Crayon.note) { uni$fin(b); Crayon.texte(s, x, y, c, o, m); r.setReturnValue((int) x + width(s) + (o ? 1 : 0)); } }
    @Inject(method = "drawInternal(Ljava/lang/String;FFIZLorg/joml/Matrix4f;Lnet/minecraft/client/renderer/MultiBufferSource;Lnet/minecraft/client/gui/Font$DisplayMode;IIZ)I", at = @At("HEAD"), cancellable = true)
    private void uni$b(String s, float x, float y, int c, boolean o, Matrix4f m, MultiBufferSource b, Font.DisplayMode d, int f, int l, boolean bi, CallbackInfoReturnable<Integer> r) { if (Crayon.note) { uni$fin(b); Crayon.texte(k -> StringDecomposer.iterateFormatted(s, Style.EMPTY, k), x, y, c, o, m); r.setReturnValue((int) x + width(s) + (o ? 1 : 0)); } }
    @Unique private static void uni$fin(MultiBufferSource b) { if (b instanceof MultiBufferSource.BufferSource s) s.endBatch(); }
}
