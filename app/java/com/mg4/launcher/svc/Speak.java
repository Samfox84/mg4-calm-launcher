package com.mg4.launcher.svc;

import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.speech.tts.TextToSpeech;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Lettura ad alta voce (text-to-speech) dei messaggi WhatsApp, al tocco del banner.
 *
 * calm: molte testate dell'auto hanno un motore vocale ma spento, o impostato su "nessuno".
 * Poiche' il launcher e' firmato con la chiave di sistema, qui lo accendiamo e lo impostiamo
 * come predefinito da soli - cosi' la lettura funziona senza scaricare nulla, se un motore c'e'.
 */
public final class Speak {

    /** Esito del test vocale, riportato sul thread principale. */
    public interface Diag { void result(String message, boolean ok); }

    // Motori noti, migliore per primo. getEngines() aggiunge gli altri installati.
    private static final String[] KNOWN = {
            "com.google.android.tts",   // Google
            "com.svox.pico",            // Pico (AOSP, offline)
            "com.reecedunn.espeak",     // eSpeak NG
            "org.woheller69.ttsengine", // eSpeak (woheller69)
            "com.svox.classic"
    };

    private static TextToSpeech tts;
    private static int state = 0;         // 0 = in avvio, 1 = pronto, 2 = nessun motore
    private static String engineUsed = "";
    private static String pending;
    private static Diag pendingDiag;

    private Speak() {}

    /** Trova il miglior motore vocale, accendendone uno noto se e' installato ma disattivato. */
    private static String pickEngine(Context c) {
        PackageManager pm = c.getPackageManager();
        List<String> installed = new ArrayList<>();
        try {
            Intent i = new Intent("android.intent.action.TTS_SERVICE");
            List<ResolveInfo> svc = pm.queryIntentServices(i, PackageManager.MATCH_DISABLED_COMPONENTS);
            for (ResolveInfo ri : svc) {
                if (ri.serviceInfo != null && ri.serviceInfo.packageName != null
                        && !installed.contains(ri.serviceInfo.packageName)) {
                    installed.add(ri.serviceInfo.packageName);
                }
            }
        } catch (Throwable ignore) {}

        // accende un motore noto installato ma disattivato (serve la firma di sistema)
        for (String pkg : KNOWN) {
            try {
                pm.getApplicationInfo(pkg, PackageManager.MATCH_DISABLED_COMPONENTS); // lancia se assente
                int st = pm.getApplicationEnabledSetting(pkg);
                if (st == PackageManager.COMPONENT_ENABLED_STATE_DISABLED
                        || st == PackageManager.COMPONENT_ENABLED_STATE_DISABLED_USER) {
                    pm.setApplicationEnabledSetting(pkg, PackageManager.COMPONENT_ENABLED_STATE_ENABLED, 0);
                }
                if (!installed.contains(pkg)) installed.add(pkg);
            } catch (Throwable ignore) { /* non installato o niente permesso */ }
        }

        for (String pkg : KNOWN) if (installed.contains(pkg)) return pkg;
        return installed.isEmpty() ? null : installed.get(0);
    }

    /** Imposta il motore come predefinito di sistema (best-effort; serve WRITE_SECURE_SETTINGS). */
    private static void setDefaultEngine(Context c, String pkg) {
        try { Settings.Secure.putString(c.getContentResolver(), "tts_default_synth", pkg); }
        catch (Throwable ignore) {}
    }

    private static void ensure(Context c) {
        if (tts != null) return;
        final Context app = c.getApplicationContext();
        final String engine = pickEngine(app);
        if (engine == null) {
            state = 2;
            if (pendingDiag != null) { report(pendingDiag, false, ""); pendingDiag = null; }
            return;
        }
        engineUsed = engine;
        try {
            tts = new TextToSpeech(app, status -> {
                if (status == TextToSpeech.SUCCESS) {
                    state = 1;
                    try { tts.setLanguage(Locale.UK); } catch (Throwable e) {}
                    setDefaultEngine(app, engine);
                    if (pending != null) { doSpeak(pending); pending = null; }
                    if (pendingDiag != null) { report(pendingDiag, true, engine); pendingDiag = null; }
                } else {
                    state = 2; pending = null;
                    if (pendingDiag != null) { report(pendingDiag, false, ""); pendingDiag = null; }
                }
            }, engine);
        } catch (Throwable e) {
            state = 2;
            if (pendingDiag != null) { report(pendingDiag, false, ""); pendingDiag = null; }
        }
    }

    /** Lettura normale al tocco del banner. */
    public static void say(Context c, String text) {
        if (text == null || text.trim().isEmpty()) return;
        ensure(c);
        if (state == 1) doSpeak(text);
        else if (state == 0) pending = text;
        // state == 2: nessun motore -> il banner mostra comunque il testo
    }

    /** Diagnostica per il pulsante "Test read-aloud". */
    public static void test(Context c, Diag cb) {
        ensure(c);
        if (state == 1) { doSpeak("WhatsApp read aloud is working."); report(cb, true, engineUsed); }
        else if (state == 2) report(cb, false, "");
        else { pending = "WhatsApp read aloud is working."; pendingDiag = cb; }
    }

    private static String shortName(String pkg) {
        if (pkg == null) return "a voice engine";
        if (pkg.contains("google")) return "Google voice";
        if (pkg.contains("pico")) return "Pico voice";
        if (pkg.contains("espeak") || pkg.contains("ttsengine")) return "eSpeak voice";
        return pkg;
    }

    private static void report(final Diag cb, final boolean ok, final String engine) {
        if (cb == null) return;
        final String msg = ok
                ? "Speaking now with " + shortName(engine) + " - you should hear a test phrase. If it is silent, turn the car volume up and make sure the car is not muted."
                : "No voice engine is installed on this head unit, so nothing can be read aloud yet. The message banner will still show the text.";
        new Handler(Looper.getMainLooper()).post(() -> cb.result(msg, ok));
    }

    private static void doSpeak(String t) {
        try { tts.speak(t, TextToSpeech.QUEUE_FLUSH, null, "wa"); } catch (Throwable e) {}
    }
}
