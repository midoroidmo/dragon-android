package com.mido.dragon;

import android.app.Service;
import android.content.Intent;
import android.os.Bundle;
import android.os.IBinder;
import org.json.JSONObject;

/** Receives Termux RUN_COMMAND results via PendingIntent.getService. */
public class DragonResultService extends Service {
    @Override public IBinder onBind(Intent intent) { return null; }

    @Override public int onStartCommand(Intent intent, int flags, int startId) {
        try {
            Bundle r = intent != null ? intent.getBundleExtra("result") : null;
            JSONObject o = new JSONObject();
            if (r != null) {
                o.put("exit", r.getInt("exitCode", -1));
                o.put("output", r.getString("stdout", ""));
                o.put("stderr", r.getString("stderr", ""));
                o.put("err", r.getInt("err", 0));
                o.put("errmsg", r.getString("errmsg", ""));
            }
            o.put("ok", o.optInt("exit", -1) == 0);
            DragonBridgeServer.deliverTermuxResult(o);
        } catch (Exception ignored) {}
        stopSelf();
        return START_NOT_STICKY;
    }
}
