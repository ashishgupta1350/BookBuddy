package app.bookbuddy;

import android.app.*;
import android.content.*;
import android.media.*;
import android.os.*;
import org.json.*;

public class Player extends Service {

  static volatile Player instance;
  private MediaPlayer media;
  private JSONObject book;
  private String id = "";
  private int track;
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
    if (media != null) try {
      getSharedPreferences("progress", 0)
        .edit()
        .putInt(id + "i", track)
        .putInt(id + "p", media.getCurrentPosition())
        .apply();
    } catch (IllegalStateException ignored) {}
  }

  private void close() {
    if (media != null) {
      save();
      media.release();
      media = null;
    }
  }

  public void onDestroy() {
    handler.removeCallbacksAndMessages(null);
    close();
    instance = null;
    getSystemService(AudioManager.class).abandonAudioFocusRequest(focus);
    super.onDestroy();
  }

  private void update() {
    boolean playing = media != null && media.isPlaying();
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
      .setContentText("Track " + (track + 1))
      .addAction(new Notification.Action.Builder(null, playing ? "Pause" : "Play", action).build())
      .addAction(new Notification.Action.Builder(null, "Stop", stop).build())
      .build();
    startForeground(22, n);
  }

  private void pause() {
    if (media != null) {
      media.pause();
      save();
      update();
    }
  }

  private void play() {
    if (
      getSystemService(AudioManager.class).requestAudioFocus(focus) ==
      AudioManager.AUDIOFOCUS_REQUEST_GRANTED
    ) {
      media.start();
      media.setPlaybackParams(media.getPlaybackParams().setSpeed(speed));
      update();
    }
  }

  private void load(int idx, int ms) throws Exception {
    close();
    track = idx;
    media = new MediaPlayer();
    media.setWakeMode(this, PowerManager.PARTIAL_WAKE_LOCK);
    media.setDataSource(Shelf.file(this, book, idx).getAbsolutePath());
    media.prepare();
    media.setOnCompletionListener(p -> {
      if (track + 1 < book.optJSONArray("files").length()) {
        try {
          load(track + 1, 0);
        } catch (Exception e) {
          stopSelf();
        }
      } else {
        media = null;
        p.release();
        getSharedPreferences("progress", 0)
          .edit()
          .remove(id + "i")
          .remove(id + "p")
          .apply();
        stopSelf();
      }
    });
    if (ms > 0) media.seekTo(ms);
    play();
  }

  public int onStartCommand(Intent i, int flags, int startId) {
    try {
      String op = i.getAction();
      if ("stop".equals(op)) {
        stopSelf();
        return START_NOT_STICKY;
      }
      String next = i.getStringExtra("id");
      if (next != null && !id.equals(next)) {
        close();
        id = next;
        book = Shelf.read(this, id);
        update();
        SharedPreferences p = getSharedPreferences("progress", 0);
        load(i.getIntExtra("track", p.getInt(id + "i", 0)), i.getIntExtra("ms", p.getInt(id + "p", 0)));
      } else if (media != null) {
        if ("toggle".equals(op)) {
          if (media.isPlaying()) pause();
          else play();
        }
        if ("seek".equals(op)) {
          int index = i.getIntExtra("track", track),
            ms = i.getIntExtra("ms", 0);
          if (index != track) load(index, ms);
          else media.seekTo(ms);
        }
        if ("speed".equals(op)) {
          speed = i.getFloatExtra("speed", 1);
          if (media.isPlaying()) media.setPlaybackParams(media.getPlaybackParams().setSpeed(speed));
        }
      } else stopSelf();
    } catch (Exception e) {
      close();
      android.widget.Toast.makeText(
        this,
        "Could not play this audio file",
        android.widget.Toast.LENGTH_LONG
      ).show();
      stopSelf();
    }
    return START_NOT_STICKY;
  }

  static JSONObject status() throws Exception {
    Player p = instance;
    JSONObject result = new JSONObject();
    if (p == null || p.media == null) return result;
    return result
      .put("id", p.id)
      .put("track", p.track)
      .put("ms", p.media.getCurrentPosition())
      .put("duration", p.media.getDuration())
      .put("speed", p.speed)
      .put("playing", p.media.isPlaying());
  }
}
