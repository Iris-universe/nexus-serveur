package nexus;

import java.util.*;
import net.minecraft.core.*;
import net.minecraft.gametest.framework.*;
import net.minecraft.nbt.*;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import net.neoforged.neoforge.gametest.*;

/** Les ordinateurs : chaque pièce compte, un vrai Linux démarre, et le disque emporte ses fichiers. La machine vit au rythme de l'horloge, pas des tours du jeu : ces essais l'attendent. */
@GameTestHolder("ordi")
@PrefixGameTestTemplate(false)
public class EssaisOrdi {
    private static final int NORD = Rot.de(Direction.NORTH); private static final BlockPos A = new BlockPos(1, 1, 1), B = new BlockPos(3, 1, 1), C = new BlockPos(1, 1, 3);
    private static CustomData r(String snbt) { try { CompoundTag t = new CompoundTag(); t.put("r", TagParser.parseTag(snbt)); return CustomData.of(t); } catch (Exception e) { throw new IllegalStateException(e); } }
    private static CadreBE be(GameTestHelper h, BlockPos p) { if (!(h.getBlockState(p).getBlock() instanceof CadreBlock)) h.setBlock(p, Registre.CADRE.get()); return h.getBlockEntity(p); }
    private static Posee met(GameTestHelper h, BlockPos p, Pose q, CustomData d) { CadreBE b = be(h, p); h.assertTrue(b.ajouter(q, d), "ne se pose pas : " + q); return b.trouver(q); }
    /** Monte cette pièce à sa place, la i-ème. */
    private static Posee monter(GameTestHelper h, BlockPos p, Posee sur, String id, int i, CustomData d) { var b = new Pose("essai:" + id, 0, 0, 0, NORD).bion(); h.assertTrue(b != null, "pas de " + id); var l = Montage.places(List.of(sur), b); h.assertTrue(l.size() > i, id + " ne va pas dans " + sur.pose); Pose q = Montage.monter(b, l.get(i), 0); h.assertTrue(q != null && Montage.libre(be(h, p).poses(), q), "pas la place pour " + id + " : " + q); return met(h, p, q, d); }
    private record Pc(Posee boitier, Posee carte, Posee alim, Posee cpu, Posee ventirad, Posee ram, Posee ssd) {}
    private static final CustomData VIDE = CustomData.EMPTY;
    private static Pc tour(GameTestHelper h, BlockPos p, CustomData ssd, boolean disque) {
        Ordi.eveil = true; Posee c = met(h, p, new Pose("essai:tour-boitier", 20, 0, 20, NORD), VIDE), m = monter(h, p, c, "carte-mere", 0, VIDE), a = monter(h, p, c, "alimentation", 0, VIDE), u = monter(h, p, m, "processeur-50", 0, VIDE), v = monter(h, p, u, "ventirad", 0, VIDE), r = monter(h, p, m, "memoire-32", 0, VIDE), d = disque ? monter(h, p, c, "ssd-64", 0, ssd) : null; return new Pc(c, m, a, u, v, r, d);
    }
    /** Une batterie posée contre une prise de courant, tirée jusqu'à l'alimentation. */
    private static void courant(GameTestHelper h, BlockPos p, Posee alim) {
        BlockPos q = p.above(); met(h, q, new Pose("essai:batterie", 24, 0, 30, NORD), r("{J:400000}")); met(h, q, new Pose("essai:secteur", 30, 0, 30, NORD), VIDE); h.runAfterDelay(4, () -> relier(h, p, alim));
    }
    private static void bouton(GameTestHelper h, BlockPos p, Posee c) { Ordi.bouton(h.getLevel(), be(h, p), c); }
    private static Ordi.Marche marche(GameTestHelper h, BlockPos p, Posee c) { return Ordi.marche(h.getLevel(), h.absolutePos(p), c.pose); }
    /** Attend au rythme de l'horloge. */ private static void attendre(GameTestHelper h, boolean ok, String quoi) { if (ok) return; try { Thread.sleep(10); } catch (InterruptedException e) { Thread.currentThread().interrupt(); } h.fail(quoi); }
    private static final Map<Ordi.Marche, StringBuilder> LU = new WeakHashMap<>();
    private static boolean dit(Ordi.Marche m, String mot) { StringBuilder s = LU.computeIfAbsent(m, k -> new StringBuilder()); s.append(Ordi.serie(m)); return s.indexOf(mot) >= 0; }
    /** L'invite est là : on lui fait dire un mot sur la prise série. */
    private static void pret(GameTestHelper h, Ordi.Marche m) { attendre(h, m != null && m.unite != null, "pas démarré"); if (h.getTick() % 40 == 0) Ordi.taper(m, "\necho pret$((40+2)) > /dev/ttyS0\n"); attendre(h, dit(m, "pret42"), "Linux ne répond pas"); }

    @GameTest(template = "vide", timeoutTicks = 5000, batch = "ordi1") public static void chaque_piece_compte(GameTestHelper h) {
        Pc x = tour(h, A, VIDE, false); CadreBE b = be(h, A); bouton(h, A, x.boitier); h.assertTrue(marche(h, A, x.boitier) == null, "il démarre sans courant"); courant(h, A, x.alim);
        h.startSequence().thenIdle(12).thenExecute(() -> { h.assertTrue(Machines.sous(h.getLevel(), h.absolutePos(A), x.alim.pose), "l'alimentation n'a pas de courant"); bouton(h, A, x.boitier); h.assertTrue(marche(h, A, x.boitier) == null, "il démarre sans disque"); monter(h, A, x.boitier, "ssd-64", 0, VIDE);
            for (Posee p : List.of(x.ram, x.cpu, x.alim)) { List<ItemStack> l = new ArrayList<>(); if (p == x.cpu) l.add(b.retirerSeule(x.ventirad)); ItemStack s = b.retirerSeule(p); bouton(h, A, x.boitier); h.assertTrue(marche(h, A, x.boitier) == null, "il démarre sans " + p.pose.id()); h.assertTrue(b.ajouter(p.pose, Paquet.de(s)), "ne se remet pas"); if (p == x.cpu) h.assertTrue(b.ajouter(x.ventirad.pose, VIDE), "ventirad"); } })
        .thenIdle(12).thenExecute(() -> { relier(h, A, x.alim); }).thenIdle(12).thenExecute(() -> { bouton(h, A, x.boitier); h.assertTrue(marche(h, A, x.boitier) != null, "complet, il ne démarre pas"); h.assertTrue(b.trouver(x.boitier.pose).reglage.getBoolean("vif"), "son voyant est éteint"); })
        .thenWaitUntil(() -> pret(h, marche(h, A, x.boitier))).thenExecute(() -> { Ordi.Marche m = marche(h, A, x.boitier); Ordi.taper(m, "echo m$(grep -c MemTotal /proc/meminfo)-$(awk '/MemTotal/{print int($2/1024)}' /proc/meminfo)m > /dev/ttyS0\n"); })
        .thenWaitUntil(() -> { Ordi.Marche m = marche(h, A, x.boitier); attendre(h, dit(m, "m1-28m") || dit(m, "m1-27m"), "ce n'est pas la mémoire montée : " + LU.get(m)); })
        // une barrette arrachée : il s'éteint, et on n'en a qu'une
        .thenExecute(() -> { ItemStack s = b.retirerSeule(b.trouver(x.ram.pose)); h.assertTrue(s.getCount() == 1 && marche(h, A, x.boitier) == null, "une barrette arrachée ne l'arrête pas"); h.assertFalse(b.trouver(x.boitier.pose).reglage.contains("vif"), "éteint, son voyant brille"); h.assertFalse(Paquet.de(s).copyTag().toString().contains("vif"), "la pièce reste marquée"); h.succeed(); }).thenSucceed();
    }
    private static void relier(GameTestHelper h, BlockPos a, Posee alim) { BlockPos q = a.above(); for (Posee p : be(h, q).poses()) if (p.pose.id().endsWith("secteur")) { String non = Courant.de(h.getLevel()).relier(Borne.de(h.absolutePos(q), p.pose), Borne.de(h.absolutePos(a), alim.pose)); h.assertTrue(non == null || non.equals("Déjà relié"), "câble refusé : " + non); } }

    /** Panneau fermé, on ne prend ni ne monte rien au travers ; ouvert, oui. */
    @GameTest(template = "vide") public static void la_tole_arrete_la_main(GameTestHelper h) {
        Pc x = tour(h, A, VIDE, false); CadreBE b = be(h, A); var ssd = new Pose("essai:ssd-64", 0, 0, 0, NORD).bion(); var c = x.boitier.pose.boite(); var est = new net.minecraft.world.phys.Vec3(-1, 0, 0); var a = new net.minecraft.world.phys.Vec3(c.maxX, c.minY + 54 / 1024., c.minZ + 78 / 1024.);
        h.assertTrue(Montage.viser(b.poses(), ssd, a, est, 0) != null, "ouvert, le disque ne va pas"); Posee p = monter(h, A, x.boitier, "tour-panneau", 0, VIDE); h.assertTrue(Montage.viser(b.poses(), ssd, a, est, 0) == null, "monté à travers le panneau");
        h.assertTrue(b.vise(new net.minecraft.world.phys.Vec3(c.maxX, c.getCenter().y, c.getCenter().z), false) == p, "le panneau ne se prend pas"); h.assertTrue(b.vise(new net.minecraft.world.phys.Vec3(c.getCenter().x, c.getCenter().y, c.minZ), false) == x.boitier, "la façade n'arrête pas la main"); h.succeed();
    }
    @GameTest(template = "vide", timeoutTicks = 5000, batch = "ordi2") public static void le_disque_emporte_les_fichiers(GameTestHelper h) {
        Pc x = tour(h, A, VIDE, true), y = tour(h, B, VIDE, false); courant(h, A, x.alim); courant(h, B, y.alim); ItemStack[] s = {null};
        h.startSequence().thenIdle(12).thenExecute(() -> bouton(h, A, x.boitier)).thenWaitUntil(() -> pret(h, marche(h, A, x.boitier)))
        .thenExecute(() -> { Ordi.taper(marche(h, A, x.boitier), "echo 'bonjour é' > lettre.txt; echo range$((40+2)) > /dev/ttyS0\n"); })
        .thenWaitUntil(() -> { var m = marche(h, A, x.boitier); attendre(h, dit(m, "range42"), "il n'écrit pas : " + LU.get(m)); }).thenExecute(() -> bouton(h, A, x.boitier))   // le bouton : Linux range et s'éteint
        .thenWaitUntil(() -> attendre(h, marche(h, A, x.boitier) == null, "il ne s'éteint pas"))
        .thenExecute(() -> { s[0] = be(h, A).retirerSeule(be(h, A).trouver(x.ssd.pose)); h.assertTrue(Paquet.de(s[0]).copyTag().getCompound("r").getString("disque").length() == 16, "le disque a perdu son nom : " + Paquet.de(s[0])); bouton(h, A, x.boitier); h.assertTrue(marche(h, A, x.boitier) == null, "il démarre sans son disque"); monter(h, B, y.boitier, "ssd-64", 1, Paquet.de(s[0])); bouton(h, B, y.boitier); })
        .thenWaitUntil(() -> pret(h, marche(h, B, y.boitier))).thenExecute(() -> Ordi.taper(marche(h, B, y.boitier), "cat lettre.txt > /dev/ttyS0; python -c 'print(6*7+1000)' > /dev/ttyS0; lua -e 'print(2^11)' > /dev/ttyS0\n"))
        .thenWaitUntil(() -> { var m = marche(h, B, y.boitier); attendre(h, dit(m, "bonjour") && dit(m, "1042") && dit(m, "2048"), "le fichier n'a pas suivi : " + LU.get(m)); }).thenExecute(() -> Ordi.couper(marche(h, B, y.boitier))).thenSucceed();
    }
    @GameTest(template = "vide", timeoutTicks = 5000, batch = "ordi3") public static void ecran_clavier_souris_se_branchent(GameTestHelper h) {
        Pc x = tour(h, A, VIDE, true); courant(h, A, x.alim); monter(h, A, x.carte, "memoire-16", 1, VIDE); monter(h, A, x.carte, "carte-wifi", 0, VIDE); monter(h, A, x.boitier, "ventilateur-120", 0, VIDE); monter(h, A, x.boitier, "tour-panneau", 0, VIDE); Posee g = monter(h, A, x.carte, "carte-graphique", 0, VIDE), e = met(h, C, new Pose("essai:ecran-24", 4, 0, 40, NORD), VIDE), k = met(h, C, new Pose("essai:clavier-ordi", 4, 0, 10, NORD), VIDE), o = met(h, C, new Pose("essai:souris-ordi", 40, 0, 10, NORD), VIDE);
        CustomData[] c = {r("{paire:\"a" + h.getLevel().getRandom().nextLong() + "\"}"), r("{paire:\"b" + h.getLevel().getRandom().nextLong() + "\"}"), r("{paire:\"c" + h.getLevel().getRandom().nextLong() + "\"}")}; monter(h, A, g, "cable-usb-c", 0, c[0]); Posee pe = monter(h, C, e, "cable-usb-c", 0, c[0]); monter(h, C, e, "cable-usb-c", 1, c[1]); monter(h, C, k, "cable-usb-c", 0, c[1]); monter(h, C, e, "cable-usb-c", 2, c[2]); monter(h, C, o, "cable-usb-c", 0, c[2]);
        h.startSequence().thenIdle(12).thenExecute(() -> { bouton(h, A, x.boitier); var m = marche(h, A, x.boitier); h.assertTrue(m != null && m.plan.ecrans() == 2 && m.plan.l() == 1024 && m.plan.mo() == 48, "la carte graphique ne change rien"); h.assertTrue(m.ecrans.size() == 1 && m.claviers.size() == 1 && m.souris.size() == 1, "branchés : " + m.ecrans.size() + " " + m.claviers.size() + " " + m.souris.size()); h.assertTrue(e.reglage.getString("img").equals(m.id + "/0"), "l'écran n'a pas d'image"); be(h, C).retirerSeule(pe); })
        .thenIdle(12).thenExecute(() -> { var m = marche(h, A, x.boitier); h.assertTrue(m.ecrans.isEmpty() && m.claviers.isEmpty() && !e.reglage.contains("img"), "débranché, il montre encore"); Ordi.couper(m); }).thenSucceed();
    }
    /** Un bion branché en USB : Linux lit son programme et lui en donne un autre, qui marche. Une faute est dite, et rien ne change. */
    @GameTest(template = "vide", timeoutTicks = 5000, batch = "ordi5") public static void linux_programme_un_bion(GameTestHelper h) {
        Plan p = Plan.neuf(64); p.nom = "Lampe"; for (String q : List.of("xiao_c3", "pogo", "led_rgb")) h.assertTrue(p.ajouter(q), q); p.blocs.add(new Plan.Bloc(Programme.Sorte.CONTACT, 0, 0, 0, List.of(1))); p.blocs.add(new Plan.Bloc(Programme.Sorte.LUMIERE, 0, 0, 0, List.of())); String k = Plans.inscrire(p, false);
        Pc x = tour(h, A, VIDE, true); courant(h, A, x.alim); Posee u = met(h, C, new Pose("essai:prise-usb-c", 0, 0, 20, NORD), VIDE); Posee bi = null; for (int c = 1; c < 12 && bi == null; c++) for (int w = 0; w < 2 && bi == null; w++) { Pose q = new Pose(k, w == 0 ? c : 0, 0, w == 0 ? 20 : 20 + c, NORD); if (q.valide() && be(h, C).libre(q)) { Posee r0 = met(h, C, q, VIDE); if (be(h, C).relies(u).stream().anyMatch(n -> n.p() == r0)) bi = r0; else be(h, C).retirerSeule(r0); } } h.assertTrue(bi != null, "le bion ne touche pas la prise");
        CustomData c = r("{paire:\"u" + h.getLevel().getRandom().nextLong() + "\"}"); monter(h, A, x.carte, "cable-usb-c", 0, c); monter(h, C, u, "cable-usb-c", 0, c); Ordi.eveil = true;
        h.startSequence().thenIdle(12).thenExecute(() -> bouton(h, A, x.boitier)).thenWaitUntil(() -> pret(h, marche(h, A, x.boitier))).thenExecute(() -> Ordi.taper(marche(h, A, x.boitier), "bion > /dev/ttyS0; bion lire > /dev/ttyS0; echo fin$((40+1)) > /dev/ttyS0\n"))
        .thenWaitUntil(() -> { var m = marche(h, A, x.boitier); attendre(h, dit(m, "fin41"), "bion ne finit pas : " + LU.get(m)); h.assertTrue(dit(m, "1  Lampe") && dit(m, "contact") && dit(m, "  lumiere 0"), "mal lu : " + LU.get(m)); LU.get(m).setLength(0); Ordi.taper(m, "echo sauter > a; bion ecrire a 2> /dev/ttyS0; printf 'contact\\n a: lumiere 0.5\\n attendre 1 -> a\\n' > b; bion ecrire b > /dev/ttyS0; echo fin$((40+2)) > /dev/ttyS0\n"); })
        .thenWaitUntil(() -> { var m = marche(h, A, x.boitier); attendre(h, dit(m, "fin42"), "il n'écrit pas : " + LU.get(m)); h.assertTrue(dit(m, "ligne 1") && dit(m, "programm"), "réponse : " + LU.get(m)); })
        .thenExecute(() -> { String id = be(h, C).poses().stream().map(q -> q.pose.id()).filter(q -> q.contains(":plan-")).findFirst().orElse("rien"); Plan q = Plan.lire(Univers.connue(id).brut().getAsJsonObject("plan")); h.assertTrue(!id.equals(k) && q.blocs.size() == 3 && q.blocs.get(2).vers().equals(List.of(1)) && q.blocs.get(1).p() == 5 && q.nom.equals("Lampe") && q.version == 2, "programme : " + q.blocs); h.assertTrue(Prise.lit(Prise.ecrit(q)).stream().map(y -> y.sorte() + "" + y.p() + y.vers()).toList().equals(q.blocs.stream().map(y -> y.sorte() + "" + y.p() + y.vers()).toList()), "aller et retour : " + Prise.ecrit(q)); Ordi.couper(marche(h, A, x.boitier)); }).thenSucceed();
    }
    /** Deux cartes Wi-Fi : ils se trouvent et se parlent. Sans carte, personne. */
    @GameTest(template = "vide", timeoutTicks = 5000, batch = "ordi6") public static void deux_ordinateurs_se_parlent(GameTestHelper h) {
        Pc x = tour(h, A, VIDE, true), y = tour(h, B, VIDE, true); courant(h, A, x.alim); courant(h, B, y.alim); monter(h, A, x.carte, "carte-wifi", 0, VIDE); monter(h, B, y.carte, "carte-wifi", 0, VIDE); Ordi.eveil = true;
        h.startSequence().thenIdle(12).thenExecute(() -> { bouton(h, A, x.boitier); bouton(h, B, y.boitier); }).thenWaitUntil(() -> pret(h, marche(h, A, x.boitier))).thenWaitUntil(() -> pret(h, marche(h, B, y.boitier)))
        .thenExecute(() -> { Ordi.taper(marche(h, B, y.boitier), "echo coucou > index.html; httpd -h /root\n"); }).thenIdle(20).thenExecute(() -> { var o = marche(h, B, y.boitier); Ordi.taper(marche(h, A, x.boitier), "voisins > /dev/ttyS0; wget -qO- http://" + Prise.ip(o.plan.mac()) + "/index.html > /dev/ttyS0; ping -c1 -W1 1.1.1.1 > /dev/null 2>&1 || echo seuls$((40+2)) > /dev/ttyS0\n"); })
        .thenWaitUntil(() -> { var m = marche(h, A, x.boitier); attendre(h, dit(m, "seuls42"), "pas de réponse : " + LU.get(m)); h.assertTrue(dit(m, Prise.ip(marche(h, B, y.boitier).plan.mac())) && dit(m, "coucou"), "pas de réseau : " + LU.get(m)); Ordi.couper(m); Ordi.couper(marche(h, B, y.boitier)); }).thenSucceed();
    }
    private static final BlockPos D = new BlockPos(3, 1, 3);
    /** Fermé, il dort ; en main aussi ; rouvert ailleurs, il reprend au milieu de sa phrase, sur sa batterie. */
    @GameTest(template = "vide", timeoutTicks = 5000, batch = "ordi4") public static void le_portable_se_ferme_et_s_emporte(GameTestHelper h) {
        Ordi.eveil = true; Pose f = new Pose("essai:portable", 20, 0, 20, NORD); Posee c = met(h, A, f, VIDE); monter(h, A, c, "memoire-portable-32", 0, VIDE); monter(h, A, c, "memoire-portable-64", 1, VIDE); monter(h, A, c, "ssd-64", 0, VIDE); Posee u = monter(h, A, c, "batterie-portable", 0, r("{J:180000}")); var l = h.getLevel(); Posee[] o = {null};
        h.startSequence().thenIdle(12).thenExecute(() -> { Ordi.ouvrir(l, be(h, A), c); o[0] = ouvert(h, A); h.assertTrue(be(h, A).poses().size() == 5, "ouvert, il a perdu des pièces"); bouton(h, A, o[0]); Ordi.Marche m = marche(h, A, o[0]); h.assertTrue(m != null && m.plan.mo() == 96 && m.ecrans.size() == 1 && m.claviers.size() == 1, "il ne démarre pas sur sa batterie"); })
        .thenWaitUntil(() -> pret(h, marche(h, A, o[0]))).thenExecute(() -> Ordi.taper(marche(h, A, o[0]), "X=4; echo note$((X+1)) > /dev/ttyS0\n")).thenWaitUntil(() -> attendre(h, dit(marche(h, A, o[0]), "note5"), "il n'écrit pas"))
        .thenExecute(() -> { Ordi.fermer(l, be(h, A), o[0]); h.assertTrue(Ordi.MARCHES.stream().noneMatch(m -> m.cle.pos().equals(h.absolutePos(A))), "fermé, il tourne encore"); Posee x = be(h, A).trouver(f); h.assertTrue(x != null && x.reglage.getBoolean("veille") && !x.reglage.contains("vif") && !x.reglage.contains("img"), "mal fermé"); Ordi.ouvrir(l, be(h, A), x); o[0] = ouvert(h, A); })
        .thenWaitUntil(() -> attendre(h, marche(h, A, o[0]) != null && marche(h, A, o[0]).unite != null, "il ne reprend pas")).thenExecute(() -> {
            ItemStack s = be(h, A).retirer(o[0]); h.assertTrue(Paquet.contenu(Paquet.de(s)).size() == 4 && s.get(Registre.ID_PIECE.get()).equals("essai:portable"), "l'objet : " + s + Paquet.de(s)); int j = Paquet.contenu(Paquet.de(s)).stream().mapToInt(p -> p.reglage.getInt("J")).sum(); h.assertTrue(j > 170000 && j < 180000, "la batterie n'a pas servi, ou s'est vidée : " + j); for (Posee p : Paquet.ouvrir(f, Paquet.de(s))) h.assertTrue(be(h, D).ajouter(p.pose, CustomData.of(donnee(p))), "ne se repose pas"); })
        .thenIdle(12).thenExecute(() -> { Ordi.ouvrir(l, be(h, D), be(h, D).trouver(f)); o[0] = ouvert(h, D); }).thenWaitUntil(() -> attendre(h, marche(h, D, o[0]) != null && marche(h, D, o[0]).unite != null, "il ne reprend pas ailleurs")).thenExecute(() -> Ordi.taper(marche(h, D, o[0]), "echo suite$((X+3)) > /dev/ttyS0\n"))
        .thenWaitUntil(() -> attendre(h, dit(marche(h, D, o[0]), "suite7"), "il a oublié : " + LU.get(marche(h, D, o[0])))).thenExecute(() -> { Posee a = be(h, D).poses().stream().filter(p -> p.pose.id().endsWith("batterie-portable")).findFirst().get(); be(h, D).retirerSeule(a); }).thenIdle(60).thenExecute(() -> h.assertTrue(marche(h, D, o[0]) == null, "sans batterie, il tourne")).thenSucceed();
    }
    /** Un seul câble : le dock charge le portable, et lui apporte son écran, son clavier, sa souris. Débranché, il garde les siens. */
    @GameTest(template = "vide", timeoutTicks = 400, batch = "ordi5") public static void le_dock_tient_en_un_cable(GameTestHelper h) {
        Ordi.eveil = true; Ensemble e = Ensembles.tous().get("essai:poste-de-travail").ensemble(); BlockPos a = new BlockPos(0, 1, 1), p = a.east(); h.assertTrue(e.poser(h.getLevel(), h.absolutePos(a), x -> {}), "pas la place"); Posee o = ouvert(h, p), dock = be(h, p).poses().stream().filter(x -> x.pose.id().endsWith("dock-usb-c")).findFirst().orElseThrow();
        java.util.function.IntSupplier accu = () -> { Posee u = be(h, p).poses().stream().filter(x -> x.pose.id().endsWith("batterie-portable")).findFirst().orElseThrow(); return (int) Courant.maintenant(Courant.de(h.getLevel()).noeud(Borne.de(h.absolutePos(p), u.pose)), h.getLevel().getGameTime()); }; int[] j = {0};
        h.startSequence().thenIdle(12).thenExecute(() -> { bouton(h, p, o); h.assertTrue(marche(h, p, o) != null, "il ne démarre pas"); }).thenIdle(30).thenExecute(() -> { var m = marche(h, p, o); h.assertTrue(m != null && m.ecrans.size() == 2 && m.claviers.size() == 2 && m.souris.size() == 2 && m.docks.size() == 1, "au bout du câble : " + (m == null ? "éteint" : m.ecrans.size() + " " + m.claviers.size() + " " + m.souris.size() + " " + m.docks.size())); h.assertTrue(dock.reglage.getInt("W") == 45, "il ne charge pas"); h.assertTrue(m.ecrans.get(1).p().reglage.getString("img").endsWith("/0"), "le grand écran ne recopie pas"); m.unite.cadrans[1].store(0, 31, 1); j[0] = accu.getAsInt(); })
        .thenIdle(100).thenExecute(() -> { int k = accu.getAsInt() - j[0]; h.assertTrue(k > 80 && k < 160, "45 W moins 18, cinq secondes : " + k + " J"); CadreBE b = be(h, p); h.assertTrue(marche(h, p, o).ecrans.get(1).p().reglage.getString("img").endsWith("/1"), "un programme y dessine, il recopie encore"); b.retirerSeule(b.poses().stream().filter(x -> x.pose.id().endsWith("cable-usb-c") && x.pose.rot() == 20).findFirst().orElseThrow()); })
        .thenIdle(30).thenExecute(() -> { var m = marche(h, p, o); h.assertTrue(m != null && m.ecrans.size() == 1 && m.docks.isEmpty() && !dock.reglage.contains("W"), "débranché, il se croit au dock"); h.succeed(); });
    }
    private static CompoundTag donnee(Posee p) { CompoundTag t = new CompoundTag(); t.put("r", p.reglage); return t; }
    private static Posee ouvert(GameTestHelper h, BlockPos p) { return be(h, p).poses().stream().filter(x -> x.pose.id().endsWith("portable-ouvert")).findFirst().orElseThrow(() -> new IllegalStateException("il ne s'ouvre pas")); }
}
