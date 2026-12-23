package nexus;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.security.*;
import java.security.spec.*;
import java.util.*;
import java.util.function.Consumer;
import net.minecraft.nbt.*;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;

/**
 * D'où vient un objet : une information, jamais un refus. Un objet qui quitte son univers porte un cachet {o : clé publique de l'origine, u : son nom, e : empreinte du contenu, s : signature}.
 * Personne ne peut en écrire un au nom d'un autre. Le même contenu a le même cachet : les piles s'empilent toujours. Rentré chez lui, il redevient un objet ordinaire.
 */
public final class Origine {
    private static final org.slf4j.Logger JOURNAL = com.mojang.logging.LogUtils.getLogger(); private static final String C = "nexus:cachet";
    /** Change en vivant avec l'objet, ou se vérifie à part : hors de l'empreinte. */
    private static final Set<String> LIBRE = Set.of(C, "minecraft:damage", "minecraft:container", "minecraft:bundle_contents", "minecraft:charged_projectiles");
    private static volatile String moi = ""; private static volatile PrivateKey prive;
    /** Les signatures déjà faites ou déjà vérifiées : le sac est signé à chaque changement, ses objets une seule fois. */
    private static final Map<String, String> SIGNES = memoire(); private static final Map<String, String> VUS = memoire();
    private static Map<String, String> memoire() { return Collections.synchronizedMap(new LinkedHashMap<>() { @Override protected boolean removeEldestEntry(Map.Entry<String, String> e) { return size() > 4096; } }); }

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
    static byte[] signer(byte[] quoi) { try { Signature s = Signature.getInstance("Ed25519"); s.initSign(prive); s.update(quoi); return s.sign(); } catch (GeneralSecurityException e) { throw new IllegalStateException(e); } }
    static boolean signe(String cle, byte[] quoi, byte[] s) {
        if (!Lien.cleBonne(cle) || s.length != 64) return false;
        try { Signature v = Signature.getInstance("Ed25519"); v.initVerify(KeyFactory.getInstance("Ed25519").generatePublic(new X509EncodedKeySpec(hexa("302a300506032b6570032100" + cle)))); v.update(quoi); return v.verify(s); } catch (GeneralSecurityException | IllegalArgumentException e) { return false; }
    }
    static void demarrer(MinecraftServer s) {
        moi = ""; SIGNES.clear(); if (Univers.id().isEmpty()) return;
        try { byte[] g = hexa(Files.readString(Multivers.cle(s)).strip()); String p = depuis(g); prive = KeyFactory.getInstance("Ed25519").generatePrivate(new PKCS8EncodedKeySpec(hexa("302e020100300506032b657004220420" + HexFormat.of().formatHex(g)))); moi = p; }
        catch (IOException | GeneralSecurityException | RuntimeException e) { JOURNAL.error("La clé de cet univers ne s'ouvre pas : le sac des joueurs ne pourra pas les suivre", e); }
    }

    /** Chaque objet, là où le jeu en range ; jamais ailleurs, pour ne pas toucher à une donnée qui y ressemble. */
    private static void chaque(CompoundTag t, Consumer<CompoundTag> f) {
        CompoundTag d = t.getCompound("donnees"); if (t.getString("genre").equals("objet")) objet(d, f); else corps(d, f, 0);
    }
    static void corps(CompoundTag d, Consumer<CompoundTag> f, int fond) {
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
    private static boolean verifie(String cle, String quoi, String s) {
        String q = cle + quoi; if (s.equals(VUS.get(q))) return true; if (s.length() != 128 || !s.matches("[0-9a-f]+") || !signe(cle, quoi.getBytes(StandardCharsets.UTF_8), hexa(s))) return false; VUS.put(q, s); return true;
    }
    private static boolean bon(CompoundTag k, String e) { return k.getString("e").equals(e) && k.getString("u").length() <= 40 && verifie(k.getString("o"), dit(k.getString("u"), e), k.getString("s")); }

    /** Il part : les objets d'ici prennent leur cachet, ceux d'ailleurs gardent le leur. */
    static void sceller(CompoundTag t) {
        if (moi.isEmpty()) return;
        chaque(t, c -> {
            String e = empreinte(c); if (bon(cachet(c), e)) return; CompoundTag k = new CompoundTag(); k.putString("o", moi); k.putString("u", Univers.id()); k.putString("e", e);
            k.putString("s", SIGNES.computeIfAbsent(e, x -> HexFormat.of().formatHex(signer(dit(Univers.id(), x).getBytes(StandardCharsets.UTF_8))))); poser(c, k);
        });
    }
    /** Il arrive, ou il n'est pas parti : ce qui est d'ici redevient ordinaire, un cachet faux est retiré. */
    static void verifier(CompoundTag t) { t.remove("cessions"); chaque(t, c -> { CompoundTag k = cachet(c); if (k.isEmpty()) return; k.remove("a"); if (k.getString("o").equals(moi) || !bon(k, empreinte(c))) poser(c, null); }); }

    // --- ce qu'on en lit ------------------------------------------------------------------------------------------------
    /** Le cachet d'un objet, même devenu souvenir. */
    static CompoundTag de(ItemStack s) { CustomData d = s.get(Registre.CACHET.get()); if (d != null) return d.copyTag(); d = s.get(Registre.ORIGINE.get()); return d == null ? new CompoundTag() : cachet(d.copyTag()); }
    static String court(String u) { return u.replaceFirst("_[0-9a-f]{8}$", "").replace('_', ' '); }
    /** De quel autre univers il vient, si sa signature est vraie ; null : d'ici, ou on ne sait pas. */
    static Sceau.Cible source(ItemStack s) { CompoundTag k = de(s); String o = k.getString("o"), u = k.getString("u"); return !o.isEmpty() && !o.equals(moi) && u.length() <= 40 && verifie(o, dit(u, k.getString("e")), k.getString("s")) ? new Sceau.Cible(o, u) : null; }
    /** Une ligne sous le nom, ou null pour un objet d'ici : {texte, couleur}. */
    public static Object[] ligne(ItemStack s) { CompoundTag k = de(s); return k.isEmpty() ? null : new Object[]{"✦ De « " + court(k.getString("u")) + " »", 0xB7A6FF}; }
    private Origine() {}
}
