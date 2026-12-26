package uni;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.StringArgumentType;
import java.util.*;
import net.minecraft.commands.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.*;
import net.minecraft.world.level.block.*;

/** Le banc : poser les blocs et les créatures d'un mod devant le joueur, compter ce qui est tu. */
public class Banc {
    static void commandes(CommandDispatcher<CommandSourceStack> d) {
        d.register(Commands.literal("uni").requires(s -> s.hasPermission(2))
            .then(Commands.literal("blocs").then(Commands.argument("mod", StringArgumentType.word()).executes(c -> { var l = c.getSource().getLevel(); int i = 0; var ns = StringArgumentType.getString(c, "mod"); int n = 0;
                for (var b : BuiltInRegistries.BLOCK) if (BuiltInRegistries.BLOCK.getKey(b).getNamespace().equals(ns)) n++; int pas = Math.max(1, n / 84);
                for (var b : BuiltInRegistries.BLOCK) if (BuiltInRegistries.BLOCK.getKey(b).getNamespace().equals(ns) && i++ % pas == 0) { int k = i / pas; if (k >= 84) break; try { l.setBlock(new BlockPos(-13 + (k % 14) * 2, -60 + (k / 14) * 2, 12 + k / 14), b.defaultBlockState(), 18); } catch (Throwable t) { Universel.LOG.warn("bloc {} : {}", b, t.toString()); } }
                int t = n; c.getSource().sendSuccess(() -> Component.literal(t + " blocs"), false); return n; })))
            .then(Commands.literal("creatures").then(Commands.argument("mod", StringArgumentType.word()).executes(c -> { var l = c.getSource().getLevel(); int i = 0; var ns = StringArgumentType.getString(c, "mod");
                for (var t : BuiltInRegistries.ENTITY_TYPE) if (BuiltInRegistries.ENTITY_TYPE.getKey(t).getNamespace().equals(ns)) try { var e = t.create(l); if (!(e instanceof Mob m) || i >= 12) continue; m.setNoAi(true); m.setPersistenceRequired(); m.moveTo(-10 + (i % 6) * 4, -60, 28 + (i / 6) * 5, 180, 0); m.setYBodyRot(180); m.setYHeadRot(180); l.addFreshEntity(m); i++; } catch (Throwable t2) { Universel.LOG.warn("créature {} : {}", t, t2.toString()); }
                int n = i; c.getSource().sendSuccess(() -> Component.literal(n + " créatures"), false); return n; })))
            .then(Commands.literal("releve").executes(c -> { try { int n = Releve.ecrire(c.getSource().getServer(), java.nio.file.Path.of("releve.uni")); c.getSource().sendSuccess(() -> Component.literal("relevé " + n), false); return n; } catch (java.io.IOException e) { throw new RuntimeException(e); } }))
            .then(Commands.literal("tus").executes(c -> { c.getSource().sendSuccess(() -> Component.literal(Envois.parCanal.toString()), false); return 1; }))
            .then(Commands.literal("menus").executes(c -> { var p = c.getSource().getServer().getPlayerList().getPlayers().getFirst(); c.getSource().sendSuccess(() -> Component.literal(p.containerMenu.getClass().getSimpleName() + " " + p.containerMenu.slots.size() + " cases"), false); return 1; })));
    }
}
