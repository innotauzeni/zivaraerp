#!/usr/bin/env node
// Seeds demo data for "Masarakufa High School" through the public REST API (no direct DB writes).
//
//   node scripts/seed/masarakufa-seed.mjs
//
// Env: API_BASE (default http://localhost:8082), SEED_PASSWORD (default Masarakufa2025!),
//      ADMIN_EMAIL / ADMIN_PASSWORD (default: ADMIN_BOOTSTRAP_* from ../../.env).
// Safe to re-run: it stops if the school organisation already exists.
import { readFileSync, existsSync } from 'node:fs';
import { deflateSync } from 'node:zlib';
import { dirname, join } from 'node:path';
import { fileURLToPath } from 'node:url';
import { SCHOOL, CATEGORIES, SUBJECTS, INSTRUCTORS, FIRST_NAMES, SURNAMES, REVIEW_TEXTS } from './masarakufa-data.mjs';

const ROOT = join(dirname(fileURLToPath(import.meta.url)), '..', '..');
const env = loadEnv(join(ROOT, '.env'));
const API = (process.env.API_BASE || 'http://localhost:8082').replace(/\/$/, '');
const PASSWORD = process.env.SEED_PASSWORD || 'Masarakufa2025!';
const ADMIN_EMAIL = process.env.ADMIN_EMAIL || env.ADMIN_BOOTSTRAP_EMAIL;
const ADMIN_PASSWORD = process.env.ADMIN_PASSWORD || env.ADMIN_BOOTSTRAP_PASSWORD;
const STUDENT_COUNT = 120;
const PUBLIC_LEARNERS = 15;
const SEATS = 150;

// ---------------------------------------------------------------- helpers
function loadEnv(file) {
  if (!existsSync(file)) return {};
  return Object.fromEntries(readFileSync(file, 'utf8').split(/\r?\n/)
    .map(l => l.match(/^\s*([A-Z0-9_]+)\s*=\s*(.*)\s*$/)).filter(Boolean).map(m => [m[1], m[2].replace(/^["']|["']$/g, '')]));
}

let seed = 20251225;
const rand = () => ((seed = (seed * 1664525 + 1013904223) >>> 0) / 2 ** 32);
const pick = arr => arr[Math.floor(rand() * arr.length)];
const chance = p => rand() < p;
const shuffle = arr => { const a = [...arr]; for (let i = a.length - 1; i > 0; i--) { const j = Math.floor(rand() * (i + 1)); [a[i], a[j]] = [a[j], a[i]]; } return a; };
const slug = s => s.toLowerCase().normalize('NFD').replace(/[^a-z]/g, '');
const log = (...a) => console.log(...a);

class ApiError extends Error {
  constructor(status, body, where) { super(`${where} → ${status} ${typeof body === 'string' ? body : JSON.stringify(body)}`); this.status = status; this.body = body; }
}

async function api(method, path, { token, body, form } = {}) {
  const headers = {};
  if (token) headers.Authorization = `Bearer ${token}`;
  if (body !== undefined) headers['Content-Type'] = 'application/json';
  headers['User-Agent'] = 'MasarakufaSeed/1.0';
  const res = await fetch(API + path, { method, headers, body: form ?? (body !== undefined ? JSON.stringify(body) : undefined) });
  const text = await res.text();
  let data = text;
  try { data = text ? JSON.parse(text) : null; } catch { /* plain text */ }
  if (!res.ok) throw new ApiError(res.status, data, `${method} ${path}`);
  return data;
}
const list = x => (Array.isArray(x) ? x : x?.content ?? []);

/** A signed-in user; re-logs in before the 15-minute access token expires. */
class Session {
  constructor(email, password, token = null) { this.email = email; this.password = password; this.token = token; this.at = token ? Date.now() : 0; }
  async tok() {
    if (!this.token || Date.now() - this.at > 12 * 60_000) {
      const r = await api('POST', '/auth/login', { body: { email: this.email, password: this.password } });
      this.token = r.accessToken; this.at = Date.now();
    }
    return this.token;
  }
  async call(method, path, opts = {}) { return api(method, path, { ...opts, token: await this.tok() }); }
  get(p) { return this.call('GET', p); }
  post(p, body) { return this.call('POST', p, { body }); }
  put(p, body) { return this.call('PUT', p, { body }); }
}

/** Registers (or, if the account already exists, signs in) a user. */
async function account(fullName, email, accountType) {
  try {
    const r = await api('POST', '/auth/register', { body: { fullName, email, password: PASSWORD, accountType } });
    return { s: new Session(email, PASSWORD, r?.accessToken), created: true };
  } catch (e) {
    if (e.status !== 409 && e.status !== 400) throw e;
    const s = new Session(email, PASSWORD);
    await s.tok(); // throws if it exists with a different password
    return { s, created: false };
  }
}

async function pool(items, size, fn) {
  const out = []; let i = 0;
  await Promise.all(Array.from({ length: size }, async () => { while (i < items.length) { const k = i++; out[k] = await fn(items[k], k); } }));
  return out;
}

// ---------------------------------------------------------------- PNG thumbnails (no dependencies)
const CRC = Array.from({ length: 256 }, (_, n) => { let c = n; for (let k = 0; k < 8; k++) c = c & 1 ? 0xedb88320 ^ (c >>> 1) : c >>> 1; return c >>> 0; });
const crc32 = buf => { let c = 0xffffffff; for (const b of buf) c = CRC[(c ^ b) & 0xff] ^ (c >>> 8); return (c ^ 0xffffffff) >>> 0; };
function chunk(type, data) {
  const len = Buffer.alloc(4); len.writeUInt32BE(data.length);
  const td = Buffer.concat([Buffer.from(type), data]);
  const crc = Buffer.alloc(4); crc.writeUInt32BE(crc32(td));
  return Buffer.concat([len, td, crc]);
}
const PALETTES = {
  ZO: [[22, 101, 52], [250, 204, 21]], ZA: [[127, 29, 29], [234, 88, 12]],
  CI: [[30, 58, 138], [56, 189, 248]], CA: [[76, 29, 149], [236, 72, 153]],
};
function thumbnail(catKey, variant) {
  const W = 640, H = 360, [a, b] = PALETTES[catKey];
  const raw = Buffer.alloc((W * 3 + 1) * H);
  const cx = 470 + (variant % 5) * 25, cy = 120 + (variant % 3) * 40;
  for (let y = 0; y < H; y++) {
    raw[y * (W * 3 + 1)] = 0;
    for (let x = 0; x < W; x++) {
      const t = Math.min(1, (x / W) * 0.7 + (y / H) * 0.3);
      const d = Math.hypot(x - cx, y - cy);
      const ring = d < 150 && d > 120 ? 0.18 : d < 90 ? 0.1 : 0;          // decorative circles
      const stripe = (x + y + variant * 13) % 48 < 3 ? 0.06 : 0;
      const o = y * (W * 3 + 1) + 1 + x * 3;
      for (let c = 0; c < 3; c++) raw[o + c] = Math.min(255, Math.round(a[c] + (b[c] - a[c]) * t + 255 * (ring + stripe)));
    }
  }
  const ihdr = Buffer.alloc(13); ihdr.writeUInt32BE(W, 0); ihdr.writeUInt32BE(H, 4); ihdr[8] = 8; ihdr[9] = 2;
  return Buffer.concat([Buffer.from([137, 80, 78, 71, 13, 10, 26, 10]), chunk('IHDR', ihdr), chunk('IDAT', deflateSync(raw)), chunk('IEND', Buffer.alloc(0))]);
}

// ---------------------------------------------------------------- content
const CAT = Object.fromEntries(CATEGORIES.map(c => [c.key, c]));
const BOARD = { ZO: 'ZIMSEC', ZA: 'ZIMSEC', CI: 'Cambridge', CA: 'Cambridge' };

function lessonText(subject, section, lesson, catKey) {
  const board = BOARD[catKey], level = CAT[catKey].name;
  return [
    `# ${lesson}`,
    `Part of "${section}" in ${subject.name} (${level}).`,
    `## What you will learn`,
    `- The key ideas and vocabulary of ${lesson.toLowerCase()}.`,
    `- How ${board} examiners test this topic and what earns full marks.`,
    `- Worked examples, step by step, followed by practice questions.`,
    `## Notes`,
    `Start by reading the definitions carefully, then work through each example on paper before checking the solution. ` +
    `Most marks are lost by skipping steps, so show your working and use the correct units or terminology.`,
    `## Exam tip`,
    `Past ${board} papers repeat the same skills every year. After this lesson, attempt at least three past-paper questions on ${lesson.toLowerCase()} under timed conditions.`,
  ].join('\n\n');
}

function courseDescription(subject, catKey, title) {
  const board = BOARD[catKey];
  return `${title} is a complete, syllabus-aligned course prepared by the teachers of ${SCHOOL.name}. ` +
    `It covers ${subject.sections.map(s => s[0].toLowerCase()).join(', ')}, with short notes, worked examples and a multiple-choice quiz to check your understanding. ` +
    `Ideal for learners preparing for ${board} ${CAT[catKey].name.replace(/^(ZIMSEC|Cambridge) /, '')} examinations, revising at home or catching up after school.`;
}

// ---------------------------------------------------------------- main
async function main() {
  log(`Seeding ${SCHOOL.name} via ${API}`);
  if (!ADMIN_EMAIL || !ADMIN_PASSWORD) throw new Error('Admin credentials missing (ADMIN_EMAIL/ADMIN_PASSWORD or .env ADMIN_BOOTSTRAP_*)');
  const admin = new Session(ADMIN_EMAIL, ADMIN_PASSWORD);
  await admin.tok();

  if (list(await admin.get('/organizations')).some(o => o.name === SCHOOL.name)) {
    log(`"${SCHOOL.name}" already exists — nothing to do.`);
    return;
  }

  // 1. categories
  const existing = list(await admin.get('/categories'));
  const catId = {};
  for (const c of CATEGORIES) {
    const found = existing.find(e => e.name === c.name);
    catId[c.key] = found ? found.id : (await admin.post('/categories', { name: c.name, description: c.description })).id;
  }
  log(`✓ categories: ${CATEGORIES.map(c => c.name).join(', ')}`);

  // 2. instructors, courses, curriculum, quizzes, exams
  const courses = []; // { id, title, catKey, price, instructor, quiz, exam, lessons: [{id,type}] }
  let variant = 0;
  await pool(INSTRUCTORS, 4, async ([name, subjectKey, offerings]) => {
    const subject = SUBJECTS[subjectKey];
    const [first, last] = name.split(' ');
    const email = `${slug(first)}.${slug(last)}@${SCHOOL.domain}`;
    const { s } = await account(name, email, 'INSTRUCTOR');
    const boards = [...new Set(offerings.map(o => BOARD[o[0]]))].join(' & ');
    await s.put('/account/profile', {
      fullName: name,
      headline: `${subject.name} teacher · ${boards} · ${SCHOOL.name}`,
      bio: `${first} teaches ${subject.name} at ${SCHOOL.name} and has prepared learners for ${boards} examinations for over ${5 + Math.floor(rand() * 15)} years. ` +
        `Lessons focus on clear explanations, worked examples and plenty of past-paper practice.`,
      phone: `077${String(1000000 + Math.floor(rand() * 8999999))}`,
    });

    for (const [catKey, baseTitle, price, code] of offerings) {
      const title = `${CAT[catKey].name} ${baseTitle}${code ? ` (${code})` : ''}`;
      const level = price === 0 ? 'BEGINNER' : CAT[catKey].level;
      const course = await s.post('/courses', { title, description: courseDescription(subject, catKey, title), price, level, categoryId: catId[catKey] });
      const fd = new FormData();
      fd.append('file', new Blob([thumbnail(catKey, variant++)], { type: 'image/png' }), 'thumbnail.png');
      await s.call('POST', `/courses/${course.id}/thumbnail`, { form: fd });

      const lessons = [];
      let quizLesson = null;
      for (const [si, [secTitle, lessonTitles]] of subject.sections.entries()) {
        const sec = await s.post(`/courses/${course.id}/sections`, { title: secTitle });
        for (const lt of lessonTitles) {
          const l = await s.post(`/sections/${sec.id}/lessons`, {
            title: lt, type: 'ARTICLE', content: lessonText(subject, secTitle, lt, catKey),
            durationSeconds: 480 + Math.floor(rand() * 900), preview: si === 0 && lessons.length === 0,
          });
          lessons.push({ id: l.id, type: 'ARTICLE' });
        }
        if (si === subject.sections.length - 1) {
          quizLesson = await s.post(`/sections/${sec.id}/lessons`, { title: `${subject.name} quick quiz`, type: 'QUIZ', durationSeconds: 600 });
          lessons.push({ id: quizLesson.id, type: 'QUIZ' });
        }
      }

      const quiz = await makeAssessment(s, course.id, {
        type: 'QUIZ', title: `${subject.name} quick quiz`, description: 'Five questions to check your understanding.',
        passMarkPercent: 60, shuffleQuestions: false, showAnswers: true, lessonId: quizLesson.id,
      }, subject.questions);
      const exam = courses.length % 3 === 0 || code ? await makeAssessment(s, course.id, {
        type: 'EXAM', title: `${title} — end of course exam`, description: `Timed exam in the style of ${BOARD[catKey]} Paper 1 (multiple choice).`,
        passMarkPercent: 60, timeLimitMinutes: 20, maxAttempts: 2, shuffleQuestions: true, showAnswers: false,
      }, shuffle(subject.questions)) : null;

      await s.post(`/courses/${course.id}/publish`);
      courses.push({ id: course.id, title, catKey, price, instructor: s, instructorName: name, quiz, exam, lessons });
    }
    log(`✓ ${name} (${subject.name}) — ${offerings.length} course(s)`);
  });
  log(`✓ ${INSTRUCTORS.length} instructors, ${courses.length} published courses`);

  // 3. school organisation + leadership
  const { s: head } = await account(SCHOOL.head.name, SCHOOL.head.email, 'STUDENT');
  await head.put('/account/profile', { fullName: SCHOOL.head.name, headline: `Head, ${SCHOOL.name}`, bio: `Head of ${SCHOOL.name}.`, phone: '0772000001' });
  const org = await head.post('/organizations', { name: SCHOOL.name, type: 'INSTITUTION', contactEmail: `accounts@${SCHOOL.domain}` });
  const orgId = org.id ?? org.organization?.id;
  log(`✓ organisation #${orgId} ${SCHOOL.name}`);

  // 4. students
  const students = [];
  const used = new Set();
  for (let i = 0; students.length < STUDENT_COUNT; i++) {
    const first = FIRST_NAMES[i % FIRST_NAMES.length], last = SURNAMES[(i * 7 + Math.floor(i / FIRST_NAMES.length)) % SURNAMES.length];
    if (used.has(first + last)) continue;
    used.add(first + last);
    const form = 1 + (students.length % 6);
    students.push({ name: `${first} ${last}`, email: `${slug(first)}.${slug(last)}@students.${SCHOOL.domain}`, form });
  }

  const { s: deputy } = await account(SCHOOL.deputy.name, SCHOOL.deputy.email, 'STUDENT');
  const instructorEmails = INSTRUCTORS.map(([n]) => { const [f, l] = n.split(' '); return `${slug(f)}.${slug(l)}@${SCHOOL.domain}`; });
  await head.post(`/organizations/${orgId}/members`, { emails: [SCHOOL.deputy.email], role: 'ADMIN' });
  await head.post(`/organizations/${orgId}/members`, { emails: instructorEmails });
  await head.post(`/organizations/${orgId}/members`, { emails: students.map(x => x.email) });
  log(`✓ invited deputy, ${instructorEmails.length} teachers and ${students.length} students`);

  // 5. yearly whole-catalogue subscription paid with the TEST provider
  const quote = await head.post(`/organizations/${orgId}/quote`, { kind: 'SUBSCRIPTION', seats: SEATS, period: 'YEARLY' });
  const order = await head.post(`/organizations/${orgId}/checkout`, { kind: 'SUBSCRIPTION', seats: SEATS, period: 'YEARLY', method: 'TEST' });
  log(`✓ subscription: ${SEATS} seats, yearly, total ${quote.currency ?? ''} ${quote.total} — order ${order.reference ?? ''} ${order.status ?? ''}`);

  // accept invitations (deputy + teachers + students)
  const acceptAll = async s => { for (const inv of list(await s.get('/organizations/invitations'))) if (inv.organizationId === orgId) await s.post(`/organizations/invitations/${inv.memberId}/accept`); };
  await acceptAll(deputy);
  await pool(courses.filter((c, i, a) => a.findIndex(x => x.instructor === c.instructor) === i), 6, c => acceptAll(c.instructor));

  // 6. students learn
  const byLevel = { junior: courses.filter(c => c.catKey === 'ZO' || c.catKey === 'CI'), senior: courses.filter(c => c.catKey === 'ZA' || c.catKey === 'CA') };
  const stats = { enrollments: 0, completed: 0, certificates: 0, reviews: 0, attempts: 0 };
  await pool(students, 6, async (st) => {
    const { s } = await account(st.name, st.email, 'STUDENT');
    await acceptAll(s);
    const pool_ = st.form <= 4 ? byLevel.junior : byLevel.senior;
    const mine = shuffle(pool_).slice(0, 3 + (chance(0.4) ? 1 : 0));
    for (const c of mine) {
      try { await s.post(`/courses/${c.id}/enroll`); } catch (e) { if (e.status !== 409) throw e; }
      stats.enrollments++;
      await learn(s, c, stats, rand() < 0.35 ? 1 : 0.2 + rand() * 0.7);
    }
  });
  log(`✓ ${students.length} students learning`);

  // 7. public learners buy courses individually
  const paid = courses.filter(c => c.price > 0);
  for (let i = 0; i < PUBLIC_LEARNERS; i++) {
    const first = pick(FIRST_NAMES), last = pick(SURNAMES);
    const { s } = await account(`${first} ${last}`, `${slug(first)}.${slug(last)}${i + 1}@learners.example`, 'STUDENT');
    const basket = shuffle(paid).slice(0, 1 + Math.floor(rand() * 3));
    try {
      await s.post('/checkout', { method: 'TEST', courseIds: basket.map(c => c.id) });
    } catch (e) { if (e.status !== 409) throw e; }
    for (const c of basket) { stats.enrollments++; await learn(s, c, stats, rand() < 0.3 ? 1 : 0.15 + rand() * 0.6); }
  }
  log(`✓ ${PUBLIC_LEARNERS} public learners bought courses`);

  // 8. share subscription revenue with the teachers
  const subs = list(await head.get(`/organizations/${orgId}/subscriptions`));
  for (const sub of subs.filter(x => x.active && !x.distributedAt)) {
    const lines = await admin.post(`/organizations/subscriptions/${sub.id}/distribute`);
    log(`✓ subscription revenue distributed to ${list(lines).length} instructor(s)`);
  }

  log('\nDone:', JSON.stringify(stats));
  log(`\nLogins (password for every seeded account: ${PASSWORD})`);
  log(`  Head teacher : ${SCHOOL.head.email}`);
  log(`  Deputy (org admin): ${SCHOOL.deputy.email}`);
  log(`  Instructor   : ${instructorEmails[0]}`);
  log(`  Student      : ${students[0].email}`);
}

async function makeAssessment(s, courseId, base, questions) {
  const a = await s.post(`/courses/${courseId}/assessments`, { ...base, published: false });
  for (const q of questions) {
    await s.post(`/assessments/${a.id}/questions`, {
      text: q.text, type: 'SINGLE', points: 1, explanation: q.explanation ?? undefined,
      options: q.options.map((t, i) => ({ text: t, correct: i === q.correct })),
    });
  }
  await s.put(`/assessments/${a.id}`, { ...base, published: true });
  const detail = await s.get(`/assessments/${a.id}/manage`);
  const key = Object.fromEntries(detail.questions.map(q => [q.id, q.options.filter(o => o.correct).map(o => o.id)]));
  return { id: a.id, key };
}

/** Takes an assessment, answering each question correctly with probability `skill`. */
async function sit(s, a, skill, stats) {
  const att = await s.post(`/assessments/${a.id}/attempts`);
  stats.attempts++;
  const answers = att.questions.map(q => {
    const right = a.key[q.id] ?? [];
    const wrong = q.options.map(o => o.id).filter(id => !right.includes(id));
    return { questionId: q.id, optionIds: chance(skill) || !wrong.length ? right : [pick(wrong)] };
  });
  return s.post(`/attempts/${att.attemptId}/submit`, { answers });
}

async function learn(s, c, stats, share) {
  const target = Math.max(1, Math.round(c.lessons.length * share));
  const skill = 0.7 + rand() * 0.3;
  let done = 0;
  for (const l of c.lessons.slice(0, target)) {
    if (l.type === 'QUIZ') {
      let r = await sit(s, c.quiz, skill, stats);
      if (!r.passed && r.status !== 'PASSED') r = await sit(s, c.quiz, 1, stats);
    }
    try { await s.put(`/lessons/${l.id}/progress`, { completed: true }); done++; } catch (e) { if (e.status >= 500) throw e; }
  }
  const finished = done === c.lessons.length;
  if (finished) {
    stats.completed++;
    if (c.exam) {
      let r = await sit(s, c.exam, skill, stats);
      if (!(r.passed || r.status === 'PASSED')) r = await sit(s, c.exam, Math.min(1, skill + 0.2), stats);
    }
    try {
      const cert = await s.post(`/courses/${c.id}/certificate`);
      if (cert) stats.certificates++;
    } catch (e) {
      if (e.status === 409) stats.certificates++;   // already auto-issued
      else if (e.status >= 500) throw e;
    }
  }
  if (share >= 0.5 && chance(0.6)) {
    const rating = pick([5, 5, 5, 4, 4, 4, 3]);
    await s.put(`/courses/${c.id}/reviews/mine`, { rating, comment: chance(0.85) ? pick(REVIEW_TEXTS[rating]) : undefined });
    stats.reviews++;
  }
}

main().catch(e => { console.error('\n✗ Seed failed:', e.message); process.exit(1); });
