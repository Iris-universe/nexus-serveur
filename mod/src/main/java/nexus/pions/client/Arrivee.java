package nexus.pions.client;

import java.io.IOException;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.*;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.Level;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.client.event.*;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import nexus.pions.*;

/** Chez le joueur : recevoir ce qu'un univers a de plus, vérifier, garder en cache, montrer. Tout se passe pendant l'approche d'une porte, avant d'y être. */
public final class Arrivee implements Etranger.Jeu {
    private static final long CACHE_MAX = 1L << 30; private static final int FICHE_OUVERTE = 64 << 20;
    private static final class Attente { byte[] hf, hp, tf, tp; int rf, rp; IPayloadContext suite; boolean complet; long debut = System.nanoTime(); }
    private static final Map<Connection, Attente> ATTENTES = new WeakHashMap<>(); /** Les univers vus depuis le menu, le plus récent à la fin. */ static final Map<String, Lot> LOTS = new LinkedHashMap<>();

    public static void brancher(IEventBus bus, IEventBus jeu) {
        Etranger.jeu = new Arrivee(); Images.brancher(bus); Betes.brancher(bus, jeu); Decors.brancher(jeu);
        jeu.addListener((ClientTickEvent.Post e) -> ranger());
        if (Boolean.getBoolean("nexus.epreuves")) bus.addListener((net.neoforged.fml.event.lifecycle.FMLLoadCompleteEvent e) -> e.enqueueWork(Epreuves::debut));
    }
    /** Au menu, plus personne ne se sert des pions : ils partent. */
    private static void ranger() {
        Minecraft mc = Minecraft.getInstance(); if (LOTS.isEmpty() || mc.level != null || mc.getOverlay() != null || !(mc.screen instanceof net.minecraft.client.gui.screens.TitleScreen || mc.screen instanceof net.minecraft.client.gui.screens.multiplayer.JoinMultiplayerScreen)) return; if (mc.hasSingleplayerServer() || nexus.Seuil.derriere != null) return; synchronized (ATTENTES) { for (var c : ATTENTES.keySet()) if (c != null && c.isConnected()) return; ATTENTES.clear(); }
        List<Lot> l = List.copyOf(LOTS.values()); LOTS.clear(); Betes.retirer(l); Images.retirer(l); Pions.retirer(l); Table.utile = false; Etranger.LOG.info("Pions de {} univers retirés", l.size());
    }

    // --- le cache : le nom du fichier est l'empreinte calculée ici, un serveur ne choisit jamais un chemin
    private static Path cache() { return Minecraft.getInstance().gameDirectory.toPath().resolve("nexus/univers-vus"); }
    private static byte[] lire(byte[] h, int t) { try { var f = cache().resolve(HexFormat.of().formatHex(h)); if (!Files.isRegularFile(f) || Files.size(f) != t) return null; var b = Files.readAllBytes(f); if (!Arrays.equals(Accueil.sha(b), h)) return null; Files.setLastModifiedTime(f, java.nio.file.attribute.FileTime.fromMillis(System.currentTimeMillis())); return b; } catch (IOException e) { return null; } }
    private static synchronized void ecrire(byte[] b) {
        try { Files.createDirectories(cache()); var f = cache().resolve(HexFormat.of().formatHex(Accueil.sha(b))); var tmp = Files.createTempFile(cache(), "t", ".tmp"); Files.write(tmp, b); Files.move(tmp, f, StandardCopyOption.REPLACE_EXISTING);
            var l = new ArrayList<Path>(); long s = 0; try (var d = Files.newDirectoryStream(cache())) { for (var p : d) { l.add(p); s += Files.size(p); } } l.sort(Comparator.comparingLong(p -> p.toFile().lastModified())); for (var p : l) { if (s <= CACHE_MAX) break; if (p.equals(f)) continue; s -= Files.size(p); Files.delete(p); }
        } catch (IOException e) { Etranger.LOG.warn("cache : {}", e.toString()); }
    }

    // --- recevoir
    private static void refuser(IPayloadContext c, String m) { Etranger.LOG.warn("Univers refusé : {}", m); c.disconnect(Component.literal("Univers refusé : " + m)); }
    @Override public void annonce(Etranger.Annonce a, IPayloadContext c) {
        if (a.fiche().length != 32 || a.paquet().length != 32 || a.tailleFiche() < 0 || a.tailleFiche() > Etranger.FICHE_MAX || a.taillePaquet() < 0 || a.taillePaquet() > Etranger.PAQUET_MAX) { refuser(c, "trop gros"); return; }
        Attente t = new Attente(); t.hf = a.fiche(); t.hp = a.paquet(); t.suite = c; t.complet = a.mods().stream().allMatch(ModList.get()::isLoaded); synchronized (ATTENTES) { ATTENTES.put(c.connection(), t); }
        if (LOTS.containsKey(cle(t))) { fini(t, null); return; } t.tf = lire(t.hf, a.tailleFiche()); t.tp = lire(t.hp, a.taillePaquet()); boolean f = t.tf == null, p = t.tp == null; if (f) t.tf = new byte[a.tailleFiche()]; else t.rf = t.tf.length; if (p) t.tp = new byte[a.taillePaquet()]; else t.rp = t.tp.length;
        if (f || p) c.reply(new Etranger.Voeux(f, p, false, false)); else ouvrir(t);
    }
    @Override public void morceau(Etranger.Morceau m, IPayloadContext c) {
        Attente t; synchronized (ATTENTES) { t = ATTENTES.get(c.connection()); } if (t == null || t.tf == null) { refuser(c, "morceau de trop"); return; } var b = m.paquet() ? t.tp : t.tf; int r = m.paquet() ? t.rp : t.rf; if (m.debut() != r || m.octets().length > b.length - r) { refuser(c, "morceau de travers"); return; }
        System.arraycopy(m.octets(), 0, b, r, m.octets().length); if (m.paquet()) t.rp += m.octets().length; else t.rf += m.octets().length;
        if (t.rf == t.tf.length && t.rp == t.tp.length) { if (!Arrays.equals(Accueil.sha(t.tf), t.hf) || !Arrays.equals(Accueil.sha(t.tp), t.hp)) { refuser(c, "empreinte fausse"); return; } byte[] f = t.tf, p = t.tp; CompletableFuture.runAsync(() -> { ecrire(f); ecrire(p); }); ouvrir(t); }
    }
    private static String cle(Attente t) { return HexFormat.of().formatHex(t.hf) + HexFormat.of().formatHex(t.hp); }
    private record Ouvert(byte[] fiche, Paquet paquet, Images.Pretes images) {}
    private static void ouvrir(Attente t) {
        byte[] f = t.tf, p = t.tp; t.tf = t.tp = null; Minecraft mc = Minecraft.getInstance(); int mip = Images.mip(); var pc = nexus.client.aisance.Aisance.profil(); long reste = Math.max(pc.pixels * 250_000L, pc.pixels * 1_000_000L - Images.points());   // les univers déjà visités gardent leur place jusqu'au menu : le suivant se contente du reste
        CompletableFuture.supplyAsync(() -> { try { var q = new Paquet(p); q.alleger(pc.image, reste); return new Ouvert(Accueil.gonfler(f, FICHE_OUVERTE), q, Images.preparer(q, mip)); } catch (Exception e) { throw new CompletionException(e); } }).whenCompleteAsync((o, e) -> { if (e != null) refuser(t.suite, String.valueOf((e.getCause() == null ? e : e.getCause()).getMessage())); else fini(t, o); }, mc);
    }
    /** Sur le fil du dessin. */
    private static void fini(Attente t, Ouvert o) {
        String k = cle(t); Lot l = LOTS.remove(k); long a = System.nanoTime();
        if (l == null) { try { l = Pions.lire(o.fiche, k); } catch (RuntimeException e) { Etranger.LOG.error("Description refusée", e); refuser(t.suite, String.valueOf(e.getMessage())); return; }
            Betes.poser(l, o.paquet); Images.poser(l, o.paquet, o.images); Etranger.LOG.info("Univers prêt : reçu et ouvert en {} ms, posé en {} ms, {}", (a - t.debut) / 1_000_000, (System.nanoTime() - a) / 1_000_000, l.compte); }
        LOTS.put(k, l); Table.lot(t.suite.connection(), l); Lot m = l; Runnable suite = () -> t.suite.reply(new Etranger.Voeux(false, false, true, t.complet)); if (Images.recharge() != null) Images.recharge().thenRunAsync(suite, Minecraft.getInstance()); else suite.run();
    }

    // --- le reste
    @Override public void cases(Etranger.Cases m) { var p = Minecraft.getInstance().player; if (p != null && p.containerMenu instanceof Pions.MenuPion x && x.containerId == m.menu()) { x.cases(m.x(), m.y()); if (Minecraft.getInstance().screen instanceof Ecran e) e.placer(); } }
    @Override public void etats(Etranger.Etats e) { Betes.dire(e); }
    @Override public void decor(Etranger.Decor d, Connection c) { Decors.recevoir(d); }
    @Override public void relever(FriendlyByteBuf b) { Teintes.relever(b); }
    @Override public void regles(Etranger.ReglesVues r, Connection c) { Lot l = Table.lot(c); if (l == null) return; try { l.regles = Regles.relire(r.json()); Images.poussieres(l); } catch (RuntimeException e) { Etranger.LOG.warn("Règles refusées : {}", e.getMessage()); } }
    @Override public Regles regles(Level l) { if (!(l instanceof ClientLevel c) || c.connection == null) return Regles.VIDE; return de(c.connection.getConnection()); }
    public static Regles de(Connection c) { if (c == null) return Regles.VIDE; if (c.isMemoryConnection()) return Regles.ici(); Lot l = Table.lot(c); return l == null ? Regles.VIDE : l.regles; }
    @Override public List<net.minecraft.world.item.Item> objets() { Lot l = ici(); if (l == null) { var c = Minecraft.getInstance().getConnection(); return c != null && !c.getConnection().isMemoryConnection() ? List.of() : null; } return l.piles.stream().map(k -> l.get(BuiltInRegistries.ITEM, k)).filter(Objects::nonNull).toList(); }
    /** Les pions du monde où l'on est. */
    public static Lot ici() { var c = Minecraft.getInstance().getConnection(); return c == null ? null : Table.lot(c.getConnection()); }
}
