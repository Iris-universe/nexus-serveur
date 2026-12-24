package nexus;

import java.nio.*;
import java.nio.charset.StandardCharsets;
import li.cil.sedna.api.memory.MemoryMap;
import li.cil.sedna.device.virtio.AbstractVirtIOInputDevice;

/** La souris d'un ordinateur : elle dit où elle est sur l'écran (0 à 32767), ses trois boutons et sa molette. */
final class Souris extends AbstractVirtIOInputDevice {
    static final int MAX = 32767, SYN = 0, KEY = 1, REL = 2, ABS = 3, GAUCHE = 0x110, MOLETTE = 8;
    Souris(MemoryMap m) { super(m); }
    void aller(int x, int y) { putEvents(packEvent(ABS, 0, Math.clamp(x, 0, MAX)), packEvent(ABS, 1, Math.clamp(y, 0, MAX)), packEvent(SYN, 0, 0)); }
    /** 0 gauche, 1 droite, 2 milieu. */ void bouton(int b, boolean bas) { if (b >= 0 && b < 3) putEvents(packEvent(KEY, GAUCHE + b, bas ? 1 : 0), packEvent(SYN, 0, 0)); }
    void molette(int n) { putEvents(packEvent(REL, MOLETTE, Math.clamp(n, -5, 5)), packEvent(SYN, 0, 0)); }
    @Override protected int generateConfigUnion(int select, int sub, ByteBuffer c) {
        c.order(ByteOrder.LITTLE_ENDIAN);
        switch (select) {
            case VIRTIO_INPUT_CFG_SELECT_ID_NAME -> c.put("souris".getBytes(StandardCharsets.US_ASCII));
            case VIRTIO_INPUT_CFG_SELECT_EV_BITS -> { switch (sub) { case KEY -> { c.position(GAUCHE / 8); c.put((byte) 7); } case REL -> { c.position(1); c.put((byte) 1); } case ABS -> c.put((byte) 3); default -> {} } }
            case VIRTIO_INPUT_CFG_SELECT_ABS_INFO -> { if (sub < 2) c.putInt(0).putInt(MAX).putInt(0).putInt(0).putInt(0); }
            default -> {}
        }
        return c.position();
    }
}
