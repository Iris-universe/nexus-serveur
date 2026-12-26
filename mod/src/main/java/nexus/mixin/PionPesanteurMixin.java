package nexus.mixin;

import com.llamalad7.mixinextras.injector.*;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.*;
import com.llamalad7.mixinextras.sugar.Local;
import java.util.*;
import nexus.pions.*;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;
import net.minecraft.world.entity.Entity;

/** Tout ce qui tombe demande sa pesanteur ici, chez le serveur comme chez le joueur. */
@Mixin(Entity.class)
abstract class PionPesanteurMixin {
    @ModifyReturnValue(method = "getGravity", at = @At("RETURN")) private double nexus$peser(double g) { return g == 0 ? 0 : g * Regles.facteur((Entity) (Object) this); }
    /** Dix blocs descendus en flottant ne valent pas dix blocs de chute. */
    @ModifyVariable(method = "checkFallDamage", at = @At("HEAD"), argsOnly = true) private double nexus$tomber(double dy) { return dy < 0 ? dy * Regles.facteur((Entity) (Object) this) : dy; }
}
