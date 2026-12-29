package nexus;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.nbt.*;
import net.minecraft.network.chat.Component;
import net.minecraft.server.*;
import net.minecraft.server.level.*;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.portal.DimensionTransition;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.util.TriState;
import net.neoforged.neoforge.event.entity.item.ItemTossEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.entity.player.*;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * Un joueur passe d'un univers à l'autre. Il passe seul, sauf si les deux univers ont choisi autre chose (Echanges, Bagage, Commun) : son inventaire, son coffre de l'Ender, son expérience, sa vie, sa faim et ses effets restent dans l'univers où ils sont,
 * dans sa sauvegarde ordinaire, et il les retrouve en y revenant. Les dimensions d'un même univers n'ont qu'un inventaire.
 *   partir      son jeu reçoit un billet signé : par quelle porte, vers où, à quelle place
 *   presenter   il le montre sur le seuil de l'autre (Reseau.Franchir) ; situer : il y naît au bon endroit
 */
final class Passager {
    private static final org.slf4j.Logger JOURNAL = com.mojang.logging.LogUtils.getLogger(); private static final byte[] ENTETE = "nexus/billet/1\n".getBytes(StandardCharsets.UTF_8); static final int BILLET = 4096;
    /** Par quelle porte il arrive. */ private static final Map<UUID, CompoundTag> PORTES = new ConcurrentHashMap<>();
    /** Entre deux mondes : il n'est déjà plus vraiment ici. */ private static final Set<UUID> ENTRE = ConcurrentHashMap.newKeySet();
    /** Jamais venu dans ce monde. */ private static final Set<UUID> NEUFS = ConcurrentHashMap.newKeySet();
    /** Son jeu a une demi-minute pour rentrer par le passage ; après, ou si ça rate, on coupe. */
    private record Renvoi(String mot, int fin) {} private static final Map<UUID, Renvoi> RENVOIS = new HashMap<>();
    private static MinecraftServer serveur;

    static void demarrer(MinecraftServer s, Path d) { serveur = s; PORTES.clear(); ENTRE.clear(); NEUFS.clear(); RENVOIS.clear(); Anciens.demarrer(s, d); Echanges.demarrer(s); Bagage.demarrer(); try { Commun.demarrer(s, d); } catch (IOException e) { throw new UncheckedIOException(e); } }
    private static boolean proprietaire(Player j) { return serveur.isSingleplayerOwner(j.getGameProfile()); }
    /** Survit aussi à la mort du joueur, et se sauve avec son inventaire. */
    static CompoundTag note(Player j) { CompoundTag t = j.getPersistentData(); if (!t.contains(Player.PERSISTED_NBT_TAG)) t.put(Player.PERSISTED_NBT_TAG, new CompoundTag()); return t.getCompound(Player.PERSISTED_NBT_TAG); }
    static CompoundTag note(CompoundTag brut) { return brut.getCompound("NeoForgeData").getCompound(Player.PERSISTED_NBT_TAG); }
    /** Un joueur absent, tel que ce monde l'a sauvé. */
    static CompoundTag absent(UUID u) throws IOException { Path f = serveur.getWorldPath(LevelResource.PLAYER_DATA_DIR).resolve(u + ".dat"); return Files.exists(f) ? NbtIo.readCompressed(f, NbtAccounter.unlimitedHeap()) : new CompoundTag(); }
    private static void dire(ServerPlayer j, String s) { j.displayClientMessage(Component.literal(s).withColor(0xB7A6FF), true); }

    // --- le billet : 64 octets de signature, puis {joueur, par, heure, vers, sorte, ox, oy, oz, yaw, pitch} ---------------------------
    private static byte[] suite(byte[] a, byte[] b) { byte[] r = Arrays.copyOf(a, a.length + b.length); System.arraycopy(b, 0, r, a.length, b.length); return r; }
    static byte[] signer(CompoundTag t) throws IOException { t.putString("par", Origine.publique()); byte[] b = Voisins.octets(t); return suite(Origine.signer(suite(ENTETE, b)), b); }
    /** null : illisible, à quelqu'un d'autre, trop vieux, ou pas signé par l'univers qu'il nomme. */
    static CompoundTag lire(byte[] b, UUID u) {
        if (b.length <= 64 || b.length > BILLET) return null;
        try { byte[] c = Arrays.copyOfRange(b, 64, b.length); CompoundTag t = NbtIo.readCompressed(new ByteArrayInputStream(c), NbtAccounter.create(1 << 16)); return t.hasUUID("joueur") && t.getUUID("joueur").equals(u) && Math.abs(System.currentTimeMillis() - t.getLong("heure")) <= 120_000 && Origine.signe(t.getString("par"), suite(ENTETE, c), Arrays.copyOf(b, 64)) ? t : null; }
        catch (IOException | RuntimeException e) { return null; }
    }

    // --- il entre ---------------------------------------------------------------------------------------------------------
    /** Sur le seuil, son jeu montre son billet. null : qu'il entre ; sinon pourquoi cette porte ne le laisse pas passer. */
    static String presenter(UUID u, byte[] billet, byte[] ancien) {
        PORTES.remove(u); if (serveur == null || Origine.publique().isEmpty()) return null; Anciens.presenter(u, ancien); CompoundTag p = lire(billet, u); if (p == null) return null;
        Adresse a = Adresse.CODEC.parse(NbtOps.INSTANCE, p.getCompound("vers")).result().orElse(null); if (a == null || !a.univers().equals(Univers.id())) return null;
        Voisins.Voisin v = Voisins.parSignature(p.getString("par")); if (v == null) return "Ces deux univers ne se connaissent pas"; if (!a.bonne() || serveur.getLevel(a.cle()) == null) return "cette dimension n'existe pas"; if (!Acces.entrer(a.dimension(), p.getString("sorte"))) return "cette porte n'entre pas ici"; String garde = Couloirs.garde(serveur, a.dimension(), a.x(), a.z(), p.getString("sorte")); if (garde != null) return garde;
        CompoundTag note; try { note = note(absent(u)); } catch (IOException e) { note = new CompoundTag(); } boolean chezLui = note.getBoolean("nexus_dehors"); String trop = Voisins.trop(v, a, chezLui); if (trop != null) return trop; if (!chezLui) p.putString("de", v.id); PORTES.put(u, p); Bagage.presenter(u, billet); Commun.prevoir(u); return null;
    }
    /** Avant qu'il n'entre dans un monde : sa vraie sauvegarde (en solo, le jeu garde celle de l'ouverture), et sa place s'il vient d'une porte. */
    static Optional<CompoundTag> situer(net.minecraft.server.players.PlayerList l, ServerPlayer j, Optional<CompoundTag> o) {
        UUID u = j.getUUID(); if (serveur == null) return o; if (proprietaire(j)) { var vrai = l.playerIo.load(j); if (vrai.isPresent()) o = vrai; } if (o.isEmpty()) NEUFS.add(u);
        CompoundTag t = PORTES.get(u); Adresse coupure = Couloirs.coupure(j); if (coupure != null) Couloirs.oublier(j); boolean porte = t != null, cache = coupure != null || o.isPresent() && Miroir.cache(o.get().getString("Dimension")); if (!porte && !cache) return o; if (!porte) t = new CompoundTag();
        Adresse a = Adresse.CODEC.parse(NbtOps.INSTANCE, porte ? t.get("vers") : note(j).getCompound("nexus_seuil")).result().orElse(null); if (!porte && coupure != null) a = coupure; if (a != null && Miroir.cache(a.dimension())) a = null; ServerLevel w = a == null ? null : serveur.getLevel(a.cle()); if (w == null) { w = serveur.overworld(); a = Adresse.ici(w, w.getSharedSpawnPos().getBottomCenter()); }
        Vec3 b = Porte.arrivee(w, a), v = b; if (porte) { Vec3 d = new Vec3(t.getDouble("ox"), t.getDouble("oy"), t.getDouble("oz")); if (d.lengthSqr() < 144 && Porte.libre(w, b.add(d))) v = b.add(d); }
        float yaw = t.getFloat("yaw"), pitch = t.getFloat("pitch"); if (!porte || !Float.isFinite(yaw) || !Float.isFinite(pitch)) { yaw = j.getYRot(); pitch = 0; } j.moveTo(v.x, v.y, v.z, yaw, Math.clamp(pitch, -90, 90)); j.setDeltaMovement(Vec3.ZERO);
        // il était parti d'ici mort, sans réapparaître : ce qu'il avait est déjà tombé, il passe la porte vivant
        if (porte && j.isDeadOrDying()) { j.removeAllEffects(); j.setHealth(j.getMaxHealth()); j.deathTime = 0; }
        CompoundTag r = o.map(CompoundTag::copy).orElseGet(CompoundTag::new); r.putString("Dimension", a.dimension()); r.remove("RootVehicle"); return Optional.of(r);
    }
    private static void entrer(ServerPlayer j) {
        UUID u = j.getUUID(); CompoundTag porte = PORTES.remove(u); ENTRE.remove(u); boolean neuf = NEUFS.remove(u);
        // par la liaison, on n'entre dans un monde solo que par une porte ; un serveur dédié garde aussi son adresse à lui
        if (porte == null && Multivers.ouvert() && !serveur.isDedicatedServer() && !proprietaire(j)) { j.connection.disconnect(Component.literal("On entre dans cet univers par une porte")); return; }
        note(j).remove("nexus_dehors"); if (porte != null) { j.setPortalCooldown(40); if (porte.contains("de")) note(j).putString("nexus_de", porte.getString("de")); }
        if (neuf) Univers.depart(j); if (!Origine.publique().isEmpty()) Anciens.entrer(j); Commun.entrer(j); if (porte != null) Bagage.arriver(j);
    }

    // --- partir par une porte -----------------------------------------------------------------------------------------
    /** Au bout d'un couloir : il marche déjà dans le décor de l'arrivée, à `la`. Si l'autre serveur ne veut pas de lui, il revient à `retour`. */
    static void partir(ServerPlayer j, Adresse vers, String sorte, Vec3 ecart, Vec3 la, Adresse retour) {
        Voisins.Voisin v = Voisins.voisin(vers.univers()); note(j).put("nexus_seuil", Adresse.CODEC.encodeStart(NbtOps.INSTANCE, retour).getOrThrow()); byte[] b;
        try { if (v == null || !v.joueurs || v.entree.isEmpty()) throw new IOException("il n'accueille personne"); CompoundTag p = new CompoundTag(); p.putUUID("joueur", j.getUUID()); p.putLong("heure", System.currentTimeMillis()); p.putString("sorte", sorte); p.put("vers", Adresse.CODEC.encodeStart(NbtOps.INSTANCE, vers).getOrThrow()); p.putDouble("ox", ecart.x); p.putDouble("oy", ecart.y); p.putDouble("oz", ecart.z); p.putFloat("yaw", j.getYRot()); p.putFloat("pitch", j.getXRot()); b = signer(p); }
        catch (IOException | RuntimeException e) { JOURNAL.warn("Le bout du couloir ne répond pas : {}", e.toString()); placer(j, retour); dire(j, "L'autre bout ne répond pas"); return; }
        j.closeContainer(); note(j).putBoolean("nexus_dehors", true); ENTRE.add(j.getUUID()); PacketDistributor.sendToPlayer(j, new Reseau.Partir(v.entree, la.x, la.y, la.z, b));
    }
    static void partir(ServerPlayer j, Porte porte) { partir(j, porte, Voisins.voisin(porte.vers().univers())); }
    /** Sans porte : renvoyé chez lui, il revient là d'où il était parti. */
    private static void partir(ServerPlayer j, Porte porte, Voisins.Voisin v) {
        if (v == null || !v.joueurs || v.entree.isEmpty()) { dire(j, "Là-bas n'accueille pas de joueurs, ou n'a pas la même version du modpack"); return; } if (!j.isAlive() || ENTRE.contains(j.getUUID())) return;
        long t0 = System.nanoTime(); j.stopRiding(); j.ejectPassengers(); j.closeContainer(); CompoundTag p = new CompoundTag(); p.putUUID("joueur", j.getUUID()); p.putLong("heure", System.currentTimeMillis());
        if (porte != null) {
            Vec3 o = porte.ecart(j); p.putString("sorte", porte.sorte()); p.put("vers", Adresse.CODEC.encodeStart(NbtOps.INSTANCE, porte.vers()).getOrThrow()); p.putDouble("ox", o.x); p.putDouble("oy", o.y); p.putDouble("oz", o.z); p.putFloat("yaw", j.getYRot()); p.putFloat("pitch", j.getXRot());
            note(j).put("nexus_seuil", Adresse.CODEC.encodeStart(NbtOps.INSTANCE, Adresse.ici((ServerLevel) porte.level(), Porte.devant(porte.position()))).getOrThrow());
        }
        byte[] b; try { b = signer(p); } catch (IOException | RuntimeException e) { JOURNAL.error("Passage impossible", e); return; }
        Vec3 la = porte == null ? null : porte.decor(j), ou = la != null ? la : j.position(); note(j).putBoolean("nexus_dehors", true); ENTRE.add(j.getUUID()); Bagage.partir(j, v, b); PacketDistributor.sendToPlayer(j, new Reseau.Partir(v.entree, ou.x, ou.y, ou.z, b)); JOURNAL.info("Départ de {} vers {} : {} ms", j.getScoreboardName(), v.nom, (System.nanoTime() - t0) / 1_000_000);
    }
    /** Son jeu n'a pas pu entrer là-bas : il reste ici. */
    static void rate(ServerPlayer j) {
        if (!ENTRE.remove(j.getUUID())) return; note(j).remove("nexus_dehors"); Renvoi e = RENVOIS.remove(j.getUUID()); if (e != null) { j.connection.disconnect(Component.literal(e.mot)); return; }
        // il était déjà dans le décor : il revient devant la porte
        if (Miroir.cache(Acces.nom(j.level()))) Adresse.CODEC.parse(NbtOps.INSTANCE, note(j).getCompound("nexus_seuil")).result().ifPresent(a -> placer(j, a)); j.setDeltaMovement(Vec3.ZERO); j.hurtMarked = true; j.resetFallDistance(); Commun.rate(j);
    }
    private static void placer(ServerPlayer j, Adresse a) {
        ServerLevel l = serveur.getLevel(a.cle()); if (l == null || j.hasDisconnected()) return; Vec3 v = Porte.arrivee(l, a), pas = Vec3.directionFromRotation(0, j.getYRot()).scale(.9); if (Porte.libre(l, v.add(pas))) v = v.add(pas); // devant la porte, pas dedans
        if (l == j.level()) j.teleportTo(l, v.x, v.y, v.z, j.getYRot(), j.getXRot()); else Acces.passer(j, new DimensionTransition(l, v, Vec3.ZERO, j.getYRot(), j.getXRot(), DimensionTransition.DO_NOTHING)); j.setPortalCooldown(40);
    }

    static void tour() { Commun.tour(); Echanges.tour(); if (RENVOIS.isEmpty()) return; RENVOIS.entrySet().removeIf(e -> { ServerPlayer j = serveur.getPlayerList().getPlayer(e.getKey()); if (j != null && serveur.getTickCount() > e.getValue().fin) j.connection.disconnect(Component.literal(e.getValue().mot)); return j == null || serveur.getTickCount() > e.getValue().fin; }); }
    /** Le temps de savoir à qui est son ancien sac : il ne range ni ne jette rien. */
    static void figer(UUID u, boolean oui) { if (oui) ENTRE.add(u); else ENTRE.remove(u); }
    /** Ce qu'il tenait à la souris ou sur sa petite grille : le jeu le jetterait par terre en partant, dans le décor. Juste avant sa sauvegarde. */
    static void ranger(Player j) { var m = j.inventoryMenu; var I = j.getInventory(); I.add(m.getCarried()); if (m.getCarried().isEmpty()) m.setCarried(net.minecraft.world.item.ItemStack.EMPTY); for (int i = 1; i <= 4; i++) { var s = m.getSlot(i).getItem(); if (!s.isEmpty()) { I.add(s); if (s.isEmpty()) m.getSlot(i).set(net.minecraft.world.item.ItemStack.EMPTY); } } }
    static boolean entre(Player j) { return !ENTRE.isEmpty() && ENTRE.contains(j.getUUID()); }
    static void brancher(IEventBus jeu) {
        jeu.addListener((PlayerEvent.PlayerLoggedInEvent e) -> { if (e.getEntity() instanceof ServerPlayer j && serveur != null) entrer(j); });
        jeu.addListener((PlayerEvent.PlayerLoggedOutEvent e) -> { if (entre(e.getEntity())) ranger(e.getEntity()); ENTRE.remove(e.getEntity().getUUID()); Anciens.sortir(e.getEntity().getUUID()); Commun.sortir(e.getEntity().getUUID()); Bagage.sortir(e.getEntity().getUUID()); });
        // le temps que son jeu construise l'autre monde, il marche encore ici, dans un décor où rien ne doit rester : il ne prend, ne jette, ne pose rien, et rien ne le touche
        jeu.addListener((ItemEntityPickupEvent.Pre e) -> { if (entre(e.getPlayer())) e.setCanPickup(TriState.FALSE); });
        jeu.addListener((PlayerXpEvent.PickupXp e) -> { if (entre(e.getEntity())) e.setCanceled(true); });
        jeu.addListener((ItemTossEvent e) -> { if (entre(e.getPlayer())) { e.setCanceled(true); e.getPlayer().getInventory().add(e.getEntity().getItem()); } });
        jeu.addListener((PlayerInteractEvent.RightClickItem e) -> { if (entre(e.getEntity())) e.setCanceled(true); });
        jeu.addListener((PlayerInteractEvent.RightClickBlock e) -> { if (entre(e.getEntity())) e.setCanceled(true); });
        jeu.addListener((PlayerInteractEvent.LeftClickBlock e) -> { if (entre(e.getEntity())) e.setCanceled(true); });
        jeu.addListener((PlayerInteractEvent.EntityInteract e) -> { if (entre(e.getEntity())) e.setCanceled(true); });
        jeu.addListener((PlayerInteractEvent.EntityInteractSpecific e) -> { if (entre(e.getEntity())) e.setCanceled(true); });
        jeu.addListener((AttackEntityEvent e) -> { if (entre(e.getEntity())) e.setCanceled(true); });
        jeu.addListener((LivingIncomingDamageEvent e) -> { if (e.getEntity() instanceof ServerPlayer j && entre(j)) e.setCanceled(true); });
        jeu.addListener((net.neoforged.neoforge.event.server.ServerStoppingEvent e) -> { Nid.partir(e.getServer()); fermer(e.getServer()); });
    }
    /** Ce monde solo se ferme : les invités repartent. */
    static void fermer(MinecraftServer s) { if (serveur != null && !s.isDedicatedServer()) for (ServerPlayer j : List.copyOf(s.getPlayerList().getPlayers())) if (!s.isSingleplayerOwner(j.getGameProfile()) && !note(j).getString("nexus_de").isEmpty()) j.connection.disconnect(Component.literal("Ce monde s'est fermé")); }
    /** Ceux venus de cet univers rentrent chez eux. */
    static void renvoyer(Voisins.Voisin v, String mot) {
        if (serveur == null) return; for (ServerPlayer j : List.copyOf(serveur.getPlayerList().getPlayers())) if (note(j).getString("nexus_de").equals(v.id)) { UUID u = j.getUUID(); if (!ENTRE.contains(u)) { dire(j, mot); partir(j, null, v); } if (ENTRE.contains(u)) RENVOIS.put(u, new Renvoi(mot, serveur.getTickCount() + 600)); else j.connection.disconnect(Component.literal(mot)); }
    }
    private Passager() {}
}
