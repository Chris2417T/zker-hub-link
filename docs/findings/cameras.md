# Cameras, the 360 view and video encoders

Our probe never opens a camera; everything measured here is metadata and the camera service's cached availability. Labels: `measured` (on the 7X), `community`, `unverified`. The cabin cameras are reported to show the people in the car: do not stream or record them.

## Camera list (Camera2)

| ID | Reading | Hex id | Read with | Values / encoding | Update behaviour | Label | Source | Notes |
|---|---|---|---|---|---|---|---|---|
| CM-01 | Camera ids and facing | n/a | `CameraManager` | `0` = back-facing, `1` = front-facing, `2` = external | Fixed | measured | our capture 17 Oct 2026, app 0.1.0 | Community dts88: 0 = front cabin, 1 = rear cabin, 2 = surround composite. Same ids and facings; what 0 and 1 show was not checked by us. |
| CM-02 | Surround composite | n/a | `CameraManager` | Camera `2` advertises 1280 x 5140 (and up to 3840 x 2160) | Fixed | measured | our capture 17 Oct 2026 | CONFLICT with community: dts88 saw the HAL advertise only about 640 x 480 and still deliver the composite. On our car the composite size is advertised, so the id can be found by size. |
| CM-03 | Composite layout | n/a | n/a | Four 1280 x 1280 fisheye tiles plus 4 px separators at about y = 1280, 2564, 3848 | Fixed | community | dts88/zeekr-shortcut-car (Singapore 7X) and Dantenothing/openavm-recorder (Australian 7X), https://github.com/Dantenothing/openavm-recorder | Direction of each tile is reported by OpenAVM as front 1, rear 2, left 3, right 4 (right-hand-drive default); not verified by us. |
| CM-04 | Availability and rates | n/a | `CameraManager` | All 3 cameras available; 15 to 30 and 30 fps; hardware level 0 (LIMITED) | n/a | measured | our capture 17 Oct 2026 | Granting the CAMERA permission unlocked no more detail. |
| CM-05 | Concurrent cameras | n/a | `getConcurrentCameraIds` | No concurrent set promised | n/a | measured | our capture 17 Oct 2026 | Consistent with community dts88: ids 1 and 2 cannot be open together; a second open kills the first within milliseconds with no callback. OpenAVM claims multi-camera; its probe was not run on a car. |
| CM-06 | Camera availability under the factory 360 view | n/a | `registerAvailabilityCallback` (opens no camera) | Cameras 0, 1 and 2 stayed "available" in every step of the 18 Oct run | n/a | measured | our capture 18 Oct 2026, app 0.2.1 | The factory 360 step was not repeated in that run, so this does not show the factory view taking a camera. Community: when the factory 360, reverse or parking view takes a camera it goes unavailable (NOT_PRESENT) with no app callback. Open. Camera-priority changes counted 0 to 1 to 3 as apps were switched. |
| CM-07 | Camera map differs by model | n/a | n/a | Zeekr 009: ids 0 and 1 road cameras 2560 x 1440, id 2 driver camera, id 3 the 1280 x 5140 composite; HUD display 3 at 1280 x 640 | n/a | community | wysie/zeekr-shortcut-car (GPL-3.0), https://github.com/wysie/zeekr-shortcut-car | Never hard-code camera ids; find the composite by size. |
| CM-08 | Cabin camera labels | n/a | n/a | dts88: 0 = front cabin, 1 = rear cabin. OpenAVM: 0 = infrared, 1 = cabin | n/a | community | dts88 and OpenAVM | CONFLICT; probably the same hardware (the driver-monitoring camera is infrared). Unverified. |
| CM-09 | Arbitration and HAL sharing | n/a | n/a | The cabin camera and the surround view share camera HAL and ISP resources despite separate ids; the factory 360, reverse and parking views win; a wedged pipeline may need a head-unit reboot; the surround view can freeze for 35 to 50 s after a cabin camera closes | n/a | community | OpenAVM issue 9 (Australia); dts88 notes and 2.11.7 changelog | |
| CM-10 | Mirror-based side view while turning | `0x20260600` (setting) | n/a | The owner reports a small 360 view opening when a turn signal is on below 30 km/h; the "wide view when turning" setting id reads 255 parked | n/a | unverified | owner report in Oct 2026; our later driving run could not capture it | The factory view value for a small window (`AVM_SHOW_STATUS` = 0) has not been seen on our car. |

## Factory 360 view and reverse signals

| ID | Reading | Hex id | Read with | Values / encoding | Update behaviour | Label | Source | Notes |
|---|---|---|---|---|---|---|---|---|
| CM-20 | Factory 360 shown (`SETTING_FUNC_AVM_SHOW_STATUS`) | `0x2031FE00` | `getFunctionValue` | 2 = not shown, 1 = full view open; **also 1 in reverse**. Community: 0 = small side window | Changes with the view and with R | measured (1, 2); community (0) | our captures 17 Oct, 2 Nov 2026; dts88 | One signal covers both 360 and reverse. Value 0 not yet seen. Treat anything other than 2 as "factory view active". An older note had 1 shown, 2 hidden. |
| CM-21 | Pop-up (`SETTING_FUNC_CEM_SMALL_POP_RES`) | `0x2031B200` | `getFunctionValue` | 1 with the 360 view and in R, 0 otherwise | Changes with the view | measured | our capture 17 Oct 2026 | Community: 1 while popped up. |
| CM-22 | Park assist | `0x23030100` | `getFunctionValue` | 1 with the 360 view and in R | See AD-10 | measured | our capture 17 Oct 2026 | |
| CM-23 | Reverse lamps | `0x21050E00` | `getFunctionValue` | 1 in R | See LT-08 | measured | our capture 17 Oct 2026 | |

## Video encoders

| ID | Reading | Hex id | Read with | Values / encoding | Update behaviour | Label | Source | Notes |
|---|---|---|---|---|---|---|---|---|
| CM-30 | Hardware H.264 encoder | n/a | `MediaCodecList` | `c2.qti.avc.encoder` (and an OMX twin), 96 to 4096 x 96 to 2304, surface input, 16 instances, up to 160 Mbps; 1280 x 1280 encodes at about 150 fps | n/a | measured | our capture 17 Oct 2026, app 0.1.0 | HEVC, VP8, VP9 and AV1 encoders are also listed. |
| CM-31 | The composite cannot be encoded in one piece | n/a | n/a | 1280 x 5140 is above the encoder's limits | n/a | measured | our capture 17 Oct 2026 | A GPU crop to one tile or a 2 x 2 mosaic is needed. |
| CM-32 | Community note: the SoC's video unit | n/a | n/a | "Adreno 665 VPU, UHD encode" | n/a | community | Thundercomm SA8295P dev-kit page, https://www.thundercomm.com/product/sa8295p-automotive-development-platform/, as read on 17 Oct 2026 | No public encoder limits were found; our measurement above supersedes it. |
