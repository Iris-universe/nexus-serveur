package nexus.pions.client;

import java.util.*;
import net.minecraft.core.*;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.*;
import net.minecraft.tags.*;
import nexus.pions.Greffon;

/** « Se grimpe », « se casse à la pioche »… : les étiquettes que l'univers donne à ses propres choses, posées sur ses pions seulement. */
public final class Etiquettes {
    public static void poser(Map<ResourceKey<? extends Registry<?>>, TagNetworkSerialization.NetworkPayload> m) { if (Greffon.presents()) m.forEach((k, p) -> { if (BuiltInRegistries.REGISTRY.get(k.location()) instanceof Registry<?> r) une(r, p); }); }
    private static <T> void une(Registry<T> r, TagNetworkSerialization.NetworkPayload p) {
        Map<T, List<TagKey<T>>> l = new IdentityHashMap<>(); p.tags.forEach((k, ids) -> { TagKey<T> t = TagKey.create(r.key(), k); ids.forEach((int i) -> { T v = r.byId(i); if (v != null && Greffon.pion(v)) l.computeIfAbsent(v, x -> new ArrayList<>()).add(t); }); }); l.forEach((v, t) -> { if (r.wrapAsHolder(v) instanceof Holder.Reference<T> h) h.bindTags(t); });
    }
    private Etiquettes() {}
}
