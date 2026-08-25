package com.martin.motokey;

import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.KeyEvent;

import java.io.File;
import java.util.HashMap;
import java.util.Map;

import de.robv.android.xposed.IXposedHookLoadPackage;
import de.robv.android.xposed.XC_MethodHook;
import de.robv.android.xposed.XSharedPreferences;
import de.robv.android.xposed.XposedBridge;
import de.robv.android.xposed.XposedHelpers;
import de.robv.android.xposed.callbacks.XC_LoadPackage;

/**
 * Hook system_server 拦截左侧键（KEY_SEARCH/KEYCODE_ASSIST）。
 * 诊断模式：挂 interceptKeyBeforeQueueing + interceptKeyBeforeDispatching 全部重载，
 * 并记录所有非触摸按键事件，用于确认事件真实路径。
 */
public class XposedHook implements IXposedHookLoadPackage {

    private static final String TAG = "MotoKeyMapper";
    private static final String ACTION_KEY_EVENT = "com.martin.motokey.KEY_EVENT";
    private static final boolean DEBUG_ALL_KEYS = false; // 正式版关闭逐键诊断

    private static final long LONG_PRESS_MS = 550;
    private static final long DOUBLE_TAP_MS = 320;

    private boolean down = false;
    private long downAt = 0;
    private long lastUpAt = 0;
    private int tapCount = 0;
    private boolean longFired = false;
    private boolean handledThisPress = false;

    private volatile Map<String, String> config = new HashMap<>();
    private long configLoadedAt = 0;
    private static boolean configLogged = false;

    private Handler handler;
    private final Object lock = new Object();
    private Runnable pendingShort;
    private Object pwmObj;

    @Override
    public void handleLoadPackage(XC_LoadPackage.LoadPackageParam lpp) {
        if (!"android".equals(lpp.packageName)) return;
        XposedBridge.log(TAG + ": loaded in system (android) v1.4-diag");

        ClassLoader cl = lpp.classLoader;
        Class<?> pwm;
        try {
            pwm = XposedHelpers.findClass("com.android.server.policy.PhoneWindowManager", cl);
        } catch (Throwable t) {
            XposedBridge.log(TAG + ": PhoneWindowManager not found");
            XposedBridge.log(t);
            return;
        }

        int hooked = 0;

        // 挂 interceptKeyBeforeQueueing 的所有重载
        for (java.lang.reflect.Method m : pwm.getDeclaredMethods()) {
            final String name = m.getName();
            if (!"interceptKeyBeforeQueueing".equals(name)
                    && !"interceptKeyBeforeDispatching".equals(name)) continue;
            Class<?>[] ps = m.getParameterTypes();
            int ki = -1;
            for (int i = 0; i < ps.length; i++)
                if (ps[i] == KeyEvent.class) { ki = i; break; }
            if (ki < 0) continue;
            final int keyIdx = ki;
            final boolean isQueueing = name.equals("interceptKeyBeforeQueueing");
            try {
                XposedBridge.hookMethod(m, new XC_MethodHook() {
                    @Override
                    protected void beforeHookedMethod(MethodHookParam param) {
                        KeyEvent ev = (KeyEvent) param.args[keyIdx];
                        if (ev == null) return;
                        if (DEBUG_ALL_KEYS && ev.getRepeatCount() == 0
                                && ev.getAction() == KeyEvent.ACTION_DOWN
                                && ev.getKeyCode() != KeyEvent.KEYCODE_UNKNOWN) {
                            XposedBridge.log(TAG + ": [diag] " + (isQueueing ? "QUEUE" : "DISP")
                                    + " keycode=" + ev.getKeyCode()
                                    + " device=" + ev.getDeviceId());
                        }
                        if (!isTargetKey(ev.getKeyCode())) return;
                        if (!onKey(ev)) {
                            // 吞掉事件：queueing 返回 0，dispatching 返回 -1（表示已消费）
                            param.setResult(isQueueing ? 0 : -1L);
                        }
                    }
                });
                hooked++;
                XposedBridge.log(TAG + ": hooked " + name + " (" + ps.length + " params)");
            } catch (Throwable t) {
                XposedBridge.log(TAG + ": hook " + name + " failed: " + t);
            }
        }
        XposedBridge.log(TAG + ": total " + hooked + " methods hooked");

        // 记录 PWM 实例以便取 Context
        try {
            Class<?> sys = XposedHelpers.findClass(
                    "com.android.server.wm.WindowManagerService", cl);
            XposedHelpers.findAndHookMethod("com.android.server.policy.PhoneWindowManager",
                    cl, "systemReady", new XC_MethodHook() {
                        @Override
                        protected void afterHookedMethod(MethodHookParam param) {
                            pwmObj = param.thisObject;
                            XposedBridge.log(TAG + ": systemReady, pwm captured");
                        }
                    });
        } catch (Throwable t) {
            XposedBridge.log(TAG + ": systemReady hook failed: " + t);
        }
    }

    private static boolean isTargetKey(int keyCode) {
        return keyCode == KeyEvent.KEYCODE_SEARCH || keyCode == KeyEvent.KEYCODE_ASSIST;
    }

    /** @return true 表示放行原系统处理 */
    private boolean onKey(KeyEvent ev) {
        ensureConfig();
        if (config.isEmpty()) {
            if (!configLogged) {
                XposedBridge.log(TAG + ": target key seen but NO CONFIG, passing through");
                configLogged = true;
            }
            return true;
        }
        final int action = ev.getAction();
        final boolean repeat = ev.getRepeatCount() > 0;

        switch (action) {
            case KeyEvent.ACTION_DOWN:
                if (repeat) {
                    // 某些设备会发 repeat；有 repeat 就按 repeat 触发长按
                    if (!longFired && SystemClock.uptimeMillis() - downAt >= LONG_PRESS_MS) {
                        longFired = true;
                        fire("long");
                    }
                    return false;
                }
                down = true;
                downAt = SystemClock.uptimeMillis();
                longFired = false;
                handledThisPress = false;
                if (tapCount == 1 && downAt - lastUpAt <= DOUBLE_TAP_MS) {
                    tapCount = 0;
                    handledThisPress = true;
                    cancelPendingShort();
                    fire("double");
                }
                return false;

            case KeyEvent.ACTION_UP:
            {
                if (!down) return false;
                down = false;
                lastUpAt = SystemClock.uptimeMillis();
                if (longFired || handledThisPress) return false;
                // 无 repeat 的设备：抬起时按时长判定长按
                if (lastUpAt - downAt >= LONG_PRESS_MS) {
                    tapCount = 0;
                    cancelPendingShort();
                    fire("long");
                    return false;
                }
                // 短按：延迟等待双击
                tapCount = 1;
                schedulePendingShort();
                return false;
            }

            default:
                return false;
        }
    }

    private void schedulePendingShort() {
        synchronized (lock) {
            if (handler == null) handler = new Handler(Looper.getMainLooper());
            if (pendingShort != null) handler.removeCallbacks(pendingShort);
            pendingShort = () -> {
                synchronized (lock) {
                    if (tapCount == 1) { tapCount = 0; fire("short"); }
                    pendingShort = null;
                }
            };
            handler.postDelayed(pendingShort, DOUBLE_TAP_MS);
        }
    }

    private void cancelPendingShort() {
        synchronized (lock) {
            if (pendingShort != null && handler != null) handler.removeCallbacks(pendingShort);
            pendingShort = null;
        }
    }

    private void fire(String gesture) {
        String act = config.get(gesture);
        XposedBridge.log(TAG + ": gesture=" + gesture + " -> action=" + act);
        if (act == null || act.isEmpty()) return;
        try {
            Context ctx = context();
            if (ctx == null) {
                XposedBridge.log(TAG + ": no context, cannot act");
                return;
            }
            if (act.startsWith("app:")) {
                // 启动应用由 system_server 直接执行（系统 UID 不受后台启动限制）
                String pkg = act.substring(4).trim();
                Intent i = ctx.getPackageManager().getLaunchIntentForPackage(pkg);
                if (i == null) {
                    XposedBridge.log(TAG + ": no launch intent for " + pkg);
                    return;
                }
                i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                ctx.startActivity(i);
                XposedBridge.log(TAG + ": app launched from system: " + pkg);
            } else {
                // 手电筒/媒体控制仍走 App 广播
                Intent it = new Intent(ACTION_KEY_EVENT)
                        .setClassName("com.martin.motokey", "com.martin.motokey.ActionReceiver")
                        .putExtra("gesture", gesture)
                        .putExtra("action", act)
                        .addFlags(Intent.FLAG_RECEIVER_FOREGROUND);
                ctx.sendBroadcast(it);
                XposedBridge.log(TAG + ": broadcast sent");
            }
        } catch (Throwable t) {
            XposedBridge.log(TAG + ": fire failed: " + t);
        }
    }

    private Context context() {
        // 首选：PWM.getContext()
        if (pwmObj != null) {
            try {
                return (Context) XposedHelpers.callMethod(pwmObj, "getContext");
            } catch (Throwable ignored) {}
        }
        // 兜底：取 system_server 已存在的 ActivityThread 实例（不能新建，Binder 线程无 Looper）
        try {
            Object at = XposedHelpers.callStaticMethod(
                    XposedHelpers.findClass("android.app.ActivityThread", null),
                    "currentActivityThread");
            if (at == null) {
                XposedBridge.log(TAG + ": currentActivityThread returned null");
                return null;
            }
            return (Context) XposedHelpers.callMethod(at, "getSystemContext");
        } catch (Throwable t) {
            XposedBridge.log(TAG + ": getSystemContext failed: " + t);
            return null;
        }
    }

    /** 读取配置：XSharedPreferences（LSPosed 官方通道）→ 文件兜底，每 10s 刷新 */
    private void ensureConfig() {
        long now = SystemClock.uptimeMillis();
        if (now - configLoadedAt < 10_000) return;
        configLoadedAt = now;
        Map<String, String> m = new HashMap<>();

        // 首选：XSharedPreferences（LSPosed 自动授权跨进程读取）
        try {
            XSharedPreferences xsp = new XSharedPreferences("com.martin.motokey", "config");
            xsp.makeWorldReadable(); // 老版本 API，失败无妨
            xsp.reload();
            String json = xsp.getString("json", null);
            XposedBridge.log(TAG + ": XSharedPreferences json=" + json);
            if (json != null) parseJson(json, m);
        } catch (Throwable t) {
            XposedBridge.log(TAG + ": XSharedPreferences failed: " + t);
        }

        // 兜底 2：ContentProvider Binder 调用（最可靠，不受文件权限限制）
        if (m.isEmpty()) {
            try {
                Context ctx = context();
                if (ctx != null) {
                    Bundle r = ctx.getContentResolver().call(
                            Uri.parse("content://com.martin.motokey.config"),
                            "getConfig", null, null);
                    String json = r == null ? null : r.getString("json");
                    XposedBridge.log(TAG + ": provider json=" + json);
                    if (json != null) parseJson(json, m);
                } else {
                    XposedBridge.log(TAG + ": provider skipped, no context yet");
                }
            } catch (Throwable t) {
                XposedBridge.log(TAG + ": provider failed: " + t);
            }
        }

        // 兜底 3：外部存储文件
        if (m.isEmpty()) {
            try {
                File f = new File("/sdcard/Android/data/com.martin.motokey/files/config.json");
                if (f.canRead()) {
                    XposedBridge.log(TAG + ": reading config from " + f.getPath());
                    StringBuilder sb = new StringBuilder();
                    try (java.io.FileInputStream fis = new java.io.FileInputStream(f)) {
                        byte[] buf = new byte[4096];
                        int n;
                        while ((n = fis.read(buf)) > 0) sb.append(new String(buf, 0, n));
                    }
                    parseJson(sb.toString(), m);
                } else {
                    XposedBridge.log(TAG + ": sdcard config not readable");
                }
            } catch (Throwable t) {
                XposedBridge.log(TAG + ": file fallback failed: " + t);
            }
        }

        config = m;
        XposedBridge.log(TAG + ": config loaded = " + m);
    }

    private static void parseJson(String s, Map<String, String> out) {
        java.util.regex.Matcher mm = java.util.regex.Pattern
                .compile("\"(short|long|double)\"\\s*:\\s*\"([^\"]*)\"")
                .matcher(s);
        while (mm.find()) out.put(mm.group(1), mm.group(2));
    }
}
