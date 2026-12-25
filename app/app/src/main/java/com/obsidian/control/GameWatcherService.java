package com.obsidian.control;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.Service;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.PowerManager;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class GameWatcherService extends Service {

    public static final String EXTRA_BOOST_PKG = "boost_pkg";
    private static final String CHANNEL_ID = "obsidian_watcher";
    private static final int NOTIF_ID = 1001;
    private static final long POLL_MS = 3000L;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private boolean running = false;
    private boolean inGameMode = false;
    private boolean oneshotBoost = false;
    private long boostGraceUntilMs = 0L;
    private String activeGamePkg = "";

    private final Runnable pollTask = new Runnable() {
        @Override
        public void run() {
            if (!running) return;
            executor.execute(() -> checkForegroundApp());
            handler.postDelayed(this, POLL_MS);
        }
    };

    @Override
    public void onCreate() {
        super.onCreate();
        NotificationChannel ch = new NotificationChannel(
                CHANNEL_ID, "Obsidian Game Watcher", NotificationManager.IMPORTANCE_LOW);
        NotificationManager nm = getSystemService(NotificationManager.class);
        if (nm != null) nm.createNotificationChannel(ch);

        Notification notif = new Notification.Builder(this, CHANNEL_ID)
                .setContentTitle("Obsidian Auto-Game Profile")
                .setContentText("Watching selected games")
                .setSmallIcon(R.drawable.ic_obsidian)
                .setOngoing(true)
                .build();
        startForeground(NOTIF_ID, notif);
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent != null && intent.hasExtra(EXTRA_BOOST_PKG)) {
            String pkg = intent.getStringExtra(EXTRA_BOOST_PKG);
            if (pkg != null && !pkg.isEmpty()) {
                inGameMode = true;
                activeGamePkg = pkg;
                oneshotBoost = !EngineBridge.prefs(this).getBoolean(EngineBridge.KEY_AUTO_GAME, false);
                boostGraceUntilMs = System.currentTimeMillis() + 5000L;
            }
        } else {
            oneshotBoost = false;
        }
        if (!running) {
            running = true;
            handler.postDelayed(pollTask, POLL_MS);
        }
        return START_STICKY;
    }

    @Override
    public void onDestroy() {
        running = false;
        handler.removeCallbacks(pollTask);
        if (inGameMode) {
            executor.execute(this::exitGameMode);
        }
        executor.shutdown();
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    private void checkForegroundApp() {
        PowerManager pm = getSystemService(PowerManager.class);
        if (pm != null && !pm.isInteractive()) {
            return;
        }
        Set<String> games = EngineBridge.getSelectedGames(this);
        if (games.isEmpty()) {
            if (inGameMode) exitGameMode();
            return;
        }

        RootShell.Result r = RootShell.exec(
                "dumpsys activity activities 2>/dev/null | " +
                "grep -E 'topResumedActivity|mResumedActivity' | head -n 1"
        );
        if (!r.ok()) return;

        String pkg = extractPackage(r.stdout);
        if (pkg.isEmpty()) return;

        boolean isSelected = games.contains(pkg) || (inGameMode && pkg.equals(activeGamePkg));
        if (isSelected && (!inGameMode || !pkg.equals(activeGamePkg))) {
            enterGameMode(pkg);
        } else if (!isSelected && inGameMode && System.currentTimeMillis() >= boostGraceUntilMs) {
            exitGameMode();
            if (oneshotBoost && !EngineBridge.prefs(this).getBoolean(EngineBridge.KEY_AUTO_GAME, false)) {
                stopSelf();
            }
        }
    }

    private void enterGameMode(String pkg) {
        inGameMode = true;
        activeGamePkg = pkg;
        EngineBridge.setProfile(2);
        EngineBridge.setGpuConfig("msm-adreno-tz", 320000000L, 725000000L);
        EngineBridge.applyVmPreset(2);
        RootShell.Result pidRes = RootShell.exec("pidof " + pkg + " 2>/dev/null | awk '{print $1}'");
        if (pidRes.ok()) {
            try {
                int pid = Integer.parseInt(pidRes.stdout.trim());
                if (pid > 0) EngineBridge.setGamePid(pid);
            } catch (Exception ignored) {}
        }
    }

    private void exitGameMode() {
        inGameMode = false;
        activeGamePkg = "";
        SharedPreferences p = EngineBridge.prefs(this);
        EngineBridge.setGamePid(0);
        EngineBridge.setProfile(p.getInt(EngineBridge.KEY_PROFILE, 1));
        EngineBridge.setGpuConfig(
                p.getString(EngineBridge.KEY_GPU_GOV, "msm-adreno-tz"),
                p.getLong(EngineBridge.KEY_GPU_MIN, 216000000L),
                p.getLong(EngineBridge.KEY_GPU_MAX, 725000000L));
        EngineBridge.applyVmPreset(p.getInt(EngineBridge.KEY_VM_PRESET, 1));
    }

    private static String extractPackage(String line) {
        int slash = line.indexOf('/');
        if (slash <= 0) return "";
        int start = line.lastIndexOf(' ', slash);
        if (start < 0) start = 0;
        else start++;
        String pkg = line.substring(start, slash).trim();
        int colon = pkg.indexOf(':');
        if (colon >= 0) pkg = pkg.substring(colon + 1);
        return pkg;
    }
}
