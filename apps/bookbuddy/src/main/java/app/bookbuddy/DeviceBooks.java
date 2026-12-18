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
  private final FolderIndex index;
  private final Map<String, Uri> listed = new java.util.concurrent.ConcurrentHashMap<>();
  private final Set<String> writable = java.util.concurrent.ConcurrentHashMap.newKeySet();

  private record ScannedFile(File file, String key) {}

  private final Map<String, ScannedFile> automatic = new HashMap<>();
  private static final int LIMIT = 16000;

  DeviceBooks(Context context) {
    this.context = context;
    resolver = context.getContentResolver();
    index = new FolderIndex(context.getFilesDir());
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

  synchronized JSONObject cached() throws Exception {
    JSONObject saved = index.snapshot();
    if (saved == null) return new JSONObject()
      .put("rows", new JSONArray())
      .put("folders", new JSONArray())
      .put("auto", autoEnabled());
    return restore(saved);
  }

  private JSONObject restore(JSONObject saved) throws Exception {
    JSONArray rows = new JSONArray(),
      entries = saved.getJSONArray("rows");
    boolean auto = autoEnabled();
    listed.clear();
    writable.clear();
    automatic.clear();
    for (int i = 0; i < entries.length(); i++) {
      JSONObject entry = entries.getJSONObject(i);
      String id = entry.getString("id");
      if (entry.has("uri")) {
        listed.put(id, Uri.parse(entry.getString("uri")));
        if (entry.optBoolean("canDelete")) writable.add(id);
      } else if (auto) {
        automatic.put(
          id,
          new ScannedFile(new File(entry.getString("path")), entry.getString("key"))
        );
      } else continue;
      JSONObject row = new JSONObject(entry.toString());
      row.remove("uri");
      row.remove("path");
      row.remove("key");
      rows.put(row);
    }
    return new JSONObject()
      .put("rows", rows)
      .put("folders", saved.getJSONArray("folders"))
      .put("partial", saved.optBoolean("partial"))
      .put("auto", auto);
  }

  synchronized JSONObject list(boolean manual) throws Exception {
    index.begin();
    JSONArray books = new JSONArray(),
      folders = new JSONArray();
    Set<String> ids = new HashSet<>();
    int scanned = 0;
    boolean partial = false;
    for (UriPermission permission : resolver.getPersistedUriPermissions()) {
      Uri root = permission.getUri();
      if (!permission.isReadPermission() || !DocumentsContract.isTreeUri(root)) continue;
      String document = DocumentsContract.getTreeDocumentId(root);
      String rootName = document.substring(document.lastIndexOf('/') + 1);
      folders.put(rootName);
      ArrayDeque<String[]> queue = new ArrayDeque<>();
      Set<String> visited = new HashSet<>();
      queue.add(new String[] { document, rootName });
      while (!queue.isEmpty() && scanned < LIMIT) {
        String[] folder = queue.removeFirst();
        if (!visited.add(folder[0])) continue;
        Uri directory = DocumentsContract.buildDocumentUriUsingTree(root, folder[0]);
        Uri children = DocumentsContract.buildChildDocumentsUriUsingTree(root, folder[0]);
        try {
          JSONArray contents = index.children(
            children.toString(),
            modified(directory),
            manual,
            () -> readDocuments(children)
          );
          for (int i = 0; i < contents.length() && scanned < LIMIT; i++, scanned++) {
            JSONObject entry = contents.getJSONObject(i);
            String child = entry.getString("id"),
              name = entry.getString("name");
            if (entry.optBoolean("directory")) {
              queue.add(new String[] { child, folder[1] + "/" + name });
              continue;
            }
            Uri uri = DocumentsContract.buildDocumentUriUsingTree(root, child);
            String id = id(uri);
            if (!ids.add(id)) continue;
            books.put(
              row(
                id,
                name,
                folder[1],
                permission.isWritePermission() && entry.optBoolean("deletable")
              ).put("uri", uri.toString())
            );
          }
        } catch (Exception e) {
          partial = true;
        }
      }
      partial |= scanned >= LIMIT;
    }
    if (autoEnabled()) partial |= scanShared(books, ids);
    JSONObject saved = new JSONObject()
      .put("rows", books)
      .put("folders", folders)
      .put("partial", partial);
    index.save(saved);
    return restore(saved).put("foldersRead", index.refreshed());
  }

  private long modified(Uri folder) {
    try (
      Cursor cursor = resolver.query(
        folder,
        new String[] { Document.COLUMN_LAST_MODIFIED },
        null,
        null,
        null
      )
    ) {
      return cursor != null && cursor.moveToFirst() ? cursor.getLong(0) : 0;
    } catch (RuntimeException e) {
      return 0;
    }
  }

  private JSONArray readDocuments(Uri uri) throws Exception {
    JSONArray items = new JSONArray();
    try (
      Cursor cursor = resolver.query(
        uri,
        new String[] {
          Document.COLUMN_DOCUMENT_ID,
          Document.COLUMN_DISPLAY_NAME,
          Document.COLUMN_MIME_TYPE,
          Document.COLUMN_FLAGS,
        },
        null,
        null,
        null
      )
    ) {
      if (cursor == null) return null;
      int scanned = 0;
      while (scanned++ < LIMIT && cursor.moveToNext()) {
        String id = cursor.getString(0),
          name = cursor.getString(1);
        boolean directory = Document.MIME_TYPE_DIR.equals(cursor.getString(2));
        if (id == null || name == null || (!directory && format(name).isEmpty())) continue;
        items.put(
          new JSONObject()
            .put("id", id)
            .put("name", name)
            .put("directory", directory)
            .put("deletable", (cursor.getInt(3) & Document.FLAG_SUPPORTS_DELETE) != 0)
        );
      }
    }
    return items;
  }

  private boolean scanShared(JSONArray books, Set<String> ids) throws Exception {
    Map<String, File> roots = new LinkedHashMap<>();
    roots.put("primary", Environment.getExternalStorageDirectory());
    if (Build.VERSION.SDK_INT >= 30) {
      StorageManager manager = context.getSystemService(StorageManager.class);
      for (StorageVolume volume : manager.getStorageVolumes()) {
        if (
          !volume.isPrimary() && volume.getUuid() != null && volume.getDirectory() != null
        ) roots.put(volume.getUuid(), volume.getDirectory());
      }
    }
    int scanned = 0;
    boolean partial = false;
    for (Map.Entry<String, File> volume : roots.entrySet()) {
      File root = volume.getValue().getCanonicalFile();
      String prefix = root.getPath() + File.separator;
      ArrayDeque<File> folders = new ArrayDeque<>();
      folders.add(root);
      while (!folders.isEmpty()) {
        File dir = folders.removeFirst();
        if (!dir.equals(root) && !dir.getCanonicalFile().equals(dir)) continue;
        long stamp = dir.lastModified();
        if (stamp == 0) continue;
        JSONArray entries;
        try {
          entries = index.children(dir.getPath(), stamp, false, () -> readShared(dir, root));
        } catch (IOException unavailable) {
          partial = true;
          continue;
        }
        String folder = dir.equals(root)
          ? "Internal storage"
          : dir.getPath().substring(prefix.length());
        boolean deletable = dir.canWrite();
        for (int i = 0; i < entries.length(); i++) {
          if (++scanned > LIMIT) return true;
          JSONObject entry = entries.getJSONObject(i);
          String name = entry.getString("name");
          File file = new File(dir, name);
          if (entry.getBoolean("directory")) {
            folders.addLast(file);
            continue;
          }
          String key = fileKey(volume.getKey(), file.getPath().substring(prefix.length())),
            id = uuid(key);
          if (ids.add(id)) books.put(
            row(id, name, folder, deletable).put("path", file.getPath()).put("key", key)
          );
        }
      }
    }
    return partial;
  }

  private JSONArray readShared(File dir, File root) throws Exception {
    File[] files = dir.listFiles();
    if (files == null) return null;
    JSONArray entries = new JSONArray();
    for (File file : files) {
      String name = file.getName();
      if (name.startsWith(".") || java.nio.file.Files.isSymbolicLink(file.toPath())) continue;
      boolean directory = file.isDirectory();
      if (
        directory &&
        dir.equals(root) &&
        (name.equalsIgnoreCase("Android") || name.equalsIgnoreCase("LOST.DIR"))
      ) continue;
      if (!directory && (format(name).isEmpty() || !file.isFile())) continue;
      entries.put(new JSONObject().put("name", name).put("directory", directory));
    }
    return entries;
  }

  private static JSONObject row(
    String id,
    String name,
    String folder,
    boolean deletable
  ) throws Exception {
    return new JSONObject()
      .put("id", id)
      .put("title", name.substring(0, name.lastIndexOf('.')))
      .put("format", format(name))
      .put("folder", folder)
      .put("canDelete", deletable);
  }

  private static String fileKey(String volume, String relative) {
    return "com.android.externalstorage.documents/" + volume + ":" + relative;
  }

  private static String uuid(String key) {
    return UUID.nameUUIDFromBytes(key.getBytes(StandardCharsets.UTF_8)).toString();
  }

  byte[] thumbnail(String id) throws Exception {
    ScannedFile item;
    synchronized (this) {
      item = autoEnabled() ? automatic.get(id) : null;
    }
    if (item == null) throw new IOException("No local file");
    File file = item.file();
    if (!file.isFile() || !file.getCanonicalFile().equals(file)) throw new IOException(
      "Unavailable"
    );
    return LocalCovers.thumbnail(file, format(file.getName()));
  }

  synchronized JSONObject open(String id) throws Exception {
    ScannedFile item = autoEnabled() ? automatic.get(id) : null;
    if (item != null) {
      File file = item.file();
      if (!file.isFile() || !file.getCanonicalFile().equals(file)) throw new IOException(
        "File moved or removed"
      );
      return importCopy(file.getName(), item.key(), () -> new FileInputStream(file), true);
    }
    Uri uri = listed.get(id);
    if (uri == null) throw new IOException("Refresh the folder and try again");
    return importBook(uri, true);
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
        if (
          file != null && file.isFile() && file.getCanonicalFile().equals(file) && file.delete()
        ) {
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

  synchronized JSONObject importBook(Uri uri, boolean preview) throws Exception {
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
    return importCopy(name, key(uri), () -> resolver.openInputStream(uri), preview);
  }

  private interface OpenFile {
    InputStream open() throws IOException;
  }

  synchronized JSONObject savePreview(String id) throws Exception {
    JSONObject preview = Shelf.preview(id);
    if (preview == null) throw new IOException("Reopen the file before importing");
    File file = Shelf.file(context, preview, 0);
    return importCopy(
      preview.getString("title") + "." + preview.getString("format"),
      preview.getString("originalKey"),
      () -> new FileInputStream(file),
      false
    );
  }

  private JSONObject importCopy(
    String name,
    String key,
    OpenFile source,
    boolean preview
  ) throws Exception {
    String fmt = name == null ? "" : format(name);
    if (fmt.isEmpty()) throw new IOException("This file type is unsupported");
    boolean audio = Catalog.AUDIO.contains(fmt);
    if (
      audio && !context.getSharedPreferences("settings", 0).getBoolean("audiobooks", true)
    ) throw new IOException("Turn on Audiobooks in Settings to open audio files");
    JSONObject row = Catalog.item(
      preview ? "preview:" + key : key,
      audio,
      name.substring(0, name.lastIndexOf('.')),
      "On this device",
      fmt,
      "Imported"
    );
    String id = row.getString("id");
    if (preview) {
      row.put("preview", true).put("originalKey", key);
      JSONObject old = Shelf.preview(id);
      if (old != null && Shelf.file(context, old, 0).isFile()) return old;
    }
    if (!preview && Shelf.db(context).contains(id)) {
      JSONObject prior = Shelf.read(context, id);
      if (
        prior.optString("state").equals("ready") && Shelf.file(context, prior, 0).isFile()
      ) return prior;
    }
    File dir = preview ? Shelf.previewDir(context, id) : Shelf.dir(context, id);
    if (!dir.isDirectory() && !dir.mkdirs()) throw new IOException(
      "Cannot create the library file"
    );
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
