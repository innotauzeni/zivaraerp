// Builds two tiny test packages for checking xAPI and cmi5 support:
//   docs/samples/xapi-sample.zip  (Tin Can: tincan.xml + index.html)
//   docs/samples/cmi5-sample.zip  (cmi5: cmi5.xml + au/index.html)
// Each page reads the launch details the LMS adds to its address, sends statements to the LMS's record store,
// and has a button that sends "completed" — which should tick the lesson off in Zivara.
//   node scripts/samples/build-xapi-samples.mjs
import fs from 'node:fs';
import path from 'node:path';
import zlib from 'node:zlib';

const out = path.resolve('docs/samples');
fs.mkdirSync(out, { recursive: true });

function zip(files) {
  const parts = [], central = []; let offset = 0;
  for (const [name, content] of Object.entries(files)) {
    const data = Buffer.from(content), nameB = Buffer.from(name), crc = zlib.crc32(data);
    const h = Buffer.alloc(30); h.writeUInt32LE(0x04034b50, 0); h.writeUInt16LE(20, 4); h.writeUInt32LE(crc, 14); h.writeUInt32LE(data.length, 18); h.writeUInt32LE(data.length, 22); h.writeUInt16LE(nameB.length, 26);
    parts.push(h, nameB, data);
    const c = Buffer.alloc(46); c.writeUInt32LE(0x02014b50, 0); c.writeUInt16LE(20, 4); c.writeUInt16LE(20, 6); c.writeUInt32LE(crc, 16); c.writeUInt32LE(data.length, 20); c.writeUInt32LE(data.length, 24); c.writeUInt16LE(nameB.length, 28); c.writeUInt32LE(offset, 42);
    central.push(c, nameB); offset += 30 + nameB.length + data.length;
  }
  const cd = Buffer.concat(central), end = Buffer.alloc(22);
  end.writeUInt32LE(0x06054b50, 0); end.writeUInt16LE(Object.keys(files).length, 8); end.writeUInt16LE(Object.keys(files).length, 10); end.writeUInt32LE(cd.length, 12); end.writeUInt32LE(offset, 16);
  return Buffer.concat([...parts, cd, end]);
}

const style = `body{font:16px/1.5 system-ui,sans-serif;max-width:720px;margin:24px auto;padding:0 16px;color:#1f2433}
button{font:inherit;padding:10px 16px;border:0;border-radius:10px;background:#4f46e5;color:#fff;cursor:pointer}button:disabled{opacity:.5}
pre{background:#f1f5f9;padding:12px;border-radius:10px;white-space:pre-wrap;font-size:.85rem}.ok{color:#15803d}.bad{color:#b91c1c}`;

// ---------------------------------------------------------------- xAPI (Tin Can)
const XAPI_ACTIVITY = 'https://zivara.example/samples/xapi-water-cycle';
const xapiHtml = `<!DOCTYPE html><html lang="en"><head><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1">
<title>xAPI sample: the water cycle</title><style>${style}</style></head><body>
<h1>xAPI sample: the water cycle</h1>
<p id="who">Connecting…</p>
<p>Water evaporates from seas and lakes, condenses into clouds, falls as precipitation and collects again. This page is a test lesson that reports to the LMS with xAPI.</p>
<button id="done" disabled>I've finished: send "completed"</button>
<pre id="log"></pre>
<script>
var q = new URLSearchParams(location.search);
var endpoint = (q.get('endpoint') || '').replace(/\\/?$/, '/');
var auth = q.get('auth');
var actor = null; try { actor = JSON.parse(q.get('actor')); } catch (e) {}
var registration = q.get('registration');
var activity = q.get('activity_id') || '${XAPI_ACTIVITY}';
function log(m, cls) { var p = document.getElementById('log'); p.innerHTML += (cls ? '<span class="' + cls + '">' : '') + m + (cls ? '</span>' : '') + '\\n'; }
function send(verb, extra) {
  var st = { actor: actor, verb: { id: 'http://adlnet.gov/expapi/verbs/' + verb, display: { 'en-US': verb } },
    object: { id: activity, objectType: 'Activity', definition: { name: { 'en-US': 'xAPI sample: the water cycle' } } } };
  if (registration) st.context = { registration: registration };
  for (var k in (extra || {})) st[k] = extra[k];
  return fetch(endpoint + 'statements', { method: 'POST', headers: { 'Content-Type': 'application/json', 'Authorization': auth, 'X-Experience-API-Version': '1.0.3' }, body: JSON.stringify(st) })
    .then(function (r) { log(verb + ' → HTTP ' + r.status, r.ok ? 'ok' : 'bad'); return r.ok; });
}
if (!endpoint || !auth || !actor) {
  document.getElementById('who').textContent = 'Opened outside an LMS: no xAPI launch details in the address.';
} else {
  document.getElementById('who').textContent = 'Learner: ' + (actor.name || actor.mbox || 'unknown') + ' · reporting to ' + endpoint;
  send('experienced').then(function () { document.getElementById('done').disabled = false; });
}
document.getElementById('done').onclick = function () {
  this.disabled = true;
  send('completed', { result: { completion: true, success: true, score: { scaled: 1 } } }).then(function (ok) { if (ok) log('Done: the lesson should now show as completed.', 'ok'); });
};
</script></body></html>`;
const tincan = `<?xml version="1.0" encoding="utf-8"?>
<tincan xmlns="http://projecttincan.com/tincan.xsd">
  <activities>
    <activity id="${XAPI_ACTIVITY}" type="http://adlnet.gov/expapi/activities/course">
      <name>xAPI sample: the water cycle</name>
      <description lang="en-US">A tiny test lesson that reports with xAPI.</description>
      <launch lang="en-US">index.html</launch>
    </activity>
  </activities>
</tincan>
`;

// ---------------------------------------------------------------- cmi5
const COURSE_ID = 'https://zivara.example/samples/cmi5-course';
const AU_ID = 'https://zivara.example/samples/cmi5-au-photosynthesis';
const cmi5Html = `<!DOCTYPE html><html lang="en"><head><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1">
<title>cmi5 sample: photosynthesis</title><style>${style}</style></head><body>
<h1>cmi5 sample: photosynthesis</h1>
<p id="who">Connecting…</p>
<p>Plants use light energy, water and carbon dioxide to make glucose and oxygen. This page is a test assignable unit (AU) that follows the cmi5 launch steps.</p>
<button id="done" disabled>I've finished: send "completed"</button>
<pre id="log"></pre>
<script>
var q = new URLSearchParams(location.search);
var endpoint = (q.get('endpoint') || '').replace(/\\/?$/, '/');
var fetchUrl = q.get('fetch');
var actor = null; try { actor = JSON.parse(q.get('actor')); } catch (e) {}
var registration = q.get('registration');
var activity = q.get('activityId') || '${AU_ID}';
var auth = null, sessionId = null;
function log(m, cls) { var p = document.getElementById('log'); p.innerHTML += (cls ? '<span class="' + cls + '">' : '') + m + (cls ? '</span>' : '') + '\\n'; }
function xapi(method, path, body) {
  return fetch(endpoint + path, { method: method, headers: { 'Content-Type': 'application/json', 'Authorization': auth, 'X-Experience-API-Version': '1.0.3' }, body: body ? JSON.stringify(body) : undefined });
}
function send(verbId, word, result) {
  var ctx = { registration: registration, contextActivities: { category: [{ id: 'https://w3id.org/xapi/cmi5/context/categories/cmi5' }] },
    extensions: { 'https://w3id.org/xapi/cmi5/context/extensions/sessionid': sessionId } };
  var st = { actor: actor, verb: { id: verbId, display: { 'en-US': word } }, object: { id: activity, objectType: 'Activity' }, context: ctx };
  if (result) st.result = result;
  return xapi('POST', 'statements', st).then(function (r) { log(word + ' → HTTP ' + r.status, r.ok ? 'ok' : 'bad'); return r.ok; });
}
if (!endpoint || !fetchUrl || !actor) {
  document.getElementById('who').textContent = 'Opened outside an LMS: no cmi5 launch details in the address.';
} else {
  document.getElementById('who').textContent = 'Learner: ' + (actor.name || (actor.account && actor.account.name) || 'unknown');
  fetch(fetchUrl, { method: 'POST' }).then(function (r) { return r.json(); }).then(function (t) {
    auth = 'Basic ' + t['auth-token']; log('fetch → got the auth token', 'ok');
    return xapi('GET', 'activities/state?activityId=' + encodeURIComponent(activity) + '&agent=' + encodeURIComponent(JSON.stringify(actor)) + '&registration=' + registration + '&stateId=LMS.LaunchData');
  }).then(function (r) { return r.ok ? r.json() : {}; }).then(function (ld) {
    log('LMS.LaunchData → launchMode ' + (ld.launchMode || '?') + ', moveOn ' + (ld.moveOn || '?'), ld.launchMode ? 'ok' : 'bad');
    sessionId = (ld.contextTemplate && ld.contextTemplate.extensions && ld.contextTemplate.extensions['https://w3id.org/xapi/cmi5/context/extensions/sessionid']) || String(Date.now());
    return send('http://adlnet.gov/expapi/verbs/initialized', 'initialized');
  }).then(function () { document.getElementById('done').disabled = false; })
    .catch(function (e) { log('Launch failed: ' + e, 'bad'); });
}
document.getElementById('done').onclick = function () {
  this.disabled = true;
  send('http://adlnet.gov/expapi/verbs/completed', 'completed', { completion: true, duration: 'PT1M' })
    .then(function () { return send('http://adlnet.gov/expapi/verbs/terminated', 'terminated', { duration: 'PT1M' }); })
    .then(function (ok) { if (ok) log('Done: the lesson should now show as completed.', 'ok'); });
};
</script></body></html>`;
const cmi5Xml = `<?xml version="1.0" encoding="utf-8"?>
<courseStructure xmlns="https://w3id.org/xapi/profiles/cmi5/v1/CourseStructure.xsd">
  <course id="${COURSE_ID}">
    <title><langstring lang="en-US">cmi5 sample course</langstring></title>
    <description><langstring lang="en-US">A one-AU test course.</langstring></description>
  </course>
  <au id="${AU_ID}" moveOn="Completed" launchMethod="AnyWindow">
    <title><langstring lang="en-US">cmi5 sample: photosynthesis</langstring></title>
    <description><langstring lang="en-US">A tiny test AU.</langstring></description>
    <url>au/index.html</url>
  </au>
</courseStructure>
`;

fs.writeFileSync(path.join(out, 'xapi-sample.zip'), zip({ 'tincan.xml': tincan, 'index.html': xapiHtml }));
fs.writeFileSync(path.join(out, 'cmi5-sample.zip'), zip({ 'cmi5.xml': cmi5Xml, 'au/index.html': cmi5Html }));
console.log('Wrote docs/samples/xapi-sample.zip and docs/samples/cmi5-sample.zip');
