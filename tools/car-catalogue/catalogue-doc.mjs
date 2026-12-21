// Turns a full car-probe capture (car-probe-v1 JSONL, profile "full") into a readable catalogue of every ECARX
// reading the car lists, marking the ones the probe read, the car's own support answers (probe 0.2.0 and later) and
// what changed during the Explore runs. Names and IDs only come from the car's own adaptapi classes; nothing here
// calls the car.
// Run: node tools/car-catalogue/catalogue-doc.mjs <full capture .jsonl> "reports/Car readings catalogue.md"
import {readFileSync, writeFileSync} from 'node:fs';

const [input, output] = process.argv.slice(2);
if (!input || !output) {
  console.error('usage: node catalogue-doc.mjs <full capture .jsonl> <output .md>');
  process.exit(1);
}
const lines = readFileSync(input, 'utf8').split(/\r?\n/).filter(Boolean).map(l => JSON.parse(l));
const session = lines.find(l => l.type === 'session');
const section = name => lines.find(l => l.type === 'probe' && l.section === name);
const platform = section('platform')?.data ?? {};
const vehicle = section('vehicle')?.data ?? {};
const catalogue = section('catalogue');
if (!catalogue?.detail?.constants) {
  console.error('No catalogue detail: send the "full" capture, not the summary.');
  process.exit(1);
}
const {constants, methods} = catalogue.detail;

// Sensor and function IDs are separate number spaces (0x00200200 is both SENSOR_TYPE_GEAR and a CarInfo constant),
// so every map is keyed by space + ID: "s:" sensor, "f:" function, "i:" car info (never read).
const HEX = /(0x[0-9A-F]{8})/;
const spaceOfEndpoint = ep => (/:sensor(Event|Value):/.test(ep) ? 's' : 'f');
const keyOfEndpoint = ep => {
  const m = HEX.exec(ep);
  return m && /^ecarx:/.test(ep) ? `${spaceOfEndpoint(ep)}:${m[1]}` : null;
};
const keyOfConstant = (name, id) =>
  `${name.startsWith('SENSOR_TYPE_') ? 's' : /_INFO_|^FLT_INFO|^CONFIG_INFO/.test(name) ? 'i' : 'f'}:${id}`;
const zoneOf = ep => /@(0x[0-9A-F]{8})$/.exec(ep)?.[1];

// What the probe read from its allow-list and the charging candidates (one-shot values)
const read = new Map(); // key -> [{how, value, label}]
const add = (key, entry) => read.set(key, [...(read.get(key) ?? []), entry]);
for (const [label, v] of Object.entries(vehicle.values ?? {})) {
  const key = keyOfEndpoint(v.endpoint);
  if (key) add(key, {how: /:(\w+):0x/.exec(v.endpoint)[1] + (zoneOf(v.endpoint) ? ' zone ' + zoneOf(v.endpoint) : ''),
    value: v.error ? '!' + v.error : v.value, label});
}
for (const c of catalogue.data.chargeCandidates ?? []) {
  add('f:' + c.id, {how: 'function', value: c.function, label: c.name});
  add('f:' + c.id, {how: 'customize', value: c.customize, label: c.name});
}

// The support check (probe 0.2.0 and later): the car's own answer per ID, and one read of each supported one
const supportedSection = section('supported');
const support = new Map(); // key -> {support, values}
for (const row of supportedSection?.detail?.readings ?? []) {
  support.set(`${row.name.includes('.SENSOR_TYPE_') ? 's' : 'f'}:${row.id}`, row);
}
const saysSupported = answer => !/false|notavailable|not_available|unsupported|error|^!|^$/i.test(String(answer));

// Guided-step changes, and Explore runs labelled with what the owner said they used
const changedIn = new Map(); // key -> Set of step ids
const exploreRuns = []; // {label, changes: [{key, endpoint, before, after, at}]}
{
  let pending = [];
  for (const l of lines) {
    // The probe's own lines (probe:driveTap, probe:drivePoll, probe:screen, …) are notes about the run, never car values
    if (l.type === 'read' && String(l.endpoint).startsWith('probe:')) continue;
    if (l.type === 'read' && l.changes?.some(ch => ch.before !== null)) {
      const key = keyOfEndpoint(l.endpoint);
      if (key && l.stepId !== 'explore') changedIn.set(key, new Set([...(changedIn.get(key) ?? []), l.stepId]));
      if (l.stepId === 'explore') {
        for (const ch of l.changes) pending.push({key, endpoint: l.endpoint, before: ch.before, after: ch.after, at: l.sinceMarkerMs});
      }
    }
    if (l.type === 'marker' && l.stepId === 'explore' && l.answer !== 'started') {
      if (l.late) {
        // Probe 0.6.0: an answer given after the time limit ended the run. It names that run (the one labelled
        // "timeout" just before it); it is not a run of its own.
        const last = exploreRuns[exploreRuns.length - 1];
        if (last && last.label === 'timeout') last.label = l.answer;
        continue;
      }
      exploreRuns.push({label: l.answer, changes: pending});
      pending = [];
    }
  }
}
// Noise: a measured number (sensor value or float) whose every change is a step of 1 or less (steering-angle jitter,
// temperatures ticking 31 ↔ 32), or anything that changes during runs with three or more different labels. It's
// listed as noise, not as an effect of the control. Brake depth (0 → 13) stays.
const labelsPerKey = new Map();
const bigStep = new Set();
for (const run of exploreRuns) for (const c of run.changes) {
  if (!c.key) continue;
  labelsPerKey.set(c.key, new Set([...(labelsPerKey.get(c.key) ?? []), run.label]));
  const measured = /:(sensorValue|customize):/.test(c.endpoint);
  if (!measured || !(Math.abs(Number(c.after) - Number(c.before)) <= 1)) bigStep.add(c.key);
}
const noise = new Set([...labelsPerKey].filter(([k, s]) => s.size >= 3 || !bigStep.has(k)).map(([k]) => k));
const seenWith = new Map(); // key -> Set of labels (noise excluded)
for (const run of exploreRuns) for (const c of run.changes) {
  if (c.key && !noise.has(c.key)) seenWith.set(c.key, new Set([...(seenWith.get(c.key) ?? []), run.label]));
}

const AREAS = {
  IVehicle: 'Vehicle settings and states (general)', ISeat: 'Seats', IADAS: 'Driver assistance (ADAS)',
  IHvac: 'Climate (HVAC)', ISensor: 'Sensors (speed, gear, acceleration, steering…)', IDriveMode: 'Drive modes',
  IBcm: 'Body control (doors, lights, windows, locks)', IAmbienceLight: 'Ambient lighting', ICharging: 'Charging',
  IPAS: 'Parking assist and cameras', ILamp: 'Lamps', IAudio: 'Audio', ISafety: 'Safety', INotify: 'Notifications',
  ICarInfo: 'Fixed car facts (configuration, capacities)', INavigation: 'Navigation', IHUD: 'Head-up display',
  IDayMode: 'Day and night mode', ISettings: 'Settings', ISceneMode: 'Scene modes', IHybrid: 'Hybrid',
  IPartInfos: 'Part information', ITripData: 'Trip data', IFragrance: 'Fragrance', IUnits: 'Display units',
  IWpc: 'Wireless phone charger', ISatellite: 'Satellite', IClimateInteraction: 'Climate interaction',
  IVendorFuncs: 'Vendor functions',
};
const isId = name => /(^|_)FUNC_|^SENSOR_TYPE_|_INFO_|^FLT_INFO|^CONFIG_INFO/.test(name);
const shortClass = c => c.replace(/^com\.ecarx\.xui\.adaptapi\./, '');
const leaf = c => c.split('.').pop();
const plain = name => name.replace(/^.*?(FUNC|SENSOR_TYPE|INFO)_/, '').replace(/_/g, ' ').toLowerCase();
const cell = s => String(s).replace(/\\/g, '\\\\').replace(/\|/g, '\\|');

// Readings (IDs) per class, and value constants per class
const idClasses = [];
const valueClasses = [];
let idCount = 0;
let valueCount = 0;
for (const cls of Object.keys(constants).sort()) {
  const entries = Object.entries(constants[cls]).sort((a, b) => a[0].localeCompare(b[0]));
  const ids = entries.filter(([k]) => isId(k));
  const values = entries.filter(([k]) => !isId(k));
  if (ids.length) idClasses.push([cls, ids]);
  if (values.length) valueClasses.push([cls, values]);
  idCount += ids.length;
  valueCount += values.length;
}
idClasses.sort((a, b) => b[1].length - a[1].length || a[0].localeCompare(b[0]));
const nameOf = new Map(); // key -> "Class.NAME"
for (const [cls, ids] of idClasses) for (const [k, v] of ids) {
  const key = keyOfConstant(k, v);
  if (!nameOf.has(key)) nameOf.set(key, `${leaf(cls)}.${k}`);
}
const valueName = new Map();
for (const [cls, values] of valueClasses) for (const [k, v] of values) valueName.set(v, [...(valueName.get(v) ?? []), `${leaf(cls)}.${k}`]);
const hex8 = n => '0x' + (n >>> 0).toString(16).toUpperCase().padStart(8, '0');
function means(value) {
  if (value === '255') return 'not available (255)';
  if (value === '1.4E-45') return 'raw 1 read as a float: no real value';
  if (value === '-1') return 'not available (-1)';
  const n = Number(value);
  if (!Number.isInteger(n) || Math.abs(n) < 0x10000) return '';
  const names = valueName.get(hex8(n));
  return names ? names.slice(0, 2).join(' or ') : hex8(n);
}
const nameOfEndpoint = ep => {
  const key = keyOfEndpoint(ep);
  if (!key) return ep;
  const zone = zoneOf(ep);
  return (nameOf.get(key) ?? ep) + (zone && zone !== '0x80000000' ? ` (zone ${zone})` : '') + (ep.includes(':customize:') ? ' (float)' : '');
};
const supportedValues = key => {
  const row = support.get(key);
  if (!row || !saysSupported(row.support)) return '';
  return Object.entries(row.values ?? {}).filter(([, v]) => !String(v).startsWith('!'))
    .map(([ep, v]) => {
      const zone = zoneOf(ep);
      const how = ep.includes(':customize:') ? 'float' : zone ? 'zone ' + zone : '';
      return (how ? how + ' ' : '') + v;
    }).join('; ');
};

const out = [];
out.push('# Car readings catalogue (Zeekr 7X)', '');
out.push(`Every ECARX reading this car's head unit lists, made from the full probe capture of ${new Date(session.at).toISOString().slice(0, 10)}`
  + ` (probe ${session.appVersion}, firmware \`${platform.displayId}\`). Generated by \`tools/car-catalogue/catalogue-doc.mjs\`; don't edit by hand.`, '');
out.push('## What this is, and what it is not', '');
out.push(`- The car's ECARX library (\`${(catalogue.data.ecarxJars ?? []).join(', ')}\`) has ${catalogue.data.classCount} classes. `
  + `The probe listed the names and IDs in them without calling anything: **${idCount} reading IDs** and ${valueCount} value meanings, ${idCount + valueCount} constants in all.`);
out.push('- The library is shared across ECARX cars (Geely, Lynk & Co, Zeekr, Proton…), so a name here is not proof the 7X has the feature.');
// Probe 0.4.0 says why the support check stopped (stoppedBy: time | ceiling); older captures only have stoppedEarly
const stopNote = s => {
  if (!s.stoppedEarly) return '';
  const missed = `${s.listed - s.checked} IDs were not checked** (their Supported cell is empty)`;
  if (s.stoppedBy === 'time') return `. **It stopped at its 60 s time limit, so ${missed}`;
  if (s.stoppedBy === 'ceiling') return `. **It stopped at its memory ceiling of stored values, so ${missed}`;
  return `. **It stopped early (the 0.2 value cap or its time limit), so ${missed}`;
};
if (supportedSection) {
  const s = supportedSection.data;
  const answers = Object.entries(s.supportAnswers ?? {}).map(([k, v]) => `\`${k}\` ${v}`).join(', ');
  out.push(`- **Support check:** the probe asked the car about ${s.checked} of ${s.listed} IDs (\`isFunctionSupported\` / `
    + `\`isSensorSupported\`) and read each supported one once: ${s.readable} values in ${s.elapsedMs} ms`
    + `${stopNote(s)}. `
    + `The car's answers: ${answers}. \`active\` and \`notactive\` both mean the car has the function (on or off right now); `
    + 'only `notavailable` means it doesn\'t. A supported ID can still read 255 ("not available") while parked.');
} else {
  out.push('- This capture predates the probe\'s support check (0.2.0), so the **Supported** column is empty.');
}
if (exploreRuns.length) {
  out.push(`- **Explore:** ${exploreRuns.length} runs, each labelled with the control you used (section 2). `
    + `${noise.size} values changed on their own across runs (noise) and are left out of "Seen with".`);
}
out.push('- **Meaning (from the name)** is the constant\'s own name in plain words, not a verified description. '
  + 'Measured meanings are in sections 1 and 2 and in `reports/Car probe first run.md`.');
out.push('- Write methods exist in the library (listed at the end). The probe never calls them, and its tests fail the build if it tries.', '');

out.push('## 1. The probe\'s allow-listed readings', '');
out.push('Read once while parked in P, not charging. "Means" decodes large values with the car\'s own value names.', '');
out.push('| Name in the car\'s catalogue | ID | How read | Value | Means | Changed during |');
out.push('|---|---|---|---|---|---|');
const seenRows = new Set();
for (const [key, reads] of read) {
  for (const r of reads) {
    const row = `${key} ${r.how.replace(' zone 0x80000000', '')} ${r.value}`; // the charge candidates repeat a signal read without the zone
    if (seenRows.has(row)) continue;
    seenRows.add(row);
    const steps = changedIn.has(key) ? [...changedIn.get(key)].join(', ') : '';
    out.push(`| ${cell(nameOf.get(key) ?? r.label)} | \`${key.slice(2)}\` | ${r.how} | ${cell(r.value)} | ${cell(means(r.value))} | ${steps} |`);
  }
}
out.push('');

out.push('## 2. Explore: what changed with each control', '');
if (!exploreRuns.length) {
  out.push('No Explore runs in this capture.', '');
} else {
  out.push('Each run: you started watching, used one control, and named it. Noise (values that change on their own) is left out.', '');
  exploreRuns.forEach((run, i) => {
    const real = run.changes.filter(c => !c.key || !noise.has(c.key));
    out.push(`**Run ${i + 1}: ${run.label}** — ${real.length ? real.length + ' changes' : 'nothing changed'}`, '');
    if (real.length) {
      out.push('| After | Reading | Before → after | Means |', '|---|---|---|---|');
      for (const c of real) {
        out.push(`| ${(c.at / 1000).toFixed(1)} s | ${cell(nameOfEndpoint(c.endpoint))} | ${cell(c.before)} → ${cell(c.after)} | ${cell(means(c.after))} |`);
      }
      out.push('');
    }
  });
  out.push(`Noise, left out above: ${[...noise].map(k => '`' + (nameOf.get(k) ?? k) + '`').join(', ') || 'none'}.`, '');
}

out.push('## 3. How a reading is read', '');
out.push('The car exposes three managers. Only their getters and support queries are used:', '');
for (const [k, list] of Object.entries(methods)) {
  const getters = list.filter(m => /^(get|is)/.test(m) && !/^getinstance/.test(m));
  out.push(`- **${k.split(' ')[0]}** (\`${k.split(' ')[1]}\`): ${getters.map(m => '`' + m + '`').join(', ')}`);
}
out.push('', '- Function readings (`IVehicle`, `IBcm`, `ICharging`…) are read with `getFunctionValue(id)` or, per zone (door, seat), '
  + '`getFunctionValue(id, zone)`; float values with `getCustomizeFunctionValue`.');
out.push('- Sensor readings (`ISensor.SENSOR_TYPE_*`) are read with `getSensorEvent(id)` (states such as gear) or `getSensorLatestValue(id)` (numbers such as speed).', '');

out.push('## 4. All reading IDs, by area', '');
out.push('| Area | Class | IDs | Supported | Read in steps |', '|---|---|---|---|---|');
for (const [cls, ids] of idClasses) {
  const keys = ids.map(([k, v]) => keyOfConstant(k, v));
  const sup = keys.filter(k => support.has(k) && saysSupported(support.get(k).support)).length;
  const seen = keys.filter(k => changedIn.has(k) || seenWith.has(k)).length;
  out.push(`| ${AREAS[leaf(cls)] ?? leaf(cls)} | [\`${leaf(cls)}\`](#${leaf(cls).toLowerCase().replace(/[^a-z0-9]/g, '')}) | ${ids.length} | ${supportedSection ? sup : ''} | ${seen || ''} |`);
}
out.push('');
for (const [cls, ids] of idClasses) {
  out.push(`### ${leaf(cls)}`, '');
  out.push(`${AREAS[leaf(cls)] ?? ''}${AREAS[leaf(cls)] ? '. ' : ''}\`${shortClass(cls)}\`, ${ids.length} IDs.`, '');
  out.push('| Name | ID | Meaning (from the name) | Supported | Value | Seen with |', '|---|---|---|---|---|---|');
  for (const [k, v] of ids) {
    const key = keyOfConstant(k, v);
    const row = support.get(key);
    const sup = row ? (saysSupported(row.support) ? 'yes' : 'no') : '';
    const r = read.get(key);
    const value = supportedValues(key) || (r ? r.map(x => x.value).join(' / ') : '');
    const seen = [...(seenWith.get(key) ?? []), ...(changedIn.get(key) ?? [])];
    const label = noise.has(key) ? 'changes on its own' : [...new Set(seen)].join(', ');
    out.push(`| ${k} | \`${v}\` | ${cell(plain(k))} | ${sup} | ${cell(value)} | ${cell(label)} |`);
  }
  out.push('');
}

out.push('## 5. Value meanings, by class', '');
out.push('Constants that name a value rather than a reading (for example `ISensorEvent.GEAR_PARK` = `0x00200230`). '
  + 'They decode what a reading returns.', '');
for (const [cls, values] of valueClasses) {
  out.push(`<details><summary><code>${shortClass(cls)}</code> (${values.length})</summary>`, '');
  out.push(values.map(([k, v]) => `\`${k}\` = ${v}`).join(' · '), '', '</details>', '');
}

out.push('## 6. Methods the library offers', '');
out.push('Listed for completeness. **Write-like methods are marked and are never called by the probe.**', '');
for (const [k, list] of Object.entries(methods)) {
  out.push(`- **${k}**: ${list.map(m => '`' + m + '`').join(', ')}`);
}
out.push('');
// Raw capture (probe 0.19.0, step rawCapture): sections 7-11 exist only when the capture holds probe:raw* lines, so an older
// capture gives the same document as before.
const rawLines = lines.filter(l => l.type === 'read' && /^probe:raw/.test(String(l.endpoint)));
const rawOf = name => rawLines.filter(l => l.endpoint === 'probe:' + name).flatMap(l => {
  try { return [JSON.parse(l.changes?.[0]?.after)]; } catch { return []; }
});
if (rawLines.length) {
  const table = []; // the key table, rebuilt from the rawKeys chunks (a chunk the budget refused leaves a gap)
  for (const c of rawOf('rawKeys')) c.keys.forEach((k, i) => { table[c.from + i] = k; });
  const idOfKey = k => {
    const m = HEX.exec(k ?? '');
    if (!m) return null;
    const space = /^push:/.test(k) ? (/sensor/i.test(k.split(':')[1]) ? 's' : 'f') : spaceOfEndpoint(k);
    return `${space}:${m[1]}`;
  };
  const per = new Map(); // id key -> {types, values, pushed, zones, bytes}
  const slot = k => {
    const id = idOfKey(table[k]);
    if (!id) return null;
    if (!per.has(id)) per.set(id, {types: new Set(), values: new Set(), pushed: 0, zones: new Set(), bytes: new Set()});
    return per.get(id);
  };
  const see = (k, raw, pushed, n) => {
    const e = slot(k);
    if (!e) return;
    e.types.add(String(raw).slice(0, 1));
    if (e.values.size < 5) e.values.add(String(raw));
    if (/^[yxj]:/.test(raw)) e.bytes.add(String(raw));
    if (pushed) e.pushed += n ?? 1;
    const z = /@(0x[0-9A-F]{8})$/.exec(table[k] ?? '')?.[1];
    if (z) e.zones.add(z);
  };
  for (const c of rawOf('rawSnap')) for (const [k, raw] of c) see(k, raw, false);
  for (const c of rawOf('rawBatch')) for (const r of c.r) {
    const pushed = r.slice(3).includes('p');
    const n = r.slice(3).find(x => typeof x === 'number');
    see(r[1], r[2], pushed, n);
  }
  const discovered = {zones: [], bytes: [], supportedValues: [], array: [], group: [], mount: [], float2: []};
  for (const c of rawOf('rawDiscovery')) for (const [k, raw] of c.rows) {
    (discovered[c.kind] ??= []).push([table[k], raw]);
    if (c.kind === 'zones') {
      const e = slot(k);
      for (const z of raw.match(/0x[0-9A-F]{8}/g) ?? []) e?.zones.add(z);
    } else {
      see(k, raw, false);
    }
  }
  // Words a reader needs: a float with the raw-int bits is not a value.
  const rawMeans = raw => {
    const f = /^f:([^/]+)\/0x([0-9A-F]{8})$/.exec(raw);
    if (!f) return raw;
    const bits = parseInt(f[2], 16);
    if (bits === 1) return 'no value (bits 0x1)';
    if (bits > 1 && bits < 0x00800000) return `raw int ${bits}`;
    return raw;
  };
  const TYPES = {i: 'int', l: 'long', f: 'float', d: 'double', b: 'boolean', s: 'string', e: 'enum', o: 'object', y: 'bytes', x: 'bytes', j: 'bytes (json)', z: 'zones', '!': 'error'};
  const idName = key => nameOf.get(key) ?? key;

  out.push('', '## 7. Raw capture: every value seen', '');
  out.push(`${per.size} ids had a value in the raw capture. Values are in the probe's raw form (type tag, float bits); a float of bits 0x1 or a small `
    + 'raw int is shown as what it is. Up to 5 distinct values per id.', '');
  out.push('| Name | ID | Raw type | Distinct values (up to 5) | Pushed | Zones | Bytes |', '|---|---|---|---|---|---|---|');
  for (const [key, e] of [...per].sort((a, b) => a[0].localeCompare(b[0]))) {
    out.push(`| ${cell(idName(key))} | \`${key.slice(2)}\` | ${[...e.types].map(t => TYPES[t] ?? t).join(', ')} | `
      + `${cell([...e.values].map(rawMeans).join(' / '))} | ${e.pushed ? 'yes (' + e.pushed + ')' : 'no'} | ${[...e.zones].join(', ')} | `
      + `${e.bytes.size ? cell([...e.bytes][0]) : ''} |`);
  }
  out.push('');

  out.push('## 8. Listeners', '');
  const listens = rawOf('rawListen');
  if (!listens.length) out.push('No listener line in this capture.', '');
  for (const l of listens) {
    out.push('```json', JSON.stringify(l), '```', '');
  }

  out.push('## 9. car_signal discovery', '');
  const signals = rawOf('rawSignal');
  if (!signals.length) out.push('No car_signal line in this capture.', '');
  for (const l of signals) {
    out.push('```json', JSON.stringify(l), '```', '');
  }

  out.push('## 10. Bytes ids', '');
  const byteRows = discovered.bytes.filter(([k]) => k);
  if (!byteRows.length) out.push('No byte arrays were read.', '');
  else {
    out.push('| Key | Result |', '|---|---|');
    for (const [k, raw] of byteRows) out.push(`| \`${k}\` | ${cell(rawMeans(raw))} |`);
    out.push('');
  }

  out.push('## 11. Privacy filter: freed and blocked', '');
  const old = /(?:VIN|SERIAL|PHONE|ACCOUNT|USER|NAME|ADDRESS|LOCATION|GPS|LAT|LON|MAC|IMEI|ICCID|PLATE)/i;
  const WORDS = new Set(['VIN', 'SERIAL', 'SN', 'PHONE', 'ACCOUNT', 'USER', 'USERNAME', 'NAME', 'ADDRESS', 'LOCATION', 'GPS', 'GNSS', 'LAT',
    'LATITUDE', 'LON', 'LNG', 'LONGITUDE', 'MAC', 'IMEI', 'IMSI', 'ICCID', 'PLATE', 'PASSWORD', 'PIN', 'COORD', 'COORDS']);
  const EXACT = new Set(['SETTING_FUNC_EGOCAR_POSITION_CITY', 'SETTING_FUNC_NAVI_POSITION_OF_DEST_INFO_BC', 'SETTING_FUNC_HZN_PROF_LONG',
    'SETTING_FUNC_HZN_PROF_LONG_LR', 'SETTING_FUNC_MR_NAVI_ROUTE', 'SETTING_FUNC_NAVIGATION_ROUTE_INF', 'SETTING_FUNC_COMMUTING_ROUTES_INFO',
    'SETTING_FUNC_FAVORITE_ROUTE_INFO_UPDATE_INF', 'SETTING_FUNC_MEMORY_ROUTE_STATUS_INFO', 'SETTING_FUNC_CUSTOMER_INF']);
  const isPrivate = name => {
    if (EXACT.has(name)) return true;
    const words = name.toUpperCase().split('_');
    const other = words.some(w => WORDS.has(w) && w !== 'LAT' && w !== 'LON');
    const latLon = words.some(w => w === 'LAT' || w === 'LON');
    return other || (latLon && !words.includes('ACCELERATION'));
  };
  const freed = [];
  const blocked = [];
  for (const [cls, ids] of idClasses) for (const [k, v] of ids) {
    if (!/(^|_)FUNC_|^SENSOR_TYPE_/.test(k)) continue;
    if (old.test(k) && !isPrivate(k)) freed.push(`${leaf(cls)}.${k} \`${v}\``);
    if (!old.test(k) && isPrivate(k)) blocked.push(`${leaf(cls)}.${k} \`${v}\``);
  }
  out.push(`Whole-word filter against the old substring filter, on this capture's catalogue: **${freed.length} freed** (the old filter blocked them, `
    + `the new one reads them) and **${blocked.length} newly blocked**.`, '');
  out.push(`Freed: ${freed.join(', ') || 'none'}`, '', `Newly blocked: ${blocked.join(', ') || 'none'}`, '');
}

writeFileSync(output, out.join('\n'));
console.log(`wrote ${output}: ${idCount} reading IDs, ${valueCount} value meanings, ${support.size} support rows, `
  + `${exploreRuns.length} explore runs, ${noise.size} noisy values`);
