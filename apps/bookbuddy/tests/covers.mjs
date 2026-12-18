import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import { pickArt, bookArt, matchPick, watchCovers, prefetch } from '../web/covers.js';
import { picks } from '../web/explore.js';

const index = JSON.parse(readFileSync('src/main/assets/jackets.txt'));
const live = picks.filter((p) => index[p.coverId].isbn);
assert.equal(Object.keys(index).length, picks.length);
for (const p of picks) {
  const { isbn, source } = index[p.coverId];
  const data = readFileSync('src/main/assets/previews/' + p.coverId + '.webp');
  assert.equal(data.subarray(8, 12).toString(), 'WEBP');
  assert.ok(data.length > 1000 && data.length < 150000);
  assert.ok(pickArt(p).includes('/preview/' + p.coverId));
  if (source) {
    assert.ok(source.startsWith('https://standardebooks.org/ebooks/'));
    assert.ok(!pickArt(p).includes('/jacket/'));
  } else {
    assert.match(isbn, /^97[89]\d{10}$/);
    assert.equal([...isbn].reduce((sum, n, i) => sum + Number(n) * (i % 2 ? 3 : 1), 0) % 10, 0);
    assert.ok(pickArt(p).includes('/jacket/' + p.coverId));
  }
}
const id = '01234567-0123-0123-0123-0123456789ab';
const book = { id, title: 'Atomic Habits: A New Approach', author: 'Clear, James', cover: true };
assert.equal(matchPick(book).title, 'Atomic Habits');
assert.equal(matchPick({ ...book, author: 'Somebody Else' }), undefined);
assert.ok(bookArt(book).includes('/jacket/12539702'));
assert.ok(bookArt({ ...book, state: 'ready' }).includes('/cover/' + id));
assert.ok(bookArt({ id, folder: 'Books' }).includes('/local/' + id));
assert.equal(bookArt({ id: '" bad', cover: true }), '');
console.log(
  'Verified',
  picks.length,
  'bundled images,',
  live.length,
  'ISBNs, title matching and native paths.',
);

let observer;
globalThis.IntersectionObserver = class {
  constructor(cb) {
    observer = cb;
  }
};
globalThis.MutationObserver = class {
  observe() {}
};
globalThis.document = { addEventListener() {} };
globalThis.window = { addEventListener() {} };
globalThis.innerHeight = 720;
globalThis.innerWidth = 360;
const requests = [],
  release = [];
globalThis.fetch = (path) =>
  new Promise((resolve) => {
    requests.push(path);
    release.push((ok = true) => resolve({ ok, blob: async () => new Blob(['image']) }));
  });
watchCovers();
const entries = [900, 10, 20, 30, 40, 50, 60, 10].map((top, i) => ({
  target: {
    dataset: { art: '/cover/' + (i === 7 ? 1 : i), alt: i === 1 ? '/fallback' : '' },
    isConnected: true,
    getBoundingClientRect: () => ({ top, bottom: top + 50, left: 10, right: 90 }),
    hasAttribute: () => false,
  },
  isIntersecting: true,
}));
observer(entries);
prefetch(live.slice(0, 1));
assert.deepEqual(requests, ['/cover/1', '/cover/2', '/cover/3', '/cover/4']);
entries[5].target.isConnected = false;
const tick = () => new Promise((resolve) => setImmediate(resolve));
release[0](false);
await tick();
assert.equal(requests[4], '/cover/6');
for (let i = 1; i < release.length; i++) {
  release[i]();
  await tick();
}
assert.equal(requests.filter((r) => r === '/cover/1').length, 1);
assert.ok(requests.includes('/fallback'));
assert.ok(entries[1].target.src.startsWith('blob:'));
assert.ok(requests.at(-1).startsWith('/jacket/'));
assert.ok(!requests.includes('/cover/5'));
console.log(
  'Verified visible-first, concurrency limit, deduplication, fallback and prefetch order.',
);
