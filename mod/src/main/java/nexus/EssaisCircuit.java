package nexus;

import com.google.gson.*;
import java.util.*;
import net.minecraft.core.*;
import net.minecraft.gametest.framework.*;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.*;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.crafting.*;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.*;
import net.neoforged.neoforge.gametest.*;

/** Les vérifications des circuits imprimés : taillés, achetés, brasés des deux côtés, montés, dessoudés. */
@GameTestHolder("nexus")
@PrefixGameTestTemplate(false)
public class EssaisCircuit {
    private static final BlockPos P = new BlockPos(2, 1, 2); private static final int NORD = Rot.de(Direction.NORTH); private static final String FACE = "essai:pcb-face-rgb", CONTACT = "essai:pcb-contact";
    private static ServerPlayer joueur(GameTestHelper h) { ServerPlayer j = h.makeMockServerPlayerInLevel(); j.setGameMode(GameType.SURVIVAL); j.getInventory().clearContent(); Vec3 v = h.absoluteVec(Vec3.atBottomCenterOf(P.north())); j.setPos(v.x, v.y, v.z); return j; }
    private static void partir(ServerPlayer j) { j.server.getPlayerList().remove(j); }
    private static Item c(String id) { return Registre.PIECES.get(id).get(); }
    private static int compte(ServerPlayer j, String id) { return Etabli.compter(j, c(id)); }
    private static int pieces(ServerPlayer j, String id) { int n = 0; for (ItemStack s : j.getInventory().items) if (s.getOrDefault(Registre.ID_PIECE.get(), "").equals(id)) n += s.getCount(); return n; }
    private static int ou(ServerPlayer j, String id) { for (int i = 0; i < j.getInventory().items.size(); i++) if (j.getInventory().items.get(i).getOrDefault(Registre.ID_PIECE.get(), "").equals(id)) return i; return -1; }
    private static Posee trouver(CadreBE c, String id) { for (Posee p : c.poses()) if (p.pose.id().equals(id)) return p; return null; }
    private static Posee monter(GameTestHelper h, CadreBE c, String id) { var b = Catalogue.bion(id); for (var l : Montage.places(c.poses(), b)) { Pose p = Montage.monter(b, l, 0); if (p != null && Montage.libre(c.poses(), p) && c.ajouter(p)) return c.trouver(p); } throw new GameTestAssertException(id + " ne se monte pas"); }
    private record Poste(CadreBE c, Posee fer, Posee tube, Imprimante.Bloc h) {}
    private static Poste poste(GameTestHelper h) {
        h.setBlock(P, Registre.CADRE.get()); CadreBE c = h.getBlockEntity(P); h.assertTrue(c.ajouter(new Pose("essai:tapis", 16, 0, 8, NORD)) && c.ajouter(new Pose("essai:fer", 16, 0, 20, NORD)) && c.ajouter(new Pose("essai:etain", 22, 0, 20, NORD)) && c.ajouter(new Pose("face_batterie", 24, 0, 20, NORD)), "le poste ne se pose pas"); Posee f = trouver(c, "essai:fer"); return new Poste(c, f, trouver(c, "essai:etain"), new Imprimante.Bloc(h.getLevel(), h.absolutePos(P), f.pose));
    }
    /** Tout ce qui reste, dans l'ordre où la carte le permet. Rend le nombre de gestes. */
    private static int tout(ServerPlayer j, Poste p) {
        int g = 0; while (Brasage.ouvrage(p.fer) instanceof CompoundTag b) { b.putLong("t", 0); int n = -1; var x = Brasage.sur(b); boolean dos = Brasage.retournee(b, x); for (int i = 0; i < x.points.size(); i++) if (Brasage.brase(b, i) == b.getBoolean("de") && x.verso(i) == dos) { n = i; break; } String non = n < 0 ? "aucun point à toucher" : Brasage.toucher(j, p.h, n); if (non != null) throw new GameTestAssertException("point " + n + " : « " + non + " »"); g++; } return g;
    }

    @GameTest(template = "vide") public static void un_circuit_vient_de_son_vrai_fichier(GameTestHelper h) {
        Circuit f = Circuit.de(FACE), k = Circuit.de(CONTACT); h.assertTrue(f.mm[0] == 64 && f.pistes.size() == 293 && f.pastilles.size() == 322 && f.composants.size() == 94 && f.composants.stream().filter(x -> x.id().equals("ws2812")).count() == 64, "face RGB"); h.assertTrue(k.mm[0] == 39 && k.composants.size() == 8 && k.montee().mm[0] > 39, "contact : " + Arrays.toString(k.montee().mm));
        for (String id : List.of(FACE, CONTACT)) {
            Circuit c = Circuit.de(id); var nue = Univers.connue(id); var fin = Univers.connue(id + "-brasee"); h.assertTrue(nue != null && fin != null && Catalogue.bion(id + "-brasee") != null && nue.boites().length <= Univers.APPARENCE_MAX, id + " : inconnu"); System.out.println("[nexus] " + id + " : " + nue.boites().length + " octets, " + c.dessin(false, true).size() + " formes, " + Math.round(c.longueur()) + " mm de chemin, " + fin.bion().taille());
            // la fraise passe partout, sans jamais sauter ni sortir
            float s = 0; float[] a = c.ou(0); for (; s < c.longueur(); s += 1) { float[] b = c.ou(s); h.assertTrue(b[0] >= 0 && b[0] <= c.mm[0] && b[1] >= 0 && b[1] <= c.mm[1] && Math.hypot(b[0] - a[0], b[1] - a[1]) < 4.5, id + " : saut à " + s); a = b; } for (var p : c.taille()) h.assertTrue(p.fait() <= c.longueur() && p.fait() >= 0, id + " : une piste jamais taillée");
            for (boolean fine : new boolean[]{true, false}) for (var p : c.dessin(true, fine)) { float[] q = p.c(); float aire = 0; for (int i = 0; i < 4; i++) aire += q[2 * i] * q[(2 * i + 3) % 8] - q[(2 * i + 2) % 8] * q[2 * i + 1]; h.assertTrue(aire < 0 == (p.face() == 0), id + " : un bout de cuivre invisible"); }
            var m = c.montee(); for (float[] b : m.composants) for (int i = 0; i < 3; i++) h.assertTrue(b[i] >= -.01 && b[i + 3] <= m.mm[i] + .01, id + " : un composant dépasse");
            // elle voyage : relue ailleurs, elle est la même
            var o = JsonParser.parseString(fin.brut().toString()).getAsJsonObject(); h.assertTrue(Univers.def("ailleurs:x", o).empreinte().equals(fin.empreinte()), id + " : change en voyage");
        }
        h.succeed();
    }
    @GameTest(template = "vide") public static void un_faux_circuit_est_refuse(GameTestHelper h) {
        JsonObject bon = Circuit.de(CONTACT).json(); for (String faux : List.of("{\"mm\":[9999,5]}", "{\"mm\":[5]}", "{\"pistes\":[[0,0,99,0,1,0]]}", "{\"pistes\":[[0,0,9,0,1,7]]}", "{\"pistes\":[[0,0,9]]}", "{\"composants\":[[\"diamant\",5,5,0,0]]}", "{\"composants\":[[\"coque\",5,5,0,0]]}", "{\"composants\":[[\"condo\",5,5,45,0]]}", "{\"composants\":[]}", "{\"pastilles\":[[5,5,2,2,2,0,0,0]]}", "{\"pastilles\":[[5,5,2,2,2,3,0,0]]}", "{\"vias\":[[5,5,1,2]]}", "{\"vernis\":\"vert\"}", "{\"contour\":[[0,0],[1,1]]}", "{\"pistes\":\"x\"}", "{\"pistes\":[[\"NaN\",0,1,1,1,0]]}")) {
            JsonObject o = bon.deepCopy(); JsonParser.parseString(faux).getAsJsonObject().entrySet().forEach(e -> o.add(e.getKey(), e.getValue())); boolean non = false; try { Circuit.lire(o); } catch (IllegalStateException e) { non = true; } h.assertTrue(non, "accepté : " + faux); } h.succeed();
    }
    @GameTest(template = "vide", batch = "circuit1", timeoutTicks = 300) public static void une_fraise_taille_un_circuit_sous_le_portique(GameTestHelper h) {
        ServerPlayer j = joueur(h); h.setBlock(P, Registre.CADRE.get()); CadreBE c = h.getBlockEntity(P); h.assertTrue(c.ajouter(new Pose("essai:chassis-384", 20, 0, 20, NORD)), "châssis"); Posee plateau = monter(h, c, "essai:plateau-256"), portique = monter(h, c, "essai:portique-352"), t = monter(h, c, "essai:fraise"); var u = new Imprimante.Bloc(h.getLevel(), h.absolutePos(P), t.pose); c.ajouter(new Pose("essai:secteur", 26, 24, 20, NORD));
        BlockPos g = h.absolutePos(new BlockPos(0, 1, 0)); h.setBlock(new BlockPos(0, 1, 0), Registre.ELEC.get(Courant.Genre.GENERATEUR).get()); Courant k = Courant.de(h.getLevel()); k.poser(g, Courant.Genre.GENERATEUR); k.remplir(h.getLevel(), g, 400_000); h.assertTrue(("" + Imprimante.lancer(j, u, FACE, 0)).contains("courant"), "sans courant"); int y = plateau.pose.max(Direction.Axis.Y); Pose q = new Pose("essai:plaque-cuivre", 29, y, 29, NORD);
        h.runAfterDelay(3, () -> k.relier(g, h.absolutePos(P)));
        h.runAfterDelay(6, () -> {
            h.assertTrue(("" + Imprimante.lancer(j, u, FACE, 0)).contains("plaque de cuivre"), "sans plaque"); h.assertTrue(c.ajouter(q), "plaque"); for (String s : List.of("essai:plaque-128", FACE + "-brasee", "rien")) h.assertTrue(("" + Imprimante.lancer(j, u, s, 0)).contains("circuit"), "taille " + s);
            String non = Imprimante.lancer(j, u, FACE, 0); h.assertTrue(non == null, "refus : " + non); h.assertTrue(portique.reglage.getBoolean("bouge") && ("" + Imprimante.lancer(j, u, CONTACT, 0)).contains("déjà"), "deux à la fois"); int d = t.reglage.getCompound("imp").getInt("duree"); h.assertTrue(d > 400 && d < 2400, "durée " + d); });
        h.runAfterDelay(10, () -> { h.assertTrue(k.noeud(g).circuit.demande == 150, "au travail : " + k.noeud(g).circuit.demande + " W"); h.assertFalse(c.retirerSeule(c.trouver(q)).isEmpty(), "plaque reprise"); });
        h.runAfterDelay(35, () -> { h.assertTrue(t.reglage.getCompound("imp").getString("mot").contains("plaque"), "elle taille dans le vide"); h.assertTrue(c.ajouter(q), "plaque remise"); });
        h.runAfterDelay(60, () -> { var i = t.reglage.getCompound("imp"); h.assertTrue(i.getLong("t") >= 0, "elle ne reprend pas"); i.putInt("fait", i.getInt("duree") - 5); });
        h.runAfterDelay(90, () -> {
            Posee s = trouver(c, FACE); h.assertTrue(s != null && c.trouver(q) == null && !t.reglage.contains("imp") && !portique.reglage.contains("bouge"), "pas de circuit : " + t.reglage); h.assertTrue(s.pose.mm(Direction.Axis.Y) == plateau.pose.mmMax(Direction.Axis.Y) && s.pose.mmMax(Direction.Axis.X) - s.pose.mm(Direction.Axis.X) == 64, "posé de travers"); ItemStack o = c.retirer(s); h.assertTrue(o.getOrDefault(Registre.ID_PIECE.get(), "").equals(FACE), "en main");
            // on l'arrête : la plaque reste
            h.assertTrue(c.ajouter(q), "une autre plaque"); String non = Imprimante.lancer(j, u, CONTACT, 0); h.assertTrue(non == null, "le deuxième : " + non); Imprimante.arreter(u); h.assertTrue(c.trouver(q) != null && trouver(c, CONTACT) == null, "la plaque est perdue"); partir(j); h.succeed(); });
    }
    private static ItemStack fabrique(GameTestHelper h, ItemStack... l) { List<ItemStack> o = new ArrayList<>(List.of(l)); while (o.size() < 9) o.add(ItemStack.EMPTY); var g = CraftingInput.of(3, 3, o); return h.getLevel().getRecipeManager().getRecipeFor(RecipeType.CRAFTING, g, h.getLevel()).map(r -> r.value().assemble(g, h.getLevel().registryAccess())).orElse(ItemStack.EMPTY); }
    @GameTest(template = "vide", batch = "circuit2") public static void on_brase_un_vrai_circuit(GameTestHelper h) {
        ServerPlayer j = joueur(h); Poste p = poste(h); j.getInventory().setItem(0, CadreBE.objet(FACE)); h.assertTrue(("" + Brasage.commencer(j, p.h, "carte:0")).contains("composants") && pieces(j, FACE) == 1, "sans composants"); j.getInventory().add(new ItemStack(c("ws2812"), 64)); j.getInventory().add(new ItemStack(c("condo"), 30)); String non = Brasage.commencer(j, p.h, "carte:0"); h.assertTrue(non == null, "" + non); h.assertTrue(pieces(j, FACE) == 0 && compte(j, "ws2812") == 0 && compte(j, "condo") == 0, "rien n'est pris");
        // les pattes d'un petit composant prennent ensemble ; l'ouvrage survit à une sauvegarde
        CompoundTag b = Brasage.ouvrage(p.fer); var x = Brasage.sur(b); h.assertTrue(x.points.size() == 316 && !Brasage.retournee(b, x), "points : " + x.points.size()); h.assertTrue(Brasage.toucher(j, p.h, 0) == null, "premier geste"); int n = 0; for (int i = 0; i < x.points.size(); i++) if (Brasage.brase(b, i)) n++; h.assertTrue(n == x.ensemble(0).length && n >= 2 && p.tube.reglage.getInt("etain") == 149, "d'un geste : " + n); var t = p.c.saveWithoutMetadata(h.getLevel().registryAccess()); CadreBE d = new CadreBE(P, p.c.getBlockState()); d.loadWithComponents(t, h.getLevel().registryAccess()); h.assertTrue(Brasage.sur(Brasage.ouvrage(trouver(d, "essai:fer"))) != null, "oublié");
        int g = tout(j, p); h.assertTrue(g == 93, "gestes : " + g); h.assertTrue(pieces(j, FACE + "-brasee") == 1, "pas de carte"); ItemStack carte = j.getInventory().items.get(ou(j, FACE + "-brasee"));
        h.assertTrue(fabrique(h, carte.copy(), new ItemStack(c("pico")), new ItemStack(c("pogo")), CadreBE.objet("essai:plaque-64")).is(Registre.BIONS.get("face_matrice").get()) && fabrique(h, carte.copy(), new ItemStack(c("pico")), new ItemStack(c("pogo")), new ItemStack(c("coque"))).is(Registre.BIONS.get("face_matrice").get()), "coque + circuit"); h.assertTrue(fabrique(h, CadreBE.objet(FACE), new ItemStack(c("pico")), new ItemStack(c("pogo")), new ItemStack(c("coque"))).isEmpty(), "sans braser");
        // et tout revient quand on dessoude, le circuit aussi
        non = Brasage.commencer(j, p.h, "sac:" + ou(j, FACE + "-brasee")); h.assertTrue(non == null, "" + non); tout(j, p); h.assertTrue(pieces(j, FACE) == 1 && pieces(j, FACE + "-brasee") == 0 && compte(j, "ws2812") == 64 && compte(j, "condo") == 30, "dessoudé"); partir(j); h.succeed();
    }
    @GameTest(template = "vide", batch = "circuit3") public static void la_carte_se_retourne_pour_les_pattes_qui_traversent(GameTestHelper h) {
        ServerPlayer j = joueur(h); Poste p = poste(h); j.getInventory().setItem(0, CadreBE.objet(CONTACT)); j.getInventory().add(new ItemStack(c("barrette_f"), 4)); j.getInventory().add(new ItemStack(c("barrette_m"), 4)); String non = Brasage.commencer(j, p.h, "carte:0"); h.assertTrue(non == null, "" + non); CompoundTag b = Brasage.ouvrage(p.fer); var x = Brasage.sur(b); h.assertTrue(x.points.size() == 24 && Brasage.retournee(b, x), "les barrettes sont dessus, on brase dessous"); Vec3 v = Brasage.point(b, x, 0); double haut = trouver(p.c, "essai:tapis").pose.boite().maxY + h.absolutePos(P).getY(); h.assertTrue(v.y > haut + x.mm[1] / 1024.0 - .003, "le point est contre le tapis"); int g = tout(j, p); h.assertTrue(g == 24 && p.tube.reglage.getInt("etain") == 126, "gestes " + g + ", étain " + p.tube.reglage); int i = ou(j, CONTACT + "-brasee"); h.assertTrue(i >= 0 && fabrique(h, j.getInventory().items.get(i).copy()).is(c("pogo")), "contacts");
        // une copie d'un nom inventé ne rend rien, une carte abandonnée rend tout
        j.getInventory().setItem(9, CadreBE.objet("pirate:pcb-brasee")); h.assertTrue(Brasage.commencer(j, p.h, "sac:9") != null && Brasage.commencer(j, p.h, "carte:9") != null && Brasage.commencer(j, p.h, "carte:" + i) != null, "fausse carte"); j.getInventory().clearContent(); j.getInventory().setItem(0, CadreBE.objet(CONTACT)); j.getInventory().add(new ItemStack(c("barrette_f"), 4)); j.getInventory().add(new ItemStack(c("barrette_m"), 4)); Brasage.commencer(j, p.h, "carte:0"); Brasage.ouvrage(p.fer).putLong("t", 0); Brasage.toucher(j, p.h, 0); Brasage.reprendre(j, p.h); h.assertTrue(pieces(j, CONTACT) == 1 && compte(j, "barrette_f") == 4 && compte(j, "barrette_m") == 4, "abandonnée"); partir(j); h.succeed();
    }
    @GameTest(template = "vide", batch = "circuit4", timeoutTicks = 500, skyAccess = true) public static void le_magasin_vend_les_circuits(GameTestHelper h) {
        ServerPlayer j = joueur(h); Banque q = Banque.de(h.getLevel().getServer()); long avant = q.solde(j.getUUID()); BlockPos ou = h.absolutePos(P); h.assertTrue(Catalogue.articles().containsAll(List.of(FACE, CONTACT, "essai:plaque-cuivre", "ws2812")) && !Catalogue.articles().contains("essai:fer"), "articles"); h.assertTrue(Magasin.commander(j, Map.of(FACE + "-brasee", 1), 0, 0) != null && Magasin.commander(j, Map.of("essai:fer", 1), 0, 0) != null, "pas à vendre");
        h.assertTrue(Magasin.commander(j, Map.of(FACE, 2, CONTACT, 1), ou.getX(), ou.getZ(), 10) == null && q.solde(j.getUUID()) == avant - 88, "prix : " + (avant - q.solde(j.getUUID()))); h.succeedWhen(() -> { BlockPos c = null; for (int y = 0; y < 5; y++) if (h.getBlockState(P.atY(y)).is(Registre.COLIS.get())) c = P.atY(y); h.assertTrue(c != null, "pas de colis"); ColisBE k = h.getBlockEntity(c); h.assertTrue(k.contenu.get(FACE) == 2 && k.contenu.get(CONTACT) == 1, "contenu"); CompoundTag t = k.saveWithoutMetadata(h.getLevel().registryAccess()); ColisBE d = new ColisBE(c, k.getBlockState()); d.loadWithComponents(t, h.getLevel().registryAccess()); h.assertTrue(d.contenu.equals(k.contenu), "perdu à la sauvegarde"); partir(j); });
    }
}
