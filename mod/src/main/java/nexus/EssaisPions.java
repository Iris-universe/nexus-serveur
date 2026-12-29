package nexus;

import java.nio.charset.StandardCharsets;
import java.util.*;
import net.minecraft.gametest.framework.*;
import net.neoforged.neoforge.gametest.*;
import nexus.pions.*;

/** Ce qu'un univers écrit en données : les formules, les règles, une créature. Le vrai trajet (un jeu qui n'a rien) : outils/essai-etranger.py. */
@GameTestHolder("nexus")
@PrefixGameTestTemplate(false)
public class EssaisPions {
    private static void egal(GameTestHelper h, String quoi, double veut, double a) { if (Math.abs(veut - a) > 1e-9) h.fail(quoi + " : " + a + " au lieu de " + veut); }
    private static void refuse(GameTestHelper h, String quoi, Runnable r) { try { r.run(); } catch (RuntimeException e) { return; } h.fail(quoi + " : accepté"); }

    @GameTest(template = "vide") public static void une_formule_calcule_et_refuse_le_reste(GameTestHelper h) {
        var noms = List.of("a", "b"); double[] x = {3, 4};
        for (var e : Map.of("a + b * 2", 11., "(a + b) * 2", 14., "a > b ? 1 : -1", -1., "hypot(a, b)", 5., "borne(b, 0, 2)", 2., "vers(a, b, 0.5)", 3.5, "a == 3 && b != 3", 1., "1 / 0", 0., "angle(270)", -90., "-a", -3.).entrySet()) egal(h, e.getKey(), e.getValue(), Formule.lire(e.getKey(), noms::indexOf).v(x));
        for (String s : List.of("", "a +", "c", "systeme(1)", "a b", "((((a", "sin()", "borne(a)", "(".repeat(200) + "a" + ")".repeat(200), "a+".repeat(3000) + "a")) refuse(h, s.length() > 30 ? s.substring(0, 30) + "…" : s, () -> Formule.lire(s, noms::indexOf)); h.succeed();
    }
    private static byte[] o(String s) { return s.replace('\'', '"').getBytes(StandardCharsets.UTF_8); }
    @GameTest(template = "vide") public static void des_regles_folles_sont_refusees(GameTestHelper h) {
        if (Regles.relire(o("{'pesanteurs':[{'bloc':'x:y[lit=true,power!=0]','hauteur':8}],'rencontres':[{'a':'x:a','b':'x:b'}]}")).vides()) h.fail("règles perdues");
        for (String s : List.of("{'pesanteurs':[{'dimension':'x:a','facteur':-1}]}", "{'pesanteurs':[{'bloc':'x:y','hauteur':5000}]}", "{'ciels':{'x:a':{'genre':'autre'}}}", "{'rencontres':[{'a':'x:a','b':'x:b','plan':1e9}]}", "{'pesanteurs':[{'dimension':'pas un nom','facteur':1}]}", "[1]")) refuse(h, s, () -> Regles.relire(o(s)));
        refuse(h, "trop lourdes", () -> Regles.relire(new byte[Regles.OCTETS + 1])); h.succeed();
    }
    @GameTest(template = "vide") public static void un_ressenti_se_lit_et_reste_dans_ses_limites(GameTestHelper h) {
        Regles r = Regles.relire(o("{'ressentis':[{'effet':'x:calme','force':'niveau / 100 * doux(0, 5, age)','son':{'aigus':'0.6','hauteur':'0.96','echo_ms':150},'image':{'chaleur':'0.4','couleur':'#ffcc88'},'lointains':[{'son':'x:cri','chance':'0.1'}]}]}")); if (r.ressentis.size() != 1 || r.ressentis.get(0).son.size() != 2 || r.ressentis.get(0).image.size() != 1) h.fail("ressenti mal lu");
        for (String s : List.of("{'ressentis':[{}]}", "{'ressentis':[{'effet':'x:a','son':{'volume':'2'}}]}", "{'ressentis':[{'effet':'x:a','image':{'flash':'1'}}]}", "{'ressentis':[{'effet':'x:a','entree':0.1}]}", "{'ressentis':[{'effet':'x:a','son':{'echo_ms':9000}}]}", "{'ressentis':[{'effet':'x:a','image':{'couleur':'rouge'}}]}", "{'ressentis':[{'effet':'x:a','force':'inconnu'}]}")) refuse(h, s, () -> Regles.relire(o(s))); h.succeed();
    }
    @GameTest(template = "vide") public static void une_creature_se_lit_avec_ses_os(GameTestHelper h) {
        String os = "'os':[{'nom':'corps','cubes':[{'o':[0,0,0],'d':[4,4,4],'uv':[0,0]}]},{'nom':'aile_g','parent':'corps'},{'nom':'aile_d','parent':'corps'}]"; Allure a = new Allure(o("{'texture':'x:y'," + os + ",'entrees':{'colere':0},'tour':[['batt','batt + 1']],'anime':{'aile*.rz':'sin(batt) * 30 * colere'}}"));
        if (a.gestes.size() != 2 || a.gestes.get(0).signe() != -a.gestes.get(1).signe() || a.entrees != 1) h.fail("les deux ailes en miroir, une valeur du serveur");
        for (String s : List.of("{'texture':'x:y','os':[{'nom':'a','parent':'b'}]}", "{'texture':'x:y'," + os + ",'anime':{'queue.rx':'1'}}", "{'texture':'x:y'," + os + ",'anime':{'corps.zz':'1'}}", "{'texture':'x:y'," + os + ",'tour':[['age','1']]}", "{'texture':'x:y','os':[{'nom':'a','pivot':[1e9,0,0]}]}")) refuse(h, s, () -> new Allure(o(s))); h.succeed();
    }
    /** Ici, pas d'écran, donc pas l'image des couleurs : le sol des portes vers un autre serveur était noir (0.73 à 0.81). */
    @GameTest(template = "vide") public static void l_herbe_vue_par_une_porte_n_est_pas_noire(GameTestHelper h) {
        var r = h.getLevel().registryAccess().registryOrThrow(net.minecraft.core.registries.Registries.BIOME); for (var b : r) if (Decalque.climat(b, true) == 0 || Decalque.climat(b, false) == 0) h.fail("noir : " + r.getKey(b));
        // relevé dans le jeu d'un joueur : prés, désert, taïga, neige
        for (var e : Map.of("plains", 0x91BD59, "desert", 0xBFB755, "taiga", 0x86B783, "snowy_plains", 0x80B497).entrySet()) { int a = Decalque.climat(r.get(net.minecraft.resources.ResourceLocation.withDefaultNamespace(e.getKey())), true), v = e.getValue(); for (int d = 0; d < 24; d += 8) if (Math.abs((a >> d & 255) - (v >> d & 255)) > 16) h.fail(e.getKey() + " : " + Integer.toHexString(a)); }
        var o = new net.minecraft.nbt.CompoundTag(); Decalque.teintes(h.getLevel(), h.absolutePos(net.minecraft.core.BlockPos.ZERO), 57, o); int[] t = o.getIntArray("teintes"), c = o.getIntArray("climats"); if (t.length == 0 || c.length / Decalque.CLIMATS != t.length / Decalque.TEINTES) h.fail("climats perdus");
        for (int i = 0; i < t.length; i += Decalque.TEINTES) if ((t[i] & 0xFFFFFF) == 0 || (t[i + 1] & 0xFFFFFF) == 0) h.fail("teinte noire"); h.succeed();
    }
}
