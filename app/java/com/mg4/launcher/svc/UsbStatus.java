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
        if (!probed) { probed = true; try { probe(c.getApplicationContext()); } catch (Throwable ignored) {} }
    }

    private static boolean probed;

    /**
     * calm.157 — sonda una-tantum per trovare, sul VERO dispositivo, chi comanda il modo USB (host/OTG):
     * elenca le app di sistema "ingegneria/fabbrica/USB/SAIC" con le loro schermate (activity), le proprietà
     * sys.usb.* e i nodi sysfs del controller USB. Così si trova il percorso esatto per questa auto invece di
     * tirare a indovinare dai forum. Sola lettura.
     */
    private static void probe(Context app) {
        try {
            android.content.pm.PackageManager pm = app.getPackageManager();
            java.util.List<android.content.pm.PackageInfo> pkgs =
                    pm.getInstalledPackages(android.content.pm.PackageManager.GET_ACTIVITIES);
            StringBuilder sb = new StringBuilder();
            int hits = 0;
            for (android.content.pm.PackageInfo pi : pkgs) {
                String pkg = pi.packageName == null ? "" : pi.packageName.toLowerCase(java.util.Locale.US);
                if (!(pkg.contains("usb") || pkg.contains("otg") || pkg.contains("engineer") || pkg.contains("factory")
                        || pkg.contains("saic") || pkg.contains("hardware") || pkg.contains("diag") || pkg.contains(".eng")
                        || pkg.contains("settings") || pkg.contains("mirror") || pkg.contains("allgo"))) continue;
                sb.append("\n• ").append(pi.packageName);
                if (pi.activities != null) {
                    int n = 0;
                    for (android.content.pm.ActivityInfo a : pi.activities) {
                        String an = a.name == null ? "" : a.name.toLowerCase(java.util.Locale.US);
                        if (an.contains("usb") || an.contains("otg") || an.contains("host") || an.contains("engineer")
                                || an.contains("factory") || an.contains("hardware") || an.contains("mode")) {
                            sb.append("\n    ▸ ").append(a.name);
                            if (++n >= 8) break;
                        }
                    }
                }
                if (++hits >= 40) break;
            }
            Diag.put("usb.sonda.app", hits == 0 ? "nessun pacchetto rilevante" : sb.toString());

            // proprietà e nodi di sistema del controller USB (modo host/device)
            StringBuilder ps = new StringBuilder();
            String[] keys = {"sys.usb.config", "sys.usb.state", "sys.usb.controller", "persist.sys.usb.config",
                    "vendor.usb.controller", "ro.usb.otg", "persist.vendor.usb.otg"};
            for (String k : keys) { String v = prop(k); if (v != null) ps.append(k).append('=').append(v).append("  "); }
            Diag.put("usb.sonda.prop", ps.length() == 0 ? "nessuna" : ps.toString());

            String[] nodes = {"/sys/class/udc", "/sys/devices/platform",
                    "/sys/bus/platform/drivers/dwc3", "/sys/kernel/debug/usb/devices"};
            StringBuilder ns = new StringBuilder();
            for (String path : nodes) {
                try {
                    java.io.File f = new java.io.File(path);
                    if (f.exists()) {
                        ns.append(path).append(f.isDirectory() ? " (dir" : " (file");
                        String[] kids = f.isDirectory() ? f.list() : null;
                        if (kids != null && kids.length > 0) {
                            ns.append(": ");
                            for (int i = 0; i < kids.length && i < 10; i++) ns.append(kids[i]).append(' ');
                        }
                        ns.append(") ");
                    }
                } catch (Throwable ignored) {}
            }
            // cerca un nodo dr_mode/role/mode sotto dwc3 (controller tipico su questi SoC)
            String dr = findDrMode(new java.io.File("/sys/devices/platform"), 0);
            if (dr != null) ns.append(" dr_mode@").append(dr);
            Diag.put("usb.sonda.sysfs", ns.length() == 0 ? "niente di leggibile" : ns.toString());
        } catch (Throwable e) {
            Diag.put("usb.sonda", "errore: " + e);
        }
    }

    private static String findDrMode(java.io.File dir, int depth) {
        if (dir == null || depth > 4) return null;
        try {
            java.io.File[] kids = dir.listFiles();
            if (kids == null) return null;
            for (java.io.File f : kids) {
                String nm = f.getName();
                if (f.isFile() && (nm.equals("dr_mode") || nm.equals("mode") || nm.equals("role"))) {
                    String v = readFirst(f);
                    return f.getParentFile().getName() + "/" + nm + "=" + (v == null ? "?" : v);
                }
            }
            for (java.io.File f : kids) {
                if (f.isDirectory() && (f.getName().contains("usb") || f.getName().contains("dwc") || f.getName().contains("otg"))) {
                    String r = findDrMode(f, depth + 1);
                    if (r != null) return r;
                }
            }
        } catch (Throwable ignored) {}
        return null;
    }

    private static String readFirst(java.io.File f) {
        BufferedReader r = null;
        try { r = new BufferedReader(new InputStreamReader(new java.io.FileInputStream(f)));
            String l = r.readLine(); return l == null ? null : l.trim();
        } catch (Throwable e) { return null; }
        finally { if (r != null) try { r.close(); } catch (Throwable ignored) {} }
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
