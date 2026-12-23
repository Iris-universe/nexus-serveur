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
        // au-delà de 21 mm, les dents du grand butent sur une face qui n'a qu'un petit : le mod n'en tient pas compte, l'export du plan le dit
        int[][] paires = {{64, 64}, {16, 16}, {64, 16}};
        for (int[] t : paires) for (int tour = 0; tour < 4; tour++) {
            double trou = 0, mord = 0; int dents = 0; double c = Math.cos(tour * Math.PI / 2), s = Math.sin(tour * Math.PI / 2);
            // en face, la droite de l'un est la gauche de l'autre
            double m = t[1] == 16 ? 16 : 32; for (double u = -m; u <= m; u += .23) for (double v = -m; v <= m; v += .23) { if (t[1] == 16 && Math.hypot(u, v) > 21) continue; double x = -u, a = Connecteur.relief(t[0], u, v), b = Connecteur.relief(t[1], x * c - v * s, x * s + v * c); mord = Math.max(mord, a + b); if (a > .9 && b > .9) h.fail("dent contre dent"); if (a > 1.99 || a > .99 && t[1] == 16) { dents++; trou = Math.max(trou, -a - b); } }
            h.assertTrue(mord < .02, t[0] + " sur " + t[1] + ", " + tour * 90 + "° : ça se chevauche de " + mord); h.assertTrue((dents > 20 || t[0] != t[1]) && (t[0] != t[1] || trou < .35), t[0] + " sur " + t[1] + ", " + tour * 90 + "° : du vide au bout d'une dent, " + trou);
        }
        h.succeed();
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
        for (int mm : new int[]{32, 48, 64}) { var l = Plan.neuf(mm).connecteurs(); h.assertTrue(l.size() == 6 && l.stream().allMatch(c -> c.taille() == (mm == 64 ? 64 : 16)), mm + " mm : " + l); }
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
        for (int mm : new int[]{32, 48, 64, 128}) for (String c : new String[]{null, "bouton", "pogo"}) {
            Plan p = Plan.neuf(mm); if (c != null && !p.ajouter(c)) continue; ByteBuffer b = ByteBuffer.wrap(p.stl()).order(ByteOrder.LITTLE_ENDIAN); int n = b.getInt(80); Map<List<Integer>, Integer> bords = new HashMap<>(); float[] bas = {999, 999, 999}, haut = {-999, -999, -999};
            for (int i = 0; i < n; i++) { List<List<Integer>> q = new ArrayList<>(); for (int k = 0; k < 3; k++) { List<Integer> o = new ArrayList<>(); for (int a = 0; a < 3; a++) { float f = b.getFloat(84 + 50 * i + 12 + 12 * k + 4 * a); o.add(Math.round(f * 2000)); bas[a] = Math.min(bas[a], f); haut[a] = Math.max(haut[a], f); } q.add(o); }
                for (int k = 0; k < 3; k++) { var u = q.get(k); var w = q.get((k + 1) % 3); if (u.equals(w)) continue; List<Integer> e = new ArrayList<>(u); e.addAll(w); if (bords.merge(e, 1, Integer::sum) == 0) bords.remove(e); List<Integer> x = new ArrayList<>(w); x.addAll(u); if (bords.merge(x, -1, Integer::sum) == 0) bords.remove(x); } }
            float dent = mm >= 64 ? Connecteur.DENT : Connecteur.CLE; h.assertTrue(bords.isEmpty(), mm + " mm " + c + " : " + bords.size() + " bords ouverts sur " + n + " triangles"); h.assertTrue(Math.abs(haut[2] - bas[2] - mm - 2 * dent) < .02 || c != null && !c.equals("pogo"), mm + " mm : les dents ne dépassent pas, " + (haut[2] - bas[2]));
            System.out.println("[nexus] coque " + mm + " mm" + (c == null ? "" : " + " + c) + " : " + n + " triangles, " + p.connecteurs().size() + " connecteurs");
        } h.succeed();
    }
}
