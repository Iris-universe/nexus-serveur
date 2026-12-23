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
 * D'où vient un objet, et lequel c'est. En sortant de son univers il prend un cachet (Cachet) : l'origine, l'empreinte de ce que c'est, un numéro par exemplaire, le tout signé.
 * Personne ne peut en écrire un au nom d'un autre, ni le déplacer sur autre chose ; recopié tel quel, c'est le numéro qui est en double (Sejour, Sortis). Jamais un refus : l'objet reste, au pire sans cachet.
 * Rentré chez lui, il redevient un objet ordinaire.
 */
public final class Origine {
    private static final org.slf4j.Logger JOURNAL = com.mojang.logging.LogUtils.getLogger(); private static final String C = "nexus:cachet";
    /** Ce qu'on peut faire d'un objet sans que ce soit un autre (Sac.ETAT) est hors de l'empreinte. Ceci se remarque quand même : « changé depuis ». */
    private static final List<String> MARQUES = List.of("minecraft:enchantments", "minecraft:custom_name", "minecraft:lore", "minecraft:trim", "minecraft:dyed_color", "minecraft:writable_book_content");
    /** Avant la 0.43. */
    private static final Set<String> VIEUX = Set.of(C, "minecraft:damage", "minecraft:container", "minecraft:bundle_contents", "minecraft:charged_projectiles");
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
        moi = ""; SIGNES.clear(); Sejour.vider(); if (Univers.id().isEmpty()) return;
        try { byte[] g = hexa(Files.readString(Multivers.cle(s)).strip()); String p = depuis(g); prive = KeyFactory.getInstance("Ed25519").generatePrivate(new PKCS8EncodedKeySpec(hexa("302e020100300506032b657004220420" + HexFormat.of().formatHex(g)))); moi = p; Sortis.demarrer(s); Numeros.demarrer(s); }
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
    private static Cachet cachet(CompoundTag c) { CompoundTag k = c.getCompound("components"); return k.contains(C) ? Cachet.lire(k.getCompound(C)) : null; }
    private static void poser(CompoundTag c, Cachet k) { CompoundTag t = c.getCompound("components"); if (k == null) t.remove(C); else t.put(C, k.ecrire()); if (t.isEmpty()) c.remove("components"); else c.put("components", t); }
    private static String empreinte(CompoundTag c, Set<String> libre) { CompoundTag k = c.getCompound("components").copy(); libre.forEach(k::remove); return Univers.empreinte((c.getString("id") + k).getBytes(StandardCharsets.UTF_8)).substring(0, 32); }
    static String empreinte(CompoundTag c) { return empreinte(c, Sac.ETAT); }
    /** Ses sorts, son nom, ses couleurs ; vide : rien de tout ça. */
    private static String marques(CompoundTag c) { CompoundTag k = c.getCompound("components"), m = new CompoundTag(); for (String x : MARQUES) if (k.contains(x)) m.put(x, k.get(x)); return m.isEmpty() ? "" : Univers.empreinte(m.toString().getBytes(StandardCharsets.UTF_8)).substring(0, 8); }
    private static CompoundTag donnees(ItemStack s, MinecraftServer sv) { try { return (CompoundTag) s.save(sv.registryAccess()); } catch (RuntimeException e) { return new CompoundTag(); } }
    static String genre(ItemStack s, Cachet k, MinecraftServer sv) { return k.e + "/" + marques(donnees(s, sv)); }
    static boolean change(ItemStack s, Cachet k, MinecraftServer sv) { if (s.has(Registre.ORIGINE.get())) return false; String m = marques(donnees(s, sv)); for (var l : k.lots) if (!l.f().equals(m)) return true; return false; }
    private static boolean verifie(String cle, byte[] quoi, byte[] s) { String q = cle + new String(quoi, StandardCharsets.UTF_8), h = HexFormat.of().formatHex(s); if (h.equals(VUS.get(q))) return true; if (!signe(cle, quoi, s)) return false; VUS.put(q, h); return true; }
    /** Ce qu'il y a de vrai dans ce cachet, sur cet objet-là ; null : rien. */
    private static Cachet vrai(CompoundTag c, Cachet k) {
        if (k == null || k.etat >= Cachet.FAUX || k.o.isEmpty()) return null; if (k.vieux != null) return k.e.equals(empreinte(c, VIEUX)) && verifie(k.o, ("nexus/objet/1\n" + k.u + "\n" + k.e).getBytes(StandardCharsets.UTF_8), k.vieux) ? k.etat(0) : null;
        if (!k.e.equals(empreinte(c))) return null; List<Cachet.Lot> l = k.lots.stream().filter(x -> verifie(k.o, Cachet.dit(k.u, k.e, x.f(), x.r()), x.s())).toList(); return l.isEmpty() ? null : l.size() == k.lots.size() ? k : new Cachet(k.o, k.u, k.e, l, null, k.etat);
    }

    /** Il part : chaque exemplaire d'ici prend son numéro, ceux d'ailleurs gardent le leur. Le sac d'un joueur garde les mêmes d'une fois à l'autre. */
    static void sceller(CompoundTag t) {
        if (moi.isEmpty()) return; UUID j = t.getString("genre").equals("joueur") && t.hasUUID("joueur") ? t.getUUID("joueur") : null; Map<String, List<CompoundTag>> neufs = new LinkedHashMap<>();
        chaque(t, c -> { Cachet k = cachet(c); if (k != null && k.etat >= Cachet.FAUX) return; Cachet v = vrai(c, k); if (v != null) { if (v != k) poser(c, v); return; } poser(c, null); neufs.computeIfAbsent(empreinte(c) + "/" + marques(c), x -> new ArrayList<>()).add(c); });
        neufs.forEach((g, l) -> {
            String e = g.substring(0, 32), f = g.substring(33); long[] r = Sortis.prendre(g, j, l.stream().mapToInt(c -> c.getInt("count")).sum()), reste = r; byte[] d = Cachet.dit(Univers.id(), e, f, r); byte[] s = HexFormat.of().parseHex(SIGNES.computeIfAbsent(new String(d, StandardCharsets.UTF_8), x -> HexFormat.of().formatHex(signer(d))));
            for (CompoundTag c : l) { long[] n = Plages.premiers(reste, c.getInt("count")); reste = Plages.moins(reste, n); poser(c, new Cachet(moi, Univers.id(), e, List.of(new Cachet.Lot(r, f, s, n)), null, 0)); }
        });
    }
    /** Il arrive : un cachet faux, déplacé ou d'un autre objet est retiré, où qu'il soit rangé. Les numéros se regardent ensuite, à la place où il se pose (Sejour). */
    static void verifier(CompoundTag t) { t.remove("cessions"); if (Numeros.contient(t.getCompound("donnees"))) Numeros.partout(t.getCompound("donnees"), (c, k) -> vrai(c, k)); }

    // --- ce qu'on en lit ------------------------------------------------------------------------------------------------
    /** Le cachet d'un objet ; un souvenir d'avant la 0.43 l'a encore dans ses données. */
    static Cachet de(ItemStack s) { Cachet k = Numeros.de(s); if (k != null) return k; CustomData d = s.get(Registre.ORIGINE.get()); return d == null ? null : cachet(d.copyTag()); }
    /** Un souvenir garde son cachet sur lui, comme tout le monde : les siens s'empilent. En repartant, il le reprend dans ses données d'origine. */
    static CompoundTag souvenir(CompoundTag brut, ItemStack s) { Cachet k = Numeros.de(s); if (k != null) poser(brut, k); return brut; }
    static void devenir(CompoundTag brut, ItemStack s) { Cachet k = cachet(brut); if (k == null) return; poser(brut, null); s.set(Numeros.type(), k); s.set(Registre.ORIGINE.get(), CustomData.of(brut)); }
    static String court(String u) { return u.replaceFirst("_[0-9a-f]{8}$", "").replace('_', ' '); }
    /** De quel autre univers il vient, si sa signature est vraie ; null : d'ici, ou on ne sait pas. */
    static Sceau.Cible source(ItemStack s) {
        Cachet k = de(s); if (k == null || k.etat >= Cachet.FAUX || k.o.isEmpty() || k.o.equals(moi)) return null;
        boolean v = k.vieux != null ? verifie(k.o, ("nexus/objet/1\n" + k.u + "\n" + k.e).getBytes(StandardCharsets.UTF_8), k.vieux) : k.lots.stream().anyMatch(l -> verifie(k.o, Cachet.dit(k.u, k.e, l.f(), l.r()), l.s())); return v ? new Sceau.Cible(k.o, k.u) : null;
    }
    /** Une ligne sous le nom, ou null pour un objet d'ici : {texte, couleur}. */
    public static Object[] ligne(ItemStack s) {
        Cachet k = de(s); if (k == null || k.u.isEmpty()) return null; String u = "« " + court(k.u) + " »"; if ((k.etat & Cachet.FAUX) != 0) return new Object[]{"Copie d'un objet de " + u + ", pas signée", 0x9A9AA8};
        return new Object[]{"✦ De " + u + (k.vieux != null ? ", sans numéro" : (k.etat & Cachet.CHANGE) != 0 ? ", changé depuis" : "") + ((k.etat & Cachet.ATTENTE) != 0 ? ", pas encore vérifié" : ""), (k.etat & Cachet.ATTENTE) != 0 ? 0x9A9AA8 : 0xB7A6FF};
    }
    private Origine() {}
}
