# Car probe capture (`car-probe-v1`)

JSON Lines, one object per line, in the style of Zker Hub's Reading Lab captures
(`packages/core/src/reading-lab.ts`). Written by `src/com/zkerhub/link/readings/Capture.java`. Suggested file name on the
phone: `zker-capture-car-probe-v1-<date>.jsonl`.

## Line types, in order

**`session`**, first line:

```json
{"type":"session","v":1,"at":1760680000000,"appVersion":"0.1.0","protocol":"car-probe-v1",
 "protocolTitle":"Car probe","source":"car","profile":"summary"}
```

`profile` is `summary` (no `detail` blocks) or `full`.

**`probe`**, one per section that ran (a re-run replaces the earlier one):

```json
{"type":"probe","at":…,"section":"cameras","elapsedMs":41,"status":"ok","data":{…},"detail":{…}}
```

| Section | `data` holds |
|---|---|
| `platform` | Real firmware (`ro.build.display.id`, `ro.board.platform`), reported `Build` model, spoof flag, App Lab container hint, installer, APK size, ABIs, locale, timezone. `detail`: whitelisted properties, `Build` fields, app paths, visible OEM packages |
| `device` | Sleep/awake minutes since boot, displays, memory, power and thermal state, storage, network (transports, default transport, private IPv4 only), sensor count, `android.car` presence and permissions. `detail`: sensor list |
| `cameras` | Camera IDs with facing, level, fps and largest size; composite ID found by size (1280×5140 or 5120×1280); concurrent sets; availability replay (`available`/`unavailable` per ID). Taken before the camera permission. `detail`: full stream configuration per camera |
| `camerasGranted` | The same, after the owner allowed the camera permission |
| `codecs` | Video encoders per type: hardware flag, sizes, bitrate range, max instances, surface input, test sizes. `detail`: every codec |
| `gl` | EGL and GLES versions, renderer, external-image extension, max texture size. `detail`: extension strings |
| `vehicle` | ECARX connect status and time; one-shot value, error and read time for each known signal (`VehicleSignals.ALL`). `detail`: what each signal should mean and where its ID comes from |
| `catalogue` | ECARX boot jars, class/interface/constant counts, write-like method count (named, never called), charging-limit candidate reads, charging-domain IDs. `detail`: method signatures and every interface constant |

`status` is `ok` or `error`. Values that could not be read are strings starting with `!`.

Three sections were added in 0.5.0:

| Section | What |
|---|---|
| `unnamedIds` | `data`: `queried`, `groups`, `supported`, `controlsAsked`, `controlsSupported`, `unreliable` (true if the car said yes to an ID that cannot exist), `elapsedMs`, `detailTruncated`, `stoppedEarly`, `stoppedBy` (`time` or `queries`, only when stopped). `detail.unnamed`: at most 2000 strings `"<id> f|s <answer>"` (`f` function, `s` sensor). Support questions only |
| `carProperties` | `status`: `ok`, `absent` (no `android.car`), `denied`, `timeout`, `error`. `data`: `propertyCount`, `named`, `read`, `denied`, `failed`, `skippedPrivate`, `skippedUnnamed`, `truncated`, `stoppedBy`, `reason` (e.g. the car lists no properties). `detail.properties`: per property `id`, `name`, `type`, `areas`, `read`, `values` per area (`!permission` when refused), or `why` when not read; at most 600 properties and 50,000 characters |
| `packages` | System apps only. `data`: `systemCount`, `userInstalledCount` (a count, no names), `listed`, `failed`, `truncated`, `truncatedBy` (`count`, `size` or `time`), `carPackages` (names containing ecarx, zeekr, geely, navi, amap…). `detail.packages`: `name`, `version`, `services`, `providers` (with authority), `receivers`, `activities`, each `.Name [exported] [perm=…]`, at most 60 per kind; at most 400 packages and 120,000 characters |

The `supported` section (0.4.0) checks every listed reading ID unless it is stopped. Its `data` has `listed` (unique
IDs), `listedTotal` (as listed, duplicates included), `checked` (unique IDs asked), `supported`, `readable`,
`supportAnswers`, `supportedByClass`, `elapsedMs`, `stoppedEarly`, and `stoppedBy` only when `stoppedEarly` is true:
`time` (60 s budget) or `ceiling` (6000 stored values). A non-zoned function's float value is read only when its plain
value is `255`, `-1`, `null` or an error.

**`marker`**, at the start and end of each guided step:

```json
{"type":"marker","at":…,"stepId":"acLimit","stepIndex":4,"instruction":"…","question":"…","answer":"32-16-8-32"}
```

The start marker has `answer: "started"`, no question, and (0.6.0) `limitMs`: the step's time limit for this run. The
three watch steps (`turnSignal`, `acLimit`, `drive`) let the owner pick 300000, 600000, 900000 or 1800000; every other
step has its own fixed value. The end marker carries the owner's answer, or `timeout`, `cancelled`, `app left`,
`sent to phone`.

**Late answer** (0.6.0): when the time limit ended a step that has answer buttons, the owner can still tap an
answer. It is written as one extra marker after the `timeout` marker of that step: the same `stepId` and
`stepIndex`, `answer` set to the tapped text, `"late":true`, and `at` set to the moment of the tap. A consumer should
take it as that step's answer and keep the `timeout` marker as how the watching ended. At most one late marker per
finished step. There is none if the owner never tapped, started another step, left the step screen, sent the capture
or closed the app first. The `late` field is absent from every other marker. The `end` line's `markers` counts it.

```json
{"type":"marker","at":…,"stepId":"drive","stepIndex":7,"instruction":"…","question":"…","answer":"Saw speed signs","late":true}
```

**`read`**, a watched value's first reading in a step, then every change:

```json
{"type":"read","at":…,"endpoint":"ecarx:sensorEvent:0x00200200","stepId":"gear","sinceMarkerMs":3120,
 "changes":[{"path":"value","before":"2097712","after":"2097728"}]}
```

`before` is `null` for the first reading. Endpoints are `ecarx:<function|customize|sensorEvent|sensorValue>:<id>`,
with `@<zone>` for zoned reads. At most 4000 read lines per capture; the drive step's speed-sign group may add 500 more (its
reserve), and `probe:driveDropped` is always written.

Two probe endpoints record what the app itself did during the turn-signal, AC-limit and drive steps (0.3.0, 0.4.0, 0.5.0). They are `read` lines, not
markers, so they never look like a step start or end:

- `probe:backgroundWatch`: `countdown` (10 s before the service starts), `on` (the service confirmed it runs in the
  foreground), `off: switch`, `off: step ended`, `off: time limit`, `off: service stopped` (the service ended
  on its own, not at its time limit), `failed: <error>`. Each countdown ends with at most one `off…` or `failed`
  (a countdown cancelled before `on` writes `off: switch` without an `on`).
- `probe:screen`: `shown` (step start), `hidden`, then on return `shown · N polls while hidden` (N counts the polls
  that ran while the app was hidden: it shows whether polling continued).

From 0.6.0 these two endpoints write at most 200 lines per step (a 30-minute step could otherwise write thousands). When
lines were left out, the last line (written when the step ends) is `<N> events not written; last watch state: <state>`.

The `off…` line of a step is written just after that step's end marker; its `sinceMarkerMs` is still counted from the
start marker. Sub-second skew between the start marker and these lines is possible.

Drive step only (0.5.0), more probe endpoints:

- `probe:driveDropped`: `<endpoints>/<changes>/<capped by MAX_READS>`, written once just before the end marker: how many
  endpoints hit their line limit (30, or 100 for the sign group), how many changes that dropped, and how many changes
  were not written because the capture was full.
- `probe:broadcasts`: `listening: [AUTONAVI_STANDARD_BROADCAST_SEND]` or `!<error>` at the start.
- `broadcast:<action>`: one line per map-app broadcast, `after` = `key=value; key=value` (keys sorted; plain numbers,
  booleans and text up to 200 characters; place, route and person keys and JSON values dropped; line cut at 300
  characters). At most 300 lines per step, counted against the 4000.
- `probe:broadcastDropped`: `<over the 300 or the 4000>/<identical repeats>`, only if any broadcast arrived.
- `probe:drivePoll` (0.10.3): `<values watched>/<slowest poll in ms>`, written once at the end, next to `probe:driveDropped`. The
  drive step watches every readable value (no cut at 3000; the sign, navigation and HUD names first, and all of them with the
  sign group's line limit and reserve), so this shows how slow a poll was. The slowest poll is measured on the elapsed clock.
  Not counted against the 4000.
- `probe:driveTap` (0.10.3): one line per "I just did" button the owner taps while the drive step runs, or after its time limit
  until the question is answered. `after` = the label (`Navigation started`, `Navigation ended`, `HUD: Standard`,
  `HUD: Dynamic`, `HUD: Navigation`, `Minimap shown`, `Arrows shown`, `Something else`), `before` is `null`, `stepId` is `drive`,
  `sinceMarkerMs` = ms since the step's start marker. It is a `read` line, never a marker, and a tap does not end the step. At
  most 200 per step; not counted against the 4000, so one is written even when the capture is full.

**`end`**, last line: `reads`, `markers`, `errors` (sections not `ok`), `durationMs`.

## What is never recorded

VIN, location, serial numbers, MAC addresses, account or phone data, public IP addresses, camera images.
Constants whose names mention VIN, serial, phone, account, user, name, address, location, GPS, MAC, IMEI, ICCID or
plate are listed with their ID, but the car is never asked for their values.
