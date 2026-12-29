package com.mido.dragon;

import android.accessibilityservice.AccessibilityService;
import android.accessibilityservice.GestureDescription;
import android.graphics.Bitmap;
import android.graphics.Path;
import android.graphics.Rect;
import android.os.Bundle;
import android.util.Base64;
import android.view.Display;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;
import java.io.ByteArrayOutputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

public class DragonAccessibilityService extends AccessibilityService {
    public static DragonAccessibilityService instance;

    @Override public void onServiceConnected() { instance = this; }
    @Override public void onAccessibilityEvent(AccessibilityEvent event) {}
    @Override public void onInterrupt() {}
    @Override public boolean onUnbind(android.content.Intent intent) { instance = null; return super.onUnbind(intent); }

    public String readScreen() {
        AccessibilityNodeInfo root = getRootInActiveWindow();
        if (root == null) return "(no window)";
        List<String> out = new ArrayList<>();
        collect(root, out);
        return out.isEmpty() ? "(empty screen)" : String.join("\n", out);
    }

    private void collect(AccessibilityNodeInfo node, List<String> out) {
        if (node == null) return;
        CharSequence t = node.getText();
        CharSequence d = node.getContentDescription();
        String s = t != null ? t.toString() : (d != null ? d.toString() : "");
        if (!s.trim().isEmpty()) out.add((node.isClickable() ? "[tap] " : "") + s.trim());
        for (int i = 0; i < node.getChildCount(); i++) collect(node.getChild(i), out);
    }

    public boolean tapText(String target) {
        AccessibilityNodeInfo root = getRootInActiveWindow();
        if (root == null) return false;
        List<AccessibilityNodeInfo> found = root.findAccessibilityNodeInfosByText(target);
        for (AccessibilityNodeInfo n : found) {
            AccessibilityNodeInfo cur = n;
            while (cur != null && !cur.isClickable()) cur = cur.getParent();
            if (cur != null && cur.performAction(AccessibilityNodeInfo.ACTION_CLICK)) return true;
            Rect r = new Rect();
            n.getBoundsInScreen(r);
            if (r.width() > 0 && tapAt(r.centerX(), r.centerY())) return true;
        }
        return false;
    }

    public boolean tapAt(int x, int y) {
        Path p = new Path();
        p.moveTo(x, y);
        GestureDescription g = new GestureDescription.Builder()
            .addStroke(new GestureDescription.StrokeDescription(p, 0, 60)).build();
        return dispatchGesture(g, null, null);
    }

    public boolean global(String action) {
        switch (action) {
            case "back": return performGlobalAction(GLOBAL_ACTION_BACK);
            case "home": return performGlobalAction(GLOBAL_ACTION_HOME);
            case "recents": return performGlobalAction(GLOBAL_ACTION_RECENTS);
            case "notifications": return performGlobalAction(GLOBAL_ACTION_NOTIFICATIONS);
            case "quick_settings": return performGlobalAction(GLOBAL_ACTION_QUICK_SETTINGS);
            case "lock": return performGlobalAction(GLOBAL_ACTION_LOCK_SCREEN);
            default: return false;
        }
    }

    public boolean swipe(int x1, int y1, int x2, int y2, int durationMs) {
        Path p = new Path();
        p.moveTo(x1, y1);
        p.lineTo(x2, y2);
        GestureDescription g = new GestureDescription.Builder()
            .addStroke(new GestureDescription.StrokeDescription(p, 0, Math.max(50, durationMs))).build();
        return dispatchGesture(g, null, null);
    }

    /** Set text on the focused editable node, else the first editable node. */
    public boolean setText(String text) {
        AccessibilityNodeInfo root = getRootInActiveWindow();
        if (root == null) return false;
        AccessibilityNodeInfo target = root.findFocus(AccessibilityNodeInfo.FOCUS_INPUT);
        if (target == null || !target.isEditable()) target = firstEditable(root);
        if (target == null) return false;
        Bundle args = new Bundle();
        args.putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, text);
        return target.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args);
    }

    public boolean paste() {
        AccessibilityNodeInfo root = getRootInActiveWindow();
        if (root == null) return false;
        AccessibilityNodeInfo target = root.findFocus(AccessibilityNodeInfo.FOCUS_INPUT);
        if (target == null) target = root;
        return target.performAction(AccessibilityNodeInfo.ACTION_PASTE);
    }

    private AccessibilityNodeInfo firstEditable(AccessibilityNodeInfo node) {
        if (node == null) return null;
        if (node.isEditable()) return node;
        for (int i = 0; i < node.getChildCount(); i++) {
            AccessibilityNodeInfo r = firstEditable(node.getChild(i));
            if (r != null) return r;
        }
        return null;
    }

    /** PNG screenshot as base64, or null. API 30+ accessibility screenshot. */
    public String screenshotPngBase64() {
        final String[] result = {null};
        final CountDownLatch latch = new CountDownLatch(1);
        takeScreenshot(Display.DEFAULT_DISPLAY, Runnable::run, new TakeScreenshotCallback() {
            @Override public void onSuccess(ScreenshotResult r) {
                try {
                    Bitmap bmp = Bitmap.wrapHardwareBuffer(r.getHardwareBuffer(), r.getColorSpace());
                    if (bmp != null) {
                        Bitmap copy = bmp.copy(Bitmap.Config.ARGB_8888, false);
                        ByteArrayOutputStream out = new ByteArrayOutputStream();
                        copy.compress(Bitmap.CompressFormat.PNG, 100, out);
                        result[0] = Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP);
                    }
                } catch (Exception ignored) {
                } finally { latch.countDown(); }
            }
            @Override public void onFailure(int errorCode) { latch.countDown(); }
        });
        try { latch.await(10, TimeUnit.SECONDS); } catch (Exception ignored) {}
        return result[0];
    }
}
