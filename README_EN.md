# IslandStretch v3.5

IslandStretch is an LSPosed module for Xiaomi HyperOS 4 (Android 17) that restyles the
Super Island (超级岛): its size, corner radius, spacing, font and color. It can also show a
screen recording island while recording.

The interface of the app is available in Chinese and English.

## Features

- **Super Island size**: minimum width of the large island, small island width, island height,
  island corner radius, icon corner radius, expanded card corner radius, and the spacing offset
  between islands.
- **Dynamic Island preset**: one tap sets the large island to 126dp and the height to 37dp.
- **Island font**: use any system font (MiSans and fonts for many languages) or import your own
  `.ttf` / `.otf`. Switching the font does not need a restart.
- **Island color**: follow the system, pick a custom color, or use the wallpaper's main color.
- **Screen recording island**: while recording, the Super Island shows the recording status and
  a timer.
- **Liquid glass UI**: the app's own cards and tab bar use a liquid glass material.
- **App language**: Chinese or English, switchable from the title bar.
- **Text size**: the app's own text can be scaled from 85% to 140%.

Changes to the island take effect within about 2 seconds, or immediately after restarting
System UI.

## What's new

### 3.5

- Language switch (中文 / English) next to the version badge at the top of every tab. The
  choice is remembered.
- Every screen is translated: Home, Island, Font, Color, About, the disclaimer, the permission
  check and all messages.

### 3.4

- Liquid glass parameters now match the reference implementation
  ([Kyant0/AndroidLiquidGlass](https://github.com/Kyant0/AndroidLiquidGlass) `LiquidButton`):
  refraction height 2–40dp (default 12), refraction strength 0–48dp (default 24), dispersion
  0–100% (default 0), depth effect (on by default) and "apply to app UI" (on by default).
- Island font: "reset to system default" now really restores the system font.
- The screen recording island now writes the reason to the LSPosed log when it cannot read its
  setting, instead of failing silently.
- The About page reads the version from the installed package.
- Tapping the tip QR code saves it to the gallery.

### 3.3

- The liquid glass material was added to the settings UI.

For the changelog of 3.2 and earlier, see the
[Chinese README](README.md).

## How it works

The size of the Super Island on HyperOS 4 is defined by a few dimension resources in
`miui.systemui.plugin`. Inside the `com.android.systemui` process the module hooks
`Resources.getDimension`, `getDimensionPixelSize` and `getDimensionPixelOffset`, and returns a
custom value only for these resource names:

```
small_island_width
big_island_min_width
big_island_min_width_pad
island_height
island_height_pad
island_radius
island_icon_radius
island_space (offset)
```

The island color is applied by overriding the related color resources and the background of the
island drawables. The island font is applied to the text views inside the Super Island.

The screen recording island hooks `NotificationManager.notify` in
`com.miui.screenrecorder` and attaches Xiaomi's focus notification parameters to the ongoing
recording notification, so the Super Island shows it through the system's own path. Recording
itself is not changed.

Safety design:

- The master switch is off by default. When it is off, nothing is overridden.
- Every hook callback has its own try/catch. If a resource is missing, it is skipped silently.
- Settings are read on a background thread; the UI thread only reads a snapshot.
- Settings are passed through a `ContentProvider`.

The liquid glass material only applies to the app's own settings screen. It is drawn inside the
app and is not injected into System UI.

## Compatibility

- Requires HyperOS 4 / Android 17, root and LSPosed.
- LSPosed scope: **System UI**, **System UI plugin** and **Screen Recorder**.
- Do not enable other Super Island modules (HyperChanger, HyperIsland, HyperModifier…) at the
  same time. They override the same resources.

## First launch

1. Read and accept the disclaimer.
2. The permission check shows whether the module is loaded and whether root is available.
3. Tap "Next" to open the settings.

## Install / upgrade

1. Install `islandstretch-v3.5.apk`.
2. In the LSPosed manager, enable IslandStretch and select **System UI**, **System UI plugin**
   and **Screen Recorder** in its scope.
3. Restart System UI (the button on the Home tab), or reboot the phone.

## Build

`build.sh` builds the module on-device with a Termux toolchain (aapt2, OpenJDK 17, d8,
apksigner). Paths inside the script point to the toolchain location used by the author; adjust
them to your own.

```sh
sh build.sh
```

The output is `islandstretch.apk`.

The APK is signed with `debug.jks`, which is not published. A build you make yourself gets a
different signature, so it cannot be installed over the official APK.

## License and third-party code

- This project is released under the **GNU General Public License v3.0** (GPL-3.0). See
  [LICENSE](LICENSE).
- The liquid glass shader in `LiquidGlassView.java` and `SegmentedNavBar.java` is ported from
  [Kyant0/AndroidLiquidGlass](https://github.com/Kyant0/AndroidLiquidGlass) (Apache License 2.0).
- `stubs/de/robv/android/xposed` contains compile-only stubs of the Xposed API. They are not
  packaged into the APK.

## Language

[中文](README.md) · [English](README_EN.md)
