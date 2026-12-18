package app.bookbuddy;

import android.util.AtomicFile;
import java.io.*;
import java.nio.charset.StandardCharsets;
import org.json.*;

final class FolderIndex {

  interface Read {
    JSONArray children() throws Exception;
  }

  private final AtomicFile file;
  private JSONObject tree = new JSONObject();
  private JSONObject snapshot;
  private JSONObject next;
  private int refreshed;
  private boolean loaded;

  FolderIndex(File directory) {
    file = new AtomicFile(new File(directory, "device-index.json"));
  }

  JSONObject snapshot() {
    if (!loaded) {
      loaded = true;
      try {
        JSONObject saved = new JSONObject(new String(file.readFully(), StandardCharsets.UTF_8));
        tree = saved.getJSONObject("tree");
        snapshot = saved.optJSONObject("snapshot");
      } catch (Exception ignored) {}
    }
    return snapshot;
  }

  void begin() {
    snapshot();
    next = new JSONObject();
    refreshed = 0;
  }

  JSONArray children(String path, long stamp, boolean force, Read read) throws Exception {
    JSONObject prev = tree.optJSONObject(path);
    long now = System.currentTimeMillis();
    if (
      !force &&
      prev != null &&
      prev.optLong("modified") == stamp &&
      (stamp > 0 || now - prev.optLong("read") < 300_000L)
    ) {
      next.put(path, prev);
      return prev.getJSONArray("children");
    }
    JSONArray children = read.children();
    if (children == null) throw new IOException("Folder is unavailable");
    next.put(path, new JSONObject().put("modified", stamp).put("read", now).put("children", children));
    refreshed++;
    return children;
  }

  int refreshed() {
    return refreshed;
  }

  void save(JSONObject bookList) throws Exception {
    if (
      snapshot != null &&
      snapshot.toString().equals(bookList.toString()) &&
      refreshed == 0 &&
      tree.length() == next.length()
    ) return;
    snapshot = bookList;
    tree = next;
    FileOutputStream stream = null;
    try {
      stream = file.startWrite();
      stream.write(
        new JSONObject()
          .put("tree", tree)
          .put("snapshot", snapshot)
          .toString()
          .getBytes(StandardCharsets.UTF_8)
      );
      file.finishWrite(stream);
    } catch (Exception e) {
      if (stream != null) file.failWrite(stream);
    }
  }
}
