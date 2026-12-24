package nexus;

import java.util.*;
import net.minecraft.core.*;
import net.minecraft.gametest.framework.*;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.*;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.*;
import net.minecraft.world.phys.*;
import net.neoforged.neoforge.gametest.*;

/** Ce qui vole, rampe et glisse ; le bion qui sent où l'on tape, et celui qui retient les gestes. */
@GameTestHolder("nexus")
@PrefixGameTestTemplate(false)
public class EssaisFinal {
    private static final BlockPos A = new BlockPos(2, 2, 2);
    private static Pose p(String id, int x, int y, int z, int r) { return new Pose(id.equals("cubion") || id.startsWith("bion_") ? id : "essai:" + id, x, y, z, r); }
    private static void sol(GameTestHelper h, Block b) { for (int x = 0; x < 5; x++) for (int z = 0; z < 5; z++) h.setBlock(new BlockPos(x, 1, z), b); }
    private static CadreBE poser(GameTestHelper h, BlockPos o, Pose... l) { if (!(h.getBlockState(o).getBlock() instanceof CadreBlock)) h.setBlock(o, Registre.CADRE.get()); CadreBE b = h.getBlockEntity(o); for (Pose q : l) { CompoundTag t = new CompoundTag(), r = new CompoundTag(); if (q.id().contains("pile") || q.id().endsWith("batterie")) { r.putInt("J", 40_000); t.put("r", r); } h.assertTrue(b.ajouter(q, CustomData.of(t)), "ne se pose pas : " + q); } return b; }
    private static CadreBE la(GameTestHelper h) { CadreBE c = null; for (BlockPos q : BlockPos.betweenClosed(0, 1, 0, 4, 4, 4)) if (h.getLevel().getBlockEntity(h.absolutePos(q)) instanceof CadreBE b) { h.assertTrue(c == null, "deux morceaux"); c = b; } h.assertTrue(c != null, "disparu"); return c; }
    private static void ici(GameTestHelper h, BlockPos p, int n, String mot) { CadreBE c = la(h); h.assertTrue(c.getBlockPos().equals(h.absolutePos(p)) && c.poses().size() == n, mot + " : " + c.poses().size() + " pièces en " + c.getBlockPos().subtract(h.absolutePos(BlockPos.ZERO)) + " · " + Robot.de(c).mot); }
    private static String non(CadreBE b) { return Robot.examiner(Robot.de(b), b, null).non(); }
    private static CadreBE drone(GameTestHelper h) { sol(h, Blocks.STONE); return poser(h, A, p("cubion", 28, 0, 28, 8), p("helice", 28, 2, 20, 8), p("helice", 28, 2, 36, 12), p("helice", 20, 2, 28, 16), p("helice", 36, 2, 28, 20), p("batterie", 29, 1, 30, 8), p("bion_gyro", 30, 8, 30, 8)); }
    private static CadreBE chenilles(GameTestHelper h, BlockPos o) { return poser(h, o, p("chassis-robot", 28, 2, 26, 8), p("chenille", 25, 0, 26, 16), p("chenille", 36, 0, 26, 20), p("cubion", 28, 3, 28, 8), p("pile-18650", 31, 4, 31, 8)); }
    private static ServerPlayer joueur(GameTestHelper h) { ServerPlayer j = h.makeMockServerPlayerInLevel(); j.setGameMode(GameType.CREATIVE); Vec3 v = h.absoluteVec(Vec3.atBottomCenterOf(A.north())); j.setPos(v.x, v.y, v.z); return j; }
    private static void partir(ServerPlayer j) { j.server.getPlayerList().remove(j); }

    @GameTest(template = "vide", timeoutTicks = 200) public static void le_drone_monte_avance_et_se_pose(GameTestHelper h) {
        CadreBE b = drone(h); double[] e = {0}; h.startSequence().thenExecuteAfter(4, () -> { h.assertTrue(non(b).isEmpty(), non(b)); e[0] = Robot.energie(h.getLevel(), b); Robot.manette(Robot.de(b), 0, 0, 1, 9); })
            .thenExecuteAfter(12, () -> { h.assertTrue(la(h).getBlockPos().getY() > h.absolutePos(A).getY(), "il ne décolle pas : " + Robot.de(la(h)).mot); }).thenExecuteAfter(40, () -> { ici(h, A, 7, "lâché, il se pose"); double d = e[0] - Robot.energie(h.getLevel(), la(h)); h.assertTrue(d > 60 && d < 2000, "courant : " + d); CadreBE c = la(h); Robot.ordre(c, c.poses().get(0), 0, 1); })
            .thenExecuteAfter(45, () -> { CadreBE c = la(h); h.assertTrue(c.poses().size() == 7 && !c.getBlockPos().equals(h.absolutePos(A)) && c.getBlockPos().getY() == h.absolutePos(A).getY(), "un bloc plus loin, reposé : " + c.getBlockPos().subtract(h.absolutePos(BlockPos.ZERO))); h.succeed(); });
    }
    @GameTest(template = "vide", timeoutTicks = 100) public static void trois_helices_ou_sans_gyro_il_reste_au_sol(GameTestHelper h) {
        CadreBE b = drone(h); h.startSequence().thenExecuteAfter(4, () -> { for (Pose q : List.of(p("helice", 36, 2, 28, 20), p("bion_gyro", 30, 8, 30, 8), p("batterie", 29, 1, 30, 8))) { var s = b.trouver(q); CompoundTag t = new CompoundTag(); t.put("r", s.reglage.copy()); b.retirerSeule(s); h.assertFalse(non(b).isEmpty(), "il vole sans " + q.id()); h.assertTrue(b.ajouter(q, CustomData.of(t)), "remise"); } h.succeed(); });
    }
    @GameTest(template = "vide", timeoutTicks = 200) public static void les_chenilles_passent_la_marche_et_la_boue(GameTestHelper h) {
        sol(h, Blocks.STONE); h.setBlock(new BlockPos(2, 1, 2), Blocks.SOUL_SAND); h.setBlock(new BlockPos(2, 2, 1), Blocks.STONE); CadreBE b = chenilles(h, A.south()); h.startSequence().thenExecuteAfter(4, () -> { h.assertTrue(non(b).isEmpty(), non(b)); Direction a = Robot.examiner(Robot.de(b), b, null).avant(); h.assertTrue(a.getAxis() == Direction.Axis.Z, "de travers : " + a); Robot.ordre(b, b.poses().get(0), 0, a == Direction.NORTH ? 2 : -2); })
            .thenExecuteAfter(60, () -> { ici(h, new BlockPos(2, 3, 1), 5, "sur la marche"); h.succeed(); });
    }
    @GameTest(template = "vide", timeoutTicks = 200) public static void le_coussin_passe_du_sol_a_l_eau(GameTestHelper h) {
        sol(h, Blocks.STONE); for (int x = 1; x < 4; x++) for (int z = 1; z < 3; z++) { h.setBlock(new BlockPos(x, 0, z), Blocks.STONE); h.setBlock(new BlockPos(x, 1, z), Blocks.WATER); } CadreBE b = poser(h, A.south(), p("coussin-air", 26, 0, 26, 8), p("cubion", 28, 3, 28, 8), p("batterie", 29, 4, 30, 8));
        h.startSequence().thenExecuteAfter(4, () -> { h.assertTrue(non(b).isEmpty(), non(b)); Direction a = Robot.examiner(Robot.de(b), b, null).avant(); h.assertTrue(a.getAxis() == Direction.Axis.Z, "de travers : " + a); Robot.ordre(b, b.poses().get(0), 0, a == Direction.NORTH ? 2 : -2); }).thenExecuteAfter(50, () -> { ici(h, A.north(), 3, "sur l'eau"); h.succeed(); });
    }
    @GameTest(template = "vide", batch = "final1", timeoutTicks = 100) public static void il_sent_ou_l_on_tape(GameTestHelper h) {
        CadreBE b = poser(h, A, p("cubion", 28, 0, 28, 8), p("bion-frappe", 31, 8, 31, 4)); Posee cage = b.trouver(p("cubion", 28, 0, 28, 8)), f = b.trouver(p("bion-frappe", 31, 8, 31, 4)); h.assertTrue(b.relies(cage).size() == 2, "pas clipsé"); ServerPlayer j = joueur(h); AABB a = cage.pose.boite();
        // face nord, vue de dehors : l'est est à gauche ; une main tenue ne compte qu'une fois
        h.assertTrue(Commandes.frapper(j, b, cage, new Vec3(a.maxX - .01, a.maxY - .01, a.minZ), Direction.NORTH) && f.reglage.getInt("val") == 1, "en haut à gauche : " + f.reglage);
        h.startSequence().thenExecuteAfter(30, () -> { h.assertTrue(f.reglage.getInt("val") == 0, "il reste enfoncé"); Commandes.frapper(j, b, cage, new Vec3(a.minX, a.getCenter().y, a.minZ + .01), Direction.WEST); h.assertTrue(f.reglage.getInt("val") == 4, "ouest, milieu gauche : " + f.reglage); })
            .thenExecuteAfter(30, () -> { Commandes.frapper(j, b, cage, new Vec3(a.maxX - .01, a.maxY, a.maxZ - .01), Direction.UP); h.assertTrue(f.reglage.getInt("val") == 9, "dessus : " + f.reglage); b.retirer(f); h.assertFalse(Commandes.frapper(j, b, cage, a.getCenter(), Direction.UP), "sans lui, la machine sent encore"); partir(j); }).thenSucceed();
    }
    @GameTest(template = "vide", batch = "final2", timeoutTicks = 300) public static void il_retient_et_refait_les_gestes(GameTestHelper h) {
        CadreBE b = poser(h, A, p("cubion", 28, 0, 28, 8), p("bion-curseur", 29, 3, 26, 8), p("bion-tsoin", 31, 8, 31, 4)); Posee c = b.trouver(p("bion-curseur", 29, 3, 26, 8)), t = b.trouver(p("bion-tsoin", 31, 8, 31, 4)); h.assertTrue(b.relies(c).size() == 3, "pas clipsés"); ServerPlayer j = joueur(h); List<Integer> vu = new ArrayList<>(); AABB a = c.pose.boite();
        Runnable clic = () -> Commandes.clic(j, b, t, t.pose.boite().getCenter()); java.util.function.DoubleConsumer doigt = u -> Commandes.clic(j, b, c, new Vec3(a.maxX - u * a.getXsize(), a.getCenter().y, a.minZ)); clic.run(); h.assertTrue(t.reglage.getBoolean("apprend"), "il n'enregistre pas");
        h.startSequence().thenExecuteAfter(10, () -> doigt.accept(.3)).thenExecuteAfter(20, () -> doigt.accept(.8)).thenExecuteAfter(20, () -> { h.assertTrue(t.reglage.getIntArray("suite").length == 2, "retenu : " + Commandes.texte(t)); clic.run(); h.assertTrue(t.reglage.getBoolean("joue"), "il ne rejoue pas"); })
            .thenExecuteAfter(1, () -> { for (int i = 0; i < 90; i++) h.runAfterDelay(i, () -> { int v = c.reglage.getInt("val"); if (vu.isEmpty() || vu.get(vu.size() - 1) != v) vu.add(v); }); }).thenExecuteAfter(95, () -> { h.assertTrue(vu.size() >= 4 && vu.size() <= 6, "la boucle : " + vu); clic.run(); h.assertFalse(t.reglage.getBoolean("joue"), "il ne s'arrête pas"); h.assertTrue(t.reglage.getIntArray("suite").length == 2, "il s'est enregistré lui-même"); vu.clear(); vu.add(c.reglage.getInt("val")); b.impulsion(b.poses().get(0), 10); })
            .thenExecuteAfter(50, () -> { h.assertFalse(t.reglage.getBoolean("joue"), "un signal le fait boucler"); partir(j); }).thenSucceed();
    }
    @GameTest(template = "vide") public static void un_propulseur_ne_s_enfile_pas(GameTestHelper h) { for (String id : List.of("propulseur", "turbine-saut", "face-amarrage", "helice", "chenille")) h.assertTrue(Catalogue.bion("essai:" + id).accueil() < Tenue.ACCUEIL, id + " se porte comme un vêtement"); h.succeed(); }
    /** Juste après une connexion, un cadre arrive parfois avant la liste des pièces : sa mesure attend. Sinon le voyant d'une ligne devient une grande plaque. */
    @GameTest(template = "vide") public static void une_pose_se_mesure_quand_sa_piece_arrive(GameTestHelper h) {
        Pose p = new Pose("essai:tard", 10, 20, 30, 8), q = Pose.exacte("essai:tard", 165, 320, 480, 8); h.assertTrue(p.bion() == null, "déjà connue"); var v = Univers.vue("essai:caisson-256"); Pose r = new Pose("essai:caisson-256", 10, 20, 30, 8);
        Seuil.prepare = true; try { Catalogue.ajouter(new Reseau.PieceVue("essai:tard", v.nom(), v.etat(), v.effet(), v.taille(), v.bouton(), v.outil(), v.secteur(), v.montage(), v.empreinte(), 0, v.connecteurs(), v.ossature(), v.foyer(), v.ep(), v.accueil(), v.lampe(), v.affiche(), v.son(), v.rayon(), v.famille())); } finally { Seuil.prepare = false; }
        h.assertTrue(p.boite().equals(r.boite()) && p.volume() == r.volume() && p.mmMax(Direction.Axis.X) == r.mmMax(Direction.Axis.X), "mesurée trop tôt : " + p.boite()); h.assertTrue(q.boite().getXsize() == r.boite().getXsize() && q.mm(Direction.Axis.X) == 165, "montée : " + q.boite()); h.succeed();
    }
    /** Un paquet part sur un autre fil : la pièce qui change entre-temps ne doit pas y toucher, sinon le joueur est éjecté. */
    @GameTest(template = "vide") public static void un_paquet_parti_ne_change_plus(GameTestHelper h) {
        CadreBE b = poser(h, A, p("bion-frappe", 31, 8, 31, 4)); Posee f = b.poses().get(0); f.reglage.put("sous", new net.minecraft.nbt.CompoundTag()); var t = b.getUpdateTag(h.getLevel().registryAccess()); String avant = t.toString();
        f.reglage.putInt("val", 7); f.reglage.getCompound("sous").putInt("x", 1); h.assertTrue(t.toString().equals(avant), "le paquet a changé en route : " + t); h.succeed();
    }
    @GameTest(template = "vide") public static void chaque_piece_a_son_rayon(GameTestHelper h) {
        Map<String, Famille> l = new LinkedHashMap<>(Map.of("bion-distance", Famille.CAPTEURS, "bion-frappe", Famille.CONTROLES, "face-dessin", Famille.LUMIERE, "caisson-256", Famille.SON, "face-solaire", Famille.ENERGIE, "wifi", Famille.DONNEES, "npu", Famille.ORDIS, "helice", Famille.BOUGE, "face-foreuse", Famille.ATELIER, "tenue-veste", Famille.PORTER)); l.put("mat", Famille.STRUCTURE); l.put("batterie", Famille.ENERGIE); l.put("prise-usb-c", Famille.DONNEES);
        l.forEach((k, f) -> { int n = Univers.vue("essai:" + k).famille(); h.assertTrue(n == f.ordinal(), k + " : " + Famille.values()[n]); }); Map<Famille, List<String>> m = new EnumMap<>(Famille.class); for (String k : List.copyOf(Univers.connues().keySet())) if (Catalogue.venues.containsKey(k) && !k.matches(".*[0-9a-f]{16}.*")) m.computeIfAbsent(Famille.values()[Univers.vue(k).famille()], x -> new ArrayList<>()).add(k.substring(k.indexOf(':') + 1)); System.out.println("[nexus] rayons : " + m); h.assertTrue(m.get(Famille.STRUCTURE).size() < 45, "trop de pièces sans rayon : " + m.get(Famille.STRUCTURE));
        var b = io.netty.buffer.Unpooled.buffer(); Reseau.PieceVue.C.encode(b, Univers.vue("essai:caisson-256")); h.assertTrue(Reseau.PieceVue.C.decode(b).son() == 128, "sa portée se perd en route"); h.succeed();
    }
    @GameTest(template = "grand", batch = "final3", timeoutTicks = 100) public static void ensemble_drone(GameTestHelper h) { EssaisEnsemble.demonter(h, "drone"); }
    @GameTest(template = "grand", batch = "final4", timeoutTicks = 100) public static void ensemble_chenilles(GameTestHelper h) { EssaisEnsemble.demonter(h, "robot-a-chenilles"); }
    @GameTest(template = "grand", batch = "final5", timeoutTicks = 100) public static void ensemble_coussin(GameTestHelper h) { EssaisEnsemble.demonter(h, "aeroglisseur"); }
    @GameTest(template = "grand", batch = "final6", timeoutTicks = 100) public static void ensemble_son(GameTestHelper h) { EssaisEnsemble.demonter(h, "mur-de-son"); }
    @GameTest(template = "grand", batch = "final7", timeoutTicks = 100) public static void ensemble_reverbion(GameTestHelper h) { EssaisEnsemble.demonter(h, "reverbion"); }
}
