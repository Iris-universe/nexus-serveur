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
import net.minecraft.client.multiplayer.*;
import net.minecraft.client.renderer.DimensionSpecialEffects;
import net.minecraft.world.level.dimension.DimensionType;

/** Le ciel que l'univers a décrit pour ce type de monde (pions/Regles). */
@Mixin(ClientLevel.class)
abstract class PionCielMixin { @WrapOperation(method = "<init>", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/DimensionSpecialEffects;forType(Lnet/minecraft/world/level/dimension/DimensionType;)Lnet/minecraft/client/renderer/DimensionSpecialEffects;")) private DimensionSpecialEffects nexus$ciel(DimensionType t, Operation<DimensionSpecialEffects> o, @Local(argsOnly = true) ClientPacketListener l) { var c = nexus.pions.client.Cieux.de(l.getConnection(), t.effectsLocation()); return c != null ? c : o.call(t); } }
