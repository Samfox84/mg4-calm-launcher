package com.mg4.launcher.svc;

import android.app.DownloadManager;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.net.Uri;
import android.os.Environment;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 1.0.7: scarica e installa WhatsApp. Risolve ogni volta il link APK corrente dalla pagina ufficiale
 * (il link diretto è firmato e scade), poi usa DownloadManager (funziona anche senza browser) e lancia
 * l'installazione di sistema al termine.
 */
public final class WaInstall {

    private static final String PAGE = "https://www.whatsapp.com/android/";
    private static final Pattern APK = Pattern.compile("https://[^\"'\\s\\\\]*WhatsApp\\.apk[^\"'\\s\\\\]*");

    private WaInstall() {}

    /** Avvia il download in background (rete fuori dal thread UI). cb riceve un messaggio leggibile. */
    public static void download(final Context c, final Cb cb) {
        new Thread(() -> {
            try {
                String url = resolve();
                if (url == null) {
                    // niente link diretto: apri la pagina ufficiale nel browser come ripiego
                    open(c, Intent.ACTION_VIEW, PAGE);
                    post(cb, "Opened WhatsApp's download page");
                    return;
                }
                enqueue(c, url);
                post(cb, "Downloading WhatsApp...");
            } catch (Throwable t) {
                try { open(c, Intent.ACTION_VIEW, PAGE); } catch (Throwable ignore) {}
                post(cb, "Opened WhatsApp's download page");
            }
        }).start();
    }

    private static String resolve() throws Exception {
        HttpURLConnection con = (HttpURLConnection) new URL(PAGE).openConnection();
        con.setInstanceFollowRedirects(true);
        con.setConnectTimeout(15000);
        con.setReadTimeout(15000);
        con.setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android 9)");
        con.connect();
        StringBuilder sb = new StringBuilder();
        try (BufferedReader r = new BufferedReader(new InputStreamReader(con.getInputStream()))) {
            String line;
            while ((line = r.readLine()) != null) {
                sb.append(line);
                if (sb.length() > 2_000_000) break;
            }
        } finally {
            con.disconnect();
        }
        Matcher m = APK.matcher(sb);
        if (m.find()) return m.group().replace("&amp;", "&");
        return null;
    }

    private static void enqueue(Context c, String url) {
        DownloadManager dm = (DownloadManager) c.getSystemService(Context.DOWNLOAD_SERVICE);
        DownloadManager.Request req = new DownloadManager.Request(Uri.parse(url));
        req.setMimeType("application/vnd.android.package-archive");
        req.setTitle("WhatsApp");
        req.setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, "WhatsApp.apk");
        req.setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED);
        final long id = dm.enqueue(req);
        final Context app = c.getApplicationContext();
        BroadcastReceiver rx = new BroadcastReceiver() {
            @Override public void onReceive(Context ctx, Intent i) {
                try {
                    long got = i.getLongExtra(DownloadManager.EXTRA_DOWNLOAD_ID, -1);
                    if (got != id) return;
                    app.unregisterReceiver(this);
                    Uri uri = dm.getUriForDownloadedFile(id);
                    if (uri == null) return;
                    Intent inst = new Intent(Intent.ACTION_VIEW);
                    inst.setDataAndType(uri, "application/vnd.android.package-archive");
                    inst.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_GRANT_READ_URI_PERMISSION);
                    app.startActivity(inst);
                } catch (Throwable ignore) {}
            }
        };
        app.registerReceiver(rx, new IntentFilter(DownloadManager.ACTION_DOWNLOAD_COMPLETE));
    }

    private static void open(Context c, String action, String uri) {
        Intent i = new Intent(action, Uri.parse(uri));
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        c.startActivity(i);
    }

    private static void post(Cb cb, String msg) {
        if (cb != null) try { cb.onResult(msg); } catch (Throwable ignore) {}
    }

    public interface Cb { void onResult(String msg); }
}
