# Obsidian Kernel & Control (`mido`)

**Obsidian Kernel**, **Material 3 Obsidian Control** app, and downloadable root modules for **Xiaomi Redmi Note 4 (`mido`)**.

## Downloads (`Releases → v1.0`)
- **`obsidian-v1-mido.zip`** — Flashable AnyKernel3 zip (Linux 4.19.325, KernelSU `32733`, Obsidian Engine v1.0, Adreno 506 `kgsl-3d0` devfreq OPP table, `1.8 / 2.0 / 2.2 GHz` profiles).
- **`ObsidianControl.apk`** — Material 3 Compose control app (root bridge, live telemetry, profiles, GPU/I/O/VM tuning, per-game auto booster, module `.zip` installer).
- **`modules/obsidian-always60.zip`** & **`modules/obsidian-extreme-battery.zip`** — Downloadable modules to install inside **Obsidian Control → Modules → Install Module (.zip)**.

## Obsidian Engine (`/sys/kernel/obsidian/`)
- Starts **dormant (`enabled=0`)** on boot with zero timers, locks, or drain until woken by **Obsidian Control**.
- Profiles:
  - `0` — **Battery:** `652.8 – 1804.8 MHz`
  - `1` — **Balanced:** `652.8 – 2016.0 MHz`
  - `2` — **Perf / Gaming:** `1036.8 – 2208.0 MHz`
  - `3` — **Cool / Thermal Guard:** `652.8 – 1401.6 MHz`
- Automatic `fb_notifier` screen-off CPU cap + staged thermal guard (polling pauses while screen is off).

## Downloadable Modules
1. **`obsidian-always60.zip`** — Compatible: *Minecraft (`com.mojang.minecraftpe`), SuperTuxKart (`org.supertuxkart.stk`)*. Improves FPS (does not lock a full 60) via Perf 2.2 GHz, GPU pinned `725 MHz`, `schedutil`, `mq-deadline`, and background RAM cleanup. Restores everything on exit or toggle off.
2. **`obsidian-extreme-battery.zip`** — Active only while Android **Battery Saver** is ON. Caps CPU to `1.69 GHz`, GPU max to `650 MHz` (`powersave`), Memory/VM to `Battery (80)`, and enables faster Doze deep sleep. Restores defaults when Battery Saver turns OFF.
