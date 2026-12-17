# Drive and motion

Speed, gear, ignition state, pedals, power flow and regeneration. For sentinel values (255, 1.4E-45) see [value-encodings](value-encodings.md); for how each read is made see [apis-and-access-paths](apis-and-access-paths.md).

Labels: `measured` (on the 7X), `community` (reported by another project), `unverified`. Columns: the reading, the hex id as published, the call that reads it, the values, how it updates, the label, the source, notes.

## Speed

| ID | Reading | Hex id | Read with | Values / encoding | Update behaviour | Label | Source | Notes |
|---|---|---|---|---|---|---|---|---|
| DM-01 | Vehicle speed (`ISensor.SENSOR_TYPE_CAR_SPEED`) | `0x00100100` | `getSensorValue` / latest value (continuous) | Float, **m/s** (x 3.6 = km/h). 0.0 parked. | Continuous; the app polls at 200 ms | measured | our capture 17 Oct 2026, app 0.1.0; community dts88 (same id and unit) | Community and our value agree. |
| DM-02 | Speed resolution | `0x00100100` | same | Moves in steps of 0.2778 m/s, exactly 1 km/h; no finer value appears (653 changes) | n/a | measured | our capture 16 Nov 2026, app 0.14.0 | Earlier logs show 5 km/h steps; that was the probe's own rounding, not the car. |
| DM-03 | Speed refresh period | `0x00100100` | same, read every 20 ms | Changes at least 82 ms apart in normal driving; during hard acceleration every 79 ms (median) and as close as 38 ms; single km/h steps, none skipped | The car's own update period is not known; 38 ms is an upper bound on it | measured | our captures 30 Nov 2026 (app 0.15.0), two drives | Sampling 20 ms lost nothing (largest read gap 66 ms, 0 failures). |
| DM-04 | Cost of a speed read | `0x00100100` | same | 0.5 to 1.3 ms per read; ECARX connect takes about 1.04 s, reads 0.3 to 1.4 ms | n/a | measured | our captures 17 Oct 2026 (app 0.1.0) and a drive on 12 Nov 2026 (app 0.12.1) | Community dts88: connect about 1 s, reads 0.2 to 0.9 ms (as read on 17 Oct 2026). |
| DM-05 | Second vehicle speed (`SETTING_FUNC_AVAILABLE_VEHSPDLGTVEHSPDLGT`) | `0x20220600` | `getCustomizeFunctionValue`, zone `0x80000000` | Float m/s with 5 decimals, for example 5.1221, 10.82288, 13.40348; 0 stopped, 16.2 at 61 km/h | Follows speed, lagging slightly | measured | our captures 4 Nov 2026 (app 0.6.0), 8 Dec 2026 (app 0.18.0) | A second speed signal, not a speed limit. |

## Gear and ignition state

| ID | Reading | Hex id | Read with | Values / encoding | Update behaviour | Label | Source | Notes |
|---|---|---|---|---|---|---|---|---|
| DM-10 | Transmission gear (`SENSOR_TYPE_GEAR`) | `0x00200200` | `getSensorEvent` (discrete) | P `0x00200230` (2097712), R `0x00200240`, N `0x00200210`, D `0x00200220` (2097696) | Event; the app polls at 1000 ms | measured (P, R, D); community (N) | our captures 17 Oct, 2 Nov, 4 Nov 2026 (only P, R and D were seen); N from dts88/zeekr-shortcut-car, https://github.com/dts88/zeekr-shortcut-car, as read on 17 Oct 2026 | The catalogue also lists numbered gears `0x00200201` to `0x0020020A`, not seen. |
| DM-11 | "001 gear" id from the Zeekr 001 projects | `0x00200500` | `getSensorEvent` | Reads 255, never changed | n/a | measured | our capture 17 Oct 2026, app 0.1.0 | CONFLICT with community (maxim-saplin/zee-power-toys, https://github.com/maxim-saplin/zee-power-toys, Zeekr 001: 0 = P, as read on 17 Oct 2026): on the 7X the car's own catalogue names this id `SENSOR_TYPE_ENGINE_COOLANT_LEVEL`. It is not a gear id on the 7X. |
| DM-12 | Gear needs the event getter | `0x00200200` | `getSensorEvent`, not the latest-value getter | n/a | Sensors push about 10 per second on that car | community | Cityray notes (Geely Cityray, 10 Nov 2026) | Source-confirmed there; not tested on the 7X. |
| DM-13 | Usage mode / ignition (`SETTING_FUNC_AVAILABLE_USGMODE`) | `0x20259000` | `getFunctionValue` | ACC `0x00200104`, ON `0x00200105` (2097413), DRIVING `0x00200107` (2097415) | Changed to DRIVING when R was engaged, back to ON later | measured (ON, DRIVING); unverified (ACC) | our captures 17 Oct, 18 Oct 2026 (only ON and DRIVING were seen; ACC is named in the car's constants list) | The catalogue also names LOCK `0x00200102`, OFF `0x00200103`, START `0x00200106`. CONFLICT: dts88 says `...102` is "probably OFF" (unverified there); the car's own constants name it LOCK. |

## Pedals and brakes

| ID | Reading | Hex id | Read with | Values / encoding | Update behaviour | Label | Source | Notes |
|---|---|---|---|---|---|---|---|---|
| DM-20 | Accelerator pedal depth | `0x00101400` | `getSensorValue` (continuous) | Percent, 0 to 100. Gentle driving uses 0 to 35 | Whole-number steps, up to 18 points in one change | measured | our capture 12 Nov 2026, app 0.12.1 | A later capture that read it with `getSensorEvent` got 255 once and no further change, so use the value getter (cause inferred). |
| DM-21 | Brake pedal depth | `0x00101300` | `getSensorValue` (continuous) | Percent. Moving stops reach 2.7 to 8.5; holds 8 to 9.6 while stopped with the pedal held; 13.6 seen | Not zeroed by a stop; it stays while the pedal is held | measured | our captures 2 Nov, 12 Nov 2026 | |
| DM-22 | Brake pedal state (`SETTING_FUNC_BRAKE_PEDAL_STATUS`) | `0x20317A00` | `getFunctionValue` | 0 / 1 | Changes with the pedal | measured | our capture 17 Oct 2026 | Community lists it too. |
| DM-23 | Stop lamps (`BCM_FUNC_LIGHT_STOP_LAMPS`) | `0x21050D00` | `getFunctionValue` | 0 / 1 | Lamp and pedal depth differ by tenths of a second (depth above 0 with lamp off 4.6 s; lamp on with depth 0 for 1.4 s in one drive) | measured | our captures 18 Oct, 12 Nov 2026 | |
| DM-24 | Steering wheel angle (`SENSOR_TYPE_STEERING_WHEEL_ANGLE`) | `0x00101000` | sensor value | Degrees; -6.7 to 0.24 in a short drive; jitter of +/-0.001 degrees parked | Changes on its own | measured | our captures 18 Oct, 2 Nov 2026 | |

## Power flow and regeneration

| ID | Reading | Hex id | Read with | Values / encoding | Update behaviour | Label | Source | Notes |
|---|---|---|---|---|---|---|---|---|
| DM-30 | Power flow (`HYBRID_FUNC_POWER_FLOW`) | `0x24010100` | `getFunctionValue` | Seen: `0x24010113` REAR_ELE_DRIVE (604045587), `0x24010114` STANDSTILL (604045588), `0x24010115` REGENERATION (604045589). 0 parked | Discrete; lags the accelerator by 0.57 to 0.70 s (4 transitions) | measured | our capture 12 Nov 2026, app 0.12.1 | In 168 s of driving: drive 57.4 s, standstill 68.3 s, regeneration 42.3 s. Full code list in [value-encodings](value-encodings.md). |
| DM-31 | Lift-off regeneration | `0x24010100` | same | Regeneration reported while the accelerator still reads 3 to 13; 27.4 of 42.3 s of regeneration had the brake at 0 | n/a | measured | our capture 12 Nov 2026 | Inference: most regeneration is lift-off, so a brake-pedal-based regen indicator shows nothing for most of it. |
| DM-32 | Deceleration seen in speed data | `0x00100100` | derived | Lift-off regeneration 0.043 g (quantised) to 0.09 to 0.13 g; braking up to 0.21 g | n/a | measured | our capture 12 Nov 2026 | Derived from speed steps, not a car reading. |
| DM-33 | Regeneration strength setting readings | various | n/a | 62 name-matched ids (current, torque, power, regen) all read 255 or stayed constant in every capture | n/a | measured | our capture 16 Nov 2026, app 0.14.0 | No continuous current, torque, kW or regen-strength reading was found. Catalogue-only ids never seen moving: `0x24140200` / `0x24150200` (work current), `0x24215C00` (regen mode bar), `0x00102B00` / `0x00102F00` (motor temperature). Absence means "not seen", not "the car lacks it". |
| DM-34 | Battery capacity VT (`IOnRange.SETTING_FUNC_BATTERY_CAPACITY_VT`) | `0xA0008005` | `getFunctionValue` / customize | Integer: 734 parked (18 Oct), 747 to 750 at 92 to 100 % (2 Nov), 680 to 688 (12 Nov), about 731 to 740 (16 Nov), 693 to 698 (8 Dec) | Sags under the accelerator (correlation -0.74), recovers on lift-off and regeneration; drifts about -1.5 per 10 min | measured: pack voltage (17 Dec 2026: 709 at 51.8 % charging, 735 at 70 %, 750 at 76 %; `getCarInfoFloat(0x00200200)` = 148.5 Ah x this id) | our captures 18 Oct to 17 Dec 2026 | The 17 Dec capture settles the CONFLICT in interpretation below for the voltage reading. Earlier: 12 and 16 Nov analysis inferred pack voltage in volts; 8 Dec analysis inferred an estimated range in km. Not a capacity in kWh. The name is misleading either way. |
| DM-35 | Energy consumption counters | `0x00103100`, `0x00103200` | sensor value | 756.2 / 756.4 and 31.9 to 32.2; move by 0.1 a few times in minutes | Slow counters | unverified | our capture 12 Nov 2026 | Meaning unknown. |
| DM-36 | Odometer (`SENSOR_TYPE_ODOMETER`) | `0x00100700` | sensor value | km: 13,190 (18 Oct), 13,988 to 13,994 (2 Nov), 14,791 to 14,792 (12 Nov) | Whole km | measured | our captures 18 Oct, 2 Nov, 12 Nov 2026 | The same number is also a different reading in another class; see [value-encodings](value-encodings.md). |
| DM-37 | Typical one-pedal lift-off deceleration | n/a | n/a | 0.10 to 0.20 g | n/a | unverified | reported in owner forums, no source checked | A maximum regeneration power for the 7X was not found. |
