package nexus;

import com.google.gson.*;
import java.util.*;
import net.minecraft.core.*;
import net.minecraft.gametest.framework.*;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.*;
import net.minecraft.world.item.crafting.*;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.*;
import net.neoforged.neoforge.gametest.*;

/** Les vérifications du poste à braser : point par point, l'étain et le courant comptent, rien ne se perd, et l'électronique devient un bion. */
@GameTestHolder("nexus")
@PrefixGameTestTemplate(false)
public class EssaisBrasage {
    private static final BlockPos P = new BlockPos(2, 1, 2); private static final int NORD = Rot.de(Direction.NORTH);
    private static ServerPlayer joueur(GameTestHelper h) { ServerPlayer j = h.makeMockServerPlayerInLevel(); j.setGameMode(GameType.SURVIVAL); j.getInventory().clearContent(); Vec3 v = h.absoluteVec(Vec3.atBottomCenterOf(P.north())); j.setPos(v.x, v.y, v.z); return j; }
    private static void partir(ServerPlayer j) { j.server.getPlayerList().remove(j); }
    private static Item c(String id) { return Registre.PIECES.get(id).get(); }
    private static void donner(ServerPlayer j, String... l) { for (String s : l) j.getInventory().add(new ItemStack(c(s))); }
    private static int compte(ServerPlayer j, String id) { return Etabli.compter(j, c(id)); }
    private static ItemStack elec(ServerPlayer j) { for (ItemStack s : j.getInventory().items) if (!Electronique.dans(s).isEmpty()) return s; return ItemStack.EMPTY; }
    private static Brasage.Fer regle() { return Univers.role("essai:fer").fer(); }
    /** Un fer, un tapis, de l'étain, une batterie, côte à côte. */
    private record Poste(CadreBE c, Posee fer, Posee tube, Imprimante.Bloc h) {}
    private static Poste poste(GameTestHelper h, boolean pile) {
        h.setBlock(P, Registre.CADRE.get()); CadreBE c = h.getBlockEntity(P); h.assertTrue(c.ajouter(new Pose("essai:tapis", 16, 0, 8, NORD)) && c.ajouter(new Pose("essai:fer", 16, 0, 20, NORD)) && c.ajouter(new Pose("essai:etain", 22, 0, 20, NORD)), "le poste ne se pose pas"); if (pile) h.assertTrue(c.ajouter(new Pose("face_batterie", 24, 0, 20, NORD)), "batterie");
        Posee f = trouver(c, "essai:fer"); return new Poste(c, f, trouver(c, "essai:etain"), new Imprimante.Bloc(h.getLevel(), h.absolutePos(P), f.pose));
    }
    private static Posee trouver(CadreBE c, String id) { for (Posee p : c.poses()) if (p.pose.id().equals(id)) return p; return null; }
    /** Tous les points qui restent, sans attendre le rythme du geste. */
    private static void tout(GameTestHelper h, ServerPlayer j, Poste p) { while (Brasage.ouvrage(p.fer) instanceof CompoundTag b) { b.putLong("t", 0); int n = -1; var x = Brasage.sur(b); for (int i = 0; i < x.points.size(); i++) if (Brasage.brase(b, i) == b.getBoolean("de")) { n = i; break; } String non = n < 0 ? "aucun point à toucher" : Brasage.toucher(j, p.h, n); if (non != null) throw new GameTestAssertException("point " + n + " : " + non); } }

    @GameTest(template = "vide") public static void chaque_recette_a_ses_points(GameTestHelper h) {
        var r = regle(); h.assertTrue(r.recettes().size() == 13, "recettes : " + r.recettes().keySet());
        r.recettes().forEach((k, l) -> {
            var x = Electronique.de(l, r.broches()); h.assertTrue(x.points.size() >= 4 && x.points.size() <= 32, k + " : " + x.points.size() + " points"); for (int a = 0; a < x.composants.size(); a++) for (int b = 0; b < a; b++) h.assertFalse(x.composants.get(a).croise(x.composants.get(b)), k + " : deux composants au même endroit"); Set<String> vus = new HashSet<>(); for (var p : x.points) h.assertTrue(vus.add(p.x() + " " + p.z()), k + " : deux points l'un sur l'autre " + p);
            var d = Univers.connue(x.id()); h.assertTrue(d != null && Catalogue.bion(x.id()) != null && Electronique.est(d), k + " : inconnue au départ"); var a = JsonParser.parseString(new String(d.boites(), java.nio.charset.StandardCharsets.UTF_8)).getAsJsonArray(); h.assertTrue(a.size() <= 256, k + " : " + a.size() + " boîtes"); var y = Electronique.lire(JsonParser.parseString(x.json().toString()).getAsJsonObject()); h.assertTrue(y.json().equals(x.json()) && Electronique.dans(x.objet()).equals(x.ids), k + " : ne se relit pas pareil");
            System.out.println("[nexus] " + k + " : " + x.points.size() + " points, " + x.mm[0] + " × " + x.mm[2] + " mm, " + a.size() + " boîtes"); });
        // le gyroscope : le bus sur SDA et SCL, comme en vrai ; deux radios partagent l'alimentation
        h.assertTrue(Electronique.de(r.recettes().get("bion_gyro"), r.broches()).points.size() == 8 && Electronique.de(r.recettes().get("bion_radio"), r.broches()).points.size() == 10, "fils partagés"); h.succeed();
    }
    @GameTest(template = "vide") public static void une_fausse_electronique_est_refusee(GameTestHelper h) {
        var x = Electronique.de(List.of("xiao_s3", "micro"), regle().broches()); for (String faux : List.of("{\"composants\":[\"xiao_s3\"]}", "{\"composants\":[\"coque\",\"micro\"]}", "{\"composants\":[\"diamant\",\"micro\"]}", "{\"points\":[]}", "{\"points\":[[9999,0,0,1,-1]]}", "{\"points\":[[1,1,1,1,55]]}", "{\"electronique\":2}", "{\"points\":\"x\"}")) { JsonObject o = x.json(); JsonParser.parseString(faux).getAsJsonObject().entrySet().forEach(e -> o.add(e.getKey(), e.getValue())); boolean non = false; try { Electronique.lire(o); } catch (IllegalStateException e) { non = true; } h.assertTrue(non, "accepté : " + faux); }
        // un nom qui ne va pas avec son contenu : l'objet ne vaut rien, et la pièce ne prend pas la place de la vraie
        ItemStack s = x.objet(); var t = Paquet.de(s).copyTag(); t.getCompound("r").putString("elec", "nema17,xiao_s3"); s.set(Registre.DONNEES.get(), net.minecraft.world.item.component.CustomData.of(t)); h.assertTrue(Electronique.dans(s).isEmpty(), "un moteur gratuit");
        JsonObject o = new JsonObject(); o.add("electronique", Electronique.de(List.of("xiao_c3", "buzzer"), regle().broches()).json()); String k = Univers.adopter("nexus:elec-0123456789abcdef", o); h.assertTrue(k.contains("--"), "adoptée sous un faux nom : " + k); h.succeed();
    }
    @GameTest(template = "vide", batch = "brase1", timeoutTicks = 200) public static void on_brase_point_par_point(GameTestHelper h) {
        ServerPlayer j = joueur(h); Poste p = poste(h, false); String cle = "pour:bion_micro"; h.assertTrue(("" + Brasage.commencer(j, p.h, cle)).contains("composants"), "sans composants"); donner(j, "xiao_s3", "micro"); String non = Brasage.commencer(j, p.h, cle); h.assertTrue(non == null, "poser : " + non); h.assertTrue(compte(j, "xiao_s3") == 0 && compte(j, "micro") == 0, "composants gratuits"); h.assertTrue(("" + Brasage.commencer(j, p.h, cle)).contains("déjà"), "deux ouvrages");
        h.assertTrue(("" + Brasage.toucher(j, p.h, 0)).contains("courant"), "sans courant"); h.assertTrue(p.c.ajouter(new Pose("face_batterie", 24, 0, 20, NORD)), "batterie");
        // rien ne dépasse, rien ne se refait, et pas plus vite que la main
        CompoundTag b = Brasage.ouvrage(p.fer); b.putLong("t", 0); h.assertTrue(Brasage.toucher(j, p.h, 0) == null && Brasage.brase(b, 0) && p.tube.reglage.getInt("etain") == 149, "premier point : " + p.tube.reglage); h.assertTrue("".equals(Brasage.toucher(j, p.h, 0)) && "".equals(Brasage.toucher(j, p.h, 1)) && !Brasage.brase(b, 1) && p.tube.reglage.getInt("etain") == 149, "trop vite"); h.assertTrue(Brasage.toucher(j, p.h, 99) != null && Brasage.toucher(j, p.h, -1) != null, "un point inventé");
        p.tube.reglage.putInt("etain", 0); b.putLong("t", 0); h.assertTrue(("" + Brasage.toucher(j, p.h, 1)).contains("étain"), "sans étain"); p.tube.reglage.putInt("etain", 20);
        // le fer repris en main garde l'ouvrage ; reposé, on continue
        CompoundTag n = p.c.saveWithoutMetadata(h.getLevel().registryAccess()); CadreBE d = new CadreBE(P, p.c.getBlockState()); d.loadWithComponents(n, h.getLevel().registryAccess()); h.assertTrue(Brasage.occupe(d.poses()), "oublié à la sauvegarde"); ItemStack s = p.c.retirerSeule(p.fer); h.assertTrue(Paquet.de(s).copyTag().getCompound("r").contains("bra") && !Paquet.de(s).copyTag().getCompound("r").contains("chaud"), "l'ouvrage est perdu avec le fer"); h.assertTrue(p.c.ajouter(new Pose("essai:fer", 16, 0, 20, NORD), Paquet.de(s)), "reposer");
        Poste q = new Poste(p.c, trouver(p.c, "essai:fer"), p.tube, p.h); tout(h, j, q); h.assertTrue(q.tube.reglage.getInt("etain") == 15, "étain : " + q.tube.reglage); ItemStack e = elec(j); h.assertTrue(Electronique.dans(e).equals(List.of("micro", "xiao_s3")) && !q.fer.reglage.contains("bra"), "pas d'électronique"); partir(j); h.succeed();
    }
    @GameTest(template = "vide", batch = "brase2", timeoutTicks = 500) public static void le_fer_ne_prend_du_courant_que_chaud(GameTestHelper h) {
        ServerPlayer j = joueur(h); Poste p = poste(h, false); p.c.ajouter(new Pose("essai:secteur", 24, 0, 20, NORD)); BlockPos g = h.absolutePos(new BlockPos(0, 1, 0)); h.setBlock(new BlockPos(0, 1, 0), Registre.ELEC.get(Courant.Genre.GENERATEUR).get()); Courant k = Courant.de(h.getLevel()); k.poser(g, Courant.Genre.GENERATEUR); k.remplir(h.getLevel(), g, 400_000); h.runAfterDelay(3, () -> h.assertTrue(k.relier(g, h.absolutePos(P)) == null, "câble"));
        h.runAfterDelay(6, () -> { h.assertTrue(k.noeud(g).circuit.demande == 0, "froid, il prend " + k.noeud(g).circuit.demande + " W"); donner(j, "xiao_s3", "gyro"); String non = Brasage.commencer(j, p.h, "pour:bion_gyro"); if (non == null) { Brasage.ouvrage(p.fer).putLong("t", 0); non = Brasage.toucher(j, p.h, 0); } h.assertTrue(non == null, "" + non); });
        h.runAfterDelay(12, () -> h.assertTrue(k.noeud(g).circuit.demande == 60, "chaud : " + k.noeud(g).circuit.demande + " W")); h.runAfterDelay(260, () -> { h.assertTrue(k.noeud(g).circuit.demande == 0 && Brasage.occupe(p.c.poses()), "il reste chaud : " + k.noeud(g).circuit.demande); Brasage.reprendre(j, p.h); h.assertTrue(compte(j, "xiao_s3") == 1 && compte(j, "gyro") == 1 && elec(j).isEmpty(), "à moitié brasé : on récupère les composants"); partir(j); h.succeed(); });
    }
    @GameTest(template = "vide", batch = "brase3") public static void on_dessoude_un_bion_et_tout_revient(GameTestHelper h) {
        ServerPlayer j = joueur(h); Poste p = poste(h, true); j.getInventory().setItem(4, new ItemStack(Registre.BIONS.get("bion_radio").get(), 2)); p.tube.reglage.putInt("etain", 0); String non = Brasage.commencer(j, p.h, "sac:4"); h.assertTrue(non == null, "" + non); h.assertTrue(compte(j, "coque") == 1 && compte(j, "aimant") == 1 && compte(j, "xiao_c3") == 0 && j.getInventory().getItem(4).getCount() == 1, "sa coque et son aimant"); tout(h, j, p); for (String s : List.of("xiao_c3", "radio_rx", "radio_tx", "coque", "aimant")) h.assertTrue(compte(j, s) == 1, s + " × " + compte(j, s));
        // arrêté avant le premier point : l'électronique revient entière ; et une électronique se dessoude aussi
        non = Brasage.commencer(j, p.h, "sac:4"); h.assertTrue(non == null, "" + non); Brasage.reprendre(j, p.h); ItemStack e = elec(j); h.assertTrue(Electronique.dans(e).size() == 3, "électronique intacte"); int i = j.getInventory().items.indexOf(e); non = Brasage.commencer(j, p.h, "sac:" + i); h.assertTrue(non == null, "" + non); tout(h, j, p); h.assertTrue(compte(j, "radio_rx") == 2 && elec(j).isEmpty(), "l'électronique");
        // ce qu'on ne sait pas ouvrir : un cubion garni, un composant, une case vide
        j.getInventory().setItem(8, new ItemStack(Registre.BIONS.get("cubion").get())); for (String s : List.of("sac:8", "sac:30", "sac:99", "sac:x", "plan:8", "pour:cubion", "")) h.assertTrue(Brasage.commencer(j, p.h, s) != null, "accepté : " + s); partir(j); h.succeed();
    }
    private static CraftingInput grille(ItemStack... l) { List<ItemStack> o = new ArrayList<>(List.of(l)); while (o.size() < 9) o.add(ItemStack.EMPTY); return CraftingInput.of(3, 3, o); }
    private static ItemStack fabrique(GameTestHelper h, ItemStack... l) { var g = grille(l); return h.getLevel().getRecipeManager().getRecipeFor(RecipeType.CRAFTING, g, h.getLevel()).map(r -> r.value().assemble(g, h.getLevel().registryAccess())).orElse(ItemStack.EMPTY); }
    @GameTest(template = "vide", batch = "brase4") public static void coque_et_electronique_font_un_bion(GameTestHelper h) {
        var r = regle(); ItemStack e = Electronique.de(r.recettes().get("bion_micro"), r.broches()).objet(), coque = CadreBE.objet("essai:coque-bion"), aimant = new ItemStack(c("aimant")); CompoundTag t = new CompoundTag(), q = new CompoundTag(); q.putInt("teinte", 0xE25C3E); t.put("r", q); coque.set(Registre.DONNEES.get(), net.minecraft.world.item.component.CustomData.of(t));
        h.assertTrue(fabrique(h, e, coque, aimant).is(Registre.BIONS.get("bion_micro").get()), "avec la coque imprimée"); h.assertTrue(fabrique(h, new ItemStack(c("coque")), aimant, e).is(Registre.BIONS.get("bion_micro").get()), "avec une coque toute faite"); h.assertTrue(fabrique(h, new ItemStack(c("xiao_s3")), new ItemStack(c("micro")), new ItemStack(c("coque")), aimant).is(Registre.BIONS.get("bion_micro").get()), "l'ancienne recette"); h.assertTrue(fabrique(h, Electronique.de(r.recettes().get("bion_gyro"), r.broches()).objet(), coque, aimant).is(Registre.BIONS.get("bion_gyro").get()) && fabrique(h, e, aimant).isEmpty(), "la mauvaise électronique");
        // un plan : posé sur le tapis, brasé, puis monté à l'établi avec sa coque ; l'aimant se met à la main
        ServerPlayer j = joueur(h); Poste p = poste(h, true); Plan b = Plan.neuf(48); b.nom = "Sonnette"; for (String s : List.of("xiao_s3", "micro", "aimant")) h.assertTrue(b.ajouter(s), s); j.getInventory().setItem(3, Etabli.PlanItem.de(b, b.emballer())); donner(j, "xiao_s3", "micro", "aimant", "coque"); if (b.coques() > 1) j.getInventory().add(new ItemStack(c("coque"), b.coques() - 1)); String non = Brasage.commencer(j, p.h, "plan:3"); h.assertTrue(non == null, "" + non); tout(h, j, p); h.assertTrue(compte(j, "aimant") == 1 && compte(j, "xiao_s3") == 0, "l'aimant ne se brase pas");
        non = Etabli.fabriquer(j, b, 2); h.assertTrue(("" + non).contains("manque"), "deux avec une seule : " + non); non = Etabli.fabriquer(j, b, 1); h.assertTrue(non == null && elec(j).isEmpty() && compte(j, "aimant") == 0 && compte(j, "coque") == 0, "à l'établi : " + non); int i = -1; for (int k = 0; k < j.getInventory().items.size(); k++) if (j.getInventory().items.get(k).is(Registre.PIECE.get())) i = k; h.assertTrue(i >= 0, "pas de bion");
        // et on le défait : tout revient
        non = Brasage.commencer(j, p.h, "sac:" + i); h.assertTrue(non == null, "" + non); tout(h, j, p); for (String s : List.of("xiao_s3", "micro", "aimant")) h.assertTrue(compte(j, s) == 1, s); h.assertTrue(compte(j, "coque") == b.coques(), "coques : " + compte(j, "coque")); partir(j); h.succeed();
    }
    @GameTest(template = "vide", batch = "brase5") public static void le_tapis_decide_de_la_place(GameTestHelper h) {
        ServerPlayer j = joueur(h); Poste p = poste(h, true); donner(j, "xiao_s3", "micro"); h.assertTrue(p.c.ajouter(new Pose("bion_gyro", 23, 1, 13, NORD)), "gêneur"); h.assertTrue(("" + Brasage.commencer(j, p.h, "pour:bion_micro")).contains("Débarrasse") && compte(j, "xiao_s3") == 1, "par-dessus un bion"); p.c.retirerSeule(trouver(p.c, "bion_gyro")); Posee tapis = trouver(p.c, "essai:tapis"); p.c.retirerSeule(tapis); h.assertTrue(("" + Brasage.commencer(j, p.h, "pour:bion_micro")).contains("tapis"), "sans tapis");
        // le tapis n'a pas à toucher le fer, mais il doit être à portée de main ; et un tapis ne sert qu'un fer à la fois
        h.assertTrue(p.c.ajouter(new Pose("essai:tapis", 40, 0, 40, NORD)), "tapis plus loin"); String loin = Brasage.commencer(j, p.h, "pour:bion_micro"); h.assertTrue(loin == null, "à portée : " + loin); h.assertTrue(p.c.ajouter(new Pose("essai:fer", 30, 0, 56, NORD)), "second fer"); Posee f2 = null; for (Posee k : p.c.poses()) if (k.pose.id().equals("essai:fer") && k != p.fer) f2 = k; donner(j, "xiao_s3", "gyro"); h.assertTrue(("" + Brasage.commencer(j, new Imprimante.Bloc(h.getLevel(), h.absolutePos(P), f2.pose), "pour:bion_gyro")).contains("libre"), "deux ouvrages sur un tapis"); Brasage.reprendre(j, p.h); p.c.retirerSeule(f2); p.c.retirerSeule(trouver(p.c, "essai:tapis"));
        // le plateau de l'imprimante sert aussi de tapis
        h.assertTrue(p.c.ajouter(new Pose("essai:plateau-256", 16, 0, 4, NORD)), "plateau"); String non = Brasage.commencer(j, p.h, "pour:bion_micro"); h.assertTrue(non == null, "sur un plateau : " + non); Vec3 v = Brasage.point(Brasage.ouvrage(p.fer), Brasage.sur(Brasage.ouvrage(p.fer)), 0); AABB a = trouver(p.c, "essai:plateau-256").pose.boite().move(h.absolutePos(P)); h.assertTrue(v.x > a.minX && v.x < a.maxX && v.z > a.minZ && v.z < a.maxZ && v.y >= a.maxY && v.y < a.maxY + .05, "à côté du plateau : " + v + a); partir(j); h.succeed();
    }
}
