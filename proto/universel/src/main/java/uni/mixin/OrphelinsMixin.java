package uni.mixin;
import java.util.Map;
import net.minecraft.core.*;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;
/** Une fiche refusée en route laisse des blocs créés mais jamais inscrits : sans ménage, l'entrée suivante échouerait. */
@Mixin(MappedRegistry.class)
public interface OrphelinsMixin { @Accessor("unregisteredIntrusiveHolders") Map<?, ?> uni$orphelins(); }
