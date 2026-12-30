package nexus.client;

import java.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.resources.sounds.*;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.*;
import net.minecraft.util.*;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.level.LightLayer;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.client.event.*;
import nexus.pions.*;

/**
 * Ce que ressent le joueur d'ici (pions/Ressenti) : vingt fois par seconde, les formules de l'univers disent ce qu'elles veulent, et ce qui arrive vraiment au son (Oreille) et à l'image (Regard) suit, lentement.
 * Les limites sont ici, pas chez l'univers : rien ne va d'un bout à l'autre en moins de deux secondes, donc rien ne clignote ; le réglage « effets réduits » enlève ce qui bouge. Un autre univers, ou plus de monde : tout s'arrête net.
 */
public final class Ressentis {
    public enum Reglage { TOUT, REDUITS, SON_SEUL, AUCUN }
    static final int N = Ressenti.NOMS.size(), S = Ressenti.SON.size(), I = Ressenti.IMAGE.size();
    static final int AIGUS = 0, ECHO = 1, SALLE = 2, HAUTEUR = 3, TEINTE = 0, SATURATION = 1, CHALEUR = 2, ARC = 3, VAGUE = 4, SOUFFLE = 5, DOUBLE = 6, FLOU = 7, HALO = 8, CIEL = 9, PLANTES = 10, TRAINEE = 11, VOILE = 12, ROULIS = 13;
    /** Ce qui suit la musique a le droit d'aller un peu plus vite : il change des couleurs et des formes, jamais la lumière. */ private static final Set<Integer> VIFS = Set.of(CIEL, PLANTES);

    private static final class Suivi { double force, age, total; }
    private static final Map<Ressenti, Suivi> SUIVIS = new IdentityHashMap<>(); private static Regles regles = Regles.VIDE;
    /** Ce qui est appliqué, là, maintenant ; et au tour d'avant, pour glisser entre deux images. */ static final float[] son = neutre(S, HAUTEUR), image = neutre(I, SATURATION), avant = neutre(I, SATURATION);
    static final float[] couleur = new float[3], ouie = new float[4]; static double echoMs = 180, salleS = 3; static boolean musique; private static boolean actif; private static final RandomSource HASARD = RandomSource.create();
    private static float[] neutre(int n, int un) { float[] f = new float[n]; f[un] = 1; return f; }
    static boolean actif() { return actif; } /** Cet univers sait-il faire ressentir quelque chose ? */ static boolean possible() { return !regles.ressentis.isEmpty(); }
    static Reglage reglage() { return Rendu.SPEC.isLoaded() ? Rendu.RESSENTIS.get() : Reglage.TOUT; }

    static void brancher(IEventBus jeu) {
        jeu.addListener((ClientTickEvent.Post e) -> { if (!Minecraft.getInstance().isPaused()) tour(); }); jeu.addListener((ClientPlayerNetworkEvent.LoggingOut e) -> { if (!Bascule.enCours()) couper(); });
        jeu.addListener((ViewportEvent.ComputeCameraAngles e) -> { float r = a(ROULIS, (float) e.getPartialTick()); if (r > 0 && Minecraft.getInstance().level != null) e.setRoll(e.getRoll() + r * 7 * Mth.sin((float) (temps(e.getPartialTick()) * .45))); });
        jeu.addListener((RegisterClientCommandsEvent e) -> { var c = net.minecraft.commands.Commands.literal("ressentis").executes(x -> { Rendu.dire("Ressentis : " + dit(reglage())); return 1; }); for (Reglage r : Reglage.values()) c.then(net.minecraft.commands.Commands.literal(r.name().toLowerCase(Locale.ROOT)).executes(x -> { Rendu.RESSENTIS.set(r); Rendu.SPEC.save(); Rendu.dire("Ressentis : " + dit(r)); return 1; })); e.getDispatcher().register(c); });
    }
    private static String dit(Reglage r) { return switch (r) { case TOUT -> "tout"; case REDUITS -> "réduits (rien ne bouge)"; case SON_SEUL -> "le son seulement"; case AUCUN -> "aucun"; }; }
    /** Des secondes, qui ne sautent pas et ne perdent pas leurs décimales. */ private static int tours; static double temps(double p) { return (tours % 720_000 + p) / 20; }
    /** L'image à cet instant, entre deux tours. */ static float a(int i, float p) { return Mth.lerp(p, avant[i], image[i]); }
    static void couper() { SUIVIS.clear(); regles = Regles.VIDE; System.arraycopy(neutre(S, HAUTEUR), 0, son, 0, S); System.arraycopy(neutre(I, SATURATION), 0, image, 0, I); System.arraycopy(image, 0, avant, 0, I); if (actif) { actif = false; Regard.oublier(); } Oreille.tour(); }

    private static void tour() {
        Minecraft mc = Minecraft.getInstance(); LocalPlayer j = mc.player; ClientLevel l = mc.level; tours++; if (j == null || l == null) { if (actif || possible()) couper(); return; }
        Regles r = Regles.de(l); if (r != regles) { couper(); regles = r; } if (r.ressentis.isEmpty()) return; Reglage g = reglage(); System.arraycopy(image, 0, avant, 0, I); Oreille.ecouter(ouie);
        double[] x = new double[N]; var p = j.blockPosition(); int ciel = l.getBrightness(LightLayer.SKY, p); x[4] = temps(0); for (int i = 0; i < 4; i++) x[5 + i] = ouie[i];
        x[9] = l.players().stream().filter(a -> a != j && a.distanceToSqr(j) < 144).count(); x[10] = Mth.clamp(Mth.cos(l.getTimeOfDay(1) * Mth.TWO_PI) * 2 + .5, 0, 1); x[11] = l.getMaxLocalRawBrightness(p) / 15.; x[12] = 1 - ciel / 15.; x[13] = j.isEyeInFluid(net.minecraft.tags.FluidTags.WATER) ? 1 : 0; x[14] = j.getY(); x[15] = j.getHealth() / Math.max(1, j.getMaxHealth()); x[16] = j.getKnownMovement().length() * 20; x[18] = Frissons.force();
        double[] vs = {0, 0, 0, 1}, vi = new double[I]; vi[SATURATION] = 1; double[] c = new double[3]; double pc = 0; boolean la = false, seule = true;
        for (Ressenti q : r.ressentis) {
            Suivi s = SUIVIS.computeIfAbsent(q, k -> new Suivi()); MobEffectInstance e = q.effet == null ? null : sien(j, q.effet); boolean oui = (q.effet == null || e != null) && (q.dimension == null || q.dimension.equals(l.dimension().location()));
            if (oui) { s.age += .05; double d = e == null || e.isInfiniteDuration() ? 1e6 : e.getDuration() / 20.; s.total = Math.max(s.total, d); x[0] = e == null ? 0 : e.getAmplifier(); x[2] = d; } else { x[2] = 0; if (s.force <= 0) { s.age = s.total = 0; continue; } } x[1] = s.age; x[3] = s.total; x[17] = s.force;
            double veut = oui && g != Reglage.AUCUN ? Mth.clamp(q.force.v(x), 0, 1) : 0; s.force = veut > s.force ? Math.min(veut, s.force + .05 / q.entree) : Math.max(veut, s.force - .05 / q.sortie); if (s.force <= 0) continue; double f = x[17] = s.force; la = true; seule &= q.musique; echoMs = q.echoMs; salleS = q.salleS;
            for (var k : q.son.entrySet()) { int i = Ressenti.SON.indexOf(k.getKey()); double v = k.getValue().v(x); if (i == HAUTEUR) vs[i] *= 1 + (Mth.clamp(v, .6, 1.4) - 1) * f; else vs[i] = Math.max(vs[i], Mth.clamp(v, 0, 1) * f); }
            for (var k : q.image.entrySet()) { int i = Ressenti.IMAGE.indexOf(k.getKey()); double v = k.getValue().v(x); if (i == SATURATION) vi[i] *= 1 + (Mth.clamp(v, 0, 2) - 1) * f; else { v = Mth.clamp(v, 0, 1) * f; if (i == VOILE) { pc += v; for (int b = 0; b < 3; b++) c[b] += v * (q.couleur >> 16 - 8 * b & 255) / 255; } vi[i] = Math.max(vi[i], v); } }
            if (oui && g != Reglage.AUCUN) for (var a : q.lointains) if (HASARD.nextDouble() < Mth.clamp(a.chance().v(x), 0, 1) * f / 20) lointain(mc, l, j, a, x);
        }
        if (g == Reglage.REDUITS) { for (int i : new int[]{VAGUE, SOUFFLE, DOUBLE, TRAINEE, ROULIS, ARC, CIEL, PLANTES, FLOU}) vi[i] = 0; vi[TEINTE] *= .25; vi[SATURATION] = 1 + (vi[SATURATION] - 1) * .5; vi[VOILE] *= .5; vs[HAUTEUR] = 1 + (vs[HAUTEUR] - 1) * .4; } else if (g == Reglage.SON_SEUL) { Arrays.fill(vi, 0); vi[SATURATION] = 1; }
        // le curseur « Distorsion » du jeu (Accessibilité) compte aussi
        double d = mc.options.screenEffectScale().get(); for (int i : new int[]{VAGUE, SOUFFLE, DOUBLE, ROULIS}) vi[i] *= d;
        for (int i = 0; i < S; i++) son[i] = suivre(son[i], vs[i], i == HAUTEUR ? .006f : .025f); boolean encore = la; for (int i = 0; i < I; i++) { image[i] = suivre(image[i], vi[i], VIFS.contains(i) ? .06f : .025f); encore |= Math.abs(image[i] - (i == SATURATION ? 1 : 0)) > 1e-4; } for (int i = 0; i < S; i++) encore |= Math.abs(son[i] - (i == HAUTEUR ? 1 : 0)) > 1e-4;
        if (pc > 0) for (int b = 0; b < 3; b++) couleur[b] = suivre(couleur[b], c[b] / pc, .02f); if (la) musique = seule; if (actif && !encore) Regard.oublier(); actif = encore; Oreille.tour();
    }
    private static float suivre(float a, double but, float pas) { return (float) (but > a ? Math.min(but, a + pas) : Math.max(but, a - pas)); }
    /** Un pion porte parfois un numéro derrière son nom, quand deux univers ont le même. */
    private static MobEffectInstance sien(LocalPlayer j, ResourceLocation n) { for (var e : j.getActiveEffects()) { ResourceLocation k = BuiltInRegistries.MOB_EFFECT.getKey(e.getEffect().value()); if (k != null && (k.equals(n) || k.getNamespace().equals(n.getNamespace()) && k.getPath().startsWith(n.getPath() + "."))) return e; } return null; }
    private static void lointain(Minecraft mc, ClientLevel l, LocalPlayer j, Ressenti.Lointain a, double[] x) {
        var id = ResourceLocation.parse(a.son()); var s = BuiltInRegistries.SOUND_EVENT.getOptional(id).orElseGet(() -> SoundEvent.createVariableRangeEvent(id)); double t = HASARD.nextDouble() * Math.PI * 2, d = a.pres() + HASARD.nextDouble() * (a.loin() - a.pres());
        // attenué à la main : il doit s'entendre faiblement de loin, quel que soit le son
        mc.getSoundManager().play(new SimpleSoundInstance(s.getLocation(), SoundSource.AMBIENT, (float) (a.volume() * Math.max(.15, 1 - d / 96)), (float) Mth.clamp(a.hauteur().v(x), .5, 2), HASARD, false, 0, SoundInstance.Attenuation.NONE, j.getX() + Math.cos(t) * d, j.getEyeY() + HASARD.nextDouble() * 6 - 2, j.getZ() + Math.sin(t) * d, false));
    }
    private Ressentis() {}
}
