package com.martin.motokey;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** 开机后把配置再写一遍到 hook 可读位置（防止 /data/local/tmp 被清理）。 */
public class BootReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context ctx, Intent intent) {
        ConfigStore.write(ctx, ConfigStore.read(ctx));
    }
}
