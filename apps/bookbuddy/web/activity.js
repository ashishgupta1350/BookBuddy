import { journal, clock, dateOf, dayKey, shift, period, move, duration, shade } from './reading.js';
import {
  ChartNoAxesColumn,
  ChevronLeft,
  ChevronRight,
  Timer,
  PartyPopper,
  Pause,
  Play,
} from 'lucide';
const label = (d, options) => d.toLocaleDateString('en', options);
const dateLabel = (d) => label(d, { day: 'numeric', month: 'short', year: 'numeric' });
export function activity({ prefs, modal, ico, btn, esc, $, call }) {
  let mode = 'day',
    date,
    history;
  function celebrate(minutes) {
    if (!prefs.celebrate) return;
    const el = document.createElement('div');
    el.className = 'celebration';
    el.setAttribute('role', 'status');
    el.innerHTML = `<div>${ico(PartyPopper, 23)}<span><b>Daily goal achieved!</b><small>${minutes} min of reading today</small></span></div>`;
    document.body.append(el);
    if (!matchMedia('(prefers-reduced-motion: reduce)').matches) {
      for (let i = 0; i < 64; i++) {
        const piece = document.createElement('i'),
          edge = i % 4,
          x = edge === 0 ? -1 : edge === 1 ? 101 : Math.random() * 100,
          y = edge === 2 ? -1 : edge === 3 ? 101 : Math.random() * 100;
        piece.style.cssText = `left:${x}%;top:${y}%;background:${['#5ad6ad', '#fcaa78', '#95baff', '#fed076', '#c196ef'][i % 5]}`;
        el.append(piece);
        const dx = (50 - x) * (0.3 + 0.45 * Math.random()),
          dy = (50 - y) * (0.25 + 0.5 * Math.random());
        piece.animate(
          [
            { transform: 'translate(0,0)' },
            { transform: `translate(${dx}vw,${dy}vh) rotate(320deg)`, opacity: 0.92, offset: 0.55 },
            { transform: `translate(${dx * 1.23}vw,${dy + 12}vh) rotate(630deg)`, opacity: 0 },
          ],
          {
            duration: 1300 + Math.random() * 700,
            delay: Math.random() * 320,
            fill: 'both',
            easing: 'ease-out',
          },
        );
      }
    }
    const dismiss = () => {
      el.remove();
      document.removeEventListener('visibilitychange', dismiss);
    };
    document.addEventListener('visibilitychange', dismiss);
    setTimeout(dismiss, 10000);
  }
  // Keep calendar reads synchronous and checkpoint activity outside WebView storage.
  const records = new Map();
  const savedAt = new Map();
  function checkpoint(id) {
    const value = records.get(id);
    if (!value) return;
    savedAt.set(id, Date.now());
    void call('reading', { id, value });
  }
  history = journal(
    {
      getItem: (id) => records.get(id),
      setItem(id, value) {
        const old = records.get(id);
        records.set(id, value);
        if (
          !old ||
          id === 'goalMinutes' ||
          Date.now() - savedAt.get(id) >= 5000 ||
          JSON.parse(old).cheered !== JSON.parse(value).cheered
        )
          checkpoint(id);
      },
      flush: checkpoint,
    },
    celebrate,
  );
  function calendar(start, end) {
    const today = dayKey(new Date()),
      key = dayKey(date);
    if (mode === 'day') {
      end = dateOf(today);
      start = shift(end, -(14 * 7 + end.getDay()));
      if (date < start) {
        end = date;
        start = shift(end, -(14 * 7 + end.getDay()));
      }
    }
    const legend = `<div class="legend"><small>0</small>${[0, 1, 2, 3, 4].map((n) => `<i class="heat l${n}"></i>`).join('')}<small>Goal met</small></div>`;
    if (mode === 'month') {
      let grid =
        ['Su', 'Mo', 'Tu', 'We', 'Th', 'Fr', 'Sa'].map((d) => `<small>${d}</small>`).join('') +
        '<span></span>'.repeat(start.getDay());
      for (let day = start; day <= end; day = shift(day, 1)) {
        const k = dayKey(day),
          d = history.get(k);
        grid += `<button class="l${shade(d.ms, d.goal)}" data-do="activityDate:${k}" aria-label="${dateLabel(day)}, ${duration(d.ms)}" ${k > today ? 'disabled' : ''}>${day.getDate()}</button>`;
      }
      return `<div class="month-grid">${grid}</div>${legend}`;
    }
    const first = shift(start, -start.getDay());
    let cells = '',
      lastMonth = -1;
    for (let week = first; week <= end; week = shift(week, 7)) {
      const month = week.getMonth();
      cells += `<small>${week >= start && month !== lastMonth ? label(week, { month: 'short' }) : ''}</small>`;
      if (week >= start) lastMonth = month;
      for (let i = 0; i < 7; i++) {
        const day = shift(week, i),
          k = dayKey(day);
        if (day < start || day > end || k > today) {
          cells += '<span></span>';
          continue;
        }
        const d = history.get(k);
        cells += `<button class="heat l${shade(d.ms, d.goal)} ${k === key && mode === 'day' ? 'selected' : ''}" aria-label="${dateLabel(day)}, ${duration(d.ms)}" data-do="activityDate:${k}"></button>`;
      }
    }
    return `<div class="heatmap"><div class="axis"><span></span>${['Su', 'Mo', 'Tu', 'We', 'Th', 'Fr', 'Sa'].map((d) => '<small>' + d + '</small>').join('')}</div><div class="weeks" id="weeks">${cells}</div></div>
 ${legend}`;
  }
  function dashboard() {
    const today = dayKey(new Date());
    const [start, end] = period(date, mode),
      s = history.summary(start, end);
    const d = history.get(dayKey(date)),
      daily = mode === 'day',
      caption = daily
        ? dateLabel(date)
        : label(date, mode === 'month' ? { month: 'long', year: 'numeric' } : { year: 'numeric' });
    const percent = Math.min(100, Math.floor((100 * s.ms) / (d.goal * 60000)));
    modal(
      'Reading activity',
      `<div class="segment stats-range">${['day', 'month', 'year'].map((m) => `<button data-do="activityMode:${m}" aria-pressed="${mode === m}" class="${mode === m ? 'chosen' : ''}">${m}</button>`).join('')}</div>
 <div class="between period">${btn('activityStep:back', ChevronLeft, 'Previous ' + mode, 'round tiny flat')}<strong>${caption}</strong><button class="round tiny flat" aria-label="Next ${mode}" data-do="activityStep:next" ${dayKey(end) >= today ? 'disabled' : ''}>${ico(ChevronRight)}</button></div>
 <div class="totals"><div><b>${duration(s.ms)}</b><small>Time read</small></div><div><b>${s.pages}</b><small>Pages read</small></div><div><b>${daily ? percent + '%' : s.goals}</b><small>${daily ? d.goal + ' min goal' : 'Goals met'}</small></div></div>
 ${daily ? `<div class="meter"><i style="width:${percent}%"></i></div>` : ''}
 <div class="between calendar-title"><h3>${daily ? 'Daily progress' : s.days + ' active ' + (s.days === 1 ? 'day' : 'days')}</h3><button class="text" data-do="activityToday">Today</button></div>
 ${calendar(start, end)}
 <div class="between"><h3>Books read</h3><button class="text" data-do="goal">Edit goal</button></div>
 ${s.books.map((b) => `<div class="row stats-book"><strong class="fill">${esc(b.title)}</strong><small>${b.pages} pg · ${duration(b.ms)}</small></div>`).join('') || '<p class="hint">Open a book to start your reading timer.</p>'}
 <small class="stats-note">Tap a square to see that day. Page counts are estimated for reflowable books.</small>`,
    );
    if (mode === 'year') {
      const el = $('weeks');
      const day = dateOf(today);
      el.scrollLeft =
        day > end
          ? el.scrollWidth
          : (el.scrollWidth * (day - start)) / (end - start) - el.clientWidth * 0.75;
    }
  }
  function timer() {
    const s = history.session();
    if (!s) return;
    const d = history.today();
    modal(
      'Reading timer',
      `<div class="timer-face">${clock(s.ms)}</div><div class="center">${s.paused ? 'Paused' : 'This session'}</div>
 <div class="row"><strong class="fill">Today</strong>${duration(d.ms)} of ${d.goal} min</div>
 <button class="cta wide" data-do="timerPause">${ico(s.paused ? Play : Pause, 18)} ${s.paused ? 'Resume' : 'Pause'} timer</button>
 <button class="text wide" data-do="activity">View reading activity</button>
 <small class="stats-note">The timer pauses in menus, outside the reader and after five minutes of inactivity.</small>`,
    );
  }
  function goal() {
    modal(
      'Daily reading goal',
      `<p>Choose how many minutes you want to read each day.</p>
 <form id="goalForm"><input type="number" inputmode="numeric" min="1" max="1440" required value="${history.goal()}" aria-label="Daily minutes"><span>min</span><button class="cta">Save</button></form>
 <div class="chips">${[10, 15, 20, 30, 45, 60].map((m) => `<button data-do="goalPreset:${m}">${m} min</button>`).join('')}</div><small>Changes apply from today. Past activity keeps its original goal.</small>`,
    );
    $('goalForm').onsubmit = (e) => {
      e.preventDefault();
      history.target(+$('goalForm').querySelector('input').value);
      date = dateOf(dayKey(new Date()));
      mode = 'day';
      dashboard();
    };
  }
  const actions = {
    activity() {
      date = dateOf(dayKey(new Date()));
      mode = 'day';
      dashboard();
    },
    activityToday() {
      actions.activity();
    },
    activityDate(id) {
      date = dateOf(id);
      mode = 'day';
      dashboard();
    },
    activityMode(id) {
      mode = id;
      dashboard();
    },
    activityStep(id) {
      date = move(date, mode, id === 'back' ? -1 : 1);
      dashboard();
    },
    goal,
    goalPreset(id) {
      $('goalForm').querySelector('input').value = id;
    },
    timer,
    timerPause() {
      history.pause();
      $('sheet').close();
      update();
    },
  };
  function hidden() {
    return document.hidden || $('sheet').open;
  }
  function sync() {
    history.visibility(hidden());
  }
  document.addEventListener('visibilitychange', sync);
  new MutationObserver(sync).observe($('sheet'), { attributes: true, attributeFilter: ['open'] });
  window.addEventListener('pagehide', () => history.visibility(true));
  window.addEventListener('pageshow', sync);
  document.addEventListener('pointerdown', history.touch, true);
  function update() {
    const s = history.session(),
      el = $('timeRead');
    if (s && el) el.textContent = s.paused ? 'Paused' : clock(s.ms);
  }
  setInterval(() => {
    if (history.session()) {
      history.tick();
      update();
    }
  }, 1000);
  return {
    actions,
    history,
    initialize(data) {
      for (const [id, value] of Object.entries(data)) {
        records.set(id, value);
        savedAt.set(id, 0);
      }
    },
    page(b, location) {
      if (prefs.tracking) {
        history.page(b, location, hidden());
        update();
      }
    },
    timerButton: () =>
      prefs.tracking
        ? `<button data-do="timer" aria-label="Reading timer" class="timerBtn">${ico(Timer, 15)}<span id="timeRead">00:00</span></button>`
        : '',
    button: () =>
      prefs.tracking
        ? btn('activity', ChartNoAxesColumn, 'Reading activity', 'round flat tiny')
        : '',
  };
}
