package nexus.client;

import com.google.gson.*;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.*;
import java.util.*;
import net.minecraft.client.*;
import net.minecraft.client.renderer.*;
import net.minecraft.network.Connection;
import net.minecraft.util.Mth;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.material.FogType;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.client.event.*;
import net.neoforged.neoforge.common.ModConfigSpec;
import nexus.*;
import org.joml.*;

/** Ce que l'univers dit de son ciel, de son brouillard et de sa lumière (Rendus), dessiné ici ; aussi pour le monde qu'on voit par une porte. Le shader : Shaders. */
public final class Rendu {
    public enum Reglage { TOUT, SANS_SHADERS, AUCUN }
    static final ModConfigSpec SPEC; private static final ModConfigSpec.EnumValue<Reglage> REGLAGE; static final ModConfigSpec.EnumValue<Ressentis.Reglage> RESSENTIS; static final ModConfigSpec.EnumValue<nexus.Frissons.Reglage> FRISSONS; private static final ModConfigSpec.ConfigValue<String> CIEL; static { var b = new ModConfigSpec.Builder(); REGLAGE = b.defineEnum("rendus", Reglage.TOUT); RESSENTIS = b.defineEnum("ressentis", Ressentis.Reglage.TOUT); FRISSONS = b.comment("Les moments qui font peur : COMPLET, DOUX (rien de près, rien de brusque) ou COUPE (jamais)").defineEnum("frissons", nexus.Frissons.Reglage.COMPLET); nexus.client.aisance.Aisance.reglages(b); CIEL = b.comment("Le ciel choisi avec /ciel ; vide : celui de l'univers, « normal » : celui du jeu").define("ciel", ""); SPEC = b.build(); }
    static Reglage reglage() { Reglage r = SPEC.isLoaded() ? REGLAGE.get() : Reglage.TOUT; return r == Reglage.TOUT && nexus.client.aisance.Aisance.shadersCoupes() ? Reglage.SANS_SHADERS : r; }

    private static String choisi() { return SPEC.isLoaded() ? CIEL.get() : ""; }
    /** « /ciel » : les ciels de la dimension où l'on est, et celui du jeu. */
    private static void commande(RegisterClientCommandsEvent e) {
        e.getDispatcher().register(net.minecraft.commands.Commands.literal("ciel").executes(c -> { Vu v = brut(); if (v == null || v.voutes.isEmpty()) dire("Pas d'autre ciel ici"); else dire("Ciels : " + String.join(" · ", v.voutes.keySet()) + " · normal"); return 1; })
            .then(net.minecraft.commands.Commands.argument("nom", com.mojang.brigadier.arguments.StringArgumentType.word()).suggests((c, b) -> { Vu v = brut(); List<String> l = new ArrayList<>(v == null ? Set.of() : v.voutes.keySet()); l.add(NORMAL); return net.minecraft.commands.SharedSuggestionProvider.suggest(l, b); }).executes(c -> { String n = com.mojang.brigadier.arguments.StringArgumentType.getString(c, "nom"); Vu v = brut(); if (!n.equals(NORMAL) && (v == null || !v.voutes.containsKey(n))) { dire("Pas de ciel « " + n + " » ici"); return 0; } CIEL.set(n); SPEC.save(); dire("Ciel : " + (n.equals(NORMAL) ? "celui du jeu" : v.voutes.get(n).nom)); return 1; })));
    }
    static final String NORMAL = "normal";
    public static void mondes(Reseau.MondesVus m) { Lointains.recevoir(m); }

    record Astre(int couleur, float taille, float azimut, float hauteur, boolean anneau) {}
    static final class Vu {
        int haut, horizon, bas, etoile, brouillard = -1, teinte = 0xFFFFFF; float debut, fin, minimum; int etoiles; boolean ciel, nuages, exige; final List<Astre> astres = new ArrayList<>(); String glsl; int ex, ey, ez, nuit = -1; float part = -1; final Map<String, Voute> voutes = new LinkedHashMap<>();
        /** Le ciel choisi, s'il vit avec les heures. */ Voute voute() { if (voutes.isEmpty()) return null; Voute v = voutes.get(choisi()); return v != null ? v : voutes.values().iterator().next(); }
        private VertexBuffer dome, lueurs;
        void jeter() { for (VertexBuffer v : new VertexBuffer[]{dome, lueurs}) if (v != null) v.close(); dome = lueurs = null; voutes.values().forEach(Voute::jeter); }
    }
    /** Une partie en cours, une connexion : pendant un passage il y en a deux, et chacune garde ses rendus. */
    private static final Map<Connection, Map<String, Vu>> RECUS = new WeakHashMap<>();

    public static void recevoir(Reseau.RenduVu m, Connection c) {
        RECUS.keySet().removeIf(k -> { if (k == c || k.isConnected()) return false; RECUS.get(k).values().forEach(Vu::jeter); return true; });
        Map<String, Vu> l = RECUS.computeIfAbsent(c, k -> new HashMap<>()); JsonObject o = Rendus.relire(m.corps()); Vu avant = o == null || l.size() > 96 ? l.remove(m.cle()) : l.put(m.cle(), lire(o)); if (avant != null) avant.jeter();
        // compilé dès maintenant : quand la porte s'ouvrira, ou quand on arrivera, il est prêt
        if (l.get(m.cle()) instanceof Vu v && v.glsl != null) Shaders.preparer(v.glsl);
    }
    private static int c(JsonObject o, String k, int d) { return o.has(k) ? Integer.parseInt(o.get(k).getAsString().substring(1), 16) : d; }
    private static Vu lire(JsonObject o) {
        Vu v = new Vu();
        if (o.has("brouillard")) { JsonObject b = o.getAsJsonObject("brouillard"); v.brouillard = c(b, "couleur", 0); if (b.has("fin")) { v.debut = b.get("debut").getAsFloat(); v.fin = b.get("fin").getAsFloat(); } }
        if (o.has("ciel")) { JsonObject c = o.getAsJsonObject("ciel"); v.ciel = true; v.haut = c(c, "haut", 0); v.horizon = c(c, "horizon", v.brouillard >= 0 ? v.brouillard : v.haut); v.bas = c(c, "bas", v.horizon); v.etoile = c(c, "etoile", 0xFFFFFF); v.etoiles = c.get("etoiles").getAsInt(); v.nuages = c.get("nuages").getAsBoolean();
            for (JsonElement e : c.getAsJsonArray("astres")) { JsonObject a = e.getAsJsonObject(); v.astres.add(new Astre(c(a, "couleur", 0xFFFFFF), a.get("taille").getAsFloat(), a.get("azimut").getAsFloat(), a.get("hauteur").getAsFloat(), a.get("anneau").getAsBoolean())); } }
        if (o.has("ciel") && o.getAsJsonObject("ciel").has("heures")) { v.voutes.put("nexus", new Voute(o.getAsJsonObject("ciel"), "nexus")); if (o.has("variantes")) for (var e : o.getAsJsonObject("variantes").entrySet()) if (e.getValue().getAsJsonObject().has("heures")) v.voutes.put(e.getKey(), new Voute(e.getValue().getAsJsonObject(), e.getKey())); }
        if (o.has("brouillard") && o.getAsJsonObject("brouillard").has("part")) v.part = o.getAsJsonObject("brouillard").get("part").getAsFloat(); if (o.has("lumiere")) v.nuit = c(o.getAsJsonObject("lumiere"), "nuit", -1);
        if (o.has("lumiere")) { JsonObject l = o.getAsJsonObject("lumiere"); v.teinte = c(l, "teinte", 0xFFFFFF); v.minimum = l.get("minimum").getAsFloat(); }
        if (o.has("glsl")) v.glsl = o.get("glsl").getAsString(); v.exige = o.has("exige"); if (o.has("ecart")) { JsonArray a = o.getAsJsonArray("ecart"); v.ex = a.get(0).getAsInt(); v.ey = a.get(1).getAsInt(); v.ez = a.get(2).getAsInt(); } return v;
    }

    /** Le rendu du monde qu'on dessine en ce moment : celui du joueur, ou celui derrière une porte. */
    static Vu courant() {
        Minecraft mc = Minecraft.getInstance(); if (mc.level == null || RECUS.isEmpty() || reglage() == Reglage.AUCUN) return null; var p = Pochoir.la(); var oeil = mc.cameraEntity; return a(p != null ? p.x : oeil != null ? oeil.getX() : 0);
    }
    /** Un ciel qui vit avec les heures laisse sa place au paquet de shaders du joueur, et à « /ciel normal ». */
    private static Vu a(double x) { Vu v = brut(x); return v == null || !v.voutes.isEmpty() && (Shaders.paquet() || choisi().equals(NORMAL)) ? null : v; }
    private static Vu brut() { var j = Minecraft.getInstance().player; return j == null ? null : brut(j.getX()); }
    private static Vu brut(double x) { Minecraft mc = Minecraft.getInstance(); if (mc.level == null || mc.getConnection() == null || reglage() == Reglage.AUCUN) return null; var l = RECUS.get(mc.getConnection().getConnection()); return l == null || l.isEmpty() ? null : l.get(Rendus.cle(mc.level, x)); }

    static void brancher(IEventBus jeu) {
        jeu.addListener((ViewportEvent.ComputeFogColor e) -> { Vu v = a(e.getCamera().getPosition().x); if (v == null || !clair(e.getCamera())) return; Voute w = v.voute(); if (w != null) { float[] f = w.fond(Minecraft.getInstance().level, (float) e.getPartialTick(), e.getCamera().getLookVector()); e.setRed(f[0]); e.setGreen(f[1]); e.setBlue(f[2]); return; } if (v.brouillard < 0) return; e.setRed(r(v.brouillard)); e.setGreen(g(v.brouillard)); e.setBlue(b(v.brouillard)); });
        jeu.addListener((ViewportEvent.RenderFog e) -> { if (e.getMode() != FogRenderer.FogMode.FOG_TERRAIN || e.getType() != FogType.NONE) return; if (clair(e.getCamera()) && Panoramas.brume(e)) return; Vu v = a(e.getCamera().getPosition().x); if (v == null || !clair(e.getCamera())) return; if (v.part >= 0 && v.voute() != null) { e.setNearPlaneDistance(java.lang.Math.min(e.getNearPlaneDistance(), e.getFarPlaneDistance() * v.part)); e.setCanceled(true); return; } if (v.fin <= 0) return; float f = java.lang.Math.min(v.fin, e.getFarPlaneDistance()); e.setNearPlaneDistance(java.lang.Math.min(v.debut, f - 1)); e.setFarPlaneDistance(f); e.setCanceled(true); });
        jeu.addListener((ClientPlayerNetworkEvent.LoggingOut e) -> { RECUS.forEach((c, l) -> { if (!c.isConnected()) l.values().forEach(Vu::jeter); }); RECUS.keySet().removeIf(c -> !c.isConnected()); });
        Panoramas.brancher(jeu); jeu.addListener(Rendu::commande); jeu.addListener(Ambiance::tour); jeu.addListener((ClientPlayerNetworkEvent.LoggingOut e) -> { if (!Bascule.enCours()) Lointains.quitter(); });
        jeu.addListener((ClientTickEvent.Post e) -> { while (TOUCHE.consumeClick()) changer(); prevenir(); });
    }
    static final KeyMapping TOUCHE = new KeyMapping("key.nexus.rendus", com.mojang.blaze3d.platform.InputConstants.KEY_F9, "key.categories.nexus");
    private static void changer() {
        Reglage n = Reglage.values()[(reglage().ordinal() + 1) % 3]; REGLAGE.set(n); SPEC.save(); if (n == Reglage.TOUT) Shaders.pardonner();
        dire(switch (n) { case TOUT -> "Rendus des univers : tout"; case SANS_SHADERS -> "Rendus des univers : sans shaders"; case AUCUN -> "Rendus des univers : aucun"; });
    }
    static void dire(String s) { var j = Minecraft.getInstance().player; if (j != null) j.displayClientMessage(net.minecraft.network.chat.Component.literal(s), true); }
    /** L'univers tient à son shader et on ne le montre pas : une phrase, une fois par arrivée. */
    private static Object prevenu; private static int depuis;
    private static void prevenir() { Minecraft mc = Minecraft.getInstance(); if (mc.level == null) { prevenu = null; return; } if (mc.level == prevenu) return; if (++depuis % 40 != 0) return; prevenu = mc.level; Vu v = courant(); if (v != null && v.exige && v.glsl != null && !Shaders.marche(v.glsl)) dire("Cet univers a son propre rendu, coupé ou impossible ici : version simple"); }

    /** Ni sous l'eau, ni aveugle : là, le jeu a raison. */
    static boolean clair(Camera c) { return c.getFluidInCamera() == FogType.NONE && !(c.getEntity() instanceof LivingEntity e && (e.hasEffect(MobEffects.BLINDNESS) || e.hasEffect(MobEffects.DARKNESS))); }
    static float r(int c) { return (c >> 16 & 255) / 255f; } static float g(int c) { return (c >> 8 & 255) / 255f; } static float b(int c) { return (c & 255) / 255f; }

    /** mixin/LumiereMixin : la couleur de chaque niveau de lumière. */
    public static void eclairer(Vector3f c, int ciel) { Vu v = courant(); if (v == null) return; Voute w = v.voute(); if (w != null && v.nuit >= 0 && ciel > 0) { float n = w.nuit(Minecraft.getInstance().level) * ciel / 15f; c.set(java.lang.Math.max(c.x, n * r(v.nuit)), java.lang.Math.max(c.y, n * g(v.nuit)), java.lang.Math.max(c.z, n * b(v.nuit))); } if ( v.teinte == 0xFFFFFF && v.minimum == 0) return; float r = r(v.teinte), g = g(v.teinte), b = b(v.teinte), m = v.minimum; c.set(java.lang.Math.max(c.x * r, m * r), java.lang.Math.max(c.y * g, m * g), java.lang.Math.max(c.z * b, m * b)); }
    /** Deux décors copiés partagent une dimension, donc une table de lumière : celle-ci se refait pour chacun. */
    public static boolean refaire() { Minecraft mc = Minecraft.getInstance(); return Pochoir.la() != null && mc.level != null && mc.level.dimension().location().getPath().startsWith("miroir") && mc.level.dimension().location().getNamespace().equals("nexus"); }
    public static boolean sansNuages() { Vu v = courant(); return v != null && v.ciel && !(v.voute() != null ? v.voute().nuages : v.nuages); }
    /** mixin/NuagesMixin : les nuages prennent la teinte de l'heure. */ public static Vec3 nuage(net.minecraft.client.multiplayer.ClientLevel l, float p, Vec3 c) { Vu v = courant(); Voute w = v == null ? null : v.voute(); return w == null || l != Minecraft.getInstance().level ? c : w.nuage(l, p, c); }

    /** mixin/ObjetMixin. */
    public static MultiBufferSource objet(net.minecraft.world.item.ItemStack s, net.minecraft.world.item.ItemDisplayContext c, MultiBufferSource b) { return Shaders.objet(s, c, b); }

    // --- le ciel ----------------------------------------------------------------------------------------------------------
    /** mixin/CielMixin. false : le ciel du jeu. */
    public static boolean ciel(Matrix4f vue, Matrix4f projection, Camera cam) {
        Vu v = courant(); if (v == null || !v.ciel || !clair(cam)) return false; if (v.voute() != null) return v.voute().dessiner(vue, projection, Minecraft.getInstance().getTimer().getGameTimeDeltaPartialTick(false)); if (v.dome == null) batir(v);
        RenderSystem.depthMask(false); RenderSystem.disableBlend(); RenderSystem.disableCull(); RenderSystem.setShaderColor(1, 1, 1, 1); var s = GameRenderer.getPositionColorShader(); v.dome.bind(); v.dome.drawWithShader(vue, projection, s);
        if (v.lueurs != null) { RenderSystem.enableBlend(); RenderSystem.blendFuncSeparate(770, 1, 1, 0); v.lueurs.bind(); v.lueurs.drawWithShader(vue, projection, s); }
        VertexBuffer.unbind(); RenderSystem.defaultBlendFunc(); RenderSystem.disableBlend(); RenderSystem.enableCull(); RenderSystem.depthMask(true); return true;
    }
    static VertexBuffer envoyer(BufferBuilder b) { MeshData m = b.build(); if (m == null) return null; var v = new VertexBuffer(VertexBuffer.Usage.STATIC); v.bind(); v.upload(m); VertexBuffer.unbind(); return v; }
    private static void batir(Vu v) {
        final int S = 32; float[] h = {-90, -30, -8, 0, 4, 10, 20, 35, 60, 90}; BufferBuilder b = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);
        for (int i = 0; i + 1 < h.length; i++) for (int s = 0; s < S; s++) for (int q = 0; q < 4; q++) { float e = h[q == 1 || q == 2 ? i + 1 : i], a = (s + (q >= 2 ? 1 : 0)) * 360f / S; Vec3 p = vers(a, e).scale(100); float k = e >= 0 ? 1 - (float) java.lang.Math.pow(1 - e / 90, 3.2) : java.lang.Math.min(1, -e / 30); int c = melange(v.horizon, e >= 0 ? v.haut : v.bas, k); b.addVertex((float) p.x, (float) p.y, (float) p.z).setColor(0xFF000000 | c); }
        v.dome = envoyer(b); b = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR); var hasard = new java.util.Random(10842);
        for (int i = 0; i < v.etoiles; i++) { double y = hasard.nextDouble() * 2 - 1, a = hasard.nextDouble() * java.lang.Math.PI * 2, w = java.lang.Math.sqrt(1 - y * y); disque(b, new Vec3(java.lang.Math.cos(a) * w, y, java.lang.Math.sin(a) * w), 0, .16f + hasard.nextFloat() * .22f, v.etoile, .35f + hasard.nextFloat() * .65f, .35f, 4); }
        for (Astre a : v.astres) { Vec3 d = vers(a.azimut, a.hauteur); float t = (float) java.lang.Math.tan(java.lang.Math.toRadians(java.lang.Math.min(a.taille, 80) / 2)) * 100; if (a.anneau) { disque(b, d, t * .86f, t, a.couleur, .15f, 1, 64); disque(b, d, t, t * 1.45f, a.couleur, .55f, 0, 64); disque(b, d, 0, t * .86f, a.couleur, .02f, .15f, 64); } else { disque(b, d, 0, t, a.couleur, 1, .85f, 48); disque(b, d, t, t * 1.8f, a.couleur, .45f, 0, 48); } }
        v.lueurs = envoyer(b);
    }
    static Vec3 vers(float azimut, float hauteur) { double a = java.lang.Math.toRadians(azimut), h = java.lang.Math.toRadians(hauteur); return new Vec3(-java.lang.Math.sin(a) * java.lang.Math.cos(h), java.lang.Math.sin(h), java.lang.Math.cos(a) * java.lang.Math.cos(h)); }
    /** Un anneau à 100 blocs, face à l'œil ; a0 au bord intérieur, a1 au bord extérieur. */
    private static void disque(BufferBuilder b, Vec3 d, float r0, float r1, int c, float a0, float a1, int S) {
        Vec3 u = d.cross(java.lang.Math.abs(d.y) > .95 ? new Vec3(1, 0, 0) : new Vec3(0, 1, 0)).normalize(), w = u.cross(d), o = d.scale(99);
        for (int s = 0; s < S; s++) for (int q = 0; q < 4; q++) { boolean dehors = q == 1 || q == 2; float t = (s + (q >= 2 ? 1 : 0)) * Mth.TWO_PI / S, r = dehors ? r1 : r0; Vec3 p = o.add(u.scale(Mth.cos(t) * r)).add(w.scale(Mth.sin(t) * r)); b.addVertex((float) p.x, (float) p.y, (float) p.z).setColor((int) ((dehors ? a1 : a0) * 255) << 24 | c); }
    }
    private static int melange(int a, int b, float f) { int o = 0; for (int i = 0; i < 24; i += 8) o |= (int) Mth.lerp(f, a >> i & 255, b >> i & 255) << i; return o; }
    private Rendu() {}
}
