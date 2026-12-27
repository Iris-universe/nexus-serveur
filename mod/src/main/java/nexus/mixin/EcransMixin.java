package nexus.mixin;

import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;

/** Rien ici : c'est Greffe qui, une fois tous les mods passés sur cette classe, retire l'attente de MCEF à chaque écran. */
@Mixin(Minecraft.class)
abstract class EcransMixin {}
