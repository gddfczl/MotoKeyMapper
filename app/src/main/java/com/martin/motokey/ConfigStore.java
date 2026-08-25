package com.martin.motokey;

import android.content.Context;

import java.io.File;
import java.io.FileOutputStream;

/** 配置持久化：SharedPreferences（LSPosed XSharedPreferences 读取）+ 外部目录兜底。 */
public final class ConfigStore {

    public static void write(Context ctx, String json) {
        // 1. SharedPreferences —— LSPosed 的 XSharedPreferences 通道（首选）
        try {
            ctx.getSharedPreferences("config", Context.MODE_PRIVATE)
                    .edit().putString("json", json).commit();
        } catch (Exception ignored) {}
        // 2. 外部目录兜底（诊断用）
        try {
            File ext = new File(ctx.getExternalFilesDir(null), "config.json");
            try (FileOutputStream fos = new FileOutputStream(ext)) {
                fos.write(json.getBytes());
            }
        } catch (Exception ignored) {}
    }

    public static String read(Context ctx) {
        try {
            return ctx.getSharedPreferences("config", Context.MODE_PRIVATE)
                    .getString("json", "{\"short\":\"\",\"long\":\"\",\"double\":\"\"}");
        } catch (Exception e) {
            return "{\"short\":\"\",\"long\":\"\",\"double\":\"\"}";
        }
    }
}
