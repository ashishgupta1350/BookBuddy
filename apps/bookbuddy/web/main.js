import { watchCovers, pickArt, bookArt, prefetch, forgetArt } from './covers.js';
import { picks, genres, recommend, signals } from './explore.js';
import { dayKey } from './reading.js';
import { activity } from './activity.js';
import { topicFor, topicLookup, releaseModel } from './semantic.js';
import {
  alternative,
  authorList,
  complete,
  filterRows,
  localMatches,
  lookup,
  makeIndex,
  normalize,
  related,
  remember,
} from './search.js';
import {
  History,
  SlidersHorizontal,
  BookOpen,
  FolderOpen,
  Square,
  Bookmark,
  BookmarkPlus,
  LibraryBig,
  Compass,
  ArrowDownToLine,
  Headphones,
  Plus,
  Info,
  Settings,
  Moon,
  Sparkles,
  Target,
  PartyPopper,
  ListFilter,
  Search,
  ArrowRight,
  X,
  ChevronLeft,
  ChevronRight,
  List,
  Play,
  Pause,
  SkipBack,
  SkipForward,
  RotateCcw,
  RotateCw,
  MoreHorizontal,
  Check,
  Trash2,
  Download,
  Type,
  Minus,
  StopCircle,
  ZoomIn,
  Mountain,
  Feather,
  Sun,
  Star,
  Flower2,
} from 'lucide';
import '../../../packages/foliate-js/view.js';
import { DocumentLoader } from '../../readest-app/src/libs/document.ts';
import { themes } from '../../readest-app/src/styles/themes.ts';
import { AudiobookTimeline } from '../../readest-app/src/services/audiobook/AudiobookTimeline.ts';

const $ = (id) => document.getElementById(id),
  app = $('app'),
  sheet = $('sheet');
const esc = (s) =>
  String(s ?? '')
    .replaceAll('&', '&amp;')
    .replaceAll('<', '&lt;')
    .replaceAll('>', '&gt;')
    .replaceAll('"', '&quot;');
function editionInfo(book) {
  if (book.audio && book.info !== 'Imported' && !/\d/.test(book.info || '')) return '';
  return book.info === book.source ? '' : book.info;
}
function downloadStatus(book) {
  const detail = book.detail || '';
  if (
    book.state === 'error' &&
    /mirror|catalog unavailable|resolve host|failed to connect|https?:\/\/|archive|libgen|audiobookbay|\b[a-z\d-]+\.(?:com|org|net|io|li|is|lu|bz|vg)\b/i.test(
      detail,
    )
  )
    return 'Could not get this download. Retry or choose another edition.';
  return detail.replace(/^.+ · (Track \d+)/, 'Downloading $1');
}
const ico = (icon, n = 21) =>
  `<svg width="${n}" height="${n}" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.85" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true">${icon
    .map(
      ([tag, attrs]) =>
        `<${tag} ${Object.entries(attrs)
          .map(([k, v]) => `${k}="${v}"`)
          .join(' ')}/>`,
    )
    .join('')}</svg>`;
const btn = (op, i, name, cls = 'round', size = 21) =>
  `<button class="${cls}" aria-label="${name}" data-do="${op}">${ico(i, size)}</button>`;
const pending = new Map();
let token = 0;
androidBridge.onmessage = (e) => {
  const m = JSON.parse(e.data),
    pair = pending.get(m.token);
  if (!pair) return;
  pending.delete(m.token);
  m.error ? pair.reject(Error(m.error)) : pair.resolve(m.data);
};
function call(op, data = {}) {
  return new Promise((resolve, reject) => {
    pending.set(++token, { resolve, reject });
    androidBridge.postMessage(JSON.stringify({ op, token, ...data }));
  });
}
let timeout;
function toast(msg) {
  clearTimeout(timeout);
  $('toast').textContent = msg;
  timeout = setTimeout(() => ($('toast').textContent = ''), 3900);
}
window.onunhandledrejection = (e) => toast(e.reason?.message || 'Please try again');
let tab = 'discover',
  audio = false,
  audioNotice = '',
  query = '',
  results = [],
  allRows = [],
  filters = {},
  effective = '',
  suggestion = '',
  topicName = '',
  nextPage = 0,
  nextTerms = '',
  loadingMore = false,
  relatedOpen = false,
  libraryQuery = '',
  scope = 'books',
  searchId = 0,
  busy = false,
  error = '',
  books = [],
  current = null,
  playing = {},
  libFilter = 'all',
  downloadFilter = 'all',
  position = 0;
const storage = localStorage;
const prefs = {
  dark: false,
  semantic: false,
  audiobooks: true,
  history: true,
  suggestions: true,
  tracking: true,
  celebrate: true,
  personalize: true,
  coverBudget: 100,
};
const reading = activity({ prefs, modal, ico, btn, esc, $, call });
function visible(b) {
  return (
    prefs.audiobooks ||
    !(b.audio || ['m4b', 'mp3', 'm4a', 'aac', 'ogg', 'flac', 'opus', 'wav'].includes(b.format))
  );
}
function saved(b) {
  return b.state === 'ready' && visible(b);
}
function appearance() {
  document.documentElement.classList.toggle('dark', prefs.dark);
  document.documentElement.classList.toggle('no-audio', !prefs.audiobooks);
}
const brand = `<div class="word"><svg width="32" height="32" viewBox="0 0 32 32"><rect rx="10" width="32" height="32" fill="#12584a"/><path fill="#fff8e8" d="M5 9Q10 8 15 11V25Q10 22 5 23ZM17 11Q22 8 27 9V23Q22 22 17 25Z"/><path fill="#ef945e" d="M20 7H24V16L22 14L20 16Z"/></svg>BookBuddy</div>`;
const header = () =>
  `<header>${brand}<div class="line">${reading.button() + btn('settings', Settings, 'Settings', 'round flat tiny')}${btn('import', Plus, 'Import from device')}</div></header>`;
const nav = () =>
  `<div id="mini"></div><nav>${[
    ['discover', 'Discover', Compass],
    ['explore', 'Explore', Sparkles],
    ['library', 'Library', LibraryBig],
    ['transfers', 'Downloads', ArrowDownToLine],
    ['device', 'On device', FolderOpen],
  ]
    .map(
      ([t, name, i]) =>
        `<button data-do="tab:${t}" class="${t === tab ? 'chosen' : ''}"><span>${ico(i, 22)}</span>${name}</button>`,
    )
    .join('')}</nav>`;
const landscape = `<svg viewBox="0 0 340 188" aria-hidden="true">
<defs><linearGradient id="mist"><stop stop-color="#103f38" offset="30%"/><stop stop-color="#103f38" stop-opacity="0" offset="85%"/></linearGradient></defs>
<path fill="#246055" d="M0 0H340V188H0z"/><circle cx="273" cy="64" r="34" fill="#ffbc78"/>
<path fill="#efac69" d="M216 95L264 60L272 65L297 46L340 74V167H210Z"/>
<path fill="#91ac8d" d="M115 126L214 66L238 81L266 97L321 58L340 50V188H115Z"/>
<path fill="#518978" d="M56 167L195 87L255 112L309 82L340 88V188H56Z"/>
<path fill="#9ecbb0" d="M0 130H340V188H0Z"/><path fill="#ffe0a5" d="M254 132H287L267 136L284 139H249L266 135Z M260 142H280L245 146Z"/>
<path fill="#215c4e" d="M20 82L185 102L266 131H0Z M340 98Q297 132 272 132H340Z"/>
<path fill="#092f2c" d="M0 146L97 128Q227 187 340 118V188H0Z"/>
${[
  [306, 148, 50],
  [321, 146, 83],
  [337, 150, 49],
  [288, 159, 43],
  [271, 167, 32],
  [223, 178, 30],
  [255, 170, 26],
  [192, 166, 48],
  [211, 176, 62],
]
  .map(
    ([x, y, h]) =>
      `<path fill="#092f2c" transform="translate(${x} ${y}) scale(${h / 60})" d="M0 -60L-7 -34L-3 -37L-10 -20L-5 -23L-14 -5L-2 -8V5H2V-8L14 -5L5 -23L10 -20L3 -37L7 -34Z"/>`,
  )
  .join('')}
<path fill="url(#mist)" d="M0 0H340V188H0Z"/><path d="M217 36q6 -2 10 4q1 -7 9 -9m-5 -10q5 0 7 4q2 -5 7 -6" stroke="#103f38" stroke-width="2" fill="none"/></svg>`;
// Cache small covers extracted on device. Leave room for reading positions.
async function cacheCover(book, id) {
  try {
    if (storage[id + 'cover'] || !book.getCover) return;
    const blob = await book.getCover();
    if (!blob || blob.size > 8000000) return;
    const image = await createImageBitmap(blob, { resizeWidth: 148 });
    const canvas = document.createElement('canvas');
    canvas.width = 148;
    canvas.height = 212;
    canvas.getContext('2d').drawImage(image, 0, 0, 148, 212);
    image.close();
    const thumb = canvas.toDataURL('image/jpeg', 0.78);
    if (thumb.length < 40000 && Object.keys(storage).filter((k) => k.endsWith('cover')).length < 80)
      storage[id + 'cover'] = thumb;
  } catch {
    /* No usable cover, keep the generated one. */
  }
}
function cover(row, big = false) {
  const thumb = storage[row.id + 'cover'];
  if (thumb?.startsWith('data:image/jpeg;base64,'))
    return (
      '<img alt="" class="cover ' +
      (big ? 'big' : '') +
      '" style="padding:0" src="' +
      esc(thumb) +
      '">'
    );
  const n = [...row.title].reduce((a, b) => a + b.charCodeAt(0), 0) % 6;
  return `<div class="cover ${big ? 'big' : ''}" style="background:${['#204e54', '#925336', '#835267', '#34557c', '#506345', '#604b37'][n]}"><span class="crop">${esc(row.title)}</span>${ico(row.audio ? Headphones : [Mountain, Sun, Feather, Star, Flower2, BookOpen][n], 22)}${bookArt(row)}</div>`;
}
document.addEventListener(
  'load',
  (e) => {
    if (e.target.matches?.('.art')) e.target.classList.add('loaded');
  },
  true,
);
const record = (id) => books.find((b) => b.id === id);
// Match the main title, language and at least one author's full name.
// Preserve each original record and file ID for the format picker.
function groupBooks(rows) {
  const clean = (s) =>
    s
      .toLowerCase()
      .normalize('NFKC')
      .replace(/[^\p{L}\p{N}]+/gu, ' ')
      .trim();
  const groups = [];
  for (const r of rows) {
    const title = clean(r.title.split(/[:：]|\s+[–—-]\s+/)[0]);
    const author = clean(r.author).split(' ').filter(Boolean);
    const match =
      !r.article &&
      title &&
      groups.find((g) => {
        if (g.article || g.language !== r.language || g.main !== title) return false;
        if (g.author.split(';').length !== r.author.split(';').length) return false;
        const shared = g.words.filter((x) => author.includes(x)).length;
        return (
          (author.length && shared === Math.min(author.length, g.words.length) && shared >= 2) ||
          (g.author === r.author && g.title === r.title)
        );
      });
    if (match) {
      match.editions.push(r);
      if (!match.cover && !match.isbn && (r.cover || r.isbn)) match.artId = r.id;
    } else groups.push({ ...r, main: title, words: author, editions: [r] });
  }
  return groups;
}
function authors(value) {
  const { names, preview, long } = authorList(value);
  if (!long) return `<small class="crop">${esc(preview)}</small>`;
  return `<details class="author-list${names.length === 1 ? ' single' : ''}"><summary><span class="crop">${esc(preview)}</span></summary><div class="names" tabindex="0" aria-label="Author list">${names.map((name) => `<div>${esc(name)}</div>`).join('')}</div></details>`;
}
function editions(group, selected) {
  const files = group.editions,
    chosen = files.find((f) => f.id === selected) || files[0];
  const formats = [...new Set(files.map((f) => f.format))];
  const saved = record(chosen.id);
  const action =
    saved?.state === 'ready' ? 'open' : saved?.state === 'working' ? 'manage' : 'download';
  modal(
    'Choose edition',
    `<div class="edition">${cover(chosen.cover ? chosen : group)}<div><h3>${esc(chosen.title)}</h3>${authors(chosen.author)}</div></div>
 <div class="chips">${formats.map((f) => `<button class="${chosen.format === f ? 'chosen' : ''}" data-do="edition:${files.find((v) => v.format === f).id}">${esc(f.toUpperCase())}</button>`).join('')}</div>
 ${files
   .filter((f) => f.format === chosen.format)
   .map(
     (f) =>
       `<button class="row option" data-do="edition:${f.id}"><span class="fill">${esc(f.info)}</span>${chosen.id === f.id ? ico(Check, 18) : ''}</button>`,
   )
   .join('')}
 ${chosen.canRead ? `<p class="hint">Only download books you have permission to use.</p><button class="wide cta" data-do="${action}:${chosen.id}">${action === 'open' ? 'Read now' : action === 'manage' ? 'Manage download' : 'Download ' + esc(chosen.format.toUpperCase())}</button>` : '<p>Choose another format to read this book.</p>'}`,
  );
}
function row(r) {
  const b = record(r.id),
    ready = b?.state === 'ready',
    inShelf = tab === 'library',
    op = r.editions ? 'edition' : ready ? 'open' : b ? 'manage' : 'detail',
    quickPlay = !!r.audio && !ready && (r.archive || r.direct);
  const pct = Number(storage[r.id + 'pct'] || 0);
  return `<div class="row"><div class="bookbutton" data-do="${op}:${r.id}">${cover(r)}<div class="fill"><button class="book-title"><span class="crop">${esc(r.title)}</span></button>${authors(r.author)}
 <small>${[...new Set((r.editions || [r]).map((f) => f.format))].map((f) => `<span class="mark">${esc(f.toUpperCase())}</span>`).join(' ')} ${esc(inShelf && pct ? pct + '% complete' : r.editions?.length > 1 ? [r.language, r.editions.length + ' editions'].filter(Boolean).join(' · ') : editionInfo(r))}</small></div></div>${inShelf ? btn('manage:' + r.id, MoreHorizontal, 'Book options', 'round flat tiny') : quickPlay ? btn('stream:' + r.id, Play, 'Play now', 'round tiny', 18) : btn(op + ':' + r.id, ready ? Check : b ? ArrowRight : Download, r.editions ? 'Choose edition' : ready ? 'Open' : b ? 'Manage' : 'Download', 'round tiny', 18)}</div>`;
}

let genre = -1;
function recommendations() {
  const date = new Date();
  const personal = prefs.tracking && prefs.personalize;
  const history = personal ? signals(reading.history, books, storage, date) : [];
  return { personal, ...recommend(history, books, dayKey(date)) };
}
function explore() {
  const { personal, forYou, tailored, shelves } = recommendations();
  const cards = (list) =>
    list
      .map(
        (
          p,
        ) => `<button class="pick" data-do="pickBook:${p.id}" aria-label="Find ${esc(p.title)} by ${esc(p.author)}">
 <span aria-hidden="true" class="jacket design${p.id % 4}" style="--jacket:${['#174944', '#913f30', '#2f4165', '#713957', '#4d5932', '#713e26', '#38315e'][p.id % 7]}">
 <span>${esc(p.title)}</span>${ico([Mountain, Feather, Sun, Star, Flower2, BookOpen][p.id % 6], 34)}
 ${pickArt(p)}</span>
 <strong class="crop">${esc(p.title)}</strong><small class="crop">${esc(p.author)}</small></button>`,
      )
      .join('');
  const shelf = (title, rows, i) =>
    `<section class="genre"><div class="between"><h3>${esc(title)}</h3><button class="text" data-do="genre:${i}">See all ${ico(ChevronRight, 15)}</button></div><div class="rail">${cards(rows)}</div></section>`;
  const selected = genre === -1 ? forYou : picks.filter((p) => p.genre === genre);
  return `<div class="between"><h1>Explore</h1><button class="text" data-do="genres">${ico(ListFilter, 17)} Genres</button></div>
 ${
   genre === -1
     ? `<section class="personal"><h2>${tailored ? 'Based on your reads' : 'Today’s picks'}</h2>
 <p>${tailored ? 'More ' + esc(genres[forYou[0].genre].toLowerCase()) + ' and a few surprises.' : personal ? 'Read a little and your picks will adapt.' : 'A fresh mix of genres every day.'}</p>
 <div class="rail">${cards(selected)}</div></section>
 ${shelves.map((s) => shelf(s.name, s.books, s.i)).join('')}`
     : `<button class="text back-mix" data-do="genre:-1">${ico(ChevronLeft, 17)} All recommendations</button><h2>${esc(genres[genre])}</h2><div class="pick-grid">${cards(selected)}</div>`
 }`;
}
function discover() {
  const category = audio ? 'Audiobooks' : 'Ebooks';
  return `${!query ? `<div class="banner">${landscape}<span class="eyebrow">Discover</span><h1>${audio ? 'Stories worth<br>listening to.' : 'Find your<br>next read.'}</h1><button class="cta" data-do="focus">${ico(Search, 17)} Explore ${audio ? 'audio' : 'books'}</button></div>` : ''}
 <div class="segment media-filters"><button class="${!audio ? 'chosen' : ''}" data-do="source:book">${ico(BookOpen, 18)} Ebooks</button><button class="${audio ? 'chosen' : ''}" data-do="source:audio">${ico(Headphones, 18)} Audiobooks</button></div>

 <form id="search">${ico(Search, 20)}<input id="q" type="search" aria-label="Search BookBuddy" name="query" autocomplete="off" aria-controls="completions" aria-expanded="false" required maxlength="160" placeholder="Search BookBuddy" value="${esc(query)}"><button aria-label="Search" class="round">${ico(ArrowRight)}</button></form>
 <div id="completions" hidden></div>
 ${
   !query
     ? audio
       ? ''
       : books.some(saved)
         ? `<section><div class="between"><h2>Recently added</h2><button class="text" data-do="tab:library">See all</button></div>${books
             .filter(saved)
             .slice(0, 2)
             .map(row)
             .join('')}</section>`
         : `<section><button class="row" data-do="import">${ico(Plus)}<div class="fill"><h3>Open a local file</h3><small>EPUB, PDF${prefs.audiobooks ? ', MP3, M4B' : ''} and more</small></div>${ico(ChevronRight)}</button></section>`
     : `<section><div class="between"><h2>${category}</h2><button class="text" data-do="clear">Clear ${ico(X, 16)}</button></div>
 ${
   audio
     ? ''
     : `<div class="chips">${[
         ['books', 'Books'],
         ['author', 'Author'],
         ['all', 'All results'],
       ]
         .map(
           ([key, name]) =>
             `<button data-do="scope:${key}" class="${scope === key ? 'chosen' : ''}">${name}</button>`,
         )
         .join('')}</div>`
 }
 ${
   busy
     ? '<div class="empty"><div class="load"></div><p>Searching…</p></div>'
     : error
       ? `<div class="empty"><p>${esc(error)}</p><button class="cta secondary" data-do="retry">Try again</button></div>`
       : searchResults()
 }</section>`
 }`;
}
let local = { rows: [], folders: [] },
  localQuery = '',
  localFilter = 'all',
  localBusy = false,
  selecting = false,
  deviceLimit = 100,
  booksOnly = storage.deviceBooksOnly !== '0';
const selected = new Set();

function looksLikeBook(b) {
  if (!['pdf', 'mp3', 'm4a', 'aac', 'ogg', 'opus', 'flac', 'wav'].includes(b.format)) return true;
  const terms = (b.title + ' ' + b.folder).toLowerCase().replace(/[^\p{L}\p{N}]+/gu, ' ');
  return /\b(audio\s?books?|e\s?books?|books?|novels?|graphic novels?|reading library|textbooks?|book series|unabridged|abridged|narrated|chapters?)\b/.test(
    terms,
  );
}
function device() {
  const formats = [...new Set(local.rows.filter(visible).map((b) => b.format))].sort();
  return `<div class="between"><h1>On device</h1><button class="text" data-do="folder">${ico(Plus, 17)} Add folder</button></div>
  <div class="between auto-scan"><div><h3>Automatic scan</h3><small>${local.auto ? 'Shared storage access is on' : 'Find books in shared storage'}</small></div><button class="text" data-do="${local.auto ? 'autoOff' : 'autoPrompt'}">${local.auto ? 'Turn off' : 'Turn on'}</button></div>
  <p class="hint">${local.folders.length ? esc(local.folders.length + ' ' + (local.folders.length === 1 ? 'folder' : 'folders') + ' connected') : local.auto ? 'You can also add a folder.' : 'Choose a folder to find books on this device.'}</p>
  ${
    local.folders.length || local.auto
      ? `<div class="chips"><button class="${booksOnly ? 'chosen' : ''}" data-do="fileScope:books" aria-pressed="${booksOnly}">Books only</button><button class="${booksOnly ? '' : 'chosen'}" data-do="fileScope:all" aria-pressed="${!booksOnly}">All files</button></div>
  <p class="hint">${booksOnly ? (!prefs.audiobooks ? 'PDFs appear when their names or folders suggest books.' : 'PDFs and audio appear here when their names or folders suggest books. M4B audiobooks are always included.') : ''}</p>
  <div class="device-filters"><input id="localQuery" type="search" placeholder="Search files" aria-label="Search files" value="${esc(localQuery)}"><select id="localType" aria-label="File format"><option value="all">All formats</option>${formats.map((f) => `<option ${f === localFilter ? 'selected' : ''} value="${esc(f)}">${esc(f.toUpperCase())}</option>`).join('')}</select></div>
  <div class="between"><button class="text" data-do="selectFiles">${selecting ? 'Done' : 'Select files'}</button><button class="text" data-do="refreshFiles">Refresh</button></div>`
      : ''
  }
  <div id="deviceRows"></div>`;
}

function renderDeviceRows() {
  if (!$('deviceRows')) return;
  const rows = localMatches(
    local.rows.filter(
      (b) =>
        visible(b) &&
        (!booksOnly || looksLikeBook(b)) &&
        (localFilter === 'all' || b.format === localFilter),
    ),
    localQuery,
    (b) => b.title + ' ' + b.folder,
  );
  $('deviceRows').innerHTML =
    (selecting
      ? `<div class="between device-selection"><small>${selected.size} selected</small><button class="text red" data-do="confirmFiles" ${selected.size ? '' : 'disabled'}>${ico(Trash2, 16)} Delete</button></div>`
      : '') +
    (localBusy ? '<p class="hint">Scanning folders…</p>' : '') +
    (local.partial ? '<p class="hint">Some files could not be scanned.</p>' : '') +
    rows
      .slice(0, deviceLimit)
      .map(
        (
          b,
        ) => `<div class="row"><button class="bookbutton" data-do="${selecting ? 'toggleFile' : 'openFile'}:${b.id}" ${selecting && !b.canDelete ? 'disabled' : ''}>
    ${selecting ? `<span class="mark" aria-label="${selected.has(b.id) ? 'Selected' : 'Unselected'}">${ico(selected.has(b.id) ? Check : Square, 18)}</span>` : cover(b)}
    <div class="fill"><h3>${esc(b.title)}</h3><small><span class="mark">${esc(b.format.toUpperCase())}</span> ${esc(b.folder)}</small></div></button></div>`,
      )
      .join('') +
    (rows.length > deviceLimit
      ? `<button class="wide cta secondary" data-do="moreFiles">Show more files (${rows.length - deviceLimit})</button>`
      : '') +
    (!rows.length && !localBusy && (local.folders.length || local.auto)
      ? '<p class="hint">No files match.</p>'
      : '');
}

function bindDevice() {
  renderDeviceRows();
  if ($('localQuery'))
    $('localQuery').oninput = (e) => {
      localQuery = e.target.value;
      deviceLimit = 100;
      renderDeviceRows();
    };
  if ($('localType'))
    $('localType').onchange = (e) => {
      localFilter = e.target.value;
      deviceLimit = 100;
      renderDeviceRows();
    };
}

function showDevice(data) {
  const next = {
    rows: data.rows.sort((a, b) => a.title.localeCompare(b.title)),
    folders: data.folders,
    auto: data.auto,
    partial: data.partial,
  };
  if (JSON.stringify(local) === JSON.stringify(next)) {
    renderDeviceRows();
    return;
  }
  const searchFocused = document.activeElement === $('localQuery');
  const caret = searchFocused ? $('localQuery').selectionStart : null;
  local = next;
  if (localFilter !== 'all' && !local.rows.some((b) => b.format === localFilter))
    localFilter = 'all';
  const removable = new Set(local.rows.filter((b) => b.canDelete).map((b) => b.id));
  for (const id of selected) if (!removable.has(id)) selected.delete(id);
  if (tab === 'device' && !current) {
    render();
    if (searchFocused && $('localQuery')) {
      $('localQuery').focus({ preventScroll: true });
      if (caret !== null) $('localQuery').setSelectionRange(caret, caret);
    }
  }
}
let syncAgain = false;
async function refreshDevice(manual = false) {
  if (localBusy) {
    if (manual) syncAgain = true;
    return;
  }
  localBusy = true;
  if (manual) renderDeviceRows();
  try {
    const result = await call('deviceList', { manual });
    localBusy = false;
    showDevice(result);
  } catch (e) {
    if (manual) toast(e.message);
  } finally {
    localBusy = false;
    if (syncAgain) {
      syncAgain = false;
      void refreshDevice(true);
    }
  }
}

function library() {
  const all = books.filter(saved);
  return `<div class="between"><h1>My library</h1><small>${all.length} saved</small></div><div class="chips media-filters">${[
    ['all', 'All'],
    ['books', 'Ebooks'],
    ['audio', 'Audiobooks'],
  ]
    .map(
      ([k, t]) =>
        `<button data-do="filter:${k}" class="${libFilter === k ? 'chosen' : ''}">${t}</button>`,
    )
    .join(
      '',
    )}</div>${all.length ? `<input id="libraryQuery" type="search" aria-label="Search library" placeholder="Search title or author" value="${esc(libraryQuery)}">` : ''}<div id="libraryRows">${libraryRows()}</div>`;
}
function libraryRows() {
  const rows = localMatches(
    books.filter((b) => saved(b) && (libFilter === 'all' || b.audio === (libFilter === 'audio'))),
    libraryQuery,
    (b) => b.title + ' ' + (b.author || ''),
  );
  return rows.length
    ? rows.map(row).join('')
    : libraryQuery && books.some(saved)
      ? '<p class="hint">No matching books in this selection.</p>'
      : empty(
          BookOpen,
          'Your shelf is waiting',
          'Books you download or import will appear here for offline use.',
          'Find a book',
        );
}
function empty(i, t, p, label) {
  return `<div class="empty">${ico(i, 36)}<h2>${t}</h2><p>${p}</p><button class="cta" data-do="tab:discover">${label} ${ico(ArrowRight, 17)}</button></div>`;
}
function transfers() {
  const rows = books.filter(
    (b) =>
      (visible(b) || b.state === 'working') &&
      (b.state !== 'ready' || b.info !== 'Imported') &&
      (downloadFilter === 'all' || b.audio === (downloadFilter === 'audio')),
  );
  return `<h1>Downloads</h1><div class="chips media-filters" aria-label="Download type">${[
    ['all', 'All'],
    ['ebooks', 'Ebooks'],
    ['audio', 'Audiobooks'],
  ]
    .map(
      ([key, name]) =>
        `<button data-do="downloadFilter:${key}" aria-pressed="${downloadFilter === key}" class="${downloadFilter === key ? 'chosen' : ''}">${name}</button>`,
    )
    .join('')}</div>${
    rows.length
      ? rows
          .map(
            (
              b,
            ) => `<div class="row"><div class="fill"><button class="row" style="border:none;padding:0" data-do="manage:${b.id}">${cover(b)}<div class="fill"><h3>${esc(b.title)}</h3><small>${esc(downloadStatus(b))}</small></div>${ico(MoreHorizontal)}</button>
 ${b.pct >= 0 ? `<div class="meter"><i style="width:${b.pct}%"></i></div>` : ''}<div class="between"><small>${b.pct >= 0 ? b.pct + '%' : 'Connecting'}</small>
 ${b.state === 'working' ? '<button class="text" data-do="pause">Pause</button>' : b.state === 'ready' ? `<button class="text" data-do="open:${b.id}">${b.audio ? 'Listen' : 'Read'} ${ico(ArrowRight, 16)}</button>` : `<button class="text" data-do="detail:${b.id}">${b.state === 'error' ? 'Retry' : b.audio ? 'Resume' : 'Restart'}</button>`}</div></div></div>`,
          )
          .join('')
      : empty(
          Download,
          downloadFilter === 'audio'
            ? 'No audiobook downloads'
            : downloadFilter === 'ebooks'
              ? 'No ebook downloads'
              : 'No downloads yet',
          'Track progress here while your books are being saved.',
          'Explore books',
        )
  }`;
}
function render() {
  if (current) return;

  app.innerHTML = `<main>${header()}${tab === 'explore' ? explore() : tab === 'library' ? library() : tab === 'transfers' ? transfers() : tab === 'device' ? device() : discover()}</main>${nav()}`;
  mini();

  if (tab === 'device') bindDevice();
  if ($('libraryQuery'))
    $('libraryQuery').oninput = (e) => {
      libraryQuery = e.target.value;
      $('libraryRows').innerHTML = libraryRows();
    };
  if ($('search')) bindSearch();
}
function mini() {
  if (!$('mini')) return;
  app.classList.toggle('listening', !!playing.id);
  const b = playing.book || record(playing.id);
  $('mini').innerHTML = b
    ? `<div class="mini"><button class="fill" data-do="resumePlayer">${ico(Headphones)}<strong>${esc(b.title)}</strong></button>${btn('toggle', playing.wantPlay ? Pause : Play, 'Play or pause', 'flat')}${btn('stop', X, 'Stop audio', 'flat')}</div>`
    : '';
}
async function refresh() {
  books = (await call('list')).sort((a, b) => b.date - a.date);
  render();
}
function go(t) {
  tab = t;
  render();
  scrollTo(0, 0);
}
const indexReady = Promise.all(
  ['words', 'suggestions'].map(async (file) => {
    const response = await fetch('/' + file + '.txt');
    if (!response.ok) throw Error('Missing search index');
    return response.text();
  }),
)
  .then(([words, entries]) => makeIndex(words, entries))
  .catch(() => null);
let options = [],
  suggestionTimer;
const historyKey = () => (audio ? 'recentAudio' : 'recentBooks');
function recent() {
  if (!prefs.history) return [];
  try {
    return JSON.parse(storage[historyKey()] || '[]').filter((s) => typeof s === 'string');
  } catch {
    return [];
  }
}
function hideSuggestions() {
  clearTimeout(suggestionTimer);
  if (!$('completions')) return;
  $('completions').hidden = true;
  $('q').setAttribute('aria-expanded', 'false');
}
async function showSuggestions() {
  const input = $('q'),
    index = await indexReady;
  if (!input || document.activeElement !== input) return;
  const typed = input.value.trim(),
    history = recent();
  if (typed && !prefs.suggestions) return hideSuggestions();
  options = complete(
    typed,
    history,
    index,
    books.filter((b) => b.state === 'ready' && b.audio === audio),
    !audio && scope === 'author',
  );
  if (typed.length >= 4 && !options.length) {
    const guess = alternative(typed, index, !audio && scope === 'author');
    if (guess) options = [{ text: guess, kind: 'Suggestion' }];
  }
  if (!options.length) return hideSuggestions();
  $('completions').innerHTML =
    (typed
      ? ''
      : '<div class="between"><small>Recent searches</small><button class="text" data-do="clearHistory">Clear all</button></div>') +
    options
      .map(
        (item, i) =>
          `<div class="line"><button class="completion fill" data-do="suggest:${i}">${ico(item.kind === 'Recent' ? History : Search, 16)}<span class="fill crop">${esc(item.text)}</span>${item.kind !== 'Recent' ? `<small>${item.kind}</small>` : ''}</button>${item.kind === 'Recent' ? btn('forget:' + i, X, 'Remove recent search', 'round tiny flat', 16) : ''}</div>`,
      )
      .join('');
  $('completions').hidden = false;
  input.setAttribute('aria-expanded', 'true');
  keepSearchVisible();
}
function keepSearchVisible() {
  if ($('q') && document.activeElement === $('q')) {
    $('search').scrollIntoView({ block: 'start' });
  }
}
window.addEventListener('resize', keepSearchVisible);
function bindSearch() {
  $('search').onsubmit = (e) => {
    e.preventDefault();
    search($('q').value);
  };
  $('q').onfocus = () => {
    keepSearchVisible();
    showSuggestions();
  };
  $('q').oninput = () => {
    hideSuggestions();
    suggestionTimer = setTimeout(showSuggestions, 100);
  };
  $('q').onkeydown = (e) => {
    if (e.key === 'Escape') hideSuggestions();
    if (e.key === 'ArrowDown' && !$('completions').hidden) {
      e.preventDefault();
      $('completions').querySelector('.completion')?.focus();
    }
  };
}
document.addEventListener('pointerdown', (e) => {
  if (!e.target.closest('#search,#completions')) hideSuggestions();
});
const relatedTerms = () => related(effective, allRows, !audio && scope === 'author');
function searchResults() {
  const count = Object.values(filters).filter(Boolean).length;
  const terms = relatedTerms();
  const correction = topicName
    ? `<p class="hint correction">Topic match · <strong>${esc(topicName)}</strong><br><button class="text" data-do="literal">Search exact words instead</button></p>`
    : effective !== query
      ? `<p class="hint correction">Showing results for <strong>${esc(effective)}</strong><br><button class="text" data-do="literal">Search instead for “${esc(query)}”</button></p>`
      : suggestion
        ? `<button class="text correction" data-do="alternative">Did you mean “${esc(suggestion)}”?</button>`
        : '';
  return `${correction}
   <div class="between result-tools"><small aria-live="polite">${results.length} ${results.length === 1 ? 'result' : 'results'}</small>
   ${allRows.length ? `<button class="text" data-do="filters">${ico(SlidersHorizontal, 16)} Filters${count ? ' (' + count + ')' : ''}</button>` : ''}</div>
   ${
     terms.length
       ? `<button class="text related" data-do="related" aria-expanded="${relatedOpen}">Related searches ${ico(relatedOpen ? X : ChevronRight, 15)}</button>
   ${relatedOpen ? `<div class="chips">${terms.map((s, i) => `<button data-do="relatedTerm:${i}">${esc(s)}</button>`).join('')}</div>` : ''}`
       : ''
   }
   ${audio && results.some((r) => r.broadened) ? '<p class="hint">Possible title matches. Check the author before downloading.</p>' : ''}
   ${results.length ? results.map(row).join('') : count ? '<p class="hint">No matches in the loaded results. <button class="text" data-do="resetFilters">Clear filters</button></p>' : '<p class="hint">No matches here. Try a shorter title or the author’s name.</p>'}
   ${audioNotice ? `<p class="hint catalog-status">${esc(audioNotice)}</p>` : ''}
   ${nextPage ? `<button class="wide cta secondary" data-do="moreResults" ${loadingMore ? 'disabled' : ''}>${loadingMore ? 'Searching…' : 'Load more results'}</button>` : ''}`;
}
function showFilters() {
  function dropdown(key, label, values) {
    const choices = [...new Set(values.filter(Boolean))].sort();
    if (!choices.length) return '';
    return `<label>${label}<select id="filter-${key}"><option value="">All</option>${choices.map((v) => `<option value="${esc(v)}" ${filters[key] === v ? 'selected' : ''}>${esc(key === 'format' ? v.toUpperCase() : v)}</option>`).join('')}</select></label>`;
  }
  modal(
    'Filters',
    `<div class="search-filters">
    ${dropdown(
      'format',
      'Format',
      allRows.flatMap((r) => (r.editions || [r]).map((f) => f.format)),
    )}
    ${dropdown(
      'language',
      'Language',
      allRows.map((r) => r.language),
    )}
    <label><input type="checkbox" id="availability" ${filters.play || filters.readable ? 'checked' : ''}>${audio ? 'Play now only' : 'Readable in BookBuddy'}</label>
    <small>Filters apply to the results loaded so far.</small>
    <div class="between"><button class="text" data-do="resetFilters">Reset</button><button class="cta" data-do="applyFilters">Show results</button></div></div>`,
  );
}
function applyFilters(value) {
  filters = value;
  results = filterRows(allRows, filters);
  render();
}
function resetResults(str) {
  ++searchId;
  query = str.trim();
  if (!query) scope = 'books';
  busy = !!query;
  effective = query;
  error = topicName = suggestion = audioNotice = nextTerms = '';
  nextPage = 0;
  relatedOpen = loadingMore = false;
  allRows = results = [];
  filters = {};
}
async function search(str, literal = false) {
  resetResults(str);
  const id = searchId;
  go('discover');
  if (!query) return;
  try {
    const index = await indexReady;
    if (id !== searchId) return;
    const author = !audio && scope === 'author';
    const other = literal ? '' : alternative(query, index, author);
    const topic = prefs.semantic && !literal && !author ? await topicFor(query, index) : null;
    if (id !== searchId) return;
    const run = (text) =>
      call('search', { audio, query: text, page: 1, terms: '', all: scope === 'all', author });
    const data = topic ? await topicLookup(query, topic, run) : await lookup(query, other, run);
    if (id !== searchId) return;
    topicName = data.topic || '';
    effective = data.effective;
    suggestion = data.suggestion || '';
    try {
      if (prefs.history)
        storage[historyKey()] = JSON.stringify(remember(recent(), topicName ? query : effective));
    } catch {}
    if (audio && data.unavailable?.length)
      audioNotice = 'Some results may be missing. Try again in a moment.';
    nextPage = data.next;
    nextTerms = data.terms;
    results = allRows = audio ? data.rows : groupBooks(data.rows);
  } catch {
    if (id === searchId)
      error = 'Search is temporarily unavailable. Check your connection and try again.';
  }
  if (id === searchId) {
    busy = false;
    if (tab === 'discover') render();
  }
}
async function moreResults() {
  if (!nextPage || loadingMore) return;
  const id = searchId;
  loadingMore = true;
  render();
  try {
    const data = await call('search', {
      audio,
      query: effective,
      page: nextPage,
      terms: nextTerms,
      all: scope === 'all',
      author: scope === 'author',
    });
    if (id !== searchId) return;
    const rows = allRows.flatMap((r) => r.editions || [r]);
    const seen = new Set(rows.map((r) => r.id));
    rows.push(...data.rows.filter((r) => !seen.has(r.id)));
    allRows = audio ? rows : groupBooks(rows);
    nextPage = data.next;
    nextTerms = data.terms;
    results = filterRows(allRows, filters);
  } catch {
    if (id === searchId) toast('Could not load more results. Try again.');
  } finally {
    if (id === searchId) {
      loadingMore = false;
      if (tab === 'discover') render();
    }
  }
}
function modal(title, body) {
  sheet.innerHTML = `<div class="between"><h2>${esc(title)}</h2>${btn('close', X, 'Close')}</div>${body}`;
  if (!sheet.open) sheet.showModal();
  sheet.scrollTop = 0;
}
function detail(b) {
  const ok = b.audio || b.canRead;
  modal(
    b.title,
    `<div class="detail-authors">${authors(b.author)}</div><p>${esc([b.format.toUpperCase(), editionInfo(b)].filter(Boolean).join(' · '))}</p>
 ${
   ok
     ? `<p>${b.archive || b.direct ? 'Download this recording to listen offline.' : b.audio ? 'This download uses peer-to-peer sharing. Peers can see your IP address and receive parts of the file while it downloads. Sharing stops when the download ends.' : 'Download this edition to read offline.'}</p>
 <p class="hint">Only download ${b.audio && !b.archive && !b.direct ? 'and share ' : ''}books you have permission to use.</p>${b.archive || b.direct ? `<button class="wide cta" data-do="stream:${b.id}">${ico(Play, 18)} Play now</button>` : ''}<button class="wide cta ${b.archive || b.direct ? 'secondary' : ''}" data-do="download:${b.id}">${ico(Download, 18)} ${b.archive || b.direct ? 'Download for offline' : b.audio ? 'Download audiobook' : 'Download ebook'}</button>`
     : '<p>Choose a different edition. This format isn’t supported by the reader yet.</p>'
 }`,
  );
}
function manage(b) {
  modal(
    b.title,
    `<p>${esc(downloadStatus(b))}</p>${
      b.state === 'working'
        ? '<button class="cta wide" data-do="pause">Pause download</button>'
        : `${b.state === 'ready' ? `<button class="wide cta" data-do="open:${b.id}">${b.audio ? 'Listen' : 'Read'}</button>` : `<button class="wide cta" data-do="detail:${b.id}">Try again</button>`}
 <button class="row red" data-do="confirm:${b.id}">${ico(Trash2, 18)} Remove from library</button>`
    }`,
  );
}

function settings() {
  const toggle = (key, icon, title, description) =>
    `<label class="row setting">${ico(icon, 20)}<span class="fill"><strong>${title}</strong><small>${description}</small></span><input role="switch" type="checkbox" data-pref="${key}" aria-label="${title}" ${prefs[key] ? 'checked' : ''}></label>`;
  modal(
    'Settings',
    `<div class="settings">
 ${toggle('dark', Moon, 'Dark theme', 'Use darker colors throughout BookBuddy.')}
 ${toggle('audiobooks', Headphones, 'Audiobooks', 'Show audio without changing saved files.')}
 <h3>Reading</h3>
 ${toggle('tracking', Target, 'Reading goals', 'Track reading time and pages on this device.')}
 <div id="goalOptions" ${prefs.tracking ? '' : 'hidden'}>
 <button class="row" data-do="goal">${ico(BookOpen, 20)}<span class="fill">Daily goal</span><span>${reading.history.goal()} min</span>${ico(ChevronRight, 18)}</button>
 ${toggle('celebrate', PartyPopper, 'Goal celebration', 'Show a little confetti when you reach your goal.')}
 </div>
 ${toggle('personalize', Sparkles, 'Personalize Explore', 'Use reading activity to tailor book picks when reading goals are on.')}
 <h3>Search</h3>
 ${toggle('semantic', Sparkles, 'Semantic search', 'Find books by describing a topic, like “building better habits”.')}
 ${toggle('suggestions', ListFilter, 'Autocomplete', 'Suggest titles and authors as you type.')}
 ${toggle('history', History, 'Recent searches', 'Save and show search history on this device.')}
 <h3>Storage</h3>
 <label class="row setting"><span class="fill"><strong>Book cover cache</strong><small>Keep recently viewed covers for offline use.</small></span><select id="coverBudget" aria-label="Cover cache size">${[25, 50, 100, 200].map((mb) => `<option value="${mb}" ${prefs.coverBudget === mb ? 'selected' : ''}>${mb} MB</option>`).join('')}</select></label>
 <button class="row" data-do="about">${ico(Info, 20)}<span class="fill">About BookBuddy</span>${ico(ChevronRight, 18)}</button></div>`,
  );
  sheet.scrollTop = 0;
}
sheet.addEventListener('change', async (e) => {
  const input = e.target,
    key = input.dataset.pref;
  if (input.id === 'coverBudget') {
    input.disabled = true;
    const mb = Number(input.value);
    try {
      await call('coverBudget', { mb });
      prefs.coverBudget = mb;
    } catch {
      input.value = prefs.coverBudget;
      toast('Could not save that setting');
    } finally {
      input.disabled = false;
    }
    return;
  }
  if (!key) return;
  const enabled = input.checked;
  input.disabled = true;
  try {
    await call('preference', { id: key, enabled });
  } catch {
    input.checked = !enabled;
    toast('Could not save that setting');
    return;
  } finally {
    input.disabled = false;
  }
  prefs[key] = enabled;
  if (key === 'dark') {
    palette = enabled ? 3 : 0;
    storage.removeItem('readerOverride');
    storage.removeItem('palette');
  }
  if (key === 'tracking' && $('goalOptions')) $('goalOptions').hidden = !enabled;
  if (key === 'audiobooks') {
    libFilter = downloadFilter = localFilter = 'all';
    selecting = false;
    selected.clear();
    if (audio && !enabled) {
      audio = false;
      resetResults('');
    }
  }
  if (key === 'semantic' && !enabled) {
    releaseModel();
    if (topicName || busy) resetResults('');
  }
  appearance();
  const draft = $('q')?.value;
  render();
  if ($('q') && draft !== undefined) $('q').value = draft;
});
async function about() {
  modal(
    'BookBuddy',
    `<p>Android preview · 0.1.11</p><p>Your library stays on this device. Choose folders to let BookBuddy list local files. No ads, paid plans or account required.</p><button class="row" data-do="notice:license">License</button>`,
  );
}

let view,
  contents = [],
  size = +(storage.font || 19),
  palette = +(storage.palette || 0),
  face = +(storage.face || 0),
  leading = +(storage.leading || 1),
  margins = +(storage.margins || 1),
  flow = +(storage.flow || 0),
  justify = +(storage.justify || 0),
  findHits = [],
  findId = 0,
  pdfPage = 0,
  timeline,
  dragging = false;
const palettes = [
  themes[0].colors.light,
  themes[2].colors.light,
  themes[3].colors.light,
  themes[0].colors.dark,
];
function style() {
  const el = $('reader'),
    p = palettes[palette];
  el.style.setProperty('--bg', p['base-100']);
  el.style.setProperty('--fg', p['base-content']);
  const render = view?.renderer;
  if (!render) return;
  const gap = [10, 19, 30][margins];
  for (const side of ['left', 'right']) render.setAttribute('margin-' + side, gap + 'px');
  render.setAttribute('flow', flow ? 'scrolled' : 'paginated');
  render.toggleAttribute('animated', !flow);
  const family = ['Georgia, serif', 'sans-serif', 'monospace'][face];
  const height = [1.35, 1.55, 1.8][leading];
  Object.assign(storage, { face, leading, margins, flow, justify });
  view?.renderer?.setStyles?.(
    `html,body{font-family:${family}!important;color:${p['base-content']}!important;background:${p['base-100']}!important;font-size:${size}px!important;line-height:${height}!important} p,li,blockquote,dd{font-family:inherit!important;font-size:1em!important;line-height:${height}!important;text-align:${justify ? 'justify' : 'start'}!important;hyphens:auto;overflow-wrap:break-word}p{margin-block:.42em!important}body *:not(a){color:inherit}img,svg{max-width:100%}a{color:${p.primary}}`,
  );
  storage.font = size;
  // Explicit reader color choices are saved when the swatch is tapped.
}
function progress(pct, label) {
  $('seek').value = pct;
  $('progress').textContent = label;
  storage[current.id + 'pct'] = Math.round(pct);
  if ($('chapter')) $('chapter').textContent = view?.lastLocation?.tocItem?.label || current.title;
  $('quietPct').textContent = label;
}
function pdf(n) {
  pdfPage = Math.max(0, Math.min(n, current.pages - 1));
  $('pages').innerHTML =
    `<div class="pdf"><img alt="Page ${pdfPage + 1}" src="/book/${current.id}/${pdfPage}"></div>`;
  const image = $('pages').querySelector('img'),
    book = current,
    page = pdfPage;
  image.onload = () => {
    if (current === book && image.isConnected) reading.page(book, page);
  };
  storage[current.id] = pdfPage;
  progress((100 * pdfPage) / Math.max(current.pages - 1, 1), `${pdfPage + 1} / ${current.pages}`);
}
function turn(n) {
  if (view?.renderer) n > 0 ? view.next() : view.prev();
  else if (current.pages) pdf(pdfPage + n);
}
function closeBook() {
  reading.history.stop();
  const prior = current;
  if (prior?.preview && !prior.audio) void call('closePreview', { id: prior.id });
  if (view) {
    view.close();
    view.book?.destroy?.();
    view = null;
  }
  current = null;
  contents = [];
  findId++;
  findHits = [];
  render();
  scrollTo(0, position);
}
async function openBook(b) {
  position = scrollY;
  current = b;
  scrollTo(0, 0);
  if (b.audio) {
    await player(b);
    return;
  }
  const fixed = b.format === 'pdf';
  app.innerHTML = `<div id="reader" class="reader"><div class="bar topbar">${btn('back', ChevronLeft, 'Back')}<strong>${esc(b.title)}</strong>${fixed ? btn('zoom', ZoomIn, 'Zoom') : btn('find', Search, 'Find in book') + btn('font', Type, 'Appearance')}${b.preview ? btn('savePreview', BookmarkPlus, 'Add to Library') : btn('marks', Bookmark, 'Bookmarks')}${fixed ? '' : btn('contents', List, 'Contents')}</div>
 <div id="pages"><div class="empty"><div class="load"></div></div></div>
 <div class="readingInfo"><span id="chapter"></span>${reading.timerButton()}<span id="quietPct"></span></div>
 <div class="bar bottomBar">${btn('previous', ChevronLeft, 'Previous page')}<input id="seek" aria-label="Reading position" type="range" min="0" max="100" step=".1"><span id="progress"></span>${btn('forward', ChevronRight, 'Next page')}</div></div>`;
  $('seek').onchange = (e) => {
    const f = Number(e.target.value) / 100;
    fixed ? pdf(Math.round(f * (b.pages - 1))) : view?.goToFraction(f);
  };
  if (fixed) {
    let start;
    const pages = $('pages');
    pages.ontouchstart = (e) => {
      start = e.touches.length === 1 ? e.touches[0] : null;
    };
    pages.ontouchend = (e) => {
      if (!start || pages.querySelector('.zoom')) return;
      const end = e.changedTouches[0],
        dx = end.clientX - start.clientX,
        dy = end.clientY - start.clientY;
      if (Math.abs(dx) > 55 && Math.abs(dx) > Math.abs(dy) * 1.5) turn(dx < 0 ? 1 : -1);
      start = null;
    };
    pages.onclick = (e) => readerTap(e.clientX / innerWidth, !!pages.querySelector('.zoom'));
    pdf(Number(storage[b.id] || 0));
    return;
  }
  try {
    const data = await fetch('/book/' + b.id);
    if (!data.ok) throw Error('File unavailable');
    const file = new File([await data.blob()], 'book.' + b.format);
    if (current !== b) return;
    const v = document.createElement('foliate-view');
    view = v;
    $('pages').replaceChildren(v);
    v.addEventListener('external-link', (e) => e.preventDefault());
    v.addEventListener('relocate', ({ detail: d }) => {
      if (current !== b) return;
      const pct = Math.min(100, Math.round((d.fraction || 0) * 100));
      if (d.cfi) storage[b.id] = d.cfi;
      progress(pct, pct + '%');
      reading.page(b, d.location?.current ?? d.pageItem?.label ?? d.cfi ?? pct);
    });
    v.addEventListener('load', ({ detail: { doc } }) => {
      doc.addEventListener('pointerdown', reading.history.touch, true);
      doc.addEventListener('click', (e) => {
        if (e.target.closest('a') || doc.getSelection()?.toString()) return;
        const x = e.clientX / $('pages').clientWidth;
        readerTap(x, flow);
      });
    });
    const { book } = await new DocumentLoader(file).open();
    if (!book) throw Error('Unrecognized book');
    await v.open(book);
    void cacheCover(book, b.id);
    if (current !== b) {
      v.close();
      return;
    }
    function flatten(arr) {
      for (const c of arr || []) {
        if (c.href) contents.push(c);
        flatten(c.subitems);
      }
    }
    flatten(v.book.toc);
    for (const [k, val] of Object.entries({
      'margin-left': '20px',
      'margin-right': '20px',
      'margin-top': '12px',
      'margin-bottom': '12px',
      'max-column-count': '1',
    }))
      v.renderer.setAttribute(k, val);
    style();
    await v.init({ lastLocation: storage[b.id], showTextStart: true });
  } catch (e) {
    console.error(String(e));
    if (current === b) {
      closeBook();
      toast('Cannot open this edition. Try a different file.');
    }
  }
}
function readerTap(x, centerOnly = false) {
  if (!centerOnly && (x < 0.3 || x > 0.7)) turn(x < 0.3 ? -1 : 1);
  else $('reader')?.classList.toggle('quiet');
}
function fonts() {
  const choices = (label, op, items, active) =>
    `<div class="pref"><small>${label}</small><div>${items.map((t, i) => `<button aria-pressed="${i === active}" data-do="${op}:${i}">${t}</button>`).join('')}</div></div>`;
  modal(
    'Reading style',
    `<div class="line swatches">${palettes.map((p, i) => `<button class="round" aria-label="${['Day', 'Paper', 'Warm', 'Night'][i]}" data-do="color:${i}" style="background:${p['base-100']};color:${p['base-content']};border:1px solid #aaa">${i === palette ? ico(Check) : 'Aa'}</button>`).join('')}</div>
    <div class="between typesample" style="background:${palettes[palette]['base-100']};color:${palettes[palette]['base-content']}">${btn('size:down', Minus, 'Smaller text')}<span style="font:${size}px ${['serif', 'sans-serif', 'monospace'][face]}">Aa · ${size}</span>${btn('size:up', Plus, 'Larger text')}</div>
    ${choices('Typeface', 'face', ['Serif', 'Sans', 'Mono'], face)}
    ${choices('Line spacing', 'leading', ['1.35', '1.55', '1.8'], leading)}
    ${choices('Margins', 'margins', ['Slim', 'Normal', 'Wide'], margins)}
    ${choices('Alignment', 'justify', ['Left', 'Justified'], justify)}
    ${choices('Reading', 'flow', ['Pages', 'Scroll'], flow)}
    <p class="hint">Tap the center to hide controls. Tap again to bring them back.</p>`,
  );
}
function marks() {
  return JSON.parse(storage[current.id + 'marks'] || '[]');
}
function bookmarkPanel() {
  const items = marks();
  modal(
    'Bookmarks',
    `<button class="wide cta" data-do="saveMark">${ico(BookmarkPlus)} Bookmark this page</button>
  ${items.map(({ label, progress }, i) => `<div class="row"><button class="fill option" data-do="jumpMark:${i}">${esc(label)} · ${esc(progress)}</button>${btn('removeMark:' + i, Trash2, 'Delete bookmark', 'round flat tiny', 17)}</div>`).join('')}`,
  );
}
function findInBook() {
  modal(
    'Find in book',
    `<form id="findForm"><input type="search" aria-label="Find in book" id="phrase" placeholder="Word or phrase" required maxlength="100"><button class="round" aria-label="Find">${ico(Search)}</button></form><div id="matches"></div>`,
  );
  $('phrase').focus();
  $('findForm').onsubmit = async (e) => {
    e.preventDefault();
    const query = $('phrase').value.trim(),
      panel = $('matches'),
      run = ++findId;
    if (!query || !view) return;
    $('phrase').blur();
    findHits = [];
    panel.textContent = 'Searching…';
    try {
      for await (const section of view.search({ query })) {
        if (run !== findId || !panel.isConnected || !sheet.open) return;
        if (!section.subitems) continue;
        if (!findHits.length) panel.replaceChildren();
        for (const item of section.subitems) {
          const { pre, match, post } = item.excerpt;
          panel.insertAdjacentHTML(
            'beforeend',
            `<button class="match" data-do="found:${findHits.length}"><small>${esc(section.label)}</small>${esc(pre)}<mark>${esc(match)}</mark>${esc(post)}</button>`,
          );
          findHits.push(item.cfi);
          if (findHits.length === 100) {
            panel.insertAdjacentHTML('beforeend', '<p>Showing the first 100 matches.</p>');
            return;
          }
        }
      }
      if (!findHits.length) panel.textContent = 'No matches in this book.';
    } catch {
      panel.textContent = 'This edition cannot be searched.';
    }
  };
}
const stamp = (s) => {
  const secs = Math.max(0, Math.floor(s || 0)),
    hours = Math.floor(secs / 3600),
    pad = (n) => String(n).padStart(2, '0');
  return (hours ? hours + ':' : '') + pad(Math.floor(secs / 60) % 60) + ':' + pad(secs % 60);
};
const send = (action, opts = {}) =>
  call('audio', { id: current?.id || playing.id, action, ...opts });
function trackLabels() {
  return current?.stream ? playing.book?.files || [] : current?.files || [];
}
function seek(sec) {
  if (current?.stream)
    return send('seek', { track: playing.track || 0, ms: Math.floor(Math.max(0, sec) * 1000) });
  const { trackIndex, offset } = timeline.locate(sec);
  return send('seek', { track: trackIndex, ms: Math.floor(offset * 1000) });
}
function renderAudio() {
  if (!$('transport')) return;
  const state = playing.id === current.id ? playing : {};
  const streamed = current.stream,
    track = state.track || 0,
    seconds = (state.ms || 0) / 1000;
  const elapsed = streamed ? seconds : timeline.toGlobal(track, seconds);
  const duration = streamed ? (state.duration || 0) / 1000 : timeline.duration;
  if (!dragging) {
    $('tracktime').max = duration;
    $('tracktime').value = elapsed;
    $('tracktime').disabled = !duration;
  }
  $('elapsed').textContent = stamp(elapsed);
  $('audioLength').textContent = duration ? stamp(duration) : '';
  $('playIcon').innerHTML = ico(
    state.playing || (state.buffering && state.wantPlay) ? Pause : Play,
    33,
  );
  $('rate').textContent = (state.speed || 1) + '×';
  const count = trackLabels().length;
  $('filename').textContent =
    state.error ||
    (state.buffering
      ? 'Buffering…'
      : count > 1
        ? `Track ${track + 1} of ${count}`
        : current.format.toUpperCase());
  $('trackList').disabled = !count;
  if (streamed) {
    const download = $('saveStream'),
      saved = record(current.id);
    download.disabled = !!saved && ['working', 'ready'].includes(saved.state);
    download.textContent =
      saved?.state === 'ready'
        ? 'Saved offline'
        : saved?.state === 'working'
          ? 'Downloading…'
          : 'Download for offline';
  } else if (duration && state.playing)
    storage[current.id + 'pct'] = Math.round((100 * elapsed) / duration);
}
async function player(b) {
  dragging = false;
  let offset = 0;
  timeline = new AudiobookTimeline(
    (b.times || []).map((duration) => {
      const startOffset = offset;
      offset += duration;
      return { duration, startOffset };
    }),
    [],
  );
  const trackButton = btn('tracks', List, 'Tracks', 'round flat').replace(
    '<button ',
    '<button id="trackList" ',
  );
  app.innerHTML = `<div class="player ${b.stream ? 'stream-player' : ''}"><div class="bar">${btn('back', ChevronLeft, 'Hide player', 'round flat')}<strong>Now playing</strong>${trackButton}</div>
  ${cover(b, true)}<div><h2 class="lead crop">${esc(b.title)}</h2><p class="crop">${esc(b.author)}</p></div>
  <div><small id="filename" role="status"></small><input aria-label="Listening position" id="tracktime" type="range" min="0" max="0" step="0.1"><div class="between"><small id="elapsed"></small><small id="audioLength"></small></div></div>
  <div class="line transport" id="transport">${btn('skip:-1', SkipBack, 'Previous track', 'flat')}<button data-do="jump:-15">${ico(RotateCcw, 17)}15</button><button class="play" aria-label="Play or pause" id="playIcon" data-do="toggle"></button><button data-do="jump:30">30${ico(RotateCw, 17)}</button>${btn('skip:1', SkipForward, 'Next track', 'flat')}</div>
  <div class="between"><button class="round" id="rate" data-do="speed"></button><small>${b.stream ? 'Streaming' : 'Offline'}</small>${btn('stop', StopCircle, 'Stop playback')}</div>
  ${b.stream ? `<button class="wide cta secondary" id="saveStream" data-do="download:${b.id}">Download for offline</button>` : b.preview ? `<button class="wide cta secondary" data-do="savePreview">Add to Library</button>` : ''}</div>`;
  $('tracktime').oninput = () => {
    dragging = true;
  };
  $('tracktime').onchange = (e) => {
    dragging = false;
    seek(+e.target.value);
  };
  renderAudio();
  if (playing.id !== b.id || Boolean(playing.streaming) !== Boolean(b.stream)) {
    await send(b.stream ? 'stream' : 'local');
  }
}
window.back = () => {
  if (sheet.open) sheet.close();
  else if ($('completions') && !$('completions').hidden) {
    hideSuggestions();
    $('q').blur();
  } else if (current) closeBook();
  else if (tab === 'discover' && query) search('');
  else if (tab === 'explore' && genre !== -1) {
    genre = -1;
    go('explore');
  } else if (tab !== 'discover') go('discover');
  else call('exit');
};
window.imported = async (b) => {
  if (current) closeBook();
  sheet.close();
  libFilter = 'all';
  libraryQuery = '';
  if (tab !== 'device') tab = 'library';
  await refresh();
  await openBook(record(b.id) || b);
};
window.opened = async (b) => {
  if (current) closeBook();
  sheet.close();
  await openBook(b);
};
window.importFailed = toast;
window.autoChanged = (allowed) => {
  if (!allowed) toast('Automatic scan needs Android file access');
  refreshDevice(true);
};
window.folderChanged = () => {
  go('device');
  refreshDevice(true);
};
document.addEventListener('click', async (e) => {
  if (e.target.closest('.author-list')) return;
  const target = e.target.closest('[data-do]');
  if (!target) return;
  const [op, id] = target.dataset.do.split(':'),
    b = record(id) || results.find((r) => r.id === id);
  if (
    ![
      'size',
      'color',
      'face',
      'leading',
      'margins',
      'flow',
      'justify',
      'edition',
      'saveMark',
      'removeMark',
      'goalPreset',
    ].includes(op)
  )
    sheet.close();
  if (Object.hasOwn(reading.actions, op)) return reading.actions[op](id);
  switch (op) {
    case 'settings':
      settings();
      break;
    case 'autoPrompt':
      modal(
        'Find books automatically',
        `<p>Allow file access in Android settings so BookBuddy can find books in shared storage.</p><button class="wide cta" data-do="autoOn">Open Android settings</button>`,
      );
      break;
    case 'autoOn':
      if (await call('deviceAuto', { enabled: true })) await refreshDevice(true);
      break;
    case 'autoOff':
      await call('deviceAuto', { enabled: false });
      selecting = false;
      selected.clear();
      await refreshDevice(true);
      break;
    case 'folder':
      await call('chooseFolder');
      break;
    case 'fileScope':
      booksOnly = id === 'books';
      storage.deviceBooksOnly = booksOnly ? '1' : '0';
      deviceLimit = 100;
      selecting = false;
      selected.clear();
      render();
      break;
    case 'savePreview': {
      const old = current;
      if (!old?.preview) break;
      target.disabled = true;
      try {
        const item = await call('savePreview', { id: old.id });
        if (storage[old.id]) storage[item.id] = storage[old.id];
        for (const suffix of ['pct', 'cover'])
          if (storage[old.id + suffix]) storage[item.id + suffix] = storage[old.id + suffix];
        await refresh();
        toast('Added to Library');
      } catch (e) {
        target.disabled = false;
        throw e;
      }
      break;
    }
    case 'refreshFiles':
      await refreshDevice(true);
      break;
    case 'moreFiles':
      deviceLimit += 100;
      renderDeviceRows();
      break;
    case 'selectFiles':
      selecting = !selecting;
      selected.clear();
      render();
      break;
    case 'toggleFile':
      if (selected.has(id)) selected.delete(id);
      else selected.add(id);
      renderDeviceRows();
      break;
    case 'openFile': {
      target.disabled = true;
      try {
        await window.opened(await call('deviceOpen', { id }));
      } finally {
        target.disabled = false;
      }
      break;
    }
    case 'confirmFiles':
      modal(
        'Delete selected files?',
        `<p>Delete ${selected.size} original ${selected.size === 1 ? 'file' : 'files'} from storage? Saved library copies will remain.</p><button data-do="deleteFiles" class="wide cta">Delete ${selected.size === 1 ? 'file' : 'files'}</button>`,
      );
      break;
    case 'deleteFiles': {
      const outcome = await call('deviceDelete', { ids: [...selected] });
      selected.clear();
      selecting = false;
      await refreshDevice(true);
      toast(
        outcome.removed +
          ' deleted' +
          (outcome.failed ? ' · ' + outcome.failed + ' could not be deleted' : ''),
      );
      break;
    }
    case 'genres':
      modal(
        'Genres',
        `<div class="chips">${['All', ...genres].map((name, i) => `<button class="${genre === i - 1 ? 'chosen' : ''}" data-do="genre:${i - 1}">${esc(name)}</button>`).join('')}</div>`,
      );
      break;
    case 'genre':
      genre = Number(id);
      go('explore');
      break;
    case 'pickBook': {
      const pick = picks[Number(id)];
      audio = false;
      scope = 'books';
      search(pick.title, true);
      break;
    }
    case 'tab':
      if (id === 'explore') genre = -1;
      go(id);

      break;
    case 'about':
      about();
      break;
    case 'notice':
      modal('License', '<pre>' + esc(await (await fetch('/license.txt')).text()) + '</pre>');
      break;
    case 'import':
      await call('pick');
      break;
    case 'focus':
      $('q').focus();
      break;

    case 'source':
      audio = prefs.audiobooks && id === 'audio';
      search($('q').value);
      break;
    case 'scope':
      scope = id;
      search($('q').value || query);
      break;
    case 'edition':
      editions(
        results.find((g) => g.editions?.some((f) => f.id === id)),
        id,
      );
      break;
    case 'clear':
      scope = 'books';
      search('');
      break;
    case 'filter':
      libFilter = id;
      render();
      break;
    case 'suggest': {
      const choice = options[+id];
      if (!choice) break;
      if (!audio && choice.kind === 'Author') scope = 'author';
      search(choice.text);
      break;
    }
    case 'clearHistory':
    case 'forget':
      if (op === 'clearHistory') storage.removeItem(historyKey());
      else
        storage[historyKey()] = JSON.stringify(
          recent().filter((s) => normalize(s) !== options[+id].key),
        );
      $('q').focus();
      showSuggestions();
      break;
    case 'filters':
      showFilters();
      break;
    case 'applyFilters':
      applyFilters({
        format: $('filter-format')?.value,
        language: $('filter-language')?.value,
        play: audio && $('availability').checked,
        readable: !audio && $('availability').checked,
      });
      break;
    case 'resetFilters':
      applyFilters({});
      break;
    case 'related':
      relatedOpen = !relatedOpen;
      render();
      break;
    case 'relatedTerm': {
      const term = relatedTerms()[+id];
      scope = 'books';
      if (term) search(term, true);
      break;
    }
    case 'literal':
      search(query, true);
      break;
    case 'alternative':
      search(suggestion, true);
      break;
    case 'moreResults':
      moreResults();
      break;
    case 'retry':
      search(query);
      break;
    case 'detail':
      detail(b);
      break;
    case 'manage':
      manage(b);
      break;
    case 'confirm':
      modal(
        'Remove from library?',
        `<p>This will delete the local copy of ${esc(b.title)} from BookBuddy.</p><button data-do="delete:${id}" class="wide cta">Remove</button>`,
      );
      break;
    case 'delete':
      await call('delete', { id });
      delete storage[id];
      delete storage[id + 'pct'];
      delete storage[id + 'cover'];
      forgetArt(id);
      delete storage[id + 'marks'];
      await refresh();
      break;
    case 'downloadFilter':
      downloadFilter = id;
      render();
      break;
    case 'resumePlayer': {
      const item = playing.streaming
        ? { ...playing.book, stream: true }
        : playing.book || record(playing.id);
      if (item) await openBook(item);
      break;
    }
    case 'stream':
      {
        const remote = results.find((r) => r.id === id) || b;
        if (remote) await openBook({ ...remote, stream: true });
      }
      break;
    case 'download':
      await call('download', { id });
      if (current?.stream) {
        await refresh();
        renderAudio();
        toast('Downloading for offline listening');
        break;
      }
      if (downloadFilter !== 'all') downloadFilter = b?.audio ? 'audio' : 'ebooks';
      tab = 'transfers';
      await refresh();
      scrollTo(0, 0);
      break;
    case 'pause':
      await call('pause');
      toast('Pausing download…');
      break;
    case 'open':
      await openBook(b);
      break;
    case 'back':
      window.back();
      break;
    case 'previous':
      turn(-1);
      break;
    case 'forward':
      turn(1);
      break;
    case 'zoom':
      document.querySelector('.pdf').classList.toggle('zoom');
      break;
    case 'find':
      findInBook();
      break;
    case 'found':
      view.goTo(findHits[+id]);
      break;
    case 'marks':
      bookmarkPanel();
      break;
    case 'saveMark': {
      const loc = current.pages ? pdfPage : view?.lastLocation?.cfi;
      if (loc == null) break;
      const item = { loc, label: $('chapter').textContent, progress: $('progress').textContent };
      storage[current.id + 'marks'] = JSON.stringify([
        item,
        ...marks().filter((m) => m.loc !== loc),
      ]);
      bookmarkPanel();
      break;
    }
    case 'removeMark':
      storage[current.id + 'marks'] = JSON.stringify(marks().filter((m, i) => i !== +id));
      bookmarkPanel();
      break;
    case 'jumpMark':
      current.pages ? pdf(marks()[+id].loc) : view.goTo(marks()[+id].loc);
      break;
    case 'face':
      face = +id;
      style();
      fonts();
      break;
    case 'leading':
      leading = +id;
      style();
      fonts();
      break;
    case 'margins':
      margins = +id;
      style();
      fonts();
      break;
    case 'flow':
      flow = +id;
      style();
      fonts();
      break;
    case 'justify':
      justify = +id;
      style();
      fonts();
      break;
    case 'font':
      fonts();
      break;
    case 'size':
      size = Math.max(13, Math.min(36, size + (id === 'up' ? 1 : -1)));
      style();
      fonts();
      break;
    case 'color':
      palette = +id;
      storage.palette = palette;
      storage.readerOverride = '1';
      style();
      fonts();
      break;
    case 'contents':
      modal(
        'Contents',
        contents.length
          ? contents
              .map((c, i) => `<button class="row" data-do="toc:${i}">${esc(c.label)}</button>`)
              .join('')
          : '<p>No table of contents in this edition.</p>',
      );
      break;
    case 'toc':
      view.goTo(contents[id].href);
      break;
    case 'tracks':
      modal(
        'Tracks',
        trackLabels()
          .map(
            (f, i) =>
              `<button class="row" data-do="track:${i}">${i + 1}. ${esc(f.split('/').pop())}</button>`,
          )
          .join(''),
      );
      break;
    case 'jump':
      if (current?.stream && !playing.duration) break;
      await seek(
        (current?.stream
          ? (playing.ms || 0) / 1000
          : timeline.toGlobal(playing.track || 0, (playing.ms || 0) / 1000)) + Number(id),
      );
      break;
    case 'skip':
      await send('seek', {
        track: Math.min(trackLabels().length - 1, Math.max(0, (playing.track || 0) + Number(id))),
        ms: 0,
      });
      break;
    case 'track':
      await send('seek', { track: +id, ms: 0 });
      break;
    case 'toggle':
      if (current?.audio && !playing.id) await send(current.stream ? 'stream' : 'local');
      else await send('toggle');
      break;
    case 'stop':
      await send('stop');
      if (current) closeBook();
      break;
    case 'speed':
      modal(
        'Playback speed',
        [0.75, 1, 1.25, 1.5, 1.75, 2]
          .map((v) => `<button class="row" data-do="rate:${v}">${v}×</button>`)
          .join(''),
      );
      break;
    case 'rate':
      await send('speed', { speed: +id });
      break;
  }
});
setInterval(async () => {
  const previous = playing;
  playing = await call('status');
  if (previous.id !== playing.id || previous.wantPlay !== playing.wantPlay) mini();
  if (current?.audio) renderAudio();
  if (books.some((b) => b.state === 'working')) {
    const updated = await call('list');
    books = updated.sort((a, b) => b.date - a.date);
    if (tab === 'transfers' || (!books.some((b) => b.state === 'working') && tab === 'library'))
      render();
  }
}, 900);
async function start() {
  watchCovers();
  const { preferences, journal, prefetch: unmetered } = await call('settings');
  Object.assign(prefs, preferences);
  reading.initialize(journal);
  appearance();
  if (!storage.readerOverride && prefs.dark) palette = 3;
  call('deviceCached')
    .then(showDevice)
    .catch(() => {})
    .finally(() => {
      setTimeout(() => refreshDevice(), 1500);
      setInterval(() => {
        if (tab === 'device' && !current && !document.hidden && !sheet.open && !selecting)
          refreshDevice();
      }, 20000);
    });
  await refresh();
  if (unmetered)
    setTimeout(() => {
      if (!document.hidden && !current && tab === 'discover' && !query) {
        const { forYou, shelves } = recommendations();
        prefetch([...forYou.slice(0, 4), ...shelves[0].books.slice(0, 2)]);
      }
    }, 1200);
}
start();
