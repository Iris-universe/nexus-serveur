package nexus;

import com.google.gson.*;
import java.util.*;
import net.minecraft.core.*;
import net.minecraft.gametest.framework.*;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.*;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.*;
import net.neoforged.neoforge.gametest.*;

/** Les vérifications du circuit libre : on pose, on relie, on soude ce qu'on veut ; il fait ce que dit son cuivre ; le sac ne perd ni ne gagne rien. */
@GameTestHolder("nexus")
@PrefixGameTestTemplate(false)
public class EssaisLibre {
    private static final BlockPos P = new BlockPos(2, 1, 2); private static final int NORD = Rot.de(Direction.NORTH);
    private static ServerPlayer joueur(GameTestHelper h) { ServerPlayer j = h.makeMockServerPlayerInLevel(); j.setGameMode(GameType.SURVIVAL); j.getInventory().clearContent(); Vec3 v = h.absoluteVec(Vec3.atBottomCenterOf(P.north())); j.setPos(v.x, v.y, v.z); return j; }
    private static void partir(ServerPlayer j) { j.server.getPlayerList().remove(j); }
    private static Item c(String id) { return Registre.PIECES.get(id).get(); }
    private static void donner(ServerPlayer j, String... l) { for (String s : l) { int k = s.indexOf('*'); j.getInventory().add(new ItemStack(c(k < 0 ? s : s.substring(0, k)), k < 0 ? 1 : Integer.parseInt(s.substring(k + 1)))); } }
    /** Tout ce qu'il a, en clair : pour comparer avant et après. */
    private static Map<String, Integer> sac(ServerPlayer j) { Map<String, Integer> m = new TreeMap<>(); for (ItemStack s : j.getInventory().items) if (!s.isEmpty()) m.merge(s.getHoverName().getString(), s.getCount(), Integer::sum); return m; }
    private static int ou(ServerPlayer j, java.util.function.Predicate<ItemStack> q) { for (int i = 0; i < 36; i++) if (!j.getInventory().items.get(i).isEmpty() && q.test(j.getInventory().items.get(i))) return i; throw new GameTestAssertException("pas dans le sac"); }
    /** Un poste, et les gestes d'un joueur dessus. */
    private record Poste(GameTestHelper t, ServerPlayer j, CadreBE c, Imprimante.Bloc h) {
        Posee fer() { return h.posee(); } CompoundTag bra() { return Brasage.ouvrage(fer()); } Ouvrage w() { return Paillasse.lire(bra()); }
        String geste(String op) { if (bra() != null) bra().putLong("t", 0); return Paillasse.geste(j, h, op, Paillasse.serie(bra())); }
        void va(String op) { String non = geste(op); if (non != null) throw new GameTestAssertException(op + " : " + non); }
        void refuse(String op, String mot) { String avant = bra() == null ? "" : bra().getString("l"); var s = sac(j); String non = geste(op); t.assertTrue(non != null && non.contains(mot), op + " devait dire « " + mot + " » : " + non); t.assertTrue(avant.equals(bra() == null ? "" : bra().getString("l")) && s.equals(sac(j)), op + " a changé quelque chose"); }
        int pose(String id, float x, float z, int angle, int v) { va("pose " + id + " " + x + " " + z + " " + angle + " 0 " + v); return w().composants.size() - 1; }
        int lieu(int compo, String nom) { var l = Trace.EMPREINTES.get(w().composants.get(compo).id()); for (int k = 0; k < l.size(); k++) if (l.get(k).nom().equals(nom)) return w().lieu(compo, k); throw new GameTestAssertException(nom); }
        void soude(int l) { if (!w().soudes.contains(l)) { if (!w().atteint(l)) va("retourne"); va("soude " + l); } }
        void fil(int a, String x, int b, String y) { int p = lieu(a, x), q = lieu(b, y); va("fil " + p + " " + q + " " + Ouvrage.FILS[w().fils.size() % 8]); soude(p); soude(q); }
        Mesure m() { return new Mesure(w(), Set.of()); } Mesure.Etat etat(int i) { return m().etats.get(i); }
    }
    private static Poste poste(GameTestHelper h, String... sac) {
        ServerPlayer j = joueur(h); h.setBlock(P, Registre.CADRE.get()); CadreBE c = h.getBlockEntity(P); h.assertTrue(c.ajouter(new Pose("essai:tapis", 16, 0, 8, NORD)) && c.ajouter(new Pose("essai:fer", 16, 0, 20, NORD)) && c.ajouter(new Pose("essai:etain", 22, 0, 20, NORD)) && c.ajouter(new Pose("face_batterie", 24, 0, 20, NORD)), "le poste ne se pose pas");
        Posee f = c.poses().stream().filter(p -> p.pose.id().equals("essai:fer")).findFirst().orElseThrow(); donner(j, sac); return new Poste(h, j, c, new Imprimante.Bloc(h.getLevel(), h.absolutePos(P), f.pose));
    }

    /** Sans carte ni puce : une batterie, une résistance, une LED, un bouton, quatre fils. */
    @GameTest(template = "vide", batch = "libre1", timeoutTicks = 200) public static void led_bouton_pile_en_l_air(GameTestHelper h) {
        Poste p = poste(h, "batterie", "resistance", "led_5", "bouton", "fil*8"); var avant = sac(p.j); int b = p.pose("batterie", 40, 90, 0, 0), r = p.pose("resistance", 90, 60, 0, 220), l = p.pose("led_5", 90, 90, 0, 0), k = p.pose("bouton", 120, 90, 0, 0); h.assertTrue(Etabli.compter(p.j, c("batterie")) == 0, "composants gratuits"); p.refuse("pose led_5 160 100 0 0 0", "manque"); p.refuse("bouge 0 5 5 0 0", "trous"); p.refuse("bouge 0 90 62 0 0", "trous");
        p.fil(b, "5V", r, "1"); p.fil(r, "2", l, "+"); p.fil(l, "-", k, "IN"); p.fil(k, "GND", b, "GND"); var m = p.m(); h.assertTrue(m.tout() && m.direct.equals("bouton") && !m.puce, m.resume() + m.etats); h.assertTrue(new Mesure(p.w(), Set.of(k)).mA() >= 7, "appuyé : " + new Mesure(p.w(), Set.of(k)).mA() + " mA");
        // une seule patte dessoudée, et plus rien ; le multimètre le dit
        int f = p.lieu(l, "+"); p.va("dessoude " + f); h.assertFalse(p.m().tout(), "une patte en l'air marche"); h.assertTrue(p.etat(l).mot().contains("Pas soudée") && p.m().passe(f, p.lieu(r, "2")).equals("Ne passe pas"), p.etat(l).mot()); p.soude(f); h.assertTrue(p.m().passe(f, p.lieu(r, "2")).equals("Passe") && p.m().passe(p.lieu(r, "1"), p.lieu(r, "2")).equals("220 Ω"), "multimètre : " + p.m().passe(p.lieu(r, "1"), p.lieu(r, "2")));
        // soudé : on ne l'enlève pas ; repris en entier : tout revient
        p.refuse("ote " + l, "soudé"); p.refuse("defil 0", "soudé"); p.va("tout"); h.assertTrue(sac(p.j).equals(avant) && p.bra() == null, avant + " → " + sac(p.j)); partir(p.j); h.succeed();
    }
    /** Le court-circuit : ça se dit, ça se coupe, rien n'est perdu, et on répare. */
    @GameTest(template = "vide", batch = "libre2", timeoutTicks = 200) public static void un_court_circuit_coupe_et_se_repare(GameTestHelper h) {
        Poste p = poste(h, "batterie", "resistance", "led_5", "fil*8"); int b = p.pose("batterie", 40, 90, 0, 0), r = p.pose("resistance", 90, 60, 0, 330), l = p.pose("led_5", 90, 90, 0, 0); p.fil(b, "5V", r, "1"); p.fil(r, "2", l, "+"); p.fil(l, "-", b, "GND"); h.assertTrue(p.m().direct.equals("toujours"), p.m().resume()); p.va("alim 1"); h.assertTrue(Paillasse.alimente(p.bra()), "alimenté"); p.refuse("soude " + p.lieu(b, "5V"), "alimentation"); p.va("alim 0");
        p.fil(b, "5V", b, "GND"); var s = sac(p.j); String non = p.geste("alim 1"); h.assertTrue(("" + non).contains("Court-circuit") && !Paillasse.alimente(p.bra()) && p.w().composants.size() == 3 && s.equals(sac(p.j)), "" + non); int n = p.w().fils.size() - 1; p.va("dessoude " + p.lieu(b, "GND")); p.va("dessoude " + p.lieu(b, "5V")); p.va("defil " + n); p.soude(p.lieu(b, "GND")); p.soude(p.lieu(b, "5V")); p.va("alim 1"); h.assertTrue(p.m().court == null && p.m().tout(), p.m().resume());
        // la LED à l'envers ne s'allume pas, et le dit
        p.va("alim 0"); p.va("tout"); b = p.pose("batterie", 40, 90, 0, 0); r = p.pose("resistance", 90, 60, 0, 330); l = p.pose("led_5", 90, 90, 0, 0); p.fil(b, "5V", r, "1"); p.fil(r, "2", l, "-"); p.fil(l, "+", b, "GND"); h.assertTrue(p.etat(l).mot().contains("envers"), p.etat(l).mot()); partir(p.j); h.succeed();
    }
    /** La plaque à trous : aimantée, soudée par dessous, tournée, retournée, coupée. */
    @GameTest(template = "vide", batch = "libre3", timeoutTicks = 200) public static void la_plaque_a_trous(GameTestHelper h) {
        Poste p = poste(h, "plaque_50x70", "xiao_s3", "bouton", "led_5", "resistance", "fil*8"); var avant = sac(p.j); p.va("carte " + ou(p.j, s -> Paillasse.trous(s) != null)); h.assertTrue(p.w().pastilles() == 18 * 24 && p.w().socle().mm[0] == 50 && p.w().socle().mm[1] == 70, "plaque : " + p.w().pastilles()); p.refuse("carte 0", "déjà");
        int x = p.pose("xiao_s3", 128.7f, 78.3f, 0, 0), k = p.pose("bouton", 118, 105, 0, 0); for (int n : p.w().places()[x]) h.assertTrue(n >= 0, "une patte sans trou"); p.refuse("pose led_5 128 78 0 0 0", "trous"); h.assertTrue(p.w().socle().pastilles.get(p.w().places()[x][0]).trou() > 0, "trou");
        // d'un composant à l'autre, tout suit la carte
        float[] a = p.w().point(p.lieu(x, "D0")); p.va("tourne"); float[] c = p.w().point(p.lieu(x, "D0")); h.assertTrue(Math.abs(Math.hypot(a[0] - 128, a[2] - 96) - Math.hypot(c[0] - 128, c[2] - 96)) < .1 && Math.hypot(a[0] - c[0], a[2] - c[2]) > 5, "tourner"); for (int i = 0; i < 3; i++) p.va("tourne"); float[] d = p.w().point(p.lieu(x, "D0")); h.assertTrue(Math.hypot(a[0] - d[0], a[2] - d[2]) < .05, "un tour entier");
        h.assertFalse(p.w().atteint(p.lieu(x, "D0")), "ça se soude par dessous"); p.refuse("soude " + p.lieu(x, "D0"), "Retourne"); p.va("retourne"); float[] e = p.w().point(p.lieu(x, "D0")); h.assertTrue(Math.abs(e[2] - (192 - a[2])) < .1 && Math.abs(e[0] - a[0]) < .1, "retourner : " + a[2] + " " + e[2]);
        p.fil(x, "D0", k, "IN"); p.fil(x, "GND", k, "GND"); h.assertTrue(p.etat(k).ok() && p.etat(k).mot().contains("D0") && p.m().brochage().stream().anyMatch(s -> s.contains("D0 : Bouton")), p.m().resume() + p.m().brochage());
        // de l'autre côté de la plaque, une LED ; un pont d'étain relie deux pastilles voisines
        int r = p.pose("resistance", 128, 118, 0, 220); h.assertTrue(p.w().composants.get(r).dos(), "posée sur le dos"); int l = p.pose("led_5", 122, 124, 0, 0); p.va("retourne"); p.fil(x, "D1", r, "1"); p.fil(r, "2", l, "+"); p.fil(l, "-", x, "GND"); h.assertTrue(p.etat(l).pilote(), p.m().resume()); int q = p.lieu(l, "+"), v = p.lieu(l, "-"); h.assertTrue(p.w().voisins(q, v), "voisines"); h.assertFalse(p.w().voisins(q, q + 40), "loin"); p.va("pont " + q + " " + v); h.assertFalse(p.etat(l).ok(), "une LED pontée s'allume"); p.va("dessoude " + q); p.soude(q); h.assertTrue(p.etat(l).ok() && p.w().ponts.isEmpty(), "pont enlevé");
        // couper : jamais à travers un composant ; la chute revient, et la plaque coupée aussi
        p.refuse("coupe 0 5", "chute"); p.va("coupe 1 23"); h.assertTrue(p.w().carte.p() == 23 && p.etat(l).ok() && p.etat(k).ok(), "après la coupe : " + p.m().resume()); p.va("tout"); var apres = sac(p.j); h.assertTrue(p.j.getInventory().items.stream().anyMatch(s -> Arrays.equals(Paillasse.trous(s), new int[]{18, 23})), "" + apres); avant.keySet().removeIf(s -> s.startsWith("Plaque")); apres.keySet().removeIf(s -> s.startsWith("Plaque")); h.assertTrue(avant.equals(apres), avant + " → " + apres); partir(p.j); h.succeed();
    }
    /** XIAO et gyroscope à la main ; SDA et SCL croisés, puis l'alimentation à l'envers. */
    @GameTest(template = "vide", batch = "libre4", timeoutTicks = 200) public static void gyro_a_la_main(GameTestHelper h) {
        Poste p = poste(h, "xiao_s3", "gyro", "fil*12"); int x = p.pose("xiao_s3", 60, 90, 0, 0), g = p.pose("gyro", 120, 90, 90, 0); p.fil(x, "3V3", g, "3V3"); p.fil(x, "GND", g, "GND"); p.fil(x, "SDA", g, "SCL"); p.fil(x, "SCL", g, "SDA"); h.assertTrue(p.etat(g).mot().contains("inversés") && p.etat(x).ok(), p.etat(g).mot());
        for (String s : List.of("SDA", "SCL")) { p.va("dessoude " + p.lieu(x, s)); p.va("dessoude " + p.lieu(g, s)); } p.va("defil 3"); p.va("defil 2"); p.fil(x, "SDA", g, "SDA"); p.fil(x, "SCL", g, "SCL"); h.assertTrue(p.m().tout() && p.m().marche().equals(List.of("xiao_s3", "gyro")), p.m().resume());
        // il devient un circuit à son nom ; son contenu fait son nom
        p.va("finir Mon gyro à moi"); ItemStack s = p.j.getInventory().items.get(ou(p.j, q -> Paillasse.dans(q) != null)); String k = s.get(Registre.ID_PIECE.get()); h.assertTrue(s.getHoverName().getString().equals("Mon gyro à moi") && k.contains(Ouvrage.LIBRE) && Electronique.dans(s).equals(List.of("gyro", "xiao_s3")) && p.bra() == null, k + Electronique.dans(s));
        var d = Univers.connue(k); h.assertTrue(java.nio.file.Files.exists(Plans.fichier(k)) && Ouvrage.id(Ouvrage.lire(d.brut().getAsJsonObject("libre"))).equals(k), "pas retenu"); JsonObject o = new JsonObject(); o.add("libre", d.brut().get("libre")); h.assertTrue(Univers.adopter("ailleurs:libre-0123456789abcdef", o).equals("ailleurs:libre-0123456789abcdef"), "adopté");
        // le même, refait : il faut de quoi ; rouvert : le même circuit
        var nu = Ouvrage.de(k); h.assertTrue(("" + Paillasse.refaire(p.j, p.h, nu)).contains("manque"), "refait sans rien"); donner(p.j, "xiao_s3", "gyro"); String non = Paillasse.refaire(p.j, p.h, nu); h.assertTrue(non == null && p.w().soudes.isEmpty() && p.w().composants.size() == 2 && Etabli.compter(p.j, c("gyro")) == 0, "refaire : " + non); p.va("tout"); p.va("ouvrir " + ou(p.j, q -> Paillasse.dans(q) != null)); h.assertTrue(p.m().tout() && p.j.getInventory().items.stream().noneMatch(q -> Paillasse.dans(q) != null), "rouvert"); p.va("finir Mon gyro à moi"); h.assertTrue(p.j.getInventory().items.get(ou(p.j, q -> Paillasse.dans(q) != null)).get(Registre.ID_PIECE.get()).equals(k), "le même circuit a changé de nom");
        // avec sa coque, le bion du catalogue
        donner(p.j, "coque", "aimant*4"); CompoundTag b = new CompoundTag(); ItemStack bion = CadreBE.objet("bion_gyro"); CarteRecette.noter(bion, k); p.j.getInventory().clearContent(); p.j.getInventory().add(bion); non = Brasage.commencer(p.j, p.h, "sac:0"); h.assertTrue(non == null && p.w() != null && p.m().tout() && Etabli.compter(p.j, c("coque")) == 1 && Etabli.compter(p.j, c("gyro")) == 0, "dessouder un bion : " + non + sac(p.j)); partir(p.j); h.succeed();
    }
    /** Une plaque de cuivre est un seul fil ; un PCB gravé garde ses pistes, et prend un composant qui n'était pas prévu. */
    @GameTest(template = "vide", batch = "libre5", timeoutTicks = 200) public static void cuivre_et_pcb(GameTestHelper h) {
        Poste p = poste(h, "batterie", "resistance", "led_5", "fil*8"); p.j.getInventory().add(CadreBE.objet("essai:plaque-cuivre")); var avant = sac(p.j); p.va("carte " + ou(p.j, s -> s.is(Registre.PIECE.get()))); h.assertTrue(p.w().carte.genre() == Ouvrage.CUIVRE, "cuivre"); int b = p.pose("batterie", 100, 90, 0, 0), r = p.pose("resistance", 140, 70, 0, 220), l = p.pose("led_5", 140, 90, 0, 0);
        // seul le GND de la batterie et le - de la LED touchent la plaque ; soudés, ils sont ensemble
        p.soude(p.lieu(b, "GND")); p.soude(p.lieu(l, "-")); h.assertTrue(p.m().passe(p.lieu(b, "GND"), p.lieu(l, "-")).equals("Passe"), "le cuivre relie"); p.va("tout"); h.assertTrue(sac(p.j).equals(avant), "" + sac(p.j)); p.j.getInventory().clearContent();
        donner(p.j, "xiao_s3", "led_5", "fil*4"); p.j.getInventory().add(CadreBE.objet("essai:pcb-contact")); p.va("carte " + ou(p.j, s -> s.is(Registre.PIECE.get()))); Circuit c = Circuit.de("essai:pcb-contact"); h.assertTrue(p.w().pastilles() == c.pastilles.size(), "pastilles"); Set<Integer> f = new HashSet<>(); for (int i : p.w().socle().reseaux()) f.add(i); System.out.println("[nexus] pcb-contact : " + c.pastilles.size() + " pastilles, " + f.size() + " réseaux"); h.assertTrue(f.size() < c.pastilles.size(), "ses pistes ne relient rien"); p.va("retourne"); p.va("tourne"); p.va("tout"); h.assertTrue(p.j.getInventory().items.stream().anyMatch(s -> "essai:pcb-contact".equals(s.get(Registre.ID_PIECE.get()))), "le PCB est perdu"); partir(p.j); h.succeed();
    }
    /** Dans une coque : il faut ce circuit-là ; le programme ne voit que ce qui marche. Sans puce, son bouton commande sa lumière. */
    @GameTest(template = "vide", batch = "libre6", timeoutTicks = 200) public static void un_bion_avec_son_circuit(GameTestHelper h) {
        Poste p = poste(h, "batterie", "resistance", "led_5", "bouton", "fil*8"); int b = p.pose("batterie", 90, 90, 0, 0), r = p.pose("resistance", 120, 80, 0, 220), l = p.pose("led_5", 118, 90, 0, 0), k = p.pose("bouton", 118, 104, 0, 0); p.fil(b, "5V", r, "1"); p.fil(r, "2", l, "+"); p.fil(l, "-", k, "IN"); p.fil(k, "GND", b, "GND"); p.va("finir Lampe"); ItemStack s = p.j.getInventory().items.get(ou(p.j, q -> Paillasse.dans(q) != null)); String cle = s.get(Registre.ID_PIECE.get());
        Plan q = Plan.neuf(96); q.nom = "Lampe à moi"; q.partir(0, 3); q.dessin.carte = Croquis.contre(q, new Croquis.Masse(q), Croquis.Carte.de("Lampe", cle, Circuit.de(cle)), Direction.DOWN, 48, 48); h.assertTrue(q.dessin.carte != null && q.libre() && q.direct().equals("bouton") && !q.puce(), "carte"); q.calculer(); String non = Plan.refus(q); h.assertTrue(non == null, "refusé : " + non);
        donner(p.j, "coque*8"); p.j.getInventory().items.set(ou(p.j, z -> Paillasse.dans(z) != null), ItemStack.EMPTY); non = Etabli.fabriquer(p.j, q, 1); h.assertTrue(("" + non).contains("circuit"), "sans le circuit : " + non); p.j.getInventory().add(CadreBE.objet(cle)); non = Etabli.fabriquer(p.j, q, 1); h.assertTrue(non == null && p.j.getInventory().items.stream().noneMatch(z -> Paillasse.dans(z) != null), "fabriquer : " + non); String nom = Plans.nom(q); h.assertTrue(Programme.cliquable(nom) && q.resume().contains("lumière"), "le bouton ne fait rien : " + q.resume());
        // un jeu qui ment sur ce que porte le circuit
        Plan faux = q.copie(); var a = faux.dessin.carte; faux.dessin.carte = new Croquis.Carte(a.nom(), a.cle(), a.mm(), a.y(), a.trous(), a.boites(), List.of("xiao_s3", "gyro"), "", a.ou(), a.rot()); h.assertTrue(faux.relire() == null && !faux.puce() && faux.libre(), "une puce inventée");
        // et à la chaîne : le même circuit, avec ses vrais composants
        Object m = Fabrication.modele(CadreBE.objet(cle)); h.assertTrue(m instanceof CompoundTag, "la ligne n'en veut pas : " + m); var f = new Fabrication((CompoundTag) m, Map.of()); h.assertTrue(f.besoin(true, true, true).get("led_5") == 1 && f.besoin(true, true, true).get("fil") == 4 && f.besoin(true, true, true).get(Fabrication.ETAIN) == 8 && !f.besoin(true, true, true).containsKey(cle), "" + f.besoin(true, true, true)); partir(p.j); h.succeed();
    }
    /** Ce qu'un jeu modifié pourrait envoyer. */
    @GameTest(template = "vide", batch = "libre7", timeoutTicks = 200) public static void rien_n_est_cru(GameTestHelper h) {
        Poste p = poste(h, "resistance*3", "fil*2"); p.pose("resistance", 60, 60, 0, 220); for (String op : List.of("", "pose", "pose diamant 1 1 0 0 0", "pose resistance NaN 1 0 0 0", "pose resistance 1e30 0 0 0 0", "bouge 99 1 1 0 0", "ote -1", "ote 9", "fil 0 1 2", "fil 10000 10000 2", "fil 10000 99999999 0", "soude -5", "soude 123456", "pont 0 1", "carte 99", "carte -1", "valeur 7 7", "coupe 0 2", "defil 3", "va 1 1", "retourne", "ouvrir 0")) { var s = sac(p.j); String l = p.bra().getString("l"); String non = p.geste(op); h.assertTrue(non != null && s.equals(sac(p.j)) && l.equals(p.bra().getString("l")), "accepté : " + op + " " + non); }
        // un geste d'avant, dont les numéros ne veulent plus rien dire
        int serie = Paillasse.serie(p.bra()); p.pose("resistance", 60, 80, 0, 220); p.va("ote 0"); h.assertTrue("".equals(Paillasse.geste(p.j, p.h, "ote 0", serie)) && p.w().composants.size() == 1, "un vieux numéro"); for (String faux : List.of("{}", "{\"ouvrage\":2}", "{\"ouvrage\":1,\"composants\":[[\"xiao_s3\",50,50,0,0,0,0],[\"gyro\",50,50,0,0,0,0]]}", "{\"ouvrage\":1,\"fils\":[[0,1,2,0]]}", "{\"ouvrage\":1,\"composants\":[[\"coque\",50,50,0,0,0,0]]}", "{\"ouvrage\":1,\"soudes\":[3]}", "{\"ouvrage\":1,\"carte\":{\"genre\":0,\"objet\":\"plaque_30x70\",\"taille\":[99,99],\"ou\":[50,50,0,0]}}")) { boolean non = false; try { Ouvrage.lire(JsonParser.parseString(faux).getAsJsonObject()); } catch (IllegalStateException e) { non = true; } h.assertTrue(non, "lu : " + faux); }
        // le fer repris en main garde l'ouvrage, et le reste d'un modèle ne se mélange pas
        ItemStack s = p.c.retirerSeule(p.fer()); h.assertTrue(Paquet.de(s).copyTag().getCompound("r").getCompound("bra").contains("l") && p.c.ajouter(new Pose("essai:fer", 16, 0, 20, NORD), Paquet.de(s)) && p.w().composants.size() == 1, "perdu avec le fer"); Brasage.reprendre(p.j, p.h); h.assertTrue(p.bra() == null && Etabli.compter(p.j, c("resistance")) == 3, "reprendre"); partir(p.j); h.succeed();
    }
}
