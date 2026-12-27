package nexus.pions;

import com.google.gson.*;
import com.mojang.brigadier.StringReader;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import net.minecraft.commands.arguments.ParticleArgument;
import net.minecraft.core.*;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.*;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.fml.ModList;

/**
 * Ce qu'un univers décide de la physique et du décor, en données : `regles.json` dans son dossier, ou `nexus/regles.json` dans le jar d'un mod du serveur. Le serveur les applique et les envoie ; le jeu du joueur applique
 * les mêmes, sinon il se verrait tomber autrement que le serveur ne le croit. Tout est relu et borné des deux côtés. Voir « Les règles d'un univers » dans docs/ARCHITECTURE.md.
 */
public final class Regles {
    public static final int OCTETS = 1 << 18, MAX = 64; public static final Regles VIDE = new Regles(new JsonObject());
    /** Celles d'ici. */ static volatile Regles SERVEUR = VIDE;

    /** Tout le monde, dans une dimension : un facteur, dans une boîte s'il y en a une ; ou la pesanteur qui s'efface en approchant d'un plan. */
    private record Dimension(double facteur, double[] zone, double plan, double epaisseur, double auPlan) {
        double de(Entity e) {
            if (epaisseur > 0) return auPlan + (1 - auPlan) * doux(Math.abs(plan - e.getEyeY()) / epaisseur);
            if (zone != null && (e.getX() < zone[0] || e.getY() < zone[1] || e.getZ() < zone[2] || e.getX() > zone[3] || e.getY() > zone[4] || e.getZ() > zone[5])) return 1; return facteur;
        }
    }
    /** Au-dessus d'un bloc, une colonne où l'on pèse moins ; un plancher plein l'arrête, elle s'efface en douceur en haut. */
    private record Colonne(Bloc bloc, int hauteur, double rayon, double facteur, double fondu) {}
    /** « nom[propriété=valeur] », ou « propriété!=valeur ». Le nom se cherche au moment voulu : un pion n'existe que dans son univers. */
    static final class Bloc {
        final ResourceLocation nom; final Map<String, String> etat = new HashMap<>();
        Bloc(String s) { int i = s.indexOf('['); nom = ResourceLocation.parse(i < 0 ? s : s.substring(0, i)); if (i > 0) for (String p : s.substring(i + 1, s.length() - 1).split(",")) { int k = p.indexOf('='); boolean non = k > 0 && p.charAt(k - 1) == '!'; etat.put(p.substring(0, non ? k - 1 : k).strip(), (non ? "!" : "") + p.substring(k + 1).strip()); } }
        boolean est(BlockState s) { Block b = s.getBlock(); ResourceLocation k = BuiltInRegistries.BLOCK.getKey(b); if (!k.equals(nom) && !(b instanceof Pions.BlocPion && k.getNamespace().equals(nom.getNamespace()) && k.getPath().startsWith(nom.getPath() + "."))) return false; return etat(s); }
        boolean etat(BlockState s) { for (var e : etat.entrySet()) { var p = s.getBlock().getStateDefinition().getProperty(e.getKey()); boolean non = e.getValue().startsWith("!"); if (p == null || valeur(s, p).equals(non ? e.getValue().substring(1) : e.getValue()) == non) return false; } return true; }
        private static <T extends Comparable<T>> String valeur(BlockState s, net.minecraft.world.level.block.state.properties.Property<T> p) { return p.getName(s.getValue(p)); }
    }
    /** Le ciel d'un type de dimension (son champ `effects`) : ce que RegisterDimensionSpecialEffectsEvent demande d'habitude à un mod. */
    public record Fond(float nuages, boolean sol, String genre, boolean eclaire, boolean ambiante, double[] teinte, boolean brume) {}
    /** Deux dimensions l'une au-dessus de l'autre, tête contre tête, reliées par un plan sans bord. */
    public record Rencontre(String a, String b, int plan, int bas) { public boolean est(String d) { return d.equals(a) || d.equals(b); } }
    /** Ce qu'un bloc lâche en l'air, comme une torche. h1 h2 h3 : trois hasards ; dx dy dz : une face au hasard. */
    public record Poussiere(Bloc bloc, String quoi, Formule chance, Formule[] ou) {
        static final List<String> NOMS = List.of("h1", "h2", "h3", "dx", "dy", "dz");
        public boolean de(ResourceLocation k) { return bloc.nom.equals(k); }
        void lacher(BlockState s, Level l, BlockPos p, RandomSource r) {
            if (!bloc.etat(s)) return; double[] x = new double[6]; for (int i = 0; i < 3; i++) x[i] = r.nextDouble(); Direction d = Direction.getRandom(r); x[3] = d.getStepX(); x[4] = d.getStepY(); x[5] = d.getStepZ(); if (r.nextDouble() >= chance.v(x)) return;
            ParticleOptions o = particule(quoi, l.registryAccess()); if (o != null) l.addParticle(o, p.getX() + ou[0].v(x), p.getY() + ou[1].v(x), p.getZ() + ou[2].v(x), ou[3].v(x), ou[4].v(x), ou[5].v(x));
        }
    }
    private static final Map<String, Optional<ParticleOptions>> LUES = Collections.synchronizedMap(new HashMap<>());
    public static ParticleOptions particule(String s, HolderLookup.Provider r) { return LUES.computeIfAbsent(s, k -> { try { return Optional.of(ParticleArgument.readParticle(new StringReader(k), r)); } catch (Exception e) { Etranger.LOG.warn("Particule illisible « {} » : {}", k, e.getMessage()); return Optional.empty(); } }).orElse(null); }

    private final JsonObject brut; private final Map<String, List<Dimension>> dimensions = new HashMap<>(); private final List<Colonne> colonnes = new ArrayList<>(); public final Map<ResourceLocation, Fond> ciels = new HashMap<>(); public final List<Rencontre> rencontres = new ArrayList<>(); public final List<Poussiere> poussieres = new ArrayList<>(); public final List<Ressenti> ressentis = new ArrayList<>(); /** Dimension → jusqu'où son paysage se voit, en blocs (Panorama). */ public final Map<String, Integer> panoramas = new HashMap<>();
    private Regles(JsonObject o) {
        brut = o; int n = 0;
        for (JsonElement e : liste(o, "pesanteurs")) {
            JsonObject x = e.getAsJsonObject(); if (++n > MAX) throw non("pesanteurs : " + MAX + " au plus");
            if (x.has("bloc")) { colonnes.add(new Colonne(new Bloc(x.get("bloc").getAsString()), (int) nombre(x, "hauteur", 16, 1, 32), nombre(x, "rayon", 1, 0, 3), nombre(x, "facteur", .1, 0, 10), nombre(x, "fondu", 5, .1, 32))); continue; }
            double[] z = null; if (x.has("zone")) { z = new double[6]; for (int i = 0; i < 6; i++) z[i] = x.getAsJsonArray("zone").get(i).getAsDouble(); }
            dimensions.computeIfAbsent(ResourceLocation.parse(x.get("dimension").getAsString()).toString(), k -> new ArrayList<>()).add(new Dimension(nombre(x, "facteur", 1, 0, 10), z, nombre(x, "plan", 0, -4096, 4096), x.has("plan") ? nombre(x, "epaisseur", 40, 1, 1024) : 0, nombre(x, "au_plan", .06, 0, 1)));
        }
        if (o.has("ciels")) for (var e : o.getAsJsonObject("ciels").entrySet()) {
            JsonObject x = e.getValue().getAsJsonObject(); if (++n > 2 * MAX) throw non("trop de ciels"); String g = x.has("genre") ? x.get("genre").getAsString() : "normal"; if (!List.of("normal", "fin", "aucun").contains(g)) throw non("ciel : normal, fin ou aucun"); double[] t = null; if (x.has("teinte")) { t = new double[6]; for (int i = 0; i < 6; i++) t[i] = Math.clamp(x.getAsJsonArray("teinte").get(i / 2).getAsJsonArray().get(i % 2).getAsDouble(), 0, 1); }
            ciels.put(ResourceLocation.parse(e.getKey()), new Fond(x.has("nuages") && x.get("nuages").isJsonPrimitive() && x.getAsJsonPrimitive("nuages").isNumber() ? x.get("nuages").getAsFloat() : Float.NaN, !x.has("sol") || x.get("sol").getAsBoolean(), g, oui(x, "eclaire"), oui(x, "ambiante"), t, oui(x, "brume")));
        }
        for (JsonElement e : liste(o, "rencontres")) { JsonObject x = e.getAsJsonObject(); if (rencontres.size() >= 16) throw non("16 rencontres au plus"); rencontres.add(new Rencontre(ResourceLocation.parse(x.get("a").getAsString()).toString(), ResourceLocation.parse(x.get("b").getAsString()).toString(), (int) nombre(x, "plan", 128, -2000, 2000), (int) nombre(x, "bas", -64, -2048, 2000))); }
        for (JsonElement e : liste(o, "particules")) {
            JsonObject x = e.getAsJsonObject(); if (poussieres.size() >= 4 * MAX) throw non("trop de particules"); java.util.function.ToIntFunction<String> f = Poussiere.NOMS::indexOf; Formule[] w = new Formule[6]; int i = 0; for (String s : List.of("x", "y", "z", "vx", "vy", "vz")) { w[i] = Formule.lire(x.has(s) ? x.get(s).getAsString() : i < 3 ? "0.5" : "0", f); i++; }
            poussieres.add(new Poussiere(new Bloc(x.get("bloc").getAsString()), x.get("quoi").getAsString(), Formule.lire(x.has("chance") ? x.get("chance").getAsString() : "1", f), w));
        }
        for (JsonElement e : liste(o, "ressentis")) { if (ressentis.size() >= MAX) throw non("trop de ressentis"); ressentis.add(new Ressenti(e.getAsJsonObject())); }
        for (JsonElement e : liste(o, "panoramas")) { JsonObject x = e.getAsJsonObject(); if (panoramas.size() >= MAX) throw non("trop de panoramas"); panoramas.put(ResourceLocation.parse(x.get("dimension").getAsString()).toString(), (int) nombre(x, "portee", 1024, 128, Panorama.PORTEE)); }
        if (octets().length > OCTETS) throw non("règles trop lourdes");
    }
    private static IllegalArgumentException non(String m) { return new IllegalArgumentException(m); }
    static JsonArray liste(JsonObject o, String k) { return o.has(k) ? o.getAsJsonArray(k) : new JsonArray(); }
    private static boolean oui(JsonObject o, String k) { return o.has(k) && o.get(k).getAsBoolean(); }
    static double nombre(JsonObject o, String k, double d, double min, double max) { if (!o.has(k)) return d; double v = o.get(k).getAsDouble(); if (!(v >= min && v <= max)) throw non(k + " : de " + min + " à " + max); return v; }
    public boolean vides() { return brut.isEmpty(); }
    public byte[] octets() { return brut.toString().getBytes(StandardCharsets.UTF_8); }
    /** Venues d'ailleurs. */
    public static Regles relire(byte[] b) { if (b.length > OCTETS) throw non("règles trop lourdes"); return b.length < 3 ? VIDE : new Regles(JsonParser.parseString(new String(b, StandardCharsets.UTF_8)).getAsJsonObject()); }
    private static final List<String> CHAMPS = List.of("pesanteurs", "ciels", "rencontres", "particules", "ressentis", "panoramas");
    /** Celles des mods du serveur, puis celles du dossier de l'univers. */
    static Regles ici(Path d) {
        JsonObject o = new JsonObject(); List<Path> l = new ArrayList<>(); for (var f : ModList.get().getModFiles()) { Path p = f.getFile().findResource("nexus/regles.json"); if (Files.isRegularFile(p)) l.add(p); } if (Files.isRegularFile(d.resolve("regles.json"))) l.add(d.resolve("regles.json"));
        for (Path p : l) try { JsonObject x = JsonParser.parseString(Files.readString(p)).getAsJsonObject(); new Regles(x); for (String c : CHAMPS) if (x.has(c)) { if (!o.has(c)) o.add(c, x.get(c)); else if (c.equals("ciels")) x.getAsJsonObject(c).entrySet().forEach(e -> o.getAsJsonObject(c).add(e.getKey(), e.getValue())); else o.getAsJsonArray(c).addAll(x.getAsJsonArray(c)); } } catch (IOException | RuntimeException e) { throw new IllegalStateException(p + " : " + e.getMessage(), e); }
        // un ressenti par fichier, si on préfère : nexus/ressentis/*.json dans un mod, ressentis/*.json dans l'univers
        List<Path> dossiers = new ArrayList<>(); for (var f : ModList.get().getModFiles()) dossiers.add(f.getFile().findResource("nexus/ressentis")); dossiers.add(d.resolve("ressentis"));
        for (Path q : dossiers) if (Files.isDirectory(q)) try (var w = Files.list(q)) { for (Path p : w.filter(z -> z.toString().endsWith(".json")).sorted().toList()) { try { JsonObject x = JsonParser.parseString(Files.readString(p)).getAsJsonObject(); new Ressenti(x); if (!o.has("ressentis")) o.add("ressentis", new JsonArray()); o.getAsJsonArray("ressentis").add(x); } catch (RuntimeException e) { throw new IllegalStateException(p + " : " + e.getMessage(), e); } } } catch (IOException e) { throw new IllegalStateException(q + " : " + e.getMessage(), e); }
        return new Regles(o);
    }
    static void serveur(Regles r) { SERVEUR = r; } public static Regles ici() { return SERVEUR; }
    public static Regles de(Level l) { return !l.isClientSide ? SERVEUR : Etranger.jeu == null ? VIDE : Etranger.jeu.regles(l); }
    /** L'autre monde, tête en bas au-dessus de celui-ci ; null : personne. */ public String enFace(String d) { Rencontre r = rencontre(d); return r == null ? null : r.a.equals(d) ? r.b : r.a; }
    public Rencontre rencontre(String d) { for (Rencontre r : rencontres) if (r.est(d)) return r; return null; }

    // --- peser -----------------------------------------------------------------------------------------------------------
    static double doux(double t) { t = Math.clamp(t, 0, 1); return t * t * (3 - 2 * t); }
    /** Ce qui reste de la pesanteur pour lui, ici. */
    public static double facteur(Entity e) { Regles r = de(e.level()); if (r.dimensions.isEmpty() && r.colonnes.isEmpty()) return 1; double f = 1; var l = r.dimensions.get(e.level().dimension().location().toString()); if (l != null) for (Dimension d : l) f *= d.de(e); return f * r.colonnes(e); }
    /** Seulement les colonnes : là, une chute ne compte pas. */
    double colonnes(Entity e) {
        double f = 1; Level l = e.level(); var p = new BlockPos.MutableBlockPos();
        for (Colonne c : colonnes) {
            int r = (int) Math.ceil(c.rayon), x = Mth.floor(e.getX()), z = Mth.floor(e.getZ()), haut = Mth.floor(e.getY() + .1) - 1, bas = Math.max(l.getMinBuildHeight(), haut - c.hauteur);
            if (!peutEtre(l, c.bloc, x - r, x + r, z - r, z + r, bas, haut)) continue;
            for (int i = -r; i <= r; i++) for (int j = -r; j <= r; j++) {
                if (Math.abs(e.getX() - x - i - .5) > c.rayon + .5 || Math.abs(e.getZ() - z - j - .5) > c.rayon + .5) continue;
                for (int y = haut; y >= bas; y--) { BlockState s = l.getBlockState(p.set(x + i, y, z + j)); if (c.bloc.est(s)) { double h = e.getY() - y - 1; if (h >= -.1 && h <= c.hauteur) f = Math.min(f, c.facteur + (1 - c.facteur) * doux((h - c.hauteur + c.fondu) / c.fondu)); break; } if (!s.isAir() && s.isCollisionShapeFullBlock(l, p)) break; }
            }
        }
        return f;
    }
    /** Presque toujours non, et ça ne coûte que quelques palettes. */
    private static boolean peutEtre(Level l, Bloc b, int x1, int x2, int z1, int z2, int bas, int haut) {
        for (int x = x1 >> 4; x <= x2 >> 4; x++) for (int z = z1 >> 4; z <= z2 >> 4; z++) { var c = l.getChunkSource().getChunkNow(x, z); if (c == null) continue; for (int y = l.getSectionIndex(bas); y <= l.getSectionIndex(haut); y++) if (y >= 0 && y < c.getSectionsCount() && !c.getSection(y).hasOnlyAir() && c.getSection(y).maybeHas(b::est)) return true; } return false;
    }
}
