package nexus;

import java.io.IOException;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.nbt.*;
import net.minecraft.network.chat.Component;
import net.minecraft.server.*;
import net.minecraft.server.level.*;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.*;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.*;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.portal.DimensionTransition;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * Un joueur et son sac : inventaire, coffre de l'Ender, expérience, vie, faim, effets. Le sac le suit partout, aucun univers ne le retient (voir Sac pour le compte).
 *   en jeu        chaque changement part au jeu du joueur, signé, au plus une fois par seconde ; c'est lui qui le garde
 *   à l'entrée    son jeu présente le sien (Reseau.Franchir) ; on y ajoute ce qui s'est passé ici, et on lui donne tout de suite
 *   ensuite       les univers qu'on connaît disent s'ils ont vu plus récent (/sac) : la différence, et elle seule, est ajoutée ou reprise
 *   sur le disque dans la sauvegarde du joueur (nexus_sac), toujours en même temps que les coffres qu'il a touchés (commune)
 */
final class Passager {
    private static final org.slf4j.Logger JOURNAL = com.mojang.logging.LogUtils.getLogger();
    static final List<String> SAC = List.of("Inventory", "EnderItems", "SelectedItemSlot", "XpLevel", "XpP", "XpTotal", "Health", "foodLevel", "foodSaturationLevel", "foodExhaustionLevel", "active_effects");
    /** Le sac d'un joueur qui est ici, et ce qu'on en a vu la dernière fois. */
    private static final class Tenu { final Sac.Compte c; long envoye; int vu, etat, touche; ChunkPos lieu; Tenu(Sac.Compte c) { this.c = c; } }
    private static final Map<UUID, Tenu> TENUS = new ConcurrentHashMap<>();
    /** Ce que son jeu vient de présenter ; et par quelle porte il arrive. */
    private static final Map<UUID, Sac> ATTENDUS = new ConcurrentHashMap<>(); private static final Map<UUID, CompoundTag> PORTES = new ConcurrentHashMap<>();
    /** Entre deux mondes, et où il a traversé. */
    private static final Map<UUID, Vec3> ENTRE = new ConcurrentHashMap<>();
    /** Un seul fil pour signer et envoyer : dans l'ordre, et jamais sur le fil du serveur. */
    private static final java.util.concurrent.ExecutorService FIL = java.util.concurrent.Executors.newSingleThreadExecutor(x -> { Thread t = new Thread(x, "nexus-sacs"); t.setDaemon(true); return t; });
    private record Lieu(ServerLevel l, long c) {}
    /** Les terrains où un joueur a échangé quelque chose depuis la dernière sauvegarde commune ; ceux que le jeu vient de sauver tout seul. */
    private static final Set<Lieu> TOUCHES = new LinkedHashSet<>(), SAUVES = new HashSet<>(); private static boolean sale;
    private static MinecraftServer serveur; private static Path dossier; private static long debut;

    static void demarrer(MinecraftServer s, Path d) throws IOException { serveur = s; dossier = d; debut = System.currentTimeMillis(); for (Map<?, ?> m : List.of(TENUS, ATTENDUS, PORTES, ENTRE, RENVOIS)) m.clear(); TOUCHES.clear(); SAUVES.clear(); Anciens.demarrer(s, d); }
    private static boolean actif() { return dossier != null && !Origine.publique().isEmpty(); }
    private static boolean proprietaire(Player j) { return serveur.isSingleplayerOwner(j.getGameProfile()); }
    /** Survit aussi à la mort du joueur, et se sauve avec son inventaire. */
    private static CompoundTag note(Player j) { CompoundTag t = j.getPersistentData(); if (!t.contains(Player.PERSISTED_NBT_TAG)) t.put(Player.PERSISTED_NBT_TAG, new CompoundTag()); return t.getCompound(Player.PERSISTED_NBT_TAG); }
    static CompoundTag note(CompoundTag brut) { return brut.getCompound("NeoForgeData").getCompound(Player.PERSISTED_NBT_TAG); }
    static Path sauvegarde(MinecraftServer s, UUID u) { return s.getWorldPath(LevelResource.PLAYER_DATA_DIR).resolve(u + ".dat"); }
    /** Un joueur absent, tel que ce monde l'a sauvé. */
    private static CompoundTag absent(UUID u) throws IOException { Path f = sauvegarde(serveur, u); return Files.exists(f) ? NbtIo.readCompressed(f, NbtAccounter.unlimitedHeap()) : new CompoundTag(); }
    private static void dire(ServerPlayer j, String s) { j.displayClientMessage(Component.literal(s).withColor(0xB7A6FF), true); }

    // --- la photo du sac ------------------------------------------------------------------------------------------------
    private static CompoundTag photo(ServerPlayer j, ListTag mains) { CompoundTag b = new CompoundTag(); j.saveWithoutId(b); return photo(j.getUUID(), j.getScoreboardName(), b, note(j), mains); }
    private static CompoundTag photo(UUID u, String nom, CompoundTag b, CompoundTag note, ListTag mains) {
        if (note.contains("nexus_depart")) return note.getCompound("nexus_depart").copy(); // il est entre deux mondes : ses mains sont vides, son sac est là
        CompoundTag s = new CompoundTag(), t = new CompoundTag(), defs = new CompoundTag(); for (String k : SAC) if (b.contains(k)) s.put(k, b.get(k).copy());
        if (b.contains("Health") && b.getFloat("Health") <= 0) { for (String k : List.of("Health", "foodLevel", "foodSaturationLevel", "foodExhaustionLevel", "active_effects")) s.remove(k); if (!serveur.getGameRules().getBoolean(GameRules.RULE_KEEPINVENTORY)) for (String k : List.of("XpLevel", "XpP", "XpTotal")) s.remove(k); }
        ListTag inv = s.getList("Inventory", Tag.TAG_COMPOUND); for (Tag x : mains) { CompoundTag c = (CompoundTag) x.copy(); c.putByte("Slot", (byte) 255); inv.add(c); } s.put("Inventory", inv);
        for (String k : List.of("Inventory", "EnderItems")) { ListTag l = s.getList(k, Tag.TAG_COMPOUND); for (int i = 0; i < l.size(); i++) l.set(i, origine(l.getCompound(i))); }
        t.putInt("v", 2); t.putString("genre", "joueur"); t.putString("nom", nom); t.putUUID("joueur", u); t.put("donnees", Voyage.emballer(s, defs)); t.put("defs", defs); return t;
    }
    /** Un souvenir repart avec ses données d'origine. */
    private static CompoundTag origine(CompoundTag s) {
        CompoundTag c = s.getCompound("components"); if (!c.contains("nexus:origine")) return s; CompoundTag o = c.getCompound("nexus:origine").copy(); if (c.contains("nexus:cachet")) { CompoundTag k = o.getCompound("components"); k.put("nexus:cachet", c.get("nexus:cachet").copy()); o.put("components", k); } o.putInt("count", s.getInt("count")); o.putByte("Slot", s.getByte("Slot")); return o;
    }
    /** Les cases d'un établi, d'une enclume, d'un marchand… : rien de tout ça n'est rangé dans le monde, c'est encore à lui. */
    private static List<Slot> prises(ServerPlayer j) {
        List<Slot> l = new ArrayList<>(); AbstractContainerMenu m = j.containerMenu; for (Slot s : j.inventoryMenu.slots) if (s.container instanceof CraftingContainer && s.hasItem()) l.add(s);
        if (m instanceof CraftingMenu || m instanceof ItemCombinerMenu || m instanceof EnchantmentMenu || m instanceof GrindstoneMenu || m instanceof CartographyTableMenu || m instanceof LoomMenu || m instanceof StonecutterMenu || m instanceof MerchantMenu || m instanceof BeaconMenu)
            for (Slot s : m.slots) if (!(s.container instanceof net.minecraft.world.entity.player.Inventory) && s.hasItem() && s.mayPlace(s.getItem())) l.add(s); return l;
    }
    private static ListTag mains(ServerPlayer j) { ListTag l = new ListTag(); ItemStack c = j.containerMenu.getCarried(); if (!c.isEmpty()) l.add(c.save(j.registryAccess())); for (Slot s : prises(j)) l.add(s.getItem().save(j.registryAccess())); return l; }
    /** Tout ce qu'il a sur lui, piles vivantes. */
    static List<ItemStack> piles(ServerPlayer j) { List<ItemStack> l = new ArrayList<>(); var a = j.getInventory(); var b = j.getEnderChestInventory(); for (int i = 0; i < a.getContainerSize(); i++) l.add(a.getItem(i)); for (int i = 0; i < b.getContainerSize(); i++) l.add(b.getItem(i)); l.add(j.containerMenu.getCarried()); for (Slot s : prises(j)) l.add(s.getItem()); l.removeIf(ItemStack::isEmpty); return l; }
    /** Son sac est déjà en route vers un autre univers. */
    static boolean parti(ServerPlayer j) { return note(j).contains("nexus_depart"); }
    /** On en sait plus sur ses objets : son sac se redit. */
    static void revoir(UUID u) { Tenu x = TENUS.get(u); if (x != null) x.vu = 0; }
    /** Change dès qu'un objet ou un point d'expérience bouge. */
    private static int empreinte(ServerPlayer j) {
        int h = 31 * j.experienceLevel + Float.floatToIntBits(j.experienceProgress); var a = j.getInventory(); var b = j.getEnderChestInventory(); for (int i = 0; i < a.getContainerSize(); i++) h = h * 31 + pile(a.getItem(i)); for (int i = 0; i < b.getContainerSize(); i++) h = h * 31 + pile(b.getItem(i));
        h = h * 31 + pile(j.containerMenu.getCarried()); for (Slot s : prises(j)) h = h * 31 + pile(s.getItem()); return h;
    }
    private static int pile(ItemStack s) { return s.isEmpty() ? 0 : ItemStack.hashItemAndComponents(s) * 31 + s.getCount(); }

    // --- il est ici : son jeu garde l'état à jour --------------------------------------------------------------------------
    private static void garder(ServerPlayer j, boolean fin) {
        UUID u = j.getUUID(); Tenu x = TENUS.get(u); if (x == null || note(j).contains("nexus_depart")) return; int h = empreinte(j), e = Objects.hash((int) j.getHealth(), j.getFoodData().getFoodLevel(), j.getActiveEffects().size(), j.getInventory().selected); long m = System.currentTimeMillis();
        if (h == x.vu && !fin && (e == x.etat || m - x.envoye < 10_000)) return; Sejour.regarder(j, "", Sejour.ICI); CompoundTag t = photo(j, mains(j)); if (!x.c.dette.isEmpty() && reprendre(j, x, t)) t = photo(j, mains(j));
        x.vu = empreinte(j); x.etat = e; x.envoye = m; x.c.dire(t, m, Univers.nom()); CompoundTag z = t; boolean lui = proprietaire(j);
        var f = FIL.submit(() -> { try { Origine.sceller(z); byte[] b = Sac.ecrire(z); if (lui) Sac.ranger(u, b); else if (j.connection.hasChannel(Reseau.Sacoche.T)) PacketDistributor.sendToPlayer(j, new Reseau.Sacoche(b)); } catch (IOException | RuntimeException y) { JOURNAL.error("Sac de {}", z.getString("nom"), y); } });
        if (fin) try { f.get(2, java.util.concurrent.TimeUnit.SECONDS); } catch (Exception y) { JOURNAL.warn("Sac de {} : dernier état pas envoyé", z.getString("nom")); }
    }
    /** Il a de nouveau ce qui avait servi deux fois. */
    private static boolean reprendre(ServerPlayer j, Tenu x, CompoundTag t) {
        Map<Long, Integer> la = Sac.compter(t.getCompound("donnees")), pris = new HashMap<>(); x.c.dette.forEach((k, n) -> { int m = Math.min(n, la.getOrDefault(k, 0)); if (m > 0) pris.put(k, m); }); if (pris.isEmpty()) return false;
        Map<Long, Integer> reste = Sac.plus(x.c.dette, pris, -1); if (j.containerMenu != j.inventoryMenu) j.closeContainer(); poser(j, x, t, Sac.plus(la, pris, -1), new CompoundTag(), false); x.c.dette = reste; dire(j, "Repris : déjà utilisé dans un autre univers"); return true;
    }
    /** Donne au joueur cette version du sac, au compte juste. */
    private static void poser(ServerPlayer j, Tenu x, CompoundTag t, Map<Long, Integer> cible, CompoundTag autre, boolean etat) {
        CompoundTag defs = t.getCompound("defs"), a = autre.getCompound("defs"); Sac.ajuster(t.getCompound("donnees"), cible, autre.getCompound("donnees")); x.c.devoir(t.getCompound("donnees"), cible); for (String k : a.getAllKeys()) if (!defs.contains(k)) defs.put(k, a.get(k)); Voyage.adopter(t); remplir(j, t.getCompound("donnees"), etat); x.vu = 0;
    }
    /** Le serveur le renvoie, le bannit ou s'éteint : son jeu reçoit d'abord le tout dernier état. */
    static void adieu(ServerPlayer j) { if (actif() && serveur.isSameThread()) garder(j, true); }

    // --- il entre ---------------------------------------------------------------------------------------------------------
    /** Sur le seuil, son jeu présente le sac. null : qu'il entre ; sinon pourquoi cette porte ne le laisse pas passer. */
    static String presenter(UUID u, byte[] b) {
        ATTENDUS.remove(u); PORTES.remove(u); if (!actif() || b.length == 0) return null; Sac s = Sac.lire(b, u); if (s == null) { JOURNAL.warn("Le sac présenté par {} n'est pas valable : on garde celui qu'on connaît", u); return null; } ATTENDUS.put(u, s);
        CompoundTag p = s.t.getCompound("passage"); Adresse a = Adresse.CODEC.parse(NbtOps.INSTANCE, p.getCompound("vers")).result().orElse(null); if (a == null || !a.univers().equals(Univers.id()) || Math.abs(System.currentTimeMillis() - p.getLong("heure")) > 120_000) return null;
        Voisins.Voisin v = Voisins.parSignature(s.par); if (v == null) return "Ces deux univers ne se connaissent pas"; if (!a.bonne() || serveur.getLevel(a.cle()) == null) return "cette dimension n'existe pas"; if (!Acces.entrer(a.dimension(), p.getString("sorte"))) return "cette porte n'entre pas ici";
        CompoundTag note; try { note = note(absent(u)); } catch (IOException e) { note = new CompoundTag(); } boolean chezLui = note.contains("nexus_depart"); String trop = Voisins.trop(v, a, chezLui); if (trop != null) return trop; if (!chezLui) p.putString("de", v.id); else p.remove("de"); PORTES.put(u, p); return null;
    }
    /** Avant qu'il n'entre dans un monde : sa vraie sauvegarde (en solo, le jeu garde celle de l'ouverture, et elle n'est pas écrite avec les coffres), et sa place s'il vient d'une porte. */
    static Optional<CompoundTag> situer(net.minecraft.server.players.PlayerList l, ServerPlayer j, Optional<CompoundTag> o) {
        UUID u = j.getUUID(); if (dossier == null) return o; if (Anciens.rattraper(u) | proprietaire(j)) { var vrai = l.playerIo.load(j); if (vrai.isPresent()) o = vrai; }
        CompoundTag t = PORTES.get(u); Sac s = ATTENDUS.get(u); boolean porte = t != null, cache = o.isPresent() && Miroir.cache(o.get().getString("Dimension")), mort = o.isPresent() && o.get().getFloat("Health") <= 0 && s != null && !s.par.equals(Origine.publique()); if (!porte && !cache && !mort) return o; if (!porte) t = new CompoundTag();
        Adresse a = Adresse.CODEC.parse(NbtOps.INSTANCE, porte ? t.get("vers") : note(j).getCompound("nexus_seuil")).result().orElse(null); if (a != null && Miroir.cache(a.dimension())) a = null; ServerLevel w = a == null || mort && !porte ? null : serveur.getLevel(a.cle()); if (w == null) { w = serveur.overworld(); a = Adresse.ici(w, w.getSharedSpawnPos().getBottomCenter()); }
        Vec3 b = Porte.arrivee(w, a), v = b; if (porte) { Vec3 d = new Vec3(t.getDouble("ox"), t.getDouble("oy"), t.getDouble("oz")); if (d.lengthSqr() < 144 && Porte.libre(w, b.add(d))) v = b.add(d); }
        float yaw = t.getFloat("yaw"), pitch = t.getFloat("pitch"); if (!porte || !Float.isFinite(yaw) || !Float.isFinite(pitch)) { yaw = j.getYRot(); pitch = 0; } j.moveTo(v.x, v.y, v.z, yaw, Math.clamp(pitch, -90, 90)); j.setDeltaMovement(Vec3.ZERO);
        CompoundTag r = o.map(CompoundTag::copy).orElseGet(CompoundTag::new); r.putString("Dimension", a.dimension()); r.remove("RootVehicle"); return Optional.of(r);
    }
    private static void entrer(ServerPlayer j) {
        CompoundTag porte = PORTES.remove(j.getUUID()); ENTRE.remove(j.getUUID());
        // par la liaison, on n'entre dans un monde solo que par une porte ; un serveur dédié garde aussi son adresse à lui
        if (porte == null && Multivers.ouvert() && !serveur.isDedicatedServer() && !proprietaire(j)) { j.connection.disconnect(Component.literal("On entre dans cet univers par une porte")); return; }
        if (porte != null) { j.setPortalCooldown(40); if (porte.contains("de")) note(j).putString("nexus_de", porte.getString("de")); } if (actif()) tenir(j);
    }
    /** Ce qu'il apporte, plus ce qui s'est passé ici depuis : il l'a tout de suite. */
    private static void tenir(ServerPlayer j) {
        UUID u = j.getUUID(); CompoundTag note = note(j), d = photo(j, note.getList("nexus_main", Tag.TAG_COMPOUND)); Tenu x = new Tenu(Sac.Compte.lire(note.getCompound("nexus_sac")));
        Sac s = ATTENDUS.remove(u); if (s == null && proprietaire(j)) s = Sac.lire(Sac.poche(u), u); 
        CompoundTag autre = s == null ? new CompoundTag() : s.t; Map<Long, Integer> avant = Sac.plus(Sac.compter(d.getCompound("donnees")), x.c.dette, -1), cible = s == null ? null : x.c.fondre(d.getCompound("donnees"), s.parts, Origine.publique()); boolean neuf = cible != null; if (!neuf) cible = avant; TENUS.put(u, x);
        if (neuf) poser(j, x, autre, cible, d, true); else poserSi(j, x, d, cible, autre, note.contains("nexus_main") || note.contains("nexus_depart"));
        note.remove("nexus_main"); note.remove("nexus_depart"); Sejour.regarder(j, neuf ? s.par : "", neuf ? Sejour.ARRIVE : Sejour.ICI); x.touche = empreinte(j); JOURNAL.info("Sac de {} : {}, {} objets", j.getScoreboardName(), neuf ? "le sien, de « " + s.parts.getOrDefault(s.par, new Sac.Part(0, "?", Map.of())).nom() + " »" : "celui d'ici", cible.entrySet().stream().filter(e -> e.getKey() != Sac.XP).mapToInt(Map.Entry::getValue).sum()); interroger(List.of(j));
    }
    /** Rien à changer ? Alors on ne touche à rien. */
    private static void poserSi(ServerPlayer j, Tenu x, CompoundTag t, Map<Long, Integer> cible, CompoundTag autre, boolean force) {
        if (force || !Sac.Compte.juste(t.getCompound("donnees"), cible)) poser(j, x, t, cible, autre, note(j).contains("nexus_depart")); else x.c.devoir(t.getCompound("donnees"), cible);
    }

    // --- les autres univers ont-ils vu plus récent ? --------------------------------------------------------------------------
    private static void interroger(Collection<ServerPlayer> qui) {
        ListTag l = new ListTag(); for (ServerPlayer j : qui) { Tenu x = TENUS.get(j.getUUID()); if (x == null) continue; CompoundTag q = new CompoundTag(), t = new CompoundTag(); x.c.autres.forEach((k, p) -> t.putLong(k, p.t())); q.putUUID("joueur", j.getUUID()); q.put("t", t); q.putString("ancien", note(j).getString("nexus_ancien")); l.add(q); }
        if (l.isEmpty()) return; CompoundTag q = new CompoundTag(); q.put("sacs", l);
        for (Voisins.Voisin v : Voisins.tous()) if (v.dims != null && v.joueurs) Thread.ofVirtual().start(() -> { try { var r = Voisins.demander(v, "/sac", Voisins.octets(q)); if (r.code() != 200) return; CompoundTag t = Sac.lire(Base64.getDecoder().decode(r.texte())); for (Tag y : t.getList("sacs", Tag.TAG_COMPOUND)) { Origine.verifier((CompoundTag) y); serveur.execute(() -> apprendre(v, (CompoundTag) y)); } } catch (Exception e) { JOURNAL.debug("{} ne dit rien des sacs : {}", v.id, e.toString()); } });
    }
    /** Un autre univers demande ce qu'on sait du sac de joueurs qui sont chez lui. On ne répond que ce qu'il ne sait pas. */
    static Voisins.Reponse dit(byte[] b) throws Exception {
        CompoundTag q = Sac.lire(b); return !actif() ? new Voisins.Reponse(404, "") : serveur.submit(() -> { try {
            ListTag l = new ListTag(); for (Tag y : q.getList("sacs", Tag.TAG_COMPOUND)) {
                CompoundTag c = (CompoundTag) y, su = c.getCompound("t"), t; UUID u = c.getUUID("joueur"); ServerPlayer j = serveur.getPlayerList().getPlayer(u); Tenu x = j == null ? null : TENUS.get(u); if (l.size() >= 64) break;
                if (x != null) { garder(j, false); if (x.c.moi == null) continue; t = photo(j, mains(j)); x.c.poser(t); }
                else { Anciens.rendu(u, c.getString("ancien")); CompoundTag a = absent(u); if (a.isEmpty()) continue; x = new Tenu(Sac.Compte.lire(note(a).getCompound("nexus_sac"))); t = photo(u, "", a, note(a), note(a).getList("nexus_main", Tag.TAG_COMPOUND));
                    // après une panne, ce monde est revenu en arrière et le sac avec lui : c'est ce qu'on dit depuis qu'on a redémarré
                    x.c.dire(t, Math.max(x.c.t + 1, debut), Univers.nom()); }
                boolean neuf = x.c.moi.t() > su.getLong(Origine.publique()); for (var e : x.c.autres.entrySet()) neuf |= e.getValue().t() > su.getLong(e.getKey()); if (neuf) { Origine.sceller(t); l.add(t); }
            }
            CompoundTag r = new CompoundTag(); r.put("sacs", l); return new Voisins.Reponse(200, Base64.getEncoder().encodeToString(Voisins.octets(r)));
        } catch (IOException e) { throw new java.util.concurrent.CompletionException(e); } }).get(10, java.util.concurrent.TimeUnit.SECONDS);
    }
    private static void apprendre(Voisins.Voisin v, CompoundTag t) {
        UUID u = t.getUUID("joueur"); ServerPlayer j = serveur.getPlayerList().getPlayer(u); Tenu x = TENUS.get(u); if (j == null || x == null || note(j).contains("nexus_depart")) return; if (note(j).getString("nexus_ancien").endsWith("|" + v.id)) note(j).remove("nexus_ancien");
        String la = Objects.requireNonNullElse(v.signe(), ""); Sejour.temoin(j, t.getCompound("donnees"), la); CompoundTag d = photo(j, mains(j)); Map<Long, Integer> avant = Sac.somme(x.c.autres), cible = x.c.fondre(d.getCompound("donnees"), Sac.parts(t.getCompound("parts")), Origine.publique()); if (cible == null) return; x.vu = 0;
        if (avant.equals(Sac.somme(x.c.autres))) return; JOURNAL.info("Sac de {} : « {} » avait plus récent", j.getScoreboardName(), v.nom); if (Sac.Compte.juste(d.getCompound("donnees"), cible)) { x.c.devoir(d.getCompound("donnees"), cible); return; } if (j.containerMenu != j.inventoryMenu) j.closeContainer(); rendreMains(j); poser(j, x, photo(j, new ListTag()), cible, t, false); Sejour.regarder(j, la, Sejour.CORRIGE);
    }

    // --- partir par une porte -----------------------------------------------------------------------------------------
    static void partir(ServerPlayer j, Porte porte) { partir(j, porte, Voisins.voisin(porte.vers().univers())); }
    /** Sans porte : renvoyé chez lui, il revient là d'où il était parti. */
    private static void partir(ServerPlayer j, Porte porte, Voisins.Voisin v) {
        UUID u = j.getUUID(); Tenu x = TENUS.get(u); if (v == null || !v.joueurs || v.entree.isEmpty()) { dire(j, "Là-bas n'accueille pas de joueurs, ou son mod est trop vieux"); return; } if (!j.isAlive() || x == null || note(j).contains("nexus_depart")) return;
        long t0 = System.nanoTime(); j.stopRiding(); j.ejectPassengers(); if (j.containerMenu != j.inventoryMenu) j.closeContainer(); rendreMains(j); Sejour.regarder(j, "", Sejour.ICI); CompoundTag t = photo(j, new ListTag()), p = new CompoundTag(); Vec3 la = porte == null ? null : porte.decor(j), ou = la != null ? la : j.position();
        // ici il n'a plus rien le temps du passage : sa note garde le sac, et le rend si ça rate ou si le serveur tombe. Son jeu, lui, n'est pas prévenu : il voit toujours ce qu'il avait, une image sans rien derrière
        note(j).put("nexus_depart", t.copy()); if (porte != null) note(j).put("nexus_seuil", Adresse.CODEC.encodeStart(NbtOps.INSTANCE, Adresse.ici((ServerLevel) porte.level(), Porte.devant(porte.position()))).getOrThrow());
        Demenage.partir(t.getCompound("donnees")); x.c.dire(t, System.currentTimeMillis(), Univers.nom());
        if (porte != null) { Vec3 o = porte.ecart(j); p.putLong("heure", System.currentTimeMillis()); p.putString("sorte", porte.sorte()); p.put("vers", Adresse.CODEC.encodeStart(NbtOps.INSTANCE, porte.vers()).getOrThrow()); p.putDouble("ox", o.x); p.putDouble("oy", o.y); p.putDouble("oz", o.z); p.putFloat("yaw", j.getYRot()); p.putFloat("pitch", j.getXRot()); } t.put("passage", p);
        vider(j); j.inventoryMenu.suppressRemoteUpdates(); j.lastSentExp = j.totalExperience; ENTRE.put(u, ou); long t1 = System.nanoTime(); String nom = j.getScoreboardName();
        FIL.execute(() -> { try { Origine.sceller(t); PacketDistributor.sendToPlayer(j, new Reseau.Partir(v.entree, ou.x, ou.y, ou.z, Sac.ecrire(t))); JOURNAL.info("Départ de {} vers {} : {} ms sur le fil du serveur, {} ms à côté", nom, v.nom, (t1 - t0) / 1_000_000, (System.nanoTime() - t1) / 1_000_000); } catch (IOException | RuntimeException e) { JOURNAL.error("Passage impossible", e); serveur.execute(() -> rate(j)); } });
    }
    /** Son jeu n'a pas pu entrer là-bas : il reste ici, avec son sac. */
    static void rate(ServerPlayer j) {
        if (ENTRE.remove(j.getUUID()) == null) return; Renvoi e = RENVOIS.remove(j.getUUID()); if (e != null) { j.connection.disconnect(Component.literal(e.mot)); return; } CompoundTag t = note(j).getCompound("nexus_depart"); note(j).remove("nexus_depart"); Voyage.adopter(t); j.inventoryMenu.resumeRemoteUpdates(); remplir(j, t.getCompound("donnees"), true); Tenu x = TENUS.get(j.getUUID()); if (x != null) x.vu = 0;
        // il était déjà dans le décor : il revient devant la porte
        if (Miroir.cache(Acces.nom(j.level()))) Adresse.CODEC.parse(NbtOps.INSTANCE, note(j).getCompound("nexus_seuil")).result().ifPresent(a -> placer(j, a)); j.setDeltaMovement(Vec3.ZERO); j.hurtMarked = true; j.resetFallDistance();
    }
    private static void placer(ServerPlayer j, Adresse a) {
        ServerLevel l = serveur.getLevel(a.cle()); if (l == null || j.hasDisconnected()) return; Vec3 v = Porte.arrivee(l, a), pas = Vec3.directionFromRotation(0, j.getYRot()).scale(.9); if (Porte.libre(l, v.add(pas))) v = v.add(pas); // devant la porte, pas dedans
        if (l == j.level()) j.teleportTo(l, v.x, v.y, v.z, j.getYRot(), j.getXRot()); else Acces.passer(j, new DimensionTransition(l, v, Vec3.ZERO, j.getYRot(), j.getXRot(), DimensionTransition.DO_NOTHING)); j.setPortalCooldown(40);
    }

    // --- remplir, vider -------------------------------------------------------------------------------------------------------
    private static void vider(ServerPlayer j) { j.getInventory().clearContent(); j.getEnderChestInventory().clearContent(); j.containerMenu.setCarried(ItemStack.EMPTY); for (Slot s : prises(j)) s.set(ItemStack.EMPTY); j.setExperienceLevels(0); j.setExperiencePoints(0); j.totalExperience = 0; }
    /** Ce qu'il tient au curseur ou qu'il a mis sur un établi rentre dans l'inventaire. */
    private static void rendreMains(ServerPlayer j) { if (!j.isAlive()) return; ItemStack c = j.containerMenu.getCarried(); j.containerMenu.setCarried(ItemStack.EMPTY); Registre.donner(j, c); for (Slot s : prises(j)) { ItemStack i = s.getItem().copy(); s.set(ItemStack.EMPTY); Registre.donner(j, i); } }
    private static void remplir(ServerPlayer j, CompoundTag s, boolean etat) {
        // tout lire d'abord : si quelque chose casse, rien n'a bougé
        Map<Integer, ItemStack> inv = new TreeMap<>(), ender = new TreeMap<>(); lire(j, s.getList("Inventory", Tag.TAG_COMPOUND), inv); lire(j, s.getList("EnderItems", Tag.TAG_COMPOUND), ender); List<MobEffectInstance> effets = new ArrayList<>(); for (Tag x : s.getList("active_effects", Tag.TAG_COMPOUND)) { var f = MobEffectInstance.load((CompoundTag) x); if (f != null) effets.add(f); }
        vider(j); var I = j.getInventory(); List<ItemStack> reste = new ArrayList<>();
        inv.forEach((k, x) -> { int c = k < 36 ? k : k >= 100 && k < 104 ? k - 64 : k == 150 ? 40 : -1; if (c >= 0) I.setItem(c, x); else reste.add(x); }); ender.forEach((k, x) -> { if (k < j.getEnderChestInventory().getContainerSize()) j.getEnderChestInventory().setItem(k, x); else reste.add(x); });
        j.setExperienceLevels(s.getInt("XpLevel")); j.experienceProgress = Math.clamp(s.getFloat("XpP"), 0f, 1f); j.totalExperience = s.getInt("XpTotal");
        if (etat) { j.removeAllEffects(); I.selected = Math.clamp(s.getInt("SelectedItemSlot"), 0, 8); j.connection.send(new net.minecraft.network.protocol.game.ClientboundSetCarriedItemPacket(I.selected)); effets.forEach(j::addEffect); if (s.getFloat("Health") > 0) j.setHealth(s.getFloat("Health")); else if (!j.isAlive()) j.setHealth(j.getMaxHealth()); j.getFoodData().readAdditionalSaveData(s); }
        for (ItemStack x : reste) Registre.donner(j, x); j.inventoryMenu.broadcastFullState();
    }
    private static void lire(ServerPlayer j, ListTag l, Map<Integer, ItemStack> m) {
        for (Tag x : l) { CompoundTag c = ((CompoundTag) x).copy(); int k = c.getByte("Slot") & 255; c.remove("Slot"); ItemStack s = Voyage.objet(j.serverLevel(), c, c.getString("id"), nom(c)); if (!s.isEmpty()) m.put(m.containsKey(k) || k == 255 ? 256 + m.size() : k, s); }
    }
    private static String nom(CompoundTag c) { String i = c.getCompound("components").getString("nexus:piece"); return i.isEmpty() ? c.getString("id") : i; }

    // --- le sac et les coffres se sauvent ensemble ------------------------------------------------------------------------------
    /** Juste avant que le jeu n'écrive ce joueur (mixin/JoueursMixin). */
    static void avantSauver(ServerPlayer j) {
        sale = true; Tenu x = TENUS.get(j.getUUID()); if (x == null) return; CompoundTag note = note(j); note.put("nexus_sac", x.c.ecrire(Math.max(x.c.t, System.currentTimeMillis()))); ListTag m = mains(j); if (m.isEmpty()) note.remove("nexus_main"); else note.put("nexus_main", m);
    }
    /** Son sac a changé : les terrains à portée de main ont pu changer avec lui. */
    private static void toucher(ServerPlayer j, Tenu x) {
        ChunkPos ici = j.chunkPosition(); int h = empreinte(j); if (h != x.touche) { x.touche = h; for (int a = -8; a <= 8; a += 8) for (int b = -8; b <= 8; b += 8) TOUCHES.add(new Lieu(j.serverLevel(), ChunkPos.asLong(j.getBlockX() + a >> 4, j.getBlockZ() + b >> 4))); if (x.lieu != null) TOUCHES.add(new Lieu(j.serverLevel(), x.lieu.toLong())); } x.lieu = ici;
    }
    /** Le jeu sauve un terrain ou un joueur quand ça l'arrange. Si l'un des deux part sur le disque, l'autre suit dans le même tick : une panne ne double rien et ne perd rien. */
    private static void commune() {
        long t0 = System.nanoTime(); var l = List.copyOf(TOUCHES); TOUCHES.clear(); Set<ServerLevel> mondes = new HashSet<>(Set.of(serveur.overworld()));
        for (Lieu x : l) { mondes.add(x.l); LevelChunk c = x.l.getChunkSource().getChunkNow(ChunkPos.getX(x.c), ChunkPos.getZ(x.c)); if (c == null) continue; x.l.getChunkSource().chunkMap.save(c); x.l.entityManager.storeChunkSections(x.c, e -> { }); }
        for (ServerLevel w : mondes) w.getDataStorage().save(); serveur.getPlayerList().saveAll(); long ms = (System.nanoTime() - t0) / 1_000_000; if (ms > 40) JOURNAL.info("Sauvegarde commune : {} ms, {} terrains", ms, l.size());
    }
    static void tour() {
        if (!actif()) { sale = false; SAUVES.clear(); return; } var l = serveur.getPlayerList().getPlayers(); int n = serveur.getTickCount(); presser(l);
        if (sale || !SAUVES.isEmpty()) { for (ServerPlayer j : l) { Tenu x = TENUS.get(j.getUUID()); if (x != null) toucher(j, x); } if (sale && !TOUCHES.isEmpty() || SAUVES.stream().anyMatch(TOUCHES::contains)) commune(); sale = false; SAUVES.clear(); }
        if (n % 600 == 0 && !TOUCHES.isEmpty()) commune(); if (n % 20 == 0) { for (ServerPlayer j : List.copyOf(l)) { Tenu x = TENUS.get(j.getUUID()); if (x == null) { tenir(j); continue; } toucher(j, x); garder(j, false); } TENUS.keySet().removeIf(u -> serveur.getPlayerList().getPlayer(u) == null); } if (n % 200 == 0) interroger(l);
    }

    static void brancher(IEventBus jeu) {
        jeu.addListener((PlayerEvent.PlayerLoggedInEvent e) -> { if (e.getEntity() instanceof ServerPlayer j && dossier != null) entrer(j); });
        jeu.addListener((PlayerEvent.PlayerLoggedOutEvent e) -> { if (!(e.getEntity() instanceof ServerPlayer j) || dossier == null || !actif()) return; ENTRE.remove(j.getUUID()); Tenu x = TENUS.get(j.getUUID()); if (x == null) return; rendreMains(j); garder(j, proprietaire(j)); toucher(j, x); });
        jeu.addListener((net.neoforged.neoforge.event.level.ChunkDataEvent.Save e) -> { if (e.getLevel() instanceof ServerLevel l && serveur != null && serveur.isSameThread()) SAUVES.add(new Lieu(l, e.getChunk().getPos().toLong())); });
        // entre deux mondes, rien ne le touche
        // son sac est déjà parti : le temps que son jeu construise l'autre monde, il marche encore ici, mais ne prend rien
        jeu.addListener((net.neoforged.neoforge.event.entity.player.ItemEntityPickupEvent.Pre e) -> { if (ENTRE.containsKey(e.getPlayer().getUUID())) e.setCanPickup(net.neoforged.neoforge.common.util.TriState.FALSE); });
        jeu.addListener((net.neoforged.neoforge.event.entity.player.PlayerXpEvent.PickupXp e) -> { if (ENTRE.containsKey(e.getEntity().getUUID())) e.setCanceled(true); });
        jeu.addListener((net.neoforged.neoforge.event.entity.player.PlayerInteractEvent.RightClickBlock e) -> { if (ENTRE.containsKey(e.getEntity().getUUID())) e.setCanceled(true); });
        jeu.addListener((net.neoforged.neoforge.event.entity.player.PlayerInteractEvent.LeftClickBlock e) -> { if (ENTRE.containsKey(e.getEntity().getUUID())) e.setCanceled(true); });
        jeu.addListener((net.neoforged.neoforge.event.entity.player.PlayerInteractEvent.EntityInteract e) -> { if (ENTRE.containsKey(e.getEntity().getUUID())) e.setCanceled(true); });
        jeu.addListener((net.neoforged.neoforge.event.entity.player.PlayerInteractEvent.EntityInteractSpecific e) -> { if (ENTRE.containsKey(e.getEntity().getUUID())) e.setCanceled(true); });
        jeu.addListener((net.neoforged.neoforge.event.entity.player.AttackEntityEvent e) -> { if (ENTRE.containsKey(e.getEntity().getUUID())) e.setCanceled(true); });
        jeu.addListener((net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent e) -> { if (e.getEntity() instanceof ServerPlayer j && ENTRE.containsKey(j.getUUID())) e.setCanceled(true); });
        jeu.addListener((net.neoforged.neoforge.event.server.ServerStoppingEvent e) -> { Nid.partir(e.getServer()); fermer(e.getServer()); });
    }
    /** Ce monde solo se ferme : les invités repartent, leur jeu a déjà leur sac. */
    static void fermer(MinecraftServer s) { if (dossier != null && !s.isDedicatedServer()) sortir(s, j -> !s.isSingleplayerOwner(j.getGameProfile()) && !note(j).getString("nexus_de").isEmpty(), "Ce monde s'est fermé"); }
    /** Ceux venus de cet univers rentrent chez eux ; leur jeu a déjà leur sac. */
    static void renvoyer(Voisins.Voisin v, String mot) {
        if (serveur == null) return; for (ServerPlayer j : List.copyOf(serveur.getPlayerList().getPlayers())) if (note(j).getString("nexus_de").equals(v.id)) { UUID u = j.getUUID(); if (!ENTRE.containsKey(u)) { dire(j, mot); partir(j, null, v); } if (ENTRE.containsKey(u)) RENVOIS.put(u, new Renvoi(mot, serveur.getTickCount() + 600)); else j.connection.disconnect(Component.literal(mot)); }
    }
    /** Son jeu a une demi-minute pour rentrer par le passage ; après, ou si ça rate, on coupe : son jeu a son sac. */
    private record Renvoi(String mot, int fin) {} private static final Map<UUID, Renvoi> RENVOIS = new HashMap<>();
    private static void presser(List<ServerPlayer> l) { if (!RENVOIS.isEmpty()) { RENVOIS.keySet().removeIf(u -> serveur.getPlayerList().getPlayer(u) == null); for (ServerPlayer j : List.copyOf(l)) { Renvoi e = RENVOIS.get(j.getUUID()); if (e != null && serveur.getTickCount() > e.fin) { RENVOIS.remove(j.getUUID()); j.connection.disconnect(Component.literal(e.mot)); } } } }
    private static void sortir(MinecraftServer s, java.util.function.Predicate<ServerPlayer> qui, String mot) { for (ServerPlayer j : List.copyOf(s.getPlayerList().getPlayers())) if (qui.test(j)) j.connection.disconnect(Component.literal(mot)); }
    private Passager() {}
}
