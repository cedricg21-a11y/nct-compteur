package fr.nct.compteur;

import android.content.SharedPreferences;

import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;
import java.util.Locale;

/**
 * Alertes intelligentes : sécurité (nuit, pluie, verglas, capteur perdu), énergie (W'bal, départ trop rapide,
 * dérive cardiaque), ravitaillement avec validation et suivi du retard, vent (retour vent de face, demi-tour,
 * vent qui forcit), matériel (batteries), records. Toutes les estimations sont indicatives.
 */
public class Coach {

    // ------------------------------------------------------------------ alerte
    public static class Alert {
        public String id, fam, kicker, title, d1, d2 = "", chip1, chip2, defBig, defTxt, gaugeLbl, gaugeVal;
        public int role;            // 0 sécurité (orange), 1 énergie/ravito (ambre), 2 vent/eau (cyan), 3 matériel (gris), 4 record (vert)
        public boolean critical, ask;
        public int gauge = -1, gaugeRole = 1;
        public long shownAt, queuedAt;
        long durMs() { return ask ? 60000 : critical ? 90000 : 9000; }
    }

    public static final String[] FAM = {"sec", "nrj", "food", "wind", "nav", "mat", "form", "brief"};
    public static final String[] FAM_T = {"SÉCURITÉ", "ÉNERGIE", "MANGER / BOIRE", "VENT", "PARCOURS", "MATÉRIEL", "FORME ET RECORDS", "BRIEFING AU DÉPART"};
    public static final String[] FAM_D = {"nuit, pluie, verglas, capteur perdu", "réservoir bas, départ trop rapide, dérive FC",
            "rappels avec validation, suivi du retard", "retour vent de face, demi-tour, vent qui forcit",
            "batteries du compteur et des capteurs", "records de puissance de l'année", "forme, vent, lumière, météo avant de partir"};

    private final SharedPreferences prefs;
    public Coach(SharedPreferences p) { prefs = p; reset(); }

    public boolean on(String fam) { return prefs.getBoolean("on_" + fam, true); }
    public void toggle(String fam) { prefs.edit().putBoolean("on_" + fam, !on(fam)).apply(); }
    /** son : 0 aucun, 1 critiques, 2 toutes */
    public int sound() { return prefs.getInt("sound", 1); }
    public void cycleSound() { prefs.edit().putInt("sound", (sound() + 1) % 3).apply(); }
    public int portionG() { return prefs.getInt("portion", 30); }
    public int bidonMl() { return prefs.getInt("bidon", 600); }
    /** portions : 25 g / 500 ml, 30 g / 600 ml, 40 g / 750 ml */
    public void cyclePortions() {
        int p = portionG();
        if (p == 25) prefs.edit().putInt("portion", 30).putInt("bidon", 600).apply();
        else if (p == 30) prefs.edit().putInt("portion", 40).putInt("bidon", 750).apply();
        else prefs.edit().putInt("portion", 25).putInt("bidon", 500).apply();
    }

    // ------------------------------------------------------------------ état de la sortie
    private final ArrayList<Alert> queue = new ArrayList<>();
    private Alert cur;
    private long lastShownEnd;
    private final java.util.HashMap<String, Long> lastFire = new java.util.HashMap<>();
    private final java.util.HashSet<String> once = new java.util.HashSet<>();

    long recSec;
    double homeLat = Double.NaN, homeLon = Double.NaN;
    // ravito
    double foodDue, foodTaken, drinkDue, drinkTaken; int foodSnooze, drinkSnooze, foodAsk, drinkAsk;
    long lastFoodT = -1, lastDrinkT = -1, firstSnoozeSec = -1;
    final ArrayList<int[]> foodLog = new ArrayList<>();   // {seconde, grammes demandés, 1 = fait / 0 = repoussé}
    double g0, burned, absorbed, pendingAbs, burnEma = -1;
    // dérive cardiaque
    double refHr, refP; int refN; final double[] hrR = new double[600], pR = new double[600]; int rI, rN;
    // W'bal
    boolean wbalArmed = true;
    // capteurs
    long pwrLostAt = -1, hrLostAt = -1; boolean hadPwr, hadHr;
    // batterie
    int bat0 = -1; long bat0Sec;
    // records
    final double[] ring = new double[1200]; int ringI, ringN; double[] ringSum = new double[4];
    static final int[] REC_S = {5, 60, 300, 1200};
    static final String[] REC_T = {"5 S", "1 MIN", "5 MIN", "20 MIN"};
    final double[] rideBest = new double[4]; final long[] recPendingT = new long[4];
    // demi-tour
    double lastHomeD = -1; long lastHomeDSec; boolean awayGrowing;
    // heure de retour : arrivée estimée, minutes avant le demi-tour (NaN si déjà sur le retour ou sans objet)
    public long backEta; public double backTurnMin = Double.NaN; public boolean backHome;
    double maxDHome; final double[] marginH = new double[11]; int marginN; double turnRate = 2;
    // pour le bilan
    public Summary last;

    public void reset() {
        queue.clear(); cur = null; lastFire.clear(); once.clear();
        recSec = 0; homeLat = homeLon = Double.NaN;
        foodDue = foodTaken = drinkDue = drinkTaken = 0; foodSnooze = drinkSnooze = foodAsk = drinkAsk = 0;
        lastFoodT = lastDrinkT = -1; firstSnoozeSec = -1; foodLog.clear();
        burned = absorbed = pendingAbs = 0; burnEma = -1;
        refHr = refP = 0; refN = 0; rI = rN = 0;
        wbalArmed = true; pwrLostAt = hrLostAt = -1; hadPwr = hadHr = false; bat0 = -1;
        ringI = ringN = 0; ringSum = new double[4];
        for (int i = 0; i < 4; i++) { rideBest[i] = 0; recPendingT[i] = 0; }
        lastHomeD = -1; awayGrowing = false;
        backEta = 0; backTurnMin = Double.NaN; backHome = false; maxDHome = 0; marginN = 0; turnRate = 2;
    }

    // ------------------------------------------------------------------ affichage
    public Alert current() { return cur; }

    /** réponse à l'alerte affichée : yes = C'EST FAIT / OK, no = PAS ENCORE / fermer */
    public void answer(boolean yes) {
        if (cur == null) return;
        if (cur.ask) {
            boolean food = cur.id.equals("food");
            int asked = Integer.parseInt(cur.chip2 == null ? "0" : cur.chip2);
            if (food) {
                foodLog.add(new int[]{(int) recSec, asked, yes ? 1 : 0});
                if (yes) { foodTaken += asked; pendingAbs += asked; } else { foodSnooze++; if (firstSnoozeSec < 0) firstSnoozeSec = recSec; }
            } else {
                if (yes) drinkTaken += asked; else drinkSnooze++;
            }
        }
        cur = null; lastShownEnd = System.currentTimeMillis();
    }

    /** l'alerte à jouer avec un son ? (appelé quand une alerte vient de s'afficher) */
    public boolean wantsSound(Alert a) { int s = sound(); return s == 2 || (s == 1 && (a.critical || a.ask)); }

    private boolean newShown;
    public boolean takeNewShown() { boolean b = newShown; newShown = false; return b; }

    private void push(Alert a) {
        if (!on(a.fam)) return;
        for (Alert q : queue) if (q.id.equals(a.id)) { queue.remove(q); break; }
        a.queuedAt = System.currentTimeMillis();
        queue.add(a);
        lastFire.put(a.id, a.queuedAt);
    }

    private boolean cool(String id, long minutes) {
        Long t = lastFire.get(id);
        return t == null || System.currentTimeMillis() - t > minutes * 60000L;
    }

    private static int prio(Alert a) { return a.critical ? 0 : a.ask ? 1 : a.role == 0 ? 2 : 3; }

    /** choisit le moment : pas d'alerte non urgente en plein effort, en descente rapide ou avec une voiture derrière */
    private void schedule(Ride.Sample s, Metrics m, boolean hard) {
        long now = System.currentTimeMillis();
        if (cur != null) {
            if (now - cur.shownAt > cur.durMs()) answer(false);
            else if (!cur.ask && !cur.critical && cur.id.startsWith("wbal") && m.wbalPct() > 60) answer(false);
            return;
        }
        if (queue.isEmpty() || now - lastShownEnd < 15000) return;
        Alert best = null;
        for (Alert a : queue) if (best == null || prio(a) < prio(best)) best = a;
        if (best == null) return;
        boolean urgent = best.critical || best.id.startsWith("wbal");
        boolean waitedLong = now - best.queuedAt > 4 * 60000L;
        if (!urgent && (s.spd > 45 || (hard && !waitedLong) || s.rDist.length > 0)) return;
        queue.remove(best);
        best.shownAt = now; cur = best; newShown = true;
    }

    // ------------------------------------------------------------------ chaque seconde
    private Route rt;
    private boolean wasOff;

    public void tick(Ride.Sample s, Metrics m, String state, float[] w, Wind fc, int[] sBat, Route route) {
        rt = route != null && route.started ? route : null;
        boolean rec = state.equals("rec");
        boolean hasPos = !Double.isNaN(s.lat) && s.sGps;
        if (rec) recSec++;
        if (rec && hasPos && Double.isNaN(homeLat)) { homeLat = s.lat; homeLon = s.lon; }
        double p = s.sPwr ? s.p : 0;
        boolean hard = s.sPwr && m.p3() > m.ftp;
        if (!rec) { schedule(s, m, hard); return; }

        double dHome = hasPos && !Double.isNaN(homeLat) ? Wind.distKm(s.lat, s.lon, homeLat, homeLon) : 0;
        double road = dHome * 1.3;
        double avgSpd = Math.max(15, m.spdAvg() > 0 ? m.spdAvg() : 25);
        double headHome = 0, headNow = 0;
        double bh = hasPos && dHome > 0.3 ? bearing(s.lat, s.lon, homeLat, homeLon) : Double.NaN;
        if (w != null) {
            if (!Double.isNaN(bh)) headHome = w[1] * Math.cos(Math.toRadians(w[0] - bh));
            headNow = w[1] * Math.cos(Math.toRadians(w[0] - s.bearing));
        }
        double vRet = Math.max(14, avgSpd - 0.45 * Math.max(0, headHome) + 0.2 * Math.max(0, -headHome));
        if (rt != null) {                               // avec un parcours : le « retour », c'est la fin du parcours
            road = rt.remaining() / 1000; dHome = road;
            double face = w != null ? rt.windExposure(rt.along, rt.length, w[0], w[1])[0] : 0;
            vRet = Math.max(14, avgSpd - 0.45 * face * (w != null ? w[1] : 0));
        }
        double retMin = road / vRet * 60;

        fuel(m, p);
        nutrition(m, w, s);
        safety(s, m, w, fc, dHome, road, retMin, headHome, bh);
        energy(s, m);
        wind(s, m, w, fc, dHome, road, vRet, retMin, headHome, headNow, avgSpd);
        material(s, sBat, retMin);
        back(dHome, road, retMin);
        if (rt != null) nav(s, m, w, retMin, road);
        records(s, p);
        schedule(s, m, hard);
    }

    // ------------------------------------------------------------------ carburant (estimation)
    private void fuel(Metrics m, double p) {
        if (g0 <= 0 || recSec <= 1) g0 = 6.5 * m.weight;
        double r = p / Math.max(100, m.ftp);
        double f = Math.max(0.25, Math.min(0.95, 0.25 + 0.75 * (r - 0.3) / 0.8));
        double g = p > 0 ? (p / 0.24) * f / 16700.0 : 0.004; // g/s de glucides brûlés
        burned += g;
        burnEma = burnEma < 0 ? g : burnEma + (g - burnEma) / 600.0;
        double abs = Math.min(pendingAbs, 0.022);              // ≈ 80 g/h absorbés au maximum
        pendingAbs -= abs; absorbed += abs;
    }

    public int fuelPct() { return g0 <= 0 ? 100 : (int) Math.round(Math.max(0, Math.min(1, (g0 - burned + absorbed) / g0)) * 100); }
    /** autonomie estimée en minutes avant de descendre à 10 % */
    public int autonomyMin() {
        double left = (g0 - burned + absorbed) - 0.1 * g0;
        double rate = Math.max(0.006, burnEma);
        return (int) Math.max(0, left / rate / 60);
    }

    // ------------------------------------------------------------------ ravitaillement
    static int foodGph(double r) { return r < 0.6 ? 40 : r < 0.75 ? 60 : r < 0.85 ? 75 : 90; }
    static int drinkMlph(double t) { return Double.isNaN(t) ? 550 : t < 10 ? 400 : t < 18 ? 550 : t < 25 ? 750 : 950; }

    private double intensity(Metrics m) { return m.np() / Math.max(100, m.ftp); }

    private void nutrition(Metrics m, float[] w, Ride.Sample s) {
        double r = intensity(m);
        double temp = w != null && w.length > 4 ? w[4] : Double.NaN;
        foodDue += foodGph(r) / 3600.0;
        drinkDue += drinkMlph(temp) / 3600.0;
        boolean late = prefs.getBoolean("lateFood", false);
        int portion = portionG();
        long now = recSec;
        double def = foodDue - foodTaken;
        int fp = fuelPct();
        // manger
        long first = late ? 15 * 60 : 30 * 60;
        long gap = def >= 2 * portion || fp < 30 ? (late ? 7 : 10) * 60 : (late ? 12 : 15) * 60;
        boolean due = def >= portion || (fp < 30 && def > 5);
        if (now >= first && due && (lastFoodT < 0 || now - lastFoodT >= gap) && !queued("food") && (cur == null || !cur.id.equals("food"))) {
            lastFoodT = now;
            int ask = (int) Math.min(80, Math.max(portion, Math.round(def / 5.0) * 5));
            boolean bad = def >= 2 * portion || fp < 30;
            Alert a = base("food", "food", bad ? 0 : 1);
            a.ask = true; a.chip2 = String.valueOf(ask);
            a.kicker = "RAVITAILLEMENT · " + (bad ? "RAPPEL AVANCÉ" : hm(recSec));
            a.title = bad ? "MANGE " + ask + " G MAINTENANT" : "MANGE " + ask + " G";
            if (bad) {
                a.d1 = foodSnooze >= 2 ? foodSnooze + " rappels sans manger : la fringale guette." : "Ton carburant baisse : mange sans attendre.";
                a.defBig = "−" + (int) Math.round(def) + " G";
                int fr = autonomyMin();
                a.defTxt = "de retard sur ton objectif. Fringale estimée dans ≈ " + (fr < 120 ? fr + " min" : hm(fr * 60L)) + ".";
            } else {
                a.d1 = String.format(Locale.FRANCE, "Tu roules à IF %.2f : objectif %d g/h.", r, foodGph(r));
                a.d2 = "Barre, gel, pâte de fruits…";
            }
            a.gauge = fp; a.gaugeLbl = "CARBURANT ESTIMÉ";
            a.gaugeVal = fp + " % · ~" + hm(autonomyMin() * 60L) + " D'AUTONOMIE";
            a.gaugeRole = fp < 30 ? 0 : fp < 55 ? 1 : 4;
            push(a); foodAsk++;
        }
        // boire
        int bid = bidonMl(), quarter = bid / 4;
        double ddef = drinkDue - drinkTaken;
        long dgap = ddef >= 2 * quarter ? 12 * 60 : 18 * 60;
        if (now >= 20 * 60 && ddef >= quarter && (lastDrinkT < 0 || now - lastDrinkT >= dgap) && !queued("drink") && (cur == null || !cur.id.equals("drink"))) {
            lastDrinkT = now;
            boolean half = ddef >= 2 * quarter;
            Alert a = base("drink", "food", 2);
            a.ask = true; a.chip2 = String.valueOf(half ? bid / 2 : quarter);
            a.kicker = "HYDRATATION" + (Double.isNaN(temp) ? "" : " · " + Math.round(temp) + " °C");
            a.title = half ? "BOIS 1/2 BIDON" : "BOIS 1/4 DE BIDON";
            a.d1 = (Double.isNaN(temp) ? "Objectif : " : "Avec cette température : ") + drinkMlph(temp) + " ml/h.";
            a.d2 = "Bu depuis le départ : " + liters(drinkTaken) + " sur " + liters(drinkDue) + " conseillés.";
            push(a); drinkAsk++;
        }
    }

    private boolean queued(String id) { for (Alert a : queue) if (a.id.equals(id)) return true; return false; }

    // ------------------------------------------------------------------ sécurité
    private void safety(Ride.Sample s, Metrics m, float[] w, Wind fc, double dHome, double road, double retMin, double headHome, double bh) {
        long now = System.currentTimeMillis();
        double lat = !Double.isNaN(s.lat) ? s.lat : 49.096, lon = !Double.isNaN(s.lon) ? s.lon : 0.416;
        long set = sunset(lat, lon, now);
        if (set > 0) {
            double leftMin = (set - now) / 60000.0;
            if (leftMin > 0 && dHome > 2 && leftMin < retMin + 15 && cool("night", 20)) {
                if (rt != null && cur != null && cur.id.equals("etanight")) answer(false);
                Alert a = base("night", "sec", 0); a.critical = true;
                a.kicker = "NUIT"; a.title = "RENTRE MAINTENANT";
                a.d1 = "Coucher du soleil à " + clock(set) + " (dans " + (int) leftMin + " min).";
                a.d2 = "À ton rythme, il te faut " + hm((long) (retMin * 60)) + (rt != null ? " pour finir le parcours (" : " pour rentrer (") + Math.round(road) + " km).";
                if (!Double.isNaN(bh)) a.chip1 = "CAP MAISON " + arrow(bh - s.bearing) + " " + card8(bh);
                if (w != null && Math.abs(headHome) > 6) a.chip2 = (headHome > 0 ? "VENT DE FACE " : "VENT DANS LE DOS ") + Math.round(Math.abs(headHome)) + " km/h";
                push(a);
            }
            if (leftMin <= 0 && leftMin > -60 && once("dark")) {
                Alert a = base("dark", "sec", 0); a.critical = true;
                a.kicker = "NUIT"; a.title = "ALLUME TES LUMIÈRES";
                a.d1 = "Le soleil s'est couché à " + clock(set) + ".";
                a.d2 = dHome > 1 ? "Maison à " + Math.round(road) + " km, environ " + hm((long) (retMin * 60)) + "." : "Sois visible : avant et arrière.";
                push(a);
            }
        }
        double t = w != null && w.length > 4 ? w[4] : Double.NaN;
        if (!Double.isNaN(t) && t < 3 && once("ice")) {
            Alert a = base("ice", "sec", 0); a.critical = true;
            a.kicker = "ROUTE"; a.title = t < 0.5 ? "GEL · VERGLAS PROBABLE" : "RISQUE DE VERGLAS";
            a.d1 = String.format(Locale.FRANCE, "Il fait %.0f °C. Prudence à l'ombre, sur les ponts", t);
            a.d2 = "et dans les descentes.";
            push(a);
        }
        if (fc != null && cool("rain", 60)) {
            int[] r = fc.rainAhead(60, 50);
            if (r[0] >= 0) {
                Alert a = base("rain", "sec", 0);
                a.kicker = "MÉTÉO"; a.title = r[0] <= 10 ? "LA PLUIE ARRIVE" : "PLUIE DANS " + r[0] + " MIN";
                a.d1 = "Probabilité " + r[1] + " %." + (dHome > 2 ? " Maison à " + Math.round(road) + " km (" + hm((long) (retMin * 60)) + ")." : "");
                a.d2 = "Routes glissantes : freine plus tôt.";
                push(a);
            }
        }
        // capteurs perdus
        if (s.sPwr) { hadPwr = true; pwrLostAt = -1; } else if (hadPwr && pwrLostAt < 0) pwrLostAt = recSec;
        if (s.sHr) { hadHr = true; hrLostAt = -1; } else if (hadHr && hrLostAt < 0) hrLostAt = recSec;
        if (pwrLostAt >= 0 && recSec - pwrLostAt == 8 && cool("lostp", 10)) lost("lostp", "CAPTEUR DE PUISSANCE PERDU", "Les watts ne sont plus enregistrés.");
        if (hrLostAt >= 0 && recSec - hrLostAt == 8 && cool("losth", 10)) lost("losth", "CEINTURE CARDIO PERDUE", "Vérifie qu'elle est bien en place et humide.");
    }

    private void lost(String id, String t, String d) {
        Alert a = base(id, "sec", 0); a.critical = true;
        a.kicker = "CAPTEUR"; a.title = t; a.d1 = d; a.d2 = "Reconnexion automatique en cours…";
        push(a);
    }

    // ------------------------------------------------------------------ heure de retour (« je dois être rentré à 12 h »)
    private void back(double dHome, double road, double retMin) {
        long target = Opts.backBy();
        if (target <= 0) { backEta = 0; backTurnMin = Double.NaN; return; }
        long now = System.currentTimeMillis();
        double fat = 1 + Math.min(0.12, recSec / 3600.0 * 0.03);           // on ralentit en fin de sortie
        backEta = now + (long) (retMin * fat * 60000) + (rt == null && dHome > 0.5 ? 2 * 60000L : 0);
        double margin = (target - backEta) / 60000.0;                       // minutes
        maxDHome = Math.max(maxDHome, dHome);
        backHome = rt != null || (maxDHome > 2 && dHome < maxDHome - 0.8);   // le retour est engagé
        // vitesse à laquelle la marge fond quand on s'éloigne (mesurée sur les 5 dernières minutes)
        if (recSec % 30 == 0) {
            System.arraycopy(marginH, 0, marginH, 1, marginH.length - 1);
            marginH[0] = margin; marginN = Math.min(marginH.length, marginN + 1);
            if (marginN == marginH.length && !backHome) {
                double rate = (marginH[marginH.length - 1] - margin) / 5.0;
                if (rate > 1.1 && rate < 4) turnRate += (rate - turnRate) * 0.3;
            }
        }
        backTurnMin = backHome ? Double.NaN : margin / turnRate;
        String at = clock(target);
        if (!backHome) {
            double tm = backTurnMin;
            if (tm <= 0.7 && recSec > 120 && once("back0")) {
                Alert a = base("back0", "back", 0); a.critical = true;
                a.kicker = "RETOUR À " + at; a.title = "FAIS DEMI-TOUR MAINTENANT";
                a.d1 = "Retour estimé : " + hm((long) (retMin * fat * 60)) + " pour " + Math.round(road) + " km.";
                a.d2 = "C'est le moment pour être rentré à " + at + ".";
                push(a);
            } else if (tm <= 5.5 && tm > 0.7 && once("back5")) {
                Alert a = base("back5", "back", 1);
                a.kicker = "RETOUR À " + at; a.title = "DEMI-TOUR DANS 5 MIN";
                a.d1 = "Maison à " + Math.round(road) + " km, environ " + hm((long) (retMin * fat * 60)) + ".";
                a.d2 = "Prépare ta boucle de retour.";
                push(a);
            } else if (tm <= 15.5 && tm > 5.5 && once("back15")) {
                Alert a = base("back15", "back", 2);
                a.kicker = "RETOUR À " + at; a.title = "DEMI-TOUR DANS 15 MIN";
                a.d1 = "Maison à " + Math.round(road) + " km. Tourne vers " + clock(now + (long) (tm * 60000)) + ".";
                a.d2 = "Commence à revenir vers la maison.";
                push(a);
            }
        } else if (margin < -4 && recSec > 300 && cool("backlate", 15)) {
            double needKmh = road / Math.max(0.05, (target - now) / 3600000.0);
            Alert a = base("backlate", "back", 1);
            a.kicker = "RETOUR À " + at; a.title = "EN RETARD DE " + Math.round(-margin) + " MIN";
            a.d1 = "Arrivée estimée à " + clock(backEta) + (rt != null ? " (fin du parcours)." : ".");
            a.d2 = needKmh < 40 && target > now ? "Pour tenir l'heure : " + Math.round(needKmh) + " km/h de moyenne jusqu'à la maison."
                    : rt != null ? "Raccourcis le parcours si tu peux." : "Préviens que tu auras un peu de retard.";
            push(a);
        } else if (margin >= -4 && rt == null && dHome > 3 && once("backok")) {
            Alert a = base("backok", "back", 4);
            a.kicker = "RETOUR À " + at; a.title = margin >= 1 ? "À L'HEURE · " + Math.round(margin) + " MIN D'AVANCE" : "PILE À L'HEURE";
            a.d1 = "Arrivée estimée à " + clock(backEta) + ".";
            push(a);
        }
    }

    // ------------------------------------------------------------------ énergie
    private void energy(Ride.Sample s, Metrics m) {
        double wb = m.wbalPct();
        if (s.sPwr && wb < 25 && wbalArmed) {
            wbalArmed = false;
            Alert a = base("wbal", "nrj", 1);
            a.kicker = "RÉSERVOIR W'BAL"; a.title = Math.round(wb) + " % · LÈVE LE PIED";
            a.d1 = "Reste sous " + (int) (Math.round(0.85 * m.ftp / 5.0) * 5) + " W pendant 2 min avant de relancer.";
            push(a);
        }
        if (wb > 50) wbalArmed = true;
        if (s.sPwr && recSec >= 15 * 60 && recSec <= 30 * 60 && intensity(m) > 0.86 && once("fast")) {
            Alert a = base("fast", "nrj", 1);
            a.kicker = "GESTION DE L'EFFORT"; a.title = "TU PARS TROP FORT";
            a.d1 = String.format(Locale.FRANCE, "IF %.2f depuis le départ.", intensity(m));
            a.d2 = "Pour durer, reste vers " + (int) (Math.round(0.75 * m.ftp / 5.0) * 5) + " W.";
            push(a);
        }
        // dérive cardiaque : rapport FC / puissance des 10 dernières minutes comparé à la référence (10e–30e min)
        if (s.sPwr && s.sHr && s.p > 60 && s.hr > 60) {
            if (recSec > 600 && recSec <= 1800) { refHr += s.hr; refP += s.p; refN++; }
            hrR[rI] = s.hr; pR[rI] = s.p; rI = (rI + 1) % 600; rN = Math.min(600, rN + 1);
        }
        if (recSec > 45 * 60 && refN > 600 && rN == 600 && cool("drift", 45)) {
            double h = 0, pp = 0; for (int i = 0; i < 600; i++) { h += hrR[i]; pp += pR[i]; }
            double ratio = (h / pp) / (refHr / refP), pdiff = Math.abs(pp / 600 - refP / refN) / (refP / refN);
            if (ratio > 1.06 && pdiff < 0.15) {
                Alert a = base("drift", "nrj", 1);
                a.kicker = "FATIGUE"; a.title = "FC EN DÉRIVE +" + Math.round((ratio - 1) * 100) + " %";
                a.d1 = "À puissance égale, ton cœur monte : fatigue ou déshydratation.";
                a.d2 = drinkDue - drinkTaken > bidonMl() / 4.0 ? "Tu as du retard d'hydratation : bois maintenant." : "Bois et lève un peu le pied.";
                push(a);
            }
        }
    }

    // ------------------------------------------------------------------ vent
    private void wind(Ride.Sample s, Metrics m, float[] w, Wind fc, double dHome, double road, double vRet, double retMin, double headHome, double headNow, double avgSpd) {
        if (w == null) return;
        if (rt != null) { windRoute(w); windForecast(w, fc); return; }
        if (dHome > lastHomeD + 0.3 || lastHomeD < 0) { awayGrowing = lastHomeD >= 0; lastHomeD = dHome; lastHomeDSec = recSec; }
        else if (dHome < lastHomeD - 0.5) { awayGrowing = false; lastHomeD = dHome; }
        if (recSec - lastHomeDSec > 300) awayGrowing = false;

        if (dHome > 4 && headHome > 10 && headNow < 3 && awayGrowing && once("headret")) {
            Alert a = base("headret", "wind", 2);
            a.kicker = "VENT DU RETOUR"; a.title = "RETOUR VENT DE FACE";
            a.d1 = "Le vent (" + Math.round(w[1]) + " km/h, rafales " + Math.round(w[2]) + ") sera de face pour rentrer.";
            a.d2 = "Profite du vent dans le dos, mais garde des forces.";
            push(a);
        }
        // demi-tour : énergie (carburant) et lumière disponibles pour rentrer
        if (dHome > 8 && awayGrowing) {
            double rate = Math.max(0.006, burnEma);                      // g/s
            double fuelLeft = g0 - burned + absorbed;
            double retG = rate * retMin * 60;
            double perKmG = rate * (3600 / avgSpd + 1.3 * 3600 / vRet);
            double kmFuel = (fuelLeft - 0.3 * g0 - retG) / perKmG;
            long set = sunset(s.lat, s.lon, System.currentTimeMillis());
            double kmLight = 1e9;
            if (set > 0) {
                double leftMin = (set - System.currentTimeMillis()) / 60000.0 - 15;
                kmLight = (leftMin - retMin) / (60 / avgSpd + 1.3 * 60 / vRet);
            }
            double km = Math.min(kmFuel, kmLight);
            String why = kmLight < kmFuel ? "pour rentrer avant la nuit" : "pour rentrer avec 30 % de réserve";
            if (km <= 8 && km > 0.6 && once("uturn")) {
                Alert a = base("uturn", "wind", 2);
                a.kicker = "VENT DU RETOUR"; a.title = "DEMI-TOUR DANS " + Math.max(1, Math.round(km)) + " KM";
                a.d1 = "Retour " + (headHome > 5 ? "vent de face " + Math.round(headHome) + " km/h (rafales " + Math.round(w[2]) + ")" : "en " + hm((long) (retMin * 60))) + ".";
                a.d2 = "Tourne là " + why + ".";
                push(a);
            } else if (km <= 0.6 && once("uturn0")) {
                Alert a = base("uturn0", "wind", 0);
                a.kicker = "VENT DU RETOUR"; a.title = "FAIS DEMI-TOUR MAINTENANT";
                a.d1 = "Retour estimé : " + hm((long) (retMin * 60)) + " pour " + Math.round(road) + " km.";
                a.d2 = "C'est le moment " + why + ".";
                push(a);
            }
        }
        windForecast(w, fc);
    }

    private void windRoute(float[] w) {
        double[] h = rt.headSection(3000, w[0], w[1]);
        if (h != null && h[0] <= 3000) {
            String id = "headsec" + Math.round((rt.along + h[0]) / 1000);
            if (once(id)) {
                Alert a = base("headsec", "wind", 2);
                a.kicker = "VENT SUR LE PARCOURS";
                a.title = h[0] < 300 ? "VENT DE FACE MAINTENANT" : "VENT DE FACE DANS " + km1(h[0]) + " KM";
                a.d1 = "Pendant " + km1(h[1]) + " km, environ " + Math.round(h[2]) + " km/h de face.";
                a.d2 = "Mange un peu avant, abrite-toi, baisse la position.";
                push(a);
            }
        }
    }

    private void windForecast(float[] w, Wind fc) {
        // vent qui forcit ou tourne dans l'heure
        if (fc != null && cool("windchg", 90)) {
            double[] f = fc.at(System.currentTimeMillis() + 60 * 60000L);
            if (f != null) {
                double turn = Math.abs(((f[0] - w[0] + 540) % 360) - 180);
                if (f[1] - w[1] >= 8 || f[2] >= 45) {
                    Alert a = base("windchg", "wind", 2);
                    a.kicker = "PRÉVISION"; a.title = "LE VENT FORCIT";
                    a.d1 = Math.round(f[1]) + " km/h vers " + clock(System.currentTimeMillis() + 3600000L) + " (rafales " + Math.round(f[2]) + ").";
                    a.d2 = "Venant du " + card8(f[0]).toLowerCase(Locale.FRANCE) + ".";
                    push(a);
                } else if (turn >= 60 && f[1] >= 15) {
                    Alert a = base("windchg", "wind", 2);
                    a.kicker = "PRÉVISION"; a.title = "LE VENT TOURNE";
                    a.d1 = "Il viendra du " + card8(f[0]).toLowerCase(Locale.FRANCE) + " d'ici 1 h (" + Math.round(f[1]) + " km/h).";
                    a.d2 = "Ton retour peut changer de face.";
                    push(a);
                }
            }
        }
    }

    // ------------------------------------------------------------------ parcours
    private void nav(Ride.Sample s, Metrics m, float[] w, double retMin, double road) {
        long now = System.currentTimeMillis();
        if (rt.offRoute && !wasOff) {
            Alert a = base("off", "nav", 0); a.critical = true;
            a.kicker = "PARCOURS"; a.title = "HORS PARCOURS";
            a.d1 = "Tu es à " + Math.round(rt.off) + " m du tracé.";
            a.d2 = "Fais demi-tour ou rejoins-le par le chemin le plus sûr.";
            a.chip1 = "REJOINS " + arrow(rt.rejoinBearing - s.bearing) + " " + card8(rt.rejoinBearing);
            push(a);
        }
        if (!rt.offRoute && wasOff) {
            queue.removeIf(q -> q.id.equals("off"));
            if (cur != null && cur.id.equals("off")) answer(false);
            Alert a = base("back", "nav", 4);
            a.kicker = "PARCOURS"; a.title = "DE RETOUR SUR LE PARCOURS";
            a.d1 = "Reste " + km1(rt.remaining()) + " km · arrivée vers " + clock(now + (long) (retMin * 60000)) + ".";
            push(a);
        }
        wasOff = rt.offRoute;
        // montée à venir
        Route.Climb nc = rt.nextClimb();
        if (nc != null && nc.d0 - rt.along <= 1000 && nc.d0 - rt.along > 150 && once("climb" + nc.no)) {
            Alert a = base("climb", "nav", 1);
            a.kicker = "MONTÉE " + nc.no + " / " + rt.climbs.size();
            a.title = "MONTÉE DANS " + (nc.d0 - rt.along < 950 ? Math.round((nc.d0 - rt.along) / 50) * 50 + " M" : "1 KM");
            a.d1 = String.format(Locale.FRANCE, "%s km à %.1f %% (+%d m), max %.0f %%.", km1(nc.d1 - nc.d0), nc.avg, Math.round(nc.gain), nc.max);
            a.d2 = "Monte à ton rythme : vise " + (int) (Math.round(0.9 * m.ftp / 5.0) * 5) + " W au maximum.";
            push(a);
        }
        // arrivée après la nuit
        long set = sunset(!Double.isNaN(s.lat) ? s.lat : 49.096, !Double.isNaN(s.lon) ? s.lon : 0.416, now);
        long eta = now + (long) (retMin * 60000);
        if (set > now && eta > set && road > 3 && cool("etanight", 30)) {
            Alert a = base("etanight", "sec", 0);
            a.kicker = "NUIT"; a.title = "ARRIVÉE APRÈS LA NUIT";
            a.d1 = "Arrivée estimée " + clock(eta) + ", coucher du soleil " + clock(set) + ".";
            a.d2 = "Raccourcis le parcours ou allume tes lumières.";
            push(a);
        }
        if (rt.remaining() < 150 && rt.length > 2000 && once("finish")) {
            Alert a = base("finish", "nav", 4);
            a.kicker = "PARCOURS"; a.title = "PARCOURS TERMINÉ";
            a.d1 = km1(rt.length) + " km bouclés. Bravo !";
            push(a);
        }
    }

    static String km1(double m) { return String.format(Locale.FRANCE, "%.1f", m / 1000); }

    // ------------------------------------------------------------------ matériel
    private void material(Ride.Sample s, int[] sBat, double retMin) {
        if (s.bat >= 0) {
            if (bat0 < 0) { bat0 = s.bat; bat0Sec = recSec; }
            if (s.bat <= 10 && once("bat10")) batAlert(true, s.bat, "Passe en luminosité basse, rentre vite.");
            else if (s.bat <= 20 && once("bat20")) batAlert(false, s.bat, "Baisse la luminosité pour tenir.");
            long el = recSec - bat0Sec;
            if (el > 1200 && bat0 - s.bat >= 3) {
                double perMin = (bat0 - s.bat) / (el / 60.0);
                double leftMin = s.bat / perMin;
                if (leftMin < retMin + 15 && once("batjust"))
                    batAlert(false, s.bat, "Il reste ≈ " + hm((long) (leftMin * 60)) + ", le retour en demande " + hm((long) (retMin * 60)) + ".");
            }
        }
        if (sBat != null) {
            String[] n = {"CAPTEUR DE PUISSANCE", "CEINTURE CARDIO", "RADAR"};
            for (int i = 0; i < sBat.length && i < 3; i++)
                if (sBat[i] >= 0 && sBat[i] <= 15 && once("sbat" + i)) {
                    Alert a = base("sbat" + i, "mat", 3);
                    a.kicker = "BATTERIE"; a.title = n[i] + " " + sBat[i] + " %";
                    a.d1 = "Pense à " + (i == 1 ? "changer la pile" : "le recharger") + " après la sortie.";
                    push(a);
                }
        }
    }

    private void batAlert(boolean crit, int b, String d) {
        Alert a = base("batc", "mat", crit ? 0 : 3); a.critical = crit;
        a.kicker = "BATTERIE"; a.title = "COMPTEUR " + b + " %"; a.d1 = d;
        push(a);
    }

    // ------------------------------------------------------------------ records de l'année
    private void records(Ride.Sample s, double p) {
        if (!s.sPwr) return;
        double old = ring[ringI];
        int prevN = ringN;
        ring[ringI] = p; ringI = (ringI + 1) % 1200; ringN = Math.min(1200, ringN + 1);
        int year = Calendar.getInstance().get(Calendar.YEAR);
        if (prefs.getInt("recYear", 0) != year) {
            SharedPreferences.Editor e = prefs.edit().putInt("recYear", year);
            for (int d : REC_S) e.putFloat("rec" + d, 0);
            e.apply();
        }
        for (int i = 0; i < 4; i++) {
            int d = REC_S[i];
            ringSum[i] += p;
            if (d == 1200) { if (prevN == 1200) ringSum[i] -= old; }
            else if (ringN > d) ringSum[i] -= ring[((ringI - 1 - d) % 1200 + 1200) % 1200];
            if (ringN < d) continue;
            double avg = ringSum[i] / d;
            float best = prefs.getFloat("rec" + d, 0);
            if (avg > rideBest[i]) rideBest[i] = avg;
            if (avg > best + 0.5) {
                prefs.edit().putFloat("rec" + d, (float) avg).putFloat("prev" + d, recPendingT[i] == 0 ? best : prefs.getFloat("prev" + d, best)).apply();
                if (best > 0) recPendingT[i] = recSec;     // pas d'alerte tant qu'il n'y a pas d'historique
            }
            // annonce à la fin de l'effort (20 s plus tard, quand l'effort retombe)
            if (recPendingT[i] > 0 && recSec - recPendingT[i] >= 20 && cool("rec" + d, 10)) {
                float b = prefs.getFloat("rec" + d, 0), pv = prefs.getFloat("prev" + d, 0);
                Alert a = base("rec" + d, "form", 4);
                a.kicker = "RECORD DE L'ANNÉE"; a.title = "RECORD " + REC_T[i] + " · " + Math.round(b) + " W";
                a.d1 = "Meilleure puissance sur " + REC_T[i].toLowerCase(Locale.FRANCE) + " cette année.";
                a.d2 = pv > 0 ? "Ancien record : " + Math.round(pv) + " W (+" + Math.round(b - pv) + " W)." : "";
                push(a);
                recPendingT[i] = 0;
            }
        }
    }

    // ------------------------------------------------------------------ fin de sortie : bilan ravito
    public static class Summary {
        public long sec; public double foodTaken, foodDue, drinkTaken, drinkDue; public int snooze; public List<int[]> log;
        public String note, next; public int portion, bidon; public double kj, ifv;
    }

    public void finish(Metrics m) {
        Summary su = new Summary();
        su.sec = recSec; su.foodTaken = foodTaken; su.foodDue = foodDue; su.drinkTaken = drinkTaken; su.drinkDue = drinkDue;
        su.kj = m.kj; su.ifv = intensity(m);
        su.snooze = foodSnooze; su.log = new ArrayList<>(foodLog); su.portion = portionG(); su.bidon = bidonMl();
        if (foodSnooze == 0) su.note = foodAsk > 0 ? "Tous les rappels validés : rien à redire." : "Sortie trop courte pour un rappel.";
        else su.note = foodSnooze + (foodSnooze > 1 ? " rappels repoussés" : " rappel repoussé")
                + (firstSnoozeSec > 0 ? " à partir de " + hm(firstSnoozeSec) : "") + ".";
        double h = recSec / 3600.0;
        int bars = (int) Math.ceil(foodDue / Math.max(20, portionG()));
        int bid = (int) Math.ceil(drinkDue / bidonMl());
        su.next = h > 0.4 ? String.format(Locale.FRANCE, "Sur %s à ce rythme, prévois %d barres ou gels et %d bidon%s.", hm(recSec), bars, bid, bid > 1 ? "s" : "") : "";
        boolean late = foodSnooze >= 2;
        prefs.edit().putBoolean("lateFood", late).apply();
        if (late) su.next += " Le compteur te rappellera 15 min plus tôt la prochaine fois.";
        last = recSec >= 30 * 60 && on("food") ? su : null;
        reset();
    }

    // ------------------------------------------------------------------ briefing au départ
    public static class Brief {
        public String title, sub, formeV, formeX, ventV, ventX, lumV, lumX, metV, metX, advice, routeV, routeX;
        public int formeRole = 1;
    }

    public Brief brief(List<JSONObject> rides, float[] w, Wind fc, double lat, double lon, int bat, Route route) {
        Brief b = new Brief();
        long now = System.currentTimeMillis();
        String day = new java.text.SimpleDateFormat("EEEE", Locale.FRANCE).format(new java.util.Date(now));
        b.title = day.substring(0, 1).toUpperCase(Locale.FRANCE) + day.substring(1) + ", " + clock(now);
        double t = w != null && w.length > 4 ? w[4] : Double.NaN;
        if (w != null) {
            double feel = Double.isNaN(t) || t > 10 ? t : 13.12 + 0.6215 * t - 11.37 * Math.pow(w[1], 0.16) + 0.3965 * t * Math.pow(w[1], 0.16);
            b.sub = (Double.isNaN(t) ? "" : Math.round(t) + " °C · ") + (Double.isNaN(feel) || Math.round(feel) == Math.round(t) ? "" : "ressenti " + Math.round(feel) + " °C · ")
                    + "vent " + Math.round(w[1]) + " km/h";
        } else b.sub = "Pas de prévision météo : connecte le wifi pour la charger.";
        // forme
        double w7 = 0, w28 = 0; int n28 = 0; long oldest = now;
        for (JSONObject r : rides) {
            long ago = now - r.optLong("t");
            if (ago < 7 * 86400000L) w7 += r.optDouble("tss");
            if (ago < 28 * 86400000L) { w28 += r.optDouble("tss"); n28++; oldest = Math.min(oldest, r.optLong("t")); }
        }
        double weeks = Math.max(1, Math.min(4, (now - oldest) / (7 * 86400000.0)));
        double avgW = Math.max(1, w28 / weeks);
        if (weeks < 2) n28 = Math.min(n28, 2);   // moins de 2 semaines d'historique : pas encore de comparaison
        boolean loaded = false, fresh = false;
        if (n28 < 3) { b.formeV = "Historique en construction"; b.formeX = "Le bilan de forme s'affine au fil de tes sorties."; b.formeRole = 3; }
        else if (w7 > avgW * 1.2) { loaded = true; b.formeV = "Semaine chargée · TSS " + Math.round(w7); b.formeX = "+" + Math.round((w7 / avgW - 1) * 100) + " % par rapport à ta moyenne. Plutôt endurance aujourd'hui."; b.formeRole = 1; }
        else if (w7 < avgW * 0.7) { fresh = true; b.formeV = "Semaine légère · TSS " + Math.round(w7); b.formeX = "Tu as de la fraîcheur : bon jour pour une séance de qualité."; b.formeRole = 4; }
        else { b.formeV = "Semaine normale · TSS " + Math.round(w7); b.formeX = "Charge habituelle : fais-toi plaisir, sans excès."; b.formeRole = 2; }
        // vent
        String windAdv = "";
        if (w != null) {
            b.ventV = Math.round(w[1]) + " km/h de " + card8(w[0]).toLowerCase(Locale.FRANCE);
            if (w[1] >= 10) { b.ventX = "Pars vers le " + card8(w[0]).toLowerCase(Locale.FRANCE) + " : retour vent dans le dos."; windAdv = "face au vent à l'aller"; }
            else b.ventX = "Vent faible : choisis ton parcours librement.";
            if (fc != null) {
                for (int hh = 1; hh <= 4; hh++) {
                    double[] f = fc.at(now + hh * 3600000L);
                    if (f != null && f[1] - w[1] >= 6) { b.ventX += " Il forcit vers " + clockH(now + hh * 3600000L) + " (" + Math.round(f[1]) + " km/h)."; break; }
                }
            }
        } else { b.ventV = "Vent inconnu"; b.ventX = "Pas de prévision en mémoire."; }
        // lumière
        long set = sunset(lat, lon, now);
        long limit = Long.MAX_VALUE;
        if (set > 0 && set > now) {
            b.lumV = "Coucher du soleil " + clock(set);
            b.lumX = hm((set - now) / 1000) + " de jour. Je te préviens à temps pour rentrer.";
            limit = set - 15 * 60000L;
        } else if (set > 0) { b.lumV = "Il fait nuit"; b.lumX = "Lumières avant et arrière obligatoires."; }
        else { b.lumV = "Lumière"; b.lumX = "Heure du coucher indisponible."; }
        // météo
        long dry = fc != null ? fc.dryUntil() : -1;
        if (fc == null || w == null) { b.metV = "Météo inconnue"; b.metX = ""; }
        else if (dry < 0) { b.metV = "Pas de pluie prévue"; b.metX = ""; }
        else if (dry - now < 20 * 60000L) { b.metV = "Pluie en cours ou imminente"; b.metX = ""; limit = Math.min(limit, now); }
        else { b.metV = "Sec jusqu'à " + clock(dry); b.metX = "Pluie probable ensuite. "; limit = Math.min(limit, dry); }
        if (!Double.isNaN(t) && t < 3) b.metX += "Risque de verglas (" + Math.round(t) + " °C). ";
        if (bat >= 0) b.metX += "Batterie compteur " + bat + " %" + (bat < 30 ? " : charge-le si tu pars longtemps." : " : OK.");
        long bb = Opts.backBy();
        if (bb > now) { limit = Math.min(limit, bb); b.lumX = b.lumX + " Retour prévu à " + clock(bb) + "."; }
        // conseil
        String kind = loaded ? "Endurance" : fresh ? "Séance de qualité" : "Sortie libre";
        String dur = "";
        if (limit != Long.MAX_VALUE && limit > now) {
            long mins = Math.min(180, (limit - now) / 60000L);
            dur = " " + (mins >= 60 ? (mins / 30) * 30 / 60 + " h" + ((mins / 30) % 2 == 1 ? "30" : "") : mins + " min");
        }
        StringBuilder adv = new StringBuilder(kind + dur);
        if (!windAdv.isEmpty()) adv.append(", ").append(windAdv);
        if (limit != Long.MAX_VALUE && limit > now) adv.append(", retour avant ").append(clock(limit + (set > 0 && limit == set - 15 * 60000L ? 0 : 0)));
        adv.append(".");
        b.advice = limit <= now ? "Mauvaises conditions : home trainer ou sortie courte et prudente." : adv.toString();
        if (route != null) {
            double v = 0; int nv = 0;
            for (JSONObject r : rides) { double sp = r.optDouble("spd", 0); if (sp > 10) { v += sp; nv++; } if (nv >= 10) break; }
            double spd = nv > 0 ? v / nv : 25;
            spd = Math.max(15, spd - route.gain / Math.max(1, route.length / 1000) * 0.6);     // le dénivelé ralentit
            long rdur = (long) (route.length / 1000 / spd * 3600);
            long reta = now + rdur * 1000;
            b.routeV = route.name.length() > 26 ? route.name.substring(0, 25) + "…" : route.name;
            StringBuilder rx = new StringBuilder(String.format(Locale.FRANCE, "%.1f km · D+ %d m · %d montée%s. ", route.length / 1000, Math.round(route.gain),
                    route.climbs.size(), route.climbs.size() > 1 ? "s" : ""));
            if (w != null && w[1] >= 8) {
                double[] ex = route.windExposure(0, route.length, w[0], w[1]);
                rx.append("Vent de face sur ").append(Math.round(ex[0] * 100)).append(" % du tracé. ");
            }
            rx.append("Arrivée vers ").append(clock(reta));
            if (set > now) rx.append(reta < set - 10 * 60000L ? " (avant la nuit)." : " : après la nuit, prévois tes lumières.");
            else rx.append(".");
            b.routeX = rx.toString();
            b.advice = (set > now && reta > set) ? "Parcours de " + hm(rdur) + " : pars vite ou raccourcis, la nuit tombe à " + clock(set) + "."
                    : "Parcours de " + hm(rdur) + (w != null && w[1] >= 10 ? ", gère le vent de face" : "") + ", arrivée vers " + clock(reta) + ".";
        }
        return b;
    }

    // ------------------------------------------------------------------ démo (captures)
    public void demo(String kind, Metrics m) {
        Alert a;
        switch (kind) {
            case "food2":
                foodSnooze = 2; foodDue = 160; foodTaken = 80; burned = 0.78 * 6.5 * m.weight; g0 = 6.5 * m.weight; burnEma = 0.03;
                lastFoodT = -1; recSec = 3 * 3600; nutrition(m, new float[]{0, 0, 0, 0, 14}, new Ride.Sample()); break;
            case "food":
                foodDue = 40; foodTaken = 0; g0 = 6.5 * m.weight; burned = 0.36 * g0; burnEma = 0.022; recSec = 72 * 60;
                lastFoodT = -1; nutrition(m, new float[]{0, 0, 0, 0, 14}, new Ride.Sample()); break;
            case "drink":
                drinkDue = 1300; drinkTaken = 900; recSec = 6000; lastDrinkT = -1; foodDue = 0; lastFoodT = recSec;
                nutrition(m, new float[]{0, 0, 0, 0, 24}, new Ride.Sample()); break;
            case "night":
                a = base("night", "sec", 0); a.critical = true; a.kicker = "NUIT"; a.title = "RENTRE MAINTENANT";
                a.d1 = "Coucher du soleil à 17:02 (dans 48 min)."; a.d2 = "À ton rythme, il te faut 1 h 05 pour rentrer (32 km).";
                a.chip1 = "CAP MAISON ↗ NE"; a.chip2 = "VENT DE FACE 18 km/h"; push(a); break;
            case "uturn":
                a = base("uturn", "wind", 2); a.kicker = "VENT DU RETOUR"; a.title = "DEMI-TOUR DANS 6 KM";
                a.d1 = "Retour vent de face 25 km/h (rafales 38)."; a.d2 = "Tourne là pour rentrer avec 30 % de réserve."; push(a); break;
            case "climb":
                a = base("climb", "nav", 1); a.kicker = "MONTÉE 1 / 3"; a.title = "MONTÉE DANS 1 KM";
                a.d1 = "2,4 km à 6,6 % (+158 m), max 8 %."; a.d2 = "Monte à ton rythme : vise 225 W au maximum."; push(a); break;
            case "off":
                a = base("off", "nav", 0); a.critical = true; a.kicker = "PARCOURS"; a.title = "HORS PARCOURS";
                a.d1 = "Tu es à 140 m du tracé."; a.d2 = "Fais demi-tour ou rejoins-le par le chemin le plus sûr.";
                a.chip1 = "REJOINS ↙ SUD-OUEST"; push(a); break;
            case "back":
                a = base("back15", "back", 2); a.kicker = "RETOUR À 12:00"; a.title = "DEMI-TOUR DANS 15 MIN";
                a.d1 = "Maison à 21 km. Tourne vers 11:02."; a.d2 = "Commence à revenir vers la maison."; push(a); break;
            case "record":
                a = base("rec1200", "form", 4); a.kicker = "RECORD DE L'ANNÉE"; a.title = "RECORD 20 MIN · 312 W";
                a.d1 = "Meilleure puissance sur 20 min cette année."; a.d2 = "Ancien record : 298 W (+14 W)."; push(a); break;
            default:
                a = base("wbal", "nrj", 1); a.kicker = "RÉSERVOIR W'BAL"; a.title = "20 % · LÈVE LE PIED";
                a.d1 = "Reste sous 230 W pendant 2 min avant de relancer."; push(a);
        }
        if (!queue.isEmpty()) { cur = queue.remove(queue.size() - 1); cur.shownAt = System.currentTimeMillis() - (cur.ask || cur.critical ? 0 : 3500); }
    }

    public void demoSummary() {
        last = new Summary();
        last.sec = 11100; last.foodTaken = 150; last.foodDue = 185; last.drinkTaken = 1600; last.drinkDue = 1800; last.snooze = 2;
        last.portion = 30; last.bidon = 600; last.kj = 1840; last.ifv = 0.74;
        last.log = new ArrayList<>();
        int[][] l = {{1800, 30, 1}, {2700, 30, 1}, {5400, 30, 0}, {6000, 40, 0}, {6600, 50, 1}, {7800, 30, 1}, {9000, 30, 1}};
        for (int[] x : l) last.log.add(x);
        last.note = "2 rappels repoussés à partir de 1 h 30.";
        last.next = "Sur 3 h 05 à ce rythme, prévois 7 barres ou gels et 3 bidons. Le compteur te rappellera 15 min plus tôt la prochaine fois.";
    }

    // ------------------------------------------------------------------ utilitaires
    private Alert base(String id, String fam, int role) { Alert a = new Alert(); a.id = id; a.fam = fam; a.role = role; return a; }
    private boolean once(String k) { if (once.contains(k)) return false; once.add(k); lastFire.put(k, System.currentTimeMillis()); return true; }

    static String hm(long sec) {
        long h = sec / 3600, mm = (sec / 60) % 60;
        return h > 0 ? h + " h " + String.format(Locale.FRANCE, "%02d", mm) : mm + " min";
    }
    static String clock(long ms) { return new java.text.SimpleDateFormat("HH:mm", Locale.FRANCE).format(new java.util.Date(ms)); }
    static String clockH(long ms) { return new java.text.SimpleDateFormat("H", Locale.FRANCE).format(new java.util.Date(ms)) + " h"; }
    static String liters(double ml) { return String.format(Locale.FRANCE, "%.1f L", ml / 1000); }

    static final String[] C8 = {"NORD", "NORD-EST", "EST", "SUD-EST", "SUD", "SUD-OUEST", "OUEST", "NORD-OUEST"};
    static String card8(double deg) { return C8[(int) Math.round(((deg % 360) + 360) % 360 / 45) % 8]; }
    static String arrow(double rel) {
        String[] a = {"↑", "↗", "→", "↘", "↓", "↙", "←", "↖"};
        return a[(int) Math.round(((rel % 360) + 360) % 360 / 45) % 8];
    }

    static double bearing(double la1, double lo1, double la2, double lo2) {
        double f1 = Math.toRadians(la1), f2 = Math.toRadians(la2), dl = Math.toRadians(lo2 - lo1);
        double y = Math.sin(dl) * Math.cos(f2), x = Math.cos(f1) * Math.sin(f2) - Math.sin(f1) * Math.cos(f2) * Math.cos(dl);
        return (Math.toDegrees(Math.atan2(y, x)) + 360) % 360;
    }

    /** heure du coucher du soleil (ms) pour le jour de `now`, ou -1 (algorithme de l'Almanach nautique) */
    static long sunset(double lat, double lon, long now) {
        if (Double.isNaN(lat) || Double.isNaN(lon)) return -1;
        Calendar c = Calendar.getInstance(java.util.TimeZone.getTimeZone("UTC"));
        c.setTimeInMillis(now);
        int n = c.get(Calendar.DAY_OF_YEAR);
        double lngHour = lon / 15, t = n + ((18 - lngHour) / 24);
        double M = 0.9856 * t - 3.289;
        double L = (M + 1.916 * Math.sin(Math.toRadians(M)) + 0.020 * Math.sin(Math.toRadians(2 * M)) + 282.634) % 360;
        if (L < 0) L += 360;
        double RA = Math.toDegrees(Math.atan(0.91764 * Math.tan(Math.toRadians(L))));
        RA = (RA + 360) % 360;
        RA += Math.floor(L / 90) * 90 - Math.floor(RA / 90) * 90;
        RA /= 15;
        double sinDec = 0.39782 * Math.sin(Math.toRadians(L)), cosDec = Math.cos(Math.asin(sinDec));
        double cosH = (Math.cos(Math.toRadians(90.833)) - sinDec * Math.sin(Math.toRadians(lat))) / (cosDec * Math.cos(Math.toRadians(lat)));
        if (cosH > 1 || cosH < -1) return -1;
        double H = Math.toDegrees(Math.acos(cosH)) / 15;
        double T = H + RA - 0.06571 * t - 6.622;
        double UT = ((T - lngHour) % 24 + 24) % 24;
        c.set(Calendar.HOUR_OF_DAY, 0); c.set(Calendar.MINUTE, 0); c.set(Calendar.SECOND, 0); c.set(Calendar.MILLISECOND, 0);
        return c.getTimeInMillis() + (long) (UT * 3600000);
    }
}
