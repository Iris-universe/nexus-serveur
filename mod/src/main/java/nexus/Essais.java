package nexus;

import java.util.*;
import net.minecraft.core.*;
import net.minecraft.gametest.framework.*;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.*;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.gameevent.GameEvent;
import net.minecraft.world.phys.*;
import net.neoforged.neoforge.gametest.*;

/** Les vérifications lancées par `./gradlew runEssais` (serveur sans écran). */
@GameTestHolder("nexus")
@PrefixGameTestTemplate(false)
public class Essais {
    private static final BlockPos P = new BlockPos(2, 1, 2);
    private static final int NORD = Rot.de(Direction.NORTH);
    /** Un cubion au coin (28, 0, 28) du bloc, avec ces bions dedans. */
    private static CadreBE cadre(GameTestHelper h, BlockPos p, String... ids) { return cadre(h, p, 28, 0, ids); }
    private static CadreBE cadre(GameTestHelper h, BlockPos p, int x, int y, String... ids) {
        h.setBlock(p, Registre.CADRE.get());
        CadreBE b = h.getBlockEntity(p);
        h.assertTrue(b.ajouter(new Pose("cubion", x, y, 28, NORD)), "cubion");
        for (String id : ids) {
            var c = Catalogue.bion(id); boolean ok = false;
            for (int i = 0; i < 512 && !ok; i++) { Pose q = new Pose(id, x + (i & 7), y + (i >> 6 & 7), 28 + (i >> 3 & 7), c.plaque() ? Rot.de(Direction.UP) : NORD); ok = b.poses().get(0).pose.contient(q) && b.ajouter(q); }
            h.assertTrue(ok, id + " n'entre pas");
        }
        return b;
    }
    private static Posee un(CadreBE b, String id) { for (Posee p : b.poses()) if (p.pose.id().equals(id)) return p; throw new GameTestAssertException("pas de " + id); }
    private static ServerPlayer joueur(GameTestHelper h) { ServerPlayer j = h.makeMockServerPlayerInLevel(); j.setGameMode(GameType.SURVIVAL); j.getInventory().clearContent(); Vec3 v = h.absoluteVec(Vec3.atBottomCenterOf(P.north())); j.setPos(v.x, v.y, v.z); return j; }
    private static void partir(ServerPlayer j) { j.server.getPlayerList().remove(j); }

    @GameTest(template = "vide") public static void soixante_quatre_bions_de_32(GameTestHelper h) {
        CadreBE b = cadre(h, P);
        for (int i = 0; i < 64; i++) h.assertTrue(b.ajouter(new Pose("bion_interface", 28 + (i & 3) * 2, (i >> 2 & 3) * 2, 28 + (i >> 4) * 2, NORD)), "bion " + i);
        h.assertFalse(b.ajouter(new Pose("bion_interface", 29, 1, 29, NORD)), "un 65e est entré");
        h.assertTrue(b.tout().size() == 1 && Paquet.contenu(Paquet.de(b.tout().get(0))).size() == 64, "le cubion part avec tout");
        var r = h.getLevel().registryAccess(); CadreBE c = new CadreBE(h.absolutePos(P), b.getBlockState()); c.loadWithComponents(b.saveWithoutMetadata(r), r);
        h.assertTrue(c.poses().stream().map(x -> x.pose).toList().equals(b.poses().stream().map(x -> x.pose).toList()), "sauvegarde"); h.succeed();
    }
    @GameTest(template = "vide") public static void cinq_cent_douze_cubions_dans_un_bloc(GameTestHelper h) {
        h.setBlock(P, Registre.CADRE.get()); CadreBE b = h.getBlockEntity(P); long t = System.nanoTime();
        for (int i = 0; i < 512; i++) h.assertTrue(b.ajouter(new Pose("cubion", (i & 7) * 8, (i >> 3 & 7) * 8, (i >> 6) * 8, NORD)), "cubion " + i);
        long u = System.nanoTime(); h.assertTrue(u - t < 300_000_000L, "poser 512 cubions traîne : " + (u - t) / 1000000 + " ms"); b.forme(false); b.forme(true); long v = System.nanoTime(); int n = b.relies(b.poses().get(0)).size(); long w = System.nanoTime();
        System.out.printf("[nexus] 512 cubions : posés en %.1f ms, formes %.1f ms, réseau %.1f ms%n", (u - t) / 1e6, (v - u) / 1e6, (w - v) / 1e6); h.assertTrue(n == 512, "reliés " + n); h.succeed();
    }
    @GameTest(template = "vide") public static void les_vingt_quatre_orientations(GameTestHelper h) {
        Pose p = new Pose("bion_micro", 1, 2, 4, 7), x = Pose.exacte("essai:plaque-64", 3, 30, 41, 7); int[] K = {128, 128, 128};
        for (int r = 0; r < 24; r++) {
            Pose t = Rot.tourner(p, r, K, K); h.assertTrue(Rot.tourner(t, Rot.inverse(r), K, K).equals(p), "aller-retour " + r); h.assertTrue(Rot.proche(Rot.q(r)) == r, "proche " + r);
            h.assertTrue(Rot.tourner(Rot.tourner(x, r, K, K), Rot.inverse(r), K, K).equals(x), "aller-retour au mm " + r);
            var a = Rot.q(r).transform(new org.joml.Vector3f(1 + 1.5f - 4, 2 + 1.5f - 4, 4 + 1.5f - 4)); var c = t.boite().getCenter().scale(64);
            h.assertTrue(Math.abs(a.x + 4 - c.x) + Math.abs(a.y + 4 - c.y) + Math.abs(a.z + 4 - c.z) < 1e-3, "le dessin et la grille ne tournent pas pareil : " + r);
        }
        h.succeed();
    }
    // --- monter un cubion pièce par pièce ---------------------------------------------------------------------------------
    /** Monte cette pièce sur la première accroche libre de ce type tournée vers `d` ; rend la pose, ou null. */
    private static Pose monter(CadreBE b, String id, String type, Direction d) {
        for (var l : Montage.places(b.poses(), Catalogue.bion(id))) if (l.accroche().type().equals(type) && l.vers() == d) { Pose p = Montage.monter(Catalogue.bion(id), l, 0); if (b.libre(p) && b.ajouter(p)) return p; }
        return null;
    }
    private static final String DEMI = "essai:demi-frame", PLAQUE = "essai:plaque-128", PYRAMIDE = "essai:pyramide-128", P64 = "essai:plaque-64", B64 = "essai:bion-64";
    private static CadreBE demi(GameTestHelper h) { h.setBlock(P, Registre.CADRE.get()); CadreBE b = h.getBlockEntity(P); h.assertTrue(b.ajouter(new Pose(DEMI, 24, 0, 24, NORD)), "demi-frame"); return b; }
    @GameTest(template = "vide") public static void monter_un_cubion_du_fond_au_bion(GameTestHelper h) {
        CadreBE b = demi(h); h.assertTrue(monter(b, PLAQUE, "feuillure-128", Direction.UP) == null, "une feuillure en haut d'une moitié ?");
        h.assertTrue(monter(b, PLAQUE, "feuillure-128", Direction.DOWN) != null && monter(b, PYRAMIDE, "vis-128", Direction.UP) != null && monter(b, P64, "vis-64", Direction.UP) != null, "la première branche");
        Pose c = monter(b, B64, "motif-64", Direction.UP); h.assertTrue(c != null, "le bion"); h.assertTrue(c.mm(Direction.Axis.Y) == 32 && c.mm(Direction.Axis.X) == 24 * 16 + 32 && c.mm(Direction.Axis.Z) == 24 * 16 + 32, "le bion n'est pas au milieu : " + c.boite());
        // la moitié garnie part avec ce qui dépasse, et revient pareil
        ItemStack m = b.tout().get(0); h.assertTrue(b.tout().size() == 1 && Paquet.contenu(Paquet.de(m)).size() == 4, "la moitié ne porte pas tout");
        Pose q = Montage.monter(Catalogue.bion(DEMI), Montage.places(b.poses(), Catalogue.bion(DEMI)).get(0), 0); h.assertTrue(b.ajouter(q), "la deuxième moitié"); b.fondre(q);
        h.assertTrue(b.poses().get(0).pose.equals(new Pose("cubion", 24, 0, 24, NORD)) && b.poses().size() == 5, "deux moitiés ne font pas un cubion");
        for (Direction d : Direction.values()) if (d != Direction.DOWN) {
            h.assertTrue(monter(b, PLAQUE, "feuillure-128", d) != null, "plaque " + d); h.assertTrue(monter(b, PYRAMIDE, "vis-128", d.getOpposite()) != null, "pyramide " + d); h.assertTrue(monter(b, P64, "vis-64", d.getOpposite()) != null, "plaque 64 " + d);
        }
        h.assertTrue(monter(b, PLAQUE, "feuillure-128", Direction.NORTH) == null, "deux plaques au même endroit"); h.assertTrue(monter(b, B64, "motif-64", Direction.DOWN) == null, "deux bions au même endroit");
        h.assertTrue(b.poses().size() == 1 + 1 + 18 && b.relies(b.poses().get(0)).size() == 20, "le signal ne traverse pas : " + b.relies(b.poses().get(0)).size());
        ItemStack s = b.tout().get(0); h.assertTrue(b.tout().size() == 1 && ((BionItem) s.getItem()).id(s).equals("cubion") && Paquet.contenu(Paquet.de(s)).size() == 19, "le cubion part d'un bloc");
        // tourné comme on veut, tout reste à sa place ; puis sauvegarde et relecture
        for (int r = 0; r < 24; r++) { var l = Paquet.ouvrir(new Pose("cubion", 8, 8, 8, r), Paquet.de(s)); CadreBE t = new CadreBE(h.absolutePos(P), b.getBlockState()); h.assertTrue(t.ajouter(new Pose("cubion", 8, 8, 8, r), Paquet.de(s)), "tourné " + r); h.assertTrue(l.stream().filter(x -> x.pose.id().equals(B64)).allMatch(x -> x.pose.mm(Direction.Axis.X) == 160 && x.pose.mm(Direction.Axis.Y) == 160), "le bion a bougé " + r); }
        var reg = h.getLevel().registryAccess(); CadreBE c2 = new CadreBE(h.absolutePos(P), b.getBlockState()); c2.loadWithComponents(b.saveWithoutMetadata(reg), reg);
        h.assertTrue(c2.poses().stream().map(x -> x.pose).toList().equals(b.poses().stream().map(x -> x.pose).toList()), "sauvegarde"); h.succeed();
    }
    @GameTest(template = "vide") public static void monter_en_partant_du_bion(GameTestHelper h) {
        h.setBlock(P, Registre.CADRE.get()); CadreBE b = h.getBlockEntity(P); h.assertTrue(b.ajouter(new Pose(B64, 30, 8, 30, NORD)), "bion");
        for (Direction d : Direction.values()) { h.assertTrue(monter(b, P64, "motif-64", d) != null, "plaque 64 " + d); h.assertTrue(monter(b, PYRAMIDE, "dos-64", d) != null, "pyramide " + d); Pose p = monter(b, PLAQUE, "dos-128", d); h.assertTrue(p != null, "plaque " + d); int k = d.getAxisDirection() == Direction.AxisDirection.POSITIVE ? p.mmMax(d.getAxis()) - 64 : -p.mm(d.getAxis()); int o = d.getAxis() == Direction.Axis.Y ? 128 : 480; h.assertTrue(k == (k > 0 ? o + 32 : 32 - o), "la plaque n'est pas à 64 mm du centre, côté " + d + " : " + k); }
        h.succeed();
    }
    @GameTest(template = "vide") public static void ouvrir_un_cubion_en_deux(GameTestHelper h) {
        CadreBE b = cadre(h, P, "bion_micro"); Posee c = b.poses().get(0); h.assertTrue(b.separer(c).isEmpty() && b.poses().size() == 2, "un cubion garni s'est ouvert");
        b.retirer(un(b, "bion_micro")); ItemStack s = b.separer(b.poses().get(0)); h.assertTrue(((BionItem) s.getItem()).id(s).equals(DEMI) && b.poses().size() == 1 && b.poses().get(0).pose.id().equals(DEMI), "un ancien cubion ne s'ouvre pas"); h.succeed();
    }
    @GameTest(template = "vide") public static void le_serveur_refuse_une_place_inventee(GameTestHelper h) {
        CadreBE b = demi(h); ServerPlayer j = joueur(h); j.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, CadreBE.objet(PLAQUE)); BlockPos o = h.absolutePos(P); Pose juste = Montage.monter(Catalogue.bion(PLAQUE), Montage.places(b.poses(), Catalogue.bion(PLAQUE)).get(0), 0);
        h.assertFalse(BionItem.poser(j, o, Pose.exacte(PLAQUE, 500, 300, 500, 0)), "posée en l'air"); h.assertFalse(BionItem.poser(j, o, juste.bouger(0, 1, 0)), "décalée"); h.assertTrue(BionItem.poser(j, o, juste), "la vraie place"); h.assertTrue(j.getMainHandItem().isEmpty(), "pas consommée");
        partir(j); h.succeed();
    }
    @GameTest(template = "vide") public static void monter_dans_les_mains(GameTestHelper h) {
        ServerPlayer j = joueur(h); var sac = j.getInventory(); sac.selected = 0; sac.setItem(0, CadreBE.objet(DEMI)); String[] suite = {PLAQUE, PYRAMIDE, P64, B64, DEMI}; for (int i = 0; i < 5; i++) sac.setItem(i + 1, CadreBE.objet(suite[i]));
        sac.setItem(6, new ItemStack(net.minecraft.world.item.Items.DIRT)); Atelier.geste(j, new Reseau.Mains(6, 0, true)); Atelier.geste(j, new Reseau.Mains(99, 0, true)); Atelier.geste(j, new Reseau.Mains(-3, 0, false)); h.assertTrue(Paquet.contenu(Paquet.de(sac.getItem(0))).isEmpty(), "un geste faux est passé");
        for (int i = 0; i < 5; i++) { Atelier.geste(j, new Reseau.Mains(i + 1, 0, true)); h.assertTrue(sac.getItem(i + 1).isEmpty(), suite[i] + " n'est pas montée"); }
        ItemStack s = sac.getItem(0); h.assertTrue(((BionItem) s.getItem()).id(s).equals("cubion") && Paquet.contenu(Paquet.de(s)).size() == 4, "pas un cubion garni : " + s);
        Atelier.geste(j, new Reseau.Mains(0, 0, false)); h.assertTrue(((BionItem) sac.getItem(0).getItem()).id(sac.getItem(0)).equals("cubion"), "ouvert alors qu'il est garni");
        for (int i = 4; i > 0; i--) Atelier.geste(j, new Reseau.Mains(i, 0, false)); Atelier.geste(j, new Reseau.Mains(0, 0, false)); int n = 0; for (ItemStack x : sac.items) if (x.is(Registre.PIECE.get())) n += x.getCount();
        h.assertTrue(n == 6, "il manque des pièces : " + n); partir(j); h.succeed();
    }
    @GameTest(template = "vide") public static void ne_depasse_pas(GameTestHelper h) {
        CadreBE b = cadre(h, P, "bion_micro");
        h.assertFalse(b.libre(new Pose("bion_micro", 62, 0, 0, NORD)), "dépasse du bloc"); h.assertFalse(b.libre(new Pose("bion_micro", 30, 2, 30, NORD)), "chevauche"); h.assertFalse(b.libre(new Pose("bion_micro", 27, 5, 28, NORD)), "traverse la cage"); h.assertTrue(b.libre(new Pose("bion_micro", 25, 0, 28, NORD)), "contre la cage"); h.succeed();
    }
    @GameTest(template = "vide") public static void un_ancien_monde_se_relit(GameTestHelper h) {
        var r = h.getLevel().registryAccess(); var t = new net.minecraft.nbt.CompoundTag(); var l = new net.minecraft.nbt.ListTag(); var o = new net.minecraft.nbt.CompoundTag();
        o.putString("id", "bion_interface"); o.putByteArray("p", new byte[]{2, 0, 4, 3}); l.add(o); t.put("poses", l); t.putBoolean("coque", true);
        CadreBE c = new CadreBE(h.absolutePos(P), Registre.CADRE.get().defaultBlockState()); c.loadWithComponents(t, r);
        h.assertTrue(c.poses().size() == 2 && c.poses().get(0).pose.contient(c.poses().get(1).pose) && c.poses().get(1).pose.dir() == Direction.SOUTH, "" + c.poses().size()); h.succeed();
    }
    private static Grille.Cible viser(GameTestHelper h, ServerPlayer j, Vec3 v, Direction n, BlockPos b, Vec3 regard) { return Grille.viser(h.getLevel(), new BlockHitResult(v, n, b, false), regard, j, j.getMainHandItem(), false); }
    @GameTest(template = "vide") public static void poser_prendre_reposer(GameTestHelper h) {
        h.setBlock(P, Blocks.STONE); ServerPlayer j = joueur(h); var main = net.minecraft.world.InteractionHand.MAIN_HAND; BlockPos a = h.absolutePos(P), pos = a.above(); Vec3 v = Vec3.atLowerCornerOf(a).add(.3, 1, .7);
        // un cubion sur la pierre, un autre visé de travers contre lui : l'aimant l'aligne
        ItemStack s = CadreBE.objet("cubion"); s.setCount(2); j.setItemInHand(main, s);
        var t = viser(h, j, v, Direction.UP, a, new Vec3(0, -1, 0)); h.assertTrue(t.ok() && BionItem.poser(j, t.pos(), t.pose()), "cubion refusé"); h.assertTrue(s.getCount() == 1, "objet pas consommé"); h.assertFalse(BionItem.poser(j, t.pos(), t.pose()), "posé deux fois au même endroit");
        Pose un = t.pose(); Vec3 cote = Vec3.atLowerCornerOf(pos).add(un.max(Direction.Axis.X) / 64.0, .05, (un.min(Direction.Axis.Z) + 6) / 64.0);
        var t2 = viser(h, j, cote, Direction.EAST, pos, new Vec3(-1, 0, 0)); h.assertTrue(t2.ok() && t2.pose().x() == un.x() + 8 && t2.pose().z() == un.z() && t2.pose().y() == 0, "pas aligné : " + t2.pose());
        // un bion visé à travers la cage se range au fond, dedans
        s = CadreBE.objet("bion_gyro"); j.setItemInHand(main, s); Vec3 dessus = Vec3.atLowerCornerOf(pos).add((un.x() + 3) / 64.0, 8 / 64.0, (un.z() + 3) / 64.0);
        t = viser(h, j, dessus, Direction.UP, pos, new Vec3(0, -1, 0)); h.assertTrue(t.ok() && un.contient(t.pose()) && t.pose().y() == 0 && BionItem.poser(j, t.pos(), t.pose()), "pas au fond : " + t.pose());
        // une face se clipse sur le côté visé, une deuxième au même endroit va devant
        j.setItemInHand(main, CadreBE.objet("face_rgb")); t = viser(h, j, dessus, Direction.UP, pos, new Vec3(0, -1, 0)); h.assertTrue(t.ok() && un.contient(t.pose()) && t.pose().dir() == Direction.UP && t.pose().y() == 7 && BionItem.poser(j, t.pos(), t.pose()), "face : " + t.pose());
        // on prend le cubion dans les mains : il garde tout, on le tourne, on le repose
        CadreBE b = h.getBlockEntity(P.above()); j.setItemInHand(main, ItemStack.EMPTY); h.getBlockState(P.above()).useWithoutItem(h.getLevel(), j, new BlockHitResult(Vec3.atLowerCornerOf(pos).add((un.x() + 4) / 64.0, .002, un.z() / 64.0), Direction.NORTH, pos, false));
        ItemStack k = j.getMainHandItem(); h.assertTrue(k.is(CadreBE.objet("cubion").getItem()) && Paquet.contenu(Paquet.de(k)).size() == 2, "pas pris avec son contenu : " + k); h.assertBlockPresent(Blocks.AIR, P.above());
        int r = Rot.de(Direction.DOWN) + 1; k.set(Registre.ROT.get(), r); t = viser(h, j, v, Direction.UP, a, new Vec3(0, -1, 0)); h.assertTrue(t.pose().rot() == r && t.ok() && BionItem.poser(j, t.pos(), t.pose()), "pas reposé");
        b = h.getBlockEntity(P.above()); h.assertTrue(b.poses().size() == 3 && un(b, "face_rgb").pose.dir() != Direction.UP, "le contenu n'a pas tourné"); for (Posee q : b.poses()) h.assertTrue(q == b.poses().get(0) || b.poses().get(0).pose.contient(q.pose), "sorti de la cage : " + q.pose);
        CadreBlock.decrocher(j, pos, un(b, "bion_gyro").pose); h.assertTrue(b.poses().size() == 2 && j.getInventory().countItem(CadreBE.objet("bion_gyro").getItem()) == 1, "décroché " + b.poses().size() + " " + j.getInventory().items); partir(j); h.succeed();
    }
    @GameTest(template = "vide") public static void un_clic_retire_une_seule_piece(GameTestHelper h) {
        String[] d = {"bion_micro", "bion_gyro", "bion_radio", "bion_interface"}; CadreBE b = cadre(h, P, d); BlockPos pos = h.absolutePos(P); ServerPlayer j = joueur(h);
        for (int i = 0; b.poses().size() > 1; i++) {
            // la frame d'abord, puis chaque bion
            var avant = b.poses().stream().map(x -> x.pose).toList(); Pose q = avant.get(0); CadreBlock.decrocher(j, pos, q); var apres = b.poses().stream().map(x -> x.pose).toList();
            h.assertTrue(apres.equals(avant.subList(1, avant.size())), "tour " + i + " : parti avec " + q.id() + " : " + (avant.size() - apres.size() - 1));
            h.assertTrue(j.getInventory().items.stream().anyMatch(x -> x.getItem() == CadreBE.objet(q.id()).getItem() && Paquet.contenu(Paquet.de(x)).isEmpty()), q.id() + " pas rendu, ou garni");
            if (i == 0) { h.assertTrue(b.ajouter(q), "la frame ne se remet pas autour des bions"); b.retirerSeule(b.trouver(q)); }
        }
        // en créatif, le jeu demande au serveur de casser tout le bloc
        j.setGameMode(GameType.CREATIVE); j.gameMode.handleBlockBreakAction(pos, net.minecraft.network.protocol.game.ServerboundPlayerActionPacket.Action.START_DESTROY_BLOCK, Direction.UP, 320, 0); h.assertTrue(b.poses().size() == 1 && !h.getLevel().getBlockState(pos).isAir(), "en créatif, tout part"); j.setGameMode(GameType.SURVIVAL);
        CadreBlock.decrocher(j, pos, b.poses().get(0).pose); h.assertTrue(h.getLevel().getBlockState(pos).isAir(), "le bloc vide reste"); partir(j); h.succeed();
    }
    @GameTest(template = "vide") public static void un_poteau_se_prend_par_le_haut(GameTestHelper h) {
        BlockPos a = elec(h, Courant.Genre.POTEAU, 1, 1), g = elec(h, Courant.Genre.GENERATEUR, 3, 1); var l = h.getLevel(); ServerPlayer j = joueur(h); j.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, new ItemStack(Registre.CABLE.get(), 4));
        h.assertTrue(l.getBlockState(a.above()).getBlock() instanceof PoteauHaut, "pas de haut"); for (BlockPos p : new BlockPos[]{g, a.above()}) l.getBlockState(p).useItemOn(j.getMainHandItem(), l, j, net.minecraft.world.InteractionHand.MAIN_HAND, new net.minecraft.world.phys.BlockHitResult(Vec3.atCenterOf(p), Direction.UP, p, false));
        h.assertTrue(j.getMainHandItem().getCount() == 3 && Courant.de(l).noeud(a).relieA(g), "pas accroché par le haut");
        Registre.CABLE.get().use(l, j, net.minecraft.world.InteractionHand.MAIN_HAND); h.assertTrue(j.getMainHandItem().has(Registre.DEBUT.get()), "un clic à côté lâche le câble");
        j.gameMode.destroyBlock(a.above()); h.assertTrue(l.getBlockState(a).isAir() && l.getBlockState(a.above()).isAir(), "cassé par le haut, il en reste"); l.setBlockAndUpdate(g, Blocks.AIR.defaultBlockState()); partir(j); h.succeed();
    }
    @GameTest(template = "vide") public static void personne_dedans(GameTestHelper h) {
        ServerPlayer j = joueur(h); h.setBlock(P.north().below(), Blocks.STONE); j.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, CadreBE.objet("cubion"));
        h.assertFalse(BionItem.poser(j, j.blockPosition(), new Pose("cubion", 28, 0, 28, NORD)), "posé dans quelqu'un"); h.assertFalse(BionItem.poser(j, j.blockPosition().above(40), new Pose("cubion", 28, 0, 28, NORD)), "posé à 40 blocs"); h.assertFalse(BionItem.poser(j, j.blockPosition().east(), new Pose("cubion", 60, 0, 28, NORD)), "hors du bloc"); h.assertFalse(BionItem.poser(j, j.blockPosition().east(), new Pose("nid", 0, 0, 0, NORD)), "autre objet que celui en main"); partir(j); h.succeed();
    }
    @GameTest(template = "vide", timeoutTicks = 100) public static void le_micro_allume_puis_s_eteint(GameTestHelper h) {
        CadreBE b = cadre(h, P, 56, 0, "bion_micro", "face_rgb"); CadreBE v = cadre(h, P.east(), 0, 0, "face_rgb"), loin = cadre(h, P.east(2), 28, 0, "face_rgb");
        h.runAfterDelay(5, () -> { h.getLevel().gameEvent(null, GameEvent.BLOCK_PLACE, h.absolutePos(P.south(2))); });
        h.runAfterDelay(8, () -> { h.assertTrue(b.actif() && v.actif(), "sourd, ou le voisin n'a rien reçu"); h.assertBlockProperty(P, CadreBlock.LUMIERE, 13); h.assertFalse(loin.actif(), "allumé sans contact"); });
        h.runAfterDelay(70, () -> { h.assertBlockProperty(P, CadreBlock.ACTIF, false); h.assertBlockProperty(P.east(), CadreBlock.LUMIERE, 0); h.succeed(); });
    }
    @GameTest(template = "vide", timeoutTicks = 100) public static void la_radio_porte(GameTestHelper h) {
        CadreBE a = cadre(h, new BlockPos(0, 1, 0), "bion_radio"), b = cadre(h, new BlockPos(4, 1, 4), "bion_radio");
        a.impulsion(a.poses().get(0), 40); h.assertTrue(b.actif(), "pas reçu"); h.runAfterDelay(60, () -> { h.assertFalse(a.actif() || b.actif(), "boucle radio"); h.succeed(); });
    }
    @GameTest(template = "vide") public static void l_interface_bascule_le_groupe(GameTestHelper h) {
        CadreBE a = cadre(h, P, 0, 56, "bion_interface"), b = cadre(h, P.above(), 0, 0); a.basculer(a.poses().get(0)); h.assertTrue(b.actif(), "voisin"); a.basculer(a.poses().get(0)); h.assertFalse(a.actif() || b.actif(), "resté allumé"); h.succeed();
    }
    @GameTest(template = "vide", timeoutTicks = 400, skyAccess = true) public static void le_vaisseau_livre(GameTestHelper h) {
        ServerPlayer j = joueur(h); Banque q = Banque.de(j.server); long avant = q.solde(j.getUUID()); BlockPos ou = h.absolutePos(P);
        h.assertTrue(Magasin.commander(j, Map.of("xiao_s3", 2, "micro", 1), ou.getX(), ou.getZ(), 10) == null, "refusée");
        h.assertTrue(q.solde(j.getUUID()) == avant - 135, "prix"); h.assertTrue(Magasin.commander(j, Map.of("xiao_s3", -5), 0, 0) != null, "négatif accepté"); h.assertTrue(Magasin.commander(j, Map.of("batterie", 64), 0, 0) != null, "à crédit");
        h.succeedWhen(() -> {
            BlockPos c = null; for (int y = 0; y < 5; y++) if (h.getBlockState(P.atY(y)).is(Registre.COLIS.get())) c = P.atY(y);
            h.assertTrue(c != null, "pas de colis"); ColisBE k = h.getBlockEntity(c); h.assertTrue(k.contenu.get("xiao_s3") == 2 && k.contenu.get("micro") == 1, "contenu"); h.assertTrue(q.commandes.stream().noneMatch(x -> x.a().equals(j.getUUID())), "commande pas rayée");
            h.getBlockState(c).useWithoutItem(h.getLevel(), j, new BlockHitResult(Vec3.atCenterOf(h.absolutePos(c)), Direction.UP, h.absolutePos(c), false));
            h.assertTrue(j.getInventory().countItem(CadreBE.objet("xiao_s3").getItem()) == 2, "pas reçu"); h.assertBlockPresent(Blocks.AIR, c); partir(j);
        });
    }
    @GameTest(template = "vide") public static void l_etal_vend(GameTestHelper h) {
        ServerPlayer j = joueur(h); Banque q = Banque.de(j.server); UUID vendeur = UUID.randomUUID();
        h.setBlock(P, Registre.ETAL.get()); EtalBE e = h.getBlockEntity(P); e.a = vendeur; e.article = CadreBE.objet("bion_micro"); e.stock = 3; e.prix = 100; long a = q.solde(j.getUUID()), b = q.solde(vendeur);
        h.assertTrue(EtalBlock.acheter(j, e, 2, 100) == null, "refusé"); h.assertTrue(q.solde(j.getUUID()) == a - 200 && q.solde(vendeur) == b + 200 && e.stock == 1, "compte faux");
        h.assertTrue(EtalBlock.acheter(j, e, 2, 100) != null, "stock négatif"); h.assertTrue(EtalBlock.acheter(j, e, 1, 1) != null, "prix du client cru"); h.assertTrue(j.getInventory().countItem(CadreBE.objet("bion_micro").getItem()) == 2, "objets"); partir(j); h.succeed();
    }
    @GameTest(template = "vide") public static void vendre_au_magasin(GameTestHelper h) {
        ServerPlayer j = joueur(h); Banque q = Banque.de(j.server); long a = q.solde(j.getUUID()); for (int i = 0; i < 2; i++) j.getInventory().add(new ItemStack(Items.DIAMOND, 64));
        Magasin.vendre(j, "diamond"); h.assertTrue(q.solde(j.getUUID()) == a + 1000 && j.getInventory().countItem(Items.DIAMOND) == 103, "plafond du jour : " + (q.solde(j.getUUID()) - a)); h.assertTrue(Magasin.vendre(j, "diamond") != null, "plafond dépassé"); h.assertTrue(Magasin.vendre(j, "dirt") != null, "terre rachetée"); partir(j); h.succeed();
    }
    private static void tuyau(GameTestHelper h, ServerPlayer j, BlockPos p) {
        BlockPos a = h.absolutePos(p); ItemStack s = new ItemStack(Registre.O_TUYAU.get()); j.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, s);
        var c = new net.minecraft.world.item.context.BlockPlaceContext(j, net.minecraft.world.InteractionHand.MAIN_HAND, s, new BlockHitResult(Vec3.atCenterOf(a), Direction.UP, a, true)); h.assertTrue(((BlockItem) s.getItem()).place(c).consumesAction(), "tuyau pas posé en " + p);
    }
    private static String liens(GameTestHelper h, BlockPos p) { StringBuilder b = new StringBuilder(); for (Direction d : Direction.values()) b.append(switch (TuyauBlock.lien(h.getBlockState(p), d)) { case NON -> '.'; case RELIE -> '+'; case COUPE -> 'x'; }); return b.toString(); }
    /** Ordre des côtés : bas haut nord sud ouest est. */
    @GameTest(template = "vide") public static void couper_un_tuyau_et_s_en_souvenir(GameTestHelper h) {
        ServerPlayer j = joueur(h); BlockPos a = new BlockPos(1, 2, 2), b = a.east(), c = b.south(), d = b.above();
        tuyau(h, j, a); tuyau(h, j, b); tuyau(h, j, c); tuyau(h, j, d);
        h.assertTrue(liens(h, a).equals(".....+") && liens(h, b).equals(".+.++.") && liens(h, c).equals("..+...") && liens(h, d).equals("+....."), "connexions seules : " + liens(h, b));
        // la clé, à la main, sur le bras ouest de b
        ItemStack s = new ItemStack(Registre.CLE.get()); j.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, s); BlockPos o = h.absolutePos(b);
        Runnable cle = () -> { j.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, s); s.useOn(new net.minecraft.world.item.context.UseOnContext(j, net.minecraft.world.InteractionHand.MAIN_HAND, new BlockHitResult(Vec3.atCenterOf(o).add(-.3, .04, 0), Direction.UP, o, false))); };
        cle.run(); h.assertTrue(liens(h, a).equals(".....x") && liens(h, b).equals(".+.+x."), "pas coupé, ou trop : " + liens(h, a) + " " + liens(h, b));
        // poser autour ne la recrée pas ; enlever et reposer le voisin non plus
        tuyau(h, j, a.above()); h.assertTrue(liens(h, a).equals(".+...x") && liens(h, a.above()).equals("+....+"), "voisin neuf : " + liens(h, a) + " " + liens(h, a.above()));
        h.setBlock(a, Blocks.AIR); tuyau(h, j, a); h.assertTrue(liens(h, a).equals(".+...x"), "coupure oubliée : " + liens(h, a));
        cle.run(); h.assertTrue(liens(h, a).equals(".+...+") && liens(h, b).equals(".+.++."), "pas remis : " + liens(h, a) + " " + liens(h, b)); h.setBlock(d, Blocks.AIR); h.assertTrue(liens(h, b).equals("...++."), "bras fantôme : " + liens(h, b)); partir(j); h.succeed();
    }
    /** Il suit les connexions : le coude oui, la coupure non, il s'arrête au bout, et il revient quand on le lui dit. */
    @GameTest(template = "vide", timeoutTicks = 300) public static void le_cubion_suit_les_connexions(GameTestHelper h) {
        ServerPlayer j = joueur(h); j.setPos(j.getX(), j.getY() + 4, j.getZ()); for (int x = 0; x < 4; x++) tuyau(h, j, new BlockPos(x, 2, 1)); tuyau(h, j, new BlockPos(3, 2, 2)); tuyau(h, j, new BlockPos(3, 2, 3)); tuyau(h, j, new BlockPos(3, 2, 4)); partir(j);
        h.assertTrue(TuyauBlock.basculer(h.getLevel(), h.absolutePos(new BlockPos(3, 2, 3)), Direction.SOUTH), "coupure");
        CubionTuyau c = new CubionTuyau(Registre.CUBION_TUYAU.get(), h.getLevel()); c.poserSur(h.absolutePos(new BlockPos(0, 2, 1))); c.garnir(1, 2); c.aller(1, 0); h.getLevel().addFreshEntity(c); Vec3 o = c.position(); double[] vu = new double[3]; Vec3[] avant = {o};
        h.onEachTick(() -> { Vec3 p = c.position(); vu[0] = Math.max(vu[0], p.x - o.x); vu[1] = Math.max(vu[1], p.z - o.z); vu[2] = Math.max(vu[2], p.distanceTo(avant[0])); avant[0] = p; });
        h.runAfterDelay(110, () -> { h.assertTrue(c.marche() == 0, "il ne s'arrête pas au bout"); c.aller(-1, 0); });
        h.runAfterDelay(225, () -> { h.assertTrue(c.isAlive() && c.marche() == 0 && Math.abs(vu[0] - 3) < .1 && Math.abs(vu[1] - 2) < .1, "allé à " + vu[0] + " " + vu[1]); h.assertTrue(vu[2] < .051, "saut de " + vu[2]); h.assertTrue(c.position().distanceTo(o) < 1, "pas revenu : " + c.position().subtract(o)); c.discard(); h.succeed(); });
    }
    private static ItemStack garni(Pose... l) { List<Posee> d = new java.util.ArrayList<>(); for (Pose p : l) d.add(new Posee(p)); return Paquet.fermer(new Posee(new Pose("cubion", 0, 0, 0, NORD)), d); }
    /** Construire : la frame autour du tuyau, une face, l'autre. Il faut la A et la B. */
    @GameTest(template = "vide", timeoutTicks = 200) public static void le_cubion_sur_tuyau_se_construit(GameTestHelper h) {
        var l = h.getLevel(); ServerPlayer j = joueur(h); var M = net.minecraft.world.InteractionHand.MAIN_HAND; j.setPos(j.getX(), j.getY() + 4, j.getZ()); for (int x = 0; x < 5; x++) tuyau(h, j, new BlockPos(x, 2, 1)); BlockPos p = h.absolutePos(new BlockPos(2, 2, 1));
        // un bion en plein milieu : le tuyau ne passe pas ; dans un coin, il reste
        ItemStack plein = garni(new Pose("bion_nfc", 2, 2, 2, NORD)); h.assertTrue(CubionTuyau.poser(l, p, j, plein) == net.minecraft.world.InteractionResult.FAIL && plein.getCount() == 1, "tuyau à travers un bion");
        ItemStack f = garni(new Pose("bion_radio", 0, 0, 0, NORD)); if (f.isEmpty()) h.fail("?"); f = garni(new Pose("bion_interface", 0, 0, 0, NORD)); CubionTuyau.poser(l, p, j, f); h.assertTrue(f.isEmpty(), "frame pas posée");
        CubionTuyau c = l.getEntitiesOfClass(CubionTuyau.class, new net.minecraft.world.phys.AABB(p)).get(0); Vec3 o = c.position(); h.assertTrue(c.contenu().size() == 1 && c.contenu().get(0).pose.id().equals("bion_interface"), "contenu perdu"); c.ordre(j, 'a'); h.assertTrue(c.marche() == 0, "roule sans face");
        Vec3 d = Vec3.atLowerCornerOf(c.devant().getNormal()).scale(.1).add(0, .06, 0); j.setItemInHand(M, CadreBE.objet("face_tuyau_a").copyWithCount(2)); c.interactAt(j, d, M); c.ordre(j, 'a'); h.assertTrue(c.face(0) == 1 && c.face(1) == 0 && c.marche() == 0, "roule avec une face"); c.interactAt(j, d, M); c.ordre(j, 'a'); c.ordre(j, 'd'); h.assertTrue(c.face(1) == 1 && c.marche() == 0 && c.tourne() == 0 && j.getMainHandItem().isEmpty(), "roule avec deux faces pareilles");
        c.garnir(1, 0); j.setItemInHand(M, CadreBE.objet("face_tuyau_b")); c.interactAt(j, d, M); c.ordre(j, 'a'); c.ordre(j, 'd'); h.assertTrue(c.roule() && c.marche() == 1 && c.tourne() == 1, "A + B ne roule pas");
        h.runAfterDelay(20, () -> { h.assertTrue(Math.abs(c.position().distanceTo(o) - 1) < .11 && Math.abs(c.angle(1)) > 100, "avancé de " + c.position().distanceTo(o) + ", tourné de " + c.angle(1));
            var t = new net.minecraft.nbt.CompoundTag(); c.save(t); CubionTuyau e = (CubionTuyau) net.minecraft.world.entity.EntityType.create(t, l).orElseThrow(); h.assertTrue(e.roule() && e.marche() == 1 && e.tourne() == 1 && e.contenu().size() == 1 && Math.abs(net.minecraft.util.Mth.wrapDegrees(e.angle(1) - c.angle(1))) < .01, "pas sauvegardé");
            // démonté en marche : il s'arrête là, les pièces reviennent une par une
            j.setPos(c.position().add(0, -1.5, 1)); j.lookAt(net.minecraft.commands.arguments.EntityAnchorArgument.Anchor.EYES, c.position().add(0, .06, 0)); j.getInventory().clearContent(); j.setGameMode(net.minecraft.world.level.GameType.SURVIVAL); var coup = l.damageSources().playerAttack(j);
            c.hurt(coup, 1); h.assertTrue(!c.isRemoved() && c.marche() == 0 && c.tourne() == 0, "roule encore démonté"); c.hurt(coup, 1); h.assertTrue(!c.isRemoved(), "tout retiré d'un coup"); c.hurt(coup, 1); h.assertTrue(c.isRemoved(), "frame restée");
            int n = 0; for (ItemStack s : j.getInventory().items) if (!s.isEmpty()) { n++; if (s.is(CadreBE.objet("cubion").getItem())) h.assertTrue(Paquet.contenu(Paquet.de(s)).size() == 1, "bion perdu"); } h.assertTrue(n == 3, "revenu : " + n); partir(j); h.succeed(); });
    }
    /** La redstone sur son tuyau, puis un ancien cubion d'avant la 0.13. */
    @GameTest(template = "vide", timeoutTicks = 100) public static void le_cubion_sur_tuyau_ecoute_la_redstone(GameTestHelper h) {
        var l = h.getLevel(); ServerPlayer j = joueur(h); j.setPos(j.getX(), j.getY() + 4, j.getZ()); for (int x = 0; x < 5; x++) tuyau(h, j, new BlockPos(x, 2, 1)); partir(j); BlockPos r = new BlockPos(0, 3, 1);
        CubionTuyau c = new CubionTuyau(Registre.CUBION_TUYAU.get(), l); c.poserSur(h.absolutePos(new BlockPos(0, 2, 1))); c.garnir(2, 1); l.addFreshEntity(c); Vec3 o = c.position();
        h.runAfterDelay(10, () -> { h.assertTrue(c.position().equals(o), "parti tout seul"); h.setBlock(r, Blocks.REDSTONE_BLOCK); });
        h.runAfterDelay(30, () -> { h.assertTrue(c.marche() != 0 && c.position().distanceTo(o) > .5, "la redstone ne le fait pas partir"); c.basculer(); Vec3 v = c.position(); h.assertTrue(c.marche() == 0, "un signal ne l'arrête pas");
            var t = new net.minecraft.nbt.CompoundTag(); c.save(t); for (String k : List.of("faces", "contenu", "m", "sens")) t.remove(k); t.putBoolean("marche", true); CubionTuyau e = (CubionTuyau) net.minecraft.world.entity.EntityType.create(t, l).orElseThrow(); h.assertTrue(e.roule() && e.marche() != 0 && e.face(0) == 1 && e.face(1) == 2, "ancien cubion perdu"); c.discard(); h.succeed(); });
    }
    @GameTest(template = "vide") public static void mille_bions_dorment(GameTestHelper h) {
        for (int i = 0; i < 25; i++) { h.setBlock(new BlockPos(i % 5, 1, i / 5), Registre.CADRE.get()); CadreBE c = h.getBlockEntity(new BlockPos(i % 5, 1, i / 5)); for (int k = 0; k < 64; k++) c.ajouter(new Pose("cubion", (k & 7) * 8, 0, (k >> 3) * 8, NORD)); }
        CadreBE b = h.getBlockEntity(P); int n = b.relies(b.poses().get(0)).size(); double ms = 1e9; for (int i = 0; i < 40; i++) { long t = System.nanoTime(); b.basculer(b.poses().get(0)); ms = Math.min(ms, (System.nanoTime() - t) / 1e6); }
        h.assertTrue(n == 1600, "reliés " + n);
        System.out.println("[nexus] basculer un tapis de 1600 cubions : " + ms + " ms"); h.assertTrue(ms < 10, ms + " ms"); h.succeed();
    }

    // --- les univers : tout ce qui suit vient de mod/essais-univers, aucune ligne de Java par pièce ------------------------------
    @GameTest(template = "vide", timeoutTicks = 80) public static void une_piece_venue_d_un_fichier(GameTestHelper h) {
        var d = Catalogue.bion("essai:balise"); h.assertTrue(d != null && d.nom().equals("Balise d'essai") && Arrays.equals(d.cases(), new int[]{4, 6, 2}), "pas lue");
        ServerPlayer j = joueur(h); var main = net.minecraft.world.InteractionHand.MAIN_HAND; h.setBlock(P.below(), Blocks.STONE); BlockPos p = h.absolutePos(P);
        ItemStack s = CadreBE.objet("essai:balise"); j.setItemInHand(main, s);
        h.assertTrue(BionItem.poser(j, p, new Pose("essai:balise", 10, 0, 10, NORD)), "pas posée"); CadreBE b = h.getBlockEntity(P);
        Posee x = un(b, "essai:balise"); h.assertTrue(x.pose.max(Direction.Axis.Y) == 6 && x.pose.max(Direction.Axis.Z) == 12, "pas à sa taille");
        Univers.faire("utiliser", "essai:balise", h.getLevel(), Vec3.atCenterOf(p), j, b, x);
        h.assertTrue(x.on && b.getBlockState().getValue(CadreBlock.LUMIERE) == 13 && j.hasEffect(net.minecraft.world.effect.MobEffects.MOVEMENT_SPEED), "sans effet");
        var r = h.getLevel().registryAccess(); CadreBE c = new CadreBE(p, b.getBlockState()); c.loadWithComponents(b.saveWithoutMetadata(r), r); h.assertTrue(c.a("essai:balise"), "perdue à la sauvegarde");
        ItemStack k = b.retirer(x); h.assertTrue(ItemStack.isSameItemSameComponents(k, CadreBE.objet("essai:balise")), "revenue différente : " + k); partir(j); h.succeed();
    }
    @GameTest(template = "vide") public static void l_univers_decide(GameTestHelper h) {
        ServerPlayer j = joueur(h); var l = h.getLevel(); Vec3 v = j.position();
        h.assertTrue(Univers.faire("utiliser", "autre:cloche", l, v, j, null, null) && j.hasEffect(net.minecraft.world.effect.MobEffects.GLOWING) && !j.hasEffect(net.minecraft.world.effect.MobEffects.POISON), "la règle par étiquette doit remplacer l'effet d'origine");
        h.assertTrue(Univers.faire("utiliser", "minecraft:stick", l, v, j, null, null) && j.hasEffect(net.minecraft.world.effect.MobEffects.LEVITATION), "un objet du jeu"); h.assertFalse(Univers.faire("utiliser", "minecraft:dirt", l, v, j, null, null), "rien prévu pour la terre");
        var r = h.getLevel().getRecipeManager().byKey(net.minecraft.resources.ResourceLocation.parse("essai:balise")); h.assertTrue(r.isPresent() && CadreBE.objet("essai:balise").getComponents().equals(r.get().value().getResultItem(l.registryAccess()).getComponents()), "la recette de l'univers manque");
        partir(j); h.succeed();
    }
    @GameTest(template = "vide") public static void un_fichier_faux_est_refuse(GameTestHelper h) {
        for (String s : new String[]{"{\"mm\":32}", "{\"mm\":2000,\"boites\":[[0,0,0,1,1,1,\"#ffffff\"]]}", "{\"mm\":32,\"boites\":[[0,0,0,40,1,1,\"#ffffff\"]]}", "{\"mm\":32,\"boites\":[[0,0,0,1,1,1,\"rouge\"]]}",
            "{\"mm\":32,\"boites\":[[0,0,0,1,1,1,\"#ffffff\"]],\"effets\":[{\"quand\":\"utiliser\",\"fait\":[{\"action\":\"exploser_le_serveur\"}]}]}"}) {
            try { Univers.def("essai:faux", com.google.gson.JsonParser.parseString(s).getAsJsonObject()); } catch (IllegalStateException e) { h.assertTrue(e.getMessage().contains("essai:faux"), "message flou : " + e.getMessage()); continue; }
            h.fail("accepté : " + s);
        }
        h.succeed();
    }
    @GameTest(template = "vide") public static void entrer_et_sortir_se_reglent_a_part(GameTestHelper h) {
        String m = "minecraft:overworld", c = "essai:clos", n = "essai:nasse";
        h.assertTrue(!Acces.entre(m, c, Acces.SIMPLE) && !Acces.entre(c, m, Acces.SIMPLE) && Acces.entre(m, c, Acces.TABLETTE) && Acces.entre(c, m, Acces.TABLETTE), "tablette seulement, dans les deux sens");
        h.assertTrue(Acces.entre(m, n, Acces.SIMPLE) && !Acces.entre(n, m, Acces.TABLETTE) && Acces.entre(c, c, Acces.SIMPLE) && Acces.entre(m, "minecraft:the_nether", Acces.SIMPLE), "une nasse, et le reste ouvert"); h.succeed();
    }
    @GameTest(template = "vide") public static void fermer_une_porte_de_tablette_ferme_son_double(GameTestHelper h) {
        var l = h.getLevel(); Vec3 a = h.absoluteVec(new Vec3(1.5, 1, 1.5)), b = h.absoluteVec(new Vec3(1.5, 1, 4.5)); Porte[] d = new Porte[4]; var j = h.makeMockPlayer(net.minecraft.world.level.GameType.CREATIVE);
        for (int i = 0; i < 2; i++) { d[2 * i] = Porte.ouvrirPaire(l, a, 0, Adresse.ici(l, b)); Porte p = d[2 * i]; d[2 * i + 1] = l.getEntitiesOfClass(Porte.class, new net.minecraft.world.phys.AABB(b, b).inflate(4), x -> x != p && !java.util.Arrays.asList(d).contains(x)).stream().findFirst().orElse(null); h.assertTrue(d[2 * i + 1] != null, "pas de double"); }
        Porte seule = Porte.ouvrir(l, a, 0, Acces.SIMPLE, Adresse.ici(l, b)); var dort = new net.minecraft.nbt.CompoundTag(); d[1].save(dort);
        d[0].hurt(l.damageSources().playerAttack(j), 1);
        h.startSequence().thenExecuteAfter(3, () -> { h.assertTrue(d[0].isRemoved() && d[1].isRemoved(), "le double est resté"); h.assertTrue(!d[2].isRemoved() && !d[3].isRemoved() && !seule.isRemoved(), "les autres portes aussi se sont fermées"); d[3].hurt(l.damageSources().playerAttack(j), 1);
            // le double était dans un endroit pas chargé : il revient tel qu'il a été sauvé
            Porte r = (Porte) net.minecraft.world.entity.EntityType.create(dort, l).orElseThrow(); r.setUUID(java.util.UUID.randomUUID()); l.addFreshEntity(r); d[1] = r;
        }).thenExecuteAfter(3, () -> { h.assertTrue(d[2].isRemoved() && d[3].isRemoved(), "dans l'autre sens, non"); h.assertTrue(d[1].isRemoved(), "le double pas chargé est revenu"); h.assertTrue(!seule.isRemoved(), "la porte simple s'est fermée"); seule.discard(); }).thenSucceed();
    }
    @GameTest(template = "vide") public static void une_porte_et_son_double_sont_le_meme_cadre(GameTestHelper h) {
        var l = h.getLevel(); Vec3 a = h.absoluteVec(new Vec3(1.5, 1, 1.5)), b = h.absoluteVec(new Vec3(1.5, 1, 4.5)); Porte p = Porte.ouvrirPaire(l, a, 37, Adresse.ici(l, b));
        Porte d = l.getEntitiesOfClass(Porte.class, new net.minecraft.world.phys.AABB(b, b).inflate(1)).get(0); h.assertTrue(d.position().equals(Porte.arrivee(l, p.vers())) && d.getYRot() == 37 && Porte.arrivee(l, d.vers()).equals(p.position()), "décalées : " + d.position() + " " + p.position());
        // un objet lancé à travers ressort derrière le double, avec le même élan
        Vec3 n = Vec3.directionFromRotation(0, 37); var o = new net.minecraft.world.entity.item.ItemEntity(l, a.x + n.x * .3, a.y + .8, a.z + n.z * .3, new ItemStack(Items.DIAMOND), -n.x * .2, .1, -n.z * .2); o.setNoGravity(true); l.addFreshEntity(o);
        h.startSequence().thenExecuteAfter(2, () -> { Vec3 q = o.position().subtract(d.position()); h.assertTrue(q.length() < 2.5 && q.dot(n) < -.4 && o.getDeltaMovement().dot(n) < 0, "sorti du mauvais côté : " + q); o.discard(); p.fermer(); }).thenExecuteAfter(2, () -> h.assertTrue(d.isRemoved(), "double resté")).thenSucceed();
    }
    @GameTest(template = "vide") public static void un_mob_change_puis_redevient_lui_meme(GameTestHelper h) {
        var l = h.getLevel(); var p = new net.minecraft.world.entity.animal.Pig(net.minecraft.world.entity.EntityType.PIG, l); p.setPos(h.absoluteVec(Vec3.atBottomCenterOf(P))); p.equipSaddle(new ItemStack(Items.SADDLE), null); p.setHealth(3); l.addFreshEntity(p);
        var e = Voyage.changer(l, p); h.assertTrue(e instanceof Corps && p.isRemoved(), "pas de corps"); Corps c = (Corps) e; h.assertTrue(c.id().equals("minecraft:pig") && c.getMaxHealth() == 7 && c.allure().getBoolean("Saddle") && Math.abs(c.getBbWidth() - p.getBbWidth()) < .02, "allure perdue : " + c.allure());
        var t = new net.minecraft.nbt.CompoundTag(); c.save(t); Corps d = (Corps) net.minecraft.world.entity.EntityType.create(t, l).orElseThrow(); h.assertTrue(d.origine() != null && d.origine().getBoolean("Saddle") && d.origine().getFloat("Health") == 3, "origine perdue à la sauvegarde");
        c.discard(); h.succeed();
    }
    @GameTest(template = "vide") public static void deux_versions_de_la_meme_piece(GameTestHelper h) {
        var o = com.google.gson.JsonParser.parseString("{\"nom\":\"Autre\",\"mm\":32,\"boites\":[[0,0,0,32,32,32,\"#010203\"]]}").getAsJsonObject();
        String k = Univers.adopter("essai:balise", o); h.assertTrue(k.startsWith("essai:balise--") && Univers.base(k).equals("essai:balise") && k.equals(Univers.adopter("essai:balise", o)), "confondues : " + k);
        h.assertTrue(Univers.adopter("ailleurs:truc", o).equals("ailleurs:truc") && Univers.connue("ailleurs:truc") != null, "pas retenue"); h.succeed();
    }

    // --- électricité -------------------------------------------------------------------------------------------------
    private static BlockPos elec(GameTestHelper h, Courant.Genre g, int x, int z) { BlockPos p = new BlockPos(x, 1, z); h.setBlock(p, Registre.ELEC.get(g).get()); Courant.de(h.getLevel()).poser(h.absolutePos(p), g); return h.absolutePos(p); }
    private static void relier(GameTestHelper h, BlockPos... l) { for (int i = 1; i < l.length; i++) { String non = Courant.de(h.getLevel()).relier(l[i - 1], l[i]); h.assertTrue(non == null, "câble refusé : " + non); } }
    private static boolean lit(GameTestHelper h, BlockPos p) { return h.getLevel().getBlockState(p).getValue(ElecBlock.ALLUME); }
    @GameTest(template = "vide") public static void une_lampe_s_allume_et_rien_ne_recalcule(GameTestHelper h) {
        var l = h.getLevel(); Courant c = Courant.de(l); BlockPos g = elec(h, Courant.Genre.GENERATEUR, 0, 0), p = elec(h, Courant.Genre.POTEAU, 2, 2), a = elec(h, Courant.Genre.LAMPE, 4, 0), s = elec(h, Courant.Genre.PRISE, 4, 4);
        relier(h, g, p, a); relier(h, p, s); int[] n = {0};
        h.runAfterDelay(3, () -> { h.assertFalse(lit(h, a), "allumée sans combustible"); h.assertTrue(c.remplir(l, g, 40_000) == 40_000, "combustible"); });
        h.runAfterDelay(6, () -> { h.assertTrue(lit(h, a) && lit(h, s) && lit(h, g), "pas de courant"); h.assertTrue(l.getSignal(s, Direction.UP) == 15, "la prise ne commande rien"); n[0] = c.noeud(g).circuit.calculs; });
        h.runAfterDelay(46, () -> {
            h.assertTrue(c.noeud(g).circuit.calculs == n[0], "recalculé sans raison"); var v = c.vue(l, a); h.assertTrue(v.produit() == 60 && v.demande() == 60 && v.capacite() == 500 && v.machines() == 2, "chiffres : " + v);
            double e = Courant.maintenant(c.noeud(g), l.getGameTime()); h.assertTrue(e < 40_000 - 60 * 1.9 && e > 40_000 - 60 * 2.6, "brûlé : " + (40_000 - e)); h.destroyBlock(new BlockPos(2, 1, 2));
        });
        h.runAfterDelay(49, () -> { h.assertFalse(lit(h, a), "sans poteau"); h.assertTrue(c.noeud(a).cables.isEmpty(), "câble fantôme"); h.assertItemEntityCountIs(Registre.CABLE.get(), new BlockPos(2, 1, 2), 4, 3); h.succeed(); });
    }
    @GameTest(template = "vide") public static void trop_de_demande_le_disjoncteur_saute(GameTestHelper h) {
        var l = h.getLevel(); Courant c = Courant.de(l); BlockPos g = elec(h, Courant.Genre.GENERATEUR, 0, 0), i = elec(h, Courant.Genre.INTERRUPTEUR, 1, 0), p = elec(h, Courant.Genre.POTEAU, 2, 0), q = elec(h, Courant.Genre.POTEAU, 2, 2); c.remplir(l, g, 400_000);
        relier(h, g, p, i, q); BlockPos lampe = elec(h, Courant.Genre.LAMPE, 0, 2); relier(h, p, lampe); BlockPos[] s = new BlockPos[10];
        BlockPos r = elec(h, Courant.Genre.POTEAU, 2, 4); relier(h, q, r); for (int k = 0; k < 8; k++) { s[k] = elec(h, Courant.Genre.PRISE, k < 4 ? 3 : 4, k % 4); relier(h, k < 4 ? q : r, s[k]); }
        h.runAfterDelay(3, () -> { h.assertTrue(lit(h, s[0]) && lit(h, lampe), "410 W sur 500 doivent passer"); BlockPos x = elec(h, Courant.Genre.PRISE, 0, 4), y = elec(h, Courant.Genre.PRISE, 1, 4); relier(h, r, x, y); });
        h.runAfterDelay(6, () -> { var v = c.vue(l, g); h.assertTrue(v.etat() == 1 && v.demande() == 510 && !lit(h, lampe) && !lit(h, s[0]), "pas sauté : " + v); c.rearmer(c.noeud(g)); });
        h.runAfterDelay(9, () -> { h.assertTrue(c.vue(l, g).etat() == 1, "réarmé malgré la surcharge"); c.basculer(i, true); });
        h.runAfterDelay(12, () -> { h.assertFalse(lit(h, lampe), "se réarme tout seul"); c.rearmer(c.noeud(lampe)); });
        h.runAfterDelay(15, () -> { h.assertTrue(lit(h, lampe) && !lit(h, s[0]) && c.vue(l, g).demande() == 10, "l'interrupteur ne sépare pas"); h.succeed(); });
    }
    @GameTest(template = "vide") public static void la_batterie_prend_le_relais_puis_s_epuise(GameTestHelper h) {
        var l = h.getLevel(); Courant c = Courant.de(l); BlockPos g = elec(h, Courant.Genre.GENERATEUR, 0, 0), b = elec(h, Courant.Genre.BATTERIE, 2, 0), a = elec(h, Courant.Genre.LAMPE, 4, 0); relier(h, g, b, a);
        c.remplir(l, g, 210); // une seconde à 210 W : 200 dans la batterie, 10 dans la lampe
        h.runAfterDelay(10, () -> h.assertTrue(c.vue(l, b).charge() == 200, "ne charge pas : " + c.vue(l, b)));
        h.runAfterDelay(30, () -> { var v = c.vue(l, b); h.assertTrue(lit(h, a) && v.charge() == -10 && v.piles() > 150 && v.piles() <= 200, "relais : " + v); var n = c.noeud(b); c.aJour(l); c.basculer(g, true);
            n.energie = 6; n.circuit.t0 = l.getGameTime(); });
        h.runAfterDelay(55, () -> { h.assertFalse(lit(h, a), "la batterie vide éclaire encore"); h.assertTrue(c.vue(l, a).etat() == 2, "pas de saut quand il n'y a plus rien"); h.succeed(); });
    }
    @GameTest(template = "vide") public static void le_courant_se_sauvegarde(GameTestHelper h) {
        var l = h.getLevel(); Courant c = Courant.de(l); BlockPos g = elec(h, Courant.Genre.GENERATEUR, 0, 0), b = elec(h, Courant.Genre.BATTERIE, 2, 0), i = elec(h, Courant.Genre.INTERRUPTEUR, 4, 0); relier(h, g, b, i); c.remplir(l, g, 90_000); c.basculer(i, true); c.aJour(l);
        h.runAfterDelay(20, () -> {
            Courant d = Courant.lire(c.save(new net.minecraft.nbt.CompoundTag(), l.registryAccess()), l.registryAccess()); d.aJour(l); long t = l.getGameTime();
            for (BlockPos p : List.of(g, b)) h.assertTrue(d.noeud(p) != null && d.noeud(p).cables.equals(c.noeud(p).cables) && Math.abs(Courant.maintenant(d.noeud(p), t) - Courant.maintenant(c.noeud(p), t)) < .5, "perdu : " + p);
            h.assertTrue(d.noeud(i).coupe && d.noeud(g).circuit == d.noeud(b).circuit && d.noeud(i).circuit != d.noeud(b).circuit && d.noeud(b).energie > 100, "réseau différent"); h.succeed();
        });
    }
    @GameTest(template = "vide") public static void les_cables_ont_des_regles(GameTestHelper h) {
        var l = h.getLevel(); Courant c = Courant.de(l); BlockPos a = elec(h, Courant.Genre.LAMPE, 0, 0), b = elec(h, Courant.Genre.LAMPE, 1, 0), d = elec(h, Courant.Genre.LAMPE, 2, 0), e = elec(h, Courant.Genre.LAMPE, 3, 0); relier(h, a, b, d);
        h.assertTrue(c.relier(a, b) != null && c.relier(b, e) != null && c.relier(a, a) != null && c.relier(a, a.above(9)) != null, "câble accepté à tort"); BlockPos loin = a.offset(0, 40, 0); c.poser(loin, Courant.Genre.POTEAU); h.assertTrue(c.relier(a, loin) != null, "trop long accepté"); c.enlever(loin);
        ServerPlayer j = joueur(h); j.setGameMode(GameType.SURVIVAL); ItemStack s = new ItemStack(Registre.CABLE.get(), 2); j.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, s);
        CableItem.tirer(l, j, s, Borne.de(d)); CableItem.tirer(l, j, s, Borne.de(e)); h.assertTrue(c.noeud(e).relieA(d) && s.getCount() == 1 && !s.has(Registre.DEBUT.get()), "pas tiré");
        CableItem.tirer(l, j, s, Borne.de(e)); CableItem.tirer(l, j, s, Borne.de(d)); h.assertTrue(c.noeud(e).cables.isEmpty() && j.getInventory().countItem(Registre.CABLE.get()) == 2, "pas repris"); partir(j); h.succeed();
    }
    /** Un anneau dans le plan z = 2, son pupitre, un générateur plein, la réserve remplie. */
    private static BlockPos portail(GameTestHelper h) {
        for (int i = 0; i < 12; i++) h.setBlock(Portail.place(new BlockPos(2, 2, 2), true, i), Registre.ANNEAU.get());
        BlockPos g = elec(h, Courant.Genre.GENERATEUR, 0, 0), p = elec(h, Courant.Genre.PORTAIL, 4, 0); relier(h, g, p); Courant c = Courant.de(h.getLevel()); c.remplir(h.getLevel(), g, 400_000); c.aJour(h.getLevel()); return p;
    }
    private static List<Porte> grandes(GameTestHelper h) { return h.getLevel().getEntitiesOfClass(Porte.class, new net.minecraft.world.phys.AABB(h.absolutePos(new BlockPos(2, 2, 2))).inflate(4), Porte::grande); }
    @GameTest(template = "vide", timeoutTicks = 500) public static void un_portail_se_charge_s_ouvre_et_lache(GameTestHelper h) {
        var l = h.getLevel(); BlockPos p = portail(h); Courant c = Courant.de(l); Adresse a = Adresse.ici(l, h.absoluteVec(new Vec3(2.5, 1, 4.5))); String non = Portail.ouvrir(l, p, a); h.assertTrue(non != null && non.contains("charge"), "ouvert à vide : " + non);
        c.remplir(l, p, 26_000);
        h.runAfterDelay(4, () -> {
            int k = 0; for (int i = 0; i < 12; i++) if (h.getBlockState(Portail.place(new BlockPos(2, 2, 2), true, i)).getValue(AnneauBlock.ALLUME)) k++; h.assertTrue(k == 3, "26 % : 3 segments allumés, pas " + k);
            c.remplir(l, p, 100_000); String n = Portail.ouvrir(l, p, a); h.assertTrue(n == null, "refusé : " + n); h.assertTrue(grandes(h).size() == 2, "deux portes, pas " + grandes(h).size()); c.aJour(l); h.assertTrue(c.noeud(p).flux == -150 && Courant.maintenant(c.noeud(p), l.getGameTime()) == 0, "ouvrir vide la réserve, tenir coûte 150 W : " + c.noeud(p).flux);
        });
        BlockPos g = h.absolutePos(new BlockPos(0, 1, 0));
        h.runAfterDelay(60, () -> { h.assertTrue(grandes(h).size() == 2, "il ne tient pas"); c.couper(g, p); });
        h.runAfterDelay(110, () -> { h.assertTrue(grandes(h).size() == 2 && grandes(h).stream().allMatch(Porte::faible), "sans courant il vacille d'abord"); relier(h, g, p); });
        h.runAfterDelay(260, () -> { h.assertTrue(grandes(h).size() == 2 && grandes(h).stream().noneMatch(Porte::faible), "le courant revient : il tient"); c.couper(g, p); });
        h.runAfterDelay(380, () -> { h.assertTrue(grandes(h).isEmpty() && !c.noeud(p).portail.ouvert(), "sans courant, les deux côtés se ferment"); h.succeed(); });
    }
    @GameTest(template = "vide", timeoutTicks = 100) public static void un_portail_suit_son_anneau_et_la_redstone(GameTestHelper h) {
        var l = h.getLevel(); BlockPos p = portail(h); Courant c = Courant.de(l); Adresse a = Adresse.ici(l, h.absoluteVec(new Vec3(2.5, 1, 4.5))); BlockPos r = new BlockPos(4, 1, 1);
        c.remplir(l, p, 200_000); h.assertTrue(Portail.ouvrir(l, p, a) == null, "refusé"); h.setBlock(new BlockPos(0, 3, 2), Blocks.AIR);
        h.runAfterDelay(4, () -> { h.assertTrue(grandes(h).isEmpty(), "anneau cassé, portail ouvert"); h.assertTrue(h.getBlockState(new BlockPos(4, 3, 2)).getValue(AnneauBlock.PLACE) == 0, "les autres restent en arc"); String n = Portail.ouvrir(l, p, a); h.assertTrue(n != null && n.contains("anneau"), "" + n);
            h.setBlock(new BlockPos(0, 3, 2), Registre.ANNEAU.get()); c.remplir(l, p, 200_000); h.setBlock(r, Blocks.REDSTONE_BLOCK); });
        h.runAfterDelay(10, () -> { h.assertTrue(grandes(h).size() == 2, "la redstone l'ouvre vers la dernière destination"); Courant d = Courant.lire(c.save(new net.minecraft.nbt.CompoundTag(), l.registryAccess()), l.registryAccess()); h.assertTrue(d.noeud(p).portail.ouvert() && d.noeud(p).portail.paire.equals(c.noeud(p).portail.paire) && d.noeud(p).portail.vers.equals(a) && d.portails.size() == c.portails.size(), "pas sauvegardé"); h.setBlock(r, Blocks.AIR); });
        h.runAfterDelay(16, () -> { h.assertTrue(grandes(h).isEmpty(), "le signal tombe : il se ferme"); h.succeed(); });
    }
    @GameTest(template = "vide", timeoutTicks = 60) public static void une_ancienne_porte_simple_est_rendue(GameTestHelper h) {
        var l = h.getLevel(); Vec3 a = h.absoluteVec(new Vec3(2.5, 1, 2.5)); Porte p = Porte.ouvrir(l, a, 0, Acces.SIMPLE, Adresse.ici(l, h.absoluteVec(new Vec3(1.5, 1, 4.5)))); var t = new net.minecraft.nbt.CompoundTag(); p.save(t); p.discard(); t.remove("libre");
        l.addFreshEntity(net.minecraft.world.entity.EntityType.create(t, l).orElseThrow()); h.runAfterDelay(4, () -> { h.assertItemEntityCountIs(Registre.O_PORTE.get(), new BlockPos(2, 1, 2), 3, 1); ServerPlayer j = joueur(h); j.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, new ItemStack(Registre.O_PORTE.get())); j.getMainHandItem().use(l, j, net.minecraft.world.InteractionHand.MAIN_HAND);
            h.assertTrue(j.getInventory().countItem(Registre.ANNEAU.get().asItem()) == 12 && j.getInventory().countItem(Registre.O_PORTE.get()) == 0, "pas déballée"); h.succeed(); });
    }
    @GameTest(template = "vide") public static void l_interrupteur_suit_la_redstone(GameTestHelper h) {
        var l = h.getLevel(); Courant c = Courant.de(l); BlockPos i = elec(h, Courant.Genre.INTERRUPTEUR, 2, 2); BlockPos r = new BlockPos(2, 1, 3);
        h.runAfterDelay(2, () -> h.setBlock(r, Blocks.REDSTONE_BLOCK)); h.runAfterDelay(4, () -> { h.assertFalse(c.noeud(i).coupe, "signal = fermé"); h.setBlock(r, Blocks.AIR); });
        h.runAfterDelay(6, () -> h.assertTrue(c.noeud(i).coupe && !lit(h, i), "sans signal = ouvert")); h.runAfterDelay(7, () -> { ElecBlock.basculer(l, i, false); }); h.runAfterDelay(10, () -> { h.assertTrue(lit(h, i), "la main décide aussi"); h.succeed(); });
    }
    @GameTest(template = "vide") public static void on_dessine_sur_une_face(GameTestHelper h) {
        h.setBlock(P, Registre.CADRE.get()); CadreBE b = h.getBlockEntity(P); Pose f = new Pose("face_matrice", 10, 10, 0, NORD); h.assertTrue(b.ajouter(f), "posée"); ServerPlayer j = joueur(h); BlockPos ou = h.absolutePos(P);
        byte[] d = new byte[64]; d[0] = 0x30; d[63] = (byte) 0xFF; h.assertTrue(Dessin.recevoir(j, new Reseau.Dessiner(ou, f, d, true)), "refusé"); Posee p = b.trouver(f); byte[] r = Dessin.de(p.reglage, 8);
        h.assertTrue(r[0] == 0x30 && r[63] == 63 && p.on && b.getBlockState().getValue(CadreBlock.LUMIERE) > 0, "dessin, lumière"); Posee copie = Posee.lire(p.ecrire()); h.assertTrue(java.util.Arrays.equals(r, Dessin.de(copie.reglage, 8)), "sauvegarde");
        h.assertFalse(Dessin.recevoir(j, new Reseau.Dessiner(ou, f, new byte[65], true)), "mauvaise taille"); h.assertFalse(Dessin.recevoir(j, new Reseau.Dessiner(ou, f.bouger(1, 0, 0), d, true)), "pas de face là");
        h.assertTrue(Dessin.recevoir(j, new Reseau.Dessiner(ou, f, new byte[64], true)) && b.getBlockState().getValue(CadreBlock.LUMIERE) == 0, "vide mais éclaire"); Dessin.recevoir(j, new Reseau.Dessiner(ou, f, d, false)); h.assertFalse(b.actif(), "pas éteinte");
        j.setPos(ou.getX() + 30, ou.getY(), ou.getZ()); h.assertFalse(Dessin.recevoir(j, new Reseau.Dessiner(ou, f, d, true)), "de trop loin");
        ItemStack s = b.retirer(p); h.assertTrue(java.util.Arrays.equals(r, Dessin.de(Paquet.ouvrir(f, Paquet.de(s)).get(0).reglage, 8)), "la face reprise a perdu son dessin");
        partir(j); h.succeed();
    }
    @GameTest(template = "vide") public static void le_dock_donne_le_courant(GameTestHelper h) {
        h.setBlock(P, Registre.CADRE.get()); CadreBE b = h.getBlockEntity(P); Pose dock = new Pose("dock", 8, 0, 8, Rot.de(Direction.UP)), un = new Pose("bion_interface", 11, 1, 11, NORD), deux = new Pose("bion_gyro", 11, 3, 11, NORD), loin = new Pose("bion_gyro", 40, 0, 40, NORD);
        h.assertTrue(b.ajouter(dock) && b.ajouter(un) && b.ajouter(loin), "posés"); h.assertFalse(b.actif(), "déjà allumé"); b.basculer(b.trouver(dock)); h.assertTrue(b.trouver(un).on && !b.trouver(loin).on, "allumer");
        h.assertTrue(b.ajouter(deux) && b.trouver(deux).on, "posé après : pas de courant"); b.retirer(b.trouver(un)); h.assertTrue(!b.trouver(deux).on && b.trouver(dock).on, "débranché mais allumé");
        h.assertTrue(b.ajouter(un) && b.trouver(un).on && b.trouver(deux).on, "rebranché"); b.retirerSeule(b.trouver(dock)); h.assertFalse(b.actif(), "sans dock, encore allumé");
        h.assertTrue(b.ajouter(dock), "dock remis"); CadreBE c = cadre(h, P.east(), 0, 0, "bion_gyro"); h.assertFalse(c.actif(), "le voisin"); h.succeed();
    }
    @GameTest(template = "vide", timeoutTicks = 100) public static void l_infrarouge_va_droit_devant(GameTestHelper h) {
        BlockPos A = new BlockPos(2, 1, 4), B = new BlockPos(2, 1, 0), M = new BlockPos(2, 1, 2); CadreBE a = cadre(h, A, "bion_ir"), b = cadre(h, B, "bion_ir"), dos = cadre(h, new BlockPos(0, 1, 4), "bion_ir");
        a.impulsion(a.poses().get(0), 10); h.assertTrue(b.actif() && !dos.actif(), "devant : reçu, à côté : rien");
        h.runAfterDelay(25, () -> { h.assertFalse(a.actif() || b.actif(), "boucle"); b.impulsion(b.poses().get(0), 10); h.assertFalse(a.actif(), "il émet aussi par derrière"); });
        h.runAfterDelay(50, () -> { h.setBlock(M, Blocks.STONE); a.impulsion(a.poses().get(0), 10); h.assertFalse(b.actif(), "à travers la pierre"); });
        h.runAfterDelay(75, () -> { h.setBlock(M, Blocks.GLASS); a.impulsion(a.poses().get(0), 10); h.assertTrue(b.actif(), "le verre l'arrête"); h.succeed(); });
    }
    @GameTest(template = "vide") public static void le_bion_lumiere_eclaire(GameTestHelper h) {
        h.setBlock(P, Registre.CADRE.get()); CadreBE b = h.getBlockEntity(P); Pose p = new Pose("bion_lumiere", 30, 0, 30, NORD); b.ajouter(p); h.assertBlockProperty(P, CadreBlock.LUMIERE, 0);
        b.basculer(b.trouver(p)); h.assertBlockProperty(P, CadreBlock.LUMIERE, 14); b.basculer(b.trouver(p)); h.assertBlockProperty(P, CadreBlock.LUMIERE, 0); h.succeed();
    }
    // --- envoyer et remettre à l'origine ---
    @GameTest(template = "vide") public static void un_baton_n_envoie_pas_les_joueurs(GameTestHelper h) {
        ServerPlayer j = joueur(h), autre = joueur(h); var l = h.getLevel(); var o = new com.google.gson.JsonObject(); o.addProperty("vers", "minecraft:the_nether");
        h.assertTrue("Pas les joueurs, dans cet univers".equals(Envoi.entite(l, autre, o, j)), "par défaut : personne"); o.addProperty("joueurs", "admin"); h.assertTrue("Seul un admin envoie un joueur".equals(Envoi.entite(l, autre, o, j)), "réglé sur admin : pas lui");
        var v = h.spawnWithNoFreeWill(net.minecraft.world.entity.EntityType.HORSE, P); autre.startRiding(v, true); h.assertTrue("Seul un admin envoie un joueur".equals(Envoi.entite(l, v, o, j)), "sa monture non plus"); h.assertTrue(!v.isRemoved() && autre.level() == l, "rien n'a bougé"); h.succeed();
    }
    @GameTest(template = "vide") public static void ce_que_le_monde_fait_seul_ne_part_pas(GameTestHelper h) {
        BlockState air = Blocks.AIR.defaultBlockState(), pierre = Blocks.STONE.defaultBlockState(); java.util.function.Function<Block, BlockState> b = Block::defaultBlockState;
        h.assertTrue(Remise.juger(b.apply(Blocks.OAK_PLANKS), air) == 2 && Remise.juger(b.apply(Blocks.CHEST), pierre) == 2 && Remise.juger(b.apply(Blocks.COBBLESTONE), pierre) == 2 && Remise.juger(pierre, air) == 2, "une construction part");
        h.assertTrue(Remise.juger(air, pierre) == 1, "un trou se rebouche"); h.assertTrue(Remise.juger(b.apply(Blocks.DEEPSLATE), pierre) == 0 && Remise.juger(b.apply(Blocks.COAL_ORE), pierre) == 0 && Remise.juger(b.apply(Blocks.SNOW), air) == 0 && Remise.juger(b.apply(Blocks.WATER), b.apply(Blocks.ICE)) == 0, "un filon, la neige, la glace fondue restent"); h.succeed();
    }

    // --- le vrai internet : ce qu'on refuse ------------------------------------------------------------------------------
    /** Un faux dehors : des noms, leurs adresses, et ce que chaque page répond. Il note où on s'est branché. */
    private static final class Dehors implements Internet.Reseau {
        final Map<String, String[]> noms = new HashMap<>(); final Map<String, byte[]> pages = new HashMap<>(); final List<String> branches = new ArrayList<>(); int lenteur;
        Dehors nom(String n, String... a) { noms.put(n, a); return this; }
        Dehors page(String n, String r) { pages.put(n, r.getBytes(java.nio.charset.StandardCharsets.UTF_8)); return this; }
        @Override public java.net.InetAddress[] resoudre(String h) throws java.io.IOException { String[] a = noms.get(h); if (a == null) throw new java.net.UnknownHostException(h); var r = new java.net.InetAddress[a.length]; for (int i = 0; i < r.length; i++) r[i] = java.net.InetAddress.getByName(a[i]); return r; }
        @Override public java.net.Socket brancher(java.net.InetAddress a, String h, int ms) {
            branches.add(a.getHostAddress()); byte[] b = pages.get(h); return new java.net.Socket() {
                @Override public java.io.InputStream getInputStream() { var i = new java.io.ByteArrayInputStream(b); return lenteur == 0 ? i : new java.io.InputStream() { @Override public int read() { try { Thread.sleep(lenteur); } catch (InterruptedException e) { /* essai */ } return i.read(); } @Override public int read(byte[] c, int o, int n) { int x = read(); if (x < 0) return -1; c[o] = (byte) x; return 1; } }; }
                @Override public java.io.OutputStream getOutputStream() { return new java.io.ByteArrayOutputStream(); } @Override public void setSoTimeout(int t) {} @Override public void close() {}
            };
        }
    }
    private static String ok(String corps) { return "HTTP/1.1 200 OK\r\nContent-Length: " + corps.length() + "\r\n\r\n" + corps; }
    private static String vers(String u) { return "HTTP/1.1 302 Found\r\nLocation: " + u + "\r\nContent-Length: 0\r\n\r\n"; }
    private static Internet.Source source() { return Internet.regle.sources().get("essai"); }
    private static String erreur(Dehors d) { try { Internet.demander(source(), d); return ""; } catch (java.io.IOException e) { return e.getMessage() == null ? "?" : e.getMessage(); } }
    @GameTest(template = "vide") public static void internet_refuse_les_adresses_d_ici(GameTestHelper h) throws Exception {
        for (String s : new String[]{"http://exemple.org/", "file:///etc/passwd", "https://127.0.0.1/", "https://[::1]/", "https://localhost/", "https://2130706433/", "https://0x7f.1/", "https://0177.0.0.1/", "https://moi:secret@exemple.org/", "https://exemple.org:8443/", "https://exemple.org:22/", "https://box.local/", "https://a.internal/", "https://x.localhost/", "https://exemple.org\\@127.0.0.1/", "https:exemple.org", "ftp://exemple.org/", "https:///x"}) h.assertFalse(Internet.accepte(s), "accepté : " + s);
        for (String s : new String[]{"https://exemple.org", "https://exemple.org:443/a?b=c", "https://api.a-b.exemple.org/v1"}) h.assertTrue(Internet.accepte(s), "refusé : " + s);
        for (String s : new String[]{"127.0.0.1", "127.9.9.9", "0.0.0.0", "10.1.2.3", "172.16.0.1", "172.31.255.255", "192.168.1.1", "169.254.169.254", "100.64.0.1", "192.0.0.1", "192.0.2.1", "198.18.0.1", "198.51.100.1", "203.0.113.9", "224.0.0.1", "240.0.0.1", "255.255.255.255", "::1", "::", "fe80::1", "fc00::1", "fd12::1", "ff02::1", "::ffff:127.0.0.1", "::ffff:10.0.0.1", "::127.0.0.1", "64:ff9b::7f00:1", "2002:7f00:1::1", "2001::1", "2001:db8::1", "fec0::1"}) h.assertFalse(Internet.publique(java.net.InetAddress.getByName(s)), "publique ? " + s);
        for (String s : new String[]{"1.1.1.1", "172.32.0.1", "100.128.0.1", "9.9.9.9", "2606:4700:4700::1111"}) h.assertTrue(Internet.publique(java.net.InetAddress.getByName(s)), "refusée : " + s);
        // et aucune des adresses de cette machine, même publiques
        for (var n : java.net.NetworkInterface.networkInterfaces().toList()) for (var a : n.inetAddresses().toList()) h.assertFalse(Internet.publique(a), "une adresse de cette machine est acceptée"); h.succeed();
    }
    @GameTest(template = "vide") public static void internet_suit_les_redirections_avec_prudence(GameTestHelper h) throws Exception {
        String S = "source.exemple.org", A = "autre.exemple.org"; var d = new Dehors().nom(S, "1.1.1.1").nom(A, "9.9.9.9").page(S, ok("{\"current\":{\"rain\":1.5}}")).page(A, ok("{\"current\":{\"rain\":2}}"));
        h.assertTrue(Internet.demander(source(), d).contains("1.5") && d.branches.equals(List.of("1.1.1.1")), "une source ordinaire"); d.page(S, vers("https://" + A + "/v2")); h.assertTrue(Internet.demander(source(), d).contains("2"), "redirigée vers un hôte autorisé");
        // tout le reste s'arrête là, sans jamais se brancher
        for (String u : new String[]{"https://127.0.0.1/", "http://" + S + "/", "https://localhost/", "https://[::1]/", "https://169.254.169.254/latest", "https://" + S + ":8080/", "file:///etc/passwd", "https://ailleurs.exemple.org/", "//192.168.1.1/x"}) { d.branches.clear(); d.page(S, vers(u)); h.assertFalse(erreur(d).isEmpty(), "suivie : " + u); h.assertTrue(d.branches.equals(List.of("1.1.1.1")), "branché après la redirection vers " + u + " : " + d.branches); }
        // un nom autorisé qui mène chez nous, d'emblée ou après une redirection ; une seule mauvaise adresse suffit à tout refuser
        d.page(S, vers("https://" + A + "/")).nom(A, "127.0.0.1"); d.branches.clear(); h.assertTrue(erreur(d).contains("privée") && d.branches.equals(List.of("1.1.1.1")), "redirection vers un nom qui mène ici");
        for (String[] a : new String[][]{{"10.0.0.1"}, {"1.1.1.1", "192.168.0.1"}, {"::ffff:127.0.0.1"}}) { d.nom(S, a); d.branches.clear(); h.assertTrue(erreur(d).contains("privée") && d.branches.isEmpty(), "branché sur " + String.join(", ", a)); }
        d.nom(S, "1.1.1.1").page(S, vers("https://" + S + "/v1")); h.assertTrue(erreur(d).contains("trop de redirections"), "un rond sans fin"); h.succeed();
    }
    @GameTest(template = "vide") public static void internet_borne_ce_qu_il_lit(GameTestHelper h) throws Exception {
        String S = "source.exemple.org", gros = "x".repeat(70_000); var d = new Dehors().nom(S, "1.1.1.1");
        for (String r : new String[]{ok(gros), "HTTP/1.1 200 OK\r\n\r\n" + gros, "HTTP/1.1 200 OK\r\nTransfer-Encoding: chunked\r\n\r\n11170\r\n" + gros + "\r\n0\r\n\r\n"}) { d.page(S, r); h.assertTrue(erreur(d).contains("trop grosse"), "trop gros accepté : " + erreur(d)); }
        d.page(S, "HTTP/1.1 200 OK\r\nX: " + gros + "\r\n\r\n{}"); h.assertTrue(erreur(d).contains("en-tête"), "en-tête sans fin"); d.page(S, "HTTP/1.1 200 OK\r\nContent-Length: 50\r\n\r\n{}"); h.assertTrue(erreur(d).contains("coupée"), "réponse coupée"); d.page(S, "HTTP/1.1 500 Non\r\n\r\n"); h.assertTrue(erreur(d).contains("500"), "erreur du site");
        d.page(S, "HTTP/1.1 200 OK\r\nTransfer-Encoding: chunked\r\n\r\n3\r\n{\"a\r\n5;x=1\r\n\":12}\r\n0\r\n\r\n"); h.assertTrue(Internet.demander(source(), d).equals("{\"a\":12}"), "en morceaux");
        long n = Internet.DELAI; Internet.DELAI = 300; d.lenteur = 20; d.page(S, ok("{\"a\":\"" + "y".repeat(500) + "\"}")); long t = System.nanoTime(); String e = erreur(d); Internet.DELAI = n; h.assertTrue(e.contains("trop long") && System.nanoTime() - t < 1_500_000_000L, "au compte-gouttes : " + e);
        var j = com.google.gson.JsonParser.parseString("{\"a\":[{\"t\":\"§4Bon\\njour\\u202e\"}],\"n\":-2.5,\"o\":true,\"l\":{}}"); java.util.function.Function<String, Internet.Valeur> v = k -> Internet.valeur(j, new Internet.Donnee("x", k, ""), 0);
        h.assertTrue(v.apply("a.0.t").texte().equals("4Bonjour") && v.apply("n").nombre() == -2.5 && v.apply("o").nombre() == 1 && v.apply("l") == null && v.apply("a.9.t") == null && v.apply("n.x") == null, "valeurs lues"); h.succeed();
    }
    // --- les antennes ------------------------------------------------------------------------------------------------------
    private static CadreBE bloc(GameTestHelper h, BlockPos p, Object... poses) { h.setBlock(p, Registre.CADRE.get()); CadreBE b = h.getBlockEntity(p); for (Object o : poses) h.assertTrue(b.ajouter((Pose) o), "ça n'entre pas : " + o); return b; }
    // faites à la demande : avant la lecture de l'univers, une pose n'a pas encore de taille
    private static Pose mat() { return new Pose("essai:mat", 28, 0, 28, NORD); }
    private static Pose secteur() { return new Pose("essai:secteur", 24, 0, 30, NORD); }
    private static Pose dessus() { return new Pose("essai:antenne", 30, 0, 30, NORD); }
    private static Pose cote() { return new Pose("essai:antenne", 36, 40, 30, NORD); }
    private static Pose coupe() { return new Pose("essai:parabole", 7, 0, 7, NORD); }
    private static Toile.Chemin ici(GameTestHelper h, BlockPos p) { return Toile.chemin(h.getLevel(), Vec3.atCenterOf(h.absolutePos(p))); }
    /** Plus rien ne doit capter chez les essais suivants. */
    private static void ranger(GameTestHelper h) { for (int x = 0; x < 5; x++) for (int z = 0; z < 5; z++) for (int y = 1; y < 12; y++) if (!h.getBlockState(new BlockPos(x, y, z)).isAir()) h.setBlock(new BlockPos(x, y, z), Blocks.AIR); }
    @GameTest(template = "vide", batch = "toile1", timeoutTicks = 200) public static void deux_antennes_se_relient(GameTestHelper h) {
        var l = h.getLevel(); Courant c = Courant.de(l); BlockPos A = new BlockPos(0, 1, 2), B = new BlockPos(4, 1, 2), M = new BlockPos(2, 1, 2); BlockPos g = elec(h, Courant.Genre.GENERATEUR, 0, 0), g2 = elec(h, Courant.Genre.GENERATEUR, 4, 0), a = h.absolutePos(A), b = h.absolutePos(B);
        Pose s = new Pose("essai:secteur", 26, 0, 30, NORD); bloc(h, A, dessus(), s); bloc(h, B, dessus(), s); c.remplir(l, g, 400_000); c.remplir(l, g2, 400_000);
        h.startSequence().thenExecuteAfter(12, () -> { h.assertTrue(ici(h, M).barres() == 0, "sans courant, elle capte"); relier(h, g, a); relier(h, g2, b); })
        .thenExecuteAfter(14, () -> { h.assertTrue(c.noeud(a).demande() == 15 && c.noeud(a).circuit.courant, "watts : " + c.noeud(a).demande()); var x = ici(h, A); h.assertTrue(x.barres() == 4 && !x.internet(), "couvert : " + x); h.assertTrue(x.reseau() == ici(h, B).reseau(), "à vue, mais pas reliées"); h.setBlock(M, Blocks.STONE); Machines.de(l).revoir(a); })
        .thenExecuteAfter(14, () -> { h.assertTrue(ici(h, A).reseau() >= 0 && ici(h, A.west()).barres() == 4 && relais(h, a) != relais(h, b), "à travers la pierre"); h.setBlock(M, Blocks.GLASS); Machines.de(l).revoir(a); })
        .thenExecuteAfter(14, () -> { h.assertTrue(relais(h, a) == relais(h, b), "le verre l'arrête"); h.setBlock(M, Blocks.STONE); Machines.de(l).revoir(a); })
        .thenExecuteAfter(14, () -> { h.assertTrue(relais(h, a) != relais(h, b), "la pierre remise"); relier(h, g, g2); })
        .thenExecuteAfter(14, () -> { h.assertTrue(relais(h, a) == relais(h, b), "le même câble ne les relie pas"); int calculs = c.noeud(a).circuit.calculs; ((CadreBE) h.getBlockEntity(A)).retirerSeule(((CadreBE) h.getBlockEntity(A)).trouver(s)); h.assertTrue(calculs > 0, "?"); })
        .thenExecuteAfter(14, () -> { h.assertTrue(c.noeud(a) == null && relais(h, a) < 0 && relais(h, b) >= 0, "sans son bion secteur, elle marche encore"); h.assertItemEntityCountIs(Registre.CABLE.get(), A, 3, 1); ranger(h); })
        .thenExecuteAfter(14, () -> { h.assertTrue(ici(h, M).barres() == 0 && c.noeud(b) == null, "tout enlevé, et ça capte"); h.succeed(); });
    }
    private static int relais(GameTestHelper h, BlockPos p) { return Toile.reseau(h.getLevel(), p); }
    @GameTest(template = "vide", batch = "toile2", timeoutTicks = 400, skyAccess = true) public static void une_grande_antenne_ouvre_le_vrai_internet(GameTestHelper h) {
        var l = h.getLevel(); Courant c = Courant.de(l); BlockPos g = elec(h, Courant.Genre.GENERATEUR, 0, 0), g2 = elec(h, Courant.Genre.GENERATEUR, 0, 1), base = new BlockPos(2, 1, 2), I = new BlockPos(4, 1, 4); c.remplir(l, g, 2_000_000); c.remplir(l, g2, 2_000_000);
        bloc(h, base, mat(), secteur()); for (int y = 1; y < 5; y++) bloc(h, base.above(y), mat()); ((CadreBE) h.getBlockEntity(base.above(4))).ajouter(cote()); bloc(h, base.above(5), coupe());
        Pose info = new Pose("essai:info", 30, 0, 30, NORD), rgb = new Pose("bion_lumiere", 34, 1, 31, NORD); CadreBE b = bloc(h, I, info, rgb); var r = b.trouver(info).reglage; r.putString("donnee", "essai.pluie"); r.putInt("sens", 0); r.putDouble("seuil", 1);
        var d = new Dehors().nom("source.exemple.org", "1.1.1.1").page("source.exemple.org", ok("{\"current\":{\"rain\":1.5}}")); Internet.reseau = d;
        h.startSequence().thenExecuteAfter(12, () -> relier(h, g, g2, h.absolutePos(base)))
        .thenExecuteAfter(40, () -> { h.assertTrue(c.noeud(h.absolutePos(base)).demande() == 415, "watts : " + c.noeud(h.absolutePos(base)).demande()); var x = ici(h, I); h.assertTrue(x.barres() > 0 && !x.internet(), "5 m ne suffisent pas : " + x); h.assertTrue(d.branches.isEmpty() && !b.trouver(rgb).on, "demandé sans antenne"); h.setBlock(base.above(5), Blocks.AIR); bloc(h, base.above(5), mat()); bloc(h, base.above(6), coupe()); })
        .thenExecuteAfter(60, () -> { h.assertTrue(ici(h, I).internet(), "la grande antenne ne donne rien"); h.assertTrue(d.branches.size() == 1, "une seule demande, partagée : " + d.branches.size()); h.assertTrue(b.trouver(rgb).on, "il pleut, et la lampe est éteinte"); r.putDouble("seuil", 3); Toile.evaluer(l.getServer()); h.assertFalse(b.trouver(rgb).on, "1,5 n'est pas 3"); r.putDouble("seuil", 1); Toile.evaluer(l.getServer()); h.assertTrue(b.trouver(rgb).on, "remis");
            Machines m = Machines.de(l); var t = m.save(new net.minecraft.nbt.CompoundTag(), l.registryAccess()); h.assertTrue(t.getList("machines", 10).size() == m.machines.size() && !m.machines.isEmpty(), "sauvegarde"); h.setBlock(base.above(8), Blocks.STONE); m.revoir(h.absolutePos(base.above(6))); })
        .thenExecuteAfter(14, () -> { h.assertFalse(ici(h, I).internet(), "le ciel est bouché"); h.setBlock(base.above(8), Blocks.AIR); Machines.de(l).revoir(h.absolutePos(base.above(6))); })
        .thenExecuteAfter(14, () -> { h.assertTrue(ici(h, I).internet(), "ciel rouvert"); c.basculer(g, true); c.basculer(g2, true); })
        .thenExecuteAfter(14, () -> { h.assertTrue(ici(h, I).barres() == 0 && !b.trouver(rgb).on, "plus de courant, et ça marche encore"); c.basculer(g, false); c.basculer(g2, false); })
        .thenExecuteAfter(14, () -> { h.assertTrue(ici(h, I).internet(), "le courant revient"); h.setBlock(base.above(2), Blocks.AIR); })
        .thenExecuteAfter(14, () -> { h.assertTrue(ici(h, I).barres() == 0, "le mât coupé, le haut n'a plus de courant"); h.assertTrue(d.branches.size() == 1, "redemandé trop tôt : " + d.branches.size()); Internet.reseau = Internet.VRAI; ranger(h); h.succeed(); });
    }
    @GameTest(template = "vide", batch = "toile3", timeoutTicks = 200) public static void une_porte_relie_deux_mondes(GameTestHelper h) {
        var l = h.getLevel(); var n = l.getServer().getLevel(Level.NETHER); BlockPos A = new BlockPos(2, 1, 2), a = h.absolutePos(A), g = elec(h, Courant.Genre.GENERATEUR, 0, 0), q = new BlockPos(8, 100, 8); bloc(h, A, dessus(), new Pose("essai:secteur", 26, 0, 30, NORD)); Courant.de(l).remplir(l, g, 400_000); n.setChunkForced(0, 0, true); n.getChunk(q);
        for (BlockPos r : new BlockPos[]{q, q.east(2)}) { n.setBlock(r, Blocks.AIR.defaultBlockState(), 3); Courant.de(n).enlever(r); } // le monde d'essai garde ce qu'un échec y a laissé
        n.setBlock(q, Registre.CADRE.get().defaultBlockState(), 3); n.setBlock(q.east(2), Registre.ELEC.get(Courant.Genre.GENERATEUR).get().defaultBlockState(), 3); CadreBE b = (CadreBE) n.getBlockEntity(q); b.ajouter(dessus()); b.ajouter(new Pose("essai:secteur", 26, 0, 30, NORD)); Courant k = Courant.de(n); k.poser(q.east(2), Courant.Genre.GENERATEUR); k.remplir(n, q.east(2), 400_000); Porte[] p = {null};
        h.startSequence().thenExecuteAfter(12, () -> { relier(h, g, a); String non = k.relier(q.east(2), q); h.assertTrue(non == null, "câble : " + non + " " + n.getBlockState(q) + " " + n.isLoaded(q)); })
        .thenExecuteAfter(16, () -> { h.assertTrue(relais(h, a) >= 0 && Toile.reseau(n, q) >= 0 && relais(h, a) != Toile.reseau(n, q), "deux mondes, sans porte"); p[0] = Porte.ouvrir(l, Vec3.atBottomCenterOf(a.above(2)), 0, Acces.TABLETTE, Adresse.ici(n, Vec3.atBottomCenterOf(q.above(2)))); h.assertTrue(p[0] != null, "la porte"); })
        .thenExecuteAfter(16, () -> { h.assertTrue(relais(h, a) == Toile.reseau(n, q), "la porte ouverte ne les relie pas"); p[0].discard(); })
        .thenExecuteAfter(16, () -> { h.assertTrue(relais(h, a) != Toile.reseau(n, q), "la porte fermée les relie encore"); n.setBlock(q, Blocks.AIR.defaultBlockState(), 3); n.setBlock(q.east(2), Blocks.AIR.defaultBlockState(), 3); n.setChunkForced(0, 0, false); ranger(h); h.succeed(); });
    }
    // --- les nids ------------------------------------------------------------------------------------------------------------
    @GameTest(template = "vide", batch = "nid1", timeoutTicks = 200) public static void chaque_puce_est_un_endroit_pour_tic(GameTestHelper h) {
        h.assertTrue(Nid.puce("bion_interface").radio() && Nid.puce("bion_micro").son() && Nid.puce("bion_gyro").mouvement() && !Nid.puce("face_batterie").puce() && !Nid.puce("cubion").puce() && !Nid.puce("face_rgb").puce() && Nid.puce("face_rgb").montre() == Nid.ANNEAU && Nid.puce("face_matrice").montre() == Nid.MATRICE && !Nid.puce("face_matrice").radio() && Nid.puce("face_hologramme").montre() == Nid.HOLOGRAMME && Nid.puce("face_hologramme").radio(), "les puces du catalogue");
        for (var b : Catalogue.BIONS.values()) if (b.recette().keySet().stream().anyMatch(k -> k.startsWith("xiao") || k.equals("pico") || k.equals("esp32"))) h.assertTrue(b.id().equals("cubion_tuyau") || Nid.puce(b.id()).puce(), "un firmware sans nid : " + b.id());
        var l = h.getLevel(); BlockPos A = new BlockPos(1, 1, 1), B = new BlockPos(3, 1, 3), a = h.absolutePos(A), b = h.absolutePos(B); CadreBE c = cadre(h, A, "bion_micro"); bloc(h, B, new Pose("cubion", 28, 0, 28, NORD), new Pose("face_batterie", 28, 0, 27, NORD));
        java.util.function.Function<BlockPos, List<Nid.Appareil>> la = p -> Machines.de(l).machines.stream().filter(m -> m.blocs.contains(p) && m.appareil != null).map(m -> m.appareil).toList();
        h.startSequence().thenExecuteAfter(4, () -> { var x = la.apply(a); h.assertTrue(x.size() == 1 && x.get(0).son() && !x.get(0).mouvement() && x.get(0).vitrine() == null && x.get(0).nom().startsWith("cubion-"), "le cubion au micro : " + x); h.assertTrue(la.apply(b).isEmpty(), "une face batterie n'a pas de puce"); h.assertTrue(c.ajouter(new Pose("face_matrice", 30, 2, 27, NORD)), "la matrice"); })
        .thenExecuteAfter(4, () -> { h.assertTrue(la.apply(a).get(0).vitrine().genre() == Nid.MATRICE, "il se montre sur la matrice"); h.assertTrue(c.ajouter(new Pose("face_hologramme", 28, 0, 36, Rot.de(Direction.SOUTH))), "l'hologramme"); })
        .thenExecuteAfter(4, () -> { var x = la.apply(a); h.assertTrue(x.size() == 1 && x.get(0).vitrine().genre() == Nid.HOLOGRAMME, "l'hologramme d'abord : " + x); Machines m = Machines.de(l); var t = m.save(new net.minecraft.nbt.CompoundTag(), l.registryAccess()); h.assertTrue(t.toString().contains(x.get(0).nom()), "pas gardé"); h.assertTrue(!t.toString().contains("TIC"), "Tic dans le monde"); h.setBlock(A, Blocks.AIR); })
        .thenExecuteAfter(4, () -> { h.assertTrue(la.apply(a).isEmpty(), "cassé, et toujours là"); h.setBlock(B, Blocks.AIR); h.succeed(); });
    }
    @GameTest(template = "vide", batch = "nid2") public static void une_piece_d_univers_dit_sa_puce_ou_sa_recette_la_dit(GameTestHelper h) {
        h.assertTrue(Nid.puce("essai:antenne").puce() || !Univers.connue("essai:antenne").brut().has("puce"), "antenne"); var o = com.google.gson.JsonParser.parseString("{\"mm\":32,\"puce\":\"radio\",\"boites\":[[0,0,0,32,32,32,\"#ffffff\"]]}").getAsJsonObject(); String k = Univers.adopter("ailleurs:truc", o); h.assertTrue(Nid.puce(k).puce() && Nid.puce(k).radio(), "une pièce venue d'ailleurs garde sa puce");
        boolean refus = false; try { o.addProperty("puce", "magique"); Nid.annoter(null, Map.of("essai:x", Univers.def("essai:x", o))); } catch (IllegalStateException e) { refus = true; } h.assertTrue(refus, "une puce inconnue est acceptée"); h.succeed();
    }
}
