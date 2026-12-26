// Adds a sample interactive activity to the Masarakufa Form 4 Chemistry course and has a few learners try it,
// so demos and the user manual show real results. Safe to run again: it skips if the activity already exists.
//   node scripts/seed/masarakufa-interactive.mjs [apiBase]
const B = process.argv[2] ?? 'http://localhost:8082';
const PASSWORD = 'Masarakufa2025!';
const COURSE_TITLE = 'ZIMSEC O Level Chemistry';
const LESSON_TITLE = 'Acids and bases: interactive check';

const j = async r => { const t = await r.text(); try { return JSON.parse(t); } catch { return t; } };
async function call(token, method, path, body) {
  const h = {}; if (token) h.authorization = 'Bearer ' + token;
  if (body !== undefined) h['content-type'] = 'application/json';
  const r = await fetch(B + path, { method, headers: h, body: body === undefined ? undefined : JSON.stringify(body) });
  const d = await j(r);
  if (r.status >= 400) throw new Error(`${method} ${path} → ${r.status} ${d?.message ?? ''}`);
  return d;
}
const login = async email => (await call(null, 'POST', '/auth/login', { email, password: PASSWORD })).accessToken;

const activity = {
  passMark: 70, showAnswers: true,
  intro: 'Ten minutes on acids, bases and the pH scale. Get 70% to complete this lesson; you can try again as often as you like.',
  slides: [
    { id: 'intro', type: 'content', title: 'The pH scale', body: 'The pH scale runs from 0 to 14.\n\n• Below 7: acidic (lemon juice, vinegar, stomach acid)\n• Exactly 7: neutral (pure water)\n• Above 7: alkaline (soap, bleach, baking soda)\n\nThe further from 7, the stronger the acid or alkali.' },
    { id: 'words', type: 'flashcards', title: 'Key words', cards: [
      { front: 'Acid', back: 'A substance that releases hydrogen ions (H⁺) in water; pH below 7' },
      { front: 'Alkali', back: 'A base that dissolves in water and releases hydroxide ions (OH⁻); pH above 7' },
      { front: 'Neutralisation', back: 'Acid + base → salt + water' },
      { front: 'Indicator', back: 'A substance that changes colour with pH, e.g. litmus or universal indicator' } ] },
    { id: 'q1', type: 'mcq', question: 'Which of these are acids?', options: [
      { text: 'Hydrochloric acid (HCl)', correct: true }, { text: 'Sodium hydroxide (NaOH)' }, { text: 'Sulphuric acid (H₂SO₄)', correct: true }, { text: 'Calcium carbonate (CaCO₃)' } ],
      explanation: 'HCl and H₂SO₄ release H⁺ ions in water. NaOH is an alkali and CaCO₃ is a base (a carbonate).' },
    { id: 'q2', type: 'truefalse', statement: 'Pure water has a pH of 7.', answer: true, explanation: 'Pure water is neutral, so its pH is 7 at room temperature.' },
    { id: 'q3', type: 'fillblank', text: 'Blue litmus turns [red] in an acid, and red litmus turns [blue] in an alkali.', explanation: 'Remember: acids turn blue litmus red.' },
    { id: 'q4', type: 'match', prompt: 'Match each substance with its type.', pairs: [
      { left: 'Lemon juice', right: 'Acidic' }, { left: 'Soap solution', right: 'Alkaline' }, { left: 'Distilled water', right: 'Neutral' }, { left: 'Stomach acid', right: 'Strongly acidic' } ],
      explanation: 'Stomach acid has a pH of about 1–2, lemon juice about 2–3, soap about 9–10.' },
    { id: 'q5', type: 'order', prompt: 'Put these in order from lowest pH to highest pH.', items: ['Battery acid', 'Vinegar', 'Pure water', 'Baking soda solution', 'Bleach'],
      explanation: 'Battery acid ≈ 0, vinegar ≈ 3, water = 7, baking soda ≈ 9, bleach ≈ 13.' },
    { id: 'q6', type: 'mcq', question: 'What are the products when an acid reacts with an alkali?', options: [
      { text: 'Salt and water', correct: true }, { text: 'Salt and hydrogen' }, { text: 'Water and carbon dioxide' } ],
      explanation: 'Neutralisation: acid + alkali → salt + water.' },
  ],
};

const teacher = await login('blessing.mpofu@masarakufa.ac.zw');
const course = (await call(teacher, 'GET', '/instructor/courses?size=100').catch(() => null))?.content?.find?.(c => c.title === COURSE_TITLE)
  ?? (await call(null, 'GET', '/courses?q=' + encodeURIComponent(COURSE_TITLE) + '&size=5')).content.find(c => c.title === COURSE_TITLE);
if (!course) throw new Error('Course not found: ' + COURSE_TITLE);
const cur = await call(teacher, 'GET', `/courses/${course.id}/curriculum`);
if (cur.sections.some(s => s.lessons.some(l => l.title === LESSON_TITLE))) { console.log('Sample activity already exists — nothing to do.'); process.exit(0); }

const sec = await call(teacher, 'POST', `/courses/${course.id}/sections`, { title: 'Interactive practice' });
const lesson = await call(teacher, 'POST', `/sections/${sec.id}/lessons`, { title: LESSON_TITLE, type: 'INTERACTIVE', content: 'Check your understanding of acids, bases and pH.' });
await call(teacher, 'PUT', `/lessons/${lesson.id}/interactive`, activity);
console.log(`Created "${LESSON_TITLE}" (lesson ${lesson.id}) in ${COURSE_TITLE}`);

// a few learners try it: some pass first time, some need a second go
const perfect = { q1: [0, 2], q2: true, q3: ['red', 'blue'], q4: ['Acidic', 'Alkaline', 'Neutral', 'Strongly acidic'], q5: activity.slides.find(s => s.id === 'q5').items, q6: [0] };
const weak = { q1: [0], q2: true, q3: ['red', 'green'], q4: ['Acidic', 'Neutral', 'Alkaline', 'Strongly acidic'], q5: ['Vinegar', 'Battery acid', 'Pure water', 'Bleach', 'Baking soda solution'], q6: [1] };
const students = (await call(teacher, 'GET', `/courses/${course.id}/students?size=60`)).content ?? [];
let n = 0;
for (const s of students.filter(x => x.email.endsWith('@students.masarakufa.ac.zw')).slice(0, 6)) {
  try {
    const t = await login(s.email);
    if (n % 3 !== 2) await call(t, 'POST', `/lessons/${lesson.id}/interactive/submit`, { answers: weak, durationSeconds: 240 + n * 30 });
    if (n % 4 !== 3) await call(t, 'POST', `/lessons/${lesson.id}/interactive/submit`, { answers: perfect, durationSeconds: 300 + n * 20 });
    n++;
  } catch (e) { console.log('skipped a learner:', e.message); }
}
console.log(`${n} learners tried the activity`);
