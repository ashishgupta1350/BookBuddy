package app.bookbuddy;

import android.util.LruCache;
import java.io.*;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.*;

// Keep v0.1.10 JPEGs. Only bundled numeric IDs and validated catalog UUIDs enter here.
final class CoverCache {

  private final File dir;
  private final LruCache<String, byte[]> memory = new LruCache<>(6 * 1024 * 1024) {
    protected int sizeOf(String key, byte[] value) {
      return value.length;
    }
  };
  private long bytes = -1,
    limit;

  CoverCache(File dir, int mb) {
    this.dir = dir;
    limit = mb * 1024L * 1024;
  }

  synchronized void budget(int mb) {
    limit = mb * 1024L * 1024;
    trim();
  }

  private void trim() {
    File[] files = dir.listFiles((d, n) -> n.endsWith(".jpg"));
    bytes = 0;
    if (files == null) return;
    for (File f : files) bytes += f.length();
    if (bytes <= limit) return;
    Arrays.sort(files, Comparator.comparingLong(File::lastModified));
    for (File f : files) {
      if (bytes <= (limit * 9) / 10) break;
      long size = f.length();
      if (f.delete()) bytes -= size;
    }
  }

  synchronized void remove(String id) {
    if (!id.matches("[a-f0-9-]{36}")) return;
    memory.remove(id);
    File file = new File(dir, id + ".jpg");
    long size = file.length();
    if (file.delete() && bytes >= 0) bytes -= size;
  }

  synchronized byte[] read(String id) {
    byte[] data = memory.get(id);
    if (data != null) return data;
    File f = new File(dir, id + ".jpg");
    if (f.length() > 0 && f.length() <= 512000) try {
      data = Files.readAllBytes(f.toPath());
      memory.put(id, data);
      long now = System.currentTimeMillis();
      if (now - f.lastModified() > 60000) f.setLastModified(now);
      return data;
    } catch (IOException ignored) {}
    return null;
  }

  synchronized byte[] save(String id, byte[] data) {
    memory.put(id, data);
    File file = new File(dir, id + ".jpg");
    try {
      Files.createDirectories(dir.toPath());
      File tmp = File.createTempFile("art", ".tmp", dir);
      try {
        Files.write(tmp.toPath(), data);
        long prior = file.length();
        Files.move(tmp.toPath(), file.toPath(), StandardCopyOption.ATOMIC_MOVE);
        if (bytes >= 0) bytes += data.length - prior;
        if (bytes < 0 || bytes > limit) trim();
      } finally {
        tmp.delete();
      }
    } catch (IOException ignored) {}
    return data;
  }
}
