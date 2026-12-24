package nexus;

import java.io.*;
import java.nio.*;
import java.nio.channels.FileChannel;
import java.nio.file.*;
import java.security.MessageDigest;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;
import java.util.zip.*;
import li.cil.sedna.api.device.BlockDevice;

/**
 * Un disque d'ordinateur : l'image de base livrée avec le mod, commune à tous, plus un fichier qui ne garde que les blocs de 4 Ko changés.
 * Fichier : en-tête (32 octets), une case par bloc (0 : celui de la base, -1 : que des zéros, n : le n-ième bloc du fichier), puis les blocs. Il peut venir d'un autre univers : rien n'y est cru sans être vérifié.
 */
final class Disque implements BlockDevice {
    static final int BLOC = 4096, MAGIE = 0x4E584431, TETE = 32, /** Le plus grand : 128 Mo. */ BLOCS = 128 << 8; private static final byte[] ZEROS = new byte[BLOC];
    /** Place prise par tous les disques du monde, et son plafond : au-delà, un disque refuse d'écrire du neuf. */ static final AtomicLong PRIS = new AtomicLong(); static volatile long plafond = 2L << 30;

    // --- les images de base ---------------------------------------------------------------------------------------------------------
    /** Une image : ses blocs, null là où il n'y a que des zéros. */ record Base(String id, byte[][] blocs) {}
    private static final Map<String, Base> BASES = new ConcurrentHashMap<>(); private static final Map<Integer, String> LIVREES = new ConcurrentHashMap<>();
    static Base lire(InputStream brut) throws IOException { try (var in = new GZIPInputStream(brut, 1 << 16)) { var md = MessageDigest.getInstance("SHA-256"); List<byte[]> l = new ArrayList<>(); for (byte[] b; (b = in.readNBytes(BLOC)).length > 0; ) { if (b.length < BLOC || l.size() >= BLOCS) throw new IOException("image de disque hors format"); md.update(b); l.add(Arrays.equals(b, ZEROS) ? null : b); } if (l.isEmpty()) throw new IOException("image vide"); return new Base(HexFormat.of().formatHex(md.digest(), 0, 8), l.toArray(byte[][]::new)); } catch (java.security.NoSuchAlgorithmException e) { throw new IOException(e); } }
    /** L'image livrée de cette taille (Mo). */
    static Base livree(int mo) throws IOException { String id = LIVREES.get(mo); if (id != null && BASES.get(id) instanceof Base b) return b; try (var in = Disque.class.getResourceAsStream("/ordi/disque-" + mo + ".gz")) { if (in == null) throw new IOException("pas de disque de " + mo + " Mo"); Base b = lire(in); BASES.put(b.id, b); LIVREES.put(mo, b.id); return b; } }
    /** Celle d'un disque plus ancien que ce mod : gardée à côté des disques, sous son empreinte. */
    private static Base base(String id, Path dossier) throws IOException { if (BASES.get(id) instanceof Base b) return b; for (int mo : new int[]{64, 128}) try { if (livree(mo).id.equals(id)) return livree(mo); } catch (IOException e) { /* pas livrée */ } Path p = dossier.resolve("base-" + id + ".gz"); if (!Files.isRegularFile(p) || Files.size(p) > 64 << 20) throw new IOException("base inconnue : " + id); Base b = lire(Files.newInputStream(p)); if (!b.id.equals(id)) throw new IOException("base abîmée : " + id); BASES.put(id, b); return b; }
    private static void garderBase(Base b, Path dossier) throws IOException { Path p = dossier.resolve("base-" + b.id + ".gz"); if (Files.exists(p)) return; Path q = dossier.resolve("base-" + b.id + ".p"); try (var o = new GZIPOutputStream(Files.newOutputStream(q), 1 << 16)) { for (byte[] x : b.blocs) o.write(x == null ? ZEROS : x); } Files.move(q, p, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE); }

    // --- un disque ----------------------------------------------------------------------------------------------------------------------
    final Path fichier; final Base base; private final FileChannel f; private final int[] cases; private int pris; private long tour; private final ByteBuffer quatre = ByteBuffer.allocate(4); private volatile boolean ferme; /** Un disque dur : son bras bouge à chaque saut. */ boolean lent; private long suite; /** Ce que la machine doit encore attendre, en ns. */ long peine;
    static String nom(String id) { if (!id.matches("[a-z0-9]{8,32}")) throw new IllegalArgumentException("disque " + id); return id + ".nxd"; }
    /** L'ouvre, ou le crée neuf avec le système. */
    static Disque ouvrir(Path dossier, String id, int mo) throws IOException {
        Path p = dossier.resolve(nom(id)); Files.createDirectories(dossier); if (Files.exists(p)) return new Disque(p, dossier); Base b = livree(mo); garderBase(b, dossier);
        ByteBuffer t = ByteBuffer.allocate(TETE + 4 * b.blocs.length); t.putInt(MAGIE).putInt(b.blocs.length).put(HexFormat.of().parseHex(b.id)).putLong(0); t.rewind(); Path q = dossier.resolve(nom(id) + ".p"); try (var c = FileChannel.open(q, StandardOpenOption.CREATE, StandardOpenOption.TRUNCATE_EXISTING, StandardOpenOption.WRITE)) { while (t.hasRemaining()) c.write(t); } Files.move(q, p, StandardCopyOption.ATOMIC_MOVE); PRIS.addAndGet(Files.size(p)); return new Disque(p, dossier);
    }
    /** Le plus gros fichier possible : l'en-tête, les cases, et tous les blocs changés. */ static final long PLUS_GRAND = TETE + 4L * BLOCS + (long) BLOCS * BLOC;
    /** L'empreinte de sa base, lue dans l'en-tête. */
    static String baseDe(Path p) throws IOException { try (var i = Files.newInputStream(p)) { byte[] t = i.readNBytes(TETE); if (t.length < TETE || ByteBuffer.wrap(t).getInt() != MAGIE) throw new IOException("pas un disque"); return HexFormat.of().formatHex(t, 8, 16); } }
    static boolean connue(String id, Path dossier) { try { base(id, dossier); return true; } catch (IOException e) { return false; } }
    /** Une base venue d'ailleurs : gardée si elle est bien celle qu'elle dit. */
    static void adopter(Path q, String id, Path dossier) throws IOException { Base b = lire(Files.newInputStream(q)); if (!b.id.equals(id)) throw new IOException("base fausse"); garderBase(b, dossier); }
    static void verifier(Path p, Path dossier) throws IOException { new Disque(p, dossier).close(); }
    private Disque(Path p, Path dossier) throws IOException {
        fichier = p; f = FileChannel.open(p, StandardOpenOption.READ, StandardOpenOption.WRITE);
        try {
            ByteBuffer t = ByteBuffer.allocate(TETE); lireTout(t, 0); t.flip(); if (t.remaining() < TETE || t.getInt() != MAGIE) throw new IOException("pas un disque"); int n = t.getInt(); if (n <= 0 || n > BLOCS) throw new IOException("taille de disque"); byte[] e = new byte[8]; t.get(e); tour = t.getLong(); base = base(HexFormat.of().formatHex(e), dossier); if (base.blocs.length != n) throw new IOException("ce disque n'a pas la taille de sa base");
            ByteBuffer c = ByteBuffer.allocate(4 * n); lireTout(c, TETE); if (c.hasRemaining()) throw new IOException("disque tronqué"); c.flip(); cases = new int[n]; c.asIntBuffer().get(cases); long places = (f.size() - TETE - 4L * n) / BLOC; var deja = new BitSet(); for (int i = 0; i < n; i++) { int k = cases[i]; if (k < -1 || k > places || k > 0 && deja.get(k)) throw new IOException("bloc hors du disque"); if (k > 0) { deja.set(k); pris = Math.max(pris, k); } }
        } catch (IOException | RuntimeException x) { f.close(); throw x; }
    }
    private void lireTout(ByteBuffer b, long o) throws IOException { while (b.hasRemaining()) { int n = f.read(b, o); if (n < 0) return; o += n; } }
    private void ecrireTout(ByteBuffer b, long o) throws IOException { while (b.hasRemaining()) o += f.write(b, o); }
    private long place(int k) { return TETE + 4L * cases.length + (k - 1L) * BLOC; }
    int blocs() { return cases.length; }
    /** Combien de fois il a servi : une machine figée ne reprend que si son disque n'a pas tourné ailleurs entre-temps. */ long tour() { return tour; }
    synchronized void tourner() throws IOException { ByteBuffer b = ByteBuffer.allocate(8).putLong(0, ++tour); ecrireTout(b, 16); }

    private void bouger(long o, int n) { if (lent) { peine = Math.min(peine + (o == suite ? 30_000 : 1_500_000), 100_000_000); suite = o + n; } }
    synchronized void lire(long o, byte[] b, int de, int n) throws IOException {
        bouger(o, n); if (ferme) throw new IOException("disque débranché"); while (n > 0) { int i = (int) (o / BLOC), d = (int) (o % BLOC), k = Math.min(n, BLOC - d), c = cases[i]; if (c > 0) lireTout(ByteBuffer.wrap(b, de, k), place(c) + d); else if (c == 0 && base.blocs[i] != null) System.arraycopy(base.blocs[i], d, b, de, k); else Arrays.fill(b, de, de + k, (byte) 0); o += k; de += k; n -= k; }
    }
    synchronized void ecrire(long o, byte[] b, int de, int n) throws IOException {
        bouger(o, n); if (ferme) throw new IOException("disque débranché"); while (n > 0) { int i = (int) (o / BLOC), d = (int) (o % BLOC), k = Math.min(n, BLOC - d), c = cases[i];
            if (c > 0) ecrireTout(ByteBuffer.wrap(b, de, k), place(c) + d);
            else { byte[] x = new byte[BLOC]; if (c == 0 && base.blocs[i] != null) System.arraycopy(base.blocs[i], 0, x, 0, BLOC); byte[] avant = c == 0 ? base.blocs[i] : null; System.arraycopy(b, de, x, d, k); if (!Arrays.equals(x, avant == null ? ZEROS : avant)) { boolean nul = Arrays.equals(x, ZEROS); if (nul) caser(i, -1); else { if (PRIS.get() + BLOC > plafond) throw new IOException("plus de place pour les disques du monde"); int p = pris + 1; ecrireTout(ByteBuffer.wrap(x), place(p)); pris = p; PRIS.addAndGet(BLOC); caser(i, p); } } }
            o += k; de += k; n -= k; }
    }
    private void caser(int i, int k) throws IOException { cases[i] = k; quatre.clear(); quatre.putInt(k).flip(); ecrireTout(quatre, TETE + 4L * i); }
    synchronized void sauver() { if (!ferme) try { f.force(false); } catch (IOException e) { /* le disque de l'hôte : rien à y faire d'ici */ } }

    @Override public boolean isReadonly() { return false; }
    @Override public long getCapacity() { return (long) cases.length * BLOC; }
    @Override public InputStream getInputStream(long de) { if (de < 0 || de > getCapacity()) throw new IllegalArgumentException(); return new InputStream() { long o = de; @Override public int read() throws IOException { byte[] b = new byte[1]; return read(b, 0, 1) < 1 ? -1 : b[0] & 255; } @Override public int read(byte[] b, int d, int n) throws IOException { int k = (int) Math.min(n, getCapacity() - o); if (k <= 0) return n == 0 ? 0 : -1; lire(o, b, d, k); o += k; return k; } }; }
    @Override public OutputStream getOutputStream(long de) { if (de < 0 || de > getCapacity()) throw new IllegalArgumentException(); return new OutputStream() { long o = de; @Override public void write(int v) throws IOException { write(new byte[]{(byte) v}, 0, 1); } @Override public void write(byte[] b, int d, int n) throws IOException { if (o + n > getCapacity()) throw new IOException("au-delà du disque"); ecrire(o, b, d, n); o += n; } }; }
    @Override public synchronized void close() { if (ferme) return; ferme = true; try { f.close(); } catch (IOException e) { /* déjà fermé */ } }
}
