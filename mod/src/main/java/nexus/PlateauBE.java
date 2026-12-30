package nexus;

import java.util.*;
import net.minecraft.core.*;
import net.minecraft.core.particles.*;
import net.minecraft.nbt.*;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.*;
import net.minecraft.server.level.*;
import net.minecraft.sounds.*;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.*;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.gameevent.GameEvent;
import net.minecraft.world.phys.Vec3;

/** Une épreuve en train de se passer. Rien n'en est gardé : un serveur qui s'arrête l'oublie, la machine reste où elle est. */
public class PlateauBE extends BlockEntity {
    static final String VISITEUR = "nexus_epreuve";
    /** Chez tout le monde : où en est chaque cas (0 à venir, 1 en cours, 2 bon, 3 raté), ce qu'on lit dessous, et s'il fait nuit là. */
    public byte[] notes = {}; public List<String> signes = List.of(); public String mot = ""; public boolean nuit, bon = true;
    private UUID qui; private Contrats.Contrat contrat; private List<Epreuve.Cas> suite = List.of(); private int rang; private long debut, bien = -1, efface, vise; private Integer chaud; private Entity visiteur; private boolean enVol; private Runnable prendre; private long arrivee; private int tenir;
    long entendu = -1; boolean bruit; final Map<String, Integer> avant = new HashMap<>(); private final Random hasard = new Random();
    public PlateauBE(BlockPos p, BlockState s) { super(Registre.PLATEAU_BE.get(), p, s); }
    Entity visiteur() { return visiteur; } boolean nuit() { return nuit; } /** null : la température du lieu. */ Integer degres() { return chaud; }
    private static final Map<Level, Set<BlockPos>> POSES = Collections.synchronizedMap(new WeakHashMap<>());
    /** Les plateaux chargés de ce monde. */ static Set<BlockPos> poses(Level l) { return POSES.getOrDefault(l, Set.of()); }
    @Override public void onLoad() { super.onLoad(); if (level instanceof ServerLevel) POSES.computeIfAbsent(level, k -> java.util.concurrent.ConcurrentHashMap.newKeySet()).add(worldPosition.immutable()); }
    boolean enCours() { return contrat != null; }

    void clic(ServerPlayer j) {
        if (contrat != null || enVol) return; Contrats t = Contrats.de(j.server); Contrats.Contrat c = Contrats.actifs() ? t.choisi(j.getUUID()) : null; if (c == null || j.isSecondaryUseActive() || c.cas().isEmpty()) { Reseau.ouvrirContrats(j, ""); return; }
        ServerLevel l = j.serverLevel(); String r = Epreuve.refus(l, worldPosition, c); if (r != null) { dire(r, false); l.playSound(null, worldPosition, SoundEvents.NOTE_BLOCK_BASS.value(), SoundSource.BLOCKS, .6f, .7f); return; }
        commencer(l, j.getUUID(), c);
    }
    void commencer(ServerLevel l, UUID u, Contrats.Contrat c) {
        qui = u; contrat = c; suite = Epreuve.melanger(c.cas(), c.tours(), hasard); rang = -1; entendu = -1; notes = new byte[suite.size()]; signes = suite.stream().map(Epreuve.Cas::signe).toList(); bon = true; avant.clear();
        for (var k : suite) for (String a : k.attend()) { String[] m = a.replaceFirst("^!", "").split(":", 3); if (m[0].equals("coffre")) { String q = m.length > 2 ? m[2] : ""; avant.put(q, Epreuve.coffre(l, worldPosition, q.isEmpty() ? null : q)); } }
        Epreuve.entrer(l, this); l.playSound(null, worldPosition, SoundEvents.BEACON_ACTIVATE, SoundSource.BLOCKS, .7f, 1.5f); suivant(l);
    }
    private void suivant(ServerLevel l) {
        if (++rang == suite.size()) { reussi(l); return; } var c = suite.get(rang); notes[rang] = 1; debut = l.getGameTime(); bien = -1; tenir = Epreuve.TIENT + (suite.size() > contrat.cas().size() ? hasard.nextInt(30) : 0); mot = c.quand(); if (mot.isEmpty()) mot = "à elle de jouer"; bruit = false; for (String f : c.fait()) faire(l, f); eveiller(l); voir();
    }
    private void faire(ServerLevel l, String f) {
        switch (f) {
            case "jour" -> nuit = false; case "nuit" -> nuit = true; case "chaud" -> chaud = 45; case "froid" -> chaud = -12; case "tiede" -> chaud = 18; case "signal", "repos" -> l.setBlockAndUpdate(worldPosition, getBlockState().setValue(PlateauBlock.SIGNAL, f.equals("signal"))); case "bruit" -> bruit = true; case "silence" -> bruit = false;
            case "visiteur" -> venir(l); case "personne" -> partir(l);
            default -> { int i = f.lastIndexOf(':'); Item o = net.minecraft.core.registries.BuiltInRegistries.ITEM.get(net.minecraft.resources.ResourceLocation.parse(f.substring(7, i))); Vec3 v = devant(1); for (int n = Integer.parseInt(f.substring(i + 1)); n > 0; n--) { ItemEntity e = new ItemEntity(l, v.x, v.y + 1.6, v.z, new ItemStack(o), 0, .1, 0); e.setPickUpDelay(400); l.addFreshEntity(e); } l.playSound(null, worldPosition, SoundEvents.DISPENSER_DISPENSE, SoundSource.BLOCKS, .8f, 1.2f); }
        }
    }
    /** Sur le sol, à tant de blocs devant la flèche. */
    private Vec3 devant(double n) {
        Direction d = getBlockState().getValue(HorizontalDirectionalBlock.FACING); double x = worldPosition.getX() + .5 + d.getStepX() * n, z = worldPosition.getZ() + .5 + d.getStepZ() * n; BlockPos p = BlockPos.containing(x, worldPosition.getY() + 2, z);
        for (int i = 0; i < 5; i++, p = p.below()) { var f = level.getBlockState(p.below()).getCollisionShape(level, p.below()); if (!f.isEmpty() && !(level.getBlockEntity(p.below()) instanceof CadreBE)) return new Vec3(x, p.getY() - 1 + f.max(Direction.Axis.Y), z); } return new Vec3(x, worldPosition.getY(), z);
    }
    private void venir(ServerLevel l) {
        if (visiteur != null && visiteur.isAlive()) return; Mob m = EntityType.VILLAGER.create(l); if (m == null) return; Vec3 v = devant(4.4); m.setNoAi(true); m.setNoGravity(true); m.setSilent(true); m.setInvulnerable(true); m.noPhysics = true; m.addTag(VISITEUR); if (m.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.SCALE) instanceof net.minecraft.world.entity.ai.attributes.AttributeInstance a) a.setBaseValue(.7); /* petit : on voit la machine par-dessus sa tête */ float y = getBlockState().getValue(HorizontalDirectionalBlock.FACING).getOpposite().toYRot(); m.moveTo(v.x, v.y, v.z, y, 0); m.setYHeadRot(y); m.setYBodyRot(y);
        if (l.addFreshEntity(m)) visiteur = m; l.sendParticles(ParticleTypes.POOF, v.x, v.y + 1, v.z, 12, .3, .6, .3, .02); vise = l.getGameTime();
    }
    private void partir(ServerLevel l) { if (visiteur == null) return; l.sendParticles(ParticleTypes.POOF, visiteur.getX(), visiteur.getY() + 1, visiteur.getZ(), 12, .3, .6, .3, .02); visiteur.discard(); visiteur = null; }
    /** Les capteurs d'ici relisent tout de suite. */
    private void eveiller(ServerLevel l) { for (CadreBE b : Epreuve.machine(l, worldPosition)) Capteurs.vite(l, b.getBlockPos()); }

    void tour() {
        ServerLevel l = (ServerLevel) level; long t = l.getGameTime(); if (prendre != null && t > arrivee) prendre.run();   // son vaisseau s'est perdu : on ne l'attend pas pour toujours
        if (contrat == null) { if (efface > 0 && t > efface) { efface = 0; notes = new byte[0]; signes = List.of(); mot = ""; voir(); } return; }
        if (visiteur != null) { double n = Math.max(1.7, 4.4 - (t - vise) * .13); Vec3 v = devant(n); visiteur.moveTo(v.x, v.y, v.z, visiteur.getYRot(), 0); }
        if (bruit && (t - debut) % 25 == 3) { Vec3 v = devant(2); l.playSound(null, v.x, v.y + 1, v.z, SoundEvents.NOTE_BLOCK_BELL.value(), SoundSource.BLOCKS, 1, 1); l.gameEvent(null, GameEvent.NOTE_BLOCK_PLAY, v.add(0, 1, 0)); }
        var c = suite.get(rang); if (t - debut < 20) return; boolean oui = true; for (String a : c.attend()) oui &= Epreuve.vaut(l, this, a, debut); if (oui) { if (bien < 0) bien = t; } else bien = -1;
        if (oui && t - bien >= tenir) { notes[rang] = 2; l.playSound(null, worldPosition, SoundEvents.NOTE_BLOCK_CHIME.value(), SoundSource.BLOCKS, 1, (float) Math.pow(2, Math.min(rang, 12) / 12.0)); Vec3 v = Vec3.atCenterOf(worldPosition); l.sendParticles(ParticleTypes.HAPPY_VILLAGER, v.x, v.y + .8, v.z, 8, 1, .2, 1, 0); suivant(l); }
        else if (bien < 0 && (t - debut >= c.dure() || t - debut == 200 && c.dure() > 600 && Epreuve.conseil(l, worldPosition).equals(Epreuve.SEC))) rate(l, c);   // sans courant, inutile d'attendre trois minutes
    }
    private void rate(ServerLevel l, Epreuve.Cas c) {
        notes[rang] = 3; String vu = ""; for (String a : c.attend()) if (!Epreuve.vaut(l, this, a, debut)) { vu = Epreuve.mot(a, false); break; } String q = c.quand(); finir(l); dire((q.isEmpty() ? vu : q + ", mais " + vu) + (Epreuve.decousue(l, worldPosition) ? " : son capteur n'est relié à rien" : Epreuve.conseil(l, worldPosition)), false);
        l.playSound(null, worldPosition, SoundEvents.BEACON_DEACTIVATE, SoundSource.BLOCKS, 1, 1.3f); Vec3 v = Vec3.atCenterOf(worldPosition); l.sendParticles(ParticleTypes.SMOKE, v.x, v.y + .8, v.z, 20, .8, .3, .8, .01);
    }
    private void dire(String m, boolean b) { mot = m; bon = b; efface = level.getGameTime() + 400; voir(); }
    private void finir(ServerLevel l) { contrat = null; partir(l); nuit = false; chaud = null; bruit = false; if (getBlockState().getValue(PlateauBlock.SIGNAL)) l.setBlockAndUpdate(worldPosition, getBlockState().setValue(PlateauBlock.SIGNAL, false)); Epreuve.sortir(l, this); eveiller(l); }
    /** Le plateau s'en va, ou le jeu s'arrête. */
    void arreter(ServerLevel l) { contrat = null; if (visiteur != null) visiteur.discard(); visiteur = null; Epreuve.sortir(l, this); }
    @Override public void setRemoved() { super.setRemoved(); if (level instanceof ServerLevel l) { Set<BlockPos> p = POSES.get(l); if (p != null) p.remove(worldPosition); arreter(l); } }

    /** Tout est bon : le vaisseau descend, prend la machine, paie. Il laisse le plan de ce qu'on a inventé. */
    private void reussi(ServerLevel l) {
        var c = contrat; UUID u = qui; finir(l); enVol = true; dire("il vient la chercher", true); efface = l.getGameTime() + Vaisseau.DESCENTE + 200; Vaisseau v = new Vaisseau(Registre.VAISSEAU.get(), l); int haut = worldPosition.getY() + 1; for (CadreBE b : Epreuve.machine(l, worldPosition)) haut = Math.max(haut, b.getBlockPos().getY() + 1);
        arrivee = l.getGameTime() + Vaisseau.DESCENTE + 60; prendre = () -> { prendre = null; enVol = false; if (!isRemoved()) emporter(l, u, c); }; v.partir(() -> { if (prendre != null) prendre.run(); }, worldPosition.getX() + .5, haut, worldPosition.getZ() + .5); if (!l.addFreshEntity(v)) prendre.run();
    }
    void emporter(ServerLevel l, UUID u, Contrats.Contrat c) {
        ServerPlayer j = l.getServer().getPlayerList().getPlayer(u); Contrats t = Contrats.de(l.getServer()); List<CadreBE> m = Epreuve.machine(l, worldPosition); if (j == null || m.isEmpty() || t.choisi(u) == null || !t.choisi(u).id().equals(c.id())) { dire("il est reparti sans rien", false); return; }   // parti, démontée entre-temps, ou déjà livrée ailleurs
        ItemStack plan = ItemStack.EMPTY; Ensemble elle = null; try { elle = Ensemble.capturer(l, m.getFirst().getBlockPos(), false, getBlockState().getValue(HorizontalDirectionalBlock.FACING)).nommer(c.nom()); plan = elle.objet(true); } catch (IllegalStateException e) { /* trop grande pour un plan : elle part quand même */ }
        Vec3 h = Vec3.atCenterOf(worldPosition).add(0, 1, 0); for (CadreBE b : m) { for (Posee p : b.poses()) for (ItemStack s : Automate.soute(p)) Block.popResource(l, worldPosition.above(), s); Vec3 v = Vec3.atCenterOf(b.getBlockPos()); l.sendParticles(ParticleTypes.END_ROD, v.x, v.y, v.z, 8, .2, .2, .2, .05); }
        for (CadreBE b : m) for (Posee p : List.copyOf(b.poses())) b.retirerSeule(p);
        List<ServerPlayer> avec = l.getPlayers(x -> x != j && x.isAlive() && !x.isSpectator() && x.distanceToSqr(h) < 24 * 24); int paie = t.paie(u, c, elle); t.livrer(j, c, paie, avec); Registre.ranger(j, plan); fete(l, h); dire("+ " + paie + " crédits" + (paie < c.paie() ? ", achetée toute faite" : ""), true); for (ServerPlayer x : avec) rayons(x, c); rayons(j, c);
    }
    private static void rayons(ServerPlayer j, Contrats.Contrat c) { if (!c.ouvre().isEmpty()) j.displayClientMessage(Component.literal("Rayon ouvert : " + String.join(", ", c.ouvre().stream().map(f -> f.nom).toList())).withColor(0xFF9A3D), true); }
    static void fete(ServerLevel l, Vec3 v) { l.sendParticles(ParticleTypes.TOTEM_OF_UNDYING, v.x, v.y, v.z, 60, .6, .6, .6, .35); l.playSound(null, v.x, v.y, v.z, SoundEvents.PLAYER_LEVELUP, SoundSource.PLAYERS, 1, 1.1f); }

    // --- chez les joueurs ------------------------------------------------------------------------------------------------------------------------------
    private void voir() { if (level != null) level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), Block.UPDATE_CLIENTS); }
    @Override public CompoundTag getUpdateTag(HolderLookup.Provider r) { CompoundTag t = new CompoundTag(); t.putByteArray("n", notes.clone()); ListTag s = new ListTag(); for (String x : signes) s.add(StringTag.valueOf(x)); t.put("s", s); t.putString("m", mot); t.putBoolean("nuit", nuit); t.putBoolean("bon", bon); return t; }
    @Override public Packet<ClientGamePacketListener> getUpdatePacket() { return ClientboundBlockEntityDataPacket.create(this); }
    @Override protected void loadAdditional(CompoundTag t, HolderLookup.Provider r) { super.loadAdditional(t, r); if (!t.contains("n")) return; notes = t.getByteArray("n"); List<String> l = new ArrayList<>(); for (Tag x : t.getList("s", Tag.TAG_STRING)) l.add(x.getAsString()); signes = l; mot = t.getString("m"); nuit = t.getBoolean("nuit"); bon = t.getBoolean("bon"); }
}
