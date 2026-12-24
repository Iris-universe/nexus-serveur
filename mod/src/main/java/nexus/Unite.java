package nexus;

import java.io.*;
import java.lang.invoke.*;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.*;
import java.util.zip.*;
import li.cil.ceres.BinarySerialization;
import li.cil.sedna.Sedna;
import li.cil.sedna.api.device.*;
import li.cil.sedna.api.memory.MemoryAccessException;
import li.cil.sedna.device.memory.Memory;
import li.cil.sedna.device.rtc.*;
import li.cil.sedna.device.serial.UART16550A;
import li.cil.sedna.device.virtio.*;
import li.cil.sedna.devicetree.DeviceTreeRegistry;
import li.cil.sedna.riscv.*;

/**
 * Un ordinateur allumé : un vrai processeur RISC-V émulé (Sedna) avec sa mémoire, ses disques, son écran, son clavier, sa souris. Il exécute un vrai Linux.
 * Rien ici ne touche au monde, aux fichiers (sauf ses disques) ni au réseau de l'hôte : la machine ne voit que les périphériques qu'on lui branche. Tout tourne sur les fils d'`Ordis`, jamais sur celui du jeu.
 */
final class Unite {
    /** Ses pièces, telles que Linux les verra. `mac` null : pas de réseau. `usb` : un port de données vers un bion. */
    record Plan(int mo, int hz, int ecrans, int l, int h, byte[] mac, boolean usb, String nom) { String empreinte() { return mo + " " + hz + " " + ecrans + " " + l + " " + h + " " + (mac != null) + " " + usb; } }
    static final long RAM = 0x80000000L, NOYAU = 0x200000L; private static volatile byte[] amorce, noyau; private static final VarHandle CYCLES;
    static { Sedna.initialize(); DeviceTreeRegistry.putProvider(Cadran.class, Cadran.ARBRE); VarHandle v = null; try { Class<?> c = Class.forName("li.cil.sedna.riscv.R5CPUBase"); v = MethodHandles.privateLookupIn(c, MethodHandles.lookup()).findVarHandle(c, "mcycle", long.class); } catch (ReflectiveOperationException e) { /* sans lui, une machine freinée a aussi une horloge lente */ } CYCLES = v; }
    private static byte[] piece(String n) throws IOException { try (var in = Unite.class.getResourceAsStream("/ordi/" + n)) { if (in == null) throw new IOException("il manque " + n); return new GZIPInputStream(in, 1 << 16).readAllBytes(); } }
    private static void charger() throws IOException { if (noyau == null) synchronized (Unite.class) { if (noyau == null) { amorce = piece("amorce.gz"); noyau = piece("noyau.gz"); } } }

    final Plan plan; final List<Disque> disques; final Cadran[] cadrans; private final R5Board carte = new R5Board(); private final PhysicalMemory ram; final UART16550A serie = new UART16550A(); private final GoldfishRTC heure = new GoldfishRTC(SystemTimeRealTimeCounter.get());
    private final List<VirtIOBlockDevice> lecteurs = new ArrayList<>(); final VirtIOKeyboardDevice clavier; final Souris souris; final VirtIONetworkDevice reseau; final VirtIOConsoleDevice usb; private final List<Object> gardes = new ArrayList<>(); private int prise = 1;
    /** Ce qu'on lui demande depuis le jeu : fait entre deux tranches, sur son fil. */ final Queue<Runnable> demandes = new ConcurrentLinkedQueue<>();
    private long avant = System.nanoTime(); private double du; /** Part de sa vitesse qui lui reste : 1, ou moins s'il chauffe. */ volatile double vitesse = 1; volatile boolean arretee; long faits, cpu; private boolean fermee;

    Unite(Plan p, List<Disque> d) throws IOException {
        charger(); plan = p; disques = List.copyOf(d); ram = Memory.create(p.mo << 20); carte.addDevice(RAM, ram); garder(serie, serie.getInterrupt()); garder(heure, heure.getInterrupt());
        for (Disque x : d) { var v = new VirtIOBlockDevice(carte.getMemoryMap(), x); lecteurs.add(v); garder(v, v.getInterrupt()); }
        garder(clavier = new VirtIOKeyboardDevice(carte.getMemoryMap()), clavier.getInterrupt()); garder(souris = new Souris(carte.getMemoryMap()), souris.getInterrupt());
        if (p.mac != null) { reseau = new VirtIONetworkDevice(carte.getMemoryMap()); mac(reseau, p.mac); garder(reseau, reseau.getInterrupt()); } else reseau = null;
        if (p.usb) garder(usb = new VirtIOConsoleDevice(carte.getMemoryMap()), usb.getInterrupt()); else usb = null;
        cadrans = new Cadran[p.ecrans]; for (int i = 0; i < p.ecrans; i++) { cadrans[i] = new Cadran(p.l, p.h); /* à une adresse ronde : un programme peut la prendre en mémoire telle quelle */ if (!carte.addDevice(0x20000000L + i * 0x1000000L, cadrans[i])) throw new IOException("pas de place pour l'écran"); }
        carte.getCpu().setFrequency(p.hz); carte.getSystemController().getInterrupt().set(prise++, carte.getInterruptController()); carte.setBootArguments(System.getProperty("ordi.args", "root=/dev/vda rw nom=" + p.nom)); demarrer();
    }
    private void garder(MemoryMappedDevice d, li.cil.sedna.api.Interrupt i) throws IOException { i.set(prise++, carte.getInterruptController()); if (carte.addDevice(d).isEmpty()) throw new IOException("pas de place pour " + d); gardes.add(d); }
    private static void mac(VirtIONetworkDevice r, byte[] m) { try { var f = VirtIONetworkDevice.class.getDeclaredField("mac"); f.setAccessible(true); System.arraycopy(m, 0, (byte[]) f.get(r), 0, 6); } catch (ReflectiveOperationException e) { /* il garde la sienne, au hasard */ } }
    private void demarrer() throws IOException { try { carte.reset(); ram.store(0, ByteBuffer.wrap(amorce)); ram.store((int) NOYAU, ByteBuffer.wrap(noyau)); carte.initialize(); carte.setRunning(true); } catch (MemoryAccessException e) { throw new IOException(e); } }

    // --- tourner --------------------------------------------------------------------------------------------------------------------------
    /** Rattrape le temps passé, sans dépasser `nanos` de processeur. Ce qu'elle n'a pas pu faire est perdu, comme sur une machine lente : son horloge reste à l'heure. Rend le temps de processeur pris. */
    long tranche(long nanos) {
        if (arretee) return 0; long t0 = System.nanoTime(); du += (t0 - avant) * 1e-9 * plan.hz; avant = t0; double max = plan.hz * .1; if (du > max) { voler((long) (du - max)); du = max; }
        for (Runnable r; (r = demandes.poll()) != null; ) r.run();
        while (du > 0) {
            int n = (int) Math.min(du, 8000) + 1; du -= n; int k = vitesse >= 1 ? n : Math.max(1, (int) (n * vitesse)); if (k < n) voler(n - k); if (!frappes.isEmpty() && (frappe -= n) <= 0) { frappe = plan.hz / 200; taper(frappes.poll()); } carte.step(k); faits += k; for (Disque d : disques) if (d.peine > 0) { double c = d.peine * 1e-9 * plan.hz; d.peine = 0; du -= c; voler((long) c); } for (int v; (v = serie.read()) != -1; ) { if (dit.length() > 4000) dit.delete(0, 2000); dit.append((char) (v & 255)); } if (carte.isRestarting()) { for (Cadran c : cadrans) c.noir(); try { demarrer(); } catch (IOException e) { arretee = true; } } else if (!carte.isRunning()) { arretee = true; break; }
            if (System.nanoTime() - t0 > nanos) break;
        }
        long p = System.nanoTime() - t0; cpu += p; return p;
    }
    /** Ce qui sort de sa prise série (l'amorce, et /dev/ttyS0) : pour les essais. */ private final StringBuilder dit = new StringBuilder(); String dit() { String s = dit.toString(); dit.setLength(0); return s; }
    /** Il lui reste du temps à rattraper. */ boolean retard() { return !arretee && du > 8000; }
    private void voler(long c) { if (CYCLES != null && c > 0) CYCLES.set(carte.getCpu(), (long) CYCLES.get(carte.getCpu()) + c); }
    /** Elle repart d'une pause : le temps de la pause ne compte pas. */ void reprendre() { avant = System.nanoTime(); }
    /** Le bouton marche : Linux le reçoit et s'éteint proprement. */ void eteindre() { carte.getSystemController().requestPowerOff(); }
    long instructions() { return carte.getCpu().getInstructionsRetired(); }
    void fermer() { if (fermee) return; fermee = arretee = true; for (Disque d : disques) { d.sauver(); d.close(); } try { ram.close(); } catch (Exception e) { /* rendue quand même */ } }

    // --- clavier ---------------------------------------------------------------------------------------------------------------------------
    /** Caractère → touche et touches de modification (1 Maj, 2 AltGr), comme la carte de clavier que charge Linux. */
    private static final Map<Integer, int[]> TOUCHES = new HashMap<>(); static { try (var in = Unite.class.getResourceAsStream("/ordi/clavier.txt")) { if (in != null) for (String l : new String(in.readAllBytes(), StandardCharsets.UTF_8).split("\n")) { String[] m = l.trim().split(" "); if (m.length == 3) TOUCHES.put(Integer.parseInt(m[0]), new int[]{Integer.parseInt(m[1]), Integer.parseInt(m[2])}); } } catch (IOException e) { throw new UncheckedIOException(e); } }
    /** Ce qui reste à taper : un caractère toutes les 5 ms, sinon la machine en perd. */ private final ArrayDeque<Integer> frappes = new ArrayDeque<>(); private long frappe;
    void ecrire(int c) { if (frappes.size() < 4096) frappes.add(c); }
    private void taper(int c) { int[] t = TOUCHES.get(c); if (t == null) return; if ((t[1] & 1) != 0) clavier.sendKeyEvent(42, true); if ((t[1] & 2) != 0) clavier.sendKeyEvent(100, true); clavier.sendKeyEvent(t[0], true); clavier.sendKeyEvent(t[0], false); if ((t[1] & 2) != 0) clavier.sendKeyEvent(100, false); if ((t[1] & 1) != 0) clavier.sendKeyEvent(42, false); }

    // --- figer, reprendre ------------------------------------------------------------------------------------------------------------------
    /** Tout son état, pour repartir exactement là : à écrire quand elle ne tourne pas. */
    void figer(OutputStream vers) throws IOException {
        try (var o = new DataOutputStream(new BufferedOutputStream(new DeflaterOutputStream(vers, new Deflater(1), 1 << 16), 1 << 16))) {
            o.writeInt(3); o.writeUTF(plan.empreinte()); o.writeUTF(plan.nom); o.writeInt(disques.size()); for (Disque d : disques) { o.writeUTF(d.fichier.getFileName().toString()); o.writeLong(d.tour()); } bloc(o, carte); for (Object g : gardes) bloc(o, g); for (Cadran c : cadrans) o.write(c.image);
            ByteBuffer b = ByteBuffer.allocate(1 << 16); for (int i = 0; i < ram.getLength(); i += b.capacity()) { b.clear(); ram.load(i, b); o.write(b.array()); }
        } catch (MemoryAccessException | RuntimeException e) { throw new IOException(e); }
    }
    private static void bloc(DataOutputStream o, Object x) throws IOException { try { ByteBuffer b = BinarySerialization.serialize(x); byte[] t = new byte[b.remaining()]; b.get(t); o.writeInt(t.length); o.write(t); } catch (li.cil.ceres.api.SerializationException e) { throw new IOException(e); } }
    private static void bloc(DataInputStream i, Object x) throws IOException { int n = i.readInt(); if (n < 0 || n > 1 << 22) throw new IOException("état abîmé"); try { BinarySerialization.deserialize(ByteBuffer.wrap(i.readNBytes(n)), x); } catch (li.cil.ceres.api.SerializationException e) { throw new IOException(e); } }
    /** Reprend cet état. Refuse si les pièces ne sont plus les mêmes ou si un disque a servi ailleurs : il faut alors redémarrer. */
    void reprendre(InputStream de) throws IOException {
        try (var i = new DataInputStream(new BufferedInputStream(new InflaterInputStream(de), 1 << 16))) {
            if (i.readInt() != 3 || !i.readUTF().equals(plan.empreinte())) throw new IOException("ce n'est plus la même machine"); i.readUTF(); if (i.readInt() != disques.size()) throw new IOException("ce ne sont plus les mêmes disques"); for (Disque d : disques) if (!i.readUTF().equals(d.fichier.getFileName().toString()) | i.readLong() != d.tour()) throw new IOException("un disque a servi ailleurs");
            bloc(i, carte); for (Object g : gardes) bloc(i, g); for (Cadran c : cadrans) c.remettre(i.readNBytes(c.image.length)); byte[] b = new byte[1 << 16]; for (int k = 0; k < ram.getLength(); k += b.length) { i.readFully(b); ram.store(k, ByteBuffer.wrap(b)); }
            carte.getCpu().invalidateCaches(); reprendre();
        } catch (MemoryAccessException | RuntimeException e) { throw new IOException(e); }
    }
}
