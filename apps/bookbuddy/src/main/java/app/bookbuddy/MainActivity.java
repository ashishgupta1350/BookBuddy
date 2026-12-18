package app.bookbuddy;

import android.app.Activity;
import android.content.*;
import android.database.Cursor;
import android.net.Uri;
import android.os.*;
import android.provider.OpenableColumns;
import android.view.*;
import android.webkit.*;
import androidx.webkit.*;
import java.io.*;
import java.util.*;
import java.util.concurrent.*;
import org.json.*;

public class MainActivity extends Activity {

  static final String ORIGIN = "https://bookbuddy.invalid";
  private WebView view;
  private android.widget.FrameLayout root;
  private SharedPreferences settings;
  private DeviceBooks deviceBooks;
  private Uri pendingBook;
  private boolean pageReady;
  private final ExecutorService pool = Executors.newFixedThreadPool(3);
  private final Map<String, JSONObject> hits = new ConcurrentHashMap<>();
  private ExploreCovers jackets;

  public void onCreate(Bundle state) {
    super.onCreate(state);
    deviceBooks = new DeviceBooks(this);
    pendingBook = getIntent().getData();
    view = new WebView(this);
    root = new android.widget.FrameLayout(this);
    root.addView(view);
    setContentView(root);
    settings = getSharedPreferences("settings", MODE_PRIVATE);
    applyTheme(settings.getBoolean("dark", false));
    root.setOnApplyWindowInsetsListener((v, w) -> {
      v.setPadding(
        w.getSystemWindowInsetLeft(),
        w.getSystemWindowInsetTop(),
        w.getSystemWindowInsetRight(),
        w.getSystemWindowInsetBottom()
      );
      return w.consumeSystemWindowInsets();
    });
    if (Build.VERSION.SDK_INT >= 33) getOnBackInvokedDispatcher().registerOnBackInvokedCallback(
      0,
      this::onBackPressed
    );
    WebSettings s = view.getSettings();
    s.setJavaScriptEnabled(true);
    s.setDomStorageEnabled(true);
    s.setAllowFileAccess(false);
    s.setAllowContentAccess(false);
    s.setBlockNetworkLoads(true);
    jackets = new ExploreCovers(this,settings.getInt("coverBudget",100));
    view.setWebChromeClient(
      new WebChromeClient() {
        public boolean onConsoleMessage(ConsoleMessage m) {
          if (m.messageLevel() == ConsoleMessage.MessageLevel.ERROR) android.util.Log.e(
            "BookBuddy",
            m.lineNumber() + " " + m.message()
          );
          return true;
        }
      }
    );
    view.setWebViewClient(
      new WebViewClient() {
        public void onPageFinished(WebView w, String url) {
          pageReady = true;
          if (pendingBook != null) {
            Uri next = pendingBook;
            pendingBook = null;
            openUri(next, false);
          }
        }

        public boolean shouldOverrideUrlLoading(WebView w, WebResourceRequest r) {
          return r.isForMainFrame() || !"blob".equals(r.getUrl().getScheme());
        }

        public WebResourceResponse shouldInterceptRequest(WebView w, WebResourceRequest r) {
          Uri u = r.getUrl();
          String p = u.getPath();
          if (
            r
              .getUrl()
              .toString()
              .startsWith(ORIGIN + "/")
          ) try {
            if (p.equals("/vectors.bin") || p.equals("/subjects.bin")) {
              return new WebResourceResponse(
                "application/octet-stream", null, getAssets().open(p.substring(1))
              );
            }
            if (p.matches("/[a-z]+\\.(js|html|css|woff2|txt)")) {
              String mime = switch (Catalog.ext(p)) {
                case "html" -> "text/html";
                case "js" -> "text/javascript";
                case "css" -> "text/css";
                case "woff2" -> "font/woff2";
                default -> "text/plain";
              };
              return new WebResourceResponse(mime, "UTF-8", getAssets().open(p.substring(1)));
            }
            if (p.matches("/preview/[0-9]{3,9}")) {
              return new WebResourceResponse("image/webp",null,getAssets().open("previews/"+p.substring(9)+".webp"));
            }
            if (p.matches("/jacket/[0-9]{3,9}")) {
              return new WebResourceResponse("image/jpeg",null,new ByteArrayInputStream(jackets.open(p.substring(8))));
            }
            if (p.matches("/(cover|local)/[a-f0-9-]{36}")) {
              String id=p.substring(7);
              byte[] bytes=jackets.book(id,hits.get(id),p.startsWith("/local/")?deviceBooks:null);
              return new WebResourceResponse("image/jpeg",null,new ByteArrayInputStream(bytes));
            }
            if (p.matches("/book/[a-f0-9-]{36}(/\\d+)?")) {
              String[] parts = p.split("/");
              JSONObject row = Shelf.read(MainActivity.this, parts[2]);
              if (
                !"ready".equals(row.optString("state")) || row.optBoolean("audio")
              ) throw new IOException();
              File f = Shelf.file(MainActivity.this, row, 0);
              if (parts.length == 4) return new WebResourceResponse(
                "image/jpeg",
                null,
                new ByteArrayInputStream(Shelf.page(f, Integer.parseInt(parts[3])))
              );
              return new WebResourceResponse("application/octet-stream", null, new FileInputStream(f));
            }
          } catch (Exception e) {
            if (!p.matches("/(cover|local|jacket)/.*")) android.util.Log.w("BookBuddy", "Read failed", e);
          }
          return new WebResourceResponse(
            "text/plain",
            "utf-8",
            404,
            "Missing",
            Map.of(),
            new ByteArrayInputStream(new byte[0])
          );
        }
      }
    );
    WebViewCompat.addWebMessageListener(
      view,
      "androidBridge",
      Set.of(ORIGIN),
      (w, m, origin, main, reply) -> {
        if (!main) return;
        try {
          JSONObject request = new JSONObject(m.getData());
          String op = request.getString("op");
          Runnable task = () -> {
            JSONObject result = new JSONObject();
            try {
              result.put("token", request.getInt("token"));
              result.put("data", handle(request));
            } catch (Exception | LinkageError e) {
              try {
                result.put("error", Objects.toString(e.getMessage(), "Something went wrong"));
              } catch (Exception ignored) {}
            }
            runOnUiThread(() -> {
              if (!isDestroyed()) reply.postMessage(result.toString());
            });
          };
          if (
            Set.of(
              "search",
              "delete",
              "coverBudget",
              "deviceList",
              "deviceCached",
              "deviceOpen",
              "deviceDelete",
              "savePreview",
              "closePreview"
            ).contains(op)
          ) pool.execute(task);
          else task.run();
        } catch (JSONException ignored) {}
      }
    );
    view.loadUrl(ORIGIN + "/index.html");
  }

  private void applyTheme(boolean dark) {
    int color = dark ? 0xff101c1a : 0xfffaf9f4;
    root.setBackgroundColor(color);
    view.setBackgroundColor(color);
    Window window = getWindow();
    window.setStatusBarColor(color);
    window.setNavigationBarColor(color);
    if (Build.VERSION.SDK_INT >= 30 && window.getInsetsController() != null) {
      int mask = WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS |
        WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS;
      window.getInsetsController().setSystemBarsAppearance(dark ? 0 : mask, mask);
    } else {
      View decor = window.getDecorView();
      int mask = View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR | View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR;
      int flags = decor.getSystemUiVisibility();
      decor.setSystemUiVisibility(dark ? flags & ~mask : flags | mask);
    }
  }

  private void notifications() {
    if (
      Build.VERSION.SDK_INT >= 33 && checkSelfPermission("android.permission.POST_NOTIFICATIONS") != 0
    ) requestPermissions(new String[] { "android.permission.POST_NOTIFICATIONS" }, 3);
  }

  private Object handle(JSONObject r) throws Exception {
    String id = r.optString("id");
    switch (r.getString("op")) {
      case "settings":
        return new JSONObject()
          .put("preferences", new JSONObject(settings.getAll()))
          .put("prefetch",!getSystemService(android.net.ConnectivityManager.class).isActiveNetworkMetered())
          .put("journal", new JSONObject(getSharedPreferences("journal", 0).getAll()));
      case "reading":
        if (!id.matches("goalMinutes|read:\\d{4}-\\d{2}-\\d{2}"))
          throw new IOException("Invalid reading date");
        getSharedPreferences("journal", 0).edit().putString(id, r.getString("value")).apply();
        break;
      case "coverBudget":
        int mb=r.getInt("mb");
        if (!Set.of(25,50,100,200).contains(mb)) throw new IOException("Unknown cache size");
        jackets.cache.budget(mb);
        settings.edit().putInt("coverBudget",mb).apply();
        break;
      case "preference":
        if (!Set.of("dark", "semantic", "audiobooks", "history", "suggestions", "tracking", "celebrate", "personalize").contains(id))
          throw new IOException("Unknown setting");
        boolean enabled = r.getBoolean("enabled");
        settings.edit().putBoolean(id, enabled).apply();
        if (id.equals("dark")) applyTheme(enabled);
        break;
      case "search":
        JSONObject batch = r.getBoolean("audio")
          ? AudioSearch.run(r.getString("query"), asset("gutenberg.tsv"), asset("open-audio.tsv"))
          : Catalog.searchPage(
              r.getBoolean("audio"),
              r.getString("query"),
              r.optInt("page", 1),
              r.optString("terms", ""),
              r.optBoolean("all", false),
              r.optBoolean("author", false)
            );
        JSONArray a = batch.getJSONArray("rows");
        if (hits.size() > 1200) hits.clear();
        for (int i = 0; i < a.length(); i++) {
          JSONObject hit = a.getJSONObject(i);
          hits.put(hit.getString("id"), hit);
        }
        return batch;
      case "list":
        return Shelf.list(this);
      case "download":
        JSONObject book = Shelf.db(this).contains(id) ? Shelf.read(this, id) : hits.get(id);
        if (book == null) book = Player.streamRecord(id);
        if (book == null) throw new IOException("Please search again");
        if (book.optString("state").equals("ready")) throw new IOException("Already saved");
        if (!book.optBoolean("audio") && !book.optBoolean("canRead")) throw new IOException(
          "Choose EPUB or PDF"
        );
        Transfer.start(this, new JSONObject(book.toString()));
        notifications();
        break;
      case "pause":
        Transfer.pause(this);
        break;
      case "delete":
        if (
          id.equals(Transfer.active) || id.equals(Player.status().optString("id"))
        ) throw new IOException("Stop playback or pause the transfer first");
        Shelf.erase(Shelf.dir(this, id));
        jackets.cache.remove(id);
        Shelf.db(this).edit().remove(id).apply();
        getSharedPreferences("progress", 0)
          .edit()
          .remove(id + "i")
          .remove(id + "p")
          .apply();
        break;
      case "deviceList":
        return deviceBooks.list(r.optBoolean("manual"));
      case "deviceCached":
        return deviceBooks.cached();
      case "savePreview":
        return deviceBooks.savePreview(id);
      case "closePreview":
        JSONObject preview = Shelf.preview(id);
        if (preview != null && !preview.optBoolean("audio")) Shelf.closePreview(this, id);
        break;
      case "deviceOpen":
        return deviceBooks.open(id);
      case "deviceDelete":
        JSONArray ids=r.getJSONArray("ids");
        JSONObject deleted=deviceBooks.remove(ids);
        for(int i=0;i<ids.length();i++) jackets.cache.remove(ids.getString(i));
        return deleted;
      case "deviceAuto":
        if (!r.getBoolean("enabled")) {
          deviceBooks.setAuto(false);
          return false;
        }
        if (deviceBooks.permission()) {
          deviceBooks.setAuto(true);
          return true;
        }
        if (Build.VERSION.SDK_INT >= 30) {
          Intent i = new Intent(
            android.provider.Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
            Uri.parse("package:" + getPackageName())
          );
          try {
            startActivityForResult(i, 9);
          } catch (ActivityNotFoundException e) {
            startActivityForResult(
              new Intent(android.provider.Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION),
              9
            );
          }
        } else requestPermissions(
          new String[] {
            android.Manifest.permission.READ_EXTERNAL_STORAGE,
            android.Manifest.permission.WRITE_EXTERNAL_STORAGE,
          },
          9
        );
        return JSONObject.NULL;
      case "chooseFolder":
        startActivityForResult(
          new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE).addFlags(
            Intent.FLAG_GRANT_READ_URI_PERMISSION |
              Intent.FLAG_GRANT_WRITE_URI_PERMISSION |
              Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION
          ),
          8
        );
        break;
      case "pick":
        Intent pick = new Intent(Intent.ACTION_OPEN_DOCUMENT)
          .addCategory(Intent.CATEGORY_OPENABLE)
          .setType("*/*");
        startActivityForResult(pick, 7);
        break;
      case "audio":
        String action = r.getString("action");
        if ("stop".equals(action)) {
          stopService(new Intent(this, Player.class));
          break;
        }
        if (id.isEmpty()) throw new IOException("Choose an audiobook");
        Intent i = new Intent(this, Player.class).setAction(action).putExtra("id", id);
        if ("stream".equals(action)) {
          JSONObject row = hits.get(id);
          if (row == null) row = Player.streamRecord(id);
          if (
            row == null || !row.optBoolean("audio") || (!row.optBoolean("archive") && !row.has("direct"))
          ) throw new IOException("This edition has no direct stream");
          String data = row.toString();
          if (data.length() > 200000) throw new IOException("This edition is too large to stream");
          i.putExtra("stream", data);
        } else if (Player.streamRecord(id) == null) {
          JSONObject row = Shelf.read(this, id);
          if (!row.optBoolean("audio") || !row.optString("state").equals("ready")) throw new IOException(
            "Missing audio"
          );
        }
        if (r.has("track")) i.putExtra("track", r.getInt("track")).putExtra("ms", r.getInt("ms"));
        if (r.has("speed")) i.putExtra("speed", (float) r.getDouble("speed"));
        startForegroundService(i);
        break;
      case "status":
        return Player.status();
      case "exit":
        moveTaskToBack(true);
        break;
    }
    return true;
  }

  private String asset(String name) throws IOException {
    try (InputStream in = getAssets().open(name)) {
      return new String(in.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8);
    }
  }

  private void script(String js) {
    runOnUiThread(() -> {
      if (!isDestroyed()) view.evaluateJavascript(js, null);
    });
  }

  private void openUri(Uri uri, boolean save) {
    pool.execute(() -> {
      try {
        script(
          "window." + (save ? "imported" : "opened") + "(" + deviceBooks.importBook(uri, !save) + ")"
        );
      } catch (Exception e) {
        script(
          "window.importFailed(" +
            JSONObject.quote(Objects.toString(e.getMessage(), "Cannot import this file")) +
            ")"
        );
      }
    });
  }

  @Override
  public void onNewIntent(Intent intent) {
    super.onNewIntent(intent);
    setIntent(intent);
    if (intent.getData() == null) return;
    if (pageReady) openUri(intent.getData(), false);
    else pendingBook = intent.getData();
  }

  @Override
  public void onActivityResult(int code, int result, Intent data) {
    super.onActivityResult(code, result, data);
    if (code == 9) {
      applyAutomaticScan();
      return;
    }
    if (result != RESULT_OK || data == null || data.getData() == null) return;
    if (code == 7) {
      openUri(data.getData(), true);
      return;
    }
    if (code == 8) try {
      int access =
        data.getFlags() &
        (Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION);
      getContentResolver().takePersistableUriPermission(data.getData(), access);
      script("window.folderChanged()");
    } catch (Exception e) {
      script("window.importFailed('Android could not grant access to that folder')");
    }
  }

  private void applyAutomaticScan() {
    boolean allowed = deviceBooks.permission();
    deviceBooks.setAuto(allowed);
    script("window.autoChanged(" + allowed + ")");
  }

  @Override
  public void onRequestPermissionsResult(int code, String[] permissions, int[] results) {
    super.onRequestPermissionsResult(code, permissions, results);
    if (code == 9) applyAutomaticScan();
  }

  public void onBackPressed() {
    view.evaluateJavascript("window.back ? window.back() : null", null);
  }

  public void onDestroy() {
    pool.shutdownNow();
    view.destroy();
    super.onDestroy();
  }
}
