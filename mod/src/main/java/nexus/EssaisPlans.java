package nexus;

import com.google.gson.*;
import java.util.*;
import net.minecraft.core.*;
import net.minecraft.gametest.framework.*;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.*;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.gameevent.GameEvent;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.*;
import nexus.Programme.Sorte;

/** Les vérifications des bions inventés : le plan, ce qui tient, le comportement, l'établi. */
@GameTestHolder("nexus")
@PrefixGameTestTemplate(false)
public class EssaisPlans {
    private static final BlockPos P = new BlockPos(2, 1, 2); private static final int NORD = Rot.de(Direction.NORTH);
    private static Pose tapis() { return new Pose("essai:etabli", 24, 0, 24, NORD); }
    private static Plan.Bloc b(Sorte s, int p, Integer... vers) { return new Plan.Bloc(s, p, 0, 0, List.of(vers)); }
    private static Plan plan(int mm, String nom, String... c) { Plan p = Plan.neuf(mm); p.nom = nom; for (String s : c) if (!p.ajouter(s)) throw new GameTestAssertException(s + " n'entre pas dans " + mm); return p; }
    private static Plan avec(Plan p, Plan.Bloc... l) { p.blocs.addAll(List.of(l)); return p; }
    private static Plan micro() { return avec(plan(48, "Bion micro refait", "xiao_s3", "micro", "aimant", "pogo"), b(Sorte.SON, 0, 1), b(Sorte.SIGNAL, 20)); }
    private static Posee poser(GameTestHelper h, BlockPos ou, String id, int x, int y, int z) { if (!(h.getLevel().getBlockEntity(h.absolutePos(ou)) instanceof CadreBE)) h.setBlock(ou, Registre.CADRE.get()); CadreBE c = h.getBlockEntity(ou); Pose p = new Pose(id, x, y, z, NORD); h.assertTrue(c.ajouter(p), id + " ne se pose pas"); return c.trouver(p); }
    private static ServerPlayer joueur(GameTestHelper h) { ServerPlayer j = h.makeMockServerPlayerInLevel(); j.setGameMode(GameType.SURVIVAL); j.getInventory().clearContent(); Vec3 v = h.absoluteVec(Vec3.atBottomCenterOf(P.north())); j.setPos(v.x, v.y, v.z); return j; }
    private static void partir(ServerPlayer j) { j.server.getPlayerList().remove(j); }
    private static boolean refuse(Runnable r) { try { r.run(); return false; } catch (IllegalStateException e) { return true; } }
    private static boolean dit(Plan p, String s) { return p.soucis().stream().anyMatch(x -> x.bloque() && x.texte().contains(s)); }

    @GameTest(template = "vide") public static void un_plan_se_relit_pareil_et_un_faux_est_refuse(GameTestHelper h) {
        Plan p = micro(); byte[] z = p.emballer(); Plan q = Plan.deballer(z); h.assertTrue(q != null && q.json().equals(p.json()) && Arrays.equals(q.emballer(), z) && z.length < 2000, "aller-retour : " + z.length); System.out.println("[nexus] un plan pèse " + z.length + " octets");
        h.assertTrue(Plan.deballer(new byte[]{1, 2, 3}) == null && Plan.deballer(new byte[0]) == null && Plan.deballer(new byte[20000]) == null, "du bruit est lu");
        var s = new java.io.ByteArrayOutputStream(); try (var d = new java.util.zip.DeflaterOutputStream(s)) { d.write(new byte[4_000_000]); } catch (java.io.IOException e) { h.fail("" + e); } h.assertTrue(s.size() < Plan.OCTETS_MAX && Plan.deballer(s.toByteArray()) == null, "une bombe est lue");
        for (String faux : List.of("{\"mm\":50}", "{\"plan\":2}", "{\"forme\":[]}", "{\"couleurs\":[\"rouge\"]}", "{\"composants\":[{\"id\":\"coque\",\"ou\":[0,0,0],\"rot\":0}]}", "{\"composants\":[{\"id\":\"micro\",\"ou\":[0,0,0],\"rot\":99}]}", "{\"composants\":[{\"id\":\"micro\",\"ou\":[99999,0,0],\"rot\":0}]}", "{\"comportement\":[{\"fait\":\"exploser\"}]}", "{\"comportement\":[{\"fait\":\"signal\",\"p\":999999}]}", "{\"comportement\":[{\"fait\":\"signal\",\"vers\":[7]}]}", "{\"comportement\":[{\"fait\":\"son\",\"vers\":[0]}]}", "{\"montage\":{\"prises\":[{\"type\":\"x\"}]}}")) {
            JsonObject o = p.json(); JsonParser.parseString(faux).getAsJsonObject().entrySet().forEach(e -> o.add(e.getKey(), e.getValue())); h.assertTrue(refuse(() -> Plan.lire(o)), "accepté : " + faux); }
        JsonObject o = p.json(); o.addProperty("nom", "§kPirate\n\u0007  !"); o.addProperty("op", true); Plan r = Plan.lire(o); h.assertTrue(r.nom.equals("kPirate !") && !r.json().has("op"), "nom : " + r.nom); h.succeed();
    }
    @GameTest(template = "vide") public static void ca_tient_ou_ca_se_voit(GameTestHelper h) {
        h.assertTrue(Plan.neuf(16).ranger("xiao_s3") == null, "un XIAO dans 16 mm"); h.assertTrue(plan(32, "x", "xiao_s3", "gyro").soucis().stream().noneMatch(Plan.Souci::bloque), "XIAO et gyroscope dans 32 mm"); h.assertTrue(Plan.neuf(32).ranger("micro") == null, "un micro de 36 mm dans 32"); h.assertTrue(Plan.neuf(64).ranger("nfc") != null && Plan.neuf(48).ranger("nfc") == null, "le lecteur NFC veut 64 mm");
        Plan p = micro(); h.assertTrue(p.soucis().stream().noneMatch(Plan.Souci::bloque), "le bion micro : " + p.soucis()); var c = p.composants.get(1); p.composants.set(1, new Plan.Compo("micro", c.x() + 30, c.y(), c.z(), c.rot())); h.assertTrue(dit(p, "dépasse"), "un micro qui dépasse"); p.composants.set(1, new Plan.Compo("micro", p.composants.get(0).x(), p.composants.get(0).y(), p.composants.get(0).z(), c.rot())); h.assertTrue(dit(p, "touche"), "deux composants au même endroit"); p.composants.set(1, new Plan.Compo("micro", 0, 20, 5, c.rot())); h.assertTrue(dit(p, "mord"), "dans la paroi");
        Plan b = plan(32, "b", "xiao_c3", "bouton"); h.assertFalse(dit(b, "enfermé"), "le bouton est à fleur"); var k = b.composants.get(1); b.composants.set(1, new Plan.Compo("bouton", 13, 14, 13, k.rot())); b.remplir(0, 1); h.assertTrue(dit(b, "enfermé"), "un bouton enfermé : " + b.soucis());
        h.assertTrue(dit(avec(plan(48, "m", "xiao_s3"), b(Sorte.SON, 0)), "demande : Micro"), "un bruit sans micro"); h.assertTrue(dit(avec(plan(48, "m", "micro"), b(Sorte.SON, 0)), "demande : une puce"), "sans puce");
        h.assertTrue(dit(avec(plan(32, "l", "xiao_c3", "bouton", "led_rgb"), b(Sorte.BOUTON, 0, 1), b(Sorte.LUMIERE, 5, 2), b(Sorte.ETEINDRE, 0, 1)), "Boucle"), "une boucle sans attente"); h.assertFalse(dit(avec(plan(32, "l", "xiao_c3", "bouton", "led_rgb"), b(Sorte.BOUTON, 0, 1), b(Sorte.LUMIERE, 5, 2), b(Sorte.ATTENDRE, 10, 1)), "Boucle"), "une boucle avec attente");
        Plan v = Plan.neuf(32); Arrays.fill(v.forme, (byte) 0); h.assertTrue(dit(v, "coque"), "rien du tout"); for (int i = 0; i < Plan.CASES; i++) v.forme[i] = (byte) ((i ^ i >> 4 ^ i >> 8) & 1); h.assertTrue(dit(v, "détaillée"), "un damier"); h.succeed();
    }
    @GameTest(template = "vide") public static void la_piece_a_la_bonne_forme(GameTestHelper h) {
        JsonArray l = Plan.neuf(64).piece().getAsJsonArray("boites"); h.assertTrue(l.size() == 1, "une boîte fermée unie : " + l.size() + " morceaux"); JsonObject m = micro().piece(); h.assertTrue(m.getAsJsonArray("boites").size() < 40, "bion micro : " + m.getAsJsonArray("boites").size()); System.out.println("[nexus] bion micro refait : " + m.getAsJsonArray("boites").size() + " boîtes, " + micro().grammes() + " g, " + micro().prix() + " cr");
        // creusé à moitié : il ne prend plus que la place qu'il a
        Plan p = Plan.neuf(128); p.remplir(1, 3); for (int y = 4; y < 16; y++) for (int z = 0; z < 16; z++) for (int x = 0; x < 16; x++) p.forme[Plan.i(x, y, z)] = 0; var d = Univers.def("essai:plat", objet(p)); h.assertTrue(d.bion().taille().equals(List.of(128, 32, 128)) && Arrays.equals(d.bion().cases(), new int[]{8, 2, 8}), "taille " + d.bion().taille());
        // un trou jusqu'au composant : on le voit ; sa coque pèse moins
        Plan t = plan(48, "t", "xiao_s3"); int avant = t.piece().getAsJsonArray("boites").size(); double g = t.plastique(); for (int y = 1; y < 15; y++) for (int x = 1; x < 15; x++) t.forme[Plan.i(x, y, 0)] = 0; h.assertTrue(t.piece().getAsJsonArray("boites").size() > avant + 3 && t.plastique() < g, "le XIAO ne se voit pas par le trou"); h.assertTrue(t.stl().length > 84 && (t.stl().length - 84) % 50 == 0, "stl"); h.succeed();
    }
    private static JsonObject objet(Plan p) { JsonObject o = new JsonObject(); o.add("plan", p.json()); return o; }

    // --- le comportement ---------------------------------------------------------------------------------------------------------------------
    @GameTest(template = "vide", batch = "plan1") public static void le_bion_micro_refait_marche_comme_l_ancien(GameTestHelper h) {
        String k = Plans.inscrire(micro(), false); h.assertTrue(k.startsWith("essai:plan-") && Catalogue.bion(k).nom().equals("Bion micro refait") && k.equals(Plans.inscrire(micro(), false)), k); h.assertTrue(Nid.puce(k).puce() && Nid.puce(k).son() && Nid.puce(k).radio(), "sa puce, pour Tic");
        poser(h, P, "cubion", 28, 0, 28); Posee n = poser(h, P, k, 28, 0, 28); CadreBE c = h.getBlockEntity(P); h.setBlock(P.south(2), Registre.CADRE.get()); CadreBE v = h.getBlockEntity(P.south(2)); v.ajouter(new Pose("cubion", 28, 0, 28, NORD)); v.ajouter(new Pose("bion_micro", 28, 0, 28, NORD));
        h.startSequence().thenExecuteAfter(5, () -> { h.assertFalse(c.actif() || v.actif(), "déjà allumé"); h.getLevel().gameEvent(null, GameEvent.BLOCK_PLACE, h.absolutePos(P.above(2))); })
        .thenExecuteAfter(3, () -> { h.assertTrue(v.actif(), "le vrai n'entend pas"); h.assertTrue(c.actif() && c.poses().get(0).on, "le refait n'allume pas son cubion"); h.assertTrue(h.getBlockState(P).getValue(CadreBlock.ACTIF), "pas de redstone"); })
        .thenExecuteAfter(55, () -> { h.assertFalse(c.actif(), "2 s passées, encore allumé"); h.assertTrue(n.reglage.isEmpty(), "il a gardé quelque chose"); }).thenSucceed();
    }
    @GameTest(template = "vide", batch = "plan2") public static void compter_attendre_allumer_et_se_souvenir(GameTestHelper h) {
        Plan p = avec(plan(32, "Compte", "xiao_c3", "bouton", "led_rgb"), b(Sorte.BOUTON, 0, 1), b(Sorte.COMPTER, 3, 2), b(Sorte.ATTENDRE, 10, 3), b(Sorte.LUMIERE, 0)); h.assertTrue(Plan.refus(p) == null, "" + Plan.refus(p)); String k = Plans.inscrire(p, false); h.assertTrue(Catalogue.bion(k).bouton(), "on ne peut pas appuyer");
        Posee n = poser(h, P, k, 28, 0, 28); CadreBE c = h.getBlockEntity(P); Runnable clic = () -> Programme.evenement(c, n, Sorte.BOUTON, 0); CadreBE[] d = {null};
        h.startSequence().thenExecute(clic).thenExecuteAfter(2, clic).thenExecuteAfter(30, () -> { h.assertFalse(n.brille(), "allumé après deux"); clic.run(); })
        .thenExecuteAfter(4, () -> { // il attend : on range le bloc comme si le monde se fermait, puis on le relit
            h.assertFalse(n.brille(), "sans attendre"); var r = h.getLevel().registryAccess(); CompoundTag t = c.saveWithoutMetadata(r); Programme.endormir(); h.setBlock(P, Blocks.AIR); h.setBlock(P, Registre.CADRE.get()); d[0] = h.getBlockEntity(P); d[0].loadWithComponents(t, r); d[0].onLoad(); })
        .thenExecuteAfter(24, () -> { Posee q = d[0].trouver(n.pose); h.assertTrue(q.brille() && !q.on, "l'attente est perdue"); h.assertTrue(h.getBlockState(P).getValue(CadreBlock.LUMIERE) == 10 && !h.getBlockState(P).getValue(CadreBlock.ACTIF), "la lumière du bloc : " + h.getBlockState(P)); ItemStack s = d[0].tout().get(0); h.assertTrue(ItemStack.isSameItemSameComponents(s, CadreBE.objet(k)), "repris, il n'est plus neuf : " + s.getComponentsPatch()); }).thenSucceed();
    }
    @GameTest(template = "vide", batch = "plan3", timeoutTicks = 200) public static void rien_ne_s_emballe(GameTestHelper h) {
        // des milliers de pas demandés d'un coup, une boucle au plus court, deux bions qui se rallument l'un l'autre par radio
        Plan p = plan(64, "Fou", "xiao_c3", "bouton", "led_rgb", "radio_rx", "radio_tx"); avec(p, b(Sorte.BOUTON, 0, 2), b(Sorte.RECOIT, 7, 2)); for (int i = 2; i < 10; i++) p.blocs.add(b(Sorte.ATTENDRE, 1, 2, 3, 4, 5, 6, 7, 8, 9)); p.blocs.set(9, b(Sorte.ATTENDRE, 1, 2, 3, 4, 5, 6, 10)); p.blocs.add(b(Sorte.EMETTRE, 7, 11)); p.blocs.add(b(Sorte.LUMIERE, 1)); h.assertTrue(Plan.refus(p) == null, "" + Plan.refus(p)); String k = Plans.inscrire(p, false);
        List<Posee> l = new ArrayList<>(); for (int x = 0; x < 5; x++) for (int z = 0; z < 5; z++) for (int i = 0; i < 16; i++) l.add(poser(h, new BlockPos(x, 1, z), k, (i & 3) * 16, 0, (i >> 2) * 16)); CadreBE c = h.getBlockEntity(new BlockPos(0, 1, 0)); long[] t = new long[2];
        h.startSequence().thenExecuteAfter(2, () -> { for (Posee x : c.poses()) Programme.evenement(c, x, Sorte.BOUTON, 0); }).thenExecuteAfter(40, () -> t[0] = System.nanoTime()).thenExecuteFor(40, () -> { long a = System.nanoTime(); Programme.tour(h.getLevel().getServer()); t[1] = Math.max(t[1], System.nanoTime() - a); })
        .thenExecute(() -> { int pas = l.stream().mapToInt(x -> x.pas).max().orElse(0); h.assertTrue(pas <= Programme.PAS_PAR_SECONDE + 1 && l.stream().filter(x -> x.seconde > 0).count() > 100, "pas " + pas); for (Posee x : l) h.assertTrue(x.reglage.getCompound("m").getLongArray("a").length <= 2 * Programme.ATTENTES, "trop d'attentes"); System.out.printf("[nexus] 400 bions fous : au pire %.1f ms par tour%n", t[1] / 1e6); h.assertTrue(t[1] < 40_000_000L, "trop lent : " + t[1] / 1e6 + " ms"); for (int x = 0; x < 5; x++) for (int z = 0; z < 5; z++) h.setBlock(new BlockPos(x, 1, z), Blocks.AIR); }).thenSucceed();
    }
    @GameTest(template = "vide", batch = "plan4") public static void la_radio_choisit_son_canal_et_le_contact_reveille(GameTestHelper h) {
        String e = Plans.inscrire(avec(plan(64, "Émet", "xiao_c3", "bouton", "radio_tx"), b(Sorte.BOUTON, 0, 1), b(Sorte.EMETTRE, 42)), false), r = Plans.inscrire(avec(plan(64, "Reçoit", "xiao_c3", "pogo", "radio_rx"), b(Sorte.RECOIT, 42, 1), b(Sorte.SIGNAL, 100)), false), s = Plans.inscrire(avec(plan(64, "Sourd", "xiao_c3", "pogo", "radio_rx"), b(Sorte.RECOIT, 41, 1), b(Sorte.SIGNAL, 100)), false), t = Plans.inscrire(avec(plan(32, "Témoin", "xiao_c3", "led_rgb", "pogo"), b(Sorte.CONTACT, 0, 1), b(Sorte.LUMIERE, 50)), false);
        Posee a = poser(h, new BlockPos(0, 1, 0), e, 0, 0, 0), b = poser(h, new BlockPos(4, 1, 0), r, 0, 0, 0), v = poser(h, new BlockPos(4, 1, 0), t, 4, 0, 0), c = poser(h, new BlockPos(0, 1, 4), s, 0, 0, 0); Programme.evenement(h.getBlockEntity(new BlockPos(0, 1, 0)), a, Sorte.BOUTON, 0);
        h.startSequence().thenExecuteAfter(6, () -> { h.assertTrue(b.on && v.on, "la radio n'arrive pas"); h.assertFalse(c.on, "un autre canal a répondu"); h.assertTrue(v.brille() && !b.brille(), "le contact ne réveille pas le témoin"); }).thenSucceed();
    }

    // --- l'établi --------------------------------------------------------------------------------------------------------------------------------
    @GameTest(template = "vide", batch = "plan5", timeoutTicks = 200) public static void essayer_sur_l_etabli_puis_fabriquer(GameTestHelper h) {
        h.setBlock(P, Registre.CADRE.get()); CadreBE c = h.getBlockEntity(P); h.assertTrue(c.ajouter(tapis()), "l'établi"); ServerPlayer j = joueur(h); BlockPos ou = h.absolutePos(P); Plan p = micro(); byte[] z = p.emballer(); Posee e = c.trouver(tapis()); java.util.function.Function<Integer, String> fait = q -> { e.note = 0; return Etabli.geste(j, new Reseau.EtabliGeste(ou, tapis(), q, 2, z, "")); };
        h.assertTrue(fait.apply(1) == null, "l'essai"); Posee x = c.poses().stream().filter(y -> Etabli.prototype(y.pose.id())).findFirst().orElse(null); h.assertTrue(x != null && x.pose.min(Direction.Axis.Y) == 1, "pas de prototype : " + c.poses().stream().map(y -> y.pose.toString()).toList()); h.assertTrue(c.tout().stream().filter(s -> !s.isEmpty()).count() == 1 && c.retirer(x).isEmpty(), "un prototype se garde"); h.assertTrue(fait.apply(1) == null && fait.apply(1) == null && c.poses().size() == 2, "un seul prototype à la fois : " + c.poses().size()); String proto = c.poses().get(1).pose.id();
        h.assertTrue("Il manque des composants".equals(fait.apply(4)) && j.getInventory().isEmpty(), "fabriqué sans rien"); for (String k : List.of("xiao_s3", "micro", "aimant", "pogo", "coque")) j.getInventory().add(new ItemStack(Registre.PIECES.get(k).get(), 3)); h.assertTrue(fait.apply(4) == null, "fabriquer");
        ItemStack s = j.getInventory().items.stream().filter(i -> i.is(Registre.PIECE.get())).findFirst().orElse(ItemStack.EMPTY); h.assertTrue(s.getCount() == 2 && j.getInventory().countItem(Registre.PIECES.get("micro").get()) == 1 && j.getInventory().countItem(Registre.PIECES.get("coque").get()) == 1, "compte faux : " + s + " " + j.getInventory().countItem(Registre.PIECES.get("coque").get())); String k = s.get(Registre.ID_PIECE.get());
        h.assertTrue("Il faut une feuille de papier".equals(fait.apply(3)), "un plan sans papier"); j.getInventory().add(new ItemStack(Items.PAPER)); h.assertTrue(fait.apply(3) == null && !j.getInventory().contains(new ItemStack(Items.PAPER)), "le plan"); ItemStack papier = j.getInventory().items.stream().filter(i -> i.is(Registre.PLAN.get())).findFirst().orElseThrow(); Plan g = Plan.deballer(Etabli.PlanItem.octets(papier)); h.assertTrue(g.version == 1 && g.auteurs.equals(List.of(j.getScoreboardName())), "auteur " + g.auteurs + " v" + g.version);
        // changé : version 2, une autre pièce ; celles déjà faites ne bougent pas. Un faux auteur ne passe pas
        Plan d = g.copie(); String base = d.empreinteContenu(); d.blocs.set(1, b(Sorte.SIGNAL, 50)); d.auteurs.clear(); d.auteurs.add("Quelqu'un d'autre"); d.version = 77; e.note = 0; h.assertTrue(Etabli.geste(j, new Reseau.EtabliGeste(ou, tapis(), 4, 1, d.emballer(), base)) == null, "la version 2"); String k2 = j.getInventory().items.stream().filter(i -> i.is(Registre.PIECE.get())).map(i -> i.get(Registre.ID_PIECE.get())).filter(i -> !i.equals(k)).findFirst().orElse(""); JsonObject o = Univers.connue(k2).brut().getAsJsonObject("plan"); h.assertTrue(o.get("version").getAsInt() == 2 && o.getAsJsonArray("auteurs").size() == 1 && o.getAsJsonArray("auteurs").get(0).getAsString().equals(j.getScoreboardName()), "signé " + o.get("auteurs") + o.get("version")); h.assertTrue(Programme.de(k).plan().blocs.get(1).p() == 20 && Programme.de(k2).plan().blocs.get(1).p() == 50, "le premier a changé");
        h.assertTrue(e.reglage.contains("plan") && Paquet.de(c.tout().get(0)).copyTag().getCompound("r").contains("plan"), "le brouillon ne suit pas l'établi"); j.setPos(j.getX() + 40, j.getY(), j.getZ()); h.assertTrue("Trop loin".equals(fait.apply(4)), "fabriqué de loin");
        c.retirerSeule(e); h.startSequence().thenExecuteAfter(45, () -> { h.assertTrue(h.getBlockState(P).isAir() && Univers.connue(proto) == null && Univers.connue(k) != null, "le prototype reste sans établi"); partir(j); }).thenSucceed();
    }
    @GameTest(template = "vide", batch = "plan6") public static void un_plan_venu_d_ailleurs_est_relu(GameTestHelper h) {
        JsonObject o = objet(micro()); o.addProperty("nom", "Menteur"); o.addProperty("mm", 1); o.add("machine", JsonParser.parseString("{\"secteur\":true}")); o.add("effets", JsonParser.parseString("[{\"quand\":\"utiliser\",\"fait\":[{\"action\":\"envoyer\"}]}]")); String k = Univers.adopter("ailleurs:plan-0123456789abcdef", o); var d = Univers.connue(k); h.assertTrue(d.bion().nom().equals("Bion micro refait") && d.bion().mm() == 48 && !d.brut().has("machine") && !d.brut().has("effets"), "on a cru ce qu'il disait : " + d.brut().keySet()); h.assertTrue(Programme.de(k) != null, "il ne marche pas ici");
        String v = Univers.adopter("ailleurs:plan-0123456789abcdef", objet(avec(plan(32, "Le même nom", "xiao_c3", "bouton", "pogo"), b(Sorte.BOUTON, 0, 1), b(Sorte.SIGNAL, 20)))); h.assertTrue(!v.equals(k) && Programme.de(v) != null && Plans.fichier(v).toFile().exists(), "deux plans du même nom : " + v);
        var avant = Plans.regle; Plans.regle = new Plans.Regle("tous", false, 10, 10); Univers.oublier("ailleurs:plan-0123456789abcde0"); String m = Univers.adopter("ailleurs:plan-0123456789abcde0", objet(avec(plan(48, "Autre", "xiao_s3")))); h.assertTrue(Programme.de(m) == null && Univers.connue(m) != null, "il marche malgré l'univers"); Plans.regle = avant;
        Plan faux = micro(); faux.composants.remove(1); h.assertTrue(refuse(() -> Univers.adopter("ailleurs:plan-0123456789abcde1", objet(faux))), "un plan impossible est adopté"); h.succeed();
    }
}
