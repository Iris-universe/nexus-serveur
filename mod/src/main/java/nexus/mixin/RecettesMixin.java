package nexus.mixin;

import net.minecraft.world.item.crafting.RecipeManager;
import net.neoforged.neoforge.client.ClientHooks;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Les mêmes recettes qu'avant la porte : JEI n'a pas à tout relire. */
@Mixin(value = ClientHooks.class, remap = false)
abstract class RecettesMixin {
    @Inject(method = "onRecipesUpdated", at = @At("HEAD"), cancellable = true)
    private static void nexus$pareil(RecipeManager m, CallbackInfo c) { if (nexus.client.Bascule.memesRecettes(m)) c.cancel(); }
}
