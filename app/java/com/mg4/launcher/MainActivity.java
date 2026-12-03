package com.mg4.launcher;

import android.app.Activity;
import android.content.BroadcastReceiver;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.hardware.usb.UsbManager;
import android.content.res.Configuration;
import android.os.Bundle;
import android.view.View;
import android.view.WindowInsets;
import android.view.Gravity;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.mg4.launcher.apps.AppCatalog;
import com.mg4.launcher.apps.IconStyler;
import com.mg4.launcher.svc.Diag;
import com.mg4.launcher.svc.MediaClient;
import com.mg4.launcher.svc.NavClient;
import com.mg4.launcher.svc.Updater;
import com.mg4.launcher.svc.VehicleClient;
import com.mg4.launcher.ui.AppsView;
import com.mg4.launcher.ui.HomeView;
import com.mg4.launcher.ui.Pager;
import com.mg4.launcher.ui.Prefs;
import com.mg4.launcher.ui.SettingsView;
import com.mg4.launcher.ui.Theme;
import com.mg4.launcher.ui.Ui;
import com.mg4.launcher.ui.StartupSplash;

/** Home del launcher: costruisce l'interfaccia e collega i servizi dell'auto. */
public final class MainActivity extends Activity implements HomeView.Host, AppsView.Host, SettingsView.Host {

    /** Schermo intero: nasconde barra di stato e dock MG (la SystemUI SAIC segue i flag standard). */
    private static final int IMMERSIVE = View.SYSTEM_UI_FLAG_FULLSCREEN
            | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
            | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
            | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
            | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION;

    private Prefs prefs;
    private AppCatalog catalog;
    private VehicleClient vehicle;
    private MediaClient media;
    private com.mg4.launcher.svc.CarPlayNavClient carplayNav;   // calm.118
    private NavClient nav;
    private Updater updater;
    private com.mg4.launcher.svc.LogUploader logs;

    private FrameLayout root;
    private Theme theme;
    private HomeView home;
    private int homeIndex = 0;   // 1.0.5: indice pagina Home (1 con mappa a sfondo, per la pagina "solo mappa" a sinistra)
    private int appsIndex = 1;   // 1.0.5: indice pagina App
    private int settingsIndex = 2;   // 1.0.7: Impostazioni come pagina scorrevole a destra delle App
    private android.widget.TextView cleanClock, cleanDate, cleanStreet;   // 1.0.5: orologio pagina "solo mappa" (+ nome strada, 1.0.7)
    private com.mg4.launcher.ui.LiveMap bgLiveMap;   // 1.0.5: mappa a sfondo (per mostrarci sopra il brano in corso)
    private android.view.View waBanner;   // 1.0.7: banner WhatsApp (tocca per ascoltare ad alta voce)
    private AppsView apps;
    private Pager pager;
    private com.mg4.launcher.svc.ConnClient conn;
    private SettingsView settings;
    private int lastUiMode;

    /** Versione per SWI68 su un altro firmware: solo la schermata di avviso, nessun collegamento ai servizi. */
    private boolean wrongFirmware;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        bootAt = android.os.SystemClock.elapsedRealtime();
        prefs = new Prefs(this);
        L.init(this, prefs.language());
        // schermo intero dal primo disegno: niente ridimensionamento della finestra all'avvio
        getWindow().getDecorView().setSystemUiVisibility(IMMERSIVE);
        if (com.mg4.launcher.svc.Firmware.wrong(this)) {
            wrongFirmware = true;
            logs = new com.mg4.launcher.svc.LogUploader(this);
            root = new FrameLayout(this);
            setContentView(root);
            showWrongFirmware();
            logs.start();
            root.postDelayed(saveDiag, 15000);
            return;
        }
        catalog = new AppCatalog(this);
        vehicle = new VehicleClient(this);
        // calm.121: quando parcheggi (P) o resti fermo 30s, salva e invia il log da solo (così non lo dimentichi)
        VehicleClient.setLogTrigger(() -> new Thread(() -> {
            try { com.mg4.launcher.svc.Diag.saveLog(getApplicationContext()); com.mg4.launcher.svc.LogUploader.requestNow(); } catch (Throwable ignored) {}
        }, "mg4-log-park").start());
        conn = new com.mg4.launcher.svc.ConnClient(this);
        conn.setListener(st -> {
            if (home != null) home.onConn(st);
        });
        media = new MediaClient(this);
        carplayNav = new com.mg4.launcher.svc.CarPlayNavClient(this);   // calm.118: feed navigazione CarPlay (Apple/Google)
        nav = new NavClient(this);
        updater = new Updater(this);
        logs = new com.mg4.launcher.svc.LogUploader(this);
        // 1.0.3: Controllo funzioni (sola lettura) e controllo automatico 60 s dopo l'avvio di una versione nuova
        com.mg4.launcher.svc.SelfCheck.bind(vehicle, media, logs);
        com.mg4.launcher.svc.SelfCheck.scheduleAfterUpdate(this, updater.currentVersion());
        // 1.0.4 (punto F): pacchetto dell'animazione di ricarica del colore scelto (in background, se attiva)
        android.os.Handler later = new android.os.Handler(android.os.Looper.getMainLooper());
        later.postDelayed(() -> {
            if (!isDestroyed() && prefs.chargeAnim())
                new Thread(() -> com.mg4.launcher.svc.ChargePack.ensure(this, Prefs.CAR_COLORS[prefs.carColorIndex()], false), "mg4-anim-avvio").start();
        }, 45_000);
        // 1.0.4 (punto D): MG4 Store contenuto nel launcher, installato una volta sola se manca o è più vecchio (30 s dopo l'avvio)
        later.postDelayed(() -> {
            if (!isDestroyed()) new Thread(() -> com.mg4.launcher.svc.StoreSetup.onStart(this), "mg4-store-avvio").start();
        }, 30_000);
        lastUiMode = getResources().getConfiguration().uiMode;

        root = new FrameLayout(this);
        root.setOnApplyWindowInsetsListener(this::applyInsets);
        root.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> {
            if (r - l != or - ol || b - t != ob - ot) v.requestApplyInsets();
        });
        setContentView(root);
        getWindow().getDecorView().setOnSystemUiVisibilityChangeListener(vis -> {
            // se il sistema rimostra le barre (es. dopo un popup) le rinasconde
            if ((vis & View.SYSTEM_UI_FLAG_FULLSCREEN) == 0) root.postDelayed(this::goFullscreen, 2500);
        });
        goFullscreen();
        build();
        // calm.109 (TEST): mappa sul quadro, solo se accesa nelle impostazioni (spenta di default). Best-effort.
        com.mg4.launcher.svc.ClusterMap.refresh(this);
        // Calm Launcher: animazione d'avvio (logo che pulsa + anello di colori), una volta all'avvio a freddo
        if (theme != null) {
            final StartupSplash sp = new StartupSplash(this, theme.bg, theme.battery, theme.accent);
            root.addView(sp, new FrameLayout.LayoutParams(-1, -1));
            sp.play(() -> { try { root.removeView(sp); } catch (Exception ignored) {} });
            com.mg4.launcher.svc.Sfx.play(com.mg4.launcher.svc.Sfx.S.STARTUP);   // 1.0.5: suono d'avvio "welcome"
        }
        // primo avvio dopo un aggiornamento: popup "Novità" (una sola volta per versione)
        root.postDelayed(this::showNewsIfUpdated, 1500);

        vehicle.setListener(s -> {
            if (home != null) home.onVehicle(s);
            // lato di guida letto dall'auto solo dopo l'avvio del CarService: se cambia, si ricostruisce la home
            if (home != null && Prefs.DRIVE_AUTO.equals(prefs.driveSide())) {
                Boolean known = com.mg4.launcher.svc.CarFeatures.knownRhd(this);
                if (known != null && known != home.isRightHand()) {
                    boolean wasSettings = onSettingsPage();
                    build();
                    if (wasSettings) openSettings();
                }
            }
        });
        media.setListener(s -> {
            if (home != null) home.onMedia(s);
        });
        nav.setListener(s -> {
            if (home != null) home.onNav(s);
        });
        // collegamento ai servizi dopo il primo disegno: la home compare subito, già nelle dimensioni finali
        root.post(() -> {
            vehicle.start();
            conn.start();
            media.start();
            carplayNav.start();   // calm.118
            com.mg4.launcher.svc.ClusterFeed.start(this);   // calm.130: svolte CarPlay sul cruscotto nativo
            nav.start();
            logs.start();
            com.mg4.launcher.svc.FirmwareExport.schedule(this);
            com.mg4.launcher.svc.DongleWatch.get(this, media).start();
            com.mg4.launcher.svc.BtSiri.init(this);   // 1.0.6: prepara l'avvio di Siri via Bluetooth (microfono auto)
            // 1.0.5: dashcam incidenti — controllo collisione automatico, solo se l'app 360 è installata
            if (com.mg4.launcher.svc.DashcamClient.camInstalled(this)) com.mg4.launcher.svc.DashcamClient.get(this).startAutoWatch();
            com.mg4.launcher.svc.EmbedCheck.log(this);
        });
        // avvio all'accensione: servizio di accessibilità, scadenza officina, riconferma della home predefinita
        com.mg4.launcher.svc.StartGuard.markProcess();
        com.mg4.launcher.svc.HomeMode.checkExpiry(getApplicationContext());
        com.mg4.launcher.svc.HomeMode.diag(getApplicationContext());
        new Thread(() -> {
            com.mg4.launcher.svc.BootAccessibility.ensureEnabled(getApplicationContext());
            com.mg4.launcher.svc.HomeLock.apply(getApplicationContext(), "avvio launcher");
        }, "mg4-home").start();
        com.mg4.launcher.svc.CrashGuard.install(this);
        com.mg4.launcher.svc.FreezeWatchdog.start(this);   // calm.155: sentinella anti-blocco (riavvia da solo se lo schermo si impunta)
        new Thread(() -> com.mg4.launcher.svc.UsbStatus.report(this), "mg4-usb-stato").start();   // calm.155: stato porte USB in diagnostica
        com.mg4.launcher.svc.BootAccessibility.watchList(this);
        // 0.9.6: 10 minuti senza crash → il salvavita si azzera (l'avvio sicuro può ripartire alla prossima accensione)
        root.postDelayed(() -> com.mg4.launcher.svc.CrashGuard.reset(getApplicationContext()), 10 * 60_000L);

        IntentFilter f = new IntentFilter();
        f.addAction(Intent.ACTION_PACKAGE_ADDED);
        f.addAction(Intent.ACTION_PACKAGE_REMOVED);
        f.addAction(Intent.ACTION_PACKAGE_CHANGED);
        f.addAction(Intent.ACTION_PACKAGE_REPLACED);
        f.addDataScheme("package");
        registerReceiver(packages, f);
        // all'avvio dell'auto le app utente compaiono solo dopo lo sblocco dell'utente Android
        registerReceiver(packages, new IntentFilter(Intent.ACTION_USER_UNLOCKED));
        // orologio nel riquadro batteria: ogni minuto e al cambio di ora / fuso
        IntentFilter tf = new IntentFilter(Intent.ACTION_TIME_TICK);
        tf.addAction(Intent.ACTION_TIME_CHANGED);
        tf.addAction(Intent.ACTION_TIMEZONE_CHANGED);
        registerReceiver(clockTick, tf);
        root.postDelayed(saveDiag, 15000);
        // 1.0.2 (punto 10): primo controllo aggiornamenti e avvisi 2 minuti dopo l'avvio (sistema stabile), poi ogni 6 ore
        root.postDelayed(autoCheck, FIRST_CHECK_MS);
        root.postDelayed(autoBootCheck, AUTO_FIRST_MS);   // calm.134: auto-aggiornamento nei primi 5 min (Wi-Fi)
        root.postDelayed(this::logoPacksTick, 20_000);
        // 1.0.2: accensione = avvio del launcher o risveglio dello schermo (l'auto si sospende e riprende, MtkPowerManager)
        IntentFilter sf = new IntentFilter(Intent.ACTION_SCREEN_ON);
        sf.addAction(Intent.ACTION_SCREEN_OFF);
        registerReceiver(screenOn, sf);
        // calm.155: aggiorna lo stato USB quando si collega/scollega qualcosa o cambia l'alimentazione (per la porta USB-C)
        IntentFilter uf = new IntentFilter(UsbManager.ACTION_USB_DEVICE_ATTACHED);
        uf.addAction(UsbManager.ACTION_USB_DEVICE_DETACHED);
        uf.addAction(UsbManager.ACTION_USB_ACCESSORY_ATTACHED);
        uf.addAction(UsbManager.ACTION_USB_ACCESSORY_DETACHED);
        uf.addAction(Intent.ACTION_POWER_CONNECTED);
        uf.addAction(Intent.ACTION_POWER_DISCONNECTED);
        registerReceiver(usbReport, uf);
        com.mg4.launcher.svc.RetroReturn.setMedia(media);
        // ripresa della sorgente solo se il launcher parte con l'auto (non dopo un aggiornamento o un riavvio a metà viaggio)
        if (android.os.SystemClock.elapsedRealtime() < 4 * 60_000L) media.onPowerOn("avvio del launcher all'accensione");
        // 1.0.2 (punto 1): tema automatico con catena di fonti e 60 s di conferma
        com.mg4.launcher.svc.DayNight.get(this).start(day -> {
            if (!Prefs.THEME_AUTO.equals(prefs.themeMode()) || theme == null || theme.day == day) return;
            com.mg4.launcher.svc.Diag.put("tema.ricostruito", (day ? "giorno" : "notte") + " (cambio confermato)");
            IconStyler.clearCache();
            boolean wasSettings = onSettingsPage();
            build();
            if (wasSettings) openSettings();
        });
    }

    /** Risveglio dello schermo = accensione dell'auto: sorgente audio, aggiornamenti e avvisi importanti. */
    private long screenOffAt = -1;

    // calm.155: ricalcola lo stato USB (porte A/C) al collegamento/scollegamento o al cambio alimentazione
    private final BroadcastReceiver usbReport = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) {
            String a = i == null ? "" : i.getAction();
            new Thread(() -> {
                com.mg4.launcher.svc.Diag.put("usb.evento", a);
                com.mg4.launcher.svc.UsbStatus.report(c);
            }, "mg4-usb-evento").start();
        }
    };

    private final BroadcastReceiver screenOn = new BroadcastReceiver() {
        @Override
        public void onReceive(Context c, Intent i) {
            if (Intent.ACTION_SCREEN_OFF.equals(i.getAction())) {
                screenOffAt = android.os.SystemClock.elapsedRealtime();
                if (home != null) home.pauseChargeAnim();   // 1.0.4: niente decoder video a schermo spento
                return;
            }
            // accensione vera solo dopo almeno 2 minuti di schermo spento (non il tasto "schermo spento" del momento)
            long off = screenOffAt < 0 ? 0 : android.os.SystemClock.elapsedRealtime() - screenOffAt;
            screenOffAt = -1;
            if (off < 2 * 60_000L) return;
            if (home != null) home.onScreenOn();
            if (media != null) media.onPowerOn("risveglio dello schermo dopo " + (off / 60_000) + " min");
            com.mg4.launcher.svc.Notices.newPowerOn();
            root.removeCallbacks(autoCheck);
            root.postDelayed(autoCheck, FIRST_CHECK_MS);
        }
    };

    // ---- modalità officina: aperto il launcher durante l'officina, si chiede se disattivarla ----------

    private boolean officinaAsked;

    private void askOfficina() {
        android.content.Context app = getApplicationContext();
        if (!com.mg4.launcher.svc.HomeMode.officina(app)) {
            officinaAsked = false;
            return;
        }
        if (officinaAsked) return;
        officinaAsked = true;
        root.post(() -> com.mg4.launcher.ui.Confirm.show(root, theme, L.s(R.string.officina_active_title),
                L.f(R.string.officina_active_msg, com.mg4.launcher.svc.HomeMode.officinaDate(app)),
                L.s(R.string.btn_keep), L.s(R.string.btn_deactivate), () -> {
                    com.mg4.launcher.svc.HomeMode.end(app, "annullata");
                    if (onSettingsPage()) build();
                }));
    }

    // ---- 1.0.2 (punto 10): aggiornamenti e avvisi da remoto ------------------------------------------

    private static final long FIRST_CHECK_MS = 2 * 60_000L;           // dopo l'accensione, a sistema stabile
    private static final long CHECK_EVERY = 6 * 60 * 60 * 1000L;      // poi ogni 6 ore
    private static final long POPUP_SHOW = 20_000;                    // poi l'avviso si nasconde da solo
    private static final long FORCE_RETRY_MS = 60_000, FORCE_WAIT_MAX_MS = 30 * 60_000L;
    private View updPopup;
    private long forceWaitSince;

    private final Runnable autoCheck = new Runnable() {
        @Override
        public void run() {
            root.removeCallbacks(this);
            if (!com.mg4.launcher.svc.HomeMode.officina(getApplicationContext())) updater.checkRemote(MainActivity.this::onRemote);
            root.postDelayed(this, CHECK_EVERY);
        }
    };

    // ---- calm.134: aggiornamento automatico dopo l'avvio ----------------------------------------
    // Primo controllo 60 s dopo l'accensione, poi ogni minuto per i primi 5 minuti, SOLO su Wi-Fi.
    // Se c'è una versione nuova compare un avviso in basso a destra con conto alla rovescia di 60 s:
    // allo zero si installa da sola (chiave platform → silenziosa), a meno che l'utente prema "Ignora".
    private static final long AUTO_FIRST_MS    = 60_000L;        // primo controllo 60 s dopo l'avvio
    private static final long AUTO_EVERY_MS    = 60_000L;        // poi ogni minuto
    private static final long AUTO_UNTIL_MS    = 5 * 60_000L;    // per i primi 5 minuti dall'avvio
    private static final long AUTO_COUNTDOWN_MS = 60_000L;       // installazione automatica dopo 60 s
    private View autoToast;
    private android.os.CountDownTimer autoTimer;

    private final Runnable autoBootCheck = new Runnable() {
        @Override
        public void run() {
            root.removeCallbacks(this);
            if (isFinishing() || root == null) return;
            long since = android.os.SystemClock.elapsedRealtime() - bootAt;
            if (since > AUTO_UNTIL_MS + 5_000L) return;                       // finestra dei primi 5 minuti esaurita
            boolean ok = prefs.updatePopup()                                 // rispetta l'interruttore dell'utente
                    && !com.mg4.launcher.svc.HomeMode.officina(getApplicationContext())
                    && autoToast == null && updPopup == null && !updater.isBusy() && isWifi();
            if (ok) updater.checkSilent(com.mg4.launcher.ui.Prefs.DEFAULT_REPO, "", r -> {
                // Prima il launcher (se si aggiorna si riavvia); se è già aggiornato, prova CalmPlay — stesso avviso.
                if (r != null && r.newer && r.apkUrl != null) { showAutoInstallToast(r, false); return; }
                updater.checkDiPlayQuiet(dp -> showAutoInstallToast(dp, true));
            });
            if (since < AUTO_UNTIL_MS) root.postDelayed(this, AUTO_EVERY_MS);  // riprova ogni minuto nei primi 5
        }
    };

    private boolean isWifi() {
        try {
            android.net.ConnectivityManager cm = (android.net.ConnectivityManager) getSystemService(CONNECTIVITY_SERVICE);
            android.net.NetworkInfo ni = cm.getActiveNetworkInfo();
            return ni != null && ni.isConnected() && ni.getType() == android.net.ConnectivityManager.TYPE_WIFI;
        } catch (Exception e) {
            return false;
        }
    }

    /** Avviso in basso a destra: installa da sé tra 60 s se l'utente non preme "Ignora". calmplay=true → aggiorna CalmPlay. */
    private void showAutoInstallToast(final Updater.Release r, final boolean calmplay) {
        if (r == null || autoToast != null || updPopup != null || isFinishing() || root == null) return;
        if (r.tag.equals(prefs.dismissedUpdate())) return;                    // versione già ignorata in questa sessione
        if (updater.isBusy()) return;
        final Theme t = theme;

        LinearLayout card = Ui.column(this);
        card.setPadding(dp(22), dp(16), dp(22), dp(14));
        android.graphics.drawable.GradientDrawable bgd = Ui.round(t.panel, dp(20));
        bgd.setStroke(dp(1), t.track);
        card.setBackground(bgd);
        card.setElevation(dp(16));
        card.setClickable(true);                                              // i tocchi non passano alla home sotto

        card.addView(Ui.text(this, L.s(R.string.auto_upd_title), 17, t.text, Ui.MEDIUM));
        final TextView sub = Ui.text(this, L.f(R.string.auto_upd_text, r.tag, 60), 14, t.sub, Ui.REGULAR);
        card.addView(sub, Ui.margins(new LinearLayout.LayoutParams(-1, -2), 0, dp(4), 0, 0));

        // barra di avanzamento che si svuota con il conto alla rovescia
        final View bar = new View(this);
        bar.setBackground(Ui.round(t.accent, dp(3)));
        final FrameLayout barWrap = new FrameLayout(this);
        barWrap.setBackground(Ui.round(t.track, dp(3)));
        barWrap.addView(bar, new FrameLayout.LayoutParams(-1, dp(6)));
        card.addView(barWrap, Ui.margins(new LinearLayout.LayoutParams(-1, dp(6)), 0, dp(12), 0, 0));

        LinearLayout rowb = Ui.row(this);
        rowb.setGravity(Gravity.END);
        rowb.addView(popupButton(L.s(R.string.auto_upd_ignore), t.chip, t.text, v -> {
            prefs.setDismissedUpdate(r.tag);
            hideAutoToast();
        }), Ui.margins(Ui.lp(-2, dp(44)), 0, 0, dp(10), 0));
        rowb.addView(popupButton(L.s(R.string.auto_upd_now), t.accent, t.onAccent, v -> {
            hideAutoToast();
            if (calmplay) startCalmPlayInstall(); else startRemoteInstall(r);
        }), Ui.lp(-2, dp(44)));
        card.addView(rowb, Ui.margins(new LinearLayout.LayoutParams(-1, -2), 0, dp(14), 0, 0));

        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(dp(400), -2, Gravity.BOTTOM | Gravity.END);
        lp.rightMargin = dp(22);
        lp.bottomMargin = dp(22);
        root.addView(card, lp);
        autoToast = card;
        card.setAlpha(0f);
        card.setTranslationY(dp(30));
        card.animate().alpha(1f).translationY(0).setDuration(280).start();

        final long total = AUTO_COUNTDOWN_MS;
        autoTimer = new android.os.CountDownTimer(total, 1000) {
            @Override public void onTick(long ms) {
                int secs = (int) Math.ceil(ms / 1000.0);
                sub.setText(L.f(R.string.auto_upd_text, r.tag, secs));
                int w = barWrap.getWidth();
                if (w > 0) {
                    android.view.ViewGroup.LayoutParams blp = bar.getLayoutParams();
                    blp.width = (int) (w * ms / (float) total);
                    bar.setLayoutParams(blp);
                }
            }
            @Override public void onFinish() {
                sub.setText(L.f(R.string.auto_upd_installing, r.tag));
                View v = autoToast; autoToast = null; autoTimer = null;
                if (v != null) root.removeView(v);
                if (calmplay) startCalmPlayInstall(); else startRemoteInstall(r);   // scarica + installa (silenzioso)
            }
        }.start();
        Diag.put("aggiornamenti.auto", "avviso 60 s per " + r.tag);
    }

    private void hideAutoToast() {
        if (autoTimer != null) { autoTimer.cancel(); autoTimer = null; }
        View v = autoToast;
        autoToast = null;
        if (v == null) return;
        v.animate().alpha(0f).translationY(dp(30)).setDuration(220).withEndAction(() -> root.removeView(v)).start();
    }

    private void onRemote(Updater.Remote r) {
        if (isFinishing() || root == null) return;
        // avvisi da remoto (uno alla volta)
        java.util.List<com.mg4.launcher.svc.Notices.Notice> list = com.mg4.launcher.svc.Notices.pending(this, r.notices,
                updater.currentVersion(), L.resolve(prefs.language()));
        showNotices(list, 0, r.release);
        Updater.Release rel = r.release;
        if (rel == null || rel.apkUrl == null || !rel.newer) return;
        root.removeCallbacks(forceRetry);
        if (r.belowMinima) {
            forceWaitSince = android.os.SystemClock.elapsedRealtime();
            forceRemote = r;
            tryForced(r);
        }
        showUpdatePopup(rel, r.belowMinima);
    }

    /** Aggiornamento forzato ("minima"): solo ad auto ferma; se velocità non leggibile non si forza (resta l'avviso). */
    private void tryForced(Updater.Remote r) {
        Updater.Release rel = r.release;
        if (!updater.canForce(rel.tag)) {
            updater.remoteDiag(r, "sotto la minima " + r.minima + " ma già 3 tentativi falliti per " + rel.tag + ": fermo");
            return;
        }
        Boolean stopped = com.mg4.launcher.svc.VehicleClient.surelyStopped();
        String motion = com.mg4.launcher.svc.VehicleClient.motionDescription();
        if (stopped == null) {
            updater.remoteDiag(r, "sotto la minima " + r.minima + ": velocità e marcia non leggibili (" + motion + "), non forzato: solo avviso");
            return;
        }
        if (!stopped) {
            if (android.os.SystemClock.elapsedRealtime() - forceWaitSince > FORCE_WAIT_MAX_MS) {
                updater.remoteDiag(r, "sotto la minima " + r.minima + ": auto in movimento da 30 min, riprovo al prossimo controllo");
                return;
            }
            updater.remoteDiag(r, "sotto la minima " + r.minima + ": auto non ferma da 2 minuti (" + motion + "), aspetto");
            root.removeCallbacks(forceRetry);
            root.postDelayed(forceRetry, FORCE_RETRY_MS);
            return;
        }
        if (updater.isBusy()) return;
        updater.remoteDiag(r, "sotto la minima " + r.minima + ": auto ferma (" + motion + "), installo " + rel.tag);
        updater.installRemote(rel, true);
    }

    private Updater.Remote forceRemote;
    private final Runnable forceRetry = () -> {
        if (forceRemote != null && !isFinishing()) tryForced(forceRemote);
    };

    private void showNotices(java.util.List<com.mg4.launcher.svc.Notices.Notice> list, int i, Updater.Release rel) {
        if (i >= list.size() || isFinishing()) return;
        com.mg4.launcher.svc.Notices.Notice n = list.get(i);
        com.mg4.launcher.svc.Notices.markShown(this, n);
        boolean upd = n.updateButton && rel != null && rel.newer && rel.apkUrl != null;
        com.mg4.launcher.ui.Confirm.show2(root, theme, L.s(R.string.notice_title), n.text, L.s(R.string.btn_ok), () -> {
            com.mg4.launcher.svc.Notices.markConfirmed(this, n);
            showNotices(list, i + 1, rel);
        }, upd ? L.s(R.string.upd_now) : null, () -> {
            com.mg4.launcher.svc.Notices.markConfirmed(this, n);
            startRemoteInstall(rel);
        });
    }

    /** 1.0.2 (punto 10d): il pulsante Aggiorna funziona anche fuori dalle impostazioni (menu con un problema). */
    private void startRemoteInstall(Updater.Release r) {
        if (r == null) return;
        android.widget.Toast.makeText(this, L.f(R.string.upd_downloading, r.apkName), android.widget.Toast.LENGTH_LONG).show();
        updater.installRemote(r, false);
    }

    /** Scarica e installa CalmPlay in silenzio (stesso avviso del launcher, pacchetto com.shihab.diplay.hudtest). */
    private void startCalmPlayInstall() {
        android.widget.Toast.makeText(this, L.f(R.string.upd_downloading, "CalmPlay"), android.widget.Toast.LENGTH_LONG).show();
        updater.installDiPlay();
    }

    private final Runnable hidePopup = () -> hideUpdatePopup();

    private void showUpdatePopup(Updater.Release r, boolean important) {
        if (r == null || updPopup != null || autoToast != null) return;   // calm.134: non sovrapporre l'avviso automatico
        if (!important && (!prefs.updatePopup() || r.tag.equals(prefs.dismissedUpdate()))) return;
        if (updater.isBusy()) return;
        Theme t = theme;
        LinearLayout card = Ui.row(this);
        card.setGravity(Gravity.CENTER_VERTICAL);
        card.setPadding(dp(24), dp(14), dp(14), dp(14));
        android.graphics.drawable.GradientDrawable bgd = Ui.round(t.panel, dp(22));
        bgd.setStroke(dp(1), t.track);
        card.setBackground(bgd);
        card.setElevation(dp(14));
        card.setClickable(true);   // i tocchi sul popup non passano alla home sotto

        LinearLayout txt = Ui.column(this);
        txt.addView(Ui.text(this, L.s(R.string.upd_popup_title), 18, t.text, Ui.MEDIUM));
        txt.addView(Ui.text(this, L.f(R.string.upd_popup_text, r.tag), 15, t.sub, Ui.REGULAR));
        card.addView(txt, Ui.margins(Ui.lp(-2, -2), 0, 0, dp(28), 0));

        card.addView(popupButton(L.s(R.string.upd_later), t.chip, t.text, v -> {
            if (!important) prefs.setDismissedUpdate(r.tag);
            hideUpdatePopup();
        }), Ui.margins(Ui.lp(-2, dp(48)), 0, 0, dp(10), 0));
        card.addView(popupButton(L.s(R.string.upd_now), t.accent, t.onAccent, v -> {
            hideUpdatePopup();
            startRemoteInstall(r);
        }), Ui.lp(-2, dp(48)));

        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(-2, -2, Gravity.TOP | Gravity.CENTER_HORIZONTAL);
        lp.topMargin = dp(20);
        root.addView(card, lp);
        updPopup = card;
        card.setAlpha(0f);
        card.setTranslationY(-dp(30));
        card.animate().alpha(1f).translationY(0).setDuration(280).start();
        root.removeCallbacks(hidePopup);
        root.postDelayed(hidePopup, POPUP_SHOW);
    }

    private void hideUpdatePopup() {
        root.removeCallbacks(hidePopup);
        View v = updPopup;
        updPopup = null;
        if (v == null) return;
        v.animate().alpha(0f).translationY(-dp(30)).setDuration(220).withEndAction(() -> root.removeView(v)).start();
    }

    private TextView popupButton(String text, int bg, int fg, View.OnClickListener l) {
        TextView b = Ui.text(this, text, 16, fg, Ui.MEDIUM);
        b.setGravity(Gravity.CENTER);
        b.setPadding(dp(20), 0, dp(20), 0);
        b.setBackground(Ui.pressable(this, bg, 14, theme));
        b.setClickable(true);
        b.setOnClickListener(l);
        return b;
    }

    private int dp(float v) {
        return Ui.dp(this, v);
    }

    // ---- firmware sbagliato ------------------------------------------------------------------

    private void showWrongFirmware() {
        theme = Theme.resolve(this, prefs);
        Theme t = theme;
        root.removeAllViews();
        root.setBackgroundColor(t.bg);
        boolean swi69 = com.mg4.launcher.svc.Firmware.kind(this) == com.mg4.launcher.svc.Firmware.SWI69;
        LinearLayout card = Ui.column(this);
        card.setGravity(Gravity.CENTER_HORIZONTAL);
        card.setBackground(Ui.round(t.panel, dp(28)));
        card.setPadding(dp(56), dp(44), dp(56), dp(40));
        card.addView(Ui.icon(this, R.drawable.ic_info, t.text, 56));
        TextView title = Ui.text(this, L.s(swi69 ? R.string.fw_swi69_title : R.string.fw_other_title), 36, t.text, Ui.MEDIUM);
        title.setGravity(Gravity.CENTER);
        card.addView(title, Ui.margins(new LinearLayout.LayoutParams(-2, -2), 0, dp(20), 0, 0));
        TextView msg = Ui.text(this, L.s(swi69 ? R.string.fw_swi69_msg : R.string.fw_other_msg), 21, t.sub, Ui.REGULAR);
        msg.setGravity(Gravity.CENTER);
        msg.setLineSpacing(0, 1.2f);
        card.addView(msg, Ui.margins(new LinearLayout.LayoutParams(-1, -2), 0, dp(16), 0, 0));
        TextView link = Ui.text(this, com.mg4.launcher.svc.Firmware.SWI69_URL.replace("https://", ""), 22, t.text, Ui.MEDIUM);
        link.setGravity(Gravity.CENTER);
        link.setPadding(dp(24), dp(14), dp(24), dp(14));
        link.setBackground(Ui.round(t.chip, dp(16)));
        link.setTextIsSelectable(true);
        card.addView(link, Ui.margins(new LinearLayout.LayoutParams(-2, -2), 0, dp(26), 0, 0));
        TextView open = Ui.text(this, L.s(R.string.fw_open_original), 20, t.panel, Ui.MEDIUM);
        open.setGravity(Gravity.CENTER);
        open.setPadding(dp(30), 0, dp(30), 0);
        open.setBackground(Ui.pressable(this, t.text, 16, t));
        open.setClickable(true);
        open.setOnClickListener(v -> openAnyOtherHome());
        card.addView(open, Ui.margins(new LinearLayout.LayoutParams(-2, dp(64)), 0, dp(30), 0, 0));
        root.addView(card, new FrameLayout.LayoutParams(dp(1100), -2, Gravity.CENTER));
    }

    /** Apre la home originale dell'auto (qualunque firmware): la prima home che non è questo launcher. */
    private void openAnyOtherHome() {
        try {
            Intent home = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME);
            for (android.content.pm.ResolveInfo ri : getPackageManager().queryIntentActivities(home, 0)) {
                if (ri.activityInfo == null || getPackageName().equals(ri.activityInfo.packageName)
                        || com.mg4.launcher.svc.HomeDefault.isProvision(ri.activityInfo.packageName)) continue;
                startActivity(new Intent(home).setComponent(new ComponentName(ri.activityInfo.packageName, ri.activityInfo.name))
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
                return;
            }
        } catch (Exception e) {
            Diag.error("home originale", e.toString());
        }
    }

    // ---- popup "Novità" dopo un aggiornamento -------------------------------------------------

    /**
     * Una sola volta per versione (0.9.2: anche per le correzioni 0.9.x), nella lingua scelta; non dopo la prima
     * installazione. Ogni versione ha le sue novità ({@link #newsFor}).
     */
    private void showNewsIfUpdated() {
        String ver = updater.currentVersion();
        String seen = prefs.newsShownFor();
        if (ver.equals(seen)) return;
        boolean updated = false;
        try {
            android.content.pm.PackageInfo pi = getPackageManager().getPackageInfo(getPackageName(), 0);
            updated = pi.lastUpdateTime > pi.firstInstallTime + 1000;
        } catch (Exception ignored) {
        }
        prefs.setNewsShownFor(ver);
        if (!updated) return;
        showNews(ver);
    }

    /** Novità di ogni versione (testi in tutte le lingue in strings.xml). */
    private static int[] newsFor(String ver) {
        switch (ver) {
            case "1.0.5":
                return new int[]{R.string.news_v105_1, R.string.news_v105_2, R.string.news_v105_3, R.string.news_v105_4};
            case "1.0.4":
                return new int[]{R.string.news_v104_1, R.string.news_v104_2, R.string.news_v104_3, R.string.news_v104_4, R.string.news_v104_5, R.string.news_v104_6};
            case "1.0.3":
                return new int[]{R.string.news_v103_1, R.string.news_v103_2, R.string.news_v103_3, R.string.news_v103_4, R.string.news_v103_5};
            case "1.0.2":
                return new int[]{R.string.news_v102_1, R.string.news_v102_2, R.string.news_v102_3, R.string.news_v102_4, R.string.news_v102_5};
            case "1.0.0":
                return new int[]{R.string.news_v100_1, R.string.news_v100_2, R.string.news_v100_3, R.string.news_v100_4};
            case "0.9.8":
                return new int[]{R.string.news_v098_1, R.string.news_v098_2, R.string.news_v098_3};
            case "0.9.7":
                return new int[]{R.string.news_v097_1, R.string.news_v097_2, R.string.news_v097_3};
            case "0.9.6":
                return new int[]{R.string.newsh_1, R.string.newsh_2, R.string.newsh_3, R.string.newsh_4, R.string.newsh_5, R.string.newsh_6, R.string.newsh_7};
            case "0.9.5":
                return new int[]{R.string.newsg_1, R.string.newsg_2, R.string.newsg_3, R.string.newsg_4, R.string.newsg_6};
            case "0.9.4":
                return new int[]{R.string.newsf_1};
            case "0.9.3":
                return new int[]{R.string.news93_1, R.string.news93_2, R.string.news93_3, R.string.news93_4};
            case "0.9.2":
                return new int[]{R.string.news92_1};
            default:   // 0.9 / 0.9.1
                return new int[]{R.string.news9_1, R.string.news9_2, R.string.news9_3, R.string.news9_4, R.string.news9_5};
        }
    }

    private void showNews(String ver) {
        int[] ids = newsFor(ver);
        String[] items = new String[ids.length];
        for (int i = 0; i < ids.length; i++) items[i] = L.s(ids[i]);
        com.mg4.launcher.ui.Confirm.notice(root, theme, L.f(R.string.news_title, ver), L.s(R.string.news_sub), items,
                L.s(R.string.btn_ok), null);
    }

    /** Ogni 15 s salva la diagnostica su file: adb pull /sdcard/Android/data/com.mg4.launcher/files/diagnostica.txt */
    private final Runnable saveDiag = new Runnable() {
        @Override
        public void run() {
            new Thread(() -> Diag.save(MainActivity.this), "mg4-diag").start();
            root.postDelayed(this, 15000);
        }
    };

    /**
     * Schermo intero: il contenuto occupa sempre tutti i 1920×720 px. Le barre di sistema, se ricompaiono
     * per un attimo (trascinando dal bordo), si sovrappongono senza spostare il layout.
     */
    private WindowInsets applyInsets(View v, WindowInsets in) {
        v.setPadding(0, 0, 0, 0);
        Diag.put("finestra", v.getWidth() + "×" + v.getHeight() + " · margini sistema " + in.getSystemWindowInsetLeft() + ","
                + in.getSystemWindowInsetTop() + "," + in.getSystemWindowInsetRight() + "," + in.getSystemWindowInsetBottom());
        return in.consumeSystemWindowInsets();
    }

    private void goFullscreen() {
        View d = getWindow().getDecorView();
        if (d.getSystemUiVisibility() != IMMERSIVE) d.setSystemUiVisibility(IMMERSIVE);
    }

    /** 1.0.0: true mentre il launcher è davanti (onResume..onPause), per sapere se Home arriva "da dentro". */
    private boolean inFront;

    // Calm Launcher: se DiPlay prende lo schermo nei primi 30s dall'avvio, ripremi Home e torna al launcher.
    // Mira SOLO a DiPlay (tutte le varianti del pacchetto: com.shihab.diplay, .hudtest, e la vecchia com.shilapi.xcertplay):
    // la retrocamera e ogni altra app non vengono mai toccate. Rispetta le aperture volute dall'utente.
    private static final long RECLAIM_WINDOW_MS = 30_000L;

    private static boolean isDiPlay(String pkg) {
        return pkg != null && (pkg.startsWith("com.shihab.diplay") || pkg.equals("com.shilapi.xcertplay"));
    }
    private long bootAt, userLaunchAt;
    private int reclaimCount;

    private void noteUserLaunch() { userLaunchAt = android.os.SystemClock.elapsedRealtime(); }

    private String topPackage() {
        try {
            android.app.ActivityManager am = (android.app.ActivityManager) getSystemService(ACTIVITY_SERVICE);
            java.util.List<android.app.ActivityManager.RunningTaskInfo> tasks = am.getRunningTasks(1);
            if (tasks != null && !tasks.isEmpty() && tasks.get(0).topActivity != null)
                return tasks.get(0).topActivity.getPackageName();
        } catch (Exception ignored) {}
        return null;
    }

    // Calm Launcher: il menu clima di sistema (com.saicmotor.hmi.hvac) a volte si apre da solo quando si tocca
    // un comando di riscaldamento. Dopo un comando clima lo sorveglio per qualche secondo e, se compare senza
    // che l'utente l'abbia aperto apposta (userLaunchAt recente = apertura voluta, non tocco), torno al launcher.
    // Il menu clima di sistema può arrivare da più pacchetti SAIC (hvac, climate, il servizio veicolo).
    private static boolean isClimatePkg(String p) {
        if (p == null) return false;
        return p.contains("hvac") || p.contains("climate") || p.contains("aircond")
                || "com.saicmotor.hmi.hvac".equals(p);
    }
    private int climateGuardTicks;
    private String climateSeen;   // ultimo pacchetto estraneo visto durante la sorveglianza, per il log
    private final Runnable climateGuard = new Runnable() {
        @Override public void run() {
            try {
                if (prefs != null && prefs.reclaimScreen()) {
                    long now = android.os.SystemClock.elapsedRealtime();
                    String top = topPackage();
                    // registra che cosa compare in primo piano (diverso dal launcher), così si vede nel log il pacchetto vero
                    if (top != null && !getPackageName().equals(top) && !top.equals(climateSeen)) {
                        climateSeen = top;
                        com.mg4.launcher.svc.Diag.put("clima.sorveglia", "in primo piano: " + top);
                    }
                    if (now - userLaunchAt >= 2500L && isClimatePkg(top)) {
                        com.mg4.launcher.svc.Diag.put("ripresa.clima", "menu clima di sistema (" + top + ") comparso da solo: torno al launcher");
                        startActivity(new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
                                .setComponent(new ComponentName(MainActivity.this, MainActivity.class))
                                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_REORDER_TO_FRONT));
                        climateGuardTicks = 0;
                        return;
                    }
                }
                if (climateGuardTicks-- > 0 && root != null) root.postDelayed(this, 300);
            } catch (Exception ignored) {}
        }
    };

    @Override
    public void guardClimateMenu() {
        if (root == null || prefs == null || !prefs.reclaimScreen()) return;
        climateGuardTicks = 14;   // ~14 × 300 ms ≈ 4 s di sorveglianza
        climateSeen = null;
        root.removeCallbacks(climateGuard);
        root.postDelayed(climateGuard, 250);
    }

    private final Runnable reclaim = new Runnable() {
        @Override public void run() {
            try {
                if (prefs == null || !prefs.reclaimScreen()) return;
                long now = android.os.SystemClock.elapsedRealtime();
                if (now - bootAt > RECLAIM_WINDOW_MS) return;   // solo finestra iniziale
                if (inFront) return;                            // gia' tornato davanti
                if (now - userLaunchAt < 2500L) return;         // l'utente ha aperto qualcosa apposta
                if (reclaimCount >= 3) return;                  // niente ping-pong infinito
                if (!isDiPlay(topPackage())) return;   // SOLO DiPlay (mai retrocamera o altro)
                reclaimCount++;
                com.mg4.launcher.svc.Diag.put("ripresa.schermo", "DiPlay in primo piano all'avvio: torno al launcher (" + reclaimCount + ")");
                startActivity(new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
                        .setComponent(new ComponentName(MainActivity.this, MainActivity.class))
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_REORDER_TO_FRONT));
            } catch (Exception ignored) {}
        }
    };

    @Override
    protected void onPause() {
        inFront = false;
        super.onPause();
        // 1.0.6: il launcher cede lo schermo (spesso a DiPlay): attiva ora l'instradamento del microfono VR,
        // così la cattura di DiPlay sente la voce. Il parametro resta impostato per tutta la sessione.
        if (prefs != null && prefs.diplayMicFix()) com.mg4.launcher.svc.DiPlayMic.enable(this);
        if (!wrongFirmware && prefs != null && prefs.reclaimScreen() && root != null
                && android.os.SystemClock.elapsedRealtime() - bootAt <= RECLAIM_WINDOW_MS) {
            root.removeCallbacks(reclaim);
            root.postDelayed(reclaim, 900);
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        inFront = true;
        // 1.0.7: ricevi i messaggi WhatsApp (se l'accesso alle notifiche è dato) e mostra il banner calmo
        com.mg4.launcher.svc.WaReader.sink = (sender, text) -> runOnUiThread(() -> showWaBanner(sender, text));
        // Calm Launcher: accende l'hotspot dell'auto (per DiPlay/CarPlay wireless) se è spento; una volta ogni 20s.
        if (!wrongFirmware && prefs != null && prefs.carHotspot()) com.mg4.launcher.svc.CarHotspot.ensureOn(this);
        com.mg4.launcher.svc.RetroReturn.noteLauncherShown("ritorno nello stack (la telecamera era sopra il launcher)");
        // 1.0.3: tornando dall'app Radio l'elenco delle stazioni si rilegge subito
        if (media != null) media.refreshRadioLists("ritorno nel launcher");
        // 1.0.3: stato del telefono riletto (riquadro "Preferiti telefono"), anche se gli avvisi del servizio non arrivano
        com.mg4.launcher.svc.PhoneClient.get(this).refresh();
        if (wrongFirmware) {
            goFullscreen();
            return;
        }
        // avvio sicuro: tornati nel launcher dopo aver aperto apposta la home MG → la sua schermata si rispegne
        new Thread(() -> {
            Context app = getApplicationContext();
            if (com.mg4.launcher.svc.HomeLock.option(app) && com.mg4.launcher.svc.HomeMode.active(app)
                    && !com.mg4.launcher.svc.HomeLock.mgDisabled(app)) com.mg4.launcher.svc.HomeLock.apply(app, "ritorno nel launcher");
        }, "mg4-homelock").start();
        askOfficina();
        goFullscreen();
        // 1.0.0: se giorno/notte è cambiato mentre il launcher era dietro e l'avviso non è arrivato, si ricostruisce qui
        if (theme != null && root != null && com.mg4.launcher.ui.Theme.wouldBeDay(this, prefs) != theme.day) {
            com.mg4.launcher.svc.Diag.put("tema.ripreso", "cambio recuperato al ritorno nel launcher");
            IconStyler.clearCache();
            build();
        }
    }

    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (hasFocus) goFullscreen();
    }

    private void build() {
        theme = Theme.resolve(this, prefs);
        Ui.K = prefs.uiScaleFactor();
        root.setBackgroundColor(theme.bg);
        root.removeAllViews();
        root.removeCallbacks(hidePopup);
        updPopup = null;
        // 1.0.5: con mappa a sfondo c'è una pagina "solo mappa" tutta a sinistra, quindi la Home è all'indice 1.
        boolean bg = prefs.mapBackground() && prefs.liveMap();
        homeIndex = bg ? 1 : 0;
        appsIndex = bg ? 2 : 1;
        settingsIndex = appsIndex + 1;
        int keepPage = pager != null ? pager.page() : homeIndex;
        bgLiveMap = null;   // ricreata sotto solo in modalità mappa a sfondo
        pager = new Pager(this);
        home = new HomeView(this, theme, prefs, this, vehicle, media, nav);
        // Autotest passivo: dopo il layout, il launcher scrive nel log se l'animazione è pronta e da che lato
        // sono i pannelli, così un solo log conferma tutto senza doverlo provare in auto.
        final HomeView homeForTest = home;
        if (root != null) root.postDelayed(() -> { if (home == homeForTest) homeForTest.selfTest(); }, 6000);
        apps = new AppsView(this, theme, catalog, prefs, this);
        // 1.0.5: mappa a sfondo = sfondo FISSO dietro tutte le pagine (come lo sfondo di un telefono): non scorre.
        // La mappa e il velo vivono nella root, dietro il Pager; le pagine sono trasparenti e scorrono sopra.
        if (bg) {
            boolean mapNight = prefs.nightDim() && !com.mg4.launcher.svc.DayNight.get(this).isDay();
            // calm.120/121: mappa a sfondo = niente scritta via nella webview (si sovrapponeva a clima/app); il nome
            // via va come testo nativo centrato sotto l'auto sulla home.
            bgLiveMap = new com.mg4.launcher.ui.LiveMap(this, mapNight, 0.5f, 0.5f, false, false, true);
            bgLiveMap.setStreetSink(name -> {
                if (home != null) home.showHomeStreet(name);
                setCleanStreet(name);
            });
            bgLiveMap.setKeepScreenOn(true);   // calm.121: niente salvaschermo mentre la mappa è a tutto schermo
            root.addView(bgLiveMap, new FrameLayout.LayoutParams(-1, -1));
            android.view.View scrim = new android.view.View(this);
            scrim.setBackground(new android.graphics.drawable.GradientDrawable(
                    android.graphics.drawable.GradientDrawable.Orientation.LEFT_RIGHT,
                    new int[]{0xD9000000, 0x40000000, 0x14000000, 0x40000000, 0xE6000000}));
            root.addView(scrim, new FrameLayout.LayoutParams(-1, -1));
            // pagina "solo mappa" tutta a sinistra: trasparente sulla mappa fissa, con un orologio digitale
            // a sinistra, a metà altezza e leggermente rientrato (come lo sfondo di un telefono).
            FrameLayout cleanPage = new FrameLayout(this);
            cleanClock = null;
            cleanDate = null;
            cleanStreet = null;
            LinearLayout clockCol = new LinearLayout(this);
            clockCol.setOrientation(LinearLayout.VERTICAL);
            // le voci della pagina "solo mappa" si accendono/spengono dalle Impostazioni (sezione Home)
            clockCol.setClipChildren(false);
            clockCol.setClipToPadding(false);
            cleanPage.setClipChildren(false);
            if (prefs.mapClock()) {
                cleanClock = new android.widget.TextView(this);
                cleanClock.setTextColor(0xFFFFFFFF);
                // 1.0.5: dimensione in DIP, NON in SP: l'orologio non deve seguire il font di sistema. Con un
                // font grande (accessibilità) a 76sp il testo debordava dal suo spazio e si vedevano solo le ore
                // ("10:") senza i minuti. In DIP la dimensione è fissa e "10:50" ci sta sempre.
                cleanClock.setTextSize(android.util.TypedValue.COMPLEX_UNIT_DIP, 76);
                cleanClock.setTypeface(com.mg4.launcher.ui.Ui.LIGHT);
                cleanClock.setMaxLines(1);
                cleanClock.setEllipsize(null);
                cleanClock.setHorizontallyScrolling(false);   // niente scorrimento orizzontale (tagliava i minuti)
                cleanClock.setIncludeFontPadding(false);
                cleanClock.setGravity(android.view.Gravity.START);
                // larghezza esplicita e generosa: il font sottile non può misurare stretto e tagliare la riga
                clockCol.addView(cleanClock, new LinearLayout.LayoutParams(
                        com.mg4.launcher.ui.Ui.dp(this, 380), LinearLayout.LayoutParams.WRAP_CONTENT));
            }
            if (prefs.mapDate()) {
                cleanDate = new android.widget.TextView(this);
                cleanDate.setTextColor(0xCCFFFFFF);
                cleanDate.setTextSize(android.util.TypedValue.COMPLEX_UNIT_DIP, 24);   // 1.0.5: in DIP come l'orologio
                cleanDate.setTypeface(com.mg4.launcher.ui.Ui.MEDIUM);
                clockCol.addView(cleanDate, com.mg4.launcher.ui.Ui.margins(
                        new LinearLayout.LayoutParams(-2, -2), com.mg4.launcher.ui.Ui.dp(this, 4), 0, 0, 0));
            }
            // 1.0.7: nome della strada corrente sotto l'ora/data, sulla pagina mappa a tutto schermo
            cleanStreet = new android.widget.TextView(this);
            cleanStreet.setTextColor(0xCCFFFFFF);
            cleanStreet.setTextSize(android.util.TypedValue.COMPLEX_UNIT_DIP, 22);
            cleanStreet.setTypeface(com.mg4.launcher.ui.Ui.MEDIUM);
            cleanStreet.setMaxLines(1);
            cleanStreet.setEllipsize(android.text.TextUtils.TruncateAt.END);
            cleanStreet.setVisibility(View.GONE);
            clockCol.addView(cleanStreet, com.mg4.launcher.ui.Ui.margins(
                    new LinearLayout.LayoutParams(com.mg4.launcher.ui.Ui.dp(this, 380), -2), 0, com.mg4.launcher.ui.Ui.dp(this, 6), 0, 0));
            FrameLayout.LayoutParams clp = new FrameLayout.LayoutParams(-2, -2,
                    android.view.Gravity.START | android.view.Gravity.CENTER_VERTICAL);
            clp.leftMargin = com.mg4.launcher.ui.Ui.dp(this, 72);
            cleanPage.addView(clockCol, clp);
            pager.addView(cleanPage);
            updateCleanClock();
        }
        pager.addView(home);
        pager.addView(apps);
        settings = new SettingsView(this, theme, prefs, this);
        pager.addView(settings);
        pager.setListener(p -> {
            if (p == appsIndex) apps.reload();
        });
        root.addView(pager, new FrameLayout.LayoutParams(-1, -1));
        pager.show(Math.min(keepPage, pager.getChildCount() - 1), false);
        home.onVehicle(vehicle.last());
        home.onConn(conn.last());
        home.onMedia(media.last());
        home.onNav(nav.last());
        getWindow().setStatusBarColor(theme.bg);
        root.requestApplyInsets();
    }

    @Override
    protected void onStart() {
        super.onStart();
        if (wrongFirmware) return;
        // il collegamento ai servizi resta attivo; qui si riprendono solo le letture periodiche
        vehicle.resume();
        conn.resume();
        if (home != null) home.updateClock();
        media.resume();
        nav.resume();
    }

    @Override
    protected void onStop() {
        if (home != null) home.pauseChargeAnim();   // 1.0.4: animazione ferma con il launcher in secondo piano
        super.onStop();
        if (wrongFirmware) return;
        vehicle.pause();
        conn.pause();
        media.pause();
        nav.pause();
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        root.removeCallbacks(saveDiag);
        logs.stop();
        if (wrongFirmware) return;
        root.removeCallbacks(autoCheck);
        root.removeCallbacks(hidePopup);
        root.removeCallbacks(forceRetry);
        root.removeCallbacks(reclaim);
        vehicle.stop();
        conn.stop();
        try {
            unregisterReceiver(clockTick);
        } catch (Exception ignored) {
        }
        try {
            unregisterReceiver(screenOn);
        } catch (Exception ignored) {
        }
        try {
            unregisterReceiver(usbReport);
        } catch (Exception ignored) {
        }
        com.mg4.launcher.svc.DayNight.get(this).stop();
        media.stop();
        if (carplayNav != null) carplayNav.stop();   // calm.118
        com.mg4.launcher.svc.ClusterFeed.stop();   // calm.130
        nav.stop();
        try {
            unregisterReceiver(packages);
        } catch (Exception ignored) {
        }
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        if (wrongFirmware) return;
        // tasto Home: torna sempre alla schermata principale
        // 1.0.0 (issue #19): con il launcher già davanti chiude anche ogni popup aperto (Clima, Comfort, Guida,
        // conferme, elenchi, avvisi)
        com.mg4.launcher.svc.RetroReturn.noteLauncherShown("intent HOME del sistema");
        if (inFront) closePopups("tasto Home");
        if (pager != null) pager.show(homeIndex, true);
    }

    /** Toglie dalla schermata tutto ciò che non è la home/app o le impostazioni: popup dei gruppi, conferme, avvisi. */
    private void closePopups(String why) {
        int n = 0;
        if (home != null && home.closePopup()) n++;
        if (root != null) {
            for (int i = root.getChildCount() - 1; i >= 0; i--) {
                View v = root.getChildAt(i);
                if (v == pager || v == settings) continue;
                root.removeViewAt(i);
                n++;
            }
        }
        com.mg4.launcher.svc.Diag.put("home.popupChiusi", n + " (" + why + ")");
    }

    @Override
    public void onBackPressed() {
        if (wrongFirmware) return;
        if (pager != null && pager.page() != homeIndex) pager.show(homeIndex, true);
        // altrimenti il launcher resta dov'è
    }

    @Override
    public void onConfigurationChanged(Configuration cfg) {
        super.onConfigurationChanged(cfg);
        if (wrongFirmware) {
            if (L.init(this, prefs.language())) showWrongFirmware();
            return;
        }
        // lingua di sistema cambiata: con "Automatica" il launcher la segue subito
        if (L.init(this, prefs.language())) {
            catalog.refreshLabels();
            build();
            return;
        }
        if (cfg.uiMode != lastUiMode) {
            lastUiMode = cfg.uiMode;
            // 1.0.2: il cambio si applica dopo 60 s di conferma (DayNight richiama la ricostruzione)
            com.mg4.launcher.svc.DayNight.get(this).onConfigurationChanged();
        }
    }

    private final BroadcastReceiver clockTick = new BroadcastReceiver() {
        @Override
        public void onReceive(Context c, Intent i) {
            if (home != null) home.updateClock();
            updateCleanClock();
            logoPacksTick();
            // 1.0.6: mentre DiPlay è davanti, riasserisce l'instradamento del microfono VR (nel caso la chip lo azzeri)
            if (prefs != null && prefs.diplayMicFix() && isDiPlay(topPackage()))
                com.mg4.launcher.svc.DiPlayMic.enable(c);
        }
    };

    // 1.0.5: orologio digitale della pagina "solo mappa" (mappa a sfondo). Stesso formato ora della Home.
    private void updateCleanClock() {
        if (cleanClock == null) return;
        java.util.Date now = new java.util.Date();
        boolean h24 = android.text.format.DateFormat.is24HourFormat(this);
        cleanClock.setText(new java.text.SimpleDateFormat(h24 ? "HH:mm" : "h:mm", L.locale()).format(now));
        if (cleanDate != null) cleanDate.setText(new java.text.SimpleDateFormat("EEE d MMM", L.locale()).format(now));
    }

    // ---- pacchetti loghi radio: download quando arriva la rete, zip su chiavetta da installare ----------

    private int logoTicks;

    private void logoPacksTick() {
        com.mg4.launcher.svc.LogoPacks lp = com.mg4.launcher.svc.LogoPacks.get(this);
        lp.tick();
        if (logoTicks++ % 2 != 0) return;   // la chiavetta si controlla ogni 2 minuti
        new Thread(() -> {
            java.util.List<java.io.File> zips = lp.usbPacksToOffer();
            for (java.io.File f : zips) root.post(() -> offerUsbPack(lp, f));
        }, "mg4-usb-loghi").start();
    }

    private void offerUsbPack(com.mg4.launcher.svc.LogoPacks lp, java.io.File f) {
        if (isFinishing()) return;
        String cc = f.getName().substring(0, 2).toUpperCase(java.util.Locale.ROOT);
        com.mg4.launcher.ui.Confirm.show(root, theme, L.s(R.string.logos_usb_title),
                L.f(R.string.logos_usb_msg, com.mg4.launcher.svc.LogoPacks.countryName(cc), f.getParent()),
                L.s(R.string.btn_cancel), L.s(R.string.btn_install), () -> lp.installUsb(f, true));
        lp.installUsb(f, false);   // proposto una volta sola, anche se si annulla
    }

    private final BroadcastReceiver packages = new BroadcastReceiver() {
        @Override
        public void onReceive(Context c, Intent i) {
            IconStyler.clearCache();
            if (apps != null) apps.reload();
        }
    };

    // --- HomeView.Host ------------------------------------------------------------------------

    @Override
    public void openApps() {
        if (pager != null) pager.show(appsIndex, true);
    }

    @Override
    public void openSettings() {
        if (pager != null) pager.show(settingsIndex, true);
    }

    @Override
    public void launch(String pkg, String cls) {
        noteUserLaunch();
        catalog.launchComponent(pkg, cls);
    }

    /** Come la home originale (EnergyView): ChargeManagementActivity con l'extra "module" = scheda da aprire. */
    @Override
    public void openEnergy(String module) {
        noteUserLaunch();
        // se ChargeManagementActivity non esiste su questo firmware si apre l'app Impostazioni veicolo
        Intent i = catalog.resolveLaunch("com.saicmotor.hmi.vehiclesettings",
                "com.saicmotor.hmi.vehiclesettings.chargemanagement.ui.ChargeManagementActivity");
        if (i == null) return;
        try {
            startActivity(i.putExtra("module", module).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        } catch (Exception e) {
            com.mg4.launcher.svc.Diag.error("energia " + module, e.toString());
        }
    }

    @Override
    public boolean canLaunch(String pkg, String cls) {
        return catalog.canLaunch(pkg, cls);
    }

    @Override
    public FrameLayout overlay() {
        return root;
    }

    @Override
    public void setNowPlaying(String text) {
        // 1.0.5: inoltra il brano in corso alla mappa a sfondo (se attiva); altrimenti non fa nulla
        com.mg4.launcher.ui.LiveMap lm = bgLiveMap;
        if (lm != null) lm.setNowPlaying(text);
    }

    @Override
    public void launchNavigator() {
        launchNavigator(prefs.navApp());
    }

    /** Apre il navigatore scelto: MG, quello del telefono (CarPlay/Android Auto) o un'app installata. */
    @Override
    public void launchNavigator(String which) {
        noteUserLaunch();
        // 1.0.5: il navigatore non deve restare (o finire) nel riquadro mentre lo si apre a tutto schermo
        com.mg4.launcher.ui.NavWindow.releaseActive("navigatore aperto a tutto schermo");
        boolean phone = media.last().deviceType != 0;
        if (Prefs.NAV_PHONE.equals(which) || (Prefs.NAV_AUTO.equals(which) && phone)) {
            if (phone) {
                media.openProjection();
                media.openRemoteNavigation();
                return;
            }
        } else if (!Prefs.NAV_AUTO.equals(which) && !Prefs.NAV_MG.equals(which)) {
            // 1.0.4 (issue #27): app di navigazione scelta; se non c'è più si apre quella MG, senza crash
            Intent li = null;
            try {
                li = getPackageManager().getLaunchIntentForPackage(which);
            } catch (Exception ignored) {
            }
            if (li != null) {
                try {
                    startActivity(li.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
                    Diag.put("nav.appScelta", which + " · aperta");
                    return;
                } catch (Exception e) {
                    Diag.error("navigatore.app", e.toString());
                }
            }
            Diag.put("nav.appScelta", which + " · non disponibile: apro la navigazione MG");
        }
        Intent i = catalog.navIntent(nav.last().mapPackage);
        if (i != null) {
            try {
                startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
                return;
            } catch (Exception e) {
                Diag.error("navigatore.apri", e.toString());
            }
        }
        nav.openNavigator();
    }

    @Override
    public java.util.List<AppCatalog.App> otherNavApps() {
        return catalog.otherNavApps(nav.last().mapPackage);
    }

    /**
     * 1.0.4 (punto F5): prova dell'animazione di ricarica. Usa il pacchetto del colore scelto se c'è, altrimenti uno zip
     * animazione-<colore>.zip nella cartella principale della chiavetta USB. Si chiudono le impostazioni e la prova
     * gira sull'auto della home: aggancio → loop (3 giri) → finita → sgancio.
     */
    @Override
    public VehicleClient vehicle() {
        return vehicle;
    }

    @Override
    public void previewStandby() { if (home != null) home.previewStandby(); }

    @Override
    public void testNightDim() { if (home != null) home.testNightDim(); }

    @Override
    public void testChargeAnimation() {
        String color = Prefs.CAR_COLORS[prefs.carColorIndex()];
        new Thread(() -> {
            java.io.File dir;
            String slug;
            if (com.mg4.launcher.svc.ChargePack.complete(this, color)) {
                dir = com.mg4.launcher.svc.ChargePack.dir(this, color);
                slug = com.mg4.launcher.svc.ChargePack.slug(color);
                Diag.put("ricarica.prova", "pacchetto " + color + " installato");
            } else {
                Object[] usb = com.mg4.launcher.svc.ChargePack.loadFromUsb(this);
                if (usb == null) {
                    runOnUiThread(() -> android.widget.Toast.makeText(this, L.s(R.string.anim_test_missing), android.widget.Toast.LENGTH_LONG).show());
                    Diag.put("ricarica.prova", "nessun pacchetto: né scaricato né zip animazione-<colore>.zip sulla chiavetta");
                    return;
                }
                dir = (java.io.File) usb[0];
                slug = (String) usb[1];
            }
            // GIF: riproduzione nativa, nessuna preparazione di fotogrammi necessaria.
            runOnUiThread(() -> {
                if (onSettingsPage()) closeSettings();
                if (home != null) home.testChargeAnim(dir, slug, () -> Diag.put("ricarica.prova", "finita · " + slug));
            });
        }, "mg4-prova-animazione").start();
    }

    @Override
    public java.util.List<AppCatalog.App> navCandidateApps() {
        return catalog.navCandidateApps(nav.last().mapPackage);
    }

    @Override
    public java.util.List<AppCatalog.App> allLaunchableApps() {
        return catalog.userApps();
    }

    // --- AppsView.Host ------------------------------------------------------------------------

    @Override
    public FrameLayout overlayRoot() {
        return root;
    }

    @Override
    public void closeApps() {
        if (pager != null) pager.show(homeIndex, true);
    }

    @Override
    public String navPackageHint() {
        return nav.last().mapPackage;
    }

    // --- SettingsView.Host --------------------------------------------------------------------

    @Override
    public void reconnectDiplay() {
        new Thread(() -> {
            String pkg = installedDiPlay();
            if (pkg == null) { com.mg4.launcher.svc.Diag.put("diplay.reconnect", "nessuna DiPlay installata"); return; }
            try {
                android.app.ActivityManager am = (android.app.ActivityManager) getSystemService(ACTIVITY_SERVICE);
                am.getClass().getMethod("forceStopPackage", String.class).invoke(am, pkg);
                com.mg4.launcher.svc.Diag.put("diplay.reconnect", "force-stop " + pkg);
            } catch (Throwable t) {
                com.mg4.launcher.svc.Diag.error("diplay.reconnect", "force-stop: " + t);
            }
            try { Thread.sleep(1400); } catch (InterruptedException ignored) {}
            try {
                android.content.Intent li = getPackageManager().getLaunchIntentForPackage(pkg);
                if (li != null) startActivity(li.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK));
                com.mg4.launcher.svc.Diag.put("diplay.reconnect", "riavviata " + pkg);
            } catch (Throwable t) {
                com.mg4.launcher.svc.Diag.error("diplay.reconnect", "launch: " + t);
            }
        }, "diplay-reconnect").start();
    }

    /** Pacchetto DiPlay installato (qualsiasi variante), o null. */
    private String installedDiPlay() {
        try {
            for (android.content.pm.PackageInfo pi : getPackageManager().getInstalledPackages(0)) {
                if (isDiPlay(pi.packageName)) return pi.packageName;
            }
        } catch (Throwable ignored) {}
        return null;
    }

    @Override
    public void closeSettings() {
        if (pager != null) pager.show(homeIndex, true);
    }

    private boolean onSettingsPage() {
        return pager != null && pager.page() == settingsIndex;
    }

    /** 1.0.7: nome strada sotto ora/data nella pagina mappa a tutto schermo (si nasconde se vuoto). */
    private void setCleanStreet(String name) {
        if (cleanStreet == null) return;
        String n = name == null ? "" : name.trim();
        cleanStreet.setText(n);
        cleanStreet.setVisibility(n.isEmpty() ? View.GONE : View.VISIBLE);
    }

    /** 1.0.7: banner WhatsApp calmo in cima alla home; al tocco legge il messaggio ad alta voce. */
    private void showWaBanner(String sender, String text) {
        try {
            if (prefs == null || !prefs.waReadAloud() || root == null || theme == null) return;
            if (waBanner != null) { try { root.removeView(waBanner); } catch (Throwable e) {} waBanner = null; }
            final String msg = (sender == null ? "WhatsApp" : sender) + ": " + (text == null ? "" : text);
            int pad = com.mg4.launcher.ui.Ui.dp(this, 22);
            LinearLayout b = new LinearLayout(this);
            b.setOrientation(LinearLayout.VERTICAL);
            b.setBackground(com.mg4.launcher.ui.Ui.round(theme.panel, com.mg4.launcher.ui.Ui.dp(this, 18)));
            b.setPadding(pad, com.mg4.launcher.ui.Ui.dp(this, 16), pad, com.mg4.launcher.ui.Ui.dp(this, 16));

            // area "ascolta": tocca per farlo leggere ad alta voce
            LinearLayout hear = new LinearLayout(this);
            hear.setOrientation(LinearLayout.VERTICAL);
            hear.setClickable(true);
            hear.addView(com.mg4.launcher.ui.Ui.text(this, sender == null ? "WhatsApp" : sender, 20, theme.text, com.mg4.launcher.ui.Ui.MEDIUM));
            TextView tx = com.mg4.launcher.ui.Ui.text(this, (text == null ? "" : text) + "    ·  tap to hear", 16, theme.sub, com.mg4.launcher.ui.Ui.REGULAR);
            tx.setMaxLines(2);
            tx.setEllipsize(android.text.TextUtils.TruncateAt.END);
            hear.addView(tx);
            hear.setOnClickListener(v -> com.mg4.launcher.svc.Speak.say(this, msg));
            b.addView(hear);

            // "Reply with Siri": avvia Siri via Bluetooth hands-free, così usa il microfono dell'auto
            TextView reply = com.mg4.launcher.ui.Ui.text(this, "Reply with Siri", 16, theme.text, com.mg4.launcher.ui.Ui.MEDIUM);
            reply.setBackground(com.mg4.launcher.ui.Ui.round(theme.chip, com.mg4.launcher.ui.Ui.dp(this, 14)));
            int rpx = com.mg4.launcher.ui.Ui.dp(this, 18), rpy = com.mg4.launcher.ui.Ui.dp(this, 10);
            reply.setPadding(rpx, rpy, rpx, rpy);
            reply.setClickable(true);
            reply.setOnClickListener(v -> {
                try {
                    String r = com.mg4.launcher.svc.BtSiri.triggerSiri(this);
                    android.widget.Toast.makeText(this, r, android.widget.Toast.LENGTH_SHORT).show();
                } catch (Throwable e) {}
            });
            LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(-2, -2);
            rlp.topMargin = com.mg4.launcher.ui.Ui.dp(this, 12);
            b.addView(reply, rlp);

            FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(
                    com.mg4.launcher.ui.Ui.dp(this, 620), -2,
                    android.view.Gravity.TOP | android.view.Gravity.CENTER_HORIZONTAL);
            lp.topMargin = com.mg4.launcher.ui.Ui.dp(this, 20);
            waBanner = b;
            root.addView(b, lp);
            final View toRemove = b;
            root.postDelayed(() -> { try { if (waBanner == toRemove) { root.removeView(toRemove); waBanner = null; } } catch (Throwable e) {} }, 15_000);
        } catch (Throwable e) {}
    }

    @Override
    public void settingsChanged(boolean rebuild) {
        if (rebuild) {
            IconStyler.clearCache();
            build();
            com.mg4.launcher.ui.Ui.fadeIn(home);   // 1.0.5: dissolvenza morbida alla ricostruzione (es. mappa a sfondo)
            openSettings();
        } else if (home != null) {
            home.applyCarLook();
            home.refreshNav();
            home.onVehicle(vehicle.last());
        }
    }

    @Override
    public void languageChanged() {
        L.init(this, prefs.language());
        catalog.refreshLabels();
        IconStyler.clearCache();
        build();
        openSettings();
    }

    @Override
    public Updater updater() {
        return updater;
    }

    @Override
    public com.mg4.launcher.svc.LogUploader logs() {
        return logs;
    }

    @Override
    public void openOriginalHome() {
        try {
            com.mg4.launcher.svc.HomeLock.release(this, "home MG aperta apposta");
            // aperta apposta: il controllo all'accensione per un po' non deve riportare il nostro launcher
            com.mg4.launcher.svc.BootWatcher.userOpenedOriginal(this);
            startActivity(new Intent(Intent.ACTION_MAIN)
                    .setComponent(new ComponentName("com.saicmotor.hmi.launcher", "com.saicmotor.hmi.launcher.ui.MainActivity"))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        } catch (Exception e) {
            Diag.error("home originale", e.toString());
        }
    }
}
