package nexus;

import java.util.*;
import net.minecraft.core.*;
import net.minecraft.core.registries.*;
import net.minecraft.nbt.*;
import net.minecraft.resources.*;
import net.minecraft.server.level.*;
import net.minecraft.sounds.*;
import net.minecraft.util.Mth;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.entity.JukeboxBlockEntity;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.event.PlayLevelSoundEvent;

/**
 * Ce qu'on entend autour d'une arrivée, raconté à l'univers d'en face (docs/PORTES.md). Rien n'est enregistré ni compressé : des noms de sons, des places, des heures ; le jeu du joueur a les sons.
 * L'autre côté demande deux fois par seconde, seulement quand quelqu'un est près de sa porte, et rejoue tout dans son décor (Miroir), avec le même rythme, un peu plus tard.
 */
public final class Bruits {
    /** Jusqu'où on tend l'oreille autour de l'arrivée ; au plus tant de sons gardés ; tant de temps sans demande avant de fermer le micro. */
    static final int RAYON = 24, GARDES = 48, OUBLI = 5000, MICROS = 16;
    record Bruit(long n, long quand, String id, int source, float x, float y, float z, float force, float ton) {}
    private static final class Micro { final ServerLevel l; final Vec3 c; long vu, n; final ArrayDeque<Bruit> file = new ArrayDeque<>(); Micro(ServerLevel l, Vec3 c) { this.l = l; this.c = c; } }
    private static final Map<String, Micro> OUVERTS = new HashMap<>(); private static final Set<SoundSource> NON = EnumSet.of(SoundSource.MASTER, SoundSource.MUSIC, SoundSource.VOICE);
    static void vider() { OUVERTS.clear(); }
    static void brancher(IEventBus jeu) {
        jeu.addListener((PlayLevelSoundEvent.AtPosition e) -> { if (e.getLevel() instanceof ServerLevel l && !e.isCanceled() && e.getSound() != null) noter(l, e.getPosition(), e.getSound().value(), e.getSource(), e.getNewVolume(), e.getNewPitch()); });
        jeu.addListener((PlayLevelSoundEvent.AtEntity e) -> { if (e.getLevel() instanceof ServerLevel l && !e.isCanceled() && e.getSound() != null) noter(l, e.getEntity().position(), e.getSound().value(), e.getSource(), e.getNewVolume(), e.getNewPitch()); });
    }
    /** mixin/EvenementsMixin : un bloc cassé n'est pas un son pour le serveur, seulement pour le jeu. */
    public static void casse(ServerLevel l, BlockPos p, int etat) { if (OUVERTS.isEmpty()) return; var b = net.minecraft.world.level.block.Block.stateById(etat); if (b.isAir()) return; var s = b.getSoundType(l, p, null); noter(l, p.getCenter(), s.getBreakSound(), SoundSource.BLOCKS, (s.getVolume() + 1) / 2, s.getPitch() * .8f); }
    static void noter(ServerLevel l, Vec3 p, SoundEvent s, SoundSource q, float v, float ton) {
        if (OUVERTS.isEmpty() || NON.contains(q) || v <= 0) return; String id = s.getLocation().toString(); if (id.contains("respawn_anchor")) return;   // la porte elle-même : elle sonne déjà des deux côtés
        for (Micro m : OUVERTS.values()) if (m.l == l && m.c.distanceToSqr(p) < RAYON * RAYON) { if (m.file.size() >= GARDES) m.file.removeFirst(); m.file.add(new Bruit(++m.n, System.currentTimeMillis(), id, q.ordinal(), (float) (p.x - m.c.x), (float) (p.y - m.c.y), (float) (p.z - m.c.z), Math.min(v, 4), ton)); }
    }

    // --- chez l'autre : répondre ---------------------------------------------------------------------------------------------------
    /** Ce qui a sonné depuis le numéro `depuis`, les morceaux en cours, et s'il pleut. Fil du serveur. */
    static CompoundTag dire(ServerLevel l, Adresse a, long depuis) {
        long t = System.currentTimeMillis(); OUVERTS.values().removeIf(m -> t - m.vu > OUBLI); Vec3 c = Porte.arrivee(l, a); String k = a.dimension() + "|" + BlockPos.containing(c); Micro m = OUVERTS.get(k); if (m == null) { if (OUVERTS.size() >= MICROS) return null; OUVERTS.put(k, m = new Micro(l, c)); } m.vu = t;
        CompoundTag o = new CompoundTag(); o.putLong("n", m.n); ListTag b = new ListTag(); if (depuis >= 0 && depuis <= m.n) for (Bruit x : m.file) if (x.n > depuis) { CompoundTag q = new CompoundTag(); q.putString("i", x.id); q.putByte("s", (byte) x.source); q.putFloat("x", x.x); q.putFloat("y", x.y); q.putFloat("z", x.z); q.putFloat("v", x.force); q.putFloat("t", x.ton); q.putInt("a", (int) (t - x.quand)); b.add(q); }
        o.put("bruits", b); BlockPos p = BlockPos.containing(c); o.putBoolean("pluie", l.isRaining() && l.getBiome(p).value().getPrecipitationAt(p) == Biome.Precipitation.RAIN);
        ListTag airs = new ListTag(); for (Air x : airs(l, c)) airs.add(x.ecrire()); o.put("airs", airs); return o;
    }
    /** Un morceau qui joue : où, jusqu'où, à quel volume, commencé il y a combien de tours. */
    record Air(String id, float x, float y, float z, int portee, float force, int depuis) {
        CompoundTag ecrire() { CompoundTag t = new CompoundTag(); t.putString("i", id); t.putFloat("x", x); t.putFloat("y", y); t.putFloat("z", z); t.putInt("p", portee); t.putFloat("v", force); t.putInt("d", depuis); return t; }
        static Air lire(CompoundTag t) { return new Air(t.getString("i"), t.getFloat("x"), t.getFloat("y"), t.getFloat("z"), Math.clamp(t.getInt("p"), 1, 64), Mth.clamp(t.getFloat("v"), 0, 1), Math.max(0, t.getInt("d"))); }
        boolean bon() { return ResourceLocation.tryParse(id) != null && Float.isFinite(x) && Float.isFinite(y) && Float.isFinite(z) && Math.abs(x) < 64 && Math.abs(y) < 64 && Math.abs(z) < 64 && Float.isFinite(force); }
    }
    private static List<Air> airs(ServerLevel l, Vec3 c) {
        List<Air> r = new ArrayList<>(); int x0 = Mth.floor(c.x - RAYON) >> 4, x1 = Mth.floor(c.x + RAYON) >> 4, z0 = Mth.floor(c.z - RAYON) >> 4, z1 = Mth.floor(c.z + RAYON) >> 4; long t = l.getGameTime();
        for (int x = x0; x <= x1; x++) for (int z = z0; z <= z1; z++) { var k = l.getChunkSource().getChunkNow(x, z); if (k != null) for (var b : k.getBlockEntities().values()) { if (r.size() >= 4) return r; Vec3 p = b.getBlockPos().getCenter(); if (p.distanceToSqr(c) > RAYON * RAYON) continue;
            if (b instanceof JukeboxBlockEntity j && j.getSongPlayer().isPlaying() && j.getSongPlayer().getSong() != null) { var id = l.registryAccess().registryOrThrow(Registries.JUKEBOX_SONG).getKey(j.getSongPlayer().getSong()); if (id != null) r.add(air(id.toString(), p, c, 48, 1, (int) j.getSongPlayer().getTicksSinceSongStarted())); }
            else if (b instanceof CadreBE q) for (Posee s : q.poses()) if (Son.lecteur(s.pose)) { var u = Son.cours(s.reglage, l.registryAccess(), t); if (u == null) continue; Vec3 ou = null; double mieux = 0; int portee = 0; for (var n : q.relies(s)) { int g = Son.portee(n.p().pose); if (g == 0) continue; Vec3 w = n.p().pose.boite().getCenter().add(Vec3.atLowerCornerOf(n.be().getBlockPos())); double f = Son.volume(s.reglage) / 100. * Affiche.part(n.p().reglage) / 100; if (f * Math.max(.01, 1 - w.distanceTo(c) / g) > mieux * Math.max(.01, 1 - (ou == null ? 0 : ou.distanceTo(c)) / Math.max(1, portee))) { mieux = f; ou = w; portee = g; } } if (ou != null) r.add(air(u.id(), ou, c, portee, (float) mieux, (int) (t - u.debut()))); }
        } }
        return r;
    }
    private static Air air(String id, Vec3 p, Vec3 c, int portee, float v, int d) { return new Air(id, (float) (p.x - c.x), (float) (p.y - c.y), (float) (p.z - c.z), portee, v, d); }

    // --- ici : rejouer dans le décor -------------------------------------------------------------------------------------------------
    /** Une porte qui écoute. */
    static final class Oreille {
        /** Demander, et le retard constant qui rend leur rythme aux sons. */ private static final int SOUVENT = 10, RETARD = 650;
        private record Prevu(long quand, CompoundTag b) {}
        private final Adresse vers; private final ArrayDeque<Prevu> file = new ArrayDeque<>(); private long n = -1, demande = -99, sourd; private boolean attend, pluie; private List<Air> airs = List.of(); private long dit;
        Oreille(Adresse a) { vers = a; }
        /** Un tour ; `quelquun` : un joueur est à portée de la porte. */
        void tour(ServerLevel l, Vec3 arrivee, List<ServerPlayer> quelquun) {
            long t = System.currentTimeMillis(); int k = l.getServer().getTickCount(); if (quelquun.isEmpty()) { file.clear(); n = -1; pluie = false; airs = List.of(); return; }
            if (!attend && t > sourd && k - demande >= SOUVENT) { demande = k; attend = true; Voisins.ecouter(vers, n, r -> { attend = false; if (r == null) { sourd = System.currentTimeMillis() + 10_000; airs = List.of(); pluie = false; } else recevoir(r); }); }
            while (!file.isEmpty() && file.getFirst().quand <= t) jouer(l, arrivee, file.removeFirst().b);
            if (pluie && k % 5 == 0) { var h = l.random; int x = Mth.floor(arrivee.x) + h.nextInt(17) - 8, z = Mth.floor(arrivee.z) + h.nextInt(17) - 8, y = l.getHeight(Heightmap.Types.MOTION_BLOCKING, x, z); if (Math.abs(y - arrivee.y) < 10) l.playSound(null, x + .5, y, z + .5, SoundEvents.WEATHER_RAIN, SoundSource.WEATHER, .25f, 1); }
            if (k - dit >= 20) { dit = k; var p = new Reseau.Airs(Acces.nom(l), Miroir.placeDe(arrivee), airs.stream().map(a -> new Reseau.AirVu(a.id, arrivee.x + a.x, arrivee.y + a.y, arrivee.z + a.z, a.portee, a.force, a.depuis + (int) ((t - recu) / 50))).toList()); for (ServerPlayer j : quelquun) if (j.connection.hasChannel(Reseau.Airs.T)) net.neoforged.neoforge.network.PacketDistributor.sendToPlayer(j, p); }
        }
        private long recu;
        private void recevoir(CompoundTag r) {
            long t = recu = System.currentTimeMillis(); boolean premier = n < 0; n = r.getLong("n"); pluie = r.getBoolean("pluie"); ListTag l = r.getList("bruits", Tag.TAG_COMPOUND); if (!premier) for (int i = 0; i < Math.min(l.size(), GARDES) && file.size() < GARDES * 2; i++) { CompoundTag b = l.getCompound(i); file.add(new Prevu(t + Math.max(0, RETARD - Math.max(0, b.getInt("a"))), b)); }
            List<Air> a = new ArrayList<>(); for (Tag x : r.getList("airs", Tag.TAG_COMPOUND)) { Air q = Air.lire((CompoundTag) x); if (q.bon() && a.size() < 4) a.add(q); } airs = a;
        }
        /** Vérifié comme tout ce qui vient d'ailleurs : un son connu ou un nom propre, une place proche, une force bornée. */
        private static void jouer(ServerLevel l, Vec3 c, CompoundTag b) {
            var id = ResourceLocation.tryParse(b.getString("i")); float x = b.getFloat("x"), y = b.getFloat("y"), z = b.getFloat("z"), v = b.getFloat("v"), t = b.getFloat("t"); int s = b.getByte("s"); if (id == null || s < 0 || s >= SoundSource.values().length || NON.contains(SoundSource.values()[s]) || !(x * x + y * y + z * z <= RAYON * RAYON * 1.1) || !(v > 0) || !Float.isFinite(t)) return;
            Holder<SoundEvent> h = BuiltInRegistries.SOUND_EVENT.getHolder(ResourceKey.create(Registries.SOUND_EVENT, id)).<Holder<SoundEvent>>map(q -> q).orElseGet(() -> Holder.direct(SoundEvent.createVariableRangeEvent(id))); l.playSeededSound(null, c.x + x, c.y + y, c.z + z, h, SoundSource.values()[s], Math.min(v, 4), Mth.clamp(t, .5f, 2), l.random.nextLong());
        }
        void taire(ServerLevel l, Vec3 arrivee) { file.clear(); if (l != null && !airs.isEmpty()) { airs = List.of(); var p = new Reseau.Airs(Acces.nom(l), Miroir.placeDe(arrivee), List.of()); for (ServerPlayer j : l.getServer().getPlayerList().getPlayers()) if (j.connection.hasChannel(Reseau.Airs.T)) net.neoforged.neoforge.network.PacketDistributor.sendToPlayer(j, p); } }
    }
    private Bruits() {}
}
