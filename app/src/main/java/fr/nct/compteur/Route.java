package fr.nct.compteur;

import java.io.File;
import java.io.FileInputStream;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;

/**
 * Parcours GPX : lecture, rééchantillonnage tous les 10 m, virages, montées, suivi de la position
 * (recalage sur le tracé, distance restante, hors parcours).
 */
public class Route {
    public static final double STEP = 10;           // m entre deux points rééchantillonnés

    public String name = "Parcours", path = "";
    public double[] lat, lon, ele, dist;            // points rééchantillonnés
    public int n;
    public double length, gain;
    public boolean hasEle;
    public final List<Turn> turns = new ArrayList<>();
    public final List<Climb> climbs = new ArrayList<>();

    public static class Turn { public double d, angle; }     // angle > 0 : à droite
    public static class Climb { public double d0, d1, gain, avg, max; public int no; }

    // ------------------------------------------------------------------ suivi
    public int idx = 0;               // point le plus proche sur le tracé
    public double along = 0;          // distance parcourue sur le tracé (m)
    public double off = 0;            // écart au tracé (m)
    public boolean offRoute;          // écart confirmé
    private int offCount = 0;
    public double rejoinBearing = 0;  // cap vers le point du tracé le plus proche
    public boolean started;

    // ------------------------------------------------------------------ lecture
    public static Route load(File f) throws Exception {
        try (InputStream in = new FileInputStream(f)) {
            Route r = parse(in);
            r.path = f.getAbsolutePath();
            if (r.name == null || r.name.trim().isEmpty() || r.name.equals("Parcours")) r.name = f.getName().replaceAll("(?i)\\.gpx$", "").replace('_', ' ');
            return r;
        }
    }

    static Route parse(InputStream in) throws Exception {
        org.xmlpull.v1.XmlPullParser x = android.util.Xml.newPullParser();
        x.setFeature(org.xmlpull.v1.XmlPullParser.FEATURE_PROCESS_NAMESPACES, false);
        x.setInput(in, null);
        List<double[]> pts = new ArrayList<>();
        String name = null; boolean inPt = false; double la = 0, lo = 0, el = Double.NaN; boolean inTrkName = false;
        int ev;
        while ((ev = x.next()) != org.xmlpull.v1.XmlPullParser.END_DOCUMENT) {
            if (ev == org.xmlpull.v1.XmlPullParser.START_TAG) {
                String t = strip(x.getName());
                if (t.equals("trkpt") || t.equals("rtept")) {
                    inPt = true; el = Double.NaN;
                    la = Double.parseDouble(x.getAttributeValue(null, "lat"));
                    lo = Double.parseDouble(x.getAttributeValue(null, "lon"));
                } else if (t.equals("ele") && inPt) {
                    try { el = Double.parseDouble(x.nextText().trim()); } catch (Exception ignored) {}
                } else if (t.equals("name") && !inPt && name == null) {
                    inTrkName = true;
                    try { name = x.nextText().trim(); } catch (Exception ignored) {}
                }
            } else if (ev == org.xmlpull.v1.XmlPullParser.END_TAG) {
                String t = strip(x.getName());
                if ((t.equals("trkpt") || t.equals("rtept")) && inPt) { pts.add(new double[]{la, lo, el}); inPt = false; }
            }
        }
        if (pts.size() < 2) throw new Exception("pas de points dans le fichier");
        Route r = fromPoints(pts);
        if (name != null && !name.isEmpty()) r.name = name;
        return r;
    }

    private static String strip(String t) { int i = t.indexOf(':'); return i >= 0 ? t.substring(i + 1) : t; }

    /** construit le parcours à partir de points {lat, lon, alt} */
    public static Route fromPoints(List<double[]> pts) {
        Route r = new Route();
        // rééchantillonnage tous les 10 m
        ArrayList<double[]> out = new ArrayList<>();
        out.add(pts.get(0));
        double carry = 0;
        boolean anyEle = false;
        for (double[] p : pts) if (!Double.isNaN(p[2])) { anyEle = true; break; }
        double lastEle = Double.NaN;
        for (int i = 1; i < pts.size(); i++) {
            double[] a = pts.get(i - 1), b = pts.get(i);
            double seg = dm(a[0], a[1], b[0], b[1]);
            if (seg < 0.01) continue;
            double pos = STEP - carry;
            while (pos <= seg) {
                double k = pos / seg;
                double e = Double.isNaN(a[2]) || Double.isNaN(b[2]) ? (Double.isNaN(a[2]) ? b[2] : a[2]) : a[2] + (b[2] - a[2]) * k;
                out.add(new double[]{a[0] + (b[0] - a[0]) * k, a[1] + (b[1] - a[1]) * k, e});
                pos += STEP;
            }
            carry = seg - (pos - STEP);
        }
        double[] lastP = pts.get(pts.size() - 1);
        if (carry > 2) out.add(lastP);
        r.n = out.size();
        r.lat = new double[r.n]; r.lon = new double[r.n]; r.ele = new double[r.n]; r.dist = new double[r.n];
        for (int i = 0; i < r.n; i++) {
            double[] p = out.get(i);
            r.lat[i] = p[0]; r.lon[i] = p[1];
            if (!Double.isNaN(p[2])) lastEle = p[2];
            r.ele[i] = Double.isNaN(p[2]) ? (Double.isNaN(lastEle) ? 0 : lastEle) : p[2];
            r.dist[i] = i == 0 ? 0 : r.dist[i - 1] + dm(r.lat[i - 1], r.lon[i - 1], r.lat[i], r.lon[i]);
        }
        r.hasEle = anyEle;
        r.length = r.dist[r.n - 1];
        // lissage de l'altitude sur ±50 m
        if (anyEle) {
            double[] sm = new double[r.n];
            for (int i = 0; i < r.n; i++) {
                double s = 0; int c = 0;
                for (int j = Math.max(0, i - 5); j <= Math.min(r.n - 1, i + 5); j++) { s += r.ele[j]; c++; }
                sm[i] = s / c;
            }
            r.ele = sm;
            double g = 0; for (int i = 1; i < r.n; i++) if (r.ele[i] > r.ele[i - 1]) g += r.ele[i] - r.ele[i - 1];
            r.gain = g;
        }
        r.findTurns();
        if (anyEle) r.findClimbs();
        return r;
    }

    // ------------------------------------------------------------------ virages
    private void findTurns() {
        int w = 4;                         // 40 m avant / après
        double[] d = new double[n];
        for (int i = w; i < n - w; i++) {
            double in = bearing(lat[i - w], lon[i - w], lat[i], lon[i]);
            double out = bearing(lat[i], lon[i], lat[i + w], lon[i + w]);
            d[i] = ((out - in + 540) % 360) - 180;
        }
        int i = w;
        while (i < n - w) {
            if (Math.abs(d[i]) >= 45) {
                int best = i; int j = i;
                while (j < n - w && j - i < 8 && Math.abs(d[j]) >= 30 && Math.signum(d[j]) == Math.signum(d[i])) { if (Math.abs(d[j]) > Math.abs(d[best])) best = j; j++; }
                Turn t = new Turn(); t.d = dist[best]; t.angle = d[best];
                if (turns.isEmpty() || t.d - turns.get(turns.size() - 1).d > 60) turns.add(t);
                i = j + 2;
            } else i++;
        }
    }

    // ------------------------------------------------------------------ montées (zigzag avec hystérésis de 15 m)
    private void findClimbs() {
        int step = 5;                         // tous les 50 m
        int lo = 0, hi = 0; boolean up = false;
        List<int[]> segs = new ArrayList<>();
        for (int i = step; i < n; i += step) {
            if (!up) {
                if (ele[i] < ele[lo]) lo = i;
                else if (ele[i] - ele[lo] > 15) { up = true; hi = i; }
            } else {
                if (ele[i] > ele[hi]) hi = i;
                else if (ele[hi] - ele[i] > 15) { segs.add(new int[]{lo, hi}); up = false; lo = i; }
            }
        }
        if (up) segs.add(new int[]{lo, hi});
        // découpe les montées séparées par un long replat (≥ 600 m à moins de 1 %)
        List<int[]> cut = new ArrayList<>();
        for (int[] sg : segs) {
            int a0 = sg[0], runS = -1;
            for (int i = sg[0]; i + 10 <= sg[1]; i++) {
                boolean flat = (ele[i + 10] - ele[i]) / (dist[i + 10] - dist[i]) < 0.01;
                if (flat) { if (runS < 0) runS = i; }
                else {
                    if (runS >= 0 && dist[i] - dist[runS] >= 600) { if (runS > a0) cut.add(new int[]{a0, runS}); a0 = i; }
                    runS = -1;
                }
            }
            if (runS >= 0 && dist[sg[1]] - dist[runS] >= 600) { if (runS > a0) cut.add(new int[]{a0, runS}); }
            else cut.add(new int[]{a0, sg[1]});
        }
        segs = cut;
        int no = 1;
        for (int[] s : segs) {
            int a = s[0], b = s[1];
            // retire le faux plat du début : avance tant que la pente du départ reste < 2 %
            while (a + 5 < b && (ele[a + 5] - ele[a]) / (dist[a + 5] - dist[a]) < 0.02) a += 5;
            double len = dist[b] - dist[a], g = ele[b] - ele[a];
            if (len < 400 || g < 30 || g / len < 0.03) continue;
            Climb c = new Climb(); c.d0 = dist[a]; c.d1 = dist[b]; c.gain = g; c.avg = 100 * g / len; c.no = no++;
            double mx = 0;
            for (int i = a; i + 10 <= b; i += 2) mx = Math.max(mx, 100 * (ele[i + 10] - ele[i]) / (dist[i + 10] - dist[i]));
            c.max = mx;
            climbs.add(c);
        }
    }

    // ------------------------------------------------------------------ suivi de la position
    /** recale la position sur le tracé ; renvoie true si l'état hors parcours vient de changer */
    public boolean update(double la, double lo) {
        if (Double.isNaN(la)) return false;
        int a = Math.max(0, idx - 30), b = Math.min(n - 1, idx + (started ? 300 : n));
        int best = nearest(la, lo, a, b);
        double bd = dm(la, lo, lat[best], lon[best]);
        int target = best;
        if (bd > 60 && started) {                         // raccourci ou reprise ailleurs : recherche sur tout le tracé
            int g = nearest(la, lo, 0, n - 1);
            double gd = dm(la, lo, lat[g], lon[g]);
            if (gd < 60) { best = g; bd = gd; target = g; }
            else { bd = Math.min(bd, gd); target = gd < dm(la, lo, lat[best], lon[best]) ? g : best; }
        }
        if (!started && bd < 80) started = true;
        if (!started || bd < 60) { idx = best; along = dist[best]; }
        off = bd;
        rejoinBearing = bearing(la, lo, lat[target], lon[target]);
        boolean was = offRoute;
        if (bd > 50) offCount++; else offCount = 0;
        if (offCount >= 8) offRoute = true;
        if (bd < 30) offRoute = false;
        return was != offRoute;
    }

    private int nearest(double la, double lo, int a, int b) {
        double cl = Math.cos(Math.toRadians(la)), bestD = 1e18; int best = a;
        for (int i = a; i <= b; i++) {
            double dy = (lat[i] - la), dx = (lon[i] - lo) * cl;
            double d = dx * dx + dy * dy;
            if (d < bestD) { bestD = d; best = i; }
        }
        return best;
    }

    public double remaining() { return Math.max(0, length - along); }

    public Turn nextTurn() {
        for (Turn t : turns) if (t.d > along + 5) return t;
        return null;
    }

    public Turn turnAfter(Turn t) {
        boolean f = false;
        for (Turn x : turns) { if (f) return x; if (x == t) f = true; }
        return null;
    }

    /** montée en cours (null si aucune) */
    public Climb currentClimb() {
        for (Climb c : climbs) if (along >= c.d0 && along <= c.d1) return c;
        return null;
    }

    public Climb nextClimb() {
        for (Climb c : climbs) if (c.d0 > along) return c;
        return null;
    }

    public int indexAt(double d) { return (int) Math.max(0, Math.min(n - 1, Math.round(d / STEP))); }
    public double eleAt(double d) { return ele[indexAt(d)]; }

    /** cap du tracé à la distance d (sur 50 m) */
    public double bearingAt(double d) {
        int i = indexAt(d), j = Math.min(n - 1, i + 5);
        if (j == i) i = Math.max(0, j - 5);
        return bearing(lat[i], lon[i], lat[j], lon[j]);
    }

    // ------------------------------------------------------------------ vent sur le parcours
    /** part du parcours restant (de d0 à d1) avec vent de face (> 5 km/h), de côté, dans le dos */
    public double[] windExposure(double d0, double d1, double from, double spd) {
        double face = 0, tail = 0, tot = 0;
        for (double d = d0; d < d1; d += 200) {
            double h = spd * Math.cos(Math.toRadians(from - bearingAt(d)));
            if (h > 5) face += 200; else if (h < -5) tail += 200;
            tot += 200;
        }
        if (tot == 0) return new double[]{0, 0, 0};
        return new double[]{face / tot, 1 - (face + tail) / tot, tail / tot};
    }

    /** première portion d'au moins 2 km avec plus de 12 km/h de vent de face, dans les `ahead` m : {début, longueur, vent moyen} ou null */
    public double[] headSection(double ahead, double from, double spd) {
        double start = -1, sum = 0; int cnt = 0;
        for (double d = along; d < Math.min(length, along + ahead + 8000); d += 100) {
            double h = spd * Math.cos(Math.toRadians(from - bearingAt(d)));
            if (h > 12) { if (start < 0) { start = d; sum = 0; cnt = 0; } sum += h; cnt++; }
            else if (start >= 0) {
                if (d - start >= 2000 && start - along <= ahead) return new double[]{start - along, d - start, sum / cnt};
                start = -1;
            }
        }
        if (start >= 0 && along + ahead + 8000 >= length && length - start >= 2000 && start - along <= ahead) return new double[]{start - along, length - start, sum / cnt};
        return null;
    }

    // ------------------------------------------------------------------ adéquation au vent du jour
    /**
     * Note de 0 à 100 : 100 = aller vent de face et retour vent dans le dos (l'idéal),
     * 50 = vent de côté ou neutre, 0 = l'inverse (retour vent de face).
     * Renvoie {note, vent moyen de face 1re moitié, vent moyen de face 2de moitié} (km/h, positif = de face).
     */
    public static double[] windFit(double[] la, double[] lo, int n, double from, double spd) {
        if (n < 2) return new double[]{50, 0, 0};
        double tot = 0; double[] cum = new double[n];
        for (int i = 1; i < n; i++) { tot += dm(la[i - 1], lo[i - 1], la[i], lo[i]); cum[i] = tot; }
        if (tot < 100) return new double[]{50, 0, 0};
        double h1 = 0, w1 = 0, h2 = 0, w2 = 0;
        for (int i = 1; i < n; i++) {
            double seg = cum[i] - cum[i - 1];
            if (seg <= 0) continue;
            double head = spd * Math.cos(Math.toRadians(from - bearing(la[i - 1], lo[i - 1], la[i], lo[i])));
            if ((cum[i - 1] + cum[i]) / 2 < tot / 2) { h1 += head * seg; w1 += seg; } else { h2 += head * seg; w2 += seg; }
        }
        h1 = w1 > 0 ? h1 / w1 : 0; h2 = w2 > 0 ? h2 / w2 : 0;
        double score = spd < 1 ? 50 : 50 + (h1 - h2) * 50 / (2 * spd);
        return new double[]{Math.max(0, Math.min(100, score)), h1, h2};
    }

    public double[] windFit(double from, double spd) { return windFit(lat, lon, n, from, spd); }

    /** texte court : « aller face, retour dos » etc. */
    public static String windWords(double h1, double h2) {
        String a = h1 > 5 ? "aller face" : h1 < -5 ? "aller dos" : "aller côté";
        String b = h2 > 5 ? "retour face" : h2 < -5 ? "retour dos" : "retour côté";
        return a + ", " + b;
    }

    /** points décodés d'une polyline encodée (format Google, utilisé par Strava) : {lat[], lon[]} */
    public static double[][] decodePolyline(String enc) {
        List<double[]> pts = new ArrayList<>();
        int i = 0, la = 0, lo = 0;
        while (enc != null && i < enc.length()) {
            int[] v = new int[2];
            for (int k = 0; k < 2; k++) {
                int b, shift = 0, res = 0;
                do { b = enc.charAt(i++) - 63; res |= (b & 0x1f) << shift; shift += 5; } while (b >= 0x20 && i < enc.length());
                v[k] = (res & 1) != 0 ? ~(res >> 1) : (res >> 1);
            }
            la += v[0]; lo += v[1];
            pts.add(new double[]{la / 1e5, lo / 1e5});
        }
        double[][] out = new double[2][pts.size()];
        for (int k = 0; k < pts.size(); k++) { out[0][k] = pts.get(k)[0]; out[1][k] = pts.get(k)[1]; }
        return out;
    }

    /** parcours inversé (pour le faire dans l'autre sens) */
    public Route reversed() {
        List<double[]> pts = new ArrayList<>();
        for (int i = n - 1; i >= 0; i--) pts.add(new double[]{lat[i], lon[i], hasEle ? ele[i] : Double.NaN});
        Route r = fromPoints(pts);
        r.name = name + " (sens inverse)"; r.path = path; r.reverse = true;
        return r;
    }
    public boolean reverse;

    // ------------------------------------------------------------------ utilitaires
    static double dm(double a1, double o1, double a2, double o2) {
        double cl = Math.cos(Math.toRadians((a1 + a2) / 2));
        double dy = (a2 - a1) * 111320, dx = (o2 - o1) * 111320 * cl;
        return Math.sqrt(dx * dx + dy * dy);
    }

    static double bearing(double la1, double lo1, double la2, double lo2) { return Coach.bearing(la1, lo1, la2, lo2); }

    /** liste des fichiers GPX disponibles (Download, NCT/routes) */
    public static List<File> files() {
        List<File> out = new ArrayList<>();
        File sd = android.os.Environment.getExternalStorageDirectory();
        for (String dir : new String[]{"NCT/routes", "Download", "Downloads"}) {
            File[] fs = new File(sd, dir).listFiles();
            if (fs == null) continue;
            for (File f : fs) if (f.isFile() && f.getName().toLowerCase(java.util.Locale.ROOT).endsWith(".gpx")) out.add(f);
        }
        java.util.Collections.sort(out, (a, b) -> Long.compare(b.lastModified(), a.lastModified()));
        return out;
    }

    /** écrit le parcours en GPX (utilisé par le mode démo) */
    public void writeGpx(File f) throws Exception {
        f.getParentFile().mkdirs();
        StringBuilder sb = new StringBuilder("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n<gpx version=\"1.1\" creator=\"NCT\"><trk><name>")
                .append(name).append("</name><trkseg>\n");
        for (int i = 0; i < n; i += 3)
            sb.append(String.format(java.util.Locale.US, "<trkpt lat=\"%.6f\" lon=\"%.6f\"><ele>%.1f</ele></trkpt>\n", lat[i], lon[i], ele[i]));
        sb.append("</trkseg></trk></gpx>\n");
        try (java.io.FileOutputStream o = new java.io.FileOutputStream(f)) { o.write(sb.toString().getBytes("UTF-8")); }
    }

    // ------------------------------------------------------------------ démo
    /** parcours de démonstration : le chemin déjà roulé par la simulation, puis un virage à droite, une montée, un virage à gauche */
    public static Route demo(int ff, double shiftM) {
        Sim sim = new Sim();
        List<double[]> pts = new ArrayList<>();
        Ride.Sample s = null;
        for (int i = 0; i < Math.max(2, ff); i++) {
            s = sim.step();
            if (i % 5 == 0) pts.add(new double[]{s.lat + shiftM / 111320.0, s.lon, s.alt});
        }
        double la = s.lat + shiftM / 111320.0, lo = s.lon, al = s.alt, b = s.bearing;
        double[][] legs = {{260, 0, 0}, {1800, 90, 0.004}, {2400, 0, 0.068}, {600, 0, 0.01}, {3000, -70, -0.03}, {4000, 0, 0.0}};
        for (double[] leg : legs) {
            b += leg[1];
            for (double d = 20; d <= leg[0]; d += 20) {
                double r = Math.toRadians(b);
                la += 20 * Math.cos(r) / 111320.0; lo += 20 * Math.sin(r) / (111320.0 * Math.cos(Math.toRadians(la)));
                al += 20 * leg[2];
                pts.add(new double[]{la, lo, al});
            }
        }
        Route r = fromPoints(pts);
        r.name = "Boucle du Pays d'Auge";
        r.path = "demo";
        return r;
    }
}
