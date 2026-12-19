package fr.nct.compteur;

import android.content.SharedPreferences;

/** Réglages de sortie et d'affichage (préférences « cfg »), lus partout dans l'appli. */
public final class Opts {
    static SharedPreferences p;

    static final float[] AP_SPEED = {2, 3, 5, 8, 10};
    static final int[] AP_DELAY = {2, 3, 5, 10};
    static final String[] LAP_T = {"NON", "1 KM", "5 KM", "10 KM", "5 MIN", "10 MIN", "AU DÉPART"};
    static final int[] SMOOTH = {1, 3, 5, 10};
    static final String[] START_PAGE = {"LIVE", "CARTE", "EFFORT"};
    static final int[] SCROLL = {0, 10, 20};

    private static int gi(String k, int d) { return p == null ? d : p.getInt(k, d); }
    private static boolean gb(String k, boolean d) { return p == null ? d : p.getBoolean(k, d); }
    static void put(String k, int v) { if (p != null) p.edit().putInt(k, v).apply(); }
    static void put(String k, boolean v) { if (p != null) p.edit().putBoolean(k, v).apply(); }
    static int next(String k, int d, int n) { int v = (gi(k, d) + 1) % n; put(k, v); return v; }
    static void flip(String k, boolean d) { put(k, !gb(k, d)); }

    // ---- sortie
    /** seuil de pause automatique en km/h (reprise 1,5 km/h au-dessus) */
    static float apSpeed() { return AP_SPEED[Math.min(AP_SPEED.length - 1, gi("apSpeedI", 1))]; }
    static int apDelay() { return AP_DELAY[Math.min(AP_DELAY.length - 1, gi("apDelayI", 1))]; }
    /** le chrono démarre tout seul dès que tu roules à plus de 8 km/h */
    static boolean autoStart() { return gb("autoStart", false); }
    /** 0 non, 1 = 1 km, 2 = 5 km, 3 = 10 km, 4 = 5 min, 5 = 10 min, 6 = au passage au point de départ */
    static int autoLap() { return gi("autoLap", 0); }
    /** moyenne de puissance avec les zéros de roue libre (standard) */
    static boolean zeroPower() { return gb("zeroP", true); }
    /** moyenne de cadence avec les zéros (en roue libre) */
    static boolean zeroCad() { return gb("zeroCad", false); }
    /** lissage de la puissance affichée en secondes */
    static int smooth() { return SMOOTH[Math.min(SMOOTH.length - 1, gi("smoothI", 1))]; }

    // ---- écran
    static int startPage() { return gi("startPage", 0); }
    /** passe sur GRIMPÉE au début d'une montée, revient ensuite */
    static boolean autoClimb() { return gb("autoClimb", true); }
    /** passe sur CARTE à l'approche d'un virage du parcours */
    static boolean autoMapTurn() { return gb("autoMapTurn", false); }
    /** défilement automatique des pages, en secondes (0 = non) */
    static int autoScroll() { return SCROLL[Math.min(SCROLL.length - 1, gi("scrollI", 0))]; }

    // ---- voix
    static final String[] VOICE = {"NON", "ALERTES", "TOUT"};
    /** 0 muette, 1 lit les alertes, 2 alertes + virages + tours + départ */
    static int voice() { return gi("voiceI", 2); }
    /** locuteur du modèle de voix (Siwis : une seule voix) */
    static int voiceSid() { return 0; }
    static final String[] VOICE_VOL = {"40 %", "60 %", "80 %", "100 %", "100 % + BOOST"};
    static final float[] VOICE_VOL_F = {.4f, .6f, .8f, 1f, 1f};
    static int voiceVolI() { return Math.min(VOICE_VOL.length - 1, gi("voiceVolI", 4)); }
    /** amplification du son de la voix (le boost pousse plus fort, avec un léger écrêtage) */
    static float voiceGain() { return voiceVolI() == 4 ? 2.6f : 1.6f; }

    // ---- heure de retour (pour une sortie, effacée après)
    /** heure à laquelle il faut être rentré (ms), 0 = pas d'heure */
    static long backBy() {
        long v = p == null ? 0 : p.getLong("backBy", 0);
        return v > 0 && System.currentTimeMillis() > v + 3 * 3600000L ? 0 : v;
    }
    static void setBackBy(long v) { if (p != null) p.edit().putLong("backBy", v).apply(); }

    static String apSpeedTxt() { float v = apSpeed(); return (v == (int) v ? String.valueOf((int) v) : String.valueOf(v)) + " KM/H"; }
}
