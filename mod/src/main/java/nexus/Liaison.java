package nexus;

import com.google.gson.*;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.core.*;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.*;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.*;
import net.minecraft.sounds.*;
import net.minecraft.world.item.*;
import net.minecraft.world.level.*;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * Les données entre bions qui ne se touchent pas : les radios (chacune sa portée, ses murs, son débit), deux faces appairées, et ce que garde une mémoire.
 * Un signal, ou un fichier, part d'un groupe de pièces et arrive dans un autre ; de proche en proche, jamais deux fois au même endroit. Le courant, lui, ne passe pas.
 * Rien ne tourne : un signal est un rendez-vous, un fichier aussi. Ce qu'une pièce sait faire est dans `liaison`, dans son fichier ou dans celui de ses composants.
 */
public final class Liaison {
    // --- ce qu'une pièce sait faire ------------------------------------------------------------------------------------------------------
    /** @param portee en blocs, sans rien entre les deux @param mur ce que coûte chaque bloc plein, en blocs @param bits par seconde, tout près @param ms le retard */
    /** sens : 0 les deux, 1 elle ne fait qu'envoyer, 2 que recevoir. */ public record Onde(String genre, double portee, int mur, long bits, int ms, int sens) {
        static Onde lire(JsonObject o) { String g = Univers.texte(o, "genre", ""); if (!GENRES.containsKey(g)) throw new IllegalStateException("liaison : genre parmi " + GENRES.keySet()); double p = o.has("portee") ? o.get("portee").getAsDouble() : 0; if (!(p >= 0 && p <= 4096)) throw new IllegalStateException("liaison : portee de 0 à 4096"); long b = o.has("bits") ? o.get("bits").getAsLong() : 1; if (b < 1 || b > 100_000_000_000L) throw new IllegalStateException("liaison : bits de 1 à 100 milliards"); return new Onde(g, p, n(o, "mur", 0, 256), b, n(o, "ms", 0, 10_000), n(o, "sens", 0, 2)); }
        /** Elle passe de tout près, à qui est en face : pas de canal. */ boolean contact() { return genre.equals("bobine") || genre.equals("lumiere"); }
        boolean cable() { return CABLES.contains(genre); }
    }
    /** @param stock octets d'une mémoire ; 0 : ce n'en est pas une */
    /** @param tiroir un câble dont on ne sait rien avant de le tester @param testeur ses prises comparent les deux bouts d'un câble */
    record Fiche(List<Onde> ondes, Onde paire, long stock, boolean gps, boolean tiroir, boolean testeur) {
        boolean canal() { for (Onde o : ondes) if (!o.contact()) return true; return false; } boolean cable() { return paire != null && paire.cable(); }
        boolean parle() { return !ondes.isEmpty() || paire != null; }
        Onde onde(String g) { for (Onde o : ondes) if (o.genre.equals(g)) return o; return null; }
        static Fiche lire(JsonObject o) {
            List<Onde> l = new ArrayList<>(); for (JsonElement e : Univers.liste(o, "ondes")) l.add(Onde.lire(e.getAsJsonObject())); if (l.size() > 8) throw new IllegalStateException("liaison : 8 ondes au plus");
            return new Fiche(List.copyOf(l), o.has("paire") ? Onde.lire(o.getAsJsonObject("paire")) : null, o.has("stock") ? Math.clamp(o.get("stock").getAsLong(), 1, 1L << 50) : 0, vrai(o, "gps"), vrai(o, "tiroir"), vrai(o, "testeur"));
        }
        Fiche avec(Fiche f) { List<Onde> l = new ArrayList<>(ondes); for (Onde o : f.ondes) if (onde(o.genre) == null) l.add(o); return new Fiche(List.copyOf(l), paire != null ? paire : f.paire, stock + f.stock, gps || f.gps, false, false); }
    }
    private static final Fiche RIEN = new Fiche(List.of(), null, 0, false, false, false); private static boolean vrai(JsonObject o, String k) { return o.has(k) && o.get(k).getAsBoolean(); }
    public static final Map<String, String> GENRES = new LinkedHashMap<>(); static { GENRES.put("5g", "5G"); GENRES.put("wifi", "Wi-Fi"); GENRES.put("uwb", "UWB"); GENRES.put("ble", "Bluetooth"); GENRES.put("espnow", "Sans fil"); GENRES.put("lora", "LoRa"); GENRES.put("bobine", "Bobine"); GENRES.put("lumiere", "Lumière"); GENRES.put("usb-c", "USB-C"); GENRES.put("rj45", "Ethernet"); GENRES.put("hdmi", "HDMI"); GENRES.put("i2c", "I²C"); }
    private static final Set<String> CABLES = Set.of("usb-c", "rj45", "hdmi", "i2c");
    private static int n(JsonObject o, String k, int min, int max) { int v = o.has(k) ? o.get(k).getAsInt() : min; if (v < min || v > max) throw new IllegalStateException("liaison : " + k + " de " + min + " à " + max); return v; }
    /** Celles des composants (catalogue.json) : un bion inventé sait faire ce que savent ses composants. */ private static final Map<String, Fiche> COMPOSANTS = new HashMap<>();
    static void composant(String id, JsonObject o) { if (o.has("liaison")) COMPOSANTS.put(id, Fiche.lire(o.getAsJsonObject("liaison"))); }
    private static final Map<String, Fiche> FICHES = new ConcurrentHashMap<>();
    static void oublier() { FICHES.clear(); Cerveau.oublier(); Broches.oublier(); } static void oublier(String id) { FICHES.remove(id); }
    static boolean memoire(String id) { return de(id) instanceof Fiche f && f.stock > 0; }
    /** null : elle ne parle pas et ne garde rien. */
    static Fiche de(String id) { if (id.indexOf(':') < 0) return null; Fiche f = FICHES.computeIfAbsent(id, Liaison::chercher); return f == RIEN ? null : f; }
    private static Fiche chercher(String id) {
        var b = Programme.de(id); if (b != null) { Fiche f = RIEN; for (var c : b.plan().pieces()) if (COMPOSANTS.get(c.id()) instanceof Fiche g) f = f == RIEN ? g : f.avec(g); return f; }
        if (!Univers.ici(id)) return RIEN; JsonObject o = Univers.connue(id).brut(); return o.has("liaison") ? Fiche.lire(o.getAsJsonObject("liaison")) : RIEN;
    }
    /** Les groupes que celui-ci atteint tout de suite, par une radio, un câble, une bobine : ce qu'un agent peut appeler. Et lui-même. */
    static List<List<CadreBE.Noeud>> voisins(ServerLevel l, List<CadreBE.Noeud> g) {
        List<List<CadreBE.Noeud>> r = new ArrayList<>(); r.add(g); Set<Posee> vus = Collections.newSetFromMap(new IdentityHashMap<>()); for (var n : g) vus.add(n.p());
        for (var n : g) if (de(n.p().pose.id()) instanceof Fiche f && f.parle() && alimente(n.be(), n.p())) for (Lien k : liens(l, poste(n.be().getBlockPos(), n.p()))) { Posee y = la(k.l, k.vers); if (y == null || !vus.add(y)) continue; var v = ((CadreBE) k.l.getBlockEntity(k.vers.pos)).relies(y); for (var m : v) vus.add(m.p()); r.add(v); } return r;
    }
    static boolean cliquable(String id) { return de(id) != null; }

    // --- où sont-elles ? gardé avec le monde : une radio lointaine répond même si son coin dort ------------------------------------------------
    record Poste(BlockPos pos, Pose pose, int canal, String paire) { Vec3 ou() { return Liaison.ou(pos, pose); } }
    private static Vec3 ou(BlockPos p, Pose q) { return q.boite().getCenter().add(Vec3.atLowerCornerOf(p)); }
    static final class Postes extends SavedData {
        final Map<BlockPos, List<Poste>> tous = new LinkedHashMap<>();
        static Postes de(ServerLevel l) { return l.getDataStorage().computeIfAbsent(new Factory<>(Postes::new, Postes::lire), "nexus_liaisons"); }
        @Override public CompoundTag save(CompoundTag t, HolderLookup.Provider r) { ListTag l = new ListTag(); for (var e : tous.values()) for (Poste p : e) { CompoundTag x = new Posee(p.pose).ecrire(); x.putLong("la", p.pos.asLong()); x.putInt("canal", p.canal); if (!p.paire.isEmpty()) x.putString("paire", p.paire); l.add(x); } t.put("postes", l); return t; }
        private static Postes lire(CompoundTag t, HolderLookup.Provider r) { Postes o = new Postes(); for (Tag g : t.getList("postes", Tag.TAG_COMPOUND)) { CompoundTag x = (CompoundTag) g; Posee p = Posee.lire(x); if (p == null) continue; BlockPos q = BlockPos.of(x.getLong("la")); o.tous.computeIfAbsent(q, k -> new ArrayList<>()).add(new Poste(q, p.pose, x.getInt("canal"), x.getString("paire"))); } return o; }
    }
    static int canal(CompoundTag r) { return Math.clamp(r.contains("canal") ? r.getInt("canal") : 1, 1, 99); }
    private static Poste poste(BlockPos p, Posee x) { return new Poste(p.immutable(), x.pose, canal(x.reglage), x.reglage.getString("paire")); }
    private static boolean suivi(Level l) { return l instanceof ServerLevel s && !Miroir.cache(Acces.nom(s)); }
    /** Les pièces de ce bloc ont changé, ou il revient en mémoire. */
    static void noter(CadreBE b) {
        if (!suivi(b.getLevel())) return; ServerLevel l = (ServerLevel) b.getLevel(); List<Poste> n = null;
        for (Posee x : b.poses()) if (de(x.pose.id()) instanceof Fiche f && f.parle()) { if (f.paire != null) { if (f.cable() && x.reglage.getString("paire").isEmpty()) x.reglage.putString("paire", NEUVE); if (x.reglage.getString("paire").startsWith(NEUVE)) marier(l, b, x); if (!f.cable()) coller(b, x); } if (n == null) n = new ArrayList<>(); n.add(poste(b.getBlockPos(), x)); }
        poser(l, b.getBlockPos(), n); for (Posee x : b.poses()) if (de(x.pose.id()) instanceof Fiche f && f.testeur) { TESTEURS.add(b); juger(b, x); }
    }
    static void parti(ServerLevel l, BlockPos p) { if (suivi(l)) poser(l, p, null); }
    private static void poser(ServerLevel l, BlockPos p, List<Poste> n) { Postes o = Postes.de(l); var avant = o.tous.get(p); if (Objects.equals(avant, n)) return; if (n == null) o.tous.remove(p); else o.tous.put(p.immutable(), n); o.setDirty(); Set<String> c = new HashSet<>(); for (var e : Arrays.asList(avant, n)) if (e != null) for (Poste x : e) if (x.paire.length() > 1 && !x.paire.startsWith(NEUVE) && de(x.pose.id()) instanceof Fiche f && f.cable()) c.add(x.paire); for (String k : c) tendre(l, k); }
    /** Vendues par deux dans un ensemble : chacune prend la clé de la plus proche qui attend aussi ; « *2 » n'attend que « *2 », quand un ensemble a plusieurs câbles pareils. */ private static final String NEUVE = "*";
    private static void marier(ServerLevel l, CadreBE b, Posee x) {
        Vec3 o = ou(b.getBlockPos(), x.pose); Poste m = null; for (var e : Postes.de(l).tous.values()) for (Poste q : e) if (q.paire.equals(x.reglage.getString("paire")) && !(q.pos.equals(b.getBlockPos()) && q.pose.equals(x.pose)) && q.pose.id().equals(x.pose.id()) && q.ou().distanceTo(o) < (de(x.pose.id()).cable() ? de(x.pose.id()).paire.portee : 16) && (m == null || q.ou().distanceTo(o) < m.ou().distanceTo(o))) m = q;
        if (m == null || !l.isLoaded(m.pos) || !(l.getBlockEntity(m.pos) instanceof CadreBE v) || !(v.trouver(m.pose) instanceof Posee y)) return; String k = UUID.randomUUID().toString().substring(0, 13); x.reglage.putString("paire", k); y.reglage.putString("paire", k); b.setChanged(); v.setChanged(); if (v != b) noter(v);
    }
    /** Ce qui est à l'autre bout de ce câble, s'il porte des données et qu'il est là ; sinon null. */
    static Ordi.Bout autre(ServerLevel l, CadreBE b, Posee x) { Fiche f = de(x.pose.id()); String k = x.reglage.getString("paire"); int[] la = x.reglage.getIntArray("bout"); if (f == null || !f.cable() || k.length() < 3 || la.length < 3 || vraie(f, k) == null) return null; BlockPos p = new BlockPos(la[0], la[1], la[2]); if (!l.isLoaded(p) || !(l.getBlockEntity(p) instanceof CadreBE v)) return null; for (Posee y : v.poses()) if (y != x && y.reglage.getString("paire").equals(k)) return new Ordi.Bout(v, y); return null; }
    // --- les câbles : deux bouts et leur clé. Chaque bout sait où est l'autre, pour se dessiner
    private static void tendre(ServerLevel l, String k) {
        List<Poste> d = new ArrayList<>(); for (var e : Postes.de(l).tous.values()) for (Poste q : e) if (q.paire.equals(k)) d.add(q); boolean ok = d.size() == 2 && d.get(0).ou().distanceTo(d.get(1).ou()) <= de(d.get(0).pose.id()).paire.portee;
        for (int i = 0; i < d.size(); i++) { Poste q = d.get(i); if (!l.isLoaded(q.pos) || !(l.getBlockEntity(q.pos) instanceof CadreBE b) || !(b.trouver(q.pose) instanceof Posee x)) continue; int[] la = new int[0]; if (ok) { Poste o = d.get(1 - i); Vec3 v = o.pose.boite().getCenter(); la = new int[]{o.pos.getX(), o.pos.getY(), o.pos.getZ(), (int) (v.x * 1024), (int) (v.y * 1024), (int) (v.z * 1024)}; }
            if (Arrays.equals(la, x.reglage.getIntArray("bout"))) continue; if (ok) x.reglage.putIntArray("bout", la); else x.reglage.remove("bout"); b.setChanged(); b.rafraichir(); }
    }
    /** Ce que cache un câble du tiroir : 0 cassé, 1 charge seulement, 2 USB 2, 3 USB 3 ; tiré de sa clé, donc toujours le même. */
    static int nature(String k) { return Math.floorMod(k.hashCode() * 31 >> 4, 4); }
    private static Onde vraie(Fiche f, String k) { Onde o = f.paire; if (o == null || !f.tiroir) return o; int n = nature(k); return n < 2 ? null : new Onde(o.genre, o.portee, o.mur, n == 2 ? 480_000_000 : 5_000_000_000L, o.ms, o.sens); }
    /** Le courant arrive ou part sans que ses pièces changent : relus une fois par seconde. */ private static final Set<CadreBE> TESTEURS = Collections.newSetFromMap(new WeakHashMap<>());
    private static void rejuger() { TESTEURS.removeIf(b -> b.isRemoved() || b.poses().stream().noneMatch(x -> de(x.pose.id()) instanceof Fiche f && f.testeur)); for (CadreBE b : List.copyOf(TESTEURS)) if (b.getLevel() instanceof ServerLevel l && l.isLoaded(b.getBlockPos())) for (Posee x : List.copyOf(b.poses())) if (de(x.pose.id()) instanceof Fiche f && f.testeur) juger(b, x); }
    /** Le testeur : deux bouts du même câble dans ses prises. verdict 0 rien, 1 cassé, 2 charge seulement, 3 USB 2, 4 bon à fond ; led : combien de LED, donc comme il charge. */
    private static void juger(CadreBE b, Posee t) {
        Map<String, Posee> vus = new HashMap<>(); int v = 0, led = 0; for (Posee x : b.poses()) if (de(x.pose.id()) instanceof Fiche f && f.cable() && Montage.prevue(List.of(t), x.pose)) { String k = x.reglage.getString("paire"); if (k.length() < 2 || vus.put(k, x) == null) continue; v = f.tiroir ? nature(k) + 1 : 4; led = v == 1 ? 1 : f.tiroir ? 3 + Math.floorMod(k.hashCode(), 9) : 12; }
        if (!alimente(b, t)) v = led = 0; if (t.reglage.getInt("verdict") == v && t.reglage.getInt("led") == led) return; if (v == 0) { t.reglage.remove("verdict"); t.reglage.remove("led"); } else { t.reglage.putInt("verdict", v); t.reglage.putInt("led", led); b.getLevel().playSound(null, b.getBlockPos(), v > 2 ? SoundEvents.NOTE_BLOCK_CHIME.value() : SoundEvents.NOTE_BLOCK_BASS.value(), SoundSource.BLOCKS, .7f, v > 2 ? 1.6f : .7f); } b.setChanged(); b.rafraichir();
    }
    /** Le milieu et le tour de ses 12 LED, dans le bloc. */
    public static List<Vec3> anneau(Pose p) { double[] t = Rot.tourner(p.rot(), 0, 1, 0); Vec3 c = p.boite().getCenter(); int[] m = p.bion().enMm(); double h = m[1] / 2048.; List<Vec3> l = new ArrayList<>(); for (int i = 0; i < 12; i++) { double a = Math.PI * i / 6; double[] v = Rot.tourner(p.rot(), Math.sin(a) * .0117, h, -Math.cos(a) * .0117); l.add(c.add(v[0], v[1], v[2])); } return l; }
    private static final String[] VERDICTS = {"Branche les deux bouts d'un câble", "Cassé", "Charge seulement", "Données : USB 2", "Données : à fond"};

    /** Deux faces sans fil qui se touchent n'en font plus qu'une, où qu'elles aillent : elles se donnent leur clé par le contact, jamais dans l'air. */
    private static void coller(CadreBE b, Posee x) {
        BlockPos p = b.getBlockPos(); for (int i = -1; i < 6; i++) {
            Direction d = i < 0 ? null : Direction.from3DDataValue(i); CadreBE v = d == null ? b : b.getLevel().isLoaded(p.relative(d)) && b.getLevel().getBlockEntity(p.relative(d)) instanceof CadreBE w ? w : null; if (v == null) continue;
            for (Posee y : List.copyOf(v.poses())) {
                if (y == x || !(de(y.pose.id()) instanceof Fiche f) || f.paire == null || !Connecteur.clipses(x, y, d)) continue; String k = x.reglage.getString("paire"); if (!k.isEmpty() && k.equals(y.reglage.getString("paire"))) return;
                k = UUID.randomUUID().toString().substring(0, 13); x.reglage.putString("paire", k); y.reglage.putString("paire", k); b.setChanged(); v.setChanged(); if (v != b) noter(v); ServerLevel l = (ServerLevel) b.getLevel(); Vec3 o = ou(p, x.pose);
                l.playSound(null, p, SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.BLOCKS, 1, 1.4f); l.sendParticles(ParticleTypes.ELECTRIC_SPARK, o.x, o.y, o.z, 10, .05, .05, .05, .05); return;
            }
        }
    }
    /** Ce qui prend des watts en veut de sa machine, ou d'un dock allumé. Le reste marche comme les petits bions : sa pile n'est pas comptée. */
    static boolean alimente(CadreBE b, Posee x) {
        var r = Univers.role(x.pose.id()); if (r == null || r.watts() == 0) return true; ServerLevel l = (ServerLevel) b.getLevel();
        for (var n : b.relies(x)) if (n.p().bascule && n.p().pose.id().equals("dock") || Machines.sous(l, n.be().getBlockPos(), n.p().pose)) return true; return false;
    }

    // --- s'entendent-elles ? --------------------------------------------------------------------------------------------------------------------
    /** @param bits ce qui passe vraiment à cette distance @param barres de 1 à 4 */
    record Lien(ServerLevel l, Poste vers, String genre, long bits, int ms, int barres) {}
    private static final int[] PART = {10, 30, 60, 100};
    static List<Lien> liens(ServerLevel l, Poste a) {
        Fiche f = de(a.pose.id()); List<Lien> r = new ArrayList<>(); if (f == null) return r; Vec3 o = a.ou(); var moi = f.onde("5g") == null ? null : Toile.chemin(l, o);
        for (ServerLevel w : moi != null && moi.reseau() >= 0 ? l.getServer().getAllLevels() : List.of(l)) {
            if (!suivi(w)) continue;
            for (var e : Postes.de(w).tous.values()) for (Poste b : e) {
                if (w == l && b.pos.equals(a.pos) && b.pose.equals(a.pose) || !(de(b.pose.id()) instanceof Fiche g)) continue; Lien m = null;
                if (w == l && f.paire != null && g.paire != null && !a.paire.isEmpty() && a.paire.equals(b.paire)) m = lien(l, b, vraie(f, a.paire), vraie(g, b.paire), o);
                for (Onde x : f.ondes) if ((x.contact() || a.canal == b.canal) && x.sens != 2 && g.onde(x.genre) instanceof Onde y && y.sens != 1) {
                    Lien k = null; if (x.genre.equals("5g") && moi != null) { var c = moi.reseau() < 0 ? null : Toile.chemin(w, b.ou()); if (c != null && c.reseau() == moi.reseau()) { int n = Math.min(c.barres(), moi.barres()); k = new Lien(w, b, "5g", Math.min(x.bits, y.bits) * PART[n - 1] / 100, x.ms, n); } }
                    else if (w == l && (!x.contact() || enFace(a.pose, b.ou().subtract(o)) && enFace(b.pose, o.subtract(b.ou())))) k = lien(l, b, x, y, o); if (k != null && (m == null || k.bits > m.bits)) m = k;
                }
                if (m != null) r.add(m);
            }
        }
        return r;
    }
    /** Le devant d'une bobine ou d'un œil est à l'opposé de ses contacts ; l'autre doit être là, bien en face. */
    private static boolean enFace(Pose p, Vec3 v) { var c = p.bion().connecteurs(); if (c.isEmpty()) return true; Vec3 d = Vec3.atLowerCornerOf(Rot.tourner(p.rot(), c.get(0).vers()).getOpposite().getNormal()); double k = d.dot(v); return k > 0 && v.subtract(d.scale(k)).length() < .02; }
    private static Lien lien(ServerLevel l, Poste b, Onde x, Onde y, Vec3 o) {
        if (x == null || y == null) return null; if (x.cable()) return o.distanceTo(b.ou()) > x.portee ? null : new Lien(l, b, x.genre, x.bits, x.ms, 4);
        Vec3 v = b.ou(); double p = Math.min(x.portee, y.portee) * (!x.contact() && Horizon.aurore(l) ? 2 : 1), d = o.distanceTo(v); if (d > p) return null; if (x.contact()) return new Lien(l, b, x.genre, Math.min(x.bits, y.bits), x.ms, 4); if (d > 1.5) d += (double) Math.max(x.mur, y.mur) * murs(l, o, v); if (d > p) return null;
        int n = Math.clamp((int) Math.ceil(4 * (1 - d / p)), 1, 4); return new Lien(l, b, x.genre, Math.max(1, Math.min(x.bits, y.bits) * PART[n - 1] / 100), x.ms, n);
    }
    private record Entre(ServerLevel l, Vec3 a, Vec3 b) {} private record Compte(int n, long fin) {}
    private static final Map<Entre, Compte> MURS = new HashMap<>();
    /** Les blocs pleins sur la ligne, là où le terrain est en mémoire. Retenu cinq secondes. */
    private static int murs(ServerLevel l, Vec3 a, Vec3 b) {
        long t = l.getGameTime(); Entre k = new Entre(l, a, b); Compte c = MURS.get(k); if (c != null && c.fin > t && c.fin <= t + 100) return c.n; if (MURS.size() > 4096) MURS.clear(); int[] n = {0};
        BlockGetter.traverseBlocks(a, b, l, (w, p) -> { var q = w.getChunkSource().getChunkNow(p.getX() >> 4, p.getZ() >> 4); if (q != null && !(q.getBlockState(p).getBlock() instanceof CadreBlock) && q.getBlockState(p).canOcclude()) n[0]++; return null; }, w -> null); MURS.put(k, new Compte(n[0], t + 100)); return n[0];
    }

    // --- un signal ----------------------------------------------------------------------------------------------------------------------------------
    /** Un signal et tout ce qu'il a déjà touché. etat null : une impulsion de `ticks` ; sinon allumer ou éteindre. */
    private static final class Vague { final Set<Posee> vus = Collections.newSetFromMap(new IdentityHashMap<>()); final Boolean etat; final int ticks; int sauts; Vague(Boolean e, int t) { etat = e; ticks = t; } }
    private record Arrivee(long t, long n, ServerLevel l, Poste vers, Vague v, int essais) {}
    private static final PriorityQueue<Arrivee> FILE = new PriorityQueue<>(Comparator.comparingLong(Arrivee::t).thenComparingLong(Arrivee::n)); private static long numero; private static Vague courante; private static final int FILE_MAX = 4096, SAUTS = 256;
    static void vider() { FILE.clear(); MURS.clear(); ENVOIS.clear(); PRES.clear(); FICHES.clear(); TESTEURS.clear(); courante = null; }
    /** Ces pièces viennent de recevoir un signal : celles qui parlent le répètent. */
    static void partir(List<CadreBE.Noeud> g, Boolean etat, int ticks) {
        Vague v = courante; for (var n : g) if (de(n.p().pose.id()) instanceof Fiche f && f.parle()) {
            if (v == null) v = new Vague(etat, ticks); if (v.vus.isEmpty()) for (var m : g) v.vus.add(m.p()); if (v.sauts >= SAUTS || !(n.be().getLevel() instanceof ServerLevel l) || !suivi(l) || !alimente(n.be(), n.p())) continue;
            for (Lien x : liens(l, poste(n.be().getBlockPos(), n.p()))) if (FILE.size() < FILE_MAX && v.sauts++ < SAUTS) FILE.add(new Arrivee(l.getGameTime() + Math.max(1, (x.ms + 25) / 50), numero++, x.l, x.vers, v, 0));
        }
    }
    private static Posee la(ServerLevel l, Poste p) { return l.isLoaded(p.pos) && l.getBlockEntity(p.pos) instanceof CadreBE b && b.trouver(p.pose) instanceof Posee x && canal(x.reglage) == p.canal && x.reglage.getString("paire").equals(p.paire) && alimente(b, x) ? x : null; }
    private static void reveiller(ServerLevel l, BlockPos p) { ChunkPos c = new ChunkPos(p); l.getChunkSource().addRegionTicket(TicketType.PORTAL, c, 1, p); }
    private static void arriver(Arrivee a, long t) {
        if (!a.l.isLoaded(a.vers.pos)) { if (a.essais == 0) reveiller(a.l, a.vers.pos); if (a.essais < 20) FILE.add(new Arrivee(t + 5, numero++, a.l, a.vers, a.v, a.essais + 1)); return; }
        Posee x = la(a.l, a.vers); if (x == null || a.v.vus.contains(x)) return; CadreBE b = (CadreBE) a.l.getBlockEntity(a.vers.pos); var g = b.relies(x); for (var n : g) if (!a.v.vus.add(n.p()) && n.p() == x) return;
        courante = a.v; try { if (a.v.etat == null) CadreBE.allumer(g, a.v.ticks); else CadreBE.tenir(g, a.v.etat); partir(g, a.v.etat, a.v.ticks); } finally { courante = null; }
    }
    static void tour(MinecraftServer s) {
        long t = s.overworld().getGameTime(); for (int i = 0; i < 512 && !FILE.isEmpty() && FILE.peek().t <= t; i++) arriver(FILE.poll(), t);
        if (!ENVOIS.isEmpty()) ENVOIS.removeIf(e -> e.avancer(t)); if (t % 10 == 4) approcher(s, t); if (t % 20 == 9) rejuger();
    }

    // --- UWB : il mesure la distance au décimètre, donc il sait qui s'approche --------------------------------------------------------------------------
    private record Vu(ServerLevel l, Poste p, UUID qui) {} private static final Set<Vu> PRES = new HashSet<>(); private static final double PORTE = 3;
    /** Une balise UWB dans le sac, sur le même canal, à moins de 3 m : le bion posé s'allume, une fois par approche. */
    private static void approcher(MinecraftServer s, long t) {
        Set<Vu> n = new HashSet<>();
        for (ServerPlayer j : s.getPlayerList().getPlayers()) {
            ServerLevel l = j.serverLevel(); if (!suivi(l) || j.isSpectator()) continue; Set<Integer> canaux = null;
            for (var e : Postes.de(l).tous.entrySet()) if (e.getKey().closerThan(j.blockPosition(), 6)) for (Poste p : e.getValue()) if (de(p.pose.id()) instanceof Fiche f && f.onde("uwb") != null) {
                if (canaux == null) { canaux = new HashSet<>(); for (int i = 0; i < j.getInventory().getContainerSize(); i++) { ItemStack o = j.getInventory().getItem(i); String id = o.get(Registre.ID_PIECE.get()); if (id != null && de(id) instanceof Fiche g && g.onde("uwb") != null) canaux.add(canal(Paquet.de(o).copyTag().getCompound("r"))); if (Tenue.place(o) >= 0) for (Posee x : Paquet.contenu(Paquet.de(o))) if (de(x.pose.id()) instanceof Fiche g && g.onde("uwb") != null) canaux.add(canal(x.reglage)); } }
                if (canaux.contains(p.canal) && p.ou().distanceTo(j.position().add(0, 1, 0)) <= PORTE) { Vu v = new Vu(l, p, j.getUUID()); n.add(v); if (!PRES.contains(v) && la(l, p) instanceof Posee x) ((CadreBE) l.getBlockEntity(p.pos)).impulsion(x, 40); }
            }
        }
        PRES.clear(); PRES.addAll(n);
    }

    // --- des fichiers --------------------------------------------------------------------------------------------------------------------------------------
    static final int FICHIERS = 16, LOURD = 48_000, TOUT = 160_000;
    /** Ce qui se copie : un livre signé, une carte dessinée, un plan. null : ce n'est pas un document. */
    static CompoundTag fichier(ItemStack s, HolderLookup.Provider r) {
        String k; int o = 0; if (s.is(Items.WRITTEN_BOOK) && s.get(DataComponents.WRITTEN_BOOK_CONTENT) instanceof net.minecraft.world.item.component.WrittenBookContent c) { k = "livre"; for (var p : c.getPages(false)) o += p.getString().getBytes(java.nio.charset.StandardCharsets.UTF_8).length; }
        else if (s.is(Items.FILLED_MAP) && s.has(DataComponents.MAP_ID)) { k = "carte"; o = 128 * 128; } else if (s.is(Registre.PLAN.get()) || s.is(Registre.PLAN_ENSEMBLE.get())) k = "plan"; else return null;
        ItemStack c = s.copyWithCount(1); c.remove(Registre.CACHET.get()); c.remove(Registre.ORIGINE.get()); CompoundTag t = new CompoundTag(), i = (CompoundTag) c.save(r); int poids = i.sizeInBytes(); if (k.equals("plan")) o = i.toString().getBytes(java.nio.charset.StandardCharsets.UTF_8).length;
        t.putString("n", Plan.propre(s.getHoverName().getString(), 40)); t.putString("k", k); t.putInt("o", Math.max(1, o)); t.putInt("p", poids); t.put("c", i); return t;
    }
    static ListTag fichiers(Posee x) { return x.reglage.getList("fichiers", Tag.TAG_COMPOUND); }
    /** null : c'est rangé. */
    static String ranger(CadreBE b, Posee x, CompoundTag f) {
        ListTag l = fichiers(x); long o = f.getInt("o"); int p = f.getInt("p"); if (p > LOURD) return "Trop gros pour une mémoire"; for (Tag g : l) { if (((CompoundTag) g).get("c").equals(f.get("c"))) return "Il y est déjà"; o += ((CompoundTag) g).getInt("o"); p += ((CompoundTag) g).getInt("p"); }
        if (l.size() >= FICHIERS || p > TOUT || o > de(x.pose.id()).stock) return "Mémoire pleine"; l.add(f.copy()); x.reglage.put("fichiers", l); b.setChanged(); return null;
    }
    /** Ce que reçoit le jeu des autres : les noms, pas le contenu. */
    static void alleger(CompoundTag t) { for (String cle : List.of("fichiers", "dit")) {
        ListTag l = t.getList("poses", Tag.TAG_COMPOUND); for (Tag g : l) { CompoundTag p = (CompoundTag) g; if (!p.contains("r") || !p.getCompound("r").contains(cle)) continue; CompoundTag r = new CompoundTag(); for (String k : p.getCompound("r").getAllKeys()) if (!k.equals(cle)) r.put(k, p.getCompound("r").get(k)); p.put("r", r); } }
    }
    /** Un document tendu à une mémoire y est copié ; il reste dans la main. */
    static boolean copier(ServerPlayer j, CadreBE b, Posee x, ItemStack s) {
        CompoundTag f = fichier(s, j.registryAccess()); if (f == null) return false; String non = ranger(b, x, f); j.level().playSound(null, b.getBlockPos(), non == null ? SoundEvents.UI_CARTOGRAPHY_TABLE_TAKE_RESULT : SoundEvents.CHAIN_HIT, SoundSource.BLOCKS, .6f, 1.4f); if (non == null) Progres.fait(j, "copier"); montrer(j, b, x, true, non == null ? "Copié" : non); return true;
    }
    /** Le papier qu'il faut pour ressortir ce fichier, et ce qui en sort ; null : une copie de copie. */
    private static Item papier(String k) { return k.equals("livre") ? Items.WRITABLE_BOOK : k.equals("carte") ? Items.MAP : Items.PAPER; }
    private static String imprimer(ServerPlayer j, CompoundTag f) {
        ItemStack s = ItemStack.parse(j.registryAccess(), f.getCompound("c")).orElse(ItemStack.EMPTY); if (s.isEmpty()) return "Illisible ici"; Item p = papier(f.getString("k"));
        if (s.get(DataComponents.WRITTEN_BOOK_CONTENT) instanceof net.minecraft.world.item.component.WrittenBookContent c) { var d = c.tryCraftCopy(); if (d == null) return "Une copie de copie ne se recopie plus"; s.set(DataComponents.WRITTEN_BOOK_CONTENT, d); }
        if (!j.hasInfiniteMaterials() && !Etabli.prendre(j, Map.of(p, 1))) return "Il manque : " + p.getDescription().getString().toLowerCase(Locale.ROOT); Registre.donner(j, s); return "Imprimé";
    }

    // --- jusqu'où ? ----------------------------------------------------------------------------------------------------------------------------------------
    /** Le fil DATA d'un groupe de bions, compté large : voir « là où le jeu triche ». */ static final long FIL = 40_000_000;
    /** Une autre mémoire, et le meilleur chemin : son passage le plus lent. */
    record Trajet(ServerLevel l, CadreBE b, Posee x, long bits, int ms, String par, int barres) {}
    private record Etape(ServerLevel l, List<CadreBE.Noeud> g, long bits, int ms, String par, int barres) {}
    static List<Trajet> memoires(ServerLevel l, CadreBE b, Posee x) {
        List<Trajet> r = new ArrayList<>(); Set<Posee> vus = Collections.newSetFromMap(new IdentityHashMap<>()); PriorityQueue<Etape> q = new PriorityQueue<>(Comparator.comparingLong(Etape::bits).reversed()); q.add(new Etape(l, b.relies(x), FIL, 0, "", 4)); int n = 0;
        while (!q.isEmpty() && n++ < 64 && r.size() < 16) {
            Etape e = q.poll(); if (e.g.stream().anyMatch(m -> vus.contains(m.p()))) continue; for (var m : e.g) vus.add(m.p());
            for (var m : e.g) { Fiche f = de(m.p().pose.id()); if (f == null || !alimente(m.be(), m.p())) continue; if (f.stock > 0 && m.p() != x) r.add(new Trajet(e.l, m.be(), m.p(), e.bits, e.ms, e.par, e.barres)); if (!f.parle()) continue;
                for (Lien k : liens(e.l, poste(m.be().getBlockPos(), m.p()))) { if (!k.l.isLoaded(k.vers.pos)) { reveiller(k.l, k.vers.pos); continue; } if (k.genre.equals("hdmi")) continue; /* une image, pas des fichiers */ Posee y = la(k.l, k.vers); if (y == null || vus.contains(y)) continue; boolean lent = k.bits < e.bits; q.add(new Etape(k.l, ((CadreBE) k.l.getBlockEntity(k.vers.pos)).relies(y), Math.min(e.bits, k.bits), e.ms + k.ms, lent ? k.genre : e.par, lent ? k.barres : e.barres)); } }
        }
        return r;
    }
    /** Un fichier en route : il n'arrive qu'entier, et si le chemin tient jusqu'au bout. */
    private static final class Envoi { ServerLevel la, lb; BlockPos pa, pb; Pose a, b; CompoundTag f; long debut, fin; UUID par;
        boolean avancer(long t) {
            if (t < fin && t % 20 != 0) return false; if (!(la.isLoaded(pa) && la.getBlockEntity(pa) instanceof CadreBE x && x.trouver(a) instanceof Posee p)) return true;
            Trajet k = null; for (Trajet y : memoires(la, x, p)) if (y.l == lb && y.b.getBlockPos().equals(pb) && y.x.pose.equals(b)) k = y; if (k == null) { Vec3 v = ou(pa, a); la.sendParticles(ParticleTypes.SMOKE, v.x, v.y, v.z, 5, .03, .03, .03, .01); return true; }
            if (t < fin) return false; ranger(k.b, k.x, f); lb.playSound(null, pb, SoundEvents.NOTE_BLOCK_CHIME.value(), SoundSource.BLOCKS, .5f, 1.6f); if (lb.getServer().getPlayerList().getPlayer(par) instanceof ServerPlayer j && !k.par.isEmpty()) Progres.fait(j, "envoyer"); return true;
        }
    }
    private static final List<Envoi> ENVOIS = new ArrayList<>();
    static long duree(long octets, long bits, int ms) { return Math.max(4, (octets * 8 * 20 + bits - 1) / bits + (ms + 25) / 50); }
    static String envoyer(ServerPlayer j, CadreBE b, Posee x, int i, int vers) {
        ListTag l = fichiers(x); var m = memoires((ServerLevel) b.getLevel(), b, x); if (i < 0 || i >= l.size() || vers < 0 || vers >= m.size()) return "Plus de chemin"; Trajet k = m.get(vers); if (ENVOIS.size() >= 256 || ENVOIS.stream().anyMatch(e -> e.la == b.getLevel() && e.pa.equals(b.getBlockPos()) && e.a.equals(x.pose))) return "Un envoi à la fois";
        Envoi e = new Envoi(); e.la = (ServerLevel) b.getLevel(); e.pa = b.getBlockPos(); e.a = x.pose; e.lb = k.l; e.pb = k.b.getBlockPos(); e.b = k.x.pose; e.f = l.getCompound(i).copy(); e.debut = e.la.getServer().overworld().getGameTime(); e.fin = e.debut + duree(e.f.getInt("o"), k.bits, k.ms); e.par = j == null ? new UUID(0, 0) : j.getUUID(); ENVOIS.add(e); return "";
    }

    // --- l'écran ----------------------------------------------------------------------------------------------------------------------------------------------
    /** couleur : 0 grise, 1 claire, 2 verte, 3 rouge ; barres : -1 aucune. */
    public record Ligne(String a, String b, int couleur, int barres) {}
    public record Fichier(String nom, String sorte, int octets) {}
    public record Vers(String nom, long bits, int ms, int barres) {}
    /** canal 0 : elle n'en a pas ; stock 0 : pas une mémoire ; part : où en est l'envoi, ou -1. */
    public record LiaisonVu(boolean ouvre, BlockPos pos, Pose pose, String nom, int canal, List<Ligne> lignes, long stock, List<Fichier> fichiers, List<Vers> vers, float part, String mot) implements CustomPacketPayload {
        static final Type<LiaisonVu> T = new Type<>(Registre.id("liaison"));
        static final StreamCodec<RegistryFriendlyByteBuf, LiaisonVu> C = StreamCodec.of((b, v) -> { b.writeBoolean(v.ouvre); b.writeBlockPos(v.pos); Pose.C.encode(b, v.pose); b.writeUtf(v.nom); b.writeVarInt(v.canal); b.writeCollection(v.lignes, (c, x) -> { c.writeUtf(x.a); c.writeUtf(x.b); c.writeByte(x.couleur); c.writeByte(x.barres); }); b.writeVarLong(v.stock); b.writeCollection(v.fichiers, (c, x) -> { c.writeUtf(x.nom); c.writeUtf(x.sorte); c.writeVarInt(x.octets); }); b.writeCollection(v.vers, (c, x) -> { c.writeUtf(x.nom); c.writeVarLong(x.bits); c.writeVarInt(x.ms); c.writeByte(x.barres); }); b.writeFloat(v.part); b.writeUtf(v.mot); },
            b -> new LiaisonVu(b.readBoolean(), b.readBlockPos(), Pose.C.decode(b), b.readUtf(), b.readVarInt(), b.readList(c -> new Ligne(c.readUtf(), c.readUtf(), c.readByte(), c.readByte())), b.readVarLong(), b.readList(c -> new Fichier(c.readUtf(), c.readUtf(), c.readVarInt())), b.readList(c -> new Vers(c.readUtf(), c.readVarLong(), c.readVarInt(), c.readByte())), b.readFloat(), b.readUtf()));
        @Override public Type<LiaisonVu> type() { return T; }
    }
    /** quoi : 0 relire, 1 canal a, 2 envoyer le fichier a vers b, 3 imprimer a, 4 effacer a. */
    public record LiaisonGeste(BlockPos pos, Pose pose, int quoi, int a, int b) implements CustomPacketPayload {
        static final Type<LiaisonGeste> T = new Type<>(Registre.id("liaison_geste"));
        static final StreamCodec<RegistryFriendlyByteBuf, LiaisonGeste> C = StreamCodec.of((b, v) -> { b.writeBlockPos(v.pos); Pose.C.encode(b, v.pose); b.writeByte(v.quoi); b.writeVarInt(v.a); b.writeVarInt(v.b); }, b -> new LiaisonGeste(b.readBlockPos(), Pose.C.decode(b), b.readByte(), b.readVarInt(), b.readVarInt()));
        @Override public Type<LiaisonGeste> type() { return T; }
    }
    static void brancher(net.neoforged.neoforge.network.registration.PayloadRegistrar r) { r.playToClient(LiaisonVu.T, LiaisonVu.C, (p, c) -> nexus.client.Donnees.vu(p)); r.playToServer(LiaisonGeste.T, LiaisonGeste.C, (p, c) -> geste((ServerPlayer) c.player(), p)); }
    private static void geste(ServerPlayer j, LiaisonGeste g) {
        var l = j.serverLevel(); if (!l.isLoaded(g.pos) || !j.canInteractWithBlock(g.pos, 2) || !(l.getBlockEntity(g.pos) instanceof CadreBE b) || !(b.trouver(g.pose) instanceof Posee x) || de(x.pose.id()) == null) return; String mot = "";
        if (g.quoi != 0) { if (!j.mayBuild() || !l.mayInteract(j, g.pos) || Deplacement.verrou(l, g.pos)) return; ListTag f = fichiers(x);
            if (g.quoi == 1 && de(x.pose.id()).canal()) { x.reglage.putInt("canal", Math.clamp(g.a, 1, 99)); b.setChanged(); noter(b); }
            else if (g.quoi == 2) mot = envoyer(j, b, x, g.a, g.b); else if (g.a >= 0 && g.a < f.size()) { if (g.quoi == 3) mot = imprimer(j, f.getCompound(g.a)); else if (g.quoi == 4) { f.remove(g.a); x.reglage.put("fichiers", f); b.setChanged(); } } }
        montrer(j, b, x, false, mot);
    }
    static void ouvrir(ServerPlayer j, CadreBE b, Posee x) { montrer(j, b, x, true, ""); }
    private static boolean gps(List<CadreBE.Noeud> g, ServerLevel l) { for (var n : g) if (de(n.p().pose.id()) instanceof Fiche f && f.gps && alimente(n.be(), n.p()) && Machines.ciel(l, n.be().getBlockPos())) return true; return false; }
    /** Ce qu'on sait d'une autre pièce : sa place si un GPS est monté avec elle, sa distance si les deux ont l'UWB, sinon rien que son signal. */
    private static String lieu(ServerLevel l, Vec3 moi, Fiche f, ServerLevel w, CadreBE b, Posee x) {
        Vec3 v = ou(b.getBlockPos(), x.pose); if (gps(b.relies(x), w)) return "en " + (int) Math.floor(v.x) + ", " + (int) Math.floor(v.y) + ", " + (int) Math.floor(v.z); if (w == l && f.onde("uwb") != null && de(x.pose.id()) instanceof Fiche g && g.onde("uwb") != null) return String.format(Locale.FRENCH, "à %.1f m", moi.distanceTo(v)); return "";
    }
    private static void montrer(ServerPlayer j, CadreBE b, Posee x, boolean ouvre, String mot) { if (j.connection.hasChannel(LiaisonVu.T)) PacketDistributor.sendToPlayer(j, voir((ServerLevel) b.getLevel(), b, x, ouvre, mot)); }
    static LiaisonVu voir(ServerLevel l, CadreBE b, Posee x, boolean ouvre, String mot) {
        Fiche f = de(x.pose.id()); BlockPos p = b.getBlockPos(); Vec3 v = ou(p, x.pose); List<Ligne> r = new ArrayList<>(); boolean marche = alimente(b, x); if (!marche) r.add(new Ligne("Pas de courant", "une batterie, une prise ou un dock", 3, -1));
        if (f.gps) { boolean ciel = Machines.ciel(l, p); r.add(ciel ? new Ligne("Position", (int) Math.floor(v.x) + ", " + (int) Math.floor(v.y) + ", " + (int) Math.floor(v.z) + "  ± 2 m", 2, -1) : new Ligne("Position", "il ne voit pas le ciel", 3, -1)); }
        if (f.testeur && marche) { int k = x.reglage.getInt("verdict"); r.add(new Ligne(VERDICTS[k], k == 0 ? "" : k == 1 ? "un fil est coupé" : "charge " + x.reglage.getInt("led") + " / 12", k == 0 ? 0 : k > 2 ? 2 : 3, -1)); }
        if (marche && f.parle()) {
            var k = liens(l, poste(p, x)); k.sort(Comparator.comparingLong(Lien::bits).reversed()); if (f.cable()) r.add(!x.reglage.contains("bout") ? new Ligne("Un seul bout branché", String.format(Locale.FRENCH, "%.0f m au plus", f.paire.portee), 0, -1) : k.isEmpty() ? new Ligne("Rien ne passe", f.tiroir ? "essaie-le au testeur" : "", 3, -1) : new Ligne("Branché", "", 2, -1)); else if (f.paire != null) r.add(x.reglage.getString("paire").isEmpty() ? new Ligne("Pas appairée", "colle-la une fois à une autre", 3, -1) : k.isEmpty() ? new Ligne("Appairée", "l'autre est trop loin", 3, -1) : new Ligne("Appairée", "", 2, -1));
            int n = 0; for (Lien y : k) { if (n++ == 6) { r.add(new Ligne("… et " + (k.size() - 6) + " autres", "", 0, -1)); break; } CadreBE q = y.l.isLoaded(y.vers.pos) && y.l.getBlockEntity(y.vers.pos) instanceof CadreBE z ? z : null; Posee z = q == null ? null : la(y.l, y.vers); String ou = z == null ? "" : lieu(l, v, f, y.l, q, z); r.add(new Ligne(y.vers.pose.bion().nom() + (ou.isEmpty() ? "" : " " + ou), z == null && q != null ? "éteint" : GENRES.get(y.genre) + " · " + debit(y.bits), z == null && q != null ? 0 : 1, y.barres)); }
            if (k.isEmpty() && f.paire == null) r.add(f.canal() ? new Ligne("Personne sur ce canal", "", 0, -1) : f.ondes.get(0).sens == 1 ? new Ligne("Personne en face", "", 0, -1) : f.ondes.get(0).sens == 2 ? new Ligne("Il ne fait que recevoir", "", 1, -1) : new Ligne("Rien contre elle", "", 0, -1));
        }
        List<Fichier> fi = new ArrayList<>(); List<Vers> ve = new ArrayList<>(); float part = -1; if (f.stock > 0) {
            for (Tag g : fichiers(x)) { CompoundTag c = (CompoundTag) g; fi.add(new Fichier(c.getString("n"), c.getString("k"), c.getInt("o"))); } for (Trajet t : memoires(l, b, x)) { String ou = lieu(l, v, f, t.l, t.b, t.x); ve.add(new Vers(t.x.pose.bion().nom() + (ou.isEmpty() ? "" : " " + ou) + (t.par.isEmpty() ? " · contact" : " · " + GENRES.get(t.par)), t.bits, t.ms, t.par.isEmpty() ? -1 : t.barres)); }
            long t = l.getServer().overworld().getGameTime(); for (Envoi e : ENVOIS) if (e.la == l && e.pa.equals(p) && e.a.equals(x.pose)) part = Math.clamp((t - e.debut) / (float) (e.fin - e.debut), 0f, 1f); }
        return new LiaisonVu(ouvre, p, x.pose, x.pose.bion().nom(), f.canal() ? canal(x.reglage) : 0, r, f.stock, fi, ve, part, mot);
    }
    public static String debit(long b) { return b >= 10_000_000 ? b / 1_000_000 + " Mbit/s" : b >= 1_000_000 ? String.format(Locale.FRENCH, "%.1f Mbit/s", b / 1e6) : b >= 10_000 ? b / 1000 + " kbit/s" : String.format(Locale.FRENCH, "%.1f kbit/s", b / 1e3); }
    public static String poids(long o) { return o >= 1_000_000_000 ? o / 1_000_000_000 + " Go" : o >= 1_000_000 ? o / 1_000_000 + " Mo" : o >= 1000 ? String.format(Locale.FRENCH, "%.1f Ko", o / 1e3) : o + " o"; }
    private Liaison() {}
}
