package nexus.client;

import java.util.*;
import java.util.function.UnaryOperator;
import net.minecraft.client.*;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.resources.sounds.*;
import net.minecraft.client.sounds.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.sounds.*;
import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.*;
import net.neoforged.neoforge.client.event.*;
import nexus.*;
import nexus.client.aisance.Aisance;
import nexus.scene.*;
import org.joml.Vector3d;

/**
 * Entendre l'autre monde par la porte, et celui qu'on vient de quitter derrière soi (docs/PORTES.md).
 * Chaque son garde le monde où il est né. Dans celui de l'oreille, le jeu fait comme d'habitude ; dans un autre, il passe par l'ouverture la plus courte (Ouie), étouffé ; sans ouverture, il se tait.
 * Passer une porte ne démarre et n'arrête donc rien : les mêmes sons changent de côté, et dans l'ouverture les deux façons de les entendre sont la même.
 */
public final class Ecoute {
    /** Une ouverture : ce qu'il y a derrière (un monde ; null, le corps resté dehors pendant une visite), son cadre ici, et le chemin des points entre les deux. */
    record Passage(Level la, Ouie.Trou trou, UnaryOperator<Vec3> versIci, UnaryOperator<Vec3> versLa) {
        double distance(Vec3 o) { return trou.distance(v(o)); }
        /** La même, vue de l'autre côté. */
        Passage envers(Level ici) { Vec3 c = versLa.apply(vec(trou.milieu())), d = versLa.apply(vec(trou.milieu().add(trou.droite(), new Vector3d()))).subtract(c), h = versLa.apply(vec(trou.milieu().add(trou.haut(), new Vector3d()))).subtract(c); return new Passage(ici, new Ouie.Trou(v(c), v(d.normalize()), v(h.normalize()), trou.l() * d.length(), trou.h() * h.length()), versLa, versIci); }
        Passage bouger(Vec3 k) { return new Passage(la, new Ouie.Trou(trou.milieu().add(v(k), new Vector3d()), trou.droite(), trou.haut(), trou.l(), trou.h()), p -> versIci.apply(p).add(k), p -> versLa.apply(p.subtract(k))); }
    }
    static final class Voix { /** Le bruit d'une faille, là où est le joueur, même dans une scène. */ boolean nous;
        Level monde; Vec3 decale = Vec3.ZERO; float force = -1, clair = 1; boolean dehors, tete, pose; final long ne = net.minecraft.Util.getMillis(); /** Son monde n'existe plus : une boucle s'éteint d'ici là (ms). */ long fin; double x, y, z;
    }
    private static final Map<SoundInstance, Voix> VOIX = new IdentityHashMap<>(); private static final Map<SoundInstance, Level> ATTENTE = new WeakHashMap<>();
    private static List<Passage> passages = List.of(); private static Passage derriere; private static long derriereFin; private static ClientLevel avant; private static Vec3 oreilleAvant = Vec3.ZERO;
    /** Le corps est resté devant cette porte pendant une visite (Ailleurs). */ private static Passage visite;
    private static Minecraft mc() { return Minecraft.getInstance(); }
    private static Vector3d v(Vec3 a) { return new Vector3d(a.x, a.y, a.z); } private static Vec3 vec(Vector3d a) { return new Vec3(a.x, a.y, a.z); }
    private static Vec3 oreille() { return mc().gameRenderer.getMainCamera().getPosition(); }
    private static ClientLevel chezLui() { return mc().player == null ? null : (ClientLevel) mc().player.level(); }

    // --- ce que chaque son devient ------------------------------------------------------------------------------------------------
    /** mixin/EcouteMixin : un son qui suit quelque chose attend son tour ; on retient d'où il vient. */
    public static void retenir(SoundInstance s) { if (mc().level != null) ATTENTE.put(s, mc().level); }
    /** mixin/EcouteMixin, avant de le jouer. false : personne ne l'entendrait. */
    public static boolean jouer(SoundInstance s) {
        ClientLevel ici = chezLui(); if (ici == null) return true; Level m = ATTENTE.remove(s); if (m == null) m = mc().level; if (m == null) m = ici; Voix deja = VOIX.get(s); if (deja != null) return true;
        if (Bascule.prepare()) return false;   // le monde qu'on construit à côté se tait encore
        Voix x = new Voix(); x.monde = m; x.nous = s.getLocation().getNamespace().equals("nexus") && s.getLocation().getPath().startsWith("faille.") && Ailleurs.dedans(); x.tete = x.nous || s.isRelative() || s.getSource() == SoundSource.MUSIC || s.getSource() == SoundSource.MASTER || s.getSource() == SoundSource.VOICE;
        if (x.nous) { VOIX.put(s, x); return true; } if (x.tete) { if (Ailleurs.dedans() || m != ici) return false; VOIX.put(s, x); return true; }
        if (doublon(s, x)) return false; viser(s, x, ici); if (x.dehors && x.force <= 0 && !(s instanceof TickableSoundInstance && s.isLooping() && m != ici)) return false; if (x.dehors && !place(s, x)) return false;
        VOIX.put(s, x); return true;
    }
    /** Trop de sons du dehors : le plus faible se tait, ou celui-ci. */
    private static boolean place(SoundInstance s, Voix x) {
        int n = 0; SoundInstance faible = null; float f = Float.MAX_VALUE; for (var e : VOIX.entrySet()) if (e.getValue().dehors) { n++; float g = e.getValue().force * demande(e.getKey()); if (g < f && !e.getKey().isLooping()) { f = g; faible = e.getKey(); } }
        if (n < Aisance.voix()) return true; if (faible == null || x.force * demande(s) <= f) return false; mc().getSoundManager().stop(faible); VOIX.remove(faible); return true;
    }
    /** Sa force, même avant que le jeu ait choisi le fichier à jouer. */ private static float demande(SoundInstance s) { return s.getSound() == null ? 1 : s.getVolume(); }
    /** Où il est, ce qu'on en entend : rempli dans `x`. */
    private static void viser(SoundInstance s, Voix x, ClientLevel ici) {
        if (x.nous) { x.dehors = false; x.force = x.clair = 1; return; } if (x.tete) { x.dehors = Ailleurs.dedans(); x.force = x.dehors ? 0 : 1; x.clair = 1; return; }
        Vec3 p = new Vec3(s.getX(), s.getY(), s.getZ()).add(x.decale); if (x.monde == ici && visite == null) { x.dehors = false; x.force = x.clair = 1; x.x = p.x; x.y = p.y; x.z = p.z; return; }
        x.dehors = true; Vec3 o = oreille(); Ouie.Entendu m = null; for (Passage q : ouvertures()) if (q.la == x.monde || q.la == null && x.monde == ici) { var e = Ouie.entendre(v(o), v(q.versIci.apply(p)), q.trou); if (m == null || e.force() / (1 + e.chemin()) > m.force() / (1 + m.chemin())) m = e; }
        if (m == null) { x.force = 0; x.clair = .05f; return; } x.force = m.force(); x.clair = m.clair(); x.x = o.x + m.x(); x.y = o.y + m.y(); x.z = o.z + m.z();
    }
    private static List<Passage> ouvertures() { if (visite != null) return List.of(visite); if (derriere == null) return passages; List<Passage> l = new ArrayList<>(passages); l.add(derriere); return l; }
    /** La longueur du chemin jusqu'à ce point d'un monde, par la porte s'il est ailleurs ; infini : aucun chemin. Pour ce qui calcule sa portée soi-même (Sons). */
    static double chemin(Level m, Vec3 p) {
        ClientLevel ici = chezLui(); Vec3 o = oreille(); if (m == ici && visite == null) return p.distanceTo(o); double d = Double.POSITIVE_INFINITY; for (Passage q : ouvertures()) if (q.la == m || q.la == null && m == ici) d = Math.min(d, Ouie.entendre(v(o), v(q.versIci.apply(p)), q.trou).chemin()); return d;
    }
    /** Le volume et la place que le jeu allait lui donner. */
    public static float volume(SoundInstance s, float f) { Voix x = VOIX.get(s); return x == null || x.force < 0 ? f : f * x.force; }
    public static Vec3 ou(SoundInstance s, Vec3 p) { Voix x = VOIX.get(s); return x == null || x.tete ? p : x.dehors ? new Vec3(x.x, x.y, x.z) : p.add(x.decale); }

    // --- à chaque image : l'oreille bouge ----------------------------------------------------------------------------------------------
    private static long image;
    private static void image() {
        Minecraft mc = mc(); ClientLevel ici = chezLui(); long t = net.minecraft.Util.getMillis(); float dt = Math.min(.1f, (t - image) / 1000f); image = t; if (ici == null || Ailleurs.imbrique()) return; Vec3 o = oreille();
        if (avant != null && ici != avant && !Bascule.enCours()) passer(ici, o); avant = ici; oreilleAvant = o; visite = Ailleurs.passage(); if (derriere != null && (t > derriereFin || passages.stream().anyMatch(q -> q.la == derriere.la && q.trou.milieu().distance(derriere.trou.milieu()) < 1))) derriere = null;
        if (VOIX.isEmpty()) return; SoundEngine m = mc.getSoundManager().soundEngine; float k = 1 - (float) Math.exp(-dt / .07f);
        for (var i = VOIX.entrySet().iterator(); i.hasNext(); ) {
            var e = i.next(); SoundInstance s = e.getKey(); Voix x = e.getValue(); ChannelAccess.ChannelHandle c = m.instanceToChannel.get(s); if (c == null) { if (t - x.ne > 3000 && !m.queuedSounds.containsKey(s)) i.remove(); continue; }
            float f = x.force, g = x.clair; boolean dehors = x.dehors; viser(s, x, ici); if (x.fin > 0) x.force *= Mth.clamp((x.fin - t) / 2500f, 0, 1); x.force = f + (x.force - f) * k; x.clair = g + (x.clair - g) * k;
            if (x.fin > 0 && t > x.fin) { mc.getSoundManager().stop(s); i.remove(); continue; } if (!x.dehors && !dehors && x.pose) continue; boolean fini = !x.dehors && x.force > .995f && x.clair > .99f; if (fini) x.force = x.clair = 1; x.pose = fini || !x.dehors && !dehors && x.decale == Vec3.ZERO;
            float vol = m.calculateVolume(s), cl = x.clair; Vec3 p = ou(s, new Vec3(s.getX(), s.getY(), s.getZ())); boolean tete = x.tete; c.execute(q -> { q.setVolume(vol); if (!tete) q.setSelfPosition(p); Etouffe.poser(q.source, cl); });
        }
        if (JOURNAL != null) noter(t);
    }
    /** Il a changé de monde sans que le jeu s'arrête (Immersive Portals) : la porte est maintenant derrière lui. */
    private static void passer(ClientLevel ici, Vec3 o) {
        Passage p = null; double d = 6; for (Passage q : ouvertures()) if (q.la == ici && q.distance(oreilleAvant) < d) { d = q.distance(oreilleAvant); p = q; } derriere = p == null ? null : p.envers(avant); derriereFin = net.minecraft.Util.getMillis() + 12_000; passages = Ouvertures.autour(ici, o);
    }

    // --- changer de serveur (Bascule) ----------------------------------------------------------------------------------------------------
    private record Souvenir(net.minecraft.resources.ResourceLocation id, float ton, long quand) {} private static final ArrayDeque<Souvenir> ENTENDUS = new ArrayDeque<>(); private static long echange;
    /**
     * Le jeu passe à un autre serveur, sans s'arrêter. Le décor où il marchait (Miroir) était l'image de ce monde-là, `k` plus loin : ses sons y continuent, au même endroit.
     * Le monde quitté reste derrière la porte le temps que ses sons finissent ; ensuite, c'est l'autre serveur qui les raconte.
     */
    static void echanger(ClientLevel vieux, ClientLevel neuf, Vec3 k) {
        long t = net.minecraft.Util.getMillis(); echange = t; boolean decor = decor(vieux); Passage p = null;
        if (decor) { double d = 1e9; for (Passage q : ouvertures()) if (q.distance(oreilleAvant) < d) { d = q.distance(oreilleAvant); p = q; } if (p != null) p = p.bouger(k); }
        else { Porte q = null; for (var e : vieux.entitiesForRendering()) if (e instanceof Porte z && z.distanceToSqr(oreilleAvant) < 64 && (q == null || z.distanceToSqr(oreilleAvant) < q.distanceToSqr(oreilleAvant))) q = z; if (q != null) p = new Passage(vieux, trou(q), a -> a, a -> a).bouger(k); }
        suivre(k); for (Voix x : VOIX.values()) { if (x.tete) continue; if (decor && x.monde == vieux) { x.monde = neuf; x.decale = x.decale.add(k); x.pose = false; } if (x.monde != neuf) x.fin = t + 4000; }
        VOIX.forEach((s, x) -> { if (x.fin > 0 && !s.isLooping() && !(s instanceof TickableSoundInstance)) x.fin = t + 12_000; }); derriere = p; derriereFin = t + 12_000; passages = List.of(); avant = neuf; oreilleAvant = oreilleAvant.add(k);
    }
    /** L'oreille et tout ce qu'elle entend font le même saut, en même temps : on n'entend rien bouger. Sans ça, l'oreille arrive une image après les sons. */
    private static void suivre(Vec3 k) {
        SoundEngine m = mc().getSoundManager().soundEngine; VOIX.forEach((s, x) -> { if (x.tete) return; Vec3 p = ou(s, new Vec3(s.getX(), s.getY(), s.getZ())).add(k); x.x += k.x; x.y += k.y; x.z += k.z; var c = m.instanceToChannel.get(s); if (c != null) c.execute(q -> q.setSelfPosition(p)); });
        Camera c = mc().gameRenderer.getMainCamera(); c.setPosition(c.getPosition().add(k)); if (!m.loaded) return; // pas de carte son : OpenAL n'est pas ouvert, et l'appeler casserait le passage
        var t = m.listener.getTransform(); m.listener.setTransform(new com.mojang.blaze3d.audio.ListenerTransform(t.position().add(k), t.forward(), t.up()));
    }
    static boolean decor(Level l) { return l != null && l.dimension().location().getNamespace().equals("nexus") && l.dimension().location().getPath().startsWith("miroir"); }
    /** Le serveur d'arrivée redit, une seconde plus tard, ce qui vient de sonner dans le monde quitté : il l'a déjà entendu. */
    private static boolean doublon(SoundInstance s, Voix x) {
        long t = net.minecraft.Util.getMillis(); while (!ENTENDUS.isEmpty() && t - ENTENDUS.getFirst().quand > 6000) ENTENDUS.removeFirst(); if (s.isLooping()) return false; float ton = ton(s);
        if (t - echange < 5000 && decor(x.monde) && ENTENDUS.stream().anyMatch(e -> e.quand <= echange && e.id.equals(s.getLocation()) && Math.abs(e.ton - ton) < 1e-4)) return true; if (ENTENDUS.size() < 256) ENTENDUS.add(new Souvenir(s.getLocation(), ton, t)); return false;
    }
    /** Le ton demandé, pas encore multiplié par celui du fichier choisi. */ private static float ton(SoundInstance s) { return s instanceof AbstractSoundInstance a ? a.pitch : s.getPitch(); }
    /** Un morceau de lecteur orphelin du monde quitté, repris par celui qui le raconte ici. */
    /** Le monde où ce son se trouve, s'il joue. */ static Level monde(SoundInstance s) { Voix x = VOIX.get(s); return x == null ? null : x.monde; }
    /** La vraie place d'un point donné par ce son (il a pu changer de serveur). */ static Vec3 vraie(SoundInstance s, Vec3 p) { Voix x = VOIX.get(s); return x == null ? p : p.add(x.decale); }
    /** Avant de le jouer : ce son naît dans ce monde-là. */ static void naitre(SoundInstance s, Level m) { ATTENTE.put(s, m); }
    static void adopter(SoundInstance s, Level m) { Voix x = VOIX.get(s); if (x != null) { x.monde = m; x.fin = 0; x.decale = Vec3.ZERO; x.pose = false; } }

    static Ouie.Trou trou(Porte p) { double y = Math.toRadians(p.getYRot()); return new Ouie.Trou(new Vector3d(p.getX(), p.getY() + p.milieu(), p.getZ()), new Vector3d(Math.cos(y), 0, Math.sin(y)), new Vector3d(0, 1, 0), p.grande() ? p.largeur() / 2. : .775, p.grande() ? p.hauteur() / 2. : 1.172); }

    // --- ce que le jeu ne joue que pour son monde : la pluie, l'air du lieu --------------------------------------------------------------------
    private static final Map<Level, Nappe> NAPPES = new HashMap<>();
    private static final class Nappe extends AbstractTickableSoundInstance {
        final SoundEvent quoi; float vise = 1; Nappe(SoundEvent s, Vec3 p) { super(s, SoundSource.AMBIENT, SoundInstance.createUnseededRandom()); quoi = s; looping = true; delay = 0; volume = .01f; x = p.x; y = p.y; z = p.z; attenuation = Attenuation.NONE; }
        @Override public void tick() { volume += (vise - volume) * .06f; if (vise == 0 && volume < .01f) stop(); } @Override public boolean canStartSilent() { return true; }
    }
    private static void tour(ClientTickEvent.Post e) {
        Minecraft mc = mc(); ClientLevel ici = chezLui(); if (ici == null || mc.isPaused()) return; Vec3 o = oreille(); if (avant != null && ici != avant && !Bascule.enCours()) { passer(ici, o); avant = ici; } passages = Ouvertures.autour(ici, o); Set<Level> vus = new HashSet<>();
        for (Passage p : ouvertures()) { if (p.distance(o) > Ouie.LOIN) continue; Level m = p.la == null ? ici : p.la; if (!(m instanceof ClientLevel l) || !vus.add(m)) continue; Vec3 la = p.versLa.apply(vec(p.trou.milieu())); pluie(l, la); nappe(l, la); }
        NAPPES.entrySet().removeIf(n -> { if (n.getValue().isStopped()) return true; if (!vus.contains(n.getKey())) n.getValue().vise = 0; return false; });
    }
    /** Quelques gouttes autour de l'arrivée, sur ce qui est à découvert, comme le jeu le fait autour de la caméra. Un décor dit lui-même s'il pleut là-bas (Miroir). */
    private static void pluie(ClientLevel l, Vec3 c) {
        if (decor(l) || l.getGameTime() % 5 != 0 || l.getRainLevel(1) < .3f) return; var h = l.random; BlockPos b = l.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING, BlockPos.containing(c.x + h.nextInt(17) - 8, 0, c.z + h.nextInt(17) - 8));
        if (Math.abs(b.getY() - c.y) > 10 || l.getBiome(b).value().getPrecipitationAt(b) != Biome.Precipitation.RAIN) return; bruit(l, SoundEvents.WEATHER_RAIN, SoundSource.WEATHER, b.getCenter(), .25f, 1);
    }
    /** L'ambiance du lieu (Nether…), posée dans l'ouverture. */
    private static void nappe(ClientLevel l, Vec3 c) {
        var s = l.getBiome(BlockPos.containing(c)).value().getAmbientLoop().map(net.minecraft.core.Holder::value).orElse(null); Nappe n = NAPPES.get(l); if (n != null && n.quoi != s) { n.vise = 0; if (n.isStopped()) NAPPES.remove(l); return; }
        if (n != null) { n.vise = .6f; return; } if (s == null) return; n = new Nappe(s, c); n.vise = .6f; NAPPES.put(l, n); ATTENTE.put(n, l); mc().getSoundManager().play(n);
    }
    private static void bruit(ClientLevel l, SoundEvent s, SoundSource q, Vec3 p, float v, float ton) { var i = new Ici(s, q, v, ton, p); ATTENTE.put(i, l); mc().getSoundManager().play(i); }
    /** Un son d'une fois qui sait d'où il vient. */
    private static final class Ici extends AbstractTickableSoundInstance { Ici(SoundEvent s, SoundSource q, float v, float ton, Vec3 p) { super(s, q, SoundInstance.createUnseededRandom()); volume = v; pitch = ton; x = p.x; y = p.y; z = p.z; } @Override public void tick() { } }

    // --- pour les essais ---------------------------------------------------------------------------------------------------------------------
    private static final java.io.PrintStream JOURNAL = ouvrir(); private static long note;
    private static java.io.PrintStream ouvrir() { String f = System.getProperty("nexus.essai.ecoute"); if (f == null) return null; try { return new java.io.PrintStream(new java.io.FileOutputStream(f, true), true); } catch (java.io.IOException e) { return null; } }
    private static void noter(long t) {
        if (t - note < 50) return; note = t; StringBuilder b = new StringBuilder("V " + System.currentTimeMillis() + " " + chezLui().dimension().location() + " " + passages.size() + (derriere == null ? " -" : " d") + (visite == null ? "-" : "v"));
        VOIX.forEach((s, x) -> { if (x.tete || !mc().getSoundManager().soundEngine.instanceToChannel.containsKey(s)) return; Vec3 o = oreille(), p = ou(s, new Vec3(s.getX(), s.getY(), s.getZ())); double d = p.distanceTo(o), n = s.getAttenuation() == SoundInstance.Attenuation.NONE ? 1 : Math.max(0, 1 - d / (Math.max(s.getVolume(), 1) * s.getSound().getAttenuationDistance())); b.append(String.format(Locale.ROOT, " %s#%x:%s:%.3f:%.2f:%.1f", s.getLocation().getPath(), System.identityHashCode(s) & 0xFFFFF, x.dehors ? "dehors" : "ici", x.force * s.getVolume() * n, x.clair, d)); }); JOURNAL.println(b);
    }

    static void brancher(IEventBus jeu, IEventBus mod) {
        mod.addListener((net.neoforged.neoforge.client.event.sound.SoundEngineLoadEvent e) -> VOIX.clear());
        jeu.addListener((RenderFrameEvent.Post e) -> image()); jeu.addListener(Ecoute::tour);
        jeu.addListener((ClientPlayerNetworkEvent.LoggingOut e) -> { if (Bascule.enCours()) return; VOIX.clear(); NAPPES.clear(); passages = List.of(); derriere = visite = null; avant = null; ENTENDUS.clear(); });
    }
    private Ecoute() {}
}
