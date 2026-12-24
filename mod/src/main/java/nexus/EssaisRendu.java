package nexus;

import com.google.gson.*;
import java.nio.charset.StandardCharsets;
import net.minecraft.gametest.framework.*;
import net.minecraft.nbt.CompoundTag;
import net.neoforged.neoforge.gametest.*;

/** Le rendu d'un univers : ce qui est relu avant d'arriver chez un joueur. */
@GameTestHolder("nexus")
@PrefixGameTestTemplate(false)
public class EssaisRendu {
    private static final String T = "vec3 rendu(vec3 couleur, vec3 ou, vec3 regard, float loin, float temps) { ";
    private static void oui(GameTestHelper h, String s) { var l = Glsl.lire(s); h.assertTrue(l.non() == null, "refusé à tort : " + l.non() + " | " + s); var m = Glsl.lire(l.texte()); h.assertTrue(m.non() == null && m.texte().equals(l.texte()) && m.cout() == l.cout(), "relu, il change : " + l.texte() + " | " + m.texte()); }
    private static void non(GameTestHelper h, String s, String mot) { var l = Glsl.lire(s); h.assertTrue(l.non() != null && l.non().contains(mot), "« " + mot + " » attendu, pas « " + l.non() + " » | " + s); }

    @GameTest(template = "vide") public static void un_shader_ne_peut_que_changer_une_couleur(GameTestHelper h) {
        oui(h, T + "return couleur; }"); oui(h, T + "return couleur*-1.+ +ou.xzy- -regard/2.5e-3; }"); oui(h, "const float K = 2.0 * 3.0; float f(float x) { return x * K; }\n" + T + "float a = f(loin); if (a > 2. && temps < 3.) { a += 1.; } else a -= f(a); return vec3(a); }");
        oui(h, T + "vec3 c = couleur; for (int i = 0; i < 8; i++) { c += sin(c * float(i)); if (c.x > .5) break; } return c; }"); oui(h, "// été /* ici */\n" + T + "/* rien\n */ return couleur; }");
        non(h, "#version 150\n" + T + "return couleur; }", "signe refusé"); non(h, T + "return texture(nexus_image, ou.xy).rgb; }", "texture"); non(h, T + "return nexus_oeil; }", "mot inconnu"); non(h, T + "return gl_FragCoord.xyz; }", "mot inconnu");
        non(h, T + "float a[900]; return couleur; }", "signe refusé"); non(h, T + "discard; }", "mot inconnu"); non(h, "uniform float x; " + T + "return couleur; }", "seulement des fonctions"); non(h, "void main() {} " + T + "return couleur; }", "seulement des fonctions"); non(h, "float main() { return 1.; } " + T + "return couleur; }", "nom refusé");
        non(h, "float f(float x) { return x; }", "il manque"); non(h, "vec3 rendu(vec3 a) { return a; }", "il faut"); non(h, T + "return couleur;", "« } » attendu"); non(h, T + "return couleur; } }", "seulement des fonctions"); non(h, "", "vide"); non(h, T + "return couleur; } " + "//".repeat(4000), "trop long"); h.succeed();
    }
    @GameTest(template = "vide") public static void un_shader_finit_toujours_et_son_cout_est_borne(GameTestHelper h) {
        non(h, T + "while (true) { } return couleur; }", "inconnue ici"); non(h, T + "for (;;) { } return couleur; }", "« int » attendu"); non(h, T + "for (int i = 0; i < 9999; i++) { } return couleur; }", "écrit en dur"); non(h, T + "for (int i = 0; i < 33; i++) { } return couleur; }", "tours"); non(h, T + "int n = 3; for (int i = 0; i < n; i++) { } return couleur; }", "écrit en dur");
        for (String s : new String[]{"i = 0;", "i -= 1;", "--i;", "i--;", "int i = 0;", "for (int i = 0; i < 2; i++) { }"}) non(h, T + "for (int i = 0; i < 4; i++) { " + s + " } return couleur; }", "compt");
        non(h, "float f(float x) { return f(x); } " + T + "return couleur; }", "inconnue ici"); non(h, "float f(float x) { return g(x); } float g(float x) { return f(x); } " + T + "return couleur; }", "inconnue ici");
        non(h, T + "vec3 c = couleur; for (int i = 0; i < 32; i++) { for (int j = 0; j < 32; j++) { c += c; } } return c; }", "coûte trop");
        // des fonctions qui s'appellent deux fois chacune : le coût double à chaque étage
        StringBuilder b = new StringBuilder("float f0(float x) { return sin(x); } "); for (int i = 1; i < 20; i++) b.append("float f" + i + "(float x) { return f" + (i - 1) + "(x) + f" + (i - 1) + "(x); } "); non(h, b + T + "return vec3(f19(loin)); }", "coûte trop");
        h.assertTrue(Glsl.lire(T + "vec3 c = couleur; for (int i = 0; i < 10; i++) { c += c; } return c; }").cout() == 31, "mauvais compte"); h.succeed();
    }
    @GameTest(template = "vide") public static void un_rendu_venu_d_ailleurs_est_relu(GameTestHelper h) {
        byte[] ici = Rendus.de("minecraft:overworld"); JsonObject o = Rendus.relire(ici); h.assertTrue(o != null && o.has("glsl") && o.getAsJsonObject("ciel").get("haut").getAsString().equals("#102030") && o.toString().equals(new String(ici, StandardCharsets.UTF_8)), "le rendu d'ici : " + o);
        o.addProperty("glsl", T + "while (true) { } }"); o.addProperty("intrus", "x"); JsonObject r = Rendus.relire(o.toString().getBytes(StandardCharsets.UTF_8)); h.assertTrue(r != null && !r.has("glsl") && !r.has("intrus") && r.has("brouillard"), "un mauvais shader tombe seul : " + r);
        for (String s : new String[]{"", "[]", "{", "{\"ciel\":{\"haut\":\"rouge\"}}", "{\"ciel\":{\"haut\":\"#000000\",\"etoiles\":1e9}}", "{\"brouillard\":{\"couleur\":\"#000000\",\"debut\":9,\"fin\":3}}", "{\"lumiere\":{\"minimum\":\"NaN\"}}", "{\"ciel\":4}"}) h.assertTrue(Rendus.relire(s.getBytes(StandardCharsets.UTF_8)) == null, "accepté : " + s);
        h.assertTrue(Rendus.relire(new byte[Rendus.CORPS_MAX + 1]) == null, "trop lourd"); h.succeed();
    }
    @GameTest(template = "vide") public static void le_ciel_du_mod_est_relu_lui_aussi(GameTestHelper h) {
        JsonObject o = Rendus.un(Ciel.defaut(), null), v = Rendus.relire(o.toString().getBytes(StandardCharsets.UTF_8)); h.assertTrue(o.equals(v), "relu, il change"); h.assertTrue(o.getAsJsonObject("ciel").has("heures") && o.getAsJsonObject("variantes").size() == 2, "il manque un ciel : " + o.getAsJsonObject("variantes").keySet()); int n = o.toString().getBytes(StandardCharsets.UTF_8).length; h.assertTrue(n < Rendus.CORPS_MAX * 3 / 4, "bientôt trop lourd : " + n);
        String tete = "{\"ciel\":{\"haut\":\"#000000\",\"heures\":{\"jour\":{\"haut\":\"#000000\",\"horizon\":\"#000000\",\"bas\":\"#000000\"},\"nuit\":{\"haut\":\"#000000\",\"horizon\":\"#000000\",\"bas\":\"#000000\"}}"; h.assertTrue(Rendus.relire((tete + "}}").getBytes(StandardCharsets.UTF_8)) != null, "le plus simple est refusé");
        for (String s : new String[]{",\"liens\":9999", ",\"trame\":{\"couleur\":\"#ffffff\",\"maille\":9}", ",\"silhouettes\":[{\"forme\":\"rien\",\"ou\":[0,0,0]}]", ",\"formes\":{\"a\":[[0,0,0,0,1,1,\"#ffffff\"]]}", ",\"formes\":{\"a\":[]}", ",\"tuyaux\":[{\"de\":[0,0],\"a\":[1,1,1],\"couleur\":\"#ffffff\"}]", ",\"tuyaux\":[{\"de\":[0,0,1e9],\"a\":[1,1,1],\"couleur\":\"#ffffff\"}]", ",\"ambiance\":{\"sons\":[{\"id\":\"PAS BON\"}]}", ",\"voile\":[\"#ffffff\"]"}) h.assertTrue(Rendus.relire((tete + s + "}}").getBytes(StandardCharsets.UTF_8)) == null, "accepté : " + s); h.succeed();
    }
    @GameTest(template = "vide") public static void le_shader_d_une_piece_voyage_avec_elle(GameTestHelper h) {
        var d = Univers.connue("essai:balise"); h.assertTrue(d.brut().has("glsl") && new String(d.boites(), StandardCharsets.UTF_8).contains("glsl"), "la balise n'a pas son shader"); CompoundTag b = new CompoundTag(), defs = new CompoundTag(); b.putString("x", "essai:balise"); Voyage.emballer(b, defs);
        var la = Univers.def("loin:balise", JsonParser.parseString(defs.getString("essai:balise")).getAsJsonObject()); h.assertTrue(la.empreinte().equals(d.empreinte()), "il a changé en route");
        JsonObject faux = JsonParser.parseString(defs.getString("essai:balise")).getAsJsonObject(); faux.addProperty("glsl", T + "for (;;) { } }"); var x = Univers.def("loin:balise", faux); h.assertTrue(!x.brut().has("glsl") && !new String(x.boites(), StandardCharsets.UTF_8).contains("glsl"), "un mauvais shader est entré"); h.succeed();
    }
}
