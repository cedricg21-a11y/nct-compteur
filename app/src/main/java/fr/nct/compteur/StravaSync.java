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
    public static final String REDIRECT = "nctcompteur://localhost/strava";   // Strava rouvre l'appli avec le code

    public static class R { public String id, name; public double dist, gain; public boolean priv, starred; public int type; public long updated; public double[][] line; }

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
    /** l'autorisation donnée permet-elle d'envoyer des sorties ? */
    public boolean canUpload() { return connected() && p.getString("scope", "").contains("activity:write"); }

    public void setCredentials(String cid, String secret) {
        p.edit().putString("cid", cid.trim()).putString("secret", secret.trim()).remove("refresh").remove("access").apply();
    }

    public void disconnect() {
        p.edit().remove("refresh").remove("access").remove("exp").remove("athId").remove("athName").remove("routes").apply();
        synchronized (routes) { routes.clear(); }
    }

    public void forget() { disconnect(); p.edit().remove("cid").remove("secret").apply(); }

    /** URL d'autorisation à ouvrir dans Chrome ; Strava revient ensuite dans l'appli (voir handleCallback) */
    public String startAuth() {
        busy = false; status = "En attente de l'autorisation dans Chrome…";
        try {
            return "https://www.strava.com/oauth/authorize?client_id=" + URLEncoder.encode(clientId(), "UTF-8")
                    + "&response_type=code&approval_prompt=auto&scope=" + URLEncoder.encode("read,read_all,activity:write", "UTF-8")
                    + "&redirect_uri=" + URLEncoder.encode(REDIRECT, "UTF-8");
        } catch (Exception e) { return ""; }
    }

    /** retour de Strava : nctcompteur://localhost/strava?code=…&scope=… (ou ?error=access_denied) */
    public void handleCallback(final String uri, final Runnable done) {
        busy = true; status = "Connexion à Strava…";
        new Thread(() -> {
            try {
                String code = param(uri, "code"), err = param(uri, "error"), scope = param(uri, "scope");
                if (code == null) status = "Autorisation refusée (" + (err == null ? "?" : err) + ")";
                else {
                    exchange(code);
                    p.edit().putString("scope", scope == null ? "" : scope).apply();
                    status = "Connecté" + (athlete().isEmpty() ? "" : " : " + athlete());
                    if (scope != null && !scope.contains("read_all")) status += " (itinéraires privés non autorisés)";
                }
            } catch (Exception e) {
                Log.w(TAG, "auth", e);
                status = "Échange du code refusé — " + e.getMessage();
            } finally { busy = false; h.post(done); }
        }).start();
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
        if (code >= 400) {
            // détail renvoyé par Strava, ex. {"message":"Bad Request","errors":[{"resource":"Application","field":"client_secret","code":"invalid"}]}
            String det = "";
            try {
                JSONObject e = new JSONObject(sb.toString());
                det = e.optString("message", "");
                JSONArray er = e.optJSONArray("errors");
                if (er != null) for (int i = 0; i < er.length(); i++) {
                    JSONObject x = er.optJSONObject(i);
                    if (x != null) det += " · " + x.optString("field", x.optString("resource", "")) + " " + x.optString("code", "");
                }
            } catch (Exception ignored) {}
            Log.w(TAG, "HTTP " + code + " " + sb);
            if (code == 429) throw new Exception("trop de requêtes, réessaie dans 15 min");
            throw new Exception("Strava " + code + (det.isEmpty() ? "" : " : " + det));
        }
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
    public java.util.function.Consumer<String> onError;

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
                status = (routes.isEmpty() ? "Liste des itinéraires impossible — " : "Liste non mise à jour — ") + e.getMessage();
                h.post(() -> { if (onError != null) onError.accept(status); });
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
            JSONObject mp = o.optJSONObject("map");
            String poly = mp == null ? "" : mp.optString("summary_polyline", "");
            try { if (!poly.isEmpty()) r.line = Route.decodePolyline(poly); } catch (Exception ignored) {}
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
        // tracés de démo : différentes orientations par rapport au vent
        int[] ff = {1000, 2500, 400, 1600};
        for (int i = 0; i < routes.size() && i < 4; i++) {
            Route rr = Route.demo(ff[i], 0);
            if (i == 1) rr = rr.reversed();
            double[][] o = Dash.simplify(rr);
            routes.get(i).line = new double[][]{o[0], o[1]};
        }
        p.edit().putString("cid", "0").putString("secret", "x").putString("refresh", "x").putString("athName", "Cédric Guerin").apply();
        status = "Cédric Guerin · 4 itinéraires";
    }

    // ------------------------------------------------------------------ envoi des sorties (.fit)
    public volatile String upStatus = "";
    private volatile boolean uploading;

    public boolean sent(String file) { return file != null && p.getString("sent", "{}").contains("\"" + new File(file).getName() + "\""); }

    private void markSent(File f, long act) {
        try { JSONObject o = new JSONObject(p.getString("sent", "{}")); o.put(f.getName(), act); p.edit().putString("sent", o.toString()).apply(); } catch (Exception ignored) {}
    }

    private java.util.Set<String> pending() { return new java.util.HashSet<>(p.getStringSet("pending", new java.util.HashSet<>())); }
    private void setPending(java.util.Set<String> s) { p.edit().putStringSet("pending", s).apply(); }
    public boolean hasPending() { return !pending().isEmpty(); }

    /** envoie la sortie sur Strava ; en cas d'absence de réseau elle est mise en attente */
    public void upload(final File f, final Runnable done) {
        if (f == null || !f.exists()) { upStatus = "Fichier introuvable"; h.post(done); return; }
        if (!canUpload()) { upStatus = connected() ? "Autorisation d'envoi à donner (Menu › Sortie)" : "Strava non connecté"; h.post(done); return; }
        if (sent(f.getAbsolutePath())) { upStatus = "Déjà sur Strava ✓"; h.post(done); return; }
        if (uploading) return;
        uploading = true; upStatus = "Envoi sur Strava…";
        h.post(done);
        new Thread(() -> {
            try { upStatus = doUpload(f); }
            catch (java.io.IOException e) {
                java.util.Set<String> pe = pending(); pe.add(f.getAbsolutePath()); setPending(pe);
                upStatus = "Pas de réseau : envoi automatique plus tard";
            } catch (Exception e) {
                Log.w(TAG, "upload", e);
                upStatus = "Envoi refusé : " + e.getMessage();
            } finally { uploading = false; h.post(done); }
        }).start();
    }

    private String doUpload(File f) throws Exception {
        String bnd = "----nct" + System.currentTimeMillis();
        HttpURLConnection c = (HttpURLConnection) new URL("https://www.strava.com/api/v3/uploads").openConnection();
        c.setRequestMethod("POST"); c.setDoOutput(true); c.setConnectTimeout(15000); c.setReadTimeout(60000);
        c.setRequestProperty("Authorization", "Bearer " + token());
        c.setRequestProperty("Content-Type", "multipart/form-data; boundary=" + bnd);
        try (OutputStream o = c.getOutputStream()) {
            String[][] fields = {{"data_type", "fit"}, {"external_id", f.getName()}};
            for (String[] fd : fields)
                o.write(("--" + bnd + "\r\nContent-Disposition: form-data; name=\"" + fd[0] + "\"\r\n\r\n" + fd[1] + "\r\n").getBytes("UTF-8"));
            o.write(("--" + bnd + "\r\nContent-Disposition: form-data; name=\"file\"; filename=\"" + f.getName() + "\"\r\nContent-Type: application/octet-stream\r\n\r\n").getBytes("UTF-8"));
            try (java.io.FileInputStream in = new java.io.FileInputStream(f)) { byte[] b = new byte[16384]; int k; while ((k = in.read(b)) > 0) o.write(b, 0, k); }
            o.write(("\r\n--" + bnd + "--\r\n").getBytes("UTF-8"));
        }
        JSONObject up = new JSONObject(read(c));
        long id = up.optLong("id");
        for (int i = 0; i < 30; i++) {
            String err = up.optString("error", "");
            if (!err.isEmpty() && !err.equals("null")) {
                if (err.toLowerCase(java.util.Locale.ROOT).contains("duplicate")) { markSent(f, 0); dropPending(f); return "Déjà sur Strava ✓"; }
                dropPending(f);
                throw new Exception(err);
            }
            long act = up.optLong("activity_id", 0);
            if (act > 0) { markSent(f, act); dropPending(f); return "Envoyée sur Strava ✓"; }
            Thread.sleep(2000);
            up = new JSONObject(read(get("/uploads/" + id)));
        }
        markSent(f, 0); dropPending(f);
        return "Envoyée, Strava la traite encore ✓";
    }

    private void dropPending(File f) { java.util.Set<String> pe = pending(); if (pe.remove(f.getAbsolutePath())) setPending(pe); }

    /** renvoie les sorties en attente (appelé régulièrement quand il y a du réseau) */
    public void retryPending(final Runnable done) {
        if (uploading || !canUpload()) return;
        java.util.Set<String> pe = pending();
        if (pe.isEmpty()) return;
        File f = new File(pe.iterator().next());
        if (!f.exists()) { dropPending(f); return; }
        upload(f, done);
    }
}
