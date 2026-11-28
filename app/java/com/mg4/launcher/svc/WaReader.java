package com.mg4.launcher.svc;

import android.app.Notification;
import android.os.Bundle;
import android.service.notification.NotificationListenerService;
import android.service.notification.StatusBarNotification;

/**
 * 1.0.7: ascolta le notifiche di WhatsApp (una volta che l'utente ha dato "accesso alle notifiche")
 * e le passa alla home, che mostra un banner calmo. Stesso processo dell'app: usa un sink statico.
 */
public class WaReader extends NotificationListenerService {

    public interface Sink { void onWa(String sender, String text); }
    public static volatile Sink sink;

    @Override
    public void onNotificationPosted(StatusBarNotification sbn) {
        try {
            if (sbn == null || !"com.whatsapp".equals(sbn.getPackageName())) return;
            Notification n = sbn.getNotification();
            if (n == null) return;
            Bundle x = n.extras;
            if (x == null) return;
            CharSequence title = x.getCharSequence(Notification.EXTRA_TITLE);
            CharSequence text = x.getCharSequence(Notification.EXTRA_TEXT);
            if (text == null) return;
            String msg = text.toString().trim();
            if (msg.isEmpty()) return;
            // salta i riassunti tipo "3 nuovi messaggi" / "messaggi da N chat"
            String low = msg.toLowerCase();
            if (low.matches(".*\\d+\\s+(new messages|messages|nuovi messaggi|messaggi).*")) return;
            String sender = title == null ? "WhatsApp" : title.toString();
            Sink s = sink;
            if (s != null) s.onWa(sender, msg);
        } catch (Throwable ignore) {}
    }

    @Override public void onNotificationRemoved(StatusBarNotification sbn) {}
}
