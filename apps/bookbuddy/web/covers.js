import jackets from '../catalog/jackets.json' with { type: 'json' };
import { picks } from './explore.js';
import { normalize } from './search.js';

const titles = new Map(picks.map((p) => [p.key, p]));
const pending = new Map(),
  active = new Map(),
  recent = new Map(),
  failed = new Map();
const edition = (p) => (jackets[p.coverId].isbn ? '/jacket/' + p.coverId : '');
const valid = /^[a-f0-9-]{36}$/;

export function matchPick(row) {
  if (!row.author || row.article || row.author === 'On this device') return;
  const title = row.title.split(/[:：]|\s+[–—-]\s+/)[0];
  const p = titles.get(normalize(row.title)) || titles.get(normalize(title));
  if (p && normalize(row.author).split(' ').includes(p.name.split(' ').at(-1))) return p;
}

function art(p, path, alternate = '') {
  const cached = recent.get(path) || recent.get(alternate);
  const preview = p
    ? `<img alt="" class="art" decoding="async" loading="lazy" src="/preview/${p.coverId}">`
    : '';
  if (!path) return preview;
  return (
    (cached ? '' : preview) +
    `<img alt="" class="art" decoding="async" data-art="${path}" data-alt="${alternate}"${cached ? ' src="' + cached + '"' : ''}>`
  );
}
export const pickArt = (p) => art(p, edition(p));
export function bookArt(row) {
  const p = matchPick(row);
  const id = row.artId || row.id;
  if (!valid.test(id)) return p ? pickArt(p) : '';
  if (row.folder !== undefined) return art(null, '/local/' + id);
  const source = row.state === 'ready' || row.artId || row.cover || row.isbn ? '/cover/' + id : '';
  const shared = p ? edition(p) : '';
  if (row.state === 'ready' || row.audio) return art(p, source || shared, source ? shared : '');
  return art(p, shared || source, shared ? source : '');
}

function remember(path, url) {
  recent.delete(path);
  recent.set(path, url);
  if (recent.size > 96) {
    const key = recent.keys().next().value;
    URL.revokeObjectURL(recent.get(key));
    recent.delete(key);
  }
}
export function forgetArt(id) {
  for (const path of ['/local/' + id, '/cover/' + id]) {
    if (recent.has(path)) URL.revokeObjectURL(recent.get(path));
    recent.delete(path);
    failed.delete(path);
  }
}
function enqueue(path, img) {
  if (!path) return;
  if (recent.has(path)) {
    const url = recent.get(path);
    remember(path, url);
    if (img) img.src = url;
    return;
  }
  if (failed.get(path) > Date.now()) {
    if (img && img.dataset.alt && img.dataset.alt !== path) enqueue(img.dataset.alt, img);
    return;
  }
  let job = active.get(path) || pending.get(path);
  if (!job) {
    job = { path, images: new Set(), warm: !img };
    pending.set(path, job);
  }
  if (img) job.images.add(img);
}
async function load(job) {
  const { path, images } = job;
  active.set(path, job);
  try {
    const response = await fetch(path);
    if (!response.ok) throw Error('Missing artwork');
    const url = URL.createObjectURL(await response.blob());
    remember(path, url);
    for (const img of images) if (img.isConnected) img.src = url;
  } catch {
    failed.set(path, Date.now() + 30000);
    if (failed.size > 200) failed.delete(failed.keys().next().value);
    for (const img of images)
      if (img.isConnected && img.dataset.alt !== path) enqueue(img.dataset.alt, img);
  } finally {
    active.delete(path);
    run();
  }
}
function run() {
  if (document.hidden || active.size >= 4) return;
  const queue = [];
  for (const job of pending.values()) {
    let priority = 2;
    for (const img of job.images) {
      if (!img.isConnected) {
        job.images.delete(img);
        continue;
      }
      const rect = img.getBoundingClientRect();
      priority = Math.min(
        priority,
        rect.top < innerHeight && rect.bottom > 0 && rect.left < innerWidth && rect.right > 0
          ? 0
          : 1,
      );
    }
    if (priority === 2 && !job.warm) pending.delete(job.path);
    else queue.push({ job, priority });
  }
  for (const { job, priority } of queue.sort((a, b) => a.priority - b.priority)) {
    // Leave room for newly visible books while scrolling.
    if (active.size >= [4, 2, 1][priority]) break;
    pending.delete(job.path);
    void load(job);
  }
}
export function prefetch(picks) {
  if (navigator.connection?.saveData) return;
  for (const p of picks) enqueue(edition(p));
  run();
}
export function watchCovers() {
  const near = new IntersectionObserver(
    (entries) => {
      for (const { target: img, isIntersecting } of entries) {
        if (isIntersecting && img.isConnected && !img.hasAttribute('src'))
          enqueue(img.dataset.art, img);
        else pending.get(img.dataset.art)?.images.delete(img);
      }
      run();
    },
    { rootMargin: '320px 0px' },
  );
  const visit = (nodes, added) => {
    for (const node of nodes) {
      if (node.nodeType !== 1) continue;
      const update = (img) => {
        if (added) near.observe(img);
        else {
          near.unobserve(img);
          pending.get(img.dataset.art)?.images.delete(img);
        }
      };
      if (node.matches('img[data-art]')) update(node);
      node.querySelectorAll('img[data-art]').forEach(update);
    }
  };
  new MutationObserver((changes) => {
    for (const change of changes) {
      visit(change.removedNodes, false);
      visit(change.addedNodes, true);
    }
  }).observe(document.body, { subtree: true, childList: true });
  document.addEventListener('visibilitychange', run);
  window.addEventListener('online', () => {
    failed.clear();
    for (const img of document.querySelectorAll('img[data-art]:not([src])')) {
      near.unobserve(img);
      near.observe(img);
    }
  });
}
