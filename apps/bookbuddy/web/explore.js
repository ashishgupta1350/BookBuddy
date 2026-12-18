import { normalize } from './search.js';
import { shift, dayKey } from './reading.js';
const groups = [
  [
    'Literary fiction',
    'fiction novel novels family friendship migration afghanistan literary india',
    `
The Kite Runner|Khaled Hosseini
A Thousand Splendid Suns|Khaled Hosseini
And the Mountains Echoed|Khaled Hosseini
The Namesake|Jhumpa Lahiri
The God of Small Things|Arundhati Roy
A Man Called Ove|Fredrik Backman
The Book Thief|Markus Zusak
Norwegian Wood|Haruki Murakami
The Midnight Library|Matt Haig
A Fine Balance|Rohinton Mistry
The White Tiger|Aravind Adiga
The Remains of the Day|Kazuo Ishiguro`,
  ],
  [
    'Mystery & thrillers',
    'mystery thriller crime murder detective serial killer sherlock suspense spy',
    `
The Silent Patient|Alex Michaelides
Gone Girl|Gillian Flynn
Murder on the Orient Express|Agatha Christie
And Then There Were None|Agatha Christie
The Hound of the Baskervilles|Arthur Conan Doyle
The Girl on the Train|Paula Hawkins
The Da Vinci Code|Dan Brown
The Thursday Murder Club|Richard Osman
The Adventures of Sherlock Holmes|Arthur Conan Doyle
The Murder of Roger Ackroyd|Agatha Christie
The Woman in White|Wilkie Collins`,
  ],
  [
    'Personal growth',
    'habits focus productivity discipline growth self improvement time mindset motivation success purpose',
    `
Atomic Habits|James Clear
The Power of Habit|Charles Duhigg
Deep Work|Cal Newport
Digital Minimalism|Cal Newport
Getting Things Done|David Allen
Essentialism|Greg McKeown
Grit|Angela Duckworth
Mindset|Carol Dweck
Four Thousand Weeks|Oliver Burkeman
The 7 Habits of Highly Effective People|Stephen Covey
Make Time|Jake Knapp
Tiny Habits|BJ Fogg`,
  ],
  [
    'Science fiction',
    'science fiction sci fi dystopia spaceship robots space planets galactic alien mars future time travel robot',
    `
Dune|Frank Herbert
The Martian|Andy Weir
Project Hail Mary|Andy Weir
The Time Machine|H. G. Wells
The War of the Worlds|H. G. Wells
The Invisible Man|H. G. Wells
The Left Hand of Darkness|Ursula K. Le Guin
Foundation|Isaac Asimov
The Three Body Problem|Cixin Liu
1984|George Orwell
Brave New World|Aldous Huxley
The Hitchhiker's Guide to the Galaxy|Douglas Adams`,
  ],
  [
    'Money & investing',
    'money finance investing investment economics stock stocks financial wealth trading rich debt market',
    `
The Psychology of Money|Morgan Housel
Rich Dad Poor Dad|Robert Kiyosaki
The Intelligent Investor|Benjamin Graham
The Little Book of Common Sense Investing|John Bogle
I Will Teach You to Be Rich|Ramit Sethi
Let's Talk Money|Monika Halan
The Richest Man in Babylon|George Clason
A Random Walk Down Wall Street|Burton Malkiel
Same as Ever|Morgan Housel
The Millionaire Next Door|Thomas Stanley`,
  ],
  [
    'Romance',
    'love romance romantic wedding dating marriage relationships married heart lovers',
    `
The Stationery Shop|Marjan Kamali
Pride and Prejudice|Jane Austen
Persuasion|Jane Austen
Jane Eyre|Charlotte Brontë
Book Lovers|Emily Henry
The Notebook|Nicholas Sparks
Beach Read|Emily Henry
The Seven Husbands of Evelyn Hugo|Taylor Jenkins Reid
It Ends with Us|Colleen Hoover
Normal People|Sally Rooney
The Forty Rules of Love|Elif Shafak`,
  ],
  [
    'Fantasy',
    'fantasy magic dragons wizard witches mythology kingdoms fairy sword gods dragon',
    `
The Hobbit|J. R. R. Tolkien
The Fellowship of the Ring|J. R. R. Tolkien
A Wizard of Earthsea|Ursula K. Le Guin
The Name of the Wind|Patrick Rothfuss
The Palace of Illusions|Chitra Banerjee Divakaruni
The Immortals of Meluha|Amish Tripathi
Harry Potter and the Philosopher's Stone|J. K. Rowling
The Lightning Thief|Rick Riordan
Circe|Madeline Miller
The Way of Kings|Brandon Sanderson
A Game of Thrones|George R. R. Martin`,
  ],
  [
    'Business & technology',
    'business startup startups entrepreneurship leadership management software code programming ai technology marketing sales design entrepreneur',
    `
The Mom Test|Rob Fitzpatrick
Power and Prediction|Ajay Agrawal
The Lean Startup|Eric Ries
Zero to One|Peter Thiel
The Hard Thing About Hard Things|Ben Horowitz
Good to Great|Jim Collins
Start With Why|Simon Sinek
Never Split the Difference|Chris Voss
The Pragmatic Programmer|Andrew Hunt
Clean Code|Robert Martin
Designing Data Intensive Applications|Martin Kleppmann
The Design of Everyday Things|Don Norman`,
  ],
  [
    'History & memoir',
    'history autobiography memoir biography life ancient war india empire civilization childhood politics',
    `
Sapiens|Yuval Noah Harari
Guns Germs and Steel|Jared Diamond
The Silk Roads|Peter Frankopan
Educated|Tara Westover
When Breath Becomes Air|Paul Kalanithi
Born a Crime|Trevor Noah
The Diary of a Young Girl|Anne Frank
Wings of Fire|A. P. J. Abdul Kalam
India After Gandhi|Ramachandra Guha
The Discovery of India|Jawaharlal Nehru
Becoming|Michelle Obama
The Story of My Experiments with Truth|Mahatma Gandhi`,
  ],
  [
    'Psychology & wellbeing',
    'psychology thinking mindfulness meditation stress anxiety emotions trauma sleep mental health body mind brain',
    `
Thinking Fast and Slow|Daniel Kahneman
Predictably Irrational|Dan Ariely
Influence|Robert Cialdini
Quiet|Susan Cain
Why We Sleep|Matthew Walker
The Body Keeps the Score|Bessel van der Kolk
Feeling Good|David Burns
The Power of Now|Eckhart Tolle
The Happiness Trap|Russ Harris
Attached|Amir Levine
Nonviolent Communication|Marshall Rosenberg
Daring Greatly|Brené Brown`,
  ],
  [
    'Classics',
    'classics classic literature poems poetry tales adventures stories shakespeare',
    `
The Great Gatsby|F. Scott Fitzgerald
Great Expectations|Charles Dickens
A Tale of Two Cities|Charles Dickens
The Picture of Dorian Gray|Oscar Wilde
Wuthering Heights|Emily Brontë
Frankenstein|Mary Shelley
Little Women|Louisa May Alcott
The Count of Monte Cristo|Alexandre Dumas
The Secret Garden|Frances Hodgson Burnett
Crime and Punishment|Fyodor Dostoevsky
Anna Karenina|Leo Tolstoy`,
  ],
  [
    'Science & nature',
    'science physics nature biology evolution astronomy universe cosmos environment animals chemistry mathematics earth',
    `
A Brief History of Time|Stephen Hawking
Cosmos|Carl Sagan
The Selfish Gene|Richard Dawkins
The Hidden Life of Trees|Peter Wohlleben
The Origin of Species|Charles Darwin
The Gene|Siddhartha Mukherjee
The Emperor of All Maladies|Siddhartha Mukherjee
A Short History of Nearly Everything|Bill Bryson
The Sixth Extinction|Elizabeth Kolbert
Pale Blue Dot|Carl Sagan`,
  ],
];
export const genres = groups.map((g) => g[0]);
export const picks = groups.flatMap(([, , text], genre) =>
  text
    .trim()
    .split('\n')
    .map((line) => {
      const [title, author] = line.split('|');
      return { title, author, genre, key: normalize(title), name: normalize(author) };
    }),
);
picks.forEach((p, id) => (p.id = id));
function hash(s) {
  let value = 2166136261;
  for (let i = 0; i < s.length; i++) value = Math.imul(value ^ s.charCodeAt(i), 16777619);
  return (value >>> 0) / 4294967296;
}
export function signals(journal, books, store, today) {
  const history = new Map();
  for (let age = 0; age < 90; age++) {
    const data = journal.get(dayKey(shift(today, -age)));
    for (const [id, b] of Object.entries(data.books)) {
      const item = history.get(id) || { ...b, minutes: 0 };
      item.minutes += (b.ms / 60000) * 2 ** (-age / 35);
      history.set(id, item);
    }
  }
  for (const b of books) {
    if (b.audio || b.state !== 'ready') continue;
    const progress = Number(store[b.id + 'pct'] || 0);
    if (progress >= 3) {
      const item = history.get(b.id) || { title: b.title, author: b.author, minutes: 0 };
      item.progress = progress;
      history.set(b.id, item);
    }
  }
  return [...history.values()].filter((b) => b.minutes >= 0.5 || b.progress >= 3);
}
export function recommend(history, books, seed) {
  const scores = genres.map(() => 0),
    authors = new Map(),
    seen = new Set();
  const identify = (title) => {
    const key = normalize(title?.split(/[:：]|\s+[–—-]\s+/)[0]);
    return (
      picks.find((p) => p.key === key) ||
      picks.find((p) => key.startsWith(p.key + ' ') && p.key.length > 8)
    );
  };
  for (const b of books) if (!b.audio && b.state === 'ready') seen.add(identify(b.title)?.key);
  let evidence = 0;
  for (const b of history) {
    const item = identify(b.title);
    if (item) seen.add(item.key);
    const author = normalize(b.author);
    const name =
      item?.name ||
      picks.find(
        (p) =>
          p.name === author ||
          author.split(' ').sort().join(' ') === p.name.split(' ').sort().join(' '),
      )?.name;
    const weight = Math.min(3, Math.sqrt((b.minutes || 0) / 12) + (b.progress || 0) / 100);
    if (name) authors.set(name, (authors.get(name) || 0) + weight);
    let related = item
      ? [item.genre]
      : [...new Set(picks.filter((p) => p.name === name).map((p) => p.genre))];
    if (!related.length) {
      const words = normalize(b.title).split(' ');
      related = groups.flatMap(([, tags], i) =>
        tags.split(' ').some((tag) => words.includes(tag)) ? [i] : [],
      );
    }
    if (related.length) evidence += weight;
    for (const i of related) scores[i] += weight / related.length;
  }
  // Limit the influence of one book and leave room for discovery even with a long history.
  const quota = evidence ? Math.min(6, 2 + Math.floor(evidence / 2)) : 0;
  const remaining = picks
    .filter((p) => !seen.has(p.key))
    .map((p) => ({
      ...p,
      random: hash(seed + '|' + p.title),
      affinity: scores[p.genre] + (authors.get(p.name) || 0),
    }));
  const forYou = [],
    counts = genres.map(() => 0),
    chosen = new Set();
  function take(p) {
    forYou.push(p);
    counts[p.genre]++;
    chosen.add(p.id);
  }
  for (const p of [...remaining].sort((a, b) => b.affinity - a.affinity || a.random - b.random)) {
    if (!p.affinity || forYou.length >= quota) break;
    if (counts[p.genre] < Math.min(4, quota) && !forYou.some((x) => x.name === p.name)) take(p);
  }
  const tailored = forYou.length;
  const shuffled = remaining.sort((a, b) => a.random - b.random);
  for (const p of shuffled) {
    if (forYou.length >= 8) break;
    if (!counts[p.genre] && !forYou.some((x) => x.name === p.name)) take(p);
  }
  const shelves = genres
    .map((name, i) => ({
      name,
      i,
      books: shuffled
        .filter((p) => p.genre === i && !chosen.has(p.id))
        .sort((a, b) => b.affinity - a.affinity),
    }))
    .filter((s) => s.books.length)
    .sort((a, b) => scores[b.i] - scores[a.i] || hash(seed + a.name) - hash(seed + b.name));
  return { forYou, tailored, shelves };
}
