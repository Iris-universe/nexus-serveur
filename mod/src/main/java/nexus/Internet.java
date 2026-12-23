package nexus;

import com.google.gson.*;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.time.*;
import java.util.*;
import java.util.concurrent.*;
import javax.net.ssl.*;

/**
 * Les vraies infos : ce que cet univers a le droit d'aller lire dehors, et rien d'autre. `internet` dans univers.json :
 * {"fuseau": "Europe/Zurich", "telephone": "antenne", "page": {"nom": "…", "url": "https://…"},
 *  "sources": {"meteo": {"nom": "Météo", "url": "https://…", "secondes": 600, "donnees": {"pluie": {"nom": "Pluie", "ou": "current.rain", "unite": "mm"}}}}}
 * Un joueur ne choisit jamais une adresse : il lit des valeurs déjà rangées, les mêmes pour tous. Une demande à la fois, sur un fil à part, jamais sur celui du jeu.
 * https seulement, port 443, jamais une adresse de cette machine ni d'un réseau privé : le nom est résolu une fois, vérifié, et c'est à CETTE adresse qu'on se branche.
 */
public final class Internet {
    private static final org.slf4j.Logger JOURNAL = com.mojang.logging.LogUtils.getLogger();
    static final int OCTETS = 65_536, ENTETE = 16_384, SAUTS = 3, PAR_MINUTE = 20, SOURCES = 16, DONNEES = 16, TROP_VIEUX = 3600;
    static long DELAI = 8000; // raccourci par les essais
    record Donnee(String nom, String ou, String unite) {}
    record Source(String id, String nom, URI url, int secondes, Set<String> hotes, Map<String, Donnee> donnees) {}
    /** partout : le téléphone ouvre ses pages même sans antenne. */
    record Regle(ZoneId fuseau, boolean partout, String pageNom, String page, Map<String, Source> sources) { static final Regle BASE = new Regle(ZoneId.systemDefault(), false, "", "", Map.of()); }
    record Valeur(String texte, double nombre, long quand) {}
    static volatile Regle regle = Regle.BASE;

    // --- les réglages de l'univers -------------------------------------------------------------------------------------------
    static Regle lire(JsonObject u) {
        if (!u.has("internet")) return Regle.BASE; JsonObject o = u.getAsJsonObject("internet"); ZoneId z = ZoneId.systemDefault(); Map<String, Source> l = new LinkedHashMap<>();
        if (o.has("fuseau")) try { z = ZoneId.of(o.get("fuseau").getAsString()); } catch (DateTimeException e) { throw new IllegalStateException("internet : fuseau inconnu, par exemple Europe/Zurich"); }
        String t = Univers.texte(o, "telephone", "antenne"), pn = "", p = ""; if (!t.equals("antenne") && !t.equals("partout")) throw new IllegalStateException("internet : telephone = antenne ou partout");
        if (o.has("page")) { JsonObject q = o.getAsJsonObject("page"); p = adresse(q.get("url").getAsString()).toString(); pn = propre(Univers.texte(q, "nom", "Page"), 32); if (p.length() > 256) throw new IllegalStateException("internet : page trop longue"); }
        if (o.has("sources")) for (var e : o.getAsJsonObject("sources").entrySet()) {
            String i = e.getKey(); if (!Univers.NOM.matcher(i).matches() || i.equals("ici") || l.size() >= SOURCES) throw new IllegalStateException("internet : source « " + i + " » refusée (" + SOURCES + " au plus)");
            JsonObject s = e.getValue().getAsJsonObject(); URI a = adresse(s.get("url").getAsString()); Set<String> h = new HashSet<>(Set.of(a.getHost())); for (JsonElement x : Univers.liste(s, "hotes")) h.add(adresse("https://" + x.getAsString() + "/").getHost());
            Map<String, Donnee> d = new LinkedHashMap<>(); JsonObject ds = s.getAsJsonObject("donnees"); if (ds == null || ds.isEmpty() || ds.size() > DONNEES) throw new IllegalStateException("internet : « " + i + " » donne de 1 à " + DONNEES + " donnees");
            for (var x : ds.entrySet()) { if (!Univers.NOM.matcher(x.getKey()).matches()) throw new IllegalStateException("internet : donnée « " + x.getKey() + " » refusée"); JsonObject y = x.getValue().getAsJsonObject(); d.put(x.getKey(), new Donnee(propre(Univers.texte(y, "nom", x.getKey()), 32), Univers.texte(y, "ou", x.getKey()), propre(Univers.texte(y, "unite", ""), 8))); }
            l.put(i, new Source(i, propre(Univers.texte(s, "nom", i), 32), a, Math.clamp(s.has("secondes") ? s.get("secondes").getAsLong() : 600, 60, 86_400), Set.copyOf(h), Collections.unmodifiableMap(d)));
        }
        return new Regle(z, t.equals("partout"), pn, p, Collections.unmodifiableMap(l));
    }
    /** Une adresse qu'on accepte d'écrire : https, un vrai nom de domaine, port 443, sans mot de passe. */
    static URI adresse(String s) {
        URI u; try { u = new URI(s); } catch (URISyntaxException e) { throw new IllegalStateException("adresse illisible : " + s); }
        String h = u.getHost(); if (!"https".equalsIgnoreCase(u.getScheme())) throw new IllegalStateException("https seulement : " + s);
        if (h == null || u.getRawUserInfo() != null || u.getPort() != -1 && u.getPort() != 443) throw new IllegalStateException("un nom de domaine, port 443, sans mot de passe : " + s);
        h = h.toLowerCase(Locale.ROOT); if (!h.matches("([a-z0-9]([a-z0-9-]{0,61}[a-z0-9])?\\.)+[a-z][a-z0-9-]*[a-z0-9]") || h.length() > 253 || h.matches(".*\\.(local|localhost|internal|lan|home|arpa|onion|test|invalid)")) throw new IllegalStateException("adresse locale ou chiffrée refusée : " + s);
        try { return new URI("https", null, h, -1, null, null, null).resolve((u.getRawPath() == null || u.getRawPath().isEmpty() ? "/" : u.getRawPath().replaceAll("^/+", "/")) + (u.getRawQuery() == null ? "" : "?" + u.getRawQuery())); } catch (URISyntaxException e) { throw new IllegalStateException("adresse illisible : " + s); }
    }

    /** Pour le jeu du joueur : cette adresse passe-t-elle les mêmes règles d'écriture ? */
    public static boolean accepte(String s) { try { adresse(s); return true; } catch (IllegalStateException e) { return false; } }

    // --- où on a le droit de se brancher ----------------------------------------------------------------------------------------
    /** Vrai seulement pour une adresse publique, et qui n'est pas celle de cette machine. */
    static boolean publique(InetAddress a) {
        if (a.isAnyLocalAddress() || a.isLoopbackAddress() || a.isLinkLocalAddress() || a.isSiteLocalAddress() || a.isMulticastAddress()) return false;
        byte[] b = a.getAddress(); int x = b[0] & 255, y = b[1] & 255, z = b[2] & 255;
        if (b.length == 4) {
            if (x == 0 || x == 10 || x == 127 || x >= 224 || x == 100 && y >= 64 && y < 128 || x == 169 && y == 254 || x == 172 && y >= 16 && y < 32 || x == 192 && y == 168 || x == 192 && y == 0 && (z == 0 || z == 2) || x == 192 && y == 88 && z == 99 || x == 198 && (y == 18 || y == 19 || y == 51 && z == 100) || x == 203 && y == 0 && z == 113) return false;
        } else if ((x & 0xE0) != 0x20 || x == 0x20 && y == 0x01 && z < 2 || x == 0x20 && y == 0x01 && z == 0x0d && (b[3] & 255) == 0xb8 || x == 0x20 && y == 0x02 || x == 0x3f && y == 0xff) return false; // 2000::/3 seulement, sans les tunnels qui cachent une adresse IPv4
        try { return NetworkInterface.getByInetAddress(a) == null; } catch (SocketException e) { return false; }
    }
    /** Le réseau, remplaçable dans les essais. */
    interface Reseau { InetAddress[] resoudre(String hote) throws IOException; Socket brancher(InetAddress a, String hote, int ms) throws IOException; }
    static final Reseau VRAI = new Reseau() {
        @Override public InetAddress[] resoudre(String h) throws IOException { return InetAddress.getAllByName(h); }
        @Override public Socket brancher(InetAddress a, String h, int ms) throws IOException {
            Socket s = new Socket(Proxy.NO_PROXY); CompletableFuture.delayedExecutor(ms, TimeUnit.MILLISECONDS).execute(() -> { try { s.close(); } catch (IOException e) { /* déjà fermée */ } }); // quoi qu'il arrive, même au milieu de la poignée de main
            try {
                s.connect(new InetSocketAddress(a, 443), ms); s.setSoTimeout(ms); SSLSocket t = (SSLSocket) ((SSLSocketFactory) SSLSocketFactory.getDefault()).createSocket(s, h, 443, true);
                SSLParameters p = t.getSSLParameters(); p.setEndpointIdentificationAlgorithm("HTTPS"); p.setServerNames(List.of(new SNIHostName(h))); t.setSSLParameters(p); t.startHandshake(); return t;
            } catch (IOException | RuntimeException e) { s.close(); throw e; }
        }
    };
    /** Lit cette source : le texte reçu, ou une erreur. Chaque redirection repasse par tous les contrôles, et ne sort pas des hôtes autorisés. */
    static String demander(Source s, Reseau r) throws IOException {
        long fin = System.nanoTime() + DELAI * 1_000_000; URI u = s.url;
        for (int k = 0; k <= SAUTS; k++) {
            if (!s.hotes.contains(u.getHost())) throw new IOException("redirigé vers " + u.getHost() + ", qui n'est pas autorisé");
            InetAddress[] l = r.resoudre(u.getHost()); if (l.length == 0) throw new IOException("nom inconnu"); for (InetAddress a : l) if (!publique(a)) throw new IOException(u.getHost() + " mène à une adresse locale ou privée");
            Reponse p = un(u, l[0], r, fin); if (p.vers == null) return p.corps; URI v; try { v = u.resolve(p.vers); } catch (IllegalArgumentException e) { throw new IOException("redirection illisible"); }
            try { u = adresse(v.toString()); } catch (IllegalStateException e) { throw new IOException("redirection refusée : " + e.getMessage()); }
        }
        throw new IOException("trop de redirections");
    }
    private record Reponse(String corps, String vers) {}
    private static int reste(long fin) throws IOException { long ms = (fin - System.nanoTime()) / 1_000_000; if (ms <= 0) throw new SocketTimeoutException("trop long"); return (int) ms; }
    private static Reponse un(URI u, InetAddress a, Reseau r, long fin) throws IOException {
        try (Socket s = r.brancher(a, u.getHost(), reste(fin))) {
            String q = u.getRawPath() + (u.getRawQuery() == null ? "" : "?" + u.getRawQuery());
            s.getOutputStream().write(("GET " + q + " HTTP/1.1\r\nHost: " + u.getHost() + "\r\nUser-Agent: nexus-minecraft\r\nAccept: application/json\r\nAccept-Encoding: identity\r\nConnection: close\r\n\r\n").getBytes(StandardCharsets.US_ASCII)); s.getOutputStream().flush();
            // chaque lecture a au plus le temps qui reste : une réponse au compte-gouttes ne tient personne
            InputStream brut = s.getInputStream(), i = new BufferedInputStream(new InputStream() {
                @Override public int read() throws IOException { byte[] b = new byte[1]; return read(b, 0, 1) < 0 ? -1 : b[0] & 255; }
                @Override public int read(byte[] b, int o, int n) throws IOException { s.setSoTimeout(reste(fin)); return brut.read(b, o, n); }
            }, 4096);
            int[] lu = {0}; String[] tete = ligne(i, lu).split(" ", 3); if (tete.length < 2 || !tete[0].startsWith("HTTP/1.") || !tete[1].matches("\\d{3}")) throw new IOException("réponse illisible"); int code = Integer.parseInt(tete[1]);
            String vers = null; long long_ = -1; boolean morceaux = false;
            for (String l; !(l = ligne(i, lu)).isEmpty(); ) { int k = l.indexOf(':'); if (k < 1) continue; String n = l.substring(0, k).trim().toLowerCase(Locale.ROOT), v = l.substring(k + 1).trim(); switch (n) { case "location" -> vers = v; case "content-length" -> { if (!v.matches("\\d{1,18}")) throw new IOException("longueur illisible"); long_ = Long.parseLong(v); } case "transfer-encoding" -> { if (!v.equalsIgnoreCase("chunked")) throw new IOException("codage inconnu"); morceaux = true; } case "content-encoding" -> { if (!v.equalsIgnoreCase("identity")) throw new IOException("réponse compressée"); } default -> { } } }
            if (code >= 300 && code < 400 && vers != null) return new Reponse(null, vers); if (code != 200) throw new IOException("code " + code); if (long_ > OCTETS) throw new IOException("réponse trop grosse");
            ByteArrayOutputStream o = new ByteArrayOutputStream();
            if (!morceaux) { byte[] b = i.readNBytes(long_ >= 0 ? (int) long_ : OCTETS + 1); if (long_ > b.length) throw new EOFException("réponse coupée"); o.write(b); }
            else for (int[] e = {0}; ; ) { String t = ligne(i, e).split(";", 2)[0].trim(); if (!t.matches("[0-9a-fA-F]{1,7}")) throw new IOException("morceau illisible"); int n = Integer.parseInt(t, 16); if (n == 0) break; if (o.size() + n > OCTETS) throw new IOException("réponse trop grosse"); byte[] b = i.readNBytes(n); if (b.length < n) throw new EOFException("réponse coupée"); o.write(b); ligne(i, e); }
            if (o.size() > OCTETS) throw new IOException("réponse trop grosse"); return new Reponse(o.toString(StandardCharsets.UTF_8), null);
        }
    }
    private static String ligne(InputStream i, int[] lu) throws IOException { StringBuilder b = new StringBuilder(); for (int c; (c = i.read()) != '\n'; ) { if (c < 0) throw new EOFException("réponse coupée"); if (++lu[0] > ENTETE) throw new IOException("en-tête trop long"); if (c != '\r') b.append((char) c); } return b.toString(); }

    // --- ce qu'on en garde ----------------------------------------------------------------------------------------------------------
    /** Une ligne courte, sans couleurs du jeu ni caractères cachés. */
    static String propre(String s, int n) { StringBuilder b = new StringBuilder(); s.codePoints().filter(c -> c != '§' && !Character.isISOControl(c) && Character.getType(c) != Character.FORMAT && Character.getType(c) != Character.LINE_SEPARATOR && Character.getType(c) != Character.PARAGRAPH_SEPARATOR && Character.getType(c) != Character.SURROGATE).limit(n).forEach(b::appendCodePoint); return b.toString().strip(); }
    /** « current.rain » ou « liste.0.nom » dans la réponse ; null si ce n'est pas là, ou pas une valeur simple. */
    static Valeur valeur(JsonElement e, Donnee d, long t) {
        for (String k : d.ou.split("\\.")) { if (e instanceof JsonObject o) e = o.get(k); else if (e instanceof JsonArray a && k.matches("\\d{1,4}")) e = Integer.parseInt(k) < a.size() ? a.get(Integer.parseInt(k)) : null; else e = null; if (e == null) return null; }
        if (!(e instanceof JsonPrimitive p)) return null; if (p.isBoolean()) return new Valeur(p.getAsBoolean() ? "oui" : "non", p.getAsBoolean() ? 1 : 0, t);
        String s = propre(p.getAsString(), 48); double n = Double.NaN; try { n = Double.parseDouble(s); } catch (NumberFormatException x) { /* un texte */ } if (Double.isInfinite(n)) n = Double.NaN;
        return new Valeur(d.unite.isEmpty() ? s : s + " " + d.unite, n, t);
    }

    // --- quand -------------------------------------------------------------------------------------------------------------------------
    private static final Map<String, Valeur> VALEURS = new ConcurrentHashMap<>();
    private static final Map<String, Long> APRES = new ConcurrentHashMap<>(); private static final Map<String, Integer> RATES = new ConcurrentHashMap<>(); private static final Set<String> ROUTE = ConcurrentHashMap.newKeySet();
    private static ExecutorService fil; private static long minute; private static int faites;
    static Reseau reseau = VRAI;
    static void vider() { if (fil != null) fil.shutdownNow(); fil = null; VALEURS.clear(); APRES.clear(); RATES.clear(); ROUTE.clear(); regle = Regle.BASE; reseau = VRAI; }
    /** Une fois par seconde, seulement si quelqu'un s'en sert et que la grande antenne marche. `apres` est rappelé quand une valeur arrive, sur le fil des demandes. */
    static void tour(Runnable apres) {
        long t = System.currentTimeMillis(); for (Source s : regle.sources.values()) {
            if (t < APRES.getOrDefault(s.id, 0L) || !ROUTE.add(s.id)) continue; if (minute != t / 60_000) { minute = t / 60_000; faites = 0; } if (++faites > PAR_MINUTE) { ROUTE.remove(s.id); return; }
            if (fil == null) fil = Executors.newSingleThreadExecutor(r -> { Thread x = new Thread(r, "nexus-internet"); x.setDaemon(true); return x; }); Reseau r = reseau;
            fil.execute(() -> { chercher(s, r); ROUTE.remove(s.id); apres.run(); });
        }
    }
    static void chercher(Source s, Reseau r) {
        long t = System.currentTimeMillis();
        try {
            JsonElement e = JsonParser.parseString(demander(s, r)); if (regle.sources.get(s.id) != s) return; // l'univers a changé entre-temps
            s.donnees.forEach((k, d) -> { Valeur v = valeur(e, d, t); if (v != null) VALEURS.put(s.id + "." + k, v); else VALEURS.remove(s.id + "." + k); }); RATES.remove(s.id); APRES.put(s.id, t + s.secondes * 1000L);
        } catch (IOException | RuntimeException | StackOverflowError e) {
            // en panne : on redemande de moins en moins souvent, jamais plus vite que prévu
            int n = RATES.merge(s.id, 1, Integer::sum); APRES.put(s.id, t + Math.min(3600, Math.max(60, s.secondes) * (1L << Math.min(n - 1, 5))) * 1000L); if (n == 1 || n % 10 == 0) JOURNAL.info("Source « {} » : {}", s.id, e.toString());
        }
    }
    /** Toutes les données d'ici, dans l'ordre : celles qui manquent aussi. L'heure vraie n'a besoin de personne. */
    static Map<String, Donnee> toutes() { Map<String, Donnee> m = new LinkedHashMap<>(); m.put("ici.heure", new Donnee("Heure", "", "")); for (Source s : regle.sources.values()) s.donnees.forEach((k, d) -> m.put(s.id + "." + k, d)); return m; }
    /** null : inconnue, pas encore arrivée, ou trop vieille pour être vraie. */
    static Valeur valeur(String id) {
        long t = System.currentTimeMillis(); if (id.equals("ici.heure")) { LocalTime h = LocalTime.now(regle.fuseau); return new Valeur(String.format(Locale.ROOT, "%02d:%02d", h.getHour(), h.getMinute()), h.getHour() + h.getMinute() / 60., t); }
        Valeur v = VALEURS.get(id); if (v == null) return null; Source s = regle.sources.get(id.substring(0, Math.max(0, id.indexOf('.')))); return s == null || t - v.quand > Math.max(TROP_VIEUX, 3L * s.secondes) * 1000 ? null : v;
    }
    /** Une autre règle : les valeurs des sources qui n'ont pas changé restent. */
    static void poser(Regle r) { var avant = regle; regle = r; VALEURS.keySet().removeIf(k -> { String i = k.substring(0, k.indexOf('.')); return !Objects.equals(avant.sources.get(i), r.sources.get(i)); }); APRES.keySet().removeIf(i -> !Objects.equals(avant.sources.get(i), r.sources.get(i))); RATES.keySet().removeIf(i -> !r.sources.containsKey(i)); }
    private Internet() {}
}
