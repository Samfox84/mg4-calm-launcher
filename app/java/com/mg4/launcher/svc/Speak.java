package com.mg4.launcher.svc;

import android.content.Context;
import android.speech.tts.TextToSpeech;

import java.util.Locale;

/** 1.0.7: lettura ad alta voce (text-to-speech) per i messaggi WhatsApp, su richiesta (al tocco del banner). */
public final class Speak {
    private static TextToSpeech tts;
    private static boolean ready;
    private static String pending;

    private Speak() {}

    public static void say(Context c, String text) {
        if (text == null || text.trim().isEmpty()) return;
        if (tts == null) {
            pending = text;
            final Context app = c.getApplicationContext();
            tts = new TextToSpeech(app, status -> {
                ready = status == TextToSpeech.SUCCESS;
                if (ready) {
                    try { tts.setLanguage(Locale.UK); } catch (Throwable e) {}
                    if (pending != null) { speak(pending); pending = null; }
                }
            });
        } else if (ready) {
            speak(text);
        } else {
            pending = text;
        }
    }

    private static void speak(String t) {
        try { tts.speak(t, TextToSpeech.QUEUE_FLUSH, null, "wa"); } catch (Throwable e) {}
    }
}
