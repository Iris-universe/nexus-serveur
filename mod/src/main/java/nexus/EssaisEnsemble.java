package nexus;

import java.util.*;
import net.minecraft.core.*;
import net.minecraft.gametest.framework.*;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.*;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.*;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.crafting.*;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.*;
import net.minecraft.world.phys.*;
import net.neoforged.neoforge.gametest.*;

/** Les vérifications des ensembles : ils se posent entiers ou pas du tout, marchent tout de suite, et se démontent sans rien gagner ni perdre. */
@GameTestHolder("nexus")
@PrefixGameTestTemplate(false)
public class EssaisEnsemble {
    private static final BlockPos C = new BlockPos(7, 1, 4); private static final int NORD = Rot.de(Direction.NORTH);
    static ServerPlayer joueur(GameTestHelper h) { ServerPlayer j = h.makeMockServerPlayerInLevel(); j.setGameMode(GameType.SURVIVAL); j.getInventory().clearContent(); Vec3 v = h.absoluteVec(new Vec3(7.5, 1, 1.5)); j.setPos(v.x, v.y, v.z); j.setYRot(0); return j; }
    static void partir(ServerPlayer j) { j.server.getPlayerList().remove(j); }
    static Ensembles.Def def(String id) { var d = Ensembles.tous().get("essai:" + id); if (d == null || d.ensemble() == null) throw new GameTestAssertException("pas d'ensemble " + id); return d; }
    private static BlockHitResult sol(GameTestHelper h, BlockPos p) { h.setBlock(p.below(), Blocks.STONE); BlockPos q = h.absolutePos(p.below()); return new BlockHitResult(Vec3.atCenterOf(q).add(0, .5, 0), Direction.UP, q, false); }
    /** Acheté, tenu, posé : le joueur regarde le sud, donc le devant est vers lui, au nord. Rend le coin. */
    static BlockPos poser(GameTestHelper h, ServerPlayer j, String id) {
        ItemStack s = CadreBE.objet("=essai:" + id); h.assertTrue(s.is(Registre.ENSEMBLE.get()), id + " : le magasin ne le livre pas"); j.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, s); var t = sol(h, C); var c = Ensemble.viser(h.getLevel(), j, s, t); h.assertTrue(c != null && c.ok(), id + " : pas la place " + (c == null ? "" : c.genes())); h.assertTrue(Ensemble.poser(j, s, t) && j.getMainHandItem().isEmpty(), id + " : pas posé, ou pas consommé"); return c.coin().subtract(h.absolutePos(BlockPos.ZERO));
    }
    private static Posee trouver(CadreBE c, String id) { for (Posee p : c.poses()) if (p.pose.id().equals(id.startsWith("face") ? id : "essai:" + id)) return p; throw new GameTestAssertException("pas de " + id); }
    private static boolean vif(CadreBE c, String id) { Posee p = trouver(c, id); return Machines.vif(c, p, Univers.role(p.pose.id())); }
    private static Map<String, Integer> compte(Collection<ItemStack> l) { Map<String, Integer> m = new TreeMap<>(); for (ItemStack s : l) if (!s.isEmpty()) { for (Posee p : Paquet.contenu(Paquet.de(s))) m.merge(p.pose.id(), 1, Integer::sum); ItemStack nu = s.copy(); nu.remove(Registre.DONNEES.get()); m.merge("" + Ensemble.cle(nu), s.getCount(), Integer::sum); } return m; }
    private static List<ItemStack> sac(ServerPlayer j) { return j.getInventory().items.stream().filter(s -> !s.isEmpty()).toList(); }
    private static double joules(Collection<ItemStack> l) { double n = 0; for (ItemStack s : l) { n += s.getCount() * (double) Paquet.de(s).copyTag().getCompound("r").getInt("J"); for (Posee p : Paquet.contenu(Paquet.de(s))) n += p.reglage.getInt("J"); } return n; }

    @GameTest(template = "vide") public static void ils_se_lisent_se_tournent_et_se_relisent(GameTestHelper h) {
        h.assertTrue(Ensembles.tous().size() >= 35, "ensembles : " + Ensembles.tous().keySet());
        for (var d : Ensembles.tous().values()) {
            Ensemble e = d.ensemble(); h.assertTrue(e != null, d.id() + " illisible"); CompoundTag t = e.ecrire(); h.assertTrue(Ensemble.lire(t).ecrire().equals(t) && Ensemble.lire(Ensemble.json(e.versJson())).ecrire().equals(t), d.id() + " ne se relit pas pareil");
            for (Direction v : Direction.Plane.HORIZONTAL) { Ensemble f = e.tourner(v); h.assertTrue(f.materiaux().equals(e.materiaux()), d.id() + " tourné : autres pièces"); Ensemble.lire(f.ecrire()); Ensemble g = f.tourner(v.getAxis() == Direction.Axis.X ? v.getOpposite() : v); h.assertTrue(g.ecrire().equals(t), d.id() + " tourné vers " + v + " puis remis : " + g.ecrire() + " au lieu de " + t); }
        }
        for (String faux : List.of("{}", "{\"blocs\":[{\"o\":[8,0,0],\"genre\":\"tuyau\"}]}", "{\"blocs\":[{\"o\":[0,0,0]}]}", "{\"blocs\":[{\"o\":[0,0,0],\"pieces\":[{\"id\":\"essai:rien\",\"c\":[0,0,0]}]}]}", "{\"blocs\":[{\"o\":[0,0,0],\"pieces\":[{\"id\":\"essai:lampe\",\"c\":[0,0,0]},{\"id\":\"essai:lampe\",\"c\":[1,0,0]}]}]}", "{\"blocs\":[{\"o\":[0,0,0],\"genre\":\"tuyau\"}],\"cables\":[[0,0,0,1]]}", "{\"blocs\":[{\"o\":[0,0,0],\"genre\":\"anneau\"}],\"roulants\":[{\"o\":[0,0,0],\"pieces\":[]}]}")) {
            boolean non = false; try { Ensemble.lire(Ensemble.json(com.google.gson.JsonParser.parseString(faux).getAsJsonObject())); } catch (IllegalStateException e) { non = true; } h.assertTrue(non, "accepté : " + faux); }
        h.succeed();
    }
    @GameTest(template = "vide") public static void son_prix_est_la_somme_de_ses_pieces(GameTestHelper h) {
        Map<String, Integer> c = Ensembles.couts(); StringBuilder t = new StringBuilder(); for (var d : Ensembles.tous().values()) { int p = 0; for (var x : d.ensemble().materiaux().entrySet()) { int k = c.getOrDefault(x.getKey(), 0); h.assertTrue(k > 0, x.getKey() + " n'a pas de prix"); p += k * x.getValue(); } h.assertTrue(p == d.prix() && Catalogue.prix("=" + d.id()) == p && Catalogue.nom("=" + d.id()).equals(d.ensemble().nom()), d.id() + " : " + d.prix() + " au lieu de " + p); t.append(d.ensemble().nom()).append(' ').append(p).append(", "); }
        System.out.println("[nexus] prix des ensembles : " + t + new TreeMap<>(c)); h.assertTrue(c.get("face_batterie") == Catalogue.bion("face_batterie").cout() && c.get("essai:plaque-cuivre") == 10, "prix connus"); h.succeed();
    }
    @GameTest(template = "vide", batch = "ensemble0") public static void on_l_achete_et_le_colis_le_contient(GameTestHelper h) {
        ServerPlayer j = joueur(h); String k = "=essai:poste-a-souder"; Banque b = Banque.de(j.server); b.donner(j.getUUID(), 100_000); long avant = b.solde(j.getUUID()); String non = Magasin.commander(j, Map.of(k, 2), j.getBlockX(), j.getBlockZ()); h.assertTrue(non == null, "commande : " + non); h.assertTrue(avant - b.solde(j.getUUID()) == 2L * def("poste-a-souder").prix(), "payé " + (avant - b.solde(j.getUUID()))); b.commandes.removeIf(c -> c.a().equals(j.getUUID()));
        h.assertTrue(Magasin.commander(j, Map.of("=essai:rien", 1), 0, 0) != null, "un ensemble inconnu se commande"); BlockPos p = new BlockPos(2, 1, 2); h.setBlock(p, Registre.COLIS.get()); ColisBE c = h.getBlockEntity(p); c.remplir(j.getUUID(), Map.of(k, 2)); ColisBE d = new ColisBE(p, c.getBlockState()); d.loadWithComponents(c.saveWithoutMetadata(h.getLevel().registryAccess()), h.getLevel().registryAccess()); h.assertTrue(d.contenu.equals(Map.of(k, 2)), "le colis l'oublie à la sauvegarde");
        h.getBlockState(p).useWithoutItem(h.getLevel(), j, new BlockHitResult(Vec3.ZERO, Direction.UP, h.absolutePos(p), false)); h.assertTrue(sac(j).size() == 1 && sac(j).get(0).getCount() == 2 && Ensemble.de(sac(j).get(0)).nom().equals("Poste à souder"), "le colis donne " + sac(j)); partir(j); h.succeed();
    }

    /** Posé, puis démonté pièce par pièce comme un joueur : le compte exact, énergie comprise. */
    static void demonter(GameTestHelper h, String id) {
        ServerPlayer j = joueur(h); Ensemble e = def(id).ensemble(); double plein = joules(e.demonter()); h.assertTrue(compte(e.demonter()).equals(new TreeMap<>(e.materiaux())), "démonté en main : " + compte(e.demonter())); BlockPos coin = poser(h, j, id); var l = h.getLevel(); AABB zone = new AABB(h.absolutePos(coin)).inflate(9);
        h.runAfterDelay(4, () -> {
            for (var r : l.getEntitiesOfClass(CubionTuyau.class, zone)) { Vec3 v = r.position(); j.setPos(v.x, v.y - 1, v.z - 2); for (int i = 0; i < 4 && !r.isRemoved(); i++) r.hurt(l.damageSources().playerAttack(j), 1); h.assertTrue(r.isRemoved(), "il reste un cubion"); }
            for (var b : e.blocs()) { BlockPos p = h.absolutePos(coin).offset(b.ou()); if (!b.genre().isEmpty()) { Block.dropResources(l.getBlockState(p), l, p, l.getBlockEntity(p)); l.removeBlock(p, false); continue; } CadreBE c = (CadreBE) l.getBlockEntity(p); int n = c.poses().size(); while (!c.vide()) { ItemStack s = c.retirerSeule(c.poses().get(0)); h.assertTrue(s.getCount() == 1 && c.poses().size() == --n, "une pièce à la fois"); j.getInventory().add(s); } h.assertTrue(l.getBlockState(p).isAir(), "un bloc vide reste"); } });
        h.runAfterDelay(8, () -> { List<ItemStack> t = new ArrayList<>(sac(j)); for (ItemEntity i : l.getEntitiesOfClass(ItemEntity.class, zone)) { t.add(i.getItem().copy()); i.discard(); } h.assertTrue(compte(t).equals(new TreeMap<>(e.materiaux())), id + " rend " + compte(t) + " au lieu de " + e.materiaux()); double x = joules(t); h.assertTrue(x <= plein && x >= plein * .995 - 20_000, id + " : " + x + " J rendus sur " + plein); partir(j); h.succeed(); });
    }
    @GameTest(template = "grand", batch = "ensemble1", timeoutTicks = 60) public static void demonter_le_poste(GameTestHelper h) { demonter(h, "poste-a-souder"); }
    @GameTest(template = "grand", batch = "ensemble1", timeoutTicks = 60) public static void demonter_l_imprimante(GameTestHelper h) { demonter(h, "imprimante-tuyau"); }
    @GameTest(template = "grand", batch = "ensemble1", timeoutTicks = 60) public static void demonter_la_graveuse(GameTestHelper h) { demonter(h, "graveuse-pcb"); }
    @GameTest(template = "grand", batch = "ensemble1", timeoutTicks = 60) public static void demonter_la_ligne(GameTestHelper h) { demonter(h, "ligne-fabrication"); }
    @GameTest(template = "grand", batch = "ensemble1", timeoutTicks = 60) public static void demonter_le_portail(GameTestHelper h) { demonter(h, "portail-electrique"); }
    @GameTest(template = "grand", batch = "ensemble1", timeoutTicks = 60) public static void demonter_l_antenne(GameTestHelper h) { demonter(h, "antenne"); }
    @GameTest(template = "grand", batch = "ensemble1", timeoutTicks = 60) public static void demonter_le_cubion(GameTestHelper h) { demonter(h, "cubion-tuyau"); }
    @GameTest(template = "grand", batch = "ensemble1", timeoutTicks = 60) public static void demonter_l_usine(GameTestHelper h) { demonter(h, "usine"); }
    @GameTest(template = "grand", batch = "ensemble1", timeoutTicks = 60) public static void demonter_la_foreuse(GameTestHelper h) { demonter(h, "foreuse-de-galerie"); }
    @GameTest(template = "grand", batch = "ensemble1", timeoutTicks = 60) public static void demonter_la_veilleuse(GameTestHelper h) { demonter(h, "veilleuse-de-lave"); }
    @GameTest(template = "grand", batch = "ensemble1", timeoutTicks = 60) public static void demonter_la_glace(GameTestHelper h) { demonter(h, "machine-a-glace"); }
    @GameTest(template = "grand", batch = "ensemble1", timeoutTicks = 60) public static void demonter_la_porte(GameTestHelper h) { demonter(h, "porte-sans-poignee"); }
    @GameTest(template = "grand", batch = "ensemble1", timeoutTicks = 60) public static void demonter_l_aimant(GameTestHelper h) { demonter(h, "aimant-a-fer"); }
    @GameTest(template = "grand", batch = "ensemble1", timeoutTicks = 60) public static void demonter_le_coin_energie(GameTestHelper h) { demonter(h, "coin-energie"); }

    @GameTest(template = "grand", batch = "ensemble1", timeoutTicks = 60) public static void demonter_les_faces_sans_fil(GameTestHelper h) { demonter(h, "faces-sans-fil"); }
    @GameTest(template = "grand", batch = "ensemble1", timeoutTicks = 60) public static void demonter_le_stockage(GameTestHelper h) { demonter(h, "stockage-wifi"); }
    @GameTest(template = "grand", batch = "ensemble1", timeoutTicks = 60) public static void demonter_l_agent(GameTestHelper h) { demonter(h, "agents"); }
    @GameTest(template = "grand", batch = "ensemble1", timeoutTicks = 60) public static void demonter_le_coffre_a_sens_unique(GameTestHelper h) { demonter(h, "coffre-sens-unique"); }

    // --- chacun marche tout de suite ---------------------------------------------------------------------------------------------------------------------
    @GameTest(template = "grand", batch = "ensemble7", timeoutTicks = 60) public static void un_bouton_allume_l_autre_face(GameTestHelper h) {
        ServerPlayer j = joueur(h); BlockPos c = poser(h, j, "faces-sans-fil"); CadreBE a = h.getBlockEntity(c), b = h.getBlockEntity(c.offset(3, 0, 0)); Posee bouton = a.poses().stream().filter(p -> p.pose.id().equals("bion_interface")).findFirst().orElseThrow(), lumiere = b.poses().stream().filter(p -> p.pose.id().equals("bion_lumiere")).findFirst().orElseThrow();
        h.startSequence().thenExecuteAfter(5, () -> { h.assertTrue(a.relies(bouton).size() == 3 && b.relies(lumiere).size() == 3, "pas clipsés : " + a.relies(bouton).size() + " et " + b.relies(lumiere).size()); h.assertFalse(lumiere.on, "déjà allumée"); a.basculer(bouton); }).thenExecuteAfter(6, () -> { h.assertTrue(lumiere.on, "la lumière ne suit pas"); a.basculer(bouton); }).thenExecuteAfter(6, () -> { h.assertFalse(lumiere.on, "elle reste allumée"); partir(j); h.succeed(); });
    }
    @GameTest(template = "grand", batch = "ensemble7", timeoutTicks = 60) public static void le_coffre_n_envoie_que_dans_un_sens(GameTestHelper h) {
        ServerPlayer j = joueur(h); BlockPos c = poser(h, j, "coffre-sens-unique"); CadreBE a = h.getBlockEntity(c); var m = a.poses().stream().filter(p -> p.pose.id().equals("essai:memoire")).sorted(Comparator.comparingInt(p -> p.pose.z())).toList();
        h.runAfterDelay(4, () -> { int u = Liaison.memoires(h.getLevel(), a, m.get(0)).size(), v = Liaison.memoires(h.getLevel(), a, m.get(1)).size(); h.assertTrue(u + v == 1, "chemins : " + u + " et " + v); partir(j); h.succeed(); });
    }
    @GameTest(template = "grand", batch = "ensemble7", timeoutTicks = 60) public static void l_agent_a_ses_quatre_cerveaux(GameTestHelper h) {
        ServerPlayer j = joueur(h); BlockPos c = poser(h, j, "agents"); CadreBE a = h.getBlockEntity(c); h.runAfterDelay(4, () -> { var e = Cerveau.esprit(a, trouver(a, "bion-agent")); h.assertTrue(e.bions() == 4 && e.niveau() == 3 && e.npu(), "" + e); partir(j); h.succeed(); });
    }
    @GameTest(template = "grand", batch = "ensemble7", timeoutTicks = 60) public static void le_stockage_se_parle(GameTestHelper h) {
        ServerPlayer j = joueur(h); BlockPos c = poser(h, j, "stockage-wifi"); CadreBE a = h.getBlockEntity(c); h.runAfterDelay(4, () -> { h.assertTrue(a.relies(trouver(a, "wifi")).size() == 4, "pas clipsés : " + a.relies(trouver(a, "wifi")).size()); partir(j); h.succeed(); });
    }
    @GameTest(template = "grand", batch = "ensemble2", timeoutTicks = 100) public static void le_poste_soude(GameTestHelper h) {
        ServerPlayer j = joueur(h); CadreBE c = h.getBlockEntity(poser(h, j, "poste-a-souder")); for (String s : List.of("xiao_s3", "micro")) j.getInventory().add(new ItemStack(Registre.PIECES.get(s).get())); Posee f = trouver(c, "fer");
        h.runAfterDelay(4, () -> { var u = new Imprimante.Bloc(h.getLevel(), c.getBlockPos(), f.pose); String non = Brasage.commencer(j, u, "pour:bion_micro"); h.assertTrue(non == null, "poser : " + non); Brasage.ouvrage(f).putLong("t", 0); non = Brasage.toucher(j, u, 0); h.assertTrue(non == null && Brasage.brase(Brasage.ouvrage(f), 0), "premier point : " + non); });
        h.runAfterDelay(12, () -> { h.assertTrue(vif(c, "batterie"), "la batterie n'alimente pas le fer"); partir(j); h.succeed(); });
    }
    @GameTest(template = "grand", batch = "ensemble2", timeoutTicks = 100) public static void l_imprimante_imprime(GameTestHelper h) {
        ServerPlayer j = joueur(h); BlockPos o = poser(h, j, "imprimante-tuyau"); h.runAfterDelay(4, () -> {
            var l = h.getEntities(Registre.CUBION_TUYAU.get()); h.assertTrue(l.size() == 1 && l.get(0).roule() && l.get(0).devant() == Direction.EAST, "le cubion"); CubionTuyau e = l.get(0); Posee t = null; for (Posee x : e.contenu()) if (x.pose.id().equals("essai:tete")) t = x; h.assertTrue(t != null, "pas de tête"); String non = Imprimante.lancer(j, new Imprimante.Roulant(e, t.pose), "essai:plaque-64", 0); h.assertTrue(non == null, "refus : " + non);
            Posee u = t; h.runAfterDelay(30, () -> { var i = new Imprimante.Roulant(e, u.pose).posee().reglage.getCompound("imp"); h.assertTrue(i.getLong("t") >= 0 && i.getInt("duree") > 0, "elle s'arrête : " + i); partir(j); h.succeed(); }); });
    }
    @GameTest(template = "grand", batch = "ensemble2", timeoutTicks = 100) public static void la_graveuse_grave(GameTestHelper h) {
        ServerPlayer j = joueur(h); CadreBE c = h.getBlockEntity(poser(h, j, "graveuse-pcb")); Posee t = trouver(c, "fraise"); var libre = c.poses().stream().map(p -> p.pose).toList(); for (String s : List.of("plateau-256", "portique-352", "fraise")) { Posee p = trouver(c, s); h.assertTrue(Montage.prevue(c.poses().stream().filter(x -> x != p).toList(), p.pose), s + " n'est pas sur une accroche : " + libre); }
        h.runAfterDelay(4, () -> { String non = Imprimante.lancer(j, new Imprimante.Bloc(h.getLevel(), c.getBlockPos(), t.pose), "essai:pcb-face-rgb", 0); h.assertTrue(non == null, "refus : " + non); }); h.runAfterDelay(40, () -> { var i = t.reglage.getCompound("imp"); h.assertTrue(i.getLong("t") >= 0 && i.getInt("duree") > 400, "elle s'arrête : " + i); partir(j); h.succeed(); });
    }
    @GameTest(template = "grand", batch = "ensemble2", timeoutTicks = 200) public static void la_ligne_fabrique(GameTestHelper h) {
        ServerPlayer j = joueur(h); CadreBE c = h.getBlockEntity(poser(h, j, "ligne-fabrication")); Ligne[] y = {null}; for (String s : List.of("plateau-256", "portique-352", "tete")) { Posee p = trouver(c, s); h.assertTrue(Montage.prevue(c.poses().stream().filter(x -> x != p).toList(), p.pose), s + " n'est pas sur une accroche"); }
        h.runAfterDelay(6, () -> { Ligne x = y[0] = Chaine.de(h.getLevel()).ligne(c.getBlockPos(), trouver(c, "regie").pose); h.assertTrue(x != null && x.postes.stream().map(p -> p.sorte).sorted().toList().equals(List.of(0, 2, 3, 4)) && x.nCaisses == 1 && x.convoyeurs.size() == 4, "postes"); h.assertTrue(x.f != null, "elle a perdu son modèle : " + x.refus); x.besoin().forEach((k, n) -> { ItemStack s = Fabrication.icone(k).copy(); s.setCount(k.startsWith("#") ? 1 : 2 * n); x.mettre(s, false); }); Chaine.de(h.getLevel()).reveiller(x); });
        h.runAfterDelay(10, () -> { h.assertTrue(y[0].mot.isEmpty(), "elle ne démarre pas : " + y[0].mot + " " + y[0].manque()); y[0].base += 20_000; Chaine.de(h.getLevel()).reveiller(y[0]); }); h.runAfterDelay(20, () -> { h.assertTrue(y[0].faits > 0, "rien ne sort : " + y[0].mot); partir(j); h.succeed(); });
    }
    /** Du bloc de minerai au bion dans le coffre, sans les mains : elle vend, achète ses tuyaux et ses composants, fond, fabrique. */
    @GameTest(template = "grand", batch = "ensemble5", timeoutTicks = 1500) public static void l_usine_tourne_seule(GameTestHelper h) {
        ServerPlayer j = joueur(h); ServerLevel l = h.getLevel(); Comptoir.delai = 60; Banque q = Banque.de(j.server); q.donner(j.getUUID(), 2000); BlockPos o = poser(h, j, "usine"); h.setBlock(o.offset(1, 0, 2), Blocks.CHEST); h.setBlock(o.north(), Blocks.STONE); h.setBlock(o.north(2), Blocks.STONE); h.setBlock(o.north().east(), Blocks.IRON_ORE); h.setBlock(o.north().west(), Blocks.COPPER_ORE); h.setBlock(o.north().above(), Blocks.COAL_ORE);
        CadreBE c = h.getBlockEntity(o.south()), m = h.getBlockEntity(o.south(2)); CubionTuyau[] e = {null}; long[] avant = {0}; boolean[] vu = {false, false}; Ligne[] y = {null};
        h.startSequence().thenExecuteAfter(6, () -> { Posee k = trouver(c, "comptoir"); h.assertTrue(j.getUUID().equals(Comptoir.compte(k)), "le comptoir n'est à personne"); y[0] = Chaine.de(l).ligne(Machines.ligne(l, c.getBlockPos(), k.pose)); h.assertTrue(y[0] != null && y[0].f != null, "pas monté avec la ligne"); h.assertTrue(c.relies(k).size() == c.poses().size() + m.poses().size(), "tout ne se tient pas : " + c.relies(k).size() + " sur " + (c.poses().size() + m.poses().size())); var n = Courant.de(l).noeud(Courant.de(l).ici(c.getBlockPos()).iterator().next()); h.assertTrue(n.circuit.capacite > 2000 && !n.circuit.saute, "courant : " + n.circuit.capacite); e[0] = h.getEntities(Registre.CUBION_TUYAU.get()).get(0); h.assertTrue(e[0].devant() == Direction.NORTH, "elle regarde " + e[0].devant()); e[0].ordre(j, 'a'); })
        .thenExecuteAfter(20, () -> { avant[0] = q.solde(j.getUUID()); h.assertTrue(avant[0] < 2500, "rien commandé"); })
        .thenExecuteFor(1000, () -> { vu[0] |= Convoi.de(l).voies().stream().anyMatch(v -> v.cuit > 0); vu[1] |= q.resteAVendre(j.getUUID(), l.getServer().overworld().getDayTime() / 24000) < Banque.VENTES_PAR_JOUR; })
        .thenExecute(() -> { Posee k = trouver(c, "comptoir"); String d = " " + k.reglage + " mine " + e[0].contenu().get(0).reglage + e[0].marche() + " ligne " + y[0].mot + y[0].manque() + " voies " + Convoi.de(l).voies().stream().filter(v -> !v.objets().isEmpty()).map(v -> v.bandes.get(0).pos() + " " + v.objets().stream().map(z -> z.objet().toString()).toList()).toList(); h.assertTrue(h.getBlockState(o.north()).getBlock() instanceof TuyauBlock, "elle ne creuse pas" + d); h.assertTrue(h.getBlockState(o.north().east()).isAir(), "le fer reste" + d); h.assertTrue(vu[0], "le four ne chauffe pas" + d); h.assertTrue(vu[1], "rien vendu" + d); y[0].base += 20_000; Chaine.de(l).reveiller(y[0]); })
        .thenExecuteAfter(200, () -> { var k = (net.minecraft.world.level.block.entity.ChestBlockEntity) h.getBlockEntity(o.offset(1, 0, 2)); int n = 0; for (int i = 0; i < 27; i++) if (k.getItem(i).getItem() instanceof BionItem) n += k.getItem(i).getCount(); h.assertTrue(n > 0, "aucun bion au coffre, faits " + y[0].faits + " " + y[0].mot + y[0].manque()); h.assertTrue(h.getEntities(net.minecraft.world.entity.EntityType.ITEM).isEmpty(), "par terre : " + h.getEntities(net.minecraft.world.entity.EntityType.ITEM)); Comptoir.delai = Magasin.DELAI; e[0].discard(); partir(j); h.succeed(); });
    }
    @GameTest(template = "grand", batch = "ensemble3", timeoutTicks = 900) public static void le_portail_se_charge_et_s_ouvre(GameTestHelper h) {
        ServerPlayer j = joueur(h); BlockPos o = poser(h, j, "portail-electrique"); var l = h.getLevel(); BlockPos p = h.absolutePos(o.offset(2, 0, 0)); Courant c = Courant.de(l); h.runAfterDelay(6, () -> { var n = c.pupitre(p); h.assertTrue(n != null && n.portail.entier && n.flux == 0, "sans destination : " + (n == null ? null : n.flux + " W")); String non = Portail.ouvrir(l, p, Adresse.ici(l, h.absoluteVec(new Vec3(7.5, 2, 11.5)))); h.assertTrue(non == null && n.flux < -900, "il ne charge pas : " + non + " " + n.flux + " W"); });
        h.runAfterDelay(100, () -> h.assertFalse(c.pupitre(p).portail.ouvert(), "déjà ouvert")); h.runAfterDelay(700, () -> { h.assertTrue(c.pupitre(p).portail.ouvert(), "il se referme"); Portail.fermer(l, p); partir(j); h.succeed(); });
    }
    @GameTest(template = "grand", batch = "ensemble2", timeoutTicks = 100) public static void l_antenne_emet(GameTestHelper h) {
        ServerPlayer j = joueur(h); BlockPos o = poser(h, j, "antenne"); h.runAfterDelay(14, () -> { h.assertTrue(Toile.chemin(h.getLevel(), Vec3.atCenterOf(h.absolutePos(o.north(2)))).barres() == 4, "elle ne couvre rien"); partir(j); h.succeed(); });
    }
    @GameTest(template = "grand", batch = "ensemble2", timeoutTicks = 100) public static void le_cubion_roule(GameTestHelper h) {
        ServerPlayer j = joueur(h); poser(h, j, "cubion-tuyau"); double[] x = {0}; h.runAfterDelay(4, () -> { CubionTuyau e = h.getEntities(Registre.CUBION_TUYAU.get()).get(0); x[0] = e.getX(); e.ordre(j, 'a'); h.assertTrue(e.marche() == 1, "il ne part pas"); }); h.runAfterDelay(24, () -> { CubionTuyau e = h.getEntities(Registre.CUBION_TUYAU.get()).get(0); h.assertTrue(Math.abs(e.getX() - x[0]) > .7, "il n'avance pas"); e.discard(); partir(j); h.succeed(); });
    }
    @GameTest(template = "grand", batch = "ensemble2", timeoutTicks = 100) public static void le_coin_energie_eclaire(GameTestHelper h) {
        ServerPlayer j = joueur(h); BlockPos o = poser(h, j, "coin-energie"); h.runAfterDelay(6, () -> { CadreBE a = h.getBlockEntity(o), b = h.getBlockEntity(o.east(2)); h.assertTrue(vif(b, "lampe") && h.getBlockState(o.east(2)).getValue(CadreBlock.LUMIERE) == 15, "la lampe"); h.assertTrue(a.cables.size() == 1 && b.cables.size() == 1, "le câble"); h.assertTrue(vif(a, "moteur-stirling"), "le moteur ne tourne pas"); h.assertTrue(sac(j).isEmpty(), "un câble rendu : " + sac(j)); partir(j); h.succeed(); });
    }

    // --- tout, ou rien ; fabriquer ; lire ----------------------------------------------------------------------------------------------------------------------
    @GameTest(template = "grand", batch = "ensemble4") public static void pas_la_place_rien_n_est_pose(GameTestHelper h) {
        ServerPlayer j = joueur(h); ItemStack s = CadreBE.objet("=essai:portail-electrique"); j.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, s); var t = sol(h, C); BlockPos g = C.offset(2, 3, 0); h.setBlock(g, Blocks.STONE); var c = Ensemble.viser(h.getLevel(), j, s, t);
        h.assertTrue(c.genes().equals(List.of(h.absolutePos(g))), "ce qui gêne : " + c.genes()); h.assertFalse(Ensemble.poser(j, s, t), "posé dans la pierre"); h.assertTrue(s.getCount() == 1 && h.getBlockState(C).isAir() && h.getBlockState(C.offset(2, 4, 0)).isAir(), "à moitié posé"); h.setBlock(g, Blocks.WATER); h.assertFalse(Ensemble.viser(h.getLevel(), j, s, t).ok(), "dans l'eau"); h.setBlock(g, Blocks.AIR);
        Vec3 v = h.absoluteVec(new Vec3(5.5, 1, 4.5)); j.setPos(v.x, v.y, v.z); h.assertFalse(Ensemble.viser(h.getLevel(), j, s, t).ok(), "posé sur quelqu'un"); v = h.absoluteVec(new Vec3(7.5, 1, 1.5)); j.setPos(v.x, v.y, v.z);
        // les quatre sens, en regardant ailleurs et en tournant l'objet : la même place prise
        for (int q = 0; q < 4; q++) { if (q == 0) s.remove(Registre.ROT.get()); else s.set(Registre.ROT.get(), q); var x = Ensemble.viser(h.getLevel(), j, s, t); int[] m = x.e().taille(); h.assertTrue(x.ok() && (q % 2 == 0 ? m[0] == 5 && m[2] == 2 : m[0] == 2 && m[2] == 5), "sens " + q + " : " + x.genes()); }
        // il s'ajoute à un bloc de pièces où il reste la place, et passe à côté sinon
        h.setBlock(C, Registre.CADRE.get()); CadreBE b = h.getBlockEntity(C); b.ajouter(new Pose("essai:lampe", 0, 0, 0, NORD)); s = CadreBE.objet("=essai:poste-a-souder"); s.setCount(2); j.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, s); var d = new BlockHitResult(Vec3.atCenterOf(h.absolutePos(C)), Direction.WEST, h.absolutePos(C), false); h.assertTrue(Ensemble.poser(j, s, d) && b.poses().size() == 5, "pas dans le même bloc"); h.assertTrue(Ensemble.poser(j, s, d) && b.poses().size() == 5 && h.getBlockEntity(C.west()) instanceof CadreBE w && w.poses().size() == 4, "le second ne va pas à côté"); partir(j); h.succeed();
    }
    @GameTest(template = "vide", batch = "ensemble4") public static void on_le_monte_avec_ses_pieces_sans_rien_gagner(GameTestHelper h) {
        ServerPlayer j = joueur(h); Ensemble e = def("poste-a-souder").ensemble(); h.assertTrue(("" + e.fabriquer(j)).contains("Il manque"), "avec rien"); for (ItemStack s : e.demonter()) { ItemStack nu = s.copy(); if ("essai:batterie".equals(Ensemble.cle(s))) nu.remove(Registre.DONNEES.get()); j.getInventory().add(nu); }
        ItemStack garnie = CadreBE.objet("cubion"); CompoundTag g = new CompoundTag(); var l = new net.minecraft.nbt.ListTag(); l.add(new Posee(new Pose("bion_radio", 2, 2, 2, NORD)).ecrire()); g.put("dedans", l); garnie.set(Registre.DONNEES.get(), CustomData.of(g)); h.assertTrue(Ensemble.cle(garnie) == null, "une frame garnie serait avalée");
        List<ItemStack> grille = new ArrayList<>(sac(j).stream().map(ItemStack::copy).toList()); while (grille.size() < 9) grille.add(ItemStack.EMPTY); var in = CraftingInput.of(3, 3, grille); var r = h.getLevel().getRecipeManager().getRecipeFor(RecipeType.CRAFTING, in, h.getLevel()); h.assertTrue(r.isPresent(), "pas de recette avec toutes ses pièces"); ItemStack fait = r.get().value().assemble(in, h.getLevel().registryAccess()); grille.set(0, ItemStack.EMPTY); h.assertTrue(h.getLevel().getRecipeManager().getRecipeFor(RecipeType.CRAFTING, CraftingInput.of(3, 3, grille), h.getLevel()).isEmpty(), "une pièce de moins suffit");
        h.assertTrue(e.fabriquer(j) == null, "avec tout"); h.assertTrue(sac(j).size() == 1 && ItemStack.isSameItemSameComponents(sac(j).get(0), fait), "l'établi et le sac ne font pas pareil"); h.assertTrue(joules(Ensemble.de(fait).demonter()) == 0, "une batterie vide revient pleine"); h.assertTrue(Ensemble.de(fait).materiaux().equals(e.materiaux()), "autres pièces");
        // le plan ne contient rien, coûte un papier, et se remonte ; démonté en main, le compte y est
        j.getInventory().add(new ItemStack(Items.PAPER)); j.getInventory().selected = 0; Ensembles.geste(j, new Reseau.EnsembleGeste(2, BlockPos.ZERO, 0, ""), false); ItemStack plan = sac(j).stream().filter(s -> s.is(Registre.PLAN_ENSEMBLE.get())).findFirst().orElseThrow(); h.assertTrue(Etabli.compter(j, Items.PAPER) == 0 && !Paquet.de(plan).copyTag().toString().contains("J:"), "plan : " + Paquet.de(plan)); Ensembles.geste(j, new Reseau.EnsembleGeste(2, BlockPos.ZERO, 0, ""), false); h.assertTrue(sac(j).size() == 2, "un plan sans papier");
        Ensembles.geste(j, new Reseau.EnsembleGeste(3, BlockPos.ZERO, 0, ""), false); h.assertTrue(compte(sac(j).stream().filter(s -> !s.is(Registre.PLAN_ENSEMBLE.get())).toList()).equals(new TreeMap<>(e.materiaux())), "démonté : " + sac(j)); int ou = j.getInventory().items.indexOf(plan); j.getInventory().selected = ou; Ensembles.geste(j, new Reseau.EnsembleGeste(3, BlockPos.ZERO, 0, ""), false); h.assertTrue(sac(j).contains(plan), "un plan se démonte"); Ensembles.geste(j, new Reseau.EnsembleGeste(1, BlockPos.ZERO, 0, ""), false); h.assertTrue(sac(j).size() == 2 && compte(sac(j)).size() == 1, "le plan ne le remonte pas : " + sac(j)); partir(j); h.succeed();
    }
    @GameTest(template = "grand", batch = "ensemble4", timeoutTicks = 100) public static void la_cle_lit_ce_qui_est_monte(GameTestHelper h) {
        ServerPlayer j = joueur(h); String[] ids = {"coin-energie", "imprimante-tuyau", "portail-electrique"}; Runnable[] suite = {null}; int[] n = {0};
        suite[0] = () -> { String id = ids[n[0]]; BlockPos o = poser(h, j, id); h.runAfterDelay(4, () -> {
            Ensemble e = def(id).ensemble(), v = Ensemble.capturer(h.getLevel(), h.absolutePos(o.offset(e.blocs().get(0).ou())), false, Direction.NORTH); h.assertTrue(v.materiaux().equals(e.materiaux()) && v.fils().size() == e.fils().size() && Arrays.equals(v.taille(), e.taille()), id + " relu : " + v.materiaux() + " au lieu de " + e.materiaux()); h.assertFalse(v.ecrire().toString().contains("J:"), "l'énergie est dans le plan");
            h.assertTrue(new HashSet<>(v.blocs().stream().map(b -> b.ou() + b.genre() + new HashSet<>(b.poses().stream().map(p -> p.pose).toList())).toList()).equals(new HashSet<>(e.blocs().stream().map(b -> b.ou() + b.genre() + new HashSet<>(b.poses().stream().map(p -> p.pose).toList())).toList())), id + " : autres places"); Ensemble.lire(v.ecrire()); Ensemble seul = Ensemble.capturer(h.getLevel(), h.absolutePos(o.offset(e.blocs().get(0).ou())), true, Direction.EAST); h.assertTrue(seul.blocs().size() == 1, "ce bloc seul");
            h.getEntities(Registre.CUBION_TUYAU.get()).forEach(CubionTuyau::discard); for (var b : e.blocs()) h.getLevel().removeBlock(h.absolutePos(o.offset(b.ou())), false); if (++n[0] < ids.length) h.runAfterDelay(2, suite[0]); else { partir(j); h.succeed(); } }); }; suite[0].run();
    }
    @GameTest(template = "vide", batch = "ensemble4") public static void une_ligne_et_un_voyage(GameTestHelper h) {
        Ensemble e = def("imprimante-tuyau").ensemble(); Object m = Fabrication.modele(e.objet(true)); h.assertTrue(m instanceof CompoundTag, "la régie n'en veut pas : " + m); Ligne x = new Ligne(BlockPos.ZERO, new Pose("essai:regie", 0, 0, 0, NORD)); x.modele = (CompoundTag) m; x.comprendre(Map.of()); h.assertTrue(x.f != null, x.refus); h.assertTrue(x.besoin().equals(e.materiaux()), "besoins : " + x.besoin());
        ItemStack bob = CadreBE.objet("essai:bobine"); h.assertTrue(x.mettre(bob, false).isEmpty() && x.n("essai:bobine") == 1 && x.filament.isEmpty(), "la bobine est dévidée"); List<ItemStack> l = e.demonter(); Map<String, List<ItemStack>> pris = new HashMap<>(); l.forEach(s -> pris.computeIfAbsent(Ensemble.cle(s), k -> new ArrayList<>()).add(s)); h.assertTrue(ItemStack.isSameItemSameComponents(x.f.finir(-1, pris), e.objet()), "la ligne en fait un autre");
        // il part avec la description de chacune de ses pièces ; une pièce inconnue : l'objet attend, intact
        CompoundTag defs = new CompoundTag(); Voyage.emballer((CompoundTag) e.objet().save(h.getLevel().registryAccess()), defs); for (String k : e.materiaux().keySet()) if (k.contains(":")) h.assertTrue(defs.contains(k), k + " ne voyage pas : " + defs.getAllKeys());
        ItemStack s = e.objet(); CompoundTag t = Paquet.de(s).copyTag(); String brut = t.toString().replace("essai:tete", "ailleurs:tete"); try { t = net.minecraft.nbt.TagParser.parseTag(brut); } catch (com.mojang.brigadier.exceptions.CommandSyntaxException y) { throw new IllegalStateException(y); } s.set(Registre.DONNEES.get(), CustomData.of(t)); h.assertTrue(Ensemble.de(s) == null && s.getHoverName().getString().equals("Imprimante 3D sur tuyau") && Paquet.de(s).copyTag().toString().contains("ailleurs:tete"), "une pièce inconnue l'abîme"); h.succeed();
    }

    // énergie, chaleur et gestes (outils/pieces-energie.py)
    private static boolean porte(GameTestHelper h, BlockPos p) { return h.getBlockState(p).getValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.OPEN); }
    @GameTest(template = "vide", batch = "ensembleA", timeoutTicks = 200) public static void la_lave_eclaire(GameTestHelper h) {
        ServerPlayer j = joueur(h); BlockPos o = poser(h, j, "veilleuse-de-lave"); h.setBlock(o.north(), Blocks.LAVA_CAULDRON); CadreBE c = h.getBlockEntity(o);
        h.runAfterDelay(6, () -> { h.assertTrue(vif(c, "lampe"), "la lampe est éteinte"); partir(j); h.succeed(); });
    }
    @GameTest(template = "vide", batch = "ensembleB", timeoutTicks = 400) public static void la_machine_a_glace_gele(GameTestHelper h) {
        ServerPlayer j = joueur(h); BlockPos o = poser(h, j, "machine-a-glace"), e = o.north(); for (Direction d : List.of(Direction.NORTH, Direction.EAST, Direction.WEST, Direction.DOWN)) h.setBlock(e.relative(d), Blocks.STONE); h.setBlock(e, Blocks.WATER);
        h.runAfterDelay(250, () -> { h.assertBlockPresent(Blocks.ICE, e); partir(j); h.succeed(); });
    }
    @GameTest(template = "vide", batch = "ensembleC", timeoutTicks = 300) public static void la_porte_sans_poignee(GameTestHelper h) {
        ServerPlayer j = joueur(h); BlockPos o = poser(h, j, "porte-sans-poignee"), p = o.north(); h.setBlock(p.below(), Blocks.STONE); h.setBlock(o.south().below(), Blocks.STONE); h.setBlock(p, Blocks.OAK_TRAPDOOR); net.minecraft.world.entity.Entity[] c = {null};
        h.startSequence().thenExecuteAfter(20, () -> { h.assertFalse(porte(h, p), "elle s'ouvre seule"); c[0] = h.spawnWithNoFreeWill(net.minecraft.world.entity.EntityType.PIG, o.south()); }).thenExecuteAfter(40, () -> { h.assertTrue(porte(h, p), "elle ne s'ouvre pas"); c[0].discard(); })
        .thenExecuteAfter(40, () -> { h.assertTrue(porte(h, p), "elle se referme sans personne"); h.spawnWithNoFreeWill(net.minecraft.world.entity.EntityType.PIG, o.south()); }).thenExecuteAfter(40, () -> { h.assertFalse(porte(h, p), "elle ne se ferme pas"); partir(j); h.succeed(); });
    }
    @GameTest(template = "vide", batch = "ensembleD", timeoutTicks = 500) public static void l_aimant_range_le_fer(GameTestHelper h) {
        ServerPlayer j = joueur(h); BlockPos o = poser(h, j, "aimant-a-fer"); h.setBlock(o.south(), Blocks.CHEST); h.setBlock(o.north().below(), Blocks.STONE); ItemEntity f = h.spawnItem(net.minecraft.world.item.Items.IRON_INGOT, Vec3.atLowerCornerOf(o.north()).add(.5, .1, .5)); f.setDeltaMovement(Vec3.ZERO);
        h.succeedWhen(() -> { var c = (net.minecraft.world.level.block.entity.BaseContainerBlockEntity) h.getBlockEntity(o.south()); h.assertTrue(c.countItem(net.minecraft.world.item.Items.IRON_INGOT) == 1, "pas de fer au coffre"); partir(j); });
    }
}
