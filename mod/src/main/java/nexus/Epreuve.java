package nexus;

import com.google.gson.*;
import java.util.*;
import net.minecraft.core.*;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.*;
import net.minecraft.world.Container;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.*;

/**
 * Juger une machine sur ce qu'elle fait. Autour d'un plateau d'essai, on fait la nuit, quelqu'un vient, il fait froid… et on regarde si elle éclaire, ouvre, parle, remplit un coffre. Jamais avec quoi elle est faite.
 * Ce qu'on y fait n'est vrai que là, et seulement pour les capteurs : dehors le soleil n'a pas bougé. Ajouter un cas : une ligne dans FAITS ou dans `vaut`.
 */
public final class Epreuve {
    /** Tours pour un cas, au plus ; et combien de tours de suite il faut tenir. */
    static final int DUREE = 120, TIENT = 30, COTE = 2, HAUT = 4;
    /** Ce qu'on peut faire autour d'elle : ce qu'on en montre, et comment on le dit. « objets:minecraft:stone:8 » en jette huit devant le plateau. */
    static final Map<String, String[]> FAITS = new LinkedHashMap<>();
    static {
        String[][] l = {{"jour", "☀", "il fait jour"}, {"nuit", "☽", "il fait nuit"}, {"visiteur", "☻", "quelqu'un vient"}, {"personne", "☐", "personne"}, {"signal", "⚡", "un signal"}, {"repos", "☐", "pas de signal"}, {"chaud", "♨", "il fait chaud"}, {"froid", "❄", "il gèle"}, {"tiede", "☁", "il fait doux"}, {"bruit", "♪", "un bruit"}, {"silence", "☐", "silence"}};
        for (String[] s : l) FAITS.put(s[0], new String[]{s[1], s[2]});
    }
    private static final Map<String, String[]> VOIT = Map.of("lumiere", new String[]{"elle éclaire", "elle est éteinte"}, "signal", new String[]{"elle donne un signal", "aucun signal"}, "son", new String[]{"elle se fait entendre", "elle se tait"}, "porte", new String[]{"la porte est ouverte", "la porte est fermée"});

    /** fait : ce qui change ; attend : ce qui doit être vrai, « ! » devant pour le contraire. */
    record Cas(List<String> fait, List<String> attend, int dure) {
        static Cas lire(JsonObject o) {
            List<String> f = new ArrayList<>(), a = new ArrayList<>(); for (JsonElement e : Univers.liste(o, "fait")) f.add(e.getAsString()); for (JsonElement e : Univers.liste(o, "attend")) a.add(e.getAsString()); if (a.isEmpty()) throw new IllegalStateException("un cas attend quelque chose");
            f.forEach(Epreuve::verifierFait); a.forEach(Epreuve::verifierAttente); return new Cas(List.copyOf(f), List.copyOf(a), o.has("secondes") ? 20 * Math.clamp(o.get("secondes").getAsInt(), 2, 300) : DUREE);
        }
        String signe() { StringBuilder s = new StringBuilder(); for (String f : fait) { String k = f.startsWith("objets:") ? "↓" : FAITS.get(f)[0]; if (s.indexOf(k) < 0) s.append(k); } return s.isEmpty() ? "▶" : s.toString(); }
        String quand() { StringJoiner s = new StringJoiner(", "); for (String f : fait) s.add(f.startsWith("objets:") ? objet(f, 7) : FAITS.get(f)[1]); return s.toString(); }
        String phrase() { StringJoiner s = new StringJoiner(", "); for (String a : attend) s.add(mot(a, true)); String q = quand(); q = q.isEmpty() ? s.toString() : q + " : " + s; return Character.toUpperCase(q.charAt(0)) + q.substring(1); }
    }
    static void verifierFait(String f) { if (FAITS.containsKey(f)) return; if (f.startsWith("objets:") && f.matches("objets:[a-z0-9_.-]+:[a-z0-9_./-]+:[0-9]{1,2}")) return; throw new IllegalStateException("« " + f + " » : " + String.join(", ", FAITS.keySet()) + " ou objets:NOM:COMBIEN"); }
    static void verifierAttente(String a) { String s = a.startsWith("!") ? a.substring(1) : a; if (!VOIT.containsKey(s) && !s.matches("courant:[0-9]{1,6}") && !s.matches("coffre:[0-9]{1,4}(:[a-z0-9_.-]+:[a-z0-9_./-]+)?")) throw new IllegalStateException("« " + a + " » : " + String.join(", ", new TreeSet<>(VOIT.keySet())) + ", courant:WATTS ou coffre:COMBIEN[:OBJET]"); }
    private static Item item(String id) { return BuiltInRegistries.ITEM.get(net.minecraft.resources.ResourceLocation.parse(id)); }
    private static String objet(String f, int de) { int i = f.lastIndexOf(':'); return f.substring(i + 1) + " × " + nomDe(f.substring(de, i)); }
    /** Le serveur parle anglais : il envoie la clé du nom, et chacun la lit dans sa langue (clair). */
    private static String nomDe(String id) { return "{" + item(id).getDescriptionId() + "}"; }
    public static String clair(String s) { return s.indexOf('{') < 0 ? s : java.util.regex.Pattern.compile("\\{([a-z0-9_./-]+)}").matcher(s).replaceAll(m -> java.util.regex.Matcher.quoteReplacement(net.minecraft.locale.Language.getInstance().getOrDefault(m.group(1), m.group(1)))); }
    /** Ce qu'on attendait, ou (vrai = false) ce qu'on a vu à la place. */
    static String mot(String a, boolean vrai) {
        boolean non = a.startsWith("!"); String s = non ? a.substring(1) : a; if (VOIT.get(s) instanceof String[] v) return v[non == vrai ? 1 : 0]; String[] p = s.split(":", 3);
        if (p[0].equals("courant")) return non == vrai ? "moins de " + p[1] + " W" : p[1] + " W produits"; if (p.length > 2 && p[1].equals("1")) return non == vrai ? nomDe(p[2]) + " : pas au coffre" : nomDe(p[2]) + " au coffre"; String o = p.length > 2 ? " × " + nomDe(p[2]) : p[1].equals("1") ? " objet" : " objets"; return non == vrai ? "pas " + p[1] + o + " au coffre" : p[1] + o + " au coffre";
    }

    // --- ce qui est vrai pour les capteurs d'ici -----------------------------------------------------------------------------------------------------
    private static final Map<ServerLevel, Set<PlateauBE>> EN_COURS = new WeakHashMap<>();
    static void entrer(ServerLevel l, PlateauBE b) { EN_COURS.computeIfAbsent(l, k -> Collections.newSetFromMap(new IdentityHashMap<>())).add(b); }
    static void sortir(ServerLevel l, PlateauBE b) { var s = EN_COURS.get(l); if (s != null && s.remove(b) && s.isEmpty()) EN_COURS.remove(l); }
    static void vider() { EN_COURS.clear(); }
    /** L'épreuve en cours à cet endroit ; null : le vrai monde. */
    static PlateauBE en(ServerLevel l, Vec3 v) { if (EN_COURS.isEmpty()) return null; var s = EN_COURS.get(l); if (s != null) for (PlateauBE b : s) if (zone(b.getBlockPos()).contains(v)) return b; return null; }
    /** Là, un capteur ne voit que le visiteur : toi à côté, une vache qui passe, ça ne compte pas. */
    static boolean voit(PlateauBE b, Entity e) { return b == null || b.visiteur() == e; }
    /** Un haut-parleur, un buzzer vient de se faire entendre. */
    static void entendu(ServerLevel l, Vec3 v) { PlateauBE b = en(l, v); if (b != null) b.entendu = l.getGameTime(); }
    /** Un pas à côté ne réveille pas le micro pendant l'épreuve. */
    static boolean sourd(ServerLevel l, BlockPos p, Vec3 ou) { PlateauBE b = en(l, Vec3.atCenterOf(p)); return b != null && !b.bruit; }

    // --- la place -----------------------------------------------------------------------------------------------------------------------------------------
    static AABB zone(BlockPos p) { return new AABB(p.getX() - COTE, p.getY(), p.getZ() - COTE, p.getX() + COTE + 1, p.getY() + HAUT + 1, p.getZ() + COTE + 1); }
    static Iterable<BlockPos> blocs(BlockPos p) { return BlockPos.betweenClosed(p.offset(-COTE, 0, -COTE), p.offset(COTE, HAUT, COTE)); }
    static List<CadreBE> machine(ServerLevel l, BlockPos p) { List<CadreBE> r = new ArrayList<>(); for (BlockPos q : blocs(p)) if (l.isLoaded(q) && l.getBlockEntity(q) instanceof CadreBE b && !b.portail() && !b.vide()) r.add(b); return r; }

    // --- ce qu'on voit d'elle -------------------------------------------------------------------------------------------------------------------------------
    static boolean vaut(ServerLevel l, PlateauBE b, String a, long debut) {
        if (a.startsWith("!")) return !vaut(l, b, a.substring(1), debut); BlockPos p = b.getBlockPos(); String[] m = a.split(":", 3);
        switch (m[0]) {
            case "lumiere" -> { for (BlockPos q : blocs(p)) { BlockState s = l.getBlockState(q); if (brille(s) && s.getLightEmission(l, q) > 0) return true; } return false; }
            case "signal" -> { for (CadreBE c : machine(l, p)) if (c.getBlockState().getValue(CadreBlock.ACTIF)) return true; return false; }
            case "son" -> { return b.entendu >= debut && l.getGameTime() - b.entendu < 100; }
            case "porte" -> { for (BlockPos q : blocs(p)) { BlockState s = l.getBlockState(q); if ((s.getBlock() instanceof DoorBlock || s.getBlock() instanceof TrapDoorBlock || s.getBlock() instanceof FenceGateBlock) && s.getValue(BlockStateProperties.OPEN)) return true; } return false; }
            case "courant" -> { Set<Courant.Circuit> c = new HashSet<>(); for (CadreBE k : machine(l, p)) c.addAll(Machines.circuits(l, k.getBlockPos())); return c.stream().mapToDouble(k -> k.source).sum() >= Integer.parseInt(m[1]); }
            default -> { return coffre(l, p, m.length > 2 ? m[2] : null) - b.avant.getOrDefault(m.length > 2 ? m[2] : "", 0) >= Integer.parseInt(m[1]); }
        }
    }
    /** Une torche posée pour y voir clair ne compte pas : seulement ce qui s'allume et s'éteint. */
    private static boolean brille(BlockState s) { return s.getBlock() instanceof CadreBlock && !(s.getBlock() instanceof AnneauBlock) || s.getBlock() instanceof RedstoneLampBlock || s.getBlock() instanceof CopperBulbBlock; }
    static int coffre(ServerLevel l, BlockPos p, String quoi) { Item i = quoi == null ? null : item(quoi); int n = 0; for (BlockPos q : blocs(p)) if (l.getBlockEntity(q) instanceof Container c) for (int k = 0; k < c.getContainerSize(); k++) { ItemStack s = c.getItem(k); if (i == null || s.is(i)) n += s.getCount(); } return n; }
    /** Ce qui l'empêche d'être jugée, ou null. */
    static String refus(ServerLevel l, BlockPos p, Contrats.Contrat c) {
        var m = machine(l, p); if (m.isEmpty()) return "Monte ta machine sur le plateau"; int n = m.stream().mapToInt(b -> b.poses().size()).sum(); if (c.pieces() > 0 && n > c.pieces()) return "Trop grosse : " + n + " pièces, " + c.pieces() + " au plus";
        if (c.watts() > 0) { int w = m.stream().flatMap(b -> b.poses().stream()).mapToInt(x -> { var r = Univers.role(x.pose.id()); return r == null ? 0 : r.watts(); }).sum(); if (w > c.watts()) return "Trop gourmande : " + w + " W, " + c.watts() + " au plus"; } return null;
    }
    /** Le plus fréquent des ratés : un capteur à côté du reste, sans le toucher. */
    static boolean decousue(ServerLevel l, BlockPos p) {
        List<Posee> tout = new ArrayList<>(); var m = machine(l, p); for (CadreBE b : m) for (Posee x : b.poses()) if (!cage(x)) tout.add(x); if (tout.stream().allMatch(Valeurs::source)) return false;
        for (CadreBE b : m) for (Posee x : b.poses()) if (Valeurs.source(x) && b.relies(x).stream().allMatch(n -> cage(n.p()) || Valeurs.source(n.p()))) return true; return false;
    }
    static final String SEC = ". Elle n'a pas de courant";
    /** Ce qui se règle et que personne n'a touché : un seul capteur, à son réglage de départ, ou plusieurs dont un seul suffit. */
    static String conseil(ServerLevel l, BlockPos p) {
        int veut = 0, a = 0; for (CadreBE b : machine(l, p)) for (Posee x : b.poses()) { var r = Univers.role(x.pose.id()); if (r == null) continue; if (r.interrupteur() || r.nature().geste().equals("aimant")) a++; /* un aimant travaille sans courant */ if (r.watts() > 0) { veut++; if (Machines.sous(l, b.getBlockPos(), x.pose)) a++; } } if (veut > 0 && a == 0) return SEC;
        List<Posee> c = new ArrayList<>(); for (CadreBE b : machine(l, p)) for (Posee x : b.poses()) if (Valeurs.capteur(x.pose.id()) != null) c.add(x); if (c.isEmpty() || c.stream().anyMatch(x -> x.reglage.getBoolean(Valeurs.TOUS))) return "";
        return c.size() > 1 ? ". Les " + c.size() + " à la fois ? Clique un capteur" : c.getFirst().reglage.contains("seuil") || machine(l, p).stream().flatMap(b -> b.poses().stream()).allMatch(x -> cage(x) || Valeurs.source(x)) ? "" : ". Clique son capteur pour le régler";
    }
    private static boolean cage(Posee x) { return x.pose.id().equals("cubion"); }
    /** L'ordre des cas : chacun au moins une fois, jamais deux fois de suite le même, et jamais le même ordre. Une horloge ne passe pas. */
    static List<Cas> melanger(List<Cas> l, int tours, Random h) {
        if (l.stream().anyMatch(c -> c.attend.contains("son"))) return tourATour(l, tours, h);
        if (tours <= l.size() || l.size() < 2) return l; List<Cas> r = new ArrayList<>(l); Collections.shuffle(r, h); while (r.size() < tours) { Cas c = l.get(h.nextInt(l.size())); if (c != r.getLast()) r.add(c); } return r;
    }
    /** Un buzzer ne parle qu'au moment où on le réveille : entre deux fois, il lui faut un cas où il se tait. */
    private static List<Cas> tourATour(List<Cas> l, int tours, Random h) {
        List<List<Cas>> deux = new ArrayList<>(); for (boolean oui : new boolean[]{false, true}) { List<Cas> x = new ArrayList<>(l.stream().filter(c -> c.attend.contains("son") == oui).toList()); if (x.isEmpty()) return l; Collections.shuffle(x, h); deux.add(x); }
        List<Cas> r = new ArrayList<>(); for (int i = 0, n = Math.max(tours, 2 * Math.max(deux.get(0).size(), deux.get(1).size())); i < n; i++) { var x = deux.get(i % 2); r.add(x.get(i / 2 % x.size())); } return r;
    }
    private Epreuve() {}
}
