package nexus.mixin;

import java.util.*;
import org.objectweb.asm.*;
import org.objectweb.asm.tree.*;
import org.spongepowered.asm.mixin.extensibility.*;

/**
 * Une retouche que Mixin ne sait pas faire : dans le code qu'un autre mod a greffé.
 * Immersive Portals note dans chaque déplacement la dimension du joueur de ce jeu, même quand c'est le monde solo qui le lit sur un fil du réseau (juste après, il y met celle du message).
 * Pendant qu'on construit l'autre monde, ce joueur manque un instant : le monde solo se coupait. Sans joueur, `Bascule.dimension` répond quand même. Sans Immersive Portals : rien.
 */
public final class Greffe implements IMixinConfigPlugin {
    @Override public void postApply(String cible, ClassNode c, String mixin, IMixinInfo i) {
        if (!mixin.endsWith("DeplacementsMixin")) return;
        for (MethodNode m : c.methods) if (m.name.endsWith("$onConstruct")) for (AbstractInsnNode x : m.instructions.toArray())
            if (x instanceof MethodInsnNode a && a.name.equals("level") && a.owner.endsWith("/LocalPlayer") && a.getNext() instanceof MethodInsnNode b && b.name.equals("dimension")) {
                m.instructions.remove(b); m.instructions.set(a, new MethodInsnNode(Opcodes.INVOKESTATIC, "nexus/client/Bascule", "dimension", "(L" + a.owner + ";)" + Type.getReturnType(b.desc).getDescriptor(), false));
            }
    }
    @Override public void onLoad(String p) { }
    @Override public String getRefMapperConfig() { return null; }
    @Override public boolean shouldApplyMixin(String cible, String mixin) { return true; }
    @Override public void acceptTargets(Set<String> a, Set<String> b) { }
    @Override public List<String> getMixins() { return null; }
    @Override public void preApply(String cible, ClassNode c, String mixin, IMixinInfo i) { }
}
