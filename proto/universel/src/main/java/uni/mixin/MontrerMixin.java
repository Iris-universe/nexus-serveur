package uni.mixin;
import com.mojang.blaze3d.systems.RenderSystem;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
/** Ni l'image finie envoyée à la fenêtre cachée. */
@Mixin(RenderSystem.class)
abstract class MontrerMixin { @Redirect(method = "flipFrame", at = @At(value = "INVOKE", target = "Lorg/lwjgl/glfw/GLFW;glfwSwapBuffers(J)V")) private static void uni$a(long f) { if (!uni.client.Jumeau.actif()) org.lwjgl.glfw.GLFW.glfwSwapBuffers(f); } }
