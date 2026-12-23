package nexus.mixin;

import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import org.spongepowered.asm.mixin.Mixin;

/** Vide : fait passer ce message par Greffe, après le mixin d'Immersive Portals. */
@Mixin(value = ServerboundMovePlayerPacket.class, priority = 1500)
abstract class DeplacementsMixin { }
