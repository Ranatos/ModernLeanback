# Modern Leanback

A simple TV launcher with a **Google TV-inspired look**, customizable rows and built-in Jellyfin integration, developed for **Fire OS 6 / Android 7.1**.

Based on [tsynik/LeanbackLauncher](https://github.com/tsynik/LeanbackLauncher/tree/kotlinx), with redesigned navigation, artwork and recommendations.

[Download](https://github.com/Ranatos/ModernLeanback/releases) · [Issues](https://github.com/Ranatos/ModernLeanback/issues) · [Build and release guide](docs/RELEASING.md)

![Home screen with Continue watching, For you and circular app icons](docs/screenshots/home.png)

## Features

- **Modern home screen:** Google TV-inspired styling, Home and Apps tabs, a compact top bar, rounded artwork and animated transitions.
- **Customizable layout:** reorder rows, configure Continue watching and For you separately, and choose circular icons, rounded banners or the original app tile style.
- **Jellyfin:** direct server connection using Quick Connect; Continue watching with progress and episode information; recently added items and movie suggestions; artwork backgrounds and links to the selected item in Jellyfin for Android TV.
- **Recommendations and Continue watching on Android 7:** Netflix recommendations and recognized Continue watching cards use the TV app's recommendation notifications. Prime Video (TV version from Aurora Store) supplies suggestions for For you.
- **Now playing:** track information and artwork from Android's media session. This has only been tested with Spotify.
- **Weather without an API key:** Open-Meteo, configured by town or postal code plus country, with temperature and an icon in the top bar.
- **App grid and shortcuts:** an app grid, context menus and per-app visibility controls, including individually selected system/non-TV apps; optional Wi-Fi signal/Bluetooth shortcuts.
- **Typography:** bundled Google Sans and Google Sans Flex Light.

## Content sources

Jellyfin connects directly to your server and is configured independently of the Jellyfin TV app. Connect both to the same server and user; selecting a card opens the corresponding movie or episode.

Netflix and Prime Video supply their own notification recommendations. Availability and metadata depend on the installed app version; Modern Leanback does not fetch their private viewing history. Netflix Continue watching recognition currently supports German and English labels. The Prime Video setup shown here uses the **Aurora Store APK**, not the preinstalled Fire TV app.

![Selected Jellyfin movie with its backdrop, progress and remaining time](docs/screenshots/jellyfin-backdrop.png)

## Settings

The **pencil** opens launcher settings; the **gear** opens device settings. Configure row order and sources, Jellyfin, tile shapes, connection shortcuts and weather there. **App visibility** controls the home rows individually: checked apps are visible there. The Apps tab always lists all enabled, launchable apps, including system/non-TV apps. Home app categories default to one row. Weather uses a place name or postal code plus country, rather than a full street address.

![Rounded app banners, optional connection shortcuts and reordered rows](docs/screenshots/custom-layout.png)

## Compatibility

**Only tested on:** Amazon Fire TV Stick 4K, first generation (`mantis` / `AFTMM`), Fire OS 6 / Android 7.1.2.

The APK requires Android 5.1 / API 22 or newer and uses the same modern interface on all devices. Other Android TV devices are untested; available settings and content sources depend on the device and installed apps.

## Installation

Download the APK from [Releases](https://github.com/Ranatos/ModernLeanback/releases). For the device-specific Fire OS setup and Home-button replacement, see the [Mantis Home & Debloat](https://github.com/Ranatos/mantis-home-debloat), based on [Delitants/firetv-mantis-standalone](https://github.com/Delitants/firetv-mantis-standalone). Follow that project's exact model/firmware requirements; installing the launcher APK alone does not replace Amazon Home.

For notification recommendations on Fire OS, grant notification access in device settings, or enable the launcher's automatic listener setup through ADB:

```sh
adb shell pm grant org.modernleanback.launcher android.permission.WRITE_SECURE_SETTINGS
adb shell pm disable-user --user 0 com.amazon.device.sale.service
```

On Fire OS 6, Amazon's `com.amazon.device.sale.service` receives recommendation artwork through a system allowlist; Fire OS then removes those images from stored notifications and filters live delivery to other launchers. Disable that service as shown above and reboot the stick once. Open Netflix and the Android TV Prime app again so they can publish fresh cards; Jellyfin refreshes automatically. A launcher restart cannot recover artwork already stripped from old notifications. Ordinary app launching does not require this setup. See [Fire OS recommendation troubleshooting](docs/FIRE-OS-RECOMMENDATIONS.md) for the cause, verification and reversal.

## Build

Use JDK 17 and Android SDK Platform 35 / Build Tools 35.0.0:

```sh
./gradlew :app:assembleDebug
python3 scripts/collect-apk.py debug
```

The Gradle wrapper is included. Configure `ANDROID_HOME` or an untracked `local.properties`. APKs are collected in `dist/`. See [RELEASING.md](docs/RELEASING.md) for GitHub Actions and release signing.

## Credits

Thanks to [tsynik/LeanbackLauncher](https://github.com/tsynik/LeanbackLauncher) and its earlier contributors, AndroidX Leanback, Jellyfin, Open-Meteo and the other dependencies used here. The separate Fire TV setup scripts build on [Neolo's Mantis guide](https://xdaforums.com/t/root-guide-mantis-aftmm-ns6711-temporary-root-wolf-launcher-reversible-debloat.4802548/) and [Delitants/firetv-mantis-standalone](https://github.com/Delitants/firetv-mantis-standalone).

Font and Material Symbols licenses are included in [`app/src/main/assets/third_party`](app/src/main/assets/third_party). Inherited source notices remain in place; no new blanket license is asserted for upstream code. App logos, streaming artwork and trademarks belong to their respective owners.
