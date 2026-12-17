# The head unit: platform, App Lab, window, sleep, notifications

The 7X head unit runs Android 12 (Snapdragon SA8295, ECARX/Zeekr OS). Third-party apps are installed through App Lab, which runs them inside a container. Labels: `measured` (on the 7X), `community`, `unverified`. Everything "measured" was on a Singapore car.

## Platform

| ID | Reading | Hex id | Read with | Values / encoding | Update behaviour | Label | Source | Notes |
|---|---|---|---|---|---|---|---|---|
| HU-01 | Firmware string | n/a | `ro.build.display.id` | `zeekr_dhu_sa8295_ovs-userdebug 12 SQ3A.220705.003.A1 eng.buildf.20260710.162126 test-keys` (build of 10 Jul 2026) | Fixed | measured | our capture 17 Oct 2026, app 0.1.0; dts88 reports the same string without the build date | |
| HU-02 | Platform and ABI | n/a | `ro.board.platform` | `msmnile`; Android 12 (API 32); arm64-v8a | Fixed | measured | our capture 17 Oct 2026 | Same as the community. |
| HU-03 | Model the app sees | n/a | `android.os.Build` | "Google Pixel 3a" ("sargo"), set by the App Lab container (VLite: `com.vlite.sdk`, host package `com.puneetlj.box`) | Fixed | measured | our capture 17 Oct 2026 | Same as the community. Our own container check failed to find `com.vlite.sdk` (the check looked in the wrong place); the model spoof proves the container. |
| HU-04 | GPU | n/a | OpenGL ES | Adreno 690; EGL image external supported; recordable; max texture 16384 | Fixed | measured | our capture 17 Oct 2026 | CONFLICT with the Thundercomm SA8295P dev-kit page (https://www.thundercomm.com/product/sa8295p-automotive-development-platform/, as read on 17 Oct 2026, community), which says Adreno 665. The cited page names "Adreno 665 VPU" (the video unit), so the conflict may be a naming mix-up; both sides are kept and it is not resolved. |
| HU-05 | Memory | n/a | `ActivityManager` | 21 GB total, 11 GB free at the time | Varies | measured | our capture 17 Oct 2026 | Community: about 9 GB free. |
| HU-06 | Thermal | n/a | `PowerManager` | Status 0; 10 s headroom 0.43 | n/a | measured | our capture 17 Oct 2026 | It was not known beforehand whether the thermal service returns real values or dummy ones; on our car it returned a real-looking headroom. |
| HU-07 | Network | n/a | `ConnectivityManager` | Internet route through ethernet `vlan11` (validated), `wlan2` up, while parked | n/a | measured | our capture 17 Oct 2026 | No traffic was sent in that run; whether apps can open sockets was left open. |
| HU-08 | `android.car` | n/a | `android.car.Car` | Classes present. Powertrain and speed permissions are refused (`SecurityException`: `CAR_POWERTRAIN` is evaluated against the container package). The property service lists 0 properties | n/a | measured | our captures 17 Oct, 2 Nov 2026 | Community dts88 says the same. Vendor properties need `android.car.permission.CAR_VENDOR_EXTENSION` (Geely Cityray notes), which may explain the empty list (inference). `com.zeekr.coreservice` refuses with "vehicle service not available to this app" (community). |
| HU-09 | ECARX library | n/a | n/a | `/system/framework/ecarx.adaptapi.impl.jar` with 1,269 classes; implementation classes `com.zeekrlife.adaptapi.car.impl.*` | Fixed | measured | our capture 18 Oct 2026 | The library is shared across ECARX cars (Geely, Lynk & Co, Zeekr, Proton), so a name in it is not proof the 7X has the feature. |

## Sleep and power

| ID | Reading | Hex id | Read with | Values / encoding | Update behaviour | Label | Source | Notes |
|---|---|---|---|---|---|---|---|---|
| HU-10 | Sleep pattern | n/a | uptime vs elapsed realtime | Over 26.5 h since boot: asleep 21.3 h, awake 5.25 h | n/a | measured | our capture 17 Oct 2026 | Community dts88, over 26 h: 20.8 h asleep, 5.2 h awake. Deep sleeps of 18.8 and 52.5 min with the process surviving; self-wake about every 7542 s for roughly 2 minutes. |
| HU-11 | Wake behaviour | n/a | n/a | `SCREEN_ON` is missed after deep sleep; measure sleep as `elapsedRealtime - uptimeMillis`. USB writes fail 0.7 to 1.0 s before screen-off and a process is killed 3 to 5 s after | n/a | community | dts88/zeekr-shortcut-car | |
| HU-12 | Keeping the unit awake | n/a | n/a | A wake lock drained the 12 V battery in dts88 (removed in its 1.25.0). Only Sentry keeps the unit awake | n/a | community | dts88 | Do not use wake locks. |
| HU-13 | Timers during sleep | n/a | n/a | Not known whether timers keep counting | n/a | unverified | no capture | |

## App Lab and the container

| ID | Reading | Hex id | Read with | Values / encoding | Update behaviour | Label | Source | Notes |
|---|---|---|---|---|---|---|---|---|
| HU-20 | Install quirk | n/a | n/a | After installing, tap Back, not Open | n/a | community | dts88, wysie, jlunnn/CarPiano | Our install behaved the same (17 Oct 2026). |
| HU-21 | App Lab survival | n/a | n/a | App Lab disappeared after a head-unit restart, wiping sideloaded apps (about 4 times) in dts88 reports; not seen while Sentry stayed on | n/a | community | dts88/zeekr-shortcut-car issue 12 and its 2.10.3 notes (8 to 16 Oct 2026), https://github.com/dts88/zeekr-shortcut-car, as read on 17 Oct 2026 | Cause unknown. Whether our probe survives a restart has not been tested. Treat every OTA as a possible reset. |
| HU-22 | Background service while the app is hidden | n/a | foreground service | A foreground service kept polling while the app was hidden behind other screens: 87 polls hidden in one run, including 61 over about 146 s. The container did not stop it | n/a | measured | our capture 2 Nov 2026, app 0.5.0 | CORRECTS an earlier guess (18 Oct): the steps that ended "app left" were stopped by our own code when its screen paused, not by App Lab hiding the app while driving. |
| HU-23 | Foreground services and jobs | n/a | n/a | Foreground services and WorkManager jobs are proxied through the container's `StubService` | n/a | community | dts88 platform notes | |
| HU-24 | System apps | n/a | `PackageManager` | 0 system apps visible, 11 user apps, even with the all-packages permission | n/a | measured | our capture 2 Nov 2026 | |
| HU-25 | Boot broadcast | n/a | n/a | Some App Lab containers do not deliver `BOOT_COMPLETED` | n/a | community | jlunnn/CarPiano (MIT) | |
| HU-26 | Overlay windows | n/a | `TYPE_APPLICATION_OVERLAY` | Overlay windows on the main screen and on the HUD work for apps granted "draw over other apps" | n/a | measured | our app, 12 Nov to 17 Nov 2026 | Community dts88 uses the same permission and window type; its owner reports seeing overlays while driving (inference that App Lab lets the permission be granted). Opening the permission screen without a `package:` URI is what dts88 does. |
| HU-27 | GPS | n/a | `LocationManager` | GPS fixes work inside App Lab on the Australian 7X (120 fixes, 3 Oct 2026) | n/a | community | Dantenothing/openavm-recorder | Not recorded as a finding on our car; our app uses GPS fixes for its own purposes. |
| HU-28 | Container filtering of the Settings provider | n/a | `Settings.Global/System/Secure` | Reads pass through (363 keys read) | n/a | measured | our captures 14 Nov 2026 | |

## Window and screen

| ID | Reading | Hex id | Read with | Values / encoding | Update behaviour | Label | Source | Notes |
|---|---|---|---|---|---|---|---|---|
| HU-30 | App window size | n/a | window metrics | 1600 x 849 dp (bars: top 67 dp, bottom 85 dp, left 0, right 0); font scale 1.00; main display 2133 x 1333 dp (3200 x 2000 px at 240 dpi) | n/a | measured | owner's photos of our About screen, 12 and 13 Nov 2026, apps 0.12.1 and 0.12.7 | Check layouts at 1600 x 849 dp, not the full display. |
| HU-31 | Window scaling | n/a | n/a | Possible 1.33x scaling of a 2400 x 1274 px app window onto the 3200 x 2000 display | n/a | unverified | an untested inference, 13 Nov 2026 | Needs an About-screen reading before and after a theme switch. |
| HU-32 | Resized window with moved position (Android 12) | n/a | `WindowManager.updateViewLayout` | Changing position and size together makes SurfaceFlinger move the old buffer to the new position 1 to 2 frames before the resized buffer commits, producing a visible jump; keeping a floating window at its collapsed size during a drag removes it | n/a | unverified | our app development, notes of 15 Dec 2026 | No capture backs this. A recorded owner video of a drag on 12 Nov 2026 shows a dropped frame mid-drag (measured by eye). |
| HU-33 | Clamped overlay window | n/a | `updateViewLayout` | When a floating window sits against a screen edge, `updateViewLayout` does not call `onDraw`; call `invalidate()` explicitly when the anchor offset changes | n/a | unverified | our app development, notes of 15 Dec 2026 | |
| HU-34 | TextToSpeech visibility | n/a | `AndroidManifest.xml` | With `targetSdkVersion` 35, `TextToSpeech` needs `<intent><action android:name="android.intent.action.TTS_SERVICE"/></intent>` inside `<queries>` | n/a | unverified | general Android 11+ package-visibility rule (Android documentation), not measured by us | Not tested separately on the 7X. |

## Notifications and sound

| ID | Reading | Hex id | Read with | Values / encoding | Update behaviour | Label | Source | Notes |
|---|---|---|---|---|---|---|---|---|
| HU-40 | Where a notification from an App Lab app appears | n/a | `NotificationManager` | Our notification was posted and enabled, but under the container's host package at importance LOW; the car's single notification place did not list it | n/a | measured (that it was posted) | owner's photo of our About screen readout, 13 Nov 2026, app 0.12.7 | The car's place not listing low-importance (silent) notifications is an inference; a default-importance silent channel was the next thing to try. |
| HU-41 | Audio output on the car | n/a | `AudioTrack` | An alert sound played with audio focus and held for its length plus 100 ms was heard; a tone played without focus and released 250 to 350 ms after start was silent | n/a | measured (result); unverified (cause) | owner on the car, 14 Nov 2026, app 0.13.1 | Our fix requests transient focus and holds the sound longer; the head unit routes by focus (inference). |
| HU-42 | ECARX connect and read cost | n/a | `Car.create` | Connect about 1.04 s; reads 0.3 to 1.4 ms; the screen-power read 6.6 ms | n/a | measured | our capture 17 Oct 2026 | Community dts88 about 1 s and 0.2 to 0.9 ms. |
