package app.bookbuddy;

import java.io.IOException;
import java.text.Normalizer;
import java.util.*;
import java.util.regex.*;
import org.json.*;
import org.jsoup.nodes.*;

/** Rerank file records, not journal/series labels. Network access is injectable for regression tests. */
final class BookSearch {

  interface Fetch {
    Document get(String relative) throws Exception;
  }

  private static final String BOOKS =
    "&topics%5B%5D=l&topics%5B%5D=f&topics%5B%5D=r&topics%5B%5D=c";
  private static final Pattern PAGE_COUNT = Pattern.compile("new Paginator\\([^,]+,\\s*(\\d+),");
  private static final Pattern SEPARATOR = Pattern.compile("(?i)\\s+by\\s+");
  private final String raw, title, author;
  private final boolean all, booksOnly;
  private static final Pattern DERIVATIVE = Pattern.compile(
    "\\b(?:play script|adapted from|based on the novel|study guide|reading guide|summary of|summary and analysis|book summary|stage adaptation)\\b"
  );
  private static final String DEVICE_LANGUAGE = Locale.getDefault().getDisplayLanguage(
    Locale.ENGLISH
  );
  private final Fetch fetch;

  BookSearch(String query, boolean all, Fetch fetch) {
    this(query, all, fetch, !all);
  }

  BookSearch(String query, boolean all, Fetch fetch, boolean booksOnly) {
    this.fetch = fetch;
    this.all = all;
    this.booksOnly = booksOnly;
    raw = query.trim().replaceAll("\\s+", " ");
    String[] parts = SEPARATOR.split(raw, 2);
    title = parts[0];
    author = parts.length > 1 ? parts[1] : "";
  }

  static String norm(String s) {
    return Normalizer.normalize(s.toLowerCase(Locale.ROOT), Normalizer.Form.NFKD)
      .replaceAll("\\p{M}+", "")
      .replace("&", " and ")
      .replaceAll("['’]", "")
      .replaceAll("[^\\p{L}\\p{N}]+", " ")
      .trim();
  }

  static List<String> keywords(String s) {
    List<String> words = new ArrayList<>();
    for (String word : norm(s).split(" ")) {
      if (
        !word.isEmpty() &&
        !Set.of("the", "a", "an", "of", "and", "by", "in", "to", "for").contains(word)
      ) words.add(word);
    }
    return words;
  }

  static boolean unordered(String query, String title, String author) {
    List<String> wanted = keywords(query);
    if (wanted.size() < 2) return false;
    List<String> available = keywords(title + " " + author);
    for (String word : wanted) if (!available.remove(word)) return false;
    return true;
  }

  // Accept an adjacent transposition in a name without loosening title matches.
  private static boolean matchesName(String word, String name) {
    if (word.equals(name)) return true;
    if (word.length() < 4 || word.length() != name.length()) return false;
    int i = 0;
    while (i < word.length() && word.charAt(i) == name.charAt(i)) i++;
    return (
      i + 1 < word.length() &&
      word.charAt(i) == name.charAt(i + 1) &&
      word.charAt(i + 1) == name.charAt(i) &&
      word.substring(i + 2).equals(name.substring(i + 2))
    );
  }

  private static int nameHits(String words, String names) {
    int n = 0;
    String[] tokens = names.split(" ");
    for (String word : words.split(" ")) {
      if (word.isEmpty()) continue;
      for (String name : tokens)
        if (matchesName(word, name)) {
          n++;
          break;
        }
    }
    return n;
  }

  static final class Ranked {

    final JSONObject row;
    final int score;
    final boolean strong;

    Ranked(JSONObject row, int score, boolean strong) {
      this.row = row;
      this.score = score;
      this.strong = strong;
    }
  }

  Ranked rank(JSONObject row) {
    String original = row.optString("title"),
      t = norm(original),
      a = norm(row.optString("author"));
    String main = norm(original.split("[:：]|\\s+[–—-]\\s+", 2)[0]);
    String target = norm(title),
      writer = norm(author),
      full = norm(raw);
    // "by" can also be part of the actual book name.
    if (t.equals(full) || main.equals(full)) {
      target = full;
      writer = "";
    }
    String[] terms = target.split(" ");
    String padded = " " + t + " ";
    int titleWords = 0,
      coverage = 0;
    for (String word : terms) {
      boolean found = padded.contains(" " + word + " ");
      if (found) titleWords++;
      if (found || nameHits(word, a) > 0) coverage++;
    }
    boolean exact = t.equals(target) || main.equals(target);
    boolean starts = t.startsWith(target + " ");
    boolean phrase = padded.contains(" " + target + " ");
    boolean authorOnly = nameHits(target, a) == terms.length;
    boolean combined =
      coverage == terms.length &&
      titleWords > 0 &&
      titleWords < terms.length &&
      target.startsWith(main + " ");
    boolean reordered =
      !exact && unordered(target, main, "") && keywords(main).size() == keywords(target).size();
    int score = exact
      ? 1000
      : combined
        ? 950
        : reordered
          ? 920
          : starts
            ? 850
            : phrase
              ? 710
              : authorOnly
                ? 680
                : unordered(target, t, a)
                  ? 520
                  : 0;
    score += (200 * coverage) / terms.length + (100 * titleWords) / terms.length;
    int names = nameHits(writer, a);
    boolean attributed = writer.isEmpty() || names == writer.split(" ").length;
    if (!writer.isEmpty()) score += attributed ? 500 : names > 0 ? 170 : 0;
    boolean article = row.optBoolean("article");
    if (article) score -= 600;
    boolean derivative = DERIVATIVE.matcher(t).find() && !DERIVATIVE.matcher(target).find();
    if (derivative) score -= 410;
    // Prefer a credited author over a passing mention in another book's subtitle.
    if (authorOnly && writer.isEmpty()) score += 240;
    // When two editions have the same title, a sole author credit is more
    // specific than one that also lists a translator or stage adapter.
    if ((!writer.isEmpty() && attributed) || authorOnly) {
      String credit = writer.isEmpty() ? target : writer;
      if (credit.split(" ").length == a.split(" ").length) score += 45;
    }
    boolean localLanguage =
      !DEVICE_LANGUAGE.isEmpty() && DEVICE_LANGUAGE.equalsIgnoreCase(row.optString("language"));
    if (localLanguage) score += 60;
    boolean readable = row.optBoolean("audio") || row.optBoolean("canRead");
    if (!readable) score -= 230;
    if (row.optString("format").equals("epub")) score += 45;
    if (row.optString("format").equals("pdf")) score += 15;
    if (t.equals(target)) score += 20;
    return new Ranked(
      row,
      score,
      !article &&
        !derivative &&
        attributed &&
        (exact ||
          reordered ||
          combined ||
          starts ||
          (authorOnly && (localLanguage || !row.has("language")))) &&
        readable
    );
  }

  private static final class Page {

    final JSONArray items;
    final boolean more;

    Page(Document doc, int index) throws Exception {
      items = Catalog.lib(doc);
      int count = 0;
      for (Element script : doc.select("script")) {
        Matcher m = PAGE_COUNT.matcher(script.data());
        if (m.find()) {
          count = Integer.parseInt(m.group(1));
          break;
        }
      }
      more = count > 0 ? index < count : items.length() >= 25;
    }
  }

  private Page get(String terms, int index) throws Exception {
    String url =
      "/index.php?req=" +
      Catalog.enc(terms) +
      (all ? "" : BOOKS) +
      "&objects%5B%5D=f&covers=on&order=year&ordermode=desc&page=" +
      index;
    return new Page(fetch.get(url), index);
  }

  private boolean merge(Map<String, Ranked> unique, Page page) throws Exception {
    boolean strong = false;
    for (int i = 0; i < page.items.length(); i++) {
      JSONObject row = page.items.getJSONObject(i);
      if (booksOnly && row.optBoolean("article")) continue;
      Ranked r = rank(row);
      unique.putIfAbsent(row.getString("key"), r);
      strong |= r.strong;
    }
    return strong;
  }

  JSONObject run(int index, String previousTerms) throws Exception {
    if (index < 1 || raw.isEmpty() || raw.length() > 160) throw new IOException(
      "Enter a title or author"
    );
    String terms = previousTerms;
    String missingName = "";
    if (index == 1) terms = raw;
    Page page = get(terms, index);
    // Retain literal titles containing 'by'. When the literal query misses, use the
    // title for retrieval and score the author's spelling separately.
    if (index == 1 && !author.isEmpty() && page.items.length() == 0) {
      terms = title + " " + author.split(" ")[0];
      page = get(terms, 1);
      if (page.items.length() == 0 && !terms.equals(title)) {
        terms = title;
        page = get(terms, 1);
      }
    } else if (index == 1 && page.items.length() == 0 && raw.split(" ").length >= 4) {
      // A trailing author surname can be misspelled even without the "by" delimiter.
      String shorter = raw.substring(0, raw.lastIndexOf(' '));
      missingName = norm(raw.substring(raw.lastIndexOf(' ') + 1));
      terms = shorter;
      page = get(terms, 1);
    }
    Map<String, Ranked> unique = new LinkedHashMap<>();
    boolean strong = merge(unique, page);
    // A query containing "by" sometimes retrieves only books whose subtitles
    // mention the requested author. Try the title itself and rank using both.
    if (index == 1 && !author.isEmpty() && !terms.equals(title) && !strong) {
      try {
        Page byTitle = get(title, 1);
        if (byTitle.items.length() > 0) {
          terms = title;
          page = byTitle;
          strong = merge(unique, page);
        }
      } catch (IOException unavailable) {
        // Keep the literal results when the additional lookup is unavailable.
      }
    }
    // The host often enforces 25 hits even when asked for 100. Scan ahead on weak
    // matches, then return the first unread server page so paging never repeats a batch.
    int last = index;
    while (index == 1 && !strong && page.more && last < 3) {
      Page next;
      try {
        next = get(terms, last + 1);
      } catch (IOException unavailable) {
        break;
      }
      last++;
      page = next;
      strong = merge(unique, page);
    }
    List<Ranked> ranked = new ArrayList<>(unique.values());
    ranked.sort((l, r) -> Integer.compare(r.score, l.score));
    JSONArray rows = new JSONArray();
    for (Ranked r : ranked) {
      if (
        missingName.isEmpty() || nameHits(missingName, norm(r.row.optString("author"))) > 0
      ) rows.put(r.row);
    }
    if (!missingName.isEmpty() && rows.length() == 0) return new JSONObject()
      .put("rows", rows)
      .put("terms", raw)
      .put("next", 0);
    return new JSONObject()
      .put("rows", rows)
      .put("terms", terms)
      .put("next", page.more ? last + 1 : 0);
  }
}
