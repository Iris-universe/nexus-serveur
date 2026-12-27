package nexus;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.security.*;
import java.security.spec.*;
import java.util.*;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.item.ItemStack;

/** La clé d'un univers : elle signe ce qu'il dit, et c'est elle qui le nomme pour de vrai. */
public final class Origine {
    private static final org.slf4j.Logger JOURNAL = com.mojang.logging.LogUtils.getLogger();
    private static volatile String moi = ""; private static volatile PrivateKey prive;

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
        moi = ""; if (Univers.id().isEmpty()) return;
        try { byte[] g = hexa(Files.readString(Multivers.cle(s)).strip()); String p = depuis(g); prive = KeyFactory.getInstance("Ed25519").generatePrivate(new PKCS8EncodedKeySpec(hexa("302e020100300506032b657004220420" + HexFormat.of().formatHex(g)))); moi = p; }
        catch (IOException | GeneralSecurityException | RuntimeException e) { JOURNAL.error("La clé de cet univers ne s'ouvre pas : personne ne pourra passer par ses portes", e); }
    }

    static String court(String u) { return u.replaceFirst("_[0-9a-f]{8}$", "").replace('_', ' '); }
    /** Une ligne sous le nom d'un objet venu d'ailleurs avant la 0.73, ou null : {texte, couleur}. */
    public static Object[] ligne(ItemStack s) {
        Cachet k = s.get(Registre.CACHET.get()); if (k == null || k.u().isEmpty()) return null; String u = "« " + court(k.u()) + " »"; return k.copie() ? new Object[]{"Copie d'un objet de " + u, 0x9A9AA8} : new Object[]{"✦ De " + u, 0xB7A6FF};
    }
    private Origine() {}
}
