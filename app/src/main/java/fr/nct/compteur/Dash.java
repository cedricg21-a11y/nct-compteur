package fr.nct.compteur;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.view.MotionEvent;
import android.view.View;

import java.io.InputStream;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

/**
 * Interface du compteur NCT, entièrement dessinée en natif (aucune dépendance WebView).
 * Espace logique : 480 px de large, mis à l'échelle de l'écran.
 */
public class Dash extends View {

    public interface Host {
        void startStop();
        void radarBeep();
        void radarClear();
        boolean radarSound();
        void setRadarSound(boolean on);
        String radarDebug();
        boolean blockSleep();
        void setBlockSleep(boolean on);
        void discardRide();
        void lap();
        String finishRide();
        void saveKeyMap(Map<Integer, String> map);
        void setLearning(boolean on);
        java.util.List<Ble.Found> sensorList();
        String sensorStatus(Ble.Found f); // "on" | "saved" | ""
        void toggleSensor(Ble.Found f);
        void setKeepScanning(boolean on);
        void saveCfg(int ftp, int hrMax, double weight);
        void saveCda(double cda);
        boolean autoPause();
        void setAutoPause(boolean on);
        void openAndroidSettings();
        boolean mapReady();
        float[] mapPos();
        float[] wind();
        void mapExplore(boolean on);
        java.util.List<org.json.JSONObject> rides();
        void saveRide(org.json.JSONObject r);
        String mapInfo();
        void setMapVisible(boolean on);
        void mapZoom(int d);
        void mapTransform(float pivotX, float pivotY, float rotation);
        void openSettings(String action);
        int brightness();          // -1 = auto (système), sinon 1..100
        void setBrightness(int pct);
        void quitApp();
        void setLight(boolean light);   // thème clair / sombre (mémorisé)
        void alertBeep(boolean critical);
        Wind forecast();
        android.content.SharedPreferences alertPrefs();
        int[] sensorBat();
        Route route();
        java.util.List<java.io.File> routeFiles();
        String loadRoute(java.io.File f, boolean reverse);   // null si OK, sinon message d'erreur
        boolean uploadAuto();
        void setUploadAuto(boolean on);
        void stravaSend(String fitName);
        void afterRide(String fitName);
        void mapShowRoute();
        void setMapStandard(boolean std);
        long mapIdleMs();
        void clearRoute();
        StravaSync strava();
        void stravaOpen();
        void stravaSetup();
        void stravaAuthorize();
        void stravaDisconnect();
        void say(String text, boolean urgent);
        String voiceStatus();
        void voiceRetry();
        boolean voiceReady();
        void voiceVolume();
    }

    // ---------------------------------------------------------------- menus
    static final int M_DASH = 0, M_MENU = 1, M_SENS = 2, M_PROF = 3, M_HOME = 4, M_HIST = 5;
    static final String[] HOME = {"ROULER", "PARCOURS", "HISTORIQUE", "MA FORME", "MES PAGES", "CAPTEURS", "RÉGLAGES"};
    private int backMode = M_DASH, homeSel = 0, histSel = 0;
    private boolean mapExplore;
    private java.util.List<org.json.JSONObject> rides = new java.util.ArrayList<>();
    static final String[] MENU = {"CAPTEURS", "PROFIL", "PARCOURS", "SORTIE", "ALERTES", "ÉCRAN ET SONS", "PLUS…"};
    static final String[][] SUB = {
            {"PAUSE AUTOMATIQUE", "SEUIL DE PAUSE", "DÉLAI AVANT PAUSE", "DÉPART AUTOMATIQUE", "TOUR AUTOMATIQUE",
                    "PUISSANCE AFFICHÉE", "MOYENNE PUISSANCE", "MOYENNE CADENCE", "HEURE DE RETOUR", "ENVOI SUR STRAVA"},
            {"LUMINOSITÉ", "THÈME", "STYLE DE CARTE", "PAGE AU DÉPART", "GRIMPÉE AUTOMATIQUE", "CARTE AUX VIRAGES", "DÉFILEMENT DES PAGES", "VOIX", "VOLUME DE LA VOIX", "ALERTES RADAR"},
            {"WI-FI", "BLUETOOTH", "PARAMÈTRES ANDROID"},
            {"SÉCURITÉ", "ÉNERGIE", "MANGER / BOIRE", "VENT", "PARCOURS", "MATÉRIEL", "FORME ET RECORDS", "BRIEFING AU DÉPART", "SON DES ALERTES", "PORTIONS"},
            {"WI-FI", "BLUETOOTH", "PARAMÈTRES ANDROID", "BOUTONS", "QUITTER"}};
    static final String[] SUBT = {"SORTIE", "ÉCRAN ET SONS", "CONNEXIONS", "ALERTES", "PLUS"};
    static final String[] SUBD0 = {"le chrono s'arrête quand tu t'arrêtes", "vitesse sous laquelle le chrono se met en pause", "temps sous le seuil avant la pause",
            "le chrono démarre dès que tu roules", "un tour est marqué tout seul", "lissage des watts en gros chiffres",
            "compter ou non la roue libre (0 W)", "compter ou non les arrêts de pédalage", "le compteur te dit quand faire demi-tour", "envoi du .fit en fin de sortie"};
    static final String[] SUBD1 = {"luminosité de l'écran", "sombre ou clair", "NCT ou standard (comparaison)", "page affichée en lançant la sortie",
            "passe sur GRIMPÉE en montée, puis revient", "passe sur CARTE avant un virage du parcours", "les pages défilent toutes seules", "VOICE", "appuie pour changer et entendre un essai", "bip quand un véhicule arrive"};
    static final String[] SUBD4 = {"réglages Wi-Fi d'Android", "réglages Bluetooth d'Android",
            "tous les réglages Android", "réapprendre les 4 boutons", "fermer NCT Compteur"};
    static final String[] SUBD3 = {"nuit, pluie, verglas, capteur perdu", "réservoir bas, départ trop rapide, dérive FC",
            "rappels avec validation, suivi du retard", "retour vent de face, demi-tour, vent qui forcit",
            "hors parcours, montées à venir, arrivée", "batteries compteur et capteurs",
            "records de puissance de l'année", "forme, vent, lumière, météo, parcours", "aucun / critiques seulement / toutes",
            "à manger et à boire par « c'est fait »"};
    static final int M_SUB = 6;
    private int subId = 0, menuSel = 0;
    static final int[] BRIGHT = {-1, 5, 15, 30, 50, 75, 100};
    private int mode = M_HOME, sel = 0, profSel = 0;
    private boolean profEdit;
    private java.util.List<Ble.Found> sensCache = new java.util.ArrayList<>();
    private long sensRefresh;

    public void openMenu() { backMode = (mode == M_HOME) ? M_HOME : M_DASH; mode = M_MENU; sel = 0; invalidate(); }
    public void goHome() { mode = M_HOME; homeSel = 0; rides = host.rides(); sugBuilt = 0; invalidate(); }
    public void goDash() { mode = M_DASH; invalidate(); }
    public void openMode(int md) { mode = md; sel = 0; if (md == M_SENS) host.setKeepScanning(true); if (md == M_HIST) rides = host.rides(); invalidate(); }

    private void menuButton(String b) {
        if (mode == M_MENU) {
            if (b.equals("next")) sel = (sel + 1) % MENU.length;
            else if (b.equals("prev")) sel = (sel + MENU.length - 1) % MENU.length;
            else if (b.equals("lap")) mode = backMode;
            else if (b.equals("startstop")) menuOk(sel);
        } else if (mode == M_SUB) {
            int n = SUB[subId].length;
            if (b.equals("next")) sel = (sel + 1) % n;
            else if (b.equals("prev")) sel = (sel + n - 1) % n;
            else if (b.equals("lap")) { mode = M_MENU; sel = menuSel; }
            else if (b.equals("startstop")) subOk(subId, sel);
        } else if (mode == M_HOME) {
            homeButton(b);
        } else if (mode == M_HIST) {
            int n = rides.size();
            if (b.equals("next") && n > 0) histSel = (histSel + 1) % n;
            else if (b.equals("prev") && n > 0) histSel = (histSel + n - 1) % n;
            else if (b.equals("lap")) mode = M_HOME;
            else if (b.equals("startstop") && histSel < n) histSend(histSel);
        } else if (mode == M_SENS) {
            int n = sensCache.size();
            if (b.equals("next") && n > 0) sel = (sel + 1) % n;
            else if (b.equals("prev") && n > 0) sel = (sel + n - 1) % n;
            else if (b.equals("lap")) { host.setKeepScanning(false); mode = backMode == M_HOME && sensFromHome ? M_HOME : M_MENU; sel = 0; sensFromHome = false; }
            else if (b.equals("startstop") && sel < n) { host.toggleSensor(sensCache.get(sel)); sensRefresh = 0; }
        } else if (mode == M_PROF) {
            if (profEdit) {
                if (b.equals("next")) adjust(+1);
                else if (b.equals("prev")) adjust(-1);
                else { profEdit = false; host.saveCfg(m.ftp, m.hrMax, m.weight); host.saveCda(m.cda); }
            } else {
                if (b.equals("next")) profSel = (profSel + 1) % 4;
                else if (b.equals("prev")) profSel = (profSel + 3) % 4;
                else if (b.equals("startstop")) profEdit = true;
                else if (b.equals("lap")) { host.saveCfg(m.ftp, m.hrMax, m.weight); host.saveCda(m.cda); mode = M_MENU; sel = 1; }
            }
        }
        invalidate();
    }

    private boolean sensFromHome;

    private void doLap(boolean auto) {
        Metrics.Lap p = m.newLap();
        host.lap();
        lapFlashN = String.valueOf(p.n + 1);
        lapFlashS = (auto ? "AUTO  ·  " : "") + ms(p.t) + "  ·  " + Math.round(p.ap()) + " W  ·  " + f1(p.spd()) + " km/h";
        lapFlashT = now();
        lapFar = false;
        if (Opts.voice() >= 2) host.say("Tour " + (p.n + 1) + ". " + (p.t / 60) + " min " + (p.t % 60) + ". "
                + Math.round(p.ap()) + " W. " + Math.round(p.spd()) + " km/h.", false);
    }

    // ---- automatismes pendant la sortie : tour auto, page GRIMPÉE, carte aux virages, défilement
    private double lapLat = Double.NaN, lapLon;
    private boolean lapFar;

    private void autoTick(Ride.Sample x, String was) {
        if (was.equals("idle") && state.equals("rec") && mode == M_HOME) { mode = M_DASH; showPageNow(Math.min(2, Opts.startPage())); }
        if (state.equals("idle")) { lapLat = Double.NaN; return; }
        if (!state.equals("rec")) return;
        // tour automatique
        int al = Opts.autoLap();
        Metrics.Lap L = m.lap;
        if (al == 1 && L.dist >= 1000 || al == 2 && L.dist >= 5000 || al == 3 && L.dist >= 10000 || al == 4 && L.t >= 300 || al == 5 && L.t >= 600) doLap(true);
        if (x.sGps && !Double.isNaN(x.lat)) {
            if (Double.isNaN(lapLat)) { lapLat = x.lat; lapLon = x.lon; }
            double d = Wind.distKm(x.lat, x.lon, lapLat, lapLon) * 1000;
            if (d > 500) lapFar = true;
            if (al == 6 && lapFar && d < 30 && L.t > 60) doLap(true);
        }
        if (mode != M_DASH) return;
        autoPaging = true;
        // page GRIMPÉE automatique
        Route rt = host.route();
        boolean climbing = m.inClimb || (rt != null && rt.started && rt.currentClimb() != null);
        if (Opts.autoClimb()) {
            if (climbing && !climbAuto && cur != 3 && !turnAuto && x.spd < 40) { climbPrev = cur; showPage(3, 1); climbAuto = true; }
            else if (!climbing && climbAuto) { climbAuto = false; if (cur == 3) showPage(climbPrev, -1); }
        }
        // carte à l'approche d'un virage
        if (Opts.autoMapTurn() && rt != null && rt.started && !rt.offRoute) {
            Route.Turn tn = rt.nextTurn();
            double td = tn != null ? tn.d - rt.along : 1e9;
            if (td < 250 && !turnAuto && cur != P_MAP) { turnPrev = cur; showPage(P_MAP, 1); turnAuto = true; }
            else if (turnAuto && td > 350) { turnAuto = false; if (cur == P_MAP) showPage(turnPrev, -1); }
        }
        // défilement automatique
        int sc = Opts.autoScroll();
        if (sc > 0 && !climbAuto && !turnAuto && coach.current() == null && now() - pageT > sc * 1000L) showPage(cur + 1, 1);
        autoPaging = false;
    }


    private void adjust(int d) {
        if (profSel == 0) m.ftp = Math.max(80, Math.min(600, m.ftp + 5 * d));
        else if (profSel == 1) m.hrMax = Math.max(120, Math.min(230, m.hrMax + d));
        else if (profSel == 2) m.weight = Math.max(35, Math.min(150, Math.round((m.weight + .5 * d) * 2) / 2.0));
        else m.cda = Math.max(0.18, Math.min(0.50, Math.round((m.cda + .01 * d) * 100) / 100.0));
    }

    private void menuOk(int i) {
        menuSel = i;
        switch (i) {
            case 0: openMode(M_SENS); break;
            case 1: mode = M_PROF; profSel = 0; profEdit = false; break;
            case 2: openRoutes(M_MENU); break;
            case 3: mode = M_SUB; subId = 0; sel = 0; break;
            case 4: mode = M_SUB; subId = 3; sel = 0; break;
            case 5: mode = M_SUB; subId = 1; sel = 0; break;
            case 6: mode = M_SUB; subId = 4; sel = 0; break;
            case 99: if (state.equals("idle")) host.quitApp(); else toast("SORTIE EN COURS", AMBER); break;
            default: mode = backMode;
        }
    }

    private void subOk(int id, int i) {
        if (id == 4) {
            if (i == 0) host.openSettings(android.provider.Settings.ACTION_WIFI_SETTINGS);
            else if (i == 1) host.openSettings(android.provider.Settings.ACTION_BLUETOOTH_SETTINGS);
            else if (i == 2) host.openAndroidSettings();
            else if (i == 3) { mode = M_DASH; startLearn(); }
            else { if (state.equals("idle")) host.quitApp(); else toast("SORTIE EN COURS", AMBER); }
        } else if (id == 0) {
            switch (i) {
                case 0: host.setAutoPause(!host.autoPause()); break;
                case 1: Opts.next("apSpeedI", 1, Opts.AP_SPEED.length); break;
                case 2: Opts.next("apDelayI", 1, Opts.AP_DELAY.length); break;
                case 3: Opts.flip("autoStart", false); break;
                case 4: Opts.next("autoLap", 0, Opts.LAP_T.length); break;
                case 5: Opts.next("smoothI", 1, Opts.SMOOTH.length); break;
                case 6: Opts.flip("zeroP", true); break;
                case 7: Opts.flip("zeroCad", false); break;
                case 8: openBack(M_SUB); break;
                default: { StravaSync st = host.strava(); if (!st.canUpload()) host.stravaSetup(); else host.setUploadAuto(!host.uploadAuto()); }
            }
        } else if (id == 3) {
            if (i < 8) coach.toggle(Coach.FAM[i]);
            else if (i == 8) { coach.cycleSound(); if (coach.sound() > 0) host.alertBeep(true); }
            else coach.cyclePortions();
        } else if (id == 1) {
            if (i == 0) {
                int curB = host.brightness(), k = 0;
                for (int j = 0; j < BRIGHT.length; j++) if (BRIGHT[j] == curB) k = j;
                host.setBrightness(BRIGHT[(k + 1) % BRIGHT.length]);
            } else if (i == 1) {
                host.setLight(!LIGHT);
            } else if (i == 2) {
                host.setMapStandard(!MapHolder.standardStyle);
            } else if (i == 3) { Opts.next("startPage", 0, Opts.START_PAGE.length);
            } else if (i == 4) { Opts.flip("autoClimb", true);
            } else if (i == 5) { Opts.flip("autoMapTurn", false);
            } else if (i == 6) { Opts.next("scrollI", 0, Opts.SCROLL.length);
            } else if (i == 7) {
                host.voiceRetry();
                int v = Opts.next("voiceI", 2, Opts.VOICE.length);
                if (v > 0) host.say(v == 1 ? "Je lirai les alertes." : "Je lirai les alertes, les virages et les tours.", true);
            } else if (i == 8) {
                int v = Opts.next("voiceVolI", 4, Opts.VOICE_VOL.length);
                host.voiceVolume();
                if (!host.voiceReady()) toast(trunc(host.voiceStatus().toUpperCase(Locale.FRANCE), 34), AMBER);
                else host.say((v == 4 ? "Volume maximum, avec boost." : "Volume " + Opts.VOICE_VOL[v].replace(" %", "") + " pour cent.") + " Demi-tour dans 5 minutes.", true);
            } else { host.setRadarSound(!host.radarSound()); if (host.radarSound()) host.radarBeep(); }
        } else {
            if (i == 0) host.openSettings(android.provider.Settings.ACTION_WIFI_SETTINGS);
            else if (i == 1) host.openSettings(android.provider.Settings.ACTION_BLUETOOTH_SETTINGS);
            else host.openAndroidSettings();
        }
    }

    /** valeur affichée à droite d'une ligne de sous-menu */
    private String subChip(int id, int i) {
        if (id == 4) return "›";
        if (id == 0) {
            switch (i) {
                case 0: return host.autoPause() ? "OUI" : "NON";
                case 1: return "SOUS " + Opts.apSpeedTxt();
                case 2: return Opts.apDelay() + " S";
                case 3: return Opts.autoStart() ? "OUI" : "NON";
                case 4: return Opts.LAP_T[Opts.autoLap()];
                case 5: return Opts.smooth() == 1 ? "INSTANTANÉE" : "MOYENNE " + Opts.smooth() + " S";
                case 6: return Opts.zeroPower() ? "AVEC ZÉROS" : "SANS ZÉROS";
                case 7: return Opts.zeroCad() ? "AVEC ZÉROS" : "SANS ZÉROS";
                case 8: return Opts.backBy() > 0 ? Coach.clock(Opts.backBy()) : "NON";
                default: { StravaSync st = host.strava(); return !st.connected() ? "NON CONNECTÉ" : !st.canUpload() ? "À AUTORISER" : host.uploadAuto() ? "AUTO" : "MANUEL"; }
            }
        }
        if (id == 3) {
            if (i < 8) return coach.on(Coach.FAM[i]) ? "OUI" : "NON";
            if (i == 8) return new String[]{"AUCUN", "CRITIQUES", "TOUTES"}[coach.sound()];
            return coach.portionG() + " G · " + coach.bidonMl() + " ML";
        }
        if (id == 1) {
            if (i == 0) { int b = host.brightness(); return b < 0 ? "AUTO" : b + " %"; }
            if (i == 1) return LIGHT ? "CLAIR" : "SOMBRE";
            if (i == 2) return MapHolder.standardStyle ? "STANDARD" : "NCT";
            if (i == 3) return Opts.START_PAGE[Math.min(2, Opts.startPage())];
            if (i == 4) return Opts.autoClimb() ? "OUI" : "NON";
            if (i == 5) return Opts.autoMapTurn() ? "OUI" : "NON";
            if (i == 6) return Opts.autoScroll() == 0 ? "NON" : "TOUTES LES " + Opts.autoScroll() + " S";
            if (i == 7) return Opts.VOICE[Opts.voice()];
            if (i == 8) return Opts.VOICE_VOL[Opts.voiceVolI()];
            return host.radarSound() ? "SON ACTIVÉ" : "SON COUPÉ";
        }
        return "›";
    }

    // couleurs
    // couleurs : thème sombre (d'origine) ou clair, commutable à chaud
    static boolean LIGHT;
    static int BG, TILE, LINE, MUTE, TXT, CYAN, ORANGE, AMBER, DIM, HAIR, BG2, DARKBAND, HRC, INK, PAPER, ACT, ACT_INK, SELBG;
    static { applyTheme(false); }

    /** équivalents clairs des couleurs sombres (RVB) */
    private static final HashMap<Integer, Integer> LMAP = new HashMap<>();
    static {
        int[][] m = {
                {0x090E14, 0xF6F8FA}, {0x0E151E, 0xFFFFFF}, {0x1A2532, 0xD9E0E7}, {0x6C7D90, 0x5A6878}, {0xEEF3F7, 0x0B1118},
                {0x00E5C8, 0x00A58F}, {0xE85022, 0xE24A17}, {0xFFB02E, 0xE08600}, {0x3D4D5F, 0x8A97A5}, {0x1C2836, 0xD3DBE3},
                {0x06090D, 0xF6F8FA}, {0x0C131B, 0xFFFFFF}, {0x0F2A27, 0xDDF3EF}, {0x3A1409, 0xFBE3DA}, {0x13202B, 0xE4F4F1},
                {0x3A4858, 0xB0BBC6}, {0xFF6B3D, 0xE0362C}, {0x111A24, 0xE6EBF0}, {0x2A3A4C, 0xA9B6C3}, {0x8A9BB0, 0x5E6D7D},
                {0x141F2B, 0xE1E7EC}, {0x9BE36A, 0x3FA31C}, {0x0C1219, 0xEEF0EC}, {0x141D27, 0xE3E8ED}, {0xFFD23E, 0xD1A000},
                {0xFF8A2E, 0xE8701C}, {0xFF7A2E, 0xE8641C}, {0x2A3746, 0xC2CCD6}, {0xB5C2CF, 0x3A4654}, {0x5FE0A0, 0x2FBF7A},
                {0x1C2A38, 0xDCE3EA}, {0x5F7A94, 0x6A7F93}, {0x2E3B4A, 0xB8C2CC}, {0x120E06, 0xFFF6E6},
                {0x050607, 0xF6F8FA}, {0x0B0E11, 0xFFFFFF}, {0x1C2229, 0xD9E0E7}};
        for (int[] x : m) LMAP.put(x[0], x[1]);
    }

    /** couleur adaptée au thème courant (l'opacité est conservée) */
    static int k(int c) {
        if (!LIGHT) return c;
        Integer l = LMAP.get(c & 0xFFFFFF);
        return l == null ? c : (c & 0xFF000000) | l;
    }

    static void applyTheme(boolean light) {
        LIGHT = false;
        BG = 0xFF050607; TILE = 0xFF0B0E11; LINE = 0xFF1C2229; MUTE = 0xFF6C7D90; TXT = 0xFFEEF3F7;
        CYAN = 0xFF00E5C8; ORANGE = 0xFFE85022; AMBER = 0xFFFFB02E; DIM = 0xFF3D4D5F;
        HAIR = 0xFF1C2229; BG2 = 0xFF050607; DARKBAND = 0xFF0C131B; HRC = 0xFFFF6B3D;
        INK = 0xFFFFFFFF; PAPER = 0xFF06090D;   // pastilles : intérieur / contour
        ACT = 0xFFF2F4F6; ACT_INK = 0xFF050607; SELBG = 0xFF0E1216;
        if (!light) return;
        LIGHT = true;
        BG = k(BG); TILE = k(TILE); LINE = k(LINE); MUTE = k(MUTE); TXT = k(TXT); CYAN = k(CYAN); ORANGE = k(ORANGE);
        AMBER = k(AMBER); DIM = k(DIM); HAIR = k(HAIR); BG2 = k(BG2); DARKBAND = k(DARKBAND); HRC = k(HRC);
        INK = 0xFF0B1118; PAPER = 0xFFFFFFFF;
        ACT = 0xFF0B1118; ACT_INK = 0xFFFFFFFF; SELBG = 0xFFE9EDF1;
    }

    /** à appeler après un changement de thème */
    public void themeChanged() {
        logoFilter();
        lastZone = -1;
        invalidate();
    }

    private void logoFilter() {
        pb.setColorFilter(LIGHT ? new android.graphics.PorterDuffColorFilter(TXT, android.graphics.PorterDuff.Mode.SRC_IN) : null);
    }

    static final String[] PAGES = {"LIVE", "CARTE", "EFFORT", "GRIMPÉE", "TOUR"};
    static final int P_MAP = 1;

    private final Host host;
    Coach coach;
    private Coach.Brief brief;
    private boolean ravito;
    static final int M_BRIEF = 7, M_ROUTES = 8, M_STRAVA = 9;
    final Metrics m = new Metrics();
    private Ride.Sample s = new Ride.Sample();
    private String state = "idle";

    private Typeface bc5, bc6, bc7, bc8, b6, b7;
    private Bitmap logo, logoNct;
    private final Paint pf = new Paint(Paint.ANTI_ALIAS_FLAG), pt = new Paint(Paint.ANTI_ALIAS_FLAG),
            ps = new Paint(Paint.ANTI_ALIAS_FLAG), pb = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final RectF rf = new RectF();
    private final Path path = new Path();
    private Path icBolt, icHeart, icPin;
    private LinearGradient arcGrad, brandGrad;

    private float sc = 1, H = 800;
    private long born = System.currentTimeMillis();
    public boolean quiet;
    public String version = "";

    // pages
    private int cur = 0, prev = 0, dir = 1;
    private long pageT = 0;

    // zone / glow
    private int lastZone = -1, zoneCol = CYAN;
    private long zoneFlashT = 0;

    // overlays
    private String toastTxt = null; private int toastCol = CYAN; private long toastT = 0;
    private long lapFlashT = 0; private String lapFlashN = "", lapFlashS = "";
    private long confirmUntil = 0; private String confirmKind = "", confirmTitle = "", confirmSub1 = "", confirmSub2 = "";
    private int learnStep = -1; private final Map<Integer, String> learnMap = new LinkedHashMap<>();
    private String learnErr = "";
    static final String[][] LEARN = {{"next", "PAGE SUIVANTE"}, {"prev", "PAGE PRÉCÉDENTE"}, {"startstop", "START / PAUSE"}, {"lap", "TOUR"}};

    // tweens
    private static class Tw { double from, to; long start; }
    private final HashMap<String, Tw> tw = new HashMap<>();
    private double arcShown = 0;

    public Dash(Context c, Host h) {
        super(c);
        host = h;
        bc5 = tf(c, "bc-500"); bc6 = tf(c, "bc-600"); bc7 = tf(c, "bc-700"); bc8 = tf(c, "bc-800");
        b6 = tf(c, "b-600"); b7 = tf(c, "b-700");
        logo = bmp(c, "logo.png"); logoNct = bmp(c, "logo-nct.png");
        logoFilter();
        coach = new Coach(h.alertPrefs());
        ps.setStyle(Paint.Style.STROKE);
        arcGrad = new LinearGradient(60, 0, 420, 0, new int[]{CYAN, k(0xFF9BE36A), AMBER, ORANGE}, new float[]{0, .55f, .75f, 1}, Shader.TileMode.CLAMP);
        buildIcons();
        setBackground(null);
        s.state = "idle"; s.bat = -1;
    }

    static Typeface tf(Context c, String n) {
        try { return Typeface.createFromAsset(c.getAssets(), "fonts/" + n + ".ttf"); } catch (Exception e) { return Typeface.DEFAULT_BOLD; }
    }

    static Bitmap bmp(Context c, String n) {
        try (InputStream in = c.getAssets().open(n)) { return BitmapFactory.decodeStream(in); } catch (Exception e) { return null; }
    }

    private void buildIcons() {
        icBolt = new Path(); icBolt.moveTo(13, 2); icBolt.lineTo(4, 14); icBolt.lineTo(11, 14); icBolt.lineTo(10, 22); icBolt.lineTo(19, 10); icBolt.lineTo(12, 10); icBolt.close();
        icHeart = new Path(); icHeart.moveTo(12, 21);
        icHeart.cubicTo(12, 21, 4, 15.8f, 4, 9.8f); icHeart.cubicTo(4, 6.6f, 6.4f, 4.5f, 9, 4.5f);
        icHeart.cubicTo(10.4f, 4.5f, 11.4f, 5.1f, 12, 6.1f); icHeart.cubicTo(12.6f, 5.1f, 13.6f, 4.5f, 15, 4.5f);
        icHeart.cubicTo(17.6f, 4.5f, 20, 6.6f, 20, 9.8f); icHeart.cubicTo(20, 15.8f, 12, 21, 12, 21); icHeart.close();
        icPin = new Path(); icPin.addCircle(12, 9, 7, Path.Direction.CW); icPin.moveTo(6.2f, 13); icPin.lineTo(12, 22); icPin.lineTo(17.8f, 13); icPin.close();
    }

    // ================================================================= données

    public void setCfg(int ftp, int hrMax, double weight) { m.ftp = ftp; m.hrMax = hrMax; m.weight = weight; m.wPrime = 20000; }

    public void onSample(Ride.Sample x) {
        String was = state;
        s = x; state = x.state;
        if (!state.equals(was) && !quiet) {
            if (state.equals("rec")) toast(was.equals("pause") || was.equals("auto") ? "REPRISE" : "C'EST PARTI !", CYAN);
            if (state.equals("rec") && was.equals("idle") && Opts.voice() >= 2)
                host.say("C'est parti." + (Opts.backBy() > 0 ? " Retour prévu à " + Coach.clock(Opts.backBy()) + "." : ""), false);
            else if (state.equals("auto")) toast("PAUSE AUTO", AMBER);
            if (state.equals("auto")) autoSince = now();
            if (was.equals("auto") && state.equals("rec") && pauseMenu) pauseMenu = false; // reparti : on referme
            else if (state.equals("pause")) { pauseMenu = true; pauseSel = 0; delArmed = 0; }
        }
        // arrêt prolongé en pause auto (> 1 min) : le menu de pause s'ouvre tout seul
        if (state.equals("auto") && !pauseMenu && !autoMenuShown && now() - autoSince > 60000) { pauseMenu = true; pauseSel = 0; autoMenuShown = true; }
        if (!state.equals("auto")) autoMenuShown = false;
        radarCheck();
        if (!quiet) autoTick(x, was);
        if (!quiet) {
            coach.tick(x, m, state, host.wind(), host.forecast(), host.sensorBat(), host.route());
            turnBeep();
            Coach.Alert na = coach.current();
            boolean fresh = coach.takeNewShown() && na != null;
            if (fresh && coach.wantsSound(na)) host.alertBeep(na.critical || na.ask);
            if (fresh && Opts.voice() >= 1) host.say(na.title + ". " + (na.d1 == null ? "" : na.d1), na.critical);
        }
        m.push(x.p, x.hr, x.cad, x.spd, x.alt, x.dist, state.equals("rec"));
        double p3 = m.p3();
        set("pwr", p3); set("wkg", p3 / m.weight); set("pftp", 100 * p3 / m.ftp);
        set("hr", x.hr); set("cad", x.cad); set("spd", x.spd); set("dist", m.dist / 1000);
        set("np", m.np()); set("if", m.IF()); set("tss", m.tss()); set("wbal", m.wbalPct());
        set("grade", m.grade); set("vam", m.vam()); set("alt", Double.isNaN(x.alt) ? 0 : x.alt);
        set("dplus", m.dplus); set("p30", m.p30());
        Metrics.Lap L = m.lap;
        set("lapP", L.ap()); set("lapNp", L.np()); set("lapHr", L.hr()); set("lapS", L.spd()); set("lapC", L.cad()); set("lapW", L.ap() / m.weight);
        int z = m.zoneOf(p3);
        if (z != lastZone) {
            if (lastZone >= 0) zoneFlashT = now();
            lastZone = z; zoneCol = k(Metrics.ZCOL[z]);
        }
        invalidate();
    }

    public void sensorEvent(String text, boolean ok) { toast(text, ok ? CYAN : ORANGE); }

    static long now() { return System.currentTimeMillis(); }

    private void set(String k, double v) {
        if (Double.isNaN(v) || Double.isInfinite(v)) v = 0;
        Tw t = tw.get(k);
        long n = now();
        if (t == null) { t = new Tw(); t.from = v; t.to = v; t.start = n; tw.put(k, t); return; }
        t.from = cur(t, n); t.to = v; t.start = n;
    }

    private static double cur(Tw t, long n) {
        double k = Math.min(1, (n - t.start) / 450.0);
        k = 1 - Math.pow(1 - k, 3);
        return t.from + (t.to - t.from) * k;
    }

    private double v(String k) { Tw t = tw.get(k); return t == null ? 0 : cur(t, now()); }

    // ================================================================= boutons

    public boolean isLearning() { return learnStep >= 0; }

    // résumé de fin de sortie
    private boolean summary;
    private String sumTime = "", sumDist = "", sumDplus = "", sumNp = "", sumTss = "", sumKj = "", sumSpd = "", sumFile;

    public void button(String b) {
        if (learnStep >= 0) return;
        if (summary) { if (b.equals("lap") && manualSend()) { host.stravaSend(sumFile); invalidate(); return; } summary = false; afterSummary(); return; }
        if (ravito) { ravito = false; goHome(); return; }
        if (mode == M_BRIEF) { briefButton(b); invalidate(); return; }
        if (mode == M_ROUTES) { routesButton(b); invalidate(); return; }
        if (mode == M_STRAVA) { stravaButton(b); invalidate(); return; }
        if (mode == M_RINFO) { infoButton(b); invalidate(); return; }
        if (mode == M_METEO) { if (b.equals("lap") || b.equals("startstop")) mode = M_HOME; invalidate(); return; }
        if (mode == M_BACK) { backButton(b); invalidate(); return; }
        Coach.Alert al = coach.current();
        if (al != null && (al.ask || al.critical) && mode == M_DASH && !pauseMenu && (b.equals("startstop") || b.equals("lap"))) {
            coach.answer(b.equals("startstop") && (al.ask || al.critical)); invalidate(); return;
        }
        if (pauseMenu && (state.equals("pause") || state.equals("auto"))) { pauseButton(b); return; }
        pauseMenu = false;
        if (mode != M_DASH) { menuButton(b); return; }
        switch (b) {
            case "next": showPage(cur + 1, 1); break;
            case "prev": showPage(cur - 1, -1); break;
            case "startstop": confirmUntil = 0; host.startStop(); break;
            case "lap":
                if (state.equals("rec")) doLap(false);
                else if (state.equals("pause") || state.equals("auto")) {
                    pauseMenu = true; pauseSel = 0; delArmed = 0;
                } else goHome();
                break;
        }
        invalidate();
    }

    // ---------------------------------------------------------------- menu de pause
    static final String[] PAUSE = {"REPRENDRE", "TERMINER ET ENREGISTRER", "VOIR MES DONNÉES", "SUPPRIMER LA SORTIE"};
    private boolean pauseMenu, autoMenuShown; private int pauseSel; private long delArmed, autoSince;

    private void pauseButton(String b) {
        if (b.equals("next")) pauseSel = (pauseSel + 1) % PAUSE.length;
        else if (b.equals("prev")) pauseSel = (pauseSel + PAUSE.length - 1) % PAUSE.length;
        else if (b.equals("lap")) pauseMenu = false;
        else if (b.equals("startstop")) pauseOk(pauseSel);
        if (pauseSel != 3) delArmed = 0;
        invalidate();
    }

    private void pauseOk(int i) {
        switch (i) {
            case 0: pauseMenu = false; if (!state.equals("auto")) host.startStop(); break;
            case 1: pauseMenu = false; endRide(); break;
            case 2: pauseMenu = false; break;
            default:
                if (now() - delArmed < 4000) {
                    pauseMenu = false; delArmed = 0;
                    host.discardRide(); m.reset(); coach.reset(); lastZone = -1; goHome();
                    toast("SORTIE SUPPRIMÉE", ORANGE);
                } else delArmed = now();
        }
    }

    private void drawPauseMenu(Canvas c, long n) {
        pf.setColor(k(0xF7090E14)); c.drawRect(0, 0, 480, H, pf);
        pf.setShader(new RadialGradient(240, 140, 360, k(0x33FFB02E), k(0x00000000), Shader.TileMode.CLAMP));
        c.drawRect(0, 0, 480, H, pf); pf.setShader(null);
        text(c, state.equals("auto") ? "ARRÊT" : "PAUSE", 240, 104, bc8, 56, AMBER, Paint.Align.CENTER, .1f);
        if (state.equals("auto")) text(c, "pause automatique — repars pour reprendre", 240, 160, b6, 14, DIM, Paint.Align.CENTER, 0);
        text(c, hms(s.elapsed) + "   ·   " + String.format(Locale.US, "%.1f km", m.dist / 1000) + "   ·   " + i0(m.np()) + " W NP",
                240, 140, bc6, 20, MUTE, Paint.Align.CENTER, 0);
        String[] sub = {"START", "fichier .FIT + résumé", "rester en pause", now() - delArmed < 4000 ? "appuie encore pour confirmer" : "sans enregistrer"};
        int[] col = {CYAN, TXT, MUTE, ORANGE};
        float t0 = 172, rh = 86;
        for (int i = 0; i < PAUSE.length; i++) {
            boolean on = i == pauseSel;
            float t = t0 + i * (rh + 10), b = t + rh;
            boolean armed = i == 3 && now() - delArmed < 4000;
            pf.setColor(i == 0 ? (on ? CYAN : k(0xFF0F2A27)) : armed ? k(0xFF3A1409) : on ? k(0xFF13202B) : TILE);
            rf.set(12, t, 468, b); c.drawRoundRect(rf, 16, 16, pf);
            ps.setColor(on ? (i == 3 ? ORANGE : i == 0 ? INK : CYAN) : LINE); ps.setStrokeWidth(on ? 2.5f : 1); c.drawRoundRect(rf, 16, 16, ps);
            int tc = i == 0 ? (on ? BG : CYAN) : col[i];
            text(c, PAUSE[i], 30, t + 46, bc8, i == 0 ? 34 : 26, armed ? ORANGE : tc, Paint.Align.LEFT, .04f);
            text(c, sub[i], 30, t + 70, b6, 14, i == 0 && on ? k(0xBF090E14) : MUTE, Paint.Align.LEFT, 0);
            text(c, "›", 448, t + 56, bc8, 36, i == 0 && on ? BG : DIM, Paint.Align.RIGHT, 0);
        }
        footBtns(c, "‹  DONNÉES", "VALIDER  ›");
    }

    private void pauseTap(float x, float y) {
        if (y > H - FOOT) { pauseButton(x < 240 ? "lap" : "startstop"); return; }
        int i = (int) Math.floor((y - 172) / 96);
        if (i >= 0 && i < PAUSE.length && y >= 172) { pauseSel = i; pauseOk(i); invalidate(); }
    }

    /** termine la sortie : enregistre, affiche le résumé */
    private void endRide() {
                    {
                        // résumé de la sortie avant remise à zéro
                        sumTime = ms(s.elapsed); sumDist = String.format(Locale.US, "%.2f", m.dist / 1000);
                        sumDplus = String.valueOf(Math.round(m.dplus)); sumNp = i0(m.np()); sumTss = i0(m.tss());
                        sumKj = i0(m.kj); sumSpd = f1(m.spdAvg());
                        coach.finish(m);
                        String f = host.finishRide();
                        try {
                            org.json.JSONObject r = new org.json.JSONObject();
                            r.put("t", System.currentTimeMillis()); r.put("dur", s.elapsed); r.put("dist", m.dist);
                            r.put("dplus", m.dplus); r.put("np", m.np()); r.put("tss", m.tss()); r.put("kj", m.kj); r.put("spd", m.spdAvg());
                            if (f != null) r.put("file", f);
                            if (m.dist > 100 || s.elapsed > 60) host.saveRide(r);
                        } catch (Exception ignored) {}
                        host.afterRide(f);
                        sumFile = f != null && !f.isEmpty() ? f : null;
                        summary = true;
                        m.reset(); lastZone = -1;
                    }
    }

    private void confirm(String kind, String t, String s1, String s2) {
        confirmKind = kind; confirmTitle = t; confirmSub1 = s1; confirmSub2 = s2; confirmUntil = now() + 4000;
    }

    private boolean confirmed(String kind) {
        if (confirmKind.equals(kind) && now() < confirmUntil) { confirmUntil = 0; return true; }
        return false;
    }

    public void startLearn() {
        learnStep = 0; learnMap.clear(); learnErr = "";
        host.setLearning(true);
        invalidate();
    }

    /** touche brute (apprentissage, ou touche non assignée) */
    public void onKey(int code) {
        if (learnStep < 0) { toast("TOUCHE " + code + " NON ASSIGNÉE", AMBER); return; }
        if (learnMap.containsKey(code)) { learnErr = "Déjà utilisé — choisis un autre bouton"; invalidate(); return; }
        learnMap.put(code, LEARN[learnStep][0]);
        learnStep++; learnErr = "";
        if (learnStep >= LEARN.length) {
            learnStep = -1;
            host.saveKeyMap(new HashMap<>(learnMap));
            host.setLearning(false);
            toast("BOUTONS ENREGISTRÉS ✓", CYAN);
        }
        invalidate();
    }

    private boolean autoPaging, climbAuto, turnAuto;
    private int climbPrev, turnPrev;

    private void showPage(int i, int d) {
        if (!autoPaging) { climbAuto = false; turnAuto = false; }
        i = (i + PAGES.length) % PAGES.length;
        if (i == cur) return;
        prev = cur; cur = i; dir = d; pageT = now();
    }

    public void showPageNow(int i) { cur = (i + PAGES.length) % PAGES.length; prev = cur; pageT = 0; invalidate(); }
    public void skipSplash() { born = 0; }
    public void newLapQuiet() { m.newLap(); }
    public void demoSummary() { state = "pause"; endRide(); }

    public void toast(String t, int col) { toastTxt = t; toastCol = col; toastT = now(); invalidate(); }

    private float sx0, lastTapX, lastTapY;
    private long lastTapT;
    private boolean ignoreUp;
    @Override public boolean onTouchEvent(MotionEvent e) {
        if (e.getAction() == MotionEvent.ACTION_DOWN) {
            float x = e.getX() / sc, y = e.getY() / sc;
            sx0 = e.getX(); ignoreUp = false;
            float mb = mapBottom();
            if (mapShown && mode == M_DASH && y > HDR && y < mb) {
                if (x > 414 && Math.abs(y - (mb - 150)) < 25) { host.mapZoom(1); ignoreUp = true; return true; }
                if (x > 414 && Math.abs(y - (mb - 98)) < 25) { host.mapZoom(-1); ignoreUp = true; return true; }
                if (Math.abs(y - (mb - 46)) < 25 && x > (mapExplore ? 296 : 414)) {
                    mapExplore = !mapExplore; host.mapExplore(mapExplore); ignoreUp = true; invalidate(); return true;
                }
                if (mapExplore && navRoute() != null && x < 190 && Math.abs(y - (mb - 47)) < 25) { host.mapShowRoute(); ignoreUp = true; return true; }
                if (mapExplore) return false; // carte débloquée : elle reçoit le geste (déplacement, pincement)
            }
            return true;
        }
        if (e.getAction() == MotionEvent.ACTION_UP && ignoreUp) { ignoreUp = false; return true; }
        if (e.getAction() == MotionEvent.ACTION_UP) {
            float dx = (e.getX() - sx0) / sc, x = e.getX() / sc, y = e.getY() / sc;
            if (learnStep >= 0) {
                if (y > H - FOOT) { learnStep = -1; host.setLearning(false); toast("CONFIGURATION ANNULÉE", AMBER); invalidate(); }
                return true;
            }
            if (summary) { if (y > H - FOOT && x < 240 && manualSend()) { host.stravaSend(sumFile); invalidate(); return true; } summary = false; afterSummary(); return true; }
            if (ravito) { ravito = false; goHome(); return true; }
            if (mode == M_BRIEF) { if (y > H - FOOT) briefButton(x < 240 ? "lap" : "startstop"); invalidate(); return true; }
            if (mode == M_ROUTES) { routesTap(x, y); invalidate(); return true; }
            if (mode == M_STRAVA) { stravaTap(x, y); invalidate(); return true; }
            if (mode == M_RINFO) { infoTap(x, y); invalidate(); return true; }
            if (mode == M_METEO) { if (y > H - FOOT || y < 56) mode = M_HOME; invalidate(); return true; }
            if (mode == M_BACK) { backTap(x, y); invalidate(); return true; }
            Coach.Alert al = coach.current();
            if (al != null && mode == M_DASH && !pauseMenu && y >= 52 && y <= alertB) {
                if (al.ask) { if (y >= alertBtnT) coach.answer(x >= 240); }
                else coach.answer(al.critical);
                invalidate(); return true;
            }
            if (pauseMenu && (state.equals("pause") || state.equals("auto"))) { pauseTap(x, y); return true; }
            if (now() < confirmUntil) {
                if (y > H - FOOT) button(x < 240 ? "startstop" : "lap");
                return true;
            }
            if (mode != M_DASH) { menuTap(x, y); return true; }
            boolean paused = state.equals("pause") || state.equals("auto");
            if (paused && Math.abs(dx) < 30 && y > H - BAND - 58 && y < H - BAND - 8) { button(x < 240 ? "startstop" : "lap"); return true; }
            if (Math.abs(dx) > 60) button(dx < 0 ? "next" : "prev");
            else if (y < 56) openMenu();              // appui sur l'en-tête : menu
            else if (y > H - BAND && x < 240) button("startstop");
            return true;
        }
        return super.onTouchEvent(e);
    }

    // ================================================================= style validé (nov. 2026)
    static final float HDR = 46, BAND = 104;

    float mapBottom() { return H - BAND - 90; }
    float pivotY() { return HDR + (mapBottom() - HDR) * 0.62f; }

    private void lab(Canvas c, String s, float x, float y, Paint.Align a) { text(c, s, x, y, bc6, 16, MUTE, a, .06f); }

    private void hair(Canvas c, float x0, float y0, float x1, float y1) {
        pf.setColor(HAIR);
        if (y0 == y1) c.drawRect(x0, y0, x1, y0 + 1, pf); else c.drawRect(x0, y0, x0 + 1, y1, pf);
    }

    private void drawHeader(Canvas c) {
        java.util.Calendar cal = java.util.Calendar.getInstance();
        text(c, String.format(Locale.US, "%d:%02d", cal.get(java.util.Calendar.HOUR_OF_DAY), cal.get(java.util.Calendar.MINUTE)),
                16, 33, bc7, 26, TXT, Paint.Align.LEFT, 0);
        if (logoNct != null) {
            float h = 22, w = logoNct.getWidth() * h / logoNct.getHeight();
            rf.set(240 - w / 2, 12, 240 + w / 2, 12 + h); c.drawBitmap(logoNct, null, rf, pb);
        }
        // batterie
        float bx = 464;
        ps.setColor(TXT); ps.setStrokeWidth(2); rf.set(bx - 30, 16, bx - 2, 31); c.drawRoundRect(rf, 3, 3, ps);
        pf.setColor(TXT); rf.set(bx - 2, 20, bx + 1, 27); c.drawRect(rf, pf);
        if (s.bat >= 0) { rf.set(bx - 27, 19, bx - 27 + 22 * s.bat / 100f, 28); c.drawRect(rf, pf); }
        String bt = s.bat >= 0 ? s.bat + "%" : "--";
        pt.setTypeface(bc7); pt.setTextSize(22); pt.setLetterSpacing(0);
        float tw = pt.measureText(bt);
        text(c, bt, bx - 36, 32, bc7, 22, TXT, Paint.Align.RIGHT, 0);
        // capteurs
        float ix = bx - 40 - tw - 6;
        boolean blink = (now() / 500) % 2 == 0;
        int off = blink ? k(0xFF3A4858) : k(0x553A4858);
        icon(c, icPin, ix - 22, 13, s.sGps ? CYAN : off);
        icon(c, icHeart, ix - 48, 13, s.sHr ? HRC : off);
        icon(c, icBolt, ix - 74, 13, s.sPwr ? CYAN : off);
    }

    /** bandeau bas : chrono + distance (ou arrivée quand un parcours sera chargé) */
    private void drawFooter(Canvas c) {
        float y = H - BAND;
        pf.setColor(DARKBAND); c.drawRect(0, y, 480, H, pf);
        pf.setColor(CYAN); c.drawRect(0, y, 480, y + 2, pf);
        boolean paused = state.equals("pause") || state.equals("auto");
        int dc = state.equals("rec") ? ORANGE : paused ? AMBER : k(0xFF3A4858);
        boolean on = !state.equals("rec") || (now() / 600) % 2 == 0;
        pf.setColor(on ? dc : alpha(dc, 70)); c.drawCircle(23, y + 25, 5, pf);
        String l = state.equals("rec") ? "CHRONO" : state.equals("auto") ? "PAUSE AUTO" : state.equals("pause") ? "PAUSE" : "PRÊT";
        text(c, l, 34, y + 31, bc6, 16, paused ? AMBER : MUTE, Paint.Align.LEFT, .06f);
        text(c, hms(s.elapsed), 18, y + 80, bc7, 54, TXT, Paint.Align.LEFT, -.01f);
        Route rt = navRoute();
        long bb = Opts.backBy();
        if (bb > 0 && coach.backEta > 0 && !state.equals("idle")) {
            double mg = (bb - coach.backEta) / 60000.0;
            String lb, val; int col;
            if (!coach.backHome && !Double.isNaN(coach.backTurnMin)) {
                double tm = coach.backTurnMin;
                lb = "DEMI-TOUR · RETOUR " + Coach.clock(bb);
                val = tm <= 0.7 ? "MAINTENANT" : Coach.hm((long) (tm * 60)).replace(" min", "");
                col = tm <= 5 ? ORANGE : tm <= 15 ? AMBER : CYAN;
                if (tm > 0.7) {
                    String u = tm < 60 ? " min" : "";
                    pt.setTypeface(bc6); pt.setTextSize(26); float uw = pt.measureText(u);
                    lab(c, lb, 462, y + 31, Paint.Align.RIGHT);
                    text(c, u, 462, y + 80, bc6, 26, col, Paint.Align.RIGHT, 0);
                    text(c, val, 462 - uw, y + 80, bc7, 54, col, Paint.Align.RIGHT, -.01f);
                    return;
                }
            } else {
                lb = "ARRIVÉE " + Coach.clock(coach.backEta) + " · RETOUR " + Coach.clock(bb);
                val = (mg >= 0 ? "+" : "−") + Math.round(Math.abs(mg)) + " min";
                col = mg >= 0 ? k(0xFF35D07F) : mg > -5 ? AMBER : ORANGE;
            }
            lab(c, lb, 462, y + 31, Paint.Align.RIGHT);
            text(c, val, 462, y + 80, bc7, fit(val, bc7, 54, 250, 30), col, Paint.Align.RIGHT, -.01f);
            return;
        }
        lab(c, rt != null ? "RESTE · ARRIVÉE " + Coach.clock(eta(rt)) : "DISTANCE", 462, y + 31, Paint.Align.RIGHT);
        String d = String.format(Locale.US, "%.1f", (rt != null ? rt.remaining() : m.dist) / 1000);
        pt.setTypeface(bc6); pt.setTextSize(26); pt.setLetterSpacing(0);
        float kw = pt.measureText(" km");
        text(c, " km", 462, y + 80, bc6, 26, CYAN, Paint.Align.RIGHT, 0);
        text(c, d, 462 - kw, y + 80, bc7, 54, CYAN, Paint.Align.RIGHT, -.01f);
    }

    /** cellule de grille : libellé + valeur, alignement selon la colonne */
    private void cell(Canvas c, int col, float t, String label, String val, int vcol, String unit) {
        float x = col == 0 ? 16 : col == 1 ? 240 : 464;
        Paint.Align a = col == 0 ? Paint.Align.LEFT : col == 1 ? Paint.Align.CENTER : Paint.Align.RIGHT;
        text(c, label, x, t + 24, bc6, 17, MUTE, a, .05f);
        if (unit == null || unit.isEmpty()) { text(c, val, x, t + 76, bc7, 56, vcol, a, -.01f); return; }
        pt.setTypeface(bc7); pt.setTextSize(56); pt.setLetterSpacing(-.01f);
        float vw = pt.measureText(val);
        pt.setTypeface(bc6); pt.setTextSize(18); pt.setLetterSpacing(0);
        float uw = pt.measureText(" " + unit), tot = vw + uw;
        float x0 = a == Paint.Align.LEFT ? x : a == Paint.Align.CENTER ? x - tot / 2 : x - tot;
        text(c, val, x0, t + 76, bc7, 56, vcol, Paint.Align.LEFT, -.01f);
        text(c, " " + unit, x0 + vw, t + 76, bc6, 18, MUTE, Paint.Align.LEFT, 0);
    }

    private void gridLines(Canvas c, float t, int rows, float rh) {
        hair(c, 0, t, 480, t);
        for (int r = 0; r < rows; r++) {
            float y = t + r * rh;
            if (r > 0) hair(c, 0, y, 480, y);
            hair(c, 160, y + 6, 160, y + rh - 6); hair(c, 320, y + 6, 320, y + rh - 6);
        }
    }

    private String tempStr() { float[] w = host.wind(); double f = feels(w); return Double.isNaN(f) ? "--" : String.valueOf(Math.round(f)); }

    /** température ressentie (prévision Open-Meteo, sinon refroidissement éolien calculé) */
    static double feels(float[] w) {
        if (w == null || w.length < 5 || Float.isNaN(w[4])) return Double.NaN;
        if (w.length > 5 && !Float.isNaN(w[5])) return w[5];
        double t = w[4], v = w[1];
        return t <= 10 && v > 4.8 ? 13.12 + 0.6215 * t - 11.37 * Math.pow(v, 0.16) + 0.3965 * t * Math.pow(v, 0.16) : t;
    }

    /** coût du vent en watts (positif = te freine), ou NaN */
    private double windCost() {
        float[] w = host.wind();
        double v = s.spd / 3.6;
        if (w == null || v < 1.5) return Double.NaN;
        double head = w[1] / 3.6 * 0.7 * Math.cos(Math.toRadians(windRel(w[0]))); // vent à hauteur de cycliste ≈ 70 % du vent à 10 m
        double cda = m.cda, rho = 1.2, va = v + head;
        return 0.5 * rho * cda * v * (va * Math.abs(va) - v * v);
    }

    private void corner(Canvas c, boolean left, float yl, String label, String val, int col, String unit, float size) {
        float x = left ? 14 : 466;
        Paint.Align a = left ? Paint.Align.LEFT : Paint.Align.RIGHT;
        text(c, label, x, yl, bc6, 15, MUTE, a, .06f);
        pt.setTypeface(bc8); pt.setTextSize(size); pt.setLetterSpacing(0);
        float vw = pt.measureText(val);
        pt.setTypeface(bc8); pt.setTextSize(size * .43f);
        float uw = unit == null ? 0 : pt.measureText(unit);
        float x0 = left ? x : x - vw - uw;
        text(c, val, x0, yl + size * .95f, bc8, size, col, Paint.Align.LEFT, 0);
        if (unit != null) text(c, unit, x0 + vw, yl + size * .95f, bc8, size * .43f, left ? col : MUTE, Paint.Align.LEFT, 0);
    }

    // ---------------------------------------------------------------- LIVE : lunette boussole

    private void pageLive(Canvas c, float top, float bottom) {
        float gridT = bottom - 188 - 8, cx = 240;
        float avail = gridT - top, kz = Math.min(1f, avail / 446f);
        float cy = top + avail / 2 + 6 * kz;
        float R = 190;
        // coins (non mis à l'échelle)
        corner(c, true, top + 18, "RESSENTI", tempStr(), TXT, "°C", 46);
        double wc = windCost();
        String wcs = Double.isNaN(wc) ? "--" : (wc >= 0 ? "+" : "−") + Math.round(Math.abs(wc));
        corner(c, false, top + 18, "VENT", wcs, Double.isNaN(wc) ? MUTE : wc >= 0 ? ORANGE : CYAN, " W", 46);
        text(c, s.hr > 0 ? i0(v("hr")) : "--", 14, gridT - 22, bc8, 40, HRC, Paint.Align.LEFT, 0);
        text(c, "♥ BPM", 14, gridT - 6, bc6, 13, MUTE, Paint.Align.LEFT, .08f);
        text(c, i0(v("wbal")) + "%", 466, gridT - 22, bc8, 40, wcol(v("wbal")), Paint.Align.RIGHT, 0);
        text(c, "W'BAL", 466, gridT - 6, bc6, 13, MUTE, Paint.Align.RIGHT, .08f);
        c.save(); c.scale(kz, kz, cx, cy);
        // lunette
        ps.setStrokeCap(Paint.Cap.BUTT);
        ps.setColor(k(0xFF111A24)); ps.setStrokeWidth(18); c.drawCircle(cx, cy, R, ps);
        float hd = shownBearing;
        ps.setColor(k(0xFF2A3A4C)); ps.setStrokeWidth(2);
        for (int i = 0; i < 72; i++) {
            double a = Math.toRadians(i * 5 - hd);
            float l = i % 18 == 0 ? 14 : i % 6 == 0 ? 9 : 5;
            float sx = (float) Math.sin(a), sy = (float) -Math.cos(a);
            c.drawLine(cx + (R - l / 2) * sx, cy + (R - l / 2) * sy, cx + (R + l / 2) * sx, cy + (R + l / 2) * sy, ps);
        }
        String[] card = {"N", "E", "S", "O"};
        for (int i = 0; i < 4; i++) {
            double a = Math.toRadians(i * 90 - hd);
            float x = cx + R * (float) Math.sin(a), y = cy - R * (float) Math.cos(a);
            pf.setColor(BG2); c.drawCircle(x, y, 12, pf);
            text(c, card[i], x, y + 6, bc8, 18, i == 0 ? ORANGE : k(0xFF8A9BB0), Paint.Align.CENTER, 0);
        }
        // arc de puissance
        float pr = 159;
        rf.set(cx - pr, cy - pr, cx + pr, cy + pr);
        ps.setStrokeCap(Paint.Cap.ROUND);
        ps.setColor(k(0xFF141F2B)); ps.setStrokeWidth(22); c.drawArc(rf, 139, 262, false, ps);
        double tgt = Math.max(0, Math.min(1, v("pwr") / (m.ftp * 1.6)));
        arcShown += (tgt - arcShown) * 0.25;
        float sw = (float) (262 * arcShown);
        if (sw > 0.5f) {
            android.graphics.SweepGradient sg = new android.graphics.SweepGradient(cx, cy,
                    new int[]{CYAN, CYAN, k(0xFF9BE36A), AMBER, ORANGE, ORANGE}, new float[]{0, .01f, .55f * 262 / 360, .75f * 262 / 360, 262f / 360, 1});
            android.graphics.Matrix mx = new android.graphics.Matrix(); mx.setRotate(139, cx, cy); sg.setLocalMatrix(mx);
            ps.setShader(sg); c.drawArc(rf, 139, sw, false, ps); ps.setShader(null);
        }
        float[] hp = pt(cx, cy, 139 + sw, pr);
        pf.setColor(BG2); c.drawCircle(hp[0], hp[1], 15, pf);
        pf.setColor(INK); c.drawCircle(hp[0], hp[1], 11, pf);
        // arcs FC (gauche) et W'bal (droite)
        float ir = 138;
        rf.set(cx - ir, cy - ir, cx + ir, cy + ir);
        ps.setStrokeWidth(8);
        ps.setColor(k(0xFF141F2B)); c.drawArc(rf, 158.7f, 56.8f, false, ps); c.drawArc(rf, 21.3f, -56.8f, false, ps);
        double hrR = s.hr > 0 ? Math.max(0.02, Math.min(1, (s.hr - .5 * m.hrMax) / (.5 * m.hrMax))) : 0;
        if (hrR > 0) { ps.setColor(k(0xFFFF6B3D)); c.drawArc(rf, 158.7f, (float) (56.8 * hrR), false, ps); }
        double wb = Math.max(0.02, v("wbal") / 100);
        ps.setColor(wcol(v("wbal"))); c.drawArc(rf, 21.3f, (float) (-56.8 * wb), false, ps);
        ps.setStrokeCap(Paint.Cap.BUTT);
        // point de vent sur la lunette (direction d'où il vient, relative à ta marche)
        float[] w = host.wind();
        if (w != null) {
            double a = Math.toRadians(windRel(w[0]));
            float x = cx + R * (float) Math.sin(a), y = cy - R * (float) Math.cos(a);
            pf.setColor(ORANGE); c.drawCircle(x, y, 22, pf);
            ps.setColor(0xFFFFFFFF); ps.setStrokeWidth(3); c.drawCircle(x, y, 22, ps);
            text(c, String.valueOf(Math.round(w[1])), x, y + 8, bc8, 22, 0xFFFFFFFF, Paint.Align.CENTER, 0);
        }
        // centre
        String pw = i0(v("pwr"));
        pt.setTypeface(bc8); pt.setTextSize(64); pt.setLetterSpacing(0);
        float pwW = pt.measureText(pw);
        pt.setTypeface(bc8); pt.setTextSize(22);
        float wW = pt.measureText(" W");
        text(c, pw, cx - (pwW + wW) / 2, cy - 46, bc8, 64, AMBER, Paint.Align.LEFT, 0);
        text(c, " W", cx - (pwW + wW) / 2 + pwW, cy - 46, bc8, 22, MUTE, Paint.Align.LEFT, 0);
        text(c, f1(v("spd")), cx, cy + 52, bc8, 112, TXT, Paint.Align.CENTER, -.03f);
        text(c, String.format(Locale.US, "%.2f", m.spdAvg()), cx, cy + 92, bc7, 30, CYAN, Paint.Align.CENTER, 0);
        path.reset(); path.moveTo(cx, cy + 116); path.lineTo(cx + 11, cy + 142); path.lineTo(cx, cy + 136); path.lineTo(cx - 11, cy + 142); path.close();
        pf.setColor(TXT); c.drawPath(path, pf);
        c.restore();
        // grille
        float rh = 94;
        gridLines(c, gridT, 2, rh);
        cell(c, 0, gridT, "TOUR " + m.lap.n, ms(m.lap.t), TXT, null);
        cell(c, 1, gridT, "CADENCE", s.sPwr || s.sCsc ? i0(v("cad")) : "--", TXT, null);
        cell(c, 2, gridT, "NP", i0(v("np")), TXT, null);
        cell(c, 0, gridT + rh, "D+", i0(v("dplus")), TXT, null);
        cell(c, 1, gridT + rh, "PENTE %", f1(v("grade")), gcol(m.grade), null);
        cell(c, 2, gridT + rh, "ALTITUDE", i0(v("alt")), TXT, null);
    }

    // ---------------------------------------------------------------- RADAR (Varia)

    private final java.util.HashSet<Integer> radarSeen = new java.util.HashSet<>();
    private long radarFlashT;

    /**
     * Radar : au repos, fine ligne verte sur le bord droit (radar connecté, route libre).
     * Véhicule détecté : large bande colorée, le cycliste en haut et les véhicules qui remontent depuis le bas (140 m en bas),
     * halo sur tout le bord droit et bandeau du véhicule le plus proche.
     */
    private void drawRadar(Canvas c, long n) {
        if (!s.sRadar) return;
        float t = HDR + 6, b = H - BAND - 6;
        int cnt = s.rDist.length;
        if (cnt == 0) {
            pf.setColor(k(0x9900E5C8)); rf.set(474, t, 480, b); c.drawRoundRect(rf, 3, 3, pf);
            return;
        }
        int near = 999; for (int d : s.rDist) near = Math.min(near, d);
        boolean danger = near < 40;
        int col = danger ? ORANGE : AMBER;
        boolean pulse = (n / 250) % 2 == 0;
        // halo
        pf.setShader(new LinearGradient(330, 0, 480, 0, k(0x00000000), alpha(col, danger && pulse ? 170 : 120), Shader.TileMode.CLAMP));
        c.drawRect(330, t, 480, b, pf); pf.setShader(null);
        // bande large
        float x0 = 440, x1 = 480;
        pf.setColor(k(0xE606090D)); rf.set(x0, t, x1 + 10, b); c.drawRoundRect(rf, 10, 10, pf);
        pf.setColor(alpha(col, 70)); c.drawRoundRect(rf, 10, 10, pf);
        ps.setColor(col); ps.setStrokeWidth(3); rf.set(x0 + 1.5f, t + 1.5f, x1 + 10, b - 1.5f); c.drawRoundRect(rf, 10, 10, ps);
        // repères de distance
        for (int dm = 50; dm <= 100; dm += 50) {
            float y = t + 40 + dm / 140f * (b - t - 60);
            pf.setColor(alpha(col, 120)); c.drawRect(x0 + 8, y, x1 - 4, y + 2, pf);
        }
        // vélo
        path.reset(); path.moveTo((x0 + x1) / 2 + 4, t + 12); path.lineTo(x1 - 4, t + 32); path.lineTo((x0 + x1) / 2 + 4, t + 26); path.lineTo(x0 + 12, t + 32); path.close();
        pf.setColor(TXT); c.drawPath(path, pf);
        // véhicules
        for (int i = 0; i < cnt; i++) {
            float y = t + 58 + Math.min(140, s.rDist[i]) / 140f * (b - t - 80);
            int cc = s.rDist[i] < 40 ? ORANGE : AMBER;
            pf.setColor(cc); rf.set(x0 + 6, y - 18, x1 - 2, y + 18); c.drawRoundRect(rf, 7, 7, pf);
            pf.setColor(alpha(BG2, 200)); rf.set(x0 + 11, y - 12, x1 - 7, y - 4); c.drawRoundRect(rf, 3, 3, pf); // pare-brise
            text(c, String.valueOf(s.rDist[i]), (x0 + x1) / 2 + 2, y + 13, bc8, 15, BG2, Paint.Align.CENTER, 0);
        }
        // bandeau
        String lbl = (cnt > 1 ? cnt + " VÉHICULES · " : "VÉHICULE · ") + near + " m";
        pt.setTypeface(bc8); pt.setTextSize(22); pt.setLetterSpacing(.04f);
        float w = pt.measureText(lbl) + 28;
        pf.setColor(col); rf.set(432 - w, b - 44, 432, b - 6); c.drawRoundRect(rf, 19, 19, pf);
        text(c, lbl, 432 - w / 2, b - 17, bc8, 22, BG, Paint.Align.CENTER, .04f);
    }

    private int radarLastCnt = 0;

    /** à chaque échantillon : bip quand un nouveau véhicule apparaît, son « route libre » à la fin de la détection */
    private void radarCheck() {
        int cnt = s.sRadar ? s.rDist.length : 0;
        if (cnt == 0 && radarLastCnt > 0 && !quiet) host.radarClear();
        radarLastCnt = cnt;
        boolean fresh = false;
        java.util.HashSet<Integer> now = new java.util.HashSet<>();
        for (int id : s.rId) { now.add(id); if (!radarSeen.contains(id)) fresh = true; }
        radarSeen.clear(); radarSeen.addAll(now);
        if (fresh && !quiet) { host.radarBeep(); radarFlashT = now(); }
    }

    // ---------------------------------------------------------------- CARTE

    private void pageMap(Canvas c, float top, float bottom) {
        float mb = mapBottom();
        boolean live = mapShown && cur == P_MAP;
        if (!live) {
            pf.setColor(k(0xFF0C1219)); c.drawRect(0, top, 480, mb, pf);
            if (!host.mapReady()) {
                text(c, "AUCUNE CARTE TROUVÉE", 240, (top + mb) / 2 - 30, bc7, 26, TXT, Paint.Align.CENTER, .05f);
                text(c, "Copie un fichier .map (Mapsforge)", 240, (top + mb) / 2 + 6, b6, 16, MUTE, Paint.Align.CENTER, 0);
                text(c, "dans le dossier NCT/maps du compteur", 240, (top + mb) / 2 + 30, b6, 16, MUTE, Paint.Align.CENTER, 0);
                text(c, host.mapInfo(), 240, (top + mb) / 2 + 66, b6, 13, DIM, Paint.Align.CENTER, 0);
            }
        } else {
            pf.setShader(new LinearGradient(0, top, 0, top + 110, k(0xEE06090D), k(0x0006090D), Shader.TileMode.CLAMP));
            c.drawRect(0, top, 480, top + 110, pf);
            pf.setShader(new LinearGradient(0, mb - 60, 0, mb, k(0x0006090D), k(0xEE06090D), Shader.TileMode.CLAMP));
            c.drawRect(0, mb - 60, 480, mb, pf); pf.setShader(null);
            float px = 240, py = pivotY();
            if (mapExplore) { float[] mp = host.mapPos(); if (mp != null) { px = mp[0] / sc; py = mp[1] / sc; } }
            drawWindRing(c, px, py);
            c.save(); c.translate(px, py); c.rotate(shownBearing - mapRot);
            pf.setColor(k(0x5500E5C8)); c.drawCircle(0, 0, 26, pf);
            path.reset(); path.moveTo(0, -18); path.lineTo(13, 13); path.lineTo(0, 6); path.lineTo(-13, 13); path.close();
            pf.setColor(INK); c.drawPath(path, pf);
            ps.setColor(BG2); ps.setStrokeWidth(2.5f); ps.setStrokeJoin(Paint.Join.ROUND); c.drawPath(path, ps);
            c.restore();
            // coins : température / coût du vent
            float cy0 = navRoute() != null ? top + 104 : top + 22;
            corner(c, true, cy0, "RESSENTI", tempStr(), TXT, "°C", 40);
            double wc = windCost();
            corner(c, false, cy0, "VENT", Double.isNaN(wc) ? "--" : (wc >= 0 ? "+" : "−") + Math.round(Math.abs(wc)),
                    Double.isNaN(wc) ? MUTE : wc >= 0 ? ORANGE : CYAN, " W", 40);
            // boutons ronds : zoom + / − / exploration
            roundBtn(c, 444, mb - 150, "+"); roundBtn(c, 444, mb - 98, "−");
            if (mapExplore) {
                pf.setColor(CYAN); rf.set(300, mb - 70, 466, mb - 24); c.drawRoundRect(rf, 23, 23, pf);
                text(c, "◎ RECENTRER", 383, mb - 40, bc7, 18, BG, Paint.Align.CENTER, .06f);
                if (navRoute() != null) {
                    pf.setColor(alpha(BG2, 220)); rf.set(14, mb - 70, 186, mb - 24); c.drawRoundRect(rf, 23, 23, pf);
                    ps.setColor(ORANGE); ps.setStrokeWidth(2); c.drawRoundRect(rf, 23, 23, ps);
                    text(c, "TOUT LE PARCOURS", 100, mb - 40, bc7, 16, TXT, Paint.Align.CENTER, .04f);
                }
                // retour automatique sur ta position après 25 s sans toucher la carte
                if (host.mapIdleMs() > 25000) { mapExplore = false; post(() -> host.mapExplore(false)); }
            } else {
                // bouton « débloquer la carte » : flèches dans les 4 directions
                roundBtn(c, 444, mb - 46, null);
                float bx = 444, by = mb - 46;
                ps.setColor(TXT); ps.setStrokeWidth(2.4f); ps.setStrokeCap(Paint.Cap.ROUND);
                c.drawLine(bx - 12, by, bx + 12, by, ps); c.drawLine(bx, by - 12, bx, by + 12, ps);
                pf.setColor(TXT);
                for (int a = 0; a < 4; a++) {
                    c.save(); c.rotate(a * 90, bx, by);
                    path.reset(); path.moveTo(bx, by - 15); path.lineTo(bx - 5, by - 9); path.lineTo(bx + 5, by - 9); path.close(); c.drawPath(path, pf);
                    c.restore();
                }
                ps.setStrokeCap(Paint.Cap.BUTT);
            }
            // petite boussole (inutile en exploration : la carte est alors orientée nord)
            if (!mapExplore) {
            pf.setColor(k(0xCC06090D)); c.drawCircle(36, mb - 46, 20, pf);
            ps.setColor(k(0xFF2A3A4C)); ps.setStrokeWidth(1); c.drawCircle(36, mb - 46, 20, ps);
            c.save(); c.rotate(-mapRot, 36, mb - 46);
            path.reset(); path.moveTo(36, mb - 63); path.lineTo(41, mb - 52); path.lineTo(31, mb - 52); path.close();
            pf.setColor(ORANGE); c.drawPath(path, pf);
            c.restore();
            text(c, "N", 36, mb - 40, bc8, 12, TXT, Paint.Align.CENTER, 0);
            }
        }
        // ligne de données
        pf.setColor(BG2); c.drawRect(0, mb, 480, bottom, pf);
        gridLines(c, mb, 1, 90);
        cell(c, 0, mb, "PUISSANCE", i0(v("pwr")), AMBER, null);
        cell(c, 1, mb, "VITESSE", f1(v("spd")), TXT, null);
        cell(c, 2, mb, "FC", s.hr > 0 ? i0(v("hr")) : "--", HRC, null);
    }

    private void roundBtn(Canvas c, float x, float y, String l) {
        pf.setColor(k(0xCC06090D)); c.drawCircle(x, y, 22, pf);
        ps.setColor(k(0xFF2A3A4C)); ps.setStrokeWidth(1); c.drawCircle(x, y, 22, ps);
        if (l != null) text(c, l, x, y + 10, bc8, 28, TXT, Paint.Align.CENTER, 0);
    }

    private void drawWindRing(Canvas c, float px, float py) {
        float[] w = host.wind();
        float R = 54;
        ps.setColor(k(0x9906090D)); ps.setStrokeWidth(8); c.drawCircle(px, py, R, ps);
        ps.setColor(alpha(INK, 0x66)); ps.setStrokeWidth(1.5f); c.drawCircle(px, py, R, ps);
        if (w == null) return;
        double a = Math.toRadians(w[0] - mapRot);
        float x = px + R * (float) Math.sin(a), y = py - R * (float) Math.cos(a);
        pf.setColor(ORANGE); c.drawCircle(x, y, 17, pf);
        ps.setColor(0xFFFFFFFF); ps.setStrokeWidth(2.5f); c.drawCircle(x, y, 17, ps);
        text(c, String.valueOf(Math.round(w[1])), x, y + 7, bc8, 18, 0xFFFFFFFF, Paint.Align.CENTER, 0);
    }

    // ---------------------------------------------------------------- EFFORT

    private void pageEffort(Canvas c, float top, float bottom) {
        float cx = 240, cy = top + 154, R = 118;
        double pct = v("wbal");
        int on = (int) Math.round(pct / 100 * 40), wc = wcol(pct);
        ps.setStrokeWidth(26); ps.setStrokeCap(Paint.Cap.BUTT);
        rf.set(cx - R, cy - R, cx + R, cy + R);
        for (int i = 0; i < 40; i++) {
            ps.setColor(i < on ? wc : k(0xFF1A2532));
            c.drawArc(rf, -90 + i * 9 + 1.2f, 6.6f, false, ps);
        }
        String p = i0(pct);
        pt.setTypeface(bc8); pt.setTextSize(84); pt.setLetterSpacing(0);
        float pw = pt.measureText(p);
        pt.setTextSize(34); float uw = pt.measureText("%");
        text(c, p, cx - (pw + uw) / 2, cy + 18, bc8, 84, wc, Paint.Align.LEFT, 0);
        text(c, "%", cx - (pw + uw) / 2 + pw, cy + 18, bc8, 34, wc, Paint.Align.LEFT, 0);
        text(c, "RÉSERVOIR W'BAL", cx, cy + 52, bc7, 16, MUTE, Paint.Align.CENTER, .12f);
        text(c, f1(m.wbal / 1000) + " / " + i0(m.wPrime / 1000) + " kJ", cx, cy - 46, bc6, 16, MUTE, Paint.Align.CENTER, 0);
        // coins
        lab(c, "NP", 16, top + 34, Paint.Align.LEFT);           text(c, i0(v("np")), 16, top + 78, bc7, 48, TXT, Paint.Align.LEFT, 0);
        lab(c, "IF", 464, top + 34, Paint.Align.RIGHT);         text(c, String.format(Locale.US, "%.2f", v("if")), 464, top + 78, bc7, 48, TXT, Paint.Align.RIGHT, 0);
        lab(c, "TSS", 16, top + 250, Paint.Align.LEFT);         text(c, i0(v("tss")), 16, top + 292, bc7, 48, TXT, Paint.Align.LEFT, 0);
        lab(c, "TRAVAIL", 464, top + 250, Paint.Align.RIGHT);
        pt.setTypeface(bc6); pt.setTextSize(18); float kw = pt.measureText(" kJ");
        text(c, " kJ", 464, top + 292, bc6, 18, MUTE, Paint.Align.RIGHT, 0);
        text(c, i0(m.kj), 464 - kw, top + 292, bc7, 48, TXT, Paint.Align.RIGHT, 0);
        // zones
        float zt = top + 302, gridT = bottom - 90;
        hair(c, 0, zt, 480, zt);
        lab(c, "TEMPS DANS LES ZONES", 16, zt + 24, Paint.Align.LEFT);
        long tot = 0, zmax = 1; for (long x : m.zoneSec) { tot += x; zmax = Math.max(zmax, x); }
        text(c, hms(tot), 464, zt + 24, bc6, 16, TXT, Paint.Align.RIGHT, 0);
        float bx = 16, bw = 448;
        for (int i = 0; i < 7; i++) {
            float w = tot > 0 ? bw * m.zoneSec[i] / tot : (i == 0 ? bw : 0);
            pf.setColor(tot > 0 ? k(Metrics.ZCOL[i]) : k(0xFF1A2532)); c.drawRect(bx, zt + 36, bx + w, zt + 52, pf); bx += w;
        }
        float rowH = Math.max(20, (gridT - (zt + 62)) / 7f);
        int cz = Math.max(0, lastZone);
        for (int i = 0; i < 7; i++) {
            float y = zt + 62 + rowH * i + rowH / 2;
            text(c, Metrics.ZN[i], 16, y + 6, bc7, 18, k(Metrics.ZCOL[i]), Paint.Align.LEFT, 0);
            pf.setColor(k(0xFF141D27)); rf.set(52, y - 4, 404, y + 4); c.drawRoundRect(rf, 4, 4, pf);
            float w = (float) (352.0 * m.zoneSec[i] / zmax);
            if (w > 1) { pf.setColor(k(Metrics.ZCOL[i])); rf.set(52, y - 4, 52 + Math.max(8, w), y + 4); c.drawRoundRect(rf, 4, 4, pf); }
            text(c, ms(m.zoneSec[i]), 464, y + 6, bc7, 18, i == cz && state.equals("rec") ? TXT : MUTE, Paint.Align.RIGHT, 0);
        }
        gridLines(c, gridT, 1, 90);
        cell(c, 0, gridT, "MOY", i0(m.avgPower()), TXT, "W");
        cell(c, 1, gridT, "MAX", i0(m.maxPower), TXT, "W");
        cell(c, 2, gridT, "KCAL", i0(m.kj * 1.0), TXT, null);
    }

    // ---------------------------------------------------------------- GRIMPÉE

    private void pageClimb(Canvas c, float top, float bottom) {
        float gridT = bottom - 188, climbT = gridT - 56;
        lab(c, "PENTE", 16, top + 22, Paint.Align.LEFT);
        String g = f1(v("grade"));
        int gc = gcol(m.grade);
        pt.setTypeface(bc7); pt.setTextSize(104); pt.setLetterSpacing(-.01f);
        float gw = pt.measureText(g);
        text(c, g, 16, top + 112, bc7, 104, gc, Paint.Align.LEFT, -.01f);
        text(c, "%", 16 + gw, top + 112, bc7, 40, gc, Paint.Align.LEFT, 0);
        lab(c, "VAM", 464, top + 22, Paint.Align.RIGHT);       text(c, i0(v("vam")), 464, top + 68, bc7, 52, TXT, Paint.Align.RIGHT, 0);
        lab(c, "ALTITUDE", 464, top + 96, Paint.Align.RIGHT);
        pt.setTypeface(bc6); pt.setTextSize(18); float mw = pt.measureText(" m");
        text(c, " m", 464, top + 142, bc6, 18, MUTE, Paint.Align.RIGHT, 0);
        text(c, i0(v("alt")), 464 - mw, top + 142, bc7, 52, TXT, Paint.Align.RIGHT, 0);
        Route rtc = navRoute();
        Route.Climb rc = rtc != null ? rtc.currentClimb() : null, nx = rtc != null ? rtc.nextClimb() : null;
        if (rtc != null && rtc.hasEle && (rc != null || (nx != null && nx.d0 - rtc.along < 6000))) {
            Route.Climb cc = rc != null ? rc : nx;
            drawRouteProfile(c, rtc, Math.min(rtc.along, cc.d0) - 200, Math.max(rtc.along + 1500, cc.d1 + 200), top + 150, climbT, cc);
        } else drawProfile(c, 0, top + 150, 480, climbT);
        // montée en cours
        hair(c, 0, climbT, 480, climbT);
        if (rc != null) {
            lab(c, "MONTÉE " + rc.no + " / " + rtc.climbs.size() + " · SOMMET DANS", 16, climbT + 24, Paint.Align.LEFT);
            text(c, String.format(Locale.FRANCE, "%.1f km  ·  +%d m", (rc.d1 - rtc.along) / 1000, Math.round(Math.max(0, rtc.eleAt(rc.d1) - rtc.eleAt(rtc.along)))),
                    464, climbT + 24, bc7, 18, TXT, Paint.Align.RIGHT, 0);
            float f = (float) Math.max(0, Math.min(1, (rtc.along - rc.d0) / (rc.d1 - rc.d0)));
            pf.setColor(k(0xFF1A2532)); rf.set(16, climbT + 36, 464, climbT + 46); c.drawRoundRect(rf, 5, 5, pf);
            pf.setShader(new LinearGradient(16, 0, 464, 0, new int[]{k(0xFF9BE36A), k(0xFFFFD23E), k(0xFFFF8A2E)}, null, Shader.TileMode.CLAMP));
            rf.set(16, climbT + 36, 16 + 448 * f, climbT + 46); c.drawRoundRect(rf, 5, 5, pf); pf.setShader(null);
        } else if (nx != null && rtc != null) {
            lab(c, "PROCHAINE MONTÉE DANS " + Coach.km1(nx.d0 - rtc.along) + " KM", 16, climbT + 24, Paint.Align.LEFT);
            text(c, String.format(Locale.FRANCE, "%.1f km à %.1f %%  ·  +%d m", (nx.d1 - nx.d0) / 1000, nx.avg, Math.round(nx.gain)),
                    464, climbT + 24, bc7, 18, gcol(nx.avg), Paint.Align.RIGHT, 0);
            text(c, "Max " + Math.round(nx.max) + " %  ·  montée " + nx.no + " sur " + rtc.climbs.size(), 16, climbT + 46, b6, 14, MUTE, Paint.Align.LEFT, 0);
        } else if (m.inClimb) {
            lab(c, "MONTÉE EN COURS", 16, climbT + 24, Paint.Align.LEFT);
            text(c, String.format(Locale.US, "%.1f km  ·  +%d m  ·  %.1f %% moy", m.climbDist() / 1000, Math.round(m.climbGain()), m.climbAvgGrade()),
                    464, climbT + 24, bc7, 16, TXT, Paint.Align.RIGHT, 0);
            float f = (float) Math.min(1, m.climbDist() / 3000);
            pf.setColor(k(0xFF1A2532)); rf.set(16, climbT + 36, 464, climbT + 46); c.drawRoundRect(rf, 5, 5, pf);
            pf.setShader(new LinearGradient(16, 0, 464, 0, new int[]{k(0xFF9BE36A), k(0xFFFFD23E), k(0xFFFF8A2E)}, null, Shader.TileMode.CLAMP));
            rf.set(16, climbT + 36, 16 + 448 * f, climbT + 46); c.drawRoundRect(rf, 5, 5, pf); pf.setShader(null);
        } else lab(c, "PAS DE MONTÉE EN COURS", 16, climbT + 32, Paint.Align.LEFT);
        float rh = 94;
        gridLines(c, gridT, 2, rh);
        cell(c, 0, gridT, "D+", i0(v("dplus")), TXT, null);
        cell(c, 1, gridT, "PUISS. 30S", i0(v("p30")), AMBER, null);
        cell(c, 2, gridT, "W/KG", f1(v("p30") / m.weight), TXT, null);
        cell(c, 0, gridT + rh, "VITESSE", f1(v("spd")), TXT, null);
        cell(c, 1, gridT + rh, "CADENCE", s.sPwr || s.sCsc ? i0(v("cad")) : "--", TXT, null);
        cell(c, 2, gridT + rh, "FC", s.hr > 0 ? i0(v("hr")) : "--", HRC, null);
    }

    /** profil des 5 derniers km, coloré selon la pente */
    private void drawProfile(Canvas c, float l, float t, float r, float b) {
        int n = m.prof.size();
        if (n < 2) {
            text(c, "Le profil se dessine pendant la sortie", (l + r) / 2, (t + b) / 2 + 30, b6, 15, DIM, Paint.Align.CENTER, 0);
            return;
        }
        double d0 = m.prof.get(0).d, d1 = m.prof.get(n - 1).d, span = Math.max(1000, d1 - d0);
        double mn = 1e9, mx = -1e9;
        for (Metrics.Pt p : m.prof) { mn = Math.min(mn, p.a); mx = Math.max(mx, p.a); }
        if (mx - mn < 40) { double mid = (mx + mn) / 2; mn = mid - 20; mx = mid + 20; }
        float W = r - l, Hh = b - t - 16;
        float[] xs = new float[n], ys = new float[n];
        for (int i = 0; i < n; i++) {
            Metrics.Pt p = m.prof.get(i);
            xs[i] = (float) (r - 14 - (d1 - p.d) / span * (W - 14));
            ys[i] = (float) (b - (p.a - mn) / (mx - mn) * Hh);
        }
        for (int i = 0; i < n - 1; i++) {
            int j0 = Math.max(0, i - 3), j1 = Math.min(n - 1, i + 4);
            double dd = m.prof.get(j1).d - m.prof.get(j0).d;
            double gr = dd > 0 ? 100 * (m.prof.get(j1).a - m.prof.get(j0).a) / dd : 0;
            path.reset(); path.moveTo(xs[i], b); path.lineTo(xs[i], ys[i]); path.lineTo(xs[i + 1], ys[i + 1]); path.lineTo(xs[i + 1], b); path.close();
            pf.setColor(alpha(gcol(gr), 220)); c.drawPath(path, pf);
        }
        pf.setColor(INK); c.drawCircle(xs[n - 1], ys[n - 1], 9, pf);
        ps.setColor(BG2); ps.setStrokeWidth(4); c.drawCircle(xs[n - 1], ys[n - 1], 9, ps);
    }

    // ---------------------------------------------------------------- TOUR : vitesse moyenne

    private void pageLap(Canvas c, float top, float bottom) {
        Metrics.Lap L = m.lap, P = m.prevLap;
        text(c, "VITESSE MOYENNE · TOUR", 16, top + 24, bc6, 16, MUTE, Paint.Align.LEFT, .06f);
        pt.setTypeface(bc6); pt.setTextSize(16); pt.setLetterSpacing(.06f);
        text(c, String.valueOf(L.n), 16 + pt.measureText("VITESSE MOYENNE · TOUR "), top + 24, bc6, 16, CYAN, Paint.Align.LEFT, .06f);
        String sp = String.format(Locale.US, "%.2f", L.spd());
        pt.setTypeface(bc7); pt.setTextSize(140); pt.setLetterSpacing(-.01f);
        float sw = pt.measureText(sp);
        text(c, sp, 14, top + 152, bc7, 140, TXT, Paint.Align.LEFT, -.01f);
        text(c, " km/h", 14 + sw, top + 152, bc6, 24, MUTE, Paint.Align.LEFT, 0);
        if (P != null && P.spd() > 0) {
            double d = L.spd() - P.spd();
            text(c, (d >= 0 ? "▲ +" : "▼ ") + String.format(Locale.US, "%.2f", d) + " km/h", 16, top + 192, bc8, 26, d >= 0 ? CYAN : ORANGE, Paint.Align.LEFT, 0);
            text(c, "TOUR " + P.n + " · " + String.format(Locale.US, "%.2f", P.spd()), 464, top + 192, bc6, 16, MUTE, Paint.Align.RIGHT, .04f);
        } else text(c, "Appuie sur TOUR pour démarrer un nouveau tour", 16, top + 190, b6, 15, DIM, Paint.Align.LEFT, 0);
        // graphique : vitesse moyenne par tour
        float gridT = bottom - 188, ct = top + 210;
        hair(c, 0, ct, 480, ct);
        lab(c, "VITESSE MOYENNE PAR TOUR", 16, ct + 24, Paint.Align.LEFT);
        java.util.List<Metrics.Lap> all = new java.util.ArrayList<>(m.laps);
        all.add(L);
        int k = Math.min(6, all.size());
        java.util.List<Metrics.Lap> show = all.subList(all.size() - k, all.size());
        double mn = 1e9, mx = 0;
        for (Metrics.Lap x : show) { mn = Math.min(mn, x.spd()); mx = Math.max(mx, x.spd()); }
        double lo = Math.max(0, mn - 3), hi = Math.max(lo + 4, mx + 1);
        float base = gridT - 12, maxH = base - (ct + 60);
        float bw = Math.min(92, (448 - (k - 1) * 20) / (float) k);
        for (int i = 0; i < k; i++) {
            Metrics.Lap x = show.get(i);
            boolean curL = i == k - 1;
            float hh = (float) Math.max(18, (x.spd() - lo) / (hi - lo) * maxH);
            float bx = 16 + i * (bw + 20);
            pf.setColor(curL ? CYAN : k(0xFF2A3A4C)); rf.set(bx, base - hh, bx + bw, base); c.drawRoundRect(rf, 3, 3, pf);
            text(c, String.format(Locale.US, "%.2f", x.spd()), bx + bw / 2, base - hh - 8, bc7, 20, curL ? TXT : k(0xFF8A9BB0), Paint.Align.CENTER, 0);
            text(c, "T" + x.n, bx + bw / 2, base - 8, bc8, 16, curL ? BG : MUTE, Paint.Align.CENTER, 0);
        }
        float rh = 94;
        gridLines(c, gridT, 2, rh);
        cell(c, 0, gridT, "TEMPS TOUR", ms(L.t), TXT, null);
        cell(c, 1, gridT, "DISTANCE", String.format(Locale.US, "%.2f", L.dist / 1000), TXT, null);
        cell(c, 2, gridT, "PUISS. MOY", i0(L.ap()), TXT, null);
        cell(c, 0, gridT + rh, "FC MOY", L.hr() > 0 ? i0(L.hr()) : "--", TXT, null);
        cell(c, 1, gridT + rh, "CADENCE", L.cad() > 0 ? i0(L.cad()) : "--", TXT, null);
        cell(c, 2, gridT + rh, "VIT. GLOBALE", String.format(Locale.US, "%.2f", m.spdAvg()), TXT, null);
    }

    // ================================================================= dessin

    @Override protected void onDraw(Canvas c) {
        long n = now();
        sc = getWidth() / 480f;
        H = getHeight() / sc;
        c.save();
        c.scale(sc, sc);

        float top = HDR, bottom = H - BAND;
        double k0 = Math.min(1, (n - pageT) / 380.0);
        boolean showMap = cur == P_MAP && k0 >= 1 && mode == M_DASH && !summary && learnStep < 0
                && n >= confirmUntil && n - born > 3200 && host.mapReady();
        if (showMap != mapShown) {
            mapShown = showMap; final boolean v = showMap;
            if (!v && mapExplore) { mapExplore = false; post(() -> host.mapExplore(false)); }
            post(() -> host.setMapVisible(v));
        }
        c.save();
        if (mapShown) c.clipRect(0, top, 480, mapBottom(), android.graphics.Region.Op.DIFFERENCE);
        c.drawColor(BG2);
        c.restore();
        drawHeader(c);
        // carte orientée dans le sens de la marche
        float db = ((s.bearing - shownBearing + 540) % 360) - 180;
        shownBearing = (shownBearing + db * 0.15f + 360) % 360;
        mapRot = mapExplore || !headingUp ? 0 : shownBearing;
        if (mapShown) host.mapTransform(240 * sc, pivotY() * sc, mapRot);

        // pages (glissement)
        c.save();
        c.clipRect(0, top, 480, bottom);
        double k = Math.min(1, (n - pageT) / 380.0);
        k = 1 - Math.pow(1 - k, 3);
        if (k < 1) {
            c.save(); c.translate((float) (-dir * 480 * k), 0); drawPage(c, prev, top, bottom); c.restore();
            c.save(); c.translate((float) (dir * 480 * (1 - k)), 0); drawPage(c, cur, top, bottom); c.restore();
        } else drawPage(c, cur, top, bottom);
        c.restore();

        drawFooter(c);
        if (mode == M_DASH && !summary) drawRadar(c, n);
        if (mode == M_DASH && !summary && !pauseMenu && learnStep < 0) { drawNav(c, n); drawAlert(c, n); }
        if (mode != M_DASH) drawMenus(c, n);
        if (pauseMenu && (state.equals("pause") || state.equals("auto"))) drawPauseMenu(c, n);
        else if (pauseMenu) pauseMenu = false;
        drawOverlays(c, n);
        drawSplash(c, n);
        c.restore();

        postInvalidateDelayed(33);
    }

    private boolean mapShown;
    private float shownBearing = 0, mapRot = 0;
    public boolean headingUp = true;
    /** position du cycliste à l'écran : aux 2/3 bas de la carte pour voir la route devant */

    // ---------------------------------------------------------------- page carte


    /** angle relatif du vent (d'où il vient) par rapport à la direction de marche, -180..180 */
    private float windRel(float from) { float r = (from - s.bearing) % 360; if (r > 180) r -= 360; if (r < -180) r += 360; return r; }


    private static final String[] DIR16 = {"N", "NNE", "NE", "ENE", "E", "ESE", "SE", "SSE", "S", "SSO", "SO", "OSO", "O", "ONO", "NO", "NNO"};



    private void drawGlow(Canvas c, long n) {
        float a = n - zoneFlashT < 700 ? .28f : .10f;
        int col = (zoneCol & 0x00FFFFFF) | ((int) (a * 255) << 24);
        pf.setShader(new RadialGradient(240, 150, 380, col, k(0x00000000), Shader.TileMode.CLAMP));
        c.drawRect(0, 0, 480, H, pf);
        pf.setShader(null);
    }

    // ---------------------------------------------------------------- en-tête / pied


    private void icon(Canvas c, Path p, float x, float y, int col) {
        c.save(); c.translate(x, y); c.scale(20 / 24f, 20 / 24f);
        pf.setColor(col); c.drawPath(p, pf); c.restore();
    }

    private void brand(Canvas c, float l, float t, float r, float b) {
        pf.setColor(ORANGE);
        rf.set(l, t, r, b); c.drawRoundRect(rf, (b - t) / 2, (b - t) / 2, pf);
    }


    // ---------------------------------------------------------------- pages

    private void drawPage(Canvas c, int i, float top, float bottom) {
        switch (i) {
            case 0: pageLive(c, top, bottom); break;
            case 1: pageMap(c, top, bottom); break;
            case 2: pageEffort(c, top, bottom); break;
            case 3: pageClimb(c, top, bottom); break;
            default: pageLap(c, top, bottom); break;
        }
    }






    // ---------------------------------------------------------------- overlays

    private void drawOverlays(Canvas c, long n) {
        // bandeau pause : rappel des actions
        if ((state.equals("pause") || state.equals("auto")) && mode == M_DASH && n >= confirmUntil && !summary && !pauseMenu) {
            float y = H - BAND - 58;
            pf.setColor(k(0xF2120E06)); rf.set(12, y, 468, y + 50); c.drawRoundRect(rf, 14, 14, pf);
            ps.setColor(AMBER); ps.setStrokeWidth(2); c.drawRoundRect(rf, 14, 14, ps);
            text(c, state.equals("auto") ? "REPARS = REPRISE" : "START  reprendre", 128, y + 32, bc7, 20, AMBER, Paint.Align.CENTER, .06f);
            pf.setColor(k(0x66FFB02E)); c.drawRect(239, y + 12, 241, y + 38, pf);
            text(c, "TOUR  menu", 354, y + 32, bc7, 20, TXT, Paint.Align.CENTER, .06f);
        }
        if (summary) { drawSummary(c); return; }
        if (ravito) { drawRavito(c); return; }
        // toast
        if (toastTxt != null) {
            long e = n - toastT;
            if (e < 2200) {
                float k = e < 350 ? e / 350f : e > 1850 ? 1 - (e - 1850) / 350f : 1;
                pt.setTypeface(bc7); pt.setTextSize(20); pt.setLetterSpacing(.1f);
                float w = pt.measureText(toastTxt) + 40, y = 64 - 30 * (1 - k);
                pf.setColor(toastCol); pf.setAlpha((int) (255 * k));
                rf.set(240 - w / 2, y, 240 + w / 2, y + 44); c.drawRoundRect(rf, 22, 22, pf); pf.setAlpha(255);
                text(c, toastTxt, 240, y + 29, bc7, 20, (BG & 0x00FFFFFF) | ((int) (255 * k) << 24), Paint.Align.CENTER, .1f);
            } else toastTxt = null;
        }
        // nouveau tour
        long le = n - lapFlashT;
        if (lapFlashT > 0 && le < 2200) {
            float k = le < 300 ? le / 300f : le > 1900 ? 1 - (le - 1900) / 300f : 1;
            pf.setColor(k(0xEB090E14)); pf.setAlpha((int) (235 * k)); c.drawRect(0, 0, 480, H, pf); pf.setAlpha(255);
            int a = (int) (255 * k);
            pt.setTypeface(bc8); pt.setTextSize(96); pt.setLetterSpacing(.04f);
            float w1 = pt.measureText("TOUR "), w2 = pt.measureText(lapFlashN);
            text(c, "TOUR ", 240 - (w1 + w2) / 2, H / 2, bc8, 96, alpha(TXT, a), Paint.Align.LEFT, .04f);
            text(c, lapFlashN, 240 - (w1 + w2) / 2 + w1, H / 2, bc8, 96, alpha(CYAN, a), Paint.Align.LEFT, .04f);
            text(c, lapFlashS, 240, H / 2 + 44, bc6, 26, alpha(MUTE, a), Paint.Align.CENTER, 0);
        }
        // confirmation
        if (n < confirmUntil) {
            pf.setColor(k(0xF5090E14)); c.drawRect(0, 0, 480, H, pf);
            text(c, confirmTitle, 240, H / 2 - 20, bc8, 46, TXT, Paint.Align.CENTER, 0);
            text(c, confirmSub1, 240, H / 2 + 30, b6, 20, MUTE, Paint.Align.CENTER, 0);
            text(c, confirmSub2, 240, H / 2 + 60, b6, 20, MUTE, Paint.Align.CENTER, 0);
            footBtns(c, "REPRENDRE", "TERMINER  ✓");
        }
        // apprentissage des boutons
        if (learnStep >= 0) {
            pf.setColor(k(0xF5090E14)); c.drawRect(0, 0, 480, H, pf);
            text(c, "CONFIGURATION DES BOUTONS", 240, H / 2 - 150, b7, 15, MUTE, Paint.Align.CENTER, .2f);
            text(c, (learnStep + 1) + " / 4", 240, H / 2 - 100, bc7, 22, CYAN, Paint.Align.CENTER, 0);
            text(c, "Appuie sur le bouton", 240, H / 2 - 50, b6, 28, TXT, Paint.Align.CENTER, 0);
            text(c, LEARN[learnStep][1], 240, H / 2 + 20, bc8, 56, CYAN, Paint.Align.CENTER, .02f);
            text(c, learnErr, 240, H / 2 + 80, bc6, 20, ORANGE, Paint.Align.CENTER, 0);
            footBtns(c, "ANNULER", null);
        }
    }

    private void drawSummary(Canvas c) {
        pf.setColor(BG); c.drawRect(0, 0, 480, H, pf);
        drawGlowStatic(c);
        text(c, "SORTIE TERMINÉE", 240, 92, bc8, 44, TXT, Paint.Align.CENTER, .04f);
        brand(c, 140, 108, 340, 112);
        text(c, sumFile != null ? "Fichier .FIT enregistré ✓" : "Aucun fichier enregistré", 240, 142, b6, 16, sumFile != null ? CYAN : ORANGE, Paint.Align.CENTER, 0);
        String[][] it = {{"DURÉE", sumTime, ""}, {"DISTANCE", sumDist, "KM"}, {"VITESSE MOY", sumSpd, "KM/H"}, {"DÉNIVELÉ +", sumDplus, "M"},
                {"NP", sumNp, "W"}, {"TSS", sumTss, ""}, {"TRAVAIL", sumKj, "KJ"}};
        float t = 166, rh = Math.min(84, (H - FOOT - 20 - t - 30) / 4);
        for (int i = 0; i < it.length; i++) {
            float x = i % 2 == 0 ? 12 : 246, y = t + (i / 2) * (rh + 8);
            float w = (i == it.length - 1) ? 456 : 222;
            tile(c, x, y, x + w, y + rh, it[i][0], null);
            valUnit(c, x + 14, y + rh - 14, it[i][1], 44, it[i][2]);
        }
        StravaSync st = host.strava();
        String us = st.upStatus;
        if (sumFile != null) {
            String line = !us.isEmpty() ? "STRAVA · " + us : st.canUpload() ? "Envoi Strava manuel : touche STRAVA" : st.connected() ? "Envoi Strava : autorisation à donner (Menu › Sortie)" : "NCT / " + sumFile;
            int lc = us.contains("✓") ? CYAN : us.startsWith("Envoi refus") || us.startsWith("Fichier") ? ORANGE : us.startsWith("Pas de r") ? AMBER : DIM;
            text(c, trunc(line, 60), 240, H - FOOT - 14, b6, 13, lc, Paint.Align.CENTER, 0);
        }
        pf.setColor(k(0xE6090E14)); c.drawRect(0, H - FOOT, 480, H, pf);
        footBtns(c, manualSend() ? "STRAVA  ↑" : null, "CONTINUER  ›");
    }

    private void drawSplash(Canvas c, long n) {
        long e = n - born;
        if (e > 3200) return;
        float alphaAll = e < 2600 ? 1 : 1 - (e - 2600) / 600f;
        int sl = c.saveLayerAlpha(0, 0, 480, H, (int) (255 * alphaAll));
        c.drawColor(BG);
        float lw = 400, lh = logo != null ? logo.getHeight() * lw / logo.getWidth() : 180;
        float lx = 40, ly = H / 2 - lh / 2 - 40;
        float k = ease((e - 150) / 900f);
        if (logo != null && k > 0) {
            c.save(); c.clipRect(lx, ly, lx + lw * k, ly + lh);
            rf.set(lx, ly, lx + lw, ly + lh); c.drawBitmap(logo, null, rf, pb);
            c.restore();
            // reflet
            float sk = (e - 1050) / 900f;
            if (sk > 0 && sk < 1) {
                float sx = lx - 120 + (lw + 240) * sk;
                c.save(); c.clipRect(lx, ly, lx + lw, ly + lh);
                pf.setShader(new LinearGradient(sx - 60, 0, sx + 60, 0, new int[]{k(0x0000E5C8), k(0xA600E5C8), k(0x0000E5C8)}, null, Shader.TileMode.CLAMP));
                c.drawRect(sx - 60, ly, sx + 60, ly + lh, pf); pf.setShader(null);
                c.restore();
            }
        }
        float k2 = ease((e - 900) / 800f);
        if (k2 > 0) brand(c, lx, ly + lh + 26, lx + lw * k2, ly + lh + 32);
        float k3 = Math.max(0, Math.min(1, (e - 1400) / 600f));
        if (k3 > 0) text(c, "Ce que la fiche technique ne dit pas", 240, ly + lh + 80, b6, 18, alpha(ORANGE, (int) (255 * k3)), Paint.Align.CENTER, 0);
        c.restoreToCount(sl);
    }

    // ---------------------------------------------------------------- menus (dessin)

    private static final float ROW0 = 86, ROWH = 100;   // lignes de 100 px : faciles à toucher avec des gants
    static final float FOOT = 92;                            // barre de boutons du bas
    private int visRows() { return Math.max(1, (int) ((H - FOOT - 56) / ROWH)); }

    private void panelHeader(Canvas c, String title, String hint) { panelHeader(c, title, "‹  RETOUR", hint); }

    private void panelHeader(Canvas c, String title, String left, String hint) {
        c.drawColor(BG);
        if (logoNct != null) {
            float h = 24, w = logoNct.getWidth() * h / logoNct.getHeight();
            rf.set(18, 16, 18 + w, 16 + h); c.drawBitmap(logoNct, null, rf, pb);
        }
        text(c, title, 462, 37, bc7, 24, TXT, Paint.Align.RIGHT, .14f);
        pf.setColor(LINE); c.drawRect(0, 55, 480, 56, pf);
        footBtns(c, left, hint);
    }

    /** barre du bas pleine largeur : gauche = retour (TOUR), droite = action (START) */
    private void footBtns(Canvas c, String left, String right) {
        float t = H - FOOT;
        pf.setColor(BG); c.drawRect(0, t, 480, H, pf);
        pf.setColor(LINE); c.drawRect(0, t, 480, t + 1, pf);
        if (left != null) {
            float r = right != null ? 240 : 480;
            footLabel(c, left, r / 2, t + FOOT / 2 + 9, k(0xFFB5C2CF), "TOUR");
            if (right != null) { pf.setColor(LINE); c.drawRect(239, t, 240, H, pf); }
        }
        if (right != null) {
            float l = left != null ? 240 : 0;
            pf.setColor(ACT); c.drawRect(l, t + 1, 480, H, pf);
            footLabel(c, right, (l + 480) / 2, t + FOOT / 2 + 9, ACT_INK, "START");
        }
    }

    private void footLabel(Canvas c, String t, float cx, float y, int col, String hint) {
        float sz = fit(t, bc8, 26, 190, 18);
        pt.setTypeface(bc8); pt.setTextSize(sz); pt.setLetterSpacing(.08f); float w1 = pt.measureText(t);
        pt.setTypeface(b7); pt.setTextSize(10); pt.setLetterSpacing(.15f); float w2 = pt.measureText(hint) + 10;
        float x0 = cx - (w1 + w2) / 2;
        text(c, t, x0, y, bc8, sz, col, Paint.Align.LEFT, .08f);
        text(c, hint, x0 + w1 + 10, y - 2, b7, 10, alpha(col, 140), Paint.Align.LEFT, .15f);
    }

    private void drawGlowStatic(Canvas c) {
        if (true) return;   // plus de halo coloré (style sobre)
        pf.setShader(new RadialGradient(240, 120, 380, k(0x1A00E5C8), k(0x00000000), Shader.TileMode.CLAMP));
        c.drawRect(0, 0, 480, H, pf); pf.setShader(null);
    }

    /** ligne de liste pleine largeur (100 px) : titre, ou petit titre + grande valeur ; valeur à droite en texte coloré */
    private void row(Canvas c, int i, boolean on, String l1, String l2, String chip, int chipCol) {
        float t = ROW0 + i * ROWH - 30, b = t + ROWH;
        if (on) { pf.setColor(SELBG); c.drawRect(0, t, 480, b, pf); pf.setColor(ACT); c.drawRect(0, t, 8, b, pf); }
        pf.setColor(LINE); c.drawRect(0, b - 1, 480, b, pf);
        float cw = 0;
        if (chip != null) {
            if (chip.equals("›")) { text(c, "›", 456, (t + b) / 2 + 14, bc7, 42, chipCol, Paint.Align.RIGHT, 0); cw = 30; }
            else {
                float sz = fit(chip, bc7, 24, 170, 16);
                pt.setTypeface(bc7); pt.setTextSize(sz); pt.setLetterSpacing(.04f); cw = pt.measureText(chip);
                text(c, chip, 456, (t + b) / 2 + 9, bc7, sz, chipCol, Paint.Align.RIGHT, .04f);
            }
        }
        float maxW = 456 - 26 - cw - 18;
        if (l2 == null) {
            if (!l1.isEmpty()) text(c, l1, 26, (t + b) / 2 + 12, bc8, fit(l1, bc8, 32, maxW, 20), TXT, Paint.Align.LEFT, .02f);
        } else {
            text(c, trunc(l1, 44), 26, t + 34, b7, 13, on ? TXT : MUTE, Paint.Align.LEFT, .1f);
            text(c, l2, 26, t + 70, bc8, fit(l2, bc8, 28, maxW, 18), TXT, Paint.Align.LEFT, .02f);
        }
    }

    // ---------------------------------------------------------------- accueil

    private static final String[] DAYS = {"D", "L", "M", "M", "J", "V", "S"};

    // ================================================================= accueil intelligent

    /** une sortie possible depuis ici */
    static class Sug {
        String name; double dist, gain, startKm, score = 50, h1, h2; boolean rev, night;
        double[] la, lo; java.io.File file; StravaSync.R sr; long eta;
    }

    private final java.util.List<Sug> sugs = new java.util.ArrayList<>();
    private int sugIdx = 0; private long sugBuilt; private String nearestTxt = "";
    static final double SUG_RADIUS_KM = 10;

    public boolean demoFar;
    private double[] myPos() {
        if (demoFar) return new double[]{45.90, 6.12};
        if (s.sGps && !Double.isNaN(s.lat)) return new double[]{s.lat, s.lon};
        return new double[]{49.096, 0.416};
    }

    /** lance la lecture en arrière-plan des parcours du compteur pas encore analysés */
    private boolean parsing;
    private void ensureLines() {
        if (parsing) return;
        final java.util.List<java.io.File> fs = host.routeFiles();
        boolean need = false;
        for (java.io.File f : fs) if (!rLine.containsKey(f.getAbsolutePath() + f.lastModified())) need = true;
        if (!need) return;
        parsing = true;
        new Thread(() -> {
            for (java.io.File f : fs) {
                String key = f.getAbsolutePath() + f.lastModified();
                if (rLine.containsKey(key)) continue;
                try {
                    Route r = Route.load(f);
                    rLine.put(key, simplify(r));
                    rDesc.put(key, String.format(Locale.FRANCE, "%.1f km · D+ %d m · %d montée%s", r.length / 1000, Math.round(r.gain), r.climbs.size(), r.climbs.size() > 1 ? "s" : "") + "|" + r.name);
                } catch (Throwable ignored) {}
            }
            parsing = false; sugBuilt = 0; postInvalidate();
        }).start();
    }

    /** construit la liste des sorties conseillées : départ à moins de 10 km, classées selon le vent (sens normal ou inverse) */
    private void buildSugs() {
        sugBuilt = now();
        ensureLines();
        java.util.List<Sug> all = new java.util.ArrayList<>();
        java.util.HashSet<String> stravaIds = new java.util.HashSet<>();
        for (java.io.File f : host.routeFiles()) {
            double[][] ln = rLine.get(f.getAbsolutePath() + f.lastModified());
            if (ln == null || ln[0].length < 2) continue;
            Sug g = new Sug(); g.file = f; g.la = ln[0]; g.lo = ln[1]; g.dist = ln[2][0]; g.gain = ln[2][1];
            String d = rDesc.get(f.getAbsolutePath() + f.lastModified());
            g.name = d != null && d.contains("|") ? d.substring(d.indexOf('|') + 1) : f.getName().replaceAll("(?i)\\.gpx$", "");
            if (f.getName().startsWith("strava-")) stravaIds.add(f.getName().substring(7).replace(".gpx", ""));
            all.add(g);
        }
        StravaSync st = host.strava();
        synchronized (st.routes) {
            for (StravaSync.R r : st.routes) {
                if (r.line == null || r.line[0].length < 2 || stravaIds.contains(r.id) || r.type == 2) continue;
                Sug g = new Sug(); g.sr = r; g.la = r.line[0]; g.lo = r.line[1]; g.dist = r.dist; g.gain = r.gain; g.name = r.name;
                all.add(g);
            }
        }
        double[] me = myPos();
        float[] w = host.wind();
        long set = Coach.sunset(me[0], me[1], now());
        sugs.clear();
        double nearest = 1e9; String nearestName = null;
        for (Sug g : all) {
            int n = g.la.length;
            double dS = Wind.distKm(me[0], me[1], g.la[0], g.lo[0]), dE = Wind.distKm(me[0], me[1], g.la[n - 1], g.lo[n - 1]);
            double dmin = Math.min(dS, dE);
            if (dmin < nearest) { nearest = dmin; nearestName = g.name; }
            if (dmin > SUG_RADIUS_KM) continue;
            double[] fw = w != null ? Route.windFit(g.la, g.lo, n, w[0], w[1]) : new double[]{50, 0, 0};
            double[] rv = new double[]{50, 0, 0};
            if (w != null) {
                double[] la2 = new double[n], lo2 = new double[n];
                for (int i = 0; i < n; i++) { la2[i] = g.la[n - 1 - i]; lo2[i] = g.lo[n - 1 - i]; }
                rv = Route.windFit(la2, lo2, n, w[0], w[1]);
            }
            // sens inverse si nettement meilleur, ou si l'on est plus près de l'arrivée que du départ
            boolean useRev = (rv[0] > fw[0] + 8 && dE < SUG_RADIUS_KM) || (dS > SUG_RADIUS_KM && dE <= SUG_RADIUS_KM);
            double[] use = useRev ? rv : fw;
            g.rev = useRev; g.score = use[0]; g.h1 = use[1]; g.h2 = use[2];
            g.startKm = useRev ? dE : dS;
            g.eta = now() + estDur(g.dist, g.gain) * 1000;
            g.night = set > 0 && g.eta > set - 10 * 60000L;
            sugs.add(g);
        }
        // meilleurs d'abord ; sans vent : les plus proches d'abord
        final boolean windy = w != null && w[1] >= 8;
        java.util.Collections.sort(sugs, (a, b) -> windy ? Double.compare(b.score - b.startKm, a.score - a.startKm) : Double.compare(a.startKm, b.startKm));
        while (sugs.size() > 8) sugs.remove(sugs.size() - 1);
        if (sugIdx >= sugs.size()) sugIdx = 0;
        nearestTxt = nearestName != null && sugs.isEmpty() ? "Le plus proche : " + trunc(nearestName, 26) + ", départ à " + Math.round(nearest) + " km." : "";
    }

    /** ROULER avec la sortie conseillée affichée */
    private void rideSug() {
        if (!state.equals("idle")) { mode = M_DASH; showPageNow(0); return; }
        if (sugs.isEmpty()) { rideFree(); return; }
        final Sug g = sugs.get(Math.min(sugIdx, sugs.size() - 1));
        if (g.file != null) { startWith(g.file, g.rev); return; }
        toast("TÉLÉCHARGEMENT DU PARCOURS…", CYAN);
        host.strava().download(g.sr, f -> {
            if (f == null) { toast("PAS DE RÉSEAU : PARCOURS INDISPONIBLE", ORANGE); invalidate(); return; }
            startWith(f, g.rev);
        });
    }

    private void startWith(java.io.File f, boolean rev) {
        String err = host.loadRoute(f, rev);
        if (err != null) { toast("FICHIER ILLISIBLE", ORANGE); return; }
        go();
    }

    private void rideFree() { if (state.equals("idle")) host.clearRoute(); go(); }

    private void go() {
        if (state.equals("idle") && coach.on("brief") && host.alertPrefs().getBoolean("on_brief", false)) { openBrief(); return; }
        mode = M_DASH; showPageNow(Opts.startPage()); if (state.equals("idle")) host.startStop();
        invalidate();
    }

    // homeSel : 0 = carte de la sortie (ROULER), 1 = LIBRE / PARCOURS, 2 = PARCOURS / HISTORIQUE, 3 = HISTORIQUE / RÉGLAGES… (4 tuiles)
    private void homeOk(int i) {
        switch (i) {
            case 0: rideSug(); break;
            case 1: if (!simpleTiles()) rideFree(); else openRoutes(M_HOME); break;
            case 2: if (!simpleTiles()) openRoutes(M_HOME); else { backMode = M_HOME; sensFromHome = true; openMode(M_SENS); } break;
            case 3: mode = M_HIST; histSel = 0; rides = host.rides(); break;
            case 5: openBack(M_HOME); break;
            default: openMenu();
        }
        invalidate();
    }

    private boolean simpleTiles() { return sugs.isEmpty() || !state.equals("idle"); }

    private void homeButton(String b) {
        if (b.equals("lap")) homeSel = homeSel == 0 ? 5 : homeSel == 5 ? 1 : (homeSel + 1) % 5;
        else if (b.equals("next")) { if (homeSel == 0 && sugs.size() > 1) sugIdx = (sugIdx + 1) % sugs.size(); else if (homeSel > 0 && homeSel < 5) homeSel = homeSel % 4 + 1; }
        else if (b.equals("prev")) { if (homeSel == 0 && sugs.size() > 1) sugIdx = (sugIdx + sugs.size() - 1) % sugs.size(); else if (homeSel > 0 && homeSel < 5) homeSel = (homeSel + 2) % 4 + 1; }
        else if (b.equals("startstop")) homeOk(homeSel);
        invalidate();
    }

    private float hCardT, hCardB, hNavY, hGoT, hTilesT, hTileH;
    static final float HGO_R = 334;

    private void homeTap(float x, float y) {
        if (y < 56) return;
        if (y >= 64 && y <= 222) { openMeteo(); return; }
        if (y >= hGoT && y <= hCardB - 12) { if (x > HGO_R + 4) { homeSel = 5; homeOk(5); } else { homeSel = 0; homeOk(0); } return; }
        if (sugs.size() > 1 && y >= hNavY && y <= hNavY + 56) {
            if (x < 90) { sugIdx = (sugIdx + sugs.size() - 1) % sugs.size(); homeSel = 0; invalidate(); return; }
            if (x > 390) { sugIdx = (sugIdx + 1) % sugs.size(); homeSel = 0; invalidate(); return; }
        }
        if (y >= hCardT && y < hNavY && !sugs.isEmpty() && state.equals("idle")) {   // appui sur la sortie : sa fiche
            Sug g = sugs.get(sugIdx);
            if (g.file != null) { rBack = M_HOME; openInfo(g.file, M_HOME); }
            return;
        }
        if (y >= hTilesT) {
            int col = x < 240 ? 0 : 1, rowi = (int) Math.min(1, (y - hTilesT) / (hTileH + 8));
            homeSel = 1 + rowi * 2 + col; homeOk(homeSel);
        }
    }

    private String menuDesc(int i) {
        switch (i) {
            case 0: { int nb = (s.sPwr ? 1 : 0) + (s.sHr ? 1 : 0) + (s.sCsc ? 1 : 0) + (s.sRadar ? 1 : 0); return nb == 0 ? "aucun connecté" : nb + " connecté" + (nb > 1 ? "s" : ""); }
            case 1: return "FTP " + m.ftp + " W · " + f1(m.weight) + " kg · CdA " + String.format(Locale.FRANCE, "%.2f", m.cda);
            case 2: { Route r = host.route(); return r != null ? trunc(r.name, 36) : "aucun parcours chargé"; }
            case 3: return (host.autoPause() ? "pause auto sous " + Opts.apSpeedTxt().toLowerCase(Locale.FRANCE) : "pause auto désactivée")
                    + (Opts.autoLap() > 0 ? " · tour auto " + Opts.LAP_T[Opts.autoLap()].toLowerCase(Locale.FRANCE) : "");
            case 4: return "son : " + new String[]{"aucun", "critiques seulement", "toutes"}[coach.sound()];
            case 5: return (LIGHT ? "clair" : "sombre") + " · carte " + (MapHolder.standardStyle ? "standard" : "NCT");
            default: return "connexions, boutons, quitter · v" + version;
        }
    }

    /** boussole du vent : flèche dans le sens où il souffle */
    private void windRose(Canvas c, float cx, float cy, float R, float[] w) {
        ps.setColor(LINE); ps.setStrokeWidth(12); c.drawCircle(cx, cy, R, ps);
        String[] cd = {"N", "E", "S", "O"};
        for (int i = 0; i < 4; i++) {
            double a = Math.toRadians(i * 90);
            text(c, cd[i], cx + (float) Math.sin(a) * (R - 22), cy - (float) Math.cos(a) * (R - 22) + 6, bc8, 15, i == 0 ? ORANGE : DIM, Paint.Align.CENTER, 0);
        }
        if (w == null) { text(c, "?", cx, cy + 14, bc8, 40, DIM, Paint.Align.CENTER, 0); return; }
        c.save(); c.rotate(w[0] + 180, cx, cy);
        pf.setColor(ACT);
        path.reset(); path.moveTo(cx, cy - R + 14); path.lineTo(cx + 18, cy - R + 48); path.lineTo(cx, cy - R + 40); path.lineTo(cx - 18, cy - R + 48); path.close();
        c.drawPath(path, pf);
        rf.set(cx - 4, cy - R + 40, cx + 4, cy + R - 22); c.drawRoundRect(rf, 3, 3, pf);
        c.restore();
    }

    /** forme d'un tracé (nord en haut) dans un cadre, départ en blanc */
    private void sugShape(Canvas c, double[] la, double[] lo, boolean rev, float l, float t, float r, float b) {
        int n = la.length; if (n < 2) return;
        double mnA = 90, mxA = -90, mnO = 180, mxO = -180;
        for (int i = 0; i < n; i++) { mnA = Math.min(mnA, la[i]); mxA = Math.max(mxA, la[i]); mnO = Math.min(mnO, lo[i]); mxO = Math.max(mxO, lo[i]); }
        double cl = Math.cos(Math.toRadians((mnA + mxA) / 2)), wM = (mxO - mnO) * cl, hM = mxA - mnA;
        double kk = Math.min((r - l) / Math.max(1e-9, wM), (b - t) / Math.max(1e-9, hM));
        float ox = (float) (l + ((r - l) - wM * kk) / 2), oy = (float) (t + ((b - t) - hM * kk) / 2);
        path.reset();
        for (int i = 0; i < n; i++) {
            float x = (float) (ox + (lo[i] - mnO) * cl * kk), y = (float) (oy + (mxA - la[i]) * kk);
            if (i == 0) path.moveTo(x, y); else path.lineTo(x, y);
        }
        ps.setColor(ORANGE); ps.setStrokeWidth(4.5f); ps.setStrokeJoin(Paint.Join.ROUND); ps.setStrokeCap(Paint.Cap.ROUND);
        c.drawPath(path, ps);
        ps.setStrokeJoin(Paint.Join.MITER); ps.setStrokeCap(Paint.Cap.BUTT);
        int si = rev ? n - 1 : 0;
        pf.setColor(ACT); c.drawCircle((float) (ox + (lo[si] - mnO) * cl * kk), (float) (oy + (mxA - la[si]) * kk), 7, pf);
    }

    private void card(Canvas c, float t, float b, boolean on) {
        pf.setColor(TILE); rf.set(12, t, 468, b); c.drawRoundRect(rf, 8, 8, pf);
        ps.setColor(on ? ACT : LINE); ps.setStrokeWidth(on ? 3 : 1.5f); c.drawRoundRect(rf, 8, 8, ps);
    }

    private void drawHome(Canvas c, long n) {
        c.drawColor(BG);
        if (n - sugBuilt > 60000 || sugBuilt == 0) buildSugs();
        // en-tête : logo, capteurs, heure, batterie
        if (logoNct != null) { float h = 24, w = logoNct.getWidth() * h / logoNct.getHeight(); rf.set(18, 16, 18 + w, 16 + h); c.drawBitmap(logoNct, null, rf, pb); }
        java.util.Calendar cal = java.util.Calendar.getInstance();
        String hb = String.format(Locale.US, "%d:%02d", cal.get(java.util.Calendar.HOUR_OF_DAY), cal.get(java.util.Calendar.MINUTE)) + (s.bat >= 0 ? " · " + s.bat + " %" : "");
        text(c, hb, 462, 37, bc6, 22, k(0xFFB5C2CF), Paint.Align.RIGHT, 0);
        pt.setTypeface(bc6); pt.setTextSize(22); float hw = pt.measureText(hb);
        boolean blink = (n / 500) % 2 == 0; int off = blink ? k(0xFF3A4858) : k(0x553A4858);
        float ix = 462 - hw - 30;
        icon(c, icPin, ix, 18, s.sGps ? CYAN : off); icon(c, icHeart, ix - 26, 18, s.sHr ? HRC : off); icon(c, icBolt, ix - 52, 18, s.sPwr ? CYAN : off);

        // ---- carte météo / vent
        float[] w = host.wind();
        double[] me = myPos();
        float t = 64, b = 222;
        card(c, t, b, false);
        windRose(c, 92, (t + b) / 2, 62, w);
        float tx = 174, tw = 468 - 14 - tx;
        Wind fc = host.forecast();
        if (w != null) {
            String kk = "VENT " + (Coach.card8(w[0]).startsWith("O") || Coach.card8(w[0]).startsWith("E") ? "D'" : "DE ") + Coach.card8(w[0]) + " · " + Math.round(w[1]) + " KM/H";
            text(c, kk, tx, t + 32, b7, fit(kk, b7, 13, tw, 10), MUTE, Paint.Align.LEFT, .12f);
            int[] rain = fc != null ? fc.rainAhead(180, 50) : new int[]{-1, 0};
            String sky = rain[0] < 0 ? "sec" : rain[0] <= 15 ? "pluie" : "pluie " + Coach.clockH(now() + rain[0] * 60000L);
            double fl = feels(w);
            String big = (Double.isNaN(fl) ? "" : Math.round(fl) + " °C · ") + sky;
            text(c, big, tx, t + 72, bc8, fit(big, bc8, 42, tw, 28), rain[0] >= 0 && rain[0] <= 15 ? AMBER : TXT, Paint.Align.LEFT, 0);
            String l1 = (Float.isNaN(w[4]) ? "" : "ressenti · air " + Math.round(w[4]) + " °C · ") + "rafales " + Math.round(w[2]);
            if (fc != null) for (int hh = 1; hh <= 4; hh++) { double[] f = fc.at(now() + hh * 3600000L); if (f != null && f[1] - w[1] >= 6) { l1 += " · il forcit vers " + Coach.clockH(now() + hh * 3600000L); break; } }
            text(c, l1, tx, t + 96, b6, fit(l1, b6, 15, tw, 11), k(0xFFB5C2CF), Paint.Align.LEFT, 0);
            String l2 = w[1] >= 8 ? "pars vers le " + Coach.card8(w[0]).toLowerCase(Locale.FRANCE) + " : retour dos" : "vent faible : sans importance";
            text(c, l2, tx, t + 118, b6, fit(l2, b6, 15, tw, 12), TXT, Paint.Align.LEFT, 0);
        } else {
            text(c, "MÉTÉO INDISPONIBLE", tx, t + 32, b7, 13, MUTE, Paint.Align.LEFT, .12f);
            text(c, "pas de prévision", tx, t + 74, bc8, 34, TXT, Paint.Align.LEFT, 0);
            text(c, "connecte le wifi une fois", tx, t + 102, b6, 15, k(0xFFB5C2CF), Paint.Align.LEFT, 0);
        }
        long set = Coach.sunset(me[0], me[1], now());
        if (set > 0) {
            long left = (set - now()) / 60000;
            String nt = left <= 0 ? "IL FAIT NUIT" : left < 180 ? "NUIT DANS " + Coach.hm(left * 60).toUpperCase(Locale.FRANCE) : "NUIT À " + Coach.clock(set);
            text(c, nt, tx, t + 146, bc7, 20, left < 180 ? ORANGE : MUTE, Paint.Align.LEFT, .04f);
        }

        // ---- carte de la sortie
        float tilesH = H >= 790 ? 92 : 84;
        hTileH = tilesH;
        t = 230; b = H - 12 - 2 * tilesH - 16;
        hCardT = t; hCardB = b;
        card(c, t, b, homeSel == 0);
        hGoT = b - 12 - 76;
        hNavY = hGoT - 8 - 56;
        boolean riding = !state.equals("idle");
        long bb0 = Opts.backBy();
        String goTxt, goSub1, goSub2;
        if (riding) {
            text(c, "SORTIE EN COURS", 28, t + 30, b7, 13, MUTE, Paint.Align.LEFT, .14f);
            text(c, hms(s.elapsed), 28, t + 86, bc8, 54, TXT, Paint.Align.LEFT, 0);
            Route rr = host.route();
            text(c, String.format(Locale.FRANCE, "%.1f km", m.dist / 1000) + (rr != null ? " · reste " + String.format(Locale.FRANCE, "%.1f km", rr.remaining() / 1000) : ""), 28, t + 116, b6, 16, k(0xFFB5C2CF), Paint.Align.LEFT, 0);
            goTxt = "REPRENDRE"; goSub1 = "RETOUR AUX DONNÉES"; goSub2 = "START";
        } else if (!sugs.isEmpty()) {
            Sug g = sugs.get(sugIdx);
            text(c, "SORTIE CONSEILLÉE · " + (sugIdx + 1) + " / " + sugs.size(), 28, t + 30, b7, 13, MUTE, Paint.Align.LEFT, .14f);
            boolean windy = w != null && w[1] >= 8;
            if (windy) {
                text(c, String.valueOf(Math.round(g.score)), 452, t + 62, bc8, 56, g.night ? DIM : scoreCol(g.score), Paint.Align.RIGHT, 0);
                text(c, "NOTE VENT", 452, t + 80, b7, 11, MUTE, Paint.Align.RIGHT, .12f);
            }
            String nm = trunc(g.name, 30).toUpperCase(Locale.FRANCE);
            float nw = windy ? 330 : 420;
            float nsz = fit(nm, bc8, 34, nw - (g.rev ? 96 : 0), 22);
            text(c, nm, 28, t + 70, bc8, nsz, TXT, Paint.Align.LEFT, 0);
            if (g.rev) { pt.setTypeface(bc8); pt.setTextSize(nsz); float x2 = 28 + pt.measureText(nm) + 10; text(c, "À L'ENVERS", x2, t + 70, bc7, 18, MUTE, Paint.Align.LEFT, .04f); }
            String d1 = String.format(Locale.FRANCE, "%.1f km · D+ %d m · départ à %s", g.dist / 1000, Math.round(g.gain), g.startKm < 1 ? Math.max(100, Math.round(g.startKm * 10) * 100) + " m" : String.format(Locale.FRANCE, "%.1f km", g.startKm));
            text(c, d1, 28, t + 96, b6, fit(d1, b6, 15, nw, 12), k(0xFFB5C2CF), Paint.Align.LEFT, 0);
            boolean late = bb0 > 0 && g.eta > bb0;
            String d2 = (windy ? Route.windWords(g.h1, g.h2) + " · " : "") + "rentrée " + Coach.clock(g.eta) + (late ? " ⚠ après " + Coach.clock(bb0) : g.night ? " ⚠ après la nuit" : "");
            text(c, d2, 28, t + 118, b6, fit(d2, b6, 15, 420, 12), g.night || late ? ORANGE : k(0xFFB5C2CF), Paint.Align.LEFT, 0);
            float st = t + 128, sb = hNavY - 6;
            if (sb - st > 30) sugShape(c, g.la, g.lo, g.rev, 60, st, 420, sb);
            if (sugs.size() > 1) {
                for (int side = 0; side < 2; side++) {
                    float l = side == 0 ? 24 : 392;
                    ps.setColor(k(0xFF2B3440)); ps.setStrokeWidth(1.5f); rf.set(l, hNavY, l + 64, hNavY + 56); c.drawRoundRect(rf, 8, 8, ps);
                    text(c, side == 0 ? "‹" : "›", l + 32, hNavY + 41, bc8, 40, TXT, Paint.Align.CENTER, 0);
                }
                int nd = Math.min(8, sugs.size()); float dx = 240 - (nd - 1) * 9;
                for (int i = 0; i < nd; i++) { pf.setColor(i == sugIdx ? ACT : DIM); c.drawCircle(dx + i * 18, hNavY + 28, 4.5f, pf); }
            }
            goTxt = "ROULER"; goSub1 = "AVEC CE PARCOURS"; goSub2 = "START";
        } else {
            text(c, "AUCUN DE TES PARCOURS NE PART D'ICI", 28, t + 30, b7, 13, MUTE, Paint.Align.LEFT, .1f);
            text(c, "ROULE LIBRE :", 28, t + 72, bc8, 30, TXT, Paint.Align.LEFT, 0);
            String dir = w != null && w[1] >= 8 ? "PARS VERS L" + (Coach.card8(w[0]).startsWith("O") || Coach.card8(w[0]).startsWith("E") ? "'" : "E ") + Coach.card8(w[0]) : "OÙ TU VEUX";
            text(c, dir, 28, t + 108, bc8, fit(dir, bc8, 34, 420, 22), ACT, Paint.Align.LEFT, 0);
            text(c, w != null && w[1] >= 8 ? "tu auras le vent dans le dos pour rentrer." : "le vent est faible aujourd'hui.", 28, t + 134, b6, 15, k(0xFFB5C2CF), Paint.Align.LEFT, 0);
            if (!nearestTxt.isEmpty()) text(c, nearestTxt, 28, t + 156, b6, fit(nearestTxt, b6, 15, 420, 11), MUTE, Paint.Align.LEFT, 0);
            goTxt = "ROULER"; goSub1 = "SORTIE LIBRE"; goSub2 = "START";
        }
        // bouton principal
        pf.setColor(ACT); rf.set(24, hGoT, HGO_R, hGoT + 76); c.drawRoundRect(rf, 8, 8, pf);
        text(c, goTxt, 44, hGoT + 56, bc8, 46, ACT_INK, Paint.Align.LEFT, .02f);
        text(c, goSub1, HGO_R - 18, hGoT + 34, b7, 13, alpha(ACT_INK, 160), Paint.Align.RIGHT, .1f);
        text(c, goSub2, HGO_R - 18, hGoT + 54, b7, 13, alpha(ACT_INK, 160), Paint.Align.RIGHT, .1f);
        // pastille « rentrer à »
        long bb = Opts.backBy();
        pf.setColor(TILE); rf.set(HGO_R + 8, hGoT, 456, hGoT + 76); c.drawRoundRect(rf, 8, 8, pf);
        ps.setColor(homeSel == 5 ? ACT : bb > 0 ? CYAN : LINE); ps.setStrokeWidth(homeSel == 5 ? 3 : 1.5f); c.drawRoundRect(rf, 8, 8, ps);
        float bcx = (HGO_R + 8 + 456) / 2f;
        text(c, "RENTRER À", bcx, hGoT + 26, b7, 11, MUTE, Paint.Align.CENTER, .12f);
        text(c, bb > 0 ? Coach.clock(bb) : "—", bcx, hGoT + 62, bc8, bb > 0 ? 32 : 30, bb > 0 ? CYAN : DIM, Paint.Align.CENTER, 0);

        // ---- tuiles
        hTilesT = b + 8;
        String[][] tl = simpleTiles()
                ? new String[][]{{sugs.isEmpty() ? host.routeFiles().size() + " SUR LE COMPTEUR" : "", "PARCOURS"}, {menuDesc(0).toUpperCase(Locale.FRANCE), "CAPTEURS"}, {weekTxt(), "HISTORIQUE"}, {"", "RÉGLAGES"}}
                : new String[][]{{"SANS PARCOURS", "LIBRE"}, {host.routeFiles().size() + " SUR LE COMPTEUR", "PARCOURS"}, {weekTxt(), "HISTORIQUE"}, {"", "RÉGLAGES"}};
        for (int i = 0; i < 4; i++) {
            float x = 12 + (i % 2) * 232, y = hTilesT + (i / 2) * (tilesH + 8);
            boolean on = homeSel == i + 1;
            pf.setColor(TILE); rf.set(x, y, x + 224, y + tilesH); c.drawRoundRect(rf, 8, 8, pf);
            ps.setColor(on ? ACT : LINE); ps.setStrokeWidth(on ? 3 : 1.5f); c.drawRoundRect(rf, 8, 8, ps);
            text(c, tl[i][0], x + 16, y + 26, b7, 12, MUTE, Paint.Align.LEFT, .08f);
            text(c, tl[i][1], x + 16, y + tilesH - 16, bc8, fit(tl[i][1], bc8, 28, 196, 18), TXT, Paint.Align.LEFT, .02f);
        }
    }

    private String weekTxt() {
        double km = 0, tss = 0; long now7 = now();
        for (org.json.JSONObject r : rides) if (now7 - r.optLong("t") < 7 * 86400000L) { km += r.optDouble("dist") / 1000; tss += r.optDouble("tss"); }
        return km > 0 ? Math.round(km) + " KM · TSS " + Math.round(tss) : "CETTE SEMAINE : 0 KM";
    }

    private void drawHistory(Canvas c, long n) {
        StravaSync hst = host.strava();
        panelHeader(c, "HISTORIQUE", hst.connected() ? "STRAVA  ↑" : null);
        if (!hst.upStatus.isEmpty()) text(c, trunc("Strava · " + hst.upStatus, 60), 240, H - FOOT - 8, b6, 12, hst.upStatus.contains("✓") ? CYAN : AMBER, Paint.Align.CENTER, 0);
        if (rides.isEmpty()) {
            text(c, "Aucune sortie enregistrée pour l'instant.", 240, H / 2, b6, 17, MUTE, Paint.Align.CENTER, 0);
            return;
        }
        int max = Math.max(1, (int) ((H - FOOT - 8 - (ROW0 - 30)) / ROWH));
        int start = Math.max(0, Math.min(histSel - max + 1, rides.size() - max));
        java.text.SimpleDateFormat df = new java.text.SimpleDateFormat("EEE d MMM · HH:mm", Locale.FRANCE);
        for (int i = start; i < Math.min(rides.size(), start + max); i++) {
            org.json.JSONObject r = rides.get(i);
            String l1 = df.format(new java.util.Date(r.optLong("t"))).toUpperCase(Locale.FRANCE);
            String l2 = String.format(Locale.US, "%.1f km  ·  %s  ·  %.0f W NP", r.optDouble("dist") / 1000, ms(r.optLong("dur")), r.optDouble("np"));
            String fl = r.optString("file", "");
            boolean sent = !fl.isEmpty() && host.strava().sent(fl);
            row(c, i - start, i == histSel, l1, l2, sent ? "STRAVA ✓" : "TSS " + Math.round(r.optDouble("tss")), sent ? ORANGE : CYAN);
        }
    }

    private void drawMenus(Canvas c, long n) {
        if (mode == M_HOME) { drawHome(c, n); return; }
        if (mode == M_BRIEF) { drawBrief(c); return; }
        if (mode == M_ROUTES) { drawRoutes(c); return; }
        if (mode == M_STRAVA) { drawStrava(c); return; }
        if (mode == M_RINFO) { drawInfo(c); return; }
        if (mode == M_METEO) { drawMeteo(c); return; }
        if (mode == M_BACK) { drawBack(c); return; }
        if (mode == M_HIST) { drawHistory(c, n); return; }
        if (mode == M_MENU) {
            panelHeader(c, "RÉGLAGES", "OUVRIR  ›");

            int vis = visRows(), st0 = Math.max(0, Math.min(sel - vis + 1, MENU.length - vis));
            for (int i = st0; i < Math.min(MENU.length, st0 + vis); i++) rowD(c, i - st0, i == sel, MENU[i], menuDesc(i), "›", DIM);
        } else if (mode == M_SUB) {
            String[] chk = SUB[subId];
            panelHeader(c, SUBT[subId], subChip(subId, Math.min(sel, chk.length - 1)).equals("›") ? "OUVRIR  ›" : "CHANGER");
            for (int i = 0; i < SUB[subId].length; i++) {
                String ch = subChip(subId, i);
                boolean off = ch.contains("COUP") || ch.contains("DÉSACT") || ch.equals("VEILLE ACTIVE");
                int vis = visRows(), st0 = Math.max(0, Math.min(sel - vis + 1, SUB[subId].length - vis));
                if (i < st0 || i >= st0 + vis) continue;
                String[] dd = subId == 3 ? SUBD3 : subId == 1 ? SUBD1 : subId == 4 ? SUBD4 : subId == 0 ? SUBD0 : null;
            if (dd == SUBD1) { dd = dd.clone(); dd[7] = "le compteur parle · " + host.voiceStatus(); }
                boolean no = off || ch.equals("NON") || ch.equals("AUCUN") || ch.equals("NON CONNECTÉ");
                int cc = ch.equals("›") ? DIM : no ? MUTE : ch.equals("CRITIQUES") || ch.equals("À AUTORISER") ? AMBER : CYAN;
                if (dd != null) rowD(c, i - st0, i == sel, SUB[subId][i], dd[i], ch, cc);
                else row(c, i - st0, i == sel, SUB[subId][i], null, ch, cc);
            }
        } else if (mode == M_SENS) {
            if (n - sensRefresh > 1000) { sensCache = host.sensorList(); sensRefresh = n; if (sel >= sensCache.size()) sel = Math.max(0, sensCache.size() - 1); }
            String act = null;
            if (sel < sensCache.size()) act = host.sensorStatus(sensCache.get(sel)).isEmpty() ? "AJOUTER  +" : "RETIRER  ✕";
            panelHeader(c, "CAPTEURS", act);
            String dots = new String[]{"", ".", "..", "..."}[(int) ((n / 400) % 4)];
            text(c, "Recherche en cours" + dots, 24, 84, b6, 15, MUTE, Paint.Align.LEFT, 0);
            if (sensCache.isEmpty()) {
                text(c, "Aucun capteur détecté pour l'instant.", 240, H / 2 - 20, b6, 18, TXT, Paint.Align.CENTER, 0);
                text(c, "Réveille-les : tour de manivelle,", 240, H / 2 + 14, b6, 16, MUTE, Paint.Align.CENTER, 0);
                text(c, "ceinture cardio portée et humidifiée.", 240, H / 2 + 38, b6, 16, MUTE, Paint.Align.CENTER, 0);
                text(c, "Ferme l'appli Xcadey si elle les utilise.", 240, H / 2 + 62, b6, 16, MUTE, Paint.Align.CENTER, 0);
            }
            int max = Math.max(1, (int) ((H - FOOT - 8 - (ROW0 - 30 + ROWH)) / ROWH));
            int start = Math.max(0, Math.min(sel - max + 1, sensCache.size() - max));
            for (int i = start; i < Math.min(sensCache.size(), start + max); i++) {
                Ble.Found f = sensCache.get(i);
                String st = host.sensorStatus(f);
                String tl = f.type.equals("pwr") ? "PUISSANCE" : f.type.equals("hr") ? "CARDIO" : f.type.equals("radar") ? "RADAR" : "VITESSE / CADENCE";
                boolean fresh = n - f.seen < 15000;
                String chip = st.equals("on") ? "CONNECTÉ" : st.equals("saved") ? "CONNEXION…" : fresh ? "AJOUTER" : "HORS DE PORTÉE";
                int col = st.equals("on") ? CYAN : st.equals("saved") ? AMBER : fresh ? k(0xFF5F7A94) : k(0xFF2E3B4A);
                row(c, i - start + 1, i == sel, tl + (st.isEmpty() ? "" : "  ·  ENREGISTRÉ"), f.name, chip, col);
            }
            String rd = host.radarDebug();
            if (!rd.isEmpty()) text(c, rd, 240, H - FOOT - 8, b6, 11, DIM, Paint.Align.CENTER, 0);
        } else if (mode == M_PROF) {
            panelHeader(c, "PROFIL", profEdit ? "VALIDER  ✓" : "MODIFIER  ›");
            String[] lab = {"FTP", "FC MAX", "POIDS", "CdA (AÉRO, POUR LE COÛT DU VENT)"};
            String[] val = {m.ftp + " W", m.hrMax + " bpm", String.format(Locale.US, "%.1f kg", m.weight), String.format(Locale.US, "%.2f m²", m.cda)};
            for (int i = 0; i < 4; i++) {
                boolean on = i == profSel;
                float t = ROW0 + i * 110 - 30, b = t + 100;
                pf.setColor(on ? k(0xFF13202B) : TILE); rf.set(12, t, 468, b); c.drawRoundRect(rf, 14, 14, pf);
                ps.setColor(on ? (profEdit ? ORANGE : CYAN) : LINE); ps.setStrokeWidth(on ? 2 : 1); c.drawRoundRect(rf, 14, 14, ps);
                text(c, lab[i], 30, t + 34, b7, 14, on ? CYAN : MUTE, Paint.Align.LEFT, .14f);
                text(c, val[i], 30, t + 84, bc7, 50, TXT, Paint.Align.LEFT, 0);
                if (on && profEdit) {
                    pf.setColor(ORANGE);
                    rf.set(330, t + 26, 390, t + 86); c.drawRoundRect(rf, 12, 12, pf);
                    rf.set(398, t + 26, 458, t + 86); c.drawRoundRect(rf, 12, 12, pf);
                    text(c, "−", 360, t + 70, bc8, 40, BG, Paint.Align.CENTER, 0);
                    text(c, "+", 428, t + 70, bc8, 40, BG, Paint.Align.CENTER, 0);
                }
            }
            float y = ROW0 + 4 * 110 + 4;
            text(c, "Rapport FTP / poids : " + f1(m.ftp / m.weight) + " W/kg", 240, y, b6, 18, MUTE, Paint.Align.CENTER, 0);
            text(c, "Zones de puissance et de FC recalculées automatiquement.", 240, y + 28, b6, 14, DIM, Paint.Align.CENTER, 0);
        }
    }

    private void menuTap(float x, float y) {
        if (mode == M_HOME) { homeTap(x, y); invalidate(); return; }
        if (mode == M_HIST) {
            if (y > H - FOOT && x >= 240) { if (histSel < rides.size()) histSend(histSel); }
            else if (y > H - FOOT || y < 56) mode = M_HOME;
            else {
                int max = Math.max(1, (int) ((H - FOOT - 8 - (ROW0 - 30)) / ROWH));
                int start = Math.max(0, Math.min(histSel - max + 1, rides.size() - max));
                int i = (int) Math.floor((y - (ROW0 - 30)) / ROWH) + start;
                if (i >= 0 && i < rides.size()) histSel = i;
            }
            invalidate(); return;
        }
        if (y > H - FOOT) { button(x < 240 ? "lap" : "startstop"); return; } // boutons du bas : retour / action
        if (mode == M_MENU || mode == M_SENS || mode == M_SUB) {
            int i = (int) Math.floor((y - (ROW0 - 30)) / ROWH);
            if (mode == M_MENU) { int vis = visRows(), st0 = Math.max(0, Math.min(sel - vis + 1, MENU.length - vis)); i += st0; }
            if (mode == M_SUB) { int vis = visRows(), st0 = Math.max(0, Math.min(sel - vis + 1, SUB[subId].length - vis)); i += st0; }
            if (mode == M_MENU && i >= 0 && i < MENU.length) { sel = i; menuOk(i); }
            else if (mode == M_SUB && i >= 0 && i < SUB[subId].length) { sel = i; subOk(subId, i); }
            else if (mode == M_SENS) {
                int max = Math.max(1, (int) ((H - FOOT - 8 - (ROW0 - 30 + ROWH)) / ROWH));
                int start = Math.max(0, Math.min(sel - max + 1, sensCache.size() - max));
                int k = start + i - 1;
                if (i >= 1 && k < sensCache.size()) { sel = k; host.toggleSensor(sensCache.get(k)); sensRefresh = 0; }
            }
        } else if (mode == M_PROF) {
            int i = (int) Math.floor((y - (ROW0 - 30)) / 110);
            if (i >= 0 && i < 4) {
                if (profEdit && i == profSel && x > 326) adjust(x < 394 ? -1 : 1);
                else if (profEdit && i == profSel) { profEdit = false; host.saveCfg(m.ftp, m.hrMax, m.weight); host.saveCda(m.cda); }
                else { profSel = i; profEdit = true; }
            }
        }
        invalidate();
    }

    // ================================================================= alertes intelligentes

    private float alertB = 0, alertBtnT = 9999;

    int roleCol(int r) { return r == 0 ? ORANGE : r == 1 ? AMBER : r == 2 ? CYAN : r == 3 ? k(0xFF8A9BB0) : k(0xFF9BE36A); }

    /** découpe un texte en lignes qui tiennent dans maxW */
    private java.util.List<String> wrap(String str, Typeface tf, float size, float maxW) {
        java.util.List<String> out = new java.util.ArrayList<>();
        if (str == null || str.isEmpty()) return out;
        pt.setTypeface(tf); pt.setTextSize(size); pt.setLetterSpacing(0);
        StringBuilder line = new StringBuilder();
        for (String w : str.split(" ")) {
            String t = line.length() == 0 ? w : line + " " + w;
            if (pt.measureText(t) > maxW && line.length() > 0) { out.add(line.toString()); line = new StringBuilder(w); }
            else { line.setLength(0); line.append(t); }
        }
        if (line.length() > 0) out.add(line.toString());
        return out;
    }

    /** taille de police qui fait tenir le texte sur une ligne */
    private float fit(String str, Typeface tf, float size, float maxW, float min) {
        pt.setTypeface(tf); pt.setLetterSpacing(.02f);
        while (size > min) { pt.setTextSize(size); if (pt.measureText(str) <= maxW) break; size -= 1; }
        return size;
    }

    private void alertIcon(Canvas c, String id, float cx, float cy, int fg) {
        pf.setColor(fg); ps.setColor(fg); ps.setStrokeWidth(3.2f); ps.setStrokeCap(Paint.Cap.ROUND); ps.setStrokeJoin(Paint.Join.ROUND);
        if (id.equals("night") || id.equals("dark")) {
            c.drawCircle(cx - 2, cy, 15, pf);
            int bgc = pf.getColor(); pf.setColor(curRoleCol); c.drawCircle(cx + 7, cy - 6, 13, pf); pf.setColor(bgc);
        } else if (id.equals("food")) {
            c.drawLine(cx - 8, cy - 15, cx - 8, cy + 15, ps);
            c.drawLine(cx - 13, cy - 15, cx - 13, cy - 4, ps); c.drawLine(cx - 3, cy - 15, cx - 3, cy - 4, ps);
            rf.set(cx - 13, cy - 10, cx - 3, cy - 1); c.drawArc(rf, 0, 180, false, ps);
            path.reset(); path.moveTo(cx + 9, cy + 15); path.lineTo(cx + 9, cy - 15); path.cubicTo(cx + 2, cy - 10, cx + 2, cy, cx + 9, cy + 1);
            c.drawPath(path, ps);
        } else if (id.equals("drink")) {
            path.reset(); path.moveTo(cx, cy - 16); path.cubicTo(cx + 6, cy - 6, cx + 12, cy, cx + 12, cy + 5);
            path.cubicTo(cx + 12, cy + 12, cx + 6, cy + 17, cx, cy + 17); path.cubicTo(cx - 6, cy + 17, cx - 12, cy + 12, cx - 12, cy + 5);
            path.cubicTo(cx - 12, cy, cx - 6, cy - 6, cx, cy - 16); path.close(); c.drawPath(path, pf);
        } else if (id.equals("wbal") || id.equals("fast") || id.equals("drift")) {
            c.save(); c.translate(cx - 15, cy - 16); c.scale(1.3f, 1.3f); c.drawPath(icBolt, pf); c.restore();
        } else if (id.startsWith("uturn") || id.equals("headret") || id.equals("windchg")) {
            c.drawLine(cx, cy - 14, cx, cy + 13, ps); c.drawLine(cx - 10, cy + 3, cx, cy + 13, ps); c.drawLine(cx + 10, cy + 3, cx, cy + 13, ps);
        } else if (id.equals("rain")) {
            c.drawCircle(cx - 6, cy - 3, 8, pf); c.drawCircle(cx + 5, cy - 6, 10, pf); rf.set(cx - 15, cy - 3, cx + 15, cy + 5); c.drawRoundRect(rf, 4, 4, pf);
            ps.setStrokeWidth(2.6f); for (int i = -1; i <= 1; i++) c.drawLine(cx + i * 8, cy + 9, cx + i * 8 - 3, cy + 16, ps);
        } else if (id.equals("ice")) {
            for (int i = 0; i < 3; i++) { double a = Math.PI * i / 3; float dx = (float) (15 * Math.cos(a)), dy = (float) (15 * Math.sin(a)); c.drawLine(cx - dx, cy - dy, cx + dx, cy + dy, ps); }
        } else if (id.startsWith("bat") || id.startsWith("sbat")) {
            ps.setStrokeWidth(2.6f); rf.set(cx - 15, cy - 8, cx + 11, cy + 8); c.drawRoundRect(rf, 3, 3, ps);
            rf.set(cx + 12, cy - 3, cx + 15, cy + 3); c.drawRect(rf, pf); rf.set(cx - 11, cy - 4, cx - 5, cy + 4); c.drawRect(rf, pf);
        } else if (id.startsWith("rec")) {
            path.reset();
            for (int i = 0; i < 10; i++) { double a = -Math.PI / 2 + i * Math.PI / 5; float r = i % 2 == 0 ? 16 : 7;
                float x = cx + (float) (r * Math.cos(a)), y = cy + 1 + (float) (r * Math.sin(a)); if (i == 0) path.moveTo(x, y); else path.lineTo(x, y); }
            path.close(); c.drawPath(path, pf);
        } else {
            text(c, "!", cx, cy + 13, bc8, 38, fg, Paint.Align.CENTER, 0);
        }
        ps.setStrokeCap(Paint.Cap.BUTT); ps.setStrokeJoin(Paint.Join.MITER);
    }
    private int curRoleCol;

    private void drawAlert(Canvas c, long n) {
        Coach.Alert a = coach.current();
        if (a == null) { alertB = 0; alertBtnT = 9999; return; }
        int col = roleCol(a.role); curRoleCol = col;
        float l = 10, r = 470, t = 52, tx = 102, tw = r - 16 - tx;
        float k0 = Math.min(1, (n - a.shownAt) / 220f); k0 = 1 - (1 - k0) * (1 - k0);
        // mise en page
        float titleS = fit(a.title, bc8, a.critical ? 42 : 34, tw - (a.critical && !a.ask ? 0 : 0), 24);
        java.util.List<String> tl = wrap(a.title, bc8, titleS, tw);
        if (tl.size() > 1 && titleS > 30) { titleS = Math.max(24, titleS); }
        java.util.List<String> dl = new java.util.ArrayList<>();
        dl.addAll(wrap(a.d1, b6, 16, tw)); dl.addAll(wrap(a.d2, b6, 16, tw));
        float y = t + 16 + 14;                         // kicker
        float ty = y + 8 + titleS * 0.9f;               // titre (1re ligne)
        float h = ty - t + (tl.size() - 1) * titleS * 1.0f;
        h += 8 + dl.size() * 21;
        boolean chips = !a.ask && (a.chip1 != null || a.chip2 != null);
        if (chips) h += 40;
        if (a.defBig != null) h += 62;
        if (a.gauge >= 0) h += 40;
        if (a.ask) h += 64;
        h += 16;
        float b = t + h;
        float slide = (1 - k0) * -24;
        c.save(); c.translate(0, slide);
        // ombre + carte
        pf.setColor(alpha(BG2, 200)); rf.set(l - 6, t - 6, r + 6, b + 6); c.drawRoundRect(rf, 22, 22, pf);
        pf.setShader(new RadialGradient(240, (t + b) / 2, 300, alpha(col, LIGHT ? 40 : 60), 0x00000000, Shader.TileMode.CLAMP));
        c.drawRect(0, t - 40, 480, b + 60, pf); pf.setShader(null);
        pf.setColor(TILE); rf.set(l, t, r, b); c.drawRoundRect(rf, 16, 16, pf);
        ps.setColor(col); ps.setStrokeWidth(2); rf.set(l + 1, t + 1, r - 1, b - 1); c.drawRoundRect(rf, 15, 15, ps);
        // icône
        pf.setColor(col); c.drawCircle(46, t + 48, 30, pf);
        int fg = (a.role == 0 || LIGHT) ? 0xFFFFFFFF : 0xFF06090D;
        alertIcon(c, a.id, 46, t + 48, fg);
        // textes
        text(c, a.kicker, tx, y, b7, 12, col, Paint.Align.LEFT, .2f);
        if (a.critical && !a.ask) text(c, "TOUR · OK", r - 16, y, bc7, 14, MUTE, Paint.Align.RIGHT, .1f);
        float yy = ty;
        for (String ln : tl) { text(c, ln, tx, yy, bc8, titleS, TXT, Paint.Align.LEFT, .02f); yy += titleS; }
        yy += 8 - titleS + 21;
        for (String ln : dl) { text(c, ln, tx, yy, b6, 16, k(0xFFB5C2CF), Paint.Align.LEFT, 0); yy += 21; }
        yy -= 21;
        if (chips) {
            float cx = tx; yy += 14;
            String[] cs = {a.chip1, a.chip2};
            for (int i = 0; i < 2; i++) {
                if (cs[i] == null) continue;
                pt.setTypeface(bc7); pt.setTextSize(15); pt.setLetterSpacing(.06f);
                float w = pt.measureText(cs[i]) + 22;
                pf.setColor(i == 0 ? col : k(0xFF1A2532)); rf.set(cx, yy, cx + w, yy + 28); c.drawRoundRect(rf, 14, 14, pf);
                text(c, cs[i], cx + w / 2, yy + 19, bc7, 15, i == 0 ? (a.role == 0 || LIGHT ? 0xFFFFFFFF : 0xFF06090D) : TXT, Paint.Align.CENTER, .06f);
                cx += w + 8;
            }
            yy += 28;
        }
        float bx = tx;
        if (a.defBig != null) {
            yy += 12;
            int oc = k(0xFFE85022);
            pf.setColor(alpha(oc, 36)); rf.set(bx, yy, r - 16, yy + 48); c.drawRoundRect(rf, 10, 10, pf);
            ps.setColor(alpha(oc, 130)); ps.setStrokeWidth(1); c.drawRoundRect(rf, 10, 10, ps);
            text(c, a.defBig, bx + 12, yy + 33, bc8, 24, k(0xFFFF7A2E), Paint.Align.LEFT, 0);
            pt.setTypeface(bc8); pt.setTextSize(24); float dw = pt.measureText(a.defBig) + 24;
            java.util.List<String> dd = wrap(a.defTxt, b6, 13, r - 16 - bx - dw - 10);
            float dy = yy + (dd.size() > 1 ? 21 : 29);
            for (String ln : dd) { text(c, ln, bx + dw, dy, b6, 13, LIGHT ? k(0xFF3A4654) : 0xFFE9C3B6, Paint.Align.LEFT, 0); dy += 16; }
            yy += 50;
        }
        if (a.gauge >= 0) {
            yy += 12;
            pf.setColor(k(0xFF1A2532)); rf.set(bx, yy, r - 16, yy + 10); c.drawRoundRect(rf, 5, 5, pf);
            pf.setColor(roleCol(a.gaugeRole)); rf.set(bx, yy, bx + Math.max(10, (r - 16 - bx) * a.gauge / 100f), yy + 10); c.drawRoundRect(rf, 5, 5, pf);
            text(c, a.gaugeLbl, bx, yy + 28, bc7, 13, MUTE, Paint.Align.LEFT, .06f);
            text(c, a.gaugeVal, r - 16, yy + 28, bc7, 13, a.gaugeRole == 0 ? ORANGE : TXT, Paint.Align.RIGHT, .06f);
            yy += 28;
        }
        alertBtnT = 9999;
        if (a.ask) {
            float bt = b - 16 - 48;
            alertBtnT = bt + slide;
            float mid = (bx + r - 16) / 2;
            pf.setColor(k(0xFF1A2532)); rf.set(bx, bt, mid - 5, bt + 48); c.drawRoundRect(rf, 12, 12, pf);
            ps.setColor(k(0xFF2A3746)); ps.setStrokeWidth(1.5f); c.drawRoundRect(rf, 12, 12, ps);
            text(c, "PAS ENCORE", (bx + mid - 5) / 2, bt + 31, bc8, 19, k(0xFFB5C2CF), Paint.Align.CENTER, .06f);
            text(c, "TOUR", (bx + mid - 5) / 2, bt + 44, b7, 8, MUTE, Paint.Align.CENTER, .2f);
            pf.setColor(col); rf.set(mid + 5, bt, r - 16, bt + 48); c.drawRoundRect(rf, 12, 12, pf);
            int bc = (a.role == 0 || LIGHT) ? 0xFFFFFFFF : 0xFF06090D;
            text(c, "C'EST FAIT ✓", (mid + 5 + r - 16) / 2, bt + 31, bc8, 19, bc, Paint.Align.CENTER, .06f);
            text(c, "START", (mid + 5 + r - 16) / 2, bt + 44, b7, 8, alpha(bc, 170), Paint.Align.CENTER, .2f);
        } else if (!a.critical) {
            float f = 1 - Math.min(1, (n - a.shownAt) / 9000f);
            pf.setColor(col); rf.set(l + 14, b - 5, l + 14 + (r - l - 28) * f, b - 2); c.drawRoundRect(rf, 2, 2, pf);
        }
        c.restore();
        alertB = b + slide;
    }

    // ---------------------------------------------------------------- briefing au départ

    private void openBrief() {
        brief = coach.brief(host.rides(), host.wind(), host.forecast(),
                !Double.isNaN(s.lat) ? s.lat : 49.096, !Double.isNaN(s.lon) ? s.lon : 0.416, s.bat, host.route());
        mode = M_BRIEF;
    }

    private void briefButton(String b) {
        if (b.equals("startstop")) { mode = M_DASH; showPageNow(Opts.startPage()); if (state.equals("idle")) host.startStop(); }
        else if (b.equals("lap")) { mode = M_HOME; }
    }

    private float briefItem(Canvas c, float y, int ic, int col, String k, String v, int vcol, String x, boolean line) {
        float tx = 76, tw = 464 - tx;
        pf.setColor(k(0xFF141F2B)); c.drawCircle(38, y + 22, 21, pf);
        briefIcon(c, ic, 38, y + 22, col);
        text(c, k, tx, y + 12, b7, 11, MUTE, Paint.Align.LEFT, .2f);
        float vs = fit(v, bc7, 25, tw, 18);
        text(c, v, tx, y + 38, bc7, vs, vcol, Paint.Align.LEFT, 0);
        float yy = y + 38;
        for (String ln : wrap(x, b6, 14, tw)) { yy += 18; text(c, ln, tx, yy, b6, 14, k(0xFFB5C2CF), Paint.Align.LEFT, 0); }
        yy += 14;
        if (line) hair(c, 16, yy, 464, yy);
        return yy + 12;
    }

    private void briefIcon(Canvas c, int i, float cx, float cy, int col) {
        ps.setColor(col); pf.setColor(col); ps.setStrokeWidth(2.4f); ps.setStrokeCap(Paint.Cap.ROUND);
        if (i == 0) { path.reset(); path.moveTo(cx - 10, cy + 6); path.lineTo(cx - 3, cy - 1); path.lineTo(cx + 2, cy + 3); path.lineTo(cx + 10, cy - 7); c.drawPath(path, ps); }
        else if (i == 1) { c.drawLine(cx - 10, cy - 4, cx + 5, cy - 4, ps); c.drawLine(cx - 10, cy + 4, cx + 8, cy + 4, ps); c.drawLine(cx - 6, cy - 10, cx + 2, cy - 10, ps); }
        else if (i == 2) { c.drawCircle(cx - 1, cy, 9, pf); pf.setColor(k(0xFF141F2B)); c.drawCircle(cx + 5, cy - 4, 8, pf); }
        else if (i == 4) { path.reset(); path.moveTo(cx - 9, cy + 9); path.cubicTo(cx - 9, cy - 1, cx + 4, cy + 5, cx + 3, cy - 3); path.cubicTo(cx + 2, cy - 8, cx + 9, cy - 9, cx + 9, cy - 9); c.drawPath(path, ps); }
        else { c.drawCircle(cx - 4, cy - 1, 5, pf); c.drawCircle(cx + 4, cy - 3, 6, pf); rf.set(cx - 10, cy - 1, cx + 10, cy + 4); c.drawRoundRect(rf, 2, 2, pf); c.drawLine(cx - 4, cy + 8, cx - 5, cy + 11, ps); c.drawLine(cx + 3, cy + 8, cx + 2, cy + 11, ps); }
        ps.setStrokeCap(Paint.Cap.BUTT);
    }

    private void drawBrief(Canvas c) {
        panelHeader(c, "BRIEFING", "‹  ACCUEIL", "C'EST PARTI  ›");
        Coach.Brief bf = brief;
        if (bf == null) return;
        text(c, bf.title, 16, 104, bc8, 40, TXT, Paint.Align.LEFT, 0);
        float y = 104;
        for (String ln : wrap(bf.sub, b6, 15, 448)) { y += 22; text(c, ln, 16, y, b6, 15, MUTE, Paint.Align.LEFT, 0); }
        y += 14;
        y = briefItem(c, y, 0, roleCol(bf.formeRole), "FORME", bf.formeV, bf.formeRole == 3 ? TXT : roleCol(bf.formeRole), bf.formeX, true);
        y = briefItem(c, y, 1, CYAN, "VENT", bf.ventV, TXT, bf.ventX, true);
        y = briefItem(c, y, 2, ORANGE, "LUMIÈRE", bf.lumV, TXT, bf.lumX, true);
        y = briefItem(c, y, 3, k(0xFF8A9BB0), "MÉTÉO", bf.metV, TXT, bf.metX, bf.routeV != null);
        if (bf.routeV != null) y = briefItem(c, y, 4, ORANGE, "PARCOURS", bf.routeV, TXT, bf.routeX, false);
        // conseil
        java.util.List<String> al = wrap(bf.advice, bc8, 25, 420);
        float bt = Math.min(y + 4, H - FOOT - 24 - 40 - al.size() * 28), bb = bt + 40 + al.size() * 28;
        pf.setColor(ACT); rf.set(12, bt, 468, bb); c.drawRoundRect(rf, 8, 8, pf);
        text(c, "CONSEIL DU JOUR", 30, bt + 24, b7, 12, alpha(ACT_INK, 170), Paint.Align.LEFT, .2f);
        float ay = bt + 24;
        for (String ln : al) { ay += 28; text(c, ln, 30, ay, bc8, 25, ACT_INK, Paint.Align.LEFT, 0); }
    }

    // ---------------------------------------------------------------- bilan ravito (après le résumé)

    private void afterSummary() {
        if (coach.last != null) ravito = true; else goHome();
    }

    private void drawRavito(Canvas c) {
        Coach.Summary su = coach.last;
        if (su == null) { ravito = false; return; }
        pf.setColor(BG); c.drawRect(0, 0, 480, H, pf);
        panelHeader(c, "RAVITO", null, "CONTINUER  ›");
        text(c, "Bilan carburant", 16, 104, bc8, 38, TXT, Paint.Align.LEFT, 0);
        text(c, Coach.hm(su.sec) + " · " + Math.round(su.kj) + " kJ · IF " + String.format(Locale.US, "%.2f", su.ifv), 16, 128, b6, 15, MUTE, Paint.Align.LEFT, 0);
        float y = 150;
        // glucides
        text(c, "GLUCIDES", 16, y + 14, b7, 12, MUTE, Paint.Align.LEFT, .2f);
        valUnit(c, 16, y + 62, String.valueOf(Math.round(su.foodTaken)), 46, "/ " + Math.round(su.foodDue) + " G CONSEILLÉS");
        float fr = (float) Math.min(1, su.foodTaken / Math.max(1, su.foodDue));
        gaugeBar(c, y + 76, fr, fr < 0.7 ? ORANGE : AMBER);
        // chronologie des rappels
        int nl = su.log.size();
        if (nl > 0) {
            float bw = Math.min(60, (448 - (nl - 1) * 6) / (float) nl);
            for (int i = 0; i < nl; i++) {
                int[] e = su.log.get(i);
                float x = 16 + i * (bw + 6), hh = e[2] == 1 ? 34 : 14;
                pf.setColor(e[2] == 1 ? AMBER : ORANGE); rf.set(x, y + 128 - hh, x + bw, y + 128); c.drawRoundRect(rf, 3, 3, pf);
            }
            text(c, "rappels : validés en haut, repoussés en bas", 464, y + 146, b6, 11, DIM, Paint.Align.RIGHT, 0);
        }
        float ny = y + (nl > 0 ? 170 : 110);
        for (String ln : wrap(su.note, b6, 14, 448)) { text(c, ln, 16, ny, b6, 14, k(0xFFB5C2CF), Paint.Align.LEFT, 0); ny += 19; }
        hair(c, 16, ny + 4, 464, ny + 4);
        // hydratation
        y = ny + 18;
        text(c, "HYDRATATION", 16, y + 14, b7, 12, MUTE, Paint.Align.LEFT, .2f);
        String lt = String.format(Locale.FRANCE, "%.1f", su.drinkTaken / 1000), ld = String.format(Locale.FRANCE, "%.1f", su.drinkDue / 1000);
        text(c, lt, 16, y + 62, bc7, 46, CYAN, Paint.Align.LEFT, -.01f);
        pt.setTypeface(bc7); pt.setTextSize(46); float lw = pt.measureText(lt);
        text(c, "/ " + ld + " L CONSEILLÉS", 16 + lw + 6, y + 62, bc6, 16, MUTE, Paint.Align.LEFT, .05f);
        gaugeBar(c, y + 76, (float) Math.min(1, su.drinkTaken / Math.max(1, su.drinkDue)), CYAN);
        hair(c, 16, y + 104, 464, y + 104);
        // prochaine fois
        y += 118;
        text(c, "POUR LA PROCHAINE", 16, y + 14, b7, 12, MUTE, Paint.Align.LEFT, .2f);
        float py = y + 38;
        for (String ln : wrap(su.next, b6, 16, 448)) { if (py > H - FOOT - 8) break; text(c, ln, 16, py, b6, 16, TXT, Paint.Align.LEFT, 0); py += 22; }
    }

    private void gaugeBar(Canvas c, float y, float f, int col) {
        pf.setColor(k(0xFF1A2532)); rf.set(16, y, 464, y + 10); c.drawRoundRect(rf, 5, 5, pf);
        pf.setColor(col); rf.set(16, y, 16 + Math.max(10, 448 * f), y + 10); c.drawRoundRect(rf, 5, 5, pf);
    }

    /** ligne de menu à deux niveaux : titre + description */
    /** ligne de liste : grand titre + description en dessous */
    private void rowD(Canvas c, int i, boolean on, String l1, String d, String chip, int chipCol) {
        row(c, i, on, "", null, chip, chipCol);
        float t = ROW0 + i * ROWH - 30;
        float cw = 0;
        if (chip != null && !chip.equals("›")) { pt.setTypeface(bc7); pt.setTextSize(fit(chip, bc7, 24, 170, 16)); cw = pt.measureText(chip); } else if (chip != null) cw = 30;
        float maxW = 456 - 26 - cw - 18;
        text(c, l1, 26, t + 50, bc8, fit(l1, bc8, 31, maxW, 20), TXT, Paint.Align.LEFT, .02f);
        if (d != null) text(c, trunc(d, 54), 26, t + 77, b6, 15, MUTE, Paint.Align.LEFT, 0);
    }

    // ---------------------------------------------------------------- démo (captures)
    public void demoAlert(String kind) { coach.demo(kind, m); invalidate(); }
    public void demoBrief() { mode = M_HOME; openBrief(); invalidate(); }
    public void demoRavito() { coach.demoSummary(); ravito = true; invalidate(); }
    public void demoAlertMenu() { mode = M_SUB; subId = 3; sel = 2; invalidate(); }
    public void demoSub(int id) { mode = M_SUB; subId = id; sel = 1; invalidate(); }
    public void demoBack() { openBack(M_HOME); }
    public void demoBackRide() { coach.backEta = now() + 40 * 60000L; coach.backHome = false; coach.backTurnMin = 24; invalidate(); }
    public void demoSubAt(int id, int i) { mode = M_SUB; subId = id; sel = i; invalidate(); }

    // ================================================================= parcours (navigation)

    Route navRoute() { return host.route(); }

    long eta(Route rt) {
        double v = m.spdAvg() > 8 ? m.spdAvg() : 25;
        return now() + (long) (rt.remaining() / 1000 / v * 3600000);
    }

    static String trunc(String t, int n) { return t == null ? "" : t.length() > n ? t.substring(0, n - 1) + "…" : t; }

    static String fmtDist(double d) {
        if (d < 1000) return Math.max(10, Math.round(d / 10) * 10) + " m";
        return String.format(Locale.FRANCE, "%.1f km", d / 1000);
    }

    static String dirText(double a) {
        String side = a > 0 ? "DROITE" : "GAUCHE";
        double x = Math.abs(a);
        return x < 70 ? "LÉGÈREMENT À " + side : x < 135 ? "À " + side : "ÉPINGLE À " + side;
    }

    private Route.Turn lastBeepTurn;

    private Route.Turn sayTurnFar, sayTurnNear;
    private void turnBeep() {
        Route rt = navRoute();
        if (rt == null || !rt.started || rt.offRoute || !state.equals("rec") || !coach.on("nav")) return;
        Route.Turn t = rt.nextTurn();
        if (t == null) return;
        double d = t.d - rt.along;
        if (Opts.voice() >= 2) {
            if (d < 330 && d > 180 && t != sayTurnFar) { sayTurnFar = t; host.say("Dans " + (d > 260 ? 300 : 200) + " mètres, " + turnWords(t.angle) + ".", false); }
            else if (d < 70 && d > 10 && t != sayTurnNear) { sayTurnNear = t; host.say(turnWords(t.angle).substring(0, 1).toUpperCase(Locale.FRANCE) + turnWords(t.angle).substring(1) + ".", true); }
            return;
        }
        if (coach.sound() == 0) return;
        if (d < 170 && d > 40 && t != lastBeepTurn) { lastBeepTurn = t; host.alertBeep(false); }
    }

    static String turnWords(double a) {
        String side = a > 0 ? "à droite" : "à gauche";
        double x = Math.abs(a);
        return x < 45 ? "légèrement " + side : x < 125 ? "tourne " + side : "virage en épingle " + side;
    }

    /** flèche de direction : angle 0 = tout droit, > 0 à droite ; straight = flèche simple orientée */
    private void turnArrow(Canvas c, float cx, float cy, float sz, double angle, int col, boolean straight) {
        ps.setColor(col); pf.setColor(col); ps.setStrokeWidth(sz * 0.16f); ps.setStrokeCap(Paint.Cap.ROUND); ps.setStrokeJoin(Paint.Join.ROUND);
        double a = Math.toRadians(Math.max(-165, Math.min(165, angle)));
        float dx = (float) Math.sin(a), dy = (float) -Math.cos(a);
        float ex, ey;
        path.reset();
        if (straight) {
            path.moveTo(cx - dx * sz * 0.38f, cy - dy * sz * 0.38f);
            ex = cx + dx * sz * 0.18f; ey = cy + dy * sz * 0.18f;
            path.lineTo(ex, ey);
        } else {
            float jy = cy + sz * 0.05f;
            path.moveTo(cx, cy + sz * 0.42f); path.lineTo(cx, jy);
            ex = cx + dx * sz * 0.32f; ey = jy + dy * sz * 0.32f;
            path.lineTo(ex, ey);
        }
        c.drawPath(path, ps);
        float px = -dy, py = dx, hl = sz * 0.22f;
        path.reset();
        path.moveTo(ex + dx * hl, ey + dy * hl);
        path.lineTo(ex + px * hl * 0.85f, ey + py * hl * 0.85f);
        path.lineTo(ex - px * hl * 0.85f, ey - py * hl * 0.85f);
        path.close();
        c.drawPath(path, pf);
        ps.setStrokeCap(Paint.Cap.BUTT); ps.setStrokeJoin(Paint.Join.MITER);
    }

    /** bandeau de navigation : toujours sur la carte, ailleurs à l'approche d'un virage ou hors parcours */
    private void drawNav(Canvas c, long n) {
        Route rt = navRoute();
        if (rt == null || coach.current() != null) return;
        Route.Turn tn = rt.started && !rt.offRoute ? rt.nextTurn() : null;
        double td = tn != null ? tn.d - rt.along : 1e9;
        boolean onMap = cur == P_MAP && n - pageT > 380;
        if (!onMap && !rt.offRoute && td > 300) return;
        int col = rt.offRoute || !rt.started ? ORANGE : CYAN;
        float t = 52, b = 136, l = 10, r = 470;
        pf.setColor(alpha(BG2, 200)); rf.set(l - 5, t - 5, r + 5, b + 5); c.drawRoundRect(rf, 20, 20, pf);
        pf.setColor(TILE); rf.set(l, t, r, b); c.drawRoundRect(rf, 16, 16, pf);
        ps.setColor(col); ps.setStrokeWidth(2); rf.set(l + 1, t + 1, r - 1, b - 1); c.drawRoundRect(rf, 15, 15, ps);
        pf.setColor(col); rf.set(l + 8, t + 8, l + 84, b - 8); c.drawRoundRect(rf, 12, 12, pf);
        int fg = (col == ORANGE || LIGHT) ? 0xFFFFFFFF : 0xFF06090D;
        float ax = l + 46, ay = (t + b) / 2;
        String big, sub;
        if (!rt.started || rt.offRoute) {
            turnArrow(c, ax, ay, 56, rt.rejoinBearing - s.bearing, fg, true);
            big = rt.started ? "HORS PARCOURS" : "VERS LE DÉPART";
            sub = (rt.started ? "tracé à " : "départ à ") + fmtDist(rt.off) + " · suis la flèche";
        } else if (tn != null) {
            turnArrow(c, ax, ay, 56, tn.angle, fg, false);
            big = fmtDist(td);
            sub = dirText(tn.angle);
            Route.Turn t2 = rt.turnAfter(tn);
            if (t2 != null && t2.d - tn.d < 300) sub += "  PUIS " + (t2.angle > 0 ? "DROITE" : "GAUCHE");
        } else {
            turnArrow(c, ax, ay, 56, 0, fg, false);
            big = "TOUT DROIT";
            sub = "jusqu'à l'arrivée";
        }
        float tx = l + 98;
        boolean right = rt.started && !rt.offRoute;
        float maxW = (right ? 330 : r - 14) - tx;
        text(c, big, tx, t + 50, bc8, fit(big, bc8, 42, maxW, 24), TXT, Paint.Align.LEFT, .01f);
        text(c, sub, tx, t + 74, bc7, fit(sub, bc7, 17, maxW, 12), rt.offRoute ? ORANGE : MUTE, Paint.Align.LEFT, .05f);
        if (right) {
            hair(c, 340, t + 14, 340, b - 14);
            text(c, "RESTE", r - 14, t + 26, bc6, 14, MUTE, Paint.Align.RIGHT, .08f);
            text(c, String.format(Locale.FRANCE, "%.1f", rt.remaining() / 1000), r - 14, t + 56, bc7, 30, CYAN, Paint.Align.RIGHT, 0);
            text(c, "ARR. " + Coach.clock(eta(rt)), r - 14, t + 74, bc6, 13, MUTE, Paint.Align.RIGHT, .05f);
        }
    }

    /** profil du parcours entre d0 et d1, coloré selon la pente, avec ta position */
    private void drawRouteProfile(Canvas c, Route rt, double d0, double d1, float top, float bot, Route.Climb cl) {
        d0 = Math.max(0, d0); d1 = Math.min(rt.length, d1);
        if (d1 - d0 < 100) return;
        int N = 120;
        double mn = 1e9, mx = -1e9;
        double[] e = new double[N + 1];
        for (int i = 0; i <= N; i++) { e[i] = rt.eleAt(d0 + (d1 - d0) * i / N); mn = Math.min(mn, e[i]); mx = Math.max(mx, e[i]); }
        if (mx - mn < 40) { double mid = (mx + mn) / 2; mn = mid - 20; mx = mid + 20; }
        float L = 16, R = 464, T = top + 26, B = bot - 10;
        for (int i = 0; i < N; i++) {
            float x0 = L + (R - L) * i / N, x1 = L + (R - L) * (i + 1) / N;
            float y0 = (float) (B - (e[i] - mn) / (mx - mn) * (B - T)), y1 = (float) (B - (e[i + 1] - mn) / (mx - mn) * (B - T));
            double gr = 100 * (e[i + 1] - e[i]) / ((d1 - d0) / N);
            boolean past = d0 + (d1 - d0) * (i + 0.5) / N < rt.along;
            path.reset(); path.moveTo(x0, B); path.lineTo(x0, y0); path.lineTo(x1, y1); path.lineTo(x1, B); path.close();
            pf.setColor(alpha(gcol(gr), past ? 90 : 225)); c.drawPath(path, pf);
        }
        // repères de la montée
        if (cl != null) {
            for (double dd : new double[]{cl.d0, cl.d1}) {
                if (dd < d0 || dd > d1) continue;
                float x = (float) (L + (R - L) * (dd - d0) / (d1 - d0));
                pf.setColor(alpha(TXT, 90)); c.drawRect(x - 0.75f, T - 8, x + 0.75f, B, pf);
            }
            float xs = (float) (L + (R - L) * (Math.min(d1, cl.d1) - d0) / (d1 - d0));
            text(c, "SOMMET " + Math.round(rt.eleAt(cl.d1)) + " m", Math.min(R, xs), T - 10, bc7, 14, TXT, xs > 380 ? Paint.Align.RIGHT : Paint.Align.CENTER, .05f);
        }
        if (rt.along < d0) return;
        float xp = (float) (L + (R - L) * (rt.along - d0) / (d1 - d0));
        float yp = (float) (B - (rt.eleAt(rt.along) - mn) / (mx - mn) * (B - T));
        pf.setColor(INK); c.drawCircle(xp, yp, 9, pf);
        ps.setColor(BG2); ps.setStrokeWidth(4); c.drawCircle(xp, yp, 9, ps);
    }

    // ---------------------------------------------------------------- liste des parcours
    private java.util.List<java.io.File> rFiles = new java.util.ArrayList<>();
    private int rSel = 0, rBack = M_HOME;
    private static final java.util.HashMap<String, String> rDesc = new java.util.HashMap<>();
    private static final java.util.HashMap<String, double[][]> rLine = new java.util.HashMap<>();   // tracé simplifié + {distance, D+}

    private void openRoutes(int back) {
        rBack = back; rSel = 0; mode = M_ROUTES;
        rFiles = host.routeFiles();
        Route cur0 = host.route();
        for (int i = 0; i < rFiles.size(); i++) if (cur0 != null && rFiles.get(i).getAbsolutePath().equals(cur0.path)) rSel = i + 1;
        final java.util.List<java.io.File> todo = new java.util.ArrayList<>(rFiles);
        new Thread(() -> {
            for (java.io.File f : todo) {
                String key = f.getAbsolutePath() + f.lastModified();
                if (rDesc.containsKey(key)) continue;
                String d;
                try {
                    Route r = Route.load(f);
                    d = String.format(Locale.FRANCE, "%.1f km · D+ %d m · %d montée%s", r.length / 1000, Math.round(r.gain), r.climbs.size(), r.climbs.size() > 1 ? "s" : "")
                            + "|" + r.name;
                    rLine.put(key, simplify(r));
                } catch (Throwable e) { d = "fichier illisible|" + f.getName(); }
                rDesc.put(key, d);
                postInvalidate();
            }
        }).start();
    }

    private boolean isActive(java.io.File f) { Route r = host.route(); return r != null && f.getAbsolutePath().equals(r.path); }

    /** élément i de la liste : 0 = Strava, puis les fichiers */
    private void routeToggle(int i) {
        if (i == 0) { host.stravaOpen(); return; }
        i--;
        if (i < 0 || i >= rFiles.size()) return;
        openInfo(rFiles.get(i), M_ROUTES);
    }

    private void loadAndBack(java.io.File f) {
        String err = host.loadRoute(f, false);
        if (err != null) { toast("FICHIER ILLISIBLE", ORANGE); return; }
        Route r = host.route();
        toast(String.format(Locale.FRANCE, "PARCOURS CHARGÉ · %.0f KM", r.length / 1000), CYAN);
        mode = rBack; if (rBack == M_MENU) sel = 2;
    }

    private void routesButton(String b) {
        int n = rFiles.size() + 1;
        if (b.equals("next")) rSel = (rSel + 1) % n;
        else if (b.equals("prev")) rSel = (rSel + n - 1) % n;
        else if (b.equals("lap")) { mode = rBack; if (rBack == M_MENU) sel = 2; }
        else if (b.equals("startstop")) routeToggle(rSel);
    }

    private int rMax() { return Math.max(1, (int) ((H - FOOT - 8 - (ROW0 - 30)) / ROWH)); }
    private int rStart() { return Math.max(0, Math.min(rSel - rMax() + 1, rFiles.size() + 1 - rMax())); }

    private void routesTap(float x, float y) {
        if (y > H - FOOT) { routesButton(x < 240 ? "lap" : "startstop"); return; }
        int i = (int) Math.floor((y - (ROW0 - 30)) / ROWH), k = rStart() + i;
        if (i >= 0 && k <= rFiles.size()) { rSel = k; routeToggle(k); }
    }

    private void drawRoutes(Canvas c) {
        String act = rSel == 0 ? "STRAVA  ›" : "VOIR  ›";
        panelHeader(c, "PARCOURS", act);
        StravaSync st = host.strava();
        int max = rMax(), s0 = rStart();
        for (int k = s0; k < Math.min(rFiles.size() + 1, s0 + max); k++) {
            if (k == 0) {
                String d = st.connected() ? "Mes itinéraires" + (st.athlete().isEmpty() ? "" : " · " + st.athlete()) : st.configured() ? "Autoriser l'accès (une seule fois)" : "Connecter ton compte Strava";
                rowD(c, 0 - s0, rSel == 0, "STRAVA", d, st.connected() ? "OUVRIR" : "CONNECTER", ORANGE);
                continue;
            }
            java.io.File f = rFiles.get(k - 1);
            String d = rDesc.get(f.getAbsolutePath() + f.lastModified());
            String name = d != null && d.contains("|") ? d.substring(d.indexOf('|') + 1) : f.getName().replaceAll("(?i)\\.gpx$", "");
            String desc = d != null ? d.substring(0, d.indexOf('|')) : "lecture…";
            boolean act2 = isActive(f);
            double[][] ln = rLine.get(f.getAbsolutePath() + f.lastModified());
            float[] w = host.wind();
            if (!act2 && ln != null && w != null && w[1] >= 8) {
                double[] wf = Route.windFit(ln[0], ln[1], ln[0].length, w[0], w[1]);
                rowD(c, k - s0, k == rSel, trunc(name, 24).toUpperCase(Locale.FRANCE), desc, "VENT " + Math.round(wf[0]), scoreCol(wf[0]));
            } else rowD(c, k - s0, k == rSel, trunc(name, 24).toUpperCase(Locale.FRANCE), desc, act2 ? "ACTIF" : "VOIR", act2 ? CYAN : k(0xFF5F7A94));
        }
        if (rFiles.isEmpty()) {
            String[] help = {"Aucun fichier .gpx pour l'instant.", "", "Récupère tes itinéraires depuis Strava,", "ou télécharge un .gpx (Komoot, OpenRunner…)",
                    "avec Chrome : il arrive dans Download."};
            float y = ROW0 + ROWH + 40;
            for (int i = 0; i < help.length; i++) { text(c, help[i], 240, y, b6, i == 0 ? 18 : 15, i == 0 ? TXT : MUTE, Paint.Align.CENTER, 0); y += i == 0 ? 18 : 23; }
        }
    }

    // ---------------------------------------------------------------- itinéraires Strava
    private int sSel = 0;

    public void openStrava() {
        mode = M_STRAVA; sSel = 0;
        StravaSync st = host.strava();
        st.refresh(() -> { sortStrava(); invalidate(); });
        sortStrava();
        invalidate();
    }

    /** classe les itinéraires Strava selon le vent du moment (et la nuit), les meilleurs d'abord */
    private void sortStrava() {
        float[] w = host.wind();
        if (w == null || w[1] < 8) return;
        long set = Coach.sunset(!Double.isNaN(s.lat) ? s.lat : 49.096, !Double.isNaN(s.lon) ? s.lon : 0.416, now());
        synchronized (host.strava().routes) {
            java.util.Collections.sort(host.strava().routes, (a, b) -> Double.compare(stravaKey(b, w, set), stravaKey(a, w, set)));
        }
    }

    private double stravaKey(StravaSync.R r, float[] w, long set) {
        double sc = r.line != null ? Route.windFit(r.line[0], r.line[1], r.line[0].length, w[0], w[1])[0] : 40;
        if (set > now() && now() + estDur(r.dist, r.gain) * 1000 > set - 10 * 60000L) sc -= 40;
        return sc;
    }

    /** durée estimée (s) d'après ta vitesse moyenne habituelle et le dénivelé */
    long estDur(double dist, double gain) {
        double v = 0; int nv = 0;
        for (org.json.JSONObject x : rides) { double sp = x.optDouble("spd", 0); if (sp > 10) { v += sp; nv++; } if (nv >= 10) break; }
        double spd = nv > 0 ? v / nv : 25;
        spd = Math.max(15, spd - gain / Math.max(1, dist / 1000) * 0.6);
        return (long) (dist / 1000 / spd * 3600);
    }

    int scoreCol(double sc) { return sc >= 70 ? k(0xFF9BE36A) : sc >= 45 ? AMBER : ORANGE; }

    /** tracé simplifié (≈ 200 points) pour la liste */
    static double[][] simplify(Route r) {
        int step = Math.max(1, r.n / 200), m2 = (r.n + step - 1) / step;
        double[][] o = new double[3][];
        o[0] = new double[m2]; o[1] = new double[m2];
        for (int i = 0, j = 0; i < r.n && j < m2; i += step, j++) { o[0][j] = r.lat[i]; o[1][j] = r.lon[i]; }
        o[2] = new double[]{r.length, r.gain};
        return o;
    }

    private void stravaPick(int i) {
        StravaSync st = host.strava();
        java.util.List<StravaSync.R> l = st.routes;
        if (i == l.size()) { host.stravaDisconnect(); toast("STRAVA DÉCONNECTÉ", AMBER); mode = M_ROUTES; rSel = 0; return; }
        if (i < 0 || i > l.size() || st.busy) return;
        StravaSync.R r = l.get(i);
        java.io.File have = StravaSync.fileFor(r);
        if (have.exists() && now() - have.lastModified() < 3600000L) { openInfo(have, M_STRAVA); return; }
        toast("TÉLÉCHARGEMENT…", CYAN);
        st.download(r, f -> {
            if (f == null) { toast("ÉCHEC DU TÉLÉCHARGEMENT", ORANGE); invalidate(); return; }
            rFiles = host.routeFiles();
            openInfo(f, M_STRAVA);
            invalidate();
        });
    }

    private void stravaButton(String b) {
        int n = host.strava().routes.size() + 1;
        if (b.equals("next")) sSel = (sSel + 1) % n;
        else if (b.equals("prev")) sSel = (sSel + n - 1) % n;
        else if (b.equals("lap")) mode = M_ROUTES;
        else if (b.equals("startstop")) stravaPick(sSel);
    }

    private int sStart() { int n = host.strava().routes.size() + 1, max = Math.max(1, (int) ((H - FOOT - 8 - (ROW0 - 30 + ROWH)) / ROWH)); return Math.max(0, Math.min(sSel - max + 1, n - max)); }

    private void stravaTap(float x, float y) {
        if (y > H - FOOT) { stravaButton(x < 240 ? "lap" : "startstop"); return; }
        int i = (int) Math.floor((y - (ROW0 - 30)) / ROWH), k = sStart() + i - 1;
        if (i >= 1 && k <= host.strava().routes.size()) { sSel = k; stravaPick(k); }
    }

    private void drawStrava(Canvas c) {
        StravaSync st = host.strava();
        java.util.List<StravaSync.R> l = st.routes;
        panelHeader(c, "STRAVA", sSel == l.size() ? "DÉCONNECTER" : "VOIR  ›");
        String dots = st.busy ? new String[]{"", ".", "..", "..."}[(int) ((now() / 400) % 4)] : "";
        float[] ww = host.wind();
        String head = ww != null && ww[1] >= 8 && !st.busy && !st.status.contains("—") ? "Vent " + Math.round(ww[1]) + " km/h de " + Coach.card8(ww[0]).toLowerCase(Locale.FRANCE) + " · les plus favorables en premier" : st.status;
        text(c, trunc(head, 56) + dots, 24, 84, b6, 14, st.status.startsWith("Pas") || st.status.startsWith("Éch") || st.status.startsWith("Télécharg") && st.status.contains("impossible") ? ORANGE : MUTE, Paint.Align.LEFT, 0);
        int max = Math.max(1, (int) ((H - FOOT - 8 - (ROW0 - 30 + ROWH)) / ROWH)), s0 = sStart();
        Route cur0 = host.route();
        for (int k = s0; k < Math.min(l.size() + 1, s0 + max); k++) {
            if (k == l.size()) { rowD(c, k - s0 + 1, k == sSel, "SE DÉCONNECTER", "oublie l'accès à ton compte Strava", null, 0); continue; }
            StravaSync.R r = l.get(k);
            String desc = String.format(Locale.FRANCE, "%.1f km · D+ %d m", r.dist / 1000, Math.round(r.gain)) + (r.priv ? " · privé" : "") + (r.starred ? " · ★ favori" : "")
                    + (r.type == 2 ? " · course à pied" : "");
            boolean act = cur0 != null && cur0.path.equals(StravaSync.fileFor(r).getAbsolutePath());
            float[] w = host.wind();
            if (!act && w != null && w[1] >= 8 && r.line != null) {
                double[] wf = Route.windFit(r.line[0], r.line[1], r.line[0].length, w[0], w[1]);
                long set = Coach.sunset(49.096, 0.416, now());
                boolean night = set > now() && now() + estDur(r.dist, r.gain) * 1000 > set - 10 * 60000L;
                desc = String.format(Locale.FRANCE, "%.1f km · D+ %d m · ", r.dist / 1000, Math.round(r.gain)) + Route.windWords(wf[1], wf[2]) + (night ? " · ⚠ nuit" : "");
                rowD(c, k - s0 + 1, k == sSel, (k == 0 && wf[0] >= 60 && !night ? "★ " : "") + trunc(r.name, 22).toUpperCase(Locale.FRANCE), desc, "VENT " + Math.round(wf[0]), night ? DIM : scoreCol(wf[0]));
            } else rowD(c, k - s0 + 1, k == sSel, trunc(r.name, 24).toUpperCase(Locale.FRANCE), desc, act ? "ACTIF" : "VOIR", act ? CYAN : ORANGE);
        }
        if (l.isEmpty() && !st.busy) {
            text(c, "Aucun itinéraire trouvé.", 240, H / 2, b6, 18, TXT, Paint.Align.CENTER, 0);
            text(c, "Crée-les dans Strava (onglet Cartes), puis reviens ici.", 240, H / 2 + 28, b6, 15, MUTE, Paint.Align.CENTER, 0);
        }
    }

    public void stravaDemo() { openStrava(); }

    public void demoRoutes() { openRoutes(M_HOME); invalidate(); }

    private boolean manualSend() {
        StravaSync st = host.strava();
        return sumFile != null && st.canUpload() && !st.sent(sumFile) && !st.upStatus.contains("✓") && !st.upStatus.startsWith("Envoi sur");
    }

    private void histSend(int i) {
        String fl = rides.get(i).optString("file", "");
        if (fl.isEmpty()) { toast("PAS DE FICHIER POUR CETTE SORTIE", AMBER); return; }
        StravaSync st = host.strava();
        if (!st.canUpload()) { host.stravaSetup(); return; }
        if (st.sent(fl)) { toast("DÉJÀ SUR STRAVA ✓", CYAN); return; }
        host.stravaSend(fl);
    }

    // ---------------------------------------------------------------- fiche d'un parcours
    static final int M_RINFO = 10;
    private Route rInfo; private java.io.File rInfoFile; private int rInfoFrom = M_ROUTES, rAct = 0; private long rDelArm;
    static final String[] RACT = {"CHARGER", "À L'ENVERS", "SUPPRIMER"};

    private void openInfo(java.io.File f, int from) {
        try { rInfo = Route.load(f); }
        catch (Throwable e) { toast("FICHIER ILLISIBLE", ORANGE); return; }
        rInfoFile = f; rInfoFrom = from; rAct = 0; rDelArm = 0; mode = M_RINFO;
    }

    private String ractLabel(int a) {
        if (a == 0) return isActive(rInfoFile) && (host.route() == null || !host.route().reverse) ? "RETIRER" : "CHARGER";
        if (a == 2) return now() - rDelArm < 4000 ? "CONFIRMER" : "SUPPRIMER";
        return RACT[a];
    }

    private void infoDo(int a) {
        if (rInfo == null) return;
        if (a == 0) {
            if (isActive(rInfoFile) && !host.route().reverse) { host.clearRoute(); toast("PARCOURS RETIRÉ", AMBER); mode = rInfoFrom; return; }
            loadAndBack(rInfoFile);
        } else if (a == 1) {
            String err = host.loadRoute(rInfoFile, true);
            if (err != null) { toast("FICHIER ILLISIBLE", ORANGE); return; }
            toast("PARCOURS CHARGÉ À L'ENVERS", CYAN);
            mode = rBack; if (rBack == M_MENU) sel = 2;
        } else {
            if (now() - rDelArm > 4000) { rDelArm = now(); return; }
            boolean strava = rInfoFile.getName().startsWith("strava-");
            if (isActive(rInfoFile)) host.clearRoute();
            if (rInfoFile.delete()) toast(strava ? "SUPPRIMÉ DU COMPTEUR (RESTE SUR STRAVA)" : "PARCOURS SUPPRIMÉ", AMBER);
            else toast("SUPPRESSION IMPOSSIBLE", ORANGE);
            rFiles = host.routeFiles(); rSel = 0;
            mode = rInfoFrom;
        }
    }

    private void infoButton(String b) {
        if (b.equals("next")) { rAct = (rAct + 1) % 3; rDelArm = 0; }
        else if (b.equals("prev")) { rAct = (rAct + 2) % 3; rDelArm = 0; }
        else if (b.equals("lap")) mode = rInfoFrom;
        else if (b.equals("startstop")) infoDo(rAct);
    }

    private void infoTap(float x, float y) {
        if (y > H - FOOT) { infoButton(x < 240 ? "lap" : "startstop"); return; }
        float bt = H - FOOT - 62;
        if (y >= bt && y <= bt + 50) {
            int a = (int) Math.min(2, Math.max(0, (x - 12) / 152));
            if (a != rAct) { rAct = a; rDelArm = 0; }
            infoDo(a);
        }
    }

    /** dessine la forme du tracé (nord en haut) dans un cadre */
    private void drawShape(Canvas c, Route r, float l, float t, float rr, float b) {
        double mnA = 90, mxA = -90, mnO = 180, mxO = -180;
        for (int i = 0; i < r.n; i++) { mnA = Math.min(mnA, r.lat[i]); mxA = Math.max(mxA, r.lat[i]); mnO = Math.min(mnO, r.lon[i]); mxO = Math.max(mxO, r.lon[i]); }
        double cl = Math.cos(Math.toRadians((mnA + mxA) / 2));
        double wM = (mxO - mnO) * cl, hM = mxA - mnA;
        float pad = 14, W = rr - l - 2 * pad, Hh = b - t - 2 * pad;
        double k0 = Math.min(W / Math.max(1e-9, wM), Hh / Math.max(1e-9, hM));
        float ox = (float) (l + pad + (W - wM * k0) / 2), oy = (float) (t + pad + (Hh - hM * k0) / 2);
        path.reset();
        int step = Math.max(1, r.n / 400);
        for (int i = 0; i < r.n; i += step) {
            float x = (float) (ox + (r.lon[i] - mnO) * cl * k0), y = (float) (oy + (mxA - r.lat[i]) * k0);
            if (i == 0) path.moveTo(x, y); else path.lineTo(x, y);
        }
        ps.setColor(ORANGE); ps.setStrokeWidth(3.5f); ps.setStrokeJoin(Paint.Join.ROUND); ps.setStrokeCap(Paint.Cap.ROUND);
        c.drawPath(path, ps);
        ps.setStrokeJoin(Paint.Join.MITER); ps.setStrokeCap(Paint.Cap.BUTT);
        float sx = (float) (ox + (r.lon[0] - mnO) * cl * k0), sy = (float) (oy + (mxA - r.lat[0]) * k0);
        float ex = (float) (ox + (r.lon[r.n - 1] - mnO) * cl * k0), ey = (float) (oy + (mxA - r.lat[r.n - 1]) * k0);
        pf.setColor(INK); c.drawCircle(ex, ey, 6, pf);
        pf.setColor(CYAN); c.drawCircle(sx, sy, 7, pf);
        // vent : flèche dans le sens où il souffle
        float[] w = host.wind();
        if (w != null) {
            c.save(); c.rotate(w[0] + 180, rr - 22, t + 22);
            ps.setColor(MUTE); ps.setStrokeWidth(2.5f); c.drawLine(rr - 22, t + 32, rr - 22, t + 12, ps);
            path.reset(); path.moveTo(rr - 22, t + 9); path.lineTo(rr - 27, t + 17); path.lineTo(rr - 17, t + 17); path.close(); pf.setColor(MUTE); c.drawPath(path, pf);
            c.restore();
        }
        text(c, "N", l + 12, t + 20, bc8, 13, DIM, Paint.Align.LEFT, 0);
    }

    private void drawInfo(Canvas c) {
        Route r = rInfo;
        if (r == null) { mode = rInfoFrom; return; }
        panelHeader(c, "PARCOURS", "‹  RETOUR", ractLabel(rAct) + "  ›");
        String nm = trunc(r.name, 40);
        text(c, nm, 16, 92, bc8, fit(nm, bc8, 30, 448, 20), TXT, Paint.Align.LEFT, 0);
        String src = rInfoFile.getName().startsWith("strava-") ? "Strava" : rInfoFile.getParent() != null && rInfoFile.getParent().contains("Download") ? "Téléchargé" : "NCT / routes";
        text(c, src + (isActive(rInfoFile) ? " · parcours actif" : "") + " · " + r.turns.size() + " virages repérés", 16, 114, b6, 14, MUTE, Paint.Align.LEFT, 0);
        // forme du tracé + chiffres
        float t = 128;
        pf.setColor(TILE); rf.set(12, t, 200, t + 170); c.drawRoundRect(rf, 14, 14, pf);
        ps.setColor(LINE); ps.setStrokeWidth(1); c.drawRoundRect(rf, 14, 14, ps);
        drawShape(c, r, 12, t, 200, t + 170);
        double mx = -1e9; for (int i = 0; i < r.n; i++) mx = Math.max(mx, r.ele[i]);
        long dur = estDur(r.length, r.gain);
        String[][] cells = {{"DISTANCE", String.format(Locale.FRANCE, "%.1f", r.length / 1000), "km"}, {"D+", String.valueOf(Math.round(r.gain)), "m"},
                {"ALT. MAX", r.hasEle ? String.valueOf(Math.round(mx)) : "--", "m"}, {"DURÉE EST.", Coach.hm(dur).replace(" min", "").replace(" h ", "h"), ""}};
        for (int i = 0; i < 4; i++) {
            float x = 216 + (i % 2) * 128, y = t + (i / 2) * 86;
            text(c, cells[i][0], x, y + 18, bc6, 14, MUTE, Paint.Align.LEFT, .06f);
            valUnit(c, x, y + 66, cells[i][1], 40, cells[i][2]);
        }
        // vent du jour
        float y = t + 186;
        hair(c, 12, y, 468, y);
        float[] w = host.wind();
        text(c, "VENT DU JOUR", 16, y + 22, bc6, 14, MUTE, Paint.Align.LEFT, .06f);
        if (w != null && w[1] >= 8) {
            double[] wf = r.windFit(w[0], w[1]);
            int col = scoreCol(wf[0]);
            text(c, String.valueOf(Math.round(wf[0])), 16, y + 72, bc8, 52, col, Paint.Align.LEFT, 0);
            text(c, "/ 100", 82, y + 72, bc6, 16, MUTE, Paint.Align.LEFT, 0);
            String l1 = String.format(Locale.FRANCE, "%d km/h de %s : %s", Math.round(w[1]), Coach.card8(w[0]).toLowerCase(Locale.FRANCE), Route.windWords(wf[1], wf[2]));
            String l2 = wf[0] >= 70 ? "Idéal aujourd'hui : le vent te ramène à la maison."
                    : wf[0] <= 35 ? "Mieux dans l'autre sens (note " + Math.round(100 - wf[0]) + ") : choisis « À L'ENVERS »."
                    : "Vent surtout de côté : sans grande influence sur le retour.";
            text(c, trunc(l1, 46), 140, y + 50, b7, 14, TXT, Paint.Align.LEFT, 0);
            text(c, trunc(l2, 54), 140, y + 70, b6, 13, MUTE, Paint.Align.LEFT, 0);
        } else text(c, w == null ? "Pas de prévision : connecte le wifi pour la charger." : "Vent faible aujourd'hui : il ne changera pas grand-chose.", 16, y + 56, b6, 15, TXT, Paint.Align.LEFT, 0);
        // arrivée et nuit
        long set = Coach.sunset(!Double.isNaN(s.lat) ? s.lat : 49.096, !Double.isNaN(s.lon) ? s.lon : 0.416, now());
        long eta = now() + dur * 1000;
        String ln = "Départ maintenant : arrivée vers " + Coach.clock(eta) + (set > now() ? (eta < set - 10 * 60000L ? ", avant la nuit (coucher " + Coach.clock(set) + ")." : " ⚠ après la nuit (coucher " + Coach.clock(set) + ").") : ".");
        text(c, trunc(ln, 64), 16, y + 98, b6, 13, set > now() && eta >= set - 10 * 60000L ? ORANGE : MUTE, Paint.Align.LEFT, 0);
        // profil
        y += 112;
        hair(c, 12, y, 468, y);
        if (r.hasEle) {
            text(c, "PROFIL", 16, y + 22, bc6, 14, MUTE, Paint.Align.LEFT, .06f);
            double ac = r.along; r.along = -1;
            drawRouteProfile(c, r, 0, r.length, y + 14, y + 130, null);
            r.along = ac;
            for (Route.Climb cl : r.climbs) {
                float xx = (float) (16 + 448 * (cl.d0 + cl.d1) / 2 / r.length);
                pf.setColor(alpha(BG2, 200)); c.drawCircle(xx, y + 42, 10, pf);
                text(c, String.valueOf(cl.no), xx, y + 47, bc8, 13, TXT, Paint.Align.CENTER, 0);
            }
            y += 136;
            int shown = 0;
            float maxY = H - FOOT - 70;
            for (Route.Climb cl : r.climbs) {
                if (y + 22 > maxY) break;
                text(c, cl.no + "", 16, y + 18, bc8, 16, gcol(cl.avg), Paint.Align.LEFT, 0);
                text(c, String.format(Locale.FRANCE, "km %.1f  ·  %.1f km à %.1f %%  ·  +%d m  ·  max %.0f %%", cl.d0 / 1000, (cl.d1 - cl.d0) / 1000, cl.avg, Math.round(cl.gain), cl.max),
                        36, y + 18, b6, 14, TXT, Paint.Align.LEFT, 0);
                y += 22; shown++;
            }
            if (shown < r.climbs.size()) text(c, "+ " + (r.climbs.size() - shown) + " autres montées", 36, y + 16, b6, 13, MUTE, Paint.Align.LEFT, 0);
            if (r.climbs.isEmpty()) text(c, "Aucune montée marquée (plus de 3 % sur 400 m)", 16, y + 18, b6, 14, MUTE, Paint.Align.LEFT, 0);
        } else text(c, "Ce fichier ne contient pas d'altitude : profil et montées indisponibles.", 16, y + 30, b6, 14, MUTE, Paint.Align.LEFT, 0);
        // actions
        float bt = H - FOOT - 62;
        for (int a = 0; a < 3; a++) {
            float l = 12 + a * 152, rr = l + 144;
            boolean on = a == rAct, del = a == 2;
            int col = del ? ORANGE : CYAN;
            pf.setColor(on ? col : TILE); rf.set(l, bt, rr, bt + 50); c.drawRoundRect(rf, 12, 12, pf);
            ps.setColor(on ? col : LINE); ps.setStrokeWidth(1.5f); c.drawRoundRect(rf, 12, 12, ps);
            text(c, ractLabel(a), (l + rr) / 2, bt + 32, bc7, 16, on ? (del || LIGHT ? 0xFFFFFFFF : 0xFF06090D) : del ? ORANGE : TXT, Paint.Align.CENTER, .06f);
        }
    }

    public void demoInfo() {
        java.util.List<java.io.File> fs = host.routeFiles();
        if (!fs.isEmpty()) openInfo(fs.get(0), M_ROUTES);
        invalidate();
    }

    // ================================================================= page météo
    static final int M_METEO = 11;
    static final int M_BACK = 12;
    private long backPick; private int backFrom = M_HOME;

    /** écran « RENTRER À » : heure de retour réglée par quarts d'heure */
    public void openBack(int from) {
        backFrom = from;
        long now = now(), q = 15 * 60000L;
        backPick = Opts.backBy() > now ? Opts.backBy() : ((now + 2 * 3600000L) / q + 1) * q;
        mode = M_BACK; invalidate();
    }

    private void backStep(int d) {
        long q = 15 * 60000L, min = ((now() + 30 * 60000L) / q + 1) * q, max = now() + 12 * 3600000L;
        backPick = Math.max(min, Math.min(max, backPick + d * q));
    }

    private void backDone(boolean on) {
        Opts.setBackBy(on ? backPick : 0);
        coach.backEta = 0;
        if (on && Opts.voice() >= 1) host.say("Retour prévu à " + Coach.clock(backPick) + ".", true);
        toast(on ? "RETOUR À " + Coach.clock(backPick) : "SANS HEURE DE RETOUR", on ? CYAN : MUTE);
        mode = backFrom;
    }

    private void backButton(String b) {
        if (b.equals("next")) backStep(1);
        else if (b.equals("prev")) backStep(-1);
        else if (b.equals("startstop")) backDone(true);
        else if (b.equals("lap")) backDone(false);
    }

    private void backTap(float x, float y) {
        if (y > H - FOOT) { backDone(x >= 240); return; }
        if (y < 56) { mode = backFrom; return; }
        if (y >= bkBtnT && y <= bkBtnT + 104) backStep(x < 240 ? -1 : 1);
        else if (y >= bkQuickT && y <= bkQuickT + 76) {
            int i = (int) Math.min(3, Math.max(0, (x - 12) / 116));
            long q = 15 * 60000L; backPick = ((now() + (i + 1) * 3600000L) / q + 1) * q;
        }
    }

    private float bkBtnT, bkQuickT;

    private void drawBack(Canvas c) {
        panelHeader(c, "RENTRER À", "‹  SANS HEURE", "VALIDER  ›");
        long now = now(), left = (backPick - now) / 60000;
        text(c, "JE DOIS ÊTRE RENTRÉ À", 240, 118, b7, 14, MUTE, Paint.Align.CENTER, .16f);
        text(c, Coach.clock(backPick), 240, 236, bc8, 128, TXT, Paint.Align.CENTER, -.01f);
        text(c, "dans " + Coach.hm(left * 60), 240, 274, b6, 18, k(0xFFB5C2CF), Paint.Align.CENTER, 0);
        // − / +
        bkBtnT = 300;
        for (int side = 0; side < 2; side++) {
            float l = side == 0 ? 12 : 244;
            pf.setColor(TILE); rf.set(l, bkBtnT, l + 224, bkBtnT + 104); c.drawRoundRect(rf, 8, 8, pf);
            ps.setColor(LINE); ps.setStrokeWidth(1.5f); c.drawRoundRect(rf, 8, 8, ps);
            text(c, (side == 0 ? "−" : "+") + " 15 MIN", l + 112, bkBtnT + 66, bc8, 38, TXT, Paint.Align.CENTER, 0);
        }
        // raccourcis
        bkQuickT = bkBtnT + 104 + 38;
        text(c, "OU DANS…", 16, bkQuickT - 10, b7, 12, MUTE, Paint.Align.LEFT, .16f);
        bkQuickT += 6;
        String[] qs = {"1 H", "2 H", "3 H", "4 H"};
        for (int i = 0; i < 4; i++) {
            float l = 12 + i * 116;
            pf.setColor(TILE); rf.set(l, bkQuickT, l + 108, bkQuickT + 76); c.drawRoundRect(rf, 8, 8, pf);
            text(c, qs[i], l + 54, bkQuickT + 50, bc8, 34, TXT, Paint.Align.CENTER, 0);
        }
        // ce que ça laisse
        float y = bkQuickT + 76 + 44;
        double[] me = myPos();
        long set = Coach.sunset(me[0], me[1], now);
        String l1 = "Tu peux rouler ≈ " + Coach.hm(Math.max(0, left - 5) * 60) + " : je te dirai quand faire demi-tour";
        for (String ln : wrap(l1 + ", avec le vent et ta fatigue.", b6, 16, 448)) { text(c, ln, 16, y, b6, 16, k(0xFFB5C2CF), Paint.Align.LEFT, 0); y += 22; }
        if (set > now && backPick > set) text(c, "⚠ Après le coucher du soleil (" + Coach.clock(set) + ") : prends tes lumières.", 16, y + 6, b6, 16, ORANGE, Paint.Align.LEFT, 0);
    }
    public void openMeteo() { mode = M_METEO; invalidate(); }

    private void drawMeteo(Canvas c) {
        panelHeader(c, "MÉTÉO", "‹  RETOUR", null);
        float[] w = host.wind();
        Wind fc = host.forecast();
        double[] me = myPos();
        if (w == null || fc == null) {
            text(c, "Pas de prévision en mémoire.", 240, H / 2 - 10, b6, 19, TXT, Paint.Align.CENTER, 0);
            text(c, "Connecte le wifi (ou le partage de connexion) :", 240, H / 2 + 20, b6, 15, MUTE, Paint.Align.CENTER, 0);
            text(c, "la prévision se charge et reste disponible hors ligne.", 240, H / 2 + 42, b6, 15, MUTE, Paint.Align.CENTER, 0);
            return;
        }
        // maintenant
        float t = 64;
        windRose(c, 84, t + 76, 62, w);
        double fl = feels(w);
        text(c, "RESSENTI MAINTENANT", 166, t + 26, b7, 12, MUTE, Paint.Align.LEFT, .12f);
        text(c, (Double.isNaN(fl) ? "--" : String.valueOf(Math.round(fl))) + " °C", 166, t + 76, bc8, 52, TXT, Paint.Align.LEFT, 0);
        text(c, (Float.isNaN(w[4]) ? "" : "air " + Math.round(w[4]) + " °C · ") + "vent " + Math.round(w[1]) + " km/h de " + Coach.card8(w[0]).toLowerCase(Locale.FRANCE),
                166, t + 102, b6, fit("air 00 °C · vent 00 km/h de nord-ouest", b6, 15, 296, 11), k(0xFFB5C2CF), Paint.Align.LEFT, 0);
        long set = Coach.sunset(me[0], me[1], now());
        text(c, "rafales " + Math.round(w[2]) + " km/h" + (set > now() ? " · coucher " + Coach.clock(set) : ""), 166, t + 124, b6, 15, k(0xFFB5C2CF), Paint.Align.LEFT, 0);
        // meilleur créneau des prochaines heures de jour : 3 h consécutives, le moins de pluie et de vent
        long h0 = (now() / 3600000L + 1) * 3600000L;
        double best = 1e9; long bestT = -1; double[] bestF = null;
        for (int i = 0; i < 12; i++) {
            long st = h0 + i * 3600000L;
            if (set > 0 && st + 3 * 3600000L > set + 1800000L) break;
            double cost = 0; double[] f0 = null; boolean ok = true;
            for (int j = 0; j < 3; j++) {
                double[] f = fc.at(st + j * 3600000L);
                if (f == null) { ok = false; break; }
                if (j == 0) f0 = f;
                double fe = Double.isNaN(f[6]) ? f[3] : f[6];
                cost += f[4] * 1.2 + Math.max(0, f[1] - 10) * 2 + Math.max(0, 6 - fe) * 1.5;
            }
            if (ok && cost < best) { best = cost; bestT = st; bestF = f0; }
        }
        float y = t + 150;
        pf.setColor(TILE); rf.set(12, y, 468, y + 66); c.drawRoundRect(rf, 8, 8, pf);
        ps.setColor(LINE); ps.setStrokeWidth(1.5f); c.drawRoundRect(rf, 8, 8, ps);
        text(c, "MEILLEUR CRÉNEAU", 28, y + 24, b7, 12, MUTE, Paint.Align.LEFT, .12f);
        if (bestT > 0) {
            String bc = Coach.clockH(bestT) + " – " + Coach.clockH(bestT + 3 * 3600000L);
            text(c, bc, 28, y + 54, bc8, 28, ACT, Paint.Align.LEFT, 0);
            pt.setTypeface(bc8); pt.setTextSize(28); float bw = pt.measureText(bc);
            String why = (bestF[4] < 30 ? "sec" : "pluie " + Math.round(bestF[4]) + " %") + " · vent " + Math.round(bestF[1]) + " km/h";
            text(c, why, 28 + bw + 14, y + 53, b6, 15, k(0xFFB5C2CF), Paint.Align.LEFT, 0);
        } else text(c, "plus assez de jour aujourd'hui", 28, y + 52, b6, 16, MUTE, Paint.Align.LEFT, 0);
        // heure par heure
        y += 80;
        String[] hd = {"HEURE", "RESSENTI", "VENT", "PLUIE"};
        float[] cx = {20, 120, 214, 360};
        for (int i = 0; i < 4; i++) text(c, hd[i], cx[i], y + 14, b7, 11, MUTE, Paint.Align.LEFT, .12f);
        y += 24;
        float rh = 42;
        int rows = (int) Math.max(4, Math.min(14, (H - FOOT - 8 - y) / rh));
        for (int i = 0; i < rows; i++) {
            long th = h0 + i * 3600000L;
            double[] f = fc.at(th);
            if (f == null) break;
            float ry = y + i * rh;
            boolean dark = set > 0 && (th >= set || th < set - 15 * 3600000L);
            boolean inBest = bestT > 0 && th >= bestT && th < bestT + 3 * 3600000L;
            if (inBest) { pf.setColor(SELBG); c.drawRect(0, ry, 480, ry + rh, pf); pf.setColor(ACT); c.drawRect(0, ry, 6, ry + rh, pf); }
            pf.setColor(LINE); c.drawRect(12, ry + rh - 1, 468, ry + rh, pf);
            int tc = dark ? MUTE : TXT;
            text(c, Coach.clockH(th) + (dark ? " ☾" : ""), cx[0], ry + 29, bc7, 22, tc, Paint.Align.LEFT, 0);
            double fe = Double.isNaN(f[6]) ? f[3] : f[6];
            text(c, Math.round(fe) + "°", cx[1], ry + 29, bc8, 24, fe < 3 ? CYAN : tc, Paint.Align.LEFT, 0);
            // flèche du vent (sens où il souffle) + vitesse / rafales
            float ax = cx[2] + 10, ay = ry + rh / 2;
            c.save(); c.rotate((float) f[0] + 180, ax, ay);
            pf.setColor(tc); path.reset(); path.moveTo(ax, ay - 11); path.lineTo(ax + 7, ay + 2); path.lineTo(ax, ay - 1); path.lineTo(ax - 7, ay + 2); path.close(); c.drawPath(path, pf);
            rf.set(ax - 1.8f, ay - 2, ax + 1.8f, ay + 11); c.drawRect(rf, pf);
            c.restore();
            text(c, Math.round(f[1]) + "", cx[2] + 28, ry + 29, bc7, 22, f[1] >= 30 ? ORANGE : f[1] >= 20 ? AMBER : tc, Paint.Align.LEFT, 0);
            pt.setTypeface(bc7); pt.setTextSize(22); float vw = pt.measureText(Math.round(f[1]) + "");
            text(c, "/" + Math.round(f[2]) + " " + new String[]{"N", "NE", "E", "SE", "S", "SO", "O", "NO"}[(int) Math.round(((f[0] % 360) + 360) % 360 / 45) % 8],
                    cx[2] + 30 + vw, ry + 28, b6, 13, MUTE, Paint.Align.LEFT, 0);
            // pluie : barre + %
            float pw = 70 * (float) Math.min(1, f[4] / 100);
            pf.setColor(LINE); rf.set(cx[3], ay - 4, cx[3] + 70, ay + 4); c.drawRoundRect(rf, 4, 4, pf);
            if (pw > 2) { pf.setColor(f[4] >= 50 ? CYAN : alpha(CYAN, 120)); rf.set(cx[3], ay - 4, cx[3] + pw, ay + 4); c.drawRoundRect(rf, 4, 4, pf); }
            text(c, Math.round(f[4]) + "%", 464, ry + 29, bc7, 18, f[4] >= 50 ? CYAN : MUTE, Paint.Align.RIGHT, 0);
        }
        long age = (now() - fc.fetchedAt()) / 60000;
        if (fc.fetchedAt() > 0) text(c, "prévision Open-Meteo mise à jour il y a " + (age < 60 ? age + " min" : Coach.hm(age * 60)), 240, H - FOOT - 10, b6, 12, DIM, Paint.Align.CENTER, 0);
    }

    // ---------------------------------------------------------------- utilitaires

    private void tile(Canvas c, float l, float t, float r, float b, String label, Path ic) {
        pf.setColor(TILE); rf.set(l, t, r, b); c.drawRoundRect(rf, 14, 14, pf);
        ps.setColor(LINE); ps.setStrokeWidth(1); rf.set(l + .5f, t + .5f, r - .5f, b - .5f); c.drawRoundRect(rf, 14, 14, ps);
        pf.setShader(new LinearGradient(l, 0, r, 0, new int[]{k(0x0000E5C8), k(0x5900E5C8), k(0x0000E5C8)}, null, Shader.TileMode.CLAMP));
        c.drawRect(l + 14, t, r - 14, t + 1, pf); pf.setShader(null);
        if (label != null) {
            float x = l + 14;
            if (ic != null) {
                c.save(); c.translate(x, t + 17); c.scale(15 / 24f, 15 / 24f); pf.setColor(MUTE); c.drawPath(ic, pf); c.restore();
                x += 21;
            }
            text(c, label, x, t + 30, b7, 13, MUTE, Paint.Align.LEFT, .12f);
        }
    }

    private void small(Canvas c, float l, float t, float r, float b, String label, String val, String unit) {
        pf.setColor(TILE); rf.set(l, t, r, b); c.drawRoundRect(rf, 14, 14, pf);
        ps.setColor(LINE); ps.setStrokeWidth(1); c.drawRoundRect(rf, 14, 14, ps);
        text(c, label, l + 12, t + 24, b7, 12, MUTE, Paint.Align.LEFT, .13f);
        valUnit(c, l + 12, t + 76, val, 50, unit);
    }

    private void valUnit(Canvas c, float x, float y, String val, float size, String unit) {
        text(c, val, x, y, bc7, size, TXT, Paint.Align.LEFT, -.01f);
        if (unit != null && !unit.isEmpty()) {
            pt.setTypeface(bc7); pt.setTextSize(size); pt.setLetterSpacing(-.01f);
            float w = pt.measureText(val);
            text(c, unit, x + w + 6, y, bc6, size > 70 ? 18 : 16, MUTE, Paint.Align.LEFT, .05f);
        }
    }

    private void sub(Canvas c, float x, float y, String s) { text(c, s, x, y, bc6, 18, MUTE, Paint.Align.LEFT, .03f); }

    private void text(Canvas c, String s, float x, float y, Typeface tf, float size, int col, Paint.Align a, float spacing) {
        if (s == null || s.isEmpty()) return;
        pt.setTypeface(tf); pt.setTextSize(size); pt.setColor(col); pt.setTextAlign(a); pt.setLetterSpacing(spacing);
        c.drawText(s, x, y, pt);
        pt.setTextAlign(Paint.Align.LEFT);
    }

    static float[] pt(float cx, float cy, double deg, float r) {
        double a = Math.toRadians(deg);
        return new float[]{(float) (cx + r * Math.cos(a)), (float) (cy + r * Math.sin(a))};
    }

    static float ease(float k) { k = Math.max(0, Math.min(1, k)); return 1 - (float) Math.pow(1 - k, 3); }
    static int alpha(int col, int a) { return (col & 0x00FFFFFF) | (Math.max(0, Math.min(255, a)) << 24); }
    static int wcol(double p) { return p > 60 ? CYAN : p > 30 ? AMBER : ORANGE; }
    static int gcol(double g) { return g < 3 ? CYAN : g < 6 ? k(0xFFFFD23E) : g < 9 ? k(0xFFFF8A2E) : ORANGE; }
    static String wmsg(double p) {
        if (p > 90) return "Réservoir plein — tu peux attaquer.";
        if (p > 60) return "Encore de la marge pour une relance.";
        if (p > 30) return "Ça puise. Gère avant la prochaine attaque.";
        if (p > 10) return "Dans le rouge — récupère sous ta FTP.";
        return "Réservoir vide. Plus rien à sortir.";
    }
    static String i0(double v) { return String.valueOf(Math.round(v)); }
    static String f1(double v) { return String.format(Locale.US, "%.1f", v); }
    static String hms(long s) { return String.format(Locale.US, "%d:%02d:%02d", s / 3600, (s / 60) % 60, s % 60); }
    static String ms(long s) {
        long h = s / 3600, m = (s / 60) % 60, x = s % 60;
        return h > 0 ? String.format(Locale.US, "%d:%02d:%02d", h, m, x) : String.format(Locale.US, "%d:%02d", m, x);
    }
}
