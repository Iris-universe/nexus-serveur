package nexus;

import com.mojang.brigadier.arguments.LongArgumentType;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

@Mod("nexus")
public class Nexus {
    public static String version() { return net.neoforged.fml.ModList.get().getModContainerById("nexus").map(m -> m.getModInfo().getVersion().toString()).orElse("?"); }
    public Nexus(IEventBus bus) {
        Registre.brancher(bus);
        bus.addListener(Reseau::enregistrer);
        NeoForge.EVENT_BUS.addListener((ServerTickEvent.Post e) -> Magasin.tour(e.getServer()));
        NeoForge.EVENT_BUS.addListener((ServerStoppedEvent e) -> { Magasin.vider(); Radio.vider(); });
        NeoForge.EVENT_BUS.addListener(Nexus::commandes);
        NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.event.entity.player.PlayerEvent.PlayerLoggedInEvent e) -> { if (e.getEntity() instanceof ServerPlayer j) j.setTabListFooter(Component.literal("Nexus " + version()).withColor(0xFF9A3D)); });
    }
    /** /credits : son solde · /credits payer <joueur> <n> · /credits donner (opérateur) */
    private static void commandes(RegisterCommandsEvent e) {
        e.getDispatcher().register(Commands.literal("credits")
            .executes(c -> { ServerPlayer j = c.getSource().getPlayerOrException(); long s = Banque.de(j.server).solde(j.getUUID()); c.getSource().sendSuccess(() -> Component.literal(s + " crédits"), false); return 1; })
            .then(Commands.literal("payer").then(Commands.argument("joueur", EntityArgument.player()).then(Commands.argument("n", LongArgumentType.longArg(1, 1_000_000_000)).executes(c -> {
                ServerPlayer de = c.getSource().getPlayerOrException(), a = EntityArgument.getPlayer(c, "joueur"); long n = LongArgumentType.getLong(c, "n");
                if (!Banque.de(de.server).payer(de.getUUID(), a.getUUID(), n)) { c.getSource().sendFailure(Component.literal("Pas assez de crédits")); return 0; }
                c.getSource().sendSuccess(() -> Component.literal(n + " crédits à " + a.getScoreboardName()), false);
                a.sendSystemMessage(Component.literal(de.getScoreboardName() + " t'a donné " + n + " crédits")); return 1;
            }))))
            .then(Commands.literal("donner").requires(s -> s.hasPermission(2)).then(Commands.argument("joueur", EntityArgument.player()).then(Commands.argument("n", LongArgumentType.longArg(1, 1_000_000_000)).executes(c -> {
                ServerPlayer a = EntityArgument.getPlayer(c, "joueur"); long n = LongArgumentType.getLong(c, "n"); Banque.de(a.server).donner(a.getUUID(), n);
                c.getSource().sendSuccess(() -> Component.literal(a.getScoreboardName() + " : +" + n), true); return 1;
            })))));
    }
}
