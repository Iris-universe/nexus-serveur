package pilote;

import java.io.*;
import java.nio.file.*;
import java.util.*;
import net.minecraft.client.Minecraft;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import net.neoforged.neoforge.common.NeoForge;
import nexus.client.Ailleurs;
import nexus.scene.*;

/** Un joueur de banc : il suit une feuille de route (-Dpilote=FICHIER, relue dès qu'elle paraît) avec de vraies touches (xdotool) et un regard qui tourne doucement. Jamais dans le modpack.
 * mc Z (avancer jusqu'à la porte) · sort (revenir par elle) · porte SECONDES (se tourner vers elle) · va X Z [à combien de mètres près] · face DEGRÉS SECONDES · tire SECONDES [1 : en avançant] · leve DEGRÉS SECONDES (négatif : vers le haut) · attends S · touche K · clic X Y (depuis le milieu) · demi S (demi-tour) · tape MOT (au clavier) · dit MOT · tiens K S (une touche) · perce S (attendre que la faille soit passable, S secondes au plus) · avance S (droit devant) · roule N (la molette) · ou */
@Mod(value = "pilote", dist = Dist.CLIENT)
public final class Pilote {
    private final Path feuille = Path.of(System.getProperty("pilote", "pilote.txt")); private final Deque<String[]> suite = new ArrayDeque<>(); private final Set<String> tenues = new HashSet<>(); private long avant, debut; private double tourne, haut; private long vuA; private double cap = 1e9; private PrintWriter j;
    public Pilote() throws IOException { j = new PrintWriter(new FileWriter(feuille + ".journal", true), true); NeoForge.EVENT_BUS.addListener((RenderFrameEvent.Pre e) -> { try { image(); } catch (IOException | ReflectiveOperationException | RuntimeException x) { j.println("X " + x); suite.clear(); } }); }
    private static void x(String... a) throws IOException { String[] c = new String[a.length + 1]; c[0] = "xdotool"; System.arraycopy(a, 0, c, 1, a.length); new ProcessBuilder(c).start(); }
    private void tenir(String k, boolean oui) throws IOException { if (oui ? tenues.add(k) : tenues.remove(k)) x(oui ? "keydown" : "keyup", k); }
    private static Visite visite() throws ReflectiveOperationException { var f = Ailleurs.class.getDeclaredField("dedans"); f.setAccessible(true); Object c = f.get(null); if (c == null) return null; var v = c.getClass().getDeclaredField("v"); v.setAccessible(true); return (Visite) v.get(c); }
    private static double tour() throws ReflectiveOperationException { var f = Ailleurs.class.getDeclaredField("cadre"); f.setAccessible(true); Object c = f.get(null); var t = c.getClass().getDeclaredField("tour"); t.setAccessible(true); return t.getDouble(c); }
    /** Tourner vers ce lacet comme une main : d'abord doux, puis franc, puis doux. */
    private boolean regarder(Minecraft mc, double degres, double dt, double max) { double e = Math.IEEEremainder(degres - mc.player.getYRot(), 360), v = Math.max(-max, Math.min(max, e * 7)); tourne += Math.max(-900 * dt, Math.min(900 * dt, v - tourne)); mc.player.setYRot((float) (mc.player.getYRot() + tourne * dt)); mc.player.setXRot((float) (haut + (mc.player.getXRot() - haut) * Math.exp(-dt * 7))); return Math.abs(e) < 3; }
    /** Où est la porte, dans l'autre monde. */
    private static org.joml.Vector3d porte() throws ReflectiveOperationException { var f = Ailleurs.class.getDeclaredField("cadre"); f.setAccessible(true); Object c = f.get(null); var g = c.getClass().getDeclaredField("la"); g.setAccessible(true); return (org.joml.Vector3d) g.get(c); }
    /** Rien du monde entre lui et nous. */
    private static boolean libre(Visite v, org.joml.Vector3d o, Vivants.Vu c) { return v.scene.arbre == null || v.scene.arbre.voit(o.x, o.y, o.z, c.x(), c.y(), c.z()); }
    private void suivant(String quoi) { String[] q = suite.poll(); debut = 0; j.println(System.currentTimeMillis() + " " + String.join(" ", q) + " : " + quoi); if (suite.isEmpty()) j.println("FINI"); }
    private void image() throws IOException, ReflectiveOperationException {
        Minecraft mc = Minecraft.getInstance(); long t = System.nanoTime(); double dt = Math.min(.05, (t - avant) / 1e9); avant = t; if (mc.player == null) return;
        if (Files.exists(feuille)) { List<String> l = Files.readAllLines(feuille); Files.delete(feuille); suite.clear(); for (String s : l) if (!s.isBlank()) suite.add(s.trim().split(" +")); debut = 0; }
        String[] q = suite.peek(); if (q == null) { for (String k : List.copyOf(tenues)) tenir(k, false); return; } if (debut == 0) debut = t; double s = (t - debut) / 1e9; Visite v = visite();
        switch (q[0]) {
            case "mc" -> { regarder(mc, Double.parseDouble(q[1]), dt, 200); tenir("w", true); if (v != null) { suivant("passé"); } else if (s > 12) { tenir("w", false); suivant("PAS PASSÉ"); } }
            case "va" -> { if (v == null) { tenir("w", false); suivant("revenu dans Minecraft"); return; } var p = v.pieds(); double dx = Double.parseDouble(q[1]) - p.x, dz = Double.parseDouble(q[2]) - p.z, d = Math.hypot(dx, dz), vit = Math.hypot(v.corps.v[0], v.corps.v[2]); double vise = Math.toDegrees(Math.atan2(-dx, dz) + tour()), e = Math.abs(Math.IEEEremainder(vise - mc.player.getYRot(), 360)); double pres = q.length > 3 ? Double.parseDouble(q[3]) : 1.2; boolean stop = q.length > 3 ? d < pres : d < .6 + vit * .3; if (d > Math.min(.8, pres)) regarder(mc, vise, dt, 260); tenir("Shift_L", d < 7 || e > 25); tenir("w", !stop && e < 60); if (d < pres || stop && vit < 1.5) suivant(String.format(Locale.ROOT, "%.1f %.1f", p.x, p.z)); else if (s > 8) { tenir("w", false); suivant(String.format(Locale.ROOT, "BLOQUÉ en %.1f %.1f", p.x, p.z)); } }
            case "porte" -> { tenir("w", false); if (v == null) { suivant("dans Minecraft"); return; } var la = porte(); var p = v.pieds(); boolean b = regarder(mc, Math.toDegrees(Math.atan2(-(la.x - p.x), la.z - p.z) + tour()), dt, 160); if (s > Double.parseDouble(q[1])) suivant(String.format(Locale.ROOT, "%s, à %.1f m", b ? "tourné" : "en tournant", Math.hypot(la.x - p.x, la.z - p.z))); }
            case "sort" -> { if (v == null) { tenir("w", false); suivant("revenu dans Minecraft"); return; } var la = porte(); var p = v.pieds(); double dx = la.x - p.x, dz = la.z - p.z, d = Math.hypot(dx, dz); boolean b = d < .8 || regarder(mc, Math.toDegrees(Math.atan2(-dx, dz) + tour()), dt, 260); tenir("w", b || d < 1.5); if (s > 10) { tenir("w", false); suivant(String.format(Locale.ROOT, "PAS SORTI, à %.1f m de la porte", d)); } }
            case "face" -> { tenir("w", false); boolean b = regarder(mc, Double.parseDouble(q[1]) + (v == null ? 0 : Math.toDegrees(tour())), dt, 160); if (s > Double.parseDouble(q[2])) suivant(b ? "tourné" : "en tournant"); }
            // une scène en vraie 3D : on vise aussi en hauteur ; « tire S V » : en avançant à la vitesse V (0 ou 1)
            case "tire" -> { tenir("w", q.length > 2 && s % 1.2 < .7); if (v == null) { suivant("dehors"); return; } if (v.scene.vise) { var o = v.pieds(); Vivants.Vu m = null; double pres = 24; for (var c : v.vivants.vus(v.heure())) { double d = Math.hypot(c.x() - o.x, c.z() - o.z); if (d < pres && d > .1 && Math.abs(c.y() - o.y) < 6 && libre(v, o, c)) { pres = d; m = c; } }
                if (m != null) { haut = -Math.toDegrees(Math.atan2(m.y() + m.haut() - o.y - v.scene.voyageur.oeil(), pres)); if (regarder(mc, Math.toDegrees(Math.atan2(-(m.x() - o.x), m.z() - o.z) + tour()), dt, 260)) v.impulsions |= Pas.AGIR; vuA = t; } if (s < .05) vuA = t; if (s > Double.parseDouble(q[1]) || m == null && t - vuA > 2e9) { haut = 0; int n = 0, w = 0; for (var c : v.vivants.vus(v.heure())) { n++; if (libre(v, o, c)) w++; } suivant((m == null ? "plus personne" : "encore là") + " (" + n + " connus, " + w + " visibles)"); } return; } var o = v.pieds(); Peintre.Dresse m = null; double pres = 30; for (var c : List.copyOf(v.dresses(v.heure()))) { double d = Math.hypot(c.x() - o.x, c.z() - o.z); if ((c.drapeaux() & 8) != 0 && d < pres && Math.abs(c.y() - o.y) < 3) { pres = d; m = c; } } if (m != null && regarder(mc, Math.toDegrees(Math.atan2(-(m.x() - o.x), m.z() - o.z) + tour()), dt, 260)) v.impulsions |= Pas.AGIR; if (s > Double.parseDouble(q[1]) || m == null && s > .6) suivant(m == null ? "plus personne" : "encore là"); }
            // vers la bouche du trou de ver de la scène où l'on est
            case "vise" -> { tenir("w", false); var m = Ailleurs.class.getDeclaredMethod("ver"); m.setAccessible(true); Object w = m.invoke(null); if (v == null || w == null) { suivant("PAS DE BOUCHE"); return; } var f = w.getClass().getDeclaredField("ici"); f.setAccessible(true); Object ici = f.get(w); if (ici == null) return; var mi = ici.getClass().getDeclaredMethod("milieu"); mi.setAccessible(true); var la = (org.joml.Vector3d) mi.invoke(ici); var p = v.pieds(); boolean b = regarder(mc, Math.toDegrees(Math.atan2(-(la.x - p.x), la.z - p.z) + tour()), dt, 160); if (s > Double.parseDouble(q[1])) suivant(b ? "tourné" : "en tournant"); }
            case "attends" -> { tenir("w", false); tourne = 0; if (s > Double.parseDouble(q[1])) suivant("ok"); }
            case "demi" -> { if (cap == 1e9) cap = mc.player.getYRot() + 180; boolean b = regarder(mc, cap, dt, 260); if (s > Double.parseDouble(q[1])) { cap = 1e9; suivant(b ? "demi-tour" : "en tournant"); } }
            // repartir de rien : aucun menu, dans Minecraft
            case "libre" -> { tenir("w", false); mc.setScreen(null); if (v != null) { var m = Ailleurs.class.getDeclaredMethod("revenir", boolean.class, String.class); m.setAccessible(true); m.invoke(null, false, "banc"); } suivant("ok"); }
            case "gl" -> { var c = mc.getMainRenderTarget(); int[] b = new int[4]; org.lwjgl.opengl.GL11.glGetIntegerv(org.lwjgl.opengl.GL11.GL_SCISSOR_BOX, b); int[] m = new int[4]; org.lwjgl.opengl.GL11.glGetIntegerv(org.lwjgl.opengl.GL11.GL_COLOR_WRITEMASK, m); int[] vv = new int[4]; org.lwjgl.opengl.GL11.glGetIntegerv(org.lwjgl.opengl.GL11.GL_VIEWPORT, vv); c.bindWrite(false); int[] px = new int[1]; org.lwjgl.opengl.GL11.glReadPixels(c.width / 2, c.height / 2, 1, 1, org.lwjgl.opengl.GL11.GL_RGBA, org.lwjgl.opengl.GL11.GL_UNSIGNED_BYTE, px);
                StringBuilder tt = new StringBuilder(); for (int e : new int[]{0x0C11, 0x0B71, 0x0B90, 0x0BE2, 0x0B44, 0x8DB9, 0x8C89, 0x3000, 0x3001}) tt.append(Integer.toHexString(e)).append(org.lwjgl.opengl.GL11.glIsEnabled(e) ? "+ " : "- "); suivant("cible " + c.width + "x" + c.height + " fbo " + c.frameBufferId + " centre " + Integer.toHexString(px[0]) + " boîte " + Arrays.toString(b) + " masque " + Arrays.toString(m) + " vue " + Arrays.toString(vv) + " complet " + Integer.toHexString(org.lwjgl.opengl.GL30.glCheckFramebufferStatus(0x8D40)) + " erreur " + org.lwjgl.opengl.GL11.glGetError() + " " + tt + mc.screen + " " + mc.getOverlay() + " luminosité " + mc.level.dimension().location() + " bloc " + mc.level.getBlockState(net.minecraft.core.BlockPos.containing(mc.gameRenderer.getMainCamera().getPosition()))); }
            case "tape" -> { x("type", "--delay", "70", String.join(" ", Arrays.copyOfRange(q, 1, q.length))); suivant("ok"); }
            case "tiens" -> { tenir(q[1], s < Double.parseDouble(q[2])); if (s >= Double.parseDouble(q[2])) suivant("ok"); }
            case "perce" -> { tenir("w", false); if (s > .3 && nexus.client.Failles.passable()) suivant(String.format(Locale.ROOT, "ouverte en %.2f s", s)); else if (s > Double.parseDouble(q[1])) suivant("PAS OUVERTE"); }
            case "avance" -> { tenir("w", s < Double.parseDouble(q[1])); if (s >= Double.parseDouble(q[1])) suivant(v == null ? "dans Minecraft" : "dans " + v.scene.nom); }
            case "leve" -> { haut = Double.parseDouble(q[1]); regarder(mc, mc.player.getYRot(), dt, 1); if (s > Double.parseDouble(q[2])) suivant("ok"); }
            // la molette, par le vrai chemin du jeu
            case "roule" -> { var m = net.minecraft.client.MouseHandler.class.getDeclaredMethod("onScroll", long.class, double.class, double.class); m.setAccessible(true); m.invoke(mc.mouseHandler, mc.getWindow().getWindow(), 0., Double.parseDouble(q[1])); suivant("ok"); }
            case "ou" -> { var p = v == null ? null : v.pieds(); suivant(v == null ? "dans Minecraft" : String.format(Locale.ROOT, "%s %.2f %.2f %.2f", v.scene.nom, p.x, p.y, p.z)); }
            case "touche" -> { x("key", q[1]); suivant("ok"); }
            case "souris" -> { x("click", q[1]); suivant("ok"); }
            // la souris de X fait tomber Xwayland dans un menu : on donne le clic au menu lui-même. X Y depuis le milieu de l'écran
            case "clic" -> { var m = mc.screen; if (m == null) { suivant("pas de menu"); return; } double x = m.width / 2. + Double.parseDouble(q[1]), y = m.height / 2. + Double.parseDouble(q[2]); boolean b = m.mouseClicked(x, y, 0); suivant(b ? "pris" : "rien là"); }
            default -> suivant("?");
        }
    }
}
