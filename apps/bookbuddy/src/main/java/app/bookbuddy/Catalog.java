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
      c.setConnectTimeout(9000);
      c.setReadTimeout(20000);
      c.setInstanceFollowRedirects(false);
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

  static Document html(String src, String ref) throws Exception {
    HttpsURLConnection c = open(src, ref);
    try (InputStream in = c.getInputStream(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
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

  static JSONArray search(boolean audio, String query, int page) throws Exception {
    String q = enc(query.trim());
    String last = "";
    for (String host : audio ? BAY : LIB) {
      String base = "https://" + host;
      try {
        String url = audio
          ? base + (page == 1 ? "/" : "/page/" + page + "/") + "?s=" + q
          : base + "/index.php?req=" + q + "&res=100&page=" + page;
        Document doc = html(url, null);
        JSONArray rows = audio ? bay(doc) : lib(doc);
        if (
          rows.length() > 0 ||
          doc.selectFirst(audio ? ".post, #content, .no-results" : "#tablelibgen, table.c") != null ||
          doc.text().matches("(?is).*(no results|nothing found|not found|0 files found|no posts).*")
        ) return rows;
        last = "Unrecognized search page";
      } catch (Exception e) {
        last = e.getMessage();
      }
    }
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

  static JSONArray lib(Document doc) throws Exception {
    JSONArray out = new JSONArray();
    Set<String> seen = new HashSet<>();
    boolean old = doc.select("#tablelibgen tr").isEmpty();
    for (Element row : doc.select(old ? "table.c tr" : "#tablelibgen tr")) {
      Elements c = row.select("td");
      if (c.size() < 9) continue;
      Element a = c
        .get(old ? 2 : 0)
        .selectFirst("a[href*=series.php],a[href*=edition.php],a[href*=index.php],a[href*=book]");
      if (a == null) a = c.get(old ? 2 : 0).selectFirst("a");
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
      out.put(item(key, false, a.text(), c.get(1).text(), fmt, info).put("canRead", BOOK.contains(fmt)));
    }
    return out;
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
