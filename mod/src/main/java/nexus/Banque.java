package nexus;

import java.util.*;
import net.minecraft.core.*;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.*;
import net.minecraft.resources.*;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.saveddata.SavedData;

/** Les crédits de chacun et les commandes en route. Tout vit dans la sauvegarde du monde. */
public class Banque extends SavedData {
    public static final long DEPART = 500, VENTES_PAR_JOUR = 1000;
    public record Commande(UUID id, UUID a, ResourceKey<Level> monde, BlockPos ou, long prete, Map<String, Integer> panier) {}
    private static final class Compte { long solde = DEPART, jour = -1, venduAujourdhui; }
    private final Map<UUID, Compte> comptes = new HashMap<>();
    public final List<Commande> commandes = new ArrayList<>();

    public static Banque de(MinecraftServer s) { return s.overworld().getDataStorage().computeIfAbsent(new Factory<>(Banque::new, Banque::lire), "nexus_banque"); }
    private Compte compte(UUID u) { return comptes.computeIfAbsent(u, k -> new Compte()); }
    /** Il s'en est déjà servi : il a acheté, vendu ou gagné quelque chose. */
    boolean servi(UUID u) { Compte c = comptes.get(u); return c != null && (c.solde != DEPART || c.venduAujourdhui > 0); }
    public long solde(UUID u) { return compte(u).solde; }
    public boolean prendre(UUID u, long n) { Compte c = compte(u); if (n < 0 || c.solde < n) return false; c.solde -= n; setDirty(); return true; }
    public void donner(UUID u, long n) { if (n <= 0) return; Compte c = compte(u); c.solde = Math.min(Long.MAX_VALUE / 4, c.solde + n); setDirty(); }
    public boolean payer(UUID de, UUID a, long n) { if (n <= 0 || de.equals(a) || !prendre(de, n)) return false; donner(a, n); return true; }
    /** Ce que le magasin peut encore lui racheter aujourd'hui : les fermes automatiques ne font pas exploser les prix. */
    public long resteAVendre(UUID u, long jour) { Compte c = compte(u); return VENTES_PAR_JOUR - (c.jour == jour ? c.venduAujourdhui : 0); }
    public void vendu(UUID u, long jour, long n) { Compte c = compte(u); if (c.jour != jour) { c.jour = jour; c.venduAujourdhui = 0; } c.venduAujourdhui += n; donner(u, n); }

    @Override public CompoundTag save(CompoundTag t, HolderLookup.Provider r) {
        ListTag l = new ListTag();
        comptes.forEach((u, c) -> { CompoundTag x = new CompoundTag(); x.putUUID("u", u); x.putLong("s", c.solde); x.putLong("j", c.jour); x.putLong("v", c.venduAujourdhui); l.add(x); });
        t.put("comptes", l);
        ListTag k = new ListTag();
        for (Commande c : commandes) {
            CompoundTag x = new CompoundTag(), p = new CompoundTag();
            c.panier.forEach(p::putInt);
            x.putUUID("id", c.id); x.putUUID("a", c.a); x.putString("monde", c.monde.location().toString()); x.putLong("ou", c.ou.asLong()); x.putLong("prete", c.prete); x.put("panier", p);
            k.add(x);
        }
        t.put("commandes", k);
        return t;
    }
    private static Banque lire(CompoundTag t, HolderLookup.Provider r) {
        Banque b = new Banque();
        for (Tag g : t.getList("comptes", Tag.TAG_COMPOUND)) { CompoundTag x = (CompoundTag) g; Compte c = new Compte(); c.solde = x.getLong("s"); c.jour = x.getLong("j"); c.venduAujourdhui = x.getLong("v"); b.comptes.put(x.getUUID("u"), c); }
        for (Tag g : t.getList("commandes", Tag.TAG_COMPOUND)) {
            CompoundTag x = (CompoundTag) g, p = x.getCompound("panier"); Map<String, Integer> m = new LinkedHashMap<>();
            for (String i : p.getAllKeys()) m.put(i, p.getInt(i));
            b.commandes.add(new Commande(x.getUUID("id"), x.getUUID("a"), ResourceKey.create(Registries.DIMENSION, ResourceLocation.parse(x.getString("monde"))), BlockPos.of(x.getLong("ou")), x.getLong("prete"), m));
        }
        return b;
    }
}
