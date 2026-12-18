import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import {
  alternative,
  complete,
  filterRows,
  localMatches,
  lookup,
  makeIndex,
  related,
  remember,
} from '../web/search.js';

const index = makeIndex(
  ...['words', 'suggestions'].map((name) =>
    readFileSync('src/main/assets/' + name + '.txt', 'utf8'),
  ),
);
for (const typo of [
  'libary',
  'libarry',
  'libray',
  'libraray',
  'librery',
  'libraey',
  'librray',
  'librayr',
  'librayry',
  'libarary',
  'librari',
  'liberary',
])
  assert.equal(alternative(typo, index), 'library', typo);
for (const query of [
  'The Mom Test',
  'Atomic Habits',
  'The Midnight Library',
  '愛',
  '1984',
  'Jane Austen',
  'Rich Dad Poor Dad',
  'Famesick',
])
  assert.equal(alternative(query, index), '', query);
for (const [query, expected] of [
  ['midnigt libary', 'The Midnight Library'],
  ['library midnight', 'The Midnight Library'],
  ['Atmoic Habits', 'Atomic Habits'],
  ['Hary Poter', 'Harry Potter'],
])
  assert.equal(alternative(query, index), expected);
assert.ok(complete('libra', [], index, []).some((r) => r.text === 'The Midnight Library'));
assert.ok(complete('aust', [], index, [], true).some((r) => r.text === 'Jane Austen'));
assert.ok(
  complete('my rare', [], index, [{ title: 'My Rare Book' }]).some(
    (r) => r.text === 'My Rare Book',
  ),
);
assert.deepEqual(remember(['Gatsby', 'library'], 'Library'), ['Library', 'Gatsby']);
assert.equal(
  remember(
    Array.from({ length: 18 }, (_, i) => String(i)),
    'new',
  ).length,
  12,
);
assert.deepEqual(related('personal finance', []), [
  'money management',
  'budgeting',
  'saving money',
]);
const local = [
  'The Midnight Library',
  'Midnight Sun',
  'The Library Book',
  'La bibliothèque',
  'Jane Austen',
];
for (const q of ['LIBARY midnight', 'midnigt libray', 'midnight lib', 'library midnight'])
  assert.deepEqual(
    localMatches(local, q, (s) => s),
    [local[0]],
    q,
  );
assert.deepEqual(
  localMatches(local, 'bibliotheque', (s) => s),
  [local[3]],
);
const epub = { id: 1, format: 'epub', canRead: true },
  pdf = { id: 2, format: 'pdf', canRead: true };
const results = [{ ...epub, editions: [epub, pdf], language: 'English' }];
const filtered = filterRows(results, { language: 'English', format: 'pdf' });
assert.equal(filtered[0].id, 2);
assert.deepEqual(filtered[0].editions, [pdf]);
assert.equal(results[0].editions.length, 2);
assert.deepEqual(filterRows(results, { language: 'Spanish' }), []);
assert.equal(filterRows([{ archive: true }, { direct: ['track'] }, {}], { play: true }).length, 2);
let requests = [];
const run = async (text) => {
  requests.push(text);
  return { rows: text === 'library' ? [{ title: 'The Midnight Library' }] : [] };
};
assert.equal((await lookup('libary', 'library', run)).effective, 'library');
assert.deepEqual(requests, ['libary', 'library']);
requests = [];
await lookup('personal finance', '', run);
assert.deepEqual(requests, ['personal finance']);
assert.equal(
  (await lookup('libary', 'library', async (text) => ({ rows: [{ title: text }] }))).effective,
  'libary',
);
assert.equal(
  (
    await lookup('libary', 'library', async (text) => {
      if (text === 'libary') throw Error();
      return run(text);
    })
  ).effective,
  'library',
);
await assert.rejects(
  lookup('libary', 'library', async () => {
    throw Error('offline');
  }),
);
console.log(
  'Smart search checks passed',
  index.titles.length,
  'suggestions',
  index.vocabulary.size,
  'words',
);
