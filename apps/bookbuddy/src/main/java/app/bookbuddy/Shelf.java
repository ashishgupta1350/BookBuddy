package app.bookbuddy;

import android.app.*;
import android.content.*;
import android.graphics.*;
import android.graphics.pdf.PdfRenderer;
import android.media.MediaMetadataRetriever;
import android.os.*;
import java.io.*;
import java.util.*;
import java.util.zip.*;
import org.json.*;

final class Shelf {

  private static final Map<String, JSONObject> PREVIEWS = new java.util.concurrent.ConcurrentHashMap<>();

  static JSONObject preview(String id) {
    return PREVIEWS.get(id);
  }

  static File previewDir(Context c, String id) throws IOException {
    if (!id.matches("[a-f0-9-]{36}")) throw new IOException("Invalid ID");
    return new File(new File(c.getCacheDir(), "local-previews"), id);
  }

  static void closePreview(Context c, String id) throws IOException {
    PREVIEWS.remove(id);
    erase(previewDir(c, id));
  }

  static SharedPreferences db(Context c) {
    return c.getSharedPreferences("shelf", 0);
  }

  static JSONObject read(Context c, String id) throws Exception {
    String s = db(c).getString(id, null);
    if (s == null) {
      JSONObject preview = PREVIEWS.get(id);
      if (preview != null) return preview;
      throw new IOException("Book is no longer available");
    }
    return new JSONObject(s);
  }

  static JSONArray list(Context c) throws Exception {
    JSONArray a = new JSONArray();
    for (Object v : db(c).getAll().values()) {
      JSONObject row = new JSONObject(v.toString());
      if (row.optString("state").equals("working") && !Transfer.active.equals(row.optString("id"))) row
        .put("state", "paused")
        .put("detail", "Interrupted · tap to resume");
      a.put(row);
    }
    return a;
  }

  static void put(Context c, JSONObject o) throws Exception {
    db(c).edit().putString(o.getString("id"), o.toString()).apply();
  }

  static File dir(Context c, String id) throws IOException {
    if (!id.matches("[a-f0-9-]{36}")) throw new IOException("Invalid ID");
    return new File(c.getFilesDir(), id);
  }

  static File child(File dir, String path) throws IOException {
    File f = new File(dir, path).getCanonicalFile();
    if (!f.getPath().startsWith(dir.getCanonicalPath() + File.separator)) throw new IOException(
      "Invalid file path"
    );
    return f;
  }

  static File file(Context c, JSONObject row, int idx) throws Exception {
    String id = row.getString("id");
    return child(
      row.optBoolean("preview") ? previewDir(c, id) : dir(c, id),
      row.getJSONArray("files").getString(idx)
    );
  }

  static void erase(File root) throws IOException {
    if (!root.exists()) return;
    if (root.isDirectory() && !java.nio.file.Files.isSymbolicLink(root.toPath())) {
      File[] children = root.listFiles();
      if (children != null) for (File f : children) erase(f);
    }
    if (!root.delete()) throw new IOException("Could not remove this item");
  }

  static PdfRenderer pdf(File f) throws Exception {
    return new PdfRenderer(ParcelFileDescriptor.open(f, ParcelFileDescriptor.MODE_READ_ONLY));
  }

  static byte[] page(File f, int num) throws Exception {
    try (PdfRenderer pdf = pdf(f); PdfRenderer.Page page = pdf.openPage(num)) {
      double k = Math.min(1600.0 / page.getWidth(), 2300.0 / page.getHeight());
      Bitmap bitmap = Bitmap.createBitmap(
        Math.max(1, (int) (k * page.getWidth())),
        Math.max(1, (int) (k * page.getHeight())),
        Bitmap.Config.ARGB_8888
      );
      bitmap.eraseColor(Color.WHITE);
      page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY);
      ByteArrayOutputStream out = new ByteArrayOutputStream();
      bitmap.compress(Bitmap.CompressFormat.JPEG, 91, out);
      bitmap.recycle();
      return out.toByteArray();
    }
  }

  static void finish(Context c, JSONObject row, JSONArray files) throws Exception {
    row.put("files", files);
    if (row.getBoolean("audio")) {
      JSONArray times = new JSONArray();
      for (int i = 0; i < files.length(); i++) {
        MediaMetadataRetriever m = new MediaMetadataRetriever();
        try {
          m.setDataSource(file(c, row, i).getPath());
          String d = m.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION);
          times.put(d == null ? 0 : Long.parseLong(d) / 1000.0);
        } catch (Exception e) {
          times.put(0);
        } finally {
          m.release();
        }
      }
      row.put("times", times);
    } else {
      File f = file(c, row, 0);
      String format = row.getString("format");
      if (format.equals("pdf")) {
        try (PdfRenderer renderer = pdf(f)) {
          row.put("pages", renderer.getPageCount());
        }
      } else if (format.equals("epub") || format.equals("cbz")) {
        try (ZipFile zip = new ZipFile(f)) {
          if (
            format.equals("epub") && zip.getEntry("META-INF/container.xml") == null
          ) throw new IOException("Invalid EPUB");
          long bytes = 0;
          Enumeration<? extends ZipEntry> entries = zip.entries();
          while (entries.hasMoreElements()) {
            long n = entries.nextElement().getSize();
            if (n < 0 || n > 200_000_000L || (bytes += n) > 1_500_000_000L) throw new IOException(
              "Archive too large to open"
            );
          }
        }
      }
    }
    row
      .put("state", "ready")
      .put("pct", 100)
      .put("detail", "Saved offline")
      .put("date", System.currentTimeMillis());
    if (row.optBoolean("preview")) PREVIEWS.put(row.getString("id"), row);
    else put(c, row);
  }

  static Notification.Builder notice(Context c, String channel, String title) {
    NotificationManager nm = c.getSystemService(NotificationManager.class);
    nm.createNotificationChannel(
      new NotificationChannel(channel, channel, NotificationManager.IMPORTANCE_LOW)
    );
    PendingIntent pi = PendingIntent.getActivity(
      c,
      0,
      new Intent(c, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
      PendingIntent.FLAG_IMMUTABLE
    );
    return new Notification.Builder(c, channel)
      .setContentTitle(title)
      .setSmallIcon(R.drawable.status)
      .setOngoing(true)
      .setOnlyAlertOnce(true)
      .setContentIntent(pi);
  }
}
