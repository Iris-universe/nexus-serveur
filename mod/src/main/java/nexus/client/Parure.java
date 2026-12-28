package nexus.client;

import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.security.MessageDigest;
import java.util.*;
import java.util.zip.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.model.*;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.*;
import net.minecraft.server.packs.repository.*;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.client.event.ModelEvent;
import net.neoforged.neoforge.event.AddPackFindersEvent;
import nexus.Habits;

/**
 * Les blocs, objets et créatures qu'un addon Bedrock ajoute (docs/BEDROCK.md) : la passerelle les a déjà traduits en modèles ordinaires, on ne garde que ça. Des formes et des images, dans leur espace de noms à eux,
 * comptées et pesées : ni shader, ni police, ni texte, ni son, et rien de ce qui habille le jeu. Il faut recharger les images du jeu une fois par monde : le joueur le demande (/bedrock habits).
 */
public final class Parure {
    private static final org.slf4j.Logger JOURNAL = com.mojang.logging.LogUtils.getLogger(); private static final Path DOSSIER = Path.of("nexus", "bedrock-habits"), ACTUEL = DOSSIER.resolve("actuel.txt"); public static final String CLE = "nexus:modele", ESPACE = Habits.ESPACE;
   
    private static Map<ResourceLocation, BakedModel> modeles = Map.of(); private static String porte; private static volatile boolean recharge;

    /** Ce que la passerelle a préparé, filtré, ajouté à `la`. Elle est sur cette machine, et nulle part ailleurs. */
    static void prendre(String adresse, SortedMap<String, byte[]> la) throws IOException {
        URI u; try { u = new URI(adresse); } catch (URISyntaxException e) { throw new IOException("adresse illisible"); } if (!"http".equals(u.getScheme()) || !"127.0.0.1".equals(u.getHost())) throw new IOException("ce n'est pas la passerelle");
        URLConnection c = u.toURL().openConnection(Proxy.NO_PROXY); c.setConnectTimeout(3000); c.setReadTimeout(60_000); if (c instanceof HttpURLConnection h) h.setInstanceFollowRedirects(false);
        try (InputStream i = c.getInputStream()) { Habits.lire(i, la); }
    }
    /** Le jeu les porte-t-il ? Sinon il recharge ses images, et on attend. À appeler sur le fil du dessin jusqu'à true. */
    static boolean porter(SortedMap<String, byte[]> m) {
        if (recharge) return false; if (m.isEmpty()) return true; String e = empreinte(m); if (e.equals(porte)) return true;
        try {
            Files.createDirectories(DOSSIER); Path f = DOSSIER.resolve(e + ".zip"), t = DOSSIER.resolve(e + ".tmp");
            if (!Files.exists(f)) { try (ZipOutputStream z = new ZipOutputStream(Files.newOutputStream(t))) { z.setLevel(1); mettre(z, "pack.mcmeta", "{\"pack\":{\"pack_format\":34,\"description\":\"Monde Bedrock\"}}".getBytes(StandardCharsets.UTF_8)); for (var x : m.entrySet()) mettre(z, x.getKey(), x.getValue()); } Files.move(t, f, StandardCopyOption.REPLACE_EXISTING); }
            Files.writeString(ACTUEL, e); porte = e; recharge = true; Minecraft mc = Minecraft.getInstance(); mc.getResourcePackRepository().reload(); long t0 = System.currentTimeMillis();
            mc.reloadResourcePacks().whenComplete((v, x) -> { recharge = false; JOURNAL.info("Blocs et créatures de ce monde Bedrock : {} fichiers, {} modèles, images du jeu rechargées en {} ms", m.size(), modeles.size(), System.currentTimeMillis() - t0); }); return false;
        } catch (IOException x) { JOURNAL.warn("Habits Bedrock : {}", x.toString()); m.clear(); return true; }
    }
    private static void mettre(ZipOutputStream z, String n, byte[] b) throws IOException { ZipEntry e = new ZipEntry(n); e.setTime(0); z.putNextEntry(e); z.write(b); z.closeEntry(); }
    private static String empreinte(SortedMap<String, byte[]> m) { try { MessageDigest d = MessageDigest.getInstance("SHA-256"); for (var x : m.entrySet()) { d.update(x.getKey().getBytes(StandardCharsets.UTF_8)); d.update((byte) 0); d.update(MessageDigest.getInstance("SHA-256").digest(x.getValue())); } return HexFormat.of().formatHex(d.digest(), 0, 12); } catch (java.security.NoSuchAlgorithmException e) { throw new IllegalStateException(e); } }

    private static Path fichier() { try { if (porte == null) { String e = Files.isRegularFile(ACTUEL) ? Files.readString(ACTUEL).strip() : ""; porte = e.matches("[0-9a-f]{24}") && Files.isRegularFile(DOSSIER.resolve(e + ".zip")) ? e : ""; menage(); } } catch (IOException e) { porte = ""; } return porte.isEmpty() ? null : DOSSIER.resolve(porte + ".zip"); }
    /** Au lancement, rien n'est ouvert : les habits des autres mondes s'en vont. */
    private static void menage() throws IOException { if (Files.isDirectory(DOSSIER)) try (var s = Files.list(DOSSIER)) { for (Path p : s.filter(p -> p.getFileName().toString().matches("[0-9a-f]{24}\\.(zip|tmp)") && !p.getFileName().toString().equals(porte + ".zip")).toList()) Files.deleteIfExists(p); } }

    /** Un objet qui montre un de ces modèles : son nom voyage dans ses données. */
    public static BakedModel modele(ItemStack s) { if (modeles.isEmpty() || s.isEmpty()) return null; var d = s.get(DataComponents.CUSTOM_DATA); if (d == null || !d.contains(CLE)) return null; ResourceLocation r = ResourceLocation.tryBuild(ESPACE, d.getUnsafe().getString(CLE)); return r == null ? null : modeles.get(r); }

    static void brancher(IEventBus bus) {
        bus.addListener((AddPackFindersEvent e) -> { if (e.getPackType() != PackType.CLIENT_RESOURCES) return; e.addRepositorySource(c -> { Path f = fichier(); if (f == null || !Files.isRegularFile(f)) return;
            var lieu = new PackLocationInfo("nexus_bedrock", Component.literal("Monde Bedrock"), PackSource.BUILT_IN, Optional.empty()); var meta = new Pack.Metadata(Component.literal("Les blocs et créatures d'un monde Bedrock"), PackCompatibility.COMPATIBLE, net.minecraft.world.flag.FeatureFlagSet.of(), List.of(), false);
            c.accept(new Pack(lieu, new FilePackResources.FileResourcesSupplier(f), meta, new PackSelectionConfig(true, Pack.Position.TOP, false))); }); });
        bus.addListener((ModelEvent.RegisterAdditional e) -> { for (ResourceLocation r : Minecraft.getInstance().getResourceManager().listResources("models", r -> r.getNamespace().equals(ESPACE) && r.getPath().endsWith(".json")).keySet()) e.register(ModelResourceLocation.standalone(r.withPath(p -> p.substring(7, p.length() - 5)))); });
        bus.addListener((ModelEvent.BakingCompleted e) -> { Map<ResourceLocation, BakedModel> m = new HashMap<>(); e.getModels().forEach((k, v) -> { if (k.id().getNamespace().equals(ESPACE)) m.put(k.id(), v); }); modeles = m; });
    }
    private Parure() {}
}
