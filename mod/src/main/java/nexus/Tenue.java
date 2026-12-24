package nexus;

import com.google.gson.JsonObject;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.nbt.*;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.*;
import net.minecraft.sounds.*;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.util.Mth;
import net.minecraft.world.*;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.enchantment.*;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.*;
import net.neoforged.neoforge.event.entity.living.*;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * La tenue : un vêtement est une cage (`creux`), on y clipse des bions comme sur un cubion, puis on l'enfile. Rien n'est à elle : ce que chaque bion y fait se déduit
 * de ce qu'il fait déjà posé (`machine`, `mesure`, `cerveau`, `liaison`). L'énergie est en mémoire tant qu'on la porte, et revient dans les accus toutes les cinq secondes.
 */
public final class Tenue {
    static final int RYTHME = 10, ECRIRE = 100, PLACES = 3; private static final double DT = RYTHME / 20.0;
    /** L'accueil d'un vêtement (Catalogue.Bion) : 20 la tête, 21 le haut, 22 le bas ; en dessous de 20, ce sont les autres gestes. */ public static final int ACCUEIL = 20;
    private static final List<String> OU = List.of("tete", "haut", "bas"); private static final EquipmentSlot[] CASES = {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS};
    /** Dans l'ordre où le courant est servi. pense : il faut un cerveau pour le lire ou le régler. */
    public enum Genre {
        RIEN(false), RESERVE(false), SOLEIL(false), PAS(false), DOUZE(false), ABRI(false), AIMANT(false), COQUE(false), ELAN(false), CERVEAU(false), MONTRE(false), VISIERE(true), CAP(true), GPS(true), LUMIERE(true), AIR(true), DISTANCE(true), RADAR(true), THERMIQUE(true), VIBREUR(true), LAMPE(false), CHAUD(true), SOUFFLE(true), FROID(true);
        final boolean pense; Genre(boolean p) { pense = p; } boolean charge() { return ordinal() >= CERVEAU.ordinal(); }
    }
    /** Ce qu'un bion fait une fois porté. */
    record Fiche(Genre genre, double watts, boolean douze, int[] reserve, String chimie, int force) { static final Fiche RIEN = new Fiche(Genre.RIEN, 0, false, null, "", 0); }
    private static final Map<String, Fiche> FICHES = new ConcurrentHashMap<>(); static void oublier() { FICHES.clear(); }

    // --- ce que dit le fichier ---------------------------------------------------------------------------------------------------------------
    /** `"tenue": {"place": "haut"}` : un vêtement ; `{"genre": "visiere" | "montre" | "elan" | "coque" | "pas", "watts": 1}` : un bion fait pour être porté. */
    static void verifier(JsonObject o) { JsonObject t = o.getAsJsonObject("tenue"); boolean v = t.has("place"); if (v && (!OU.contains(Univers.texte(t, "place", "")) || !o.has("creux"))) throw new IllegalStateException("tenue : place = tete, haut ou bas, sur une pièce creuse"); if (!v) porte(t); }
    private static Fiche porte(JsonObject t) { String g = Univers.texte(t, "genre", ""); Genre x = switch (g) { case "visiere" -> Genre.VISIERE; case "montre" -> Genre.MONTRE; case "elan" -> Genre.ELAN; case "coque" -> Genre.COQUE; case "pas" -> Genre.PAS; default -> throw new IllegalStateException("tenue : genre = visiere, montre, elan, coque ou pas"); }; return new Fiche(x, Univers.nombre(t, "watts", 0, 100), false, null, "", 0); }
    static int accueil(JsonObject brut) { return brut.has("tenue") && brut.getAsJsonObject("tenue").has("place") ? ACCUEIL + OU.indexOf(Univers.texte(brut.getAsJsonObject("tenue"), "place", "")) : 0; }
    static Fiche fiche(String id) { return FICHES.computeIfAbsent(id, Tenue::lire); }
    private static Fiche lire(String id) {
        if (id.equals("bion_lumiere")) return new Fiche(Genre.LAMPE, 1, false, null, "", 12); if (id.equals("bion_interface")) return new Fiche(Genre.CERVEAU, 1, false, null, "", 0);
        var r = Univers.role(id); if (r != null) {
            var n = r.nature(); double w = r.watts(); boolean d = n.volts() == 12;
            if (r.reserve() != null) return new Fiche(Genre.RESERVE, 0, false, r.reserve(), n.chimie(), 0); if (r.soleil()) return new Fiche(Genre.SOLEIL, 0, false, null, "", r.produit()); if (n.douze() > 0) return new Fiche(Genre.DOUZE, 1, false, null, "", n.douze());
            if (n.abri()) return new Fiche(Genre.ABRI, 0, false, null, "", 0); if (r.lampe() > 0) return new Fiche(Genre.LAMPE, w, d, null, "", r.lampe());
            Genre g = switch (n.geste()) { case "chaud" -> Genre.CHAUD; case "froid" -> Genre.FROID; case "souffle" -> Genre.SOUFFLE; case "aimant" -> Genre.AIMANT; case "vibreur" -> Genre.VIBREUR; default -> null; }; if (g != null) return new Fiche(g, w, d, null, "", 0);
        }
        if (id.indexOf(':') < 0 || !Univers.ici(id)) return Fiche.RIEN; JsonObject b = Univers.connue(id).brut(); if (b.has("tenue") && b.getAsJsonObject("tenue").has("genre")) return porte(b.getAsJsonObject("tenue"));
        if (Cerveau.cliquable(id)) return new Fiche(Genre.CERVEAU, r == null ? 1 : Math.max(1, r.watts()), false, null, "", 0); if (Liaison.de(id) instanceof Liaison.Fiche f && f.gps()) return new Fiche(Genre.GPS, 1, false, null, "", 0);
        var m = Valeurs.capteur(id); Genre g = m == null ? null : switch (m.genre()) { case MAGNETO -> Genre.CAP; case LUMIERE -> Genre.LUMIERE; case AIR -> Genre.AIR; case DISTANCE, ULTRASONS -> Genre.DISTANCE; case RADAR, LIDAR -> Genre.RADAR; case THERMIQUE -> Genre.THERMIQUE; default -> null; };
        return g == null ? Fiche.RIEN : new Fiche(g, .5, false, null, "", m.portee());
    }

    // --- l'enfiler -----------------------------------------------------------------------------------------------------------------------------
    /** 0 la tête, 1 le haut, 2 le bas ; -1 : ce n'est pas un vêtement. */
    public static int place(ItemStack s) { if (!(s.getItem() instanceof BionItem b)) return -1; var x = b.bion(s); return x == null || x.accueil() < ACCUEIL || x.accueil() >= ACCUEIL + PLACES ? -1 : x.accueil() - ACCUEIL; }
    public static EquipmentSlot place(int n) { return CASES[n]; }
    /** Clic droit en l'air : elle change de place avec ce qu'on portait. */
    static InteractionResultHolder<ItemStack> enfiler(Level l, Player j, InteractionHand h) {
        ItemStack s = j.getItemInHand(h); EquipmentSlot c = CASES[place(s)]; ItemStack avant = j.getItemBySlot(c); if (EnchantmentHelper.has(avant, EnchantmentEffectComponents.PREVENT_ARMOR_CHANGE) && !j.isCreative()) return InteractionResultHolder.fail(s); if (l.isClientSide) return InteractionResultHolder.success(s);
        if (j instanceof ServerPlayer p) ranger(p); ItemStack mis = s.split(1); j.setItemSlot(c, mis); l.playSound(null, j.blockPosition(), SoundEvents.ARMOR_EQUIP_LEATHER.value(), SoundSource.PLAYERS, 1, 1); if (s.isEmpty()) return InteractionResultHolder.success(avant); if (!avant.isEmpty() && j instanceof ServerPlayer p) Registre.donner(p, avant); return InteractionResultHolder.success(s);
    }

    // --- ce qu'on porte ------------------------------------------------------------------------------------------------------------------------
    static final class Mod {
        final int place, n; final Posee p; final Fiche f; double J; int ecrit; boolean veut, vif; /** Pourquoi il ne marche pas, ou "". */ String non = "";
        Mod(int place, int n, Posee p) { this.place = place; this.n = n; this.p = p; f = fiche(p.pose.id()); veut = !p.reglage.getBoolean(NON); if (f.reserve != null) J = ecrit = p.reglage.contains("J") ? Math.min(p.reglage.getInt("J"), f.reserve[0]) : p.pose.id().equals("face_batterie") ? f.reserve[0] : 0; }
    }
    private static final String NON = "eteint";
    static final class Porteur {
        final ItemStack[] piles = {ItemStack.EMPTY, ItemStack.EMPTY, ItemStack.EMPTY}; final CustomData[] vus = new CustomData[PLACES]; List<Mod> mods = List.of(); float faim = -1; /** Entre 0 et 1 ; -1 : il n'y a rien à compenser. */ double confort = -1, marche, x, z; int abris, plaques, t; long elan, bruit; boolean frais, aimant; Etat dit; Vu vu;
        double joules() { double e = 0; for (Mod m : mods) e += m.J; return e; } int plein() { int e = 0; for (Mod m : mods) if (m.f.reserve != null) e += m.f.reserve[0]; return e; } boolean a(Genre g) { for (Mod m : mods) if (m.vif && m.f.genre == g) return true; return false; }
    }
    private static final Map<UUID, Porteur> PORTEURS = new HashMap<>();
    static Porteur de(Player j) { return PORTEURS.get(j.getUUID()); }
    static void vider() { PORTEURS.clear(); }

    /** Relit ce qui a changé. null : il ne porte rien d'ici. */
    static Porteur relire(ServerPlayer j) {
        Porteur p = PORTEURS.get(j.getUUID()); boolean un = false, change = p == null; for (int i = 0; i < PLACES; i++) { ItemStack s = j.getItemBySlot(CASES[i]); boolean la = place(s) == i; un |= la; if (p != null) change |= la ? p.piles[i] != s || p.vus[i] != Paquet.de(s) : !p.piles[i].isEmpty(); }
        if (!un) { if (p != null) { ecrire(p, true); PORTEURS.remove(j.getUUID()); blinder(j, 0); dire(j, p, Etat.RIEN, new Vu(j.getId(), new long[PLACES], 0)); } return null; } if (!change) return p;
        // ce qui n'a pas bougé garde son énergie au joule près
        Porteur n = p == null ? new Porteur() : p; List<Mod> l = new ArrayList<>(); if (p != null) for (int i = 0; i < PLACES; i++) { ItemStack s = j.getItemBySlot(CASES[i]); if (p.piles[i] != s && !p.piles[i].isEmpty() && p.vus[i] == Paquet.de(p.piles[i])) ecrire(p, i, true); }
        for (int i = 0; i < PLACES; i++) {
            ItemStack s = j.getItemBySlot(CASES[i]); boolean la = place(s) == i; if (la && n.piles[i] == s && n.vus[i] == Paquet.de(s)) { for (Mod m : n.mods) if (m.place == i) l.add(m); continue; } n.piles[i] = la ? s : ItemStack.EMPTY; n.vus[i] = la ? Paquet.de(s) : null; if (!la) continue;
            ListTag t = n.vus[i].copyTag().getList("dedans", Tag.TAG_COMPOUND); for (int k = 0; k < t.size(); k++) { Posee o = Posee.lire(t.getCompound(k)); if (o != null) l.add(new Mod(i, k, o)); }
        }
        n.mods = l; PORTEURS.put(j.getUUID(), n); return n;
    }
    /** L'énergie retourne dans les accus : on enlève la tenue, on meurt, on s'en va. */
    static void ranger(ServerPlayer j) { Porteur p = PORTEURS.get(j.getUUID()); if (p != null) ecrire(p, true); }
    private static void ecrire(Porteur p, boolean tout) { for (int i = 0; i < PLACES; i++) if (!p.piles[i].isEmpty() && p.vus[i] == Paquet.de(p.piles[i])) ecrire(p, i, tout); }
    private static void ecrire(Porteur p, int i, boolean tout) {
        boolean un = false; for (Mod m : p.mods) un |= m.place == i && m.f.reserve != null && Math.abs((int) m.J - m.ecrit) >= (tout ? 1 : Math.max(1, m.f.reserve[0] / 500)); if (!un) return;
        noter(p, i, (m, r) -> { if (m.f.reserve != null) r.putInt("J", m.ecrit = (int) m.J); });
    }
    private static void noter(Porteur p, int i, java.util.function.BiConsumer<Mod, CompoundTag> quoi) {
        CompoundTag t = p.vus[i].copyTag(); ListTag l = t.getList("dedans", Tag.TAG_COMPOUND); for (Mod m : p.mods) if (m.place == i) { CompoundTag c = l.getCompound(m.n), r = c.getCompound("r"); quoi.accept(m, r); if (r.isEmpty()) c.remove("r"); else c.put("r", r); }
        CustomData d = CustomData.of(t); p.piles[i].set(Registre.DONNEES.get(), d); p.vus[i] = Paquet.de(p.piles[i]);
    }

    // --- le temps ------------------------------------------------------------------------------------------------------------------------------
    static void tour(MinecraftServer s) { long t = s.getTickCount(); for (ServerPlayer j : s.getPlayerList().getPlayers()) if ((t + j.getId()) % RYTHME == 0) passer(j, (t + j.getId()) % ECRIRE == 0); }
    static void passer(ServerPlayer j, boolean ecrire) {
        Porteur p = relire(j); if (p == null || !j.isAlive() || j.isSpectator()) return; ServerLevel l = j.serverLevel(); p.t = ici(l, j); p.marche = marche(j, p); double[] w = servir(p, p.t, soleil(l, j)); agir(l, j, p); if (ecrire) ecrire(p, false);
        long[] v = new long[PLACES]; int lum = 0, f = 0; int[] portee = new int[2]; for (Mod m : p.mods) if (m.vif) { if (m.n < 64) v[m.place] |= 1L << m.n; f |= 1 << m.f.genre.ordinal(); if (m.f.genre == Genre.LAMPE) lum = Math.max(lum, m.f.force); if (m.f.genre == Genre.RADAR) portee[0] = Math.max(portee[0], m.f.force); if (m.f.genre == Genre.THERMIQUE) portee[1] = Math.max(portee[1], m.f.force); }
        dire(j, p, new Etat(true, (int) p.joules(), p.plein(), (float) Math.round(w[0] * 2) / 2, (float) Math.round(w[1] * 2) / 2, p.t, p.confort < 0 ? -1 : (int) Math.round(p.confort * 100), f, portee[0], portee[1]), new Vu(j.getId(), v, lum));
    }
    /** La température sur sa peau : le lieu, ce qui le touche, l'eau, la poudreuse, le feu. */
    static int ici(ServerLevel l, ServerPlayer j) { if (j.isOnFire() || Chaleur.lieu(l, j.blockPosition()) >= 60 || Chaleur.bloc(l, j.getOnPos()) >= 200) return 60; int t = Capteurs.degres(l, j.blockPosition()); return j.isInPowderSnow ? Math.min(t, -10) : j.isInWater() ? Math.min(t, 10) : t; }
    /** Entre 0 et 1 : un panneau porté est debout, il ne prend que la moitié du soleil ; sur la tête, tout. */
    private static double soleil(ServerLevel l, ServerPlayer j) { return l.dimensionType().hasSkyLight() && l.canSeeSky(j.blockPosition().above()) && l.isDay() ? l.isRaining() ? .2 : 1 : 0; }
    /** Entre 0 et 1 : il marche, au sol, sur ses jambes. 1 au pas ordinaire ; courir ne donne pas plus. */
    private static double marche(ServerPlayer j, Porteur p) { double dx = j.getX() - p.x, dz = j.getZ() - p.z, d = Math.sqrt(dx * dx + dz * dz); p.x = j.getX(); p.z = j.getZ(); return j.isPassenger() || j.getAbilities().flying || j.isFallFlying() || j.isInWater() || d > 8 || d < .3 ? 0 : Math.min(1, d / 2); }
    /** Ce qu'il faut de chaud (négatif) ou de froid (positif). Le tissu, lui, suffit de 10 à 30 °C. */
    static double besoin(int t) { return t < 10 ? -Math.min(1.2, (10 - t) / 25.0) : t > 30 ? Math.min(1.2, (t - 30) / 25.0) : 0; }

    /** Sert le courant dans l'ordre des genres. Rend {ce qui est pris, ce que donnent le soleil et ses pas}. */
    static double[] servir(Porteur p, int t, double soleil) {
        int genoux = 0; double sol = 0, pris = 0, dispo = 0, douze = 0, pris12 = 0, veut = besoin(t), reste = Math.abs(veut); boolean abri = false; for (Mod m : p.mods) abri |= m.f.genre == Genre.ABRI || m.f.genre == Genre.CHAUD && m.vif; int air = abri ? Chaleur.BON : t; p.abris = p.plaques = 0; p.aimant = false;
        for (Mod m : p.mods) { m.non = ""; m.vif = m.veut; switch (m.f.genre) {
            case RESERVE -> { dispo += sort(m, air); m.vif = m.J >= 1; m.non = m.vif ? "" : "Vide"; } case SOLEIL -> { double k = m.f.force * soleil * (m.p.pose.dir().getAxis().isVertical() ? 1 : .5); sol += k; m.vif = k > 0; m.non = k > 0 ? "" : "Pas de soleil"; } case PAS -> { double k = genoux++ < 2 ? m.f.watts * p.marche : 0; sol += k; m.vif = k > 0; m.non = k > 0 ? "" : genoux > 2 ? "Deux genoux, deux dynamos" : "Marche"; } case DOUZE -> { douze += m.veut ? m.f.force : 0; m.vif = false; }
            case ABRI -> p.abris++; case AIMANT -> p.aimant |= m.veut; case COQUE -> p.plaques++; case RIEN -> { m.vif = false; m.non = "Ne sert pas ici"; } case ELAN -> { m.vif = m.veut && reserve(p) >= ELAN; m.non = m.vif ? "" : m.veut ? "Il lui faut des supercondensateurs pleins" : "Arrêté"; } default -> m.vif = false; } }
        dispo += sol; boolean cerveau = false; List<Mod> l = new ArrayList<>(); for (Mod m : p.mods) if (m.f.genre.charge()) l.add(m); l.sort(Comparator.comparingInt(m -> m.f.genre.ordinal()));
        for (Mod m : l) {
            Genre g = m.f.genre; if (!m.veut) { m.non = "Arrêté"; continue; } if (g.pense && !cerveau) { m.non = "Il lui faut un cerveau"; continue; } double part = 1, effet = 0;
            if (g == Genre.CHAUD || g == Genre.FROID || g == Genre.SOUFFLE) { effet = g == Genre.CHAUD ? 1 : g == Genre.FROID ? .5 : .35; part = (g == Genre.CHAUD ? veut < 0 : veut > 0) && !(g == Genre.SOUFFLE && t > 40) ? Math.min(1, reste / effet) : 0; if (part < .02) { m.non = g == Genre.SOUFFLE && t > 40 ? "L'air est trop chaud" : "En veille"; continue; } }
            double w = m.f.watts * part; if (m.f.douze && douze - pris12 < w - 1e-6) { m.non = douze == 0 ? "Il lui faut du 12 V" : "Pas assez de 12 V"; continue; } double plus = m.f.douze && pris12 == 0 ? 1 : 0;
            if (dispo - pris < w + plus - 1e-6) { m.non = dispo < 1 ? "Pas de courant" : "Pas assez de courant"; continue; } pris += w + plus; if (m.f.douze) pris12 += w; m.vif = true; reste -= effet * part; cerveau |= g == Genre.CERVEAU;
        }
        for (Mod m : p.mods) if (m.f.genre == Genre.DOUZE) { m.vif = pris12 > 0 && m.veut; m.non = m.veut ? m.vif ? "" : "En veille" : "Arrêté"; }
        p.confort = veut == 0 ? -1 : Mth.clamp(1 - reste / Math.abs(veut), 0, 1); p.frais = false; for (Mod m : p.mods) p.frais |= m.vif && (m.f.genre == Genre.FROID || m.f.genre == Genre.SOUFFLE) || m.f.genre == Genre.ABRI;
        // les accus d'abord, chacun selon sa force ; un condensateur ne donne que ce qui manque, et se remplit sur eux
        double net = pris - sol; if (net > 0) { net -= tirer(p, net, air, false); if (net > 0) tirer(p, net, air, true); } else remplir(p, -net, air, null);
        double libre = 0; for (Mod m : p.mods) if (m.f.reserve != null && !m.f.chimie.equals("condo")) libre += sort(m, air); libre -= Math.max(0, pris - sol); double plein = libre > 0 ? remplir(p, libre, air, "condo") : 0; if (plein > 0) tirer(p, plein, air, false); return new double[]{pris, sol};
    }
    /** Watts qu'il peut donner pendant ce pas. */ private static double sort(Mod m, int t) { return Math.min(Chaleur.accus(m.f.reserve, m.f.chimie, t)[0], m.J / DT); }
    private static double tirer(Porteur p, double w, int t, boolean condo) { double tout = 0; for (Mod m : p.mods) if (m.f.reserve != null && m.f.chimie.equals("condo") == condo) tout += sort(m, t); if (tout <= 0) return 0; double k = Math.min(1, w / tout); for (Mod m : p.mods) if (m.f.reserve != null && m.f.chimie.equals("condo") == condo) m.J = Math.max(0, m.J - sort(m, t) * k * DT); return tout * k; }
    private static double remplir(Porteur p, double w, int t, String chimie) { double pris = 0; for (Mod m : p.mods) if (m.f.reserve != null && (chimie == null || m.f.chimie.equals(chimie))) { double k = Math.min(Math.min(w - pris, Chaleur.accus(m.f.reserve, m.f.chimie, t)[1]), (m.f.reserve[0] - m.J) / DT); if (k > 0) { m.J += k * DT; pris += k; } } return pris; }

    // --- ce que ça lui fait ------------------------------------------------------------------------------------------------------------------------
    private static void agir(ServerLevel l, ServerPlayer j, Porteur p) {
        // un corps qui n'a plus à se réchauffer ou à se refroidir mange moins
        var f = j.getFoodData(); float e = f.getExhaustionLevel(); if (p.faim >= 0 && e > p.faim && p.confort > 0) { e = p.faim + (e - p.faim) * (float) (1 - .4 * p.confort); f.setExhaustion(e); } p.faim = e;
        if (p.a(Genre.CHAUD) && j.getTicksFrozen() > 0) j.setTicksFrozen(0); if (p.abris > 0 && j.getRemainingFireTicks() > 0 && !j.isInLava()) j.setRemainingFireTicks(Math.max(0, j.getRemainingFireTicks() - RYTHME)); blinder(j, p.plaques);
        long t = l.getGameTime(); if (t - p.bruit >= 30 && derriere(j, p) instanceof Entity m && j.connection != null) { p.bruit = t; Vec3 v = m.position().subtract(j.position()).normalize(); j.connection.send(new net.minecraft.network.protocol.game.ClientboundSoundPacket(net.minecraft.core.registries.BuiltInRegistries.SOUND_EVENT.wrapAsHolder(SoundEvents.WARDEN_HEARTBEAT), SoundSource.PLAYERS, j.getX() + v.x, j.getY() + 1, j.getZ() + v.z, .8f, 1.8f, t)); }
        if (p.aimant && !j.isShiftKeyDown()) for (ItemEntity i : l.getEntitiesOfClass(ItemEntity.class, j.getBoundingBox().inflate(3), i -> i.getItem().is(Actionneur.FER) && !i.hasPickUpDelay())) { Vec3 v = j.position().add(0, .8, 0).subtract(i.position()); i.setDeltaMovement(v.normalize().scale(.35)); i.hasImpulse = true; }
    }
    // --- l'élan, les plaques, ce qui vibre --------------------------------------------------------------------------------------------------------------
    /** Monter 80 kg d'un bloc demande 800 J : un propulseur en prend 1000 d'un coup, deux au plus poussent ensemble. */ static final int ELAN = 1000, POUSSENT = 2; private static final int METRE = 800;
    /** Ce que la tenue peut donner d'un coup : ses condensateurs, et une demi-seconde de ses accus. */
    static double reserve(Porteur p) { double e = 0; for (Mod m : p.mods) if (m.f.reserve != null) e += m.f.chimie.equals("condo") ? m.J : Math.min(m.J, m.f.reserve[1] * DT); return e; }
    private static void prendre(Porteur p, double j) { for (Mod m : p.mods) if (m.f.reserve != null && m.f.chimie.equals("condo")) { double k = Math.min(j, m.J); m.J -= k; j -= k; } for (Mod m : p.mods) if (m.f.reserve != null && !m.f.chimie.equals("condo")) { double k = Math.min(j, Math.min(m.J, m.f.reserve[1] * DT)); m.J -= k; j -= k; } }
    /** Il a sauté une deuxième fois, en l'air. Rend combien de propulseurs ont poussé. */
    static int elan(ServerPlayer j) {
        if (!(PORTEURS.get(j.getUUID()) instanceof Porteur p) || j.onGround() || j.isInWater() || j.isInLava() || j.isPassenger() || j.isSpectator() || j.getAbilities().flying || j.isFallFlying() || j.onClimbable()) return 0; long t = j.level().getGameTime(); if (t - p.elan < 10) return 0;
        int n = 0; for (Mod m : p.mods) if (m.f.genre == Genre.ELAN && m.veut) n++; n = Math.min(Math.min(n, POUSSENT), (int) (reserve(p) / ELAN)); if (n == 0) return 0; p.elan = t; prendre(p, n * ELAN);
        Vec3 v = j.getDeltaMovement(), d = Vec3.directionFromRotation(0, j.getYRot()).scale(j.zza > 0 || j.isSprinting() ? .12 * n : 0); j.setDeltaMovement(v.x + d.x, n == 1 ? .42 : .6, v.z + d.z); j.hurtMarked = true; j.resetFallDistance(); j.serverLevel().sendParticles(net.minecraft.core.particles.ParticleTypes.CLOUD, j.getX(), j.getY() + .1, j.getZ(), 8 * n, .15, 0, .15, .05); j.level().playSound(null, j.blockPosition(), SoundEvents.BREEZE_SHOOT, SoundSource.PLAYERS, .4f, 1.4f); return n;
    }
    /** Ses propulseurs freinent la chute, tant qu'il reste de quoi : 800 J par bloc de trop. */
    private static void chute(LivingFallEvent e) { if (!(e.getEntity() instanceof ServerPlayer j) || !(PORTEURS.get(j.getUUID()) instanceof Porteur p) || e.getDistance() <= 3) return; boolean un = false; for (Mod m : p.mods) un |= m.f.genre == Genre.ELAN && m.veut; if (!un) return; double b = Math.min(e.getDistance() - 3, reserve(p) / METRE); if (b <= 0) return; prendre(p, b * METRE); e.setDistance((float) (e.getDistance() - b)); }
    private static final net.minecraft.resources.ResourceLocation PLAQUES = Registre.id("tenue_plaques");
    /** Deux points d'armure et un centième de vitesse en moins par plaque, six comptées au plus : une armure de fer, sans plus. */
    private static void blinder(ServerPlayer j, int n) {
        n = Math.min(n, 6); for (var a : List.of(net.minecraft.world.entity.ai.attributes.Attributes.ARMOR, net.minecraft.world.entity.ai.attributes.Attributes.MOVEMENT_SPEED)) { boolean ar = a == net.minecraft.world.entity.ai.attributes.Attributes.ARMOR; double v = ar ? 2 * n : -.01 * n; var x = j.getAttribute(a); if (x == null) continue; var m = x.getModifier(PLAQUES); if (n == 0) { if (m != null) x.removeModifier(PLAQUES); } else if (m == null || m.amount() != v) x.addOrUpdateTransientModifier(new net.minecraft.world.entity.ai.attributes.AttributeModifier(PLAQUES, v, ar ? net.minecraft.world.entity.ai.attributes.AttributeModifier.Operation.ADD_VALUE : net.minecraft.world.entity.ai.attributes.AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL)); }
    }
    /** Un radar porté voit derrière : la ceinture vibre, du côté d'où ça vient. Rend le monstre, ou null. */
    static net.minecraft.world.entity.monster.Monster derriere(ServerPlayer j, Porteur p) {
        int r = 0; for (Mod m : p.mods) if (m.vif && m.f.genre == Genre.RADAR) r = Math.max(r, m.f.force); if (r == 0 || !p.a(Genre.VIBREUR)) return null; Vec3 d = Vec3.directionFromRotation(0, j.getYRot()); net.minecraft.world.entity.monster.Monster x = null; double dm = r * r;
        for (var m : j.level().getEntitiesOfClass(net.minecraft.world.entity.monster.Monster.class, j.getBoundingBox().inflate(r), Entity::isAlive)) { Vec3 v = m.position().subtract(j.position()); if (v.x * d.x + v.z * d.z < 0 && v.lengthSqr() < dm) { dm = v.lengthSqr(); x = m; } } return x;
    }
    private static void coup(LivingIncomingDamageEvent e) {
        if (!(e.getEntity() instanceof ServerPlayer j) || !(PORTEURS.get(j.getUUID()) instanceof Porteur p)) return; var s = e.getSource(); if (s.is(DamageTypes.HOT_FLOOR) && p.frais) { e.setCanceled(true); return; } if (p.a(Genre.CHAUD) && s.is(DamageTypeTags.IS_FREEZING)) { e.setCanceled(true); return; } if (p.abris == 0 || s.is(DamageTypes.LAVA)) return;
        if (s.is(DamageTypeTags.IS_FIRE)) e.setAmount(e.getAmount() * .6f); else if (s.is(DamageTypeTags.IS_EXPLOSION)) e.setAmount(e.getAmount() * .75f);
    }
    static void brancher(IEventBus jeu) {
        jeu.addListener(Tenue::coup); jeu.addListener(Tenue::chute); jeu.addListener(EventPriority.HIGHEST, (LivingDeathEvent e) -> { if (e.getEntity() instanceof ServerPlayer j) ranger(j); }); jeu.addListener((PlayerEvent.PlayerLoggedOutEvent e) -> { if (e.getEntity() instanceof ServerPlayer j) { ranger(j); PORTEURS.remove(j.getUUID()); } });
        jeu.addListener((PlayerEvent.StartTracking e) -> { if (e.getTarget() instanceof ServerPlayer j && e.getEntity() instanceof ServerPlayer v && PORTEURS.get(j.getUUID()) instanceof Porteur p && p.vu != null && v.connection.hasChannel(Vu.T)) PacketDistributor.sendToPlayer(v, p.vu); });
        jeu.addListener((PlayerEvent.PlayerChangedDimensionEvent e) -> { if (PORTEURS.get(e.getEntity().getUUID()) instanceof Porteur p) { p.vu = null; p.dit = null; } }); jeu.addListener((PlayerEvent.PlayerRespawnEvent e) -> { if (PORTEURS.get(e.getEntity().getUUID()) instanceof Porteur p) { p.vu = null; p.dit = null; p.faim = -1; } });
    }

    // --- le réseau du jeu ----------------------------------------------------------------------------------------------------------------------------
    /** Ce qu'il lit sur sa tenue. genres : un bit par genre qui marche. confort : en %, -1 rien à compenser. */
    public record Etat(boolean porte, int joules, int plein, float pris, float soleil, int degres, int confort, int genres, int radar, int thermique) implements CustomPacketPayload {
        public static final Etat RIEN = new Etat(false, 0, 0, 0, 0, 20, -1, 0, 0, 0); static final Type<Etat> T = new Type<>(Registre.id("tenue")); static final StreamCodec<RegistryFriendlyByteBuf, Etat> C = StreamCodec.of((b, v) -> { b.writeBoolean(v.porte); b.writeVarInt(v.joules); b.writeVarInt(v.plein); b.writeFloat(v.pris); b.writeFloat(v.soleil); b.writeShort(v.degres); b.writeByte(v.confort); b.writeInt(v.genres); b.writeByte(v.radar); b.writeByte(v.thermique); }, b -> new Etat(b.readBoolean(), b.readVarInt(), b.readVarInt(), b.readFloat(), b.readFloat(), b.readShort(), b.readByte(), b.readInt(), b.readByte(), b.readByte()));
        @Override public Type<Etat> type() { return T; } public boolean a(Genre g) { return (genres & 1 << g.ordinal()) != 0; } boolean proche(Etat e) { return e != null && porte == e.porte && plein == e.plein && Math.abs(joules - e.joules) < Math.max(1, plein / 200) && pris == e.pris && soleil == e.soleil && degres == e.degres && confort == e.confort && genres == e.genres && radar == e.radar && thermique == e.thermique; }
    }
    /** Ce que tout le monde voit briller sur lui : un bit par bion et par vêtement, et la lumière de sa lampe. */
    public record Vu(int qui, long[] vifs, int lumiere) implements CustomPacketPayload {
        static final Type<Vu> T = new Type<>(Registre.id("tenue_vue")); static final StreamCodec<RegistryFriendlyByteBuf, Vu> C = StreamCodec.of((b, v) -> { b.writeVarInt(v.qui); for (int i = 0; i < PLACES; i++) b.writeLong(v.vifs[i]); b.writeByte(v.lumiere); }, b -> new Vu(b.readVarInt(), new long[]{b.readLong(), b.readLong(), b.readLong()}, b.readByte()));
        @Override public Type<Vu> type() { return T; } boolean pareil(Vu v) { return v != null && qui == v.qui && lumiere == v.lumiere && Arrays.equals(vifs, v.vifs); }
    }
    /** Un bion porté, pour l'écran. pct : sa charge, -1 s'il n'en a pas. */ public record Ligne(int place, int n, String id, boolean vif, boolean veut, int pct, String non) {}
    public record Liste(List<Ligne> l) implements CustomPacketPayload {
        static final Type<Liste> T = new Type<>(Registre.id("tenue_liste")); static final StreamCodec<RegistryFriendlyByteBuf, Liste> C = StreamCodec.of((b, v) -> b.writeCollection(v.l, (x, m) -> { x.writeByte(m.place); x.writeShort(m.n); x.writeUtf(m.id, 128); x.writeBoolean(m.vif); x.writeBoolean(m.veut); x.writeByte(m.pct); x.writeUtf(m.non, 64); }), b -> new Liste(b.readList(x -> new Ligne(x.readByte(), x.readShort(), x.readUtf(128), x.readBoolean(), x.readBoolean(), x.readByte(), x.readUtf(64)))));
        @Override public Type<Liste> type() { return T; }
    }
    private static void lister(ServerPlayer j, List<Ligne> l) { if (j.connection != null && j.connection.hasChannel(Liste.T)) PacketDistributor.sendToPlayer(j, new Liste(l)); }
    /** quoi : 0 dis-moi ce que je porte, 1 arrête ou relance celui-là, 2 il saute en l'air. */
    public record Geste(int quoi, int place, int n) implements CustomPacketPayload {
        static final Type<Geste> T = new Type<>(Registre.id("tenue_geste")); static final StreamCodec<RegistryFriendlyByteBuf, Geste> C = StreamCodec.of((b, v) -> { b.writeByte(v.quoi); b.writeByte(v.place); b.writeShort(v.n); }, b -> new Geste(b.readByte(), b.readByte(), b.readShort())); @Override public Type<Geste> type() { return T; }
    }
    private static void dire(ServerPlayer j, Porteur p, Etat e, Vu v) {
        if (j.connection == null || !j.connection.hasChannel(Etat.T)) return; if (!e.proche(p.dit)) { p.dit = e; PacketDistributor.sendToPlayer(j, e); } if (!v.pareil(p.vu)) { p.vu = v; PacketDistributor.sendToPlayersTrackingEntityAndSelf(j, v); }
    }
    static List<Ligne> lignes(Porteur p) { List<Ligne> l = new ArrayList<>(); for (Mod m : p.mods) l.add(new Ligne(m.place, m.n, m.p.pose.id(), m.vif, m.veut, m.f.reserve == null ? -1 : (int) Math.round(100 * m.J / m.f.reserve[0]), m.non)); return l; }
    static void geste(ServerPlayer j, Geste g) {
        if (g.quoi == 2) { elan(j); return; } Porteur p = relire(j); if (p == null) { lister(j, List.of()); return; }
        if (g.quoi == 1 && g.place >= 0 && g.place < PLACES) for (Mod m : p.mods) if (m.place == g.place && m.n == g.n && (m.f.genre.charge() || m.f.genre == Genre.DOUZE || m.f.genre == Genre.AIMANT || m.f.genre == Genre.ELAN)) { m.veut = !m.veut; noter(p, g.place, (x, r) -> { if (x.f.reserve != null) r.putInt("J", x.ecrit = (int) x.J); if (x.veut) r.remove(NON); else r.putBoolean(NON, true); }); passer(j, false); }
        lister(j, lignes(p));
    }
    static void brancher(net.neoforged.neoforge.network.registration.PayloadRegistrar r) { var o = r.optional(); o.playToClient(Etat.T, Etat.C, (p, c) -> nexus.client.Tenues.etat(p)); o.playToClient(Vu.T, Vu.C, (p, c) -> nexus.client.Tenues.vu(p)); o.playToClient(Liste.T, Liste.C, (p, c) -> nexus.client.Tenues.liste(p)); o.playToServer(Geste.T, Geste.C, (p, c) -> geste((ServerPlayer) c.player(), p)); }
    private Tenue() {}
}
