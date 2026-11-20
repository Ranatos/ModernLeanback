# Modern Leanback

A simple TV launcher with a modern look, customizable rows and built-in Jellyfin integration. Developed on **Fire OS 6 / Android 7.1**, Modern Leanback brings a unified home screen to older TV hardware.

It is a fork of [tsynik/LeanbackLauncher](https://github.com/tsynik/LeanbackLauncher/tree/kotlinx), based on the `kotlinx` branch at [`77fd883`](https://github.com/tsynik/LeanbackLauncher/commit/77fd883ba285fce1157f06376da620faa7ddcf5b). The familiar Leanback foundation is retained, with redesigned navigation, artwork, recommendations and settings.

[Download releases](https://github.com/Ranatos/ModernLeanback/releases) · [Report an issue](https://github.com/Ranatos/ModernLeanback/issues) · [Build and release guide](docs/RELEASING.md)

![Home screen with Continue watching, For you and circular app icons](docs/screenshots/home.png)

## What's different?

- **Modern home screen:** Home and Apps tabs, compact top bar, rounded artwork and smooth focus/tab transitions.
- **Customizable layout:** reorder the home rows; enable Continue watching and For you separately; choose their sources; use circular icons, rounded banners or the original app tile style.
- **Jellyfin integration:** connect directly to your server using Quick Connect. Resume movies and episodes, see playback progress and episode details, and open the corresponding item in Jellyfin for Android TV.
- **Jellyfin discovery:** optionally show recently added items and server-provided movie suggestions in For you.
- **Recommendations on Android 7:** combine the notifications published by supported apps with the launcher's own Jellyfin cards. No Google TV services are required for these integrations.
- **Now playing:** show the current or most recent supported media session, including the metadata and artwork the app makes available.
- **Weather without an API key:** Open-Meteo, configured by town or postal code plus country. The top bar shows temperature and a weather icon.
- **Artwork backgrounds:** supported cards can display their backdrop; app tiles restore the selected default background.
- **App management:** a separate grid of installed, launchable user apps, asynchronous loading and long-press context menus.
- **Optional connection shortcuts:** Wi-Fi signal strength and Bluetooth status in the top bar.
- **Bundled open fonts:** Google Sans and a static Google Sans Flex Light instance, compatible with older Android versions. No Product Sans font files are shipped.

## Jellyfin and streaming recommendations

The integrations use different sources. Modern Leanback does not access private streaming-service APIs or extract viewing history from those services.

| Source | What appears | How it works |
| --- | --- | --- |
| Jellyfin | Continue watching, progress, artwork, episode information; optional recently added and movie suggestions | Direct connection to your Jellyfin server. The Android TV app opens the selected movie/episode details. |
| Netflix | Recommendations and recognized Continue watching cards | Recommendation notifications supplied by the installed Netflix TV app. |
| Prime Video | Suggestions in For you | Recommendation notifications supplied by the installed Prime Video app. The separate Prime Continue watching source is currently hidden because a reliable resume feed was not available on the tested setup. |
| Other media apps | Now playing metadata/artwork where available | Android media sessions; availability depends on the app. |

Notification cards can contain promotional suggestions. Their contents, covers, links and availability are controlled by the source app. Netflix/Prime classification currently recognizes German and English labels; other languages or app updates may need adjustments. A launcher cannot reconstruct an episode title or viewing progress that the source does not provide.

Jellyfin is independently configured in Modern Leanback. Its server connection does not reuse the Jellyfin TV app's login automatically. Both apps should be connected to the same server and user for item links to work as expected. Opening a card opens the item; it does not guarantee immediate autoplay.

![Selected Jellyfin movie with title, remaining time, progress and a backdrop](docs/screenshots/jellyfin-backdrop.png)

## Make it your own

Use the **pencil** in the top bar to open launcher settings. The **gear** opens device settings.

- Reorder the rows by selecting a row in the order settings and moving it with the remote.
- Configure Continue watching and For you independently, including their app sources.
- Use the Jellyfin gear to manage the server connection and discovery sources.
- Change app tile shape and recommendation card corners.
- Turn Wi-Fi/Bluetooth shortcuts on or off.
- Configure weather using a place name or postal code and a country. Postal codes are not globally unique; a street address is not required or supported as a full address lookup.

![Alternative home layout with rounded app banners, connection shortcuts and reordered rows](docs/screenshots/custom-layout.png)

Screenshots are from the Fire TV test device and show the German UI. Available content and artwork depend on the connected apps and Jellyfin library.

## Compatibility

**Tested device:** Amazon Fire TV Stick 4K, first generation (`mantis` / `AFTMM`), running Fire OS 6 / Android 7.1.2.

The APK declares Android 5.1 / API 22 as its minimum; the main integration work targets Android 7. The modern home navigation is currently enabled on Amazon devices. Compatibility and the modern layout on other Android TV hardware are experimental and should not be assumed from the minimum SDK alone. On newer Android versions, recommendation behavior may differ.

Google Play services and a weather API key are not required for the features described above. Jellyfin requires a reachable Jellyfin server and the Jellyfin Android TV app for opening library items.

## Installation

Download a signed release APK from [Releases](https://github.com/Ranatos/ModernLeanback/releases), then sideload it using your preferred installer or ADB:

```sh
adb connect FIRE_TV_IP:5555
adb install -r ModernLeanback-VERSION-release.apk
adb shell am start -n org.modernleanback.launcher/com.amazon.tv.leanbacklauncher.MainActivity
```

Replace the IP and APK filename with your own values. The application ID is `org.modernleanback.launcher`; the internal activity name retains its upstream namespace.

Installing the APK does **not** remove Amazon Home, change firmware or grant root. Android TV devices that offer a default Home chooser can select Modern Leanback there. Fire OS may require a separate, model/firmware-specific setup to replace the stock Home behavior. This repository contains the launcher, not a general-purpose Fire TV root/debloat installer. Do not use Mantis root instructions on another model or firmware build.

For Mantis devices that remain in the boot animation after replacing Home, [mantis-bootfix](https://github.com/srbh-Testing/mantis-bootfix) is a separate helper. It has its own installation/permission requirements and does not replace the launcher itself.

### Recommendation access on Fire OS 6

Enable notification access for Modern Leanback in the device's settings, if that screen is available. This is needed for notification recommendations and media-session integration, not for ordinary app launching.

On Fire OS, the notification-access screen may be unavailable. Granting this optional permission over ADB lets the launcher register its own notification listener while preserving other listeners:

```sh
adb shell pm grant org.modernleanback.launcher android.permission.WRITE_SECURE_SETTINGS
```

Restart Modern Leanback afterwards. `WRITE_SECURE_SETTINGS` is a powerful system-setting permission; it is not needed just to display and open app tiles. Storage access is used by optional features such as local wallpaper selection. There is no automatic overlay or location prompt at startup; weather uses the place you enter.

### Updates and test builds

Updates require the **same application ID and signing key** and an increasing `versionCode`. A public release cannot update an installed development APK signed with a different debug key. Back up any configuration you need before moving from a debug installation to a release build. Uninstalling an app removes its private data.

Actions debug artifacts are for testing. They are signed with a CI debug key, which can change between runs, and are not a stable public update channel. Public versions should come from the signed Releases workflow.

## Build from source

Requirements: JDK 17, Android SDK Platform 35, Build Tools 35.0.0 and Python 3 for packaging. Gradle 8.11.1 is provided by the wrapper.

```sh
git clone --branch modern https://github.com/Ranatos/ModernLeanback.git
cd ModernLeanback
# Install these packages with sdkmanager, or use Android Studio's SDK Manager:
sdkmanager 'platforms;android-35' 'build-tools;35.0.0'
./gradlew :app:assembleDebug
python3 scripts/collect-apk.py debug
```

Set `ANDROID_HOME` to your SDK directory, or configure `sdk.dir` in a local, untracked `local.properties`. Collected APKs and SHA-256 files are written to `dist/`.

GitHub Actions builds debug APKs on pushes and pull requests to `modern`, and can also be run manually. Version tags trigger the signed release workflow. See [RELEASING.md](docs/RELEASING.md) for the one-time signing setup and release steps.

## Contributing and reporting issues

Include the device model, Fire OS/Android version, Modern Leanback version and the source app/version involved. For recommendation issues, describe whether Jellyfin data, notification cards or Now playing is affected. Screenshots and relevant log excerpts help; remove server tokens and private data before sharing them.

## Credits and notices

Thanks to [tsynik/LeanbackLauncher](https://github.com/tsynik/LeanbackLauncher) and its earlier contributors for the launcher foundation, and to the maintainers of AndroidX Leanback, Jellyfin, Open-Meteo and the other dependencies used here.

The bundled Google Sans / Google Sans Flex fonts use the SIL Open Font License. Material Symbols use the Apache License 2.0. Their notices and the derived Light font's provenance are included in [`app/src/main/assets/third_party`](app/src/main/assets/third_party).

This fork retains inherited source notices. No new blanket license is asserted for code inherited from upstream. Streaming artwork, app logos and trademarks belong to their respective owners. Modern Leanback is an independent project, not an official Google, Amazon, Netflix or Jellyfin product.
