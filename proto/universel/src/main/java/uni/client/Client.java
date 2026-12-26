package uni.client;

import java.io.*;
import java.nio.file.*;
import java.security.MessageDigest;
import java.util.*;
import java.util.zip.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.MenuScreens;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.renderer.entity.EntityRenderers;
import net.minecraft.core.registries.*;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.*;
import net.minecraft.server.packs.*;
import net.minecraft.server.packs.repository.*;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.*;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.client.event.*;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.AddPackFindersEvent;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import net.neoforged.neoforge.registries.DeferredRegister;
import uni.*;

/** Chez le joueur : recevoir, vérifier, garder en cache, montrer. */
public class Client implements Universel.Jeu {
    static final long CACHE_MAX = 1L << 30;
    static byte[] hf, hp, tf, tp; static int rf, rp; static IPayloadContext suite; static Paquet pack; static byte[] montre; static long debut;

    public static void debut(IEventBus bus) {
        Universel.jeu = new Client();
        var onglets = DeferredRegister.create(Registries.CREATIVE_MODE_TAB, "universel");
        onglets.register("univers", () -> CreativeModeTab.builder().title(Component.literal("Univers")).icon(() -> new ItemStack(Items.ENDER_EYE)).displayItems((p, o) -> { for (var k : Pions.piles) { var i = BuiltInRegistries.ITEM.get(k); if (i != Items.AIR) o.accept(i); } }).build()); onglets.register(bus);
        bus.addListener(AddPackFindersEvent.class, e -> { if (e.getPackType() == PackType.CLIENT_RESOURCES) e.addRepositorySource(c -> { if (pack != null) {
            var loc = new PackLocationInfo("universel", Component.literal("Univers"), PackSource.SERVER, Optional.empty()); var p = pack;
            c.accept(new Pack(loc, new Pack.ResourcesSupplier() { public PackResources openPrimary(PackLocationInfo l) { return p; } public PackResources openFull(PackLocationInfo l, Pack.Metadata m) { return p; } }, new Pack.Metadata(Component.literal("Univers"), PackCompatibility.COMPATIBLE, net.minecraft.world.flag.FeatureFlagSet.of(), List.of(), false), new PackSelectionConfig(true, Pack.Position.BOTTOM, true)));
        } }); });
        NeoForge.EVENT_BUS.addListener(ClientPlayerNetworkEvent.LoggingOut.class, e -> { if (Universel.pions && e.getPlayer() != null) partir(); });
        Rendu.debut(bus); Jumeau.debut();
        if (Boolean.getBoolean("uni.epreuves")) bus.addListener(net.neoforged.fml.event.lifecycle.FMLLoadCompleteEvent.class, e -> e.enqueueWork(Epreuves::debut));
    }
    static Path cache() { return Minecraft.getInstance().gameDirectory.toPath().resolve("universel-cache"); }
    static byte[] sha(byte[] b) { try { return MessageDigest.getInstance("SHA-256").digest(b); } catch (Exception e) { throw new RuntimeException(e); } }
    /** Le nom du fichier est l'empreinte calculée ici : le serveur ne choisit jamais un chemin. */
    static byte[] lire(byte[] h, int t) { try { var f = cache().resolve(HexFormat.of().formatHex(h)); if (!Files.isRegularFile(f) || Files.size(f) != t) return null; var b = Files.readAllBytes(f); return Arrays.equals(sha(b), h) ? b : null; } catch (IOException e) { return null; } }
    static void ecrire(byte[] b) {
        try { Files.createDirectories(cache()); var f = cache().resolve(HexFormat.of().formatHex(sha(b))); var tmp = Files.createTempFile(cache(), "t", ".tmp"); Files.write(tmp, b); Files.move(tmp, f, StandardCopyOption.REPLACE_EXISTING);
            var l = new ArrayList<Path>(); long s = 0; try (var d = Files.newDirectoryStream(cache())) { for (var p : d) { l.add(p); s += Files.size(p); } } l.sort(Comparator.comparingLong(p -> p.toFile().lastModified())); for (var p : l) { if (s <= CACHE_MAX || p.equals(f)) break; s -= Files.size(p); Files.delete(p); }
        } catch (IOException e) { Universel.LOG.warn("cache : {}", e.toString()); }
    }

    public void annonce(Universel.Annonce a, IPayloadContext c) {
        debut = System.nanoTime(); if (a.fiche().length != 32 || a.paquet().length != 32 || a.tailleFiche() < 0 || a.tailleFiche() > Universel.FICHE_MAX || a.taillePaquet() < 0 || a.taillePaquet() > Universel.PAQUET_MAX) { c.disconnect(Component.literal("Univers refusé : trop gros")); return; }
        hf = a.fiche(); hp = a.paquet(); suite = c; tf = lire(hf, a.tailleFiche()); tp = lire(hp, a.taillePaquet()); boolean f = tf == null, p = tp == null; if (f) { tf = new byte[a.tailleFiche()]; rf = 0; } if (p) { tp = new byte[a.taillePaquet()]; rp = 0; }
        Universel.LOG.info("MESURE annonce : fiche {} o {}, paquet {} o {}", tf.length, f ? "à recevoir" : "en cache", tp.length, p ? "à recevoir" : "en cache");
        if (f || p) { c.reply(new Universel.Voeux(f, p, false)); if (!f) rf = tf.length; if (!p) rp = tp.length; } else fini();
    }
    public void morceau(Universel.Morceau m, IPayloadContext c) {
        var t = m.paquet() ? tp : tf; int r = m.paquet() ? rp : rf; if (t == null || m.debut() != r || m.octets().length > t.length - r) { c.disconnect(Component.literal("Univers refusé : morceau de travers")); return; }
        System.arraycopy(m.octets(), 0, t, r, m.octets().length); if (m.paquet()) rp += m.octets().length; else rf += m.octets().length;
        if (rf == tf.length && rp == tp.length) { if (!Arrays.equals(sha(tf), hf) || !Arrays.equals(sha(tp), hp)) { c.disconnect(Component.literal("Univers refusé : empreinte fausse")); return; } ecrire(tf); ecrire(tp); fini(); }
    }
    static byte[] gonfler(byte[] b, int max) throws IOException { try (var i = new InflaterInputStream(new ByteArrayInputStream(b))) { var r = i.readNBytes(max + 1); if (r.length > max) throw new IOException("trop gros une fois ouvert"); return r; } }

    static void fini() {
        var c = suite; long t0 = System.nanoTime(); byte[] f = tf, p = tp; tf = tp = null;
        java.util.concurrent.CompletableFuture.supplyAsync(() -> { try { return Map.entry(gonfler(f, 64 << 20), new Paquet(p)); } catch (Exception e) { throw new java.util.concurrent.CompletionException(e); } }).thenAcceptAsync(e -> {
            var mc = Minecraft.getInstance(); long t1 = System.nanoTime();
            if (Universel.pions) { Pions.retirer(); nettoyer(); }
            Universel.pions = true; Pions.lire(e.getKey()); long t2 = System.nanoTime(); brancher();
            Universel.LOG.info("MESURE transfert {} ms, contrôle {} ms, pions {} ms : {}", (t0 - debut) / 1000000, (t1 - t0) / 1000000, (t2 - t1) / 1000000, Pions.compte);
            if (Arrays.equals(hp, montre)) { c.reply(new Universel.Voeux(false, false, true)); return; }
            pack = e.getValue(); montre = hp; mc.reloadResourcePacks().thenRunAsync(() -> { Universel.LOG.info("MESURE images et modèles chargés en {} ms", (System.nanoTime() - t2) / 1000000); voir(); c.reply(new Universel.Voeux(false, false, true)); }, mc);
        }, Minecraft.getInstance()).exceptionally(t -> { Universel.LOG.error("univers refusé", t); Minecraft.getInstance().execute(() -> { Universel.pions = false; Pions.retirer(); nettoyer(); c.disconnect(Component.literal("Univers refusé : " + (t.getCause() == null ? t : t.getCause()).getMessage())); }); return null; });
    }
    /** Le compte exact de ce qui se dessinera sans le code du mod. */
    static void voir() {
        var mc = Minecraft.getInstance(); var mm = mc.getModelManager(); int bon = 0, manque = 0, anime = 0, rien = 0, ob = 0, om = 0, ospe = 0; var r = net.minecraft.util.RandomSource.create(1); var noms = new ArrayList<String>(); var sans = new ArrayList<String>();
        for (var b : BuiltInRegistries.BLOCK) { if (!(b instanceof Pions.BlocPion)) continue; var s = b.defaultBlockState(); var n = BuiltInRegistries.BLOCK.getKey(b).toString(); if (s.getRenderShape() == net.minecraft.world.level.block.RenderShape.ENTITYBLOCK_ANIMATED) { anime++; sans.add(n); continue; } if (s.isAir() || !s.getFluidState().isEmpty() || s.getRenderShape() == net.minecraft.world.level.block.RenderShape.INVISIBLE) { rien++; continue; }
            var m = mm.getBlockModelShaper().getBlockModel(s); if (m == mm.getMissingModel()) { manque++; noms.add(n); continue; } int q = 0; for (var d : net.minecraft.core.Direction.values()) q += m.getQuads(s, d, r).size(); q += m.getQuads(s, null, r).size(); if (q == 0) { anime++; sans.add(n); } else bon++; }
        for (var i : BuiltInRegistries.ITEM) { if (Universel.connu(BuiltInRegistries.ITEM.getKey(i))) continue; var m = mc.getItemRenderer().getItemModelShaper().getItemModel(i); if (m == mm.getMissingModel()) om++; else if (m.isCustomRenderer()) ospe++; else ob++; }
        Universel.LOG.info("MESURE vu : blocs dessinés {}, modèle manquant {} {}, dessinés par du code (jumeau) {} {}, sans dessin voulu {} ; objets dessinés {}, manquants {}, par du code {}", bon, manque, noms.subList(0, Math.min(6, noms.size())), anime, sans.subList(0, Math.min(8, sans.size())), rien, ob, om, ospe);
    }
    @SuppressWarnings({"unchecked", "rawtypes"})
    static void brancher() {
        for (var t : Pions.menus) MenuScreens.SCREENS.put(t, (MenuScreens.ScreenConstructor) (MenuScreens.ScreenConstructor<Pions.MenuPion, Ecran>) Ecran::new);
        for (var t : Pions.creatures) EntityRenderers.PROVIDERS.put(t, (net.minecraft.client.renderer.entity.EntityRendererProvider) x -> new Rendu(x));
        for (var t : Pions.particules) Minecraft.getInstance().particleEngine.register((net.minecraft.core.particles.SimpleParticleType) t, net.minecraft.client.particle.FlameParticle.Provider::new);
        var formes = Minecraft.getInstance().getItemRenderer().getItemModelShaper(); var ob = Pions.poses.get(BuiltInRegistries.ITEM); if (ob != null) for (var k : ob) formes.register(BuiltInRegistries.ITEM.get(k.location()), net.minecraft.client.resources.model.ModelResourceLocation.inventory(k.location()));
        Fluides.brancher();
    }
    static void nettoyer() { Pions.menus.forEach(MenuScreens.SCREENS::remove); Pions.creatures.forEach(EntityRenderers.PROVIDERS::remove); }
    static void partir() {
        Minecraft.getInstance().tell(() -> { if (Minecraft.getInstance().level != null) return; Universel.pions = false; Pions.retirer(); nettoyer(); net.neoforged.neoforge.registries.RegistryManager.revertToFrozen(); pack = null; montre = null; Pions.piles.clear(); Universel.LOG.info("MESURE pions retirés"); Minecraft.getInstance().reloadResourcePacks(); });
    }
    public void cases(Universel.Cases m) { var p = Minecraft.getInstance().player; if (p != null && p.containerMenu instanceof Pions.MenuPion x && x.containerId == m.menu()) { x.cases(m.x(), m.y()); if (Minecraft.getInstance().screen instanceof Ecran e) e.placer(); } }
    public void relever(net.minecraft.network.FriendlyByteBuf b) { Fluides.relever(b); }
    public void rendu(net.minecraft.network.FriendlyByteBuf b) { Fluides.lire(b); }
    public void vue(Vue.Donnees d) { Rendu.recevoir(d); }
}
