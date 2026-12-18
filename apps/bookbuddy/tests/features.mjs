import assert from 'node:assert/strict';
import { picks, genres, recommend, signals } from '../web/explore.js';
import { readFileSync } from 'node:fs';
import { matcher, topicFor, topicLookup } from '../web/semantic.js';
import { journal, dayKey, period, shade, move, clock } from '../web/reading.js';
const match = matcher(
  ...['vectors', 'subjects'].map((n) => readFileSync('src/main/assets/' + n + '.bin').buffer),
);
for (const [query, expected] of [
  ['books on building better habits', 'Atomic Habits'],
  ['improving my daily routine', 'Atomic Habits'],
  ['forming positive routines', 'Atomic Habits'],
  ['concentrating without interruptions', 'Deep Work'],
  ['managing personal finances', 'The Psychology of Money'],
  ['how to talk to customers', 'The Mom Test'],
  ['a detective on a train', 'Murder on the Orient Express'],
  ['a captain hunting a whale', 'Moby Dick'],
  ['Khaled Housseini', undefined],
  ['stationary shop', undefined],
  ['atomic habits', undefined],
  ['Power and Prediction by Ajay Agarwal', undefined],
  ['9780553801477', undefined],
])
  assert.equal((await topicFor(query, null, match))?.title, expected, query);
const suggestion = match('forming positive routines'),
  input = 'books on building better habits';
const original = { title: 'Atomic Habits', author: 'James Clear', id: '1' };
const rows = [
  { title: 'Atomic Habits Summary', author: 'James Clear' },
  { ...original, author: 'someone else' },
  original,
];
const run = async (q) =>
  q === input ? { rows: [{ id: '2', title: 'Routines' }], next: 2 } : { rows };
const merged = await topicLookup(input, suggestion, run);
assert.deepEqual(
  merged.rows.map((x) => x.id),
  ['1', '2'],
);
assert.equal(merged.next, 2);
assert.equal(
  (await topicLookup(input, suggestion, async (q) => ({ rows: [{ title: q, id: q }] }))).topic,
  undefined,
);
assert.equal(
  (
    await topicLookup(input, suggestion, async (q) => {
      if (q !== input) throw Error();
      return run(q);
    })
  ).rows.length,
  1,
);
console.log('Semantic retrieval, exact matches, spelling exclusions and fallback passed.');
const store = new Map(),
  storage = { getItem: (k) => store.get(k), setItem: (k, v) => store.set(k, v) };
let now = +new Date(2024, 1, 29, 23, 58, 59, 500),
  cheers = 0;
const create = () =>
  journal(
    storage,
    () => cheers++,
    () => now,
  );
let log = create();
const tick = (seconds) => {
  for (let i = 0; i < seconds; i++) {
    now += 1000;
    log.tick();
  }
};
const a = { id: 'alpha', title: 'A' },
  b = { id: 'beta', title: 'B' };
assert.equal(log.goal(), 30);
log.target(1);
log.page(a, 3, false);
tick(2);
log.page(a, 4, false);
tick(15);
log.visibility(true);
tick(4);
log.visibility(false);
log.pause();
tick(3);
log.pause();
tick(20);
log.page(a, 4, false);
tick(10);
assert.equal(log.today().ms, 47000);
log.stop();
log = create();
log.page(b, 0, false);
tick(6);
assert.equal(cheers, 0);
tick(2);
assert.equal(log.today().ms, 1500);
const feb = log.get('2024-02-29');
assert.equal(feb.ms, 53500);
assert.deepEqual(feb.books.alpha.pages, [4]);
log.target(1);
tick(59);
assert.equal(cheers, 1);
tick(1);
log.stop();
log = create();
log.page(a, 1, false);
tick(5);
assert.equal(cheers, 1);
log.target(30);
assert.equal(log.get('2024-02-29').goal, 1);
const year = log.summary(...period(new Date(now), 'year'));
assert.equal(year.days, 2);
assert.equal(year.books.length, 2);
assert.equal(year.pages, 4);
assert.equal(log.summary(...period(new Date(now), 'month')).days, 1);
tick(400);
assert.equal(log.session().ms, 300000);
log.touch();
tick(3);
assert.equal(log.session().ms, 303000);
now += 600000;
log.tick();
assert.equal(log.session().ms, 303000);
assert.equal(clock(3601000), '1:00:01');
assert.equal(dayKey(move(new Date(2024, 0, 31), 'month', 1)), '2024-02-01');
assert.deepEqual(
  [0, 1, 10, 20, 30].map((m) => shade(m * 60000, 30)),
  [0, 1, 2, 3, 4],
);
console.log(
  'Reading clock, idle, visibility, pages, local midnight, storage, goals and heatmap passed.',
);
const cold = recommend([], [], 'today');
assert.ok(picks.every((p) => /^[1-9]\d{2,8}$/.test(p.coverId)));
assert.equal(new Set(picks.map((p) => p.coverId)).size, picks.length);
assert.equal(picks.find((p) => p.title === 'Atomic Habits').coverId, '12539702');
assert.deepEqual(
  cold.forYou.map((p) => p.coverId),
  cold.forYou.map((p) => picks[p.id].coverId),
);
assert.equal(cold.shelves.length, 12);
assert.equal(new Set(cold.forYou.map((p) => p.genre)).size, 8);
assert.equal(cold.tailored, 0);
assert.notDeepEqual(cold.forYou, recommend([], [], 'tomorrow').forYou);
const one = [{ title: 'Atomic Habits: Tiny Changes', minutes: 4 }];
const warm = recommend(one, [], 'today');
assert.equal(warm.tailored, 2);
assert.equal(genres[warm.forYou[0].genre], 'Personal growth');
assert.ok(!warm.forYou.some((p) => p.title === 'Atomic Habits'));
const many = [
  ...one,
  { title: 'Deep Work', minutes: 80 },
  { title: 'The Martian', minutes: 150 },
  { title: 'Dune', minutes: 70 },
  { title: 'The Kite Runner', minutes: 35 },
];
const personalized = recommend(many, [], 'today');
assert.equal(personalized.tailored, 6);
assert.ok(new Set(personalized.forYou.map((p) => p.genre)).size >= 3);
assert.ok(!personalized.forYou.some((p) => many.find((b) => b.title === p.title)));
const all = [...personalized.forYou, ...personalized.shelves.flatMap((s) => s.books)];
assert.equal(new Set(all.map((p) => p.id)).size, all.length);
assert.equal(
  signals(
    log,
    [{ id: 'old', state: 'ready', title: 'Dune' }],
    { oldpct: '25' },
    new Date(now),
  ).find((b) => b.title === 'Dune').progress,
  25,
);
console.log(
  'Explore passed for new, light and frequent readers.',
  picks.length,
  'books in',
  genres.length,
  'genres.',
);
