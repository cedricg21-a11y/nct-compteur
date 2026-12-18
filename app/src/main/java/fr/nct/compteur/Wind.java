package fr.nct.compteur;

import android.content.Context;
import android.content.SharedPreferences;
import android.util.Log;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.Locale;

/**
 * Prévision de vent heure par heure (Open-Meteo, gratuit, sans clé).
 * Téléchargée dès qu'une connexion est disponible (wifi maison, partage de connexion),
 * conservée en cache : le vent reste disponible hors ligne pendant la sortie.
 */
public class Wind {
    private static final String TAG = "NCT-WIND";
    private final SharedPreferences prefs;
    private long[] times = new long[0];
    private double[] spd = new double[0], dir = new double[0], gust = new double[0], temp = new double[0], rainP = new double[0], rainMm = new double[0], app = new double[0];
    private long fetchedAt = 0, lastTry = 0;
    private volatile boolean busy;

    public Wind(Context c) {
        prefs = c.getSharedPreferences("wind", Context.MODE_PRIVATE);
        try {
            String js = prefs.getString("json", "{}");
            parse(new JSONObject(js));
            fetchedAt = js.contains("apparent_temperature") ? prefs.getLong("at", 0) : 0; // ancien cache sans température : on recharge
            if (prefs.contains("lat")) { fLat = prefs.getFloat("lat", 0); fLon = prefs.getFloat("lon", 0); }
        } catch (Exception ignored) {}
    }

    private double fLat = Double.NaN, fLon = Double.NaN;

    /**
     * à appeler régulièrement : télécharge si la prévision a plus d'une heure, ou si on s'est éloigné
     * de plus de 20 km du point de prévision (essai au plus toutes les 5 min, sans réseau rien ne se passe).
     */
    public void maybeRefresh(final double lat, final double lon) {
        long now = System.currentTimeMillis();
        boolean far = !Double.isNaN(fLat) && distKm(lat, lon, fLat, fLon) > 20;
        if (busy || now - lastTry < 5 * 60000L) return;
        if (now - fetchedAt < 60 * 60000L && !far) return;
        lastTry = now; busy = true;
        new Thread(() -> {
            try {
                String u = String.format(Locale.US, "https://api.open-meteo.com/v1/forecast?latitude=%.3f&longitude=%.3f"
                        + "&hourly=wind_speed_10m,wind_direction_10m,wind_gusts_10m,temperature_2m,apparent_temperature,precipitation_probability,precipitation&wind_speed_unit=kmh&timeformat=unixtime&forecast_days=2", lat, lon);
                HttpURLConnection c = (HttpURLConnection) new URL(u).openConnection();
                c.setConnectTimeout(8000); c.setReadTimeout(8000);
                StringBuilder sb = new StringBuilder();
                try (BufferedReader r = new BufferedReader(new InputStreamReader(c.getInputStream()))) {
                    String l; while ((l = r.readLine()) != null) sb.append(l);
                }
                JSONObject o = new JSONObject(sb.toString());
                parse(o);
                fetchedAt = System.currentTimeMillis();
                fLat = lat; fLon = lon;
                prefs.edit().putFloat("lat", (float) lat).putFloat("lon", (float) lon).apply();
                prefs.edit().putString("json", sb.toString()).putLong("at", fetchedAt).apply();
                Log.i(TAG, "prévision vent mise à jour");
            } catch (Exception e) {
                Log.w(TAG, "pas de réseau pour le vent : " + e.getMessage());
            } finally { busy = false; }
        }).start();
    }

    static double distKm(double a1, double o1, double a2, double o2) {
        double dl = Math.toRadians(a2 - a1), dn = Math.toRadians(o2 - o1);
        double h = Math.sin(dl / 2) * Math.sin(dl / 2) + Math.cos(Math.toRadians(a1)) * Math.cos(Math.toRadians(a2)) * Math.sin(dn / 2) * Math.sin(dn / 2);
        return 12742 * Math.asin(Math.sqrt(h));
    }

    private synchronized void parse(JSONObject o) throws Exception {
        JSONObject h = o.optJSONObject("hourly");
        if (h == null) return;
        JSONArray t = h.getJSONArray("time"), s = h.getJSONArray("wind_speed_10m"), d = h.getJSONArray("wind_direction_10m"), g = h.getJSONArray("wind_gusts_10m");
        JSONArray ap = h.optJSONArray("apparent_temperature");
        JSONArray tp = h.optJSONArray("temperature_2m"), pp = h.optJSONArray("precipitation_probability"), pm = h.optJSONArray("precipitation");
        int n = t.length();
        long[] tt = new long[n]; double[] ss = new double[n], dd = new double[n], gg = new double[n], te = new double[n];
        for (int i = 0; i < n; i++) { tt[i] = t.getLong(i) * 1000; ss[i] = s.optDouble(i, 0); dd[i] = d.optDouble(i, 0); gg[i] = g.optDouble(i, 0); te[i] = tp != null ? tp.optDouble(i, Double.NaN) : Double.NaN; }
        double[] rp = new double[n], rm = new double[n];
        for (int i = 0; i < n; i++) { rp[i] = pp != null ? pp.optDouble(i, 0) : 0; rm[i] = pm != null ? pm.optDouble(i, 0) : 0; }
        double[] aa = new double[n];
        for (int i = 0; i < n; i++) aa[i] = ap != null ? ap.optDouble(i, Double.NaN) : Double.NaN;
        times = tt; spd = ss; dir = dd; gust = gg; temp = te; rainP = rp; rainMm = rm; app = aa;
    }

    /** {direction d'où vient le vent (°), vitesse km/h, rafales km/h, âge de la prévision en min, température de l'air, température ressentie} ou null */
    public synchronized float[] now() {
        long t = System.currentTimeMillis();
        int n = times.length;
        if (n < 2 || t < times[0] || t > times[n - 1]) return null;
        int i = 0; while (i < n - 2 && times[i + 1] < t) i++;
        double k = (t - times[i]) / (double) (times[i + 1] - times[i]);
        // interpolation circulaire de la direction
        double a = Math.toRadians(dir[i]), b = Math.toRadians(dir[i + 1]);
        double x = (1 - k) * Math.cos(a) + k * Math.cos(b), y = (1 - k) * Math.sin(a) + k * Math.sin(b);
        double d = (Math.toDegrees(Math.atan2(y, x)) + 360) % 360;
        return new float[]{(float) d, (float) (spd[i] + (spd[i + 1] - spd[i]) * k), (float) (gust[i] + (gust[i + 1] - gust[i]) * k),
                (System.currentTimeMillis() - fetchedAt) / 60000f,
                temp.length == n ? (float) (temp[i] + (temp[i + 1] - temp[i]) * k) : Float.NaN,
                app.length == n && !Double.isNaN(app[i]) ? (float) (app[i] + (app[i + 1] - app[i]) * k) : Float.NaN};
    }

    /** prévision à l'heure t (ms) : {dir, vitesse, rafales, temp, proba pluie %, pluie mm, ressenti} ou null */
    public synchronized double[] at(long t) {
        int n = times.length;
        if (n < 2 || t < times[0] || t > times[n - 1]) return null;
        int i = 0; while (i < n - 2 && times[i + 1] < t) i++;
        int j = (t - times[i] < times[i + 1] - t) ? i : i + 1;
        return new double[]{dir[j], spd[j], gust[j], temp.length == n ? temp[j] : Double.NaN,
                rainP.length == n ? rainP[j] : 0, rainMm.length == n ? rainMm[j] : 0, app.length == n ? app[j] : Double.NaN};
    }

    /** minutes avant la première heure pluvieuse (proba ≥ seuil et ≥ 0,3 mm) dans l'horizon donné, -1 si aucune ; [1] = proba */
    public synchronized int[] rainAhead(int horizonMin, int minProb) {
        long t0 = System.currentTimeMillis();
        for (int m = 0; m <= horizonMin; m += 15) {
            double[] f = at(t0 + m * 60000L);
            if (f != null && f[4] >= minProb && f[5] >= 0.3) return new int[]{m, (int) f[4]};
        }
        return new int[]{-1, 0};
    }

    /** heure (ms) jusqu'à laquelle il reste sec (proba < 50 %) dans les 8 h, ou -1 si sec tout du long */
    public synchronized long dryUntil() {
        int[] r = rainAhead(8 * 60, 50);
        return r[0] < 0 ? -1 : System.currentTimeMillis() + r[0] * 60000L;
    }

    /** heure de la prévision (ms), 0 si aucune */
    public long fetchedAt() { return fetchedAt; }

    /** prévision factice pour le mode démo (captures) */
    public synchronized void demo() {
        int n = 30; long t0 = (System.currentTimeMillis() / 3600000L) * 3600000L - 3600000L;
        times = new long[n]; spd = new double[n]; dir = new double[n]; gust = new double[n]; temp = new double[n]; rainP = new double[n]; rainMm = new double[n]; app = new double[n];
        for (int i = 0; i < n; i++) {
            times[i] = t0 + i * 3600000L; dir[i] = 315 + i * 3; spd[i] = 16 + 8 * Math.sin(i / 4.0) + i * 0.4; gust[i] = spd[i] * 1.45;
            temp[i] = 9 + 3 * Math.sin((i - 2) / 4.0); app[i] = temp[i] - 3.5 - spd[i] / 12;
            rainP[i] = i > 6 && i < 11 ? 60 + (i - 6) * 5 : 5; rainMm[i] = rainP[i] > 50 ? 0.8 : 0;
        }
        fetchedAt = System.currentTimeMillis();
    }
}
