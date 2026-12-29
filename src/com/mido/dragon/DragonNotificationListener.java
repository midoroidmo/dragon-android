package com.mido.dragon;

import android.app.Notification;
import android.app.RemoteInput;
import android.content.Intent;
import android.os.Bundle;
import android.service.notification.NotificationListenerService;
import android.service.notification.StatusBarNotification;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashMap;
import java.util.Map;

public class DragonNotificationListener extends NotificationListenerService {
    public static final Deque<String> recent = new ArrayDeque<>();
    public static final Deque<String> whatsapp = new ArrayDeque<>();
    private static final Map<String, Notification.Action> replyActions = new HashMap<>();
    private static DragonNotificationListener instance;

    @Override public void onListenerConnected() { instance = this; }

    @Override public void onNotificationPosted(StatusBarNotification sbn) {
        try {
            CharSequence title = sbn.getNotification().extras.getCharSequence("android.title");
            CharSequence text = sbn.getNotification().extras.getCharSequence("android.text");
            String line = sbn.getPackageName() + ": " + title + " — " + text;
            synchronized (recent) {
                recent.addFirst(line);
                while (recent.size() > 50) recent.removeLast();
            }
            if (sbn.getPackageName().startsWith("com.whatsapp")) {
                synchronized (whatsapp) {
                    whatsapp.addFirst(title + " — " + text);
                    while (whatsapp.size() > 50) whatsapp.removeLast();
                }
                Notification.Action[] actions = sbn.getNotification().actions;
                if (actions != null && title != null)
                    for (Notification.Action a : actions)
                        if (a.getRemoteInputs() != null && a.getRemoteInputs().length > 0)
                            synchronized (replyActions) { replyActions.put(title.toString(), a); }
            }
        } catch (Exception ignored) {}
    }

    public static String dump() {
        synchronized (recent) {
            return recent.isEmpty() ? "(no notifications captured yet)" : String.join("\n", recent);
        }
    }

    public static String dumpWhatsApp() {
        synchronized (whatsapp) {
            return whatsapp.isEmpty()
                ? "(no WhatsApp notifications captured yet — enable Notification access and wait for a message)"
                : String.join("\n", whatsapp);
        }
    }

    /** Reply to a WhatsApp chat through its notification RemoteInput action. */
    public static String replyWhatsApp(String title, String text) {
        try {
            Notification.Action action;
            synchronized (replyActions) {
                action = replyActions.get(title);
                if (action == null && !replyActions.isEmpty() && (title == null || title.isEmpty()))
                    action = replyActions.values().iterator().next();
            }
            if (action == null || instance == null)
                return "no replyable WhatsApp notification for: " + title;
            Intent intent = new Intent();
            Bundle results = new Bundle();
            for (RemoteInput ri : action.getRemoteInputs())
                results.putCharSequence(ri.getResultKey(), text);
            RemoteInput.addResultsToIntent(action.getRemoteInputs(), intent, results);
            action.actionIntent.send(instance, 0, intent);
            return "replied to " + title + ": " + text;
        } catch (Exception e) {
            return "reply error: " + e.getMessage();
        }
    }
}
