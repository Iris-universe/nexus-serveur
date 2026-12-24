package nexus.client;

import com.google.gson.*;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.*;
import java.util.*;
import net.minecraft.client.*;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.*;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.RegisterShadersEvent;
import nexus.*;
import org.joml.*;
import org.lwjgl.opengl.GL11;

/**
 * Le ciel qui vit avec les heures (nexus.Ciel) : un dôme, des étoiles reliées, un filet, des tuyaux et des cubions géants à des kilomètres. Tout est bâti une fois et reste sur la carte graphique ;
 * chaque image n'envoie que l'heure et la place de ce qui bouge. Aucune texture, aucune passe sur l'image : une carte faible suit.
 */
final class Voute {
    private static ShaderInstance dome, trait, forme;
    static void nuanceurs(RegisterShadersEvent e) {
        try { e.registerShader(new ShaderInstance(e.getResourceProvider(), Registre.id("voute"), DefaultVertexFormat.POSITION), s -> dome = s); e.registerShader(new ShaderInstance(e.getResourceProvider(), Registre.id("voute_trait"), DefaultVertexFormat.POSITION_TEX_COLOR), s -> trait = s); e.registerShader(new ShaderInstance(e.getResourceProvider(), Registre.id("voute_forme"), DefaultVertexFormat.POSITION_TEX_COLOR_NORMAL), s -> forme = s); }
        catch (java.io.IOException x) { throw new java.io.UncheckedIOException(x); }
    }

    // --- lu une fois ----------------------------------------------------------------------------------------------------
    /** haut, horizon, bas, nuage, lueur : trois nombres chacun, puis la force de la lueur. */
    private final float[][] heures = new float[4][16]; private final JsonObject o; final String nom; final boolean nuages; final float[] lueurs; final float densite; final List<JsonObject> sons = new ArrayList<>(); final boolean univers;
    private record Solide(VertexBuffer v, JsonObject o, Vector3f de, Vector3f a, Vector3f ou, float echelle, float place, float vitesse, float tour, float penche, float cap) {}
    private VertexBuffer cube, etoiles, traits, voile, filet, soleil; private final VertexBuffer[] lunes = new VertexBuffer[8]; private final List<VertexBuffer> arches = new ArrayList<>(); private final List<Solide> solides = new ArrayList<>(); private final Map<String, VertexBuffer> formes = new HashMap<>(); private boolean bati;

    Voute(JsonObject c, String cle) {
        o = c; nom = c.has("nom") ? c.get("nom").getAsString() : cle; nuages = c.get("nuages").getAsBoolean(); univers = c.has("univers"); JsonObject h = c.getAsJsonObject("heures");
        for (int i = 0; i < 4; i++) { String k = List.of("jour", "soir", "nuit", "aube").get(i); JsonObject x = h.has(k) ? h.getAsJsonObject(k) : i == 3 && h.has("soir") ? h.getAsJsonObject("soir") : h.getAsJsonObject("jour"); int n = 0; for (String q : List.of("haut", "horizon", "bas", "nuage", "lueur")) { int t = x.has(q) ? couleur(x, q) : q.equals("nuage") ? 0xFFFFFF : couleur(x, "horizon"); heures[i][n++] = Rendu.r(t); heures[i][n++] = Rendu.g(t); heures[i][n++] = Rendu.b(t); } heures[i][n] = x.get("force").getAsFloat(); }
        JsonObject a = c.has("ambiance") ? c.getAsJsonObject("ambiance") : new JsonObject(); JsonArray l = a.has("lueurs") ? a.getAsJsonArray("lueurs") : new JsonArray(); lueurs = new float[l.size() * 3]; for (int i = 0; i < l.size(); i++) { int t = Integer.parseInt(l.get(i).getAsString().substring(1), 16); lueurs[3 * i] = Rendu.r(t); lueurs[3 * i + 1] = Rendu.g(t); lueurs[3 * i + 2] = Rendu.b(t); } densite = a.has("nombre") ? a.get("nombre").getAsFloat() : 0; if (a.has("sons")) for (JsonElement e : a.getAsJsonArray("sons")) sons.add(e.getAsJsonObject());
    }
    private static int couleur(JsonObject o, String k) { return Integer.parseInt(o.get(k).getAsString().substring(1), 16); }

    // --- l'heure --------------------------------------------------------------------------------------------------------
    /** Ce que valent les couleurs maintenant ; [16] nuit, [17] jour, [18..20] vers le soleil, [21] ciel dégagé. */
    float[] maintenant(ClientLevel l, float p) {
        float t = l.getTimeOfDay(p), s = Mth.cos(t * Mth.TWO_PI), jour = doux(.02f, .42f, s), nuit = doux(.0f, -.32f, s), entre = 1 - jour - nuit; float[] r = new float[22]; int k = t < .5f ? 1 : 3;
        for (int i = 0; i < 16; i++) r[i] = heures[0][i] * jour + heures[2][i] * nuit + heures[k][i] * entre;
        float pluie = l.getRainLevel(p), orage = l.getThunderLevel(p); for (int i = 0; i < 9; i += 3) { float g = r[i] * .3f + r[i + 1] * .59f + r[i + 2] * .11f, m = pluie * .55f, f = (1 - pluie * .28f) * (1 - orage * .45f); for (int j = 0; j < 3; j++) r[i + j] = Mth.lerp(m, r[i + j], g) * f; } r[15] *= 1 - pluie * .8f;
        if (l.getSkyFlashTime() > 0) for (int i = 0; i < 6; i++) r[i] = Mth.lerp(.4f, r[i], i % 3 == 2 ? 1 : .85f);
        r[16] = nuit; r[17] = jour; r[18] = -Mth.sin(t * Mth.TWO_PI); r[19] = s; r[20] = 0; r[21] = 1 - pluie * .9f; return r;
    }
    private static float doux(float a, float b, float x) { float t = Mth.clamp((x - a) / (b - a), 0, 1); return t * t * (3 - 2 * t); }
    /** Le brouillard, du même calcul que le bas du dôme : le monde s'y perd sans couture. */
    float[] fond(ClientLevel l, float p, Vector3f regard) {
        float[] m = maintenant(l, p); float n = (float) java.lang.Math.hypot(regard.x, regard.z), a = n < .01f || java.lang.Math.abs(m[18]) < 1e-4 ? 0 : regard.x * java.lang.Math.signum(m[18]) / n, g = m[15] * (float) java.lang.Math.pow(a * .5f + .5f, 4) * .85f; return new float[]{Mth.lerp(g, m[3], m[12]), Mth.lerp(g, m[4], m[13]), Mth.lerp(g, m[5], m[14])};
    }
    float nuit(ClientLevel l) { return doux(0, -.32f, Mth.cos(l.getTimeOfDay(1) * Mth.TWO_PI)); }
    Vec3 nuage(ClientLevel l, float p, Vec3 c) { float[] m = maintenant(l, p); return new Vec3(c.x * m[9], c.y * m[10], c.z * m[11]); }

    // --- dessiner ---------------------------------------------------------------------------------------------------------
    boolean dessiner(Matrix4f vue, Matrix4f projection, float p) {
        ClientLevel l = Minecraft.getInstance().level; if (dome == null || trait == null || forme == null || l == null) return false; if (!bati) batir();
        float[] m = maintenant(l, p); float temps = (l.getGameTime() % 1_728_000 + p) / 20f, clair = m[21];
        RenderSystem.depthMask(false); RenderSystem.disableBlend(); RenderSystem.disableCull(); RenderSystem.setShaderColor(1, 1, 1, 1); fond(dome, m); trace(cube, dome, vue, projection);
        Matrix4f tourne = new Matrix4f().rotateY(-Mth.HALF_PI).rotateX(l.getTimeOfDay(p) * Mth.TWO_PI), ciel = new Matrix4f(vue).mul(tourne), fixe = new Matrix4f(); RenderSystem.enableBlend(); RenderSystem.blendFuncSeparate(770, 1, 1, 0); trait.safeGetUniform("Temps").set(temps % 4000);
        boolean vide = o.has("vide"); float entre = vide ? 1 : java.lang.Math.max(0, m[16] + .25f * (1 - m[16] - m[17]));
        lumiere(voile, ciel, tourne, projection, entre * clair); lumiere(etoiles, ciel, tourne, projection, entre * clair); lumiere(traits, ciel, tourne, projection, entre * clair);
        if (filet != null) lumiere(filet, vue, fixe, projection, part(o.getAsJsonObject("trame"), m) * (.35f + .65f * clair)); int i = 0; for (VertexBuffer a : arches) lumiere(a, vue, fixe, projection, part(o.getAsJsonArray("arches").get(i++).getAsJsonObject(), m) * (.35f + .65f * clair));
        lumiere(soleil, ciel, tourne, projection, clair); lumiere(lunes[l.getMoonPhase() & 7], ciel, tourne, projection, clair);
        if (univers) for (Lointains.Monde w : Lointains.liste()) lumiere(w.forme(), vue, fixe, projection, (.35f + .65f * m[16]) * (.4f + .6f * clair) * w.force());
        float lever = univers ? Aurore.force() * (.3f + .7f * m[16]) * (.4f + .6f * clair) : 0; if (lever > .004f) { int c = Lointains.teinte; trait.safeGetUniform("Tourne").set(fixe); RenderSystem.setShaderColor((c >> 16 & 255) / 255f, (c >> 8 & 255) / 255f, (c & 255) / 255f, lever); trace(Aurore.forme(), trait, new Matrix4f(vue).rotateY(.12f * Mth.sin(temps * .06f)), projection); RenderSystem.setShaderColor(1, 1, 1, 1); }
        if (!solides.isEmpty()) {
            RenderSystem.disableBlend(); RenderSystem.enableDepthTest(); RenderSystem.depthFunc(GL11.GL_LEQUAL); RenderSystem.depthMask(true); RenderSystem.enableCull(); fond(forme, m); forme.safeGetUniform("Nuit").set(m[16]); forme.safeGetUniform("Brume").set(vide ? -1f : 900f * (1 - .55f * l.getRainLevel(p)));
            for (Solide s : solides) { Matrix4f q = place(s, temps); forme.safeGetUniform("Modele").set(q); trace(s.v, forme, vue, projection); } RenderSystem.depthMask(false);
        }
        VertexBuffer.unbind(); RenderSystem.defaultBlendFunc(); RenderSystem.disableBlend(); RenderSystem.enableCull(); RenderSystem.depthMask(true); return true;
    }
    private static float part(JsonObject o, float[] m) { return Mth.lerp(m[16], o.get("jour").getAsFloat(), o.get("nuit").getAsFloat()); }
    private static void trace(VertexBuffer v, ShaderInstance s, Matrix4f vue, Matrix4f projection) { v.bind(); v.drawWithShader(vue, projection, s); }
    private static void lumiere(VertexBuffer v, Matrix4f vue, Matrix4f tourne, Matrix4f projection, float force) { if (v == null || force < .004f) return; RenderSystem.setShaderColor(1, 1, 1, force); trait.safeGetUniform("Tourne").set(tourne); trace(v, trait, vue, projection); RenderSystem.setShaderColor(1, 1, 1, 1); }
    private static void fond(ShaderInstance s, float[] m) { s.safeGetUniform("Haut").set(m[0], m[1], m[2]); s.safeGetUniform("Horizon").set(m[3], m[4], m[5]); s.safeGetUniform("Bas").set(m[6], m[7], m[8]); s.safeGetUniform("Lueur").set(m[12], m[13], m[14], m[15]); s.safeGetUniform("Soleil").set(m[18], m[19], m[20] + 1e-3f); }
    private static Matrix4f place(Solide s, float temps) {
        if (s.ou == null) { if (s.vitesse == 0 && s.echelle == 1 && s.place < 0) return new Matrix4f(); Vector3f d = new Vector3f(s.a).sub(s.de); float n = d.length(), k = Mth.frac(s.place + temps * s.vitesse / n); d.div(n); return new Matrix4f().translate(new Vector3f(s.de).fma(k * n, d)).rotate(new Quaternionf().rotationTo(new Vector3f(1, 0, 0), d)).rotateX(temps * Mth.DEG_TO_RAD * s.tour).scale(s.echelle); }
        return new Matrix4f().translate(s.ou.x, s.ou.y + s.echelle * .04f * Mth.sin(temps * .05f + s.ou.x), s.ou.z).rotateY(Mth.DEG_TO_RAD * (s.cap + temps * s.tour)).rotateZ(Mth.DEG_TO_RAD * s.penche).scale(s.echelle);
    }

    // --- bâtir ------------------------------------------------------------------------------------------------------------
    private static BufferBuilder lumieres() { return Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX_COLOR); }
    private void batir() {
        bati = true; BufferBuilder b = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION); for (int a = 0; a < 3; a++) for (int s = -1; s <= 1; s += 2) for (int[] q : new int[][]{{-1, -1}, {1, -1}, {1, 1}, {-1, 1}}) { float[] v = new float[3]; v[a] = 100 * s; v[(a + 1) % 3] = 100 * q[0]; v[(a + 2) % 3] = 100 * q[1]; b.addVertex(v[0], v[1], v[2]); } cube = Rendu.envoyer(b);
        var hasard = new java.util.Random(10842); int n = o.get("etoiles").getAsInt(), ce = o.has("etoile") ? couleur(o, "etoile") : 0xFFFFFF; List<Vec3> vives = new ArrayList<>(); b = lumieres();
        for (int i = 0; i < n; i++) { Vec3 d = hasard(hasard); boolean vive = i < n / 7; int c = switch (hasard.nextInt(6)) { case 0 -> 0xFFD2A0; case 1 -> 0xB9A4FF; case 2 -> 0x9FF3E6; default -> ce; }; float r = vive ? .42f + hasard.nextFloat() * .3f : .13f + hasard.nextFloat() * .17f; if (vive) vives.add(d); disque(b, d, 0, r, c, vive ? 1 : .35f + hasard.nextFloat() * .5f, 0, vive ? 8 : 4, 2, hasard.nextFloat(), 1); if (vive) disque(b, d, 0, r * 3.2f, c, .16f, 0, 8, 2, hasard.nextFloat(), 1); } etoiles = Rendu.envoyer(b);
        int liens = o.has("liens") ? o.get("liens").getAsInt() : 0; if (liens > 0 && vives.size() > 3) { b = lumieres(); int c = o.has("lien") ? couleur(o, "lien") : ce, faits = 0; Set<Long> vus = new HashSet<>(); for (int tour = 0; tour < 3 && faits < liens; tour++) for (int i = 0; i < vives.size() && faits < liens; i++) { int j = proche(vives, i, tour); if (tour > 0 && hasard.nextInt(3) > 0 || vives.get(i).distanceTo(vives.get(j)) > .42 || !vus.add((long) java.lang.Math.min(i, j) << 32 | java.lang.Math.max(i, j))) continue; fil(b, vives.get(i), vives.get(j), .16f, c, .5f, hasard.nextFloat(), 2, 6); faits++; } traits = Rendu.envoyer(b); }
        if (o.has("voile")) voile = voile(o.getAsJsonArray("voile"));
        if (o.has("trame")) filet = filet(o.getAsJsonObject("trame"), hasard);
        if (o.has("arches")) for (JsonElement e : o.getAsJsonArray("arches")) { JsonObject x = e.getAsJsonObject(); b = lumieres(); Vec3 d = Rendu.vers(x.get("azimut").getAsFloat(), x.get("hauteur").getAsFloat()); float r = x.get("rayon").getAsFloat(), w = x.get("large").getAsFloat(); int c = couleur(x, "couleur"); float[][] bandes = {{0, .10f, .15f, .9f}, {.10f, .16f, .9f, .1f}, {.2f, .5f, .30f, .22f}, {.5f, .56f, .5f, .45f}, {.6f, .86f, .26f, .12f}, {.9f, .97f, .7f, .1f}}; for (float[] q : bandes) anneau(b, d, r + (q[0] - .5f) * w, r + (q[1] - .5f) * w, c, q[2], q[3], 128); arches.add(Rendu.envoyer(b)); }
        if (o.has("soleil")) { JsonObject x = o.getAsJsonObject("soleil"); int c = couleur(x, "couleur"); float r = (float) java.lang.Math.tan(java.lang.Math.toRadians(x.get("taille").getAsFloat() / 2)) * 100; Vec3 d = new Vec3(0, 1, 0); b = lumieres(); disque(b, d, 0, r * 3.4f, c, .32f, 0, 48, 2, 0, 0); disque(b, d, 0, r * .62f, melange(c, 0xFFFFFF, .75f), 1, 1, 48, 5, 0, 0); disque(b, d, r * .62f, r * .70f, c, 1, 0, 48, 5, 0, 0); disque(b, d, r * .9f, r * .95f, c, 0, 1, 48, 5, 0, 0); disque(b, d, r * .95f, r * 1.07f, melange(c, 0xFFFFFF, .3f), 1, 1, 48, 5, 0, 0); disque(b, d, r * 1.07f, r * 1.13f, c, 1, 0, 48, 5, 0, 0); soleil = Rendu.envoyer(b); }
        if (o.has("lune")) { JsonObject x = o.getAsJsonObject("lune"); int c = couleur(x, "couleur"); float r = (float) java.lang.Math.tan(java.lang.Math.toRadians(x.get("taille").getAsFloat() / 2)) * 100; for (int f = 0; f < 8; f++) lunes[f] = lune(c, r, f); }
        List<VertexBuffer> tubes = new ArrayList<>(); if (o.has("tuyaux")) for (JsonElement e : o.getAsJsonArray("tuyaux")) { JsonObject x = e.getAsJsonObject(); VertexBuffer v = tuyau(point(x, "de"), point(x, "a"), x.get("rayon").getAsFloat(), couleur(x, "couleur"), x.has("lampe") ? couleur(x, "lampe") : -1); tubes.add(v); solides.add(new Solide(v, x, null, null, null, 1, -1, 0, 0, 0, 0)); }
        if (o.has("silhouettes")) for (JsonElement e : o.getAsJsonArray("silhouettes")) { JsonObject x = e.getAsJsonObject(); String k = x.get("forme").getAsString(); JsonArray bo = o.getAsJsonObject("formes").getAsJsonArray(k); VertexBuffer v = formes.computeIfAbsent(k, z -> boites(bo)); JsonObject t = x.has("tuyau") ? o.getAsJsonArray("tuyaux").get(x.get("tuyau").getAsInt()).getAsJsonObject() : null;
            solides.add(new Solide(v, x, t == null ? null : point(t, "de"), t == null ? null : point(t, "a"), t == null ? point(x, "ou") : null, x.get("taille").getAsFloat() / etendue(bo), t == null ? 0 : x.get("place").getAsFloat(), t == null ? 0 : x.get("vitesse").getAsFloat(), x.get("tour").getAsFloat(), x.get("penche").getAsFloat(), x.get("cap").getAsFloat())); }
    }
    void jeter() { for (VertexBuffer v : new VertexBuffer[]{cube, etoiles, traits, voile, filet, soleil}) if (v != null) v.close(); for (VertexBuffer v : lunes) if (v != null) v.close(); arches.forEach(VertexBuffer::close); Set<VertexBuffer> s = Collections.newSetFromMap(new IdentityHashMap<>()); solides.forEach(x -> s.add(x.v)); s.forEach(v -> { if (v != null) v.close(); }); cube = etoiles = traits = voile = filet = soleil = null; Arrays.fill(lunes, null); arches.clear(); solides.clear(); formes.clear(); bati = false; }

    private static Vector3f point(JsonObject o, String k) { JsonArray a = o.getAsJsonArray(k); return new Vector3f(a.get(0).getAsFloat(), a.get(1).getAsFloat(), a.get(2).getAsFloat()); }
    private static float etendue(JsonArray b) { float a = 1e9f, z = -1e9f; for (JsonElement e : b) { a = java.lang.Math.min(a, e.getAsJsonArray().get(0).getAsFloat()); z = java.lang.Math.max(z, e.getAsJsonArray().get(3).getAsFloat()); } return z - a; }
    private static Vec3 hasard(java.util.Random h) { double y = h.nextDouble() * 2 - 1, a = h.nextDouble() * java.lang.Math.PI * 2, w = java.lang.Math.sqrt(1 - y * y); return new Vec3(java.lang.Math.cos(a) * w, y, java.lang.Math.sin(a) * w); }
    private static int proche(List<Vec3> l, int i, int rang) { Integer[] t = new Integer[l.size()]; Arrays.setAll(t, x -> x); Arrays.sort(t, Comparator.comparingDouble(x -> l.get(x).distanceToSqr(l.get(i)))); return t[java.lang.Math.min(rang + 1, t.length - 1)]; }
    static int melange(int a, int b, float f) { int o = 0; for (int i = 0; i < 24; i += 8) o |= (int) Mth.lerp(f, a >> i & 255, b >> i & 255) << i; return o; }
    private static void point(BufferBuilder b, Vec3 p, float u, float v, int c, float a) { b.addVertex((float) p.x, (float) p.y, (float) p.z).setUv(u, v).setColor((int) (Mth.clamp(a, 0, 1) * 255) << 24 | c); }
    /** Un anneau face à l'œil. carre : 2 un rond, plus grand un carré aux coins ronds. */
    static void disque(BufferBuilder b, Vec3 d, float r0, float r1, int c, float a0, float a1, int S, float carre, float phase, float quoi) {
        Vec3 u = d.cross(java.lang.Math.abs(d.y) > .95 ? new Vec3(1, 0, 0) : new Vec3(0, 1, 0)).normalize(), w = u.cross(d), o = d.scale(99);
        for (int s = 0; s < S; s++) for (int q = 0; q < 4; q++) { boolean dehors = q == 1 || q == 2; float t = (s + (q >= 2 ? 1 : 0)) * Mth.TWO_PI / S, x = Mth.cos(t), y = Mth.sin(t), r = dehors ? r1 : r0; if (carre != 2) r /= (float) java.lang.Math.pow(java.lang.Math.pow(java.lang.Math.abs(x), carre) + java.lang.Math.pow(java.lang.Math.abs(y), carre), 1 / carre); point(b, o.add(u.scale(x * r)).add(w.scale(y * r)), phase, quoi, c, dehors ? a1 : a0); }
    }
    /** Un trait le long du ciel, aux bords fondus. */
    private static void fil(BufferBuilder b, Vec3 a, Vec3 z, float large, int c, float force, float phase, float quoi, int N) {
        Vec3 cote = a.cross(z).normalize().scale(large); Vec3 p = null; for (int i = 0; i <= N; i++) { float k = i / (float) N; Vec3 q = a.lerp(z, k).normalize().scale(98); if (p != null) for (int s = -1; s <= 1; s += 2) { float k0 = (i - 1) / (float) N; point(b, p, phase + k0 * .5f, quoi, c, force); point(b, p.add(cote.scale(s)), phase + k0 * .5f, quoi, c, 0); point(b, q.add(cote.scale(s)), phase + k * .5f, quoi, c, 0); point(b, q, phase + k * .5f, quoi, c, force); } p = q; }
    }
    /** Un cercle du ciel, autour de d, de l'angle r0 à r1. */
    private static void anneau(BufferBuilder b, Vec3 d, float r0, float r1, int c, float a0, float a1, int S) {
        Vec3 u = d.cross(java.lang.Math.abs(d.y) > .95 ? new Vec3(1, 0, 0) : new Vec3(0, 1, 0)).normalize(), w = u.cross(d); for (int s = 0; s < S; s++) for (int q = 0; q < 4; q++) { boolean dehors = q == 1 || q == 2; double t = (s + (q >= 2 ? 1 : 0)) * java.lang.Math.PI * 2 / S, r = java.lang.Math.toRadians(dehors ? r1 : r0); Vec3 p = d.scale(java.lang.Math.cos(r)).add(u.scale(java.lang.Math.sin(r) * java.lang.Math.cos(t))).add(w.scale(java.lang.Math.sin(r) * java.lang.Math.sin(t))); point(b, p.scale(98), 0, 0, c, dehors ? a1 : a0); }
    }
    /** La lune est une face de cubion : 6 × 6 points, allumés selon la phase. */
    private static VertexBuffer lune(int c, float r, int phase) {
        BufferBuilder b = lumieres(); Vec3 d = new Vec3(0, -1, 0); disque(b, d, 0, r * 2.6f, c, .20f, 0, 40, 2, 0, 0); disque(b, d, r * .90f, r * .95f, c, 0, 1, 40, 5, 0, 0); disque(b, d, r * .95f, r * 1.05f, c, 1, 1, 40, 5, 0, 0); disque(b, d, r * 1.05f, r * 1.10f, c, 1, 0, 40, 5, 0, 0); float plein = Mth.cos(phase * Mth.PI / 4);
        for (int i = 0; i < 6; i++) for (int j = 0; j < 6; j++) { float x = (i - 2.5f) / 3, y = (j - 2.5f) / 3; if (x * x + y * y > 1.12f) continue; float bord = (float) java.lang.Math.sqrt(java.lang.Math.max(0, 1.12f - y * y)); boolean on = phase == 0 || phase < 4 && x < bord * plein || phase > 4 && x > -bord * plein; float X = x * r * .72f, Z = y * r * .72f, s = r * .085f; for (float[] q : new float[][]{{-s, -s}, {s, -s}, {s, s}, {-s, s}}) point(b, new Vec3(X + q[0], -99, Z + q[1]), 0, 0, on ? melange(c, 0xFFFFFF, .5f) : c, on ? 1 : .10f); }
        return Rendu.envoyer(b);
    }
    /** Une bande de brume colorée, comme une voie lactée : du bruit calculé une fois, aucun calcul par point ensuite. */
    private static VertexBuffer voile(JsonArray v) {
        int c0 = Integer.parseInt(v.get(0).getAsString().substring(1), 16), c1 = Integer.parseInt(v.get(1).getAsString().substring(1), 16), S = 160, T = 26; BufferBuilder b = lumieres(); Vec3 d = new Vec3(.55, .25, .8).normalize(), u = d.cross(new Vec3(0, 1, 0)).normalize(), w = u.cross(d); var bruit = new net.minecraft.world.level.levelgen.synth.PerlinSimplexNoise(net.minecraft.util.RandomSource.create(77), List.of(0, 1, 2, 3));
        for (int s = 0; s < S; s++) for (int t = 0; t < T; t++) for (int q = 0; q < 4; q++) { int i = (s + (q >= 2 ? 1 : 0)) % S, j = t + (q == 1 || q == 2 ? 1 : 0); double a = i * java.lang.Math.PI * 2 / S, k = j * 2.0 / T - 1, x = java.lang.Math.cos(a), y = java.lang.Math.sin(a), g = k * .62; Vec3 p = d.scale(java.lang.Math.sin(g)).add(u.scale(java.lang.Math.cos(g) * x)).add(w.scale(java.lang.Math.cos(g) * y)); double f = java.lang.Math.pow(java.lang.Math.max(0, 1 - k * k), 2.2), z = bruit.getValue(p.x * 4.2 + p.z * 1.7, p.y * 4.2 - p.z * 2.9, false) * .5 + .5, z2 = bruit.getValue(p.x * 9 + 40, p.y * 9 + p.z * 7, false) * .5 + .5; float fo = (float) (f * Mth.clamp(z * 1.35 - .28, 0, 1) * (.45 + .75 * z2)); point(b, p.scale(98), 0, 0, melange(c0, c1, (float) Mth.clamp(z2 * 1.4 - .2 + k * .3, 0, 1)), fo * .42f); }
        return Rendu.envoyer(b);
    }
    /** Un filet de triangles tendu sur tout le ciel, parcouru d'impulsions, avec un point à chaque nœud. */
    private static VertexBuffer filet(JsonObject o, java.util.Random h) {
        int c = couleur(o, "couleur"); double f = (1 + java.lang.Math.sqrt(5)) / 2; List<Vec3> s = new ArrayList<>(); for (double[] p : new double[][]{{-1, f, 0}, {1, f, 0}, {-1, -f, 0}, {1, -f, 0}, {0, -1, f}, {0, 1, f}, {0, -1, -f}, {0, 1, -f}, {f, 0, -1}, {f, 0, 1}, {-f, 0, -1}, {-f, 0, 1}}) s.add(new Vec3(p[0], p[1], p[2]).normalize());
        List<Vec3[]> t = new ArrayList<>(); int[] F = {0, 11, 5, 0, 5, 1, 0, 1, 7, 0, 7, 10, 0, 10, 11, 1, 5, 9, 5, 11, 4, 11, 10, 2, 10, 7, 6, 7, 1, 8, 3, 9, 4, 3, 4, 2, 3, 2, 6, 3, 6, 8, 3, 8, 9, 4, 9, 5, 2, 4, 11, 6, 2, 10, 8, 6, 7, 9, 8, 1}; for (int i = 0; i < F.length; i += 3) t.add(new Vec3[]{s.get(F[i]), s.get(F[i + 1]), s.get(F[i + 2])});
        for (int n = 1; n < o.get("maille").getAsInt(); n++) { List<Vec3[]> r = new ArrayList<>(); for (Vec3[] q : t) { Vec3 a = q[0].add(q[1]).normalize(), b = q[1].add(q[2]).normalize(), d = q[2].add(q[0]).normalize(); r.add(new Vec3[]{q[0], a, d}); r.add(new Vec3[]{q[1], b, a}); r.add(new Vec3[]{q[2], d, b}); r.add(new Vec3[]{a, b, d}); } t = r; }
        BufferBuilder b = lumieres(); Set<String> vus = new HashSet<>(); for (Vec3[] q : t) for (int i = 0; i < 3; i++) { Vec3 a = q[i], z = q[(i + 1) % 3]; if (a.y < -.2 && z.y < -.2) continue; String ka = cle(a), kz = cle(z); if (vus.add(ka)) disque(b, a, 0, .7f, c, .9f, 0, 6, 2, h.nextFloat(), 1); if (vus.add(ka.compareTo(kz) < 0 ? ka + kz : kz + ka)) fil(b, a, z, .17f, c, .6f, h.nextFloat(), 2, 6); }
        return Rendu.envoyer(b);
    }
    private static String cle(Vec3 v) { return java.lang.Math.round(v.x * 500) + "," + java.lang.Math.round(v.y * 500) + "," + java.lang.Math.round(v.z * 500) + ";"; }

    // --- ce qui a un volume ------------------------------------------------------------------------------------------------
    private static BufferBuilder volumes() { return Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX_COLOR_NORMAL); }
    private static VertexBuffer boites(JsonArray l) {
        BufferBuilder b = volumes(); for (JsonElement e : l) { JsonArray x = e.getAsJsonArray(); float[] p = new float[6]; for (int i = 0; i < 6; i++) p[i] = x.get(i).getAsFloat(); int c = 0xFF000000 | Integer.parseInt(x.get(6).getAsString().substring(1), 16); float on = x.get(7).getAsInt();
            for (int a = 0; a < 3; a++) for (int s = 0; s < 2; s++) for (int k = 0; k < 4; k++) { int j = s == 1 ? k : 3 - k, u = (a + 1) % 3, w = (a + 2) % 3; float[] v = new float[3], n = new float[3]; v[a] = p[a + 3 * s]; v[u] = p[j == 1 || j == 2 ? u + 3 : u]; v[w] = p[j >= 2 ? w + 3 : w]; n[a] = s == 1 ? 1 : -1; b.addVertex(v[0], v[1], v[2]).setUv(on, 0).setColor(c).setNormal(n[0], n[1], n[2]); } }
        return Rendu.envoyer(b);
    }
    /** Un tuyau rond à douze pans, avec ses bagues ; coupé en tronçons pour que la brume le mange peu à peu. */
    private static VertexBuffer tuyau(Vector3f de, Vector3f a, float r, int c, int lampe) {
        BufferBuilder b = volumes(); Vector3f d = new Vector3f(a).sub(de); float n = d.length(); d.div(n); Vector3f u = new Vector3f(d).cross(0, 1, 0).normalize(), w = new Vector3f(u).cross(d); int N = 32; for (int i = 0; i < N; i++) { float x = i * n / N; cylindre(b, de, d, u, w, x, x + n / N, r, c, 0); cylindre(b, de, d, u, w, x + n / N * .46f, x + n / N * .54f, r * 1.16f, melange(c, 0, .25f), 0); if (lampe >= 0) cylindre(b, de, d, u, w, x + n / N * .492f, x + n / N * .508f, r * 1.3f, lampe, 1); } return Rendu.envoyer(b);
    }
    private static void cylindre(BufferBuilder b, Vector3f o, Vector3f d, Vector3f u, Vector3f w, float x0, float x1, float r, int c, float on) {
        final int S = 12; for (int s = 0; s < S; s++) { for (int k = 0; k < 4; k++) { float t = (s + (k >= 2 ? 1 : 0)) * Mth.TWO_PI / S; Vector3f n = new Vector3f(u).mul(Mth.cos(t)).fma(Mth.sin(t), w), p = new Vector3f(o).fma(k == 1 || k == 2 ? x1 : x0, d).fma(r, n); b.addVertex(p.x, p.y, p.z).setUv(on, 0).setColor(0xFF000000 | c).setNormal(n.x, n.y, n.z); }
            for (int f = 0; f < 2; f++) for (int k = 0; k < 4; k++) { int j = f == 0 ? k : 3 - k; float t = (s + (j >= 2 ? 1 : 0)) * Mth.TWO_PI / S; Vector3f n = new Vector3f(u).mul(Mth.cos(t)).fma(Mth.sin(t), w), p = new Vector3f(o).fma(f == 0 ? x0 : x1, d).fma(j == 1 || j == 2 ? r : r * .6f, n), m = new Vector3f(d).mul(f == 0 ? -1 : 1); b.addVertex(p.x, p.y, p.z).setUv(on, 0).setColor(0xFF000000 | c).setNormal(m.x, m.y, m.z); } }
    }
}
