package com.mg4.launcher.ui;

import android.content.Context;
import android.os.SystemClock;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.mg4.launcher.L;
import com.mg4.launcher.R;
import com.mg4.launcher.svc.CarFeatures;
import com.mg4.launcher.svc.MediaClient;
import com.mg4.launcher.svc.MusicPlayer;
import com.mg4.launcher.svc.Subsonic;
import com.mg4.launcher.svc.NavClient;
import com.mg4.launcher.svc.Sfx;
import com.mg4.launcher.svc.VehicleClient;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/** Home in stile Tesla (MG4, SWI68): auto + energia a sinistra, pannello Mappa/Media/CarPlay a destra, barra in basso. */
public final class HomeView extends LinearLayout {

    /** Azioni che la home chiede all'activity. */
    public interface Host {
        void openApps();

        void openSettings();

        void launch(String pkg, String cls);

        /** Gestione energia dell'auto su una scheda: "ChargeManagementFragment" o "DischargeManagementFragment" (V2L). */
        void openEnergy(String module);

        void launchNavigator();

        void launchNavigator(String which);

        java.util.List<com.mg4.launcher.apps.AppCatalog.App> otherNavApps();

        /** False se l'app originale non esiste su questo firmware (il pulsante si disattiva). */
        boolean canLaunch(String pkg, String cls);

        /** Dopo un comando clima: se il menu clima di sistema compare da solo, riportalo via (torna al launcher). */
        void guardClimateMenu();

        /** Contenitore a tutto schermo per le conferme. */
        FrameLayout overlay();

        /** 1.0.5: brano in riproduzione da mostrare sulla mappa a sfondo ("Via | Brano"); stringa vuota = niente. */
        void setNowPlaying(String text);
    }

    private static final int TAB_MAP = 0, TAB_MEDIA = 1, TAB_PHONE = 2;

    private final Theme t;
    private final Prefs prefs;
    private final Host host;
    private final VehicleClient vehicle;
    private final MediaClient media;
    private final NavClient nav;

    // pannello auto
    private TextView clockTv, dateTv;
    private FrameLayout acBtn, autoBtn;
    private FrameLayout frontFogBtn, rearFogBtn, recircBtn;
    private TextView rangeTv, rangeUnitTv, socTv, statusTv;
    private ImageView statusIcon;
    // pulsanti di ricarica (opzione)
    private LinearLayout chargeRow;
    private View limitBtn, currentBtn, startBtn, unlockBtn, reserveBtn;
    private TextView limitVal, currentVal, startLabel, startVal, unlockVal, reserveVal;
    private VehicleClient.State lastVehicle = new VehicleClient.State();
    private Bars.Progress battery;
    private CarView car;
    private ChargeAnimView chargeAnim;

    // pannello destro
    private FrameLayout right;
    private View mapPanel, mediaPanel, phonePanel;
    private TextView tabMap, tabMedia, tabPhone;
    /**
     * 1.0.4 (nuova grafica): misure base (dp, crescono con "Dimensione comandi").
     * SRC_H pulsanti delle sorgenti (+15% rispetto ai 48 di prima), TABS_H riga Mappa/Media (6 + 48 + 6),
     * FAV_H riga dei preferiti, BAND_H riquadro FM/DAB (6 + 60 + 6).
     */
    private static final int SRC_H = 55, TABS_H = 60, FAV_H = 108, BAND_H = 72;
    /** 1.0.4: elenco stazioni a destra, larghezza (× dimensione comandi) e altezza riga (tp, + 2 dp di spazio). */
    private static final int STATION_W = 320, STATION_ROW = 62;
    private View tabsBox, favBottom;

    /** Distanza di Mappa/Media dal fondo del riquadro: centrata sulla riga dei preferiti (che sta a 20 dal fondo). */
    private int tabsBottom() {
        return dp(20) + Math.max(0, (tp(FAV_H) - tp(TABS_H)) / 2);
    }
    private LinearLayout connRow;
    private ImageView connBt, connWifi;
    private TextView connNet;
    private Bars.Signal connBars;
    private int tab = TAB_MAP;
    private boolean bgMap;   // mappa a schermo intero come sfondo (opzione)
    private boolean userPickedTab;
    private boolean wasNavigating;

    // mappa
    private LinearLayout navIdle, navCard, navEta;
    private TextView navCardTitle, navCardSub, navEtaArrive, navEtaMin, navEtaKm;
    // 1.0.5 (PR #31 di sommistica): icona della manovra, via, segnalazione di un'icona mancante
    private ImageView navManeuverIcon;
    private TextView navRoad, missingIconButton, missingIconStatus;
    private TextView streetLabel;   // calm.119: nome della via sotto l'auto (home), al posto della scritta nella mappa
    private boolean missingIconSending;
    private View navHomeBtn, navOfficeBtn;
    private LinearLayout navWith, navWithBox, navPlaces;
    private TextView navDefaultTv;
    private boolean navWithPhone;

    // media
    private LinearLayout srcRow, stationPanel, stationList, stationEmpty, stationHead;
    private android.widget.ScrollView stationScroll;
    private TextView stationTitle, stationCount;
    private String stationSignature = "";
    private int stationBand = -1;
    private String srcSignature = "";
    private int pendingSource, pendingBand;
    private long pendingSourceUntil, pendingBandUntil;
    private TextView mTitle, mSub, mMeta, mPos, mDur, artFreq, artUnit, artBand;
    private ImageView artIcon, artLogo;
    private LinearLayout artRadio, progressRow, bandRow, favRow;
    private LinearLayout upNext;          // calm.150: riquadro "Prossimi" (media/streaming/USB), riempie lo spazio sotto il brano
    private View favScroll;
    private String favSignature = "";
    private Bars.Progress mProgress;
    private ImageView playIcon, miniPlayIcon;
    private TextView[] bandChips;
    // 1.0.2 (issue #25): banda FM/DAB come sotto-opzione della Radio, subito sotto la riga delle sorgenti
    private LinearLayout bandBox, mediaCol;
    private LinearLayout mediaBody;
    private FrameLayout mediaArt;        // 1.0.5: riquadro copertina, per la dissolvenza al cambio brano
    private String lastNpKey = "";       // 1.0.5: chiave del brano mostrato, per animare solo quando cambia
    private LinearLayout mediaCtr;       // 1.0.5: comandi prev/play/next; nascosti in radio (lì non servono)
    private boolean mediaEngaged = false; // 1.0.5: all'avvio il riquadro "in riproduzione" resta nascosto finché
                                          // l'utente non preme Radio/Libreria o parte davvero la musica (niente "Amazon Music")
    private ImageView artCover;
    /** Sorgenti senza scritta (solo icona) quando non c'è spazio accanto ai pulsanti in alto a destra. */
    private boolean srcCompact;
    /** 1.0.4: 0 spazi normali, 1 stretti, 2 strettissimi, 3 solo icone (ultima risorsa, mai vista finora). */
    private int srcFit;
    private View topRightBox;
    /** 1.0.2 (issue #23): pulsante in alto a destra: 0 CarPlay/Android Auto, 1 app scelta, 2 nessuno. */
    private int topMode;
    private String topPkg;

    // telefono
    private TextView phoneTitle, phoneSub, phoneNavDist, phoneNavRoad;
    private LinearLayout phoneNav;

    // barra
    private TextView tempTv, miniTitle, miniSub;
    private ImageView miniArt;
    private View miniArtBox;   // il riquadro dell'icona/copertina nella barra in basso: nascosto se non c'è copertina vera

    private int acTemp = -1;
    private int fanLevel = -1, fanMin = 1, fanMax = 11;
    private long localTempUntil, localFanUntil;
    private TextView fanTv, outTv, inTv;
    private VehicleClient.State lastInsideState;
    private LinearLayout tpmsRow, tpmsFront, tpmsRear;
    private FrameLayout seatLeftBtn, seatRightBtn, wheelBtn;
    // 0.8.2: gruppi Clima / Comfort, LKA e OPD
    private boolean grouped;
    private FrameLayout climaGroup, comfortGroup;
    private View tempBoxView;   // 1.0.5: il numero dei gradi è l'ancora del pannello clima (niente più pulsante dedicato)
    private LinearLayout climaDots, comfortDots;
    /** Gruppo Guida (0.9.5): LKA, One Pedal, assistente ACC/TJA e pedale del freno in un solo pulsante. */
    private FrameLayout guidaGroup, projBtn;
    private LinearLayout guidaDots;
    private int recircIcon;
    private View barView;
    private View carPanelView;   // Calm Launcher: ancora del picker modalita' guida
    private GroupPopup popup;
    private ImageView outIcon;

    /** Spazio lasciato libero in alto a sinistra quando la barra di sistema disegna la spia luci. */
    private static final int SYSTEM_LIGHT_INSET = 64;
    /** Home specchiata (guida a destra) e spia luci di sistema presente. */
    private final boolean rhd, sysIndicator;
    /** Barra in basso grande (opzione): misure fisse in px, indipendenti da "Dimensione comandi". */
    private final boolean big;
    // Calm Launcher: alone bordo per la modalita' di guida (letta da MG4 Control)
    private volatile String driveMode;
    private Thread glowPoller;
    private volatile boolean glowRun;
    private final android.graphics.Paint glowPaint = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
    private int autoLevel = 3;          // modo Auto: 3 Siri, 2 Pulse, 1 Static (scende se l'animazione rallenta)
    private long lastFrameNanos;
    private float frameAvgMs;
    private int autoGrace;
    private MusicBrowser music;   // Calm Launcher: libreria Navidrome/Subsonic nel launcher
    private android.media.browse.MediaBrowser musicBrowser;      // connessione persistente per i comandi
    private android.media.session.MediaController musicCtl;
    private android.media.session.MediaController.Callback musicCb;
    private MusicPlayer musicPlayer;   // Calm Launcher: lettore diretto Subsonic/Navidrome
    private boolean directAudio;       // il lettore diretto e' la sorgente attiva nel pannello

    private boolean libShowing;   // il riquadro media sta mostrando la libreria (non una sorgente dell'auto)

    private void setArt(ImageView v, android.graphics.Bitmap art) {
        if (v == null) return;
        if (art != null) { v.clearColorFilter(); v.setImageBitmap(art); }
        else { v.setColorFilter(t.sub, android.graphics.PorterDuff.Mode.SRC_IN); v.setImageResource(R.drawable.ic_music); }
    }

    /** true se la libreria (Ultrasonic/Navidrome) ha una sessione attiva. */
    private boolean musicActive() {
        if (musicCtl == null) return false;
        android.media.session.PlaybackState ps = musicCtl.getPlaybackState();
        return ps != null && (ps.getState() == android.media.session.PlaybackState.STATE_PLAYING
                || ps.getState() == android.media.session.PlaybackState.STATE_PAUSED
                || ps.getState() == android.media.session.PlaybackState.STATE_BUFFERING);
    }
    /** Calm Launcher: il lettore diretto ha cambiato brano o play/pausa -> aggiorna pannello e barra. */
    void onDirectChanged(Subsonic.Song song, boolean playing) {
        directAudio = (song != null);
        applyDirectToPanel();
        if (music != null) music.updateNowBar();
    }

    private void applyDirectToPanel() {
        if (!directAudio || musicPlayer == null) return;
        Subsonic.Song s = musicPlayer.current();
        if (s == null) return;
        int picon = musicPlayer.isPlaying() ? R.drawable.ic_pause : R.drawable.ic_play;
        mTitle.setText(s.title);
        mSub.setText(s.artist);
        mSub.setVisibility(s.artist == null || s.artist.isEmpty() ? GONE : VISIBLE);
        if (mMeta != null) mMeta.setText("");   // 1.0.5: niente scritta "NAVIDROME"
        playIcon.setImageResource(picon);
        miniPlayIcon.setImageResource(picon);
        if (miniTitle != null) { miniTitle.setText(s.title); miniSub.setText(s.artist); }
        if (sideMediaTitle != null) { sideMediaTitle.setText(s.title); sideMediaSub.setText(s.artist); sideMediaPlay.setImageResource(picon); }
        // 1.0.5: la copertina qui è l'unica padrona del riquadro: via onda/logo/radio, nota neutra solo se manca.
        boolean hasCover = s.coverArt != null && !s.coverArt.isEmpty();
        if (artLogo != null) artLogo.setVisibility(GONE);
        if (artRadio != null) artRadio.setVisibility(GONE);
        if (artIcon != null) {
            artIcon.setVisibility(hasCover ? GONE : VISIBLE);
            if (!hasCover) { artIcon.setColorFilter(t.sub, android.graphics.PorterDuff.Mode.SRC_IN); artIcon.setImageResource(R.drawable.ic_music); }
        }
        if (music != null && artCover != null) music.loadCoverInto(artCover, s);   // 1.0.5: copertina anche qui
        refreshUpNext();   // calm.150: aggiorna l'elenco "Prossimi" sotto i comandi
    }

    /** calm.150: ricostruisce il riquadro "Prossimi" (3 brani) sotto i comandi, per media/streaming/USB. */
    private void refreshUpNext() {
        if (upNext == null) return;
        Context c = getContext();
        upNext.removeAllViews();
        boolean direct = directAudio && musicPlayer != null && musicPlayer.current() != null;
        boolean on = prefs.continuousPlay();
        if (!direct) { upNext.setVisibility(GONE); if (favBottom != null) favBottom.setVisibility(VISIBLE); return; }
        // calm.151: con lo streaming/USB i preferiti radio non servono: liberiamo quella riga per i "Prossimi".
        if (favBottom != null) favBottom.setVisibility(GONE);
        java.util.List<Subsonic.Song> next = musicPlayer.upcoming(3);
        // intestazione: "UP NEXT" a sinistra, stato riproduzione continua a destra
        LinearLayout head = Ui.row(c);
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.addView(Ui.text(c, "UP NEXT", 14, t.sub, Ui.MEDIUM));
        head.addView(Ui.spacer(c), Ui.lpWeight(0, -2, 1));
        if (on) {
            View d = new View(c);
            d.setBackground(Ui.round(0xFF35C759, dp(4)));
            head.addView(d, Ui.margins(new LayoutParams(dp(8), dp(8)), 0, 0, dp(7), 0));
            head.addView(Ui.text(c, "Continuous play", 14, t.sub, Ui.REGULAR));
        }
        upNext.addView(head, Ui.margins(new LayoutParams(-1, -2), 0, 0, 0, dp(6)));
        if (!next.isEmpty()) {
            int base = musicPlayer.queueIndex();
            for (int i = 0; i < next.size(); i++) upNext.addView(upNextRow(c, next.get(i), base + 1 + i));
        } else if (on) {
            // ultimo brano della coda: niente da elencare, ma la riproduzione continua proseguirà da sola
            TextView hint = Ui.text(c, "Album ending – the next one rolls on automatically", 15, t.sub, Ui.REGULAR);
            hint.setPadding(dp(2), dp(4), dp(2), dp(4));
            upNext.addView(hint, new LayoutParams(-1, -2));
        } else {
            TextView hint = Ui.text(c, "Last track", 15, t.sub, Ui.REGULAR);
            hint.setPadding(dp(2), dp(4), dp(2), dp(4));
            upNext.addView(hint, new LayoutParams(-1, -2));
        }
        upNext.setVisibility(VISIBLE);
    }

    /** calm.150: una riga di "Prossimi" — copertina piccola + titolo/artista, tocca per saltare a quel brano. */
    private View upNextRow(Context c, final Subsonic.Song s, final int absoluteIndex) {
        LinearLayout row = Ui.row(c);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(6), dp(5), dp(8), dp(5));
        row.setClickable(true);
        row.setBackground(Ui.pressable(c, 0, dp(10), t));
        ImageView thumb = new ImageView(c);
        thumb.setScaleType(ImageView.ScaleType.CENTER_CROP);
        thumb.setBackground(Ui.round(t.chip, dp(6)));
        thumb.setImageResource(R.drawable.ic_music);
        thumb.setColorFilter(t.sub);
        thumb.setPadding(dp(6), dp(6), dp(6), dp(6));
        int ts = tp(big ? 40 : 34);
        boolean hasCover = s.coverArt != null && !s.coverArt.isEmpty();
        if (hasCover && music != null) { thumb.setPadding(0, 0, 0, 0); thumb.clearColorFilter(); music.loadCoverInto(thumb, s); }
        row.addView(thumb, new LayoutParams(ts, ts));
        LinearLayout tx = Ui.column(c);
        tx.addView(Ui.oneLine(Ui.text(c, s.title, big ? 18 : 16, t.text, Ui.REGULAR)));
        String sub = s.artist != null && !s.artist.isEmpty() ? s.artist
                : (s.album != null && !s.album.isEmpty() ? s.album : "");
        if (!sub.isEmpty()) tx.addView(Ui.oneLine(Ui.text(c, sub, big ? 14 : 13, t.sub, Ui.REGULAR)));
        row.addView(tx, Ui.margins(Ui.lpWeight(0, -2, 1), dp(10), 0, 0, 0));
        row.setOnClickListener(v -> { Sfx.click(); if (musicPlayer != null) musicPlayer.playAt(absoluteIndex); });
        return row;
    }

    private void musicTogglePlay() {
        if (directAudio && musicPlayer != null) { musicPlayer.toggle(); return; }
        if (!libShowing) { media.playPause(); return; }
        android.media.session.PlaybackState ps = musicCtl.getPlaybackState();
        if (ps != null && ps.getState() == android.media.session.PlaybackState.STATE_PLAYING) musicCtl.getTransportControls().pause();
        else musicCtl.getTransportControls().play();
    }
    private void musicSkip(boolean fwd) {
        if (directAudio && musicPlayer != null) { if (fwd) musicPlayer.next(); else musicPlayer.prev(); return; }
        if (!libShowing) { media.skip(fwd); return; }
        if (fwd) musicCtl.getTransportControls().skipToNext(); else musicCtl.getTransportControls().skipToPrevious();
    }
    private static final int LIBRARY = -100;   // sorgente "Library" (non e' una sorgente dell'auto)
    private static final int CARPLAY_TAB = -200;   // calm.151: icona CarPlay nella riga sorgenti (con mappa a sfondo)
    /** 1.0.5: riquadro auto mostrato (altrimenti widget a scelta nel pannello sinistro). */
    private final boolean carShown;

    public HomeView(Context c, Theme t, Prefs prefs, Host host, VehicleClient vehicle, MediaClient media, NavClient nav) {
        super(c);
        this.t = t;
        this.prefs = prefs;
        Ui.animations = prefs.smoothAnim();   // 1.0.5: animazioni calme attive dal valore salvato
        this.host = host;
        this.vehicle = vehicle;
        this.media = media;
        this.nav = nav;
        setOrientation(VERTICAL);
        setBackgroundColor(t.bg);
        int pad = dp(20);
        setPadding(pad, pad, pad, pad);

        // guida a destra: dall'impostazione, oppure come l'auto
        boolean carRhd = CarFeatures.isRightHandDrive(c);
        String side = prefs.driveSide();
        rhd = Prefs.DRIVE_RIGHT.equals(side) || (Prefs.DRIVE_AUTO.equals(side) && carRhd);
        sysIndicator = CarFeatures.hasSystemLightIndicator(c) || carRhd;
        big = prefs.bigBar();
        Sfx.init(c);
        Sfx.setEnabled(prefs.calmSounds());
        carShown = prefs.carPanel();

        bgMap = prefs.mapBackground() && prefs.liveMap();
        android.view.ViewGroup dest = this;
        if (bgMap) {
            // 1.0.5: la mappa (e il velo) sono lo sfondo FISSO della root, dietro tutte le pagine. Qui la Home è solo
            // contenuto trasparente che scorre sopra: niente mappa propria, così lo sfondo non si muove allo swipe.
            setBackgroundColor(0x00000000);
            setPadding(pad, pad, pad, pad);
            dest = this;
        }

        LinearLayout top = Ui.row(c);
        top.setGravity(Gravity.FILL_VERTICAL);
        dest.addView(top, Ui.lpWeight(LayoutParams.MATCH_PARENT, 0, 1f));
        View carPanel = buildCarPanel(c);
        right = buildRightPanel(c);
        top.addView(carPanel, new LayoutParams(dp(720), LayoutParams.MATCH_PARENT));
        top.addView(right, Ui.margins(Ui.lpWeight(0, LayoutParams.MATCH_PARENT, 1f), dp(16), 0, 0, 0));
        dest.addView(buildBottomBar(c), Ui.margins(new LayoutParams(LayoutParams.MATCH_PARENT, big ? dp(BIG_BAR) : tp(100)), 0, dp(14), 0, 0));

        applyCarLook();
        selectTab(bgMap ? TAB_MEDIA : TAB_MAP, false);
    }

    private int dp(float v) {
        return Ui.dp(getContext(), v);
    }

    /** Misura di un comando toccabile (cresce con la dimensione comandi). */
    private int tp(float v) {
        return Ui.tp(getContext(), v);
    }

    /** Testo di un comando toccabile. */
    private static float ts(float sp) {
        return Ui.ts(sp);
    }

    /** True se la home è specchiata per la guida a destra. */
    public boolean isRightHand() {
        return rhd;
    }

    /**
     * Autotest passivo all'avvio: scrive nel log se l'animazione di ricarica è pronta a disegnarsi
     * (vista dimensionata + clip presente e decodificabile) e da che lato sono i pannelli. Non tocca
     * nulla a schermo: serve solo a confermare lo stato senza dover provare in auto.
     */
    public void selfTest() {
        try {
            com.mg4.launcher.svc.Diag.put("autotest.layout", "guida " + (rhd ? "destra" : "sinistra")
                    + " · mappa/media a " + (rhd ? "destra" : "sinistra") + " (lato guidatore)"
                    + " · riquadro auto " + (carShown ? "mostrato" : "nascosto"));
            if (!carShown) { com.mg4.launcher.svc.Diag.put("autotest.animazione", "riquadro auto nascosto: nessuna animazione"); return; }
            if (chargeAnim == null) { com.mg4.launcher.svc.Diag.put("autotest.animazione", "DA CONTROLLARE: vista non creata"); return; }
            final int w = chargeAnim.getWidth(), h = chargeAnim.getHeight();
            final String color = Prefs.CAR_COLORS[prefs.carColorIndex()];
            final java.io.File clip = com.mg4.launcher.svc.ChargePack.clip(getContext(), color, t.day, ChargeAnimView.name(ChargeAnimView.LOOP));
            // decodifica fuori dal thread UI: non deve far scattare la home all'avvio
            new Thread(() -> {
                boolean decoded = false; String err = ""; int dur = 0, mw = 0;
                if (clip != null && clip.exists()) {
                    try {
                        java.io.FileInputStream in = new java.io.FileInputStream(clip);
                        byte[] b = new byte[(int) clip.length()];
                        int off = 0, n; while (off < b.length && (n = in.read(b, off, b.length - off)) > 0) off += n;
                        in.close();
                        android.graphics.Movie mv = android.graphics.Movie.decodeByteArray(b, 0, b.length);
                        if (mv != null) { decoded = true; dur = mv.duration(); mw = mv.width(); }
                    } catch (Throwable e) { err = e.getClass().getSimpleName(); }
                }
                boolean ok = w > 0 && h > 0 && decoded;
                com.mg4.launcher.svc.Diag.put("autotest.animazione", (ok ? "OK: pronta" : "DA CONTROLLARE")
                        + " · vista " + w + "x" + h
                        + " · clip " + (clip != null && clip.exists() ? "trovata" : "assente")
                        + " · movie " + (decoded ? mw + "px dur " + dur + "ms" : "no" + (err.isEmpty() ? "" : " (" + err + ")"))
                        + " · pacchetto " + color);
            }, "autotest-anim").start();
        } catch (Throwable e) {
            com.mg4.launcher.svc.Diag.put("autotest.animazione", "errore autotest: " + e.getClass().getSimpleName());
        }
    }

    public void refreshNav() {
        buildNavWith(getContext(), navWithPhone);
    }

    public void applyCarLook() {
        car.setLook(Prefs.CAR_COLOR_VALUES[prefs.carColorIndex()], prefs.blackRoof(), prefs.wheelIndex(), t);
    }

    // =========================================================================================
    // Pannello auto
    // =========================================================================================

    private View buildCarPanel(Context c) {
        LinearLayout p = Ui.column(c);
        p.setBackground(bgMap ? null : Ui.pressable(c, t.panel, 24, t));   // 1.0.5: trasparente con mappa a sfondo
        p.setPadding(dp(32), dp(28), dp(32), dp(24));
        // Calm Launcher: la modalita' guida si apre toccando l'immagine/animazione dell'auto (vedi carFrame piu' sotto),
        // non tutto il pannello: cosi' il tocco sulla percentuale batteria apre i comandi di ricarica senza conflitti.
        p.setOnLongClickListener(v -> {
            host.openSettings();
            return true;
        });

        LinearLayout head = Ui.row(c);
        head.setGravity(Gravity.BOTTOM);
        rangeTv = Ui.text(c, "—", 76, t.text, Ui.LIGHT);
        rangeTv.setLetterSpacing(-0.03f);
        head.addView(rangeTv);
        rangeUnitTv = Ui.text(c, prefs.socBig() ? "%" : "km", 26, t.sub, Ui.REGULAR);
        head.addView(rangeUnitTv, Ui.margins(Ui.lp(-2, -2), dp(14), 0, 0, dp(8)));
        head.addView(Ui.spacer(c));
        // data (opzione) tra l'autonomia e l'ora, allineata alla base dei numeri
        dateTv = Ui.oneLine(Ui.text(c, "", 26, t.sub, Ui.LIGHT));
        dateTv.setVisibility(prefs.showDate() ? VISIBLE : GONE);
        head.addView(dateTv, Ui.margins(Ui.lp(-2, -2), dp(12), 0, dp(22), dp(8)));
        // orologio, grande quanto l'autonomia
        clockTv = Ui.text(c, "", 76, t.text, Ui.LIGHT);
        clockTv.setLetterSpacing(-0.03f);
        head.addView(clockTv);
        // spia luci del sistema in alto a sinistra: l'autonomia parte più a destra
        if (sysIndicator && !rhd) head.setPadding(dp(SYSTEM_LIGHT_INSET), 0, 0, 0);
        p.addView(head);

        LinearLayout batRow = Ui.row(c);
        batRow.setGravity(Gravity.CENTER_VERTICAL);
        batRow.setClickable(true);
        batRow.setBackground(Ui.pressable(c, 0, dp(12), t));
        batRow.setOnClickListener(v -> { Sfx.click(); openChargePopup(); });
        battery = new Bars.Progress(c);
        battery.setColors(t.track, t.battery);
        batRow.addView(battery, Ui.lpWeight(0, dp(8), 1));
        socTv = Ui.text(c, "—", 32, t.text, Ui.LIGHT);   // luxury polish: peso sottile come gli altri numeri grandi
        socTv.setLetterSpacing(-0.02f);
        batRow.addView(socTv, Ui.margins(Ui.lp(-2, -2), dp(16), 0, 0, 0));
        p.addView(batRow, Ui.margins(new LayoutParams(-1, -2), 0, dp(10), 0, 0));
        updateClock();

        LinearLayout status = Ui.row(c);
        // altezza fissa: a riposo la riga resta vuota senza spostare l'auto
        status.setMinimumHeight(dp(34));
        // 1.0.2 (issue SWI69 #2): temperatura esterna compatta a sinistra, solo numero e unità; sotto l'interna (opzione)
        outIcon = Ui.icon(c, R.drawable.ic_thermo, t.text, 26);
        outIcon.setVisibility(GONE);
        status.addView(outIcon);
        LinearLayout temps = Ui.column(c);
        outTv = Ui.oneLine(Ui.text(c, "", 26, t.text, Ui.REGULAR));
        temps.addView(outTv);
        inTv = Ui.oneLine(Ui.text(c, "", 22, t.sub, Ui.REGULAR));
        inTv.setVisibility(showInside() ? VISIBLE : GONE);
        temps.addView(inTv);
        status.addView(temps, Ui.margins(Ui.lp(-2, -2), dp(4), 0, dp(22), 0));
        // stato di ricarica/scarica dopo la temperatura
        statusIcon = Ui.icon(c, R.drawable.ic_bolt, t.battery, 22);
        status.addView(statusIcon, Ui.margins(Ui.lp(-2, -2), 0, dp(4), 0, 0));
        statusTv = Ui.oneLine(Ui.text(c, L.s(R.string.connecting_vehicle), 20, t.sub, Ui.REGULAR));
        status.addView(statusTv, Ui.margins(Ui.lpWeight(0, -2, 1), dp(10), dp(2), 0, 0));
        status.setGravity(Gravity.TOP);
        p.addView(status, Ui.margins(new LayoutParams(-1, -2), 0, dp(14), 0, 0));

        car = new CarView(c);
        if (carShown) {
            // 1.0.4 (punto F): l'animazione di ricarica sta sopra l'auto, nello stesso riquadro
            FrameLayout carFrame = new FrameLayout(c);
            carFrame.addView(car, new FrameLayout.LayoutParams(-1, -1));
            chargeAnim = new ChargeAnimView(c);
            carFrame.addView(chargeAnim, new FrameLayout.LayoutParams(-1, -1));
            carFrame.setClipChildren(true);
            carFrame.setClickable(true);
            carFrame.setBackground(Ui.pressable(c, 0, dp(16), t));
            carFrame.setOnClickListener(v -> openGroup(DRIVE));   // modalita' guida: tocca l'auto (immagine o animazione)
            p.addView(carFrame, Ui.margins(Ui.lpWeight(-1, 0, 1), 0, dp(4), 0, dp(4)));
        } else {
            // 1.0.5 (issue SWI132 #4): riquadro auto nascosto, al suo posto il widget scelto (niente animazione di ricarica)
            View side = buildSideWidget(c);
            side.setClickable(true);
            side.setOnClickListener(v -> openGroup(DRIVE));   // senza auto, la modalita' guida si apre dal widget al suo posto
            p.addView(side, Ui.margins(Ui.lpWeight(-1, 0, 1), 0, dp(14), 0, dp(6)));
        }

        // pressione pneumatici sotto le ruote dell'auto (anteriori a sinistra, posteriori a destra)
        tpmsRow = Ui.row(c);
        tpmsRow.addView(new View(c), Ui.lpWeight(0, 1, 0.09f));
        tpmsFront = tpmsBlock(c, L.s(R.string.tpms_front));   // 1.0.2: senza scritta, numeri più grandi
        tpmsRow.addView(tpmsFront, Ui.lpWeight(0, -2, 0.32f));
        tpmsRow.addView(new View(c), Ui.lpWeight(0, 1, 0.20f));
        tpmsRear = tpmsBlock(c, L.s(R.string.tpms_rear));
        tpmsRow.addView(tpmsRear, Ui.lpWeight(0, -2, 0.32f));
        tpmsRow.addView(new View(c), Ui.lpWeight(0, 1, 0.07f));
        // lo spazio della pressione è sempre riservato (anche prima che arrivi il dato): l'auto non cambia dimensione
        tpmsRow.setVisibility(prefs.showTpms() && carShown ? INVISIBLE : GONE);
        p.addView(tpmsRow, Ui.margins(new LayoutParams(-1, -2), 0, 0, 0, dp(10)));

        // calm.119: nome della via, centrato sotto l'auto/pressioni (al posto della scritta in basso a sinistra sulla mappa)
        streetLabel = Ui.text(c, "", ts(18), t.sub, Ui.MEDIUM);
        streetLabel.setGravity(Gravity.CENTER_HORIZONTAL);
        streetLabel.setMaxLines(1);
        streetLabel.setEllipsize(android.text.TextUtils.TruncateAt.END);
        streetLabel.setVisibility(GONE);
        p.addView(streetLabel, Ui.margins(new LayoutParams(-1, -2), 0, 0, 0, dp(8)));

        // pulsanti di ricarica (opzione): limite, corrente AC, avvia/ferma; spenti = più spazio all'auto
        if (prefs.chargeButtons()) {
            chargeRow = Ui.row(c);
            limitBtn = chargeButton(c, chargeRow, L.s(R.string.cb_limit), true, v -> pickLimit());
            limitVal = (TextView) ((ViewGroup) limitBtn).getChildAt(1);
            currentBtn = chargeButton(c, chargeRow, L.s(R.string.cb_current), true, v -> pickCurrent());
            currentVal = (TextView) ((ViewGroup) currentBtn).getChildAt(1);
            startBtn = chargeButton(c, chargeRow, L.s(R.string.cb_charge), true, v -> startStop());
            startLabel = (TextView) ((ViewGroup) startBtn).getChildAt(0);
            startVal = (TextView) ((ViewGroup) startBtn).getChildAt(1);
            // 1.0.2: ricarica programmata (comando dell'app Energia originale), si vede solo se l'auto la supporta
            reserveBtn = chargeButton(c, chargeRow, L.s(R.string.cb_reserve), true, v -> pickReserve());
            reserveVal = (TextView) ((ViewGroup) reserveBtn).getChildAt(1);
            reserveBtn.setVisibility(GONE);
            // 1.0.0 (punto 6): sblocca presa - sempre visibile, non è un interruttore del clima
            unlockBtn = chargeButton(c, chargeRow, L.s(R.string.cb_unlock), false, v -> unlockSocket());
            unlockVal = (TextView) ((ViewGroup) unlockBtn).getChildAt(1);
            p.addView(chargeRow, new LayoutParams(-1, -2));
            styleChargeButtons(new VehicleClient.State());
        }
        carPanelView = p;
        return p;
    }

    // =========================================================================================
    // 1.0.5 (issue SWI132 #4): widget al posto del riquadro auto
    // =========================================================================================

    private TextView sideClock, sideDate, sideMediaTitle, sideMediaSub, sideNavTitle, sideNavSub;
    private ImageView sideMediaArt, sideMediaPlay;
    private View sideNavIdle, sideNavCard;
    private LinearLayout sideFavBox;
    private Boolean sidePhoneShown;

    /**
     * Occupa lo stesso spazio dell'auto (tra la riga delle temperature e i pulsanti di ricarica), con gli stessi colori
     * del tema. Orologio e data: niente sfondo, testo centrato. Mappa, Media, Preferiti: riquadro t.chip con angoli 20 dp.
     */
    private View buildSideWidget(Context c) {
        String kind = prefs.sideWidget();
        com.mg4.launcher.svc.Diag.put("home.riquadroAuto", "nascosto · al suo posto " + kind);
        if (Prefs.SIDE_MAP.equals(kind)) return sideMap(c);
        if (Prefs.SIDE_MEDIA.equals(kind)) return sideMedia(c);
        if (Prefs.SIDE_PHONE.equals(kind)) return sidePhone(c);
        LinearLayout col = Ui.column(c);
        col.setGravity(Gravity.CENTER);
        sideClock = Ui.oneLine(Ui.text(c, "", 150, t.text, Ui.LIGHT));
        sideClock.setLetterSpacing(-0.03f);
        sideClock.setGravity(Gravity.CENTER);
        col.addView(sideClock, new LayoutParams(-2, -2));
        sideDate = Ui.oneLine(Ui.text(c, "", 30, t.sub, Ui.REGULAR));
        col.addView(sideDate, Ui.margins(new LayoutParams(-2, -2), 0, dp(4), 0, 0));
        updateClock();
        return col;
    }

    /** "venerdì 16 ottobre" nella lingua scelta. */
    private static String longDate(Date d) {
        return new SimpleDateFormat("EEEE d MMMM", L.locale()).format(d);
    }

    private FrameLayout sideCard(Context c, View.OnClickListener l) {
        FrameLayout f = new FrameLayout(c);
        f.setBackground(Ui.pressable(c, t.chip, 20, t));
        f.setClickable(true);
        f.setOnClickListener(l);
        int r = dp(20);
        f.setOutlineProvider(new android.view.ViewOutlineProvider() {
            @Override
            public void getOutline(View v, android.graphics.Outline o) {
                o.setRoundRect(0, 0, v.getWidth(), v.getHeight(), r);
            }
        });
        f.setClipToOutline(true);
        return f;
    }

    private View sideMap(Context c) {
        FrameLayout f = sideCard(c, v -> openNavigation());
        Bars.MapDecor decor = new Bars.MapDecor(c);
        decor.setColors(t.map, t.road, t.roadMinor);
        f.addView(decor, new FrameLayout.LayoutParams(-1, -1));
        View veil = new View(c);
        veil.setBackground(new android.graphics.drawable.GradientDrawable(
                android.graphics.drawable.GradientDrawable.Orientation.LEFT_RIGHT,
                new int[]{withAlpha(t.panel, 0xF2), withAlpha(t.panel, 0xB0), withAlpha(t.panel, 0x00)}));
        f.addView(veil, new FrameLayout.LayoutParams(-1, -1));
        LinearLayout idle = Ui.column(c);
        idle.setGravity(Gravity.CENTER_VERTICAL);
        idle.setPadding(dp(32), dp(20), dp(32), dp(20));
        idle.addView(Ui.text(c, L.s(R.string.where_to), 36, t.text, Ui.LIGHT));
        LinearLayout search = Ui.row(c);
        search.setGravity(Gravity.CENTER_VERTICAL);
        search.setPadding(dp(22), 0, dp(22), 0);
        search.setBackground(Ui.pressable(c, t.panel, 30, t));
        search.setClickable(true);
        search.setOnClickListener(v -> host.launchNavigator());
        search.addView(Ui.icon(c, R.drawable.ic_search, t.sub, 26), new LayoutParams(tp(26), tp(26)));
        search.addView(Ui.oneLine(Ui.text(c, L.s(R.string.search_destination), ts(20), t.sub, Ui.REGULAR)),
                Ui.margins(Ui.lpWeight(0, -2, 1), dp(14), 0, 0, 0));
        idle.addView(search, Ui.margins(new LayoutParams(dp(480), tp(64)), 0, dp(18), 0, 0));
        sideNavIdle = idle;
        f.addView(idle, new FrameLayout.LayoutParams(-1, -1));
        LinearLayout card = Ui.row(c);
        card.setGravity(Gravity.CENTER_VERTICAL);
        card.setPadding(dp(32), dp(20), dp(32), dp(20));
        card.addView(Ui.icon(c, R.drawable.ic_turn, t.text, 56));
        LinearLayout txt = Ui.column(c);
        sideNavTitle = Ui.oneLine(Ui.text(c, "", 36, t.text, Ui.LIGHT));
        sideNavSub = Ui.oneLine(Ui.text(c, "", 20, t.sub, Ui.REGULAR));
        txt.addView(sideNavTitle);
        txt.addView(sideNavSub, Ui.margins(new LayoutParams(-2, -2), 0, dp(6), 0, 0));
        card.addView(txt, Ui.margins(Ui.lpWeight(0, -2, 1), dp(22), 0, 0, 0));
        card.setVisibility(GONE);
        sideNavCard = card;
        f.addView(card, new FrameLayout.LayoutParams(-1, -1));
        return f;
    }

    private View sideMedia(Context c) {
        FrameLayout f = sideCard(c, v -> selectTab(TAB_MEDIA, true));
        LinearLayout row = Ui.row(c);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(24), dp(20), dp(24), dp(20));
        FrameLayout art = new FrameLayout(c);
        art.setBackground(Ui.round(t.panel, dp(18)));
        art.setClipToOutline(true);
        sideMediaArt = Ui.icon(c, R.drawable.ic_music, t.sub, 56);
        sideMediaArt.setScaleType(ImageView.ScaleType.CENTER_CROP);
        art.addView(sideMediaArt, new FrameLayout.LayoutParams(-1, -1));
        row.addView(art, new LayoutParams(dp(150), dp(150)));
        LinearLayout col = Ui.column(c);
        sideMediaTitle = Ui.oneLine(Ui.text(c, "", 30, t.text, Ui.LIGHT));
        sideMediaSub = Ui.oneLine(Ui.text(c, "", 20, t.sub, Ui.REGULAR));
        col.addView(sideMediaTitle);
        col.addView(sideMediaSub, Ui.margins(new LayoutParams(-2, -2), 0, dp(4), 0, 0));
        LinearLayout ctl = Ui.row(c);
        ctl.setGravity(Gravity.CENTER_VERTICAL);
        ctl.addView(Ui.iconButton(c, t, R.drawable.ic_prev, t.text, 0, 60, 28, 30, L.s(R.string.previous), v -> musicSkip(false)));
        FrameLayout pp = Ui.iconButton(c, t, R.drawable.ic_play, t.panel, t.text, 68, 30, 34, L.s(R.string.play_pause), v -> musicTogglePlay());
        sideMediaPlay = (ImageView) pp.getChildAt(0);
        ctl.addView(pp, Ui.margins(Ui.lp(-2, -2), dp(10), 0, dp(10), 0));
        ctl.addView(Ui.iconButton(c, t, R.drawable.ic_next, t.text, 0, 60, 28, 30, L.s(R.string.next), v -> musicSkip(true)));
        col.addView(ctl, Ui.margins(new LayoutParams(-2, -2), -dp(10), dp(14), 0, 0));
        row.addView(col, Ui.margins(Ui.lpWeight(0, -2, 1), dp(24), 0, 0, 0));
        f.addView(row, new FrameLayout.LayoutParams(-1, -1));
        return f;
    }

    private View sidePhone(Context c) {
        FrameLayout f = sideCard(c, v -> host.launch("com.saicmotor.hmi.btcall", "com.saicmotor.hmi.btcall.BtCallActivity"));
        LinearLayout col = Ui.column(c);
        col.setPadding(dp(24), dp(18), dp(24), dp(18));
        TextView lbl = Ui.text(c, L.s(R.string.tile_phone).toUpperCase(L.locale()), 13, t.sub, Ui.MEDIUM);
        lbl.setLetterSpacing(0.08f);
        col.addView(lbl);
        sideFavBox = Ui.column(c);
        col.addView(sideFavBox, Ui.margins(new LayoutParams(-1, -2), 0, dp(12), 0, 0));
        f.addView(col, new FrameLayout.LayoutParams(-1, -1));
        com.mg4.launcher.svc.PhoneClient.get(c).start(phoneListener);
        fillSideFavs();
        return f;
    }

    /** Preferiti del telefono (gli stessi del riquadro nella barra), due per riga. */
    private void fillSideFavs() {
        if (sideFavBox == null) return;
        Context c = getContext();
        sideFavBox.removeAllViews();
        com.mg4.launcher.svc.PhoneClient pc = com.mg4.launcher.svc.PhoneClient.get(c);
        boolean conn = pc.phoneConnected();
        sidePhoneShown = conn;
        java.util.List<String[]> favs = prefs.tileContacts();
        int h = tp(64);
        if (!conn || favs.isEmpty()) {
            sideFavBox.addView(Ui.text(c, L.s(conn ? R.string.tile_hint_contacts : R.string.tile_connect_phone), 20, t.sub, Ui.REGULAR));
            return;
        }
        LinearLayout row = null;
        for (int i = 0; i < favs.size() && i < 6; i++) {
            if (i % 2 == 0) {
                row = Ui.row(c);
                sideFavBox.addView(row, Ui.margins(new LayoutParams(-1, h), 0, i == 0 ? 0 : dp(10), 0, 0));
            }
            String[] fv = favs.get(i);
            LinearLayout chip = Ui.row(c);
            chip.setGravity(Gravity.CENTER_VERTICAL);
            chip.setPadding(dp(8), 0, dp(14), 0);
            chip.setBackground(Ui.pressable(c, t.panel, 18, t));
            chip.setClickable(true);
            chip.setContentDescription(fv[0]);
            TextView ini = Ui.text(c, initials(fv[0]), ts(18), t.text, Ui.MEDIUM);
            ini.setGravity(Gravity.CENTER);
            ini.setBackground(Ui.round(t.chip, dp(100)));
            chip.addView(ini, new LayoutParams(h - dp(16), h - dp(16)));
            chip.addView(Ui.oneLine(Ui.text(c, firstName(fv[0]), ts(20), t.text, Ui.MEDIUM)),
                    Ui.margins(Ui.lpWeight(0, -2, 1), dp(12), 0, 0, 0));
            chip.setOnClickListener(v -> pc.call(fv[1], ok -> {
                if (!ok) android.widget.Toast.makeText(getContext(), L.s(R.string.tile_call_failed), android.widget.Toast.LENGTH_SHORT).show();
            }));
            row.addView(chip, Ui.margins(Ui.lpWeight(0, -1, 1), i % 2 == 0 ? 0 : dp(10), 0, 0, 0));
        }
        if (row != null && row.getChildCount() == 1) row.addView(new View(c), Ui.margins(Ui.lpWeight(0, -1, 1), dp(10), 0, 0, 0));
    }

    /** Pulsante di ricarica: titolo piccolo + valore; tocca per cambiare. */
    private View chargeButton(Context c, LinearLayout parent, String label, boolean gap, View.OnClickListener l) {
        LinearLayout ch = Ui.column(c);
        ch.setBackground(Ui.pressable(c, t.chip, 14, t));
        ch.setPadding(dp(16), dp(12), dp(16), dp(12));
        ch.setMinimumHeight(tp(72));
        ch.setGravity(Gravity.CENTER_VERTICAL);
        ch.addView(Ui.oneLine(Ui.text(c, label, 14, t.sub, Ui.REGULAR)));
        TextView v = Ui.oneLine(Ui.text(c, "—", ts(20), t.text, Ui.MEDIUM));
        ch.addView(v, Ui.margins(new LayoutParams(-2, -2), 0, dp(4), 0, 0));
        ch.setClickable(true);
        ch.setContentDescription(label);
        ch.setOnClickListener(l);
        parent.addView(ch, Ui.margins(Ui.lpWeight(0, -2, 1), 0, 0, gap ? dp(10) : 0, 0));
        return ch;
    }

    private void enable(View v, boolean on) {
        v.setEnabled(on);
        v.setClickable(on);
        v.setAlpha(on ? 1f : 0.45f);
    }

    private static final String[] LIMIT_LABELS = {"40%", "50%", "60%", "70%", "80%", "90%", "100%"};

    /**
     * 1.0.2 (issue SWI69 #2): limite di ricarica in automatico solo se l'auto supporta il comando (la lettura del limite
     * dà un valore valido); nelle impostazioni Automatico / Mostra / Nascondi.
     */
    private boolean showLimit(VehicleClient.State s) {
        String mode = prefs.chargeLimitMode();
        boolean on = Prefs.LIMIT_SHOW.equals(mode) || Prefs.LIMIT_AUTO.equals(mode) && s.limitSupported;
        com.mg4.launcher.svc.Diag.put("ricarica.limite", "supportato " + (s.limitSupported ? "sì" : "no") + " · valore letto "
                + (s.chargeLimitCode >= 1 ? s.chargeLimit + "% (codice " + s.chargeLimitCode + ")" : "—") + " · scelta " + mode
                + " · " + (on ? "mostrato" : "nascosto"));
        return on;
    }

    private void styleChargeButtons(VehicleClient.State s) {
        if (chargeRow == null) return;
        boolean ok = s.connected;
        limitBtn.setVisibility(showLimit(s) ? VISIBLE : GONE);
        limitVal.setText(s.chargeLimitCode >= 1 ? LIMIT_LABELS[s.chargeLimitCode - 1] : "—");
        enable(limitBtn, ok && s.chargeLimitCode >= 1);
        // 1.0.2: ricarica programmata, solo se l'auto la supporta
        reserveBtn.setVisibility(s.reserveSupported ? VISIBLE : GONE);
        boolean resOn = s.reserve == VehicleClient.RESERVE_ON || s.reserve == VehicleClient.RESERVE_ON_CONTINUE;
        reserveVal.setText(!s.reserveSupported ? "—" : resOn ? reserveRange(s) : L.s(R.string.cb_reserve_off));
        enable(reserveBtn, ok && s.reserveSupported);
        currentVal.setText(s.currentLimit >= 1 ? VehicleClient.CURRENT_LABELS[s.currentLimit - 1] : "—");
        enable(currentBtn, ok && s.currentLimit >= 1);
        int mode = VehicleClient.plugMode(s);
        boolean v2l = mode == 2;
        int ctrl = v2l ? s.dischargeControl : s.chargeControl;
        startLabel.setText(L.s(v2l ? R.string.cb_v2l : R.string.cb_charge));
        boolean running = v2l ? ctrl == VehicleClient.CTRL_START || VehicleClient.isDischarging(s.chargingStatus)
                : ctrl == VehicleClient.CTRL_START;
        boolean preparing = ctrl == VehicleClient.CTRL_PREPARING;
        String val;
        if (mode == 0) val = L.s(R.string.cb_unplugged);
        else if (preparing) val = L.s(R.string.cb_preparing);
        else val = L.s(running ? R.string.cb_stop : R.string.cb_start);
        startVal.setText(val);
        // come l'originale: comando possibile solo con la batteria pronta e il cavo/la presa collegati
        boolean can = ok && mode != 0 && !preparing && s.bmsAvailable;
        enable(startBtn, can);
        startBtn.setBackground(Ui.pressable(getContext(), can && running ? t.text : t.chip, 14, t));
        startLabel.setTextColor(can && running ? t.panel : t.sub);
        startVal.setTextColor(can && running ? t.panel : t.text);
        // 1.0.0 (punto 6): sblocca presa - sempre cliccabile (spiega il motivo se non si può), mai disattivato
        unlockVal.setText(s.chargeLock == 1 ? L.s(R.string.cb_unlock_locked) : s.chargeLock == 2 ? L.s(R.string.cb_unlock_unlocked) : "—");
    }

    /** 1.0.0 (punto 6): sblocca la presa di ricarica, con conferma; spiega il motivo se lo stato non è ancora noto. */
    private void unlockSocket() {
        VehicleClient.State s = lastVehicle;
        if (s == null || !s.connected || s.chargeLock <= 0) {
            Confirm.notice(host.overlay(), t, L.s(R.string.cb_unlock_title), "", new String[]{L.s(R.string.cb_unlock_wait)}, L.s(R.string.btn_ok), null);
            return;
        }
        Confirm.show(host.overlay(), t, L.s(R.string.cb_unlock_title), L.s(R.string.cb_unlock_msg),
                L.s(R.string.btn_cancel), L.s(R.string.cb_unlock), () -> vehicle.unlockChargingSocket());
    }

    private void pickLimit() {
        VehicleClient.State s = lastVehicle;
        Confirm.pick(host.overlay(), t, L.s(R.string.cb_limit_title), L.s(R.string.cb_limit_msg), LIMIT_LABELS,
                s.chargeLimitCode - 1, L.s(R.string.btn_cancel), i -> vehicle.setChargeLimitCode(i + 1));
    }

    private static String hhmm(int h, int m) {
        return h < 0 || m < 0 ? "—" : String.format(java.util.Locale.ROOT, "%02d:%02d", h, m);
    }

    private static String reserveRange(VehicleClient.State s) {
        return hhmm(s.reserveStartH, s.reserveStartM) + "–" + hhmm(s.reserveStopH, s.reserveStopM);
    }

    /** Ricarica programmata: attiva/disattiva, ora di inizio e di fine (a mezz'ora, come l'elenco dell'app Energia). */
    private void pickReserve() {
        VehicleClient.State s = lastVehicle;
        boolean on = s.reserve == VehicleClient.RESERVE_ON || s.reserve == VehicleClient.RESERVE_ON_CONTINUE;
        String[] opts = {L.s(on ? R.string.cb_reserve_disable : R.string.cb_reserve_enable),
                L.f(R.string.cb_reserve_start, hhmm(s.reserveStartH, s.reserveStartM)),
                L.f(R.string.cb_reserve_end, hhmm(s.reserveStopH, s.reserveStopM))};
        Confirm.pick(host.overlay(), t, L.s(R.string.cb_reserve_title), L.s(R.string.cb_reserve_msg), opts, -1, L.s(R.string.btn_cancel), i -> {
            if (i == 0) vehicle.setReserve(!on);
            else pickReserveTime(i == 1);
        });
    }

    private void pickReserveTime(boolean start) {
        VehicleClient.State s = lastVehicle;
        String[] times = new String[48];
        int sel = -1, h0 = start ? s.reserveStartH : s.reserveStopH, m0 = start ? s.reserveStartM : s.reserveStopM;
        for (int i = 0; i < 48; i++) {
            times[i] = hhmm(i / 2, (i % 2) * 30);
            if (i / 2 == h0 && (i % 2) * 30 == m0) sel = i;
        }
        Confirm.pick(host.overlay(), t, L.s(start ? R.string.cb_reserve_pick_start : R.string.cb_reserve_pick_end), "", times, sel,
                L.s(R.string.btn_cancel), i -> vehicle.setReserveTime(start, i / 2, (i % 2) * 30));
    }

    /** Calm Launcher: pannello comandi ricarica (si apre toccando la percentuale della batteria). Riusa i comandi gia' esistenti. */
    private void openChargePopup() {
        VehicleClient.State s = lastVehicle;
        if (s == null || !s.connected) {
            Confirm.notice(host.overlay(), t, L.s(R.string.cb_charge), "", new String[]{"Vehicle not connected yet \u2013 try again in a moment."}, L.s(R.string.btn_ok), null);
            return;
        }
        int mode = VehicleClient.plugMode(s);
        boolean v2l = mode == 2;
        int ctrl = v2l ? s.dischargeControl : s.chargeControl;
        boolean running = v2l ? (ctrl == VehicleClient.CTRL_START || VehicleClient.isDischarging(s.chargingStatus)) : ctrl == VehicleClient.CTRL_START;
        boolean preparing = ctrl == VehicleClient.CTRL_PREPARING;
        final java.util.List<String> opts = new java.util.ArrayList<>();
        final java.util.List<Runnable> acts = new java.util.ArrayList<>();
        if (showLimit(s)) {
            opts.add("Charge limit  \u00b7  " + (s.chargeLimitCode >= 1 ? LIMIT_LABELS[s.chargeLimitCode - 1] : "\u2014"));
            acts.add(this::pickLimit);
        }
        opts.add("Charging current  \u00b7  " + (s.currentLimit >= 1 ? VehicleClient.CURRENT_LABELS[s.currentLimit - 1] : "\u2014"));
        acts.add(this::pickCurrent);
        if (mode != 0 && !preparing && s.bmsAvailable) {
            opts.add((v2l ? (running ? "Stop V2L" : "Start V2L") : (running ? "Stop charging" : "Start charging")));
            acts.add(this::startStop);
        }
        opts.add("Unlock socket" + (s.chargeLock == 1 ? "  \u00b7  locked" : s.chargeLock == 2 ? "  \u00b7  unlocked" : ""));
        acts.add(this::unlockSocket);
        if (s.reserveSupported) {
            boolean resOn = s.reserve == VehicleClient.RESERVE_ON || s.reserve == VehicleClient.RESERVE_ON_CONTINUE;
            opts.add("Scheduled charge  \u00b7  " + (resOn ? reserveRange(s) : L.s(R.string.cb_reserve_off)));
            acts.add(this::pickReserve);
        }
        Sfx.play(Sfx.S.OPEN);
        Confirm.pick(host.overlay(), t, L.s(R.string.cb_charge), "", opts.toArray(new String[0]), -1,
                L.s(R.string.btn_cancel), i -> { if (i >= 0 && i < acts.size()) acts.get(i).run(); });
    }

    private void pickCurrent() {
        VehicleClient.State s = lastVehicle;
        Confirm.pick(host.overlay(), t, L.s(R.string.cb_current_title), L.s(R.string.cb_current_msg), VehicleClient.CURRENT_LABELS,
                s.currentLimit - 1, L.s(R.string.btn_cancel), i -> vehicle.setCurrentLimit(i + 1));
    }

    private void startStop() {
        VehicleClient.State s = lastVehicle;
        int mode = VehicleClient.plugMode(s);
        if (mode == 0) return;
        boolean v2l = mode == 2;
        int ctrl = v2l ? s.dischargeControl : s.chargeControl;
        boolean running = v2l ? ctrl == VehicleClient.CTRL_START || VehicleClient.isDischarging(s.chargingStatus)
                : ctrl == VehicleClient.CTRL_START;
        if (v2l && !running && s.dischargeLimit > 0 && s.soc >= 0 && s.dischargeLimit > s.soc) {
            // come l'originale: il limite di scarica è sopra la batteria attuale, il V2L non partirebbe
            Confirm.show(host.overlay(), t, L.s(R.string.cb_v2l_title), L.f(R.string.cb_v2l_low, s.dischargeLimit + "%"),
                    L.s(R.string.btn_cancel), L.s(R.string.cb_open_energy), () -> host.openEnergy("DischargeManagementFragment"));
            return;
        }
        int title = v2l ? (running ? R.string.cb_v2l_stop_title : R.string.cb_v2l_start_title)
                : (running ? R.string.cb_charge_stop_title : R.string.cb_charge_start_title);
        int msg = v2l ? (running ? R.string.cb_v2l_stop_msg : R.string.cb_v2l_start_msg)
                : (running ? R.string.cb_charge_stop_msg : R.string.cb_charge_start_msg);
        Confirm.show(host.overlay(), t, L.s(title), L.s(msg), L.s(R.string.btn_cancel), L.s(running ? R.string.cb_stop : R.string.cb_start), () -> {
            if (v2l) vehicle.setDischarging(!running);
            else vehicle.setCharging(!running);
        });
    }

    /** 1.0.2 (issue #8): temperatura interna di nuovo come opzione; "--" se l'auto non la fornisce (mai l'esterna). */
    /** 1.0.3: Mostra sempre; Automatico solo se l'auto la fornisce davvero; Nascondi mai. */
    private boolean showInside() {
        String m = prefs.insideTempMode();
        if (Prefs.LIMIT_SHOW.equals(m)) return true;
        if (!Prefs.LIMIT_AUTO.equals(m) || prefs.insideTempMissing()) return false;
        VehicleClient.State st = lastInsideState;
        return st != null && !Float.isNaN(st.insideTemp) && !st.insideSource.isEmpty();
    }

    private final long createdAt = System.currentTimeMillis();
    private int lastPlugMode = -1;   // per il suono quando si collega il cavo

    public void onVehicle(VehicleClient.State s) {
        if (!s.connected) {
            boolean early = System.currentTimeMillis() - createdAt < 12000;
            statusTv.setText(L.s(early ? R.string.connecting_vehicle : R.string.vehicle_unavailable));
            statusIcon.setImageResource(R.drawable.ic_info);
            statusIcon.setColorFilter(t.sub);
            return;
        }
        lastVehicle = s;
        int plug = VehicleClient.plugMode(s);
        if (plug != 0 && lastPlugMode == 0) Sfx.play(Sfx.S.DONE);   // cavo appena collegato: suono di conferma
        lastPlugMode = plug;
        // 1.0.0: l'autonomia arriva sempre in km; in miglia si converte (prima cambiava solo la scritta)
        boolean mi = Units.miles(prefs, s.distUnit);
        String km = s.rangeKm > 0 && s.rangeKm < 2000 ? String.valueOf(Units.range(s.rangeKm, mi)) : "—";
        String unit = mi ? "mi" : "km";
        boolean socOk = s.soc >= 0 && s.soc <= 100;
        String soc = prefs.socDecimals() ? String.format(L.locale(), "%.1f", s.soc) : String.valueOf(Math.round(s.soc));
        if (prefs.socBig()) {
            // 0.9: percentuale in grande, autonomia accanto alla barra
            if (socOk) rangeTv.setText(soc);
            rangeUnitTv.setText("%");
            socTv.setText("—".equals(km) ? "—" : km + " " + unit);
        } else {
            rangeTv.setText(km);
            rangeUnitTv.setText(unit);
            if (socOk) socTv.setText(soc + "%");
        }
        if (socOk) battery.setValue(s.soc / 100f);
        boolean limitOn = showLimit(s);
        battery.setLimit(limitOn && s.chargeLimit > 0 && s.chargeLimit < 100 ? s.chargeLimit / 100f : -1);
        // stato solo durante ricarica o scarica (tipo, potenza, tempo rimanente); a riposo lo spazio resta vuoto
        String st = chargeText(s);
        statusTv.setText(st);
        statusIcon.setVisibility(st.isEmpty() ? INVISIBLE : VISIBLE);
        statusIcon.setImageResource(VehicleClient.isDischarging(s.chargingStatus) ? R.drawable.ic_plug : R.drawable.ic_bolt);
        statusIcon.setColorFilter(t.battery);
        styleChargeButtons(s);
        if (s.acTemp > 0 && SystemClock.uptimeMillis() > localTempUntil) {
            acTemp = s.acTemp;
            tempTv.setText(tempLabel(acTemp));
        }
        boolean outOk = s.outsideTemp > -60 && s.outsideTemp < 70;
        outIcon.setVisibility(outOk ? VISIBLE : GONE);
        // 1.0.2: solo numero e unità ("12°C"), senza la scritta "esterni"
        outTv.setText(outOk ? Math.round(s.outsideTemp) + "°C" : "");
        outTv.setVisibility(outOk ? VISIBLE : GONE);
        // temperatura interna (opzione): "--" se l'auto non fornisce un valore valido; mai 0° e mai l'esterna
        lastInsideState = s;
        boolean inShow = showInside();
        boolean inOk = !Float.isNaN(s.insideTemp) && !s.insideSource.isEmpty();
        inTv.setVisibility(inShow ? VISIBLE : GONE);
        if (inShow) inTv.setText(L.f(R.string.inside_temp, inOk ? String.valueOf(Math.round(s.insideTemp)) : "--"));
        if (inShow && !outOk) outIcon.setVisibility(VISIBLE);
        // 1.0.2 (issue SWI69 #2): fari accesi sull'auto disegnata (se lo stato si legge)
        car.setLights(s.lights == 1);
        car.setSpeed(s.speedKmh);
        updateChargeAnim(s);
        showTpms(s.tireBar, s.distUnit);
        if (s.fanLevel >= 0 && SystemClock.uptimeMillis() > localFanUntil) {
            fanLevel = s.fanLevel;
            fanTv.setText(fanLabel(fanLevel));
        }
        fanMin = s.fanMin;
        fanMax = s.fanMax;
        styleClima(acBtn, s.acOn < 0 ? 3 : s.acOn == 1 ? 1 : 0);
        styleClima(autoBtn, s.autoOn < 0 ? 3 : s.autoOn == 1 ? 1 : 0);
        styleHeat(seatLeftBtn, s.seatLeft);
        styleHeat(seatRightBtn, s.seatRight);
        styleClima(wheelBtn, s.wheelHeat < 0 ? 3 : s.wheelHeat > 0 ? 2 : 0);
        frontFogBtn.setVisibility(s.hasFrontFog ? VISIBLE : GONE);
        // ricircolo: si nasconde se l'auto non lo supporta (lettura -1)
        recircBtn.setVisibility(s.loopMode >= 0 ? VISIBLE : GONE);
        styleClima(recircBtn, s.loopMode < 0 ? 3 : ClimaIcone.ricircoloAcceso(s.loopMode) ? 1 : 0);
        setRecircIcon(s.loopMode);
        styleToggle(frontFogBtn, s.frontFog, 0xFF34C77B);
        styleToggle(rearFogBtn, s.rearFog, 0xFFFFB020);
        if (grouped) styleGroups(s);
        styleGuida(s);
        if (popup != null) popup.refresh(s);
    }

    /** Testo di stato: solo durante ricarica o scarica (tipo · potenza · tempo rimanente), altrimenti vuoto. */
    /** 1.0.5: nomi della direzione aria (valori presunti: da verificare sull'auto). */
    private String blowerDirName(int mode) {
        switch (mode) {
            case 0: return "Face";
            case 1: return "Face + feet";
            case 2: return "Feet";
            case 3: return "Feet + screen";
            case 4: return "Screen";
            default: return "—";
        }
    }

    /** 1.0.5: finestra luci ambiente (on/off, colore, luminosità, respiro, benvenuto). */
    private void showAmbientPopup() {
        final FrameLayout root = host.overlay();
        if (root == null || vehicle == null) return;
        final Context c = getContext();
        VehicleClient.State s = vehicle.last();
        final FrameLayout dim = new FrameLayout(c);
        dim.setBackgroundColor(t.day ? 0x66000000 : 0xB3000000);
        dim.setClickable(true);
        dim.setOnClickListener(v -> { if (dim.getParent() != null) ((ViewGroup) dim.getParent()).removeView(dim); });
        LinearLayout card = Ui.column(c);
        card.setBackground(Ui.round(t.panel, dp(28)));
        card.setPadding(dp(40), dp(30), dp(40), dp(26));
        card.setClickable(true);
        card.addView(Ui.text(c, "Ambient lighting", 30, t.text, Ui.MEDIUM));
        card.addView(ambToggle(c, "Light on", s != null && s.ambtOn == 1, on -> vehicle.setAmbientOn(on)), ambGap(16));
        card.addView(ambSlider(c, "Colour", 15, s != null && s.ambtColor >= 0 ? s.ambtColor : 0, vehicle::setAmbientColor), ambGap(14));
        card.addView(ambSlider(c, "Brightness", 10, s != null && s.ambtBright >= 0 ? s.ambtBright : 5, vehicle::setAmbientBrightness), ambGap(14));
        card.addView(ambToggle(c, "Breathing", s != null && s.ambtBreath == 1, on -> vehicle.setAmbientBreathing(on)), ambGap(14));
        card.addView(ambToggle(c, "Welcome light", s != null && s.ambtWlcm == 1, on -> vehicle.setAmbientWelcome(on)), ambGap(14));
        TextView close = Ui.text(c, L.s(R.string.btn_ok), 22, t.text, Ui.MEDIUM);
        close.setGravity(Gravity.CENTER);
        close.setPadding(tp(26), tp(10), tp(26), tp(10));
        close.setBackground(Ui.pressable(c, t.chip, dp(16), t));
        close.setClickable(true);
        close.setOnClickListener(v -> { if (dim.getParent() != null) ((ViewGroup) dim.getParent()).removeView(dim); });
        LinearLayout br = Ui.row(c);
        br.setGravity(Gravity.END);
        br.addView(close);
        card.addView(br, ambGap(24));
        dim.addView(card, new FrameLayout.LayoutParams(dp(760), -2, Gravity.CENTER));
        root.addView(dim, new FrameLayout.LayoutParams(-1, -1));
        Ui.popIn(card, dim);   // 1.0.5: comparsa morbida
    }

    private LinearLayout.LayoutParams ambGap(int m) {
        return Ui.margins(new LinearLayout.LayoutParams(-1, -2), 0, dp(m), 0, 0);
    }

    private View ambToggle(Context c, String label, boolean on, final java.util.function.Consumer<Boolean> cb) {
        LinearLayout r = Ui.row(c);
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.addView(Ui.text(c, label, 22, t.text, Ui.REGULAR), Ui.lpWeight(0, -2, 1f));
        android.widget.Switch sw = new android.widget.Switch(c);
        sw.setChecked(on);
        sw.setOnCheckedChangeListener((b, v) -> cb.accept(v));
        r.addView(sw);
        return r;
    }

    private View ambSlider(Context c, String label, int max, int value, final java.util.function.IntConsumer cb) {
        LinearLayout r = Ui.row(c);
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.addView(Ui.text(c, label, 22, t.text, Ui.REGULAR), Ui.margins(Ui.lp(-2, -2), 0, 0, dp(16), 0));
        android.widget.SeekBar sb = new android.widget.SeekBar(c);
        sb.setMax(max);
        sb.setProgress(Math.max(0, Math.min(max, value)));
        sb.setOnSeekBarChangeListener(new android.widget.SeekBar.OnSeekBarChangeListener() {
            public void onProgressChanged(android.widget.SeekBar b, int p, boolean u) {}
            public void onStartTrackingTouch(android.widget.SeekBar b) {}
            public void onStopTrackingTouch(android.widget.SeekBar b) { cb.accept(b.getProgress()); }
        });
        r.addView(sb, Ui.lpWeight(0, -2, 1f));
        return r;
    }

    private String chargeText(VehicleClient.State s) {
        // 1.0.5: ricarica via cavo solo se anche l'animazione la vede (stessa decisione: VehicleClient.cablePlugged)
        int cs = s.chargingStatus;
        if ((cs == 1 || cs == 3 || cs == 10 || cs == 11) && !VehicleClient.cablePlugged(s)) return "";
        String av = s.chargeKw > 0.3f && !Float.isNaN(s.chargeAmps) && !Float.isNaN(s.chargeVolts)
                ? String.format(L.locale(), " (%.0f A · %.0f V)", Math.abs(s.chargeAmps), s.chargeVolts) : "";
        String kw = s.chargeKw > 0.3f ? String.format(L.locale(), " · %.1f kW", s.chargeKw) + av : "";
        String tgt = target(s.chargeLimit);
        switch (s.chargingStatus) {
            case 1: return L.s(R.string.charge_charging) + kw + remaining(s.predictMinutes) + tgt;
            case 3: return L.s(R.string.charge_balancing) + kw + remaining(s.predictMinutes) + tgt;
            case 10: return L.s(R.string.charge_fast) + kw + remaining(s.predictMinutes) + tgt;
            case 11: return s.chargeKw > 0.3f ? L.s(R.string.charge_fast) + kw + remaining(s.predictMinutes) + tgt : "";
            case 16: return L.s(R.string.charge_wireless) + kw + remaining(s.predictMinutes) + tgt;
            case 13: return L.s(R.string.v2l_active) + kw + remaining(s.dischargeMinutes);
            default: return "";
        }
    }

    /** " · \u2192 80%" obiettivo di ricarica, vuoto se pieno o non letto. */
    private static String target(int limit) {
        return (limit >= 10 && limit < 100) ? " \u00b7 \u2192 " + limit + "%" : "";
    }

    /** " · 1 h 25 min" (tempo rimanente), vuoto se non disponibile. */
    private static String remaining(int minutes) {
        if (minutes <= 0 || minutes >= 24 * 60) return "";
        int h = minutes / 60, m = minutes % 60;
        return " · " + (h > 0 ? L.f(R.string.time_h_min, h, m) : L.f(R.string.time_min, m));
    }

    /** Aggiorna l'orologio (chiamato ogni minuto dall'activity). */
    public void updateClock() {
        if (clockTv == null) return;
        boolean h24 = android.text.format.DateFormat.is24HourFormat(getContext());
        Date now = new Date();
        clockTv.setText(new SimpleDateFormat(h24 ? "HH:mm" : "h:mm", L.locale()).format(now));
        if (sideClock != null) {
            sideClock.setText(clockTv.getText());
            sideDate.setText(longDate(now));
        }
        if (dateTv != null && dateTv.getVisibility() == VISIBLE) dateTv.setText(shortDate(now));
    }

    /** "Ven 16 ott" nella lingua scelta (giorno e mese abbreviati, senza punti). */
    public static String shortDate(Date d) {
        Locale l = L.locale();
        String day = new SimpleDateFormat("EEE", l).format(d).replace(".", "");
        String mon = new SimpleDateFormat("LLL", l).format(d).replace(".", "");
        String num = new SimpleDateFormat("d", l).format(d);
        day = day.isEmpty() ? day : day.substring(0, 1).toUpperCase(l) + day.substring(1);
        return day + " " + num + " " + mon.toLowerCase(l);
    }

    /** Indicatori in alto a destra: visibili solo se c'è qualcosa da mostrare. */
    public void onConn(com.mg4.launcher.svc.ConnClient.State s) {
        connBt.setVisibility(s.btOn ? VISIBLE : GONE);
        connBt.setAlpha(s.btConnected ? 1f : 0.4f);
        connWifi.setVisibility(s.wifiConnected ? VISIBLE : GONE);
        connWifi.setAlpha(0.45f + 0.55f * s.wifiLevel / 3f);
        boolean net = s.mobileType >= 0;
        connNet.setVisibility(net ? VISIBLE : GONE);
        connBars.setVisibility(net ? VISIBLE : GONE);
        connNet.setText(s.mobileType >= 2 ? s.mobileType + "G" : "—");
        connBars.setLevel(s.mobileType >= 2 ? s.mobileLevel : 0);
        // margine del primo elemento visibile
        boolean first = true;
        for (View v : new View[]{connBt, connWifi, connNet}) {
            if (v.getVisibility() != VISIBLE) continue;
            LayoutParams lp = (LayoutParams) v.getLayoutParams();
            lp.leftMargin = first ? 0 : dp(12);
            v.setLayoutParams(lp);
            first = false;
        }
        connRow.setVisibility(s.btOn || s.wifiConnected || net ? VISIBLE : GONE);
    }

    // =========================================================================================
    // Pannello destro
    // =========================================================================================

    private FrameLayout buildRightPanel(Context c) {
        FrameLayout f = new FrameLayout(c);
        f.setBackground(bgMap ? null : Ui.round(t.panel, dp(24)));   // 1.0.5: trasparente con mappa a sfondo
        f.setClipToOutline(true);

        mapPanel = buildMapPanel(c);
        mediaPanel = buildMediaPanel(c);
        phonePanel = buildPhonePanel(c);
        f.addView(mapPanel, new FrameLayout.LayoutParams(-1, -1));
        f.addView(mediaPanel, new FrameLayout.LayoutParams(-1, -1));
        f.addView(phonePanel, new FrameLayout.LayoutParams(-1, -1));

        LinearLayout tabs = Ui.row(c);
        tabs.setBackground(bgMap ? null : Ui.round(t.overlay, dp(16)));   // 1.0.5: trasparente con mappa a sfondo
        tabs.setPadding(dp(6), dp(6), dp(6), dp(6));
        tabMap = addTab(c, tabs, L.s(R.string.tab_map), TAB_MAP);
        if (bgMap) tabMap.setVisibility(GONE);
        tabMedia = addTab(c, tabs, L.s(R.string.tab_media), TAB_MEDIA);
        tabPhone = addTab(c, tabs, "CarPlay", TAB_PHONE);
        // 0.9.6: un solo tocco apre CarPlay / Android Auto (prima il primo tocco mostrava solo la scheda)
        // 1.0.4 (punto E5): CarPlay / Android Auto non sono più una scheda: compaiono nella barra in basso a destra
        // con l'icona originale. La terza scheda resta solo per l'app scelta nelle impostazioni (issue #23).
        // Calm Launcher: "CarPlay" e' la terza scheda fissa; apre CarPlay (DiPlay) senza cambiare pannello.
        tabPhone.setText("CarPlay");
        tabPhone.setContentDescription("CarPlay");
        tabPhone.setOnClickListener(v -> { Sfx.play(Sfx.S.OPEN); openCarPlay(); });
        tabPhone.setVisibility(VISIBLE);
        // 1.0.2 (issue #23): il pulsante in alto a destra si sceglie nelle impostazioni (CarPlay/AA come prima, un'app, nessuno)
        String top = prefs.topButton();
        topMode = Prefs.TOP_NONE.equals(top) ? 2 : top.startsWith(Prefs.TOP_APP) ? 1 : 2;
        if (topMode == 1) {
            topPkg = top.substring(Prefs.TOP_APP.length());
            String label = Cam360.label(c, topPkg);
            // 1.0.3: se l'app scelta non c'è più (o non si apre) torna il pulsante predefinito CarPlay/Android Auto
            boolean installed = Cam360.installed(c, topPkg) && Cam360.launchable(c, topPkg);
            if (installed) {
                tabPhone.setText(label);
                tabPhone.setContentDescription(label);
                tabPhone.setOnClickListener(v -> openTopApp());
                tabPhone.setVisibility(VISIBLE);
            } else {
                topMode = 2;
                topPkg = null;
            }
        }
        com.mg4.launcher.svc.Diag.put("home.pulsanteAltoDestra", topMode == 1 ? "app " + topPkg : "nessuno"
                + (top.startsWith(Prefs.TOP_APP) ? " (app scelta non installata)" : "") + " · CarPlay/Android Auto nella barra in basso");
        // indicatori Bluetooth / Wi-Fi / 4G in alto a destra, alti come i pulsanti delle sorgenti
        LinearLayout topRight = Ui.row(c);
        topRight.setGravity(Gravity.CENTER_VERTICAL);
        connRow = Ui.row(c);
        connRow.setGravity(Gravity.CENTER_VERTICAL);
        connRow.setPadding(dp(14), 0, dp(14), 0);
        connRow.setBackground(Ui.round(t.overlay, dp(16)));
        connBt = Ui.icon(c, R.drawable.ic_bluetooth, t.text, 22);
        connRow.addView(connBt, new LayoutParams(dp(22), dp(22)));
        connWifi = Ui.icon(c, R.drawable.ic_wifi, t.text, 24);
        connRow.addView(connWifi, Ui.margins(new LayoutParams(dp(24), dp(24)), dp(12), 0, 0, 0));
        connNet = Ui.text(c, "4G", 14, t.text, Ui.MEDIUM);
        connRow.addView(connNet, Ui.margins(new LayoutParams(-2, -2), dp(12), 0, 0, 0));
        connBars = new Bars.Signal(c);
        connBars.setColors(t.text, t.track);
        connRow.addView(connBars, Ui.margins(new LayoutParams(dp(22), dp(18)), dp(5), 0, 0, dp(2)));
        connRow.setVisibility(GONE);
        topRight.addView(connRow, new LayoutParams(-2, tp(SRC_H)));
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(-2, -2, Gravity.TOP | Gravity.END);
        lp.setMargins(0, dp(20), dp(20), 0);
        f.addView(topRight, lp);
        // 1.0.4 (punto E2): Mappa/Media scende in basso a sinistra, sulla riga dei preferiti e prima di loro. Sta sopra
        // a tutti i riquadri (Mappa e Media) sempre nello stesso punto: centrato sulla riga dei preferiti (alta FAV_H).
        // L'ordine in alto della 1.0.3 non serve più (in alto restano solo le sorgenti) e l'opzione è stata tolta.
        int inset = rhd && sysIndicator ? dp(SYSTEM_LIGHT_INSET) : 0;
        // 1.0.5: con mappa a sfondo, le schede (Media/CarPlay) vanno in basso a DESTRA, allineate al resto.
        FrameLayout.LayoutParams tl = new FrameLayout.LayoutParams(-2, -2,
                Gravity.BOTTOM | (bgMap ? Gravity.END : Gravity.START));
        if (bgMap) tl.setMargins(0, 0, dp(28), tabsBottom());
        else tl.setMargins(dp(28) + inset, 0, 0, tabsBottom());
        f.addView(tabs, tl);
        tabsBox = tabs;
        // calm.115: opzione per nascondere i pulsanti Mappa/Media/CarPlay (il CarPlay via cavo ha la sua icona in barra)
        // calm.151: con la mappa a sfondo questi pulsanti coprivano l'elenco "Prossimi": li togliamo del tutto.
        // Il Media non serve (il pannello resta sempre visibile sopra la mappa) e il CarPlay diventa un'icona
        // nella riga sorgenti, accanto a Library (vedi showSources).
        if (prefs.hideSwitchTabs() || bgMap) tabs.setVisibility(GONE);
        // i preferiti partono subito dopo Mappa/Media (solo a sinistra; con mappa a sfondo le schede sono a destra)
        tabs.addOnLayoutChangeListener((v, l, tp, r, b, ol, ot, or, ob) -> {
            if (favBottom == null || bgMap || r - l == or - ol) return;
            android.view.ViewGroup.MarginLayoutParams fl = (android.view.ViewGroup.MarginLayoutParams) favScroll.getLayoutParams();
            int want = inset + (r - l) + dp(16);
            if (fl.leftMargin != want) {
                fl.leftMargin = want;
                favScroll.setLayoutParams(fl);
            }
        });
        // Mappa: titolo, ricerca e arrivo restano sopra la riga di Mappa/Media
        int above = tabsBottom() + tp(TABS_H) + dp(12);
        navIdle.setPadding(navIdle.getPaddingLeft(), navIdle.getPaddingTop(), navIdle.getPaddingRight(), above);
        FrameLayout.LayoutParams el = (FrameLayout.LayoutParams) navEta.getLayoutParams();
        el.bottomMargin = above;
        navEta.setLayoutParams(el);
        topRightBox = topRight;
        topRight.addOnLayoutChangeListener((v, l, tp, r, b, ol, ot, or, ob) -> {
            if (l != ol || r != or) fitSources();
        });
        return f;
    }

    private void openTopApp() {
        if (topPkg == null) return;
        try {
            android.content.Intent i = getContext().getPackageManager().getLaunchIntentForPackage(topPkg);
            if (i != null) getContext().startActivity(i.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK));
        } catch (Exception e) {
            com.mg4.launcher.svc.Diag.error("home.pulsanteAltoDestra", e.toString());
        }
    }

    private TextView addTab(Context c, LinearLayout parent, String label, int which) {
        TextView tv = Ui.text(c, label, ts(18), t.sub, Ui.MEDIUM);
        tv.setGravity(Gravity.CENTER);
        tv.setPadding(tp(22), 0, tp(22), 0);
        tv.setMinHeight(tp(TABS_H - 12));
        tv.setClickable(true);
        tv.setOnClickListener(v -> { Sfx.play(Sfx.S.TOGGLE_ON); selectTab(which, true); });
        parent.addView(tv, Ui.margins(Ui.lp(-2, tp(TABS_H - 12)), which == 0 ? 0 : dp(6), 0, 0, 0));
        return tv;
    }

    // 1.0.5: mostra un pannello con una dissolvenza morbida solo quando passa da nascosto a visibile.
    private void showPanel(View p, boolean show) {
        if (p == null) return;
        boolean was = p.getVisibility() == VISIBLE;
        p.setVisibility(show ? VISIBLE : GONE);
        if (show && !was) Ui.fadeIn(p);
    }

    private void selectTab(int which, boolean byUser) {
        tab = which;
        if (byUser) userPickedTab = true;
        // La mappa resta visibile anche sotto il Media (fa da sfondo vivo); sotto CarPlay invece si spegne.
        // calm.132: se i pulsanti Mappa/Media/CarPlay sono nascosti, la riga sorgenti (Radio/Library) deve restare
        // sempre accessibile — quindi teniamo il pannello Media (dov'è) anche fuori dalla scheda Media (mai sotto CarPlay).
        // calm.151: con la mappa a sfondo il pulsante Media non c'è più, quindi il pannello media (brano + "Prossimi")
        // resta sempre visibile sopra la mappa — anche quando la navigazione passa a TAB_MAP — tranne durante CarPlay.
        boolean keepMediaForSources = (prefs.hideSwitchTabs() || bgMap) && which != TAB_PHONE;
        showPanel(mapPanel, !bgMap && (which == TAB_MAP || which == TAB_MEDIA));
        showPanel(mediaPanel, which == TAB_MEDIA || keepMediaForSources);
        showPanel(phonePanel, which == TAB_PHONE);
        styleTab(tabMap, which == TAB_MAP);
        styleTab(tabMedia, which == TAB_MEDIA);
        styleTab(tabPhone, which == TAB_PHONE);
        // 1.0.5: tornando sul Media (o passando da mappa piena a pannello) riapplichiamo subito l'ultimo stato,
        // così il brano in riproduzione e i pulsanti sorgente non restano fermi a quello di prima.
        if (which == TAB_MEDIA && media != null) onMedia(media.last());
    }

    private void styleTab(TextView tv, boolean on) {
        tv.setBackground(on ? Ui.round(t.text, dp(12)) : Ui.pressable(getContext(), 0, 12, t));
        tv.setTextColor(on ? t.panel : t.sub);
    }

    // ---- mappa -------------------------------------------------------------------------------

    private View buildMapPanel(Context c) {
        FrameLayout f = new FrameLayout(c);
        if (prefs.liveMap()) {
            // Calm Launcher: mappa reale dal vivo "dove siamo" (AuDHD), si ricentra mentre si guida
            boolean mapNight = prefs.nightDim() && !com.mg4.launcher.svc.DayNight.get(c).isDay();
            // calm.121: mappa a tutto schermo (scheda Mappa) → mostra la via; la scritta sotto l'auto la gestisce la mappa a sfondo
            LiveMap homeMap = new LiveMap(c, mapNight, 0.5f, 0.5f, false, false, false);
            homeMap.setKeepScreenOn(true);   // calm.121: niente salvaschermo con la mappa a tutto schermo
            f.addView(homeMap, new FrameLayout.LayoutParams(-1, -1));
        } else {
            Bars.MapDecor decor = new Bars.MapDecor(c);
            decor.setColors(t.map, t.road, t.roadMinor);
            f.addView(decor, new FrameLayout.LayoutParams(-1, -1));
        }

        // velo sfumato da sinistra: il testo resta leggibile sopra la mappa decorativa
        View veil = new View(c);
        veil.setBackground(new android.graphics.drawable.GradientDrawable(
                android.graphics.drawable.GradientDrawable.Orientation.LEFT_RIGHT,
                new int[]{withAlpha(t.panel, 0xF2), withAlpha(t.panel, 0xC8), withAlpha(t.panel, 0x00)}));
        if (!prefs.liveMap()) f.addView(veil, new FrameLayout.LayoutParams(dp(820), -1));

        // nessuna guida: titolo, barra di ricerca, Casa / Lavoro, "Apri con"
        navIdle = Ui.column(c);
        navIdle.setGravity(Gravity.CENTER_VERTICAL);
        navIdle.setPadding(dp(48), dp(30), dp(40), dp(28));

        TextView q = Ui.text(c, L.s(R.string.where_to), 44, t.text, Ui.MEDIUM);
        q.setLetterSpacing(-0.01f);
        navIdle.addView(q);
        navDefaultTv = Ui.oneLine(Ui.text(c, "", 18, t.sub, Ui.REGULAR));
        navIdle.addView(navDefaultTv, Ui.margins(new LayoutParams(-2, -2), 0, dp(6), 0, 0));

        LinearLayout search = Ui.row(c);
        search.setGravity(Gravity.CENTER_VERTICAL);
        search.setPadding(dp(26), 0, dp(12), 0);
        search.setBackground(Ui.pressable(c, t.chip, 38, t));
        search.setClickable(true);
        search.setContentDescription(L.s(R.string.search_destination));
        search.setOnClickListener(v -> host.launchNavigator());
        search.addView(Ui.icon(c, R.drawable.ic_search, t.sub, 28), new LayoutParams(tp(28), tp(28)));
        search.addView(Ui.oneLine(Ui.text(c, L.s(R.string.search_destination), ts(22), t.sub, Ui.REGULAR)),
                Ui.margins(Ui.lpWeight(0, -2, 1), dp(16), 0, dp(12), 0));
        FrameLayout go = new FrameLayout(c);
        go.setBackground(Ui.round(t.accent, tp(26)));
        go.addView(Ui.icon(c, R.drawable.ic_nav, t.onAccent, 26), new FrameLayout.LayoutParams(tp(26), tp(26), Gravity.CENTER));
        search.addView(go, new LayoutParams(tp(52), tp(52)));
        navIdle.addView(search, Ui.margins(new LayoutParams(dp(640), tp(76)), 0, dp(22), 0, 0));

        navPlaces = Ui.row(c);
        navHomeBtn = placeTile(c, R.drawable.ic_home, L.s(R.string.home_place), v -> nav.goHome());
        navOfficeBtn = placeTile(c, R.drawable.ic_work, L.s(R.string.work_place), v -> nav.goOffice());
        navPlaces.addView(navHomeBtn, Ui.margins(new LayoutParams(dp(312), tp(88)), 0, 0, dp(16), 0));
        navPlaces.addView(navOfficeBtn, new LayoutParams(dp(312), tp(88)));
        navIdle.addView(navPlaces, Ui.margins(new LayoutParams(-2, -2), 0, dp(16), 0, 0));

        // apri con: MG / telefono (CarPlay, Android Auto) / navigatori installati (Waze, Google Maps...)
        navWithBox = Ui.column(c);
        LinearLayout wl = Ui.row(c);
        wl.setGravity(Gravity.BOTTOM);
        TextView wt = Ui.text(c, L.s(R.string.open_with).toUpperCase(L.locale()), 13, t.sub, Ui.MEDIUM);
        wt.setLetterSpacing(0.08f);
        wl.addView(wt);
        wl.addView(Ui.oneLine(Ui.text(c, "· " + L.s(R.string.open_with_hint), 13, t.sub, Ui.REGULAR)),
                Ui.margins(new LayoutParams(-2, -2), dp(8), 0, 0, 0));
        navWithBox.addView(wl);
        navWith = Ui.row(c);
        navWithBox.addView(navWith, Ui.margins(new LayoutParams(-2, -2), -dp(5), dp(8), 0, 0));
        navIdle.addView(navWithBox, Ui.margins(new LayoutParams(-2, -2), 0, dp(22), 0, 0));
        buildNavWith(c, false);
        f.addView(navIdle, new FrameLayout.LayoutParams(-1, -1));
        if (prefs.liveMap()) navIdle.setVisibility(GONE);

        // guida in corso (1.0.5, proposta di sommistica, PR #31): riquadro al centro in verticale, a sinistra del pannello,
        // largo al massimo 500 dp × dimensione comandi; icona della manovra 76, distanza 30 sp, istruzione 26 sp, via 18 sp
        // (tutto × dimensione comandi). Con la guida a destra e la spia di sistema resta lo spazio della spia.
        navCard = Ui.column(c);
        navCard.setBackground(Ui.round(t.overlay, dp(18)));
        navCard.setPadding(dp(22), dp(16), dp(26), dp(16));
        LinearLayout maneuverRow = Ui.row(c);
        maneuverRow.setGravity(Gravity.CENTER_VERTICAL);
        navManeuverIcon = Ui.icon(c, R.drawable.ic_turn, t.text, 76);
        maneuverRow.addView(navManeuverIcon, new LayoutParams(tp(76), tp(76)));
        LinearLayout txt = Ui.column(c);
        navCardTitle = Ui.oneLine(Ui.text(c, "", ts(30), t.text, Ui.MEDIUM));
        navCardSub = Ui.text(c, "", ts(26), t.text, Ui.REGULAR);
        navCardSub.setMaxLines(2);
        navCardSub.setEllipsize(android.text.TextUtils.TruncateAt.END);
        navRoad = Ui.oneLine(Ui.text(c, "", ts(18), t.sub, Ui.REGULAR));
        txt.addView(navCardTitle);
        txt.addView(navCardSub, Ui.margins(new LayoutParams(-1, -2), 0, dp(4), 0, 0));
        txt.addView(navRoad, Ui.margins(new LayoutParams(-1, -2), 0, dp(8), 0, 0));
        maneuverRow.addView(txt, Ui.margins(Ui.lpWeight(0, -2, 1), dp(22), 0, 0, 0));
        navCard.addView(maneuverRow, new LayoutParams(-1, -2));
        // icona non riconosciuta: pulsante per mandare allo sviluppatore il log (solo codice e tipo di istruzione)
        missingIconButton = Ui.text(c, L.s(R.string.nav_missing_send), ts(17), t.onAccent, Ui.MEDIUM);
        missingIconButton.setGravity(Gravity.CENTER_VERTICAL);
        missingIconButton.setBackground(Ui.pressable(c, t.accent, 10, t));
        missingIconButton.setPadding(dp(16), dp(10), dp(16), dp(10));
        missingIconButton.setMinHeight(tp(48));
        missingIconButton.setClickable(true);
        missingIconButton.setVisibility(GONE);
        navCard.addView(missingIconButton, Ui.margins(new LayoutParams(-1, -2), 0, dp(16), 0, 0));
        missingIconStatus = Ui.text(c, "", ts(14), t.sub, Ui.REGULAR);
        missingIconStatus.setVisibility(GONE);
        navCard.addView(missingIconStatus, Ui.margins(new LayoutParams(-1, -2), 0, dp(8), 0, 0));
        navCard.setClickable(true);
        navCard.setOnClickListener(v -> openNavigation());
        int inset = rhd && sysIndicator ? SYSTEM_LIGHT_INSET : 0;
        FrameLayout.LayoutParams cl = new FrameLayout.LayoutParams(Math.round(dp(500) * Ui.K), -2, Gravity.CENTER_VERTICAL | Gravity.START);
        // centro spostato in alto: sotto restano l'arrivo e Mappa/Media (con "Molto grande" il riquadro li toccava)
        cl.setMargins(dp(20 + inset), 0, dp(20), Math.round(dp(70) * Ui.K));
        f.addView(navCard, cl);
        // 1.0.5 (sperimentale): navigatore MG in finestra sopra tutto il pannello, solo da guardare
        if (!prefs.liveMap() && prefs.mapPanelWindow() && NavWindow.available(c, prefs)) {
            NavWindow[] nw = new NavWindow[1];
            nw[0] = new NavWindow(c, prefs, new NavWindow.Listener() {
                @Override
                public void refused() {
                    post(() -> {
                        if (nw[0].getParent() != null) ((ViewGroup) nw[0].getParent()).removeView(nw[0]);
                        android.widget.Toast.makeText(getContext(), L.s(R.string.pip_refused), android.widget.Toast.LENGTH_LONG).show();
                    });
                }

                @Override
                public void openFull() {
                    host.launchNavigator(Prefs.NAV_MG);
                }
            });
            f.addView(nw[0], new FrameLayout.LayoutParams(-1, -1));
        }
        // pannello stretto (guida a destra, comandi grandi): il riquadro non esce dal pannello
        f.addOnLayoutChangeListener((v, l, tp, r, b, ol, ot, or, ob) -> {
            int w = r - l;
            if (w <= 0 || w == or - ol) return;
            FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) navCard.getLayoutParams();
            int want = Math.min(Math.round(dp(500) * Ui.K), Math.max(dp(200), w - dp(40 + inset)));
            if (lp.width != want) {
                lp.width = want;
                navCard.post(() -> navCard.setLayoutParams(lp));
            }
        });

        navEta = Ui.row(c);
        navEta.setBackground(Ui.round(t.overlay, dp(16)));
        navEta.setPadding(dp(18), dp(12), dp(18), dp(12));
        navEtaArrive = Ui.text(c, "", 18, t.text, Ui.MEDIUM);
        navEtaMin = Ui.text(c, "", 18, t.text, Ui.MEDIUM);
        navEtaKm = Ui.text(c, "", 18, t.text, Ui.MEDIUM);
        navEta.addView(navEtaArrive);
        navEta.addView(navEtaMin, Ui.margins(new LayoutParams(-2, -2), dp(22), 0, 0, 0));
        navEta.addView(navEtaKm, Ui.margins(new LayoutParams(-2, -2), dp(22), 0, 0, 0));
        FrameLayout.LayoutParams el = new FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM | Gravity.START);
        el.setMargins(dp(20), 0, 0, dp(20));
        f.addView(navEta, el);
        navCard.setVisibility(GONE);
        navEta.setVisibility(GONE);

        // con la mappa dal vivo non serve l'etichetta "scorciatoia" (la mappa e' gia' quella vera)
        if (!prefs.liveMap()) f.addView(shortcutHint(c, L.s(R.string.map_shortcut_hint)), hintLp());
        return f;
    }

    /** Etichetta "scorciatoia": icona + testo su sfondo velato. */
    private View shortcutHint(Context c, String text) {
        LinearLayout h = Ui.row(c);
        h.setGravity(Gravity.CENTER_VERTICAL);
        h.setBackground(Ui.round(t.overlay, dp(14)));
        h.setPadding(dp(14), dp(8), dp(16), dp(8));
        h.addView(Ui.icon(c, R.drawable.ic_open, t.sub, 18), new LayoutParams(dp(18), dp(18)));
        h.addView(Ui.oneLine(Ui.text(c, text, 15, t.sub, Ui.REGULAR)), Ui.margins(new LayoutParams(-2, -2), dp(10), 0, 0, 0));
        return h;
    }

    private FrameLayout.LayoutParams hintLp() {
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM | Gravity.END);
        lp.setMargins(0, 0, dp(20), dp(20));
        return lp;
    }

    private static int withAlpha(int color, int alpha) {
        return (color & 0x00FFFFFF) | (alpha << 24);
    }

    /** Riquadro Casa / Lavoro: icona in un cerchio + nome + "Avvia percorso". */
    private LinearLayout placeTile(Context c, int icon, String label, View.OnClickListener l) {
        LinearLayout tile = Ui.row(c);
        tile.setGravity(Gravity.CENTER_VERTICAL);
        tile.setPadding(dp(16), 0, dp(18), 0);
        tile.setBackground(Ui.pressable(c, t.chip, 22, t));
        tile.setClickable(true);
        tile.setContentDescription(label);
        tile.setOnClickListener(l);
        FrameLayout ic = new FrameLayout(c);
        ic.setBackground(Ui.round(t.overlay, dp(28)));
        ic.addView(Ui.icon(c, icon, t.text, 26), new FrameLayout.LayoutParams(tp(26), tp(26), Gravity.CENTER));
        tile.addView(ic, new LayoutParams(tp(56), tp(56)));
        LinearLayout tx = Ui.column(c);
        tx.addView(Ui.oneLine(Ui.text(c, label, ts(21), t.text, Ui.MEDIUM)));
        tx.addView(Ui.oneLine(Ui.text(c, L.s(R.string.go_there), ts(15), t.sub, Ui.REGULAR)), Ui.margins(new LayoutParams(-2, -2), 0, dp(2), 0, 0));
        tile.addView(tx, Ui.margins(Ui.lpWeight(0, -2, 1), dp(16), 0, 0, 0));
        tile.addView(Ui.icon(c, R.drawable.ic_chev_right, t.sub, 22), new LayoutParams(dp(22), dp(22)));
        return tile;
    }

    /** Riga "Apri con": piccoli pulsanti; tieni premuto per renderlo il navigatore predefinito. */
    private void buildNavWith(Context c, boolean phone) {
        navWithPhone = phone;
        navWith.removeAllViews();
        String pref = prefs.navApp();
        addNavChip(c, "MG", Prefs.NAV_MG, pref);
        if (phone) {
            addNavChip(c, media.last().deviceType == MediaClient.DEV_AAUTO ? "Android Auto" : "CarPlay", Prefs.NAV_PHONE, pref);
        }
        String defName = "MG";
        for (com.mg4.launcher.apps.AppCatalog.App a : host.otherNavApps()) {
            addNavChip(c, a.label, a.packageName, pref);
            if (a.packageName.equals(pref)) defName = a.label;
        }
        if (Prefs.NAV_PHONE.equals(pref) || (Prefs.NAV_AUTO.equals(pref) && phone)) {
            defName = media.last().deviceType == MediaClient.DEV_AAUTO ? "Android Auto" : "CarPlay";
        }
        navDefaultTv.setText(L.f(R.string.nav_default, defName));
        navWithBox.setVisibility(navWith.getChildCount() > 1 ? VISIBLE : GONE);
    }

    private void addNavChip(Context c, String label, String value, String pref) {
        boolean def = value.equals(pref) || (Prefs.NAV_AUTO.equals(pref) && value.equals(navWithPhone ? Prefs.NAV_PHONE : Prefs.NAV_MG));
        TextView chip = Ui.text(c, label, ts(16), def ? t.text : t.sub, Ui.MEDIUM);
        chip.setGravity(Gravity.CENTER);
        chip.setPadding(tp(18), 0, tp(18), 0);
        chip.setMinHeight(tp(44));
        chip.setBackground(Ui.pressable(c, def ? t.chip : t.overlay, 22, t));
        chip.setClickable(true);
        chip.setOnClickListener(v -> host.launchNavigator(value));
        chip.setOnLongClickListener(v -> {
            prefs.setNavApp(value);
            buildNavWith(getContext(), navWithPhone);
            return true;
        });
        navWith.addView(chip, Ui.margins(Ui.lp(-2, tp(44)), dp(5), 0, dp(5), 0));
        chip.setBackground(Ui.pressable(c, def ? t.text : t.chip, 22, t));
        chip.setTextColor(def ? t.panel : t.text);
    }

    private void openNavigation() {
        MediaClient.State m = media.last();
        if (m.deviceType != 0 && m.tbtActive) {
            media.openProjection();
            media.openRemoteNavigation();
        } else {
            host.launchNavigator();
        }
    }

    public void onNav(NavClient.State n) {
        MediaClient.State m = media.last();
        boolean remote = m.deviceType != 0 && m.tbtActive;
        boolean guiding = n.navigating || remote;
        boolean lm = prefs.liveMap();   // con la mappa dal vivo il pannello resta pulito: niente overlay di navigazione
        navHomeBtn.setVisibility(!lm && n.connected && n.hasHome ? VISIBLE : GONE);
        navOfficeBtn.setVisibility(!lm && n.connected && n.hasOffice ? VISIBLE : GONE);
        navPlaces.setVisibility(!lm && n.connected && (n.hasHome || n.hasOffice) ? VISIBLE : GONE);
        navIdle.setVisibility(!lm && !guiding ? VISIBLE : GONE);
        navCard.setVisibility(!lm && guiding ? VISIBLE : GONE);
        navEta.setVisibility(!lm && n.navigating && !remote && n.remainSeconds > 0 ? VISIBLE : GONE);
        // 1.0.5: icona della manovra dal codice del navigatore MG (0-39, ManeuverIcons); CarPlay/AA: freccia generica
        int icon = remote ? R.drawable.ic_turn : ManeuverIcons.drawable(n.turnIcon);
        navManeuverIcon.setImageResource(icon);
        boolean missing = n.navigating && !remote && n.turnMeters >= 0 && icon == R.drawable.ic_maneuver_unknown;
        if (missing && !missingIconSending) missingIconStatus.setText(L.f(R.string.nav_missing_code, n.turnIcon));
        missingIconButton.setVisibility(missing ? VISIBLE : GONE);
        missingIconStatus.setVisibility(missing ? VISIBLE : GONE);
        missingIconButton.setEnabled(!missingIconSending);
        missingIconButton.setOnClickListener(v -> {
            if (missingIconSending) return;
            missingIconSending = true;
            missingIconButton.setEnabled(false);
            missingIconStatus.setText(L.f(R.string.nav_missing_sending, n.turnIcon));
            com.mg4.launcher.svc.LogUploader.reportMissingIcon(n.turnIcon, n.turnMeters, n.turnText, r -> {
                missingIconSending = false;
                missingIconButton.setEnabled(true);
                missingIconStatus.setText(L.s(r == com.mg4.launcher.svc.LogUploader.ICON_SENT ? R.string.nav_missing_sent
                        : r == com.mg4.launcher.svc.LogUploader.ICON_QUEUED ? R.string.nav_missing_queued
                        : r == com.mg4.launcher.svc.LogUploader.ICON_RETRY ? R.string.nav_missing_retry
                        : r == com.mg4.launcher.svc.LogUploader.ICON_NOT_CONFIGURED ? R.string.nav_missing_not_configured
                        : R.string.nav_missing_error));
            });
        });
        navRoad.setVisibility(GONE);
        if (remote) {
            navCardTitle.setText(m.tbtDistance.isEmpty() ? (m.deviceType == MediaClient.DEV_AAUTO ? "Android Auto" : "CarPlay") : m.tbtDistance);
            navCardSub.setText(m.tbtRoad.isEmpty() ? L.s(R.string.nav_phone) : m.tbtRoad);
        } else if (n.navigating) {
            if (n.turnMeters >= 0) {
                navCardTitle.setText(km(n.turnMeters));
                navCardSub.setText(!n.turnText.isEmpty() ? n.turnText : !n.road.isEmpty() ? n.road : L.s(R.string.next_maneuver));
                // via sotto l'istruzione (solo a schermo, mai nei log)
                boolean road = !n.turnText.isEmpty() && !n.road.isEmpty() && !n.road.equals(n.turnText);
                navRoad.setText(road ? n.road : "");
                navRoad.setVisibility(road ? VISIBLE : GONE);
            } else {
                navCardTitle.setText(n.road.isEmpty() ? L.s(R.string.navigating) : n.road);
                navCardSub.setText(n.remainMeters > 0 ? L.f(R.string.remaining, km(n.remainMeters)) : L.s(R.string.tap_open_nav));
            }
            if (n.remainSeconds > 0) {
                Date arrive = new Date(System.currentTimeMillis() + n.remainSeconds * 1000L);
                navEtaArrive.setText(L.f(R.string.arrival, new SimpleDateFormat("HH:mm", L.locale()).format(arrive)));
                navEtaMin.setText(Math.max(1, Math.round(n.remainSeconds / 60f)) + " min");
                navEtaKm.setText(n.remainMeters > 0 ? km(n.remainMeters) : "");
            }
        }
        if (sideNavIdle != null) {
            sideNavIdle.setVisibility(guiding ? GONE : VISIBLE);
            sideNavCard.setVisibility(guiding ? VISIBLE : GONE);
            sideNavTitle.setText(navCardTitle.getText());
            sideNavSub.setText(navCardSub.getText());
        }
        // all'avvio di una guida mostra la mappa, a meno che l'utente non abbia scelto un'altra scheda
        if (guiding && !wasNavigating && (!userPickedTab || tab != TAB_PHONE)) selectTab(TAB_MAP, false);
        wasNavigating = guiding;
    }

    /** Distanza del navigatore nell'unità mostrata (1.0.0: anche in miglia). */
    private String km(int meters) {
        return Units.distance(meters, Units.miles(prefs, lastVehicle.distUnit));
    }

    // ---- media -------------------------------------------------------------------------------

    private View buildMediaPanel(Context c) {
        LinearLayout col = Ui.column(c);
        col.setPadding(dp(28), dp(20), dp(20), dp(20));
        mediaCol = col;
        // Velo semitrasparente: sotto il Media resta la mappa viva, così il pannello non è un rettangolo grigio vuoto.
        // Consuma i tocchi (niente trascinamenti accidentali della mappa) e tiene leggibili testo e comandi.
        col.setClickable(true);
        // 1.0.5: con mappa a sfondo il pannello media è trasparente (si vede la mappa sotto; la leggibilità la dà il
        // gradiente). Tutto è allineato a destra (gravity END + spazio vuoto nel "body"), ma la riga sorgenti
        // (Radio/Library) tiene un margine destro per NON finire sotto la barra di stato di sistema (BT/Wi-Fi/4G).
        if (bgMap) {
            col.setBackgroundColor(0x00000000);
            col.setGravity(Gravity.END);
        } else {
            col.setBackgroundColor((t.panel & 0x00FFFFFF) | 0xA8000000);
        }

        // sorgenti: un pulsante per ciascuna (Radio, USB, Bluetooth, Online, + CarPlay/Android Auto se collegato)
        // 1.0.4 (punto E4): pulsanti più grandi (+15%), ognuno con il suo fondo e un bordo leggero; niente riquadro comune
        srcRow = Ui.row(c);
        // guida a destra con la spia luci: la riga sorgenti parte più a destra (spazio di oggi, SYSTEM_LIGHT_INSET).
        // 1.0.5: con mappa a sfondo, margine destro per restare a sinistra della barra di stato di sistema.
        int srcRight = bgMap ? dp(180) : 0;
        col.addView(srcRow, Ui.margins(new LayoutParams(-2, tp(SRC_H)), rhd && sysIndicator ? dp(SYSTEM_LIGHT_INSET) : 0, 0, srcRight, 0));
        srcRow.addOnLayoutChangeListener((v, l, tp, r, b, ol, ot, or, ob) -> {
            alignBand();
            if (r - l != or - ol) fitSources();
        });

        // sotto-opzioni della sorgente (oggi FM/DAB della Radio), sotto il pulsante Radio e allineate al suo bordo
        // sinistro. 1.0.4: tolta la linea a "L" che collegava il pulsante alle bande. Visibile solo con la Radio attiva.
        bandBox = Ui.row(c);
        bandBox.setGravity(Gravity.CENTER_VERTICAL);
        // 1.0.4 (punto E1): FM/DAB torna sotto il pulsante Radio (come nella 1.0.2), con la misura della 1.0.3
        bandBox.setVisibility(GONE);

        // corpo: a sinistra copertina + comandi + preferiti, a destra (solo radio) l'elenco delle stazioni trovate
        LinearLayout body = Ui.row(c);
        mediaBody = body;
        col.addView(body, Ui.margins(Ui.lpWeight(-1, 0, 1), 0, dp(10), 0, 0));
        LinearLayout left = Ui.column(c);
        // 1.0.5: con la mappa a sfondo, uno spazio vuoto a sinistra spinge i comandi media nella metà destra,
        // così il centro della mappa resta libero e leggibile.
        if (bgMap) body.addView(new View(c), Ui.lpWeight(0, -1, 1));
        body.addView(left, Ui.lpWeight(0, -1, 1));
        // 1.0.4: FM/DAB sta in cima alla colonna di sinistra, così l'elenco delle stazioni a destra parte alla sua
        // stessa altezza (subito sotto le sorgenti) e riempie lo spazio che prima restava vuoto
        left.addView(bandBox, Ui.margins(new LayoutParams(-2, tp(BAND_H) + dp(Ui.K > 1.2f ? 2 : 8)), 0, 0, 0, 0));

        LinearLayout main = Ui.row(c);
        main.setGravity(Gravity.CENTER_VERTICAL);
        left.addView(main, Ui.margins(Ui.lpWeight(-1, 0, 1), dp(8), dp(Ui.K > 1.2f ? 0 : 4), 0, 0));

        FrameLayout art = new FrameLayout(c);
        mediaArt = art;   // 1.0.5: riferimento per la dissolvenza della copertina al cambio brano
        art.setBackground(Ui.pressable(c, t.chip, 26, t));
        art.setClipToOutline(true);
        art.setClickable(true);
        art.setContentDescription(L.s(R.string.open_source_app));
        art.setOnClickListener(v -> openCurrentSourceApp());
        artIcon = Ui.icon(c, R.drawable.ic_music, t.sub, 84);
        art.addView(artIcon, new FrameLayout.LayoutParams(dp(84), dp(84), Gravity.CENTER));
        artLogo = new ImageView(c);
        artLogo.setScaleType(ImageView.ScaleType.FIT_CENTER);
        artLogo.setPadding(dp(20), dp(20), dp(20), dp(20));
        art.addView(artLogo, new FrameLayout.LayoutParams(-1, -1));
        // 1.0.2: copertina del brano (Bluetooth), se il telefono la manda
        artCover = new ImageView(c);
        artCover.setScaleType(ImageView.ScaleType.CENTER_CROP);
        artCover.setVisibility(GONE);
        art.addView(artCover, new FrameLayout.LayoutParams(-1, -1));
        artRadio = Ui.column(c);
        artRadio.setGravity(Gravity.CENTER);
        artBand = Ui.text(c, "FM", 20, t.sub, Ui.MEDIUM);
        artBand.setLetterSpacing(0.12f);
        artBand.setGravity(Gravity.CENTER);
        artFreq = Ui.oneLine(Ui.text(c, "", 54, t.text, Ui.LIGHT));
        artFreq.setGravity(Gravity.CENTER);
        artUnit = Ui.oneLine(Ui.text(c, "MHz", 19, t.sub, Ui.REGULAR));
        artUnit.setGravity(Gravity.CENTER);
        artRadio.addView(artBand, new LayoutParams(-1, -2));
        artRadio.addView(artFreq, Ui.margins(new LayoutParams(-1, -2), 0, dp(2), 0, dp(2)));
        artRadio.addView(artUnit, new LayoutParams(-1, -2));
        artRadio.setPadding(dp(12), 0, dp(12), 0);
        art.addView(artRadio, new FrameLayout.LayoutParams(-1, -1));
        // con i comandi più grandi la copertina si restringe un po' per lasciare spazio ai pulsanti
        int artSize = dp(Ui.K > 1.2f ? 160 : Math.round(208 - 110 * (Ui.K - 1)));   // 1.0.4: in "Molto grande" 160, entra senza tagli
        main.addView(art, new LayoutParams(artSize, artSize));

        LinearLayout info = Ui.column(c);
        main.addView(info, Ui.margins(Ui.lpWeight(0, -2, 1), dp(28), 0, 0, 0));

        mMeta = Ui.oneLine(Ui.text(c, "", 15, t.sub, Ui.MEDIUM));
        mMeta.setLetterSpacing(0.16f);
        mMeta.setLetterSpacing(0.06f);
        info.addView(mMeta, new LayoutParams(-1, -2));
        mTitle = Ui.oneLine(Ui.text(c, "", 40 * Math.min(Ui.K, 1.15f), t.text, Ui.LIGHT));   // luxury polish: titolo sottile
        mTitle.setLetterSpacing(-0.01f);
        info.addView(mTitle, Ui.margins(new LayoutParams(-1, -2), 0, dp(4), 0, 0));
        mSub = Ui.oneLine(Ui.text(c, "", 21, t.sub, Ui.REGULAR));
        info.addView(mSub, Ui.margins(new LayoutParams(-1, -2), 0, dp(4), 0, 0));

        progressRow = Ui.column(c);
        mProgress = new Bars.Progress(c);
        mProgress.setColors(t.track, t.text);
        progressRow.addView(mProgress, new LayoutParams(-1, dp(6)));
        LinearLayout times = Ui.row(c);
        mPos = Ui.text(c, "", 16, t.sub, Ui.REGULAR);
        mDur = Ui.text(c, "", 16, t.sub, Ui.REGULAR);
        times.addView(mPos);
        times.addView(Ui.spacer(c));
        times.addView(mDur);
        progressRow.addView(times, Ui.margins(new LayoutParams(-1, -2), 0, dp(8), 0, 0));
        info.addView(progressRow, Ui.margins(new LayoutParams(-1, -2), 0, dp(16), 0, 0));

        // comandi grandi + banda FM/DAB subito accanto. 1.0.3: la banda torna qui (nella 1.0.2 era sotto la riga delle
        // sorgenti), più grande di prima: alta come i pulsanti avanti/indietro, scritte più grandi
        LinearLayout ctr = Ui.row(c);
        mediaCtr = ctr;   // 1.0.5: riferimento per nascondere i comandi in radio
        ctr.setGravity(Gravity.CENTER_VERTICAL);
        // 1.0.4: in "Molto grande" questi tasti restano grandi come in "Grande": in altezza non c'è spazio per di più
        // (prima il tasto play usciva tagliato sopra e sotto)
        float cf = Math.min(Ui.K, 1.15f) / Ui.K;
        int prevSz = Math.round(64 * cf), playSz = Math.round(84 * cf);
        ctr.addView(Ui.iconButton(c, t, R.drawable.ic_prev, t.text, t.chip, prevSz, Math.round(28 * cf), 32 * cf, L.s(R.string.previous), v -> musicSkip(false)));
        FrameLayout play = Ui.iconButton(c, t, R.drawable.ic_pause, t.panel, t.text, playSz, Math.round(36 * cf), 42 * cf, L.s(R.string.play_pause), v -> musicTogglePlay());
        playIcon = (ImageView) play.getChildAt(0);
        int gap = dp(Ui.K > 1 ? 14 : 20);
        ctr.addView(play, Ui.margins(Ui.lp(tp(playSz), tp(playSz)), gap, 0, gap, 0));
        ctr.addView(Ui.iconButton(c, t, R.drawable.ic_next, t.text, t.chip, prevSz, Math.round(28 * cf), 32 * cf, L.s(R.string.next), v -> musicSkip(true)));
        bandRow = Ui.row(c);
        bandRow.setBackground(Ui.round(t.chip, dp(18)));
        bandRow.setPadding(dp(6), dp(6), dp(6), dp(6));
        bandChips = new TextView[2];
        String[] bands = {"FM", "DAB"};
        int[] bandIds = {MediaClient.BAND_FM, MediaClient.BAND_DAB};
        for (int i = 0; i < 2; i++) {
            final int band = bandIds[i];
            TextView b = Ui.text(c, bands[i], ts(22), t.sub, Ui.MEDIUM);
            b.setGravity(Gravity.CENTER);
            b.setMinWidth(tp(80));
            b.setPadding(tp(18), 0, tp(18), 0);
            b.setClickable(true);
            b.setContentDescription(L.s(R.string.src_radio) + " " + bands[i]);
            b.setOnClickListener(v -> {
                pendingBand = band;
                pendingBandUntil = SystemClock.uptimeMillis() + 4000;
                styleBands(band);
                media.switchBand(band);
            });
            bandRow.addView(b, Ui.margins(Ui.lp(-2, tp(60)), i == 0 ? 0 : dp(4), 0, 0, 0));
            bandChips[i] = b;
        }
        bandBox.addView(bandRow, Ui.lp(-2, tp(BAND_H)));
        info.addView(ctr, Ui.margins(new LayoutParams(-1, -2), 0, dp(20), 0, 0));

        // preferiti radio con i loghi (FM e DAB)
        android.widget.HorizontalScrollView hs = new android.widget.HorizontalScrollView(c);
        hs.setHorizontalScrollBarEnabled(false);
        hs.setOverScrollMode(OVER_SCROLL_NEVER);
        favRow = Ui.row(c);
        favRow.setGravity(Gravity.CENTER_VERTICAL);
        favRow.setMinimumHeight(tp(FAV_H));   // 1.0.4: tessere (o l'invito senza preferiti) centrate sulla riga
        hs.addView(favRow);
        favScroll = hs;
        // calm.150/151: "Prossimi" a tutta larghezza SOTTO i comandi (prima era incastrato di fianco, dentro la riga
        // copertina+comandi centrata, e veniva tagliato: non si vedeva nessun brano). Qui, in colonna, ha il suo spazio.
        // Si mostra solo con lo streaming/USB diretto (vedi refreshUpNext); con la radio resta nascosto.
        upNext = Ui.column(c);
        upNext.setVisibility(GONE);
        left.addView(upNext, Ui.margins(new LayoutParams(-1, -2), 0, dp(8), 0, 0));

        // 1.0.4 (punto E2): riga in basso alta FAV_H, sempre presente: a sinistra c'è Mappa/Media (sopra, in
        // sovrimpressione), poi i preferiti della radio. Con le altre sorgenti resta solo Mappa/Media.
        FrameLayout bottom = new FrameLayout(c);
        bottom.addView(hs, new FrameLayout.LayoutParams(-1, -1));
        favBottom = bottom;
        left.addView(bottom, Ui.margins(new LayoutParams(-1, tp(FAV_H)), 0, dp(10), 0, 0));

        // elenco delle stazioni trovate dalla radio (banda attuale)
        stationPanel = Ui.column(c);
        stationPanel.setBackground(Ui.round(t.overlay, dp(20)));
        stationPanel.setPadding(dp(8), dp(14), dp(8), dp(8));
        LinearLayout sh = Ui.row(c);
        sh.setGravity(Gravity.CENTER_VERTICAL);
        sh.setPadding(dp(12), 0, dp(10), dp(6));
        stationTitle = Ui.text(c, "", ts(15), t.sub, Ui.MEDIUM);
        stationTitle.setLetterSpacing(0.08f);
        sh.addView(stationTitle, Ui.lpWeight(0, -2, 1));
        stationCount = Ui.text(c, "", ts(15), t.sub, Ui.REGULAR);
        sh.addView(stationCount);
        stationPanel.addView(sh, new LayoutParams(-1, -2));
        android.widget.ScrollView ss = new android.widget.ScrollView(c);
        ss.setVerticalScrollBarEnabled(false);
        ss.setOverScrollMode(OVER_SCROLL_NEVER);
        stationList = Ui.column(c);
        ss.addView(stationList, new FrameLayout.LayoutParams(-1, -2));
        stationScroll = ss;
        stationPanel.addView(ss, Ui.lpWeight(-1, 0, 1));
        stationHead = sh;
        // 1.0.4: solo righe intere (prima in "Molto grande" l'ultima era tagliata a metà)
        stationPanel.addOnLayoutChangeListener((v, l, tp, r, b, ol, ot, or, ob) -> {
            if (b - tp != ob - ot) fitStationRows();
        });
        stationEmpty = Ui.column(c);
        stationEmpty.setGravity(Gravity.CENTER);
        stationEmpty.setPadding(dp(18), 0, dp(18), 0);
        TextView et = Ui.text(c, L.s(R.string.stations_empty), 16, t.sub, Ui.REGULAR);
        et.setGravity(Gravity.CENTER);
        stationEmpty.addView(et);
        TextView eb = Ui.text(c, L.s(R.string.open_radio_app), ts(17), t.text, Ui.MEDIUM);
        eb.setGravity(Gravity.CENTER);
        eb.setPadding(tp(22), 0, tp(22), 0);
        eb.setBackground(Ui.pressable(c, t.chip, 14, t));
        eb.setClickable(true);
        eb.setOnClickListener(v -> host.launch("com.saicmotor.hmi.radio", "com.saicmotor.hmi.radio.app.RadioHomeActivity"));
        stationEmpty.addView(eb, Ui.margins(new LayoutParams(-2, tp(52)), 0, dp(16), 0, 0));
        stationPanel.addView(stationEmpty, Ui.lpWeight(-1, 0, 1));
        // 1.0.4: la colonna cresce con la dimensione scelta (stesso fattore del testo), così il centro non resta vuoto
        body.addView(stationPanel, Ui.margins(new LayoutParams(dp(STATION_W * Ui.K), -1), dp(18), 0, 0, 0));
        return col;
    }

    private void styleBands(int band) {
        int sel = band == MediaClient.BAND_DAB ? 1 : band == MediaClient.BAND_FM ? 0 : -1;
        for (int i = 0; i < bandChips.length; i++) {
            bandChips[i].setBackground(i == sel ? Ui.round(t.text, dp(14)) : Ui.pressable(getContext(), 0, 14, t));
            bandChips[i].setTextColor(i == sel ? t.panel : t.sub);
        }
    }

    private static String sourceLabel(int src) {
        if (src == LIBRARY) return "Library";
        switch (src) {
            case MediaClient.SRC_RADIO: return L.s(R.string.src_radio);
            case MediaClient.SRC_USB: return "USB";
            case MediaClient.SRC_BT: return "Bluetooth";
            case MediaClient.SRC_ONLINE: return L.s(R.string.src_online);
            case MediaClient.SRC_CARPLAY: return "CarPlay";
            case MediaClient.SRC_AAUTO: return "Android Auto";
            default: return L.s(R.string.media_generic);
        }
    }

    /** Pulsanti delle sorgenti: si ricreano solo se cambia l'elenco, poi si aggiorna l'evidenziazione. */
    private void showSources(MediaClient.State m) {
        Context c = getContext();
        // 1.0.4 (issue #28): solo le sorgenti scelte nelle impostazioni. CarPlay/Android Auto non stanno qui: hanno la
        // loro icona originale nella barra in basso.
        java.util.List<Integer> shownSrc = new java.util.ArrayList<>();
        for (int src : m.sources) if (!isProjection(src) && prefs.sourceShown(src)) shownSrc.add(src);
        if (shownSrc.isEmpty()) for (int src : m.sources) if (!isProjection(src)) shownSrc.add(src);
        StringBuilder sig = new StringBuilder();
        for (int src : shownSrc) sig.append(src).append(',');
        if (!sig.toString().equals(srcSignature)) {
            srcSignature = sig.toString();
            srcRow.removeAllViews();
            // si parte sempre con scritte e spazi normali; fitSources() stringe gli spazi se non c'è posto
            srcCompact = false;
            srcFit = 0;
            boolean compact = false;
            for (int i = 0; i < shownSrc.size(); i++) {
                final int src = shownSrc.get(i);
                if (src == MediaClient.SRC_ONLINE && !prefs.showOnline()) continue;   // Amazon/online nascosto
                TextView b = Ui.text(c, sourceLabel(src), ts(19.5f), t.sub, Ui.MEDIUM);
                b.setGravity(Gravity.CENTER_VERTICAL);
                b.setPadding(tp(compact ? 16 : 20), 0, tp(compact ? 18 : 24), 0);
                b.setCompoundDrawablePadding(dp(11));
                b.setClickable(true);
                b.setTag(src);
                b.setContentDescription(sourceLabel(src));
                b.setOnClickListener(v -> {
                    if (musicCtl != null) musicCtl.getTransportControls().pause();   // ferma la libreria: torna alla sorgente auto
                    pendingSource = src;
                    pendingSourceUntil = SystemClock.uptimeMillis() + 3000;
                    mediaEngaged = true;   // calm.116: l'utente ha scelto una sorgente → ora il riquadro può comparire (anche radio)
                    styleSources(src);
                    media.selectSource(src);
                });
                srcRow.addView(b, Ui.margins(Ui.lp(-2, -1), i == 0 ? 0 : dp(8), 0, 0, 0));
            }
            TextView lib = Ui.text(c, "Library", ts(19.5f), t.sub, Ui.MEDIUM);
            lib.setGravity(Gravity.CENTER_VERTICAL);
            lib.setPadding(tp(20), 0, tp(24), 0);
            lib.setCompoundDrawablePadding(dp(11));
            lib.setClickable(true);
            lib.setTag(LIBRARY);
            lib.setContentDescription("Music library");
            lib.setOnClickListener(v -> openMusic());
            srcRow.addView(lib, Ui.margins(Ui.lp(-2, -1), dp(8), 0, 0, 0));
            // calm.151: con la mappa a sfondo, il CarPlay sta qui come icona (accanto a Library), non più come pulsante
            // "CarPlay" che copriva l'elenco "Prossimi". Apre CarPlay (DiPlay) senza cambiare pannello.
            if (bgMap) {
                TextView cp = Ui.text(c, "", ts(19.5f), t.text, Ui.MEDIUM);
                cp.setGravity(Gravity.CENTER);
                cp.setPadding(tp(18), 0, tp(18), 0);
                cp.setClickable(true);
                cp.setTag(CARPLAY_TAB);
                cp.setContentDescription("CarPlay");
                cp.setBackground(sourceBg());
                android.graphics.drawable.Drawable d = getContext().getDrawable(R.drawable.ic_carplay).mutate();
                d.setTint(t.text);
                d.setBounds(0, 0, tp(28), tp(28));
                cp.setCompoundDrawables(d, null, null, null);
                cp.setOnClickListener(v -> { Sfx.play(Sfx.S.OPEN); openCarPlay(); });
                srcRow.addView(cp, Ui.margins(Ui.lp(-2, -1), dp(8), 0, 0, 0));
            }
        }
        int shown = SystemClock.uptimeMillis() < pendingSourceUntil ? pendingSource : m.source;
        styleSources(shown);
        srcRow.post(this::fitSources);
    }

    /**
     * 1.0.2 (issue #23): le sorgenti restano con la loro scritta se c'è spazio prima dei pulsanti in alto a destra (per
     * esempio con il pulsante in alto a destra su "nessuno"); altrimenti, come prima, solo icone tranne quella scelta.
     */
    private void fitSources() {
        if (srcRow == null || topRightBox == null || srcRow.getWidth() == 0 || srcFit >= 3) return;
        int[] a = new int[2], b = new int[2];
        srcRow.getLocationOnScreen(a);
        topRightBox.getLocationOnScreen(b);
        boolean overlap = topRightBox.getVisibility() == VISIBLE && a[0] + srcRow.getWidth() > b[0] - dp(12)
                && mediaPanel.getVisibility() == VISIBLE;
        if (!overlap) return;
        // 1.0.4: le scritte restano; prima si stringono margini e spazi tra i pulsanti (due passi), solo icone se
        // proprio non basta (con 4 sorgenti e "Molto grande" non succede)
        srcFit++;
        srcCompact = srcFit >= 3;
        if (srcCompact) com.mg4.launcher.svc.Diag.put("home.sorgenti", "solo icone: spazio insufficiente anche con gli spazi stretti");
        applySrcFit();
        styleSources(SystemClock.uptimeMillis() < pendingSourceUntil ? pendingSource : media.last().source);
    }

    private static boolean isProjection(int src) {
        return src == MediaClient.SRC_CARPLAY || src == MediaClient.SRC_AAUTO;
    }

    /** Margini interni e spazi tra i pulsanti delle sorgenti secondo srcFit. */
    private void applySrcFit() {
        int pl = srcFit == 0 ? 20 : srcFit == 1 ? 14 : 10, pr = srcFit == 0 ? 24 : srcFit == 1 ? 16 : 12;
        int gap = srcFit == 0 ? 8 : srcFit == 1 ? 5 : 3;
        for (int i = 0; i < srcRow.getChildCount(); i++) {
            View v = srcRow.getChildAt(i);
            v.setPadding(tp(pl), 0, tp(pr), 0);
            LayoutParams lp = (LayoutParams) v.getLayoutParams();
            lp.leftMargin = i == 0 ? 0 : dp(gap);
            v.setLayoutParams(lp);
        }
    }

    /** Allinea FM/DAB al bordo sinistro del pulsante Radio. */
    private void alignBand() {
        if (bandBox == null || srcRow == null) return;
        bandBox.post(() -> {
            View radioBtn = null;
            for (int i = 0; i < srcRow.getChildCount(); i++) {
                View v = srcRow.getChildAt(i);
                if (Integer.valueOf(MediaClient.SRC_RADIO).equals(v.getTag())) radioBtn = v;
            }
            int x = radioBtn == null ? 0 : radioBtn.getLeft();
            int left = ((LayoutParams) srcRow.getLayoutParams()).leftMargin + x;
            LayoutParams lp = (LayoutParams) bandBox.getLayoutParams();
            if (lp.leftMargin != left) {
                lp.leftMargin = left;
                bandBox.setLayoutParams(lp);
            }
        });
    }

    private void styleSources(int selected) {
        for (int i = 0; i < srcRow.getChildCount(); i++) {
            TextView b = (TextView) srcRow.getChildAt(i);
            int src = (Integer) b.getTag();
            if (src == CARPLAY_TAB) continue;   // calm.151: l'icona CarPlay non è una sorgente: niente restyle/evidenziazione
            boolean on = src == selected;
            // 1.0.4: ogni pulsante ha il suo fondo (chip) e un bordo leggero (track); quello scelto resta pieno come prima
            b.setBackground(on ? Ui.round(t.text, dp(14)) : sourceBg());
            b.setTextColor(on ? t.panel : t.text);
            boolean compact = srcCompact;
            b.setText(compact && !on ? "" : sourceLabel(src));
            b.setCompoundDrawablePadding(compact && !on ? 0 : dp(srcFit == 0 ? 11 : 7));
            android.graphics.drawable.Drawable d = getContext().getDrawable(sourceIcon(src)).mutate();
            d.setTint(on ? t.panel : t.text);
            d.setBounds(0, 0, tp(25), tp(25));
            b.setCompoundDrawables(d, null, null, null);
        }
    }

    /** Fondo di un pulsante sorgente non scelto: chip + bordo di 1,5 dp color track, angoli 14, effetto al tocco. */
    private android.graphics.drawable.Drawable sourceBg() {
        android.graphics.drawable.GradientDrawable g = Ui.round(t.chip, dp(14));
        g.setStroke(Math.max(1, dp(1.5f)), t.track);
        return new android.graphics.drawable.RippleDrawable(
                android.content.res.ColorStateList.valueOf(t.day ? 0x22000000 : 0x33FFFFFF), g, null);
    }

    /** Riquadro di una stazione preferita: logo (o iniziali) + nome. */
    private View stationTile(Context c, MediaClient.Station st, boolean current) {
        LinearLayout tile = Ui.column(c);
        tile.setGravity(Gravity.CENTER_HORIZONTAL);
        tile.setClickable(true);
        tile.setContentDescription(st.label());
        tile.setBackground(Ui.pressable(c, 0, 16, t));
        tile.setOnClickListener(v -> media.tune(st));
        FrameLayout box = new FrameLayout(c);
        android.graphics.drawable.GradientDrawable g = new android.graphics.drawable.GradientDrawable();
        g.setColor(t.chip);
        g.setCornerRadius(dp(18));
        if (current) g.setStroke(dp(2), t.text);
        box.setBackground(g);
        box.setClipToOutline(true);
        if (st.logo != null) {
            ImageView iv = new ImageView(c);
            iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
            iv.setImageBitmap(st.logo);
            iv.setPadding(dp(8), dp(8), dp(8), dp(8));
            box.addView(iv, new FrameLayout.LayoutParams(-1, -1));
        } else {
            TextView ini = Ui.text(c, initials(st), ts(18), t.text, Ui.MEDIUM);
            ini.setGravity(Gravity.CENTER);
            box.addView(ini, new FrameLayout.LayoutParams(-1, -1));
        }
        TextView band = Ui.text(c, st.band == MediaClient.BAND_DAB ? "DAB" : "FM", ts(10), t.sub, Ui.MEDIUM);
        band.setPadding(dp(5), dp(1), dp(5), dp(1));
        band.setBackground(Ui.round(t.panel, dp(6)));
        FrameLayout.LayoutParams blp = new FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM | Gravity.END);
        blp.setMargins(0, 0, dp(5), dp(5));
        box.addView(band, blp);
        // 1.0.4: le tessere crescono con la dimensione scelta, come il resto (prima restavano fisse)
        tile.addView(box, new LayoutParams(tp(60), tp(60)));
        // sempre nome + frequenza (o DAB+), anche con il logo
        TextView name = Ui.oneLine(Ui.text(c, st.label(), ts(14), current ? t.text : t.sub, Ui.MEDIUM));
        name.setGravity(Gravity.CENTER);
        tile.addView(name, Ui.margins(new LayoutParams(tp(92), -2), 0, dp(4), 0, 0));
        String freq = st.band == MediaClient.BAND_DAB ? "DAB+" : String.format(L.locale(), "%.1f MHz", st.khz / 1000f);
        TextView fq = Ui.oneLine(Ui.text(c, freq, ts(12), t.sub, Ui.REGULAR));
        fq.setGravity(Gravity.CENTER);
        tile.addView(fq, new LayoutParams(tp(92), -2));
        tile.setPadding(dp(4), dp(4), dp(4), dp(4));
        return tile;
    }

    private static String initials(MediaClient.Station st) {
        String n = st.name.trim();
        if (n.isEmpty()) return st.label();
        String[] w = n.split("\\s+");
        if (w.length == 1) return w[0].length() <= 5 ? w[0].toUpperCase(L.locale()) : w[0].substring(0, 4).toUpperCase(L.locale());
        return (w[0].substring(0, 1) + w[1].substring(0, 1)).toUpperCase(L.locale());
    }

    /** Riga dell'elenco stazioni: logo (o iniziali) + nome + frequenza; tocca per sintonizzare. */
    private View stationRow(Context c, MediaClient.Station st, boolean current) {
        LinearLayout row = Ui.row(c);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(10), 0, dp(12), 0);
        row.setBackground(current ? Ui.round(t.chip, dp(14)) : Ui.pressable(c, 0, 14, t));
        row.setClickable(true);
        row.setContentDescription(st.label());
        row.setOnClickListener(v -> media.tune(st));
        FrameLayout box = new FrameLayout(c);
        box.setBackground(Ui.round(current ? t.overlay : t.chip, dp(10)));
        box.setClipToOutline(true);
        if (st.logo != null) {
            ImageView iv = new ImageView(c);
            iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
            iv.setImageBitmap(st.logo);
            iv.setPadding(dp(4), dp(4), dp(4), dp(4));
            box.addView(iv, new FrameLayout.LayoutParams(-1, -1));
        } else {
            TextView ini = Ui.text(c, initials(st), ts(13), t.text, Ui.MEDIUM);
            ini.setGravity(Gravity.CENTER);
            box.addView(ini, new FrameLayout.LayoutParams(-1, -1));
        }
        row.addView(box, new LayoutParams(tp(48), tp(48)));
        LinearLayout tx = Ui.column(c);
        String sub = st.band == MediaClient.BAND_DAB ? "DAB+" : String.format(L.locale(), "FM %.1f MHz", st.khz / 1000f);
        // sempre logo (o iniziali) + nome + frequenza o DAB+
        tx.addView(Ui.oneLine(Ui.text(c, st.label(), ts(20), t.text, current ? Ui.MEDIUM : Ui.REGULAR)));
        tx.addView(Ui.oneLine(Ui.text(c, sub, ts(15.5f), t.sub, Ui.REGULAR)));
        row.addView(tx, Ui.margins(Ui.lpWeight(0, -2, 1), dp(12), 0, 0, 0));
        if (current) row.addView(Ui.icon(c, R.drawable.ic_wave, t.text, 20), new LayoutParams(tp(22), tp(22)));
        return row;
    }

    /** Altezza dell'elenco stazioni = numero intero di righe (lo spazio che avanza resta vuoto in fondo al riquadro). */
    private void fitStationRows() {
        if (stationScroll == null || stationHead == null) return;
        int inner = stationPanel.getHeight() - stationPanel.getPaddingTop() - stationPanel.getPaddingBottom() - stationHead.getHeight();
        int row = tp(STATION_ROW) + dp(2);
        if (inner <= 0 || row <= 0) return;
        int want = Math.max(1, inner / row) * row;
        LayoutParams lp = (LayoutParams) stationScroll.getLayoutParams();
        if (lp.height == want && lp.weight == 0) return;
        lp.height = want;
        lp.weight = 0;
        stationScroll.setLayoutParams(lp);
    }

    private void showStations(MediaClient.State m) {
        boolean dab = m.radioBand == MediaClient.BAND_DAB;
        stationTitle.setText(L.f(R.string.stations_title, dab ? "DAB" : "FM").toUpperCase(L.locale()));
        stationCount.setText(m.stations.isEmpty() ? "" : String.valueOf(m.stations.size()));
        StringBuilder sig = new StringBuilder(m.stationKey).append('#').append(m.radioBand);
        for (MediaClient.Station st : m.stations) sig.append('|').append(st.key).append(st.logo != null ? '+' : '-');
        boolean empty = m.stations.isEmpty();
        stationScroll.setVisibility(empty ? GONE : VISIBLE);
        stationEmpty.setVisibility(empty ? VISIBLE : GONE);
        if (sig.toString().equals(stationSignature)) return;
        boolean firstForBand = m.radioBand != stationBand;
        stationBand = m.radioBand;
        stationSignature = sig.toString();
        stationList.removeAllViews();
        Context c = getContext();
        int currentIndex = -1;
        for (int i = 0; i < m.stations.size(); i++) {
            MediaClient.Station st = m.stations.get(i);
            boolean cur = st.key.equals(m.stationKey);
            if (cur) currentIndex = i;
            stationList.addView(stationRow(c, st, cur), Ui.margins(new LayoutParams(-1, tp(STATION_ROW)), 0, 0, 0, dp(2)));
        }
        // porta in vista la stazione in onda
        if (currentIndex >= 0) {
            final int idx = currentIndex;
            stationScroll.post(() -> {
                View v = stationList.getChildAt(idx);
                if (v == null) return;
                int y = v.getTop() - (stationScroll.getHeight() - v.getHeight()) / 2;
                if (firstForBand) stationScroll.scrollTo(0, Math.max(0, y));
                else if (v.getTop() < stationScroll.getScrollY() || v.getBottom() > stationScroll.getScrollY() + stationScroll.getHeight())
                    stationScroll.smoothScrollTo(0, Math.max(0, y));
            });
        }
    }

    private void showFavorites(MediaClient.State m) {
        StringBuilder sig = new StringBuilder(m.stationKey);
        for (MediaClient.Station st : m.favorites) sig.append('|').append(st.key).append(st.logo != null ? '+' : '-');
        if (sig.toString().equals(favSignature)) return;
        favSignature = sig.toString();
        favRow.removeAllViews();
        for (MediaClient.Station st : m.favorites) {
            favRow.addView(stationTile(getContext(), st, st.key.equals(m.stationKey)), Ui.margins(new LayoutParams(-2, -2), 0, 0, dp(8), 0));
        }
    }

    private void openCurrentSourceApp() {
        // 1.0.5: se sta suonando la libreria del launcher, apri la libreria (non Amazon Music, che era insensato).
        if (directAudio) { openMusic(); return; }
        MediaClient.State m = media.last();
        switch (m.source) {
            case MediaClient.SRC_RADIO:
                host.launch("com.saicmotor.hmi.radio", "com.saicmotor.hmi.radio.app.RadioHomeActivity");
                break;
            case MediaClient.SRC_ONLINE:
                // 0.9: Amazon Music se c'è, altrimenti Spotify
                if (MediaClient.ONLINE_AMAZON.equals(media.onlinePackage())) media.openOnlineApp("tocco sul lettore");
                else host.launch("com.saicmotor.mediacenter", "com.saicmotor.mediacenter.spotify.MainActivity");
                break;
            case MediaClient.SRC_CARPLAY:
            case MediaClient.SRC_AAUTO:
                media.openProjection();
                break;
            default:
                host.launch("com.saicmotor.hmi.music", "com.saicmotor.hmi.music.ui.activity.MusicActivity");
                break;
        }
    }

    private static int sourceIcon(int src) {
        if (src == LIBRARY) return R.drawable.ic_music;
        switch (src) {
            case MediaClient.SRC_USB: return R.drawable.ic_usb;
            case MediaClient.SRC_BT: return R.drawable.ic_bluetooth;
            case MediaClient.SRC_ONLINE: return R.drawable.ic_wave;
            case MediaClient.SRC_CARPLAY:
            case MediaClient.SRC_AAUTO: return R.drawable.ic_smartphone;
            default: return R.drawable.ic_radio;
        }
    }

    /** calm.119: mostra il nome della via come testo nativo, centrato sotto l'auto (solo se l'auto è mostrata). */
    public void showHomeStreet(String name) {
        if (streetLabel == null) return;
        String n = name == null ? "" : name.trim();
        boolean show = !n.isEmpty() && carShown;
        streetLabel.setText(n);
        streetLabel.setVisibility(show ? VISIBLE : GONE);
    }

    /** calm.115: true se il testo è solo il nome dell'app musicale online (segnaposto), non un brano reale. */
    private static boolean isAppLabel(String s) {
        if (s == null) return false;
        String t = s.trim();
        return t.equalsIgnoreCase("Amazon Music") || t.equalsIgnoreCase("Spotify") || t.equalsIgnoreCase("Online");
    }

    public void onMedia(MediaClient.State m) {
        boolean radio = m.source == MediaClient.SRC_RADIO;
        showSources(m);
        libShowing = false;
        if (musicCtl != null) {
            android.media.session.PlaybackState ps0 = musicCtl.getPlaybackState();
            int st0 = ps0 != null ? ps0.getState() : 0;
            boolean up = st0 == android.media.session.PlaybackState.STATE_PLAYING;
            boolean has = up || st0 == android.media.session.PlaybackState.STATE_PAUSED || st0 == android.media.session.PlaybackState.STATE_BUFFERING;
            libShowing = up || (has && !m.playing);   // la libreria cede alla sorgente auto quando questa suona
        }
        // 1.0.5: se la libreria (sessione) o lo streaming diretto stanno suonando, NON siamo in radio, anche se la
        // sorgente auto scelta è ancora la radio. Così spariscono i pannelli radio (FM/DAB, frequenza, elenco stazioni)
        // che altrimenti restavano sopra al brano in riproduzione.
        boolean direct = directAudio && musicPlayer != null && musicPlayer.current() != null;
        if (libShowing || direct) { radio = false; styleSources(LIBRARY); }
        // 1.0.5: in radio i comandi prev/play/next al centro non fanno nulla: li nascondiamo (la radio ha i suoi
        // comandi - banda, frequenza, stazioni). Si mostrano solo con le altre sorgenti.
        if (mediaCtr != null) mediaCtr.setVisibility(radio ? GONE : VISIBLE);
        // 1.0.5: all'avvio, con niente realmente in riproduzione, non mostriamo il segnaposto "Amazon Music".
        boolean idleNP = m.activeSrc == 0 && !radio && !libShowing && !direct;
        mTitle.setText(idleNP ? "" : m.title);
        mSub.setText(idleNP ? "" : m.subtitle);
        // 1.0.4: riga vuota, o radio con comandi grandi (la banda è già nel riquadro della frequenza) = niente spazio
        mSub.setVisibility(idleNP || m.subtitle.isEmpty() || (radio && (big || Ui.K > 1.05f)) ? GONE : VISIBLE);
        // 1.0.5: il riquadro "in riproduzione" compare SOLO quando qualcosa suona davvero (o è in pausa su una
        // sorgente attiva), mai perché hai solo toccato Libreria/una sorgente e sei tornato indietro. "mediaEngaged"
        // si accende quando parte l'audio e si spegne quando tutto torna inattivo: così sparisce il segnaposto
        // "Amazon Music" sia all'avvio sia dopo aver aperto e chiuso la Libreria senza scegliere nulla.
        if (m.playing) mediaEngaged = true;
        else if (idleNP) mediaEngaged = false;
        // calm.116: la radio NON apre più il riquadro all'avvio da sola — solo se qualcosa suona o l'utente
        // ha scelto una sorgente (mediaEngaged). Prima "radio" forzava sempre la comparsa all'avvio.
        boolean showNP = mediaEngaged || m.playing || libShowing || direct;
        if (mediaBody != null) mediaBody.setVisibility(showNP ? VISIBLE : GONE);
        // 1.0.5: spinge il brano sulla mappa a sfondo: in basso a sinistra compare "Via | Brano · Artista".
        // Senza mappa a sfondo l'host ignora la chiamata (nessun effetto).
        String npForMap = "";
        if (showNP && !idleNP && m.title != null) {
            // calm.115: non spingere sulla mappa il nome dell'app online ("Amazon Music"/"Spotify") come se
            // fosse un brano — era la scritta che "spuntava" in basso a sinistra sopra le altre schermate.
            String tt = isAppLabel(m.title) ? "" : m.title.trim();
            String ss = (m.subtitle == null || isAppLabel(m.subtitle)) ? "" : m.subtitle.trim();
            if (!tt.isEmpty() && !ss.isEmpty()) npForMap = tt + "  ·  " + ss;
            else npForMap = tt.isEmpty() ? ss : tt;
        }
        host.setNowPlaying(npForMap);
        // 1.0.5: con lo streaming diretto la copertina la gestisce applyDirectToPanel() in fondo; qui NON la tocchiamo,
        // altrimenti la copertina appariva un attimo e poi tornava l'onda.
        if (!direct) {   // calm.150/151: "Prossimi" solo con streaming/USB diretto; fuori di lì torna la riga preferiti
            if (upNext != null) upNext.setVisibility(GONE);
            if (favBottom != null) favBottom.setVisibility(VISIBLE);
        }
        if (!direct) {
            boolean logo = radio && m.logo != null;
            artLogo.setVisibility(logo ? VISIBLE : GONE);
            if (logo) artLogo.setImageBitmap(m.logo);
            artRadio.setVisibility(radio && !logo ? VISIBLE : GONE);
            boolean cover = !radio && m.art != null;
            artCover.setVisibility(cover ? VISIBLE : GONE);
            if (cover) artCover.setImageBitmap(m.art);
            artIcon.setVisibility(radio || cover ? GONE : VISIBLE);
            artIcon.setImageResource(idleNP ? R.drawable.ic_music : sourceIcon(m.source));
        }
        // 1.0.5: dissolvenza della copertina solo quando il brano cambia davvero (non a ogni aggiornamento)
        String npKey = idleNP ? "" : (m.source + "|" + m.title + "|"
                + (direct && musicPlayer.current() != null ? musicPlayer.current().id : ""));
        if (!npKey.isEmpty() && !npKey.equals(lastNpKey)) Ui.fadeIn(mediaArt);
        lastNpKey = npKey;
        if (radio) {
            boolean dab = m.radioBand == MediaClient.BAND_DAB;
            String band = dab ? "DAB+" : m.radioBand == MediaClient.BAND_AM ? "AM" : "FM";
            artBand.setText(band);
            artFreq.setText(dab ? m.title : m.radioFreq);
            artFreq.setTextSize(dab ? 30 : 56);
            artUnit.setText(m.radioUnit);
            mMeta.setText(dab ? band + (m.radioUnit.isEmpty() ? "" : " · " + m.radioUnit)
                    : band + (m.radioFreq.isEmpty() ? "" : " · " + m.radioFreq + " " + m.radioUnit));
            styleBands(SystemClock.uptimeMillis() < pendingBandUntil ? pendingBand : m.radioBand);
            showFavorites(m);
        } else {
            mMeta.setText(idleNP ? "" : sourceLabel(m.source).toUpperCase(L.locale()));
        }
        // 1.0.4: banda FM/DAB sotto il pulsante Radio, solo per la Radio
        if ((bandBox.getVisibility() == VISIBLE) != radio) {
            bandBox.setVisibility(radio ? VISIBLE : GONE);
            ((LayoutParams) mediaBody.getLayoutParams()).topMargin = dp(radio ? 2 : 12);
            mediaBody.requestLayout();
            alignBand();
        }
        // con poco spazio in verticale (comandi grandi o barra grande) la riga "FM · 101,5 MHz" lascia posto alla banda
        mMeta.setVisibility(radio && (big || Ui.K > 1.05f) ? GONE : VISIBLE);
        stationPanel.setVisibility(radio ? VISIBLE : GONE);
        if (radio) showStations(m);
        favScroll.setVisibility(radio && !m.favorites.isEmpty() ? VISIBLE : GONE);
        boolean hasProgress = !radio && m.durationMs > 0;
        progressRow.setVisibility(hasProgress ? VISIBLE : GONE);
        if (hasProgress) {
            long pos = Math.max(0, m.positionMs);
            mProgress.setValue(m.positionMs >= 0 ? pos / (float) m.durationMs : 0);
            mPos.setText(m.positionMs >= 0 ? time(pos) : "");
            mDur.setText(time(m.durationMs));
        }
        playIcon.setImageResource(m.playing ? R.drawable.ic_pause : R.drawable.ic_play);
        miniPlayIcon.setImageResource(m.playing ? R.drawable.ic_pause : R.drawable.ic_play);
        if (sideMediaTitle != null) {
            sideMediaTitle.setText(idleNP ? "" : (m.title.isEmpty() ? sourceLabel(m.source) : m.title));
            sideMediaSub.setText(idleNP ? "" : sourceLabel(m.source) + (m.subtitle.isEmpty() ? "" : " · " + m.subtitle));
            sideMediaPlay.setImageResource(m.playing ? R.drawable.ic_pause : R.drawable.ic_play);
            if (radio && m.logo != null || !radio && m.art != null) {
                sideMediaArt.clearColorFilter();
                sideMediaArt.setPadding(0, 0, 0, 0);
                sideMediaArt.setScaleType(radio ? ImageView.ScaleType.FIT_CENTER : ImageView.ScaleType.CENTER_CROP);
                sideMediaArt.setImageBitmap(radio ? m.logo : m.art);
            } else {
                // icona della sorgente piccola al centro, come nel pannello Media
                int pad = dp(46);
                sideMediaArt.setPadding(pad, pad, pad, pad);
                sideMediaArt.setScaleType(ImageView.ScaleType.FIT_CENTER);
                sideMediaArt.setColorFilter(t.sub, android.graphics.PorterDuff.Mode.SRC_IN);
                sideMediaArt.setImageResource(idleNP ? R.drawable.ic_music : sourceIcon(m.source));
            }
        }
        // Niente in riproduzione (es. Online all'avvio): barra pulita, nessuna scritta "Online · Amazon Music".
        if (idleNP || m.title.isEmpty()) {
            miniTitle.setText("");
            miniSub.setText("");
        } else {
            miniTitle.setText(m.title);
            miniSub.setText(sourceLabel(m.source) + (m.subtitle.isEmpty() ? "" : " · " + m.subtitle));
        }
        boolean realArt = (radio && m.logo != null) || (!radio && m.art != null);
        if (realArt) {
            miniArt.clearColorFilter();
            miniArt.setImageBitmap(radio ? m.logo : m.art);
        } else {
            miniArt.setColorFilter(t.sub, android.graphics.PorterDuff.Mode.SRC_IN);
            miniArt.setImageResource(sourceIcon(m.source));
        }
        // Mostra il riquadro icona solo se c'è una copertina vera; altrimenti via (niente "scatola vuota" con l'onda).
        if (miniArtBox != null) miniArtBox.setVisibility(realArt ? VISIBLE : GONE);

        if (libShowing) {
            android.media.MediaMetadata md = musicCtl.getMetadata();
            android.media.session.PlaybackState ps = musicCtl.getPlaybackState();
            boolean playing = ps != null && ps.getState() == android.media.session.PlaybackState.STATE_PLAYING;
            String tt = md != null ? md.getString(android.media.MediaMetadata.METADATA_KEY_TITLE) : null;
            String ar = md != null ? md.getString(android.media.MediaMetadata.METADATA_KEY_ARTIST) : null;
            if (tt == null || tt.isEmpty()) tt = "Library";
            if (ar == null) ar = "";
            android.graphics.Bitmap art = null;
            if (md != null) {
                art = md.getBitmap(android.media.MediaMetadata.METADATA_KEY_ALBUM_ART);
                if (art == null) art = md.getBitmap(android.media.MediaMetadata.METADATA_KEY_ART);
                if (art == null && md.getDescription() != null) art = md.getDescription().getIconBitmap();
            }
            String subLine = ar.isEmpty() ? "Library" : "Library \u00b7 " + ar;
            int picon = playing ? R.drawable.ic_pause : R.drawable.ic_play;
            mTitle.setText(tt);
            mSub.setText(ar); mSub.setVisibility(ar.isEmpty() ? GONE : VISIBLE);
            if (mMeta != null) mMeta.setText("");   // 1.0.5: niente scritta "NAVIDROME"
            playIcon.setImageResource(picon);
            miniPlayIcon.setImageResource(picon);
            miniTitle.setText(tt);
            miniSub.setText(subLine);
            setArt(artIcon, art);
            setArt(miniArt, art);
            if (miniArtBox != null) miniArtBox.setVisibility(art != null ? VISIBLE : GONE);
            if (sideMediaTitle != null) {
                sideMediaTitle.setText(tt);
                sideMediaSub.setText(subLine);
                sideMediaPlay.setImageResource(picon);
                setArt(sideMediaArt, art);
            }
        }

        // CarPlay / Android Auto: la scheda compare solo con il telefono collegato
        boolean phone = m.deviceType != 0;
        if (phone != navWithPhone) buildNavWith(getContext(), phone);
        if (topMode == 0) tabPhone.setVisibility(phone ? VISIBLE : GONE);
        if (projBtn != null) {
            projBtn.setVisibility(phone ? VISIBLE : GONE);
            projBtn.setContentDescription(m.deviceType == MediaClient.DEV_AAUTO ? "Android Auto" : "CarPlay");
            if (phone && m.deviceType != projIconType) setProjectionIcon(m.deviceType);
        }
        if (topMode == 0) tabPhone.setText(m.deviceType == MediaClient.DEV_AAUTO ? "Android Auto" : "CarPlay");
        if ((!phone || topMode != 0) && tab == TAB_PHONE) selectTab(TAB_MEDIA, false);
        if (phone) {
            phoneTitle.setText(m.deviceName.isEmpty() ? L.s(R.string.phone_connected) : m.deviceName);
            phoneSub.setText(L.f(R.string.projection_ready, m.deviceType == MediaClient.DEV_AAUTO ? "Android Auto" : "CarPlay"));
        }
        boolean tbt = phone && m.tbtActive;
        phoneNav.setVisibility(tbt ? VISIBLE : GONE);
        if (tbt) {
            phoneNavDist.setText(m.tbtDistance.isEmpty() ? L.s(R.string.next_maneuver) : m.tbtDistance);
            phoneNavRoad.setText(m.tbtRoad.isEmpty() ? L.s(R.string.nav_phone) : m.tbtRoad);
        }
        if (m.playing) directAudio = false;   // una sorgente dell'auto che suona riprende il pannello
        applyDirectToPanel();
    }

    // ---- 1.0.4 (punto F): animazione di ricarica -------------------------------------------------

    private String animLog = "", animColor = "";
    private int animGen = -1;
    private long animEnsureAt;
    private boolean animHave;

    /** Schermo spento o launcher in secondo piano: animazione ferma e decoder rilasciati. */
    public void pauseChargeAnim() {
        if (chargeAnim != null) chargeAnim.pause();
    }

    private void updateChargeAnim(VehicleClient.State s) {
        if (chargeAnim == null) return;
        String color = Prefs.CAR_COLORS[prefs.carColorIndex()];
        boolean plugged = VehicleClient.cablePlugged(s), done = VehicleClient.chargeDone(s);
        // 1.0.5: READY vero (getEngineState = 1). L'accensione 2 è solo "quadro acceso": non ferma niente.
        // Si ferma con READY confermato, in movimento o con una marcia letta diversa da P; READY sconosciuto non blocca.
        boolean ready = s.ready == 1, moving = !Float.isNaN(s.speedKmh) && Math.abs(s.speedKmh) >= 1f;
        boolean notP = s.gearRaw >= 1 && s.gearRaw <= 4 && s.gearRaw != VehicleClient.GEAR_P;
        // il controllo dei file si rifà solo quando il pacchetto o il colore cambiano (niente disco a ogni lettura)
        if (animGen != com.mg4.launcher.svc.ChargePack.generation || !color.equals(animColor)) {
            animGen = com.mg4.launcher.svc.ChargePack.generation;
            animColor = color;
            animHave = com.mg4.launcher.svc.ChargePack.complete(getContext(), color);
        }
        boolean have = animHave;
        String why = !prefs.chargeAnim() ? "spenta nelle impostazioni" : ready ? "in READY: ferma" : moving ? "in movimento: ferma"
                : notP ? "marcia " + s.gearRaw + " (non P): ferma"
                : !have ? "pacchetto non disponibile" : "";
        // al massimo una volta al minuto (ensure controlla poi il limite di 12 ore tra due download)
        long nowMs = SystemClock.uptimeMillis();
        if (!have && plugged && prefs.chargeAnim() && nowMs - animEnsureAt > 60_000) {
            animEnsureAt = nowMs;
            com.mg4.launcher.svc.ChargePack.ensure(getContext(), color, false);
        }
        Context c = getContext();
        chargeAnim.update((day, phase) -> com.mg4.launcher.svc.ChargePack.clip(c, color, day, phase), t.day, plugged, done, why);
        String txt = (prefs.chargeAnim() ? "attiva" : "spenta") + " · pacchetto " + color + " "
                + (have ? "presente" : com.mg4.launcher.svc.ChargePack.busy() ? "in download" : "assente") + " · "
                + ChargeAnimView.phaseTxt + " · cavo " + (plugged ? "inserito" : "non inserito") + (done ? " · carica finita" : "")
                + " · stato ricarica " + s.chargingStatus + " · presa " + s.plugProp + " · accensione " + s.ignition
                + " · ready " + (s.ready == Integer.MIN_VALUE ? "? (getEngineState non leggibile)" : s.ready + " (getEngineState)")
                + " · marcia " + (s.gearRaw == Integer.MIN_VALUE ? "?" : String.valueOf(s.gearRaw));
        if (!txt.equals(animLog)) {
            animLog = txt;
            com.mg4.launcher.svc.Diag.put("ricarica.animazione", txt);
        }
    }

    /** Schermo riacceso: se il cavo è già inserito l'animazione parte dal loop. */
    public void onScreenOn() {
        if (chargeAnim != null) chargeAnim.markFresh();
    }

    /** Prova dalla modalità tecnica: pacchetto installato, altrimenti zip dalla chiavetta USB. */
    public void testChargeAnim(java.io.File dir, String slug, Runnable done) {
        if (chargeAnim == null) return;
        chargeAnim.playTest((day, phase) -> com.mg4.launcher.svc.ChargePack.clipIn(dir, slug, day, phase), t.day, done);
    }

    private int projIconType = -1;

    /**
     * 1.0.4 (punto E5): nella barra l'icona ORIGINALE dell'app installata sull'auto (Android Auto: com.allgo.app.androidauto,
     * CarPlay: com.allgo.carplay.service), letta dal PackageManager. Nell'APK non c'è nessun logo di Google o Apple:
     * se l'app non ha un'icona si usa l'icona generica del launcher.
     */
    private void setProjectionIcon(int deviceType) {
        projIconType = deviceType;
        ImageView iv = (ImageView) projBtn.getChildAt(0);
        String pkg = deviceType == MediaClient.DEV_AAUTO ? "com.allgo.app.androidauto" : "com.allgo.carplay.service";
        android.graphics.drawable.Drawable d = null;
        try {
            d = getContext().getPackageManager().getApplicationIcon(pkg);
        } catch (Exception ignored) {
        }
        if (d != null) {
            iv.clearColorFilter();
            iv.setImageDrawable(d);
        } else {
            iv.setImageResource(R.drawable.ic_projection);
            iv.setColorFilter(t.text, android.graphics.PorterDuff.Mode.SRC_IN);
        }
        com.mg4.launcher.svc.Diag.put("home.iconaProiezione", (deviceType == MediaClient.DEV_AAUTO ? "Android Auto" : "CarPlay")
                + " · " + (d != null ? "icona originale di " + pkg : "icona generica (" + pkg + " senza icona)"));
    }

    private static String time(long ms) {
        long s = ms / 1000;
        return (s / 60) + ":" + String.format(L.locale(), "%02d", s % 60);
    }

    // ---- CarPlay / Android Auto --------------------------------------------------------------

    private View buildPhonePanel(Context c) {
        LinearLayout col = Ui.column(c);
        col.setGravity(Gravity.CENTER);
        col.setPadding(dp(40), dp(40), dp(40), dp(40));
        col.addView(Ui.icon(c, R.drawable.ic_smartphone, t.sub, 84));
        phoneTitle = Ui.text(c, L.s(R.string.phone_connected), 30, t.text, Ui.MEDIUM);
        phoneTitle.setGravity(Gravity.CENTER);
        col.addView(phoneTitle, Ui.margins(new LayoutParams(-2, -2), 0, dp(18), 0, 0));
        phoneSub = Ui.text(c, "", 20, t.sub, Ui.REGULAR);
        phoneSub.setGravity(Gravity.CENTER);
        col.addView(phoneSub, Ui.margins(new LayoutParams(-2, -2), 0, dp(12), 0, 0));
        // 1.0.0 (issue #17): pulsante molto più grande ("Tocca per aprire") e tutta la scheda toccabile, per la guida
        TextView open = Ui.text(c, L.s(R.string.tap_to_open), ts(26), t.onAccent, Ui.MEDIUM);
        open.setGravity(Gravity.CENTER);
        open.setPadding(tp(56), 0, tp(56), 0);
        open.setMinWidth(dp(420));
        open.setBackground(Ui.pressable(c, t.accent, 46 * Ui.K, t));
        open.setClickable(true);
        open.setOnClickListener(v -> media.openProjection());
        col.addView(open, Ui.margins(new LayoutParams(-2, tp(92)), 0, dp(26), 0, 0));

        // navigazione di CarPlay / Android Auto in corso: prossima manovra
        phoneNav = Ui.row(c);
        phoneNav.setGravity(Gravity.CENTER_VERTICAL);
        phoneNav.setBackground(Ui.pressable(c, t.chip, 18, t));
        phoneNav.setPadding(dp(22), dp(14), dp(26), dp(14));
        phoneNav.addView(Ui.icon(c, R.drawable.ic_turn, t.text, 40));
        LinearLayout nt = Ui.column(c);
        phoneNavDist = Ui.oneLine(Ui.text(c, "", 28, t.text, Ui.MEDIUM));
        phoneNavRoad = Ui.oneLine(Ui.text(c, "", 18, t.sub, Ui.REGULAR));
        nt.addView(phoneNavDist);
        nt.addView(phoneNavRoad, Ui.margins(new LayoutParams(-2, -2), 0, dp(4), 0, 0));
        phoneNav.addView(nt, Ui.margins(new LayoutParams(-2, -2), dp(16), 0, 0, 0));
        phoneNav.setClickable(true);
        phoneNav.setOnClickListener(v -> {
            media.openProjection();
            media.openRemoteNavigation();
        });
        phoneNav.setVisibility(GONE);
        col.addView(phoneNav, Ui.margins(new LayoutParams(-2, -2), 0, dp(22), 0, 0));

        FrameLayout f = new FrameLayout(c);
        f.addView(col, new FrameLayout.LayoutParams(-1, -1));
        f.addView(shortcutHint(c, L.s(R.string.phone_shortcut_hint)), hintLp());
        // tutta la scheda apre CarPlay / Android Auto (la riga della navigazione resta col suo comando)
        f.setClickable(true);
        f.setForeground(new android.graphics.drawable.RippleDrawable(
                android.content.res.ColorStateList.valueOf(t.day ? 0x22000000 : 0x33FFFFFF), null,
                Ui.round(0xFFFFFFFF, dp(24))));
        f.setContentDescription(L.s(R.string.tap_to_open));
        f.setOnClickListener(v -> media.openProjection());
        return f;
    }

    // =========================================================================================
    // Barra in basso
    // =========================================================================================

    // misure della barra grande (px, densità 1 sull'auto): barra 150, pulsanti 112, frecce 92, icone 46
    private static final int BIG_BAR = 150, BIG_BTN = 112, BIG_ARROW = 92, BIG_ICON = 46, BIG_SHORTCUT = 96;

    /** Misura di un elemento della barra: normale (cresce con Dimensione comandi) o grande (fissa). */
    private int bs(float normal, float bigPx) {
        return big ? dp(bigPx) : tp(normal);
    }

    private float bt(float normalSp, float bigSp) {
        return big ? bigSp : ts(normalSp);
    }

    /** Pulsante-icona della barra (le misure sono già finali). */
    private FrameLayout barIcon(Context c, int res, int iconColor, int bg, int size, int icon, float radiusDp, String desc, View.OnClickListener l) {
        FrameLayout f = new FrameLayout(c);
        f.setBackground(Ui.pressable(c, bg, radiusDp, t));
        f.setContentDescription(desc);
        ImageView iv = new ImageView(c);
        iv.setImageResource(res);
        iv.setColorFilter(iconColor, android.graphics.PorterDuff.Mode.SRC_IN);
        iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
        f.addView(iv, new FrameLayout.LayoutParams(icon, icon, Gravity.CENTER));
        f.setLayoutParams(new LayoutParams(size, size));
        f.setClickable(true);
        final View.OnClickListener bl = l;
        f.setOnClickListener(bl == null ? null : v -> { Sfx.click(); bl.onClick(v); });
        return f;
    }

    private View buildBottomBar(Context c) {
        LinearLayout bar = Ui.row(c);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setBackground(bgMap ? null : Ui.round(t.panel, dp(24)));   // 1.0.5: trasparente con mappa a sfondo
        bar.setPadding(dp(14), 0, dp(14), 0);
        int btn = bs(76, BIG_BTN), arrow = bs(68, BIG_ARROW), arrowIcon = bs(30, BIG_ICON - 8), icon = bs(32, BIG_ICON);
        float rad = big ? 24 : 20 * Ui.K;

        // temperatura: pulsanti grandi, facili da prendere durante la guida
        LinearLayout tempBox = Ui.row(c);
        tempBox.setGravity(Gravity.CENTER_VERTICAL);
        tempBox.setBackground(Ui.round(t.chip, dp(big ? 24 : 20)));
        tempBox.addView(barIcon(c, R.drawable.ic_chev_left, t.text, 0, arrow, arrowIcon, rad, L.s(R.string.temp_down), v -> changeTemp(-1)));
        tempTv = Ui.text(c, "—", bt(40, 54), t.text, Ui.REGULAR);
        tempTv.setGravity(Gravity.CENTER);
        // 1.0.5: toccare il NUMERO della temperatura apre i comandi clima (così non serve un pulsante dedicato).
        tempTv.setClickable(true);
        tempTv.setBackground(Ui.pressable(c, 0, 16, t));
        tempTv.setOnClickListener(v -> {
            Sfx.play(Sfx.S.OPEN);
            // 1.0.5: con i gruppi il numero apre il pannello clima del launcher (A/C, AUTO, ricircolo, sedili, volante),
            // così non serve il pulsante clima dedicato sulla barra. Senza gruppi apre l'app clima di sistema.
            if (grouped) { openGroup(CLIMA); return; }
            if (host.canLaunch("com.saicmotor.hmi.hvac", "com.saicmotor.hmi.hvac.HvacActivity"))
                host.launch("com.saicmotor.hmi.hvac", "com.saicmotor.hmi.hvac.HvacActivity");
            else if (com.mg4.launcher.svc.SysHvacPanel.supported(getContext()))
                com.mg4.launcher.svc.SysHvacPanel.open(getContext());
        });
        tempBox.addView(tempTv, new LayoutParams(bs(112, 136), -2));
        tempBox.addView(barIcon(c, R.drawable.ic_chev_right, t.text, 0, arrow, arrowIcon, rad, L.s(R.string.temp_up), v -> changeTemp(1)));
        tempBoxView = tempBox;
        bar.addView(tempBox, new LayoutParams(-2, btn));

        // ventola: ‹ livello ›, tocca l'icona = app Clima, tieni premuto = accendi/spegni il clima
        LinearLayout fanGroup = Ui.row(c);
        fanGroup.setGravity(Gravity.CENTER_VERTICAL);
        fanGroup.setBackground(Ui.round(t.chip, dp(big ? 24 : 20)));
        fanGroup.addView(barIcon(c, R.drawable.ic_chev_left, t.text, 0, arrow, arrowIcon, rad, L.s(R.string.fan_down), v -> changeFan(-1)));
        LinearLayout fanBox = Ui.row(c);
        fanBox.setGravity(Gravity.CENTER);
        ImageView fanIc = Ui.icon(c, R.drawable.clima_ventola, t.accent, 30);
        fanBox.addView(fanIc, new LayoutParams(bs(30, 40), bs(30, 40)));
        fanTv = Ui.text(c, "—", bt(34, 46), t.text, Ui.REGULAR);
        fanTv.setGravity(Gravity.CENTER);
        fanBox.addView(fanTv, Ui.margins(new LayoutParams(-2, -2), dp(10), 0, 0, 0));
        fanBox.setMinimumWidth(bs(118, 150));
        fanBox.setClickable(true);
        fanBox.setContentDescription(L.s(R.string.climate));
        fanBox.setBackground(Ui.pressable(c, 0, 16, t));
        // Tocco sulla ventola = accendi/spegni il clima (niente menu di sistema). Tieni premuto = apri l'app Clima.
        boolean hvacApp = host.canLaunch("com.saicmotor.hmi.hvac", "com.saicmotor.hmi.hvac.HvacActivity");
        boolean sysPanel = !hvacApp && com.mg4.launcher.svc.SysHvacPanel.supported(c);
        com.mg4.launcher.svc.Diag.put("clima.tastoApre", "tocco: accendi/spegni clima · tieni premuto: "
                + (hvacApp ? "app Clima" : sysPanel ? "pannello clima di sistema" : "niente"));
        fanBox.setOnClickListener(v -> { Sfx.click(); vehicle.setHvacPower(vehicle.last().hvacPower != 1); host.guardClimateMenu(); });
        if (hvacApp) fanBox.setOnLongClickListener(v -> { Sfx.play(Sfx.S.OPEN); host.launch("com.saicmotor.hmi.hvac", "com.saicmotor.hmi.hvac.HvacActivity"); return true; });
        else if (sysPanel) fanBox.setOnLongClickListener(v -> { Sfx.play(Sfx.S.OPEN); com.mg4.launcher.svc.SysHvacPanel.open(getContext()); return true; });
        fanGroup.addView(fanBox, new LayoutParams(-2, arrow));
        fanGroup.addView(barIcon(c, R.drawable.ic_chev_right, t.text, 0, arrow, arrowIcon, rad, L.s(R.string.fan_up), v -> changeFan(1)));
        bar.addView(fanGroup, Ui.margins(new LayoutParams(-2, btn), dp(10), 0, 0, 0));

        // A/C, AUTO e ricircolo (lo sbrinamento ha il tasto fisico); riscaldamento: sedile sinistro, volante, sedile destro
        // 1.0.0 (punto 10): icone ufficiali MG4 Clima 1.4.0, colore+sfondo secondo lo stato (non solo il testo)
        // Dopo ogni comando clima: sorveglia e, se il menu clima di sistema compare da solo, torna al launcher.
        acBtn = climaBtn(c, R.drawable.clima_ac, bs(44, 64), L.s(R.string.ac_desc), v -> { vehicle.toggleAc(); host.guardClimateMenu(); });
        autoBtn = climaBtn(c, R.drawable.clima_auto, bs(44, 64), L.s(R.string.auto_desc), v -> { vehicle.toggleAuto(); host.guardClimateMenu(); });
        recircBtn = climaBtn(c, R.drawable.clima_ricircolo_interno, bs(32, BIG_ICON), L.s(R.string.recirc_desc), v -> { vehicle.toggleRecirc(); host.guardClimateMenu(); });
        recircBtn.setVisibility(GONE);   // compare quando l'auto dice di supportarlo
        seatLeftBtn = heatButton(c, R.drawable.clima_sedile_riscaldato, false, L.s(R.string.seat_left), v -> { vehicle.pressSeatLeft(); host.guardClimateMenu(); });
        wheelBtn = climaBtn(c, R.drawable.clima_volante_riscaldato, bs(32, BIG_ICON), L.s(R.string.wheel_heat), v -> { vehicle.toggleWheelHeat(); host.guardClimateMenu(); });
        seatRightBtn = heatButton(c, R.drawable.clima_sedile_riscaldato, true, L.s(R.string.seat_right), v -> { vehicle.pressSeatRight(); host.guardClimateMenu(); });
        grouped = prefs.groupedButtons();
        if (grouped) {
            // 1.0.5: il pulsante clima dedicato non è più sulla barra — il clima si apre toccando il numero dei gradi.
            // climaGroup resta creato (fuori dalla barra) solo per tenere aggiornati i suoi indicatori di stato.
            climaGroup = groupButton(c, true);
            climaGroup.setVisibility(GONE);
            // il comfort (sedili/volante) scorre a sinistra per riempire lo spazio lasciato libero
            comfortGroup = groupButton(c, false);
            comfortGroup.setVisibility(GONE);   // compare quando l'auto dice di avere almeno un comando
            bar.addView(comfortGroup, Ui.margins(new LayoutParams(groupWidth(), btn), dp(10), 0, 0, 0));
        } else {
            bar.addView(acBtn, Ui.margins(new LayoutParams(btn, btn), dp(10), 0, 0, 0));
            bar.addView(autoBtn, Ui.margins(new LayoutParams(btn, btn), dp(8), 0, 0, 0));
            bar.addView(recircBtn, Ui.margins(new LayoutParams(btn, btn), dp(8), 0, 0, 0));
            // in un gruppo unico, così con la guida a destra il sedile sinistro resta a sinistra
            LinearLayout heat = Ui.row(c);
            heat.addView(seatLeftBtn, new LayoutParams(btn, btn));
            heat.addView(wheelBtn, Ui.margins(new LayoutParams(btn, btn), dp(8), 0, 0, 0));
            heat.addView(seatRightBtn, Ui.margins(new LayoutParams(btn, btn), dp(8), 0, 0, 0));
            bar.addView(heat, Ui.margins(new LayoutParams(-2, -2), dp(8), 0, 0, 0));
        }
        // guida (0.9.5): LKA, OPD, assistente e pedale in un gruppo; nascosto se l'auto non ha nessuno dei comandi
        guidaGroup = guidaButton(c);
        guidaGroup.setVisibility(GONE);   // Calm Launcher: non piu' sulla barra, sostituito dal tasto CarPlay
        bar.addView(new View(c), new LayoutParams(dp(8), 1));

        // mini-player compatto (unico elemento elastico). Con i comandi molto grandi o la barra grande lascia il posto ai
        // pulsanti: la musica resta nel pannello Media.
        // con i gruppi c'è spazio anche con la barra grande
        boolean showMini = grouped ? Ui.K < 1.5f : !big && Ui.K < 1.25f;
        if (showMini) bar.addView(Ui.divider(c, t.track, big ? 72 : 48));
        LinearLayout mini = Ui.row(c);
        mini.setGravity(Gravity.CENTER_VERTICAL);
        mini.setPadding(dp(6), 0, dp(4), 0);
        miniArt = Ui.icon(c, R.drawable.ic_radio, t.sub, 26);
        FrameLayout artBox = new FrameLayout(c);
        miniArtBox = artBox;
        artBox.setBackground(Ui.round(t.chip, big ? dp(16) : tp(12)));
        artBox.addView(miniArt, new FrameLayout.LayoutParams(bs(26, 40), bs(26, 40), Gravity.CENTER));
        // 1.0.4: in "Molto grande" il riquadro dell'icona lascia il posto al testo (prima "93.8…" troncato)
        boolean tightMini = !big && Ui.K >= 1.25f;
        if (!tightMini) mini.addView(artBox, new LayoutParams(bs(48, 76), bs(48, 76)));
        LinearLayout mt = Ui.column(c);
        miniTitle = Ui.oneLine(Ui.text(c, "", bt(17, 22), t.text, Ui.MEDIUM));
        miniSub = Ui.oneLine(Ui.text(c, "", bt(14, 18), t.sub, Ui.REGULAR));
        mt.addView(miniTitle);
        mt.addView(miniSub, Ui.margins(new LayoutParams(-2, -2), 0, dp(2), 0, 0));
        mini.addView(mt, Ui.margins(Ui.lpWeight(0, -2, 1), dp(tightMini ? 4 : 12), 0, dp(4), 0));
        mini.setClickable(true);
        mini.setOnClickListener(v -> selectTab(TAB_MEDIA, true));
        FrameLayout mp = Ui.iconButton(c, t, R.drawable.ic_pause, t.text, 0, big ? 76 : 52, big ? 36 : 26, 26, L.s(R.string.play_pause), v -> musicTogglePlay());
        miniPlayIcon = (ImageView) mp.getChildAt(0);
        mini.addView(mp);
        mini.addView(Ui.iconButton(c, t, R.drawable.ic_next, t.text, 0, big ? 76 : 52, big ? 34 : 24, 26, L.s(R.string.next), v -> musicSkip(true)));
        // 1.0.3 (punto 7): al posto del mini-player si possono avere i preferiti del telefono o scorciatoie alle app
        String tileMode = prefs.tileMode();
        if (showMini && !Prefs.TILE_MEDIA.equals(tileMode)) {
            tileBox = Ui.row(c);
            tileBox.setGravity(Gravity.CENTER_VERTICAL);
            tileBox.setPadding(dp(6), 0, dp(4), 0);
            tileIsPhone = Prefs.TILE_PHONE.equals(tileMode);
            fillTile();
            android.widget.HorizontalScrollView hs = new android.widget.HorizontalScrollView(c);
            hs.setHorizontalScrollBarEnabled(false);
            hs.setFillViewport(true);
            hs.addView(tileBox, new FrameLayout.LayoutParams(-2, -1));
            bar.addView(hs, Ui.lpWeight(0, -1, 1));
            if (tileIsPhone) com.mg4.launcher.svc.PhoneClient.get(c).start(phoneListener);
        } else if (showMini) bar.addView(mini, Ui.lpWeight(0, -1, 1));
        else bar.addView(Ui.spacer(c));

        bar.addView(Ui.divider(c, t.track, big ? 72 : 48));

        // fendinebbia (sulla MG4 si accendono solo dallo schermo); il retronebbia si può nascondere se l'auto ha il tasto
        int fog = bs(68, BIG_BTN);
        frontFogBtn = toggleIcon(c, R.drawable.ic_fog_front, L.s(R.string.fog_front), v -> vehicle.toggleFrontFog());
        frontFogBtn.setVisibility(GONE);
        bar.addView(frontFogBtn, Ui.margins(new LayoutParams(fog, fog), 0, 0, dp(8), 0));
        rearFogBtn = toggleIcon(c, R.drawable.ic_fog_rear, L.s(R.string.fog_rear), v -> vehicle.toggleRearFog());
        boolean rearFog = prefs.showRearFog();
        if (!rearFog) rearFogBtn.setVisibility(GONE);
        bar.addView(rearFogBtn, new LayoutParams(fog, fog));

        bar.addView(Ui.divider(c, t.track, big ? 72 : 48));

        // scorciatoie; con la barra grande restano telefono e 360° (Radio è nel pannello Media, le Impostazioni tra le app)
        // 0.9.6: CarPlay / Android Auto nella barra, solo con il telefono collegato
        int pj = bs(64, BIG_SHORTCUT);
        projBtn = barIcon(c, R.drawable.ic_projection, t.text, 0, pj, bs(44, BIG_ICON + 16), big ? 22 : 18 * Ui.K, "CarPlay / Android Auto",
                v -> media.openProjection());
        projBtn.setLayoutParams(Ui.margins(Ui.lp(pj, pj), dp(6), 0, 0, 0));
        projBtn.setVisibility(GONE);
        bar.addView(projBtn);
        bar.addView(shortcut(c, R.drawable.ic_phone, L.s(R.string.app_phone), "com.saicmotor.hmi.btcall", "com.saicmotor.hmi.btcall.BtCallActivity"));
        if (!big) bar.addView(shortcut(c, R.drawable.ic_radio, L.s(R.string.src_radio), "com.saicmotor.hmi.radio", "com.saicmotor.hmi.radio.app.RadioHomeActivity"));
        // 1.0.0: il tasto 360 apre la 360 originale, MG4 360, un'altra app scelta, oppure è nascosto
        Cam360.Target cam = Cam360.resolve(c, prefs);
        if (cam.kind != Cam360.HIDDEN)
            // 1.0.2 (issue #23): scritta "360°" grande al posto della videocamera (non si confonde più con Video USB)
            bar.addView(shortcut(c, 0, cam.label.isEmpty() ? L.s(R.string.app_camera) : cam.label, cam.pkg, cam.cls));
        // 1.0.5: "Invia clip" dashcam, accanto al 360, solo se l'app 360 (com.drivehub.kamera) è installata
        if (com.mg4.launcher.svc.DashcamClient.camInstalled(c)) {
            int ds = bs(64, BIG_SHORTCUT);
            View send = barIcon(c, R.drawable.ic_cloud, t.text, 0, ds, bs(40, BIG_ICON + 12), big ? 22 : 18 * Ui.K, "Send dashcam clip",
                    v -> {
                        Sfx.click();
                        com.mg4.launcher.svc.DashcamClient dc = com.mg4.launcher.svc.DashcamClient.get(c);
                        if (!dc.ready()) {
                            android.widget.Toast.makeText(c, "No dashcam USB detected", android.widget.Toast.LENGTH_SHORT).show();
                            return;
                        }
                        dc.sendClipNow();
                        android.widget.Toast.makeText(c, "Saving & uploading clip…", android.widget.Toast.LENGTH_SHORT).show();
                    });
            send.setLayoutParams(Ui.margins(Ui.lp(ds, ds), dp(6), 0, 0, 0));
            bar.addView(send);
        }
        if (!big) bar.addView(shortcut(c, R.drawable.ic_gear, L.s(R.string.app_settings), "com.saicmotor.hmi.systemsettings", "com.saicmotor.hmi.systemsettings.SettingsActivity"));
        // 1.0.5: Spegni la vettura (opzione, predefinito spento): stessa conferma delle impostazioni
        if (prefs.powerButton()) {
            int ps = bs(64, BIG_SHORTCUT);
            View pw = barIcon(c, R.drawable.ic_power, t.text, 0, ps, bs(30, BIG_ICON - 2), big ? 22 : 18 * Ui.K, L.s(R.string.power_off),
                    v -> PowerOff.ask(host.overlay(), t, vehicle));
            pw.setLayoutParams(Ui.margins(Ui.lp(ps, ps), dp(6), 0, 0, 0));
            bar.addView(pw);
        }
        // le app si aprono scorrendo la home verso sinistra: niente pulsante dedicato
        if (rhd) mirrorRow(bar);
        barView = bar;
        return bar;
    }

    /**
     * Guida a destra: ordine degli elementi invertito (la temperatura finisce all'estremo destro, vicino al
     * guidatore), mentre dentro ogni elemento tutto resta da sinistra a destra (frecce ‹ › comprese).
     */
    private static void mirrorRow(LinearLayout row) {
        row.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        for (int i = 0; i < row.getChildCount(); i++) {
            View v = row.getChildAt(i);
            v.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
            if (v.getLayoutParams() instanceof MarginLayoutParams) {
                MarginLayoutParams lp = (MarginLayoutParams) v.getLayoutParams();
                lp.setMarginStart(lp.leftMargin);
                lp.setMarginEnd(lp.rightMargin);
                v.setLayoutParams(lp);
            }
        }
    }

    /**
     * Blocco TPMS: "2,5 · 2,5 bar" (sinistra · destra) sotto le ruote. 1.0.2 (issue #23): niente scritta
     * Anteriori/Posteriori (si capisce dal disegno), numeri più grandi e leggibili; desc resta per l'accessibilità.
     */
    private LinearLayout tpmsBlock(Context c, String desc) {
        LinearLayout b = Ui.column(c);
        b.setGravity(Gravity.CENTER_HORIZONTAL);
        b.setContentDescription(desc);
        TextView v = Ui.oneLine(Ui.text(c, "— · — bar", 27, t.text, Ui.MEDIUM));
        v.setGravity(Gravity.CENTER);
        b.addView(v);
        return b;
    }

    private void showTpms(float[] bar, int distUnit) {
        boolean any = false;
        for (float f : bar) if (!Float.isNaN(f)) any = true;
        // spazio sempre riservato: senza dato la riga è invisibile ma occupa la stessa altezza
        tpmsRow.setVisibility(!prefs.showTpms() || !carShown ? GONE : any ? VISIBLE : INVISIBLE);
        if (!any) return;
        String unit = tyreUnit(prefs.tyreUnit(), distUnit);
        setTpms(tpmsFront, bar[0], bar[1], unit);
        setTpms(tpmsRear, bar[2], bar[3], unit);
    }

    /** Unità effettiva: scelta nelle impostazioni, oppure "Automatica" = psi se il quadro è in miglia, altrimenti bar. */
    static String tyreUnit(String pref, int distUnit) {
        if (!Prefs.TYRE_AUTO.equals(pref)) return pref;
        return distUnit == 1 ? Prefs.TYRE_PSI : Prefs.TYRE_BAR;
    }

    /** Pressione in bar convertita nell'unità scelta (bar con un decimale, kPa e psi interi). */
    static String tyreValue(float bar, String unit) {
        if (Float.isNaN(bar)) return "—";
        if (Prefs.TYRE_KPA.equals(unit)) return String.valueOf(Math.round(bar * 100f));
        if (Prefs.TYRE_PSI.equals(unit)) return String.valueOf(Math.round(bar * 14.5038f));
        return String.format(L.locale(), "%.1f", bar);
    }

    static String tyreUnitLabel(String unit) {
        return Prefs.TYRE_KPA.equals(unit) ? "kPa" : Prefs.TYRE_PSI.equals(unit) ? "psi" : "bar";
    }

    private void setTpms(LinearLayout block, float left, float right, String unit) {
        TextView v = (TextView) block.getChildAt(0);
        v.setText(tyreValue(left, unit) + " · " + tyreValue(right, unit) + " " + tyreUnitLabel(unit));
        // pressione bassa (sotto 2,0 bar): in ambra
        boolean low = (!Float.isNaN(left) && left < 2.0f) || (!Float.isNaN(right) && right < 2.0f);
        v.setTextColor(low ? 0xFFFFB020 : t.text);
    }

    /** Pulsante sedile riscaldato: icona (specchiata per il lato destro) + tre tacche per il livello. */
    private FrameLayout heatButton(Context c, int icon, boolean mirror, String desc, View.OnClickListener l) {
        FrameLayout f = new FrameLayout(c);
        f.setContentDescription(desc);
        f.setClickable(true);
        f.setOnClickListener(l);
        ImageView iv = Ui.icon(c, icon, t.text, 32);
        if (mirror) iv.setScaleX(-1f);
        f.addView(iv, new FrameLayout.LayoutParams(bs(32, BIG_ICON), bs(32, BIG_ICON), Gravity.CENTER_HORIZONTAL | Gravity.TOP));
        ((FrameLayout.LayoutParams) iv.getLayoutParams()).topMargin = bs(14, 20);
        LinearLayout dots = Ui.row(c);
        for (int i = 0; i < 3; i++) {
            View d = new View(c);
            d.setBackground(Ui.round(t.track, dp(3)));
            dots.addView(d, Ui.margins(new LayoutParams(bs(12, 18), bs(5, 7)), i == 0 ? 0 : bs(4, 6), 0, 0, 0));
        }
        FrameLayout.LayoutParams dl = new FrameLayout.LayoutParams(-2, -2, Gravity.CENTER_HORIZONTAL | Gravity.BOTTOM);
        dl.bottomMargin = bs(14, 20);
        f.addView(dots, dl);
        styleHeat(f, -1);
        return f;
    }

    /** Livello 0..3 (sedili riscaldati): tacche e icona colorate come "caldo" (MG4 Clima 1.4.0) se accese. */
    private void styleHeat(FrameLayout f, int level) {
        Integer prev = (Integer) f.getTag();
        if (prev != null && prev == level) return;
        f.setTag(level);
        f.setAlpha(1f);
        int state = level < 0 ? 3 : level > 0 ? 2 : 0;
        int fg = climaFg(state);
        float rad = big ? 24 : 20 * Ui.K;
        android.graphics.drawable.GradientDrawable g = new android.graphics.drawable.GradientDrawable();
        g.setColor(climaBg(state));
        g.setCornerRadius(dp(rad));
        if (state == 2) g.setStroke(dp(big ? 3 : 2), fg);
        f.setBackground(new android.graphics.drawable.RippleDrawable(
                android.content.res.ColorStateList.valueOf(t.day ? 0x22000000 : 0x33FFFFFF), g, null));
        ((ImageView) f.getChildAt(0)).setColorFilter(fg, android.graphics.PorterDuff.Mode.SRC_IN);
        LinearLayout dots = (LinearLayout) f.getChildAt(1);
        for (int i = 0; i < 3; i++) dots.getChildAt(i).setBackground(Ui.round(i < level ? fg : t.track, dp(3)));
    }

    private FrameLayout toggleIcon(Context c, int icon, String desc, View.OnClickListener l) {
        FrameLayout f = barIcon(c, icon, t.text, t.chip, bs(76, BIG_BTN), bs(32, BIG_ICON), big ? 24 : 20 * Ui.K, desc, l);
        styleToggle(f, -1);
        return f;
    }

    /** state: 1 acceso, 0 spento, -1 sconosciuto/non disponibile (attenuato). onColor = colore dell'icona da acceso. */
    private void styleToggle(View v, int state) {
        styleToggle(v, state, 0);
    }

    // ---- MG4 Clima 1.4.0 (punto 10): icone e colori ufficiali del pacchetto clima -------------

    /** Colore icona/testo per stato: 0 spento, 1 acceso (blu), 2 caldo (riscaldamenti, arancio), 3 non disponibile. */
    private int climaFg(int state) {
        boolean d = t.day;   // Calm Launcher: segue il tema del launcher, non la modalita' giorno/notte del sistema
        switch (state) {
            case 1: return d ? 0xFF0B6BCB : 0xFF4FB3FF;
            case 2: return d ? 0xFFE1621F : 0xFFFF7A3D;
            case 3: return d ? 0x66555C66 : 0x669AA5B5;
            default: return d ? 0xFF555C66 : 0xFF9AA5B5;
        }
    }

    /** Colore di sfondo per stato (vedi climaFg). */
    private int climaBg(int state) {
        boolean d = t.day;
        switch (state) {
            case 1: return d ? 0xFFDCEBFA : 0xFF13324D;
            case 2: return d ? 0xFFFFF1EA : 0xFF2E241F;
            default: return d ? 0xFFF1F3F5 : 0xFF1A202B;
        }
    }

    /** Pulsante-icona del clima (bottone della barra): sfondo e icona colorati secondo lo stato, bordo se acceso/caldo. */
    private FrameLayout climaBtn(Context c, int icon, int iconSize, String desc, View.OnClickListener l) {
        FrameLayout f = new FrameLayout(c);
        f.setContentDescription(desc);
        ImageView iv = new ImageView(c);
        iv.setImageResource(icon);
        iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
        f.addView(iv, new FrameLayout.LayoutParams(iconSize, iconSize, Gravity.CENTER));
        f.setClickable(true);
        f.setOnClickListener(v -> { Sfx.play(Sfx.S.TOGGLE_ON); l.onClick(v); });
        styleClima(f, 3);
        return f;
    }

    /** Colora un pulsante-icona del clima secondo lo stato (0 spento, 1 acceso, 2 caldo, 3 non disponibile). */
    private void styleClima(View v, int state) {
        Integer prev = (Integer) v.getTag();
        if (prev != null && prev == state) return;
        v.setTag(state);
        v.setAlpha(1f);
        float rad = big ? 24 : 20 * Ui.K;
        int bg = climaBg(state), fg = climaFg(state);
        android.graphics.drawable.GradientDrawable g = new android.graphics.drawable.GradientDrawable();
        g.setColor(bg);
        g.setCornerRadius(dp(rad));
        if (state == 1 || state == 2) g.setStroke(dp(big ? 3 : 2), fg);
        v.setBackground(new android.graphics.drawable.RippleDrawable(
                android.content.res.ColorStateList.valueOf(t.day ? 0x22000000 : 0x33FFFFFF), g, null));
        ImageView iv = v instanceof FrameLayout ? (ImageView) ((FrameLayout) v).getChildAt(0) : null;
        if (iv != null) iv.setColorFilter(fg, android.graphics.PorterDuff.Mode.SRC_IN);
    }

    private void styleToggle(View v, int state, int onColor) {
        boolean on = state == 1;
        Integer prev = (Integer) v.getTag();
        if (prev != null && prev == state) return;
        v.setTag(state);
        v.setAlpha(state < 0 ? 0.45f : 1f);
        float rad = big ? 24 : 20 * Ui.K;
        if (onColor != 0) {
            // fendinebbia: icona colorata come la spia del quadro (verde anteriori, ambra posteriori)
            v.setBackground(Ui.pressable(getContext(), t.chip, rad, t));
            ((ImageView) ((FrameLayout) v).getChildAt(0)).setColorFilter(on ? onColor : t.text);
            return;
        }
        v.setBackground(on ? Ui.round(t.text, dp(rad)) : Ui.pressable(getContext(), t.chip, rad, t));
        if (v instanceof TextView) ((TextView) v).setTextColor(on ? t.panel : t.text);
        else ((ImageView) ((FrameLayout) v).getChildAt(0)).setColorFilter(on ? t.panel : t.text);
    }

    /**
     * Scorciatoia a un'app originale. Se l'attività esatta non c'è si apre l'app principale; se manca anche quella il
     * pulsante resta attenuato e non fa nulla. icon = 0: scritta "360°" al posto dell'icona.
     */
    private View shortcut(Context c, int icon, String desc, String pkg, String cls) {
        int size = bs(64, BIG_SHORTCUT);
        View.OnClickListener l = v -> host.launch(pkg, cls);
        View f;
        if (icon == 0) {
            TextView tv = Ui.text(c, "360°", bt(22, 30), t.text, Ui.MEDIUM);
            tv.setGravity(Gravity.CENTER);
            tv.setLetterSpacing(-0.02f);
            tv.setBackground(Ui.pressable(c, 0, big ? 22 : 18 * Ui.K, t));
            tv.setContentDescription(desc);
            tv.setClickable(true);
            tv.setOnClickListener(l);
            f = tv;
        } else {
            f = barIcon(c, icon, t.text, 0, size, bs(30, BIG_ICON - 2), big ? 22 : 18 * Ui.K, desc, l);
        }
        f.setLayoutParams(Ui.margins(Ui.lp(size, size), dp(6), 0, 0, 0));
        if (!host.canLaunch(pkg, cls)) {
            f.setAlpha(0.35f);
            f.setClickable(false);
            f.setOnClickListener(null);
        }
        return f;
    }

    // =========================================================================================
    // Gruppi Clima / Comfort (0.8.2): grafica come gli esempi approvati (esempio-barra, -clima-aperto, -comfort-aperto)
    // =========================================================================================

    private static final int HEAT = 0xFFFF7A3D;
    private static final int CLIMA = 0, COMFORT = 1, GUIDA = 2, DRIVE = 3;

    // Calm Launcher: DiPlay (ricevitore CarPlay wireless)
    private static final String DIPLAY_PKG = "com.shihab.diplay";
    private static final String DIPLAY_CLS = "com.shilapi.xcertplay.DiPlayActivity";

    private boolean canOpenCarPlay() {
        return carPlayIntent() != null;
    }

    /** Avvia l'app CarPlay esattamente come toccando la sua icona (intent di avvio), trovandola per nome:
     *  cosi' non dipende dal nome-pacchetto (MG4CPlay, DiPlay...) e non apre un'activity interna che resta nera. */
    private android.content.Intent carPlayIntent() {
        android.content.pm.PackageManager pm = getContext().getPackageManager();
        android.content.Intent i = pm.getLaunchIntentForPackage(DIPLAY_PKG);   // pacchetto noto
        if (i != null) return i;
        android.content.Intent main = new android.content.Intent(android.content.Intent.ACTION_MAIN)
                .addCategory(android.content.Intent.CATEGORY_LAUNCHER);        // altrimenti per etichetta
        for (android.content.pm.ResolveInfo ri : pm.queryIntentActivities(main, 0)) {
            if (ri == null || ri.activityInfo == null) continue;
            String pkg = ri.activityInfo.packageName;
            if (pkg.equals(getContext().getPackageName())) continue;
            String tag = (pkg + " " + ri.loadLabel(pm)).toLowerCase(java.util.Locale.ROOT);
            if (tag.contains("cplay") || tag.contains("carplay") || tag.contains("diplay"))
                return pm.getLaunchIntentForPackage(pkg);
        }
        return null;
    }

    private void openCarPlay() {
        android.content.Intent i = carPlayIntent();
        if (i != null) { i.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK); getContext().startActivity(i); return; }
        media.openProjection();
    }

    private void openMusic() {
        if (music != null) music.close();
        music = new MusicBrowser();
        music.open();
    }

    /** Calm Launcher: sfoglia e riproduce la libreria di un client Subsonic (Ultrasonic/DSub) dentro il launcher,
     *  tramite l'interfaccia MediaBrowser di Android Auto. Riproduzione e controlli restano nel riquadro media. */
    // Calm Launcher: cache copertine libreria (limite di memoria) + caricamento in background
    private static final android.util.LruCache<String, android.graphics.Bitmap> ART_CACHE =
            new android.util.LruCache<String, android.graphics.Bitmap>(6 * 1024 * 1024) {
                @Override protected int sizeOf(String k, android.graphics.Bitmap v) { return v.getByteCount(); }
            };
    private static java.util.concurrent.ExecutorService ART_EXEC;
    private static synchronized java.util.concurrent.ExecutorService artExec() {
        if (ART_EXEC == null) ART_EXEC = java.util.concurrent.Executors.newFixedThreadPool(3);
        return ART_EXEC;
    }
    private static android.graphics.Bitmap decodeArt(Context c, String uri) {
        java.io.InputStream in = null;
        try {
            android.net.Uri u = android.net.Uri.parse(uri);
            String sch = u.getScheme();
            if ("http".equals(sch) || "https".equals(sch)) {
                java.net.HttpURLConnection con = (java.net.HttpURLConnection) new java.net.URL(uri).openConnection();
                con.setConnectTimeout(5000); con.setReadTimeout(5000);
                in = con.getInputStream();
            } else {
                in = c.getContentResolver().openInputStream(u);
            }
            if (in == null) return null;
            java.io.ByteArrayOutputStream bos = new java.io.ByteArrayOutputStream();
            byte[] buf = new byte[8192]; int n;
            while ((n = in.read(buf)) != -1) bos.write(buf, 0, n);
            byte[] data = bos.toByteArray();
            android.graphics.BitmapFactory.Options o = new android.graphics.BitmapFactory.Options();
            o.inJustDecodeBounds = true;
            android.graphics.BitmapFactory.decodeByteArray(data, 0, data.length, o);
            int target = 160, ss = 1;
            while (o.outWidth > 0 && o.outWidth / (ss * 2) >= target) ss *= 2;
            o.inJustDecodeBounds = false; o.inSampleSize = ss;
            return android.graphics.BitmapFactory.decodeByteArray(data, 0, data.length, o);
        } catch (Throwable e) { return null; }
        finally { try { if (in != null) in.close(); } catch (Throwable ignored) {} }
    }

    static volatile boolean forceLibResync;   // impostato dal pulsante "Re-sync" nelle impostazioni

    private final class MusicBrowser {
        private final FrameLayout catcher;
        private final LinearLayout listCol;
        private final TextView titleTv;
        private final android.widget.EditText searchBox;
        private final java.util.List<android.media.browse.MediaBrowser.MediaItem> currentItems = new java.util.ArrayList<>();
        private final java.util.List<android.media.browse.MediaBrowser.MediaItem> rootCategories = new java.util.ArrayList<>();
        private final java.util.LinkedHashMap<String, java.util.List<android.media.browse.MediaBrowser.MediaItem>> catalogue = new java.util.LinkedHashMap<>();
        private String rootId;
        private int searchToken;
        private boolean indexed, indexing, everIndexed, songsIndexed, songIndexing;
        private String pendingQuery;
        private boolean directMode;
        private Subsonic directServer;
        private java.util.List<Subsonic.Song> directResults = new java.util.ArrayList<>();
        private LinearLayout nowBar;
        private Runnable directBack;   // azione \"indietro\" per viste album/playlist
        private android.widget.ProgressBar indexBar;
        private TextView indexLabel;
        private final java.util.List<String> songAlbumIds = new java.util.ArrayList<>();
        private int songCursor;
        private final java.util.ArrayDeque<String> toExpand = new java.util.ArrayDeque<>();
        private final java.util.HashSet<String> visited = new java.util.HashSet<>();
        private final java.util.HashSet<String> songIds = new java.util.HashSet<>();
        private int inFlight, expandedCount, totChildren, totBrowsable;
        private static final int SYNC_MAX_INFLIGHT = 4;
        private static final int SYNC_CAP = 20000;
        private final java.util.ArrayDeque<String> stack = new java.util.ArrayDeque<>();
        private final java.util.HashMap<String, String> names = new java.util.HashMap<>();

        MusicBrowser() {
            Context c = getContext();
            catcher = new FrameLayout(c);
            catcher.setBackgroundColor(t.day ? 0x80000000 : 0x99000000);
            catcher.setClickable(true);
            catcher.setOnClickListener(v -> close());

            LinearLayout card = Ui.column(c);
            card.setClickable(true);
            android.graphics.drawable.GradientDrawable bg = new android.graphics.drawable.GradientDrawable();
            bg.setColor(t.panel);
            bg.setCornerRadius(dp(24));
            bg.setStroke(dp(1), t.track);
            card.setBackground(bg);
            card.setPadding(dp(28), dp(22), dp(28), dp(24));

            LinearLayout head = Ui.row(c);
            head.setGravity(Gravity.CENTER_VERTICAL);
            FrameLayout backBtn = barIcon(c, R.drawable.ic_chev_left, t.text, t.chip, dp(56), dp(30), dp(14), "Back", v -> back());
            head.addView(backBtn, new LayoutParams(dp(56), dp(56)));
            titleTv = Ui.oneLine(Ui.text(c, "Library", big ? 24 : 20, t.text, Ui.MEDIUM));
            head.addView(titleTv, Ui.margins(Ui.lpWeight(0, -2, 1), dp(16), 0, dp(16), 0));
            TextView resyncBtn = Ui.oneLine(Ui.text(c, "Re-sync", big ? 18 : 16, t.accent, Ui.MEDIUM));
            resyncBtn.setPadding(dp(16), dp(10), dp(16), dp(10));
            resyncBtn.setBackground(Ui.pressable(c, 0, dp(12), t));
            resyncBtn.setOnClickListener(v -> { Sfx.click(); doResync(); });
            head.addView(resyncBtn, Ui.margins(new LayoutParams(-2, -2), 0, 0, dp(12), 0));
            head.addView(Ui.text(c, L.s(R.string.tap_outside_close), 15, t.sub, Ui.REGULAR), new LayoutParams(-2, -2));
            card.addView(head, new LayoutParams(-1, -2));

            searchBox = new android.widget.EditText(c);
            searchBox.setHint("Search\u2026");
            searchBox.setSingleLine(true);
            searchBox.setTextColor(t.text);
            searchBox.setHintTextColor(t.sub);
            searchBox.setTextSize(big ? 20 : 18);
            searchBox.setBackground(Ui.round(t.chip, dp(14)));
            searchBox.setPadding(dp(18), dp(12), dp(18), dp(12));
            searchBox.addTextChangedListener(new android.text.TextWatcher() {
                public void beforeTextChanged(CharSequence s, int a, int b, int cc) {}
                public void onTextChanged(CharSequence s, int a, int b, int cc) { String q = s.toString().trim();
                    if (directMode) { if (q.isEmpty()) showDirectHome(); else directSearch(q); }
                    else { if (q.isEmpty()) renderList(""); else globalSearch(q); } }
                public void afterTextChanged(android.text.Editable s) {}
            });
            card.addView(searchBox, Ui.margins(new LayoutParams(dp(640), -2), 0, dp(14), 0, 0));

            indexBar = new android.widget.ProgressBar(c, null, android.R.attr.progressBarStyleHorizontal);
            indexBar.setMax(100);
            indexBar.setVisibility(GONE);
            card.addView(indexBar, Ui.margins(new LayoutParams(dp(640), dp(6)), 0, dp(10), 0, 0));
            indexLabel = Ui.oneLine(Ui.text(c, "", 14, t.sub, Ui.REGULAR));
            indexLabel.setVisibility(GONE);
            card.addView(indexLabel, Ui.margins(new LayoutParams(-2, -2), 0, dp(4), 0, 0));

            nowBar = Ui.row(c);
            nowBar.setGravity(Gravity.CENTER_VERTICAL);
            nowBar.setVisibility(GONE);
            card.addView(nowBar, Ui.margins(new LayoutParams(dp(640), -2), 0, dp(12), 0, 0));

            android.widget.ScrollView sv = new android.widget.ScrollView(c);
            listCol = Ui.column(c);
            sv.addView(listCol, new LayoutParams(-1, -2));
            card.addView(sv, Ui.margins(new LayoutParams(dp(640), dp(big ? 520 : 440)), 0, dp(14), 0, 0));

            catcher.addView(card, new FrameLayout.LayoutParams(-2, -2, Gravity.CENTER));
        }

        void open() {
            host.overlay().addView(catcher, new FrameLayout.LayoutParams(-1, -1));
            if (prefs.musicDirect()) {
                directMode = true;
                directServer = new Subsonic(getContext(), prefs.musicUrl(), prefs.musicUser(), prefs.musicPass());
                titleTv.setText("Library");
                if (directServer.loadCache() && directServer.size() > 0) showDirectHome();
                else showNoLibraryHome();   // calm.149: niente streaming scaricato \u2192 mostra comunque il pulsante USB
                return;
            }
            message("Loading...");
            connect();
        }

        private void connect() {
            Context c = getContext();
            if (musicBrowser != null && musicCtl != null) {   // gia' connesso: riusa
                String rootId = musicBrowser.getRoot();
                stack.clear(); stack.push(rootId); names.put(rootId, "Library");
                load(rootId);
                return;
            }
            android.content.ComponentName comp = findService(c);
            if (comp == null) {
                message("Install Ultrasonic (or DSub) and sign in to your Navidrome server first.");
                return;
            }
            musicBrowser = new android.media.browse.MediaBrowser(c, comp,
                new android.media.browse.MediaBrowser.ConnectionCallback() {
                    @Override public void onConnected() {
                        try {
                            musicCtl = new android.media.session.MediaController(c, musicBrowser.getSessionToken());
                            if (musicCb == null) musicCb = new android.media.session.MediaController.Callback() {
                                @Override public void onMetadataChanged(android.media.MediaMetadata md) { post(() -> onMedia(media.last())); }
                                @Override public void onPlaybackStateChanged(android.media.session.PlaybackState st) { post(() -> onMedia(media.last())); }
                            };
                            musicCtl.registerCallback(musicCb, new android.os.Handler(android.os.Looper.getMainLooper()));
                        } catch (Exception ignored) {}
                        String rootId = musicBrowser.getRoot();
                        stack.clear(); stack.push(rootId); names.put(rootId, "Library");
                        load(rootId);
                    }
                    @Override public void onConnectionFailed() {
                        message("Couldn't open the library - the music app didn't allow browsing from here.");
                    }
                }, null);
            musicBrowser.connect();
        }

        private android.content.ComponentName findService(Context c) {
            String[] pkgs = {"org.moire.ultrasonic", "github.daneren2005.dsub", "github.daneren2005.dsub.lite"};
            android.content.pm.PackageManager pm = c.getPackageManager();
            for (String pkg : pkgs) {
                try {
                    android.content.Intent it = new android.content.Intent("android.media.browse.MediaBrowserService").setPackage(pkg);
                    java.util.List<android.content.pm.ResolveInfo> ris = pm.queryIntentServices(it, 0);
                    if (ris != null && !ris.isEmpty()) {
                        android.content.pm.ServiceInfo si = ris.get(0).serviceInfo;
                        return new android.content.ComponentName(si.packageName, si.name);
                    }
                } catch (Exception ignored) {}
            }
            return null;
        }

        private void load(String parentId) {
            titleTv.setText(names.containsKey(parentId) ? names.get(parentId) : "");
            if (stack.size() <= 1) rootId = parentId;
            if (searchBox != null) searchBox.setText("");
            message("Loading...");
            try { musicBrowser.unsubscribe(parentId); } catch (Exception ignored) {}
            musicBrowser.subscribe(parentId, new android.media.browse.MediaBrowser.SubscriptionCallback() {
                @Override public void onChildrenLoaded(String pid, java.util.List<android.media.browse.MediaBrowser.MediaItem> children) {
                    currentItems.clear();
                    currentItems.addAll(children);
                    if (pid != null && pid.equals(rootId)) {
                        rootCategories.clear(); rootCategories.addAll(children);
                        if (forceLibResync) { forceLibResync = false; indexed = false; everIndexed = false; songsIndexed = false; songIndexing = false;
                            catalogue.clear(); visited.clear(); toExpand.clear(); songIds.clear(); }
                        startIndex();
                    }
                    if (children.isEmpty()) { message("(nothing here)"); return; }
                    String q = searchBox.getText().toString().trim();
                    if (q.isEmpty()) renderList(""); else globalSearch(q);
                }
                @Override public void onError(String pid) { message("Couldn't load this folder."); }
            });
        }

        /** Pulsante "Re-sync": svuota la cache e ricammina tutta la libreria. */
        private void doResync() {
            indexed = false; everIndexed = false; songsIndexed = false; songIndexing = false;
            catalogue.clear(); visited.clear(); toExpand.clear(); songIds.clear();
            message("Re-syncing\u2026");
            if (rootId != null) load(rootId);
        }

        // ---- Calm Launcher: modalita' diretta Navidrome/Subsonic (catalogo intero, ricerca offline) ----
        private void ensurePlayer() {
            if (musicPlayer == null) {
                musicPlayer = new MusicPlayer(getContext(), directServer);
                musicPlayer.setListener((song, playing) -> onDirectChanged(song, playing));
            }
            musicPlayer.setContinuous(prefs.continuousPlay());   // calm.150: riproduzione continua (dall'impostazione)
        }
        private void playFrom(java.util.List<Subsonic.Song> list, int idx) {
            ensurePlayer();
            directAudio = true;
            musicPlayer.setContinuation(streamingContinuation());   // calm.150: a fine album → prossimo album
            if (idx >= 0 && idx < list.size() && directServer != null) directServer.notePlayed(list.get(idx).id);
            musicPlayer.play(list, idx);
            close();   // calm.121: scelto un brano/album → chiudi il menu libreria
        }

        // calm.150: seguito automatico per lo streaming — finito un album, passa al successivo (ordine alfabetico).
        private MusicPlayer.Continuation streamingContinuation() {
            return new MusicPlayer.Continuation() {
                @Override public java.util.List<Subsonic.Song> next(Subsonic.Song last) {
                    if (directServer == null || last == null || last.albumId == null || last.albumId.isEmpty()) return null;
                    java.util.List<Subsonic.Album> all = directServer.albums();
                    if (all == null || all.isEmpty()) return null;
                    int cur = -1;
                    for (int i = 0; i < all.size(); i++) if (all.get(i).id.equals(last.albumId)) { cur = i; break; }
                    if (cur < 0) return null;
                    Subsonic.Album nextAl = all.get((cur + 1) % all.size());   // dopo l'ultimo, torna al primo
                    if (directServer != null) directServer.notePlayed(nextAl.id);
                    return directServer.songsOfAlbum(nextAl.id, nextAl.name);
                }
            };
        }

        // calm.150: seguito automatico per la chiavetta USB — finita una cartella, passa alla cartella sorella
        // successiva (ordine alfabetico) che contenga musica. Legge i file dalla stessa cartella madre.
        private MusicPlayer.Continuation usbContinuation() {
            return new MusicPlayer.Continuation() {
                @Override public java.util.List<Subsonic.Song> next(Subsonic.Song last) {
                    if (last == null || last.localPath == null || last.localPath.isEmpty()) return null;
                    java.io.File folder = new java.io.File(last.localPath).getParentFile();
                    if (folder == null) return null;
                    java.io.File parent = folder.getParentFile();
                    if (parent == null) return null;
                    java.io.File[] kids = null;
                    try { kids = parent.listFiles(); } catch (Exception ignored) {}
                    if (kids == null) return null;
                    java.util.List<java.io.File> sibs = new java.util.ArrayList<>();
                    for (java.io.File f : kids) { try { if (f.isDirectory() && !f.isHidden()) sibs.add(f); } catch (Exception ignored) {} }
                    java.util.Collections.sort(sibs, (x, y) -> x.getName().compareToIgnoreCase(y.getName()));
                    int cur = -1;
                    for (int i = 0; i < sibs.size(); i++) if (sibs.get(i).getAbsolutePath().equals(folder.getAbsolutePath())) { cur = i; break; }
                    if (cur < 0) return null;
                    // prova le cartelle sorelle in ordine finché ne trovo una con musica (giro completo, poi mi fermo)
                    for (int step = 1; step <= sibs.size(); step++) {
                        java.io.File cand = sibs.get((cur + step) % sibs.size());
                        if (cand.getAbsolutePath().equals(folder.getAbsolutePath()) && step < sibs.size()) continue;
                        java.util.List<Subsonic.Song> songs = usbSongsIn(cand);
                        if (!songs.isEmpty()) return songs;
                        if (step == sibs.size()) break;
                    }
                    return null;
                }
            };
        }

        // calm.150: elenco (ordinato) dei brani audio direttamente in una cartella USB — per il seguito automatico.
        private java.util.List<Subsonic.Song> usbSongsIn(java.io.File dir) {
            java.util.List<Subsonic.Song> out = new java.util.ArrayList<>();
            java.io.File[] all = null;
            try { all = dir.listFiles(); } catch (Exception ignored) {}
            if (all == null) return out;
            java.util.List<java.io.File> files = new java.util.ArrayList<>();
            for (java.io.File f : all) if (isUsbAudio(f)) files.add(f);
            java.util.Collections.sort(files, (x, y) -> x.getName().compareToIgnoreCase(y.getName()));
            for (java.io.File f : files) out.add(usbSong(f, dir.getName()));
            return out;
        }

        void updateNowBar() {
            if (nowBar == null) return;
            Context c = getContext();
            Subsonic.Song s = musicPlayer != null ? musicPlayer.current() : null;
            nowBar.removeAllViews();
            if (s == null || directServer == null) { nowBar.setVisibility(GONE); return; }
            nowBar.setVisibility(VISIBLE);
            nowBar.setPadding(dp(12), dp(10), dp(8), dp(10));
            nowBar.setBackground(Ui.round(t.chip, dp(14)));
            ImageView thumb = new ImageView(c);
            thumb.setScaleType(ImageView.ScaleType.CENTER_CROP);
            thumb.setBackground(Ui.round(t.panel, dp(8)));
            thumb.setImageResource(R.drawable.ic_music); thumb.setColorFilter(t.sub); thumb.setPadding(dp(8),dp(8),dp(8),dp(8));
            int ts = tp(big ? 48 : 40);
            loadArtUrl(thumb, "sub:" + s.coverArt, directServer.coverUrl(s.coverArt, 160));
            nowBar.addView(thumb, Ui.margins(new LayoutParams(ts, ts), 0, 0, dp(12), 0));
            LinearLayout tx = Ui.column(c);
            tx.addView(Ui.oneLine(Ui.text(c, s.title, big ? 19 : 16, t.text, Ui.MEDIUM)));
            tx.addView(Ui.oneLine(Ui.text(c, s.artist, big ? 15 : 13, t.sub, Ui.REGULAR)));
            nowBar.addView(tx, Ui.lpWeight(0, -2, 1));
            TextView prev = pill(c, "\u23EE"); prev.setOnClickListener(v -> { if (musicPlayer != null) musicPlayer.prev(); });
            TextView pp = pill(c, musicPlayer != null && musicPlayer.isPlaying() ? "\u23F8" : "\u25B6");
            pp.setOnClickListener(v -> { if (musicPlayer != null) musicPlayer.toggle(); });
            TextView next = pill(c, "\u23ED"); next.setOnClickListener(v -> { if (musicPlayer != null) musicPlayer.next(); });
            nowBar.addView(prev); nowBar.addView(pp); nowBar.addView(next);
        }

        private void showDirectHome() {
            updateNowBar();
            listCol.removeAllViews();
            Context c = getContext();
            LinearLayout btns = Ui.row(c);
            btns.setPadding(dp(8), dp(6), dp(8), dp(8));
            btns.addView(browseButton(c, "Albums", this::showAlbums));
            btns.addView(browseButton(c, "Playlists", this::showPlaylists));
            btns.addView(browseButton(c, "Local (USB)", this::showUsbHome));   // calm.149: lettore chiavetta USB (porta USB-C)
            listCol.addView(btns);
            java.util.List<Subsonic.Song> rec = directServer != null ? directServer.recent(20) : new java.util.ArrayList<>();
            if (!rec.isEmpty()) {
                listCol.addView(sectionLabel(c, "RECENTLY PLAYED"));
                for (int i = 0; i < rec.size(); i++) addSongRow(rec, i);
            } else {
                TextView info = Ui.text(c, (directServer != null ? directServer.size() : 0) + " tracks ready \u2013 type to search, or browse albums & playlists.", big ? 19 : 16, t.sub, Ui.REGULAR);
                info.setPadding(dp(14), dp(16), dp(14), dp(10));
                listCol.addView(info);
            }
        }

        // ---- calm.149: lettore LOCALE da chiavetta USB (porta USB-C del headunit) ----------------------------
        // Stesso stile del menu streaming: cartelle + brani con "Play all". NON tocca nessun database (né auto né
        // launcher): legge i file dalla chiavetta e li riproduce dallo stesso MusicPlayer (tasti al volante inclusi).
        private boolean isUsbAudio(java.io.File f) {
            if (f == null || !f.isFile()) return false;
            String n = f.getName().toLowerCase();
            return n.endsWith(".mp3") || n.endsWith(".flac") || n.endsWith(".m4a") || n.endsWith(".aac")
                || n.endsWith(".ogg") || n.endsWith(".opus") || n.endsWith(".wav") || n.endsWith(".wma")
                || n.endsWith(".mka") || n.endsWith(".3gp") || n.endsWith(".mp4");
        }

        private java.util.List<java.io.File> usbRoots() {
            java.util.LinkedHashMap<String, java.io.File> out = new java.util.LinkedHashMap<>();
            for (String base : new String[]{"/storage", "/mnt/media_rw"}) {   // /storage per primo: è il mount leggibile
                java.io.File[] vols;
                try { vols = new java.io.File(base).listFiles(); } catch (Exception e) { vols = null; }
                if (vols == null) continue;
                for (java.io.File f : vols) {
                    String n = f.getName();
                    if (n.equals("emulated") || n.equals("self") || n.startsWith(".")) continue;   // salta la memoria interna
                    try { if (!f.isDirectory() || !f.canRead()) continue; } catch (Exception e) { continue; }
                    if (!out.containsKey(n)) out.put(n, f);   // stessa chiavetta può comparire in entrambi i path
                }
            }
            return new java.util.ArrayList<>(out.values());
        }

        private void usbInfo(String msg) {
            Context c = getContext();
            TextView e = Ui.text(c, msg, big ? 19 : 16, t.sub, Ui.REGULAR);
            e.setPadding(dp(14), dp(16), dp(14), dp(10));
            listCol.addView(e);
        }

        private void addUsbFolderRow(final java.io.File dir, final Runnable open) {
            Context c = getContext();
            LinearLayout row = Ui.row(c);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(dp(14), dp(12), dp(14), dp(12));
            row.setClickable(true);
            row.setBackground(Ui.pressable(c, 0, dp(12), t));
            TextView ic = Ui.text(c, "📁", big ? 20 : 17, t.sub, Ui.REGULAR);
            row.addView(ic, Ui.margins(new LayoutParams(-2, -2), 0, 0, dp(12), 0));
            row.addView(Ui.oneLine(Ui.text(c, dir.getName(), big ? 19 : 16, t.text, Ui.MEDIUM)), Ui.lpWeight(0, -2, 1));
            row.setOnClickListener(v -> { Sfx.click(); open.run(); });
            listCol.addView(row, new LayoutParams(-1, -2));
        }

        private Subsonic.Song usbSong(java.io.File f, String folder) {
            String name = f.getName();
            int dot = name.lastIndexOf('.');
            String title = dot > 0 ? name.substring(0, dot) : name;
            String ext = dot > 0 ? name.substring(dot + 1).toLowerCase() : "";
            Subsonic.Song s = new Subsonic.Song(f.getAbsolutePath(), title, "", folder, "", "", ext, 0, 0, 0);
            s.localPath = f.getAbsolutePath();
            return s;
        }

        private void addUsbSongRow(final java.util.List<Subsonic.Song> list, final int idx) {
            final Subsonic.Song s = list.get(idx);
            Context c = getContext();
            LinearLayout row = Ui.row(c);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(dp(10), dp(8), dp(14), dp(8));
            row.setClickable(true);
            row.setBackground(Ui.pressable(c, 0, dp(12), t));
            ImageView thumb = new ImageView(c);
            thumb.setScaleType(ImageView.ScaleType.CENTER_CROP);
            thumb.setBackground(Ui.round(t.chip, dp(8)));
            thumb.setImageResource(R.drawable.ic_music);
            thumb.setColorFilter(t.sub);
            thumb.setPadding(dp(8), dp(8), dp(8), dp(8));
            int ts = tp(big ? 52 : 44);
            row.addView(thumb, new LayoutParams(ts, ts));
            LinearLayout tx = Ui.column(c);
            tx.addView(Ui.oneLine(Ui.text(c, s.title, big ? 22 : 18, t.text, Ui.REGULAR)));
            String sub = (s.album == null || s.album.isEmpty() ? "USB" : s.album) + (s.suffix == null || s.suffix.isEmpty() ? "" : "  ·  " + s.suffix.toUpperCase());
            tx.addView(Ui.oneLine(Ui.text(c, sub, big ? 16 : 14, t.sub, Ui.REGULAR)));
            row.addView(tx, Ui.margins(Ui.lpWeight(0, -2, 1), dp(14), 0, 0, 0));
            View dot = new View(c);
            dot.setBackground(Ui.round(0xFF35C759, dp(5)));   // verde: file locale, suona senza dati
            dot.setContentDescription("On USB");
            row.addView(dot, Ui.margins(new LayoutParams(dp(10), dp(10)), dp(10), 0, dp(2), 0));
            row.setOnClickListener(v -> { Sfx.click(); playUsb(list, idx); });
            listCol.addView(row, new LayoutParams(-1, -2));
        }

        private void playUsb(final java.util.List<Subsonic.Song> list, final int idx) {
            ensurePlayer();
            directAudio = true;
            musicPlayer.setContinuation(usbContinuation());   // calm.150: finita la cartella → cartella sorella seguente
            musicPlayer.play(list, idx);
            close();   // scelto un brano → chiudi il menu
        }

        // calm.149: libreria streaming non ancora scaricata → schermata minima con comunque il tasto USB
        private void showNoLibraryHome() {
            updateNowBar();
            listCol.removeAllViews();
            Context c = getContext();
            LinearLayout btns = Ui.row(c);
            btns.setPadding(dp(8), dp(6), dp(8), dp(8));
            btns.addView(browseButton(c, "Local (USB)", this::showUsbHome));
            listCol.addView(btns);
            usbInfo("Streaming library isn't downloaded yet — open Settings → Music server and tap “Connect & sync”.\nOr play straight from a USB stick with the button above.");
        }

        void showUsbHome() {
            updateNowBar();
            listCol.removeAllViews();
            Context c = getContext();
            listCol.addView(headerRow(c, "Local (USB)", this::showDirectHome));
            java.util.List<java.io.File> roots = usbRoots();
            if (roots.isEmpty()) {
                usbInfo("No USB stick found.\nPlug a stick into the head unit's USB-C port, then reopen this.");
                return;
            }
            if (roots.size() == 1) { usbInto(roots.get(0), roots.get(0).getName(), this::showDirectHome); return; }
            listCol.addView(sectionLabel(c, "USB DRIVES"));
            for (final java.io.File r : roots) addUsbFolderRow(r, () -> usbInto(r, r.getName(), this::showUsbHome));
        }

        private void usbInto(final java.io.File dir, final String title, final Runnable back) {
            updateNowBar();
            listCol.removeAllViews();
            final Context c = getContext();
            listCol.addView(headerRow(c, title, back));
            java.io.File[] all = null;
            try { all = dir.listFiles(); } catch (Exception ignored) {}
            if (all == null) { usbInfo("Can't read this folder."); return; }
            final java.util.List<java.io.File> dirs = new java.util.ArrayList<>();
            final java.util.List<java.io.File> files = new java.util.ArrayList<>();
            for (java.io.File f : all) {
                if (f.isDirectory() && !f.isHidden()) dirs.add(f);
                else if (isUsbAudio(f)) files.add(f);
            }
            java.util.Collections.sort(dirs, (x, y) -> x.getName().compareToIgnoreCase(y.getName()));
            java.util.Collections.sort(files, (x, y) -> x.getName().compareToIgnoreCase(y.getName()));
            if (dirs.isEmpty() && files.isEmpty()) { usbInfo("(no music or folders here)"); return; }
            if (!dirs.isEmpty()) {
                listCol.addView(sectionLabel(c, "FOLDERS"));
                for (final java.io.File d : dirs) addUsbFolderRow(d, () -> usbInto(d, d.getName(), () -> usbInto(dir, title, back)));
            }
            if (!files.isEmpty()) {
                final java.util.List<Subsonic.Song> songs = new java.util.ArrayList<>();
                for (java.io.File f : files) songs.add(usbSong(f, dir.getName()));
                listCol.addView(sectionLabel(c, "TRACKS"));
                LinearLayout pr = Ui.row(c);
                pr.setPadding(dp(8), dp(2), dp(8), dp(8));
                pr.addView(browseButton(c, "▶  Play all", () -> playUsb(songs, 0)));
                listCol.addView(pr);
                for (int i = 0; i < songs.size(); i++) addUsbSongRow(songs, i);
            }
        }

        private void directSearch(String q) {
            if (directServer == null) return;
            updateNowBar();
            listCol.removeAllViews();
            Context c = getContext();
            java.util.List<Subsonic.Album> al = directServer.searchAlbums(q);
            directResults = directServer.search(q);
            if (al.isEmpty() && directResults.isEmpty()) { message("No matches"); return; }
            if (!al.isEmpty()) {
                listCol.addView(sectionLabel(c, "ALBUMS"));
                int cap = Math.min(al.size(), 30);
                for (int i = 0; i < cap; i++) addAlbumRow(al.get(i));
            }
            if (!directResults.isEmpty()) {
                listCol.addView(sectionLabel(c, "TRACKS"));
                int cap = 200;
                for (int i = 0; i < directResults.size() && i < cap; i++) addSongRow(directResults, i);
                if (directResults.size() > cap) {
                    TextView more = Ui.text(c, "+ " + (directResults.size() - cap) + " more \u2013 type more to narrow", big ? 16 : 14, t.sub, Ui.REGULAR);
                    more.setPadding(dp(14), dp(10), dp(14), dp(10));
                    listCol.addView(more);
                }
            }
        }

        private void showAlbums() {
            if (directServer == null) return;
            updateNowBar();
            listCol.removeAllViews();
            Context c = getContext();
            listCol.addView(headerRow(c, "Albums", this::showDirectHome));
            java.util.List<Subsonic.Album> al = directServer.albums();
            int cap = Math.min(al.size(), 600);
            for (int i = 0; i < cap; i++) addAlbumRow(al.get(i));
        }

        private void openAlbum(final Subsonic.Album a) {
            if (directServer == null) return;
            updateNowBar();
            final java.util.List<Subsonic.Song> songs = directServer.songsOfAlbum(a.id, a.name);
            listCol.removeAllViews();
            Context c = getContext();
            listCol.addView(headerRow(c, a.name, this::showAlbums));
            LinearLayout pr = Ui.row(c);
            pr.setPadding(dp(8), dp(2), dp(8), dp(8));
            pr.addView(browseButton(c, "\u25B6  Play album", () -> playFrom(songs, 0)));
            listCol.addView(pr);
            for (int i = 0; i < songs.size(); i++) addSongRow(songs, i);
        }

        private void showPlaylists() {
            if (directServer == null) return;
            updateNowBar();
            listCol.removeAllViews();
            final Context c = getContext();
            listCol.addView(headerRow(c, "Playlists", this::showDirectHome));
            final TextView load = Ui.text(c, "Loading playlists\u2026", big ? 18 : 15, t.sub, Ui.REGULAR);
            load.setPadding(dp(14), dp(14), dp(14), dp(10));
            listCol.addView(load);
            new Thread(() -> {
                final java.util.List<Subsonic.Playlist> pls = directServer.playlists();
                post(() -> {
                    load.setVisibility(GONE);
                    if (pls.isEmpty()) {
                        TextView e = Ui.text(c, "No playlists on the server.", big ? 18 : 15, t.sub, Ui.REGULAR);
                        e.setPadding(dp(14), dp(10), dp(14), dp(10));
                        listCol.addView(e);
                        return;
                    }
                    for (Subsonic.Playlist pl : pls) addPlaylistRow(pl);
                });
            }, "subsonic-playlists").start();
        }

        private void openPlaylist(final Subsonic.Playlist pl) {
            if (directServer == null) return;
            updateNowBar();
            listCol.removeAllViews();
            final Context c = getContext();
            listCol.addView(headerRow(c, pl.name, this::showPlaylists));
            final TextView load = Ui.text(c, "Loading\u2026", big ? 18 : 15, t.sub, Ui.REGULAR);
            load.setPadding(dp(14), dp(14), dp(14), dp(10));
            listCol.addView(load);
            new Thread(() -> {
                final java.util.List<Subsonic.Song> songs = directServer.playlistSongs(pl.id);
                post(() -> {
                    load.setVisibility(GONE);
                    if (songs.isEmpty()) {
                        TextView e = Ui.text(c, "Empty playlist.", big ? 18 : 15, t.sub, Ui.REGULAR);
                        e.setPadding(dp(14), dp(10), dp(14), dp(10)); listCol.addView(e); return;
                    }
                    LinearLayout pr = Ui.row(c);
                    pr.setPadding(dp(8), dp(2), dp(8), dp(8));
                    pr.addView(browseButton(c, "\u25B6  Play all", () -> playFrom(songs, 0)));
                    listCol.addView(pr);
                    for (int i = 0; i < songs.size(); i++) addSongRow(songs, i);
                });
            }, "subsonic-playlist").start();
        }

        private void addSongRow(final java.util.List<Subsonic.Song> list, final int idx) {
            final Subsonic.Song s = list.get(idx);
            Context c = getContext();
            LinearLayout row = Ui.row(c);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(dp(10), dp(8), dp(14), dp(8));
            row.setClickable(true);
            row.setBackground(Ui.pressable(c, 0, dp(12), t));
            ImageView thumb = new ImageView(c);
            thumb.setScaleType(ImageView.ScaleType.CENTER_CROP);
            thumb.setBackground(Ui.round(t.chip, dp(8)));
            thumb.setImageResource(R.drawable.ic_music);
            thumb.setColorFilter(t.sub);
            thumb.setPadding(dp(8), dp(8), dp(8), dp(8));
            int ts = tp(big ? 52 : 44);
            loadArtUrl(thumb, "sub:" + s.coverArt, directServer.coverUrl(s.coverArt, 160));
            row.addView(thumb, new LayoutParams(ts, ts));
            LinearLayout tx = Ui.column(c);
            tx.addView(Ui.oneLine(Ui.text(c, s.title, big ? 22 : 18, t.text, Ui.REGULAR)));
            String sub = s.artist + (s.album == null || s.album.isEmpty() ? "" : "  \u00b7  " + s.album);
            tx.addView(Ui.oneLine(Ui.text(c, sub, big ? 16 : 14, t.sub, Ui.REGULAR)));
            row.addView(tx, Ui.margins(Ui.lpWeight(0, -2, 1), dp(14), 0, 0, 0));
            // calm.121: pallino di stato — verde = in cache offline (suona senza dati), spento = si streamma
            View dot = new View(c);
            boolean cached = new com.mg4.launcher.svc.MusicCache(c).isCached(s.id);
            dot.setBackground(Ui.round(cached ? 0xFF35C759 : t.chip, dp(5)));
            dot.setContentDescription(cached ? "Offline" : "Stream");
            row.addView(dot, Ui.margins(new LayoutParams(dp(10), dp(10)), dp(10), 0, dp(2), 0));
            row.setOnClickListener(v -> { Sfx.click(); playSong(s, list, idx); });
            listCol.addView(row, new LayoutParams(-1, -2));
        }

        /** Tocco su un brano: riproduce TUTTO il suo album da quel brano (cosi' prosegue), altrimenti la lista mostrata. */
        private void playSong(Subsonic.Song s, java.util.List<Subsonic.Song> fallback, int fbIdx) {
            java.util.List<Subsonic.Song> album = directServer.songsOfAlbum(s.albumId, s.album);
            int start = -1;
            for (int i = 0; i < album.size(); i++) if (album.get(i).id.equals(s.id)) { start = i; break; }
            if (album.size() > 1 && start >= 0) playFrom(album, start);
            else playFrom(fallback, fbIdx);
        }

        private void addAlbumRow(final Subsonic.Album a) {
            Context c = getContext();
            LinearLayout row = Ui.row(c);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(dp(10), dp(8), dp(10), dp(8));
            row.setClickable(true);
            row.setBackground(Ui.pressable(c, 0, dp(12), t));
            ImageView thumb = new ImageView(c);
            thumb.setScaleType(ImageView.ScaleType.CENTER_CROP);
            thumb.setBackground(Ui.round(t.chip, dp(8)));
            thumb.setImageResource(R.drawable.ic_music);
            thumb.setColorFilter(t.sub);
            thumb.setPadding(dp(8), dp(8), dp(8), dp(8));
            int ts = tp(big ? 56 : 48);
            loadArtUrl(thumb, "sub:" + a.coverArt, directServer.coverUrl(a.coverArt, 160));
            row.addView(thumb, new LayoutParams(ts, ts));
            LinearLayout tx = Ui.column(c);
            tx.addView(Ui.oneLine(Ui.text(c, a.name, big ? 22 : 18, t.text, Ui.MEDIUM)));
            tx.addView(Ui.oneLine(Ui.text(c, a.artist + "  \u00b7  " + a.count + (a.count == 1 ? " track" : " tracks"), big ? 16 : 14, t.sub, Ui.REGULAR)));
            row.addView(tx, Ui.margins(Ui.lpWeight(0, -2, 1), dp(14), 0, 0, 0));
            TextView play = pill(c, "\u25B6");
            play.setOnClickListener(v -> { Sfx.click(); playFrom(directServer.songsOfAlbum(a.id, a.name), 0); });
            row.addView(play);
            row.setOnClickListener(v -> { Sfx.click(); openAlbum(a); });
            listCol.addView(row, new LayoutParams(-1, -2));
        }

        private void addPlaylistRow(final Subsonic.Playlist pl) {
            Context c = getContext();
            LinearLayout row = Ui.row(c);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(dp(14), dp(12), dp(14), dp(12));
            row.setClickable(true);
            row.setBackground(Ui.pressable(c, 0, dp(12), t));
            LinearLayout tx = Ui.column(c);
            tx.addView(Ui.oneLine(Ui.text(c, pl.name, big ? 22 : 18, t.text, Ui.MEDIUM)));
            tx.addView(Ui.oneLine(Ui.text(c, pl.count + (pl.count == 1 ? " track" : " tracks"), big ? 16 : 14, t.sub, Ui.REGULAR)));
            row.addView(tx, Ui.lpWeight(0, -2, 1));
            row.setOnClickListener(v -> { Sfx.click(); openPlaylist(pl); });
            listCol.addView(row, new LayoutParams(-1, -2));
        }

        private LinearLayout headerRow(Context c, String title, final Runnable back) {
            LinearLayout row = Ui.row(c);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(dp(6), dp(6), dp(10), dp(10));
            TextView b = pill(c, "\u2039");
            b.setOnClickListener(v -> { Sfx.click(); if (back != null) back.run(); });
            row.addView(b);
            row.addView(Ui.oneLine(Ui.text(c, title, big ? 24 : 19, t.text, Ui.MEDIUM)), Ui.margins(Ui.lpWeight(0, -2, 1), dp(12), 0, 0, 0));
            return row;
        }

        private TextView browseButton(Context c, String label, final Runnable onClick) {
            TextView b = Ui.text(c, label, big ? 20 : 17, t.text, Ui.MEDIUM);
            b.setGravity(Gravity.CENTER);
            b.setPadding(dp(22), dp(12), dp(22), dp(12));
            b.setClickable(true);
            b.setBackground(Ui.round(t.chip, dp(14)));
            b.setOnClickListener(v -> { Sfx.click(); if (onClick != null) onClick.run(); });
            b.setLayoutParams(Ui.margins(new LayoutParams(-2, -2), 0, 0, dp(10), 0));
            return b;
        }

        private TextView sectionLabel(Context c, String txt) {
            TextView l = Ui.text(c, txt, big ? 15 : 13, t.sub, Ui.MEDIUM);
            l.setPadding(dp(14), dp(14), dp(14), dp(6));
            l.setLetterSpacing(0.08f);
            return l;
        }

        private TextView pill(Context c, String glyph) {
            TextView b = Ui.text(c, glyph, big ? 24 : 20, t.text, Ui.MEDIUM);
            b.setGravity(Gravity.CENTER);
            b.setPadding(dp(14), dp(8), dp(14), dp(8));
            b.setClickable(true);
            b.setBackground(Ui.pressable(c, 0, dp(10), t));
            b.setLayoutParams(Ui.margins(new LayoutParams(-2, -2), dp(6), 0, 0, 0));
            return b;
        }

        private java.io.File artDir() { return new java.io.File(getContext().getFilesDir(), "artcache"); }
        private String sanKey(String k) { return k.replaceAll("[^A-Za-z0-9_]", "_"); }
        private android.graphics.Bitmap diskArtGet(String key) {
            try { java.io.File f = new java.io.File(artDir(), sanKey(key) + ".jpg"); if (!f.isFile() || f.length() == 0) return null; return android.graphics.BitmapFactory.decodeFile(f.getAbsolutePath()); } catch (Exception e) { return null; }
        }
        private void diskArtPut(String key, android.graphics.Bitmap b) {
            try { java.io.File d = artDir(); d.mkdirs(); java.io.FileOutputStream o = new java.io.FileOutputStream(new java.io.File(d, sanKey(key) + ".jpg")); b.compress(android.graphics.Bitmap.CompressFormat.JPEG, 85, o); o.close(); } catch (Exception ignored) {}
        }

        /** 1.0.5: copertina del brano di libreria nel riquadro "ora in riproduzione" (prima mancava: solo nel menu). */
        void loadCoverInto(ImageView iv, Subsonic.Song s) {
            if (iv == null) return;
            if (directServer == null || s == null || s.coverArt == null || s.coverArt.isEmpty()) {
                iv.setVisibility(GONE);
                return;
            }
            iv.setVisibility(VISIBLE);
            loadArtUrl(iv, "sub:" + s.coverArt, directServer.coverUrl(s.coverArt, 400));
        }

        private void loadArtUrl(final ImageView iv, final String key, final String url) {
            if (key == null || key.isEmpty() || url == null || url.isEmpty()) return;
            android.graphics.Bitmap cached = ART_CACHE.get(key);
            if (cached != null) { showArt(iv, cached); return; }
            iv.setTag(key);
            artExec().execute(() -> {
                android.graphics.Bitmap bmp = diskArtGet(key);
                if (bmp == null) { bmp = decodeArt(getContext().getApplicationContext(), url); if (bmp != null) diskArtPut(key, bmp); }
                if (bmp == null) return;
                ART_CACHE.put(key, bmp);
                final android.graphics.Bitmap fb = bmp;
                post(() -> { if (key.equals(iv.getTag())) showArt(iv, fb); });
            });
        }

        private String labelOf(android.media.browse.MediaBrowser.MediaItem mi) {
            CharSequence tt = mi.getDescription() != null ? mi.getDescription().getTitle() : null;
            return tt != null ? tt.toString() : (mi.getMediaId() == null ? "" : mi.getMediaId());
        }

        /** Indicizza tutta la libreria una volta (Album, Artisti, Brani, Playlist) per cercare all'istante. */
        private void startIndex() {
            com.mg4.launcher.svc.Diag.put("lib.index", "avvio: categorie=" + rootCategories.size() + " indicizzato=" + everIndexed);
            if (indexing || everIndexed || rootCategories.isEmpty()) return;
            indexing = true;
            final int[] pending = { 0 };
            for (final android.media.browse.MediaBrowser.MediaItem cat : rootCategories) {
                if (!cat.isBrowsable() || cat.getMediaId() == null) continue;
                final String catName = labelOf(cat);
                pending[0]++;
                try { musicBrowser.unsubscribe(cat.getMediaId()); } catch (Exception ignored) {}
                final boolean[] counted = { false };
                final Runnable countOne = new Runnable() {
                    @Override public void run() { if (!counted[0]) { counted[0] = true; finishOne(pending); } }
                };
                musicBrowser.subscribe(cat.getMediaId(), new android.media.browse.MediaBrowser.SubscriptionCallback() {
                    @Override public void onChildrenLoaded(String pid, java.util.List<android.media.browse.MediaBrowser.MediaItem> children) {
                        catalogue.put(catName, new java.util.ArrayList<>(children));
                        countOne.run();
                    }
                    @Override public void onError(String pid) { countOne.run(); }
                });
                postDelayed(countOne, 8000);   // una categoria che non risponde non blocca l'indice (e quindi la ricerca)
            }
            if (pending[0] == 0) { indexing = false; indexed = true; }
        }

        private void finishOne(int[] pending) {
            pending[0]--;
            if (pending[0] <= 0) {
                indexing = false; indexed = true;
                int tot = 0; for (java.util.List<android.media.browse.MediaBrowser.MediaItem> v : catalogue.values()) tot += v.size();
                com.mg4.launcher.svc.Diag.put("lib.index", "categorie ok: " + catalogue.size() + " sezioni, " + tot + " voci");
                if (pendingQuery != null) { String q = pendingQuery; pendingQuery = null; globalSearch(q); }
                startSongs();   // in background, con barra di avanzamento
            }
        }

        /** Dopo le categorie: scorre tutti gli album e mette tutti i brani in cache (barra di avanzamento). */
        /** Sincronizza TUTTA la libreria a ogni livello: cammina l'albero e raccoglie ogni brano (deduplicato). */
        private void startSongs() {
            if (songsIndexed || songIndexing) return;
            songIndexing = true;
            toExpand.clear(); visited.clear(); songIds.clear();
            inFlight = 0; expandedCount = 0; totChildren = 0; totBrowsable = 0;
            catalogue.put("Songs", new java.util.ArrayList<>());
            for (android.media.browse.MediaBrowser.MediaItem cat : rootCategories)
                if (cat.isBrowsable() && cat.getMediaId() != null) toExpand.add(cat.getMediaId());
            com.mg4.launcher.svc.Diag.put("lib.canzoni", "sync profondo avviato: radici=" + toExpand.size());
            showProgress(0, 1);
            pumpSync();
        }

        private void pumpSync() {
            while (inFlight < SYNC_MAX_INFLIGHT && !toExpand.isEmpty() && expandedCount < SYNC_CAP) {
                final String id = toExpand.poll();
                if (id == null || !visited.add(id)) continue;
                inFlight++;
                final boolean[] done = { false };
                final Runnable fin = new Runnable() {
                    @Override public void run() {
                        if (done[0]) return; done[0] = true;
                        try { musicBrowser.unsubscribe(id); } catch (Exception ignored) {}
                        inFlight--; expandedCount++;
                        if (expandedCount % 25 == 0 || toExpand.isEmpty())
                            showProgress(expandedCount, expandedCount + toExpand.size() + inFlight);
                        if (toExpand.isEmpty() && inFlight == 0) syncDone(); else pumpSync();
                    }
                };
                musicBrowser.subscribe(id, new android.media.browse.MediaBrowser.SubscriptionCallback() {
                    @Override public void onChildrenLoaded(String pid, java.util.List<android.media.browse.MediaBrowser.MediaItem> children) {
                        if (!done[0]) {
                            java.util.List<android.media.browse.MediaBrowser.MediaItem> songs = catalogue.get("Songs");
                            totChildren += children.size();
                            for (android.media.browse.MediaBrowser.MediaItem mi : children) {
                                String cid = mi.getMediaId();
                                if (mi.isBrowsable()) {
                                    totBrowsable++;
                                    if (cid != null && !visited.contains(cid) && expandedCount + toExpand.size() < SYNC_CAP) toExpand.add(cid);
                                } else if (songs != null && cid != null && songIds.add(cid)) {
                                    songs.add(mi);
                                }
                            }
                        }
                        fin.run();
                    }
                    @Override public void onError(String pid) { fin.run(); }
                });
                postDelayed(fin, 8000);
            }
            if (toExpand.isEmpty() && inFlight == 0 && songIndexing && !songsIndexed) syncDone();
        }

        private void syncDone() {
            if (songsIndexed) return;
            songsIndexed = true; everIndexed = true; songIndexing = false; hideProgress();
            java.util.List<android.media.browse.MediaBrowser.MediaItem> sg = catalogue.get("Songs");
            com.mg4.launcher.svc.Diag.put("lib.canzoni", "sync completo: " + (sg == null ? 0 : sg.size()) + " brani, " + expandedCount + " nodi, " + totChildren + " figli, " + totBrowsable + " sfogliabili");
            String q = searchBox.getText().toString().trim();
            if (!q.isEmpty()) globalSearch(q);
        }

        private void showProgress(int done, int total) {
            if (indexBar == null) return;
            indexBar.setVisibility(View.VISIBLE);
            indexBar.setMax(Math.max(1, total));
            indexBar.setProgress(done);
            indexLabel.setVisibility(View.VISIBLE);
            java.util.List<android.media.browse.MediaBrowser.MediaItem> sg = catalogue.get("Songs");
            indexLabel.setText("Syncing whole library\u2026 " + (sg == null ? 0 : sg.size()) + " tracks");
        }

        private void hideProgress() {
            if (indexBar == null) return;
            indexBar.setVisibility(View.GONE);
            indexLabel.setVisibility(View.GONE);
        }

        /** Cerca nella libreria indicizzata e mostra i risultati raggruppati (istantaneo). */
        private void globalSearch(final String query) {
            final String q = query.toLowerCase(java.util.Locale.ROOT);
            if (!indexed) { pendingQuery = query; if (!indexing) startIndex(); com.mg4.launcher.svc.Diag.put("lib.cerca", "in attesa indice per: " + query); message("Indexing library\u2026"); return; }
            java.util.LinkedHashMap<String, java.util.List<android.media.browse.MediaBrowser.MediaItem>> sections = new java.util.LinkedHashMap<>();
            for (java.util.Map.Entry<String, java.util.List<android.media.browse.MediaBrowser.MediaItem>> e : catalogue.entrySet()) {
                java.util.List<android.media.browse.MediaBrowser.MediaItem> hits = new java.util.ArrayList<>();
                for (android.media.browse.MediaBrowser.MediaItem mi : e.getValue())
                    if (labelOf(mi).toLowerCase(java.util.Locale.ROOT).contains(q)) hits.add(mi);
                if (!hits.isEmpty()) sections.put(e.getKey(), hits);
            }
            renderSearch(sections, ++searchToken);
        }

        private void renderSearch(java.util.LinkedHashMap<String, java.util.List<android.media.browse.MediaBrowser.MediaItem>> sections, int token) {
            if (token != searchToken) return;
            listCol.removeAllViews();
            if (sections.isEmpty()) {
                // Non dire "nessun risultato" mentre la libreria sta ancora caricando i brani.
                if (songIndexing && !songsIndexed) message("Still loading library… one moment");
                else message("No matches");
                return;
            }
            for (java.util.Map.Entry<String, java.util.List<android.media.browse.MediaBrowser.MediaItem>> e : sections.entrySet()) {
                TextView hdr = Ui.text(getContext(), e.getKey().toUpperCase(L.locale()), 13, t.sub, Ui.MEDIUM);
                hdr.setLetterSpacing(0.08f);
                hdr.setPadding(dp(14), dp(16), dp(14), dp(6));
                listCol.addView(hdr);
                java.util.List<android.media.browse.MediaBrowser.MediaItem> items = e.getValue();
                int cap = 150;
                for (int i = 0; i < items.size() && i < cap; i++) addRow(items.get(i));
                if (items.size() > cap) {
                    TextView more = Ui.text(getContext(), "+ " + (items.size() - cap) + " more \u2013 type more to narrow", big ? 18 : 15, t.sub, Ui.REGULAR);
                    more.setPadding(dp(14), dp(10), dp(14), dp(10));
                    listCol.addView(more);
                }
            }
        }

        private void renderList(String filter) {
            listCol.removeAllViews();
            String q = filter == null ? "" : filter.trim().toLowerCase(java.util.Locale.ROOT);
            int shown = 0;
            for (android.media.browse.MediaBrowser.MediaItem mi : currentItems) {
                CharSequence tt = mi.getDescription() != null ? mi.getDescription().getTitle() : null;
                String label = tt == null ? (mi.getMediaId() == null ? "" : mi.getMediaId()) : tt.toString();
                if (q.isEmpty() || label.toLowerCase(java.util.Locale.ROOT).contains(q)) { addRow(mi); shown++; }
            }
            if (shown == 0) message(q.isEmpty() ? "(nothing here)" : "No matches");
        }

        private void addRow(android.media.browse.MediaBrowser.MediaItem mi) {
            Context c = getContext();
            final String id = mi.getMediaId();
            android.media.MediaDescription d = mi.getDescription();
            final CharSequence tt = d != null ? d.getTitle() : null;
            final boolean browsable = mi.isBrowsable();
            String label = (tt == null ? id : tt.toString());

            LinearLayout row = Ui.row(c);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(dp(10), dp(8), dp(14), dp(8));
            row.setClickable(true);
            row.setBackground(Ui.pressable(c, 0, dp(12), t));

            ImageView thumb = new ImageView(c);
            thumb.setScaleType(ImageView.ScaleType.CENTER_CROP);
            thumb.setBackground(Ui.round(t.chip, dp(8)));
            thumb.setImageResource(R.drawable.ic_music);
            thumb.setColorFilter(t.sub);
            thumb.setPadding(dp(8), dp(8), dp(8), dp(8));
            int ts = tp(big ? 52 : 44);
            loadArt(thumb, d);
            row.addView(thumb, new LayoutParams(ts, ts));

            TextView tv = Ui.oneLine(Ui.text(c, label, big ? 22 : 18, t.text, Ui.REGULAR));
            row.addView(tv, Ui.margins(Ui.lpWeight(0, -2, 1), dp(14), 0, 0, 0));

            row.setOnClickListener(v -> {
                Sfx.click();
                if (browsable) {
                    stack.push(id);
                    names.put(id, tt == null ? "" : tt.toString());
                    load(id);
                } else if (musicCtl != null && id != null) {
                    musicCtl.getTransportControls().playFromMediaId(id, null);
                    close();
                }
            });
            listCol.addView(row, new LayoutParams(-1, -2));
        }

        /** Copertina: bitmap diretta se c\'e\', altrimenti caricata in background dall\'URI (con cache). */
        private void loadArt(final ImageView iv, android.media.MediaDescription d) {
            if (d == null) return;
            android.graphics.Bitmap b = d.getIconBitmap();
            if (b != null) { showArt(iv, b); return; }
            android.net.Uri u = d.getIconUri();
            if (u == null) return;
            final String key = u.toString();
            android.graphics.Bitmap cached = ART_CACHE.get(key);
            if (cached != null) { showArt(iv, cached); return; }
            iv.setTag(key);
            final Context ac = getContext().getApplicationContext();
            artExec().execute(() -> {
                final android.graphics.Bitmap bmp = decodeArt(ac, key);
                if (bmp == null) return;
                ART_CACHE.put(key, bmp);
                post(() -> { if (key.equals(iv.getTag())) showArt(iv, bmp); });
            });
        }


        private void showArt(ImageView iv, android.graphics.Bitmap b) {
            iv.clearColorFilter();
            iv.setPadding(0, 0, 0, 0);
            iv.setImageBitmap(b);
        }

        private void back() {
            if (stack.size() <= 1) { close(); return; }
            stack.pop();
            load(stack.peek());
        }

        private void message(String m) {
            listCol.removeAllViews();
            TextView tv = Ui.text(getContext(), m, big ? 22 : 18, t.sub, Ui.REGULAR);
            tv.setPadding(dp(14), dp(20), dp(14), dp(20));
            listCol.addView(tv, new LayoutParams(-1, -2));
        }

        void close() {
            // la connessione (musicBrowser/musicCtl) resta viva per i comandi del riquadro media
            if (catcher.getParent() != null) ((ViewGroup) catcher.getParent()).removeView(catcher);
            if (music == this) music = null;
        }
    }

    private int groupWidth() {
        return bs(76, BIG_BTN);
    }

    /**
     * Pulsante del gruppo, grande come AUTO: Clima = "A/C" + icona ricircolo, Comfort = sedile + volante (arancioni se
     * accesi). Sotto, un puntino per ogni comando acceso (bianchi per Clima, arancioni per Comfort).
     */
    private FrameLayout groupButton(Context c, boolean clima) {
        FrameLayout f = new FrameLayout(c);
        f.setBackground(Ui.pressable(c, t.chip, big ? 24 : 20 * Ui.K, t));
        f.setContentDescription(L.s(clima ? R.string.group_clima : R.string.group_comfort));
        f.setClickable(true);
        LinearLayout content = Ui.row(c);
        content.setGravity(Gravity.CENTER);
        int ic = bs(22, 32);
        if (clima) {
            content.addView(Ui.text(c, "A/C", bt(15, 21), t.text, Ui.MEDIUM));
            content.addView(Ui.icon(c, R.drawable.clima_ricircolo_interno, t.text, 22), Ui.margins(new LayoutParams(ic, ic), bs(5, 7), 0, 0, 0));
        } else {
            content.addView(Ui.icon(c, R.drawable.clima_sedile_riscaldato, t.text, 22), new LayoutParams(ic, ic));
            content.addView(Ui.icon(c, R.drawable.clima_volante_riscaldato, t.text, 22), Ui.margins(new LayoutParams(ic, ic), bs(10, 14), 0, 0, 0));
        }
        FrameLayout.LayoutParams cl = new FrameLayout.LayoutParams(-2, -2, Gravity.CENTER);
        cl.bottomMargin = bs(8, 12);
        f.addView(content, cl);
        LinearLayout dots = Ui.row(c);
        dots.setGravity(Gravity.CENTER);
        for (int i = 0; i < 3; i++) {
            View d = new View(c);
            d.setBackground(Ui.round(clima ? t.text : HEAT, dp(3)));
            d.setVisibility(GONE);
            dots.addView(d, Ui.margins(new LayoutParams(bs(6, 9), bs(6, 9)), i == 0 ? 0 : bs(4, 6), 0, 0, 0));
        }
        FrameLayout.LayoutParams dl = new FrameLayout.LayoutParams(-2, -2, Gravity.CENTER_HORIZONTAL | Gravity.BOTTOM);
        dl.bottomMargin = bs(9, 14);
        f.addView(dots, dl);
        if (clima) climaDots = dots;
        else comfortDots = dots;
        f.setOnClickListener(v -> openGroup(clima ? CLIMA : COMFORT));
        f.setOnLongClickListener(v -> {
            if (clima) vehicle.toggleAc();
            else if (rhd) vehicle.pressSeatRight();   // pressione lunga: sedile del guidatore
            else vehicle.pressSeatLeft();
            return true;
        });
        return f;
    }

    private static void showDots(LinearLayout dots, int on) {
        for (int i = 0; i < dots.getChildCount(); i++) dots.getChildAt(i).setVisibility(i < on ? VISIBLE : GONE);
    }

    private void styleGroups(VehicleClient.State s) {
        int recirc = s.loopMode < 0 ? -1 : s.loopMode == 0 ? 1 : 0;
        showDots(climaDots, (s.acOn == 1 ? 1 : 0) + (s.autoOn == 1 ? 1 : 0) + (recirc == 1 ? 1 : 0));
        if (climaGroup != null) climaGroup.setAlpha(s.acOn < 0 && s.autoOn < 0 ? 0.45f : 1f);
        boolean seatOn = s.seatLeft > 0 || s.seatRight > 0;
        showDots(comfortDots, (s.seatLeft > 0 ? 1 : 0) + (s.wheelHeat > 0 ? 1 : 0) + (s.seatRight > 0 ? 1 : 0));
        LinearLayout icons = (LinearLayout) comfortGroup.getChildAt(0);
        ((ImageView) icons.getChildAt(0)).setColorFilter(seatOn ? HEAT : t.text);
        ((ImageView) icons.getChildAt(1)).setColorFilter(s.wheelHeat > 0 ? HEAT : t.text);
        icons.getChildAt(0).setVisibility(s.seatLeft >= 0 || s.seatRight >= 0 ? VISIBLE : GONE);
        icons.getChildAt(1).setVisibility(s.wheelHeat >= 0 ? VISIBLE : GONE);
        boolean any = s.seatLeft >= 0 || s.seatRight >= 0 || s.wheelHeat >= 0;
        comfortGroup.setVisibility(any ? VISIBLE : GONE);
    }

    /** Icona del ricircolo come l'app clima originale: interno, aria esterna o automatico. */
    static int recircRes(int loopMode) {
        return ClimaIcone.ricircolo(loopMode);
    }

    private void setRecircIcon(int loopMode) {
        int res = recircRes(loopMode);
        if (res == recircIcon) return;
        recircIcon = res;
        ((ImageView) recircBtn.getChildAt(0)).setImageResource(res);
        if (climaGroup != null) {
            LinearLayout content = (LinearLayout) climaGroup.getChildAt(0);
            if (content.getChildCount() > 1) ((ImageView) content.getChildAt(1)).setImageResource(res);
        }
    }

    static String recircName(int loopMode) {
        return loopMode == 0 ? L.s(R.string.recirc_in) : loopMode == 1 ? L.s(R.string.recirc_out) : loopMode == 2 ? "Auto" : "—";
    }

    /** Pulsante del gruppo Guida: icona della strada con le corsie (il volante si confonde col riscaldamento), un puntino per ogni aiuto acceso (LKA, OPD, ACC/TJA). */
    private FrameLayout guidaButton(Context c) {
        FrameLayout f = new FrameLayout(c);
        f.setBackground(Ui.pressable(c, t.chip, big ? 24 : 20 * Ui.K, t));
        f.setContentDescription(L.s(R.string.group_guida));
        f.setClickable(true);
        int ic = bs(28, 40);
        FrameLayout.LayoutParams cl = new FrameLayout.LayoutParams(ic, ic, Gravity.CENTER);
        cl.bottomMargin = bs(8, 12);
        f.addView(Ui.icon(c, R.drawable.ic_lanes, t.text, 28), cl);
        guidaDots = Ui.row(c);
        guidaDots.setGravity(Gravity.CENTER);
        for (int i = 0; i < 3; i++) {
            View d = new View(c);
            d.setBackground(Ui.round(t.text, dp(3)));
            d.setVisibility(GONE);
            guidaDots.addView(d, Ui.margins(new LayoutParams(bs(6, 9), bs(6, 9)), i == 0 ? 0 : bs(4, 6), 0, 0, 0));
        }
        FrameLayout.LayoutParams dl = new FrameLayout.LayoutParams(-2, -2, Gravity.CENTER_HORIZONTAL | Gravity.BOTTOM);
        dl.bottomMargin = bs(9, 14);
        f.addView(guidaDots, dl);
        f.setOnClickListener(v -> openGroup(GUIDA));
        return f;
    }

    private void styleGuida(VehicleClient.State s) {
        boolean any = s.lka >= 0 || s.opd >= 0 || s.accTja >= 0 || s.pedal >= 0;
        guidaGroup.setVisibility(prefs.showAssist() && any ? VISIBLE : GONE);
        showDots(guidaDots, (s.lka == 1 ? 1 : 0) + (s.opd == 1 ? 1 : 0) + (s.accTja == 1 || s.accTja == 2 ? 1 : 0));
    }

    /** Pedale: Comfort 1 tacca, Medium 2, Sport 3 (valori dell'auto 1, 0, 2). */
    static int pedalNotches(int v) {
        return v == 1 ? 1 : v == 0 ? 2 : v == 2 ? 3 : 0;
    }

    static String pedalName(int v) {
        return v == 1 ? "Comfort" : v == 0 ? "Medium" : v == 2 ? "Sport" : "—";
    }

    static String accName(int v) {
        return v == 1 ? "ACC" : v == 2 ? "TJA" : v == 4 ? "OFF" : "—";
    }

    private void guidaTap(boolean pedal) {
        if (!VehicleClient.stopped()) {
            android.widget.Toast.makeText(getContext(), L.s(R.string.guida_stopped), android.widget.Toast.LENGTH_LONG).show();
            return;
        }
        if (pedal) vehicle.cyclePedal();
        else vehicle.cycleAccTja();
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        startGlow();
        startIdleWatch();
        com.mg4.launcher.svc.WheelKeys.setAction((code, down, lp) -> {
            if (!down || (code != 3 && code != 4 && code != 5)) return;
            post(() -> {
                // Funziona sia col lettore diretto Navidrome sia con la libreria dell'auto; altrimenti lascia fare all'auto.
                boolean direct = directAudio && musicPlayer != null;
                if (!direct && (!libShowing || musicCtl == null)) return;
                if (code == 3) musicTogglePlay();
                else if (code == 4) musicSkip(false);
                else musicSkip(true);
            });
        });
    }

    private void startGlow() {
        if (glowRun || prefs.glowMode() == 0) return;
        glowRun = true;
        glowPoller = new Thread(() -> {
            while (glowRun) {
                final String m = com.mg4.launcher.svc.DriveModeClient.read(getContext());
                post(() -> {
                    if (!java.util.Objects.equals(m, driveMode)) { driveMode = m; invalidate(); }
                });
                try { Thread.sleep(2000); } catch (InterruptedException e) { break; }
            }
        }, "calm-drive-glow");
        glowPoller.setDaemon(true);
        glowPoller.start();
    }

    private void stopGlow() {
        glowRun = false;
        if (glowPoller != null) { glowPoller.interrupt(); glowPoller = null; }
    }

    @Override
    protected void dispatchDraw(android.graphics.Canvas canvas) {
        super.dispatchDraw(canvas);
        drawDriveGlow(canvas);
        boolean animate = updateOverlays();
        drawNightDim(canvas);
        drawStandby(canvas);
        if (animate) postInvalidateOnAnimation();
    }

    // ===== Standby clock + riduzione notturna =====
    private float standbyAlpha = 0f;
    private boolean standbyShown = false;
    private long lastTouchMs = android.os.SystemClock.uptimeMillis();
    private boolean idleWatch = false;
    private long nightTestUntil = 0L;
    private float nightDimAlpha = 0f;
    private static final float NIGHT_DIM_MAX = 0.42f;
    private static final int[] STANDBY_MS = {2 * 60_000, 5 * 60_000, 10 * 60_000};
    private android.graphics.Paint sbStroke, sbText;

    private final Runnable idleTick = new Runnable() {
        @Override public void run() {
            if (!idleWatch) return;
            if (prefs.standbyClock() && hasWindowFocus() && !standbyShown
                    && android.os.SystemClock.uptimeMillis() - lastTouchMs > STANDBY_MS[prefs.standbyMins()]) {
                standbyShown = true;
                invalidate();
            }
            postDelayed(this, 3000);
        }
    };
    private void startIdleWatch() { if (!idleWatch) { idleWatch = true; lastTouchMs = android.os.SystemClock.uptimeMillis(); postDelayed(idleTick, 3000); } }
    private void stopIdleWatch() { idleWatch = false; removeCallbacks(idleTick); }

    /** Pulsante "Anteprima": mostra subito l'orologio. */
    public void previewStandby() { lastTouchMs = android.os.SystemClock.uptimeMillis(); standbyShown = true; invalidate(); }
    /** Pulsante "Prova": mostra la riduzione notturna per qualche secondo. */
    public void testNightDim() { nightTestUntil = android.os.SystemClock.uptimeMillis() + 4000; invalidate(); }

    @Override
    public boolean dispatchTouchEvent(android.view.MotionEvent e) {
        lastTouchMs = android.os.SystemClock.uptimeMillis();
        if (standbyShown || standbyAlpha > 0.02f) {
            if (e.getActionMasked() == android.view.MotionEvent.ACTION_DOWN) { standbyShown = false; invalidate(); }
            return true;   // il tocco che sveglia non arriva ai pulsanti sotto
        }
        return super.dispatchTouchEvent(e);
    }

    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        lastTouchMs = android.os.SystemClock.uptimeMillis();
        if (!hasFocus) standbyShown = false;   // CarPlay o altra app davanti: niente standby
    }

    private boolean updateOverlays() {
        boolean night = !com.mg4.launcher.svc.DayNight.get(getContext()).isDay();
        boolean testing = android.os.SystemClock.uptimeMillis() < nightTestUntil;
        float dimTarget = ((prefs.nightDim() && night) || testing) ? NIGHT_DIM_MAX : 0f;
        if (Math.abs(dimTarget - nightDimAlpha) < 0.02f) nightDimAlpha = dimTarget;
        else nightDimAlpha += dimTarget > nightDimAlpha ? 0.02f : -0.02f;
        float sbTarget = standbyShown ? 1f : 0f;
        if (Math.abs(sbTarget - standbyAlpha) < 0.05f) standbyAlpha = sbTarget;
        else standbyAlpha += sbTarget > standbyAlpha ? 0.05f : -0.05f;
        return standbyAlpha > 0.01f || nightDimAlpha != dimTarget || testing;
    }

    private void drawNightDim(android.graphics.Canvas c) {
        if (nightDimAlpha <= 0.01f) return;
        c.drawColor(((int) (nightDimAlpha * 255)) << 24);
    }

    private void drawStandby(android.graphics.Canvas c) {
        if (standbyAlpha <= 0.01f) return;
        int w = getWidth(), h = getHeight();
        int a = (int) (standbyAlpha * 255);
        c.drawColor((a << 24) | 0x0E1114);
        if (sbStroke == null) {
            sbStroke = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
            sbStroke.setStyle(android.graphics.Paint.Style.STROKE);
            sbStroke.setStrokeCap(android.graphics.Paint.Cap.ROUND);
            sbText = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
            sbText.setTextAlign(android.graphics.Paint.Align.CENTER);
        }
        java.util.Calendar cal = java.util.Calendar.getInstance();
        String date = new java.text.SimpleDateFormat("EEEE d MMMM", L.locale()).format(cal.getTime());
        String hhmm = String.format(java.util.Locale.ROOT, "%02d:%02d", cal.get(java.util.Calendar.HOUR_OF_DAY), cal.get(java.util.Calendar.MINUTE));
        boolean mi = Units.miles(prefs, lastVehicle.distUnit);
        String soc = lastVehicle.soc >= 0 ? Math.round(lastVehicle.soc) + "%" : "";
        String rng = lastVehicle.rangeKm > 0 && lastVehicle.rangeKm < 2000 ? Units.range(lastVehicle.rangeKm, mi) + (mi ? " mi" : " km") : "";
        String bat = soc + (!soc.isEmpty() && !rng.isEmpty() ? "   \u00b7   " : "") + rng;
        float cx = w / 2f;
        int style = prefs.standbyStyle();

        if (style == 1 || style == 2) {                 // 1 = digitale, 2 = minimale
            if (style == 1) {
                sbText.setColor(0xFFAEB6BF); sbText.setAlpha(a); sbText.setTextSize(dp(24));
                c.drawText(date, cx, h * 0.5f - dp(88), sbText);
            }
            sbText.setColor(0xFFE7ECF0); sbText.setAlpha(a);
            sbText.setTextSize(dp(style == 2 ? 120 : 96));
            android.graphics.Paint.FontMetrics fm = sbText.getFontMetrics();
            c.drawText(hhmm, cx, h * 0.5f - (fm.ascent + fm.descent) / 2f, sbText);
            if (style == 1 && !bat.isEmpty()) {
                sbText.setColor(0xFFC7CDD3); sbText.setAlpha(a); sbText.setTextSize(dp(20));
                c.drawText(bat, cx, h * 0.5f + dp(98), sbText);
            }
            return;
        }

        // analogico definito: 0 = grande, 3 = con ora digitale sotto
        float r = Math.min(w * 0.26f, h * 0.32f);
        float cy = style == 3 ? h * 0.42f : h * 0.47f;
        sbText.setColor(0xFFAEB6BF); sbText.setAlpha(a); sbText.setTextSize(dp(22));
        c.drawText(date, cx, cy - r - dp(28), sbText);
        drawBoldClock(c, cx, cy, r, a, cal);
        float belowY = cy + r + dp(44);
        if (style == 3) {
            sbText.setColor(0xFFE7ECF0); sbText.setAlpha(a); sbText.setTextSize(dp(34));
            c.drawText(hhmm, cx, cy + r + dp(48), sbText);
            belowY = cy + r + dp(86);
        }
        sbText.setColor(0xFFC7CDD3); sbText.setAlpha(a); sbText.setTextSize(dp(20));
        if (!bat.isEmpty()) c.drawText(bat, cx, belowY, sbText);
    }

    /** Quadrante analogico "definito" (AuDHD): anello e tacche spesse, lancette spesse, niente secondi. */
    private void drawBoldClock(android.graphics.Canvas c, float cx, float cy, float r, int a, java.util.Calendar cal) {
        float min = cal.get(java.util.Calendar.MINUTE) + cal.get(java.util.Calendar.SECOND) / 60f;
        float hr = (cal.get(java.util.Calendar.HOUR_OF_DAY) % 12) + min / 60f;
        sbStroke.setColor(0xFF2E3741); sbStroke.setAlpha(a); sbStroke.setStrokeWidth(dp(3));
        c.drawCircle(cx, cy, r, sbStroke);
        sbStroke.setColor(0xFF6B7682); sbStroke.setAlpha(a);
        for (int i = 0; i < 12; i++) {
            double ang = Math.toRadians(i * 30);
            boolean card = i % 3 == 0;
            float o = card ? dp(20) : dp(12);
            sbStroke.setStrokeWidth(card ? dp(6) : dp(4));
            c.drawLine(cx + (float) Math.sin(ang) * (r - o), cy - (float) Math.cos(ang) * (r - o),
                    cx + (float) Math.sin(ang) * r, cy - (float) Math.cos(ang) * r, sbStroke);
        }
        drawHand(c, cx, cy, hr / 12f * 360f, r * 0.50f, dp(11), 0xFFE7ECF0, a);
        drawHand(c, cx, cy, min / 60f * 360f, r * 0.80f, dp(7), 0xFFE7ECF0, a);
        sbStroke.setColor(0xFFE7ECF0); sbStroke.setAlpha(a); sbStroke.setStyle(android.graphics.Paint.Style.FILL);
        c.drawCircle(cx, cy, dp(7), sbStroke);
        sbStroke.setStyle(android.graphics.Paint.Style.STROKE);
    }

    private void drawHand(android.graphics.Canvas c, float cx, float cy, float deg, float len, float wdt, int color, int alpha) {
        double ang = Math.toRadians(deg);
        sbStroke.setColor(color); sbStroke.setAlpha(alpha); sbStroke.setStrokeWidth(wdt);
        c.drawLine(cx, cy, cx + (float) Math.sin(ang) * len, cy - (float) Math.cos(ang) * len, sbStroke);
    }

    /** Calm Launcher: modo Auto - misura la fluidita' e scende (Siri -> Pulse -> Static) se l'animazione rallenta. */
    private int autoWatch() {
        long now = System.nanoTime();
        if (lastFrameNanos != 0) {
            float dt = (now - lastFrameNanos) / 1_000_000f;
            frameAvgMs = frameAvgMs == 0 ? dt : frameAvgMs * 0.88f + dt * 0.12f;
        }
        lastFrameNanos = now;
        if (autoGrace < 30) autoGrace++;
        else if (frameAvgMs > 30f && autoLevel > 1) { autoLevel--; autoGrace = 0; frameAvgMs = 0; }
        return autoLevel;
    }

    /** Calm Launcher: "Siri" - una luce della tinta della modalita' che scorre intorno al bordo. */
    private android.graphics.BlurMaskFilter siriBlurWide, siriBlurSoft;
    /** Calm Launcher: anello "Siri" come l'app Pacely (ThinkingGlow) - colori che scorrono (giro 6s, respiro 4s),
     *  due strati sfocati senza bordo netto cosi' galleggia; palette appena tinta verso il colore della modalita'. */
    private void drawSiriGlow(android.graphics.Canvas c, int w, int h, int base, float fade) {
        double t = System.nanoTime() / 1_000_000_000.0;
        float ang = (float) ((t / 6.0) % 1.0) * 360f;                           // un giro ogni 6 secondi
        float breathe = (float) (0.60 + 0.22 * Math.sin(t * 2 * Math.PI / 4));  // respiro morbido di 4 secondi
        // palette di Pacely (menta, blu, viola, rosa, ambra), solo leggermente tinta verso la modalita'
        int[] pal = {0xFF73CBA8, 0xFF7CB8F0, 0xFFB89AE8, 0xFFEE8FA6, 0xFFF6C453, 0xFF73CBA8};
        int[] cols = new int[pal.length];
        for (int i = 0; i < pal.length; i++) cols[i] = blendTowards(pal[i], base, 0.60f);  // più tinta: modi ben distinti
        float[] pos = {0f, 0.2f, 0.4f, 0.6f, 0.8f, 1f};
        android.graphics.SweepGradient sg = new android.graphics.SweepGradient(w / 2f, h / 2f, cols, pos);
        android.graphics.Matrix mtx = new android.graphics.Matrix();
        mtx.setRotate(ang, w / 2f, h / 2f);
        sg.setLocalMatrix(mtx);
        if (siriBlurWide == null) {
            siriBlurWide = new android.graphics.BlurMaskFilter(dp(20), android.graphics.BlurMaskFilter.Blur.NORMAL);
            siriBlurSoft = new android.graphics.BlurMaskFilter(dp(7),  android.graphics.BlurMaskFilter.Blur.NORMAL);
        }
        float inset = dp(10), rr = dp(14);
        glowPaint.setStyle(android.graphics.Paint.Style.STROKE);
        glowPaint.setShader(sg);
        // alone largo che galleggia oltre il bordo
        glowPaint.setMaskFilter(siriBlurWide);
        glowPaint.setStrokeWidth(dp(28));
        glowPaint.setAlpha((int) (110 * breathe * fade));
        c.drawRoundRect(inset, inset, w - inset, h - inset, rr, rr, glowPaint);
        // anello morbido (sfocato anche questo: nessun blocco netto)
        glowPaint.setMaskFilter(siriBlurSoft);
        glowPaint.setStrokeWidth(dp(10));
        glowPaint.setAlpha((int) (210 * breathe * fade));
        c.drawRoundRect(inset, inset, w - inset, h - inset, rr, rr, glowPaint);
        glowPaint.setMaskFilter(null);
        glowPaint.setShader(null);
        glowPaint.setAlpha(255);
    }

    /** fonde il colore c verso base per la frazione k (0..1), opaco. */
    private static int blendTowards(int c, int base, float k) {
        int cr = (c >>> 16) & 0xFF, cg = (c >>> 8) & 0xFF, cb = c & 0xFF;
        int br = (base >>> 16) & 0xFF, bg = (base >>> 8) & 0xFF, bb = base & 0xFF;
        int r = Math.round(cr + (br - cr) * k);
        int g = Math.round(cg + (bg - cg) * k);
        int b = Math.round(cb + (bb - cb) * k);
        return 0xFF000000 | (r << 16) | (g << 8) | b;
    }

    /** Calm Launcher: alone sul bordo - Sport rosso, Eco verde, Neve blu, Personalizzato bianco. */
    private float glowFade = 0f;      // 0..1 dissolvenza dell'alone
    private String shownMode = null;  // modo mostrato ora (per il cambio colore)
    private long modeLabelUntil = 0L; // fin quando mostrare il nome della modalita'
    private android.graphics.Paint labelPaint;
    private static final float[] GLOW_AMP  = {0.60f, 1.00f, 1.45f};   // luminosita'
    private static final float[] GLOW_STEP = {0.03f, 0.06f, 0.12f};   // velocita' dissolvenza

    private static int glowBase(String m) {
        if ("SPORT".equals(m)) return 0xFFE5484D;
        if ("ECO".equals(m)) return 0xFF35B37E;
        if ("SNOW".equals(m)) return 0xFF4C8DFF;
        if ("CUSTOM".equals(m)) return 0xFFEDEFF2;
        return 0;
    }

    private void drawDriveGlow(android.graphics.Canvas c) {
        int gm = prefs.glowMode();
        String desired = gm == 0 ? null : driveMode;
        if (glowBase(desired) == 0) desired = null;

        float step = GLOW_STEP[prefs.glowFadeSpeed()];
        if (!java.util.Objects.equals(shownMode, desired)) {
            glowFade -= step;
            if (glowFade <= 0f) {
                glowFade = 0f; shownMode = desired;
                if (shownMode != null) modeLabelUntil = System.nanoTime() + 2_200_000_000L;  // mostra il nome ~2.2s
            }
        } else {
            glowFade += (shownMode == null ? -step : step);
            if (glowFade > 1f) glowFade = 1f;
            if (glowFade < 0f) glowFade = 0f;
        }
        boolean label = System.nanoTime() < modeLabelUntil && shownMode != null;
        if (shownMode == null && glowFade <= 0f && !label) return;

        int base = glowBase(shownMode);
        float fade = glowFade * glowFade * (3 - 2 * glowFade);   // smoothstep
        float amp = GLOW_AMP[prefs.glowIntensity()];
        int w0 = getWidth(), h0 = getHeight();
        int gmEff = gm == 4 ? autoWatch() : gm;
        boolean animating = glowFade > 0f && glowFade < 1f;

        if (gmEff == 3) {
            drawSiriGlow(c, w0, h0, base, fade * amp);
        } else {
            float a = fade;
            if (gmEff == 2) {
                float phase = (System.nanoTime() % 3_000_000_000L) / 3_000_000_000f;
                a *= 0.55f + 0.45f * (float) (0.5 * (1 + Math.sin(2 * Math.PI * phase)));
            }
            float thick = dp(26), rr = dp(10);
            int steps = 14;
            glowPaint.setStyle(android.graphics.Paint.Style.STROKE);
            for (int i = 0; i < steps; i++) {
                float inset = thick * i / steps + dp(1);
                float frac = 1f - (float) i / steps;
                glowPaint.setStrokeWidth(thick / steps + dp(2));
                int al = Math.min(255, (int) (95 * frac * frac * a * amp));
                glowPaint.setColor((base & 0x00FFFFFF) | (al << 24));
                c.drawRoundRect(inset, inset, w0 - inset, h0 - inset, rr, rr, glowPaint);
            }
        }

        if (label) drawModeLabel(c, w0, h0, base);
        if (gmEff == 2 || gmEff == 3 || animating || label) postInvalidateOnAnimation();
    }

    /** Nome della modalita' al centro, in dissolvenza, per ~2.2s dopo il cambio. */
    private void drawModeLabel(android.graphics.Canvas c, int w, int h, int base) {
        long left = modeLabelUntil - System.nanoTime();
        float age = 2_200_000_000f - left;
        float in = Math.min(1f, age / 300_000_000f);     // entra in 0.3s
        float out = Math.min(1f, left / 600_000_000f);   // esce in 0.6s
        float la = Math.max(0f, Math.min(in, out));
        if (labelPaint == null) {
            labelPaint = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
            labelPaint.setTextAlign(android.graphics.Paint.Align.CENTER);
            labelPaint.setFakeBoldText(true);
        }
        String name = "SPORT".equals(shownMode) ? "Sport"
                : "ECO".equals(shownMode) ? "Eco"
                : "SNOW".equals(shownMode) ? "Snow"
                : "CUSTOM".equals(shownMode) ? "Custom" : "";
        labelPaint.setTextSize(dp(24));
        labelPaint.setColor(((int) (0x70 * la) << 24));                       // ombra
        c.drawText(name, w / 2f + dp(1.5f), h / 2f + dp(1.5f), labelPaint);
        labelPaint.setColor((base & 0x00FFFFFF) | ((int) (255 * la) << 24));  // testo nel colore della modalita'
        c.drawText(name, w / 2f, h / 2f, labelPaint);
    }


    @Override
    protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        stopGlow();
        stopIdleWatch();
        com.mg4.launcher.svc.WheelKeys.setAction(null);
        try { if (musicCtl != null && musicCb != null) musicCtl.unregisterCallback(musicCb); } catch (Exception ignored) {}
        try { if (musicBrowser != null) musicBrowser.disconnect(); } catch (Exception ignored) {}
        musicBrowser = null; musicCtl = null;
        if (music != null) music.close();
        if (popup != null) popup.close();
        if (tileIsPhone || sideFavBox != null) {
            tileIsPhone = false;
            sideFavBox = null;
            com.mg4.launcher.svc.PhoneClient.get(getContext()).stop(phoneListener);
        }
    }

    // =========================================================================================
    // 1.0.3 (punto 7): riquadro in basso configurabile — preferiti del telefono o scorciatoie alle app
    // =========================================================================================

    private LinearLayout tileBox;
    private boolean tileIsPhone;
    private Boolean tilePhoneShown;
    private final com.mg4.launcher.svc.PhoneClient.Listener phoneListener = () -> {
        boolean conn = com.mg4.launcher.svc.PhoneClient.get(getContext()).phoneConnected();
        if (tilePhoneShown == null || tilePhoneShown != conn) fillTile();
        if (sidePhoneShown == null || sidePhoneShown != conn) fillSideFavs();
    };

    private void fillTile() {
        if (tileBox == null) return;
        Context c = getContext();
        tileBox.removeAllViews();
        int h = bs(56, 76);
        float rad = big ? 22 : 18 * Ui.K;
        if (tileIsPhone) {
            com.mg4.launcher.svc.PhoneClient pc = com.mg4.launcher.svc.PhoneClient.get(c);
            boolean conn = pc.phoneConnected();
            tilePhoneShown = conn;
            java.util.List<String[]> favs = prefs.tileContacts();
            com.mg4.launcher.svc.Diag.put("home.riquadro", "Preferiti telefono · " + favs.size() + " preferiti · telefono "
                    + (conn ? "collegato" : "non collegato"));
            if (!conn) {
                tileBox.addView(tileHint(c, R.drawable.ic_phone, L.s(R.string.tile_connect_phone), h, rad,
                        v -> host.launch("com.saicmotor.hmi.btcall", "com.saicmotor.hmi.btcall.BtCallActivity")));
                return;
            }
            if (favs.isEmpty()) {
                tileBox.addView(tileHint(c, R.drawable.ic_phone, L.s(R.string.tile_hint_contacts), h, rad, v -> host.openSettings()));
                return;
            }
            for (int i = 0; i < favs.size(); i++) {
                String[] f = favs.get(i);
                LinearLayout chip = Ui.row(c);
                chip.setPadding(dp(6), 0, tp(16), 0);
                chip.setBackground(Ui.pressable(c, t.chip, rad, t));
                chip.setClickable(true);
                chip.setContentDescription(f[0]);
                TextView ini = Ui.text(c, initials(f[0]), bt(16, 22), t.text, Ui.MEDIUM);
                ini.setGravity(Gravity.CENTER);
                ini.setBackground(Ui.round(t.overlay, dp(100)));
                int ic = h - dp(12);
                chip.addView(ini, new LayoutParams(ic, ic));
                TextView nm = Ui.oneLine(Ui.text(c, firstName(f[0]), bt(16, 22), t.text, Ui.MEDIUM));
                nm.setMaxWidth(dp(big ? 180 : 140));
                chip.addView(nm, Ui.margins(new LayoutParams(-2, -2), dp(10), 0, 0, 0));
                chip.setOnClickListener(v -> pc.call(f[1], ok -> {
                    if (!ok) android.widget.Toast.makeText(getContext(), L.s(R.string.tile_call_failed), android.widget.Toast.LENGTH_SHORT).show();
                }));
                tileBox.addView(chip, Ui.margins(new LayoutParams(-2, h), i == 0 ? 0 : dp(8), 0, 0, 0));
            }
            return;
        }
        java.util.List<String> pkgs = prefs.tileApps();
        android.content.pm.PackageManager pm = c.getPackageManager();
        int shown = 0;
        for (String pkg : pkgs) {
            android.graphics.drawable.Drawable icon;
            String label;
            try {
                if (pm.getLaunchIntentForPackage(pkg) == null) continue;   // app tolta o non apribile: si salta
                android.content.pm.ApplicationInfo ai = pm.getApplicationInfo(pkg, 0);
                icon = pm.getApplicationIcon(ai);
                label = String.valueOf(pm.getApplicationLabel(ai));
            } catch (Exception e) {
                continue;
            }
            FrameLayout b = new FrameLayout(c);
            b.setBackground(Ui.pressable(c, t.chip, rad, t));
            b.setClickable(true);
            b.setContentDescription(label);
            ImageView iv = new ImageView(c);
            iv.setImageDrawable(icon);
            iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
            int is = h - dp(16);
            b.addView(iv, new FrameLayout.LayoutParams(is, is, Gravity.CENTER));
            b.setOnClickListener(v -> host.launch(pkg, null));
            tileBox.addView(b, Ui.margins(new LayoutParams(h, h), shown == 0 ? 0 : dp(8), 0, 0, 0));
            shown++;
        }
        com.mg4.launcher.svc.Diag.put("home.riquadro", "Scorciatoie app · " + shown + " di " + pkgs.size() + " apribili");
        if (shown == 0) tileBox.addView(tileHint(c, R.drawable.ic_app, L.s(R.string.tile_hint_apps), h, rad, v -> host.openSettings()));
    }

    private View tileHint(Context c, int icon, String text, int h, float rad, View.OnClickListener l) {
        LinearLayout chip = Ui.row(c);
        chip.setPadding(tp(16), 0, tp(18), 0);
        chip.setBackground(Ui.pressable(c, t.chip, rad, t));
        chip.setClickable(true);
        chip.setOnClickListener(l);
        chip.addView(Ui.icon(c, icon, t.sub, bs(24, 32) / 1), new LayoutParams(bs(24, 32), bs(24, 32)));
        chip.addView(Ui.oneLine(Ui.text(c, text, bt(16, 20), t.sub, Ui.MEDIUM)), Ui.margins(new LayoutParams(-2, -2), dp(10), 0, 0, 0));
        chip.setLayoutParams(new LayoutParams(-2, h));
        return chip;
    }

    private static String initials(String name) {
        StringBuilder sb = new StringBuilder();
        for (String w : name.trim().split("\\s+")) {
            if (w.isEmpty()) continue;
            int cp = w.codePointAt(0);
            if (Character.isLetterOrDigit(cp)) sb.appendCodePoint(Character.toUpperCase(cp));
            if (sb.length() >= 2) break;
        }
        return sb.length() == 0 ? "?" : sb.toString();
    }

    private static String firstName(String name) {
        String n = name.trim();
        int sp = n.indexOf(' ');
        return sp > 0 && sp < n.length() - 1 ? n.substring(0, sp) : n;
    }

    /** 1.0.0: chiude il riquadro Clima/Comfort/Guida, se aperto (tasto Home). True se c'era. */
    public boolean closePopup() {
        if (popup == null) return false;
        popup.close();
        return true;
    }

    private void openGroup(int kind) {
        if (popup != null) popup.close();
        popup = new GroupPopup(kind);
        popup.show();
    }

    /** Schermo scurito tranne il pulsante del gruppo aperto, che resta in chiaro con il bordo (bianco o arancione). */
    private final class Dimmer extends FrameLayout {
        final android.graphics.Paint p = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
        final android.graphics.RectF hole = new android.graphics.RectF();
        final android.graphics.Path path = new android.graphics.Path();
        int ring;
        float radius;

        Dimmer(Context c) {
            super(c);
            setWillNotDraw(false);
        }

        @Override
        protected void dispatchDraw(android.graphics.Canvas cv) {
            path.reset();
            path.setFillType(android.graphics.Path.FillType.EVEN_ODD);
            path.addRect(0, 0, getWidth(), getHeight(), android.graphics.Path.Direction.CW);
            if (!hole.isEmpty()) path.addRoundRect(hole, radius, radius, android.graphics.Path.Direction.CW);
            p.setStyle(android.graphics.Paint.Style.FILL);
            p.setColor(t.day ? 0x80000000 : 0x99000000);
            cv.drawPath(path, p);
            if (!hole.isEmpty()) {
                p.setStyle(android.graphics.Paint.Style.STROKE);
                p.setStrokeWidth(dp(3));
                p.setColor(ring);
                android.graphics.RectF r = new android.graphics.RectF(hole);
                r.inset(-dp(2), -dp(2));
                cv.drawRoundRect(r, radius + dp(2), radius + dp(2), p);
            }
            super.dispatchDraw(cv);
        }
    }

    /**
     * Riquadro sopra la barra con le caselle grandi, come negli esempi: titolo a sinistra, "tocca fuori per chiudere" a
     * destra, nessuna X, punta verso il pulsante. Si chiude toccando fuori o da solo dopo 6 secondi senza tocchi.
     */
    private final class GroupPopup {
        private static final long AUTO_CLOSE_MS = 6000;
        /** clima: caselle bianche quando accese (Clima e Guida); altrimenti arancioni (Comfort). */
        final boolean clima, guida, drive;
        private String curMode;
        final Dimmer catcher;
        final LinearLayout card, tiles;
        final View arrow;
        final Runnable closer = this::close;
        final java.util.List<FrameLayout> tileViews = new java.util.ArrayList<>();

        GroupPopup(int kind) {
            this.clima = kind != COMFORT;
            this.guida = kind == GUIDA;
            this.drive = kind == DRIVE;
            Context c = getContext();
            catcher = new Dimmer(c);
            catcher.ring = clima ? t.text : HEAT;
            catcher.radius = dp(big ? 24 : 20 * Ui.K);
            catcher.setClickable(true);
            catcher.setOnClickListener(v -> close());
            card = Ui.column(c);
            card.setClickable(true);
            android.graphics.drawable.GradientDrawable bg = new android.graphics.drawable.GradientDrawable();
            bg.setColor(t.panel);
            bg.setCornerRadius(dp(28));
            bg.setStroke(dp(1), t.track);
            card.setBackground(bg);
            card.setPadding(dp(32), dp(24), dp(32), dp(30));
            LinearLayout head = Ui.row(c);
            head.setGravity(Gravity.CENTER_VERTICAL);
            TextView title = Ui.text(c, (drive ? "DRIVE MODE" : L.s(guida ? R.string.group_guida : clima ? R.string.group_clima : R.string.group_comfort).toUpperCase(L.locale())), 16, t.sub, Ui.MEDIUM);
            title.setLetterSpacing(0.12f);
            head.addView(title, Ui.lpWeight(0, -2, 1));
            head.addView(Ui.text(c, L.s(R.string.tap_outside_close), 15, t.sub, Ui.REGULAR), Ui.margins(new LayoutParams(-2, -2), dp(40), 0, 0, 0));
            card.addView(head, new LayoutParams(-1, -2));
            tiles = Ui.row(c);
            card.addView(tiles, Ui.margins(new LayoutParams(-2, -2), 0, dp(24), 0, 0));
            buildTiles(c);
            arrow = new View(c) {
                final android.graphics.Paint ap = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
                final android.graphics.Path tri = new android.graphics.Path();

                @Override
                protected void onDraw(android.graphics.Canvas cv) {
                    tri.reset();
                    tri.moveTo(0, 0);
                    tri.lineTo(getWidth(), 0);
                    tri.lineTo(getWidth() / 2f, getHeight());
                    tri.close();
                    ap.setColor(t.panel);
                    cv.drawPath(tri, ap);
                }
            };
            catcher.addView(card, new FrameLayout.LayoutParams(-2, -2));
            catcher.addView(arrow, new FrameLayout.LayoutParams(dp(28), dp(14)));
            card.setVisibility(INVISIBLE);
            arrow.setVisibility(INVISIBLE);
            card.addOnLayoutChangeListener((v, l, tp, r, b, ol, ot, or, ob) -> place());
            refresh(vehicle.last());
        }

        private void buildTiles(Context c) {
            VehicleClient.State s = vehicle.last();
            if (drive) {
                curMode = com.mg4.launcher.svc.DriveModeClient.read(c);
                addDriveTile(c, "ECO", "Eco");
                addDriveTile(c, "NORMAL", "Normal");
                addDriveTile(c, "SPORT", "Sport");
                addDriveTile(c, "SNOW", "Snow");
                addDriveTile(c, "CUSTOM", "Custom");
                return;
            }
            if (guida) {
                if (s.lka >= 0) addTile(c, "lka", "LKA", 0, L.s(R.string.tile_lka), v -> vehicle.toggleLka());
                if (s.opd >= 0) addTile(c, "opd", "OPD", 0, "One Pedal", v -> {
                    VehicleClient.State st = vehicle.last();
                    if (st.opdInhibit > 0 && st.opd == 0) {
                        android.widget.Toast.makeText(getContext(), L.s(R.string.opd_blocked), android.widget.Toast.LENGTH_LONG).show();
                    }
                    vehicle.toggleOpd();
                });
                if (s.accTja >= 0) addTile(c, "acc", accName(s.accTja), 0, L.s(R.string.tile_acc), v -> guidaTap(false));
                if (s.pedal >= 0) addTile(c, "pedal", null, R.drawable.ic_pedal, L.s(R.string.tile_pedal), v -> guidaTap(true));
            } else if (clima) {
                // 1.0.0 (punto 10): icone ufficiali MG4 Clima 1.4.0 al posto del testo
                addTile(c, "ac", null, R.drawable.clima_ac, L.s(R.string.ac_desc), v -> vehicle.toggleAc());
                addTile(c, "auto", null, R.drawable.clima_auto, L.s(R.string.tile_auto), v -> vehicle.toggleAuto());
                if (s.loopMode >= 0) addTile(c, "recirc", null, recircRes(s.loopMode), L.s(R.string.tile_recirc), v -> vehicle.toggleRecirc());
                // sbrinamento anteriore: comando verificato (vedi VehicleClient.toggleFrontDefrost); il lunotto resta
                // sul tasto fisico, perché il comando software non è stato verificato sugli originali
                if (s.defrostOn >= 0) addTile(c, "defrostF", null, R.drawable.clima_sbrinamento_anteriore,
                        L.s(R.string.tile_defrost_front), v -> vehicle.toggleFrontDefrost());
                // 1.0.5: sbrinamento lunotto, direzione aria, luci ambiente (promossi dalle Impostazioni)
                if (s.rearDefrostOn >= 0) addTile(c, "defrostR", null, R.drawable.clima_sbrinamento_posteriore,
                        "Rear defrost", v -> vehicle.toggleRearDefrost());
                if (s.blowerDir >= 0) addTile(c, "blowerDir", null, R.drawable.clima_aria_viso,
                        "Air direction", v -> {
                            VehicleClient.State st = vehicle.last();
                            int cur = st != null && st.blowerDir >= 0 ? st.blowerDir : -1;
                            vehicle.setBlowerDir((cur + 1) % 5);
                        });
                if (s.ambtAvail != 0) addTile(c, "ambient", null, R.drawable.clima_accensione,
                        "Ambient light", v -> showAmbientPopup());
            } else {
                // 0.9.6: caselle nell'ordine fisico dei sedili (sinistro, volante, destro). Con la guida a destra il guidatore
                // è sul sedile destro: cambiano le etichette, non i comandi (ogni casella comanda il sedile che ha davanti).
                // Stesso comando dei pulsanti singoli: 3 → 2 → 1 → spento (prima l'"off" del riquadro non restava).
                // 1.0.0 (punto 10): icone ufficiali MG4 Clima 1.4.0; il sedile destro va specchiato (fisicamente a destra)
                if (s.seatLeft >= 0) addTile(c, "seatL", null, R.drawable.clima_sedile_riscaldato,
                        L.s(rhd ? R.string.tile_seat_passenger : R.string.tile_seat_driver), v -> vehicle.pressSeatLeft());
                if (s.wheelHeat >= 0) addTile(c, "wheel", null, R.drawable.clima_volante_riscaldato, L.s(R.string.tile_wheel), v -> vehicle.toggleWheelHeat());
                if (s.seatRight >= 0) addTile(c, "seatR", null, R.drawable.clima_sedile_riscaldato,
                        L.s(rhd ? R.string.tile_seat_driver : R.string.tile_seat_passenger), v -> vehicle.pressSeatRight());
            }
        }

        /** Casella: scritta grande o icona, nome, stato sotto (Accesa / Spento / Livello 2) e, per Comfort, le tacche. */
        private void addTile(Context c, String id, String text, int icon, String name, View.OnClickListener l) {
            int w = big ? dp(210) : tp(185), h = big ? dp(256) : tp(228);
            FrameLayout f = new FrameLayout(c);
            f.setContentDescription(name);
            f.setClickable(true);
            f.setOnClickListener(v -> {
                l.onClick(v);
                touched();
            });
            LinearLayout col = Ui.column(c);
            col.setGravity(Gravity.CENTER_HORIZONTAL);
            View main;
            int mh = big ? dp(66) : tp(58);
            if (text != null) {
                TextView tv = Ui.text(c, text, big ? 50 : ts(44), t.text, Ui.REGULAR);
                tv.setGravity(Gravity.CENTER);
                main = tv;
                col.addView(tv, new LayoutParams(-2, mh));
            } else {
                ImageView iv = Ui.icon(c, icon, t.text, 48);
                iv.setPadding(dp(4), dp(4), dp(4), dp(4));
                if (id.equals("seatR")) iv.setScaleX(-1f);   // sedile destro: icona specchiata (lato fisico)
                main = iv;
                col.addView(iv, new LayoutParams(mh, mh));
            }
            TextView nm = Ui.oneLine(Ui.text(c, name, big ? 22 : ts(20), t.text, Ui.REGULAR));
            nm.setGravity(Gravity.CENTER);
            col.addView(nm, Ui.margins(new LayoutParams(w - dp(10), -2), 0, dp(10), 0, 0));
            TextView st = Ui.oneLine(Ui.text(c, "", big ? 18 : ts(16), t.sub, Ui.REGULAR));
            st.setGravity(Gravity.CENTER);
            col.addView(st, Ui.margins(new LayoutParams(w - dp(10), -2), 0, dp(4), 0, 0));
            LinearLayout notches = Ui.row(c);
            if (!clima || id.equals("pedal")) {
                int n = id.equals("wheel") ? 1 : 3;
                for (int i = 0; i < n; i++) {
                    View d = new View(c);
                    notches.addView(d, Ui.margins(new LayoutParams(big ? dp(34) : tp(30), big ? dp(7) : tp(6)), i == 0 ? 0 : dp(7), 0, 0, 0));
                }
            }
            col.addView(notches, Ui.margins(new LayoutParams(-2, -2), 0, dp(14), 0, 0));
            FrameLayout.LayoutParams flp = new FrameLayout.LayoutParams(-2, -2, Gravity.CENTER);
            f.addView(col, flp);
            f.setTag(new Object[]{id, main, nm, st, notches});
            tiles.addView(f, Ui.margins(new LayoutParams(w, h), tileViews.isEmpty() ? 0 : dp(20), 0, 0, 0));
            tileViews.add(f);
        }

        void refresh(VehicleClient.State s) {
            if (drive) { refreshDrive(); return; }
            for (FrameLayout v : tileViews) {
                Object[] tag = (Object[]) v.getTag();
                String id = (String) tag[0];
                int state, level = -1;
                switch (id) {
                    case "ac": state = s.acOn; break;
                    case "auto": state = s.autoOn; break;
                    case "recirc": state = s.loopMode < 0 ? -1 : s.loopMode == 0 ? 1 : 0; break;
                    case "defrostF": state = s.defrostOn; break;
                    case "defrostR": state = s.rearDefrostOn; break;
                    case "blowerDir": state = s.blowerDir >= 0 ? 0 : -1; break;
                    case "ambient": state = s.ambtOn; break;
                    case "lka": state = s.lka; break;
                    case "opd": state = s.opd; break;
                    case "acc": state = s.accTja < 0 ? -1 : s.accTja == 4 ? 0 : 1; break;
                    case "pedal": state = s.pedal < 0 ? -1 : 0; level = pedalNotches(s.pedal); break;
                    case "wheel": state = s.wheelHeat; level = s.wheelHeat > 0 ? 1 : 0; break;
                    default:
                        level = id.equals("seatL") ? s.seatLeft : s.seatRight;
                        state = level < 0 ? -1 : level > 0 ? 1 : 0;
                }
                boolean on = state == 1;
                float rad = dp(big ? 24 : 20 * Ui.K);
                TextView nm = (TextView) tag[2], st = (TextView) tag[3];
                String stateText = state < 0 ? "—" : (id.equals("seatL") || id.equals("seatR")) && on ? L.f(R.string.tile_level, level)
                        : id.equals("ac") ? L.s(on ? R.string.tile_on_f : R.string.tile_off_f) : L.s(on ? R.string.tile_on_m : R.string.tile_off_m);
                if (state >= 0 && id.equals("recirc")) {
                    stateText = recircName(s.loopMode);
                    ((ImageView) tag[1]).setImageResource(recircRes(s.loopMode));
                }
                if (state >= 0 && id.equals("acc")) {
                    stateText = s.accTja == 4 ? L.s(R.string.tile_off_m) : accName(s.accTja);
                    ((TextView) tag[1]).setText(accName(s.accTja));
                }
                if (state >= 0 && id.equals("pedal")) stateText = pedalName(s.pedal);
                if (id.equals("blowerDir")) stateText = blowerDirName(s.blowerDir);
                if (id.equals("ambient")) stateText = s.ambtOn < 0 ? "—" : L.s(s.ambtOn == 1 ? R.string.tile_on_f : R.string.tile_off_f);
                st.setText(stateText);
                if (guida) {
                    // guida (LKA/OPD/ACC/pedale): grafica originale invariata, non è clima (punto 10 non la tocca)
                    v.setAlpha(state < 0 ? 0.45f : 1f);
                    android.graphics.drawable.GradientDrawable g = new android.graphics.drawable.GradientDrawable();
                    g.setCornerRadius(rad);
                    g.setColor(on ? t.text : t.chip);
                    int fg = on ? t.panel : t.text;
                    if (tag[1] instanceof TextView) ((TextView) tag[1]).setTextColor(fg);
                    else ((ImageView) tag[1]).setColorFilter(fg);
                    nm.setTextColor(fg);
                    st.setTextColor(on ? (t.panel & 0x00FFFFFF) | 0xB3000000 : t.sub);
                    LinearLayout notches = (LinearLayout) tag[4];
                    for (int i = 0; i < notches.getChildCount(); i++) {
                        notches.getChildAt(i).setBackground(Ui.round(i < level ? t.text : t.track, dp(3)));
                    }
                    v.setBackground(new android.graphics.drawable.RippleDrawable(
                            android.content.res.ColorStateList.valueOf(t.day ? 0x22000000 : 0x33FFFFFF), g, null));
                } else {
                    // Clima (ac/auto/recirc/sbrinamento) e Comfort (sedili/volante): colori ufficiali MG4 Clima 1.4.0.
                    // Clima = acceso (blu); Comfort = caldo (arancio) quando il riscaldamento è a un livello > 0.
                    // "caldo" (arancio): riscaldamenti e sbrinamento; "acceso" (blu): A/C, AUTO, ricircolo
                    boolean heatTile = id.equals("seatL") || id.equals("seatR") || id.equals("wheel") || id.equals("defrostF") || id.equals("defrostR");
                    int cs = state < 0 ? 3 : !on ? 0 : heatTile ? 2 : 1;
                    int fg = climaFg(cs);
                    v.setAlpha(1f);
                    android.graphics.drawable.GradientDrawable g = new android.graphics.drawable.GradientDrawable();
                    g.setCornerRadius(rad);
                    g.setColor(climaBg(cs));
                    if (cs == 1 || cs == 2) g.setStroke(dp(3), fg);
                    if (tag[1] instanceof TextView) ((TextView) tag[1]).setTextColor(fg);
                    else ((ImageView) tag[1]).setColorFilter(fg, android.graphics.PorterDuff.Mode.SRC_IN);
                    nm.setTextColor(t.text);
                    st.setTextColor(fg);
                    LinearLayout notches = (LinearLayout) tag[4];
                    for (int i = 0; i < notches.getChildCount(); i++) {
                        notches.getChildAt(i).setBackground(Ui.round(i < level ? fg : t.track, dp(3)));
                    }
                    v.setBackground(new android.graphics.drawable.RippleDrawable(
                            android.content.res.ColorStateList.valueOf(t.day ? 0x22000000 : 0x33FFFFFF), g, null));
                }
            }
        }

        private void addDriveTile(Context c, String mode, String label) {
            addTile(c, "mode_" + mode, label, 0, label, v -> {
                com.mg4.launcher.svc.DriveModeClient.set(getContext(), mode);
                if ("CUSTOM".equals(mode)) com.mg4.launcher.svc.DriveModeClient.setRegen(getContext(), "ONE_PEDAL");
                curMode = mode;
                refreshDrive();
                close();   // Calm Launcher: chiude subito dopo la scelta (niente attesa)
            });
        }

        private void refreshDrive() {
            float rad = dp(big ? 24 : 20 * Ui.K);
            for (FrameLayout v : tileViews) {
                Object[] tag = (Object[]) v.getTag();
                String id = (String) tag[0];
                boolean on = curMode != null && id.equals("mode_" + curMode);
                TextView nm = (TextView) tag[2], st = (TextView) tag[3];
                android.graphics.drawable.GradientDrawable g = new android.graphics.drawable.GradientDrawable();
                g.setCornerRadius(rad);
                g.setColor(on ? t.text : t.chip);
                int fg = on ? t.panel : t.text;
                if (tag[1] instanceof TextView) ((TextView) tag[1]).setTextColor(fg);
                nm.setTextColor(fg);
                st.setTextColor(fg);
                st.setText(on ? "\u25CF" : "");
                v.setAlpha(1f);
                v.setBackground(new android.graphics.drawable.RippleDrawable(
                        android.content.res.ColorStateList.valueOf(t.day ? 0x22000000 : 0x33FFFFFF), g, null));
            }
        }

        /** Riquadro centrato sopra il pulsante del gruppo (dentro lo schermo), punta sul pulsante, buco nello scuro. */
        private void place() {
            // 1.0.5: il pannello clima punta sul numero dei gradi (il pulsante clima dedicato non è più sulla barra)
            View anchor = drive ? carPanelView : guida ? guidaGroup
                    : clima ? (tempBoxView != null ? tempBoxView : climaGroup) : comfortGroup;
            if (anchor == null || barView == null || card.getWidth() == 0) return;
            int[] a = new int[2], root = new int[2], bar = new int[2];
            anchor.getLocationOnScreen(a);
            catcher.getLocationOnScreen(root);
            barView.getLocationOnScreen(bar);
            float ax = a[0] - root[0], ay = a[1] - root[1];
            catcher.hole.set(ax, ay, ax + anchor.getWidth(), ay + anchor.getHeight());
            float cx = ax + anchor.getWidth() / 2f;
            float x = Math.max(dp(20), Math.min(catcher.getWidth() - card.getWidth() - dp(20), cx - card.getWidth() / 2f));
            float y = bar[1] - root[1] - card.getHeight() - dp(20);
            card.setX(x);
            card.setY(y);
            arrow.setX(cx - arrow.getWidth() / 2f);
            arrow.setY(y + card.getHeight() - 1);
            card.setVisibility(VISIBLE);
            arrow.setVisibility(VISIBLE);
            catcher.invalidate();
        }

        void show() {
            host.overlay().addView(catcher, new FrameLayout.LayoutParams(-1, -1));
            touched();
        }

        void touched() {
            catcher.removeCallbacks(closer);
            catcher.postDelayed(closer, AUTO_CLOSE_MS);
        }

        void close() {
            catcher.removeCallbacks(closer);
            if (catcher.getParent() != null) ((ViewGroup) catcher.getParent()).removeView(catcher);
            if (popup == this) popup = null;
        }
    }

    private static String tempLabel(int v) {
        if (v <= VehicleClient.TEMP_MIN) return "LO";
        if (v >= VehicleClient.TEMP_MAX) return "HI";
        return v + "°";
    }

    private void changeTemp(int delta) {
        if (acTemp <= 0) acTemp = vehicle.last().acTemp;
        if (acTemp <= 0) return;
        acTemp = Math.max(VehicleClient.TEMP_MIN, Math.min(VehicleClient.TEMP_MAX, acTemp + delta));
        localTempUntil = SystemClock.uptimeMillis() + 4000;
        tempTv.setText(tempLabel(acTemp));
        vehicle.setDriverTemp(acTemp);
        host.guardClimateMenu();
    }

    private static String fanLabel(int v) {
        if (v == VehicleClient.FAN_AUTO) return "A";
        if (v <= 0) return "OFF";
        return String.valueOf(v);
    }

    /** Come l'originale: da spenta o automatico il primo tocco parte dal minimo/massimo. */
    private void changeFan(int delta) {
        // Clima spento: il primo tocco su ‹ › lo accende; i tocchi successivi cambiano la velocità.
        if (vehicle.last().hvacPower != 1) {
            vehicle.setHvacPower(true);
            host.guardClimateMenu();
            return;
        }
        if (fanLevel < 0) fanLevel = vehicle.last().fanLevel;
        int cur = fanLevel;
        int next;
        if (cur == VehicleClient.FAN_AUTO) next = delta > 0 ? fanMax : fanMax - 1;
        else if (cur <= 0) next = delta > 0 ? fanMin : 0;
        else next = cur + delta;
        if (next < fanMin) next = VehicleClient.FAN_OFF;
        if (next > fanMax) next = fanMax;
        if (next == cur) return;
        fanLevel = next;
        localFanUntil = SystemClock.uptimeMillis() + 4000;
        fanTv.setText(fanLabel(fanLevel));
        vehicle.setFanLevel(fanLevel);
        host.guardClimateMenu();
    }
}
