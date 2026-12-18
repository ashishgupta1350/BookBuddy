package app.bookbuddy;

import android.app.*;
import android.content.*;
import android.os.*;
import java.io.*;
import java.security.MessageDigest;
import java.util.*;
import java.util.concurrent.*;
import javax.net.ssl.HttpsURLConnection;
import org.json.*;
import org.libtorrent4j.*;
import org.libtorrent4j.swig.torrent_flags_t;

public class Transfer extends Service {

  static volatile String active = "";
  private volatile boolean paused;
  private volatile HttpsURLConnection stream;
  private final ExecutorService worker = Executors.newSingleThreadExecutor();
  private long updated;

  public IBinder onBind(Intent i) {
    return null;
  }

  public void onDestroy() {
    paused = true;
    worker.shutdown();
    super.onDestroy();
  }

  public void onTimeout(int startId, int type) {
    paused = true;
    stopSelf();
  }

  static void start(Context c, JSONObject row) throws Exception {
    if (!active.isEmpty()) throw new IOException(
      "A download is running. Pause it before starting another."
    );
    active = row.getString("id");
    try {
      row.put("state", "working").put("detail", "Connecting…").put("date", System.currentTimeMillis());
      Shelf.put(c, row);
      c.startForegroundService(new Intent(c, Transfer.class).putExtra("id", active));
    } catch (Exception e) {
      active = "";
      throw e;
    }
  }

  static void pause(Context c) {
    if (!active.isEmpty()) c.startService(new Intent(c, Transfer.class).setAction("pause"));
  }

  public int onStartCommand(Intent i, int flags, int startId) {
    if ("pause".equals(i.getAction())) {
      paused = true;
      HttpsURLConnection c = stream;
      if (c != null) new Thread(c::disconnect).start();
      return START_NOT_STICKY;
    }
    paused = false;
    startForeground(11, Shelf.notice(this, "Downloads", "Starting download").build());
    worker.execute(() -> runJob(i.getStringExtra("id")));
    return START_NOT_STICKY;
  }

  private void check() throws InterruptedIOException {
    if (paused) throw new InterruptedIOException("Paused");
  }

  private void progress(JSONObject row, String detail, int pct) throws Exception {
    check();
    long now = SystemClock.elapsedRealtime();
    if (now - updated < 700) return;
    updated = now;
    row.put("detail", detail).put("pct", pct);
    Shelf.put(this, row);
    PendingIntent stop = PendingIntent.getService(
      this,
      12,
      new Intent(this, Transfer.class).setAction("pause"),
      PendingIntent.FLAG_IMMUTABLE
    );
    getSystemService(NotificationManager.class).notify(
      11,
      Shelf.notice(this, "Downloads", row.getString("title"))
        .setContentText(detail)
        .setProgress(100, Math.max(0, pct), pct < 0)
        .addAction(new Notification.Action.Builder(null, "Pause", stop).build())
        .build()
    );
  }

  private void runJob(String id) {
    JSONObject row = null;
    PowerManager.WakeLock wake = getSystemService(PowerManager.class).newWakeLock(
      PowerManager.PARTIAL_WAKE_LOCK,
      "BookBuddy:Transfer"
    );
    try {
      wake.acquire(2 * 60 * 60 * 1000L);
      row = Shelf.read(this, id);
      File dir = Shelf.dir(this, id);
      dir.mkdirs();
      JSONArray files = row.has("direct")
        ? direct(row, dir)
        : row.optBoolean("archive")
          ? archive(row, dir)
          : row.getBoolean("audio")
            ? torrent(row, dir)
            : ebook(row, dir);
      check();
      Shelf.finish(this, row, files);
    } catch (Exception | LinkageError e) {
      android.util.Log.e("BookBuddy", "Transfer failed", e);
      if (row != null) try {
        row
          .put("state", paused ? "paused" : "error")
          .put("detail", paused ? "Paused" : Objects.toString(e.getMessage(), "Transfer interrupted"));
        Shelf.put(this, row);
      } catch (Exception ignored) {}
    } finally {
      if (wake.isHeld()) wake.release();
      stream = null;
      new Handler(Looper.getMainLooper()).post(() -> {
        stopForeground(STOP_FOREGROUND_REMOVE);
        stopSelf();
        active = "";
      });
    }
  }

  JSONArray ebook(JSONObject row, File dir) throws Exception {
    String hash = row.getString("key");
    File dest = new File(dir, "book." + row.getString("format"));
    progress(row, "Finding a file mirror…", -1);
    HttpsURLConnection c = Catalog.book(hash);
    stream = c;
    long total = c.getContentLengthLong(),
      done = 0;
    MessageDigest md = MessageDigest.getInstance("MD5");
    try (InputStream in = c.getInputStream(); OutputStream out = new FileOutputStream(dest)) {
      byte[] buf = new byte[65536];
      int n;
      while ((n = in.read(buf)) != -1) {
        check();
        done += n;
        if (done > 512L * 1024 * 1024) throw new IOException("File exceeds the 512 MB ebook limit");
        out.write(buf, 0, n);
        md.update(buf, 0, n);
        progress(
          row,
          String.format(Locale.US, "%.1f MB downloaded", done / 1048576d),
          total > 0 ? (int) ((done * 100) / total) : -1
        );
      }
    } finally {
      c.disconnect();
    }
    String digest = String.format(Locale.US, "%032x", new java.math.BigInteger(1, md.digest()));
    if (!digest.equalsIgnoreCase(hash)) {
      dest.delete();
      throw new IOException("File did not match the catalog checksum. Try another edition.");
    }
    return new JSONArray().put(dest.getName());
  }

  JSONArray direct(JSONObject row, File dir) throws Exception {
    JSONArray tracks = row.getJSONArray("direct");
    if (tracks.length() == 0 || tracks.length() > 1000) throw new IOException("Invalid audio tracks");
    JSONArray saved = new JSONArray();
    byte[] buffer = new byte[65536];
    for (int i = 0; i < tracks.length(); i++) {
      check();
      String url = tracks.getString(i);
      if (!AudioSources.trustedTrack(url)) throw new IOException("Audio host changed");
      String name = String.format(Locale.ROOT, "%03d.mp3", i + 1);
      File destination = new File(dir, name);
      saved.put(name);
      if (destination.isFile() && destination.length() > 0) continue;
      HttpsURLConnection connection = Catalog.open(url, null);
      stream = connection;
      File partial = new File(dir, "track.part");
      long expected = connection.getContentLengthLong(),
        written = 0;
      try {
        String mime = Objects.toString(connection.getContentType(), "").toLowerCase(Locale.ROOT);
        if (
          !mime.startsWith("audio/") && !mime.startsWith("application/octet-stream")
        ) throw new IOException("The host did not return audio");
        if (expected > dir.getUsableSpace() - 50_000_000L) throw new IOException(
          "Not enough free space"
        );
        try (
          InputStream input = connection.getInputStream();
          OutputStream output = new FileOutputStream(partial)
        ) {
          int n;
          while ((n = input.read(buffer)) != -1) {
            check();
            written += n;
            if (written > 1_073_741_824L || dir.getUsableSpace() < 50_000_000L) throw new IOException(
              "Audio track exceeds available space or the 1 GB limit"
            );
            output.write(buffer, 0, n);
            double part = expected > 0 ? Math.min(1, written / (double) expected) : 0;
            progress(
              row,
              "Downloading track " + (i + 1) + " of " + tracks.length(),
              (int) ((100 * (i + part)) / tracks.length())
            );
          }
        }
      } finally {
        stream = null;
        connection.disconnect();
      }
      if (written == 0 || (expected >= 0 && expected != written)) throw new IOException(
        "Incomplete audio track. Retry this download."
      );
      if (!partial.renameTo(destination)) throw new IOException("Cannot save audio track");
    }
    return saved;
  }

  JSONArray archive(JSONObject row, File dir) throws Exception {
    String id = row.getString("identifier");
    if (!ArchiveAudio.valid(id) || !row.getString("key").equals("ia:" + id)) throw new IOException(
      "Invalid archive item"
    );
    progress(row, "Checking audio files…", -1);
    JSONArray tracks = ArchiveAudio.select(ArchiveAudio.json("metadata/" + id));
    long total = 0,
      done = 0,
      needed = 0;
    for (int i = 0; i < tracks.length(); i++) {
      JSONObject track = tracks.getJSONObject(i);
      long size = track.getLong("size");
      total = Math.addExact(total, size);
      if (!new File(dir, trackName(i, track)).isFile()) needed = Math.addExact(needed, size);
    }
    if (
      total == 0 || total != row.getLong("bytes") || tracks.length() != row.getInt("trackCount")
    ) throw new IOException("Archive files changed. Remove this download and search again.");
    if (needed > dir.getUsableSpace() - 50_000_000L) throw new IOException("Not enough free space");
    JSONArray names = new JSONArray();
    byte[] buf = new byte[65536];
    for (int i = 0; i < tracks.length(); i++) {
      check();
      JSONObject track = tracks.getJSONObject(i);
      String name = trackName(i, track);
      File dest = new File(dir, name);
      names.put(name);
      long size = track.getLong("size");
      if (dest.isFile() && dest.length() == size) {
        done += size;
        continue;
      }
      File temp = new File(dir, "track.part");
      HttpsURLConnection c = Catalog.open(ArchiveAudio.url(id, track), null);
      stream = c;
      MessageDigest digest = MessageDigest.getInstance("MD5");
      long received = 0;
      try (InputStream in = c.getInputStream(); OutputStream out = new FileOutputStream(temp)) {
        int n;
        while ((n = in.read(buf)) != -1) {
          check();
          received += n;
          if (received > size) throw new IOException("Unexpected file size");
          out.write(buf, 0, n);
          digest.update(buf, 0, n);
          progress(
            row,
            "Internet Archive · Track " + (i + 1) + " of " + tracks.length(),
            (int) (((done + received) * 100d) / total)
          );
        }
      } finally {
        stream = null;
        c.disconnect();
      }
      String md5 = String.format(Locale.US, "%032x", new java.math.BigInteger(1, digest.digest()));
      if (received != size || !md5.equalsIgnoreCase(track.getString("md5"))) {
        temp.delete();
        throw new IOException("Incomplete audio file. Retry this download.");
      }
      if (!temp.renameTo(dest)) throw new IOException("Cannot save audio track");
      done += size;
    }
    return names;
  }

  private String trackName(int index, JSONObject track) throws Exception {
    return (
      String.format(Locale.US, "%03d", index + 1) +
      "-" +
      track.getString("md5") +
      "." +
      Catalog.ext(track.getString("name"))
    );
  }

  JSONArray torrent(JSONObject row, File dir) throws Exception {
    progress(row, "Looking up audio files…", -1);
    String uri = Catalog.magnet(row.getString("key"));
    check();
    return receive(row, dir, uri, new SessionManager());
  }

  JSONArray receive(JSONObject row, File dir, String uri, SessionManager session) throws Exception {
    Sha1Hash hash = Sha1Hash.parseHex(uri.split("btih:")[1].substring(0, 40));
    List<String> songs = new ArrayList<>();
    long change = SystemClock.elapsedRealtime(),
      done = -1;
    try {
      session.start();
      session.download(uri, dir, new torrent_flags_t());
      boolean selected = false;
      while (true) {
        check();
        Thread.sleep(800);
        if (SystemClock.elapsedRealtime() - change > 300000) throw new IOException(
          "No progress for 5 minutes. Retry when peers are available."
        );
        TorrentHandle h = session.find(hash);
        if (h == null || !h.isValid()) continue;
        TorrentStatus s = h.status(true);
        if (s.errorCode().isError()) throw new IOException(s.errorCode().getMessage());
        if (!s.hasMetadata()) {
          progress(row, "Finding peers · " + s.numPeers() + " connected", -1);
          continue;
        }
        if (!selected) {
          FileStorage fs = h.torrentFile().files();
          if (fs.numFiles() > 5000) throw new IOException("Too many files");
          Priority[] priorities = new Priority[fs.numFiles()];
          long size = 0;
          for (int i = 0; i < priorities.length; i++) {
            String name = fs.filePath(i);
            Shelf.child(dir, name);
            boolean ok = Catalog.AUDIO.contains(Catalog.ext(name)) && fs.fileSize(i) > 0;
            priorities[i] = ok ? Priority.DEFAULT : Priority.IGNORE;
            if (ok) {
              songs.add(name);
              size += fs.fileSize(i);
            }
          }
          if (songs.isEmpty()) throw new IOException(
            "No supported audio tracks. Choose an uncompressed MP3 or M4B edition."
          );
          if (size > dir.getUsableSpace() + s.totalDone() - 50_000_000L) throw new IOException(
            "Not enough free space"
          );
          h.prioritizeFiles(priorities);
          selected = true;
          continue;
        }
        if (s.totalWantedDone() != done) {
          change = SystemClock.elapsedRealtime();
          done = s.totalWantedDone();
        }
        progress(
          row,
          s.numPeers() + " peers · " + s.downloadRate() / 1024 + " KB/s",
          (int) (s.progress() * 100)
        );
        if ((s.isFinished() || s.isSeeding()) && s.totalWanted() > 0) {
          h.pause();
          break;
        }
      }
    } finally {
      session.stop();
    }
    songs.sort((x, y) -> natural(x).compareToIgnoreCase(natural(y)));
    for (String path : songs)
      if (!Shelf.child(dir, path).isFile()) throw new IOException("Missing track after download");
    return new JSONArray(songs);
  }

  private static String natural(String name) {
    java.util.regex.Matcher m = java.util.regex.Pattern.compile("\\d+").matcher(name);
    StringBuffer b = new StringBuffer();
    while (m.find()) m.appendReplacement(b, String.format(Locale.US, "%15s", m.group()));
    return m.appendTail(b).toString();
  }
}
