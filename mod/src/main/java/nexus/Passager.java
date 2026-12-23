package nexus;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.nbt.*;
import net.minecraft.network.chat.Component;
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
    /** Son sac s'écrit sur le disque ; entre deux mondes, et où il a traversé ; né au bon endroit ; le propriétaire d'un monde solo qui en est déjà sorti. */
    private static final Set<UUID> PARTENT = ConcurrentHashMap.newKeySet(), PLACES = ConcurrentHashMap.newKeySet(), SORTIS = ConcurrentHashMap.newKeySet(); private static final Map<UUID, Vec3> ENTRE = new ConcurrentHashMap<>();
    /** Un seul fil pour le disque : dans l'ordre, et jamais sur le fil du serveur. */
    private static final java.util.concurrent.ExecutorService DISQUE = java.util.concurrent.Executors.newSingleThreadExecutor(x -> { Thread t = new Thread(x, "nexus-sacs"); t.setDaemon(true); return t; });
    private static MinecraftServer serveur; private static Path dossier;

    static void demarrer(MinecraftServer s, Path d) throws IOException { serveur = s; dossier = d; ATTENDUS.clear(); RAPPELS.clear(); PARTENT.clear(); PLACES.clear(); SORTIS.clear(); ENTRE.clear(); for (String k : List.of("ailleurs", "rendus")) Files.createDirectories(d.resolve(k)); }
    static boolean joueur(CompoundTag t) { return t.getString("genre").equals("joueur"); }
    /** Ce que la sauvegarde d'ici garde de lui date peut-être d'avant son départ : on note lequel, pour le jeter à son retour. */
    static void perimer(CompoundTag t) throws IOException { String[] o = ou(t.getUUID("joueur")); if (o != null) t.putString("perime", o[1]); }
    private static void jeter(ServerPlayer j, String depart) { note(j).remove("nexus_depart"); if (depart.isEmpty() || note(j).getString("nexus_parti").equals(depart)) return; vider(j); note(j).putString("nexus_parti", depart); }
    static void attendre(CompoundTag t) { ATTENDUS.put(t.getUUID("joueur"), t.getString("numero")); }
    private static Path ailleurs(UUID u) { return dossier.resolve("ailleurs/" + u); }
    private static String[] ou(UUID u) throws IOException { Path p = ailleurs(u); return Files.exists(p) ? Files.readString(p).split("\\|", 3) : null; }
    /** Survit aussi à la mort du joueur. Sauvé avec son inventaire : on sait si un sac a déjà été pris ou donné. */
    private static CompoundTag note(Player j) { CompoundTag t = j.getPersistentData(); if (!t.contains(Player.PERSISTED_NBT_TAG)) t.put(Player.PERSISTED_NBT_TAG, new CompoundTag()); return t.getCompound(Player.PERSISTED_NBT_TAG); }
    private static void dire(ServerPlayer j, String s) { j.displayClientMessage(Component.literal(s).withColor(0xB7A6FF), true); }
    private static void vider(ServerPlayer j) { j.getInventory().clearContent(); j.getEnderChestInventory().clearContent(); j.setExperienceLevels(0); j.setExperiencePoints(0); j.totalExperience = 0; j.removeAllEffects(); }
    private static CompoundTag sac(CompoundTag t) { CompoundTag s = new CompoundTag(); for (String k : SAC) if (t.contains(k)) s.put(k, t.get(k).copy()); return s; }

    // --- ce qui permet de rentrer chez soi ----------------------------------------------------------------------------
    /** Le numéro du retour se déduit de celui du départ : le même des deux côtés, et on ne peut pas le deviner sans l'avoir vu passer. */
    private static String retour(String depart, UUID u) { return UUID.nameUUIDFromBytes((depart + u).getBytes(StandardCharsets.UTF_8)).toString(); }
    /** univers → numéro du dernier sac arrivé de là */
    private static CompoundTag venus(CompoundTag note) { if (!note.contains("nexus_venus")) note.put("nexus_venus", new CompoundTag()); return note.getCompound("nexus_venus"); }
    /** La note d'un joueur absent, telle que le monde l'a sauvée. */
    private static CompoundTag gardee(UUID u) throws IOException { Path f = serveur.getWorldPath(LevelResource.PLAYER_DATA_DIR).resolve(u + ".dat"); return Files.exists(f) ? NbtIo.readCompressed(f, NbtAccounter.unlimitedHeap()).getCompound("NeoForgeData").getCompound(Player.PERSISTED_NBT_TAG) : new CompoundTag(); }
    static boolean dehors(CompoundTag t) throws IOException { return ou(t.getUUID("joueur")) != null; }
    /** Un invité s'en va d'un monde solo : ce monde peut s'éteindre pour longtemps, alors son sac rentre tout de suite chez lui. */
    private static Thread ramener(ServerPlayer j) {
        try {
            UUID u = j.getUUID(); String de = note(j).getString("nexus_de"), n = venus(note(j)).getString(de); Voisins.Voisin v = Voisins.voisin(de);
            if (n.isEmpty() || v == null || v.dims == null || serveur.isSingleplayerOwner(j.getGameProfile()) || ATTENDUS.containsKey(u) || Files.exists(ailleurs(u))) return null;
            CompoundTag tout = new CompoundTag(); j.saveWithoutId(tout); if (!j.isAlive()) tout.remove("Health"); String x = retour(n, u); CompoundTag p = passeport(u, j.getScoreboardName(), sac(tout), x); Origine.sceller(p, v); byte[] b = Voisins.octets(p); if (b.length * 4L / 3 > Voisins.CORPS_MAX) return null;
            Voyage.ecrire(ailleurs(u), ("sac|" + x + "|" + de).getBytes(StandardCharsets.UTF_8)); Voyage.ecrire(dossier.resolve("rendus/" + x + ".nbt"), b); vider(j); note(j).putString("nexus_parti", x);
            // pas de réponse : son univers le redemandera (/sac), le même numéro ne compte qu'une fois
            return Thread.ofVirtual().start(() -> { for (int i = 0; i < 3; i++) try { var r = Voisins.demander(v, "/rends", b); JOURNAL.info("Sac de {} rentré dans {} : {}", j.getScoreboardName(), de, r.texte()); return; } catch (Exception e) { JOURNAL.info("Sac de {} pas encore rentré : {}", j.getScoreboardName(), e.toString()); try { Thread.sleep(1500); } catch (InterruptedException y) { return; } } });
        } catch (IOException e) { JOURNAL.error("Sac de {}", j.getScoreboardName(), e); return null; }
    }
    /** Le sac d'un joueur parti d'ici revient sans lui. */
    static Voisins.Reponse revient(Voisins.Voisin v, byte[] b) throws Exception {
        CompoundTag t = Voisins.lire(b); UUID u = t.getUUID("joueur"); if (!joueur(t)) return new Voisins.Reponse(409, "pas un sac"); String n = UUID.fromString(t.getString("numero")).toString(); for (String k : List.of("rendu", "perime")) t.remove(k); t.putBoolean("rappel", true); Origine.verifier(t, v);
        return serveur.submit(() -> { try {
            boolean la = Files.exists(dossier.resolve("arrives/" + n + ".nbt")) || Files.exists(dossier.resolve("arrives/" + n + ".ok")); String[] o = ou(u);
            if (!la && (o == null || !o[0].equals("porte") || !o[2].equals(v.id) || !retour(o[1], u).equals(n) || Files.exists(dossier.resolve("partis/" + o[1] + ".nbt")))) return new Voisins.Reponse(409, "on ne l'attend pas"); return Voyage.arriver(t, v.id);
        } catch (IOException e) { throw new java.util.concurrent.CompletionException(e); } }).get(10, java.util.concurrent.TimeUnit.SECONDS);
    }
    /** Ce monde solo se ferme : les invités rentrent, avec leurs affaires. Six secondes au plus. */
    static void fermer(MinecraftServer s) { if (dossier != null && !s.isDedicatedServer()) dehors(s, j -> !s.isSingleplayerOwner(j.getGameProfile()) && !note(j).getString("nexus_de").isEmpty(), "Ce monde s'est fermé. Ton sac est rentré chez toi"); }
    /** Hors du fil du serveur : ceux de cet univers rentrent chez eux. */
    static void renvoyer(String univers) { List<Thread> l = new ArrayList<>(); try { serveur.submit(() -> l.addAll(sortir(serveur, j -> note(j).getString("nexus_de").equals(univers), "Cet univers s'est fermé au tien"))).get(10, java.util.concurrent.TimeUnit.SECONDS); } catch (Exception e) { JOURNAL.warn("Renvoyer {}", univers, e); } finir(l); }
    private static void dehors(MinecraftServer s, java.util.function.Predicate<ServerPlayer> qui, String mot) { finir(sortir(s, qui, mot)); }
    private static List<Thread> sortir(MinecraftServer s, java.util.function.Predicate<ServerPlayer> qui, String mot) {
        List<Thread> l = new ArrayList<>(); for (ServerPlayer j : List.copyOf(s.getPlayerList().getPlayers())) if (qui.test(j)) { Thread t = ramener(j); if (t != null) l.add(t); s.getPlayerList().saveAll(); j.connection.disconnect(Component.literal(mot)); } return l;
    }
    private static void finir(List<Thread> l) { long fin = System.currentTimeMillis() + 6000; for (Thread t : l) try { t.join(Math.max(1, fin - System.currentTimeMillis())); } catch (InterruptedException e) { return; } }

    // --- la copie de secours : un univers perdu pour toujours ne garde pas ton sac pour toujours ------------------------
    private static Path copies(UUID u) { return dossier.resolve("copies/" + u); }
    private static void copier(UUID u, byte[] b) throws IOException { Files.createDirectories(copies(u)); Voyage.ecrire(copies(u).resolve(System.currentTimeMillis() + ".nbt"), b); var l = gardees(u); for (int i = 5; i < l.size(); i++) Files.deleteIfExists(l.get(i)); }
    /** Les plus récentes d'abord. */
    private static List<Path> gardees(UUID u) throws IOException { if (!Files.isDirectory(copies(u))) return List.of(); try (var s = Files.list(copies(u))) { return s.filter(p -> p.toString().endsWith(".nbt")).sorted(Comparator.reverseOrder()).toList(); } }
    static String secours(ServerPlayer j) {
        try { var l = gardees(j.getUUID()); String[] o = ou(j.getUUID()); StringBuilder s = new StringBuilder(o == null ? "Son sac est ici." : "Son sac est dans « " + o[2] + " »."); int n = 0;
            for (Path p : l) { CompoundTag t = Voisins.lire(Files.readAllBytes(p)); s.append("\n").append(++n).append(" · ").append(new java.text.SimpleDateFormat("dd/MM HH:mm").format(new Date(Long.parseLong(p.getFileName().toString().replace(".nbt", ""))))).append(" · vers ").append(t.getCompound("vers").getString("univers")).append(" · ").append(t.getCompound("donnees").getList("Inventory", Tag.TAG_COMPOUND).size()).append(" piles"); }
            return s.append(l.isEmpty() ? "\nAucune copie." : "").toString();
        } catch (IOException | RuntimeException e) { return "Copies illisibles : " + e.getMessage(); }
    }
    /** null = rendu. Seulement si le vrai est encore dehors : il ne reviendra plus, il n'y en aura donc pas deux ici. */
    static String restaurer(ServerPlayer j, int numero) {
        try {
            UUID u = j.getUUID(); var l = gardees(u); if (numero < 1 || numero > l.size()) return "Pas de copie n° " + numero; if (ou(u) == null || ATTENDUS.containsKey(u)) return "Son sac est déjà ici";
            CompoundTag t = Voisins.lire(Files.readAllBytes(l.get(numero - 1))); if (Files.exists(dossier.resolve("partis/" + ou(u)[1] + ".nbt"))) return "Son sac est en route : attends qu'il arrive"; Origine.defaire(t, "/copie"); String non = Voyage.adopter(t); if (non != null) return non;
            Files.deleteIfExists(ailleurs(u)); RAPPELS.remove(u); remplir(j, t.getCompound("donnees"), false); serveur.getPlayerList().saveAll(); JOURNAL.info("Copie du sac rendue à {}", j.getScoreboardName()); return null;
        } catch (IOException | RuntimeException e) { JOURNAL.error("Copie du sac", e); return "Copie illisible"; }
    }

    // --- partir par une porte -----------------------------------------------------------------------------------------
    static void partir(ServerPlayer j, Porte porte) {
        Voisins.Voisin v = Voisins.voisin(porte.vers().univers()); if (v == null || !v.joueurs) { dire(j, "Là-bas n'accueille pas encore de joueurs"); return; }
        if (!j.isAlive() || ATTENDUS.containsKey(j.getUUID()) || Files.exists(ailleurs(j.getUUID()))) { dire(j, "Ton sac n'est pas encore là"); return; }
        if (PARTENT.contains(j.getUUID())) return; long t0 = System.nanoTime(); UUID u = j.getUUID(); String nom = j.getScoreboardName();
        j.stopRiding(); j.ejectPassengers(); if (j.containerMenu != j.inventoryMenu) j.closeContainer(); CompoundTag tout = new CompoundTag(); j.saveWithoutId(tout); Vec3 o = porte.ecart(j);
        CompoundTag t = passeport(u, nom, sac(tout), UUID.randomUUID().toString()); String n = t.getString("numero");
        t.putString("sorte", porte.sorte()); t.putString("de", Acces.nom(j.level())); t.put("vers", Adresse.CODEC.encodeStart(NbtOps.INSTANCE, porte.vers()).getOrThrow()); t.put("retour", Adresse.CODEC.encodeStart(NbtOps.INSTANCE, Adresse.ici(j.serverLevel(), Porte.devant(porte.position()))).getOrThrow());
        t.putDouble("ox", o.x); t.putDouble("oy", o.y); t.putDouble("oz", o.z); t.putFloat("yaw", j.getYRot()); t.putFloat("pitch", j.getXRot());
        // le sac quitte ses mains maintenant, le disque suit à côté. D'ici là, sa note le garde : une panne le lui rend, une seule fois (entrer)
        note(j).put("nexus_depart", t.copy()); note(j).put("nexus_seuil", t.get("retour").copy()); vider(j); PARTENT.add(u); Vec3 la = porte.decor(j); ENTRE.put(u, la != null ? la : j.position()); long t1 = System.nanoTime();
        DISQUE.execute(() -> {
            String non = null; Path p = dossier.resolve("partis/" + n + ".nbt");
            try { Origine.sceller(t, v); byte[] b = Voisins.octets(t); if (b.length > Voisins.CORPS_MAX) non = "Ton sac est trop chargé pour voyager"; else { copier(u, b); Voyage.ecrire(p, b); parti(t, porte.vers().univers()); } } catch (IOException | RuntimeException e) { JOURNAL.error("Passage impossible", e); non = "Passage impossible"; }
            if (non == null || Files.exists(p)) { long t2 = System.nanoTime(); Voyage.envoyer(p, 0, false); JOURNAL.info("Départ de {} : {} ms sur le fil du serveur, {} ms de disque à côté", nom, (t1 - t0) / 1_000_000, (t2 - t1) / 1_000_000); non = null; }
            String x = non; serveur.execute(() -> { PARTENT.remove(u); ServerPlayer k = serveur.getPlayerList().getPlayer(u); if (k == null) return; if (x == null) { note(k).remove("nexus_depart"); note(k).putString("nexus_parti", n); } else { try { Origine.defaire(t, "/reste"); } catch (IOException | RuntimeException e) { JOURNAL.warn("Cachets", e); } reprendre(k); dire(k, x); } });
        });
    }
    /** Il n'est jamais parti : ce que sa note gardait redevient son sac. */
    private static void reprendre(ServerPlayer j) { CompoundTag t = note(j).getCompound("nexus_depart"); note(j).remove("nexus_depart"); if (!t.isEmpty()) remplir(j, t.getCompound("donnees"), false); rester(j); }
    /** Il était déjà dans le décor : il revient devant la porte. */
    private static void rester(ServerPlayer j) { ENTRE.remove(j.getUUID()); if (Miroir.cache(Acces.nom(j.level()))) Adresse.CODEC.parse(NbtOps.INSTANCE, note(j).getCompound("nexus_seuil")).result().ifPresent(a -> placer(j, a)); j.setDeltaMovement(net.minecraft.world.phys.Vec3.ZERO); j.hurtMarked = true; j.resetFallDistance(); }
    /** Son jeu n'a pas pu entrer là-bas. */
    static void rate(ServerPlayer j) { if (ENTRE.containsKey(j.getUUID())) { rester(j); try { if (ou(j.getUUID()) != null) rappeler(j); } catch (IOException e) { JOURNAL.error("Sac de {}", j.getScoreboardName(), e); } } }
    /** Avant qu'il n'entre dans un monde : sa vraie sauvegarde s'il en est sorti tout à l'heure (le jeu garde celle de l'ouverture), et sa place s'il vient d'une porte. */
    static Optional<CompoundTag> situer(net.minecraft.server.players.PlayerList l, ServerPlayer j, Optional<CompoundTag> o) {
        UUID u = j.getUUID(); if (dossier == null) return o; if (SORTIS.contains(u)) o = l.playerIo.load(j); String n = ATTENDUS.get(u);
        try {
            CompoundTag t = n == null || note(j).getString("nexus_venu").equals(n) ? new CompoundTag() : Voisins.lire(Files.readAllBytes(dossier.resolve("arrives/" + n + ".nbt"))); boolean porte = !t.isEmpty() && !t.getBoolean("rendu") && !t.getBoolean("rappel"), cache = o.isPresent() && Miroir.cache(o.get().getString("Dimension")); if (!porte && !cache) return o;
            Adresse a = Adresse.CODEC.parse(NbtOps.INSTANCE, porte ? t.get("vers") : note(j).getCompound("nexus_seuil")).result().orElse(null); ServerLevel w = a == null ? null : serveur.getLevel(a.cle()); if (w == null) { if (!cache) return o; w = serveur.overworld(); a = Adresse.ici(w, w.getSharedSpawnPos().getBottomCenter()); }
            Vec3 b = Porte.arrivee(w, a), v = b; if (porte && t.contains("ox")) { Vec3 d = new Vec3(t.getDouble("ox"), t.getDouble("oy"), t.getDouble("oz")); if (d.lengthSqr() < 144 && Porte.libre(w, b.add(d))) v = b.add(d); }
            float yaw = t.getFloat("yaw"), pitch = t.getFloat("pitch"); if (!porte || !Float.isFinite(yaw) || !Float.isFinite(pitch)) { yaw = j.getYRot(); pitch = 0; } j.moveTo(v.x, v.y, v.z, yaw, Math.clamp(pitch, -90, 90)); j.setDeltaMovement(Vec3.ZERO); if (porte) PLACES.add(u);
            CompoundTag r = o.map(CompoundTag::copy).orElseGet(CompoundTag::new); r.putString("Dimension", a.dimension()); r.remove("RootVehicle"); return Optional.of(r);
        } catch (IOException | RuntimeException e) { JOURNAL.error("Place de {}", j.getScoreboardName(), e); return o; }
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
            ServerPlayer j = serveur.getPlayerList().getPlayer(t.getUUID("joueur")); if (j == null) return; if (adresse.isEmpty()) { dire(j, "Là-bas n'a pas donné son adresse"); rate(j); return; }
            JOURNAL.info("{} passe chez {}", j.getScoreboardName(), adresse); Vec3 o = ENTRE.getOrDefault(j.getUUID(), j.position()); net.neoforged.neoforge.network.PacketDistributor.sendToPlayer(j, new Reseau.Partir(adresse, o.x, o.y, o.z));
        });
    }

    // --- arriver ------------------------------------------------------------------------------------------------------
    /** Le sac est dans le journal (arrives/N) : ce monde en devient le seul gardien. */
    static void garder(CompoundTag t) throws IOException { attendre(t); Files.deleteIfExists(ailleurs(t.getUUID("joueur"))); ServerPlayer j = serveur.getPlayerList().getPlayer(t.getUUID("joueur")); if (j != null) { if (t.getBoolean("rendu") || t.getBoolean("rappel")) rester(j); if (t.getBoolean("rendu")) dire(j, t.getString("nom").isEmpty() ? "Ton sac est revenu" : "Tu restes ici, ton sac aussi"); ouvrir(j); } }
    static void oublier(CompoundTag t) throws IOException { Files.deleteIfExists(ailleurs(t.getUUID("joueur"))); }
    private static void ouvrir(ServerPlayer j) {
        String n = ATTENDUS.get(j.getUUID()); if (n == null) return; Path p = dossier.resolve("arrives/" + n + ".nbt");
        try {
            if (!note(j).getString("nexus_venu").equals(n)) {
                CompoundTag t = Voisins.lire(Files.readAllBytes(p)); boolean porte = !t.getBoolean("rendu") && !t.getBoolean("rappel"); jeter(j, t.getString("perime")); remplir(j, t.getCompound("donnees"), porte); note(j).putString("nexus_venu", n);
                if (porte) { venus(note(j)).putString(t.getString("par"), n); if (t.getString("perime").isEmpty()) note(j).putString("nexus_de", t.getString("par")); }
                // l'autre nous l'a redonné après un retour raté : c'est ce numéro-là qu'il connaît, c'est par lui qu'il pourra le redemander
                else if (t.getBoolean("rappel") && venus(note(j)).contains(t.getString("par"))) venus(note(j)).putString(t.getString("par"), n);
                if (porte && PLACES.remove(j.getUUID())) j.setPortalCooldown(40); else if (porte) Adresse.CODEC.parse(NbtOps.INSTANCE, t.get("vers")).result().ifPresent(a -> serveur.tell(new TickTask(serveur.getTickCount() + 2, () -> placer(j, a))));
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
        jeu.addListener((PlayerEvent.PlayerLoggedOutEvent e) -> { UUID u = e.getEntity().getUUID(); RAPPELS.remove(u); ENTRE.remove(u); PLACES.remove(u); if (serveur != null && e.getEntity() instanceof ServerPlayer j && serveur.isSingleplayerOwner(j.getGameProfile())) SORTIS.add(u); if (e.getEntity() instanceof ServerPlayer j && dossier != null && !serveur.isDedicatedServer()) ramener(j); });
        // entre deux mondes, rien ne le touche
        jeu.addListener((net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent e) -> { if (e.getEntity() instanceof ServerPlayer j && ENTRE.containsKey(j.getUUID())) e.setCanceled(true); });
        jeu.addListener((net.neoforged.neoforge.event.server.ServerStoppingEvent e) -> fermer(e.getServer()));
    }
    private static void entrer(ServerPlayer j) {
        // par la liaison, on n'entre dans un monde solo que par une porte ; un serveur dédié garde aussi son adresse à lui
        if (!ATTENDUS.containsKey(j.getUUID()) && Multivers.ouvert() && (serveur.isDedicatedServer() ? !Multivers.accueil().equals("tous") && j.connection.getRemoteAddress() instanceof java.net.InetSocketAddress i && i.getAddress().isLoopbackAddress() : !serveur.isSingleplayerOwner(j.getGameProfile()))) { j.connection.disconnect(Component.literal("On entre dans cet univers par une porte")); return; }
        try {
            if (PARTENT.contains(j.getUUID())) { j.connection.disconnect(Component.literal("Ton sac est en train de partir : reviens dans un instant")); return; }
            String[] o = ou(j.getUUID());
            // coupé pendant qu'il partait, avant que rien ne soit écrit : il n'est jamais parti
            if (note(j).contains("nexus_depart")) { if (o == null && !ATTENDUS.containsKey(j.getUUID()) && !Files.exists(dossier.resolve("partis/" + note(j).getCompound("nexus_depart").getString("numero") + ".nbt"))) reprendre(j); else note(j).remove("nexus_depart"); }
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
                    String n = retour(o[1], u); CompoundTag q = new CompoundTag(); q.putUUID("joueur", u); q.putString("nom", nom); q.putString("numero", n); var r = Voisins.demander(v, "/sac", Voisins.octets(q));
                    if (r.code() == 200) { CompoundTag t = Voisins.lire(Base64.getDecoder().decode(r.texte())); t.putBoolean("rappel", true); Origine.verifier(t, v); if (serveur.submit(() -> { try { return Voyage.arriver(t, v.id); } catch (IOException e) { throw new java.util.concurrent.CompletionException(e); } }).get().code() == 200) { RAPPELS.remove(u); return; } }
                    else if (r.code() == 410 && Voisins.voisin(r.texte()) != null) Voyage.ecrire(ailleurs(u), ("porte|" + o[1] + "|" + r.texte()).getBytes(StandardCharsets.UTF_8));
                }
            } catch (Exception e) { JOURNAL.info("Sac de {} pas encore rendu : {}", nom, e.toString()); }
            String ou = non; if (essai > 0) serveur.execute(() -> { ServerPlayer j = serveur.getPlayerList().getPlayer(u); if (j != null) dire(j, "Ton sac est encore dans « " + ou + " », il arrive dès que possible"); });
            if (essai < 40 || serveur.getPlayerList().getPlayer(u) != null) redemander(u, nom, essai + 1); else RAPPELS.remove(u);
        }, essai == 0 ? 0 : Math.min(15, 1 + essai));
    }
    /** Un autre serveur redemande le sac d'un joueur qui est chez lui. */
    static Voisins.Reponse rendre(Voisins.Voisin v, byte[] b) throws Exception {
        String de = v.id; CompoundTag q = Voisins.lire(b); UUID u = q.getUUID("joueur"); String n = UUID.fromString(q.getString("numero")).toString();
        return serveur.submit(() -> { try {
            Path r = dossier.resolve("rendus/" + n + ".nbt"); if (Files.exists(r)) return new Voisins.Reponse(200, texte(Files.readAllBytes(r)));
            if (serveur.getPlayerList().getPlayer(u) != null) return new Voisins.Reponse(409, "il est là");
            String[] o = ou(u); String a = ATTENDUS.get(u); CompoundTag sac;
            // un univers venu par la liaison ne reprend que le sac arrivé par sa porte
            if (v.cle != null && !(a != null && Voisins.lire(Files.readAllBytes(dossier.resolve("arrives/" + a + ".nbt"))) instanceof CompoundTag y && y.getString("par").equals(de) && retour(a, u).equals(n)) && !retour(venus(gardee(u)).getString(de), u).equals(n)) return new Voisins.Reponse(409, "ce sac n'est pas à toi");
            // parti plus loin, chez quelqu'un que l'autre ne peut pas appeler à notre place : on va le chercher
            if (a == null && o != null && o[0].equals("porte") && (v.cle != null || Voisins.voisin(o[2]) instanceof Voisins.Voisin z && z.cle != null)) { if (RAPPELS.add(u)) redemander(u, q.getString("nom"), 0); return new Voisins.Reponse(409, "il arrive"); }
            if (a != null) sac = Voisins.lire(Files.readAllBytes(dossier.resolve("arrives/" + a + ".nbt"))).getCompound("donnees");
            else if (o != null && !o[1].equals(n)) return new Voisins.Reponse(410, o[2]);
            else { Path f = serveur.getWorldPath(LevelResource.PLAYER_DATA_DIR).resolve(u + ".dat"); sac = Files.exists(f) ? sac(NbtIo.readCompressed(f, NbtAccounter.unlimitedHeap())) : new CompoundTag(); }
            CompoundTag y = passeport(u, q.getString("nom"), sac, n); Origine.sceller(y, v); byte[] x = Voisins.octets(y); if (x.length * 4L / 3 > Voisins.CORPS_MAX) return new Voisins.Reponse(413, "sac trop chargé");
            // d'abord « il n'est plus ici », puis le sac : entre les deux, il est encore ici (entrer le voit)
            Voyage.ecrire(ailleurs(u), ("sac|" + n + "|" + de).getBytes(StandardCharsets.UTF_8)); Voyage.ecrire(r, x);
            if (a != null) { ATTENDUS.remove(u); Files.writeString(dossier.resolve("arrives/" + a + ".ok"), ""); Files.deleteIfExists(dossier.resolve("arrives/" + a + ".nbt")); }
            return new Voisins.Reponse(200, texte(x));
        } catch (IOException e) { throw new java.util.concurrent.CompletionException(e); } }).get(10, java.util.concurrent.TimeUnit.SECONDS);
    }
    private static String texte(byte[] b) { return Base64.getEncoder().encodeToString(b); }
    private Passager() {}
}
