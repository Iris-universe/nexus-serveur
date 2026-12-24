package nexus;

import com.google.gson.*;
import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.locks.ReentrantLock;
import java.util.zip.Deflater;
import net.minecraft.core.*;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.*;
import net.minecraft.sounds.*;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * Les ordinateurs : un boîtier, et dedans de vraies pièces qui comptent toutes (`ordi` dans leur fichier). Un clic sur la façade l'allume ; un vrai Linux démarre (Unite), sur le disque qu'on y a mis.
 * Ici : ce qui est monté, ce qui est branché, qui regarde. La machine elle-même tourne sur ses propres fils, avec un plafond de processeur, de mémoire et de nombre ; loin de tout joueur, elle s'arrête sur place.
 */
public final class Ordi {
    /** Ce qu'une pièce est pour un ordinateur. `mo` : mémoire, ou taille du disque ; `lent` : un disque dur ; `zone` : l'image sur la façade d'un écran (x0, y0, x1, y1, z), en mm. */
    record Role(String quoi, int mo, int mhz, int watts, boolean lent, int[] zone, /** Un portable : ce qu'il devient quand on l'ouvre ou le ferme. */ String autre) {
        static final Set<String> TOUS = Set.of("boitier", "panneau", "carte-mere", "cpu", "ventirad", "ram", "disque", "alim", "gpu", "wifi", "ventilo", "ecran", "clavier", "souris", "portable", "accu", "dock");
        static Role lire(JsonObject o) {
            String q = Univers.texte(o, "role", ""); if (!TOUS.contains(q)) throw new IllegalStateException("ordi : role parmi " + new TreeSet<>(TOUS)); int mo = n(o, "mo", 0, 128); if (q.equals("ram") && (mo < 8 || mo > 64 || Integer.bitCount(mo) != 1) || q.equals("disque") && mo != 64 && mo != 128) throw new IllegalStateException("ordi : mo refusé (barrette de 8, 16, 32 ou 64 ; disque de 64 ou 128)");
            int mhz = n(o, "mhz", 0, 50); if ((q.equals("cpu") || q.equals("portable")) && mhz < 10) throw new IllegalStateException("ordi : mhz de 10 à 50"); int[] z = null; if (q.equals("ecran") || q.equals("portable") && o.has("zone")) { var a = Univers.liste(o, "zone"); if (a.size() != 5) throw new IllegalStateException("ordi : zone [x0, y0, x1, y1, z]"); z = new int[5]; for (int i = 0; i < 5; i++) z[i] = Math.clamp(a.get(i).getAsInt(), 0, 1024); }
            String autre = Univers.texte(o, "autre", ""); if (q.equals("portable") && !Univers.COMPLET.matcher(autre).matches()) throw new IllegalStateException("ordi : autre = l'autre forme du portable, ouverte ou fermée"); return new Role(q, mo, mhz, n(o, "watts", 0, 500), o.has("lent") && o.get("lent").getAsBoolean(), z, q.equals("portable") ? autre : null);
        }
        private static int n(JsonObject o, String k, int min, int max) { int v = o.has(k) ? o.get(k).getAsInt() : min; if (v < min || v > max) throw new IllegalStateException("ordi : " + k + " de " + min + " à " + max); return v; }
        /** Il a tout sur lui : carte, processeur, écran, clavier. */ boolean portable() { return quoi.equals("portable"); } boolean ouvert() { return portable() && zone != null; }
        /** Un clic y fait quelque chose. */ boolean cliquable() { return portable() || quoi.equals("boitier") || quoi.equals("ecran") || quoi.equals("clavier") || quoi.equals("souris"); }
    }
    private static final Role RIEN = new Role("", 0, 0, 0, false, null, null); private static final Map<String, Role> ROLES = new ConcurrentHashMap<>();
    static void oublier() { ROLES.clear(); }
    static Role de(String id) { if (id.indexOf(':') < 0) return null; Role r = ROLES.computeIfAbsent(id, k -> { var d = Univers.connue(k); return d == null || !d.brut().has("ordi") || !Univers.ici(k) ? RIEN : Role.lire(d.brut().getAsJsonObject("ordi")); }); return r == RIEN ? null : r; }
    static boolean est(Posee p, String quoi) { Role r = de(p.pose.id()); return r != null && r.quoi.equals(quoi); }
    static boolean cliquable(JsonObject brut) { return brut.has("ordi") && Role.lire(brut.getAsJsonObject("ordi")).cliquable(); }

    /** Ce que le serveur accepte, réglé par l'univers (`ordis` dans univers.json), jamais au-delà de ces plafonds : machines allumées, Mo de mémoire en tout, cœurs de processeur en tout, Mo de disques. */
    record Regle(int machines, int mo, double coeurs, int disques) {
        static final Regle BASE = new Regle(8, 256, 1, 2048);
        static Regle lire(JsonObject u) { if (!u.has("ordis")) return BASE; JsonObject o = u.getAsJsonObject("ordis"); return new Regle((int) Univers.nombre(o, "machines", 8, 16), (int) Univers.nombre(o, "mo", 256, 512), Math.max(.1, Univers.nombre(o, "coeurs", 1, 2)), (int) Univers.nombre(o, "disques", 2048, 16384)); }
    }
    static volatile Regle regle = Regle.BASE;

    // --- ce qui est monté --------------------------------------------------------------------------------------------------------------------
    record Cle(ServerLevel l, BlockPos pos, Pose pose) { CadreBE cadre() { return l.isLoaded(pos) && l.getBlockEntity(pos) instanceof CadreBE b ? b : null; } Posee boitier() { CadreBE b = cadre(); return b == null ? null : b.trouver(pose); } }
    /** Les pièces d'un boîtier, chacune à sa place : celle qui traîne dedans sans être montée ne compte pas. */
    record Montee(Posee boitier, Posee carte, Posee alim, Posee cpu, Posee ventirad, Posee gpu, Posee wifi, Posee ventilo, List<Posee> rams, List<Posee> disques) {
        static Montee lire(CadreBE b, Posee boitier) {
            if (est(boitier, "portable")) { List<Posee> r = new ArrayList<>(), d = new ArrayList<>(); for (Posee p : b.poses()) if (p.pose.montee() && de(p.pose.id()) != null && sur(boitier, p)) switch (de(p.pose.id()).quoi) { case "ram" -> r.add(p); case "disque" -> d.add(p); default -> {} } Comparator<Posee> o = Comparator.comparingInt((Posee p) -> p.pose.mm(Direction.Axis.X)).thenComparingInt(p -> p.pose.mm(Direction.Axis.Z)); r.sort(o); d.sort(o); return new Montee(boitier, boitier, boitier, boitier, boitier, null, boitier, boitier, r, d); }
            Posee carte = null, alim = null, cpu = null, vr = null, gpu = null, wifi = null, vent = null; List<Posee> rams = new ArrayList<>(), dd = new ArrayList<>(), l = new ArrayList<>(); for (Posee p : Montage.portees(b.poses(), boitier)) if (p.pose.montee() && de(p.pose.id()) != null) l.add(p); l.sort(Comparator.comparingInt((Posee p) -> p.pose.mm(Direction.Axis.Y)).reversed().thenComparingInt(p -> p.pose.mm(Direction.Axis.Z)).thenComparingInt(p -> p.pose.mm(Direction.Axis.X)));
            for (Posee p : l) if (sur(boitier, p)) switch (de(p.pose.id()).quoi) { case "carte-mere" -> { if (carte == null) carte = p; } case "alim" -> { if (alim == null) alim = p; } case "disque" -> dd.add(p); case "ventilo" -> vent = p; default -> {} }
            if (carte != null) for (Posee p : l) if (sur(carte, p)) switch (de(p.pose.id()).quoi) { case "cpu" -> { if (cpu == null) cpu = p; } case "ram" -> rams.add(p); case "gpu" -> { if (gpu == null) gpu = p; } case "wifi" -> { if (wifi == null) wifi = p; } case "disque" -> dd.add(0, p); default -> {} }
            if (cpu != null) for (Posee p : l) if (est(p, "ventirad") && sur(cpu, p)) vr = p; return new Montee(boitier, carte, alim, cpu, vr, gpu, wifi, vent, rams, dd);
        }
        private static boolean sur(Posee a, Posee p) { return Montage.prevue(List.of(a), p.pose); }
        List<Posee> toutes() { List<Posee> l = new ArrayList<>(); for (Posee p : Arrays.asList(boitier, carte, alim, cpu, ventirad, gpu, wifi, ventilo)) if (p != null && (l.isEmpty() || p != boitier)) l.add(p); l.addAll(rams); l.addAll(disques); return l; }
        /** Tout ce qui l'arrête net si ça change : pas le ventirad ni les ventilateurs, qu'on peut enlever en marche. */
        String signature() { StringBuilder s = new StringBuilder(); for (Posee p : toutes()) if (p == boitier || p != ventirad && p != ventilo) s.append(p.pose).append(Arrays.toString(new int[]{p.pose.mm(Direction.Axis.X), p.pose.mm(Direction.Axis.Y), p.pose.mm(Direction.Axis.Z)})).append(p.reglage.getString("disque")).append(';'); return s.toString(); }
        int mo() { int n = 0; for (Posee p : rams) n += use(p) ? de(p.pose.id()).mo / 2 : de(p.pose.id()).mo; return n; }
        int mhz() { int n = de(cpu.pose.id()).mhz; return use(cpu) ? n * 3 / 5 : n; }
        /** Une vieille pièce : la moitié d'une barrette ne répond plus, un processeur fatigué va moins vite. */ private static boolean use(Posee p) { return p.reglage.getBoolean("use"); }
        int watts() { int w = 0; for (Posee p : toutes()) w += de(p.pose.id()).watts; return w; }
    }

    // --- ce qui est branché -------------------------------------------------------------------------------------------------------------------
    record Bout(CadreBE b, Posee p) {}
    /** Ce qui est au bout des câbles de cette pièce, dans l'ordre de ses prises. */
    private static List<Bout> branches(ServerLevel l, CadreBE b, Posee p) { return branches(l, b, p, true); }
    private static List<Bout> branches(ServerLevel l, CadreBE b, Posee p, boolean ordi) {
        List<Bout> r = new ArrayList<>(); if (p.pose.bion() == null) return r; for (Montage.Point a : p.pose.bion().montage().accroches()) { if (!a.type().equals("usb-c")) continue; double[] v = Montage.point(p.pose, a);
            for (Posee c : b.poses()) { if (!c.pose.montee() || c.reglage.getString("paire").length() < 3 || c.pose.boite().inflate(.003).distanceToSqr(new Vec3(v[0], v[1], v[2]).scale(1 / 1024.)) > 1e-7 || !Montage.prevue(List.of(p), c.pose)) continue; if (Liaison.autre(l, b, c) instanceof Bout o) for (Posee q : o.b.poses()) if (q != o.p && de(q.pose.id()) != null == ordi && Montage.prevue(List.of(q), o.p.pose)) { r.add(new Bout(o.b, q)); break; } } }
        return r;
    }

    /** Ce qui n'est pas de l'ordinateur, au bout de ses câbles : la prise USB d'un groupe de bions. */
    static List<Bout> bouts(Marche m) {
        List<Bout> r = new ArrayList<>(); CadreBE b = m.cle.cadre(); Posee c = b == null ? null : b.trouver(m.cle.pose); if (c == null) return r; Montee x = Montee.lire(b, c); List<Bout> file = new ArrayList<>(m.ecrans); file.addAll(m.claviers); file.addAll(m.docks); if (x.gpu != null) file.add(new Bout(b, x.gpu)); file.add(new Bout(b, x.carte));
        for (Bout f : file) if (!f.b.isRemoved()) for (Bout o : branches(m.cle.l, f.b, f.p, false)) if (r.stream().noneMatch(y -> y.p == o.p)) r.add(o); return r;
    }

    // --- une machine allumée ----------------------------------------------------------------------------------------------------------------------
    private record Envoi(int ecran, boolean neuve, byte[] z, Set<UUID> qui) {}
    static final class Marche {
        private static int suite = 1 + new Random().nextInt(1 << 20); final int id = suite++; final Cle cle; final String signature; final Unite.Plan plan; final String carte; final List<String> noms; volatile Unite unite; volatile String panne; volatile boolean dort; final long depuis; private long eteint; double chaud; final Prise prise = new Prise();
        final ReentrantLock verrou = new ReentrantLock(); final Queue<Envoi> sorties = new ConcurrentLinkedQueue<>(); List<Bout> ecrans = List.of(), claviers = List.of(), souris = List.of(), docks = List.of(); final Map<UUID, Integer> mains = new ConcurrentHashMap<>();
        @SuppressWarnings("unchecked") final Set<UUID>[] voient = new Set[]{Set.of(), Set.of()}; @SuppressWarnings("unchecked") private final Set<UUID>[] prets = new Set[]{ConcurrentHashMap.<UUID>newKeySet(), ConcurrentHashMap.<UUID>newKeySet()}; private final long[] prochaine = new long[2]; private final Deflater zip = new Deflater(4);
        Marche(Cle c, String s, Unite.Plan p, String carte, List<String> noms) { this.noms = noms; cle = c; signature = s; plan = p; this.carte = carte; depuis = c.l.getGameTime(); }
        /** Ce que montre son écran i : le deuxième recopie le premier tant qu'aucun programme n'écrit dans le sien. */ int vue(int i) { Unite u = unite; return i == 1 && (u == null || u.cadrans.length < 2 || !u.cadrans[1].sert) ? 0 : i; }
        /** Sur le fil des machines : ce qui a changé à l'écran part pour ceux qui le voient. */
        private void peindre(Unite u) {
            long t = System.nanoTime(); for (int i = 0; i < u.cadrans.length; i++) {
                Set<UUID> v = voient[i]; prets[i].retainAll(v); boolean neufs = v.size() > prets[i].size(); if (v.isEmpty() || t < prochaine[i] && !neufs || !neufs && !u.cadrans[i].change()) continue;
                int poids = expedier(u.cadrans[i].carreaux(false), i, false, Set.copyOf(prets[i])); if (neufs) { Set<UUID> n = new HashSet<>(v); n.removeAll(prets[i]); poids += expedier(u.cadrans[i].carreaux(true), i, true, n); prets[i].addAll(n); }
                prochaine[i] = t + Math.max(mains.containsValue(i) ? 80_000_000L : 250_000_000L, poids * 1000L * 3);   // 330 Ko par seconde au plus
            }
        }
        private int expedier(byte[] b, int i, boolean neuve, Set<UUID> qui) {
            if (b == null || qui.isEmpty()) return 0; int n = 0, pas = (2 + 512) * 256; byte[] z = new byte[pas + 1024];
            for (int o = 0; o < b.length; o += pas) { zip.reset(); zip.setInput(b, o, Math.min(pas, b.length - o)); zip.finish(); int k = zip.deflate(z); sorties.add(new Envoi(i, neuve && o == 0, Arrays.copyOf(z, k), qui)); n += k; } return n * Math.min(qui.size(), 8);
        }
    }
    static final List<Marche> MARCHES = new CopyOnWriteArrayList<>(); private static final Set<Cle> A_LANCER = new LinkedHashSet<>(); private static final Set<String> OUVERTS = ConcurrentHashMap.newKeySet();
    static Marche marche(ServerLevel l, BlockPos p, Pose q) { for (Marche m : MARCHES) if (m.cle.l == l && m.cle.pos.equals(p) && m.cle.pose.equals(q)) return m; return null; }

    // --- leurs fils ----------------------------------------------------------------------------------------------------------------------------------
    /** Le temps de processeur que toutes les machines se partagent : il se remplit tout seul, à `coeurs` par seconde. */ private static final AtomicLong CREDIT = new AtomicLong(); private static volatile long rempli; private static volatile Thread[] fils; static final AtomicLong CPU = new AtomicLong();
    private static ExecutorService disques;
    private static void tourner() {
        while (fils != null) { boolean encore = false; synchronized (CREDIT) { long t = System.nanoTime(); CREDIT.set(Math.min(50_000_000, CREDIT.get() + (long) ((t - rempli) * regle.coeurs))); rempli = t; }
            for (Marche m : MARCHES) { Unite u = m.unite; if (u == null || m.dort || u.arretee || !m.verrou.tryLock()) continue; try { if (CREDIT.get() <= 0) break; long p = u.tranche(4_000_000); CREDIT.addAndGet(-p); CPU.addAndGet(p); m.prise.lire(u); m.prise.trames(u); m.peindre(u); encore |= u.retard(); } catch (Throwable e) { com.mojang.logging.LogUtils.getLogger().error("Un ordinateur s'est arrêté", e); u.arretee = true; } finally { m.verrou.unlock(); } }
            if (!encore || CREDIT.get() <= 0) try { Thread.sleep(3); } catch (InterruptedException e) { return; } }
    }
    private static Path dossier(MinecraftServer s, String quoi) { return s.getWorldPath(LevelResource.ROOT).resolve(quoi); }
    static void demarrer(MinecraftServer s) {
        Thread[] f = new Thread[2]; rempli = System.nanoTime(); fils = f; for (int i = 0; i < 2; i++) { f[i] = new Thread(Ordi::tourner, "nexus-ordi-" + i); f[i].setDaemon(true); f[i].setPriority(Thread.MIN_PRIORITY); f[i].start(); }
        disques = Executors.newSingleThreadExecutor(r -> { Thread t = new Thread(r, "nexus-disques"); t.setDaemon(true); return t; }); long n = 0; try (var l = Files.newDirectoryStream(dossier(s, "nexus_disques"), "*.nxd")) { for (Path p : l) n += Files.size(p); } catch (IOException e) { /* aucun disque encore */ } Disque.PRIS.set(n); Demenage.demarrer(dossier(s, "nexus_disques"));
        // un ordinateur figé et jamais rouvert ne garde pas sa mémoire pour toujours : les 64 derniers ; les autres redémarreront, leurs fichiers sont sur leur disque
        Path g = dossier(s, "nexus_ordis"); disques.execute(() -> { try (var l = Files.list(g)) { l.filter(p -> p.toString().endsWith(".gel")).sorted(Comparator.comparingLong((Path p) -> -p.toFile().lastModified())).skip(64).forEach(p -> p.toFile().delete()); } catch (IOException e) { /* aucun */ } }); Disque.plafond = (long) regle.disques << 20;
    }
    /** Le serveur s'arrête : chaque machine est figée comme elle est, et reprendra là. */
    static void arreter() {
        if (disques == null) return; for (Marche m : MARCHES) figer(m); MARCHES.clear(); disques.shutdown(); try { disques.awaitTermination(30, TimeUnit.SECONDS); } catch (InterruptedException e) { Thread.currentThread().interrupt(); } disques = null; fils = null; A_LANCER.clear(); BIPS.clear(); OUVERTS.clear();
    }
    private static void figer(Marche m) {
        MinecraftServer s = m.cle.l.getServer(); disques.execute(() -> { m.verrou.lock(); try { Unite u = m.unite; if (u == null) return; if (!u.arretee) { u.arretee = true; Path d = dossier(s, "nexus_ordis"), t = d.resolve(m.carte + ".p"); try { Files.createDirectories(d); for (Disque x : u.disques) x.sauver(); try (var o = Files.newOutputStream(t)) { u.figer(o); } Files.move(t, d.resolve(m.carte + ".gel"), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE); } catch (IOException e) { com.mojang.logging.LogUtils.getLogger().warn("Un ordinateur redémarrera au lieu de reprendre : {}", e.toString()); } } fermer(m); } finally { m.verrou.unlock(); } });
    }
    // --- un portable : fermé, il dort ; en main aussi. Ouvert, il reprend où il en était, avec les mêmes pièces dedans
    static String ferme(String id) { Role r = de(id); return r != null && r.ouvert() && r.autre != null ? r.autre : id; }
    /** Figé sur place, et marqué : il reprendra à l'ouverture. Rend vrai s'il tournait. */
    private static boolean endormir(ServerLevel l, CadreBE b, Posee x) { Marche m = marche(l, b.getBlockPos(), x.pose); if (m == null) return false; MARCHES.remove(m); liberer(m); figer(m); eteint(m); x.reglage.putBoolean("veille", true); return true; }
    static void ouvrir(ServerLevel l, CadreBE b, Posee x) { Role r = de(x.pose.id()); if (r == null || r.autre == null || !b.transformer(x, r.autre)) return; l.playSound(null, b.getBlockPos(), SoundEvents.WOODEN_TRAPDOOR_OPEN, SoundSource.BLOCKS, .25f, 1.8f); Posee n = b.trouver(new Pose(r.autre, x.pose.x(), x.pose.y(), x.pose.z(), x.pose.rot())); if (n != null && n.reglage.getBoolean("veille")) { n.reglage.remove("veille"); allumer(new Cle(l, b.getBlockPos().immutable(), n.pose)); } }
    static void fermer(ServerLevel l, CadreBE b, Posee x) { Role r = de(x.pose.id()); if (r == null || r.autre == null) return; endormir(l, b, x); if (b.transformer(x, r.autre)) l.playSound(null, b.getBlockPos(), SoundEvents.WOODEN_TRAPDOOR_CLOSE, SoundSource.BLOCKS, .25f, 1.8f); }
    /** On va le prendre en main. */
    static void emporter(CadreBE b, Posee x) { if (est(x, "portable")) endormir((ServerLevel) b.getLevel(), b, x); }
    private static void fermer(Marche m) { Unite u = m.unite; if (u == null) return; u.fermer(); m.unite = null; }
    /** Ses disques peuvent servir ailleurs tout de suite : le fil des disques, seul, les fermera ici avant de les rouvrir là-bas. */ private static void liberer(Marche m) { for (String k : m.noms) OUVERTS.remove(Disque.nom(k)); }

    // --- allumer, éteindre ----------------------------------------------------------------------------------------------------------------------------
    private static final Map<Cle, long[]> BIPS = new HashMap<>();
    /** Pas de message : il bipe. 1 tout va bien, 2 pas de processeur, 3 pas de mémoire, 4 pas de disque (ou illisible), 6 trop de machines allumées dans ce monde. */
    private static void bips(Cle c, int n) { BIPS.put(c, new long[]{n, c.l.getGameTime()}); }
    static void bouton(ServerLevel l, CadreBE b, Posee boitier) {
        BlockPos p = b.getBlockPos(); l.playSound(null, p, SoundEvents.STONE_BUTTON_CLICK_ON, SoundSource.BLOCKS, .3f, 1.9f); Marche m = marche(l, p, boitier.pose); long t = l.getGameTime();
        if (m == null) { allumer(new Cle(l, p.immutable(), boitier.pose)); return; } if (t - m.depuis < 10) return;
        // un appui : Linux s'éteint proprement ; s'il ne répond pas, un deuxième coupe net
        Unite u = m.unite; if (m.eteint > 0 && t - m.eteint > 40 || u == null) { if (u != null) couper(m); return; } if (m.eteint == 0) { m.eteint = t; u.demandes.add(u::eteindre); m.dort = false; }
    }
    private static boolean allumer(Cle c) {
        CadreBE b = c.cadre(); Posee boitier = c.boitier(); if (b == null || boitier == null || disques == null || marche(c.l, c.pos, c.pose) != null) return false; Montee x = Montee.lire(b, boitier); boitier.reglage.remove("marche"); b.setChanged();
        if (x.alim == null || x.carte == null || !Machines.sous(c.l, c.pos, x.alim.pose)) return false; if (x.cpu == null) { bips(c, 2); return false; } if (x.rams.isEmpty()) { bips(c, 3); return false; } if (x.disques.isEmpty()) { bips(c, 4); return false; }
        int mo = Math.min(128, x.mo()), pris = 0; for (Marche m : MARCHES) pris += m.plan.mo(); if (MARCHES.size() >= regle.machines || pris + mo > regle.mo) { bips(c, 6); return false; }
        // un disque venu d'un autre univers : ses fichiers arrivent d'abord, puis il démarre
        for (Posee d : x.disques.subList(0, Math.min(2, x.disques.size()))) if (Demenage.loin(d.reglage)) { CompoundTag avant = d.reglage.copy(); Demenage.venir(c.l.getServer(), avant, n -> { CadreBE z = c.cadre(); Posee q = z == null ? null : z.trouver(d.pose); if (q == null || !q.reglage.getString("disque").equals(avant.getString("disque"))) return; if (n == null) { bips(c, 4); return; } q.reglage.putString("disque", n); q.reglage.putString("chez", Origine.publique()); z.setChanged(); allumer(c); }); return true; }
        if (x.carte.reglage.getString("ordi").isEmpty()) x.carte.reglage.putString("ordi", neuf()); List<String> noms = new ArrayList<>(); List<Integer> tailles = new ArrayList<>(); List<Boolean> lents = new ArrayList<>();
        for (Posee d : x.disques) { if (noms.size() == 2) break; String k = d.reglage.getString("disque"); if (!k.isEmpty() && k.matches("[a-z0-9]{8,32}") && !ouvert(k)) { k = Demenage.rentrer(dossier(c.l.getServer(), "nexus_disques"), k); d.reglage.putString("disque", k); } d.reglage.putString("chez", Origine.publique()); if (k.isEmpty() || !k.matches("[a-z0-9]{8,32}") || !OUVERTS.add(Disque.nom(k))) { k = neuf(); OUVERTS.add(Disque.nom(k)); d.reglage.putString("disque", k); } noms.add(k); tailles.add(de(d.pose.id()).mo); lents.add(de(d.pose.id()).lent); }   // une copie dont l'original tourne déjà : un disque neuf
        String carte = x.carte.reglage.getString("ordi"); byte[] mac = null; if (x.wifi != null) { int h = (x.wifi.reglage.getString("mac").isEmpty() ? carte : x.wifi.reglage.getString("mac")).hashCode(); mac = new byte[]{0x5E, (byte) 0xD0, (byte) (h >> 24), (byte) (h >> 16), (byte) (h >> 8), (byte) h}; }
        boolean gpu = x.gpu != null; Unite.Plan plan = new Unite.Plan(mo, x.mhz() * 1_000_000, gpu || est(boitier, "portable") ? 2 : 1, gpu ? 1024 : 640, gpu ? 640 : 400, mac, true, "ordi"); Marche m = new Marche(c, x.signature(), plan, carte, noms); m.dort = true; MARCHES.add(m); boitier.reglage.putBoolean("marche", true); x.alim.reglage.putInt("W", x.watts()); for (Posee p : x.toutes()) p.reglage.putBoolean("vif", true); Machines.change(b); b.rafraichir(); brancher(m, x, b);
        MinecraftServer s = c.l.getServer(); Path dd = dossier(s, "nexus_disques"), gel = dossier(s, "nexus_ordis").resolve(carte + ".gel");
        disques.execute(() -> { List<Disque> l = new ArrayList<>(); Unite u = null; boolean repris = false; try {
            for (int i = 0; i < noms.size(); i++) { l.add(Disque.ouvrir(dd, noms.get(i), tailles.get(i))); l.get(i).lent = lents.get(i); } u = new Unite(plan, l);
            if (Files.exists(gel)) { try (var in = Files.newInputStream(gel)) { u.reprendre(in); repris = true; } catch (IOException e) { com.mojang.logging.LogUtils.getLogger().info("Un ordinateur redémarre : {}", e.getMessage()); } Files.deleteIfExists(gel); if (!repris) { for (Disque d : l) d.close(); l.clear(); u.fermer(); for (int i = 0; i < noms.size(); i++) { l.add(Disque.ouvrir(dd, noms.get(i), tailles.get(i))); l.get(i).lent = lents.get(i); } u = new Unite(plan, l); } }
            for (Disque d : l) d.tourner(); u.reprendre(); m.unite = u; m.dort = false; if (!repris) s.execute(() -> { if (MARCHES.contains(m)) bips(c, 1); });
        } catch (IOException | RuntimeException | OutOfMemoryError e) { com.mojang.logging.LogUtils.getLogger().warn("Un ordinateur ne démarre pas : {}", e.toString()); if (u != null) u.fermer(); for (Disque d : l) d.close(); m.panne = "" + e.getMessage(); } });
        return true;
    }
    /** Sur le fil des disques, après tout ce qui s'y ferme encore. */
    static <T> T disque(Callable<T> c) throws Exception { ExecutorService d = disques; if (d == null) throw new IOException("arrêté"); return d.submit(c).get(10, TimeUnit.SECONDS); }
    static boolean ouvert(String id) { return OUVERTS.contains(Disque.nom(id)); }
    static String neuf() { return UUID.randomUUID().toString().replace("-", "").substring(0, 16); }
    /** Plus de courant, une pièce arrachée, ou Linux s'est éteint : tout s'arrête là. Ce qui n'était pas encore écrit sur le disque est perdu, comme en vrai. */
    static void couper(Marche m) {
        if (!MARCHES.remove(m)) return; liberer(m); if (m.unite != null) m.unite.arretee = true; if (disques != null) disques.execute(() -> { m.verrou.lock(); try { fermer(m); } finally { m.verrou.unlock(); } });
        eteint(m);
    }
    /** Ses voyants et ses écrans s'éteignent. */
    private static void eteint(Marche m) {
        CadreBE b = m.cle.cadre(); if (b != null) { boolean touche = false; Posee c = b.trouver(m.cle.pose); if (c != null) c.reglage.remove("marche"); for (Posee p : c == null ? b.poses() : Montee.lire(b, c).toutes()) { if (de(p.pose.id()) == null || de(p.pose.id()).zone != null) continue; touche |= p.reglage.contains("vif"); p.reglage.remove("vif"); p.reglage.remove("W"); } if (touche && !b.vide()) { Machines.change(b); b.rafraichir(); } }
        for (Bout e : m.ecrans) image(e, "", null); for (Bout e : m.claviers) vif(e, false); for (Bout e : m.souris) vif(e, false); for (Bout e : m.docks) tirer(e, 0); m.cle.l.playSound(null, m.cle.pos, SoundEvents.LEVER_CLICK, SoundSource.BLOCKS, .25f, .6f);
    }
    private static void vif(Bout e, boolean oui) { if (e.b.isRemoved() || e.p.reglage.getBoolean("vif") == oui || !e.b.poses().contains(e.p)) return; if (oui) e.p.reglage.putBoolean("vif", true); else e.p.reglage.remove("vif"); e.b.rafraichir(); }
    private static void image(Bout e, String cle, int[] zone) { if (e.b.isRemoved() || !e.b.poses().contains(e.p)) return; CompoundTag r = e.p.reglage; if (r.getString("img").equals(cle)) return; if (cle.isEmpty()) { r.remove("img"); r.remove("zone"); r.remove("vif"); } else { r.putString("img", cle); r.putIntArray("zone", zone); r.putBoolean("vif", true); } e.b.rafraichir(); }

    // --- suivre ------------------------------------------------------------------------------------------------------------------------------------------
    /** Ce bloc a changé : une pièce arrachée arrête sa machine. */
    static void change(CadreBE b) { if (MARCHES.isEmpty() || !(b.getLevel() instanceof ServerLevel l)) return; for (Marche m : MARCHES) if (m.cle.l == l && m.cle.pos.equals(b.getBlockPos())) { Posee c = b.trouver(m.cle.pose); if (c == null || !Montee.lire(b, c).signature().equals(m.signature)) couper(m); } }
    /** Un bloc se charge : ce qui y tournait reprend. */
    static void charger(CadreBE b) { if (!(b.getLevel() instanceof ServerLevel l) || Miroir.cache(Acces.nom(l))) return; for (Posee p : b.poses()) { if (p.reglage.contains("img")) { p.reglage.remove("img"); p.reglage.remove("vif"); } if (p.reglage.getBoolean("marche")) A_LANCER.add(new Cle(l, b.getBlockPos().immutable(), p.pose)); } }
    static void tour(MinecraftServer s) {
        if (!A_LANCER.isEmpty()) { var l = List.copyOf(A_LANCER); A_LANCER.clear(); for (Cle c : l) { Posee p = c.boitier(); if (p != null && marche(c.l, c.pos, c.pose) == null && !allumer(c)) { CadreBE b = c.cadre(); for (Posee q : b.poses()) if (q.reglage.contains("vif")) { q.reglage.remove("vif"); q.reglage.remove("W"); } b.rafraichir(); } } }
        if (!BIPS.isEmpty()) BIPS.entrySet().removeIf(e -> { long t = e.getKey().l.getGameTime() - e.getValue()[1]; if (t % 5 == 0 && t / 5 < e.getValue()[0]) e.getKey().l.playSound(null, e.getKey().pos, SoundEvents.NOTE_BLOCK_BIT.value(), SoundSource.BLOCKS, .35f, 1.8f); return t > 40; });
        for (Marche m : MARCHES) {
            for (Envoi e; (e = m.sorties.poll()) != null; ) { var v = new Image(m.id, e.ecran, m.plan.l(), m.plan.h(), e.neuve, e.z); for (UUID u : e.qui) if (s.getPlayerList().getPlayer(u) instanceof ServerPlayer j && j.connection.hasChannel(Image.T)) PacketDistributor.sendToPlayer(j, v); }
            m.prise.tour(m); if ((m.cle.l.getGameTime() + m.id) % 10 != 0) continue;
            if (!m.cle.l.isLoaded(m.cle.pos)) { MARCHES.remove(m); liberer(m); figer(m); continue; } CadreBE b = m.cle.cadre(); Posee c = b == null ? null : b.trouver(m.cle.pose); if (c == null) { couper(m); continue; } Montee x = Montee.lire(b, c); long age = m.cle.l.getGameTime() - m.depuis;
            if (m.panne != null) { couper(m); bips(m.cle, 4); continue; } if (m.unite != null && m.unite.arretee || age > 40 && !Machines.sous(m.cle.l, m.cle.pos, x.alim.pose)) { couper(m); continue; }
            brancher(m, x, b); chaleur(m, x); regarder(m, s); m.prise.regarder(m);
        }
    }
    /** Sans ventirad il chauffe en un quart de minute, et freine pour ne pas griller ; sans ventilateur, un peu, et plus tard. */
    private static void chaleur(Marche m, Montee x) {
        m.chaud = Math.clamp(m.chaud + (x.ventirad == null ? .5 : m.chaud > 15 && x.ventilo == null ? .125 : x.ventilo == null ? .125 : -1), 0, 30); if (m.unite != null) m.unite.vitesse = x.ventirad == null && m.chaud >= 15 ? .25 : m.chaud >= 30 ? .75 : 1;
        if (x.ventirad == null && m.chaud >= 15 && x.cpu != null) { Vec3 v = x.cpu.pose.boite().getCenter().add(Vec3.atLowerCornerOf(m.cle.pos)); m.cle.l.sendParticles(ParticleTypes.SMOKE, v.x, v.y, v.z, 1, .01, .01, .01, 0); }
    }
    private static void brancher(Marche m, Montee x, CadreBE b) {
        List<Bout> e = new ArrayList<>(), k = new ArrayList<>(), o = new ArrayList<>(), d = new ArrayList<>(), file = new ArrayList<>(); if (x.gpu != null) file.add(new Bout(b, x.gpu)); file.add(new Bout(b, x.carte)); if (de(x.boitier.pose.id()).ouvert()) { Bout y = new Bout(b, x.boitier); e.add(y); k.add(y); o.add(y); } Set<Posee> vus = Collections.newSetFromMap(new IdentityHashMap<>()); vus.addAll(x.toutes());
        for (int i = 0; i < file.size() && i < 16; i++) for (Bout y : branches(m.cle.l, file.get(i).b, file.get(i).p)) if (vus.add(y.p)) switch (de(y.p.pose.id()).quoi) { case "ecran" -> { e.add(y); file.add(y); } case "clavier" -> { k.add(y); file.add(y); } case "souris" -> o.add(y); case "dock" -> { d.add(y); file.add(y); } default -> {} }
        if (e.size() > m.plan.ecrans()) e = e.subList(0, m.plan.ecrans()); for (Bout y : m.ecrans) if (e.stream().noneMatch(z -> z.p == y.p)) image(y, "", null); for (Bout y : m.claviers) if (k.stream().noneMatch(z -> z.p == y.p)) vif(y, false); for (Bout y : m.souris) if (o.stream().noneMatch(z -> z.p == y.p)) vif(y, false);
        for (int i = 0; i < e.size(); i++) image(e.get(i), m.id + "/" + m.vue(i), de(e.get(i).p.pose.id()).zone); for (Bout y : k) vif(y, true); for (Bout y : o) vif(y, true); m.ecrans = e; m.claviers = k; m.souris = o; charger(m, x, d);
    }
    /** Un dock sous tension charge le portable par le même câble, tant qu'il est ouvert. Ce qu'il lui donne se prend sur sa machine à lui. */
    private static void charger(Marche m, Montee x, List<Bout> d) {
        for (Bout y : m.docks) if (d.stream().noneMatch(z -> z.p == y.p)) tirer(y, 0); m.docks = d; if (d.isEmpty() || !est(x.boitier, "portable")) return; Posee accu = null; CadreBE b = m.cle.cadre(); for (Posee p : b.poses()) if (est(p, "accu") && Montee.sur(x.boitier, p)) accu = p; if (accu == null) return;
        Courant c = Courant.de(m.cle.l); var n = c.noeud(Borne.de(m.cle.pos, accu.pose)); if (n == null) return; boolean pris = false;
        for (Bout y : d) { double w = de(y.p.pose.id()).watts, place = n.reserve() - Courant.maintenant(n, m.cle.l.getGameTime()); boolean oui = !pris && place > (y.p.reglage.getInt("W") > 0 ? 1 : n.reserve() / 100.) && Machines.sous(m.cle.l, y.b.getBlockPos(), y.p.pose); if (oui && y.p.reglage.getInt("W") > 0) c.remplir(m.cle.l, n, w / 2); pris |= oui; tirer(y, oui ? (int) w : 0); }
    }
    private static void tirer(Bout d, int w) { if (d.b.isRemoved() || !d.b.poses().contains(d.p)) return; vif(d, w > 0); if (d.p.reglage.getInt("W") == w) return; if (w == 0) d.p.reglage.remove("W"); else d.p.reglage.putInt("W", w); Machines.change(d.b); }
    /** On voit un écran de 32 blocs ; la machine s'endort sur place quand plus personne n'est à 48 blocs. */ private static final double VUE = 32, REVEIL = 48; /** Dans les essais, personne n'est là. */ static boolean eveil;
    private static void regarder(Marche m, MinecraftServer s) {
        boolean pres = eveil; List<Set<UUID>> v = List.of(new HashSet<>(), new HashSet<>());
        for (ServerPlayer j : m.cle.l.players()) { double d = j.position().distanceTo(Vec3.atCenterOf(m.cle.pos)); pres |= d < REVEIL; for (int i = 0; i < m.ecrans.size(); i++) if (j.position().distanceTo(Vec3.atCenterOf(m.ecrans.get(i).b.getBlockPos())) < VUE) { v.get(m.vue(i)).add(j.getUUID()); pres = true; } }
        // parti : il est oublié ici, même si la machine s'endort dans le même tour ; à son retour, l'image entière
        for (int i = 0; i < 2; i++) { m.prets[i].retainAll(v.get(i)); if (!m.voient[i].equals(v.get(i))) m.voient[i] = Set.copyOf(v.get(i)); } m.mains.keySet().removeIf(u -> !v.get(0).contains(u) && !v.get(1).contains(u)); if (m.unite == null) return; if (m.dort && pres) m.unite.reprendre(); m.dort = !pres && System.getProperty("nexus.essai.voyage") == null;
    }

    // --- s'en servir -------------------------------------------------------------------------------------------------------------------------------------
    static boolean clic(ServerPlayer j, CadreBE b, Posee x, Direction face) {
        Role r = de(x.pose.id()); if (r == null || !r.cliquable()) return false; ServerLevel l = j.serverLevel();
        if (r.portable()) { boolean droit = Rot.tourner(x.pose.rot(), Direction.UP) == Direction.UP, peut = j.mayBuild() && l.mayInteract(j, b.getBlockPos()); if (!r.ouvert()) { if (droit && peut) ouvrir(l, b, x); return true; } if (face == x.pose.dir().getOpposite()) { if (peut) fermer(l, b, x); return true; } if (marche(l, b.getBlockPos(), x.pose) == null) { if (peut) bouton(l, b, x); return true; } } if (r.quoi.equals("boitier")) { if (face == x.pose.dir() && j.mayBuild() && l.mayInteract(j, b.getBlockPos())) bouton(l, b, x); return true; }
        for (Marche m : MARCHES) { int i = -1; for (int k = 0; k < m.ecrans.size(); k++) if (m.ecrans.get(k).p == x) i = k; for (Bout y : m.claviers) if (y.p == x) i = 0; for (Bout y : m.souris) if (y.p == x) i = 0; if (i < 0) continue; i = m.vue(i); if (l.mayInteract(j, b.getBlockPos()) && j.connection.hasChannel(Ouvre.T)) { m.mains.put(j.getUUID(), i); PacketDistributor.sendToPlayer(j, new Ouvre(m.id, i, m.plan.l(), m.plan.h(), !m.claviers.isEmpty(), !m.souris.isEmpty())); } return true; }
        l.playSound(null, b.getBlockPos(), SoundEvents.STONE_BUTTON_CLICK_OFF, SoundSource.BLOCKS, .2f, 1.8f); return true;
    }
    /** Une touche, une lettre, la souris : quoi 0 lettre, 1 touche enfoncée, 2 relâchée, 3 la souris va en (a, b) sur 32767, 4 bouton a enfoncé (b = 1) ou lâché, 5 molette, 6 il s'en va. */
    private static void geste(ServerPlayer j, Geste g) {
        for (Marche m : MARCHES) { if (m.id != g.id || !m.mains.containsKey(j.getUUID())) continue; if (g.quoi == 6) { m.mains.remove(j.getUUID()); return; } Unite u = m.unite; if (u == null || u.demandes.size() > 512) return; boolean k = !m.claviers.isEmpty(), s = !m.souris.isEmpty();
            switch (g.quoi) { case 0 -> { if (k) u.demandes.add(() -> u.ecrire(g.a)); } case 1, 2 -> { if (k && g.a > 0 && g.a < 256) u.demandes.add(() -> u.clavier.sendKeyEvent(g.a, g.quoi == 1)); } case 3 -> { if (s) u.demandes.add(() -> u.souris.aller(g.a, g.b)); } case 4 -> { if (s) u.demandes.add(() -> u.souris.bouton(g.a, g.b == 1)); } case 5 -> { if (s) u.demandes.add(() -> u.souris.molette(g.a)); } default -> {} } return; }
    }
    /** Ce que fait chaque machine, pour qui tient le serveur. */
    static String etat() {
        StringBuilder s = new StringBuilder(MARCHES.size() + " ordinateur(s) allumé(s), " + CPU.get() / 1_000_000 + " ms de processeur en tout, disques " + (Disque.PRIS.get() >> 10) + " Ko"); for (Marche m : MARCHES) { Unite u = m.unite; s.append("\n· ").append(m.cle.pos.toShortString()).append(" : ").append(m.plan.mo()).append(" Mo, ").append(m.plan.hz() / 1_000_000).append(" MHz, ").append(m.ecrans.size()).append(" écran(s), ").append(u == null ? "démarre" : (m.dort ? "en veille" : "en marche") + ", " + u.cpu / 1_000_000 + " ms, " + u.instructions() / 1_000_000 + " M instructions"); } return s.toString();
    }
    static int allumerAutour(ServerLevel l, BlockPos o) { int n = 0; for (BlockPos p : BlockPos.betweenClosed(o.offset(-24, -4, -24), o.offset(24, 4, 24))) if (l.getBlockEntity(p) instanceof CadreBE b) for (Posee x : List.copyOf(b.poses())) if (est(x, "boitier") && allumer(new Cle(l, p.immutable(), x.pose))) n++; return n; }
    /** Pour les essais : taper à sa place, et lire sa prise série. */
    static void taper(Marche m, String t) { m.unite.demandes.add(() -> t.codePoints().forEach(m.unite::ecrire)); }
    static String serie(Marche m) { m.verrou.lock(); try { return m.unite == null ? "" : m.unite.dit(); } finally { m.verrou.unlock(); } }

    // --- le réseau du jeu ---------------------------------------------------------------------------------------------------------------------------------
    public record Image(int id, int ecran, int l, int h, boolean neuve, byte[] z) implements CustomPacketPayload {
        static final Type<Image> T = new Type<>(Registre.id("ordi_image")); static final StreamCodec<RegistryFriendlyByteBuf, Image> C = StreamCodec.of((b, v) -> { b.writeVarInt(v.id); b.writeByte(v.ecran); b.writeShort(v.l); b.writeShort(v.h); b.writeBoolean(v.neuve); b.writeByteArray(v.z); }, b -> new Image(b.readVarInt(), b.readByte(), b.readShort(), b.readShort(), b.readBoolean(), b.readByteArray(1 << 18)));
        @Override public Type<Image> type() { return T; }
    }
    public record Ouvre(int id, int ecran, int l, int h, boolean clavier, boolean souris) implements CustomPacketPayload {
        static final Type<Ouvre> T = new Type<>(Registre.id("ordi_ouvre")); static final StreamCodec<RegistryFriendlyByteBuf, Ouvre> C = StreamCodec.of((b, v) -> { b.writeVarInt(v.id); b.writeByte(v.ecran); b.writeShort(v.l); b.writeShort(v.h); b.writeBoolean(v.clavier); b.writeBoolean(v.souris); }, b -> new Ouvre(b.readVarInt(), b.readByte(), b.readShort(), b.readShort(), b.readBoolean(), b.readBoolean()));
        @Override public Type<Ouvre> type() { return T; }
    }
    public record Geste(int id, int quoi, int a, int b) implements CustomPacketPayload {
        static final Type<Geste> T = new Type<>(Registre.id("ordi_geste")); static final StreamCodec<RegistryFriendlyByteBuf, Geste> C = StreamCodec.of((b, v) -> { b.writeVarInt(v.id); b.writeByte(v.quoi); b.writeVarInt(v.a); b.writeVarInt(v.b); }, b -> new Geste(b.readVarInt(), b.readByte(), b.readVarInt(), b.readVarInt()));
        @Override public Type<Geste> type() { return T; }
    }
    static void brancher(net.neoforged.neoforge.network.registration.PayloadRegistrar r) { var o = r.optional(); o.playToClient(Image.T, Image.C, (p, c) -> nexus.client.Ordis.recevoir(p)); o.playToClient(Ouvre.T, Ouvre.C, (p, c) -> nexus.client.OrdiEcran.ouvrir(p)); o.playToClient(Prise.Page.T, Prise.Page.C, (p, c) -> nexus.client.Navigateur.proposer(p)); o.playToServer(Geste.T, Geste.C, (p, c) -> geste((ServerPlayer) c.player(), p)); }
    private Ordi() {}
}
