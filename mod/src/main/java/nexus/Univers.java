package nexus;

import com.google.gson.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.regex.Pattern;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.*;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.*;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * L'univers de ce serveur : un dossier (univers/ à côté du monde, ou -Dnexus.univers) fait de fichiers JSON. Voir docs/ARCHITECTURE.md.
 * Le mod n'apporte que les mécaniques ; ici on lit ce qu'un monde en fait. Rien d'ici ne s'exécute : ce sont des données.
 */
public final class Univers {
    /** Les mécaniques que ce mod sait faire. Une qui change en cassant prend le numéro suivant. */
    public static final Set<String> CAPACITES = Set.of("lecon@1", "capteur@1", "apparition@1", "frisson@1", "controle@1", "serrure@1", "affiche@1", "son@1", "geste@1", "piece@1", "effets@1", "signal@1", "tuyau@1", "magasin@1", "corps@1", "porte@1", "acces@1", "voyageur@1", "passager@1", "sons@1", "relais@1", "chacun@1", "ver@1", "depart@1", "montage@1", "multivers@1", "envoi@1", "remise@1", "machine@1", "reseau@1", "internet@1", "nid@1", "plan@1", "imprimer@1", "braser@1", "pcb@1", "chaine@1", "connecteur@1", "courant@1", "ensemble@1", "face@1", "tapis@1", "foreuse@1", "tri@1", "pince@1", "poseuse@1", "sceau@1", "rendu@1", "shader@1", "projection@1", "four@1", "comptoir@1", "chaleur@1", "tension@1", "liaison@1", "cerveau@1", "broches@1", "rayon@1", "robot@1", "ordi@1", "jeu@1", "eau@1", "vol@1", "tenue@1", "scan@1", "baby@1", "drone@1", "frappe@1", "inconnus@1", "bloc@1", "plante@1", "creature@1", "pesanteur@1", "ciel@1", "rencontre@1", "particules@1", "touche@1", "panorama@1");
    static final Pattern NOM = Pattern.compile("[a-z0-9][a-z0-9_-]{0,31}"), COMPLET = Pattern.compile("[a-z0-9][a-z0-9_-]{0,31}:[a-z0-9][a-z0-9_-]{0,63}");
    static final int BOITES_MAX = 256, APPARENCE_MAX = 24576, PIECES_MAX = 1000;

    /** Une pièce comme son fichier la décrit. `boites` est son apparence, nommée par son empreinte. */
    record Def(Catalogue.Bion bion, List<String> etiquettes, byte[] boites, String empreinte, JsonObject brut) {}
    /** Ce que ce monde sait dessiner : ses pièces, celles qu'il inclut, et toutes celles qui y sont un jour passées. */
    private static final Map<String, Def> CONNUES = new LinkedHashMap<>();
    /** Mémorisées par ce monde mais illisibles par ce mod (écrites par un plus récent) : inconnues ici, gardées telles quelles pour lui. */
    private static final Map<String, JsonObject> ILLISIBLES = new LinkedHashMap<>();
    /** Celles qui marchent ici : les siennes et les incluses. */
    private static final Set<String> ICI = new HashSet<>();
    /** id ou #étiquette → ce que cet univers en fait, à la place de leur effet d'origine. */
    private static final Map<String, Map<String, JsonObject>> ARRIVEES = new HashMap<>();
    /** Les règles de cette dimension : celles de son univers s'il est inclus ici (neant:neant suit le Néant), sinon les nôtres. */
    static Map<String, JsonObject> arrivees(Level l) { return ARRIVEES.getOrDefault(l == null ? id : l.dimension().location().getNamespace(), ARRIVEES.getOrDefault(id, Map.of())); }
    private static Map<String, String> dimensions = Map.of();
    private static String nom = "", id = "";
    private static Path registre;

    public static String id() { return id; }
    public static String nom() { return nom; }
    /** Cet univers a-t-il ses propres bions pour le courant ? Lu dans ses fichiers : les recettes arrivent avant lui. Alors les anciens blocs électriques n'ont plus de recette. */
    static boolean aSesBions() {
        List<Path> l = new ArrayList<>(List.of(dossier().resolve("pieces"))); try { if (Files.isDirectory(dossier().resolve("inclus"))) try (var s = Files.list(dossier().resolve("inclus"))) { s.forEach(p -> l.add(p.resolve("pieces"))); }
            for (Path d : l) if (Files.isDirectory(d)) try (var s = Files.list(d)) { for (Path p : s.filter(x -> x.toString().endsWith(".json")).toList()) if (Files.readString(p).contains("\"combustible\"")) return true; } } catch (IOException e) { throw new UncheckedIOException(e); } return false;
    }
    /** `{"type": "nexus:sans_bions"}` : la recette n'existe que dans un univers sans bions pour le courant. */
    record SansBions() implements net.neoforged.neoforge.common.conditions.ICondition {
        static final com.mojang.serialization.MapCodec<SansBions> CODEC = com.mojang.serialization.MapCodec.unit(new SansBions());
        @Override public boolean test(IContext c) { return !aSesBions(); }
        @Override public com.mojang.serialization.MapCodec<? extends net.neoforged.neoforge.common.conditions.ICondition> codec() { return CODEC; }
    }
    static Path dossier() { return Path.of(System.getProperty("nexus.univers", "univers")); }

    /** data/ de l'univers (recettes, dimensions, structures…) : un datapack ordinaire, toujours actif. */
    static void donnees(net.neoforged.neoforge.event.AddPackFindersEvent e) {
        if (e.getPackType() != net.minecraft.server.packs.PackType.SERVER_DATA) return; Path i = dossier().resolve("inclus");
        if (Files.isDirectory(i)) try (var s = Files.list(i)) { for (Path p : s.filter(Files::isDirectory).sorted().toList()) paquet(e, p, "nexus_inclus_" + p.getFileName()); } catch (IOException x) { throw new UncheckedIOException(x); }
        paquet(e, dossier(), "nexus_univers");
    }
    private static void paquet(net.neoforged.neoforge.event.AddPackFindersEvent e, Path d, String nom) {
        if (!Files.isDirectory(d.resolve("data"))) return;
        var lieu = new net.minecraft.server.packs.PackLocationInfo(nom, net.minecraft.network.chat.Component.literal("Univers"), net.minecraft.server.packs.repository.PackSource.BUILT_IN, Optional.empty());
        var meta = new net.minecraft.server.packs.repository.Pack.Metadata(net.minecraft.network.chat.Component.literal("Univers"), net.minecraft.server.packs.repository.PackCompatibility.COMPATIBLE, net.minecraft.world.flag.FeatureFlagSet.of(), List.of(), false);
        e.addRepositorySource(c -> c.accept(new net.minecraft.server.packs.repository.Pack(lieu, new net.minecraft.server.packs.PathPackResources.PathResourcesSupplier(d), meta, new net.minecraft.server.packs.PackSelectionConfig(true, net.minecraft.server.packs.repository.Pack.Position.TOP, false))));
    }

    // --- lecture ------------------------------------------------------------------------------------------------------
    /** Une erreur arrête le démarrage avec une phrase claire : un monde ouvert sans ses pièces les perdrait. */
    private static MinecraftServer serveur;
    static MinecraftServer serveur() { return serveur; }
    static boolean idBon(String i) { return NOM.matcher(i).matches() && !i.equals("nexus") && !i.equals("minecraft"); }
    static void demarrer(MinecraftServer s) {
        serveur = s;
        CONNUES.clear(); ILLISIBLES.clear(); registre = s.getWorldPath(LevelResource.ROOT).resolve("data/nexus_connues.json");
        if (Files.exists(registre)) for (var e : lire(registre).entrySet()) { JsonObject o = e.getValue().getAsJsonObject(); try { CONNUES.put(e.getKey(), def(e.getKey(), o)); } catch (RuntimeException x) { ILLISIBLES.put(e.getKey(), o); com.mojang.logging.LogUtils.getLogger().warn("Nexus : pièce mémorisée illisible, laissée de côté : {}", x.getMessage()); } }
        Ensembles.demarrer(s); Plans.demarrer(s, CONNUES); charger();
    }
    /** Relit le dossier. Tout est vérifié avant de remplacer quoi que ce soit. */
    static int charger() {
        Path d = dossier(); List<Lecons.Serree> scenes = new ArrayList<>(); Map<String, JsonObject> ens = new LinkedHashMap<>(); Map<String, Def> l = new LinkedHashMap<>(); Map<String, Map<String, JsonObject>> regles = new HashMap<>(); Map<String, Acces.Regle> acces = new HashMap<>(); Map<String, String> dims = new HashMap<>(); Set<String> creuser = new HashSet<>(); Map<String, JsonObject> rendus = new LinkedHashMap<>(); Map<String, Espace.Regle> vides = new HashMap<>(); Failles.Regle failles = Failles.Regle.BASE; boolean exige = false; List<Envoi.Garde> gardes = List.of(); String i = "", n = ""; List<ItemStack> depart = List.of(); Portail.Regle prix = Portail.Regle.BASE; Internet.Regle net = Internet.Regle.BASE; Plans.Regle plans = Plans.Regle.BASE; Ordi.Regle ordis = Ordi.Regle.BASE;
        String[] soi = Multivers.identite(serveur); if (soi != null) { i = soi[0]; n = soi[1]; }
        if (Files.exists(d.resolve("univers.json"))) {
            JsonObject u = lire(d.resolve("univers.json")); i = texte(u, "id", ""); n = texte(u, "nom", i); prix = Portail.Regle.lire(u); failles = Failles.Regle.lire(u); gardes = Envoi.lireGardes(u); net = Internet.lire(u); depart = lireDepart(u); plans = Plans.Regle.lire(u); ordis = Ordi.Regle.lire(u);
            exiger(NOM.matcher(i).matches() && !i.equals("nexus") && !i.equals("minecraft"), "univers.json : id refusé « " + i + " »");
            exiger(u.has("contrat") && u.get("contrat").getAsInt() == 1, "univers.json : ce mod parle le contrat 1");
            for (JsonElement c : liste(u, "requis")) exiger(CAPACITES.contains(c.getAsString()), "l'univers « " + i + " » a besoin de « " + c.getAsString() + " », que ce mod (" + Nexus.version() + ") n'a pas : mets-le à jour");
            pieces(d.resolve("pieces"), i, l); pieces(d.resolve("mobs"), i, l); Ensembles.lire(d.resolve("ensembles"), i, ens); Lecons.lire(d.resolve("lecons"), i, scenes); monde(u, i, regles, acces, dims); creuser.addAll(Foreuse.interdites(u)); vides.putAll(Espace.lire(u)); rendus.putAll(Rendus.lire(u, d)); for (JsonElement c : liste(u, "requis")) exige |= Set.of("rendu@1", "shader@1").contains(c.getAsString());
            // inclus/ID_UNIVERS/pieces : copiés par outils/univers.py, au commit noté dans inclus/verrou.json
            if (Files.isDirectory(d.resolve("inclus"))) try (var s = Files.list(d.resolve("inclus"))) { for (Path p : s.filter(Files::isDirectory).sorted().toList()) { pieces(p.resolve("pieces"), p.getFileName().toString(), l); pieces(p.resolve("mobs"), p.getFileName().toString(), l); Ensembles.lire(p.resolve("ensembles"), p.getFileName().toString(), ens); Lecons.lire(p.resolve("lecons"), p.getFileName().toString(), scenes); if (Files.exists(p.resolve("univers.json"))) { JsonObject v = lire(p.resolve("univers.json")); String w = p.getFileName().toString(); monde(v, w, regles, acces, dims); for (String x : Foreuse.interdites(v)) if (x.startsWith(w + ":")) creuser.add(x); Espace.lire(v).forEach((k, r) -> { if (k.startsWith(w + ":")) vides.putIfAbsent(k, r); }); Rendus.lire(v, p).forEach((k, r) -> { if (k.startsWith(w + ":")) rendus.putIfAbsent(k, r); }); } } } catch (IOException e) { throw new UncheckedIOException(e); }
        }
        exiger(l.size() <= PIECES_MAX, "trop de pièces : " + l.size()); l.put(Sceau.ID, def(Sceau.ID, Sceau.piece()));
        JsonObject t = Files.exists(d.resolve("univers.json")) ? lire(d.resolve("univers.json")) : new JsonObject(); /* un monde solo n'a pas de dossier univers */ JsonObject tic = t.has("tic") && t.get("tic").isJsonObject() ? t.getAsJsonObject("tic") : new JsonObject(); boolean suit = !tic.has("suit") || tic.get("suit").getAsBoolean(), accueille = !t.has("tic") || t.get("tic").isJsonObject() || t.get("tic").getAsBoolean(), libre = accueille && (!tic.has("libre") || tic.get("libre").getAsBoolean());
        Foreuse.interdites = Set.copyOf(creuser); Espace.poser(vides); Portail.regle = prix; Failles.regle = failles; Plans.regle = plans; Ordi.regle = ordis; Univers.depart = depart; Envoi.gardes = gardes; Acces.poser(acces); dimensions = Map.copyOf(dims); id = i; nom = n; Nid.annoter(serveur, l); CONNUES.putAll(l); ICI.clear(); ICI.addAll(l.keySet()); Programme.oublier(); Valeurs.oublier(); Commandes.oublier(); CONNUES.forEach((k, x) -> { if (Plans.est(x) || Trace.est(x) || Ouvrage.est(x)) activer(k, x); }); preparer(); Nid.oublierPuces(); Liaison.oublier(); Ordi.oublier(); Tenue.oublier(); ARRIVEES.clear(); ARRIVEES.putAll(regles); Internet.poser(net); Nid.suit = suit; Nid.accueille = accueille; Nid.libre = libre; publier(); retenir(); Ensembles.poser(ens); Lecons.poser(scenes); Rendus.poser(rendus, exige); Machines.toutRevoir(serveur); Toile.changer();
        return l.size();
    }
    /** Ce qu'un joueur trouve sur lui la première fois qu'il vient ; rien, si l'univers n'en dit rien. */
    private static List<ItemStack> depart = List.of();
    private static List<ItemStack> lireDepart(JsonObject u) {
        List<ItemStack> r = new ArrayList<>(); if (!u.has("depart")) return r; exiger(liste(u, "depart").size() <= 36, "depart : 36 piles au plus");
        for (JsonElement e : liste(u, "depart")) r.add(ItemStack.CODEC.parse(serveur.registryAccess().createSerializationContext(com.mojang.serialization.JsonOps.INSTANCE), e).getOrThrow(x -> new IllegalStateException("depart : " + e + " : " + x))); return r;
    }
    static void depart(Player j) { for (ItemStack s : depart) Registre.donner(j, s.copy()); }
    /** Ce qu'un univers dit de ses dimensions : qui passe, leur nom, et ce que deviennent les voyageurs. */
    private static void monde(JsonObject u, String i, Map<String, Map<String, JsonObject>> regles, Map<String, Acces.Regle> acces, Map<String, String> dims) {
        Map<String, JsonObject> m = new LinkedHashMap<>(); if (u.has("arrivees")) for (var e : u.getAsJsonObject("arrivees").entrySet()) { JsonObject o = e.getValue().getAsJsonObject(); effets(e.getKey(), o); comportements(e.getKey(), o); m.put(e.getKey(), o); }
        regles.put(i, m); boolean ici = i.equals(texte(lire(dossier().resolve("univers.json")), "id", ""));
        // un univers inclus ne règle que SES dimensions
        for (var e : Acces.lire(u).entrySet()) if (ici || e.getKey().startsWith(i + ":")) acces.put(e.getKey(), e.getValue());
        if (u.has("dimensions")) for (var e : u.getAsJsonObject("dimensions").entrySet()) if (ici || e.getKey().startsWith(i + ":")) dims.put(e.getKey(), couper(e.getValue().getAsString(), 48));
    }
    private static void pieces(Path d, String univers, Map<String, Def> l) {
        if (!Files.isDirectory(d)) return;
        try (var s = Files.list(d)) {
            for (Path p : s.filter(x -> x.toString().endsWith(".json")).sorted().toList()) { String k = univers + ":" + p.getFileName().toString().replaceFirst("\\.json$", ""); exiger(!l.containsKey(k), "deux fichiers pour « " + k + " »"); JsonObject o = lire(p); o.remove("glsl"); if (o.has("shader")) try { String g = Rendus.fichier(d.getParent(), o.get("shader").getAsString()), non = Glsl.lire(g).non(); exiger(non == null, "shader : " + non); o.addProperty("glsl", g); } catch (IllegalStateException e) { throw new IllegalStateException("pièce « " + k + " » : " + e.getMessage(), e); } l.put(k, def(k, o)); }
        } catch (IOException e) { throw new UncheckedIOException(e); }
    }
    static Def def(String k, JsonObject o) {
        try {
            exiger(COMPLET.matcher(k).matches(), "nom refusé");
            // un plan : tout le reste s'en déduit, et ce qu'on nous dit d'autre est oublié
            if (o.has("plan")) { Plan p = Plan.lire(o.getAsJsonObject("plan")); String non = Plan.refus(p); exiger(non == null, "" + non); o = p.piece(); }
            else if (o.has("libre")) o = Ouvrage.piece(o); else if (o.has("trace")) o = Trace.piece(o); else if (o.has("modele")) o = Modele.piece(o.getAsJsonObject("modele")); else if (o.has("electronique")) o = Electronique.piece(o.getAsJsonObject("electronique")); else if (o.has("pcb")) o = Circuit.piece(o);
            List<Integer> t = new ArrayList<>();
            if (o.get("mm").isJsonArray()) for (JsonElement e : o.getAsJsonArray("mm")) t.add(e.getAsInt()); else for (int i = 0; i < 3; i++) t.add(o.get("mm").getAsInt());
            exiger(t.size() == 3 && t.stream().allMatch(v -> v >= 1 && v <= 1024), "mm : un nombre, ou [largeur, hauteur, profondeur], de 1 à 1024");
            JsonArray b = o.getAsJsonArray("boites"), net = new JsonArray(); exiger(b != null && !b.isEmpty() && b.size() <= BOITES_MAX, "boites : de 1 à " + BOITES_MAX);
            for (JsonElement e : b) net.add(boite(e.getAsJsonArray(), t));
            JsonArray fin = liste(o, "detail"); if (!fin.isEmpty()) { exiger(fin.size() <= BOITES_MAX, "detail : " + BOITES_MAX + " boîtes au plus"); JsonArray d = new JsonArray(); for (JsonElement e : fin) d.add(boite(e.getAsJsonArray(), t)); JsonArray deux = new JsonArray(); deux.add(net); deux.add(d); net = deux; }
            // un circuit part avec son apparence : le jeu dessine ses pistes, et sait où vont les composants
            com.google.gson.JsonElement vu = net; if (o.has("pcb")) { JsonObject x = new JsonObject(); x.add("boites", net); x.add("pcb", o.get("pcb")); x.addProperty("brasee", o.has("brasee")); vu = x; }
            // son shader voyage avec elle ; refusé, il tombe et la pièce reste
            if (o.has("glsl")) { Glsl.Lu g = Glsl.lire(o.get("glsl").getAsString()); if (g.non() != null) { com.mojang.logging.LogUtils.getLogger().warn("Shader de {} refusé : {}", k, g.non()); o.remove("glsl"); } else { JsonObject x = vu instanceof JsonObject j ? j : new JsonObject(); x.add("boites", net); x.addProperty("glsl", g.texte()); vu = x; } }
            byte[] brut = vu.toString().getBytes(StandardCharsets.UTF_8); exiger(brut.length <= APPARENCE_MAX, "apparence trop lourde : " + brut.length + " octets");
            if (o.has("machine")) Machines.Role.lire(o.getAsJsonObject("machine")); if (o.has("mesure")) Capteurs.Regle.lire(o.getAsJsonObject("mesure")); if (o.has("commande")) Commandes.lire(o.getAsJsonObject("commande")); if (o.has("liaison")) Liaison.Fiche.lire(o.getAsJsonObject("liaison")); if (o.has("cerveau")) Cerveau.lire(o.getAsJsonObject("cerveau")); Broches.verifier(o); if (o.has("ordi")) Ordi.Role.lire(o.getAsJsonObject("ordi")); if (o.has("tenue")) Tenue.verifier(o); Imprimante.grammes(o); effets(k, o); comportements(k, o); String etat = texte(o, "etat", "idee"); exiger(Set.of("marche", "essai", "idee").contains(etat), "etat : marche, essai ou idee");
            List<String> tags = new ArrayList<>(); for (JsonElement e : liste(o, "etiquettes")) tags.add(e.getAsString());
            Famille.lire(k, o);
            var bion = new Catalogue.Bion(k, couper(texte(o, "nom", k), 48), etat, Collections.max(t), face(o, t), couper(texte(o, "effet", ""), 160), Map.of(), List.copyOf(t), false, Montage.lire(o, t), 0, o.has("outil") && o.get("outil").getAsBoolean(), false, Connecteur.lire(o, t), o.has("ossature") && o.get("ossature").getAsBoolean(), false, 0, null, o.has("affiche") ? Affiche.Dalle.lire(o.getAsJsonObject("affiche"), t) : null, Son.lire(o), Rayon.lire(o));
            if (o.has("plan") || o.has("modele") || o.has("electronique") || o.has("pcb")) o.remove("boites"); if (o.has("prix")) exiger(o.get("prix").getAsInt() >= 1 && o.get("prix").getAsInt() <= 1_000_000, "prix : de 1 à 1 000 000"); return new Def(bion, List.copyOf(tags), brut, empreinte(brut), o);
        } catch (IllegalStateException | NullPointerException | NumberFormatException | UnsupportedOperationException | ClassCastException e) { throw new IllegalStateException("pièce « " + k + " » : " + e.getMessage(), e); }
    }
    /** `"face": true` : elle se clipse sur le côté d'un cubion, comme les faces du mod. Son devant regarde le nord, sa profondeur est son épaisseur. */
    private static int face(JsonObject o, List<Integer> t) { if (!o.has("face") || !o.get("face").getAsBoolean()) return 0; exiger(t.get(2) <= 16, "face : 16 mm d'épaisseur au plus"); return t.get(2); }
    private static final Set<String> COMPORTEMENTS = new TreeSet<>(Set.of("paisible", "suit", "fuit", "defend", "attaque"));
    private static void comportements(String k, JsonObject o) { if (o.has("mob")) exiger(COMPORTEMENTS.contains(texte(o.getAsJsonObject("mob"), "comportement", "paisible")), k + " : comportement parmi " + String.join(", ", COMPORTEMENTS)); }
    private static JsonArray boite(JsonArray a, List<Integer> t) {
        JsonArray c = new JsonArray(); exiger(a.size() == 7 || a.size() == 8, "une boîte = [x0, y0, z0, x1, y1, z1, \"#rrvvbb\"] et à la fin 1 si elle s'allume, 2 si elle prend la teinte du filament, 3 si elle bouge pendant l'impression");
        for (int i = 0; i < 6; i++) { float v = a.get(i).getAsFloat(); exiger(v >= 0 && v <= t.get(i % 3), "une boîte dépasse de la pièce : " + a); c.add(v); }
        for (int i = 0; i < 3; i++) exiger(a.get(i).getAsFloat() < a.get(i + 3).getAsFloat(), "une boîte est plate ou à l'envers : " + a);
        String couleur = a.get(6).getAsString(); exiger(couleur.matches("#[0-9a-fA-F]{6}"), "couleur refusée : " + couleur); c.add(couleur); c.add(a.size() == 8 ? Math.clamp(a.get(7).getAsInt(), 0, 3) : 0); return c;
    }
    private static void effets(String k, JsonObject o) {
        for (JsonElement e : liste(o, "effets")) {
            JsonObject x = e.getAsJsonObject(); String q = texte(x, "quand", ""); exiger(q.equals("utiliser") || q.equals("signal") || q.equals("viser"), k + " : quand = utiliser, signal ou viser, pas « " + q + " »");
            exiger(liste(x, "fait").size() <= 16, k + " : 16 actions au plus");
            for (JsonElement a : liste(x, "fait")) { String n = texte(a.getAsJsonObject(), "action", ""); exiger(ACTIONS.contains(n), k + " : action inconnue « " + n + " » (il y a : " + String.join(", ", ACTIONS) + ")"); }
        }
    }
    private static JsonObject lire(Path p) { try (Reader r = Files.newBufferedReader(p)) { return JsonParser.parseReader(r).getAsJsonObject(); } catch (IOException | JsonParseException | IllegalStateException e) { throw new IllegalStateException(p + " illisible : " + e.getMessage(), e); } }
    private static void exiger(boolean b, String m) { if (!b) throw new IllegalStateException(m); }
    static String texte(JsonObject o, String k, String d) { return o.has(k) ? o.get(k).getAsString() : d; }
    static JsonArray liste(JsonObject o, String k) { return o.has(k) ? o.getAsJsonArray(k) : new JsonArray(); }
    static double nombre(JsonObject o, String k, double d, double max) { return o.has(k) ? Math.clamp(o.get(k).getAsDouble(), -max, max) : d; }
    private static String couper(String s, int n) { return s.length() <= n ? s : s.substring(0, n); }
    public static String empreinte(byte[] b) { try { return HexFormat.of().formatHex(java.security.MessageDigest.getInstance("SHA-256").digest(b)); } catch (java.security.NoSuchAlgorithmException e) { throw new IllegalStateException(e); } }

    /** Une pièce posée ne disparaît jamais parce que son fichier a disparu : le monde garde la description de tout ce qu'il a connu. */
    private static void retenir() {
        if (registre == null) return;
        JsonObject o = new JsonObject(); CONNUES.forEach((k, d) -> { if (!Plans.est(d) && !Modele.est(d) && !Electronique.est(d) && !Trace.est(d) && !Ouvrage.est(d) || ICI.contains(k) && !k.contains(":plan-") && !k.contains(":circuit-") && !k.contains(Ouvrage.LIBRE) && !Modele.est(d) && !Etabli.prototype(k)) o.add(k, d.brut); }); ILLISIBLES.forEach((k, x) -> { if (!CONNUES.containsKey(k)) o.add(k, x); }); byte[] b = o.toString().getBytes(StandardCharsets.UTF_8);
        try {
            if (Files.exists(registre) && Arrays.equals(Files.readAllBytes(registre), b)) return;
            Files.createDirectories(registre.getParent()); Path t = registre.resolveSibling("nexus_connues.tmp"); Files.write(t, b); Files.move(t, registre, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        } catch (IOException e) { throw new UncheckedIOException(e); }
    }
    /** Ce que cette pièce apporte à une machine, ici ; null : rien. Une pièce venue d'ailleurs n'est qu'un décor. */
    static Machines.Role role(String k) { Machines.Role r = roles.get(k); return r != null ? r : DU_MOD.get(k); }
    /** Les pièces du mod qui ont un rôle : le cadre d'un portail reçoit un câble ; la face batterie garde deux cellules 18650 (7,4 Wh). */
    private static final Map<String, Machines.Role> DU_MOD = Map.of(Catalogue.CADRE, Machines.Role.lire(JsonParser.parseString("{\"secteur\":true}").getAsJsonObject()), "face_batterie", Machines.Role.lire(JsonParser.parseString("{\"reserve\":{\"joules\":26640,\"sort\":50,\"entre\":20}}").getAsJsonObject()));
    /** La première pièce d'ici dont le rôle convient, ou null. */
    static String avec(java.util.function.Predicate<Machines.Role> q) { return roles.entrySet().stream().filter(e -> q.test(e.getValue())).map(Map.Entry::getKey).sorted().findFirst().orElse(null); }
    static Brasage.Fer fer() { String k = avec(r -> r.fer() != null); return k == null ? null : role(k).fer(); }
    private static volatile Map<String, Machines.Role> roles = Map.of();
    private static void publier() {
        Map<String, Catalogue.Bion> m = new LinkedHashMap<>();
        Map<String, Machines.Role> r = new HashMap<>(); for (String k : ICI) if (CONNUES.get(k).brut.has("machine")) r.put(k, Machines.Role.lire(CONNUES.get(k).brut.getAsJsonObject("machine"))); roles = Map.copyOf(r);
        CONNUES.forEach((k, d) -> m.put(k, publique(k, d)));
        Catalogue.venues = Collections.unmodifiableMap(m); Catalogue.prix(ventes());
        Circuit.oublier(); CONNUES.forEach((k, d) -> { if (Circuit.est(d)) Circuit.connaitre(k, Circuit.lire(d.brut.getAsJsonObject("pcb"))); });
    }
    /** Ce que le magasin vend en plus des composants : `prix` dans le fichier d'une pièce d'ici. */
    private static Map<String, Integer> ventes() { Map<String, Integer> m = new TreeMap<>(); for (String k : ICI) if (CONNUES.get(k).brut.has("prix")) m.put(k, CONNUES.get(k).brut.get("prix").getAsInt()); return m; }
    /** Les circuits d'ici, nus : ce qu'une fraise sait tailler. */
    static List<String> circuits() { return ICI.stream().filter(k -> Circuit.est(CONNUES.get(k)) && !Circuit.brasee(k) && !k.contains(":circuit-")).sorted().toList(); }
    static boolean ici(String k) { return ICI.contains(k); }

    /** Les pièces d'ici qu'on peut imprimer. */
    static List<String> imprimables() { return ICI.stream().filter(k -> CONNUES.get(k).brut.has("imprime")).sorted().toList(); }
    private static Catalogue.Bion publique(String k, Def d) { var b = d.bion; var x = roles.get(k); return new Catalogue.Bion(k, b.nom(), b.etat(), b.mm(), b.ep(), b.effet(), Map.of(), b.taille(), bouton(k) || b.rayon() > 0 && b.rayon() != Rayon.Geste.OEIL.ordinal() || Programme.cliquable(k) || d.brut.has("mesure") || d.brut.has("commande") || Ordi.cliquable(d.brut) || Liaison.cliquable(k) || Cerveau.cliquable(k) || Broches.genre(k).equals("bouton") || x != null && x.bouton(), b.montage(), 0, b.outil(), x != null && x.secteur(), b.connecteurs(), b.ossature(), x != null && x.combustible() > 0, Tenue.accueil(d.brut) > 0 ? Tenue.accueil(d.brut) : Liaison.memoire(k) ? 6 : x == null ? 0 : x.nature().appui() != null ? x.nature().appui().type().equals("patte") ? 8 : x.nature().appui().type().equals("helice") ? 15 : Set.of("chenille", "coussin").contains(x.nature().appui().type()) ? 10 : x.nature().appui().vole() ? 10 : x.nature().appui().type().equals("roue") ? 7 : 0 : x.nature().amarrage() ? Amarrage.PORT : !x.nature().jeu().isEmpty() ? BabyFoot.TABLE : x.nature().deplie().equals("ailes") ? 11 : x.nature().deplie().equals("tiges") ? 13 : x.nature().geste().equals("bras") ? 9 : x.tapis() != null ? x.tapis().tri() ? 2 : 1 : x.pince() ? 2 : x.comptoir() ? 5 : x.poseuse() ? 3 : x.foreuse() != null ? 4 : 0, x == null ? null : x.projecteur(), b.affiche(), b.son(), b.rayon()); }
    /** Un bion inventé marche-t-il ici ? Alors son comportement est prêt. */
    private static void activer(String k, Def d) { if (!Plans.ici(k) && !ICI.contains(k)) return; ICI.add(k); if (Plans.est(d)) Programme.inscrire(k, Plan.lire(d.brut.getAsJsonObject("plan"))); }
    /** Un circuit dessiné : nu et brasé, prêts tous les deux, et retenus. dire : les jeux connectés l'apprennent. */
    static void tracer(String k, JsonObject trace, boolean dire) {
        JsonObject o = new JsonObject(); o.add("trace", trace); for (boolean fini : new boolean[]{false, true}) { String q = fini ? Circuit.finie(k) : k; if (CONNUES.containsKey(q) && ICI.contains(q)) continue; if (fini) o.addProperty("brasee", true); Def d = def(q, o); apprendre(q, d); if (Circuit.est(d)) Circuit.connaitre(q, Circuit.lire(d.brut.getAsJsonObject("pcb"))); if (!fini) Plans.ecrire(q, d); if (dire) Plans.dire(q, d); }
    }
    /** Les électroniques des recettes du fer existent dès le départ : la table de travail et JEI les montrent. */
    private static void preparer() {
        for (String k : List.copyOf(ICI)) { Def d = CONNUES.get(k); if (!Circuit.est(d) || Circuit.brasee(k)) continue; String b = Circuit.finie(k); exiger(COMPLET.matcher(b).matches(), "nom de circuit trop long : " + k); CONNUES.put(b, def(b, Trace.est(d) ? Trace.brasee(d.brut) : Circuit.brasee(d.brut))); ICI.add(b); }
        for (String k : List.copyOf(ICI)) { JsonObject b = CONNUES.get(k).brut; if (!b.has("machine") || !b.getAsJsonObject("machine").has("fer")) continue; var f = Machines.Role.lire(b.getAsJsonObject("machine")).fer();
            for (var l : f.recettes().values()) { var x = Electronique.de(l, f.broches()); if (CONNUES.containsKey(x.id())) continue; JsonObject o = new JsonObject(); o.add("electronique", x.json()); Def d = def(x.id(), o); CONNUES.put(x.id(), d); Plans.ecrire(x.id(), d); } }
    }
    /** Une pièce de plus, sans relire ni renvoyer les autres. */
    static void apprendre(String k, Def d) { CONNUES.put(k, d); if (Plans.est(d) || Trace.est(d) || Ouvrage.est(d)) activer(k, d); Nid.oublierPuces(); Map<String, Catalogue.Bion> m = new LinkedHashMap<>(Catalogue.venues); m.put(k, publique(k, d)); Catalogue.venues = Collections.unmodifiableMap(m); }
    /** Un prototype rangé. */
    static void oublier(String k) { CONNUES.remove(k); ICI.remove(k); Programme.oublier(k); Nid.oublierPuces(); Map<String, Catalogue.Bion> m = new LinkedHashMap<>(Catalogue.venues); m.remove(k); Catalogue.venues = Collections.unmodifiableMap(m); }
    static Map<String, Def> connues() { return CONNUES; }

    // --- vers le jeu --------------------------------------------------------------------------------------------------
    static Reseau.Pieces pourLeJeu() { return new Reseau.Pieces(Catalogue.venues.keySet().stream().map(Univers::vue).toList()); }
    static Reseau.PieceVue vue(String k) { var b = Catalogue.venues.get(k); return new Reseau.PieceVue(b.id(), b.nom(), b.etat(), b.effet(), b.taille(), b.bouton(), b.outil(), b.secteur(), b.montage(), CONNUES.get(k).empreinte, Catalogue.prix(k), b.connecteurs(), b.ossature(), b.foyer(), b.ep(), b.accueil(), b.lampe(), b.affiche(), b.son(), b.rayon(), Famille.lire(k, CONNUES.get(k).brut).ordinal()); }
    /** Ce que ce monde sait dessiner lui-même. */
    static Map<String, byte[]> apparences() { Map<String, byte[]> m = new LinkedHashMap<>(); for (Def d : CONNUES.values()) if (d.boites.length > 0) m.put(d.empreinte, d.boites); return m; }
    static byte[] apparence(String e) { for (Def d : CONNUES.values()) if (d.empreinte.equals(e)) return d.boites; return null; }
    static void envoyer() { PacketDistributor.sendToAllPlayers(pourLeJeu()); PacketDistributor.sendToAllPlayers(Ensembles.pourLeJeu()); for (ServerPlayer j : serveur.getPlayerList().getPlayers()) Lecons.envoyer(j); }

    // --- les voyageurs --------------------------------------------------------------------------------------------------
    static Set<String> mobs() { Set<String> s = new TreeSet<>(); for (String k : ICI) if (CONNUES.get(k).brut.has("mob")) s.add(k); return s; }
    static Def connue(String k) { return CONNUES.get(k); }
    static String nomDe(String dim) { return dimensions.getOrDefault(dim, switch (dim) { case "minecraft:overworld" -> "Monde"; case "minecraft:the_nether" -> "Nether"; case "minecraft:the_end" -> "End"; default -> dim; }); }
    /** « atelier:balise--1a2b3c4d » : une balise d'une autre version, gardée à part. Son vrai nom est « atelier:balise ». */
    static String base(String k) { return k.replaceFirst("--[0-9a-f]{8}$", ""); }
    static String idDe(net.minecraft.world.item.ItemStack s) {
        var o = s.get(Registre.ORIGINE.get()); if (o != null) return o.copyTag().getString("id");
        String p = s.get(Registre.ID_PIECE.get()); return p != null ? p : BuiltInRegistries.ITEM.getKey(s.getItem()).toString();
    }
    /** Retient une pièce venue d'ailleurs. Rend le nom sous lequel ce monde la connaît. */
    static String adopter(String k, JsonObject o) {
        // un souvenir qui rentre chez lui : ici ce nom est celui d'une vraie chose
        ResourceLocation vrai = ResourceLocation.tryParse(k); if (vrai != null && (BuiltInRegistries.ITEM.containsKey(vrai) || BuiltInRegistries.ENTITY_TYPE.containsKey(vrai))) return k;
        exiger(CONNUES.size() < 4000, "ce monde connaît déjà trop de pièces"); Def d = def(k, o), la = CONNUES.get(k); if (la != null && la.empreinte.equals(d.empreinte)) return k;
        Nid.oublierPuces(); if (Trace.est(d)) { String n = Circuit.nue(k); if (n.startsWith(id + ":") ? n.equals(Trace.id(Trace.lire(d.brut.getAsJsonObject("trace")))) : n.contains(":circuit-") && la == null) { tracer(n, d.brut.getAsJsonObject("trace"), false); return k; } }
        boolean plan = Plans.est(d), modele = Modele.est(d), elec = Electronique.est(d), libre = Ouvrage.est(d), fichier = plan || modele || elec || libre;
        // un plan de chez nous qui revient après l'avoir perdu : son nom dit son contenu, donc on sait que c'est lui
        if (la == null && (elec ? k.equals(Electronique.lire(d.brut.getAsJsonObject("electronique")).id()) : !k.startsWith(id + ":") || plan && k.equals(Plans.nom(Plan.lire(d.brut.getAsJsonObject("plan")))) || libre && k.equals(Ouvrage.id(Ouvrage.lire(d.brut.getAsJsonObject("libre")))) || modele && k.equals(Modele.id(Modele.lire(d.brut.getAsJsonObject("modele")))))) { CONNUES.put(k, d); if (fichier) Plans.ecrire(k, d); if (plan || libre) activer(k, d); return k; }
        String autre = k + "--" + d.empreinte.substring(0, 8); if (!CONNUES.containsKey(autre)) { Def v = def(autre, o); CONNUES.put(autre, v); if (fichier) Plans.ecrire(autre, v); if (plan || libre) activer(autre, v); } return autre;
    }
    static void annoncer() { publier(); retenir(); envoyer(); }
    /** Un objet qu'aucun mod d'ici ne connaît : un petit paquet à son nom. */
    static String souvenir(String i, String n) {
        String k = i.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9_:-]", "-"); if (!COMPLET.matcher(k).matches()) k = "inconnu:objet"; if (CONNUES.containsKey(k)) return k;
        JsonObject o = JsonParser.parseString("{\"etat\":\"idee\",\"mm\":128,\"effet\":\"Un souvenir : il redeviendra lui-même en rentrant.\",\"boites\":[[0,0,0,128,112,128,\"#6b5a8c\"],[56,0,0,72,113,128,\"#e8dcff\"],[0,0,56,128,113,72,\"#e8dcff\"],[48,113,48,80,128,80,\"#e8dcff\"]]}").getAsJsonObject(); o.addProperty("nom", n);
        CONNUES.put(k, def(k, o)); annoncer(); return k;
    }
    /** Le comportement que cet univers donne à ce mob, ou null s'il n'a rien prévu. */
    static JsonObject comportement(String k, Level l) {
        Map<String, JsonObject> a = arrivees(l); JsonObject o = a.get(base(k)); Def d = CONNUES.get(k); if (o != null && o.has("mob")) return o.getAsJsonObject("mob");
        if (d != null) for (String t : d.etiquettes) if ((o = a.get("#" + t)) != null && o.has("mob")) return o.getAsJsonObject("mob");
        ResourceLocation r = ResourceLocation.tryParse(k); if (r != null && BuiltInRegistries.ENTITY_TYPE.containsKey(r)) for (var e : a.entrySet()) if (e.getKey().startsWith("#") && e.getKey().contains(":") && e.getValue().has("mob") && BuiltInRegistries.ENTITY_TYPE.get(r).is(net.minecraft.tags.TagKey.create(net.minecraft.core.registries.Registries.ENTITY_TYPE, ResourceLocation.parse(e.getKey().substring(1))))) return e.getValue().getAsJsonObject("mob");
        return ICI.contains(k) && d.brut.has("mob") ? d.brut.getAsJsonObject("mob") : null;
    }

    // --- ce que ça fait ici -------------------------------------------------------------------------------------------
    private static final Set<String> ACTIONS = new TreeSet<>(Set.of("signal", "son", "particules", "effet", "pousser", "envoyer", "remise"));
    static boolean eclaire(String k) { Def d = CONNUES.get(k); return d != null && d.brut.has("lumiere") && d.brut.get("lumiere").getAsBoolean() && ICI.contains(k); }
    private static boolean bouton(String k) { for (String u : ARRIVEES.keySet()) if (regle("utiliser", k, ARRIVEES.get(u)) != null) return true; return regle("utiliser", k, Map.of()) != null; }
    /** L'univers décide : sa règle pour cette pièce, sa règle pour une étiquette, sinon l'effet d'origine si la pièce fait partie d'ici. */
    static JsonObject regle(String quand, String k, Map<String, JsonObject> r) {
        JsonObject o = r.get(base(k)); Def d = CONNUES.get(k);
        if (o == null && d != null) for (String t : d.etiquettes) if ((o = r.get("#" + t)) != null) break;
        if (o == null && ICI.contains(k)) o = d.brut;
        if (o != null) for (JsonElement e : liste(o, "effets")) if (texte(e.getAsJsonObject(), "quand", "").equals(quand)) return e.getAsJsonObject();
        return null;
    }
    /** @param qui le joueur (ou le mob) concerné, ou null @param be, p la pièce posée, ou null si elle est en main */
    static boolean faire(String quand, String k, ServerLevel l, Vec3 ou, LivingEntity qui, CadreBE be, Posee p) {
        JsonObject r = regle(quand, k, arrivees(l)); if (r == null) return false;
        for (JsonElement e : liste(r, "fait")) {
            JsonObject a = e.getAsJsonObject();
            switch (texte(a, "action", "")) {
                case "signal" -> { if (be != null) be.impulsion(p, (int) (20 * Math.max(.1, nombre(a, "secondes", 2, 600)))); }
                case "son" -> { var s = BuiltInRegistries.SOUND_EVENT.get(ResourceLocation.tryParse(texte(a, "id", "")) instanceof ResourceLocation x ? x : Registre.id("rien")); if (s != null) l.playSound(null, ou.x, ou.y, ou.z, s, SoundSource.BLOCKS, (float) Math.abs(nombre(a, "volume", 1, 2)), (float) Math.max(.5, nombre(a, "hauteur", 1, 2))); }
                case "particules" -> { if (BuiltInRegistries.PARTICLE_TYPE.get(ResourceLocation.tryParse(texte(a, "id", "")) instanceof ResourceLocation x ? x : Registre.id("rien")) instanceof ParticleOptions o) { double d = Math.abs(nombre(a, "rayon", .2, 4)); l.sendParticles(o, ou.x, ou.y, ou.z, (int) Math.abs(nombre(a, "nombre", 10, 200)), d, d, d, Math.abs(nombre(a, "vitesse", .02, 2))); } }
                case "effet" -> { var x = BuiltInRegistries.MOB_EFFECT.getHolder(ResourceLocation.tryParse(texte(a, "id", "")) instanceof ResourceLocation y ? y : Registre.id("rien")); if (qui != null) x.ifPresent(h -> qui.addEffect(new MobEffectInstance(h, (int) (20 * Math.abs(nombre(a, "secondes", 5, 600))), (int) Math.abs(nombre(a, "force", 0, 9))))); }
                case "pousser" -> { if (qui != null) { Vec3 v = qui.getLookAngle().scale(nombre(a, "avant", 0, 3)).add(0, nombre(a, "haut", 0, 3), 0); qui.setDeltaMovement(qui.getDeltaMovement().add(v)); qui.hurtMarked = true; qui.resetFallDistance(); } }
                case "remise" -> { if (be != null && qui instanceof ServerPlayer j) Remise.ouvrir(j, be.getBlockPos(), k, a); }
                default -> { }   // « envoyer » : Envoi s'en charge, lui seul sait ce qui est visé
            }
        }
        return true;
    }
    private Univers() {}
}
