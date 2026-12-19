package fr.nct.compteur;

import android.content.Context;
import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioManager;
import android.media.AudioTrack;
import android.os.Build;
import android.speech.tts.TextToSpeech;
import android.util.Log;

import com.k2fsa.sherpa.onnx.GeneratedAudio;
import com.k2fsa.sherpa.onnx.LibraryLoader;
import com.k2fsa.sherpa.onnx.OfflineTts;
import com.k2fsa.sherpa.onnx.OfflineTtsConfig;
import com.k2fsa.sherpa.onnx.OfflineTtsModelConfig;
import com.k2fsa.sherpa.onnx.OfflineTtsVitsModelConfig;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.ArrayDeque;
import java.util.Locale;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/**
 * Le compteur qui parle. Voix NCT intégrée (moteur sherpa-onnx + voix Piper française, sans réseau),
 * téléchargée une seule fois par l'appli au premier lancement en wifi. En secours : la synthèse vocale d'Android.
 */
public class Voice {
    static final String TAG = "NCT-VOIX";
    static final String PACK = "voix-1";
    static final String BASE = "https://github.com/cedricg21-a11y/nct-compteur/releases/download/" + PACK + "/";
    static final String MODEL_ZIP = "nct-voix-modele-siwis.zip";

    /** état de la voix NCT : 0 absente, 1 téléchargement, 2 chargement, 3 prête, -1 erreur */
    public volatile int nct = 0;
    public volatile int dlPct = 0;
    public volatile String err = "";
    /** voix d'Android (secours) : 0 en attente, 1 OK, -1 pas de moteur, -2 pas de français */
    public volatile int sys = 0;

    private final Context ctx;
    private final AudioManager am;
    private final File dir;
    private OfflineTts tts;
    private TextToSpeech atts;
    private AudioTrack track;
    private long framesWritten;
    private int savedVol = -1;
    private final ArrayDeque<String> queue = new ArrayDeque<>();
    private volatile boolean cancel;
    public static volatile String testWav;     // démo : enregistre la première phrase dans ce fichier

    public Voice(Context c) {
        ctx = c.getApplicationContext();
        am = (AudioManager) ctx.getSystemService(Context.AUDIO_SERVICE);
        dir = new File(ctx.getFilesDir(), "voix");
        Thread w = new Thread(this::loop, "nct-voix");
        w.setDaemon(true);
        w.start();
        try {
            atts = new TextToSpeech(ctx, st -> {
                if (st != TextToSpeech.SUCCESS) { sys = -1; return; }
                int r = atts.setLanguage(Locale.FRANCE);
                sys = r == TextToSpeech.LANG_MISSING_DATA || r == TextToSpeech.LANG_NOT_SUPPORTED ? -2 : 1;
                if (sys == 1) atts.setAudioAttributes(new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build());
            });
        } catch (Throwable e) { sys = -1; }
    }

    public String statusTxt() {
        switch (nct) {
            case 3: return "voix NCT prête";
            case 2: return "préparation de la voix NCT…";
            case 1: return "téléchargement de la voix NCT · " + dlPct + " %";
            case -1: return "voix NCT : " + err;
            default: return "voix NCT à télécharger : connecte le wifi";
        }
    }

    public boolean canSpeak() { return nct == 3 || sys == 1; }

    // ------------------------------------------------------------------ parler
    /** urgent = coupe ce qui est en train d'être dit */
    public void say(String text, boolean urgent) {
        if (text == null || text.trim().isEmpty()) return;
        String t = spoken(text);
        if (nct == 3) {
            synchronized (queue) {
                if (urgent) { queue.clear(); cancel = true; flushTrack(); }
                if (queue.size() < 6) queue.add(t);
                queue.notifyAll();
            }
        } else if (sys == 1) {
            try {
                louder();
                atts.speak(t, urgent ? TextToSpeech.QUEUE_FLUSH : TextToSpeech.QUEUE_ADD, null, "nct" + System.nanoTime());
                new android.os.Handler(ctx.getMainLooper()).postDelayed(this::restoreIfIdle, 8000);
            } catch (Exception ignored) {}
        }
    }

    private void loop() {
        prepare();
        while (true) {
            String t;
            synchronized (queue) {
                while (queue.isEmpty()) {
                    try { queue.wait(1500); } catch (InterruptedException e) { return; }
                    if (queue.isEmpty()) restoreIfIdle();
                }
                t = queue.poll();
                cancel = false;
            }
            speakNow(t);
        }
    }

    /** phrase par phrase : la première est dite pendant que la suivante se calcule */
    private void speakNow(String text) {
        for (String part : text.split("(?<=[.!?:;])\\s+")) {
            if (cancel) return;
            if (!part.trim().isEmpty()) speakPart(part);
        }
    }

    private void speakPart(String text) {
        try {
            long t0 = System.currentTimeMillis();
            AudioTrack tr = track();
            louder();
            final boolean[] first = {true};
            GeneratedAudio a = tts.generateWithCallback(text, Opts.voiceSid(), 1.0f, samples -> {
                if (cancel) return 0;
                if (first[0]) { first[0] = false; Log.i(TAG, "1re phrase prête en " + (System.currentTimeMillis() - t0) + " ms"); }
                write(tr, samples);
                return 1;
            });
            long ms = a == null ? 0 : a.getSamples().length * 1000L / Math.max(1, a.getSampleRate());
            Log.i(TAG, "« " + text + " » : calcul " + (System.currentTimeMillis() - t0) + " ms pour " + ms + " ms de son");
            String tw = testWav;
            if (tw != null && a != null) { testWav = null; a.save(tw); Log.i(TAG, "enregistré " + tw); }
        } catch (Throwable e) { Log.e(TAG, "synthèse", e); }
    }

    private AudioTrack track() {
        if (track != null) return track;
        int sr = tts.getSampleRate();
        track = new AudioTrack.Builder()
                .setAudioAttributes(new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build())
                .setAudioFormat(new AudioFormat.Builder().setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setSampleRate(sr).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build())
                .setBufferSizeInBytes(sr * 2 * 20)
                .setTransferMode(AudioTrack.MODE_STREAM).build();
        track.play();
        return track;
    }

    private void write(AudioTrack tr, float[] f) {
        float gain = Opts.voiceGain();
        short[] s = new short[f.length];
        for (int i = 0; i < f.length; i++) {
            float v = f[i] * gain;                          // plus fort : on roule dans le vent
            if (v > .9f) v = .9f + .1f * (float) Math.tanh((v - .9f) * 10);       // écrêtage doux
            else if (v < -.9f) v = -.9f - .1f * (float) Math.tanh((-v - .9f) * 10);
            s[i] = (short) (v * 32767);
        }
        if (tr.getPlayState() != AudioTrack.PLAYSTATE_PLAYING) tr.play();
        tr.write(s, 0, s.length);
        framesWritten += s.length;
    }

    private void flushTrack() {
        AudioTrack tr = track;
        if (tr == null) return;
        try { tr.pause(); tr.flush(); tr.play(); framesWritten = tr.getPlaybackHeadPosition() & 0xFFFFFFFFL; } catch (Exception ignored) {}
    }

    /** le volume vient de changer : on le réapplique tout de suite */
    public synchronized void volumeChanged() {
        if (savedVol < 0) return;
        int mx = am.getStreamMaxVolume(AudioManager.STREAM_ALARM);
        try { am.setStreamVolume(AudioManager.STREAM_ALARM, Math.max(1, Math.round(mx * Opts.VOICE_VOL_F[Opts.voiceVolI()])), 0); } catch (Exception ignored) {}
    }

    private synchronized void louder() {
        try {
            if (savedVol < 0) {
                savedVol = am.getStreamVolume(AudioManager.STREAM_ALARM);
                int mx = am.getStreamMaxVolume(AudioManager.STREAM_ALARM);
                am.setStreamVolume(AudioManager.STREAM_ALARM, Math.max(1, Math.round(mx * Opts.VOICE_VOL_F[Opts.voiceVolI()])), 0);
            }
        } catch (Exception ignored) {}
    }

    private synchronized void restoreIfIdle() {
        if (savedVol < 0) return;
        boolean busy = (atts != null && sys == 1 && atts.isSpeaking())
                || (track != null && (track.getPlaybackHeadPosition() & 0xFFFFFFFFL) < framesWritten);
        if (busy) return;
        try { am.setStreamVolume(AudioManager.STREAM_ALARM, savedVol, 0); } catch (Exception ignored) {}
        savedVol = -1;
    }

    // ------------------------------------------------------------------ installation de la voix NCT
    private void prepare() {
        while (true) {
            try {
                if (!new File(dir, "ok-" + PACK).exists()) { nct = 1; download(); }
                nct = 2;
                LibraryLoader.dir = dir.getAbsolutePath();
                OfflineTtsVitsModelConfig vits = OfflineTtsVitsModelConfig.builder()
                        .setModel(new File(dir, "model.onnx").getAbsolutePath())
                        .setTokens(new File(dir, "tokens.txt").getAbsolutePath())
                        .setDataDir(new File(dir, "espeak-ng-data").getAbsolutePath()).build();
                int th = Math.max(1, Math.min(4, Runtime.getRuntime().availableProcessors()));
                OfflineTtsModelConfig mc = OfflineTtsModelConfig.builder().setVits(vits).setNumThreads(th).setDebug(false).build();
                long t0 = System.currentTimeMillis();
                tts = new OfflineTts(OfflineTtsConfig.builder().setModel(mc).setMaxNumSentences(1).build());
                Log.i(TAG, "voix NCT chargée en " + (System.currentTimeMillis() - t0) + " ms, " + th + " cœurs, " + abi());
                nct = 3;
                return;
            } catch (Throwable e) {
                Log.e(TAG, "voix NCT", e);
                String m = e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage();
                err = m.contains("Unable to resolve") || m.contains("timeout") || m.contains("failed to connect") ? "pas de connexion, nouvel essai bientôt" : m.length() > 40 ? m.substring(0, 40) : m;
                nct = -1;
                try { Thread.sleep(60000L); } catch (InterruptedException ie) { return; }
            }
        }
    }

    private static String abi() {
        for (String a : Build.SUPPORTED_ABIS) if (a.equals("arm64-v8a") || a.equals("armeabi-v7a") || a.equals("x86") || a.equals("x86_64")) return a;
        return "armeabi-v7a";
    }

    private void download() throws Exception {
        dir.mkdirs();
        final long[] libSize = {0};
        unzip(BASE + "nct-voix-libs-" + abi() + ".zip", dir, (done, total) -> {
            libSize[0] = total;
            dlPct = (int) Math.min(99, done * 100 / Math.max(1, total + 72_000_000L));
        });
        unzip(BASE + MODEL_ZIP, dir, (done, total) ->
                dlPct = (int) Math.min(99, (libSize[0] + done) * 100 / Math.max(1, libSize[0] + total)));
        new File(dir, "ok-" + PACK).createNewFile();
        dlPct = 100;
    }

    interface Progress { void at(long done, long total); }

    private static void unzip(String url, File dest, Progress p) throws Exception {
        HttpURLConnection c = null;
        for (int hop = 0; hop < 5; hop++) {          // GitHub redirige vers son stockage
            c = (HttpURLConnection) new URL(url).openConnection();
            c.setInstanceFollowRedirects(false);
            c.setConnectTimeout(15000); c.setReadTimeout(30000);
            int code = c.getResponseCode();
            if (code / 100 == 3) { url = c.getHeaderField("Location"); c.disconnect(); continue; }
            if (code != 200) throw new Exception("HTTP " + code);
            break;
        }
        final long total = c.getContentLengthLong();
        final long[] done = {0};
        InputStream counted = new java.io.FilterInputStream(c.getInputStream()) {
            @Override public int read(byte[] b, int o, int l) throws java.io.IOException {
                int n = super.read(b, o, l);
                if (n > 0) { done[0] += n; p.at(done[0], total); }
                return n;
            }
        };
        try (ZipInputStream z = new ZipInputStream(new java.io.BufferedInputStream(counted, 1 << 16))) {
            ZipEntry e; byte[] buf = new byte[1 << 16];
            String root = dest.getCanonicalPath();
            while ((e = z.getNextEntry()) != null) {
                File f = new File(dest, e.getName());
                if (!f.getCanonicalPath().startsWith(root)) continue;
                if (e.isDirectory()) { f.mkdirs(); continue; }
                f.getParentFile().mkdirs();
                File tmp = new File(f.getPath() + ".part");
                try (FileOutputStream o = new FileOutputStream(tmp)) { int n; while ((n = z.read(buf)) > 0) o.write(buf, 0, n); }
                if (!tmp.renameTo(f)) throw new Exception("écriture impossible");
            }
        } finally { c.disconnect(); }
    }

    public void shutdown() { try { if (atts != null) atts.shutdown(); } catch (Exception ignored) {} }

    // ------------------------------------------------------------------ texte
    /** texte d'écran (majuscules, unités abrégées) → phrase prononçable */
    static String spoken(String s) {
        String t = s.replace('·', ',').replace("…", ".").replace("≈", "environ ").replace("⚠", "")
                .replaceAll("[↑↗→↘↓↙←↖›‹]", "");
        t = t.toLowerCase(Locale.FRANCE);
        t = t.replaceAll("(\\d+),(\\d) km\\b", "$1 virgule $2 kilomètres");
        t = t.replaceAll("\\bkm/h\\b", "kilomètres heure").replaceAll("(\\d) ?km\\b", "$1 kilomètres").replaceAll("\\bkm\\b", "kilomètres");
        t = t.replaceAll("(\\d) ?m\\b", "$1 mètres");
        t = t.replaceAll("(\\d) ?w\\b", "$1 watts");
        t = t.replaceAll("(\\d) ?g\\b", "$1 grammes");
        t = t.replaceAll("(\\d) ?ml\\b", "$1 millilitres");
        t = t.replaceAll("(\\d) ?min\\b", "$1 minutes");
        t = t.replaceAll("(\\d+) h (\\d+)", "$1 heures $2").replaceAll("(\\d+) h\\b", "$1 heures");
        t = t.replaceAll("\\b12:00\\b", "midi").replaceAll("\\b00:00\\b", "minuit");
        t = t.replaceAll("(\\d{1,2}):00\\b", "$1 heures").replaceAll("(\\d{1,2}):(\\d{2})\\b", "$1 heures $2");
        t = t.replaceAll("(\\d) ?%", "$1 pour cent").replaceAll("(\\d) ?°c", "$1 degrés");
        t = t.replace("w'bal", "réserve").replace(" fc ", " fréquence cardiaque ").replace("1/2", "un demi").replace("1/4", "un quart");
        t = t.replaceAll("\\bif (\\d)", "intensité $1");
        return t;
    }
}
