package fr.nct.compteur;

import android.content.Context;
import android.media.AudioAttributes;
import android.media.AudioManager;
import android.speech.tts.TextToSpeech;
import android.speech.tts.UtteranceProgressListener;

import java.util.Locale;

/** Le compteur qui parle : synthèse vocale d'Android en français, jouée fort sur le haut-parleur. */
public class Voice {
    /** 0 pas encore prête, 1 OK, -1 pas de moteur, -2 pas de voix française */
    public int status = 0;
    private TextToSpeech tts;
    private final AudioManager am;
    private int savedVol = -1, pending = 0;
    private String queued;

    public Voice(Context ctx) {
        am = (AudioManager) ctx.getSystemService(Context.AUDIO_SERVICE);
        try {
            tts = new TextToSpeech(ctx.getApplicationContext(), st -> {
                if (st != TextToSpeech.SUCCESS) { status = -1; return; }
                int r = tts.setLanguage(Locale.FRANCE);
                if (r == TextToSpeech.LANG_MISSING_DATA || r == TextToSpeech.LANG_NOT_SUPPORTED) { status = -2; return; }
                tts.setSpeechRate(1.05f);
                tts.setAudioAttributes(new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build());
                tts.setOnUtteranceProgressListener(new UtteranceProgressListener() {
                    @Override public void onStart(String id) {}
                    @Override public void onDone(String id) { done(); }
                    @Override public void onError(String id) { done(); }
                });
                status = 1;
                if (queued != null) { say(queued, true); queued = null; }
            });
        } catch (Exception e) { status = -1; }
    }

    public String statusTxt() {
        return status == 1 ? "voix française prête" : status == 0 ? "préparation de la voix…" : status == -2 ? "pas de français : installe le français dans eSpeak" : "aucune voix : installe eSpeak (F-Droid)";
    }

    /** urgent = coupe ce qui est en train d'être dit */
    public synchronized void say(String text, boolean urgent) {
        if (text == null || text.trim().isEmpty()) return;
        if (status == 0) { queued = text; return; }
        if (status != 1) return;
        try {
            if (savedVol < 0) {
                savedVol = am.getStreamVolume(AudioManager.STREAM_ALARM);
                am.setStreamVolume(AudioManager.STREAM_ALARM, am.getStreamMaxVolume(AudioManager.STREAM_ALARM), 0);
            }
            pending++;
            tts.speak(spoken(text), urgent ? TextToSpeech.QUEUE_FLUSH : TextToSpeech.QUEUE_ADD, null, "nct" + System.nanoTime());
        } catch (Exception ignored) {}
    }

    private synchronized void done() {
        pending = Math.max(0, pending - 1);
        if (pending == 0 && !tts.isSpeaking() && savedVol >= 0) {
            try { am.setStreamVolume(AudioManager.STREAM_ALARM, savedVol, 0); } catch (Exception ignored) {}
            savedVol = -1;
        }
    }

    public void shutdown() { try { if (tts != null) tts.shutdown(); } catch (Exception ignored) {} }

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
        t = t.replaceAll("(\\d{1,2}):00\\b", "$1 heures").replaceAll("(\\d{1,2}):(\\d{2})\\b", "$1 heures $2");
        t = t.replaceAll("(\\d) ?%", "$1 pour cent").replaceAll("(\\d) ?°c", "$1 degrés");
        t = t.replace("w'bal", "réserve").replace(" fc ", " fréquence cardiaque ").replace("1/2", "un demi").replace("1/4", "un quart");
        return t;
    }
}
