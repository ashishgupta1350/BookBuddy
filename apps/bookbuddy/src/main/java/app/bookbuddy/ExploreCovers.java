package app.bookbuddy;

import android.content.Context;
import android.graphics.BitmapFactory;
import java.io.*;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.Set;
import javax.net.ssl.HttpsURLConnection;

// Only bundled recommendation IDs can fetch images. No reader data or search terms leave the app.
final class ExploreCovers {

  private final Context context;
  private volatile Set<String> allowed;

  ExploreCovers(Context context) {
    this.context = context.getApplicationContext();
  }

  private Set<String> ids() throws IOException {
    if (allowed == null) {
      try (InputStream input = context.getAssets().open("jackets.txt")) {
        allowed = Set.copyOf(
          java.util.Arrays.asList(
            new String(input.readAllBytes(), StandardCharsets.UTF_8).split("\n")
          )
        );
      }
    }
    return allowed;
  }

  InputStream open(String id) throws IOException {
    if (!id.matches("[1-9][0-9]{2,8}") || !ids().contains(id)) throw new IOException(
      "Unknown cover"
    );
    File dir = new File(context.getCacheDir(), "jackets");
    File file = new File(dir, id + ".jpg");
    if (file.isFile()) {
      try {
        return new FileInputStream(file);
      } catch (FileNotFoundException ignored) {
        // Android can evict cache entries at any time.
      }
    }
    byte[] data = fetch(id);
    // A failed cache write should never prevent displaying a downloaded cover.
    try {
      Files.createDirectories(dir.toPath());
      File tmp = File.createTempFile("art", ".tmp", dir);
      try {
        Files.write(tmp.toPath(), data);
        Files.move(tmp.toPath(), file.toPath(), StandardCopyOption.ATOMIC_MOVE);
      } finally {
        tmp.delete();
      }
    } catch (IOException ignored) {}
    return new ByteArrayInputStream(data);
  }

  private static HttpsURLConnection connect(String id) throws IOException {
    URL url = new URL("https://covers.openlibrary.org/b/id/" + id + "-M.jpg?default=false");
    // Many IDs redirect twice, first to a cover archive and then to its image host.
    for (int attempt = 0; attempt < 5; attempt++) {
      String host = url.getHost();
      if (
        !url.getProtocol().equals("https") ||
        url.getUserInfo() != null ||
        (url.getPort() != -1 && url.getPort() != 443) ||
        !(
          host.equals("covers.openlibrary.org") ||
          host.equals("archive.org") ||
          host.endsWith(".archive.org")
        )
      ) throw new IOException("Invalid cover address");
      HttpsURLConnection c = (HttpsURLConnection) url.openConnection();
      c.setInstanceFollowRedirects(false);
      c.setConnectTimeout(6000);
      c.setReadTimeout(9000);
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
