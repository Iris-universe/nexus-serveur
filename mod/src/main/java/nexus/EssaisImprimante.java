package nexus;

import java.util.*;
import net.minecraft.core.*;
import net.minecraft.gametest.framework.*;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.*;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.*;
import net.neoforged.neoforge.gametest.*;

/** Les vérifications de l'imprimante : ce qui est monté décide, le filament et le courant comptent, la même tête marche sur un tuyau. */
@GameTestHolder("nexus")
@PrefixGameTestTemplate(false)
public class EssaisImprimante {
    private static final BlockPos P = new BlockPos(2, 1, 2); private static final int NORD = Rot.de(Direction.NORTH), ROUGE = 0xE25C3E;
    private static ServerPlayer joueur(GameTestHelper h) { ServerPlayer j = h.makeMockServerPlayerInLevel(); j.setGameMode(GameType.SURVIVAL); j.getInventory().clearContent(); Vec3 v = h.absoluteVec(Vec3.atBottomCenterOf(P.north())); j.setPos(v.x, v.y, v.z); return j; }
    private static void partir(ServerPlayer j) { j.server.getPlayerList().remove(j); }
    private static CustomData filament(int teinte, int g) { CompoundTag t = new CompoundTag(), r = new CompoundTag(); r.putInt("teinte", teinte); r.putInt("g", g); t.put("r", r); return CustomData.of(t); }
    private static Posee monter(GameTestHelper h, CadreBE c, String id, CustomData d) { var b = Catalogue.bion(id); for (var l : Montage.places(c.poses(), b)) { Pose p = Montage.monter(b, l, 0); if (p != null && Montage.libre(c.poses(), p) && c.ajouter(p, d)) return c.trouver(p); } throw new GameTestAssertException(id + " ne se monte pas"); }
    private static Posee monter(GameTestHelper h, CadreBE c, String id) { return monter(h, c, id, CustomData.EMPTY); }
    private static CadreBE chassis(GameTestHelper h) { h.setBlock(P, Registre.CADRE.get()); CadreBE c = h.getBlockEntity(P); h.assertTrue(c.ajouter(new Pose("essai:chassis-384", 20, 0, 20, NORD)), "châssis"); return c; }
    private static Imprimante.Bloc hote(GameTestHelper h, Posee t) { return new Imprimante.Bloc(h.getLevel(), h.absolutePos(P), t.pose); }
    private static CompoundTag imp(Posee t) { return t.reglage.getCompound("imp"); }
    private static void presque(Posee t, int reste) { CompoundTag i = imp(t); i.putInt("fait", i.getInt("duree") - reste); }
    private static Posee sortie(CadreBE c, String id) { for (Posee p : c.poses()) if (p.pose.id().equals(id)) return p; return null; }

    @GameTest(template = "vide", batch = "imprime1", timeoutTicks = 300) public static void une_imprimante_se_monte_et_imprime(GameTestHelper h) {
        var l = h.getLevel(); ServerPlayer j = joueur(h); CadreBE c = chassis(h); Posee plateau = monter(h, c, "essai:plateau-256"), portique = monter(h, c, "essai:portique-352"), t = monter(h, c, "essai:tete"); var u = hote(h, t); String plaque = "essai:plaque-128";
        h.assertTrue(("" + Imprimante.lancer(j, u, plaque, 0)).contains("bobine"), "sans bobine"); Posee b = monter(h, c, "essai:bobine", filament(ROUGE, 120)); h.assertTrue(("" + Imprimante.lancer(j, u, plaque, 0)).contains("courant"), "sans courant");
        h.assertTrue(c.ajouter(new Pose("essai:secteur", 26, 24, 20, NORD)), "secteur"); BlockPos g = h.absolutePos(new BlockPos(0, 1, 0)); h.setBlock(new BlockPos(0, 1, 0), Registre.ELEC.get(Courant.Genre.GENERATEUR).get()); Courant k = Courant.de(l); k.poser(g, Courant.Genre.GENERATEUR); k.remplir(l, g, 400_000);
        h.runAfterDelay(3, () -> { h.assertTrue(k.relier(g, h.absolutePos(P)) == null, "câble"); });
        h.runAfterDelay(6, () -> {
            h.assertTrue(k.noeud(g).circuit.demande == 0, "au repos, elle prend " + k.noeud(g).circuit.demande + " W"); h.assertTrue(("" + Imprimante.lancer(j, u, "essai:secteur", 0)).contains("Choisis"), "un bion secteur ne s'imprime pas"); h.assertTrue(("" + Imprimante.lancer(j, u, "essai:bion-64", 0)).contains("filament"), "195 g avec 120");
            String non = Imprimante.lancer(j, u, plaque, 0); h.assertTrue(non == null, "refus : " + non); h.assertTrue(b.reglage.getInt("g") == 70 && imp(t).getInt("duree") == 580 && portique.reglage.getBoolean("bouge"), "départ : " + b.reglage + imp(t)); h.assertTrue(("" + Imprimante.lancer(j, u, plaque, 0)).contains("déjà"), "deux à la fois"); });
        h.runAfterDelay(12, () -> { h.assertTrue(k.noeud(g).circuit.demande == 120, "au travail : " + k.noeud(g).circuit.demande + " W"); k.couper(g, h.absolutePos(P)); });
        int[] f = {0}; h.runAfterDelay(40, () -> { h.assertTrue(imp(t).getLong("t") < 0 && imp(t).getString("mot").contains("courant"), "sans courant elle continue"); f[0] = imp(t).getInt("fait"); h.assertTrue(f[0] > 0 && f[0] < 40, "avancée " + f[0]); });
        h.runAfterDelay(70, () -> { h.assertTrue(imp(t).getInt("fait") == f[0], "elle avance à l'arrêt"); k.relier(g, h.absolutePos(P)); });
        h.runAfterDelay(100, () -> { h.assertTrue(imp(t).getLong("t") >= 0, "elle ne reprend pas : " + imp(t)); presque(t, 40); var n = c.saveWithoutMetadata(l.registryAccess()); CadreBE d = new CadreBE(P, c.getBlockState()); d.loadWithComponents(n, l.registryAccess()); h.assertTrue(Imprimante.occupe(d.poses()), "oubliée à la sauvegarde"); });
        h.runAfterDelay(175, () -> {
            Posee s = sortie(c, plaque); h.assertTrue(s != null && s.reglage.getInt("teinte") == ROUGE && s.pose.mmMax(Direction.Axis.Y) - s.pose.mm(Direction.Axis.Y) == 3 && s.pose.mm(Direction.Axis.Y) == plateau.pose.mmMax(Direction.Axis.Y), "sortie : " + s + imp(t)); h.assertTrue(imp(t).isEmpty() && !portique.reglage.contains("bouge") && k.noeud(g).circuit.demande == 0, "pas rendue au repos"); h.assertTrue(("" + Imprimante.lancer(j, u, plaque, 0)).contains("déjà quelque chose"), "par-dessus la pièce");
            ItemStack o = c.retirer(s); h.assertTrue(Imprimante.teinte(Paquet.de(o).copyTag().getCompound("r")) == ROUGE, "la couleur est perdue en main"); String non = Imprimante.lancer(j, u, "essai:demi-frame", 0); h.assertTrue(non == null && b.reglage.getInt("g") == 24, "la deuxième : " + non); });
        h.runAfterDelay(180, () -> { var tout = c.retirerSeule(plateau); h.assertFalse(tout.isEmpty(), "plateau"); });
        h.runAfterDelay(205, () -> { h.assertTrue(imp(t).getString("mot").contains("plateau"), "sans plateau : " + imp(t)); Imprimante.arreter(u); h.assertTrue(b.reglage.getInt("g") > 60 && b.reglage.getInt("g") <= 70 && imp(t).isEmpty(), "filament rendu : " + b.reglage); partir(j); h.succeed(); });
    }
    @GameTest(template = "vide", batch = "imprime2", timeoutTicks = 200) public static void la_coque_dun_plan_devient_le_bion_de_sa_couleur(GameTestHelper h) {
        ServerPlayer j = joueur(h); CadreBE c = chassis(h); monter(h, c, "essai:plateau-256"); monter(h, c, "essai:portique-352"); Posee t = monter(h, c, "essai:tete"); monter(h, c, "essai:bobine", filament(ROUGE, 200)); var u = hote(h, t); Plan p = Plan.neuf(48); p.nom = "Sonnette"; for (String s : List.of("xiao_s3", "aimant")) p.ajouter(s);
        // 120 W : trop pour une batterie, il faut le câble
        c.ajouter(new Pose("face_batterie", 28, 24, 28, Rot.de(Direction.UP))); h.assertTrue(("" + Imprimante.lancer(j, u, "essai:demi-frame", 0)).contains("courant"), "une batterie suffit au portique"); c.ajouter(new Pose("essai:secteur", 26, 24, 20, NORD));
        BlockPos g = h.absolutePos(new BlockPos(0, 1, 0)); h.setBlock(new BlockPos(0, 1, 0), Registre.ELEC.get(Courant.Genre.GENERATEUR).get()); Courant k = Courant.de(h.getLevel()); k.poser(g, Courant.Genre.GENERATEUR); k.remplir(h.getLevel(), g, 400_000); j.getInventory().setItem(3, Etabli.PlanItem.de(p, p.emballer()));
        h.runAfterDelay(3, () -> k.relier(g, h.absolutePos(P))); h.runAfterDelay(6, () -> { String non = Imprimante.lancer(j, u, "plan:3", 0); h.assertTrue(non == null, "refus : " + non); presque(t, 5); });
        h.runAfterDelay(40, () -> {
            Posee s = null; for (Posee x : c.poses()) if (x.reglage.contains("coque")) s = x; h.assertTrue(s != null && s.pose.bion().nom().equals("Coque : Sonnette"), "pas de coque"); ItemStack o = c.retirer(s); h.assertTrue(Etabli.coqueDe(o).equals(p.forme()), "sa forme"); j.getInventory().add(o); for (String x : List.of("xiao_s3", "aimant")) j.getInventory().add(new ItemStack(Registre.PIECES.get(x).get()));
            String non = Etabli.fabriquer(j, p, 1); h.assertTrue(non == null, "fabriquer : " + non); Plan fini = null; for (ItemStack x : j.getInventory().items) if (x.is(Registre.PIECE.get())) { var d = Univers.connue(x.get(Registre.ID_PIECE.get())); fini = Plan.lire(d.brut().getAsJsonObject("plan")); }
            h.assertTrue(fini != null && fini.composants.size() == 2 && fini.couleurs[0] == ROUGE && Etabli.compter(j, Registre.PIECES.get("xiao_s3").get()) == 0, "le bion n'a pas sa coque"); h.assertTrue(("" + Etabli.fabriquer(j, p, 1)).contains("manque"), "une coque sert deux fois"); partir(j); h.succeed(); });
    }
    /** Son exemple : une imprimante qui se déplace sur un tuyau. La même tête, la même bobine, une batterie ; aucune ligne à elle. */
    @GameTest(template = "vide", batch = "imprime3", timeoutTicks = 200) public static void une_imprimante_sur_un_tuyau(GameTestHelper h) {
        var l = h.getLevel(); ServerPlayer j = joueur(h); for (int x = 0; x < 5; x++) h.setBlock(new BlockPos(x, 2, 2), Registre.TUYAU.get()); for (int x = 0; x < 5; x++) { var s = h.getBlockState(new BlockPos(x, 2, 2)); for (Direction d : List.of(Direction.EAST, Direction.WEST)) if (x + d.getStepX() >= 0 && x + d.getStepX() < 5) s = s.setValue(TuyauBlock.COTES.get(d), TuyauBlock.Lien.RELIE); h.setBlock(new BlockPos(x, 2, 2), s); }
        CompoundTag d = new CompoundTag(); var dedans = new net.minecraft.nbt.ListTag(); Posee bob = new Posee(new Pose("essai:bobine", 6, 1, 1, Rot.de(Direction.EAST))); bob.reglage.putInt("teinte", ROUGE); bob.reglage.putInt("g", 200); for (Posee p : List.of(new Posee(new Pose("essai:tete", 2, 0, 2, NORD)), bob, new Posee(new Pose("face_batterie", 0, 0, 0, Rot.de(Direction.WEST))))) dedans.add(p.ecrire()); d.put("dedans", dedans);
        ItemStack s = CadreBE.objet("cubion"); s.set(Registre.DONNEES.get(), CustomData.of(d)); BlockPos p = h.absolutePos(new BlockPos(2, 2, 2)); h.assertTrue(CubionTuyau.poser(l, p, j, s) == net.minecraft.world.InteractionResult.CONSUME, "ne se pose pas sur le tuyau"); CubionTuyau e = l.getEntitiesOfClass(CubionTuyau.class, new AABB(p)).get(0); Posee t = null; for (Posee x : e.contenu()) if (x.pose.id().equals("essai:tete")) t = x; h.assertTrue(t != null && e.contenu().size() == 3, "contenu"); var u = new Imprimante.Roulant(e, t.pose); String plaque = "essai:plaque-64";
        h.assertTrue(("" + Imprimante.lancer(j, u, plaque, 0)).contains("faces tuyau"), "sans ses faces"); e.garnir(1, 2); h.assertTrue(("" + Imprimante.lancer(j, u, plaque, 0)).contains("plateau"), "sans plateau"); h.setBlock(P, Registre.CADRE.get()); CadreBE c = h.getBlockEntity(P); c.ajouter(new Pose("essai:plateau-256", 24, 0, 24, NORD));
        String non = Imprimante.lancer(j, u, plaque, 0); h.assertTrue(non == null, "refus : " + non); e.ordre(j, 'a'); h.assertTrue(e.marche() == 0, "il part pendant qu'il imprime"); CompoundTag n = new CompoundTag(); e.save(n); h.assertTrue(n.toString().contains("imp:"), "oubliée à la sauvegarde");
        Posee a = u.posee(); presque(a, 5); u.redire();
        h.runAfterDelay(45, () -> { Posee x = sortie(c, plaque); h.assertTrue(x != null && x.reglage.getInt("teinte") == ROUGE, "rien sous le tuyau : " + u.posee().reglage); e.ordre(j, 'a'); h.assertTrue(e.marche() == 1, "il ne repart pas"); int g = 0; for (Posee y : e.contenu()) if (y.pose.id().equals("essai:bobine")) g = y.reglage.getInt("g"); h.assertTrue(g == 162, "filament : " + g); e.discard(); partir(j); h.succeed(); });
    }
}
