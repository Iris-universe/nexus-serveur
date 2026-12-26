package nexus.mixin;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.stats.RecipeBookSettings;
import net.minecraft.world.inventory.RecipeBookType;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
/** Un mod peut ajouter des onglets au livre de recettes : le paquet en grandit, et un jeu sans ce mod le croit abîmé. On n'écrit que les quatre du jeu. */
@Mixin(RecipeBookSettings.class)
abstract class PionLivreMixin {
    @Shadow public abstract boolean isOpen(RecipeBookType t); @Shadow public abstract boolean isFiltering(RecipeBookType t);
    @Inject(method = "write(Lnet/minecraft/network/FriendlyByteBuf;)V", at = @At("HEAD"), cancellable = true) private void nexus$quatre(FriendlyByteBuf b, CallbackInfo i) { i.cancel(); for (var t : RecipeBookType.values()) if (t.ordinal() < 4) { b.writeBoolean(isOpen(t)); b.writeBoolean(isFiltering(t)); } }
    @Inject(method = "read(Lnet/minecraft/network/FriendlyByteBuf;)Lnet/minecraft/stats/RecipeBookSettings;", at = @At("HEAD"), cancellable = true) private static void nexus$lire(FriendlyByteBuf b, org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable<RecipeBookSettings> i) { var r = new RecipeBookSettings(); for (var t : RecipeBookType.values()) if (t.ordinal() < 4) { r.setOpen(t, b.readBoolean()); r.setFiltering(t, b.readBoolean()); } i.setReturnValue(r); }
}
