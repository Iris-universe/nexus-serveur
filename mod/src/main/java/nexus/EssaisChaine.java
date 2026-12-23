package nexus;

import java.util.*;
import net.minecraft.core.*;
import net.minecraft.gametest.framework.*;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.*;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.entity.HopperBlockEntity;
import net.minecraft.world.phys.*;
import net.neoforged.neoforge.gametest.*;

/** Les vérifications des lignes de fabrication : elles produisent, attendent quand il le faut, et rien ne se perd. */
@GameTestHolder("nexus")
@PrefixGameTestTemplate(false)
public class EssaisChaine {
    private static final BlockPos P = new BlockPos(2, 1, 2), G = new BlockPos(0, 1, 0); private static final int NORD = Rot.de(Direction.NORTH);
    private static ServerPlayer joueur(GameTestHelper h) { ServerPlayer j = h.makeMockServerPlayerInLevel(); j.setGameMode(GameType.SURVIVAL); j.getInventory().clearContent(); Vec3 v = h.absoluteVec(Vec3.atBottomCenterOf(P.north())); j.setPos(v.x, v.y, v.z); return j; }
    private static void partir(ServerPlayer j) { j.server.getPlayerList().remove(j); }
    private static Posee monter(CadreBE c, String id) { var b = Catalogue.bion(id); for (var l : Montage.places(c.poses(), b)) { Pose p = Montage.monter(b, l, 0); if (p != null && Montage.libre(c.poses(), p) && c.ajouter(p)) return c.trouver(p); } throw new GameTestAssertException(id + " ne se monte pas"); }
    private static void poser(GameTestHelper h, CadreBE c, String id, int x, int y, int z) { h.assertTrue(c.ajouter(new Pose("essai:" + id, x, y, z, NORD)), id + " ne se pose pas"); }
    /** Toute une ligne dans un bloc : quatre convoyeurs bout à bout, une imprimante derrière, le fer, les bras, la prise de test et la caisse devant. */
    private static CadreBE monterLigne(GameTestHelper h, BlockPos p, String tete) {
        h.setBlock(p, Registre.CADRE.get()); CadreBE c = h.getBlockEntity(p); if (tete != null) { poser(h, c, "chassis-384", 20, 0, 26); monter(c, "essai:plateau-256"); monter(c, "essai:portique-352"); monter(c, "essai:" + tete); }
        for (int i = 0; i < 4; i++) poser(h, c, "convoyeur", 16 * i, 0, 18); poser(h, c, "regie", 0, 0, 14); poser(h, c, "fer", 4, 0, 12); poser(h, c, "bras", 10, 0, 14); poser(h, c, "secteur", 14, 0, 14); poser(h, c, "bras", 30, 0, 14); poser(h, c, "bras", 50, 0, 14); poser(h, c, "prise-test", 54, 0, 14); poser(h, c, "caisse", 58, 0, 12); return c;
    }
    private static Courant courant(GameTestHelper h, BlockPos g, BlockPos p) { var l = h.getLevel(); BlockPos a = h.absolutePos(g); h.setBlock(g, Registre.ELEC.get(Courant.Genre.GENERATEUR).get()); Courant k = Courant.de(l); k.poser(a, Courant.Genre.GENERATEUR); k.remplir(l, a, 400_000); h.runAfterDelay(3, () -> { String non = k.relier(a, h.absolutePos(p)); h.assertTrue(non == null, "câble : " + non); }); return k; }
    private static Ligne ligne(GameTestHelper h, CadreBE c) { for (Posee q : c.poses()) if (q.pose.id().equals("essai:regie") && Chaine.de(h.getLevel()).ligne(c.getBlockPos(), q.pose) instanceof Ligne x) return x; throw new GameTestAssertException("pas de ligne"); }
    private static ItemStack o(String id, int n) { ItemStack s = Registre.PIECES.containsKey(id) ? new ItemStack(Registre.PIECES.get(id).get()) : CadreBE.objet(id); s.setCount(n); return s; }
    private static void choisir(GameTestHelper h, ServerPlayer j, Ligne x, ItemStack s) { String non = Chaine.de(h.getLevel()).choisir(j, h.getLevel(), x, s); h.assertTrue(non.isEmpty() && x.f != null, "modèle : " + non + x.refus); }
    /** n exemplaires d'un bion gyroscope. */
    private static void fournir(GameTestHelper h, Ligne x, int n) { for (String s : List.of("xiao_s3", "gyro", "aimant")) h.assertTrue(x.mettre(o(s, n), false).isEmpty(), s + " refusé"); for (int g = n * x.f.grammes; g > 0; g -= 200) h.assertTrue(x.mettre(o("essai:bobine", 1), false).isEmpty(), "bobine refusée : " + x.filament); h.assertTrue(x.mettre(o("essai:etain", 1), false).isEmpty(), "étain"); Chaine.de(h.getLevel()).reveiller(x); }
    /** Du temps passe pour elle seule. */
    private static void passer(GameTestHelper h, Ligne x, long t) { x.base += t; Chaine.de(h.getLevel()).reveiller(x); }
    private static int compte(List<ItemStack> l, String id) { int n = 0; for (ItemStack s : l) if (s.getItem() instanceof BionItem i ? i.id(s).equals(id) : Registre.PIECES.containsKey(id) && s.is(Registre.PIECES.get(id).get())) n += s.getCount(); return n; }
    private static int grammes(List<ItemStack> l) { int n = 0; for (ItemStack s : l) if (s.getItem() instanceof BionItem i && i.id(s).equals("essai:bobine")) { CompoundTag r = Paquet.de(s).copyTag().getCompound("r"); n += s.getCount() * (r.contains("g") ? r.getInt("g") : 200); } return n; }
    private static int etain(List<ItemStack> l) { int n = 0; for (ItemStack s : l) if (s.getItem() instanceof BionItem i && i.id(s).equals("essai:etain")) { CompoundTag r = Paquet.de(s).copyTag().getCompound("r"); n += s.getCount() * (r.contains("etain") ? r.getInt("etain") : 150); } return n; }

    @GameTest(template = "vide", batch = "chaine1", timeoutTicks = 200) public static void une_ligne_fait_des_bions(GameTestHelper h) {
        ServerPlayer j = joueur(h); CadreBE c = monterLigne(h, P, "tete"); Courant k = courant(h, G, P); Ligne[] y = {null}; int[] n = {0};
        h.runAfterDelay(6, () -> { Ligne x = y[0] = ligne(h, c); h.assertTrue(x.postes.stream().map(p -> p.sorte).sorted().toList().equals(List.of(0, 2, 3, 4)), "postes : " + x.postes.stream().map(p -> p.sorte).toList()); h.assertTrue(x.nCaisses == 1 && x.convoyeurs.size() == 4, "caisse et convoyeurs"); choisir(h, j, x, new ItemStack(Registre.BIONS.get("bion_gyro").get())); System.out.println("[nexus] gyroscope à la chaîne : " + x.besoin() + ", par minute : " + x.debit(0) + " " + x.debit(2) + " " + x.debit(3) + " " + x.debit(4)); fournir(h, x, 4); });
        h.runAfterDelay(10, () -> { Ligne x = y[0]; h.assertTrue(x.mot.isEmpty() && x.postes.stream().filter(p -> p.en != null).count() == 2, "elle ne démarre pas : " + x.mot); h.assertTrue(k.noeud(h.absolutePos(G)).circuit.demande == x.watts && x.watts > 300, "elle prend " + k.noeud(h.absolutePos(G)).circuit.demande + " W, " + x.watts); h.assertTrue(c.poses().stream().filter(p -> p.reglage.getBoolean("bouge")).count() == 5, "pièces animées"); passer(h, x, 100_000); });
        h.runAfterDelay(14, () -> { Ligne x = y[0]; h.assertTrue(x.faits == 4 && compte(x.sortie, "bion_gyro") == 4, "faits : " + x.faits + x.sortie); h.assertTrue(x.mot.startsWith("Il manque"), "elle attend : " + x.mot); h.assertTrue(k.noeud(h.absolutePos(G)).circuit.demande == x.wattsFixes, "au repos : " + k.noeud(h.absolutePos(G)).circuit.demande);
            // un de plus, puis plus de courant au milieu
            fournir(h, x, 1); });
        h.runAfterDelay(20, () -> { k.couper(h.absolutePos(G), h.absolutePos(P)); });
        h.runAfterDelay(30, () -> { h.assertTrue(y[0].mot.equals("Pas de courant") && y[0].depuis < 0, "sans courant : " + y[0].mot); n[0] = (int) y[0].base; });
        h.runAfterDelay(60, () -> { Ligne x = y[0]; h.assertTrue(x.base == n[0] && x.faits == 4, "elle avance sans courant"); k.relier(h.absolutePos(G), h.absolutePos(P)); });
        h.runAfterDelay(80, () -> { Ligne x = y[0]; h.assertTrue(x.depuis >= 0, "elle ne reprend pas : " + x.mot); passer(h, x, 100_000); });
        h.runAfterDelay(84, () -> { h.assertTrue(y[0].faits == 5, "le cinquième : " + y[0].faits + y[0].mot); k.couper(h.absolutePos(G), h.absolutePos(P)); partir(j); h.succeed(); });
    }
    @GameTest(template = "vide", batch = "chaine2", timeoutTicks = 100) public static void rien_ne_se_perd(GameTestHelper h) {
        ServerPlayer j = joueur(h); CadreBE c = monterLigne(h, P, "tete"); Courant k = courant(h, G, P); Ligne[] y = {null}; int[] a = {0, 0};
        h.runAfterDelay(6, () -> { Ligne x = y[0] = ligne(h, c); choisir(h, j, x, new ItemStack(Registre.BIONS.get("bion_gyro").get())); fournir(h, x, 8); a[0] = x.filament.values().stream().mapToInt(i -> i).sum(); a[1] = x.etain; });
        h.runAfterDelay(9, () -> passer(h, y[0], Imprimante.duree(1536, 1) + 2L * y[0].duree(y[0].postes.get(0)) + 90));
        h.runAfterDelay(12, () -> { Ligne x = y[0];
            // la même après avoir été relue de la sauvegarde
            var r = h.getLevel().registryAccess(); CompoundTag t = x.ecrire(r); Ligne z = Ligne.lire(t, r); h.assertTrue(z != null && z.ecrire(r).equals(t), "elle ne se relit pas pareil"); z.comprendre(Univers.role("essai:regie").bout().coques()); long T = x.vu; z.suivre(T + 100_000); x.suivre(T); h.assertTrue(z.faits == 8, "relue, elle en fait " + z.faits); int faits = (int) x.faits, g = x.f.grammes, e = x.f.elec.points.size(); h.assertTrue(faits < 8 && x.postes.stream().anyMatch(p -> p.en != null || !p.file.isEmpty()), "essai mal réglé : " + faits);
            Chaine.geste(j, new Reseau.ChaineGeste(x.pos, x.pose, 4, 0)); h.assertTrue(x.f == null && x.stock.isEmpty(), "pas vidée"); int finis = compte(x.sortie, "bion_gyro"); int elec = (int) x.sortie.stream().filter(s -> !Electronique.dans(s).isEmpty()).count(); elec = x.sortie.stream().filter(s -> !Electronique.dans(s).isEmpty()).mapToInt(ItemStack::getCount).sum(); int coques = compte(x.sortie, "essai:coque-bion"); System.out.println("[nexus] vidée en route : " + finis + " bions, " + elec + " électroniques, " + coques + " coques, " + x.sortie);
            h.assertTrue(finis == faits && finis + elec + compte(x.sortie, "xiao_s3") == 8 && finis + elec + compte(x.sortie, "gyro") == 8 && finis + compte(x.sortie, "aimant") == 8, "composants perdus : " + x.sortie); h.assertTrue(grammes(x.sortie) + (finis + coques) * g == a[0], "filament : " + grammes(x.sortie) + " + " + (finis + coques) + " × " + g + " pour " + a[0]); h.assertTrue(etain(x.sortie) + (finis + elec) * e == a[1], "étain : " + etain(x.sortie));
            h.assertTrue(c.poses().stream().noneMatch(p -> p.reglage.getBoolean("bouge")), "encore animée"); n(h, x, c); partir(j); h.succeed(); });
    }
    /** Retirer la régie fait tomber ce que la ligne avait. */
    private static void n(GameTestHelper h, Ligne x, CadreBE c) { c.retirerSeule(c.trouver(x.pose)); Machines.tour(h.getLevel()); h.assertTrue(Chaine.de(h.getLevel()).ligne(x.pos, x.pose) == null, "la ligne reste sans régie"); int n = 0; for (var e : h.getLevel().getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class, new AABB(x.pos).inflate(3))) { n += e.getItem().getCount(); e.discard(); } int m = x.sortie.stream().mapToInt(ItemStack::getCount).sum(); h.assertTrue(n >= Math.max(1, m), "tombés : " + n + " sur " + m); }

    @GameTest(template = "vide", batch = "chaine3", timeoutTicks = 200) public static void des_entonnoirs_la_servent(GameTestHelper h) {
        // sans imprimante, on donne des coques ; un entonnoir verse par-dessus, un autre vide par-dessous
        ServerPlayer j = joueur(h); CadreBE c = monterLigne(h, P, null); courant(h, G, P); h.setBlock(P.above(), Blocks.HOPPER); h.setBlock(P.below(), Blocks.HOPPER); HopperBlockEntity haut = h.getBlockEntity(P.above()), bas = h.getBlockEntity(P.below()); Ligne[] y = {null};
        h.runAfterDelay(6, () -> { Ligne x = y[0] = ligne(h, c); choisir(h, j, x, new ItemStack(Registre.BIONS.get("bion_gyro").get())); h.assertTrue(x.besoin().containsKey("coque") && !x.besoin().containsKey(Fabrication.FILAMENT), "besoins : " + x.besoin()); int i = 0; for (String s : List.of("xiao_s3", "gyro", "aimant", "coque")) haut.setItem(i++, o(s, 2)); haut.setItem(4, o("essai:etain", 1)); });
        h.runAfterDelay(100, () -> { h.assertTrue(haut.isEmpty(), "l'entonnoir garde " + haut.getItem(0) + haut.getItem(4)); passer(h, y[0], 20_000); });
        h.runAfterDelay(140, () -> { List<ItemStack> l = new ArrayList<>(); for (int i = 0; i < 5; i++) l.add(bas.getItem(i)); h.assertTrue(y[0].faits == 2 && compte(l, "bion_gyro") == 2, "sortis : " + l + y[0].faits + y[0].mot);
            // ce qui ne sert pas n'entre pas
            var b = Chaine.bac(c); h.assertTrue(b.insertItem(0, o("nfc", 1), true).getCount() == 1 && b.insertItem(0, new ItemStack(Items.DIRT), true).getCount() == 1, "elle avale n'importe quoi"); partir(j); h.succeed(); });
    }
    @GameTest(template = "vide", batch = "chaine4", timeoutTicks = 100) public static void le_plus_lent_donne_le_rythme(GameTestHelper h) {
        ServerPlayer j = joueur(h); CadreBE c = monterLigne(h, P, null); courant(h, G, P); Ligne[] y = {null}; long[] un = {0};
        h.runAfterDelay(6, () -> { Ligne x = y[0] = ligne(h, c);
            // un bion inventé, jamais fait : refusé, puis accepté une fois connu
            Plan p = Plan.neuf(48); p.nom = "Sonnette de chaîne"; for (String s : List.of("xiao_s3", "micro", "aimant")) h.assertTrue(p.ajouter(s), s); /* jamais le même : le monde des essais se souvient */ long u = System.nanoTime() / 1000; for (int i = 0; i < 14; i++) if ((u >> i & 1) != 0) p.forme[15 << 8 | i] = 0; ItemStack s = Etabli.PlanItem.de(p, p.emballer()); String non = Chaine.de(h.getLevel()).choisir(j, h.getLevel(), x, s); h.assertTrue(non.contains("établi"), "jamais fait : " + non); Chaine.connaitre(p); choisir(h, j, x, s);
            for (var e : x.besoin().entrySet()) if (!e.getKey().equals(Fabrication.ETAIN)) h.assertTrue(x.mettre(o(e.getKey(), 16 * e.getValue()), false).isEmpty(), e.getKey()); for (int i = 0; i < 2; i++) x.mettre(o("essai:etain", 1), false); var r = h.getLevel().registryAccess(); var q = Univers.role("essai:regie").bout().coques(); CompoundTag t = x.ecrire(r);
            Ligne a = Ligne.lire(t, r), b = Ligne.lire(t, r); a.comprendre(q); b.comprendre(q); int lent = Ligne.BRASER; for (int k : new int[]{3, 4}) if (a.debit(k) < a.debit(lent)) lent = k; for (Ligne.Poste z : List.copyOf(b.postes)) if (z.sorte == lent) b.postes.add(new Ligne.Poste(lent, z.vitesse, z.watts, z.p.add(.1, 0, 0), z.corps)); double d = b.debit(lent) / a.debit(lent); h.assertTrue(d == 2, "débit " + d);
            for (Ligne z : List.of(a, b)) { while (z.faits < 12 && z.vu < 200_000) z.suivre(z.vu + 5); h.assertTrue(z.faits == 12, "faits " + z.faits); } System.out.println("[nexus] douze bions : " + a.vu + " ticks, " + b.vu + " avec le poste lent en double"); h.assertTrue(b.vu < a.vu * .95, "doubler n'accélère pas : " + a.vu + " " + b.vu);
            // la sortie pleine arrête tout, sans rien perdre
            Ligne z = Ligne.lire(t, r); z.comprendre(q); for (int i = 0; i < Ligne.PILES * z.nCaisses; i++) z.sortie.add(o("bion_nfc", 1)); z.suivre(z.vu); z.suivre(100_000); h.assertTrue(z.faits == 0 && z.suivant(z.vu) == Long.MAX_VALUE && z.n("xiao_s3") > 0, "pleine, elle continue"); z.sortie.clear(); z.suivre(z.vu); z.suivre(200_000); h.assertTrue(z.faits > 0, "elle ne reprend pas"); partir(j); h.succeed(); });
    }
    @GameTest(template = "vide", batch = "chaine5", timeoutTicks = 200) public static void la_fraise_fait_le_circuit(GameTestHelper h) {
        ServerPlayer j = joueur(h); CadreBE c = monterLigne(h, P, "fraise"); courant(h, G, P); Ligne[] y = {null}; String F = "essai:pcb-face-rgb";
        h.runAfterDelay(6, () -> { Ligne x = y[0] = ligne(h, c); ItemStack s = new ItemStack(Registre.BIONS.get("face_matrice").get()); choisir(h, j, x, s); h.assertTrue(x.f.circuits().contains(F), "circuits : " + x.f.circuits() + x.f.elec.ids); CompoundTag m = x.modele.copy(); m.putString("circuit", F); x.modele = m; x.comprendre(Univers.role("essai:regie").bout().coques()); h.assertTrue(x.f.circuit.equals(F) && x.besoin().containsKey(Fabrication.CUIVRE), "besoins : " + x.besoin());
            for (var e : x.besoin().entrySet()) h.assertTrue(e.getKey().startsWith("#") || x.mettre(o(e.getKey(), 2 * e.getValue()), false).isEmpty(), e.getKey()); x.mettre(o("essai:plaque-cuivre", 2), false); for (int i = 0; i < 8; i++) x.mettre(o("essai:etain", 1), false); Chaine.de(h.getLevel()).reveiller(x); });
        h.runAfterDelay(9, () -> passer(h, y[0], 60_000));
        h.runAfterDelay(12, () -> { Ligne x = y[0]; h.assertTrue(x.faits == 2 && compte(x.sortie, "face_matrice") == 2 && x.sortie.stream().anyMatch(s -> Paquet.de(s).copyTag().getCompound("r").getString("circuit").equals(Circuit.finie(F))), "avec circuit : " + x.faits + x.mot + x.sortie); partir(j); h.succeed(); });
    }
    @GameTest(template = "vide", batch = "chaine6", timeoutTicks = 400) public static void cinquante_lignes_ne_pesent_rien(GameTestHelper h) {
        ServerPlayer j = joueur(h); int N = 50; List<CadreBE> l = new ArrayList<>(); BlockPos[] g = new BlockPos[N];
        for (int i = 0; i < N; i++) { BlockPos p = P.offset(0, 2 * i, 0); g[i] = p.offset(-2, 0, -2); l.add(monterLigne(h, p, "tete")); courant(h, g[i], p); }
        h.runAfterDelay(8, () -> { for (CadreBE c : l) { Ligne x = ligne(h, c); choisir(h, j, x, new ItemStack(Registre.BIONS.get("bion_gyro").get())); fournir(h, x, 16); } });
        long[] t = {0, 0, 0}; h.runAfterDelay(20, () -> { h.assertTrue(l.stream().allMatch(c -> ligne(h, c).mot.isEmpty()), "pas toutes en marche : " + ligne(h, l.get(N - 1)).mot); });
        for (int i = 0; i < 300; i++) h.runAfterDelay(21 + i, () -> { long a = System.nanoTime(); Chaine.tour(h.getLevel()); long d = System.nanoTime() - a; t[0] += d; t[1] = Math.max(t[1], d); });
        h.runAfterDelay(330, () -> { Chaine c = Chaine.de(h.getLevel()); long a = System.nanoTime(); for (CadreBE b : l) { Ligne x = ligne(h, b); x.suivre(x.vu + 24_000); } long d = System.nanoTime() - a; System.out.println("[nexus] 50 lignes : " + t[0] / 300 / 1000 + " µs par tick, au pire " + t[1] / 1000 + " µs ; un jour de Minecraft rattrapé pour les 50 : " + d / 1000 + " µs, " + l.stream().mapToLong(b -> ligne(h, b).faits).sum() + " bions"); h.assertTrue(t[0] / 300 < 1_000_000, "trop lourd");
            for (int i = 0; i < N; i++) { h.setBlock(P.offset(0, 2 * i, 0), Blocks.AIR); h.setBlock(g[i], Blocks.AIR); } partir(j); h.succeed(); });
    }
    /** Un cubion garni sert de plan : la ligne imprime ses deux moitiés et y remet les mêmes bions, aux mêmes places. */
    @GameTest(template = "vide", batch = "chaine7", timeoutTicks = 100) public static void une_ligne_fait_des_cubions(GameTestHelper h) {
        ServerPlayer j = joueur(h); CadreBE c = monterLigne(h, P, "tete"); courant(h, G, P); Ligne[] y = {null}; int[] g = {0};
        ItemStack m = CadreBE.objet("cubion"); CompoundTag t = new CompoundTag(); var dedans = new net.minecraft.nbt.ListTag(); for (Pose q : List.of(new Pose("bion_interface", 0, 0, 0, NORD), new Pose("bion_gyro", 3, 0, 0, NORD), new Pose("bion_micro", 5, 0, 0, NORD), new Pose("bion_gyro", 0, 3, 0, NORD))) dedans.add(new Posee(q).ecrire()); t.put("dedans", dedans); m.set(Registre.DONNEES.get(), CustomData.of(t));
        h.runAfterDelay(6, () -> { Ligne x = y[0] = ligne(h, c); choisir(h, j, x, m); h.assertTrue(x.f.cubion() && x.besoin().getOrDefault("bion_gyro", 0) == 2 && x.besoin().getOrDefault(Fabrication.FILAMENT, 0) > 0 && !x.sert(Ligne.BRASER), "besoins : " + x.besoin()); System.out.println("[nexus] cubion à la chaîne : " + x.besoin() + ", par minute : " + x.debit(0) + " " + x.debit(3));
            for (var e : x.besoin().entrySet()) if (!e.getKey().startsWith("#")) h.assertTrue(x.mettre(o(e.getKey(), 2 * e.getValue()), false).isEmpty(), e.getKey()); while (x.place(Fabrication.FILAMENT) > 0) x.mettre(o("essai:bobine", 1), false); g[0] = x.filament.values().stream().mapToInt(i -> i).sum(); Chaine.de(h.getLevel()).reveiller(x); });
        h.runAfterDelay(9, () -> passer(h, y[0], 100_000));
        h.runAfterDelay(12, () -> { Ligne x = y[0]; h.assertTrue(x.faits == 2 && compte(x.sortie, "cubion") == 2, "faits : " + x.faits + x.mot + x.sortie); for (ItemStack s : x.sortie) h.assertTrue(Paquet.de(s).copyTag().getList("dedans", 10).equals(dedans), "pas le même : " + s.get(Registre.DONNEES.get())); int f = x.f.grammes; Chaine.geste(j, new Reseau.ChaineGeste(x.pos, x.pose, 4, 0));
            int demis = 0; for (ItemStack s : x.sortie) if (s.getItem() instanceof BionItem i && i.id(s).equals("essai:demi-frame")) demis += s.getCount(); h.assertTrue(grammes(x.sortie) + f * 2 + f * demis / 2 == g[0], "filament : " + grammes(x.sortie) + " " + demis + " sur " + g[0]); h.assertTrue(compte(x.sortie, "bion_gyro") == 0, "bions en trop"); partir(j); h.succeed(); });
    }
}
