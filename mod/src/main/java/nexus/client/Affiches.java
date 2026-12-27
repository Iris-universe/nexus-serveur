package nexus.client;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.vertex.*;
import java.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.*;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.*;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import nexus.*;
import nexus.Affiche.*;
import org.joml.*;

/**
 * Les affiches allumées, dessinées par-dessus leur pièce : une image par mur, un carré par face unie, un petit cube par LED d'un ruban.
 * Des panneaux pareils, bord à bord dans le même plan et réglés pareil, font un seul mur : une seule image, la plus grande possible. Repeinte douze fois par seconde au plus, jamais plus de 3 ms par image du jeu, et seulement ce qu'on voit.
 */
public final class Affiches {
    private static final double LOIN = 64, FIN = .45; private static final int COTE = 512; private static final long BUDGET = 3_000_000;
    private static final Set<CadreBE> CADRES = Collections.newSetFromMap(new WeakHashMap<>()); private static boolean sale; private static List<Mur> murs = List.of(); private static List<Seule> seules = List.of();
    public static void suivre(CadreBE b) { boolean un = false; for (Posee p : b.poses()) un |= Affiche.de(p.pose) != null || p.reglage.contains(Affiche.FILM); if (un ? CADRES.add(b) || true : CADRES.remove(b)) sale = true; }
    static void quitter() { CADRES.removeIf(Bascule::reste); for (Mur m : murs) m.rendre(); murs = List.of(); seules = List.of(); sale = true; COURBES.clear(); PROJETES.clear(); }

    // --- qui est là ---------------------------------------------------------------------------------------------------------------
    /** Une affiche posée, et comment passer de son repère (milieu à l'origine, 128 mm = 1) à celui de son bloc. */
    private record Seule(CadreBE b, Posee p, Dalle f, Matrix4f m, AABB boite) {
        static Seule de(CadreBE b, Posee p, List<CadreBE.Vu> vus) { return new Seule(b, p, Affiche.de(p.pose), CadreModele.place(p.pose, CadreModele.seule(p.pose, vus), Pose.N), p.pose.boite().inflate(.02).move(Vec3.atLowerCornerOf(b.getBlockPos()))); }
        /** Un point de sa façade, en mm depuis le coin. */ Vector3f point(float x, float y, float z) { return m.transformPosition(local(p.pose, x, y, z)); }
    }
    private static Vector3f local(Pose p, float x, float y, float z) { var t = p.bion().enMm(); return new Vector3f((x - t[0] / 2f) / 128, (y - t[1] / 2f) / 128, (z - (p.bion().plaque() ? 8 : t[2] / 2f)) / 128); }
    private record Coin(long plan, int n, long u, long v) {}
    /** Des panneaux d'un seul tenant : `x`, `y` = la place de chacun, en points, dans l'image entière. */
    private static final class Mur {
        final List<Seule> l; final int[] x, y; final int large, haut, pas; final List<Object> cle; final AABB boite; Toile t; double peint = -1e9; int empreinte; boolean image;
        Mur(List<Seule> l, int[] x, int[] y, int large, int haut, List<Object> cle) { this.l = l; this.x = x; this.y = y; this.large = large; this.haut = haut; this.cle = cle; pas = java.lang.Math.ceilDiv(java.lang.Math.max(large, haut), COTE); AABB a = l.get(0).boite; for (Seule s : l) a = a.minmax(s.boite); boite = a; }
        Seule chef() { for (Seule s : l) if (s.p.reglage.contains(Affiche.VALEUR)) return s; return l.get(0); }
        int pl() { return java.lang.Math.max(8, large / pas); } int ph() { return java.lang.Math.max(8, haut / pas); }
        void rendre() { if (t != null) { LIBRES.computeIfAbsent(((long) t.l << 32) | t.h, k -> new ArrayDeque<>()).add(t); t = null; } }
    }
    private static final class Toile {
        final int l, h; final DynamicTexture t; final ResourceLocation id; private static int n;
        Toile(int l, int h) { this.l = l; this.h = h; t = new DynamicTexture(l, h, false); id = Registre.id("affiche/" + n++); Minecraft.getInstance().getTextureManager().register(id, t); }
    }
    private static final Map<Long, Deque<Toile>> LIBRES = new HashMap<>();
    private static Toile toile(int l, int h) { var q = LIBRES.get(((long) l << 32) | h); Toile t = q == null ? null : q.poll(); return t == null ? new Toile(l, h) : t; }
    private static ResourceLocation blanc, trame;
    /** Un point blanc, et la trame qui fait voir chaque LED de près. */
    private static void outils() {
        if (blanc != null) return; var tm = Minecraft.getInstance().getTextureManager(); DynamicTexture b = new DynamicTexture(1, 1, false); b.getPixels().setPixelRGBA(0, 0, -1); b.upload(); tm.register(blanc = Registre.id("affiche/blanc"), b);
        DynamicTexture t = new DynamicTexture(16, 16, false); for (int y = 0; y < 16; y++) for (int x = 0; x < 16; x++) { double r = java.lang.Math.hypot(x - 7.5, y - 7.5); t.getPixels().setPixelRGBA(x, y, (int) (225 * java.lang.Math.clamp((r - 5.4) / 1.6, 0, 1)) << 24 | 0x0A0807); } t.upload(); tm.register(trame = Registre.id("affiche/trame"), t);
    }
    /** Réglage pareil : les panneaux ne font qu'un. */
    private static List<Object> reglage(Seule s) { CompoundTag r = s.p.reglage; var q = Affiche.scene(s.f, r); return List.of(s.p.pose.id(), q, Affiche.couleur(s.f, r), q == Scene.Quoi.TEXTE ? r.getString(Affiche.MOT) : "", q == Scene.Quoi.DESSIN ? Arrays.hashCode(Affiche.dessin(r)) : 0, s.p.on, Affiche.part(r), r.getInt(Affiche.GEL)); }
    private static void ranger() {
        sale = false; ClientLevel l = Minecraft.getInstance().level; List<Seule> s2 = new ArrayList<>(); Map<Coin, Seule> places = new LinkedHashMap<>();
        for (CadreBE b : List.copyOf(CADRES)) { if (b.isRemoved()) { CADRES.remove(b); continue; } if (b.getLevel() != l) continue; List<CadreBE.Vu> vus = b.poses().stream().map(p -> new CadreBE.Vu(p.pose, p.on, p.reglage, null)).toList(); for (Posee p : b.poses()) { Dalle f = Affiche.de(p.pose); if (f == null && !p.reglage.contains(Affiche.FILM)) continue; Seule s = Seule.de(b, p, vus); s2.add(s); if (f != null && f.genre().image()) places.put(coin(s, 0, 0), s); } }
        Map<List<Object>, Mur> avant = new HashMap<>(); for (Mur m : murs) avant.put(m.cle, m); List<Mur> neufs = new ArrayList<>(); Set<Coin> vus = new HashSet<>();
        for (var e : places.entrySet()) if (vus.add(e.getKey())) {
            List<Object> r = reglage(e.getValue()); List<Seule> g = new ArrayList<>(); List<Coin> cs = new ArrayList<>(List.of(e.getKey())); int lm = large(e.getValue()), hm = haute(e.getValue()); boolean bord = bord(e.getValue());
            for (int i = 0; i < cs.size(); i++) { Coin c = cs.get(i); g.add(places.get(c)); if (bord) for (Coin v : List.of(new Coin(c.plan, c.n, c.u + lm, c.v), new Coin(c.plan, c.n, c.u - lm, c.v), new Coin(c.plan, c.n, c.u, c.v + hm), new Coin(c.plan, c.n, c.u, c.v - hm))) { Seule o = places.get(v); if (o != null && !vus.contains(v) && bord(o) && reglage(o).equals(r)) { vus.add(v); cs.add(v); } } }
            long u0 = Long.MAX_VALUE, v1 = Long.MIN_VALUE, u1 = Long.MIN_VALUE, v0 = Long.MAX_VALUE; for (Coin c : cs) { u0 = java.lang.Math.min(u0, c.u); u1 = java.lang.Math.max(u1, c.u); v0 = java.lang.Math.min(v0, c.v); v1 = java.lang.Math.max(v1, c.v); }
            Dalle f = e.getValue().f; int[] x = new int[g.size()], y = new int[g.size()]; for (int i = 0; i < x.length; i++) { x[i] = (int) ((cs.get(i).u - u0) / lm) * f.l(); y[i] = (int) ((v1 - cs.get(i).v) / hm) * f.h(); }
            List<Object> cle = new ArrayList<>(r); for (int i = 0; i < x.length; i++) cle.add(cs.get(i)); Mur m = new Mur(g, x, y, (int) ((u1 - u0) / lm + 1) * f.l(), (int) ((v1 - v0) / hm + 1) * f.h(), cle), vieux = avant.remove(cle); if (vieux != null) { m.t = vieux.t; m.peint = vieux.peint; m.empreinte = vieux.empreinte; } neufs.add(m);
        }
        avant.values().forEach(Mur::rendre); murs = neufs; seules = s2; PROJETES.clear(); cherche = -1;
    }
    private static int large(Seule s) { return s.p.pose.bion().enMm()[0]; } private static int haute(Seule s) { return s.p.pose.bion().enMm()[1]; }
    /** Son image va jusqu'au bord de la pièce : elle peut continuer sur la voisine. */
    /** Pour le xer et la vraie page, des écrans à bord fin se touchent assez : un seul mur, comme en vrai. */
    private static boolean bord(Seule s) { float[] z = s.f.zone(); var q = Affiche.scene(s.f, s.p.reglage); if ((q == Scene.Quoi.XER || q == Scene.Quoi.PAGE) && z[0] < 8 && z[1] < 8 && z[2] > large(s) - 8 && z[3] > haute(s) - 8) return true; return z[0] < 3 && z[1] < 3 && z[2] > large(s) - 3 && z[3] > haute(s) - 3; }
    /** Où est son milieu, dans le plan de sa façade : u à droite de qui la regarde, v en haut, en mm. */
    private static Coin coin(Seule s, int a, int b) {
        var o = s.point(large(s) / 2f, haute(s) / 2f, 0); var P = s.b.getBlockPos(); double[] c = {P.getX() * 1024. + o.x * 1024, P.getY() * 1024. + o.y * 1024, P.getZ() * 1024. + o.z * 1024}; Vector3f d = s.m.transformDirection(new Vector3f(-1, 0, 0)).normalize(), h = s.m.transformDirection(new Vector3f(0, 1, 0)).normalize(), n = new Vector3f(d).cross(h);
        return new Coin(java.lang.Math.round(c[0] * n.x + c[1] * n.y + c[2] * n.z), axe(n) * 6 + axe(h), java.lang.Math.round(c[0] * d.x + c[1] * d.y + c[2] * d.z), java.lang.Math.round(c[0] * h.x + c[1] * h.y + c[2] * h.z));
    }
    private static int axe(Vector3f v) { return v.x > .5f ? 0 : v.x < -.5f ? 1 : v.y > .5f ? 2 : v.y < -.5f ? 3 : v.z > .5f ? 4 : 5; }

    // --- un projecteur dans la même machine -----------------------------------------------------------------------------------------------
    private static final Map<Projection.Source, Mur> PROJETES = new HashMap<>(); private static long cherche = -1;
    /** Le premier écran allumé de sa machine : un projecteur montre la même chose, en grand. Cherché deux fois par seconde. */
    static List<Projecteurs.Image> projetees(ClientLevel l, Set<Projection.Source> la) {
        if (murs.isEmpty()) { PROJETES.clear(); return List.of(); } long n = l.getGameTime() / 10;
        if (n != cherche) { cherche = n; PROJETES.clear(); for (var s : la) if (s.entite() == 0 && l.getBlockEntity(s.pos()) instanceof CadreBE b) { Posee p = b.trouver(s.pose()); if (p == null) continue; Set<Posee> g = Collections.newSetFromMap(new IdentityHashMap<>()); for (var x : b.relies(p)) if (x.p().on) g.add(x.p()); for (Mur m : murs) if (m.l.stream().anyMatch(x -> g.contains(x.p))) { PROJETES.put(s, m); break; } } }
        List<Projecteurs.Image> r = new ArrayList<>(); PROJETES.forEach((s, m) -> { if (m.t != null) { float k = .92f / java.lang.Math.max(m.large, m.haut); r.add(new Projecteurs.Image(m.t.t.getId(), 0, 0, m.large * k, m.haut * k, s, List.of())); } }); return r;
    }

    // --- ce qu'elles montrent -------------------------------------------------------------------------------------------------------
    private static Map<String, Catalogue.Bion> lu; private static List<Scene.Etoile> ciel = List.of();
    private static List<Scene.Etoile> ciel() { var v = Catalogue.venues(); if (v != lu) { lu = v; List<Scene.Etoile> l = new ArrayList<>(); for (var b : Catalogue.BIONS.values()) l.add(new Scene.Etoile(b.nom(), b.couleur())); for (var b : v.values()) if (!b.id().contains("circuit") && !b.id().endsWith("-brasee")) l.add(new Scene.Etoile(b.nom(), b.couleur())); ciel = List.copyOf(l); } return ciel; }
    private static final Map<List<Object>, float[]> COURBES = new HashMap<>(); private static long releve;
    private static Scene.Vue vue(Dalle f, CompoundTag r, ClientLevel l, double t, float[] courbe) { return new Scene.Vue(Affiche.scene(f, r), Affiche.couleur(f, r), r.getString(Affiche.MOT), Affiche.dessin(r), r.contains(Affiche.VALEUR) ? r.getInt(Affiche.VALEUR) : null, r.getInt(Affiche.PART), courbe, r.contains(Affiche.GEL) ? r.getInt(Affiche.GEL) : (int) (l.getDayTime() % 24000), t, ciel(), f.genre() == Genre.ENCRE); }
    /** Une fois par demi-seconde, chaque courbe avance d'un cran ; neuve, elle part à plat. */
    private static void relever(ClientLevel l) {
        long n = l.getGameTime() / 10; if (n == releve) return; boolean suite = n == releve + 1; releve = n; Set<List<Object>> la = new HashSet<>();
        for (Mur m : murs) { var c = m.chef(); if (Affiche.scene(c.f, c.p.reglage) != Scene.Quoi.COURBE || !c.p.reglage.contains(Affiche.VALEUR) || c.p.reglage.contains(Affiche.GEL)) { if (COURBES.containsKey(m.cle)) la.add(m.cle); continue; } la.add(m.cle); float v = c.p.reglage.getInt(Affiche.PART); float[] q = COURBES.get(m.cle); if (q == null || !suite) { q = new float[64]; Arrays.fill(q, v); COURBES.put(m.cle, q); } else { System.arraycopy(q, 1, q, 0, 63); q[63] = v; } }
        COURBES.keySet().retainAll(la);
    }
    private static int[] px = new int[0];
    /** Repeint ce mur s'il le faut. Rend le temps passé, en nanosecondes. */
    private static long peindre(Mur m, ClientLevel l, double t) {
        Seule c = m.chef(); CompoundTag r = c.p.reglage; var q = Affiche.scene(c.f, r); boolean encre = c.f.genre() == Genre.ENCRE, vit = !encre && (q.vit() || q == Scene.Quoi.TEXTE); if (m.t != null && t - m.peint < 1 / 12. && t >= m.peint) return 0;
        int jour = r.contains(Affiche.GEL) ? r.getInt(Affiche.GEL) : (int) (l.getDayTime() % 24000), e = Objects.hash(r.contains(Affiche.VALEUR), r.getInt(Affiche.VALEUR), r.getInt(Affiche.PART), Arrays.hashCode(r.getByteArray(Affiche.IMAGE)), q == Scene.Quoi.HEURE ? (int) (jour * 60 / 1000) : 0, q == Scene.Quoi.COURBE ? releve / (encre ? 20 : 1) : 0, encre && (q == Scene.Quoi.CIEL || q == Scene.Quoi.XER) ? (int) (t / 5) : 0);
        if (m.t != null && !vit && e == m.empreinte) return 0; long a = System.nanoTime(); int w = m.pl(), h = m.ph(); if (m.t == null) m.t = toile(w, h); if (px.length < w * h) px = new int[w * h]; byte[] im = r.getByteArray(Affiche.IMAGE);
        Scene.Vue v = vue(c.f, r, l, encre ? java.lang.Math.floor(t / 5) * 5 + 2.5 : t, q == Scene.Quoi.SON ? Sons.niveaux(c.p) : COURBES.get(m.cle)); if (q == Scene.Quoi.MESURE && im.length > 0) image(px, w, h, im, encre); else Scene.peindre(px, w, h, v);
        verser(m.t, w, h); m.peint = t; m.empreinte = e; return System.nanoTime() - a;
    }
    /** Ce qu'une caméra voit, un clavier écrit : l'image de la source, en grand. */
    private static void image(int[] px, int l, int h, byte[] d, boolean gris) { int n = d.length == 256 ? 16 : 8, c = java.lang.Math.min(l, h); for (int y = 0; y < h; y++) for (int x = 0; x < l; x++) { int a = java.lang.Math.floorDiv((x - (l - c) / 2) * n, c), b = java.lang.Math.floorDiv((y - (h - c) / 2) * n, c), k = a < 0 || b < 0 || a >= n || b >= n ? 0 : Dessin.couleur(d[b * n + a] & 63); px[y * l + x] = !gris ? k : k == 0 ? 0xD8D8D0 : 0x16181C; } }

    private static Toile fiche;
    /** Le xer et ses glyphes, dans un écran du jeu. */
    static void xer(net.minecraft.client.gui.GuiGraphics g, int x, int y, int l, int h) {
        ClientLevel w = Minecraft.getInstance().level; int c = java.lang.Math.min(l, h - 50) - 4; if (w == null || c < 8) return; if (fiche == null) fiche = toile(128, 128); if (px.length < 128 * 128) px = new int[128 * 128];
        Scene.peindre(px, 128, 128, new Scene.Vue(Scene.Quoi.XER, 0x40D0E2, "", null, null, 0, null, 0, temps(w, 0), List.of(), false)); verser(fiche, 128, 128); g.blit(fiche.id, x + (l - c) / 2, y + java.lang.Math.max(2, (h - 50 - c) / 2), c, c, 0, 0, 128, 128, 128, 128);
    }
    private static void verser(Toile t, int w, int h) { NativeImage n = t.t.getPixels(); for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) { int k = px[y * w + x]; n.setPixelRGBA(x, y, 0xFF000000 | (k & 255) << 16 | k & 0xFF00 | k >> 16 & 255); } t.t.upload(); }

    // --- dessiner ---------------------------------------------------------------------------------------------------------------------
    static double temps(ClientLevel l, float p) { return (l.getGameTime() % 1_728_000 + p) / 20.; }
    static void dessin(RenderLevelStageEvent e) {
        if (e.getStage() != RenderLevelStageEvent.Stage.AFTER_BLOCK_ENTITIES) return; Minecraft mc = Minecraft.getInstance(); ClientLevel l = mc.level; if (l == null || CADRES.isEmpty()) return; outils(); if (sale || !seules.isEmpty() && seules.get(0).b.getLevel() != l) ranger(); if (seules.isEmpty()) return; relever(l);
        Vec3 cam = e.getCamera().getPosition(); var f = e.getFrustum(); PoseStack ps = e.getPoseStack(); var buf = mc.renderBuffers().bufferSource(); float partiel = e.getPartialTick().getGameTimeDeltaPartialTick(false); double t = temps(l, partiel); long jeu = l.getGameTime(), reste = nexus.client.aisance.Aisance.profil() == nexus.client.aisance.Profil.LEGER ? BUDGET / 3 : BUDGET; List<Mur> vus = new ArrayList<>();
        for (Mur m : murs) if (m.boite.distanceToSqr(cam) < LOIN * LOIN && f.isVisible(m.boite) && (m.chef().p.on || !m.chef().f.genre().image() || garde(m.chef().f))) vus.add(m);
        Mur web = null; for (Mur m : vus) if (page(m) && m.boite.distanceToSqr(cam) < 32 * 32 && (web == null || m.boite.distanceToSqr(cam) < web.boite.distanceToSqr(cam))) web = m; ResourceLocation vitre = web == null ? null : Vitre.image(web.large / web.l.get(0).f.l(), web.haut / web.l.get(0).f.h()); if (vitre != null) { vus.remove(web); VertexConsumer v = buf.getBuffer(RenderType.text(vitre)); for (int i = 0; i < web.l.size(); i++) panneau(ps, v, cam, l, web, i, false); buf.endBatch(RenderType.text(vitre)); }
        vus.sort(Comparator.comparingDouble(m -> m.t == null ? -1 : m.peint)); for (Mur m : vus) if (reste > 0) reste -= peindre(m, l, t); for (Mur m : PROJETES.values()) if (reste > 0) reste -= peindre(m, l, t);
        for (Mur m : vus) if (m.t != null) { VertexConsumer v = buf.getBuffer(RenderType.text(m.t.id)); for (int i = 0; i < m.l.size(); i++) panneau(ps, v, cam, l, m, i, false); if (m.l.get(0).f.genre() == Genre.POINTS && m.boite.distanceToSqr(cam) < FIN * FIN) { buf.endBatch(RenderType.text(m.t.id)); v = buf.getBuffer(RenderType.text(trame)); for (int i = 0; i < m.l.size(); i++) if (m.l.get(i).boite.distanceToSqr(cam) < FIN * FIN) panneau(ps, v, cam, l, m, i, true); } }
        VertexConsumer v = buf.getBuffer(RenderType.text(blanc));
        for (Seule s : seules) {
            boolean film = film(s.p, jeu); if (!film && (s.f == null || s.f.genre().image() || !s.p.on) || s.b.isRemoved() || s.boite.distanceToSqr(cam) > LOIN * LOIN || !f.isVisible(s.boite)) continue; ps.pushPose(); BlockPos b = s.b.getBlockPos(); ps.translate(b.getX() - cam.x, b.getY() - cam.y, b.getZ() - cam.z); ps.mulPose(s.m);
            allumer(s.p, s.f, ps.last(), v, l, t, film ? (jeu - s.p.reglage.getLong(Affiche.FILM) + partiel) / 20. : -1, new Vec3(b.getX(), b.getY(), b.getZ()), s.m, (float) java.lang.Math.sqrt(s.boite.distanceToSqr(cam))); ps.popPose();
        }
        buf.endBatch(RenderType.text(blanc)); for (Mur m : vus) if (m.t != null) buf.endBatch(RenderType.text(m.t.id)); buf.endBatch(RenderType.text(trame));
    }
    /** La vraie page : choisie, allumée, et le vrai internet arrive jusque-là. */ private static boolean page(Mur m) { Seule c = m.chef(); return c.p.on && Affiche.scene(c.f, c.p.reglage) == Scene.Quoi.PAGE && c.p.reglage.getBoolean(Affiche.WEB); }
    /** Éteinte, on la voit encore. */ private static boolean garde(Dalle f) { return f.genre() == Genre.ENCRE || f.genre() == Genre.DESSIN; }
    private static boolean film(Posee p, long jeu) { if (!p.reglage.contains(Affiche.FILM)) return false; long d = jeu - p.reglage.getLong(Affiche.FILM); return d >= 0 && d < 72 && Affiche.joue(p.pose); }
    /** Devant sa façade, un peu plus loin d'elle quand on s'éloigne : sinon les deux scintillent. */ private static float devant(double loin) { return .25f + (float) loin * .07f; }
    private static void panneau(PoseStack ps, VertexConsumer v, Vec3 cam, ClientLevel l, Mur m, int i, boolean trame) {
        Seule s = m.l.get(i); if (film(s.p, l.getGameTime())) return; float[] z = s.f.zone(); BlockPos b = s.b.getBlockPos(); float dz = z[4] - devant(java.lang.Math.sqrt(s.boite.distanceToSqr(cam))) * (trame ? 2 : 1); float u0 = trame ? 0 : m.x[i] / (float) m.large, v0 = trame ? 0 : m.y[i] / (float) m.haut, u1 = trame ? s.f.l() : (m.x[i] + s.f.l()) / (float) m.large, v1 = trame ? s.f.h() : (m.y[i] + s.f.h()) / (float) m.haut; float dx = (float) (b.getX() - cam.x), dy = (float) (b.getY() - cam.y), dw = (float) (b.getZ() - cam.z);
        boolean on = s.p.on, encre = s.f.genre() == Genre.ENCRE; int k = trame || encre ? 255 : on ? 55 + 2 * Affiche.part(s.p.reglage) : 120, lum = on && !encre ? LightTexture.FULL_BRIGHT : LevelRenderer.getLightColor(l, BlockPos.containing(s.boite.getCenter().add(Vec3.atLowerCornerOf(s.p.pose.dir().getNormal()).scale(.1)))); float[][] c = {{z[2], z[3], u0, v0}, {z[2], z[1], u0, v1}, {z[0], z[1], u1, v1}, {z[0], z[3], u1, v0}};
        for (float[] q : c) { var p = s.point(q[0], q[1], dz); v.addVertex(ps.last().pose(), p.x + dx, p.y + dy, p.z + dw).setColor(k, k, k, 255).setUv(q[2], q[3]).setLight(lum); }
    }
    private static void carre(VertexConsumer v, PoseStack.Pose m, Pose p, float x0, float y0, float x1, float y1, float z, int c) { for (int i = 0; i < 4; i++) { var o = local(p, i < 2 ? x1 : x0, i == 0 || i == 3 ? y1 : y0, z); coin(v, m, o.x, o.y, o.z, c); } }
    private static void coin(VertexConsumer v, PoseStack.Pose m, float x, float y, float z, int c) { v.addVertex(m, x, y, z).setColor(c >> 16 & 255, c >> 8 & 255, c & 255, 255).setUv(.5f, .5f).setLight(LightTexture.FULL_BRIGHT); }
    /** Dans son repère : une face unie, un ruban ; ou n'importe laquelle pendant le film du socle (`film` : secondes, -1 : non). `monde` et `vers` : où ça tombe dans le monde. */
    private static void allumer(Posee p, Dalle f, PoseStack.Pose m, VertexConsumer v, ClientLevel l, double t, double film, Vec3 monde, Matrix4f vers, float loin) {
        float[] z = f == null ? new float[]{3, 3, p.pose.bion().mm() - 3, p.pose.bion().mm() - 3, 0} : f.zone(); int[] hy = p.reglage.getIntArray(Affiche.HAUTEUR); int coeur = f == null ? 0xFF5AA0 : Affiche.couleur(f, p.reglage), part = Affiche.part(p.reglage); double y0 = hy.length == 2 ? hy[0] : 0, y1 = hy.length == 2 ? java.lang.Math.max(hy[0] + 1, hy[1]) : 1;
        Scene.Vue s = f == null ? null : vue(f, p.reglage, l, t, Sons.niveaux(p)); boolean barre = s != null && (s.quoi() == Scene.Quoi.MESURE || s.quoi() == Scene.Quoi.COURBE);
        if (f != null && f.genre() == Genre.FIL) { int n = f.leds().length / 3; float r = f.taille() / 256; for (int i = 0; i < n; i++) { var o = local(p.pose, f.leds()[3 * i], f.leds()[3 * i + 1], f.leds()[3 * i + 2]); var w = vers.transformPosition(new Vector3f(o)); double x = monde.x + w.x + monde.y + w.y + monde.z + w.z; int c = film >= 0 ? Scene.film(film, ((monde.y + w.y) * 1024 - y0) / (y1 - y0), .5, i, coeur) : barre ? Scene.barre(s, (i + .5) / n) : s.quoi() == Scene.Quoi.SON ? Scene.note(s, i / (float) java.lang.Math.max(1, n - 1)) : Scene.point(s, x, i); cube(v, m, o, r, Scene.fois(c, part / 100.)); } return; }
        float dz = z[4] - devant(loin); if (film < 0) { var w = vers.transformPosition(local(p.pose, (z[0] + z[2]) / 2, (z[1] + z[3]) / 2, 0)); carre(v, m, p.pose, z[0], z[1], z[2], z[3], dz, Scene.fois(Scene.point(s, monde.x + w.x + monde.y + w.y + monde.z + w.z, p.pose.hashCode()), part / 100.)); return; }
        int n = 16; float a = (z[2] - z[0]) / n, b = (z[3] - z[1]) / n; for (int j = 0; j < n; j++) for (int i = 0; i < n; i++) { float x = z[0] + i * a, y = z[1] + j * b; var w = vers.transformPosition(local(p.pose, x + a / 2, y + b / 2, 0)); double e = java.lang.Math.hypot(i - 7.5, j - 7.5) / 10.6; carre(v, m, p.pose, x, y, x + a, y + b, dz, Scene.film(film, ((monde.y + w.y) * 1024 - y0) / (y1 - y0), e, j * n + i, coeur)); }
    }
    private static void cube(VertexConsumer v, PoseStack.Pose m, Vector3f o, float r, int c) { for (int a = 0; a < 3; a++) for (int s = -1; s <= 1; s += 2) for (int i = 0; i < 4; i++) { int k = s > 0 ? i : 3 - i; float[] p = {o.x, o.y, o.z}; p[a] += s * r; p[(a + 1) % 3] += k == 1 || k == 2 ? r : -r; p[(a + 2) % 3] += k >= 2 ? r : -r; coin(v, m, p[0], p[1], p[2], a == 1 && s < 0 ? Scene.fois(c, .8) : c); } }

    // --- dans un cubion qui roule -------------------------------------------------------------------------------------------------------
    private static final Map<List<Object>, Mur> ROULANTS = new LinkedHashMap<>(16, .75f, true) { @Override protected boolean removeEldestEntry(Map.Entry<List<Object>, Mur> e) { if (size() <= 24) return false; e.getValue().rendre(); return true; } };
    /** `ps` est déjà dans le repère de la pièce. */
    static void roulant(Posee p, PoseStack ps, MultiBufferSource buf, CubionTuyau de, int lum) {
        Dalle f = Affiche.de(p.pose); ClientLevel l = Minecraft.getInstance().level; if (f == null || l == null || !p.on && !garde(f)) return; outils(); double t = temps(l, 0); if (!f.genre().image()) { allumer(p, f, ps.last(), buf.getBuffer(RenderType.text(blanc)), l, t, -1, de.position(), new Matrix4f().scale(.125f), 2); return; }
        Mur m = ROULANTS.computeIfAbsent(List.of(de.getUUID(), p.pose), k -> new Mur(List.of(new Seule(null, p, f, new Matrix4f(), new AABB(BlockPos.ZERO))), new int[1], new int[1], f.l(), f.h(), k)); if (m.l.get(0).p != p) { Mur n = new Mur(List.of(new Seule(null, p, f, new Matrix4f(), new AABB(BlockPos.ZERO))), new int[1], new int[1], f.l(), f.h(), m.cle); n.t = m.t; ROULANTS.put(m.cle, m = n); }
        peindre(m, l, t); float[] z = f.zone(); float dz = z[4] - .5f; var v = buf.getBuffer(RenderType.text(m.t.id)); int k = p.on && f.genre() != Genre.ENCRE ? 55 + 2 * Affiche.part(p.reglage) : f.genre() == Genre.ENCRE ? 255 : 120, w = p.on && f.genre() != Genre.ENCRE ? LightTexture.FULL_BRIGHT : lum; float[][] c = {{z[2], z[3], 0, 0}, {z[2], z[1], 0, 1}, {z[0], z[1], 1, 1}, {z[0], z[3], 1, 0}};
        for (float[] q : c) { var o = local(p.pose, q[0], q[1], dz); v.addVertex(ps.last(), o.x, o.y, o.z).setColor(k, k, k, 255).setUv(q[2], q[3]).setLight(w); }
    }
    private Affiches() {}
}
