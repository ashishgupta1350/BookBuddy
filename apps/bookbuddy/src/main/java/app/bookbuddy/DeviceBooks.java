package app.bookbuddy;

import android.content.*;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.os.storage.StorageManager;
import android.os.storage.StorageVolume;
import android.provider.DocumentsContract;
import android.provider.DocumentsContract.Document;
import android.provider.OpenableColumns;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import org.json.*;

final class DeviceBooks {

  private final Context context;
  private final ContentResolver resolver;
  private final Map<String, Uri> listed = new java.util.concurrent.ConcurrentHashMap<>();
  private final Set<String> writable = java.util.concurrent.ConcurrentHashMap.newKeySet();

  private record ScannedFile(File file, String key) {}

  private final Map<String, ScannedFile> automatic = new HashMap<>();
  private static final int LIMIT = 16000;

  DeviceBooks(Context context) {
    this.context = context;
    resolver = context.getContentResolver();
  }

  boolean permission() {
    return Build.VERSION.SDK_INT >= 30
      ? Environment.isExternalStorageManager()
      : context.checkSelfPermission(android.Manifest.permission.READ_EXTERNAL_STORAGE) ==
          PackageManager.PERMISSION_GRANTED;
  }

  boolean autoEnabled() {
    return permission() && context.getSharedPreferences("device", 0).getBoolean("auto", false);
  }

  void setAuto(boolean value) {
    context.getSharedPreferences("device", 0).edit().putBoolean("auto", value).apply();
  }

  private static String format(String name) {
    int dot = name.lastIndexOf('.');
    if (dot <= 0 || dot == name.length() - 1) return "";
    String ext = Catalog.ext(name);
    return Catalog.BOOK.contains(ext) || Catalog.AUDIO.contains(ext) ? ext : "";
  }

  private static String key(Uri uri) {
    try {
      return uri.getAuthority() + "/" + DocumentsContract.getDocumentId(uri);
    } catch (IllegalArgumentException e) {
      return uri.toString();
    }
  }

  private static String id(Uri uri) {
    return UUID.nameUUIDFromBytes(key(uri).getBytes(StandardCharsets.UTF_8)).toString();
  }

  synchronized JSONObject list() throws Exception {
    JSONArray books = new JSONArray(),
      folders = new JSONArray();
    Map<String, Uri> uris = new HashMap<>();
    Set<String> deletable = new HashSet<>();
    int scanned = 0;
    boolean partial = false;
    for (UriPermission permission : resolver.getPersistedUriPermissions()) {
      Uri root = permission.getUri();
      if (!permission.isReadPermission() || !DocumentsContract.isTreeUri(root)) continue;
      String doc = DocumentsContract.getTreeDocumentId(root);
      String rootName = doc.substring(doc.lastIndexOf('/') + 1);
      folders.put(rootName);
      ArrayDeque<String[]> queue = new ArrayDeque<>();
      Set<String> visited = new HashSet<>();
      queue.add(new String[] { doc, rootName });
      while (!queue.isEmpty() && scanned < LIMIT) {
        String[] folder = queue.removeFirst();
        if (!visited.add(folder[0])) continue;
        Uri children = DocumentsContract.buildChildDocumentsUriUsingTree(root, folder[0]);
        try (
          Cursor cursor = resolver.query(
            children,
            new String[] {
              Document.COLUMN_DOCUMENT_ID,
              Document.COLUMN_DISPLAY_NAME,
              Document.COLUMN_MIME_TYPE,
              Document.COLUMN_FLAGS,
              Document.COLUMN_SIZE,
            },
            null,
            null,
            null
          )
        ) {
          while (cursor != null && scanned < LIMIT && cursor.moveToNext()) {
            scanned++;
            String child = cursor.getString(0),
              name = cursor.getString(1);
            if (child == null || name == null) continue;
            if (Document.MIME_TYPE_DIR.equals(cursor.getString(2))) {
              queue.add(new String[] { child, folder[1] + "/" + name });
              continue;
            }
            String fmt = format(name);
            if (fmt.isEmpty()) continue;
            Uri uri = DocumentsContract.buildDocumentUriUsingTree(root, child);
            String id = id(uri);
            if (uris.containsKey(id)) continue;
            boolean canDelete =
              permission.isWritePermission() && (cursor.getInt(3) & Document.FLAG_SUPPORTS_DELETE) != 0;
            uris.put(id, uri);
            if (canDelete) deletable.add(id);
            books.put(
              new JSONObject()
                .put("id", id)
                .put("title", name.substring(0, name.lastIndexOf('.')))
                .put("format", fmt)
                .put("folder", folder[1])
                .put("bytes", cursor.getLong(4))
                .put("canDelete", canDelete)
            );
          }
        } catch (RuntimeException e) {
          partial = true;
        }
      }
      partial |= scanned >= LIMIT;
    }
    automatic.clear();
    if (autoEnabled()) partial |= scanShared(books, uris.keySet());
    listed.clear();
    listed.putAll(uris);
    writable.clear();
    writable.addAll(deletable);
    return new JSONObject()
      .put("rows", books)
      .put("folders", folders)
      .put("partial", partial)
      .put("auto", autoEnabled());
  }

  private boolean scanShared(JSONArray books, Set<String> granted) throws Exception {
    Map<String, File> roots = new LinkedHashMap<>();
    roots.put("primary", Environment.getExternalStorageDirectory());
    if (Build.VERSION.SDK_INT >= 30) {
      StorageManager manager = context.getSystemService(StorageManager.class);
      for (StorageVolume volume : manager.getStorageVolumes()) {
        if (!volume.isPrimary() && volume.getUuid() != null && volume.getDirectory() != null) roots.put(
          volume.getUuid(),
          volume.getDirectory()
        );
      }
    }
    int scanned = 0;
    for (Map.Entry<String, File> volume : roots.entrySet()) {
      File root = volume.getValue().getCanonicalFile();
      String prefix = root.getPath() + File.separator;
      ArrayDeque<File> folders = new ArrayDeque<>();
      folders.add(root);
      while (!folders.isEmpty()) {
        File dir = folders.removeFirst();
        if (
          !dir.equals(root) &&
          (!dir.getCanonicalPath().startsWith(prefix) ||
            java.nio.file.Files.isSymbolicLink(dir.toPath()))
        ) continue;
        File[] files = dir.listFiles();
        if (files == null) continue;
        for (File file : files) {
          if (++scanned > LIMIT) return true;
          String name = file.getName();
          if (name.startsWith(".") || java.nio.file.Files.isSymbolicLink(file.toPath())) continue;
          if (file.isDirectory()) {
            if (
              dir.equals(root) && (name.equalsIgnoreCase("Android") || name.equalsIgnoreCase("LOST.DIR"))
            ) continue;
            folders.addLast(file);
            continue;
          }
          String fmt = format(name);
          if (fmt.isEmpty() || !file.isFile()) continue;
          String canonical = file.getCanonicalPath();
          if (!canonical.startsWith(prefix)) continue;
          String relative = canonical.substring(prefix.length());
          String key = fileKey(volume.getKey(), relative),
            id = uuid(key);
          if (granted.contains(id) || automatic.containsKey(id)) continue;
          automatic.put(id, new ScannedFile(file, key));
          String folder = dir.equals(root)
            ? volume.getKey().equals("primary")
              ? "Internal storage"
              : volume.getKey()
            : dir.getCanonicalPath().substring(prefix.length());
          books.put(
            new JSONObject()
              .put("id", id)
              .put("title", name.substring(0, name.lastIndexOf('.')))
              .put("format", fmt)
              .put("folder", folder)
              .put("bytes", file.length())
              .put("canDelete", dir.canWrite())
          );
        }
      }
    }
    return false;
  }

  private static String fileKey(String volume, String relative) {
    return "com.android.externalstorage.documents/" + volume + ":" + relative;
  }

  private static String uuid(String key) {
    return UUID.nameUUIDFromBytes(key.getBytes(StandardCharsets.UTF_8)).toString();
  }

  synchronized JSONObject open(String id) throws Exception {
    ScannedFile item = autoEnabled() ? automatic.get(id) : null;
    if (item != null) {
      File file = item.file();
      if (!file.isFile() || !file.getCanonicalFile().equals(file)) throw new IOException(
        "File moved or removed"
      );
      return importCopy(file.getName(), item.key(), () -> new FileInputStream(file));
    }
    Uri uri = listed.get(id);
    if (uri == null) throw new IOException("Refresh the folder and try again");
    return importBook(uri);
  }

  synchronized JSONObject remove(JSONArray ids) throws Exception {
    int removed = 0,
      failed = 0;
    for (int i = 0; i < ids.length(); i++) {
      String id = ids.getString(i);
      Uri uri = listed.get(id);
      try {
        ScannedFile item = autoEnabled() ? automatic.get(id) : null;
        File file = item == null ? null : item.file();
        if (file != null && file.isFile() && file.getCanonicalFile().equals(file) && file.delete()) {
          automatic.remove(id);
          removed++;
        } else if (
          uri != null && writable.contains(id) && DocumentsContract.deleteDocument(resolver, uri)
        ) {
          listed.remove(id);
          writable.remove(id);
          removed++;
        } else failed++;
      } catch (Exception e) {
        failed++;
      }
    }
    return new JSONObject().put("removed", removed).put("failed", failed);
  }

  synchronized JSONObject importBook(Uri uri) throws Exception {
    if (uri == null || !"content".equals(uri.getScheme())) throw new IOException(
      "Open the file through Android’s file picker"
    );
    String name;
    try (
      Cursor cursor = resolver.query(
        uri,
        new String[] { OpenableColumns.DISPLAY_NAME },
        null,
        null,
        null
      )
    ) {
      if (cursor == null || !cursor.moveToFirst()) throw new IOException(
        "Cannot open the selected file"
      );
      name = cursor.getString(0);
    }
    return importCopy(name, key(uri), () -> resolver.openInputStream(uri));
  }

  private interface OpenFile {
    InputStream open() throws IOException;
  }

  private JSONObject importCopy(String name, String key, OpenFile source) throws Exception {
    String fmt = name == null ? "" : format(name);
    if (fmt.isEmpty()) throw new IOException("This file type is unsupported");
    boolean audio = Catalog.AUDIO.contains(fmt);
    JSONObject row = Catalog.item(
      key,
      audio,
      name.substring(0, name.lastIndexOf('.')),
      "On this device",
      fmt,
      "Imported"
    );
    String id = row.getString("id");
    if (Shelf.db(context).contains(id)) {
      JSONObject prior = Shelf.read(context, id);
      if (
        prior.optString("state").equals("ready") && Shelf.file(context, prior, 0).isFile()
      ) return prior;
    }
    File dir = Shelf.dir(context, id);
    if (!dir.isDirectory() && !dir.mkdirs()) throw new IOException("Cannot create the library file");
    File book = new File(dir, "book." + fmt);
    try {
      long size = 0,
        max = audio ? 4L * 1024 * 1024 * 1024 : 512L * 1024 * 1024;
      try (InputStream input = source.open(); OutputStream output = new FileOutputStream(book)) {
        if (input == null) throw new IOException("Android returned no file data");
        byte[] bytes = new byte[65536];
        int read;
        while ((read = input.read(bytes)) != -1) {
          size += read;
          if (size > max || dir.getUsableSpace() < 50_000_000L) throw new IOException(
            "File exceeds the import limit or available space"
          );
          output.write(bytes, 0, read);
        }
        if (size == 0) throw new IOException("This file is empty");
      }
      Shelf.finish(context, row, new JSONArray().put(book.getName()));
      return row;
    } catch (Exception ex) {
      try {
        Shelf.erase(dir);
      } catch (IOException ignored) {}
      throw ex;
    }
  }
}
