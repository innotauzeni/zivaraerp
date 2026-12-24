#!/usr/bin/env node
// Adds course announcements and Q&A threads to the Masarakufa courses (run after masarakufa-seed.mjs).
//
//   node scripts/seed/masarakufa-engagement.mjs
//
// Safe to re-run: a course that already has announcements / questions is skipped.
import { SCHOOL, CATEGORIES, INSTRUCTORS, SUBJECTS } from './masarakufa-data.mjs';
import { QA, PEER_ANSWERS, ANNOUNCEMENTS } from './masarakufa-engagement-data.mjs';

const API = (process.env.API_BASE || 'http://localhost:8082').replace(/\/$/, '');
const PASSWORD = process.env.SEED_PASSWORD || 'Masarakufa2025!';
const CAT = Object.fromEntries(CATEGORIES.map(c => [c.key, c]));
const BOARD = { ZO: 'ZIMSEC', ZA: 'ZIMSEC', CI: 'Cambridge', CA: 'Cambridge' };
const slug = s => s.toLowerCase().normalize('NFD').replace(/[^a-z]/g, '');

let seed = 77;
const rand = () => ((seed = (seed * 1664525 + 1013904223) >>> 0) / 2 ** 32);

async function api(method, path, token, body) {
  const res = await fetch(API + path, {
    method, headers: { 'Content-Type': 'application/json', 'User-Agent': 'MasarakufaSeed/1.0', ...(token ? { Authorization: `Bearer ${token}` } : {}) },
    body: body === undefined ? undefined : JSON.stringify(body),
  });
  const text = await res.text();
  const data = text ? (() => { try { return JSON.parse(text); } catch { return text; } })() : null;
  if (!res.ok) throw new Error(`${method} ${path} → ${res.status} ${typeof data === 'string' ? data : JSON.stringify(data)}`);
  return data;
}
const tokens = new Map();
async function login(email) {
  if (!tokens.has(email)) tokens.set(email, (await api('POST', '/auth/login', null, { email, password: PASSWORD })).accessToken);
  return tokens.get(email);
}
const fill = (s, v) => s.replace(/\{(\w+)}/g, (_, k) => v[k] ?? '');

async function main() {
  const stats = { courses: 0, announcements: 0, questions: 0, answers: 0, resolved: 0, skipped: 0 };
  const jobs = [];
  for (const [name, subjectKey, offerings] of INSTRUCTORS) {
    const [first, last] = name.split(' ');
    for (const [catKey, baseTitle, , code] of offerings) {
      jobs.push({ email: `${slug(first)}.${slug(last)}@${SCHOOL.domain}`, subjectKey, catKey,
        title: `${CAT[catKey].name} ${baseTitle}${code ? ` (${code})` : ''}` });
    }
  }
  let i = 0;
  await Promise.all(Array.from({ length: 4 }, async () => {
    while (i < jobs.length) {
      const job = jobs[i++];
      try { await course(job, stats); } catch (e) { console.error(`✗ ${job.title}: ${e.message}`); }
    }
  }));
  console.log('\nDone:', JSON.stringify(stats));
}

async function course({ email, subjectKey, catKey, title }, stats) {
  const t = await login(email);
  const mine = (await api('GET', '/courses/mine?size=50', t)).content;
  const c = mine.find(x => x.title === title);
  if (!c) { console.log(`- ${title}: not found, skipped`); return; }
  stats.courses++;
  const subject = SUBJECTS[subjectKey];
  const vars = { title, subject: subject.name, board: BOARD[catKey], level: CAT[catKey].name.replace(/^(ZIMSEC|Cambridge) /, '') };

  // announcements (oldest first, so "Welcome" ends up at the bottom)
  const existing = await api('GET', `/courses/${c.id}/announcements?size=1`, t);
  if (existing.totalElements === 0) {
    const count = 2 + (rand() < 0.5 ? 1 : 0);
    for (const [ti, body] of ANNOUNCEMENTS.slice(0, count)) {
      await api('POST', `/courses/${c.id}/announcements`, t, { title: fill(ti, vars), body: fill(body, vars) });
      stats.announcements++;
    }
  } else stats.skipped++;

  // Q&A
  const qaExisting = await api('GET', `/courses/${c.id}/qa?size=1`, t);
  if (qaExisting.totalElements > 0) { console.log(`= ${title}: Q&A already seeded`); return; }
  const students = (await api('GET', `/courses/${c.id}/students?size=40`, t)).content;
  if (!students.length) { console.log(`- ${title}: no students`); return; }
  const bank = QA[subjectKey] ?? [];
  const n = Math.min(bank.length, students.length, 3);
  for (let k = 0; k < n; k++) {
    const asker = students[(k * 7) % students.length];
    const st = await login(asker.email);
    const cur = await api('GET', `/courses/${c.id}/curriculum`, st);
    const lessons = cur.sections.flatMap(s => s.lessons).filter(l => l.type !== 'QUIZ');
    const lesson = lessons[Math.min(k * 2, lessons.length - 1)];
    const [qTitle, qBody, answer] = bank[k];
    const q = await api('POST', `/courses/${c.id}/qa`, st, { lessonId: k === 2 ? null : lesson?.id ?? null, title: qTitle, body: qBody ?? '' });
    stats.questions++;
    // peer answer on some questions
    if (students.length > 1 && rand() < 0.45) {
      const peer = students[(k * 7 + 3) % students.length];
      if (peer.email !== asker.email) {
        await api('POST', `/qa/questions/${q.id}/answers`, await login(peer.email), { body: PEER_ANSWERS[Math.floor(rand() * PEER_ANSWERS.length)] });
        stats.answers++;
      }
    }
    // the instructor answers most questions; some are marked resolved by the learner
    if (k < 2 || rand() < 0.4) {
      await api('POST', `/qa/questions/${q.id}/answers`, t, { body: answer });
      stats.answers++;
      if (rand() < 0.55) {
        await api('PUT', `/qa/questions/${q.id}/resolved`, st, { resolved: true });
        stats.resolved++;
      }
    }
  }
  console.log(`✓ ${title}: announcements + ${n} question(s)`);
}

main().catch(e => { console.error('\n✗ Failed:', e.message); process.exit(1); });
