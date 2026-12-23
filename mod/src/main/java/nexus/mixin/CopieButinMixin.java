package nexus.mixin;

import java.util.List;
import net.minecraft.server.commands.LootCommand;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;

/** /loot donne ce que tomberait un bloc ou une bête, sans les casser. */
@Mixin(LootCommand.class)
abstract class CopieButinMixin { @ModifyArg(method = {"dropBlockLoot", "dropKillLoot", "drop"}, at = @At(value = "INVOKE", target = "Lnet/minecraft/server/commands/LootCommand$DropConsumer;accept(Lcom/mojang/brigadier/context/CommandContext;Ljava/util/List;Lnet/minecraft/server/commands/LootCommand$Callback;)I"), index = 1) private static List<ItemStack> nexus$net(List<ItemStack> l) { return nexus.Numeros.nettoyer(l); } }
