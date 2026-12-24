package nexus;

import java.util.*;
import net.minecraft.core.*;
import net.minecraft.gametest.framework.*;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.*;
import nexus.Scene.Quoi;

/** Les affiches : les régler, seules ou toutes ensemble ; ce qu'une valeur leur fait ; ce qu'elles gardent ; le film du socle. */
@GameTestHolder("nexus")
@PrefixGameTestTemplate(false)
public class EssaisAffiche {
    private static final int NORD = Rot.de(Direction.NORTH); private static final BlockPos P = new BlockPos(2, 1, 2); private static final byte[] RIEN = {};
    private static Posee poser(GameTestHelper h, Pose p) { if (!(h.getBlockState(P).getBlock() instanceof CadreBlock)) h.setBlock(P, Registre.CADRE.get()); CadreBE c = h.getBlockEntity(P); h.assertTrue(c.ajouter(p), p.id() + " ne se pose pas"); return c.trouver(p); }
    private static Posee poser(GameTestHelper h, String id, int x, int y, int z) { return poser(h, new Pose(id, x, y, z, NORD)); }
    private static Posee plaque(GameTestHelper h, Posee cage, String id, Direction d) { Pose f = Grille.plaque(Catalogue.bion(id), cage.pose, d, 0); if (f == null) h.fail(id + " ne va pas sur le cubion"); return poser(h, f); }
    @SuppressWarnings("removal") private static ServerPlayer joueur(GameTestHelper h) { ServerPlayer j = h.makeMockServerPlayerInLevel(); j.setGameMode(GameType.CREATIVE); Vec3 v = h.absoluteVec(Vec3.atBottomCenterOf(P.north())); j.setPos(v.x, v.y, v.z); return j; }
    private static boolean regler(GameTestHelper h, ServerPlayer j, Posee p, Quoi q, int c, String mot, byte[] d, boolean on, boolean tous) { return Affiche.recevoir(j, new Reseau.Afficher(h.absolutePos(P), p.pose, q.ordinal(), c, mot, d, on, tous)); }
    private static Quoi scene(Posee p) { return Affiche.scene(Affiche.de(p.pose), p.reglage); }

    @GameTest(template = "vide", batch = "affiche1") public static void une_affiche_se_regle_seule_ou_avec_les_autres(GameTestHelper h) {
        Posee c = poser(h, "cubion", 28, 0, 28), m = plaque(h, c, "essai:face-matrice-64", Direction.NORTH), u = plaque(h, c, "essai:face-couleur", Direction.SOUTH), e = plaque(h, c, "essai:face-ecran", Direction.EAST); h.assertTrue(m.on && u.on && e.on, "posées, elles s'allument"); ServerPlayer j = joueur(h); CadreBE b = h.getBlockEntity(P);
        h.assertTrue(regler(h, j, m, Quoi.ARC, 0x112233, "", RIEN, true, false), "réglage refusé"); h.assertTrue(scene(m) == Quoi.ARC && scene(u) == Quoi.COULEUR && scene(e) == Quoi.HEURE, "elle seule change");
        h.assertTrue(regler(h, j, m, Quoi.TEXTE, 0xFF0000, "Salut", RIEN, true, true), "texte refusé"); h.assertTrue(scene(m) == Quoi.TEXTE && scene(e) == Quoi.TEXTE && e.reglage.getString(Affiche.MOT).equals("Salut") && scene(u) == Quoi.COULEUR && Affiche.couleur(Affiche.de(u.pose), u.reglage) == 0xFF0000, "toute la machine, chacune ce qu'elle peut");
        h.assertFalse(regler(h, j, u, Quoi.TEXTE, 0, "", RIEN, true, false), "une face unie n'écrit pas"); h.assertFalse(regler(h, j, m, Quoi.DESSIN, 0, "", new byte[12], true, false), "un dessin de 12 points"); byte[] d = new byte[256]; Arrays.fill(d, (byte) 127); regler(h, j, m, Quoi.DESSIN, 0, "", d, true, false); h.assertTrue(Affiche.dessin(m.reglage)[5] == 63, "couleurs hors palette");
        Vec3 v = h.absoluteVec(Vec3.atBottomCenterOf(P)); j.setPos(v.x + 40, v.y, v.z); h.assertFalse(regler(h, j, m, Quoi.ARC, 0, "", RIEN, true, false), "de trop loin"); h.assertTrue(b.poses().size() == 4, "pièces"); h.succeed();
    }
    @GameTest(template = "vide", batch = "affiche1") public static void eteinte_a_la_main_elle_le_reste(GameTestHelper h) {
        Posee c = poser(h, "cubion", 28, 0, 28), u = plaque(h, c, "essai:face-couleur", Direction.NORTH), x = plaque(h, c, "essai:face-encre", Direction.EAST); ServerPlayer j = joueur(h); CadreBE b = h.getBlockEntity(P); regler(h, j, u, Quoi.COULEUR, 0xFFFFFF, "", RIEN, false, false); h.assertFalse(u.on, "encore allumée"); int l0 = Affiche.lumiere(Affiche.de(u.pose), u); h.assertTrue(l0 == 0, "éteinte, elle éclaire");
        regler(h, j, x, Quoi.HEURE, 0, "", RIEN, false, false); h.assertTrue(!x.on && x.reglage.contains(Affiche.GEL), "l'encre ne garde pas l'heure"); regler(h, j, x, Quoi.HEURE, 0, "", RIEN, true, false); h.assertTrue(x.on && !x.reglage.contains(Affiche.GEL), "l'encre reste figée");
        plaque(h, c, "essai:face-ecran", Direction.WEST); h.assertFalse(u.on, "une voisine posée la rallume"); regler(h, j, u, Quoi.COULEUR, 0xFFFFFF, "", RIEN, true, false); h.assertTrue(u.on && Affiche.lumiere(Affiche.de(u.pose), u) == 14, "blanche, elle éclaire : " + Affiche.lumiere(Affiche.de(u.pose), u)); Valeurs.forcer(b, c, 50); h.assertTrue(Affiche.lumiere(Affiche.de(u.pose), u) == 7, "à moitié : " + Affiche.lumiere(Affiche.de(u.pose), u)); h.succeed();
    }
    @GameTest(template = "vide", batch = "affiche2", timeoutTicks = 200) public static void un_ecran_montre_la_mesure_puis_l_oublie(GameTestHelper h) {
        Posee c = poser(h, "cubion", 28, 0, 28), e = plaque(h, c, "essai:face-ecran", Direction.NORTH), d = poser(h, "essai:bion-lumiere-ambiante", 30, 8, 30); CadreBE b = h.getBlockEntity(P); h.assertTrue(b.relies(d).stream().anyMatch(n -> n.p() == e), "pas reliés"); regler(h, joueur(h), e, Quoi.MESURE, 0xFFFFFF, "", RIEN, true, false);
        h.startSequence().thenExecuteAfter(25, () -> { h.assertTrue(e.reglage.contains(Affiche.VALEUR), "rien reçu : " + e.reglage); h.assertTrue(e.on && e.reglage.getInt(Affiche.VALEUR) == d.reglage.getInt("val"), "un autre nombre : " + e.reglage + d.reglage); b.retirer(d); }).thenExecuteAfter(5, () -> h.assertFalse(e.reglage.contains(Affiche.VALEUR), "elle s'en souvient : " + e.reglage)).thenSucceed();
    }
    @GameTest(template = "vide", batch = "affiche2", timeoutTicks = 120) public static void le_socle_joue_son_film_quand_le_cubion_arrive(GameTestHelper h) {
        Posee s = poser(h, "essai:socle-lumineux", 24, 0, 24); h.assertFalse(s.reglage.contains(Affiche.FILM), "un film sans cubion"); CadreBE b = h.getBlockEntity(P); Pose c = new Pose("cubion", 25, 1, 25, NORD); h.assertTrue(b.ajouter(c), "le cubion ne va pas dessus"); Posee cage = b.trouver(c); h.assertTrue(b.relies(cage).stream().anyMatch(n -> n.p() == s), "le cubion n'est pas clipsé au socle"); h.assertTrue(s.reglage.contains(Affiche.FILM) && s.on, "pas de film : " + s.reglage);
        int[] y = s.reglage.getIntArray(Affiche.HAUTEUR); h.assertTrue(y.length == 2 && y[1] - y[0] == 144, "sa hauteur : " + Arrays.toString(y)); long t = s.reglage.getLong(Affiche.FILM); h.runAfterDelay(5, () -> { plaque(h, cage, "essai:face-couleur", Direction.NORTH); h.assertTrue(s.reglage.getLong(Affiche.FILM) == t, "une face relance le film"); h.succeed(); });
    }
    @GameTest(template = "vide", batch = "affiche2") public static void rubans_et_guirlandes_se_suivent(GameTestHelper h) {
        Posee a = poser(h, "essai:ruban-led", 0, 0, 0), b = poser(h, "essai:ruban-led", 32, 0, 0); CadreBE c = h.getBlockEntity(P); h.assertTrue(c.relies(a).stream().anyMatch(n -> n.p() == b), "bout à bout, pas reliés"); h.assertTrue(regler(h, joueur(h), a, Quoi.VAGUE, 0x00FF00, "", RIEN, true, true) && scene(b) == Quoi.VAGUE, "le second ne suit pas"); poser(h, "essai:guirlande", 0, 8, 0); h.succeed();
    }
    /** Toutes les scènes, à toutes les tailles, avec et sans valeur, à toutes les heures. */
    @GameTest(template = "vide", batch = "affiche3") public static void tout_se_peint(GameTestHelper h) {
        int[] px = new int[512 * 512]; List<Scene.Etoile> ciel = List.of(new Scene.Etoile("Bion lumière", 0x2EDC6A), new Scene.Etoile("Face à encre électronique très longue", 0xA05CFF)); float[] courbe = new float[64]; for (int i = 0; i < 64; i++) courbe[i] = i * 100 / 63f; Set<Integer> images = new HashSet<>();
        for (Quoi q : Quoi.values()) for (int[] t : new int[][]{{8, 8}, {16, 16}, {48, 48}, {64, 64}, {128, 103}, {128, 128}, {64, 128}, {256, 64}}) for (int k = 0; k < 6; k++) { var v = new Scene.Vue(q, 0x40D0E2, k % 2 == 0 ? "" : "Un mot, puis un autre bien plus long", Affiche.modele("Sapin"), k == 2 ? null : 1234 - 700 * k, k * 20, k == 3 ? null : courbe, k * 4799, k * 7.3, k == 4 ? List.of() : ciel, k == 5); try { Scene.peindre(px, t[0], t[1], v); Scene.point(v, k * .3, k); Scene.barre(v, k / 6.); } catch (RuntimeException e) { h.fail(q + " en " + t[0] + " × " + t[1] + " : " + e); return; } if (t[0] == 64 && t[1] == 64 && k == 1) images.add(Arrays.hashCode(Arrays.copyOf(px, 4096))); }
        h.assertTrue(images.size() == Quoi.values().length - 1 /* sans internet, la page montre le xer */, "deux scènes pareilles : " + images.size()); for (double s = 0; s < 3.6; s += .1) for (int i = 0; i < 20; i++) Scene.film(s, i / 19., .5, i, 0x40C8FF); for (String m : Affiche.MODELES.keySet()) h.assertTrue(Affiche.modele(m).length == 256, m); h.succeed();
    }
    @GameTest(template = "vide", batch = "affiche3") public static void un_lecteur_joue_sa_file_a_l_heure(GameTestHelper h) {
        Posee c = poser(h, "cubion", 28, 0, 28), m = poser(h, "essai:bion-musique", 30, 8, 30), f = plaque(h, c, "essai:face-hp", Direction.NORTH); CadreBE b = h.getBlockEntity(P); var a = h.getLevel().registryAccess(); long t = h.getLevel().getGameTime(); var r = m.reglage;
        h.assertTrue(Son.lecteur(m.pose) && Son.portee(f.pose) == 32 && b.relies(m).stream().anyMatch(n -> n.p() == f), "pas reliés"); h.assertFalse(Son.copier(b, m, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.STICK)), "un bâton"); var d = new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.MUSIC_DISC_11);
        h.assertTrue(Son.copier(b, m, d) && d.getCount() == 1 && m.on, "le disque doit rester en main, et jouer"); Son.copier(b, m, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.MUSIC_DISC_CAT)); h.assertTrue(Son.file(r).size() == 2 && Son.cours(r, a, t).rang() == 0, "la file : " + r); long n = Son.morceau(a, "minecraft:11").lengthInTicks() + 20, k = Son.morceau(a, "minecraft:cat").lengthInTicks() + 20;
        h.assertTrue(Son.cours(r, a, t + n - 1).rang() == 0 && Son.cours(r, a, t + n).rang() == 1 && Son.cours(r, a, t + n).debut() == t + n && Son.cours(r, a, t + n + k + 5).rang() == 0 && Son.cours(r, a, t + 1000 * (n + k) + n + 3).rang() == 1, "le suivant, puis la boucle");
        Son.agir(r, a, t + n + 40, 0, 0); h.assertTrue(!Son.joue(r) && r.getInt(Son.RANG) == 1 && r.getInt(Son.PAUSE) == 40, "la pause : " + r); Son.agir(r, a, t + n + 900, 0, 0); h.assertTrue(Son.cours(r, a, t + n + 900).debut() == t + n + 860, "reprend au même endroit"); Son.agir(r, a, t + n + 900, 3, 0); h.assertTrue(Son.file(r).size() == 1 && Son.cours(r, a, t + n + 901).debut() == t + n + 860, "enlever l'autre coupe celui qui joue"); Son.agir(r, a, t + n + 900, 3, 0); h.assertFalse(Son.joue(r), "file vide"); h.assertFalse(Son.agir(r, a, t, 0, 0), "rien à lire"); h.succeed();
    }
    @GameTest(template = "vide", batch = "affiche3", timeoutTicks = 200) public static void un_signal_lit_ou_met_en_pause(GameTestHelper h) {
        Posee m = poser(h, "essai:bion-musique", 30, 0, 30), p = poser(h, "essai:haut-parleur", 31, 2, 30); CadreBE b = h.getBlockEntity(P); Son.copier(b, m, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.MUSIC_DISC_CAT)); h.assertTrue(m.on, "il ne joue pas"); b.impulsion(m, 10); h.assertFalse(m.on, "le coup ne l'arrête pas");
        h.startSequence().thenExecuteAfter(30, () -> { h.assertFalse(m.on, "il repart seul"); h.assertTrue(m.jusqua == 0, "le signal reste"); b.impulsion(m, 10); h.assertTrue(m.on, "le second ne le relance pas"); }).thenExecuteAfter(30, () -> { h.assertTrue(m.on, "arrêté à la fin du signal"); h.assertTrue(h.getBlockState(P).getSignal(h.getLevel(), h.absolutePos(P), Direction.UP) == 0, "la musique donne de la redstone"); b.basculerVers(m, true); b.basculerVers(m, false); h.assertFalse(m.on, "l'interrupteur éteint ne l'arrête pas"); }).thenSucceed();
    }
}
