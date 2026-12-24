package nexus;

import java.util.*;
import net.minecraft.core.*;
import net.minecraft.gametest.framework.*;
import net.minecraft.nbt.*;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.*;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.*;

/** La tenue : on clipse, on reprend, on enfile ; chaque bion prend son courant et dit ce qui lui manque ; l'énergie revient dans les accus. */
@GameTestHolder("nexus")
@PrefixGameTestTemplate(false)
public class EssaisTenue {
    private static final int NORD = Rot.de(Direction.NORTH); private static final BlockPos A = new BlockPos(2, 2, 2);
    private static Pose p(String id, int x, int y, int z) { return new Pose("essai:" + id, x, y, z, NORD); }
    private static Posee o(String id, int x, int y, int z, int J) { CompoundTag r = new CompoundTag(); if (J >= 0) r.putInt("J", J); return new Posee(p(id, x, y, z), r); }
    private static ItemStack veste(Posee... l) { ItemStack s = CadreBE.objet("essai:tenue-veste"); ListTag t = new ListTag(); for (Posee x : l) t.add(x.ecrire()); CompoundTag c = new CompoundTag(); c.put("dedans", t); s.set(Registre.DONNEES.get(), CustomData.of(c)); return s; }
    private static ServerPlayer joueur(GameTestHelper h) { ServerPlayer j = h.makeMockServerPlayerInLevel(); j.setGameMode(GameType.SURVIVAL); j.getInventory().clearContent(); Vec3 v = h.absoluteVec(Vec3.atBottomCenterOf(A)); j.setPos(v.x, v.y, v.z); return j; }
    private static Tenue.Porteur porte(ServerPlayer j, ItemStack s) { j.setItemSlot(EquipmentSlot.CHEST, s); return Tenue.relire(j); }
    private static Tenue.Mod la(Tenue.Porteur p, String id) { return p.mods.stream().filter(m -> m.p.pose.id().equals("essai:" + id)).findFirst().orElseThrow(() -> new GameTestAssertException("pas de " + id)); }
    private static void fin(GameTestHelper h, ServerPlayer j) { j.server.getPlayerList().remove(j); h.succeed(); }

    @GameTest(template = "vide") public static void on_clipse_on_reprend_on_enfile(GameTestHelper h) {
        h.setBlock(A, Registre.CADRE.get()); CadreBE b = h.getBlockEntity(A); Pose v = p("tenue-veste", 0, 0, 18); h.assertTrue(b.ajouter(v), "la veste"); Posee veste = b.trouver(v);
        // viser le tissu, devant : le bion se place sur le connecteur, la face seulement sur ceux de 64
        var c = Connecteur.viser(h.absolutePos(A), veste, new double[]{360, 280, 368}, Direction.NORTH, false, Catalogue.bion("essai:chauffant"), new CompoundTag(), NORD, false); h.assertTrue(c != null && c.pose().equals(p("chauffant", 21, 15, 19)), "clip : " + (c == null ? "rien" : c.pose())); h.assertTrue(b.ajouter(c.pose()), "le chauffant");
        var f = Connecteur.viser(h.absolutePos(A), veste, new double[]{515, 430, 368}, Direction.NORTH, false, Catalogue.bion("essai:face-bouclier"), new CompoundTag(), NORD, false); h.assertTrue(f != null && b.ajouter(f.pose()), "la face"); h.assertTrue(Connecteur.viser(h.absolutePos(A), veste, new double[]{368, 432, 368}, Direction.NORTH, false, Catalogue.bion("essai:face-bouclier"), new CompoundTag(), NORD, false) == null, "une face sur un connecteur de 28");
        h.assertTrue(b.vise(new Vec3(.36, .27, .36), true) == veste, "le tissu ne se vise pas"); h.assertTrue(b.vise(new Vec3(.05, .27, .05), true) == null, "sa boîte vide se vise"); h.assertTrue(b.relies(b.trouver(c.pose())).size() == 3, "posée, elle ne relie pas ses bions");
        ServerPlayer g = joueur(h); CadreBlock.decrocher(g, h.absolutePos(A), c.pose()); h.assertTrue(b.poses().size() == 2, "clic gauche sur un bion : lui seul"); b.ajouter(c.pose()); CadreBlock.decrocher(g, h.absolutePos(A), v); h.assertTrue(b.vide() && Paquet.contenu(Paquet.de(g.getInventory().getItem(1))).size() == 2, "clic gauche sur la veste : ses bions restent en l'air"); g.server.getPlayerList().remove(g); h.setBlock(A, Registre.CADRE.get()); CadreBE b2 = h.getBlockEntity(A); b2.ajouter(v); b2.ajouter(c.pose()); b2.ajouter(f.pose()); Posee encore = b2.trouver(v);
        ItemStack s = b2.retirer(encore); h.assertTrue(b2.vide() && Paquet.contenu(Paquet.de(s)).size() == 2, "elle part sans ses bions"); ServerPlayer j = joueur(h); ItemStack cuir = new ItemStack(Items.LEATHER_CHESTPLATE); j.setItemSlot(EquipmentSlot.CHEST, cuir); j.setItemInHand(InteractionHand.MAIN_HAND, s);
        h.assertTrue(s.canEquip(EquipmentSlot.CHEST, j) && !s.canEquip(EquipmentSlot.HEAD, j) && j.getEquipmentSlotForItem(s) == EquipmentSlot.CHEST, "sa case"); var r = s.getItem().use(h.getLevel(), j, InteractionHand.MAIN_HAND); h.assertTrue(r.getObject().is(Items.LEATHER_CHESTPLATE), "l'échange"); var e = Tenue.relire(j); h.assertTrue(e != null && e.mods.size() == 2, "portée : " + e); fin(h, j);
    }
    @GameTest(template = "vide") public static void chacun_dit_ce_qui_lui_manque(GameTestHelper h) {
        ServerPlayer j = joueur(h); var p = porte(j, veste(o("batterie", 20, 5, 19, 100_000), o("chauffant", 21, 15, 19, -1), o("lampe", 39, 25, 19, -1))); Tenue.servir(p, -15, 0);
        h.assertTrue(la(p, "lampe").vif && la(p, "chauffant").non.contains("cerveau") && p.confort == 0, "sans cerveau : " + la(p, "chauffant").non); h.assertTrue(Math.abs(p.joules() - 99_995) < .01, "10 W une demi-seconde : " + p.joules());
        p = porte(j, veste(o("batterie", 20, 5, 19, 100_000), o("cerveau-pi", 28, 5, 41, -1), o("chauffant", 21, 15, 19, -1))); Tenue.servir(p, -15, 0); h.assertTrue(la(p, "chauffant").non.contains("12 V"), "sans 12 V : " + la(p, "chauffant").non);
        p = porte(j, veste(o("batterie", 20, 5, 19, 100_000), o("cerveau-pi", 28, 5, 41, -1), o("bion-12v", 39, 15, 19, -1), o("chauffant", 21, 15, 19, -1))); double[] w = Tenue.servir(p, -15, 0); h.assertTrue(la(p, "chauffant").vif && p.confort == 1 && Math.abs(w[0] - 22) < .01, "au chaud : " + w[0] + " W, " + p.confort);
        w = Tenue.servir(p, 5, 0); h.assertTrue(Math.abs(w[0] - (3 + 1 + 3.6)) < .01, "à 5 °C il chauffe moins : " + w[0]); w = Tenue.servir(p, 20, 0); h.assertTrue(w[0] == 3 && la(p, "chauffant").non.equals("En veille") && p.confort < 0, "à 20 °C il veille : " + w[0]);
        p = porte(j, veste(o("batterie", 20, 5, 19, 1), o("cerveau-pi", 28, 5, 41, -1))); Tenue.servir(p, 20, 0); h.assertTrue(!la(p, "cerveau-pi").vif, "il marche sur un joule"); fin(h, j);
    }
    @GameTest(template = "vide") public static void le_soleil_remplit_et_le_froid_freine(GameTestHelper h) {
        ServerPlayer j = joueur(h); var p = porte(j, veste(o("batterie", 20, 5, 19, 1000), o("face-solaire", 28, 23, 22, -1))); double[] w = Tenue.servir(p, 20, 1); h.assertTrue(w[1] == 2.5 && Math.abs(p.joules() - 1001.25) < .01, "debout, la moitié de 5 W : " + p.joules());
        p = porte(j, veste(o("batterie", 20, 5, 19, 100_000), o("supercondo", 38, 5, 21, 0))); Tenue.servir(p, 20, 0); h.assertTrue(la(p, "supercondo").J > 50 && Math.abs(p.joules() - 100_000) < .01, "le condensateur se remplit sur la batterie, sans rien inventer : " + p.joules()); fin(h, j);
    }
    @GameTest(template = "vide") public static void l_energie_revient_dans_les_accus(GameTestHelper h) {
        ServerPlayer j = joueur(h); ItemStack s = veste(o("batterie", 20, 5, 19, 100_000), o("lampe", 39, 25, 19, -1)); var p = porte(j, s); for (int i = 0; i < 200; i++) Tenue.servir(p, 20, 0); Tenue.ranger(j); int n = Paquet.contenu(Paquet.de(s)).get(0).reglage.getInt("J"); h.assertTrue(n == 99_000, "dans l'objet : " + n);
        Tenue.geste(j, new Tenue.Geste(1, 1, 1)); h.assertTrue(!la(Tenue.relire(j), "lampe").veut && Paquet.contenu(Paquet.de(s)).get(1).reglage.getBoolean("eteint"), "le clic n'arrête pas la lampe"); p = Tenue.relire(j); double avant = p.joules(); Tenue.servir(p, 20, 0); h.assertTrue(p.joules() == avant, "arrêtée, elle consomme");
        j.setItemSlot(EquipmentSlot.CHEST, ItemStack.EMPTY); h.assertTrue(Tenue.relire(j) == null && Tenue.de(j) == null, "enlevée, elle tourne encore"); fin(h, j);
    }
    /** Un joueur qui arrive ne craint rien pendant trois secondes : on les attend. */
    @GameTest(template = "vide", timeoutTicks = 200) public static void le_bouclier_et_le_froid_protegent(GameTestHelper h) {
        ServerPlayer j = joueur(h); h.runAfterDelay(70, () -> bruler(h, j));
    }
    private static void bruler(GameTestHelper h, ServerPlayer j) {
        var src = h.getLevel().damageSources(); j.setHealth(20); j.clearFire(); var p = porte(j, veste(o("face-bouclier", 28, 23, 22, -1))); Tenue.servir(p, 20, 0); float v = j.getHealth(); j.invulnerableTime = 0; j.hurt(src.hotFloor(), 1); h.assertTrue(j.getHealth() == v, "le magma brûle à travers le bouclier");
        j.invulnerableTime = 0; j.hurt(src.onFire(), 5); float perdu = v - j.getHealth(); h.assertTrue(Math.abs(perdu - 3) < .01, "le feu : " + perdu); j.setItemSlot(EquipmentSlot.CHEST, ItemStack.EMPTY); Tenue.relire(j); j.setHealth(20); j.invulnerableTime = 0; j.hurt(src.onFire(), 5); h.assertTrue(Math.abs(20 - j.getHealth() - 5) < .01, "sans tenue : " + j.getHealth()); fin(h, j);
    }
    @GameTest(template = "vide") public static void la_tenue_toute_prete_marche(GameTestHelper h) {
        Ensemble e = Ensembles.tous().get("essai:tenue-complete").ensemble(); BlockPos q = new BlockPos(0, 1, 1); h.assertTrue(e.poser(h.getLevel(), h.absolutePos(q), x -> {}), "pas la place"); ServerPlayer j = joueur(h); EquipmentSlot[] c = {EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.HEAD};
        for (int i = 0; i < 3; i++) { CadreBE b = h.getBlockEntity(q.east(i)); int n = b.poses().size(); Posee v = b.poses().stream().filter(x -> x.pose.cage()).findFirst().orElseThrow(); ItemStack s = b.retirer(v); h.assertTrue(b.vide(), "il en reste " + b.poses().size() + " sur " + n + " : " + b.poses().stream().map(x -> x.pose.toString()).toList()); j.setItemSlot(c[i], s); }
        var p = Tenue.relire(j); for (int t : new int[]{-20, 55}) { Tenue.servir(p, t, 0); Tenue.servir(p, t, 0); h.assertTrue(p.confort > (t < 0 ? .8 : .4), t + " °C : " + p.confort + " " + p.mods.stream().filter(m -> !m.non.isEmpty()).map(m -> m.p.pose.id() + "=" + m.non).toList()); } h.assertTrue(p.a(Tenue.Genre.VISIERE) && p.a(Tenue.Genre.THERMIQUE) && p.a(Tenue.Genre.LAMPE) && p.a(Tenue.Genre.CAP) && p.a(Tenue.Genre.GPS), "la visière"); fin(h, j);
    }
    @GameTest(template = "vide") public static void un_saut_de_plus_se_paie(GameTestHelper h) {
        ServerPlayer j = joueur(h); var p = porte(j, veste(o("supercondo", 20, 5, 21, 360), o("turbine-saut", 39, 35, 41, -1))); Tenue.servir(p, 20, 0); j.setOnGround(false); h.assertTrue(la(p, "turbine-saut").non.contains("supercondensateurs") && Tenue.elan(j) == 0, "360 J suffisent à sauter");
        p = porte(j, veste(o("supercondo", 20, 5, 21, 360), o("supercondo", 24, 5, 21, 360), o("supercondo", 28, 5, 21, 360), o("turbine-saut", 39, 35, 41, -1), o("turbine-saut", 21, 35, 41, -1))); Tenue.servir(p, 20, 0); int n = Tenue.elan(j); h.assertTrue(n == 1 && Math.abs(p.joules() - 80) < .01 && j.getDeltaMovement().y > .4, "un seul a de quoi : " + n + ", " + p.joules());
        h.assertTrue(Tenue.elan(j) == 0, "il ressaute tout de suite"); j.setOnGround(true); p.elan = 0; h.assertTrue(Tenue.elan(j) == 0, "depuis le sol"); p = porte(j, veste(o("batterie", 20, 5, 19, 100_000), o("supercondo", 28, 5, 21, 360), o("supercondo", 32, 5, 21, 360), o("turbine-saut", 39, 35, 41, -1))); Tenue.servir(p, 20, 0); j.setHealth(20); j.invulnerableTime = 0; j.causeFallDamage(4, 1, h.getLevel().damageSources().fall()); h.assertTrue(j.getHealth() == 20, "un bloc de trop, amorti : " + j.getHealth()); fin(h, j);
    }
    @GameTest(template = "vide") public static void les_plaques_et_la_ceinture(GameTestHelper h) {
        ServerPlayer j = joueur(h); var p = porte(j, veste(o("batterie", 20, 5, 19, 100_000), o("cerveau-pi", 28, 5, 41, -1), o("bion-radar", 21, 35, 19, -1), o("vibreur", 39, 35, 19, -1), o("plaque-acier", 6, 24, 22, -1), o("plaque-acier", 52, 24, 22, -1))); Tenue.passer(j, false); h.assertTrue(j.getArmorValue() == 4, "armure : " + j.getArmorValue());
        j.setYRot(0); var z = h.spawn(net.minecraft.world.entity.EntityType.ZOMBIE, A.north()); z.setNoAi(true); h.assertTrue(Tenue.derriere(j, p) == z, "derrière lui, rien"); j.setYRot(180); h.assertTrue(Tenue.derriere(j, p) == null, "devant, elle vibre"); j.setItemSlot(EquipmentSlot.CHEST, ItemStack.EMPTY); Tenue.passer(j, false); h.assertTrue(j.getArmorValue() == 0, "enlevée, l'armure reste"); fin(h, j);
    }
    @GameTest(template = "vide") public static void marcher_recharge(GameTestHelper h) {
        ServerPlayer j = joueur(h); ItemStack s = CadreBE.objet("essai:tenue-pantalon"); ListTag t = new ListTag(); for (Posee x : List.of(o("batterie", 10, 34, 1, 1000), new Posee(new Pose("essai:dynamo-genou", 3, 12, 12, Rot.de(Direction.WEST)), new CompoundTag()), new Posee(new Pose("essai:dynamo-genou", 37, 12, 12, Rot.de(Direction.EAST)), new CompoundTag()))) t.add(x.ecrire());
        CompoundTag c = new CompoundTag(); c.put("dedans", t); s.set(Registre.DONNEES.get(), CustomData.of(c)); j.setItemSlot(EquipmentSlot.LEGS, s); var p = Tenue.relire(j); p.marche = 0; double[] w = Tenue.servir(p, 20, 0); h.assertTrue(w[1] == 0 && p.joules() == 1000, "à l'arrêt : " + w[1]); p.marche = 1; w = Tenue.servir(p, 20, 0); h.assertTrue(w[1] == 5 && Math.abs(p.joules() - 1002.5) < .01, "au pas : " + w[1] + " " + p.joules()); fin(h, j);
    }
}
