package nexus;

import com.google.gson.*;
import java.util.*;
import net.minecraft.core.*;
import net.minecraft.gametest.framework.*;
import net.minecraft.server.level.*;
import net.minecraft.world.item.*;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.properties.*;
import net.minecraft.world.phys.*;
import net.neoforged.neoforge.gametest.*;

/** Les contrats du vaisseau : une vraie machine pour chacun, jugée du clic à la paie, et tout ce qui ne doit pas passer. */
@GameTestHolder("nexus")
@PrefixGameTestTemplate(false)
public class EssaisContrats {
    private static final BlockPos C = new BlockPos(7, 1, 4), P = C.below();
    private static final String VEILLE = "{'id':'essai:bion-lumiere-ambiante','c':[30,8,30],'rot':8}", RADAR = "{'id':'essai:bion-radar','c':[30,8,30],'rot':8}", LAMPE = "{'id':'face_rgb','c':[28,0,28],'rot':8}";

    private static Ensemble machine(String... pieces) { return Ensemble.lire(Ensemble.json(JsonParser.parseString(("{'blocs':[{'o':[0,0,0],'pieces':[{'id':'cubion','c':[28,0,28],'rot':8}" + (pieces.length > 0 ? "," : "") + String.join(",", pieces) + "]}]}").replace('\'', '"')).getAsJsonObject())); }
    private static void poser(GameTestHelper h, ServerPlayer j, ItemStack s, BlockPos p) {
        h.setBlock(p.below(), Blocks.STONE); j.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, s); BlockPos q = h.absolutePos(p.below()); var t = new BlockHitResult(Vec3.atCenterOf(q).add(0, .5, 0), Direction.UP, q, false); h.assertTrue(Ensemble.poser(j, s, t), "ne se pose pas"); j.getInventory().clearContent();
    }
    private static PlateauBE plateau(GameTestHelper h) { h.setBlock(P, Registre.PLATEAU.get().defaultBlockState().setValue(HorizontalDirectionalBlock.FACING, Direction.NORTH)); return h.getBlockEntity(P); }
    /** Il a livré tout ce qui vient avant, et il vient de prendre celui-là. */
    private static Contrats.Dossier choisir(ServerPlayer j, String id) { Contrats k = Contrats.de(j.server); var d = k.dossier(j.getUUID()); avant(d.faits, id); d.choix = id; if (k.choisi(j.getUUID()) == null) throw new GameTestAssertException(id + " n'est pas proposé"); return d; }
    private static void avant(Set<String> l, String id) { for (String a : Contrats.tous().get(id).apres()) { avant(l, a); l.add(a); } }

    /** Du clic à la paie : la machine part, le compte monte, le rayon s'ouvre, le plan reste. */
    private static void livrer(GameTestHelper h, String id, java.util.function.Consumer<ServerPlayer> monter) { livrer(h, id, false, monter); }
    private static void livrer(GameTestHelper h, String id, boolean pres, java.util.function.Consumer<ServerPlayer> monter) {
        ServerPlayer j = EssaisEnsemble.joueur(h); Contrats.Contrat c = Contrats.tous().get(id); var d = choisir(j, id); Banque b = Banque.de(j.server); long[] avant = {0}, du = {c.paie()}; monter.accept(j); PlateauBE p = plateau(h); if (pres) h.assertTrue(j.distanceToSqr(Vec3.atCenterOf(h.absolutePos(C))) < 16, "il est loin"); else j.setPos(j.getX(), j.getY() + 40, j.getZ());   // les joueurs des essais voisins ne partagent pas
        h.startSequence().thenExecuteAfter(30, () -> { avant[0] = b.solde(j.getUUID()); String tout = Map.of("presence", "lampe-presence", "courant", "coin-energie", "ranger", "aimant-a-fer", "mine", "petite-mine").getOrDefault(id, ""); if (!tout.isEmpty() && !pres) { d.achetes.add("essai:" + tout); du[0] = Math.min(c.paie(), Math.max(c.paie() / 2, EssaisEnsemble.def(tout).prix())); } p.clic(j); h.assertTrue(p.enCours(), id + " ne commence pas : " + p.mot); })
        .thenWaitUntil(() -> { if (!p.bon && !p.enCours() && !p.mot.isEmpty()) { System.out.println("[nexus] contrats raté " + id + " : " + p.mot + " " + Arrays.toString(p.notes)); h.fail(id + " : " + p.mot); } h.assertTrue(d.faits.contains(id), id + " : " + p.mot + " " + Arrays.toString(p.notes)); })
        .thenExecute(() -> {
            h.assertTrue(b.solde(j.getUUID()) - avant[0] == du[0], "payé " + (b.solde(j.getUUID()) - avant[0]) + " au lieu de " + du[0]); h.assertTrue(d.rayons.containsAll(c.ouvre()), "rayons " + d.rayons); h.assertTrue(d.choix.isEmpty(), "toujours pris"); h.assertTrue(Epreuve.machine(h.getLevel(), h.absolutePos(P)).isEmpty(), "elle est restée");
            h.assertTrue(j.getInventory().items.stream().anyMatch(s -> s.is(Registre.PLAN_ENSEMBLE.get()) && Ensemble.de(s).nom().equals(c.nom())), "pas de plan"); h.assertTrue(p.visiteur() == null && Epreuve.en(h.getLevel(), Vec3.atCenterOf(h.absolutePos(C))) == null, "l'épreuve dure encore"); partir(j);
        }).thenSucceed();
    }
    private static void partir(ServerPlayer j) { EssaisEnsemble.partir(j); }
    /** Celle-là ne doit pas passer, et le jeu dit pourquoi. */
    private static void rater(GameTestHelper h, String id, Ensemble e, String dit) {
        ServerPlayer j = EssaisEnsemble.joueur(h); var d = choisir(j, id); poser(h, j, e.objet(), C); if (dit.equals("elle éclaire") && id.equals("nuit")) { CadreBE b = h.getBlockEntity(C); b.basculerVers(b.poses().getFirst(), true); } PlateauBE p = plateau(h);
        h.startSequence().thenExecuteAfter(30, () -> { p.clic(j); h.assertTrue(p.enCours(), "ne commence pas : " + p.mot); }).thenWaitUntil(() -> h.assertFalse(p.enCours(), "encore")).thenExecute(() -> { h.assertTrue(!p.bon && p.mot.contains(dit), "il dit : " + p.mot); h.assertFalse(d.faits.contains(id), "livré"); h.assertFalse(Epreuve.machine(h.getLevel(), h.absolutePos(P)).isEmpty(), "il l'a prise"); partir(j); }).thenSucceed();
    }

    @GameTest(template = "vide", batch = "contrat1", timeoutTicks = 1500) public static void la_veilleuse(GameTestHelper h) { livrer(h, "nuit", j -> poser(h, j, machine(LAMPE, VEILLE).objet(), C)); }
    @GameTest(template = "vide", batch = "contrat1", timeoutTicks = 1500) public static void quelqu_un_vient(GameTestHelper h) { livrer(h, "presence", j -> poser(h, j, CadreBE.objet("=essai:lampe-presence"), C)); }
    @GameTest(template = "vide", batch = "contrat1", timeoutTicks = 1500) public static void la_porte_s_ouvre(GameTestHelper h) {
        livrer(h, "porte", j -> { poser(h, j, machine(RADAR).objet(), C); BlockPos p = C.east(); h.setBlock(p.below(), Blocks.STONE); h.setBlock(p, Blocks.IRON_DOOR.defaultBlockState()); h.setBlock(p.above(), Blocks.IRON_DOOR.defaultBlockState().setValue(DoorBlock.HALF, DoubleBlockHalf.UPPER)); });
    }
    @GameTest(template = "vide", batch = "contrat1", timeoutTicks = 1500) public static void il_gele(GameTestHelper h) { livrer(h, "givre", j -> poser(h, j, machine(LAMPE, "{'id':'essai:bion-air','c':[30,8,30],'rot':8,'r':'{seuil:0,sous:1b}'}").objet(), C)); }
    @GameTest(template = "vide", batch = "contrat2", timeoutTicks = 1500) public static void le_portier(GameTestHelper h) { livrer(h, "gardien", j -> poser(h, j, machine(RADAR, "{'id':'essai:bion-buzzer','c':[28,8,30],'rot':8}").objet(), C)); }
    @GameTest(template = "vide", batch = "contrat2", timeoutTicks = 1500) public static void cent_watts(GameTestHelper h) { livrer(h, "courant", j -> poser(h, j, CadreBE.objet("=essai:coin-energie"), C)); }
    @GameTest(template = "vide", batch = "contrat2", timeoutTicks = 2200) public static void rien_ne_traine(GameTestHelper h) { livrer(h, "ranger", j -> { /* le fer tombe parfois dans le chunk d'à côté, où rien ne bouge sans joueur */ for (int x = -8; x <= 8; x += 16) for (int z = -8; z <= 8; z += 16) { var k = new net.minecraft.world.level.ChunkPos(h.absolutePos(P).offset(x, 0, z)); h.getLevel().setChunkForced(k.x, k.z, true); } poser(h, j, CadreBE.objet("=essai:aimant-a-fer"), C); h.setBlock(C.south(), Blocks.CHEST); for (int x = -2; x <= 2; x++) for (int z = 1; z <= 3; z++) h.setBlock(P.offset(x, 0, -z), Blocks.STONE); }); }
    /** La nuit ET quelqu'un, avec trois fois rien : deux capteurs à l'envers dans un cubion (le jour OU personne), une torche de redstone qui dit le contraire, une lampe. */
    @GameTest(template = "vide", batch = "contrat2", timeoutTicks = 2200) public static void le_veilleur_de_nuit(GameTestHelper h) {
        livrer(h, "veilleur", j -> { poser(h, j, machine("{'id':'essai:bion-radar','c':[32,8,30],'rot':8,'r':'{seuil:0,sous:1b}'}", "{'id':'essai:bion-lumiere-ambiante','c':[28,8,30],'rot':8,'r':'{seuil:7,sous:0b}'}").objet(), C); h.setBlock(P.east(), Blocks.STONE); h.setBlock(C.east(), Blocks.REDSTONE_WIRE); h.setBlock(C.east(2), Blocks.STONE); h.setBlock(C.east(2).above(), Blocks.REDSTONE_TORCH); h.setBlock(C.east(2).above(2), Blocks.REDSTONE_LAMP); });
    }
    /** Comme quelqu'un le ferait : deux capteurs, une face, et dans l'écran d'un capteur « tous à la fois ». */
    @GameTest(template = "vide", batch = "contrat2", timeoutTicks = 2200) public static void le_veilleur_tous_a_la_fois(GameTestHelper h) {
        livrer(h, "veilleur", j -> { poser(h, j, machine(LAMPE, "{'id':'essai:bion-radar','c':[32,8,30],'rot':8}", "{'id':'essai:bion-lumiere-ambiante','c':[28,8,30],'rot':8}").objet(), C); CadreBE b = h.getBlockEntity(C); Posee r = b.poses().stream().filter(x -> x.pose.id().equals("essai:bion-radar")).findFirst().orElseThrow(); h.assertTrue(Valeurs.sources(b, r) == 2 && !Valeurs.tous(b, r), "sources : " + Valeurs.sources(b, r));
            Valeurs.tous(b, r, true); h.assertTrue(b.poses().stream().filter(Valeurs::source).allMatch(x -> x.reglage.getBoolean(Valeurs.TOUS)), "le geste n'arrive pas"); });
    }
    @GameTest(template = "grand", batch = "contrat3", timeoutTicks = 4500) public static void la_mine_tourne(GameTestHelper h) {
        livrer(h, "mine", j -> { poser(h, j, CadreBE.objet("=essai:petite-mine"), C); h.setBlock(C.south(), Blocks.CHEST); h.setBlock(C.north(), Blocks.COBBLESTONE); h.onEachTick(() -> { if (h.getTick() % 20 == 0 && h.getBlockState(C.north()).isAir()) h.setBlock(C.north(), Blocks.COBBLESTONE); }); });   // l'eau et la lave, en plus sage
    }

    @GameTest(template = "vide", batch = "contrat4", timeoutTicks = 1200) public static void toujours_allumee_ne_passe_pas(GameTestHelper h) { rater(h, "nuit", machine(LAMPE), "elle éclaire"); }
    @GameTest(template = "vide", batch = "contrat4", timeoutTicks = 1200) public static void eteinte_non_plus(GameTestHelper h) { rater(h, "nuit", machine(VEILLE), "elle est éteinte"); }
    @GameTest(template = "vide", batch = "contrat4", timeoutTicks = 1200) public static void un_capteur_qui_ne_touche_rien(GameTestHelper h) { rater(h, "nuit", Ensemble.lire(Ensemble.json(JsonParser.parseString(("{'blocs':[{'o':[0,0,0],'pieces':[" + LAMPE.replace("28,0,28", "8,0,8") + "," + VEILLE.replace("30,8,30", "40,0,40") + "]}]}").replace('\'', '"')).getAsJsonObject())), "relié à rien"); }
    /** Un clic avec une pièce en main la pose sur le plateau, il ne lance pas l'épreuve. */
    @GameTest(template = "vide", batch = "contrat5") public static void on_monte_dessus(GameTestHelper h) {
        ServerPlayer j = EssaisEnsemble.joueur(h); choisir(j, "nuit"); PlateauBE p = plateau(h); BlockPos q = h.absolutePos(P); j.setPos(q.getX() + .5, q.getY() + 1, q.getZ() - 1.5);
        for (ItemStack s : new ItemStack[]{CadreBE.objet("cubion"), new ItemStack(Items.CHEST), ItemStack.EMPTY}) { var m = net.minecraft.world.InteractionHand.MAIN_HAND; h.assertTrue(p.mot.isEmpty(), "il prend le clic d'avant " + s); j.setItemInHand(m, s); j.gameMode.useItemOn(j, h.getLevel(), j.getItemInHand(m), m, new BlockHitResult(Vec3.atCenterOf(q).add(0, .5, 0), Direction.UP, q, false)); }
        h.assertBlockPresent(Blocks.CHEST, C);
        h.assertTrue(p.mot.contains("Monte"), "main vide, il ne répond pas : " + p.mot); partir(j); h.succeed();
    }
    /** Un OU ne suffit pas quand il demande un ET. */
    @GameTest(template = "vide", batch = "contrat4", timeoutTicks = 2200) public static void l_un_ou_l_autre_ne_suffit_pas(GameTestHelper h) { rater(h, "veilleur", machine(LAMPE, "{'id':'essai:bion-radar','c':[32,8,30],'rot':8}", "{'id':'essai:bion-lumiere-ambiante','c':[28,8,30],'rot':8}"), "à la fois ?"); }
    /** Au réglage de départ, le bion air attend la chaleur : il le dit. */
    @GameTest(template = "vide", batch = "contrat4", timeoutTicks = 1200) public static void pas_regle_il_le_dit(GameTestHelper h) { rater(h, "givre", machine(LAMPE, "{'id':'essai:bion-air','c':[30,8,30],'rot':8}"), "pour le régler"); }
    /** Une foreuse sans rien pour la nourrir : c'est ça qu'il faut dire. Et la batterie du magasin arrive pleine. */
    @GameTest(template = "vide", batch = "contrat4", timeoutTicks = 600) public static void sans_courant_il_le_dit(GameTestHelper h) {
        ItemStack s = Magasin.livre("essai:batterie"); h.assertTrue(Monture.reglage(s).getInt("J") == Univers.role("essai:batterie").reserve()[0], "livrée vide"); h.assertTrue(ItemStack.isSameItemSameComponents(Magasin.livre("essai:bion-radar"), CadreBE.objet("essai:bion-radar")), "un radar n'a rien à charger");
        rater(h, "mine", machine("{'id':'essai:face-foreuse','c':[28,0,28],'rot':8}"), "pas de courant");
    }
    /** Tout ce qui sert dans une machine s'achète monté : sinon on ne peut qu'acheter la machine toute faite. */
    @GameTest(template = "vide", batch = "contrat5") public static void les_pieces_se_vendent_montees(GameTestHelper h) {
        List<String> non = new ArrayList<>(); for (var d : Ensembles.tous().values()) for (String k : d.ensemble().materiaux().keySet()) if (k.startsWith("essai:") && Catalogue.prix(k) < 1 && !non.contains(k)) non.add(k); h.assertTrue(non.isEmpty(), "pas à vendre : " + non); h.succeed();
    }

    @GameTest(template = "vide", batch = "contrat5") public static void ils_se_lisent(GameTestHelper h) {
        var l = Contrats.tous(); h.assertTrue(l.size() == 11, "contrats : " + l.keySet()); Set<String> faits = new HashSet<>(); Set<Famille> ouverts = EnumSet.of(Famille.LUMIERE, Famille.STRUCTURE, Famille.COMPOSANTS);
        for (int i = 0; i < 20 && faits.size() < l.size(); i++) for (var c : l.values()) if (faits.containsAll(c.apres())) { faits.add(c.id()); ouverts.addAll(c.ouvre()); } h.assertTrue(faits.size() == l.size(), "on ne va pas au bout : " + faits); h.assertTrue(ouverts.size() == Famille.values().length, "jamais ouverts : " + ouverts);
        String bon = "{'nom':'a','demande':'b','epreuve':[{'fait':['nuit'],'attend':['lumiere']}]}"; Contrats.lire("a", json(bon));
        for (String faux : List.of("{}", "{'nom':'a','demande':'b'}", bon.replace("nuit", "pluie"), bon.replace("lumiere", "beau"), bon.replace("'nom'", "'geste':'monter','nom'"), bon.replace("'nom'", "'ouvre':['rien'],'nom'"), bon.replace("'nom'", "'paie':-5,'nom'"), bon.replace("nuit", "objets:minecraft:stone:999"), bon.replace("lumiere", "coffre:beaucoup"))) { boolean non = false; try { Contrats.lire("a", json(faux)); } catch (IllegalStateException e) { non = true; } h.assertTrue(non, "accepté : " + faux); } h.succeed();
    }
    private static JsonObject json(String s) { return JsonParser.parseString(s.replace('\'', '"')).getAsJsonObject(); }

    /** À chaque contrat, le magasin vend déjà de quoi y répondre : la même machine que les essais du dessus. */
    @GameTest(template = "vide", batch = "contrat5") public static void on_peut_toujours_acheter_de_quoi_repondre(GameTestHelper h) {
        Map<String, List<String>> avec = new LinkedHashMap<>(); avec.put("presence", List.of("cubion", "face_rgb", "essai:bion-radar")); avec.put("porte", List.of("cubion", "essai:bion-radar")); avec.put("givre", List.of("cubion", "face_rgb", "essai:bion-air")); avec.put("gardien", List.of("cubion", "essai:bion-radar", "essai:bion-buzzer")); avec.put("courant", List.of("=essai:coin-energie")); avec.put("ranger", List.of("=essai:aimant-a-fer")); avec.put("veilleur", List.of("cubion", "essai:bion-radar", "essai:bion-lumiere-ambiante")); avec.put("mine", List.of("=essai:petite-mine")); avec.put("invention", List.of("essai:etabli")); avec.put("portail", List.of("=essai:portail-electrique"));
        StringBuilder t = new StringBuilder(); List<String> bloque = new ArrayList<>(); 
        for (var e : avec.entrySet()) { Set<String> f = new HashSet<>(); avant(f, e.getKey()); Set<Famille> non = EnumSet.allOf(Famille.class); non.removeAll(Set.of(Famille.LUMIERE, Famille.STRUCTURE, Famille.COMPOSANTS)); long gagne = Banque.DEPART; for (String a : f) { non.removeAll(Contrats.tous().get(a).ouvre()); gagne += Contrats.tous().get(a).paie(); } int prix = 0; for (String k : e.getValue()) { prix += Catalogue.prix(k); if (Contrats.ferme(non, k) instanceof Famille x) bloque.add(e.getKey() + " : " + k + " est au rayon " + x); } t.append("\n  ").append(e.getKey()).append(" coûte ").append(prix).append(", paie ").append(Contrats.tous().get(e.getKey()).paie()).append(", gagné avant ").append(gagne); }
        System.out.println("[nexus] contrats :" + t.toString().replace("\n", " |")); h.assertTrue(bloque.isEmpty(), "" + bloque); h.succeed();
    }

    @GameTest(template = "vide", batch = "contrat6") public static void un_rayon_ferme_ne_vend_pas(GameTestHelper h) {
        var tous = Contrats.tous(); var r = Contrats.regle(); ServerPlayer j = EssaisEnsemble.joueur(h); Contrats k = Contrats.de(j.server); var d = k.dossier(j.getUUID()); Banque.de(j.server).donner(j.getUUID(), 5000);
        try {
            Contrats.poser(new LinkedHashMap<>(tous), new Contrats.Regle(true, Set.of(Famille.LUMIERE, Famille.STRUCTURE, Famille.COMPOSANTS), Map.of(), 3, r.quand(), r.alors()));
            h.assertTrue(k.fermes(j).size() == 9, "fermés : " + k.fermes(j)); long s = Banque.de(j.server).solde(j.getUUID()); String non = Magasin.commander(j, Map.of("essai:bion-radar", 1), 8, 8); h.assertTrue(non != null && non.startsWith("Rayon fermé"), "il vend : " + non); h.assertTrue(Magasin.commander(j, Map.of("=essai:lampe-presence", 1), 8, 8) != null, "par un ensemble, ça passe"); h.assertTrue(Banque.de(j.server).solde(j.getUUID()) == s, "payé quand même"); h.assertTrue(Magasin.commander(j, Map.of("cubion", 1), 8, 8) == null, "un cubion ne se vend pas");
            k.livrer(j, tous.get("nuit"), 150, List.of()); h.assertTrue(Magasin.commander(j, Map.of("essai:bion-radar", 1), 8, 8) == null, "ouvert, il ne vend pas"); Contrats.ouvrirTout(j, true); h.assertTrue(k.fermes(j).isEmpty(), "tout ouvrir"); Contrats.ouvrirTout(j, false); h.assertTrue(k.fermes(j).size() == 8, "refermés : " + k.fermes(j)); j.setGameMode(GameType.CREATIVE); h.assertTrue(k.fermes(j).isEmpty(), "le créatif est bloqué"); j.setGameMode(GameType.SURVIVAL);
            Contrats.poser(new LinkedHashMap<>(tous), r); h.assertTrue(k.fermes(j).isEmpty(), "l'univers ne ferme rien, et pourtant");
            var autre = Contrats.lire(k.save(new net.minecraft.nbt.CompoundTag(), h.getLevel().registryAccess()), h.getLevel().registryAccess()).dossier(j.getUUID()); h.assertTrue(autre.faits.equals(d.faits) && autre.rayons.equals(d.rayons) && autre.livres == d.livres, "mal gardé");
        } finally { Contrats.poser(new LinkedHashMap<>(tous), r); Banque.de(j.server).commandes.removeIf(c -> c.a().equals(j.getUUID())); partir(j); } h.succeed();
    }
    @GameTest(template = "vide", batch = "contrat6") public static void qui_jouait_avant_garde_ses_rayons(GameTestHelper h) {
        ServerPlayer neuf = EssaisEnsemble.joueur(h), vieux = EssaisEnsemble.joueur(h); Contrats k = Contrats.de(neuf.server); Banque b = Banque.de(neuf.server); b.solde(neuf.getUUID()); b.donner(vieux.getUUID(), 40); var x = k.dossier(neuf.getUUID()); var y = k.dossier(vieux.getUUID()); Contrats.ancien(neuf.server, neuf.getUUID(), x); Contrats.ancien(vieux.server, vieux.getUUID(), y);
        h.assertTrue(x.rayons.isEmpty(), "le nouveau a déjà tout"); h.assertTrue(y.rayons.size() == Famille.values().length, "l'ancien perd des rayons"); partir(neuf); partir(vieux); h.succeed();
    }
    /** Autour du plateau, rien n'apparaît la nuit ; plus loin, dessous, ou sans la règle, tout est comme avant. */
    @GameTest(template = "vide", batch = "contrat6") public static void le_plateau_abrite(GameTestHelper h) {
        var tous = Contrats.tous(); var r = Contrats.regle(); plateau(h); var p = h.absolutePos(P); var l = h.getLevel();
        java.util.function.BiFunction<Integer, Integer, Boolean> nait = (x, y) -> { var m = net.minecraft.world.entity.EntityType.ZOMBIE.create(l); m.moveTo(p.getX() + x, p.getY() + y, p.getZ()); var e = new net.neoforged.neoforge.event.entity.living.MobSpawnEvent.PositionCheck(m, l, net.minecraft.world.entity.MobSpawnType.NATURAL, null); net.neoforged.neoforge.common.NeoForge.EVENT_BUS.post(e); return e.getResult() != net.neoforged.neoforge.event.entity.living.MobSpawnEvent.PositionCheck.Result.FAIL; };
        h.runAfterDelay(5, () -> { /* le plateau se déclare au tour d'après */
        try { h.assertTrue(nait.apply(5, 0), "sans la règle, il abrite quand même"); Contrats.poser(new LinkedHashMap<>(tous), new Contrats.Regle(false, Set.of(), Map.of(), 3, r.quand(), r.alors(), 24)); h.assertFalse(nait.apply(20, 0), "un monstre est né à vingt blocs"); h.assertTrue(nait.apply(20, -12), "les grottes sont vides"); h.assertTrue(nait.apply(4000, 0), "le monde entier est vide"); h.setBlock(P, Blocks.AIR); h.assertTrue(PlateauBE.poses(l).stream().noneMatch(p::equals), "parti, il abrite encore"); }
        finally { Contrats.poser(new LinkedHashMap<>(tous), r); } h.succeed(); });
    }
    /** Apparu dans un arbre, il a son colis sur le feuillage, à sa hauteur, pas au pied. */
    @GameTest(template = "vide", batch = "contrat5") public static void le_colis_se_pose_a_sa_hauteur(GameTestHelper h) {
        h.setBlock(new BlockPos(3, 0, 3), Blocks.STONE); BlockPos f = new BlockPos(3, 2, 3); h.setBlock(f, Blocks.OAK_LEAVES); h.assertTrue(Magasin.sol(h.getLevel(), h.absolutePos(f.above())).equals(h.absolutePos(f.above())), "pas sur l'arbre : " + Magasin.sol(h.getLevel(), h.absolutePos(f.above())) + " pour " + h.absolutePos(f.above()));
        h.succeed();   // une commande ordinaire, elle, va par terre : le plafond des essais empêche de le voir ici
    }
    /** « De ta main » et « Rallumer le passage » se jugent sur un geste, et ce qui est prêté existe vraiment. */
    @GameTest(template = "vide", batch = "contrat6") public static void juge_sur_un_geste(GameTestHelper h) {
        for (String id : List.of("invention", "portail")) { ServerPlayer j = EssaisEnsemble.joueur(h); var d = choisir(j, id); var c = Contrats.tous().get(id); Banque b = Banque.de(j.server); long avant = b.solde(j.getUUID()); Progres.fait(j, "aimanter"); h.assertFalse(d.faits.contains(id), "un autre geste suffit"); Progres.fait(j, c.geste()); h.assertTrue(d.faits.contains(id) && b.solde(j.getUUID()) - avant == c.paie(), id + " : " + d.faits); Progres.fait(j, c.geste()); h.assertTrue(b.solde(j.getUUID()) - avant == c.paie(), "payé deux fois"); partir(j); }
        for (var c : Contrats.tous().values()) for (String k : c.pret().keySet()) h.assertFalse(CadreBE.objet(k).isEmpty(), c.id() + " prête " + k + ", qui n'existe pas"); h.succeed();
    }
    /** « De ta main » : un kit fini ne suffit pas, un bion dessiné oui, et seulement quand son dernier connecteur est monté. */
    @GameTest(template = "vide", batch = "contrat6") public static void un_kit_n_est_pas_une_invention(GameTestHelper h) {
        ServerPlayer j = EssaisEnsemble.joueur(h); var d = choisir(j, "invention"); d.choix = "invention"; ItemStack kit = CadreBE.objet("essai:bion-64"); int n = Catalogue.bion("essai:bion-64").connecteurs().size(); int[] m = new int[n]; Arrays.fill(m, Monture.TOUT); m[0] &= ~1024; Monture.noter(kit, mon(m)); j.setGameMode(GameType.CREATIVE);
        j.getInventory().clearContent(); j.getInventory().selected = 0; j.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, kit); String non = Monture.un(j, kit, Catalogue.bion("essai:bion-64"), 0, 10, true); h.assertTrue(non == null && !Monture.reglage(kit).contains("mon"), "le kit ne se finit pas : " + non); h.assertFalse(d.faits.contains("invention"), "un kit suffit");
        Plan p = Plan.neuf(48); p.nom = "Invention " + h.absolutePos(P).asLong(); p.couleurs[2] = (int) (h.getLevel().getGameTime() & 0xFFFFFF) ^ 0x5A5A5A; h.assertTrue(p.ajouter("xiao_s3"), "puce"); h.assertFalse(Programme.agit(p), "inerte, et il agit"); p.blocs.add(new Plan.Bloc(Programme.Sorte.CONTACT, 0, 0, 0, List.of())); h.assertFalse(Programme.agit(p), "un départ seul n'est rien"); p.blocs.clear(); p.blocs.add(new Plan.Bloc(Programme.Sorte.CONTACT, 0, 0, 0, List.of(1))); p.blocs.add(new Plan.Bloc(Programme.Sorte.SIGNAL, 20, 0, 0, List.of())); h.assertTrue(Programme.agit(p), "il réagit, et on ne le voit pas"); non = Etabli.fabriquer(j, p, 1); h.assertTrue(non == null, "pas fabriqué : " + non); ItemStack s = j.getInventory().items.stream().filter(x -> Monture.compte(x)[1] == 6).findFirst().orElse(ItemStack.EMPTY); h.assertFalse(s.isEmpty(), "pas de bion");
        h.assertFalse(d.faits.contains("invention"), "dessiné, pas monté, et livré"); var b = Catalogue.bion(((BionItem) s.getItem()).id(s)); Arrays.fill(m = new int[6], Monture.TOUT); m[3] &= ~1024; Monture.noter(s, mon(m)); non = Monture.un(j, s, b, 3, 10, true); h.assertTrue(non == null && d.faits.contains("invention"), "fini, pas livré : " + non + " " + d.faits); partir(j); h.succeed();
    }
    /** À l'établi, un clic commande tout ce qui manque au bion dessiné, visserie comprise ; ce qu'on a déjà n'est pas racheté. */
    @GameTest(template = "vide", batch = "contrat6") public static void l_etabli_commande_ce_qui_manque(GameTestHelper h) {
        ServerPlayer j = EssaisEnsemble.joueur(h); j.setGameMode(GameType.SURVIVAL); j.getInventory().clearContent(); Banque q = Banque.de(j.server); q.donner(j.getUUID(), 1000); Contrats.de(j.server).dossier(j.getUUID()).rayons.addAll(EnumSet.allOf(Famille.class));
        Plan p = Plan.neuf(48); h.assertTrue(p.ajouter("xiao_s3") && p.ajouter("buzzer"), "pièces"); int c = (int) p.connecteurs().stream().filter(Connecteur::plaque).count(); h.assertTrue(c > 0, "pas de connecteur");
        String non = Etabli.commander(j, p, 1); h.assertTrue("Il faut un magasin à côté".equals(non), "sans magasin : " + non); h.getLevel().setBlockAndUpdate(j.blockPosition().above(4), Registre.MAGASIN.get().defaultBlockState());
        j.getInventory().add(new ItemStack(Registre.PIECES.get("vis_m2").get(), 3)); j.getInventory().add(new ItemStack(Registre.PIECES.get("buzzer").get())); non = Etabli.commander(j, p, 1); h.assertTrue(non == null, "refusé : " + non);
        var m = q.commandes.stream().filter(x -> x.a().equals(j.getUUID())).findFirst().orElseThrow().panier(); h.assertTrue(m.equals(Map.of("xiao_s3", 1, "coque", m.get("coque"), "connecteur", c, "aimant_5", 4 * c, "vis_m2", 4 * c - 3)), "panier : " + m);
        h.assertTrue("C'est déjà en route".equals(Etabli.commander(j, p, 1)), "deux fois la même"); q.commandes.removeIf(x -> x.a().equals(j.getUUID())); m.forEach((k, v) -> j.getInventory().add(new ItemStack(Registre.PIECES.get(k).get(), v)));
        non = Etabli.commander(j, p, 1); h.assertTrue("Il ne manque rien".equals(non), "il en veut encore : " + non); non = Etabli.fabriquer(j, p, 1); h.assertTrue(non == null, "pas fabriqué : " + non); partir(j); h.succeed();
    }
    private static net.minecraft.nbt.CompoundTag mon(int[] m) { var r = new net.minecraft.nbt.CompoundTag(); r.putIntArray("mon", m); return r; }
    /** Un colis ne se pose pas sur un feuillage plus haut que lui : le deuxième venu, apparu sous un sapin, ne pouvait pas prendre le sien. */
    @GameTest(template = "vide", batch = "contrat6") public static void colis_sous_les_arbres(GameTestHelper h) {
        BlockPos p = new BlockPos(4, 1, 4); h.setBlock(p.below(), Blocks.STONE); for (int y = 3; y < 5; y++) h.setBlock(p.atY(y), Blocks.SPRUCE_LEAVES); BlockPos v = h.absolutePos(p);
        for (int d = 0; d < 3; d++) h.assertTrue(Magasin.sol(h.getLevel(), v.above(d)).equals(v), "de " + d + " plus haut, il se pose en " + Magasin.sol(h.getLevel(), v.above(d)).subtract(v)); h.succeed();
    }
    @GameTest(template = "vide", batch = "contrat6") public static void a_deux_on_partage(GameTestHelper h) {
        ServerPlayer a = EssaisEnsemble.joueur(h), b = EssaisEnsemble.joueur(h); Contrats k = Contrats.de(a.server); Banque q = Banque.de(a.server); long x = q.solde(a.getUUID()), y = q.solde(b.getUUID()); var c = Contrats.tous().get("nuit"); k.dossier(b.getUUID()).choix = "nuit"; k.livrer(a, c, c.paie(), List.of(b));
        h.assertTrue(q.solde(a.getUUID()) - x + q.solde(b.getUUID()) - y == c.paie(), "la paie n'est pas partagée"); h.assertTrue(k.dossier(b.getUUID()).rayons.contains(Famille.CAPTEURS) && k.dossier(b.getUUID()).faits.contains("nuit") && k.dossier(b.getUUID()).choix.isEmpty(), "l'autre n'a rien");
        // chacun la sienne, en même temps : la deuxième compte aussi, mais une seule fois
        h.assertTrue(k.attend(b.getUUID(), c) && !k.attend(a.getUUID(), c), "la machine de l'autre, déjà à l'épreuve, repart sans rien"); k.livrer(b, c, c.paie(), List.of(a)); h.assertTrue(!k.attend(b.getUUID(), c), "payée deux fois");
        for (String g : List.of("invention", "portail")) {   // un geste aussi se partage : sinon celui qui aide reste derrière, au bout de l'heure
            var d = choisir(a, g); k.dossier(b.getUUID()).faits.addAll(d.faits); long u = q.solde(a.getUUID()), v = q.solde(b.getUUID()); int n = Contrats.tous().get(g).paie(); a.moveTo(b.position()); Progres.fait(a, Contrats.tous().get(g).geste());
            h.assertTrue(q.solde(a.getUUID()) - u == n / 2 && q.solde(b.getUUID()) - v == n / 2 && k.dossier(b.getUUID()).faits.contains(g), g + " : pas partagé"); }
        partir(a); partir(b); h.succeed();
    }
    /** Mille demandes tirées : toujours les mêmes pour les mêmes nombres, jamais une qui se contredit ni une qu'une machine inerte contente. */
    @GameTest(template = "vide", batch = "contrat6") public static void sans_fin(GameTestHelper h) {
        Random r = new Random(4); Set<String> mots = new TreeSet<>();
        for (int n = 0; n < 1000; n++) { UUID u = new UUID(r.nextLong(), r.nextLong()); var c = Contrats.tirer(u, n % 40, n % 12); h.assertTrue(c.equals(Contrats.tirer(u, n % 40, n % 12)), "elle change"); mots.add(c.demande()); Map<Set<String>, String> vu = new HashMap<>(); Set<String> attend = new HashSet<>(); for (var k : c.cas()) { String a = k.attend().getFirst(), v = vu.put(Set.copyOf(k.fait()), a); h.assertTrue(v == null || v.equals(a), c.demande() + " se contredit"); attend.add(a); } h.assertTrue(attend.size() == 2, "toujours pareil : " + c.demande()); h.assertTrue(c.paie() > 100, "paie " + c.paie()); }
        for (int n = 0; n < 200; n++) { var c = Contrats.tous().get(n % 2 == 0 ? "gardien" : "veilleur"); var l = Epreuve.melanger(c.cas(), c.tours(), r); h.assertTrue(l.size() >= c.tours() && l.containsAll(c.cas()), "il manque un cas"); for (int i = 1; i < l.size(); i++) h.assertTrue(l.get(i) != l.get(i - 1), "deux fois de suite"); if (n % 2 == 0) h.assertTrue(l.getFirst().attend().contains("!son"), "il commence par le bruit"); }
        System.out.println("[nexus] sans fin : " + mots.size() + " demandes, dont " + mots.stream().skip(3).limit(4).toList()); h.assertTrue(mots.size() > 60, "que " + mots.size()); h.succeed();
    }
    /** Ce qui est monté à côté n'est pas emporté, et un vrai joueur tout près ne trompe pas le radar. */
    @GameTest(template = "vide", batch = "contrat7", timeoutTicks = 1500) public static void ce_qui_est_a_cote_reste(GameTestHelper h) {
        BlockPos loin = C.east(4); livrer(h, "presence", true, j -> { poser(h, j, machine(LAMPE).objet(), loin); poser(h, j, CadreBE.objet("=essai:lampe-presence"), C); h.onEachTick(() -> { if (!(h.getLevel().getBlockEntity(h.absolutePos(loin)) instanceof CadreBE b) || b.vide()) h.fail("la voisine est partie"); }); });
    }
    @GameTest(template = "vide", batch = "contrat5", timeoutTicks = 200) public static void vide_il_refuse(GameTestHelper h) {
        ServerPlayer j = EssaisEnsemble.joueur(h); choisir(j, "nuit"); PlateauBE p = plateau(h); p.clic(j); h.assertTrue(!p.enCours() && !p.bon && p.mot.contains("Monte"), p.mot); h.setBlock(P, Blocks.AIR); h.assertTrue(Epreuve.en(h.getLevel(), Vec3.atCenterOf(h.absolutePos(C))) == null, "il reste une épreuve"); partir(j); h.succeed();
    }
}
