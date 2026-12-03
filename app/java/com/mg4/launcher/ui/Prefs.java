package com.mg4.launcher.ui;

import android.content.Context;
import android.content.SharedPreferences;

import java.util.HashSet;
import java.util.Set;

/** Impostazioni del launcher. */
public final class Prefs {
    public static final String[] CAR_COLORS = {
            "Arctic White", "Black Pearl", "Camden Grey", "Cosmic Silver",
            "Ealing Green", "Piccadilly Blue", "Dynamic Red", "Volcano Orange"};
    public static final int[] CAR_COLOR_VALUES = {
            0xFFE8E9E6, 0xFF202227, 0xFF5D6166, 0xFFA9ADB2,
            0xFF4C6A5A, 0xFF2E5597, 0xFFA5161E, 0xFFE1621F};
    /** Cerchi: nomi, immagini e grandezza rispetto ai 17" della foto. */
    public static final int[] WHEEL_NAMES = {com.mg4.launcher.R.string.wheel_16, com.mg4.launcher.R.string.wheel_17,
            com.mg4.launcher.R.string.wheel_18_lux, com.mg4.launcher.R.string.wheel_18_xpower};
    public static final int[] WHEEL_RES = {com.mg4.launcher.R.drawable.rim_nero16, com.mg4.launcher.R.drawable.rim_aero17,
            com.mg4.launcher.R.drawable.rim_luxury18, com.mg4.launcher.R.drawable.rim_xpower18};
    public static final float[] WHEEL_SCALE = {0.95f, 1f, 1.06f, 1.06f};
    /** I cerchi della foto dell'auto (di serie): non si ridisegnano. */
    public static final int WHEEL_PHOTO = 1;
    public static final String THEME_AUTO = "auto", THEME_NIGHT = "notte", THEME_DAY = "giorno";
    public static final String THEME_CALM_NIGHT = "calmNotte";   // Calm Launcher: tema Calm Dark

    private final SharedPreferences sp;

    // Calm Launcher: server musica diretto (Navidrome/Subsonic)
    public String musicUrl() { return sp.getString("msUrl", ""); }
    public void setMusicUrl(String v) { sp.edit().putString("msUrl", v == null ? "" : v.trim()).apply(); }
    public String musicUser() { return sp.getString("msUser", ""); }
    public void setMusicUser(String v) { sp.edit().putString("msUser", v == null ? "" : v.trim()).apply(); }
    public String musicPass() { return sp.getString("msPass", ""); }
    public void setMusicPass(String v) { sp.edit().putString("msPass", v == null ? "" : v).apply(); }
    public boolean musicDirect() { return !musicUrl().isEmpty() && !musicUser().isEmpty(); }

    // calm.126: invio log al server di Sam (funziona sul 4G instradato via Cina, dove GitHub è bloccato).
    // L'URL è l'endpoint che riceve i log; la chiave è un segreto condiviso col ricevitore.
    public String logServerUrl() { return sp.getString("logSrvUrl", ""); }
    public void setLogServerUrl(String v) { sp.edit().putString("logSrvUrl", v == null ? "" : v.trim()).apply(); }
    public String logServerKey() { return sp.getString("logSrvKey", ""); }
    public void setLogServerKey(String v) { sp.edit().putString("logSrvKey", v == null ? "" : v.trim()).apply(); }

    // calm.129: SPECCHIO del video CarPlay reale sul quadro (sperimentale). Se ON, il quadro mostra la cattura
    // dello schermo principale (mappa CarPlay) invece della mappa ricostruita. Ritaglio in percentuali.
    public boolean clusterMirror() { return sp.getBoolean("clusterMirror", false); }
    public void setClusterMirror(boolean v) { sp.edit().putBoolean("clusterMirror", v).apply(); }

    /** calm.130: alimenta il cruscotto NATIVO con le svolte CarPlay (via adattatore SAIC), niente nostra Presentation. */
    public boolean clusterFeed() { return sp.getBoolean("clusterFeed", true); }
    public void setClusterFeed(boolean v) { sp.edit().putBoolean("clusterFeed", v).apply(); }
    public int mirrorL() { return sp.getInt("mirrorL", 0); }
    public int mirrorT() { return sp.getInt("mirrorT", 0); }
    public int mirrorR() { return sp.getInt("mirrorR", 100); }
    public int mirrorB() { return sp.getInt("mirrorB", 100); }
    public void setMirrorCrop(int l, int t, int r, int b) { sp.edit().putInt("mirrorL", l).putInt("mirrorT", t).putInt("mirrorR", r).putInt("mirrorB", b).apply(); }

    // Calm Launcher: riprendi lo schermo se DiPlay lo occupa nei primi 30s dall'avvio
    public boolean reclaimScreen() { return sp.getBoolean("reclaimScreen", true); }

    /** Accende l'hotspot dell'auto all'avvio (per far collegare DiPlay/CarPlay wireless al telefono). */
    public boolean carHotspot() { return sp.getBoolean("carHotspot", true); }
    // DiPlay cluster look (written to the shared config the grey build reads)
    public int clusterColour() { return sp.getInt("clusterColour", 30); }   // 0..100 saturation kept
    public int clusterDim()    { return sp.getInt("clusterDim", 60); }       // 0..100 brightness
    public void setClusterColour(int v) { sp.edit().putInt("clusterColour", Math.max(0, Math.min(100, v))).apply(); }
    public void setClusterDim(int v)    { sp.edit().putInt("clusterDim", Math.max(0, Math.min(100, v))).apply(); }
    // Home: live map as full-screen background (default off = current panel layout)
    public boolean mapBackground() { return sp.getBoolean("mapBackground", false); }
    public void setMapBackground(boolean v) { sp.edit().putBoolean("mapBackground", v).apply(); }

    // Soppressione del pop-up clima di sistema ("hvac page") su qualunque app, non solo su MG4 Clima/launcher.
    public boolean hvacPopupSuppress() { return sp.getBoolean("hvacPopupSuppress", true); }
    public void setHvacPopupSuppress(boolean v) { sp.edit().putBoolean("hvacPopupSuppress", v).apply(); }

    // Tasti media del joystick al volante inoltrati alla sessione attiva (CarPlay, DiPlay, terze parti).
    public boolean joystickMedia() { return sp.getBoolean("joystickMedia", true); }
    public void setJoystickMedia(boolean v) { sp.edit().putBoolean("joystickMedia", v).apply(); }

    // calm.150: riproduzione continua — a fine album/elenco passa al prossimo. Attiva di default.
    public boolean continuousPlay() { return sp.getBoolean("continuousPlay", true); }
    public void setContinuousPlay(boolean v) { sp.edit().putBoolean("continuousPlay", v).apply(); }

    // 1.0.5: controllo aggiornamenti DiPlay — spento di default.
    public boolean diplayUpdateCheck() { return sp.getBoolean("diplayUpdateCheck", true); }
    public void setDiplayUpdateCheck(boolean v) { sp.edit().putBoolean("diplayUpdateCheck", v).apply(); }
    // 1.0.6: instradamento del microfono per DiPlay (parametro VR della chip audio). Acceso di default.
    public boolean diplayMicFix() { return sp.getBoolean("diplayMicFix", true); }
    public void setDiplayMicFix(boolean v) { sp.edit().putBoolean("diplayMicFix", v).apply(); }

    // 1.0.5: animazioni morbide (dissolvenze, micro-rimbalzo tocco, comparsa finestre) — accese di default.
    public boolean smoothAnim() { return sp.getBoolean("smoothAnim", true); }
    public void setSmoothAnim(boolean v) { sp.edit().putBoolean("smoothAnim", v).apply(); }

    // 1.0.5: cosa mostrare sulla pagina "solo mappa" (mappa a sfondo) — orologio e data, accesi di default.
    public boolean mapClock() { return sp.getBoolean("mapClock", true); }
    public void setMapClock(boolean v) { sp.edit().putBoolean("mapClock", v).apply(); }
    public boolean mapDate() { return sp.getBoolean("mapDate", true); }
    public void setMapDate(boolean v) { sp.edit().putBoolean("mapDate", v).apply(); }
    public void setReclaimScreen(boolean v) { sp.edit().putBoolean("reclaimScreen", v).apply(); }

    public Prefs(Context c) {
        sp = c.getSharedPreferences("mg4launcher", Context.MODE_PRIVATE);
    }

    private static Prefs sInstance;
    public static Prefs get(Context c) {
        if (sInstance == null) sInstance = new Prefs(c.getApplicationContext());
        return sInstance;
    }

    // 1.0.5: dashcam incidenti (app 360 com.drivehub.kamera)
    public boolean dashcamAutoUpload() { return sp.getBoolean("dashcamAutoUpload", false); }
    public void setDashcamAutoUpload(boolean v) { sp.edit().putBoolean("dashcamAutoUpload", v).apply(); }
    public String dashcamFolder() { return sp.getString("dashcamFolder", ""); }   // vuoto = Download/dashcam
    public void setDashcamFolder(String v) { sp.edit().putString("dashcamFolder", v == null ? "" : v).apply(); }

    public int carColorIndex() {
        return Math.max(0, Math.min(CAR_COLORS.length - 1, sp.getInt("carColor", 5)));
    }

    public void setCarColorIndex(int i) {
        sp.edit().putInt("carColor", i).apply();
    }

    public int wheelIndex() {
        return Math.max(0, Math.min(WHEEL_RES.length - 1, sp.getInt("cerchi", WHEEL_PHOTO)));
    }

    public void setWheelIndex(int i) {
        sp.edit().putInt("cerchi", i).apply();
    }

    public boolean blackRoof() {
        return sp.getBoolean("blackRoof", true);
    }

    public void setBlackRoof(boolean b) {
        sp.edit().putBoolean("blackRoof", b).apply();
    }

    public String themeMode() {
        return sp.getString("theme", THEME_AUTO);
    }

    public void setThemeMode(String m) {
        sp.edit().putString("theme", m).apply();
    }

    public boolean isCalm() {
        return THEME_CALM_NIGHT.equals(themeMode());
    }

    /** Calm Launcher: suoni soft su tutti i tasti (pacchetto Pacely). Acceso di default. */
    public boolean calmSounds() {
        return sp.getBoolean("calmSounds", true);
    }

    public void setCalmSounds(boolean b) {
        sp.edit().putBoolean("calmSounds", b).apply();
    }

    /** Calm Launcher: alone colorato sul bordo per la modalita' di guida. 0 spento, 1 fisso, 2 animato. */
    public int glowMode() {
        return Math.max(0, Math.min(4, sp.getInt("driveGlow", 1)));
    }

    public boolean showOnline() { return sp.getBoolean("showOnline", false); }      // Amazon/online nascosto di default
    public void setShowOnline(boolean b) { sp.edit().putBoolean("showOnline", b).apply(); }
    public boolean standbyClock() { return sp.getBoolean("standbyClock", true); }
    public void setStandbyClock(boolean b) { sp.edit().putBoolean("standbyClock", b).apply(); }
    public int standbyStyle() { return Math.max(0, Math.min(3, sp.getInt("standbyStyle", 0))); }   // 0 grande 1 digitale 2 minimale 3 combo
    public void setStandbyStyle(int i) { sp.edit().putInt("standbyStyle", Math.max(0, Math.min(3, i))).apply(); }
    public int standbyMins() { return Math.max(0, Math.min(2, sp.getInt("standbyMins", 1))); }   // 0=2min 1=5min 2=10min
    public void setStandbyMins(int i) { sp.edit().putInt("standbyMins", Math.max(0, Math.min(2, i))).apply(); }
    public boolean nightDim() { return sp.getBoolean("nightDim", false); }
    public boolean resumeMedia() { return sp.getBoolean("resumeMedia", false); }           // riprende l'ultima sorgente all'avvio
    public void setResumeMedia(boolean b) { sp.edit().putBoolean("resumeMedia", b).apply(); }
    public boolean liveMap() { return sp.getBoolean("liveMap", false); }                 // mappa dal vivo "dove siamo" (sperimentale)
    public void setLiveMap(boolean b) { sp.edit().putBoolean("liveMap", b).apply(); }
    // calm.109 (TEST): mappa dal vivo sul QUADRO (secondo display). Spenta di default: DiPlay resta il ripiego.
    public boolean clusterMap() { return sp.getBoolean("clusterMap", false); }
    public void setClusterMap(boolean b) { sp.edit().putBoolean("clusterMap", b).apply(); }
    // calm.113: posizione del PALLINO nel buco visibile del quadro (il quadro disegna i suoi strumenti sopra la
    // mappa e ne rivela solo un riquadro, a destra). 0..100 (X: 64 = verso destra, Y: 48). Si tara una volta da fermi.
    public int clusterPosX() { return Math.max(0, Math.min(100, sp.getInt("clusterPosX", 76))); }   // calm.116: default tarato da Sam (buco visibile del quadro)
    public int clusterPosY() { return Math.max(0, Math.min(100, sp.getInt("clusterPosY", 55))); }
    public void setClusterPosX(int v) { sp.edit().putInt("clusterPosX", Math.max(0, Math.min(100, v))).apply(); }
    public void setClusterPosY(int v) { sp.edit().putInt("clusterPosY", Math.max(0, Math.min(100, v))).apply(); }
    // calm.113: mappa del quadro orientata verso la direzione di marcia (heading-up). Accesa di default.
    public boolean clusterHeading() { return sp.getBoolean("clusterHeading", true); }
    public void setClusterHeading(boolean b) { sp.edit().putBoolean("clusterHeading", b).apply(); }

    // calm.113: fascia "prossima manovra" dal feed CarPlay (Apple/Google) sulla mappa del quadro
    public boolean clusterTurn() { return sp.getBoolean("clusterTurn", true); }
    public void setClusterTurn(boolean b) { sp.edit().putBoolean("clusterTurn", b).apply(); }

    // calm.115: nascondi i pulsanti Mappa/Media/CarPlay in basso (il CarPlay via cavo ha la sua icona nella barra)
    public boolean hideSwitchTabs() { return sp.getBoolean("hideSwitchTabs", false); }
    public void setHideSwitchTabs(boolean b) { sp.edit().putBoolean("hideSwitchTabs", b).apply(); }

    // calm.117: regolazione dello zoom smart della mappa (-2 = più lontano … 0 = tarato … +2 = più vicino)
    public int mapZoomBias() { return Math.max(-2, Math.min(2, sp.getInt("mapZoomBias", 0))); }
    public void setMapZoomBias(int v) { sp.edit().putInt("mapZoomBias", Math.max(-2, Math.min(2, v))).apply(); }
    public void setNightDim(boolean b) { sp.edit().putBoolean("nightDim", b).apply(); }

    public int glowIntensity() { return Math.max(0, Math.min(2, sp.getInt("glowIntensity", 1))); }      // 0 soft, 1 medio, 2 brillante
    public void setGlowIntensity(int i) { sp.edit().putInt("glowIntensity", Math.max(0, Math.min(2, i))).apply(); }
    public int glowFadeSpeed() { return Math.max(0, Math.min(2, sp.getInt("glowFadeSpeed", 1))); }         // 0 lento, 1 medio, 2 veloce
    public void setGlowFadeSpeed(int i) { sp.edit().putInt("glowFadeSpeed", Math.max(0, Math.min(2, i))).apply(); }

    public void setGlowMode(int i) {
        sp.edit().putInt("driveGlow", i).apply();
    }

    // --- app installate nascoste dalla griglia ---

    public Set<String> hiddenApps() {
        return new HashSet<>(sp.getStringSet("hiddenApps", new HashSet<>()));
    }

    public void setAppHidden(String key, boolean hide) {
        Set<String> s = hiddenApps();
        if (hide) s.add(key);
        else s.remove(key);
        sp.edit().putStringSet("hiddenApps", s).apply();
    }

    // --- aggiornamenti da GitHub ---
    public static final String DEFAULT_REPO = "Samfox84/mg4-calm-launcher";
    /** Nomi precedenti del repository (rinominato): si passa da soli al nuovo. */
    private static final String[] OLD_REPOS = {"ernestomicco2026-cell/mg4-launcher", "ernestomicco2026-cell/Mg4-Launcher-SW168"};

    public String updateRepo() {
        String r = sp.getString("ghRepo", DEFAULT_REPO);
        for (String old : OLD_REPOS) {
            if (old.equalsIgnoreCase(r)) {
                sp.edit().putString("ghRepo", DEFAULT_REPO).apply();
                return DEFAULT_REPO;
            }
        }
        return r;
    }

    public void setUpdateRepo(String r) {
        sp.edit().putString("ghRepo", r == null || r.trim().isEmpty() ? DEFAULT_REPO : r.trim()).apply();
    }

    /** Token GitHub di sola lettura: serve perché il repository è privato. */
    public String githubToken() {
        return sp.getString("ghToken", "");
    }

    public void setGithubToken(String tok) {
        sp.edit().putString("ghToken", tok == null ? "" : tok.trim()).apply();
    }

    // --- navigatore predefinito: "auto" (telefono se collegato, altrimenti MG), "mg", "phone" o nome pacchetto ---
    public static final String NAV_AUTO = "auto", NAV_MG = "mg", NAV_PHONE = "phone";

    public String navApp() {
        // 1.0.4 (issue #27): predefinita la navigazione MG
        return sp.getString("navApp", NAV_MG);
    }

    public void setNavApp(String v) {
        sp.edit().putString("navApp", v).apply();
    }

    // --- lingua: "auto" (lingua di sistema) o codice (it, en, es, de, pt, fr, tr) ---
    public String language() {
        return sp.getString("language", com.mg4.launcher.L.AUTO);
    }

    public void setLanguage(String code) {
        sp.edit().putString("language", code).apply();
    }

    // --- visualizzazione ---
    public boolean socDecimals() {
        return sp.getBoolean("socDecimals", false);
    }

    public void setSocDecimals(boolean b) {
        sp.edit().putBoolean("socDecimals", b).apply();
    }

    /** 0.9: percentuale della batteria in grande e autonomia accanto alla barra (km e % invertiti). */
    public boolean socBig() {
        return sp.getBoolean("socBig", false);
    }

    public void setSocBig(boolean b) {
        sp.edit().putBoolean("socBig", b).apply();
    }

    public boolean showTpms() {
        return sp.getBoolean("showTpms", true);
    }

    public void setShowTpms(boolean b) {
        sp.edit().putBoolean("showTpms", b).apply();
    }

    /** Popup discreto quando su GitHub c'è una versione nuova. */
    public boolean updatePopup() {
        return sp.getBoolean("updatePopup", true);
    }

    /** Ultima versione per cui è stato premuto "Più tardi": per quella il popup non ricompare. */
    public String dismissedUpdate() {
        return sp.getString("dismissedUpdate", "");
    }

    public void setDismissedUpdate(String tag) {
        sp.edit().putString("dismissedUpdate", tag == null ? "" : tag).apply();
    }

    /** Dimensione dei comandi: 0 Normale, 1 Grande, 2 Molto grande. */
    public static final float[] UI_SCALES = {1f, 1.15f, 1.3f};

    public int uiScale() {
        return Math.max(0, Math.min(2, sp.getInt("dimensioneComandi", 1)));
    }

    public void setUiScale(int i) {
        sp.edit().putInt("dimensioneComandi", i).apply();
    }

    /** Dimensione della schermata App (icone e testo): 0 Normale, 1 Grande, 2 Molto grande (1.x). */
    public static final float[] APPS_SCALES = {1f, 1.25f, 1.5f};

    public int appsScale() {
        return Math.max(0, Math.min(2, sp.getInt("dimensioneApp", 1)));
    }

    public void setAppsScale(int i) {
        sp.edit().putInt("dimensioneApp", i).apply();
    }

    public float appsScaleFactor() {
        return APPS_SCALES[appsScale()];
    }

    public float uiScaleFactor() {
        return UI_SCALES[uiScale()];
    }

    /** Posizione di guida: "auto" (come l'auto), "left", "right". */
    public static final String DRIVE_AUTO = "auto", DRIVE_LEFT = "left", DRIVE_RIGHT = "right";

    public String driveSide() {
        String v = sp.getString("posizioneGuida", DRIVE_AUTO);
        return DRIVE_LEFT.equals(v) || DRIVE_RIGHT.equals(v) ? v : DRIVE_AUTO;
    }

    public void setDriveSide(String v) {
        sp.edit().putString("posizioneGuida", v).apply();
    }

    /** Temperatura interna sotto quella esterna (spenta di default: molte auto non la forniscono). */
    public boolean showInsideTemp() {
        return sp.getBoolean("showInsideTemp", false);
    }

    public void setShowInsideTemp(boolean b) {
        sp.edit().putBoolean("showInsideTemp", b).apply();
    }

    /** True se l'auto non fornisce la temperatura interna (l'opzione allora si nasconde). */
    public boolean insideTempMissing() {
        return sp.getBoolean("tempInternaAssente", false);
    }

    /**
     * 1.0.3: temperatura interna Automatico (solo se l'auto la fornisce) / Mostra (anche "--") / Nascondi.
     * Chi aveva acceso l'interruttore della 1.0.2 passa ad Automatico, chi non l'aveva toccato resta con Nascondi.
     */
    public String insideTempMode() {
        String v = sp.getString("tempInternaModo", null);
        if (LIMIT_AUTO.equals(v) || LIMIT_SHOW.equals(v) || LIMIT_HIDE.equals(v)) return v;
        return sp.getBoolean("showInsideTemp", false) ? LIMIT_AUTO : LIMIT_HIDE;
    }

    public void setInsideTempMode(String v) {
        sp.edit().putString("tempInternaModo", v).apply();
    }

    // --- novità 0.8.0 ---

    /** Data tra l'autonomia e l'ora (spenta di default). */
    public boolean showDate() {
        return sp.getBoolean("mostraData", false);
    }

    public void setShowDate(boolean b) {
        sp.edit().putBoolean("mostraData", b).apply();
    }

    /** Unità della pressione pneumatici: "auto" (come il quadro), "bar", "kpa", "psi". */
    public static final String TYRE_AUTO = "auto", TYRE_BAR = "bar", TYRE_KPA = "kpa", TYRE_PSI = "psi";

    public String tyreUnit() {
        String v = sp.getString("unitaPressione", TYRE_AUTO);
        return TYRE_BAR.equals(v) || TYRE_KPA.equals(v) || TYRE_PSI.equals(v) ? v : TYRE_AUTO;
    }

    public void setTyreUnit(String v) {
        sp.edit().putString("unitaPressione", v).apply();
    }

    /** Pulsanti di ricarica sotto l'auto (spenti di default: lo spazio va all'auto). */
    public boolean chargeButtons() {
        return sp.getBoolean("pulsantiRicarica", false);
    }

    public void setChargeButtons(boolean b) {
        sp.edit().putBoolean("pulsantiRicarica", b).apply();
    }

    /** Pulsante retronebbia nella barra (acceso di default; si spegne se l'auto ha già il tasto fisico). */
    /** 1.0.5 (issue SWI132 #4): riquadro auto nel pannello sinistro (predefinito: mostrato). */
    public boolean carPanel() {
        return sp.getBoolean("riquadroAuto", true);
    }

    public void setCarPanel(boolean b) {
        sp.edit().putBoolean("riquadroAuto", b).apply();
    }

    public static final String SIDE_CLOCK = "orologio", SIDE_MAP = "mappa", SIDE_MEDIA = "media", SIDE_PHONE = "telefono";

    /** 1.0.5: cosa mostrare al posto dell'auto quando il riquadro auto è nascosto. */
    public String sideWidget() {
        return sp.getString("widgetSinistra", SIDE_CLOCK);
    }

    public void setSideWidget(String s) {
        sp.edit().putString("widgetSinistra", s).apply();
    }

    /** 1.0.5 (sperimentale): navigatore in finestra nel pannello mappe. Calm Launcher: acceso di default (si autodisattiva se il navigatore manca o Android rifiuta). */
    public boolean mapPanelWindow() {
        return sp.getBoolean("pannelloMappeFinestra", true);
    }

    public void setMapPanelWindow(boolean b) {
        sp.edit().putBoolean("pannelloMappeFinestra", b).apply();
    }

    /** 1.0.5: Android ha rifiutato il navigatore in finestra su questa auto: l'opzione non compare più. */
    public boolean pipRefused() {
        return sp.getBoolean("pipRifiutata", false);
    }

    public void setPipRefused(boolean b) {
        sp.edit().putBoolean("pipRifiutata", b).apply();
    }

    /** 1.0.5: pulsante "Spegni la vettura" nella barra in basso (predefinito: spento). */
    public boolean powerButton() {
        return sp.getBoolean("pulsanteSpegni", false);
    }

    public void setPowerButton(boolean b) {
        sp.edit().putBoolean("pulsanteSpegni", b).apply();
    }

    public boolean showRearFog() {
        return sp.getBoolean("mostraRetronebbia", true);
    }

    public void setShowRearFog(boolean b) {
        sp.edit().putBoolean("mostraRetronebbia", b).apply();
    }

    /** Barra in basso grande (150 px, pulsanti 120 px); senza mini player. */
    public boolean bigBar() {
        return sp.getBoolean("barraGrande", true);
    }

    public void setBigBar(boolean b) {
        sp.edit().putBoolean("barraGrande", b).apply();
    }

    /** 0.8.2: A/C, AUTO e ricircolo in "Clima", sedili e volante in "Comfort" (un pulsante per gruppo). */
    public boolean groupedButtons() {
        return sp.getBoolean("pulsantiRaggruppati", true);
    }

    public void setGroupedButtons(boolean b) {
        sp.edit().putBoolean("pulsantiRaggruppati", b).apply();
    }

    /** 0.8.2: pulsanti LKA e OPD nella barra (se l'auto li ha). */
    public boolean showAssist() {
        return sp.getBoolean("mostraAssistenza", true);
    }

    public void setShowAssist(boolean b) {
        sp.edit().putBoolean("mostraAssistenza", b).apply();
    }

    /** Secondi dopo l'accensione per premere Home da soli: 0 = spento, 5/10/15/20/30. */
    public static final int[] AUTO_HOME_SECONDS = {0, 5, 10, 15, 20, 30};

    public int autoHomeSeconds() {
        return autoHomeSeconds(sp);
    }

    public static int autoHomeSeconds(SharedPreferences sp) {
        int v = sp.getInt("premiHomeSecondi", 0);
        for (int s : AUTO_HOME_SECONDS) if (s == v) return v;
        return 0;
    }

    public void setAutoHomeSeconds(int s) {
        sp.edit().putInt("premiHomeSecondi", s).apply();
    }

    // --- 1.0.0 ---

    /** Unità delle distanze: "auto" (come il quadro), "km", "mi". */
    public static final String DIST_AUTO = "auto", DIST_KM = "km", DIST_MI = "mi";

    public String distUnit() {
        String v = sp.getString("unitaDistanza", DIST_AUTO);
        return DIST_KM.equals(v) || DIST_MI.equals(v) ? v : DIST_AUTO;
    }

    public void setDistUnit(String v) {
        sp.edit().putString("unitaDistanza", v).apply();
    }

    /** Tasto 360 della barra: "" predefinito, "orig", "mg4", "app:<pacchetto>", "nascosto". */
    public static final String CAM_ORIGINAL = "orig", CAM_MG4 = "mg4", CAM_APP = "app:", CAM_HIDDEN = "nascosto";

    public String cam360() {
        return sp.getString("tasto360", "");
    }

    public void setCam360(String v) {
        sp.edit().putString("tasto360", v == null ? "" : v).apply();
    }

    // --- 1.0.2 ---

    /** Dopo la retromarcia si riapre l'app che era davanti (CarPlay, Android Auto, navigatore...). Attivo di default. */
    public boolean retroReturn() {
        return sp.getBoolean("retroRitorno", true);
    }

    public void setRetroReturn(boolean b) {
        sp.edit().putBoolean("retroRitorno", b).apply();
    }

    /** Limite di ricarica: "auto" (solo se l'auto lo supporta), "mostra", "nascondi". */
    public static final String LIMIT_AUTO = "auto", LIMIT_SHOW = "mostra", LIMIT_HIDE = "nascondi";

    public String chargeLimitMode() {
        String v = sp.getString("limiteRicarica", LIMIT_AUTO);
        return LIMIT_SHOW.equals(v) || LIMIT_HIDE.equals(v) ? v : LIMIT_AUTO;
    }

    public void setChargeLimitMode(String v) {
        sp.edit().putString("limiteRicarica", v).apply();
    }

    // --- 1.0.3 ---

    /**
     * 1.0.4 (issue #28): sorgenti audio da mostrare. Si salvano quelle NASCOSTE (così le sorgenti nuove compaiono da
     * sole); predefinito: nessuna nascosta. CarPlay e Android Auto non si nascondono.
     */
    public boolean sourceShown(int src) {
        return !("," + sp.getString("sorgentiNascoste", "") + ",").contains("," + src + ",");
    }

    public void setSourceShown(int src, boolean shown) {
        java.util.LinkedHashSet<String> set = new java.util.LinkedHashSet<>();
        for (String x : sp.getString("sorgentiNascoste", "").split(",")) if (!x.trim().isEmpty()) set.add(x.trim());
        if (shown) set.remove(String.valueOf(src));
        else set.add(String.valueOf(src));
        sp.edit().putString("sorgentiNascoste", android.text.TextUtils.join(",", set)).apply();
    }

    /** 1.0.4 (punto F): animazione di ricarica (predefinito: attiva). */
    public boolean chargeAnim() {
        return sp.getBoolean("animazioneRicarica", true);
    }

    public void setChargeAnim(boolean on) {
        sp.edit().putBoolean("animazioneRicarica", on).apply();
    }

    /** Ordine in alto nel riquadro destro: false = sorgenti poi Mappa/Media (attuale, predefinito), true = scambiato. */
    public boolean topSwapped() {
        return sp.getBoolean("ordineAltoScambiato", false);
    }

    public void setTopSwapped(boolean b) {
        sp.edit().putBoolean("ordineAltoScambiato", b).apply();
    }

    /** Riquadro in basso accanto al clima: "media" (come prima, predefinito), "telefono" (preferiti), "app" (scorciatoie). */
    public static final String TILE_MEDIA = "media", TILE_PHONE = "telefono", TILE_APPS = "app";
    public static final int TILE_MAX = 6;

    public String tileMode() {
        String v = sp.getString("riquadroBasso", TILE_MEDIA);
        return TILE_PHONE.equals(v) || TILE_APPS.equals(v) ? v : TILE_MEDIA;
    }

    public void setTileMode(String v) {
        sp.edit().putString("riquadroBasso", v).apply();
    }

    /** Preferiti telefono scelti dall'utente (nome, numero), al massimo 6. Restano solo sull'auto, mai nei log. */
    public java.util.List<String[]> tileContacts() {
        java.util.List<String[]> out = new java.util.ArrayList<>();
        for (String line : sp.getString("riquadroContatti", "").split("\n")) {
            int tab = line.indexOf('\t');
            if (tab <= 0 || tab == line.length() - 1) continue;
            out.add(new String[]{line.substring(0, tab), line.substring(tab + 1)});
            if (out.size() == TILE_MAX) break;
        }
        return out;
    }

    public void setTileContacts(java.util.List<String[]> list) {
        StringBuilder sb = new StringBuilder();
        for (String[] c : list) {
            if (sb.length() > 0) sb.append('\n');
            sb.append(c[0].replace('\t', ' ').replace('\n', ' ')).append('\t').append(c[1]);
        }
        sp.edit().putString("riquadroContatti", sb.toString()).apply();
    }

    /** Scorciatoie app del riquadro (pacchetti), al massimo 6. */
    public java.util.List<String> tileApps() {
        java.util.List<String> out = new java.util.ArrayList<>();
        for (String p : sp.getString("riquadroApp", "").split(",")) if (!p.trim().isEmpty() && out.size() < TILE_MAX) out.add(p.trim());
        return out;
    }

    public void setTileApps(java.util.List<String> pkgs) {
        sp.edit().putString("riquadroApp", android.text.TextUtils.join(",", pkgs)).apply();
    }

    /** Pulsante in alto a destra del riquadro: "proiezione" (CarPlay/Android Auto, di default), "app:<pacchetto>", "nessuno". */
    public static final String TOP_PROJECTION = "proiezione", TOP_APP = "app:", TOP_NONE = "nessuno";

    public String topButton() {
        String v = sp.getString("pulsanteAltoDestra", TOP_PROJECTION);
        return TOP_NONE.equals(v) || v.startsWith(TOP_APP) ? v : TOP_PROJECTION;
    }

    public void setTopButton(String v) {
        sp.edit().putString("pulsanteAltoDestra", v == null ? TOP_PROJECTION : v).apply();
    }

    /** Accesso diretto alle impostazioni (per i servizi in svc/ che salvano il proprio stato). */
    public SharedPreferences raw() {
        return sp;
    }

    /** Ultima versione per cui è stato mostrato il popup "Novità". */
    public String newsShownFor() {
        return sp.getString("novitaVersione", "");
    }

    public void setNewsShownFor(String v) {
        sp.edit().putString("novitaVersione", v).apply();
    }

    // 1.0.7: banner WhatsApp con lettura ad alta voce al tocco
    public boolean waReadAloud() { return sp.getBoolean("waReadAloud", false); }
    public void setWaReadAloud(boolean v) { sp.edit().putBoolean("waReadAloud", v).apply(); }
}
