package nexus.pions;

import java.util.*;
import net.minecraft.core.Registry;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.level.block.Block;
import net.minecraft.core.particles.ParticleType;

/** Les pions d'un univers : ses noms à lui → ce que ce jeu en a fait. Deux univers peuvent donner le même nom à deux choses : chacun garde la sienne. */
public final class Lot {
    public final String cle; final Map<Registry<?>, Map<ResourceLocation, Object>> noms = new IdentityHashMap<>(); /** Ceux qui ont dû changer de nom ici : pion → son nom là-bas. */ public final Map<Object, ResourceLocation> vraiNom = new IdentityHashMap<>();
    public final List<Block> blocs = new ArrayList<>(); public final List<net.minecraft.world.item.Item> objets = new ArrayList<>(); public final List<EntityType<?>> creatures = new ArrayList<>(); public final List<MenuType<?>> menus = new ArrayList<>(); public final List<ParticleType<?>> particules = new ArrayList<>(); public final List<Pions.FluidePion> fluides = new ArrayList<>();
    public final List<ResourceLocation> piles = new ArrayList<>(); public final Map<String, Integer> compte = new LinkedHashMap<>(); public byte[] rendu = {}; public Regles regles = Regles.VIDE;
    Lot(String c) { cle = c; }
    /** Ce que ce nom veut dire dans cet univers. */
    @SuppressWarnings("unchecked") public <T> T get(Registry<T> r, ResourceLocation k) { var m = noms.get(r); Object v = m == null ? null : m.get(k); return v != null ? (T) v : r.containsKey(k) ? r.get(k) : null; }
    /** Ceux qu'on a faits, par leur nom de là-bas. */
    public Map<ResourceLocation, Object> liste(Registry<?> r) { return noms.getOrDefault(r, Map.of()); }
}
