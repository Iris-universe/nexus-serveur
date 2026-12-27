package uni;

import java.io.*;
import java.nio.file.*;
import java.security.MessageDigest;
import java.util.*;
import java.util.function.Consumer;
import java.util.zip.*;
import net.minecraft.network.protocol.Packet;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.*;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/** À l'entrée, avant la liste des numéros : la fiche des registres puis les images, sons et textes, seulement si le joueur ne les a pas déjà. */
public class Entree {
    public static byte[] fiche = {}, paquet = {}; static byte[] hf = {}, hp = {};
    static final Map<Object, ServerConfigurationPacketListenerImpl> attente = Collections.synchronizedMap(new WeakHashMap<>());

    static void preparer(MinecraftServer s) {
        try {
            long t = System.nanoTime(); fiche = comprimer(Fiche.ecrire(s)); long t2 = System.nanoTime(); paquet = ressources(); long t3 = System.nanoTime();
            hf = sha(fiche); hp = sha(paquet);
            Universel.LOG.info("MESURE fiche {} o en {} ms ; paquet {} o en {} ms ; {}", fiche.length, (t2 - t) / 1000000, paquet.length, (t3 - t2) / 1000000, Fiche.compte);
        } catch (Exception e) { throw new RuntimeException(e); }
    }
    static byte[] sha(byte[] b) throws Exception { return MessageDigest.getInstance("SHA-256").digest(b); }
    static byte[] comprimer(byte[] b) throws IOException { var o = new ByteArrayOutputStream(); try (var d = new DeflaterOutputStream(o)) { d.write(b); } return o.toByteArray(); }

    public static byte[] comprimerVite(byte[] b) { var d = new Deflater(Deflater.BEST_SPEED); d.setInput(b); d.finish(); var o = new ByteArrayOutputStream(b.length / 2 + 64); var t = new byte[8192]; while (!d.finished()) o.write(t, 0, d.deflate(t)); d.end(); return o.toByteArray(); }
    /** Ce qui peut voyager : des images, des sons, des textes et des modèles. Jamais une classe, un shader ou une police binaire. */
    public static final java.util.regex.Pattern CHEMIN = java.util.regex.Pattern.compile("assets/[a-z0-9_.-]{1,64}/(blockstates|models|textures|sounds|lang|particles|atlases|geo|animations|sounds\\.json|obj|ponder|gui|entity|item|block)[a-z0-9_./-]{0,200}");
    public static boolean permis(String p) { return CHEMIN.matcher(p).matches() && !p.contains("..") && !p.contains("//") && (p.endsWith(".png") || p.endsWith(".json") || p.endsWith(".mcmeta") || p.endsWith(".ogg") || p.endsWith(".obj") || p.endsWith(".mtl")); }

    static byte[] ressources() throws IOException {
        var vus = new HashSet<String>(); var o = new ByteArrayOutputStream(); int refuses = 0;
        try (var z = new ZipOutputStream(o)) {
            for (var f : ModList.get().getModFiles()) {
                var id = f.moduleName(); if (f.getMods().stream().allMatch(m -> Set.of("minecraft", "neoforge", "universel").contains(m.getModId()))) continue;
                Universel.LOG.info("LICENCE {} : {}", id, f.getLicense());
                var r = f.getFile().findResource("assets"); if (!Files.isDirectory(r)) continue;
                try (var st = Files.walk(r)) {
                    for (var p : (Iterable<Path>) st.filter(Files::isRegularFile)::iterator) {
                        var n = "assets/" + r.relativize(p).toString().replace('\\', '/');
                        if (n.contains("/lang/") && !n.endsWith("/en_us.json") && !n.endsWith("/fr_fr.json")) continue;
                        if (n.startsWith("assets/minecraft/") && !n.startsWith("assets/minecraft/atlases/")) continue;
                        if (!permis(n)) { refuses++; continue; }
                        if (!vus.add(n)) continue;
                        z.putNextEntry(new ZipEntry(n)); Files.copy(p, z); z.closeEntry();
                    }
                }
            }
        }
        Fiche.compte.put("fichiers", vus.size()); Fiche.compte.put("fichiers refusés", refuses);
        return o.toByteArray();
    }

    public record Tache(ServerConfigurationPacketListenerImpl qui) implements ConfigurationTask {
        public static final Type TYPE = new Type(Universel.id("entree"));
        public void start(Consumer<Packet<?>> envoi) { Universel.universels.add(qui.getConnection()); attente.put(qui.getConnection(), qui); qui.send(new Universel.Annonce(hf, fiche.length, hp, paquet.length)); }
        public Type type() { return TYPE; }
    }
    static void voeux(Universel.Voeux v, IPayloadContext c) {
        var q = attente.get(c.connection()); if (q == null) return;
        if (v.pret()) { attente.remove(c.connection()); q.finishCurrentTask(Tache.TYPE); return; }
        if (v.fiche()) morceaux(q, false, fiche);
        if (v.paquet()) morceaux(q, true, paquet);
    }
    static void morceaux(ServerConfigurationPacketListenerImpl q, boolean p, byte[] b) { for (int i = 0; i < b.length; i += Universel.MORCEAU) q.send(new Universel.Morceau(p, i, Arrays.copyOfRange(b, i, Math.min(b.length, i + Universel.MORCEAU)))); }
}
