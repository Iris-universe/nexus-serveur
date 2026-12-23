package nexus;

import java.nio.*;
import java.util.*;
import net.minecraft.core.*;
import net.minecraft.gametest.framework.*;
import net.minecraft.nbt.*;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.*;
import net.neoforged.neoforge.gametest.*;

/** Les vérifications du connecteur de bion : il s'emboîte dans les quatre sens, il relie, et rien d'autre ne relie deux bions. */
@GameTestHolder("nexus")
@PrefixGameTestTemplate(false)
public class EssaisConnecteur {
    private static final BlockPos P = new BlockPos(2, 1, 2); private static final int NORD = Rot.de(Direction.NORTH);
    private static CadreBE cadre(GameTestHelper h, BlockPos p) { h.setBlock(p, Registre.CADRE.get()); return h.getBlockEntity(p); }
    private static Posee poser(GameTestHelper h, CadreBE b, Pose p) { h.assertTrue(b.ajouter(p), "ne se pose pas : " + p); return b.trouver(p); }
    /** La même pièce de l'autre côté d'une autre, milieu en face du milieu. */
    private static Pose contre(Pose p, Direction d, String id, int rot) {
        Pose q = new Pose(id, 0, 0, 0, rot); int[] c = new int[3]; for (Direction.Axis a : Direction.Axis.values()) c[a.ordinal()] = a != d.getAxis() ? p.min(a) + (p.dim(a) - q.dim(a)) / 2 : d.getAxisDirection() == Direction.AxisDirection.POSITIVE ? p.max(a) : p.min(a) - q.dim(a); return new Pose(id, c[0], c[1], c[2], rot);
    }

    @GameTest(template = "vide") public static void les_dents_entrent_dans_les_creux(GameTestHelper h) {
        // au-delà de 21 mm, les dents d'une couronne butent sur une face plate : ces deux-là ne s'accouplent pas (la_regle_est_unique)
        int[][] paires = {{64, 64}, {16, 16}, {64, 28}, {28, 28}};
        for (int[] t : paires) for (int tour = 0; tour < 4; tour++) {
            double trou = 0, mord = 0; int dents = 0; double c = Math.cos(tour * Math.PI / 2), s = Math.sin(tour * Math.PI / 2);
            // en face, la droite de l'un est la gauche de l'autre
            double m = t[1] == 16 ? 16 : 32; for (double u = -m; u <= m; u += .23) for (double v = -m; v <= m; v += .23) { if (t[1] == 28 && Math.hypot(u, v) > 21) continue; double x = -u, a = Connecteur.relief(t[0], u, v), b = Connecteur.relief(t[1], x * c - v * s, x * s + v * c); mord = Math.max(mord, a + b); if (a > .9 && b > .9) h.fail("dent contre dent"); if (a > 1.99 || a > .99 && t[0] == 16) { dents++; trou = Math.max(trou, -a - b); } }
            h.assertTrue(mord < .02, t[0] + " sur " + t[1] + ", " + tour * 90 + "° : ça se chevauche de " + mord); h.assertTrue((dents > 20 || t[1] == 28) && (t[0] != t[1] || trou < .35), t[0] + " sur " + t[1] + ", " + tour * 90 + "° : du vide au bout d'une dent, " + trou);
        }
        h.succeed();
    }
    /** Dans les quatre sens, chaque aimant est en entier devant une tête de vis, et chaque vis devant un aimant : 8 couples, jamais aimant contre aimant. */
    @GameTest(template = "vide") public static void un_aimant_tombe_toujours_devant_une_vis(GameTestHelper h) {
        for (int tour = 0; tour < 4; tour++) { double c = Math.cos(tour * Math.PI / 2), s = Math.sin(tour * Math.PI / 2); int couples = 0;
            for (int k = 0; k < 8; k++) { double[] p = Connecteur.trou(k); double x = -p[0], u = x * c - p[1] * s, v = x * s + p[1] * c; for (int i = 0; i < 8; i++) { double[] q = Connecteur.trou(i); double e = Math.hypot(q[0] - u, q[1] - v); if (e < .01) { h.assertTrue(i < 4 != k < 4, "deux pareils face à face"); couples++; } else h.assertTrue(e > 5, "à cheval : " + e); } } h.assertTrue(couples == 8, tour + " : " + couples);
        }
        // rien ne se touche dans la plaque, et tout y tient
        for (int k = 0; k < 8; k++) { double[] p = Connecteur.trou(k), q = Connecteur.trou((k + 4) % 8); double r = k < 4 ? Connecteur.AIMANT + .1 : Connecteur.TETE + .1; h.assertTrue(Math.max(Math.abs(p[0]), Math.abs(p[1])) + r < Connecteur.PLAT / 2.0 - 1, "au bord"); h.assertTrue(Math.hypot(p[0], p[1]) - r > 7.35 + .8, "dans les contacts"); for (int i = 0; i < 8; i++) if (i != k) { double[] w = Connecteur.trou(i); h.assertTrue(Math.hypot(w[0] - p[0], w[1] - p[1]) > 5.6, "deux trous se touchent"); } }
        Volume.Peau p = Connecteur.corps().peau(.6, 4_000_000); double plein = (28 * 28 - (4 - Math.PI) * 9) * 3, moins = Math.PI * (6.6 * 6.6 * 1.41 + 4 * 2.6 * 2.6 * 2.6); h.assertTrue(p.fermee(), "la plaque n'est pas fermée"); h.assertTrue(Math.abs(p.contenu() - (plein - moins - 4 * 21 - 6)) < 30, "sa matière : " + p.contenu() + " mm³, attendu vers " + (plein - moins - 90)); System.out.println("[nexus] plaque : " + p.n() + " triangles, " + Math.round(p.contenu()) + " mm³"); h.succeed();
    }
    @GameTest(template = "vide") public static void la_regle_est_unique(GameTestHelper h) {
        var g = Catalogue.bion("bion_gyro"); var b = Catalogue.bion("essai:bion-64"); Connecteur plat = new Connecteur(16, 16, 32, Direction.SOUTH, 28), petit = new Connecteur(16, 16, 32, Direction.SOUTH, 16), couronne = new Connecteur(32, 32, 0, Direction.NORTH, 64), large = new Connecteur(32, 32, 0, Direction.NORTH, 28);
        h.assertTrue(Connecteur.accouple(g, plat, b, large) && Connecteur.accouple(g, plat, b, couronne) && Connecteur.accouple(b, couronne, b, couronne) && Connecteur.accouple(g, petit, g, petit), "ça devrait aller"); h.assertFalse(Connecteur.accouple(b, large, b, couronne) || Connecteur.accouple(b, couronne, b, large) || Connecteur.accouple(g, petit, b, large), "ça bute, et pourtant relié");
        for (var x : Catalogue.BIONS.values()) for (Connecteur c : x.connecteurs()) h.assertTrue(c.taille() == 28, x.id() + " a encore un " + c.taille()); for (Connecteur c : Catalogue.bion("essai:plaque-64").connecteurs()) h.assertTrue(c.plaque(), "plaque-64"); h.succeed();
    }
    /** Une fois posé : on tourne, ça reste clipsé et sous tension ; et posé à peu près à côté, ça se place seul. */
    @GameTest(template = "vide") public static void un_quart_de_tour_et_ca_s_aimante(GameTestHelper h) {
        CadreBE b = cadre(h, P); Posee dock = poser(h, b, new Pose("dock", 8, 0, 8, Rot.de(Direction.UP))), x = poser(h, b, new Pose("bion_gyro", 11, 1, 11, NORD)); b.basculer(dock); Set<Integer> vus = new HashSet<>();
        for (int i = 0; i < 4; i++) { Posee v = b.poses().get(1); vus.add(v.pose.rot()); h.assertTrue(v.on, "éteint au tour " + i); h.assertTrue(b.tourner(v, Direction.UP, true), "ne tourne pas"); } h.assertTrue(vus.size() == 4 && b.poses().get(1).pose.equals(x.pose), "quatre quarts de tour ne ramènent pas au départ : " + vus);
        // un bion plus gros, au mm, tourne aussi sans se décaler ; une cage ne tourne pas
        Pose g = new Pose("essai:bion-64", 30, 10, 30, NORD); Posee grand = poser(h, b, g); var c = Connecteur.viser(P, grand, new double[]{512, 224, 512}, Direction.UP, false, Catalogue.bion("bion_micro"), new CompoundTag(), NORD, false); h.assertTrue(c != null, "le micro ne se clipse pas"); Posee m = poser(h, b, c.pose());
        for (int i = 0; i < 4; i++) { Posee v = b.poses().get(b.poses().size() - 1); h.assertTrue(b.tourner(v, Direction.UP, i % 2 == 0) || i > 0, "le micro ne tourne pas"); h.assertTrue(Connecteur.lies(grand, b.poses().get(b.poses().size() - 1), null) || Rot.tourner(b.poses().get(b.poses().size() - 1).pose.rot(), Direction.NORTH) == Direction.DOWN, "décalé en tournant"); }
        Pose pres = new Pose("essai:bion-64", 35, 11, 30, NORD); var a = Connecteur.appeler(P, List.of(grand), pres, new CompoundTag()); h.assertTrue(a != null && a.pose().equals(new Pose("essai:bion-64", 34, 10, 30, NORD)), "les aimants n'appellent pas : " + a); h.assertTrue(Connecteur.appeler(P, List.of(grand), new Pose("essai:bion-64", 38, 10, 30, NORD), new CompoundTag()) == null, "appelé de trop loin"); h.succeed();
    }
    @GameTest(template = "vide") public static void six_faces_quatre_sens(GameTestHelper h) {
        Posee a = new Posee(new Pose("essai:bion-64", 30, 30, 30, NORD)), g = new Posee(new Pose("bion_gyro", 30, 30, 30, NORD)); int oui = 0;
        for (Direction d : Direction.values()) for (int r = 0; r < 24; r++) {
            h.assertTrue(Connecteur.lies(a, new Posee(contre(a.pose, d, "essai:bion-64", r)), null), "64 " + d + " " + r); boolean aveugle = Rot.tourner(r, Direction.NORTH) == d.getOpposite();
            for (Posee p : List.of(a, g)) { boolean l = Connecteur.lies(p, new Posee(contre(p.pose, d, "bion_gyro", r)), null); if (l) oui++; h.assertTrue(l == !(aveugle || p == g && d == Direction.NORTH), p.pose.id() + " et un gyro, " + d + ", sens " + r + " : " + l); }
        }
        h.assertTrue(oui == 120 + 100, "" + oui); h.succeed();
    }
    @GameTest(template = "vide") public static void de_travers_rien_ne_passe(GameTestHelper h) {
        CadreBE b = cadre(h, P); Posee dock = poser(h, b, new Pose("dock", 8, 0, 8, Rot.de(Direction.UP))), droit = poser(h, b, new Pose("bion_gyro", 11, 1, 11, NORD)), decale = poser(h, b, new Pose("bion_gyro", 13, 1, 12, NORD)), dessus = poser(h, b, new Pose("bion_gyro", 12, 3, 11, NORD)); b.basculer(dock);
        h.assertTrue(droit.on, "aligné, et pas de courant"); h.assertTrue(!decale.on && !dessus.on, "de travers, et le courant passe"); var v = Connecteur.voir(b); h.assertTrue(v.get(0).joints().size() + v.get(1).joints().size() == 1, "une jonction, pas " + v); h.succeed();
    }
    @GameTest(template = "vide") public static void une_chaine_entre_deux_blocs(GameTestHelper h) {
        CadreBE b = cadre(h, P), c = cadre(h, P.east()); Posee dock = poser(h, b, new Pose("dock", 51, 28, 28, Rot.de(Direction.EAST))); List<Posee> l = new ArrayList<>();
        // un dock debout, puis des bions jusque dans le bloc d'à côté, chacun tourné autrement ; le dernier est décalé d'une case
        for (int i = 0; i < 5; i++) { int x = 52 + 4 * i; l.add(poser(h, x < 64 ? b : c, new Pose("essai:bion-64", x % 64, 30, 30, i * 5))); } Posee loin = poser(h, c, new Pose("essai:bion-64", 8, 31, 30, NORD)); b.basculer(dock);
        for (Posee p : l) h.assertTrue(p.on, "la chaîne s'arrête à " + p.pose); h.assertFalse(loin.on, "décalé, et relié"); b.retirerSeule(l.get(1)); h.assertTrue(l.get(0).on && !l.get(2).on && !l.get(4).on, "un trou dans la chaîne, et ça passe"); h.succeed();
    }
    @GameTest(template = "vide") public static void un_petit_sur_un_grand(GameTestHelper h) {
        Pose g = new Pose("bion_nfc", 20, 20, 20, NORD); int r = Rot.de(Direction.WEST); for (Direction d : List.of(Direction.UP, Direction.EAST, Direction.SOUTH)) { Posee a = new Posee(g); h.assertTrue(Connecteur.lies(a, new Posee(contre(g, d, "bion_gyro", d == Direction.EAST ? Rot.de(Direction.UP) : r)), null), "gyro sur nfc " + d); Pose q = contre(g, d, "bion_gyro", d == Direction.EAST ? Rot.de(Direction.UP) : r); h.assertFalse(Connecteur.lies(a, new Posee(q.bouger(q.x() + (d.getAxis() == Direction.Axis.X ? 0 : 1), q.y() + (d.getAxis() == Direction.Axis.X ? 1 : 0), q.z())), null), "16 mm à côté"); }
        h.succeed();
    }
    @GameTest(template = "vide") public static void un_bion_de_l_etabli_a_ses_connecteurs(GameTestHelper h) {
        for (int mm : new int[]{32, 48, 64}) { var l = Plan.neuf(mm).connecteurs(); h.assertTrue(l.size() == 6 && l.stream().allMatch(c -> c.taille() == 28), mm + " mm : " + l); }
        Plan p = Plan.neuf(48); h.assertTrue(p.ajouter("bouton"), "bouton"); var l = p.connecteurs(); h.assertTrue(l.size() == 5, "le bouton prend sa face : " + l); String id = Plans.inscrire(p, false); var b = Catalogue.bion(id); Plan k = Plan.neuf(48); k.ajouter("pogo"); h.assertTrue(k.connecteurs().size() == 6, "des contacts ont enlevé un connecteur"); h.assertTrue(b.connecteurs().size() == 5, "perdus en route : " + b.connecteurs());
        Direction libre = null; for (Connecteur c : b.connecteurs()) libre = c.vers(); Direction pris = null; for (Direction d : Direction.values()) { boolean la = false; for (Connecteur c : b.connecteurs()) la |= c.vers() == d; if (!la) pris = d; }
        if (b.taille().equals(List.of(48, 48, 48))) { Pose q = new Pose(id, 20, 20, 20, NORD); h.assertTrue(Connecteur.lies(new Posee(q), new Posee(contre(q, libre, id, Rot.composer(NORD, NORD))), null) || pris == libre.getOpposite(), "deux de l'établi, face à face"); }
        // vu par le joueur : la même liste au bout du fil
        var o = io.netty.buffer.Unpooled.buffer(); Connecteur.ecrire(o, b.connecteurs()); h.assertTrue(Connecteur.lire(o).equals(b.connecteurs()), "le réseau les abîme"); h.succeed();
    }
    @GameTest(template = "vide") public static void les_anciennes_constructions_restent_reliees(GameTestHelper h) {
        var r = h.getLevel().registryAccess(); CadreBE b = cadre(h, P); Pose d = new Pose("dock", 8, 0, 8, Rot.de(Direction.UP)), x = new Pose("bion_gyro", 9, 1, 9, NORD), y = new Pose("bion_gyro", 10, 3, 10, NORD); for (Pose p : List.of(d, x, y)) poser(h, b, p);
        b.basculer(b.trouver(d)); h.assertFalse(b.trouver(x).on, "neuf et de travers"); b.basculer(b.trouver(d)); CompoundTag t = b.saveWithoutMetadata(r); t.remove("liens"); b.loadWithComponents(t, r); b.basculer(b.trouver(d)); h.assertTrue(b.trouver(x).on && b.trouver(y).on, "une ancienne construction s'est éteinte");
        // sauvée et relue : pareil. Une pièce reprise suit la règle d'aujourd'hui
        b.loadWithComponents(b.saveWithoutMetadata(r), r); h.assertTrue(b.trouver(y).ancien && b.trouver(y).on, "oublié en route"); b.retirerSeule(b.trouver(y)); h.assertTrue(b.ajouter(y) && !b.trouver(y).on && b.trouver(x).on, "reposée de travers"); h.succeed();
    }
    @GameTest(template = "vide") public static void on_vise_et_ca_se_clipse(GameTestHelper h) {
        CadreBE b = cadre(h, P); BlockPos pos = h.absolutePos(P); Pose grand = new Pose("essai:bion-64", 30, 10, 30, NORD); poser(h, b, grand); var j = h.makeMockServerPlayerInLevel(); j.setGameMode(GameType.SURVIVAL); j.getInventory().clearContent(); Vec3 pied = Vec3.atBottomCenterOf(pos.north()); j.setPos(pied.x, pied.y, pied.z);
        for (String id : List.of("bion_gyro", "bion_micro", "essai:bion-64")) for (Direction d : Direction.values()) for (int r : new int[]{0, 1, 2, 3, 9, 14, 23}) {
            var s = CadreBE.objet(id); s.set(Registre.ROT.get(), r); j.setItemInHand(InteractionHand.MAIN_HAND, s); Vec3 m = grand.boite().getCenter(), n = Vec3.atLowerCornerOf(d.getNormal()); double e = .012; Vec3 v = Vec3.atLowerCornerOf(pos).add(m).add(n.scale(1 / 32.0)).add(d.getAxis() == Direction.Axis.X ? 0 : e, d.getAxis() == Direction.Axis.Y ? 0 : -e, d.getAxis() == Direction.Axis.Z ? 0 : e);
            var c = Grille.viser(h.getLevel(), new BlockHitResult(v, d, pos, false), n.reverse(), j, s, false); h.assertTrue(c.ok() && (c.clip() || id.startsWith("essai")), id + " " + d + " " + r + " ne se clipse pas : " + c); Vec3 k = c.pose().boite().getCenter().subtract(m); double cote = k.subtract(n.scale(k.dot(n))).length(); h.assertTrue(cote < .0011, id + " " + d + " : pas en face, " + cote * 1024 + " mm");
            if (id.equals("bion_gyro")) h.assertFalse(c.pose().montee(), "sur la grille quand ça tombe juste"); if (c.clip() && Rot.tourner(r, Direction.NORTH) != d.getOpposite()) h.assertTrue(c.pose().rot() == r, "le sens choisi a changé : " + r + " → " + c.pose().rot());
            h.assertTrue(BionItem.poser(j, c.pos(), c.pose()), "le serveur refuse"); Posee q = b.trouver(c.pose()); h.assertTrue(q != null && Connecteur.lies(b.trouver(grand), q, null), id + " " + d + " " + r + " posé mais pas relié"); b.retirerSeule(q);
        }
        // au mm, il faut un vrai connecteur en face
        j.setItemInHand(InteractionHand.MAIN_HAND, CadreBE.objet("bion_micro")); h.assertFalse(BionItem.poser(j, pos, Pose.exacte("bion_micro", 488, 230, 488, NORD)), "posé au mm sans rien en face"); j.discard(); h.getLevel().getServer().getPlayerList().remove(j); h.succeed();
    }
    @GameTest(template = "vide") public static void le_stl_a_son_motif_et_se_ferme(GameTestHelper h) {
        record Cas(int mm, String c, double pas) {} for (Cas k : List.of(new Cas(16, null, .5), new Cas(32, null, 2), new Cas(48, "bouton", .7), new Cas(64, "pogo", 2), new Cas(128, null, 2))) {
            int mm = k.mm; Plan p = Plan.neuf(mm); if (k.c != null) h.assertTrue(p.ajouter(k.c), k.c); long t = System.nanoTime(); Volume v = p.volume(); var q = v.peau(k.pas, 4_000_000); t = System.nanoTime() - t; h.assertTrue(q.n() > 100 && q.fermee(), mm + " mm " + k.c + " : la peau est ouverte"); h.assertTrue(ByteBuffer.wrap(q.stl()).order(ByteOrder.LITTLE_ENDIAN).getInt(80) == q.n(), "STL mal écrit");
            float bas = 999, haut = -999; for (int i = 1; i < q.n() * 9; i += 3) { bas = Math.min(bas, q.t()[i]); haut = Math.max(haut, q.t()[i]); } h.assertTrue(Math.abs(haut - bas - mm - (mm == 16 ? 2 * Connecteur.CLE : 0)) < .02, mm + " mm : hauteur " + (haut - bas));
            // les trous de la coque sont ceux de la plaque : on entre droit dans chaque avant-trou, il y a de la matière autour et au fond
            for (Connecteur c : p.connecteurs()) if (c.plaque()) for (int n = 4; n < 8; n++) { double[] o = Connecteur.trou(n); for (double f : new double[]{.5, Connecteur.EP + 1, Connecteur.VIS_L}) h.assertTrue(v.en(pt(c, o[0], o[1], f)) > 0, mm + " " + c.cote() + " : la vis " + n + " bute à " + f); for (double f : new double[]{Connecteur.EP + 1, Connecteur.VIS_L}) for (int e = 0; e < 4; e++) h.assertTrue(v.en(pt(c, o[0] + 1.5 * Math.cos(e * Math.PI / 2), o[1] + 1.5 * Math.sin(e * Math.PI / 2), f)) < 0, mm + " " + c.cote() + " : la vis " + n + " ne mord dans rien à " + f); h.assertTrue(v.en(pt(c, o[0], o[1], Connecteur.VIS_L + 1)) < 0, "le bossage est ouvert au fond"); }
            System.out.println("[nexus] coque " + mm + " mm" + (k.c == null ? "" : " + " + k.c) + " : " + q.n() + " triangles, " + p.connecteurs().size() + " connecteurs, " + t / 1000000 + " ms");
        } h.succeed();
    }
    /** Un point vu depuis un connecteur : u, v sur la face, et la profondeur. */
    private static double[] pt(Connecteur c, double u, double v, double fond) { int[] x = Connecteur.axes(c.vers()); double[] m = {c.x(), c.y(), c.z()}; m[x[0]] += u; m[x[1]] += v; m[c.vers().getAxis().ordinal()] -= c.vers().getAxisDirection().getStep() * fond; return m; }
}
