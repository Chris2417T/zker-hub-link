# Value encodings: sentinels, units, zones and decoded constants

What a number returned by the car means. Labels: `measured` (on the 7X), `community`, `unverified`.

## "No value" answers

| ID | Reading | Hex id | Read with | Values / encoding | Update behaviour | Label | Source | Notes |
|---|---|---|---|---|---|---|---|---|
| VE-01 | Whole-number "no value" | any | `getFunctionValue` | **255** = unavailable. Community sentinels: 255, 254, -1, -65535, the id echoed back, `Float.MIN_VALUE` | n/a | measured (255, -1, -65535 seen); community (254, 253, id echo) | our captures 17 Oct 2026 to 8 Dec 2026; maxim-saplin/zee-power-toys docs | On a Geely Cityray the function-value sentinels are 253 error, 254 none, 255 unknown (islamamrr/Cityray-ambient). Values -1 and -65535 also appear on the 7X (for example `HUD_AR_NAVI` -65535). |
| VE-02 | Float "no value" | any | `getCustomizeFunctionValue` | **1.4E-45** = `Float.MIN_VALUE` = float bits `0x00000001` | n/a | measured (the value is returned); unverified (that it is the sentinel) | our capture 8 Dec 2026 | The probe does not convert bits; it prints what the car returns. It pairs with 255 on 1,251 ids; 587 ids have a real whole-number value but 1.4E-45 as a float; none changed to or from it while driving. Two published notes call float bits 0x1 the "no value" sentinel, and warn that real packed integers would also print as tiny floats. |
| VE-03 | Plain read versus float read | charging ids | `getFunctionValue` vs `getCustomizeFunctionValue` | The plain read returns 255 where only the float getter returns the real value (charging volts, amps, kW) | n/a | measured | our captures 22 Oct, 8 Dec 2026 | The same float getter returned real values for 77 ids (for example `0x20220600` = 4.81712, `0x24100200` = 80.0). Read the float only when the plain value is 255, -1 or an error. |
| VE-04 | Unnamed ids | unnamed ids next to named ones | `isFunctionSupported` | The car said "supported" for 4,195 of 4,203 unnamed ids and for all 8 control ids that cannot exist | n/a | measured | our capture 2 Nov 2026, app 0.5.0 | Support answers there are meaningless. Their value text length 7 in the capture is the string "1.4E-45" (inferred; the probe stored scientific-notation numbers as their length only). |
| VE-05 | Support flags | any | `isFunctionSupported` / `isSensorSupported` | `active` and `notactive` both mean the car has the function; `notavailable` means it does not | n/a | measured | our captures 18 Oct, 2 Nov 2026 | 18 Oct: of 1,545 ids asked, 1,488 active, 12 notactive, 45 notavailable. 2 Nov: of 2,129 ids, 2,056 supported. The car says "supported" for almost everything, so support alone narrows nothing; the value matters. |

## Units and scaling

| ID | Reading | Hex id | Read with | Values / encoding | Update behaviour | Label | Source | Notes |
|---|---|---|---|---|---|---|---|---|
| VE-10 | Speed | `0x00100100` | sensor value | m/s, float; x 3.6 = km/h | n/a | measured | see [drive-and-motion](drive-and-motion.md) DM-01 | |
| VE-11 | Pedal depths | `0x00101400`, `0x00101300` | sensor value | Percent, float | n/a | measured | see DM-20, DM-21 | |
| VE-12 | Charging | `0x24140100` etc. | customize | Volts, amps, kW as floats | n/a | measured | see CH-10 to CH-12 | |
| VE-13 | Charge target limit | `0x24100200` | customize | Percent as float, step 1.0 | n/a | measured | see CH-20 | |
| VE-14 | Estimated time, charging speed | `0x24140300`, `0x24140400` | customize | Unit not known (guessed minutes, range per hour) | n/a | unverified | see CH-13, CH-14 | |
| VE-15 | Hex versus decimal | any | n/a | The probe prints decimal (605225482); the car's constants are hex (`0x2413020A`). Other platforms use decimal ids (Geely: 10011 for fuel percent) | n/a | measured | our captures | lisindima/GeelyDiagnostics uses decimal ids; the id families are platform-specific. |
| VE-16 | Zones | door `0x21020100`, speed `0x20220600` | `getFunctionValue(id, zone)`, `getCustomizeFunctionValue(id, zone)` | Door zones: 1 = driver, 4 = rear-right. Float global zone: `0x80000000` | n/a | measured | our captures 18 Oct, 4 Nov 2026; the 6,052 count is from 8 Dec 2026 | `getSupportedFunctionZones` returned an empty list for all 6,052 asks, yet doors read fine at zones 1 and 4. The cause is unproven (failures were treated as "no zones"). |
| VE-17 | Same id in two classes | `0x00100700`, `0x00100C00`, `0x00200200` | by class | `0x00100700` is odometer (sensor) and `AUTO_EMERGENCY_OVERRIDE` (setting); `0x00100C00` is indoor temperature (sensor) and `SDCARD_TOTAL_SIZE` (setting); `0x00200200` is gear (sensor) and `FLT_INFO_EV_BATTERY_CAPACITY` (info) | n/a | measured | the car's catalogue, 18 Oct 2026 | An id alone is ambiguous: the getter and the class decide. Read sensors with the sensor getters. |
| VE-18 | Battery capacity, ampere-hours | `0x9083` (`ID_ZEEKR_NAVIMDL_HVBATTCAP_DATA`) | Zeekr settings property | Float 148.5, in Ah | n/a | measured | see CH-26 | `0xA0008004` (`SETTING_FUNC_BATTERY_CAPACITY_AH`) reads 255 (no value). |
| VE-19 | Battery capacity, watt-hours at the live voltage | `0x00200200` (`FLT_INFO_EV_BATTERY_CAPACITY`) | `getCarInfoFloat` | Float 109147.5 Wh = 148.5 Ah x 735 V, with `0xA0008005` (`SETTING_FUNC_BATTERY_CAPACITY_VT`) at 735 in the same run | Moves with the pack voltage, so with the charge | measured | see CH-26 | Not a fixed pack size. |
| VE-27 | Trip distance | `0x7040`, `0x7009` | Zeekr settings property | Whole number in 0.1 km: 519 = 51.9 km, 69917 = 6991.7 km | n/a | measured | see CH-34, CH-36 | Matches the car's trip screen. |

## Decoded constants (the car's own value names)

| ID | Reading | Hex id | Read with | Values / encoding | Update behaviour | Label | Source | Notes |
|---|---|---|---|---|---|---|---|---|
| VE-20 | Gear values | `0x00200200` | `getSensorEvent` | `GEAR_PARK` `0x00200230`, `GEAR_REVERSE` `0x00200240`, `GEAR_NEUTRAL` `0x00200210`, `GEAR_DRIVE` `0x00200220`; also `GEAR_FIRST` `...201` to `GEAR_TENTH` `...20A`; unknown `0xFFFFFFFF` | n/a | measured (P, R, D); community (N) | our captures 17 Oct, 4 Nov 2026 | P, R and D were seen on our car (P to R to P in our first run). N was not seen; it comes from dts88/zeekr-shortcut-car, https://github.com/dts88/zeekr-shortcut-car, as read on 17 Oct 2026. |
| VE-21 | Ignition / usage-mode values | `0x20259000` | `getFunctionValue` | UNDEFINED `0x00200101`, LOCK `...102`, OFF `...103`, ACC `...104`, ON `...105`, START `...106`, DRIVING `...107`; IGNITION_STATE_EE30_IDLE `...108`, _ACTIVE `...109`, _DRIVING `...10A` (named in the car's constants list; what "EE30" refers to is not documented) | n/a | measured (ON, DRIVING); unverified (the rest) | the car's constants list; our captures, Oct-Dec 2026 | |
| VE-22 | Power flow values | `0x24010100` | `getFunctionValue` | `...101` MAIN_CHARGE, `...102` BOOST, `...103` EAWD, `...104` ENGINEONLY, `...105` ENGINEONLY_CHARGE, `...106` ELEC, `...107` STILL_ENGINEOFF, `...108` STILL_ENGINEON, `...109` STILL_ENGINEON_CHARGE, `...10A` ENGINEOFF_REGBRAKE, `...10B` ENGINEON_REGBRAKE, `...10C` ENGINEON_REGBRAKE_CHARGE, `...10D` SAILING, `...10E` CHARGE_AC, `...10F` CHARGE_DC, `...110` DISCHARGE, `...111` PURE_ELE_AWD, `...112` FRONT_ELE_DRIVE, `...113` REAR_ELE_DRIVE, `...114` STANDSTILL, `...115` REGENERATION, `...116` REGENERATION_FRONT, `...117` REGENERATION_AWD; 0 NOT_READY | n/a | measured (`...113`, `...114`, `...115`); unverified (the rest) | the car's constants list; our capture 12 Nov 2026 | |
| VE-23 | Plug state and type | `0x24130200`, `0x24130100` | `getFunctionValue` | See CH-02 and CH-03 | n/a | measured (`0x2413020A`, `0x24130209`, AC); unverified (the rest) | our capture 22 Oct 2026; the car's constants list; see [charging-and-battery](charging-and-battery.md) CH-02, CH-03 | |
| VE-24 | Battery state | `0x00201500` | `getSensorEvent` | See CH-04 | n/a | measured (`0x00201502`); unverified (the rest) | our capture 22 Oct 2026; the car's constants list; see [charging-and-battery](charging-and-battery.md) CH-04 | |
| VE-25 | Door | `0x21020100` | `getFunctionValue` | 0 closed, 1, `DOOR_PAUSE` `0x21020101`; the car also lists `DOOR_CLOSE` `0x00000000`, anti-pinch codes | n/a | measured (0, 1, pause) | our captures 17 Oct, 18 Oct 2026 | |
| VE-26 | Seat occupation | `0x00203300`, `0x00203400` | `getSensorEvent` | `SEAT_OCCUPATION_STATUS_NONE` = 2110209 | n/a | measured | our capture 18 Oct 2026 | The driver seat read 2110210 while the passenger seat read 2110209 (the constant for 2110210 was not decoded). |

## Update behaviour in general

| ID | Reading | Hex id | Read with | Values / encoding | Update behaviour | Label | Source | Notes |
|---|---|---|---|---|---|---|---|---|
| VE-30 | Push versus poll | sensors | listeners vs polling | Sensors push about 10 per second on a Geely Cityray; dts88 measured subscriptions beating polling by 50 to 165 ms, polling missing 80 of 189 changes in one run | n/a | community | islamamrr/Cityray-ambient CAR_NOTES.md; dts88 | Not tested with listeners on the 7X. Our captures poll, reading each value about every 11 s in the full run, only storing changes, so short events can fall between reads. |
| VE-31 | Registering readers | function ids | `registerFunctionValueWatcher`, `registerListener` | Register all function ids at once; read every id once after registering because the car does not push current values; sensor listeners cannot be unregistered, so register once per `Car` object | n/a | community | dts88/zeekr-shortcut-car, https://github.com/dts88/zeekr-shortcut-car, as read on 17 Oct 2026 | |
