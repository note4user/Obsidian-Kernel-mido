package com.obsidian.control;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;

public class BootReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context context, Intent intent) {
        if (!Intent.ACTION_BOOT_COMPLETED.equals(intent.getAction())) return;
        SharedPreferences p = EngineBridge.prefs(context);
        if (p.getBoolean(EngineBridge.KEY_APPLY_BOOT, false)) {
            new Thread(() -> {
                if (RootShell.hasRoot()) {
                    EngineBridge.applySavedSettings(context);
                }
            }).start();
        }
        if (p.getBoolean(EngineBridge.KEY_AUTO_GAME, false)) {
            context.startForegroundService(new Intent(context, GameWatcherService.class));
        }
    }
}
