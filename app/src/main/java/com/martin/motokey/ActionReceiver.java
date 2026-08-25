package com.martin.motokey;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.media.AudioManager;
import android.os.Bundle;
import android.hardware.camera2.CameraCharacteristics;
import android.hardware.camera2.CameraManager;

/**
 * 在 App 进程里执行 hook 层识别出的手势动作。
 * 动作格式：
 *   app:<packageName>          启动指定应用
 *   torch                      手电筒开关
 *   media:play|pause|next|prev 媒体控制
 *   screenshot (预留) / none   无操作
 */
public class ActionReceiver extends BroadcastReceiver {
    private static final String TAG = "MotoKeyMapper";

    @Override
    public void onReceive(Context ctx, Intent intent) {
        String gesture = intent.getStringExtra("gesture");
        String action = intent.getStringExtra("action");
        if (action == null || action.isEmpty() || "none".equals(action)) return;
        Android.log(TAG, "exec gesture=" + gesture + " action=" + action);
        try {
            if (action.startsWith("app:")) {
                launchApp(ctx, action.substring(4).trim());
            } else if ("torch".equals(action)) {
                toggleTorch(ctx);
            } else if (action.startsWith("media:")) {
                mediaKey(ctx, action.substring(6));
            }
        } catch (Throwable t) {
            Android.log(TAG, "action failed", t);
        }
    }

    private void launchApp(Context ctx, String pkg) {
        Intent i = ctx.getPackageManager().getLaunchIntentForPackage(pkg);
        if (i != null) {
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            ctx.startActivity(i);
        } else {
            Android.log(TAG, "no launch intent for " + pkg);
        }
    }

    private static volatile boolean torchOn = false;

    private void toggleTorch(Context ctx) {
        CameraManager cm = (CameraManager) ctx.getSystemService(Context.CAMERA_SERVICE);
        try {
            for (String id : cm.getCameraIdList()) {
                Boolean flash = cm.getCameraCharacteristics(id)
                        .get(CameraCharacteristics.FLASH_INFO_AVAILABLE);
                Integer facing = cm.getCameraCharacteristics(id)
                        .get(CameraCharacteristics.LENS_FACING);
                if (Boolean.TRUE.equals(flash)
                        && facing != null && facing == CameraCharacteristics.LENS_FACING_BACK) {
                    torchOn = !torchOn;
                    cm.setTorchMode(id, torchOn);
                    return;
                }
            }
        } catch (Throwable t) {
            Android.log(TAG, "torch failed", t);
        }
    }

    private void mediaKey(Context ctx, String cmd) {
        AudioManager am = (AudioManager) ctx.getSystemService(Context.AUDIO_SERVICE);
        KeyEventHelper.send(am, cmd);
    }

    private static class KeyEventHelper {
        static void send(AudioManager am, String cmd) {
            int code;
            switch (cmd) {
                case "play": code = 126; break;  // KEYCODE_MEDIA_PLAY
                case "pause": code = 127; break; // KEYCODE_MEDIA_PAUSE
                case "next": code = 87; break;   // KEYCODE_MEDIA_NEXT
                case "prev": code = 88; break;   // KEYCODE_MEDIA_PREVIOUS
                default: code = 85; break;       // PLAY_PAUSE
            }
            am.dispatchMediaKeyEvent(new android.view.KeyEvent(
                    android.view.KeyEvent.ACTION_DOWN, code));
            am.dispatchMediaKeyEvent(new android.view.KeyEvent(
                    android.view.KeyEvent.ACTION_UP, code));
        }
    }

    private static class Android {
        static void log(String tag, String msg) { android.util.Log.d(tag, msg); }
        static void log(String tag, String msg, Throwable t) { android.util.Log.d(tag, msg, t); }
    }
}
