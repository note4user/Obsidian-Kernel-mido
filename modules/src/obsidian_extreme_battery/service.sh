#!/system/bin/sh
# Obsidian Extreme Battery Saver - reversible runtime watcher
MODDIR=${0%/*}
OBS="/sys/kernel/obsidian"
GPU="/sys/class/kgsl/kgsl-3d0/devfreq"
GPU_MAX_CLK="/sys/class/kgsl/kgsl-3d0/max_gpuclk"
CPU_CAP=1689600
GPU_CAP=650000000

ACTIVE=0
SAVED_PROF=1
SAVED_CPU_MAX=2016000
SAVED_GMAX=725000000
SAVED_GGOV="msm-adreno-tz"
SAVED_DOZE=""

restore_all() {
  [ -f "$OBS/profile" ] && echo "$SAVED_PROF" > "$OBS/profile"
  for f in /sys/devices/system/cpu/cpu*/cpufreq/scaling_max_freq; do
    [ -f "$f" ] && echo "$SAVED_CPU_MAX" > "$f" 2>/dev/null
  done
  [ -f "$GPU/max_freq" ] && echo "$SAVED_GMAX" > "$GPU/max_freq" 2>/dev/null
  [ -f "$GPU_MAX_CLK" ] && echo "$SAVED_GMAX" > "$GPU_MAX_CLK" 2>/dev/null
  [ -f "$GPU/governor" ] && echo "$SAVED_GGOV" > "$GPU/governor" 2>/dev/null
  echo 60 > /proc/sys/vm/swappiness
  echo 100 > /proc/sys/vm/vfs_cache_pressure
  echo 20 > /proc/sys/vm/dirty_ratio
  echo 10 > /proc/sys/vm/dirty_background_ratio
  if [ -n "$SAVED_DOZE" ] && [ "$SAVED_DOZE" != "null" ]; then
    settings put global device_idle_constants "$SAVED_DOZE" >/dev/null 2>&1
  else
    settings delete global device_idle_constants >/dev/null 2>&1
  fi
  ACTIVE=0
}

while [ "$(getprop sys.boot_completed)" != "1" ]; do
  sleep 2
done

while true; do
  if [ -f "$MODDIR/disable" ]; then
    [ "$ACTIVE" = "1" ] && restore_all
    sleep 6
    continue
  fi

  LOW_POWER=$(settings get global low_power 2>/dev/null)
  if [ "$LOW_POWER" = "1" ]; then
    if [ "$ACTIVE" = "0" ]; then
      SAVED_PROF=$(cat "$OBS/status" 2>/dev/null | sed -n 's/^profile=//p')
      [ -z "$SAVED_PROF" ] && SAVED_PROF=1
      SAVED_CPU_MAX=$(cat /sys/devices/system/cpu/cpu0/cpufreq/scaling_max_freq 2>/dev/null)
      [ -z "$SAVED_CPU_MAX" ] && SAVED_CPU_MAX=2016000
      SAVED_GMAX=$(cat "$GPU/max_freq" 2>/dev/null)
      [ -z "$SAVED_GMAX" ] && SAVED_GMAX=725000000
      SAVED_GGOV=$(cat "$GPU/governor" 2>/dev/null)
      [ -z "$SAVED_GGOV" ] && SAVED_GGOV="msm-adreno-tz"
      SAVED_DOZE=$(settings get global device_idle_constants 2>/dev/null)

      [ -f "$OBS/profile" ] && echo 0 > "$OBS/profile"
      for f in /sys/devices/system/cpu/cpu*/cpufreq/scaling_max_freq; do
        [ -f "$f" ] && echo "$CPU_CAP" > "$f" 2>/dev/null
      done
      [ -f "$GPU/max_freq" ] && echo "$GPU_CAP" > "$GPU/max_freq" 2>/dev/null
      [ -f "$GPU_MAX_CLK" ] && echo "$GPU_CAP" > "$GPU_MAX_CLK" 2>/dev/null
      [ -f "$GPU/governor" ] && echo powersave > "$GPU/governor" 2>/dev/null
      echo 80 > /proc/sys/vm/swappiness
      echo 130 > /proc/sys/vm/vfs_cache_pressure
      echo 25 > /proc/sys/vm/dirty_ratio
      echo 10 > /proc/sys/vm/dirty_background_ratio
      settings put global device_idle_constants "inactive_to=30000,sensing_to=0,locating_to=0,location_accuracy=20.0,motion_inactive_to=0,idle_after_inactive_to=0,light_after_inactive_to=30000" >/dev/null 2>&1
      ACTIVE=1
    fi
  else
    [ "$ACTIVE" = "1" ] && restore_all
  fi
  sleep 6
done
