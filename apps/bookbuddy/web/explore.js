import { normalize } from './search.js';
import { shift, dayKey } from './reading.js';
// Each pick carries its Open Library cover ID so sorting never changes its artwork.
const groups = [
  [
    'Literary fiction',
    'fiction novel novels family friendship migration afghanistan literary india',
    `
The Kite Runner|Khaled Hosseini|14846827
A Thousand Splendid Suns|Khaled Hosseini|8579790
And the Mountains Echoed|Khaled Hosseini|7258558
The Namesake|Jhumpa Lahiri|15206072
The God of Small Things|Arundhati Roy|10513792
A Man Called Ove|Fredrik Backman|15524161
The Book Thief|Markus Zusak|15267110
Norwegian Wood|Haruki Murakami|6391163
The Midnight Library|Matt Haig|10313767
A Fine Balance|Rohinton Mistry|8348310
The White Tiger|Aravind Adiga|10497892
The Remains of the Day|Kazuo Ishiguro|95742`,
  ],
  [
    'Mystery & thrillers',
    'mystery thriller crime murder detective serial killer sherlock suspense spy',
    `
The Silent Patient|Alex Michaelides|9407338
Gone Girl|Gillian Flynn|8368314
Murder on the Orient Express|Agatha Christie|11100465
And Then There Were None|Agatha Christie|11172296
The Hound of the Baskervilles|Arthur Conan Doyle|8063264
The Girl on the Train|Paula Hawkins|7350360
The Da Vinci Code|Dan Brown|9255229
The Thursday Murder Club|Richard Osman|10201431
The Adventures of Sherlock Holmes|Arthur Conan Doyle|15576417
The Murder of Roger Ackroyd|Agatha Christie|13151356
The Woman in White|Wilkie Collins|4684227`,
  ],
  [
    'Personal growth',
    'habits focus productivity discipline growth self improvement time mindset motivation success purpose',
    `
Atomic Habits|James Clear|12539702
The Power of Habit|Charles Duhigg|9078085
Deep Work|Cal Newport|7988607
Digital Minimalism|Cal Newport|8507540
Getting Things Done|David Allen|109288
Essentialism|Greg McKeown|7285986
Grit|Angela Duckworth|7438753
Mindset|Carol Dweck|746414
Four Thousand Weeks|Oliver Burkeman|11990973
The 7 Habits of Highly Effective People|Stephen Covey|10079937
Make Time|Jake Knapp|14179816
Tiny Habits|BJ Fogg|9261174`,
  ],
  [
    'Science fiction',
    'science fiction sci fi dystopia spaceship robots space planets galactic alien mars future time travel robot',
    `
Dune|Frank Herbert|11481354
The Martian|Andy Weir|11446888
Project Hail Mary|Andy Weir|11200092
The Time Machine|H. G. Wells|9009316
The War of the Worlds|H. G. Wells|15067080
The Invisible Man|H. G. Wells|6419199
The Left Hand of Darkness|Ursula K. Le Guin|10618463
Foundation|Isaac Asimov|14612610
The Three Body Problem|Cixin Liu|15282926
1984|George Orwell|9267242
Brave New World|Aldous Huxley|8231823
The Hitchhiker's Guide to the Galaxy|Douglas Adams|12986869`,
  ],
  [
    'Money & investing',
    'money finance investing investment economics stock stocks financial wealth trading rich debt market',
    `
The Psychology of Money|Morgan Housel|10389354
Rich Dad Poor Dad|Robert Kiyosaki|8315603
The Intelligent Investor|Benjamin Graham|36434
The Little Book of Common Sense Investing|John Bogle|10464385
I Will Teach You to Be Rich|Ramit Sethi|6305971
Let's Talk Money|Monika Halan|10448525
The Richest Man in Babylon|George Clason|10491331
A Random Walk Down Wall Street|Burton Malkiel|246978
Same as Ever|Morgan Housel|14157635
The Millionaire Next Door|Thomas Stanley|797467`,
  ],
  [
    'Romance',
    'love romance romantic wedding dating marriage relationships married heart lovers',
    `
The Stationery Shop|Marjan Kamali|10211160
Pride and Prejudice|Jane Austen|14348537
Persuasion|Jane Austen|12824691
Jane Eyre|Charlotte Brontë|8235363
Book Lovers|Emily Henry|11567819
The Notebook|Nicholas Sparks|7382153
Beach Read|Emily Henry|9426296
The Seven Husbands of Evelyn Hugo|Taylor Jenkins Reid|8354226
It Ends with Us|Colleen Hoover|10473609
Normal People|Sally Rooney|8794265
The Forty Rules of Love|Elif Shafak|6436021`,
  ],
  [
    'Fantasy',
    'fantasy magic dragons wizard witches mythology kingdoms fairy sword gods dragon',
    `
The Hobbit|J. R. R. Tolkien|14627509
The Fellowship of the Ring|J. R. R. Tolkien|14627060
A Wizard of Earthsea|Ursula K. Le Guin|13617691
The Name of the Wind|Patrick Rothfuss|11480483
The Palace of Illusions|Chitra Banerjee Divakaruni|2412074
The Immortals of Meluha|Amish Tripathi|11152324
Harry Potter and the Philosopher's Stone|J. K. Rowling|15155833
The Lightning Thief|Rick Riordan|7239831
Circe|Madeline Miller|8739376
The Way of Kings|Brandon Sanderson|14658316
A Game of Thrones|George R. R. Martin|9269962`,
  ],
  [
    'Business & technology',
    'business startup startups entrepreneurship leadership management software code programming ai technology marketing sales design entrepreneur',
    `
The Mom Test|Rob Fitzpatrick|10660557
Power and Prediction|Ajay Agrawal|13206681
The Lean Startup|Eric Ries|7104760
Zero to One|Peter Thiel|9002334
The Hard Thing About Hard Things|Ben Horowitz|7279515
Good to Great|Jim Collins|7431270
Start With Why|Simon Sinek|6395237
Never Split the Difference|Chris Voss|8365942
The Pragmatic Programmer|Andrew Hunt|10143650
Clean Code|Robert Martin|8065615
Designing Data Intensive Applications|Martin Kleppmann|8434671
The Design of Everyday Things|Don Norman|15385850`,
  ],
  [
    'History & memoir',
    'history autobiography memoir biography life ancient war india empire civilization childhood politics',
    `
Sapiens|Yuval Noah Harari|8634250
Guns Germs and Steel|Jared Diamond|7884018
The Silk Roads|Peter Frankopan|8963642
Educated|Tara Westover|8314077
When Breath Becomes Air|Paul Kalanithi|11463139
Born a Crime|Trevor Noah|8294078
The Diary of a Young Girl|Anne Frank|13334527
Wings of Fire|A. P. J. Abdul Kalam|9153819
India After Gandhi|Ramachandra Guha|6821235
The Discovery of India|Jawaharlal Nehru|128122
Becoming|Michelle Obama|8824664
The Story of My Experiments with Truth|Mahatma Gandhi|12194052`,
  ],
  [
    'Psychology & wellbeing',
    'psychology thinking mindfulness meditation stress anxiety emotions trauma sleep mental health body mind brain',
    `
Thinking Fast and Slow|Daniel Kahneman|13290711
Predictably Irrational|Dan Ariely|9033558
Influence|Robert Cialdini|431011
Quiet|Susan Cain|7079753
Why We Sleep|Matthew Walker|8814155
The Body Keeps the Score|Bessel van der Kolk|8315367
Feeling Good|David Burns|7273771
The Power of Now|Eckhart Tolle|551262
The Happiness Trap|Russ Harris|7916587
Attached|Amir Levine|8620497
Nonviolent Communication|Marshall Rosenberg|940686
Daring Greatly|Brené Brown|7367250`,
  ],
  [
    'Classics',
    'classics classic literature poems poetry tales adventures stories shakespeare',
    `
The Great Gatsby|F. Scott Fitzgerald|10590366
Great Expectations|Charles Dickens|13322313
A Tale of Two Cities|Charles Dickens|13301713
The Picture of Dorian Gray|Oscar Wilde|14314858
Wuthering Heights|Emily Brontë|12818862
Frankenstein|Mary Shelley|15266215
Little Women|Louisa May Alcott|8775559
The Count of Monte Cristo|Alexandre Dumas|8851690
The Secret Garden|Frances Hodgson Burnett|12622062
Crime and Punishment|Fyodor Dostoevsky|15183762
Anna Karenina|Leo Tolstoy|15310602`,
  ],
  [
    'Science & nature',
    'science physics nature biology evolution astronomy universe cosmos environment animals chemistry mathematics earth',
    `
A Brief History of Time|Stephen Hawking|10432365
Cosmos|Carl Sagan|8283901
The Selfish Gene|Richard Dawkins|133936
The Hidden Life of Trees|Peter Wohlleben|8064205
The Origin of Species|Charles Darwin|15385295
The Gene|Siddhartha Mukherjee|11320163
The Emperor of All Maladies|Siddhartha Mukherjee|11320203
A Short History of Nearly Everything|Bill Bryson|12725620
The Sixth Extinction|Elizabeth Kolbert|7910870
Pale Blue Dot|Carl Sagan|14417175`,
  ],
];
export const genres = groups.map((g) => g[0]);
export const picks = groups.flatMap(([, , text], genre) =>
  text
    .trim()
    .split('\n')
    .map((line) => {
      const [title, author, coverId] = line.split('|');
      return { title, author, coverId, genre, key: normalize(title), name: normalize(author) };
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
