package nexus.client.aisance;

import com.mojang.blaze3d.platform.GlUtil;
import com.mojang.blaze3d.vertex.*;
import java.util.*;
import net.minecraft.client.*;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.util.*;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.SpawnEggItem;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.client.event.*;
import net.neoforged.neoforge.common.ModConfigSpec;

/**
 * Le jeu à la mesure du PC : un profil choisi au premier lancement, une qualité qui baisse seule quand ça rame, et des bornes que le jeu tient lui-même, quel que soit le serveur.
 * Rien ici n'écoute le serveur : il envoie ce qu'il veut, ce jeu n'en dessine que ce qu'il peut.
 */
public final class Aisance {
    public enum Choix { AUTO, LEGER, NORMAL, BEAU }
    private static ModConfigSpec.EnumValue<Choix> CHOIX; private static ModConfigSpec.BooleanValue SEUL; private static ModConfigSpec.ConfigValue<String> MACHINE;
    /** Dans les réglages du mod (Rendu.SPEC). */
    public static void reglages(ModConfigSpec.Builder b) {
        CHOIX = b.comment("Ce que ce PC accepte de dessiner. AUTO : d'après la machine").defineEnum("profil", Choix.AUTO); SEUL = b.comment("Baisser la qualité tout seul quand le jeu rame, et la remonter ensuite").define("qualite_automatique", true); MACHINE = b.comment("La machine pour laquelle le profil a été choisi").define("machine", "");
    }
    private static ModConfigSpec spec; private static Profil profil = Profil.NORMAL; private static boolean pret, neuf; private static final Regulateur REGLE = new Regulateur();
    public static Profil profil() { return profil; }
    public static int cran() { return REGLE.cran(); }

    public static void brancher(IEventBus jeu, ModConfigSpec s) {
        spec = s; neuf = neuf();
        jeu.addListener((RenderFrameEvent.Post e) -> image()); jeu.addListener((ClientTickEvent.Post e) -> tour()); jeu.addListener(Aisance::silhouettes); jeu.addListener(Aisance::commande);
        jeu.addListener((ClientPlayerNetworkEvent.LoggingOut e) -> { REGLE.remettre(); SIMPLES.clear(); seuil = Double.MAX_VALUE; ou = null; });
    }
    /** Personne n'a encore réglé ce jeu : on peut choisir pour lui. */
    private static boolean neuf() { try { return java.nio.file.Files.readAllLines(net.neoforged.fml.loading.FMLPaths.GAMEDIR.get().resolve("options.txt")).stream().noneMatch(l -> l.startsWith("renderDistance:")); } catch (java.io.IOException e) { return true; } }

    // --- le profil ----------------------------------------------------------------------------------------------------------
    private static long ram() { try { return ((com.sun.management.OperatingSystemMXBean) java.lang.management.ManagementFactory.getOperatingSystemMXBean()).getTotalMemorySize() >> 20; } catch (Throwable t) { return 0; } }
    private static Profil deviner() { return Profil.deviner(GlUtil.getRenderer(), Runtime.getRuntime().availableProcessors(), ram(), Runtime.getRuntime().maxMemory() >> 20); }
    private static void choisir() {
        pret = true; Choix c = CHOIX.get(); profil = c == Choix.AUTO ? deviner() : Profil.valueOf(c.name()); String m = GlUtil.getRenderer() + " | " + Runtime.getRuntime().availableProcessors() + " fils"; boolean autre = !m.equals(MACHINE.get());
        com.mojang.logging.LogUtils.getLogger().info("[nexus] profil {} ({}, {} Mo de mémoire, {} Mo pour le jeu)", profil, m, ram(), Runtime.getRuntime().maxMemory() >> 20); if (!autre) return; MACHINE.set(m); spec.save(); if (neuf) regler(profil);
    }
    /** Les options du jeu, une fois : ensuite elles sont au joueur. */
    private static void regler(Profil p) {
        Options o = Minecraft.getInstance().options; boolean l = p == Profil.LEGER, b = p == Profil.BEAU;
        o.renderDistance().set(p.vue); o.simulationDistance().set(l ? 5 : b ? 12 : 8); o.entityDistanceScaling().set(l ? .5 : 1.0); o.graphicsMode().set(b ? GraphicsStatus.FANCY : GraphicsStatus.FAST); o.cloudStatus().set(l ? CloudStatus.OFF : b ? CloudStatus.FANCY : CloudStatus.FAST);
        o.particles().set(l ? ParticleStatus.DECREASED : ParticleStatus.ALL); o.entityShadows().set(!l); o.biomeBlendRadius().set(l ? 0 : 2); o.mipmapLevels().set(l ? 2 : 4); if (o.framerateLimit().get() == 120 && l) o.framerateLimit().set(60);
        o.save(); if (!b) shaders(false);
    }
    private static void shaders(boolean oui) { try { Object api = Class.forName("net.irisshaders.iris.api.v0.IrisApi").getMethod("getInstance").invoke(null), c = api.getClass().getMethod("getConfig").invoke(api); if ((boolean) Class.forName("net.irisshaders.iris.api.v0.IrisApiConfig").getMethod("areShadersEnabled").invoke(c) != oui) Class.forName("net.irisshaders.iris.api.v0.IrisApiConfig").getMethod("setShadersEnabledAndApply", boolean.class).invoke(c, oui); } catch (ReflectiveOperationException | RuntimeException e) { /* pas d'Iris */ } }
    /** « /qualite » : ce qui est choisi ; « /qualite leger|normal|beau|auto » : changer, options du jeu comprises ; « /qualite loin vrai|mailles » : le paysage au loin, jusqu'à la fin de la partie. */
    private static void commande(RegisterClientCommandsEvent e) {
        var r = net.minecraft.commands.Commands.literal("qualite").executes(c -> { dire("Qualité : " + nom(profil) + (REGLE.cran() == 0 ? "" : ", baissée de " + REGLE.cran() + " sur " + Regulateur.CRANS) + " · " + ips + " images/s · " + nexus.client.Panoramas.mesure()); return 1; });
        for (Choix x : Choix.values()) r.then(net.minecraft.commands.Commands.literal(x.name().toLowerCase(Locale.ROOT)).executes(c -> { CHOIX.set(x); spec.save(); profil = x == Choix.AUTO ? deviner() : Profil.valueOf(x.name()); REGLE.remettre(); regler(profil); Minecraft.getInstance().levelRenderer.allChanged(); dire("Qualité : " + nom(profil)); return 1; }));
        r.then(net.minecraft.commands.Commands.literal("loin").then(net.minecraft.commands.Commands.literal("vrai").executes(c -> { nexus.client.Volumes.simple = false; dire("Au loin : le vrai terrain"); return 1; })).then(net.minecraft.commands.Commands.literal("mailles").executes(c -> { nexus.client.Volumes.simple = true; dire("Au loin : de grosses mailles"); return 1; })));
        e.getDispatcher().register(r);
    }
    private static String nom(Profil p) { return switch (p) { case LEGER -> "légère"; case NORMAL -> "normale"; case BEAU -> "belle"; }; }
    private static void dire(String s) { var j = Minecraft.getInstance().player; if (j != null) j.displayClientMessage(Component.literal(s), true); }

    // --- la qualité qui suit ------------------------------------------------------------------------------------------------
    private static long avant, seconde; private static int images, ips, calme; private static float pire; private static Object ou;
    private static void image() {
        long t = System.nanoTime(); if (avant != 0) pire = Math.max(pire, (t - avant) / 1e6f); avant = t; images++; if (t - seconde < 1_000_000_000L) return; long d = t - seconde; ips = (int) (images * 1_000_000_000L / d); float p = pire; images = 0; pire = 0; seconde = t;
        Minecraft mc = Minecraft.getInstance(); if (mc.level == null || mc.getOverlay() != null || mc.isPaused() || d > 5_000_000_000L) { calme = 0; return; } if (mc.level != ou) { ou = mc.level; calme = 0; } if (++calme < 8 || !SEUL.get() || ESSAI.length > 0) return;   // un monde qui arrive rame toujours un peu
        int l = mc.options.framerateLimit().get(), plafond = mc.options.enableVsync().get() ? Math.min(l, Math.max(30, mc.getWindow().getRefreshRate())) : l;
        if (REGLE.seconde(ips, p, plafond)) com.mojang.logging.LogUtils.getLogger().info("[nexus] qualité baissée de {} sur {} ({} images/s)", REGLE.cran(), Regulateur.CRANS, ips);
    }

    // --- ce que chacun demande avant de dessiner ------------------------------------------------------------------------------
    /** mixin/VueMixin : la distance de vue, jamais plus que le réglage du joueur. */
    public static int vue(int v) { int c = REGLE.cran(); return c < 3 ? v : Math.min(v, Math.max(c >= 5 ? 4 : 5, v - (c - 2) * 2)); }
    /** mixin/ip/PorteeMixin : jusqu'où on voit par une porte. Toujours au moins deux tronçons : la vue reste. */
    public static int porte(int v) { if (ESSAI.length > 2) return Math.min(v, ESSAI[2]); int c = REGLE.cran(); return Math.max(2, Math.min(v, c == 0 ? profil.porte : c < 3 ? Math.min(profil.porte, 3) : 2)); }
    /** Pour mesurer ce que coûte chaque porte : « portes x étages » (4x2), et jusqu'où on y voit (4x2x32), sans que la qualité bouge. */ private static final int[] ESSAI = java.util.Arrays.stream(System.getProperty("nexus.essai.budget", "").split("[,x]")).filter(s -> !s.isEmpty()).mapToInt(Integer::parseInt).toArray();
    public static int etages(int n) { return ESSAI.length > 1 ? ESSAI[1] : Math.max(1, Math.min(n, REGLE.cran() > 0 ? 1 : profil.etages)); }
    /** Combien de portes montrent l'autre monde en direct dans une image (client/Vues) ; jamais moins d'une. */
    public static int portes() { if (ESSAI.length > 0) return ESSAI[0]; int c = REGLE.cran(); return c == 0 ? profil.portes : c < 3 ? Math.max(1, profil.portes / 2) : 1; }
    /** Sons d'autres mondes en même temps (client/Ecoute). */ public static int voix() { return REGLE.cran() < 3 ? profil.voix : profil.voix / 2; }
    /** Jusqu'où dessiner le paysage au-delà des chunks, en blocs (client/Panoramas) ; 0 : rien. */
    public static int panorama(int portee) { int c = REGLE.cran(), p = profil == Profil.LEGER ? 512 : profil == Profil.NORMAL ? 1024 : 2048; return c >= 4 ? 0 : Math.min(portee, c >= 2 ? p / 2 : p); }
    /** Ses mailles les plus fines : 0 pour deux blocs, 1 pour quatre. */ public static int mailles() { return profil == Profil.LEGER || REGLE.cran() > 0 ? 1 : 0; }
    /** Jusqu'où le vrai terrain garde un bloc par maille (client/Volumes), en part de 304 blocs. */ public static float finesse() { int c = REGLE.cran(); return (profil == Profil.LEGER ? .5f : 1) * (c == 0 ? 1 : c < 3 ? .7f : .5f); }
    private static int creatures() { int c = REGLE.cran(); return c < 2 ? profil.creatures : c < 4 ? profil.creatures / 2 : profil.creatures / 4; }
    public static boolean shadersCoupes() { return profil == Profil.LEGER || REGLE.cran() >= 4; }
    private static int restent, minute;
    /** mixin/ParticulesMixin. */
    public static boolean particule() { return !pret || --restent >= 0; }

    private static double seuil = Double.MAX_VALUE, fin = Double.MAX_VALUE; private static final List<Entity> SIMPLES = new ArrayList<>(); private static ClientLevel monde;
    private static boolean compte(Entity e) { return !(e instanceof Player) && !e.isVehicle() && !e.noCulling && !e.isCurrentlyGlowing() && e.getBbWidth() < 5 && switch (BuiltInRegistries.ENTITY_TYPE.getKey(e.getType()).getNamespace()) { case "nexus", "immersive_portals" -> false; default -> true; }; }
    private static void tour() {
        Minecraft mc = Minecraft.getInstance(); if (!pret && mc.getOverlay() == null && spec.isLoaded()) choisir(); int c = REGLE.cran(); restent = Math.max(4, c == 0 ? profil.particules : profil.particules >> Math.min(c, 3)); if (mc.level == null || mc.player == null) return;
        // quelles créatures en entier : les plus proches, jusqu'au compte ; la limite glisse, pour qu'aucune ne clignote
        Vec3 o = mc.gameRenderer.getMainCamera().getPosition(); int n = creatures(), t = 0; double[] d = new double[256]; List<Entity> l = new ArrayList<>(); for (Entity e : mc.level.entitiesForRendering()) if (compte(e)) { if (t == d.length) d = Arrays.copyOf(d, t * 2); d[t++] = e.distanceToSqr(o); l.add(e); }
        double max = (double) profil.loin * profil.loin * (c < 2 ? 1 : c < 4 ? .5 : .25); d = Arrays.copyOf(d, t); double[] tri = d.clone(); Arrays.sort(tri); double k = t <= n ? Double.MAX_VALUE : tri[n], a = Math.sqrt(Math.min(k, max)), s = Math.sqrt(Math.min(seuil, max));
        seuil = Mth.square(Math.abs(a - s) < 1.5 ? s : a > s ? Math.min(a, s + 1) : a); fin = t <= n + profil.simples ? max * 4 : Math.min(max * 4, tri[n + profil.simples]); monde = mc.level; SIMPLES.clear(); for (int i = 0; i < t; i++) if (d[i] >= seuil && d[i] < fin) SIMPLES.add(l.get(i));
    }
    /** mixin/CreaturesMixin : la dessiner en entier ? */
    public static boolean entiere(Entity e, double x, double y, double z) { return !pret || e.distanceToSqr(x, y, z) < (e.level() == monde ? seuil : Math.min(seuil, 24 * 24)) || !compte(e); }

    /** Celles de trop : un corps et une tête, de la couleur de leur œuf. On voit qu'il y a quelqu'un, ça ne coûte presque rien. */
    private static void silhouettes(RenderLevelStageEvent e) {
        if (e.getStage() != RenderLevelStageEvent.Stage.AFTER_ENTITIES || SIMPLES.isEmpty()) return; Minecraft mc = Minecraft.getInstance(); if (mc.level != monde || e.getCamera() != mc.gameRenderer.getMainCamera()) return;
        var b = mc.renderBuffers().bufferSource(); VertexConsumer v = b.getBuffer(RenderType.debugQuads()); Vec3 o = e.getCamera().getPosition(); float t = e.getPartialTick().getGameTimeDeltaPartialTick(false); PoseStack ps = e.getPoseStack();
        for (Entity x : SIMPLES) {
            if (x.isRemoved() || x.isInvisible() || !e.getFrustum().isVisible(x.getBoundingBox())) continue; Vec3 p = x.getPosition(t).subtract(o); var oeuf = SpawnEggItem.byId(x.getType()); int c = oeuf == null ? 0x8A8A8A : oeuf.getColor(0), c2 = oeuf == null ? 0xA0A0A0 : oeuf.getColor(1); float j = .25f + .75f * mc.level.getMaxLocalRawBrightness(BlockPos.containing(x.position())) / 15f, w = x.getBbWidth() / 2, h = x.getBbHeight();
            ps.pushPose(); ps.translate(p.x, p.y, p.z); ps.mulPose(com.mojang.math.Axis.YP.rotationDegrees(-x.getViewYRot(t))); var m = ps.last(); boite(v, m, -w * .8f, 0, -w, w * .8f, h * .7f, w, c, j); boite(v, m, -w * .5f, h * .62f, w * .4f, w * .5f, h, w * 1.3f, c2, j); ps.popPose();
        } b.endBatch(RenderType.debugQuads());
    }
    private static final int[][] FACES = {{0, 1, 3, 2}, {4, 6, 7, 5}, {0, 4, 5, 1}, {2, 3, 7, 6}, {0, 2, 6, 4}, {1, 5, 7, 3}}; private static final float[] OMBRE = {.6f, .6f, .5f, 1, .8f, .8f};
    private static void boite(VertexConsumer v, PoseStack.Pose m, float x0, float y0, float z0, float x1, float y1, float z1, int c, float j) {
        // coin i : bit 0 = z, bit 1 = y, bit 2 = x
        for (int f = 0; f < 6; f++) { float k = OMBRE[f] * j; int r = (int) ((c >> 16 & 255) * k), g = (int) ((c >> 8 & 255) * k), b = (int) ((c & 255) * k); for (int i : FACES[f]) v.addVertex(m, (i & 4) == 0 ? x0 : x1, (i & 2) == 0 ? y0 : y1, (i & 1) == 0 ? z0 : z1).setColor(r, g, b, 255); }
    }
    /** Jusqu'où dessiner un détail qui se perd à cette distance, en blocs ; rend le carré. */
    public static double detail(double blocs) { double k = profil == Profil.LEGER ? .6 : profil == Profil.BEAU ? 1.5 : 1; return Mth.square(blocs * (REGLE.cran() < 2 ? k : k * .6)); }
    /** mixin/MachinesMixin : ce bloc animé, d'aussi loin ? */
    public static boolean machine(Vec3 centre, Vec3 oeil) { int c = REGLE.cran(); return !pret || centre.distanceToSqr(oeil) < Mth.square(c < 2 ? profil.machines : profil.machines / 2.0); }
    private Aisance() {}
}
