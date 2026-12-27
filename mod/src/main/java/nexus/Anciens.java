package nexus;

import com.google.gson.*;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;
import net.minecraft.nbt.*;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.*;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameRules;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * Avant la 0.73, un seul sac suivait le joueur, et chaque univers visité en gardait une copie. Il reste entier, UNE fois, dans l'univers où le joueur était en dernier ; ailleurs, la copie est retirée.
 *   qui le sait     le jeu du joueur (nexus/sacs/JOUEUR.sac, signé par le dernier univers), sinon l'heure de la dernière sauvegarde ici ; les voisins allumés disent s'ils l'ont déjà pris, ou vu plus tard
 *   une fois pris   l'univers le note, et le jeu aussi (JOUEUR.pris) : partout ailleurs, on sait qu'il n'est plus à prendre
 *   rien ne s'efface  ce qui est retiré ou recompté est d'abord écrit dans nexus_voyages/anciens-sacs/
 * L'univers où il est resté n'existe plus, ou ne s'ouvrira plus : /ancien-sac ici.
 * Tout le reste du sac partagé est au tag v0.71.0. Ce fichier et Sac s'en iront quand tous les mondes auront été ouverts une fois.
 */
final class Anciens {
    private static final org.slf4j.Logger JOURNAL = com.mojang.logging.LogUtils.getLogger();
    private static final List<String> SAC = List.of("Inventory", "EnderItems", "SelectedItemSlot", "XpLevel", "XpP", "XpTotal", "Health", "foodLevel", "foodSaturationLevel", "foodExhaustionLevel", "active_effects"), NOTES = List.of("nexus_sac", "nexus_main", "nexus_depart", "nexus_ancien");
    /** Ce que son jeu présente : le sac, ou la clé de l'univers qui l'a pris. */
    private record Venu(Sac sac, String pris) { String par() { return pris != null ? pris : sac.par; } long t() { Sac.Part p = sac == null ? null : sac.parts.get(sac.par); return p == null ? 0 : p.t(); } String nom() { Sac.Part p = sac == null ? null : sac.parts.get(sac.par); return p == null ? "" : p.nom(); } }
    private static final Map<UUID, Venu> VENUS = new ConcurrentHashMap<>(), AILLEURS = new ConcurrentHashMap<>(); private static final Set<UUID> EN_COURS = ConcurrentHashMap.newKeySet();
    private static MinecraftServer serveur; private static Path dossier;

    static void demarrer(MinecraftServer s, Path d) { serveur = s; dossier = d.resolve("anciens-sacs"); VENUS.clear(); AILLEURS.clear(); EN_COURS.clear(); }
    static void presenter(UUID u, byte[] b) { VENUS.remove(u); if (b.length == 64) { String k = new String(b, StandardCharsets.UTF_8); if (Lien.cleBonne(k)) VENUS.put(u, new Venu(null, k)); } else { Sac s = Sac.lire(b, u); if (s != null) VENUS.put(u, new Venu(s, null)); } }
    static void sortir(UUID u) { AILLEURS.remove(u); EN_COURS.remove(u); }

    // --- à qui est-il ? -------------------------------------------------------------------------------------------------------
    static void entrer(ServerPlayer j) {
        UUID u = j.getUUID(); CompoundTag n = Passager.note(j); Venu w = VENUS.remove(u); String moi = Origine.publique(); boolean copie = NOTES.subList(0, 3).stream().anyMatch(n::contains), parti = n.contains("nexus_depart"), rendu = n.getBoolean("nexus_ancien_pris");
        // un vieux fichier, sur un autre ordinateur : il est reparti d'ici depuis
        Venu v = w != null && !copie && w.par().equals(moi) && w.pris == null && w.t() < n.getLong("nexus_ancien_t") ? new Venu(null, "") : w;
        if (!copie) {
            if (v == null) return; if (v.pris != null) { if (!rendu) AILLEURS.put(u, v); return; } if (rendu) { marquer(j); return; } // son jeu n'a pas eu le temps de le noter
            if (!v.par().equals(moi)) { AILLEURS.put(u, v); dire(j, v, n); return; } // rien à lui ici : son sac l'attend là-bas
        }
        long t = n.getCompound("nexus_sac").getLong("t"); boolean ici = v == null ? !parti : v.par().equals(moi) || v.pris == null && !parti && v.t() < t; if (!ici) { retirer(j, v); return; } if (v != null && v.pris != null) { prendre(j, v); return; }
        List<Voisins.Voisin> l = Voisins.tous().stream().filter(x -> x.dims != null).toList(); if (l.isEmpty()) { prendre(j, v); return; } if (!EN_COURS.add(u)) return; Passager.figer(u, true);
        long mien = v != null && v.par().equals(moi) ? Math.max(t, v.t()) : t; JsonObject q = new JsonObject(); q.addProperty("joueur", u.toString()); q.addProperty("t", mien); byte[] b = q.toString().getBytes(StandardCharsets.UTF_8);
        Thread.ofVirtual().start(() -> {
            var r = l.stream().map(x -> CompletableFuture.supplyAsync(() -> { try { var a = Voisins.demander(x, "/ancien", b); return a.code() == 200 && a.texte().equals("ici") ? x : null; } catch (Exception e) { return null; } }, f -> Thread.ofVirtual().start(f)).completeOnTimeout(null, 4, TimeUnit.SECONDS)).toList();
            Voisins.Voisin la = r.stream().map(CompletableFuture::join).filter(Objects::nonNull).findFirst().orElse(null);
            serveur.execute(() -> { if (!EN_COURS.remove(u) || j.hasDisconnected()) return; Passager.figer(u, false); if (la == null) prendre(j, v); else retirer(j, new Venu(v == null ? null : v.sac, Objects.requireNonNullElse(la.signe(), ""))); });
        });
    }
    /** Un autre univers va le prendre : est-il déjà ici, ou l'a-t-on vu plus tard que lui ? */
    static Voisins.Reponse repondre(byte[] b) throws Exception {
        JsonObject q = JsonParser.parseString(new String(b, StandardCharsets.UTF_8)).getAsJsonObject(); UUID u = UUID.fromString(q.get("joueur").getAsString()); long t = q.get("t").getAsLong();
        return serveur.submit(() -> { try { ServerPlayer j = serveur.getPlayerList().getPlayer(u); CompoundTag n = j != null ? Passager.note(j) : Passager.note(Passager.absent(u)); return new Voisins.Reponse(200, n.getBoolean("nexus_ancien_pris") || !n.contains("nexus_depart") && n.getCompound("nexus_sac").getLong("t") > t ? "ici" : "non"); } catch (IOException e) { throw new CompletionException(e); } }).get(10, TimeUnit.SECONDS);
    }

    // --- il est à cet univers ----------------------------------------------------------------------------------------------------
    /** Le dernier compte : ce qu'il a ici, plus ce qui s'est passé ailleurs entre-temps d'après le sac de son jeu. */
    private static void prendre(ServerPlayer j, Venu v) {
        CompoundTag n = Passager.note(j); boolean copie = n.contains("nexus_sac"), etat = n.contains("nexus_depart"); CompoundTag d = photo(j, n), s = v == null || v.sac == null ? new CompoundTag() : v.sac.t; if (!garder(j, d, s)) return;
        // ce monde a tout oublié de lui : son jeu a gardé le sac
        if (!copie && !etat && !s.isEmpty()) { Voyage.adopter(s); remplir(j, s.getCompound("donnees"), true); }
        else {
            CompoundTag a = v == null || v.sac == null ? new CompoundTag() : s, defs = d.getCompound("defs"), ad = a.getCompound("defs"); Map<Long, Integer> cible = Sac.somme(d.getCompound("donnees"), n.getCompound("nexus_sac"), v == null || v.sac == null ? Map.of() : v.sac.parts, Origine.publique()); cible.values().removeIf(x -> x < 0);
            if (etat || n.contains("nexus_main") || !cible.equals(Sac.compter(d.getCompound("donnees")))) { Sac.ajuster(d.getCompound("donnees"), cible, a.getCompound("donnees")); for (String k : ad.getAllKeys()) if (!defs.contains(k)) defs.put(k, ad.get(k)); Voyage.adopter(d); remplir(j, d.getCompound("donnees"), etat); }
        }
        fini(j, "reste ici"); n.putBoolean("nexus_ancien_pris", true); serveur.getPlayerList().saveAll(); marquer(j);
    }
    private static void marquer(ServerPlayer j) { if (serveur.isSingleplayerOwner(j.getGameProfile())) Sac.pris(j.getUUID(), Origine.publique()); else if (j.connection.hasChannel(Reseau.Pris.T)) PacketDistributor.sendToPlayer(j, new Reseau.Pris(Origine.publique())); }

    // --- il est ailleurs : ici, il n'y avait qu'une copie ----------------------------------------------------------------------------
    private static void retirer(ServerPlayer j, Venu v) {
        CompoundTag n = Passager.note(j); if (!garder(j, photo(j, n), v == null || v.sac == null ? new CompoundTag() : v.sac.t)) return; if (j.containerMenu != j.inventoryMenu) j.closeContainer(); vider(j); n.putLong("nexus_ancien_t", n.getCompound("nexus_sac").getLong("t"));
        j.removeAllEffects(); if (j.isAlive()) j.setHealth(j.getMaxHealth()); j.getFoodData().setFoodLevel(20); j.getFoodData().setSaturation(5); fini(j, "est ailleurs, sa copie est retirée"); j.inventoryMenu.broadcastFullState(); serveur.getPlayerList().saveAll();
        if (v == null) v = new Venu(null, ""); AILLEURS.put(j.getUUID(), v); dire(j, v, n);
    }
    private static String ou(Venu v) { Voisins.Voisin x = v.par().isEmpty() ? null : Voisins.parSignature(v.par()); String nom = x != null ? x.nom : v.pris == null ? v.nom() : ""; return nom.isEmpty() ? "dans l'univers où tu jouais en dernier" : "chez « " + nom + " »"; }
    private static void dire(ServerPlayer j, Venu v, CompoundTag n) { if (n.getBoolean("nexus_ancien_dit")) return; n.putBoolean("nexus_ancien_dit", true); j.sendSystemMessage(Component.literal("Chaque univers garde maintenant ton inventaire chez lui. Celui que tu avais t'attend " + ou(v) + ". S'il n'existe plus : /ancien-sac ici").withColor(0xB7A6FF)); }
    /** La phrase à lui dire. `ici` : l'univers où il est resté ne s'ouvrira plus, le joueur le prend dans celui-ci. */
    static String demander(ServerPlayer j, boolean ici) {
        UUID u = j.getUUID(); CompoundTag n = Passager.note(j); if (n.getBoolean("nexus_ancien_pris")) return "Ton ancien inventaire est ici"; Venu v = AILLEURS.get(u); if (v == null) return "Pas d'ancien inventaire à retrouver"; if (!ici) return "Ton ancien inventaire est " + ou(v);
        Voisins.Voisin x = v.par().isEmpty() ? null : Voisins.parSignature(v.par()); if (x != null && x.dims != null) return "Il t'attend " + ou(v) + ", qui est allumé : va l'y chercher"; if (v.par().isEmpty()) return "Ce jeu ne sait pas où il est resté : reviens avec l'ordinateur où tu jouais en dernier"; if (v.pris != null) return "Il a déjà été repris " + ou(v);
        CompoundTag t = v.sac.t.copy();
        n.putBoolean("nexus_ancien_pris", true); AILLEURS.remove(u); Voyage.adopter(t); CompoundTag d = t.getCompound("donnees"); Map<Integer, ItemStack> l = new TreeMap<>(); for (String k : List.of("Inventory", "EnderItems")) { Map<Integer, ItemStack> m = new TreeMap<>(); lire(j, d.getList(k, Tag.TAG_COMPOUND), m); for (ItemStack s : m.values()) l.put(l.size(), s); } l.values().forEach(s -> Registre.donner(j, s)); j.giveExperiencePoints(Sac.points(d.getInt("XpLevel"), d.getFloat("XpP"))); if (j.experienceProgress > .999f) { j.setExperienceLevels(j.experienceLevel + 1); j.experienceProgress = 0; } // 12 niveaux restent 12, pas 11,99
        JOURNAL.info("Ancien sac de {} repris ici à sa demande", j.getScoreboardName()); serveur.getPlayerList().saveAll(); marquer(j); return "Le voilà";
    }

    // --- le sac, lu et posé ------------------------------------------------------------------------------------------------------
    private static void fini(ServerPlayer j, String quoi) { CompoundTag n = Passager.note(j); NOTES.forEach(n::remove); int k = 0; for (int i = 0; i < j.getInventory().getContainerSize(); i++) k += j.getInventory().getItem(i).getCount(); JOURNAL.info("Ancien sac de {} : il {}, {} objets sur lui", j.getScoreboardName(), quoi, k); }
    /** Ce qu'il y avait ici et ce que son jeu présentait, avant d'y toucher. false : ça ne s'écrit pas, on ne touche à rien. */
    private static boolean garder(ServerPlayer j, CompoundTag d, CompoundTag s) {
        try { CompoundTag t = new CompoundTag(); t.put("ici", d); t.put("jeu", s); t.put("note", Passager.note(j).copy()); Files.createDirectories(dossier); Voyage.ecrire(dossier.resolve(j.getUUID() + "-" + System.currentTimeMillis() + ".nbt"), Voisins.octets(t)); return true; }
        catch (IOException e) { JOURNAL.error("Ancien sac de {} : pas de copie possible, rien n'est changé", j.getScoreboardName(), e); return false; }
    }
    private static CompoundTag photo(ServerPlayer j, CompoundTag note) {
        if (note.contains("nexus_depart")) return note.getCompound("nexus_depart").copy(); // il était entre deux mondes : son sac est là
        CompoundTag b = new CompoundTag(), s = new CompoundTag(), t = new CompoundTag(), defs = new CompoundTag(); j.saveWithoutId(b); for (String k : SAC) if (b.contains(k)) s.put(k, b.get(k).copy());
        if (b.getFloat("Health") <= 0) { for (String k : List.of("Health", "foodLevel", "foodSaturationLevel", "foodExhaustionLevel", "active_effects")) s.remove(k); if (!serveur.getGameRules().getBoolean(GameRules.RULE_KEEPINVENTORY)) for (String k : List.of("XpLevel", "XpP", "XpTotal")) s.remove(k); }
        ListTag inv = s.getList("Inventory", Tag.TAG_COMPOUND); for (Tag x : note.getList("nexus_main", Tag.TAG_COMPOUND)) { CompoundTag c = (CompoundTag) x.copy(); c.putByte("Slot", (byte) 255); inv.add(c); } s.put("Inventory", inv);
        for (String k : List.of("Inventory", "EnderItems")) { ListTag l = s.getList(k, Tag.TAG_COMPOUND); for (int i = 0; i < l.size(); i++) l.set(i, Voyage.reveil(l.getCompound(i))); }
        t.put("donnees", Voyage.emballer(s, defs)); t.put("defs", defs); return t;
    }
    private static void vider(ServerPlayer j) { j.getInventory().clearContent(); j.getEnderChestInventory().clearContent(); j.setExperienceLevels(0); j.setExperiencePoints(0); j.totalExperience = 0; }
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
        for (Tag x : l) { CompoundTag c = ((CompoundTag) x).copy(); int k = c.getByte("Slot") & 255; c.remove("Slot"); String i = c.getCompound("components").getString("nexus:piece"); ItemStack s = Voyage.objet(j.serverLevel(), c, c.getString("id"), i.isEmpty() ? c.getString("id") : i); if (!s.isEmpty()) m.put(m.containsKey(k) || k == 255 ? 256 + m.size() : k, s); }
    }
    private Anciens() {}
}
