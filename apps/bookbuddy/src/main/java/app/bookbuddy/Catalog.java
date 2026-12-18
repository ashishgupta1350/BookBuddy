package app.bookbuddy;

import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.regex.*;
import javax.net.ssl.HttpsURLConnection;
import org.json.*;
import org.jsoup.Jsoup;
import org.jsoup.nodes.*;
import org.jsoup.select.Elements;

// Library Genesis port of OpenlibExtended v1.8.2, search_manager.dart and libgen_service.dart.
final class Catalog {

  static final List<String> LIB = List.of("libgen.li", "libgen.vg", "libgen.bz");
  static final List<String> BAY = List.of("audiobookbay.lu", "audiobookbay.is", "audiobookbay.nl");
  static final Set<String> BOOK = Set.of("epub", "pdf", "mobi", "azw3", "fb2", "cbz");
  static final Set<String> AUDIO = Set.of("m4b", "mp3", "m4a", "aac", "ogg", "flac", "opus", "wav");
  static final Pattern MD5 = Pattern.compile("(?i)md5=([0-9a-f]{32})");

  static String enc(String s) throws Exception {
    return URLEncoder.encode(s, "UTF-8");
  }

  static String ext(String file) {
    return file.substring(file.lastIndexOf('.') + 1).toLowerCase(Locale.ROOT);
  }

  static HttpsURLConnection open(String src, String ref) throws Exception {
    return open(src, ref, false);
  }

  private static HttpsURLConnection open(String src, String ref, boolean head) throws Exception {
    return open(src, ref, head, false);
  }

  private static HttpsURLConnection open(
    String src,
    String ref,
    boolean head,
    boolean thumbnail
  ) throws Exception {
    URL url = new URL(src);
    for (int n = 0; n < 6; n++) {
      if (
        !url.getProtocol().equals("https") ||
        url.getUserInfo() != null ||
        (url.getPort() != -1 && url.getPort() != 443)
      ) throw new IOException("Untrusted download address");
      for (InetAddress addr : InetAddress.getAllByName(url.getHost()))
        if (
          addr.isAnyLocalAddress() ||
          addr.isLoopbackAddress() ||
          addr.isSiteLocalAddress() ||
          addr.isLinkLocalAddress() ||
          addr.isMulticastAddress()
        ) throw new IOException("Local addresses are blocked");
      HttpsURLConnection c = (HttpsURLConnection) url.openConnection();
      c.setConnectTimeout(thumbnail ? 3000 : BAY.contains(url.getHost()) ? 5000 : 9000);
      c.setReadTimeout(thumbnail ? 4000 : 20000);
      c.setInstanceFollowRedirects(false);
      if (head) c.setRequestMethod("HEAD");
      c.setRequestProperty(
        "User-Agent",
        "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/130.0.0.0 Mobile Safari/537.36"
      );
      if (ref != null) c.setRequestProperty("Referer", ref);
      int code = c.getResponseCode();
      if (code == 200) return c;
      String next = c.getHeaderField("Location");
      c.disconnect();
      if (code < 300 || code > 399 || next == null) throw new IOException("HTTP " + code);
      url = new URL(url, next);
    }
    throw new IOException("Too many redirects");
  }

  static String streamAddress(String url) throws Exception {
    URL source = new URL(url);
    boolean archive =
      "archive.org".equals(source.getHost()) && source.getPath().startsWith("/download/");
    if (!archive && !AudioSources.trustedTrack(url)) throw new IOException(
      "Unknown streaming source"
    );
    HttpsURLConnection connection = open(url, null, true);
    try {
      URL target = connection.getURL();
      String host = target.getHost();
      if (
        archive
          ? !(host.equals("archive.org") || host.endsWith(".archive.org"))
          : !AudioSources.trustedTrack(target.toString())
      ) throw new IOException("Unexpected audio host");
      String mime = Objects.toString(connection.getContentType(), "").toLowerCase(Locale.ROOT);
      if (
        !mime.startsWith("audio/") && !mime.startsWith("application/octet-stream")
      ) throw new IOException("The host did not return audio");
      return target.toString();
    } finally {
      connection.disconnect();
    }
  }

  static Document html(String src, String ref) throws Exception {
    HttpsURLConnection c = open(src, ref);
    try (
      InputStream in = c.getInputStream();
      ByteArrayOutputStream out = new ByteArrayOutputStream()
    ) {
      byte[] buf = new byte[32768];
      int n;
      while ((n = in.read(buf)) != -1) {
        out.write(buf, 0, n);
        if (out.size() > 5 * 1024 * 1024) throw new IOException("Catalog response too large");
      }
      return Jsoup.parse(out.toString("UTF-8"), src);
    } finally {
      c.disconnect();
    }
  }

  static JSONObject searchPage(
    boolean audio,
    String query,
    int page,
    String terms,
    boolean all
  ) throws Exception {
    return searchPage(audio, query, page, terms, all, false);
  }

  static JSONObject searchPage(
    boolean audio,
    String query,
    int page,
    String terms,
    boolean all,
    boolean author
  ) throws Exception {
    if (!audio) {
      // Broad metadata search can fill entire pages with a publisher or series
      // containing the word "library". Keep ISBN and All results unrestricted.
      String columns = author
        ? "&columns%5B%5D=a"
        : all || query.replaceAll("[ -]", "").matches("(?i)(isbn:?)?[0-9]{9,12}[0-9x]")
          ? ""
          : "&columns%5B%5D=t&columns%5B%5D=a";
      return new BookSearch(query, all, path -> fetch(path + columns, false), !all && !author).run(
        page,
        terms
      );
    }
    String clean = query.trim().replaceAll("(?i)\\s+by\\s+", " ").replaceAll("\\s+", " ");
    String q = page == 1 || terms.isEmpty() ? clean : terms;
    BookSearch scorer = new BookSearch(query, false, null);
    Map<String, BookSearch.Ranked> hits = new LinkedHashMap<>();
    int last = page;
    boolean more;
    while (true) {
      Document doc;
      try {
        doc = fetch((last == 1 ? "/" : "/page/" + last + "/") + "?s=" + enc(q), true);
      } catch (IOException e) {
        if (hits.isEmpty()) throw e;
        last--;
        more = true;
        break;
      }
      JSONArray rows = bay(doc);
      if (rows.length() == 0 && !doc.select(".post").isEmpty()) throw new IOException(
        "AudioBookBay sent an unreadable listing. Try again later."
      );
      boolean found = false;
      for (int i = 0; i < rows.length(); i++) {
        JSONObject r = rows.getJSONObject(i);
        BookSearch.Ranked ranked = scorer.rank(r);
        hits.putIfAbsent(r.getString("id"), ranked);
        found |= ranked.strong;
      }
      more = doc.selectFirst("a[href*=/page/" + (last + 1) + "/]") != null;
      if (page != 1 || !more || found || last >= 3 || rows.length() == 0) break;
      last++;
    }
    List<BookSearch.Ranked> sorted = new ArrayList<>(hits.values());
    sorted.sort((a, b) -> Integer.compare(b.score, a.score));
    JSONArray ordered = new JSONArray();
    for (BookSearch.Ranked hit : sorted) ordered.put(hit.row);
    return new JSONObject()
      .put("rows", ordered)
      .put("next", more ? last + 1 : 0)
      .put("terms", q);
  }

  static Document fetch(String path, boolean audio) throws Exception {
    String last = "";
    Set<InetAddress> timedOut = new HashSet<>();
    for (String host : audio ? BAY : LIB) {
      try {
        if (
          audio &&
          !timedOut.isEmpty() &&
          timedOut.containsAll(Arrays.asList(InetAddress.getAllByName(host)))
        ) continue;
        Document doc = html("https://" + host + path, null);
        if (audio) {
          if (
            doc.selectFirst(".postTitle h2 a[href], .no-results") != null ||
            (doc.selectFirst("#searchform") != null &&
              doc
                .text()
                .matches(
                  "(?is).*(no results|nothing found|not found|no posts|no matches|couldn't find|did not match).*"
                ))
          ) return doc;
        } else if (
          doc.selectFirst("#tablelibgen, table.c, a.nav-link.active .badge") != null ||
          doc.text().matches("(?is).*(no results|nothing found|0 files found).*")
        ) return doc;
        last = "Unrecognized search page";
      } catch (SocketTimeoutException timeout) {
        if (audio) try {
          timedOut.addAll(Arrays.asList(InetAddress.getAllByName(host)));
        } catch (UnknownHostException ignored) {}
        last = "Timed out";
      } catch (Exception e) {
        last = e.getMessage();
      }
    }
    if (audio) throw new IOException(
      "AudioBookBay is unreachable. Try Internet Archive above or retry later."
    );
    throw new IOException("Catalog unavailable. Try again later. " + last);
  }

  static JSONObject item(
    String key,
    boolean audio,
    String title,
    String author,
    String format,
    String info
  ) throws Exception {
    return new JSONObject()
      .put("id", UUID.nameUUIDFromBytes(key.getBytes(StandardCharsets.UTF_8)).toString())
      .put("key", key)
      .put("audio", audio)
      .put("title", title)
      .put("author", author)
      .put("format", format)
      .put("info", info);
  }

  // Match explicit publication-type badges only. A title about writing a
  // dissertation, a short PDF or a textbook is not evidence of a paper.
  private static final Pattern NON_BOOK = Pattern.compile(
    "(?i)^(?:(?:(?:scientific|academic|journal|research|review|magazine|newspaper|scholarly|conference|proceedings|working|discussion) )*(?:article|paper)" +
      "|article in (?:a )?journal|(?:individual |book |monograph )?chapter|chapter in (?:a )?book" +
      "|(?:(?:ph\\.?\\s?d\\.?|master(?:['’]?s)?|doctoral|bachelor(?:['’]?s)?|graduate) )?(?:thesis|dissertation))$"
  );

  // Some journal articles carry a "Book" badge. The serial PII starts with
  // S + ISSN, unlike book identifiers. A generic DOI alone is insufficient.
  private static final Pattern SERIAL_DOI = Pattern.compile(
    "(?i)\\bDOI:\\s*10\\.1016/S\\d{4}-\\d{3}[0-9X]\\(\\d{2}\\)\\d{5}-[0-9X]\\b"
  );

  private static boolean nonBook(Element cell) {
    if (SERIAL_DOI.matcher(cell.text()).find()) return true;
    for (Element tag : cell.select("a[title], .badge[title], [data-type]")) {
      if (
        NON_BOOK.matcher(tag.attr("title").strip()).matches() ||
        NON_BOOK.matcher(tag.attr("data-type").strip()).matches()
      ) return true;
    }
    return false;
  }

  private static final Pattern ISBN = Pattern.compile(
    "(?<![0-9])97[89](?:[ -]?[0-9]){10}(?![0-9])"
  );

  static String isbn(String text) {
    Matcher matches = ISBN.matcher(text);
    while (matches.find()) {
      String digits = matches.group().replaceAll("[ -]", "");
      int sum = 0;
      for (int i = 0; i < 13; i++) sum += (digits.charAt(i) - '0') * (i % 2 == 0 ? 1 : 3);
      if (sum % 10 == 0) return digits;
    }
    return null;
  }

  static JSONArray lib(Document doc) throws Exception {
    JSONArray out = new JSONArray();
    Set<String> seen = new HashSet<>();
    boolean old = doc.select("#tablelibgen tr").isEmpty();
    for (Element row : doc.select(old ? "table.c tr" : "#tablelibgen tr")) {
      Elements c = row.select("td");
      if (c.size() < 9) continue;
      Element thumb = old ? null : c.get(0).selectFirst("img");
      if (!old && c.size() >= 10 && (thumb != null || c.get(0).text().isEmpty())) c.remove(0);
      Element cell = c.get(old ? 2 : 0);
      Element a = cell.selectFirst("a[href*=edition.php]");
      if (a == null) a = cell.selectFirst("a[href*=series.php],a[href*=index.php],a[href*=book]");
      if (a == null) a = cell.selectFirst("a");
      Matcher m = MD5.matcher(row.html());
      if (a == null || !m.find()) continue;
      String key = m.group(1).toLowerCase(Locale.ROOT);
      if (!seen.add(key)) continue;
      String fmt = c
        .get(old ? 8 : 7)
        .text()
        .toLowerCase(Locale.ROOT);
      String info = String.join(
        " · ",
        c.get(old ? 6 : 4).text(),
        c.get(old ? 7 : 6).text(),
        c.get(old ? 4 : 3).text()
      ).replaceAll("(^ · | · $)", "");
      c.get(1).select("input.taghide + label").remove();
      JSONObject result = item(key, false, a.text(), c.get(1).text(), fmt, info)
        .put("canRead", BOOK.contains(fmt))
        .put("article", nonBook(cell))
        .put("language", c.get(old ? 6 : 4).text());
      String isbn = isbn(old ? c.get(5).text() : cell.text());
      if (isbn != null) result.put("isbn", isbn);
      String path = thumb == null ? "" : thumb.attr("src");
      if (path.matches("/[a-z]*covers/[0-9]+/[0-9a-fA-F]{32}(_small)?[.]jpg")) {
        result.put("cover", path);
        if (!doc.location().isEmpty()) result.put("host", new URL(doc.location()).getHost());
      }
      out.put(result);
    }
    return out;
  }

  static byte[] thumbnail(JSONObject hit) throws Exception {
    String host = hit.optString("host"),
      path = hit.optString("cover");
    if (hit.optBoolean("archive") && ArchiveAudio.valid(hit.optString("identifier"))) {
      host = "archive.org";
      path = "/services/img/" + hit.getString("identifier");
    } else if (
      !LIB.contains(host) || !path.matches("/[a-z]*covers/[0-9]+/[0-9a-fA-F]{32}(_small)?[.]jpg")
    ) throw new IOException();
    try {
      return fetchThumbnail(host, path);
    } catch (IOException failed) {
      if (!LIB.contains(host)) throw failed;
      return fetchThumbnail(LIB.get((LIB.indexOf(host) + 1) % LIB.size()), path);
    }
  }

  private static byte[] fetchThumbnail(String host, String path) throws Exception {
    HttpsURLConnection c = open("https://" + host + path, "https://" + host + "/", false, true);
    try (
      InputStream in = c.getInputStream();
      ByteArrayOutputStream out = new ByteArrayOutputStream()
    ) {
      byte[] buf = new byte[8192];
      int n;
      while ((n = in.read(buf)) != -1) {
        if (out.size() + n > 512000) throw new IOException();
        out.write(buf, 0, n);
      }
      byte[] bytes = out.toByteArray();
      if (
        bytes.length < 3 || bytes[0] != (byte) 0xff || bytes[1] != (byte) 0xd8
      ) throw new IOException();
      return bytes;
    } finally {
      c.disconnect();
    }
  }

  static JSONArray bay(Document doc) throws Exception {
    JSONArray result = new JSONArray();
    for (Element post : doc.select(".post")) {
      Element a = post.selectFirst(".postTitle h2 a[href]");
      if (a == null) continue;
      String path = new URL(a.absUrl("href")).getPath();
      if (!path.matches("/[a-zA-Z0-9_./%+-]+") || path.contains("..")) continue;
      String[] title = a.text().split("\\s+-\\s+", 2);
      String details = post.select(".postContent").text();
      Matcher fmt = Pattern.compile("(?i)Format:\\s*(\\w+)").matcher(details);
      Matcher size = Pattern.compile("(?i)File Size:\\s*([.,\\d]+\\s*[KMGT]B)").matcher(details);
      result.put(
        item(
          path,
          true,
          title[0],
          title.length > 1 ? title[1] : "",
          fmt.find() ? fmt.group(1).toLowerCase(Locale.ROOT) : "audio",
          size.find() ? size.group(1) : "AudioBookBay"
        )
      );
    }
    return result;
  }

  static String magnet(String path) throws Exception {
    for (String host : BAY) {
      try {
        Document doc = html("https://" + host + path, null);
        String hash = "";
        Set<String> trackers = new LinkedHashSet<>();
        for (Element row : doc.select("tr")) {
          Elements cells = row.children();
          if (cells.size() != 2) continue;
          String label = cells.first().text().toLowerCase(Locale.ROOT),
            val = cells.last().text().trim();
          if (label.contains("info hash") && val.matches("(?i)[0-9a-f]{40}")) hash = val;
          if (
            label.contains("tracker") &&
            val.matches("(?i)(udp|https)://[a-z0-9.-]+(:[0-9]+)?/announce/?") &&
            trackers.size() < 16
          ) trackers.add(val);
        }
        if (hash.isEmpty()) continue;
        StringBuilder uri = new StringBuilder("magnet:?xt=urn:btih:" + hash);
        for (String tr : trackers) uri.append("&tr=").append(enc(tr));
        return uri.toString();
      } catch (IOException ignored) {}
    }
    throw new IOException("No torrent metadata available for this edition.");
  }

  static HttpsURLConnection book(String hash) throws Exception {
    String reason = "";
    for (String host : LIB) {
      String base = "https://" + host,
        src = base + "/ads.php?md5=" + hash;
      try {
        Document doc = html(src, base + "/index.php");
        Element a = doc.selectFirst("a[href*=get.php?md5=]");
        if (a == null) {
          reason = "Missing file link";
          continue;
        }
        URL url = new URL(a.absUrl("href"));
        if (!LIB.contains(url.getHost())) continue;
        HttpsURLConnection c = open(url.toString(), src);
        if (!String.valueOf(c.getContentType()).contains("text/html")) return c;
        c.disconnect();
        reason = "Mirror returned a web page";
      } catch (Exception e) {
        reason = e.getMessage();
      }
    }
    throw new IOException("No working file mirror. " + reason);
  }
}
