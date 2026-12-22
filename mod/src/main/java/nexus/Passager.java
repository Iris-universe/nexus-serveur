package nexus;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.nbt.*;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.common.ClientboundTransferPacket;
import net.minecraft.server.*;
import net.minecraft.server.level.*;
import net.minecraft.world.Container;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.portal.DimensionTransition;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;

/**
 * Un joueur passe sur une autre machine avec son sac : inventaire, coffre de l'Ender, expérience, vie, faim, effets.
 * Le sac n'est qu'à un seul endroit à la fois. Il voyage par le journal de Voyage, puis le jeu du joueur se reconnecte tout seul là-bas.
 *   ailleurs/JOUEUR   « porte|numéro|univers » ou « sac|numéro|univers » : ce monde n'a plus son sac, c'est l'autre qui l'a
 *   rendus/N          un sac repris par un autre serveur, gardé pour redonner la même réponse si elle s'est perdue
 * Il revient sans passer par une porte ? Son sac est redemandé, et rejoint ce qu'il a ramassé entre-temps.
 */
final class Passager {
    private static final org.slf4j.Logger JOURNAL = com.mojang.logging.LogUtils.getLogger();
    private static final List<String> SAC = List.of("Inventory", "EnderItems", "SelectedItemSlot", "XpLevel", "XpP", "XpTotal", "Health", "foodLevel", "foodSaturationLevel", "foodExhaustionLevel", "active_effects");
    /** Un sac arrivé, qui attend son joueur : joueur → numéro. */
    private static final Map<UUID, String> ATTENDUS = new ConcurrentHashMap<>();
    private static final Set<UUID> RAPPELS = ConcurrentHashMap.newKeySet();
    private static MinecraftServer serveur; private static Path dossier;

    static void demarrer(MinecraftServer s, Path d) throws IOException { serveur = s; dossier = d; ATTENDUS.clear(); RAPPELS.clear(); for (String k : List.of("ailleurs", "rendus")) Files.createDirectories(d.resolve(k)); }
    static boolean joueur(CompoundTag t) { return t.getString("genre").equals("joueur"); }
    /** Ce que la sauvegarde d'ici garde de lui date peut-être d'avant son départ : on note lequel, pour le jeter à son retour. */
    static void perimer(CompoundTag t) throws IOException { String[] o = ou(t.getUUID("joueur")); if (o != null) t.putString("perime", o[1]); }
    private static void jeter(ServerPlayer j, String depart) { if (depart.isEmpty() || note(j).getString("nexus_parti").equals(depart)) return; vider(j); note(j).putString("nexus_parti", depart); }
    static void attendre(CompoundTag t) { ATTENDUS.put(t.getUUID("joueur"), t.getString("numero")); }
    private static Path ailleurs(UUID u) { return dossier.resolve("ailleurs/" + u); }
    private static String[] ou(UUID u) throws IOException { Path p = ailleurs(u); return Files.exists(p) ? Files.readString(p).split("\\|", 3) : null; }
    /** Survit aussi à la mort du joueur. Sauvé avec son inventaire : on sait si un sac a déjà été pris ou donné. */
    private static CompoundTag note(Player j) { CompoundTag t = j.getPersistentData(); if (!t.contains(Player.PERSISTED_NBT_TAG)) t.put(Player.PERSISTED_NBT_TAG, new CompoundTag()); return t.getCompound(Player.PERSISTED_NBT_TAG); }
    private static void dire(ServerPlayer j, String s) { j.displayClientMessage(Component.literal(s).withColor(0xB7A6FF), true); }
    private static void vider(ServerPlayer j) { j.getInventory().clearContent(); j.getEnderChestInventory().clearContent(); j.setExperienceLevels(0); j.setExperiencePoints(0); j.totalExperience = 0; j.removeAllEffects(); }
    private static CompoundTag sac(CompoundTag t) { CompoundTag s = new CompoundTag(); for (String k : SAC) if (t.contains(k)) s.put(k, t.get(k).copy()); return s; }

    // --- partir par une porte -----------------------------------------------------------------------------------------
    static void partir(ServerPlayer j, Porte porte) {
        Voisins.Voisin v = Voisins.voisin(porte.vers().univers()); if (v == null || !v.joueurs) { dire(j, "Là-bas n'accueille pas encore de joueurs"); return; }
        if (!j.isAlive() || ATTENDUS.containsKey(j.getUUID()) || Files.exists(ailleurs(j.getUUID()))) { dire(j, "Ton sac n'est pas encore là"); return; }
        j.stopRiding(); j.ejectPassengers(); if (j.containerMenu != j.inventoryMenu) j.closeContainer(); CompoundTag tout = new CompoundTag(); j.saveWithoutId(tout);
        try {
            CompoundTag t = passeport(j.getUUID(), j.getScoreboardName(), sac(tout), UUID.randomUUID().toString()); String n = t.getString("numero");
            t.putString("sorte", porte.sorte()); t.putString("de", Acces.nom(j.level())); t.put("vers", Adresse.CODEC.encodeStart(NbtOps.INSTANCE, porte.vers()).getOrThrow()); t.put("retour", Adresse.CODEC.encodeStart(NbtOps.INSTANCE, Adresse.ici(j.serverLevel(), Porte.devant(porte.position()))).getOrThrow());
            byte[] b = Voisins.octets(t); if (b.length > Voisins.CORPS_MAX) { dire(j, "Ton sac est trop chargé pour voyager"); return; }
            Path p = dossier.resolve("partis/" + n + ".nbt"); Voyage.ecrire(p, b); parti(t, porte.vers().univers());
            vider(j); note(j).putString("nexus_parti", n); serveur.getPlayerList().saveAll(); dire(j, "Vers " + v.nom + "…"); Voyage.envoyer(p, 0, false);
        } catch (IOException e) { JOURNAL.error("Passage impossible", e); }
    }
    static void parti(CompoundTag t, String univers) throws IOException { Path p = ailleurs(t.getUUID("joueur")); if (!Files.exists(p)) Voyage.ecrire(p, ("porte|" + t.getString("numero") + "|" + univers).getBytes(StandardCharsets.UTF_8)); }
    private static CompoundTag passeport(UUID u, String nom, CompoundTag sac, String numero) {
        CompoundTag t = new CompoundTag(), defs = new CompoundTag(); for (String k : List.of("Inventory", "EnderItems")) { ListTag l = sac.getList(k, Tag.TAG_COMPOUND); for (int i = 0; i < l.size(); i++) l.set(i, origine(l.getCompound(i))); }
        t.putInt("v", 1); t.putString("numero", numero); t.putString("genre", "joueur"); t.putString("id", "minecraft:player"); t.putString("nom", nom); t.putUUID("joueur", u); t.put("donnees", Voyage.emballer(sac, defs)); t.put("defs", defs); return t;
    }
    /** Un souvenir repart avec ses données d'origine. */
    private static CompoundTag origine(CompoundTag s) {
        CompoundTag c = s.getCompound("components"); if (!c.contains("nexus:origine")) return s; CompoundTag o = c.getCompound("nexus:origine").copy(); o.putInt("count", s.getInt("count")); o.putByte("Slot", s.getByte("Slot")); return o;
    }
    /** L'autre a le sac : le jeu du joueur s'y reconnecte. */
    static void accepte(CompoundTag t, String adresse) {
        serveur.execute(() -> {
            ServerPlayer j = serveur.getPlayerList().getPlayer(t.getUUID("joueur")); int i = adresse.lastIndexOf(':'); if (j == null) return;
            if (i < 1) { dire(j, "Là-bas n'a pas donné son adresse"); rappeler(j); return; }
            JOURNAL.info("{} passe chez {}", j.getScoreboardName(), adresse); j.connection.send(new ClientboundTransferPacket(adresse.substring(0, i), Integer.parseInt(adresse.substring(i + 1))));
        });
    }

    // --- arriver ------------------------------------------------------------------------------------------------------
    /** Le sac est dans le journal (arrives/N) : ce monde en devient le seul gardien. */
    static void garder(CompoundTag t) throws IOException { attendre(t); Files.deleteIfExists(ailleurs(t.getUUID("joueur"))); ServerPlayer j = serveur.getPlayerList().getPlayer(t.getUUID("joueur")); if (j != null) { if (t.getBoolean("rendu")) dire(j, t.getString("nom").isEmpty() ? "Ton sac est revenu" : "Tu restes ici, ton sac aussi"); ouvrir(j); } }
    static void oublier(CompoundTag t) throws IOException { Files.deleteIfExists(ailleurs(t.getUUID("joueur"))); }
    private static void ouvrir(ServerPlayer j) {
        String n = ATTENDUS.get(j.getUUID()); if (n == null) return; Path p = dossier.resolve("arrives/" + n + ".nbt");
        try {
            if (!note(j).getString("nexus_venu").equals(n)) {
                CompoundTag t = Voisins.lire(Files.readAllBytes(p)); boolean porte = !t.getBoolean("rendu") && !t.getBoolean("rappel"); jeter(j, t.getString("perime")); remplir(j, t.getCompound("donnees"), porte); note(j).putString("nexus_venu", n);
                if (porte) Adresse.CODEC.parse(NbtOps.INSTANCE, t.get("vers")).result().ifPresent(a -> serveur.tell(new TickTask(serveur.getTickCount() + 2, () -> placer(j, a))));
                serveur.getPlayerList().saveAll();
            }
            Files.writeString(dossier.resolve("arrives/" + n + ".ok"), ""); Files.deleteIfExists(p); ATTENDUS.remove(j.getUUID());
        } catch (IOException | RuntimeException e) { JOURNAL.error("Le sac de {} reste dans {}", j.getScoreboardName(), p, e); dire(j, "Ton sac est gardé, mais il ne s'ouvre pas"); }
    }
    private static void placer(ServerPlayer j, Adresse a) {
        ServerLevel l = serveur.getLevel(a.cle()); if (l == null || j.hasDisconnected()) return; Vec3 v = Porte.arrivee(l, a), pas = Vec3.directionFromRotation(0, j.getYRot()).scale(.9);
        if (Porte.libre(l, v.add(pas))) v = v.add(pas); // devant le double, pas dedans
       
        if (l == j.level()) j.teleportTo(l, v.x, v.y, v.z, j.getYRot(), j.getXRot()); else Acces.passer(j, new DimensionTransition(l, v, Vec3.ZERO, j.getYRot(), j.getXRot(), DimensionTransition.DO_NOTHING)); j.setPortalCooldown(40);
    }
    /** Le sac prend sa place ; ce que le joueur avait déjà sur lui est rangé autour, ou posé par terre. */
    private static void remplir(ServerPlayer j, CompoundTag s, boolean etat) {
        // tout lire d'abord : si quelque chose casse, rien n'a bougé
        Map<Integer, ItemStack> inv = new TreeMap<>(), ender = new TreeMap<>(); lire(j, s.getList("Inventory", Tag.TAG_COMPOUND), inv); lire(j, s.getList("EnderItems", Tag.TAG_COMPOUND), ender); List<MobEffectInstance> effets = new ArrayList<>(); for (Tag x : s.getList("active_effects", Tag.TAG_COMPOUND)) { var f = MobEffectInstance.load((CompoundTag) x); if (f != null) effets.add(f); }
        var I = j.getInventory(); List<ItemStack> avant = new ArrayList<>(); prendre(I, avant); prendre(j.getEnderChestInventory(), avant); int xp = j.totalExperience;
        inv.forEach((k, x) -> { int c = k < 36 ? k : k >= 100 && k < 104 ? k - 64 : k == 150 ? 40 : -1; if (c >= 0) I.setItem(c, x); else avant.add(x); }); ender.forEach((k, x) -> { if (k < j.getEnderChestInventory().getContainerSize()) j.getEnderChestInventory().setItem(k, x); else avant.add(x); });
        j.setExperienceLevels(s.getInt("XpLevel")); j.experienceProgress = Math.clamp(s.getFloat("XpP"), 0f, 1f); j.totalExperience = s.getInt("XpTotal"); if (xp > 0) j.giveExperiencePoints(xp);
        if (etat) { I.selected = Math.clamp(s.getInt("SelectedItemSlot"), 0, 8); j.connection.send(new net.minecraft.network.protocol.game.ClientboundSetCarriedItemPacket(I.selected)); effets.forEach(j::addEffect); if (s.getFloat("Health") > 0) j.setHealth(s.getFloat("Health")); j.getFoodData().readAdditionalSaveData(s); }
        for (ItemStack x : avant) Registre.donner(j, x); j.inventoryMenu.broadcastFullState();
    }
    private static void prendre(Container c, List<ItemStack> l) { for (int i = 0; i < c.getContainerSize(); i++) { ItemStack s = c.removeItemNoUpdate(i); if (!s.isEmpty()) l.add(s); } }
    private static void lire(ServerPlayer j, ListTag l, Map<Integer, ItemStack> m) {
        for (Tag x : l) { CompoundTag c = ((CompoundTag) x).copy(); int k = c.getByte("Slot") & 255; c.remove("Slot"); ItemStack s = Voyage.objet(j.serverLevel(), c, c.getString("id"), nom(c)); if (!s.isEmpty()) m.put(m.containsKey(k) ? 256 + m.size() : k, s); }
    }
    private static String nom(CompoundTag c) { String i = c.getCompound("components").getString("nexus:piece"); return i.isEmpty() ? c.getString("id") : i; }

    // --- revenir sans passer par une porte --------------------------------------------------------------------------------
    static void brancher(IEventBus jeu) {
        jeu.addListener((PlayerEvent.PlayerLoggedInEvent e) -> { if (e.getEntity() instanceof ServerPlayer j && dossier != null) entrer(j); });
        jeu.addListener((PlayerEvent.PlayerLoggedOutEvent e) -> RAPPELS.remove(e.getEntity().getUUID()));
    }
    private static void entrer(ServerPlayer j) {
        try {
            String[] o = ou(j.getUUID());
            // « sac » jamais donné (arrêt au mauvais moment) : il est resté ici
            if (o != null && o[0].equals("sac") && !Files.exists(dossier.resolve("rendus/" + o[1] + ".nbt"))) { Files.delete(ailleurs(j.getUUID())); o = null; }
            // le monde a été coupé avant de noter le départ : ce qu'il a sur lui est une copie, l'original voyage
            if (o != null) { jeter(j, o[1]); serveur.getPlayerList().saveAll(); }
            if (ATTENDUS.containsKey(j.getUUID())) ouvrir(j); else if (o != null) rappeler(j);
        } catch (IOException e) { JOURNAL.error("Sac de {}", j.getScoreboardName(), e); }
    }
    private static void rappeler(ServerPlayer j) { if (RAPPELS.add(j.getUUID())) redemander(j.getUUID(), j.getScoreboardName(), 0); }
    private static void redemander(UUID u, String nom, int essai) {
        Voisins.plusTard(() -> {
            if (!RAPPELS.contains(u)) return; String non = "";
            try {
                String[] o = ou(u); if (o == null) { RAPPELS.remove(u); return; } Voisins.Voisin v = Voisins.voisin(o[2]); non = v == null ? o[2] : v.nom;
                if (v != null && !Files.exists(dossier.resolve("partis/" + o[1] + ".nbt"))) {
                    // toujours le même numéro pour la même absence : une réponse perdue se redemande sans risque
                    String n = UUID.nameUUIDFromBytes((o[1] + u).getBytes(StandardCharsets.UTF_8)).toString(); CompoundTag q = new CompoundTag(); q.putUUID("joueur", u); q.putString("nom", nom); q.putString("numero", n); var r = Voisins.demander(v, "/sac", Voisins.octets(q));
                    if (r.code() == 200) { CompoundTag t = Voisins.lire(Base64.getDecoder().decode(r.texte())); t.putBoolean("rappel", true); if (serveur.submit(() -> { try { return Voyage.arriver(t, v.id); } catch (IOException e) { throw new java.util.concurrent.CompletionException(e); } }).get().code() == 200) { RAPPELS.remove(u); return; } }
                    else if (r.code() == 410 && Voisins.voisin(r.texte()) != null) Voyage.ecrire(ailleurs(u), ("porte|" + o[1] + "|" + r.texte()).getBytes(StandardCharsets.UTF_8));
                }
            } catch (Exception e) { JOURNAL.info("Sac de {} pas encore rendu : {}", nom, e.toString()); }
            String ou = non; if (essai > 0) serveur.execute(() -> { ServerPlayer j = serveur.getPlayerList().getPlayer(u); if (j != null) dire(j, "Ton sac est encore dans « " + ou + " », il arrive dès que possible"); });
            redemander(u, nom, essai + 1);
        }, essai == 0 ? 0 : Math.min(15, 1 + essai));
    }
    /** Un autre serveur redemande le sac d'un joueur qui est chez lui. */
    static Voisins.Reponse rendre(String de, byte[] b) throws Exception {
        CompoundTag q = Voisins.lire(b); UUID u = q.getUUID("joueur"); String n = UUID.fromString(q.getString("numero")).toString();
        return serveur.submit(() -> { try {
            Path r = dossier.resolve("rendus/" + n + ".nbt"); if (Files.exists(r)) return new Voisins.Reponse(200, texte(Files.readAllBytes(r)));
            if (serveur.getPlayerList().getPlayer(u) != null) return new Voisins.Reponse(409, "il est là");
            String[] o = ou(u); String a = ATTENDUS.get(u); CompoundTag sac;
            if (a != null) sac = Voisins.lire(Files.readAllBytes(dossier.resolve("arrives/" + a + ".nbt"))).getCompound("donnees");
            else if (o != null && !o[1].equals(n)) return new Voisins.Reponse(410, o[2]);
            else { Path f = serveur.getWorldPath(LevelResource.PLAYER_DATA_DIR).resolve(u + ".dat"); sac = Files.exists(f) ? sac(NbtIo.readCompressed(f, NbtAccounter.unlimitedHeap())) : new CompoundTag(); }
            byte[] x = Voisins.octets(passeport(u, q.getString("nom"), sac, n)); if (x.length * 4L / 3 > Voisins.CORPS_MAX) return new Voisins.Reponse(413, "sac trop chargé");
            // d'abord « il n'est plus ici », puis le sac : entre les deux, il est encore ici (entrer le voit)
            Voyage.ecrire(ailleurs(u), ("sac|" + n + "|" + de).getBytes(StandardCharsets.UTF_8)); Voyage.ecrire(r, x);
            if (a != null) { ATTENDUS.remove(u); Files.writeString(dossier.resolve("arrives/" + a + ".ok"), ""); Files.deleteIfExists(dossier.resolve("arrives/" + a + ".nbt")); }
            return new Voisins.Reponse(200, texte(x));
        } catch (IOException e) { throw new java.util.concurrent.CompletionException(e); } }).get(10, java.util.concurrent.TimeUnit.SECONDS);
    }
    private static String texte(byte[] b) { return Base64.getEncoder().encodeToString(b); }
    private Passager() {}
}
