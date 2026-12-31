// Dragon Android bridge + MCP server: HTTP on Tailscale IP, exact IP allowlist.
// Any allowed IP gets full phone shell via /exec - keep allowlist reviewed.
// Changelog: v0.29 bind Tailscale (tun) interface, never carrier CGNAT; v0.30 MCP
// Streamable HTTP POST /mcp + legacy SSE /sse+/message added; v0.35 header comments;
// v0.37 Kelivo models + updates back to midoroidmo/dragon-android; v0.38 KelivoIN removed.
// v0.39 shell-parity batch: /device /settings /apps /launch /open /volume /flashlight
// /vibrate /brightness /files /file-read /file-write /file-delete /permissions,
// exec cwd/timeout/stdin, MCP phone_device/phone_settings/phone_apps/phone_launch.
package com.mido.dragon;

import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.os.Build;
import android.os.Bundle;
import org.json.JSONArray;
import org.json.JSONObject;
import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.NetworkInterface;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** Dragon Bridge for Android: tiny HTTP server on the phone's Tailscale IP.
 * Only client IPs in the allowed list (SharedPreferences "allowed_ips",
 * default: iRobot's VM) may call it. An allowed client can add another
 * Tailscale IP via POST /allow; a stranger can never allow itself.
 * Endpoints: /health /screen /tap /global /notifications-list /allowed /allow
 * v0.8 (Muse Bridge parity): /exec /screenshot /swipe /key /text, /tap also x,y
 */
public class DragonBridgeServer {
    public static final int FIRST_PORT = 18766; // 8765/8766 are taken by another app on the Note
    private static DragonBridgeServer instance;
    private final Context ctx;
    private ServerSocket socket;
    private volatile boolean running;
    private String bindIp = "";
    private int port = FIRST_PORT;
    private final Map<String, OutputStream> sseSessions = new ConcurrentHashMap<>();

    private DragonBridgeServer(Context c) { ctx = c.getApplicationContext(); }

    public static synchronized DragonBridgeServer get(Context c) {
        if (instance == null) instance = new DragonBridgeServer(c);
        return instance;
    }

    public static boolean isTs(String ip) {
        try {
            String[] p = ip.trim().split("\\.");
            if (p.length != 4) return false;
            int a = Integer.parseInt(p[0]), b = Integer.parseInt(p[1]);
            Integer.parseInt(p[2]); Integer.parseInt(p[3]);
            return a == 100 && b >= 64 && b <= 127;
        } catch (Exception e) { return false; }
    }

    public static String tailscaleIp() {
        // v0.29: mobile-data CGNAT addresses also fall in 100.64.0.0/10 and
        // used to win over the real Tailscale address (A25 bound to its
        // carrier IP, unreachable from the tailnet). Prefer the VPN tunnel
        // interface (tun0 on Android Tailscale); never bind to a mobile
        // data interface.
        String best = null;
        int bestScore = Integer.MIN_VALUE;
        try {
            for (NetworkInterface ni : Collections.list(NetworkInterface.getNetworkInterfaces())) {
                String name = ni.getName() == null ? "" : ni.getName().toLowerCase();
                String display = ni.getDisplayName() == null ? "" : ni.getDisplayName().toLowerCase();
                int score;
                if (name.startsWith("tun") || display.contains("tailscale")) score = 100;
                else if (name.startsWith("rmnet") || name.startsWith("ccmni")
                        || name.startsWith("seth") || name.startsWith("pdp")) score = -100;
                else score = 0;
                for (InetAddress addr : Collections.list(ni.getInetAddresses())) {
                    String ip = addr.getHostAddress();
                    if (isTs(ip) && score > bestScore) { best = ip; bestScore = score; }
                }
            }
        } catch (Exception ignored) {}
        return bestScore < 0 ? null : best;
    }

    private SharedPreferences prefs() {
        return ctx.getSharedPreferences("dragon", Context.MODE_PRIVATE);
    }

    public Set<String> allowed() {
        Set<String> ips = new LinkedHashSet<>();
        ips.add("127.0.0.1"); ips.add("::1");
        String saved = prefs().getString("allowed_ips", "");
        for (String s : saved.split("[,\\s]+")) if (!s.trim().isEmpty()) ips.add(s.trim());
        return ips;
    }

    /** Returns null on success, or an error message. Effective immediately. */
    public synchronized String addAllowed(String ip) {
        ip = ip == null ? "" : ip.trim();
        if (!isTs(ip)) return "Not a Tailscale IP (100.64.0.0/10): " + ip;
        Set<String> ips = allowed();
        if (ips.contains(ip)) return null;
        ips.remove("127.0.0.1"); ips.remove("::1");
        ips.add(ip);
        prefs().edit().putString("allowed_ips", String.join(",", ips)).apply();
        return null;
    }

    public boolean isRunning() { return running; }

    public String mcpStatus() {
        return running
            ? "MCP ON (same server as Dragon Bridge)\n"
              + "Streamable HTTP: http://" + bindIp + ":" + port + "/mcp\n"
              + "SSE: http://" + bindIp + ":" + port + "/sse\n"
              + "Tools: phone_exec, phone_screen, phone_screenshot, phone_tap, "
              + "phone_swipe, phone_key, phone_text, phone_notifications, phone_info\n"
              + "Allowed: " + String.join(", ", allowed())
            : "MCP OFF. Start Dragon Bridge to turn it on (same server, same port).";
    }

    public String status() {
        return running ? "Dragon Bridge ON: http://" + bindIp + ":" + port
                        + "\nAllowed: " + String.join(", ", allowed())
                       : "Dragon Bridge OFF. Allowed: " + String.join(", ", allowed());
    }

    public synchronized String start() {
        if (running) return status();
        bindIp = tailscaleIp();
        if (bindIp == null) return "No Tailscale IP found. Turn Tailscale on, then start again.";
        Exception last = null;
        for (int p = FIRST_PORT; p < FIRST_PORT + 10; p++) {
            try {
                socket = new ServerSocket();
                socket.setReuseAddress(true);
                socket.bind(new java.net.InetSocketAddress(InetAddress.getByName(bindIp), p), 50);
                port = p;
                last = null;
                break;
            } catch (Exception e) { last = e; }
        }
        if (last != null) return "Start failed: " + last.getMessage();
        running = true;
        new Thread(() -> {
            while (running) {
                try {
                    Socket s = socket.accept();
                    new Thread(() -> handle(s)).start();
                } catch (Exception e) { if (running) running = false; }
            }
        }).start();
        return status();
    }

    public synchronized String stop() {
        running = false;
        try { if (socket != null) socket.close(); } catch (Exception ignored) {}
        return status();
    }

    private void handle(Socket s) {
        try {
            String remote = s.getInetAddress().getHostAddress();
            BufferedReader in = new BufferedReader(
                new InputStreamReader(s.getInputStream(), StandardCharsets.UTF_8));
            String line = in.readLine();
            if (line == null) { s.close(); return; }
            String[] parts = line.split(" ");
            String target = parts.length > 1 ? parts[1] : "/";
            int len = 0;
            String h;
            while ((h = in.readLine()) != null && !h.isEmpty())
                if (h.toLowerCase().startsWith("content-length:"))
                    len = Integer.parseInt(h.substring(15).trim());
            char[] buf = new char[Math.max(0, Math.min(len, 65536))];
            int read = 0;
            while (read < buf.length) {
                int n = in.read(buf, read, buf.length - read);
                if (n < 0) break;
                read += n;
            }
            String body = new String(buf, 0, read);
            String path = target, query = "";
            int q = target.indexOf('?');
            if (q >= 0) { path = target.substring(0, q); query = target.substring(q + 1); }

            if (!allowed().contains(remote)) {
                reply(s, 403, new JSONObject().put("error", "not allowed").put("your_ip", remote));
                return;
            }
            if (path.equals("/sse")) { handleSse(s); return; }
            JSONObject data = body.trim().isEmpty() ? new JSONObject() : new JSONObject(body);
            DragonAccessibilityService svc = DragonAccessibilityService.instance;
            switch (path) {
                case "/live": {
                    String html = "<!doctype html><meta name=viewport content='width=device-width,initial-scale=1'>"
                        + "<body style='margin:0;background:#111;text-align:center'>"
                        + "<img id=i style='max-width:100%'><script>let n=0;"
                        + "function f(){let im=new Image();im.onload=()=>{document.getElementById('i').src=im.src;setTimeout(f,300)};"
                        + "im.onerror=()=>setTimeout(f,1000);im.src='/live-shot?'+(++n)}f()</script>";
                    byte[] hb = html.getBytes(StandardCharsets.UTF_8);
                    OutputStream o = s.getOutputStream();
                    o.write(("HTTP/1.1 200 OK\r\nContent-Type: text/html\r\nContent-Length: "
                        + hb.length + "\r\nConnection: close\r\n\r\n").getBytes(StandardCharsets.UTF_8));
                    o.write(hb); o.flush();
                    break;
                }
                case "/live-shot": {
                    if (svc == null) { reply(s, 503, err("Accessibility not enabled")); break; }
                    String png = svc.screenshotPngBase64();
                    if (png == null) { reply(s, 500, err("screenshot failed")); break; }
                    byte[] img = android.util.Base64.decode(png, android.util.Base64.DEFAULT);
                    OutputStream o = s.getOutputStream();
                    o.write(("HTTP/1.1 200 OK\r\nContent-Type: image/png\r\nContent-Length: "
                        + img.length + "\r\nConnection: close\r\n\r\n").getBytes(StandardCharsets.UTF_8));
                    o.write(img); o.flush();
                    break;
                }
                case "/health":
                    reply(s, 200, new JSONObject().put("ok", true)
                        .put("host", Build.MODEL).put("bridge", "dragon-android").put("version", "0.39"));
                    break;
                case "/allowed":
                    reply(s, 200, new JSONObject().put("allowed", new JSONArray(allowed())));
                    break;
                case "/allow": {
                    String err = addAllowed(data.optString("ip", ""));
                    if (err != null) reply(s, 400, new JSONObject().put("error", err));
                    else reply(s, 200, new JSONObject().put("ok", true)
                        .put("allowed", new JSONArray(allowed())));
                    break;
                }
                case "/screen":
                    if (svc == null) reply(s, 503, err("Accessibility not enabled"));
                    else reply(s, 200, new JSONObject().put("screen", svc.readScreen()));
                    break;
                case "/tap": {
                    String text = data.optString("text", queryParam(query, "text"));
                    if (svc == null) reply(s, 503, err("Accessibility not enabled"));
                    else if (data.has("x") && data.has("y"))
                        reply(s, 200, new JSONObject().put("tapped",
                            svc.tapAt(data.optInt("x"), data.optInt("y"))));
                    else reply(s, 200, new JSONObject().put("tapped", svc.tapText(text)).put("text", text));
                    break;
                }
                case "/swipe": {
                    if (svc == null) reply(s, 503, err("Accessibility not enabled"));
                    else reply(s, 200, new JSONObject().put("ok", svc.swipe(
                        data.optInt("x1"), data.optInt("y1"),
                        data.optInt("x2"), data.optInt("y2"),
                        data.optInt("duration", 300))));
                    break;
                }
                case "/key": {
                    String action = data.optString("action", data.optString("key", queryParam(query, "action")));
                    if (svc == null) reply(s, 503, err("Accessibility not enabled"));
                    else reply(s, 200, new JSONObject().put("ok", svc.global(action)).put("action", action));
                    break;
                }
                case "/text": {
                    String text = data.optString("text", "");
                    if (svc == null) reply(s, 503, err("Accessibility not enabled"));
                    else reply(s, 200, new JSONObject().put("ok", svc.setText(text)));
                    break;
                }
                case "/screenshot": {
                    if (svc == null) reply(s, 503, err("Accessibility not enabled"));
                    else {
                        String png = svc.screenshotPngBase64();
                        if (png == null) reply(s, 500, err("screenshot failed"));
                        else reply(s, 200, new JSONObject().put("png_base64", png));
                    }
                    break;
                }
                case "/clipboard": {
                    String text = data.optString("text", "");
                    android.content.ClipboardManager cm = (android.content.ClipboardManager)
                        ctx.getSystemService(Context.CLIPBOARD_SERVICE);
                    cm.setPrimaryClip(android.content.ClipData.newPlainText("dragon", text));
                    reply(s, 200, new JSONObject().put("ok", true));
                    break;
                }
                case "/paste": {
                    if (svc == null) reply(s, 503, err("Accessibility not enabled"));
                    else reply(s, 200, new JSONObject().put("ok", svc.paste()));
                    break;
                }
                case "/exec": {
                    // {"cmd":...} app uid; {"cmd":...,"termux":true} Termux uid.
                    String cmd = data.optString("cmd", "");
                    if (cmd.isEmpty()) { reply(s, 400, err("cmd required")); break; }
                    if (data.optBoolean("termux", false)) {
                        reply(s, 200, execTermux(cmd));
                        break;
                    }
                    reply(s, 200, execShell(cmd, data.optString("cwd", ""), data.optLong("timeout_ms", 60000), data.optString("stdin", "")));
                    break;
                }
                case "/global": {
                    String action = data.optString("action", queryParam(query, "action"));
                    if (svc == null) reply(s, 503, err("Accessibility not enabled"));
                    else reply(s, 200, new JSONObject().put("ok", svc.global(action)).put("action", action));
                    break;
                }
                case "/whatsapp":
                    reply(s, 200, new JSONObject()
                        .put("whatsapp", DragonNotificationListener.dumpWhatsApp()));
                    break;
                case "/whatsapp-reply":
                    reply(s, 200, new JSONObject().put("result",
                        DragonNotificationListener.replyWhatsApp(
                            data.optString("title", ""), data.optString("text", ""))));
                    break;
                case "/notifications-list":
                    reply(s, 200, new JSONObject()
                        .put("notifications", DragonNotificationListener.dump()));
                    break;
                case "/mcp": {
                    JSONObject resp = mcpRpc(data);
                    if (resp == null) reply(s, 202, new JSONObject());
                    else reply(s, 200, resp);
                    break;
                }
                case "/message": {
                    JSONObject resp = mcpRpc(data);
                    OutputStream o = sseSessions.get(queryParam(query, "sessionId"));
                    if (o != null && resp != null) synchronized (o) {
                        o.write(("event: message\ndata: " + resp + "\n\n").getBytes(StandardCharsets.UTF_8));
                        o.flush();
                    }
                    reply(s, 202, new JSONObject());
                    break;
                }
                case "/device":
                    reply(s, 200, deviceInfo());
                    break;
                case "/settings": {
                    String ns = data.optString("namespace", queryParam(query, "namespace"));
                    String key = data.optString("key", queryParam(query, "key"));
                    if (key.isEmpty()) reply(s, 200, curatedSettings());
                    else reply(s, 200, new JSONObject().put("namespace", ns.isEmpty() ? "global" : ns)
                        .put("key", key).put("value", settingsRead(ns, key)));
                    break;
                }
                case "/settings-set":
                    reply(s, 200, settingsWrite(data.optString("namespace", "system"),
                        data.optString("key", ""), data.optString("value", "")));
                    break;
                case "/apps":
                    reply(s, 200, appsList(data.optBoolean("system", true)));
                    break;
                case "/launch":
                    reply(s, 200, launchPackage(data.optString("package", "")));
                    break;
                case "/open":
                    reply(s, 200, openTarget(data.optString("url", ""), data.optString("action", "")));
                    break;
                case "/volume":
                    reply(s, 200, volume(data));
                    break;
                case "/flashlight":
                    reply(s, 200, flashlight(data.optBoolean("on", true)));
                    break;
                case "/vibrate": {
                    android.os.Vibrator v = (android.os.Vibrator) ctx.getSystemService(Context.VIBRATOR_SERVICE);
                    long ms = Math.max(1, Math.min(5000, data.optLong("ms", 200)));
                    if (v != null) v.vibrate(android.os.VibrationEffect.createOneShot(ms, android.os.VibrationEffect.DEFAULT_AMPLITUDE));
                    reply(s, 200, new JSONObject().put("ok", v != null).put("ms", ms));
                    break;
                }
                case "/brightness":
                    reply(s, 200, brightness(data.optInt("level", -1)));
                    break;
                case "/files":
                    reply(s, 200, filesList(data.optString("path", queryParam(query, "path"))));
                    break;
                case "/file-read":
                    reply(s, 200, fileRead(data.optString("path", ""), data.optBoolean("base64", false)));
                    break;
                case "/file-write":
                    reply(s, 200, fileWrite(data));
                    break;
                case "/file-delete": {
                    java.io.File f = new java.io.File(data.optString("path", ""));
                    reply(s, 200, new JSONObject().put("ok", f.isFile() && f.delete()).put("path", f.getPath()));
                    break;
                }
                case "/permissions":
                    reply(s, 200, permissionsInfo());
                    break;
                default:
                    reply(s, 404, err("unknown path"));
            }
        } catch (Exception e) {
            try { reply(s, 500, err(e.toString())); } catch (Exception ignored) {}
        } finally {
            try { s.close(); } catch (Exception ignored) {}
        }
    }

    private static volatile JSONObject termuxResult;
    private static volatile java.util.concurrent.CountDownLatch termuxLatch;

    public static void deliverTermuxResult(JSONObject o) {
        termuxResult = o;
        java.util.concurrent.CountDownLatch l = termuxLatch;
        if (l != null) l.countDown();
    }

    /** Run cmd inside Termux (its uid/files/tools) via RUN_COMMAND intent.
     * Requires allow-external-apps=true in ~/.termux/termux.properties. */
    public synchronized JSONObject execTermux(String cmd) throws Exception {
        termuxResult = null;
        termuxLatch = new java.util.concurrent.CountDownLatch(1);
        Intent intent = new Intent("com.termux.RUN_COMMAND");
        intent.setComponent(new ComponentName("com.termux", "com.termux.app.RunCommandService"));
        intent.putExtra("com.termux.RUN_COMMAND_PATH", "/data/data/com.termux/files/usr/bin/sh");
        intent.putExtra("com.termux.RUN_COMMAND_ARGUMENTS", new String[]{"-c", cmd});
        intent.putExtra("com.termux.RUN_COMMAND_WORKDIR", "/data/data/com.termux/files/home");
        intent.putExtra("com.termux.RUN_COMMAND_BACKGROUND", true);
        intent.putExtra("com.termux.RUN_COMMAND_PENDING_INTENT",
            PendingIntent.getService(ctx, (int) (System.nanoTime() & 0x7fffffff),
                new Intent(ctx, DragonResultService.class),
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_MUTABLE));
        ctx.startService(intent);
        if (!termuxLatch.await(60, java.util.concurrent.TimeUnit.SECONDS))
            return new JSONObject().put("ok", false)
                .put("error", "Termux timeout (is allow-external-apps=true set?)");
        return termuxResult;
    }


    // ===== MCP server (v0.34): Streamable HTTP POST /mcp + legacy SSE GET /sse, POST /message =====
    // Same allowlist as the bridge. Tools reuse bridge operations; the chat's
    // safety order + Run button gate execution on the client side.

    private JSONObject execShell(String cmd) throws Exception {
        return execShell(cmd, "", 60000, "");
    }

    private JSONObject execShell(String cmd, String cwd, long timeoutMs, String stdin) throws Exception {
        ProcessBuilder pb = new ProcessBuilder("sh", "-c", cmd).redirectErrorStream(true);
        pb.environment().put("PATH", "/system/bin:/system/xbin:/vendor/bin:"
            + pb.environment().getOrDefault("PATH", ""));
        if (cwd != null && !cwd.isEmpty()) pb.directory(new java.io.File(cwd));
        Process proc = pb.start();
        if (stdin != null && !stdin.isEmpty()) {
            proc.getOutputStream().write(stdin.getBytes(StandardCharsets.UTF_8));
            proc.getOutputStream().flush();
        }
        proc.getOutputStream().close();
        final StringBuilder sb = new StringBuilder();
        Thread reader = new Thread(() -> {
            try { sb.append(new String(proc.getInputStream().readAllBytes(), StandardCharsets.UTF_8)); }
            catch (Exception ignored) {}
        });
        reader.start();
        boolean done = proc.waitFor(Math.max(1000, timeoutMs), java.util.concurrent.TimeUnit.MILLISECONDS);
        if (!done) proc.destroyForcibly();
        reader.join(2000);
        int code = done ? proc.exitValue() : -1;
        return new JSONObject().put("ok", done && code == 0).put("exit", code)
            .put("timeout", !done).put("output", sb.toString());
    }

    // ===== v0.39 shell-parity helpers (normal app APIs; no shell uid/root) =====

    private String settingsRead(String ns, String key) {
        try {
            if ("system".equals(ns)) return android.provider.Settings.System.getString(ctx.getContentResolver(), key);
            if ("secure".equals(ns)) return android.provider.Settings.Secure.getString(ctx.getContentResolver(), key);
            return android.provider.Settings.Global.getString(ctx.getContentResolver(), key);
        } catch (Exception e) { return null; }
    }

    private JSONObject curatedSettings() throws Exception {
        JSONObject o = new JSONObject();
        String[][] keys = {
            {"global", "stay_on_while_plugged_in"}, {"global", "airplane_mode_on"},
            {"global", "wifi_on"}, {"global", "bluetooth_on"}, {"global", "adb_enabled"},
            {"global", "development_settings_enabled"}, {"global", "zen_mode"},
            {"system", "screen_off_timeout"}, {"system", "screen_brightness"},
            {"system", "screen_brightness_mode"}, {"system", "intelligent_sleep_mode"},
            {"system", "aod_mode"}, {"system", "accelerometer_rotation"},
            {"secure", "screensaver_enabled"}, {"secure", "location_mode"},
            {"secure", "enabled_accessibility_services"}};
        for (String[] k : keys) o.put(k[0] + "/" + k[1], settingsRead(k[0], k[1]));
        o.put("can_write_system_settings", android.provider.Settings.System.canWrite(ctx));
        return o;
    }

    private JSONObject settingsWrite(String ns, String key, String value) throws Exception {
        JSONObject o = new JSONObject().put("namespace", ns).put("key", key).put("value", value);
        if (key.isEmpty()) return o.put("ok", false).put("error", "key required");
        if (!"system".equals(ns))
            return o.put("ok", false).put("error",
                "global/secure settings need WRITE_SECURE_SETTINGS (shell/root only); read-only here");
        if (!android.provider.Settings.System.canWrite(ctx))
            return o.put("ok", false).put("error",
                "needs Modify system settings grant: Settings > Apps > Dragon > Modify system settings");
        boolean ok;
        try { ok = android.provider.Settings.System.putInt(ctx.getContentResolver(), key, Integer.parseInt(value)); }
        catch (NumberFormatException e) {
            ok = android.provider.Settings.System.putString(ctx.getContentResolver(), key, value);
        }
        return o.put("ok", ok).put("now", settingsRead("system", key));
    }

    private JSONObject deviceInfo() throws Exception {
        JSONObject o = new JSONObject();
        o.put("model", Build.MODEL).put("manufacturer", Build.MANUFACTURER)
            .put("android", Build.VERSION.RELEASE).put("sdk", Build.VERSION.SDK_INT)
            .put("version", "0.39")
            .put("uptime_ms", android.os.SystemClock.elapsedRealtime())
            .put("timezone", java.util.TimeZone.getDefault().getID());
        Intent bat = ctx.registerReceiver(null, new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
        if (bat != null) {
            int level = bat.getIntExtra(android.os.BatteryManager.EXTRA_LEVEL, -1);
            int scale = bat.getIntExtra(android.os.BatteryManager.EXTRA_SCALE, 100);
            int status = bat.getIntExtra(android.os.BatteryManager.EXTRA_STATUS, -1);
            int plugged = bat.getIntExtra(android.os.BatteryManager.EXTRA_PLUGGED, 0);
            o.put("battery_percent", scale > 0 ? level * 100 / scale : level)
                .put("battery_status", status).put("charging",
                    status == android.os.BatteryManager.BATTERY_STATUS_CHARGING
                    || status == android.os.BatteryManager.BATTERY_STATUS_FULL)
                .put("plugged", plugged)
                .put("plugged_ac", (plugged & android.os.BatteryManager.BATTERY_PLUGGED_AC) != 0)
                .put("plugged_usb", (plugged & android.os.BatteryManager.BATTERY_PLUGGED_USB) != 0)
                .put("plugged_wireless", (plugged & android.os.BatteryManager.BATTERY_PLUGGED_WIRELESS) != 0)
                .put("battery_temp_c", bat.getIntExtra(android.os.BatteryManager.EXTRA_TEMPERATURE, 0) / 10.0)
                .put("battery_health", bat.getIntExtra(android.os.BatteryManager.EXTRA_HEALTH, -1));
        }
        android.os.PowerManager pm = (android.os.PowerManager) ctx.getSystemService(Context.POWER_SERVICE);
        o.put("screen_on", pm != null && pm.isInteractive())
            .put("power_save", pm != null && pm.isPowerSaveMode());
        o.put("settings", curatedSettings());
        android.media.AudioManager am = (android.media.AudioManager) ctx.getSystemService(Context.AUDIO_SERVICE);
        if (am != null) o.put("ringer_mode", am.getRingerMode())
            .put("volume_music", am.getStreamVolume(android.media.AudioManager.STREAM_MUSIC))
            .put("volume_music_max", am.getStreamMaxVolume(android.media.AudioManager.STREAM_MUSIC))
            .put("volume_ring", am.getStreamVolume(android.media.AudioManager.STREAM_RING))
            .put("volume_alarm", am.getStreamVolume(android.media.AudioManager.STREAM_ALARM));
        java.io.File data = android.os.Environment.getDataDirectory();
        o.put("storage_total_bytes", data.getTotalSpace()).put("storage_free_bytes", data.getUsableSpace());
        android.app.ActivityManager act = (android.app.ActivityManager) ctx.getSystemService(Context.ACTIVITY_SERVICE);
        if (act != null) {
            android.app.ActivityManager.MemoryInfo mi = new android.app.ActivityManager.MemoryInfo();
            act.getMemoryInfo(mi);
            o.put("ram_total_bytes", mi.totalMem).put("ram_free_bytes", mi.availMem).put("ram_low", mi.lowMemory);
        }
        try {
            android.net.ConnectivityManager cm = (android.net.ConnectivityManager)
                ctx.getSystemService(Context.CONNECTIVITY_SERVICE);
            android.net.Network net = cm == null ? null : cm.getActiveNetwork();
            android.net.NetworkCapabilities nc = (cm == null || net == null) ? null : cm.getNetworkCapabilities(net);
            o.put("network", nc == null ? "none"
                : nc.hasTransport(android.net.NetworkCapabilities.TRANSPORT_WIFI) ? "wifi"
                : nc.hasTransport(android.net.NetworkCapabilities.TRANSPORT_CELLULAR) ? "cellular" : "other");
        } catch (Exception e) { o.put("network", "unknown"); }
        DragonAccessibilityService svc = DragonAccessibilityService.instance;
        o.put("accessibility_on", svc != null);
        return o;
    }

    private JSONObject appsList(boolean includeSystem) throws Exception {
        android.content.pm.PackageManager pm = ctx.getPackageManager();
        JSONArray arr = new JSONArray();
        for (android.content.pm.PackageInfo pi : pm.getInstalledPackages(0)) {
            boolean system = (pi.applicationInfo.flags
                & android.content.pm.ApplicationInfo.FLAG_SYSTEM) != 0;
            if (system && !includeSystem) continue;
            arr.put(new JSONObject().put("package", pi.packageName)
                .put("label", String.valueOf(pm.getApplicationLabel(pi.applicationInfo)))
                .put("version", pi.versionName).put("system", system)
                .put("enabled", pi.applicationInfo.enabled));
        }
        return new JSONObject().put("count", arr.length()).put("apps", arr);
    }

    private JSONObject launchPackage(String pkg) throws Exception {
        if (pkg.isEmpty()) return err("package required");
        Intent i = ctx.getPackageManager().getLaunchIntentForPackage(pkg);
        if (i == null) return new JSONObject().put("ok", false).put("error", "no launch intent: " + pkg);
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        ctx.startActivity(i);
        return new JSONObject().put("ok", true).put("package", pkg);
    }

    private JSONObject openTarget(String url, String action) throws Exception {
        Intent i;
        if (!url.isEmpty()) i = new Intent(Intent.ACTION_VIEW, android.net.Uri.parse(url));
        else if (!action.isEmpty()) i = new Intent(action);
        else return err("url or action required");
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        ctx.startActivity(i);
        return new JSONObject().put("ok", true);
    }

    private JSONObject volume(JSONObject data) throws Exception {
        android.media.AudioManager am = (android.media.AudioManager) ctx.getSystemService(Context.AUDIO_SERVICE);
        String stream = data.optString("stream", "music");
        int st = "ring".equals(stream) ? android.media.AudioManager.STREAM_RING
            : "alarm".equals(stream) ? android.media.AudioManager.STREAM_ALARM
            : "notification".equals(stream) ? android.media.AudioManager.STREAM_NOTIFICATION
            : android.media.AudioManager.STREAM_MUSIC;
        if (data.has("level"))
            am.setStreamVolume(st, Math.max(0, Math.min(am.getStreamMaxVolume(st), data.optInt("level"))), 0);
        return new JSONObject().put("ok", true).put("stream", stream)
            .put("level", am.getStreamVolume(st)).put("max", am.getStreamMaxVolume(st));
    }

    private JSONObject flashlight(boolean on) throws Exception {
        android.hardware.camera2.CameraManager cm = (android.hardware.camera2.CameraManager)
            ctx.getSystemService(Context.CAMERA_SERVICE);
        for (String id : cm.getCameraIdList()) {
            Boolean flash = cm.getCameraCharacteristics(id)
                .get(android.hardware.camera2.CameraCharacteristics.FLASH_INFO_AVAILABLE);
            if (flash != null && flash) {
                cm.setTorchMode(id, on);
                return new JSONObject().put("ok", true).put("on", on).put("camera", id);
            }
        }
        return new JSONObject().put("ok", false).put("error", "no flash unit");
    }

    private JSONObject brightness(int level) throws Exception {
        if (level < 0) return new JSONObject().put("ok", true)
            .put("level", settingsRead("system", "screen_brightness"))
            .put("mode", settingsRead("system", "screen_brightness_mode"));
        return settingsWrite("system", "screen_brightness", String.valueOf(Math.max(0, Math.min(255, level))));
    }

    private JSONObject filesList(String path) throws Exception {
        java.io.File dir = path == null || path.isEmpty()
            ? android.os.Environment.getExternalStorageDirectory() : new java.io.File(path);
        JSONArray arr = new JSONArray();
        java.io.File[] kids = dir.listFiles();
        if (kids != null) for (java.io.File f : kids)
            arr.put(new JSONObject().put("name", f.getName()).put("path", f.getPath())
                .put("dir", f.isDirectory()).put("size", f.isFile() ? f.length() : 0)
                .put("modified", f.lastModified()));
        return new JSONObject().put("ok", kids != null).put("path", dir.getPath())
            .put("count", arr.length()).put("files", arr)
            .put("all_files_access", android.os.Environment.isExternalStorageManager());
    }

    private JSONObject fileRead(String path, boolean base64) throws Exception {
        java.io.File f = new java.io.File(path);
        if (!f.isFile()) return new JSONObject().put("ok", false).put("error", "not a file: " + path);
        if (f.length() > 2_000_000) return new JSONObject().put("ok", false)
            .put("error", "file over 2MB limit").put("size", f.length());
        byte[] bytes = java.nio.file.Files.readAllBytes(f.toPath());
        JSONObject o = new JSONObject().put("ok", true).put("path", path).put("size", bytes.length);
        if (base64) o.put("base64", android.util.Base64.encodeToString(bytes, android.util.Base64.NO_WRAP));
        else o.put("text", new String(bytes, StandardCharsets.UTF_8));
        return o;
    }

    private JSONObject fileWrite(JSONObject data) throws Exception {
        java.io.File f = new java.io.File(data.optString("path", ""));
        if (f.getPath().isEmpty()) return err("path required");
        if (f.getParentFile() != null) f.getParentFile().mkdirs();
        byte[] bytes = data.has("base64")
            ? android.util.Base64.decode(data.optString("base64", ""), android.util.Base64.DEFAULT)
            : data.optString("text", "").getBytes(StandardCharsets.UTF_8);
        java.nio.file.Files.write(f.toPath(), bytes,
            data.optBoolean("append", false)
                ? new java.nio.file.OpenOption[]{java.nio.file.StandardOpenOption.CREATE,
                    java.nio.file.StandardOpenOption.APPEND}
                : new java.nio.file.OpenOption[]{java.nio.file.StandardOpenOption.CREATE,
                    java.nio.file.StandardOpenOption.TRUNCATE_EXISTING});
        return new JSONObject().put("ok", true).put("path", f.getPath()).put("size", f.length());
    }

    private JSONObject permissionsInfo() throws Exception {
        JSONObject o = new JSONObject();
        o.put("accessibility_on", DragonAccessibilityService.instance != null)
            .put("can_write_system_settings", android.provider.Settings.System.canWrite(ctx))
            .put("all_files_access", android.os.Environment.isExternalStorageManager())
            .put("notifications_enabled",
                ((android.app.NotificationManager) ctx.getSystemService(Context.NOTIFICATION_SERVICE)).areNotificationsEnabled());
        String[] perms = {"android.permission.CAMERA", "android.permission.RECORD_AUDIO",
            "android.permission.READ_CONTACTS", "android.permission.READ_SMS",
            "android.permission.SEND_SMS", "android.permission.READ_CALL_LOG",
            "android.permission.CALL_PHONE", "android.permission.ACCESS_FINE_LOCATION",
            "android.permission.READ_CALENDAR", "android.permission.POST_NOTIFICATIONS"};
        JSONObject granted = new JSONObject();
        for (String perm : perms)
            granted.put(perm, ctx.checkSelfPermission(perm)
                == android.content.pm.PackageManager.PERMISSION_GRANTED);
        o.put("runtime_permissions", granted);
        o.put("note", "global/secure settings write, dumpsys, pm and other shell-uid "
            + "operations stay impossible for a normal app; everything else is exposed above.");
        return o;
    }

    private void handleSse(Socket s) throws Exception {
        String id = UUID.randomUUID().toString();
        OutputStream o = s.getOutputStream();
        o.write(("HTTP/1.1 200 OK\r\nContent-Type: text/event-stream\r\n"
            + "Cache-Control: no-cache\r\nConnection: keep-alive\r\n\r\n").getBytes(StandardCharsets.UTF_8));
        o.write(("event: endpoint\ndata: /message?sessionId=" + id + "\n\n").getBytes(StandardCharsets.UTF_8));
        o.flush();
        sseSessions.put(id, o);
        try {
            while (running && !s.isClosed()) {
                Thread.sleep(15000);
                synchronized (o) { o.write(": ping\n\n".getBytes(StandardCharsets.UTF_8)); o.flush(); }
            }
        } catch (Exception ignored) {
        } finally { sseSessions.remove(id); }
    }

    private JSONObject mcpRpc(JSONObject req) {
        String method = req.optString("method", "");
        Object id = req.has("id") ? req.opt("id") : null;
        try {
            JSONObject result;
            switch (method) {
                case "initialize": {
                    String pv = req.optJSONObject("params") != null
                        ? req.optJSONObject("params").optString("protocolVersion", "2024-11-05")
                        : "2024-11-05";
                    result = new JSONObject().put("protocolVersion", pv)
                        .put("capabilities", new JSONObject().put("tools", new JSONObject()))
                        .put("serverInfo", new JSONObject().put("name", "dragon-android").put("version", "0.39"));
                    break;
                }
                case "ping": result = new JSONObject(); break;
                case "tools/list": result = new JSONObject().put("tools", mcpTools()); break;
                case "tools/call": {
                    JSONObject params = req.optJSONObject("params");
                    result = mcpCall(params.optString("name", ""),
                        params.optJSONObject("arguments") != null ? params.optJSONObject("arguments") : new JSONObject());
                    break;
                }
                default:
                    if (method.startsWith("notifications/")) return null;
                    return rpcError(id, -32601, "method not found: " + method);
            }
            JSONObject resp = new JSONObject().put("jsonrpc", "2.0").put("result", result);
            if (id != null) resp.put("id", id);
            return resp;
        } catch (Exception e) {
            return rpcError(id, -32603, e.toString());
        }
    }

    private JSONObject rpcError(Object id, int code, String msg) {
        try {
            JSONObject resp = new JSONObject().put("jsonrpc", "2.0")
                .put("error", new JSONObject().put("code", code).put("message", msg));
            if (id != null) resp.put("id", id);
            return resp;
        } catch (Exception e) { return new JSONObject(); }
    }

    private JSONObject tool(String name, String desc, JSONObject props, String... required) throws Exception {
        JSONObject schema = new JSONObject().put("type", "object").put("properties", props);
        if (required.length > 0) schema.put("required", new JSONArray(required));
        return new JSONObject().put("name", name).put("description", desc).put("inputSchema", schema);
    }

    private JSONObject prop(String type, String desc) throws Exception {
        return new JSONObject().put("type", type).put("description", desc);
    }

    private JSONArray mcpTools() throws Exception {
        JSONArray t = new JSONArray();
        t.put(tool("phone_exec", "Run a shell command on the Android phone (app uid, or Termux uid with termux=true). Returns exit code and output. Execution: show the exact command and wait for the user's confirmation first.",
            new JSONObject().put("cmd", prop("string", "shell command"))
                .put("termux", prop("boolean", "run inside Termux instead")), "cmd"));
        t.put(tool("phone_screen", "Read the current screen UI tree as text (accessibility). Read-only.",
            new JSONObject()));
        t.put(tool("phone_screenshot", "Take a screenshot of the phone screen. Read-only.",
            new JSONObject()));
        t.put(tool("phone_tap", "Tap by visible text, or by x,y coordinates. Execution: confirm with the user first.",
            new JSONObject().put("text", prop("string", "visible text to tap"))
                .put("x", prop("integer", "x coordinate")).put("y", prop("integer", "y coordinate"))));
        t.put(tool("phone_swipe", "Swipe from x1,y1 to x2,y2. Execution: confirm with the user first.",
            new JSONObject().put("x1", prop("integer", "")).put("y1", prop("integer", ""))
                .put("x2", prop("integer", "")).put("y2", prop("integer", ""))
                .put("duration", prop("integer", "ms, default 300")), "x1", "y1", "x2", "y2"));
        t.put(tool("phone_key", "Global action: back, home, recents, notifications, quick_settings, power, lock. Execution: confirm with the user first.",
            new JSONObject().put("action", prop("string", "global action name")), "action"));
        t.put(tool("phone_text", "Type text into the focused field. Execution: confirm with the user first.",
            new JSONObject().put("text", prop("string", "text to type")), "text"));
        t.put(tool("phone_notifications", "List current notifications. Read-only.",
            new JSONObject()));
        t.put(tool("phone_device", "Full device state: battery/charging, screen on, screen timeout, stay-on-while-plugged, brightness, volume, storage, RAM, network. Read-only.",
            new JSONObject()));
        t.put(tool("phone_settings", "Read an Android setting (namespace global/system/secure + key), or curated screen/power settings when key is empty. Read-only.",
            new JSONObject().put("namespace", prop("string", "global, system or secure"))
                .put("key", prop("string", "setting key, e.g. stay_on_while_plugged_in"))));
        t.put(tool("phone_apps", "List installed apps with package, label and version. Read-only.",
            new JSONObject()));
        t.put(tool("phone_launch", "Launch an app by package name. Execution: confirm with the user first.",
            new JSONObject().put("package", prop("string", "package name")), "package"));
        t.put(tool("phone_info", "Phone model, Android version, battery and storage via shell. Read-only.",
            new JSONObject()));
        return t;
    }

    private JSONObject mcpText(String text, boolean isError) throws Exception {
        return new JSONObject().put("content", new JSONArray()
            .put(new JSONObject().put("type", "text").put("text", text)))
            .put("isError", isError);
    }

    private JSONObject mcpCall(String name, JSONObject a) throws Exception {
        DragonAccessibilityService svc = DragonAccessibilityService.instance;
        switch (name) {
            case "phone_exec": {
                String cmd = a.optString("cmd", "");
                if (cmd.isEmpty()) return mcpText("cmd required", true);
                JSONObject r = a.optBoolean("termux", false) ? execTermux(cmd) : execShell(cmd);
                return mcpText(r.toString(), !r.optBoolean("ok", false));
            }
            case "phone_screen":
                if (svc == null) return mcpText("Accessibility not enabled", true);
                return mcpText(svc.readScreen(), false);
            case "phone_screenshot": {
                if (svc == null) return mcpText("Accessibility not enabled", true);
                String png = svc.screenshotPngBase64();
                if (png == null) return mcpText("screenshot failed", true);
                return new JSONObject().put("content", new JSONArray()
                    .put(new JSONObject().put("type", "image").put("data", png).put("mimeType", "image/png")))
                    .put("isError", false);
            }
            case "phone_tap":
                if (svc == null) return mcpText("Accessibility not enabled", true);
                boolean tapped = (a.has("x") && a.has("y"))
                    ? svc.tapAt(a.optInt("x"), a.optInt("y")) : svc.tapText(a.optString("text", ""));
                return mcpText("tapped=" + tapped, !tapped);
            case "phone_swipe":
                if (svc == null) return mcpText("Accessibility not enabled", true);
                return mcpText("ok=" + svc.swipe(a.optInt("x1"), a.optInt("y1"),
                    a.optInt("x2"), a.optInt("y2"), a.optInt("duration", 300)), false);
            case "phone_key":
                if (svc == null) return mcpText("Accessibility not enabled", true);
                return mcpText("ok=" + svc.global(a.optString("action", "")), false);
            case "phone_text":
                if (svc == null) return mcpText("Accessibility not enabled", true);
                return mcpText("ok=" + svc.setText(a.optString("text", "")), false);
            case "phone_notifications":
                return mcpText(DragonNotificationListener.dump(), false);
            case "phone_device":
                return mcpText(deviceInfo().toString(), false);
            case "phone_settings": {
                String key = a.optString("key", "");
                if (key.isEmpty()) return mcpText(curatedSettings().toString(), false);
                return mcpText(a.optString("namespace", "global") + "/" + key + "="
                    + settingsRead(a.optString("namespace", "global"), key), false);
            }
            case "phone_apps":
                return mcpText(appsList(true).toString(), false);
            case "phone_launch":
                return mcpText(launchPackage(a.optString("package", "")).toString(), false);
            case "phone_info": {
                JSONObject r = execShell("getprop ro.product.model; getprop ro.build.version.release;"
                    + " dumpsys battery | grep -E 'level|status'; df -h /data | tail -1");
                return mcpText(Build.MODEL + " Android " + Build.VERSION.RELEASE + "\n" + r.optString("output"), false);
            }
            default:
                return mcpText("unknown tool: " + name, true);
        }
    }

    private JSONObject err(String m) throws Exception {
        return new JSONObject().put("error", m);
    }

    private String queryParam(String query, String name) {
        for (String pair : query.split("&")) {
            String[] kv = pair.split("=", 2);
            if (kv.length == 2 && kv[0].equals(name)) {
                try { return URLDecoder.decode(kv[1], "UTF-8"); }
                catch (Exception e) { return kv[1]; }
            }
        }
        return "";
    }

    private void reply(Socket s, int code, JSONObject obj) throws Exception {
        byte[] body = obj.toString().getBytes(StandardCharsets.UTF_8);
        OutputStream out = s.getOutputStream();
        String head = "HTTP/1.1 " + code + " OK\r\nContent-Type: application/json\r\n"
            + "Content-Length: " + body.length + "\r\nConnection: close\r\n\r\n";
        out.write(head.getBytes(StandardCharsets.UTF_8));
        out.write(body);
        out.flush();
    }
}
