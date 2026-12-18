package app.bookbuddy;

import java.io.*;
import java.net.*;
import java.util.*;
import java.util.concurrent.*;
import javax.net.ssl.HttpsURLConnection;
import org.json.*;

/** Internet Archive audio, including the LibriVox collection. No embedded web pages. */
final class ArchiveAudio {

  static final String ROOT = "https://archive.org/";
  private static final int LIMIT = 50;
  private static final ExecutorService LOOKUPS = Executors.newFixedThreadPool(3);
  private static final String COLLECTIONS =
    "mediatype:audio AND (collection:librivoxaudio OR collection:audio_bookspoetry OR collection:opensource_audio) AND NOT access-restricted-item:true";

  static boolean valid(String id) {
    return id.matches("[a-zA-Z0-9][a-zA-Z0-9._-]{0,159}");
  }

  static JSONObject json(String path) throws Exception {
    return jsonUrl(ROOT + path);
  }

  static JSONObject jsonUrl(String url) throws Exception {
    HttpsURLConnection c = Catalog.open(url, null);
    try (InputStream in = c.getInputStream(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
      byte[] buf = new byte[16384];
      int n;
      while ((n = in.read(buf)) != -1) {
        if (out.size() + n > 5 * 1024 * 1024) throw new IOException("Metadata too large");
        out.write(buf, 0, n);
      }
      return new JSONObject(out.toString("UTF-8"));
    } finally {
      c.disconnect();
    }
  }

  static String norm(String s) {
    return s.replaceAll("[^\\p{L}\\p{N}]+", " ").trim().toLowerCase(Locale.ROOT);
  }

  static String display(String title) {
    if (!title.contains("_")) return title;
    String readable = title
      .replaceFirst("(?i)_[a-f0-9]{8}(?:_\\d{10,})?$", "")
      .replaceFirst("(?i)_(audiobook|audio|au)$", "")
      .replace('_', ' ')
      .trim();
    if (readable.isEmpty()) return title;
    StringBuilder text = new StringBuilder();
    for (String token : readable.split("\\s+")) {
      if (text.length() > 0) text.append(" ");
      text.append(Character.toUpperCase(token.charAt(0))).append(token.substring(1));
    }
    return text.toString();
  }

  private static JSONObject lookup(String q, int page) throws Exception {
    String expr = COLLECTIONS + " AND (title:\"" + q + "\" OR creator:\"" + q + "\"";
    List<String> words = BookSearch.keywords(q);
    if (words.size() >= 2 && words.size() <= 8) {
      StringJoiner required = new StringJoiner(" AND ");
      for (String word : words) required.add("(title:\"" + word + "\" OR creator:\"" + word + "\")");
      expr += " OR (" + required + ")";
    }
    expr += ")";
    JSONObject response = json(
      "advancedsearch.php?q=" +
        Catalog.enc(expr) +
        "&fl%5B%5D=identifier,title,creator,collection&rows=" +
        LIMIT +
        "&page=" +
        page +
        "&sort%5B%5D=downloads+desc&output=json"
    ).optJSONObject("response");
    if (response == null || response.optJSONArray("docs") == null) throw new IOException(
      "Cannot read archive search"
    );
    return response;
  }

  private static String author(JSONObject doc) {
    JSONArray authors = doc.optJSONArray("creator");
    if (authors != null) return authors.optString(0, "");
    return doc.optString("creator", "");
  }

  static JSONObject search(String query, int page, String terms) throws Exception {
    if (page < 1 || query.length() > 160) throw new IOException("Enter a title or author");
    String full = norm(query),
      q = terms.isEmpty() ? full : norm(terms.split("[|]", 2)[0]);
    if (q.isEmpty()) throw new IOException("Enter a title or author");
    JSONObject response = lookup(q, page);
    // Many uploads have title-only metadata. Retry after removing an author suffix.
    if (page == 1 && response.getInt("numFound") == 0) {
      String[] words = full.split(" ");
      int by = full.lastIndexOf(" by ");
      String shorter =
        by > 0
          ? full.substring(0, by)
          : words.length >= 3
            ? full.substring(0, full.lastIndexOf(' ', full.lastIndexOf(' ') - 1))
            : "";
      if (shorter.length() >= 4 && !shorter.equals("the") && !shorter.equals(q)) {
        q = shorter;
        response = lookup(q, 1);
      }
    }
    JSONArray docs = response.getJSONArray("docs");
    List<BookSearch.Ranked> hits = new ArrayList<>();
    BookSearch scorer = new BookSearch(q, false, null);
    for (int i = 0; i < docs.length(); i++) {
      JSONObject doc = docs.getJSONObject(i);
      String id = doc.optString("identifier"),
        raw = doc.optString("title"),
        creator = author(doc);
      if (!valid(id) || raw.isEmpty()) continue;
      boolean classic =
        doc.optString("collection").contains("librivoxaudio") ||
        doc.optString("collection").contains("audio_bookspoetry");
      String title = display(raw);
      String t = norm(title),
        a = norm(creator);
      if (!classic) {
        if (
          t.matches(
            ".*\\b(podcast|review|summary|summaries|chunk|soundtrack|music|playlist|remix|interview|trailer|rom pack|sample|excerpt|exploration squad|box art|snes|mix|background)\\b.*"
          )
        ) continue;
        if (
          !t.equals(q) &&
          !(BookSearch.keywords(t).size()==BookSearch.keywords(q).size() && BookSearch.unordered(q,t,"")) &&
          !t.contains("audiobook") &&
          !t.contains("audio book") &&
          !t.contains("memoir") &&
          !t.contains("unabridged") &&
          !raw.contains("_audio") &&
          !a.equals(q)
        ) continue;
      }
      if (!q.equals(full)) {
        String suffix = full.substring(q.length()).trim().replaceFirst("^by ", "");
        boolean credit =
          !a.isEmpty() && Arrays.asList(a.split(" ")).containsAll(Arrays.asList(suffix.split(" ")));
        boolean possible =
          t.equals(q) ||
          t.equals(q + " a memoir") ||
          t.equals(q + " a novel") ||
          t.startsWith(q + " audiobook");
        if (!possible && !credit) continue;
      }
      JSONObject row = Catalog.item(
        "ia:" + id,
        true,
        title,
        raw.contains("_") && !classic ? "" : creator,
        "audio",
        ""
      )
        .put("archive", true)
        .put("collection", classic ? "LibriVox / Audio Books" : "Community audio")
        .put("identifier", id)
        .put("broadened", !q.equals(full))
        .put("cover", true);
      hits.add(scorer.rank(row));
    }
    hits.sort((a, b) ->
      Integer.compare(
        b.score + (b.row.optString("author").isEmpty() ? 0 : 25),
        a.score + (a.row.optString("author").isEmpty() ? 0 : 25)
      )
    );
    int offset = 0;
    if (terms.matches(".*[|][0-9]{1,2}")) offset = Integer.parseInt(
      terms.substring(terms.lastIndexOf('|') + 1)
    );
    JSONArray rows = new JSONArray();
    int failures = 0;
    // Only offer editions with a publicly listed, supported set of audio tracks.
    List<Future<JSONObject>> jobs = new ArrayList<>();
    int end = Math.min(offset + 6, hits.size());
    for (int i = offset; i < end; i++) {
      JSONObject row = hits.get(i).row;
      jobs.add(LOOKUPS.submit(() -> describe(row)));
    }
    for (Future<JSONObject> job : jobs) {
      try {
        JSONObject row = job.get();
        if (row != null) rows.put(row);
      } catch (ExecutionException unavailable) {
        failures++;
      }
    }
    if (rows.length() == 0 && failures > 0) throw new IOException(
      "Internet Archive couldn’t verify these audio files. Please retry."
    );
    int next = end < hits.size() ? page : response.getInt("numFound") > page * LIMIT ? page + 1 : 0;
    return new JSONObject()
      .put("rows", rows)
      .put("next", next)
      .put("terms", q + "|" + (end < hits.size() ? end : 0));
  }

  static JSONObject describe(JSONObject row) throws Exception {
    JSONObject meta = json("metadata/" + row.getString("identifier"));
    JSONArray tracks = select(meta);
    if (tracks.length() == 0) return null;
    long bytes = 0;
    double seconds = 0;
    for (int i = 0; i < tracks.length(); i++) {
      JSONObject f = tracks.getJSONObject(i);
      bytes += f.getLong("size");
      seconds += f.optDouble("length", 0);
    }
    if (
      seconds > 0 && seconds < 1800 && row.optString("collection").equals("Community audio")
    ) return null;
    String duration =
      seconds >= 60
        ? (seconds >= 3600 ? (int) seconds / 3600 + "h " : "") + (((int) seconds / 60) % 60) + "m · "
        : "";
    return row
      .put("info", duration + String.format(Locale.US, "%.1f MB", bytes / 1048576d))
      .put("format", Catalog.ext(tracks.getJSONObject(0).getString("name")))
      .put("bytes", bytes)
      .put("trackCount", tracks.length());
  }

  static JSONArray select(JSONObject meta) throws Exception {
    JSONObject metadata = meta.optJSONObject("metadata");
    if (
      metadata == null ||
      metadata.optBoolean("access-restricted-item") ||
      metadata.optBoolean("noindex") ||
      meta.optBoolean("is_dark")
    ) return new JSONArray();
    JSONArray files = meta.getJSONArray("files");
    Map<String, List<JSONObject>> groups = new HashMap<>();
    for (int i = 0; i < files.length(); i++) {
      JSONObject f = files.getJSONObject(i);
      String name = f.optString("name"),
        ext = Catalog.ext(name);
      if (
        !Catalog.AUDIO.contains(ext) ||
        f.optBoolean("private") ||
        f.optLong("size") <= 0 ||
        !f.optString("md5").matches("(?i)[a-f0-9]{32}") ||
        name.contains("\\") ||
        name.contains("/") ||
        name.contains("..")
      ) continue;
      String key = (f.optString("source").equals("original") ? "original" : "derived") + ext;
      groups.computeIfAbsent(key, k -> new ArrayList<>()).add(f);
    }
    for (String source : List.of("original", "derived"))
      for (String ext : List.of("mp3", "m4b", "m4a", "ogg", "opus", "flac", "wav", "aac")) {
        List<JSONObject> tracks = groups.get(source + ext);
        if (tracks == null || tracks.size() > 1000) continue;
        tracks.sort(Comparator.comparing(f -> natural(f.optString("name"))));
        return new JSONArray(tracks);
      }
    return new JSONArray();
  }

  private static String natural(String path) {
    java.util.regex.Matcher matcher = java.util.regex.Pattern.compile("\\d+").matcher(
      path.toLowerCase(Locale.ROOT)
    );
    StringBuffer out = new StringBuffer();
    while (matcher.find())
      matcher.appendReplacement(out, String.format(Locale.ROOT, "%16s", matcher.group()));
    return matcher.appendTail(out).toString();
  }

  static String url(String id, JSONObject file) throws Exception {
    if (!valid(id)) throw new IOException("Invalid archive identifier");
    return ROOT + "download/" + id + "/" + Catalog.enc(file.getString("name")).replace("+", "%20");
  }
}
