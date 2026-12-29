package nexus.client;

import java.io.IOException;
import java.nio.*;
import java.util.*;
import java.util.concurrent.CompletableFuture;
import javax.sound.sampled.AudioFormat;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.resources.sounds.*;
import net.minecraft.client.sounds.*;
import net.minecraft.sounds.*;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import nexus.*;

/**
 * La musique des lecteurs, ici : un seul son par lecteur, au haut-parleur le plus proche de l'oreille, qui baisse avec la distance.
 * Ceux de l'autre monde passent par la porte (Ecoute) ; ceux d'une autre machine, c'est son décor qui les raconte (Bruits), et le morceau continue sans se couper quand on y arrive.
 * On arrive au milieu d'un morceau : il prend en route. Les notes jouées sont mesurées au passage : c'est ce que montrent les écrans en scène « Musique ».
 */
public final class Sons {
    private static final int BANDES = 16, PAS = 20; private static final double GRAVE = 55, AIGU = 9000;
    private static final Set<CadreBE> CADRES = Collections.newSetFromMap(new WeakHashMap<>()); private static final Map<CadreBE, Map<Pose, Piste>> PISTES = new HashMap<>(); private static final Map<Posee, Piste> ECRANS = new WeakHashMap<>(); private static int tour;
    public static void suivre(CadreBE b) { if (b.poses().stream().anyMatch(p -> Son.lecteur(p.pose))) { CADRES.add(b); tour = 0; } else CADRES.remove(b); }
    static void quitter() {
        CADRES.removeIf(Bascule::reste); List<Piste> l = new ArrayList<>(); PISTES.values().forEach(m -> l.addAll(m.values())); AIRS.values().forEach(a -> { if (a.s != null) l.add(a.s); });
        if (Bascule.enCours()) { long t = Util.getMillis(); ORPHELINES.addAll(l); for (Piste p : ORPHELINES) p.orpheline = t; } else { l.forEach(Piste::finir); ORPHELINES.forEach(Piste::finir); ORPHELINES.clear(); } PISTES.clear(); AIRS.clear(); ECRANS.clear();
    }
    /** Laissées par le monde qu'on vient de quitter : reprises par celui qui joue le même morceau au même moment, sinon elles s'éteignent (Ecoute.echanger). */ private static final List<Piste> ORPHELINES = new ArrayList<>();
    private static Piste reprendre(String id, long ne, Level m) { for (var i = ORPHELINES.iterator(); i.hasNext(); ) { Piste p = i.next(); if (p.id.equals(id) && Math.abs(p.ne - ne) < 2500 && !p.isStopped()) { i.remove(); p.orpheline = 0; p.saute = true; Ecoute.adopter(p, m); return p; } } return null; }
    // --- les morceaux d'une autre machine ------------------------------------------------------------------------------------------------
    private static final class Air { Reseau.AirVu v; String monde; long ne, vu; Piste s; } private static final Map<String, Air> AIRS = new HashMap<>();
    public static void airs(Reseau.Airs p) {
        long t = Util.getMillis(); int n = 0; for (Reseau.AirVu a : p.liste()) { if (n++ >= 4 || AIRS.size() > 32) break; Air x = AIRS.computeIfAbsent(p.monde() + "|" + p.place() + "|" + Math.round(a.x()) + "," + Math.round(a.y()) + "," + Math.round(a.z()), k -> new Air()); long ne = t - a.depuis() * 50L; if (x.v == null || !x.v.id().equals(a.id()) || Math.abs(ne - x.ne) > 1500) { if (x.s != null) x.s.finir(); x.s = null; x.ne = ne; } x.v = a; x.monde = p.monde(); x.vu = t; }
        String de = p.monde() + "|" + p.place() + "|"; AIRS.entrySet().removeIf(e -> { if (!e.getKey().startsWith(de) || e.getValue().vu == t) return false; if (e.getValue().s != null) e.getValue().s.finir(); return true; });
    }
    /** Un tourne-disque du monde où l'on arrive : lui ne redit rien à qui arrive en cours de route, c'est donc le morceau entendu par la porte qui continue. */
    private static boolean tourne(Piste p, long t) {
        if (!(Ecoute.monde(p) instanceof ClientLevel l) || Ecoute.decor(l)) return false; Vec3 a = Ecoute.vraie(p, new Vec3(p.vx, p.vy, p.vz)); var b = l.getBlockState(net.minecraft.core.BlockPos.containing(a)); var m = Son.morceau(l.registryAccess(), p.id); if (m == null || t - p.ne > m.lengthInTicks() * 50L || !b.is(net.minecraft.world.level.block.Blocks.JUKEBOX) || !b.getValue(net.minecraft.world.level.block.JukeboxBlock.HAS_RECORD)) return false; p.placer(new Vec3(p.vx, p.vy, p.vz), Math.max(0, 1 - Ecoute.chemin(l, a) / 48)); return true;
    }
    private static void jouerAirs(Minecraft mc, ClientLevel l) {
        long t = Util.getMillis(); ORPHELINES.removeIf(p -> { if (tourne(p, t)) return false; if (t - p.orpheline < 5000) return false; p.finir(); return true; });
        AIRS.values().removeIf(x -> { if (t - x.vu < 5000) return false; if (x.s != null) x.s.finir(); return true; });
        for (Air x : AIRS.values()) { ClientLevel w = null; for (ClientLevel q : Ouvertures.mondes(l)) if (q.dimension().location().toString().equals(x.monde)) w = q; if (w == null) continue; Vec3 p = new Vec3(x.v.x(), x.v.y(), x.v.z()); double f = x.v.force() * Math.max(0, 1 - Ecoute.chemin(w, p) / x.v.portee());
            if (x.s != null && x.s.isStopped()) x.s = null; if (x.s == null) { if (f <= 0) continue; var m = Son.morceau(l.registryAccess(), x.v.id()); if (m == null || t - x.ne > m.lengthInTicks() * 50L) continue; x.s = reprendre(x.v.id(), x.ne, w); if (x.s == null) { x.s = new Piste(m.soundEvent().value(), x.v.id(), 0, (t - x.ne) / 1000., x.ne); x.s.placer(p, f); Ecoute.naitre(x.s, w); mc.getSoundManager().play(x.s); } } x.s.placer(p, f); }
    }
    /** Ce qu'on entend sur cet écran, 16 bandes du grave à l'aigu, de 0 à 100 ; null : rien. */
    static float[] niveaux(Posee ecran) { Piste p = ECRANS.get(ecran); return p == null ? null : p.niveaux(); }
    /** A-t-il de quoi se faire entendre ? */ static boolean branche(CadreBE b, Posee p) { return b.relies(p).stream().anyMatch(n -> Son.portee(n.p().pose) > 0); }

    static void tour(ClientTickEvent.Post e) {
        Minecraft mc = Minecraft.getInstance(); ClientLevel l = mc.level; if (l == null || mc.player == null || CADRES.isEmpty() && PISTES.isEmpty() && AIRS.isEmpty() && ORPHELINES.isEmpty() || tour++ % 5 != 0) return; l = (ClientLevel) mc.player.level(); jouerAirs(mc, l); ECRANS.clear(); Set<Piste> gardees = new HashSet<>();
        for (CadreBE b : List.copyOf(CADRES)) {
            if (b.isRemoved()) { CADRES.remove(b); continue; } ClientLevel w = (ClientLevel) b.getLevel(); if (w == null || Ecoute.chemin(w, b.getBlockPos().getCenter()) > 128) continue; long t = w.getGameTime();
            for (Posee p : b.poses()) if (Son.lecteur(p.pose)) {
                var c = Son.cours(p.reglage, w.registryAccess(), t); if (c == null) continue; Vec3 ou = null; double mieux = 0; var g = b.relies(p);
                for (var n : g) { int k = Son.portee(n.p().pose); if (k == 0) continue; Vec3 q = n.p().pose.boite().getCenter().add(Vec3.atLowerCornerOf(n.be().getBlockPos())); double f = Son.volume(p.reglage) / 100. * Affiche.part(n.p().reglage) / 100 * Math.max(0, 1 - Ecoute.chemin(w, q) / k); if (f > mieux) { mieux = f; ou = q; } }
                var de = PISTES.computeIfAbsent(b, k -> new HashMap<>()); Piste s = de.get(p.pose); if (s != null && (!s.id.equals(c.id()) || s.debut != c.debut() || s.isStopped())) { s.finir(); s = null; }
                if (ou == null) { if (s != null) s.finir(); de.remove(p.pose); continue; } if (s == null) { var m = Son.morceau(w.registryAccess(), c.id()); if (m == null) continue; long ne = Util.getMillis() - (t - c.debut()) * 50; s = reprendre(c.id(), ne, w); if (s != null) s.debut = c.debut(); else { s = new Piste(m.soundEvent().value(), c.id(), c.debut(), (t - c.debut()) / 20., ne); s.placer(ou, mieux); Ecoute.naitre(s, w); mc.getSoundManager().play(s); } de.put(p.pose, s); }
                s.placer(ou, mieux); gardees.add(s); for (var n : g) if (Affiche.de(n.p().pose) != null) ECRANS.put(n.p(), s);
            }
        }
        PISTES.values().forEach(m -> m.values().removeIf(s -> { if (gardees.contains(s)) return false; s.finir(); return true; })); PISTES.values().removeIf(Map::isEmpty);
    }

    /** Un morceau qui joue. */
    private static final class Piste extends AbstractTickableSoundInstance {
        final String id; long debut, orpheline; /** Quand il a commencé, à l'heure de ce PC. */ final long ne; final double saut; private double vx, vy, vz; private float vise; private volatile Flux flux; private int age, lance = -1; /** Il change de monde : sa place aussi, d'un coup. */ private boolean saute;
        Piste(SoundEvent s, String id, long debut, double saut, long ne) { super(s, SoundSource.RECORDS, SoundInstance.createUnseededRandom()); this.id = id; this.debut = debut; this.ne = ne; this.saut = saut < 1 ? 0 : saut; attenuation = Attenuation.NONE; volume = 0; }
        void placer(Vec3 p, double v) { vx = p.x; vy = p.y; vz = p.z; vise = (float) v; if (age == 0) volume = vise; if (age == 0 || saute) { x = vx; y = vy; z = vz; saute = false; } } void finir() { stop(); }
        @Override public boolean canStartSilent() { return true; }
        @Override public void tick() { age++; if (lance < 0 && flux != null && flux.commence) lance = age; volume += (vise - volume) * .35f; x += (vx - x) * .5; y += (vy - y) * .5; z += (vz - z) * .5; }
        @Override public CompletableFuture<AudioStream> getStream(SoundBufferLibrary b, Sound s, boolean boucle) { long n = System.nanoTime(); return super.getStream(b, s, boucle).thenApplyAsync(a -> { try { return flux = new Flux(a, saut == 0 ? 0 : saut, saut == 0 ? 0 : n); } catch (IOException e) { throw new java.io.UncheckedIOException(e); } }, Util.nonCriticalIoPool()); }
        float[] niveaux() { return flux == null || lance < 0 ? null : flux.a((age - lance) / 20.); }
    }
    /** Le morceau décodé, ramené à une seule voie (sinon il ne vient de nulle part), et mesuré vingt fois par seconde. */
    private static final class Flux implements AudioStream {
        private final AudioStream de; private final AudioFormat f; private final int voies, taux; volatile boolean commence; private final float[][] bandes = new float[256][]; private volatile int fait; private final float[] reste; private int n;
        Flux(AudioStream de, double saut, long depuis) throws IOException {
            this.de = de; AudioFormat a = de.getFormat(); voies = a.getChannels(); taux = (int) a.getSampleRate(); f = new AudioFormat(taux, 16, 1, true, false); reste = new float[taux / PAS]; long lu = 0;
            while (depuis != 0) { long but = (long) ((saut + (System.nanoTime() - depuis) / 1e9) * taux) * voies * 2; if (lu >= but) break; ByteBuffer b = de.read((int) Math.min(taux * voies * 2L, but - lu)); if (b == null || !b.hasRemaining()) break; lu += b.remaining(); }
        }
        @Override public AudioFormat getFormat() { return f; } @Override public void close() throws IOException { de.close(); }
        @Override public ByteBuffer read(int taille) throws IOException {
            commence = true; ByteBuffer b = de.read(taille * voies); if (b == null) return null; ShortBuffer s = b.order(ByteOrder.nativeOrder()).asShortBuffer(); int k = s.remaining() / voies; ByteBuffer r = org.lwjgl.BufferUtils.createByteBuffer(k * 2);
            for (int i = 0; i < k; i++) { int v = 0; for (int c = 0; c < voies; c++) v += s.get(i * voies + c); v /= voies; r.putShort((short) v); reste[n++] = v / 32768f; if (n == reste.length) { mesurer(); n = 0; } } r.flip(); return r;
        }
        /** Goertzel : la force de seize notes, du grave à l'aigu. */
        private void mesurer() {
            float[] d = new float[BANDES]; int m = Math.min(reste.length, 1024); for (int b = 0; b < BANDES; b++) { double w = 2 * Math.PI * GRAVE * Math.pow(AIGU / GRAVE, b / (BANDES - 1.)) / taux, c = 2 * Math.cos(w), p = 0, q = 0; for (int i = 0; i < m; i++) { double h = .5 - .5 * Math.cos(2 * Math.PI * i / (m - 1)), x = reste[i] * h + c * p - q; q = p; p = x; } double a = Math.sqrt(Math.max(0, p * p + q * q - c * p * q)) * 4 / m; d[b] = (float) Math.clamp((20 * Math.log10(a + 1e-6) + 58 + b * .9) * 2.1, 0, 100); }
            bandes[fait % 256] = d; fait++;
        }
        /** Les mesures sont en avance de quelques secondes sur l'oreille : on prend celle de cet instant. */
        float[] a(double s) { int i = (int) (s * PAS); return i < 0 || i >= fait || fait - i >= 256 ? null : bandes[i % 256]; }
    }
    private Sons() {}
}
