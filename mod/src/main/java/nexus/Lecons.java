package nexus;

import com.mojang.logging.LogUtils;
import io.netty.buffer.ByteBuf;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.zip.*;
import net.minecraft.network.codec.*;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.PacketDistributor;

/** Les scènes de l'univers d'ici (lecons/ID.json, et celles des univers inclus), dites au joueur à l'entrée. Celles du mod sont dans ses images : assets/nexus/lecons. */
public final class Lecons {
    /** Au plus : tant de scènes, et tant d'octets une fois serrées, pour qu'une entrée reste instantanée. */
    static final int MAX = 200, SERRE_MAX = 16384, TOUT_MAX = 400_000, PAR_ENVOI = 32;
    /** Le nom complet (univers:scene) et le fichier, serré. */ public record Serree(String id, byte[] corps) { static final StreamCodec<ByteBuf, Serree> C = StreamCodec.composite(ByteBufCodecs.stringUtf8(128), Serree::id, ByteBufCodecs.byteArray(SERRE_MAX), Serree::corps, Serree::new); }
    /** debut : les précédentes ne valent plus. */
    public record Vues(boolean debut, List<Serree> liste) implements CustomPacketPayload {
        static final Type<Vues> T = Reseau.type("lecons"); static final StreamCodec<ByteBuf, Vues> C = StreamCodec.composite(ByteBufCodecs.BOOL, Vues::debut, Serree.C.apply(ByteBufCodecs.list(PAR_ENVOI)), Vues::liste, Vues::new); @Override public Type<Vues> type() { return T; }
    }
    private static volatile List<Serree> ici = List.of();

    /** Une scène ratée ne ferme pas un serveur : elle manque, et le journal dit pourquoi. */
    static void lire(Path d, String univers, List<Serree> l) {
        if (!Files.isDirectory(d)) return; try (var s = Files.list(d)) {
            for (Path p : s.filter(x -> x.toString().endsWith(".json")).sorted().toList()) { String n = p.getFileName().toString().replaceFirst("\\.json$", ""); try { if (Files.size(p) > 4L * Lecon.POIDS_MAX) throw new IllegalStateException("trop gros"); String b = Files.readString(p); Lecon.lire(n, b); l.add(new Serree(univers + ":" + n, serrer(b))); } catch (IOException | IllegalStateException e) { LogUtils.getLogger().warn("Scène {}:{} laissée de côté : {}", univers, n, e.getMessage()); } }
        } catch (IOException e) { throw new UncheckedIOException(e); }
    }
    static void poser(List<Serree> l) { List<Serree> r = new ArrayList<>(); int n = 0; for (Serree s : l) { if (r.size() >= MAX || (n += s.corps.length) > TOUT_MAX) { LogUtils.getLogger().warn("Trop de scènes : {} sur {} gardées", r.size(), l.size()); break; } r.add(s); } ici = List.copyOf(r); }
    static void envoyer(ServerPlayer j) { if (!j.connection.hasChannel(Vues.T)) return; for (int i = 0; i == 0 || i < ici.size(); i += PAR_ENVOI) PacketDistributor.sendToPlayer(j, new Vues(i == 0, ici.subList(i, Math.min(ici.size(), i + PAR_ENVOI)))); }

    static byte[] serrer(String s) { var o = new ByteArrayOutputStream(); try (var g = new GZIPOutputStream(o)) { g.write(s.getBytes(StandardCharsets.UTF_8)); } catch (IOException e) { throw new UncheckedIOException(e); } if (o.size() > SERRE_MAX) throw new IllegalStateException("trop gros une fois serré"); return o.toByteArray(); }
    /** Jamais plus que ce qu'une scène a le droit de peser, quoi que dise le paquet. */
    public static String ouvrir(byte[] b) { try (var g = new GZIPInputStream(new ByteArrayInputStream(b))) { byte[] r = g.readNBytes(Lecon.POIDS_MAX * 4 + 1); if (r.length > Lecon.POIDS_MAX * 4) throw new IllegalStateException("trop gros"); return new String(r, StandardCharsets.UTF_8); } catch (IOException e) { throw new IllegalStateException("illisible"); } }
    private Lecons() {}
}
