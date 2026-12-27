import static org.lwjgl.opengl.GL33C.*;

import com.google.gson.*;
import java.lang.Math;
import java.nio.*;
import java.nio.file.*;
import java.util.*;
import java.util.Random;
import nexus.scene.*;
import org.joml.*;
import org.lwjgl.BufferUtils;
import org.lwjgl.glfw.GLFW;
import org.lwjgl.opengl.GL;

/** Le banc du moteur de scène, sans Minecraft : voir outils/scene/banc.sh. */
public class Banc {
    static final Path CACHE = Path.of("/tmp/nexus-scene-cache");
    public static void main(String[] a) throws Exception { switch (a[0]) { case "pas" -> pas(a[1]); case "mechants" -> mechants(a[1]); case "photo" -> photo(a); case "latence" -> latence(a); case "charge" -> charge(a); default -> throw new IllegalArgumentException(a[0]); } System.exit(0); }
    static void dire(String f, Object... x) { System.out.println(String.format(Locale.ROOT, f, x)); }

    static void pas(String f) throws Exception {
        JsonObject o = JsonParser.parseString(Files.readString(Path.of(f))).getAsJsonObject(); List<Pas.Boite> b = new ArrayList<>(); for (JsonElement e : o.getAsJsonArray("boites")) { JsonArray x = e.getAsJsonArray(); b.add(new Pas.Boite(t(x.get(0)), t(x.get(1)), x.get(2).getAsInt(), t(x.get(3)))); }
        Pas.Corps c = new Pas.Corps(); System.arraycopy(t(o.get("depart")), 0, c.p, 0, 3); Pas.Reglages r = new Pas.Reglages(.6, 1.8, 1.62, 4.6, 7.5, 6.2, 18, 55, 14, .55); double v = o.get("vitesse").getAsDouble(), pire = 0; Pas.Boite[] bo = b.toArray(Pas.Boite[]::new); JsonArray k = o.getAsJsonArray("commandes"), p = o.getAsJsonArray("positions"); int n = o.get("tenues").getAsInt();
        for (int i = 0; i < k.size(); i++) { JsonArray x = k.get(i).getAsJsonArray(); for (int j = 0; j < n; j++) Pas.pas(c, new Pas.Commande(0, x.get(0).getAsInt(), x.get(1).getAsInt(), x.get(2).getAsInt(), x.get(3).getAsFloat()), r, bo, h -> v); double[] q = t(p.get(i)); for (int j = 0; j < 3; j++) pire = Math.max(pire, Math.abs(q[j] - c.p[j])); }
        dire("pas : %d pas refaits, pire écart avec le Rust %.1e m : %s", k.size() * n, pire, pire < 1e-9 ? "BON" : "FAUX"); if (pire >= 1e-9) System.exit(1);
    }
    static double[] t(JsonElement e) { JsonArray a = e.getAsJsonArray(); return new double[]{a.get(0).getAsDouble(), a.get(1).getAsDouble(), a.get(2).getAsDouble()}; }

    /** Des fichiers abîmés ou piégés : chacun doit être lu ou refusé, jamais planter ni enfler. */
    static void mechants(String f) throws Exception {
        byte[] bon = Files.readAllBytes(Path.of(f)); Forme.lire(bon); Random r = new Random(7); int refus = 0, lus = 0; long pire = 0; List<String> pieges = new ArrayList<>(); int lj = ByteBuffer.wrap(bon).order(ByteOrder.LITTLE_ENDIAN).getInt(12); String j = new String(bon, 20, lj, "UTF-8"); byte[] bin = Arrays.copyOfRange(bon, 28 + lj, bon.length);
        String[][] q = {{"\"count\":(\\d+)", "\"count\":2000000000"}, {"\"count\":(\\d+)", "\"count\":-5"}, {"\"byteOffset\":(\\d+)", "\"byteOffset\":-64"}, {"\"byteOffset\":(\\d+)", "\"byteOffset\":2147483600"}, {"\"byteLength\":(\\d+)", "\"byteLength\":2147483647"}, {"\"mesh\":0", "\"mesh\":0,\"children\":[0]"}, {"\"nodes\":\\[0", "\"nodes\":[0,0,0,0,0,0,0,0"}, {"\"scale\":\\[[^]]*\\]", "\"scale\":[1e30,1,1]"}, {"\"version\":\"2.0\"", "\"version\":\"2.0\",\"x\":" + "[".repeat(100000) + "]".repeat(100000)}, {"scene:tole", "file:///etc/passwd"}, {"scene:tole", "http://example.com/x.png"}, {"KHR_mesh_quantization\"\\]", "KHR_mesh_quantization\",\"INCONNUE\"]"}};
        for (String[] p : q) { byte[] jj = j.replaceFirst(p[0], p[1]).getBytes("UTF-8"); int m = jj.length + 3 & ~3; ByteBuffer b = ByteBuffer.allocate(28 + m + bin.length).order(ByteOrder.LITTLE_ENDIAN); b.putInt(0x46546C67).putInt(2).putInt(b.capacity()).putInt(m).putInt(0x4E4F534A).put(jj); while (b.position() < 20 + m) b.put((byte) ' '); b.putInt(bin.length).putInt(0x004E4942).put(bin); long t = System.nanoTime(); String s; try { Forme.lire(b.array()); s = "lu"; } catch (IllegalArgumentException e) { s = "refusé (" + e.getMessage().replace("forme refusée : ", "") + ")"; } if (s.length() > 70) s = s.substring(0, 70); pieges.add(p[1].substring(0, Math.min(40, p[1].length())) + " → " + s + ", " + (System.nanoTime() - t) / 1_000_000 + " ms"); }
        int total = 3300; for (int i = 0; i < total; i++) { byte[] b; if (i < 3000) { b = bon.clone(); int n = 1 + r.nextInt(6); for (int k = 0; k < n; k++) b[i % 2 == 0 ? 20 + r.nextInt(lj) : r.nextInt(b.length)] = (byte) r.nextInt(256); } else b = Arrays.copyOf(bon, r.nextInt(bon.length)); long t = System.nanoTime(); try { Forme.lire(b); lus++; } catch (IllegalArgumentException e) { refus++; } pire = Math.max(pire, System.nanoTime() - t); } dire("mechants : %d fichiers abîmés, %d refusés, %d encore lisibles, 0 plantage, le plus long %d ms", total, refus, lus, pire / 1_000_000); pieges.forEach(s -> dire("  %s", s));
    }

    static long fenetre; static int W = 1280, H = 720, fbo;
    static void ouvrir() { if (!GLFW.glfwInit()) throw new IllegalStateException("glfw"); GLFW.glfwWindowHint(GLFW.GLFW_VISIBLE, 0); GLFW.glfwWindowHint(GLFW.GLFW_CONTEXT_VERSION_MAJOR, 3); GLFW.glfwWindowHint(GLFW.GLFW_CONTEXT_VERSION_MINOR, 3); GLFW.glfwWindowHint(GLFW.GLFW_OPENGL_PROFILE, GLFW.GLFW_OPENGL_CORE_PROFILE); GLFW.glfwWindowHint(GLFW.GLFW_OPENGL_FORWARD_COMPAT, 1); fenetre = GLFW.glfwCreateWindow(64, 64, "banc", 0, 0); if (fenetre == 0) throw new IllegalStateException("pas de contexte"); GLFW.glfwMakeContextCurrent(fenetre); GL.createCapabilities();
        fbo = glGenFramebuffers(); glBindFramebuffer(GL_FRAMEBUFFER, fbo); int c = glGenTextures(); glBindTexture(GL_TEXTURE_2D, c); glTexImage2D(GL_TEXTURE_2D, 0, GL_RGBA8, W, H, 0, GL_RGBA, GL_UNSIGNED_BYTE, (ByteBuffer) null); glFramebufferTexture2D(GL_FRAMEBUFFER, GL_COLOR_ATTACHMENT0, GL_TEXTURE_2D, c, 0); int d = glGenRenderbuffers(); glBindRenderbuffer(GL_RENDERBUFFER, d); glRenderbufferStorage(GL_RENDERBUFFER, GL_DEPTH24_STENCIL8, W, H); glFramebufferRenderbuffer(GL_FRAMEBUFFER, GL_DEPTH_STENCIL_ATTACHMENT, GL_RENDERBUFFER, d); glViewport(0, 0, W, H); }
    static void image(String f) throws Exception { ByteBuffer b = BufferUtils.createByteBuffer(W * H * 4); glFinish(); glReadPixels(0, 0, W, H, GL_RGBA, GL_UNSIGNED_BYTE, b); var i = new java.awt.image.BufferedImage(W, H, 1); for (int y = 0; y < H; y++) for (int x = 0; x < W; x++) { int k = ((H - 1 - y) * W + x) * 4; i.setRGB(x, y, (b.get(k) & 255) << 16 | (b.get(k + 1) & 255) << 8 | b.get(k + 2) & 255); } javax.imageio.ImageIO.write(i, "png", new java.io.File(f)); }
    static JsonObject cap() { JsonObject o = new JsonObject(); o.addProperty("trois_d", true); o.addProperty("memoire_mo", 8000); o.addProperty("triangles", 3e6); o.addProperty("debit_kbps", 50000); return o; }
    static Visite visiter(String adresse, Peintre p) throws Exception { Visite v = new Visite(adresse, CACHE, cap(), p); long t = System.nanoTime(); while (!v.prete()) { v.tour(); if (v.souci() != null) throw new IllegalStateException(v.souci()); Thread.sleep(2); } dire("prête en %d ms, %d Ko reçus, %d Ko annoncés, %.1f Mo sur la carte · %s", (System.nanoTime() - t) / 1_000_000, v.ligne.entres / 1024, v.scene.poids / 1024, p.octets() / 1048576.0, p.carte); return v; }
    static Peintre.Porte porte(double l, double h) { return new Peintre.Porte(new Vector3d(0, 0, 0), new Vector3f(1, 0, 0), new Vector3f(0, 0, 1), new float[]{(float) -l / 2, 0, (float) l / 2, 0, (float) l / 2, (float) h, (float) -l / 2, (float) h}); }
    static Peintre.Image vue(Visite v, double x, double y, double z, double lacet, double tangage, Peintre.Porte p) { double t = v.heure(); Matrix4f m = new Matrix4f().rotateX((float) Math.toRadians(tangage)).rotateY((float) Math.toRadians(lacet + 180)); return new Peintre.Image(m, new Matrix4f().setPerspective((float) Math.toRadians(70), W / (float) H, .05f, 2000), new Vector3d(x, y, z), t, v.horloges, v.mobiles(t, p)); }
    /** photo ADRESSE SORTIE QUALITE x,y,z,lacet,tangage[,porte]… */
    static void photo(String[] a) throws Exception {
        ouvrir(); Peintre p = new Peintre(); p.fixe = true; p.qualite = Peintre.Qualite.valueOf(a[3]); Visite v = visiter(a[1], p);
        for (int i = 4; i < a.length; i++) { String[] q = a[i].split(","); double[] c = new double[5]; for (int k = 0; k < 5; k++) c[k] = Double.parseDouble(q[k]); boolean cadre = q.length > 5; for (int k = 0; k < 3; k++) { v.tour(); glBindFramebuffer(GL_FRAMEBUFFER, fbo); glClearColor(.45f, .65f, .95f, 1); glClear(GL_COLOR_BUFFER_BIT | GL_DEPTH_BUFFER_BIT | GL_STENCIL_BUFFER_BIT); Peintre.Porte o = porte(3, 3); Peintre.Image im = vue(v, c[0], c[1], c[2], c[3], c[4], o); if (cadre) p.dansLaPorte(im, o, 0, im.projection()); else p.partout(im, q.length == 5 && c[1] < 0 ? null : o); int e = glGetError(); if (e != 0) dire("erreur OpenGL %x", e); }
            image(a[2] + (i - 4) + ".png"); dire("%s : %d triangles, %d dessins, %d instances, fil %.1f ms", a[i], p.triangles, p.dessins, p.instancesVues, p.msFil); }
    }

    /** latence ADRESSE NOM DEVINER : le même trajet, avec ou sans prédiction. */
    static void latence(String[] a) throws Exception {
        ouvrir(); boolean dev = a[3].equals("oui"); Visite v = visiter(a[1], new Peintre()); v.deviner = dev; for (int i = 0; i < 5; i++) { v.sonder(); long t = System.nanoTime(); while (System.nanoTime() - t < 250_000_000L) { v.tour(); Thread.sleep(1); } } double rtt = v.echo; v.entrer(null, new double[]{0, .1, -4}, new double[3], 0); long t0 = System.nanoTime(); while (System.nanoTime() - t0 < 1_000_000_000L) { v.tour(); v.marcher(0, 0, false, false, 0); Thread.sleep(8); }
        // de la touche au mouvement vu
        List<Double> d = new ArrayList<>(); for (int k = 0; k < 6; k++) { Vector3d p = v.pieds(); long t = System.nanoTime(); boolean vu = false; while (System.nanoTime() - t < 700_000_000L) { v.tour(); v.marcher(k % 2 == 0 ? 1 : -1, 0, false, false, 0); if (!vu && v.pieds().distance(p) > .01) { vu = true; d.add((System.nanoTime() - t) / 1e6); } Thread.sleep(4); } t = System.nanoTime(); while (System.nanoTime() - t < 500_000_000L) { v.tour(); v.marcher(0, 0, false, false, 0); Thread.sleep(4); } } Collections.sort(d);
        // vingt secondes à courir partout, sauter, monter sur les tapis
        v.corrections = 0; v.pireCorrection = 0; long e0 = v.ligne.entres, s0 = v.ligne.sortis, t = System.nanoTime(); Random r = new Random(5); float la = 0, av = 1; double saccade = 0; Vector3d avant = v.pieds(); long ta = t; int images = 0; double loin = 0; while (System.nanoTime() - t < 20_000_000_000L) { if (images++ % 90 == 0) { la = r.nextFloat() * 6.28f; av = r.nextFloat() < .9 ? 1 : 0; } v.tour(); v.marcher(av, 0, images % 70 < 4, true, la); Vector3d p = v.pieds(); long n = System.nanoTime(); double q = p.distance(avant); loin += q; saccade = Math.max(saccade, q - (n - ta) / 1e9 * 12); avant = p; ta = n; Thread.sleep(7); if (v.souci() != null) throw new IllegalStateException(v.souci()); }
        double s = (System.nanoTime() - t) / 1e9; dire("%-10s aller-retour %4.0f ms · touche → mouvement %4.0f ms · %d corrections en %.0f s, la pire %.1f cm · plus grand saut à l'image %.1f cm · %.0f m parcourus · reçu %.2f Ko/s, envoyé %.2f Ko/s", dev ? "deviné" : "sans", rtt, d.isEmpty() ? -1 : d.get(d.size() / 2), v.corrections, s, v.pireCorrection * 100, Math.max(0, saccade) * 100, loin, (v.ligne.entres - e0) / 1024.0 / s, (v.ligne.sortis - s0) / 1024.0 / s); v.fermer();
    }

    /** charge ADRESSE N… : la foreuse et sa famille, N fois, sur un grand carré. */
    static void charge(String[] a) throws Exception {
        W = 1920; H = 1080; ouvrir(); String[] f = {"foreuse", "four", "presse", "reserve", "tapis", "bras", "cuve", "garde"};
        for (Peintre.Qualite q : a[2].equals("toutes") ? Peintre.Qualite.values() : new Peintre.Qualite[]{Peintre.Qualite.valueOf(a[2])}) for (int k = 3; k < a.length; k++) { int n = Integer.parseInt(a[k]); Peintre p = new Peintre(); p.fixe = true; p.qualite = q; Visite v = new Visite(a[1], CACHE, cap(), p); boolean pose = false; while (!v.prete()) { v.tour(); if (v.souci() != null) throw new IllegalStateException(v.souci()); if (!pose && v.scene != null && v.scene.instances.length > 0) { Thread.sleep(50); pose = true; Scene.Instance[] l = Arrays.copyOf(v.scene.instances, v.scene.instances.length + n); int c = (int) Math.ceil(Math.sqrt(n)); for (int i = 0; i < n; i++) l[l.length - n + i] = new Scene.Instance(v.scene.formes.indexOf(f[i % f.length]), new Matrix4f().translation((i % c - c / 2f) * 5.5f, 0, 50 + i / c * 5.5f), 1, new float[]{1, 1, 1}, null); v.scene.instances = l; } Thread.sleep(1); }
            List<Float> fil = new ArrayList<>(); List<Double> tout = new ArrayList<>(); long debut = System.nanoTime(); for (int i = 0; i < 400 && System.nanoTime() - debut < 6_000_000_000L; i++) { v.tour(); long t = System.nanoTime(); glBindFramebuffer(GL_FRAMEBUFFER, fbo); glClear(GL_COLOR_BUFFER_BIT | GL_DEPTH_BUFFER_BIT); p.partout(vue(v, 0, 9, 30, Math.sin(i * .02) * 12, 8, null), null); glFinish(); if (i > 5) { fil.add(p.msFil); tout.add((System.nanoTime() - t) / 1e6); } } Collections.sort(fil); Collections.sort(tout); if (tout.isEmpty()) { dire("%s %d : trop lent", q, n); continue; } dire("%-8s %6d machines · %5.2f M triangles · %4d dessins · %5d instances vues · fil du jeu %.2f ms · image entière %.1f ms (%.0f par seconde) · %s", q, n, p.triangles / 1e6, p.dessins, p.instancesVues, fil.get(fil.size() / 2), tout.get(tout.size() / 2), 1000 / tout.get(tout.size() / 2), p.carte.split(" · ")[0]); v.fermer(); }
    }
}
