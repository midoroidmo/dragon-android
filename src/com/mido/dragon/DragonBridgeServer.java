// Dragon Android bridge + MCP server: HTTP on Tailscale IP, exact IP allowlist.
// Any allowed IP gets full phone shell via /exec - keep allowlist reviewed.
// Changelog: v0.29 bind Tailscale (tun) interface, never carrier CGNAT; v0.30 MCP
// Streamable HTTP POST /mcp + legacy SSE /sse+/message added; v0.35 header comments;
// v0.37 Kelivo models + updates back to midoroidmo/dragon-android; v0.38 KelivoIN removed.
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
                        .put("host", Build.MODEL).put("bridge", "dragon-android"));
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
                    reply(s, 200, execShell(cmd));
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
        Process proc = new ProcessBuilder("sh", "-c", cmd).redirectErrorStream(true).start();
        String out = new String(proc.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        int code = proc.waitFor();
        return new JSONObject().put("ok", code == 0).put("exit", code).put("output", out);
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
                        .put("serverInfo", new JSONObject().put("name", "dragon-android").put("version", "0.38"));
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
