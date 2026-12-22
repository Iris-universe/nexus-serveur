package nexus;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;

/** nexus-lien (dossier lien/ du dépôt) lancé à côté du jeu : il relie cette machine aux autres par leur clé publique, et donne ici des ports locaux qui mènent chez elles. */
public final class Lien {
    private static final org.slf4j.Logger JOURNAL = com.mojang.logging.LogUtils.getLogger();
    private final Process p; private final Writer o; private final Map<String, CompletableFuture<String[]>> attentes = new ConcurrentHashMap<>();
    private final CompletableFuture<String> moi = new CompletableFuture<>(); private volatile boolean fini;
    /** Appelé pour chaque univers trouvé dans le tableau commun. */
    volatile java.util.function.Consumer<String> trouve = c -> {};

    public static boolean possible() { return System.getProperty("nexus.lien") != null || Lien.class.getResource(nom()) != null; }
    private static String nom() {
        String s = System.getProperty("os.name", "").toLowerCase(Locale.ROOT), a = System.getProperty("os.arch", ""); boolean arm = a.equals("aarch64") || a.equals("arm64");
        return "/nexus-lien/" + (s.contains("win") ? "windows" : s.contains("mac") ? "mac" : "linux") + (arm ? "-arm64" : "-x64") + (s.contains("win") ? ".exe" : "");
    }
    private static Path programme() throws IOException {
        String choisi = System.getProperty("nexus.lien"); if (choisi != null) return Path.of(choisi); byte[] b; try (InputStream i = Lien.class.getResourceAsStream(nom())) { if (i == null) throw new IOException("pas encore de liaison pour ce système"); b = i.readAllBytes(); }
        Path f = Path.of("nexus", "nexus-lien-" + Univers.empreinte(b).substring(0, 12) + (nom().endsWith(".exe") ? ".exe" : "")).toAbsolutePath(); Files.createDirectories(f.getParent());
        if (!Files.exists(f) || Files.size(f) != b.length) { Path t = f.resolveSibling(f.getFileName() + "." + ProcessHandle.current().pid()); Files.write(t, b); t.toFile().setExecutable(true); try { Files.move(t, f, StandardCopyOption.REPLACE_EXISTING); } catch (IOException e) { Files.deleteIfExists(t); if (!Files.exists(f)) throw e; } } return f;
    }
    /** La clé est créée là si elle n'existe pas. Elle ne quitte jamais cette machine, et n'est pas dans le dossier du monde : donner son monde ne donne pas son identité. */
    public Lien(Path cle, boolean parRelais) throws IOException {
        cle = cle.toAbsolutePath(); Files.createDirectories(cle.getParent()); List<String> c = new ArrayList<>(List.of(programme().toString(), cle.toString())); if (parRelais) c.add("--relais-seul"); if (Boolean.getBoolean("nexus.lien.sanslocal")) c.add("--sans-local");
        p = new ProcessBuilder(c).redirectError(ProcessBuilder.Redirect.DISCARD).start(); o = new OutputStreamWriter(p.getOutputStream(), StandardCharsets.UTF_8);
        Thread.ofVirtual().start(() -> { try (var i = new BufferedReader(new InputStreamReader(p.getInputStream(), StandardCharsets.UTF_8))) { for (String l; (l = i.readLine()) != null; ) recu(l); } catch (IOException e) { /* fermé */ } finally { fini = true; moi.completeExceptionally(new IOException("la liaison s'est arrêtée")); attentes.values().forEach(f -> f.completeExceptionally(new IOException("la liaison s'est arrêtée"))); attentes.clear(); } });
    }
    private void recu(String l) {
        String[] m = l.split(" "); switch (m[0]) { case "moi" -> moi.complete(m[1]); case "vu" -> trouve.accept(m[1]); case "pret" -> JOURNAL.info("Liaison prête"); case "non" -> { var f = attentes.remove(l.substring(4)); if (f != null) f.completeExceptionally(new IOException("refusé : " + l)); }
            default -> { for (String k : attentes.keySet()) { String[] q = k.split(" "); if (switch (q[0]) { case "servir" -> m[0].equals("servi") && q[1].equals(m[1]); case "vers" -> m[0].equals("porte") && q[1].equals(m[1]) && q[2].equals(m[2]); case "bloquer" -> m[0].equals("bloque") && q[1].equals(m[1]); case "accepter" -> m[0].equals("accepte") && q[1].equals(m[1]); case "annoncer" -> m[0].equals("annonce"); default -> m[0].equals(q[0]) && q[1].equals(m[1]); }) { var f = attentes.remove(k); if (f != null) f.complete(m); return; } } } }
    }
    private String[] ordre(String s) throws IOException {
        if (fini) throw new IOException("la liaison s'est arrêtée"); var f = attentes.computeIfAbsent(s, k -> new CompletableFuture<>()); synchronized (o) { o.write(s + "\n"); o.flush(); }
        try { return f.get(20, TimeUnit.SECONDS); } catch (ExecutionException e) { throw new IOException(e.getCause()); } catch (TimeoutException | InterruptedException e) { attentes.remove(s); throw new IOException("la liaison ne répond pas"); }
    }
    static boolean cleBonne(String c) { return c != null && c.matches("[0-9a-f]{64}"); }
    public String moi() throws IOException { try { return moi.get(15, TimeUnit.SECONDS); } catch (Exception e) { throw new IOException("la liaison ne démarre pas"); } }
    public void servir(String genre, int port) throws IOException { ordre("servir " + genre + " 127.0.0.1:" + port); }
    public int vers(String cle, String genre) throws IOException { return Integer.parseInt(ordre("vers " + cle + " " + genre)[3]); }
    String commun(String cle) throws IOException { return ordre("cle " + cle)[2]; }
    void annoncer(String salon) throws IOException { ordre("annoncer " + salon); }
    void bloquer(String cle, boolean oui) throws IOException { ordre((oui ? "bloquer " : "accepter ") + cle); }
    public boolean vivant() { return !fini; }
    public void fermer() { fini = true; try { o.close(); } catch (IOException e) { /* déjà */ } if (p.isAlive()) p.onExit().orTimeout(5, TimeUnit.SECONDS).exceptionally(e -> { p.destroyForcibly(); return p; }); }
}
