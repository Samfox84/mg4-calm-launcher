package com.mg4.launcher.svc;

import android.content.Context;
import android.hardware.usb.UsbAccessory;
import android.hardware.usb.UsbDevice;
import android.hardware.usb.UsbManager;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.util.Map;

/**
 * calm.155 — Riporta nei log cosa vede il sistema sulle porte USB, per capire la porta USB-C.
 *
 * Sull'MG4 la USB-C è la porta OTG: se è in modo "device/OTG" (non "host") non legge le chiavette e non
 * alimenta un telefono — comportamento che somiglia a una porta "rotta" ma non lo è. La USB-A è invece host
 * (legge le chiavette, carica). Questa classe scrive una riga in diagnostica con: i dispositivi host visti,
 * gli accessori OTG, e il modo USB corrente (sys.usb.state/config). Sola lettura: non cambia nulla.
 *
 * Limite onesto: l'API USB di Android non dice QUALE porta fisica (A o C) — dice solo cosa il livello USB vede
 * nel complesso e in che modo è configurato. Ma questo basta a distinguere "porta in modo OTG/device" (quindi
 * non legge/non carica) da un vero guasto.
 */
public final class UsbStatus {
    private UsbStatus() {}

    public static void report(Context c) {
        try {
            Context app = c.getApplicationContext();
            UsbManager um = (UsbManager) app.getSystemService(Context.USB_SERVICE);
            StringBuilder sb = new StringBuilder();
            if (um == null) {
                sb.append("UsbManager non disponibile");
            } else {
                Map<String, UsbDevice> devs = um.getDeviceList();
                int nd = devs == null ? 0 : devs.size();
                sb.append("dispositivi host: ").append(nd);
                if (devs != null) {
                    for (UsbDevice d : devs.values()) {
                        sb.append(" · ").append(name(d))
                          .append(" (vid ").append(d.getVendorId())
                          .append(" pid ").append(d.getProductId())
                          .append(" classe ").append(d.getDeviceClass()).append(')');
                    }
                }
                try {
                    UsbAccessory[] acc = um.getAccessoryList();
                    sb.append(" · accessori OTG: ").append(acc == null ? 0 : acc.length);
                } catch (Throwable ignored) {
                }
            }
            String state = prop("sys.usb.state");
            String cfg = prop("sys.usb.config");
            if (state != null) sb.append(" · modo USB: ").append(state);
            if (cfg != null) sb.append(" · config: ").append(cfg);
            Diag.put("usb.stato", sb.toString());
        } catch (Throwable e) {
            Diag.put("usb.stato", "errore lettura: " + e);
        }
    }

    private static String name(UsbDevice d) {
        try {
            String n = d.getProductName();
            if (n != null && !n.isEmpty()) return n;
        } catch (Throwable ignored) {
        }
        try {
            return d.getDeviceName();
        } catch (Throwable e) {
            return "?";
        }
    }

    private static String prop(String key) {
        BufferedReader r = null;
        try {
            Process p = Runtime.getRuntime().exec(new String[]{"getprop", key});
            r = new BufferedReader(new InputStreamReader(p.getInputStream()));
            String line = r.readLine();
            if (line != null) line = line.trim();
            return (line == null || line.isEmpty()) ? null : line;
        } catch (Throwable e) {
            return null;
        } finally {
            if (r != null) try { r.close(); } catch (Throwable ignored) {}
        }
    }
}
