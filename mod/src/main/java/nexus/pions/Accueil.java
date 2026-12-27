package nexus.pions;

import java.io.*;
import java.nio.file.*;
import java.security.MessageDigest;
import java.util.*;
import java.util.function.Consumer;
import java.util.zip.*;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.Packet;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.*;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/** À l'entrée, avant la liste des numéros : la description, puis les images, sons et textes, seulement si ce jeu ne les a pas déjà. Un serveur sans rien de plus que le modpack ne dit rien. */
public final class Accueil {
    static byte[] fiche = {}, paquet = {}; private static byte[] hf = {}, hp = {}; private static List<String> mods = List.of(); private static volatile boolean utile;
    private static final Map<Object, ServerConfigurationPacketListenerImpl> ATTENTE = Collections.synchronizedMap(new WeakHashMap<>());

    static void vider() { utile = false; fiche = paquet = new byte[0]; Etranger.SANS.clear(); Envois.vider(); }
    /** Relu aussi par « /nexus recharger » : les règles et les images peuvent changer sans rien arrêter ; les noms, eux, sont fixés au démarrage. */
    public static void preparer(MinecraftServer s) {
        try {
            Regles.serveur(Regles.ici(nexus.pions.Declares.dossier())); long t = System.nanoTime(); mods = ModList.get().getMods().stream().map(m -> m.getModId()).filter(m -> !Etranger.commun(m)).sorted().collect(java.util.stream.Collectors.toCollection(ArrayList::new)); if (!Declares.objets().isEmpty() || !Declares.types().isEmpty()) mods.add("nexus:univers"); utile = Description.utile(); if (!utile) { fiche = paquet = new byte[0]; points = 0; return; }
            fiche = comprimer(Description.ecrire(s)); long t2 = System.nanoTime(); paquet = ressources(); points = compter(paquet); hf = sha(fiche); hp = sha(paquet); if (fiche.length > Etranger.FICHE_MAX || paquet.length > Etranger.PAQUET_MAX) throw new IOException("trop lourd pour un joueur : " + (fiche.length >> 20) + " + " + (paquet.length >> 20) + " Mo");
            Etranger.LOG.info("Ce que les joueurs reçoivent d'ici : description {} o ({} ms), images et sons {} o ({} ms) ; {}", fiche.length, (t2 - t) / 1000000, paquet.length, (System.nanoTime() - t2) / 1000000, Description.compte);
        } catch (Exception e) { throw new IllegalStateException("L'univers ne peut pas être décrit : " + e.getMessage(), e); }
    }
    /** « /nexus recharger » : les règles partent tout de suite à ceux qui sont là ; images et mots, à leur prochaine venue. */
    public static void recharger(MinecraftServer s) {
        preparer(s); var r = new Etranger.ReglesVues(Regles.SERVEUR.octets()); for (var j : s.getPlayerList().getPlayers()) if (!j.connection.getConnection().isMemoryConnection() && j.connection.hasChannel(Etranger.ReglesVues.T)) net.neoforged.neoforge.network.PacketDistributor.sendToPlayer(j, r); Pesees.relier(s);
    }
    public static byte[] sha(byte[] b) { try { return MessageDigest.getInstance("SHA-256").digest(b); } catch (java.security.NoSuchAlgorithmException e) { throw new IllegalStateException(e); } }
    /** Les points de toutes les images envoyées (Poids). */ public static long points() { return points; } private static volatile long points;
    private static long compter(byte[] zip) throws IOException { long n = 0; if (zip.length > 0) try (var z = new ZipInputStream(new ByteArrayInputStream(zip))) { for (ZipEntry e; (e = z.getNextEntry()) != null;) if (e.getName().endsWith(".png")) { byte[] b = z.readNBytes(24); if (b.length == 24) { var d = java.nio.ByteBuffer.wrap(b, 16, 8); n += (long) d.getInt() * d.getInt(); } } } return n; }
    static byte[] comprimer(byte[] b) throws IOException { var o = new ByteArrayOutputStream(); try (var d = new DeflaterOutputStream(o)) { d.write(b); } return o.toByteArray(); }
    public static byte[] gonfler(byte[] b, int max) throws IOException { try (var i = new InflaterInputStream(new ByteArrayInputStream(b))) { var r = i.readNBytes(max + 1); if (r.length > max) throw new IOException("trop gros une fois ouvert"); return r; } }

    /** Ce qui peut voyager : des images, des sons, des textes et des modèles. Jamais une classe, un shader ou une police binaire. */
    private static final java.util.regex.Pattern CHEMIN = java.util.regex.Pattern.compile("assets/[a-z0-9_.-]{1,64}/(blockstates|models|textures|sounds|lang|particles|atlases|geo|animations|sounds\\.json|obj|ponder|gui|entity|item|block|creatures)[a-z0-9_./-]{0,200}");
    public static boolean permis(String p) { return CHEMIN.matcher(p).matches() && !p.contains("..") && !p.contains("//") && (p.endsWith(".png") || p.endsWith(".json") || p.endsWith(".mcmeta") || p.endsWith(".ogg") || p.endsWith(".obj") || p.endsWith(".mtl")); }

    /**
     * Les images d'un mod appartiennent à qui les a faites. Un mod part chez les visiteurs s'il le dit lui-même (`nexusPartage = true` dans [modproperties] de son neoforge.mods.toml), ou si l'hôte en répond :
     * son nom dans config/nexus-partage.txt, un par ligne. Sinon ses blocs gardent leur forme et leur nom, sans image, et le journal le dit.
     */
    private static boolean permission(net.neoforged.neoforgespi.language.IModInfo m, Set<String> oui) { return oui.contains(m.getModId()) || Boolean.TRUE.equals(m.getModProperties().get("nexusPartage")); }
    private static byte[] ressources() throws IOException {
        var vus = new HashSet<String>(); var o = new ByteArrayOutputStream(); int[] refuses = {0}; Path liste = net.neoforged.fml.loading.FMLPaths.CONFIGDIR.get().resolve("nexus-partage.txt"); Set<String> oui = new HashSet<>(); if (Files.isRegularFile(liste)) for (String l : Files.readAllLines(liste)) if (!l.isBlank() && !l.startsWith("#")) oui.add(l.strip());
        try (var z = new ZipOutputStream(o)) {
            Path u = Declares.dossier().resolve("assets"); if (Files.isDirectory(u)) joindre(z, u, vus, refuses); // l'univers d'abord : il l'emporte
            for (var f : ModList.get().getModFiles()) {
                var l = f.getMods().stream().filter(m -> !Etranger.commun(m.getModId())).toList(); if (l.isEmpty()) continue; var r = f.getFile().findResource("assets"); if (!Files.isDirectory(r)) continue;
                if (l.stream().noneMatch(m -> permission(m, oui))) { Etranger.LOG.warn("Images de « {} » gardées ici (licence : {}). Si tu as le droit de les partager avec tes visiteurs, écris {} dans config/nexus-partage.txt", l.getFirst().getModId(), f.getLicense(), l.getFirst().getModId()); continue; } joindre(z, r, vus, refuses);
            }
        }
        Description.compte.put("fichiers", vus.size()); if (refuses[0] > 0) Description.compte.put("fichiers qui ne voyagent pas", refuses[0]); return o.toByteArray();
    }
    private static void joindre(ZipOutputStream z, Path r, Set<String> vus, int[] refuses) throws IOException {
        try (var st = Files.walk(r)) {
            for (var p : st.filter(Files::isRegularFile).sorted(Comparator.comparing(Path::toString)).toList()) {
                var n = "assets/" + r.relativize(p).toString().replace('\\', '/'); if (n.contains("/lang/") && !n.endsWith("/en_us.json") && !n.endsWith("/fr_fr.json") || n.startsWith("assets/minecraft/") && !n.startsWith("assets/minecraft/atlases/")) continue;
                if (!permis(n)) { refuses[0]++; continue; } if (!vus.add(n)) continue; if (n.contains("/creatures/") && n.endsWith(".json")) try { new Allure(Files.readAllBytes(p)); } catch (RuntimeException x) { Etranger.LOG.error("{} : {}", n, x.getMessage()); } var e = new ZipEntry(n); e.setTime(0); z.putNextEntry(e); Files.copy(p, z); z.closeEntry(); // sans date : le même contenu garde la même empreinte
            }
        }
    }

    // --- quelqu'un arrive -----------------------------------------------------------------------------------------------
    /** true : une étape de plus pour lui. Un jeu trop vieux pour recevoir des pions s'arrête ici, avec une phrase. */
    public static ConfigurationTask etape(ServerConfigurationPacketListenerImpl l) {
        if (!utile || l.getConnection().isMemoryConnection()) return null; if (l.hasChannel(Etranger.Annonce.T)) return new Tache(l);
        l.disconnect(Component.literal("Cet univers demande Nexus " + nexus.Nexus.version() + " ou plus : mets ton modpack à jour, il n'y a rien d'autre à installer")); return null;
    }
    private record Tache(ServerConfigurationPacketListenerImpl qui) implements ConfigurationTask {
        static final Type TYPE = new Type(Etranger.id("pions"));
        @Override public void start(Consumer<Packet<?>> envoi) { Etranger.SANS.add(qui.getConnection()); ATTENTE.put(qui.getConnection(), qui); qui.send(new Etranger.Annonce(hf, fiche.length, hp, paquet.length, mods)); }
        @Override public Type type() { return TYPE; }
    }
    static void voeux(Etranger.Voeux v, IPayloadContext c) {
        var q = ATTENTE.get(c.connection()); if (q == null) return; if (v.complet()) Etranger.SANS.remove(c.connection());
        if (v.pret()) { ATTENTE.remove(c.connection()); q.finishCurrentTask(Tache.TYPE); return; } if (v.fiche()) morceaux(q, false, fiche); if (v.paquet()) morceaux(q, true, paquet);
    }
    private static void morceaux(ServerConfigurationPacketListenerImpl q, boolean p, byte[] b) { for (int i = 0; i < b.length; i += Etranger.MORCEAU) q.send(new Etranger.Morceau(p, i, Arrays.copyOfRange(b, i, Math.min(b.length, i + Etranger.MORCEAU)))); }
    private Accueil() {}
}
