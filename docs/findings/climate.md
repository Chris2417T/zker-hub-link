# Climate and cabin temperature

Very little about climate control has been measured. Labels: `measured` (on the 7X), `community`, `unverified`.

| ID | Reading | Hex id | Read with | Values / encoding | Update behaviour | Label | Source | Notes |
|---|---|---|---|---|---|---|---|---|
| CL-01 | Indoor temperature (`SENSOR_TYPE_TEMPERATURE_INDOOR`) | `0x00100C00` | sensor value (float) | Degrees C: 31.7 parked (18 Oct), 29.0 to 29.3 on a drive, 31 to 32 flicker parked | Changes on its own | measured | our captures 18 Oct, 2 Nov 2026 | The same number is also `SETTING_FUNC_SDCARD_TOTAL_SIZE` in another class; see [value-encodings](value-encodings.md). |
| CL-02 | HVAC controls (fan, temperature set-points) | n/a | n/a | No reading changed when climate controls were used | n/a | measured | our capture 18 Oct 2026, app 0.2.1 | The run covered only values the support check had read before it stopped early; the `IHvac` group was not fully watched. Worth repeating. |
| CL-03 | Ventilation readings | n/a | n/a | Never read by our probe | n/a | unverified | our analysis of the 8 Dec 2026 capture (app 0.18.0) and our probe's name filter | A name filter in our probe skipped names containing "VENTILATION" (and 47 other ordinary readings), so they are untested. |
