package fr.nct.compteur;

import android.Manifest;
import android.app.Activity;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.os.Bundle;
import android.os.Handler;
import android.view.KeyEvent;
import android.view.View;
import android.view.WindowManager;

import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

public class MainActivity extends Activity implements Ride.Ui, Dash.Host {
    private Dash dash;
    private MapHolder map;
    private Wind wind;
    private android.media.SoundPool sounds;
    private int radarId, clearId;
    private Ride ride;
    private SharedPreferences keys, cfg;
    private boolean learning, errorScreen;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON
                | WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED
                | WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_DISMISS_KEYGUARD);
        if (android.os.Build.VERSION.SDK_INT >= 27) { setShowWhenLocked(true); setTurnScreenOn(true); }
        keys = getSharedPreferences("keys", MODE_PRIVATE);
        cfg = getSharedPreferences("cfg", MODE_PRIVATE);
        Opts.p = cfg;
        if (voice == null) voice = new Voice(this);

        // rapport de plantage : enregistré, puis affiché au lancement suivant
        final Thread.UncaughtExceptionHandler def = Thread.getDefaultUncaughtExceptionHandler();
        Thread.setDefaultUncaughtExceptionHandler((t, ex) -> {
            try {
                java.io.StringWriter sw = new java.io.StringWriter();
                ex.printStackTrace(new java.io.PrintWriter(sw));
                getSharedPreferences("crash", MODE_PRIVATE).edit().putString("last", sw.toString()).commit();
            } catch (Throwable ignored) {}
            if (def != null) def.uncaughtException(t, ex);
        });
        String crash = getSharedPreferences("crash", MODE_PRIVATE).getString("last", null);
        if (crash != null) {
            getSharedPreferences("crash", MODE_PRIVATE).edit().remove("last").commit();
            showError("L'appli a planté au dernier lancement.\nPrends une photo de cet écran et envoie-la à Claude.\nAppuie sur un bouton (ou touche l'écran) pour relancer.\n\n" + crash);
            return;
        }

        applyBrightness();
        wind = new Wind(this);
        sounds = new android.media.SoundPool.Builder().setMaxStreams(2)
                .setAudioAttributes(new android.media.AudioAttributes.Builder()
                        .setUsage(android.media.AudioAttributes.USAGE_ALARM)
                        .setContentType(android.media.AudioAttributes.CONTENT_TYPE_SONIFICATION).build()).build();
        radarId = sounds.load(this, R.raw.radar, 1);
        clearId = sounds.load(this, R.raw.clear, 1);
        String lx = getIntent().getStringExtra("light");
        Dash.applyTheme(lx != null ? lx.equals("1") : cfg.getBoolean("light", false));
        strava = new StravaSync(this);
        strava.onError = this::stravaError;
        dash = new Dash(this, this);
        try { dash.version = getPackageManager().getPackageInfo(getPackageName(), 0).versionName; } catch (Exception ignored) {}
        dash.setCfg(cfg.getInt("ftp", 250), cfg.getInt("hrMax", 185), cfg.getFloat("weight", 72f));
        dash.m.cda = cfg.getFloat("cda", 0.32f);
        root = new android.widget.FrameLayout(this);
        root.setBackgroundColor(Dash.BG);
        MapHolder.standardStyle = cfg.getBoolean("mapStd", false);
        map = new MapHolder(this);
        if (map.view != null) root.addView(map.view);
        root.addView(dash);
        setContentView(root);
        dash.goHome();

        ride = Ride.get(this);
        ride.autoPause = cfg.getBoolean("autopause", true);
        if (getIntent().getStringExtra("demo") != null) { startDemo(); return; }
        restoreRoute();
        stravaReturn(getIntent());
        ride.attach(this);
        // service de premier plan : capteurs et GPS restent actifs écran éteint
        try { startService(new android.content.Intent(this, RideService.class)); } catch (Exception ignored) {}
        askPermissions();

        // premier lancement : apprentissage des boutons après le splash
        if (sim == null && keys.getString("map", "").isEmpty()) new Handler().postDelayed(() -> dash.startLearn(), 3300);
    }

    // mode démo : adb shell am start -n fr.nct.compteur/.MainActivity -e demo 1 --ei ff 1500 --ei page 0 --ei lap 900
    private Sim sim;
    private final Handler demoH = new Handler();
    private void startDemo() {
        sim = new Sim();
        if (getIntent().getStringExtra("back") != null) { long q = 15 * 60000L; Opts.setBackBy((System.currentTimeMillis() + 80 * 60000L) / q * q); }
        else Opts.setBackBy(0);
        int ff = getIntent().getIntExtra("ff", 0), lapAt = getIntent().getIntExtra("lap", -1);
        int rt = getIntent().getIntExtra("route", -1);
        if (rt >= 0) { route = Route.demo(ff, rt); if (map != null) map.setRoute(route); }
        else route = null;
        if (getIntent().getStringExtra("splash") == null) dash.skipSplash();
        dash.quiet = true;
        for (int i = 0; i < ff; i++) {
            Ride.Sample smp = sim.step();
            if (route != null && i > ff - 30) route.update(smp.lat, smp.lon);
            dash.onSample(smp);
            if (map != null && i > ff - 600) map.update(smp);
            if (lapAt > 0 && sim.time() % lapAt == 0) dash.newLapQuiet();
        }
        if (route != null && getIntent().getStringExtra("offr") != null) {
            freezeRoute = true; route.started = true; route.offRoute = true; route.off = 140; route.rejoinBearing = (sim.step().bearing + 215) % 360;
        }
        dash.quiet = getIntent().getStringExtra("toast") == null;
        dash.goDash();
        dash.showPageNow(getIntent().getIntExtra("page", 0));
        int md = getIntent().getIntExtra("mode", 0);
        if (md > 0 && md < 8) dash.openMode(md);
        if (md == 9) dash.demoSummary();
        if (md == 10) dash.goHome();
        if (md == 11) dash.openMode(5);
        if (md == 12) dash.demoBrief();
        if (md == 13) dash.demoRavito();
        if (md == 14) dash.demoAlertMenu();
        if (md == 21) dash.demoSub(0);
        if (md == 22) dash.demoSub(1);
        if (md == 23) { dash.goHome(); dash.demoBack(); }
        if (md == 24) dash.demoSubAt(1, 7);
        if (md == 16) { strava.demo(); dash.goHome(); dash.openStrava(); }
        if (md == 17) { dash.goHome(); dash.demoInfo(); }
        if (md == 20) { wind.demo(); sim.state = "idle"; dash.onSample(sim.step()); dash.goHome(); dash.openMeteo(); }
        if (md == 18 || md == 19) { wind.demo(); }
        if (md == 18 || md == 19) {
            sim.state = "idle"; strava.demo(); dash.demoFar = md == 19;
            dash.onSample(sim.step()); dash.goHome();
        }
        if (md == 15) {
            try {
                Route d1 = Route.demo(1000, 0); d1.writeGpx(new java.io.File(android.os.Environment.getExternalStorageDirectory(), "NCT/routes/Boucle du Pays d'Auge.gpx"));
                Route d2 = Route.demo(400, 0); d2.name = "Sortie café Lisieux"; d2.writeGpx(new java.io.File(android.os.Environment.getExternalStorageDirectory(), "NCT/routes/cafe-lisieux.gpx"));
                Route d3 = Route.demo(2500, 0); d3.name = "Col de la Croix-Rouge, version longue"; d3.writeGpx(new java.io.File(android.os.Environment.getExternalStorageDirectory(), "Download/croix-rouge.gpx"));
            } catch (Exception e) { android.util.Log.e("NCT-ROUTE", "démo", e); }
            dash.goHome(); dash.demoRoutes();
        }
        if (getIntent().getStringExtra("back") != null && md == 0) dash.demoBackRide();
        if (getIntent().getStringExtra("voicetest") != null) {
            Voice.testWav = new java.io.File(android.os.Environment.getExternalStorageDirectory(), "NCT/voix-test.wav").getAbsolutePath();
            demoH.post(new Runnable() { @Override public void run() {
                if (voice.nct == 3) {
                    voice.say("C'est parti. Retour prévu à 12:00. Demi-tour dans 15 min : maison à 21 km. Dans 300 mètres, tourne à droite. Mange 30 g. Tour 3 : 5 min 12, 245 W, 32 km/h.", true);
                    voice.say("Fais demi-tour maintenant.", false);
                } else { android.util.Log.i("NCT-VOIX", voice.statusTxt()); demoH.postDelayed(this, 2000); }
            } });
        }
        String al = getIntent().getStringExtra("alert");
        if (al != null) dash.demoAlert(al);
        if (md == 8) { dash.quiet = false; sim.state = "pause"; dash.onSample(sim.step()); }
        demoH.post(new Runnable() { @Override public void run() { sample(sim.step()); demoH.postDelayed(this, 1000); } });
    }

    private void showError(String msg) {
        errorScreen = true;
        android.widget.ScrollView sv = new android.widget.ScrollView(this);
        android.widget.TextView tv = new android.widget.TextView(this);
        tv.setText(msg); tv.setTextColor(0xFFEEF3F7); tv.setTextSize(11); tv.setPadding(20, 30, 20, 30);
        tv.setOnClickListener(v -> recreate());
        sv.setBackgroundColor(0xFF090E14); sv.addView(tv);
        setContentView(sv);
    }

    private void askPermissions() {
        String[] perms = {Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.WRITE_EXTERNAL_STORAGE};
        List<String> need = new ArrayList<>();
        for (String p : perms) if (checkSelfPermission(p) != PackageManager.PERMISSION_GRANTED) need.add(p);
        if (need.isEmpty()) ride.start();
        else requestPermissions(need.toArray(new String[0]), 1);
    }

    @Override public void onRequestPermissionsResult(int rc, String[] p, int[] r) {
        if (ride != null) ride.restartSensors();
    }

    @Override protected void onResume() {
        super.onResume();
        immersive();
        if (ride != null) {
            ride.attach(this);
            if (resumedOnce && sim == null) ride.recover(true); // retour de veille : on relance tout
            resumedOnce = true;
        }
    }
    private boolean resumedOnce;

    @Override public void onWindowFocusChanged(boolean f) { super.onWindowFocusChanged(f); if (f) immersive(); }

    private void immersive() {
        // barre d'état visible (accès au volet Android), barre de navigation masquée
        getWindow().clearFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN);
        getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
                | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION | View.SYSTEM_UI_FLAG_LAYOUT_STABLE);
    }

    @Override protected void onDestroy() {
        demoH.removeCallbacksAndMessages(null);
        if (map != null) map.destroy();
        if (ride != null) ride.detach(this);
        super.onDestroy();
    }

    // ------------------------------------------------------------ boutons physiques

    @Override public boolean onKeyDown(int code, KeyEvent e) {
        if (code == KeyEvent.KEYCODE_POWER) return super.onKeyDown(code, e);
        if (errorScreen) { recreate(); return true; }
        if (e.getRepeatCount() > 0) return true;
        if (learning) { dash.onKey(code); return true; }
        if (sim != null) {
            String a = actionFor(code);
            if ("startstop".equals(a)) { sim.state = sim.state.equals("rec") ? "pause" : "rec"; return true; }
            if (a != null && !"lap".equals(a)) { dash.button(a); return true; }
            if ("lap".equals(a)) { dash.newLapQuiet(); return true; }
        }
        String action = actionFor(code);
        if (action != null) { dash.button(action); return true; }
        if (code == KeyEvent.KEYCODE_BACK) return super.onKeyDown(code, e);
        dash.onKey(code); // touche inconnue : signalée à l'écran
        return true;
    }

    @Override public boolean onKeyUp(int code, KeyEvent e) {
        if (code == KeyEvent.KEYCODE_POWER || errorScreen) return super.onKeyUp(code, e);
        if (code == KeyEvent.KEYCODE_BACK && !learning && actionFor(code) == null) return super.onKeyUp(code, e);
        return true;
    }

    @Override public void onBackPressed() {
        // on ne quitte pas pendant une sortie
        if (ride != null && !ride.state.equals("idle")) { dash.toast("SORTIE EN COURS", Dash.AMBER); return; }
        super.onBackPressed();
    }

    private String actionFor(int code) {
        String map = keys.getString("map", "");
        if (map.isEmpty()) {
            switch (code) {
                case KeyEvent.KEYCODE_PAGE_DOWN: case KeyEvent.KEYCODE_DPAD_DOWN: case KeyEvent.KEYCODE_DPAD_RIGHT: case KeyEvent.KEYCODE_VOLUME_DOWN: return "next";
                case KeyEvent.KEYCODE_PAGE_UP: case KeyEvent.KEYCODE_DPAD_UP: case KeyEvent.KEYCODE_DPAD_LEFT: case KeyEvent.KEYCODE_VOLUME_UP: return "prev";
                case KeyEvent.KEYCODE_ENTER: case KeyEvent.KEYCODE_DPAD_CENTER: case KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE: return "startstop";
                default: return null;
            }
        }
        try {
            JSONObject o = new JSONObject(map);
            return o.has(String.valueOf(code)) ? o.getString(String.valueOf(code)) : null;
        } catch (Exception ex) { return null; }
    }

    // ------------------------------------------------------------ Ride.Ui

    @Override public void sample(Ride.Sample s) {
        if (route != null && s.sGps && !Double.isNaN(s.lat) && !freezeRoute) route.update(s.lat, s.lon);
        if (sim == null && strava != null && System.currentTimeMillis() - lastRetry > 10 * 60000L) { lastRetry = System.currentTimeMillis(); strava.retryPending(() -> {}); }
        if (dash != null) dash.onSample(s);
        if (map != null) map.update(s);
        if (wind != null && sim == null) wind.maybeRefresh(Double.isNaN(s.lat) ? 49.096 : s.lat, Double.isNaN(s.lon) ? 0.416 : s.lon);
    }

    @Override public void event(String kind, String text) {
        if (dash != null) dash.sensorEvent(text, !text.startsWith("✕"));
    }

    // ------------------------------------------------------------ Dash.Host

    private final Handler soundH = new Handler();
    private int savedVol = -1;

    @Override public boolean radarSound() { return cfg.getBoolean("radarSound", true); }
    @Override public void setRadarSound(boolean on) { cfg.edit().putBoolean("radarSound", on).apply(); }
    @Override public void saveCda(double cda) { cfg.edit().putFloat("cda", (float) cda).apply(); }

    @Override public void radarClear() { if (radarSound()) playAlarm(clearId, 900); }
    @Override public void radarBeep() { if (radarSound()) playAlarm(radarId, 900); }
    // ------------------------------------------------------------ Strava
    private StravaSync strava;

    @Override public StravaSync strava() { return strava; }

    @Override public void stravaOpen() {
        if (!strava.connected()) { stravaSetup(); return; }   // codes à saisir ou à corriger, puis autorisation
        dash.openStrava();
    }

    /** saisie de l'ID client et du secret client de l'appli API Strava */
    @Override public void stravaSetup() {
        android.widget.LinearLayout box = new android.widget.LinearLayout(this);
        box.setOrientation(android.widget.LinearLayout.VERTICAL);
        box.setPadding(48, 24, 48, 0);
        android.widget.TextView info = new android.widget.TextView(this);
        info.setText("Strava → Paramètres → Mon application API.\nDomaine de rappel : localhost");
        final android.widget.EditText id = new android.widget.EditText(this);
        id.setHint("ID client"); id.setInputType(android.text.InputType.TYPE_CLASS_NUMBER); id.setText(strava.clientId());
        final android.widget.EditText sec = new android.widget.EditText(this);
        sec.setHint("Secret client"); sec.setSingleLine(true); sec.setText(strava.secret());
        sec.setInputType(android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD);
        box.addView(info); box.addView(id); box.addView(sec);
        new android.app.AlertDialog.Builder(this)
                .setTitle("Connecter Strava")
                .setView(box)
                .setNegativeButton("Annuler", null)
                .setPositiveButton("Connecter", (d, w) -> {
                    String a = id.getText().toString().trim(), b = sec.getText().toString().trim();
                    if (a.isEmpty() || b.isEmpty()) { dash.toast("ID ET SECRET REQUIS", Dash.ORANGE); return; }
                    strava.setCredentials(a, b);
                    stravaAuthorize();
                }).show();
    }

    @Override public void stravaAuthorize() {
        String url = strava.startAuth();
        android.content.Intent i = new android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(url));
        i.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK);
        try { i.setPackage("com.android.chrome"); startActivity(i); }
        catch (Exception e) {
            try { i.setPackage(null); startActivity(i); } catch (Exception e2) { dash.toast("AUCUN NAVIGATEUR", Dash.ORANGE); }
        }
    }

    @Override public void stravaDisconnect() { strava.disconnect(); }

    // envoi des sorties
    @Override public boolean uploadAuto() { return cfg.getBoolean("uploadAuto", true); }
    @Override public void setUploadAuto(boolean on) { cfg.edit().putBoolean("uploadAuto", on).apply(); }
    @Override public void stravaSend(String name) {
        if (sim != null) { strava.upStatus = "Envoyée sur Strava ✓"; return; }
        java.io.File f = name == null ? null : new java.io.File(new java.io.File(android.os.Environment.getExternalStorageDirectory(), "NCT"), new java.io.File(name).getName());
        strava.upload(f, () -> dash.invalidate());
    }
    private static Voice voice;
    @Override public void say(String text, boolean urgent) { if (voice != null) voice.say(text, urgent); }
    @Override public void voiceRetry() {}
    @Override public boolean voiceReady() { return voice != null && voice.canSpeak(); }
    @Override public void voiceVolume() { if (voice != null) voice.volumeChanged(); }
    @Override public String voiceStatus() { return voice == null ? "voix indisponible" : voice.statusTxt(); }

    @Override public void afterRide(String name) {
        Opts.setBackBy(0);
        strava.upStatus = "";
        if (name != null && strava.canUpload() && uploadAuto()) stravaSend(name);
    }
    private long lastRetry;

    /** Strava rouvre l'appli après « Autoriser » */
    @Override protected void onNewIntent(android.content.Intent i) {
        super.onNewIntent(i);
        stravaReturn(i);
    }

    private void stravaReturn(android.content.Intent i) {
        if (i == null || i.getData() == null || !"nctcompteur".equals(i.getData().getScheme()) || strava == null) return;
        dash.toast("CONNEXION À STRAVA…", Dash.CYAN);
        strava.handleCallback(i.getData().toString(), () -> {
            if (strava.connected()) { dash.toast("STRAVA CONNECTÉ ✓", Dash.CYAN); dash.openStrava(); }
            else stravaError(strava.status);
        });
    }

    /** affiche l'erreur Strava en entier (un toast la couperait) */
    private void stravaError(String msg) {
        try {
            new android.app.AlertDialog.Builder(this).setTitle("Strava").setMessage(msg).setPositiveButton("OK", null).show();
        } catch (Exception e) { dash.toast("STRAVA : ERREUR", Dash.ORANGE); }
    }

    // ------------------------------------------------------------ parcours
    private Route route;
    private boolean freezeRoute;   // démo : fige l'état hors parcours

    @Override public Route route() { return route; }
    @Override public java.util.List<java.io.File> routeFiles() { return Route.files(); }
    @Override public String loadRoute(java.io.File f, boolean rev) {
        try {
            Route r = Route.load(f);
            if (rev) r = r.reversed();
            route = r;
            cfg.edit().putString("route", f.getAbsolutePath()).putBoolean("routeRev", rev).apply();
            if (map != null) map.setRoute(r);
            return null;
        } catch (Throwable e) { return e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage(); }
    }
    @Override public void clearRoute() {
        route = null; cfg.edit().remove("route").apply();
        if (map != null) map.setRoute(null);
    }

    private void restoreRoute() {
        String p = cfg.getString("route", null);
        if (p == null) return;
        java.io.File f = new java.io.File(p);
        if (!f.exists()) { cfg.edit().remove("route").apply(); return; }
        try { route = Route.load(f); if (cfg.getBoolean("routeRev", false)) route = route.reversed(); if (map != null) map.setRoute(route); } catch (Throwable ignored) {}
    }

    @Override public void alertBeep(boolean critical) { playAlarm(critical ? radarId : clearId, 900); }
    @Override public Wind forecast() { return wind; }
    @Override public android.content.SharedPreferences alertPrefs() { return getSharedPreferences("alerts", MODE_PRIVATE); }
    @Override public int[] sensorBat() {
        if (sim != null || ride == null || ride.ble == null) return null;
        return new int[]{ride.ble.pwr.connected ? ride.ble.pwr.bat : -1, ride.ble.hr.connected ? ride.ble.hr.bat : -1, ride.ble.radar.connected ? ride.ble.radar.bat : -1};
    }

    /** joue un son d'alerte au volume max, indépendamment du volume du compteur */
    private void playAlarm(int id, long ms) {
        if (sounds == null) return;
        try {
            android.media.AudioManager am = (android.media.AudioManager) getSystemService(AUDIO_SERVICE);
            int max = am.getStreamMaxVolume(android.media.AudioManager.STREAM_ALARM);
            if (savedVol < 0) savedVol = am.getStreamVolume(android.media.AudioManager.STREAM_ALARM);
            am.setStreamVolume(android.media.AudioManager.STREAM_ALARM, max, 0);
            soundH.removeCallbacksAndMessages(null);
            soundH.postDelayed(() -> {
                try { if (savedVol >= 0) am.setStreamVolume(android.media.AudioManager.STREAM_ALARM, savedVol, 0); } catch (Exception ignored) {}
                savedVol = -1;
            }, ms);
        } catch (Exception ignored) {}
        sounds.play(id, 1f, 1f, 1, 0, 1f);
    }

    @Override public String radarDebug() {
        if (sim != null || ride == null || ride.ble.radarRaw.isEmpty()) return "";
        long age = (System.currentTimeMillis() - ride.ble.radarT) / 1000;
        return "Radar (données brutes, il y a " + age + " s) : " + ride.ble.radarRaw;
    }


    @Override public void startStop() {
        if (sim != null) { sim.state = sim.state.equals("rec") ? "pause" : "rec"; sample(sim.step()); return; }
        ride.startStop();
    }
    @Override public boolean blockSleep() { return cfg.getBoolean("blockSleep", true); }
    @Override public void setBlockSleep(boolean on) { cfg.edit().putBoolean("blockSleep", on).apply(); }
    @Override public void discardRide() { Opts.setBackBy(0); if (map != null) map.clearTrack(); if (sim == null) ride.discard(); }
    @Override public void lap() { ride.lap(); }
    @Override public String finishRide() {
        if (map != null) map.clearTrack();
        return sim != null ? "2026-11-08_16-10_NCT.fit" : ride.finish();
    }
    @Override public void setLearning(boolean on) { learning = on; }
    @Override public java.util.List<Ble.Found> sensorList() {
        java.util.List<Ble.Found> l = new java.util.ArrayList<>();
        if (sim != null) {
            String[][] demo = {{"pwr", "Quarq DZero 41234"}, {"hr", "HRM-Pro:552310"}, {"pwr", "ASSIOMA48211R"}, {"csc", "Wahoo SPEED 1A2B"}};
            for (int i = 0; i < demo.length; i++) {
                Ble.Found f = new Ble.Found(); f.type = demo[i][0]; f.name = demo[i][1]; f.addr = "00:00:00:00:00:0" + i;
                f.seen = System.currentTimeMillis(); l.add(f);
            }
            return l;
        }
        l.addAll(ride.ble.found.values());
        // capteurs enregistrés d'abord, puis par type
        java.util.Collections.sort(l, (a, b) -> {
            int sa = sensorStatus(a).isEmpty() ? 1 : 0, sb = sensorStatus(b).isEmpty() ? 1 : 0;
            if (sa != sb) return sa - sb;
            return a.type.compareTo(b.type);
        });
        return l;
    }

    @Override public String sensorStatus(Ble.Found f) {
        if (sim != null) return f.addr.endsWith("0") || f.addr.endsWith("1") ? "on" : "";
        if (!f.addr.equals(ride.ble.saved(f.type))) return "";
        Ble.Link l = ride.ble.linkFor(f.type);
        return l.connected ? "on" : "saved";
    }

    @Override public void toggleSensor(Ble.Found f) {
        if (sim != null) return;
        if (sensorStatus(f).isEmpty()) ride.ble.pair(f); else ride.ble.unpair(f.type);
    }

    @Override public void setKeepScanning(boolean on) { if (sim == null) ride.ble.setKeepScanning(on); }

    @Override public void saveCfg(int ftp, int hrMax, double weight) {
        cfg.edit().putInt("ftp", ftp).putInt("hrMax", hrMax).putFloat("weight", (float) weight).apply();
    }

    private boolean simAuto = true;
    @Override public boolean autoPause() { return sim != null ? simAuto : ride.autoPause; }
    @Override public void setAutoPause(boolean on) {
        if (sim != null) { simAuto = on; return; }
        ride.autoPause = on; cfg.edit().putBoolean("autopause", on).apply();
    }

    @Override public float[] wind() {
        if (sim != null) return new float[]{315, 22, 31, 8, 11, 6};
        return wind == null ? null : wind.now();
    }

    @Override public float[] mapPos() { return map == null ? null : map.positionPx(); }
    @Override public void mapExplore(boolean on) { if (map != null) map.setExplore(on); }

    @Override public java.util.List<JSONObject> rides() {
        java.util.List<JSONObject> l = new java.util.ArrayList<>();
        if (sim != null) {
            long now = System.currentTimeMillis();
            double[][] d = {{0, 3000, 19960, 551, 281, 105}, {2, 8040, 62400, 610, 231, 118}, {3, 3700, 31200, 210, 248, 66}, {6, 7200, 58100, 820, 225, 124}};
            for (double[] x : d) {
                try {
                    JSONObject r = new JSONObject();
                    r.put("t", now - (long) (x[0] * 86400000L) - 3600000L); r.put("dur", (long) x[1]); r.put("dist", x[2]);
                    r.put("dplus", x[3]); r.put("np", x[4]); r.put("tss", x[5]); l.add(r);
                } catch (Exception ignored) {}
            }
            return l;
        }
        try {
            org.json.JSONArray a = new org.json.JSONArray(cfg.getString("rides", "[]"));
            for (int i = a.length() - 1; i >= 0; i--) l.add(a.getJSONObject(i)); // plus récentes d'abord
        } catch (Exception ignored) {}
        return l;
    }

    @Override public void saveRide(JSONObject r) {
        if (sim != null) return;
        try {
            org.json.JSONArray a = new org.json.JSONArray(cfg.getString("rides", "[]"));
            a.put(r);
            org.json.JSONArray keep = new org.json.JSONArray();
            for (int i = Math.max(0, a.length() - 300); i < a.length(); i++) keep.put(a.get(i));
            cfg.edit().putString("rides", keep.toString()).apply();
        } catch (Exception ignored) {}
    }

    @Override public boolean mapReady() { return map != null && map.ready; }
    @Override public String mapInfo() { return map == null ? "" : map.info; }
    @Override public void setMapVisible(boolean on) { if (map != null) map.setVisible(on); }
    @Override public void mapZoom(int d) { if (map != null) map.zoom(d); }
    @Override public void setMapStandard(boolean std) {
        cfg.edit().putBoolean("mapStd", std).apply();
        MapHolder.standardStyle = std;
        if (map != null) map.applyTheme();
    }
    @Override public void mapShowRoute() { if (map != null && route != null) map.showRoute(route); }
    @Override public long mapIdleMs() { return map == null ? 0 : map.idleMs(); }
    @Override public void mapTransform(float px, float py, float rot) { if (map != null) map.transform(px, py, rot); }

    @Override public void openSettings(String action) {
        try { startActivity(new android.content.Intent(action)); }
        catch (Exception e) { openAndroidSettings(); }
    }

    @Override public int brightness() { return cfg.getInt("bright", -1); }

    @Override public void setBrightness(int pct) {
        cfg.edit().putInt("bright", pct).apply();
        applyBrightness();
    }

    private void applyBrightness() {
        int b = cfg.getInt("bright", -1);
        WindowManager.LayoutParams lp = getWindow().getAttributes();
        lp.screenBrightness = b < 0 ? WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE : b / 100f;
        getWindow().setAttributes(lp);
    }

    @Override public void openAndroidSettings() {
        try { startActivity(new android.content.Intent(android.provider.Settings.ACTION_SETTINGS)); }
        catch (Exception e) { dash.toast("PARAMÈTRES INDISPONIBLES", Dash.ORANGE); }
    }

    private android.widget.FrameLayout root;

    @Override public void setLight(boolean light) {
        cfg.edit().putBoolean("light", light).apply();
        Dash.applyTheme(light);
        if (root != null) root.setBackgroundColor(Dash.BG);
        if (map != null) map.applyTheme();
        dash.themeChanged();
    }

    @Override public void quitApp() {
        if (ride != null) ride.ble.stop();
        try { stopService(new android.content.Intent(this, RideService.class)); } catch (Exception ignored) {}
        finishAndRemoveTask();
        android.os.Process.killProcess(android.os.Process.myPid());
    }

    @Override public void saveKeyMap(Map<Integer, String> map) {
        try {
            JSONObject o = new JSONObject();
            for (Map.Entry<Integer, String> en : map.entrySet()) o.put(String.valueOf(en.getKey()), en.getValue());
            keys.edit().putString("map", o.toString()).apply();
        } catch (Exception ignored) {}
    }
}
