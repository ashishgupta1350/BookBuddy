import { normalize } from './search.js';
const dim = 256;
export function encoder(bytes) {
  const [n, length] = new Uint32Array(bytes, 0, 2);
  const offset = 8 + Math.ceil(length / 4) * 4;
  const vocab = new Map(
    new TextDecoder()
      .decode(new Uint8Array(bytes, 8, length))
      .trim()
      .split(/\r?\n/)
      .map((w, i) => [w, i]),
  );
  const scales = new Float32Array(bytes, offset, n);
  const vectors = new Int8Array(bytes, offset + 4 * n, n * dim);
  // Greedy WordPiece segmentation. Avoid keeping partial tokens for unknown words.
  return (text) => {
    const v = new Float32Array(dim);
    for (const word of normalize(text).split(' ')) {
      if (
        word.length > 40 ||
        /^(a|an|of|the|and|to|in|for|on|about|with|my|i|how|can|me|is|that|are|it|from|or|your|you|as|at|this)$/.test(
          word,
        )
      )
        continue;
      const ids = [];
      let start = 0;
      while (start < word.length) {
        let end = word.length,
          id;
        while (end > start) {
          id = vocab.get((start ? '##' : '') + word.slice(start, end));
          if (id !== undefined) break;
          end--;
        }
        if (id === undefined) break;
        ids.push(id);
        start = end;
      }
      if (start !== word.length) continue;
      for (const id of ids)
        for (let j = 0; j < dim; j++) v[j] += vectors[id * dim + j] * scales[id];
    }
    const norm = Math.hypot(...v) || 1;
    return v.map((x) => x / norm);
  };
}
export function matcher(model, subjects) {
  const encode = encoder(model);
  const [size, len] = new Uint32Array(subjects, 0, 2);
  const rows = JSON.parse(new TextDecoder().decode(new Uint8Array(subjects, 8, len)));
  const vectors = new Int8Array(subjects, 8 + len, size * dim);
  const titles = new Set(rows.map(([title]) => normalize(title)));
  return (phrase) => {
    if (titles.has(normalize(phrase))) return null;
    const v = encode(phrase);
    let best = null,
      high = 0;
    for (let i = 0; i < size; i++) {
      let dot = 0;
      for (let j = 0; j < dim; j++) dot += vectors[i * dim + j] * v[j];
      const [title, author, featured] = rows[i];
      const score = dot / 127 + (featured ? 0.06 : 0);
      if (score > high) {
        high = score;
        best = { title, author, score };
      }
    }
    return best;
  };
}
let loading;
export function releaseModel() {
  loading = undefined;
}
async function load(name) {
  const response = await fetch('/' + name + '.bin');
  if (!response.ok) throw Error('Missing local model');
  return response.arrayBuffer();
}
export async function topicFor(text, index, match) {
  const key = normalize(text);
  if (
    /\bby\b|\d|[^\x00-\x7f]/.test(key) ||
    index?.titles.some((r) => r.kind !== 'Topic' && r.key === key)
  )
    return;
  const phrase = key
    .replace(
      /^(?:(?:please )?(?:find|suggest|recommend|show)(?: me)? )?(?:a |some |best |good )?(?:books?|novels?|stories|audiobooks?) (?:about|on|for|like|where|to|that) /,
      '',
    )
    .replace(/^how (?:to|do i|can i) /, '');
  const explicit = phrase !== key;
  if (phrase.length < 4 || (!explicit && phrase.split(' ').length < 2)) return;
  if (!match) {
    loading ??= Promise.all([load('vectors'), load('subjects')]).then(([model, subjects]) =>
      matcher(model, subjects),
    );
    try {
      match = await loading;
    } catch {
      releaseModel();
      return;
    }
  }
  const candidate = match(phrase);
  if (candidate && candidate.score >= (explicit ? 0.49 : 0.59)) return candidate;
  // An unindexed topic can still be looked up without the question prefix.
  if (explicit) return { title: phrase };
}

// Keep literal matches and pagination. A local prediction is never a book result.
export async function topicLookup(text, topic, run) {
  const [literal, extra] = await Promise.allSettled([run(text), run(topic.title)]);
  const first = literal.value,
    second = extra.value;
  const key = normalize(text);
  const exact = (r) => normalize(r.title.split(/[:：]/)[0]) === key || normalize(r.author) === key;
  if (first?.rows.some(exact)) return { ...first, effective: text };
  const title = normalize(topic.title).replace(/^the /, '');
  const matches =
    second?.rows.filter((row) => {
      if (!topic.author) return true;
      const name = normalize(row.title).replace(/^the /, '');
      const author = ' ' + normalize(row.author) + ' ';
      return (
        (name === title || name.startsWith(title + ' ')) &&
        author.includes(' ' + normalize(topic.author) + ' ') &&
        !/\b(summary|workbook|study guide|analysis of|play script)\b/.test(name)
      );
    }) || [];
  if (!matches.length) {
    if (!first) throw literal.reason;
    return { ...first, effective: text };
  }
  const seen = new Set(matches.map((r) => r.id));
  const additional = first?.rows.filter((r) => !seen.has(r.id)) || [];
  const page = topic.author ? first : second;
  return {
    ...page,
    rows: [...matches, ...additional],
    topic: topic.title,
    effective: topic.author ? text : topic.title,
  };
}
