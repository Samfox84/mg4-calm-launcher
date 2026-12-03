package com.mg4.launcher.ui;

import android.annotation.SuppressLint;
import android.content.Context;
import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.webkit.JavascriptInterface;
import android.webkit.WebView;
import android.widget.FrameLayout;

import com.mg4.launcher.svc.Diag;
import com.mg4.launcher.svc.VehicleClient;

import org.json.JSONArray;
import org.json.JSONObject;

/**
 * calm.156 — Modalità Sport: display stile volante F1 (McLaren) in una WebView.
 *
 * La grafica è app/assets/sports/index.html (verificata al render 1920×720). Qui si calcolano i dati "vivi"
 * e si spingono nella pagina con window.sportsUpdate(...). Niente marce vere nell'auto: la marcia è VIRTUALE,
 * calcolata dalla velocità (fasce in mph approvate da Sam). Potenza e rigenerazione sono STIMATE
 * dall'accelerazione (l'auto non espone i kW istantanei). PSI gomme, velocità, batteria e autonomia sono reali.
 */
@SuppressLint({"SetJavaScriptEnabled", "AddJavascriptInterface"})
public final class SportsView extends FrameLayout {

    public interface OnClose { void close(); }

    private final WebView web;
    private final SensorManager sensors;
    private final Sensor accel;
    private OnClose onClose;
    private boolean loaded, visible;

    // stima potenza/rigenerazione e tempi
    private static final float MASS = 1700f;          // kg (stima MG4)
    private static final float PACK_KWH = 64f;        // kWh (stima)
    private float lastSpeed = Float.NaN;              // km/h
    private long lastTs;
    private float kwSmooth = 0f;
    private float topKmh = 0f, gMax = 0f, gNow = 0f;
    private long launchTs = 0;                         // inizio accelerazione da fermo
    private long best060 = 0, best0100 = 0;           // ms, 0 = non registrato
    private long tripStartTs = 0;
    private double tripMeters = 0;
    private float socAtStart = -1;

    private final Handler ui = new Handler(Looper.getMainLooper());
    private VehicleClient.State last;

    private final Runnable tick = new Runnable() {
        @Override public void run() {
            if (!visible) return;
            push();
            ui.postDelayed(this, 500);
        }
    };

    private final SensorEventListener sensorL = new SensorEventListener() {
        @Override public void onSensorChanged(SensorEvent e) {
            float ax = e.values[0], ay = e.values[1], az = e.values[2];
            double mag = Math.sqrt(ax * ax + ay * ay + az * az);
            gNow = (float) Math.abs(mag - 9.81) / 9.81f;
            if (gNow > gMax && gNow < 3f) gMax = gNow;   // scarta picchi assurdi (urti/sensore)
        }
        @Override public void onAccuracyChanged(Sensor s, int a) {}
    };

    public SportsView(Context c) {
        super(c);
        web = new WebView(c);
        web.getSettings().setJavaScriptEnabled(true);
        web.getSettings().setDomStorageEnabled(true);
        web.getSettings().setAllowFileAccess(true);
        web.getSettings().setAllowFileAccessFromFileURLs(true);
        web.getSettings().setMediaPlaybackRequiresUserGesture(false);   // i suoni partono da soli
        web.setBackgroundColor(0xFF0A0A0B);
        web.addJavascriptInterface(new Bridge(), "AndroidSports");
        web.setWebViewClient(new android.webkit.WebViewClient() {
            @Override public void onPageFinished(WebView v, String u) { loaded = true; if (visible) push(); }
        });
        web.loadUrl("file:///android_asset/sports/index.html");
        addView(web, new LayoutParams(-1, -1));

        sensors = (SensorManager) c.getSystemService(Context.SENSOR_SERVICE);
        accel = sensors != null ? sensors.getDefaultSensor(Sensor.TYPE_ACCELEROMETER) : null;
    }

    public void setOnClose(OnClose cb) { this.onClose = cb; }

    /** Apre la modalità Sport: avvia tracciamento sessione, suono e animazione d'ingresso. */
    public void activate() {
        visible = true;
        setVisibility(VISIBLE);
        tripStartTs = SystemClock.elapsedRealtime();
        tripMeters = 0;
        socAtStart = last != null ? last.soc : -1;
        topKmh = 0; gMax = 0; best060 = 0; best0100 = 0; launchTs = 0;
        if (accel != null) try { sensors.registerListener(sensorL, accel, SensorManager.SENSOR_DELAY_GAME); } catch (Throwable ignored) {}
        if (loaded) try { web.evaluateJavascript("window.sportsActivate&&window.sportsActivate()", null); } catch (Throwable ignored) {}
        ui.removeCallbacks(tick); ui.post(tick);
        Diag.put("sport", "attivata");
    }

    public void deactivate() {
        visible = false;
        setVisibility(GONE);
        if (accel != null) try { sensors.unregisterListener(sensorL); } catch (Throwable ignored) {}
        ui.removeCallbacks(tick);
        Diag.put("sport", "chiusa");
    }

    public boolean isActive() { return visible; }

    /** Alimentato dalla stessa onVehicle della home. */
    public void onVehicle(VehicleClient.State s) {
        last = s;
        if (visible) push();
    }

    private String virtualGear(VehicleClient.State s) {
        int g = s.gearRaw;
        if (g == VehicleClient.GEAR_P) return "P";
        if (g == 2) return "R";
        if (g == 3) return "N";
        float mph = (Float.isNaN(s.speedKmh) ? 0 : Math.abs(s.speedKmh)) / 1.609344f;
        if (mph < 5) return "1";
        if (mph < 15) return "2";
        if (mph < 28) return "3";
        if (mph < 45) return "4";
        if (mph < 65) return "5";
        if (mph < 90) return "6";
        return "7";
    }

    private void updateDerived(VehicleClient.State s) {
        long now = SystemClock.elapsedRealtime();
        float v = Float.isNaN(s.speedKmh) ? 0 : Math.abs(s.speedKmh);
        if (!Float.isNaN(lastSpeed) && lastTs != 0) {
            float dt = (now - lastTs) / 1000f;
            if (dt > 0.05f && dt < 3f) {
                float a = ((v - lastSpeed) / 3.6f) / dt;          // m/s²
                float ms = v / 3.6f;
                float kw = MASS * a * ms / 1000f;                 // stima P = m·a·v
                kwSmooth += (kw - kwSmooth) * 0.4f;               // smoothing
                tripMeters += ms * dt;
            }
        }
        lastSpeed = v; lastTs = now;
        if (v > topKmh) topKmh = v;

        // 0–60 mph (96.56) e 0–100 km/h da partenza ferma
        if (v < 2f) launchTs = now;
        else if (launchTs != 0) {
            long el = now - launchTs;
            if (v >= 96.56f && (best060 == 0 || el < best060)) best060 = el;
            if (v >= 100f && (best0100 == 0 || el < best0100)) best0100 = el;
        }
    }

    private static String fmtTime(long ms) {
        if (ms <= 0) return "—";
        long t = ms / 1000;
        return String.format(java.util.Locale.US, "%d:%02d:%02d", t / 3600, (t % 3600) / 60, t % 60);
    }

    private static String psi(float bar) {
        if (Float.isNaN(bar) || bar <= 0) return "—";
        return String.valueOf(Math.round(bar * 14.5038f));
    }

    private void push() {
        VehicleClient.State s = last;
        if (!loaded || s == null) return;
        updateDerived(s);
        try {
            JSONObject o = new JSONObject();
            o.put("gear", virtualGear(s));
            o.put("speed", Float.isNaN(s.speedKmh) ? 0 : Math.round(Math.abs(s.speedKmh)));
            float kw = kwSmooth;
            o.put("kw", Math.round(Math.max(kw, 0)));
            o.put("powerPct", Math.max(0, Math.min(100, Math.round(kw / 150f * 100))));
            o.put("regPct", Math.max(0, Math.min(100, Math.round(-kw / 70f * 100))));
            o.put("drsPct", s.soc >= 0 && s.soc <= 100 ? Math.round(s.soc) : 0);
            if (s.soc >= 0) o.put("battery", Math.round(s.soc));
            o.put("ttime", fmtTime(tripStartTs == 0 ? 0 : SystemClock.elapsedRealtime() - tripStartTs));
            double km = tripMeters / 1000.0;
            o.put("trip", String.format(java.util.Locale.US, "%.1f km · trip", km));
            // efficienza stimata da consumo batteria
            if (socAtStart >= 0 && s.soc >= 0 && socAtStart > s.soc && km > 0.3) {
                double usedKwh = (socAtStart - s.soc) / 100.0 * PACK_KWH;
                if (usedKwh > 0.05) {
                    double miPerKwh = (km / 1.609344) / usedKwh;
                    o.put("eff", String.format(java.util.Locale.US, "%.1f mi/kWh", miPerKwh));
                }
            }
            JSONArray p = new JSONArray();
            float[] tb = s.tireBar;
            p.put(psi(tb[0])); p.put(psi(tb[1])); p.put(psi(tb[2])); p.put(psi(tb[3]));
            o.put("psi", p);
            JSONArray b = new JSONArray();
            b.put(best060 == 0 ? "—" : String.format(java.util.Locale.US, "%.1f", best060 / 1000f));
            b.put(best0100 == 0 ? "—" : String.format(java.util.Locale.US, "%.1f", best0100 / 1000f));
            b.put(topKmh > 0 ? String.valueOf(Math.round(topKmh)) : "—");
            b.put(gMax > 0 ? String.format(java.util.Locale.US, "%.2f", gMax) : "—");
            o.put("best", b);
            final String js = "window.sportsUpdate&&window.sportsUpdate(" + o.toString() + ")";
            web.evaluateJavascript(js, null);
        } catch (Throwable e) {
            Diag.put("sport", "push errore " + e);
        }
    }

    private final class Bridge {
        @JavascriptInterface public void close() {
            ui.post(() -> { if (onClose != null) onClose.close(); });
        }
    }
}
