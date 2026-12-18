package app.bookbuddy;

import android.content.Context;
import android.graphics.BitmapFactory;
import java.io.*;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import javax.net.ssl.HttpsURLConnection;
import org.json.JSONObject;

// Only bundled identifiers and catalog records can generate network requests.
final class ExploreCovers {

  private final Context context;
  final CoverCache cache;
  private JSONObject manifest;

  ExploreCovers(Context context, int mb) {
    this.context = context.getApplicationContext();
    cache = new CoverCache(new File(context.getCacheDir(), "jackets"), mb);
  }

  private synchronized JSONObject edition(String id) throws Exception {
    if (manifest == null) {
      try (InputStream in = context.getAssets().open("jackets.txt")) {
        manifest = new JSONObject(new String(in.readAllBytes(), StandardCharsets.UTF_8));
      }
    }
    return manifest.getJSONObject(id);
  }

  byte[] open(String id) throws Exception {
    JSONObject item = edition(id);
    byte[] data = cache.read(id);
    if (data != null) return data;
    try {
      data = google(item.getString("isbn"));
    } catch (IOException missing) {
      data = fetch("https://covers.openlibrary.org/b/id/" + id + "-M.jpg?default=false");
    }
    return cache.save(id, data);
  }

  byte[] book(String id, JSONObject hit, DeviceBooks device) throws Exception {
    byte[] data = cache.read(id);
    if (data != null) return data;
    if (device != null) return cache.save(id, device.thumbnail(id));
    JSONObject row = Shelf.db(context).contains(id) ? Shelf.read(context, id) : hit;
    if (row == null) throw new IOException("Unavailable");
    if (row.optString("state").equals("ready")) {
      try {
        return cache.save(
          id,
          LocalCovers.thumbnail(Shelf.file(context, row, 0), row.getString("format"))
        );
      } catch (Exception unavailable) {
        // Some editions don't embed art. Use catalog metadata if available.
      }
    }
    if (row.has("isbn")) try {
      return cache.save(id, google(row.getString("isbn")));
    } catch (IOException unavailable) {}
    return cache.save(id, Catalog.thumbnail(row));
  }

  private static byte[] google(String isbn) throws IOException {
    if (!isbn.matches("97[89][0-9]{10}")) throw new IOException("Invalid ISBN");
    return fetch(
      "https://books.google.com/books/content?vid=ISBN" + isbn + "&printsec=frontcover&img=1&zoom=1"
    );
  }

  private static HttpsURLConnection connect(String address) throws IOException {
    URL url = new URL(address);
    // Many IDs redirect twice, first to a cover archive and then to its image host.
    for (int attempt = 0; attempt < 5; attempt++) {
      String host = url.getHost();
      if (
        !url.getProtocol().equals("https") ||
        url.getUserInfo() != null ||
        (url.getPort() != -1 && url.getPort() != 443) ||
        !(
          host.equals("books.google.com") ||
          host.equals("books.googleusercontent.com") ||
          host.equals("covers.openlibrary.org") ||
          host.equals("archive.org") ||
          host.endsWith(".archive.org")
        )
      ) throw new IOException("Invalid cover address");
      HttpsURLConnection c = (HttpsURLConnection) url.openConnection();
      c.setInstanceFollowRedirects(false);
      c.setConnectTimeout(2800);
      c.setReadTimeout(4000);
      c.setRequestProperty(
        "User-Agent",
        "BookBuddy (https://github.com/ashishgupta1350/BookBuddy)"
      );
      try {
        int status = c.getResponseCode();
        if (status == 200) return c;
        String next = c.getHeaderField("Location");
        if (status < 300 || status >= 400 || next == null) throw new IOException(
          "Cover HTTP " + status
        );
        url = new URL(url, next);
      } catch (IOException e) {
        c.disconnect();
        throw e;
      }
      c.disconnect();
    }
    throw new IOException("Cover redirect limit");
  }

  private static byte[] fetch(String id) throws IOException {
    HttpsURLConnection c = connect(id);
    try {
      try (InputStream input = c.getInputStream()) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buffer = new byte[8192];
        int n;
        while ((n = input.read(buffer)) != -1) {
          if (out.size() + n > 512000) throw new IOException("Oversized cover");
          out.write(buffer, 0, n);
        }
        byte[] data = out.toByteArray();
        BitmapFactory.Options bounds = new BitmapFactory.Options();
        bounds.inJustDecodeBounds = true;
        BitmapFactory.decodeByteArray(data, 0, data.length, bounds);
        if (
          !"image/jpeg".equals(bounds.outMimeType) ||
          bounds.outWidth < 32 ||
          bounds.outHeight < 32 ||
          bounds.outWidth > 1200 ||
          bounds.outHeight > 1600
        ) throw new IOException("Invalid cover");
        return data;
      }
    } finally {
      c.disconnect();
    }
  }
}
