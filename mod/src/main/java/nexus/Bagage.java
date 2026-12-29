package nexus;

import com.google.gson.*;
import com.mojang.serialization.JsonOps;
import java.nio.charset.StandardCharsets;
import java.security.*;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.*;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.*;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * Le bagage (docs/BAGAGE.md) : ce que l'univers quitté veut bien dire d'un voyageur à celui où il entre. Une copie, jamais les objets eux-mêmes. Rien ne part si l'hôte n'a rien choisi (Echanges).
 *   64 octets de signature (Ed25519, la clé de l'univers), puis du JSON : {bagage:1, de:{cle, nom}, vers, pour, retour, heure, sujets:{"nexus:objets": […], …}}
 *   pour    un nombre tiré par l'univers d'arrivée pour ce passage-ci (scène), ou l'empreinte du billet de passage (Minecraft). Il ne sert donc qu'à ce voyageur, à cet endroit, une fois.
 *   retour  le nombre que l'autre remettra dans `pour` s'il donne quelque chose à la sortie.
 * C'est le jeu du joueur qui le porte : il voit tout ce qu'il y a dedans et peut le jeter (client/Bagages), pas le changer.
 */
final class Bagage {
    private static final org.slf4j.Logger JOURNAL = com.mojang.logging.LogUtils.getLogger();
    static final int MAX = 24_000; private static final byte[] ENTETE = "nexus/bagage/1\n".getBytes(StandardCharsets.UTF_8);
    static final String OBJETS = "nexus:objets", APPARENCE = "nexus:apparence", SCORE = "nexus:score", CADEAU = "nexus:cadeau"; private static final String DITS = "nexus_dits", LU = "nexus_bagage", RECUS = "nexus_cadeaux";
    record Lu(String cle, String nom, String retour, JsonObject sujets) {}
    /** Reçu sur le seuil, pas encore ouvert. */ private static final Map<UUID, byte[]> DEPOSES = new ConcurrentHashMap<>(); private static final Map<UUID, Lu> PRETS = new ConcurrentHashMap<>();
    /** Ce qui a déjà servi, et jusqu'à quand le retenir. */ private static final Map<String, Long> SERVIS = new ConcurrentHashMap<>();
    /** Il est dans une scène : le nombre qu'elle doit redire à son retour. */ private record Attente(String voisin, String nombre) {} private static final Map<UUID, Attente> RETOURS = new HashMap<>();
    /** Ce qu'on lui a déjà annoncé, et le dernier. */ private static final Map<UUID, LinkedHashSet<String>> ANNONCES = new HashMap<>(); private static final Map<UUID, Long> DEMANDES = new HashMap<>();
    static void demarrer() { for (Map<?, ?> m : List.of(DEPOSES, PRETS, SERVIS, RETOURS, ANNONCES, DEMANDES)) m.clear(); }
    static void sortir(UUID u) { RETOURS.remove(u); ANNONCES.remove(u); DEMANDES.remove(u); }

    // --- écrire, lire ------------------------------------------------------------------------------------------------------------
    static boolean sujet(String s) { return s.length() <= 64 && s.matches("[a-z0-9_.-]+:[a-z0-9_./-]+"); }
    static String nombre() { byte[] b = new byte[16]; new SecureRandom().nextBytes(b); return HexFormat.of().formatHex(b); }
    static String empreinte(byte[] b) { try { return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(b)); } catch (GeneralSecurityException e) { throw new IllegalStateException(e); } }
    private static byte[] suite(byte[] a, byte[] b) { byte[] r = Arrays.copyOf(a, a.length + b.length); System.arraycopy(b, 0, r, a.length, b.length); return r; }
    static byte[] ecrire(String vers, String pour, String retour, JsonObject sujets, long heure) {
        JsonObject o = new JsonObject(), de = new JsonObject(); de.addProperty("cle", Origine.publique()); de.addProperty("nom", Univers.nom()); o.addProperty("bagage", 1); o.add("de", de); o.addProperty("vers", vers); o.addProperty("pour", pour); if (!retour.isEmpty()) o.addProperty("retour", retour); o.addProperty("heure", heure); o.add("sujets", sujets); byte[] b = o.toString().getBytes(StandardCharsets.UTF_8); return suite(Origine.signer(suite(ENTETE, b)), b);
    }
    /** null : illisible, pas pour nous, pas pour ce passage, trop vieux, ou mal signé. Ce que l'univers RACONTE n'est pas vérifié : on sait seulement qui le dit. */
    static Lu lire(byte[] b, String pour) {
        if (b.length <= 64 || b.length > MAX + 64) return null;
        try {
            byte[] c = Arrays.copyOfRange(b, 64, b.length); JsonObject o = JsonParser.parseString(new String(c, StandardCharsets.UTF_8)).getAsJsonObject(), de = o.getAsJsonObject("de"); String cle = de.get("cle").getAsString();
            if (o.get("bagage").getAsInt() != 1 || !o.get("vers").getAsString().equals(Origine.publique()) || !o.get("pour").getAsString().equals(pour) || Math.abs(System.currentTimeMillis() - o.get("heure").getAsLong()) > 120_000 || !Origine.signe(cle, suite(ENTETE, c), Arrays.copyOf(b, 64))) return null;
            JsonObject s = o.getAsJsonObject("sujets"); if (s.size() > 16 || !s.keySet().stream().allMatch(Bagage::sujet)) return null; int[] n = {0}; if (!borne(s, 0, n)) return null; return new Lu(cle, Multivers.propre(de.get("nom").getAsString(), "?"), o.has("retour") ? o.get("retour").getAsString() : "", s);
        } catch (RuntimeException e) { return null; }
    }
    /** Des données seules : six étages, quatre mille valeurs, des textes courts (une image : 8 Ko). */
    static boolean borne(JsonElement e, int etage, int[] n) {
        if (etage > 6 || ++n[0] > 4000) return false; if (e instanceof JsonArray a) { for (JsonElement x : a) if (!borne(x, etage + 1, n)) return false; } else if (e instanceof JsonObject o) { for (var x : o.entrySet()) if (x.getKey().length() > 64 || !borne(x.getValue(), etage + 1, n)) return false; }
        else if (e.isJsonPrimitive() && e.getAsJsonPrimitive().isString()) { String s = e.getAsString(); return s.length() <= (s.startsWith("data:image/png;base64,") ? 8192 : 200); } else if (e.isJsonPrimitive() && e.getAsJsonPrimitive().isNumber()) return Double.isFinite(e.getAsDouble()); return true;
    }

    // --- ce qu'on dit d'un joueur ------------------------------------------------------------------------------------------------------
    /** Des mots simples, tirés des étiquettes du jeu : l'arrivée sait ce que c'est sans connaître Minecraft. */
    private static final Map<String, String> MOTS = Map.ofEntries(e("ores", "minerai"), e("ingots", "lingot"), e("nuggets", "pepite"), e("gems", "gemme"), e("dusts", "poudre"), e("raw_materials", "brut"), e("storage_blocks", "bloc"), e("foods", "nourriture"), e("tools", "outil"), e("seeds", "graine"), e("crops", "recolte"), e("logs", "bois"), e("planks", "bois"), e("wooden", "bois"), e("stones", "pierre"), e("cobblestones", "pierre"), e("sands", "sable"), e("glass_blocks", "verre"), e("dyes", "teinture"), e("rods", "tige"), e("buckets", "seau"), e("armors", "armure"),
        e("iron", "fer"), e("gold", "or"), e("copper", "cuivre"), e("coal", "charbon"), e("diamond", "diamant"), e("emerald", "emeraude"), e("lapis", "lapis"), e("redstone", "redstone"), e("quartz", "quartz"), e("netherite", "netherite"), e("netherite_scrap", "netherite"), e("tin", "etain"), e("lithium", "lithium"), e("neodymium", "neodyme"), e("silicon", "silicium"), e("swords", "epee"), e("axes", "hache"), e("pickaxes", "pioche"), e("shovels", "pelle"), e("hoes", "houe"), e("leaves", "feuille"), e("flowers", "fleur"), e("saplings", "plante"), e("wool", "laine"), e("boats", "bateau"));
    private static Map.Entry<String, String> e(String a, String b) { return Map.entry(a, b); }
    /** Jamais le nom donné par un joueur, ni ce qui est écrit dedans : ce serait du courrier, ou un nom. */
    static JsonObject decrire(ItemStack s) {
        CompoundTag o = s.has(Registre.ORIGINE.get()) ? s.get(Registre.ORIGINE.get()).copyTag() : new CompoundTag(); String piece = s.get(Registre.ID_PIECE.get()), id = !o.isEmpty() ? o.getString("id") : piece != null ? Univers.base(piece) : BuiltInRegistries.ITEM.getKey(s.getItem()).toString();
        JsonObject r = new JsonObject(); r.addProperty("id", id); String nom = piece != null ? Catalogue.nom(piece) : new ItemStack(s.getItem()).getHoverName().getString(); r.addProperty("nom", nom.length() > 64 ? nom.substring(0, 64) : nom); r.addProperty("nombre", s.getCount());
        Set<String> m = new TreeSet<>(); if (piece == null && o.isEmpty()) { s.getTags().map(TagKey::location).filter(t -> t.getNamespace().equals("c") || t.getNamespace().equals("minecraft")).forEach(t -> { for (String x : t.getPath().split("/")) if (MOTS.containsKey(x)) m.add(MOTS.get(x)); }); if (s.getItem() instanceof BlockItem) m.add("bloc"); if (s.has(DataComponents.FOOD)) m.add("nourriture"); if (s.getItem() instanceof ArmorItem) m.add("armure"); } else m.add(o.isEmpty() ? "piece" : "souvenir");
        if (!m.isEmpty()) { JsonArray a = new JsonArray(); m.forEach(a::add); r.add("mots", a); } if (s.getItem() instanceof BlockItem b && piece == null) { int c = b.getBlock().defaultMapColor().col; if (c != 0) r.addProperty("couleur", "#%06x".formatted(c)); } return r;
    }
    static boolean choisi(ItemStack s, List<String> filtre) {
        if (filtre.isEmpty()) return true; String id = decrire(s).get("id").getAsString(); for (String f : filtre) if (f.startsWith("#") ? ResourceLocation.tryParse(f.substring(1)) instanceof ResourceLocation t && s.is(TagKey.create(net.minecraft.core.registries.Registries.ITEM, t)) : f.endsWith(":*") ? id.startsWith(f.substring(0, f.length() - 1)) : f.equals(id)) return true; return false;
    }
    /** Ce que cet univers-ci a choisi de dire de lui à celui-là : ni son nom, ni son compte, ni son adresse, ni où il est, ni ce qu'il écrit. */
    static JsonObject sujets(ServerPlayer j, Echanges.Reglage r) {
        JsonObject o = new JsonObject(); var I = j.getInventory();
        if (r.donner().contains(OBJETS)) { Map<String, JsonObject> l = new LinkedHashMap<>(); for (int i = 0; i < I.getContainerSize(); i++) { ItemStack s = I.getItem(i); if (s.isEmpty() || !choisi(s, r.objets())) continue; JsonObject d = decrire(s); l.merge(d.get("id").getAsString(), d, (a, b) -> { a.addProperty("nombre", a.get("nombre").getAsInt() + b.get("nombre").getAsInt()); return a; }); } JsonArray a = new JsonArray(); l.values().forEach(a::add); o.add(OBJETS, a); }
        if (r.donner().contains(APPARENCE)) { JsonObject a = new JsonObject(); a.addProperty("taille", Math.round(j.getBbHeight() * 100) / 100.0); if (!j.getMainHandItem().isEmpty()) a.add("main", seul(j.getMainHandItem())); JsonArray t = new JsonArray(); for (ItemStack s : I.armor) if (!s.isEmpty()) t.add(seul(s)); a.add("tenue", t); o.add(APPARENCE, a); }
        if (r.donner().contains(SCORE)) { JsonArray a = new JsonArray(); a.add(score("niveau", "Niveau", j.experienceLevel)); var q = j.getScoreboard(); for (String k : r.scores()) { var x = q.getObjective(k); var v = x == null ? null : q.getPlayerScoreInfo(j, x); if (v != null) a.add(score(k, x.getDisplayName().getString(), v.value())); } o.add(SCORE, a); }
        CompoundTag d = Passager.note(j).getCompound(DITS); for (String k : d.getAllKeys()) if (r.donner().contains(k)) o.add(k, JsonParser.parseString(d.getString(k)));
        // trop lourd : les derniers objets d'abord, puis les sujets entiers
        while (o.toString().getBytes(StandardCharsets.UTF_8).length > MAX - 700) { JsonArray a = o.has(OBJETS) ? o.getAsJsonArray(OBJETS) : null; if (a != null && !a.isEmpty()) a.remove(a.size() - 1); else o.remove(o.keySet().iterator().next()); } return o;
    }
    private static JsonObject seul(ItemStack s) { JsonObject o = decrire(s); o.remove("nombre"); return o; }
    private static JsonObject score(String id, String nom, int v) { JsonObject o = new JsonObject(); o.addProperty("id", id); o.addProperty("nom", nom.length() > 64 ? nom.substring(0, 64) : nom); o.addProperty("valeur", v); return o; }
    /** Un univers ajoute ses propres sujets (commande `echanges dire`, depuis ses fonctions). « null » efface. */
    static String mettre(ServerPlayer j, String k, String json) {
        try { JsonElement e = JsonParser.parseString(json); CompoundTag n = Passager.note(j), d = n.getCompound(DITS); if (e.isJsonNull()) d.remove(k); else { if (k.startsWith("nexus:") && !k.equals(CADEAU)) return "« nexus: » est réservé, sauf " + CADEAU; if (json.length() > 4000 || !sujet(k) || !borne(e, 1, new int[]{0}) || d.size() >= 12 && !d.contains(k)) return "Trop gros, ou trop de sujets"; d.putString(k, e.toString()); } n.put(DITS, d); return null; } catch (JsonParseException e) { return "Ce n'est pas du JSON : " + e.getMessage(); }
    }

    // --- partir ---------------------------------------------------------------------------------------------------------------------------------
    private static byte[] faire(ServerPlayer j, Voisins.Voisin v, String pour, String retour) { Echanges.Reglage r = Echanges.de(v.id); if (v.signe() == null || Origine.publique().isEmpty() || r.donner().isEmpty() && (retour.isEmpty() || !r.ecoute())) return null; return ecrire(v.signe(), pour, retour, sujets(j, r), System.currentTimeMillis()); }
    private static void porter(ServerPlayer j, byte[] b) { if (b != null && j.connection.hasChannel(Reseau.Valise.T)) PacketDistributor.sendToPlayer(j, new Reseau.Valise(b)); }
    /** Vers un autre Minecraft : son jeu le montrera sur le seuil, avec son billet. */
    static void partir(ServerPlayer j, Voisins.Voisin v, byte[] billet) { porter(j, faire(j, v, empreinte(billet), "")); }
    /** Vers une scène : son jeu dit le nombre qu'elle lui a donné. porte -1 : il veut seulement voir ce qui partirait. */
    static void demander(ServerPlayer j, Reseau.Jeton q) {
        long t = System.currentTimeMillis(); Long avant = DEMANDES.put(j.getUUID(), t); if (avant != null && t - avant < 400) return;
        if (q.porte() < 0) { var l = ANNONCES.get(j.getUUID()); Voisins.Voisin v = l == null || l.isEmpty() ? null : Voisins.voisin(l.getLast()); if (v == null) return; JsonObject o = new JsonObject(); o.addProperty("vers", v.nom); o.add("sujets", sujets(j, Echanges.de(v.id))); porter(j, suite(new byte[64], o.toString().getBytes(StandardCharsets.UTF_8))); return; }
        if (!q.jeton().matches("[0-9a-f]{32}") || !Scenes.parti(j.getUUID()) || RETOURS.containsKey(j.getUUID()) || !(j.level().getEntity(q.porte()) instanceof Porte p) || !(Voisins.voisin(p.vers().univers()) instanceof Voisins.Voisin v) || !v.scene) return;
        String n = nombre(); byte[] b = faire(j, v, q.jeton(), n); if (b == null) return; RETOURS.put(j.getUUID(), new Attente(v.id, n)); porter(j, b);
    }
    /** Il repart vers une scène : ce que la précédente n'a pas rendu ne vaut plus rien. */ static void franchir(ServerPlayer j) { RETOURS.remove(j.getUUID()); }
    /** Il approche d'une porte : son jeu lui dit, dans un coin, ce que l'autre univers pourra lire. Une fois par univers. */
    static void annoncer(ServerPlayer j, Voisins.Voisin v) {
        Echanges.Reglage r = Echanges.de(v.id); boolean commun = Commun.actif(v); if (r.donner().isEmpty() && !commun || !j.connection.hasChannel(Reseau.Douane.T)) return; var l = ANNONCES.computeIfAbsent(j.getUUID(), k -> new LinkedHashSet<>()); boolean neuf = !l.remove(v.id); l.add(v.id); if (neuf) PacketDistributor.sendToPlayer(j, new Reseau.Douane(v.nom, String.join(" ", r.donner()), commun));
    }

    // --- arriver --------------------------------------------------------------------------------------------------------------------------------------
    /** Sur le seuil, avant son billet. */
    static void deposer(UUID u, byte[] b) { if (DEPOSES.size() < 256) DEPOSES.put(u, b); }
    static void presenter(UUID u, byte[] billet) { byte[] b = DEPOSES.remove(u); PRETS.remove(u); if (b == null) return; String p = empreinte(billet); Lu l = lire(b, p); if (l != null && neuf(p)) PRETS.put(u, l); }
    static boolean neuf(String pour) { long t = System.currentTimeMillis(); SERVIS.values().removeIf(x -> x < t); return SERVIS.putIfAbsent(pour, t + 300_000) == null; }
    static void arriver(ServerPlayer j) { Lu l = PRETS.remove(j.getUUID()); if (l != null) ouvrir(j, l); }
    /** Il revient d'une scène, qui lui a donné quelque chose. */
    static void revenir(ServerPlayer j, byte[] b) { if (Scenes.parti(j.getUUID())) return; Attente a = RETOURS.remove(j.getUUID()); if (a == null) return; Lu l = lire(b, a.nombre); Voisins.Voisin v = Voisins.voisin(a.voisin); if (l != null && v != null && l.cle.equals(v.signe())) ouvrir(j, l); }
    /** On garde ce que l'hôte a choisi de lire (dans la note du joueur : `data get entity @s NeoForgeData.PlayerPersisted.nexus_bagage`), les cadeaux permis, puis la fonction de l'univers en fait ce qu'elle veut. */
    static void ouvrir(ServerPlayer j, Lu l) {
        Voisins.Voisin v = Voisins.parSignature(l.cle); if (v == null) return; Echanges.Reglage r = Echanges.de(v.id); CompoundTag n = Passager.note(j), t = new CompoundTag(), s = new CompoundTag(); for (String k : l.sujets.keySet()) if (r.accepter().contains(k)) s.put(k, JsonOps.INSTANCE.convertTo(NbtOps.INSTANCE, l.sujets.get(k)));
        t.putString("de", v.id); t.putString("nom", l.nom); t.putString("cle", l.cle); t.put("sujets", s); n.put(LU, t); int c = l.sujets.has(CADEAU) ? cadeaux(j, v, r, l.sujets.get(CADEAU)) : 0; JOURNAL.info("Bagage de {} : {} dit {}, {} objets reçus", j.getScoreboardName(), v.nom, s.getAllKeys(), c);
        if (!r.fonction().isEmpty() && ResourceLocation.tryParse(r.fonction()) instanceof ResourceLocation f) j.server.getFunctions().get(f).ifPresentOrElse(x -> j.server.getFunctions().execute(x, j.createCommandSourceStack().withPermission(2).withSuppressedOutput()), () -> JOURNAL.warn("nexus_echanges.json : la fonction {} n'existe pas", f));
    }
    /** Seulement ce que l'hôte a nommé, sous la forme qu'il a choisie, et pas plus par jour qu'il n'a dit : l'autre peut en promettre mille. */
    private static int cadeaux(ServerPlayer j, Voisins.Voisin v, Echanges.Reglage r, JsonElement e) {
        if (!(e instanceof JsonArray a)) return 0; CompoundTag n = Passager.note(j), c = n.getCompound(RECUS); long jour = System.currentTimeMillis() / 86_400_000; if (c.getLong("jour") != jour) { c = new CompoundTag(); c.putLong("jour", jour); } int tout = 0;
        for (JsonElement x : a) try {
            JsonObject o = x.getAsJsonObject(); String id = o.get("id").getAsString(), k = v.id + "|" + id; Echanges.Cadeau q = r.cadeaux().get(id); if (q == null) continue; int m = Math.min(o.get("nombre").getAsInt(), q.parJour() - c.getInt(k)); Item i = BuiltInRegistries.ITEM.getOptional(ResourceLocation.tryParse(q.objet())).orElse(null); if (m <= 0 || i == null) continue;
            c.putInt(k, c.getInt(k) + m); tout += m; for (int z = m; z > 0; z -= i.getDefaultMaxStackSize()) Registre.donner(j, new ItemStack(i, Math.min(z, i.getDefaultMaxStackSize())));
        } catch (RuntimeException z) { /* mal écrit : pas de cadeau */ } n.put(RECUS, c); return tout;
    }
    private Bagage() {}
}
