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
        nexus.pions.Etranger.brancher(bus, NeoForge.EVENT_BUS); Registre.brancher(bus); // les noms du jeu nu se relèvent avant tout le reste
        bus.addListener(Reseau::enregistrer); bus.addListener(Reseau::porche);
        bus.addListener(Univers::donnees);
        bus.addListener((net.neoforged.neoforge.capabilities.RegisterCapabilitiesEvent e) -> e.registerBlockEntity(net.neoforged.neoforge.capabilities.Capabilities.ItemHandler.BLOCK, Registre.CADRE_BE.get(), Convoi::bac));
        NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.event.level.ChunkWatchEvent.Sent e) -> { Chaine.voir(e.getPlayer(), e.getLevel(), e.getPos()); Convoi.voir(e.getPlayer(), e.getLevel(), e.getPos()); });
        NeoForge.EVENT_BUS.addListener((ServerTickEvent.Post e) -> { Magasin.tour(e.getServer()); for (var l : e.getServer().getAllLevels()) { Machines.tour(l); Courant.tour(l); Chaine.tour(l); Automate.tour(l); Convoi.tour(l); Valeurs.tour(l); Capteurs.tour(l); Commandes.tour(l); Rayon.tour(l); Robot.tour(l); Espace.tour(l); BabyFoot.tour(l); } Toile.tour(e.getServer()); Sceau.tour(e.getServer()); Liaison.tour(e.getServer()); Ordi.tour(e.getServer()); Cerveau.tour(e.getServer()); Tenue.tour(e.getServer()); Affiche.tour(e.getServer()); Programme.tour(e.getServer()); Paroles.tour(); Etabli.tour(e.getServer()); Imprimante.tour(e.getServer()); Brasage.tour(e.getServer()); Nid.tour(e.getServer()); Horizon.tour(e.getServer()); Voyage.tour(); Remise.tour(e.getServer()); Deplacement.tour(); });
        Acces.brancher(NeoForge.EVENT_BUS); Espace.brancher(NeoForge.EVENT_BUS); Voyage.brancher(NeoForge.EVENT_BUS); Passager.brancher(NeoForge.EVENT_BUS); Envoi.brancher(NeoForge.EVENT_BUS); Scenes.brancher(NeoForge.EVENT_BUS); Serrure.brancher(NeoForge.EVENT_BUS); Tenue.brancher(NeoForge.EVENT_BUS);
        NeoForge.EVENT_BUS.addListener((ServerTickEvent.Pre e) -> { Veilleur.tour(); Seuil.essai(e.getServer()); }); NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.event.server.ServerStartedEvent e) -> { Veilleur.demarrer(e.getServer()); Ordi.demarrer(e.getServer()); Voisins.demarrer(e.getServer()); Voyage.demarrer(e.getServer()); Deplacement.demarrer(e.getServer()); Nid.demarrer(e.getServer()); });
        NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.event.server.ServerAboutToStartEvent e) -> Univers.demarrer(e.getServer()));
        NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.event.entity.player.PlayerInteractEvent.RightClickItem e) -> {
            // l'univers peut aussi donner un effet à un objet ordinaire du jeu (« arrivees »)
            String id = net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(e.getItemStack().getItem()).toString();
            if (e.getEntity() instanceof ServerPlayer j && !j.getCooldowns().isOnCooldown(e.getItemStack().getItem()) && Univers.faire("utiliser", id, j.serverLevel(), j.getEyePosition().add(j.getLookAngle()), j, null, null)) { j.getCooldowns().addCooldown(e.getItemStack().getItem(), 10); e.setCancellationResult(net.minecraft.world.InteractionResult.SUCCESS); e.setCanceled(true); }
        });
        // un bloc de pièces ne se casse jamais d'un coup : le jeu du joueur dit laquelle il retire (Reseau.Retirer)
        NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.event.entity.player.PlayerInteractEvent.LeftClickBlock e) -> { if (!e.getLevel().isClientSide && e.getLevel().getBlockState(e.getPos()).getBlock() instanceof CadreBlock) e.setCanceled(true); });
        NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.event.server.ServerStoppingEvent e) -> Ordi.arreter());
        NeoForge.EVENT_BUS.addListener((ServerStoppedEvent e) -> { Veilleur.arreter(); Voisins.arreter(); Voyage.arreter(); Remise.vider(); Deplacement.arreter(); Miroir.vider(); Rendus.vider(); Horizon.vider(); Porte.oublier(); Magasin.vider(); Radio.vider(); Valeurs.vider(); Capteurs.vider(); Commandes.vider(); Rayon.vider(); Robot.vider(); BabyFoot.vider(); Paroles.vider(); Liaison.vider(); Cerveau.vider(); Tenue.vider(); Toile.vider(); Sceau.vider(); Internet.vider(); Programme.vider(); Etabli.vider(); Imprimante.vider(); Brasage.vider(); Automate.vider(); Nid.arreter(); });
        NeoForge.EVENT_BUS.addListener(Nexus::commandes);
        NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.event.entity.player.PlayerEvent.PlayerLoggedInEvent e) -> { if (!(e.getEntity() instanceof ServerPlayer j)) return; if (j.connection.hasChannel(Reseau.Pieces.T)) net.neoforged.neoforge.network.PacketDistributor.sendToPlayer(j, Univers.pourLeJeu(), Ensembles.pourLeJeu()); Rendus.accueillir(j); Horizon.accueillir(j); j.setTabListFooter(Component.literal("Nexus " + version() + (Univers.nom().isEmpty() ? "" : " · " + Univers.nom())).withColor(0xFF9A3D)); });
    }
    private static com.mojang.brigadier.builder.LiteralArgumentBuilder<net.minecraft.commands.CommandSourceStack> bloquer(String mot, boolean oui) { return Commands.literal(mot).then(Commands.argument("univers", com.mojang.brigadier.arguments.StringArgumentType.word()).executes(c -> dire(c.getSource(), Multivers.bloquer(com.mojang.brigadier.arguments.StringArgumentType.getString(c, "univers"), oui), "Fait"))); }
    private static int dire(net.minecraft.commands.CommandSourceStack s, String non, String oui) { if (non != null) s.sendFailure(Component.literal(non)); else s.sendSuccess(() -> Component.literal(oui), true); return non == null ? 1 : 0; }
    /** /credits : son solde · /credits payer <joueur> <n> · /credits donner (opérateur) */
    private static void commandes(RegisterCommandsEvent e) {
        // /ancien-sac [ici] : où est resté l'inventaire commun d'avant la 0.73 ; le prendre ici si l'univers qui l'a n'existe plus
        e.getDispatcher().register(Commands.literal("ancien-sac").executes(c -> dire(c.getSource(), null, Anciens.demander(c.getSource().getPlayerOrException(), false))).then(Commands.literal("ici").executes(c -> dire(c.getSource(), null, Anciens.demander(c.getSource().getPlayerOrException(), true)))));
        // /inventaire : où il est · /inventaire garder : le mien reste ici · /inventaire suivre
        e.getDispatcher().register(Commands.literal("inventaire").executes(c -> { var j = c.getSource().getPlayerOrException(); String t = Commun.ou(j.getUUID()); return dire(c.getSource(), null, t.isEmpty() ? "Ton inventaire est ici. Il te suit chez : " + Commun.suit() : t); }).then(Commands.literal("garder").executes(c -> dire(c.getSource(), null, Commun.garder(c.getSource().getPlayerOrException(), true)))).then(Commands.literal("suivre").executes(c -> dire(c.getSource(), null, Commun.garder(c.getSource().getPlayerOrException(), false)))));
        // /nexus recharger : relit le dossier de l'univers, sans rien redémarrer · /nexus piece <univers:nom> [n]
        e.getDispatcher().register(Commands.literal("nexus").requires(s -> s.hasPermission(2))
            .then(Commands.literal("recharger").executes(c -> {
                try { int n = Univers.charger(); Univers.envoyer(); nexus.pions.Accueil.recharger(c.getSource().getServer()); c.getSource().sendSuccess(() -> Component.literal("Univers « " + Univers.nom() + " » : " + n + " pièces"), true); return n; }
                catch (RuntimeException x) { c.getSource().sendFailure(Component.literal("Rien changé. " + x.getMessage())); return 0; }
            }))
            // /nexus tic : où il est, et les chemins · /nexus tic ouvrir|fermer · /nexus tic confiance <univers> oui|non
            .then(Echanges.commande())
            .then(Commands.literal("aurore").executes(c -> Horizon.lever(c.getSource().getServer()) ? 1 : 0))
            .then(Commands.literal("ordis").executes(c -> { String t = Ordi.etat(); c.getSource().sendSuccess(() -> Component.literal(t), false); return 1; })
                // seulement dans l'atelier du mod : tout allumer autour, tout faire travailler
                .then(Commands.literal("allumer").requires(s -> !net.neoforged.fml.loading.FMLEnvironment.production || System.getProperty("nexus.essai.voyage") != null).executes(c -> Ordi.allumerAutour(c.getSource().getLevel(), net.minecraft.core.BlockPos.containing(c.getSource().getPosition()))))
                .then(Commands.literal("taper").requires(s -> !net.neoforged.fml.loading.FMLEnvironment.production || System.getProperty("nexus.essai.voyage") != null).then(Commands.argument("texte", com.mojang.brigadier.arguments.StringArgumentType.greedyString()).executes(c -> { for (var m : Ordi.MARCHES) if (m.unite != null) Ordi.taper(m, com.mojang.brigadier.arguments.StringArgumentType.getString(c, "texte") + "\n"); return Ordi.MARCHES.size(); }))))
            .then(Commands.literal("tic").executes(c -> { String t = Nid.etat(); c.getSource().sendSuccess(() -> Component.literal(t), false); return 1; }))
            // seulement dans l'essai à deux serveurs : perdre les réponses
            .then(Commands.literal("essai").requires(s -> Boolean.getBoolean("nexus.essai.voyage") || System.getProperty("nexus.essai.voyage") != null).then(Commands.literal("perdre").executes(c -> { Voisins.perdreReponse = true; return 1; })).then(Commands.literal("nid").executes(c -> { String t = Nid.essai(); c.getSource().sendSuccess(() -> Component.literal(t), false); return 1; })).then(Commands.literal("balle").executes(c -> Nid.essaiBalle()))
                .then(Commands.literal("quelquun").executes(c -> { Nid.quelquun = null; return 1; }).then(Commands.argument("ou", net.minecraft.commands.arguments.coordinates.Vec3Argument.vec3()).executes(c -> { var v = net.minecraft.commands.arguments.coordinates.Vec3Argument.getVec3(c, "ou"); Nid.quelquun = new net.minecraft.world.phys.AABB(v.x - .3, v.y, v.z - .3, v.x + .3, v.y + 1.8, v.z + .3); return 1; }))).then(Commands.literal("toile").then(Commands.argument("ou", net.minecraft.commands.arguments.coordinates.BlockPosArgument.blockPos()).executes(c -> { String t = Toile.essai(c.getSource().getLevel(), net.minecraft.commands.arguments.coordinates.BlockPosArgument.getBlockPos(c, "ou"), null); c.getSource().sendSuccess(() -> net.minecraft.network.chat.Component.literal(t), false); return 1; })
                .then(Commands.argument("texto", com.mojang.brigadier.arguments.StringArgumentType.greedyString()).executes(c -> { String t = Toile.essai(c.getSource().getLevel(), net.minecraft.commands.arguments.coordinates.BlockPosArgument.getBlockPos(c, "ou"), com.mojang.brigadier.arguments.StringArgumentType.getString(c, "texto")); c.getSource().sendSuccess(() -> net.minecraft.network.chat.Component.literal(t), false); return 1; })))).then(Commands.literal("cable").then(Commands.argument("a", net.minecraft.commands.arguments.coordinates.BlockPosArgument.blockPos()).then(Commands.argument("b", net.minecraft.commands.arguments.coordinates.BlockPosArgument.blockPos()).executes(c -> { String non = Courant.de(c.getSource().getLevel()).relier(net.minecraft.commands.arguments.coordinates.BlockPosArgument.getBlockPos(c, "a"), net.minecraft.commands.arguments.coordinates.BlockPosArgument.getBlockPos(c, "b")); if (non != null) c.getSource().sendFailure(Component.literal(non)); return non == null ? 1 : 0; })))).then(Commands.literal("fermer").executes(c -> { int n = 0; for (var z : c.getSource().getLevel().getAllEntities()) if (z instanceof Porte p) { p.fermer(); n++; } return n; })).then(Commands.literal("normal").executes(c -> { Voisins.perdreReponse = false; return 1; })))
            // faire sortir quelqu'un de n'importe où, même du Néant sans tablette
            .then(Commands.literal("sortir").then(Commands.argument("joueur", EntityArgument.player()).executes(c -> {
                ServerPlayer j = EntityArgument.getPlayer(c, "joueur"); var l = j.server.overworld(); j.stopRiding();
                Acces.passer(j, new net.minecraft.world.level.portal.DimensionTransition(l, l.getSharedSpawnPos().getBottomCenter(), net.minecraft.world.phys.Vec3.ZERO, 0, 0, net.minecraft.world.level.portal.DimensionTransition.DO_NOTHING)); return 1;
            })))
            .then(Commands.literal("mob").then(Commands.argument("id", net.minecraft.commands.arguments.ResourceLocationArgument.id()).suggests((c, b) -> net.minecraft.commands.SharedSuggestionProvider.suggest(Univers.mobs(), b)).executes(c -> {
                String id = net.minecraft.commands.arguments.ResourceLocationArgument.getId(c, "id").toString(); if (!Univers.mobs().contains(id)) { c.getSource().sendFailure(Component.literal("Pas de mob « " + id + " » ici")); return 0; }
                Corps m = new Corps(Registre.CORPS.get(), c.getSource().getLevel()); m.devenir(id, Catalogue.bion(id).nom(), null); m.setPos(c.getSource().getPosition()); c.getSource().getLevel().addFreshEntity(m); return 1;
            })))
            // /nexus multivers ouvrir <nom> · fermer · liste · bloquer|debloquer <univers> (en secours : le vrai moyen est le sceau)
            .then(Commands.literal("multivers").requires(s -> s.hasPermission(3))
                .then(Commands.literal("ouvrir").then(Commands.argument("nom", com.mojang.brigadier.arguments.StringArgumentType.greedyString()).executes(c -> { var s = c.getSource(); String nom = com.mojang.brigadier.arguments.StringArgumentType.getString(c, "nom"); Thread.ofVirtual().start(() -> { String non = Multivers.ouvrir(s.getServer(), nom, false); s.getServer().execute(() -> dire(s, non, "Ouvert au multivers")); }); return 1; })))
                .then(Commands.literal("fermer").executes(c -> { Multivers.fermer(c.getSource().getServer()); return 1; }))
                .then(Commands.literal("visiteurs").executes(c -> { boolean oui = Multivers.visiteurs(c.getSource().getServer()), liste = c.getSource().getServer().getPlayerList().isUsingWhitelist(); c.getSource().sendSuccess(() -> Component.literal(!Multivers.ouvert() ? "Fermé au multivers" : oui || !liste ? "Qui passe une porte entre" : "Par une porte, seulement la liste blanche"), false); return oui || !liste ? 1 : 0; }).then(Commands.argument("oui", com.mojang.brigadier.arguments.BoolArgumentType.bool()).executes(c -> { boolean oui = com.mojang.brigadier.arguments.BoolArgumentType.getBool(c, "oui"); Multivers.visiteurs(c.getSource().getServer(), oui); c.getSource().sendSuccess(() -> Component.literal(oui ? "Qui passe une porte entre, même hors de la liste blanche" : "La liste blanche vaut aussi pour les portes"), true); return 1; })))
                .then(Commands.literal("liste").executes(c -> { var l = Multivers.liste(); c.getSource().sendSuccess(() -> Component.literal((Multivers.ouvert() ? "Ouvert, clé " + Multivers.publique() : "Fermé " + Multivers.mot()) + (l.isEmpty() ? "" : "\n" + String.join("\n", l))), false); return l.size(); }))
                .then(bloquer("bloquer", true)).then(bloquer("debloquer", false)))
            // /nexus envoyer entites <qui> <dimension> · /nexus envoyer bloc <x y z> <dimension>
            .then(Commands.literal("envoyer")
                .then(Commands.literal("entites").then(Commands.argument("qui", EntityArgument.entities()).then(Commands.argument("dimension", net.minecraft.commands.arguments.ResourceLocationArgument.id()).executes(c -> {
                    int n = 0; for (var x : EntityArgument.getEntities(c, "qui")) if (Envoi.envoyable(x)) { String non = Envoi.entite((net.minecraft.server.level.ServerLevel) x.level(), x, new Adresse("", net.minecraft.commands.arguments.ResourceLocationArgument.getId(c, "dimension").toString(), x.getX(), Adresse.SURFACE, x.getZ(), ""), Envoi.nom(c.getSource().getPlayer())); if (non != null) { c.getSource().sendFailure(Component.literal(non)); return n; } n++; }
                    int k = n; c.getSource().sendSuccess(() -> Component.literal(k + " envoyés"), true); return n;
                }))))
                .then(Commands.literal("bloc").then(Commands.argument("ou", net.minecraft.commands.arguments.coordinates.BlockPosArgument.blockPos()).then(Commands.argument("dimension", net.minecraft.commands.arguments.ResourceLocationArgument.id()).executes(c -> {
                    String non = Envoi.bloc(c.getSource().getLevel(), net.minecraft.commands.arguments.coordinates.BlockPosArgument.getLoadedBlockPos(c, "ou"), net.minecraft.commands.arguments.ResourceLocationArgument.getId(c, "dimension").toString(), c.getSource().getPlayer(), null); if (non != null) { c.getSource().sendFailure(Component.literal(non)); return 0; } c.getSource().sendSuccess(() -> Component.literal("Envoyé"), true); return 1;
                })))))
            // /nexus remise zone <x y z> <rayon> <dimension où va le reste> · liste · annuler <n°> · arreter
            .then(Commands.literal("remise").requires(s -> s.hasPermission(3))
                .then(Commands.literal("zone").then(Commands.argument("ou", net.minecraft.commands.arguments.coordinates.BlockPosArgument.blockPos()).then(Commands.argument("rayon", com.mojang.brigadier.arguments.IntegerArgumentType.integer(2, Remise.RAYON_MAX)).then(Commands.argument("dimension", net.minecraft.commands.arguments.ResourceLocationArgument.id()).executes(c -> {
                    String non = Remise.directe(c.getSource().getLevel(), net.minecraft.commands.arguments.coordinates.BlockPosArgument.getBlockPos(c, "ou"), com.mojang.brigadier.arguments.IntegerArgumentType.getInteger(c, "rayon"), net.minecraft.commands.arguments.ResourceLocationArgument.getId(c, "dimension").toString(), c.getSource().getPlayer()); if (non != null) { c.getSource().sendFailure(Component.literal(non)); return 0; } c.getSource().sendSuccess(() -> Component.literal("C'est parti"), true); return 1;
                })))))
                .then(Commands.literal("liste").executes(c -> { var l = Deplacement.faits(); StringBuilder b = new StringBuilder(l.isEmpty() ? "Rien à annuler" : "Annulables :"); for (var x : l) { b.append("\nn° ").append(x.n).append(" · ").append(x.par).append(" · ").append(x.titre).append(" · ").append(Acces.nom(x.a)).append(" ").append(x.centre.toShortString()); if (x.arrivee() != null) b.append(" → ").append(Univers.nomDe(Acces.nom(x.b))).append(" ").append(x.arrivee().getCenter().toShortString()); } c.getSource().sendSuccess(() -> Component.literal(b.toString()), false); return l.size(); }))
                .then(Commands.literal("arreter").executes(c -> { String non = Remise.arreterTout(); if (non != null) c.getSource().sendFailure(Component.literal(non)); else c.getSource().sendSuccess(() -> Component.literal("Arrêté"), true); return non == null ? 1 : 0; }))
                .then(Commands.literal("annuler").then(Commands.argument("numero", LongArgumentType.longArg(1)).executes(c -> { var s = c.getSource(); String non = Deplacement.annuler(LongArgumentType.getLong(c, "numero"), Envoi.nom(s.getPlayer()), m -> s.sendSuccess(() -> Component.literal(m), true)); if (non != null) { s.sendFailure(Component.literal(non)); return 0; } s.sendSuccess(() -> Component.literal("Ça revient…"), false); return 1; }))))
            // /nexus porte <simple|tablette|paire> <univers> <dimension> <x> <y> <z> : ouvre là où la commande est lancée
            .then(Commands.literal("porte").then(Commands.argument("sorte", com.mojang.brigadier.arguments.StringArgumentType.word()).then(Commands.argument("univers", com.mojang.brigadier.arguments.StringArgumentType.word()).then(Commands.argument("dimension", net.minecraft.commands.arguments.ResourceLocationArgument.id()).then(Commands.argument("ou", net.minecraft.commands.arguments.coordinates.Vec3Argument.vec3()).executes(c -> {
                var v = net.minecraft.commands.arguments.coordinates.Vec3Argument.getVec3(c, "ou"); String s = com.mojang.brigadier.arguments.StringArgumentType.getString(c, "sorte"), u = com.mojang.brigadier.arguments.StringArgumentType.getString(c, "univers");
                Adresse a = new Adresse(u.equals("ici") ? "" : u, net.minecraft.commands.arguments.ResourceLocationArgument.getId(c, "dimension").toString(), v.x, v.y, v.z, ""); boolean paire = s.equals("paire"); if (paire) s = Acces.TABLETTE; else if (!s.equals(Acces.SIMPLE) && !s.equals(Acces.TABLETTE)) s = Acces.SIMPLE;
                String non = Porte.refus(c.getSource().getLevel(), s, a); if (non != null) { c.getSource().sendFailure(Component.literal(non)); return 0; } if (paire) Porte.ouvrirPaire(c.getSource().getLevel(), c.getSource().getPosition(), c.getSource().getRotation().y, a); else Porte.ouvrir(c.getSource().getLevel(), c.getSource().getPosition(), c.getSource().getRotation().y, s, a); c.getSource().sendSuccess(() -> Component.literal("Porte ouverte"), false); return 1;
            }))))))
            // /nexus portail <pupitre> remplir|fermer · /nexus portail <pupitre> ouvrir <univers> <dimension> <x> <y> <z>
            .then(Commands.literal("portail").then(Commands.argument("pupitre", net.minecraft.commands.arguments.coordinates.BlockPosArgument.blockPos())
                .then(Commands.literal("remplir").executes(c -> { var p = net.minecraft.commands.arguments.coordinates.BlockPosArgument.getBlockPos(c, "pupitre"); var co = Courant.de(c.getSource().getLevel()); double k = co.remplir(c.getSource().getLevel(), co.pupitre(p) != null ? co.pupitre(p) : co.ici(p).stream().map(co::noeud).filter(n -> n.reserve() > 0).findFirst().orElse(co.noeud(p)), 1e9); c.getSource().sendSuccess(() -> Component.literal((int) k + " J"), false); return 1; }))
                .then(Commands.literal("fermer").executes(c -> { Portail.fermer(c.getSource().getLevel(), net.minecraft.commands.arguments.coordinates.BlockPosArgument.getBlockPos(c, "pupitre")); return 1; }))
                .then(Commands.literal("ouvrir").then(Commands.argument("univers", com.mojang.brigadier.arguments.StringArgumentType.word()).then(Commands.argument("dimension", net.minecraft.commands.arguments.ResourceLocationArgument.id()).then(Commands.argument("ou", net.minecraft.commands.arguments.coordinates.Vec3Argument.vec3()).executes(c -> {
                    var v = net.minecraft.commands.arguments.coordinates.Vec3Argument.getVec3(c, "ou"); String u = com.mojang.brigadier.arguments.StringArgumentType.getString(c, "univers");
                    String non = Portail.ouvrir(c.getSource().getLevel(), net.minecraft.commands.arguments.coordinates.BlockPosArgument.getBlockPos(c, "pupitre"), new Adresse(u.equals("ici") ? "" : u, net.minecraft.commands.arguments.ResourceLocationArgument.getId(c, "dimension").toString(), v.x, v.y, v.z, ""));
                    if (non != null) { c.getSource().sendFailure(Component.literal(non)); return 0; } c.getSource().sendSuccess(() -> Component.literal("Portail ouvert"), false); return 1;
                })))))))
            // /nexus ensemble <nom> [client] : posé là, son coin sur ce bloc ; client : au compte de qui vend son comptoir
            .then(Commands.literal("ensemble").requires(s -> s.hasPermission(2)).then(Commands.argument("id", net.minecraft.commands.arguments.ResourceLocationArgument.id()).suggests((c, b) -> net.minecraft.commands.SharedSuggestionProvider.suggest(Ensembles.tous().keySet(), b)).executes(c -> ensemble(c, null)).then(Commands.argument("client", net.minecraft.commands.arguments.UuidArgument.uuid()).executes(c -> ensemble(c, net.minecraft.commands.arguments.UuidArgument.getUuid(c, "client"))))))
            .then(Commands.literal("piece").then(Commands.argument("id", net.minecraft.commands.arguments.ResourceLocationArgument.id()).suggests((c, b) -> net.minecraft.commands.SharedSuggestionProvider.suggest(Catalogue.venues().keySet().stream().filter(x -> !Etabli.prototype(x)), b)).executes(c -> {
                String id = net.minecraft.commands.arguments.ResourceLocationArgument.getId(c, "id").toString();
                if (Catalogue.bion(id) == null || Etabli.prototype(id)) { c.getSource().sendFailure(Component.literal("Pas de pièce « " + id + " » ici")); return 0; }
                Registre.donner(c.getSource().getPlayerOrException(), CadreBE.objet(id)); return 1;
            }))));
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
    private static int ensemble(com.mojang.brigadier.context.CommandContext<net.minecraft.commands.CommandSourceStack> c, java.util.UUID client) {
        String id = net.minecraft.commands.arguments.ResourceLocationArgument.getId(c, "id").toString(); var d = Ensembles.tous().get(id); Ensemble e = d == null ? null : d.ensemble(); var s = c.getSource(); if (e == null) { s.sendFailure(Component.literal("Pas d'ensemble « " + id + " » ici")); return 0; }
        var l = s.getLevel(); var o = net.minecraft.core.BlockPos.containing(s.getPosition()); for (var b : e.blocs()) if (!l.isLoaded(o.offset(b.ou())) || !l.getBlockState(o.offset(b.ou())).canBeReplaced()) { s.sendFailure(Component.literal("Pas la place")); return 0; }
        if (!e.poser(l, o, x -> {})) return 0; for (var b : e.blocs()) if (l.getBlockEntity(o.offset(b.ou())) instanceof CadreBE k) { if (client != null) Comptoir.signer(k, client, "?"); else if (s.getPlayer() != null) Comptoir.signer(k, s.getPlayer()); } return 1;
    }
}
