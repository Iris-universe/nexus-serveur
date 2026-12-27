package nexus;

import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.*;
import net.minecraft.nbt.*;
import net.minecraft.sounds.*;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.*;
import nexus.client.aisance.Profil;
import nexus.scene.Ouie;
import org.joml.Vector3d;

/** Entendre et voir par les portes (docs/PORTES.md). Entre trois machines : outils/essai-portes.py ; dans un vrai jeu : outils/banc-pc/essai-portes.py. */
@GameTestHolder("nexus")
@PrefixGameTestTemplate(false)
public class EssaisOuie {
    private static final Ouie.Trou T = new Ouie.Trou(new Vector3d(0, 1.5, 0), new Vector3d(1, 0, 0), new Vector3d(0, 1, 0), 1.5, 1.5);

    @GameTest(template = "vide") public static void un_son_passe_la_porte_sans_saut(GameTestHelper h) {
        for (Vector3d s : List.of(new Vector3d(0, 1, 6), new Vector3d(5, 1, 3), new Vector3d(-8, 4, 9), new Vector3d(1, 0, .8))) {
            Ouie.Entendu avant = null; double pas = .02;
            for (double z = -14; z <= 0; z += pas) {
                Vector3d o = new Vector3d(.3, 1.6, z); var e = Ouie.entendre(o, s, T); if (!(e.force() >= 0 && e.force() <= 1 && e.clair() > 0 && e.clair() <= 1 && Double.isFinite(e.x() + e.y() + e.z()))) h.fail("n'importe quoi en " + z);
                double d = new Vector3d(e.x(), e.y(), e.z()).length(); if (Math.abs(d - e.chemin()) > 1e-6 || e.chemin() < o.distance(s) - 1e-6) h.fail("plus court que la ligne droite en " + z);
                if (avant != null) { if (e.force() < avant.force() - 1e-6) h.fail("plus faible en approchant, en " + z); double saut = new Vector3d(e.x() - avant.x(), e.y() - avant.y(), e.z() - avant.z()).length(); if (saut > 1.2 || Math.abs(e.force() - avant.force()) > .02) h.fail("saut de " + saut + " en " + z + " vers " + s); } avant = e;
            }
            // dans l'ouverture : exactement le son d'à côté
            Vector3d o = new Vector3d(.3, 1.6, 0), v = s.sub(o, new Vector3d()); if (Math.abs(avant.force() - 1) > .02 || new Vector3d(avant.x(), avant.y(), avant.z()).distance(v) > .1) h.fail("dans l'ouverture : " + avant + " au lieu de " + v);
        }
        h.succeed();
    }
    @GameTest(template = "vide") public static void discret_de_loin_muet_plus_loin(GameTestHelper h) {
        if (Ouie.force(5) > .35f || Ouie.force(5) < .1f) h.fail("à 5 m : " + Ouie.force(5)); if (Ouie.force(Ouie.LOIN) != 0 || Ouie.force(100) != 0) h.fail("il porte trop loin"); if (Ouie.clair(6) > .15f) h.fail("pas étouffé à 6 m"); h.succeed();
    }
    @GameTest(template = "vide") public static void un_petit_pc_garde_toujours_une_porte(GameTestHelper h) { for (Profil p : Profil.values()) if (p.portes < 1 || p.etages < 1 || p.voix < 4) h.fail(p.toString()); if (Profil.LEGER.portes > Profil.NORMAL.portes || Profil.NORMAL.portes > Profil.BEAU.portes) h.fail("le petit en montre plus que le grand"); h.succeed(); }

    private static CompoundTag dites(GameTestHelper h, Adresse a, long n) { CompoundTag t = Bruits.dire(h.getLevel(), a, n); h.assertTrue(t != null, "micro refusé"); return t; }
    @GameTest(template = "vide") public static void l_autre_machine_raconte_ses_sons_une_seule_fois(GameTestHelper h) {
        var l = h.getLevel(); BlockPos b = h.absolutePos(new BlockPos(1, 2, 1)); l.setBlock(b.below(), Blocks.STONE.defaultBlockState(), 3); Vec3 c = b.getBottomCenter(); Adresse a = Adresse.ici(l, c); long n = dites(h, a, -1).getLong("n");
        l.playSound(null, c.x + 2, c.y, c.z, SoundEvents.COW_AMBIENT, SoundSource.NEUTRAL, 1, 1.1f); l.playSound(null, c.x, c.y, c.z, SoundEvents.MUSIC_DISC_CAT.value(), SoundSource.MUSIC, 1, 1); l.playSound(null, c.x + 60, c.y, c.z, SoundEvents.PIG_AMBIENT, SoundSource.NEUTRAL, 1, 1); l.playSound(null, c.x, c.y, c.z, SoundEvents.RESPAWN_ANCHOR_SET_SPAWN, SoundSource.BLOCKS, 1, 1); l.levelEvent(2001, b, net.minecraft.world.level.block.Block.getId(Blocks.GLASS.defaultBlockState()));
        CompoundTag t = dites(h, a, n); List<String> ids = new ArrayList<>(); for (Tag x : t.getList("bruits", 10)) ids.add(((CompoundTag) x).getString("i")); if (!ids.contains("minecraft:entity.cow.ambient") || !ids.contains("minecraft:block.glass.break")) h.fail("manque : " + ids); for (String s : ids) if (s.contains("music") || s.contains("pig") || s.contains("respawn_anchor")) h.fail("de trop : " + s);
        CompoundTag v = null; for (Tag x : t.getList("bruits", 10)) if (((CompoundTag) x).getString("i").contains("cow")) v = (CompoundTag) x; if (Math.abs(v.getFloat("x") - 2) > .01 || Math.abs(v.getFloat("t") - 1.1f) > .001 || v.getInt("a") < 0) h.fail("mal placé : " + v);
        for (Tag x : dites(h, a, t.getLong("n")).getList("bruits", 10)) if (((CompoundTag) x).getString("i").contains("cow")) h.fail("redit deux fois");
        for (int i = 0; i < 300; i++) l.playSound(null, c.x, c.y, c.z, SoundEvents.COW_AMBIENT, SoundSource.NEUTRAL, 1, 1); if (dites(h, a, 0).getList("bruits", 10).size() > Bruits.GARDES) h.fail("sans limite"); h.succeed();
    }
    @GameTest(template = "grand") public static void ses_portes_se_disent_sans_dire_ou_elles_menent(GameTestHelper h) {
        var l = h.getLevel(); Vec3 c = h.absoluteVec(new Vec3(4.5, 2, 4.5)); Adresse la = Adresse.ici(l, h.absoluteVec(new Vec3(12.5, 2, 12.5))); List<Porte> p = new ArrayList<>(); for (double[] d : new double[][]{{0, 0}, {3, 0}, {0, 4}, {5, 5}, {7, 1}}) p.add(Porte.ouvrir(l, c.add(d[0], 0, d[1]), 0, Acces.TABLETTE, la));
        h.assertTrue(p.stream().noneMatch(Objects::isNull), "une porte refusée"); List<Porte> v = Porte.vues(l, c, null, Porte.DEDANS); h.assertTrue(v.size() == Porte.DEDANS && !v.contains(p.get(0)) && v.get(0) == p.get(1) && v.get(1) == p.get(2), "la plus proche d'abord, jamais celle par où l'on regarde"); p.forEach(Porte::discard); h.succeed();
    }
    @GameTest(template = "grand") public static void une_image_de_porte_ne_fait_rien_passer(GameTestHelper h) {
        var l = h.getLevel(); Vec3 c = h.absoluteVec(new Vec3(5.5, 2, 5.5)); CompoundTag t = new CompoundTag(); t.putString("nom", "Loin§c"); t.putFloat("yaw", Float.NaN); t.putInt("w", 999); t.putInt("h", 999); Porte p = Porte.decor(l, c, t, Adresse.ici(l, c.add(4, 0, 4)), UUID.randomUUID());
        h.assertTrue(p != null && !p.shouldBeSaved() && !p.isPickable() && p.largeur() <= Cadre.MAX && p.hauteur() <= Cadre.MAX && Float.isFinite(p.getYRot()) && p.destination().equals("Loinc"), "mal faite : " + p.largeur() + " " + p.destination());
        var m = h.spawnWithNoFreeWill(net.minecraft.world.entity.EntityType.PIG, new Vec3(5.5, 2, 5.5)); h.runAfterDelay(20, () -> { h.assertTrue(!p.isRemoved() && Math.hypot(m.getX() - c.x, m.getZ() - c.z) < 1, "elle a fait passer quelque chose"); p.discard(); m.discard(); h.succeed(); });
    }
}
