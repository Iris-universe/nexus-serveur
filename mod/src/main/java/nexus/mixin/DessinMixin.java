package nexus.mixin;

import net.minecraft.client.Camera;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.culling.Frustum;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

/** Préparer les terrains d'un monde sans le dessiner (client/Bascule). */
@Mixin(LevelRenderer.class)
public interface DessinMixin {
    @Invoker("setupRender") void nexus$viser(Camera c, Frustum f, boolean force, boolean spectateur);
    @Invoker("compileSections") void nexus$batir(Camera c);
}
