# Recommendation artwork on Fire OS 6

Tested on Fire TV Stick 4K first generation (`mantis` / `AFTMM`), NS6711 / 5908N, Android 7.1.2.

## Symptoms

Netflix, Android TV Prime Video and the launcher's Jellyfin connection can all publish recommendations while the home rows stay empty. A diagnostic snapshot on the tested device contained 48 recommendation notifications, but none contained a legacy large bitmap or modern large Icon. Dropping cards without those images made the rows appear empty.

## Cause

The installed Fire OS system framework contains `AbstractFireTvRecommendationNotificationFilterCallback` and `FireTvRecommendationNotificationFilterCallback`. Their recommendation-listener allowlist includes `com.amazon.device.sale.service`.

When that consumer is registered, the callback filters live delivery to eligible listeners. After delivery, `lighthenPayloadInternal` clears `largeIcon`, the private `mLargeIcon` field, RemoteViews and image extras including `android.largeIcon`, `android.largeIcon.big` and `android.picture`. A later snapshot therefore cannot recover these images, even when requested as `TRIM_FULL` or one notification at a time.

A factory reset can re-enable the Amazon consumer and removes previously granted notification access and launcher caches. Previously cached or fully delivered cards do not prove that a new cold-start snapshot will contain artwork.

## Setup

Authorize ADB, then run:

```sh
adb shell pm grant org.modernleanback.launcher android.permission.WRITE_SECURE_SETTINGS
adb shell pm disable-user --user 0 com.amazon.device.sale.service
```

Reboot the stick once. The Amazon listener shares the persistent `com.amazon.device.services` system process; on the tested build, disabling its package or attempting a force-stop did not remove the already-registered listener until reboot.

Open Netflix and the Android TV Prime app to let them publish fresh recommendations. Jellyfin refreshes automatically after the launcher resumes. Artwork stripped from existing notifications cannot be restored by restarting the launcher alone.

The Mantis Home & Debloat default **debloat** list includes this service. A HOME-only setup needs the separate disable command above. `restore-debloat` restores the state recorded for that operation.

To restore the service's factory enabled state manually:

```sh
adb shell pm default-state --user 0 com.amazon.device.sale.service
```

## Verification

After disabling the consumer and rebooting, its system listener was absent, the launcher received cards from all three sources, and the device screenshot showed Jellyfin Continue watching artwork/progress and For you artwork again.

For state-only diagnostics without account names, server URLs or tokens:

```sh
adb shell dumpsys activity service org.modernleanback.launcher/com.amazon.tv.leanbacklauncher.recommendations.RecommendationsService
```

The launcher also keeps otherwise valid snapshot cards when artwork is absent and supports bitmap, modern Icon and image-extra representations. These fallbacks do not bypass the Fire OS filter.
