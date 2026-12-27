package nexus.scene;

import com.google.gson.*;
import java.io.*;
import java.net.*;
import java.net.http.*;
import java.net.http.WebSocket;
import java.nio.*;
import java.nio.file.*;
import java.security.*;
import java.time.Duration;
import java.util.*;
import java.util.concurrent.*;
import java.util.zip.GZIPInputStream;

/** La liaison avec un univers : un WebSocket pour ce qui vit, des fichiers désignés par leur empreinte pour le reste (gardés d'une visite à l'autre). */
public final class Ligne implements WebSocket.Listener {
    private static final int MESSAGE = 4 << 20, FILE = 4096; private static final long CACHE = 512L << 20;
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).followRedirects(HttpClient.Redirect.NEVER).build(); private final String hote; private final Path dossier;
    private volatile WebSocket ws; private volatile String fini; private CompletableFuture<?> envois = CompletableFuture.completedFuture(null); private final StringBuilder texte = new StringBuilder(); private final ByteArrayOutputStream octets = new ByteArrayOutputStream(); /** Ce qui est arrivé : JsonObject ou ByteBuffer, dans l'ordre. */ public final Queue<Object> recus = new ConcurrentLinkedQueue<>(); private final java.util.concurrent.atomic.AtomicInteger attente = new java.util.concurrent.atomic.AtomicInteger();
    public volatile long entres, sortis;
    /** adresse : « hôte:port ». */
    public Ligne(String adresse, Path dossier, JsonObject bonjour) { hote = adresse; this.dossier = dossier; http.newWebSocketBuilder().connectTimeout(Duration.ofSeconds(6)).buildAsync(URI.create("ws://" + hote + "/scene"), this).whenComplete((w, e) -> { if (e != null) finir("Cet univers ne répond pas"); else { ws = w; if (fini != null) w.abort(); else dire(bonjour); } }); }
    public String fini() { return fini; }
    private void finir(String s) { if (fini == null) fini = s; }
    public void fermer() { finir("fermé"); WebSocket w = ws; if (w != null) { w.sendClose(1000, ""); CompletableFuture.delayedExecutor(1, TimeUnit.SECONDS).execute(w::abort); } http.shutdown(); }
    public void dire(JsonObject o) { String s = o.toString(); sortis += s.length(); suite(w -> w.sendText(s, true)); }
    public void dire(byte[] b) { sortis += b.length; suite(w -> w.sendBinary(ByteBuffer.wrap(b), true)); }
    private synchronized void suite(java.util.function.Function<WebSocket, CompletableFuture<?>> f) { WebSocket w = ws; if (w == null || fini != null) return; envois = envois.thenCompose(x -> f.apply(w)); envois.whenComplete((x, e) -> { if (e != null) finir("La liaison s'est coupée"); }); }
    private void ajouter(Object o) { if (attente.incrementAndGet() > FILE) { finir("Cet univers parle trop"); ws.abort(); return; } recus.add(o); }
    public Object suivant() { Object o = recus.poll(); if (o != null) attente.decrementAndGet(); return o; }
    @Override public void onOpen(WebSocket w) { w.request(1); }
    @Override public CompletionStage<?> onText(WebSocket w, CharSequence s, boolean fin) { entres += s.length(); if (texte.length() + s.length() > MESSAGE) { finir("Message trop long"); w.abort(); return null; } texte.append(s); if (fin) { try { ajouter(JsonParser.parseString(texte.toString()).getAsJsonObject()); } catch (RuntimeException | StackOverflowError e) { finir("Message illisible"); w.abort(); return null; } texte.setLength(0); } w.request(1); return null; }
    @Override public CompletionStage<?> onBinary(WebSocket w, ByteBuffer b, boolean fin) { entres += b.remaining(); if (octets.size() + b.remaining() > MESSAGE) { finir("Message trop long"); w.abort(); return null; } byte[] x = new byte[b.remaining()]; b.get(x); octets.writeBytes(x); if (fin) { ajouter(ByteBuffer.wrap(octets.toByteArray()).order(ByteOrder.LITTLE_ENDIAN)); octets.reset(); } w.request(1); return null; }
    @Override public CompletionStage<?> onClose(WebSocket w, int c, String r) { finir("Cet univers s'est fermé"); return null; }
    @Override public void onError(WebSocket w, Throwable t) { finir("La liaison s'est coupée"); }

    static String empreinte(byte[] b) { try { return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(b)); } catch (NoSuchAlgorithmException e) { throw new IllegalStateException(e); } }
    /** Un fichier par son empreinte : du disque s'il y est encore intact, sinon de l'univers. Le disque n'est qu'une avance : deux portes, ou deux jeux, s'y croisent, et rien de ce qui y rate n'arrête la visite. Bloque : jamais sur le fil du jeu. */
    public byte[] fichier(String e) throws IOException, InterruptedException {
        Path f = dossier.resolve(e); try { if (Files.isRegularFile(f) && Files.size(f) <= Forme.OCTETS) { byte[] b = Files.readAllBytes(f); if (empreinte(b).equals(e)) { f.toFile().setLastModified(System.currentTimeMillis()); return b; } } } catch (IOException x) { /* parti ou pris entre-temps : l'univers l'a toujours */ }
        var r = http.send(HttpRequest.newBuilder(URI.create("http://" + hote + "/f/" + e)).timeout(Duration.ofSeconds(60)).header("Accept-Encoding", "gzip").build(), HttpResponse.BodyHandlers.ofInputStream()); byte[] b;
        // jamais plus que prévu une fois déplié, même si le fichier compressé est minuscule
        try (InputStream i = new BoundedIn(r.body())) { if (r.statusCode() != 200) throw new IOException("fichier absent"); b = (r.headers().firstValue("Content-Encoding").orElse("").equals("gzip") ? new GZIPInputStream(i) : i).readNBytes(Forme.OCTETS + 1); entres += ((BoundedIn) i).n; } if (b.length > Forme.OCTETS || !empreinte(b).equals(e)) throw new IOException("fichier faux");
        // d'un seul geste : sous Windows, un remplacement ordinaire efface d'abord l'ancien, et une autre porte le cherche à ce moment-là
        Path t = null; try { Files.createDirectories(dossier); t = Files.createTempFile(dossier, "recu", ".tmp"); Files.write(t, b); Files.move(t, f, StandardCopyOption.ATOMIC_MOVE); } catch (IOException x) { if (t != null) t.toFile().delete(); } return b;
    }
    private static final class BoundedIn extends FilterInputStream { long n; BoundedIn(InputStream i) { super(i); } @Override public int read() throws IOException { int c = super.read(); if (c >= 0) compte(1); return c; } @Override public int read(byte[] b, int o, int l) throws IOException { int k = super.read(b, o, l); if (k > 0) compte(k); return k; } private void compte(int k) throws IOException { if ((n += k) > Forme.OCTETS) throw new IOException("fichier trop gros"); } }
    /** Le cache ne dépasse pas 512 Mo : les plus vieux s'en vont. */
    public static void ranger(Path d) { try (var s = Files.list(d)) { List<Path> l = new ArrayList<>(s.filter(p -> p.getFileName().toString().matches("[0-9a-f]{64}|recu.*tmp")).sorted(Comparator.comparingLong((Path p) -> p.toFile().lastModified()).reversed()).toList()); long n = 0; for (Path p : l) if ((n += Files.size(p)) > CACHE) Files.deleteIfExists(p); } catch (IOException e) { /* pas de cache : tant pis */ } }
}
