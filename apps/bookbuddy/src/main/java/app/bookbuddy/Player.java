package app.bookbuddy;

import android.app.*;
import android.content.*;
import android.media.*;
import android.os.*;
import java.io.IOException;
import java.util.Map;
import java.util.concurrent.*;
import org.json.*;

public class Player extends Service {

  static volatile Player instance;
  private MediaPlayer media;
  private JSONObject book;
  private String id = "";
  private int track;
  private boolean streaming, prepared, buffering, wantPlay;
  private String error = "";
  private int generation;
  private int position;
  private JSONArray urls;
  private final ExecutorService network = Executors.newSingleThreadExecutor();
  private float speed = 1;
  private AudioFocusRequest focus;
  private final Handler handler = new Handler(Looper.getMainLooper());

  public IBinder onBind(Intent i) {
    return null;
  }

  private final Runnable checkpoint = new Runnable() {
    public void run() {
      save();
      handler.postDelayed(this, 4000);
    }
  };

  public void onCreate() {
    super.onCreate();
    instance = this;
    focus = new AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
      .setAudioAttributes(
        new AudioAttributes.Builder()
          .setUsage(AudioAttributes.USAGE_MEDIA)
          .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
          .build()
      )
      .setOnAudioFocusChangeListener(g -> {
        if (g < 0) pause();
      })
      .build();
    handler.postDelayed(checkpoint, 4000);
  }

  private void save() {
    if (media != null && prepared) try {
      position = media.getCurrentPosition();
      getSharedPreferences("progress", 0)
        .edit()
        .putInt(id + "i", track)
        .putInt(id + "p", position)
        .apply();
    } catch (IllegalStateException ignored) {}
  }

  private void close() {
    generation++;
    if (media != null) {
      save();
      media.release();
      media = null;
    }
    prepared = false;
    buffering = false;
  }

  public void onDestroy() {
    handler.removeCallbacksAndMessages(null);
    network.shutdownNow();
    close();
    instance = null;
    getSystemService(AudioManager.class).abandonAudioFocusRequest(focus);
    super.onDestroy();
  }

  private void update() {
    boolean playing = prepared && media != null && media.isPlaying();
    PendingIntent action = PendingIntent.getService(
      this,
      31,
      new Intent(this, Player.class).setAction("toggle"),
      PendingIntent.FLAG_IMMUTABLE
    );
    PendingIntent stop = PendingIntent.getService(
      this,
      32,
      new Intent(this, Player.class).setAction("stop"),
      PendingIntent.FLAG_IMMUTABLE
    );
    Notification n = Shelf.notice(this, "Listening", book.optString("title"))
      .setContentText(
        error.isEmpty()
          ? buffering
            ? "Loading audio…"
            : (streaming ? "Streaming · " : "") + "Track " + (track + 1)
          : error
      )
      .addAction(new Notification.Action.Builder(null, playing ? "Pause" : "Play", action).build())
      .addAction(new Notification.Action.Builder(null, "Stop", stop).build())
      .build();
    startForeground(22, n);
  }

  private void pause() {
    wantPlay = false;
    if (prepared && media != null && media.isPlaying()) {
      media.pause();
      save();
    }
    update();
  }

  private void play() {
    wantPlay = true;
    if (
      prepared &&
      media != null &&
      getSystemService(AudioManager.class).requestAudioFocus(focus) ==
        AudioManager.AUDIOFOCUS_REQUEST_GRANTED
    ) {
      media.start();
      if (speed != 1) media.setPlaybackParams(media.getPlaybackParams().setSpeed(speed));
    }
    update();
  }

  private void fail(Exception e) {
    android.util.Log.w("BookBuddy", "Playback failed", e);
    close();
    if (streaming) {
      wantPlay = false;
      error = "Could not stream this track. Tap play to retry.";
      update();
    } else {
      android.widget.Toast.makeText(
        this,
        "Could not play this audio file",
        android.widget.Toast.LENGTH_LONG
      ).show();
      stopSelf();
    }
  }

  private void load(int idx, int ms) throws Exception {
    close();
    track = idx;
    position = ms;
    int token = generation;
    error = "";
    buffering = true;
    update();
    if (!streaming) {
      prepare(Shelf.file(this, book, idx).getAbsolutePath());
      return;
    }
    String url = urls.getString(idx);
    network.execute(() -> {
      try {
        String address = Catalog.streamAddress(url);
        handler.post(() -> {
          if (generation != token) return;
          try {
            prepare(address);
          } catch (Exception e) {
            fail(e);
          }
        });
      } catch (Exception e) {
        handler.post(() -> {
          if (generation == token) fail(e);
        });
      }
    });
  }

  private void prepare(String address) throws Exception {
    MediaPlayer next = new MediaPlayer();
    media = next;
    next.setWakeMode(this, PowerManager.PARTIAL_WAKE_LOCK);
    next.setAudioAttributes(
      new AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_MEDIA)
        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
        .build()
    );
    if (streaming) next.setDataSource(
      this,
      android.net.Uri.parse(address),
      Map.of("android-allow-cross-domain-redirect", "0")
    );
    else next.setDataSource(address);
    next.setOnPreparedListener(p -> {
      if (media != p) return;
      prepared = true;
      buffering = false;
      int duration = p.getDuration();
      if (position > 0 && (duration <= 0 || position < duration)) p.seekTo(position);
      if (wantPlay) play();
      else update();
    });
    next.setOnInfoListener((p, what, extra) -> {
      if (media == p && prepared) {
        if (what == MediaPlayer.MEDIA_INFO_BUFFERING_START) buffering = true;
        if (what == MediaPlayer.MEDIA_INFO_BUFFERING_END) buffering = false;
      }
      return false;
    });
    next.setOnErrorListener((p, what, extra) -> {
      if (media == p) fail(new IOException("Media playback error " + what + " / " + extra));
      return true;
    });
    next.setOnCompletionListener(p -> {
      if (media != p) return;
      try {
        if (track + 1 < book.getJSONArray("files").length()) {
          load(track + 1, 0);
          return;
        }
      } catch (Exception e) {
        fail(e);
        return;
      }
      prepared = false;
      close();
      getSharedPreferences("progress", 0)
        .edit()
        .remove(id + "i")
        .remove(id + "p")
        .apply();
      stopSelf();
    });
    next.prepareAsync();
  }

  private void openStream(JSONObject row, int index, int offset) throws Exception {
    close();
    book = row;
    streaming = true;
    wantPlay = true;
    track = index;
    position = offset;
    urls = null;
    error = "";
    buffering = true;
    int token = generation;
    update();
    network.execute(() -> {
      try {
        JSONArray tracks = streamFiles(row);
        handler.post(() -> {
          if (generation != token) return;
          try {
            urls = tracks;
            JSONArray labels = new JSONArray();
            for (int n = 0; n < tracks.length(); n++) labels.put("Track " + (n + 1));
            book.put("files", labels);
            load(Math.min(index, tracks.length() - 1), offset);
          } catch (Exception e) {
            fail(e);
          }
        });
      } catch (Exception e) {
        handler.post(() -> {
          if (generation == token) fail(e);
        });
      }
    });
  }

  private static JSONArray streamFiles(JSONObject row) throws Exception {
    if (row.has("direct")) {
      JSONArray tracks = row.getJSONArray("direct");
      if (tracks.length() == 0 || tracks.length() > 1000) throw new IOException("Invalid audio tracks");
      for (int n = 0; n < tracks.length(); n++) if (
        !AudioSources.trustedTrack(tracks.getString(n))
      ) throw new IOException("Invalid audio host");
      return tracks;
    }
    String id = row.getString("identifier");
    if (!row.optBoolean("archive") || !ArchiveAudio.valid(id)) throw new IOException(
      "No streaming tracks"
    );
    JSONArray files = ArchiveAudio.select(ArchiveAudio.json("metadata/" + id)),
      tracks = new JSONArray();
    for (int n = 0; n < files.length(); n++) tracks.put(ArchiveAudio.url(id, files.getJSONObject(n)));
    if (tracks.length() == 0) throw new IOException("No streaming tracks");
    return tracks;
  }

  public int onStartCommand(Intent i, int flags, int startId) {
    if (i == null) return START_NOT_STICKY;
    try {
      String op = i.getAction(),
        next = i.getStringExtra("id"),
        payload = i.getStringExtra("stream");
      if ("stop".equals(op)) {
        stopSelf();
        return START_NOT_STICKY;
      }
      if (next != null && (!id.equals(next) || "stream".equals(op) || "local".equals(op))) {
        close();
        id = next;
        SharedPreferences progress = getSharedPreferences("progress", 0);
        int index = Math.max(0, progress.getInt(id + "i", 0)),
          offset = Math.max(0, progress.getInt(id + "p", 0));
        if (payload != null) openStream(new JSONObject(payload), index, offset);
        else {
          book = Shelf.read(this, id);
          streaming = false;
          urls = null;
          wantPlay = true;
          load(Math.min(index, book.getJSONArray("files").length() - 1), offset);
        }
      } else if (book != null) {
        if ("toggle".equals(op)) {
          if (error.length() > 0) {
            wantPlay = true;
            if (urls == null) openStream(book, track, position);
            else load(track, position);
          } else if (wantPlay) pause();
          else play();
        } else if ("seek".equals(op)) {
          int index = i.getIntExtra("track", track),
            ms = Math.max(0, i.getIntExtra("ms", 0));
          if (
            index != track &&
            book.optJSONArray("files") != null &&
            index >= 0 &&
            index < book.getJSONArray("files").length()
          ) {
            load(index, ms);
          } else if (index == track) {
            position = ms;
            if (prepared) media.seekTo(ms);
          }
        } else if ("speed".equals(op)) {
          speed = i.getFloatExtra("speed", 1);
          if (prepared && media.isPlaying()) media.setPlaybackParams(
            media.getPlaybackParams().setSpeed(speed)
          );
        }
      }
    } catch (Exception e) {
      if (book != null) fail(e);
      else stopSelf();
    }
    return START_NOT_STICKY;
  }

  static JSONObject streamRecord(String id) {
    Player p = instance;
    return p != null && p.streaming && p.id.equals(id) ? p.book : null;
  }

  static JSONObject status() throws Exception {
    Player p = instance;
    JSONObject result = new JSONObject();
    if (p == null || p.book == null) return result;
    return result
      .put("id", p.id)
      .put("track", p.track)
      .put("ms", p.prepared ? p.media.getCurrentPosition() : p.position)
      .put("duration", p.prepared ? Math.max(0, p.media.getDuration()) : 0)
      .put("speed", p.speed)
      .put("playing", p.prepared && p.media.isPlaying())
      .put("buffering", p.buffering)
      .put("wantPlay", p.wantPlay)
      .put("error", p.error)
      .put("streaming", p.streaming)
      .put("book", p.streaming || p.book.optBoolean("preview") ? p.book : JSONObject.NULL);
  }
}
