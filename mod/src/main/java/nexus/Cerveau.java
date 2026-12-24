package nexus;

import com.google.gson.JsonObject;
import java.text.Normalizer;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.*;
import net.minecraft.core.*;
import net.minecraft.nbt.*;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.*;
import net.minecraft.sounds.*;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * Des bions qui pensent ensemble, et le bion agent à qui on écrit. Aucune IA ne tourne ici : l'agent suit des règles écrites, et c'est dit à l'écran.
 * Ce qui est vrai, c'est la mesure : des cerveaux collés additionnent leur mémoire, donc font tourner un modèle plus gros, pas plus rapide. En jeu : plus de mémoire, plus de choses comprises.
 */
public final class Cerveau {
    /** @param ram Mo mis en commun */ record Fiche(int ram, boolean npu, boolean agent) {}
    private static final Fiche RIEN = new Fiche(0, false, false); private static final Map<String, Fiche> FICHES = new ConcurrentHashMap<>();
    static Fiche lire(JsonObject o) { int r = o.has("ram") ? o.get("ram").getAsInt() : 0; if (r < 0 || r > 65536) throw new IllegalStateException("cerveau : ram de 0 à 65536 Mo"); return new Fiche(r, o.has("npu") && o.get("npu").getAsBoolean(), o.has("agent") && o.get("agent").getAsBoolean()); }
    static Fiche de(String id) { return id.indexOf(':') < 0 ? RIEN : FICHES.computeIfAbsent(id, k -> { if (!Univers.ici(k)) return RIEN; JsonObject o = Univers.connue(k).brut(); return o.has("cerveau") ? lire(o.getAsJsonObject("cerveau")) : RIEN; }); }
    static void oublier() { FICHES.clear(); } static void vider() { FICHES.clear(); AGENTS.clear(); RDV.clear(); VRAIS.clear(); }
    static boolean cliquable(String id) { Fiche f = de(id); return f.agent || f.ram > 0 || f.npu; }

    /** Ce qui pense avec cette pièce : tout ce qui est collé et a du courant. */
    record Esprit(int bions, int ram, boolean npu) {
        /** Ce que la mémoire laisse au modèle, 60 % ; il faut environ 0,6 Go par milliard de paramètres. */
        String modele() { double g = ram * .6 / 1024 / .6; return g >= 4 ? "4 milliards" : g >= 1.7 ? "1,7 milliard" : g >= .6 ? "600 millions" : g >= .27 ? "270 millions" : ""; }
        /** 1 : un ordre ; 2 : des conditions, et parler aux autres agents ; 3 : des durées et des suites. */ int niveau() { return ram >= 2048 ? 3 : ram >= 1024 ? 2 : ram >= 256 ? 1 : 0; }
        int mots() { return npu ? 10 : 4; }
    }
    static Esprit esprit(CadreBE b, Posee x) { int n = 0, r = 0; boolean k = false; for (var m : b.relies(x)) { Fiche f = de(m.p().pose.id()); if (f.ram == 0 && !f.npu || !Liaison.alimente(m.be(), m.p())) continue; if (f.ram > 0) n++; r += f.ram; k |= f.npu; } return new Esprit(n, r, k); }

    // --- ce qu'il comprend ----------------------------------------------------------------------------------------------------------------------
    enum Quand { TOUJOURS, NUIT, JOUR, PLUIE, ARRIVE } enum Fait { ALLUMER, ETEINDRE, SIGNAL, SONNER }
    /** @param dans dixièmes avant @param pendant dixièmes, ou 0 */ record Pas(Fait fait, int dans, int pendant) {}
    record Ordre(Quand quand, List<Pas> pas, String autres, int niveau) {}
    static String plat(String s) { return Normalizer.normalize(s, Normalizer.Form.NFD).replaceAll("\\p{M}", "").toLowerCase(Locale.ROOT).replace('’', '\'').replaceAll("[.!?;]+", " ").replaceAll("\\s+", " ").trim(); }
    private static final Pattern AUTRES = Pattern.compile("^(?:dis|demande)(?: aux autres| a tous| a tout le monde)(?: agents?)?(?: de| d'|,| :)? ?(.+)$"), SI = Pattern.compile("^(?:quand|si|des que|chaque fois que?|lorsque) (.+?),? (?=(?:dans |pendant |allume|eteins|eteint|eteindre|ouvr|ferme|sonne|signal|clignote|appuie))(.+)$"), DUREE = Pattern.compile("\\b(dans|pendant) (\\d{1,6}) ?(secondes?|sec|s|minutes?|min|m)\\b");
    /** null : il ne comprend pas. */
    static Ordre comprendre(String texte) {
        String s = plat(texte); Matcher m = AUTRES.matcher(s); if (m.matches()) { Ordre o = comprendre(m.group(1)); return o == null || !o.autres.isEmpty() ? null : new Ordre(Quand.TOUJOURS, List.of(), m.group(1), Math.max(2, o.niveau)); }
        Quand q = Quand.TOUJOURS; int n = 1; m = SI.matcher(s); if (m.matches()) { String c = m.group(1); q = c.contains("nuit") ? Quand.NUIT : c.contains("jour") ? Quand.JOUR : c.contains("pleut") || c.contains("pluie") ? Quand.PLUIE : c.matches(".*(quelqu'un|j'arrive|je (viens|passe|rentre)|on (passe|arrive|vient)|approche|joueur).*") ? Quand.ARRIVE : null; if (q == null) return null; s = m.group(2); n = 2; }
        List<Pas> l = new ArrayList<>(); int apres = 0; for (String t : s.split(",? (?:puis|et|ensuite) (?:puis |ensuite )?")) {
            int dans = 0, pendant = 0; Matcher d = DUREE.matcher(t); while (d.find()) { int v = Integer.parseInt(d.group(2)) * (d.group(3).startsWith("m") ? 600 : 10); if (v > 36000) return null; if (d.group(1).equals("dans")) dans = v; else pendant = v; n = 3; } t = d.replaceAll("").replaceAll("^[, ]+|[, ]+$", "");
            Fait f = t.matches("^(allume|ouvr|mets en marche|demarre).*") ? Fait.ALLUMER : t.matches("^(eteins|eteint|eteindre|ferme|arrete|coupe).*") ? Fait.ETEINDRE : t.matches("^(sonne|chante|bipe).*") ? Fait.SONNER : t.matches("^(signal|clignote|appuie|envoie un signal).*") ? Fait.SIGNAL : null; if (f == null || l.size() == 8) return null;
            apres += dans; l.add(new Pas(f, apres, pendant)); apres += pendant; }
        return new Ordre(q, l, "", l.size() > 1 ? 3 : n);
    }

    // --- ce qu'il fait ----------------------------------------------------------------------------------------------------------------------------
    static final int REGLES = 8, LIGNES = 8; private record Agent(ServerLevel l, BlockPos p, Pose pose) {} private record Rdv(long t, long n, Agent a, Fait f) {}
    /** Ceux qui ont une règle, là où le terrain est en mémoire. */ private static final Set<Agent> AGENTS = new LinkedHashSet<>(); private static final Map<Agent, Integer> VRAIS = new HashMap<>();
    private static final PriorityQueue<Rdv> RDV = new PriorityQueue<>(Comparator.comparingLong(Rdv::t).thenComparingLong(Rdv::n)); private static long numero;
    static ListTag regles(Posee x) { return x.reglage.getList("regles", Tag.TAG_STRING); }
    static void noter(CadreBE b) { if (b.getLevel() instanceof ServerLevel l) for (Posee x : b.poses()) if (de(x.pose.id()).agent && !regles(x).isEmpty()) AGENTS.add(new Agent(l, b.getBlockPos().immutable(), x.pose)); }
    /** Ce que lui dit quelqu'un, ou un autre agent (j null). Rend sa réponse. */
    static String ecouter(CadreBE b, Posee x, String texte, boolean relaye) {
        ServerLevel l = (ServerLevel) b.getLevel(); Esprit e = esprit(b, x); if (e.niveau() == 0) return "…"; String s = plat(texte); Agent a = new Agent(l, b.getBlockPos().immutable(), x.pose);
        if (s.matches("^(oublie|efface).*")) { x.reglage.remove("regles"); AGENTS.remove(a); VRAIS.remove(a); b.setChanged(); return "C'est oublié."; }
        if (s.matches("^(aide|help|que sais.tu|tu sais faire).*")) return e.niveau() == 1 ? "Allume, éteins, sonne, signal." : e.niveau() == 2 ? "Quand il fait nuit, allume. Quand quelqu'un arrive, sonne. Dis aux autres d'éteindre : « dis aux autres : éteins »." : "Allume pendant 10 s. Dans 2 min, éteins. Quand il pleut, sonne puis allume.";
        Ordre o = comprendre(texte); if (o == null) return "Je n'ai pas compris."; if (o.niveau > e.niveau()) { int m = (o.niveau == 3 ? 2048 : 1024) - e.ram(); return "Trop dur pour ma mémoire : il me manque " + (m + 511) / 512 * 512 + " Mo. Colle-moi d'autres cerveaux."; }
        if (!o.autres.isEmpty()) { if (relaye) return ""; int n = 0; for (var v : Liaison.voisins(l, b.relies(x))) for (var m : v) if (de(m.p().pose.id()).agent && m.p() != x) { n++; dire(m.p(), "< " + o.autres); dire(m.p(), ecouter(m.be(), m.p(), o.autres, true)); m.be().setChanged(); } return n == 0 ? "Je n'entends aucun autre agent." : n == 1 ? "C'est transmis à l'autre." : "C'est transmis aux " + n + " autres."; }
        if (o.quand != Quand.TOUJOURS) { ListTag r = regles(x); if (r.size() >= REGLES) return "J'ai déjà " + REGLES + " règles. Dis « oublie »."; r.add(StringTag.valueOf(texte)); x.reglage.put("regles", r); b.setChanged(); AGENTS.add(a); return "C'est retenu."; }
        lancer(a, o); return "D'accord.";
    }
    private static void lancer(Agent a, Ordre o) { long t = a.l.getServer().overworld().getGameTime(); for (Pas p : o.pas) { if (RDV.size() > 4000) return; RDV.add(new Rdv(t + 1 + 2L * p.dans, numero++, a, p.fait)); if (p.pendant > 0) RDV.add(new Rdv(t + 1 + 2L * (p.dans + p.pendant), numero++, a, p.fait == Fait.ETEINDRE ? Fait.ALLUMER : Fait.ETEINDRE)); } }
    private static CadreBE la(Agent a) { return a.l.isLoaded(a.p) && a.l.getBlockEntity(a.p) instanceof CadreBE b && b.trouver(a.pose) != null ? b : null; }
    static void tour(MinecraftServer s) {
        long t = s.overworld().getGameTime(); for (int i = 0; i < 128 && !RDV.isEmpty() && RDV.peek().t <= t; i++) { Rdv r = RDV.poll(); CadreBE b = la(r.a); if (b == null) continue; Posee x = b.trouver(r.a.pose); if (esprit(b, x).ram() == 0) continue; Vec3 v = Vec3.atCenterOf(r.a.p);
            switch (r.f) { case ALLUMER -> b.basculerVers(x, true); case ETEINDRE -> b.basculerVers(x, false); case SIGNAL -> b.impulsion(x, 40); case SONNER -> r.a.l.playSound(null, v.x, v.y, v.z, SoundEvents.NOTE_BLOCK_BELL.value(), SoundSource.BLOCKS, 1, 1); } }
        if (t % 20 != 7) return;
        for (Agent a : List.copyOf(AGENTS)) {
            CadreBE b = la(a); if (b == null || regles(b.trouver(a.pose)).isEmpty()) { AGENTS.remove(a); VRAIS.remove(a); continue; } Posee x = b.trouver(a.pose); int niveau = esprit(b, x).niveau(), i = 0, avant = VRAIS.getOrDefault(a, 0), n = 0;
            for (Tag g : regles(x)) { Ordre o = comprendre(g.getAsString()); if (o != null && o.niveau <= niveau && vrai(a, o.quand)) { n |= 1 << i; if ((avant & 1 << i) == 0) lancer(a, o); } i++; } VRAIS.put(a, n);
        }
    }
    private static boolean vrai(Agent a, Quand q) { long h = a.l.getDayTime() % 24000; boolean nuit = h >= 13000 && h < 23000; return switch (q) { case NUIT -> nuit; case JOUR -> !nuit; case PLUIE -> a.l.isRaining(); case ARRIVE -> !a.l.getPlayers(j -> !j.isSpectator() && j.distanceToSqr(Vec3.atCenterOf(a.p)) < 16).isEmpty(); case TOUJOURS -> false; }; }
    private static void dire(Posee x, String m) { if (m.isEmpty()) return; ListTag l = x.reglage.getList("dit", Tag.TAG_STRING); l.add(StringTag.valueOf(m)); while (l.size() > LIGNES) l.remove(0); x.reglage.put("dit", l); }

    // --- l'écran ----------------------------------------------------------------------------------------------------------------------------------
    /** agent faux : un cerveau ou un NPU seul, on ne lui parle pas. nouveau : la dernière ligne vient de tomber, elle s'écrit mot à mot. */
    public record CerveauVu(BlockPos pos, Pose pose, String nom, boolean agent, boolean nouveau, int bions, int ram, String modele, int mots, int regles, List<String> dit) implements CustomPacketPayload {
        static final Type<CerveauVu> T = new Type<>(Registre.id("cerveau"));
        static final StreamCodec<RegistryFriendlyByteBuf, CerveauVu> C = StreamCodec.of((b, v) -> { b.writeBlockPos(v.pos); Pose.C.encode(b, v.pose); b.writeUtf(v.nom); b.writeBoolean(v.agent); b.writeBoolean(v.nouveau); b.writeVarInt(v.bions); b.writeVarInt(v.ram); b.writeUtf(v.modele); b.writeVarInt(v.mots); b.writeVarInt(v.regles); b.writeCollection(v.dit, (c, s) -> c.writeUtf(s)); },
            b -> new CerveauVu(b.readBlockPos(), Pose.C.decode(b), b.readUtf(), b.readBoolean(), b.readBoolean(), b.readVarInt(), b.readVarInt(), b.readUtf(), b.readVarInt(), b.readVarInt(), b.readList(c -> c.readUtf())));
        @Override public Type<CerveauVu> type() { return T; }
    }
    public record CerveauGeste(BlockPos pos, Pose pose, String texte) implements CustomPacketPayload {
        static final Type<CerveauGeste> T = new Type<>(Registre.id("cerveau_geste"));
        static final StreamCodec<RegistryFriendlyByteBuf, CerveauGeste> C = StreamCodec.of((b, v) -> { b.writeBlockPos(v.pos); Pose.C.encode(b, v.pose); b.writeUtf(v.texte, 120); }, b -> new CerveauGeste(b.readBlockPos(), Pose.C.decode(b), b.readUtf(120)));
        @Override public Type<CerveauGeste> type() { return T; }
    }
    static void brancher(net.neoforged.neoforge.network.registration.PayloadRegistrar r) { r.playToClient(CerveauVu.T, CerveauVu.C, (p, c) -> nexus.client.Pensee.vu(p)); r.playToServer(CerveauGeste.T, CerveauGeste.C, (p, c) -> geste((ServerPlayer) c.player(), p)); }
    private static void geste(ServerPlayer j, CerveauGeste g) {
        var l = j.serverLevel(); if (!l.isLoaded(g.pos) || !j.canInteractWithBlock(g.pos, 2) || !(l.getBlockEntity(g.pos) instanceof CadreBE b) || !(b.trouver(g.pose) instanceof Posee x) || !de(x.pose.id()).agent) return; String s = g.texte.strip(); if (s.isEmpty() || !j.mayBuild() || !l.mayInteract(j, g.pos) || Deplacement.verrou(l, g.pos)) return;
        dire(x, "> " + s); dire(x, ecouter(b, x, s, false)); b.setChanged(); Progres.fait(j, "parler"); montrer(j, b, x, true);
    }
    static void ouvrir(ServerPlayer j, CadreBE b, Posee x) { montrer(j, b, x, false); }
    private static void montrer(ServerPlayer j, CadreBE b, Posee x, boolean nouveau) { if (j.connection.hasChannel(CerveauVu.T)) PacketDistributor.sendToPlayer(j, voir(b, x, nouveau)); }
    static CerveauVu voir(CadreBE b, Posee x, boolean nouveau) { Esprit e = esprit(b, x); return new CerveauVu(b.getBlockPos(), x.pose, x.pose.bion().nom(), de(x.pose.id()).agent, nouveau, e.bions, e.ram, e.modele(), e.mots(), regles(x).size(), x.reglage.getList("dit", Tag.TAG_STRING).stream().map(Tag::getAsString).toList()); }
    private Cerveau() {}
}
