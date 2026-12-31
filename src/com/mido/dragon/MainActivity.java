// Dragon Android (com.mido.dragon) - Muse-like agent app on Note20, zero-cost keyless/free models.
// Bridge server on Tailscale port 18766 (fallback 18766-18775), IP allowlist; MCP tools:
// phone_exec/screen/screenshot/tap/swipe/key/text/notifications/info (see DragonBridgeServer.java).
// Changelog: v0.28 42 models + Auto strongest-first; v0.29 Tailscale-interface binding fix;
// v0.30 in-app MCP server (/mcp + /sse); v0.31 GitHub repo + in-app update check;
// v0.32 version footer; v0.33 in-app update download & install; v0.34 update notification;
// v0.35 header comments + CHANGELOG.md rule (every version adds a changelog line here and in
// CHANGELOG.md so reviewers/other agents understand what changed and why - Mido, 2026-12-30).
// v0.36 Coarena free-key models (5 free models, key entered by Mido in Your keys, never in source);
// v0.37 Kelivo models (KelivoIN 4 + Sean AI 4, own key in Your keys - Kelivo's built-in key is
// NOT copied) + updates back to midoroidmo/dragon-android (new repo had no push access).
// NOTE: workspace copy may lag the phone/GitHub version - confirm current version before building.
package com.mido.dragon;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.provider.Settings;
import android.speech.RecognitionListener;
import android.speech.RecognizerIntent;
import android.speech.SpeechRecognizer;
import android.speech.tts.TextToSpeech;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.webkit.WebView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import org.json.JSONArray;
import org.json.JSONObject;
import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

public class MainActivity extends Activity {
    private LinearLayout chat;
    private ScrollView scroll;
    private EditText input;
    private TextView modelLabel;
    private ScrollView drawer;
    private ScrollView spacesScroll;
    private LinearLayout spacesList;
    private TextToSpeech tts;
    private boolean voiceReply;
    private ScrollView feedScroll;
    private LinearLayout feedList;
    private ScrollView goalsScroll;
    private LinearLayout goalsList;
    private LinearLayout historyList;
    private View scrim;
    private SharedPreferences prefs;
    private boolean dark;
    private int bg, fg, muted, chip, bubbleBg, inputBg;
    private JSONArray chats = new JSONArray();
    private long currentChatId;
    private boolean rendering;
    private static boolean bridgeAnnounced;
    private int lastAutoIdx = -2;

    private static final String KILO_URL = "https://api.kilo.ai/api/gateway/v1/chat/completions";
    private static final String OVH_URL = "https://oai.endpoints.kepler.ai.cloud.ovh.net/v1/chat/completions";
    private static final String[] MODEL_NAMES = {
        "Auto Free (Kilo)", "NVIDIA Nemotron 3 Ultra (Kilo)", "NVIDIA Nemotron 3.5 Lightning (Kilo)",
        "OpenRouter Free Router (Kilo)", "Upstage Solar Mini (Kilo)", "LiquidAI LFM3 (Kilo)",
        "Pollinations (free, no key)", "OVH GPT-OSS 20B (free, no key)",
        "OVH GPT-OSS 120B (free, no key)", "OVH Qwen3.6 27B (free, no key)",
        "OVH Qwen3.5 397B (free, no key)", "OVH DeepSeek V4.1 Flash (free, no key)", "OVH Qwen3.8 27B (free, no key)", "OVH Qwen3.6 35B (free, no key)", "OVH Qwen3.5 9B (free, no key)", "OVH Llama 3.3 70B (free, no key)",
        "OVH Mistral Small 3.2 24B (free, no key)", "OVH Gemma 4 26B (free, no key)", "OVH Nemotron3 Nano 30B (free, no key)", "OVH Nemotron3 Omni 30B (free, no key)", "OVH Qwen3 VL 30B (free, no key)", "OVH Qwen2.5 VL 72B (free, no key)",
        "OVH Laguna XS 2.1 (free, no key)", "OVH Qwen3Guard 8B (free, no key)", "OVH Qwen3Guard 0.6B (free, no key)",
        "JarvisClaw Auto Free (no key)", "Free.ai Auto (no key)",
        "Free.ai Coding (no key)", "Free.ai DeepSeek R1 (no key)",
        "Vireonix Auto (no key)", "AI Horde (free, no key)",
        "Flint v1.1 (Kilo free, no key)", "Nemotron 3.5 Super VL (Kilo free, no key)",
        "Gemma4 31B (LLM7 free, no key)", "GPT-OSS 20B (LLM7 free, no key)",
        "Mistral Nemo (LLM7 free, no key)",
        "Llama 3.3 70B (Groq free key)", "Gemini Flash (Google free key)",
        "OpenRouter Free Router (free key)", "Llama 3.3 70B (Cerebras free key)",
        "Mistral Small (Mistral free key)", "Llama 3.3 70B (NVIDIA free key)",
        "GPT-6.2 Sol (Coarena free key)", "GPT-6.1 Sol (Coarena free key)",
        "GPT-6.1 Terra (Coarena free key)", "GPT-6 Luna (Coarena free key)",
        "DeepSeek V4.1 Flash (Coarena free key)",
        "DeepSeek V4 Pro (Sean AI key)", "Gemini 3.1 Pro (Sean AI key)",
        "DeepSeek V4.1 Flash (Sean AI key)", "Rumeng Flash (Sean AI key)",
        "KelivoIN Auto (Kelivo key)", "Qwen3 8B (KelivoIN key)",
        "GLM-4 9B (KelivoIN key)", "Qwen3.5 4B (KelivoIN key)"};
    private static final String[] MODEL_IDS = {
        "kilo-auto/free", "nvidia/nemotron-3-ultra-550b-a55b:free",
        "nvidia/nemotron-3.5-lightning:free", "openrouter/free",
        "upstage/solar-mini-4-5-free", "liquid/lfm-3-1.7b:free",
        "openai-fast", "gpt-oss-20b", "gpt-oss-120b", "Qwen3.6-27B",
        "Qwen3.5-397B-A17B", "DeepSeek-V4.1-Flash-1017", "Qwen3.8-27B", "qwen3.6-35b-a3b", "Qwen3.5-9B", "Meta-Llama-3_3-70B-Instruct",
        "Mistral-Small-3.2-24B-Instruct-2506", "gemma-4-26b-a4b", "nemotron3-nano-30b", "nemotron3-omni-30b", "qwen3-vl-30b-a3b", "Qwen2.5-VL-72B-Instruct",
        "laguna-xs-2.1", "Qwen3Guard-Gen-8B", "Qwen3Guard-Gen-0.6B",
        "auto/free", "auto", "auto-coding", "deepseek-r1", "auto", "aihorde",
        "recursive/flint-v1.1:free", "nvidia/nemotron-3.5-super-vl:free",
        "gemma4:31b", "gpt-oss:20b", "mistral-Nemo-Instruct-2407",
        "llama-3.3-70b-versatile", "gemini-flash-latest", "openrouter/free",
        "llama-3.3-70b", "mistral-small-latest", "meta/llama-3.3-70b-instruct",
        "gpt-6-2-sol", "gpt-6-1-sol", "gpt-6-1-terra", "gpt-6-luna",
        "deepseek-v4-1-flash-1017",
        "deepseek-v4-pro", "gemini-3.1-pro", "deepseek-v4.1-flash",
        "\u5165\u68a6 Flash", "auto", "Qwen/Qwen3-8B",
        "THUDM/GLM-4-9B-0414", "Qwen/Qwen3.5-4B"};
    private static final String[] MODEL_URLS = {
        KILO_URL, KILO_URL, KILO_URL, KILO_URL, KILO_URL, KILO_URL,
        "https://text.pollinations.ai/openai", OVH_URL, OVH_URL, OVH_URL,
        OVH_URL, OVH_URL, OVH_URL, OVH_URL, OVH_URL, OVH_URL, OVH_URL, OVH_URL, OVH_URL,
        OVH_URL, OVH_URL, OVH_URL, OVH_URL, OVH_URL, OVH_URL,
        "https://api.jarvisclaw.ai/v1/chat/completions",
        "https://api.free.ai/v1/chat/completions",
        "https://api.free.ai/v1/chat/completions",
        "https://api.free.ai/v1/chat/completions",
        "https://vireonix.ai/v1/chat/completions", "",
        KILO_URL, KILO_URL,
        "https://api.llm7.io/v1/chat/completions",
        "https://api.llm7.io/v1/chat/completions",
        "https://api.llm7.io/v1/chat/completions",
        "https://api.groq.com/openai/v1/chat/completions",
        "https://generativelanguage.googleapis.com/v1beta/openai/chat/completions",
        "https://openrouter.ai/api/v1/chat/completions",
        "https://api.cerebras.ai/v1/chat/completions",
        "https://api.mistral.ai/v1/chat/completions",
        "https://integrate.api.nvidia.com/v1/chat/completions",
        "https://coarena.ai/api/v1/chat/completions",
        "https://coarena.ai/api/v1/chat/completions",
        "https://coarena.ai/api/v1/chat/completions",
        "https://coarena.ai/api/v1/chat/completions",
        "https://coarena.ai/api/v1/chat/completions",
        "https://speed.toter.me/v1/chat/completions",
        "https://speed.toter.me/v1/chat/completions",
        "https://speed.toter.me/v1/chat/completions",
        "https://speed.toter.me/v1/chat/completions",
        "https://api.psycheas.top/v1/chat/completions",
        "https://api.psycheas.top/v1/chat/completions",
        "https://api.psycheas.top/v1/chat/completions",
        "https://api.psycheas.top/v1/chat/completions"};
    // Per-model free-key pref ("" = no key needed) and where to get the free key.
    private static final String[] MODEL_KEY_PREFS = {
        "", "", "", "", "", "", "", "", "", "", "", "", "", "", "", "",
        "", "", "", "", "", "", "", "", "",
        "", "", "", "", "", "",
        "", "", "", "", "",
        "key_groq", "key_gemini", "key_openrouter", "key_cerebras",
        "key_mistral", "key_nvidia",
        "key_coarena", "key_coarena", "key_coarena", "key_coarena", "key_coarena",
        "key_sean", "key_sean", "key_sean", "key_sean",
        "key_kelivo", "key_kelivo", "key_kelivo", "key_kelivo"};
    private static final String[] MODEL_SIGNUP = {
        "", "", "", "", "", "", "", "", "", "", "", "", "", "", "", "",
        "", "", "", "", "", "", "", "", "",
        "", "", "", "", "", "",
        "", "", "", "", "",
        "console.groq.com/keys", "aistudio.google.com/apikey",
        "openrouter.ai/keys", "cloud.cerebras.ai",
        "console.mistral.ai", "build.nvidia.com",
        "coarena.ai/account/api", "coarena.ai/account/api", "coarena.ai/account/api",
        "coarena.ai/account/api", "coarena.ai/account/api",
        "go.toter.me", "go.toter.me", "go.toter.me", "go.toter.me",
        "kelivo.psycheas.top", "kelivo.psycheas.top",
        "kelivo.psycheas.top", "kelivo.psycheas.top"};
    private static final String[] PERMISSIONS = {
        "android.permission.POST_NOTIFICATIONS", "android.permission.RECORD_AUDIO",
        "android.permission.CAMERA", "android.permission.READ_CONTACTS",
        "android.permission.READ_SMS", "android.permission.SEND_SMS",
        "android.permission.READ_CALL_LOG", "android.permission.CALL_PHONE",
        "android.permission.ACCESS_FINE_LOCATION", "android.permission.READ_CALENDAR",
        "android.permission.WRITE_CALENDAR"};
    private static final String[] PERMISSION_LABELS = {
        "Notifications", "Microphone", "Camera", "Contacts", "Read SMS", "Send SMS",
        "Call log", "Phone calls", "Location", "Read calendar", "Write calendar"};

    private GradientDrawable rounded(int color, int radius) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(radius);
        return g;
    }

    private int dp(int v) {
        return (int) (v * getResources().getDisplayMetrics().density);
    }

    @Override protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        prefs = getSharedPreferences("dragon", MODE_PRIVATE);
        voiceReply = prefs.getBoolean("voice_reply", false);
        tts = new TextToSpeech(this, status -> {
            if (status == TextToSpeech.SUCCESS) {
                int r = tts.setLanguage(new Locale("ar", "EG"));
                if (r == TextToSpeech.LANG_MISSING_DATA || r == TextToSpeech.LANG_NOT_SUPPORTED)
                    tts.setLanguage(Locale.getDefault());
            }
        });
        dark = prefs.getBoolean("dark", false);
        bg = dark ? Color.rgb(33, 33, 33) : Color.rgb(242, 242, 240);
        fg = dark ? Color.rgb(240, 237, 231) : Color.rgb(30, 28, 26);
        muted = dark ? Color.rgb(160, 152, 144) : Color.rgb(120, 113, 108);
        chip = dark ? Color.rgb(48, 45, 42) : Color.rgb(238, 235, 229);
        bubbleBg = dark ? Color.rgb(47, 47, 47) : Color.WHITE;
        inputBg = dark ? Color.rgb(47, 47, 47) : Color.WHITE;

        FrameLayout frame = new FrameLayout(this);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(bg);

        FrameLayout top = new FrameLayout(this);
        top.setPadding(dp(16), dp(44), dp(16), dp(6));
        TextView menuBtn = new TextView(this);
        menuBtn.setText("\u2630");
        menuBtn.setTextSize(20);
        menuBtn.setTextColor(fg);
        menuBtn.setGravity(Gravity.CENTER);
        menuBtn.setBackground(rounded(dark ? chip : Color.WHITE, dp(26)));
        menuBtn.setOnClickListener(v -> toggleDrawer(true));
        FrameLayout.LayoutParams mbp = new FrameLayout.LayoutParams(dp(52), dp(52));
        mbp.gravity = Gravity.START | Gravity.TOP;
        top.addView(menuBtn, mbp);
        LinearLayout centerHead = new LinearLayout(this);
        centerHead.setOrientation(LinearLayout.VERTICAL);
        centerHead.setGravity(Gravity.CENTER_HORIZONTAL);
        ImageView avatar = new ImageView(this);
        avatar.setImageResource(getResources().getIdentifier("ic_launcher", "mipmap", getPackageName()));
        avatar.setBackground(rounded(dark ? chip : Color.WHITE, dp(32)));
        avatar.setClipToOutline(true);
        centerHead.addView(avatar, new LinearLayout.LayoutParams(dp(64), dp(64)));
        TextView namePill = new TextView(this);
        namePill.setText("Dragon");
        namePill.setTextSize(15);
        namePill.setTextColor(fg);
        namePill.setPadding(dp(16), dp(4), dp(16), dp(4));
        namePill.setBackground(rounded(dark ? chip : Color.WHITE, dp(16)));
        LinearLayout.LayoutParams npp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        npp.topMargin = dp(4);
        centerHead.addView(namePill, npp);
        FrameLayout.LayoutParams chp = new FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        chp.gravity = Gravity.CENTER_HORIZONTAL | Gravity.TOP;
        top.addView(centerHead, chp);
        TextView sliders = new TextView(this);
        sliders.setText("\u2699");
        sliders.setTextSize(20);
        sliders.setTextColor(fg);
        sliders.setGravity(Gravity.CENTER);
        sliders.setBackground(rounded(dark ? chip : Color.WHITE, dp(26)));
        sliders.setOnClickListener(v -> toggleDrawer(true));
        FrameLayout.LayoutParams slp = new FrameLayout.LayoutParams(dp(52), dp(52));
        slp.gravity = Gravity.END | Gravity.TOP;
        top.addView(sliders, slp);
        root.addView(top);
        modelLabel = new TextView(this);
        updateModelLabel();

        chat = new LinearLayout(this);
        chat.setOrientation(LinearLayout.VERTICAL);
        chat.setPadding(dp(16), dp(6), dp(16), dp(12));
        scroll = new ScrollView(this);
        scroll.addView(chat);
        spacesList = new LinearLayout(this);
        spacesList.setOrientation(LinearLayout.VERTICAL);
        spacesList.setPadding(dp(16), dp(8), dp(16), dp(12));
        spacesScroll = new ScrollView(this);
        spacesScroll.addView(spacesList);
        spacesScroll.setVisibility(View.GONE);
        feedList = new LinearLayout(this);
        feedList.setOrientation(LinearLayout.VERTICAL);
        feedList.setPadding(dp(16), dp(8), dp(16), dp(12));
        feedScroll = new ScrollView(this);
        feedScroll.addView(feedList);
        feedScroll.setVisibility(View.GONE);
        goalsList = new LinearLayout(this);
        goalsList.setOrientation(LinearLayout.VERTICAL);
        goalsList.setPadding(dp(16), dp(8), dp(16), dp(12));
        goalsScroll = new ScrollView(this);
        goalsScroll.addView(goalsList);
        goalsScroll.setVisibility(View.GONE);
        FrameLayout content = new FrameLayout(this);
        content.addView(scroll, new FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        content.addView(spacesScroll, new FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        content.addView(feedScroll, new FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        content.addView(goalsScroll, new FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        root.addView(content, new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        LinearLayout row = new LinearLayout(this);
        row.setPadding(dp(16), dp(6), dp(16), dp(20));
        row.setGravity(Gravity.CENTER_VERTICAL);
        input = new EditText(this);
        input.setHint("Message Dragon…");
        input.setTextColor(fg);
        input.setHintTextColor(Color.rgb(150, 143, 136));
        input.setPadding(dp(18), dp(14), dp(18), dp(14));
        input.setBackground(rounded(inputBg, dp(28)));
        row.addView(input, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView mic = new TextView(this);
        mic.setText("🎤");
        mic.setTextSize(20);
        mic.setPadding(dp(10), dp(10), dp(2), dp(10));
        mic.setOnClickListener(v -> startListening());
        row.addView(mic);
        Button send = new Button(this);
        send.setText("↑");
        send.setTextSize(20);
        send.setTextColor(bg);
        send.setBackground(rounded(fg, dp(30)));
        send.setOnClickListener(v -> handle());
        LinearLayout.LayoutParams sp = new LinearLayout.LayoutParams(dp(52), dp(52));
        sp.leftMargin = dp(10);
        row.addView(send, sp);
        root.addView(row);
        root.addView(bottomNav());
        frame.addView(root, new FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        scrim = new View(this);
        scrim.setBackgroundColor(Color.argb(140, 0, 0, 0));
        scrim.setVisibility(View.GONE);
        scrim.setOnClickListener(v -> toggleDrawer(false));
        frame.addView(scrim, new FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        drawer = buildDrawer();
        drawer.setVisibility(View.GONE);
        FrameLayout.LayoutParams dlp = new FrameLayout.LayoutParams(
            dp(300), ViewGroup.LayoutParams.MATCH_PARENT);
        dlp.gravity = Gravity.START;
        frame.addView(drawer, dlp);

        setContentView(frame);
        loadChats();
        if (prefs.getBoolean("bridge_on", false) && !bridgeAnnounced) {
            bridgeAnnounced = true;
            bubble(DragonBridgeServer.get(this).start(), false);
        }
        checkUpdateQuiet();
        if (getIntent() != null && getIntent().getBooleanExtra("open_update", false)) checkUpdates();
    }

    @Override protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        if (intent.getBooleanExtra("open_update", false)) checkUpdates();
    }

    private void checkUpdateQuiet() {
        new Thread(() -> {
            try {
                HttpURLConnection c = (HttpURLConnection) new URL(
                    "https://api.github.com/repos/midoroidmo/dragon-android/releases/latest").openConnection();
                c.setRequestProperty("Accept", "application/vnd.github+json");
                c.setRequestProperty("User-Agent", "Dragon-Android");
                c.setConnectTimeout(15000); c.setReadTimeout(15000);
                JSONObject rel = new JSONObject(readAll(c));
                String tag = rel.optString("tag_name", "").replaceFirst("^v", "");
                String current = getPackageManager().getPackageInfo(getPackageName(), 0).versionName;
                if (tag.isEmpty() || compareVersions(tag, current) <= 0) return;
                if (tag.equals(prefs.getString("update_notified", ""))) return;
                prefs.edit().putString("update_notified", tag).apply();
                NotificationManager nm = getSystemService(NotificationManager.class);
                nm.createNotificationChannel(new NotificationChannel(
                    "updates", "Dragon updates", NotificationManager.IMPORTANCE_DEFAULT));
                Intent open = new Intent(this, MainActivity.class)
                    .putExtra("open_update", true)
                    .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP);
                PendingIntent pi = PendingIntent.getActivity(this, 42, open,
                    PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
                Notification n = new Notification.Builder(this, "updates")
                    .setSmallIcon(getResources().getIdentifier("ic_launcher", "mipmap", getPackageName()))
                    .setContentTitle("⬆ تحديث Dragon متاح")
                    .setContentText("النسخة v" + tag + " جاهزة، دوس عشان تحدّث من جوه البرنامج")
                    .setContentIntent(pi).setAutoCancel(true).build();
                nm.notify(42, n);
            } catch (Exception ignored) {}
        }).start();
    }

    // ---------- side drawer ----------

    private ScrollView buildDrawer() {
        LinearLayout d = new LinearLayout(this);
        d.setOrientation(LinearLayout.VERTICAL);
        d.setBackgroundColor(dark ? Color.rgb(23, 23, 23) : Color.rgb(240, 238, 234));
        d.setPadding(dp(16), dp(44), dp(16), dp(16));

        ImageView avatar = new ImageView(this);
        avatar.setImageResource(getResources().getIdentifier("ic_launcher", "mipmap", getPackageName()));
        avatar.setBackground(rounded(chip, dp(14)));
        avatar.setClipToOutline(true);
        LinearLayout.LayoutParams avp = new LinearLayout.LayoutParams(dp(36), dp(36));
        avp.rightMargin = dp(10);
        d.addView(avatar, avp);
        TextView title = new TextView(this);
        title.setText("Dragon");
        title.setTextSize(22);
        title.setTextColor(fg);
        title.setPadding(dp(8), 0, 0, dp(12));
        d.addView(title);
        d.addView(menuRow("💬  New chat", () -> { toggleDrawer(false); newChat(); }));

        TextView histLabel = sectionLabel("Chat history");
        d.addView(histLabel);
        historyList = new LinearLayout(this);
        historyList.setOrientation(LinearLayout.VERTICAL);
        d.addView(historyList);

        d.addView(sectionLabel("Spaces & apps"));
        d.addView(menuRow("🗂  Spaces", () -> { toggleDrawer(false); showSpaces(); }));
        d.addView(menuRow("🟢  WhatsApp", () -> { toggleDrawer(false); whatsappDialog(); }));
        d.addView(sectionLabel("Settings"));
        d.addView(menuRow("🧠  Model", () -> { toggleDrawer(false); pickModel(); }));
        d.addView(menuRow("🔑  Keys", () -> { toggleDrawer(false); keysDialog(); }));
        d.addView(menuRow("♿  Accessibility", () -> {
            toggleDrawer(false);
            startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS));
        }));
        d.addView(menuRow("🔔  Notifications access", () -> {
            toggleDrawer(false);
            startActivity(new Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS));
        }));
        d.addView(menuRow("📺  Live screen", () -> {
            toggleDrawer(false);
            String ip = DragonBridgeServer.tailscaleIp();
            if (ip == null) { bubble("شغّل Tailscale الأول.", false); return; }
            DragonBridgeServer.get(this).start();
            startActivity(new Intent(Intent.ACTION_VIEW,
                Uri.parse("http://" + ip + ":18766/live")));
        }));
        d.addView(menuRow("🌉  Dragon Bridge", () -> { toggleDrawer(false); bridgeDialog(); }));
        d.addView(menuRow("🔌  MCP", () -> { toggleDrawer(false); mcpDialog(); }));
        d.addView(menuRow("⬆  Check for updates", () -> { toggleDrawer(false); checkUpdates(); }));
        d.addView(menuRow(dark ? "☀  Light theme" : "☾  Dark theme", () -> {
            prefs.edit().putBoolean("dark", !dark).apply();
            recreate();
        }));
        d.addView(menuRow("🔊  Voice replies: " + (voiceReply ? "ON" : "OFF"), () -> {
            voiceReply = !voiceReply;
            prefs.edit().putBoolean("voice_reply", voiceReply).apply();
            toggleDrawer(false);
            bubble("الرد الصوتي " + (voiceReply ? "اشتغل 🔊" : "اتقفل"), false);
        }));
        d.addView(menuRow("🛡  Permissions", () -> { toggleDrawer(false); permissionsDialog(); }));
        TextView versionFooter = new TextView(this);
        String ver = "";
        try { ver = getPackageManager().getPackageInfo(getPackageName(), 0).versionName; } catch (Exception ignored) {}
        versionFooter.setText("Dragon v" + ver + "  ·  I \uD83D\uDC95 Muse");
        versionFooter.setTextSize(13);
        versionFooter.setTextColor(muted);
        versionFooter.setGravity(android.view.Gravity.CENTER);
        versionFooter.setPadding(dp(8), dp(20), dp(8), dp(8));
        d.addView(versionFooter);
        ScrollView drawerScroll = new ScrollView(this);
        drawerScroll.setBackgroundColor(dark ? Color.rgb(23, 23, 23) : Color.rgb(240, 238, 234));
        drawerScroll.addView(d);
        return drawerScroll;
    }

    private TextView sectionLabel(String text) {
        TextView t = new TextView(this);
        t.setText(text);
        t.setTextSize(13);
        t.setTextColor(muted);
        t.setPadding(dp(8), dp(16), 0, dp(8));
        return t;
    }

    private TextView menuRow(String text, Runnable action) {
        TextView t = new TextView(this);
        t.setText(text);
        t.setTextSize(16);
        t.setTextColor(fg);
        t.setPadding(dp(14), dp(13), dp(14), dp(13));
        t.setBackground(rounded(chip, dp(14)));
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        p.bottomMargin = dp(8);
        t.setLayoutParams(p);
        t.setOnClickListener(v -> action.run());
        return t;
    }

    private void toggleDrawer(boolean open) {
        if (open) refreshHistory();
        drawer.setVisibility(open ? View.VISIBLE : View.GONE);
        scrim.setVisibility(open ? View.VISIBLE : View.GONE);
    }

    @Override public void onBackPressed() {
        if (drawer.getVisibility() == View.VISIBLE) toggleDrawer(false);
        else super.onBackPressed();
    }

    // ---------- chat history ----------

    private void loadChats() {
        try { chats = new JSONArray(prefs.getString("chats_json", "[]")); }
        catch (Exception e) { chats = new JSONArray(); }
        currentChatId = prefs.getLong("current_chat", 0);
        if (chats.length() == 0) { createChat(); return; }
        if (findChat(currentChatId) == null)
            currentChatId = chats.optJSONObject(0).optLong("id");
        renderChat();
    }

    private JSONObject findChat(long id) {
        for (int i = 0; i < chats.length(); i++) {
            JSONObject c = chats.optJSONObject(i);
            if (c != null && c.optLong("id") == id) return c;
        }
        return null;
    }

    private void saveChats() {
        prefs.edit().putString("chats_json", chats.toString())
            .putLong("current_chat", currentChatId).apply();
    }

    private void createChat() {
        try {
            JSONObject c = new JSONObject();
            c.put("id", System.currentTimeMillis());
            c.put("title", "New chat");
            c.put("ts", System.currentTimeMillis());
            c.put("messages", new JSONArray());
            JSONArray all = new JSONArray();
            all.put(c);
            for (int i = 0; i < chats.length(); i++) all.put(chats.get(i));
            chats = all;
            currentChatId = c.getLong("id");
            saveChats();
            renderChat();
            bubble("أهلًا ميدو. اسألني أي حاجة، أو جرّب /screen لقراءة الشاشة و/tap للضغط على عنصر.", false);
        } catch (Exception ignored) {}
    }

    private void newChat() {
        JSONObject cur = findChat(currentChatId);
        // Reuse the current chat if nothing was sent in it yet.
        if (cur != null && cur.optJSONArray("messages") != null) {
            JSONArray m = cur.optJSONArray("messages");
            boolean hasUser = false;
            for (int i = 0; i < m.length(); i++)
                if (m.optJSONObject(i).optBoolean("mine")) hasUser = true;
            if (!hasUser) { renderChat(); return; }
        }
        createChat();
    }

    private void renderChat() {
        // welcome card is added by renderWelcome when empty
        rendering = true;
        chat.removeAllViews();
        JSONObject cur = findChat(currentChatId);
        if (cur != null) {
            JSONArray m = cur.optJSONArray("messages");
            if (m != null)
                for (int i = 0; i < m.length(); i++) {
                    JSONObject msg = m.optJSONObject(i);
                    addBubbleView(msg.optString("text"), msg.optBoolean("mine"));
                }
        }
        if (chat.getChildCount() == 0) {
            ImageView av = new ImageView(this);
            av.setImageResource(getResources().getIdentifier("ic_launcher", "mipmap", getPackageName()));
            av.setBackground(rounded(chip, dp(24)));
            av.setClipToOutline(true);
            LinearLayout.LayoutParams avp = new LinearLayout.LayoutParams(dp(84), dp(84));
            avp.gravity = Gravity.CENTER_HORIZONTAL; avp.topMargin = dp(48);
            chat.addView(av, avp);
            TextView hi = new TextView(this);
            hi.setText("أهلًا يا Leap 👋\nأنا Dragon، أقدر أتحكم في فونك وأنجز مهامك.");
            hi.setTextSize(18); hi.setTextColor(fg); hi.setGravity(Gravity.CENTER);
            hi.setPadding(dp(16), dp(16), dp(16), dp(8));
            chat.addView(hi);
            String[] sugg = {"📱 اقرأ شاشتي وقولي أنا فين", "📰 اعمل Feed النهارده",
                "🎯 ضيف هدف: أتعلم حاجة جديدة", "🔔 لخص إشعاراتي"};
            for (String sg : sugg) {
                TextView chipV = new TextView(this);
                chipV.setText(sg); chipV.setTextSize(15); chipV.setTextColor(fg);
                chipV.setPadding(dp(16), dp(12), dp(16), dp(12));
                chipV.setBackground(rounded(chip, dp(20)));
                LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                cp.gravity = Gravity.CENTER_HORIZONTAL; cp.topMargin = dp(10);
                chipV.setOnClickListener(v -> { input.setText(sg.substring(3)); handle(); });
                chat.addView(chipV, cp);
            }
        }
        rendering = false;
        refreshHistory();
        scroll.post(() -> scroll.fullScroll(ScrollView.FOCUS_DOWN));
    }

    private void refreshHistory() {
        if (historyList == null) return;
        historyList.removeAllViews();
        SimpleDateFormat fmt = new SimpleDateFormat("d MMM, HH:mm", Locale.ENGLISH);
        for (int i = 0; i < chats.length(); i++) {
            JSONObject c = chats.optJSONObject(i);
            if (c == null) continue;
            long id = c.optLong("id");
            boolean current = id == currentChatId;
            TextView t = new TextView(this);
            String title = c.optString("title", "");
            if (title.trim().isEmpty()) {
                JSONArray mm = c.optJSONArray("messages");
                title = (mm != null && mm.length() > 0)
                    ? mm.optJSONObject(0).optString("text", "New chat") : "New chat";
                if (title.length() > 40) title = title.substring(0, 40) + "…";
            }
            t.setText("💬  " + title + "\n" + fmt.format(new Date(c.optLong("ts"))));
            t.setTextSize(15);
            t.setTextColor(current ? bg : fg);
            t.setPadding(dp(14), dp(11), dp(14), dp(11));
            t.setBackground(rounded(current ? fg : chip, dp(14)));
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            p.bottomMargin = dp(8);
            t.setLayoutParams(p);
            t.setOnClickListener(v -> {
                currentChatId = id;
                saveChats();
                toggleDrawer(false);
                renderChat();
            });
            t.setOnLongClickListener(v -> {
                new AlertDialog.Builder(this).setTitle("Delete this chat?")
                    .setMessage(c.optString("title", "New chat"))
                    .setPositiveButton("Delete", (d, w) -> deleteChat(id))
                    .setNegativeButton("Cancel", null).show();
                return true;
            });
            historyList.addView(t);
        }
    }

    private void deleteChat(long id) {
        JSONArray all = new JSONArray();
        for (int i = 0; i < chats.length(); i++) {
            JSONObject c = chats.optJSONObject(i);
            if (c != null && c.optLong("id") != id) all.put(c);
        }
        chats = all;
        if (chats.length() == 0) { createChat(); return; }
        if (findChat(currentChatId) == null)
            currentChatId = chats.optJSONObject(0).optLong("id");
        saveChats();
        renderChat();
    }

    private void appendMessage(String text, boolean mine) {
        try {
            JSONObject cur = findChat(currentChatId);
            if (cur == null) return;
            cur.getJSONArray("messages").put(
                new JSONObject().put("text", text).put("mine", mine));
            cur.put("ts", System.currentTimeMillis());
            if (mine && "New chat".equals(cur.optString("title"))) {
                String t = text.replace("\n", " ").trim();
                cur.put("title", t.length() > 40 ? t.substring(0, 40) + "…" : t);
            }
            saveChats();
            refreshHistory();
        } catch (Exception ignored) {}
    }

    // ---------- permissions ----------

    private void permissionsDialog() {
        StringBuilder sb = new StringBuilder();
        int granted = 0;
        for (int i = 0; i < PERMISSIONS.length; i++) {
            boolean ok = checkSelfPermission(PERMISSIONS[i]) == PackageManager.PERMISSION_GRANTED;
            if (ok) granted++;
            sb.append(ok ? "✓ " : "✗ ").append(PERMISSION_LABELS[i]).append("\n");
        }
        sb.append("\n").append(granted).append("/").append(PERMISSIONS.length).append(" granted");
        if (granted < PERMISSIONS.length)
            sb.append("\n\nIf Android no longer shows the request dialog, the permission "
                + "was denied permanently — grant it from App settings.");
        new AlertDialog.Builder(this).setTitle("Permissions")
            .setMessage(sb.toString())
            .setPositiveButton("Request", (d, w) -> requestMissingPermissions())
            .setNeutralButton("App settings", (d, w) -> startActivity(new Intent(
                Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                Uri.parse("package:" + getPackageName()))))
            .setNegativeButton("Close", null).show();
    }

    private void requestMissingPermissions() {
        java.util.List<String> missing = new java.util.ArrayList<>();
        for (String p : PERMISSIONS)
            if (checkSelfPermission(p) != PackageManager.PERMISSION_GRANTED) missing.add(p);
        if (missing.isEmpty()) {
            bubble("All permissions are already granted ✓", false);
            return;
        }
        requestPermissions(missing.toArray(new String[0]), 1);
    }

    @Override public void onRequestPermissionsResult(int code, String[] perms, int[] results) {
        super.onRequestPermissionsResult(code, perms, results);
        if (code != 1) return;
        int granted = 0;
        for (int r : results) if (r == PackageManager.PERMISSION_GRANTED) granted++;
        bubble("Permissions: " + granted + "/" + results.length
            + " granted in this request. Open Permissions in the side menu to see the full list.",
            false);
    }

    // ---------- existing dialogs ----------

    private void bridgeDialog() {
        DragonBridgeServer server = DragonBridgeServer.get(this);
        LinearLayout form = new LinearLayout(this);
        form.setOrientation(LinearLayout.VERTICAL);
        form.setPadding(48, 24, 48, 8);
        TextView status = new TextView(this);
        status.setText(server.status());
        form.addView(status);
        EditText ip = field("Allowed IP (100.x.x.x)", "");
        form.addView(ip);
        new AlertDialog.Builder(this).setTitle("Dragon Bridge")
            .setView(form)
            .setPositiveButton("Add IP", (d, w) -> {
                String err = server.addAllowed(ip.getText().toString());
                bubble(err != null ? err : "Allowed. " + server.status(), false);
            })
            .setNeutralButton(server.isRunning() ? "Stop" : "Start", (d, w) -> {
                boolean on = !server.isRunning();
                prefs.edit().putBoolean("bridge_on", on).apply();
                bubble(on ? server.start() : server.stop(), false);
            })
            .setNegativeButton("Close", null).show();
    }

    private void mcpDialog() {
        DragonBridgeServer server = DragonBridgeServer.get(this);
        TextView status = new TextView(this);
        status.setText(server.mcpStatus());
        status.setPadding(48, 24, 48, 8);
        new AlertDialog.Builder(this).setTitle("MCP")
            .setView(status)
            .setNeutralButton(server.isRunning() ? "Stop" : "Start", (d, w) -> {
                boolean on = !server.isRunning();
                prefs.edit().putBoolean("bridge_on", on).apply();
                bubble(on ? server.start() + "\n" + server.mcpStatus() : server.stop(), false);
            })
            .setNegativeButton("Close", null).show();
    }


    private void checkUpdates() {
        bubble("Checking for updates…", false);
        new Thread(() -> {
            String msg; String download = null;
            try {
                HttpURLConnection c = (HttpURLConnection) new URL(
                    "https://api.github.com/repos/midoroidmo/dragon-android/releases/latest").openConnection();
                c.setRequestProperty("Accept", "application/vnd.github+json");
                c.setRequestProperty("User-Agent", "Dragon-Android");
                c.setConnectTimeout(15000); c.setReadTimeout(15000);
                JSONObject rel = new JSONObject(readAll(c));
                String tag = rel.optString("tag_name", "").replaceFirst("^v", "");
                String current = getPackageManager().getPackageInfo(getPackageName(), 0).versionName;
                if (tag.isEmpty()) msg = "No releases found yet.";
                else if (compareVersions(tag, current) > 0) {
                    msg = "New version available: v" + tag + " (you have v" + current + ")";
                    JSONArray assets = rel.optJSONArray("assets");
                    if (assets != null) for (int i = 0; i < assets.length(); i++) {
                        JSONObject a = assets.getJSONObject(i);
                        if (a.optString("name", "").endsWith(".apk")) {
                            download = a.optString("browser_download_url"); break;
                        }
                    }
                    if (download == null) download = rel.optString("html_url");
                } else msg = "Dragon is up to date (v" + current + ").";
            } catch (Exception e) {
                msg = "Update check failed: " + e.getMessage();
            }
            final String fmsg = msg, fdl = download;
            runOnUiThread(() -> {
                AlertDialog.Builder b = new AlertDialog.Builder(this)
                    .setTitle("⬆  Updates").setMessage(fmsg)
                    .setNegativeButton("Close", null);
                if (fdl != null) b.setPositiveButton("Download & install", (d, w) -> downloadUpdate(fdl));
                b.show();
            });
        }).start();
    }


    private void downloadUpdate(String url) {
        if (!getPackageManager().canRequestPackageInstalls()) {
            bubble("اسمح لـDragon بتسطيب التطبيقات الأول، وبعدين دوس تحديث تاني.", false);
            startActivity(new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                Uri.parse("package:" + getPackageName())));
            return;
        }
        bubble("بينزّل التحديث جوه Dragon…", false);
        new Thread(() -> {
            try {
                HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
                c.setRequestProperty("User-Agent", "Dragon-Android");
                c.setConnectTimeout(20000); c.setReadTimeout(60000);
                int total = c.getContentLength();
                java.io.File out = new java.io.File(getExternalFilesDir(null), "dragon-update.apk");
                try (java.io.InputStream in = c.getInputStream();
                     java.io.FileOutputStream fos = new java.io.FileOutputStream(out)) {
                    byte[] buf = new byte[65536]; int n; long done = 0; int lastPct = -1;
                    while ((n = in.read(buf)) > 0) {
                        fos.write(buf, 0, n); done += n;
                        if (total > 0) {
                            int pct = (int) (done * 100 / total);
                            if (pct >= lastPct + 25 && pct < 100) {
                                lastPct = pct;
                                final int fp = pct;
                                runOnUiThread(() -> bubble("تنزيل التحديث: " + fp + "%", false));
                            }
                        }
                    }
                }
                runOnUiThread(() -> {
                    bubble("خلص التنزيل، أكّد التسطيب.", false);
                    Intent i = new Intent(Intent.ACTION_VIEW);
                    i.setDataAndType(Uri.parse("content://com.mido.dragon.apk/dragon-update.apk"),
                        "application/vnd.android.package-archive");
                    i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_ACTIVITY_NEW_TASK);
                    startActivity(i);
                });
            } catch (Exception e) {
                runOnUiThread(() -> bubble("فشل تنزيل التحديث: " + e.getMessage(), false));
            }
        }).start();
    }

    private int compareVersions(String a, String b) {
        String[] pa = a.split("\\."), pb = b.split("\\.");
        for (int i = 0; i < Math.max(pa.length, pb.length); i++) {
            int va = i < pa.length ? Integer.parseInt(pa[i].replaceAll("[^0-9].*", "").isEmpty() ? "0" : pa[i].replaceAll("[^0-9].*", "")) : 0;
            int vb = i < pb.length ? Integer.parseInt(pb[i].replaceAll("[^0-9].*", "").isEmpty() ? "0" : pb[i].replaceAll("[^0-9].*", "")) : 0;
            if (va != vb) return Integer.compare(va, vb);
        }
        return 0;
    }

    // Selection: -1 = Auto, 0..54 = built-in models (shown as 1..55),
    // MODEL_NAMES.length (55, shown as 56) = custom model from Your keys.
    private int selectedIdx() {
        if (!prefs.getBoolean("model_sel_v26", false)
                && !prefs.getString("custom_model", "").isEmpty())
            return MODEL_NAMES.length;
        int idx = prefs.getInt("model_idx", 0);
        if (idx == MODEL_NAMES.length
                && prefs.getString("custom_model", "").isEmpty()) return 0;
        return Math.max(-1, Math.min(idx, MODEL_NAMES.length));
    }

    // Internal model indices sorted strongest first for the picker.
    // Display number = position in this list + 1; custom is always last.
    private static final int[] MODEL_RANK = {
        42, 43, 44, 45, 46, 47, 48, 1, 10, 11, 8, 37, 38, 21, 36, 39, 41, 15, 28, 13, 33, 32, 20,
        19, 18, 12, 9, 17, 16, 40, 7, 34, 3, 0, 25, 26, 27, 31, 29,
        6, 22, 35, 2, 14, 30, 4, 23, 5, 24, 49, 50, 51, 52, 53, 54};

    private int displayNum(int idx) {
        for (int i = 0; i < MODEL_RANK.length; i++)
            if (MODEL_RANK[i] == idx) return i + 1;
        return idx + 1;
    }

    private String modelLabelFor(int idx) {
        if (idx < 0) return "0. Auto \u2014 \u0627\u0644\u0623\u0642\u0648\u0649";
        if (idx >= MODEL_NAMES.length)
            return (MODEL_NAMES.length + 1) + ". Custom: "
                + prefs.getString("custom_model", "");
        return displayNum(idx) + ". " + MODEL_NAMES[idx];
    }

    private void updateModelLabel() {
        modelLabel.setText(modelLabelFor(selectedIdx()));
    }

    private void openUrl(String url) {
        try {
            startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url)));
        } catch (Exception e) {
            bubble("Could not open: " + url, false);
        }
    }

    private void pickModel() {
        String custom = prefs.getString("custom_model", "");
        java.util.ArrayList<String> items = new java.util.ArrayList<>();
        items.add("0. Auto \u2014 \u0627\u0644\u0623\u0642\u0648\u0649 \u062f\u0627\u064a\u0645\u064b\u0627");
        for (int i = 0; i < MODEL_RANK.length; i++)
            items.add((i + 1) + ". " + MODEL_NAMES[MODEL_RANK[i]]);
        if (!custom.isEmpty())
            items.add((MODEL_NAMES.length + 1) + ". Custom: " + custom);
        new AlertDialog.Builder(this).setTitle("Choose model")
            .setItems(items.toArray(new String[0]), (d, which) -> {
                int idx = which == 0 ? -1
                    : which <= MODEL_RANK.length ? MODEL_RANK[which - 1]
                    : MODEL_NAMES.length;
                prefs.edit().putInt("model_idx", idx)
                    .putBoolean("model_sel_v26", true).apply();
                updateModelLabel();
                bubble("Model: " + modelLabelFor(idx), false);
                if (idx >= 0 && idx < MODEL_NAMES.length) {
                    String keyPref = MODEL_KEY_PREFS[idx];
                    if (!keyPref.isEmpty() && prefs.getString(keyPref, "").isEmpty()) {
                        new AlertDialog.Builder(this)
                            .setTitle(MODEL_NAMES[idx])
                            .setMessage("\u0627\u0644\u0645\u0648\u062f\u064a\u0644 \u062f\u0647 \u0645\u062d\u062a\u0627\u062c \u0645\u0641\u062a\u0627\u062d \u0645\u062c\u0627\u0646\u064a. \u062f\u0648\u0633 Get API key \u0648\u0633\u062c\u0644 \u062f\u062e\u0648\u0644\u0643 \u0648\u0647\u0627\u062a \u0627\u0644\u0645\u0641\u062a\u0627\u062d\u060c \u0648\u0628\u0639\u062f\u064a\u0646 \u062d\u0637\u0647 \u0641\u064a \u0627\u0644\u0642\u0627\u0626\u0645\u0629 \u2190 Your keys.")
                            .setPositiveButton("Get API key", (dd, w) ->
                                openUrl("https://" + MODEL_SIGNUP[idx]))
                            .setNegativeButton("Close", null).show();
                    }
                }
            }).show();
    }

    private void keysDialog() {
        LinearLayout form = new LinearLayout(this);
        form.setOrientation(LinearLayout.VERTICAL);
        form.setPadding(48, 24, 48, 8);
        EditText base = field("Base URL (empty = Kilo free)", prefs.getString("base_url", ""));
        EditText key = field("API Key (stored on phone only)", prefs.getString("api_key", ""));
        key.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        final String oldCustom = prefs.getString("custom_model", "");
        EditText model = field("Custom model id", oldCustom);
        form.addView(base); form.addView(key); form.addView(model);
        String[][] provs = {{"key_groq", "Groq free key", "console.groq.com/keys"},
            {"key_gemini", "Gemini free key", "aistudio.google.com/apikey"},
            {"key_openrouter", "OpenRouter free key", "openrouter.ai/keys"},
            {"key_cerebras", "Cerebras free key", "cloud.cerebras.ai"},
            {"key_mistral", "Mistral free key", "console.mistral.ai"},
            {"key_nvidia", "NVIDIA free key", "build.nvidia.com"},
            {"key_coarena", "Coarena free key", "coarena.ai/account/api"},
            {"key_sean", "Sean AI free key", "go.toter.me"},
            {"key_kelivo", "KelivoIN free key", "kelivo.psycheas.top"}};
        EditText[] provFields = new EditText[provs.length];
        for (int i = 0; i < provs.length; i++) {
            provFields[i] = field(provs[i][1], prefs.getString(provs[i][0], ""));
            provFields[i].setInputType(InputType.TYPE_CLASS_TEXT
                | InputType.TYPE_TEXT_VARIATION_PASSWORD);
            form.addView(provFields[i]);
            Button getKey = new Button(this);
            getKey.setText("Get API key — " + provs[i][1].replace(" free key", ""));
            final String signupUrl = "https://" + provs[i][2];
            getKey.setOnClickListener(v -> openUrl(signupUrl));
            form.addView(getKey);
        }
        ScrollView scroll = new ScrollView(this);
        scroll.addView(form);
        new AlertDialog.Builder(this).setTitle("Your keys")
            .setView(scroll)
            .setPositiveButton("Save", (d, w) -> {
                String newCustom = model.getText().toString().trim();
                android.content.SharedPreferences.Editor ed = prefs.edit()
                    .putString("base_url", base.getText().toString().trim())
                    .putString("api_key", key.getText().toString().trim())
                    .putString("custom_model", newCustom)
                    .putBoolean("model_sel_v26", true);
                if (!newCustom.isEmpty() && !newCustom.equals(oldCustom))
                    ed.putInt("model_idx", MODEL_NAMES.length);
                else if (newCustom.isEmpty() && selectedIdx() >= MODEL_NAMES.length)
                    ed.putInt("model_idx", 0);
                for (int i = 0; i < provs.length; i++)
                    ed.putString(provs[i][0], provFields[i].getText().toString().trim());
                ed.apply();
                updateModelLabel();
                bubble("Settings saved on this phone only.", false);
            })
            .setNegativeButton("Cancel", null).show();
    }

    private EditText field(String hint, String value) {
        EditText e = new EditText(this);
        e.setHint(hint);
        e.setText(value);
        return e;
    }

    private void addBubbleView(String text, boolean mine) {
        if (!mine) {
            LinearLayout r = new LinearLayout(this);
            r.setGravity(Gravity.TOP);
            ImageView av = new ImageView(this);
            av.setImageResource(getResources().getIdentifier("ic_launcher", "mipmap", getPackageName()));
            av.setBackground(rounded(chip, dp(12)));
            av.setClipToOutline(true);
            LinearLayout.LayoutParams avp = new LinearLayout.LayoutParams(dp(30), dp(30));
            avp.rightMargin = dp(8); avp.topMargin = dp(10);
            r.addView(av, avp);
            TextView t = new TextView(this);
            t.setText(text);
            t.setTextSize(16);
            t.setPadding(dp(16), dp(12), dp(16), dp(12));
            t.setTextColor(fg);
            t.setBackground(rounded(bubbleBg, dp(22)));
            LinearLayout.LayoutParams tp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            tp.rightMargin = dp(48);
            r.addView(t, tp);
            LinearLayout.LayoutParams rp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            rp.gravity = Gravity.START;
            chat.addView(r, rp);
            return;
        }
        TextView t = new TextView(this);
        t.setText(text);
        t.setTextSize(16);
        t.setPadding(dp(16), dp(12), dp(16), dp(12));
        t.setTextColor(mine ? bg : fg);
        t.setBackground(rounded(mine ? fg : bubbleBg, dp(22)));
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        p.gravity = mine ? Gravity.END : Gravity.START;
        p.topMargin = dp(8);
        p.leftMargin = mine ? dp(56) : 0;
        p.rightMargin = mine ? 0 : dp(56);
        chat.addView(t, p);
    }

    private void bubble(String text, boolean mine) {
        runOnUiThread(() -> {
            addBubbleView(text, mine);
            if (!rendering) appendMessage(text, mine);
            scroll.post(() -> scroll.fullScroll(ScrollView.FOCUS_DOWN));
        });
    }

    private void handle() {
        String msg = input.getText().toString().trim();
        if (msg.isEmpty()) return;
        input.setText("");
        bubble(msg, true);
        DragonAccessibilityService svc = DragonAccessibilityService.instance;
        if (msg.equals("/screen")) {
            bubble(svc == null ? "Accessibility not enabled yet." : svc.readScreen(), false);
        } else if (msg.startsWith("/tap ")) {
            String target = msg.substring(5).trim();
            bubble(svc == null ? "Accessibility not enabled yet."
                : (svc.tapText(target) ? "Tapped: " + target : "Not found: " + target), false);
        } else if (msg.equals("/back") || msg.equals("/home") || msg.equals("/recents") || msg.equals("/notifications")) {
            bubble(svc == null ? "Accessibility not enabled yet."
                : String.valueOf(svc.global(msg.substring(1))), false);
        } else if (msg.equals("/notifications-list")) {
            bubble(DragonNotificationListener.dump(), false);
        } else if (msg.startsWith("/chat ")) {
            String q = msg.substring(6).trim();
            new Thread(() -> bubble(askModel(q), false)).start();
        } else {
            new Thread(() -> { String r = agentLoop(msg); bubble(r, false); speak(r); }).start();
        }
    }



    // ---------- bottom nav, spaces, whatsapp ----------
    private LinearLayout bottomNav() {
        LinearLayout nav = new LinearLayout(this);
        nav.setBackgroundColor(dark ? Color.rgb(23, 23, 23) : Color.WHITE);
        nav.setPadding(dp(12), dp(8), dp(12), dp(18));
        nav.setGravity(Gravity.CENTER);
        String[][] items = {{"\uD83D\uDCAC", "Chat"}, {"\uD83D\uDCC4", "Feed"},
            {"\uD83D\uDCA1", "Ideas"}, {"\u2611", "Goals"}, {"\uD83D\uDDC2", "Spaces"}};
        for (String[] it : items) {
            TextView b = new TextView(this);
            b.setText(it[0]);
            b.setTextSize(24);
            b.setGravity(Gravity.CENTER);
            b.setTextColor(fg);
            b.setPadding(dp(6), dp(6), dp(6), dp(6));
            b.setOnClickListener(v -> {
                hideAllTabs();
                if (it[1].equals("Chat")) scroll.setVisibility(View.VISIBLE);
                else if (it[1].equals("Feed")) { feedScroll.setVisibility(View.VISIBLE); renderFeed(); }
                else if (it[1].equals("Ideas")) {
                    scroll.setVisibility(View.VISIBLE);
                    bubble("💡 أفكار لليوم:\n1. راجع أهدافك وحدّث تقدمك\n2. اعمل Feed النهارده\n3. جرّب تقولي مهمة على الفون وأنا أنفذها", false);
                }
                else if (it[1].equals("Goals")) { goalsScroll.setVisibility(View.VISIBLE); renderGoals(); }
                else if (it[1].equals("Spaces")) showSpaces();
            });
            nav.addView(b, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        }
        return nav;
    }

    private JSONArray loadSpaces() {
        try { return new JSONArray(prefs.getString("spaces_json", "[]")); }
        catch (Exception e) { return new JSONArray(); }
    }

    private String createSpace(String title, String body) {
        try {
            JSONArray all = loadSpaces();
            JSONObject sp = new JSONObject();
            sp.put("title", title.isEmpty() ? "Untitled space" : title);
            sp.put("body", body);
            sp.put("ts", System.currentTimeMillis());
            JSONArray out = new JSONArray();
            out.put(sp);
            for (int i = 0; i < all.length(); i++) out.put(all.get(i));
            prefs.edit().putString("spaces_json", out.toString()).apply();
            runOnUiThread(this::renderSpaces);
            return "space created: " + sp.optString("title");
        } catch (Exception e) { return "space error: " + e.getMessage(); }
    }

    private String listSpaces() {
        JSONArray all = loadSpaces();
        if (all.length() == 0) return "(no spaces yet)";
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < all.length(); i++)
            sb.append(i).append(". ").append(all.optJSONObject(i).optString("title")).append("\n");
        return sb.toString();
    }

    private void hideAllTabs() {
        scroll.setVisibility(View.GONE);
        spacesScroll.setVisibility(View.GONE);
        feedScroll.setVisibility(View.GONE);
        goalsScroll.setVisibility(View.GONE);
    }

    private void showSpaces() {
        hideAllTabs();
        spacesScroll.setVisibility(View.VISIBLE);
        renderSpaces();
    }

    private void renderSpaces() {
        spacesList.removeAllViews();
        TextView head = new TextView(this);
        head.setText("🗂  Spaces");
        head.setTextSize(22);
        head.setTextColor(fg);
        head.setPadding(dp(4), dp(4), 0, dp(12));
        spacesList.addView(head);
        TextView add = new TextView(this);
        add.setText("＋  New space");
        add.setTextSize(16);
        add.setTextColor(fg);
        add.setPadding(dp(16), dp(14), dp(16), dp(14));
        add.setBackground(rounded(chip, dp(18)));
        add.setOnClickListener(v -> {
            EditText title = field("Space title", "");
            EditText body = field("Content (text or HTML)", "");
            body.setMinLines(4);
            LinearLayout form = new LinearLayout(this);
            form.setOrientation(LinearLayout.VERTICAL);
            form.addView(title); form.addView(body);
            new AlertDialog.Builder(this).setTitle("New space").setView(form)
                .setPositiveButton("Create", (d, w) -> {
                    createSpace(title.getText().toString(), body.getText().toString());
                    renderSpaces();
                })
                .setNegativeButton("Cancel", null).show();
        });
        spacesList.addView(add);
        JSONArray all = loadSpaces();
        for (int i = 0; i < all.length(); i++) {
            JSONObject sp = all.optJSONObject(i);
            TextView card = new TextView(this);
            String body = sp.optString("body");
            card.setText(sp.optString("title") + "\n" + (body.length() > 120 ? body.substring(0, 120) + "…" : body));
            card.setTextSize(15);
            card.setTextColor(fg);
            card.setPadding(dp(16), dp(14), dp(16), dp(14));
            card.setBackground(rounded(bubbleBg, dp(18)));
            LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            cp.topMargin = dp(10);
            card.setOnClickListener(v -> openSpace(sp));
            card.setOnLongClickListener(v -> {
                new AlertDialog.Builder(this).setTitle("Delete space?")
                    .setMessage(sp.optString("title"))
                    .setPositiveButton("Delete", (d, w) -> {
                        JSONArray cur = loadSpaces();
                        JSONArray out = new JSONArray();
                        for (int j = 0; j < cur.length(); j++)
                            if (cur.optJSONObject(j).optLong("ts") != sp.optLong("ts"))
                                out.put(cur.opt(j));
                        prefs.edit().putString("spaces_json", out.toString()).apply();
                        renderSpaces();
                    })
                    .setNegativeButton("Cancel", null).show();
                return true;
            });
            spacesList.addView(card, cp);
        }
    }

    private void openSpace(JSONObject sp) {
        String body = sp.optString("body");
        AlertDialog.Builder b = new AlertDialog.Builder(this).setTitle(sp.optString("title"));
        if (body.trim().startsWith("<")) {
            WebView wv = new WebView(this);
            wv.getSettings().setJavaScriptEnabled(true);
            wv.loadDataWithBaseURL(null, body, "text/html", "UTF-8", null);
            b.setView(wv);
        } else {
            b.setMessage(body);
        }
        b.setPositiveButton("Close", null).show();
    }

    private void whatsappDialog() {
        String[] opts = {"Recent WhatsApp messages", "Reply to a chat",
            "Send to a number", "Open WhatsApp", "Notification access settings"};
        new AlertDialog.Builder(this).setTitle("🟢  WhatsApp")
            .setItems(opts, (d, w) -> {
                if (w == 0) {
                    spacesScroll.setVisibility(View.GONE);
                    scroll.setVisibility(View.VISIBLE);
                    bubble(DragonNotificationListener.dumpWhatsApp(), false);
                } else if (w == 1) {
                    EditText title = field("Chat name (as in notification)", "");
                    EditText text = field("Reply text", "");
                    LinearLayout form = new LinearLayout(this);
                    form.setOrientation(LinearLayout.VERTICAL);
                    form.addView(title); form.addView(text);
                    new AlertDialog.Builder(this).setTitle("Reply on WhatsApp").setView(form)
                        .setPositiveButton("Send", (dd, ww) -> bubble(
                            DragonNotificationListener.replyWhatsApp(
                                title.getText().toString(), text.getText().toString()), false))
                        .setNegativeButton("Cancel", null).show();
                } else if (w == 2) {
                    EditText num = field("Number +20...", "");
                    EditText text = field("Message", "");
                    LinearLayout form = new LinearLayout(this);
                    form.setOrientation(LinearLayout.VERTICAL);
                    form.addView(num); form.addView(text);
                    new AlertDialog.Builder(this).setTitle("Send on WhatsApp").setView(form)
                        .setPositiveButton("Open chat", (dd, ww) -> {
                            String n = num.getText().toString().replaceAll("[^0-9]", "");
                            Intent i = new Intent(Intent.ACTION_VIEW, Uri.parse(
                                "https://wa.me/" + n + "?text=" + Uri.encode(text.getText().toString())));
                            i.setPackage("com.whatsapp");
                            startActivity(i);
                        })
                        .setNegativeButton("Cancel", null).show();
                } else if (w == 3) {
                    Intent i = getPackageManager().getLaunchIntentForPackage("com.whatsapp");
                    if (i != null) startActivity(i);
                    else bubble("WhatsApp not installed.", false);
                } else {
                    startActivity(new Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS));
                }
            }).show();
    }


    // ---------- feed & goals (nanoMuse-inspired, native Dragon) ----------
    private JSONArray loadJson(String key) {
        try { return new JSONArray(prefs.getString(key, "[]")); }
        catch (Exception e) { return new JSONArray(); }
    }

    private String prependJson(String key, JSONObject item) {
        try {
            JSONArray all = loadJson(key);
            JSONArray out = new JSONArray();
            out.put(item);
            for (int i = 0; i < all.length(); i++) out.put(all.get(i));
            prefs.edit().putString(key, out.toString()).apply();
            return null;
        } catch (Exception e) { return e.getMessage(); }
    }

    private String postFeed(String title, String body) {
        try {
            JSONObject it = new JSONObject();
            it.put("title", title); it.put("body", body);
            it.put("ts", System.currentTimeMillis());
            String err = prependJson("feed_json", it);
            runOnUiThread(this::renderFeed);
            return err == null ? "feed card posted: " + title : "feed error: " + err;
        } catch (Exception e) { return "feed error: " + e.getMessage(); }
    }

    private String createGoal(String title, String detail) {
        try {
            JSONObject g = new JSONObject();
            g.put("title", title); g.put("detail", detail);
            g.put("done", false); g.put("ts", System.currentTimeMillis());
            String err = prependJson("goals_json", g);
            runOnUiThread(this::renderGoals);
            return err == null ? "goal added: " + title : "goal error: " + err;
        } catch (Exception e) { return "goal error: " + e.getMessage(); }
    }

    private String listGoals() {
        JSONArray all = loadJson("goals_json");
        if (all.length() == 0) return "(no goals yet)";
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < all.length(); i++) {
            JSONObject g = all.optJSONObject(i);
            sb.append(g.optBoolean("done") ? "✅ " : "🎯 ")
              .append(g.optString("title")).append(" — ")
              .append(g.optString("detail")).append("\n");
        }
        return sb.toString();
    }

    private TextView tabHead(String text) {
        TextView h = new TextView(this);
        h.setText(text); h.setTextSize(22); h.setTextColor(fg);
        h.setPadding(dp(4), dp(4), 0, dp(12));
        return h;
    }

    private TextView card(String text) {
        TextView c = new TextView(this);
        c.setText(text); c.setTextSize(15); c.setTextColor(fg);
        c.setPadding(dp(16), dp(14), dp(16), dp(14));
        c.setBackground(rounded(bubbleBg, dp(18)));
        LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        cp.topMargin = dp(10);
        c.setLayoutParams(cp);
        return c;
    }

    private void renderFeed() {
        feedList.removeAllViews();
        feedList.addView(tabHead(new SimpleDateFormat("EEEE", Locale.ENGLISH).format(new Date()) + " feed"));
        TextView gen = card("✨  Generate today's feed");
        gen.setOnClickListener(v -> {
            hideAllTabs(); scroll.setVisibility(View.VISIBLE);
            bubble("اعمل Feed النهارده", true);
            new Thread(() -> bubble(agentLoop(
                "اكتب كارت Feed صباحي ليا: لخص أهم الإشعارات وأهدافي الحالية، "
                + "وانشره بأداة post_feed، وبعدين قولي إنك نشرته."), false)).start();
        });
        feedList.addView(gen);
        JSONArray all = loadJson("feed_json");
        if (all.length() == 0) feedList.addView(card("لسه مفيش كروت. دوس Generate أو اطلب من Dragon ينشر كارت."));
        for (int i = 0; i < all.length(); i++) {
            JSONObject it = all.optJSONObject(i);
            TextView c = card(it.optString("title") + "\n\n" + it.optString("body")
                + "\n\n❤️        💬 Discuss        ⓘ");
            c.setOnClickListener(v -> {
                hideAllTabs(); scroll.setVisibility(View.VISIBLE);
                input.setText("ناقش كارت: " + it.optString("title"));
                handle();
            });
            feedList.addView(c);
        }
    }

    private void renderGoals() {
        goalsList.removeAllViews();
        goalsList.addView(tabHead("Goals"));
        TextView tracking = new TextView(this);
        tracking.setText("● Tracking");
        tracking.setTextSize(17);
        tracking.setTextColor(Color.rgb(22, 163, 74));
        tracking.setPadding(dp(4), dp(4), 0, dp(6));
        goalsList.addView(tracking);
        TextView add = card("＋  New goal");
        add.setOnClickListener(v -> {
            EditText title = field("Goal title", "");
            EditText detail = field("Detail", "");
            LinearLayout form = new LinearLayout(this);
            form.setOrientation(LinearLayout.VERTICAL);
            form.addView(title); form.addView(detail);
            new AlertDialog.Builder(this).setTitle("New goal").setView(form)
                .setPositiveButton("Add", (d, w) -> {
                    createGoal(title.getText().toString(), detail.getText().toString());
                    renderGoals();
                })
                .setNegativeButton("Cancel", null).show();
        });
        goalsList.addView(add);
        JSONArray all = loadJson("goals_json");
        if (all.length() == 0) goalsList.addView(card("لسه مفيش أهداف. ضيف هدف أو قولي في الشات «ضيف هدف كذا»."));
        for (int i = 0; i < all.length(); i++) {
            JSONObject g = all.optJSONObject(i);
            TextView c = card((g.optBoolean("done") ? "✅ " : "🎯 ")
                + g.optString("title") + "\n" + g.optString("detail"));
            c.setOnClickListener(v -> {
                try {
                    JSONArray cur = loadJson("goals_json");
                    for (int j = 0; j < cur.length(); j++)
                        if (cur.optJSONObject(j).optLong("ts") == g.optLong("ts"))
                            cur.optJSONObject(j).put("done", !g.optBoolean("done"));
                    prefs.edit().putString("goals_json", cur.toString()).apply();
                    renderGoals();
                } catch (Exception ignored) {}
            });
            goalsList.addView(c);
        }
        TextView routines = new TextView(this);
        routines.setText("Routines");
        routines.setTextSize(19);
        routines.setTextColor(fg);
        routines.setPadding(dp(4), dp(22), 0, dp(6));
        goalsList.addView(routines);
        goalsList.addView(card("⚡ Write the feed\nDaily 08:00"));
        TextView create = new TextView(this);
        create.setText("Create a goal");
        create.setTextSize(19);
        create.setTextColor(fg);
        create.setPadding(dp(4), dp(22), 0, dp(6));
        goalsList.addView(create);
        String[] cats = {"♡  Health", "👥  Relationships", "$  Finance", "💼  Career"};
        for (String cat : cats) {
            TextView row = card(cat + "                                        ＋");
            row.setOnClickListener(v -> {
                hideAllTabs(); scroll.setVisibility(View.VISIBLE);
                input.setText("ضيف هدف " + cat.substring(3) + ": ");
                input.requestFocus();
            });
            goalsList.addView(row);
        }
    }


    // ---------- voice ----------
    private void speak(String text) {
        if (!voiceReply || tts == null || text == null) return;
        String clean = text.replaceAll("[#*`🔧📰🎯🗂🟢💬⚙👋📱🔔✨✅＋]", " ").trim();
        if (clean.length() > 600) clean = clean.substring(0, 600);
        tts.speak(clean, TextToSpeech.QUEUE_FLUSH, null, "dragon");
    }

    private void startListening() {
        if (checkSelfPermission("android.permission.RECORD_AUDIO")
                != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{"android.permission.RECORD_AUDIO"}, 7);
            bubble("اسمح بالمايك الأول وبعدين دوس 🎤 تاني.", false);
            return;
        }
        if (!SpeechRecognizer.isRecognitionAvailable(this)) {
            bubble("التعرف على الصوت مش متاح على الجهاز ده.", false);
            return;
        }
        SpeechRecognizer sr = SpeechRecognizer.createSpeechRecognizer(this);
        sr.setRecognitionListener(new RecognitionListener() {
            public void onReadyForSpeech(Bundle p) { bubble("🎤 بسمعك… اتكلم", false); }
            public void onBeginningOfSpeech() {}
            public void onRmsChanged(float v) {}
            public void onBufferReceived(byte[] b) {}
            public void onEndOfSpeech() {}
            public void onError(int e) {
                bubble("ما سمعتش كويس (خطأ " + e + ")، جرب تاني.", false);
                sr.destroy();
            }
            public void onResults(Bundle results) {
                java.util.ArrayList<String> heard = results.getStringArrayList(
                    SpeechRecognizer.RESULTS_RECOGNITION);
                sr.destroy();
                if (heard != null && !heard.isEmpty()) {
                    voiceReply = true;
                    prefs.edit().putBoolean("voice_reply", true).apply();
                    input.setText(heard.get(0));
                    handle();
                }
            }
            public void onPartialResults(Bundle p) {}
            public void onEvent(int t, Bundle p) {}
        });
        Intent i = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
        i.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
        i.putExtra(RecognizerIntent.EXTRA_LANGUAGE, "ar-EG");
        i.putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, false);
        sr.startListening(i);
    }

    // ===== Dragon Agent: model + bridge tools loop (v0.14) =====
    private static final String AGENT_SYSTEM =
        "You are Dragon, Mido's personal agent living on his Android phone, like Muse but local. "
        + "You can act on the phone through tools. Reply to the user in Arabic, technical terms in English, short and direct.\n"
        + "TOOLS: to use a tool, reply with ONLY one JSON object, no other text:\n"
        + "{\"tool\":\"screen\"} read current screen elements\n"
        + "{\"tool\":\"tap_text\",\"text\":\"...\"} tap element containing text\n"
        + "{\"tool\":\"tap_xy\",\"x\":0,\"y\":0}\n"
        + "{\"tool\":\"swipe\",\"x1\":0,\"y1\":0,\"x2\":0,\"y2\":0,\"duration\":300}\n"
        + "{\"tool\":\"key\",\"action\":\"back|home|recents|notifications|quick_settings|lock\"}\n"
        + "{\"tool\":\"text\",\"text\":\"...\"} set text in focused field\n"
        + "{\"tool\":\"paste\"} paste clipboard into focused field\n"
        + "{\"tool\":\"open_app\",\"package\":\"com.example\"} launch app by package\n"
        + "{\"tool\":\"exec\",\"cmd\":\"...\"} shell as Dragon uid\n"
        + "{\"tool\":\"termux_exec\",\"cmd\":\"...\"} shell inside Termux (python/git/curl/pkg, files in ~/)\n"
        + "{\"tool\":\"notifications\"} list notifications\n"
        + "{\"tool\":\"remember\",\"text\":\"...\"} save a durable fact about Mido\n"
        + "{\"tool\":\"create_space\",\"title\":\"...\",\"body\":\"...\"} create a Space card (body may be HTML)\n"
        + "{\"tool\":\"list_spaces\"}\n"
        + "{\"tool\":\"create_goal\",\"title\":\"...\",\"detail\":\"...\"} add a goal\n"
        + "{\"tool\":\"list_goals\"}\n"
        + "{\"tool\":\"post_feed\",\"title\":\"...\",\"body\":\"...\"} publish a Feed card\n"
        + "{\"tool\":\"whatsapp_notifications\"} recent WhatsApp messages from notifications\n"
        + "{\"tool\":\"whatsapp_reply\",\"title\":\"...\",\"text\":\"...\"} reply in that WhatsApp chat\n"
        + "{\"tool\":\"whatsapp_send\",\"number\":\"+20...\",\"text\":\"...\"} open WhatsApp chat with text ready, then tap send\n"
        + "{\"tool\":\"wait\",\"seconds\":2}\n"
        + "RULES: one tool per reply. After acting, read the screen to verify before claiming done. "
        + "Never claim success without tool evidence. If a tool fails, try another way once, then report honestly. "
        + "For plain questions needing no phone action, just answer normally without tools. "
        + "When the task is finished, reply with the final answer in Arabic, no JSON.";

    private String withAutoNote(String reply) {
        if (selectedIdx() < 0 && lastAutoIdx >= 0
                && reply != null && !reply.startsWith("Error:"))
            return reply + "\n\n\u2014 Auto \u0627\u062e\u062a\u0627\u0631 "
                + modelLabelFor(lastAutoIdx);
        return reply;
    }

    private String agentLoop(String msg) {
        try {
            JSONArray messages = new JSONArray();
            String memory = prefs.getString("agent_memory", "");
            messages.put(new JSONObject().put("role", "system")
                .put("content", AGENT_SYSTEM + (memory.isEmpty() ? "" : "\nMEMORY:\n" + memory)));
            JSONObject cur = findChat(currentChatId);
            if (cur != null) {
                JSONArray m = cur.optJSONArray("messages");
                if (m != null) {
                    int from = Math.max(0, m.length() - 12);
                    for (int i = from; i < m.length(); i++) {
                        JSONObject mm = m.optJSONObject(i);
                        messages.put(new JSONObject()
                            .put("role", mm.optBoolean("mine") ? "user" : "assistant")
                            .put("content", mm.optString("text")));
                    }
                }
            }
            boolean lastIsMsg = messages.length() > 1
                && msg.equals(messages.getJSONObject(messages.length() - 1).optString("content"));
            if (!lastIsMsg)
                messages.put(new JSONObject().put("role", "user").put("content", msg));
            for (int step = 0; step < 12; step++) {
                String reply = callModel(messages);
                JSONObject tool = parseTool(reply);
                if (tool == null) return withAutoNote(reply);
                String name = tool.optString("tool");
                bubble("🔧 " + name, false);
                String result = runTool(tool);
                if (result.length() > 6000) result = result.substring(0, 6000) + "…[truncated]";
                messages.put(new JSONObject().put("role", "assistant").put("content", reply));
                messages.put(new JSONObject().put("role", "user")
                    .put("content", "TOOL_RESULT " + name + ":\n" + result));
            }
            return "وصلت لحد 12 خطوة ولسه مخلصتش. قولي أكمل ولا أوقف هنا.";
        } catch (Exception e) {
            return "Error: " + e.getMessage();
        }
    }

    private JSONObject parseTool(String reply) {
        try {
            int a = reply.indexOf('{'), b = reply.lastIndexOf('}');
            if (a < 0 || b <= a) return null;
            JSONObject o = new JSONObject(reply.substring(a, b + 1));
            return o.has("tool") ? o : null;
        } catch (Exception e) { return null; }
    }

    private String runTool(JSONObject t) {
        DragonAccessibilityService svc = DragonAccessibilityService.instance;
        try {
            switch (t.optString("tool")) {
                case "screen":
                    return svc == null ? "Accessibility not enabled" : svc.readScreen();
                case "tap_text":
                    return svc == null ? "Accessibility not enabled"
                        : "tapped=" + svc.tapText(t.optString("text"));
                case "tap_xy":
                    return svc == null ? "Accessibility not enabled"
                        : "tapped=" + svc.tapAt(t.optInt("x"), t.optInt("y"));
                case "swipe":
                    return svc == null ? "Accessibility not enabled"
                        : "ok=" + svc.swipe(t.optInt("x1"), t.optInt("y1"),
                            t.optInt("x2"), t.optInt("y2"), t.optInt("duration", 300));
                case "key":
                    return svc == null ? "Accessibility not enabled"
                        : "ok=" + svc.global(t.optString("action"));
                case "text":
                    return svc == null ? "Accessibility not enabled"
                        : "ok=" + svc.setText(t.optString("text"));
                case "paste":
                    return svc == null ? "Accessibility not enabled" : "ok=" + svc.paste();
                case "open_app": {
                    android.content.Intent i = getPackageManager()
                        .getLaunchIntentForPackage(t.optString("package"));
                    if (i == null) return "app not found: " + t.optString("package");
                    i.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK);
                    startActivity(i);
                    Thread.sleep(1200);
                    return svc == null ? "opened" : "opened\n" + svc.readScreen();
                }
                case "exec": {
                    Process proc = new ProcessBuilder("sh", "-c", t.optString("cmd"))
                        .redirectErrorStream(true).start();
                    String out = new String(proc.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
                    return "exit=" + proc.waitFor() + "\n" + out;
                }
                case "termux_exec":
                    return DragonBridgeServer.get(this).execTermux(t.optString("cmd")).toString();
                case "notifications":
                    return DragonNotificationListener.dump();
                case "remember": {
                    String mem = prefs.getString("agent_memory", "");
                    prefs.edit().putString("agent_memory",
                        (mem.isEmpty() ? "" : mem + "\n") + "- " + t.optString("text")).apply();
                    return "saved";
                }
                case "create_space":
                    return createSpace(t.optString("title"), t.optString("body"));
                case "list_spaces":
                    return listSpaces();
                case "create_goal":
                    return createGoal(t.optString("title"), t.optString("detail"));
                case "list_goals":
                    return listGoals();
                case "post_feed":
                    return postFeed(t.optString("title"), t.optString("body"));
                case "whatsapp_notifications":
                    return DragonNotificationListener.dumpWhatsApp();
                case "whatsapp_reply":
                    return DragonNotificationListener.replyWhatsApp(
                        t.optString("title"), t.optString("text"));
                case "whatsapp_send": {
                    String num = t.optString("number").replaceAll("[^0-9]", "");
                    Intent i = new Intent(Intent.ACTION_VIEW, Uri.parse(
                        "https://wa.me/" + num + "?text=" + Uri.encode(t.optString("text"))));
                    i.setPackage("com.whatsapp");
                    i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                    startActivity(i);
                    Thread.sleep(1500);
                    return svc == null ? "opened WhatsApp, tap send manually"
                        : "opened, now tap send:\n" + svc.readScreen();
                }
                case "wait":
                    Thread.sleep(Math.min(10, Math.max(1, t.optInt("seconds", 2))) * 1000L);
                    return svc == null ? "waited" : svc.readScreen();
                default:
                    return "unknown tool";
            }
        } catch (Exception e) {
            return "tool error: " + e.getMessage();
        }
    }

    // Auto (strongest first): pick a chain by message type, try in order,
    // skip key models without a saved key, fall through on error/429.
    private int[] autoChain(String text) {
        String t = text == null ? "" : text.toLowerCase(Locale.ROOT);
        int[] chain;
        if (t.matches("(?s).*(code|coding|bug|error|exception|script|python|java|javascript|android|compile|function|class |api|sql|html|css|\u0643\u0648\u062f|\u0628\u0631\u0645\u062c\u0629|\u0633\u0643\u0631\u064a\u0628\u062a|\u062e\u0637\u0623|\u062a\u0635\u0644\u064a\u062d).*"))
            chain = new int[]{42, 10, 11, 1, 27};          // Qwen397, DeepSeek, Nemotron Ultra, Free Coding
        else if (t.matches("(?s).*(image|photo|screenshot|picture|vision|\u0635\u0648\u0631\u0629|\u0633\u0643\u0631\u064a\u0646|\u0634\u0648\u0641 \u0627\u0644\u0635\u0648\u0631\u0629).*"))
            chain = new int[]{42, 21, 32, 20, 10};         // Qwen2.5 VL72, Nemotron Super VL, Qwen3 VL, Qwen397
        else if (t.matches("(?s).*(translate|translation|\u062a\u0631\u062c\u0645|\u062a\u0631\u062c\u0645\u0629).*"))
            chain = new int[]{42, 15, 10, 1, 40};          // Llama70 OVH, Qwen397, Nemotron Ultra, Mistral key
        else if (t.matches("(?s).*(math|calculate|equation|proof|logic|\u0631\u064a\u0627\u0636\u064a\u0627\u062a|\u062d\u0633\u0627\u0628|\u0645\u0639\u0627\u062f\u0644\u0629|\u0645\u0646\u0637\u0642).*"))
            chain = new int[]{42, 8, 10, 1, 28};           // GPT-OSS 120, Qwen397, Nemotron Ultra, DeepSeek R1
        else if (text != null && text.length() > 600)
            chain = new int[]{42, 10, 1, 8, 0};            // long: Qwen397, Nemotron Ultra, GPT-OSS 120, Kilo Auto
        else
            chain = new int[]{42, 1, 10, 25, 0};           // general: Nemotron Ultra, Qwen397, JarvisClaw, Kilo Auto
        java.util.ArrayList<Integer> out = new java.util.ArrayList<>();
        for (int idx : chain) {
            String kp = MODEL_KEY_PREFS[idx];
            if (!kp.isEmpty() && prefs.getString(kp, "").isEmpty()) continue;
            out.add(idx);
        }
        int[] r = new int[out.size()];
        for (int i = 0; i < r.length; i++) r[i] = out.get(i);
        return r;
    }

    private String lastUserText(JSONArray messages) {
        for (int i = messages.length() - 1; i >= 0; i--) {
            JSONObject m = messages.optJSONObject(i);
            if (m != null && "user".equals(m.optString("role")))
                return m.optString("content");
        }
        return "";
    }

    private String callModel(JSONArray messages) throws Exception {
        int sel = selectedIdx();
        if (sel >= 0) return callModelIdx(sel, messages, 120000);
        String lastErr = "";
        for (int idx : autoChain(lastUserText(messages))) {
            try {
                String reply = callModelIdx(idx, messages, 90000);
                if (reply != null && !reply.trim().isEmpty()
                        && !reply.startsWith("Error:")
                        && !reply.startsWith("\u26a0")) {
                    lastAutoIdx = idx;
                    return reply;
                }
                lastErr = reply == null ? "empty reply" : reply;
            } catch (Exception e) {
                lastErr = String.valueOf(e.getMessage());
            }
        }
        lastAutoIdx = -2;
        return "Error: Auto \u2014 \u0643\u0644 \u0627\u0644\u0628\u062f\u0627\u0626\u0644 \u0641\u0634\u0644\u062a. \u0622\u062e\u0631 \u062e\u0637\u0623: " + lastErr;
    }

    private String callModelIdx(int idx, JSONArray messages, int readTimeoutMs)
            throws Exception {
        String url, model, key;
        if (idx >= MODEL_NAMES.length) {               // custom model
            String base = prefs.getString("base_url", "");
            url = base.isEmpty() ? KILO_URL
                : (base.endsWith("/") ? base + "chat/completions"
                                      : base + "/chat/completions");
            model = prefs.getString("custom_model", "");
            key = prefs.getString("api_key", "");
        } else {
            url = MODEL_URLS[idx];
            model = MODEL_IDS[idx];
            String keyPref = MODEL_KEY_PREFS[idx];
            key = keyPref.isEmpty() ? "" : prefs.getString(keyPref, "");
            if (!keyPref.isEmpty() && key.isEmpty())
                return "\u26a0\ufe0f \u0627\u0644\u0645\u0648\u062f\u064a\u0644 \u062f\u0647 \u0645\u062d\u062a\u0627\u062c \u0645\u0641\u062a\u0627\u062d \u0645\u062c\u0627\u0646\u064a. \u0627\u0639\u0645\u0644 \u062d\u0633\u0627\u0628 \u0648\u062e\u062f \u0627\u0644\u0645\u0641\u062a\u0627\u062d \u0645\u0646 "
                    + MODEL_SIGNUP[idx] + " \u0648\u062d\u0637\u0647 \u0641\u064a \u0627\u0644\u0642\u0627\u0626\u0645\u0629 \u2190 Your keys.";
            if ("aihorde".equals(model)) return askAiHorde(messages);
        }
        JSONObject body = new JSONObject();
        body.put("model", model);
        body.put("messages", messages);
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        c.setRequestMethod("POST");
        c.setRequestProperty("Content-Type", "application/json");
        c.setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android 13) AppleWebKit/537.36 Chrome/120 Mobile Safari/537.36");
        if (!key.isEmpty())
            c.setRequestProperty("Authorization", "Bearer " + key);
        c.setDoOutput(true);
        c.setConnectTimeout(30000);
        c.setReadTimeout(readTimeoutMs);
        try (OutputStream os = c.getOutputStream()) {
            os.write(body.toString().getBytes(StandardCharsets.UTF_8));
        }
        JSONObject resp = new JSONObject(readAll(c));
        if (resp.has("error")) {
            Object err = resp.get("error");
            return "Error: " + (err instanceof JSONObject
                ? ((JSONObject) err).optString("message", err.toString())
                : String.valueOf(err));
        }
        JSONObject message = resp.getJSONArray("choices").getJSONObject(0)
            .getJSONObject("message");
        String content = message.optString("content", "");
        if (content.isEmpty()) content = message.optString("reasoning_content", "");
        return content;
    }

    private String askModel(String msg) {
        try {
            JSONArray messages = new JSONArray();
            messages.put(new JSONObject().put("role", "system")
                .put("content", "You are Dragon, Mido's personal assistant on his phone. Reply in Arabic, technical terms in English, short and direct."));
            // Send recent history of this chat so replies keep context.
            JSONObject cur = findChat(currentChatId);
            if (cur != null) {
                JSONArray m = cur.optJSONArray("messages");
                if (m != null) {
                    int from = Math.max(0, m.length() - 20);
                    for (int i = from; i < m.length(); i++) {
                        JSONObject mm = m.optJSONObject(i);
                        messages.put(new JSONObject()
                            .put("role", mm.optBoolean("mine") ? "user" : "assistant")
                            .put("content", mm.optString("text")));
                    }
                }
            }
            boolean lastIsMsg = messages.length() > 1
                && msg.equals(messages.getJSONObject(messages.length() - 1).optString("content"));
            if (!lastIsMsg)
                messages.put(new JSONObject().put("role", "user").put("content", msg));
            return withAutoNote(callModel(messages));
        } catch (Exception e) {
            return "Error: " + e.getMessage();
        }
    }

    /** AI Horde anonymous text generation: async job + polling. */
    private String askAiHorde(JSONArray messages) {
        try {
            StringBuilder prompt = new StringBuilder();
            for (int i = 0; i < messages.length(); i++) {
                JSONObject m = messages.getJSONObject(i);
                String role = m.optString("role");
                prompt.append(role.equals("user") ? "User: "
                    : role.equals("assistant") ? "Assistant: " : "System: ")
                    .append(m.optString("content")).append("\n");
            }
            prompt.append("Assistant:");
            JSONObject body = new JSONObject();
            body.put("prompt", prompt.toString());
            body.put("params", new JSONObject()
                .put("max_length", 512).put("max_context_length", 4096));
            HttpURLConnection c = (HttpURLConnection) new URL(
                "https://aihorde.net/api/v2/generate/text/async").openConnection();
            c.setRequestMethod("POST");
            c.setRequestProperty("Content-Type", "application/json");
            c.setRequestProperty("apikey", "0000000000");
            c.setRequestProperty("Client-Agent", "Dragon:0.13:mido");
            c.setDoOutput(true);
            c.setConnectTimeout(30000);
            c.setReadTimeout(60000);
            try (OutputStream os = c.getOutputStream()) {
                os.write(body.toString().getBytes(StandardCharsets.UTF_8));
            }
            String resp = readAll(c);
            String id = new JSONObject(resp).optString("id", "");
            if (id.isEmpty()) return "AI Horde error: " + resp;
            for (int i = 0; i < 40; i++) {
                Thread.sleep(3000);
                HttpURLConnection s = (HttpURLConnection) new URL(
                    "https://aihorde.net/api/v2/generate/text/status/" + id).openConnection();
                s.setConnectTimeout(30000);
                s.setReadTimeout(60000);
                JSONObject st = new JSONObject(readAll(s));
                if (st.optBoolean("faulted")) return "AI Horde error: job faulted";
                if (st.optBoolean("done")) {
                    JSONArray gens = st.optJSONArray("generations");
                    if (gens != null && gens.length() > 0)
                        return gens.getJSONObject(0).optString("text", "").trim();
                    return "AI Horde error: empty generation";
                }
            }
            return "AI Horde error: timeout waiting in queue";
        } catch (Exception e) {
            return "AI Horde error: " + e.getMessage();
        }
    }

    private String readAll(HttpURLConnection c) throws Exception {
        BufferedReader br = new BufferedReader(new InputStreamReader(
            c.getResponseCode() < 400 ? c.getInputStream() : c.getErrorStream(),
            StandardCharsets.UTF_8));
        StringBuilder sb = new StringBuilder();
        String line;
        while ((line = br.readLine()) != null) sb.append(line);
        return sb.toString();
    }
}
