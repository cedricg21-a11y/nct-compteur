package fr.nct.compteur;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.URL;
import java.net.URLEncoder;
import java.util.ArrayList;
import java.util.List;

/**
 * Itinéraires Strava : autorisation OAuth (Chrome + petit serveur local sur le compteur pour recevoir le code),
 * liste des itinéraires de l'athlète, export GPX. Les identifiants de l'appli API restent sur le compteur.
 */
public class StravaSync {
    private static final String TAG = "NCT-STRAVA";
    public static final int PORT = 8723;
    public static final String REDIRECT = "http://localhost:" + PORT + "/strava";

    public static class R { public String id, name; public double dist, gain; public boolean priv, starred; public int type; public long updated; }

    private final SharedPreferences p;
    private final Handler h = new Handler(Looper.getMainLooper());
    public volatile String status = "";
    public volatile boolean busy;
    public final List<R> routes = new ArrayList<>();
    private ServerSocket server;

    public StravaSync(Context c) {
        p = c.getSharedPreferences("strava", Context.MODE_PRIVATE);
        try { parseList(new JSONArray(p.getString("routes", "[]"))); } catch (Exception ignored) {}
    }

    public boolean configured() { return !p.getString("cid", "").isEmpty() && !p.getString("secret", "").isEmpty(); }
    public boolean connected() { return !p.getString("refresh", "").isEmpty(); }
    public String athlete() { return p.getString("athName", ""); }
    public String clientId() { return p.getString("cid", ""); }
    public String secret() { return p.getString("secret", ""); }

    public void setCredentials(String cid, String secret) {
        p.edit().putString("cid", cid.trim()).putString("secret", secret.trim()).remove("refresh").remove("access").apply();
    }

    public void disconnect() {
        p.edit().remove("refresh").remove("access").remove("exp").remove("athId").remove("athName").remove("routes").apply();
        synchronized (routes) { routes.clear(); }
    }

    public void forget() { disconnect(); p.edit().remove("cid").remove("secret").apply(); }

    /** URL d'autorisation à ouvrir dans Chrome ; démarre le serveur local qui attend le retour */
    public String startAuth(final Runnable done) {
        stopServer();
        busy = true; status = "En attente de l'autorisation dans Chrome…";
        new Thread(() -> {
            try {
                // écoute sur toutes les adresses (localhost peut viser ::1 en IPv6 ou 127.0.0.1)
                server = new ServerSocket();
                server.setReuseAddress(true);
                server.bind(new java.net.InetSocketAddress(PORT), 4);
                Log.i(TAG, "serveur local prêt sur le port " + PORT);
                server.setSoTimeout(10 * 60000);
                while (true) {
                    try (Socket s = server.accept()) {
                        BufferedReader in = new BufferedReader(new InputStreamReader(s.getInputStream()));
                        String line = in.readLine();
                        Log.i(TAG, "requête : " + line);
                        if (!s.getInetAddress().isLoopbackAddress()) { reply(s, 404, "…"); continue; }
                        if (line == null || !line.contains("/strava")) { reply(s, 404, "…"); continue; }
                        String q = line.split(" ")[1];
                        String code = param(q, "code"), err = param(q, "error"), scope = param(q, "scope");
                        if (code == null) {
                            reply(s, 200, page("Autorisation refusée", "Reviens dans NCT Compteur pour réessayer."));
                            status = "Autorisation refusée (" + (err == null ? "?" : err) + ")";
                        } else {
                            exchange(code);
                            boolean all = scope != null && scope.contains("read_all");
                            reply(s, 200, page("Connecté à Strava ✓", "Tu peux revenir dans NCT Compteur."
                                    + (all ? "" : "<br><br>Sans « voir les données privées », tes itinéraires privés n'apparaîtront pas.")));
                            status = "Connecté" + (athlete().isEmpty() ? "" : " : " + athlete());
                        }
                        break;
                    }
                }
            } catch (Exception e) {
                Log.w(TAG, "auth", e);
                status = "Échec de la connexion : " + e.getMessage();
            } finally {
                stopServer(); busy = false;
                h.post(done);
            }
        }).start();
        try {
            return "https://www.strava.com/oauth/authorize?client_id=" + URLEncoder.encode(clientId(), "UTF-8")
                    + "&response_type=code&approval_prompt=auto&scope=" + URLEncoder.encode("read,read_all", "UTF-8")
                    + "&redirect_uri=" + URLEncoder.encode(REDIRECT, "UTF-8");
        } catch (Exception e) { return ""; }
    }

    private void stopServer() { try { if (server != null) server.close(); } catch (Exception ignored) {} server = null; }

    private static String param(String q, String k) {
        int i = q.indexOf('?'); if (i < 0) return null;
        for (String kv : q.substring(i + 1).split("&")) {
            int e = kv.indexOf('=');
            if (e > 0 && kv.substring(0, e).equals(k)) try { return java.net.URLDecoder.decode(kv.substring(e + 1), "UTF-8"); } catch (Exception ex) { return null; }
        }
        return null;
    }

    private static String page(String t, String d) {
        return "<!doctype html><html><head><meta charset='utf-8'><meta name='viewport' content='width=device-width'>"
                + "<style>body{background:#090e14;color:#eef3f7;font-family:sans-serif;text-align:center;padding:60px 20px}"
                + "h1{color:#00e5c8;font-size:30px}p{color:#9aa8b6;font-size:18px}</style></head><body><h1>" + t + "</h1><p>" + d + "</p></body></html>";
    }

    private static void reply(Socket s, int code, String body) throws Exception {
        byte[] b = body.getBytes("UTF-8");
        OutputStream o = s.getOutputStream();
        o.write(("HTTP/1.1 " + code + " OK\r\nContent-Type: text/html; charset=utf-8\r\nContent-Length: " + b.length + "\r\nConnection: close\r\n\r\n").getBytes("UTF-8"));
        o.write(b); o.flush();
    }

    // ------------------------------------------------------------------ jetons
    private void exchange(String code) throws Exception {
        JSONObject o = post("client_id=" + enc(clientId()) + "&client_secret=" + enc(p.getString("secret", "")) + "&code=" + enc(code) + "&grant_type=authorization_code");
        saveTokens(o);
        JSONObject a = o.optJSONObject("athlete");
        if (a != null) p.edit().putLong("athId", a.optLong("id")).putString("athName", (a.optString("firstname") + " " + a.optString("lastname")).trim()).apply();
    }

    private String token() throws Exception {
        long exp = p.getLong("exp", 0);
        if (System.currentTimeMillis() / 1000 < exp - 300 && !p.getString("access", "").isEmpty()) return p.getString("access", "");
        JSONObject o = post("client_id=" + enc(clientId()) + "&client_secret=" + enc(p.getString("secret", "")) + "&grant_type=refresh_token&refresh_token=" + enc(p.getString("refresh", "")));
        saveTokens(o);
        return p.getString("access", "");
    }

    private void saveTokens(JSONObject o) throws Exception {
        if (!o.has("access_token")) throw new Exception(o.optString("message", "réponse inattendue"));
        p.edit().putString("access", o.getString("access_token")).putString("refresh", o.optString("refresh_token", p.getString("refresh", "")))
                .putLong("exp", o.optLong("expires_at")).apply();
    }

    private static String enc(String s) throws Exception { return URLEncoder.encode(s, "UTF-8"); }

    private JSONObject post(String body) throws Exception {
        HttpURLConnection c = (HttpURLConnection) new URL("https://www.strava.com/oauth/token").openConnection();
        c.setRequestMethod("POST"); c.setDoOutput(true); c.setConnectTimeout(10000); c.setReadTimeout(15000);
        c.setRequestProperty("Content-Type", "application/x-www-form-urlencoded");
        try (OutputStream o = c.getOutputStream()) { o.write(body.getBytes("UTF-8")); }
        return new JSONObject(read(c));
    }

    private static String read(HttpURLConnection c) throws Exception {
        int code = c.getResponseCode();
        InputStream in = code >= 400 ? c.getErrorStream() : c.getInputStream();
        StringBuilder sb = new StringBuilder();
        if (in != null) try (BufferedReader r = new BufferedReader(new InputStreamReader(in, "UTF-8"))) { String l; while ((l = r.readLine()) != null) sb.append(l).append('\n'); }
        if (code == 401) throw new Exception("accès refusé par Strava (reconnecte-toi)");
        if (code == 429) throw new Exception("trop de requêtes, réessaie dans 15 min");
        if (code >= 400) throw new Exception("erreur Strava " + code);
        return sb.toString();
    }

    private HttpURLConnection get(String path) throws Exception {
        HttpURLConnection c = (HttpURLConnection) new URL("https://www.strava.com/api/v3" + path).openConnection();
        c.setConnectTimeout(10000); c.setReadTimeout(20000);
        c.setRequestProperty("Authorization", "Bearer " + token());
        return c;
    }

    // ------------------------------------------------------------------ itinéraires
    public boolean demoMode;

    public void refresh(final Runnable done) {
        if (busy || demoMode) return;
        busy = true; status = "Récupération de tes itinéraires…";
        new Thread(() -> {
            try {
                long ath = p.getLong("athId", 0);
                if (ath == 0) {
                    JSONObject me = new JSONObject(read(get("/athlete")));
                    ath = me.optLong("id");
                    p.edit().putLong("athId", ath).putString("athName", (me.optString("firstname") + " " + me.optString("lastname")).trim()).apply();
                }
                JSONArray all = new JSONArray();
                for (int page = 1; page <= 5; page++) {
                    JSONArray a = new JSONArray(read(get("/athletes/" + ath + "/routes?per_page=100&page=" + page)));
                    for (int i = 0; i < a.length(); i++) all.put(a.get(i));
                    if (a.length() < 100) break;
                }
                p.edit().putString("routes", all.toString()).apply();
                parseList(all);
                status = athlete() + " · " + routes.size() + " itinéraire" + (routes.size() > 1 ? "s" : "");
            } catch (Exception e) {
                Log.w(TAG, "liste", e);
                status = routes.isEmpty() ? "Pas de connexion à Strava : " + e.getMessage() : "Hors ligne : liste enregistrée (" + e.getMessage() + ")";
            } finally { busy = false; h.post(done); }
        }).start();
    }

    private void parseList(JSONArray a) {
        List<R> out = new ArrayList<>();
        for (int i = 0; i < a.length(); i++) {
            JSONObject o = a.optJSONObject(i);
            if (o == null) continue;
            R r = new R();
            r.id = o.optString("id_str", String.valueOf(o.optLong("id")));
            r.name = o.optString("name", "Itinéraire");
            r.dist = o.optDouble("distance", 0); r.gain = o.optDouble("elevation_gain", 0);
            r.priv = o.optBoolean("private"); r.starred = o.optBoolean("starred"); r.type = o.optInt("type", 1);
            out.add(r);
        }
        // favoris d'abord, puis l'ordre de Strava (les plus récents)
        java.util.Collections.sort(out, (x, y) -> Boolean.compare(y.starred, x.starred));
        synchronized (routes) { routes.clear(); routes.addAll(out); }
    }

    public static File fileFor(R r) {
        return new File(android.os.Environment.getExternalStorageDirectory(), "NCT/routes/strava-" + r.id + ".gpx");
    }

    /** télécharge l'itinéraire en GPX dans NCT/routes ; done reçoit le fichier ou null */
    public void download(final R r, final java.util.function.Consumer<File> done) {
        if (busy) return;
        busy = true; status = "Téléchargement de « " + r.name + " »…";
        new Thread(() -> {
            File f = fileFor(r);
            try {
                HttpURLConnection c = get("/routes/" + r.id + "/export_gpx");
                if (c.getResponseCode() >= 400) { read(c); }
                f.getParentFile().mkdirs();
                File tmp = new File(f.getAbsolutePath() + ".part");
                try (InputStream in = c.getInputStream(); FileOutputStream o = new FileOutputStream(tmp)) {
                    byte[] b = new byte[16384]; int k; while ((k = in.read(b)) > 0) o.write(b, 0, k);
                }
                if (!tmp.renameTo(f)) throw new Exception("écriture impossible");
                status = "« " + r.name + " » téléchargé";
            } catch (Exception e) {
                Log.w(TAG, "gpx", e);
                status = "Téléchargement impossible : " + e.getMessage();
                f = null;
            } finally {
                busy = false;
                final File ff = f;
                h.post(() -> done.accept(ff));
            }
        }).start();
    }

    /** démo (captures) : faux compte et fausse liste */
    public void demo() {
        demoMode = true;
        String js = "[{\"id_str\":\"1\",\"name\":\"Boucle du Pays d'Auge\",\"distance\":62400,\"elevation_gain\":640,\"starred\":true,\"type\":1},"
                + "{\"id_str\":\"2\",\"name\":\"Col de la Croix-Rouge\",\"distance\":88100,\"elevation_gain\":1120,\"private\":true,\"type\":1},"
                + "{\"id_str\":\"3\",\"name\":\"Sortie café Lisieux\",\"distance\":31500,\"elevation_gain\":280,\"type\":1},"
                + "{\"id_str\":\"4\",\"name\":\"Tour de la Côte Fleurie\",\"distance\":104300,\"elevation_gain\":1350,\"type\":1}]";
        try { parseList(new JSONArray(js)); } catch (Exception ignored) {}
        p.edit().putString("cid", "0").putString("secret", "x").putString("refresh", "x").putString("athName", "Cédric Guerin").apply();
        status = "Cédric Guerin · 4 itinéraires";
    }
}
