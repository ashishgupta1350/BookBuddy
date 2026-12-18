import { readFileSync, writeFileSync } from 'node:fs';
import { encoder } from './web/semantic.js';
import { normalize } from './web/search.js';
const encode = encoder(readFileSync('catalog/vectors.bin').buffer);
const rows = [],
  vectors = [],
  seen = new Set();
for (const file of ['discovery', 'subjects']) {
  for (const line of readFileSync('catalog/' + file + '.txt', 'utf8').split(/\r?\n/)) {
    const [title, author, ...tags] = line.split('|');
    const key = normalize(title);
    if (!author || !key || seen.has(key)) continue;
    seen.add(key);
    for (const tag of tags) {
      const phrases = new Set(
        normalize(tag)
          .split(' ')
          .filter(
            (w) =>
              !/^(fiction|juvenile|stories|character|fictitious|literature|century|\d+)$/.test(w),
          ),
      );
      const v = encode([...phrases].join(' '));
      if (!v.some(Boolean)) continue;
      rows.push([title, author, file === 'discovery' ? 1 : 0]);
      vectors.push(Buffer.from(Int8Array.from(v, (x) => Math.round(127 * x))));
    }
  }
}
const meta = Buffer.from(JSON.stringify(rows)),
  header = Buffer.alloc(8);
header.writeUInt32LE(rows.length);
header.writeUInt32LE(meta.length, 4);
writeFileSync('src/main/assets/subjects.bin', Buffer.concat([header, meta, ...vectors]));
console.log('Indexed ' + seen.size + ' titles for topic search');
