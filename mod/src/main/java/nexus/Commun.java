package nexus;

import java.io.IOException;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;
import net.minecraft.core.SectionPos;
import net.minecraft.nbt.*;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.*;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.*;

/**
 * L'inventaire commun de deux univers, seulement s'ils l'ont choisi tous les deux (Echanges, `synchroniser`). Inventaire, armure, coffre de l'Ender, expérience.
 * Une seule règle : l'inventaire n'est qu'à un endroit, et l'univers où le joueur entre va le chercher chez les autres (`/commun`, courrier signé). Le jeu du joueur n'y est pour rien : le tuer, ou changer d'ordinateur, n'y change rien.
 * Qui n'a rien choisi ne passe par rien d'ici : `sert` est faux, et chaque univers garde son inventaire (Passager).
 */
final class Commun {
    private static final org.slf4j.Logger JOURNAL = com.mojang.logging.LogUtils.getLogger();
    /** Compressé ; au-delà, il ne tient pas dans un courrier et reste où il est. */ private static final int MAX = 185_000;
    private static final List<String> CASES = List.of("Inventory", "EnderItems"); private static final String N = "nexus_commun", RESTE = "nexus_reste", GARDE = "nexus_garde";
    /** Un joueur qui est ici, ou qui arrive : à qui on a déjà demandé, quand redemander. */
    private static final class Suivi { final Set<String> repondu = new HashSet<>(), enCours = new HashSet<>(); int essai, touche; /** Il arrive : on demande déjà pour lui. Sinon, on ne fait que tirer au clair un ancien départ. */ boolean vient; long suite, depuis = System.currentTimeMillis(); boolean dit; ChunkPos lieu; }
    private record Lieu(ServerLevel l, long c) {}
    private static final Map<UUID, Suivi> SUIVIS = new HashMap<>(); private static final Map<UUID, Depot> FICHES = new HashMap<>();
    /** Les terrains où un joueur a pris ou rangé quelque chose : ils se sauvent avec lui quand son inventaire part. */ private static final Set<Lieu> TOUCHES = new LinkedHashSet<>();
    private static MinecraftServer serveur; private static Path dossier; private static volatile boolean sert;

    static void demarrer(MinecraftServer s, Path d) throws IOException { serveur = s; dossier = Files.createDirectories(d.resolve("commun")); SUIVIS.clear(); FICHES.clear(); TOUCHES.clear(); regler(); }
    /** Les réglages ont changé, ou un voisin a changé d'avis. */
    static void regler() { sert = Echanges.unCommun(); if (serveur != null) serveur.execute(() -> SUIVIS.values().forEach(s -> { s.repondu.clear(); s.suite = 0; s.essai = 0; })); }
    /** Les deux le veulent, et rien ne les sépare. */
    static boolean actif(Voisins.Voisin v) { return sert && v.commun && !v.scene && v.passe() && Echanges.de(v.id).synchroniser(); }

    // --- la fiche ------------------------------------------------------------------------------------------------------------
    private static Path fichier(UUID u) { return dossier.resolve(u + ".nbt"); }
    private static Depot fiche(UUID u) { return FICHES.computeIfAbsent(u, x -> { try { Path p = fichier(u); return Files.exists(p) ? Depot.lire(NbtIo.readCompressed(p, NbtAccounter.unlimitedHeap())) : new Depot(); } catch (IOException e) { throw new java.io.UncheckedIOException("La fiche de " + u + " ne se lit pas", e); } }); }
    /** Sur le disque avant d'agir. Si ça rate, rien n'a eu lieu : la fiche se relira. */
    private static void ecrire(UUID u, Depot f) throws IOException { try { Voyage.ecrire(fichier(u), Voisins.octets(f.ecrire())); } catch (IOException e) { FICHES.remove(u); throw e; } }
    private static ServerPlayer joueur(UUID u) { return serveur.getPlayerList().getPlayer(u); }
    private static CompoundTag note(UUID u) throws IOException { ServerPlayer j = joueur(u); return j != null ? Passager.note(j) : Passager.note(Passager.absent(u)); }

    // --- la photo d'un inventaire : {donnees, defs} --------------------------------------------------------------------------------
    /** `b` : un joueur tel qu'il se sauvegarde. */
    private static CompoundTag photo(CompoundTag b, CompoundTag note) {
        CompoundTag s = new CompoundTag(), t = new CompoundTag(), defs = new CompoundTag(); for (String k : List.of("XpLevel", "XpP", "SelectedItemSlot")) if (b.contains(k)) s.put(k, b.get(k).copy());
        // mort sans avoir réapparu : son inventaire est déjà par terre, son expérience aussi
        if (b.contains("Health") && b.getFloat("Health") <= 0 && !serveur.getGameRules().getBoolean(GameRules.RULE_KEEPINVENTORY)) { s.remove("XpLevel"); s.remove("XpP"); }
        for (String k : CASES) s.put(k, reveil(b.getList(k, Tag.TAG_COMPOUND))); s.put("Reste", reveil(note.getList(RESTE, Tag.TAG_COMPOUND))); t.put("donnees", Voyage.emballer(s, defs)); t.put("defs", defs); return t;
    }
    private static ListTag reveil(ListTag l) { ListTag r = new ListTag(); for (Tag x : l) r.add(Voyage.reveil((CompoundTag) x)); return r; }
    private static boolean vide(CompoundTag p) { CompoundTag d = p.getCompound("donnees"); return d.getList("Inventory", Tag.TAG_COMPOUND).isEmpty() && d.getList("EnderItems", Tag.TAG_COMPOUND).isEmpty() && d.getList("Reste", Tag.TAG_COMPOUND).isEmpty() && Sac.points(d.getInt("XpLevel"), d.getFloat("XpP")) == 0; }
    /** Tout ce qu'il a ici, arrivées pas encore versées comprises. */
    private static ListTag tout(UUID u, Depot f) throws IOException {
        ServerPlayer j = joueur(u); CompoundTag b; if (j != null) { Passager.ranger(j); mains(j); b = new CompoundTag(); j.saveWithoutId(b); } else b = Passager.absent(u); CompoundTag note = Passager.note(b); long n = note.getLong(N); ListTag l = new ListTag();
        if (!f.vider(n)) { CompoundTag p = photo(b, note); if (!vide(p)) l.add(p); } for (ListTag a : f.verser(n)) l.addAll(a); return l;
    }

    /** Ce qui lui reste au bout de la souris ou sur sa petite grille, faute de place, part avec le reste. */
    private static void mains(ServerPlayer j) { List<ItemStack> l = new ArrayList<>(); if (!j.inventoryMenu.getCarried().isEmpty()) l.add(j.inventoryMenu.getCarried().copy()); j.inventoryMenu.setCarried(ItemStack.EMPTY); for (int i = 1; i <= 4; i++) { var c = j.inventoryMenu.getSlot(i); if (!c.getItem().isEmpty()) l.add(c.getItem().copy()); c.set(ItemStack.EMPTY); } if (!l.isEmpty()) attendre(j, l); }

    // --- quelqu'un demande -----------------------------------------------------------------------------------------------------------
    /** {joueur, donne, vus, doutes} → {inconnus : jamais reçus} et, s'il a le droit : {ici : il joue ici} ou {id, sac} ou rien. */
    static Voisins.Reponse repondre(Voisins.Voisin v, byte[] b) throws Exception {
        CompoundTag q = Voisins.lire(b); UUID u = q.getUUID("joueur"); if (dossier == null) return new Voisins.Reponse(503, "pas prêt");
        // les coffres d'abord : ce qu'il y a pris ne doit pas y revenir avec une panne, maintenant qu'il l'emporte
        if (q.getBoolean("donne") && actif(v)) { List<ServerLevel> l = serveur.submit(() -> joue(u) ? List.<ServerLevel>of() : commune()).get(10, TimeUnit.SECONDS); for (ServerLevel w : l) w.getChunkSource().chunkMap.flushWorker(); }
        CompoundTag r = serveur.submit(() -> { try { return dire(v, u, q); } catch (IOException e) { throw new CompletionException(e); } finally { if (joueur(u) == null && !SUIVIS.containsKey(u)) FICHES.remove(u); } }).get(10, TimeUnit.SECONDS); return new Voisins.Reponse(200, Base64.getEncoder().encodeToString(Voisins.octets(r)));
    }
    /** Il joue vraiment ici : personne ne vide ses poches. Celui qui est en train de passer une porte n'est déjà plus là. */
    private static boolean joue(UUID u) { ServerPlayer j = joueur(u); return j != null && !Passager.entre(j); }
    private static CompoundTag dire(Voisins.Voisin v, UUID u, CompoundTag q) throws IOException {
        CompoundTag r = new CompoundTag(); Depot f = fiche(u); ListTag non = new ListTag(), dt = q.getList("doutes", Tag.TAG_STRING);
        // à un voisin avec qui on ne partage rien : on dit ce qu'on n'a jamais eu (il l'avait peut-être activé avant), sans rien écrire ni dire où est le joueur
        boolean lie = Echanges.de(v.id).synchroniser() || SUIVIS.containsKey(u); if (!lie) { for (Tag x : dt) if (non.size() < 64 && !f.vus.contains(x.getAsString())) non.add(x); r.put("inconnus", non); if (non.size() == dt.size()) return r; }
        else for (Tag x : dt) if (non.size() < 64 && f.jurer(x.getAsString())) non.add(x); if (lie && !non.isEmpty()) { ecrire(u, f); r.put("inconnus", non); }
        CompoundTag note = note(u); boolean a = q.getBoolean("donne") && actif(v) && !note.getBoolean(GARDE); if (joue(u)) { r.putBoolean("ici", true); return r; }
        Set<String> vus = new HashSet<>(); for (Tag x : q.getList("vus", Tag.TAG_STRING)) vus.add(x.getAsString()); f.su(v.id, vus); boolean repris = false; for (Tag x : q.getList("jures", Tag.TAG_STRING)) repris |= f.doutes(v.id).contains(x.getAsString()) && f.reprendre(x.getAsString(), note.getLong(N)); if (repris) ecrire(u, f); if (f.trouble(v.id)) { r.putBoolean("encore", true); SUIVIS.computeIfAbsent(u, x -> new Suivi()); chercher(u); } CompoundTag d = f.redire(v.id); if (d == null) {
            ListTag l = tout(u, f); if (l.isEmpty()) return r; if (!a) { r.putBoolean("reste", true); return r; }
            CompoundTag essai = new CompoundTag(); essai.put("sac", l); if (Voisins.octets(essai).length > MAX) { JOURNAL.warn("L'inventaire de {} est trop lourd pour changer d'univers : il reste ici", u); r.putBoolean("reste", true); return r; }
            Demenage.partir(l); d = f.partir(v.id, l, note.getLong(N)); ecrire(u, f); ServerPlayer j = joueur(u); if (j != null) { j.inventoryMenu.suppressRemoteUpdates(); vider(j); j.lastSentExp = j.totalExperience; note.putLong(N, f.k); sauver(j); } // son jeu montre encore son inventaire, le temps de passer
            JOURNAL.info("L'inventaire commun de {} part chez {}", u, v.nom);
        }
        r.putString("id", d.getString("id")); r.put("sac", d.getList("sac", Tag.TAG_COMPOUND)); return r;
    }

    // --- on demande ----------------------------------------------------------------------------------------------------------------------
    /** Il est sur le seuil : on va chercher son inventaire pendant que son jeu finit d'arriver. */
    static void prevoir(UUID u) { if (serveur != null) serveur.execute(() -> { if (utile(u)) { SUIVIS.computeIfAbsent(u, x -> new Suivi()).vient = true; chercher(u); } }); }
    static void entrer(ServerPlayer j) { UUID u = j.getUUID(); if (dossier == null || !utile(u)) return; Suivi s = SUIVIS.computeIfAbsent(u, x -> new Suivi()); s.depuis = System.currentTimeMillis(); s.suite = 0; appliquer(j); chercher(u); }
    /** Son jeu n'a pas pu passer : son inventaire revient, d'où qu'il soit rendu. */
    static void rate(ServerPlayer j) { j.inventoryMenu.resumeRemoteUpdates(); j.inventoryMenu.broadcastFullState(); SUIVIS.remove(j.getUUID()); entrer(j); }
    static void sortir(UUID u) { SUIVIS.remove(u); FICHES.remove(u); }
    /** Même éteinte, l'option doit finir ce qui était en route. */
    private static boolean utile(UUID u) { return sert || FICHES.containsKey(u) || Files.exists(fichier(u)); }
    private static void chercher(UUID u) {
        Suivi s = SUIVIS.get(u); if (s == null) return; s.suite = System.currentTimeMillis() + Math.min(10_000, 500L << Math.min(5, s.essai++)); Depot f = fiche(u); CompoundTag note; try { note = note(u); } catch (IOException e) { JOURNAL.warn("Joueur illisible", e); return; }
        for (Voisins.Voisin v : Voisins.tous()) {
            boolean a = actif(v) && !note.getBoolean(GARDE) && (joueur(u) != null || s.vient); List<String> d = f.doutes(v.id); if (!a && d.isEmpty() || v.dims == null || v.scene || s.repondu.contains(v.id) || !s.enCours.add(v.id)) continue;
            CompoundTag q = new CompoundTag(); ListTag x = new ListTag(), y = new ListTag(); d.forEach(i -> x.add(StringTag.valueOf(i))); f.vus.forEach(i -> y.add(StringTag.valueOf(i))); q.putUUID("joueur", u); q.putBoolean("donne", a); q.put("doutes", x); q.put("vus", y); ListTag z = new ListTag(); f.jures.forEach(i -> z.add(StringTag.valueOf(i))); q.put("jures", z);
            Thread.ofVirtual().start(() -> { CompoundTag r = null; try { var o = Voisins.demander(v, "/commun", Voisins.octets(q)); if (o.code() == 200) r = Voisins.lire(Base64.getDecoder().decode(o.texte())); } catch (Exception e) { JOURNAL.info("{} ne dit pas s'il a un inventaire : {}", v.id, e.toString()); } CompoundTag t = r; serveur.execute(() -> recevoir(u, v, d, t)); });
        }
    }
    private static void recevoir(UUID u, Voisins.Voisin v, List<String> doutes, CompoundTag r) {
        Suivi s = SUIVIS.get(u); if (s != null) s.enCours.remove(v.id); if (r == null) return; boolean ici = r.getBoolean("ici"), sac = r.contains("id");
        try {
            Depot f = fiche(u); long n = note(u).getLong(N); boolean neuf = false; Set<String> non = new HashSet<>(); for (Tag x : r.getList("inconnus", Tag.TAG_STRING)) non.add(x.getAsString());
            for (String d : doutes) if (non.contains(d)) neuf |= f.reprendre(d, n); else f.su(v.id, List.of(d)); neuf |= !doutes.isEmpty(); if (!ici && !r.getBoolean("reste") && !sac) f.oublier(v.id);
            if (sac) { boolean p = f.arriver(r.getString("id"), r.getList("sac", Tag.TAG_COMPOUND), n); neuf |= p; if (p) JOURNAL.info("L'inventaire commun de {} arrive de chez {}", u, v.nom); } if (neuf) ecrire(u, f);
        } catch (IOException | RuntimeException e) { FICHES.remove(u); JOURNAL.error("Inventaire commun de {} : pas pris, on redemandera", u, e); return; }
        ServerPlayer j = joueur(u); if (j != null) appliquer(j); if (s == null) return; if (sac) { s.essai = 0; chercher(u); } else if (!ici && !r.getBoolean("encore")) s.repondu.add(v.id); // il a peut-être encore quelque chose
    }

    // --- son inventaire suit la fiche ---------------------------------------------------------------------------------------------------------
    private static void appliquer(ServerPlayer j) {
        if (!j.isAlive() || Passager.entre(j)) return; Depot f = fiche(j.getUUID()); CompoundTag note = Passager.note(j); long n = note.getLong(N); if (!f.retard(n)) return;
        try {
            List<Pret> l = new ArrayList<>(); for (ListTag a : f.verser(n)) for (Tag x : a) l.add(lire(j, ((CompoundTag) x).copy())); // tout lire d'abord : si quelque chose casse, rien n'a bougé
            if (j.containerMenu != j.inventoryMenu) j.closeContainer(); if (f.vider(n)) vider(j); l.forEach(p -> verser(j, p)); note.putLong(N, f.k); j.inventoryMenu.resumeRemoteUpdates(); j.inventoryMenu.broadcastFullState(); j.lastSentExp = -1; // pas de sauvegarde à part : après une panne, il revient avec ses coffres, et la fiche lui redonne ceci
        } catch (RuntimeException e) { JOURNAL.error("L'inventaire commun de {} ne se verse pas ; il est gardé dans {}", j.getScoreboardName(), fichier(j.getUUID()), e); note.putLong(N + "_rate", f.k); }
    }
    private record Pret(Map<Integer, ItemStack> inv, Map<Integer, ItemStack> ender, List<ItemStack> reste, int xp, int main) {}
    private static Pret lire(ServerPlayer j, CompoundTag t) {
        Voyage.adopter(t); CompoundTag d = t.getCompound("donnees"); Pret p = new Pret(new TreeMap<>(), new TreeMap<>(), new ArrayList<>(), Sac.points(d.getInt("XpLevel"), d.getFloat("XpP")), Math.clamp(d.getInt("SelectedItemSlot"), 0, 8));
        for (String k : List.of("Inventory", "EnderItems", "Reste")) for (Tag x : d.getList(k, Tag.TAG_COMPOUND)) {
            CompoundTag c = ((CompoundTag) x).copy(); int s = c.getByte("Slot") & 255; c.remove("Slot"); String nom = c.getCompound("components").getString("nexus:piece"); ItemStack i = Voyage.objet(j.serverLevel(), c, c.getString("id"), nom.isEmpty() ? c.getString("id") : nom); if (i.isEmpty()) continue;
            if (k.equals("Inventory")) { int q = s < 36 ? s : s >= 100 && s < 104 ? s - 64 : s == 150 ? 40 : -1; if (q >= 0) p.inv.put(q, i); else p.reste.add(i); } else if (k.equals("EnderItems")) p.ender.put(s, i); else p.reste.add(i);
        }
        return p;
    }
    private static void vider(ServerPlayer j) { j.getInventory().clearContent(); j.getEnderChestInventory().clearContent(); j.inventoryMenu.setCarried(ItemStack.EMPTY); for (int i = 1; i <= 4; i++) j.inventoryMenu.getSlot(i).set(ItemStack.EMPTY); j.setExperienceLevels(0); j.setExperiencePoints(0); j.totalExperience = 0; Passager.note(j).remove(RESTE); }
    /** Chaque chose à sa place si elle est libre, sinon où il y en a. Ce qui ne tient nulle part attend (`Reste`), et entre dès qu'il fait de la place. */
    private static void verser(ServerPlayer j, Pret p) {
        var I = j.getInventory(); var E = j.getEnderChestInventory(); boolean nu = I.isEmpty(); List<ItemStack> l = new ArrayList<>(); p.inv.forEach((k, s) -> { if (I.getItem(k).isEmpty()) I.setItem(k, s); else l.add(s); }); p.ender.forEach((k, s) -> { if (k < E.getContainerSize() && E.getItem(k).isEmpty()) E.setItem(k, s); else { ItemStack r = E.addItem(s); if (!r.isEmpty()) l.add(r); } }); l.addAll(p.reste);
        if (nu) { I.selected = p.main; j.connection.send(new net.minecraft.network.protocol.game.ClientboundSetCarriedItemPacket(p.main)); } attendre(j, l);
        CompoundTag x = new CompoundTag(); Sac.points(x, (int) Math.min(Integer.MAX_VALUE / 2, (long) p.xp + Sac.points(j.experienceLevel, j.experienceProgress))); j.setExperienceLevels(x.getInt("XpLevel")); j.experienceProgress = x.getFloat("XpP"); j.totalExperience = x.getInt("XpTotal");
    }
    private static void attendre(ServerPlayer j, List<ItemStack> l) { CompoundTag n = Passager.note(j); ListTag r = n.getList(RESTE, Tag.TAG_COMPOUND); for (ItemStack s : l) { j.getInventory().add(s); if (!s.isEmpty()) r.add(s.save(j.registryAccess())); } if (r.isEmpty()) n.remove(RESTE); else n.put(RESTE, r); }
    private static void placer(ServerPlayer j) { CompoundTag n = Passager.note(j); if (!n.contains(RESTE) || j.getInventory().getFreeSlot() < 0) return; List<ItemStack> l = new ArrayList<>(); for (Tag x : n.getList(RESTE, Tag.TAG_COMPOUND)) ItemStack.parse(j.registryAccess(), x).ifPresent(l::add); n.remove(RESTE); attendre(j, l); }

    // --- les coffres et l'inventaire partent ensemble ---------------------------------------------------------------------------------------------
    private static void sauver(ServerPlayer j) { serveur.getPlayerList().playerIo.save(j); }
    private static int empreinte(ServerPlayer j) { int h = 31 * j.experienceLevel + Float.floatToIntBits(j.experienceProgress); var a = j.getInventory(); var b = j.getEnderChestInventory(); for (int i = 0; i < a.getContainerSize(); i++) h = h * 31 + pile(a.getItem(i)); for (int i = 0; i < b.getContainerSize(); i++) h = h * 31 + pile(b.getItem(i)); return h * 31 + pile(j.containerMenu.getCarried()); }
    private static int pile(ItemStack s) { return s.isEmpty() ? 0 : ItemStack.hashItemAndComponents(s) * 31 + s.getCount(); }
    private static void toucher(ServerPlayer j, Suivi s) {
        ChunkPos ici = j.chunkPosition(); int h = empreinte(j); if (h != s.touche) { s.touche = h; for (int a = -8; a <= 8; a += 8) for (int b = -8; b <= 8; b += 8) TOUCHES.add(new Lieu(j.serverLevel(), ChunkPos.asLong(SectionPos.blockToSectionCoord(j.getBlockX() + a), SectionPos.blockToSectionCoord(j.getBlockZ() + b)))); if (s.lieu != null) TOUCHES.add(new Lieu(j.serverLevel(), s.lieu.toLong())); if (TOUCHES.size() > 4096) commune(); } s.lieu = ici;
    }
    private static List<ServerLevel> commune() {
        if (TOUCHES.isEmpty()) return List.of(); long t0 = System.nanoTime(); int n = TOUCHES.size(); Set<ServerLevel> w = new LinkedHashSet<>(Set.of(serveur.overworld())); for (Lieu x : TOUCHES) { w.add(x.l); var c = x.l.getChunkSource().getChunkNow(ChunkPos.getX(x.c), ChunkPos.getZ(x.c)); if (c == null) continue; x.l.getChunkSource().chunkMap.save(c); x.l.entityManager.storeChunkSections(x.c, e -> { }); } TOUCHES.clear();
        for (ServerLevel l : w) l.getDataStorage().save(); serveur.getPlayerList().saveAll(); long ms = (System.nanoTime() - t0) / 1_000_000; if (ms > 40) JOURNAL.info("Sauvegarde commune : {} ms, {} terrains", ms, n); return List.copyOf(w);
    }

    static void tour() {
        if (SUIVIS.isEmpty() && !sert) return; int n = serveur.getTickCount(); long m = System.currentTimeMillis(); SUIVIS.entrySet().removeIf(e -> joueur(e.getKey()) == null && m - e.getValue().depuis > 60_000);
        for (ServerPlayer j : serveur.getPlayerList().getPlayers()) {
            Suivi s = SUIVIS.get(j.getUUID()); if (s == null) { if (sert && n % 20 == 0) entrer(j); continue; } if (Passager.entre(j)) continue; if (sert) toucher(j, s); if ((n + j.getId()) % 20 != 0) continue;
            if (Passager.note(j).getLong(N + "_rate") < fiche(j.getUUID()).k) appliquer(j); placer(j); if (m > s.suite) chercher(j.getUUID()); if (!s.dit && m - s.depuis > 4000) { s.dit = true; String t = ou(j.getUUID()); if (!t.isEmpty()) j.displayClientMessage(Component.literal(t).withColor(0xB7A6FF), true); }
        }
    }

    // --- dire, garder, forcer --------------------------------------------------------------------------------------------------------------------------
    /** Vide : il est ici. */
    static String ou(UUID u) {
        String c = fiche(u).chez(); if (c.isEmpty()) return ""; Voisins.Voisin v = Voisins.voisin(c); String nom = v == null ? c : v.nom; return v == null || v.dims == null ? "Ton inventaire est chez « " + nom + " », qui ne répond pas" : actif(v) ? "Ton inventaire est chez « " + nom + " »" : "Ton inventaire est resté chez « " + nom + " », qui ne le partage plus avec cet univers";
    }
    /** Le joueur choisit pour lui-même : son inventaire d'ici ne part plus, et rien n'y vient. */
    static String garder(ServerPlayer j, boolean oui) { CompoundTag n = Passager.note(j); if (oui) n.putBoolean(GARDE, true); else n.remove(GARDE); SUIVIS.remove(j.getUUID()); entrer(j); return oui ? "Ton inventaire d'ici reste ici" : sert ? "Ton inventaire te suit chez : " + suit() : "Cet univers ne partage pas l'inventaire"; }
    static String suit() { List<String> l = Voisins.tous().stream().filter(Commun::actif).map(v -> v.nom).toList(); return l.isEmpty() ? "personne pour l'instant" : String.join(", ", l); }
    /** Par l'hôte, quand l'autre univers n'existe plus : la copie d'ici redevient la vraie. S'il revient un jour, il en aura une aussi. */
    static String forcer(UUID u) throws IOException {
        Depot f = fiche(u); if (f.departs.isEmpty()) return "Son inventaire est ici"; String c = f.chez(); long n = note(u).getLong(N); for (CompoundTag d : List.copyOf(f.departs)) f.reprendre(d.getString("id"), n); ecrire(u, f); JOURNAL.warn("L'inventaire de {} est repris de force : {} en a peut-être une copie", u, c); ServerPlayer j = joueur(u); if (j != null) entrer(j); return "Repris ici. Si « " + c + " » revient, il en aura une copie";
    }
    private Commun() {}
}
