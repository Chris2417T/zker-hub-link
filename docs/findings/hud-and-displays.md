# HUD and displays

The 7X has three displays. The head-up display (HUD) is drawn by the car; an app can add its own window on it, under the car's graphics. Positions below are in HUD pixels on the 1440 x 480 display, as boxes x, y, width, height.

Labels: `measured` (on the 7X), `community`, `unverified`.

## Displays and windows

| ID | Reading | Hex id | Read with | Values / encoding | Update behaviour | Label | Source | Notes |
|---|---|---|---|---|---|---|---|---|
| HD-01 | Display list | n/a | `DisplayManager` | Main 3200 x 2000 (240 dpi, 2133 x 1333 dp); instrument cluster 2560 x 536; HUD 1440 x 480 | Fixed | measured | our captures 17 Oct, 13 Nov 2026 | The car's HUD is display 3 in our list and shown as HDMI. Community: 1440 x 480 claimed by FerixzTanz/CAMCORDER; zee-power-toys (001/007, China) says the HUD is display 2; wysie (009) says display 3 at 1280 x 640. Model-specific; look the display up by size. |
| HD-02 | App window on the HUD | n/a | `createDisplayContext(display)` plus a `TYPE_APPLICATION_OVERLAY` window, not focusable, not touchable | The car's own HUD graphics are drawn on top of an app's window | n/a | measured | our app on the car, confirmed 17 Nov 2026, app 0.14.3 | Community dts88 uses `android.app.Presentation` on the same display with the same flags. It picks the display that is on, not the main one, and exactly 1440 x 480; it falls back to display 3 if that is on and is not the 2560 x 536 cluster, and never draws on the cluster. |
| HD-03 | Opaque window hides the car's minimap | n/a | n/a | An app HUD window that is cleared to opaque black over the whole display dimmed the car's minimap; a transparent window did not | n/a | measured | owner on the car: dimming with app 0.14.1; clear with 0.14.3 and 0.14.4, confirmed 17 Nov 2026 | Cause is inferred from our code: the compositor treats painted black as alpha 255. |
| HD-04 | Car graphics sit on top of app graphics | n/a | n/a | Anything an app draws is under the factory speed, navigation arrows and so on | n/a | community | dts88 / wysie notes | A higher-layer window attempt failed on a 7X and was dropped by that project on 16 Oct 2026. Our own photos confirm the car draws an opaque dark block over whatever we draw around its environment picture (HD-21). |
| HD-05 | Grid area used for the measurements | n/a | n/a | x 110 to 1328, y 0 to 342 (left 110, top 0, right 112, bottom 138 margins) | n/a | measured | owner's photos, 9 Nov 2026, app 0.10.1 | This is the visible area our app used, not a value the car reports. |

## HUD readings

| ID | Reading | Hex id | Read with | Values / encoding | Update behaviour | Label | Source | Notes |
|---|---|---|---|---|---|---|---|---|
| HD-10 | HUD Dynamic view switch (`IHUD.SETTING_FUNC_HUD_SR_MODE`) | `0x27100900` | `getFunctionValue` | 1 = Dynamic view on (3D environment picture), 0 = off | Changes when the owner toggles it; seen to flip 1 to 0 and back within seconds | measured | our captures 9 Nov 2026 (apps 0.8.9, 0.9.4), 12 Nov 2026 | Dynamic is the only thing it tells: it reads 0 for both Standard and Navigation modes (inference from taps 4 to 7 s apart). |
| HD-11 | HUD navigation-information switch (`SETTING_FUNC_HUD_DISPLAY_NAVI`) | `0x27030300` | `getFunctionValue` | 1 = navigation info enabled in the car's HUD settings, 0 = off | A preference; flipped 1 to 0 to 1 when toggled | measured | our captures 9 Nov, 12 Nov 2026 | Not a live "navigation is running" flag. See [navigation](navigation.md). |
| HD-12 | HUD adjust panel (`HUD_BRIGHTNESS_ADJUST`, `HUD_POSITION_ADJUST`) | `0x27010500`, `0x27010600` | `getFunctionValue` | 0 to 1 to 0 while the car's HUD adjust panel is open | Flips as the panel opens and closes | measured | our captures 18 Oct, 9 Nov 2026 | Open for about 12 s in one run. |
| HD-13 | Other HUD values read parked | `0x20110100`, `0x27020200`, `0x27100F00`, `0x27101000`, `0x27010100`, `0x27100A00` | `getFunctionValue` | `HUD_ACTIVE` = 1; `HUD_AR_ENGINE` = 3; `SIMPLE_MODE` = 0, `SNOW_MODE` = 0; `HUD_POSITION`, `HUD_ANGLE`, `HUD_BRIGHTNESS`, `HUD_AR_NAVI` = -65535 (unreadable); many others 255 | None changed | measured | our capture 9 Nov 2026, app 0.10.1 | Names are catalogue names; meanings are not verified. No readable route-active, manoeuvre or HUD-height value was found. |
| HD-14 | Display brightness (`IDayMode.SETTING_FUNC_BRIGHTNESS_BACKLIGHT`) | `0x29020100` | `getFunctionValue` | 16 to 100 percent while driving (0.0 / max 100.0 / min 0.0 listed in the catalogue) | Follows the screen | measured | our capture 2 Nov 2026 | Companion ids `0x20150300`, `0x20150400`. |
| HD-15 | HUD side-camera display | n/a | n/a | A turn-signal side view can be shown on the HUD with a window on the display (see HD-02) | Shown when the indicator is on; held 1 s after; hidden with hazards, reverse, factory 360, park assist, factory pop-ups, screen off | community | dts88/zeekr-shortcut-car (`HudScreen`, `SideViewHudWindow`), https://github.com/dts88/zeekr-shortcut-car | Added in its 2.16.0-alpha (22 Oct 2026), credited to FerixzTanz/CAMCORDER, whose repository was no longer online on 1 Nov 2026. |

## Where the car draws its own graphics

Measured from the owner's photos of our alignment grid on the HUD, +/-3 to 10 px (later photos are tighter). Standard = Dynamic view off.

| ID | Element | State | Box (x, y, w, h) | Label | Source | Notes |
|---|---|---|---|---|---|---|
| HD-20 | Gear letter | Dynamic, no route | 503, 130, 42, 55 (centre x 524) | measured | our photos of 9 Nov 2026 (app 0.10.1) and of 13 Nov 2026 (analysed 14 Nov) | |
| HD-21 | Car-environment box (opaque, hides what we draw) | Dynamic, no route | 695, 30, 413, 269 outer; clear inside about 728..1065 x 94..265 | measured | our photos of 13 Nov 2026 (analysed 14 Nov) | Our grid shows through the inner area at about 85 % strength. The block is a band, not a solid rectangle. |
| HD-22 | Car picture inside the box | Dynamic, no route | 863, 193, 78, 70 | measured | our photos of 13 Nov 2026 (analysed 14 Nov) | |
| HD-23 | Gear letter | Dynamic with route | 321, 130, 43, 66 (centre x 337) | measured | owner photos 17 Nov 2026 | Earlier estimate 313, 130, 42, 55. The gear moves about 183 to 190 px left when navigation runs. |
| HD-24 | Car-environment box | Dynamic with route | 511, 30, 417, 276; clear inside about 547..880-905 x 87..274 | measured | our photos of 13 Nov 2026 (analysed 14 Nov) and of 17 Nov 2026 | Earlier estimate 505, 30, 420, 265. |
| HD-25 | Car picture | Dynamic with route | 682, 195, 75, 58 | measured | owner photos 17 Nov 2026 | |
| HD-26 | Turn arrow and street text line | Dynamic with route | arrow 941, 34, 36, 37; text 997, 49, 245, 27 (ellipsised at about x 1242); whole line 941, 33, 301, 44 | measured | owner photos 17 Nov 2026 | |
| HD-27 | Route minimap | Dynamic with route | green backing 935, 78, 317, 211 | measured | owner photos 17 Nov 2026 | In earlier photos only road lines were drawn (x about 1100..1212, no backing). |
| HD-28 | Arrival time | with route | backing 910, 249, 369, 56; flag and time text 1024, 265, 148, 29 | measured | owner photos 13 and 17 Nov 2026 | Earlier estimate 935, 291, 317, 51 was wrong. |
| HD-29 | Gear letter | Standard, no route | about 695..745, 130 (centre x about 717) | measured | our photos of 13 Nov 2026 (analysed 14 Nov) | Earlier estimate 695, 130, 50, 55. |
| HD-30 | Environment box | Standard | none seen | measured | our photos of 13 Nov 2026 (analysed 14 Nov) | |
| HD-31 | Turn block | Standard with route (left side) | arrow 316, 105, 78, 85; distance text 318, 211, 70, 28; road name 257, 258, 187, 25; whole block 257, 105, 187, 178 | measured | owner photo 17 Nov 2026 | Earlier estimate put the arrow at 300, 90, 120, 100. The arrival time stays on the right (HD-28). |
| HD-32 | Cruise circle | with cruise on | diameter about 62 (+/-8), centre x = gear digit's centre x, about 101 px below the gear centre (y about 262) | measured | owner photo 16 Nov 2026 | One circle in the photo; the gap between two circles was not measured. |
| HD-33 | HUD adjust overlay | only while adjusting | brightness bar about x 1050..1300, y 30..75; up/down buttons about x 1240..1290, y 120..230; white corner brackets | measured | owner photos 13 Nov 2026 | Estimated, not matrix-measured. |
| HD-34 | Not shown with route | | Arrival and cruise circles not seen in the 17 Nov photos (y 291..342 empty) | measured | owner photos 17 Nov 2026 | Arrival was seen in 13 Nov photos (HD-28). |
