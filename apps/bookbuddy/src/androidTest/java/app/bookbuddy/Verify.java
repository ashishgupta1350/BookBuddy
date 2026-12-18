package app.bookbuddy;

import android.app.*;
import android.content.*;
import android.graphics.pdf.PdfDocument;
import android.os.*;
import java.io.*;
import java.nio.*;
import java.nio.file.Files;
import java.security.MessageDigest;
import java.util.*;
import org.json.*;
import org.libtorrent4j.*;

public class Verify extends Instrumentation {

  static class TestTransfer extends Transfer {

    TestTransfer(Context ctx) {
      attachBaseContext(ctx);
    }
  }

  static class Local extends SessionManager {

    int peer;
    long last;

    @Override
    public void start() {
      SettingsPack opts = new SettingsPack();
      opts.listenInterfaces("127.0.0.1:0");
      opts.setEnableLsd(false);
      opts.setEnableDht(false);
      opts.setDhtBootstrapNodes("");
      super.start(new SessionParams(opts));
    }

    @Override
    public TorrentHandle find(Sha1Hash hash) {
      TorrentHandle h = super.find(hash);
      if (h != null && h.isValid() && peer > 0 && SystemClock.elapsedRealtime() - last > 3000) {
        last = SystemClock.elapsedRealtime();
        h.swig().connect_peer(new TcpEndpoint("127.0.0.1", peer).swig());
      }
      return h;
    }
  }

  private String audioTitles;
  private String catalog;
  private boolean deviceCheck;

  @Override
  public void onCreate(Bundle b) {
    super.onCreate(b);
    audioTitles = b == null ? null : b.getString("audioTitles");
    catalog = b == null ? "all" : b.getString("catalog", "all");
    deviceCheck = b != null && "true".equals(b.getString("deviceCheck"));
    start();
  }

  private void verifyDevice(Bundle result) throws Exception {
    Context context = getTargetContext();
    DeviceBooks device = new DeviceBooks(context);
    if (!device.permission()) throw new IOException("Test emulator needs storage permission");
    device.setAuto(true);
    File folder = new File(
      Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOCUMENTS),
      "BookBuddy-index-" + UUID.randomUUID()
    );
    if (!folder.mkdirs()) throw new IOException("Cannot create test folder");
    File sample = new File(folder, "Sample Book.pdf");
    JSONObject preview = null,
      saved = null;
    try {
      device.list(false);
      int unchanged = device.list(false).getInt("foldersRead");
      if (unchanged != 0) throw new IOException("Unchanged folders reread: " + unchanged);
      PdfDocument pdf = new PdfDocument();
      PdfDocument.Page page = pdf.startPage(new PdfDocument.PageInfo.Builder(300, 400, 1).create());
      pdf.finishPage(page);
      try (FileOutputStream out = new FileOutputStream(sample)) {
        pdf.writeTo(out);
      } finally {
        pdf.close();
      }
      int changed = device.list(false).getInt("foldersRead");
      if (changed != 1) throw new IOException("Expected one changed folder but read " + changed);
      DeviceBooks restored = new DeviceBooks(context);
      JSONArray rows = restored.cached().getJSONArray("rows");
      String id = null;
      for (int i = 0; i < rows.length(); i++) {
        JSONObject row = rows.getJSONObject(i);
        if (row.getString("folder").endsWith(folder.getName())) id = row.getString("id");
      }
      if (id == null) throw new IOException("New file missing from saved index");
      int before = Shelf.list(context).length();
      preview = restored.open(id);
      if (
        !preview.optBoolean("preview") || Shelf.list(context).length() != before
      ) throw new IOException("Preview added a library item");
      saved = restored.savePreview(preview.getString("id"));
      if (Shelf.list(context).length() != before + 1) throw new IOException(
        "Explicit import missing from Library"
      );
      if (!sample.delete()) throw new IOException("Cannot remove test file");
      JSONArray after = restored.list(false).getJSONArray("rows");
      for (int i = 0; i < after.length(); i++) {
        if (after.getJSONObject(i).getString("id").equals(id)) throw new IOException(
          "Deleted file remains in index"
        );
      }
      result.putString(
        "device",
        "PASS · unchanged folders reused, one changed folder read, index restored, preview stayed out of Library, explicit import saved"
      );
    } finally {
      if (preview != null) Shelf.closePreview(context, preview.getString("id"));
      if (saved != null) {
        Shelf.erase(Shelf.dir(context, saved.getString("id")));
        Shelf.db(context).edit().remove(saved.getString("id")).apply();
      }
      sample.delete();
      folder.delete();
    }
  }

  @Override
  public void onStart() {
    Bundle result = new Bundle();
    if (deviceCheck) {
      try {
        verifyDevice(result);
        finish(Activity.RESULT_OK, result);
      } catch (Exception e) {
        result.putString("device", e.toString());
        finish(Activity.RESULT_CANCELED, result);
      }
      return;
    }
    if (audioTitles != null) {
      for (String title : audioTitles.split(",")) {
        try {
          JSONObject batch = switch (catalog) {
            case "archive" -> ArchiveAudio.search(title, 1, "");
            case "bay" -> Catalog.searchPage(true, title, 1, "", false);
            default -> {
              try (
                InputStream human = getTargetContext().getAssets().open("gutenberg.tsv");
                InputStream generated = getTargetContext().getAssets().open("open-audio.tsv")
              ) {
                yield AudioSearch.run(
                  title,
                  new String(human.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8),
                  new String(generated.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8)
                );
              }
            }
          };
          JSONArray rows = batch.getJSONArray("rows");
          ArrayList<String> names = new ArrayList<>();
          for (int i = 0; i < rows.length(); i++) {
            JSONObject r = rows.getJSONObject(i);
            names.add(
              r.optString("title") +
                " / " +
                r.optString("author") +
                " / " +
                r.optString("format") +
                " / " +
                r.optString("info") +
                " / " +
                r.optString("key")
            );
          }
          String value = names.isEmpty() ? "NO MATCH" : String.join(" | ", names);
          if (batch.has("unavailable")) value += " UNAVAILABLE " + batch.getJSONArray("unavailable");
          result.putString(title, value);
        } catch (Exception e) {
          result.putString(title, "ERROR " + e.getMessage());
        }
        android.util.Log.i("BBSearch", title + " " + result.getString(title));
      }
      finish(Activity.RESULT_OK, result);
      return;
    }
    try {
      Context ctx = getTargetContext();
      JSONObject pdf = Catalog.item("qa_pdf", false, "Print test", "Offline sample", "pdf", "Imported");
      File folder = Shelf.dir(ctx, pdf.getString("id"));
      folder.mkdirs();
      PdfDocument doc = new PdfDocument();
      try (FileOutputStream dst = new FileOutputStream(new File(folder, "demo.pdf"))) {
        for (int i = 1; i < 3; i++) {
          PdfDocument.Page pg = doc.startPage(new PdfDocument.PageInfo.Builder(300, 420, i).create());
          pg.getCanvas().drawText("BookBuddy • Page " + i, 24, 60, new android.graphics.Paint());
          doc.finishPage(pg);
        }
        doc.writeTo(dst);
        doc.close();
      }
      Shelf.finish(ctx, pdf, new JSONArray().put("demo.pdf"));
      if (Shelf.page(Shelf.file(ctx, pdf, 0), 1).length < 500) throw new IOException("Empty PDF render");
      result.putString("pdf", "PASS");
      JSONObject row = Catalog.item("qa_wav", true, "Ocean signal", "Loopback test", "wav", "Imported");
      File dir = Shelf.dir(ctx, row.getString("id"));
      Shelf.erase(dir);
      dir.mkdirs();
      File src = new File(ctx.getCacheDir(), "seed");
      src.mkdirs();
      int data = 16_000 * 42;
      ByteBuffer wav = ByteBuffer.allocate(44 + data).order(ByteOrder.LITTLE_ENDIAN);
      wav
        .put("RIFF".getBytes())
        .putInt(data + 36)
        .put("WAVEfmt ".getBytes())
        .putInt(16)
        .putShort((short) 1)
        .putShort((short) 1)
        .putInt(8000)
        .putInt(16000)
        .putShort((short) 2)
        .putShort((short) 16)
        .put("data".getBytes())
        .putInt(data);
      for (int i = 0; i < data / 2; i++) wav.putShort((short) (500 * Math.sin(i * 0.13)));
      byte[] bytes = wav.array();
      Files.write(new File(src, "demo.wav").toPath(), bytes);
      ByteArrayOutputStream torrent = new ByteArrayOutputStream();
      int pieces = (bytes.length + 16383) / 16384;
      torrent.write(
        (
          "d4:infod6:lengthi" +
          bytes.length +
          "e4:name8:demo.wav12:piece lengthi16384e6:pieces" +
          pieces * 20 +
          ":"
        ).getBytes()
      );
      MessageDigest md = MessageDigest.getInstance("SHA-1");
      for (int i = 0; i < bytes.length; i += 16384) {
        md.update(bytes, i, Math.min(16384, bytes.length - i));
        torrent.write(md.digest());
      }
      torrent.write("ee".getBytes());
      TorrentInfo ti = new TorrentInfo(torrent.toByteArray());
      Local seeder = new Local(),
        client = new Local();
      seeder.start();
      try {
        seeder.download(ti, src);
        Thread.sleep(2200);
        client.peer = seeder.swig().listen_port();
        android.util.Log.i(
          "BBTest",
          "Seed port " + client.peer + " " + seeder.find(ti.infoHash()).status().state()
        );
        if (client.peer <= 0) throw new IOException("Seed not listening");
        JSONArray tracks = new TestTransfer(ctx).receive(
          row,
          dir,
          "magnet:?xt=urn:btih:" + ti.infoHash().toHex(),
          client
        );
        if (
          !Arrays.equals(bytes, Files.readAllBytes(new File(dir, "demo.wav").toPath()))
        ) throw new IOException("Audio mismatch");
        Shelf.finish(ctx, row, tracks);
        result.putString(
          "torrent",
          "PASS " + bytes.length + " bytes, " + row.getJSONArray("times") + " seconds"
        );
      } finally {
        seeder.stop();
      }
      JSONArray audio = Catalog.searchPage(true, "Pride and Prejudice", 1, "", false).getJSONArray(
        "rows"
      );
      if (
        !Catalog.magnet(audio.getJSONObject(0).getString("key")).startsWith("magnet:?xt=urn:btih:")
      ) throw new IOException("Metadata missing");
      result.putString(
        "bay",
        "PASS " + audio.length() + " results + magnet resolution (no public connection)"
      );
      finish(Activity.RESULT_OK, result);
    } catch (Throwable e) {
      android.util.Log.e("BBTest", "Failed", e);
      result.putString("failure", e.toString());
      finish(Activity.RESULT_CANCELED, result);
    }
  }
}
