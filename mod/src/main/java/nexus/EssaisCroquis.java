package nexus;

import com.google.gson.*;
import java.util.*;
import net.minecraft.core.*;
import net.minecraft.gametest.framework.*;
import net.neoforged.neoforge.gametest.*;

/** Dessiner un bion en 3D : les trous tombent au bon endroit, les deux moitiés sont fermées et s'emboîtent, ce qui ne va pas se voit, les anciens plans s'ouvrent. */
@GameTestHolder("nexus")
@PrefixGameTestTemplate(false)
public class EssaisCroquis {
    private static Plan plan(int mm, int base, String... c) { Plan p = Plan.neuf(mm); p.partir(base, 3); p.nom = "Dessin"; for (String s : c) if (!p.ajouter(s)) throw new GameTestAssertException(s + " n'entre pas dans " + mm); return p; }
    private static boolean dit(Plan p, String s) { return p.soucis().stream().anyMatch(x -> x.texte().contains(s)); }
    private static boolean refuse(Runnable r) { try { r.run(); return false; } catch (IllegalStateException e) { return true; } }
    private static boolean plein(Volume v, double x, double y, double z) { return v.en(new double[]{x, y, z}) < 0; }
    static final String PCB = "{\"mm\":[40,30],\"trous\":[[4,4,2.2],[36,4,2.2],[4,26,2.2],[36,26,2.2]],\"composants\":[[\"ws2812\",20,15,0,0]]}";
    private static Croquis.Carte carte() { return Croquis.Carte.de("Essai", "essai:carte", Circuit.lire(JsonParser.parseString(PCB).getAsJsonObject())); }

    @GameTest(template = "vide") public static void un_dessin_se_relit_et_un_faux_est_refuse(GameTestHelper h) {
        Plan p = plan(64, 0, "xiao_s3", "bouton"); p.dessin.miroir = true; p.dessin.ajouts.add(new Croquis.Ajout(Croquis.TROU, Direction.EAST, 20, 20, 6)); p.dessin.carte = carte(); Plan q = Plan.deballer(p.emballer()); h.assertTrue(q != null && q.json().equals(p.json()), "aller-retour");
        for (String f : List.of("{\"paroi\":99}", "{\"couvercle\":9}", "{\"solides\":[[0,0,0,0,65,64,64,0,0,1,0]]}", "{\"solides\":[[0,9,0,0,9,64,64,0,0,1,0]]}", "{\"solides\":[[7,0,0,0,64,64,64,0,0,1,0]]}", "{\"solides\":[[0,0,0,0,64,64,64,0,0,17,0]]}", "{\"ajouts\":[[\"canon\",1,3,3,3]]}", "{\"ajouts\":[[\"connecteur\",1,3,3,29]]}", "{\"ajouts\":[[\"trou\",1,3,999,3]]}", "{\"carte\":{\"mm\":[1,2]}}")) { JsonObject o = p.json(), d = o.getAsJsonObject("dessin"); JsonParser.parseString(f).getAsJsonObject().entrySet().forEach(e -> d.add(e.getKey(), e.getValue())); h.assertTrue(refuse(() -> Plan.lire(o)), "accepté : " + f); }
        JsonObject o = p.json(); JsonArray l = new JsonArray(); for (int i = 0; i < 49; i++) l.add(JsonParser.parseString("[0,0,0,0,64,64,64,0,0,1,0]")); o.getAsJsonObject("dessin").add("solides", l); h.assertTrue(refuse(() -> Plan.lire(o)), "49 formes"); h.succeed();
    }
    /** Sur chacune des six faces : le logement, les quatre trous de vis de la plaque et son passage de fils tombent en face, avec du plastique autour des vis. */
    @GameTest(template = "vide") public static void les_trous_tombent_en_face_de_la_plaque(GameTestHelper h) {
        for (Direction d : Direction.values()) { Plan p = plan(64, 0); p.dessin.couvercle = null; p.dessin.ajouts.clear(); p.dessin.ajouts.add(new Croquis.Ajout(Croquis.CONNECTEUR, d, 30, 35, Connecteur.PLAT)); var l = p.connecteurs(); h.assertTrue(l.size() == 1 && l.get(0).vers() == d, d + " : " + l); Connecteur c = l.get(0); Volume v = p.volume(); int[] a = Connecteur.axes(d); int k = d.getAxis().ordinal(), s = d.getAxisDirection().getStep();
            for (int i = 0; i < 8; i++) { double[] t = Connecteur.trou(i); double[] q = {c.x(), c.y(), c.z()}; q[a[0]] += t[0]; q[a[1]] += t[1]; q[k] -= s * 1.5; h.assertFalse(v.en(q) < 0, d + " : le logement est bouché"); q[k] -= s * 2.2; h.assertTrue(v.en(q) < 0 == i < 4, d + ", " + i + " : " + (i < 4 ? "pas d'appui derrière l'aimant" : "pas de trou de vis")); if (i > 3) { q[a[0]] += 1.6; h.assertTrue(v.en(q) < 0, d + " : la vis n'a pas de plastique"); } }
            double[] q = {c.x(), c.y(), c.z()}; q[k] -= s * 4; h.assertFalse(v.en(q) < 0, d + " : les fils ne passent pas"); }
        // tirer la face emmène le connecteur et ses trous
        Plan p = plan(64, 0); p.dessin.ajouts.clear(); p.dessin.ajouts.add(new Croquis.Ajout(Croquis.CONNECTEUR, Direction.EAST, 32, 32, 28)); var s = p.dessin.solides.get(0); p.dessin.solides.set(0, s.en(s.a(), new int[]{50, 64, 64})); h.assertTrue(p.connecteurs().get(0).x() == 50, "resté en l'air : " + p.connecteurs()); h.succeed();
    }
    /** Le corps et son couvercle : fermés, l'un sans l'autre troués, et la lèvre entre avec son jeu sans mordre. */
    @GameTest(template = "vide", timeoutTicks = 400) public static void le_couvercle_entre_dans_le_corps(GameTestHelper h) {
        for (int base : new int[]{0, 3, 4}) { Plan p = plan(32, base); Volume a = p.volume(Croquis.CORPS), b = p.volume(Croquis.COUVERCLE); int levre = 0; for (double x = .3; x < 32; x += 1.1) for (double y = .3; y < 32; y += .7) for (double z = .3; z < 32; z += 1.1) { boolean u = plein(a, x, y, z), v = plein(b, x, y, z); h.assertFalse(u && v, "les deux au même endroit : " + x + " " + y + " " + z); if (v && y < p.dessin.coupe(p)) levre++; } h.assertTrue(levre > 20, "pas de lèvre : " + levre);
            for (Volume v : List.of(a, b)) { var q = v.peau(2, 120_000); h.assertTrue(q.n() > 50 && q.fermee() && q.contenu() > 200, Croquis.BASES[base] + " : pas fermé, " + q.n() + " triangles"); } } h.succeed();
    }
    @GameTest(template = "vide") public static void chaque_piece_fait_ses_trous(GameTestHelper h) {
        Plan p = plan(64, 0); var m = new Croquis.Masse(p); var x = Croquis.contre(p, m, "xiao_s3", Direction.NORTH, 32, 12); p.composants.add(x); h.assertTrue(p.composants.get(0).z() == 3, "la carte n'est pas contre la paroi : " + x); Volume v = p.volume(); float[] u = x.boites().get(1); h.assertFalse(plein(v, (u[0] + u[3]) / 2, (u[1] + u[4]) / 2, 1.5), "la prise USB est bouchée"); h.assertTrue(plein(v, x.x() - 1, x.y() + 1, x.z() + 10), "la carte n'a pas de logement");
        var b = Croquis.contre(p, m, "bouton", Direction.EAST, 40, 40); p.composants.add(b); v = p.volume(); h.assertTrue(b.max(0) == 64 && !plein(v, 63.5, 40, 40) && plein(v, 63.5, 40, 47), "le bouton : " + b); h.assertTrue(p.soucis().stream().noneMatch(Plan.Souci::bloque), "" + p.soucis());
        p.dessin.ajouts.add(new Croquis.Ajout(Croquis.USB, Direction.SOUTH, 32, 40, 0)); p.dessin.ajouts.add(new Croquis.Ajout(Croquis.PIEDS, Direction.DOWN, 0, 0, 0)); v = p.volume(); h.assertFalse(plein(v, 32, 40, 62) || plein(v, 36, 40, 62), "le trou USB"); h.assertTrue(plein(v, 32, 44.2, 62), "le trou USB est trop haut"); h.assertTrue(Croquis.pieds(m, Direction.DOWN).size() == 4 && Fiche.quincaillerie(p).get("pieds autocollants Ø 8") == 4, "les pieds");
        // la symétrie répète la pièce de face, et la forme
        p.dessin.ajouts.clear(); p.dessin.ajouts.add(new Croquis.Ajout(Croquis.TROU, Direction.EAST, 40, 20, 6)); p.dessin.miroir = true; v = p.volume(); h.assertFalse(plein(v, 62, 40, 20) || plein(v, 2, 40, 20), "la symétrie"); h.succeed();
    }
    /** Le circuit : ses plots sous ses vrais trous, percés, sans traverser la paroi ; et ses vis dans la liste. */
    @GameTest(template = "vide") public static void les_plots_suivent_le_vrai_circuit(GameTestHelper h) {
        Plan p = plan(64, 0); p.dessin.ajouts.clear(); var c = Croquis.contre(p, new Croquis.Masse(p), carte(), Direction.DOWN, 32, 32); p.dessin.carte = c; Volume v = p.volume(); h.assertTrue(c.trous().size() == 4, "trous : " + c.trous().size());
        for (float[] t : c.trous()) { double[] q = c.point(t[0], c.y(), t[1]); h.assertTrue(plein(v, q[0] + 1.7, q[1] - .5, q[2]) && !plein(v, q[0], q[1] - .5, q[2]) && plein(v, q[0], .5, q[2]), "un plot n'est pas sous son trou"); }
        h.assertTrue(p.soucis().stream().noneMatch(Plan.Souci::bloque) && p.besoin().get("ws2812") == 1 && Fiche.quincaillerie(p).get("vis M2 x 6 (circuit)") == 4, "" + p.soucis() + Fiche.quincaillerie(p)); p.dessin.carte = c.en(new int[]{-3, c.ou()[1], c.ou()[2]}, c.rot()); h.assertTrue(dit(p, "n'entre pas"), "un circuit dans la paroi"); h.succeed();
    }
    @GameTest(template = "vide") public static void ce_qui_ne_va_pas_se_voit(GameTestHelper h) {
        Plan p = plan(64, 0); h.assertTrue(p.soucis().isEmpty(), "un cube neuf : " + p.soucis()); p.dessin.ajouts.set(0, new Croquis.Ajout(Croquis.CONNECTEUR, Direction.DOWN, 8, 32, 28)); h.assertTrue(dit(p, "déborde"), "au bord"); p.dessin.ajouts.set(0, new Croquis.Ajout(Croquis.CONNECTEUR, Direction.DOWN, 32, 32, 28)); p.dessin.ajouts.add(new Croquis.Ajout(Croquis.TROU, Direction.DOWN, 40, 32, 5)); h.assertTrue(dit(p, "se touchent"), "un trou dans le connecteur"); p.dessin.ajouts.remove(1);
        p.composants.add(new Plan.Compo("gyro", 22, 4, 24, Rot.de(Direction.NORTH))); h.assertTrue(dit(p, "traversent"), "un gyroscope sur les vis");
        p = plan(64, 0); p.dessin.couvercle = null; p.composants.add(new Plan.Compo("gyro", 20, 20, 20, Rot.de(Direction.NORTH))); h.assertTrue(dit(p, "Sans couvercle") && dit(p, "plafond"), "sans couvercle : " + p.soucis());
        for (int e : new int[]{1, 3}) { p = plan(64, 0); p.dessin.paroi = 0; p.dessin.ajouts.clear(); p.dessin.solides.add(new Croquis.Solide(Volume.BOITE, new int[]{e, 10, 10}, new int[]{54, 64, 54}, 0, 1, 3, true)); h.assertTrue(dit(p, "trop fine") == (e == 1), "cloison de " + e + " mm : " + p.soucis()); }
        p = plan(64, 0); p.dessin.couvercle = null; p.dessin.solides.clear(); p.dessin.solides.add(new Croquis.Solide(Volume.BOITE, new int[]{0, 0, 0}, new int[]{10, 60, 20}, 0, 1, 3, false)); p.dessin.solides.add(new Croquis.Solide(Volume.BOITE, new int[]{0, 50, 0}, new int[]{60, 60, 20}, 0, 1, 3, false)); p.dessin.paroi = 0; p.dessin.ajouts.clear(); h.assertTrue(dit(p, "dans le vide"), "une potence : " + p.soucis()); h.succeed();
    }
    /** La coque sortie de l'imprimante est celle de ce bion-là : mêmes trous, sans ce qui va dedans. */
    @GameTest(template = "vide") public static void la_coque_imprimee_est_la_sienne(GameTestHelper h) {
        Plan p = plan(64, 0, "xiao_s3", "led_rgb"); p.dessin.carte = Croquis.contre(p, new Croquis.Masse(p), carte(), Direction.SOUTH, 32, 40); Plan c = Plan.lire(p.coque(0x46BE78).json()); h.assertTrue(c.composants.isEmpty() && c.dessin.carte == null && c.forme().equals(p.forme()), "une autre forme"); Plan q = p.dans(c); h.assertTrue(q != null && q.couleurs.length == 1 && q.composants.size() == 2 && q.dessin.carte != null, "elle n'y va pas"); Plan autre = plan(64, 0, "xiao_s3"); h.assertTrue(autre.dans(c) == null, "elle va à un autre"); h.assertTrue(java.lang.Math.abs(c.plastique() - p.plastique()) < 2, "poids : " + c.plastique() + " / " + p.plastique());
        JsonObject o = p.piece(); h.assertTrue(o.getAsJsonArray("boites").size() <= Univers.BOITES_MAX && o.getAsJsonArray("connecteurs").size() == 1, "pièce : " + o.getAsJsonArray("boites").size()); JsonObject e = new JsonObject(); e.add("plan", p.json()); if (Plan.refus(p) == null) h.assertTrue(Univers.def("essai:dessin", e).bion().taille().equals(List.of(64, 64, 64)), "taille"); h.succeed();
    }
    /** Un plan d'avant s'ouvre tel quel ; dès qu'on le retouche en 3D il garde sa forme et ses connecteurs, au même endroit. */
    @GameTest(template = "vide") public static void un_ancien_plan_s_ouvre_dans_le_nouvel_etabli(GameTestHelper h) {
        Plan p = Plan.neuf(48); h.assertTrue(p.ajouter("xiao_s3"), "xiao"); String avant = p.empreinteContenu(); Plan q = Plan.deballer(p.emballer()); h.assertTrue(q.dessin == null && q.empreinteContenu().equals(avant) && !p.json().has("dessin"), "changé en l'ouvrant"); var l = p.connecteurs(); double g = p.plastique(); p.enDessin(); h.assertTrue(p.connecteurs().equals(l), "connecteurs : " + l + " → " + p.connecteurs()); h.assertTrue(java.lang.Math.abs(p.plastique() - g) < g * .25, "poids : " + g + " → " + p.plastique());
        p.dessin.solides.add(new Croquis.Solide(Volume.TUBE, new int[]{4, 4, 44}, new int[]{12, 12, 48}, 0, 2, 3, true)); h.assertFalse(plein(p.volume(), 8, 8, 46), "on ne creuse pas l'ancienne forme"); var s = p.volume().peau(2, 120_000); h.assertTrue(s.fermee() && s.n() > 100, "pas fermé"); h.assertTrue(Plan.lire(p.json()).json().equals(p.json()), "relecture"); h.succeed();
    }
    /** Un petit d'un côté, une plaque de l'autre : on se dessine son adaptateur. */
    @GameTest(template = "vide") public static void un_adaptateur_se_dessine(GameTestHelper h) {
        Plan p = plan(32, 0); p.dessin.ajouts.add(new Croquis.Ajout(Croquis.CONNECTEUR, Direction.UP, 16, 16, Connecteur.PETIT)); h.assertTrue(Plan.refus(p) == null, "" + p.soucis()); JsonObject o = new JsonObject(); o.add("plan", p.json()); var l = Univers.def("essai:adaptateur", o).bion().connecteurs(); h.assertTrue(l.size() == 2 && l.stream().filter(Connecteur::plaque).count() == 1, "" + l); h.succeed();
    }
    /** À l'établi : la forme se calcule à côté, puis l'essai apparaît ; le bion fabriqué a la forme dessinée. */
    @GameTest(template = "vide", batch = "croquis", timeoutTicks = 300) public static void on_l_essaie_et_on_le_fabrique(GameTestHelper h) {
        BlockPos b = new BlockPos(2, 1, 2); Pose t = new Pose("essai:etabli", 24, 0, 24, Rot.de(Direction.NORTH)); h.setBlock(b, Registre.CADRE.get()); CadreBE c = h.getBlockEntity(b); h.assertTrue(c.ajouter(t), "l'établi"); var j = h.makeMockServerPlayerInLevel(); j.setGameMode(net.minecraft.world.level.GameType.CREATIVE); var v = h.absoluteVec(net.minecraft.world.phys.Vec3.atBottomCenterOf(b.north())); j.setPos(v.x, v.y, v.z);
        Plan p = plan(48, 3); p.couleurs[2] = (int) (h.getLevel().getGameTime() * 7919 + h.absolutePos(b).asLong() & 0xFFFFFF); p.dessin.solides.add(new Croquis.Solide(Volume.BOITE, new int[]{20, 30 + (int) (h.getLevel().getGameTime() % 5), 0}, new int[]{30, 40, 10}, 0, 1, 3, true)); Posee e = c.trouver(t); String non = Etabli.geste(j, new Reseau.EtabliGeste(h.absolutePos(b), t, 1, 1, p.emballer(), "")); h.assertTrue(non == null, "" + non); boolean[] fait = {false};
        h.succeedWhen(() -> { boolean la = c.poses().stream().anyMatch(x -> Etabli.prototype(x.pose.id())); if (!la) java.util.concurrent.locks.LockSupport.parkNanos(20_000_000);   // les tours filent ici plus vite que l'horloge, le calcul non
            h.assertTrue(la, "pas encore de prototype"); if (!fait[0]) { fait[0] = true; e.note = 0; String n = Etabli.geste(j, new Reseau.EtabliGeste(h.absolutePos(b), t, 4, 1, p.emballer(), "")); h.assertTrue(n == null, "" + n); } var s = j.getInventory().items.stream().filter(x -> x.is(Registre.PIECE.get())).findFirst(); h.assertTrue(s.isPresent(), "pas fabriqué"); var d = Univers.connue(s.get().get(Registre.ID_PIECE.get())); h.assertTrue(d.bion().connecteurs().size() == 1 && d.bion().taille().equals(List.of(48, 48, 48)), "" + d.bion()); j.server.getPlayerList().remove(j); });
    }
    /** La fiche : les vis des connecteurs, et des étapes. */
    @GameTest(template = "vide") public static void la_liste_compte_les_vis(GameTestHelper h) {
        Plan p = plan(64, 0, "xiao_s3"); p.dessin.ajouts.add(new Croquis.Ajout(Croquis.CONNECTEUR, Direction.SOUTH, 32, 32, 28)); var q = Fiche.quincaillerie(p); h.assertTrue(q.get("vis M2 x 6 à tête fraisée, en acier (connecteurs)") == 8 && q.get("aimants Ø 5 x 2") == 8, "" + q); String s = Fiche.texte(p, false); h.assertTrue(s.contains("couvercle.stl") && s.contains("8 x vis M2 x 6") && s.contains("Ferme le couvercle") && s.contains("À L'ESSAI"), s); String k = Kicad.ecrire(Circuit.lire(JsonParser.parseString(PCB).getAsJsonObject()), "x"); h.assertTrue(k.chars().filter(c -> c == '(').count() == k.chars().filter(c -> c == ')').count() && k.contains("Edge.Cuts") && k.contains("gr_circle"), "kicad"); h.succeed();
    }
    /** Cliqué sans viser : jamais sur les vis d'un connecteur ; lâché au bord, il glisse dedans. */
    @GameTest(template = "vide") public static void la_place_trouvee_est_la_bonne(GameTestHelper h) {
        for (int n = 1; n < 6; n++) { Plan p = plan(64, 0); Direction[] f = {Direction.DOWN, Direction.NORTH, Direction.SOUTH, Direction.EAST, Direction.WEST}; p.dessin.ajouts.clear(); for (int i = 0; i < n; i++) p.dessin.ajouts.add(new Croquis.Ajout(Croquis.CONNECTEUR, f[i], 32, 32, Connecteur.PLAT)); h.assertTrue(p.ajouter("gyro"), "de la place avec " + n); h.assertFalse(dit(p, "traverse"), n + " connecteurs : " + p.soucis()); }
        Plan q = plan(64, 0, "xiao_s3"); for (int v = 32; v > 14 && !dit(q, "bouche une ouverture"); v--) { q.dessin.ajouts.clear(); q.dessin.ajouts.add(new Croquis.Ajout(Croquis.CONNECTEUR, Direction.NORTH, 32, v, Connecteur.PLAT)); } h.assertTrue(dit(q, "bouche une ouverture"), "une plaque sur la prise USB");
        Plan p = plan(64, 0); var a = new Croquis.Masse(p).glisser(new Croquis.Ajout(Croquis.CONNECTEUR, Direction.NORTH, 60, 61, Connecteur.PLAT)); h.assertTrue(a.u() < 50 && a.v() < 50 && a.u() > 40, "glissé juste ce qu'il faut : " + a); h.succeed();
    }
}
