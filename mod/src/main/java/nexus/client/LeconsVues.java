package nexus.client;

import com.mojang.logging.LogUtils;
import java.io.*;
import java.nio.file.*;
import java.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.Connection;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.world.item.*;
import nexus.*;

/** Les scènes que ce joueur peut voir : celles du mod et des packs (assets/X/lecons), celles de l'univers où il est. Rien ne s'y exécute, voir Lecon. */
public final class LeconsVues {
    /** nom complet : espace:scene. */ record Carte(String cle, Lecon l) { String titre() { return Lecon.dit(l.titre, langue()); } String resume() { return Lecon.dit(l.resume, langue()); } /** Une scène voisine, dans le même espace si elle ne dit pas lequel. */ String voisine(String s) { return s.indexOf(':') >= 0 ? s : cle.substring(0, cle.indexOf(':') + 1) + s; } }
    private static volatile Map<String, Carte> packs = Map.of(); private static final Map<Connection, Map<String, Carte>> RECUES = new WeakHashMap<>();
    /** L'ordre du sommaire ; le reste, ce que des univers inventent, vient après. */
    static final List<String> THEMES = List.of("debuter", "assembler", "energie", "capteurs", "lumiere", "portes", "fabriquer", "bouger", "donnees", "porter");
    private static final List<String> NOMS = List.of("Débuter", "Assembler", "Énergie et chaleur", "Capteurs et contrôles", "Lumière et son", "Portes et failles", "Fabriquer et miner", "Ce qui bouge", "Radio, câbles, ordinateurs", "À porter");
    static String theme(String t) { int i = THEMES.indexOf(t); return i >= 0 ? NOMS.get(i) : t.isEmpty() ? "Autres" : t; }
    static String langue() { return Minecraft.getInstance().getLanguageManager().getSelected(); }

    static void recharger(ResourceManager r) {
        Map<String, Carte> m = new HashMap<>(); r.listResources("lecons", p -> p.getPath().endsWith(".json")).forEach((p, f) -> { String n = p.getPath().substring(7, p.getPath().length() - 5), cle = p.getNamespace() + ":" + n; if (m.size() >= 1000) return; try (InputStream i = f.open()) { byte[] b = i.readNBytes(Lecon.POIDS_MAX * 4); m.put(cle, new Carte(cle, Lecon.lire(n, new String(b, java.nio.charset.StandardCharsets.UTF_8)))); } catch (IOException | IllegalStateException e) { LogUtils.getLogger().warn("{} laissée de côté : {}", p, e.getMessage()); } });
        packs = Map.copyOf(m); oublier();
    }
    public static void recevoir(Lecons.Vues v, Connection c) {
        RECUES.keySet().removeIf(k -> k != c && !k.isConnected()); if (v.debut()) RECUES.remove(c); var m = RECUES.computeIfAbsent(c, k -> new HashMap<>());
        for (var s : v.liste()) if (m.size() < 200) try { int i = s.id().indexOf(':'); if (i < 1) continue; m.put(s.id(), new Carte(s.id(), Lecon.lire(s.id().substring(i + 1), Lecons.ouvrir(s.corps())))); } catch (IllegalStateException e) { LogUtils.getLogger().warn("Scène {} reçue, laissée de côté : {}", s.id(), e.getMessage()); } oublier();
    }

    // --- chercher ------------------------------------------------------------------------------------------------------------------------------------
    private static List<Carte> triees; private static Object avecP, avecE, avecC; private static void oublier() { triees = null; }
    /** Toutes, dans l'ordre ; pas celles dont une pièce n'existe pas dans cet univers. */
    static synchronized List<Carte> toutes() {
        var p = Catalogue.venues(); var e = Ensembles.tous(); var co = Minecraft.getInstance().getConnection(); Object c = co == null ? null : co.getConnection(); if (triees != null && p == avecP && e == avecE && c == avecC) return triees; avecP = p; avecE = e; avecC = c;
        Map<String, Carte> m = new HashMap<>(packs); if (c != null && RECUES.get(c) instanceof Map<String, Carte> r) m.putAll(r); List<Carte> l = new ArrayList<>(); for (Carte x : m.values()) if (LeconScene.possible(x.l)) l.add(x);
        l.sort(Comparator.<Carte>comparingInt(x -> { int i = THEMES.indexOf(x.l.theme); return i < 0 ? THEMES.size() : i; }).thenComparing(x -> THEMES.contains(x.l.theme) ? "" : x.l.theme).thenComparingInt(x -> x.l.rang).thenComparing(Carte::cle)); return triees = List.copyOf(l);
    }
    static Carte carte(String cle) { for (Carte c : toutes()) if (c.cle.equals(cle)) return c; return null; }
    /** Les scènes d'une pièce : d'abord celles qui la nomment, puis celles de son rayon (« #capteurs »). */
    static List<Carte> de(String sujet) {
        if (sujet == null || sujet.isEmpty()) return List.of(); List<Carte> l = new ArrayList<>(); String nu = sujet.startsWith("nexus:") ? sujet.substring(6) : sujet, f = Catalogue.bion(nu) == null ? null : "#" + Famille.vue(nu).name().toLowerCase(Locale.ROOT);
        for (Carte c : toutes()) if (c.l.sujets.contains(sujet)) l.add(c); if (f != null) for (Carte c : toutes()) if (c.l.sujets.contains(f) && !l.contains(c)) l.add(c); return l;
    }
    /** Le nom dont parlent les scènes : « atelier:lampe », « nexus:magasin », un ensemble de l'univers ; null : rien à en dire. */
    static String sujet(ItemStack s) {
        if (s.isEmpty()) return null; if (s.getItem() instanceof BionItem b) { String i = b.id(s); return i.isEmpty() ? null : complet(i); }
        if (s.getItem() instanceof EnsembleItem) { String n = Paquet.de(s).copyTag().getCompound("ensemble").getString("nom"); for (var d : Ensembles.tous().values()) if (d.nbt().getString("nom").equals(n)) return d.id(); return null; }
        return BuiltInRegistries.ITEM.getKey(s.getItem()).toString();
    }
    static String complet(String id) { return id.indexOf(':') >= 0 ? id : "nexus:" + id; }
    /** L'objet qu'un nom désigne ; vide : aucun. */
    static ItemStack objet(String s) {
        if (s.startsWith("#")) return ItemStack.EMPTY; String nu = s.startsWith("nexus:") ? s.substring(6) : s; if (Catalogue.bion(nu) != null) return CadreBE.objet(nu); var d = Ensembles.tous().get(s); if (d != null) return d.objet(); ResourceLocation r = ResourceLocation.tryParse(s); return r == null ? ItemStack.EMPTY : new ItemStack(BuiltInRegistries.ITEM.get(r));
    }
    static ItemStack image(Carte c) { for (String s : c.l.sujets) { ItemStack o = objet(s); if (!o.isEmpty()) return o; } return new ItemStack(Registre.TABLETTE.get()); }
    /** À voir ensuite : ce que la scène propose, puis celles qui parlent des mêmes pièces, puis la suivante du sommaire. */
    static List<Carte> ensuite(Carte c, int n) {
        Set<Carte> l = new LinkedHashSet<>(); for (String s : c.l.ensuite) { Carte x = carte(c.voisine(s)); if (x != null) l.add(x); } for (Carte x : toutes()) if (!Collections.disjoint(x.l.sujets, c.l.sujets)) l.add(x);
        var t = toutes(); int i = t.indexOf(c); for (int k = 1; k < t.size() && l.size() <= n; k++) l.add(t.get((i + k) % t.size())); l.remove(c); return l.stream().limit(n).toList();
    }

    // --- déjà vues, notées chez le joueur ---------------------------------------------------------------------------------------------------------------
    private static Set<String> vues; private static Path fichier() { return Minecraft.getInstance().gameDirectory.toPath().resolve("config/nexus-scenes-vues.txt"); }
    static boolean vue(Carte c) { if (vues == null) { vues = new LinkedHashSet<>(); try { if (Files.exists(fichier())) vues.addAll(Files.readAllLines(fichier())); } catch (IOException e) { LogUtils.getLogger().warn("Scènes vues : {}", e.toString()); } } return vues.contains(c.cle); }
    static void noter(Carte c) { if (vue(c)) return; vues.add(c.cle); try { Files.createDirectories(fichier().getParent()); Files.write(fichier(), vues); } catch (IOException e) { LogUtils.getLogger().warn("Scènes vues : {}", e.toString()); } }
    private LeconsVues() {}
}
