package nexus;

import java.io.IOException;
import java.net.ConnectException;
import java.nio.channels.FileChannel;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.*;
import net.minecraft.nbt.*;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.*;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.*;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.*;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.level.LevelEvent;
import org.slf4j.Logger;

/**
 * Un objet ou un mob passe d'un serveur à l'autre, ni perdu ni copié. Le numéro du voyage est unique et tout est écrit sur le disque avant d'agir :
 *   partis/N      écrit AVANT de retirer du monde, effacé quand l'autre a répondu
 *   arrives/N     écrit AVANT de faire apparaître ; devient « N.ok » quand le monde a été sauvegardé avec lui (le même numéro ne sert qu'une fois)
 *   disparus/E    l'entité partie : si un monde restauré la fait revenir, elle est effacée
 */
public final class Voyage {
    private static final Logger JOURNAL = com.mojang.logging.LogUtils.getLogger();
    private static final long MEMOIRE = 30L * 86400_000;
    private static MinecraftServer serveur; private static Path dossier;
    private static final Set<UUID> DISPARUS = ConcurrentHashMap.newKeySet();
    /** Arrivés depuis le démarrage, avec le nombre de sauvegardes vues depuis. */
    private static final Map<String, int[]> FRAIS = new ConcurrentHashMap<>();

    static void demarrer(MinecraftServer s) {
        serveur = s; dossier = s.getWorldPath(LevelResource.ROOT).resolve("nexus_voyages"); DISPARUS.clear(); FRAIS.clear();
        try {
            for (String d : List.of("partis", "arrives", "disparus")) Files.createDirectories(dossier.resolve(d)); Passager.demarrer(s, dossier);
            for (Path p : lister("disparus", "")) if (vieux(p)) Files.delete(p); else DISPARUS.add(UUID.fromString(p.getFileName().toString()));
            for (Path p : lister("arrives", ".ok")) if (vieux(p)) Files.delete(p);
            for (Path p : lister("partis", ".nbt")) envoyer(p, 0, true);
            // le serveur s'est arrêté avant d'avoir sauvegardé ces arrivées : on regarde si elles sont là, sinon on les refait
            for (Path p : lister("arrives", ".nbt")) reprendre(p);
        } catch (IOException e) { throw new java.io.UncheckedIOException(e); }
    }
    private static boolean vieux(Path p) throws IOException { return System.currentTimeMillis() - Files.getLastModifiedTime(p).toMillis() > MEMOIRE; }
    private static List<Path> lister(String d, String fin) throws IOException { try (var s = Files.list(dossier.resolve(d))) { return s.filter(p -> p.getFileName().toString().endsWith(fin)).sorted().toList(); } }
    static void brancher(IEventBus jeu) {
        jeu.addListener((EntityJoinLevelEvent e) -> { if (!e.getLevel().isClientSide && e.loadedFromDisk() && DISPARUS.contains(e.getEntity().getUUID())) { JOURNAL.info("{} est déjà parti ailleurs : l'original revenu avec la sauvegarde est retiré", e.getEntity()); e.setCanceled(true); } });
        jeu.addListener((LevelEvent.Save e) -> { if (e.getLevel() instanceof ServerLevel l) sauve(l); });
    }
    private static void sauve(ServerLevel l) {
        String d = Acces.nom(l); boolean fin = serveur == null || !serveur.isRunning();
        FRAIS.forEach((n, v) -> { String[] k = n.split("\\|", 2); if (!k[1].equals(d) || ++v[0] < (fin ? 1 : 2)) return; FRAIS.remove(n); try { Files.writeString(dossier.resolve("arrives/" + k[0] + ".ok"), ""); Files.deleteIfExists(dossier.resolve("arrives/" + k[0] + ".nbt")); } catch (IOException x) { JOURNAL.warn("journal", x); } });
    }
    /** Sur le disque pour de vrai, ou pas du tout. */
    static void ecrire(Path p, byte[] b) throws IOException {
        Path t = p.resolveSibling(p.getFileName() + ".tmp"); Files.write(t, b); try (var c = FileChannel.open(t, StandardOpenOption.WRITE)) { c.force(true); }
        Files.move(t, p, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING); try (var c = FileChannel.open(p.getParent(), StandardOpenOption.READ)) { c.force(true); } catch (IOException e) { /* pas possible sous Windows */ }
    }

    // --- départ -------------------------------------------------------------------------------------------------------
    static void partir(ServerLevel l, Entity e, Porte porte) {
        if (e instanceof ServerPlayer j) { Passager.partir(j, porte); return; } if (e.getSelfAndPassengers().anyMatch(x -> x instanceof Player)) { for (Entity x : e.getSelfAndPassengers().toList()) if (x instanceof ServerPlayer j) Passager.partir(j, porte); return; }
        CompoundTag t = passeport(l, e, porte); if (t == null) return;
        try {
            byte[] b = Voisins.octets(t); if (b.length > Voisins.CORPS_MAX) { JOURNAL.info("{} est trop chargé pour voyager : {} octets", e, b.length); return; }
            String n = t.getString("numero"); Path p = dossier.resolve("partis/" + n + ".nbt"); ecrire(p, b); Sejour.partis(serveur, t.getCompound("donnees"));
            for (Entity x : e.getSelfAndPassengers().toList()) { Files.writeString(dossier.resolve("disparus/" + x.getUUID()), ""); DISPARUS.add(x.getUUID()); }
            e.getSelfAndPassengers().toList().forEach(Entity::discard);
            // celui qui vient de jeter l'objet ne doit pas le retrouver dans son sac si le serveur plante maintenant
            serveur.getPlayerList().saveAll(); serveur.overworld().getDataStorage().save(); envoyer(p, 0, false);
        } catch (IOException x) { JOURNAL.error("Voyage impossible, rien n'est parti", x); }
    }
    private static CompoundTag passeport(ServerLevel l, Entity e, Porte porte) {
        CompoundTag t = new CompoundTag(), brut = new CompoundTag(); String id, nom = e.getName().getString();
        if (e instanceof ItemEntity o) {
            ItemStack s = o.getItem(); CustomData orig = s.get(Registre.ORIGINE.get()); id = Univers.idDe(s);
            // un souvenir repart avec ses données d'origine, intactes
            for (ItemStack x : Sejour.objet(serveur, s, "", Sejour.ICI)) { ItemEntity y = new ItemEntity(l, e.getX(), e.getY(), e.getZ(), x); y.setPortalCooldown(40); l.addFreshEntity(y); }
            if (orig != null) { brut = Origine.souvenir(orig.copyTag(), s); brut.putInt("count", s.getCount()); } else brut = dedans((CompoundTag) s.save(l.registryAccess(), new CompoundTag()), Voyage::reveil);
        } else {
            Corps c = e instanceof Corps k ? k : null;
            if (c != null && c.origine() != null) { brut = c.origine().copy(); id = c.id(); } else { if (!e.save(brut)) return null; Sejour.bete(serveur, brut, "", Sejour.ICI); id = c != null ? c.id() : EntityType.getKey(e.getType()).toString(); }
        }
        CompoundTag defs = new CompoundTag(); Tag corps = emballer(brut, defs);
        t.putInt("v", 1); t.putString("numero", UUID.randomUUID().toString()); t.putString("genre", e instanceof ItemEntity ? "objet" : "mob"); t.putString("id", Univers.base(id)); t.putString("nom", nom); t.put("defs", defs);
        t.put("donnees", corps); t.putString("sorte", porte.sorte()); t.putString("de", Acces.nom(l)); t.put("vers", Adresse.CODEC.encodeStart(NbtOps.INSTANCE, porte.vers()).getOrThrow());
        t.put("retour", Adresse.CODEC.encodeStart(NbtOps.INSTANCE, Adresse.ici(l, Porte.devant(porte.position()))).getOrThrow());
        Origine.sceller(t); return t;
    }
    /** Le contenu avec le vrai nom des pièces ; leurs définitions partent avec, dans `defs`. */
    static Tag emballer(CompoundTag brut, CompoundTag defs) {
        Set<String> noms = new LinkedHashSet<>(); noms(brut, noms); Map<String, String> vrais = new HashMap<>();
        for (String k : noms) { var d = Univers.connue(k); if (d == null) continue; vrais.put(k, Univers.base(k)); defs.putString(Univers.base(k), d.brut().toString()); }
        return renommer(brut, vrais);
    }
    /** Les pièces d'univers citées n'importe où dedans : l'objet, ce qu'un cubion contient, un coffre plein… */
    private static void noms(Tag t, Set<String> l) { if (t instanceof CompoundTag c) c.getAllKeys().forEach(k -> noms(c.get(k), l)); else if (t instanceof ListTag x) x.forEach(k -> noms(k, l)); else if (t instanceof StringTag s && l.size() < 256 && Catalogue.venues().containsKey(s.getAsString())) l.add(s.getAsString()); }
    private static Tag renommer(Tag t, Map<String, String> m) {
        if (t instanceof CompoundTag c) { CompoundTag o = new CompoundTag(); for (String k : c.getAllKeys()) { Tag v = renommer(c.get(k), m); if (k.equals("nexus:origine") && v instanceof CompoundTag n && c.get(k) instanceof CompoundTag a && a.contains("id")) n.put("id", a.get("id").copy()); /* ce que c'est vraiment ne change jamais de nom */ o.put(k, v); } return o; }
        if (t instanceof ListTag x) { ListTag o = new ListTag(); x.forEach(k -> o.add(renommer(k, m))); return o; }
        return t instanceof StringTag s && m.containsKey(s.getAsString()) ? StringTag.valueOf(m.get(s.getAsString())) : t.copy();
    }
    /** @param doute l'autre l'a peut-être déjà reçu : on redemande jusqu'à savoir, sans jamais le rendre */
    static void envoyer(Path p, int essai, boolean doute) {
        Voisins.plusTard(() -> {
            boolean d = doute;
            try {
                byte[] b = Files.readAllBytes(p); CompoundTag t = Voisins.lire(b); Adresse a = Adresse.CODEC.parse(NbtOps.INSTANCE, t.get("vers")).getOrThrow();
                Voisins.Voisin v = Voisins.tous().stream().filter(x -> x.id.equals(a.univers())).findFirst().orElse(null);
                if (v != null) {
                    var r = Voisins.demander(v, "/voyageur", b);
                    if (r.code() == 200) { Demenage.partir(t.getCompound("donnees")); Sortis.livre(t.getCompound("donnees"), v.signe()); Files.delete(p); return; }
                    if (r.code() == 409) { rendre(p, t, r.texte()); return; }
                    d = true;
                }
            } catch (ConnectException e) { if (!d && essai >= 5) { try { rendre(p, Voisins.lire(Files.readAllBytes(p)), "ne répond pas"); return; } catch (IOException x) { JOURNAL.error("journal", x); } } }
            catch (Exception e) { d = true; JOURNAL.info("Voyage {} : pas de réponse sûre, on redemande ({})", p.getFileName(), e.toString()); }
            envoyer(p, essai + 1, d);
        }, essai == 0 ? 0 : Math.min(30, 1L << Math.min(essai, 5)));
    }
    /** Refusé : il réapparaît d'où il vient, par le même journal que les arrivées. */
    private static void rendre(Path p, CompoundTag t, String pourquoi) {
        JOURNAL.info("{} revient : {}", t.getString("nom"), pourquoi); t.putBoolean("rendu", true);
        serveur.execute(() -> { try { Origine.verifier(t); t.put("vers", t.get("retour")); arriver(t, Univers.id()); Files.deleteIfExists(p); } catch (Exception e) { JOURNAL.error("Voyageur gardé dans {}", p, e); } });
    }

    /** Sur la même machine : la dimension d'arrivée décide aussi. Un mob d'ailleurs prend un corps, un corps redevient lui-même là où rien n'est prévu. */
    static Entity changer(ServerLevel l, Entity e) {
        if (!(e instanceof Mob m) || !e.getPassengers().isEmpty()) return e; Entity neuf;
        if (e instanceof Corps c) {
            if (c.origine() == null || Univers.comportement(c.id(), l) != null) { c.revivre(); return e; }
            CompoundTag b = c.origine().copy(); neuf = EntityType.create(b, l).orElse(null); if (neuf == null) return e;
        } else {
            String id = EntityType.getKey(e.getType()).toString(); if (Univers.comportement(id, l) == null || m.isLeashed()) return e;
            CompoundTag b = new CompoundTag(); if (!e.save(b)) return e; Corps c = new Corps(Registre.CORPS.get(), l); c.devenir(id, e.getName().getString(), b); neuf = c;
        }
        neuf.setUUID(UUID.randomUUID()); neuf.moveTo(e.getX(), e.getY(), e.getZ(), e.getYRot(), e.getXRot()); e.discard(); l.addFreshEntity(neuf); return neuf;
    }

    // --- arrivée ------------------------------------------------------------------------------------------------------
    static Voisins.Reponse recevoir(MinecraftServer s, Voisins.Voisin v, byte[] b) throws Exception {
        String de = v.id; CompoundTag t = Voisins.lire(b); for (String k : List.of("rendu", "perime")) t.remove(k); Origine.verifier(t);
        return s.submit(() -> { try { return arriver(t, de); } catch (IOException e) { throw new CompletionException(e); } }).get(10, TimeUnit.SECONDS);
    }
    static Voisins.Reponse arriver(CompoundTag t, String de) throws IOException {
        String n = UUID.fromString(t.getString("numero")).toString(); Path p = dossier.resolve("arrives/" + n + ".nbt"); 
        if (Files.exists(p) || Files.exists(dossier.resolve("arrives/" + n + ".ok"))) return new Voisins.Reponse(200, "déjà là");
        if (Anciens.est(t)) { ecrire(p, Voisins.octets(t)); Anciens.rattraper(t.getUUID("joueur")); return new Voisins.Reponse(200, "ok"); } // parti d'ici avant la 0.34
        Adresse a = Adresse.CODEC.parse(NbtOps.INSTANCE, t.get("vers")).result().orElse(null); ServerLevel l = a != null && a.bonne() && a.ici() ? serveur.getLevel(a.cle()) : null;
        if (t.getInt("v") != 1) return new Voisins.Reponse(409, "version inconnue"); if (l == null) return new Voisins.Reponse(409, "cette dimension n'existe pas");
        if (!t.getBoolean("rendu") && !Acces.entrer(a.dimension(), t.getString("sorte"))) return new Voisins.Reponse(409, "cette porte n'entre pas ici");
        Voisins.Voisin loin = Voisins.voisin(de); boolean inconnu = loin != null && loin.cle != null; String trop = Voisins.trop(loin, a, false); if (trop != null) return new Voisins.Reponse(409, trop);
        t.putString("par", de); t.putUUID("entite", UUID.randomUUID()); if (t.getCompound("defs").size() > 1024) return new Voisins.Reponse(409, "trop de pièces"); adopter(t); String cle = loin == null ? "" : Objects.requireNonNullElse(loin.signe(), "");
        Entity e = creer(l, a, t); if (e == null) return new Voisins.Reponse(409, "impossible ici");
        // d'un univers qu'on n'a pas choisi : des objets et des bêtes, pas un wagon à commandes ni une charge allumée
        if (inconnu && !(e instanceof ItemEntity) && !e.getSelfAndPassengers().allMatch(x -> x instanceof Mob)) return new Voisins.Reponse(409, "seuls les objets et les mobs entrent ici");
        // ce serveur l'effacerait aussitôt : mieux vaut le renvoyer chez lui
        if (e instanceof net.minecraft.world.entity.animal.Animal && !serveur.isSpawningAnimals() || l.getDifficulty() == net.minecraft.world.Difficulty.PEACEFUL && e.getType().getCategory() == MobCategory.MONSTER && !t.getBoolean("rendu")) return new Voisins.Reponse(409, "il ne survivrait pas ici");
        // seulement maintenant qu'il entre : ce qu'une bête porte est d'ici
        if (!(e instanceof ItemEntity) && Numeros.contient(t.getCompound("donnees"))) { Sejour.bete(serveur, t.getCompound("donnees"), cle, Sejour.ARRIVE); e = creer(l, a, t); if (e == null) return new Voisins.Reponse(409, "impossible ici"); }
        ecrire(p, Voisins.octets(t)); if (e instanceof ItemEntity o) accueillir(l, o, cle, Sejour.ARRIVE); apparaitre(l, e, n); return new Voisins.Reponse(200, "ok");
    }
    /** Fait connaître ses pièces à ce monde. Le même nom avec un autre dessin reste à part, sous « nom--empreinte ». */
    static void adopter(CompoundTag t) {
        Map<String, String> m = new HashMap<>(); CompoundTag d = t.getCompound("defs");
        // une pièce que ce mod ne sait pas lire devient un souvenir : le reste passe toujours
        for (String k : d.getAllKeys()) try { m.put(k, Univers.adopter(k, com.google.gson.JsonParser.parseString(d.getString(k)).getAsJsonObject())); } catch (RuntimeException e) { JOURNAL.warn("Pièce illisible {} : {}", k, e.toString()); m.put(k, Univers.souvenir(k, k)); }
        if (!m.isEmpty()) { Univers.annoncer(); t.put("donnees", renommer(t.get("donnees"), m)); } if (m.containsKey(t.getString("id"))) t.putString("id", m.get(t.getString("id")));
    }
    /** null : quelque chose, dedans ou dessus, ne se lit pas ici. */
    private static ItemStack entier(ServerLevel l, CompoundTag b) { return ItemStack.CODEC.parse(l.registryAccess().createSerializationContext(NbtOps.INSTANCE), b).result().orElse(null); }
    /** La même pile, avec ce qui y est rangé passé par f. */
    static CompoundTag dedans(CompoundTag b, java.util.function.UnaryOperator<CompoundTag> f) {
        CompoundTag k = b.getCompound("components"); CompoundTag r = null; for (String n : List.of("minecraft:container", "minecraft:bundle_contents", "minecraft:charged_projectiles")) { ListTag x = k.getList(n, Tag.TAG_COMPOUND), y = new ListTag(); if (x.isEmpty()) continue; boolean cases = n.endsWith("container");
            for (Tag t : x) { CompoundTag c = (CompoundTag) t; if (cases) { CompoundTag o = c.copy(); o.put("item", f.apply(c.getCompound("item"))); y.add(o); } else y.add(f.apply(c)); } if (r == null) r = b.copy(); r.getCompound("components").put(n, y); }
        return r == null ? b : r;
    }
    /** Un souvenir repart comme ce qu'il est vraiment, où qu'il soit rangé. */
    static CompoundTag reveil(CompoundTag s) {
        CompoundTag c = s.getCompound("components"); if (!c.contains("nexus:origine")) return dedans(s, Voyage::reveil); CompoundTag o = c.getCompound("nexus:origine").copy(); if (c.contains("nexus:cachet")) { CompoundTag k = o.getCompound("components"); k.put("nexus:cachet", c.get("nexus:cachet").copy()); o.put("components", k); } o.putInt("count", s.getInt("count")); if (s.contains("Slot")) o.put("Slot", s.get("Slot").copy()); return o;
    }
    /** Un objet d'un mod absent ici devient un souvenir, avec ses données intactes. */
    static ItemStack objet(ServerLevel l, CompoundTag b, String id, String nom) {
        if (b.isEmpty()) return ItemStack.EMPTY; ItemStack s = entier(l, b); if (s != null) return s;
        // une boîte d'ici où est rangé quelque chose d'ailleurs : elle reste une boîte, seul ce qu'elle contient devient un souvenir. Le jeu, lui, la viderait sans le dire
        CompoundTag c = dedans(b, x -> entier(l, x) != null ? x : objet(l, x, x.getString("id"), x.getString("id")).save(l.registryAccess()) instanceof CompoundTag y ? y : x); if (!c.equals(b) && entier(l, c) instanceof ItemStack y) return y;
        s = CadreBE.objet(Univers.souvenir(id, nom)); s.set(Registre.ORIGINE.get(), CustomData.of(b)); Origine.devenir(b.copy(), s); s.setCount(Math.clamp(b.getInt("count"), 1, 64)); return s;
    }
    private static Entity creer(ServerLevel l, Adresse a, CompoundTag t) {
        Vec3 v = Porte.arrivee(l, a); CompoundTag b = t.getCompound("donnees"); String id = t.getString("id"), nom = t.getString("nom"); if (nom.length() > 64) nom = nom.substring(0, 64); Entity e;
        if (t.getString("genre").equals("objet")) {
            ItemStack s = objet(l, b, id, nom);
            ItemEntity o = new ItemEntity(l, v.x, v.y + .2, v.z, s, 0, .15, .12); o.setPickUpDelay(20); e = o; e.setUUID(t.getUUID("entite"));
        } else if (!b.getString("id").equals("nexus:corps") && Univers.comportement(id, l) != null || !BuiltInRegistries.ENTITY_TYPE.containsKey(ResourceLocation.parse(b.getString("id")))) {
            Corps c = new Corps(Registre.CORPS.get(), l); c.devenir(id, nom, b); c.moveTo(v.x, v.y, v.z, 0, 0); e = c; e.setUUID(t.getUUID("entite"));
        } else {
            e = EntityType.loadEntityRecursive(b, l, x -> { x.moveTo(v.x, v.y, v.z, x.getYRot(), x.getXRot()); return x; }); if (e == null || e instanceof Player) return null;
            for (Entity x : e.getSelfAndPassengers().toList()) if (l.getEntity(x.getUUID()) != null) x.setUUID(UUID.randomUUID());
            t.putUUID("entite", e.getUUID()); e.setDeltaMovement(0, .1, .1);
        }
        return e;
    }
    /** Les exemplaires en trop tombent à côté, sans cachet. */
    private static void accueillir(ServerLevel l, ItemEntity o, String de, int mode) { ItemStack s = o.getItem().copy(); for (ItemStack x : Sejour.objet(serveur, s, de, mode)) { ItemEntity y = new ItemEntity(l, o.getX(), o.getY(), o.getZ(), x, 0, .15, .1); y.setPickUpDelay(20); y.setPortalCooldown(40); l.addFreshEntity(y); } o.setItem(s); }
    private static void apparaitre(ServerLevel l, Entity e, String n) {
        for (Entity x : e.getSelfAndPassengers().toList()) if (DISPARUS.remove(x.getUUID())) try { Files.deleteIfExists(dossier.resolve("disparus/" + x.getUUID())); } catch (IOException z) { JOURNAL.warn("journal", z); }
        l.getChunk(e.blockPosition()); e.getSelfAndPassengers().forEach(x -> x.setPortalCooldown(40)); l.addFreshEntityWithPassengers(e); FRAIS.put(n + "|" + Acces.nom(l), new int[1]);
    }
    private static void reprendre(Path p) throws IOException {
        CompoundTag t = Voisins.lire(Files.readAllBytes(p)); if (Anciens.est(t)) return; Adresse a = Adresse.CODEC.parse(NbtOps.INSTANCE, t.get("vers")).getOrThrow(); ServerLevel l = serveur.getLevel(a.cle()); if (l == null) return;
        BlockPos ou = BlockPos.containing(a.x(), 0, a.z()); l.getChunkSource().addRegionTicket(TicketType.PORTAL, new ChunkPos(ou), 3, ou); String n = p.getFileName().toString().replace(".nbt", "");
        serveur.tell(new net.minecraft.server.TickTask(serveur.getTickCount() + 100, () -> { })); ATTENTE.add(new Object[]{serveur.getTickCount() + 100, l, a, t, n});
    }
    private static final List<Object[]> ATTENTE = new ArrayList<>();
    static void tour() {
        Numeros.tour(serveur); Sejour.tour(serveur); if (serveur.getTickCount() % 200 == 0) Sortis.tour(); Passager.tour();
        if (ATTENTE.isEmpty()) return;
        for (var it = ATTENTE.iterator(); it.hasNext(); ) {
            Object[] o = it.next(); if (serveur.getTickCount() < (int) o[0]) continue; it.remove(); ServerLevel l = (ServerLevel) o[1]; CompoundTag t = (CompoundTag) o[3]; String n = (String) o[4];
            if (l.getEntity(t.getUUID("entite")) != null) { FRAIS.put(n + "|" + Acces.nom(l), new int[1]); continue; }
            Entity e = creer(l, (Adresse) o[2], t); if (e != null) { JOURNAL.info("{} avait disparu avec le plantage : il est refait", t.getString("nom")); if (e instanceof ItemEntity i) accueillir(l, i, "", Sejour.CORRIGE); apparaitre(l, e, n); }
        }
    }
    static void arreter() { ATTENTE.clear(); }
    private Voyage() {}
}
