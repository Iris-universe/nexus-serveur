package nexus;

import com.google.gson.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.security.*;
import java.security.spec.*;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;
import net.minecraft.nbt.*;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.Container;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;

/**
 * D'où vient un objet, sans pouvoir tricher. Un objet qui quitte son univers porte un cachet ; l'univers d'origine tient le registre de qui en a combien.
 *   cachet     {o : clé publique de l'origine, u : son nom, e : empreinte du contenu, s : signature} ; a : en attente (numéro du passage) ; f : « se disait de », c'est une copie
 *   registre   nexus/registre/UNIVERS/registre.log, hors du monde : une vieille sauvegarde du monde ne le ramène pas en arrière
 *   cession    « B donne n de e à C », signée par B : C la montre à l'origine, qui ne compte que ce que B avait vraiment
 * Il n'y a donc jamais plus d'objets vérifiés que l'origine n'en a laissé partir. Le même contenu a le même cachet : les piles s'empilent toujours.
 */
public final class Origine {
    private static final org.slf4j.Logger JOURNAL = com.mojang.logging.LogUtils.getLogger(); private static final long MEMOIRE = 30L * 86400_000; private static final String C = "nexus:cachet";
    /** Change en vivant avec l'objet, ou se vérifie à part : hors de l'empreinte. */
    private static final Set<String> LIBRE = Set.of(C, "minecraft:damage", "minecraft:container", "minecraft:bundle_contents", "minecraft:charged_projectiles");
    private static MinecraftServer serveur; private static Path dossier; private static String moi = ""; private static PrivateKey prive;
    /** qui → quoi → combien ; et ce que chaque passage déjà compté avait accordé. */
    private static final Map<String, Map<String, Integer>> TENUS = new HashMap<>(); private static final Map<String, Map<String, Integer>> PASSES = new HashMap<>();
    /** Passages réglés après coup : numéro → ce qui a été accordé, moins ce qui a été distribué. */
    private static final Map<String, CompoundTag> REGLES = new ConcurrentHashMap<>();

    static String publique() { return moi; }

    // --- la clé -------------------------------------------------------------------------------------------------------
    static byte[] hexa(String s) { return HexFormat.of().parseHex(s); }
    /** Le même fichier que nexus-lien : 32 octets en hexadécimal, lisibles par ce compte seul. */
    static String neuve(Path f) throws IOException {
        f = f.toAbsolutePath(); Files.createDirectories(f.getParent()); byte[] g = new byte[32]; new SecureRandom().nextBytes(g); byte[] b = (HexFormat.of().formatHex(g) + "\n").getBytes(StandardCharsets.UTF_8);
        try { Files.createFile(f, java.nio.file.attribute.PosixFilePermissions.asFileAttribute(java.nio.file.attribute.PosixFilePermissions.fromString("rw-------"))); } catch (UnsupportedOperationException e) { Files.createFile(f); }
        try (var c = java.nio.channels.FileChannel.open(f, StandardOpenOption.WRITE)) { c.write(java.nio.ByteBuffer.wrap(b)); c.force(true); } return depuis(g);
    }
    private static String depuis(byte[] graine) {
        try { KeyPairGenerator k = KeyPairGenerator.getInstance("Ed25519"); k.initialize(NamedParameterSpec.ED25519, new SecureRandom() { @Override public void nextBytes(byte[] b) { System.arraycopy(graine, 0, b, 0, b.length); } }); byte[] x = k.generateKeyPair().getPublic().getEncoded(); return HexFormat.of().formatHex(x, x.length - 32, x.length); }
        catch (GeneralSecurityException e) { throw new IllegalStateException(e); }
    }
    private static String signer(String quoi) { try { Signature s = Signature.getInstance("Ed25519"); s.initSign(prive); s.update(quoi.getBytes(StandardCharsets.UTF_8)); return HexFormat.of().formatHex(s.sign()); } catch (GeneralSecurityException e) { throw new IllegalStateException(e); } }
    static boolean signe(String cle, String quoi, String s) {
        if (!Lien.cleBonne(cle) || s.length() != 128) return false;
        try { Signature v = Signature.getInstance("Ed25519"); v.initVerify(KeyFactory.getInstance("Ed25519").generatePublic(new X509EncodedKeySpec(hexa("302a300506032b6570032100" + cle)))); v.update(quoi.getBytes(StandardCharsets.UTF_8)); return v.verify(hexa(s)); } catch (GeneralSecurityException | IllegalArgumentException e) { return false; }
    }

    // --- démarrer -----------------------------------------------------------------------------------------------------
    static synchronized void demarrer(MinecraftServer s) {
        serveur = s; moi = ""; TENUS.clear(); PASSES.clear(); REGLES.clear(); if (Univers.id().isEmpty()) return;
        try {
            Path f = Multivers.cle(s); byte[] g = hexa(Files.readString(f).strip()); String p = depuis(g); prive = KeyFactory.getInstance("Ed25519").generatePrivate(new PKCS8EncodedKeySpec(hexa("302e020100300506032b657004220420" + HexFormat.of().formatHex(g))));
            dossier = Path.of("nexus", "registre", Univers.id()).toAbsolutePath(); for (String d : List.of("attente", "regles")) Files.createDirectories(dossier.resolve(d)); lire(); moi = p;
            try (var l = Files.list(dossier.resolve("regles"))) { for (Path x : l.filter(x -> x.toString().endsWith(".nbt")).toList()) if (System.currentTimeMillis() - Files.getLastModifiedTime(x).toMillis() > MEMOIRE) Files.delete(x); else REGLES.put(numero(x), Voisins.lire(Files.readAllBytes(x))); }
            relancer(s, 5);
        } catch (IOException | GeneralSecurityException | RuntimeException e) { moi = ""; JOURNAL.error("Le registre d'origine ne s'ouvre pas : les objets voyagent sans cachet", e); }
    }
    private static String numero(Path p) { return p.getFileName().toString().replace(".nbt", ""); }
    private static Path journal() { return dossier.resolve("registre.log"); }
    private static void lire() throws IOException {
        if (!Files.exists(journal())) return; long vieux = System.currentTimeMillis() - MEMOIRE; List<String> garder = new ArrayList<>(); int plies = 0; Map<String, Map<String, Integer>> base = null;
        for (String l : Files.readAllLines(journal())) {
            JsonObject o; try { o = JsonParser.parseString(l).getAsJsonObject(); } catch (RuntimeException e) { continue; } // une ligne coupée par une panne : le passage n'a jamais été annoncé
            if (o.has("tenus")) { for (var e : o.getAsJsonObject("tenus").entrySet()) TENUS.put(e.getKey(), nombres(e.getValue().getAsJsonObject())); continue; }
            long t = o.get("t").getAsLong(); if (t < vieux) plies++; else { if (base == null) base = copie(); garder.add(l); }
            var q = nombres(o.getAsJsonObject("l")); bouger(o.get("d").getAsString(), o.get("a").getAsString(), q); if (t >= vieux) PASSES.put(o.get("n").getAsString() + "|" + o.get("d").getAsString(), q);
        }
        if (plies < 1000) return; if (base == null) base = copie(); JsonObject o = new JsonObject(), h = new JsonObject(); base.forEach((k, v) -> h.add(k, json(v))); o.add("tenus", h); garder.addFirst(o.toString()); Voyage.ecrire(journal(), (String.join("\n", garder) + "\n").getBytes(StandardCharsets.UTF_8));
    }
    private static Map<String, Map<String, Integer>> copie() { Map<String, Map<String, Integer>> m = new HashMap<>(); TENUS.forEach((k, v) -> m.put(k, new HashMap<>(v))); return m; }
    private static Map<String, Integer> nombres(JsonObject o) { Map<String, Integer> m = new HashMap<>(); o.entrySet().forEach(e -> m.put(e.getKey(), e.getValue().getAsInt())); return m; }
    private static JsonObject json(Map<String, Integer> m) { JsonObject o = new JsonObject(); m.forEach(o::addProperty); return o; }

    // --- le registre --------------------------------------------------------------------------------------------------
    /** Ce que `de` avait passe à `a`, pile par pile : une pile passe entière ou reste. Vide = ici : on peut toujours en laisser partir. Redemandé, le même numéro donne la même réponse. */
    private static synchronized Map<String, Integer> passer(String numero, String de, String a, Map<String, List<Integer>> quoi) throws IOException {
        String k = numero + "|" + de; var la = PASSES.get(k); if (la != null) return la; Map<String, Integer> oui = new HashMap<>(); var ses = TENUS.getOrDefault(de, Map.of()); quoi.forEach((e, piles) -> { int m = 0, reste = de.isEmpty() ? Integer.MAX_VALUE : ses.getOrDefault(e, 0); for (int n : piles) if (n > 0 && n <= reste) { m += n; reste -= n; } if (m > 0) oui.put(e, m); });
        JsonObject o = new JsonObject(); o.addProperty("t", System.currentTimeMillis()); o.addProperty("n", numero); o.addProperty("d", de); o.addProperty("a", a); o.add("l", json(oui));
        try (var c = java.nio.channels.FileChannel.open(journal(), StandardOpenOption.CREATE, StandardOpenOption.APPEND)) { c.write(java.nio.ByteBuffer.wrap((o + "\n").getBytes(StandardCharsets.UTF_8))); c.force(false); }
        bouger(de, a, oui); PASSES.put(k, oui); return oui;
    }
    private static void bouger(String de, String a, Map<String, Integer> l) {
        l.forEach((e, n) -> { if (!de.isEmpty()) { var m = TENUS.computeIfAbsent(de, x -> new HashMap<>()); if (m.merge(e, -n, Integer::sum) <= 0) m.remove(e); } if (!a.isEmpty()) TENUS.computeIfAbsent(a, x -> new HashMap<>()).merge(e, n, Integer::sum); });
    }
    /** Combien d'objets d'ici sont ailleurs : clé → nombre. */
    static synchronized Map<String, Integer> dehors() { Map<String, Integer> m = new TreeMap<>(); TENUS.forEach((k, v) -> { int n = v.values().stream().mapToInt(x -> x).sum(); if (n > 0) m.put(k, n); }); return m; }

    // --- les objets d'un voyageur --------------------------------------------------------------------------------------
    /** Chaque objet, là où le jeu en range ; jamais ailleurs, pour ne pas toucher à une donnée qui y ressemble. */
    private static void chaque(CompoundTag t, Consumer<CompoundTag> f) {
        CompoundTag d = t.getCompound("donnees"); if (t.getString("genre").equals("objet")) objet(d, f); else corps(d, f, 0);
    }
    private static void corps(CompoundTag d, Consumer<CompoundTag> f, int fond) {
        if (fond > 8) return; for (String k : List.of("Inventory", "EnderItems", "HandItems", "ArmorItems", "Items")) objets(d.getList(k, Tag.TAG_COMPOUND), f, false); for (String k : List.of("body_armor_item", "SaddleItem", "Item")) if (d.contains(k, Tag.TAG_COMPOUND)) objet(d.getCompound(k), f);
        for (Tag p : d.getList("Passengers", Tag.TAG_COMPOUND)) corps((CompoundTag) p, f, fond + 1);
    }
    private static void objets(ListTag l, Consumer<CompoundTag> f, boolean range) { for (Tag x : l) { CompoundTag c = (CompoundTag) x; if (range) c = c.getCompound("item"); objet(c, f); } }
    private static void objet(CompoundTag c, Consumer<CompoundTag> f) {
        if (!c.contains("id", Tag.TAG_STRING) || c.getInt("count") < 1) return; CompoundTag k = c.getCompound("components"); objets(k.getList("minecraft:container", Tag.TAG_COMPOUND), f, true); objets(k.getList("minecraft:bundle_contents", Tag.TAG_COMPOUND), f, false); objets(k.getList("minecraft:charged_projectiles", Tag.TAG_COMPOUND), f, false); f.accept(c);
    }
    private static CompoundTag cachet(CompoundTag c) { return c.getCompound("components").getCompound(C); }
    private static void poser(CompoundTag c, CompoundTag cachet) { CompoundTag k = c.getCompound("components"); if (cachet == null) k.remove(C); else k.put(C, cachet); if (k.isEmpty()) c.remove("components"); else c.put("components", k); }
    static String empreinte(CompoundTag c) { CompoundTag k = c.getCompound("components").copy(); LIBRE.forEach(k::remove); return Univers.empreinte((c.getString("id") + k).getBytes(StandardCharsets.UTF_8)).substring(0, 32); }
    private static String dit(String u, String e) { return "nexus/objet/1\n" + u + "\n" + e; }
    private static boolean bon(CompoundTag k, String e) { return k.getString("e").equals(e) && k.getString("u").length() <= 40 && signe(k.getString("o"), dit(k.getString("u"), e), k.getString("s")); }
    /** Il se disait d'ailleurs, et son univers d'origine ne le connaît pas : il porte le nom de là où il a été fait. */
    private static CompoundTag copie(String o, String u, String e, String disait) { CompoundTag k = new CompoundTag(); k.putString("o", o); k.putString("u", u); k.putString("e", e); k.putString("s", ""); k.putString("f", disait); return k; }

    // --- partir -------------------------------------------------------------------------------------------------------
    private static String texte(CompoundTag c) { StringBuilder s = new StringBuilder("nexus/cession/1"); for (String k : List.of("n", "o", "d", "a")) s.append('\n').append(c.getString(k)); CompoundTag l = c.getCompound("l"); l.getAllKeys().stream().sorted().forEach(e -> s.append('\n').append(e).append(' ').append(Arrays.toString(l.getIntArray(e)))); return s.toString(); }
    private static CompoundTag cession(String n, String o, String a, Map<String, List<Integer>> l) { CompoundTag c = new CompoundTag(), m = new CompoundTag(); l.forEach(m::putIntArray); c.putString("n", n); c.putString("o", o); c.putString("d", moi); c.putString("a", a); c.put("l", m); c.putString("s", signer(texte(c))); return c; }
    /** Le voyageur va chez `v` : les objets d'ici prennent leur cachet, ceux d'ailleurs sont cédés. */
    static void sceller(CompoundTag t, Voisins.Voisin v) throws IOException {
        String la = v == null ? null : v.signe(); if (moi.isEmpty() || la == null) return; String n = t.getString("numero"); Map<String, List<Integer>> natifs = new HashMap<>(); Map<String, Map<String, List<Integer>>> autres = new LinkedHashMap<>(); Map<String, CompoundTag> avant = new LinkedHashMap<>();
        chaque(t, c -> {
            regler(c); CompoundTag k = cachet(c); String e = empreinte(c); int q = c.getInt("count");
            if (!k.isEmpty() && !k.getString("o").equals(moi) && !k.contains("f") && bon(k, e)) { autres.computeIfAbsent(k.getString("o"), x -> new HashMap<>()).computeIfAbsent(e, x -> new ArrayList<>()).add(q); if (k.contains("a")) attente(k.getString("a"), avant); return; }
            CompoundTag neuf = new CompoundTag(); neuf.putString("o", moi); neuf.putString("u", Univers.id()); neuf.putString("e", e); neuf.putString("s", signer(dit(Univers.id(), e))); poser(c, neuf); natifs.computeIfAbsent(e, x -> new ArrayList<>()).add(q);
        });
        if (!natifs.isEmpty()) passer(n, "", la, natifs); ListTag l = new ListTag(); avant.values().forEach(x -> l.addAll(x.getList("cessions", Tag.TAG_COMPOUND))); autres.forEach((o, m) -> l.add(cession(n, o, la, m))); if (!l.isEmpty()) t.put("cessions", l);
    }
    private static void attente(String n, Map<String, CompoundTag> l) { try { Path p = fichier("attente", n); if (l.size() < 16 && Files.exists(p)) l.put(n, Voisins.lire(Files.readAllBytes(p))); } catch (IOException | IllegalArgumentException e) { JOURNAL.warn("attente", e); } }
    private static Path fichier(String d, String n) { return dossier.resolve(d + "/" + UUID.fromString(n) + ".nbt"); }
    /** Il n'est pas parti, ou sa copie de secours est rendue : ce qui est d'ici redevient d'ici, et le registre l'oublie là-bas. */
    static void defaire(CompoundTag t, String pourquoi) throws IOException {
        t.remove("cessions");         if (moi.isEmpty()) return; Map<String, List<Integer>> l = new HashMap<>(); chaque(t, c -> { CompoundTag k = cachet(c); if (!k.getString("o").equals(moi)) return; l.computeIfAbsent(k.getString("e"), x -> new ArrayList<>()).add(c.getInt("count")); poser(c, null); });
        Voisins.Voisin v = Voisins.voisin(t.getCompound("vers").getString("univers")); if (!l.isEmpty() && v != null && v.signe() != null) passer(t.getString("numero") + pourquoi, v.signe(), "", l);
    }

    // --- arriver (jamais sur le fil du serveur : l'origine peut mettre du temps à répondre) ------------------------------
    static void verifier(CompoundTag t, Voisins.Voisin v) throws IOException {
        String lui = v.signe(); if (moi.isEmpty() || lui == null) return; String n = UUID.fromString(t.getString("numero")).toString(); List<CompoundTag> ici = new ArrayList<>(); Map<String, List<CompoundTag>> autres = new LinkedHashMap<>();
        chaque(t, c -> {
            CompoundTag k = cachet(c); if (k.isEmpty()) return; String e = empreinte(c), o = k.getString("o"); k.remove("a");
            if (k.contains("f") || !bon(k, e)) poser(c, copie(lui, v.id, e, k.getString("u"))); else if (o.equals(moi)) ici.add(c); else if (!o.equals(lui)) autres.computeIfAbsent(o, x -> new ArrayList<>()).add(c);
        });
        if (!ici.isEmpty()) { var oui = new HashMap<>(passer(n, lui, "", compter(ici))); for (CompoundTag c : ici) { CompoundTag k = cachet(c); poser(c, prendre(oui, k.getString("e"), c.getInt("count")) ? null : copie(lui, v.id, k.getString("e"), Univers.id())); } }
        for (var x : autres.entrySet()) {
            String o = x.getKey(); ListTag l = new ListTag(); CompoundTag fin = null; for (Tag z : t.getList("cessions", Tag.TAG_COMPOUND)) { CompoundTag c = (CompoundTag) z; if (c.getString("o").equals(o)) { l.add(c); if (c.getString("n").equals(n) && c.getString("a").equals(moi) && c.getString("d").equals(lui)) fin = c; } }
            if (fin == null) { for (CompoundTag c : x.getValue()) poser(c, copie(lui, v.id, cachet(c).getString("e"), cachet(c).getString("u"))); continue; } // il n'a rien cédé
            CompoundTag a = new CompoundTag(); a.put("cessions", l); a.putString("o", o); a.putString("n", n); a.putString("d", lui); a.putString("u", v.id); CompoundTag r = demander(a);
            if (r == null) { Voyage.ecrire(fichier("attente", n), Voisins.octets(a)); for (CompoundTag c : x.getValue()) cachet(c).putString("a", n); continue; }
            for (CompoundTag c : x.getValue()) { CompoundTag k = cachet(c); if (!puiser(r, k.getString("e"), c.getInt("count"))) poser(c, copie(lui, v.id, k.getString("e"), k.getString("u"))); }
        }
        t.remove("cessions");
    }
    /** On a refusé le voyageur après avoir compté ses objets : on les recède à celui qui les garde. */
    static void recuser(CompoundTag t, Voisins.Voisin v) {
        String lui = v.signe(); if (moi.isEmpty() || lui == null) return; Map<String, Map<String, List<Integer>>> l = new HashMap<>(); String n = UUID.nameUUIDFromBytes((t.getString("numero") + "/refus").getBytes(StandardCharsets.UTF_8)).toString();
        for (Tag z : t.getList("cessions", Tag.TAG_COMPOUND)) { CompoundTag c = (CompoundTag) z, m = c.getCompound("l"); if (c.getString("a").equals(moi) && c.getString("n").equals(t.getString("numero"))) for (String e : m.getAllKeys()) l.computeIfAbsent(c.getString("o"), x -> new HashMap<>()).put(e, Arrays.stream(m.getIntArray(e)).boxed().toList()); }
        try {
            String retour = t.getString("numero") + "|" + lui; Map<String, Integer> pris; synchronized (Origine.class) { pris = PASSES.get(retour); } if (pris != null && !pris.isEmpty()) { Map<String, List<Integer>> r = new HashMap<>(); pris.forEach((e, x) -> r.put(e, List.of(x))); passer(n, "", lui, r); }
            for (var x : l.entrySet()) { ListTag c = new ListTag(); CompoundTag a = new CompoundTag(); Path p = fichier("attente", t.getString("numero")); if (Files.exists(p)) { c.addAll(Voisins.lire(Files.readAllBytes(p)).getList("cessions", Tag.TAG_COMPOUND)); } c.add(cession(n, x.getKey(), lui, x.getValue())); a.put("cessions", c); a.putString("o", x.getKey()); a.putString("n", n); a.putString("d", moi); a.putString("u", Univers.id()); if (demander(a) == null) Voyage.ecrire(fichier("attente", n), Voisins.octets(a)); }
        } catch (IOException e) { JOURNAL.warn("Cachets à rendre", e); }
    }
    private static Map<String, List<Integer>> compter(List<CompoundTag> l) { Map<String, List<Integer>> m = new HashMap<>(); l.forEach(c -> m.computeIfAbsent(cachet(c).getString("e"), x -> new ArrayList<>()).add(c.getInt("count"))); return m; }
    private static boolean prendre(Map<String, Integer> m, String e, int n) { int r = m.getOrDefault(e, 0); if (r < n) return false; m.put(e, r - n); return true; }
    private static boolean puiser(CompoundTag m, String e, int n) { int r = m.getInt(e); if (r < n) return false; m.putInt(e, r - n); return true; }
    /** Ce que l'origine accorde ; null : elle ne répond pas. */
    private static CompoundTag demander(CompoundTag a) {
        String o = a.getString("o"); Voisins.Voisin v = Voisins.parSignature(o); if (v == null) { Multivers.chercher(o); return null; } if (v.dims == null) return null;
        try { var r = Voisins.demander(v, "/cession", Voisins.octets(a)); if (r.code() != 200) return null; CompoundTag m = new CompoundTag(); nombres(JsonParser.parseString(r.texte()).getAsJsonObject()).forEach(m::putInt); return m; } catch (Exception e) { JOURNAL.info("L'origine {} ne répond pas : {}", v.id, e.toString()); return null; }
    }
    /** Ici, c'est l'origine : on nous montre des cessions, dans l'ordre. Chacune est signée par celui qui donne. */
    static Voisins.Reponse cession(byte[] b, Voisins.Voisin v) throws IOException {
        CompoundTag a = Voisins.lire(b); ListTag l = a.getList("cessions", Tag.TAG_COMPOUND); if (moi.isEmpty() || l.isEmpty() || l.size() > 64) return new Voisins.Reponse(409, "rien à céder"); Map<String, Integer> oui = Map.of();
        for (Tag z : l) {
            CompoundTag c = (CompoundTag) z; if (!c.getString("o").equals(moi) || !signe(c.getString("d"), texte(c), c.getString("s"))) return new Voisins.Reponse(409, "cession fausse"); Map<String, List<Integer>> m = new HashMap<>(); CompoundTag q = c.getCompound("l"); for (String e : q.getAllKeys()) if (e.length() == 32) m.put(e, Arrays.stream(q.getIntArray(e)).boxed().toList());
            String de = c.getString("d"), vers = c.getString("a"); if (de.equals(moi)) return new Voisins.Reponse(409, "cession fausse"); oui = passer(UUID.fromString(c.getString("n")).toString(), de, vers.equals(moi) ? "" : vers, m);
        }
        return new Voisins.Reponse(200, json(oui).toString());
    }

    // --- régler ce qui attendait ---------------------------------------------------------------------------------------
    private static volatile Object tour;
    private static void relancer(MinecraftServer s, long dans) { Object ce = tour = new Object(); Thread.ofVirtual().start(() -> { try { Thread.sleep(dans * 1000); while (tour == ce && serveur == s && s.isRunning()) { rattraper(); s.execute(Origine::distribuer); Thread.sleep(20_000); } } catch (InterruptedException e) { /* fini */ } }); }
    private static void rattraper() {
        List<Path> l; try (var x = Files.list(dossier.resolve("attente"))) { l = x.filter(p -> p.toString().endsWith(".nbt")).limit(200).toList(); } catch (IOException e) { return; }
        for (Path p : l) try { CompoundTag a = Voisins.lire(Files.readAllBytes(p)), r = demander(a); if (r == null) continue; CompoundTag k = new CompoundTag(); k.put("oui", r); k.putString("o", a.getString("o")); k.putString("d", a.getString("d")); k.putString("u", a.getString("u")); Voyage.ecrire(fichier("regles", numero(p)), Voisins.octets(k)); REGLES.put(numero(p), k); Files.delete(p); } catch (IOException | RuntimeException e) { JOURNAL.warn("Attente {}", p, e); }
    }
    /** null : toujours en attente ; sinon son cachet définitif. */
    private static CompoundTag regle(CompoundTag k, int n) {
        String a = k.getString("a"); CompoundTag r = a.isEmpty() ? null : REGLES.get(a); if (r == null || !r.getString("o").equals(k.getString("o"))) return null; CompoundTag neuf;
        if (puiser(r.getCompound("oui"), k.getString("e"), n)) { neuf = k.copy(); neuf.remove("a"); } else neuf = copie(r.getString("d"), r.getString("u"), k.getString("e"), k.getString("u"));
        try { Voyage.ecrire(fichier("regles", a), Voisins.octets(r)); } catch (IOException e) { JOURNAL.warn("regles", e); } return neuf;
    }
    private static void regler(CompoundTag c) { CompoundTag k = cachet(c); if (k.contains("a")) { CompoundTag n = regle(k, c.getInt("count")); if (n != null) poser(c, n); } }
    /** Les objets que les joueurs ont sur eux ; dans un coffre, ils attendent d'être repris ou de repartir. */
    private static void distribuer() { if (REGLES.isEmpty() || serveur == null) return; for (var j : serveur.getPlayerList().getPlayers()) { distribuer(j.getInventory()); distribuer(j.getEnderChestInventory()); } }
    private static void distribuer(Container c) { for (int i = 0; i < c.getContainerSize(); i++) { ItemStack s = c.getItem(i); CustomData d = s.get(Registre.CACHET.get()); if (d == null || !d.contains("a")) continue; CompoundTag n = regle(d.copyTag(), s.getCount()); if (n != null) { s.set(Registre.CACHET.get(), CustomData.of(n)); c.setChanged(); } } }

    // --- ce qu'on en lit ------------------------------------------------------------------------------------------------
    /** Le cachet d'un objet, même devenu souvenir. */
    static CompoundTag de(ItemStack s) { CustomData d = s.get(Registre.CACHET.get()); if (d != null) return d.copyTag(); d = s.get(Registre.ORIGINE.get()); return d == null ? new CompoundTag() : cachet(d.copyTag()); }
    private static String court(String u) { return u.replaceFirst("_[0-9a-f]{8}$", "").replace('_', ' '); }
    /** Une ligne sous le nom, ou null pour un objet d'ici : {texte, couleur}. */
    public static Object[] ligne(ItemStack s) {
        CompoundTag k = de(s); if (k.isEmpty()) return null; String u = court(k.getString("u"));
        return k.contains("f") ? new Object[]{"✕ Copie faite dans « " + u + " », pas l'original de « " + court(k.getString("f")) + " »", 0xE08A5B} : k.contains("a") ? new Object[]{"… De « " + u + " », en attente de sa confirmation", 0x9A9AA8} : new Object[]{"✦ De « " + u + " », vérifié", 0xB7A6FF};
    }
    private Origine() {}
}
