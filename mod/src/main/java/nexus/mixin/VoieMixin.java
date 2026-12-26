package nexus.mixin;

import com.mojang.blaze3d.audio.Channel;
import net.minecraft.client.sounds.AudioStream;
import nexus.client.Oreille;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Un son du jeu garde sa hauteur à lui ; ce que ressent le joueur la multiplie (client/Oreille). */
@Mixin(Channel.class)
abstract class VoieMixin implements Oreille.Voie {
    @Shadow @Final private int source; @Shadow private AudioStream stream; @Unique private float nexus$hauteur = 1;
    @Override public int nexus$source() { return source; } @Override public float nexus$hauteur() { return nexus$hauteur; } @Override public boolean nexus$flux() { return stream != null; }
    @ModifyVariable(method = "setPitch", at = @At("HEAD"), argsOnly = true) private float nexus$garder(float h) { nexus$hauteur = h; return h * Oreille.hauteur(stream != null); }
    @Inject(method = "play", at = @At("HEAD")) private void nexus$commencer(CallbackInfo c) { Oreille.commencer(this); }
}
