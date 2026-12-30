package nexus;

import com.google.gson.*;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.*;
import net.minecraft.core.Holder;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.*;
import net.minecraft.world.phys.Vec3;

/** Un buzzer qui parle : des nombres et quelques mots, enregistrés (outils/voix-buzzer.py), dits l'un après l'autre là où il est. */
final class Paroles {
    /** Ce qu'il sait dire, et combien de tours ça dure. */ private static final Map<String, Integer> DUREES = new HashMap<>();
    static { try (var r = new InputStreamReader(Objects.requireNonNull(Paroles.class.getResourceAsStream("/voix.json")), StandardCharsets.UTF_8)) { JsonParser.parseReader(r).getAsJsonObject().entrySet().forEach(e -> DUREES.put(e.getKey(), e.getValue().getAsInt())); } catch (Exception e) { throw new IllegalStateException("voix.json illisible", e); } }
    /** Le nombre d'abord, puis les mots à choisir. */
    static final List<String> CHOIX = List.of("nombre", "bonjour", "attention", "ouvert", "ferme", "pret", "fini", "quelquun", "merci", "alerte", "pause"), NOMS = List.of("le nombre", "bonjour", "attention", "ouvert", "fermé", "prêt", "terminé", "il y a quelqu'un", "merci", "alerte", "pause");
    private record Phrase(ServerLevel l, Vec3 v, Deque<String> reste, long[] t) {}
    private static final Map<Posee, Phrase> EN_COURS = new IdentityHashMap<>();
    static void vider() { EN_COURS.clear(); }
    /** 2345 : deux, mille, trois, cent, quarante-cinq. */
    static List<String> nombre(int n) { List<String> l = new ArrayList<>(); if (n < 0) { l.add("moins"); n = -n; } n = Math.min(n, 99_999); int m = n / 1000, c = n % 1000 / 100, u = n % 100; if (m > 1) l.add("" + m); if (m > 0) l.add("mille"); if (c > 1) l.add("" + c); if (c > 0) l.add("cent"); if (u > 0 || l.isEmpty() || l.equals(List.of("moins"))) l.add("" + u); return l; }
    /** Il finit sa phrase avant d'en commencer une autre. */
    static boolean dire(CadreBE b, Posee x, List<String> mots) { if (EN_COURS.containsKey(x) || !(b.getLevel() instanceof ServerLevel l)) return false; Epreuve.entendu(l, Vec3.atCenterOf(b.getBlockPos())); EN_COURS.put(x, new Phrase(l, Capteurs.milieu(b.getBlockPos(), x), new ArrayDeque<>(mots), new long[]{l.getGameTime()})); return true; }
    static void tour() { if (EN_COURS.isEmpty()) return; for (var i = EN_COURS.values().iterator(); i.hasNext(); ) { Phrase p = i.next(); long t = p.l.getGameTime(); if (p.t[0] > t) continue; String m = p.reste.poll(); if (m == null) { i.remove(); continue; } p.t[0] = t + DUREES.getOrDefault(m, 10); p.l.playSeededSound(null, p.v.x, p.v.y, p.v.z, Holder.direct(SoundEvent.createFixedRangeEvent(Registre.id("voix." + m), 16)), SoundSource.BLOCKS, 1, 1, 0); } }
    private Paroles() {}
}
