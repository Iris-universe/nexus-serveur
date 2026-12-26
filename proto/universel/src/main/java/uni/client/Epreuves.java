package uni.client;

import io.netty.buffer.Unpooled;
import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.zip.*;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import uni.*;

/** -Duni.epreuves=true : ce qu'un serveur malveillant pourrait envoyer, donné aux vrais lecteurs du jeu. Chaque ligne dit refusé (et pourquoi), ou ce qui passe. */
class Epreuves {
    interface Essai { Object faire() throws Exception; }
    static byte[] zip(Object... l) throws IOException { var o = new ByteArrayOutputStream(); try (var z = new ZipOutputStream(o)) { for (int i = 0; i < l.length; i += 2) { z.putNextEntry(new ZipEntry((String) l[i])); z.write((byte[]) l[i + 1]); } } return o.toByteArray(); }
    static byte[] png(int l, int h) { var b = java.nio.ByteBuffer.allocate(64); b.put(new byte[]{ (byte) 0x89, 'P', 'N', 'G', 13, 10, 26, 10, 0, 0, 0, 13, 'I', 'H', 'D', 'R' }).putInt(l).putInt(h); return b.array(); }
    static void un(String n, Essai e) {
        long t = System.nanoTime(); String r; var x = Executors.newSingleThreadExecutor(q -> { var h = new Thread(q); h.setDaemon(true); return h; });
        try { r = "PASSE : " + x.submit(e::faire).get(20, TimeUnit.SECONDS); } catch (ExecutionException z) { r = "refusé : " + z.getCause(); } catch (TimeoutException z) { r = "GÈLE plus de 20 s"; } catch (InterruptedException z) { r = "?"; } x.shutdownNow();
        Universel.LOG.info("EPREUVE {} -> {} ({} ms)", n, r.substring(0, Math.min(160, r.length())), (System.nanoTime() - t) / 1_000_000);
    }
    static Object ouvre(byte[] z) throws Exception { var p = new Paquet(z); return p.f.keySet() + " refus " + p.refus; }
    static Object fiche(java.util.function.Consumer<FriendlyByteBuf> f) { var b = new FriendlyByteBuf(Unpooled.buffer()); f.accept(b); var r = new byte[b.readableBytes()]; b.readBytes(r); int av = BuiltInRegistries.BLOCK.size() + BuiltInRegistries.SOUND_EVENT.size(); try { Pions.lire(r); return "lue"; } finally { Pions.retirer(); if (av != BuiltInRegistries.BLOCK.size() + BuiltInRegistries.SOUND_EVENT.size()) Universel.LOG.info("EPREUVE   (des noms restent après refus : {})", BuiltInRegistries.SOUND_EVENT.size()); } }
    static void debut() {
        var avant = compter(); var vide = "{}".getBytes();
        un("chemin qui remonte", () -> ouvre(zip("assets/x/textures/../../../options.txt.png", png(16, 16)))); un("chemin absolu", () -> ouvre(zip("/etc/passwd", vide))); un("chemin Windows", () -> ouvre(zip("assets\\x\\textures\\a.png", png(16, 16))));
        un("une classe Java", () -> ouvre(zip("assets/x/models/Mechant.class", vide))); un("un shader", () -> ouvre(zip("assets/x/shaders/core/a.fsh", vide))); un("remplacer une image du jeu", () -> ouvre(zip("assets/minecraft/textures/gui/title.png", png(16, 16))));
        un("image de 60000 x 60000", () -> ouvre(zip("assets/x/textures/a.png", png(60000, 60000)))); un("80 images de 4096 x 4096", () -> { var l = new ArrayList<Object>(); for (int i = 0; i < 80; i++) { l.add("assets/x/textures/a" + i + ".png"); l.add(png(4096, 4096)); } return ouvre(zip(l.toArray())); });
        un("fausse image", () -> ouvre(zip("assets/x/textures/a.png", "MZ exe".getBytes()))); un("texte imbriqué 100000 fois", () -> ouvre(zip("assets/x/models/a.json", "[".repeat(100000).getBytes())));
        un("bombe : 1 Go de zéros", () -> { var o = new ByteArrayOutputStream(); try (var z = new ZipOutputStream(o)) { z.putNextEntry(new ZipEntry("assets/x/models/a.json")); var b = new byte[1 << 20]; for (int i = 0; i < 1024; i++) z.write(b); } return ouvre(o.toByteArray()); });
        un("bombe dans la fiche", () -> { var o = new ByteArrayOutputStream(); try (var z = new DeflaterOutputStream(o)) { var b = new byte[1 << 20]; for (int i = 0; i < 512; i++) z.write(b); } return Client.gonfler(o.toByteArray(), 64 << 20).length; });
        un("100000 fichiers", () -> { var o = new ByteArrayOutputStream(); try (var z = new ZipOutputStream(o)) { for (int i = 0; i < 100000; i++) { z.putNextEntry(new ZipEntry("assets/x/models/" + i + ".json")); z.write(vide); } } return ouvre(o.toByteArray()); });
        var s = ResourceLocation.fromNamespaceAndPath("mechant", "a");
        un("fiche : 2 milliards de sons", () -> fiche(b -> b.writeVarInt(Integer.MAX_VALUE))); un("fiche : nombre négatif", () -> fiche(b -> b.writeVarInt(-5))); un("fiche : remplacer minecraft:stone", () -> fiche(b -> { b.writeVarInt(1); b.writeResourceLocation(ResourceLocation.withDefaultNamespace("block.stone.break")); b.writeResourceLocation(s); }));
        un("fiche : coupée au milieu", () -> fiche(b -> { b.writeVarInt(3); b.writeResourceLocation(s); b.writeResourceLocation(s); }));
        un("maille : 1 milliard de points", () -> { var b = new FriendlyByteBuf(Unpooled.buffer()); b.writeVarInt(0); b.writeVarInt(1_000_000_000); return Maille.lire(b).n; }); un("maille : image hors liste", () -> { var b = new FriendlyByteBuf(Unpooled.buffer()); b.writeVarInt(1); b.writeResourceLocation(s); b.writeBoolean(false); b.writeVarInt(4); b.writeVarInt(9); b.writeBytes(new byte[200]); return Maille.lire(b).n; });
        un("1000 dessins de 4 Mo d'affilée", () -> { var o = new ByteArrayOutputStream(); try (var z = new DeflaterOutputStream(o)) { z.write(new byte[4 << 20]); } int n = 0; try { for (; n < 1000; n++) Rendu.ouvrir(o.toByteArray(), 4 << 20); } catch (IOException e) { throw new IOException(e.getMessage() + ", après " + n); } return n; });
        Releve.relire(net.minecraft.client.Minecraft.getInstance().gameDirectory.toPath().resolve("releves"));
        Universel.LOG.info("EPREUVE fichiers du jeu avant {} après {}", avant, compter());
    }
    static long compter() { try (var w = Files.walk(net.minecraft.client.Minecraft.getInstance().gameDirectory.toPath())) { return w.filter(p -> !p.toString().contains("logs")).count(); } catch (IOException e) { return -1; } }
}
