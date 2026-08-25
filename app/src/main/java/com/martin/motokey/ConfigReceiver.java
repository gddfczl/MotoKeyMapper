package com.martin.motokey;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** App 收到 SYNC_CONFIG 时把配置写到 hook 层可读的位置。 */
public class ConfigReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context ctx, Intent intent) {
        String json = intent.getStringExtra("json");
        if (json != null) ConfigStore.write(ctx, json);
    }
}
