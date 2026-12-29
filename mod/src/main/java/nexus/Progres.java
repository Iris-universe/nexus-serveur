package nexus;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.Optional;
import net.minecraft.advancements.critereon.*;
import net.minecraft.server.level.ServerPlayer;

/**
 * Les gestes du mod, pour les progrès du jeu (touche L) : `{"trigger": "nexus:fait", "conditions": {"quoi": "aimanter"}}`.
 * Un univers écrit les siens dans son datapack (`data/ID/advancement/`), sans toucher au mod.
 */
public final class Progres extends SimpleCriterionTrigger<Progres.Fait> {
    public record Fait(Optional<ContextAwarePredicate> player, String quoi) implements SimpleInstance {
        static final Codec<Fait> CODEC = RecordCodecBuilder.create(i -> i.group(EntityPredicate.ADVANCEMENT_CODEC.optionalFieldOf("player").forGetter(Fait::player), Codec.STRING.fieldOf("quoi").forGetter(Fait::quoi)).apply(i, Fait::new));
    }
    @Override public Codec<Fait> codec() { return Fait.CODEC; }
    static void fait(ServerPlayer j, String quoi) { if (j.connection == null) return; Contrats.geste(j, quoi); Registre.PROGRES.get().trigger(j, f -> f.quoi.equals(quoi)); }
}
