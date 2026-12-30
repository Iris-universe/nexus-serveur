package nexus;

import java.util.*;
import net.minecraft.core.*;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.*;
import net.minecraft.resources.*;
import net.minecraft.server.level.*;
import net.minecraft.sounds.*;
import net.minecraft.world.item.*;

/**
 * La musique d'une machine : un lecteur garde une file de disques, les haut-parleurs clipsés avec lui la jouent.
 * Une pièce devient lecteur avec `"son": {"lecteur": true}`, haut-parleur avec `"son": {"portee": 16}` (en blocs).
 * Le serveur ne garde que la file, le rang du morceau et l'heure où il a commencé : la suite se calcule, rien ne tourne. Le jeu de chacun joue le bon morceau au bon endroit (client/Sons).
 * Un disque tendu est copié, il reste dans la main : la file ne contient que des noms, donc aucun objet ne peut se perdre ni se doubler.
 */
public final class Son {
    /** La file, le rang en cours, l'heure de son début (absent : en pause), les tours déjà joués pendant la pause, le volume, et le dernier signal reçu. */
    public static final String FILE = "mu", RANG = "mr", DEBUT = "md", PAUSE = "me", VOLUME = "vo", TENU = "sgt", COUP = "sgc"; public static final int MAX = 16;
    /** Ce que dit le fichier d'une pièce : -1 un lecteur, sinon la portée d'un haut-parleur ; 0 : ni l'un ni l'autre. */
    static int lire(com.google.gson.JsonObject o) { if (!o.has("son")) return 0; var s = o.getAsJsonObject("son"); if (s.has("lecteur") && s.get("lecteur").getAsBoolean()) return -1; int p = (int) Univers.nombre(s, "portee", 16, 128); if (p < 4) throw new IllegalStateException("son : portee de 4 à 128"); return p; }
    public static boolean lecteur(Pose p) { return p.bion() != null && p.bion().son() < 0; } public static int portee(Pose p) { return p.bion() == null ? 0 : Math.max(0, p.bion().son()); }
    public static List<String> file(CompoundTag r) { List<String> l = new ArrayList<>(); for (Tag t : r.getList(FILE, Tag.TAG_STRING)) l.add(t.getAsString()); return l; }
    public static boolean joue(CompoundTag r) { return r.contains(DEBUT); }
    public static int volume(CompoundTag r) { return r.contains(VOLUME) ? Math.clamp(r.getInt(VOLUME), 0, 100) : 70; }
    public static JukeboxSong morceau(RegistryAccess a, String id) { var k = ResourceLocation.tryParse(id); return k == null ? null : a.registryOrThrow(Registries.JUKEBOX_SONG).get(k); }
    private static long duree(RegistryAccess a, String id) { var s = morceau(a, id); return s == null ? 0 : s.lengthInTicks() + 20; }

    /** Où en est la lecture : quel morceau, commencé à quelle heure du monde. */
    public record Cours(int rang, String id, long debut) {}
    /** null : rien ne joue. La file tourne en boucle. */
    public static Cours cours(CompoundTag r, RegistryAccess a, long t) {
        List<String> l = file(r); if (!joue(r) || l.isEmpty()) return null; long total = 0; for (String s : l) total += duree(a, s); if (total == 0) return null;
        int i = Math.floorMod(r.getInt(RANG), l.size()); long d = r.getLong(DEBUT); if (t > d) d += (t - d) / total * total;
        for (int k = 0; k <= l.size(); k++) { long n = duree(a, l.get(i)); if (t - d < n) return new Cours(i, l.get(i), d); d += n; i = (i + 1) % l.size(); } return null;
    }

    // --- commander -------------------------------------------------------------------------------------------------------------------
    /** Lire ou mettre en pause, là où il en était. */
    static void jouer(CompoundTag r, RegistryAccess a, long t, boolean oui) {
        if (oui == joue(r) || oui && file(r).isEmpty()) return; if (oui) { r.putLong(DEBUT, t - r.getInt(PAUSE)); r.remove(PAUSE); return; }
        Cours c = cours(r, a, t); if (c != null) { r.putInt(RANG, c.rang); r.putInt(PAUSE, (int) Math.max(0, t - c.debut)); } r.remove(DEBUT);
    }
    private static void aller(CompoundTag r, int rang, long t) { r.putInt(RANG, Math.floorMod(rang, Math.max(1, file(r).size()))); r.remove(PAUSE); r.putLong(DEBUT, t); }
    /** quoi : 0 lire ou pause, 1 d'un morceau (n : +1, -1), 2 ce morceau, 3 l'enlever, 4 le volume. */
    static boolean agir(CompoundTag r, RegistryAccess a, long t, int quoi, int n) {
        List<String> l = file(r); if (l.isEmpty() && quoi != 4) return false; Cours c = cours(r, a, t); int ici = c != null ? c.rang : Math.floorMod(r.getInt(RANG), Math.max(1, l.size()));
        switch (quoi) {
            case 0 -> jouer(r, a, t, !joue(r)); case 1 -> aller(r, ici + (n < 0 ? -1 : 1), t); case 2 -> { if (n < 0 || n >= l.size()) return false; aller(r, n, t); }
            case 3 -> { if (n < 0 || n >= l.size()) return false; if (c != null) { r.putInt(RANG, c.rang); r.putLong(DEBUT, c.debut); } ListTag f = r.getList(FILE, Tag.TAG_STRING); f.remove(n); r.put(FILE, f); if (f.isEmpty()) { r.remove(DEBUT); r.remove(PAUSE); r.remove(RANG); } else if (n < ici) r.putInt(RANG, ici - 1); else if (n == ici) { boolean j = joue(r); aller(r, ici, t); if (!j) r.remove(DEBUT); } }
            case 4 -> r.putInt(VOLUME, Math.clamp(n, 0, 100)); default -> { return false; }
        }
        return true;
    }
    /** Le morceau d'un disque ; null : ce n'en est pas un. */
    static String disque(ItemStack m) { var d = m.get(DataComponents.JUKEBOX_PLAYABLE); return d == null ? null : d.song().key().location().toString(); }
    /** Un disque tendu : son morceau s'ajoute à la file. Déjà dedans : c'est lui qui joue. */
    static boolean copier(CadreBE b, Posee p, ItemStack m) {
        String id = disque(m); if (id == null || !(b.getLevel() instanceof ServerLevel l) || morceau(l.registryAccess(), id) == null) return false; CompoundTag r = p.reglage; List<String> f = file(r); long t = l.getGameTime(); int i = f.indexOf(id);
        if (i < 0) { if (f.size() >= MAX) return false; Cours c = cours(r, l.registryAccess(), t); if (c != null) { r.putInt(RANG, c.rang); r.putLong(DEBUT, c.debut); } ListTag n = r.getList(FILE, Tag.TAG_STRING); n.add(StringTag.valueOf(id)); r.put(FILE, n); if (n.size() == 1) aller(r, 0, t); } else aller(r, i, t);
        b.rafraichir(); return true;
    }
    static boolean recevoir(ServerPlayer j, Reseau.Sonner a) {
        var l = j.serverLevel(); if (!j.mayBuild() || j.isSpectator() || !l.isLoaded(a.pos()) || !j.canInteractWithBlock(a.pos(), 2) || !l.mayInteract(j, a.pos()) || !(l.getBlockEntity(a.pos()) instanceof CadreBE b)) return false;
        Posee p = b.trouver(a.pose()); if (p == null || !lecteur(p.pose) || Serrure.tient(j, b, p) || !agir(p.reglage, l.registryAccess(), l.getGameTime(), a.quoi(), a.n())) return false; b.rafraichir(); return true;
    }
    /** Un signal qui passe : lecture ou pause. Un interrupteur tenu : il joue tant qu'il est allumé. */
    static void signal(CadreBE b, Posee p, long t) {
        if (!(b.getLevel() instanceof ServerLevel l)) return; CompoundTag r = p.reglage; if (joue(r)) Epreuve.entendu(l, net.minecraft.world.phys.Vec3.atCenterOf(b.getBlockPos())); boolean coup = p.jusqua > t; if (p.bascule != r.getBoolean(TENU)) { r.putBoolean(TENU, p.bascule); jouer(r, l.registryAccess(), t, p.bascule); }
        if (coup != r.getBoolean(COUP)) { r.putBoolean(COUP, coup); if (coup) jouer(r, l.registryAccess(), t, !joue(r)); } p.on = joue(r); if (p.on) Epreuve.entendu(l, net.minecraft.world.phys.Vec3.atCenterOf(b.getBlockPos()));
    }
    private Son() {}
}
