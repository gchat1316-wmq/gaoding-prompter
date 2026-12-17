package studio.koubo.prompt;

import android.app.*;
import android.content.*;
import android.database.Cursor;
import android.graphics.*;
import android.media.MediaMetadataRetriever;
import android.net.Uri;
import android.provider.MediaStore;
import android.util.Size;
import android.view.*;
import android.widget.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;

final class VideoShelf {
  final Studio s;
  final Library l;
  final ExecutorService io = Executors.newFixedThreadPool(2);
  final AtomicInteger generation = new AtomicInteger();

  VideoShelf(Library library) {
    l = library;
    s = l.s;
  }

  static class Entry {
    final Uri uri;
    final String name;
    final long seconds;

    Entry(Uri u, String title, long duration) {
      uri = u;
      name = title;
      seconds = duration / 1000;
    }
  }

  void remember(Uri uri) {
    try {
      s.getContentResolver()
          .takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION);
      Set<String> all = new HashSet<>(s.prefs.getStringSet("linked", Collections.emptySet()));
      all.add(uri.toString());
      s.prefs.edit().putStringSet("linked", all).apply();
      l.show(1);
    } catch (Exception e) {
      s.notice("无法长期访问此文件，本次仍可播放");
      play(new Entry(uri, "导入的视频", 0));
    }
  }

  void show() {
    int n = generation.incrementAndGet();
    LinearLayout root = l.body;
    TextView state = l.title("正在读取视频…", 14, l.dim);
    root.addView(state, -1, l.dp(40));
    io.execute(
        () -> {
          Map<Uri, Entry> media = new LinkedHashMap<>();
          try (Cursor c =
              s.getContentResolver()
                  .query(
                      MediaStore.Video.Media.EXTERNAL_CONTENT_URI,
                      new String[] {"_id", "_display_name", "duration"},
                      "relative_path=? AND is_pending=0",
                      new String[] {"Movies/稿定/"},
                      "date_added DESC")) {
            if (c != null)
              while (c.moveToNext()) {
                Uri u =
                    ContentUris.withAppendedId(
                        MediaStore.Video.Media.EXTERNAL_CONTENT_URI, c.getLong(0));
                media.put(u, new Entry(u, c.getString(1), c.getLong(2)));
              }
          } catch (Exception ignored) {
          }
          for (String link : s.prefs.getStringSet("linked", Collections.emptySet())) {
            Uri uri = Uri.parse(link);
            try (Cursor c =
                s.getContentResolver()
                    .query(uri, new String[] {"_display_name"}, null, null, null)) {
              if (c != null && c.moveToFirst()) media.put(uri, new Entry(uri, c.getString(0), 0));
            } catch (Exception ignored) {
            }
          }
          s.main.post(
              () -> {
                if (!current(n)) return;
                state.setText(
                    media.isEmpty() ? "还没有视频，点拍摄或从相册导入" : "本机视频   ·   " + media.size() + " 条");
                if (media.isEmpty()) {
                  l.item(root, "从设备导入视频", "仅访问你选中的视频", () -> l.pick(84));
                  return;
                }
                ArrayList<Entry> items = new ArrayList<>(media.values());
                int[] at = {0};
                TextView more = l.title("加载更多", 15, l.teal);
                more.setGravity(Gravity.CENTER);
                more.setOnClickListener(
                    v -> {
                      root.removeView(more);
                      int end = Math.min(items.size(), at[0] + 12);
                      while (at[0] < end) {
                        LinearLayout row = s.row();
                        root.addView(row, -1, l.dp(215));
                        for (int j = 0; j < 2; j++) {
                          View tile = at[0] < end ? tile(items.get(at[0]++), n) : new Space(s);
                          LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -1, 1);
                          lp.setMargins(l.dp(4), l.dp(5), l.dp(4), l.dp(5));
                          row.addView(tile, lp);
                        }
                      }
                      if (at[0] < items.size()) root.addView(more, -1, l.dp(48));
                    });
                more.performClick();
              });
        });
  }

  boolean current(int n) {
    return generation.get() == n && !s.isDestroyed() && l.screen != null && l.tab == 1;
  }

  View tile(Entry item, int n) {
    FrameLayout c = new FrameLayout(s);
    c.setBackground(s.shape(0xff293340, 16));
    c.setClipToOutline(true);
    ImageView image = new ImageView(s);
    image.setScaleType(ImageView.ScaleType.CENTER_CROP);
    c.addView(image, -1, -1);
    TextView play = s.label("▶", 22, Color.WHITE);
    play.setBackground(s.shape(0x60000000, 26));
    c.addView(play, new FrameLayout.LayoutParams(l.dp(46), l.dp(46), Gravity.CENTER));
    TextView meta = l.title("", 13, Color.WHITE);
    meta.setPadding(l.dp(10), 0, l.dp(10), 0);
    meta.setBackgroundColor(0x99000000);
    meta.setSingleLine();
    c.addView(meta, new FrameLayout.LayoutParams(-1, l.dp(34), Gravity.BOTTOM));
    c.setContentDescription("播放 " + item.name);
    c.setOnClickListener(v -> play(item));
    io.execute(
        () -> {
          if (n != generation.get()) return;
          Bitmap cover = null;
          long duration = item.seconds;
          try {
            cover = s.getContentResolver().loadThumbnail(item.uri, new Size(400, 540), null);
          } catch (Exception ignored) {
          }
          if (cover == null || duration == 0) {
            try (MediaMetadataRetriever r = new MediaMetadataRetriever()) {
              r.setDataSource(s, item.uri);
              if (cover == null)
                cover =
                    r.getScaledFrameAtTime(0, MediaMetadataRetriever.OPTION_CLOSEST_SYNC, 360, 480);
              duration =
                  Long.parseLong(r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION))
                      / 1000;
            } catch (Exception ignored) {
            }
          }
          Bitmap picture = cover;
          String length = String.format(Locale.ROOT, "%02d:%02d", duration / 60, duration % 60);
          s.main.post(
              () -> {
                if (current(n)) {
                  image.setImageBitmap(picture);
                  meta.setText(length + "   " + item.name);
                }
              });
        });
    return c;
  }

  void play(Entry entry) {
    Dialog d = new Dialog(s, android.R.style.Theme_Material_NoActionBar);
    LinearLayout c = l.column();
    c.setBackgroundColor(Color.BLACK);
    c.setOnApplyWindowInsetsListener(
        (view, insets) -> {
          view.setPadding(
              l.dp(12) + insets.getSystemWindowInsetLeft(),
              l.dp(8) + insets.getSystemWindowInsetTop(),
              l.dp(12) + insets.getSystemWindowInsetRight(),
              l.dp(12) + insets.getSystemWindowInsetBottom());
          return insets;
        });
    LinearLayout bar = s.row();
    s.button(bar, "返回", d::dismiss);
    s.button(
        bar,
        "分享",
        () -> {
          try {
            s.startActivity(
                Intent.createChooser(
                    new Intent(Intent.ACTION_SEND)
                        .setType(
                            s.getContentResolver().getType(entry.uri) == null
                                ? "video/*"
                                : s.getContentResolver().getType(entry.uri))
                        .putExtra(Intent.EXTRA_STREAM, entry.uri)
                        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION),
                    "分享视频"));
          } catch (Exception e) {
            s.notice("无法分享");
          }
        });
    c.addView(bar);
    VideoView v = new VideoView(s);
    FrameLayout stage = new FrameLayout(s);
    stage.addView(v, new FrameLayout.LayoutParams(-1, -1, Gravity.CENTER));
    c.addView(stage, new LinearLayout.LayoutParams(-1, 0, 1));
    MediaController controls = new MediaController(s);
    controls.setAnchorView(stage);
    v.setMediaController(controls);
    c.addView(s.label(entry.name, 14, s.white), -1, l.dp(48));
    LinearLayout actions = s.row();
    s.button(
        actions,
        "字幕与剪辑",
        () -> {
          d.dismiss();
          s.workshop.open(entry.uri);
        });
    s.button(
        actions,
        "提取台词",
        () -> {
          d.dismiss();
          l.importSource(entry.uri, 83);
        });
    c.addView(actions);
    d.setContentView(c);
    d.setOnDismissListener(
        x -> {
          controls.hide();
          v.stopPlayback();
        });
    v.setOnErrorListener(
        (mp, what, extra) -> {
          s.notice("文件已移走或不支持该编码");
          d.dismiss();
          return true;
        });
    d.show();
    d.getWindow().setLayout(-1, -1);
    v.setVideoURI(entry.uri);
    v.start();
  }
}
