package nexus;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.function.Consumer;
import net.minecraft.commands.arguments.blocks.BlockStateParser;
import net.minecraft.core.*;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.*;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.item.*;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.entity.BaseContainerBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.*;

/** Les scènes animées disent vrai : chacune se lit, tient dans l'espace, et fait dans un vrai monde ce qu'elle montre. */
@GameTestHolder("nexus")
@PrefixGameTestTemplate(false)
public class EssaisLecons {
    /** Dans l'univers des essais, les pièces de l'atelier s'appellent essai:… */
    private static String ici(String id) { return id == null ? null : id.startsWith("atelier:") ? "essai:" + id.substring(8) : id.startsWith("nexus:") ? id.substring(6) : id; }
    /** Celles que cet univers-là n'a pas. */ private static final Set<String> SANS = Set.of("essai:baton", "essai:bion-origine", "essai:connecteur", "essai:dock-plat");
    private static final int J = 400_000;

    static Map<String, Lecon> toutes() {
        Map<String, Lecon> m = new TreeMap<>(); Path d = net.neoforged.fml.ModList.get().getModFileById("nexus").getFile().findResource("assets", "nexus", "lecons");
        try (var s = Files.list(d)) { for (Path p : s.filter(x -> x.toString().endsWith(".json")).sorted().toList()) { String n = p.getFileName().toString().replace(".json", ""); m.put(n, Lecon.lire(n, Files.readString(p))); } } catch (IOException e) { throw new UncheckedIOException(e); } return m;
    }
    private static BlockState etat(String s) { try { return BlockStateParser.parseForBlock(BuiltInRegistries.BLOCK.asLookup(), s, false).blockState(); } catch (com.mojang.brigadier.exceptions.CommandSyntaxException e) { throw new GameTestAssertException(s + " : " + e.getMessage()); } }

    /** Ce qu'une pose met, pièce par pièce, dans le même ordre que LeconScene. */
    private record Mise(BlockPos ou, Posee piece, BlockState bloc, Vec3[] cable) {}
    private static Vec3 bout(Ensemble e, int b, int p, BlockPos o) { var k = e.blocs().get(b); Vec3 v = Vec3.atLowerCornerOf(o.offset(k.ou())); if (k.poses().isEmpty()) return v.add(.5, .5, .5); Pose q = k.poses().get(p).pose; for (var a : q.bion().montage().accroches()) if (a.type().equals("secteur")) { double[] x = Montage.point(q, a); return v.add(x[0] / 1024, x[1] / 1024, x[2] / 1024); } var c = q.boite(); return v.add((c.minX + c.maxX) / 2, c.maxY, (c.minZ + c.maxZ) / 2); }
    private static List<Mise> contenu(Lecon.Geste g) {
        List<Mise> l = new ArrayList<>(); BlockPos o = BlockPos.containing(g.bloc[0], g.bloc[1], g.bloc[2]);
        if (g.machine != null) {
            var d = Ensembles.tous().get(ici(g.machine)); if (d == null) throw new GameTestAssertException("ensemble inconnu : " + g.machine); Ensemble e = d.ensemble();
            for (var b : e.blocs()) if (b.poses().isEmpty()) l.add(new Mise(o.offset(b.ou()), null, (b.genre().equals(Ensemble.ANNEAU) ? Registre.ANNEAU.get() : Registre.TUYAU.get()).defaultBlockState(), null)); else for (Posee q : b.poses()) l.add(new Mise(o.offset(b.ou()), q, null, null));
            for (var r : e.roulants()) { l.add(new Mise(null, null, null, null)); for (Posee q : r.poses()) l.add(new Mise(null, null, null, null)); } for (var f : e.fils()) l.add(new Mise(null, null, null, new Vec3[]{bout(e, f.a(), f.pa(), o), bout(e, f.b(), f.pb(), o)}));
            if (g.seulement != null) { List<Mise> t = new ArrayList<>(); for (int i : g.seulement) { if (i >= l.size()) throw new GameTestAssertException(g.machine + " n'a pas de n° " + i); t.add(l.get(i)); } return t; }
        } else if (g.par != null) l.add(new Mise(null, null, null, new Vec3[]{new Vec3(g.par[0][0], g.par[0][1], g.par[0][2]).add(g.bloc[0], g.bloc[1], g.bloc[2]), new Vec3(g.par[1][0], g.par[1][1], g.par[1][2]).add(g.bloc[0], g.bloc[1], g.bloc[2])}));
        else if (g.jeu != null) l.add(new Mise(o, null, etat(g.jeu), null));
        else if (g.id != null && (g.c != null || g.mm != null)) { String id = ici(g.id); if (!SANS.contains(id)) { if (Catalogue.bion(id) == null) throw new GameTestAssertException("pièce inconnue : " + g.id); l.add(new Mise(o, new Posee(g.mm != null ? Pose.exacte(id, g.mm[0], g.mm[1], g.mm[2], g.rot) : new Pose(id, g.c[0], g.c[1], g.c[2], g.rot)), null, null)); } }
        return l;
    }
    private static List<Lecon.Geste> dansLOrdre(Lecon l) { List<Lecon.Geste> g = new ArrayList<>(l.gestes); g.sort(Comparator.comparingDouble(x -> x.t)); return g; }

    /** Une scène montée pour de vrai dans un monde, étape par étape. */
    private static final class Monde {
        final GameTestHelper h; final Lecon l; final BlockPos base; final Map<String, List<Mise>> la = new LinkedHashMap<>(); final Map<String, Boolean> dit = new LinkedHashMap<>(); private int fait;
        Monde(GameTestHelper h, String scene, BlockPos base) { this.h = h; this.base = base; l = toutes().get(scene); }
        CadreBE cadre(BlockPos p) { return h.getLevel().getBlockEntity(h.absolutePos(base.offset(p))) instanceof CadreBE c ? c : null; }
        /** Jusqu'à cette heure de cette étape. */
        Monde jusqua(int etape, double quand) {
            float t = (float) (l.etapes.get(etape).debut() + quand); var g = dansLOrdre(l);
            for (; fait < g.size() && g.get(fait).t <= t + 1e-4f; fait++) { var x = g.get(fait); switch (x.fait) {
                case "pose" -> { List<Mise> m = contenu(x); la.put(x.nom, m); for (Mise i : m) mettre(x.nom, i); }
                case "retire" -> x.noms.forEach(n -> { for (Mise i : la.getOrDefault(n, List.of())) oter(i); la.remove(n); });
                case "allume" -> x.noms.forEach(n -> dit.put(n, true)); case "eteint" -> x.noms.forEach(n -> dit.put(n, false)); default -> {} } }
            return this;
        }
        Monde etape(int e) { return jusqua(e, l.etapes.get(e).dure()); }
        void mettre(String nom, Mise i) {
            if (i.cable != null) { fils.add(i); return; } mettrePiece(nom, i);
        }
        /** Un câble se tend quand ses deux bouts sont connus du réseau, donc un instant plus tard ; celui qui part hors de la scène n'a qu'un bout. */ final List<Mise> fils = new ArrayList<>();
        void cabler() { for (Mise i : fils) { if (cadre(BlockPos.containing(i.cable[1])) == null) { h.assertTrue(l.id.equals("imprimer"), l.id + " : un câble qui ne va nulle part"); continue; } String non = Courant.de(h.getLevel()).relier(borne(i.cable[0]), borne(i.cable[1])); h.assertTrue(non == null, l.id + " : câble refusé, " + non); } fils.clear(); }
        void mettrePiece(String nom, Mise i) {
            if (i.ou == null) return; BlockPos p = base.offset(i.ou); if (i.bloc != null) { h.assertTrue(h.getBlockState(p).isAir(), l.id + " : « " + nom + " » prend la place d'un autre bloc"); h.setBlock(p, i.bloc); return; }
            if (!(h.getBlockState(p).getBlock() instanceof CadreBlock)) { h.assertTrue(h.getBlockState(p).isAir(), l.id + " : « " + nom + " » dans un bloc"); h.setBlock(p, Registre.CADRE.get()); } CompoundTag r = i.piece.reglage.copy(), t = new CompoundTag(); if (i.piece.pose.id().equals("essai:batterie")) r.putInt("J", J); if (i.piece.pose.id().equals("essai:foyer")) r.remove("J"); t.put("r", r);
            h.assertTrue(cadre(i.ou).ajouter(i.piece.pose, CustomData.of(t)), l.id + " : « " + nom + " » ne se pose pas, " + i.piece.pose);
        }
        void oter(Mise i) { if (i.ou == null) return; if (i.bloc != null) h.setBlock(base.offset(i.ou), Blocks.AIR); else { CadreBE b = cadre(i.ou); b.retirerSeule(b.trouver(i.piece.pose)); } }
        Borne borne(Vec3 v) { BlockPos p = BlockPos.containing(v); CadreBE b = cadre(p); h.assertTrue(b != null, l.id + " : un câble qui ne tient à rien"); return new Borne(h.absolutePos(base.offset(p)), b.borneVers(v.subtract(Vec3.atLowerCornerOf(p)))); }
        /** La pièce d'une pose (la k-ième). */ Posee p(String nom, int k) { Mise i = la.get(nom).get(k); return cadre(i.ou).trouver(i.piece.pose); } Posee p(String nom) { return p(nom, 0); } CadreBE b(String nom) { return cadre(la.get(nom).get(0).ou); }
        boolean on(String nom) { return la.get(nom).stream().filter(i -> i.ou != null).anyMatch(i -> i.piece != null ? cadre(i.ou) != null && cadre(i.ou).trouver(i.piece.pose) != null && cadre(i.ou).trouver(i.piece.pose).brille() : h.getBlockState(base.offset(i.ou)).getOptionalValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.LIT).orElse(false)); }
        List<String> ecarts() { List<String> r = new ArrayList<>(); dit.forEach((n, v) -> { if (la.containsKey(n) && la.get(n).stream().anyMatch(i -> i.piece != null || i.bloc != null) && on(n) != v) r.add(n + (v ? " (dit allumé)" : " (dit éteint)")); }); return r; }
        /** La même pièce, tant de cases plus loin vers l'est. */ void bouger(String n, int dx) { CadreBE b = b(n); Mise i = la.get(n).get(0); b.retirerSeule(p(n)); Pose q = i.piece.pose.bouger(dx, 0, 0); h.assertTrue(b.ajouter(q), l.id + " : « " + n + " » ne se décale pas"); la.put(n, List.of(new Mise(i.ou, new Posee(q), null, null))); }
        static void accus(GameTestHelper h, BlockPos p) { h.setBlock(p, Registre.CADRE.get()); CadreBE b = h.getBlockEntity(p); CompoundTag t = new CompoundTag(), r = new CompoundTag(); r.putInt("J", J); t.put("r", r); int n = Rot.de(Direction.NORTH); h.assertTrue(b.ajouter(new Pose("essai:secteur", 28, 0, 28, n)) && b.ajouter(new Pose("essai:batterie", 32, 0, 28, n), CustomData.of(t)), "la batterie du banc"); }
        int dans(String coffre) { var b = (BaseContainerBlockEntity) h.getBlockEntity(base.offset(la.get(coffre).get(0).ou)); int n = 0; for (int i = 0; i < b.getContainerSize(); i++) n += b.getItem(i).getCount(); return n; }
    }

    // --- le format ------------------------------------------------------------------------------------------------------------------------------------------
    @GameTest(template = "vide", batch = "lecons1") public static void chaque_scene_du_mod_se_lit_et_parle_de_vraies_choses(GameTestHelper h) {
        var m = toutes(); h.assertTrue(m.size() >= 37, "scènes : " + m.size()); Set<String> themes = new HashSet<>(); Map<String, String> rangs = new HashMap<>();
        m.forEach((n, l) -> {
            themes.add(l.theme); h.assertFalse(l.theme.isEmpty(), n + " : pas de thème"); String avant = rangs.put(l.theme + l.rang, n); h.assertTrue(avant == null, n + " et " + avant + " : même rang"); h.assertFalse(l.sujets.isEmpty() || l.ensuite.isEmpty(), n + " : ni sujets ni suite");
            for (String s : l.ensuite) h.assertTrue(m.containsKey(s) && !s.equals(n), n + " : ensuite « " + s + " »");
            for (String s : l.sujets) { String i = ici(s); if (i.startsWith("#") || i.equals("faille") || SANS.contains(i)) continue; var r = net.minecraft.resources.ResourceLocation.tryParse(s); h.assertTrue(Catalogue.bion(i) != null || Ensembles.tous().containsKey(i) || r != null && BuiltInRegistries.ITEM.containsKey(r), n + " : sujet inconnu « " + s + " »"); }
            for (var g : l.gestes) for (String s : Arrays.asList(g.fait.equals("jette") ? g.id : null, g.avec)) if (s != null) { String i = ici(s); h.assertTrue(Catalogue.bion(i) != null || SANS.contains(i) || BuiltInRegistries.ITEM.containsKey(net.minecraft.resources.ResourceLocation.parse(s)), n + " : objet inconnu « " + s + " »"); }
            for (var e : l.etapes) { h.assertTrue(Lecon.TOUCHE.matcher(Lecon.dit(e.texte(), "fr")).replaceAll("$2").length() <= 100, n + " : trop de texte, « " + Lecon.dit(e.texte(), "fr") + " »"); var t = Lecon.TOUCHE.matcher(Lecon.dit(e.texte(), "fr")); while (t.find()) h.assertTrue(t.group(1).startsWith("key."), n + " : touche " + t.group(1)); }
        }); h.assertTrue(THEMES.containsAll(themes), "un thème sans nom dans client/LeconsVues : " + themes); h.succeed();
    }
    private static final Set<String> THEMES = Set.of("debuter", "assembler", "energie", "lumiere", "capteurs", "fabriquer", "bouger", "portes", "donnees", "porter");
    @GameTest(template = "vide", batch = "lecons1") public static void rien_ne_se_traverse_dans_une_scene(GameTestHelper h) {
        List<String> non = new ArrayList<>();
        toutes().forEach((n, l) -> {
            Map<String, List<Mise>> la = new LinkedHashMap<>(); Map<String, double[]> parti = new HashMap<>();
            for (var g : dansLOrdre(l)) switch (g.fait) {
                case "retire" -> g.noms.forEach(la::remove); case "bouge" -> g.noms.forEach(x -> { double[] d = parti.computeIfAbsent(x, k -> new double[3]); for (int i = 0; i < 3; i++) d[i] += g.de[i]; }); case "tourne" -> g.noms.forEach(x -> parti.computeIfAbsent(x, k -> new double[3])[0] += 99);
                case "pose" -> {
                    if (g.bloc[0] != Math.floor(g.bloc[0]) || g.bloc[1] != Math.floor(g.bloc[1]) || g.bloc[2] != Math.floor(g.bloc[2])) continue; var m = contenu(g); for (Mise i : m) { if (i.ou == null) continue; if (i.piece != null && !i.piece.pose.valide()) non.add(n + " : « " + g.nom + " » sort de son bloc");
                        la.forEach((x, k) -> { double[] d = parti.get(x); if (d != null && Math.abs(d[0]) + Math.abs(d[1]) + Math.abs(d[2]) > 1e-3) return; for (Mise j : k) if (i.ou.equals(j.ou) && (i.piece == null || j.piece == null || i.piece.pose.gene(j.piece.pose))) non.add(n + " : « " + g.nom + " » dans « " + x + " »"); }); }
                    la.put(g.nom, m);
                } default -> {} }
        }); h.assertTrue(non.isEmpty(), String.join(" ; ", new LinkedHashSet<>(non))); h.succeed();
    }
    private static final String PETITE = "{\"format\":1,\"id\":\"x\",\"titre\":{\"fr\":\"X\"},\"sol\":{\"de\":[0,0],\"a\":[1,1]},\"vue\":{\"vers\":[0,0,0]},\"etapes\":[{\"texte\":{\"fr\":\"a\"},\"gestes\":[%s]}]}";
    private static void refuse(GameTestHelper h, String s) { try { Lecon.lire("x", s); } catch (IllegalStateException e) { h.assertTrue(e.getMessage() != null && e.getMessage().contains("« x »"), "" + e.getMessage()); return; } h.fail("accepté : " + s.substring(0, Math.min(200, s.length()))); }
    @GameTest(template = "vide", batch = "lecons1") public static void une_scene_tordue_est_refusee_sans_casse(GameTestHelper h) {
        String pose = "{\"fait\":\"pose\",\"nom\":\"a\",\"id\":\"nexus:cubion\",\"c\":[1,1,1]}"; Lecon l = Lecon.lire("x", PETITE.formatted(pose)); h.assertTrue(l.gestes.size() == 1 && l.fin == 4, "la petite scène");
        for (String s : List.of("", "[]", "{}", "null", "{\"format\":2}", "[".repeat(20_000), PETITE.formatted("").replace("\"x\"", "\"y\""), PETITE.formatted("").replace("[1,1]", "[-1,1]"), PETITE.formatted(pose + "," + pose), PETITE.formatted("{\"fait\":\"allume\",\"noms\":[\"b\"]}"), PETITE.formatted(pose.replace("[1,1,1]", "[1,1,64]")), PETITE.formatted(pose.replace("[1,1,1]", "[1,1]")),
            PETITE.formatted(pose.replace("\"c\":[1,1,1]", "\"jeu\":\"minecraft:stone\"")), PETITE.formatted("{\"fait\":\"vue\",\"loin\":1e9}"), PETITE.formatted("{\"fait\":\"bouge\",\"noms\":[],\"de\":[\"NaN\",0,0]}"), PETITE.formatted("{\"fait\":\"jette\",\"id\":\"a b\",\"par\":[[0,0,0],[1,1,1]]}"), PETITE.formatted(String.join(",", Collections.nCopies(Lecon.GESTES_MAX + 1, "{\"fait\":\"vue\"}"))), PETITE.formatted("\"" + "x".repeat(Lecon.POIDS_MAX) + "\""))) refuse(h, s);
        h.assertTrue(Lecon.lire("x", PETITE.formatted("{\"fait\":\"danse\",\"zut\":[]}")).gestes.isEmpty(), "un geste d'un format futur ne s'ignore pas"); h.succeed();
    }
    @GameTest(template = "vide", batch = "lecons1") public static void les_scenes_d_un_univers_voyagent_bornees(GameTestHelper h) {
        String s = PETITE.formatted(""); h.assertTrue(Lecons.ouvrir(Lecons.serrer(s)).equals(s), "l'aller-retour");
        var o = new ByteArrayOutputStream(); try (var g = new java.util.zip.GZIPOutputStream(o)) { byte[] z = new byte[1 << 20]; for (int i = 0; i < 64; i++) g.write(z); } catch (IOException e) { throw new UncheckedIOException(e); }
        for (byte[] b : List.of(o.toByteArray(), new byte[0], "salut".getBytes(StandardCharsets.UTF_8))) { try { Lecons.ouvrir(b); h.fail("ouvert"); } catch (IllegalStateException | UncheckedIOException e) { /* voulu */ } }
        try {
            Path d = Files.createTempDirectory("lecons"); Files.writeString(d.resolve("x.json"), s); Files.writeString(d.resolve("ratee.json"), "{"); Files.writeString(d.resolve("Nom Refuse.json"), s); Files.writeString(d.resolve("note.txt"), "?"); Files.write(d.resolve("enorme.json"), new byte[Lecon.POIDS_MAX * 5]);
            List<Lecons.Serree> l = new ArrayList<>(); Lecons.lire(d, "moi", l); h.assertTrue(l.size() == 1 && l.get(0).id().equals("moi:x"), "lues : " + l.stream().map(Lecons.Serree::id).toList()); try (var f = Files.list(d)) { for (Path p : f.toList()) Files.delete(p); } Files.delete(d);
        } catch (IOException e) { throw new UncheckedIOException(e); } h.succeed();
    }

    // --- dans un vrai monde -----------------------------------------------------------------------------------------------------------------------------------
    private static final BlockPos B = new BlockPos(6, 1, 6);
    /** Ce que le joueur (ou le monde) fait pendant l'étape, une fois ses pièces posées : ce que la scène montre avec un clic. */
    private static final Map<String, Consumer<Monde>> FAIT = new HashMap<>();
    static {
        FAIT.put("premier-cubion 3", m -> m.b("bouton").basculer(m.p("bouton"))); FAIT.put("signal 1", m -> m.b("bouton").basculer(m.p("bouton"))); FAIT.put("signal 2", m -> m.b("bouton").basculer(m.p("bouton")));
        // écarté d'un cubion : le bouton n'allume plus que le sien
        FAIT.put("signal 3", m -> { CadreBE b = m.b("c3"); for (String n : List.of("bouton", "l3", "c3")) b.retirerSeule(m.p(n)); for (String n : List.of("c3", "l3", "bouton")) { Mise i = m.la.get(n).get(0); Pose q = i.piece.pose.bouger(8, 0, 0); m.h.assertTrue(b.ajouter(q), "écarté : " + n); m.la.put(n, List.of(new Mise(i.ou, new Posee(q), null, null))); } b.basculer(m.p("bouton")); });
        FAIT.put("interrupteur 2", m -> Machines.basculer(m.b("inter"), m.p("inter"), true)); FAIT.put("interrupteur 3", m -> Machines.basculer(m.b("inter"), m.p("inter"), false));
        FAIT.put("rayon 1", m -> m.b("tir").basculer(m.p("tir"))); FAIT.put("courant 1", m -> m.h.assertTrue(Machines.nourrir(m.b("foyer"), m.p("foyer"), 1600, 4) > 0, "le charbon n'entre pas"));
        FAIT.put("etabli 2", m -> m.b("proto").basculer(m.p("proto")));
        FAIT.put("serrure 0", m -> m.h.assertTrue(Serrure.ferme(m.h.getLevel(), m.h.absolutePos(m.base.north())) == m.p("cad"), "le coffre n'est pas fermé"));
        FAIT.put("serrure 3", m -> { m.b("nfc").impulsion(m.p("nfc"), 60); m.h.assertTrue(Serrure.ferme(m.h.getLevel(), m.h.absolutePos(m.base.north())) == null, "allumé, il reste fermé"); });
        FAIT.put("musique 2", m -> m.h.assertTrue(Son.copier(m.b("lit"), m.p("lit"), new ItemStack(Items.MUSIC_DISC_CAT)), "le disque n'entre pas"));
        FAIT.put("fondre 3", m -> { Consumer<Item> met = i -> { Vec3 v = m.h.absoluteVec(Vec3.atLowerCornerOf(m.base).add(28 / 64., 8 / 64., 1 / 64.)); Convoi c = Convoi.de(m.h.getLevel()); m.h.assertTrue(c.poser(m.h.getLevel(), c.pres(v, .1), v, new ItemStack(i), false), "la voie refuse " + i); }; met.accept(Items.RAW_IRON); m.h.runAfterDelay(8, () -> met.accept(Items.OAK_PLANKS)); });
        FAIT.put("trier 2", m -> { Posee t = m.la.get("tri").stream().map(i -> m.b("tri").trouver(i.piece.pose)).filter(p -> p.pose.id().endsWith("face-trieuse")).findFirst().orElseThrow(); if (Convoi.filtre(t).isEmpty()) m.h.assertTrue(Convoi.montrer(m.h.getLevel(), m.b("tri"), t, new ItemStack(Items.COBBLESTONE)), "la trieuse ne prend pas de modèle"); });
        FAIT.put("connecteur 2", m -> m.bouger("lampe", 3)); FAIT.put("connecteur 3", m -> m.bouger("lampe", -3));
        // le câble de l'imprimante part vers le réseau du joueur : ici, une batterie
        FAIT.put("imprimer 2", m -> { BlockPos p = m.base.east(3); Monde.accus(m.h, p); m.h.runAfterDelay(3, () -> { Borne b = Borne.de(m.h.absolutePos(p), new Pose("essai:secteur", 28, 0, 28, Rot.de(Direction.NORTH))); String non = Courant.de(m.h.getLevel()).relier(Borne.de(m.h.absolutePos(m.base.offset(m.la.get("sect").get(0).ou)), m.la.get("sect").get(0).piece.pose), b); m.h.assertTrue(non == null, "l'imprimante : " + non); }); });
    }
    /** Ce qu'on ne rejoue pas ici, et l'essai qui s'en charge. */
    private static final Map<String, Set<String>> AILLEURS = Map.of("ordinateur", Set.of("tour", "cm", "alim", "vent", "ram", "cpu", "ecran") /* EssaisOrdi : un vrai Linux */, "portail-electrique", Set.of("cadre") /* EssaisPortail */, "robot", Set.of("bouton") /* EssaisRobot : il s'en va */, "curseur", Set.of("cur") /* EssaisCommandes : il s'allume sous le doigt */,
        "presence", Set.of("lampe", "radar") /* EssaisCapteurs : quelqu'un s'approche */, "sans-fil", Set.of("a", "b") /* EssaisLiaison */, "porte-seule", Set.of("servo") /* EssaisEnergie */);
    /** Chaque scène montée en entier, dans l'ordre où elle le dit : tout se pose, et à la fin de chaque étape ce qu'elle montre allumé l'est, le reste non. */
    @GameTestGenerator public static Collection<TestFunction> chaque_scene_se_monte() {
        List<TestFunction> l = new ArrayList<>(); int k = 0; for (String n : toutes().keySet()) l.add(new TestFunction("lecons" + (2 + k++ / 10), "nexus.scene_" + n, "nexus:grand", Rotation.NONE, 400, 0, true, false, 1, 1, true, h -> jouer(h, n))); return l;
    }
    private static void jouer(GameTestHelper h, String n) {
        for (int x = 0; x < 14; x++) for (int z = 0; z < 14; z++) h.setBlock(new BlockPos(x, 0, z), Blocks.SMOOTH_STONE); Monde m = new Monde(h, n, B); var s = h.startSequence();
        for (int i = 0; i < m.l.etapes.size(); i++) { int e = i; s = s.thenExecute(() -> m.etape(e)).thenExecuteAfter(4, m::cabler).thenExecuteAfter(6, () -> { var f = FAIT.get(n + " " + e); if (f != null) f.accept(m); }).thenExecuteAfter(n.equals("redstone") ? 50 : 12, () -> { List<String> non = m.ecarts(); non.removeIf(x -> AILLEURS.getOrDefault(n, Set.of()).contains(x.split(" ")[0])); h.assertTrue(non.isEmpty(), n + ", étape " + (e + 1) + ", montre autre chose que le monde : " + non); }); }
        s.thenExecuteAfter(1, () -> fin(m)).thenSucceed();
    }
    /** Ce qu'elle raconte à la fin, quand ce n'est pas une lumière. */
    private static void fin(Monde m) {
        GameTestHelper h = m.h; switch (m.l.id) {
            case "courant" -> { m.b("foyer").retirerSeule(m.p("foyer")); h.runAfterDelay(6, () -> h.assertTrue(m.on("lampe"), "le feu éteint, la batterie ne tient pas la lampe")); }
            case "rayon" -> { h.assertTrue(m.p("tir").reglage.contains(Rayon.TRAIT), "pas de trait"); }
            case "curseur" -> h.assertTrue(m.b("cur").relies(m.p("cur")).stream().anyMatch(x -> x.p() == m.p("lampe")), "le curseur ne touche pas la lampe");
            case "faces" -> { for (String f : List.of("ecran", "hp", "vent", "sol")) h.assertTrue(m.b(f).relies(m.p("bat")).stream().anyMatch(x -> x.p() == m.p(f)), "la batterie ne nourrit pas « " + f + " »"); }
            case "connecteur" -> h.assertTrue(m.la.size() > 1, "vide"); default -> {}
        }
    }
    private static long objets(Monde m, Item i) { var a = new net.minecraft.world.phys.AABB(m.h.absolutePos(m.base)).inflate(1.5); return Convoi.de(m.h.getLevel()).voies().stream().filter(v -> a.contains(Vec3.atCenterOf(v.bandes.get(0).pos()))).flatMap(v -> v.objets().stream()).filter(o -> o.objet().is(i)).count() + m.h.getLevel().getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class, a.inflate(1), e -> e.getItem().is(i)).size(); }
    private static Monde tout(GameTestHelper h, String n) { for (int x = 0; x < 14; x++) for (int z = 0; z < 14; z++) h.setBlock(new BlockPos(x, 0, z), Blocks.SMOOTH_STONE); return new Monde(h, n, B); }

    @GameTest(template = "grand", batch = "lecons6", timeoutTicks = 300) public static void le_four_de_la_scene_rend_un_lingot_et_laisse_passer_la_planche(GameTestHelper h) {
        Monde m = tout(h, "fondre"); for (int i = 0; i < 4; i++) m.etape(i); h.startSequence().thenExecuteAfter(8, () -> FAIT.get("fondre 3").accept(m)).thenWaitUntil(() -> { h.assertTrue(objets(m, Items.IRON_INGOT) == 1 && objets(m, Items.RAW_IRON) == 0, "le lingot"); h.assertTrue(objets(m, Items.OAK_PLANKS) == 1, "la planche"); }).thenSucceed();
    }
    @GameTest(template = "grand", batch = "lecons6", timeoutTicks = 500) public static void la_petite_mine_de_la_scene_remplit_son_coffre(GameTestHelper h) {
        Monde m = tout(h, "petite-mine"); for (int i = 0; i < 4; i++) m.etape(i); BlockPos r = B.north(); h.startSequence().thenWaitUntil(() -> h.assertTrue(h.getBlockState(r).isAir(), "la roche tient")).thenExecute(() -> h.setBlock(r, Blocks.COPPER_ORE)).thenWaitUntil(() -> h.assertTrue(m.dans("coffre") >= 2, "le coffre : " + m.dans("coffre"))).thenSucceed();
    }
    @GameTest(template = "grand", batch = "lecons6", timeoutTicks = 500) public static void la_trieuse_de_la_scene_envoie_le_pave_de_cote(GameTestHelper h) {
        Monde m = tout(h, "trier"); for (int i = 0; i < 3; i++) m.etape(i); BlockPos r = B.north(); h.startSequence().thenExecuteAfter(6, () -> { FAIT.get("trier 2").accept(m); h.setBlock(r, Blocks.STONE); }).thenWaitUntil(() -> h.assertTrue(m.dans("coffre2") == 1 && m.dans("coffre") == 0, "de côté : " + m.dans("coffre2") + ", droit : " + m.dans("coffre"))).thenExecute(() -> h.setBlock(r, Blocks.COPPER_ORE)).thenWaitUntil(() -> h.assertTrue(m.dans("coffre") >= 1 && m.dans("coffre2") == 1, "tout droit : " + m.dans("coffre"))).thenSucceed();
    }
    @GameTest(template = "grand", batch = "lecons6", timeoutTicks = 200) public static void la_porte_de_la_scene_s_ouvre_quand_on_passe(GameTestHelper h) {
        Monde m = tout(h, "porte-seule"); for (int i = 0; i < 3; i++) m.etape(i); BlockPos d = B.north(); boolean[] vu = {false};
        h.startSequence().thenExecuteAfter(12, () -> h.spawnWithNoFreeWill(net.minecraft.world.entity.EntityType.PIG, B.south())).thenExecuteFor(40, () -> vu[0] |= h.getBlockState(d).getValue(DoorBlock.OPEN)).thenExecute(() -> h.assertTrue(vu[0], "la porte n'a pas bougé")).thenSucceed();
    }
}
