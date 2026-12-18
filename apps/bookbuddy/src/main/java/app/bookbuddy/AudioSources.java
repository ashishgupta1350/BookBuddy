package app.bookbuddy;

import java.io.IOException;
import java.net.*;
import java.util.*;
import java.util.regex.*;
import javax.net.ssl.HttpsURLConnection;
import org.json.*;
import org.jsoup.nodes.*;

final class AudioSources {

  private static final String GUTENBERG = "https://www.gutenberg.org";
  private static final Set<String> AUDIO_HOSTS = Set.of(
    "ipaudio.club",
    "ipaudio2.com",
    "ipaudio3.club",
    "ipaudio4.com",
    "ipaudio5.com",
    "ipaudio6.com",
    "ipaudio6.club"
  );
  private static final Pattern ARTICLE_TITLE = Pattern.compile(
    "(?i)^(.+?)\\s+[–—-]\\s+(.+?)\\s+Audiobook(?:\\s+\\(Online\\))?$"
  );

  static JSONArray librivox(String query) throws Exception {
    String[] parts = query.split("(?i)\\s+by\\s+", 2);
    String title = parts[0].replaceFirst("(?i)^the\\s+", "");
    String url =
      "https://librivox.org/api/feed/audiobooks/?format=json&limit=6&title=" + Catalog.enc(title);
    JSONObject data;
    try {
      data = ArchiveAudio.jsonUrl(url);
    } catch (IOException e) {
      if ("HTTP 404".equals(e.getMessage())) return new JSONArray();
      throw e;
    }
    JSONArray books = data.optJSONArray("books"),
      rows = new JSONArray();
    if (books == null) return rows;
    for (int i = 0; i < books.length() && rows.length() < 3; i++) {
      JSONObject book = books.getJSONObject(i);
      String name = book.optString("title"),
        author = "";
      JSONArray authors = book.optJSONArray("authors");
      if (authors != null && authors.length() > 0) {
        JSONObject a = authors.getJSONObject(0);
        author = (a.optString("first_name") + " " + a.optString("last_name")).trim();
      }
      String id = book
        .optString("url_iarchive")
        .replaceFirst("^https?://(?:www\\.)?archive\\.org/details/", "");
      if (!ArchiveAudio.valid(id) || !matches(query, name, author)) continue;
      JSONObject hit = archiveRow(id, name, author, "LibriVox", "Human narration");
      JSONObject ready = ArchiveAudio.describe(hit);
      if (ready != null) rows.put(ready);
    }
    return rows;
  }

  static boolean matches(String query, String title, String author) {
    String t = ArchiveAudio.norm(title),
      q = ArchiveAudio.norm(query),
      a = ArchiveAudio.norm(author);
    t = t.replaceFirst("^the ", "");
    q = q.replaceFirst("^the ", "");
    if (q.isEmpty() || t.isEmpty()) return false;
    if (
      (" " + t + " ").contains(" " + q + " ") ||
      (!a.isEmpty() && (" " + a + " ").contains(" " + q + " "))
    ) return true;
    if (!q.startsWith(t + " ")) return BookSearch.unordered(query,title,author);
    String suffix = q.substring(t.length()).trim().replaceFirst("^by ", "");
    return !a.isEmpty() && Arrays.asList(a.split(" ")).containsAll(Arrays.asList(suffix.split(" ")));
  }

  private static JSONObject archiveRow(
    String id,
    String title,
    String author,
    String source,
    String collection
  ) throws Exception {
    return Catalog.item("ia:" + id, true, title, author, "audio", "")
      .put("archive", true)
      .put("source", source)
      .put("identifier", id)
      .put("collection", collection)
      .put("cover", true);
  }

  static JSONArray gutenberg(String query, String human, String openAudio) throws Exception {
    JSONArray rows = new JSONArray();
    for (String index : List.of(human, openAudio)) {
      boolean generated = index == openAudio;
      int found = 0;
      for (String line : index.split("\n")) {
        String[] fields = line.stripTrailing().split("\t", -1);
        if (fields.length != 3 || !matches(query, fields[1], fields[2])) continue;
        String id = fields[0];
        if (generated) {
          if (!ArchiveAudio.valid(id)) continue;
          JSONObject hit = ArchiveAudio.describe(
            archiveRow(id, fields[1], fields[2], "Project Gutenberg", "Computer narration")
          );
          if (hit != null) {
            rows.put(hit);
            found++;
          }
        } else {
          if (!id.matches("[0-9]{1,7}")) continue;
          Document doc = Catalog.html(GUTENBERG + "/ebooks/" + id, null);
          JSONArray tracks = new JSONArray();
          Set<String> urls = new LinkedHashSet<>();
          for (Element link : doc.select("a[href$=.mp3]")) {
            String url = link.absUrl("href");
            if (trustedTrack(url) && urls.add(url)) tracks.put(url);
          }
          if (tracks.length() > 0) {
            rows.put(directRow("pg:" + id, fields[1], fields[2], "Project Gutenberg", tracks));
            found++;
          }
        }
        if (found >= 2) break;
      }
    }
    return rows;
  }

  static JSONArray find(String query) throws Exception {
    String title = query.split("(?i)\\s+by\\s+", 2)[0];
    return parseFind(query, Catalog.html("https://findaudiobook.com/?s=" + Catalog.enc(title), null));
  }

  static JSONArray parseFind(String query, Document doc) throws Exception {
    JSONArray rows = new JSONArray();
    Set<String> editions = new HashSet<>();
    for (Element article : doc.select("article")) {
      Element link = article.selectFirst("h2.entry-title a");
      if (link == null) continue;
      Matcher fields = ARTICLE_TITLE.matcher(link.text());
      if (!fields.matches() || !matches(query, fields.group(2), fields.group(1))) continue;
      Set<String> urls = new LinkedHashSet<>();
      JSONArray tracks = new JSONArray();
      for (Element source : article.select("audio source[src], audio[src]")) {
        String url = source.absUrl("src").split("\\?", 2)[0];
        if (trustedTrack(url) && urls.add(url)) tracks.put(url);
      }
      String edition =
        ArchiveAudio.norm(fields.group(1)) +
        "|" +
        ArchiveAudio.norm(fields.group(2)) +
        "|" +
        tracks.length();
      if (tracks.length() > 1 && editions.add(edition)) rows.put(
        directRow(
          "find:" + new URL(link.absUrl("href")).getPath(),
          fields.group(2),
          fields.group(1),
          "Find Audiobook",
          tracks
        )
      );
      if (rows.length() >= 2) break;
    }
    return rows;
  }

  private static JSONObject directRow(
    String key,
    String title,
    String author,
    String source,
    JSONArray tracks
  ) throws Exception {
    return Catalog.item(
      key,
      true,
      title,
      author,
      "mp3",
      tracks.length() + (tracks.length() == 1 ? " track" : " tracks")
    )
      .put("source", source)
      .put("direct", tracks)
      .put("trackCount", tracks.length());
  }

  static boolean trustedTrack(String address) {
    try {
      URL url = new URL(address);
      return (
        "https".equals(url.getProtocol()) &&
        url.getPort() == -1 &&
        url.getUserInfo() == null &&
        url.getQuery() == null &&
        url.getRef() == null &&
        url.getPath().endsWith(".mp3") &&
        (AUDIO_HOSTS.contains(url.getHost()) ||
          ("www.gutenberg.org".equals(url.getHost()) &&
            url.getPath().matches("/files/[0-9]+/mp3/[^/]+[.]mp3")))
      );
    } catch (MalformedURLException e) {
      return false;
    }
  }
}
