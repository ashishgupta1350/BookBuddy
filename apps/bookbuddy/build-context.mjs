import { readFileSync, writeFileSync } from 'node:fs';

// Compile LanguageTool's active English pairs and SymSpell's bigram frequencies
// to an offline phrase index. No model, server or runtime corpus scan required.
const pairs = new Map();
function add(from, to) {
  if (!pairs.has(from)) pairs.set(from, new Set());
  pairs.get(from).add(to);
}
for (const line of readFileSync('catalog/confusions.txt', 'utf8').split('\n')) {
  const m = line.match(/^([a-z]{3,})\s*(;|->)\s*([a-z]{3,})\s*;\s*\d+/);
  if (!m) continue;
  const [, a, op, b] = m;
  add(a, b);
  if (op === ';') add(b, a);
}
// Only retain informative neighbors. Articles and prepositions alone say
// little about a title, even when their corpus frequencies are very high.
const stop = new Set(
  'the and for from are not with this that into you have has will was were their they how these there about can its may more which any all than other what who out but one our his her had your some been here she each such when why where would should could them him new since also now first last just many after before very next most like then get buy free use best used online shall does did those ought must while whose both through still every only come make made take'.split(
    ' ',
  ),
);
function relevant(line) {
  const [a, b, n] = line.split(' ');
  return (
    n >= 6500000 &&
    /^[a-z]{3,}$/.test(a) &&
    /^[a-z]{3,}$/.test(b) &&
    !stop.has(a) &&
    !stop.has(b) &&
    (pairs.has(a) || pairs.has(b))
  );
}
if (process.argv[2]) {
  const lines = readFileSync(process.argv[2], 'utf8').split(/\r?\n/).filter(relevant);
  writeFileSync('catalog/bigrams.txt', lines.join('\n') + '\n');
}
const counts = new Map();
for (const line of readFileSync('catalog/bigrams.txt', 'utf8').trim().split('\n')) {
  const [a, b, n] = line.split(' ');
  if (relevant(line)) counts.set(a + ' ' + b, Number(n));
}
const rules = new Map();
function index(phrase, weight) {
  const words = phrase.split(' ');
  for (const [i, word] of words.entries()) {
    for (const from of reverse.get(word) || []) {
      const variant = words.map((w, k) => (i === k ? from : w)).join(' ');
      if (weight < Infinity && (counts.has(variant) || stop.has(from) || weight < 10000000))
        continue;
      const prior = rules.get(variant);
      if (!prior || prior.weight < weight) rules.set(variant, { i, word, weight });
    }
  }
}
const reverse = new Map();
for (const [from, targets] of pairs) {
  for (const to of targets) {
    if (!reverse.has(to)) reverse.set(to, new Set());
    reverse.get(to).add(from);
  }
}
for (const [phrase, weight] of counts) index(phrase, weight);
// Specific book titles and natural phrases can be rare in a web corpus.
for (const phrase of readFileSync('catalog/phrases.txt', 'utf8').trim().split(/\r?\n/))
  index(phrase, Infinity);
const compact = Object.fromEntries(
  [...rules].map(([variant, { i, word }]) => [variant, [i, word]]),
);
writeFileSync('src/main/assets/context.json', JSON.stringify(compact));
