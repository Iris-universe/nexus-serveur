package nexus;

import java.lang.invoke.*;
import java.nio.ByteOrder;
import java.util.*;
import li.cil.sedna.api.device.MemoryMappedDevice;
import li.cil.sedna.api.devicetree.*;
import li.cil.sedna.api.memory.MemoryMap;

/**
 * L'image d'un ordinateur : une mémoire d'écran que son Linux voit comme un « simple-framebuffer » (16 bits par point, 5-6-5), et ce qui a changé depuis le dernier envoi, par carreaux de 16.
 * Un périphérique, pas de la mémoire : sinon Linux la compterait dans sa RAM.
 */
final class Cadran implements MemoryMappedDevice {
    static final int CARREAU = 16; private static final VarHandle S = MethodHandles.byteArrayViewVarHandle(short[].class, ByteOrder.LITTLE_ENDIAN), I = MethodHandles.byteArrayViewVarHandle(int[].class, ByteOrder.LITTLE_ENDIAN), L = MethodHandles.byteArrayViewVarHandle(long[].class, ByteOrder.LITTLE_ENDIAN);
    final int l, h; final byte[] image; private final byte[] vu; private final boolean[] sale; private final int taille; private boolean change; /** Un programme y a dessiné autre chose que du noir. */ volatile boolean sert;
    Cadran(int l, int h) { if (l % CARREAU != 0 || h % CARREAU != 0 || l * h > 1 << 20) throw new IllegalArgumentException(l + " × " + h); this.l = l; this.h = h; image = new byte[l * h * 2]; vu = new byte[image.length]; sale = new boolean[h / CARREAU]; taille = (image.length + 4095) & ~4095; }
    @Override public int getLength() { return taille; }
    @Override public long load(int o, int t) { int n = 1 << t; if (o < 0 || o + n > image.length) return 0; return switch (t) { case 0 -> image[o]; case 1 -> (short) S.get(image, o); case 2 -> (int) I.get(image, o); default -> (long) L.get(image, o); }; }
    @Override public void store(int o, long v, int t) { int n = 1 << t; if (o < 0 || o + n > image.length) return; switch (t) { case 0 -> image[o] = (byte) v; case 1 -> S.set(image, o, (short) v); case 2 -> I.set(image, o, (int) v); default -> L.set(image, o, v); } sale[o / (l * 2 * CARREAU)] = true; change = true; if (v != 0) sert = true; }
    boolean change() { return change; }
    void noir() { sert = false; Arrays.fill(image, (byte) 0); Arrays.fill(sale, true); change = true; }
    /** Rejoue une image gardée. */ void remettre(byte[] b) { System.arraycopy(b, 0, image, 0, Math.min(b.length, image.length)); for (byte x : b) if (x != 0) { sert = true; break; } Arrays.fill(sale, true); change = true; }

    /** Les carreaux qui ont changé depuis la dernière fois : numéro (2 octets) puis ses points. null : rien. `tout` : l'image entière telle qu'envoyée. */
    byte[] carreaux(boolean tout) {
        if (!tout && !change) return null; int cx = l / CARREAU, pas = l * 2, large = CARREAU * 2; var s = new java.io.ByteArrayOutputStream(tout ? image.length + 4096 : 4096);
        for (int j = 0; j < sale.length; j++) { if (!tout && !sale[j]) continue; if (!tout) sale[j] = false; for (int i = 0; i < cx; i++) { int o = j * CARREAU * pas + i * large; boolean d = tout; for (int y = 0; y < CARREAU && !d; y++) d = !Arrays.equals(image, o + y * pas, o + y * pas + large, vu, o + y * pas, o + y * pas + large); if (!d) continue; int n = j * cx + i; s.write(n); s.write(n >> 8); for (int y = 0; y < CARREAU; y++) { if (!tout) System.arraycopy(image, o + y * pas, vu, o + y * pas, large); s.write(vu, o + y * pas, large); } } }
        if (!tout) change = false; return s.size() == 0 ? null : s.toByteArray();
    }

    /** Ce que Linux en apprend au démarrage. */
    static final DeviceTreeProvider ARBRE = new DeviceTreeProvider() {
        @Override public Optional<String> getName(li.cil.sedna.api.device.Device d) { return Optional.of("framebuffer"); }
        @Override public void visit(DeviceTree n, MemoryMap m, li.cil.sedna.api.device.Device d) { Cadran c = (Cadran) d; n.addProp("compatible", "simple-framebuffer").addProp("width", c.l).addProp("height", c.h).addProp("stride", c.l * 2).addProp("format", "r5g6b5"); }
    };
}
