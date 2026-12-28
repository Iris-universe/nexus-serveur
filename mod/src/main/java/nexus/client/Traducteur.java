package nexus.client;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.security.SecureRandom;
import java.util.*;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.*;

/**
 * La passerelle vers Bedrock : un programme à part (ViaProxy et un greffon, licence GPL, dépôt nexus-passerelle-bedrock), lancé à côté du jeu quand on approche d'une porte Bedrock. Il traduit, et lui seul connaît le
 * compte Microsoft du joueur : rien n'en passe par ici, ni par un serveur. Il n'écoute que cette machine, et n'obéit qu'à qui connaît le secret tiré au lancement.
 */
final class Traducteur {
    private static final org.slf4j.Logger JOURNAL = com.mojang.logging.LogUtils.getLogger();
    static final Path DOSSIER = Path.of("nexus", "passerelle-bedrock").toAbsolutePath();
    private static volatile Process p; private static volatile int port; /** Le nom de son compte ; vide : pas de compte ; null : pas encore dit. */ static volatile String compte; private static String secret = ""; private static long repos;
    static boolean la() { return Files.isRegularFile(DOSSIER.resolve("ViaProxy.jar")) && Files.isRegularFile(DOSSIER.resolve("plugins/nexus-passerelle.jar")); }
    /** Son port, ou 0 tant qu'elle n'est pas prête. */ static int port() { Process q = p; return q != null && q.isAlive() ? port : 0; }

    static synchronized void lancer() {
        Process q = p; if (q != null && q.isAlive() || System.currentTimeMillis() < repos || !la()) return; repos = System.currentTimeMillis() + 10_000; port = 0; compte = null;
        try {
            byte[] b = new byte[16]; new SecureRandom().nextBytes(b); secret = HexFormat.of().formatHex(b); Path j = Path.of(System.getProperty("java.home"), "bin", "javaw.exe"); if (!Files.exists(j)) j = j.resolveSibling("java"); if (!Files.exists(j)) j = j.resolveSibling("java.exe");
            ProcessBuilder o = new ProcessBuilder(j.toString(), "-Xmx512m", "-Djava.awt.headless=true", "-jar", "ViaProxy.jar", "cli", "--bind-address", "127.0.0.1:0", "--backend-address", "127.0.0.1:1", "--backend-version", "Bedrock 1.26.70", "--auth-method", "NONE").directory(DOSSIER.toFile()).redirectErrorStream(true);
            o.environment().put("NEXUS_SECRET", secret); o.environment().put("NEXUS_NOM", Minecraft.getInstance().getUser().getName()); o.environment().keySet().removeIf(k -> k.startsWith("JAVA_TOOL") || k.startsWith("_JAVA") || k.startsWith("JDK_JAVA")); p = q = o.start(); Process r = q; Thread.ofVirtual().start(() -> ecouter(r)); JOURNAL.info("Passerelle Bedrock lancée");
        } catch (IOException e) { JOURNAL.warn("Passerelle Bedrock : {}", e.toString()); }
    }
    /** Seules ses lignes « @ » nous parlent ; le reste est son propre journal, qu'on ne recopie pas. */
    private static void ecouter(Process q) {
        try (var l = new BufferedReader(new InputStreamReader(q.getInputStream(), StandardCharsets.UTF_8))) {
            for (String s; (s = l.readLine()) != null; ) { if (!s.startsWith("@")) continue; String[] m = s.substring(1).split(" ", 3); switch (m[0]) {
                case "pret" -> { port = Integer.parseInt(m[1]); JOURNAL.info("Passerelle Bedrock prête"); }
                case "compte" -> { boolean neuf = compte != null; compte = m.length < 2 || m[1].equals("-") ? "" : s.substring(8); if (neuf) dire(Component.literal(compte.isEmpty() ? "Aucun compte Bedrock relié" : "Compte Bedrock relié : " + compte)); }
                case "code" -> { if (m.length == 3 && m[1].startsWith("https://")) dire(Component.literal("Relie ton compte Microsoft : ").append(Component.literal("ouvrir la page").withStyle(x -> x.withUnderlined(true).withColor(ChatFormatting.AQUA).withClickEvent(new ClickEvent(ClickEvent.Action.OPEN_URL, m[1])))).append(", code ").append(ComponentUtils.copyOnClickText(m[2]))); }
                case "non" -> dire(Component.literal("Compte Bedrock : " + s.substring(5)));
                default -> { }
            } }
        } catch (IOException | RuntimeException e) { /* elle s'est arrêtée */ }
        if (p == q) port = 0;
    }
    static void dire(Component c) { Minecraft mc = Minecraft.getInstance(); mc.execute(() -> mc.gui.getChat().addMessage(c)); }
    static boolean ordre(String s) { Process q = p; if (port() == 0) return false; try { q.getOutputStream().write((s + "\n").getBytes(StandardCharsets.UTF_8)); q.getOutputStream().flush(); return true; } catch (IOException e) { return false; } }
    /** Le nom d'hôte sous lequel on lui dit où aller. */ static String hote(String adresse) { return "nexus-" + secret + "-" + HexFormat.of().formatHex(adresse.getBytes(StandardCharsets.UTF_8)); }
    static void arreter() { Process q = p; p = null; port = 0; if (q != null) q.destroy(); }
    private Traducteur() {}
}
