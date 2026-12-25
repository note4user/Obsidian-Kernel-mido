package com.obsidian.control;

import android.content.Context;
import android.content.SharedPreferences;
import java.util.HashSet;
import java.util.Set;

public final class EngineBridge {

    public static final String SYS_DIR = "/sys/kernel/obsidian";
    public static final String GPU_DIR = "/sys/class/kgsl/kgsl-3d0/devfreq";
    public static final String IO_SCHED = "/sys/block/mmcblk0/queue/scheduler";

    private static final String PREFS = "obsidian_prefs";
    public static final String KEY_PROFILE = "profile";
    public static final String KEY_ENABLED = "enabled";
    public static final String KEY_SCREEN_OFF_CAP = "screen_off_cap";
    public static final String KEY_THERMAL_PRESET = "thermal_preset";
    public static final String KEY_GPU_GOV = "gpu_gov";
    public static final String KEY_GPU_MIN = "gpu_min";
    public static final String KEY_GPU_MAX = "gpu_max";
    public static final String KEY_IO_SCHED = "io_sched";
    public static final String KEY_VM_PRESET = "vm_preset";
    public static final String KEY_APPLY_BOOT = "apply_boot";
    public static final String KEY_AUTO_GAME = "auto_game";
    public static final String KEY_GAMES = "selected_games";
    public static final String KEY_THEME_MODE = "theme_mode";
    public static final String KEY_AMOLED = "amoled_mode";

    public static final class Status {
        public boolean rootOk;
        public boolean enginePresent;
        public String version = "-";
        public boolean enabled = true;
        public int profile = 1;
        public String profileName = "balanced";
        public boolean screenOn = true;
        public int tempMc = 0;
        public int thermalStage = 0;
        public int effMinKhz = 652800;
        public int effMaxKhz = 2016000;
        public int screenOffCapKhz = 1036800;
        public int gamePid = 0;
        public String zone = "battery";
        public long gpuCurHz = 0;
        public long gpuMinHz = 0;
        public long gpuMaxHz = 0;
        public String gpuGov = "-";
        public String ioSched = "-";
        public long memAvailMb = 0;
        public long memTotalMb = 0;
        public int realCpuMaxKhz = 0;
        public int realCpuCurKhz = 0;
        public int swappiness = 60;
        public boolean lowPower = false;
    }

    private EngineBridge() {}

    public static SharedPreferences prefs(Context ctx) {
        return ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    public static Set<String> getSelectedGames(Context ctx) {
        return new HashSet<>(prefs(ctx).getStringSet(KEY_GAMES, new HashSet<>()));
    }

    public static void setSelectedGames(Context ctx, Set<String> pkgs) {
        prefs(ctx).edit().putStringSet(KEY_GAMES, new HashSet<>(pkgs)).apply();
    }

    public static Status readStatus() {
        Status s = new Status();
        RootShell.Result r = RootShell.exec(
                "if [ -f " + SYS_DIR + "/status ]; then " +
                "  echo engine_present=1; cat " + SYS_DIR + "/status; " +
                "else echo engine_present=0; fi; " +
                "echo gpu_cur=$(cat /sys/class/kgsl/kgsl-3d0/gpuclk 2>/dev/null || cat " + GPU_DIR + "/cur_freq 2>/dev/null || echo 0); " +
                "echo gpu_min=$(cat " + GPU_DIR + "/min_freq 2>/dev/null || echo 0); " +
                "echo gpu_max=$(cat /sys/class/kgsl/kgsl-3d0/max_gpuclk 2>/dev/null || cat " + GPU_DIR + "/max_freq 2>/dev/null || echo 0); " +
                "echo gpu_gov=$(cat " + GPU_DIR + "/governor 2>/dev/null || echo -); " +
                "echo io_sched=$(cat " + IO_SCHED + " 2>/dev/null | sed -n 's/.*\\[\\([^]]*\\)\\].*/\\1/p'); " +
                "echo cpu_max=$(cat /sys/devices/system/cpu/cpu0/cpufreq/scaling_max_freq 2>/dev/null || echo 0); " +
                "echo cpu_cur=$(cat /sys/devices/system/cpu/cpu0/cpufreq/scaling_cur_freq 2>/dev/null || echo 0); " +
                "echo swappiness=$(cat /proc/sys/vm/swappiness 2>/dev/null || echo 60); " +
                "echo low_power=$(settings get global low_power 2>/dev/null || echo 0); " +
                "awk '/MemTotal:/{t=$2}/MemAvailable:/{a=$2}END{printf \"mem_avail_mb=%d\\nmem_total_mb=%d\\n\",a/1024,t/1024}' /proc/meminfo"
        );
        if (!r.ok()) {
            s.rootOk = false;
            return s;
        }
        s.rootOk = true;
        for (String line : r.stdout.split("\n")) {
            int eq = line.indexOf('=');
            if (eq <= 0) continue;
            String k = line.substring(0, eq).trim();
            String v = line.substring(eq + 1).trim();
            switch (k) {
                case "engine_present": s.enginePresent = "1".equals(v); break;
                case "version": s.version = v; break;
                case "enabled": s.enabled = "1".equals(v); break;
                case "profile": s.profile = parseInt(v, 1); break;
                case "profile_name": s.profileName = v; break;
                case "screen_on": s.screenOn = "1".equals(v); break;
                case "temp_mc": s.tempMc = parseInt(v, 0); break;
                case "thermal_stage": s.thermalStage = parseInt(v, 0); break;
                case "eff_min_khz": s.effMinKhz = parseInt(v, 652800); break;
                case "eff_max_khz": s.effMaxKhz = parseInt(v, 2016000); break;
                case "screen_off_cap_khz": s.screenOffCapKhz = parseInt(v, 1036800); break;
                case "game_pid": s.gamePid = parseInt(v, 0); break;
                case "zone": s.zone = v; break;
                case "gpu_cur": s.gpuCurHz = parseLong(v, 0); break;
                case "gpu_min": s.gpuMinHz = parseLong(v, 0); break;
                case "gpu_max": s.gpuMaxHz = parseLong(v, 0); break;
                case "gpu_gov": s.gpuGov = v; break;
                case "io_sched": if (!v.isEmpty()) s.ioSched = v; break;
                case "mem_avail_mb": s.memAvailMb = parseLong(v, 0); break;
                case "mem_total_mb": s.memTotalMb = parseLong(v, 0); break;
                case "cpu_max": s.realCpuMaxKhz = parseInt(v, 0); break;
                case "cpu_cur": s.realCpuCurKhz = parseInt(v, 0); break;
                case "swappiness": s.swappiness = parseInt(v, 60); break;
                case "low_power": s.lowPower = "1".equals(v); break;
            }
        }
        return s;
    }

    public static boolean setEngineEnabled(boolean on) {
        return RootShell.exec("echo " + (on ? "1" : "0") + " > " + SYS_DIR + "/enabled").ok();
    }

    public static boolean setProfile(int profile) {
        return RootShell.exec("echo " + profile + " > " + SYS_DIR + "/profile").ok();
    }

    public static boolean setScreenOffCapKhz(int khz) {
        return RootShell.exec("echo " + khz + " > " + SYS_DIR + "/screen_off_cap_khz").ok();
    }

    public static boolean setThermalThresholds(String thresholdsMc) {
        return RootShell.exec("echo '" + thresholdsMc + "' > " + SYS_DIR + "/thermal_thresholds_mc").ok();
    }

    public static boolean setGamePid(int pid) {
        return RootShell.exec("echo " + pid + " > " + SYS_DIR + "/game_pid").ok();
    }

    public static boolean setGpuConfig(String gov, long minHz, long maxHz) {
        StringBuilder sb = new StringBuilder();
        if (gov != null && !gov.isEmpty()) {
            sb.append("echo ").append(gov).append(" > ").append(GPU_DIR).append("/governor 2>/dev/null; ");
        }
        if (minHz > 0) {
            sb.append("echo ").append(minHz).append(" > ").append(GPU_DIR).append("/min_freq 2>/dev/null; ");
        }
        if (maxHz > 0) {
            sb.append("echo ").append(maxHz).append(" > ").append(GPU_DIR).append("/max_freq 2>/dev/null; ");
        }
        return RootShell.exec(sb.toString()).ok();
    }

    public static boolean setIoScheduler(String sched) {
        return RootShell.exec("echo " + sched + " > " + IO_SCHED).ok();
    }

    public static boolean applyVmPreset(int preset) {
        // 0=Battery, 1=Balanced, 2=Gaming
        int swap = 60, vfs = 100, dirty = 20, dirtyBg = 10;
        if (preset == 0) {
            swap = 80; vfs = 130; dirty = 25; dirtyBg = 10;
        } else if (preset == 2) {
            swap = 30; vfs = 60; dirty = 15; dirtyBg = 5;
        }
        return RootShell.exec(
                "echo " + swap + " > /proc/sys/vm/swappiness; " +
                "echo " + vfs + " > /proc/sys/vm/vfs_cache_pressure; " +
                "echo " + dirty + " > /proc/sys/vm/dirty_ratio; " +
                "echo " + dirtyBg + " > /proc/sys/vm/dirty_background_ratio"
        ).ok();
    }

    public static RootShell.Result oneShotRamPrep(String keepPkg) {
        String skipKeep = (keepPkg != null && !keepPkg.isEmpty())
                ? " | grep -v '" + keepPkg + "'"
                : "";
        String cmd =
                "am kill-all 2>/dev/null; " +
                "for tid in $(dumpsys activity recents 2>/dev/null | grep 'Recent #' | " +
                "grep -v 'type=home' | grep -v 'com.obsidian.control'" + skipKeep + " | " +
                "sed -n 's/.*#\\([0-9][0-9]*\\).*/\\1/p'); do " +
                "  cmd activity stack remove \"$tid\" 2>/dev/null || true; " +
                "done; " +
                "sync; " +
                "echo 3 > /proc/sys/vm/drop_caches; " +
                "echo 1 > /proc/sys/vm/compact_memory 2>/dev/null || true";
        if (keepPkg != null && !keepPkg.isEmpty()) {
            cmd += "; pid=$(pidof " + keepPkg + " 2>/dev/null | awk '{print $1}'); " +
                   "if [ -n \"$pid\" ]; then echo $pid > " + SYS_DIR + "/game_pid; fi";
        }
        return RootShell.exec(cmd);
    }

    public static void applySavedSettings(Context ctx) {
        SharedPreferences p = prefs(ctx);
        setEngineEnabled(p.getBoolean(KEY_ENABLED, true));
        setProfile(p.getInt(KEY_PROFILE, 1));
        setScreenOffCapKhz(p.getInt(KEY_SCREEN_OFF_CAP, 1036800));
        setThermalThresholds(p.getString(KEY_THERMAL_PRESET, "42000 45000 48000"));
        setGpuConfig(
                p.getString(KEY_GPU_GOV, "msm-adreno-tz"),
                p.getLong(KEY_GPU_MIN, 216000000L),
                p.getLong(KEY_GPU_MAX, 725000000L));
        setIoScheduler(p.getString(KEY_IO_SCHED, "mq-deadline"));
        applyVmPreset(p.getInt(KEY_VM_PRESET, 1));
    }

    private static int parseInt(String s, int def) {
        try { return Integer.parseInt(s); } catch (Exception e) { return def; }
    }

    private static long parseLong(String s, long def) {
        try { return Long.parseLong(s); } catch (Exception e) { return def; }
    }
}
