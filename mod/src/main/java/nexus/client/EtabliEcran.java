package nexus.client;

import com.google.gson.*;
import com.mojang.blaze3d.vertex.*;
import java.nio.file.*;
import java.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.core.*;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.network.PacketDistributor;
import nexus.*;
import org.joml.*;
import org.lwjgl.glfw.GLFW;

/** L'établi : la forme, les composants, le comportement, puis fabriquer. Tout se dessine ici ; le serveur relit tout. */
public final class EtabliEcran extends Ecrans.Base {
    private static final int ROUGE = 0xFFFF6B5E, BLEU = 0xFF6FA8FF, SOMBRE = 0xFF5A6480, FOND = 0xFF090C16, G = 116;
    private static final String[] ONGLETS = {"Forme", "Pièces", "Comportement", "Fabriquer"}, OUTILS = {"Pixels", "Ligne", "Remplir", "Tirer", "Peindre", "Déplacer", "+ Forme", "- Forme"}, AIDES = {"Clic : ajouter · Clic droit : retirer · Glisse pour en faire plusieurs", "Glisse d'un bout à l'autre · Clic droit : retirer", "Clic : une couche sur toute la face · Clic droit : l'enlever", "Tire une face plate, dehors ou dedans", "Clic : peindre · Maj + clic : toute la forme", "Glisse une forme pour la déplacer", "Clique une face : la forme s'y ajoute", "Clique une face : la forme la creuse"}, FORMES = {"Boîte", "Cylindre", "Boule"}; private static final int PIXELS = 0, LIGNE = 1, REMPLIR = 2, TIRER = 3, PEINDRE = 4, DEPLACER = 5, AJOUTER = 6, CREUSER = 7; private static final int[] PINCEAUX = {1, 2, 4, 8}; private static final int RIEN = 0, SOLIDE = 1, AJOUT = 2, COMPO = 3, CARTE = 4;
    private final BlockPos ou; private final Pose pose; private Plan p; private String base, envoye, essaye = ""; private boolean essai, attend, voulu; private String mot = ""; private long motA;
    private int onglet, outil, moule, encre = 3, coupe, quoi, choisi = -1, defile, n = 1; private EditBox nom; private Apercu a; private boolean sale = true, calcule; private int tour; private Croquis.Masse masse; private Object tenu; private final Deque<Plan> avant = new ArrayDeque<>(), apres = new ArrayDeque<>();
    private final Quaternionf q = new Quaternionf().rotationXYZ(.45f, -.6f + (float) java.lang.Math.PI, 0); private float zoom = 1, pivot = .5f; private double resteX, resteY; private int geste;   // geste : 1 tourner, 2 tirer une face, 3 bouger ce qui est choisi, 4 bouger un bloc, 5 relier, 6 apporter une pièce, 8 un trait de pixels, 9 fini
    private int bloc = -1, bx, by; private int vx, vy, vl, vh; private Touche vise; private Tire tire;
    /** Le point touché, en mm, le côté qu'il regarde, et la forme qui est là (-1 : l'ancienne). miroir : c'est sa jumelle. */
    private record Touche(double[] p, Direction d, int solide, boolean miroir) {}
    /** La face qu'on tire : axe, premier ou dernier coin, d'où elle part, et ce que vaut un mm à l'écran. */
    private record Tire(int axe, boolean haut, int[] a, int[] b, float ex, float ey) {}
    /** Ce qu'on glisse depuis la liste. */
    private record Tenu(String nom, String note, ItemStack objet, String composant, Croquis.Ajout ajout, Croquis.Carte carte) {}

    /** Tout ce qui se calcule sur la forme, fait à côté : la peau à dessiner, ce qui ne va pas, ce qu'il faut. */
    private static final class Apercu {
        final List<Plan.Souci> soucis; final List<Connecteur> clips; final Map<String, Integer> besoin, vis; final int prix, grammes, tour; final String empreinte, forme; final boolean faux;
        Apercu(Plan p, int tour) { this.tour = tour; clips = p.connecteurs(); soucis = p.soucis(); faux = soucis.stream().anyMatch(Plan.Souci::bloque); besoin = p.besoin(); prix = p.prix(); grammes = p.grammes(); vis = Fiche.quincaillerie(p); forme = p.forme(); empreinte = p.empreinteContenu(); }
    }
    /** Un cube de la peau : refait seulement quand quelque chose y a changé. */
    private static final class Morceau {
        final String cle; final float[] t, no; final int[] teintes; final int n;
        Morceau(Volume.Tuile u, double pas) { cle = u.cle; var q = u.peau(pas); t = q.t(); n = q.n(); teintes = q.teintes(); no = new float[n * 3]; for (int i = 0; i < n; i++) { int k = i * 9; Vector3f v = new Vector3f(t[k + 3] - t[k], t[k + 4] - t[k + 1], t[k + 5] - t[k + 2]).cross(t[k + 6] - t[k], t[k + 7] - t[k + 1], t[k + 8] - t[k + 2]); if (v.lengthSquared() > 1e-12f) v.normalize(); no[i * 3] = v.x; no[i * 3 + 1] = v.y; no[i * 3 + 2] = v.z; } }
    }
    private record Peaux(int mm, List<Morceau> l, List<Connecteur> clips) {
        static Peaux de(Plan p, double haut, Peaux avant) {
            Volume v = p.apercu(haut); int c = p.mm <= 48 ? 16 : 32; double pas = java.lang.Math.max(1.2, p.mm / 40.0); List<Volume.Tuile> u = new ArrayList<>(); for (int y = 0; y < p.mm; y += c) for (int z = 0; z < p.mm; z += c) for (int x = 0; x < p.mm; x += c) u.add(v.new Tuile(new int[]{x, y, z}, new int[]{x + c, y + c, z + c}));
            boolean la = avant != null && avant.mm == p.mm; return new Peaux(p.mm, java.util.stream.IntStream.range(0, u.size()).parallel().mapToObj(i -> la && avant.l.get(i).cle.equals(u.get(i).cle) ? avant.l.get(i) : new Morceau(u.get(i), pas)).toList(), p.connecteurs());
        }
    }
    private Peaux peaux; private boolean verifie; private int echec = -1; private Volume corps;
    private void change() { sale = true; masse = null; corps = null; }
    private Croquis.Masse masse() { if (masse == null) masse = new Croquis.Masse(p); return masse; }
    /** Ce qu'on voit, pour y viser au mm : parois, dedans, coupe. */
    private Volume corps() { if (corps == null) corps = p.apercu(hauteur()); return corps; }
    /** La peau d'abord, tout de suite ; ce qui ne va pas ensuite, une fois la main levée. Un calcul à la fois de chaque. */
    private void calculer() {
        if (sale && !calcule) { sale = false; calcule = true; tour++; Plan c = p.copie(); double haut = onglet == 0 ? hauteur() : p.mm; Peaux vieux = peaux;
            java.util.concurrent.CompletableFuture.supplyAsync(() -> Peaux.de(c, haut, vieux), net.minecraft.Util.backgroundExecutor()).whenCompleteAsync((r, e) -> { calcule = false; if (r != null) peaux = r; else rate(e); }, minecraft); }
        if (sale || calcule || verifie || geste == 8 || geste == 2 || tour == echec || a != null && a.tour == tour) return; verifie = true; int moi = tour; Plan c = p.copie();
        java.util.concurrent.CompletableFuture.supplyAsync(() -> new Apercu(c, moi), net.minecraft.Util.backgroundExecutor()).whenCompleteAsync((r, e) -> { verifie = false; if (r != null) a = r; else { rate(e); echec = moi; } }, minecraft);
    }
    private void rate(Throwable e) { com.mojang.logging.LogUtils.getLogger().error("Établi : forme impossible à calculer", e); dire("Cette forme ne se calcule pas : annule"); }
    private boolean pret() { return a != null && !sale && !calcule && a.tour == tour; }
    private double hauteur() { return p.mm * (16 - coupe) / 16.0; }

    public static void vu(Reseau.EtabliVu v) { Minecraft mc = Minecraft.getInstance(); if (mc.screen instanceof EtabliEcran e && e.ou.equals(v.pos()) && e.pose.equals(v.pose())) e.recevoir(v); else if (v.ouvre()) mc.setScreen(new EtabliEcran(v)); }
    private EtabliEcran(Reseau.EtabliVu v) { super("Établi", 0, 0); ou = v.pos(); pose = v.pose(); essai = v.essai(); charger(Plan.deballer(v.plan())); if (essai) essaye = p.empreinteContenu(); }
    private void charger(Plan x) { p = x == null ? Plan.neuf(48) : x.copie(); if (x == null) p.partir(0, 3); base = x == null ? "" : p.empreinteContenu(); envoye = p.empreinteContenu() + p.nom; lacher(); change(); if (nom != null) nom.setValue(p.nom); }
    private void lacher() { quoi = RIEN; choisi = -1; }
    private void recevoir(Reseau.EtabliVu v) {
        essai = v.essai(); mot = v.mot(); motA = System.currentTimeMillis(); Plan x = Plan.deballer(v.plan()); if (x != null && x.empreinteContenu().equals(p.empreinteContenu())) { p.auteurs.clear(); p.auteurs.addAll(x.auteurs); p.version = x.version; base = x.empreinteContenu(); }
        if (attend && essai && mot.isEmpty()) { attend = false; envoye = p.empreinteContenu() + p.nom; onClose(); } attend = false;   // l'essai est là : on regarde
    }
    private void envoyer(int quoi, int k) { p.nom = nom.getValue(); PacketDistributor.sendToServer(new Reseau.EtabliGeste(ou, pose, quoi, k, quoi == 2 ? new byte[0] : p.emballer(), base)); envoye = p.empreinteContenu() + p.nom; }
    @Override public void removed() { if (nom != null) p.nom = nom.getValue(); if (!(p.empreinteContenu() + p.nom).equals(envoye)) envoyer(0, 0); }
    @Override protected void init() {
        larg = java.lang.Math.min(width - 8, 640); haut = java.lang.Math.min(height - 8, 356); super.init(); String t = nom == null ? p.nom : nom.getValue();
        nom = new EditBox(font, gx + 8, gy + 38, G + 40, 14, Component.empty()); nom.setMaxLength(32); nom.setValue(t); nom.visible = onglet == 3; addRenderableWidget(nom);
    }
    private void avant() { p.nom = nom.getValue(); avant.push(p.copie()); apres.clear(); if (avant.size() > 60) avant.removeLast(); change(); mot = ""; }
    private void annuler() { if (avant.isEmpty()) return; int mm = p.mm; apres.push(p); p = avant.pop(); if (pivot != .5f) suivreTaille(mm); lacher(); bloc = -1; change(); }
    private void refaire() { if (apres.isEmpty()) return; int mm = p.mm; avant.push(p); p = apres.pop(); if (pivot != .5f) suivreTaille(mm); lacher(); bloc = -1; change(); }
    private List<Plan.Souci> soucis() { return a == null ? List.of() : a.soucis; }
    private void dire(String s) { mot = s; motA = System.currentTimeMillis(); }

    // --- tout l'écran ------------------------------------------------------------------------------------------------------------------
    @Override void dessin(GuiGraphics g, int mx, int my) {
        for (int i = 0; i < 4; i++) { int k = i, l = (larg - 16) / 4; boolean la = i == onglet; g.fill(gx + 8 + i * l, gy + 6, gx + 6 + (i + 1) * l, gy + 21, la ? Ecrans.SURVOL : Ecrans.CARTE); if (la) g.fill(gx + 8 + i * l, gy + 20, gx + 6 + (i + 1) * l, gy + 21, Ecrans.VIF); String t = i + 1 + "  " + ONGLETS[i]; t(g, t, gx + 7 + i * l + (l - font.width(t)) / 2, gy + 10, la ? Ecrans.CLAIR : Ecrans.GRIS); zones.add(new Zone(gx + 8 + i * l, gy + 6, l - 2, 15, () -> { if (coupe > 0 && (k == 0) != (onglet == 0)) change(); if (k != onglet) lacher(); onglet = k; defile = 0; bloc = -1; nom.visible = k == 3; setFocused(null); })); }
        calculer(); int bas = gy + haut - 22; vise = null;
        switch (onglet) { case 0 -> forme(g, mx, my, bas); case 1 -> pieces(g, mx, my, bas); case 2 -> comportement(g, mx, my, bas); default -> fabriquer(g, mx, my, bas); }
        // en bas : ce qui ne va pas, et essayer
        g.fill(gx + 8, bas, gx + larg - 8, bas + 1, Ecrans.TRAIT); int lb = 84; boolean faux = !pret() || a.faux;
        boolean meme = essai && pret() && a.empreinte.equals(essaye);   // changé depuis : « Essayer » remplace le prototype
        bouton(g, mx, my, gx + larg - 8 - lb, bas + 4, lb, 15, meme ? "Ranger l'essai" : "Essayer", meme || !faux || !pret(), !meme, () -> { if (meme) { attend = false; envoyer(2, 0); } else voulu = true; });
        if (voulu && pret()) { voulu = false; if (!a.faux) { attend = true; essaye = p.empreinteContenu(); envoyer(1, 0); } }   // cliqué pendant le calcul : il part dès qu'il est prêt
        bouton(g, mx, my, gx + larg - 12 - lb - 50, bas + 4, 50, 15, "Annuler", !avant.isEmpty(), false, this::annuler); bouton(g, mx, my, gx + larg - 14 - lb - 98, bas + 4, 46, 15, "Refaire", !apres.isEmpty(), false, this::refaire);
        String t; int c; if (!mot.isEmpty() && System.currentTimeMillis() - motA < 5000) { t = mot; c = Ecrans.VIF; } else { var s = soucis().stream().filter(Plan.Souci::bloque).findFirst().or(() -> soucis().stream().findFirst()).orElse(null); long k = soucis().stream().filter(Plan.Souci::bloque).count(); t = a == null ? "Je calcule sa forme…" : s == null ? Programme.agit(p) ? "Tout tient" : onglet == 2 ? p.blocs.isEmpty() ? "Il ne fait encore rien" : "Et là, il fait quoi ?" : "Tout tient, mais il ne fait rien : 3 Comportement" : s.texte() + (k > 1 ? "  (+" + (k - 1) + ")" : ""); c = s == null ? Programme.agit(p) ? Ecrans.VERT : 0xFFEBC23C : s.bloque() ? ROUGE : 0xFFEBC23C; }
        serre(g, t, gx + 10, bas + 8, larg - lb - 134, c);
    }
    private void titre(GuiGraphics g, String s, int x, int y) { t(g, s, x, y, SOMBRE); }

    // --- la vue en volume ----------------------------------------------------------------------------------------------------------------
    /** coque : 0 pleine, 1 transparente. */
    private void volume(GuiGraphics g, int mx, int my, int x, int y, int l, int h, boolean verre) {
        vx = x; vy = y; vl = l; vh = h; g.fill(x, y, x + l, y + h, FOND); g.renderOutline(x, y, l, h, Ecrans.TRAIT); g.enableScissor(x + 1, y + 1, x + l - 1, y + h - 1); g.flush();
        PoseStack ps = g.pose(); ps.pushPose(); float t = echelle(); ps.translate(x + l / 2f, y + h / 2f, 220); ps.scale(t, -t, java.lang.Math.min(t, 100)); ps.mulPose(q); ps.translate(0, .5f - pivot, 0); Matrix4f m = ps.last().pose(); float[] o = new float[6];
        for (Direction d : Direction.values()) { var v = q.transform(new Vector3f(d.getStepX(), d.getStepY(), d.getStepZ())); o[d.ordinal()] = Mth.clamp(.66f + .22f * v.y + .16f * v.z, .3f, 1.05f); }
        var buf = g.bufferSource(); VertexConsumer b = buf.getBuffer(RenderType.debugQuads());
        for (int i = 0; i < p.composants.size(); i++) { var c = p.composants.get(i); int k = i; boolean mal = soucis().stream().anyMatch(s -> s.bloque() && s.composant() == k); for (float[] e : c.boites()) if (visible(e)) boite(b, m, e, mal ? meler((int) e[6], 0xFF2A20, .65f) : quoi == COMPO && i == choisi ? meler((int) e[6], 0xFFFFFF, .3f) : (int) e[6], 255, o); }
        if (p.dessin != null && p.dessin.carte != null) for (float[] e : p.dessin.carte.placees()) if (visible(e)) boite(b, m, e, quoi == CARTE ? meler((int) e[6], 0xFFFFFF, .3f) : (int) e[6], 255, o);
        if (quoi == SOLIDE && choisi < p.dessin.solides.size()) { var s = p.dessin.solides.get(choisi); cadre(b, m, s.a(), s.b(), s.creux() ? BLEU : Ecrans.VIF, o); }
        if (onglet == 0 && cible != null) for (var z : cible.jumelles(p)) cadre(b, m, z.a(), z.b(), outil == PEINDRE ? p.couleurs[encre - 1] : trait != null && bouton == 1 ? ROUGE : Ecrans.CLAIR, o);
        var ou = tenu != null ? viser(mx, my) : onglet == 0 && geste == 0 && (outil == AJOUTER || outil == CREUSER) ? vise : null; if (ou != null) repere(b, m, ou.p, Ecrans.VERT, o); long bat = System.currentTimeMillis() / 400 % 2; if (tenu == null) { int k = 0; for (var s : soucis()) if (s.ou() != null && k++ < 6 && (bat == 0 || !s.bloque())) repere(b, m, s.ou(), s.bloque() ? ROUGE : 0xFFEBC23C, o); }
        g.flush(); if (peaux != null) { b = buf.getBuffer(RenderType.debugQuads()); if (!verre) peau(b, m, 255); else { g.flush(); peau(buf.getBuffer(RenderType.textBackgroundSeeThrough()), m, 60); g.flush(); b = buf.getBuffer(RenderType.debugQuads()); } for (var c : peaux.clips) if (coupe == 0 || onglet != 0 || c.y() < hauteur()) motif(b, m, c, verre ? 215 : 255, o[c.vers().ordinal()]); } g.flush(); ps.popPose(); g.disableScissor(); if (peaux == null) { String s = "Je calcule…"; t(g, s, x + (l - font.width(s)) / 2, y + h / 2, Ecrans.GRIS); }
    }
    private boolean visible(float[] e) { return coupe == 0 || onglet != 0 || e[1] < hauteur(); }
    private void peau(VertexConsumer b, Matrix4f m, int al) {
        float k = 1f / p.mm; Vector3f v = new Vector3f(); for (Morceau a : peaux.l) for (int i = 0; i < a.n; i++) { v.set(a.no[i * 3], a.no[i * 3 + 1], a.no[i * 3 + 2]); q.transform(v); if (v.z < -.02f) continue; float o = Mth.clamp(.66f + .22f * v.y + .16f * v.z, .3f, 1.05f); int c = p.couleurs[Mth.clamp(a.teintes[i], 1, p.couleurs.length) - 1], r = java.lang.Math.min(255, (int) ((c >> 16 & 255) * o)), e = java.lang.Math.min(255, (int) ((c >> 8 & 255) * o)), l = java.lang.Math.min(255, (int) ((c & 255) * o));
            for (int j = 0; j < 4; j++) { int w = i * 9 + java.lang.Math.min(j, 2) * 3; b.addVertex(m, a.t[w] * k - .5f, a.t[w + 1] * k - .5f, a.t[w + 2] * k - .5f).setColor(r, e, l, al).setLight(0xF000F0); } }
    }
    /** Les douze arêtes de ce qu'on a choisi. */
    private void cadre(VertexConsumer b, Matrix4f m, int[] a, int[] c, int t, float[] o) { float e = p.mm * .005f / zoom; for (int k = 0; k < 3; k++) for (int i = 0; i < 4; i++) { float[] x = new float[6]; int u = (k + 1) % 3, w = (k + 2) % 3; float pu = (i & 1) == 0 ? a[u] : c[u], pw = (i & 2) == 0 ? a[w] : c[w]; x[k] = a[k] - e; x[k + 3] = c[k] + e; x[u] = pu - e; x[u + 3] = pu + e; x[w] = pw - e; x[w + 3] = pw + e; boite(b, m, x, t & 0xFFFFFF, 255, o); } }
    private void repere(VertexConsumer b, Matrix4f m, double[] c, int t, float[] o) { float e = p.mm * .02f; boite(b, m, new float[]{(float) c[0] - e, (float) c[1] - e, (float) c[2] - e, (float) c[0] + e, (float) c[1] + e, (float) c[2] + e}, t & 0xFFFFFF, 255, o); }
    /** Un connecteur : sa couronne, ses clés, ses trois anneaux. */
    private void motif(VertexConsumer b, Matrix4f m, Connecteur c, int a, float o) {
        if (c.plaque()) { carre(b, m, c, 14, .2f, 0x5C647E, a, o); secteur(b, m, c, 0, 6.5f, 0, 180, 12, .3f, 0x3A2A1C, a, o); for (double[] r : Connecteur.CERCLES) secteur(b, m, c, (float) r[0], (float) r[1], 0, 180, 12, .5f, 0xD6AC54, a, o); for (int k = 0; k < 8; k++) { double[] t = Connecteur.trou(k); rond(b, m, c, t, k < 4 ? 2.5f : 1.9f, .4f, k < 4 ? 0xD4DAE6 : 0x7C8292, a, o); } }
        if (c.taille() == Connecteur.GRAND) for (int k = 0; k < 8; k++) secteur(b, m, c, Connecteur.R0, Connecteur.R1, 22.5 + 45 * k, 19.5, 3, k % 2 == 0 ? Connecteur.DENT : .25f, k % 2 == 0 ? 0x96A0BC : 0x3A4054, a, o);
        if (c.plaque()) return; for (int k = 0; k < 4; k++) { secteur(b, m, c, 7.4f, 9, 32 + 90 * k, 11, 1, 1, 0x96A0BC, a, o); secteur(b, m, c, 7.4f, 9, 58 + 90 * k, 11, 1, .25f, 0x3A4054, a, o); }
        secteur(b, m, c, 0, 6.5f, 0, 180, 12, .3f, 0x1A4A34, a, o); for (float r : new float[]{2.15f, 3.45f, 4.75f}) secteur(b, m, c, r, r + 1.1f, 0, 180, 12, .5f, 0xD6AC54, a, o);
    }
    private void point(VertexConsumer b, Matrix4f m, Connecteur c, double u, double v, float h, int t, int a, float o) { int[] x = Connecteur.axes(c.vers()); float[] z = {c.x(), c.y(), c.z()}; z[x[0]] += (float) u; z[x[1]] += (float) v; z[c.vers().getAxis().ordinal()] += c.vers().getAxisDirection().getStep() * h; b.addVertex(m, z[0] / p.mm - .5f, z[1] / p.mm - .5f, z[2] / p.mm - .5f).setColor(java.lang.Math.min(255, (int) ((t >> 16 & 255) * o)), java.lang.Math.min(255, (int) ((t >> 8 & 255) * o)), java.lang.Math.min(255, (int) ((t & 255) * o)), a); }
    private void carre(VertexConsumer b, Matrix4f m, Connecteur c, float d, float h, int t, int a, float o) { point(b, m, c, -d, -d, h, t, a, o); point(b, m, c, d, -d, h, t, a, o); point(b, m, c, d, d, h, t, a, o); point(b, m, c, -d, d, h, t, a, o); }
    private void rond(VertexConsumer b, Matrix4f m, Connecteur c, double[] p, float r, float h, int t, int a, float o) { for (int i = 0; i < 8; i++) { double k = i * java.lang.Math.PI / 4; for (int e = 0; e < 4; e++) { double z = k + (e == 1 ? 0 : e == 2 ? java.lang.Math.PI / 4 : 0), s = e == 0 ? 0 : e == 3 ? k + java.lang.Math.PI / 4 : z; point(b, m, c, p[0] + (e == 0 ? 0 : r * java.lang.Math.cos(s)), p[1] + (e == 0 ? 0 : r * java.lang.Math.sin(s)), h, t, a, o); } } }
    private void secteur(VertexConsumer b, Matrix4f m, Connecteur c, float r0, float r1, double milieu, double demi, int n, float h, int teinte, int a, float o) {
        int[] x = Connecteur.axes(c.vers()); int k = c.vers().getAxis().ordinal(), s = c.vers().getAxisDirection().getStep(); int r = java.lang.Math.min(255, (int) ((teinte >> 16 & 255) * o)), v = java.lang.Math.min(255, (int) ((teinte >> 8 & 255) * o)), l = java.lang.Math.min(255, (int) ((teinte & 255) * o));
        for (int i = 0; i < n; i++) for (int e = 0; e < 4; e++) { double t = java.lang.Math.toRadians(milieu - demi + 2 * demi * (i + (e == 2 || e == 3 ? 1 : 0)) / n); float q = e == 1 || e == 2 ? r1 : r0; float[] z = {c.x(), c.y(), c.z()}; z[x[0]] += q * (float) java.lang.Math.cos(t); z[x[1]] += q * (float) java.lang.Math.sin(t); z[k] += s * h; b.addVertex(m, z[0] / p.mm - .5f, z[1] / p.mm - .5f, z[2] / p.mm - .5f).setColor(r, v, l, a); }
    }
    /** Le cube a grandi sous la main : à l'écran, rien ne bouge. */
    private void suivreTaille(int vieux) { if (vieux == p.mm) return; float f = p.mm / (float) vieux; zoom *= f; pivot /= f; }
    private float echelle() { return java.lang.Math.min(vl, vh) * .56f * zoom; }
    private static int meler(int a, int b, float f) { int r = 0; for (int s = 0; s < 24; s += 8) r |= (int) Mth.lerp(f, a >> s & 255, b >> s & 255) << s; return r; }
    private void boite(VertexConsumer b, Matrix4f m, float[] e, int c, int a, float[] o) { for (Direction d : Direction.values()) face(b, m, d, e[0], e[1], e[2], e[3], e[4], e[5], c, a, o[d.ordinal()]); }
    private void face(VertexConsumer b, Matrix4f m, Direction d, float x0, float y0, float z0, float x1, float y1, float z1, int c, int a, float o) {
        float k = 1f / p.mm; int i = d.getAxis().ordinal(), u = (i + 1) % 3, w = (i + 2) % 3; boolean plus = d.getAxisDirection() == Direction.AxisDirection.POSITIVE; float[] lo = {x0 * k - .5f, y0 * k - .5f, z0 * k - .5f}, hi = {x1 * k - .5f, y1 * k - .5f, z1 * k - .5f};
        int r = java.lang.Math.min(255, (int) ((c >> 16 & 255) * o)), v = java.lang.Math.min(255, (int) ((c >> 8 & 255) * o)), bl = java.lang.Math.min(255, (int) ((c & 255) * o));
        for (int n = 0; n < 4; n++) { int h = plus ? n : 3 - n; float[] s = new float[3]; s[i] = plus ? hi[i] : lo[i]; s[u] = h == 1 || h == 2 ? hi[u] : lo[u]; s[w] = h >= 2 ? hi[w] : lo[w]; b.addVertex(m, s[0], s[1], s[2]).setColor(r, v, bl, a); }
    }
    /** Le rayon sous la souris, en mm dans le cube : départ et direction. */
    private Vector3f[] rayon(double mx, double my) { float t = echelle(); Quaternionf i = new Quaternionf(q).invert(); Vector3f o = i.transform(new Vector3f((float) (mx - vx - vl / 2f) / t, -(float) (my - vy - vh / 2f) / t, 2)), d = i.transform(new Vector3f(0, 0, -1)); return new Vector3f[]{o.add(.5f, pivot, .5f).mul(p.mm), d.normalize()}; }
    private Touche viser(double mx, double my) {
        if (!dansVue(mx, my)) return null; var r = rayon(mx, my); double[] o = {r[0].x, r[0].y, r[0].z}, d = {r[1].x, r[1].y, r[1].z}; double haut = onglet == 0 ? hauteur() : p.mm; if (coupe > 0 && onglet == 0 && o[1] > haut) { if (d[1] > -1e-4) return null; double t = (haut - o[1]) / d[1]; for (int i = 0; i < 3; i++) o[i] += d[i] * t; if (masse().en(o[0], o[1], o[2]) < 0) return null; }
        double[] h = masse().rayon(o, d, p.mm * 5); if (h == null) return null; double[] n = new double[3]; int k = 0; for (int i = 0; i < 3; i++) { double[] u = h.clone(), v = h.clone(); u[i] += .05; v[i] -= .05; n[i] = masse().en(u[0], u[1], u[2]) - masse().en(v[0], v[1], v[2]); if (java.lang.Math.abs(n[i]) > java.lang.Math.abs(n[k]) + 1e-6) k = i; }
        int m = -1; boolean jumelle = false; if (p.dessin != null) { double dm = .3; for (int i = 0; i < p.dessin.solides.size(); i++) for (int j = 0; j < (p.dessin.miroir ? 2 : 1); j++) { var s = p.dessin.solides.get(i); double e = java.lang.Math.abs(s.distance(j == 0 ? h[0] : p.mm - h[0], h[1], h[2])); if (e < dm - 1e-3) { dm = e; m = i; jumelle = j == 1; } } }
        return new Touche(h, Direction.fromAxisAndDirection(Direction.Axis.values()[k], n[k] > 0 ? Direction.AxisDirection.POSITIVE : Direction.AxisDirection.NEGATIVE), m, jumelle);
    }
    private int pas() { return hasShiftDown() ? 1 : java.lang.Math.max(1, p.mm / 16); }
    private static int rond(double v, int pas) { return (int) java.lang.Math.round(v / pas) * pas; }

    // --- 1 la forme ------------------------------------------------------------------------------------------------------------------------
    private void forme(GuiGraphics g, int mx, int my, int bas) {
        int x = gx + 8, y = gy + 26, T = bas - gy < 262 ? 0 : 10; if (T > 0) titre(g, "Taille, en mm", x, y); y += T; for (int i = 0; i < 6; i++) { int t = Plan.TAILLES.get(i); bouton(g, mx, my, x + i * 19, y, 18, 13, "" + t, true, p.mm == t, () -> tailler(t)); } y += 17;
        if (T > 0) titre(g, "Partir de", x, y); y += T; for (int i = 0; i < 5; i++) { int k = i; bouton(g, mx, my, i < 3 ? x + i * 37 : x + (i - 3) * 56, y + i / 3 * 14, i < 3 ? 35 : 54, 13, Croquis.BASES[i], true, false, () -> { avant(); p.partir(k, encre); reposer(); }); } y += 30;
        if (T > 0) titre(g, "Outil", x, y); y += T; for (int i = 0; i < 8; i++) { int k = i; bouton(g, mx, my, x + i % 2 * 56, y + i / 2 * 14, 54, 13, OUTILS[i], true, outil == i, () -> { outil = k; if (k < TIRER) lacher(); }); } y += 57;
        if (outil <= PEINDRE) for (int i = 0; i < 4; i++) { int k = PINCEAUX[i]; bouton(g, mx, my, x + i * 28, y, 26, 13, k + " mm", true, pinceau == k, () -> pinceau = k); } else if (outil >= AJOUTER) for (int i = 0; i < 3; i++) { int k = i; bouton(g, mx, my, x + new int[]{0, 33, 83}[i], y, new int[]{31, 48, 29}[i], 13, FORMES[i], true, moule == i, () -> moule = k); } y += 16;
        for (int i = 0; i < p.couleurs.length; i++) { int k = i + 1, c = x + i * 7; g.fill(c, y, c + 6, y + 10, 0xFF000000 | p.couleurs[i]); if (encre == k) g.renderOutline(c - 1, y - 1, 8, 12, 0xFFFFFFFF); zones.add(new Zone(c, y, 7, 10, () -> { encre = k; if (quoi == SOLIDE) { avant(); p.dessin.solides.set(choisi, p.dessin.solides.get(choisi).peint(k)); } })); } y += 14;
        boolean neuve = p.dessin != null && !p.dessin.solides.isEmpty(); if (neuve) {
            regle(g, mx, my, x, y, "Paroi", p.dessin.paroi == 0 ? "plein" : p.dessin.paroi + " mm", p.dessin.paroi > 0, p.dessin.paroi < 16, k -> { avant(); p.dessin.paroi += k; }); y += 15;
            t(g, "Couvercle", x, y + 3, SOMBRE); bouton(g, mx, my, x + 56, y, 56, 13, p.dessin.couvercle == null ? "aucun" : Croquis.cote(p.dessin.couvercle), true, p.ouvre(), () -> { avant(); var l = new ArrayList<Direction>(List.of(Direction.UP, Direction.SOUTH, Direction.NORTH, Direction.EAST, Direction.WEST, Direction.DOWN)); l.add(null); p.dessin.couvercle = l.get((l.indexOf(p.dessin.couvercle) + 1) % 7); }); y += 15;
        }
        regle(g, mx, my, x, y, "Coupe", coupe == 0 ? "non" : (int) hauteur() + " mm", coupe > 0, coupe < 15, k -> { coupe += k; change(); }); y += 15; if (y + 13 < bas) bouton(g, mx, my, x, y, 112, 13, "Symétrie", true, p.dessin != null && p.dessin.miroir, () -> { avant(); p.enDessin(); p.dessin.miroir = !p.dessin.miroir; if (p.dessin.miroir && p.dessin.pixels != null) p.dessin.pixels.refleter(); lacher(); });
        vx = gx + G + 14; vy = gy + 27; vl = larg - G - 22; vh = bas - gy - 33; if (geste == 0) { vise = viser(mx, my); cible = outil < PEINDRE + 1 && outil != TIRER && dansVue(mx, my) ? cible(corps(), mx, my, false) : null; } volume(g, mx, my, vx, vy, vl, vh, false);
        if (quoi == SOLIDE && choisi < p.dessin.solides.size()) { var s = p.dessin.solides.get(choisi); int a = vx + 6, c = vy + 6; t(g, (s.creux() ? "Creux · " : "") + (s.b()[0] - s.a()[0]) + " × " + (s.b()[1] - s.a()[1]) + " × " + (s.b()[2] - s.a()[2]) + " mm", a, c, s.creux() ? BLEU : Ecrans.VIF); c += 12; if (s.genre() != Volume.BOULE) regle(g, mx, my, a, c, "Arrondi", "" + s.r(), s.r() > 0, s.r() < p.mm / 2, k -> { avant(); p.dessin.solides.set(choisi, s.rond(Mth.clamp(s.r() + k, 0, 64))); }); bouton(g, mx, my, a, c + 15, 54, 13, "Enlever", true, false, this::retirer); if (s.genre() == Volume.TUBE) bouton(g, mx, my, a + 56, c + 15, 56, 13, "Basculer", true, false, () -> { avant(); p.dessin.solides.set(choisi, new Croquis.Solide(s.genre(), s.a(), s.b(), s.r(), (s.axe() + 1) % 3, s.teinte(), s.creux())); }); }
        serre(g, AIDES[outil] + (outil < TIRER ? " · À côté : tourner" : " · Clic droit : tourner"), vx + 6, vy + vh - 12, vl - 12, SOMBRE);
    }
    private void regle(GuiGraphics g, int mx, int my, int x, int y, String nom, String v, boolean moins, boolean plus, java.util.function.IntConsumer f) { t(g, nom, x, y + 3, SOMBRE); bouton(g, mx, my, x + 42, y, 14, 13, "-", moins, false, () -> f.accept(-1)); t(g, v, x + 77 - font.width(v) / 2, y + 3, Ecrans.CLAIR); bouton(g, mx, my, x + 98, y, 14, 13, "+", plus, false, () -> f.accept(1)); }
    /** Une seule forme : elle grandit avec le cube. Plusieurs : le cube grandit autour. */
    private void tailler(int t) {
        if (t == p.mm) return; avant(); if (p.dessin == null) { p.mm = t; reposer(); return; } if (p.dessin.solides.size() != 1 || p.dessin.pixels != null || !p.recadrable()) { if (!p.recadrer(t)) { annuler(); dire(t < p.mm ? "Ton dessin n'entre pas dans " + t + " mm" : "Une ancienne forme garde sa taille"); } lacher(); return; }
        double k = t / (double) p.mm; p.dessin.solides.replaceAll(s -> { int[] a = new int[3], b = new int[3]; for (int i = 0; i < 3; i++) { a[i] = java.lang.Math.min(t - 1, (int) java.lang.Math.round(s.a()[i] * k)); b[i] = java.lang.Math.max(a[i] + 1, (int) java.lang.Math.round(s.b()[i] * k)); } return s.en(a, b); }); p.dessin.ajouts.replaceAll(a -> new Croquis.Ajout(a.genre(), a.face(), (int) java.lang.Math.round(a.u() * k), (int) java.lang.Math.round(a.v() * k), a.taille())); if (p.dessin.paroi > 0) p.dessin.paroi = t <= 32 ? 2 : 3; p.mm = t; reposer();
    }
    /** La boîte a changé : chaque composant cherche sa nouvelle place ; ceux qui n'en ont plus restent au milieu, en rouge. */
    private void reposer() { var l = List.copyOf(p.composants); p.composants.clear(); for (var c : l) if (!p.ajouter(c.id())) auMilieu(c.id()); if (p.dessin != null && p.dessin.carte != null) { var c = Croquis.contre(p, new Croquis.Masse(p), p.dessin.carte, Direction.DOWN, p.mm / 2, p.mm / 2); if (c != null) p.dessin.carte = c; } lacher(); change(); }
    private void auMilieu(String id) { int[] m = Catalogue.PIECES.get(id).mm(); p.composants.add(new Plan.Compo(id, (p.mm - m[0]) / 2, (p.mm - m[1]) / 2, (p.mm - m[2]) / 2, Rot.de(Direction.NORTH))); }
    /** Un clic dans la vue de la forme. */
    private boolean toucher(double x, double y) {
        Touche c = viser(x, y); if (c == null) { lacher(); geste = 1; return true; }
        if (outil == PEINDRE) { avant(); if (c.solide >= 0) p.dessin.solides.set(c.solide, p.dessin.solides.get(c.solide).peint(encre)); else { int[] k = new int[3]; for (int i = 0; i < 3; i++) k[i] = Mth.clamp((int) ((c.p[i] - (i == c.d.getAxis().ordinal() ? c.d.getAxisDirection().getStep() * .5 : 0)) / p.v()), 0, 15); int i = Plan.i(k[0], k[1], k[2]); if (p.forme[i] != 0) p.forme[i] = (byte) encre; } geste = 9; return true; }
        if (outil == AJOUTER || outil == CREUSER) { bloc(c); geste = 9; return true; }
        if (c.solide < 0) { lacher(); dire("L'ancienne forme ne se déplace pas : ajoute ou creuse par-dessus"); geste = 1; return true; } quoi = SOLIDE; choisi = c.solide; avant(); if (outil == DEPLACER) { geste = 3; return true; }
        var s = p.dessin.solides.get(choisi); int k = c.d.getAxis().ordinal(); double v = k == 0 && c.miroir ? p.mm - c.p[0] : c.p[k]; Vector3f e = q.transform(new Vector3f(k == 0 ? c.miroir ? -1 : 1 : 0, k == 1 ? 1 : 0, k == 2 ? 1 : 0)).mul(echelle() / p.mm); tire = new Tire(k, java.lang.Math.abs(s.b()[k] - v) < java.lang.Math.abs(s.a()[k] - v), s.a().clone(), s.b().clone(), e.x, -e.y); geste = 2; return true;
    }
    private void tirer(double dx, double dy) {
        if (tire == null || quoi != SOLIDE) return; resteX += dx; resteY += dy; double l = tire.ex * tire.ex + tire.ey * tire.ey, d = (resteX * tire.ex + resteY * tire.ey) / java.lang.Math.max(l, .02); var s = p.dessin.solides.get(choisi); int[] a = tire.a.clone(), b = tire.b.clone(); int k = tire.axe, pas = pas(), mini = java.lang.Math.min(4, p.mm / 8);
        double bord = s.genre() == Volume.TUBE && k != s.axe() ? marge(s, a, b) - (tire.haut ? d : -d) : tire.haut ? p.mm - b[k] - d : k == 1 ? 0 : a[k] + d; if (bord < -pas && grandir(d > 0 == tire.haut)) return;
        // un cylindre reste rond : on tire son rayon
        if (s.genre() == Volume.TUBE && k != s.axe()) { int u = (s.axe() + 1) % 3, w = (s.axe() + 2) % 3, e = rond(tire.haut ? d : -d, pas); e = java.lang.Math.max(e, (mini - java.lang.Math.min(b[u] - a[u], b[w] - a[w])) / 2); for (int i : new int[]{u, w}) e = java.lang.Math.min(e, java.lang.Math.min(a[i], p.mm - b[i])); for (int i : new int[]{u, w}) { a[i] -= e; b[i] += e; } }
        else if (tire.haut) b[k] = Mth.clamp(rond(b[k] + d, pas), a[k] + mini, p.mm); else a[k] = Mth.clamp(rond(a[k] + d, pas), 0, b[k] - mini);
        if (!Arrays.equals(a, s.a()) || !Arrays.equals(b, s.b())) { p.dessin.solides.set(choisi, s.en(a, b)); change(); }
    }
    /** Ce qu'il reste autour d'un cylindre, de chaque côté. */
    private int marge(Croquis.Solide s, int[] a, int[] b) { int u = (s.axe() + 1) % 3, w = (s.axe() + 2) % 3; return java.lang.Math.min(java.lang.Math.min(a[u], p.mm - b[u]), java.lang.Math.min(a[w], p.mm - b[w])); }
    /** On tire plus loin que le cube : il passe à la taille au-dessus, et on continue de tirer. */
    private boolean grandir(boolean dehors) {
        int i = Plan.TAILLES.indexOf(p.mm), vieux = p.mm; if (!dehors || i < 0 || i + 1 >= Plan.TAILLES.size()) return false; int t = Plan.TAILLES.get(i + 1); if (!p.recadrer(t)) return false;
        var s = p.dessin.solides.get(choisi); suivreTaille(vieux); tire = new Tire(tire.axe, tire.haut, s.a().clone(), s.b().clone(), tire.ex, tire.ey); resteX = resteY = 0; change(); dire("Ton bion passe à " + t + " mm"); return true;
    }
    /** Une forme de plus, posée sur la face cliquée ou creusée dedans ; le cube grandit s'il le faut. */
    private void bloc(Touche c) {
        if (p.dessin != null && p.dessin.solides.size() >= Croquis.SOLIDES_MAX) { dire(Croquis.SOLIDES_MAX + " formes au plus"); return; } avant(); p.enDessin(); boolean creux = outil == CREUSER; int k = c.d.getAxis().ordinal(), s = c.d.getAxisDirection().getStep(), cote = java.lang.Math.max(4, p.mm / 4), dep = 0;
        if (!creux && (s > 0 ? c.p[k] + cote > p.mm : c.p[k] - cote < 0)) { int i = Plan.TAILLES.indexOf(p.mm), t = i < 5 ? Plan.TAILLES.get(i + 1) : 0, avantMm = p.mm; if (t == 0 || k == 1 && s < 0 || !p.recadrer(t)) { annuler(); dire("Pas la place de ce côté : tire plutôt une face"); return; } dep = (t - avantMm) / 2; }
        int[] a = new int[3], b = new int[3]; for (int i = 0; i < 3; i++) { double m = c.p[i] + (i == 1 ? 0 : dep); if (i == k) { int v = (int) java.lang.Math.round(m), w = creux ? -s : s; a[i] = w > 0 ? v : v - cote; } else a[i] = rond(m - cote / 2.0, pas()); a[i] = Mth.clamp(a[i], 0, p.mm - cote); b[i] = a[i] + cote; }
        p.dessin.solides.add(new Croquis.Solide(moule == 0 ? Volume.BOITE : moule == 1 ? Volume.TUBE : Volume.BOULE, a, b, 0, k, encre, creux)); quoi = SOLIDE; choisi = p.dessin.solides.size() - 1; outil = TIRER; change();
    }

    // --- les pixels ---------------------------------------------------------------------------------------------------------------------------------
    private int pinceau = 2, bouton; private Cible cible, depart; private Pixels trait; private Volume corpsTrait; private List<double[]> gardes = List.of(); private List<int[]> zone; private double lx, ly; private boolean garde;
    /** Les cases de a à b (non comprise), posées sur le plan de la face visée. */
    private record Cible(int[] a, int[] b, Direction d, int plan) {
        private record Boite(int[] a, int[] b) {}
        List<Boite> jumelles(Plan p) { var l = new ArrayList<>(List.of(new Boite(a, b))); if (p.dessin != null && p.dessin.miroir && a[0] + b[0] != p.mm) l.add(new Boite(new int[]{p.mm - b[0], a[1], a[2]}, new int[]{p.mm - a[0], b[1], b[2]})); return l; }
    }
    /** Ce que toucherait le pinceau ici ; retire : ce qu'il enlèverait. null : rien sous la souris. */
    private Cible cible(Volume v, double mx, double my, boolean retire) {
        var r = rayon(mx, my); var h = v.rayon(new double[]{r[0].x, r[0].y, r[0].z}, new double[]{r[1].x, r[1].y, r[1].z}); if (h == null) return null; int k = h.d().getAxis().ordinal(), s = h.d().getAxisDirection().getStep(), t = pinceau; double w = h.p()[k]; boolean dedans = retire || outil == PEINDRE;
        int plan = java.lang.Math.abs(w - java.lang.Math.round(w)) < .1 ? (int) java.lang.Math.round(w) : (int) (s > 0 == dedans ? java.lang.Math.ceil(w) : java.lang.Math.floor(w)); return au(h.p(), h.d(), plan, dedans);
    }
    private Cible au(double[] h, Direction d, int plan, boolean dedans) { int k = d.getAxis().ordinal(), s = d.getAxisDirection().getStep(), t = pinceau, e = outil == PEINDRE ? 1 : t; int[] a = new int[3], b = new int[3]; for (int i = 0; i < 3; i++) { a[i] = i == k ? s > 0 == dedans ? plan - e : plan : Mth.clamp(java.lang.Math.floorDiv((int) java.lang.Math.floor(h[i]), t) * t, 0, p.mm - t); b[i] = a[i] + (i == k ? e : t); } return new Cible(a, b, d, plan); }
    /** Un bouton pressé sur la forme avec un outil à pixels. false : ce n'est pas pour lui. */
    private boolean pixels(double x, double y, int b) {
        if (outil > PEINDRE || b > 1 || outil >= TIRER && b == 1 || outil == PEINDRE && hasShiftDown()) return false; boolean retire = b == 1; Cible c = cible(corps(), x, y, retire); if (c == null) { lacher(); geste = 1; return true; }
        if (outil == TIRER) { var f = viser(x, y); var h = corps().rayon(point(x, y)[0], point(x, y)[1]); if (f != null && f.solide >= 0 && h != null && dist(f.p, h.p()) < .5 && (p.dessin.pixels == null || p.dessin.pixels.get(c.a[0], c.a[1], c.a[2]) == 0 && etat(h) == 0)) return false; }
        if (outil == LIGNE && !retire) c = prolonge(c, x, y); int k = c.d.getAxis().ordinal(); boolean pose = b == 0 && outil < TIRER; if (pose && coupe > 0 && c.d == Direction.UP && c.plan == (int) hauteur()) { dire("C'est la coupe : relève-la pour ajouter au-dessus"); geste = 9; return true; }
        avant(); p.enDessin(); lacher(); int suite = 8;
        if (pose && (c.a[k] < 0 || c.b[k] > p.mm)) { int i = Plan.TAILLES.indexOf(p.mm), t = i < 5 ? Plan.TAILLES.get(i + 1) : 0, e = (t - p.mm) / 2; if (t == 0 || c.d == Direction.DOWN || !p.recadrer(t)) { annuler(); apres.clear(); dire(c.d == Direction.DOWN ? "C'est le plateau : rien ne va dessous" : "Pas la place de ce côté"); geste = 9; return true; }
            int[] u = {c.a[0] + e, c.a[1], c.a[2] + e}, w = {c.b[0] + e, c.b[1], c.b[2] + e}; c = new Cible(u, w, c.d, c.plan + (k == 1 ? 0 : e)); suivreTaille(t - 2 * e); change(); dire("Ton bion passe à " + t + " mm"); }
        if (p.dessin.pixels == null) p.dessin.pixels = new Pixels(p.mm); corpsTrait = corps(); trait = p.dessin.pixels.copie(); gardes = Croquis.gardes(p, masse()); garde = false; bouton = b; depart = cible = c; lx = x; ly = y; zone = null; resteX = resteY = 0;
        if (outil == REMPLIR || outil == TIRER) { zone = plat(c); if (outil == REMPLIR) { couches(retire ? -pinceau : pinceau); suite = 9; } } else poser(c); geste = suite; fini(); return true;
    }
    private double[][] point(double x, double y) { var r = rayon(x, y); return new double[][]{{r[0].x, r[0].y, r[0].z}, {r[1].x, r[1].y, r[1].z}}; }
    private static double dist(double[] a, double[] b) { return java.lang.Math.hypot(java.lang.Math.hypot(a[0] - b[0], a[1] - b[1]), a[2] - b[2]); }
    /** Le pixel juste sous ce point. */
    private int etat(Volume.Touche h) { double[] q = h.p().clone(); q[h.d().getAxis().ordinal()] -= h.d().getAxisDirection().getStep() * .3; return p.dessin.pixels.get((int) java.lang.Math.floor(q[0]), (int) java.lang.Math.floor(q[1]), (int) java.lang.Math.floor(q[2])); }
    private void fini() { if (garde) dire("Une pièce est là : déplace-la d'abord"); change(); }
    /** La souris avance, bouton tenu. */
    private void suite(double x, double y) {
        if (trait == null) return; boolean retire = bouton == 1;
        if (outil == PIXELS || outil == PEINDRE) { int n = java.lang.Math.max(1, (int) java.lang.Math.ceil(java.lang.Math.hypot(x - lx, y - ly) / 2)); for (int i = 1; i <= n; i++) { Cible c = cible(corpsTrait, lx + (x - lx) * i / n, ly + (y - ly) * i / n, retire); if (c == null || cible != null && Arrays.equals(c.a, cible.a)) continue; cible = c; poser(c); } lx = x; ly = y; fini(); return; }
        int k = depart.d.getAxis().ordinal(), s = depart.d.getAxisDirection().getStep(); var r = point(x, y);
        if (outil == LIGNE) { if (java.lang.Math.abs(r[1][k]) < 1e-3) return; double t = (depart.plan - r[0][k]) / r[1][k]; double[] h = new double[3]; for (int i = 0; i < 3; i++) h[i] = r[0][i] + r[1][i] * t; Cible c = au(h, depart.d, depart.plan, retire); if (Arrays.equals(c.a, cible.a)) return; cible = c; p.dessin.pixels = trait.copie();
            int i = (k + 1) % 3, j = (k + 2) % 3, du = (c.a[i] - depart.a[i]) / pinceau, dv = (c.a[j] - depart.a[j]) / pinceau, n = java.lang.Math.max(1, java.lang.Math.max(java.lang.Math.abs(du), java.lang.Math.abs(dv))); for (int e = 0; e <= n; e++) { int[] a = depart.a.clone(), b = depart.b.clone(); int u = (int) java.lang.Math.round(du * e / (double) n) * pinceau, v = (int) java.lang.Math.round(dv * e / (double) n) * pinceau; a[i] += u; b[i] += u; a[j] += v; b[j] += v; int m = retire ? 0 : creux(a, b, k, s); a[k] -= s * m; b[k] -= s * m; poser(new Cible(a, b, c.d, c.plan)); } fini(); }
        if (outil == TIRER && zone != null) { Vector3f e = q.transform(new Vector3f(k == 0 ? s : 0, k == 1 ? s : 0, k == 2 ? s : 0)).mul(echelle() / p.mm); double l = java.lang.Math.max(e.x * e.x + e.y * e.y, .02), d = ((x - lx) * e.x - (y - ly) * e.y) / l; int n = rond(d, pinceau), max = s > 0 ? p.mm - depart.plan : depart.plan; if (n > max) { n = max; dire("Prends une plus grande taille pour aller plus loin"); } p.dessin.pixels = trait.copie(); couches(n); fini(); }
    }
    /** Une ligne qui part d'un pixel posé le prolonge, sur la face où il est collé. */
    private Cible prolonge(Cible c, double x, double y) {
        if (p.dessin == null || p.dessin.pixels == null) return c; var o = point(x, y); var h = corps().rayon(o[0], o[1]); if (h == null) return c; int e = etat(h); if (e <= 0 || e >= Pixels.PEINT) return c;
        double[] q = h.p().clone(); q[h.d().getAxis().ordinal()] -= h.d().getAxisDirection().getStep() * .3; for (int i = 0; i < 3; i++) q[i] = java.lang.Math.floor(q[i]) + .5;
        for (int m = 1; m <= 8; m++) for (Direction d : Direction.values()) { double[] z = q.clone(); int k = d.getAxis().ordinal(), s = d.getAxisDirection().getStep(); z[k] -= s * m; if (corps().nu(z[0], z[1], z[2])) return au(q, d, (int) java.lang.Math.round(z[k] + s * .5), false); } return c;
    }
    /** La ligne suit la surface : de combien reculer pour toucher la forme (8 mm au plus ; plus loin, c'est un pont). */
    private int creux(int[] a, int[] b, int k, int s) { double[] q = new double[3]; for (int i = 0; i < 3; i++) q[i] = (a[i] + b[i]) / 2.; for (int m = 0; m <= 8; m++) { q[k] = (s > 0 ? a[k] : b[k]) - s * (m + .3); if (corpsTrait.plein(q[0], q[1], q[2])) return m; } return 0; }
    /** Toutes les cases de 1 mm du même plat que celle-ci, d'un seul tenant. */
    private List<int[]> plat(Cible c) {
        int k = c.d.getAxis().ordinal(), s = c.d.getAxisDirection().getStep(), i = (k + 1) % 3, j = (k + 2) % 3; List<int[]> l = new ArrayList<>(); BitSet vu = new BitSet(p.mm * p.mm); ArrayDeque<int[]> f = new ArrayDeque<>(); for (int u = c.a[i]; u < c.b[i]; u++) for (int v = c.a[j]; v < c.b[j]; v++) f.add(new int[]{u, v}); double[] q = new double[3];
        while (!f.isEmpty()) { int[] z = f.poll(); if (z[0] < 0 || z[1] < 0 || z[0] >= p.mm || z[1] >= p.mm || vu.get(z[0] * p.mm + z[1])) continue; vu.set(z[0] * p.mm + z[1]); q[i] = z[0] + .5; q[j] = z[1] + .5; q[k] = c.plan - s * .3; if (!corpsTrait.plein(q[0], q[1], q[2])) continue; q[k] = c.plan + s * .3; if (corpsTrait.plein(q[0], q[1], q[2]) && !(coupe > 0 && k == 1)) continue; l.add(z); f.add(new int[]{z[0] + 1, z[1]}); f.add(new int[]{z[0] - 1, z[1]}); f.add(new int[]{z[0], z[1] + 1}); f.add(new int[]{z[0], z[1] - 1}); } return l;
    }
    /** Tant d'épaisseurs sur ce plat ; négatif : creusées dedans. */
    private void couches(int n) { int k = depart.d.getAxis().ordinal(), s = depart.d.getAxisDirection().getStep(), i = (k + 1) % 3, j = (k + 2) % 3; int[] c = new int[3]; for (int[] z : zone) for (int e = 0; e < java.lang.Math.abs(n); e++) { c[i] = z[0]; c[j] = z[1]; c[k] = depart.plan + (s > 0 ? n > 0 ? e : -1 - e : n > 0 ? -1 - e : e); pixel(c[0], c[1], c[2], n < 0, false); } }
    private void poser(Cible c) { boolean fin = c.b[0] - c.a[0] < 8 || outil != PIXELS; for (int y = c.a[1]; y < c.b[1]; y++) for (int z = c.a[2]; z < c.b[2]; z++) for (int x = c.a[0]; x < c.b[0]; x++) pixel(x, y, z, bouton == 1, fin); }
    private void pixel(int x, int y, int z, boolean retire, boolean fin) { une(x, y, z, retire, fin); if (p.dessin.miroir && 2 * x + 1 != p.mm) une(p.mm - 1 - x, y, z, retire, fin); }
    private void une(int x, int y, int z, boolean retire, boolean fin) {
        if ((x | y | z) < 0 || x >= p.mm || y >= p.mm || z >= p.mm || coupe > 0 && y >= hauteur()) return; for (double[] g : gardes) if (x + .99 > g[0] && y + .99 > g[1] && z + .99 > g[2] && x + .01 < g[3] && y + .01 < g[4] && z + .01 < g[5]) { garde = true; return; }
        Pixels t = p.dessin.pixels; byte v = t.get(x, y, z); boolean pose = v > 0 && v < Pixels.PEINT; if (outil == PEINDRE) { if (v != Pixels.RETIRE) t.poser(x, y, z, (byte) (pose ? encre : corpsTrait.nu(x + .5, y + .5, z + .5) ? Pixels.PEINT + encre : 0)); return; }
        int n = 0, max = fin ? 9 : 1; for (int i = 0; i < max; i++) if (corpsTrait.nu(x + (i == 0 ? .5 : (i & 1) == 0 ? .1 : .9), y + (i == 0 ? .5 : (i & 2) == 0 ? .1 : .9), z + (i == 0 ? .5 : (i & 4) == 0 ? .1 : .9))) n++;
        if (retire) t.poser(x, y, z, n > 0 || !fin && !pose ? Pixels.RETIRE : 0); else if (n == max && v == Pixels.RETIRE) t.poser(x, y, z, (byte) (Pixels.PEINT + encre)); else if (n < max || !fin) t.poser(x, y, z, (byte) encre);
    }

    // --- 2 les pièces ----------------------------------------------------------------------------------------------------------------------
    private static final List<Catalogue.Piece> POSABLES = Catalogue.PIECES.values().stream().filter(c -> c.mm() != null && !c.fait().equals("contact")).toList();
    /** Ce qu'on peut glisser : ce qui se pose sur une face, les circuits du sac, puis les composants. */
    private List<Tenu> tiroir() {
        List<Tenu> l = new ArrayList<>(); l.add(new Tenu("Connecteur", "28 mm, aimanté", Ecrans.objet("nexus", "connecteur"), null, new Croquis.Ajout(Croquis.CONNECTEUR, Direction.UP, 0, 0, Connecteur.PLAT), null)); if (p.mm >= 64) l.add(new Tenu("Connecteur, couronne", "64 mm · à dents", Ecrans.objet("nexus", "connecteur"), null, new Croquis.Ajout(Croquis.CONNECTEUR, Direction.UP, 0, 0, Connecteur.GRAND), null)); l.add(new Tenu("Petit connecteur", "16 mm · à clés", Ecrans.objet("nexus", "connecteur"), null, new Croquis.Ajout(Croquis.CONNECTEUR, Direction.UP, 0, 0, Connecteur.PETIT), null));
        l.add(new Tenu("Trou USB-C", "avec sa prise", ItemStack.EMPTY, null, new Croquis.Ajout(Croquis.USB, Direction.UP, 0, 0, 0), null)); l.add(new Tenu("Trou rond", "câble, vis, son", ItemStack.EMPTY, null, new Croquis.Ajout(Croquis.TROU, Direction.UP, 0, 0, 6), null)); l.add(new Tenu("Quatre pieds", "aux coins", ItemStack.EMPTY, null, new Croquis.Ajout(Croquis.PIEDS, Direction.UP, 0, 0, 0), null));
        Set<String> vus = new HashSet<>(); for (ItemStack s : minecraft.player.getInventory().items) if (s.is(Registre.PIECE.get()) && s.getItem() instanceof BionItem b && Circuit.de(b.id(s)) instanceof Circuit c && vus.add(b.id(s))) { var k = CARTES.computeIfAbsent(b.id(s), z -> Croquis.Carte.de(s.getHoverName().getString(), z, c)); l.add(new Tenu(k.nom(), "circuit · " + k.trous().size() + " trous de vis", s, null, null, k)); }
        for (var c : POSABLES) { ItemStack o = Ecrans.objet("nexus", c.id()); l.add(new Tenu(c.nom(), c.mm()[0] + "×" + c.mm()[2] + "×" + c.mm()[1], o, c.id(), null, null)); } return l;
    }
    private static final Map<String, Croquis.Carte> CARTES = new HashMap<>();
    private void pieces(GuiGraphics g, int mx, int my, int bas) {
        int x = gx + 8, y = gy + 27, rangs = (bas - y - 14) / 22; titre(g, "Glisse sur une face", x, y); var l = tiroir(); defile = Mth.clamp(defile, 0, java.lang.Math.max(0, l.size() - rangs));
        for (int i = defile; i < l.size() && i < defile + rangs; i++) { var c = l.get(i); int b = y + 11 + (i - defile) * 22; boolean s = mx >= x && mx < x + G && my >= b && my < b + 20 && geste == 0; g.fill(x, b, x + G, b + 20, s ? Ecrans.SURVOL : Ecrans.CARTE); g.renderOutline(x, b, G, 20, c.ajout != null ? 0xFF4A5470 : Ecrans.TRAIT); if (!c.objet.isEmpty()) g.renderItem(c.objet, x + 2, b + 2); else icone(g, c.ajout.genre(), x + 10, b + 10);
            serre(g, c.nom, x + 21, b + 2, G - 24, Ecrans.CLAIR); serre(g, c.note, x + 21, b + 11, G - 24, SOMBRE); if (c.composant != null) { int k = Etabli.compter(minecraft.player, c.objet.getItem()); droite(g, "" + k, x + G - 3, b + 11, k > 0 ? Ecrans.VERT : SOMBRE); }
            zones.add(new Zone(x, b, G, 20, () -> { tenu = c; geste = 6; })); }
        if (l.size() > rangs) { int h = rangs * 22 - 2, b = h * rangs / l.size(); g.fill(x + G + 1, y + 11 + (h - b) * defile / (l.size() - rangs), x + G + 3, y + 11 + (h - b) * defile / (l.size() - rangs) + b, Ecrans.VIF); }
        int d = gx + larg - 8 - G; volume(g, mx, my, x + G + 6, y, larg - 2 * G - 28, bas - y - 6, true); if (tenu instanceof Tenu z) { g.pose().pushPose(); g.pose().translate(0, 0, 400); if (!z.objet.isEmpty()) g.renderItem(z.objet, mx - 8, my - 8); else icone(g, z.ajout.genre(), mx, my); g.pose().popPose(); }
        List<Runnable> clic = new ArrayList<>(); List<String> noms = new ArrayList<>(); List<Integer> teintes = new ArrayList<>(); if (p.dessin != null) { for (int i = 0; i < p.dessin.ajouts.size(); i++) { int k = i; var a = p.dessin.ajouts.get(i); noms.add(Croquis.nom(a).replaceFirst("^(Le|Les) ", "").replaceFirst("^(petit )?connecteur.+couronne", "couronne").replace("petit connecteur", "petit") + " · " + Croquis.cote(a.face())); clic.add(() -> prendre(AJOUT, k)); teintes.add(quoi == AJOUT && choisi == i ? Ecrans.VIF : Ecrans.CLAIR); } if (p.dessin.carte != null) { noms.add(p.dessin.carte.nom()); clic.add(() -> prendre(CARTE, 0)); teintes.add(quoi == CARTE ? Ecrans.VIF : Ecrans.CLAIR); } }
        for (int i = 0; i < p.composants.size(); i++) { int k = i; noms.add(p.composants.get(i).piece().nom()); clic.add(() -> prendre(COMPO, k)); teintes.add(soucis().stream().anyMatch(s -> s.bloque() && s.composant() == k) ? ROUGE : quoi == COMPO && choisi == i ? Ecrans.VIF : Ecrans.CLAIR); }
        titre(g, "Dessus et dedans · " + noms.size(), d, y); int place = (bas - y - 118) / 12; for (int i = 0; i < noms.size() && i < place; i++) { int b = y + 11 + i * 12; serre(g, noms.get(i), d, b, G - 4, teintes.get(i)); zones.add(new Zone(d - 2, b - 1, G + 2, 11, clic.get(i))); }
        int b = bas - 100; if (p.dessin == null && a != null && !a.clips.isEmpty() && quoi == RIEN) { t(g, a.clips.size() + " connecteurs posés seuls", d, b + 40, SOMBRE); bouton(g, mx, my, d, b + 52, G, 14, "Les déplacer", true, false, () -> { avant(); p.enDessin(); }); } if (quoi == RIEN) { t(g, "Clique une pièce", d, b + 74, SOMBRE); t(g, "pour la déplacer", d, b + 84, SOMBRE); return; } if (quoi == COMPO && choisi >= p.composants.size() || quoi == AJOUT && choisi >= p.dessin.ajouts.size() || quoi == CARTE && p.dessin.carte == null) { lacher(); return; }
        g.fill(d - 2, b - 4, d + G, b - 3, Ecrans.TRAIT);
        if (quoi == AJOUT) { var a = p.dessin.ajouts.get(choisi); serre(g, Croquis.nom(a).replaceFirst("^(Le|Les) ", ""), d, b, G - 4, Ecrans.VIF); if (a.genre().equals(Croquis.TROU)) regle(g, mx, my, d, b + 14, "Taille", a.taille() + " mm", a.taille() > 1, a.taille() < java.lang.Math.min(100, p.mm - 2), k -> { avant(); p.dessin.ajouts.set(choisi, new Croquis.Ajout(a.genre(), a.face(), a.u(), a.v(), Mth.clamp(a.taille() + k * (hasShiftDown() ? 5 : 1), 1, 100))); }); if (a.genre().equals(Croquis.USB)) bouton(g, mx, my, d, b + 14, 54, 14, "Tourner", true, false, () -> { avant(); p.dessin.ajouts.set(choisi, new Croquis.Ajout(a.genre(), a.face(), a.u(), a.v(), 1 - a.taille())); }); if (a.genre().equals(Croquis.CONNECTEUR)) { t(g, "Il fait ses trous de vis,", d, b + 14, Ecrans.GRIS); t(g, "sa place, ses plots", d, b + 24, Ecrans.GRIS); } bouton(g, mx, my, d, b + 39, 54, 14, "Retirer", true, false, this::retirer); t(g, "Glisse-le d'une face", d, b + 74, SOMBRE); t(g, "à l'autre", d, b + 84, SOMBRE); return; }
        if (quoi == CARTE) { var c = p.dessin.carte; serre(g, c.nom(), d, b, G - 4, Ecrans.VIF); t(g, c.dim(0) + "×" + c.dim(2) + "×" + c.dim(1) + " mm", d, b + 11, Ecrans.GRIS); bouton(g, mx, my, d, b + 23, 56, 14, "Tourner", true, false, () -> tourner(false)); bouton(g, mx, my, d + 58, b + 23, 56, 14, "Basculer", true, false, () -> tourner(true)); bouton(g, mx, my, d + 58, b + 39, 56, 14, "Retirer", true, false, this::retirer); t(g, c.trous().size() + " plots de vis", d, b + 60, Ecrans.GRIS); }
        else { var c = p.composants.get(choisi); serre(g, c.piece().nom(), d, b, G - 4, Ecrans.VIF); t(g, c.dim(0) + "×" + c.dim(2) + "×" + c.dim(1) + " mm · " + c.piece().grammes() + " g", d, b + 11, Ecrans.GRIS);
            bouton(g, mx, my, d, b + 23, 56, 14, "Tourner", true, false, () -> tourner(hasShiftDown())); bouton(g, mx, my, d + 58, b + 23, 56, 14, "Basculer", true, false, () -> tourner(true)); bouton(g, mx, my, d, b + 39, 56, 14, "À fleur", true, false, () -> { avant(); p.affleurer(choisi); }); bouton(g, mx, my, d + 58, b + 39, 56, 14, "Retirer", true, false, this::retirer); if (p.dessin != null && p.dessin.paroi > 0 && !c.piece().puce().isEmpty()) bouton(g, mx, my, d, b + 55, G, 14, "Logement", true, p.dessin.caler, () -> { avant(); p.dessin.caler = !p.dessin.caler; }); }
        t(g, "Glisser : déplacer", d, b + 74, SOMBRE); t(g, "Maj + molette : fond", d, b + 84, SOMBRE);
    }
    private static void icone(GuiGraphics g, String genre, int x, int y) { if (genre.equals(Croquis.USB)) { g.renderOutline(x - 6, y - 3, 12, 6, Ecrans.CLAIR); g.fill(x - 3, y, x + 3, y + 1, Ecrans.VIF); } else if (genre.equals(Croquis.TROU)) { g.renderOutline(x - 4, y - 5, 8, 10, Ecrans.CLAIR); g.renderOutline(x - 5, y - 4, 10, 8, Ecrans.CLAIR); g.fill(x - 4, y - 4, x + 4, y + 4, FOND); } else for (int i = 0; i < 4; i++) { int a = x + (i % 2 == 0 ? -6 : 3), b = y + (i < 2 ? -6 : 3); g.fill(a, b, a + 3, b + 3, Ecrans.CLAIR); } }
    private void prendre(int q, int k) { quoi = q; choisi = k; }
    /** Posé là où on l'a lâché ; sans endroit, à sa meilleure place. */
    private void apporter(Tenu t, Touche c) {
        avant(); boolean ok = true;
        if (t.composant != null) {
            if (p.composants.size() >= Plan.COMPOSANTS_MAX) { annuler(); dire(Plan.COMPOSANTS_MAX + " composants au plus"); return; } var z = c == null || p.dessin == null ? null : Croquis.contre(p, masse(), t.composant, c.d, coord(c, 1), coord(c, 2)); if (z != null) p.composants.add(Croquis.ecarter(p, masse(), z)); else if (!p.ajouter(t.composant)) { auMilieu(t.composant); dire("Pas de place pour " + t.nom + " : agrandis ou creuse"); } prendre(COMPO, p.composants.size() - 1); change(); return; }
        p.enDessin(); change(); Direction f = c == null ? Direction.DOWN : c.d; int u = c == null ? p.mm / 2 : coord(c, 1), v = c == null ? p.mm / 2 : coord(c, 2);
        if (t.carte != null) { var z = Croquis.contre(p, masse(), t.carte, f, u, v); if (z == null) ok = false; else { p.dessin.carte = z; prendre(CARTE, 0); } }
        else { if (c == null && !t.ajout.genre().equals(Croquis.PIEDS)) for (Direction d : new Direction[]{Direction.DOWN, Direction.SOUTH, Direction.NORTH, Direction.EAST, Direction.WEST, Direction.UP}) if (p.dessin.ajouts.stream().noneMatch(x -> x.face() == d)) { f = d; break; } if (p.dessin.ajouts.size() >= Croquis.AJOUTS_MAX || Double.isNaN(masse().surface(f, u, v))) ok = false; else { p.dessin.ajouts.add(masse().glisser(new Croquis.Ajout(t.ajout.genre(), f, u, v, t.ajout.taille()))); prendre(AJOUT, p.dessin.ajouts.size() - 1); ecarter(); } }
        if (!ok) { annuler(); dire("Pas de face là"); } change();
    }
    /** Un composant lâché dehors, dans un autre ou sur les vis d'un connecteur va à la place libre la plus proche. Maj : il reste où il est. */
    private void ecarter() {
        if (p.dessin == null || quoi != COMPO && quoi != AJOUT) return;
        for (int i = 0; i < p.composants.size(); i++) if (quoi == AJOUT || i == choisi) { Plan s = p.copie(); var z = s.composants.remove(i); p.composants.set(i, Croquis.ecarter(s, new Croquis.Masse(s), z)); }
    }
    /** Où sur la face, en mm ; près du milieu, au milieu. */
    private int coord(Touche c, int i) { double v = c.p[(c.d.getAxis().ordinal() + i) % 3]; return hasShiftDown() || java.lang.Math.abs(v - p.mm / 2.0) > p.mm / 20.0 ? Mth.clamp((int) java.lang.Math.round(v), 0, java.lang.Math.min(128, p.mm)) : p.mm / 2; }
    /** Une pièce de face suit la souris, d'une face à l'autre. */
    private void suivre(double x, double y) { Touche c = viser(x, y); if (c == null || choisi >= p.dessin.ajouts.size()) return; var a = p.dessin.ajouts.get(choisi); var b = masse().glisser(new Croquis.Ajout(a.genre(), c.d, coord(c, 1), coord(c, 2), a.taille())); if (!a.equals(b)) { p.dessin.ajouts.set(choisi, b); change(); } }
    /** Ce qu'on touche du doigt : une pièce sur une face, sinon le premier composant ou circuit sous la souris. */
    private void choisir(double mx, double my) {
        lacher(); Touche c = viser(mx, my); if (c != null && p.dessin != null) for (int i = 0; i < p.dessin.ajouts.size(); i++) { var a = p.dessin.ajouts.get(i); int k = a.face().getAxis().ordinal(); if (a.face() == c.d && !a.genre().equals(Croquis.PIEDS) && java.lang.Math.hypot(c.p[(k + 1) % 3] - a.u(), c.p[(k + 2) % 3] - a.v()) <= a.rayon() + 1) { prendre(AJOUT, i); return; } }
        var r = rayon(mx, my); double mieux = 1e9; for (int i = 0; i < p.composants.size(); i++) { var z = p.composants.get(i); double t = entre(r, new double[]{z.min(0), z.min(1), z.min(2)}, new double[]{z.max(0), z.max(1), z.max(2)}); if (t < mieux) { mieux = t; prendre(COMPO, i); } } if (p.dessin != null && p.dessin.carte != null) for (float[] b : p.dessin.carte.placees()) { double t = entre(r, new double[]{b[0], b[1], b[2]}, new double[]{b[3], b[4], b[5]}); if (t < mieux) { mieux = t; prendre(CARTE, 0); } }
    }
    private static double entre(Vector3f[] r, double[] a, double[] b) { double t0 = -1e9, t1 = 1e9; for (int i = 0; i < 3; i++) { double o = r[0].get(i), d = r[1].get(i); if (java.lang.Math.abs(d) < 1e-9) { if (o < a[i] || o > b[i]) return 1e9; continue; } double u = (a[i] - o) / d, v = (b[i] - o) / d; t0 = java.lang.Math.max(t0, java.lang.Math.min(u, v)); t1 = java.lang.Math.min(t1, java.lang.Math.max(u, v)); } return t0 <= t1 ? t0 : 1e9; }
    private void retirer() { if (quoi == RIEN) return; avant(); switch (quoi) { case SOLIDE -> p.dessin.solides.remove(choisi); case AJOUT -> p.dessin.ajouts.remove(choisi); case COMPO -> p.composants.remove(choisi); default -> p.dessin.carte = null; } lacher(); change(); }
    /** Un quart de tour autour de la verticale, ou basculé vers l'avant ; son milieu ne bouge pas. */
    private void tourner(boolean bascule) {
        if (quoi != COMPO && quoi != CARTE) return; avant(); var h = bascule ? new Quaternionf().rotationX((float) java.lang.Math.PI / 2) : new Quaternionf().rotationY((float) java.lang.Math.PI / 2); int[] m = new int[3];
        if (quoi == CARTE) { var c = p.dessin.carte; int r = Rot.proche(h.mul(Rot.q(c.rot()))); var d = c.en(m, r); for (int a = 0; a < 3; a++) m[a] = java.lang.Math.floorDiv(2 * c.ou()[a] + c.dim(a) - d.dim(a), 2); p.dessin.carte = c.en(m, r); return; }
        var c = p.composants.get(choisi); var d = new Plan.Compo(c.id(), 0, 0, 0, Rot.proche(h.mul(Rot.q(c.rot())))); for (int a = 0; a < 3; a++) m[a] = java.lang.Math.floorDiv(c.min(a) + c.max(a) - d.dim(a), 2); p.composants.set(choisi, d.en(m));
    }
    /** L'axe de la boîte le plus proche de cette direction de l'écran, et son sens. */
    private int[] axe(float x, float y, float z, int sauf) { Vector3f v = new Quaternionf(q).invert().transform(new Vector3f(x, y, z)); int m = -1; for (int a = 0; a < 3; a++) if (a != sauf && (m < 0 || java.lang.Math.abs(v.get(a)) > java.lang.Math.abs(v.get(m)))) m = a; return new int[]{m, v.get(m) < 0 ? -1 : 1}; }
    /** Pousse ce qui est choisi de tant de mm sur cet axe. */
    private void pousser(int[] a, int de) {
        if (de == 0) return; int k = a[0]; de *= a[1];
        if (quoi == SOLIDE) { var s = p.dessin.solides.get(choisi); int[] c = s.a().clone(), d = s.b().clone(); de = Mth.clamp(de, -c[k], p.mm - d[k]); c[k] += de; d[k] += de; p.dessin.solides.set(choisi, s.en(c, d)); }
        else if (quoi == COMPO) { var c = p.composants.get(choisi); int[] m = {c.x(), c.y(), c.z()}; m[k] = Mth.clamp(m[k] + de, -c.dim(k) / 2, p.mm - c.dim(k) / 2); p.composants.set(choisi, c.en(m)); }
        else if (quoi == CARTE) { var c = p.dessin.carte; int[] m = c.ou().clone(); m[k] = Mth.clamp(m[k] + de, -c.dim(k) / 2, p.mm - c.dim(k) / 2); p.dessin.carte = c.en(m, c.rot()); } else return; change();
    }

    // --- 3 le comportement ------------------------------------------------------------------------------------------------------------------------
    private static final int BL = 118, BH = 27;
    private static int teinte(Programme.Sorte s) { return s.partie() == 0 ? Ecrans.VIF : s.partie() == 1 ? BLEU : Ecrans.VERT; }
    private void comportement(GuiGraphics g, int mx, int my, int bas) {
        int x = gx + 8, y = gy + 27; String dit = ""; int sortes = Programme.Sorte.values().length, pas = Mth.clamp((bas - y - 42) / sortes, 12, 14), trop = 42 + sortes * pas - (bas - y); defile = Mth.clamp(defile, 0, java.lang.Math.max(0, (trop + pas - 1) / pas)); y -= defile * pas; int tete = gy + 27;
        for (int partie = 0; partie < 3; partie++) { if (y >= tete && y + 9 < bas) titre(g, new String[]{"Quand…", "Entre les deux", "Il fait"}[partie], x, y); y += 10;
            for (var s : Programme.Sorte.values()) { if (s.partie() != partie) continue; if (y < tete || y + pas > bas) { y += pas; continue; } String m = p.manque(s); boolean sur = mx >= x && mx < x + G + 18 && my >= y && my < y + pas - 1; g.fill(x, y, x + G + 18, y + pas - 1, sur && m == null ? Ecrans.SURVOL : Ecrans.CARTE); g.fill(x, y, x + 2, y + pas - 1, m == null ? teinte(s) : 0xFF2A3350); serre(g, s.nom, x + 6, y + (pas > 12 ? 3 : 2), G + 10, m == null ? Ecrans.CLAIR : 0xFF4A5470); if (sur && m != null) dit = "Il faut " + m;
                if (m == null && p.blocs.size() < Plan.BLOCS_MAX) zones.add(new Zone(x, y, G + 18, pas - 1, () -> poser(s))); y += pas; } y += 4; }
        vx = x + G + 24; vy = gy + 27; vl = larg - G - 40; vh = bas - vy - 6; g.fill(vx, vy, vx + vl, vy + vh, FOND); g.renderOutline(vx, vy, vl, vh, Ecrans.TRAIT); g.enableScissor(vx + 1, vy + 1, vx + vl - 1, vy + vh - 1);
        for (int i = vx + 12; i < vx + vl; i += 16) for (int j = vy + 12; j < vy + vh; j += 16) g.fill(i, j, i + 1, j + 1, 0xFF1B2236);
        for (var b : p.blocs) for (int k : b.vers()) { var c = p.blocs.get(k); lien(g, vx + b.x() + BL, vy + b.y() + BH / 2, vx + c.x(), vy + c.y() + BH / 2, teinte(b.sorte())); }
        if (geste == 5 && bloc >= 0) { var b = p.blocs.get(bloc); lien(g, vx + b.x() + BL, vy + b.y() + BH / 2, mx, my, Ecrans.CLAIR); }
        for (int i = 0; i < p.blocs.size(); i++) { var b = p.blocs.get(i); int a = vx + b.x(), c = vy + b.y(), k = i, t = teinte(b.sorte()); boolean mal = soucis().stream().anyMatch(s -> s.bloque() && s.bloc() == k), sur = i == surBloc(mx, my); g.fill(a, c, a + BL, c + BH, sur ? Ecrans.SURVOL : Ecrans.CARTE); g.renderOutline(a, c, BL, BH, mal ? ROUGE : sur ? t : Ecrans.TRAIT); g.fill(a, c, a + BL, c + 2, t);
            String v = b.sorte().valeur(b.p()); serre(g, b.sorte().nom, a + 6, c + (v.isEmpty() ? 11 : 5), BL - 10, Ecrans.CLAIR); if (!v.isEmpty()) { t(g, v, a + 6, c + 16, t); t(g, "-", a + BL - 28, c + 16, Ecrans.GRIS); t(g, "+", a + BL - 15, c + 16, Ecrans.GRIS); }
            if (!b.sorte().quand) g.fill(a - 3, c + BH / 2 - 3, a + 3, c + BH / 2 + 3, Ecrans.GRIS); g.fill(a + BL - 3, c + BH / 2 - 3, a + BL + 3, c + BH / 2 + 3, t); }
        g.disableScissor(); if (p.blocs.isEmpty()) { String s = "Choisis un « Quand… » à gauche, puis ce qu'il fait"; t(g, s, vx + (vl - font.width(s)) / 2, vy + vh / 2, Ecrans.GRIS); }
        t(g, dit.isEmpty() ? "Tire la prise de droite vers un autre bloc pour relier · Molette : régler · Clic droit : enlever" : dit, vx + 6, vy + vh - 11, dit.isEmpty() ? SOMBRE : Ecrans.VIF);
    }
    private void lien(GuiGraphics g, int a, int b, int c, int d, int t) {
        if (c >= a + 6) { int m = (a + c) / 2; trait(g, a, b, m, b, t); trait(g, m, b, m, d, t); trait(g, m, d, c, d, t); return; }
        int m = java.lang.Math.max(b, d) + BH / 2 + 6; trait(g, a, b, a + 8, b, t); trait(g, a + 8, b, a + 8, m, t); trait(g, a + 8, m, c - 8, m, t); trait(g, c - 8, m, c - 8, d, t); trait(g, c - 8, d, c, d, t);
    }
    private static void trait(GuiGraphics g, int a, int b, int c, int d, int t) { g.fill(java.lang.Math.min(a, c), java.lang.Math.min(b, d), java.lang.Math.max(a, c) + 1, java.lang.Math.max(b, d) + 1, t); }
    private int surBloc(double mx, double my) { for (int i = p.blocs.size() - 1; i >= 0; i--) { var b = p.blocs.get(i); if (mx >= vx + b.x() - 4 && mx < vx + b.x() + BL + 5 && my >= vy + b.y() && my < vy + b.y() + BH) return i; } return -1; }
    /** À la suite du dernier bloc s'il peut le suivre, et déjà relié : le cas le plus courant ne demande aucun fil. */
    private void poser(Programme.Sorte s) {
        if (s.quand) defile = 99; /* la suite, « Il fait », est en bas de la liste */ avant(); int k = p.blocs.size(), x = 10, y = 10; int d = k - 1; if (!s.quand && d >= 0) { var b = p.blocs.get(d); x = b.x() + BL + 24; y = b.y(); if (x + BL > vl) { x = 10; y = b.y() + BH + 14; } if (b.vers().size() < Plan.LIENS_MAX) { var l = new ArrayList<>(b.vers()); l.add(k); p.blocs.set(d, new Plan.Bloc(b.sorte(), b.p(), b.x(), b.y(), List.copyOf(l))); } }
        for (int e = 0; e < 40 && occupe(x, y); e++) { y += BH + 14; if (y + BH > vh - 14) { y = 10; x += 30; } } p.blocs.add(new Plan.Bloc(s, s.defaut, Mth.clamp(x, 6, java.lang.Math.max(6, vl - BL - 6)), Mth.clamp(y, 4, java.lang.Math.max(4, vh - BH - 14)), List.of()));
    }
    private boolean occupe(int x, int y) { for (var b : p.blocs) if (java.lang.Math.abs(b.x() - x) < BL + 8 && java.lang.Math.abs(b.y() - y) < BH + 4) return true; return false; }
    private void enlever(int i) { avant(); p.blocs.remove(i); for (int k = 0; k < p.blocs.size(); k++) { var b = p.blocs.get(k); p.blocs.set(k, new Plan.Bloc(b.sorte(), b.p(), b.x(), b.y(), b.vers().stream().filter(v -> v != i).map(v -> v > i ? v - 1 : v).toList())); } bloc = -1; }
    private void regler(int i, int sens) {
        var b = p.blocs.get(i); var s = b.sorte(); if (s.min == s.max) return; int v = b.p(), pas = !s.duree() ? hasShiftDown() ? 10 : 1 : v + (sens < 0 ? -1 : 0) < 20 ? 1 : v + (sens < 0 ? -1 : 0) < 100 ? 5 : v < 600 ? 10 : 600; if (s.duree() && hasShiftDown()) pas *= 5;
        v = Mth.clamp(v + sens * pas, s.min, s.max); if (s.duree() && v >= 20 && pas >= 5) v = java.lang.Math.round(v / (float) pas) * pas; p.blocs.set(i, new Plan.Bloc(s, Mth.clamp(v, s.min, s.max), b.x(), b.y(), b.vers())); change();
    }

    // --- 4 fabriquer ------------------------------------------------------------------------------------------------------------------------------
    private void fabriquer(GuiGraphics g, int mx, int my, int bas) {
        int x = gx + 8, y = gy + 27, l = G + 40; titre(g, "Nom", x, y); y += 30; serre(g, "Version " + p.version + (p.auteurs.isEmpty() ? "" : " · " + String.join(", puis ", p.auteurs)), x, y, l, Ecrans.GRIS); y += 11; t(g, "● seulement une idée", x, y, 0xFF9A8CFF); y += 15;
        if (a == null) return; var b = a.besoin; boolean tout = true; titre(g, n > 1 ? "Pour " + n : "Il faut", x, y); y += 11; int reste = java.lang.Math.max(3, (bas - y - 62) / 11), k = 0;
        String forme = a.forme; boolean faites = false; for (ItemStack s : minecraft.player.getInventory().items) faites |= s.getCount() >= n && Etabli.coqueDe(s).equals(forme);
        ItemStack elec = p.libre() ? Etabli.brasee(minecraft.player, p, n) : Etabli.brasee(minecraft.player, a.besoin, n); boolean aSoi = p.libre();
        if (aSoi) { b = new LinkedHashMap<>(b); for (String i : p.dessin.carte.ids()) b.merge(i, -1, Integer::sum); tout = !elec.isEmpty(); } else if (!elec.isEmpty()) b = Etabli.reste(a.besoin, elec); if ((aSoi || !elec.isEmpty()) && k++ < reste) { serre(g, n + (aSoi ? " " + p.dessin.carte.nom() : " Électronique brasée"), x, y, l - 14, Ecrans.CLAIR); droite(g, elec.isEmpty() ? "0/" + n : "✔", x + l, y, elec.isEmpty() ? ROUGE : Ecrans.VERT); y += 11; }
        for (var e : b.entrySet()) { if (e.getValue() < 1) continue; if (faites && e.getKey().equals("coque")) { if (k++ < reste) { serre(g, n + " Coque sortie de l'imprimante", x, y, l - 14, Ecrans.CLAIR); droite(g, "✔", x + l, y, Ecrans.VERT); y += 11; } continue; } int a = Etabli.compter(minecraft.player, Ecrans.objet("nexus", e.getKey()).getItem()), f = e.getValue() * n; tout &= a >= f; if (k++ >= reste) continue; serre(g, f + " " + Catalogue.PIECES.get(e.getKey()).nom(), x, y, l - 34, Ecrans.CLAIR); droite(g, a >= f ? "✔" : a + "/" + f, x + l, y, a >= f ? Ecrans.VERT : ROUGE); y += 11; }
        if (!a.clips.isEmpty() && k < reste) { t(g, "● " + a.clips.size() + (a.clips.size() > 1 ? " connecteurs" : " connecteur") + ", à l'essai", x, y, 0xFFEBA03C); y += 11; k++; } for (var e : a.vis.entrySet()) if (k < reste) { serre(g, e.getValue() * n + " " + e.getKey().replaceAll(",.*| \\(.*", ""), x, y, l, SOMBRE); y += 11; k++; } if (k > reste) t(g, "… " + (k - reste) + " autres", x, y, SOMBRE); boolean libre = minecraft.player.hasInfiniteMaterials(), faux = !pret() || a.faux; int f = bas - 56;
        t(g, a.prix + " cr · " + a.grammes + " g · " + p.mA() + " mA" + (p.mAh() > 0 && p.mA() > 0 ? " · " + heures(p.mAh() / (double) p.mA()) : ""), x, f, Ecrans.GRIS);
        bouton(g, mx, my, x, f + 12, 16, 17, "-", n > 1, false, () -> n = java.lang.Math.max(1, n - (hasShiftDown() ? 8 : 1))); t(g, "" + n, x + 26 - font.width("" + n) / 2, f + 17, Ecrans.CLAIR); bouton(g, mx, my, x + 36, f + 12, 16, 17, "+", n < 64, false, () -> n = java.lang.Math.min(64, n + (hasShiftDown() ? 8 : 1)));
        boolean acheter = !libre && !tout && !faux && !(aSoi && elec.isEmpty()); int cout = 0; if (acheter) for (var e : Etabli.manque(minecraft.player, b, a.clips, n, forme).entrySet()) cout += Catalogue.prix(e.getKey()) * e.getValue();
        final int prix = cout; bouton(g, mx, my, x + 56, f + 12, l - 56, 17, acheter ? "Commander · " + prix + " cr" : "Fabriquer", !faux && (libre || tout || acheter), true, () -> envoyer(acheter ? 5 : 4, n));
        bouton(g, mx, my, x, f + 32, l / 2 + 7, 17, "Garder le plan", !faux, false, () -> envoyer(3, 0)); bouton(g, mx, my, x + l / 2 + 9, f + 32, l / 2 - 9, 17, "Exporter", !faux, false, this::exporter);
        int d = gx + larg - 8 - G; titre(g, "Plans dans ton sac", d, gy + 27); int r = 0; for (ItemStack s : minecraft.player.getInventory().items) { byte[] z = Etabli.PlanItem.octets(s); if (z.length == 0 || r >= (bas - gy - 60) / 18) continue; Plan o = Plan.deballer(z); int c = gy + 38 + r++ * 18; boolean sur = mx >= d && mx < d + G && my >= c && my < c + 16; g.fill(d, c, d + G, c + 16, sur ? Ecrans.SURVOL : Ecrans.CARTE); serre(g, o.nom, d + 4, c + 4, G - 8, Ecrans.CLAIR); zones.add(new Zone(d, c, G, 16, () -> { avant(); charger(o); envoye = ""; })); }
        if (r == 0) t(g, "aucun", d, gy + 38, SOMBRE); bouton(g, mx, my, d, bas - 20, G, 14, "Nouveau plan", true, false, () -> { avant(); charger(null); envoye = ""; });
        if (geste != 1) q.premul(new Quaternionf().rotationXYZ(.45f, 0, 0).rotateY(.006f).rotateX(-.45f)); volume(g, mx, my, x + l + 8, gy + 27, larg - l - G - 32, bas - gy - 33, false);
    }
    private static String heures(double h) { return h >= 1 ? java.lang.Math.round(h) + " h sur batterie" : java.lang.Math.round(h * 60) + " min sur batterie"; }
    /** Pour le fabriquer en vrai, ou le proposer à un univers : les fichiers à côté du jeu. */
    private void exporter() {
        p.nom = nom.getValue(); String f = java.text.Normalizer.normalize(p.nom, java.text.Normalizer.Form.NFD).toLowerCase(Locale.ROOT).replaceAll("\\p{M}", "").replaceAll("[^a-z0-9]+", "-").replaceAll("^-|-$", ""); if (f.isEmpty()) f = "bion"; Path d = minecraft.gameDirectory.toPath().resolve("nexus-plans").resolve(f);
        Plan c = p.copie(); String ou = f; Circuit cir = c.dessin == null || c.dessin.carte == null ? null : Circuit.de(c.dessin.carte.cle()); mot = "Je prépare les fichiers…"; motA = System.currentTimeMillis() + 60000;
        // tirer les formes prend quelques secondes : jamais sur le fil du jeu
        java.util.concurrent.CompletableFuture.supplyAsync(() -> { try { Fiche.ecrire(c, d, ou, cir); return "Dans nexus-plans/" + ou; } catch (java.io.IOException | RuntimeException e) { return "Export impossible : " + e.getMessage(); } }, net.minecraft.Util.backgroundExecutor())
            .thenAcceptAsync(m -> { mot = m; motA = System.currentTimeMillis(); if (m.startsWith("Dans")) net.minecraft.Util.getPlatform().openPath(d); }, minecraft);
    }

    // --- la souris et le clavier --------------------------------------------------------------------------------------------------------------------
    private boolean dansVue(double x, double y) { return x >= vx && y >= vy && x < vx + vl && y < vy + vh; }
    @Override public boolean mouseClicked(double x, double y, int b) {
        for (Zone z : zones) if (z.dans(x, y) && (onglet == 0 || !dansVue(x, y))) return b == 0 && super.mouseClicked(x, y, b); if (nom.visible && nom.mouseClicked(x, y, b)) { setFocused(nom); return true; } setFocused(null); if (!dansVue(x, y)) return false;
        if (onglet == 2) { int i = surBloc(x, y); if (i < 0) return false; if (b == 1) { enlever(i); return true; } var c = p.blocs.get(i); double u = x - vx - c.x(), v = y - vy - c.y(); if (u > BL - 7 && v > 6 && v < 21) { bloc = i; geste = 5; return true; }
            if (v > 13 && c.sorte().min != c.sorte().max && u > BL - 34) { avant(); regler(i, u > BL - 21 ? 1 : -1); return true; } avant(); bloc = i; geste = 4; bx = (int) u; by = (int) v; return true; }
        if (onglet == 0 && pixels(x, y, b)) return true; if (b != 0 || onglet == 3) { geste = 1; return true; } resteX = resteY = 0; if (onglet == 0) return toucher(x, y); choisir(x, y); if (quoi == RIEN) geste = 1; else { avant(); geste = 3; } return true;
    }
    @Override public boolean mouseDragged(double x, double y, int b, double dx, double dy) {
        switch (geste) {
            case 1 -> q.premul(new Quaternionf().rotationXYZ((float) dy * .012f, (float) dx * .012f, 0)).normalize(); case 2 -> tirer(dx, dy); case 8 -> suite(x, y); case 6, 9 -> {}
            case 3 -> { if (quoi == AJOUT) { suivre(x, y); return true; } int[] h = axe(1, 0, 0, -1), v = axe(0, 1, 0, h[0]); double k = p.mm / (double) echelle(); resteX += dx * k; resteY -= dy * k; int a = (int) resteX, c = (int) resteY; resteX -= a; resteY -= c; pousser(h, a); pousser(v, c); }
            case 4 -> { var c = p.blocs.get(bloc); p.blocs.set(bloc, new Plan.Bloc(c.sorte(), c.p(), Mth.clamp((int) x - vx - bx, 6, vl - BL - 6), Mth.clamp((int) y - vy - by, 4, vh - BH - 14), c.vers())); }
            case 5 -> {} default -> { return super.mouseDragged(x, y, b, dx, dy); } } return true;
    }
    @Override public boolean mouseReleased(double x, double y, int b) {
        if (geste == 5 && bloc >= 0) { int i = surBloc(x, y); var c = p.blocs.get(bloc); if (i >= 0 && i != bloc && !p.blocs.get(i).sorte().quand) { avant(); var l = new TreeSet<>(c.vers()); if (!l.remove(i)) l.add(i); if (l.size() <= Plan.LIENS_MAX) p.blocs.set(bloc, new Plan.Bloc(c.sorte(), c.p(), c.x(), c.y(), List.copyOf(l))); } } bloc = -1; if (geste == 6 && tenu instanceof Tenu z) { Touche c = dansVue(x, y) ? viser(x, y) : null; tenu = null; if (c != null) apporter(z, c); else if (x < vx) apporter(z, null); } if (geste == 3 && onglet == 1 && !hasShiftDown()) ecarter(); if (geste == 2 || geste == 3 || geste == 8) change(); trait = null; cible = null; geste = 0; tire = null; return super.mouseReleased(x, y, b);
    }
    @Override public boolean mouseScrolled(double x, double y, double h, double v) {
        int s = (int) java.lang.Math.signum(v == 0 ? h : v); if (onglet > 0 && onglet < 3 && x < vx) { defile -= s; return true; } if (onglet == 2) { int i = surBloc(x, y); if (i >= 0) { avant(); regler(i, s); } return true; }
        if (hasControlDown() && onglet == 0) pinceau = PINCEAUX[Mth.clamp(Integer.numberOfTrailingZeros(pinceau) + s, 0, 3)]; else if (hasShiftDown() && onglet == 0) { coupe = Mth.clamp(coupe - s, 0, 15); change(); } else if (hasShiftDown() && onglet == 1) { if (quoi == COMPO || quoi == CARTE) { avant(); pousser(axe(0, 0, 1, -1), s); } } else { zoom = Mth.clamp(zoom * (s > 0 ? 1.12f : .89f), .5f, 5 * java.lang.Math.max(1, p.mm / 32f)); if (s < 0) pivot += (.5f - pivot) * .25f; } return true;
    }
    @Override public boolean keyPressed(int k, int s, int m) {
        if (nom.visible && nom.isFocused() && k != GLFW.GLFW_KEY_ESCAPE) return nom.keyPressed(k, s, m) || true; if (hasControlDown() && geste == 0) { String l = String.valueOf(GLFW.glfwGetKeyName(k, s)); if (l.equalsIgnoreCase("z")) { if (hasShiftDown()) refaire(); else annuler(); return true; } if (l.equalsIgnoreCase("y")) { refaire(); return true; } } if (minecraft.options.keyInventory.matches(k, s)) { onClose(); return true; }
        if (quoi != RIEN && (k == GLFW.GLFW_KEY_DELETE || k == GLFW.GLFW_KEY_BACKSPACE)) { retirer(); return true; } if (quoi == COMPO || quoi == CARTE) { if (k == GLFW.GLFW_KEY_R) { tourner(hasShiftDown()); return true; } int[] d = k == GLFW.GLFW_KEY_RIGHT ? new int[]{1, 0} : k == GLFW.GLFW_KEY_LEFT ? new int[]{-1, 0} : k == GLFW.GLFW_KEY_UP ? new int[]{0, 1} : k == GLFW.GLFW_KEY_DOWN ? new int[]{0, -1} : null; if (d != null) { avant(); int[] h = axe(1, 0, 0, -1), v = axe(0, 1, 0, h[0]); pousser(h, d[0]); pousser(v, d[1]); return true; } }
        return super.keyPressed(k, s, m);
    }
}
