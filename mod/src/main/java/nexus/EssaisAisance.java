package nexus;

import java.util.*;
import net.minecraft.gametest.framework.*;
import net.neoforged.neoforge.gametest.*;
import nexus.client.aisance.*;
import static nexus.client.aisance.Profil.*;

/** Le jeu à la mesure du PC : le bon profil, une qualité qui suit sans osciller, des images qui tiennent toujours dans la place prévue. Le vrai PC : outils/banc-pc. */
@GameTestHolder("nexus")
@PrefixGameTestTemplate(false)
public class EssaisAisance {
    @GameTest(template = "vide") public static void chaque_pc_a_son_profil(GameTestHelper h) {
        Map<String, Profil> m = new LinkedHashMap<>(); for (String s : List.of("AMD Radeon Graphics (radeonsi, renoir, ACO, DRM 3.61)", "AMD Radeon(TM) Graphics", "AMD Radeon Vega 8 Graphics", "AMD Radeon 780M", "Intel(R) UHD Graphics 620", "Mesa Intel(R) Iris(R) Xe Graphics", "Intel(R) Arc(TM) Graphics", "llvmpipe (LLVM 17)", "une puce inconnue")) m.put(s, LEGER);
        for (String s : List.of("NVIDIA GeForce GTX 1650/PCIe/SSE2", "AMD Radeon RX 580 Series", "Intel(R) Arc(TM) A770 Graphics", "AMD Radeon RX 5700 XT")) m.put(s, NORMAL); for (String s : List.of("NVIDIA GeForce RTX 4070/PCIe/SSE2", "AMD Radeon RX 6800 XT")) m.put(s, BEAU);
        m.forEach((s, v) -> { Profil a = Profil.deviner(s, 16, 32_000, 4096); if (a != v) h.fail(s + " : " + a + " au lieu de " + v); });
        if (Profil.deviner("NVIDIA GeForce RTX 4070", 16, 7_600, 4096) != LEGER || Profil.deviner("NVIDIA GeForce RTX 4070", 4, 32_000, 4096) != LEGER || Profil.deviner("NVIDIA GeForce RTX 4070", 16, 32_000, 2048) != LEGER) h.fail("peu de mémoire ou de cœurs : léger"); h.succeed();
    }
    @GameTest(template = "vide") public static void la_qualite_baisse_vite_et_remonte_sans_osciller(GameTestHelper h) {
        var r = new Regulateur(); for (int i = 0; i < 200; i++) if (r.seconde(60, 20, 60)) h.fail("60 images sur 60 : rien à changer"); int s = 0; while (r.cran() == 0 && s++ < 30) r.seconde(30, 40, 60); if (s > 5) h.fail("baisse après " + s + " s");
        for (int i = 0; i < 60; i++) r.seconde(20, 60, 60); if (r.cran() != Regulateur.CRANS) h.fail("ne va pas au bout : " + r.cran());
        // une scène qui ne tient qu'au cran 2 : une heure, et presque aucun aller-retour
        r.remettre(); int n = 0; for (int i = 0; i < 3600; i++) if (r.seconde(r.cran() >= 2 ? 60 : 40, 20, 60)) n++; if (n > 20) h.fail(n + " changements en une heure"); if (r.cran() > 2) h.fail("trop bas");
        for (int i = 0; i < 4000; i++) r.seconde(60, 17, 60); if (r.cran() != 0) h.fail("ne remonte pas : " + r.cran());
        r.remettre(); for (int i = 0; i < 100; i++) r.seconde(30, 33, 30); if (r.cran() != 0) h.fail("limité à 30 par le joueur : ce n'est pas ramer"); h.succeed();
    }
    private static long total(List<Reduction.Image> l, Map<String, Integer> p) { long t = 0; for (var i : l) { int n = p.getOrDefault(i.nom(), 0); if (n > 0 && ((i.l() >> n) << n != i.l() || (i.h() >> n) << n != i.h())) return -1; t += (long) (i.l() >> n) * (i.h() >> n); } return t; }
    @GameTest(template = "vide") public static void un_paquet_trop_lourd_se_reduit_toujours(GameTestHelper h) {
        List<Reduction.Image> l = new ArrayList<>(); for (int i = 0; i < 3000; i++) l.add(new Reduction.Image("petite" + i, 16, 16)); for (int i = 0; i < 60; i++) l.add(new Reduction.Image("grande" + i, 4096, 4096)); l.add(new Reduction.Image("film", 512, 512 * 32));
        for (Profil p : Profil.values()) { var plan = Reduction.plan(l, p.image, p.pixels * 1_000_000L); long t = total(l, plan); if (t < 0) h.fail("une image ne se divise pas"); if (t > p.pixels * 1_000_000L) h.fail(p + " : " + t + " points"); if (plan.keySet().stream().anyMatch(k -> k.startsWith("petite"))) h.fail("les petites d'abord ?"); for (var i : l) if (Math.min(i.l(), i.h()) >> plan.getOrDefault(i.nom(), 0) > p.image) h.fail(i.nom() + " trop grande"); }
        if (!Reduction.plan(List.of(new Reduction.Image("a", 16, 16), new Reduction.Image("b", 512, 512)), 512, 24_000_000).isEmpty()) h.fail("un paquet normal reste intact");
        if (!Reduction.plan(List.of(new Reduction.Image("impaire", 1023, 1023)), 512, 1).isEmpty()) h.fail("une image impaire ne se coupe pas en deux"); h.succeed();
    }
    @GameTest(template = "vide") public static void la_note_de_poids_suit_ce_qui_coute(GameTestHelper h) {
        int[][] v = {{Poids.note(20, 50, 0, 8, false), Poids.LEGER}, {Poids.note(300, 186, 0, 8, false), Poids.MOYEN}, {Poids.note(300, 1500, 100_000_000, 16, true), Poids.LOURD}}; for (int i = 0; i < v.length; i++) if (v[i][0] != v[i][1]) h.fail("cas " + i + " : " + Poids.nom(v[i][0]));
        int n = Poids.de(h.getLevel()); if (n < Poids.LEGER || n > Poids.LOURD) h.fail("pas de note pour ce monde"); if (!Poids.nom(99).isEmpty() || !Poids.nom(-1).isEmpty()) h.fail("une note inventée par un serveur"); h.succeed();
    }
}
