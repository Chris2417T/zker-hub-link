# Driver assistance, blind-spot warning and parking sensors

Labels: `measured` (on the 7X), `community`, `unverified`. The speed-limit and traffic-sign readings are in [not-available-or-blocked](not-available-or-blocked.md).

## Blind-spot warning (side-mirror lamps)

| ID | Reading | Hex id | Read with | Values / encoding | Update behaviour | Label | Source | Notes |
|---|---|---|---|---|---|---|---|---|
| AD-01 | Blind-spot lamp state, left and right mirror (`ID_SETTING_FUNC_LCMA_INDCN_DATA` on the `setting_zeekr` car manager) | property constant resolved by reflection; area `0x1` = left mirror, `0x4` = right mirror | `android.car.Car.getCarManager("setting_zeekr")`, then the manager's read of that property per area | 0 = off, 1 = steadily lit (a vehicle in the blind spot), 2 or more = fast blinking (vehicle in blind spot with lane-change risk) | Live | measured | our probe, app 0.20 (exact build not recorded), in use from 10 Dec 2026; checked on the car against the physical mirror lamps (date of the lamp check not recorded) | The standard ECARX function and sensor catalogues do not expose it. The `setting_zeekr` manager was found by listing the extra car managers. Credit: dts88/zeekr-shortcut-car PR #174 and kitnipanz/7xdash-companion published the manager and property name. If a firmware reported only 0 and 1 the two-level difference would not show; we have not seen that. |
| AD-02 | Blind-spot lamp readable from the head unit? | n/a | n/a | "Not readable" | n/a | community | FerixzTanz/CAMCORDER (7X; repository offline on 1 Nov 2026, online again on 16 Dec 2026) and wysie/zeekr-shortcut-car (009: no blind-spot signal ever changed), https://github.com/wysie/zeekr-shortcut-car, both as read on 17 Oct 2026 | CONFLICT: both looked through the ECARX interface; our reading above comes from the Zeekr car manager instead. |

## Parking and low-speed assist

| ID | Reading | Hex id | Read with | Values / encoding | Update behaviour | Label | Source | Notes |
|---|---|---|---|---|---|---|---|---|
| AD-10 | Park assist active (`PAS_FUNC_PAC_ACTIVATION`) | `0x23030100` | `getFunctionValue` | 0 off, 1 with the 360 view and in R | Changes with the view | measured | our captures 17 Oct, 2 Nov 2026 | Community dts88 rated this "doubtful"; confirmed on our car. |
| AD-11 | Park-assist front camera trigger (`PAS_FUNC_PAC_AUTO_FRONT_ACTIV`) | `0x23030300` | `getFunctionValue` | 0 | Did not change | measured | our capture 4 Nov 2026 | Might be the factory "show front camera near obstacles at low speed" switch (inference). |
| AD-12 | Parking-radar distances (`PAS_FUNC_PAS_RADAR_*`, 14 readings, plus `PAS_RADAR_MIN/MAX_DISTANCE`) | `0x23020100` to `0x23021100` | `getFunctionValue` | 255 | Did not change, including while reversing into a space | measured | our capture 2 Nov 2026, app 0.5.0 | Listed as supported. Inference: the distances are not delivered to App Lab apps, or only while the car's own parking screen asks for them. A test beside an obstacle would settle it. |
| AD-13 | Auto reverse camera constants | `0x23030401` (rear), `0x23030402` (top) | n/a | Value names only (`AUTO_REVERSE_CAMERA_REAR`, `_TOP`) | n/a | unverified | the car's constants list, 18 Oct 2026 | |
| AD-14 | Front sensor "blocked" warning | n/a | n/a | Nothing recorded it | n/a | measured (absence) | our capture 2 Nov 2026 | An owner saw a repeated "front sensor covered" warning in rain. 56 supported readings with BLOCK, BLIND, COVER, RADAR, SNSR or CLEAN in the name did not change. Inference: the warning goes only to the car's own display. |
| AD-15 | Support flips with speed | `0x20070E00`, `0x20060500`, `0x20020300`, `0x20061000`, `0x20317100`, `0x21060100` | `isFunctionSupported` | Answers flip between active and notactive as speed changes (AEB, auto-hold and similar) | Changes with speed | measured | our capture 8 Dec 2026, app 0.18.0 | Support flags only; no value changed. |

## Cruise, pilot and lane assist

All supported, none seen changing in drives (it is not known whether adaptive cruise or lane centring was on in the first runs).

| ID | Reading | Hex id | Read with | Values / encoding | Update behaviour | Label | Source | Notes |
|---|---|---|---|---|---|---|---|---|
| AD-20 | Cruise set speed block (`IPilot.SETTING_FUNC_G_PILOT_SET_SPEED_DATA/STATUS/TYPE/FORMAT/AVAILABILITY`) | `0xA0003008`, `0xA0003005`, `0xA0003006`, `0xA0003007`, `0xA0003004` | `getFunctionValue` | 255 | Did not change | measured | our capture 2 Nov 2026 | Even on 4 Nov with cruise and lane centring on. |
| AD-21 | Time-gap block (`G_PILOT_TIME_GAP_DATA/STATUS/AVAILABILITY`) | `0xA000300B`, `0xA000300A`, `0xA0003009` | `getFunctionValue` | 255 | Did not change | measured | our capture 2 Nov 2026 | |
| AD-22 | Lane centring and drive pilot (`LCC_ACTIVE_STATE`, `LCC_SWITCH`, `DRIVE_PILOT`) | `0x28085B00`, `0x28083300`, `0x28070400` | `getFunctionValue` | 255 | Did not change | measured | our captures 2 Nov, 4 Nov 2026 | |
| AD-23 | Cruise-related settings | `0xA0003001` (`AUTO_LANE_CHANGE_ASSIST_12V`), `0x28081B00` (`ACC_ROAD_FEA_SWT`), `0x28081C00` (`ACC_UND_PRE_SWT`) | `getFunctionValue` | 1, 0, 0 | Settings | measured | our capture 2 Nov 2026 | |
| AD-24 | Voice cruise states (`PAS_FUNC_VOICE_MAX_CRUISE_SPEED_STS`, `PAS_FUNC_VOICE_MAX_DISTANCE_STS`, `PAS_FUNC_VOICE_CRUISE_SPEED_REQ`) | `0x23101400`, `0x23101300`, `0x23101600` | `getFunctionValue` | Cruise status 0 to 1 to 3 and distance status 0 to 3 on 4 Nov with cruise on; 3 to 1 at 56 km/h and back to 3 at 37 km/h on 8 Dec; speed request -65535 | Changes with cruise use | measured | our captures 2 Nov, 4 Nov, 8 Dec 2026 | The only cruise-related readings that moved. They are assistant voice states, not a set speed or a limit (inference from the class). |
