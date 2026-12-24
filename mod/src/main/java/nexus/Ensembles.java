package nexus;

import com.google.gson.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.*;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.*;
import net.minecraft.world.item.*;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.LevelResource;

/** Les ensembles que propose l'univers d'ici (ensembles/ID.json), et leur prix : la somme de leurs pièces. Au magasin, leur nom commence par « = ». */
public final class Ensembles {
    /** rang : l'ordre au magasin. prix 0 : une pièce sans prix, il ne se vend pas. */
    public record Def(String id, CompoundTag nbt, int rang, int prix) {
        public Ensemble ensemble() { return Ensemble.de(donnee()); } public ItemStack objet() { ItemStack s = new ItemStack(Registre.ENSEMBLE.get()); s.set(Registre.DONNEES.get(), donnee()); return s; }
        private CustomData donnee() { CompoundTag t = new CompoundTag(); t.put("ensemble", nbt); return CustomData.of(t); }
    }
    static final int MAX = 200; private static volatile Map<String, Def> ici = Map.of(), ailleurs = Map.of();
    /** Tous ceux que ce monde a vendus un jour : une commande en route ne se perd pas si l'univers change. */ private static final Map<String, CompoundTag> CONNUS = new TreeMap<>(); private static Path registre; private static boolean aChiffrer;
    private static boolean loin() { return Seuil.derriere != null && !net.neoforged.fml.util.thread.EffectiveSide.get().isServer(); }
    static void sortir() { ailleurs = tous(); }
    /** Ceux d'ici, dans l'ordre du magasin. */
    public static Map<String, Def> tous() { if (aChiffrer && chezLui() && !loin()) chiffrer(); return loin() ? ailleurs : ici; }
    static void recevoir(List<Def> l) { Map<String, Def> m = new LinkedHashMap<>(); for (Def d : l) m.put(d.id, d); if (loin()) ailleurs = m; else if (!chezLui()) { aChiffrer = false; ici = m; } }
    /** Le serveur tourne dans ce programme : c'est lui qui tient la liste. */ private static boolean chezLui() { return Univers.serveur() != null && Univers.serveur().isRunning(); }
    public static boolean est(String cle) { return cle.startsWith("="); }
    static Def de(String cle) { return est(cle) ? tous().get(cle.substring(1)) : null; }
    static int prix(String cle) { Def d = de(cle); return d == null ? 0 : d.prix; }
    static String nom(String cle) { Def d = de(cle); return d == null ? cle.substring(1) : d.nbt.getString("nom"); }
    static ItemStack objet(String cle) { Def d = de(cle); if (d != null) return d.objet(); CompoundTag t = CONNUS.get(cle.substring(1)); return t == null ? ItemStack.EMPTY : new Def(cle, t, 0, 0).objet(); }

    // --- lire l'univers ------------------------------------------------------------------------------------------------------------------------
    static void demarrer(MinecraftServer s) {
        CONNUS.clear(); ici = Map.of(); registre = s.getWorldPath(LevelResource.ROOT).resolve("data/nexus_ensembles.json");
        if (Files.exists(registre)) try (Reader r = Files.newBufferedReader(registre)) { for (var e : JsonParser.parseReader(r).getAsJsonObject().entrySet()) CONNUS.put(e.getKey(), TagParser.parseTag(e.getValue().getAsString())); } catch (IOException | RuntimeException | com.mojang.brigadier.exceptions.CommandSyntaxException e) { throw new IllegalStateException(registre + " illisible : " + e.getMessage(), e); }
    }
    static void lire(Path d, String univers, Map<String, JsonObject> l) {
        if (!Files.isDirectory(d)) return; try (var s = Files.list(d)) { for (Path p : s.filter(x -> x.toString().endsWith(".json")).sorted().toList()) { String k = univers + ":" + p.getFileName().toString().replaceFirst("\\.json$", ""); if (!Univers.COMPLET.matcher(k).matches()) throw new IllegalStateException("ensemble « " + k + " » : nom refusé"); try (Reader r = Files.newBufferedReader(p)) { l.put(k, JsonParser.parseReader(r).getAsJsonObject()); } catch (JsonParseException | IllegalStateException e) { throw new IllegalStateException(p + " illisible : " + e.getMessage(), e); } } } catch (IOException e) { throw new UncheckedIOException(e); }
    }
    /** Une fois les pièces connues. Une erreur arrête, avec une phrase claire. */
    static void poser(Map<String, JsonObject> l) {
        if (l.size() > MAX) throw new IllegalStateException("trop d'ensembles : " + l.size()); List<Def> t = new ArrayList<>();
        l.forEach((k, o) -> { try { CompoundTag n = Ensemble.json(o); Ensemble.lire(n); if (n.getString("nom").isEmpty()) throw new IllegalStateException("il lui faut un nom"); t.add(new Def(k, n, o.has("rang") ? o.get("rang").getAsInt() : 100, 0)); } catch (RuntimeException e) { throw new IllegalStateException("ensemble « " + k + " » : " + e.getMessage(), e); } });
        t.sort(Comparator.comparingInt(Def::rang).thenComparing(Def::id)); Map<String, Def> m = new LinkedHashMap<>(); for (Def d : t) { m.put(d.id, d); CONNUS.put(d.id, d.nbt); } ici = m; aChiffrer = true; retenir();
    }
    private static void retenir() {
        if (registre == null || CONNUS.isEmpty()) return; JsonObject o = new JsonObject(); CONNUS.forEach((k, t) -> o.addProperty(k, t.toString())); byte[] b = o.toString().getBytes(StandardCharsets.UTF_8);
        try { if (Files.exists(registre) && Arrays.equals(Files.readAllBytes(registre), b)) return; Files.createDirectories(registre.getParent()); Path t = registre.resolveSibling("nexus_ensembles.tmp"); Files.write(t, b); Files.move(t, registre, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE); } catch (IOException e) { throw new UncheckedIOException(e); }
    }

    // --- ce que coûte une pièce ---------------------------------------------------------------------------------------------------------------------
    /** Les recettes ont pu changer : les prix se recalculent à la prochaine lecture. */ static void oublierPrix() { aChiffrer = true; }
    private static synchronized void chiffrer() { if (!aChiffrer) return; aChiffrer = false; Map<String, Integer> vus = couts(); Map<String, Def> m = new LinkedHashMap<>(); ici.forEach((k, d) -> { Ensemble e = d.ensemble(); long p = 0; if (e != null) for (var x : e.materiaux().entrySet()) { int c = vus.getOrDefault(x.getKey(), 0); if (c < 1) { com.mojang.logging.LogUtils.getLogger().warn("Ensemble {} : {} n'a ni prix ni recette, il ne se vend pas", k, x.getKey()); p = 0; break; } p += (long) c * x.getValue(); } m.put(k, new Def(k, d.nbt, d.rang, (int) Math.min(1_000_000_000, p))); }); ici = m; }
    /** Le prix de chaque pièce : le sien au magasin, sinon celui de ses composants, sinon sa recette la moins chère. */
    static Map<String, Integer> couts() {
        Map<String, Integer> m = new HashMap<>(); Set<String> l = new LinkedHashSet<>(); for (Def d : ici.values()) { Ensemble e = d.ensemble(); if (e != null) l.addAll(e.materiaux().keySet()); } Map<String, List<net.minecraft.world.item.crafting.CraftingRecipe>> r = new HashMap<>(); var s = Univers.serveur();
        for (var h : s.getRecipeManager().getAllRecipesFor(net.minecraft.world.item.crafting.RecipeType.CRAFTING)) if (!h.id().getPath().startsWith("ancien") && !h.value().isSpecial()) { ItemStack o = h.value().getResultItem(s.registryAccess()); if (!o.isEmpty()) r.computeIfAbsent(nomDe(o), k -> new ArrayList<>()).add(h.value()); }
        for (String k : l) m.put(k, (int) Math.ceil(cout(nomDe(CadreBE.objet(k)), r, new HashMap<>(), new HashSet<>()) - 1e-6)); return m;
    }
    /** « xiao_s3 », « atelier:fer » ou « minecraft:quartz ». */
    private static String nomDe(ItemStack s) { String p = s.get(Registre.ID_PIECE.get()); if (p != null) return p; var i = BuiltInRegistries.ITEM.getKey(s.getItem()); return i.getNamespace().equals("nexus") ? i.getPath() : i.toString(); }
    private static double cout(String k, Map<String, List<net.minecraft.world.item.crafting.CraftingRecipe>> r, Map<String, Double> vus, Set<String> pile) {
        Double la = vus.get(k); if (la != null) return la; int p = Catalogue.prix(k); if (p > 0) return p; var b = Catalogue.BIONS.get(k); if (b != null && !b.recette().isEmpty()) return b.cout();
        if (k.startsWith("minecraft:")) { Integer v = Magasin.RACHAT.get(k.substring(10)); if (v != null) return v; if (!r.containsKey(k) || pile.size() > 6) return 1; }
        if (Magasin.RACHAT.get("nexus:" + k) instanceof Integer v) return v; if (!pile.add(k)) return 1e9; double mieux = 1e9;
        for (var x : r.getOrDefault(k, List.of())) { double t = 0; for (var g : x.getIngredients()) { if (g.isEmpty()) continue; double m = 1e9; for (ItemStack s : g.getItems()) m = Math.min(m, cout(nomDe(s), r, vus, pile)); t += m; if (t >= mieux * 64) break; } mieux = Math.min(mieux, t / Math.max(1, x.getResultItem(Univers.serveur().registryAccess()).getCount())); }
        pile.remove(k); if (mieux >= 1e9) return k.startsWith("minecraft:") ? 1 : 0; mieux = Math.max(1, mieux); if (pile.isEmpty()) vus.put(k, mieux); return mieux;
    }

    // --- les gestes du joueur (EnsembleItem, la clé, l'écran) ------------------------------------------------------------------------------------------
    static Reseau.EnsemblesVus pourLeJeu() { return new Reseau.EnsemblesVus(List.copyOf(tous().values())); }
    /** La clé sur ce qui est monté : l'écran qui en fait un plan. */
    static void montrer(ServerPlayer j, net.minecraft.core.BlockPos p) {
        CompoundTag t = new CompoundTag(); for (boolean seul : new boolean[]{false, true}) try { t.put(seul ? "seul" : "tout", Ensemble.capturer(j.serverLevel(), p, seul, j.getDirection().getOpposite()).ecrire()); } catch (IllegalStateException e) { t.putString(seul ? "nonSeul" : "nonTout", e.getMessage()); }
        net.neoforged.neoforge.network.PacketDistributor.sendToPlayer(j, new Reseau.EnsembleVu(p, t));
    }
    /** quoi : 0 un plan de ce qui est monté là (n = 1 : ce bloc seul) ; 1 fabriquer ce que montre l'objet en main ; 2 copier son plan ; 3 le démonter dans le sac ; 4 fabriquer cet ensemble de l'univers, au magasin. */
    static void geste(ServerPlayer j, Reseau.EnsembleGeste g, boolean pres) {
        ItemStack s = j.getMainHandItem(); Ensemble e = Ensemble.de(s); String mot = null; boolean ensemble = s.is(Registre.ENSEMBLE.get()); if (j.isSpectator()) return;
        try { switch (g.quoi()) {
            case 0 -> { if (!j.level().isLoaded(g.pos()) || !j.canInteractWithBlock(g.pos(), 2) || !j.mayBuild()) return; mot = plan(j, Ensemble.capturer(j.serverLevel(), g.pos(), g.n() == 1, j.getDirection().getOpposite()), g.nom()); }
            case 1 -> { if (e != null) mot = e.fabriquer(j); }
            case 2 -> { if (e != null) mot = plan(j, e, e.nom()); }
            case 3 -> { if (e == null || !ensemble) return; List<ItemStack> l = e.demonter(); s.shrink(1); for (ItemStack o : l) Registre.donner(j, o); }
            case 4 -> { Def d = tous().get(g.nom()); if (d == null || !pres || d.ensemble() == null) return; mot = d.ensemble().fabriquer(j); }
            default -> { return; }
        } } catch (IllegalStateException x) { mot = x.getMessage(); }
        j.inventoryMenu.broadcastChanges(); if (mot != null) j.displayClientMessage(net.minecraft.network.chat.Component.literal(mot).withColor(0xFF9A3D), true); else j.level().playSound(null, j.blockPosition(), net.minecraft.sounds.SoundEvents.COPPER_TRAPDOOR_CLOSE, net.minecraft.sounds.SoundSource.PLAYERS, .7f, 1.4f);
    }
    /** Un plan coûte un papier, comme ceux de l'établi. */
    private static String plan(ServerPlayer j, Ensemble e, String nom) {
        nom = Plan.propre(nom, 48).strip(); if (nom.isEmpty()) return "Donne-lui un nom"; if (!j.hasInfiniteMaterials() && !Etabli.prendre(j, Map.of(Items.PAPER, 1))) return "Il manque : 1 papier"; Registre.donner(j, e.nommer(nom).objet(true)); return null;
    }
    private Ensembles() {}
}
