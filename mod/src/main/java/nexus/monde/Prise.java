package nexus.monde;

import java.io.*;
import java.net.*;
import java.nio.*;
import java.nio.charset.StandardCharsets;
import java.security.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.function.Function;

/** Un WebSocket et des fichiers sur un port de cette machine : ce que demande docs/PROTOCOLE.md, et rien d'autre. Pas une ligne de Minecraft ici. */
final class Prise implements Closeable {
    static final int FILE = 1024;
    /** Une visite : ce qui arrive va à `texte` et `octets`, sur son fil à elle. */
    interface Appel { void texte(String s) throws Exception; void octets(ByteBuffer b) throws Exception; void fini(); }
    static final class Ligne {
        private final Socket s; private final BlockingQueue<Object> file = new LinkedBlockingQueue<>(FILE); private volatile boolean morte; volatile long octets; private Ligne(Socket s) { this.s = s; }
        boolean dire(Object o) { if (morte) return false; if (!file.offer(o)) { fermer(); return false; } return true; }
        int attente() { return file.size(); } boolean morte() { return morte; }
        void fermer() { morte = true; try { s.close(); } catch (IOException e) { /* déjà */ } }
        private void ecrire() { try (var o = new BufferedOutputStream(s.getOutputStream(), 1 << 16)) { while (!morte) { Object x = file.poll(5, TimeUnit.SECONDS); if (x == null) continue; byte[] b = x instanceof byte[] q ? q : ((String) x).getBytes(StandardCharsets.UTF_8); cadre(o, x instanceof byte[] ? 2 : 1, b); octets += b.length; if (file.isEmpty()) o.flush(); } } catch (IOException | InterruptedException e) { fermer(); } }
        private synchronized void cadre(OutputStream o, int quoi, byte[] b) throws IOException { o.write(128 | quoi); if (b.length < 126) o.write(b.length); else if (b.length < 65536) { o.write(126); o.write(b.length >> 8); o.write(b.length); } else { o.write(127); o.write(ByteBuffer.allocate(8).putLong(b.length).array()); } o.write(b); }
    }
    private final ServerSocket port; private final Function<String, byte[]> fichiers; private final Function<Ligne, Appel> accueil; private final Semaphore places = new Semaphore(1024);   // une arrivée demande ~150 fichiers d'un coup : au-delà, on fait attendre, on ne raccroche jamais (un seul raté rompt la visite)
    Prise(int n, Function<String, byte[]> f, Function<Ligne, Appel> a) throws IOException { port = new ServerSocket(n, 1024, InetAddress.getByName("127.0.0.1")); fichiers = f; accueil = a; Thread.ofVirtual().name("nexus-monde-port").start(() -> { while (!port.isClosed()) try { Socket s = port.accept(); places.acquireUninterruptibly(); Thread.ofVirtual().start(() -> { try (s) { servir(s); } catch (Exception e) { /* parti */ } finally { places.release(); } }); } catch (IOException e) { /* fermé */ } }); }
    int port() { return port.getLocalPort(); }
    @Override public void close() { try { port.close(); } catch (IOException e) { /* déjà */ } }
    private void servir(Socket s) throws Exception {
        s.setTcpNoDelay(true); s.setSoTimeout(5000); var i = new DataInputStream(new BufferedInputStream(s.getInputStream())); var t = new ByteArrayOutputStream(); int fin = 0; while (fin < 4) { int c = i.read(); if (c < 0 || t.size() > 8192) return; t.write(c); fin = c == (fin % 2 == 0 ? '\r' : '\n') ? fin + 1 : c == '\r' ? 1 : 0; }
        String[] l = t.toString(StandardCharsets.ISO_8859_1).split("\r\n"); String chemin = l[0].split(" ").length > 1 ? l[0].split(" ")[1] : ""; Map<String, String> h = new HashMap<>(); for (String x : l) { int k = x.indexOf(':'); if (k > 0) h.put(x.substring(0, k).toLowerCase(Locale.ROOT), x.substring(k + 1).strip()); }
        if (!"websocket".equalsIgnoreCase(h.get("upgrade"))) { byte[] b = l[0].startsWith("GET /f/") ? fichiers.apply(chemin.substring(3)) : null; var o = s.getOutputStream(); o.write(("HTTP/1.1 " + (b == null ? "404 Rien" : "200 OK") + "\r\nContent-Length: " + (b == null ? 0 : b.length) + "\r\nConnection: close\r\n\r\n").getBytes(StandardCharsets.ISO_8859_1)); if (b != null) o.write(b); o.flush(); return; }
        String sceau = Base64.getEncoder().encodeToString(MessageDigest.getInstance("SHA-1").digest((h.getOrDefault("sec-websocket-key", "") + "258EAFA5-E914-47DA-95CA-C5AB0DC85B11").getBytes(StandardCharsets.ISO_8859_1)));
        s.getOutputStream().write(("HTTP/1.1 101 Switching Protocols\r\nUpgrade: websocket\r\nConnection: Upgrade\r\nSec-WebSocket-Accept: " + sceau + "\r\n\r\n").getBytes(StandardCharsets.ISO_8859_1)); s.getOutputStream().flush();
        Ligne g = new Ligne(s); Thread.ofVirtual().start(g::ecrire); Appel a = accueil.apply(g); s.setSoTimeout(30_000);   // sans un mot depuis 30 s, il n'est plus là
        try { while (!g.morte) { int x = i.readUnsignedByte(), y = i.readUnsignedByte(), op = x & 15; long n = y & 127; if (n == 126) n = i.readUnsignedShort(); else if (n == 127) n = i.readLong(); if ((x & 128) == 0 || (y & 128) == 0 || n < 0 || n > 4096) return; byte[] m = i.readNBytes(4), b = i.readNBytes((int) n); if (b.length < n) return; for (int k = 0; k < b.length; k++) b[k] ^= m[k & 3]; if (op == 1) a.texte(new String(b, StandardCharsets.UTF_8)); else if (op == 2) a.octets(ByteBuffer.wrap(b).order(ByteOrder.LITTLE_ENDIAN)); else if (op == 8) return; } }
        finally { g.fermer(); a.fini(); }
    }
}
