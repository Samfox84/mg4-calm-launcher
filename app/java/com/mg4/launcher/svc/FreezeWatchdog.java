package com.mg4.launcher.svc;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;

import java.util.concurrent.atomic.AtomicBoolean;

/**
 * calm.155 — Sentinella anti-blocco (ANR watchdog).
 *
 * Il salvavita {@link CrashGuard} cattura i CRASH (eccezioni non gestite), ma NON i BLOCCHI: se il thread
 * dell'interfaccia resta fermo (per es. un'operazione lunga sul thread UI) l'app non "crasha", si impunta e
 * basta — e serviva il riavvio forzato dell'auto. Questa sentinella copre proprio quel caso.
 *
 * Un thread di sfondo manda un "tocco" al thread UI ogni secondo. Se il tocco non viene eseguito entro
 * {@link #HANG_MS}, l'interfaccia è bloccata. Allora:
 *   1) salva su disco la traccia del thread UI (per capire DOVE si è bloccato) — scrittura locale, niente rete;
 *   2) la conta come un blocco nel salvavita (stesso conteggio dei crash): 3 blocchi/crash in 3 minuti → torna la home MG;
 *   3) riavvia il processo del launcher, così lo schermo torna da solo SENZA riavvio forzato dell'auto.
 *
 * Soglia prudente (8 s): sopra tanto tempo di UI ferma è comunque un blocco vero, quindi riavviare è corretto.
 */
public final class FreezeWatchdog {
    private static final long PING_MS = 1000L;
    private static final long HANG_MS = 8000L;   // UI ferma oltre 8 s = blocco
    private static volatile boolean started;

    private FreezeWatchdog() {}

    public static synchronized void start(Context c) {
        if (started) return;
        started = true;
        final Context app = c.getApplicationContext();
        final Handler ui = new Handler(Looper.getMainLooper());
        Thread t = new Thread(new Runnable() {
            @Override public void run() {
                while (true) {
                    final AtomicBoolean done = new AtomicBoolean(false);
                    ui.post(new Runnable() { @Override public void run() { done.set(true); } });
                    try { Thread.sleep(HANG_MS); } catch (InterruptedException e) { return; }
                    if (!done.get()) {
                        onHang(app);
                        return;   // processo in riavvio: la sentinella finisce qui
                    }
                    try { Thread.sleep(PING_MS); } catch (InterruptedException e) { return; }
                }
            }
        }, "mg4-anti-blocco");
        t.setDaemon(true);
        t.start();
    }

    private static void onHang(Context app) {
        try {
            Diag.error("blocco", "interfaccia ferma da oltre " + (HANG_MS / 1000) + " s\n" + mainStack());
            Diag.put("blocco.schermo", "rilevato: UI ferma oltre " + (HANG_MS / 1000) + " s → riavvio del launcher");
            Diag.save(app);                 // diagnostica.txt locale
            try { Diag.saveLog(app); } catch (Throwable ignored) {}   // in coda su disco + invio quando c'è rete
        } catch (Throwable ignored) {
        }
        try { CrashGuard.noteFreeze(app); } catch (Throwable ignored) {}
        try { Thread.sleep(800); } catch (InterruptedException ignored) {}   // tempo per la scrittura su disco
        try { android.os.Process.killProcess(android.os.Process.myPid()); } catch (Throwable ignored) {}
        System.exit(2);
    }

    private static String mainStack() {
        try {
            StackTraceElement[] st = Looper.getMainLooper().getThread().getStackTrace();
            StringBuilder sb = new StringBuilder();
            for (StackTraceElement e : st) sb.append("  at ").append(e).append('\n');
            return sb.toString();
        } catch (Throwable e) {
            return "(traccia non disponibile: " + e + ")";
        }
    }
}
