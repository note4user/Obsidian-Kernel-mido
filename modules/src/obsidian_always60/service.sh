#!/system/bin/sh
# Obsidian Always 60 (Minecraft) - reversible runtime watcher
MODDIR=${0%/*}
PKG_LIST="com.mojang.minecraftpe org.supertuxkart.stk"
OBS="/sys/kernel/obsidian"
GPU="/sys/class/kgsl/kgsl-3d0/devfreq"
IO_SCHED="/sys/block/mmcblk0/queue/scheduler"
AOSP_IME="com.android.inputmethod.latin/.LatinIME"
GBOARD_PKG="com.google.android.inputmethod.latin"
GMAIL_PKG="com.google.android.gm"

ACTIVE=0
SAVED_PROF=1
SAVED_GOV="ondemand"
SAVED_GMIN="216000000"
SAVED_GMAX="725000000"
SAVED_IO="bfq"
SAVED_IME=""

restore_all() {
  [ -f "$OBS/profile" ] && echo "$SAVED_PROF" > "$OBS/profile"
  [ -f "$OBS/game_pid" ] && echo 0 > "$OBS/game_pid"
  [ -f "$GPU/min_freq" ] && echo "$SAVED_GMIN" > "$GPU/min_freq"
  [ -f "$GPU/max_freq" ] && echo "$SAVED_GMAX" > "$GPU/max_freq"
  [ -f "$IO_SCHED" ] && echo "$SAVED_IO" > "$IO_SCHED" 2>/dev/null
  for c in /sys/devices/system/cpu/cpu*/cpufreq/scaling_governor; do
    [ -f "$c" ] && echo "$SAVED_GOV" > "$c" 2>/dev/null
  done
  echo 60 > /proc/sys/vm/swappiness
  echo 100 > /proc/sys/vm/vfs_cache_pressure
  echo 20 > /proc/sys/vm/dirty_ratio
  echo 10 > /proc/sys/vm/dirty_background_ratio
  if [ -n "$SAVED_IME" ]; then
    ime set "$SAVED_IME" >/dev/null 2>&1
    SAVED_IME=""
  fi
  ACTIVE=0
}

while [ "$(getprop sys.boot_completed)" != "1" ]; do
  sleep 2
done

while true; do
  if [ -f "$MODDIR/disable" ]; then
    [ "$ACTIVE" = "1" ] && restore_all
    sleep 5
    continue
  fi

  SCR=$(cat "$OBS/status" 2>/dev/null | sed -n 's/^screen_on=//p')
  if [ "$SCR" = "0" ]; then
    sleep 4
    continue
  fi

  TOP=$(dumpsys activity activities 2>/dev/null | grep -E 'topResumedActivity|mResumedActivity' | head -n 1)
  MATCH_PKG=""
  for p in $PKG_LIST; do
    case "$TOP" in
      *"$p"*) MATCH_PKG="$p"; break ;;
    esac
  done
  if [ -n "$MATCH_PKG" ]; then
    if [ "$ACTIVE" = "0" ]; then
        SAVED_PROF=$(cat "$OBS/status" 2>/dev/null | sed -n 's/^profile=//p')
        [ -z "$SAVED_PROF" ] && SAVED_PROF=1
        SAVED_GOV=$(cat /sys/devices/system/cpu/cpu0/cpufreq/scaling_governor 2>/dev/null)
        [ -z "$SAVED_GOV" ] && SAVED_GOV="ondemand"
        SAVED_GMIN=$(cat "$GPU/min_freq" 2>/dev/null)
        [ -z "$SAVED_GMIN" ] && SAVED_GMIN="216000000"
        SAVED_GMAX=$(cat "$GPU/max_freq" 2>/dev/null)
        [ -z "$SAVED_GMAX" ] && SAVED_GMAX="725000000"
        SAVED_IO=$(cat "$IO_SCHED" 2>/dev/null | sed -n 's/.*\[\([^]]*\)\].*/\1/p')
        [ -z "$SAVED_IO" ] && SAVED_IO="bfq"
        SAVED_IME=$(settings get secure default_input_method 2>/dev/null)

        setprop debug.hwui.renderer opengl
        [ -f "$OBS/profile" ] && echo 2 > "$OBS/profile"
        PID=$(pidof "$MATCH_PKG" 2>/dev/null | awk '{print $1}')
        [ -n "$PID" ] && [ -f "$OBS/game_pid" ] && echo "$PID" > "$OBS/game_pid"
        [ -f "$GPU/min_freq" ] && echo 725000000 > "$GPU/min_freq"
        [ -f "$GPU/max_freq" ] && echo 725000000 > "$GPU/max_freq"
        [ -f "$IO_SCHED" ] && echo mq-deadline > "$IO_SCHED" 2>/dev/null
        for c in /sys/devices/system/cpu/cpu*/cpufreq/scaling_governor; do
          [ -f "$c" ] && echo schedutil > "$c" 2>/dev/null
        done
        echo 30 > /proc/sys/vm/swappiness
        echo 60 > /proc/sys/vm/vfs_cache_pressure
        echo 15 > /proc/sys/vm/dirty_ratio
        echo 5 > /proc/sys/vm/dirty_background_ratio

        # Safe background RAM freeing: stop Gmail, switch Gboard -> AOSP IME, kill cached user apps (leave GMS & system alone)
        am kill-all >/dev/null 2>&1
        am force-stop "$GMAIL_PKG" >/dev/null 2>&1
        if [ "$SAVED_IME" != "$AOSP_IME" ]; then
          ime enable "$AOSP_IME" >/dev/null 2>&1
          ime set "$AOSP_IME" >/dev/null 2>&1
        fi
        am force-stop "$GBOARD_PKG" >/dev/null 2>&1
        ACTIVE=1
    fi
  else
    [ "$ACTIVE" = "1" ] && restore_all
  fi
  sleep 3
done
EOF
