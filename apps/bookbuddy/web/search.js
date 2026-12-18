export function normalize(text) {
  return (text || '')
    .toLowerCase()
    .normalize('NFKD')
    .replace(/\p{M}/gu, '')
    .replace(/['’]/g, '')
    .replace(/&/g, ' and ')
    .replace(/[^\p{L}\p{N}]+/gu, ' ')
    .trim();
}

// Optimal string alignment distance. A swap of neighboring letters costs one edit.
function distance(a, b, limit) {
  if (a === b) return 0;
  if (Math.abs(a.length - b.length) > limit || !limit) return Infinity;
  let older = [],
    prev = [],
    next = [];
  for (let j = 0; j <= b.length; j++) prev[j] = j;
  for (let i = 1; i <= a.length; i++) {
    let best = (next[0] = i);
    for (let j = 1; j <= b.length; j++) {
      let n = Math.min(prev[j] + 1, next[j - 1] + 1, prev[j - 1] + (a[i - 1] !== b[j - 1]));
      if (i > 1 && j > 1 && a[i - 1] === b[j - 2] && a[i - 2] === b[j - 1])
        n = Math.min(n, older[j - 2] + 1);
      next[j] = n;
      if (n < best) best = n;
    }
    if (best > limit) return Infinity;
    [older, prev, next] = [prev, next, older];
  }
  return prev[b.length] <= limit ? prev[b.length] : Infinity;
}

const topics = [
  ['personal finance', 'money management', 'budgeting', 'saving money'],
  ['investing', 'investment', 'stock market', 'wealth'],
  ['entrepreneurship', 'startups', 'small business', 'business strategy'],
  ['leadership', 'management', 'teamwork'],
  ['habits', 'behavior change', 'self discipline', 'routines'],
  ['self help', 'personal development', 'self improvement'],
  ['productivity', 'time management', 'focus', 'deep work'],
  ['mindfulness', 'meditation', 'stress relief'],
  ['psychology', 'human behavior', 'mental health'],
  ['anxiety', 'stress', 'worry'],
  ['parenting', 'child development', 'raising children'],
  ['relationships', 'communication', 'marriage'],
  ['science fiction', 'sci fi', 'space opera', 'dystopian fiction'],
  ['fantasy', 'magic', 'mythology'],
  ['mystery', 'detective fiction', 'crime fiction', 'thriller'],
  ['romance', 'love stories', 'romantic fiction'],
  ['biography', 'memoir', 'autobiography'],
  ['library', 'libraries', 'librarian', 'bookshop'],
  ['artificial intelligence', 'machine learning', 'deep learning', 'AI'],
  ['coding', 'programming', 'software development'],
  ['cooking', 'recipes', 'cookbook'],
  ['history', 'world history', 'civilization'],
  ['philosophy', 'stoicism', 'ethics'],
  ['children', 'kids', 'bedtime stories', 'fairy tales'],
];
const starters = [
  ['The Midnight Library', 'Matt Haig'],
  ['The Library Book', 'Susan Orlean'],
  ['The Mom Test', 'Rob Fitzpatrick'],
  ['Power and Prediction', 'Ajay Agrawal'],
  ['Atomic Habits', 'James Clear'],
  ['Rich Dad Poor Dad', 'Robert Kiyosaki'],
  ['The Psychology of Money', 'Morgan Housel'],
  ['Deep Work', 'Cal Newport'],
  ['The Hobbit', 'J. R. R. Tolkien'],
  ['Pride and Prejudice', 'Jane Austen'],
  ['The Time Machine', 'H. G. Wells'],
  ['The Great Gatsby', 'F. Scott Fitzgerald'],
  ['The Adventures of Sherlock Holmes', 'Arthur Conan Doyle'],
  ['Jane Eyre', 'Charlotte Brontë'],
  ['A Tale of Two Cities', 'Charles Dickens'],
  ['The Alchemist', 'Paulo Coelho'],
  ['Harry Potter', 'J. K. Rowling'],
  ['The Lord of the Rings', 'J. R. R. Tolkien'],
  ['Thinking, Fast and Slow', 'Daniel Kahneman'],
  ['The Little Prince', 'Antoine de Saint-Exupéry'],
];

const important = (key) =>
  key.split(' ').filter((w) => w && !/^(the|an|a|and|of|by|in|to|for)$/.test(w));
const sameWords = (a, b) =>
  important(a).sort().join(' ') === important(b).sort().join(' ') && important(a).length >= 2;
export function makeIndex(words, entries) {
  const titles = [],
    seen = new Set();
  function add(text, kind) {
    const key = normalize(text);
    if (key.length < 3 || key.length > 100 || seen.has(key)) return;
    seen.add(key);
    titles.push({ text, kind, key, tokens: important(key) });
  }
  for (const [title, author] of starters) {
    add(title, 'Title');
    add(author, 'Author');
  }
  for (const topic of topics.flat()) add(topic, 'Topic');
  for (const line of entries.split('\n')) {
    const [kind, text] = line.split('\t');
    if (text) add(text, kind === 'A' ? 'Author' : 'Title');
  }
  const vocabulary = new Set(words.split('\n'));
  for (const word of normalize([...starters.flat(), ...topics.flat()].join(' ')).split(' '))
    vocabulary.add(word);
  return { vocabulary, titles };
}

function spelling(word, vocabulary) {
  if (vocabulary.has(word) || !/^[a-z]{4,22}$/.test(word)) return word;
  let best = word,
    cost = Infinity;
  for (const candidate of vocabulary) {
    const limit = word.length >= 7 && candidate.length >= 6 ? 2 : 1;
    if (Math.abs(candidate.length - word.length) > limit) continue;
    const d = distance(word, candidate, limit);
    if (!Number.isFinite(d)) continue;
    const score = d * 10 + (candidate[0] === word[0] ? 0 : 2) + (candidate[1] === word[1] ? 0 : 1);
    if (score < cost) {
      cost = score;
      best = candidate;
    }
    if (cost === 10) break;
  }
  return best;
}

export function alternative(text, index, authorOnly = false) {
  if (!index || text.length > 160) return '';
  const key = normalize(text);
  if (!key || index.titles.some((row) => row.key === key)) return '';
  // Whole titles disambiguate "Hary Poter" from two unrelated common words.
  const tokens = important(key);
  if (tokens.length >= 2 && tokens.length <= 10) {
    for (const row of index.titles) {
      if ((authorOnly && row.kind !== 'Author') || row.tokens.length !== tokens.length) continue;
      let cost = 0;
      for (let i = 0; i < tokens.length && cost <= 2; i++) {
        const part = tokens[i];
        cost += distance(part, row.tokens[i], part.length >= 7 ? 2 : part.length >= 4 ? 1 : 0);
      }
      if (cost > 0 && cost <= 2) return row.text;
    }
  }
  let changes = 0;
  const fixed = text.replace(/[\p{L}\p{N}]+/gu, (part) => {
    if (changes >= 2 || !/^[a-z]{4,22}$/i.test(part)) return part;
    const lower = part.toLowerCase(),
      replacement = spelling(lower, index.vocabulary);
    if (lower === replacement) return part;
    changes++;
    return part[0] === lower[0] ? replacement : replacement[0].toUpperCase() + replacement.slice(1);
  });
  // Restore the order and articles of a known title when the keywords agree.
  const target = normalize(fixed);
  if (!authorOnly && important(target).length >= 2) {
    const hit = index.titles.find((r) => r.kind === 'Title' && sameWords(target, r.key));
    if (hit && hit.key !== key && !hit.key.includes(key)) return hit.text;
  }
  return changes && fixed.length <= 160 ? fixed : '';
}

export function remember(history, text) {
  const key = normalize(text);
  return key ? [text, ...history.filter((s) => normalize(s) !== key)].slice(0, 12) : history;
}

export function complete(text, history, index, books, authorOnly = false) {
  const key = normalize(text);
  const candidates = history.map((text) => ({ text, kind: 'Recent', key: normalize(text) }));
  if (key.length >= 2) {
    for (const b of books) {
      if (!authorOnly) candidates.push({ text: b.title, kind: 'Title', key: normalize(b.title) });
      if (b.author) candidates.push({ text: b.author, kind: 'Author', key: normalize(b.author) });
    }
    if (index)
      for (const row of index.titles)
        if (!authorOnly || row.kind === 'Author') candidates.push(row);
  }
  const parts = key.split(' ');
  const seen = new Set(),
    matches = [];
  for (const row of candidates) {
    if (seen.has(row.key) || !row.key || row.text.length > 160) continue;
    const score = row.key.startsWith(key)
      ? 0
      : row.key.includes(' ' + key)
        ? 1
        : parts.length > 1 && parts.every((w) => (' ' + row.key).includes(' ' + w))
          ? 2
          : -1;
    if (score < 0) continue;
    seen.add(row.key);
    matches.push({
      ...row,
      score: score + (row.kind === 'Topic' ? 1.5 : row.kind === 'Author' && !authorOnly ? 1.1 : 0),
    });
  }
  return matches.sort((a, b) => a.score - b.score).slice(0, 5);
}

// This function only builds labels. Related terms are never submitted automatically.
export function related(text, rows, authorOnly = false) {
  const key = normalize(text),
    found = new Map();
  const add = (value) => {
    const clean = normalize(value);
    if (clean && clean !== key && value.length <= 75 && !found.has(clean)) found.set(clean, value);
  };
  if (!authorOnly)
    for (const group of topics) if (group.some((t) => normalize(t) === key)) group.forEach(add);
  for (const row of rows.slice(0, 5)) {
    if (!authorOnly && row.author && !/^(unknown|various|anonymous|nan)$/i.test(row.author))
      add(row.author);
    add(row.title?.split(/[:：]|\s+[–—-]\s+/)[0]);
  }
  if (found.size === 0 && important(key).length > 1) important(key).forEach(add);
  return [...found.values()].slice(0, 4);
}

export function localMatches(rows, text, describe) {
  const key = normalize(text);
  if (!key) return rows;
  const terms = key.split(' ');
  const groups = [[], [], []];
  for (const row of rows) {
    const name = normalize(describe(row));
    if (name.includes(key)) {
      groups[0].push(row);
      continue;
    }
    const words = name.split(' ');
    if (terms.every((term) => words.some((w) => w.startsWith(term)))) groups[1].push(row);
    else if (
      terms.every((term) =>
        words.some(
          (w) =>
            w.startsWith(term) ||
            (term.length >= 4 &&
              term.length <= 32 &&
              distance(term, w, term.length >= 7 ? 2 : 1) < Infinity),
        ),
      )
    )
      groups[2].push(row);
  }
  return groups.flat();
}

export function filterRows(rows, filters) {
  const result = [];
  for (const row of rows) {
    if (filters.language && row.language !== filters.language) continue;
    if (filters.play && !row.archive && !row.direct) continue;
    const keep = (f) =>
      (!filters.format || f.format === filters.format) && (!filters.readable || f.canRead);
    if (!row.editions) {
      if (keep(row)) result.push(row);
      continue;
    }
    const editions = row.editions.filter(keep);
    if (editions.length)
      result.push({
        ...row,
        ...editions[0],
        editions,
        artId: row.artId || (row.cover ? row.id : undefined),
      });
  }
  return result;
}

// Keep the literal query for real titles and names, including uncommon spellings.
// At most one alternate request, in parallel so a slow catalog doesn't double the wait.
export async function lookup(text, other, run) {
  if (!other) return { ...(await run(text)), effective: text };
  const [literal, alternate] = await Promise.allSettled([run(text), run(other)]);
  const first = literal.value,
    second = alternate.value;
  if (!first && !second?.rows.length) throw literal.reason;
  const key = normalize(text);
  const exact = first?.rows.some(
    (r) => normalize(r.title.split(/[:：]/)[0]) === key || normalize(r.author) === key,
  );
  if (second?.rows.length && !exact) return { ...second, effective: other };
  return { ...first, effective: text, suggestion: second?.rows.length ? other : '' };
}
