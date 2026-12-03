package com.mg4.launcher.ui;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import com.mg4.launcher.L;
import com.mg4.launcher.R;
import com.mg4.launcher.svc.CarFeatures;
import com.mg4.launcher.svc.Diag;
import com.mg4.launcher.svc.LogUploader;
import com.mg4.launcher.svc.Updater;

/**
 * Impostazioni a schermo intero: menu delle sezioni a sinistra (a destra con la guida a destra), contenuto della
 * sezione dall'altra parte, versione e stato degli aggiornamenti sempre visibili in fondo al menu.
 * Interruttori e pulsanti seguono "Dimensione comandi" (Ui.K).
 */
public final class SettingsView extends FrameLayout {

    public interface Host {
        void closeSettings();

        void settingsChanged(boolean rebuild);

        void openOriginalHome();

        /** Riavvia DiPlay per applicare il nuovo filtro del cruscotto. */
        void reconnectDiplay();

        Updater updater();

        LogUploader logs();

        /** La lingua è cambiata: ricostruire tutta l'interfaccia. */
        void languageChanged();

        /** 1.0.0 (punto 8): elenco delle app installate, per scegliere cosa apre il tasto 360. */
        java.util.List<com.mg4.launcher.apps.AppCatalog.App> allLaunchableApps();

        /** 1.0.4: app installate che gestiscono la navigazione (per "App di navigazione"). */
        java.util.List<com.mg4.launcher.apps.AppCatalog.App> navCandidateApps();

        /** 1.0.4: prova dell'animazione di ricarica sulla home. */
        void testChargeAnimation();

        /** 1.0.5: servizio veicolo (Spegni la vettura). */
        com.mg4.launcher.svc.VehicleClient vehicle();

        /** calm.20: anteprima orologio standby e prova riduzione notturna. */
        void previewStandby();

        void testNightDim();
    }

    // 1.0.0 (punto 11): 7 sezioni nello stesso ordine su tutte le versioni - Auto, Home, Barra e pulsanti,
    // Radio e loghi, Aspetto, Avvio e app, Sistema. SEC_DRIVE è stato rinominato SEC_LAUNCH (ora "Avvio e app":
    // il lato guida si è spostato in Auto, i loghi radio si sono spostati qui sotto in SEC_LOGOS).
    public static final int SEC_CAR = 0, SEC_HOME = 1, SEC_DATA = 2, SEC_MEDIA = 3, SEC_BAR = 4, SEC_LOGOS = 5, SEC_LOOK = 6, SEC_LAUNCH = 7, SEC_SYSTEM = 8, SEC_CLUSTER = 9;

    /** Sezione da mostrare alla prossima apertura (es. Sistema dal popup degli aggiornamenti). */
    public static void openAt(int s) {
        section = s;
    }
    private static final int[] SEC_ICON = {R.drawable.ic_car, R.drawable.ic_home, R.drawable.ic_chart, R.drawable.ic_nav, R.drawable.ic_buttons, R.drawable.ic_radio, R.drawable.ic_palette, R.drawable.ic_play, R.drawable.ic_gear, R.drawable.ic_nav};
    private static final int[] SEC_NAME = {R.string.sec_car, R.string.sec_home, R.string.sec_data, R.string.sec_media, R.string.sec_bar, R.string.sec_logos, R.string.sec_look, R.string.sec_launch, R.string.sec_system, R.string.sec_cluster};
    private static final int[] SEC_SUB = {R.string.sec_car_sub, R.string.sec_home_sub, R.string.sec_data_sub, R.string.sec_media_sub, R.string.sec_bar_sub, R.string.sec_logos_sub, R.string.sec_look_sub, R.string.sec_launch_sub, R.string.sec_system_sub, R.string.sec_cluster_sub};
    /** Spazio in alto a sinistra per la spia luci del sistema (come nella home). */
    private static final int SYSTEM_LIGHT_INSET = 64;
    private static final long QUIET_CHECK_MS = 30 * 60_000L;

    /** Sezione aperta: resta la stessa quando la schermata si ricostruisce (tema, lingua, dimensione…). */
    private static int section = SEC_CAR;
    /** Ultimo risultato del controllo aggiornamenti, condiviso tra le aperture. */
    private static Updater.Release lastRelease;
    private static long lastQuietCheck;
    private static String lastStatus;
    /** Ultimo esito del controllo DiPlay + eventuale testo di stato (installazione in corso). */
    private static Updater.Release lastDiPlay;
    private static String lastDiPlayStatus;

    private final Theme t;
    private final Prefs prefs;
    private final Host host;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final boolean rhd, sysIndicator;

    // 1.0.1: le voci del menu stanno in un ScrollView; l'altezza di ogni voce si adatta allo spazio (tra MIN e MAX),
    // il riquadro aggiornamenti (footer) resta fisso in basso, fuori dallo scorrimento.
    private static final int ITEM_MAX_DP = 76, ITEM_MIN_DP = 60, ITEM_GAP_DP = 6, ITEM_SUB_MIN_DP = 68;
    private final LinearLayout menuItems;
    private final ScrollView menuScroll;
    private int itemDp = ITEM_MAX_DP;
    private boolean revealPending = true;
    private final FrameLayout footer;
    private final LinearLayout content;
    private boolean diagOpen;

    // viste aggiornate di continuo
    private TextView diagText, logUploadSub, logSaveSub, updSub;
    private View logSaveBtn, updCheckBtn, updInstallBtn;
    // 1.0.6: riga DiPlay nella sezione Aggiornamenti (accanto a quella del launcher), con etichette reali
    private TextView dpUpdTitle, dpUpdSub;
    private View dpUpdInstallBtn, dpUpdCheckBtn;

    public SettingsView(Context c, Theme t, Prefs prefs, Host host) {
        super(c);
        this.t = t;
        this.prefs = prefs;
        this.host = host;
        boolean carRhd = CarFeatures.isRightHandDrive(c);
        String side = prefs.driveSide();
        rhd = Prefs.DRIVE_RIGHT.equals(side) || (Prefs.DRIVE_AUTO.equals(side) && carRhd);
        sysIndicator = CarFeatures.hasSystemLightIndicator(c) || carRhd;

        setBackgroundColor(t.bg);
        setClickable(true);

        LinearLayout card = Ui.row(c);
        card.setGravity(Gravity.NO_GRAVITY);
        card.setBackground(Ui.round(t.panel, dp(28)));
        card.setClipToOutline(true);
        LayoutParams clp = new LayoutParams(-1, -1);
        clp.setMargins(dp(20), dp(20), dp(20), dp(20));
        addView(card, clp);

        // --- menu delle sezioni ---
        LinearLayout menu = Ui.column(c);
        menu.setBackgroundColor(t.day ? 0xFFF6F7F9 : 0xFF111317);
        menu.setPadding(dp(24), dp(24), dp(24), dp(20));
        TextView title = Ui.text(c, L.s(R.string.set_menu_title), 32, t.text, Ui.MEDIUM);
        title.setPadding(dp(12) + (sysIndicator && !rhd ? dp(SYSTEM_LIGHT_INSET) : 0), 0, dp(12), dp(18));
        menu.addView(title);
        menuItems = Ui.column(c);
        menuScroll = new ScrollView(c);
        menuScroll.setVerticalScrollBarEnabled(false);
        menuScroll.setOverScrollMode(OVER_SCROLL_NEVER);
        menuScroll.addView(menuItems, new FrameLayout.LayoutParams(-1, -2));
        menu.addView(menuScroll, Ui.lpWeight(-1, 0, 1));
        // appena si conosce lo spazio, si adatta l'altezza delle voci e si mostra quella selezionata
        menuScroll.addOnLayoutChangeListener((v, left, topY, right, bottomY, oldLeft, oldTop, oldRight, oldBottom) -> {
            if (bottomY - topY <= 0) return;
            fitMenu();
            if (revealPending) {
                revealPending = false;
                menuScroll.post(this::revealSelected);
            }
        });
        footer = new FrameLayout(c);
        menu.addView(footer, Ui.margins(new LinearLayout.LayoutParams(-1, -2), 0, dp(8), 0, 0));

        View sep = new View(c);
        sep.setBackgroundColor(t.track);

        // --- contenuto ---
        content = Ui.column(c);
        int insetLeft = sysIndicator && rhd ? dp(SYSTEM_LIGHT_INSET) : 0;
        content.setPadding(dp(44) + insetLeft, dp(34), dp(44), dp(30));

        if (!rhd) {
            card.addView(menu, new LinearLayout.LayoutParams(dp(440), -1));
            card.addView(sep, new LinearLayout.LayoutParams(dp(1), -1));
            card.addView(content, Ui.lpWeight(0, -1, 1));
        } else {
            card.addView(content, Ui.lpWeight(0, -1, 1));
            card.addView(sep, new LinearLayout.LayoutParams(dp(1), -1));
            card.addView(menu, new LinearLayout.LayoutParams(dp(440), -1));
        }

        Updater up = host.updater();
        up.setListener((text, r, busy) -> {
            if (r != null) lastRelease = r;
            lastStatus = text;
            refreshUpdateViews(busy);
        });
        // DiPlay: stesso meccanismo del launcher, riquadro separato in fondo al menu.
        up.setDiPlayListener((text, r, busy) -> {
            // Solo il controllo versione (che porta un "code") aggiorna la versione mostrata; i messaggi di
            // installazione (progresso/errore/esito) NON devono sovrascriverla.
            if (r != null && r.code > 0) lastDiPlay = r;
            // Mostra sia il progresso sia l'esito finale (incluso l'errore) nel riquadro DiPlay; i codici di
            // stato brevi del solo controllo versione non sono testo da mostrare.
            lastDiPlayStatus = isDiPlayCode(text) ? null : text;
            refreshUpdateViews(up.isBusy());   // aggiorna sia il footer sia la riga DiPlay della sezione Aggiornamenti
        });
        if (SystemClock.elapsedRealtime() - lastQuietCheck > QUIET_CHECK_MS || lastQuietCheck == 0) {
            lastQuietCheck = SystemClock.elapsedRealtime();
            up.checkSilent(prefs.updateRepo(), prefs.githubToken(), r -> {
                if (r != null) lastRelease = r;
                refreshUpdateViews(up.isBusy());
            });
        }
        // Controlla DiPlay a ogni apertura del menu (sola lettura, veloce).
        up.checkDiPlay();

        buildMenu();
        buildFooter(up.isBusy());
        showSection(section);
    }

    // =========================================================================================
    // Menu
    // =========================================================================================

    private void buildMenu() {
        Context c = getContext();
        menuItems.removeAllViews();
        for (int i = 0; i < SEC_NAME.length; i++) {
            final int idx = i;
            boolean on = i == section;
            FrameLayout item = new FrameLayout(c);
            item.setBackground(Ui.pressable(c, on ? t.chip : 0x00000000, 20, t));
            item.setClickable(true);
            item.setOnClickListener(v -> {
                if (section == idx && !diagOpen) return;
                section = idx;
                diagOpen = false;
                curScroll = null;      // sezione nuova: si parte in cima
                keptSection = -1;
                buildMenu();
                showSection(idx);
            });
            if (on) {
                View bar = new View(c);
                bar.setBackground(Ui.round(t.text, dp(3)));
                item.addView(bar, new LayoutParams(dp(5), dp(Math.max(28, itemDp - 32)), Gravity.CENTER_VERTICAL | (rhd ? Gravity.RIGHT : Gravity.LEFT)));
            }
            LinearLayout r = Ui.row(c);
            r.setPadding(dp(20), 0, dp(20), 0);
            // 1.0.1: voci più compatte (riquadro icona 44 dp, o 40 se lo spazio è poco)
            int boxDp = itemDp >= ITEM_SUB_MIN_DP ? 44 : 40;
            FrameLayout box = new FrameLayout(c);
            box.setBackground(Ui.round(on ? t.text : t.chip, dp(14)));
            box.addView(Ui.icon(c, SEC_ICON[i], on ? t.panel : t.text, 26), new LayoutParams(dp(26), dp(26), Gravity.CENTER));
            r.addView(box, Ui.lp(dp(boxDp), dp(boxDp)));
            LinearLayout tx = Ui.column(c);
            tx.addView(Ui.oneLine(Ui.text(c, L.s(SEC_NAME[i]), 23, t.text, on ? Ui.MEDIUM : Ui.REGULAR)));
            // il sottotitolo si nasconde quando lo spazio non basta
            if (itemDp >= ITEM_SUB_MIN_DP) {
                TextView sub = Ui.oneLine(Ui.text(c, L.s(SEC_SUB[i]), 15, t.sub, Ui.REGULAR));
                tx.addView(sub, Ui.margins(new LinearLayout.LayoutParams(-2, -2), 0, dp(3), 0, 0));
            }
            r.addView(tx, Ui.margins(Ui.lpWeight(0, -2, 1), dp(16), 0, 0, 0));
            item.addView(r, new LayoutParams(-1, -1));
            item.setContentDescription(L.s(SEC_NAME[i]));
            menuItems.addView(item, Ui.margins(new LinearLayout.LayoutParams(-1, dp(itemDp)), 0, 0, 0, i == SEC_NAME.length - 1 ? 0 : dp(ITEM_GAP_DP)));
        }
    }

    /**
     * Adatta l'altezza delle voci allo spazio che resta sopra il riquadro aggiornamenti: se le 7 sezioni ci stanno
     * tutte si vedono senza scorrere; altrimenti restano ad altezza minima e il menu scorre.
     */
    private void fitMenu() {
        int avail = menuScroll.getHeight();
        int n = SEC_NAME.length;
        float perDp = (avail / (float) dp(1) - (n - 1) * ITEM_GAP_DP) / n;
        int want = Math.max(ITEM_MIN_DP, Math.min(ITEM_MAX_DP, (int) perDp));
        if (want == itemDp) return;
        itemDp = want;
        menuScroll.post(() -> {
            buildMenu();
            menuScroll.post(this::revealSelected);
        });
    }

    /** Fa scorrere il menu quanto basta perché la sezione selezionata sia tutta visibile. */
    private void revealSelected() {
        View it = menuItems.getChildAt(section);
        if (it == null) return;
        int vh = menuScroll.getHeight(), sy = menuScroll.getScrollY(), pad = dp(8);
        if (it.getTop() < sy) menuScroll.scrollTo(0, Math.max(0, it.getTop() - pad));
        else if (it.getBottom() > sy + vh) menuScroll.scrollTo(0, it.getBottom() - vh + pad);
    }

    /** Riquadro in fondo al menu: versione installata, oppure nuova versione con "Installa". */
    private void buildFooter(boolean busy) {
        Context c = getContext();
        footer.removeAllViews();
        Updater up = host.updater();
        LinearLayout col = Ui.column(c);

        // --- MG4 Launcher (aggiorna sé stesso, come prima) ---
        Updater.Release r = lastRelease;
        boolean lnNewer = r != null && r.newer && r.apkUrl != null;
        col.addView(appBox(c,
                "MG4 Launcher " + up.currentVersion(),
                lnNewer, busy, r != null,
                lnNewer ? L.f(R.string.upd_new_short, r.tag) : null,
                busy && lastStatus != null ? lastStatus : L.f(R.string.upd_installed_ver, up.currentVersion()),
                L.s(R.string.btn_install),
                () -> up.install(r, prefs.githubToken()),
                busy && lastStatus != null ? lastStatus : L.s(r != null ? R.string.upd_current : R.string.upd_unknown)),
            new LinearLayout.LayoutParams(-1, -2));

        // --- CalmPlay: aggiornamento via launcher (installazione silenziosa, firma platform) ---
        if (prefs.diplayUpdateCheck()) {
        Updater.Release d = lastDiPlay;
        Updater.Release dpInst = up.installedDiPlay();        // 1.0.6: versione installata letta ora (niente etichette stantie)
        String instVer = dpInst != null ? dpInst.installed : null;
        boolean dpOffer = instVer == null || (d != null && d.newer);   // offre solo se non installata o se c'è davvero una versione più nuova
        String dpTitle = "CalmPlay " + (instVer != null ? instVer : "(not installed)");
        String dpHeader = instVer == null
                ? (d != null ? "Install CalmPlay " + d.tag : "Install CalmPlay")
                : "New version " + (d != null ? d.tag : "");
        String dpSub = lastDiPlayStatus != null ? lastDiPlayStatus
                : instVer == null ? "Tap Install — no USB stick needed"
                : "Installed: " + instVer;
        col.addView(appBox(c,
                dpTitle,
                dpOffer, busy, d != null,
                dpHeader, dpSub,
                instVer == null ? "Install" : "Update",
                () -> up.installDiPlay(),
                "Up to date"),
            Ui.margins(new LinearLayout.LayoutParams(-1, -2), 0, dp(8), 0, 0));
        }

        footer.addView(col, new LayoutParams(-1, -2));
    }

    /**
     * Un riquadro app uniforme per il footer (launcher o DiPlay). offer = c'è qualcosa da installare/aggiornare:
     * sfondo pieno, header + sottotitolo + pulsante. Altrimenti sfondo neutro: titolo + stato (aggiornata/sconosciuta).
     */
    private LinearLayout appBox(Context c, String title, boolean offer, boolean busy, boolean known,
                                String offerHeader, String offerSub, String btnLabel, Runnable onInstall,
                                String currentSub) {
        LinearLayout box = Ui.row(c);
        box.setPadding(dp(18), dp(14), dp(14), dp(14));
        box.setMinimumHeight(dp(70));
        if (offer) {
            box.setBackground(Ui.round(t.text, dp(20)));
            box.addView(Ui.icon(c, R.drawable.ic_download, t.panel, 28));
            LinearLayout tx = Ui.column(c);
            tx.addView(Ui.oneLine(Ui.text(c, offerHeader, 18, t.panel, Ui.MEDIUM)));
            tx.addView(Ui.oneLine(Ui.text(c, offerSub, 14, t.panel, Ui.REGULAR)), Ui.margins(new LinearLayout.LayoutParams(-2, -2), 0, dp(4), 0, 0));
            tx.getChildAt(1).setAlpha(0.75f);
            box.addView(tx, Ui.margins(Ui.lpWeight(0, -2, 1), dp(14), 0, dp(10), 0));
            TextView inst = Ui.text(c, btnLabel, Ui.ts(18), t.text, Ui.MEDIUM);
            inst.setGravity(Gravity.CENTER);
            inst.setPadding(tp(20), 0, tp(20), 0);
            inst.setBackground(Ui.pressable(c, t.panel, 14 * Ui.K, t));
            inst.setClickable(!busy);
            inst.setAlpha(busy ? 0.5f : 1f);
            inst.setOnClickListener(v -> onInstall.run());
            box.addView(inst, Ui.lp(-2, tp(52)));
        } else {
            box.setBackground(Ui.round(t.chip, dp(20)));
            box.addView(Ui.icon(c, known ? R.drawable.ic_check : R.drawable.ic_info, known ? t.battery : t.sub, 26));
            LinearLayout tx = Ui.column(c);
            tx.addView(Ui.oneLine(Ui.text(c, title, 18, t.text, Ui.MEDIUM)));
            tx.addView(Ui.oneLine(Ui.text(c, currentSub, 14, t.sub, Ui.REGULAR)), Ui.margins(new LinearLayout.LayoutParams(-2, -2), 0, dp(4), 0, 0));
            box.addView(tx, Ui.margins(Ui.lpWeight(0, -2, 1), dp(14), 0, 0, 0));
        }
        return box;
    }

    /** I codici brevi del solo controllo versione DiPlay (non testo da mostrare nel riquadro). */
    private static boolean isDiPlayCode(String s) {
        return "current".equals(s) || "install".equals(s) || "update".equals(s) || "error".equals(s);
    }

    /** Aggiorna la riga DiPlay della sezione Aggiornamenti con versione installata e stato reali, letti al momento. */
    private void refreshDiPlayRow(boolean busy) {
        if (dpUpdSub == null) return;
        Updater up = host.updater();
        Updater.Release inst = up.installedDiPlay();          // letto ora dal sistema: niente etichette stantie
        String ver = inst != null ? inst.installed : null;
        if (dpUpdTitle != null) dpUpdTitle.setText(ver != null ? "CalmPlay " + ver : "CalmPlay (not installed)");
        boolean newer = lastDiPlay != null && lastDiPlay.newer;
        String sub;
        if (lastDiPlayStatus != null) sub = lastDiPlayStatus;        // messaggio in corso (download/installazione/errore)
        else if (!prefs.diplayUpdateCheck()) sub = ver != null ? "Installed · update check off" : "Not installed · update check off";
        else if (lastDiPlay == null) sub = "Checking…";
        else if (ver == null) sub = "Not installed · tap Install";
        else if (newer) sub = "Update available: " + lastDiPlay.tag;
        else sub = "Up to date";
        dpUpdSub.setText(sub);
        boolean canInstall = !busy && (ver == null || newer);
        dpUpdInstallBtn.setVisibility(canInstall ? VISIBLE : GONE);
        dpUpdCheckBtn.setEnabled(!busy);
        dpUpdCheckBtn.setAlpha(busy ? 0.5f : 1f);
    }

    private void refreshUpdateViews(boolean busy) {
        buildFooter(busy);
        refreshDiPlayRow(busy);
        if (updSub != null) {
            Context c = getContext();
            updSub.setVisibility(VISIBLE);
            updSub.setText(lastStatus != null ? lastStatus
                    : lastRelease == null ? L.s(R.string.upd_unknown)
                    : lastRelease.newer ? L.f(R.string.upd_new, lastRelease.tag)
                    : L.s(R.string.upd_current));
            updCheckBtn.setEnabled(!busy);
            updCheckBtn.setAlpha(busy ? 0.5f : 1f);
            boolean canInstall = !busy && lastRelease != null && lastRelease.newer && lastRelease.apkUrl != null;
            updInstallBtn.setVisibility(canInstall ? VISIBLE : GONE);
        }
    }

    // =========================================================================================
    // Contenuto delle sezioni
    // =========================================================================================

    /**
     * 1.0.4 (issue #33): posizione della pagina. Cambiando un'opzione la sezione si ricostruisce: si rimette lo
     * scorrimento dov'era. Statico perché alcune opzioni (tema, dimensione) ricreano tutte le impostazioni: in quel caso
     * si salva la posizione quando le vecchie impostazioni si chiudono e vale se le nuove si aprono entro pochi secondi. Cambiando sezione dal menu si parte sempre in cima.
     */
    private static int keptSection = -1, keptY;
    private static long keptAt;
    private ScrollView curScroll;
    private int curKey = -1;

    private void showSection(int s) {
        Context c = getContext();
        int key = s + (diagOpen ? 100 : 0);
        int keep = 0;
        if (curScroll != null && curKey == key) keep = curScroll.getScrollY();
        else if (curScroll == null && keptSection == key && SystemClock.uptimeMillis() - keptAt < 5000) keep = keptY;
        curScroll = null;
        curKey = key;
        content.removeAllViews();
        diagText = null;
        logUploadSub = null;
        logSaveSub = null;
        updSub = null;

        // intestazione: titolo + chiudi
        LinearLayout head = Ui.row(c);
        if (diagOpen) {
            head.addView(Ui.iconButton(c, t, R.drawable.ic_chev_left, t.text, t.chip, 64, 30, 32, L.s(R.string.btn_back), v -> {
                diagOpen = false;
                showSection(section);
            }), Ui.margins(Ui.lp(tp(64), tp(64)), 0, 0, dp(20), 0));
        }
        head.addView(Ui.oneLine(Ui.text(c, L.s(diagOpen ? R.string.set_diag_title : SEC_NAME[s]), 34, t.text, Ui.MEDIUM)), Ui.lpWeight(0, -2, 1));
        head.addView(Ui.iconButton(c, t, R.drawable.ic_close, t.text, t.chip, 64, 30, 32, L.s(R.string.close), v -> host.closeSettings()));
        content.addView(head, new LinearLayout.LayoutParams(-1, -2));

        if (diagOpen) {
            buildDiag(c);
            refreshTick.run();
            return;
        }

        ScrollView sv = new ScrollView(c);
        sv.setVerticalScrollBarEnabled(false);
        sv.setOverScrollMode(OVER_SCROLL_NEVER);
        curScroll = sv;
        if (keep > 0) {
            final int y0 = keep;
            // dopo il layout (prima la pagina ha altezza 0 e lo scorrimento verrebbe azzerato), senza animazione
            sv.addOnLayoutChangeListener(new OnLayoutChangeListener() {
                @Override
                public void onLayoutChange(View v, int l, int tp, int r, int b, int ol, int ot, int or, int ob) {
                    if (sv.getChildCount() == 0 || sv.getChildAt(0).getHeight() == 0) return;
                    sv.removeOnLayoutChangeListener(this);
                    sv.scrollTo(0, y0);
                }
            });
        }
        LinearLayout col = Ui.column(c);
        col.setPadding(0, dp(26), 0, 0);
        sv.addView(col, new FrameLayout.LayoutParams(-1, -2));
        content.addView(sv, Ui.lpWeight(-1, 0, 1));

        switch (s) {
            case SEC_CAR: buildCar(c, col); break;
            case SEC_HOME: buildHome(c, col); break;
            case SEC_DATA: buildData(c, col); break;
            case SEC_MEDIA: buildMedia(c, col); break;
            case SEC_BAR: buildBar(c, col); break;
            case SEC_LOGOS: buildLogos(c, col); break;
            case SEC_LOOK: buildLook(c, col); break;
            case SEC_LAUNCH: buildLaunch(c, col); break;
            case SEC_CLUSTER: buildCluster(c, col); break;
            default: buildSystem(c, col); break;
        }
        refreshTick.run();
    }

    private void buildCar(Context c, LinearLayout col) {
        col.addView(label(c, L.s(R.string.set_car_color)));
        LinearLayout sw = Ui.row(c);
        int sel = prefs.carColorIndex();
        for (int i = 0; i < Prefs.CAR_COLORS.length; i++) {
            final int idx = i;
            sw.addView(swatch(c, Prefs.CAR_COLOR_VALUES[i], i == sel, Prefs.CAR_COLORS[i], v -> {
                prefs.setCarColorIndex(idx);
                // 1.0.4: col nuovo colore si scarica il suo pacchetto e si cancella il vecchio
                if (prefs.chargeAnim()) com.mg4.launcher.svc.ChargePack.ensure(c, Prefs.CAR_COLORS[idx], true);
                host.settingsChanged(false);
                showSection(SEC_CAR);
            }), Ui.margins(Ui.lp(tp(72), tp(72)), 0, 0, dp(16), 0));
        }
        col.addView(sw, top(14));
        col.addView(Ui.text(c, Prefs.CAR_COLORS[sel], 18, t.sub, Ui.REGULAR), top(14));
        // 1.0.4 (punto F): animazione di ricarica (pacchetto del colore scelto, scaricato a parte)
        LinearLayout animCard = card(c);
        animCard.addView(row(c, L.s(R.string.set_charge_anim), L.s(R.string.set_charge_anim_sub),
                toggle(c, prefs.chargeAnim(), on -> {
                    prefs.setChargeAnim(on);
                    if (on) com.mg4.launcher.svc.ChargePack.ensure(c, Prefs.CAR_COLORS[prefs.carColorIndex()], true);
                    host.settingsChanged(false);
                }), true));
        col.addView(animCard, top(14));

        // cerchi (0.9.3): miniature come i colori, quelli della foto sono "di serie"
        col.addView(label(c, L.s(R.string.set_wheels).toUpperCase(java.util.Locale.getDefault())), top(30));
        LinearLayout wr = Ui.row(c);
        int wsel = prefs.wheelIndex();
        for (int i = 0; i < Prefs.WHEEL_RES.length; i++) {
            final int idx = i;
            wr.addView(wheelThumb(c, i, i == wsel, v -> {
                prefs.setWheelIndex(idx);
                host.settingsChanged(false);
                showSection(SEC_CAR);
            }), Ui.margins(Ui.lp(tp(92), tp(92)), 0, 0, dp(18), 0));
        }
        col.addView(wr, top(14));
        col.addView(Ui.text(c, L.s(Prefs.WHEEL_NAMES[wsel]), 18, t.sub, Ui.REGULAR), top(14));

        col.addView(label(c, L.s(R.string.set_bodywork)), top(30));
        LinearLayout card = card(c);
        card.addView(row(c, L.s(R.string.set_black_roof), L.s(R.string.set_black_roof_sub),
                toggle(c, prefs.blackRoof(), on -> {
                    prefs.setBlackRoof(on);
                    host.settingsChanged(false);
                    showSection(SEC_CAR);
                }), true));
        col.addView(card, topFull(14));
        // 1.0.5: Spegni la vettura (solo in P, conferma in basso)
        LinearLayout pc = card(c);
        TextView pb = Ui.text(c, L.s(R.string.power_off_btn), Ui.ts(20), 0xFFFFFFFF, Ui.MEDIUM);
        pb.setGravity(Gravity.CENTER);
        pb.setPadding(tp(28), 0, tp(28), 0);
        pb.setBackground(Ui.pressable(c, Confirm.DANGER, 16 * Ui.K, t));
        pb.setClickable(true);
        pb.setOnClickListener(v -> PowerOff.ask(this, t, host.vehicle()));
        pb.setLayoutParams(new LinearLayout.LayoutParams(-2, tp(60)));
        pc.addView(row(c, L.s(R.string.power_off), L.s(R.string.power_off_sub), pb, true));
        col.addView(pc, topFull(14));

        // anteprima dell'auto con colore e tetto scelti
        CarView car = new CarView(c);
        car.setLook(Prefs.CAR_COLOR_VALUES[sel], prefs.blackRoof(), prefs.wheelIndex(), t);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(520), dp(230));
        lp.gravity = rhd ? Gravity.LEFT : Gravity.RIGHT;
        lp.topMargin = dp(10);
        col.addView(car, lp);

        // 1.0.0 (punto 11): lato guida, spostato qui da "Avvio e app"
        col.addView(label(c, L.s(R.string.set_drive_side)), top(30));
        boolean carRight = CarFeatures.isRightHandDrive(c);
        String[][] sides = {
                {Prefs.DRIVE_AUTO, L.s(R.string.drive_auto) + " · " + L.s(carRight ? R.string.drive_right : R.string.drive_left)},
                {Prefs.DRIVE_LEFT, L.s(R.string.drive_left)},
                {Prefs.DRIVE_RIGHT, L.s(R.string.drive_right)}};
        Flow fd = new Flow(c);
        for (String[] m : sides) {
            fd.addView(choice(c, m[1], m[0].equals(prefs.driveSide()), v -> {
                if (m[0].equals(prefs.driveSide())) return;
                prefs.setDriveSide(m[0]);
                host.settingsChanged(true);   // ricostruisce la home (e le impostazioni) nella nuova disposizione
            }));
        }
        col.addView(fd, topFull(14));
        col.addView(Ui.text(c, L.s(R.string.drive_hint), 17, t.sub, Ui.REGULAR), top(14));
    }

    private void buildHome(Context c, LinearLayout col) {
        col.addView(label(c, L.s(R.string.set_home_card)));
        LinearLayout card = card(c);
        // 1.0.5 (issue SWI132 #4): riquadro auto Mostra / Nascondi, e cosa mettere al suo posto
        card.addView(row(c, L.s(R.string.set_car_panel), L.s(R.string.set_car_panel_sub),
                choices(c, new String[]{L.s(R.string.car_panel_show), L.s(R.string.car_panel_hide)}, prefs.carPanel() ? 0 : 1, i -> {
                    prefs.setCarPanel(i == 0);
                    host.settingsChanged(true);
                }), false));
        if (!prefs.carPanel()) {
            String[] sv = {Prefs.SIDE_CLOCK, Prefs.SIDE_MAP, Prefs.SIDE_MEDIA, Prefs.SIDE_PHONE};
            String[] sn = {L.s(R.string.side_clock), L.s(R.string.tab_map), L.s(R.string.tab_media), L.s(R.string.tile_phone)};
            card.addView(row(c, L.s(R.string.set_side_widget), L.s(R.string.set_side_widget_sub),
                    choices(c, sn, Math.max(0, java.util.Arrays.asList(sv).indexOf(prefs.sideWidget())), i -> {
                        prefs.setSideWidget(sv[i]);
                        host.settingsChanged(true);
                    }), false));
        }
        // 1.0.5 (sperimentale): contenuto del pannello mappe; non compare se il navigatore MG manca o Android ha rifiutato
        if (NavWindow.available(c, prefs)) {
            card.addView(row(c, L.s(R.string.set_map_panel), L.s(R.string.set_map_panel_sub),
                    choices(c, new String[]{L.s(R.string.map_panel_directions), L.s(R.string.map_panel_window)}, prefs.mapPanelWindow() ? 1 : 0, i -> {
                        prefs.setMapPanelWindow(i == 1);
                        com.mg4.launcher.svc.Diag.put("pip.stato", "opzione " + (i == 1 ? "accesa" : "spenta"));
                        host.settingsChanged(true);
                    }), false));
        }
        // Calm Launcher: mappa dal vivo "dove siamo" (sperimentale) - solo posizione, non navigazione
        card.addView(row(c, "Live map (experimental)",
                "Shows your position on a calm live map in the map panel. Position only, not turn-by-turn. Uses the car's mobile data for the map tiles.",
                toggle(c, prefs.liveMap(), on -> {
                    prefs.setLiveMap(on);
                    host.settingsChanged(true);
                }), false));
        // calm.113: la mappa sul QUADRO e le sue regolazioni hanno ora una scheda dedicata ("Cluster display").
        card.addView(row(c, "Hide the Map / Media / CarPlay buttons",
                "Hides the little Map/Media/CarPlay switch buttons at the bottom of the home screen. Wired CarPlay has its own icon in the bottom bar now, so these are usually redundant. Off by default; turn on for a cleaner screen, turn back off if you can't get to a panel.",
                toggle(c, prefs.hideSwitchTabs(), on -> { prefs.setHideSwitchTabs(on); host.settingsChanged(true); }), false));
        card.addView(row(c, "Resume last source on start",
                "Off by default: the launcher starts silent. Turn on to auto-resume whatever was last playing (radio, Bluetooth...) when the car powers on.",
                toggle(c, prefs.resumeMedia(), on -> prefs.setResumeMedia(on)), false));
        card.addView(row(c, "Continuous play",
                "When an album or playlist ends, roll on to the next one instead of repeating",
                toggle(c, prefs.continuousPlay(), on -> prefs.setContinuousPlay(on)), false));
        card.addView(choice(c, "Re-sync music library", false, v -> {
            HomeView.forceLibResync = true;
            host.closeSettings();
        }), top(14));
        card.addView(row(c, "Reclaim screen from CalmPlay at startup",
                "If CalmPlay grabs the screen in the first 30 seconds after the car starts, the launcher presses Home and comes back. Only affects CalmPlay – never the reverse camera. If you open CalmPlay yourself, it's left alone.",
                toggle(c, prefs.reclaimScreen(), on -> prefs.setReclaimScreen(on)), false));
        card.addView(row(c, "Check for CalmPlay updates",
                "On by default. The launcher checks GitHub for a newer CalmPlay and shows an update box when one is available, installing it silently - no USB stick. Turn off to just show the installed version and never check.",
                toggle(c, prefs.diplayUpdateCheck(), on -> { prefs.setDiplayUpdateCheck(on); host.updater().checkDiPlay(); }), false));
        card.addView(row(c, "CalmPlay microphone fix",
                "On by default. Turns on the car's VR microphone routing while CalmPlay is open, the same way the official MG CarPlay does, so Siri and message replies hear your voice. Turn off only if it affects other audio.",
                toggle(c, prefs.diplayMicFix(), on -> { prefs.setDiplayMicFix(on); if (on) com.mg4.launcher.svc.DiPlayMic.enable(getContext()); }), false));
        // 1.0.6 (test): avvia Siri via Bluetooth, così usa il microfono dell'AUTO invece di quello (muto) del CarPlay wireless
        final TextView[] btSiriSub = new TextView[1];
        View btSiriBtn = button(c, "Start", v -> {
            String r = com.mg4.launcher.svc.BtSiri.triggerSiri(getContext());
            if (btSiriSub[0] != null) btSiriSub[0].setText(r);
        });
        ((TextView) btSiriBtn).setTextColor(t.panel);
        btSiriBtn.setBackground(Ui.pressable(c, t.text, 16 * Ui.K, t));
        LinearLayout btSiriRow = row(c, "Siri over Bluetooth (test)",
                "Starts Siri on your iPhone over Bluetooth hands-free, so Siri uses the CAR's microphone instead of CarPlay's silent one. Tap Start (CarPlay can stay running), then speak - if Siri hears you, this is the mic fix.",
                btSiriBtn, false);
        btSiriSub[0] = (TextView) ((ViewGroup) btSiriRow.getChildAt(0)).getChildAt(1);
        card.addView(btSiriRow);
        card.addView(row(c, "Stop the HVAC pop-up",
                "The car throws its own climate window on top whenever you turn the AC or heating on from off. On by default: the launcher auto-dismisses it so it never interrupts CarPlay, maps or music. A panel you open yourself is left alone.",
                toggle(c, prefs.hvacPopupSuppress(), on -> prefs.setHvacPopupSuppress(on)), false));
        card.addView(row(c, "Smooth animations",
                "Soft fades and a gentle tap response across the launcher - panel switches, album art, pop-ups and buttons. On by default; turn off for instant, motion-free screens.",
                toggle(c, prefs.smoothAnim(), on -> { prefs.setSmoothAnim(on); com.mg4.launcher.ui.Ui.animations = on; }), false));
        card.addView(row(c, "Joystick controls media",
                "Make the steering-wheel joystick skip and play/pause whatever's actually playing - CarPlay, CalmPlay or your own library - not just the car's USB/Bluetooth. Left/right = previous/next; long-press the joystick = play/pause. The car's own sources are left to the system so nothing double-skips. (The joystick must be in its media mode.)",
                toggle(c, prefs.joystickMedia(), on -> prefs.setJoystickMedia(on)), false));
        buildComfortControls(c, card);
        buildMapPageControls(c, card);
        col.addView(card, topFull(14));
    }

    // 1.0.5: "Readouts" - numeri e unita' (data, batteria, distanza, gomme); prima erano nella Home, troppo piena.
    private void buildData(Context c, LinearLayout col) {
        col.addView(label(c, "Readouts"));
        LinearLayout card = card(c);
        card.addView(row(c, L.s(R.string.set_show_date), L.s(R.string.set_show_date_sub),
                toggle(c, prefs.showDate(), on -> {
                    prefs.setShowDate(on);
                    host.settingsChanged(true);
                }), false));
        card.addView(row(c, L.s(R.string.set_soc_decimals), L.s(R.string.set_soc_decimals_sub),
                toggle(c, prefs.socDecimals(), on -> {
                    prefs.setSocDecimals(on);
                    host.settingsChanged(false);
                }), false));
        card.addView(row(c, L.s(R.string.set_soc_big), L.s(R.string.set_soc_big_sub),
                toggle(c, prefs.socBig(), on -> {
                    prefs.setSocBig(on);
                    host.settingsChanged(true);
                }), false));
        // 1.0.0 (punto 2): unità distanza (autonomia e distanze), prima del resto della scheda
        String[] distVals = {Prefs.DIST_AUTO, Prefs.DIST_KM, Prefs.DIST_MI};
        String[] distNames = {L.s(R.string.unit_auto), "km", "mi"};
        int distSel = java.util.Arrays.asList(distVals).indexOf(prefs.distUnit());
        card.addView(row(c, L.s(R.string.set_dist_unit), L.s(R.string.set_dist_unit_sub),
                choices(c, distNames, distSel, i -> {
                    prefs.setDistUnit(distVals[i]);
                    host.settingsChanged(true);
                    showSection(section);
                }), false));
        card.addView(row(c, L.s(R.string.set_tpms_title), L.s(R.string.set_tpms_sub),
                toggle(c, prefs.showTpms(), on -> {
                    prefs.setShowTpms(on);
                    host.settingsChanged(true);
                    showSection(section);
                }), false));
        if (prefs.showTpms()) {
            String[] units = {Prefs.TYRE_AUTO, Prefs.TYRE_BAR, Prefs.TYRE_KPA, Prefs.TYRE_PSI};
            String[] names = {L.s(R.string.unit_auto), "bar", "kPa", "psi"};
            int sel = java.util.Arrays.asList(units).indexOf(prefs.tyreUnit());
            card.addView(row(c, L.s(R.string.set_tyre_unit), L.s(R.string.set_tyre_unit_sub),
                    choices(c, names, sel, i -> {
                        prefs.setTyreUnit(units[i]);
                        host.settingsChanged(false);
                        showSection(section);
                    }), false));
        }
        // 1.0.2 (issue #8): temperatura interna come opzione, mai l'esterna.
        // 1.0.3: Automatico / Mostra / Nascondi; se l'auto non ha la proprietà la riga non si vede proprio
        // (se era su "Mostra" la riga resta, così si può sempre passare a Nascondi)
        if (!prefs.insideTempMissing() || Prefs.LIMIT_SHOW.equals(prefs.insideTempMode())) {
            String[] inVals = {Prefs.LIMIT_AUTO, Prefs.LIMIT_SHOW, Prefs.LIMIT_HIDE};
            String[] inNames = {L.s(R.string.limit_auto), L.s(R.string.limit_show), L.s(R.string.limit_hide)};
            int inSel = java.util.Arrays.asList(inVals).indexOf(prefs.insideTempMode());
            card.addView(row(c, L.s(R.string.set_show_inside_temp), L.s(R.string.set_inside_sub),
                    choices(c, inNames, inSel, i -> {
                        prefs.setInsideTempMode(inVals[i]);
                        host.settingsChanged(true);
                        showSection(section);
                    }), false));
        }
        // 1.0.2 (issue SWI69 #2): limite di ricarica Automatico (solo se l'auto lo supporta) / Mostra / Nascondi
        String[] limVals = {Prefs.LIMIT_AUTO, Prefs.LIMIT_SHOW, Prefs.LIMIT_HIDE};
        String[] limNames = {L.s(R.string.limit_auto), L.s(R.string.limit_show), L.s(R.string.limit_hide)};
        int limSel = java.util.Arrays.asList(limVals).indexOf(prefs.chargeLimitMode());
        card.addView(row(c, L.s(R.string.set_charge_limit), L.s(R.string.set_charge_limit_sub),
                choices(c, limNames, limSel, i -> {
                    prefs.setChargeLimitMode(limVals[i]);
                    host.settingsChanged(false);
                    showSection(section);
                }), true));
        col.addView(card, topFull(14));
    }

    // 1.0.5: "Media & nav" - navigatore predefinito, sorgenti audio, pulsante in alto; prima in fondo alla Home.
    private void buildMedia(Context c, LinearLayout col) {
        col.addView(label(c, L.s(R.string.set_nav_default)));
        LinearLayout card = card(c);
        // 1.0.4 (issue #27): app di navigazione: MG (predefinita), quella del telefono, oppure un'app installata
        String navPref = prefs.navApp();
        boolean navOther = !Prefs.NAV_AUTO.equals(navPref) && !Prefs.NAV_MG.equals(navPref) && !Prefs.NAV_PHONE.equals(navPref);
        String otherName = navOther ? com.mg4.launcher.ui.Cam360.label(c, navPref) : L.s(R.string.nav_other_app);
        String[] navNames = {L.s(R.string.nav_default_mg), L.s(R.string.nav_default_phone), otherName, L.s(R.string.unit_auto)};
        int navSel = navOther ? 2 : Prefs.NAV_PHONE.equals(navPref) ? 1 : Prefs.NAV_AUTO.equals(navPref) ? 3 : 0;
        LinearLayout navRow = Ui.row(c);
        for (int i = 0; i < navNames.length; i++) {
            final int idx = i;
            TextView ch = choice(c, navNames[i], i == navSel, v -> {
                if (idx == 2) {   // apre sempre la scelta dell'app
                    pickNavApp(c);
                    return;
                }
                if (idx == navSel) return;
                prefs.setNavApp(idx == 0 ? Prefs.NAV_MG : idx == 1 ? Prefs.NAV_PHONE : Prefs.NAV_AUTO);
                host.settingsChanged(false);
                showSection(section);
            });
            ch.setPadding(tp(20), 0, tp(20), 0);
            if (i != navSel) ch.setBackground(Ui.pressable(c, t.panel, 16 * Ui.K, t));
            navRow.addView(ch, Ui.margins(new LinearLayout.LayoutParams(-2, tp(60)), i == 0 ? 0 : dp(8), 0, 0, 0));
        }
        card.addView(row(c, L.s(R.string.set_nav_default), L.s(R.string.set_nav_default_sub), navRow, false));
        // 1.0.4 (issue #28): sorgenti audio da mostrare (almeno una)
        int[] srcIds = {com.mg4.launcher.svc.MediaClient.SRC_RADIO, com.mg4.launcher.svc.MediaClient.SRC_USB,
                com.mg4.launcher.svc.MediaClient.SRC_BT, com.mg4.launcher.svc.MediaClient.SRC_ONLINE};
        String[] srcNames = {L.s(R.string.src_radio), "USB", "Bluetooth", L.s(R.string.src_online)};
        LinearLayout srcSel = Ui.row(c);
        for (int i = 0; i < srcIds.length; i++) {
            final int src = srcIds[i];
            boolean on = prefs.sourceShown(src);
            TextView ch = choice(c, srcNames[i], on, v -> {
                boolean now = prefs.sourceShown(src);
                if (now) {   // almeno una sorgente deve restare
                    int left = 0;
                    for (int x : srcIds) if (prefs.sourceShown(x)) left++;
                    if (left <= 1) return;
                }
                prefs.setSourceShown(src, !now);
                com.mg4.launcher.svc.Diag.put("home.sorgenti", sourcesTxt(srcIds, srcNames));
                host.settingsChanged(true);
                showSection(section);
            });
            ch.setPadding(tp(20), 0, tp(20), 0);
            if (!on) ch.setBackground(Ui.pressable(c, t.panel, 16 * Ui.K, t));
            srcSel.addView(ch, Ui.margins(new LinearLayout.LayoutParams(-2, tp(60)), i == 0 ? 0 : dp(8), 0, 0, 0));
        }
        card.addView(row(c, L.s(R.string.set_sources), L.s(R.string.set_sources_sub), srcSel, false));
        // 1.0.2 (issue #23): pulsante in alto a destra del riquadro: CarPlay/Android Auto (come prima), un'app, nessuno
        String top = prefs.topButton();
        boolean topApp = top.startsWith(Prefs.TOP_APP);
        String topAppLabel = topApp ? Cam360.label(c, top.substring(Prefs.TOP_APP.length())) : L.s(R.string.top_app);
        // 1.0.4: il pulsante sta accanto a Mappa/Media, in basso; CarPlay/Android Auto sono nella barra in basso a destra
        String[] topNames = {L.s(R.string.top_none), topAppLabel};
        int topSel = topApp ? 1 : 0;
        LinearLayout topRow = Ui.row(c);
        for (int i = 0; i < topNames.length; i++) {
            final int idx = i;
            boolean on = i == topSel;
            TextView ch = choice(c, topNames[i], on, v -> {
                if (idx == 1) { pickTopApp(c); return; }   // apre sempre l'elenco, anche se già scelto
                if (idx == topSel) return;
                prefs.setTopButton(Prefs.TOP_NONE);
                host.settingsChanged(true);
                showSection(section);
            });
            ch.setPadding(tp(20), 0, tp(20), 0);
            if (!on) ch.setBackground(Ui.pressable(c, t.panel, 16 * Ui.K, t));
            topRow.addView(ch, Ui.margins(new LinearLayout.LayoutParams(-2, tp(60)), i == 0 ? 0 : dp(8), 0, 0, 0));
        }
        card.addView(row(c, L.s(R.string.set_top_button), L.s(R.string.set_top_button_sub), topRow, true));
        col.addView(card, topFull(14));
        musicServerCard(c, col);
        logServerCard(c, col);
    }

    /** Calm Launcher: configurazione del server musica diretto (Navidrome/Subsonic) + sincronizzazione completa. */
    private void musicServerCard(Context c, LinearLayout col) {
        col.addView(label(c, "Music server (Navidrome)"), topFull(18));
        LinearLayout card = card(c);
        card.setPadding(dp(24), dp(20), dp(24), dp(20));
        TextView hint = Ui.text(c, "Connect straight to your Navidrome/Subsonic server to search your WHOLE library (not just what Ultrasonic shows). It downloads the track list once and caches it on the car, then searches offline.", 17, t.sub, Ui.REGULAR);
        card.addView(hint);
        final android.widget.EditText url = field(c, "Server address  e.g. http://192.168.1.199:4533", prefs.musicUrl(), 0);
        final android.widget.EditText usr = field(c, "Username", prefs.musicUser(), 1);
        final android.widget.EditText pwd = field(c, "Password", prefs.musicPass(), 2);
        card.addView(url, topFull(16));
        card.addView(usr, topFull(12));
        card.addView(pwd, topFull(12));
        final TextView status = Ui.text(c, prefs.musicDirect()
                ? ("Saved" + (new com.mg4.launcher.svc.Subsonic(c, prefs.musicUrl(), prefs.musicUser(), prefs.musicPass()).loadCache()
                    ? ": library cached. Open Media to search." : ". Tap Connect to download your library."))
                : "Enter your Navidrome address and login, then tap Connect.", 17, t.sub, Ui.REGULAR);
        status.setPadding(dp(4), dp(16), dp(4), dp(2));
        TextView go = button(c, "Connect & sync full library", v -> {
            prefs.setMusicUrl(url.getText().toString());
            prefs.setMusicUser(usr.getText().toString());
            prefs.setMusicPass(pwd.getText().toString());
            if (!prefs.musicDirect()) { status.setText("Need at least a server address and a username."); return; }
            status.setText("Connecting…");
            final com.mg4.launcher.svc.Subsonic sub = new com.mg4.launcher.svc.Subsonic(c, prefs.musicUrl(), prefs.musicUser(), prefs.musicPass());
            sub.syncAll(new com.mg4.launcher.svc.Subsonic.SyncCb() {
                @Override public void progress(final int done, final int total, final int songs) {
                    status.post(() -> status.setText("Syncing… " + done + "/" + total + " albums · " + songs + " tracks"));
                }
                @Override public void done(final int songs, final String error) {
                    status.post(() -> status.setText(error == null
                            ? ("Done – " + songs + " tracks cached. Open Media to search your whole library.")
                            : ("Couldn't connect: " + error)));
                }
            });
        });
        go.setLayoutParams(topFull(18));
        card.addView(go);
        card.addView(status);
        col.addView(card, topFull(0));
    }

    /** calm.126: server dei log di Sam. Serve perché il 4G instrada via Cina, che blocca GitHub: il server di Sam
     *  (dietro Cloudflare) invece si raggiunge. Se impostato, i log vanno lì (e GitHub resta come ripiego sul WiFi). */
    private void logServerCard(Context c, LinearLayout col) {
        col.addView(label(c, "Log server (optional)"), topFull(18));
        LinearLayout card = card(c);
        card.setPadding(dp(24), dp(20), dp(24), dp(20));
        card.addView(Ui.text(c, "If your car's 4G can't reach GitHub (e.g. a China-routed SIM), send logs to your own server instead. Enter the endpoint URL and a secret key that matches your receiver. Leave blank to use GitHub.", 17, t.sub, Ui.REGULAR));
        final android.widget.EditText url = field(c, "Log endpoint  e.g. https://logs.simonmarriott.co.uk/up", prefs.logServerUrl(), 0);
        final android.widget.EditText key = field(c, "Secret key", prefs.logServerKey(), 1);
        card.addView(url, topFull(16));
        card.addView(key, topFull(12));
        final TextView status = Ui.text(c, prefs.logServerUrl().isEmpty() ? "Using GitHub." : "Saved: sending logs to your server.", 17, t.sub, Ui.REGULAR);
        status.setPadding(dp(4), dp(16), dp(4), dp(2));
        TextView go = button(c, "Save log server", v -> {
            prefs.setLogServerUrl(url.getText().toString());
            prefs.setLogServerKey(key.getText().toString());
            status.setText(prefs.logServerUrl().isEmpty() ? "Cleared: using GitHub." : "Saved: logs will go to your server (GitHub is the Wi-Fi fallback).");
            com.mg4.launcher.svc.LogUploader.requestNow();
        });
        go.setLayoutParams(topFull(18));
        card.addView(go);
        card.addView(status);
        col.addView(card, topFull(0));
    }

    /** Campo di testo per la configurazione (kind: 0=url, 1=utente, 2=password). */
    private android.widget.EditText field(Context c, String hint, String val, int kind) {
        android.widget.EditText e = new android.widget.EditText(c);
        e.setHint(hint);
        e.setText(val == null ? "" : val);
        e.setTextColor(t.text);
        e.setHintTextColor(t.sub);
        e.setTextSize(19);
        e.setSingleLine(true);
        e.setPadding(dp(16), dp(14), dp(16), dp(14));
        e.setBackground(Ui.round(t.panel, dp(12)));
        if (kind == 2) e.setInputType(android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD);
        else if (kind == 0) e.setInputType(android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_VARIATION_URI);
        else e.setInputType(android.text.InputType.TYPE_CLASS_TEXT);
        return e;
    }

    /** Elenco delle app installate per il pulsante in alto a destra. */
    private void pickTopApp(Context c) {
        java.util.List<com.mg4.launcher.apps.AppCatalog.App> apps = host.allLaunchableApps();
        String[] names = new String[apps.size()];
        for (int i = 0; i < apps.size(); i++) names[i] = apps.get(i).label;
        String cur = prefs.topButton();
        int sel = -1;
        if (cur.startsWith(Prefs.TOP_APP)) {
            String pkg = cur.substring(Prefs.TOP_APP.length());
            for (int i = 0; i < apps.size(); i++) if (apps.get(i).packageName.equals(pkg)) sel = i;
        }
        Confirm.pick(this, t, L.s(R.string.top_pick_app), "", names, sel, L.s(R.string.btn_cancel), i -> {
            prefs.setTopButton(Prefs.TOP_APP + apps.get(i).packageName);
            host.settingsChanged(true);
            showSection(section);
        });
    }

    private void buildBar(Context c, LinearLayout col) {
        col.addView(label(c, L.s(R.string.set_bar_card)));
        LinearLayout card = card(c);
        card.addView(row(c, L.s(R.string.set_big_bar), L.s(R.string.set_big_bar_sub),
                toggle(c, prefs.bigBar(), on -> {
                    prefs.setBigBar(on);
                    host.settingsChanged(true);
                }), false));
        card.addView(row(c, L.s(R.string.set_grouped), L.s(R.string.set_grouped_sub),
                toggle(c, prefs.groupedButtons(), on -> {
                    prefs.setGroupedButtons(on);
                    host.settingsChanged(true);
                }), false));
        card.addView(row(c, L.s(R.string.set_assist), L.s(R.string.set_assist_sub),
                toggle(c, prefs.showAssist(), on -> {
                    prefs.setShowAssist(on);
                    host.settingsChanged(true);
                }), false));
        card.addView(row(c, L.s(R.string.set_rear_fog), L.s(R.string.set_rear_fog_sub),
                toggle(c, prefs.showRearFog(), on -> {
                    prefs.setShowRearFog(on);
                    host.settingsChanged(true);
                }), false));
        card.addView(row(c, L.s(R.string.set_charge_buttons), L.s(R.string.set_charge_buttons_sub),
                toggle(c, prefs.chargeButtons(), on -> {
                    prefs.setChargeButtons(on);
                    host.settingsChanged(true);
                }), false));
        card.addView(row(c, L.s(R.string.set_power_btn), L.s(R.string.set_power_btn_sub),
                toggle(c, prefs.powerButton(), on -> {
                    prefs.setPowerButton(on);
                    host.settingsChanged(true);
                }), false));
        // 1.0.3 (punto 7): riquadro accanto al clima: Media (come prima) / Preferiti telefono / Scorciatoie app
        String tile = prefs.tileMode();
        String[] tileNames = {L.s(R.string.tile_media), L.s(R.string.tile_phone), L.s(R.string.tile_apps)};
        int tileSel = Prefs.TILE_PHONE.equals(tile) ? 1 : Prefs.TILE_APPS.equals(tile) ? 2 : 0;
        LinearLayout tileRow = Ui.row(c);
        for (int i = 0; i < tileNames.length; i++) {
            final int idx = i;
            boolean on = i == tileSel;
            TextView ch = choice(c, tileNames[i], on, v -> {
                if (idx == 1) { pickTileContacts(c); return; }   // apre sempre la scelta, anche se già selezionato
                if (idx == 2) { pickTileApps(c); return; }
                if (idx == tileSel) return;
                prefs.setTileMode(Prefs.TILE_MEDIA);
                host.settingsChanged(true);
                showSection(SEC_BAR);
            });
            ch.setPadding(tp(20), 0, tp(20), 0);
            if (!on) ch.setBackground(Ui.pressable(c, t.panel, 16 * Ui.K, t));
            tileRow.addView(ch, Ui.margins(new LinearLayout.LayoutParams(-2, tp(60)), i == 0 ? 0 : dp(8), 0, 0, 0));
        }
        card.addView(row(c, L.s(R.string.set_tile), L.s(R.string.set_tile_sub), tileRow, false));
        // 1.0.0 (punto 8): cosa apre il tasto 360
        String cam = prefs.cam360();
        boolean camApp = cam.startsWith(Prefs.CAM_APP);
        String appLabel = camApp ? com.mg4.launcher.ui.Cam360.label(c, cam.substring(Prefs.CAM_APP.length())) : L.s(R.string.cam360_app);
        String[] camNames = {L.s(R.string.cam360_original), L.s(R.string.cam360_mg4), appLabel, L.s(R.string.cam360_hidden)};
        int camSel = Prefs.CAM_ORIGINAL.equals(cam) ? 0 : Prefs.CAM_MG4.equals(cam) ? 1 : camApp ? 2 : 3;
        LinearLayout camRow = Ui.row(c);
        for (int i = 0; i < camNames.length; i++) {
            final int idx = i;
            boolean on = i == camSel;
            TextView ch = choice(c, camNames[i], on, v -> {
                if (idx == 2) { pickCam360App(c); return; }   // sempre apre l'elenco, anche se già selezionato
                if (idx == camSel) return;
                prefs.setCam360(idx == 0 ? Prefs.CAM_ORIGINAL : idx == 1 ? Prefs.CAM_MG4 : Prefs.CAM_HIDDEN);
                host.settingsChanged(false);
                showSection(SEC_BAR);
            });
            ch.setPadding(tp(20), 0, tp(20), 0);
            if (!on) ch.setBackground(Ui.pressable(c, t.panel, 16 * Ui.K, t));
            camRow.addView(ch, Ui.margins(new LinearLayout.LayoutParams(-2, tp(60)), i == 0 ? 0 : dp(8), 0, 0, 0));
        }
        card.addView(row(c, L.s(R.string.set_cam360), L.s(R.string.set_cam360_sub), camRow, true));
        col.addView(card, topFull(14));
    }

    /**
     * 1.0.3: preferiti del telefono (al massimo 6) dalla rubrica del telefono Bluetooth collegato. La rubrica si legge
     * fuori dal thread principale; i preferiti già scelti restano anche se il telefono ora non è collegato.
     */
    private void pickTileContacts(Context c) {
        com.mg4.launcher.svc.PhoneClient pc = com.mg4.launcher.svc.PhoneClient.get(c);
        pc.start(null);
        new Thread(() -> {
            java.util.List<com.mg4.launcher.svc.PhoneClient.Contact> book = pc.contacts();
            post(() -> {
                pc.stop(null);
                if (!isAttachedToWindow()) return;
                java.util.List<String[]> cur = prefs.tileContacts();
                // elenco: rubrica + i preferiti già scelti che non ci sono (telefono non collegato)
                java.util.List<String[]> all = new java.util.ArrayList<>();
                java.util.Set<String> keys = new java.util.HashSet<>();
                for (com.mg4.launcher.svc.PhoneClient.Contact k : book) if (keys.add(k.name + "|" + k.number)) all.add(new String[]{k.name, k.number});
                for (String[] f : cur) if (keys.add(f[0] + "|" + f[1])) all.add(0, f);
                if (all.isEmpty()) {
                    prefs.setTileMode(Prefs.TILE_PHONE);
                    host.settingsChanged(true);
                    showSection(SEC_BAR);
                    android.widget.Toast.makeText(c, L.s(R.string.tile_no_contacts), android.widget.Toast.LENGTH_LONG).show();
                    return;
                }
                String[] names = new String[all.size()];
                for (int i = 0; i < all.size(); i++) {
                    String num = all.get(i)[1];
                    // con più numeri per la stessa persona si vedono le ultime 3 cifre
                    names[i] = all.get(i)[0] + (num.length() > 3 ? "  ·" + num.substring(num.length() - 3) : "");
                }
                java.util.List<Integer> preset = new java.util.ArrayList<>();
                for (String[] f : cur) for (int i = 0; i < all.size(); i++) if (all.get(i)[0].equals(f[0]) && all.get(i)[1].equals(f[1])) preset.add(i);
                Confirm.pickMany(this, t, L.s(R.string.tile_pick_contacts), L.s(R.string.tile_pick_contacts_sub), names, preset, Prefs.TILE_MAX,
                        L.s(R.string.btn_cancel), L.s(R.string.btn_save), chosen -> {
                            java.util.List<String[]> out = new java.util.ArrayList<>();
                            for (int i : chosen) out.add(all.get(i));
                            prefs.setTileContacts(out);
                            prefs.setTileMode(Prefs.TILE_PHONE);
                            com.mg4.launcher.svc.Diag.put("home.riquadro", "Preferiti telefono · " + out.size() + " preferiti scelti");
                            host.settingsChanged(true);
                            showSection(SEC_BAR);
                        });
            });
        }, "mg4-rubrica").start();
    }

    /** 1.0.3: scorciatoie alle app per il riquadro (al massimo 6), nell'ordine in cui si toccano. */
    private void pickTileApps(Context c) {
        java.util.List<com.mg4.launcher.apps.AppCatalog.App> apps = host.allLaunchableApps();
        String[] names = new String[apps.size()];
        for (int i = 0; i < apps.size(); i++) names[i] = apps.get(i).label;
        java.util.List<Integer> preset = new java.util.ArrayList<>();
        for (String pkg : prefs.tileApps()) for (int i = 0; i < apps.size(); i++) if (apps.get(i).packageName.equals(pkg)) { preset.add(i); break; }
        Confirm.pickMany(this, t, L.s(R.string.tile_pick_apps), L.s(R.string.tile_pick_apps_sub), names, preset, Prefs.TILE_MAX,
                L.s(R.string.btn_cancel), L.s(R.string.btn_save), chosen -> {
                    java.util.List<String> out = new java.util.ArrayList<>();
                    for (int i : chosen) if (!out.contains(apps.get(i).packageName)) out.add(apps.get(i).packageName);
                    prefs.setTileApps(out);
                    prefs.setTileMode(Prefs.TILE_APPS);
                    host.settingsChanged(true);
                    showSection(SEC_BAR);
                });
    }

    private String sourcesTxt(int[] ids, String[] names) {
        StringBuilder sb = new StringBuilder("mostrate:");
        for (int i = 0; i < ids.length; i++) if (prefs.sourceShown(ids[i])) sb.append(' ').append(names[i]);
        return sb.toString();
    }

    /**
     * 1.0.4 (issue #27): scelta dell'app di navigazione tra le app installate che gestiscono la navigazione
     * (Google Maps, Waze, ABRP, OsmAnd...): quelle che aprono un indirizzo "geo:" o "google.navigation:" più quelle note.
     */
    private void pickNavApp(Context c) {
        java.util.List<com.mg4.launcher.apps.AppCatalog.App> apps = host.navCandidateApps();
        if (apps.isEmpty()) {
            android.widget.Toast.makeText(c, L.s(R.string.nav_no_apps), android.widget.Toast.LENGTH_LONG).show();
            return;
        }
        String[] names = new String[apps.size()];
        int sel = -1;
        for (int i = 0; i < apps.size(); i++) {
            names[i] = apps.get(i).label;
            if (apps.get(i).packageName.equals(prefs.navApp())) sel = i;
        }
        Confirm.pick(this, t, L.s(R.string.nav_other_app), L.s(R.string.nav_other_app_sub), names, sel, L.s(R.string.btn_cancel), i -> {
            prefs.setNavApp(apps.get(i).packageName);
            com.mg4.launcher.svc.Diag.put("nav.appScelta", apps.get(i).packageName + " (dalle impostazioni)");
            host.settingsChanged(false);
            showSection(section);
        });
    }

    /** Elenco delle app installate (escluso noi) per scegliere "un'altra app" per il tasto 360. */
    private void pickCam360App(Context c) {
        java.util.List<com.mg4.launcher.apps.AppCatalog.App> apps = host.allLaunchableApps();
        String[] names = new String[apps.size()];
        for (int i = 0; i < apps.size(); i++) names[i] = apps.get(i).label;
        String cur = prefs.cam360();
        int sel = -1;
        if (cur.startsWith(Prefs.CAM_APP)) {
            String pkg = cur.substring(Prefs.CAM_APP.length());
            for (int i = 0; i < apps.size(); i++) if (apps.get(i).packageName.equals(pkg)) sel = i;
        }
        Confirm.pick(this, t, L.s(R.string.cam360_pick_app), "", names, sel, L.s(R.string.btn_cancel), i -> {
            prefs.setCam360(Prefs.CAM_APP + apps.get(i).packageName);
            host.settingsChanged(false);
            showSection(SEC_BAR);
        });
    }

    // ---- loghi radio -----------------------------------------------------------------------

    private final com.mg4.launcher.svc.LogoPacks.Listener logoListener = () -> {
        if (section == SEC_LOGOS && !diagOpen && isAttachedToWindow()) showSection(SEC_LOGOS);
    };

    private void buildLogos(Context c, LinearLayout col) {
        com.mg4.launcher.svc.LogoPacks lp = com.mg4.launcher.svc.LogoPacks.get(c);
        col.addView(label(c, L.s(R.string.set_logos_card)));
        LinearLayout card = card(c);
        java.util.List<String> chosen = lp.chosen();
        StringBuilder names = new StringBuilder();
        for (String cc : chosen) names.append(names.length() == 0 ? "" : ", ").append(com.mg4.launcher.svc.LogoPacks.countryName(cc));
        boolean auto = com.mg4.launcher.svc.LogoPacks.AUTO.equals(lp.choice());
        String sub = auto ? L.f(R.string.logos_auto_sub, names) : names.toString();
        card.addView(row(c, L.s(R.string.set_logos_country), sub, logoButtons(c, lp), false));

        // stato dei pacchetti dei paesi scelti (e di quelli installati da chiavetta)
        java.util.Map<String, com.mg4.launcher.svc.LogoPacks.Pack> inst = lp.installed();
        StringBuilder st = new StringBuilder();
        java.util.LinkedHashSet<String> show = new java.util.LinkedHashSet<>(chosen);
        show.addAll(inst.keySet());
        for (String cc : show) {
            com.mg4.launcher.svc.LogoPacks.Pack p = inst.get(cc);
            if (st.length() > 0) st.append('\n');
            st.append(com.mg4.launcher.svc.LogoPacks.countryName(cc)).append(": ");
            if (p == null) st.append(L.s(R.string.logos_not_downloaded));
            else st.append(L.f(R.string.logos_pack_state, p.version > 0 ? String.valueOf(p.version) : "–", p.logos,
                    String.format(L.locale(), "%.1f MB", p.size / 1048576f)));
        }
        String state = lp.status();
        if (lp.isBusy()) st.append('\n').append(L.s(R.string.logos_downloading));
        else if ("offline".equals(state)) st.append('\n').append(L.s(R.string.logos_offline));
        else if ("error".equals(state)) st.append('\n').append(L.s(R.string.logos_error));
        LinearLayout btns = Ui.row(c);
        TextView upd = button(c, L.s(R.string.btn_update), v -> lp.refresh(true));
        upd.setEnabled(!lp.isBusy());
        upd.setAlpha(lp.isBusy() ? 0.4f : 1f);
        btns.addView(upd);
        if (!inst.isEmpty()) {
            TextView del = button(c, L.s(R.string.btn_delete), v -> {
                String[] ccs = inst.keySet().toArray(new String[0]);
                if (ccs.length == 1) {
                    Confirm.show(this, t, L.s(R.string.logos_delete_title), L.f(R.string.logos_delete_msg,
                            com.mg4.launcher.svc.LogoPacks.countryName(ccs[0])), L.s(R.string.btn_cancel), L.s(R.string.btn_delete),
                            () -> lp.delete(ccs[0]));
                    return;
                }
                String[] nm = new String[ccs.length];
                for (int i = 0; i < ccs.length; i++) nm[i] = com.mg4.launcher.svc.LogoPacks.countryName(ccs[i]);
                Confirm.pick(this, t, L.s(R.string.logos_delete_title), L.s(R.string.logos_delete_pick), nm, -1,
                        L.s(R.string.btn_cancel), i -> lp.delete(ccs[i]));
            });
            btns.addView(del, Ui.margins(Ui.lp(-2, tp(60)), dp(12), 0, 0, 0));
        }
        card.addView(row(c, L.s(R.string.set_logos_state), st.toString(), btns, true));
        col.addView(card, topFull(14));

        // 1.0.0 (punto 11): cartella loghi personali - solo informativa, l'installazione è automatica
        col.addView(label(c, L.s(R.string.set_logos_usb)), top(30));
        LinearLayout uc = card(c);
        uc.addView(row(c, L.s(R.string.set_logos_usb), L.s(R.string.set_logos_usb_sub), spacer0(c), true));
        col.addView(uc, topFull(14));
    }

    /** "Cambia" (elenco dei paesi) e, dalla 0.9.6, "Codice" per scrivere a mano un paese qualsiasi (es. US, NZ). */
    private LinearLayout logoButtons(Context c, com.mg4.launcher.svc.LogoPacks lp) {
        LinearLayout b = Ui.row(c);
        b.addView(button(c, L.s(R.string.btn_change), v -> pickLogoCountries(lp)));
        b.addView(button(c, L.s(R.string.btn_logo_code), v -> {
            String cur = com.mg4.launcher.svc.LogoPacks.AUTO.equals(lp.choice()) ? "" : lp.choice();
            Confirm.input(this, t, L.s(R.string.logos_code_title), L.s(R.string.logos_code_msg), cur, "AU, NZ",
                    L.s(R.string.btn_cancel), L.s(R.string.btn_ok), text -> {
                        StringBuilder v2 = new StringBuilder();
                        for (String p : text.toUpperCase(java.util.Locale.ROOT).split("[^A-Z]+")) {
                            if (p.length() == 2 && v2.indexOf(p) < 0) v2.append(v2.length() == 0 ? "" : ",").append(p);
                        }
                        lp.setChoice(v2.length() == 0 ? com.mg4.launcher.svc.LogoPacks.AUTO : v2.toString());
                        showSection(SEC_LOGOS);
                    });
        }), Ui.margins(Ui.lp(-2, tp(60)), dp(12), 0, 0, 0));
        return b;
    }

    private void pickLogoCountries(com.mg4.launcher.svc.LogoPacks lp) {
        String[] codes = com.mg4.launcher.svc.LogoPacks.COUNTRIES;
        String[] opts = new String[codes.length + 1];
        boolean[] on = new boolean[opts.length];
        opts[0] = L.s(R.string.unit_auto);
        boolean auto = com.mg4.launcher.svc.LogoPacks.AUTO.equals(lp.choice());
        on[0] = auto;
        java.util.List<String> chosen = lp.chosen();
        // ordine alfabetico per nome nella lingua del launcher
        Integer[] order = new Integer[codes.length];
        for (int i = 0; i < codes.length; i++) order[i] = i;
        java.text.Collator col = java.text.Collator.getInstance(L.locale());
        java.util.Arrays.sort(order, (a, b) -> col.compare(com.mg4.launcher.svc.LogoPacks.countryName(codes[a]),
                com.mg4.launcher.svc.LogoPacks.countryName(codes[b])));
        for (int i = 0; i < codes.length; i++) {
            String cc = codes[order[i]];
            opts[i + 1] = com.mg4.launcher.svc.LogoPacks.countryName(cc);
            on[i + 1] = !auto && chosen.contains(cc);
        }
        Confirm.multi(this, t, L.s(R.string.set_logos_country), L.s(R.string.logos_pick_msg), opts, on,
                L.s(R.string.btn_cancel), L.s(R.string.btn_ok), idx -> {
                    StringBuilder v = new StringBuilder();
                    for (int i : idx) v.append(v.length() == 0 ? "" : ",").append(codes[order[i - 1]]);
                    lp.setChoice(v.length() == 0 ? com.mg4.launcher.svc.LogoPacks.AUTO : v.toString());
                    showSection(SEC_LOGOS);
                });
    }

    private interface OnChoice {
        void chosen(int index);
    }

    /** Piccole scelte in una riga della scheda (selezionata = colori invertiti, le altre su sfondo pannello). */
    private LinearLayout choices(Context c, String[] names, int sel, OnChoice l) {
        LinearLayout r = Ui.row(c);
        for (int i = 0; i < names.length; i++) {
            final int idx = i;
            TextView ch = choice(c, names[i], i == sel, v -> {
                if (idx != sel) l.chosen(idx);
            });
            ch.setPadding(tp(20), 0, tp(20), 0);
            if (i != sel) ch.setBackground(Ui.pressable(c, t.panel, 16 * Ui.K, t));
            r.addView(ch, Ui.margins(new LinearLayout.LayoutParams(-2, tp(60)), i == 0 ? 0 : dp(8), 0, 0, 0));
        }
        return r;
    }

    private void buildLook(Context c, LinearLayout col) {
        col.addView(label(c, L.s(R.string.set_theme)));
        String mode = prefs.themeMode();
        String[][] modes = {{Prefs.THEME_AUTO, L.s(R.string.theme_auto)}, {Prefs.THEME_NIGHT, L.s(R.string.theme_night)}, {Prefs.THEME_DAY, L.s(R.string.theme_day)}, {Prefs.THEME_CALM_NIGHT, "Calm Dark"}};
        Flow f = new Flow(c);
        for (String[] m : modes) {
            f.addView(choice(c, m[1], m[0].equals(mode), v -> {
                if (m[0].equals(prefs.themeMode())) return;
                prefs.setThemeMode(m[0]);
                com.mg4.launcher.svc.DayNight.get(c).syncSystem("scelta manuale " + m[0]);
                host.settingsChanged(true);
            }));
        }
        col.addView(f, topFull(14));

        col.addView(row(c, "Calm sounds", "Suoni soft su tutti i tasti (pacchetto Pacely)",
                toggle(c, prefs.calmSounds(), on -> {
                    prefs.setCalmSounds(on);
                    com.mg4.launcher.svc.Sfx.setEnabled(on);
                }), false), top(20));

        col.addView(label(c, "Drive-mode glow (needs MG4 Control)"), top(28));
        String[] glowLabels = {"Off", "Static", "Pulse", "Siri", "Auto"};
        Flow fg = new Flow(c);
        for (int gi = 0; gi < glowLabels.length; gi++) {
            final int idx = gi;
            fg.addView(choice(c, glowLabels[gi], prefs.glowMode() == gi, v -> {
                if (prefs.glowMode() == idx) return;
                prefs.setGlowMode(idx);
                host.settingsChanged(true);
            }));
        }
        col.addView(fg, topFull(14));

        col.addView(label(c, "Glow brightness"), top(20));
        String[] glowInten = {"Soft", "Medium", "Bright"};
        Flow fgi = new Flow(c);
        for (int ii = 0; ii < glowInten.length; ii++) {
            final int idx = ii;
            fgi.addView(choice(c, glowInten[ii], prefs.glowIntensity() == ii, v -> {
                if (prefs.glowIntensity() == idx) return;
                prefs.setGlowIntensity(idx);
                host.settingsChanged(true);
            }));
        }
        col.addView(fgi, topFull(14));

        col.addView(label(c, "Glow fade speed"), top(20));
        String[] glowSpd = {"Slow", "Medium", "Fast"};
        Flow fgs = new Flow(c);
        for (int si = 0; si < glowSpd.length; si++) {
            final int idx = si;
            fgs.addView(choice(c, glowSpd[si], prefs.glowFadeSpeed() == si, v -> {
                if (prefs.glowFadeSpeed() == idx) return;
                prefs.setGlowFadeSpeed(idx);
                host.settingsChanged(true);
            }));
        }
        col.addView(fgs, topFull(14));

        col.addView(label(c, "Standby clock"), top(28));
        col.addView(row(c, "Show a clock when idle", "Fades in after a while with the date and battery.",
                toggle(c, prefs.standbyClock(), on -> { prefs.setStandbyClock(on); host.settingsChanged(false); }), true));
        col.addView(label(c, "After"), top(20));
        String[] sbMins = {"2 min", "5 min", "10 min"};
        Flow fsb = new Flow(c);
        for (int mi = 0; mi < sbMins.length; mi++) {
            final int idx = mi;
            fsb.addView(choice(c, sbMins[mi], prefs.standbyMins() == mi, v -> {
                if (prefs.standbyMins() == idx) return;
                prefs.setStandbyMins(idx);
                host.settingsChanged(false);
            }));
        }
        col.addView(fsb, topFull(14));
        col.addView(label(c, "Clock face"), top(20));
        String[] sbFaces = {"Bold", "Digital", "Minimal", "Combo"};
        int[] sbFaceIdx = {0, 1, 2, 3};
        Flow fsf = new Flow(c);
        for (int fi = 0; fi < sbFaces.length; fi++) {
            final int idx = sbFaceIdx[fi];
            fsf.addView(choice(c, sbFaces[fi], prefs.standbyStyle() == idx, v -> {
                if (prefs.standbyStyle() == idx) return;
                prefs.setStandbyStyle(idx);
                host.settingsChanged(false);
            }));
        }
        col.addView(fsf, topFull(14));
        col.addView(choice(c, "Preview now", false, v -> { host.closeSettings(); host.previewStandby(); }), top(14));

        col.addView(label(c, "Dim at night"), top(28));
        col.addView(row(c, "Auto-dim after dark", "Uses the car's day/night. Your dark theme stays the same.",
                toggle(c, prefs.nightDim(), on -> { prefs.setNightDim(on); host.settingsChanged(false); }), true));
        col.addView(choice(c, "Test dim", false, v -> { host.closeSettings(); host.testNightDim(); }), top(14));

        col.addView(label(c, "Media"), top(28));
        col.addView(row(c, "Show online music source", "The Amazon / online music tab in the media panel.",
                toggle(c, prefs.showOnline(), on -> { prefs.setShowOnline(on); host.settingsChanged(false); }), true));

        col.addView(label(c, L.s(R.string.set_apps_size)), top(28));
        int[] appNames = {R.string.ui_size_normal, R.string.ui_size_large, R.string.ui_size_xlarge};
        Flow fa = new Flow(c);
        for (int i = 0; i < appNames.length; i++) {
            final int idx = i;
            fa.addView(choice(c, L.s(appNames[i]), prefs.appsScale() == i, v -> {
                if (prefs.appsScale() == idx) return;
                prefs.setAppsScale(idx);
                host.settingsChanged(true);   // ricostruisce la schermata App con la nuova dimensione
            }));
        }
        col.addView(fa, topFull(14));

        col.addView(label(c, L.s(R.string.set_ui_size)), top(28));
        int[] names = {R.string.ui_size_normal, R.string.ui_size_large, R.string.ui_size_xlarge};
        f = new Flow(c);
        for (int i = 0; i < names.length; i++) {
            final int idx = i;
            f.addView(choice(c, L.s(names[i]), prefs.uiScale() == i, v -> {
                if (prefs.uiScale() == idx) return;
                prefs.setUiScale(idx);
                host.settingsChanged(true);   // ricostruisce home e impostazioni con la nuova dimensione
            }));
        }
        col.addView(f, topFull(14));

        col.addView(label(c, L.s(R.string.set_language)), top(28));
        String cur = prefs.language();
        f = new Flow(c);
        f.addView(choice(c, L.s(R.string.lang_auto) + " · " + L.nameOf(L.resolve(L.AUTO)), L.AUTO.equals(cur), v -> setLang(L.AUTO)));
        for (int i = 0; i < L.CODES.length; i++) {
            final String code = L.CODES[i];
            f.addView(choice(c, L.NAMES[i], code.equals(cur), v -> setLang(code)));
        }
        col.addView(f, topFull(14));
    }

    private void setLang(String code) {
        if (code.equals(prefs.language())) return;
        prefs.setLanguage(code);
        host.languageChanged();   // riapplica la lingua e ricostruisce l'interfaccia
    }

    private static int officinaDays = 3;

    /** 1.0.0 (punto 11): "Avvio e app" - avvio sicuro, premi Home da solo, altri launcher, app originali, dongle. */
    private void buildLaunch(Context c, LinearLayout col) {
        // home predefinita e modalità officina
        Context app = c.getApplicationContext();
        boolean officina = com.mg4.launcher.svc.HomeMode.officina(app);
        col.addView(label(c, L.s(R.string.set_start_section)));
        LinearLayout hc = card(c);
        String homeSub = officina ? L.f(R.string.officina_until_sub, com.mg4.launcher.svc.HomeMode.officinaDate(app))
                : L.s(com.mg4.launcher.svc.HomeMode.enabled(app) ? R.string.home_default_sub : R.string.home_default_off_sub);
        hc.addView(row(c, L.s(R.string.home_default_title), homeSub, toggle(c, com.mg4.launcher.svc.HomeMode.enabled(app), on -> {
            if (on) {
                com.mg4.launcher.svc.HomeMode.setEnabled(app, true);
                showSection(SEC_LAUNCH);
            } else {
                Confirm.show(this, t, L.s(R.string.confirm_home_off_title), L.s(R.string.confirm_home_off_msg),
                        L.s(R.string.btn_cancel), L.s(R.string.btn_turn_off), () -> com.mg4.launcher.svc.HomeMode.setEnabled(app, false));
                showSection(SEC_LAUNCH);   // finché non si conferma l'interruttore resta acceso
            }
        }), false));
        // 0.9.6: avvio sicuro (la schermata della home MG si disattiva, come fa MG4Dash) e avviso altri launcher
        if (com.mg4.launcher.svc.HomeLock.mgExists(app)) {
            String safeSub = com.mg4.launcher.svc.CrashGuard.tripped(app) ? L.s(R.string.set_safe_start_tripped)
                    : L.s(R.string.set_safe_start_sub);
            hc.addView(row(c, L.s(R.string.set_safe_start), safeSub, toggle(c, com.mg4.launcher.svc.HomeLock.option(app), on -> {
                if (on) com.mg4.launcher.svc.CrashGuard.reset(app);
                com.mg4.launcher.svc.HomeLock.setOption(app, on);
                postDelayed(() -> showSection(SEC_LAUNCH), 400);
            }), false));
        }
        java.util.List<String> others = com.mg4.launcher.svc.HomeLock.otherLaunchers(app);
        if (!others.isEmpty()) {
            TextView warn = Ui.text(c, "⚠", 26, 0xFFFFB020, Ui.MEDIUM);
            hc.addView(row(c, L.s(R.string.set_other_launchers), L.f(R.string.set_other_launchers_sub, android.text.TextUtils.join(", ", others)),
                    warn, false));
        }
        LinearLayout oc = Ui.row(c);
        if (officina) {
            oc.addView(button(c, L.s(R.string.btn_deactivate), v -> {
                com.mg4.launcher.svc.HomeMode.end(app, "annullata");
                showSection(SEC_LAUNCH);
            }));
        } else {
            int[] days = {1, 3, 7};
            int[] names = {R.string.days_1, R.string.days_3, R.string.days_7};
            for (int i = 0; i < 3; i++) {
                final int d = days[i];
                TextView ch = choice(c, L.s(names[i]), officinaDays == d, v -> {
                    officinaDays = d;
                    showSection(SEC_LAUNCH);
                });
                // sulla scheda (sfondo chip) le scelte non selezionate hanno lo sfondo del pannello
                if (officinaDays != d) ch.setBackground(Ui.pressable(c, t.panel, 16 * Ui.K, t));
                oc.addView(ch, Ui.margins(new LinearLayout.LayoutParams(-2, tp(60)), 0, 0, dp(10), 0));
            }
            TextView act = button(c, L.s(R.string.btn_activate), v -> {
                String until = new java.text.SimpleDateFormat("dd/MM", java.util.Locale.ITALY)
                        .format(new java.util.Date(System.currentTimeMillis() + officinaDays * 24L * 3600_000L));
                Confirm.show(this, t, L.s(R.string.confirm_officina_title), L.f(R.string.confirm_officina_msg, until),
                        L.s(R.string.btn_cancel), L.s(R.string.btn_activate), () -> com.mg4.launcher.svc.HomeMode.startOfficina(app, officinaDays));
            });
            act.setTextColor(t.panel);
            act.setBackground(Ui.pressable(c, t.text, 16 * Ui.K, t));
            oc.addView(act, Ui.margins(new LinearLayout.LayoutParams(-2, tp(60)), dp(6), 0, 0, 0));
        }
        hc.addView(row(c, L.s(R.string.officina_title), officina
                ? L.f(R.string.officina_until_sub, com.mg4.launcher.svc.HomeMode.officinaDate(app)) : L.s(R.string.officina_sub), oc, false));
        // premi Home da solo dopo l'accensione (servizio di accessibilità)
        int[] secs = Prefs.AUTO_HOME_SECONDS;
        String[] secNames = new String[secs.length];
        int secSel = 0;
        for (int i = 0; i < secs.length; i++) {
            secNames[i] = secs[i] == 0 ? L.s(R.string.off) : secs[i] + " s";
            if (secs[i] == prefs.autoHomeSeconds()) secSel = i;
        }
        LinearLayout ah = Ui.column(c);
        ah.setPadding(dp(28), dp(18), dp(28), dp(20));
        ah.addView(Ui.text(c, L.s(R.string.set_auto_home), 24, t.text, Ui.REGULAR));
        ah.addView(Ui.text(c, L.s(R.string.set_auto_home_sub), 17, t.sub, Ui.REGULAR), Ui.margins(new LinearLayout.LayoutParams(-2, -2), 0, dp(6), 0, 0));
        ah.addView(choices(c, secNames, secSel, i -> {
            prefs.setAutoHomeSeconds(secs[i]);
            showSection(SEC_LAUNCH);
        }), Ui.margins(new LinearLayout.LayoutParams(-2, -2), 0, dp(14), 0, 0));
        hc.addView(ah);
        col.addView(hc, topFull(14));

        // app originali (apri la home MG per verifiche/officina)
        col.addView(label(c, L.s(R.string.set_original_label)), top(30));
        LinearLayout oac = card(c);
        oac.addView(row(c, L.s(R.string.set_open_original), L.s(R.string.set_original_sub),
                button(c, L.s(R.string.btn_open), v -> host.openOriginalHome()), true));
        col.addView(oac, topFull(14));

        // 1.0.2 (punto 5): dopo la retromarcia si torna all'app di prima (CarPlay, Android Auto, navigatore...)
        col.addView(label(c, L.s(R.string.set_retro_label)), top(30));
        LinearLayout rc = card(c);
        rc.addView(row(c, L.s(R.string.set_retro_return), L.s(R.string.set_retro_return_sub),
                toggle(c, prefs.retroReturn(), on -> prefs.setRetroReturn(on)), true));
        col.addView(rc, topFull(14));

        // CarPlay / Android Auto: riavvio del dongle wireless che non si collega
        com.mg4.launcher.svc.DongleWatch dw = com.mg4.launcher.svc.DongleWatch.peek();
        if (dw != null) {
            col.addView(label(c, L.s(R.string.set_projection_card)), top(30));
            LinearLayout pc = card(c);
            pc.addView(row(c, L.s(R.string.set_dongle), L.s(R.string.set_dongle_sub),
                    toggle(c, dw.enabled(), on -> {
                        dw.setEnabled(on);
                        showSection(SEC_LAUNCH);
                    }), false));
            if (dw.enabled()) {
                int[] ds = {15, 20, 30, 45};
                String[] dn = new String[ds.length];
                int dsel = 1;
                for (int i = 0; i < ds.length; i++) {
                    dn[i] = ds[i] + " s";
                    if (ds[i] == dw.delaySeconds()) dsel = i;
                }
                pc.addView(row(c, L.s(R.string.set_dongle_delay), L.s(R.string.set_dongle_delay_sub), choices(c, dn, dsel, i -> {
                    dw.setDelaySeconds(ds[i]);
                    showSection(SEC_LAUNCH);
                }), false));
            }
            pc.addView(row(c, L.s(R.string.set_dongle_now), L.s(R.string.set_dongle_now_sub), button(c, L.s(R.string.btn_restart), v -> {
                if (dw.inCall()) {
                    Confirm.notice(this, t, L.s(R.string.set_dongle_now), "", new String[]{L.s(R.string.dongle_in_call)}, L.s(R.string.btn_ok), null);
                    return;
                }
                Confirm.show(this, t, L.s(R.string.set_dongle_now), L.s(R.string.dongle_confirm), L.s(R.string.btn_cancel),
                        L.s(R.string.btn_restart), () -> dw.restartNow(null));
            }), true));
            col.addView(pc, topFull(14));
        }
    }

    private void buildWhatsApp(Context c, LinearLayout col) {
        col.addView(label(c, "WhatsApp"));
        boolean installed = waInstalled(c);
        LinearLayout card = card(c);
        card.addView(row(c, "Read WhatsApp aloud",
                "When a WhatsApp message arrives, a calm banner appears on the home - tap it to hear it read out, or tap \"Reply with Siri\" to answer by voice. Pair your phone to the car by Bluetooth so Siri uses the car's microphone. Needs notification access (below) and WhatsApp linked on this screen. Tap \"Test read-aloud\" below to check the car can actually speak.",
                toggle(c, prefs.waReadAloud(), on -> prefs.setWaReadAloud(on)), false));
        LinearLayout btns = Ui.row(c);
        if (installed) {
            btns.addView(button(c, "Open", v -> waStart(c, c.getPackageManager().getLaunchIntentForPackage("com.whatsapp"))),
                    Ui.margins(Ui.lp(-2, tp(60)), 0, 0, dp(12), 0));
            btns.addView(button(c, "Uninstall", v -> waOpen(c, android.content.Intent.ACTION_DELETE, "package:com.whatsapp")),
                    Ui.lp(-2, tp(60)));
        } else {
            btns.addView(button(c, "Get WhatsApp", v -> com.mg4.launcher.svc.WaInstall.download(c,
                    msg -> new android.os.Handler(android.os.Looper.getMainLooper()).post(
                            () -> android.widget.Toast.makeText(c, msg, android.widget.Toast.LENGTH_SHORT).show()))),
                    Ui.lp(-2, tp(60)));
        }
        btns.addView(button(c, "Notification access", v -> waNotifAccess(c)),
                Ui.margins(Ui.lp(-2, tp(60)), dp(12), 0, 0, 0));
        // calm: pulsante di prova - parla subito una frase, cosi' si vede se la testata ha un motore vocale
        btns.addView(button(c, "Test read-aloud", v -> com.mg4.launcher.svc.Speak.test(c,
                (msg, ok) -> android.widget.Toast.makeText(c, msg, android.widget.Toast.LENGTH_LONG).show())),
                Ui.margins(Ui.lp(-2, tp(60)), dp(12), 0, 0, 0));
        String waState = (installed ? "WhatsApp installed" : "WhatsApp not installed")
                + "  -  " + (notifAccess(c) ? "notification access ON" : "notification access OFF");
        card.addView(row(c, waState, "", btns, true));
        col.addView(card);
    }

    /** true se il launcher ha davvero l'accesso alle notifiche (necessario per vedere i messaggi WhatsApp). */
    private boolean notifAccess(Context c) {
        try {
            String flat = android.provider.Settings.Secure.getString(
                    c.getContentResolver(), "enabled_notification_listeners");
            return flat != null && flat.contains(c.getPackageName());
        } catch (Throwable e) { return false; }
    }

    private boolean waInstalled(Context c) {
        try { return c.getPackageManager().getLaunchIntentForPackage("com.whatsapp") != null; }
        catch (Throwable e) { return false; }
    }
    private void waStart(Context c, android.content.Intent i) {
        try { if (i != null) { i.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK); c.startActivity(i); } } catch (Throwable e) {}
    }
    private void waOpen(Context c, String action, String uri) {
        try { android.content.Intent i = new android.content.Intent(action, android.net.Uri.parse(uri));
              i.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK); c.startActivity(i); } catch (Throwable e) {}
    }
    private void waNotifAccess(Context c) {
        try { android.content.Intent i = new android.content.Intent("android.settings.ACTION_NOTIFICATION_LISTENER_SETTINGS");
              i.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK); c.startActivity(i); } catch (Throwable e) {}
    }

    private void buildSystem(Context c, LinearLayout col) {
        buildWhatsApp(c, col);
        Updater up = host.updater();
        col.addView(label(c, L.s(R.string.set_updates)));
        LinearLayout card = card(c);
        LinearLayout btns = Ui.row(c);
        updInstallBtn = button(c, L.s(R.string.btn_install), v -> {
            if (lastRelease != null) up.install(lastRelease, prefs.githubToken());
        });
        ((TextView) updInstallBtn).setTextColor(t.panel);
        updInstallBtn.setBackground(Ui.pressable(c, t.text, 16 * Ui.K, t));
        btns.addView(updInstallBtn, Ui.margins(Ui.lp(-2, tp(60)), 0, 0, dp(12), 0));
        updCheckBtn = button(c, L.s(R.string.btn_check), v -> up.check(prefs.updateRepo(), prefs.githubToken()));
        btns.addView(updCheckBtn, Ui.lp(-2, tp(60)));
        // calm.121: pulsante "Send log" accanto a Check, per inviare il log al volo
        View sendLogTop = button(c, "Send log", v -> saveLog());
        btns.addView(sendLogTop, Ui.margins(Ui.lp(-2, tp(60)), dp(12), 0, 0, 0));
        LinearLayout ur = row(c, "MG4 Launcher " + up.currentVersion(), "", btns, true);
        updSub = (TextView) ((ViewGroup) ur.getChildAt(0)).getChildAt(1);
        card.addView(ur);

        // 1.0.6: riga DiPlay accanto a quella del launcher, con versione installata e stato reali (niente etichette stantie)
        LinearLayout dpBtns = Ui.row(c);
        dpUpdInstallBtn = button(c, L.s(R.string.btn_install), v -> up.installDiPlay());
        ((TextView) dpUpdInstallBtn).setTextColor(t.panel);
        dpUpdInstallBtn.setBackground(Ui.pressable(c, t.text, 16 * Ui.K, t));
        dpBtns.addView(dpUpdInstallBtn, Ui.margins(Ui.lp(-2, tp(60)), 0, 0, dp(12), 0));
        dpUpdCheckBtn = button(c, L.s(R.string.btn_check), v -> up.checkDiPlay());
        dpBtns.addView(dpUpdCheckBtn, Ui.lp(-2, tp(60)));
        LinearLayout dpr = row(c, "CalmPlay", "", dpBtns, true);
        dpUpdTitle = (TextView) ((ViewGroup) dpr.getChildAt(0)).getChildAt(0);
        dpUpdSub = (TextView) ((ViewGroup) dpr.getChildAt(0)).getChildAt(1);
        // calm.121: riga DiPlay rimossa dal menu (DiPlay non è installato/usato). I controlli restano ma non mostrati.

        col.addView(card, topFull(14));

        col.addView(label(c, L.s(R.string.set_diag_section)), top(30));
        card = card(c);
        LinearLayout lr = row(c, L.s(R.string.log_upload_on), "", toggle(c, host.logs().enabled(), on -> host.logs().setEnabled(on)), false);
        if (!LogUploader.configured()) lr.getChildAt(1).setEnabled(false);
        logUploadSub = (TextView) ((ViewGroup) lr.getChildAt(0)).getChildAt(1);
        card.addView(lr);
        logSaveBtn = button(c, "Send now", v -> saveLog());
        LinearLayout sr = row(c, L.s(R.string.save_log), L.s(R.string.save_log_sub), logSaveBtn, false);
        logSaveSub = (TextView) ((ViewGroup) sr.getChildAt(0)).getChildAt(1);
        card.addView(sr);
        LinearLayout dr = row(c, L.s(R.string.set_diag_title), L.s(R.string.set_diag_sub),
                Ui.icon(c, R.drawable.ic_chev_right, t.sub, Math.round(30 * Ui.K)), true);
        dr.setBackground(Ui.pressable(c, 0x00000000, 0, t));
        dr.setClickable(true);
        dr.setOnClickListener(v -> {
            diagOpen = true;
            showSection(SEC_SYSTEM);
        });
        card.addView(dr);
        col.addView(card, topFull(14));

        // 1.0.4 (punto D): MG4 Store. Se l'utente l'ha tolto il launcher non lo rimette da solo: si reinstalla da qui
        if (com.mg4.launcher.svc.StoreSetup.installedCode(c) < 0
                && com.mg4.launcher.svc.StoreSetup.hasBundledStore(c)) {
            card = card(c);
            View stBtn = button(c, L.s(R.string.store_install), v -> {
                android.widget.Toast.makeText(c, L.s(R.string.store_installing), android.widget.Toast.LENGTH_SHORT).show();
                com.mg4.launcher.svc.StoreSetup.install(c, true, (ok, msg) -> post(() -> {
                    com.mg4.launcher.svc.Diag.put("store", ok ? "installato ora dalle impostazioni" : "installazione non riuscita (" + msg + ")");
                    android.widget.Toast.makeText(c, L.s(ok ? R.string.store_installed : R.string.store_failed), android.widget.Toast.LENGTH_LONG).show();
                    if (isAttachedToWindow()) showSection(SEC_SYSTEM);
                }));
            });
            card.addView(row(c, L.s(R.string.store_install), L.s(R.string.store_install_sub), stBtn, true));
            col.addView(card, topFull(14));
        }

        // 1.0.4 (punto F5): prova dell'animazione di ricarica (modalità tecnica): pacchetto scaricato oppure zip su chiavetta
        card = card(c);
        View animBtn = button(c, L.s(R.string.anim_test), v -> host.testChargeAnimation());
        card.addView(row(c, L.s(R.string.anim_test), L.s(R.string.anim_test_sub), animBtn, true));
        col.addView(card, topFull(14));

        // 1.0.3 (punto 8): Controllo funzioni, in sola lettura
        card = card(c);
        View chkBtn = button(c, L.s(R.string.check_start), v -> CheckPanel.show(this, t));
        card.addView(row(c, L.s(R.string.check_title), L.s(R.string.check_sub), chkBtn, true));
        col.addView(card, topFull(14));

        // 0.8.6-beta: disinstallazione dall'auto (rimette la home MG e toglie il launcher)
        card = card(c);
        View unBtn = button(c, L.s(R.string.btn_uninstall), v -> askUninstall());
        card.addView(row(c, L.s(R.string.uninstall_title), L.s(R.string.uninstall_sub), unBtn, false));
        col.addView(card, topFull(14));

        up.checkDiPlay();              // 1.0.6: ricontrolla DiPlay all'apertura della sezione (etichette sempre aggiornate)
        refreshUpdateViews(up.isBusy());
    }

    private void buildDiag(Context c) {
        ScrollView ds = new ScrollView(c);
        ds.setBackground(Ui.round(t.chip, dp(22)));
        diagText = Ui.text(c, "", 14, t.sub, Typeface.MONOSPACE);
        diagText.setPadding(dp(22), dp(18), dp(22), dp(18));
        diagText.setTextIsSelectable(true);
        diagText.setLineSpacing(0, 1.15f);
        ds.addView(diagText);
        content.addView(ds, Ui.margins(Ui.lpWeight(-1, 0, 1), 0, dp(24), 0, 0));
    }

    /** Salva il log completo (in background) e mostra dove è finito. */
    /** Conferma e disinstallazione del launcher; se non riesce lo si dice. */
    private void askUninstall() {
        Confirm.show(this, t, L.s(R.string.uninstall_title), L.s(R.string.uninstall_confirm),
                L.s(R.string.btn_cancel), L.s(R.string.btn_uninstall),
                () -> com.mg4.launcher.svc.SelfUninstall.run(getContext(), why -> post(() ->
                        Confirm.show(this, t, L.s(R.string.uninstall_title), L.f(R.string.uninstall_failed, why),
                                L.s(R.string.btn_cancel), "OK", () -> { }))));
    }

    private void saveLog() {
        logSaveBtn.setEnabled(false);
        logSaveBtn.setAlpha(0.5f);
        if (logSaveSub != null) logSaveSub.setText(L.s(R.string.log_saving));
        Context app = getContext().getApplicationContext();
        new Thread(() -> {
            Diag.Saved r = Diag.saveLog(app);
            main.post(() -> {
                if (logSaveBtn != null) {
                    logSaveBtn.setEnabled(true);
                    logSaveBtn.setAlpha(1f);
                }
                if (logSaveSub == null) return;
                if (r.paths.isEmpty()) {
                    logSaveSub.setText(L.s(R.string.log_failed));
                    return;
                }
                // Calm Launcher: invia subito al GitHub dei log, senza aspettare il timer
                LogUploader.requestNow();
                StringBuilder sb = new StringBuilder(L.s(r.onUsb ? R.string.log_saved_usb : R.string.log_saved)).append(' ');
                sb.append(r.paths.get(0));
                sb.append("\nSent to the log server.");
                if (!r.onUsb) sb.append('\n').append(L.s(R.string.log_usb_hint));
                logSaveSub.setSingleLine(false);
                logSaveSub.setText(sb.toString());
            });
        }, "mg4-log").start();
    }

    // =========================================================================================
    // Elementi grafici
    // =========================================================================================

    private int dp(float v) {
        return Ui.dp(getContext(), v);
    }

    private int tp(float v) {
        return Ui.tp(getContext(), v);
    }

    private LinearLayout.LayoutParams top(int m) {
        return Ui.margins(new LinearLayout.LayoutParams(-2, -2), 0, dp(m), 0, 0);
    }

    private LinearLayout.LayoutParams topFull(int m) {
        return Ui.margins(new LinearLayout.LayoutParams(-1, -2), 0, dp(m), 0, 0);
    }

    private TextView label(Context c, String s) {
        TextView tv = Ui.text(c, s.toUpperCase(L.locale()), 15, t.sub, Ui.MEDIUM);
        tv.setLetterSpacing(0.08f);
        return tv;
    }

    private LinearLayout card(Context c) {
        LinearLayout l = Ui.column(c);
        l.setBackground(Ui.round(t.chip, dp(22)));
        l.setClipToOutline(true);
        return l;
    }

    /** Riga grande: titolo + spiegazione a sinistra, comando a destra; separatore sotto se non è l'ultima. */
    /** Vista vuota a larghezza zero, per le righe solo informative (senza misure prendeva tutta la riga). */
    private static View spacer0(Context c) {
        View v = new View(c);
        v.setLayoutParams(new LinearLayout.LayoutParams(0, 0));
        return v;
    }

    /** Controlli del look del cruscotto DiPlay: colore tenuto, luminosità, preset, applica (riavvia DiPlay). */
    /** 1.0.5: interruttore ADB. Luci ambiente, extra clima e dettaglio ricarica sono promossi sulla home. */
    private void buildComfortControls(Context c, LinearLayout card) {
        card.addView(row(c, "ADB (USB debugging)",
                "Turns on Android USB debugging straight from here - the master switch for sideloading and tweaks. You still need a cable to a laptop to use it.",
                toggle(c, com.mg4.launcher.svc.AdbToggle.enabled(c), on -> {
                    if (!com.mg4.launcher.svc.AdbToggle.set(c, on)) {
                        android.widget.Toast.makeText(c, "Couldn't change ADB on this firmware", android.widget.Toast.LENGTH_LONG).show();
                    }
                }), false));
        // 1.0.5: dashcam incidenti, solo se l'app 360 è installata
        if (com.mg4.launcher.svc.DashcamClient.camInstalled(c)) {
            card.addView(row(c, "Auto-upload dashcam on crash",
                    "When the car's forward-collision warning fires, automatically save a dashcam event (the 360 app does the pre/post buffer) and upload the clips to your private GitHub, same as the logs. Needs the dashcam USB present - does nothing without it. The 'Send clip' button by the 360 button uploads on demand either way.",
                    toggle(c, prefs.dashcamAutoUpload(), on -> prefs.setDashcamAutoUpload(on)), false));
        }
    }

    // 1.0.5: cosa mostrare sulla pagina "solo mappa" (a sinistra della Home con mappa a sfondo). Si aggiungeranno
    // qui altre voci, tutte con il loro interruttore, nello stesso punto dell'orologio.
    private void buildMapPageControls(Context c, LinearLayout card) {
        if (!(prefs.mapBackground() && prefs.liveMap())) return;   // senza mappa a sfondo non c'è la pagina
        card.addView(label(c, "Map page"), top(18));
        card.addView(row(c, "Clock on the map page",
                "Show the big digital clock on the left of the full-screen map page (the page to the left of Home).",
                toggle(c, prefs.mapClock(), on -> { prefs.setMapClock(on); host.settingsChanged(true); }), false));
        card.addView(row(c, "Date on the map page",
                "Show the date under the clock on the full-screen map page.",
                toggle(c, prefs.mapDate(), on -> { prefs.setMapDate(on); host.settingsChanged(true); }), false));
    }

    /** calm.113: scheda dedicata al QUADRO (instrument cluster) — mappa, orientamento, manovra, posizione, aspetto DiPlay. */
    private void buildCluster(Context c, LinearLayout col) {
        LinearLayout card = card(c);
        card.addView(row(c, "CarPlay turns on the native cluster (recommended)",
                "Shows your CarPlay turn-by-turn on the car's OWN cluster display, using the car's native nav graphics - no CalmPlay, no screen capture. The launcher just feeds the car's cluster service the turn data read from wired CarPlay, so you keep the microphone AND get real cluster directions. ON by default. This and 'Map on the cluster' below can't both run (they'd fight for the same screen), so turning this on turns that off. If the cluster misbehaves, turn this off and reconnect CarPlay.",
                toggle(c, prefs.clusterFeed(), on -> {
                    prefs.setClusterFeed(on);
                    if (on) {
                        // esclusivo: spegni la NOSTRA Presentation sul quadro, lascia libero il renderer nativo
                        prefs.setClusterMap(false);
                        prefs.setClusterMirror(false);
                        com.mg4.launcher.svc.ClusterMap.apply(getContext(), false);
                        com.mg4.launcher.svc.ClusterFeed.start(getContext());
                        host.settingsChanged(true);
                    } else {
                        com.mg4.launcher.svc.ClusterFeed.stop();
                    }
                }), false));
        card.addView(row(c, "Map on the cluster",
                "Draws the launcher's own live map on the instrument cluster (the screen behind the wheel): your position, and the road AHEAD to your next turn drawn as a highlighted line (read from Apple/Google Maps via wired CarPlay). Only draws the line when it can confirm you're on that road, so it never shows a wrong route. Independent of CalmPlay — needs GPS + the offline map. OFF by default. If it misbehaves, turn it off; it can't stop the launcher. Everything goes to the diagnostic log.",
                toggle(c, prefs.clusterMap(), on -> {
                    prefs.setClusterMap(on);
                    if (on) {
                        // esclusivo con il feed nativo: non possono tenere lo stesso display
                        prefs.setClusterFeed(false);
                        com.mg4.launcher.svc.ClusterFeed.stop();
                    }
                    com.mg4.launcher.svc.ClusterMap.apply(getContext(), on);
                }), false));
        card.addView(row(c, "Face the way I'm driving",
                "Heading-up: the cluster map turns so straight-ahead is always up, like a sat-nav. Off = north always up. Only the cluster map turns; the head-unit map stays north.",
                toggle(c, prefs.clusterHeading(), on -> {
                    prefs.setClusterHeading(on);
                    com.mg4.launcher.svc.ClusterMap.restart(getContext());
                }), false));
        card.addView(row(c, "Next-turn banner (Apple / Google Maps)",
                "Shows the next turn — distance, road and ETA — as a banner on the cluster map, read live from wired CarPlay. Works with Apple Maps and Google Maps (Waze doesn't send this). The microphone is unaffected.",
                toggle(c, prefs.clusterTurn(), on -> {
                    prefs.setClusterTurn(on);
                    if (!on) com.mg4.launcher.svc.ClusterMap.pushTurn(false, "", "", "");
                }), false));
        card.addView(row(c, "Mirror real CarPlay map to cluster (experimental)",
                "Instead of the reconstructed line, this shows the REAL CarPlay map by capturing the main screen and drawing it on the cluster. Use with native wired CarPlay (so the mic works). If the cluster goes black, CarPlay's video is a protected surface and capture is blocked — the log will say so. Turn the main 'Map on the cluster' on too.",
                toggle(c, prefs.clusterMirror(), on -> {
                    prefs.setClusterMirror(on);
                    com.mg4.launcher.svc.ClusterMap.restart(getContext());
                }), false));
        col.addView(card, topFull(14));

        // posizione del pallino nel "buco" visibile del quadro — da regolare da FERMI
        LinearLayout pos = card(c);
        pos.addView(Ui.text(c, "Nudge map position", Ui.ts(18), t.text, Ui.MEDIUM), top(4));
        pos.addView(Ui.text(c, "Set while parked. Moves where your position sits on the cluster, so the dot lands in the window the car leaves visible.", Ui.ts(14), t.sub, Ui.REGULAR), top(4));

        final android.widget.SeekBar sx = new android.widget.SeekBar(c);
        sx.setMax(100); sx.setProgress(prefs.clusterPosX());
        sx.setLayoutParams(new LinearLayout.LayoutParams(dp(320), -2));
        final TextView sxVal = Ui.text(c, prefs.clusterPosX() + "%", Ui.ts(16), t.sub, Ui.REGULAR);
        sx.setOnSeekBarChangeListener(new android.widget.SeekBar.OnSeekBarChangeListener() {
            public void onProgressChanged(android.widget.SeekBar sb, int p, boolean u) { sxVal.setText(p + "%"); }
            public void onStartTrackingTouch(android.widget.SeekBar sb) {}
            public void onStopTrackingTouch(android.widget.SeekBar sb) { prefs.setClusterPosX(sb.getProgress()); com.mg4.launcher.svc.ClusterMap.restart(getContext()); }
        });
        pos.addView(Ui.text(c, "Left ↔ right", Ui.ts(15), t.sub, Ui.REGULAR), top(12));
        LinearLayout xBox = Ui.row(c); xBox.setGravity(Gravity.CENTER_VERTICAL);
        xBox.addView(sx); xBox.addView(sxVal, Ui.margins(Ui.lp(-2, -2), dp(10), 0, 0, 0));
        pos.addView(xBox, top(4));

        final android.widget.SeekBar sy = new android.widget.SeekBar(c);
        sy.setMax(100); sy.setProgress(prefs.clusterPosY());
        sy.setLayoutParams(new LinearLayout.LayoutParams(dp(320), -2));
        final TextView syVal = Ui.text(c, prefs.clusterPosY() + "%", Ui.ts(16), t.sub, Ui.REGULAR);
        sy.setOnSeekBarChangeListener(new android.widget.SeekBar.OnSeekBarChangeListener() {
            public void onProgressChanged(android.widget.SeekBar sb, int p, boolean u) { syVal.setText(p + "%"); }
            public void onStartTrackingTouch(android.widget.SeekBar sb) {}
            public void onStopTrackingTouch(android.widget.SeekBar sb) { prefs.setClusterPosY(sb.getProgress()); com.mg4.launcher.svc.ClusterMap.restart(getContext()); }
        });
        pos.addView(Ui.text(c, "Up ↕ down", Ui.ts(15), t.sub, Ui.REGULAR), top(12));
        LinearLayout yBox = Ui.row(c); yBox.setGravity(Gravity.CENTER_VERTICAL);
        yBox.addView(sy); yBox.addView(syVal, Ui.margins(Ui.lp(-2, -2), dp(10), 0, 0, 0));
        pos.addView(yBox, top(4));
        col.addView(pos, topFull(14));

        // calm.117: regolazione dello zoom smart (la mappa si allarga/stringe con la velocità) — vale per entrambe le mappe
        LinearLayout zc = card(c);
        zc.addView(Ui.text(c, "Map zoom", Ui.ts(18), t.text, Ui.MEDIUM), top(4));
        zc.addView(Ui.text(c, "How close the map sits while driving. The map zooms out as you speed up; this shifts the whole range. Middle is the tuned default; left = more zoomed out, right = more zoomed in.", Ui.ts(14), t.sub, Ui.REGULAR), top(4));
        final String[] zlab = {"Much further out", "Further out", "Default", "Closer in", "Much closer in"};
        final android.widget.SeekBar sz = new android.widget.SeekBar(c);
        sz.setMax(4); sz.setProgress(prefs.mapZoomBias() + 2);
        sz.setLayoutParams(new LinearLayout.LayoutParams(dp(320), -2));
        final TextView szVal = Ui.text(c, zlab[prefs.mapZoomBias() + 2], Ui.ts(16), t.sub, Ui.REGULAR);
        sz.setOnSeekBarChangeListener(new android.widget.SeekBar.OnSeekBarChangeListener() {
            public void onProgressChanged(android.widget.SeekBar sb, int p, boolean u) { szVal.setText(zlab[p]); }
            public void onStartTrackingTouch(android.widget.SeekBar sb) {}
            public void onStopTrackingTouch(android.widget.SeekBar sb) {
                prefs.setMapZoomBias(sb.getProgress() - 2);
                com.mg4.launcher.svc.ClusterMap.restart(getContext());
                host.settingsChanged(true);   // ricarica anche la mappa dell'head-unit
            }
        });
        zc.addView(szVal, top(12));
        zc.addView(sz, top(4));
        col.addView(zc, topFull(14));

        // aspetto del cluster DiPlay (colore tenuto / luminosità / preset)
        LinearLayout look = card(c);
        look.addView(Ui.text(c, "CalmPlay cluster look", Ui.ts(18), t.text, Ui.MEDIUM), top(4));
        buildClusterLook(c, look);
        col.addView(look, topFull(14));
    }

    private void buildClusterLook(Context c, LinearLayout card) {
        final android.widget.SeekBar colour = new android.widget.SeekBar(c);
        colour.setMax(100); colour.setProgress(prefs.clusterColour());
        colour.setLayoutParams(new LinearLayout.LayoutParams(dp(320), -2));
        final TextView colVal = Ui.text(c, prefs.clusterColour() + "%", Ui.ts(16), t.sub, Ui.REGULAR);
        final android.widget.SeekBar dim = new android.widget.SeekBar(c);
        dim.setMax(100); dim.setProgress(prefs.clusterDim());
        dim.setLayoutParams(new LinearLayout.LayoutParams(dp(320), -2));
        final TextView dimVal = Ui.text(c, prefs.clusterDim() + "%", Ui.ts(16), t.sub, Ui.REGULAR);

        colour.setOnSeekBarChangeListener(new android.widget.SeekBar.OnSeekBarChangeListener() {
            public void onProgressChanged(android.widget.SeekBar sb, int p, boolean u) { colVal.setText(p + "%"); }
            public void onStartTrackingTouch(android.widget.SeekBar sb) {}
            public void onStopTrackingTouch(android.widget.SeekBar sb) { prefs.setClusterColour(sb.getProgress()); saveClusterCfg(); }
        });
        dim.setOnSeekBarChangeListener(new android.widget.SeekBar.OnSeekBarChangeListener() {
            public void onProgressChanged(android.widget.SeekBar sb, int p, boolean u) { dimVal.setText(p + "%"); }
            public void onStartTrackingTouch(android.widget.SeekBar sb) {}
            public void onStopTrackingTouch(android.widget.SeekBar sb) { prefs.setClusterDim(sb.getProgress()); saveClusterCfg(); }
        });

        LinearLayout colBox = Ui.row(c); colBox.setGravity(Gravity.CENTER_VERTICAL);
        colBox.addView(colour); colBox.addView(colVal, Ui.margins(Ui.lp(-2, -2), dp(10), 0, 0, 0));
        card.addView(row(c, "Cluster: route colour kept",
                "0 = full greyscale. Higher keeps more of the route's colour against the grey map.", colBox, false));

        LinearLayout dimBox = Ui.row(c); dimBox.setGravity(Gravity.CENTER_VERTICAL);
        dimBox.addView(dim); dimBox.addView(dimVal, Ui.margins(Ui.lp(-2, -2), dp(10), 0, 0, 0));
        card.addView(row(c, "Cluster: brightness", "Lower = dimmer, calmer map.", dimBox, false));

        final int[][] pv = {{0, 55}, {0, 78}, {0, 32}, {20, 60}, {35, 60}, {55, 62}, {12, 72}, {22, 34}, {14, 22}};
        final String[] pn = {"Full grey", "Grey soft", "Grey dark", "Route subtle", "Route hi-lite", "Route bold", "Soft calm", "Night", "Very dark"};
        card.addView(Ui.text(c, "Presets", Ui.ts(18), t.text, Ui.MEDIUM), top(16));
        card.addView(Ui.text(c, "Tap a look (preview is your map), then press Apply.", Ui.ts(14), t.sub, Ui.REGULAR), top(4));
        LinearLayout grid = Ui.column(c);
        LinearLayout gr = null;
        for (int i = 0; i < pv.length; i++) {
            if (i % 3 == 0) {
                gr = Ui.row(c);
                grid.addView(gr, Ui.margins(new LinearLayout.LayoutParams(-1, -2), 0, i == 0 ? 0 : dp(8), 0, 0));
            }
            final int cc = pv[i][0], dd = pv[i][1];
            LinearLayout cell = Ui.column(c);
            cell.setGravity(Gravity.CENTER_HORIZONTAL);
            cell.setBackground(Ui.pressable(c, t.chip, 12 * Ui.K, t));
            cell.setClickable(true);
            cell.setPadding(dp(8), dp(8), dp(8), dp(10));
            android.widget.ImageView iv = new android.widget.ImageView(c);
            iv.setImageBitmap(asset(c, "cluster-presets/p" + i + ".png"));
            iv.setScaleType(android.widget.ImageView.ScaleType.FIT_CENTER);
            cell.addView(iv, new LinearLayout.LayoutParams(-1, dp(84)));
            cell.addView(Ui.text(c, pn[i], Ui.ts(14), t.text, Ui.MEDIUM), Ui.margins(Ui.lp(-2, -2), 0, dp(6), 0, 0));
            cell.setOnClickListener(v -> {
                prefs.setClusterColour(cc); prefs.setClusterDim(dd);
                colour.setProgress(cc); dim.setProgress(dd); saveClusterCfg();
            });
            gr.addView(cell, Ui.margins(Ui.lpWeight(0, -2, 1f), i % 3 == 0 ? 0 : dp(8), 0, 0, 0));
        }
        card.addView(grid, top(10));

        TextView apply = Ui.text(c, "Apply", Ui.ts(17), t.text, Ui.MEDIUM);
        apply.setGravity(Gravity.CENTER); apply.setPadding(tp(22), 0, tp(22), 0);
        apply.setBackground(Ui.pressable(c, t.chip, 14 * Ui.K, t)); apply.setClickable(true);
        apply.setOnClickListener(v -> { saveClusterCfg(); host.reconnectDiplay(); });
        card.addView(row(c, "Apply to the dash",
                "Saves these and restarts CalmPlay so the cluster picks them up.", apply, false));

        card.addView(row(c, "Live map as full-screen background (experimental)",
                "Off: the map stays in its panel, as now. On: the live map fills the whole screen behind the boxes.",
                toggle(c, prefs.mapBackground(), on -> { prefs.setMapBackground(on); host.settingsChanged(true); }), false));
    }

    private android.graphics.Bitmap asset(Context c, String path) {
        try (java.io.InputStream in = c.getAssets().open(path)) {
            return android.graphics.BitmapFactory.decodeStream(in);
        } catch (Exception e) { return null; }
    }

    private void saveClusterCfg() {
        com.mg4.launcher.svc.ClusterCfg.write(getContext(), prefs.clusterColour(), prefs.clusterDim());
    }

    private LinearLayout row(Context c, String title, String sub, View right, boolean last) {
        LinearLayout r = Ui.row(c);
        r.setMinimumHeight(tp(96));
        r.setPadding(dp(28), dp(14), dp(28), dp(14));
        if (!last) {
            GradientDrawable line = new GradientDrawable();
            line.setColor(t.chip);
            r.setBackground(new android.graphics.drawable.LayerDrawable(new android.graphics.drawable.Drawable[]{
                    new android.graphics.drawable.ColorDrawable(t.track), line}) {{
                setLayerInset(1, 0, 0, 0, dp(1));
            }});
        }
        LinearLayout tx = Ui.column(c);
        tx.addView(Ui.text(c, title, 24, t.text, Ui.REGULAR));
        TextView st = Ui.text(c, sub, 17, t.sub, Ui.REGULAR);
        tx.addView(st, Ui.margins(new LinearLayout.LayoutParams(-2, -2), 0, dp(6), 0, 0));
        if (sub.isEmpty()) st.setVisibility(GONE);
        r.addView(tx, Ui.margins(Ui.lpWeight(0, -2, 1), 0, 0, dp(20), 0));
        r.addView(right);
        return r;
    }

    /** Pulsante secondario di una riga (sfondo pannello sulla scheda). */
    private TextView button(Context c, String text, View.OnClickListener l) {
        TextView b = Ui.text(c, text, Ui.ts(20), t.text, Ui.MEDIUM);
        b.setGravity(Gravity.CENTER);
        b.setPadding(tp(26), 0, tp(26), 0);
        b.setMinHeight(tp(60));
        b.setBackground(Ui.pressable(c, t.panel, 16 * Ui.K, t));
        b.setClickable(true);
        b.setOnClickListener(l);
        b.setLayoutParams(Ui.lp(-2, tp(60)));
        return b;
    }

    /** Scelta a pulsanti (tema, dimensione, lingua, guida): selezionata = colori invertiti. */
    private TextView choice(Context c, String text, boolean on, View.OnClickListener l) {
        TextView b = Ui.text(c, text, Ui.ts(20), on ? t.panel : t.text, Ui.MEDIUM);
        b.setGravity(Gravity.CENTER);
        b.setPadding(tp(26), 0, tp(26), 0);
        b.setSingleLine(true);
        b.setBackground(on ? Ui.round(t.text, tp(16)) : Ui.pressable(c, t.chip, 16 * Ui.K, t));
        b.setClickable(true);
        b.setOnClickListener(l);
        b.setLayoutParams(new ViewGroup.LayoutParams(-2, tp(60)));
        return b;
    }

    /** Miniatura di un cerchio: cerchio con la gomma intorno, bordo come i colori se è quello scelto. */
    private View wheelThumb(Context c, int idx, boolean selected, View.OnClickListener l) {
        FrameLayout f = new FrameLayout(c);
        GradientDrawable g = new GradientDrawable();
        g.setShape(GradientDrawable.OVAL);
        g.setColor(0xFF1B1B1C);   // gomma
        g.setStroke(dp(selected ? 4 : 1), selected ? t.text : t.track);
        f.setBackground(g);
        android.widget.ImageView iv = new android.widget.ImageView(c);
        iv.setImageResource(Prefs.WHEEL_RES[idx]);
        iv.setScaleType(android.widget.ImageView.ScaleType.FIT_CENTER);
        int pad = tp(13);
        f.addView(iv, new FrameLayout.LayoutParams(-1, -1));
        ((FrameLayout.LayoutParams) iv.getLayoutParams()).setMargins(pad, pad, pad, pad);
        f.setContentDescription(L.s(Prefs.WHEEL_NAMES[idx]));
        f.setClickable(true);
        f.setOnClickListener(l);
        return f;
    }

    private View swatch(Context c, int color, boolean selected, String desc, View.OnClickListener l) {
        FrameLayout f = new FrameLayout(c);
        GradientDrawable g = new GradientDrawable();
        g.setShape(GradientDrawable.OVAL);
        g.setColor(color);
        g.setStroke(dp(selected ? 4 : 1), selected ? t.text : t.track);
        f.setBackground(g);
        f.setContentDescription(desc);
        f.setClickable(true);
        f.setOnClickListener(l);
        return f;
    }

    private interface OnToggle {
        void changed(boolean on);
    }

    private Toggle toggle(Context c, boolean on, OnToggle l) {
        Toggle tg = new Toggle(c, on, l);
        tg.setLayoutParams(Ui.lp(tp(76), tp(44)));
        return tg;
    }

    /** Interruttore disegnato con i colori del tema (acceso = colore testo, spento = binario). */
    private final class Toggle extends View {
        private boolean on;
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF r = new RectF();

        Toggle(Context c, boolean on, OnToggle l) {
            super(c);
            this.on = on;
            setClickable(true);
            setOnClickListener(v -> {
                this.on = !this.on;
                invalidate();
                com.mg4.launcher.svc.Sfx.toggle(this.on);   // 1.0.5: suono diverso acceso/spento
                l.changed(this.on);
            });
        }

        @Override
        public void setEnabled(boolean enabled) {
            super.setEnabled(enabled);
            setAlpha(enabled ? 1f : 0.4f);
        }

        @Override
        protected void onDraw(Canvas cv) {
            float w = getWidth(), h = getHeight(), pad = h * 4f / 44f, d = h - 2 * pad;
            r.set(0, 0, w, h);
            p.setColor(on ? t.text : t.track);
            cv.drawRoundRect(r, h / 2, h / 2, p);
            p.setColor(on ? t.panel : t.sub);
            float cx = on ? w - pad - d / 2 : pad + d / 2;
            cv.drawCircle(cx, h / 2, d / 2, p);
        }
    }

    /** Riga di pulsanti che va a capo quando non c'è spazio (lingue, guida a dimensioni grandi). */
    private final class Flow extends ViewGroup {
        private final int gap = dp(12);

        Flow(Context c) {
            super(c);
        }

        @Override
        protected void onMeasure(int ws, int hs) {
            int max = MeasureSpec.getSize(ws);
            int x = 0, y = 0, lineH = 0;
            for (int i = 0; i < getChildCount(); i++) {
                View v = getChildAt(i);
                v.measure(MeasureSpec.makeMeasureSpec(max, MeasureSpec.AT_MOST), MeasureSpec.makeMeasureSpec(v.getLayoutParams().height, MeasureSpec.EXACTLY));
                if (x > 0 && x + v.getMeasuredWidth() > max) {
                    x = 0;
                    y += lineH + gap;
                    lineH = 0;
                }
                x += v.getMeasuredWidth() + gap;
                lineH = Math.max(lineH, v.getMeasuredHeight());
            }
            setMeasuredDimension(max, y + lineH);
        }

        @Override
        protected void onLayout(boolean changed, int l, int tt, int rr, int b) {
            int max = rr - l, x = 0, y = 0, lineH = 0;
            for (int i = 0; i < getChildCount(); i++) {
                View v = getChildAt(i);
                int w = v.getMeasuredWidth(), h = v.getMeasuredHeight();
                if (x > 0 && x + w > max) {
                    x = 0;
                    y += lineH + gap;
                    lineH = 0;
                }
                int left = rhd ? max - x - w : x;   // con la guida a destra le scelte partono da destra
                v.layout(left, y, left + w, y + h);
                x += w + gap;
                lineH = Math.max(lineH, h);
            }
        }
    }

    // =========================================================================================
    // Aggiornamento continuo (stato log e diagnostica)
    // =========================================================================================

    private String logUploadText() {
        Context c = getContext();
        if (!LogUploader.configured()) return L.s(R.string.log_upload_nokey);
        if (!host.logs().enabled()) return L.s(R.string.log_upload_off);
        String st = LogUploader.status();
        if (st.startsWith("ok ")) return L.f(R.string.log_upload_last, st.substring(3));
        if (st.startsWith("errore ")) return L.f(R.string.log_upload_error, st.substring(7));
        return L.s(R.string.log_upload_never);
    }

    private final Runnable refreshTick = new Runnable() {
        @Override
        public void run() {
            main.removeCallbacks(this);
            if (diagText == null && logUploadSub == null) return;
            if (diagText != null) {
                String d = Diag.dump();
                diagText.setText(d.isEmpty() ? L.s(R.string.diag_waiting) : d);
            }
            if (logUploadSub != null) {
                logUploadSub.setVisibility(VISIBLE);
                logUploadSub.setText(logUploadText());
            }
            if (isAttachedToWindow()) main.postDelayed(this, 1000);
        }
    };

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        refreshTick.run();
        com.mg4.launcher.svc.LogoPacks.get(getContext()).addListener(logoListener);
    }

    @Override
    protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        main.removeCallbacks(refreshTick);
        // posizione al momento della chiusura: se le impostazioni si ricreano subito (tema, dimensione) si riparte da qui
        if (curScroll != null) {
            keptSection = curKey;
            keptY = curScroll.getScrollY();
            keptAt = SystemClock.uptimeMillis();
        }
        host.updater().setListener(null);
        com.mg4.launcher.svc.LogoPacks.get(getContext()).removeListener(logoListener);
    }
}
