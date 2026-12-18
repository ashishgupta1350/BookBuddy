import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import {
  alternative,
  authorList,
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
const credits = authorList(
  'Micah, Angela E (author);Bhangdia, Kayleigh (author);Cogswell, Ian E (author);Zhao, Yingxi (author)',
);
assert.equal(credits.preview, 'Micah, Angela E …');
assert.equal(credits.names.length, 4);
assert.equal(credits.names[3], 'Zhao, Yingxi');
assert.equal(credits.long, true);
assert.equal(authorList('Kamali, Marjan').long, false);
assert.equal(authorList('Hosseini, Khaled').preview, 'Hosseini, Khaled');
assert.equal(authorList('Alexander '.repeat(18)).long, true);
assert.equal(authorList('').preview, 'Author unverified');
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
  ['stationary shop', 'stationery shop'],
  ['the stationary shop of tehran', 'the stationery shop of tehran'],
  ['Stationary Shop by Marjan Kamali', 'Stationery Shop by Marjan Kamali'],
  ['stationery bike', 'stationary bike'],
  ['loose weight', 'lose weight'],
  ['piece of mind', 'peace of mind'],
  ['school principle', 'school principal'],
  ['human writes', 'human rights'],
  ['financial advise', 'financial advice'],
  ['The Kite Runner by Khaled Housseini', 'The Kite Runner by Khaled Hosseini'],
  ['The Kite Runner by Housseini', 'The Kite Runner by Hosseini'],
  ['midnigt libary', 'The Midnight Library'],
  ['library midnight', 'The Midnight Library'],
  ['Atmoic Habits', 'Atomic Habits'],
  ['Hary Poter', 'Harry Potter'],
])
  assert.equal(alternative(query, index), expected);
for (const word of [
  'stationary',
  'stationery',
  'stationary bike',
  'stationary state',
  'stationary distribution',
  'stationery shop',
  'stationery store',
  'The Stationery Shop by Marjan Kamali',
  'financial advice',
  'Khaled Hosseini',
  'Hosseini',
  'Khaled',
  '9781594631931',
])
  assert.equal(alternative(word, index), '', word);
for (const authorOnly of [false, true]) {
  for (const name of [
    'Khaled Housseini',
    'Khaled Husseini',
    'Khalid Hosseini',
    'Housseini Khaled',
    'Khaled Hossieni',
    'Khalid Hossaini',
  ])
    assert.equal(alternative(name, index, authorOnly), 'Khaled Hosseini', name);
  assert.equal(alternative('Housseini', index, authorOnly), 'Hosseini');
  assert.equal(alternative('Marjin Kamali', index, authorOnly), 'Marjan Kamali');
}
assert.equal(alternative('stationary shop', index, true), '');
assert.ok(complete('stationary shop', [], index, []).some((r) => r.text === 'The Stationery Shop'));
assert.deepEqual(
  localMatches(['The Stationery Shop', 'A Stationary Bike'], 'stationary shop', (s) => s),
  ['The Stationery Shop'],
);
const find = async (title, otherTitle) =>
  lookup('stationary shop', 'stationery shop', async (text) => ({
    rows: [{ title: text === 'stationary shop' ? title : otherTitle }],
  }));
assert.equal((await find('Unrelated', 'The Stationery Shop')).effective, 'stationery shop');
assert.equal(
  (await find('The Stationary Shop', 'The Stationery Shop')).effective,
  'stationary shop',
);
assert.equal((await find('Unrelated', 'Unrelated Too')).effective, 'stationary shop');
const literal = await lookup('Khaled Housseini', 'Khaled Hosseini', async (text) => ({
  rows: [{ title: 'A novel', author: text.split(' ').reverse().join(', ') }],
}));
assert.equal(literal.effective, 'Khaled Housseini');
assert.equal(literal.suggestion, 'Khaled Hosseini');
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
