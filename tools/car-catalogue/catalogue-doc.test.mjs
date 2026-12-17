// Run: node --test tools/car-catalogue/catalogue-doc.test.mjs
// The support-check sentence in the catalogue follows the probe's stoppedBy field (0.4.0), and older captures still work.
import {test} from 'node:test';
import assert from 'node:assert/strict';
import {execFileSync} from 'node:child_process';
import {mkdtempSync, readFileSync, writeFileSync} from 'node:fs';
import {tmpdir} from 'node:os';
import {join, dirname} from 'node:path';
import {fileURLToPath} from 'node:url';

const script = join(dirname(fileURLToPath(import.meta.url)), 'catalogue-doc.mjs');

function docFor(supported, extra = [], more = {}) {
  const dir = mkdtempSync(join(tmpdir(), 'catdoc-'));
  const lines = [
    {type: 'session', at: 1760000000000, appVersion: '0.4.0'},
    {type: 'probe', section: 'platform', data: {displayId: 'x'}},
    {type: 'probe', section: 'catalogue', data: {classCount: 1, ecarxJars: ['a.jar']},
      detail: {constants: {'com.ecarx.IFeature': {SETTING_FUNC_A: '0x20000001', SETTING_FUNC_B: '0x20000002', ...more}}, methods: {}}},
    {type: 'probe', section: 'supported', data: {listed: 10, checked: 7, readable: 7, elapsedMs: 5, supportAnswers: {active: 7}, ...supported}},
    ...extra,
  ];
  writeFileSync(join(dir, 'in.jsonl'), lines.map(l => JSON.stringify(l)).join('\n'));
  execFileSync(process.execPath, [script, join(dir, 'in.jsonl'), join(dir, 'out.md')]);
  return readFileSync(join(dir, 'out.md'), 'utf8');
}

test('stopped by time', () => {
  const doc = docFor({stoppedEarly: true, stoppedBy: 'time'});
  assert.match(doc, /stopped at its 60 s time limit, so 3 IDs were not checked/);
  assert.doesNotMatch(doc, /value cap/);
});

test('stopped by the ceiling', () => {
  const doc = docFor({stoppedEarly: true, stoppedBy: 'ceiling'});
  assert.match(doc, /stopped at its memory ceiling of stored values, so 3 IDs were not checked/);
});

test('not stopped: no warning', () => {
  const doc = docFor({stoppedEarly: false, checked: 10});
  assert.doesNotMatch(doc, /were not checked/);
  assert.doesNotMatch(doc, /stopped/);
});

test('older capture with stoppedEarly only', () => {
  const doc = docFor({stoppedEarly: true});
  assert.match(doc, /It stopped early .* so 3 IDs were not checked/);
});

// Probe 0.6.0: an Explore run that hit its time limit can be answered late. The late marker names the run it belongs
// to; it must not become a second, empty run.
function exploreMarkers(end) {
  const change = {type: 'read', at: 1, endpoint: 'ecarx:function:0x20000001', stepId: 'explore', sinceMarkerMs: 5000,
    changes: [{path: 'value', before: '0', after: '1'}]};
  const m = (answer, extra = {}) => ({type: 'marker', at: 1, stepId: 'explore', stepIndex: 6, answer, ...extra});
  return [m('started', {limitMs: 180000}), change, ...end];
}

test('late explore answer labels its own run', () => {
  const m = (answer, extra = {}) => ({type: 'marker', at: 2, stepId: 'explore', stepIndex: 6, answer, ...extra});
  const doc = docFor({}, exploreMarkers([m('timeout'), m('Lights', {late: true})]));
  assert.match(doc, /\*\*Run 1: Lights\*\*/);
  assert.doesNotMatch(doc, /Run 2/);
  assert.doesNotMatch(doc, /Run 1: timeout/);
  assert.match(doc, /Explore:\*\* 1 runs/);
});

test('explore run that timed out and was never answered keeps the label timeout', () => {
  const m = (answer) => ({type: 'marker', at: 2, stepId: 'explore', stepIndex: 6, answer});
  const doc = docFor({}, exploreMarkers([m('timeout')]));
  assert.match(doc, /\*\*Run 1: timeout\*\*/);
  assert.match(doc, /Explore:\*\* 1 runs/);
});

test('late marker with no run before it is ignored, not a new run', () => {
  const m = (answer, extra = {}) => ({type: 'marker', at: 2, stepId: 'explore', stepIndex: 6, answer, ...extra});
  const doc = docFor({}, [m('Lights', {late: true})]);
  assert.doesNotMatch(doc, /Run 1/);
  assert.match(doc, /No Explore runs/);
});

// Probe 0.10.3: the drive step's "I just did" taps and its poll line are read lines on probe: endpoints. They are read
// without failing and are never a car value, in any step.
test('drive taps and probe lines are never listed as car values', () => {
  const read = (endpoint, stepId, before, after) => ({type: 'read', at: 3, endpoint, stepId, sinceMarkerMs: 40000,
    changes: [{path: 'value', before, after}]});
  const m = (stepId, stepIndex, answer) => ({type: 'marker', at: 3, stepId, stepIndex, answer});
  const doc = docFor({}, [
    m('drive', 7, 'started'),
    read('probe:driveTap', 'drive', null, 'Navigation started'),
    read('ecarx:function:0x20000001', 'drive', '0', '1'),
    read('probe:driveTap', 'drive', null, 'HUD: Dynamic'),
    read('probe:driveDropped', 'drive', null, '0/0/0'),
    read('probe:drivePoll', 'drive', null, '3529/2100'),
    m('drive', 7, 'Skipped'),
    m('explore', 6, 'started'),
    read('probe:screen', 'explore', 'shown', 'hidden'),
    read('ecarx:function:0x20000002', 'explore', '0', '1'),
    m('explore', 6, 'Lights'),
  ]);
  assert.doesNotMatch(doc, /probe:/);
  assert.doesNotMatch(doc, /Navigation started|HUD: Dynamic|3529\/2100/);
  assert.match(doc, /\| SETTING_FUNC_A \|.*\| drive \|/);
  assert.match(doc, /\*\*Run 1: Lights\*\* — 1 changes/);
});

// Probe 0.19.0 raw capture: its lines are read lines on probe:raw* endpoints. A capture without them gives the old document.
const rawLine = (name, obj) => ({type: 'read', at: 5, endpoint: 'probe:' + name, stepId: 'rawCapture', sinceMarkerMs: 10,
  changes: [{path: 'value', before: null, after: JSON.stringify(obj)}]});
const rawFixture = () => [
  rawLine('rawKeys', {from: 0, keys: ['ecarx:function:0x20000001', 'push:onFunctionChange:0x20000002@0x80000000', 'ecarx:function:0x20000003']}),
  rawLine('rawDiscovery', {kind: 'zones', rows: [[0, 'z:n:2:[0x80000000,0x00000001]']]}),
  rawLine('rawDiscovery', {kind: 'bytes', rows: [[2, 'y:12:#a1b2c3d4']]}),
  rawLine('rawSnap', [[0, 'f:1.4E-45/0x00000001'], [2, 'y:12:#a1b2c3d4']]),
  rawLine('rawBatch', {t0: 1, kmh: '0', r: [[5, 0, 'f:2.8E-45/0x00000002'], [9, 1, 'i:7', 3, 'p'], [12, 1, 'i:8', 'p']]}),
  rawLine('rawListen', {sensors: {status: 'registered'}, queue: 20000}),
  rawLine('rawSignal', {status: 'present'}),
];

test('capture without raw lines has no raw sections', () => {
  const doc = docFor({stoppedEarly: false, checked: 10});
  assert.doesNotMatch(doc, /Raw capture|## 7\./);
  assert.match(doc, /## 6\. Methods the library offers[\s\S]*\n$/);
});

test('raw lines: per-id columns and the new sections', () => {
  const doc = docFor({stoppedEarly: false, checked: 10}, rawFixture());
  for (const h of ['## 7. Raw capture', '## 8. Listeners', '## 9. car_signal discovery', '## 10. Bytes ids', '## 11. Privacy filter']) {
    assert.ok(doc.includes(h), h);
  }
  assert.match(doc, /\| IFeature\.SETTING_FUNC_A \| `0x20000001` \| float \| no value \(bits 0x1\) \/ raw int 2 \| no \| 0x80000000, 0x00000001 \| +\|/);
  assert.match(doc, /\| IFeature\.SETTING_FUNC_B \| `0x20000002` \| int \| i:7 \/ i:8 \| yes \(4\) \| 0x80000000 \|/);
  assert.match(doc, /ecarx:function:0x20000003` \| y:12:#a1b2c3d4/);
  assert.match(doc, /"queue":20000/);
});

test('privacy section lists the freed and the newly blocked names', () => {
  const doc = docFor({}, rawFixture(), {HVAC_FUNC_AUTO_SEAT_VENTILATION: '0x10050300', SETTING_FUNC_PIN_TO_DRIVE: '0x2C040C00', SETTING_FUNC_USER_X: '0x20000009'});
  assert.match(doc, /\*\*1 freed\*\*.*\*\*1 newly blocked\*\*/);
  assert.match(doc, /Freed: IFeature\.HVAC_FUNC_AUTO_SEAT_VENTILATION/);
  assert.match(doc, /Newly blocked: IFeature\.SETTING_FUNC_PIN_TO_DRIVE/);
});
