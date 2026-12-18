const pad = (n) => String(n).padStart(2, '0');
export const dayKey = (d) => `${d.getFullYear()}-${pad(d.getMonth() + 1)}-${pad(d.getDate())}`;
export const dateOf = (key) => new Date(key + 'T12:00:00');
export const shift = (date, n) =>
  new Date(date.getFullYear(), date.getMonth(), date.getDate() + n, 12);
export const clock = (ms) => {
  const seconds = Math.floor(ms / 1000);
  return (
    (seconds >= 3600 ? Math.floor(seconds / 3600) + ':' : '') +
    pad(Math.floor(seconds / 60) % 60) +
    ':' +
    pad(seconds % 60)
  );
};
export function duration(ms) {
  if (!ms) return '0 min';
  if (ms < 60000) return Math.max(1, Math.floor(ms / 1000)) + ' sec';
  const m = Math.floor(ms / 60000);
  return m >= 60 ? Math.floor(m / 60) + 'h ' + (m % 60) + 'm' : m + ' min';
}
export function period(date, mode) {
  const year = date.getFullYear(),
    month = date.getMonth();
  if (mode === 'day') return [date, date];
  if (mode === 'month') return [new Date(year, month, 1, 12), new Date(year, month + 1, 0, 12)];
  return [new Date(year, 0, 1, 12), new Date(year, 11, 31, 12)];
}
export function move(date, mode, n) {
  if (mode === 'day') return shift(date, n);
  return mode === 'month'
    ? new Date(date.getFullYear(), date.getMonth() + n, 1, 12)
    : new Date(date.getFullYear() + n, 0, 1, 12);
}
export function shade(ms, goal) {
  return ms === 0 ? 0 : Math.min(4, 1 + Math.floor((3 * ms) / (goal * 60000)));
}
export function journal(store, celebrate, now = Date.now) {
  let active = null;
  const goal = () => Math.min(1440, Math.max(1, parseInt(store.getItem('goalMinutes')) || 30));
  const key = () => dayKey(new Date(now()));
  function get(date) {
    let data;
    try {
      data = JSON.parse(store.getItem('read:' + date));
    } catch {}
    return data || { ms: 0, goal: goal(), books: {}, cheered: false };
  }
  const save = (date, data) => store.setItem('read:' + date, JSON.stringify(data));
  function target(minutes) {
    const date = key(),
      d = get(date);
    store.setItem('goalMinutes', String(minutes));
    d.goal = minutes;
    save(date, d);
    store.flush?.('read:' + date);
  }
  function summary(start, end) {
    const books = new Map();
    let ms = 0,
      pages = 0,
      goals = 0,
      days = 0;
    for (let date = start; date <= end; date = shift(date, 1)) {
      const d = get(dayKey(date));
      if (!d.ms) continue;
      days++;
      ms += d.ms;
      if (d.ms >= d.goal * 60000) goals++;
      for (const [id, b] of Object.entries(d.books)) {
        const book = books.get(id) || { title: b.title, ms: 0, pages: 0 };
        book.ms += b.ms;
        book.pages += b.pages.length;
        pages += b.pages.length;
        books.set(id, book);
      }
    }
    return { ms, pages, goals, days, books: [...books.values()].sort((a, b) => b.ms - a.ms) };
  }
  function tick() {
    if (!active) return;
    const end = now(),
      s = active;
    let start = s.last;
    s.last = end;
    // Discard time jumps and suspended WebView intervals. Stop after five minutes without input.
    if (s.paused || s.hidden || end - start > 10000 || end <= start) return;
    const until = Math.min(end, s.touched + 300000);
    while (start < until) {
      const date = new Date(start),
        k = dayKey(date);
      const next = Math.min(
        until,
        new Date(date.getFullYear(), date.getMonth(), date.getDate() + 1).getTime(),
      );
      const elapsed = next - start;
      const d = get(k);
      const b = (d.books[s.id] ??= { title: s.title, author: s.author, ms: 0, pages: [] });
      s.ms += elapsed;
      d.ms += elapsed;
      b.ms += elapsed;
      s.dwell += elapsed;
      if (s.dwell >= 3000 && !b.pages.includes(s.page)) b.pages.push(s.page);
      const reached = !d.cheered && d.ms >= d.goal * 60000;
      if (reached) d.cheered = true;
      save(k, d);
      if (k !== key()) store.flush?.('read:' + k);
      if (reached) celebrate(d.goal);
      start = next;
    }
  }
  function page(book, location, hidden) {
    tick();
    const t = now();
    const id = book.originalKey || book.id;
    if (active?.id !== id)
      active = {
        id,
        title: book.title,
        author: book.author?.slice(0, 150),
        last: t,
        ms: 0,
        paused: false,
        hidden,
      };
    if (active.page !== location) {
      active.page = location;
      active.dwell = 0;
    }
    active.touched = t;
  }
  function visibility(hidden) {
    if (!active || hidden === active.hidden) return;
    tick();
    active.hidden = hidden;
    if (hidden) store.flush?.('read:' + key());
    if (!hidden) active.touched = now();
  }
  function touch() {
    if (active) active.touched = now();
  }
  function pause() {
    if (active) {
      tick();
      active.paused = !active.paused;
      touch();
    }
  }
  function stop() {
    tick();
    if (active) store.flush?.('read:' + key());
    active = null;
  }
  return {
    get,
    summary,
    goal,
    target,
    page,
    tick,
    visibility,
    touch,
    pause,
    stop,
    session: () => active,
    today: () => get(key()),
  };
}
